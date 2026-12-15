package sugarcube.jexter.imageimport;

import sugarcube.jexter.core.JxRaster;
import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxTransform;
import sugarcube.jexter.core.OcrClient;
import sugarcube.jexter.ocd.analysis.Analysis;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDImage;
import sugarcube.jexter.ocd.model.OCDPage;

import sugarcube.jexter.core.JxJson;
import sugarcube.jexter.ocd.io.OcdZip;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;

/**
 * Converts an image — a scan or a photograph, PNG, JPEG or a (multi-page) TIFF — or a PAGE SET of them into an
 * {@link OCDDocument}: one page per frame, the frame painted full-page, and the words the bound
 * {@link OcrClient} recognizes laid over it as INVISIBLE text (render mode 3) — the searchable layer of a
 * scanned PDF, built directly. The document then goes through the same {@link Analysis} as any other, so
 * lines, spaces, paragraphs and reading order are rebuilt from the word boxes, geometry first.
 *
 * <p><b>The pixels are the source.</b> A single-frame PNG or JPEG is stored byte for byte; only a frame
 * that has no file of its own (a TIFF page) is re-encoded, as PNG. The OCR engine reads exactly the bytes
 * that are stored, so the layer and the picture can never disagree.
 *
 * <p><b>The words</b> are read and laid by {@link Recognition}, the same for a picture and for a PDF's page that is one.
 *
 * <p><b>A page set</b> is a ZIP of pictures, one page each (a TIFF's frames, a page each), whose first member is not
 * an EPUB's {@code mimetype} — the pages a browser cut from photos, sent as one document (FORMAT §A6b). An optional
 * {@code pages.json} gives their order and each one's resolution, {@code {"pages": ["1.jpg", {"file": "2.jpg", "dpi":
 * 300}]}}; without it, every member is a page, in the order of their names. Every member goes through the bounded zip
 * door ({@link OcdZip}), every page is sniffed as a picture, and a set holds {@value #MAX_PAGES} pages at most.
 *
 * <p>No engine bound: the page is imported with its image and no text layer. An engine that fails stops the conversion.
 */
public final class ImageImporter {

    /** The most pages a page set may hold. */
    public static final int MAX_PAGES = 1000;
    /** The page set's optional member: the order of its pages and their resolution. */
    static final String PAGES_JSON = "pages.json";

    private ImageImporter() {}

    /** One picture of a page set (or the one image sent), and the resolution it is set at. */
    private record Picture(String name, byte[] bytes, double dpi) {}

    /** Whether {@code head} (the first bytes of a file) is an image this importer reads: PNG, JPEG or TIFF. */
    public static boolean isImage(byte[] head) {
        if (head == null || head.length < 4) return false;
        int b0 = head[0] & 0xFF, b1 = head[1] & 0xFF, b2 = head[2] & 0xFF, b3 = head[3] & 0xFF;
        return (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47)                    // PNG
            || (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF)                                     // JPEG
            || (b0 == 0x49 && b1 == 0x49 && b2 == 0x2A && b3 == 0x00)                       // TIFF, little-endian
            || (b0 == 0x4D && b1 == 0x4D && b2 == 0x00 && b3 == 0x2A);                      // TIFF, big-endian
    }

    /** Whether {@code head} (the first bytes of a file, 64 are plenty) is a PAGE SET: a ZIP whose first member is not
     *  an EPUB's {@code mimetype} — an OCD-EPUB always opens with it, as the OCF rule asks. */
    public static boolean isPages(byte[] head) {
        if (head == null || head.length < 30 || head[0] != 0x50 || head[1] != 0x4B || head[2] != 0x03 || head[3] != 0x04) return false;
        int n = (head[26] & 0xFF) | (head[27] & 0xFF) << 8;
        return head.length >= 30 + n && !new String(head, 30, n, StandardCharsets.ISO_8859_1).equals("mimetype");
    }

    /** Import {@code data} with the process-wide {@link OcrClient} (none bound = no text layer). */
    public static OCDDocument convert(byte[] data, ConvertOptions opts) throws IOException {
        return convert(data, opts, OcrClient.bound());
    }

    /** Import {@code data} with an explicit engine ({@code null} = no text layer). */
    public static OCDDocument convert(byte[] data, ConvertOptions opts, OcrClient ocr) throws IOException {
        double dpi = Math.max(1, opts.get(ConvertOptions.IMAGE_DPI));
        OCDDocument doc = new OCDDocument();
        Recognition.check(opts);                            // a misspelt option is refused, engine or none
        Recognition words = ocr == null ? null : new Recognition(doc, ocr, opts);

        List<Picture> pictures = isPages(data) ? pages(data, dpi) : List.of(new Picture("the image", data, dpi));
        for (Picture p : pictures) frames(doc, words, p);
        if (doc.pages().isEmpty()) throw new IOException("the image has no frame");
        if (words != null) words.finish();
        Analysis.run(doc, opts);
        return doc;
    }

