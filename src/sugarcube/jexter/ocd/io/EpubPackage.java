package sugarcube.jexter.ocd.io;

import sugarcube.jexter.ocd.model.OCDIndex;
import sugarcube.jexter.core.JxClock;
import sugarcube.jexter.core.JxName;
import sugarcube.jexter.core.JxOrigin;
import sugarcube.jexter.core.JxText;
import sugarcube.jexter.core.JxZip;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDMeta;
import sugarcube.jexter.ocd.model.OCDOutline;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.render.OCDRenderer;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Locale;

/**
 * Shared EPUB3 packaging — the parts that a fixed-layout replica ({@code write.EpubWriter}) and a
 * reflowable export ({@code write.ReflowEpubWriter}) produce identically: the OCF container, the cover,
 * Dublin Core + accessibility metadata, the navigation document and NCX (parameterised by how a
 * heading resolves to an href), the package skeleton, and small text helpers. Each writer keeps
 * only what genuinely differs (content documents, spine, and the {@code rendition:layout} flag).
 */
public final class EpubPackage {

    private EpubPackage() {}

    public static final String MIME       = "application/epub+zip";
    public static final String OPF        = OCDVocab.OPF;
    /** The cover is a RASTERISED page, and a rasterised page is a photograph: PNG stores it losslessly
     *  and pays for it — measured 482 KB of a 722 KB container, two thirds of the whole book for a
     *  thumbnail a reader shows at a couple of hundred pixels. JPEG is what a cover is for. */
    public static final String COVER_HREF  = "images/cover.jpg";
    public static final String COVER_MEDIA = "image/jpeg";
    private static final float  COVER_QUALITY   = 0.86f;
    /** Px on the long edge, for EVERY page whatever its size.
     *
     *  <p>600 because that is what the picture is FOR: a preview a reader shows in a shelf at ~200 CSS px,
     *  which a 3× phone renders at exactly 600. Above it nothing is visible — 1000 px cost 233 KB against
     *  90 KB and the same title read the same at display size — and the bill lands where it hurts most:
     *  a one-page text document came out 44 KB of which 35 were a thumbnail of itself, 79% of the book.
     *
     *  <p>Retail guidelines say 1400–1600, and they are about a DIFFERENT object: a designed cover for a
     *  book on sale, not a rasterised first page used as a preview. Taking the first rule for the second
     *  is what produced those 79%. */
    private static final double COVER_LONG_EDGE = 600;

