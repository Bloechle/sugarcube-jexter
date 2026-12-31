package sugarcube.jexter.write;

import sugarcube.jexter.ocd.io.EpubPackage;
import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxOrigin;
import sugarcube.jexter.core.JxText;
import sugarcube.jexter.core.JxZip;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDIndex;
import sugarcube.jexter.ocd.model.OCDStructNode;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static sugarcube.jexter.ocd.io.EpubPackage.OPF;
import static sugarcube.jexter.core.JxName.safe;
import static sugarcube.jexter.core.JxText.attr;
import static sugarcube.jexter.core.JxText.text;

/**
 * Writes a {@link OCDDocument} as a <b>reflowable EPUB3</b> — the content-first counterpart of the
 * fixed-layout {@link EpubWriter}.
 *
 * <p>Where the replica reproduces page geometry (one SVG fac-simile per page), this projects the
 * <em>logical</em> structure: {@link HtmlWriter#chapters} walks the structure tree in reading order
 * and splits it at top-level headings into spine documents of semantic, reflowable HTML5 (headings,
 * paragraphs, lists, tables, figures, and {@code <video>}/{@code <audio>}). Text reflows to the
 * reader's screen and type size — the payoff of the analysis layer.
 *
 * <p>The OCF container, cover, metadata, navigation, NCX and package skeleton are shared with the
 * replica through {@link EpubPackage}; the package is declared <b>reflowable</b> (no
 * {@code rendition:layout}). Images and media are packaged as {@code media/*} resources (not data
 * URIs). Its look ({@link Look}: the option {@code look}) is one stylesheet over the book's measured
 * {@link BookIdentity}; the fonts that look reads in are embedded under {@code fonts/}, cut down to the book's
 * characters — the reader's own typography still wins wherever the reading system offers it.
 *
 * @see EpubWriter fixed-layout, pixel-faithful counterpart
 */
public final class ReflowEpubWriter {

    private ReflowEpubWriter() {}

    /** Uniform projection: the pictures as {@link Pictures#of} says, the look as {@link ConvertOptions#LOOK} does. */
    public static void write(OCDDocument doc, OutputStream out, ConvertOptions opt) throws IOException {
        Look look = Look.of(opt.get(ConvertOptions.LOOK));
        String uid = EpubPackage.uniqueId(doc);
        BookIdentity id = BookIdentity.of(doc, OCDIndex.of(doc));
        try (JxZip zip = new JxZip(out)) {
            zip.mimetype(EpubPackage.MIME);                      // STORED, first
            EpubPackage.container(zip);                          // META-INF/container.xml
            boolean hasCover = EpubPackage.cover(zip, doc);      // OEBPS/images/cover.jpg

            // content: chapters with images/media externalized as media/* resources
            var assetData = new LinkedHashMap<String, byte[]>();  // href -> bytes
            var assetMime = new LinkedHashMap<String, String>();  // href -> media-type
            HtmlWriter.Assets sink = (name, data, mime) -> {
                String href = "media/" + name;
                assetData.putIfAbsent(href, data);
                assetMime.putIfAbsent(href, mime);
                return href;
            };
            List<HtmlWriter.Chapter> chapters = HtmlWriter.chapters(doc, sink, Pictures.of(opt), id);
            if (chapters.isEmpty())
                chapters = List.of(new HtmlWriter.Chapter("chapter-1", "Content",
                        "<p>(No extractable text content.)</p>\n"));
            chapters = linked(chapters);
            StringBuilder book = new StringBuilder();
            for (HtmlWriter.Chapter c : chapters) book.append(c.html());

            List<Look.Font> fonts = look.fonts(id, book.toString());   // the faces it reads in, cut down to its characters
            var chars = Look.chars(book.toString());
            for (Look.Font f : fonts) {
                zip.deflated(OPF + f.href(), f.subset(chars));
                assetMime.put(f.href(), EpubPackage.mediaType(f.href()));
            }
            zip.deflated(OPF + "style.css", Look.css(id, fonts));
            for (var e : assetData.entrySet()) zip.deflated(OPF + e.getKey(), e.getValue());
            String root = " lang=\"" + attr(EpubPackage.lang(doc)) + "\" xml:lang=\"" + attr(EpubPackage.lang(doc)) + "\"" + look.attributes(id);
            for (HtmlWriter.Chapter c : chapters) zip.deflated(OPF + c.id() + ".xhtml", chapterXhtml(c, root));

            nav(zip, doc, chapters);
            ncx(zip, doc, uid, chapters);
            opf(zip, doc, uid, chapters, assetMime, hasCover, !fonts.isEmpty(), book.toString());
        }
    }

