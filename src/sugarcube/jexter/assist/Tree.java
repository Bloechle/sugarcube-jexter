/*
 * Tree — a model's answer over the AI view's ids, read back (doc/ANALYSIS.md § 8).
 */
package sugarcube.jexter.assist;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The structure a model answers over a {@link PageView}: a tree, one node per line, whose leaves name the page's
 * words by id ({@code b7}, {@code b7.2}, {@code b7.2:3-9}, {@code b7.2-5}). The model never writes the page's
 * words: a line naming an id the page does not have is refused, a word is used once, and what the answer leaves
 * out is the caller's to put back. A displayed formula is an {@code eq} node carrying the model's LaTeX.
 */
public final class Tree {

    private Tree() { }

    public static final String PROMPT = """
            You rebuild the logical structure of one page of a document for a reflowable e-book. You never write the \
            page's words: you point at them by id, and the engine writes them.
            The page comes as its AI view: one line per text line — its id (b7.1, its next lines .2, .3 …), its place \
            on a 0–100 grid from the top left (x,y,width), its style (the book's style table, S1 the body), its text with \
            the marks the engine knows: **bold**, *italic*, $maths font$, ^{raised}, _{lowered}, |x| where a column gap \
            opens at x. A picture or a drawing is one line; « rules » lists the page's rules (H y:x0-x1, V x:y0-y1).
            After the style, a block's first line may carry the engine's decision: =h2 is GIVEN (the document's own \
            tags or bookmarks): write that node as given; ~li is the engine's GUESS from the layout: keep it or correct it. \
            When the headings are given (bookmarks), no other block is a heading: a « Definition 12 » or a « Satz 3 » \
            opening a block is a label, inside its p.
            A line or block that is mostly maths ($…$) is a displayed formula: write it as eq with its LaTeX.
            Answer with the tree only, once, from its first node to its last: no comment, no second version.
            One node per line, two spaces of indent per level of nesting:
              h1 … h6 <refs>        a heading
              p <refs>              a paragraph (it may run over several blocks, or be part of one)
              ul / ol               a list; its children: li <refs> (a li may hold a nested ul / ol)
              fig <refs>            a picture or drawing, with the words drawn in it; its child: cap <refs>
              tbl cols=N head=H     a table, H header rows; one child per row: <line id> <cells>, the cells as word
                                    ranges of that line split by | (1|2-3|4-); or a row over several lines: row, its
                                    children cell <refs>
              eq <refs> $LaTeX$     a displayed formula, written in LaTeX from what you see
              code <refs> · note <refs> (a footnote) · skip <refs> (a running head, a page number, a stray mark)
            <refs> are comma-separated, in reading order: b7 (a whole block), b7.2 (one line), b7.2-5 (its lines 2 to 5),
            b7.2:3-9 (words 3 to 9 of line 2; 3- to the end of the line). Use every word once at most; a word you leave out is put back by the engine.
            Follow the order a person reads in. Emphasis is not asked: the engine takes it from the fonts.""";

    /** The prompt's fingerprint: an answer recorded for one prompt is replayed only for that prompt. */
    public static final String FINGERPRINT = String.format("%08x", PROMPT.hashCode());

    static final Set<String> TYPES = Set.of("h1", "h2", "h3", "h4", "h5", "h6", "p", "ul", "ol", "li", "fig", "cap", "tbl", "row", "cell", "eq", "code", "note", "skip");

    /** b7 · b7.2 · b7.2:3-9 (words; 3- to the end) · b7.2-5 or b7.2-b7.5 (lines 2 to 5, what a model writes for
     *  a run of lines of one block). */
    static final Pattern REF = Pattern.compile("(b\\d+)(?:\\.(\\d+)(?::(\\d+)-(\\d*)|-(?:b\\d+\\.)?(\\d+))?)?");

