package sugarcube.jexter.ocd.analysis;

import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxJson;
import sugarcube.jexter.ocd.analysis.Segmenter.Block;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDStructure;
import sugarcube.jexter.ocd.model.OCDText;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * What the caller says a text STYLE is: the rules that map a block's typography to its role in the logical tree,
 * over the heuristic's verdict. A layout program sets every heading of one level in one style, so a book's
 * structure is often stated in a few lines — « the 18 pt bold is a chapter, the blue 11 pt a section, the 7 pt is
 * the margin's stamp » — where the heuristic has to guess from recurrence and may guess wrong.
 *
 * <p>A rule is {@code selector=role}; rules are separated by {@code ;}, and the first one that matches a block
 * decides. A selector is one or more conditions, all of which must hold for the block's DOMINANT style (the run
 * style carrying most of its characters):
 *
 * <ul>
 *   <li>{@code 14pt} — that size, within half a point; {@code 12-16pt} — a range, inclusive;</li>
 *   <li>{@code bold} · {@code regular} — the weight; {@code italic} · {@code upright} — the slant;</li>
 *   <li>{@code font:Minion} — a font whose name contains that text (case aside; a subset's {@code ABCDEF+} prefix
 *       ignored);</li>
 *   <li>{@code #1f4e79} — that text colour;</li>
 *   <li>{@code *} — any block.</li>
 * </ul>
 *
 * <p>The roles: {@code h1}…{@code h6} (a heading of that level, whatever its length or recurrence), {@code p} (body
 * text, never a heading), {@code skip} (no part of the text: a stamp, a watermark, a label — gone from the reading
 * targets, still on the page), {@code auto} (the heuristic judges, as without rules). Example:
 * {@code 18pt bold=h1; #1f4e79 11pt=h2; 7pt=skip}.
 *
 * <p><b>The rules ARE the structure.</b> A block no rule names is body text (running furniture still left out), so
 * what comes out is what the rules say and nothing the heuristic guessed besides; a last rule {@code *=auto} hands
 * the unnamed blocks to the heuristic instead. The rules' tree becomes the document's own, over a tag tree or
 * bookmarks: a caller who states them means them. To write them, the {@code styles} target lists the document's
 * styles — each with a selector that names it, how much text it sets, a sample and the role the tree gives it now
 * ({@link #table}) — and the current verdict as one rule string, to edit and send back.
 * Geometry-first still holds: a rule reads the typography of a block the geometry already built, never its words.
 */
public final class StyleRoles {

    /** A block's dominant style: the font's name (its subset prefix dropped), size (to ½ pt), weight, slant and
     *  colour of the run style carrying most of its characters.
     *
     * @param font   the font's name
     * @param size   the size, to the half point
     * @param bold   whether bold
     * @param italic whether italic
     * @param color  the colour, {@code #rrggbb}
     */
    public record Style(String font, double size, boolean bold, boolean italic, String color) {

        /** The selector that names this style alone: {@code font:… 11pt bold #1f4e79}.
         *
         * @return the selector
         */
        public String selector() {
            String s = size == Math.rint(size) ? String.valueOf((long) size) : String.valueOf(size);
            return "font:" + font.replace(' ', '_') + " " + s + "pt " + (bold ? "bold" : "regular") + " "
                    + (italic ? "italic" : "upright") + " " + color;
        }
    }

    /** One rule: the conditions a style must meet and the role it then takes. */
    private record Rule(String font, double min, double max, Boolean bold, Boolean italic, String color, String role) {
        boolean matches(Style s) {
            return (font == null || s.font().toLowerCase(Locale.ROOT).contains(font))
                    && s.size() >= min && s.size() <= max
                    && (bold == null || bold == s.bold())
                    && (italic == null || italic == s.italic())
                    && (color == null || color.equals(s.color()));
        }
    }

    /** No rules: the heuristic alone. */
    public static final StyleRoles NONE = new StyleRoles(List.of(), "");

    private static final double HALF = 0.5;     // a size condition's tolerance: sizes are read to the half point

    private final List<Rule> rules;
    private final String text;

    private StyleRoles(List<Rule> rules, String text) {
        this.rules = rules;
        this.text = text;
    }

    /** The rules a conversion states ({@link ConvertOptions#STYLE_ROLES}).
     *
     * @param o the options
     * @return the rules, {@link #NONE} when none
     * @throws IllegalArgumentException a rule that does not parse, said with the reason
     */
    public static StyleRoles of(ConvertOptions o) {
        return o == null ? NONE : parse(o.get(ConvertOptions.STYLE_ROLES));
    }

    /** Parses {@code selector=role; …}.
     *
     * @param spec the rules
     * @return the rules, {@link #NONE} for a blank spec
     * @throws IllegalArgumentException a rule that does not parse, said with the reason
     */
    public static StyleRoles parse(String spec) {
        if (spec == null || spec.isBlank()) return NONE;
        List<Rule> rules = new ArrayList<>();
        for (String one : spec.split(";")) {
            if (one.isBlank()) continue;
            int eq = one.lastIndexOf('=');
            if (eq < 0) throw bad(one, "a rule is selector=role");
            String role = one.substring(eq + 1).trim().toLowerCase(Locale.ROOT);
            if (!role.matches("h[1-6]|p|skip|auto")) throw bad(one, "the role is h1 to h6, p, skip or auto");
            String font = null, color = null;
            double min = 0, max = Double.MAX_VALUE;
            Boolean bold = null, italic = null;
            String[] tokens = one.substring(0, eq).trim().split("\\s+");
            if (tokens.length == 1 && tokens[0].isEmpty()) throw bad(one, "no condition (* for any block)");
            for (String t : tokens) {
                String k = t.toLowerCase(Locale.ROOT);
                if (k.equals("*")) continue;
                if (k.startsWith("font:") && k.length() > 5) font = k.substring(5).replace('_', ' ');
                else if (k.matches("#[0-9a-f]{6}")) color = k;
                else if (k.equals("bold") || k.equals("regular")) bold = k.equals("bold");
                else if (k.equals("italic") || k.equals("upright")) italic = k.equals("italic");
                else if (k.matches("\\d+(\\.\\d+)?pt")) {
                    double v = Double.parseDouble(k.substring(0, k.length() - 2));
                    min = v - HALF; max = v + HALF;
                } else if (k.matches("\\d+(\\.\\d+)?-\\d+(\\.\\d+)?pt")) {
                    String[] r = k.substring(0, k.length() - 2).split("-");
                    min = Double.parseDouble(r[0]); max = Double.parseDouble(r[1]);
                    if (min > max) throw bad(one, "a size range runs from the smaller to the larger");
                } else throw bad(one, "« " + t + " » is no condition (a size 14pt or 12-16pt, bold, regular, italic, "
                        + "upright, font:name, #rrggbb or *)");
            }
            rules.add(new Rule(font, min, max, bold, italic, color, role));
        }
        return rules.isEmpty() ? NONE : new StyleRoles(List.copyOf(rules), spec.trim());
    }

    private static IllegalArgumentException bad(String rule, String why) {
        return new IllegalArgumentException("styleRoles: « " + rule.trim() + " »: " + why);
    }

    /** Whether any rule is stated.
     *
     * @return false for {@link #NONE}
     */
    public boolean any() { return !rules.isEmpty(); }

    /** The rules as the caller wrote them.
     *
     * @return the spec
     */
    public String text() { return text; }

    /** The role the rules give the block: the first matching rule's {@code h1}…{@code h6}, {@code p} or
     *  {@code skip}; {@code p} when none names it; null — the heuristic judges — when there are no rules or the
     *  matching rule says {@code auto}.
     *
     * @param b   the block
     * @param doc its document
     * @return the role, or null
     */
    String role(Block b, OCDDocument doc) {
        if (rules.isEmpty()) return null;
        Style s = styleOf(b, doc);
        if (s == null) return "p";
        for (Rule r : rules) if (r.matches(s)) return r.role().equals("auto") ? null : r.role();
        return "p";
    }

    /** A block's dominant style, or null when it sets no character. */
    static Style styleOf(Block b, OCDDocument doc) {
        Map<Style, Integer> chars = new HashMap<>();
        for (Segmenter.Line ln : b.lines)
            for (OCDText t : ln.runs) {
                int n = t.count();
                if (n == 0 || t.text() == null || t.text().isBlank()) continue;
                OCDFont f = t.fontId() == null ? null : doc.findFont(t.fontId());
                String name = f == null ? "" : f.name() != null ? f.name() : f.family() != null ? f.family() : "";
                name = name.replaceFirst("^[A-Z]{6}\\+", "");
                Style s = new Style(name, Math.round(t.fontSize() * 2) / 2.0, f != null && f.isBold(), f != null && f.isItalic(),
                        String.format(Locale.ROOT, "#%06x", t.fill() & 0xFFFFFF));
                chars.merge(s, n, Integer::sum);
            }
        return chars.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    // ── the document's styles, for whoever writes the rules ────────────────────

    /** One style of the document: how much text it sets, where, a sample, and the role the tree gives it now.
     *
     * @param style  the style
     * @param blocks the blocks set in it
     * @param chars  their characters
     * @param pages  the pages it appears on (1-based)
     * @param role   the role the default structure gives most of its blocks: {@code h1}…{@code h6}, {@code p},
     *               {@code item}, {@code caption}, {@code cell}…, or {@code skip} when it holds none of them
     * @param sample the text of its first block, cut at 80 characters
     */
    public record Entry(Style style, int blocks, int chars, List<Integer> pages, String role, String sample) {}

    /** The document's styles, the ones setting most text first.
     *
     * @param doc an analysed document
     * @return its styles
     */
    public static List<Entry> table(OCDDocument doc) {
        Map<String, String> roleById = new HashMap<>();
        OCDStructure st = doc.defaultStructure();
        if (st != null && st.root() != null) roles(st.root(), null, roleById, 0);
        Map<Style, int[]> counts = new LinkedHashMap<>();
        Map<Style, TreeSet<Integer>> pages = new HashMap<>();
        Map<Style, Map<String, Integer>> votes = new HashMap<>();
        Map<Style, String> sample = new HashMap<>();
        for (List<Block> page : StructureBuilder.orderedBlocksByPage(doc).values())
            for (Block b : page) {
                Style s = styleOf(b, doc);
                if (s == null) continue;
                int[] c = counts.computeIfAbsent(s, k -> new int[2]);
                c[0]++;
                c[1] += b.text().length();
                pages.computeIfAbsent(s, k -> new TreeSet<>()).add(b.page + 1);
                String role = b.nodeIds.isEmpty() ? null : roleById.get(b.page + ":" + b.nodeIds.get(0));
                votes.computeIfAbsent(s, k -> new HashMap<>()).merge(role == null ? "skip" : role, 1, Integer::sum);
                sample.putIfAbsent(s, b.text().length() > 80 ? b.text().substring(0, 79) + "…" : b.text());
            }
        List<Entry> out = new ArrayList<>();
        for (var e : counts.entrySet()) {
            Style s = e.getKey();
            Map<String, Integer> v = votes.get(s);
            if (v.size() > 1) v.remove("skip");               // left out only when none of its text is in the tree
            String role = v.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("skip");
            out.add(new Entry(s, e.getValue()[0], e.getValue()[1], List.copyOf(pages.get(s)), role, sample.get(s)));
        }
        out.sort((a, b) -> Integer.compare(b.chars(), a.chars()));
        return out;
    }

    /** The tree's present verdict as {@code styleRoles}: a rule for each style it reads as a heading or leaves out
     *  of the text (body text is what no rule names), the larger first. Sent back, it rebuilds the same headings;
     *  edited, it says what to change.
     *
     * @param doc an analysed document
     * @return the rules
     */
    public static String rules(OCDDocument doc) {
        List<Entry> t = new ArrayList<>(table(doc));
        t.sort((a, b) -> Double.compare(b.style().size(), a.style().size()));
        StringBuilder sb = new StringBuilder();
        for (Entry e : t)
            if (e.role().startsWith("h") || e.role().equals("skip"))
                sb.append(sb.isEmpty() ? "" : "; ").append(e.style().selector()).append('=').append(e.role());
        return sb.toString();
    }

    /** Each referenced node's role, keyed {@code page:id}: a heading's level, else the nearest block's type. */
    private static void roles(OCDStructNode n, String inherited, Map<String, String> out, int depth) {
        if (depth > 256) return;
        String role = switch (n.type()) {
            case HEADING -> "h" + n.headingLevel();
            case PARAGRAPH -> inherited != null && !inherited.startsWith("h") ? inherited : "p";
            case DOCUMENT, SECTION, SPAN, OTHER -> inherited;
            default -> n.type().name().toLowerCase(Locale.ROOT);
        };
        for (OCDStructNode.Ref r : n.refs()) out.putIfAbsent(r.page() + ":" + r.nodeId(), role == null ? "p" : role);
        for (OCDStructNode c : n.children()) roles(c, n.type() == OCDStructNode.Type.HEADING ? null : role, out, depth + 1);
    }

    /** The {@code styles} target: the document's styles as JSON — {@code {"rules", "styles":[{"selector", "font",
     *  "size", "bold", "italic", "color", "blocks", "chars", "pages", "role", "sample"}…]}} — so a caller can take
     *  the present verdict ({@link #rules}) or a selector, give roles and convert again with {@code styleRoles}.
     *
     * @param doc an analysed document
     * @param out where the JSON goes
     * @param opt the options (unused)
     * @throws IOException the stream's
     */
    public static void write(OCDDocument doc, OutputStream out, ConvertOptions opt) throws IOException {
        List<Object> styles = new ArrayList<>();
        for (Entry e : table(doc)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("selector", e.style().selector());
            m.put("font", e.style().font());
            m.put("size", e.style().size());
            m.put("bold", e.style().bold());
            m.put("italic", e.style().italic());
            m.put("color", e.style().color());
            m.put("blocks", e.blocks());
            m.put("chars", e.chars());
            m.put("pages", new ArrayList<Object>(e.pages()));
            m.put("role", e.role());
            m.put("sample", e.sample());
            styles.add(m);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("rules", rules(doc));
        root.put("styles", styles);
        out.write(JxJson.write(root).getBytes(StandardCharsets.UTF_8));
    }
}
