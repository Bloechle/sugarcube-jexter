/*
 * FormulaPass — the displayed formulas a model reads from a page, kept only where the page proves them.
 */
package sugarcube.jexter.assist;

import sugarcube.jexter.core.JxClock;
import sugarcube.jexter.ocd.model.*;

import java.text.Normalizer;
import java.util.*;

/**
 * A host's model pass reduced to formulas (doc/ANALYSIS.md § 8): the engine says which pages to ask and what to
 * send, the host asks its model, the engine takes the answers back. No model, no key, no network here.
 *
 * <ol>
 * <li>{@link #pages()} — the pages that set text in a maths font; no other page costs a call.</li>
 * <li>{@link #request(int)} — one page's question: the system prompt and the book's style table (the same for
 *     every page of the book: a cached prefix), then the page's AI view ({@link PageView}).</li>
 * <li>{@link #apply(Map, String)} — the answers, a {@link Tree} each: only its {@code eq} nodes are taken, and a
 *     formula is KEPT only when it names whole lines of the page, its LaTeX is written as MathML ({@link TexMath}),
 *     it draws the characters of those lines' glyphs and no other (both ways: nothing invented, nothing left
 *     out), and those lines sit in one paragraph. A kept formula
 *     becomes a {@code FORMULA} element in a structure of its own ({@link #STRUCTURE}, source MODEL), cut out of
 *     its paragraph; it keeps the lines' runs as its refs, so no word of the page is lost — the reflow writes the
 *     MathML, and the page's words as its text alternative. Everything else is the engine's structure,
 *     unchanged. A refused formula is said, with its reason, and leaves the page as it was.</li>
 * </ol>
 */
public final class FormulaPass {

    /** The id of the structure the pass writes, which becomes the document's default. */
    public static final String STRUCTURE = "model";

    /** An answer that places fewer of the page's words is not read (a confused answer, not a formula's fault). */
    public static final double COVERAGE_FLOOR = 0.5;

    /** One page's question: {@code system} and {@code book} are the same for every page of the book. */
    public record Request(int page, String system, String book, String text) {
        /** The user turn: the book's part, then the page's. */
        public String prompt() { return book + text; }
    }

    /** A formula left out, and why. */
    public record Refusal(int page, String latex, String why) {}

    /** What the answers gave: the pages read, the formulas kept and those refused. */
    public record Outcome(int pages, int kept, List<Refusal> refused) {}

    private final OCDDocument doc;
    private final Map<String, String> styles;

    public FormulaPass(OCDDocument doc) {
        this.doc = doc;
        this.styles = PageView.styles(doc);
    }

    /** The pages (0-based) that set text in a maths font. */
    public List<Integer> pages() {
        List<Integer> out = new ArrayList<>();
        for (int pi = 0; pi < doc.pageCount(); pi++) if (PageView.hasMathFont(doc, pi)) out.add(pi);
        return out;
    }

    /** The question for page {@code pi} (0-based). */
    public Request request(int pi) {
        return new Request(pi, Tree.PROMPT, "Style table of the book:\n" + PageView.styleTable(styles) + "\nThe page:\n", view(pi).text());
    }

    private PageView.View view(int pi) { return PageView.view(doc, pi, PageView.blocks(doc, pi), styles); }

