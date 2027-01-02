package sugarcube.jexter.ocd.analysis;

import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxClock;
import sugarcube.jexter.ocd.analysis.Segmenter.Block;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDGroup;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDParagraph;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDStructure;
import sugarcube.jexter.ocd.model.OCDText;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Derives the logical {@link OCDStructNode} tree from the {@link Segmenter.Block}s of the document — the
 * same blocks the physical layer ({@link Paragrapher} &rarr; {@link OCDParagraph}) was built from, read
 * back by {@link Segmenter#fromParagraph} (no re-segmentation). Blocks are read per page in the content's
 * order, the reading order {@link XYCut} gave it, then each text block is labelled HEADING or PARAGRAPH.
 *
 * <p><b>Scope: text, titles and lists.</b> This pass emits HEADING, PARAGRAPH, and LIST of ITEMs where the
 * geometry sets a block as an item ({@link Lists}). Tables and code are deferred to a model's pass in the host
 * (doc/ANALYSIS.md § 8); pictures are placed later by {@link Figures}.
 *
 * <p><b>Headings are typographic, not lexical.</b> A block is a heading when {@link FontProfile} — the
 * document-wide style alphabet — ranks its size/weight as a recurring title style (size above body, or
 * bold at body size in a non-bold-body document), never from regex enumerator patterns. Running
 * heads/feet are excluded via {@link Furniture#isRunning} (the one authority). Additive only:
 * it references content by id and never alters a pixel.
 */
public final class StructureBuilder {

    private StructureBuilder() {}

    private static final int    HEADING_MAX_LINES = 2;      // a heading is a short label, never a flowing paragraph
    private static final int    DISPLAY_MAX_LINES = 4;      // set larger than the text, in a narrow column, it breaks more often
    private static final int    HEADING_MAX_CHARS = 160;    // brevity cap for the size/weight signals
    private static final double SUPER_RATIO       = 0.8;    // a pure-digit run <= this x the line size is a footnote-ref superscript

    /** Build the heuristic HEADING/PARAGRAPH tree. Headings come from the {@link FontProfile} recurrence —
     *  no size-ratio or table/list/figure parameters: those concerns are deferred to a model's pass in the host —
     *  except where the caller's {@link StyleRoles} name a block's style: then its rule decides, first.
     *
     *  @param doc   the document
     *  @param rules the caller's style rules ({@link StyleRoles#NONE}: the heuristic alone) */
    public static void build(OCDDocument doc, StyleRoles rules) {
        List<Block> blocks = new ArrayList<>();
        for (List<Block> pageBlocks : orderedBlocksByPage(doc).values()) blocks.addAll(pageBlocks);
        if (blocks.isEmpty()) return;

        FontProfile fp = FontProfile.of(doc);            // document-wide style alphabet — defines headings unambiguously
        OCDStructNode root = new OCDStructNode(OCDStructNode.Type.DOCUMENT);
        Deque<OCDStructNode> headings = new ArrayDeque<>();
        Paragraphs paragraphs = new Paragraphs(blocks);
        java.util.Set<Block> cells = cells(blocks);
        java.util.Set<Block> stacked = stacked(blocks, fp, doc);
        for (int i = 0; i < blocks.size(); i++) {
            Block b = blocks.get(i);
            OCDStructNode container = headings.isEmpty() ? root : headings.peek();
            String role = rules.role(b, doc);                      // the caller's word on the style, before any guess
            if ("skip".equals(role)) continue;
            if (role != null && role.startsWith("h")) {
                addHeading(b.page, Integer.parseInt(role.substring(1)), headingIds(b), headings, root);
                paragraphs.interrupt(b);
                continue;
            }
            if (isFurniture(b)) continue;                          // running heads and folios are no part of the text
            Block next = i + 1 < blocks.size() ? blocks.get(i + 1) : null;
            boolean label = role == null && !stacked.contains(b) && !(cells.contains(b) && !fp.isLarger(styleOf(b, doc)));
            if (label && isHeading(b, fp, doc)) { addHeading(b.page, level(b, fp, doc), headingIds(b), headings, root); paragraphs.interrupt(b); }
            else if (label && isLoneLabel(b, next, fp, doc)) { addHeading(b.page, OCDStructNode.headingLevel(fp.rank(styleOf(b, doc)) + under(fp)), headingIds(b), headings, root); paragraphs.interrupt(b); }
            else                  paragraphs.add(container, b);
        }
        doc.structures().removeIf(st -> "heuristic".equals(st.id()));     // idempotent re-run / generate-outline
        doc.addStructure(new OCDStructure("heuristic", "Heuristic", OCDStructure.Source.HEURISTIC)
                .by("StructureBuilder").at(JxClock.millis())
                .how("XY-Cut+ geometry \u00b7 FontProfile recurrence" + (rules.any() ? " \u00b7 styleRoles " + rules.text() : "")).root(root));
    }

    /** Collect the page's <b>text</b> blocks (read back from the physical paragraphs — no re-segmentation).
     *  Images and vector graphics are presentation, not structure, so they never enter the logical tree. */
    private static void collect(OCDDocument doc, List<OCDNode> nodes, int page, List<Block> out) {
        // Fragments of one text flow rejoin here: Paragrapher must split a block whose runs are interleaved in
        // paint order (a paragraph wraps a CONTIGUOUS paint span, or the stored page inverts), but that is a
        // presentation fact and the logical layer refuses to inherit it — one flow is one Block, hence one
        // PARAGRAPH, so Markdown / HTML / reflowable EPUB never see the split.
        List<List<OCDParagraph>> flows = new ArrayList<>();
        gather(nodes, flows, new HashMap<>());
        for (List<OCDParagraph> frags : flows) out.add(Segmenter.fromParagraphs(doc, frags, page));
    }

    /** Walk the level in reading order and bucket the paragraphs by flow: a whole paragraph opens its own
     *  bucket, a fragment joins the one its flow already opened. {@code flows} keeps the reading order,
     *  {@code byFlow} is only the index into it.
     *
     *  <p>Deliberately NOT {@code page.nodes()}: this walk must stop at a paragraph and never look inside
     *  it, and it must see the levels as the flow left them. Flattening it moves the reading indices —
     *  measured, and it breaks {@code write(read(x)) == x}. */
    private static void gather(List<OCDNode> nodes, List<List<OCDParagraph>> flows,
                               Map<Integer, List<OCDParagraph>> byFlow) {
        for (OCDNode n : nodes) {
            if (n instanceof OCDParagraph p) {
                List<OCDParagraph> bucket = p.isFragment() ? byFlow.get(p.flow()) : null;
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    flows.add(bucket);
                    if (p.isFragment()) byFlow.put(p.flow(), bucket);
                }
                bucket.add(p);
            } else if (n instanceof OCDGroup g) gather(g.children(), flows, byFlow);
        }
    }


    /** The document's text blocks per page, keyed by page index, in the content's order — the reading order
     *  {@link Paragrapher} set with the whole page in view (its photos and boxes included). The one block source
     *  shared by the heuristic outline and {@link BookmarkStructureBuilder}, so both read the same segmentation;
     *  a second cut over the text alone, blind to what screens it, read a column past a photo out of order. */
    static Map<Integer, List<Block>> orderedBlocksByPage(OCDDocument doc) {
        Map<Integer, List<Block>> byPage = new LinkedHashMap<>();
        for (int pi = 0; pi < doc.pageCount(); pi++) {
            List<Block> pageBlocks = new ArrayList<>();
            collect(doc, doc.page(pi).content(), pi, pageBlocks);
            byPage.put(pi, pageBlocks);
        }
        return byPage;
    }

    /**
     * THE wrapping authority, shared with {@link BookmarkStructureBuilder} so both trees reference blocks
     * identically: each text block becomes a PARAGRAPH — except a block that carries on, over a page or a column
     * break, the paragraph before it, which joins it. Those breaks are the press's, not the author's: a paragraph
     * they cut came out of every reflowable book and Markdown as two, the second starting mid-sentence.
     *
     * <p>Geometry decides: the paragraph wrapped and its last line is full by its own measure (a paragraph's
     * own end leaves its last line short), and the block's first line is not indented; the block is the first
     * text of the next page, in the same column or one as wide ({@link #continues}), or opens the next column of
     * the same page ({@link #continuesBeside}). One instance per tree walk; a heading or anything else between
     * the two ({@link #interrupt}) keeps them apart.
     */
    static final class Paragraphs {
        private final Map<Integer, List<Block>> pages = new HashMap<>();   // every block, by page: the columns they set
        private Block last;
        private OCDStructNode lastP;
        private int page = -1;
        // the paragraph the page break left open, and how many short blocks the new page read before its sequel
        private Block carry;
        private OCDStructNode carryP;
        private int held;

        // the list the last items opened, the left edge of the text it follows, and where its last item started
        private OCDStructNode list;
        private double listFrom = Double.NaN, itemX = Double.NaN;

        /** @param blocks every block the builder will add, in any order: a block's column is measured on them */
        Paragraphs(List<Block> blocks) {
            for (Block b : blocks) pages.computeIfAbsent(b.page, k -> new ArrayList<>()).add(b);
        }

        /** The width of the column {@code b} is set in: the widest line of the blocks of its page that start where it
         *  does. A paragraph's last line, cut from the rest by its first-line indent, is as short as its words. */
        private double measure(Block b) {
            double w = 0;
            for (Block o : pages.getOrDefault(b.page, List.of()))
                if (Math.abs(o.bounds.x() - b.bounds.x()) <= Math.max(1, b.size))
                    for (Segmenter.Line l : o.lines) w = Math.max(w, l.bounds.width());
            return w;
        }

        void add(OCDStructNode container, Block b) {
            List<OCDStructNode> kids = container.children();
            boolean listOpen = list != null && !kids.isEmpty() && kids.getLast() == list && b.page == page;
            double reference = listOpen ? listFrom : last != null && b.page == last.page ? last.bounds.x() : Double.NaN;
            String marker = Lists.marker(b, reference, listOpen ? itemX : Double.NaN);
            if (marker != null) { item(container, b, marker, listOpen, reference); return; }
            if (last != null && lastP != null && lastP.refs().size() == last.nodeIds.size() && !kids.isEmpty() && kids.getLast() == lastP && dropCap(last, b)) {
                for (String nid : b.nodeIds) lastP.addRef(b.page, nid);        // the letter and the paragraph it opens
                last = b;
                return;
            }
            boolean first = b.page != page;
            page = b.page;
            boolean open = last != null && !kids.isEmpty() && kids.get(kids.size() - 1) == lastP;
            if (first) { carry = open ? last : null; carryP = open ? lastP : null; held = 0; }
            if (!first && carryP != null && b.page == carry.page + 1 && kids.size() > held
                    && kids.get(kids.size() - 1 - held) == carryP && continues(carry, b, measure(b))) {
                for (String nid : b.nodeIds) carryP.addRef(b.page, nid);    // the sequel, past the labels read first:
                lastP = carryP; carry = null; carryP = null;               // they stay after the paragraph they cut
            } else if (open && (first ? b.page == last.page + 1 && continues(last, b, measure(b)) : b.page == last.page && continuesBeside(last, b))) {
                for (String nid : b.nodeIds) lastP.addRef(b.page, nid);
                carry = null; carryP = null;
            } else {
                lastP = new OCDStructNode(OCDStructNode.Type.PARAGRAPH);
                for (String nid : b.nodeIds) lastP.addRef(b.page, nid);
                container.add(lastP);
                if (carryP != null && b.page == carry.page + 1 && isLabel(b)) held++; else { carry = null; carryP = null; }
            }
            last = b;
        }

        /** {@code b} is an item: it joins the open list when it is of its kind and starts where its items do, else
         *  it opens a list of its own. An item never joins a paragraph, and what follows it opens a new one. */
        private void item(OCDStructNode container, Block b, String marker, boolean listOpen, double reference) {
            boolean ordered = Lists.ordered(marker);
            if (!listOpen || list.ordered() != ordered || !Lists.sameList(b, itemX)) {
                list = new OCDStructNode(OCDStructNode.Type.LIST).ordered(ordered);
                boolean heads = lastP != null && container.children().getLast() == lastP && lastP.refs().size() == last.nodeIds.size()
                        && Lists.heads(last, b, marker);         // a paragraph of that one block only
                if (heads) {                                  // the paragraph before it was its first item
                    container.children().removeLast();
                    OCDStructNode first = new OCDStructNode(OCDStructNode.Type.ITEM);
                    for (OCDStructNode.Ref r : lastP.refs()) first.addRef(r.page(), r.nodeId());
                    list.add(first);
                }
                container.add(list);
                listFrom = reference;
            }
            OCDStructNode it = new OCDStructNode(OCDStructNode.Type.ITEM);
            for (String nid : b.nodeIds) it.addRef(b.page, nid);
            list.add(it);
            itemX = b.bounds.x();
            page = b.page; last = b; lastP = null; carry = null; carryP = null;
        }

        /** A block that is not a paragraph (a heading): what follows it never joins what came before it. */
        void interrupt(Block b) { page = b.page; last = null; lastP = null; carry = null; carryP = null; list = null; }
    }

    /** {@code cap} is the drop cap of {@code b}: one letter, much larger, whose box reaches down beside the first line of the
     *  text set right after it. */
    static boolean dropCap(Block cap, Block b) {
        if (cap.page != b.page || b.lines.isEmpty() || cap.size < DROP * b.size || cap.text().strip().codePointCount(0, cap.text().strip().length()) != 1
                || !Character.isLetter(cap.text().strip().codePointAt(0))) return false;
        JxRect line = b.lines.getFirst().bounds;
        return line.cy() > cap.bounds.y() && line.cy() < cap.bounds.maxY() && line.x() >= cap.bounds.cx() && line.x() - cap.bounds.right() < cap.size;
    }
    private static final double DROP = 1.8;            // × the text's size: a letter this large opening it is a drop cap

    /** A label, a caption, a figure's legend: a few short lines. Read at the top of a page (an infographic set over
     *  the columns), they do not close the paragraph the page break cut — its sequel, read after them, joins it. */
    private static boolean isLabel(Block b) {
        return b.lines.size() < Figures.COLUMN && b.text().length() < Figures.LABEL;
    }

    /** Whether {@code b}, the first text of its page, carries on {@code a}, the last text of the page before: in
     *  the same text size, in the same column, or in one as wide ({@code width}: the column {@code b} is set in) —
     *  on a page set in columns, the last flows into the first of the next. */
    static boolean continues(Block a, Block b, double width) {
        double col = column(a, b);
        return col > 0 && Math.abs(a.size - b.size) <= SIZE_TOL && runsOn(a, b)           // in the same text size
            && (Math.abs(a.bounds.x() - b.bounds.x()) <= COLUMN_SLACK * col
                                              || Math.abs(a.bounds.width() - Math.max(width, b.bounds.width())) <= COLUMN_SLACK * col);
    }

    /** Whether {@code b}, opening the next column of the same page, carries on {@code a}, the last text of the
     *  column before: the next column to the right (less than a column away), starting higher, in the same
     *  size. The press and the magazine break a paragraph at the foot of a column as at the foot of a page. */
    static boolean continuesBeside(Block a, Block b) {
        double col = column(a, b);
        return col > 0 && b.bounds.x() >= a.bounds.right() - COLUMN_SLACK * col                 // to the right…
            && b.bounds.x() - a.bounds.right() < col                                            // …the next column
            && b.bounds.maxY() > a.bounds.y()                                                   // its top above a's foot
            && Math.abs(a.size - b.size) <= SIZE_TOL && runsOn(a, b);
    }

    /** The column the two blocks are set in: their widest line, or 0 when either is empty. */
    private static double column(Block a, Block b) {
        if (a.lines.isEmpty() || b.lines.isEmpty()) return 0;
        double col = 0;
        for (Segmenter.Line l : a.lines) col = Math.max(col, l.bounds.width());
        for (Segmenter.Line l : b.lines) col = Math.max(col, l.bounds.width());
        return col;
    }

    /** {@code a} ran out of room (its last line is full) and {@code b} does not open a paragraph (no indent).
     *  Full is the block's own measure, in its own column (never the next one's, which may be wider): text set ragged wraps short of the column, so a last line as long as
     *  the shortest line the block wrapped ran out of room too — never under {@link #RAGGED} of the column.
     *  A block of one line has wrapped nothing: a label, a number, a table-of-contents entry — it runs on into
     *  nothing (two such side by side are each "full" of a column only as wide as themselves). */
    private static boolean runsOn(Block a, Block b) {
        if (a.lines.size() < 2) return false;
        Segmenter.Line end = a.lines.get(a.lines.size() - 1), start = b.lines.get(0);
        // a's last line is judged by a's OWN column: a spread sets its columns in two widths, and measured by the
        // wider one the full last line of the narrower read as short — the paragraph stayed cut in two. A block
        // far narrower than the next is no column of its own, and keeps the wider measure
        double own = 0, col = 0;
        for (Segmenter.Line l : a.lines) own = Math.max(own, l.bounds.width());
        for (Segmenter.Line l : b.lines) col = Math.max(col, l.bounds.width());
        if (own < RAGGED * col) own = Math.max(own, col);   // far narrower than the next: no column (a stack of bullets)
        double full = FULL_LINE * own;
        for (int i = 0; i < a.lines.size() - 1; i++) full = Math.min(full, a.lines.get(i).bounds.width());
        if (end.bounds.width() < Math.max(full, RAGGED * own)) return false;            // a short last line ends a paragraph
        return b.lines.size() < 2 || start.bounds.x() - b.lines.get(1).bounds.x() <= INDENT * Math.max(1, b.size);   // indented: a new paragraph
    }

    private static final double FULL_LINE    = 0.90;   // × the column: a line this long ran out of room, it did not end
    private static final double RAGGED       = 0.75;   // × the column: no line shorter than this ran out of room
    private static final double COLUMN_SLACK = 0.10;   // × the column: two columns this close in width or place are alike
    private static final double INDENT       = 0.5;    // × the text size: a first line further in is an indented new paragraph
    private static final double SIZE_TOL     = 0.5;    // points: two blocks this close in size are set in one text size

    /** The blocks set as the cells of a table no rule draws: short, beside others as short on their line, and over, or under, a row of the same. A heading in
     *  a column has running text beside it or under it. */
    private static java.util.Set<Block> cells(List<Block> blocks) {
        java.util.Set<Block> in = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        Map<Integer, List<Block>> rows = new HashMap<>();                     // by page: the short blocks with another beside them
        Map<Integer, List<Block>> all = new HashMap<>();
        for (Block b : blocks) if (b.lines.size() <= 2 && b.lines.size() > 0) all.computeIfAbsent(b.page, k -> new ArrayList<>()).add(b);
        for (var e : all.entrySet()) for (Block b : e.getValue()) for (Block o : e.getValue())
            if (o != b && beside(b.lines.getFirst().bounds, o.lines.getFirst().bounds)) { rows.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(b); break; }
        for (List<Block> page : rows.values()) for (Block b : page) for (Block o : page)
            if (o != b && !beside(b.lines.getFirst().bounds, o.lines.getFirst().bounds) && across(b.bounds, o.bounds)
                    && Math.max(b.bounds.y(), o.bounds.y()) - Math.min(b.bounds.maxY(), o.bounds.maxY()) < ROW_GAP * Math.max(1, b.size)) { in.add(b); break; }
        return in;
    }
    private static final double ROW_GAP = 1.5;         // × the text's size: the white between two rows of a table
    private static boolean beside(JxRect a, JxRect b) {
        return Math.min(a.maxY(), b.maxY()) - Math.max(a.y(), b.y()) > 0.5 * Math.min(a.height(), b.height()) && (a.right() <= b.x() || b.right() <= a.x());
    }
    private static boolean across(JxRect a, JxRect b) { return Math.min(a.right(), b.right()) > Math.max(a.x(), b.x()); }

    /** The blocks of a stack: three or more in a row in one style, at one edge, with no text between them. A heading has something under it; these are a list,
     *  an agenda, the lines of a form. */
    private static java.util.Set<Block> stacked(List<Block> blocks, FontProfile fp, OCDDocument doc) {
        java.util.Set<Block> in = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int i = 0, j; i < blocks.size(); i = j) {
            Block a = blocks.get(i);
            FontProfile.Style s = styleOf(a, doc);
            for (j = i + 1; j < blocks.size(); j++) {
                Block b = blocks.get(j);
                if (b.page != a.page || !styleOf(b, doc).equals(s) || Math.abs(b.bounds.x() - a.bounds.x()) > Math.max(1, a.size)) break;
            }
            if (j - i >= STACK && fp.isElevated(s)) in.addAll(blocks.subList(i, j));
        }
        return in;
    }
    private static final int STACK = 3;

    /** A block is a heading when it is not running furniture / pure numbering and its document-wide
     *  typographic style ({@link FontProfile}) ranks as a recurring title. Always a short label. */
    static boolean isHeading(Block b, FontProfile fp, OCDDocument doc) {
        if (isRunning(b)) return false;                            // running head/foot (Furniture authority)
        if (isTurned(b, doc)) return false;                        // a stamp along the margin of an upright page (arXiv's)
        if (!hasAlphaWord(b.text())) return false;                 // a heading needs a real word — rejects "832.20", "1 / 60"
        FontProfile.Style s = styleOf(b, doc);                     // document-wide recurrence decides — no local size ratio
        if (b.lines.size() > (fp.isLarger(s) ? DISPLAY_MAX_LINES : HEADING_MAX_LINES)) return false;      // a heading is a short label, never a flowing paragraph
        if (b.text().length() > HEADING_MAX_CHARS) return false;
        return fp.isTitle(s) || fp.headingLevel(s) > 0;
    }

    /** {@code b} is set across its page's own direction: turned on a page whose text stands upright. */
    private static boolean isTurned(Block b, OCDDocument doc) {
        if (b.lines.isEmpty() || b.lines.getFirst().axis == 0) return false;
        long all = doc.page(b.page).texts().count();
        return 2 * doc.page(b.page).texts().filter(t -> t.transform().quarterTurns() == 0).count() > all;
    }

    /** A heading whose style is set once: a line alone, bold as a whole and elevated above the body, with the
     *  body's text starting under it at its own left edge — a paper's « Abstract », set in a style no section
     *  shares. Recurrence guards the profile against a one-off emphasis; here the page shows the label's place:
     *  a centred byline, a bold phrase inside a paragraph or a caption over a picture is none. */
    static boolean isLoneLabel(Block b, Block next, FontProfile fp, OCDDocument doc) {
        if (next == null || next.page != b.page || isRunning(b) || b.lines.size() != 1 || !hasAlphaWord(b.text())) return false;
        FontProfile.Style s = styleOf(b, doc);
        if (!s.bold() || !fp.isElevated(s) || fp.isTitle(s)) return false;
        for (Segmenter.Line ln : b.lines)                           // bold as a WHOLE: a bold lead-in opening a
            for (OCDText t : ln.runs)                               // line of running text is no label of its own
                if (!t.text().isBlank() && !FontProfile.styleOfLine(List.of(t), doc).bold()) return false;
        FontProfile.Style n = styleOf(next, doc);
        return !fp.isElevated(n) && n.size() > 0 && next.lines.size() >= 2 && next.bounds.maxY() <= b.bounds.y() + 1
                && Math.abs(next.bounds.x() - b.bounds.x()) <= Math.max(1, b.size);
    }

    /** A block's style for the {@link FontProfile} lookup — the profile's OWN reading of a line
     *  ({@link FontProfile#styleOfLine}), over the block's runs: a lookup by a style the profile never
     *  counted (another bold share, another size) finds no level. */
    private static FontProfile.Style styleOf(Block b, OCDDocument doc) {
        List<OCDText> runs = new ArrayList<>();
        for (Segmenter.Line ln : b.lines) runs.addAll(ln.runs);
        return FontProfile.styleOfLine(runs, doc);
    }

    /** Heading level: the document-wide size rank (largest = 1) from the {@link FontProfile}; a document with a title
     *  has it alone at level 1 and its headings one level under — its chapters are its title's parts, as docling's
     *  title over its section headers (the title and the chapters both at level 1 read as five documents in a row). */
    private static int level(Block b, FontProfile fp, OCDDocument doc) {
        FontProfile.Style s = styleOf(b, doc);
        return fp.isTitle(s) ? 1 : OCDStructNode.headingLevel(fp.headingLevel(s) + under(fp));
    }

    /** The levels a heading sits under the title: one when the document has a title, none otherwise. */
    private static int under(FontProfile fp) { return fp.hasTitle() ? 1 : 0; }

    /** True iff the block is running furniture, per the single authority {@link Furniture#isRunning}. */
    private static boolean isRunning(Block b) { return b.source != null && Furniture.isRunning(b.source); }

    /** A block made of running furniture and nothing else: it stays on the page, never in the logical tree —
     *  a running head or a folio read into Markdown, HTML or a reflowable EPUB repeats on every page.
     *  ALL its runs, not any: a block that also carries body text keeps it. */
    static boolean isFurniture(Block b) {
        boolean any = false;
        for (Segmenter.Line ln : b.lines)
            for (OCDText t : ln.runs) {
                if (t.text() == null || t.text().isBlank()) continue;
                if (!Furniture.isRunning(t)) return false;
                any = true;
            }
        return any;
    }

    /** A heading's content ids with footnote-reference superscripts dropped: a pure-digit run distinctly
     *  smaller than its line's dominant size is a footnote marker, so {@code "Titre 10 superscript"} keeps
     *  only {@code "Titre 10"}. The marker still renders; it is only removed from the heading's logical text. */
    private static List<String> headingIds(Block b) {
        List<String> ids = new ArrayList<>();
        for (Segmenter.Line ln : b.lines) {
            double dom = Segmenter.dominantSize(ln.runs);
            for (OCDText t : ln.runs) {
                if (t.id() == null) continue;
                String s = t.text() == null ? "" : t.text().strip();
                boolean digits = s.matches("\\d+");
                if (digits && dom > 0 && t.fontSize() <= SUPER_RATIO * dom) continue;   // footnote-ref superscript
                ids.add(t.id());
            }
        }
        return ids;
    }

    /** Add one HEADING at {@code level}, nesting it under the open-heading stack (HTML5-outline style). */
    private static OCDStructNode addHeading(int page, int level, List<String> nodeIds, Deque<OCDStructNode> headings, OCDStructNode root) {
        OCDStructNode el = new OCDStructNode(OCDStructNode.Type.HEADING).level(level);
        while (!headings.isEmpty() && headings.peek().level() >= level) headings.pop();
        (headings.isEmpty() ? root : headings.peek()).add(el);
        headings.push(el);
        for (String nid : nodeIds) el.addRef(page, nid);
        return el;
    }

    static boolean hasAlphaWord(String s) { return s != null && s.matches(".*\\p{L}{2,}.*"); }
}
