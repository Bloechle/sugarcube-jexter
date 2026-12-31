package sugarcube.jexter.ocd.analysis;

import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxTransform;
import sugarcube.jexter.ocd.model.IdStamper;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDGroup;
import sugarcube.jexter.ocd.model.OCDImage;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDParagraph;
import sugarcube.jexter.ocd.model.OCDPath;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDStructure;
import sugarcube.jexter.ocd.model.OCDText;

import java.awt.geom.PathIterator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.DoubleStream;

/**
 * The tables a page draws, placed in the logical tree as {@link OCDStructNode.Type#TABLE}s of ROWs and CELLs —
 * the simple ones, those whose drawing says where the cells are. <b>Detect the obvious, defer the ambiguous</b>:
 * a table drawn with rules or bands is a fact of the page; one that only white space suggests is a guess, left
 * to a host's model pass (doc/ANALYSIS.md § 8).
 *
 * <p>Two drawings are read, both from the page's vector paint, never from a lexicon:
 * <ol>
 *   <li><b>A grid</b> (pdfplumber's and Camelot's « lattice »): the horizontal and vertical rules — stroked lines,
 *       hairline boxes, the sides of a ruled or shaded box — snapped to shared lines and joined, their crossings
 *       found, and each smallest rectangle closed by four ruled sides is a cell. The grid's distinct lines are its
 *       rows and columns, so a cell over several is a merged one (colSpan / rowSpan).</li>
 *   <li><b>Rules or bands, no verticals</b> — a rule above, one under the header and one at the end (the
 *       « booktabs » style), or rows on alternating bands: three horizontal rules or more sharing their ends bound
 *       the table, its columns are the white gaps every line leaves, its rows the bands when each holds a line
 *       and there are more than two, else the lines. Copy is kept out: a cell holds a few words.</li>
 * </ol>
 *
 * <p><b>Words are cut at the columns.</b> The importer sets one run per baseline, so a row arrives as one run
 * across its cells. {@link #cut}, before the paragraphs are built, splits such a run where a column line falls
 * between two glyphs — the same glyphs, the same paint, in pieces — so each cell holds its own runs and every
 * later pass (lines, blocks, reading order) sees the cells as the page draws them. A second analysis finds the
 * runs already cut: the pass is a fixed point.
 *
 * <p>{@link #place} then puts each table in the {@code outline} and {@code heuristic} structures, in place of
 * the blocks it covers — never of a block reaching out of it (then the text keeps its paragraphs). A tagged
 * PDF's own tree is left as tagged. Its first rows are its header when they are set apart: in fonts or sizes no
 * row under them uses (no merged cell crossing the line between), or above a rule of their own.
 */
public final class Tables {

    private Tables() {}

    static final double SNAP      = 3;    // page units: rules this close are one line (pdfplumber's snap, join, intersection)
    static final double MIN_RULE  = 3;    // page units: a shorter stroke is no rule
    static final double THIN      = 2;    // page units: a filled shape this thin is a rule
    static final double MIN_WIDE  = 72;   // page units: a ruled-row table is at least this wide
    static final double MIN_GAP   = 6;    // page units: the narrowest white gap that parts two columns of a ruled-row table
    static final double GLYPH     = 0.6;  // × the size: the ink a glyph is taken to cover from its origin
    static final double WORD      = 1.0;  // × the size: glyphs set closer than this, with no space between, are in one word
    static final int    MAX_WORDS = 6;    // words a cell holds, on median, in a ruled-row table: more is copy
    static final int    PROSE     = 25;   // words: a cell holding more is copy…
    static final double COPY      = 0.5;  // …and a grid whose copy cells hold more than this share of its words frames copy
    static final double TILED     = 0.9;  // × the box: the area a grid's cells cover, at least (a chart's boxes leave it bare)
    static final double WORDED    = 0.4;
    static final int    MAX_CROSSINGS = 20_000;   // rule crossings on a page past which it is a mesh, not a table  // the share of a grid's cells holding words, at least

    /** A rule on the page: horizontal ({@code at} = y, {@code lo..hi} in x) or vertical. */
    record Rule(boolean horizontal, double at, double lo, double hi) {
        double length() { return hi - lo; }
    }

    /** Glyphs {@code from..to} of a run, in page space: a run, or the part of one a column holds. */
    record Piece(OCDText run, int from, int to, JxRect box) {
        double cx() { return box.cx(); }
        double cy() { return box.cy(); }
        String text() {
            StringBuilder b = new StringBuilder();
            for (OCDText.Glyph g : run.glyphs().subList(from, to)) if (g.unicode() != null) b.append(g.unicode());
            return b.toString();
        }
    }

    /** A cell: its grid position and span, and its pieces in reading order. */
    record Cell(int row, int col, int rows, int cols, List<Piece> pieces) {}

    /** A table on a page: what its drawing spans, its cells, how many of its first rows are its header. */
    record Table(int page, JxRect box, List<Cell> cells, int header) {}

    // ── the two entry points ───────────────────────────────────────────────────

