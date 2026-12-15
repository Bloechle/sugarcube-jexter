package sugarcube.jexter.pdfimport;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.core.JxProgress;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxTransform;
import sugarcube.jexter.core.OcrClient;
import sugarcube.jexter.imageimport.Recognition;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDImage;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDText;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

/**
 * The pages of a PDF that are PICTURES — a scan: images over most of the page and no text of its own — read by the bound
 * OCR engine, their words laid over them in the same recognition layer an image source gets ({@link Recognition}).
 *
 * <p>The engine is given the page as PDFBox draws it, upright, at the picture's own resolution (150 to 300 dpi): a scan
 * cut in strips, a page in two masks or a JBIG2 image read alike, and the page keeps its own images, untouched. Only
 * {@code ocrText=redrawn} replaces them, by that drawing with the read words erased.
 *
 * <p>Whole or nothing: a document with more such pages than {@link ConvertOptions#OCR_PAGES} allows is left unread, said
 * in the log and to the progress ({@link JxProgress.Stage#OCR}: so many pictures, none read).
 */
final class PicturePages {

    /** The part of the page its images cover, at least. */
    static final double COVER = 0.6;
    /** A scan may carry a stamp (an archive's line, a scanner app's name) in the page's top or bottom tenth. */
    static final double MARGIN = 0.1;
    private static final double MIN_DPI = 150, MAX_DPI = 300, MAX_PIXELS = 32e6;

    private PicturePages() {}

    /** Read the picture pages of {@code doc}, imported from {@code pdf} and not analysed yet. → how many were read. */
    static int read(PDDocument pdf, OCDDocument doc, ConvertOptions opts) throws IOException {
        int[] pages = IntStream.range(0, doc.pageCount()).filter(i -> isPicture(doc.page(i))).toArray();
        if (pages.length == 0) return 0;
        opts.at(JxProgress.Stage.OCR, 0, pages.length);
        OcrClient ocr = OcrClient.bound();
        int allowed = opts.get(ConvertOptions.OCR_PAGES);
        if (ocr == null || allowed < pages.length) {
            JxLog.info(PicturePages.class, pages.length + " page(s) are pictures, left unread: "
                    + (ocr == null ? "no OCR engine is bound" : "ocrPages allows " + allowed));
            return 0;
        }
        Recognition words = new Recognition(doc, ocr, opts);
        PDFRenderer renderer = new PDFRenderer(pdf);
        renderer.setAnnotationsFilter(a -> false);
        int atOnce = Math.max(1, ocr.parallel()), done = 0;
        ExecutorService pool = Executors.newFixedThreadPool(atOnce, Thread.ofVirtual().factory());
        try {
            Deque<Asked> asked = new ArrayDeque<>();                        // drawn and laid here, one at a time; read side by side
            for (int next = 0; next < pages.length || !asked.isEmpty(); ) {
                if (next < pages.length && asked.size() < atOnce) {
                    int i = pages[next++];
                    double dpi = dpi(doc.page(i));
                    byte[] picture = Recognition.png(renderer.renderImageWithDPI(i, (float) dpi, ImageType.RGB));
                    asked.add(new Asked(i, 72 / dpi, picture, pool.submit(() -> words.read(picture, i))));
                    continue;
                }
                Asked a = asked.poll();
                lay(doc, a, words);
                opts.at(JxProgress.Stage.OCR, ++done, pages.length);
            }
        } finally {
            pool.shutdownNow();
        }
        words.finish();
        return done;
    }

    /** A page given to the engine: its index, its points a pixel, its drawing, the answer waited for. */
    private record Asked(int index, double scale, byte[] picture, Future<List<OcrClient.Word>> words) {
        List<OcrClient.Word> answer() throws IOException {
            try { return words.get(); }
            catch (ExecutionException e) { throw e.getCause() instanceof IOException io ? io : new IOException(e.getCause()); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("OCR interrupted", e); }
        }
    }