    // ── OCF container ─────────────────────────────────────────────────────────
    public static void container(JxZip zip) throws IOException {
        zip.deflated("META-INF/container.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
                """);
    }

    // ── cover (rasterized page 1, flattened on white, COVER_LONG_EDGE px) ───────
    public static boolean cover(JxZip zip, OCDDocument doc) throws IOException {
        if (doc.cover() != null) {                       // resource read back — reuse verbatim, byte-stable
            zip.stored(OPF + COVER_HREF, doc.cover());   // SAME method as the fresh write, or the two disagree
            return true;
        }
        if (doc.pages().isEmpty()) return false;
        OCDPage p0 = doc.pages().get(0);
        double longEdge = Math.max(p0.displayWidth(), p0.displayHeight());
        // ONE size, whatever the page. The cover is a thumbnail: what a reader shows in a shelf, and a
        // shelf wants every spine the same height. Deriving it from the page instead gave a business card
        // a 521 px cover and an A0 poster a 2247 px one — the two documents where the difference means
        // least. Resolution is only how we reach the size: the content is vector, so a small page is
        // simply rendered at a higher dpi and stays sharp. Every cover therefore costs the same to make
        // and to store, which is what a conversion service actually needs.
        double dpi = 72.0 * COVER_LONG_EDGE / Math.max(1, longEdge);
        BufferedImage argb = OCDRenderer.render(p0, doc, dpi);
        BufferedImage rgb = new BufferedImage(argb.getWidth(), argb.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
            g.drawImage(argb, 0, 0, null);
        } finally {
            g.dispose();
        }
        var buf = new ByteArrayOutputStream();
        writeJpeg(rgb, buf);
        zip.stored(OPF + COVER_HREF, buf.toByteArray());     // already compressed — deflate would only add
        return true;
    }

    /** JPEG at a fixed quality, so the same page always gives the same bytes. */
    private static void writeJpeg(BufferedImage rgb, ByteArrayOutputStream out) throws IOException {
        var writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) { ImageIO.write(rgb, "png", out); return; }
        var w = writers.next();
        var param = w.getDefaultWriteParam();
        param.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(COVER_QUALITY);
        try (var ios = ImageIO.createImageOutputStream(out)) {
            w.setOutput(ios);
            w.write(null, new javax.imageio.IIOImage(rgb, null, null), param);
        } finally {
            w.dispose();
        }
    }

    // ── navigation document (EPUB3) ─────────────────────────────────────────────
    /** Full {@code nav.xhtml}: a TOC plus landmarks; {@code pageListInner} (may be empty) is a
     *  {@code page-list} nav. {@code start} is the bodymatter/cover href. */
    public static String navDoc(String title, String tocInner, String start, String pageListInner) {
        return nav(title, tocInner, """
                    <li><a epub:type="cover" href="%s">Cover</a></li>
                    <li><a epub:type="bodymatter" href="%s">Start of Content</a></li>
                """.formatted(start, start), pageListInner);
    }

    /** The reflowable book's {@code nav.xhtml}: its landmarks are its table of contents and where its text starts
     *  ({@code start}, its first chapter) — it has no cover page to lead to, only a cover image.
     *
     * @param title         the book's title
     * @param tocInner      the table of contents' items
     * @param start         the first chapter's href
     * @param pageListInner the page-list's items, or blank for none
     * @return the navigation document
     */
    public static String reflowNav(String title, String tocInner, String start, String pageListInner) {
        return nav(title, tocInner, """
                    <li><a epub:type="toc" href="nav.xhtml#toc">Table of Contents</a></li>
                    <li><a epub:type="bodymatter" href="%s">Start of Content</a></li>
                """.formatted(start), pageListInner);
    }

    private static String nav(String title, String tocInner, String landmarks, String pageListInner) {
        return nav(title, null, tocInner, landmarks, pageListInner);
    }

    private static String nav(String title, String lang, String tocInner, String landmarks, String pageListInner) {
        String pageList =pageListInner == null || pageListInner.isBlank() ? "" : """
                <nav epub:type="page-list" role="doc-pagelist" id="page-list" hidden="hidden">
                  <ol>
                %s  </ol>
                </nav>
                """.formatted(pageListInner);
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"%s>
                <head><meta charset="utf-8"/>%s<title>%s</title></head>
                <body>
                <nav epub:type="toc" role="doc-toc" id="toc"><h1>%s</h1>
                  <ol>
                %s  </ol>
                </nav>
                <nav epub:type="landmarks" hidden="hidden">
                  <ol>
                %s  </ol>
                </nav>
                %s</body>
                </html>
                """.formatted(lang == null ? "" : " lang=\"" + JxText.attr(lang) + "\" xml:lang=\"" + JxText.attr(lang) + "\"",
                        JxOrigin.META, JxText.text(title), JxText.text(title), tocInner, landmarks, pageList);
    }

    /** One entry of a table of contents: a heading level, its words, its target. */
    public record TocEntry(int level, String title, String href) {}

    /** {@code entries} (in reading order) nested by level: an entry holds the deeper ones that follow it. */
    private record TocNode(TocEntry entry, List<TocNode> kids) {}

    private static List<TocNode> nest(List<TocEntry> entries) {
        List<TocNode> top = new ArrayList<>();
        java.util.Deque<TocNode> open = new java.util.ArrayDeque<>();
        for (TocEntry e : entries) {
            while (!open.isEmpty() && open.peek().entry().level() >= e.level()) open.pop();
            TocNode n = new TocNode(e, new ArrayList<>());
            (open.isEmpty() ? top : open.peek().kids()).add(n);
            open.push(n);
        }
        return top;
    }

    /** {@code entries} as the nested {@code <li>} of a nav's {@code <ol>}. */
    public static String tocOl(List<TocEntry> entries) {
        var sb = new StringBuilder();
        tocOl(nest(entries), sb, "    ");
        return sb.toString();
    }

    private static void tocOl(List<TocNode> nodes, StringBuilder sb, String in) {
        for (TocNode n : nodes) {
            sb.append(in).append("<li><a href=\"").append(JxText.attr(n.entry().href())).append("\">").append(JxText.text(n.entry().title())).append("</a>");
            if (!n.kids().isEmpty()) {
                sb.append('\n').append(in).append("  <ol>\n");
                tocOl(n.kids(), sb, in + "    ");
                sb.append(in).append("  </ol>\n").append(in);
            }
            sb.append("</li>\n");
        }
    }

    /** {@code entries} as nested navPoints. */
    public static String ncxPoints(List<TocEntry> entries) {
        var ncx = new Ncx();
        ncxPoints(nest(entries), ncx);
        return ncx.inner();
    }

    private static void ncxPoints(List<TocNode> nodes, Ncx ncx) {
        for (TocNode n : nodes) { ncx.open(n.entry().title(), n.entry().href()); ncxPoints(n.kids(), ncx); ncx.close(); }
    }

    /** Heading label: its resolved text (refs, else denormalized), capped. */
    private static String label(OCDStructNode h, OCDIndex ix) {
        String s = ix.text(h);
        return s.length() > 120 ? s.substring(0, 120) + "\u2026" : s;
    }

    public static int firstPage(OCDStructNode s) {
        if (!s.refs().isEmpty()) return s.refs().get(0).page();
        for (OCDStructNode c : s.children()) { int p = firstPage(c); if (p >= 0) return p; }
        return -1;
    }

    // ── the document's contents, by page: a fixed-layout nav, its NCX and a PDF's bookmarks ─────────

    /** One entry of the contents of a paged document: its depth (1 = top), its words, the 0-based page it
     *  opens and the top of its target in page space ({@code NaN} when it names none). */
    public record PageEntry(int level, String title, int page, double y) {}

    /**
     * The contents of a paged document, in order: the source's own BOOKMARKS when it has them — their
     * titles as the author wrote them, their nesting, each to the page it opens — else the headings of the
     * default structure, nested as the tree nests them.
     *
     * <p>A bookmark is the author's word for its section: a heading recovered from the page is our reading
     * of it, and the two differ («&nbsp;Copyright&nbsp;» over a page that opens on a sentence, a chapter
     * number on one line and its name on the next). The structure keeps the reading; the contents keep the
     * word. A bookmark with no destination opens its first descendant's page; one whose whole branch leads
     * nowhere is left out, its children raised to its level.
     */
    public static List<PageEntry> contents(OCDDocument doc) {
        List<PageEntry> out = new ArrayList<>();
        if (!doc.outline().isEmpty()) for (OCDOutline o : doc.outline()) bookmark(o, 1, doc.pageCount(), out);
        else if (doc.structure() != null) headings(doc.structure(), 1, OCDIndex.of(doc), out);
        return out;
    }

    private static void bookmark(OCDOutline o, int level, int pages, List<PageEntry> out) {
        OCDOutline to = target(o);
        boolean shown = to != null && to.pageIndex() < pages;
        if (shown) {
            String title = JxText.collapse(o.title());
            out.add(new PageEntry(level, title.isEmpty() ? "Page " + (to.pageIndex() + 1) : title, to.pageIndex(), to.y()));
        }
        for (OCDOutline c : o.children()) bookmark(c, shown ? level + 1 : level, pages, out);
    }

    /** The bookmark that says where {@code o} leads: itself, else its first descendant with a destination. */
    private static OCDOutline target(OCDOutline o) {
        if (o.hasDestination()) return o;
        for (OCDOutline c : o.children()) { OCDOutline t = target(c); if (t != null) return t; }
        return null;
    }

    private static void headings(OCDStructNode node, int level, OCDIndex ix, List<PageEntry> out) {
        for (OCDStructNode c : node.children()) {
            if (c.type() == OCDStructNode.Type.HEADING) {
                boolean says = !ix.text(c).isEmpty() && firstPage(c) >= 0;      // a heading of no words, or nowhere, is no entry: what it holds comes up
                if (says) out.add(new PageEntry(level, label(c, ix), firstPage(c), Double.NaN));
                headings(c, says ? level + 1 : level, ix, out);
            } else headings(c, level, ix, out);
        }
    }

    /**
     * {@code entries} with every page reachable: a page no entry opens gets a «&nbsp;Page N&nbsp;» entry,
     * nested under the last entry before it: every page one tap away in a reader that navigates by its
     * table of contents, the contents' shape kept. The fixed-layout EPUB's default
     * ({@code ConvertOptions.NAV_PER_PAGE}): a projection choice, never a fact about the document.
     */
    public static List<PageEntry> everyPage(List<PageEntry> entries, int pages) {
        java.util.Set<Integer> opened = new java.util.HashSet<>();
        for (PageEntry e : entries) opened.add(e.page());
        List<PageEntry> out = new ArrayList<>();
        int next = 0, under = 0;                          // the first page not yet listed; the last entry's level
        for (PageEntry e : entries) {
            for (; next < e.page(); next++) if (!opened.contains(next)) out.add(filler(next, under));
            next = Math.max(next, e.page() + 1);
            out.add(e);
            under = e.level();
        }
        for (; next < pages; next++) if (!opened.contains(next)) out.add(filler(next, under));
        return out;
    }

    private static PageEntry filler(int page, int under) {
        return new PageEntry(under + 1, "Page " + (page + 1), page, Double.NaN);
    }

    // ── NCX (EPUB2 compatibility) ───────────────────────────────────────────────
    public static String ncx(String uid, String title, String navPointsInner) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                <head><meta name="dtb:uid" content="%s"/></head>
                <docTitle><text>%s</text></docTitle>
                <navMap>
                %s</navMap>
                </ncx>
                """.formatted(JxText.attr(uid), JxText.text(title), navPointsInner);
    }

    /** Sequential NCX builder. The NCX spec requires navPoints that reference the SAME
     *  target to carry the SAME playOrder (epubcheck RSC-005) — several headings on one
     *  fixed-layout page all point at that page's xhtml. So ids stay unique (np-N) while
     *  playOrder is first-seen per target href: the one numbering authority. */
    public static final class Ncx {
        private final StringBuilder sb = new StringBuilder();
        private final java.util.Map<String, Integer> orderOf = new java.util.LinkedHashMap<>();
        private int n = 0;
        public Ncx add(String label, String href) { return open(label, href).close(); }

        /** A navPoint left open: the points added until {@link #close} nest inside it. */
        public Ncx open(String label, String href) {
            int po = orderOf.computeIfAbsent(href, h -> orderOf.size() + 1);
            sb.append("    <navPoint id=\"np-").append(++n).append("\" playOrder=\"").append(po).append("\">")
              .append("<navLabel><text>").append(JxText.text(label)).append("</text></navLabel>")
              .append("<content src=\"").append(href).append("\"/>\n");
            return this;
        }

        public Ncx close() { sb.append("    </navPoint>\n"); return this; }
        public String inner() { return sb.toString(); }
    }

    // ── the fixed-layout package, shared by the presentation EPUB and the OCD-EPUB ──────────────────

    /** The table of contents of a fixed-layout book — its nav and its NCX alike: {@link #contents}, every
     *  page added with {@code perPage} or when the document names no contents at all. */
    public static List<TocEntry> fixedToc(OCDDocument doc, boolean perPage) {
        List<PageEntry> c = contents(doc);
        if (perPage || c.isEmpty()) c = everyPage(c, doc.pageCount());
        List<TocEntry> toc = new ArrayList<>();
        for (PageEntry e : c) toc.add(new TocEntry(e.level(), e.title(), OCDVocab.pageHref(e.page() + 1)));
        return toc;
    }

    /** The fixed-layout {@code nav.xhtml}: {@code toc} and the page-list. */
    public static String fixedNav(OCDDocument doc, List<TocEntry> toc) {
        return navDoc(title(doc), tocOl(toc), OCDVocab.pageHref(1), pageList(doc, false));
    }

    /**
     * The ACCESSIBLE fixed-layout {@code nav.xhtml} (the presentation EPUB, {@code write.EpubWriter}): {@code toc},
     * the landmarks — cover, the table of contents, where the body starts — and a page-list that leads to each
     * page's page break ({@code #page-N}). It names its language, and it is a spine item ({@link Access}): the
     * landmarks lead into it.
     *
     * @param doc the document
     * @param toc its table of contents
     * @return the navigation document
     */
    public static String accessibleNav(OCDDocument doc, List<TocEntry> toc) {
        String start = OCDVocab.pageHref(1);
        return nav(title(doc), lang(doc), tocOl(toc), """
                    <li><a epub:type="cover" href="%s">Cover</a></li>
                    <li><a epub:type="toc" href="nav.xhtml#toc">Table of Contents</a></li>
                    <li><a epub:type="bodymatter" href="%s">Start of Content</a></li>
                """.formatted(start, start), pageList(doc, true));
    }

    private static String pageList(OCDDocument doc, boolean breaks) {
        var plist = new StringBuilder();
        for (int i = 1; i <= doc.pageCount(); i++)
            plist.append("    <li><a href=\"").append(OCDVocab.pageHref(i)).append(breaks ? "#page-" + i : "").append("\">").append(i).append("</a></li>\n");
        return plist.toString();
    }

    /** The fixed-layout {@code toc.ncx}: the same {@code toc}, nested as the nav nests it. */
    public static String fixedNcx(OCDDocument doc, String uid, List<TocEntry> toc) {
        return ncx(uid, title(doc), ncxPoints(toc));
    }

    /** The fixed-layout {@code content.opf}. Both flavours declare nav, ncx, the cover, every image and every
     *  page; each adds its own items at three places — {@code head} after the ncx, {@code resources} after
     *  the images, {@code tail} after the pages. {@code modified} as for {@link #packageOpf}. */
    public static String fixedOpf(OCDDocument doc, String uid, String head, String resources, String tail, String modified) {
        return fixedOpf(doc, uid, head, resources, tail, modified, null);
    }

    /** What an ACCESSIBLE fixed-layout package declares beyond the replica's: its accessibility metadata
     *  ({@link #fixedAccessibility}) and the 0-based pages that hold MathML; its nav is then a spine item, reflowable,
     *  out of the linear reading order (the landmarks lead into it).
     *
     * @param meta      the accessibility {@code <meta>} lines
     * @param mathPages the pages holding MathML
     */
    public record Access(String meta, java.util.Set<Integer> mathPages) {}

    /** {@link #fixedOpf(OCDDocument, String, String, String, String, String)} for an accessible book: {@code access}
     *  non-null (else the replica's package, unchanged).
     *
     * @param doc       the document
     * @param uid       its identifier
     * @param head      items after the ncx
     * @param resources items after the images
     * @param tail      items after the pages
     * @param modified  {@code dcterms:modified}, or null for now
     * @param access    what an accessible book declares, or null
     * @return the {@code content.opf}
     */
    public static String fixedOpf(OCDDocument doc, String uid, String head, String resources, String tail, String modified, Access access) {
        return fixedOpf(doc, uid, head, resources, tail, modified, access, "");
    }

    /** The same, with what the book tells a reading app: {@code facts}, its {@code jexter:*} {@code <meta>} lines ({@link #fact}). */
    public static String fixedOpf(OCDDocument doc, String uid, String head, String resources, String tail, String modified, Access access, String facts) {
        var manifest = new StringBuilder();
        var spine = new StringBuilder();
        item(manifest, "nav", "nav.xhtml", "application/xhtml+xml", "nav");
        item(manifest, "ncx", "toc.ncx", "application/x-dtbncx+xml", null);
        manifest.append(head);
        boolean cover = doc.pageCount() > 0;
        if (cover) item(manifest, "cover-image", COVER_HREF, COVER_MEDIA, "cover-image");
        for (String name : doc.images().keySet()) {
            String n = JxName.safe(name);
            item(manifest, "img-" + n, "images/" + n, mediaType(n), null);
        }
        manifest.append(resources);
        for (int i = 1; i <= doc.pageCount(); i++) {
            boolean math = access != null && access.mathPages().contains(i - 1);
            item(manifest, "page-" + i, OCDVocab.pageHref(i), "application/xhtml+xml", math ? "svg mathml" : "svg");
            spine.append("    <itemref idref=\"page-").append(i).append("\"/>\n");
        }
        if (access != null) spine.append("    <itemref idref=\"nav\" linear=\"no\" properties=\"rendition:layout-reflowable\"/>\n");
        manifest.append(tail);
        String metaExtra = (cover ? "<meta name=\"cover\" content=\"cover-image\"/>\n" : "")
                + dublinCore(doc.meta()) + (access != null ? access.meta() : accessibilityMeta(doc, true)) + facts;
        return packageOpf(uid, title(doc), lang(doc), metaExtra, manifest.toString(), spine.toString(), true, modified, access != null);
    }

    /** One manifest {@code <item>}; {@code properties} null when it has none. */
    public static void item(StringBuilder manifest, String id, String href, String mediaType, String properties) {
        manifest.append("    <item id=\"").append(id).append("\" href=\"").append(JxText.attr(href))
                .append("\" media-type=\"").append(mediaType).append('"');
        if (properties != null) manifest.append(" properties=\"").append(properties).append('"');
        manifest.append("/>\n");
    }

    // ── package skeleton ────────────────────────────────────────────────────────
    /** The {@code content.opf}. {@code prePaginated} adds the fixed-layout {@code rendition:*}
     *  metadata; reflowable packages omit it. {@code metaExtra} carries cover-meta + Dublin Core +
     *  accessibility. */
    public static String packageOpf(String uid, String title, String lang, String metaExtra,
                             String manifest, String spine, boolean prePaginated) {
        return packageOpf(uid, title, lang, metaExtra, manifest, spine, prePaginated, null);
    }

    /** {@code modified} null → now (delivery exports); the OCD-EPUB passes a deterministic value
     *  so identical models serialize to identical bytes (writer idempotence — the identity gate). */
    public static String packageOpf(String uid, String title, String lang, String metaExtra,
                             String manifest, String spine, boolean prePaginated, String modifiedOpt) {
        return packageOpf(uid, title, lang, metaExtra, manifest, spine, prePaginated, modifiedOpt, false);
    }

    /** {@code xmlLang}: the package names its language on its root too ({@code xml:lang}), the language of its
     *  metadata's text — what an accessibility checker asks of an accessible book (Ace's epub-lang). */
    private static String packageOpf(String uid, String title, String lang, String metaExtra,
                             String manifest, String spine, boolean prePaginated, String modifiedOpt, boolean xmlLang) {
        String modified = modifiedOpt != null ? modifiedOpt
                : Instant.ofEpochMilli(JxClock.millis()).truncatedTo(ChronoUnit.SECONDS).toString();
        String rendition = prePaginated ? """
                <meta property="rendition:layout">pre-paginated</meta>
                <meta property="rendition:orientation">auto</meta>
                <meta property="rendition:spread">auto</meta>
                """ : "";
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="pub-id"%s \
                prefix="rendition: http://www.idpf.org/vocab/rendition/#%s">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:identifier id="pub-id">%s</dc:identifier>
                <dc:title>%s</dc:title>
                <dc:language>%s</dc:language>
                <meta property="dcterms:modified">%s</meta>
                %s%s</metadata>
                <manifest>
                %s</manifest>
                <spine toc="ncx">
                %s</spine>
                </package>
                """.formatted(xmlLang ? " xml:lang=\"" + JxText.attr(lang) + "\"" : "", (prePaginated ? "" : " " + IBOOKS) + (metaExtra.contains(" property=\"jexter:") ? " " + JEXTER : ""), JxText.text(uid), JxText.text(title), JxText.text(lang), modified, rendition, metaExtra + JxOrigin.CONTRIBUTOR + JxOrigin.META + "\n", manifest, spine);
    }