    /** Splits each run a table's column line crosses, so a cell holds its own runs. Before {@link Paragrapher}. */
    public static void cut(OCDDocument doc) {
        for (int pi = 0; pi < doc.pageCount(); pi++) {
            sugarcube.jexter.core.JxProgress.checkpoint();
            Map<OCDText, List<int[]>> cuts = new IdentityHashMap<>();             // run → its glyph ranges, one a column
            for (Table t : detect(doc, pi))
                for (Cell c : t.cells())
                    for (Piece p : c.pieces())
                        if (p.from() > 0 || p.to() < p.run().count()) cuts.computeIfAbsent(p.run(), k -> new ArrayList<>()).add(new int[] { p.from(), p.to() });
            if (cuts.isEmpty()) continue;
            Map<String, List<OCDText>> tails = new HashMap<>();                    // a cut run's id → its other pieces
            split(doc.page(pi).content(), cuts, tails);
            if (!tails.isEmpty() && !doc.structures().isEmpty()) {
                IdStamper.fill(doc);                                               // the pieces' ids, for the refs below
                for (OCDStructure st : doc.structures()) if (st.root() != null) follow(st.root(), pi, tails);
            }
        }
    }

    /** A structure built before the cut (a tagged PDF's) referenced the whole run: it references every piece.
     *  Only the first piece keeps the run's id — the others' words fell out of the element that marked them. */
    private static void follow(OCDStructNode n, int page, Map<String, List<OCDText>> tails) {
        for (int i = 0; i < n.refs().size(); i++) {
            OCDStructNode.Ref r = n.refs().get(i);
            List<OCDText> more = r.page() == page ? tails.get(r.nodeId()) : null;
            if (more == null) continue;
            for (OCDText t : more) n.refs().add(++i, new OCDStructNode.Ref(page, t.id()));
        }
        for (OCDStructNode c : n.children()) follow(c, page, tails);
    }

    /** The tables of every page, placed in the non-tagged structures; returns their boxes per page index, which
     *  {@link Figures} keeps out of: a table's rules, bands and shading are no picture. After the structure is built. */
    public static Map<Integer, List<JxRect>> place(OCDDocument doc) {
        Map<Integer, List<JxRect>> boxes = new HashMap<>();
        List<Table> all = new ArrayList<>();
        for (int pi = 0; pi < doc.pageCount(); pi++) {
            sugarcube.jexter.core.JxProgress.checkpoint();
            List<Table> found = detect(doc, pi);
            all.addAll(found);
            if (!found.isEmpty()) boxes.put(pi, found.stream().map(Table::box).toList());
        }
        for (OCDStructure st : doc.structures())
            if (("outline".equals(st.id()) || "heuristic".equals(st.id())) && st.root() != null)
                for (Table t : all) place(doc, st.root(), t);
        return boxes;
    }

    // ── what the page draws ─────────────────────────────────────────────────────

    /** The tables of one page: the grids first, then the ruled-row tables outside them. */
    static List<Table> detect(OCDDocument doc, int page) {
        List<Rule> rules = new ArrayList<>();
        List<JxRect> marks = new ArrayList<>();
        List<OCDText> runs = new ArrayList<>();
        Map<OCDText, JxTransform> frames = new IdentityHashMap<>();
        collect(doc, doc.page(page).content(), JxTransform.IDENTITY, rules, marks, runs, frames);
        if (runs.isEmpty() || rules.isEmpty()) return List.of();
        List<Rule> hs = merge(rules.stream().filter(Rule::horizontal).toList(), true);
        List<Rule> vs = merge(rules.stream().filter(r -> !r.horizontal()).toList(), false);
        List<Table> tables = new ArrayList<>(grids(page, hs, vs, marks, runs, frames));
        tables.addAll(ruledRows(page, hs, vs, marks, runs, frames, tables));
        return tables;
    }

    /** The page's rules, its other marks (any drawing that is no rule: a bar, a curve, a picture) and its runs:
     *  groups pass their transform on; a hidden layer, running furniture and invisible text are not what the page
     *  draws. */
    private static void collect(OCDDocument doc, List<OCDNode> nodes, JxTransform outer, List<Rule> rules, List<JxRect> marks,
                                List<OCDText> runs, Map<OCDText, JxTransform> frames) {
        for (OCDNode n : nodes) {
            if (doc.hides(n) || Furniture.isRunning(n)) continue;
            if (n instanceof OCDText t) {
                if (!t.text().isBlank() && !t.isInvisible()) { runs.add(t); frames.put(t, outer); }
            } else if (n instanceof OCDPath path) {
                if (!rules(path, outer.concat(path.transform()), rules)) marks.add(outer.apply(path.ink()));
            } else if (n instanceof OCDImage im) {
                marks.add(outer.apply(im.ink()));
            } else if (n instanceof OCDGroup g) {
                collect(doc, g.children(), outer.concat(g.transform()), rules, marks, runs, frames);
            }
        }
    }

    /** The rules a path draws: each straight axis-aligned side it strokes, and each sub-path it fills that is
     *  thin enough to be a rule, or an axis-aligned box (a shaded cell, a band) whose sides part cells. White on
     *  paper is none. False when the path is a mark: a curve, or a filled shape that is no box. */
    private static boolean rules(OCDPath path, JxTransform t, List<Rule> out) {
        if (path.geometry() == null || path.ink().isEmpty()) return true;
        boolean stroked = path.isStroked(), filled = path.isFilled() && path.fill() != 0xFFFFFFFF;
        PathIterator it = path.geometry().getPathIterator(t.awt());
        double[] c = new double[6];
        double sx = 0, sy = 0, px = 0, py = 0;
        List<double[]> sub = new ArrayList<>();
        boolean curved = false, mark = false;
        while (!it.isDone()) {
            int seg = it.currentSegment(c);
            switch (seg) {
                case PathIterator.SEG_MOVETO -> {
                    if (filled && !box(sub, curved, out)) mark = true;
                    sub.clear();
                    curved = false;
                    sx = px = c[0]; sy = py = c[1];
                    sub.add(new double[] { px, py });
                }
                case PathIterator.SEG_LINETO -> {
                    if (stroked && !side(px, py, c[0], c[1], out)) mark = true;        // a slanted stroke: a drawing
                    px = c[0]; py = c[1];
                    sub.add(new double[] { px, py });
                }
                case PathIterator.SEG_CLOSE -> {
                    if (stroked && !side(px, py, sx, sy, out)) mark = true;
                    px = sx; py = sy;
                }
                default -> {                                                       // a curve: no rule, and no box
                    curved = mark = true;
                    int end = seg == PathIterator.SEG_QUADTO ? 2 : 4;
                    px = c[end]; py = c[end + 1];
                }
            }
            it.next();
        }
        if (filled && !box(sub, curved, out)) mark = true;
        return !mark;
    }

