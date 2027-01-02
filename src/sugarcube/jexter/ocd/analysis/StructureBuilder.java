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
        java.util.Set<Block> apart = apart(blocks, cells, fp, doc), opening = opening(blocks, cells, fp, doc);
        for (int i = 0; i < blocks.size(); i++) {
            Block b = blocks.get(i);
            int lines = titleLines(blocks, i, fp, doc);
            if (lines > 1 && blocks.subList(i, i + lines).stream().allMatch(l -> rules.role(l, doc) == null)) {
                List<String> ids = new ArrayList<>();
                for (Block l : blocks.subList(i, i + lines)) ids.addAll(headingIds(l));
                addHeading(b.page, isHeading(b, fp, doc) ? level(b, fp, doc) : 1, ids, headings, root);
                paragraphs.interrupt(blocks.get(i + lines - 1));
                i += lines - 1;
                continue;
            }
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
            boolean label = role == null && !(stacked.contains(b) || cells.contains(b)) || role == null && fp.isLarger(styleOf(b, doc));
            if (label && isHeading(b, fp, doc) && !(b.lines.size() > HEADING_MAX_LINES && (loose(b) || quoted(blocks, i, fp, doc)))) { addHeading(b.page, level(b, fp, doc), headingIds(b), headings, root); paragraphs.interrupt(b); }
            else if (label && isLoneLabel(b, next, fp, doc) && (styleOf(b, doc).bold() || !follows(blocks, i, fp, doc))) { addHeading(b.page, OCDStructNode.headingLevel(fp.rank(styleOf(b, doc)) + under(fp)), headingIds(b), headings, root); paragraphs.interrupt(b); }
            else if (role == null && opening.contains(b)) { addHeading(b.page, b.page == blocks.getFirst().page ? 1 : OCDStructNode.headingLevel(fp.rank(styleOf(b, doc)) + under(fp)), headingIds(b), headings, root); paragraphs.interrupt(b); }
            else if (label && apart.contains(b)) { addHeading(b.page, OCDStructNode.headingLevel(fp.under(b.size) + under(fp)), headingIds(b), headings, root); paragraphs.interrupt(b); }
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

    /** How a block is set beyond its size and weight: in italic, in another face, in another colour. */
    private record Dress(double size, boolean bold, boolean italic, String face, int fill) {}
    private static Dress dress(Block b, OCDDocument doc, double share) {
        Map<Dress, Integer> ink = new HashMap<>();
        int all = 0;
        for (Segmenter.Line l : b.lines) for (OCDText t : l.runs) {
            if (t.strippedLength() == 0) continue;
            var f = doc.findFont(t.fontId());
            ink.merge(new Dress(Math.round(2 * t.fontSize()) / 2.0, f != null && f.isBold(), f != null && f.isItalic(), f == null ? "" : face(t.fontId()), t.fill()), t.count(), Integer::sum);
            all += t.count();
        }
        var most = ink.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(null);
        return most == null || most.getValue() < share * all ? null : most.getKey();
    }
    /** The family of a face: its name without its subset's tag and its style. */
    private static String face(String id) { return id == null ? "" : id.replaceFirst("^[A-Z]{6}\\+", "").replaceFirst("[-,_].*$", "").toLowerCase(java.util.Locale.ROOT); }
    private static final double WHOLE = 0.9;           // of a label's letters in one dress

    /** The headings set at the text's own size and weight, in a dress of their own: in italic, in another face or colour (« 2.1. <i>Methods</i> »). The profile
     *  knows sizes and weights alone. A dress is a heading's when a third of what wears it stands as one, three times at least (others open on a figure, or on a heading): a line or two, more white above
     *  than under, and the text's own dress right under, at its left edge. */
    private static java.util.Set<Block> apart(List<Block> blocks, java.util.Set<Block> cells, FontProfile fp, OCDDocument doc) {
        java.util.Set<Block> in = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        Map<Dress, Long> ink = new HashMap<>();
        Map<Block, Dress> of = new java.util.IdentityHashMap<>();
        for (Block b : blocks) {
            if (isFurniture(b)) continue;
            Dress d = dress(b, doc, b.lines.size() > HEADING_MAX_LINES ? 0.5 : WHOLE);   // a text holds links and emphasis, a label is of one dress
            if (d == null) continue;
            of.put(b, d);
            ink.merge(d, (long) b.text().length(), Long::sum);
        }
        Dress body = ink.entrySet().stream().filter(e -> Math.abs(e.getKey().size() - fp.bodySize()) <= 0.5).max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        if (body == null) return in;
        Map<Dress, List<Block>> labels = new HashMap<>();                       // what may be one, and what is seen to be
        Map<Dress, Integer> stand = new HashMap<>();
        Map<Dress, Integer> worn = new HashMap<>();
        for (int i = 0; i < blocks.size(); i++) {
            Block b = blocks.get(i);
            Dress d = of.get(b);
            if (d == null || d.equals(body) || d.size() < body.size() - 0.5 || isHeading(b, fp, doc)) continue;
            worn.merge(d, 1, Integer::sum);
            Block next = i + 1 < blocks.size() ? blocks.get(i + 1) : null, prev = i > 0 ? blocks.get(i - 1) : null;
            if (b.lines.size() > HEADING_MAX_LINES || b.text().length() > HEADING_MAX_CHARS || cells.contains(b) || isTurned(b, doc) || !hasAlphaWord(b.text())) continue;
            labels.computeIfAbsent(d, k -> new ArrayList<>()).add(b);
            if (next == null || next.page != b.page || next.lines.size() < 2 || !body.equals(dress(next, doc, 0.5))) continue;
            double under = b.bounds.y() - next.bounds.maxY(), em = Math.max(1, b.size);
            if (under < -0.5 * em || under > 2 * em || Math.abs(next.bounds.x() - b.bounds.x()) > 2 * em) continue;
            boolean top = prev == null || prev.page != b.page || prev.bounds.y() < b.bounds.maxY();                   // it opens a page or a column
            if (!top && prev.bounds.y() - b.bounds.maxY() < under + 0.2 * em) continue;
            if (!top && prev.bounds.y() - b.bounds.maxY() < 2 * em && fp.isElevated(styleOf(prev, doc)) || pictured(doc, b)) continue;   // a byline, a caption
            stand.merge(d, 1, Integer::sum);
        }
        for (var e : stand.entrySet()) if (e.getValue() >= STACK && 3 * e.getValue() >= worn.get(e.getKey())) in.addAll(labels.get(e.getKey()));
        return in;
    }

    /** Whether a picture or a drawing ends right over {@code b}. */
    private static boolean pictured(OCDDocument doc, Block b) {
        double em = Math.max(1, b.size);
        return doc.page(b.page).nodes().anyMatch(n -> !(n instanceof OCDText) && !(n instanceof OCDParagraph) && n.bounds() != null && n.bounds().height() >= DRAWN && across(n.bounds(), b.bounds)
                && n.bounds().y() - b.bounds.maxY() < 2 * em && n.bounds().y() - b.bounds.maxY() > -0.5 * em);
    }

    private static final double DRAWN = 24;            // points: less is a rule, the ground of a line

    /** What is set as a title on the document's first page of text, in a size used nowhere else: a paper's own title, under the larger name of its journal. */
    private static java.util.Set<Block> opening(List<Block> blocks, java.util.Set<Block> cells, FontProfile fp, OCDDocument doc) {
        java.util.Set<Block> in = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        int page = blocks.getFirst().page;
        double largest = 0;
        for (Block b : blocks) if (b.page == page && !isTurned(b, doc)) largest = Math.max(largest, b.size);
        for (int i = 0; i < blocks.size(); i++) {
            Block b = blocks.get(i);
            if (b.page != page || quoted(blocks, i, fp, doc) || b.size < TITLE_RATIO * fp.bodySize() || b.size < 0.6 * largest || b.lines.size() > DISPLAY_MAX_LINES || cells.contains(b) || isRunning(b) || isTurned(b, doc)) continue;
            String s = b.text();
            if (s.length() <= HEADING_MAX_CHARS && s.codePoints().filter(Character::isLetter).count() >= 15 && s.strip().split("\\s+").length >= 3) in.add(b);
        }
        // further on, what is set much larger than the text and is the largest of its page: a title in a size no other shares
        Map<Integer, Double> top = new HashMap<>();
        for (Block b : blocks) if (!isRunning(b) && !isTurned(b, doc) && hasAlphaWord(b.text())) top.merge(b.page, b.size, Math::max);
        java.util.Set<Block> display = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int i = 0; i < blocks.size(); i++) {
            Block b = blocks.get(i);
            if (b.page != page && !quoted(blocks, i, fp, doc) && b.size >= DISPLAY_RATIO * fp.bodySize() && b.size >= top.getOrDefault(b.page, 0.0) - 0.5 && b.lines.size() <= DISPLAY_MAX_LINES && b.text().length() <= HEADING_MAX_CHARS
                && hasAlphaWord(b.text()) && !cells.contains(b) && !isRunning(b) && !isTurned(b, doc)) display.add(b);
        }
        double most = in.stream().mapToDouble(b -> b.size).max().orElse(0);
        in.removeIf(b -> b.size < 0.85 * most);                          // its authors, its date
        in.addAll(display);
        return in;
    }
    /** Lines set too far apart to be one title: the points of a slide. */
    private static boolean loose(Block b) { return b.lines.getFirst().yc - b.lines.getLast().yc > LOOSE * b.size * (b.lines.size() - 1); }
    private static final double LOOSE = 1.6;           // × the title's size: the leading of three lines and more

    /** What is set larger in the middle of a text, over two lines and more, with its paragraphs over and under it: a sentence of it drawn out, no title. */
    private static boolean quoted(List<Block> blocks, int i, FontProfile fp, OCDDocument doc) {
        if (i == 0 || i + 1 >= blocks.size()) return false;
        Block b = blocks.get(i), up = blocks.get(i - 1), on = blocks.get(i + 1);
        return b.lines.size() > 1 && !b.bold() && up.page == b.page && on.page == b.page && up.lines.size() > 1 && on.lines.size() > 1
                && !fp.isElevated(styleOf(up, doc)) && !fp.isElevated(styleOf(on, doc)) && up.bounds.y() >= b.bounds.maxY() - 1 && across(up.bounds, b.bounds);
    }

    /** Whether block {@code i} is set right under a larger one, as what it says next: the summary under an article's title; or is {@link #quoted}. */
    private static boolean follows(List<Block> blocks, int i, FontProfile fp, OCDDocument doc) {
        if (quoted(blocks, i, fp, doc)) return true;
        if (i == 0) return false;
        Block b = blocks.get(i), up = blocks.get(i - 1);
        double gap = up.bounds.y() - b.bounds.maxY();
        return up.page == b.page && up.size >= 1.2 * b.size && gap > -b.size && gap < 1.5 * up.size && across(up.bounds, b.bounds);
    }
    private static final double TITLE_RATIO = 1.25, DISPLAY_RATIO = 1.5;    // × the text's size

    /** How many blocks from {@code i} are the lines of ONE title: set much larger than the text, in one style, at one edge or about one middle, one under the
     *  other at a title's leading, however loose. A cover's title was four headings. */
    private static int titleLines(List<Block> blocks, int i, FontProfile fp, OCDDocument doc) {
        Block a = blocks.get(i);
        if (a.size < DISPLAY_RATIO * fp.bodySize() || isRunning(a) || isTurned(a, doc) || a.lines.size() > HEADING_MAX_LINES || a.text().isBlank()) return 1;
        FontProfile.Style s = styleOf(a, doc);
        for (int k = i - 1; k >= 0 && blocks.get(k).page == a.page; k--) if (blocks.get(k).size > 1.1 * a.size && hasAlphaWord(blocks.get(k).text())) return 1;   // under a title: a slide's points, a list
        double most = (i == 0 ? TITLE_GAP : LINE_GAP) * a.size;
        int n = 1, letters = a.text().length();
        boolean word = hasAlphaWord(a.text());
        for (Block up = a; i + n < blocks.size(); n++) {
            Block b = blocks.get(i + n);
            letters += b.text().length();
            double gap = up.bounds.y() - b.bounds.maxY();
            if (b.page != a.page || sugarcube.jexter.core.ListMarker.lead(b.text()) != null || letters > HEADING_MAX_CHARS || b.lines.size() > HEADING_MAX_LINES || !styleOf(b, doc).equals(s) || gap < -0.5 * a.size || gap > most
                    || Math.abs(b.bounds.x() - a.bounds.x()) > 0.5 * a.size && Math.abs(b.bounds.cx() - a.bounds.cx()) > 0.5 * a.size) break;
            word |= hasAlphaWord(b.text());
            up = b;
        }
        return word && i + n <= blocks.size() ? n : 1;
    }
    private static final double TITLE_GAP = 1.2, LINE_GAP = 0.6;       // × the title's size: the most white between two of its lines, where it opens the document and elsewhere

    /** The blocks set as the cells of a table no rule draws: short, beside others as short on their line, and over, or under, a row of the same. A heading in
     *  a column has running text beside it or under it. */
    private static java.util.Set<Block> cells(List<Block> blocks) {
        java.util.Set<Block> in = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        Map<Integer, List<Block>> pages = new HashMap<>();
        for (Block b : blocks) if (!b.lines.isEmpty()) pages.computeIfAbsent(b.page, k -> new ArrayList<>()).add(b);
        for (List<Block> page : pages.values()) {
            page.sort(java.util.Comparator.comparingDouble((Block b) -> b.bounds.maxY()).reversed());        // from the top down: what is near is near in the list
            List<Block> shorts = page.stream().filter(b -> b.lines.size() <= 2).toList(), rows = new ArrayList<>();
            double tall = shorts.stream().mapToDouble(b -> b.bounds.height()).max().orElse(0);
            for (int i = 0; i < shorts.size(); i++) {
                Block b = shorts.get(i);
                JxRect line = b.lines.getFirst().bounds;
                int mates = 0;
                for (int k = i - 1; k >= 0 && mates < 2 && shorts.get(k).bounds.maxY() - b.bounds.maxY() <= tall; k--) if (beside(line, shorts.get(k).lines.getFirst().bounds)) mates++;
                for (int k = i + 1; k < shorts.size() && mates < 2 && shorts.get(k).bounds.maxY() >= b.bounds.y(); k++) if (beside(line, shorts.get(k).lines.getFirst().bounds)) mates++;
                if (mates == 0 || labels(page, b)) continue;
                rows.add(b);
                if (mates > 1) in.add(b);                                        // three short ones on a line are a row by themselves
            }
            for (int i = 0; i < rows.size(); i++) {
                Block b = rows.get(i);
                double reach = ROW_GAP * Math.max(1, b.size);
                boolean row = in.contains(b);
                for (int k = i - 1; k >= 0 && !row && rows.get(k).bounds.maxY() - b.bounds.maxY() <= tall + reach; k--) row = under(rows.get(k), b, reach);
                for (int k = i + 1; k < rows.size() && !row && b.bounds.y() - rows.get(k).bounds.maxY() <= reach; k++) row = under(b, rows.get(k), reach);
                if (row) in.add(b);
            }
        }
        return in;
    }
    private static boolean under(Block up, Block on, double reach) {
        return !beside(up.lines.getFirst().bounds, on.lines.getFirst().bounds) && across(up.bounds, on.bounds)
                && Math.max(up.bounds.y(), on.bounds.y()) - Math.min(up.bounds.maxY(), on.bounds.maxY()) < reach;
    }
    /** Whether {@code b}, in bold, stands over a text of two lines and more that is not, at its left edge: it heads it, whatever stands beside. */
    private static boolean labels(List<Block> page, Block b) {
        if (!b.bold()) return false;
        int lo = 0, hi = page.size();
        while (lo < hi) { int mid = (lo + hi) >>> 1; if (page.get(mid).bounds.maxY() > b.bounds.y() + 1) lo = mid + 1; else hi = mid; }
        for (int k = lo; k < page.size() && b.bounds.y() - page.get(k).bounds.maxY() <= Math.max(1, b.size); k++) {
            Block o = page.get(k);
            if (o.lines.size() < 2 || o.bold() || Math.abs(o.bounds.x() - b.bounds.x()) > 1) continue;
            for (int n = k + 1; n < page.size() && o.bounds.y() - page.get(n).bounds.maxY() <= ROW_GAP * Math.max(1, b.size); n++) {
                Block on = page.get(n);
                if (!on.bold() && Math.abs(on.bounds.x() - o.bounds.x()) <= 1 && on.bounds.maxY() <= o.bounds.y() + 1) return false;     // the head of a column of cells
            }
            return true;
        }
        return false;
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
        if (next == null || next.page != b.page || isRunning(b) || b.lines.size() > DISPLAY_MAX_LINES || b.text().length() > HEADING_MAX_CHARS || !hasAlphaWord(b.text())) return false;
        FontProfile.Style s = styleOf(b, doc);
        if (!fp.isElevated(s) || fp.isTitle(s) || !s.bold() && s.size() < TITLE_RATIO * fp.bodySize()) return false;
        if (b.lines.size() > 1 && !fp.isLarger(s)) return false;
        if (s.bold()) for (Segmenter.Line ln : b.lines)             // bold as a WHOLE: a bold lead-in opening a
            for (OCDText t : ln.runs)                               // line of running text is no label of its own
                if (!t.text().isBlank() && !FontProfile.styleOfLine(List.of(t), doc).bold()) return false;
        FontProfile.Style n = styleOf(next, doc);
        return !fp.isElevated(n) && n.size() > 0 && next.lines.size() >= 2 && next.bounds.maxY() <= b.bounds.y() + 1
                && (Math.abs(next.bounds.x() - b.bounds.x()) <= Math.max(1, b.size) || fp.isLarger(s) && Math.abs(next.bounds.cx() - b.bounds.cx()) <= b.size);   // at its edge, or over its middle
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
