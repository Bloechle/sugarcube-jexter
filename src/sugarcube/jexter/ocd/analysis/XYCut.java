package sugarcube.jexter.ocd.analysis;

import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxNum;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * Generic <b>XY-Cut+</b> reading-order &amp; segmentation engine — orders/segments any items by their
 * bounding boxes, page-space y-up (higher y = nearer the top). Shared by {@link Paragrapher} (orders
 * the content flow into reading order) and {@link StructureBuilder} (over logical blocks), so the
 * project keeps a single, authoritative layout algorithm for both {@link #order} (flatten to reading
 * order) and {@link #segment} (keep the leaf grouping).
 *
 * <p><b>Why "XY-Cut+" and not "XY-Cut++".</b> Plain recursive XY-cut (Nagy &amp; Seth, 1984) splits a
 * region along the widest empty whitespace band per axis and recurses; it fails on the <i>L-shape
 * problem</i>, where one full-width element (a banner, a spanning figure) crosses the column gutter
 * and erases the valley, collapsing the columns into one mis-ordered run. The paper <b>XY-Cut++</b>
 * (Liu, Li &amp; Wei, <i>Advanced Layout Ordering via Hierarchical Mask Mechanism</i>,
 * arXiv:2504.10258, 2025) fixes layout ordering with <i>three</i> pillars — pre-mask processing,
 * multi-granularity segmentation, and cross-modal matching. We implement the <b>geometric core</b>
 * (the first two), deliberately drop the model/semantic layer, and adapt the masking criterion to our
 * input granularity. To be honest about that gap the variant is named with a single {@code +}: the
 * geometric enhancements over classic XY-cut, one step short of the paper's {@code ++}.
 *
 * <p><b>What we take from the paper (geometry):</b>
 * <ol>
 *   <li><b>Cross-layout masking</b> — a gutter-spanning element is pulled out before the cut, then
 *       re-inserted by vertical position, so it never blocks a valley (paper pillar 1).</li>
 *   <li><b>Relative-depth valleys</b> — a valley is scored by its depth relative to the surrounding
 *       peaks (with a noise floor), not by raw width, so a near-empty corridor still cuts and page
 *       margins never do (paper's density-aware splitting).</li>
 *   <li><b>Adaptive thresholds</b> — the minimum gap per axis is derived from the page's own items:
 *       the median height for a horizontal cut, the text's line for a vertical one, never a fixed
 *       constant; the projection weighs each item by its ink extent.</li>
 * </ol>
 * Density-driven axis selection prefers the deeper valley (horizontal on a tie → top before bottom;
 * vertical → left before right). Pure geometry, deterministic, no ML.
 *
 * <p><b>Where we differ from XY-Cut++ (by design or necessity):</b>
 * <ul>
 *   <li><b>No cross-modal matching</b> (paper pillar 3): the paper's edge-weighted margin distance
 *       matches visual regions to text via a model (+2.7 BLEU). We are pure geometry — deterministic,
 *       no model — so this pillar is intentionally absent. Cross-modal/semantic structure is deferred
 *       to a model's pass in the host (doc/ANALYSIS.md § 8), not done here.</li>
 *   <li><b>No semantic-label priors:</b> the paper masks elements whose detected <i>type</i> is
 *       title/figure/table (shallow semantic labels as structural priors). We mask by pure geometry —
 *       <i>type-agnostic</i> — because at this stage the elements are untyped.</li>
 *   <li><b>Different cross criterion:</b> the paper detects cross elements with
 *       {@code width > β·median ∧ Σ overlap ≥ 2} on <i>region-level typed boxes</i>. We run at finer
 *       <i>line</i> granularity, where that literal test over-flags (every full-width line overlaps
 *       ≥2 others) — measured as +52 spurious leaves on single-column Fedlex. So {@link #classifyCross}
 *       instead requires the wide element to <b>straddle a real gutter</b>: among the items in its own
 *       vertical band that it spans horizontally, two must be mutually <i>horizontally disjoint yet
 *       vertically overlapping</i> (side-by-side columns). This is a deviation from the paper's
 *       formula, forced by line- vs region-granularity, and verified to be inert on single-column
 *       input (Fedlex leaves/blocks byte-identical) while still splitting the L-shape correctly.</li>
 * </ul>
 * Net: the closest kin is a geometry-only XY-Cut++ implementation (e.g. OpenDataLoader's), not the
 * full PaddleX pipeline (liushuai35/PaddleXrc) which carries the semantic-prior and cross-modal parts.
 *
 * <p>This engine is rendering-orthogonal: masking and cutting reorder/group items, never touching
 * glyph paint or z-order, so {@code Fid2 = 0} is preserved by construction. The gated,
 * paragraph-preserving segmentation counterpart that projects leaves to paragraphs is
 * {@link Paragrapher#recompose}.
 */
public final class XYCut {

    private XYCut() {}

    /** Wider than {@code β · medianWidth} ⇒ a cross-layout candidate (then confirmed by a straddled gutter). */
    private static final double CROSS_BETA          = 1.3;
    /** A cross candidate must span at least this many band-mates (so a side-by-side disjoint pair can exist). */
    private static final int    CROSS_MIN_OVERLAPS  = 2;
    /** Minimum relative valley depth (0–1) to accept a cut. */
    private static final double MIN_VALLEY_DEPTH    = 0.10;
    /** × the text's line: the narrowest gutter. A newspaper sets its columns about one em apart (9 pt for
     *  8.5 pt type, a 10 pt line), poppler takes 0.7 em: half a line is under every gutter met and over
     *  every word space, which the proto-lines have already closed anyway (a line is cut at a gutter). */
    private static final double GUTTER_LINES        = 0.5;
    /** × the median block width: a vertical gap this wide splits whatever stands beside it. */
    private static final double BLOCK_GUTTER        = 0.15;
    /** Profile floor: coverage ≤ NOISE × peak counts as empty. */
    private static final double NOISE               = 0.05;
    /** Profile resolution cap (buckets); larger spans are scaled into this. */
    private static final int    MAX_RES             = 4096;

    /** Order {@code items} top-to-bottom, left-to-right by reading flow. Items with no usable
     *  bounds keep their input order and trail at the end (stable). */
    public static <T> List<T> order(List<T> items, Function<T, JxRect> bounds) {
        return order(items, bounds, it -> true);
    }

    /** {@link #order}, with only the items {@code cuts} accepts cutting the columns: the others — a photo
     *  across three columns, a tinted box behind a sidebar, a rule, a background — are placed by their top
     *  among the ordered ones. On a press page they covered every gutter, so the text was read in one band
     *  across the whole page. They still SCREEN a row cut: a photo set across two columns, both running on
     *  under it, leaves no row valley to cut the columns at, so each column reads down past it. */
    public static <T> List<T> order(List<T> items, Function<T, JxRect> bounds, java.util.function.Predicate<T> cuts) {
        if (items == null) return new ArrayList<>();
        if (items.size() <= 1) return new ArrayList<>(items);

        List<Item<T>> all = new ArrayList<>(items.size()), aside = new ArrayList<>();
        List<T> tail = new ArrayList<>();
        for (T it : items) {
            JxRect b = bounds.apply(it);
            if (b == null || b.isEmpty()) tail.add(it);
            else (cuts.test(it) ? all : aside).add(new Item<>(it, b));
        }
        if (all.isEmpty()) { all = aside; aside = new ArrayList<>(); }
        if (all.isEmpty()) return new ArrayList<>(items);

        Metrics m = metrics(all);
        for (Item<T> it : aside) m.screens.add(it.b);
        List<Item<T>> cross = new ArrayList<>(aside), normal = new ArrayList<>();
        classifyCross(all, m, cross, normal);

        List<Item<T>> flat = new ArrayList<>();
        for (List<Item<T>> leaf : split(normal, m)) flat.addAll(leaf);   // one engine: order = the leaves, flattened
        List<Item<T>> ordered = reinsertCross(flat, cross);

        List<T> out = new ArrayList<>(items.size());
        for (Item<T> it : ordered) out.add(it.v);
        out.addAll(tail);
        return out;
    }

    /** The X-Y tree's <b>leaves</b>: the geometric segments the whitespace cuts isolate, in reading order.
     *  Same recursion as {@link #order} but keeping the leaf grouping instead of flattening it — so a leaf
     *  is one indivisible block (a column's paragraph, a cell) and the leaf order is the reading order.
     *  This is XY-Cut used as the segmenter it is, not merely a sorter.
     *  <p>Full XY-Cut+: like {@link #order}, it <b>masks cross-layout</b> elements first — a full-width
     *  banner that crosses a column gutter is pulled out before the cut so it can't erase the valley and
     *  collapse the columns (the L-shape problem), then re-inserted as its own leaf by vertical position.
     *  On single-column input no element is cross, so this is identical to a plain recursive cut. */
    public static <T> List<List<T>> segment(List<T> items, Function<T, JxRect> bounds) {
        List<List<T>> out = new ArrayList<>();
        if (items == null || items.isEmpty()) return out;
        List<Item<T>> all = new ArrayList<>(items.size());
        List<T> unplaceable = new ArrayList<>();
        for (T it : items) {
            JxRect b = bounds.apply(it);
            if (b != null && !b.isEmpty()) all.add(new Item<>(it, b));
            else unplaceable.add(it);          // no geometry to cut on — but it still leaves, see below
        }
        if (all.isEmpty()) { out.add(new ArrayList<>(items)); return out; }
        Metrics m = metrics(all);
        List<Item<T>> cross = new ArrayList<>(), normal = new ArrayList<>();
        classifyCross(all, m, cross, normal);                                       // pull out gutter-spanning banners
        List<List<Item<T>>> leaves = split(normal.isEmpty() ? all : normal, m);     // columns are now separable
        if (!normal.isEmpty() && !cross.isEmpty())
            leaves = reinsertCrossLeaves(leaves, split(cross, m));                   // banners back, each as its own leaf, by y
        for (List<Item<T>> leaf : leaves) out.add(values(leaf));                     // one engine: segment = the leaves, grouped
        // A PARTITION: whatever comes in, comes out. An item with no usable geometry cannot be ordered, so
        // it lands last — but it lands. Dropping it here made it vanish from every text projection while it
        // went on painting correctly, which is the worst shape a loss can take: the page looks right and
        // reads short, and no pixel gate can see it.
        if (!unplaceable.isEmpty()) out.add(unplaceable);
        return out;
    }

    /** Re-insert masked cross-layout leaves (grouped banners) into the column-ordered leaf list — each
     *  before the first leaf that begins below it. The leaf-level analogue of {@link #reinsertCross}. */
    private static <T> List<List<Item<T>>> reinsertCrossLeaves(List<List<Item<T>>> leaves, List<List<Item<T>>> crossLeaves) {
        List<List<Item<T>>> result = new ArrayList<>(leaves.size() + crossLeaves.size());
        crossLeaves.sort(Comparator.comparingDouble((List<Item<T>> c) -> -topCy(c)));   // top (higher y) first
        int i = 0;
        for (List<Item<T>> c : crossLeaves) {
            double cTop = topCy(c);
            while (i < leaves.size() && !(topCy(leaves.get(i)) < cTop)) result.add(leaves.get(i++));
            result.add(c);
        }
        while (i < leaves.size()) result.add(leaves.get(i++));
        return result;
    }

    /** Top edge (max cy, y-up) of a leaf — its vertical position for reading-order re-insertion. */
    private static <T> double topCy(List<Item<T>> leaf) {
        double t = Double.NEGATIVE_INFINITY;
        for (Item<T> it : leaf) t = Math.max(t, it.cy);
        return t;
    }

    /** The single recursive XY-Cut+ core: split a region at its deepest relative valley (horizontal
     *  before vertical on a tie), recursing until no valley clears {@link #MIN_VALLEY_DEPTH}; each
     *  indivisible leaf is appended as its own group, top-to-bottom then left-to-right. {@link #order}
     *  flattens these leaves; {@link #segment} keeps them grouped — one recursion, two views. */
    private static <T> void splitInto(List<Item<T>> items, Metrics m, List<List<Item<T>>> leaves) {
        if (items.size() <= 1) { leaves.add(new ArrayList<>(items)); return; }
        JxRect region = bbox(items);
        Valley hV = deepestValley(screened(profile(items, region, true), region, m.screens), m.minHGap);
        Valley vV = deepestValley(profile(items, region, false), m.minVGap);
        double hd = hV != null ? hV.depth : 0, vd = vV != null ? vV.depth : 0;
        if (hd > MIN_VALLEY_DEPTH && vd <= MIN_VALLEY_DEPTH && (hV = pastLeading(items, hV, m)) == null) { leaves.add(rows(items)); return; }
        if (hd >= vd && hd > MIN_VALLEY_DEPTH) {
            List<Item<T>> top = new ArrayList<>(), bottom = new ArrayList<>();
            for (Item<T> it : items) (it.cy > hV.cut ? top : bottom).add(it);
            if (!top.isEmpty() && !bottom.isEmpty()) { splitInto(top, m, leaves); splitInto(bottom, m, leaves); return; }
        }
        if (vd > MIN_VALLEY_DEPTH) {
            List<Item<T>> left = new ArrayList<>(), right = new ArrayList<>();
            for (Item<T> it : items) (it.cx < vV.cut ? left : right).add(it);
            // A gutter narrower than a block's share is a gutter only when a column stands on each side, taller
            // than twice the text's line: a label and its value set apart on ONE line are not two columns.
            boolean columns = vV.span >= m.medianWidth * BLOCK_GUTTER
                    || bbox(left).height() > 2 * m.line && bbox(right).height() > 2 * m.line;
            if (!left.isEmpty() && !right.isEmpty() && columns && !continuesLine(left, right, m)) { splitInto(left, m, leaves); splitInto(right, m, leaves); return; }
        }
        if (headed(items, m, leaves)) return;
        leaves.add(rows(items));
    }

    /** How far apart, as a share, two whites between a text's lines may be. */
    private static final double EVEN = 0.35;
    /** As a share: how far apart the heights of a text's lines may be. */
    private static final double ALIKE = 0.15;
    /** × a line's height: no text leaves more white than this between its lines; a contents page does, between its entries. */
    private static final double LOOSEST = 1.0;
    /** × the text's line: the narrowest measure of running text, and how near its edges its lines start and end. */
    private static final double MEASURE = 15, EDGE = 1;

    /** The row cut {@code cut} of one column, or a better one where it falls on a text's leading. The least row gap is the small type's on the page (its
     *  notes'), and a text set with more white than that between its lines fell apart, a paragraph a line. Four lines or more, the same white between
     *  them and less than they are tall, two in three reaching the measure, are running text: what parts them is no cut. The widest gap elsewhere is,
     *  and with none the column is one ({@code null}). */
    private static <T> Valley pastLeading(List<Item<T>> items, Valley cut, Metrics m) {
        int n = items.size();
        if (n < 4) return cut;
        List<Item<T>> by = new ArrayList<>(items);
        by.sort(Comparator.comparingDouble((Item<T> it) -> -it.b.maxY()));
        double[] white = new double[n - 1];
        for (int i = 0; i + 1 < n; i++) white[i] = by.get(i).b.y() - by.get(i + 1).b.maxY();
        boolean[] leading = new boolean[n - 1];
        for (int i = 0, j; i < n - 1; i = Math.max(j, i + 1)) {
            j = i;
            double tall = by.get(i).b.height();
            while (j < n - 1 && white[j] > 0 && Math.abs(by.get(j + 1).b.height() - tall) <= ALIKE * tall && Math.abs(white[j] - white[i]) <= EVEN * white[i] && Math.abs(by.get(j + 1).b.x() - by.get(i + 1).b.x()) <= EDGE * m.line) j++;
            if (j - i < 3 || white[i] < m.minHGap || white[i] > LOOSEST * tall) continue;
            JxRect run = bbox(by.subList(i, j + 1));
            long full = by.subList(i, j + 1).stream().filter(it -> it.b.right() >= run.right() - EDGE * m.line).count();
            if (run.width() >= MEASURE * m.line && 3 * full >= 2 * (j - i + 1)) java.util.Arrays.fill(leading, i, j, true);
        }
        int at = 0, widest = -1;
        while (at < n - 2 && by.get(at + 1).b.maxY() > cut.cut) at++;
        if (!leading[at]) return cut;
        for (int i = 0; i < n - 1; i++) if (!leading[i] && white[i] >= m.minHGap && (widest < 0 || white[i] > white[widest])) widest = i;
        if (widest < 0) return null;
        cut.cut = (by.get(widest).b.y() + by.get(widest + 1).b.maxY()) / 2;
        return cut;
    }

    /** A vertical gap is no gutter when one side is ONE line that goes on a line of the other side — the same
     *  band, less than a line's height apart (the median item's: a subscript is no line). A formula's wide spaces
     *  (TeX sets a relation 0.7 em off) passed for a gutter on a page of maths, where the median block is a
     *  fragment and 15 % of it a few points: « Seien … f : X » was cut from « → Y eine Abbildung. » and read
     *  after it. Columns hold lines on both sides; two captions side by side stand further apart than a line. */
    private static <T> boolean continuesLine(List<Item<T>> left, List<Item<T>> right, Metrics m) {
        return oneBand(left) && goesOn(left, right, m) || oneBand(right) && goesOn(right, left, m);
    }

    private static <T> boolean oneBand(List<Item<T>> side) {
        JxRect b = bbox(side);
        return side.stream().allMatch(it -> vOverlap(it.b, b) >= 0.5 * b.height());
    }

    private static <T> boolean goesOn(List<Item<T>> line, List<Item<T>> other, Metrics m) {
        JxRect l = bbox(line);
        for (Item<T> o : other)
            if (vOverlap(o.b, l) >= 0.5 * Math.min(o.b.height(), l.height())
                    && Math.max(o.b.x() - l.right(), l.x() - o.b.right()) < m.medianHeight) return true;
        return false;
    }

    /** An uncut region read row by row: top to bottom, and the items sharing a row (half the smaller one's
     *  height in common) left to right. Sorted by centre alone, a line cut in pieces read its right half
     *  first: a subscript lowered the left piece's box, and so its centre (« → Y eine Abbildung. » before
     *  « Seien (X, T_X) … f : X »). */
    private static <T> List<Item<T>> rows(List<Item<T>> items) {
        List<Item<T>> byTop = new ArrayList<>(items);
        byTop.sort(Comparator.comparingDouble((Item<T> it) -> -it.cy).thenComparingDouble(it -> it.cx));
        List<Item<T>> out = new ArrayList<>();
        List<Item<T>> row = new ArrayList<>();
        for (Item<T> it : byTop) {
            if (!row.isEmpty() && row.stream().noneMatch(r -> vOverlap(r.b, it.b) >= 0.5 * Math.min(r.b.height(), it.b.height()))) {
                row.sort(Comparator.comparingDouble(r -> r.cx));
                out.addAll(row);
                row.clear();
            }
            row.add(it);
        }
        row.sort(Comparator.comparingDouble(r -> r.cx));
        out.addAll(row);
        return out;
    }

    /** The L-shape no projection can cut: a heading set over two columns with no gap under it — a short
     *  two-column list under its title — covers the gutter, and leaves no horizontal
     *  valley either, so the region was read row by row across both columns. When the wide items stand wholly
     *  above (or below) everything else and their absence opens a gutter, they are read first (last) and the
     *  columns are cut. Returns whether it cut. */
    private static <T> boolean headed(List<Item<T>> items, Metrics m, List<List<Item<T>>> leaves) {
        double wide = CROSS_BETA * m.medianWidth;
        List<Item<T>> head = new ArrayList<>(), rest = new ArrayList<>(), foot = new ArrayList<>(), w = new ArrayList<>();
        for (Item<T> it : items) (it.b.width() > wide ? w : rest).add(it);
        if (w.isEmpty() || rest.size() < 2) return false;
        JxRect body = bbox(rest);
        for (Item<T> it : w) {
            if (it.b.y() >= body.maxY()) head.add(it);
            else if (it.b.maxY() <= body.y()) foot.add(it);
            else return false;                                         // a wide item beside the body: not a heading
        }
        Valley v = deepestValley(profile(rest, body, false), m.minVGap);
        if (v == null || v.depth <= MIN_VALLEY_DEPTH) return false;
        List<Item<T>> left = new ArrayList<>(), right = new ArrayList<>();
        for (Item<T> it : rest) (it.cx < v.cut ? left : right).add(it);
        boolean columns = v.span >= m.medianWidth * BLOCK_GUTTER
                || bbox(left).height() > 2 * m.line && bbox(right).height() > 2 * m.line;
        if (left.isEmpty() || right.isEmpty() || !columns) return false;
        if (!head.isEmpty()) splitInto(head, m, leaves);
        splitInto(left, m, leaves);
        splitInto(right, m, leaves);
        if (!foot.isEmpty()) splitInto(foot, m, leaves);
        return true;
    }

    /** Run {@link #splitInto} and return the leaf groups, each already in reading order. */
    private static <T> List<List<Item<T>>> split(List<Item<T>> items, Metrics m) {
        List<List<Item<T>>> leaves = new ArrayList<>();
        splitInto(items, m, leaves);
        return leaves;
    }

    private static <T> List<T> values(List<Item<T>> items) {
        List<T> v = new ArrayList<>(items.size());
        for (Item<T> it : items) v.add(it.v);
        return v;
    }

    // ── adaptive metrics ─────────────────────────────────────────────────────
    private static <T> Metrics metrics(List<Item<T>> items) {
        double[] w = new double[items.size()], h = new double[items.size()];
        for (int i = 0; i < items.size(); i++) { w[i] = items.get(i).b.width(); h[i] = items.get(i).b.height(); }
        Metrics m = new Metrics();
        m.medianWidth  = JxNum.median(w);
        m.medianHeight = JxNum.median(h);
        double[] hs = h.clone();
        java.util.Arrays.sort(hs);
        double line = hs[hs.length / 10];
        m.line = line;
        // a horizontal gap is the TEXT's too: 0.8 of a multi-line block's median height asked a press page for
        // 13 pt between a chapeau and its columns, and 12.8 pt of space there read as no cut at all
        m.minHGap = Math.min(m.medianHeight, line > 0 ? line : m.medianHeight) * 0.8;   // ≈ one line of the text
        // A gutter is measured against the TEXT, not the block: 15 % of a column-wide block is wider than the
        // gutter of every newspaper and of most two-column papers (a 240 pt column asks 36 pt, the gutter is
        // 22), so no vertical cut was ever allowed there and the columns were read line by line, interleaved.
        // A line is the text's scale: the low decile of item heights (a one-line item exists on any page that
        // has columns) bounds the gap, the way poppler and pdftotext++ bound it by the font size.
        m.minVGap = Math.min(m.medianWidth * BLOCK_GUTTER, line > 0 ? GUTTER_LINES * line : Double.MAX_VALUE);
        return m;
    }

    // ── cross-layout masking (L-shape prevention) ────────────────────────────
    /** A wide element is cross-layout only when it <b>bridges a gutter</b>: it must cover two other
     *  items that are themselves horizontally disjoint (a real column gap runs under it). A plain
     *  full-width line in single-column text overlaps only mutually-overlapping lines — no disjoint
     *  pair, so it is never masked. This keeps {@link #segment} (leaf grouping is sensitive to a stray
     *  pull-out) correct on single-column input while still catching true banners. */
    private static <T> void classifyCross(List<Item<T>> all, Metrics m,
                                          List<Item<T>> cross, List<Item<T>> normal) {
        double threshold = CROSS_BETA * m.medianWidth;
        for (Item<T> bi : all) {
            boolean isCross = false;
            if (bi.b.width() > threshold) {
                List<Item<T>> cov = new ArrayList<>();
                for (Item<T> other : all)
                    if (other != bi && hOverlap(bi.b, other.b) > 0 && vOverlap(bi.b, other.b) > 0) cov.add(other);  // in bi's own band
                if (cov.size() >= CROSS_MIN_OVERLAPS)
                    for (int i = 0; i < cov.size() && !isCross; i++)
                        for (int j = i + 1; j < cov.size(); j++)
                            if (hOverlap(cov.get(i).b, cov.get(j).b) <= 0          // horizontally disjoint…
                                    && vOverlap(cov.get(i).b, cov.get(j).b) > 0) { // …yet vertically overlapping ⇒ side-by-side columns under a real gutter
                                isCross = true; break;
                            }
            }
            (isCross ? cross : normal).add(bi);
        }
    }

    private static <T> List<Item<T>> reinsertCross(List<Item<T>> ordered, List<Item<T>> cross) {
        if (cross.isEmpty()) return ordered;
        cross.sort(Comparator.comparingDouble((Item<T> c) -> -c.cy));   // top (higher y) first
        List<Item<T>> result = new ArrayList<>(ordered.size() + cross.size());
        int i = 0;                                                        // lower banners go further on: one walk for all of them
        for (Item<T> c : cross) {
            while (i < ordered.size() && !(ordered.get(i).cy < c.cy)) result.add(ordered.get(i++));   // up to the first block below the banner
            result.add(c);
        }
        while (i < ordered.size()) result.add(ordered.get(i++));
        return result;
    }

    // ── recursive projective cut: see splitInto (the single XY-Cut+ core) ────

    /** Coverage histogram along one axis, carrying the geometry to map a bucket back to a coordinate.
     *  {@code yAxis=true} projects onto Y (for horizontal cuts). */
    private static <T> Axis profile(List<Item<T>> items, JxRect region, boolean yAxis) {
        double span = yAxis ? region.height() : region.width();
        int res = Math.max(1, Math.min(MAX_RES, (int) Math.ceil(span)));
        double f = res / span, origin = yAxis ? region.y() : region.x();
        float[] p = new float[res];
        // Coverage is INK EXTENT, not a count: each item adds its extent across the projection. Counted, a
        // column set as one tall paragraph weighs 1 against 13 stacked paragraphs beside it, and the gutter
        // between them read as a shallow valley (0.15) that never cut — the page read across its columns.
        for (Item<T> it : items) {
            double c0 = yAxis ? it.b.y()      : it.b.x();
            double c1 = yAxis ? it.b.maxY() : it.b.right();
            float across = (float) (yAxis ? it.b.width() : it.b.height());
            int s = clampIdx((int) ((c0 - origin) * f), res);
            int e = clampIdx((int) ((c1 - origin) * f), res);
            for (int i = s; i <= e; i++) p[i] += across;
        }
        return new Axis(p, origin, f);
    }

    /** A Y profile with the screens laid in: each adds the width it covers of the region, over the height it
     *  covers of it — so no row cut runs through a photo, while the column cut never sees it. A screen that
     *  holds the whole region is the ground the text is set on (a page's background, a tinted panel): it
     *  covers every row alike, so it screens none — counted, it raised the floor under every valley, and a
     *  page on a coloured background had no row cut left: a grid of cells was read row by row across them. */
    private static Axis screened(Axis ax, JxRect region, List<JxRect> screens) {
        float[] p = ax.hist();
        for (JxRect r : screens) {
            if (r.contains(region)) continue;
            double w = Math.min(r.right(), region.right()) - Math.max(r.x(), region.x());
            double y0 = Math.max(r.y(), region.y()), y1 = Math.min(r.maxY(), region.maxY());
            if (w <= 0 || y1 <= y0) continue;
            int s = clampIdx((int) ((y0 - ax.origin()) * ax.f()), p.length), e = clampIdx((int) ((y1 - ax.origin()) * ax.f()), p.length);
            for (int i = s; i <= e; i++) p[i] += (float) w;
        }
        return ax;
    }

    /** Deepest relative valley in a profile, returned with its cut coordinate. {@code null} if none. */
    private static Valley deepestValley(Axis ax, double minGapCoord) {
        float[] p = ax.hist();
        if (p.length == 0) return null;
        float peak = 0;
        for (float v : p) peak = Math.max(peak, v);
        if (peak == 0) return null;

        float floor = peak * (float) NOISE;
        double minGap = minGapCoord * ax.f();
        Valley best = null;
        int i = 0;
        while (i < p.length) {
            if (p[i] <= floor) {
                int start = i;
                while (i < p.length && p[i] <= floor) i++;
                int end = i;                       // exclusive
                double w = end - start;
                if (w < minGap) continue;
                float lp = peakInRange(p, start - (int) (w * 2), start);
                float rp = peakInRange(p, end, end + (int) (w * 2));
                double depth = Math.min(lp, rp) / peak;
                if (best == null || depth > best.depth
                        || (Math.abs(depth - best.depth) < 0.01 && w > best.width)) {
                    best = new Valley();
                    best.cut   = ax.origin() + ((start + end) / 2.0) / ax.f();
                    best.depth = depth;
                    best.width = w;
                    best.span  = w / ax.f();
                }
            } else i++;
        }
        return best;
    }

    private static float peakInRange(float[] p, int from, int to) {
        float peak = 0;
        for (int i = Math.max(0, from); i < Math.min(p.length, to); i++) peak = Math.max(peak, p[i]);
        return peak;
    }

    private static int clampIdx(int i, int res) { return i < 0 ? 0 : i >= res ? res - 1 : i; }

    private static double hOverlap(JxRect a, JxRect b) {
        return Math.max(0, Math.min(a.right(), b.right()) - Math.max(a.x(), b.x()));
    }

    private static double vOverlap(JxRect a, JxRect b) {
        return Math.min(a.maxY(), b.maxY()) - Math.max(a.y(), b.y());
    }

    private static <T> JxRect bbox(List<Item<T>> items) {
        JxRect box = null;
        for (Item<T> it : items) box = box == null ? it.b : box.union(it.b);
        return box != null ? box : JxRect.EMPTY;
    }

    // ── inner types ──────────────────────────────────────────────────────────
    private static final class Item<T> {
        final T v; final JxRect b; final double cx, cy;
        Item(T v, JxRect b) { this.v = v; this.b = b; this.cx = b.cx(); this.cy = b.cy(); }
    }
    private static final class Metrics {
        double medianWidth, medianHeight, minHGap, minVGap, line;
        final List<JxRect> screens = new ArrayList<>();                  // what blocks a row cut, never a column cut
    }
    private record Axis(float[] hist, double origin, double f) {}
    private static final class Valley  { double cut, depth, width, span; }   // width in buckets, span in page units
}