    /** A stroked side: a rule when it is long and axis-aligned. False when it is slanted — a stroke that is no
     *  rule and no tick (a short axis-aligned one) either, the stuff of a curve or an arrow. */
    private static boolean side(double x0, double y0, double x1, double y1, List<Rule> out) {
        double dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        if (dy <= 0.5 && dx >= MIN_RULE) out.add(new Rule(true, (y0 + y1) / 2, Math.min(x0, x1), Math.max(x0, x1)));
        else if (dx <= 0.5 && dy >= MIN_RULE) out.add(new Rule(false, (x0 + x1) / 2, Math.min(y0, y1), Math.max(y0, y1)));
        else return dx <= 0.5 || dy <= 0.5;
        return true;
    }

    /** A filled sub-path: when it is an axis-aligned box, a thin one is a rule along its length, a wider one gives
     *  its four sides. False when it is no box. */
    private static boolean box(List<double[]> pts, boolean curved, List<Rule> out) {
        if (pts.isEmpty()) return true;
        if (pts.size() < 3 || curved) return false;
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (double[] q : pts) { x0 = Math.min(x0, q[0]); x1 = Math.max(x1, q[0]); y0 = Math.min(y0, q[1]); y1 = Math.max(y1, q[1]); }
        for (double[] q : pts)                                                     // every corner on the bounds
            if (Math.min(Math.abs(q[0] - x0), Math.abs(q[0] - x1)) > 0.5 || Math.min(Math.abs(q[1] - y0), Math.abs(q[1] - y1)) > 0.5) return false;
        double w = x1 - x0, h = y1 - y0;
        if (h <= THIN && w >= MIN_RULE) out.add(new Rule(true, (y0 + y1) / 2, x0, x1));
        else if (w <= THIN && h >= MIN_RULE) out.add(new Rule(false, (x0 + x1) / 2, y0, y1));
        else if (w >= MIN_RULE && h >= MIN_RULE) {
            out.add(new Rule(true, y0, x0, x1));
            out.add(new Rule(true, y1, x0, x1));
            out.add(new Rule(false, x0, y0, y1));
            out.add(new Rule(false, x1, y0, y1));
        }
        return true;
    }

    /** Rules snapped to shared lines (within {@link #SNAP} across) and joined along them where they meet. */
    static List<Rule> merge(List<Rule> rules, boolean horizontal) {
        List<Rule> sorted = new ArrayList<>(rules);
        sorted.sort(Comparator.comparingDouble(Rule::at));
        List<List<Rule>> lines = new ArrayList<>();
        for (Rule r : sorted) {
            List<Rule> last = lines.isEmpty() ? null : lines.get(lines.size() - 1);
            if (last != null && r.at() - last.get(0).at() <= SNAP) last.add(r);
            else lines.add(new ArrayList<>(List.of(r)));
        }
        List<Rule> out = new ArrayList<>();
        for (List<Rule> line : lines) {
            double at = line.stream().mapToDouble(Rule::at).average().orElse(0);
            line.sort(Comparator.comparingDouble(Rule::lo));
            double lo = line.get(0).lo(), hi = line.get(0).hi();
            for (Rule r : line.subList(1, line.size())) {
                if (r.lo() <= hi + SNAP) hi = Math.max(hi, r.hi());
                else { out.add(new Rule(horizontal, at, lo, hi)); lo = r.lo(); hi = r.hi(); }
            }
            out.add(new Rule(horizontal, at, lo, hi));
        }
        return out;
    }

    // ── the words, by column ────────────────────────────────────────────────────

    /** A glyph's x on the page. */
    private static double gx(OCDText t, JxTransform frame, OCDText.Glyph g) {
        return frame.apply(t.glyphPageX(g), 0).x();
    }

    /** The pieces of the runs set across {@code box}'s band: each run cut where a column line ({@code xs}) falls
     *  between two of its glyphs, a blank glyph riding with the one before it; only the pieces centred in the box. */
    private static List<Piece> pieces(List<OCDText> runs, Map<OCDText, JxTransform> frames, JxRect box, double[] xs) {
        List<Piece> out = new ArrayList<>();
        for (OCDText t : runs) {
            JxTransform f = frames.get(t);
            JxRect band = f.apply(t.bounds());
            if (band.cy() <= box.y() || band.cy() >= box.maxY()) continue;
            List<OCDText.Glyph> gs = t.glyphs();
            int from = 0, col = Integer.MIN_VALUE;
            for (int i = 0; i < gs.size(); i++) {
                if (gs.get(i).isBlank()) continue;
                int c = column(xs, gx(t, f, gs.get(i)));
                if (c == col) continue;
                if (col != Integer.MIN_VALUE) {
                    if (!gs.get(i - 1).isBlank() && gx(t, f, gs.get(i)) - gx(t, f, gs.get(i - 1)) < WORD * t.fontSize()) continue;   // inside a word set across the line: whole
                    piece(out, t, f, band, from, i, box);
                    from = i;
                }
                col = c;
            }
            piece(out, t, f, band, from, gs.size(), box);
        }
        return out;
    }