    /**
     * Takes the answers (page, 0-based → the model's text) back: the kept formulas go into the {@link #STRUCTURE}
     * structure, made from the document's default one and made the default; {@code by} names the model. With
     * nothing kept the document is left as it was.
     */
    public Outcome apply(Map<Integer, String> answers, String by) {
        OCDStructure base = doc.defaultStructure();
        List<Refusal> refused = new ArrayList<>();
        if (base == null || base.root() == null) {
            answers.forEach((pi, a) -> refused.add(new Refusal(pi, "", "the document has no structure")));
            return new Outcome(answers.size(), 0, refused);
        }
        OCDStructNode root = copy(base.root());
        int kept = 0;
        for (var e : new TreeMap<>(answers).entrySet()) {
            int pi = e.getKey();
            PageView.View v = view(pi);
            Tree.Read read = Tree.read(e.getValue() == null ? "" : e.getValue(), v);
            if (read.coverage() < COVERAGE_FLOOR) { refused.add(new Refusal(pi, "", "the answer places " + Math.round(read.coverage() * 100) + " % of the page")); continue; }
            Map<String, OCDNode> byId = new HashMap<>();
            doc.page(pi).nodes().forEach(n -> { if (n.id() != null) byId.putIfAbsent(n.id(), n); });
            List<Tree.Node> eqs = new ArrayList<>();
            for (Tree.Node n : read.roots()) collect(n, eqs);
            for (Tree.Node eq : eqs) {
                String why = place(eq, v, pi, root, byId);
                if (why == null) kept++; else refused.add(new Refusal(pi, eq.latex, why));
            }
        }
        if (kept > 0) {
            doc.structures().removeIf(s -> STRUCTURE.equals(s.id()));
            doc.addStructure(new OCDStructure(STRUCTURE, "Model (formulas)", OCDStructure.Source.MODEL)
                    .by(by == null ? "" : by).at(JxClock.millis())
                    .how("the displayed formulas of a model's answer over the AI view (prompt " + Tree.FINGERPRINT + "), over the « " + base.id() + " » structure")
                    .root(root));
            doc.defaultStructureId(STRUCTURE);
        }
        return new Outcome(answers.size(), kept, refused);
    }

    private static void collect(Tree.Node n, List<Tree.Node> into) {
        if (n.type.equals("eq") && !n.latex.isBlank()) into.add(n);
        for (Tree.Node k : n.kids) collect(k, into);
    }

    /** Places one formula in {@code root}, or says why it cannot be. */
    private static String place(Tree.Node eq, PageView.View v, int pi, OCDStructNode root, Map<String, OCDNode> byId) {
        // whole lines only: a formula inside a line of prose is not a displayed one
        Map<String, Integer> named = new LinkedHashMap<>();
        for (String k : eq.keys) named.merge(k.substring(0, k.lastIndexOf(':')), 1, Integer::sum);
        if (named.isEmpty()) return "it names no words";
        List<OCDText> runs = new ArrayList<>();
        StringBuilder glyphs = new StringBuilder();
        for (var l : named.entrySet()) {
            PageView.ViewLine line = v.lines().get(l.getKey());
            if (l.getValue() != line.words().size()) return "it takes part of line " + l.getKey();
            runs.addAll(line.runs());
            for (OCDText t : line.runs()) glyphs.append(t.text());
            glyphs.append(String.join(" ", line.words()));
        }
        TexMath.Formula f;
        try { f = TexMath.block(eq.latex); }
        catch (IllegalArgumentException e) { return "its LaTeX is not written: " + e.getMessage(); }
        String invented = missing(f.symbols(), glyphs.toString());
        if (!invented.isEmpty()) return "it draws what its lines do not: " + invented;
        String lost = missing(glyphs.toString(), f.symbols() + f.decorations());
        if (!lost.isEmpty()) return "it leaves out what its lines draw: " + lost;

        // the paragraph holding the lines: the formula is cut out of it, before and after stay
        Set<String> ids = new HashSet<>();
        for (OCDText t : runs) ids.add(t.id());
        List<OCDStructNode> path = new ArrayList<>();
        if (!find(root, pi, ids, byId, path)) return "its lines are in no element of the structure";
        OCDStructNode holder = path.getLast();
        if (holder.type() != OCDStructNode.Type.PARAGRAPH || !holder.children().isEmpty()) return "its lines are in a " + holder.type().name().toLowerCase(Locale.ROOT) + ", not a paragraph";
        List<OCDStructNode.Ref> refs = new ArrayList<>();         // the paragraph's refs, down to runs where it shares one with the formula
        for (OCDStructNode.Ref r : holder.refs()) {
            OCDNode n = r.page() == pi ? byId.get(r.nodeId()) : null;
            List<OCDText> texts = n == null ? List.of() : n.stream().filter(OCDText.class::isInstance).map(OCDText.class::cast).toList();
            if (texts.stream().anyMatch(t -> ids.contains(t.id())) && !(n instanceof OCDText)) for (OCDText t : texts) refs.add(new OCDStructNode.Ref(pi, t.id()));
            else refs.add(r);
        }
        Set<String> placed = new HashSet<>();
        for (OCDStructNode.Ref r : refs) if (r.page() == pi && ids.contains(r.nodeId())) placed.add(r.nodeId());
        if (!placed.containsAll(ids)) return "its lines are not all in one paragraph";
        OCDStructNode before = new OCDStructNode(OCDStructNode.Type.PARAGRAPH), formula = new OCDStructNode(OCDStructNode.Type.FORMULA).math(f.mathml()),
                after = new OCDStructNode(OCDStructNode.Type.PARAGRAPH);
        for (OCDStructNode.Ref r : refs) {
            boolean in = r.page() == pi && ids.contains(r.nodeId());
            (in ? formula : formula.refs().isEmpty() ? before : after).refs().add(r);
        }
        if (path.size() < 2) return "its lines are the structure's root";
        OCDStructNode parent = path.get(path.size() - 2);
        int at = parent.children().indexOf(holder);
        parent.children().remove(at);
        List<OCDStructNode> in = new ArrayList<>();
        if (!before.refs().isEmpty()) in.add(before.lang(holder.lang()));
        in.add(formula);
        if (!after.refs().isEmpty()) in.add(after.lang(holder.lang()));
        parent.children().addAll(at, in);
        return null;
    }

