package sugarcube.jexter.ocd.analysis;

import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxNum;
import sugarcube.jexter.core.JxText;
import sugarcube.jexter.ocd.model.OCDBreak;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDGlyph;
import sugarcube.jexter.ocd.model.OCDGroup;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDParagraph;
import sugarcube.jexter.ocd.model.OCDText;

import java.util.ArrayList;
import java.util.List;

/**
 * The <b>single</b> text segmenter and the one block/line model the whole analysis layer shares.
 *
 * <p>It turns a page's flat text runs into a flat list of {@link Block}s — the unit both the
 * physical projection ({@link Paragrapher} → {@link OCDParagraph}) and the logical labeller
 * ({@link StructureBuilder} → {@code OCDStructNode}) consume — so line clustering and block grouping
 * live in exactly one place (line clustering itself is the shared {@link Liner}).
 *
 * <p>Two entry points over the same model:
 * <ul>
 *   <li>{@link #segment} — segment raw content (runs → blocks): regionize at full-region whitespace
 *       valleys (columns / bands), cluster each region into baseline lines via {@link Liner},
 *       then group lines into blocks with a deliberately <b>over-segmenting</b> break rule (a line
 *       that opens a new structural unit — a different size, a blank-line gap, or an enumerator
 *       lead — always starts a new block). Over-segmentation is the safe bias: a split is cheap to
 *       merge downstream, a missed split glues two headings.</li>
 *   <li>{@link #fromParagraph} — read an existing {@link OCDParagraph} back as a {@code Block} (its
 *       lines are the spans between {@link OCDBreak} tokens), so the labeller trusts the segmenter's
 *       decisions instead of re-segmenting.</li>
 * </ul>
 *
 * <p>Pure analysis: it never mutates painted content. The {@code Block} type is a transient,
 * mutable analysis record.
 */
public final class Segmenter {

    private Segmenter() {}

    /** Size ratio (larger / smaller) above which a size change starts a new block. */
    private static final double SIZE_JUMP  = 1.20;
    /** A line whose char-weighted bold fraction reaches this counts as a bold (heading-candidate) line. */
    private static final double BOLD_LINE   = FontProfile.BOLD_LINE;
    /** Block grain: a block counts as bold / monospace when over half its characters are. */
    private static final double MAJORITY    = 0.50;
    /** × line height: a baseline gap wider than the region's body leading by this much is a paragraph
     *  break — the "interline" cut (a kink in otherwise-even leading) that holds same-style paragraphs apart. */
    private static final double INTERLINE_JUMP = 0.35;
    /** × the line's size: no leading is wider (a typescript's double spacing). A gap alone is its own measure, and a folio far under a one-line caption
     *  was its second line. */
    private static final double LOOSEST = 2.4;
    /** × the line's size: the widest baseline gap a display title set over several lines keeps (set solid is 1). */
    private static final double DISPLAY_LEADING = 1.5;
    /** A lead marker's gap must be at least this × the line's own median word space to read as an enumerator. */
    private static final double ENUM_GAP_RATIO = 2.5;
    /** A lead glyph raised at least this × the body size above the baseline is a superscript (¹²³), not inline code. */
    private static final double RAISED_FRAC = 0.20;

    // ── dust absorption (phagocyte) ──────────────────────────────────────────
    /** A block this small (single line, ≤ this many glyphs) is "dust" — a stray accent, mark or fragment. */
    private static final int    DUST_GLYPHS = 2;

    // ── one visual line ──────────────────────────────────────────────────────
    /** A baseline line: its runs (left→right), collapsed text, baseline y, bounds, dominant size,
     *  left indent, and content-node ids. */
    public static final class Line {
        public final List<OCDText> runs;
        public final String text;
        public final double yc;       // baseline (run-box centre y, page Y-up)
        public final double size;     // dominant-run size
        public final double boldFrac; // char-weighted bold fraction (heading-vs-body weight signal)
        public final JxRect bounds;          // as its reader sees it: Liner.upright, its block's on the sheet
        final int axis;
        boolean boldStart, boldEnd;      // the weight its first and its last words are set in
        public final List<String> nodeIds;
        public final boolean enumLead;   // a short lead token followed by a gap ≫ the line's median space (a., Art. 5)
        public final boolean raisedLead; // the first glyph is a superscript above the baseline (¹²³ alinéa/footnote nº)
        Line(List<OCDText> runs, String text, double yc, double size, double boldFrac, JxRect bounds, int axis, List<String> ids,
             boolean enumLead, boolean raisedLead) {
            this.runs = runs; this.text = text; this.yc = yc;
            this.size = size; this.boldFrac = boldFrac; this.bounds = bounds; this.axis = axis; this.nodeIds = ids;
            this.enumLead = enumLead; this.raisedLead = raisedLead;
        }
        boolean bold() { return boldFrac >= BOLD_LINE; }
    }

    // ── one block (paragraph-grain unit) ───────────────────────────────────────
    /** A block: a stack of {@link Line}s plus the signals every consumer needs. Mutable + transient. */
    public static final class Block {
        public int page;
        public final List<Line> lines = new ArrayList<>();
        public JxRect bounds = JxRect.EMPTY;
        public double size;                 // dominant-run size over the block
        public double boldFrac;             // char-weighted bold fraction
        public final List<String> nodeIds = new ArrayList<>();
        public OCDParagraph source;         // the paragraph this block was read from (null for synthetic)

        public boolean bold() { return boldFrac >= MAJORITY; }
        public String text() {
            StringBuilder sb = new StringBuilder();
            for (Line l : lines) { if (l.text.isEmpty()) continue; if (sb.length() > 0) sb.append(' '); sb.append(l.text); }
            return sb.toString();
        }
    }