    private static void piece(List<Piece> out, OCDText t, JxTransform f, JxRect band, int from, int to, JxRect box) {
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (OCDText.Glyph g : t.glyphs().subList(from, to)) {
            if (g.isBlank()) continue;
            double x = gx(t, f, g);
            lo = Math.min(lo, x);
            hi = Math.max(hi, x + GLYPH * t.fontSize());
        }
        if (lo > hi) return;
        JxRect b = new JxRect(lo, band.y(), hi - lo, band.height());
        if (b.cx() > box.x() && b.cx() < box.maxX()) out.add(new Piece(t, from, to, b));
    }

    /** How many of the lines {@code xs} lie at or left of {@code x}: 0 left of them all. */
    private static int column(double[] xs, double x) {
        int c = 0;
        for (double line : xs) if (x >= line) c++;
        return c;
    }

    /** The pieces whose centre lies in {@code box}, in reading order (top to bottom, left to right). */
    private static List<Piece> inside(List<Piece> pieces, JxRect box) {
        List<Piece> in = new ArrayList<>();
        for (Piece p : pieces) if (p.cx() > box.x() && p.cx() < box.maxX() && p.cy() > box.y() && p.cy() < box.maxY()) in.add(p);
        in.sort(Comparator.comparingDouble((Piece p) -> -Math.round(p.cy())).thenComparingDouble(p -> p.box().x()));
        return in;
    }

    // ── 1 · grids ──────────────────────────────────────────────────────────────

    /** The ruled grids: cells closed by four rules, grouped by shared corners, read on their own lines. */
    private static List<Table> grids(int page, List<Rule> hs, List<Rule> vs, List<JxRect> marks, List<OCDText> runs, Map<OCDText, JxTransform> frames) {
        List<double[]> pts = new ArrayList<>();                                    // the crossings
        for (Rule h : hs) for (Rule v : vs)
            if (v.at() >= h.lo() - SNAP && v.at() <= h.hi() + SNAP && h.at() >= v.lo() - SNAP && h.at() <= v.hi() + SNAP)
                pts.add(new double[] { v.at(), h.at() });
        if (pts.size() < 4 || pts.size() > MAX_CROSSINGS) return List.of();          // a hatching, a mesh: no table
        Set<String> corners = new HashSet<>();
        Map<Double, List<Double>> byX = new TreeMap<>(), byY = new TreeMap<>();   // each line's crossings, in order
        for (double[] q : pts) {
            corners.add(key(q[0], q[1]));
            byX.computeIfAbsent(q[0], k -> new ArrayList<>()).add(q[1]);
            byY.computeIfAbsent(q[1], k -> new ArrayList<>()).add(q[0]);
        }
        byX.values().forEach(l -> l.sort(null));
        byY.values().forEach(l -> l.sort(null));

        List<JxRect> cells = new ArrayList<>();                                    // each smallest closed box, from its lower left
        for (double[] q : pts) {
            double x = q[0], y = q[1];
            List<Double> ups = byX.get(x).stream().filter(o -> o > y && ruled(vs, x, y, o)).toList();
            List<Double> rights = byY.get(y).stream().filter(o -> o > x && ruled(hs, y, x, o)).toList();
            search:
            for (double top : ups)
                for (double right : rights)
                    if (corners.contains(key(right, top)) && ruled(hs, top, x, right) && ruled(vs, right, y, top)) {
                        cells.add(new JxRect(x, y, right - x, top - y));
                        break search;
                    }
        }
        if (cells.isEmpty()) return List.of();

        // cells sharing a corner are one drawing; a drawing is cut at its rows and columns without a word (the white
        // between two tables framed side by side, between a table and a framed chart), and what is left are tables
        List<Piece> all = pieces(runs, frames, new JxRect(-1e6, -1e6, 2e6, 2e6), vs.stream().mapToDouble(Rule::at).sorted().toArray());
        Set<JxRect> worded = new HashSet<>();
        for (JxRect c : cells) if (!inside(all, c).isEmpty()) worded.add(c);
        int[] parent = new int[cells.size()];
        for (int i = 0; i < parent.length; i++) parent[i] = i;
        Map<String, Integer> seen = new HashMap<>();
        for (int i = 0; i < cells.size(); i++) {
            JxRect c = cells.get(i);
            for (String k : List.of(key(c.x(), c.y()), key(c.maxX(), c.y()), key(c.x(), c.maxY()), key(c.maxX(), c.maxY()))) {
                Integer j = seen.putIfAbsent(k, i);
                if (j != null) parent[find(parent, i)] = find(parent, j);
            }
        }
        Map<Integer, List<JxRect>> drawings = new TreeMap<>();
        for (int i = 0; i < cells.size(); i++) drawings.computeIfAbsent(find(parent, i), k -> new ArrayList<>()).add(cells.get(i));
        List<List<JxRect>> groups = new ArrayList<>();
        for (List<JxRect> d : drawings.values()) separate(d, worded, groups);

        List<Table> out = new ArrayList<>();
        for (List<JxRect> g : groups) {
            double[] xs = g.stream().flatMapToDouble(c -> DoubleStream.of(c.x(), c.maxX())).distinct().sorted().toArray();
            double[] ys = g.stream().flatMapToDouble(c -> DoubleStream.of(c.y(), c.maxY())).distinct().sorted().toArray();
            int cols = xs.length - 1, rows = ys.length - 1;
            if (rows < 2 || cols < 2) continue;
            JxRect drawn = g.stream().reduce(JxRect::union).orElseThrow();
            if (drawn.width() < MIN_WIDE / 2 || drawn.height() < 2 * MIN_GAP) continue;      // a tag, a legend key
            double area = g.stream().mapToDouble(c -> c.width() * c.height()).sum();
            double box = drawn.width() * drawn.height();
            if (area < TILED * box || area > (2 - TILED) * box) continue;              // cells that do not tile a box, or overlap: a chart's bars and tags
            if (crossed(g, marks) || overlap(g)) continue;                             // a plot: its curve runs across the
                                                                                       // cells, its legend box over its guides
            List<Piece> ps = pieces(runs, frames, drawn, xs);
            List<Cell> table = new ArrayList<>();
            for (JxRect c : g) {
                int col = index(xs, c.x()), top = index(ys, c.maxY()), span = index(xs, c.maxX()) - col, row = rows - top, h = top - index(ys, c.y());
                List<Piece> in = inside(ps, c);
                // a cell over several columns whose words stand in several of them is those cells, their rule undrawn
                // (only the header carries the verticals); a merged cell's words stand in one place
                Set<Integer> stand = new HashSet<>();
                for (Piece p : in) stand.add(column(xs, p.cx()) - 1);
                if (span > 1 && stand.size() > 1) {
                    for (int k = col; k < col + span; k++) {
                        final int at = k;
                        table.add(new Cell(row, k, h, 1, in.stream().filter(p -> column(xs, p.cx()) - 1 == at).toList()));
                    }
                } else table.add(new Cell(row, col, h, span, in));
            }
            int first = table.size();
            table = apart(table);
            boolean split = table.size() > first;
            if (copy(table)) continue;                                              // a frame round copy, not a table
            if (table.stream().filter(c -> !c.pieces().isEmpty()).count() < WORDED * table.size()) continue;   // mostly empty boxes: a drawing
            Table t = table(page, drawn, table, split && whole(table) ? 1 : -1);   // rows told by their lines, under a header its own rule parts
            if (t != null) out.add(t);
        }
        return out;
    }