    /** One node of the tree: its type, the words it holds (keys {@code b7.2:5}), for a table row its cells, for a
     *  formula its LaTeX, for a table its header rows. */
    public static final class Node {
        public String type;
        public final List<String> keys = new ArrayList<>();
        public final List<List<String>> cells = new ArrayList<>();
        public final List<Node> kids = new ArrayList<>();
        public String latex = "";
        public int head;

        Node(String type) { this.type = type; }

        /** Every word key of the node and of its descendants. */
        public List<String> allKeys() {
            List<String> all = new ArrayList<>(keys);
            for (List<String> c : cells) all.addAll(c);
            for (Node k : kids) all.addAll(k.allKeys());
            return all;
        }
    }

    /** An answer read back: its top nodes, every word key placed (with how often it was named), the lines refused
     *  (an unknown id, a line that is no node, a first tree a model started over from), the words named twice,
     *  and the share of the page's words placed. */
    public record Read(List<Node> roots, Map<String, Integer> used, int refused, int twice, double coverage) {}

    /** The page's words for these keys, joined by a space. */
    public static String words(List<String> keys, PageView.View v) {
        StringBuilder b = new StringBuilder();
        for (String k : keys) {
            int at = k.lastIndexOf(':');
            PageView.ViewLine l = v.lines().get(k.substring(0, at));
            b.append(b.length() == 0 ? "" : " ").append(l.words().get(Integer.parseInt(k.substring(at + 1)) - 1));
        }
        return b.toString();
    }

    /** Reads {@code answer} over the page {@code v}. A model that thinks aloud and starts over is read from its
     *  last tree. */
    public static Read read(String answer, PageView.View v) {
        Map<String, Integer> used = new HashMap<>();          // word key → times used
        int[] counts = new int[2];                            // lines refused, words used twice
        List<Node> roots = new ArrayList<>();
        Deque<Node> stack = new ArrayDeque<>();
        List<String> rows = new ArrayList<>(List.of(answer.split("\\R")));
        for (int i = rows.size() - 1; i > 0; i--)
            if (prose(rows.get(i)) && rows.subList(i + 1, rows.size()).stream().anyMatch(r -> !r.isBlank() && !prose(r))) {
                rows = rows.subList(i + 1, rows.size());
                counts[0]++;
                break;
            }
        for (String raw : rows) {
            if (raw.isBlank()) continue;
            int depth = (raw.length() - raw.stripLeading().length()) / 2;
            Node n = node(raw.strip(), v, used, counts);
            if (n == null) { counts[0]++; continue; }
            while (stack.size() > depth) stack.pop();
            if (stack.isEmpty()) roots.add(n); else stack.peek().kids.add(n);
            stack.push(n);
        }
        int total = 0, placed = 0;
        for (PageView.ViewLine l : v.lines().values()) {
            total += l.words().size();
            for (int i = 1; i <= l.words().size(); i++) if (used.containsKey(l.id() + ":" + i)) placed++;
        }
        return new Read(roots, used, counts[0], counts[1], total == 0 ? 1 : placed / (double) total);
    }

    /** The given decisions applied over the model's tree: a heading where the headings are given (bookmarks) but
     *  this block is none becomes a paragraph; a block given as a heading is that heading. Returns how many nodes
     *  were put back. */
    public static int enforce(Node n, PageView.View v) {
        int changed = 0;
        Set<String> blocks = new LinkedHashSet<>();
        for (String k : n.keys) blocks.add(k.substring(0, k.indexOf('.')));
        String given = blocks.size() == 1 ? v.given().get(blocks.iterator().next()) : null;
        boolean heading = n.type.matches("h[1-6]");
        if (given != null && given.matches("h[1-6]") && !n.type.equals(given) && (heading || n.type.equals("p"))) { n.type = given; changed++; }
        else if (heading && v.given().containsKey("*") && (given == null || !given.matches("h[1-6]"))) { n.type = "p"; changed++; }
        for (Node k : n.kids) changed += enforce(k, v);
        return changed;
    }

