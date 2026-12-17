package sugarcube.jexter.ocd.analysis;

import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.ocd.analysis.Segmenter.Block;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDText;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The pages a tag tree leaves out, given back to it. A report tagged by its word processor, its annexes merged in
 * afterwards, carries a tree that names sixteen pages of thirty-two: every text projection walks the tree and nothing
 * else, so the other sixteen were a picture with no word said.
 *
 * <p>A page whose text the tree names by less than half is not the author's structure but its absence: its blocks that
 * no element owns become PARAGRAPHs (the one wrapping authority, {@link StructureBuilder.Paragraphs}), where the page
 * comes in the tree. A page the tree does name is left as tagged, whatever it leaves out: that is the author's word.
 * Run again, it finds every block owned and adds nothing.
 */
final class TagGaps {

    private TagGaps() {}

    private static final double NAMED = 0.5;             // of a page's letters: under it, the page was not tagged

    static void fill(OCDDocument doc) {
        OCDStructNode root = doc.structureById("pdf").root();
        Set<String> owned = new HashSet<>();
        collect(root, owned);
        int pages = 0;
        Map<Integer, List<Block>> byPage = StructureBuilder.orderedBlocksByPage(doc);
        for (var e : byPage.entrySet()) {
            int page = e.getKey();
            long all = 0, named = 0;
            List<Block> body = e.getValue().stream().filter(b -> !StructureBuilder.isFurniture(b)).toList();
            for (Block b : body) {
                int n = b.text().length();
                all += n;
                if (owned(b, owned)) named += n;
            }
            if (all == 0 || named >= NAMED * all) continue;
            List<Block> left = body.stream().filter(b -> !owned(b, owned)).toList();
            OCDStructNode section = new OCDStructNode(OCDStructNode.Type.SECTION);
            StructureBuilder.Paragraphs paragraphs = new StructureBuilder.Paragraphs(left);
            for (Block b : left) paragraphs.add(section, b);
            OCDStructNode into = root.children().size() == 1 && root.refs().isEmpty() && root.children().getFirst().refs().isEmpty()
                    ? root.children().getFirst() : root;                                   // « Document », the one element most trees open with
            List<OCDStructNode> kids = into.children();
            int at = 0;
            while (at < kids.size() && first(kids.get(at)) <= page) at++;
            kids.add(at, section);
            pages++;
        }
        if (pages > 0) JxLog.info(TagGaps.class, pages + " page(s) the tags leave out: their text read from the page");
    }

    private static boolean owned(Block b, Set<String> owned) {
        for (String id : b.nodeIds) if (owned.contains(b.page + "/" + id)) return true;
        for (Segmenter.Line l : b.lines) for (OCDText t : l.runs) if (owned.contains(b.page + "/" + t.id())) return true;
        return false;
    }

    private static void collect(OCDStructNode n, Set<String> owned) {
        for (OCDStructNode.Ref r : n.refs()) owned.add(r.page() + "/" + r.nodeId());
        for (OCDStructNode c : n.children()) collect(c, owned);
    }

    /** The page a node opens on; one with no content follows what comes before it. */
    private static int first(OCDStructNode n) {
        int p = n.refs().isEmpty() ? Integer.MAX_VALUE : n.refs().getFirst().page();
        for (OCDStructNode c : n.children()) { int q = first(c); if (q >= 0) p = Math.min(p, q); }
        return p == Integer.MAX_VALUE ? -1 : p;
    }
}