    /** A grid ruled round its groups of rows only (LaTeX's « hline » over the header and the total): a row of it whose cells
     *  hold the same lines, each filling every column the row fills, is that many rows. A wrapped cell leaves a line with
     *  a hole, and stays one. */
    private static List<Cell> apart(List<Cell> cells) {
        List<Cell> out = new ArrayList<>();
        int rows = cells.stream().mapToInt(c -> c.row() + c.rows()).max().orElse(0), shift = 0;
        for (int r = 0; r < rows; r++) {
            final int at = r;
            List<Cell> row = cells.stream().filter(c -> c.row() == at).toList();
            boolean alone = row.stream().allMatch(c -> c.rows() == 1) && cells.stream().noneMatch(c -> c.row() < at && c.row() + c.rows() > at);
            List<Double> lines = new ArrayList<>();                                // the baselines of the row's words, top first
            double tall = row.stream().flatMap(c -> c.pieces().stream()).mapToDouble(p -> p.box().height()).max().orElse(0);
            row.stream().flatMap(c -> c.pieces().stream()).mapToDouble(Piece::cy).boxed().sorted(Comparator.reverseOrder())
               .forEach(y -> { if (lines.isEmpty() || lines.getLast() - y > tall / 2) lines.add(y); });
            List<Cell> filled = row.stream().filter(c -> !c.pieces().isEmpty()).toList();
            boolean each = alone && lines.size() > 1 && filled.size() > 1 && filled.stream().allMatch(c -> lines.stream().allMatch(y -> c.pieces().stream().anyMatch(p -> Math.abs(p.cy() - y) <= tall / 2)));
            if (!each) { for (Cell c : row) out.add(new Cell(r + shift, c.col(), c.rows(), c.cols(), c.pieces())); continue; }
            for (int k = 0; k < lines.size(); k++) {
                double y = lines.get(k);
                for (Cell c : row) out.add(new Cell(r + shift + k, c.col(), 1, c.cols(), c.pieces().stream().filter(p -> Math.abs(p.cy() - y) <= tall / 2).toList()));
            }
            shift += lines.size() - 1;
        }
        return out;
    }

    /** Whether the first row stands alone: no cell of it runs into the next. */
    private static boolean whole(List<Cell> cells) { return cells.stream().filter(c -> c.row() == 0).allMatch(c -> c.rows() == 1); }

    /** The tables of one drawing: its cells cut at every row and column of the grid no worded cell covers, the
     *  empty margins dropped; a sliver narrower than {@link #MIN_GAP} (the white between a double rule) is dropped,
     *  never cut at. */
    private static void separate(List<JxRect> cells, Set<JxRect> worded, List<List<JxRect>> out) {
        for (boolean byColumn : new boolean[] { true, false }) {
            double[] lines = cells.stream().flatMapToDouble(c -> byColumn ? DoubleStream.of(c.x(), c.maxX()) : DoubleStream.of(c.y(), c.maxY()))
                                  .distinct().sorted().toArray();
            for (int k = 0; k + 1 < lines.length; k++) {
                double lo = lines[k], hi = lines[k + 1];
                boolean used = cells.stream().anyMatch(c -> worded.contains(c)
                        && (byColumn ? c.x() <= lo && c.maxX() >= hi : c.y() <= lo && c.maxY() >= hi));
                if (used) continue;
                if (hi - lo < MIN_GAP) {
                    List<JxRect> kept = cells.stream().filter(c -> byColumn ? c.x() < lo || c.maxX() > hi : c.y() < lo || c.maxY() > hi).toList();
                    if (kept.size() < cells.size()) { separate(kept, worded, out); return; }
                    continue;
                }
                List<JxRect> before = new ArrayList<>(), after = new ArrayList<>();          // what lies on each side; across, dropped
                for (JxRect c : cells) {
                    double a = byColumn ? c.x() : c.y(), b = byColumn ? c.maxX() : c.maxY();
                    if (b <= lo) before.add(c); else if (a >= hi) after.add(c);
                }
                if (!before.isEmpty()) separate(before, worded, out);
                if (!after.isEmpty()) separate(after, worded, out);
                return;
            }
        }
        out.add(cells);
    }

