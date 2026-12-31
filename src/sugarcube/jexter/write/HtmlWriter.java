package sugarcube.jexter.write;

import sugarcube.jexter.ocd.io.EpubPackage;
import sugarcube.jexter.ocd.model.OCDIndex;
import sugarcube.jexter.core.JxOrigin;
import sugarcube.jexter.core.JxText;
import sugarcube.jexter.core.ListMarker;
import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDImage;
import sugarcube.jexter.ocd.model.OCDMedia;
import sugarcube.jexter.ocd.model.OCDVideo;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDGlyph;
import sugarcube.jexter.ocd.model.OCDGroup;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDPath;
import sugarcube.jexter.ocd.model.OCDText;
import sugarcube.jexter.core.JxTransform;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import static sugarcube.jexter.core.JxText.attr;
import static sugarcube.jexter.core.JxText.text;
import sugarcube.jexter.core.JxName;
import sugarcube.jexter.core.JxParallel;

/**
 * Reflowable HTML projection of an {@link OCDDocument}.
 *
 * <p>Unlike the SVG / fixed-layout EPUB projections (which reproduce page geometry), this walks the
 * <em>logical</em> structure tree in reading order and emits semantic, reflowable HTML5: headings
 * nest HTML5-outline style, paragraphs flow, lists and tables map to their native elements, figures
 * carry their image (or {@code <video>}/{@code <audio>}) plus accessibility text, and a block's words carry
 * the marks its runs show ({@link InlineMarks}: emphasis, strong, raised and lowered figures, links). Presentation
 * geometry is intentionally discarded — this is the "content" view, the payoff of the structured layer.
 *
 * <p>Three entry points share one structure walk:
 * <ul>
 *   <li>{@link #toHtml} — a self-contained standalone HTML document (assets inlined as data URIs);</li>
 *   <li>{@link #body} — the {@code <body>} fragment only, for embedding (e.g. an EPUB chapter);</li>
 *   <li>{@link #chapters} — the body cut into chapters that stand, every heading anchored, for an EPUB spine and its TOC.</li>
 * </ul>
 * The optional {@link Assets} sink lets a caller externalize images/media as packaged resources
 * (returning an href) instead of inlining them; passing {@code null} keeps the self-contained
 * data-URI behavior. If the document has no structure tree, a minimal fallback emits each page's text.
 */
public final class HtmlWriter {

    private HtmlWriter() {}

    /** Sink for externalized binary resources: store {@code data} under a name derived from
     *  {@code name}, return the href to reference it from the (X)HTML. {@code null} sink ⇒ inline. */
    @FunctionalInterface
    public interface Assets {
        String ref(String name, byte[] data, String mime);
    }

    /** One spine document: a stable {@code id} (also the file base), a {@code title}, the rendered
     *  {@code <body>} HTML fragment, and the headings it holds, in order — the table of contents. */
    public record Chapter(String id, String title, String html, List<Heading> headings, List<Integer> pages) {
        public Chapter(String id, String title, String html) { this(id, title, html, List.of(), List.of()); }
    }

    /** The id of the mark where page {@code page} (1-based, the PDF's) begins in the reflowed text. */
    public static String pageAnchor(int page) { return "page-" + page; }

    /** What a structure walk writes with: the document, its index, the asset sink, and the page marks — each page
     *  of the source marked once, where its first text is read (an EPUB page-list leads there). */
    private static final class Out {
        final OCDDocument doc; final OCDIndex ix; final Assets assets; final Pictures pictures; final BookIdentity id;
        int marked;                                        // pages 1..marked have their mark
        List<Integer> pages = new ArrayList<>();           // the pages marked into the current chapter
        boolean opens = true, lead;                        // the next paragraph opens (the chapter, after a heading…), as its standfirst
        boolean front = true;                              // no running text yet in the chapter: its title block, its labels
        Out(OCDDocument doc, OCDIndex ix, Assets assets, Pictures pictures, BookIdentity id) {
            this.doc = doc; this.ix = ix; this.assets = assets; this.pictures = pictures; this.id = id;
            shown = Pictures.shown(doc);
            if (doc.structure() != null) begin(doc.structure());
        }

        // the figures' pictures, made ahead of the words and side by side: most of a book's time is there
        final java.util.Map<String, double[]> shown;                  // what size each picture is shown at
        private final java.util.Map<OCDStructNode, java.util.concurrent.Future<Shot>> shots = new java.util.IdentityHashMap<>();
        private void begin(OCDStructNode s) {
            if (s.type() == OCDStructNode.Type.FIGURE && !s.refs().isEmpty()) shots.put(s, JxParallel.begin(held(s), () -> make(s)));
            for (OCDStructNode c : s.children()) begin(c);
        }
        /** The pixels a figure's piece holds: its canvas, and every picture it may open whole. Said too low, a dozen of them
         *  together took the heap. */
        private long held(OCDStructNode s) {
            java.util.Set<String> refs = new java.util.HashSet<>();
            sugarcube.jexter.core.JxRect box = sugarcube.jexter.core.JxRect.EMPTY;
            for (OCDStructNode.Ref r : s.refs()) {
                OCDNode n = ix.node(r.page(), r.nodeId());
                if (n == null) continue;
                box = box.union(n.ink());
                n.stream().forEach(m -> { if (m instanceof OCDImage im) { refs.add(im.resourceRef()); if (im.hasMask()) refs.add(im.maskRef()); } });
            }
            long px = (long) (box.width() * box.height() * 4);                     // FIGURE_DPI: two pixels a point
            for (String ref : refs) {
                int[] wh = doc.image(ref) == null ? null : sugarcube.jexter.core.JxRaster.dims(doc.image(ref));
                if (wh != null) px += (long) wh[0] * wh[1];
            }
            return px;
        }
        void stop() { for (var f : shots.values()) f.cancel(true); }
        /** One image is taken as it is; anything more (pieces of a chart, a picture and its labels) is drawn. */
        private Shot make(OCDStructNode s) {
            Shot one = s.refs().size() == 1 ? image(s, this) : null;
            return one != null ? one : drawn(s, this);
        }
        Shot shot(OCDStructNode s) {
            sugarcube.jexter.core.JxProgress.checkpoint();
            var begun = shots.remove(s);
            if (begun == null) return make(s);
            try { return JxParallel.get(begun); }
            catch (java.util.concurrent.ExecutionException again) { return make(s); }        // here, it says why
        }

