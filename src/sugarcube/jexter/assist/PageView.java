/*
 * PageView — a page as a language model reads it: the AI view (doc/ANALYSIS.md § 8).
 */
package sugarcube.jexter.assist;

import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.ocd.analysis.Furniture;
import sugarcube.jexter.ocd.model.*;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * A page as a model is given it, and the ids its answer names. One line per text line, never per glyph: its id
 * ({@code b7.1}, the block's next lines {@code .2}, {@code .3}), its place on a 0–100 grid, its style (the book's
 * style table, sent once per book), its text with the marks the engine already knows — {@code **bold**},
 * {@code *italic*}, {@code $maths font$}, {@code ^{raised}}, {@code _{lowered}}, {@code |x|} where a column gap
 * opens — a picture or a drawing one line, the page's rules one line. Each block's first line carries the
 * engine's decision: {@code =h2} GIVEN (the document's tags, or a heading its bookmarks name), {@code ~li} a GUESS
 * from the layout. Words are the read-out's (NFKC), so an answer naming {@code b7.2:3} names a word of the page.
 *
 * <p>The view is the contract of every host's model pass ({@link Tree} reads its answers back): changing what it
 * writes changes what a recorded answer means. No model, no network here.
 */
public final class PageView {

    private PageView() { }

    /** An OCR word under this may take a model's reading (the reflow bench's aligned arm). */
    public static final double LOW_CONFIDENCE = 0.8;

