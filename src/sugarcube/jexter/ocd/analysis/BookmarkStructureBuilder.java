package sugarcube.jexter.ocd.analysis;

import sugarcube.jexter.core.JxClock;
import sugarcube.jexter.ocd.analysis.Segmenter.Block;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDOutline;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDStructure;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves the PDF <b>bookmark tree</b> ({@link OCDDocument#outline()}) into a projectable logical structure.
 *
 * <p>A bookmark already carries everything a heading hierarchy needs: a title, a tree depth (= the heading
 * level, h1 at the top, h2 one level in, …), and a destination (page + page-space {@code y}). What it lacks
 * is the link to the <i>content</i> — which runs on the page <i>are</i> that heading — so the result is not
 * directly projectable to HTML/EPUB. This pass supplies exactly that link: each bookmark becomes a
 * {@link OCDStructNode.Type#HEADING} at its tree depth, <b>anchored</b> to the page {@link Segmenter.Block} that
 * best matches it — same title text when the bookmark quotes the heading, else the block nearest its
 * destination {@code y}. The bookmarks' own nesting <i>is</i> the hierarchy, so no {@link FontProfile} size
 * ranking is consulted.
 *
 * <p>{@link OutlineAligner} runs upstream and re-cuts the segmentation on these very titles, so on an
 * aligned document a bookmark's block matches its title <b>exactly, one block</b>: the anchor tries strict
 * equality first (tie-broken by destination {@code y}), and only falls back to the fuzzy prefix/contains
 * match — then nearest-{@code y} — for the entries the aligner left untouched.
 *
 * <p>The bookmarks give the <b>skeleton</b> only — the tree would carry headings and nothing else, and every
 * structure-projecting writer (Markdown, reflowable HTML/EPUB) walks this tree as its sole content
 * source. So after the skeleton is built, the remaining text blocks are attached in reading order as
 * {@link OCDStructNode.Type#PARAGRAPH} under the heading that precedes them (the document root before the first
 * one), in front of the headings nested in it — same wrapping authority as the heuristic pass ({@link StructureBuilder.Paragraphs}).
 *
 * <p>It is the second rung of the structure-priority chain: a tagged PDF/UA tree ({@code pdf}) wins; with no
 * tags but bookmarks present, this resolves them <b>immediately</b> at import so the document still has a real
 * block-referenced structure, not just a navigation tree. Additive and render-neutral: it references content
 * by id and never alters a pixel. Re-runnable — it replaces any prior {@code outline} structure.
 */
public final class BookmarkStructureBuilder {

    private BookmarkStructureBuilder() {}


    /** Resolve the bookmark tree into the {@code outline} structure. No-op when the document has no bookmarks. */
    public static void build(OCDDocument doc) {
        if (doc.outline().isEmpty()) return;
        Map<Integer, List<Block>> byPage = StructureBuilder.orderedBlocksByPage(doc);   // shared block source

        OCDStructNode root = new OCDStructNode(OCDStructNode.Type.DOCUMENT);
        int[] stats = new int[3];                                                        // exact · fuzzy · y-only
        Map<Block, OCDStructNode> anchored = new IdentityHashMap<>();                        // anchor block → its HEADING
        for (OCDOutline o : doc.outline()) walk(o, 1, root, byPage, stats, anchored);
        // Bookmarks whose titles match no text name nothing in it (a layout program's file names, one per
        // spread): navigation, not a structure — a block they reach only by its position is a guess with
        // nothing under it. Built, they were a skeleton of headings over one flat run of paragraphs, and stood
        // in front of the headings the text does have.
        if (root.children().isEmpty() || stats[0] + stats[1] == 0) return;

        // The skeleton alone would lose the body: writers project THIS tree and nothing else.
        // Walk the blocks in reading order; an anchor block IS its heading (switch container),
        // every other block becomes a PARAGRAPH under the heading that precedes it. A heading's own text comes
        // BEFORE the headings nested in it — the skeleton holds those already, so its text is gathered apart and
        // put in front of them; appended, the text of « 1 » followed its section « 1.1 », and what comes before
        // the first heading (a title page, a preface) followed the last chapter.
        Map<OCDStructNode, OCDStructNode> bodies = new IdentityHashMap<>();   // heading (or root) → its own text
        OCDStructNode current = bodies.computeIfAbsent(root, k -> new OCDStructNode(OCDStructNode.Type.DOCUMENT));
        List<Block> all = new ArrayList<>();
        for (List<Block> pageBlocks : byPage.values()) all.addAll(pageBlocks);
        StructureBuilder.Paragraphs paragraphs = new StructureBuilder.Paragraphs(all);
        for (List<Block> pageBlocks : byPage.values())
            for (Block b : pageBlocks) {
                OCDStructNode h = anchored.get(b);
                if (h != null) { current = bodies.computeIfAbsent(h, k -> new OCDStructNode(OCDStructNode.Type.DOCUMENT)); paragraphs.interrupt(b); }
                else if (!StructureBuilder.isFurniture(b)) paragraphs.add(current, b);
            }
        bodies.forEach((h, body) -> h.children().addAll(0, body.children()));
        sugarcube.jexter.core.JxLog.info(BookmarkStructureBuilder.class,
                "anchors: " + stats[0] + " exact, " + stats[1] + " fuzzy, " + stats[2] + " nearest-y");

        doc.structures().removeIf(st -> "outline".equals(st.id()));   // idempotent re-run
        doc.addStructure(new OCDStructure("outline", "PDF outline (bookmarks)", OCDStructure.Source.PDF)
                .by("BookmarkStructureBuilder").at(JxClock.millis())
                .how("PDF bookmark tree \u00b7 anchored to nearest block")
                .purpose("Bookmark hierarchy resolved to block-referenced headings").root(root));
    }

    /** Emit a HEADING for {@code o} at {@code level}, anchored to its best-matching block, then recurse into
     *  its children one level deeper — so the bookmark tree's nesting becomes the heading nesting. */
    private static void walk(OCDOutline o, int level, OCDStructNode parent, Map<Integer, List<Block>> byPage,
                             int[] stats, Map<Block, OCDStructNode> anchored) {
        OCDStructNode h = new OCDStructNode(OCDStructNode.Type.HEADING).level(OCDStructNode.headingLevel(level));
        Block anchor = anchor(o, byPage, stats);
        if (anchor != null) {
            for (String nid : anchor.nodeIds) h.addRef(anchor.page, nid);
            anchored.put(anchor, h);                       // last wins: the deepest heading on a shared anchor
        }
        parent.add(h);
        for (OCDOutline c : o.children()) walk(c, level + 1, h, byPage, stats, anchored);
    }

    /** The block on the bookmark's destination page that best matches it: a title-text match (the bookmark
     *  quotes the heading) tie-broken by proximity to the destination {@code y}; failing that, the exact title at
     *  the top of the NEXT page — hyperref anchors a bookmark where {@code \addcontentsline} ran, before the
     *  page break that opens the chapter; failing any text match, the block whose top is nearest that {@code y}.
     *  {@code null} when the destination is unresolved or the page has no blocks (the heading is still emitted,
     *  unanchored, to keep the tree shape). The anchor's page is the block's own. */
    private static Block anchor(OCDOutline o, Map<Integer, List<Block>> byPage, int[] stats) {
        if (!o.hasDestination()) return null;
        String want = StructureBuilder.hasAlphaWord(o.title()) ? OutlineAligner.norm(o.title()) : "";
        List<Block> here = body(byPage.get(o.pageIndex()));
        Block best = exact(o, here, want);                        // 1) EXACT — the aligner made these one-block
        if (best != null) { stats[0]++; return best; }
        best = fuzzy(o, here, want);                              // 2) fuzzy prefix/contains, nearest-y among matches
        if (best != null) { stats[1]++; return best; }
        best = exact(o, body(byPage.get(o.pageIndex() + 1)), want);   // 3) the exact title, over the page break
        if (best != null) { stats[0]++; return best; }
        if (!o.hasY() || here.isEmpty()) return null;             // 4) nearest-y fallback
        double bestDist = Double.MAX_VALUE;
        for (Block b : here) {
            double d = Math.abs(b.bounds.maxY() - o.y());
            if (d < bestDist) { best = b; bestDist = d; }
        }
        stats[2]++;
        return best;
    }

    /** The page's blocks a bookmark may name: not its furniture — a running head quoting the title is not it. */
    private static List<Block> body(List<Block> blocks) {
        return blocks == null ? List.of() : blocks.stream().filter(b -> !StructureBuilder.isFurniture(b)).toList();
    }

    /** The block whose words ARE the title ({@link #same}), nearest the destination {@code y}; or {@code null}.
     *  A title with no word (« 4 », « 1-19 »: a layout program numbering its spreads) names nothing: matched as
     *  text it "anchored" in any paragraph holding that digit, and that paragraph became the only heading. */
    private static Block exact(OCDOutline o, List<Block> blocks, String want) {
        Block best = null; double bestDist = Double.MAX_VALUE;
        if (want.isEmpty()) return null;
        for (Block b : blocks) {
            if (!same(b, want)) continue;
            double dist = o.hasY() && b.page == o.pageIndex() ? Math.abs(b.bounds.maxY() - o.y()) : -b.bounds.maxY();   // next page: the highest
            if (best == null || dist < bestDist) { best = b; bestDist = dist; }
        }
        return best;
    }

    private static Block fuzzy(OCDOutline o, List<Block> blocks, String want) {
        Block best = null; double bestDist = Double.MAX_VALUE;
        if (want.isEmpty()) return null;
        for (Block b : blocks) {
            String bt = OutlineAligner.norm(b.text());
            if (!(bt.startsWith(want) || want.startsWith(bt) || bt.contains(want))) continue;
            double dist = o.hasY() ? Math.abs(b.bounds.maxY() - o.y()) : 0;
            if (best == null || dist < bestDist) { best = b; bestDist = dist; }
        }
        return best;
    }

    /** The bookmark's title IS the block's text: equal once collapsed, or equal ignoring white space — a word the
     *  spacer cut in two (« Symb olverzeichnis », a display face's kerning) is still the title it reads. */
    private static boolean same(Block b, String want) {
        String bt = OutlineAligner.norm(b.text());
        return bt.equals(want) || bt.replaceAll("\\s+", "").equals(want.replaceAll("\\s+", ""));
    }
}