        /** The marks of every page up to the first one {@code s} reads, not marked yet: empty spans, valid in any
         *  element that holds text. */
        String marks(OCDStructNode s) {
            int page = firstPage(s);
            if (page < 0) return "";
            StringBuilder b = new StringBuilder();
            while (marked < page + 1) b.append(mark(++marked));
            return b.toString();
        }

        /** The marks of the pages no text reached (pictures alone, empty pages, the end). */
        String rest() {
            StringBuilder b = new StringBuilder();
            while (marked < doc.pageCount()) b.append(mark(++marked));
            return b.toString();
        }

        private String mark(int page) {
            pages.add(page);
            return "<span epub:type=\"pagebreak\" role=\"doc-pagebreak\" id=\"" + pageAnchor(page) + "\" aria-label=\"" + page + "\"></span>";
        }

        private static int firstPage(OCDStructNode s) {
            int p = Integer.MAX_VALUE;
            for (OCDStructNode.Ref r : s.refs()) p = Math.min(p, r.page());
            for (OCDStructNode c : s.children()) if (c.isInline()) { int q = firstPage(c); if (q >= 0) p = Math.min(p, q); }
            return p == Integer.MAX_VALUE ? -1 : p;
        }
    }

    /** A figure's picture: the name of its file, and the file. */
    private record Shot(String name, Pictures.Encoded as) {}

    /** A heading of the book: its level (1..6), its words, and the {@code id} of its {@code <h>} in its chapter. */
    public record Heading(int level, String title, String anchor) {}

    /** Uniform projection: a self-contained standalone HTML document (UTF-8), its drawn figures as the picture
     *  settings say ({@link Pictures#of}). */
    public static void write(OCDDocument doc, OutputStream out, ConvertOptions opt) throws IOException {
        out.write(toHtml(doc, Pictures.of(opt), Look.of(opt.get(ConvertOptions.LOOK))).getBytes(StandardCharsets.UTF_8));
    }

    // ── entry points ─────────────────────────────────────────────────────────

