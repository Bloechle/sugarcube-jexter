/*
 * Formulas — the displayed formulas a page sets, found by their fonts and their place, kept as the page draws them.
 */
package sugarcube.jexter.ocd.analysis;

import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.ocd.model.*;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Marks the displayed formulas of the outline and heuristic structures as {@code FORMULA} elements, so the reflow
 * draws each as the page draws it (a vector cut of its region) instead of a run of flattened words: a fraction,
 * a sum with its limits, a matrix or a mapping over three lines only reads as itself.
 *
 * <p>A formula is found the way the eye finds it: paragraphs set mostly in a maths font ({@link #SEED}, a TeX
 * math font or a name that says maths), gathered with their neighbours in reading order while they stay close
 * — a seed within {@link #GAP} lines of the region, a fragment (a symbol, a few words with any maths) set on the
 * region's own lines — while the region stays {@link #REGION} maths. The pieces a TeX formula is cut into by the segmenter — « → », « R² », « (x₀ : ⋯ : xₙ) » —
 * come back together. A region with too little maths ({@link #MIN_MATH} characters) stays text, and so does a
 * single paragraph that reads as it is drawn — one baseline, one size, no rule: Unicode says it all, and as
 * text it reflows. No lexicon:
 * fonts and geometry only. A FORMULA keeps the refs of what it gathers, so no word is lost (the reflow writes them
 * as its text alternative); a host's model pass may later give it MathML ({@code assist.FormulaPass}). A tagged
 * PDF's own tree is left as tagged.
 */
public final class Formulas {

    private Formulas() {}

    static final double SEED = 0.4;      // a paragraph this much in a maths font is a formula's
    static final double REGION = 0.3;    // a region gathered round a seed, its pieces on its lines counted: this much maths
    static final double GAP = 1.5;       // lines of white a formula's pieces may stand apart
    static final int MIN_MATH = 4;       // a region with fewer maths characters is a symbol in the text, not a formula
    static final int FRAGMENT = 60;      // characters: what a piece set on a formula's line may hold

    /** A font named as maths fonts are named (TeX's, AMS's, Symbol). */
    public static final Pattern MATH_NAME = Pattern.compile("(?i).*(cmmi|cmsy|cmex|msam|msbm|math|symbol|esint|stmary|eufm|rsfs).*");

    /** Whether text in {@code f} is set as maths. */
    public static boolean isMathFont(OCDFont f) {
        return f != null && (f.isTexMath() || f.name() != null && MATH_NAME.matcher(f.name()).matches());
    }

    /** Marks the formulas of the outline and heuristic structures. */
    public static void place(OCDDocument doc) {
        Map<String, OCDNode> byKey = new HashMap<>();
        for (int pi = 0; pi < doc.pageCount(); pi++) {
            int p = pi;
            doc.page(pi).nodes().forEach(n -> { if (n.id() != null) byKey.putIfAbsent(p + ":" + n.id(), n); });
        }
        for (OCDStructure st : doc.structures())
            if (("outline".equals(st.id()) || "heuristic".equals(st.id())) && st.root() != null) walk(doc, st.root(), byKey);
    }

    /** One paragraph as a formula's piece: its page, its ink, its characters, how many in a maths font, its size. */
    private record Piece(int page, JxRect box, int chars, int math, double size) {
        double share() { return chars == 0 ? 0 : math / (double) chars; }
    }

    private static void walk(OCDDocument doc, OCDStructNode n, Map<String, OCDNode> byKey) {
        List<OCDStructNode> kids = n.children();
        List<Piece> pieces = new ArrayList<>();
        for (OCDStructNode k : kids) pieces.add(piece(doc, k, byKey));
        for (int i = 0; i < kids.size(); i++) {
            Piece s = pieces.get(i);
            if (s == null || s.share() < SEED) continue;
            int from = i, to = i;
            JxRect box = s.box();
            double line = s.size();
            while (to + 1 < kids.size() && joins(pieces.get(to + 1), s.page(), box, line)) { to++; box = box.union(pieces.get(to).box()); line = Math.max(line, pieces.get(to).size()); }
            while (from - 1 >= 0 && sameLines(pieces.get(from - 1), s.page(), box)) { from--; box = box.union(pieces.get(from).box()); }
            int chars = 0, math = 0;
            for (int j = from; j <= to; j++) { chars += pieces.get(j).chars(); math += pieces.get(j).math(); }
            if (math < MIN_MATH || math < REGION * chars || from == to && flat(doc, kids.get(from), box, byKey)) { i = to; continue; }
            OCDStructNode f = new OCDStructNode(OCDStructNode.Type.FORMULA).lang(kids.get(from).lang());
            for (int j = from; j <= to; j++) f.refs().addAll(kids.get(j).refs());
            for (int j = to; j >= from; j--) { kids.remove(j); pieces.remove(j); }
            kids.add(from, f);
            pieces.add(from, null);
            i = from;
        }
        for (OCDStructNode k : kids) if (k.type() != OCDStructNode.Type.FORMULA) walk(doc, k, byKey);
    }

    /** One paragraph that reads as it is drawn: one baseline, one size, no rule in it. Its text says it all, and
     *  as text it reflows; a layout in two dimensions (lines, scripts, a fraction's bar, a radical) is drawn, and
     *  so is a formula the segmenter cut in pieces (as text, its pieces would read apart). */
    private static boolean flat(OCDDocument doc, OCDStructNode k, JxRect box, Map<String, OCDNode> byKey) {
        int page = k.refs().get(0).page();
        double base = Double.NaN, size = Double.NaN;
        for (OCDStructNode.Ref r : k.refs()) {
            OCDNode node = byKey.get(page + ":" + r.nodeId());
            if (node == null) continue;
            for (OCDText t : node.stream().filter(OCDText.class::isInstance).map(OCDText.class::cast).toList()) {
                if (t.text() == null || t.text().isBlank() || t.isInvisible()) continue;
                double y = t.transform().apply(0, 0).y();
                if (Double.isNaN(base)) { base = y; size = t.fontSize(); continue; }
                if (Math.abs(y - base) > 0.1 * size || Math.abs(t.fontSize() - size) > 0.05 * size) return false;
            }
        }
        JxRect reach = box.inflate(3, 3);
        return doc.page(page).paths().noneMatch(p -> !p.ink().isEmpty() && reach.contains(p.ink()));
    }

    /** A paragraph with no children, all on one page, as a piece; anything else is none. */
    private static Piece piece(OCDDocument doc, OCDStructNode k, Map<String, OCDNode> byKey) {
        if (k.type() != OCDStructNode.Type.PARAGRAPH || !k.children().isEmpty() || k.refs().isEmpty()) return null;
        int page = k.refs().get(0).page(), chars = 0, math = 0;
        JxRect box = JxRect.EMPTY;
        Map<Double, Integer> sizes = new HashMap<>();
        for (OCDStructNode.Ref r : k.refs()) {
            if (r.page() != page) return null;
            OCDNode node = byKey.get(page + ":" + r.nodeId());
            if (node == null) continue;
            for (OCDText t : node.stream().filter(OCDText.class::isInstance).map(OCDText.class::cast).toList()) {
                if (t.text() == null || t.isInvisible()) continue;
                int c = (int) t.text().codePoints().filter(cp -> !Character.isWhitespace(cp)).count();
                if (c == 0) continue;
                chars += c;
                if (isMathFont(doc.font(t.fontId()))) math += c;
                box = box.union(t.bounds());
                sizes.merge(t.fontSize(), c, Integer::sum);
            }
        }
        if (chars == 0) return null;
        double size = Collections.max(sizes.entrySet(), Map.Entry.comparingByValue()).getKey();
        return new Piece(page, box, chars, math, size);
    }

    /** A piece after the region joins it: a maths piece close below or beside it, or a small piece on its lines. */
    private static boolean joins(Piece p, int page, JxRect box, double line) {
        if (p == null || p.page() != page) return false;
        if (p.share() >= SEED && gap(p.box(), box) <= GAP * line) return true;
        return sameLines(p, page, box);
    }

    /** A small piece (a symbol, a few words with any maths) set on the region's own lines. */
    private static boolean sameLines(Piece p, int page, JxRect box) {
        if (p == null || p.page() != page || p.chars() > FRAGMENT) return false;
        if (p.math() == 0 && p.chars() > 3) return false;
        double overlap = Math.min(p.box().maxY(), box.maxY()) - Math.max(p.box().minY(), box.minY());
        return overlap >= 0.5 * p.box().height();
    }

    /** The vertical white between two boxes (0 when they share a line). */
    private static double gap(JxRect a, JxRect b) {
        return Math.max(0, Math.max(a.minY() - b.maxY(), b.minY() - a.maxY()));
    }
}