    /** The words of a text: NFKC, then runs of letters and digits. */
    public static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder w = new StringBuilder();
        Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFKC).codePoints().forEach(c -> {
            if (Character.isLetterOrDigit(c)) w.appendCodePoint(c);
            else if (w.length() > 0) { out.add(w.toString()); w.setLength(0); }
        });
        if (w.length() > 0) out.add(w.toString());
        return out;
    }

    /** Whether the page sets any text in a maths font — the pages a formula pass asks about. */
    public static boolean hasMathFont(OCDDocument d, int pi) {
        return d.page(pi).texts().anyMatch(t -> t.text() != null && !t.text().isBlank() && isMathFont(d.font(t.fontId())));
    }

    /** One block of the page in reading order: a paragraph (its fragments gathered), a picture or a drawing.
     *  {@code raw} keeps the source codepoints (« Rⁿ »), {@code text} is the read-out (NFKC). */
    public record Block(String id, String kind, String raw, String text, int[] box, double size, boolean bold, boolean italic,
                 boolean mathFont, Map<String, Double> doubtful, List<OCDNode> nodes) {}

    public static final Pattern MATH_FONT = Pattern.compile("(?i).*(cmmi|cmsy|cmex|msam|msbm|math|symbol|esint|stmary|eufm|rsfs).*");

    public static List<Block> blocks(OCDDocument d, int pi) {
        OCDPage page = d.page(pi);
        List<List<OCDNode>> units = new ArrayList<>();
        List<String> kinds = new ArrayList<>();
        unitize(page.content(), units, kinds, new HashMap<>());
        List<Block> out = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            List<OCDNode> u = units.get(i);
            if (u.stream().anyMatch(Furniture::isRunning)) continue;
            StringBuilder raw = new StringBuilder(), text = new StringBuilder();
            JxRect box = null;
            double size = 0;
            boolean bold = false, italic = false, math = false;
            Map<String, Double> doubtful = new HashMap<>();
            for (OCDNode n : u) {
                text.append(text.length() == 0 ? "" : " ").append(OCDIndex.text(n));
                box = box == null ? n.bounds() : union(box, n.bounds());
                for (OCDText t : n.stream().filter(OCDText.class::isInstance).map(OCDText.class::cast).toList()) {
                    if (t.text() == null) continue;
                    raw.append(t.text());
                    OCDFont f = d.font(t.fontId());
                    if (size == 0) { size = t.fontSize(); bold = f != null && f.isBold(); italic = f != null && f.isItalic(); }
                    if (f != null && f.name() != null && MATH_FONT.matcher(f.name()).matches()) math = true;
                    if (t.confidence() < LOW_CONFIDENCE)   // NaN (not recognized text) compares false
                        for (String k : words(t.text())) doubtful.merge(k, t.confidence(), Math::min);
                }
            }
            if (box == null) continue;
            JxRect mb = page.mediaBox();
            int[] grid = {(int) Math.round((box.minX() - mb.minX()) / mb.width() * 1000), (int) Math.round((mb.maxY() - box.maxY()) / mb.height() * 1000),
                          (int) Math.round((box.maxX() - mb.minX()) / mb.width() * 1000), (int) Math.round((mb.maxY() - box.minY()) / mb.height() * 1000)};
            out.add(new Block("b" + (out.size() + 1), kinds.get(i), raw.toString(), text.toString().strip(), grid,
                    Math.round(size * 10) / 10.0, bold, italic, math, doubtful, u));
        }
        return out;
    }

    /** As BlockSignals gathers units: a paragraph's fragments (one flow) are one unit, groups are descended. */
    public static void unitize(List<OCDNode> nodes, List<List<OCDNode>> units, List<String> kinds, Map<Integer, List<OCDNode>> byFlow) {
        for (OCDNode n : nodes) {
            if (n instanceof OCDParagraph p) {
                List<OCDNode> unit = p.isFragment() ? byFlow.get(p.flow()) : null;
                if (unit == null) {
                    unit = new ArrayList<>();
                    units.add(unit);
                    kinds.add("text");
                    if (p.isFragment()) byFlow.put(p.flow(), unit);
                }
                unit.add(p);
            }
            else if (n instanceof OCDImage) { units.add(new ArrayList<>(List.of(n))); kinds.add("image"); }
            else if (n instanceof OCDGraphic) { units.add(new ArrayList<>(List.of(n))); kinds.add("drawing"); }
            else if (n instanceof OCDGroup g) unitize(g.children(), units, kinds, byFlow);
        }
    }

    public static JxRect union(JxRect a, JxRect b) {
        double x0 = Math.min(a.minX(), b.minX()), y0 = Math.min(a.minY(), b.minY());
        return new JxRect(x0, y0, Math.max(a.maxX(), b.maxX()) - x0, Math.max(a.maxY(), b.maxY()) - y0);
    }


    /** One visual line of a block: its id ({@code b7.2}), its words as the read-out writes them (word ids
     *  {@code b7.2:1…}) and the runs that paint them. */
    public record ViewLine(String id, List<String> words, List<OCDText> runs) {}

    /** A page in the AI view: one line per text line, never per glyph — its id, its place on a 0–100 grid
     *  (x, y of its top left, width), its style id, and the marks the engine already knows: **bold**, *italic*,
     *  $math font$, ^{raised} and _{lowered} runs, |x| where a column gap opens; a picture or a drawing one line;
     *  the page's rules one line. Words are the read-out's (NFKC). */
    public record View(String text, Map<String, ViewLine> lines, Map<String, Block> blocks, Map<String, String> given, boolean ask) {}

    /** What the engine decided for each block — the type of the structure element that holds its words (h2, p,
     *  li, cap, fig…) — and how sure it is: GIVEN ({@code =h2}) when the structure is the document's own (its tags,
     *  or a heading its bookmarks name), a GUESS ({@code ~li}) when the engine read it from geometry. A given
     *  decision is not the model's to change; a guess is its to keep or correct. */
    public static Map<String, String> decisions(OCDDocument d, int pi, List<Block> blocks) {
        var st = d.defaultStructure();
        Map<String, String> byNode = new HashMap<>();
        boolean tags = st != null && st.id().equals("pdf"), outline = st != null && st.id().equals("outline");
        if (st != null) decide(st.root(), byNode, tags, outline);
        Map<String, String> out = new LinkedHashMap<>();
        for (Block b : blocks) {
            Map<String, Integer> votes = new HashMap<>();
            for (OCDNode n : b.nodes) n.stream().filter(OCDText.class::isInstance)
                    .forEach(t -> { String v = byNode.get(pi + ":" + t.id()); if (v != null) votes.merge(v, ((OCDText) t).strippedLength() + 1, Integer::sum); });
            if (!votes.isEmpty()) out.put(b.id, Collections.max(votes.entrySet(), Map.Entry.comparingByValue()).getKey());
        }
        return out;
    }

    private static void decide(OCDStructNode n, Map<String, String> byNode, boolean tags, boolean outline) {
        String t = switch (n.type()) {
            case HEADING -> "h" + n.headingLevel();
            case PARAGRAPH -> "p"; case ITEM -> "li"; case CAPTION -> "cap"; case FIGURE -> "fig"; case CELL -> "td";
            case CODE -> "code"; case NOTE -> "note"; default -> null;
        };
        if (t != null) {
            String mark = tags || outline && n.type() == OCDStructNode.Type.HEADING ? "=" : "~";
            for (OCDStructNode.Ref r : n.refs()) byNode.putIfAbsent(r.page() + ":" + r.nodeId(), mark + t);   // ids are a page's own
        }
        for (OCDStructNode c : n.children()) decide(c, byNode, tags, outline);
    }

    public static View view(OCDDocument d, int pi, List<Block> blocks, Map<String, String> styles) {
        JxRect mb = d.page(pi).mediaBox();
        Map<String, String> decided = decisions(d, pi, blocks);
        boolean ask = false;                                  // a page wholly given, with no formula and no picture, is not asked
        StringBuilder v = new StringBuilder();
        Map<String, ViewLine> lines = new LinkedHashMap<>();
        Map<String, Block> byId = new LinkedHashMap<>();
        for (Block b : blocks) {
            byId.put(b.id, b);
            if (!b.kind.equals("text")) {
                v.append(b.id).append(' ').append(grid(b.nodes.get(0).bounds(), mb)).append(' ').append(b.kind.equals("image") ? "[picture]" : "[drawing]").append('\n');
                ask = true;
                continue;
            }
            List<List<OCDText>> runs = linesOf(b.nodes);
            for (int i = 0; i < runs.size(); i++) {
                List<OCDText> ln = runs.get(i);
                if (ln.isEmpty()) continue;
                String id = b.id + "." + (i + 1);
                StringBuilder plain = new StringBuilder();
                for (OCDText t : ln) plain.append(t.text());
                List<String> words = new ArrayList<>(List.of(Normalizer.normalize(plain.toString(), Normalizer.Form.NFKC).trim().split("\\s+")));
                words.removeIf(String::isEmpty);
                if (words.isEmpty()) continue;
                JxRect box = ln.get(0).bounds();
                for (OCDText t : ln) box = union(box, t.bounds());
                String text = marked(d, ln, mb);
                String engine = i == 0 ? decided.getOrDefault(b.id, "") : "";
                if (i == 0 && !engine.startsWith("=") || text.contains("$")) ask = true;
                v.append(i == 0 ? b.id + "." + (i + 1) : "  ." + (i + 1)).append(' ').append(grid(box, mb)).append(' ')
                 .append(styles.getOrDefault(styleKey(d, ln), "S?")).append(engine.isEmpty() ? "" : " " + engine).append(' ').append(text).append('\n');
                lines.put(id, new ViewLine(id, words, ln));
            }
        }
        String rules = rules(d.page(pi), mb);
        if (!rules.isEmpty()) v.append("rules ").append(rules).append('\n');
        Map<String, String> given = new LinkedHashMap<>();
        decided.forEach((id, dec) -> { if (dec.startsWith("=")) given.put(id, dec.substring(1)); });
        boolean outline = d.defaultStructure() != null && d.defaultStructure().id().equals("outline");
        if (outline) given.put("*", "headings");               // every heading is the bookmarks': none other is one
        return new View(v.toString(), lines, byId, given, ask);
    }

    /** A paragraph's runs, line by line: an OCDBreak ends a line, and so does a run set on a lower baseline (the
     *  cells of a table's column came as one block with no break: one line held the whole column). */
    public static List<List<OCDText>> linesOf(List<OCDNode> nodes) {
        List<List<OCDText>> out = new ArrayList<>();
        out.add(new ArrayList<>());
        for (OCDNode n : nodes)
            n.stream().forEach(c -> {
                if (c instanceof OCDBreak) out.add(new ArrayList<>());
                else if (c instanceof OCDText t && t.text() != null && !t.text().isEmpty()) {
                    List<OCDText> line = out.getLast();
                    if (!line.isEmpty()) {
                        OCDText last = line.getLast();
                        double drop = last.transform().apply(0, 0).y() - t.transform().apply(0, 0).y();
                        if (drop > 0.5 * Math.max(last.fontSize(), t.fontSize())) { line = new ArrayList<>(); out.add(line); }
                    }
                    line.add(t);
                }
            });
        out.removeIf(List::isEmpty);
        return out;
    }

    public static String grid(JxRect r, JxRect mb) {
        return Math.round((r.minX() - mb.minX()) / mb.width() * 100) + "," + Math.round((mb.maxY() - r.maxY()) / mb.height() * 100)
                + "," + Math.round(r.width() / mb.width() * 100);
    }

    /** The style of a line: the size, weight, slant and maths of the run holding most of its characters. */
    public static String styleKey(OCDDocument d, List<OCDText> ln) {
        OCDText best = ln.get(0);
        for (OCDText t : ln) if (t.strippedLength() > best.strippedLength()) best = t;
        OCDFont f = d.font(best.fontId());
        return String.format(Locale.ROOT, "%.1f", best.fontSize()) + (f != null && f.isBold() ? " bold" : "")
                + (f != null && f.isItalic() && !f.isTexMath() ? " italic" : "") + (isMathFont(f) ? " math" : "");
    }

    public static boolean isMathFont(OCDFont f) {
        return f != null && (f.isTexMath() || f.name() != null && MATH_FONT.matcher(f.name()).matches());
    }

    /** The book's style table, once: S1 is the style most of its characters are set in. */
    public static Map<String, String> styles(OCDDocument d) {
        Map<String, Integer> chars = new HashMap<>();
        for (int pi = 0; pi < d.pageCount(); pi++)
            for (Block b : blocks(d, pi))
                if (b.kind.equals("text")) for (List<OCDText> ln : linesOf(b.nodes))
                    chars.merge(styleKey(d, ln), ln.stream().mapToInt(OCDText::strippedLength).sum(), Integer::sum);
        Map<String, String> out = new LinkedHashMap<>();
        chars.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(e -> out.put(e.getKey(), "S" + (out.size() + 1)));
        return out;
    }

    public static String styleTable(Map<String, String> styles) {
        StringBuilder b = new StringBuilder();
        styles.forEach((k, id) -> b.append(id).append(' ').append(k).append('\n'));
        return b.toString();
    }

    /** A line's text with the marks its runs show, against the line's own style. A run of maths, raised or
     *  lowered runs included, is one $…$; the spaces around it stay outside it. */
    public static String marked(OCDDocument d, List<OCDText> ln, JxRect mb) {
        OCDText main = ln.get(0);
        for (OCDText t : ln) if (t.strippedLength() > main.strippedLength()) main = t;
        OCDFont mf = d.font(main.fontId());
        boolean bodyBold = mf != null && mf.isBold(), bodyItalic = mf != null && mf.isItalic() && !mf.isTexMath(), bodyMath = isMathFont(mf);
        double base = main.transform().apply(0, 0).y(), size = main.fontSize();
        List<String[]> pieces = new ArrayList<>();             // {kind: t | m | gap, text}
        OCDText prev = null;
        for (OCDText t : ln) {
            String x = Normalizer.normalize(t.text(), Normalizer.Form.NFKC);
            OCDFont f = d.font(t.fontId());
            if (prev != null && t.bounds().minX() - prev.bounds().maxX() > 2 * size) {   // a column gap
                pieces.add(new String[] { "gap", "|" + Math.round((t.bounds().minX() - mb.minX()) / mb.width() * 100) + "|" });
                x = x.stripLeading();
            }
            prev = t;
            double dy = t.transform().apply(0, 0).y() - base;
            boolean small = t.fontSize() < 0.88 * size;
            String shift = small && dy >= 0.15 * size ? "^" : small && dy <= -0.08 * size ? "_" : "";
            String lead = x.substring(0, x.length() - x.stripLeading().length()), core = x.strip(), tail = x.substring(lead.length() + core.length());
            if (!lead.isEmpty()) pieces.add(new String[] { "t", " " });
            if (!core.isEmpty()) {
                if (!shift.isEmpty()) pieces.add(new String[] { "m" + shift, core });
                else if (isMathFont(f) && !bodyMath) pieces.add(new String[] { "m", core });
                else if (f != null && f.isBold() && !bodyBold) pieces.add(new String[] { "t", "**" + core + "**" });
                else if (f != null && f.isItalic() && !f.isTexMath() && !bodyItalic) pieces.add(new String[] { "t", "*" + core + "*" });
                else pieces.add(new String[] { "t", core });
            }
            if (!tail.isEmpty()) pieces.add(new String[] { "t", " " });
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < pieces.size(); ) {
            String kind = pieces.get(i)[0];
            if (!kind.startsWith("m")) { b.append(kind.equals("gap") ? " " + pieces.get(i)[1] + " " : pieces.get(i)[1]); i++; continue; }
            StringBuilder m = new StringBuilder();              // one formula: maths and its scripts, spaces inside kept
            int j = i;
            while (j < pieces.size() && (pieces.get(j)[0].startsWith("m") || pieces.get(j)[1].equals(" ") && j + 1 < pieces.size() && pieces.get(j + 1)[0].startsWith("m"))) {
                String k = pieces.get(j)[0];
                if (k.length() > 1) {                            // a script: one braced group for a run of the same shift
                    StringBuilder g = new StringBuilder(pieces.get(j)[1]);
                    while (j + 1 < pieces.size() && pieces.get(j + 1)[0].equals(k)) g.append(pieces.get(++j)[1]);
                    m.append(k.charAt(1)).append('{').append(g).append('}');
                } else m.append(pieces.get(j)[1]);
                j++;
            }
            b.append('$').append(m.toString().strip()).append('$');
            i = j;
        }
        return b.toString().strip().replaceAll("\\s+", " ");
    }

    /** The page's rules, one token each: H y:x0-x1 across, V x:y0-y1 down, on the 0–100 grid — not the lines
     *  a drawing is made of. */
    public static String rules(OCDPage page, JxRect mb) {
        List<String> out = new ArrayList<>();
        Set<OCDNode> drawn = Collections.newSetFromMap(new IdentityHashMap<>());   // a drawing's own lines are the drawing's
        page.nodes().filter(OCDGraphic.class::isInstance).forEach(g -> g.stream().forEach(drawn::add));
        page.nodes().filter(n -> n instanceof OCDPath && !drawn.contains(n)).forEach(n -> {
            JxRect r = n.bounds();
            double w = r.width() / mb.width() * 100, h = r.height() / mb.height() * 100;
            if (r.height() <= 1.5 && w >= 3) out.add("H" + Math.round((mb.maxY() - r.maxY()) / mb.height() * 100) + ":" + Math.round((r.minX() - mb.minX()) / mb.width() * 100) + "-" + Math.round((r.maxX() - mb.minX()) / mb.width() * 100));
            else if (r.width() <= 1.5 && h >= 2) out.add("V" + Math.round((r.minX() - mb.minX()) / mb.width() * 100) + ":" + Math.round((mb.maxY() - r.maxY()) / mb.height() * 100) + "-" + Math.round((mb.maxY() - r.minY()) / mb.height() * 100));
        });
        return String.join(" ", new LinkedHashSet<>(out));
    }
}