    /** One picture → its pages, one per frame. A single-frame PNG or JPEG is stored as it came; a TIFF's frame, as PNG. */
    private static void frames(OCDDocument doc, Recognition words, Picture p) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(p.bytes()))) {
            Iterator<ImageReader> it = in == null ? null : ImageIO.getImageReaders(in);
            if (it == null || !it.hasNext()) throw new IOException("unreadable image: " + p.name());
            ImageReader reader = it.next();
            try {
                reader.setInput(in);
                String fmt = reader.getFormatName().toLowerCase(Locale.ROOT);
                int frames = reader.getNumImages(true);
                boolean asIs = frames == 1 && (fmt.equals("png") || fmt.startsWith("jp"));
                for (int f = 0; f < frames; f++) {
                    if (doc.pages().size() >= MAX_PAGES) throw new IOException("more than " + MAX_PAGES + " pages — refused");
                    int w = reader.getWidth(f), h = reader.getHeight(f);
                    JxRaster.check(w, h, p.name() + ", frame " + (f + 1));       // before a pixel is decoded or stored
                    byte[] bytes = asIs ? p.bytes() : Recognition.png(reader.read(f));
                    String ext = asIs && fmt.startsWith("jp") ? "jpg" : "png";
                    doc.add(page(doc, words, bytes, ext, w, h, 72.0 / p.dpi()));
                }
            } finally {
                reader.dispose();
            }
        }
    }

    /** A page set's pictures, in their order: {@code pages.json}'s, else their names'. Each read through the bounded
     *  door and sniffed; a name it lists that the set lacks, a member that is no picture, a resolution out of
     *  [{@code 10}, {@code 2400}] dpi — refused with the reason. */
    private static List<Picture> pages(byte[] data, double dpi) throws IOException {
        File tmp = Files.createTempFile("jexter-pages-", ".zip").toFile();     // 0600: the caller's pictures, this process's alone
        try {
            Files.write(tmp.toPath(), data);
            try (OcdZip zip = new OcdZip(tmp)) {
                List<Picture> out = new ArrayList<>();
                ZipEntry order = zip.entry(PAGES_JSON);
                if (order != null) {
                    Map<String, Object> root;
                    try { root = JxJson.asObj(JxJson.parse(new String(zip.bytes(order), StandardCharsets.UTF_8))); }
                    catch (RuntimeException e) { throw new IOException(PAGES_JSON + ": not the expected JSON — " + e.getMessage()); }
                    for (Object item : JxJson.optArr(root, "pages")) {
                        Map<String, Object> one = item instanceof String s ? Map.of("file", s) : item instanceof Map<?, ?> ? JxJson.asObj(item) : Map.of();
                        String name = JxJson.str(one, "file", "");
                        double d = JxJson.dbl(one, "dpi", dpi);
                        if (!(d >= 10 && d <= 2400)) throw new IOException(PAGES_JSON + ": " + name + " at " + d + " dpi — out of 10 to 2400");
                        ZipEntry e = zip.entry(name);
                        if (e == null || e.isDirectory()) throw new IOException(PAGES_JSON + " names \"" + name + "\", which the set does not hold");
                        out.add(picture(out, name, zip.bytes(e), d));
                    }
                } else {
                    List<ZipEntry> members = new ArrayList<>(zip.entries());
                    members.sort(Comparator.comparing(ZipEntry::getName));
                    for (ZipEntry e : members) if (!e.isDirectory()) out.add(picture(out, e.getName(), zip.bytes(e), dpi));
                }
                if (out.isEmpty()) throw new IOException("the page set holds no picture");
                return out;
            }
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static Picture picture(List<Picture> so, String name, byte[] bytes, double dpi) throws IOException {
        if (so.size() >= MAX_PAGES) throw new IOException("more than " + MAX_PAGES + " pages — refused");
        if (!isImage(bytes)) throw new IOException(name + ": not a PNG, JPEG or TIFF");
        return new Picture(name, bytes, dpi);
    }

    /** One frame → one page: the image full-page, then its words over it — invisible, or, with {@code ocrText=redrawn},
     *  drawn as text where a word was read with confidence and erased from the picture ({@link Redraw}); a picture left
     *  with no ink is not kept. */
    private static OCDPage page(OCDDocument doc, Recognition words, byte[] bytes, String ext, int w, int h, double s) throws IOException {
        double pw = w * s, ph = h * s;
        OCDPage page = new OCDPage(pw, ph);
        int index = doc.pages().size();
        Recognition.Laid read = words == null ? null : words.lay(words.read(bytes, index), bytes, index, s, ph);
        byte[] picture = bytes;
        if (read != null && read.picture() != null) {                       // words were redrawn: the erased picture
            picture = Recognition.inkless(read.picture()) ? null : Recognition.encode(read.picture(), ext);
            if (picture != null && !ext.equals("jpg")) ext = "png";
        }
        if (picture != null) {
            String ref = doc.storeImage(ext, picture);
            OCDImage im = new OCDImage(ref).pixelSize(w, h);
            im.transform(new JxTransform(pw, 0, 0, ph, 0, 0)).z(0);
            page.add(im);
        }
        if (read != null) page.add(read.content().z(1));
        return page;
    }

}