    // ── segment a contiguous run span into blocks (for Paragrapher) ─────────────
    /** Segment a contiguous span of sibling text {@code runs} into blocks. The caller ({@link Paragrapher})
     *  drives the content walk — recursing into groups and isolating sibling text spans — so a block never
     *  crosses a graphical-group boundary. Columns, bands and the L-shape case are handled by the single
     *  {@link XYCut} engine. */
    public static List<Block> segment(OCDDocument doc, List<OCDText> runs, int page) {
        return segment(doc, runs, page, true);
    }

    /** The same blocks, the runs left as they are: no line is frozen (ordered, spaced). What a read-only view
     *  of the pipeline asks — {@link AnalysisStages} — so exporting the stages never edits the document. */
    static List<Block> preview(OCDDocument doc, List<OCDText> runs, int page) {
        return segment(doc, runs, page, false);
    }

    private static List<Block> segment(OCDDocument doc, List<OCDText> runs, int page, boolean freeze) {
        if (runs.isEmpty()) return List.of();
        // ① proto-lines: baseline bands, each cut at any >1 em horizontal gap so a margin number / second
        //    column stands as its own unit for XY-Cut. Ink-only — spaces are not derived yet.
        List<Line> protos = lines(doc, runs);
        if (protos.isEmpty()) return List.of();
        double bodySize = JxNum.median(protos.stream().mapToDouble(l -> l.size).toArray());   // ... and the size it is set for
        java.util.IdentityHashMap<Line, JxRect> bnd = new java.util.IdentityHashMap<>();
        boolean oneWay = protos.stream().allMatch(l -> l.axis == protos.getFirst().axis);   // a turned page, whole: cut as it is read
        for (Line l : protos) bnd.put(l, oneWay ? l.bounds : Liner.onSheet(l.bounds, l.axis));
        List<List<Line>> leaves = new ArrayList<>();
        // ② one SOTA XY-Cut+ over the proto-lines (columns, L-shape, valleys — same engine as reading order)
        for (List<Line> leaf : XYCut.segment(protos, bnd::get)) {
            // ③ rebuild the leaf's clean lines from its runs — band only, no column split (there are no
            //    columns inside a confirmed leaf, so an enumerator parted by an indent rejoins its text).
            //    Pure geometry — spaces are materialised later, by Spacer, after Paragrapher.
            List<OCDText> leafRuns = new ArrayList<>();
            for (Line l : leaf) leafRuns.addAll(l.runs);
            List<Line> clean = new ArrayList<>();
            for (Liner.Line cl : Liner.lines(leafRuns, false)) {  // clean lines, band only — reading order
                if (freeze) Spacer.freeze(doc, cl.runs());        // freeze the line: order + word spaces, sealed once
                clean.add(line(doc, cl.runs()));                  // Line.text is now built from spaced runs
            }
            List<Line> last = leaves.isEmpty() ? null : leaves.get(leaves.size() - 1);
            if (last != null && !last.isEmpty() && !clean.isEmpty() && titleGoesOn(last.getLast(), clean.getFirst(), bodySize))
                last.addAll(clean);
            else leaves.add(clean);
        }
        for (int i = 0; i < leaves.size(); i++)                          // wherever the banner was put back: its leaves are not one after the other
            for (int j = 0; j < leaves.size(); j++)
                if (i != j && !leaves.get(i).isEmpty() && !leaves.get(j).isEmpty() && textGoesOn(leaves.get(i), leaves.get(j))) {
                    leaves.get(i).addAll(leaves.get(j));
                    leaves.set(j, new ArrayList<>());
                    j = -1;                                              // what it now ends on may go on as well
                }
        leaves.removeIf(List::isEmpty);
        double bodyLeading = bodyLeading(leaves);                      // the region's settled leading
        // ④ split each leaf's lines into blocks by typography (size / weight) and leading
        List<Block> out = new ArrayList<>();
        for (List<Line> leaf : leaves) splitLeaf(doc, leaf, page, bodyLeading, bodySize, out);
        absorbDust(doc, out);                                        // absorb stray dust blocks into their container
        return out;
    }

    /** Whether {@code b} is the next line of the display title {@code a} ends — XY-Cut parted them: a title
     *  line wide enough to bridge the columns under it is pulled out as a banner and put back as a leaf of its
     *  own, so a title of 80 pt on two lines read as two headings. Both larger than the body, the same size
     *  and weight, the same direction, {@code b} under {@code a} at a title's leading, and overlapping it
     *  across. Geometry only. */
    private static boolean titleGoesOn(Line a, Line b, double bodySize) {
        double hi = Math.max(a.size, b.size), lo = Math.min(a.size, b.size);
        if (lo <= 0 || hi / lo >= SIZE_JUMP || bodySize <= 0 || lo < bodySize * SIZE_JUMP) return false;
        if (a.bold() != b.bold() || axis(a) != axis(b)) return false;
        double gap = a.yc - b.yc;
        return gap > 0 && gap <= DISPLAY_LEADING * hi
                && Math.min(a.bounds.right(), b.bounds.right()) > Math.max(a.bounds.x(), b.bounds.x());
    }

    /** Whether the leaf {@code b} is the text of the leaf {@code a} going on: XY-Cut took a full line for a banner, on a page where most of what it sees is small
     *  (a figure's labels, a table's cells), and set it apart. One size, one left edge, one measure, and between the two the very leading of either. */
    private static boolean textGoesOn(List<Line> a, List<Line> b) {
        Line up = a.getLast(), on = b.getFirst();
        double em = Math.max(1, up.size), step = up.yc - on.yc;
        if (up.axis != on.axis || Math.abs(up.size - on.size) > 0.05 * em || step <= 0 || step > SET_CLOSE * em || Lists.marked(on)) return false;
        double left = Math.abs(up.bounds.x() - on.bounds.x());
        double own = a.size() > 1 ? a.get(a.size() - 2).yc - up.yc : b.size() > 1 ? on.yc - b.get(1).yc : 1.25 * em;
        if (left > INDENT_MAX * em || step > own + 0.1 * em) return false;
        double over = Math.min(up.bounds.right(), on.bounds.right()) - Math.max(up.bounds.x(), on.bounds.x());
        return over > 0.8 * Math.min(up.bounds.width(), on.bounds.width()) && Math.max(up.bounds.width(), on.bounds.width()) >= NARROW * em;
    }