    /** Whether the words of a grid are mostly in cells holding prose: a frame drawn round copy. */
    private static boolean copy(List<Cell> cells) {
        int words = 0, prose = 0;
        for (Cell c : cells) {
            int n = 0;
            for (Piece p : c.pieces()) n += p.text().trim().split("\\s+").length;
            words += n;
            if (n > PROSE) prose += n;
        }
        return words > 0 && prose > COPY * words;
    }

    private static int find(int[] parent, int i) { while (parent[i] != i) i = parent[i] = parent[parent[i]]; return i; }
    private static String key(double x, double y) { return Math.round(x * 10) + ":" + Math.round(y * 10); }
    private static int index(double[] lines, double v) {
        for (int i = 0; i < lines.length; i++) if (lines[i] == v) return i;
        return -1;
    }

    /** Whether a rule on line {@code at} covers {@code lo..hi}. */
    private static boolean ruled(List<Rule> rules, double at, double lo, double hi) {
        for (Rule r : rules) if (r.at() == at && r.lo() <= lo + SNAP && r.hi() >= hi - SNAP) return true;
        return false;
    }

    // ── 2 · rules or bands, columns from white space ────────────────────────────

    /** Tables bounded by three horizontal rules or more sharing their ends, with no vertical inside. */
    private static List<Table> ruledRows(int page, List<Rule> hs, List<Rule> vs, List<JxRect> marks, List<OCDText> runs,
                                         Map<OCDText, JxTransform> frames, List<Table> grids) {
        List<Table> out = new ArrayList<>();
        Set<Rule> used = new HashSet<>();
        List<Rule> sorted = new ArrayList<>(hs);
        sorted.sort(Comparator.comparingDouble(Rule::at).reversed());               // top first
        for (Rule top : sorted) {
            if (used.contains(top) || top.length() < MIN_WIDE) continue;
            List<Rule> set = new ArrayList<>();
            for (Rule r : sorted)
                if (r.at() <= top.at() && Math.abs(r.lo() - top.lo()) <= SNAP && Math.abs(r.hi() - top.hi()) <= SNAP) set.add(r);
            if (set.size() < 3) continue;
            used.addAll(set);
            Rule bottom = set.get(set.size() - 1);
            JxRect box = new JxRect(top.lo(), bottom.at(), top.length(), top.at() - bottom.at());
            if (grids.stream().anyMatch(g -> g.box().intersects(box))) continue;
            if (vs.stream().anyMatch(v -> v.at() > box.x() + SNAP && v.at() < box.maxX() - SNAP && v.lo() < box.maxY() - SNAP && v.hi() > box.y() + SNAP))
                continue;                                                           // verticals inside: a grid's, or a drawing
            if (marks.stream().anyMatch(m -> box.inflate(SNAP, SNAP).contains(m) || m.intersects(box) && m.width() < box.width() * 0.9))
                continue;                                                           // bars, curves, a picture: a chart, not a table
            Table t = ruledRows(page, box, set.stream().map(Rule::at).toList(), runs, frames);
            if (t != null) out.add(t);
        }
        return out;
    }

