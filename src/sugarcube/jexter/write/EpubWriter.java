package sugarcube.jexter.write;

import sugarcube.jexter.ocd.io.EpubPackage;
import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.core.JxOrigin;
import sugarcube.jexter.core.JxParallel;
import sugarcube.jexter.core.JxText;
import sugarcube.jexter.core.JxZip;
import sugarcube.jexter.ocd.io.OCDVocab;
import sugarcube.jexter.font.JxFont;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDPage;

import java.io.IOException;
import java.io.OutputStream;

import static sugarcube.jexter.ocd.io.EpubPackage.OPF;
import static sugarcube.jexter.core.JxNum.fmt;
import static sugarcube.jexter.core.JxName.safe;

/**
 * Writes a {@link OCDDocument} as a clean, normalized <b>EPUB3 fixed-layout replica</b>: each page its picture
 * alone by default; with {@link ConvertOptions#TEXT_LAYER} an ACCESSIBLE one, as below.
 *
 * <p>The container is a valid EPUB (opens in e-readers) carrying:
 * <ul>
 *   <li><b>physical</b> — {@code pages/*.xhtml} (fixed-layout): by default the page's inline SVG, its text the
 *       picture's own; with the option, each page its facsimile, the inline SVG of
 *       {@link SvgWriter#facsimile} hidden from assistive technology, under its {@link TextLayer} — the page's words as
 *       semantic HTML in reading order, line by line over the glyphs; embedded {@code fonts/*.otf} via
 *       {@code @font-face}, {@code images/};</li>
 *   <li><b>logical</b> — {@code nav.xhtml} and {@code toc.ncx}: the source's bookmarks as written, else its headings
 *       ({@link EpubPackage#contents}), the landmarks, and a page-list to each page's page break; the package's
 *       accessibility metadata ({@link EpubPackage#fixedAccessibility}).</li>
 * </ul>
 *
 * <p>The EPUB is purely a delivery <em>projection</em> for e-readers — it carries no model-relecture
 * sidecar. <b>OCD is the vector pivot</b>: anything needed to reconstruct the model lives in the
 * OCD-EPUB members, never duplicated here.
 *
 * <p>The OCF container, cover, metadata, navigation, NCX and package skeleton are shared with the
 * reflowable export through {@link EpubPackage}; only the SVG page content, the data sidecar and
 * the pre-paginated manifest/spine are specific here. Rendering reuses the audited
 * {@link SvgWriter} (page SVG) and {@link JxFont} (OTF compiler).
 *
 * @see ReflowEpubWriter reflowable, content-first counterpart driven by the logical structure
 */
public final class EpubWriter {

    private EpubWriter() {}

    public static void write(OCDDocument doc, OutputStream out, ConvertOptions opt) throws IOException {
        boolean annotations = Boolean.TRUE.equals(opt.get(ConvertOptions.RENDER_ANNOTATIONS));
        String uid = EpubPackage.uniqueId(doc);
        try (JxZip zip = new JxZip(out)) {
            zip.mimetype(EpubPackage.MIME);                      // STORED, first
            EpubPackage.container(zip);                          // META-INF/container.xml
            boolean accessible = Boolean.TRUE.equals(opt.get(ConvertOptions.TEXT_LAYER));
            fonts(zip, doc, accessible);                         // OEBPS/fonts/*.otf
            fontsCss(zip, doc, accessible);                      // OEBPS/fonts.css (@font-face)
            EpubPackage.images(zip, doc);                                    // OEBPS/images/*
            EpubPackage.cover(zip, doc);                         // OEBPS/images/cover.jpg (rasterized page 1)
            var toc = EpubPackage.fixedToc(doc, Boolean.TRUE.equals(opt.get(ConvertOptions.NAV_PER_PAGE)));
            if (accessible) {                                    // option textLayer: the silent picture under its words
                zip.deflated(OPF + LAYER_CSS, JxOrigin.CSS + TextLayer.CSS);     // OEBPS/layer.css (the text layer's one sheet)
                TextLayer layer = new TextLayer(doc);
                pagesXhtml(zip, doc, annotations, layer);        // OEBPS/pages/page-NNN.xhtml (facsimile + text layer)
                zip.deflated(OPF + "nav.xhtml", EpubPackage.accessibleNav(doc, toc));  // toc + landmarks + page-list
                zip.deflated(OPF + "toc.ncx", EpubPackage.fixedNcx(doc, uid, toc));    // EPUB2 compat
                zip.deflated(OPF + "content.opf", opf(doc, uid, layer));               // manifest + spine
            } else {                                             // the default: each page its picture, its text its own
                pagesXhtml(zip, doc, annotations);               // OEBPS/pages/page-NNN.xhtml (inline SVG)
                zip.deflated(OPF + "nav.xhtml", EpubPackage.fixedNav(doc, toc));       // toc + page-list
                zip.deflated(OPF + "toc.ncx", EpubPackage.fixedNcx(doc, uid, toc));    // EPUB2 compat
                zip.deflated(OPF + "content.opf", opf(doc, uid));                      // manifest + spine
            }
        }
    }