    /** × the size: looser, lines of one look are as well a list's. */
    private static final double SET_CLOSE = 1.6;

    /** The line's writing direction, quantised to a quarter turn — {@code -1} for an empty line. A block is
     *  a paragraph and a paragraph runs along ONE baseline: a rotated caption sharing a column's leaf must
     *  not be absorbed into its body, however well their boxes and type sizes agree. */
    private static int axis(Line ln) {
        if (ln == null || ln.runs.isEmpty()) return -1;
        return ln.runs.get(0).transform().quarterTurns();
    }

    /** Within one XY-Cut leaf (already a tight geometric unit, top→down), recompose blocks in two phases.
     *  First, <b>hard cuts</b> partition the leaf wherever typography or a marker changes — a size jump or
     *  weight change (heading ↔ body), <b>① head-space</b> (a short lead then a &gt;1&nbsp;em gap: an enumerator
     *  {@code a.}, {@code b.}, {@code Art. N}) or <b>② lead-num</b> (a raised smaller lead: an alinéa or footnote
     *  number {@code ¹²³}). Both markers are glyph-geometry, not a lexicon. Then each same-style segment is
     *  passed to {@link #interlineSplit}, which recursively cuts it at an abnormal vertical gap — the leading
     *  signal segmented the way XY-Cut segments a column gap, so two same-style paragraphs set off only by a
     *  wider leading are separated, and every sub-paragraph is judged against its own rhythm. */
    private static void splitLeaf(OCDDocument doc, List<Line> leaf, int page, double bodyLeading, double bodySize, List<Block> out) {
        // phase 1 — hard cuts (typography + leading markers) partition the leaf into same-style segments
        List<List<Line>> segments = new ArrayList<>();
        List<Line> seg = null; Line prev = null;
        double itemX = Double.NaN;                                   // where the last list item of the leaf started
        double right = leaf.stream().mapToDouble(l -> l.bounds.right()).max().orElse(0);
        for (int i = 0; i < leaf.size(); i++) {
            Line ln = leaf.get(i);
            boolean item = Lists.opens(ln, prev, itemX) || Lists.siblings(leaf, i);
            if (item) itemX = ln.bounds.x();
            double hi = Math.max(ln.size, prev == null ? 0 : prev.size), lo = Math.min(ln.size, prev == null ? 0 : prev.size);
            boolean hard = seg == null
                    || axis(ln) != axis(prev)                        // a different baseline direction is a different block
                    || (lo > 0 && hi / lo >= SIZE_JUMP)               // size change (heading/body boundary)
                    || prev.bold() != ln.bold() && !runsOn(prev, ln) && !wraps(doc, prev, ln, right, bodyLeading) && !within(doc, leaf, i, right, bodyLeading)   // weight change (bold heading ↔ body), not within a sentence
                    || ln.enumLead                                   // ① short lead + gap ≫ the line's median space (a., Art. 5)
                    || ln.raisedLead                                 // ② superscript lead number (¹²³), NOT centred inline code
                    || item;                                         // ③ a list item opens (Lists: a marker, set off or indented)
            if (hard) { seg = new ArrayList<>(); segments.add(seg); }
            seg.add(ln); prev = ln;
        }
        // phase 2 — the recursive interline split inside each segment (1-D XY-cut on the leading signal), then a
        //          cut at each first-line indent inside each piece (a book set with no space between paragraphs)
        for (List<Line> s : segments)
            for (List<Line> piece : interlineSplit(s, bodyLeading, bodySize))
                for (List<Line> para : indentSplit(piece))
                    for (List<Line> end : endSplit(doc, para, bodySize, right)) {
                        Block b = new Block(); b.page = page; b.lines.addAll(end); finish(doc, b); out.add(b);
                    }
    }

    /** × the size: the narrowest and the widest first-line indent (TeX's 15 pt at 10 pt is 1.5). */
    private static final double INDENT_MIN = 0.5, INDENT_MAX = 4.0;
    /** × the size: how near the margin or the measure a line's edge must come to be set there. */
    private static final double EDGE = 0.3;
    /** × the size: the narrowest measure of running text (some thirty characters). */
    private static final double TEXT = 15;

