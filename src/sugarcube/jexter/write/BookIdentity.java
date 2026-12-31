package sugarcube.jexter.write;

import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDGlyph;
import sugarcube.jexter.ocd.model.OCDIndex;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDPath;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDText;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The typographic identity of a book, MEASURED on its pages — what the « original » look of the reflow book
 * keeps of the source when the reading system owns size, measure, margins and paper: the body face's class
 * (serif, sans, mono), the heading scale, an accent colour, the paragraph model (a first-line indent or a space
 * between paragraphs), the body text's alignment and the headings'. Each is read from the geometry and the paint
 * of the body PARAGRAPHs and the HEADINGs of the structure the writers read; what cannot be measured keeps its
 * default (sans, 1.25, no accent, space, ragged, headings flush).
 *
 * <p>It also says how wide a figure is against the text column it stands in ({@link #fit}), so the reflow can set a
 * small drawing at a fraction of the measure and a wide one across all of it.
 */
public final class BookIdentity {

    /** The class of the body face, which picks the reflow's font stack. */
    public enum Face { SERIF, SANS, MONO }

    /** The heading scale's bounds: a title set four times the body is not a reading size. */
    static final double MIN_SCALE = 1.1, MAX_SCALE = 1.6, DEFAULT_SCALE = 1.25;
    /** A figure narrower than this share of its column is small, wider than {@link #WIDE} is wide. */
    static final double SMALL = 0.55, WIDE = 0.90;
    /** × the body's size: a line centred alone stands this clear of both edges of its column at least. */
    static final double CLEAR = 3;
    /** × the column: a line ending short of this did not run out of room (the analysis's own measure). */
    static final double RAGGED = 0.75;
    /** Points: two lines this close in size are set in one text size (the analysis's own). */
    static final double SIZE_TOL = 0.5;
    /** × the body's size: a short block set this much larger is a label. */
    static final double LARGER = 1.15;
    /** The two papers an accent must read on, 3:1 at least (WCAG's ratio for large text): white, and a night blue. */
    static final int LIGHT = 0xFFFFFF, DARK = 0x151C2E;

    private final Face face;
    private final double scale;
    private final int accent;             // 0xRRGGBB, or -1: none
    private final boolean indent, justify, headCentred;
    private final Map<Integer, List<JxRect>> columns;   // page → the boxes of its body paragraphs
    private final double column;          // the median body paragraph's width: a figure's column when its page has none
    private final double em;              // the body's size
    private final boolean bodyHeavy, bodyItalic;   // the body itself is set bold, italic
    private final Map<Integer, List<Line>> lines;      // page → the lines of its body paragraphs of three lines or more
    private final OCDDocument doc;
    private final OCDIndex ix;

    private BookIdentity(Face face, double scale, int accent, boolean indent, boolean justify, boolean headCentred,
                         Map<Integer, List<JxRect>> columns, Map<Integer, List<Line>> lines, double column, double em, boolean bodyHeavy, boolean bodyItalic,
                         OCDDocument doc, OCDIndex ix) {
        this.face = face; this.scale = scale; this.accent = accent; this.indent = indent; this.justify = justify;
        this.headCentred = headCentred; this.columns = columns; this.lines = lines; this.column = column; this.em = em; this.bodyHeavy = bodyHeavy; this.bodyItalic = bodyItalic;
        this.doc = doc; this.ix = ix;
    }

    /** @return the body face's class */
    public Face face()            { return face; }
    /** @return the median ratio of the first two heading levels' size to the body's, within [1.1, 1.6] */
    public double scale()         { return scale; }
    /** @return whether an accent colour was found that reads on light and dark paper */
    public boolean hasAccent()    { return accent >= 0; }
    /** @return the accent as {@code #rrggbb}, or {@code null} */
    public String accent()        { return accent < 0 ? null : String.format(Locale.ROOT, "#%06x", accent); }
    /** @return whether a paragraph opens with a first-line indent and no space (else a space and no indent) */
    public boolean indent()       { return indent; }
    /** @return whether the body text is justified (else set flush at its start) */
    public boolean justify()      { return justify; }
    /** @return whether the headings are centred over their column */
    public boolean headCentred()  { return headCentred; }

    @Override public String toString() {
        return face.name().toLowerCase(Locale.ROOT) + ", scale " + String.format(Locale.ROOT, "%.2f", scale)
                + ", accent " + (hasAccent() ? accent() : "none") + ", " + (indent ? "indent" : "space") + ", "
                + (justify ? "justify" : "start") + ", headings " + (headCentred ? "centred" : "start");
    }

    /**
     * A figure's width against its column: {@code "small"} under 55 % of it, {@code "wide"} over 90 %, else
     * {@code null}. The column is the body text beside it on its page (the paragraphs it overlaps across, else
     * every paragraph of the page), or the book's median paragraph when its page holds none.
     *
     * @param figure a FIGURE of the structure
     * @return its class, or {@code null}
     */
    public String fit(OCDStructNode figure) {
        JxRect ink = JxRect.EMPTY;
        int page = -1;
        for (OCDStructNode.Ref r : figure.refs()) {
            OCDNode n = ix.node(r.page(), r.nodeId());
            if (n == null || page >= 0 && r.page() != page) continue;
            page = r.page();
            ink = ink.union(n.ink());
        }
        if (page < 0 || ink.isEmpty()) return null;
        JxRect col = column(page, ink);
        double width = col == null ? column : col.width();
        if (width <= 0) return null;
        double share = ink.width() / width;
        return share < SMALL ? "small" : share > WIDE ? "wide" : null;
    }

    /** How a paragraph is set on its page, when the reflow must say it: {@code CENTRED} one line in the middle of its
     *  column, three ems clear of both its edges at least (a byline, a date, a scene break — a line of an indented
     *  block is as far from both edges, but by less); {@code LINE} one line otherwise (a label, a
     *  line set alone); else {@code null}, running text. */
    public enum Alone { CENTRED, LINE }

    /**
     * Whether {@code paragraph} stands alone on one line, and how.
     *
     * @param paragraph a PARAGRAPH of the structure
     * @return {@link Alone#CENTRED}, {@link Alone#LINE}, or {@code null} for a paragraph of two lines or more
     */
    public Alone alone(OCDStructNode paragraph) {
        Block b = block(paragraph, doc, ix);
        if (b.lines.size() != 1) return null;
        Line l = b.lines.get(0);
        JxRect col = em > 0 ? column(l, columns) : null;
        return col != null && centred(l, col, em) && Math.min(l.left - col.x(), col.right() - l.right) >= CLEAR * em ? Alone.CENTRED : Alone.LINE;
    }

    /**
     * The lines of {@code paragraph} when it is SET LINE BY LINE — an index, a poem, an address: most of its lines but
     * the last end well short ({@code RAGGED}) of their column's measure, the longest line in their size set flush with
     * them, left or right, in a body paragraph of three lines or more, and one of them short of the paragraph's own widest
     * too — where running text fills every line but its last, and a narrower column set ragged fills its own. Each is
     * a PARAGRAPH referencing the runs of its line; a line that ran out of room (or ends on a break hyphen) carries on
     * into the next when that one is set further in (an index entry wrapped under its hang). {@code null} for running
     * text, or when a run spans two lines.
     *
     * @param paragraph a PARAGRAPH of the structure
     * @return its lines, each a PARAGRAPH, or {@code null}
     */
    public List<OCDStructNode> lines(OCDStructNode paragraph) {
        if (!paragraph.children().isEmpty()) return null;          // an inline element (a link, a span) keeps it whole
        Block b = block(paragraph, doc, ix);
        int n = b.lines.size();
        if (n < 3 || b.straddles || em <= 0) return null;
        for (int i = 1; i < n; i++)                                 // two lines on one baseline: two columns read as
            for (int k = 0; k < i; k++) {                           // one block, no lines of its own to keep
                Line a = b.lines.get(i), c = b.lines.get(k);
                if (a.page == c.page && Math.abs(a.base - c.base) < 0.6 * Math.max(a.size, c.size)) return null;
            }
        boolean[] full = new boolean[n];
        int shortOnes = 0;
        boolean uneven = false;                                     // a line short of the paragraph's own measure
        for (int i = 0; i < n; i++) {                              // the measure of the column the line is in: the
            Line l = b.lines.get(i);                                // paragraph's own there (carried into the next
            double left = Double.MAX_VALUE, right = -Double.MAX_VALUE;   // column, it spans two), or the longest body
            for (Line o : b.lines)                                  // line set flush with it, on the left or on the
                if (o.page == l.page && o.left < l.right && l.left < o.right) { left = Math.min(left, o.left); right = Math.max(right, o.right); }
            double own = right - left, measure = own;               // right (a right-to-left text is flush right)
            for (Line o : lines.getOrDefault(l.page, List.of()))
                if (Math.abs(o.size - l.size) <= SIZE_TOL && (Math.abs(o.left - left) <= em || Math.abs(o.right - right) <= em))
                    measure = Math.max(measure, o.right - o.left);
            double width = l.right - l.left;                        // what it covers, whichever side it is set from
            full[i] = width >= RAGGED * measure || b.hyphened.get(i);   // a line cut in a word ran out of room
            if (!full[i] && i < n - 1) shortOnes++;
            if (i < n - 1 && width < RAGGED * own) uneven = true;
        }
        if (shortOnes * 2 <= n - 1 || !uneven) return null;       // most lines run full, or all alike: running text
        List<OCDStructNode> out = new ArrayList<>();
        OCDStructNode cur = null;
        for (int i = 0; i < n; i++) {
            boolean carries = i > 0 && full[i - 1] && b.lines.get(i).left > b.lines.get(i - 1).left + 0.5 * em;   // wrapped under its hang
            if (cur == null || !carries) { cur = new OCDStructNode(OCDStructNode.Type.PARAGRAPH); out.add(cur); }
            if (i == 0) for (OCDStructNode.Ref r : b.before) cur.addRef(r.page(), r.nodeId());
            for (OCDStructNode.Ref r : b.refs.get(i)) cur.addRef(r.page(), r.nodeId());
        }
        return out;
    }

    /** How a short block stands out of the body it is set in: heavier, or {@code LARGE}, a size above it. */
    public enum Label { HEAVY, LARGE }

    /**
     * Whether {@code paragraph} is a LABEL: a block of two lines at most, set whole in a weight the body has not, or in a
     * size above it — « Definition 3 », a title the bookmarks leave out. It names what follows; no structure said how
     * deep, so it is no heading.
     *
     * @param paragraph a PARAGRAPH of the structure
     * @return how it stands out, or {@code null}
     */
    public Label label(OCDStructNode paragraph) {
        Block b = block(paragraph, doc, ix);
        if (em <= 0 || b.lines.isEmpty() || b.lines.size() > 2 || b.sizes.isEmpty() || ix.text(paragraph).codePoints().filter(Character::isLetter).count() < 2) return null;
        int bold = 0;
        for (var f : b.fonts.entrySet()) if (heavy(doc.findFont(f.getKey()))) bold += f.getValue();
        boolean whole = !bodyHeavy && bold >= 0.9 * b.glyphs();
        if (most(b.sizes) >= LARGER * em && (whole || alone(paragraph) != Alone.CENTRED)) return Label.LARGE;   // a byline, a date: centred, no label
        return whole ? Label.HEAVY : null;
    }

    /** Whether {@code paragraph} is set whole in an italic in a body that is not: a rubric, a dedication, a quotation. */
    public boolean slanted(OCDStructNode paragraph) {
        Block b = block(paragraph, doc, ix);
        int it = 0;
        for (var f : b.fonts.entrySet()) if (italic(doc.findFont(f.getKey()))) it += f.getValue();
        return !bodyItalic && it > 0 && it >= 0.9 * b.glyphs();
    }

    private static boolean italic(OCDFont f) { return f != null && f.isItalic() && !f.isTexMath(); }
    private static boolean heavy(OCDFont f) { return f != null && f.isBold() && !f.isTexMath(); }

    /**
     * The lines of {@code paragraph} when it is CODE: every glyph of it set in a fixed pitch, in a body that is not. The
     * indent of each line is measured in characters, from {@code left} (the block it follows, a page's x) or from its own
     * leftmost line.
     *
     * @param paragraph a PARAGRAPH of the structure
     * @return its lines, or {@code null}
     */
    public List<String> code(OCDStructNode paragraph) {
        if (face == Face.MONO || !paragraph.children().isEmpty()) return null;
        Block b = block(paragraph, doc, ix);
        if (b.lines.isEmpty() || b.straddles || em <= 0) return null;
        for (String f : b.fonts.keySet()) if (face(doc.findFont(f)) != Face.MONO) return null;
        double left = Double.MAX_VALUE, pitch = 0.6 * most(b.sizes);
        for (Line l : lines.getOrDefault(b.lines.get(0).page, List.of())) left = Math.min(left, l.left);
        for (Line l : b.lines) if (left > l.left || left < l.left - 40 * pitch) left = l.left;
        for (Line l : b.lines) left = Math.min(left, l.left);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < b.lines.size(); i++) {
            OCDStructNode line = new OCDStructNode(OCDStructNode.Type.PARAGRAPH);
            for (OCDStructNode.Ref r : b.refs.get(i)) line.addRef(r.page(), r.nodeId());
            out.add(" ".repeat((int) Math.max(0, Math.round((b.lines.get(i).left - left) / pitch))) + ix.text(line));
        }
        return out;
    }

    /** One line of a printed table of contents: its words, the page number printed at its end, and the page of the
     *  document it leads to (0-based; -1: the page says none). */
    public record Entry(String title, String folio, int page) {}

    /**
     * The entries of {@code paragraph} when it stands on a page of CONTENTS: one where three lines at least end on a
     * leader (a run of dots, a character class) and a number. There a line and the number set at its height, far to its right,
     * are one entry, whether a leader joins them or not; a line with no number is carried into the next.
     *
     * @param paragraph a PARAGRAPH of the structure
     * @return its entries (none for a paragraph of numbers alone: its titles hold them), or {@code null}
     */
    public List<Entry> contents(OCDStructNode paragraph) {
        if (!paragraph.children().isEmpty()) return null;
        Block b = block(paragraph, doc, ix);
        if (b.lines.isEmpty() || b.straddles) return null;
        int page = b.lines.get(0).page;
        List<Folio> folios = folios(page);
        if (folios.isEmpty()) return null;
        List<Entry> out = new ArrayList<>();
        StringBuilder carried = new StringBuilder();
        boolean any = false;
        for (int i = 0; i < b.lines.size(); i++) {
            Line l = b.lines.get(i);
            if (l.page != page) return null;
            OCDStructNode line = new OCDStructNode(OCDStructNode.Type.PARAGRAPH);
            for (OCDStructNode.Ref r : b.refs.get(i)) line.addRef(r.page(), r.nodeId());
            String t = ix.text(line).strip();
            Folio f = null;
            for (Folio c : folios) if (Math.abs(c.base - l.base) < 0.4 * l.size && c.right >= l.right - l.size) f = c;
            if (f == null) { carried.append(carried.isEmpty() ? "" : " ").append(t); continue; }
            any = true;
            if (t.equals(f.text)) continue;                        // the number alone: its title's block says it
            t = LEADER.matcher(t.endsWith(f.text) ? t.substring(0, t.length() - f.text.length()) : t).replaceFirst("").strip();
            if (t.isEmpty()) continue;
            int to = -1;
            for (var k : doc.page(page).links())
                if (k.hasDestination() && !k.isExternal() && k.rect() != null && k.rect().contains(l.left + l.size, l.base + 0.3 * l.size)) to = k.pageIndex();
            out.add(new Entry(carried.isEmpty() ? t : carried + " " + t, f.text, to));
            carried.setLength(0);
        }
        if (!any) return null;
        if (!carried.isEmpty()) out.add(new Entry(carried.toString(), "", -1));
        return out;
    }

    /** A page number at the end of a line of contents: its words, its baseline, its right edge. */
    private record Folio(String text, double base, double right) {}
    private final Map<Integer, List<Folio>> contents = new HashMap<>();
    private static final java.util.regex.Pattern LEADER = java.util.regex.Pattern.compile("(?:\\s*[.\u00b7\u2024\u2025\u2026_]){3,}\\s*$"),
            LED = java.util.regex.Pattern.compile("(?:[.\u00b7\u2024\u2025\u2026_]\\s*){3,}(\\d{1,4}|[ivxlcIVXLC]{1,7}|[A-Z0-9]{1,2}[-.]\\d{1,3})$"),
            NUMBER = java.util.regex.Pattern.compile("\\d{1,4}|[ivxlcIVXLC]{1,7}|[A-Z0-9]{1,2}[-.]\\d{1,3}");

    private List<Folio> folios(int page) {
        List<Folio> known = contents.get(page);
        if (known == null) contents.put(page, known = numbered(page));
        return known;
    }

    /** The page numbers of a page of contents, or none when {@code page} is not one: on the lines that a leader ends, and the
     *  numbers set alone at the same right edge. The page after one goes on with it while its lines end on numbers at that edge. */
    private List<Folio> numbered(int page) {
        List<Folio> led = new ArrayList<>(), out = new ArrayList<>();
        List<OCDText> runs = doc.page(page).texts().filter(t -> !t.isInvisible() && t.fontId() != null && !t.glyphs().isEmpty() && t.transform().quarterTurns() == 0 && ix.shows(t)).toList();
        List<double[]> at = new ArrayList<>();                       // each run's ends, null when it inks nothing
        for (OCDText t : runs) at.add(extent(t, doc.findFont(t.fontId())));
        for (int i = 0; i < runs.size(); i++) {
            if (at.get(i) == null) continue;
            double base = runs.get(i).transform().apply(0, 0).y();
            List<Integer> line = new ArrayList<>();
            for (int k = 0; k < runs.size(); k++)
                if (at.get(k) != null && Math.abs(runs.get(k).transform().apply(0, 0).y() - base) < 0.3 * runs.get(i).fontSize()) line.add(k);
            line.sort(java.util.Comparator.comparingDouble(k -> at.get(k)[0]));
            if (line.getLast() != i) continue;                         // read once, from its last run
            StringBuilder all = new StringBuilder();
            for (int k : line) all.append(runs.get(k).text());
            var m = LED.matcher(all.toString().strip());
            if (m.find()) led.add(new Folio(m.group(1), base, at.get(i)[1]));
            else {
                String last = runs.get(i).text().strip();
                int cut = last.lastIndexOf(' ');
                String tail = cut < 0 ? last : last.substring(cut + 1);
                if (NUMBER.matcher(tail).matches()) out.add(new Folio(tail, base, at.get(i)[1]));
            }
        }
        List<Folio> edge = led.size() < 3 && page > 0 ? folios(page - 1) : led;
        if (edge.size() < 3) return List.of();
        out.removeIf(f -> edge.stream().noneMatch(l -> Math.abs(l.right - f.right) < em));
        out.addAll(led);
        return out;
    }

    /** The column beside {@code box} on {@code page}: the body paragraphs it overlaps across, else all of them. */
    private JxRect column(int page, JxRect box) {
        List<JxRect> body = columns.getOrDefault(page, List.of());
        JxRect over = JxRect.EMPTY, all = JxRect.EMPTY;
        for (JxRect b : body) {
            all = all.union(b);
            if (b.x() < box.right() && box.x() < b.right()) over = over.union(b);
        }
        return !over.isEmpty() ? over : !all.isEmpty() ? all : null;
    }

    // ── the measure ──────────────────────────────────────────────────────────────

    /** One visual line of a block: its ink's left and right edges, its baseline, its dominant size. */
    private record Line(int page, double left, double right, double base, double size) {}

    /** A block of the structure as it is set: its lines, the glyphs it paints by font, size and colour. */
    private static final class Block {
        final OCDStructNode node;
        final List<Line> lines = new ArrayList<>();
        final Map<String, Integer> fonts = new HashMap<>();
        final Map<Double, Integer> sizes = new HashMap<>();
        final Map<Integer, Integer> colours = new HashMap<>();
        final List<List<OCDStructNode.Ref>> refs = new ArrayList<>();   // the runs of each line, in order
        final List<OCDStructNode.Ref> before = new ArrayList<>();        // runs read before the first measured one
        boolean straddles;                                                // a run on two lines, or one with no id
        final List<Boolean> hyphened = new ArrayList<>();                 // each line ends on a break hyphen
        Block(OCDStructNode node) { this.node = node; }

        /** Its lines on the page it starts on. */
        List<Line> first() {
            List<Line> out = new ArrayList<>();
            for (Line l : lines) if (l.page == lines.get(0).page) out.add(l);
            return out;
        }

        JxRect box() {
            List<Line> f = first();
            double l = Double.MAX_VALUE, r = -Double.MAX_VALUE, lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (Line x : f) { l = Math.min(l, x.left); r = Math.max(r, x.right); lo = Math.min(lo, x.base); hi = Math.max(hi, x.base + x.size); }
            return new JxRect(l, lo, r - l, hi - lo);
        }

        int glyphs() { int n = 0; for (int v : fonts.values()) n += v; return n; }
    }

    /**
     * Measure the identity of {@code doc}.
     *
     * @param doc the document
     * @param ix  its index
     * @return its identity, defaults where nothing could be measured
     */
    public static BookIdentity of(OCDDocument doc, OCDIndex ix) {
        List<Block> body = new ArrayList<>(), heads = new ArrayList<>();
        if (doc.structure() != null) walk(doc.structure(), doc, ix, body, heads);

        Map<String, Integer> fonts = new HashMap<>();
        Map<Double, Integer> sizes = new HashMap<>();
        for (Block b : body) { b.fonts.forEach((k, v) -> fonts.merge(k, v, Integer::sum)); b.sizes.forEach((k, v) -> sizes.merge(k, v, Integer::sum)); }
        if (fonts.isEmpty())                                   // no body text in a structure: every run the pages show
            for (int p = 0; p < doc.pageCount(); p++)
                doc.page(p).texts().filter(t -> !t.isInvisible() && t.fontId() != null && ix.shows(t)).forEach(t -> fonts.merge(t.fontId(), t.count(), Integer::sum));
        Face face = face(doc.findFont(most(fonts)));
        double em = sizes.isEmpty() ? 0 : most(sizes);

        double scale = DEFAULT_SCALE;
        if (em > 0) {
            List<Double> ratios = new ArrayList<>();
            for (Block h : heads) if (h.node.headingLevel() <= 2 && !h.sizes.isEmpty()) ratios.add(most(h.sizes) / em);
            if (ratios.isEmpty()) for (Block h : heads) if (!h.sizes.isEmpty()) ratios.add(most(h.sizes) / em);
            if (!ratios.isEmpty()) scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, median(ratios)));
        }

        Map<Integer, List<JxRect>> columns = new HashMap<>();
        Map<Integer, List<Line>> lines = new HashMap<>();
        for (Block b : body)                                   // a block of three lines or more: a pair of lines (a row of a
            if (b.lines.size() >= 3)                            // table set in white space, a byline) sets no measure
                for (Line l : b.lines) lines.computeIfAbsent(l.page, k -> new ArrayList<>()).add(l);
        List<Double> widths = new ArrayList<>();
        for (Block b : body) {
            if (b.lines.isEmpty()) continue;
            JxRect box = b.box();
            columns.computeIfAbsent(b.lines.get(0).page, k -> new ArrayList<>()).add(box);
            widths.add(box.width());
        }
        Setting set = setting(body, em);
        return new BookIdentity(face, scale, accent(doc, heads), set.indent(), set.justify(),
                centred(heads, columns, em), columns, lines, widths.isEmpty() ? 0 : median(widths), em, !fonts.isEmpty() && heavy(doc.findFont(most(fonts))), !fonts.isEmpty() && italic(doc.findFont(most(fonts))), doc, ix);
    }

    /** The body paragraphs and the headings of the tree, in reading order; what a figure, a table, a list, a
     *  note or a contents list holds is set its own way and says nothing of the body. */
    private static void walk(OCDStructNode s, OCDDocument doc, OCDIndex ix, List<Block> body, List<Block> heads) {
        for (OCDStructNode c : OCDStructNode.flow(s.children())) {
            switch (c.type()) {
                case PARAGRAPH -> body.add(block(c, doc, ix));
                case HEADING   -> { heads.add(block(c, doc, ix)); walk(c, doc, ix, body, heads); }
                case FIGURE, TABLE, LIST, NOTE, TOC, CAPTION, FORMULA, CODE, QUOTE -> { }
                default        -> { if (!c.isInline()) walk(c, doc, ix, body, heads); }
            }
        }
    }

    /** The lines of what {@code s} references, as they are set: a run on another baseline, or set back to the
     *  left, opens a line. Upright text only: a turned run has no left or right on the page. */
    private static Block block(OCDStructNode s, OCDDocument doc, OCDIndex ix) {
        Block b = new Block(s);
        Line cur = null;
        for (OCDStructNode.Ref r : refs(s)) {
            OCDNode n = ix.node(r.page(), r.nodeId());
            if (n == null || !ix.shows(n)) continue;
            for (OCDNode x : n.stream().toList()) {
                if (!(x instanceof OCDText t)) continue;
                double[] x01 = t.isInvisible() || t.glyphs().isEmpty() || t.fontId() == null || t.transform().quarterTurns() != 0
                        ? null : extent(t, doc.findFont(t.fontId()));
                if (x01 == null) {                                  // not measured, still read: it stays on its line
                    if (t.id() != null) (b.refs.isEmpty() ? b.before : b.refs.get(b.refs.size() - 1)).add(new OCDStructNode.Ref(r.page(), t.id()));
                    continue;
                }
                int g = t.count();
                b.fonts.merge(t.fontId(), g, Integer::sum);
                b.sizes.merge(Math.round(t.fontSize() * 2) / 2.0, g, Integer::sum);
                b.colours.merge(t.fill() & 0xFFFFFF, g, Integer::sum);
                double base = t.transform().apply(0, 0).y(), size = t.fontSize();
                boolean same = cur != null && cur.page == r.page() && Math.abs(base - cur.base) < 0.6 * Math.max(size, cur.size)
                        && x01[0] < cur.right + size && x01[1] > cur.left - size;   // beside it, either side: right to left too
                if (same) { cur = new Line(cur.page, Math.min(cur.left, x01[0]), Math.max(cur.right, x01[1]), cur.size >= size ? cur.base : base, Math.max(cur.size, size)); b.lines.set(b.lines.size() - 1, cur); }
                else { cur = new Line(r.page(), x01[0], x01[1], base, size); b.lines.add(cur); b.refs.add(new ArrayList<>()); b.hyphened.add(false); }
                b.hyphened.set(b.hyphened.size() - 1, endsOnHyphen(t));
                OCDStructNode.Ref run = new OCDStructNode.Ref(r.page(), t.id());
                b.straddles |= t.id() == null || b.refs.stream().limit(b.refs.size() - 1).anyMatch(l -> l.contains(run));
                List<OCDStructNode.Ref> line = b.refs.get(b.refs.size() - 1);
                if (!line.contains(run)) line.add(run);
            }
        }
        return b;
    }

    /** Whether {@code t}'s last inked glyph is a break hyphen. */
    private static boolean endsOnHyphen(OCDText t) {
        for (int i = t.glyphs().size() - 1; i >= 0; i--) {
            String u = t.glyphs().get(i).unicode();
            if (t.glyphs().get(i).isBlank() || u == null || u.isEmpty()) continue;
            return u.length() == 1 && OCDIndex.isBreakHyphen(u.charAt(0));
        }
        return false;
    }

    /** A node's refs and its inline children's, in order. */
    private static List<OCDStructNode.Ref> refs(OCDStructNode s) {
        List<OCDStructNode.Ref> out = new ArrayList<>(s.refs());
        for (OCDStructNode c : s.children()) if (c.isInline()) out.addAll(refs(c));
        return out;
    }

    /** The page x of a run's first inked glyph's origin and of its last one's advance (its font's, else half an em);
     *  {@code null} when it inks nothing — a blank the source set at a line's end is no edge. */
    private static double[] extent(OCDText t, OCDFont font) {
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE, adv = 0.5;
        for (OCDText.Glyph g : t.glyphs()) {
            OCDGlyph fg = font == null ? null : font.glyph(g.gid());
            if (g.isBlank() || fg != null && fg.isSpace()) continue;
            lo = Math.min(lo, g.x());
            if (g.x() >= hi) { hi = g.x(); adv = fg != null && fg.advance() > 0 ? fg.advance() : 0.5; }
        }
        return lo > hi ? null : new double[] { t.transform().apply(lo, 0).x(), t.transform().apply(hi + adv * t.fontSize(), 0).x() };
    }

    /** The class of a face, by the tokens of its name (a TeX name says its family: cmr, cmss, cmtt…), then by what
     *  the font itself says (its fixed pitch, the descriptor's serif flag). */
    static Face face(OCDFont f) {
        if (f == null) return Face.SANS;
        String n = ((f.name() == null ? "" : f.name()) + " " + (f.family() == null ? "" : f.family()))
                .toLowerCase(Locale.ROOT).replaceAll("\\b[a-z]{6}\\+", "");
        if (n.matches(".*(mono|courier|cmtt|lmtt|sftt|typewriter|consol|menlo).*") || f.isMono()) return Face.MONO;
        if (n.matches(".*(sans|helvet|arial|verdana|calibri|segoe|roboto|inter|frutiger|futura|gill|myriad|cmss|lmss|sfss|lato|tahoma|trebuchet|avenir|univers|grotesk|poppins|montserrat).*")) return Face.SANS;
        if (n.matches(".*(serif|times|roman|georgia|garamond|minion|palatino|bookman|cmr|cmti|cmbx|cmsl|lmr|sfrm|sfti|sfbx|ecrm|nimbusrom|termes|pagella|charter|cambria|baskerville|caslon|utopia|literata|bodoni|didot|sabon|plantin|century|constantia).*")) return Face.SERIF;
        return f.isSerif() ? Face.SERIF : Face.SANS;
    }

    /** How the body is set: its paragraphs' first lines indented or not, its lines justified or not. */
    private record Setting(boolean indent, boolean justify) {}

    /**
     * The body read line by line in the columns it runs in, whatever paragraphs the analysis cut (a book set with
     * indents and no space reaches it as long blocks, a paragraph to each indent). A paragraph starts where a
     * block does, after a line that stops short of the column's right edge, or after a wider space; its first
     * line is indented when it starts half an em to five ems in from the column's left edge.
     *
     * <ul>
     *   <li><b>indent</b>: most paragraphs of two lines or more open indented, and a space wider than the lines'
     *       (1.3 times) is not what parts them — at three boundaries in four at least: a page stretched to its
     *       foot (TeX's flush bottom) spaces a few paragraphs set with indents;</li>
     *   <li><b>justify</b>: 60 % at least of the lines that do not end a paragraph (one followed by an indent or a
     *       space, or a column's last) reach both edges of their column, within a third of an em — a ragged
     *       column's lines stop at every distance from its edge.</li>
     * </ul>
     */
    private static Setting setting(List<Block> body, double em) {
        if (em <= 0) return new Setting(false, false);
        int starts = 0, indented = 0, lines = 0, flush = 0;
        List<Double> pitch = new ArrayList<>(), parted = new ArrayList<>();   // line to line; paragraph to paragraph
        Line before = null;                                                   // the last line of the block before
        for (Block b : body) {
            boolean opens = true;
            for (List<Line> seg : segments(b.lines)) {
                double left = Double.MAX_VALUE;
                List<Double> rights = new ArrayList<>(), steps = new ArrayList<>();
                for (int i = 0; i < seg.size(); i++) {
                    left = Math.min(left, seg.get(i).left);
                    rights.add(seg.get(i).right);
                    if (i > 0) steps.add(seg.get(i - 1).base - seg.get(i).base);
                }
                double right = median(rights), step = steps.isEmpty() ? 0 : median(steps);
                pitch.addAll(steps);
                if (opens && before != null && before.page == seg.get(0).page && before.base > seg.get(0).base
                        && before.left < seg.get(0).right && seg.get(0).left < before.right)
                    parted.add(before.base - seg.get(0).base);
                for (int i = 0; i < seg.size(); i++) {
                    Line l = seg.get(i), next = i + 1 < seg.size() ? seg.get(i + 1) : null;
                    double in = l.left - left;
                    boolean spaced = i > 0 && step > 0 && seg.get(i - 1).base - l.base > 1.3 * step;
                    boolean start = i == 0 ? opens : spaced || seg.get(i - 1).right < right - 1.5 * em;
                    if (i > 0 && start) parted.add(seg.get(i - 1).base - l.base);
                    if (start && next != null) { starts++; if (in >= 0.5 * em && in <= 5 * em) indented++; }
                    boolean ends = next == null || next.left - left >= 0.5 * em || step > 0 && l.base - next.base > 1.3 * step;
                    if (!ends) { lines++; if (Math.abs(l.right - right) <= em / 3 && (i == 0 || Math.abs(in) <= em / 3)) flush++; }
                }
                opens = false;
            }
            if (!b.lines.isEmpty()) before = b.lines.get(b.lines.size() - 1);
        }
        double line = pitch.isEmpty() ? 0 : median(pitch);
        int wide = 0;
        for (double g : parted) if (line > 0 && g > 1.3 * line) wide++;
        boolean spaced = !parted.isEmpty() && wide >= 0.75 * parted.size();
        return new Setting(starts >= 2 && 2 * indented >= starts && !spaced, lines >= 3 && flush >= 0.6 * lines);
    }

    /** A block's lines cut where they leave a column: onto another page, up into the next column, or beside it. */
    private static List<List<Line>> segments(List<Line> lines) {
        List<List<Line>> out = new ArrayList<>();
        Line prev = null;
        for (Line l : lines) {
            boolean goesOn = prev != null && prev.page == l.page && l.base < prev.base - 0.5 * l.size
                    && l.left < prev.right && prev.left < l.right;
            if (!goesOn) out.add(new ArrayList<>());
            out.get(out.size() - 1).add(l);
            prev = l;
        }
        return out;
    }

    /** Most headings stand in the middle of the column beside them, clear of its left edge. */
    private static boolean centred(List<Block> heads, Map<Integer, List<JxRect>> columns, double em) {
        if (em <= 0) return false;
        int seen = 0, centred = 0;
        for (Block h : heads) {
            JxRect col = h.lines.isEmpty() ? null : column(h.lines.get(0), columns);
            if (col == null) continue;
            seen++;
            if (centred(h.lines.get(0), col, em)) centred++;
        }
        return seen > 0 && 2 * centred > seen;
    }

    /** The column beside {@code l}: the body paragraphs of its page it overlaps across, else all of them; {@code null}
     *  when its page has none. */
    private static JxRect column(Line l, Map<Integer, List<JxRect>> columns) {
        JxRect col = JxRect.EMPTY, all = JxRect.EMPTY;
        for (JxRect b : columns.getOrDefault(l.page, List.of())) { all = all.union(b); if (b.x() < l.right && l.left < b.right()) col = col.union(b); }
        return !col.isEmpty() ? col : !all.isEmpty() ? all : null;
    }

    /** {@code l} stands in the middle of its column {@code col}, clear of its left edge. */
    private static boolean centred(Line l, JxRect col, double em) {
        double mid = (l.left + l.right) / 2;
        return Math.abs(mid - col.cx()) <= Math.max(0.04 * col.width(), 0.5 * em) && l.left - col.x() >= 1.5 * em;
    }

    /** The headings' own colour when it is one (not black, not a grey) and paints a third of their glyphs at least,
     *  else the colour of the page's rules (thin, long, horizontal); kept only if it reads on both papers. */
    private static int accent(OCDDocument doc, List<Block> heads) {
        Map<Integer, Integer> colours = new HashMap<>();
        int all = 0;
        for (Block h : heads) { h.colours.forEach((k, v) -> colours.merge(k, v, Integer::sum)); all += h.glyphs(); }
        colours.keySet().removeIf(c -> !chromatic(c));
        Integer c = colours.isEmpty() ? null : most(colours);
        if (c != null && 3 * colours.get(c) < all) c = null;
        if (c == null) {
            Map<Integer, Integer> rules = new HashMap<>();
            for (int p = 0; p < doc.pageCount(); p++)
                doc.page(p).nodes().forEach(n -> {
                    if (!(n instanceof OCDPath path)) return;
                    JxRect ink = path.ink();
                    if (ink.isEmpty() || ink.height() > 3 || ink.width() < 36) return;
                    int rgb = (path.isStroked() ? path.stroke() : path.fill()) & 0xFFFFFF;
                    if (chromatic(rgb)) rules.merge(rgb, (int) ink.width(), Integer::sum);
                });
            c = rules.isEmpty() ? null : most(rules);
        }
        return c != null && contrast(c, LIGHT) >= 3 && contrast(c, DARK) >= 3 ? c : -1;
    }

    /** A colour, not black and not a grey: its channels apart by a sixth of their range at least. */
    private static boolean chromatic(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) >= 43;
    }

    /** WCAG's contrast ratio of two sRGB colours. */
    static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double luminance(int rgb) {
        double l = 0;
        double[] w = { 0.2126, 0.7152, 0.0722 };
        for (int i = 0; i < 3; i++) {
            double c = (rgb >> (16 - 8 * i) & 255) / 255.0;
            l += w[i] * (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
        }
        return l;
    }

    /** The key with the largest count; ties to the first in key order, so a measure never depends on hashing. */
    private static <K extends Comparable<K>> K most(Map<K, Integer> m) {
        K best = null;
        for (Map.Entry<K, Integer> e : new TreeMap<>(m).entrySet()) if (best == null || e.getValue() > m.get(best)) best = e.getKey();
        return best;
    }

    private static double median(List<Double> v) {
        List<Double> s = new ArrayList<>(v);
        s.sort(null);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2;
    }
}