    private static Table ruledRows(int page, JxRect box, List<Double> edges, List<OCDText> runs, Map<OCDText, JxTransform> frames) {
        List<Piece> words = inside(pieces(runs, frames, box, new double[0]), box);
        if (words.isEmpty()) return null;
        // the columns: the white gaps no glyph covers, MIN_GAP wide or more, between the leftmost and rightmost ink
        List<double[]> ink = new ArrayList<>();
        for (Piece p : words)
            for (OCDText.Glyph g : p.run().glyphs().subList(p.from(), p.to()))
                if (!g.isBlank()) { double x = gx(p.run(), frames.get(p.run()), g); ink.add(new double[] { x, x + GLYPH * p.run().fontSize() }); }
        ink.sort(Comparator.comparingDouble(a -> a[0]));
        List<Double> cuts = new ArrayList<>();
        double end = ink.get(0)[1];
        for (double[] c : ink) {
            if (c[0] - end >= MIN_GAP) cuts.add((end + c[0]) / 2);
            end = Math.max(end, c[1]);
        }
        if (cuts.isEmpty()) return null;
        double[] xs = cuts.stream().mapToDouble(Double::doubleValue).toArray();
        List<Piece> ps = inside(pieces(runs, frames, box, xs), box);

        // copy is no table: a cell holds a few words, on median
        List<Integer> counts = new ArrayList<>();
        for (Piece p : ps) counts.add(p.text().trim().split("\\s+").length);
        counts.sort(null);
        if (counts.get(counts.size() / 2) > MAX_WORDS) return null;

        // the lines, top to bottom; the rows the bands when more than two each hold a line, else the lines
        List<List<Piece>> lines = new ArrayList<>();
        for (Piece p : ps) {
            List<Piece> line = lines.isEmpty() ? null : lines.get(lines.size() - 1);
            if (line != null && Math.abs(line.get(0).cy() - p.cy()) <= line.get(0).box().height() / 2) line.add(p);
            else lines.add(new ArrayList<>(List.of(p)));
        }
        boolean banded = edges.size() - 1 > 2 && everyBandHolds(edges, lines);
        List<List<Piece>> rows = new ArrayList<>();
        if (banded) {
            for (int b = 0; b + 1 < edges.size(); b++) {
                double y1 = edges.get(b), y0 = edges.get(b + 1);
                List<List<Piece>> held = lines.stream().filter(l -> l.get(0).cy() < y1 && l.get(0).cy() > y0).toList();
                List<Piece> band = new ArrayList<>();
                for (List<Piece> l : held) band.addAll(l);
                int whole = filled(band, xs);                                    // each line fills the columns the band does: a group of rows,
                if (whole > 1 && held.stream().allMatch(l -> filled(l, xs) == whole)) rows.addAll(held);   // no row wrapped over lines
                else rows.add(band);
            }
        } else rows.addAll(lines);
        if (rows.size() < 2) return null;

        int cols = xs.length + 1, full = 0;
        List<Cell> cells = new ArrayList<>();
        for (int r = 0; r < rows.size(); r++) {
            int filled = 0;
            for (int c = 0; c < cols; c++) {
                List<Piece> cell = new ArrayList<>();
                for (Piece p : rows.get(r)) if (column(xs, p.cx()) == c) cell.add(p);
                if (!cell.isEmpty()) filled++;
                cells.add(new Cell(r, c, 1, 1, cell));
            }
            if (filled >= 2) full++;
        }
        if (full * 5 < rows.size() * 3) return null;                               // three rows in five fill two cells or more
        boolean ruledHeader = !banded && rows.get(0).get(0).cy() > edges.get(1) && rows.get(1).get(0).cy() < edges.get(1);
        return table(page, box, cells, ruledHeader ? 1 : -1);
    }

    private static int filled(List<Piece> pieces, double[] xs) { return (int) pieces.stream().mapToInt(p -> column(xs, p.cx())).distinct().count(); }

    private static boolean everyBandHolds(List<Double> edges, List<List<Piece>> lines) {
        for (int b = 0; b + 1 < edges.size(); b++) {
            double y1 = edges.get(b), y0 = edges.get(b + 1);
            if (lines.stream().noneMatch(l -> l.get(0).cy() < y1 && l.get(0).cy() > y0)) return false;
        }
        return true;
    }

    /** A table from its cells, when it holds words in two rows or more; {@code header} rows of header when the
     *  drawing says so, else (-1) as many as {@link #styledApart} finds. */
    private static Table table(int page, JxRect box, List<Cell> cells, int header) {
        if (cells.stream().filter(c -> !c.pieces().isEmpty()).mapToInt(Cell::row).distinct().count() < 2) return null;
        List<Cell> sorted = new ArrayList<>(cells);
        sorted.sort(Comparator.comparingInt(Cell::row).thenComparingInt(Cell::col));
        return new Table(page, box, sorted, header >= 0 ? header : styledApart(sorted));
    }

    /** The fewest first rows set in fonts or sizes no row under them uses, no merged cell crossing the line under
     *  them, with a body left under them; 0 when none. */
    private static int styledApart(List<Cell> cells) {
        int rows = cells.stream().mapToInt(c -> c.row() + c.rows()).max().orElse(0);
        for (int k = 1; k < rows; k++) {
            final int line = k;
            if (cells.stream().anyMatch(c -> c.row() < line && c.row() + c.rows() > line)) continue;
            Set<String> head = new HashSet<>(), body = new HashSet<>();
            for (Cell c : cells) for (Piece p : c.pieces()) (c.row() < line ? head : body).add(style(p.run()));
            if (head.isEmpty() || body.isEmpty()) continue;
            if (head.stream().noneMatch(body::contains)) return k;
        }
        return 0;
    }

    private static String style(OCDText t) { return t.fontId() + "@" + Math.round(t.fontSize() * 10); }

    // ── cutting the runs ────────────────────────────────────────────────────────

    /** Replaces each run of {@code cuts} by its pieces, in place, wherever it sits in the tree. */
    private static void split(List<OCDNode> nodes, Map<OCDText, List<int[]>> cuts, Map<String, List<OCDText>> tails) {
        for (int i = 0; i < nodes.size(); i++) {
            OCDNode n = nodes.get(i);
            if (n instanceof OCDGroup g) { split(g.children(), cuts, tails); continue; }
            if (!(n instanceof OCDText t) || !cuts.containsKey(t)) continue;
            List<int[]> ranges = new ArrayList<>(cuts.get(t));
            ranges.sort(Comparator.comparingInt(r -> r[0]));
            List<OCDText> parts = new ArrayList<>();
            int at = 0;
            for (int[] r : ranges) {                                               // what no column holds rides as it is
                if (r[0] > at) parts.add(part(t, at, r[0]));
                parts.add(part(t, r[0], r[1]));
                at = r[1];
            }
            if (at < t.count()) parts.add(part(t, at, t.count()));
            parts.get(0).id(t.id());                                               // the first keeps the run's id
            if (t.id() != null && parts.size() > 1) tails.put(t.id(), parts.subList(1, parts.size()));
            nodes.remove(i);
            nodes.addAll(i, parts);
            i += parts.size() - 1;
        }
    }