    /** Cut a same-style run of lines where a paragraph opens with a first-line indent — a book set with no space
     *  between paragraphs gives the leading nothing to cut. The run's margin is its leftmost line's edge, its
     *  measure the right edge its longer lines reach (the upper quartile: a folio set in the leaf is no measure).
     *  Only running text is cut, set fifteen ems wide at least — the short lines of an index, its sub-entries
     *  indented, are no paragraphs. Line {@code i} then opens a paragraph when it starts half an em to
     *  four ems in from the margin, and:
     *  <ul><li>the run is set to that margin (more lines on it than indented, a list item's lines left out: a
     *      hanging indent, a bibliography, sets the other way round);</li>
     *  <li>the line above stands on the margin and opens on no list marker ({@link Lists} owns an item and its
     *      hang), or it ends short as far in as this one or further: a one-line paragraph, an item's last line;</li>
     *  <li>the line above stops short of the measure, or the run is justified (most of its lines reach the measure:
     *      a paragraph may end full);</li>
     *  <li>the line is no centred line (one whose white is shared alike on both sides, unless the paragraph it opens
     *      wraps back to the margin under it), and no line set beside what the line above holds (its box reaches
     *      down into this one's: a drop cap, a sum sign — the text wraps round them).</li></ul>
     *  Geometry only; the interline split has cut the run at its wider leading first. */
    static List<List<Line>> indentSplit(List<Line> lines) {
        int n = lines.size();
        if (n < 2) return List.of(lines);
        double em = Math.max(1, JxNum.median(lines.stream().mapToDouble(l -> l.size).toArray()));
        double[] rights = lines.stream().mapToDouble(l -> l.bounds.right()).sorted().toArray();
        double measure = rights[(3 * (n - 1)) / 4], margin = Double.MAX_VALUE;
        for (Line l : lines) margin = Math.min(margin, l.bounds.x());
        int onMargin = 0, indented = 0, full = 0;
        boolean item = false;                                        // in a list item: its marker line and its hang
        for (int i = 0; i < n; i++) {
            Line l = lines.get(i);
            double in = l.bounds.x() - margin;
            item = Lists.marked(l) || item && in > EDGE * em;
            if (item) { }                                            // an item's lines say nothing of the paragraphs
            else if (in <= EDGE * em) onMargin++;
            else if (in >= INDENT_MIN * em && in <= INDENT_MAX * em) indented++;
            if (i < n - 1 && l.bounds.right() >= measure - EDGE * em) full++;
        }
        if (onMargin <= indented || measure - margin < TEXT * em) return List.of(lines);
        boolean justified = n > 2 && 2 * full > n - 1;
        List<List<Line>> out = new ArrayList<>();
        List<Line> cur = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Line ln = lines.get(i), prev = i > 0 ? lines.get(i - 1) : null, next = i + 1 < n ? lines.get(i + 1) : null;
            if (prev != null && opensIndented(ln, prev, next, margin, measure, em, justified)) { out.add(cur); cur = new ArrayList<>(); }
            cur.add(ln);
        }
        out.add(cur);
        return out;
    }

    /** Whether {@code ln} opens a paragraph by its first-line indent ({@link #indentSplit} says when). */
    private static boolean opensIndented(Line ln, Line prev, Line next, double margin, double measure, double em, boolean justified) {
        double in = ln.bounds.x() - margin;
        if (in < INDENT_MIN * em || in > INDENT_MAX * em) return false;
        boolean shortOfMeasure = prev.bounds.right() < measure - EDGE * em;
        boolean above = prev.bounds.x() - margin <= EDGE * em && !Lists.marked(prev)
                || shortOfMeasure && prev.bounds.x() >= ln.bounds.x() - EDGE * em;   // a one-line paragraph, an item's last line
        if (!above || !(shortOfMeasure || justified)) return false;
        boolean goesOn = next != null && next.bounds.x() - margin <= EDGE * em;          // the paragraph wraps back to the margin
        if (!goesOn && Math.abs(in - (measure - ln.bounds.right())) <= em) return false; // a centred line
        return prev.bounds.y() >= ln.bounds.maxY();      // the line above reaches down beside it: a drop cap, a big operator
    }

    /** × the size: what must be left beyond the next word for a line to have been ended on purpose: a ragged text breaks a little early. */
    private static final double ROOM = 1.5;

    /** Cut a same-style run of lines where a line was ENDED: the first word of the next one had room on it. A text wraps only when a word
     *  no longer fits, whatever its language, so a line with room to spare is a paragraph's last, and the next one opens another, though neither the leading
     *  nor an indent says so. Two settings have it: paragraphs flush with the margin, and entries whose lines hang under their first (a
     *  bibliography), where a line back at the margin opens an entry, full as the line above may be.
     *  Titles are left alone, and what is set neither to the margin nor to one hang. */
    static List<List<Line>> endSplit(OCDDocument doc, List<Line> lines, double bodySize, double column) {
        int n = lines.size();
        if (n < 2 || lines.getFirst().axis != 0 || !paintedInTurn(lines)) return List.of(lines);
        double em = Math.max(1, JxNum.median(lines.stream().mapToDouble(l -> l.size).toArray())), margin = Double.MAX_VALUE;
        for (Line l : lines) margin = Math.min(margin, l.bounds.x());
        double measure = lines.stream().filter(l -> !holed(l) && !oneWord(l)).mapToDouble(l -> l.bounds.right()).max().orElse(0);    // a long address runs past a text; in a list of words, each says how far they go
        if (measure - margin < TEXT * em) measure = lines.stream().filter(l -> !holed(l)).mapToDouble(l -> l.bounds.right()).max().orElse(0);
        // two or three lines say little of how far they might go: what is set over and under them does, unless they are set in from it, as a quotation is
        // and unless the first two of three wrapped alike: they have a measure of their own
        boolean own = n == 3 && measure - margin >= TEXT * em && measure - lines.get(0).bounds.right() <= firstWord(doc, lines.get(1)) + ROOM * em && measure - lines.get(1).bounds.right() <= firstWord(doc, lines.get(2)) + ROOM * em;
        if (n <= 3 && !own && column - measure > 0.25 * (column - margin)) measure = column;
        if (measure - margin < NARROW * em) return List.of(lines);
        if (bodySize > 0 && em >= SIZE_JUMP * bodySize || n <= 3 && lines.stream().allMatch(Line::bold)) return List.of(lines);   // a title breaks where it reads well
        int flush = 0, hung = 0, broken = 0, contrary = 0, odd = 0;
        double hang = Double.NaN;
        boolean[] ended = new boolean[n];                                // the line above this one was ended
        for (int i = 0; i < n; i++) {
            Line l = lines.get(i);
            double in = l.bounds.x() - margin;
            if (i > 0) ended[i] = !hyphen(lines.get(i - 1)) && measure - lines.get(i - 1).bounds.right() > firstWord(doc, l) + ROOM * em;
            if (in <= EDGE * em) {
                flush++;
                if (i > 0 && !ended[i] && lines.get(i - 1).bounds.x() - margin <= EDGE * em) contrary++;   // one under the other, and the text goes on
                continue;
            }
            if (Double.isNaN(hang)) hang = in;
            if (in < INDENT_MIN * em || in > HANG_MAX * em || Math.abs(in - hang) > EDGE * em) { odd++; continue; }
            hung++;
            if (ended[i]) broken++;
        }
        for (int i = 0, j; i + 1 < n; i = j) {                           // lines in a row, each a little further than the one above, or a little less far: the text goes round a picture
            double way = lines.get(i + 1).bounds.right() - lines.get(i).bounds.right();
            for (j = i + 1; j < n && way * (lines.get(j).bounds.right() - lines.get(j - 1).bounds.right()) > 0 && round(lines.get(j - 1), lines.get(j), margin, measure, em); j++) { }
            if (j - i >= CONTOUR) for (int k = i + 1; k <= Math.min(j, n - 1); k++) ended[k] = false;
        }
        int ends = 0;
        for (boolean e : ended) if (e) ends++;
        if (3 * ends > 2 * (n - 1) && lines.stream().allMatch(l -> fixedPitch(doc, l))) return List.of(lines);      // code, whose lines are its own: a typed letter goes on from line to line
        if (n >= VERSE && hung + odd > 0 && 3 * ends > 2 * (n - 1)) return List.of(lines);   // set line by line, at several edges: an index, a verse, whose lines the writers keep
        if (ODD * odd > n) return List.of(lines);                       // set some other way: centred, a verse, a form
        boolean hangs = flush > 1 && hung > 0 && 4 * broken <= hung && 5 * contrary <= flush;   // what hangs goes on from a full line, what is flush never does
        if (hung > 0 && (!hangs || centred(lines, em))) return List.of(lines);
        List<List<Line>> out = new ArrayList<>();
        List<Line> cur = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Line ln = lines.get(i);
            boolean opens = i > 0 && (ended[i] || hangs && lines.get(i - 1).bounds.x() - margin > EDGE * em && ln.bounds.x() - margin <= EDGE * em);
            if (opens && lines.get(i - 1).bounds.y() >= ln.bounds.y()) { out.add(cur); cur = new ArrayList<>(); }
            cur.add(ln);
        }
        out.add(cur);
        return out;
    }
    /** So many lines stepping one way are no chance. */
    private static final int CONTOUR = 4;
    /** So many lines, most of them ended, are no paragraphs of one line each. */
    private static final int VERSE = 5;
    /** One line in so many may stand elsewhere: a quotation, an item of an inner list. */
    private static final int ODD = 6;
    /** × the size: the narrowest column whose lines are judged by the room left on them, which the next word itself measures. */
    private static final double NARROW = 9;
    /** × the size: the deepest hang of a bibliography's entries. */
    private static final double HANG_MAX = 6;

    /** Whether the page drew these lines one after the other, as a text is written. Where it drew down one side then down the other, they are columns or cells
     *  no white parted: cut by lines, their halves would be read across. */
    private static boolean paintedInTurn(List<Line> lines) {
        int turns = 0;
        for (int i = 1; i < lines.size(); i++)
            if (lines.get(i - 1).runs.stream().mapToDouble(OCDText::z).max().orElse(0) < lines.get(i).runs.stream().mapToDouble(OCDText::z).min().orElse(0)) turns++;
        return 10 * turns >= 7 * (lines.size() - 1);
    }

    private static boolean centred(List<Line> lines, double em) {
        double c = lines.getFirst().bounds.cx();
        return lines.stream().allMatch(l -> Math.abs(l.bounds.cx() - c) <= EDGE * em);
    }

    private static boolean oneWord(Line l) { return l.text.strip().chars().noneMatch(Character::isWhitespace) && !wide(l); }

    /** Whether a line holds the full-width letters of the East: every face is of one pitch there, and no space parts the words of most. */
    private static boolean wide(Line l) { return l.text.chars().anyMatch(c -> c >= 0x1100 && !Character.isSurrogate((char) c) && Character.isLetter(c) && c < 0xFB00); }

    private static boolean fixedPitch(OCDDocument doc, Line l) {
        return !l.runs.isEmpty() && !wide(l) && l.runs.stream().allMatch(t -> { OCDFont f = doc.findFont(t.fontId()); return f != null && f.isMono(); });
    }

    private static boolean round(Line a, Line b, double margin, double measure, double em) {
        double step = Math.abs(a.bounds.right() - b.bounds.right());
        return step > 0.1 * em && step < 3.5 * em && Math.min(a.bounds.right(), b.bounds.right()) - margin > 0.5 * (measure - margin);
    }

    /** Whether a line has a hole in it, past its marker: it holds a word of what stands beside the text, and says nothing of the text's measure. */
    private static boolean holed(Line l) {
        for (int i = 1; i < l.runs.size(); i++) {
            double gap = l.runs.get(i).bounds().x() - l.runs.get(i - 1).bounds().right();
            if (gap > HOLE * l.size && l.runs.get(i).bounds().x() - l.bounds.x() > INDENT_MAX * l.size) return true;
        }
        return false;
    }
    private static final double HOLE = 1.5;

    private static boolean hyphen(Line l) {
        String s = l.text.strip();
        return !s.isEmpty() && "-\u00AD\u2010".indexOf(s.charAt(s.length() - 1)) >= 0;
    }

    /** How far the first word of a line goes, with the space it would ask on the line above. */
    private static double firstWord(OCDDocument doc, Line l) {
        double from = Double.NaN, to = 0;
        for (OCDText t : l.runs) {
            OCDFont f = doc.findFont(t.fontId());
            for (OCDText.Glyph g : t.glyphs()) {
                if (g.unicode() != null && g.unicode().isBlank()) { if (Double.isNaN(from)) continue; return to - from + 0.25 * l.size; }
                double x = t.glyphPageX(g);
                if (Double.isNaN(from)) from = x;
                OCDGlyph og = f == null ? null : f.glyph(g.gid());
                to = Math.max(to, x + (og == null ? 0.5 : og.advance()) * t.fontSize());
            }
        }
        return Double.isNaN(from) ? 0 : to - from + 0.25 * l.size;
    }

    /** Recursively split a same-style run of lines at its most abnormal vertical gap — the leading signal
     *  judged the way XY-Cut judges a column gap. Find the widest valley; measure it against the typical
     *  leading of the <i>rest</i> ({@link #medianExcept leave-one-out median}, so a 50/50 regime change is
     *  not masked by its own half pulling the reference up); cut if it stands out by more than
     *  {@link #INTERLINE_JUMP} of the line height, then recurse on each side so every sub-paragraph is
     *  judged against its own rhythm. A lone gap (a one-line sub-paragraph has no local rhythm yet) is
     *  judged against {@code leafLeading}, the leaf-wide median — this keeps the very first gap splittable —
     *  scaled to the lines' own size when they are larger than the body ({@code bodySize}): a title set solid
     *  at 30 pt over a 10 pt body has a 30 pt leading, and judged against the body's 12 pt it fell in two. */
    private static List<List<Line>> interlineSplit(List<Line> lines, double leafLeading, double bodySize) {
        int n = lines.size();
        if (n < 2) return List.of(lines);
        double[] gaps = new double[n - 1]; int imax = 0;
        for (int i = 0; i < n - 1; i++) { gaps[i] = lines.get(i).yc - lines.get(i + 1).yc; if (gaps[i] > gaps[imax]) imax = i; }
        double sz  = Math.max(lines.get(imax).size, lines.get(imax + 1).size);
        double ref = JxNum.medianExcept(gaps, imax, bodySize > 0 ? leafLeading * Math.max(1, sz / bodySize) : leafLeading);
        ref = Math.min(ref, LOOSEST * sz);
        if (gaps[imax] - ref <= INTERLINE_JUMP * sz) return List.of(lines);   // homogeneous rhythm → keep whole
        List<List<Line>> r = new ArrayList<>();
        r.addAll(interlineSplit(new ArrayList<>(lines.subList(0, imax + 1)), leafLeading, bodySize));
        r.addAll(interlineSplit(new ArrayList<>(lines.subList(imax + 1, n)), leafLeading, bodySize));
        return r;
    }


    /** The region's settled leading: the median baseline gap between consecutive lines OF ONE LEAF (top→down).
     *  This is the dominant body leading; judging every gap against it — rather than against a running
     *  in-block spacing that only exists from the second gap on — lets an inter-paragraph gap split even
     *  when it opens a leaf (the common case for short legal sub-paragraphs). Measured inside the leaves: over
     *  the whole region, lines of side-by-side columns share their baselines, the median gap came out 0, and
     *  every two-line block was cut in two — a title of two lines read as two headings. 0 when no leaf has
     *  two lines. */
    private static double bodyLeading(List<List<Line>> leaves) {
        List<Double> g = new ArrayList<>();
        for (List<Line> leaf : leaves)
            for (int i = 1; i < leaf.size(); i++) {
                double d = leaf.get(i - 1).yc - leaf.get(i).yc;
                if (d > 0) g.add(d);
            }
        return g.isEmpty() ? 0 : JxNum.median(g.stream().mapToDouble(Double::doubleValue).toArray());
    }
    /** Absorb "dust" blocks — a stray accent, mark or fragment isolated as its own tiny block — into the
     *  smallest block whose bounds contain them. Guarded: never folds an enumerator lead (list markers
     *  stay their own block), a figure/table, or a block into a smaller one (a drop-cap is bigger than its
     *  body, so it stays). */
    private static void absorbDust(OCDDocument doc, List<Block> blocks) {
        for (int i = blocks.size() - 1; i >= 0; i--) {
            Block d = blocks.get(i);
            if (!isDust(d)) continue;
            Block host = null; double bestArea = Double.MAX_VALUE;
            for (Block h : blocks) {
                if (h == d || isDust(h)) continue;
                if (d.size > h.size * 1.05) continue;                        // only absorb dust no larger than its host (a drop-cap is bigger → it stays)
                if (!h.bounds.inflate(0.5 * h.size, 0.5 * h.size).contains(d.bounds)) continue;
                double area = h.bounds.width() * h.bounds.height();
                if (area < bestArea) { bestArea = area; host = h; }
            }
            if (host == null) continue;
            int li = 0; double bestDy = Double.MAX_VALUE;                     // merge into the nearest baseline line
            for (int k = 0; k < host.lines.size(); k++) {
                double dy = Math.abs(host.lines.get(k).yc - d.lines.get(0).yc);
                if (dy < bestDy) { bestDy = dy; li = k; }
            }
            List<OCDText> merged = new ArrayList<>(host.lines.get(li).runs);
            for (Line dl : d.lines) merged.addAll(dl.runs);
            host.lines.set(li, line(doc, merged));
            host.bounds = JxRect.EMPTY; host.nodeIds.clear();
            finish(doc, host);
            blocks.remove(i);
        }
    }

    private static boolean isDust(Block b) {
        if (b.lines.size() != 1) return false;
        return glyphCount(b) <= DUST_GLYPHS;
    }

    private static int glyphCount(Block b) {
        int n = 0;
        for (Line l : b.lines) for (OCDText t : l.runs) n += t.count();
        return n;
    }


    /** Cluster a region's runs into proto-lines (baseline bands, column-split) via the shared clusterer. */
    private static List<Line> lines(OCDDocument doc, List<OCDText> region) {
        List<Line> out = new ArrayList<>();
        for (Liner.Line cl : Liner.lines(region, true)) out.add(line(doc, cl.runs()));
        return out;
    }

    /** Build a {@link Line} from runs (left→right): its text is the plain concatenation of the runs' text —
     *  spaces already live in the runs as sentinels once {@link Spacer} has frozen the line — plus the
     *  baseline, dominant size, char-weighted bold fraction, bounds, ids and the lead-token signals. */
    private static Line line(OCDDocument doc, List<OCDText> runs) {
        StringBuilder sb = new StringBuilder();
        double yc = 0;
        int axis = Liner.axis(runs);
        JxRect bounds = JxRect.EMPTY; List<String> ids = new ArrayList<>();
        for (OCDText t : runs) {
            sb.append(t.text() == null ? "" : t.text());
            JxRect b = Liner.upright(t.bounds(), axis);
            yc += b.cy();
            bounds = bounds.union(b);
            if (t.id() != null) ids.add(t.id());
        }
        double[] st = runStyle(doc, runs);                    // [dominant size, bold fraction]
        double[] hs = headSignal(doc, runs);                  // [enumLead, raisedLead]
        Line l = new Line(new ArrayList<>(runs), JxText.collapse(sb.toString()),
                yc / Math.max(1, runs.size()),
                st[0], st[1], bounds, axis, ids,
                hs[0] > 0, hs[1] > 0);
        List<OCDText> words = runs.stream().filter(t -> t.strippedLength() > 0).toList();
        if (!words.isEmpty()) { l.boldStart = bold(doc, words.getFirst()); l.boldEnd = bold(doc, words.getLast()); }
        return l;
    }

    private static boolean bold(OCDDocument doc, OCDText t) { OCDFont f = doc.findFont(t.fontId()); return f != null && f.isBold(); }

    /** Two lines of one size, one mostly bold and one not, that are one paragraph all the same: the change of weight falls INSIDE a line. A
     *  paragraph opens on words in bold (« <b>Structure.</b> The model… ») that fill most of its first line, or run over into its second; a
     *  phrase in bold fills most of a line in its middle. The first line then goes about as far as the second. A heading stops short, and ends
     *  bold over text that starts regular; one numbered in regular type ends bold. */
    private static final double FAR = 0.75;      // × the line under it: a line broken before a long word, in ragged text, still goes that far
    private static boolean runsOn(Line a, Line b) {
        if (a.bounds.right() < b.bounds.x() + FAR * b.bounds.width()) return false;
        return a.boldEnd == b.boldStart && (a.bold() || !b.boldStart && !b.boldEnd);
    }

    /** {@code b} goes on with the sentence of {@code a}: the same weight on both sides of the break, {@code a} full ({@link #firstWord} had no room on it), and
     *  no more white between them than the text's own. A phrase in bold that fills a line in the middle of a paragraph, where a heading has room above. */
    private static boolean wraps(OCDDocument doc, Line a, Line b, double right, double leading) {
        return a.boldEnd == b.boldStart && right - a.bounds.right() <= firstWord(doc, b) + 0.5 * a.size && leading > 0 && a.yc - b.yc <= 1.1 * leading
                && right - a.bounds.x() >= TEXT * a.size;
    }

    /** The weight changes at line {@code i}, where lines wholly in bold start or end, and they stand within a sentence: the line before them is full, their last
     *  one is full, and the text's own leading is kept above and below. A heading has room somewhere. */
    private static boolean within(OCDDocument doc, List<Line> leaf, int i, double right, double leading) {
        int from = leaf.get(i).bold() ? i : i - 1, to = from;
        while (from > 0 && leaf.get(from - 1).bold()) from--;
        while (to + 1 < leaf.size() && leaf.get(to + 1).bold()) to++;
        if (from == 0 || to + 1 == leaf.size() || leading <= 0) return false;
        for (int k = from; k <= to + 1; k++) {
            Line a = leaf.get(k - 1), b = leaf.get(k);
            double em = Math.max(1, a.size), step = a.yc - b.yc;
            if (Math.abs(a.size - b.size) > 0.05 * em || a.axis != b.axis || step <= 0 || step > 1.1 * leading || Math.abs(a.bounds.x() - b.bounds.x()) > INDENT_MAX * em) return false;
            if (right - a.bounds.right() > firstWord(doc, b) + 0.5 * em || right - a.bounds.x() < TEXT * em) return false;
        }
        return true;
    }

    /** Two geometric lead signals for {@link #splitLeaf}, read off the frozen line's glyphs:
     *  <ul><li><b>enumLead</b> — the <i>lead token</i> (everything up to the first word space) is followed by a
     *      space clearly wider than the line's own median word space: a real marker indent ({@code a.²⁹},
     *      {@code 1.}, {@code i)}). Both widths are measured for real and the test is relative to the line, so
     *      ordinary justified prose — where the first space is a normal space — never trips it.</li>
     *  <li><b>raisedLead</b> — the leftmost glyph sits ABOVE the line baseline: a superscript alinéa / footnote
     *      number ({@code ¹²³}). Inline monospace code is vertically centred, not raised, so it is excluded.</li></ul>
     *  Returns {@code [enumLead, raisedLead]} as 0/1. */
    private static double[] headSignal(OCDDocument doc, List<OCDText> runs) {
        if (Liner.axis(runs) != 0) return new double[]{ 0, 0 };   // measured on the sheet: a turned line says nothing here
        // walk the line in reading order: ink-glyph metrics, plus the real pixel width of every word space
        // (a sentinel carries no width, so a space = nextInkX − (prevInkX + prevAdvance·size)).
        List<double[]> ink = new ArrayList<>();          // [x, baselineY, size]
        List<Double> spaces = new ArrayList<>();         // pixel width of each word space, in order
        double headSpace = -1, prevEnd = Double.NaN;
        boolean afterSpace = false;
        for (OCDText t : runs) {
            OCDFont f = doc.findFont(t.fontId());
            double sz = t.fontSize();
            for (OCDText.Glyph g : t.glyphs()) {
                if (g.unicode() != null && g.unicode().isBlank()) { afterSpace = true; continue; }   // word-space sentinel
                double x = t.glyphPageX(g);
                if (afterSpace && !Double.isNaN(prevEnd)) {
                    double w = x - prevEnd;                                                          // real space width
                    if (w > 0) { spaces.add(w); if (headSpace < 0) headSpace = w; }
                }
                OCDGlyph og = f == null ? null : f.glyph(g.gid());
                ink.add(new double[]{ x, t.transform().apply(g.x(), 0).y(), sz });
                prevEnd = x + (og == null ? 0.5 : og.advance()) * sz;
                afterSpace = false;
            }
        }
        int n = ink.size();
        if (n < 2) return new double[]{0, 0};
        double[] ys = new double[n], szs = new double[n];
        for (int i = 0; i < n; i++) { ys[i] = ink.get(i)[1]; szs[i] = ink.get(i)[2]; }
        double baseY = JxNum.median(ys), bodySize = JxNum.median(szs);
        double medSpace = JxNum.median(spaces.stream().mapToDouble(Double::doubleValue).toArray());

        boolean enumLead   = medSpace > 0 && headSpace >= ENUM_GAP_RATIO * medSpace;                  // wide space after the lead token
        boolean raisedLead = (ink.get(0)[1] - baseY) > RAISED_FRAC * bodySize && ink.get(0)[2] < bodySize - 0.5;  // superscript lead
        return new double[]{ enumLead ? 1 : 0, raisedLead ? 1 : 0 };
    }


    // ── read an existing paragraph back as a block (for StructureBuilder) ──────
    /** Adapt an {@link OCDParagraph} into a {@link Block}: lines are the spans between
     *  {@link OCDBreak} tokens, signals recomputed from the same runs (so it matches what
     *  {@link #segment} produced — no second segmentation). */
    public static Block fromParagraph(OCDDocument doc, OCDParagraph para, int page) {
        return fromParagraphs(doc, List.of(para), page);
    }

    /** Adapt the fragments of ONE text flow back into a single {@link Block} — the inverse of the paint-order
     *  split {@link Paragrapher} had to make (a paragraph wraps a contiguous paint span, so an interleaved
     *  block emits several wrappers sharing an {@link OCDParagraph#flow()}).
     *
     *  <p>The visual lines are rebuilt over the union of the runs by {@link Liner} — the single line
     *  authority — rather than read off the {@link OCDBreak} markers: a fragment boundary can fall MID-LINE
     *  (two runs of one baseline with a foreign run painted between them), and only the line authority can
     *  say so. Measured to reproduce the markers exactly on a whole document, so this is one path, not a
     *  special case: the markers are a projection of what {@code Liner} already decided. */
    public static Block fromParagraphs(OCDDocument doc, List<OCDParagraph> paras, int page) {
        Block b = new Block();
        b.page = page; b.source = paras.isEmpty() ? null : paras.get(0);
        List<OCDText> runs = new ArrayList<>();
        for (OCDParagraph para : paras)
            for (OCDNode c : flatten(para)) if (c instanceof OCDText t && t.count() > 0) runs.add(t);
        for (Liner.Line cl : Liner.lines(runs, false)) b.lines.add(line(doc, cl.runs()));
        finish(doc, b);
        return b;
    }

    /** A paragraph's content in order, descending through any nested non-paragraph groups. */
    private static List<OCDNode> flatten(OCDGroup g) {
        List<OCDNode> out = new ArrayList<>();
        for (OCDNode c : g.children()) {
            if (c instanceof OCDBreak || c instanceof OCDText) out.add(c);
            else if (c instanceof OCDGroup gg) out.addAll(flatten(gg));
        }
        return out;
    }

    /** Compute the block-level signals (bounds, dominant size, bold/mono fractions, ids) from its lines. */
    private static void finish(OCDDocument doc, Block b) {
        List<OCDText> runs = new ArrayList<>();
        for (Line ln : b.lines) {
            b.bounds = b.bounds.union(Liner.onSheet(ln.bounds, ln.axis));
            b.nodeIds.addAll(ln.nodeIds);
            runs.addAll(ln.runs);
        }
        double[] st = runStyle(doc, runs);
        b.size = st[0];
        b.boldFrac = st[1];
    }

    /** The dominant run size of a run set — the size of the run carrying the most ink (stripped chars).
     *  Single size authority shared by line build, block finish and heading-id extraction. */
    static double dominantSize(List<OCDText> runs) {
        double size = 0; int best = -1;
        for (OCDText t : runs) {
            int ch = t.strippedLength();
            if (ch > best) { best = ch; size = t.fontSize(); }
        }
        return size;
    }

    /** Dominant size + char-weighted bold fraction of a run set. */
    private static double[] runStyle(OCDDocument doc, List<OCDText> runs) {
        double bold = 0, total = 0;
        for (OCDText t : runs) {
            int ch = t.strippedLength();
            total += ch;
            OCDFont fnt = doc.findFont(t.fontId());
            if (fnt != null && fnt.isBold()) bold += ch;
        }
        return new double[]{ dominantSize(runs), total > 0 ? bold / total : 0 };
    }
}