    private static final String LAYER_CSS = "layer.css";

    // ── fonts ──────────────────────────────────────────────────────────────────

    /** The document's fonts, and the text layer's space ({@link TextLayer#SPACE_FACE}) when there is a layer. */
    private static void fonts(JxZip zip, OCDDocument doc, boolean layer) throws IOException {
        if (layer) zip.deflated(OPF + "fonts/" + TextLayer.SPACE_FACE + ".otf", JxFont.toOtf(TextLayer.spaceFont()));
        for (OCDFont f : doc.fonts().values()) {
            try {
                byte[] otf = JxFont.toOtf(f);
                if (otf != null && otf.length > 0) zip.deflated(OPF + "fonts/" + safe(f.id()) + ".otf", otf);
            } catch (Exception e) {
                JxLog.debug(EpubWriter.class, "font otf compile failed: " + f.name(), e);
            }
        }
    }

    private static void fontsCss(JxZip zip, OCDDocument doc, boolean layer) throws IOException {
        var css = new StringBuilder(JxOrigin.CSS);
        for (OCDFont f : layer ? fontsWithSpace(doc) : doc.fonts().values()) {
            String n = safe(f.id());
            css.append("@font-face{font-family:\"").append(n)
               .append("\";src:url(\"fonts/").append(n).append(".otf\") format(\"opentype\");}\n");
        }
        zip.deflated(OPF + "fonts.css", css.toString());
    }


    private static java.util.List<OCDFont> fontsWithSpace(OCDDocument doc) {
        var all = new java.util.ArrayList<>(doc.fonts().values());
        all.add(TextLayer.spaceFont());
        return all;
    }

    // ── physical: fixed-layout pages (a facsimile and its text layer) ──────────────

    /** Each page its picture alone: the inline SVG, its text the picture's own (the default). */
    private static void pagesXhtml(JxZip zip, OCDDocument doc, boolean annotations) throws IOException {
        for (OCDFont f : doc.fonts().values()) f.drawCodepoints();                 // settled before many read it
        int[] n = { 1 };
        JxParallel.pages(doc.pageCount(), p -> {
            OCDPage page = doc.page(p);
            String svg = SvgWriter.render(doc, page, annotations).replaceFirst("(?s)^<\\?xml[^>]*\\?>\\s*", "");
            return """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <!DOCTYPE html>
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                    <head>
                    <meta charset="utf-8"/>
                    %s
                    <title>%s</title>
                    <meta name="viewport" content="width=%s, height=%s"/>
                    <link rel="stylesheet" type="text/css" href="../fonts.css"/>
                    </head>
                    <body style="margin:0;padding:0">
                    %s
                    </body>
                    </html>
                    """.formatted(JxOrigin.META, "Page " + (p + 1), fmt(page.displayWidth()), fmt(page.displayHeight()), svg);
        }, xhtml -> zip.deflated(OCDVocab.pagePath(n[0]++), xhtml));
    }