    /** The words of one page over it; a word the page already says (a stamp) is left out. */
    private static void lay(OCDDocument doc, Asked a, Recognition words) throws IOException {
        OCDPage page = turned(doc.page(a.index()));
        doc.pages().set(a.index(), page);
        JxTransform place = upright(page).inverse();                        // the page as seen → page space
        double s = a.scale(), h = page.displayHeight();
        List<OcrClient.Word> read = a.answer();
        if (!words.redraws()) {
            List<JxRect> said = page.texts().filter(t -> !t.text().isBlank()).map(OCDText::bounds).toList();
            read = read.stream().filter(w -> {
                var at = place.apply((w.box().x() + w.box().width() / 2) * s, h - (w.box().y() + w.box().height() / 2) * s);
                return said.stream().noneMatch(b -> b.contains(at.x(), at.y()));
            }).toList();
        }
        Recognition.Laid laid = words.lay(read, a.picture(), a.index(), s, h);
        laid.content().stream().filter(OCDText.class::isInstance).forEach(t -> t.transform(place.concat(t.transform())));
        float z = (float) page.content().stream().mapToDouble(OCDNode::z).max().orElse(0);
        if (laid.picture() != null) {                                       // redrawn: the drawing, its read words erased, is the page
            page.content().clear();
            if (!Recognition.inkless(laid.picture())) {
                OCDImage im = new OCDImage(doc.storeImage("png", Recognition.png(laid.picture())))
                        .pixelSize(laid.picture().getWidth(), laid.picture().getHeight());
                im.transform(place.concat(JxTransform.scale(page.displayWidth(), h))).z(z);
                page.add(im);
            }
        }
        page.add(laid.content().z(z + 1));
    }

    /** A scanner turns a page with {@code /Rotate}; its words would then run up the page, which the analysis reads badly.
     *  The same page set upright, its turn in its images — what it shows does not change. A page that holds more than
     *  images and a stamp (a clip, a link, a field) keeps its turn. */
    private static OCDPage turned(OCDPage page) {
        boolean plain = page.content().stream().allMatch(n -> (n instanceof OCDImage || n instanceof OCDText) && !n.hasClip())
                && page.links().isEmpty() && page.annotations().isEmpty() && page.fields().isEmpty();
        if (page.rotation() == 0 || !plain) return page;
        JxTransform seen = upright(page);
        OCDPage up = new OCDPage(page.displayWidth(), page.displayHeight()).cmykBlending(page.cmykBlending());
        page.content().forEach(n -> up.add(n.transform(seen.concat(n.transform()))));
        return up;
    }

    /** Whether a page is a picture: its images cover most of it, and no word is its own but a stamp in its margins. */
    static boolean isPicture(OCDPage page) {
        JxRect box = page.effectiveBox();
        double covered = page.images().map(OCDImage::bounds).map(box::intersection).mapToDouble(r -> Math.max(0, r.width()) * Math.max(0, r.height())).sum();
        if (covered < COVER * box.width() * box.height()) return false;
        JxTransform seen = upright(page);
        double h = page.displayHeight();
        return page.texts().filter(t -> !t.text().isBlank()).map(t -> seen.apply(t.bounds()))
                .allMatch(r -> !r.isEmpty() && (r.y() >= (1 - MARGIN) * h || r.maxY() <= MARGIN * h));
    }

    /** The resolution to draw a page at: its finest picture's, within bounds; a huge page coarser. */
    private static double dpi(OCDPage page) {
        double own = page.images().filter(im -> im.pixelWidth() > 0 && im.transform().scaleX() > 0)
                .mapToDouble(im -> im.pixelWidth() / im.transform().scaleX() * 72).max().orElse(MAX_DPI);
        double dpi = Math.clamp(own, MIN_DPI, MAX_DPI);
        return Math.min(dpi, 72 * Math.sqrt(MAX_PIXELS / (page.displayWidth() * page.displayHeight())));
    }

    /** Page space → the page as seen: its window at the origin, turned by {@code /Rotate}, y up. */
    private static JxTransform upright(OCDPage page) {
        JxRect b = page.effectiveBox();
        double w = b.width(), h = b.height();
        JxTransform turn = switch (page.rotation()) {
            case 90  -> new JxTransform(0, -1, 1, 0, 0, w);
            case 180 -> new JxTransform(-1, 0, 0, -1, w, h);
            case 270 -> new JxTransform(0, 1, -1, 0, h, 0);
            default  -> JxTransform.IDENTITY;
        };
        return turn.concat(JxTransform.translate(-b.x(), -b.y()));
    }
}
