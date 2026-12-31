package sugarcube.jexter.ocd.model;

import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxText;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A flat lookup from a content reference {@code (page, node id)} to its {@link OCDNode},
 * built once by walking every page's node tree (groups recursed). The logical
 * {@link sugarcube.jexter.ocd.model.OCDStructNode} tree references content this way, so every
 * structure-driven projection (HTML, Markdown, EPUB navigation) resolves refs the
 * same way — this centralizes the index and the page-scoped key scheme they all repeated.
 *
 * <p>Node ids are page-scoped, so the key folds in the page ({@code page '\0' id}).
 * {@link #appendText} concatenates the text under a node (groups recursed); {@link #text(OCDStructNode)}
 * is the single canonical resolver every structure-driven projection uses — referenced content,
 * or the node's denormalized {@link OCDStructNode#text()} when it has no resolvable refs.
 */
public final class OCDIndex {

    private final Map<String, OCDNode> byKey = new HashMap<>();
    private final Map<OCDNode, Integer> position = new java.util.IdentityHashMap<>();   // place in the page's content
    private final Vocabulary vocabulary = new Vocabulary();
    private final java.util.Set<OCDNode> hidden = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());   // under a layer switched off

    private OCDIndex() {}

    /** Build the index for an entire document. */
    public static OCDIndex of(OCDDocument doc) {
        OCDIndex ix = new OCDIndex();
        for (int p = 0; p < doc.pageCount(); p++) {
            int page = p;
            doc.page(p).nodes().filter(doc::hides).forEach(layer -> layer.stream().forEach(ix.hidden::add));
            doc.page(p).nodes().forEach(n -> {
                ix.position.put(n, ix.position.size());
                if (n.id() != null) ix.byKey.put(key(page, n.id()), n);
                if (n instanceof OCDText t && !ix.hidden.contains(t)) ix.vocabulary.add(t.text());
            });
        }
        return ix;
    }

    /** {@code n} is read out: it is not under a layer switched off ({@link OCDDocument#hides}). */
    public boolean shows(OCDNode n) { return !hidden.contains(n); }

    /** The node referenced on {@code page} by {@code id}, or {@code null}. */
    public OCDNode node(int page, String id) { return byKey.get(key(page, id)); }

    private static String key(int page, String id) { return page + "\u0000" + id; }

    /** Append the text under {@code n}: OCDText runs joined by single spaces, groups recursed — but
     *  two runs that sit flush together are joined without a space, and a soft hyphen at a line break
     *  is removed so the word is rejoined. */
    public static void appendText(StringBuilder b, OCDNode n) {
        OCDText[] prev = { null };
        n.stream().filter(OCDText.class::isInstance).map(OCDText.class::cast).forEach(t -> {
            if (t.text() != null && !t.text().isEmpty()) { join(b, t, prev[0], null); prev[0] = t; }
        });
    }

    /** Append one run's text to {@code b}. Every word space — intra-glyph, inter-run and inter-line — already
     *  lives in the runs as a sentinel (see {@link sugarcube.jexter.ocd.analysis.Spacer}), so the index is a
     *  plain concatenation. The only readout-time transform is the line-final hyphen: the word it split joins
     *  again, with no space, and {@link #keepsHyphen} says whether the hyphen stays — it stays <i>painted</i> in
     *  the model, so it can only be resolved here, not materialised. (OCDBreak is a layout flag, never a
     *  spacing mechanism.) */
    private static int join(StringBuilder b, OCDText cur, OCDText prev, Vocabulary words) {
        String x = cur.text();
        if (prev != null && b.length() > 0 && isBreakHyphen(b.charAt(b.length() - 1)) && lowerLine(prev, cur)) {
            int taken = 0;
            if (splitsWord(b, x)) { if (!keepsHyphen(b, x, words)) { b.deleteCharAt(b.length() - 1); taken = 1; } }   // a syllable break → the word rejoins
            else if (!x.isEmpty() && !Character.isWhitespace(x.charAt(0))) b.append(' ');   // a dash ending a line: Spacer left it no space
            b.append(x);
            return taken;
        }
        // Two runs cannot be adjacent on one line if the second STARTS at or left of where the first did:
        // on one line a run always advances strictly, so reading has gone back to a margin — a line boundary,
        // whatever the physical layer recorded. Normally an OCDBreak marks it and Spacer leaves a trailing
        // space; when a taller neighbouring column chains two bands into one line (a solution grid beside its
        // caption, measured), neither happens and the words weld — "carré contient" + "tous les chiffres"
        // reads as "contienttous". The read-out is the last place that can refuse the weld, and geometry says
        // so without re-deciding the lines.
        //
        // Left-to-right, space-parted scripts only: "a run always advances" is a statement about them,
        // and in Hebrew the second run of a single word legitimately starts left of the first — the rule
        // would split every RTL word it met (JxText.isLtrWordScript).
        //
        // The comparison carries a TOLERANCE, and it is not decoration: a stored page rounds coordinates to
        // export precision, so a strict test flips across a round-trip and the same document reads two ways
        // (measured: pdf→md stopped matching pdf→ocd→md). The margin is far below any real advance
        // and far above the rounding.
        if (prev != null && b.length() > 0 && x != null && !x.isEmpty()
                && !Character.isWhitespace(b.charAt(b.length() - 1)) && !Character.isWhitespace(x.charAt(0))
                && SPACING.indexOf(b.charAt(b.length() - 1)) < 0      // an accent wider than its letter starts right of it
                && JxText.isLtrWordScript(x) && JxText.isLtrWordScript(prev.text())
                && cur.lineStart() <= prev.lineStart() + LINE_BACK_EPS) {
            b.append(' ');
        }
        if (dropCap(b, prev, cur)) {                                  // « Y » and « ou »: one word, the letter set large
            b.deleteCharAt(b.length() - 1);
            b.append(x);
            return 1;
        }
        b.append(x);
        return 0;
    }

    /** {@code prev} is one letter set much larger than {@code cur}, which goes on in lower case right of it: a drop cap. */
    private static boolean dropCap(StringBuilder b, OCDText prev, OCDText cur) {
        if (prev == null || b.length() < 2 || !Character.isWhitespace(b.charAt(b.length() - 1)) || prev.fontSize() < 1.8 * cur.fontSize()) return false;
        String p = prev.text().strip();
        return p.length() == 1 && Character.isUpperCase(p.charAt(0)) && !cur.text().isEmpty() && Character.isLowerCase(cur.text().charAt(0))
                && cur.bounds().x() > prev.bounds().cx();
    }

    /** The document's own words, as it writes them on one line — the self-reference that tells a compound
     *  broken at its hyphen ({@code allers-} / {@code retours}) from a word hyphenated at a syllable
     *  ({@code préven-} / {@code tion}, {@code Trace-} / {@code Monkey}). No lexicon. Mirrored by the client's
     *  read-aloud ({@code ocd.js} {@code keepsHyphen}). */
    private static final class Vocabulary {
        private final java.util.Set<String> whole = new java.util.HashSet<>(), compounds = new java.util.HashSet<>();

        /** Every word of one run: letters and digits, with the hyphens inside it — a word the run ENDS on with a
         *  hyphen is a break in progress and says nothing. */
        void add(String text) {
            if (text == null) return;
            int n = text.length();
            for (int i = 0; i < n; ) {
                if (!Character.isLetterOrDigit(text.charAt(i))) { i++; continue; }
                int j = i;
                while (j < n && (Character.isLetterOrDigit(text.charAt(j)) || text.charAt(j) == '-')) j++;
                int end = j;
                while (end > i && text.charAt(end - 1) == '-') end--;
                if (end == j) {
                    String w = text.substring(i, end).toLowerCase(java.util.Locale.ROOT);
                    (w.indexOf('-') >= 0 ? compounds : whole).add(w);
                }
                i = j;
            }
        }

        /** What the document says of {@code left-right}: {@code TRUE} it writes the compound and never the word,
         *  {@code FALSE} the reverse, {@code null} neither (or both). */
        Boolean compound(String left, String right) {
            String l = left.toLowerCase(java.util.Locale.ROOT), r = right.toLowerCase(java.util.Locale.ROOT);
            boolean c = compounds.contains(l + "-" + r), w = whole.contains(l + r);
            return c == w ? null : c;
        }
    }

    /** Whether the hyphen ending {@code b} stays when the word it split joins {@code next}: what the document
     *  writes decides; with no evidence, a lowercase continuation is a syllable break (rejoined, as poppler
     *  does — by far the common case) and a capital one a compound ({@code Saint-} / {@code Gall}). */
    private static boolean keepsHyphen(StringBuilder b, String next, Vocabulary words) {
        int i = b.length() - 1;                                        // the hyphen
        if (b.charAt(i) == '\u00AD') return false;                    // a soft hyphen is only ever a break
        while (i > 0 && Character.isLetterOrDigit(b.charAt(i - 1))) i--;
        String s = next.stripLeading();
        int j = 0;
        while (j < s.length() && Character.isLetterOrDigit(s.charAt(j))) j++;
        Boolean said = words == null ? null : words.compound(b.substring(i, b.length() - 1), s.substring(0, j));
        return said != null ? said : !Character.isLowerCase(s.charAt(0));
    }

    /** A hyphen a line may end on to split a word: the ASCII one, and those a transcript or a producer writes
     *  instead — the Unicode hyphen, the non-breaking one, the soft one. Read only as {@code -}, a model's OCR
     *  that wrote {@code con‐} read « con sectetuer » for « consectetuer ». */
    public static boolean isBreakHyphen(char c) {
        return c == '-' || c == '\u2010' || c == '\u2011' || c == '\u00AD';
    }

    /** Slack on the "reading went back to a margin" test — above the export rounding, below any advance. */
    private static final double LINE_BACK_EPS = 0.01;

    /** The hyphen ending {@code b} splits a word {@code x} continues: a letter or digit on both sides — the dash
     *  of {@code "client -"} does not. */
    private static boolean splitsWord(StringBuilder b, String x) {
        int n = b.length();
        String s = x.stripLeading();
        return n >= 2 && Character.isLetterOrDigit(b.charAt(n - 2)) && !s.isEmpty() && Character.isLetterOrDigit(s.charAt(0));
    }

    /** {@code cur} begins a lower line than {@code prev} ends — the hyphen between them ends a line. */
    private static boolean lowerLine(OCDText prev, OCDText cur) {
        JxRect a = prev.bounds(), c = cur.bounds();
        if (a.isEmpty() || c.isEmpty()) return false;
        double size = Math.max(prev.fontSize(), cur.fontSize());
        if (size <= 0) return false;
        double drop = (a.y() + a.height() / 2) - (c.y() + c.height() / 2);   // > 0 → cur sits on a lower line
        return drop > 0.5 * size;
    }

    /** The concatenated text under {@code n} (see {@link #appendText}), normalized for export. */
    public static String text(OCDNode n) {
        StringBuilder b = new StringBuilder();
        appendText(b, n);
        return nfkc(b.toString());
    }

    /** NFKC at export: fold ligatures (U+FB01 &#xFB01; &rarr; "fi"), full-width and other compatibility forms
     *  to their canonical characters, so reflow projections (Markdown / HTML / EPUB-reflow) and the
     *  search index stay searchable. The model and the OCD-EPUB keep the source codepoints (fidelity);
     *  SVG/PDF paint by glyph id and are unaffected. This is the export-time successor to the old Canonicalizer. */
    public static String nfkc(String s) {
        return s == null || s.isEmpty() ? "" : Normalizer.normalize(accented(OVERLAY.matcher(s).replaceAll("$1\u0338")), Normalizer.Form.NFKC);
    }

    /** A spacing accent read right before a letter is that letter's (« ´e » is « é »): TeX and the fonts that lack the accented
     *  letter paint it over the letter as a glyph of its own. NFKC alone made it a space and a mark over that space. */
    public static String accented(String s) {
        if (s.chars().noneMatch(c -> SPACING.indexOf(c) >= 0)) return s;
        return ACCENTED.matcher(s).replaceAll(m -> {
            String base = m.group(2).equals("\u0131") ? "i" : m.group(2).equals("\u0237") ? "j" : m.group(2);   // a dotless i under its accent
            return base + COMBINING.charAt(SPACING.indexOf(m.group(1)));
        });
    }
    private static final String SPACING = "\u00b4\u02c6\u02dc\u00a8\u00b8\u02c7\u02da\u02d8\u00af\u02d9\u02dd\u02cb",
            COMBINING = "\u0301\u0302\u0303\u0308\u0327\u030c\u030a\u0306\u0304\u0307\u030b\u0300";
    private static final java.util.regex.Pattern ACCENTED = java.util.regex.Pattern.compile("([" + SPACING + "])(\\p{L})");

    /** TeX paints its negation slash BEFORE the sign it crosses ({@code \neq}: slash, then =); Unicode's combining
     *  overlay follows its base, so it is moved there and NFKC composes ≠, ∉, ≢ ({@code pdfimport.GlyphNames}). */
    private static final java.util.regex.Pattern OVERLAY = java.util.regex.Pattern.compile("\u0338\\s?(\\S)");

    /** Canonical text of a structure node across all pages. */
    public String text(OCDStructNode s) { return text(s, -1); }

    /** A run tagged with the page it was referenced from — node ids are page-scoped, so reading order
     *  is restored by sorting on {@code (page, position in the content)} across own + inline-descendant refs. */
    private record Run(int page, OCDText text) {}

    /** Canonical text of a structure node: its referenced content (restricted to {@code page}
     *  when {@code page >= 0}), or — for a node with no resolvable refs (e.g. a cell built from a
     *  straddling run) — its denormalized {@link OCDStructNode#text()}. The one resolver all writers share. */
    public String text(OCDStructNode s, int page) {
        List<Piece> pieces = new ArrayList<>();
        boolean resolved = pieces(s, page, pieces);
        StringBuilder b = new StringBuilder();
        for (Piece p : pieces) b.append(p.text());
        String tt = b.toString().strip();
        // the denormalized text stands in only for refs that resolve to nothing — never for a hidden layer's
        return nfkc(!tt.isEmpty() || resolved ? tt : (s.text() == null ? "" : s.text().strip()));
    }

    /** The text of a {@code CODE} element as it is set: its line ends, its blank lines and its indents kept, no
     *  hyphen joined. An indent is counted in the advance of the block's own characters, which a code face shares. */
    public String code(OCDStructNode s) {
        List<Piece> pieces = pieces(s);
        double left = Double.MAX_VALUE, step = Double.MAX_VALUE, advance = 0;
        int longest = 0;
        for (int i = 0; i < pieces.size(); i++) {
            OCDText t = pieces.get(i).run();
            left = Math.min(left, t.bounds().x());
            int n = t.text().strip().length();
            if (n > longest) { longest = n; advance = t.bounds().width() / n; }
            double drop = i == 0 ? 0 : drop(pieces.get(i - 1), pieces.get(i));
            if (drop > 0) step = Math.min(step, drop);
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < pieces.size(); i++) {
            OCDText t = pieces.get(i).run();
            double drop = i == 0 ? 0 : drop(pieces.get(i - 1), pieces.get(i));
            boolean opens = i == 0 || drop > 0 || pieces.get(i).page() != pieces.get(i - 1).page();
            if (!opens) { b.append(pieces.get(i).text()); continue; }
            while (!b.isEmpty() && b.charAt(b.length() - 1) == ' ') b.setLength(b.length() - 1);
            if (i > 0) b.append("\n".repeat(Math.clamp(Math.round(drop / step), 1, 3)));
            if (advance > 0) b.append(" ".repeat(Math.clamp(Math.round((t.bounds().x() - left) / advance), 0, 80)));
            b.append(t.text().stripLeading());
        }
        String set = b.toString().stripTrailing();
        return set.isEmpty() ? text(s) : nfkc(set);
    }

    /** How far below {@code a} the line of {@code b} is; 0 on one line, or on another page. */
    private static double drop(Piece a, Piece b) {
        return a.page() == b.page() && lowerLine(a.run(), b.run()) ? a.run().transform().ty() - b.run().transform().ty() : 0;
    }

    /** One run's share of a structure node's text: the run, the page it was referenced from, and the characters
     *  it adds to the read-out — the space before it included, a line-final hyphen the next run took back
     *  excluded. Joined in order, the pieces ARE {@link #text(OCDStructNode)} before NFKC and the outer strip. */
    public record Piece(int page, OCDText run, String text) {}

    /** The pieces of {@code s}'s text, in reading order ({@link Piece}); empty when its refs resolve to no text.
     *  A writer that marks the text by its runs (emphasis, a raised figure, a link) reads it here, so its words
     *  are the read-out's, character for character. */
    public List<Piece> pieces(OCDStructNode s) {
        List<Piece> out = new ArrayList<>();
        pieces(s, -1, out);
        return out;
    }

    private boolean pieces(OCDStructNode s, int page, List<Piece> out) {
        List<Run> runs = new ArrayList<>();
        boolean resolved = collect(s, page, runs);                // own refs + inline-descendant refs (SPAN/CODE/OTHER)
        // Reading order is the content's order, which the analysis set (XYCut) — never the ids, which a
        // restructure leaves behind and which made a second, hidden reading-order authority.
        runs.sort(java.util.Comparator.comparingInt(Run::page).thenComparingInt(r -> position.getOrDefault(r.text(), Integer.MAX_VALUE)));
        StringBuilder b = new StringBuilder();
        List<Integer> ends = new ArrayList<>();
        List<Run> kept = new ArrayList<>();
        OCDText prev = null;
        for (Run rr : runs) {                                     // assemble across refs so a word split over runs stays whole
            OCDText t = rr.text();
            if (t.text() == null || t.text().isEmpty()) continue;
            int taken = join(b, t, prev, vocabulary);
            if (taken > 0) ends.set(ends.size() - 1, ends.getLast() - taken);
            ends.add(b.length());
            kept.add(rr);
            prev = t;
        }
        for (int i = 0; i + 1 < kept.size(); i++) {                // an accent in a run of its own goes with its letter
            int e = ends.get(i);
            if (e > 0 && SPACING.indexOf(b.charAt(e - 1)) >= 0) ends.set(i, e - 1);
        }
        for (int i = 0, from = 0; i < kept.size(); from = ends.get(i), i++)
            out.add(new Piece(kept.get(i).page(), kept.get(i).text(), b.substring(from, ends.get(i))));
        return resolved;
    }

    /** Gather the text runs of {@code s}: its own refs plus those of its inline descendants
     *  ({@link OCDStructNode#isInline}), none under a layer switched off. Order is not preserved here —
     *  {@link #text} re-sorts into reading order. → whether any ref resolved to content. */
    private boolean collect(OCDStructNode s, int page, List<Run> out) {
        boolean resolved = false;
        for (OCDStructNode.Ref r : s.refs())
            if (page < 0 || r.page() == page) {
                OCDNode n = node(r.page(), r.nodeId());
                if (n == null) continue;
                resolved = true;
                n.stream().filter(OCDText.class::isInstance).map(OCDText.class::cast).filter(t -> !hidden.contains(t))
                          .forEach(t -> out.add(new Run(r.page(), t)));
            }
        for (OCDStructNode c : s.children())
            if (c.isInline()) resolved |= collect(c, page, out);  // recurse inline emphasis; stop at block children
        return resolved;
    }
}