    /** Each page: its facsimile (the inline SVG, hidden from assistive technology) and its {@link TextLayer} over it,
     *  titled by the section it is in, in the book's language. */
    private static void pagesXhtml(JxZip zip, OCDDocument doc, boolean annotations, TextLayer layer) throws IOException {
        var contents = EpubPackage.contents(doc);
        String book = EpubPackage.title(doc), lang = JxText.attr(EpubPackage.lang(doc));
        for (int p = 0; p < doc.pageCount(); p++) {
            OCDPage page = doc.page(p);
            String section = book;
            for (var e : contents) if (e.page() <= p) section = e.title();
            String xhtml = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <!DOCTYPE html>
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" lang="%s" xml:lang="%s">
                    <head>
                    <meta charset="utf-8"/>
                    %s
                    <title>%s</title>
                    <meta name="viewport" content="width=%s, height=%s"/>
                    <link rel="stylesheet" type="text/css" href="../fonts.css"/>
                    <link rel="stylesheet" type="text/css" href="../%s"/>
                    </head>
                    <body style="margin:0;padding:0">
                    <div class="jx-page">
                    %s%s</div>
                    </body>
                    </html>
                    """.formatted(lang, lang, JxOrigin.META, JxText.text(section + " \u2014 page " + (p + 1)), fmt(page.displayWidth()), fmt(page.displayHeight()),
                    LAYER_CSS, SvgWriter.facsimile(doc, page, annotations), layer.page(p));
            zip.deflated(OCDVocab.pagePath(p + 1), xhtml);
        }
    }

    /** The package of the default replica: no accessibility claim. */
    private static String opf(OCDDocument doc, String uid) {
        var css = new StringBuilder();
        EpubPackage.item(css, "css", "fonts.css", "text/css", null);
        var fonts = new StringBuilder();
        for (OCDFont f : doc.fonts().values()) {
            String n = safe(f.id());
            EpubPackage.item(fonts, "font-" + n, "fonts/" + n + ".otf", "font/otf", null);
        }
        return EpubPackage.fixedOpf(doc, uid, css.toString(), fonts.toString(), "", null, null, facts(doc));
    }

    /** The package, with what the text layer lets it claim ({@link EpubPackage#fixedAccessibility}). */
    private static String opf(OCDDocument doc, String uid, TextLayer layer) {
        var css = new StringBuilder();
        EpubPackage.item(css, "css", "fonts.css", "text/css", null);
        EpubPackage.item(css, "layer", LAYER_CSS, "text/css", null);
        var fonts = new StringBuilder();
        for (OCDFont f : fontsWithSpace(doc)) {
            String n = safe(f.id());
            EpubPackage.item(fonts, "font-" + n, "fonts/" + n + ".otf", "font/otf", null);
        }
        String a11y = EpubPackage.fixedAccessibility(layer.figures(), layer.described(), layer.whole(), layer.headings() > 0,
                !layer.mathPages().isEmpty(), EpubPackage.pageBreakSource(doc, uid));
        return EpubPackage.fixedOpf(doc, uid, css.toString(), fonts.toString(), "", null,
                new EpubPackage.Access(a11y, layer.mathPages()), facts(doc));
    }

    // ── what the package tells a reading app ───────────────────────────────────────

    /** The size most pages have, that of each other page, as their viewports write it: a reading app gives a page its room before it
     *  loads it. */
    private static String facts(OCDDocument doc) {
        var sizes = new java.util.LinkedHashMap<String, Integer>();
        for (OCDPage p : doc.pages()) sizes.merge(size(p), 1, Integer::sum);
        String most = null;
        for (var e : sizes.entrySet()) if (most == null || e.getValue() > sizes.get(most)) most = e.getKey();
        var sb = new StringBuilder(most == null ? "" : EpubPackage.fact(null, "size", most));
        for (int i = 0; i < doc.pageCount(); i++) {
            String size = size(doc.page(i));
            if (!size.equals(most)) sb.append(EpubPackage.fact("page-" + (i + 1), "size", size));
        }
        return sb.toString();
    }

    private static String size(OCDPage p) { return fmt(p.displayWidth()) + " " + fmt(p.displayHeight()); }
}