    /** The path from {@code n} down to the element holding the first of {@code ids}. */
    private static boolean find(OCDStructNode n, int pi, Set<String> ids, Map<String, OCDNode> byId, List<OCDStructNode> path) {
        path.add(n);
        for (OCDStructNode.Ref r : n.refs()) {
            if (r.page() != pi) continue;
            OCDNode node = byId.get(r.nodeId());
            if (node != null && node.stream().anyMatch(x -> x instanceof OCDText t && ids.contains(t.id()))) return true;
        }
        for (OCDStructNode c : n.children()) if (find(c, pi, ids, byId, path)) return true;
        path.removeLast();
        return false;
    }

    // ── the symbols a formula draws, against the page's glyphs ───────────────────────────────────────────

    /** Drawn by every formula, whatever its glyphs say: punctuation and the fences a font maps its own way. */
    private static final String FREE = "()[]{},.;:=+-/|!";

    /** The characters of {@code drawn} that {@code page} does not have, folded so one symbol's two
     *  codepoints count as one (· ⋅, | ∣, ε ϵ…), and an overlaid slash composes its base (≠ from = and the slash). */
    static String missing(String drawn, String page) {
        Set<Integer> have = new HashSet<>();
        String p = Normalizer.normalize(page, Normalizer.Form.NFKC);
        p.codePoints().map(FormulaPass::fold).forEach(have::add);
        if (p.indexOf('̸') >= 0)
            for (int c : new HashSet<>(have)) {
                String composed = Normalizer.normalize(new String(Character.toChars(c)) + "̸", Normalizer.Form.NFC);
                if (composed.codePointCount(0, composed.length()) == 1) have.add(fold(composed.codePointAt(0)));
            }
        StringBuilder out = new StringBuilder();
        Normalizer.normalize(drawn, Normalizer.Form.NFKC).codePoints().map(FormulaPass::fold).distinct().forEach(c -> {
            if (!Character.isWhitespace(c) && Character.getType(c) != Character.NON_SPACING_MARK && FREE.indexOf(c) < 0 && !have.contains(c)) out.appendCodePoint(c);
        });
        return out.toString();
    }

    private static int fold(int c) {
        return switch (c) {
            case '⋅', '∙' -> '·';
            case '−', '–' -> '-';
            case '∣' -> '|';
            case '∥' -> '‖';
            case 'ϵ' -> 'ε';
            case 'ϕ' -> 'φ';
            case 'ϑ' -> 'θ';
            case 'ϖ' -> 'π';
            case 'ϱ' -> 'ρ';
            case 'ς' -> 'σ';
            case '∖' -> '\\';
            case '′' -> '\'';
            case '⟨', '〈' -> '<';
            case '⟩', '〉' -> '>';
            default -> c;
        };
    }

    private static OCDStructNode copy(OCDStructNode n) {
        OCDStructNode c = new OCDStructNode(n.type()).level(n.level()).colSpan(n.colSpan()).rowSpan(n.rowSpan()).ordered(n.ordered())
                .header(n.header()).text(n.text()).lang(n.lang()).alt(n.alt()).math(n.math());
        c.refs().addAll(n.refs());
        for (OCDStructNode k : n.children()) c.add(copy(k));
        return c;
    }
}