    private static OCDText part(OCDText t, int from, int to) {
        OCDText p = t.copyState();
        for (OCDText.Glyph g : t.glyphs().subList(from, to)) p.add(g);
        return p;
    }

    // ── in the logical tree ─────────────────────────────────────────────────────

    /** Put {@code t} in the tree of {@code root} in place of the blocks it covers — unless one reaches out of it,
     *  or its words are a CELL's already (a second analysis of a container). */
    private static void place(OCDDocument doc, OCDStructNode root, Table t) {
        Map<String, JxRect> boxes = new HashMap<>();
        boxes(doc.page(t.page()).content(), JxTransform.IDENTITY, boxes);
        Set<String> ids = new HashSet<>();
        for (Cell c : t.cells()) for (Piece p : c.pieces()) ids.add(p.run().id());
        List<OCDStructNode[]> covered = new ArrayList<>();                         // {parent, child}
        if (!walk(root, t.page(), boxes, t.box().inflate(SNAP, SNAP), ids, covered) || covered.isEmpty()) return;
        OCDStructNode table = tree(t);
        OCDStructNode parent = covered.get(0)[0];
        parent.children().set(parent.children().indexOf(covered.get(0)[1]), table);
        for (OCDStructNode[] c : covered.subList(1, covered.size())) c[0].children().remove(c[1]);
    }

    private static OCDStructNode tree(Table t) {
        OCDStructNode table = new OCDStructNode(OCDStructNode.Type.TABLE);
        OCDStructNode row = null;
        int current = -1;
        Set<String> once = new HashSet<>();                                        // a run no column cut is one cell's
        for (Cell c : t.cells()) {
            if (c.row() != current) { row = new OCDStructNode(OCDStructNode.Type.ROW); table.add(row); current = c.row(); }
            OCDStructNode cell = new OCDStructNode(OCDStructNode.Type.CELL).rowSpan(c.rows()).colSpan(c.cols());
            if (c.row() < t.header()) cell.header(OCDStructNode.HeaderKind.COLUMN);
            for (Piece p : c.pieces()) if (once.add(p.run().id())) cell.addRef(t.page(), p.run().id());
            row.add(cell);
        }
        return table;
    }

    /** Collects the blocks of {@code page} inside {@code box}, each with its parent; false when a block holds words
     *  inside it and others outside, or the words are a CELL's already. */
    private static boolean walk(OCDStructNode parent, int page, Map<String, JxRect> boxes, JxRect box, Set<String> ids,
                                List<OCDStructNode[]> covered) {
        for (OCDStructNode c : parent.children()) {
            if (c.type() == OCDStructNode.Type.CELL && c.refs().stream().anyMatch(r -> r.page() == page && ids.contains(r.nodeId())))
                return false;
            boolean in = false, out = false;
            for (OCDStructNode.Ref r : c.refs()) {
                JxRect b = r.page() == page ? boxes.get(r.nodeId()) : null;
                if (r.page() != page) out = true;
                else if (b == null) continue;
                else if (box.contains(b)) in = true;
                else if (mostlyIn(b, box)) return false;
                else out = true;
            }
            if (in && out) return false;
            if (in) covered.add(new OCDStructNode[] { parent, c });
            else if (!walk(c, page, boxes, box, ids, covered)) return false;
        }
        return true;
    }

    /** Whether half of {@code b} or more lies inside {@code box}: a run that only grazes it is outside — a caption
     *  set close over a table's top rule reaches across it with its descenders. */
    private static boolean mostlyIn(JxRect b, JxRect box) {
        if (!b.intersects(box)) return false;
        JxRect i = b.intersection(box);
        return i.width() * i.height() * 2 >= b.width() * b.height();
    }

    /** Whether a drawing that is no rule — a curve, a slanted stroke, a bar, a picture — reaches across a cell's
     *  border: a table holds words, and a mark in a cell stays in it; a plot's frame and guides close boxes, and its
     *  curve crosses them. */
    private static boolean crossed(List<JxRect> cells, List<JxRect> marks) {
        for (JxRect m : marks) {
            boolean in = false, held = false;
            for (JxRect c : cells) {
                if (!c.intersects(m)) continue;
                in = true;
                if (c.inflate(SNAP, SNAP).contains(m)) { held = true; break; }
            }
            if (in && !held) return true;
        }
        return false;
    }

    /** Whether two cells cover the same ground: a grid's cells tile its box; a plot's frame, dashed guides and
     *  legend box close boxes that cross into each other (GeoTopo's sine chart: two cells held one formula). */
    private static boolean overlap(List<JxRect> cells) {
        for (int i = 0; i < cells.size(); i++)
            for (int j = i + 1; j < cells.size(); j++) {
                JxRect a = cells.get(i), b = cells.get(j);
                if (!a.intersects(b)) continue;
                JxRect x = a.intersection(b);
                if (x.width() > SNAP && x.height() > SNAP) return true;
            }
        return false;
    }

    /** Page-space boxes of a level's paragraphs and runs, by id; returns the level's union. */
    private static JxRect boxes(List<OCDNode> nodes, JxTransform outer, Map<String, JxRect> out) {
        JxRect all = null;
        for (OCDNode n : nodes) {
            JxRect b = null;
            if (n instanceof OCDText t) b = t.text().isBlank() ? null : outer.apply(t.bounds());
            else if (n instanceof OCDGroup g) b = boxes(g.children(), outer.concat(g.transform()), out);
            if (b == null) continue;
            if (n.id() != null && (n instanceof OCDText || n instanceof OCDParagraph)) out.put(n.id(), b);
            all = all == null ? b : all.union(b);
        }
        return all;
    }
}