    // ── metadata (Dublin Core + accessibility) ──────────────────────────────────
    /** THE identifier authority for every EPUB flavor: an explicit {@code identifier} in the model's
     *  metadata wins; otherwise a name-based UUID derived from the document id — which the importer
     *  content-addresses — so the same source always yields the same {@code dc:identifier}. */
    public static String uniqueId(OCDDocument doc) {
        String id = doc.meta().custom().get("identifier");
        if (id != null && !id.isBlank()) return id.trim();
        byte[] seed = ("jexter:" + doc.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return "urn:uuid:" + UUID.nameUUIDFromBytes(seed);
    }

    /** Deterministic dcterms:modified for the working format: the model's own dates, else a fixed
     *  sentinel — never the wall clock. */
    public static String deterministicModified(OCDDocument doc) {
        String m = doc.meta().modified();
        if (m == null || m.isBlank()) m = doc.meta().created();
        Instant at = JxClock.instant(m);
        return at != null ? at.truncatedTo(ChronoUnit.SECONDS).toString() : "2000-01-01T00:00:00Z";
    }

    public static String dublinCore(OCDMeta m) {
        var sb = new StringBuilder();
        int i = 1;
        for (String a : m.authors()) {
            String id = "creator-" + i++;
            sb.append("<dc:creator id=\"").append(id).append("\">").append(JxText.text(a)).append("</dc:creator>\n");
            sb.append("<meta refines=\"#").append(id).append("\" property=\"role\" scheme=\"marc:relators\">aut</meta>\n");
        }
        if (!m.subject().isBlank())  sb.append("<dc:description>").append(JxText.text(m.subject())).append("</dc:description>\n");
        for (String k : m.keywords()) sb.append("<dc:subject>").append(JxText.text(k)).append("</dc:subject>\n");
        if (JxClock.instant(m.created()) != null) sb.append("<dc:date>").append(JxText.text(m.created())).append("</dc:date>\n");
        String publisher = m.custom().get("publisher");
        if (publisher != null && !publisher.isBlank())
            sb.append("<dc:publisher>").append(JxText.text(publisher)).append("</dc:publisher>\n");
        String rights = m.custom().get("rights");
        if (rights != null && !rights.isBlank())
            sb.append("<dc:rights>").append(JxText.text(rights)).append("</dc:rights>\n");
        if (!m.producer().isBlank()) {
            sb.append("<dc:contributor id=\"bkp\">").append(JxText.text(m.producer())).append("</dc:contributor>\n");
            sb.append("<meta refines=\"#bkp\" property=\"role\" scheme=\"marc:relators\">bkp</meta>\n");
        }
        return sb.toString();
    }

    /** EPUB Accessibility 1.1 / schema.org discovery metadata of a REPLICA without a text layer: each page its picture, with the
     *  text the picture holds. What it claims is what the pages hold: no heading, no text alternative and no page break is written
     *  in them; the text suffices only when every page has some and none shows a picture. {@code pageList}: whether the
     *  navigation exposes a page-list. */
    public static String accessibilityMeta(OCDDocument doc, boolean pageList) {
        long said = doc.pages().stream().filter(p -> p.texts().anyMatch(t -> !t.text().isBlank())).count();
        boolean pictures = !doc.images().isEmpty() || hasFigure(doc.structure());
        var sb = new StringBuilder();
        java.util.function.BiConsumer<String, String> meta = (k, v) -> sb.append("<meta property=\"").append(k).append("\">").append(v).append("</meta>\n");
        if (said > 0) meta.accept("schema:accessMode", "textual");
        if (pictures || said < doc.pageCount()) meta.accept("schema:accessMode", "visual");
        if (said == doc.pageCount() && !pictures) meta.accept("schema:accessModeSufficient", "textual");
        else meta.accept("schema:accessModeSufficient", said > 0 ? "textual,visual" : "visual");
        meta.accept("schema:accessibilityFeature", "tableOfContents");
        if (pageList) meta.accept("schema:accessibilityFeature", "pageNavigation");
        meta.accept("schema:accessibilityHazard", "none");
        meta.accept("schema:accessibilitySummary", "A fixed-layout replica of its source: each page is the picture of the source's page"
                + (said == doc.pageCount() ? ", its text real text" : said > 0 ? "; some pages hold no text" : " and holds no text")
                + ". A table of contents" + (pageList ? " and a page list lead" : " leads") + " to its pages."
                + (pictures ? " Its pictures have no text alternative." : ""));
        return sb.toString();
    }

    /** Apple's vocabulary: a reflowable book that embeds fonts says so ({@code ibooks:specified-fonts}), or Books
     *  sets it in its own. Declared on every reflowable package. */
    public static final String IBOOKS = "ibooks: http://vocabulary.itunes.apple.com/rdf/ibooks/vocabulary-extensions-1.0/";

    /** The vocabulary a book uses to tell a reading app what it would have to guess, declared by the packages that use it:
     *  {@code jexter:words}, the words of a chapter, and {@code jexter:size}, the width and height of the pages. */
    public static final String JEXTER = "jexter: https://jexter.ch/vocab/";

    /** One fact of the vocabulary ({@link #JEXTER}) as a {@code <meta>} line.
     *  @param item  the manifest item it is about; {@code null} for the book
     *  @param name  its name in the vocabulary
     *  @param value its value
     *  @return the line */
    public static String fact(String item, String name, Object value) {
        return "<meta" + (item == null ? "" : " refines=\"#" + item + "\"") + " property=\"jexter:" + name + "\">" + value + "</meta>\n";
    }

    /**
     * EPUB Accessibility 1.1 discovery metadata of the REFLOWABLE book (the fixed-layout flavours keep
     * {@link #accessibilityMeta}). What it claims is what the writer made: text in reading order under its headings
     * and table of contents, the source's pages marked and listed (their source named, {@code pageBreakSource}),
     * a stylesheet that leaves size, measure and colours to the reader; a picture's text alternative only when every
     * picture has one. No {@code dcterms:conformsTo}: WCAG conformance is a judgement on the content — every
     * picture described, the headings right — that a conversion cannot make for its source.
     *
     * @param figures    the book shows pictures
     * @param described  every picture has a text alternative
     * @param pageList   its navigation carries a page-list
     * @param math       it holds MathML
     * @param pageSource what its page numbers are the pages of: an ISBN, else the source document's title and id
     * @return the {@code <meta>} lines
     */
    public static String reflowAccessibility(boolean figures, boolean described, boolean pageList, boolean math, String pageSource) {
        var sb = new StringBuilder();
        java.util.function.BiConsumer<String, String> meta = (k, v) -> sb.append("<meta property=\"").append(k).append("\">").append(JxText.text(v)).append("</meta>\n");
        meta.accept("schema:accessMode", "textual");
        if (figures) meta.accept("schema:accessMode", "visual");
        if (!figures || described) meta.accept("schema:accessModeSufficient", "textual");
        if (figures) meta.accept("schema:accessModeSufficient", "textual,visual");
        for (String f : List.of("structuralNavigation", "tableOfContents", "readingOrder", "displayTransformability")) meta.accept("schema:accessibilityFeature", f);
        if (pageList) { meta.accept("schema:accessibilityFeature", "pageNavigation"); meta.accept("schema:accessibilityFeature", "pageBreakMarkers"); }
        if (figures && described) meta.accept("schema:accessibilityFeature", "alternativeText");
        if (math) meta.accept("schema:accessibilityFeature", "MathML");
        meta.accept("schema:accessibilityHazard", "none");
        meta.accept("schema:accessibilitySummary", "A reflowable book in the reading order of its source, navigable by its headings and its "
                + "table of contents" + (pageList ? ", each page of the source marked and listed" : "") + "; its type size, margins and "
                + "colours are the reader's." + (figures ? described ? " Every picture has a text alternative." : " Some pictures have no text alternative." : ""));
        if (pageList) meta.accept("pageBreakSource", pageSource);
        return sb.toString();
    }

    /**
     * EPUB Accessibility discovery metadata of the ACCESSIBLE fixed-layout book ({@code write.EpubWriter}): each page
     * a picture of the source's page with its text laid over it in reading order, under its headings. What it claims
     * is what the writer made: both access modes, the text sufficient only when every figure has a text alternative;
     * navigation by structure, contents, page list and page breaks, a reading order; MathML only when written. The
     * summary says what a fixed layout cannot offer: its text is not resized or reflowed. Conformance is claimed at
     * WCAG Level A at most, and only when every figure is described — never AA, which a fixed layout fails (1.4.4
     * resize text, 1.4.12 text spacing) — and never certified: no {@code certifiedBy}.
     *
     * @param figures    figures shown as images
     * @param described  of those, the ones with a text alternative
     * @param whole      every page's words are in its layer; else the text alone is claimed sufficient of nothing
     * @param headings   the text layer has headings
     * @param math       the text layer holds MathML
     * @param pageSource what its page numbers are the pages of ({@link #pageBreakSource})
     * @return the {@code <meta>} lines
     */
    public static String fixedAccessibility(int figures, int described, boolean whole, boolean headings, boolean math, String pageSource) {
        boolean all = whole && described == figures;
        var sb = new StringBuilder();
        java.util.function.BiConsumer<String, String> meta = (k, v) -> sb.append("<meta property=\"").append(k).append("\">").append(JxText.text(v)).append("</meta>\n");
        if (all) meta.accept("dcterms:conformsTo", "EPUB Accessibility 1.2 - WCAG 2.2 Level A");
        meta.accept("schema:accessMode", "textual");
        meta.accept("schema:accessMode", "visual");
        if (all) meta.accept("schema:accessModeSufficient", "textual");
        meta.accept("schema:accessModeSufficient", "textual,visual");
        if (headings) meta.accept("schema:accessibilityFeature", "structuralNavigation");
        for (String f : List.of("tableOfContents", "readingOrder", "pageNavigation", "pageBreakMarkers")) meta.accept("schema:accessibilityFeature", f);
        if (figures > 0 && all) meta.accept("schema:accessibilityFeature", "alternativeText");
        if (math) meta.accept("schema:accessibilityFeature", "MathML");
        meta.accept("schema:accessibilityHazard", "none");
        meta.accept("schema:accessibilitySummary", "A fixed-layout replica of its source: each page is the picture of the "
                + "source's page, with the page's text laid over it in reading order" + (headings ? ", under its headings" : "")
                + (whole ? ", selectable and read aloud" : "; some pages show words it does not hold") + "; a table of contents and a page list lead to every page. As in print, the "
                + "text cannot be resized or reflowed, nor its spacing or colours changed."
                + (figures == 0 ? "" : described == figures ? " Every figure has a text alternative." : " Some figures have no text alternative."));
        meta.accept("pageBreakSource", pageSource);
        return sb.toString();
    }

    /** What a book's page numbers are the pages of: its ISBN when its identifier is one, else the source document —
     *  its title and its content-addressed id.
     *
     * @param doc the document
     * @param uid the book's identifier ({@link #uniqueId})
     * @return the {@code pageBreakSource} value
     */
    public static String pageBreakSource(OCDDocument doc, String uid) {
        return uid.startsWith("urn:isbn:") ? uid : title(doc) + ", PDF " + doc.id();
    }

    private static boolean hasFigure(OCDStructNode s) {
        return s != null && (s.type() == OCDStructNode.Type.FIGURE || s.children().stream().anyMatch(EpubPackage::hasFigure));
    }

    // ── small helpers ────────────────────────────────────────────────────────────
    public static String title(OCDDocument doc) {
        String t = doc.meta().title();
        return !t.isBlank() ? t : (doc.id() != null ? doc.id() : "OCDDocument");
    }
    public static String lang(OCDDocument doc) {
        String l = doc.meta().language();
        return !l.isBlank() ? l : "und";
    }
    /** THE media type of a member, by its name: images, audio and video, the model's data members — and the
     *  octet-stream fallback for anything else, which is legal and honest (a passenger the model does not own
     *  is better declared as a blob than left undeclared for epubcheck to refuse). */
    public static String mediaType(String path) {
        String n = path.toLowerCase(Locale.ROOT);
        int dot = n.lastIndexOf('.');
        return switch (dot < 0 ? "" : n.substring(dot + 1)) {
            case "png"         -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif"         -> "image/gif";
            case "webp"        -> "image/webp";
            case "svg"         -> "image/svg+xml";
            case "mp4", "m4v"  -> "video/mp4";
            case "webm"        -> "video/webm";
            case "mp3"         -> "audio/mpeg";
            case "m4a"         -> "audio/mp4";
            case "ogg", "oga"  -> "audio/ogg";
            case "wav"         -> "audio/wav";
            case "json"        -> "application/json";
            case "xml"         -> "application/xml";
            case "txt"         -> "text/plain";
            case "css"         -> "text/css";
            case "otf"         -> "font/otf";
            case "ttf"         -> "font/ttf";
            case "icc"         -> "application/vnd.iccprofile";
            default            -> "application/octet-stream";
        };
    }

    /** Every image resource, written under {@code OEBPS/images/}. Both flavours carry the same bytes
     *  under the same names — this was one method in each writer, character for character. */
    public static void images(JxZip zip, OCDDocument doc) throws IOException {
        for (var e : doc.images().entrySet())
            zip.deflated(OPF + "images/" + JxName.safe(e.getKey()), e.getValue());
    }
}