    /** The document as one self-contained HTML page, in {@code look} over the book's own identity ({@link Look},
     *  the reflow book's sheet; no font is embedded, the stacks fall back on the reader's).
     *
     * @param doc      the document
     * @param pictures how its drawn figures are encoded
     * @param look     how it looks
     * @return the page
     */
    public static String toHtml(OCDDocument doc, Pictures pictures, Look look) {
        String title = doc.meta() != null && doc.meta().title() != null && !doc.meta().title().isBlank()
                ? doc.meta().title() : "Document";
        String lang = attr(EpubPackage.lang(doc));
        BookIdentity id = BookIdentity.of(doc, OCDIndex.of(doc));
        var sb = new StringBuilder(16384);
        sb.append("<!DOCTYPE html>\n<html lang=\"").append(lang).append("\" xml:lang=\"").append(lang).append('"').append(look.attributes(id)).append(">\n<head>\n")
          .append("<meta charset=\"utf-8\"/>\n").append(JxOrigin.META).append('\n')
          .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"/>\n")
          .append("<title>").append(text(title)).append("</title>\n")
          .append("<style>\n").append(Look.css(id, List.of())).append("</style>\n</head>\n<body>\n<main>\n");
        sb.append(body(doc, null, pictures, id));                // inline assets ⇒ self-contained
        sb.append("</main>\n</body>\n</html>\n");
        return sb.toString();
    }

    /** The {@code <body>} fragment (no {@code <html>/<head>}). {@code assets} externalizes binaries
     *  when non-null, else they inline as data URIs (matching {@link #toHtml}).
     *
     * @param doc      the document
     * @param assets   where binaries go, or null to inline them
     * @param pictures how its drawn figures are encoded
     * @return the fragment
     */
    public static String body(OCDDocument doc, Assets assets, Pictures pictures) {
        return body(doc, assets, pictures, BookIdentity.of(doc, OCDIndex.of(doc)));
    }

    private static String body(OCDDocument doc, Assets assets, Pictures pictures, BookIdentity id) {
        Out o = new Out(doc, OCDIndex.of(doc), assets, pictures, id);
        try {
            var sb = new StringBuilder(16384);
            OCDStructNode root = doc.structure();
            if (root != null) { for (OCDStructNode c : OCDStructNode.flow(root.children())) render(c, o, sb); sb.append(o.rest()); }
            else fallback(doc, sb);
            return sb.toString();
        } finally { o.stop(); }
    }

    /** A chapter shorter than this (characters of text, a picture counting as a full chapter) is no chapter:
     *  it joins the next one (the last joins the one before). A stamp in the margin, an author line or a
     *  title read as a heading once each made a spine document of a line. */
    public static final int MIN_CHAPTER = 400;

    /** The book's chapters. The structure is laid out as one sequence of headings and blocks (a heading's
     *  section, a section that holds headings, opened); a heading wrapped over two lines is one heading; the
     *  book is cut at the highest heading level that gives two chapters or more — a document under one
     *  title is cut at its sections, not left whole — and a chapter too short to stand joins its neighbour.
     *  Every heading gets an anchor, so the table of contents reaches the deeper levels inside a chapter.
     *  No heading: one "Content" chapter. */
    public static List<Chapter> chapters(OCDDocument doc, Assets assets, Pictures pictures) {
        return chapters(doc, assets, pictures, BookIdentity.of(doc, OCDIndex.of(doc)));
    }

    /** {@link #chapters(OCDDocument, Assets, Pictures)} for a book whose identity is already measured: each figure
     *  is sized against its column by it ({@link BookIdentity#fit}).
     *
     * @param doc      the document
     * @param assets   where binaries go, or null to inline them
     * @param pictures how its drawn figures are encoded
     * @param id       its identity
     * @return the chapters
     */
    public static List<Chapter> chapters(OCDDocument doc, Assets assets, Pictures pictures, BookIdentity id) {
        OCDStructNode root = doc.structure();
        if (root == null || root.children().isEmpty()) {
            var out = new ArrayList<Chapter>();
            String html = body(doc, assets, pictures, id);
            List<Integer> all = new ArrayList<>();
            if (root != null) for (int p = 1; p <= doc.pageCount(); p++) all.add(p);   // body() marked every page
            if (!html.isBlank()) out.add(new Chapter("chapter-1", "Content", html, List.of(), all));
            return out;
        }
        Out o = new Out(doc, OCDIndex.of(doc), assets, pictures, id);
        try { return chapters(root, o); } finally { o.stop(); }
    }

    private static List<Chapter> chapters(OCDStructNode root, Out o) {
        OCDIndex ix = o.ix;
        var out = new ArrayList<Chapter>();
        List<Unit> units = new ArrayList<>();
        lay(OCDStructNode.flow(body(root).children()), ix, units);
        units = wrapped(units, ix);
        int cut = cutLevel(units);

        List<List<Unit>> parts = new ArrayList<>();                 // cut at the chapter-level headings
        for (Unit u : units) {
            if (parts.isEmpty() || u.title != null && u.node.headingLevel() <= cut && !parts.getLast().isEmpty()) parts.add(new ArrayList<>());
            parts.getLast().add(u);
        }
        for (int i = 0; i < parts.size() && parts.size() > 1; ) {   // too short to stand: join the next (the last, the one before)
            if (weight(parts.get(i), ix) >= MIN_CHAPTER) { i++; continue; }
            if (i + 1 < parts.size()) parts.get(i + 1).addAll(0, parts.remove(i));
            else { parts.get(i - 1).addAll(parts.remove(i)); }
        }

        int anchors = 0;
        for (List<Unit> part : parts) {
            var html = new StringBuilder();
            var heads = new ArrayList<Heading>();
            String title = null, at = null;                          // its title: the chapter-level heading
            int most = -1, here = 0;                                  // with the most to read under it
            o.opens = o.front = true;
            o.lead = false;
            for (Unit u : part) {
                if (u.title == null) {
                    here += weight(List.of(u), ix);
                    render(u.node, o, html);
                    continue;
                }
                String anchor = "h" + (++anchors);
                int lv = u.node.headingLevel();
                o.lead = html.isEmpty();                              // the chapter opens on it: the paragraph after it is its standfirst
                o.opens = true;
                html.append("<h").append(lv).append(" id=\"").append(anchor).append("\">").append(o.marks(u.node)).append(text(u.title)).append("</h").append(lv).append(">\n");
                heads.add(new Heading(lv, u.title, anchor));
                if (lv <= cut || at == null) {
                    if (at != null && here > most) { most = here; title = at; }
                    at = u.title;
                    here = 0;
                }
            }
            if (part == parts.getLast()) html.append(o.rest());
            if (html.isEmpty()) continue;
            if (at != null && here > most) title = at;
            String name = title == null ? "Content" : title.length() > 120 ? title.substring(0, 120) + "\u2026" : title;
            out.add(new Chapter("chapter-" + (out.size() + 1), name, html.toString(), heads, o.pages));
            o.pages = new ArrayList<>();
        }
        return out;
    }

    /** One piece of the laid-out book: a heading (with its words) or a block rendered whole. */
    private record Unit(OCDStructNode node, String title) {}

    /** Lay {@code nodes} out in order: a heading, then its section's blocks; a section holding a heading is
     *  opened; anything else is one block. A heading with no words is left out. */
    private static void lay(List<OCDStructNode> nodes, OCDIndex ix, List<Unit> out) {
        for (OCDStructNode c : nodes) {
            if (c.type() == OCDStructNode.Type.HEADING) {
                String t = content(c, ix).strip();
                if (!t.isEmpty()) out.add(new Unit(c, t));
                List<OCDStructNode> kids = new ArrayList<>();
                for (OCDStructNode k : c.children()) if (!k.isInline()) kids.add(k);
                lay(OCDStructNode.flow(kids), ix, out);
            } else if (c.type() == OCDStructNode.Type.SECTION && holdsHeading(c)) lay(OCDStructNode.flow(c.children()), ix, out);
            else out.add(new Unit(c, null));
        }
    }

    private static boolean holdsHeading(OCDStructNode n) {
        for (OCDStructNode c : n.children()) if (c.type() == OCDStructNode.Type.HEADING || holdsHeading(c)) return true;
        return false;
    }

    /** A heading the press wrapped over two lines reaches here as two: same level, nothing between, the
     *  second line set right under the first. They are one heading — « docu- » + « ments » is « documents ». */
    private static List<Unit> wrapped(List<Unit> units, OCDIndex ix) {
        List<Unit> out = new ArrayList<>();
        for (Unit u : units) {
            Unit prev = out.isEmpty() ? null : out.getLast();
            if (prev != null && prev.title != null && u.title != null && prev.node.headingLevel() == u.node.headingLevel()
                    && nextLine(ink(prev.node, ix), ink(u.node, ix))) {
                String a = prev.title, b = u.title;
                String joined = a.endsWith("-") && !b.isEmpty() && Character.isLowerCase(b.codePointAt(0))
                        ? a.substring(0, a.length() - 1) + b : a + " " + b;
                out.set(out.size() - 1, new Unit(prev.node, joined));
            } else out.add(u);
        }
        return out;
    }

    /** {@code b} is the next line of {@code a}: right under it, in the same column, in the same size (Y-up). */
    private static boolean nextLine(sugarcube.jexter.core.JxRect a, sugarcube.jexter.core.JxRect b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return false;
        double line = Math.max(a.height(), b.height());
        boolean column = a.x() < b.right() && b.x() < a.right();
        boolean size = Math.abs(a.height() - b.height()) <= 0.2 * line;  // one heading is set in one size
        double gap = a.y() - b.maxY();                                 // a's bottom over b's top
        return column && size && gap > -line / 2 && gap < 0.6 * line;
    }

    /** The ink of what a structure node references (its first page), or {@code null}. */
    private static sugarcube.jexter.core.JxRect ink(OCDStructNode s, OCDIndex ix) {
        sugarcube.jexter.core.JxRect box = sugarcube.jexter.core.JxRect.EMPTY;
        int page = -1;
        for (OCDStructNode.Ref r : s.refs()) {
            OCDNode n = ix.node(r.page(), r.nodeId());
            if (n == null || page >= 0 && r.page() != page) continue;
            page = r.page();
            box = box.union(n.ink());
        }
        return page < 0 ? null : box;
    }

    /** The highest heading level that cuts the book in two chapters or more; past the deepest, no cut. */
    private static int cutLevel(List<Unit> units) {
        int[] count = new int[OCDStructNode.MAX_LEVEL + 1];
        for (Unit u : units) if (u.title != null) count[u.node.headingLevel()]++;
        int seen = 0;
        for (int lv = 1; lv <= OCDStructNode.MAX_LEVEL; lv++) if ((seen += count[lv]) >= 2) return lv;
        return OCDStructNode.MAX_LEVEL;
    }

    /** How much a run of units holds to read: its blocks' text, a picture or a table counting as a chapter. */
    private static int weight(List<Unit> part, OCDIndex ix) {
        int n = 0;
        for (Unit u : part) {
            if (u.title != null) continue;
            if (u.node.type() == OCDStructNode.Type.FIGURE || u.node.type() == OCDStructNode.Type.TABLE) return MIN_CHAPTER;
            n += content(u.node, ix).strip().length();
        }
        return n;
    }

    /** Where the chapters are: the root, or — through a wrapper that only groups (a tagged PDF's Document › Sect,
     *  as Typst writes it) — the first node that holds more than one thing. Split at the root alone, such a
     *  book was one chapter called « Content », its contents a single line. */
    private static OCDStructNode body(OCDStructNode root) {
        OCDStructNode n = root;
        while (n.children().size() == 1 && n.refs().isEmpty() && n.children().get(0).type() == OCDStructNode.Type.SECTION) n = n.children().get(0);
        return n;
    }

    // ── structure → HTML ─────────────────────────────────────────────────────

    private static void render(OCDStructNode s, Out o, StringBuilder sb) {
        switch (s.type()) {
            case HEADING -> {
                int lv = s.headingLevel();
                String t = text(content(s, o.ix));
                if (!t.isBlank()) sb.append("<h").append(lv).append('>').append(o.marks(s)).append(t).append("</h").append(lv).append(">\n");
                for (OCDStructNode c : s.children())                    // HTML5 outline: children are siblings —
                    if (!c.isInline()) render(c, o, sb);                 // its words are already in the <h>
            }
            case SECTION   -> {
                sb.append("<section").append(s.lang().isEmpty() ? "" : " lang=\"" + attr(s.lang()) + "\"").append(">\n");
                for (OCDStructNode c : OCDStructNode.flow(s.children())) render(c, o, sb);
                sb.append("</section>\n");
            }
            case PARAGRAPH -> {
                paragraph(s, o, sb);
                for (OCDStructNode c : OCDStructNode.flow(s.children())) if (!c.isInline()) render(c, o, sb);   // a tagged paragraph may hold a table, a figure: after it
            }
            case LIST      -> {
                if (!s.children().isEmpty() && s.children().stream().allMatch(i -> o.id.contents(i) != null)) for (OCDStructNode i : s.children()) paragraph(i, o, sb);
                else wrap(s, o, sb, s.ordered() ? "ol" : "ul", null);
            }
            case ITEM      -> {                                         // its marker is the page's; one that reads as nothing is shown as a disc
                boolean mute = !s.refs().isEmpty() && ListMarker.lead(content(s, o.ix)) == null;
                if (!mute) { wrap(s, o, sb, "li", inline(s, o)); break; }
                int at = sb.length();
                wrap(s, o, sb, "li", inline(s, o));
                if (sb.length() > at) sb.insert(at + 3, " class=\"disc\"");      // an ordered list keeps its own numbers: the sheet shows a disc in a <ul> alone
            }
            case TABLE     -> wrap(s, o, sb, "table", null);
            case ROW       -> wrap(s, o, sb, "tr", null);
            case CELL      -> wrap(s, o, sb, s.header() != OCDStructNode.HeaderKind.NONE ? "th" : "td", inline(s, o));
            case FIGURE    -> figure(s, o, sb);
            case CAPTION   -> caption(s, o, sb);
            case QUOTE     -> wrap(s, o, sb, "blockquote", inline(s, o));
            case CODE      -> { String t = o.ix.code(s); if (!t.isBlank()) sb.append("<pre><code>").append(o.marks(s)).append(text(t)).append("</code></pre>\n"); }
            case FORMULA   -> formula(s, o, sb);
            case NOTE      -> wrap(s, o, sb, "aside", inline(s, o));
            case TOC       -> toc(s, o, sb);
            case SPAN      -> marked(sb, "span", s, o);
            default        -> wrap(s, o, sb, "div", inline(s, o));
        }
        switch (s.type()) {                                         // what the next paragraph comes after
            case HEADING, FIGURE, TABLE, LIST, QUOTE, FORMULA -> { o.opens = true; o.lead = false; }
            case CODE, NOTE, TOC, SPAN, OTHER -> { o.opens = false; o.lead = false; }
            default -> { }
        }
    }

    /** A paragraph; the one that opens — the chapter, or after a heading, a figure, a table, a list, a quote or a
     *  displayed formula — is an {@code opener} (set flush where paragraphs are indented: a class, not a sibling
     *  selector, which a reading system's injected spans break), and the one right after the heading that opens a
     *  chapter its {@code lead} too. A line set alone is no running text and opens nothing: centred on its page (a
     *  byline, a date, a scene break) it is {@code centred} and the paragraph after it opens; before the chapter's
     *  first running text, at an opening (a label over the text, a title block's line), it is an {@code opener} and
     *  leaves the opening to the paragraph after it. A paragraph set line by line ({@link BookIdentity#lines}) keeps
     *  its lines, parted by {@code <br/>}: {@code lines}. */
    private static void paragraph(OCDStructNode s, Out o, StringBuilder sb) {
        boolean mute = mute(s, o);                                  // shown as a picture: nothing of it can be told by its words
        List<BookIdentity.Entry> entries = mute ? null : o.id.contents(s);
        if (entries != null) {                                      // a printed table of contents: each entry led to its page
            String marks = o.marks(s);
            for (BookIdentity.Entry e : entries) {
                sb.append("<p class=\"contents\">").append(marks);
                marks = "";
                sb.append(e.page() < 0 ? text(e.title()) : "<a href=\"#" + pageAnchor(e.page() + 1) + "\">" + text(e.title()) + "</a>");
                sb.append(e.folio().isEmpty() ? "" : " <span class=\"folio\">" + text(e.folio()) + "</span>").append("</p>\n");
            }
            sb.append(marks);
            o.opens = true;
            o.lead = false;
            return;
        }
        List<String> code = mute ? null : o.id.code(s);
        if (code != null) {                                         // a program: its lines and their indents, one listing whatever cuts it
            String marks = o.marks(s), shown = text(String.join("\n", code));
            if (shown.isBlank()) return;
            if (sb.length() > END_CODE.length() && sb.lastIndexOf(END_CODE) == sb.length() - END_CODE.length()) sb.setLength(sb.length() - END_CODE.length());
            else sb.append("<pre><code>");
            sb.append(sb.charAt(sb.length() - 1) == '>' && sb.lastIndexOf("<pre><code>") == sb.length() - 11 ? "" : "\n").append(marks).append(shown).append(END_CODE);
            o.opens = o.lead = o.front = false;
            return;
        }
        List<OCDStructNode> lines = mute ? null : o.id.lines(s);
        if (lines != null) {                                        // set line by line: an index, a poem, an address
            String html = lines.stream().map(l -> inline(l, o)).filter(h -> !h.isBlank()).collect(java.util.stream.Collectors.joining("<br/>\n"));
            if (html.isBlank()) return;
            sb.append("<p class=\"lines\">").append(html).append("</p>\n");
            o.opens = o.lead = o.front = false;
            return;
        }
        String html = inline(s, o);
        if (html.isBlank()) return;
        BookIdentity.Alone alone = o.id.alone(s);
        BookIdentity.Label label = o.id.label(s);
        String slant = o.id.slanted(s) ? " slanted" : "";
        if (label != null) {                                        // it names what follows: the paragraph after it opens
            sb.append("<p class=\"label").append(label == BookIdentity.Label.LARGE ? " large" : "").append(alone == BookIdentity.Alone.CENTRED ? " centred" : "").append(slant).append("\">").append(html).append("</p>\n");
            o.opens = true;
            return;
        }
        if (alone == BookIdentity.Alone.CENTRED) { sb.append("<p class=\"centred").append(slant).append("\">").append(html).append("</p>\n"); o.opens = true; return; }
        if (alone == BookIdentity.Alone.LINE && o.opens && o.front) { sb.append("<p class=\"opener").append(slant).append("\">").append(html).append("</p>\n"); return; }
        String cls = ((o.opens ? o.lead ? "opener lead" : "opener" : "") + slant).strip();
        sb.append(cls.isEmpty() ? "<p>" : "<p class=\"" + cls + "\">").append(html).append("</p>\n");
        o.opens = o.lead = o.front = false;                         // a paragraph left out (its page not selected) opens nothing
    }

    private static final String END_CODE = "</code></pre>\n";

    /** A formula: its MathML when a model's pass gave one, else the page's drawing of it ({@link #formulaSvg}), the
     *  page's own words as its text alternative; with neither, its words as a paragraph. */
    private static void formula(OCDStructNode s, Out o, StringBuilder sb) {
        String words = content(s, o.ix).strip();
        if (words.isEmpty()) return;                                   // on a page left out
        if (s.math().startsWith("<math ")) {
            sb.append(o.marks(s)).append("<math alttext=\"").append(attr(words)).append("\"").append(s.math().substring("<math".length())).append('\n');
            return;
        }
        String svg = formulaSvg(s, o, words);
        if (svg == null) { paragraph(s, o, sb); return; }
        sb.append(o.marks(s)).append(svg).append('\n');
    }

    /**
     * A formula as the page draws it: its glyphs and the rules in its region (a fraction's bar, a radical's top),
     * cut from the page as vector paths in the text's colour ({@code currentColor}: light and dark paper alike),
     * sized so its body is the reading text's size. One inline SVG, its words its accessible name; {@code null}
     * when it spans pages or draws nothing.
     */
    private static String formulaSvg(OCDStructNode s, Out o, String words) {
        java.util.Set<OCDNode> runs = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        int page = -1;
        sugarcube.jexter.core.JxRect box = sugarcube.jexter.core.JxRect.EMPTY;
        java.util.Map<Double, Integer> sizes = new java.util.HashMap<>();
        for (OCDStructNode.Ref r : s.refs()) {
            OCDNode n = o.ix.node(r.page(), r.nodeId());
            if (n == null) continue;
            if (page >= 0 && r.page() != page) return null;
            page = r.page();
            for (OCDNode x : n.stream().toList())
                if (x instanceof OCDText t && !t.isInvisible() && t.glyphs().stream().anyMatch(g -> !g.isBlank())) {
                    runs.add(t);
                    box = box.union(t.bounds());
                    sizes.merge(t.fontSize(), t.count(), Integer::sum);
                }
        }
        if (page < 0 || box.isEmpty()) return null;
        OCDPage p = o.doc.page(page);
        double pad = 1, size = java.util.Collections.max(sizes.entrySet(), java.util.Map.Entry.comparingByValue()).getKey();
        sugarcube.jexter.core.JxRect reach = box.inflate(3, 3);           // a radical's top, a bar a hair past the glyphs
        java.util.List<OCDNode> drawn = new java.util.ArrayList<>();
        region(o.doc, p.content(), runs, reach, drawn);
        java.util.List<java.awt.geom.Path2D> fills = new java.util.ArrayList<>(), strokes = new java.util.ArrayList<>();   // in page space
        java.util.List<Double> widths = new java.util.ArrayList<>();
        for (OCDNode n : drawn) {
            if (n instanceof OCDText t) {
                OCDFont font = o.doc.findFont(t.fontId());
                if (font == null) continue;
                for (OCDText.Glyph g : t.glyphs()) {
                    OCDGlyph fg = font.glyph(g.gid());
                    if (fg == null || fg.isSpace()) continue;
                    fills.add(fg.outline().transformed(t.transform().concat(JxTransform.translate(g.x(), 0)).concat(JxTransform.scale(t.fontSize())).awt()));
                }
            } else if (n instanceof OCDPath path && path.geometry() != null) {
                java.awt.geom.Path2D geom = path.geometry().transformed(path.transform().awt());
                if (path.isFilled()) fills.add(geom);
                if (path.isStroked()) { strokes.add(geom); widths.add(Math.max(0.5, path.pen().width() * Math.sqrt(Math.abs(path.transform().det())))); }
            }
        }
        if (fills.isEmpty() && strokes.isEmpty()) return null;
        box = sugarcube.jexter.core.JxRect.EMPTY;                       // what is drawn, not the runs' boxes: an italic's overhang, a radical's top
        for (var g : fills) box = box.union(sugarcube.jexter.core.JxRect.of(g.getBounds2D()));
        for (int i = 0; i < strokes.size(); i++) box = box.union(sugarcube.jexter.core.JxRect.of(strokes.get(i).getBounds2D()).inflate(widths.get(i) / 2, widths.get(i) / 2));
        java.awt.geom.AffineTransform flip = new JxTransform(1, 0, 0, -1, pad - box.minX(), box.maxY() + pad).awt();   // page (y up) → the cut (y down)
        StringBuilder d = new StringBuilder();
        for (var g : fills)
            d.append("<path d=\"").append(new sugarcube.jexter.core.JxPath(flip.createTransformedShape(g)).toSvg())
             .append(g.getWindingRule() == java.awt.geom.Path2D.WIND_EVEN_ODD ? "\" fill-rule=\"evenodd" : "").append("\"/>");
        for (int i = 0; i < strokes.size(); i++)
            d.append("<path fill=\"none\" stroke=\"currentColor\" stroke-width=\"").append(sugarcube.jexter.core.JxNum.fmt(widths.get(i)))
             .append("\" d=\"").append(new sugarcube.jexter.core.JxPath(flip.createTransformedShape(strokes.get(i))).toSvg()).append("\"/>");
        if (d.isEmpty()) return null;
        double w = box.width() + 2 * pad, h = box.height() + 2 * pad;
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" class=\"formula\" role=\"math\" aria-label=\"" + attr(words) + "\" viewBox=\"0 0 "
                + sugarcube.jexter.core.JxNum.fmt(w) + " " + sugarcube.jexter.core.JxNum.fmt(h) + "\" style=\"width:" + sugarcube.jexter.core.JxNum.fmt(FORMULA_SCALE * w / size) + "em\" fill=\"currentColor\">"
                + d + "</svg>";
    }

    /** A TeX face reads smaller than a reading sans at one size (its x-height): the cut is set this much larger. */
    static final double FORMULA_SCALE = 1.15;

    /** The formula's runs and the rules inside its region, in paint order; a group is entered when it only groups. */
    private static void region(OCDDocument doc, java.util.List<OCDNode> nodes, java.util.Set<OCDNode> runs, sugarcube.jexter.core.JxRect reach, java.util.List<OCDNode> out) {
        for (OCDNode n : OCDNode.inPaintOrder(nodes)) {
            if (doc.hides(n)) continue;
            if (n instanceof OCDText t) { if (runs.contains(t)) out.add(t); }
            else if (n instanceof OCDPath path) { if (!path.ink().isEmpty() && reach.contains(path.ink())) out.add(path); }
            else if (n instanceof OCDGroup g && (g.transform() == null || g.transform().isIdentity()) && !g.hasClip()) region(doc, g.children(), runs, reach, out);
        }
    }

    /** {@code s}'s words as HTML with their inline marks ({@link InlineMarks}), led by the marks of the pages it
     *  opens; empty when it has no words. */
    private static String inline(OCDStructNode s, Out o) {
        if (mute(s, o)) {                                           // its font does not say what it draws: shown as the page shows it
            StringBuilder b = new StringBuilder(o.marks(s));
            java.util.Map<Integer, OCDStructNode> pages = new java.util.TreeMap<>();
            for (OCDStructNode.Ref r : s.refs()) pages.computeIfAbsent(r.page(), k -> new OCDStructNode(OCDStructNode.Type.PARAGRAPH)).addRef(r.page(), r.nodeId());
            for (OCDStructNode p : pages.values()) { String svg = formulaSvg(p, o, "Text shown as a picture"); if (svg != null) b.append(svg); }
            return b.toString().replace("class=\"formula\" role=\"math\"", "class=\"drawn\" role=\"img\"");
        }
        String html = InlineMarks.html(s, o.doc, o.ix);
        return html.isBlank() ? "" : o.marks(s) + html;
    }

    /** Whether a third of {@code s}'s inked glyphs or more read as nothing: a font with no code for its characters. Its words
     *  would leave the book without a trace. */
    private static boolean mute(OCDStructNode s, Out o) {
        int ink = 0, silent = 0;
        for (OCDStructNode.Ref r : s.refs()) {
            OCDNode n = o.ix.node(r.page(), r.nodeId());
            if (n == null || !o.ix.shows(n)) continue;
            for (OCDNode x : n.stream().toList()) if (x instanceof OCDText t && !t.isInvisible()) for (OCDText.Glyph g : t.glyphs()) {
                if (g.isBlank()) continue;
                ink++;
                if (g.isMute()) silent++;
            }
        }
        return silent >= MUTE && 3 * silent >= ink;
    }
    private static final int MUTE = 8;                            // glyphs: fewer are a bullet, an ornament, a formula's pieces

    /** Open {@code <tag>}, optional inline HTML (escaped, marked: {@link #inline}), render children, close — or
     *  nothing at all when neither holds anything: an element whose words lie on pages left out (a page
     *  selection) or resolve to nothing came out as an empty {@code <li>}, {@code <ol>} or {@code <td>}. */
    private static void wrap(OCDStructNode s, Out o, StringBuilder sb, String tag, String inline) {
        StringBuilder kids = new StringBuilder(), caption = new StringBuilder(), rest = new StringBuilder();
        boolean table = tag.equals("table"), list = tag.equals("ul") || tag.equals("ol");
        for (OCDStructNode c : s.children())
            if (table && c.type() == OCDStructNode.Type.CAPTION) {     // a table opens on its one <caption>
                String html = inline(c, o);
                if (!html.isBlank()) caption.append(caption.isEmpty() ? "" : "<br/>").append(o.marks(c)).append(html);
            } else if (table && c.type() != OCDStructNode.Type.ROW) render(c, o, rest);   // it holds rows only: the others follow it
            else if (list && c.type() == OCDStructNode.Type.CAPTION) caption(c, o, sb);      // a list has no caption of its own: over it
            else if (inline == null || !c.isInline()) render(c, o, kids);   // the inline text already holds it
        boolean words = inline != null && !inline.isEmpty();
        boolean cell = tag.equals("td") || tag.equals("th"), grid = tag.equals("tr") || tag.equals("table");
        if (!words && !cell && (grid ? !shows(kids) : kids.isEmpty()) && caption.isEmpty()) { sb.append(rest); return; }   // a cell may be empty: its row keeps its columns
        sb.append('<').append(tag);
        if (!s.lang().isEmpty()) sb.append(" lang=\"").append(attr(s.lang())).append('"');
        if (s.colSpan() > 1) sb.append(" colspan=\"").append(s.colSpan()).append('"');
        if (s.rowSpan() > 1) sb.append(" rowspan=\"").append(s.rowSpan()).append('"');
        if (tag.equals("th")) {                                  // accessible header cell scope
            String scope = switch (s.header()) { case COLUMN -> "col"; case ROW -> "row"; default -> null; };
            if (scope != null) sb.append(" scope=\"").append(scope).append('"');
        }
        sb.append(">\n");
        if (!caption.isEmpty()) sb.append("<caption>").append(caption).append("</caption>\n");
        if (words) sb.append(inline).append('\n');
        sb.append(kids);
        sb.append("</").append(tag).append(">\n").append(rest);
    }

    /** A caption away from a figure and a table, where a tree may leave one: a paragraph that looks like a caption. HTML takes a
     *  {@code <figcaption>} in a {@code <figure>} only, and a reading system may refuse the whole chapter for one elsewhere. */
    private static void caption(OCDStructNode s, Out o, StringBuilder sb) {
        String html = inline(s, o);
        if (!html.isBlank()) sb.append("<p class=\"caption\">").append(o.marks(s)).append(html).append("</p>\n");
    }

    /** Whether rendered HTML shows anything: words or a picture, not only empty elements. */
    private static boolean shows(CharSequence html) {
        String h = html.toString();
        return h.contains("<img") || h.contains("<video") || h.contains("<audio") || !h.replaceAll("<[^>]*>", "").isBlank();
    }

    /** A table of contents: a {@code <nav>} holding the list of its entries, each a {@code <li>} with its words
     *  (a tagged TOCI is an ITEM). What else it holds (a nested TOC, a paragraph) is one entry too: an {@code <ol>}
     *  holds items only. Rendered as nested navs, the entries' own words were dropped and the book showed empty
     *  blocks. */
    private static void toc(OCDStructNode s, Out o, StringBuilder sb) {
        StringBuilder items = new StringBuilder();
        for (OCDStructNode c : OCDStructNode.flow(s.children())) {
            if (c.type() == OCDStructNode.Type.ITEM) { render(c, o, items); continue; }
            StringBuilder one = new StringBuilder();
            render(c, o, one);
            if (!one.isEmpty()) items.append("<li>\n").append(one).append("</li>\n");
        }
        String own = inline(s, o);                                   // words the TOC element holds itself
        if (items.isEmpty() && own.isEmpty()) return;
        sb.append("<nav class=\"toc\"").append(s.lang().isEmpty() ? "" : " lang=\"" + attr(s.lang()) + "\"").append(">\n");
        if (!own.isEmpty()) sb.append("<p>").append(own).append("</p>\n");
        if (!items.isEmpty()) sb.append("<ol>\n").append(items).append("</ol>\n");
        sb.append("</nav>\n");
    }

    /** A figure shows its picture — the media, the image, or what it references DRAWN by the model's own
     *  renderer (a chart, a diagram: no bitmap to take) — then its captions. Nothing to show, no element:
     *  an empty {@code <figure>} once stood in every reflowable book for each drawing. */
    private static void figure(OCDStructNode s, Out o, StringBuilder sb) {
        OCDDocument doc = o.doc; OCDIndex ix = o.ix; Assets assets = o.assets;
        String alt = !s.alt().isEmpty() ? s.alt() : s.text();
        OCDMedia media = referencedMedia(s, ix);
        String picture = "";
        if (media != null) picture = mediaElement(media, doc, assets);
        else {
            // one image is taken as it is; anything more (pieces of a chart, a picture and its labels) is drawn
            Shot shot = o.shot(s);
            String src = shot == null ? null : assets != null ? assets.ref(shot.name, shot.as.data(), shot.as.mime()) : dataUri(shot.as.mime(), shot.as.data());
            if (src != null) picture = "<img src=\"" + src + "\" alt=\"" + attr(alt) + "\"/>\n";
        }
        StringBuilder inside = new StringBuilder(), caption = new StringBuilder();
        for (OCDStructNode c : s.children())                         // a figure has ONE <figcaption>: its captions join in it
            if (c.type() == OCDStructNode.Type.CAPTION) {
                String html = inline(c, o);
                if (!html.isBlank()) caption.append(caption.isEmpty() ? "" : "<br/>").append(html);
            } else render(c, o, inside);
        if (picture.isEmpty() && inside.isEmpty() && caption.isEmpty()) return;
        String fit = o.id.fit(s);
        sb.append(fit == null ? "<figure>\n" : "<figure class=\"" + fit + "\">\n").append(o.marks(s)).append(picture).append(inside);
        if (!caption.isEmpty()) sb.append("<figcaption>").append(caption).append("</figcaption>\n");
        sb.append("</figure>\n");
    }

    static final double FIGURE_DPI = 144;    // a drawn figure's resolution: crisp on a phone, a few tens of KB

    /** The region a figure covers (the ink of all it references), drawn as the page paints it — its labels,
     *  no other text — on white at {@link #FIGURE_DPI} (lower when the picture settings cap it), encoded as they
     *  say ({@link Pictures#drawn}); or {@code null}. */
    private static Shot drawn(OCDStructNode s, Out o) {
        OCDDocument doc = o.doc; OCDIndex ix = o.ix;
        double dpi = o.pictures.drawnDpi(FIGURE_DPI);
        java.util.Set<OCDNode> labels = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        sugarcube.jexter.core.JxRect box = sugarcube.jexter.core.JxRect.EMPTY;
        int page = -1;
        String first = null;
        for (OCDStructNode.Ref r : s.refs()) {
            OCDNode n = ix.node(r.page(), r.nodeId());
            if (n == null || (page >= 0 && r.page() != page)) continue;
            page = r.page();
            if (first == null) first = n.id();
            box = box.union(n.ink());
            n.stream().forEach(labels::add);
        }
        if (page < 0 || box.isEmpty()) return null;
        java.awt.image.BufferedImage drawn = sugarcube.jexter.ocd.render.OCDRenderer.renderRegion(doc.page(page), doc, box, dpi, labels::contains);
        if (drawn == null) return null;
        int pad = (int) Math.round(dpi / 24);                        // a breath of paper round the drawing: 3 pt
        java.awt.image.BufferedImage white = new java.awt.image.BufferedImage(drawn.getWidth() + 2 * pad, drawn.getHeight() + 2 * pad, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = white.createGraphics();
        try { g.setColor(java.awt.Color.WHITE); g.fillRect(0, 0, white.getWidth(), white.getHeight()); g.drawImage(drawn, pad, pad, null); }
        finally { g.dispose(); }
        Pictures.Encoded pic = o.pictures.drawn(white);
        if (pic == null) return null;
        return new Shot("figure-" + (page + 1) + "-" + JxName.safe(first) + "." + pic.ext(), pic);
    }

    private static OCDMedia referencedMedia(OCDStructNode s, OCDIndex ix) {
        for (OCDStructNode.Ref r : s.refs()) {
            OCDNode n = ix.node(r.page(), r.nodeId());
            if (n instanceof OCDMedia m) return m;
        }
        return null;
    }

    /** A {@code <video>}/{@code <audio>} element; media + poster externalized via {@code assets}
     *  (else inlined as data URIs). */
    private static String mediaElement(OCDMedia m, OCDDocument doc, Assets assets) {
        byte[] data = doc.media().get(m.resourceRef());
        if (data == null) return "";
        boolean audio = "audio".equals(m.tag());
        String mime = EpubPackage.mediaType(m.resourceRef());
        if (!mime.startsWith(m.tag() + "/")) mime = audio ? "audio/mpeg" : "video/mp4";   // a ref with no telling extension
        String src = assets != null
                ? assets.ref(named(m.resourceRef(), audio ? ".mp3" : ".mp4"), data, mime)
                : dataUri(mime, data);
        var sb = new StringBuilder();
        sb.append('<').append(m.tag());
        if (m.controls()) sb.append(" controls");
        if (m.autoplay()) sb.append(" autoplay");
        if (m.loop())     sb.append(" loop");
        if (m.muted())    sb.append(" muted");
        if (m instanceof OCDVideo v && v.poster() != null) {
            byte[] pd = doc.images().get(v.poster());
            if (pd != null) {
                String psrc = assets != null ? assets.ref(named(v.poster(), ".png"), pd, "image/png")
                                              : dataUri("image/png", pd);
                sb.append(" poster=\"").append(psrc).append('"');
            }
        }
        sb.append(">\n<source src=\"").append(src).append("\" type=\"").append(mime).append("\"/>\n")
          .append("</").append(m.tag()).append(">\n");
        return sb.toString();
    }

    /** {@code <tag>} holding {@code s}'s text with its inline marks ({@link #inline}); nothing when it has no text. */
    private static void marked(StringBuilder sb, String tag, OCDStructNode s, Out o) {
        String html = inline(s, o);
        if (html.isBlank()) return;
        sb.append('<').append(tag).append('>').append(html).append("</").append(tag).append(">\n");
    }

    // ── reference resolution ───────────────────────────────────────────────────

    /** Text of an element: its referenced runs joined, else its denormalized text. */
    private static String content(OCDStructNode s, OCDIndex ix) {
        return ix.text(s);
    }

    /** The image {@code s} references, as the one file a book's {@code <img>} is; null when nobody can read it. */
    private static Shot image(OCDStructNode s, Out o) {
        for (OCDStructNode.Ref r : s.refs())
            if (o.ix.node(r.page(), r.nodeId()) instanceof OCDImage img) {
                byte[] data = o.doc.image(img.resourceRef()), mask = data == null || !img.hasMask() ? null : o.doc.image(img.maskRef());
                double[] pt = o.shown.get(img.resourceRef());
                if (data == null || pt == null) continue;
                try {
                    Pictures.Encoded one = o.pictures.alone(data, mask, img.resourceRef(), pt);
                    return one == null ? null : new Shot(stem(img.resourceRef()) + (mask == null ? "" : "-" + stem(img.maskRef())) + "." + one.ext(), one);
                } catch (java.io.IOException | RuntimeException unreadable) { return null; }              // drawn instead
            }
        return null;
    }

    private static String dataUri(String mime, byte[] data) {
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(data);
    }

    /** A resource's safe name without its extension. */
    private static String stem(String ref) {
        String n = JxName.safe(ref);
        return n.contains(".") ? n.substring(0, n.lastIndexOf('.')) : n;
    }

    /** A safe resource filename derived from a reference, ensuring an extension. */
    private static String named(String ref, String ext) {
        String n = JxName.safe(ref);
        return n.contains(".") ? n : n + ext;
    }

    // ── fallback (no structure tree) ───────────────────────────────────────────

    private static void fallback(OCDDocument doc, StringBuilder sb) {
        OCDIndex ix = OCDIndex.of(doc);
        for (int p = 0; p < doc.pageCount(); p++)
            doc.page(p).texts().filter(t -> t.text() != null && !t.text().isBlank() && ix.shows(t))
                             .forEach(t -> sb.append("<p>").append(text(t.text())).append("</p>\n"));
    }

    // Escaping is delegated, not re-implemented: JxText is THE XML-escaping rule for hand-built output, and it
    // does more than three replacements — it also keeps XML-invalid characters out, which a CID font with no
    // usable ToUnicode produces by the handful (U+0000, U+FFFF). Two escapers mean two behaviours the day one
    // of them learns something.
}