    /** A link to a page of the source leads to its mark, in the chapter that holds it. */
    private static List<HtmlWriter.Chapter> linked(List<HtmlWriter.Chapter> chapters) {
        Map<String, String> home = new java.util.HashMap<>();
        for (HtmlWriter.Chapter c : chapters) for (int p : c.pages()) home.put(HtmlWriter.pageAnchor(p), c.id() + ".xhtml");
        List<HtmlWriter.Chapter> out = new ArrayList<>();
        for (HtmlWriter.Chapter c : chapters)
            out.add(new HtmlWriter.Chapter(c.id(), c.title(), PAGE_LINK.matcher(c.html()).replaceAll(m -> "href=\"" + home.getOrDefault(m.group(1), "") + "#" + m.group(1) + "\""), c.headings(), c.pages()));
        return out;
    }
    private static final java.util.regex.Pattern PAGE_LINK = java.util.regex.Pattern.compile("href=\"#(page-\\d+)\"");

    // ── chapter document ─────────────────────────────────────────────────────────

    /** A chapter: its root says the book's language and look ({@code root}), its body one {@code chapter} section. */
    private static String chapterXhtml(HtmlWriter.Chapter c, String root) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE html>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"%s>
                <head>
                <meta charset="utf-8"/>
                %s
                <title>%s</title>
                <link rel="stylesheet" type="text/css" href="style.css"/>
                </head>
                <body>
                <section epub:type="chapter" role="doc-chapter">
                %s</section>
                </body>
                </html>
                """.formatted(root, JxOrigin.META, text(c.title()), c.html());
    }

    // ── navigation ─────────────────────────────────────────────────────────────────

    private static void nav(JxZip zip, OCDDocument doc, List<HtmlWriter.Chapter> chapters) throws IOException {
        String start = chapters.get(0).id() + ".xhtml";
        zip.deflated(OPF + "nav.xhtml", EpubPackage.reflowNav(EpubPackage.title(doc), EpubPackage.tocOl(toc(chapters)), start, pageList(chapters)));
    }

    /** The page-list: every page of the source, in order, led to the mark where its text begins in the book
     *  ({@link HtmlWriter#pageAnchor}) — the PDF's page numbers kept, so a citation finds its page. */
    private static String pageList(List<HtmlWriter.Chapter> chapters) {
        var sb = new StringBuilder();
        for (HtmlWriter.Chapter c : chapters)
            for (int p : c.pages())
                sb.append("    <li><a href=\"").append(c.id()).append(".xhtml#").append(HtmlWriter.pageAnchor(p)).append("\">").append(p).append("</a></li>\n");
        return sb.toString();
    }

    private static boolean hasPages(List<HtmlWriter.Chapter> chapters) {
        for (HtmlWriter.Chapter c : chapters) if (!c.pages().isEmpty()) return true;
        return false;
    }

    private static void ncx(JxZip zip, OCDDocument doc, String uid, List<HtmlWriter.Chapter> chapters) throws IOException {
        zip.deflated(OPF + "toc.ncx", EpubPackage.ncx(uid, EpubPackage.title(doc), EpubPackage.ncxPoints(toc(chapters))));
    }

    /** EPUB 3: a document says when it holds MathML or an inline SVG (a formula drawn as the page draws it). */
    private static String properties(String html) {
        String p = (html.contains("<math ") ? " mathml" : "") + (html.contains("<svg ") ? " svg" : "");
        return p.isEmpty() ? "" : " properties=\"" + p.strip() + "\"";
    }

    /** The text a chapter shows: inline elements join their words, every other parts them; a formula's source and a drawing's name
     *  are not shown. */
    private static String shown(String html) {
        String s = UNSEEN.matcher(html).replaceAll(" ");
        s = INLINE.matcher(s).replaceAll("").replaceAll("<[^>]*>", " ");
        return ENTITY.matcher(s).replaceAll(m -> m.group(1) == null ? "&" : java.util.regex.Matcher.quoteReplacement(Character.toString(Integer.parseInt(m.group(1)))));
    }
    private static final java.util.regex.Pattern UNSEEN = java.util.regex.Pattern.compile("(?s)<(annotation|svg)\\b.*?</\\1>"),
            INLINE = java.util.regex.Pattern.compile("</?(?:a|em|strong|sup|sub|span|code|semantics|m[a-z]+)\\b[^>]*>"),
            ENTITY = java.util.regex.Pattern.compile("&(?:#(\\d+)|[a-z]+);");       // a named one stands for a sign, no letter

    /** The table of contents: every heading of the book at its level, reached by its anchor; a chapter with
     *  no heading is one entry at the top level, under its title. */
    private static List<EpubPackage.TocEntry> toc(List<HtmlWriter.Chapter> chapters) {
        int top = OCDStructNode.MAX_LEVEL;
        for (HtmlWriter.Chapter c : chapters) for (HtmlWriter.Heading h : c.headings()) top = Math.min(top, h.level());
        List<EpubPackage.TocEntry> out = new ArrayList<>();
        for (HtmlWriter.Chapter c : chapters) {
            String file = c.id() + ".xhtml";
            if (c.headings().isEmpty()) out.add(new EpubPackage.TocEntry(top, c.title(), file));
            for (HtmlWriter.Heading h : c.headings()) out.add(new EpubPackage.TocEntry(h.level(), h.title(), file + "#" + h.anchor()));
        }
        return out;
    }

    /** What the book offers a reader who cannot see it ({@link EpubPackage#reflowAccessibility}): pictures are the
     *  {@code <img>} it shows, described when each has words in its {@code alt}; its page numbers are those of the
     *  ISBN it was given, else of the source document. */
    private static String accessibility(OCDDocument doc, String uid, boolean pageList, String book) {
        var img = java.util.regex.Pattern.compile("<img [^>]*?alt=\"([^\"]*)\"").matcher(book);
        boolean figures = false, described = true;
        while (img.find()) { figures = true; if (img.group(1).isBlank()) described = false; }
        String source = uid.startsWith("urn:isbn:") ? uid : EpubPackage.title(doc) + ", PDF " + doc.id();
        return EpubPackage.reflowAccessibility(figures, described, pageList, book.contains("<math "), source);
    }

    // ── package: manifest + spine (reflowable) ───────────────────────────────────

    private static void opf(JxZip zip, OCDDocument doc, String uid, List<HtmlWriter.Chapter> chapters,
                            Map<String, String> assetMime, boolean hasCover, boolean fonts, String book) throws IOException {
        var manifest = new StringBuilder();
        var spine = new StringBuilder();
        manifest.append("    <item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>\n");
        manifest.append("    <item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/>\n");
        manifest.append("    <item id=\"css\" href=\"style.css\" media-type=\"text/css\"/>\n");
        if (hasCover)
            manifest.append("    <item id=\"cover-image\" href=\"").append(EpubPackage.COVER_HREF)
                    .append("\" media-type=\"").append(EpubPackage.COVER_MEDIA).append("\" properties=\"cover-image\"/>\n");
        int a = 1;
        for (var e : assetMime.entrySet())
            manifest.append("    <item id=\"asset-").append(a++).append("\" href=\"").append(e.getKey())
                    .append("\" media-type=\"").append(e.getValue()).append("\"/>\n");
        var facts = new StringBuilder();                          // the words of each chapter: a reading app weighs it by its length
        for (HtmlWriter.Chapter c : chapters) {
            facts.append(EpubPackage.fact(safe(c.id()), "words", JxText.words(shown(c.html()))));
            manifest.append("    <item id=\"").append(safe(c.id())).append("\" href=\"").append(c.id())
                    .append(".xhtml\" media-type=\"application/xhtml+xml\"")
                    .append(properties(c.html())).append("/>\n");
            spine.append("    <itemref idref=\"").append(safe(c.id())).append("\"/>\n");
        }
        spine.append("    <itemref idref=\"nav\" linear=\"no\"/>\n");   // the landmarks lead to its contents: a spine item, out of the reading order, last
        String coverMeta = hasCover ? "<meta name=\"cover\" content=\"cover-image\"/>\n" : "";
        String metaExtra = coverMeta + EpubPackage.dublinCore(doc.meta()) + accessibility(doc, uid, hasPages(chapters), book)
                + (fonts ? "<meta property=\"ibooks:specified-fonts\">true</meta>\n" : "") + facts;
        String opf = EpubPackage.packageOpf(uid, EpubPackage.title(doc), EpubPackage.lang(doc),
                metaExtra, manifest.toString(), spine.toString(), false);   // reflowable
        zip.deflated(OPF + "content.opf", opf);
    }
}