    /** One line of the answer as a node, its refs checked against the page: an unknown id, or a line that is no
     *  node, is refused (null). */
    static Node node(String line, PageView.View v, Map<String, Integer> used, int[] counts) {
        String latex = "";
        int dollar = line.indexOf('$');
        if (dollar >= 0) { latex = line.substring(dollar).replaceAll("^\\$+|\\$+$", "").strip(); line = line.substring(0, dollar).strip(); }
        String[] parts = line.split("\\s+", 2);
        String type = parts[0].toLowerCase(Locale.ROOT), rest = parts.length > 1 ? parts[1] : "";
        Node n;
        if (TYPES.contains(type)) n = new Node(type);
        else if (REF.matcher(type).matches()) {                // a table row: <line id> <cells>
            n = new Node("tr");
            String[] lr = parts[0].split("\\.");
            if (lr.length != 2 || !v.lines().containsKey(parts[0])) return null;
            PageView.ViewLine l = v.lines().get(parts[0]);
            for (String c : rest.split("\\|", -1)) {
                List<String> cell = new ArrayList<>();
                String cs = c.strip();
                if (!cs.isEmpty()) {
                    String[] ab = cs.split("-", -1);
                    try {
                        int a = Integer.parseInt(ab[0].strip()), z = ab.length < 2 ? a : ab[1].isBlank() ? l.words().size() : Integer.parseInt(ab[1].strip());
                        if (a < 1 || z < a) return null;
                        for (int i = a; i <= Math.min(z, l.words().size()); i++) use(l.id() + ":" + i, cell, used, counts);
                    } catch (NumberFormatException e) { return null; }
                }
                n.cells.add(cell);
            }
            return n;
        } else return null;
        n.latex = latex;
        if (type.equals("tbl")) {
            Matcher h = Pattern.compile("head=(\\d+)").matcher(rest);
            if (h.find()) n.head = Integer.parseInt(h.group(1));
            return n;
        }
        for (String ref : rest.split("[,\\s]+")) {
            if (ref.isBlank()) continue;
            Matcher m = REF.matcher(ref);
            if (!m.matches()) return null;
            List<PageView.ViewLine> ls = new ArrayList<>();
            if (m.group(2) == null) { for (PageView.ViewLine l : v.lines().values()) if (l.id().startsWith(m.group(1) + ".")) ls.add(l); if (ls.isEmpty() && !v.blocks().containsKey(m.group(1))) return null; }
            else if (m.group(5) != null) {                    // a run of lines
                for (int ln = Integer.parseInt(m.group(2)); ln <= Integer.parseInt(m.group(5)); ln++) {
                    PageView.ViewLine l = v.lines().get(m.group(1) + "." + ln);
                    if (l == null) return null;
                    ls.add(l);
                }
            }
            else if (v.lines().containsKey(m.group(1) + "." + m.group(2))) ls.add(v.lines().get(m.group(1) + "." + m.group(2)));
            else return null;
            for (PageView.ViewLine l : ls) {
                int a = m.group(3) == null ? 1 : Integer.parseInt(m.group(3));
                int z = m.group(3) == null || m.group(4).isEmpty() ? l.words().size() : Integer.parseInt(m.group(4));
                if (a < 1 || z < a) return null;                  // words count from 1
                for (int i = a; i <= Math.min(z, l.words().size()); i++) use(l.id() + ":" + i, n.keys, used, counts);
            }
        }
        return n;
    }



    /** A line of words, not a node: no node type, no id, first. */
    static boolean prose(String line) {
        String t = line.strip();
        if (t.isEmpty()) return false;
        String first = t.split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        return !TYPES.contains(first) && !REF.matcher(first).matches();
    }

    static void use(String key, List<String> into, Map<String, Integer> used, int[] counts) {
        if (used.merge(key, 1, Integer::sum) > 1) { counts[1]++; return; }
        into.add(key);
    }
}
