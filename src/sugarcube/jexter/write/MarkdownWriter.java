package sugarcube.jexter.write;

import sugarcube.jexter.assist.TexMath;
import sugarcube.jexter.ocd.model.OCDIndex;
import sugarcube.jexter.core.ListMarker;
import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDStructNode;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Projects an {@link OCDDocument} to clean, token-efficient <b>Markdown</b> for LLM /
 * RAG ingestion — the content view, presentation geometry discarded. The logical
 * {@link OCDStructNode} tree is walked in reading order:
 * HEADING→ATX {@code #…}, PARAGRAPH→prose, QUOTE→{@code >}, LIST/ITEM→{@code -},
 * TABLE→GitHub-flavored pipe table, CODE→fenced block, CAPTION→its text (as docling writes it), NOTE→quote,
 * FIGURE→docling's {@code <!-- image -->} (its alt text, when the author gave one, as an italic line).
 *
 * <p>The words are the document's, never markup: a {@code <script>} printed on a page is written {@code &lt;script>}, so that
 * a page made from this Markdown runs nothing.
 *
 * <p>No bounding boxes or ids are emitted: this is the readable view a model consumes
 * directly. Grounding (cite a region, highlight on the page) is the OCD-EPUB's: every node
 * keeps its id and its geometry there.
 */
public final class MarkdownWriter {

    private MarkdownWriter() {}

    /** Uniform projection: token-efficient Markdown (UTF-8). Whole-document content view —
     *  export options are accepted for contract uniformity but not consumed. */
    public static void write(OCDDocument doc, OutputStream out, ConvertOptions opt) throws IOException {
        out.write(toMarkdown(doc).getBytes(StandardCharsets.UTF_8));
    }

    public static String toMarkdown(OCDDocument doc) {
        Emit e = new Emit(OCDIndex.of(doc));
        e.walk(doc.structure());
        return e.sb.toString().strip() + "\n";
    }

    private static final class Emit {
        final OCDIndex ix;
        final StringBuilder sb = new StringBuilder();
        Emit(OCDIndex ix) { this.ix = ix; }

        void walk(OCDStructNode s) {
            if (s == null) return;
            switch (s.type()) {
                case DOCUMENT, SECTION -> { for (OCDStructNode c : OCDStructNode.flow(s.children())) walk(c); }
                case TOC -> {                               // its entries as a list, their words as written (a number is the entry's)
                    String own = text(s);
                    if (!own.isEmpty() && s.children().isEmpty()) block(own);
                    for (OCDStructNode c : OCDStructNode.flow(s.children()))
                        if (c.type() == OCDStructNode.Type.ITEM) { String t = text(c); if (!t.isEmpty()) block("- " + t); }
                        else walk(c);
                }
                case SPAN, OTHER -> {                       // inline under a text block is folded into its text(); at block position, emit it
                    if (s.hasBlockChild()) { for (OCDStructNode c : s.children()) walk(c); }
                    else { String t = text(s); if (!t.isEmpty()) block(t); }
                }
                case HEADING -> {
                    String t = text(s);
                    if (!t.isEmpty()) block("#".repeat(s.headingLevel()) + " " + t);
                    for (OCDStructNode c : s.children()) if (!c.isInline()) walk(c);   // its words are in the title
                }
                case PARAGRAPH -> { String t = text(s); if (!t.isEmpty()) block(t); }
                case QUOTE -> { String t = text(s); if (!t.isEmpty()) block("> " + t.replace("\n", "\n> ")); }
                case NOTE  -> { String t = text(s); if (!t.isEmpty()) block("> " + t.replace("\n", "\n> ")); }
                case CAPTION -> { String t = text(s); if (!t.isEmpty()) block(t); }   // plain, as docling writes it
                case CODE -> {                              // shown as it is, in a fence longer than any it holds
                    String t = ix.code(s), fence = "```";
                    while (t.contains(fence)) fence += "`";
                    if (!t.isEmpty()) block(fence + "\n" + t + "\n" + fence);
                }
                case FORMULA -> {                           // its LaTeX, displayed; with none, its words
                    String tex = TAG.matcher(TexMath.tex(s.math())).replaceAll("\\\\lt "), t = text(s);
                    if (!tex.isEmpty() && !t.isEmpty()) block("$$\n" + tex + "\n$$"); else if (!t.isEmpty()) block(t);
                }
                case LIST -> { list(s); }
                case ITEM -> { String t = ListMarker.strip(text(s)); if (!t.isEmpty()) block("- " + t); }   // stray item
                case FIGURE -> {
                    // one file, no picture to link to: docling's placeholder, and the author's description as words
                    block("<!-- image -->");
                    String alt = s.alt();
                    if (alt != null && !alt.isBlank()) block("*Image: " + plain(alt.strip()).replace("\n", " ") + "*");
                    for (OCDStructNode c : s.children()) walk(c);    // caption (if any) follows the placeholder
                }
                case TABLE -> { table(s); }
                case ROW, CELL -> { /* handled inside table() */ }
            }
        }

        void list(OCDStructNode s) {
            for (OCDStructNode c : s.children()) if (c.type() == OCDStructNode.Type.CAPTION) walk(c);   // over the list, as a block
            StringBuilder b = new StringBuilder();
            int n = 0;
            for (OCDStructNode c : s.children()) {
                if (c.type() == OCDStructNode.Type.ITEM) {
                    String t = ListMarker.strip(text(c));
                    if (!t.isEmpty()) b.append(s.ordered() ? (++n + ". ") : "- ").append(t.replace("\n", " ")).append('\n');
                } else if (c.type() == OCDStructNode.Type.LIST) {     // nested list → indent
                    int m = 0;
                    for (OCDStructNode gc : c.children())
                        if (gc.type() == OCDStructNode.Type.ITEM) {
                            String t = ListMarker.strip(text(gc));
                            if (!t.isEmpty()) b.append("  ").append(c.ordered() ? (++m + ". ") : "- ").append(t.replace("\n", " ")).append('\n');
                        }
                }
            }
            if (b.length() > 0) { sb.append(b); sb.append('\n'); }
        }

        void table(OCDStructNode s) {
            List<OCDStructNode> rows = new ArrayList<>();
            for (OCDStructNode c : s.children()) if (c.type() == OCDStructNode.Type.ROW) rows.add(c);
            if (rows.isEmpty()) return;
            int ncols = 0;
            List<List<String>> grid = new ArrayList<>();
            for (OCDStructNode r : rows) {
                List<String> row = new ArrayList<>();
                for (OCDStructNode c : r.children())
                    if (c.type() == OCDStructNode.Type.CELL) {
                        String t = text(c).replace("\n", " ").replace("|", "\\|").strip();
                        int cs = Math.max(1, c.colSpan());
                        row.add(t);
                        for (int k = 1; k < cs; k++) row.add("");      // GFM has no colspan → pad
                    }
                grid.add(row);
                ncols = Math.max(ncols, row.size());
            }
            StringBuilder b = new StringBuilder();
            for (int ri = 0; ri < grid.size(); ri++) {
                List<String> row = grid.get(ri);
                b.append("| ");
                for (int ci = 0; ci < ncols; ci++) b.append(ci < row.size() ? row.get(ci) : "").append(" | ");
                b.append('\n');
                if (ri == 0) {                                       // header separator after first row
                    b.append("|");
                    for (int ci = 0; ci < ncols; ci++) b.append(" --- |");
                    b.append('\n');
                }
            }
            sb.append(b).append('\n');
            for (OCDStructNode c : s.children())                 // table caption → its line under the table
                if (c.type() == OCDStructNode.Type.CAPTION) { String t = text(c); if (!t.isEmpty()) block(t); }
        }

        /** Append a block followed by a blank line. */
        void block(String s) { sb.append(s).append("\n\n"); }

        // text from a struct node's own refs (resolved per page), title fallback
        String text(OCDStructNode s) { return plain(ix.text(s)); }

        /** What opens a tag, a comment or an instruction in HTML, which Markdown lets through. */
        private static final java.util.regex.Pattern TAG = java.util.regex.Pattern.compile("<(?=[A-Za-z/!?])");
        private static String plain(String s) { return TAG.matcher(s).replaceAll("&lt;"); }
    }



}
