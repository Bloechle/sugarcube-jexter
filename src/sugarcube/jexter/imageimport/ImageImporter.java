package sugarcube.jexter.imageimport;

import sugarcube.jexter.core.JxRaster;
import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxTransform;
import sugarcube.jexter.core.OcrClient;
import sugarcube.jexter.ocd.analysis.Analysis;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDGlyph;
import sugarcube.jexter.ocd.model.OCDImage;
import sugarcube.jexter.ocd.model.OCDLayer;
import sugarcube.jexter.ocd.model.OCDLayerContent;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDText;

import sugarcube.zigzag.ZigZag;

import sugarcube.jexter.core.JxJson;
import sugarcube.jexter.ocd.io.OcdZip;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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
 * <p><b>A word fills its box, a line has one height.</b> All glyphs of the OCR font share one advance of
 * half an em and the run's transform stretches it horizontally to the word's width. Vertically, every word
 * of a line the ENGINE read is set at that line's box — its size the line's height, its baseline a fifth of
 * it above the line's bottom, which is precisely where {@link OCDText#bounds()} puts a run — so a line reads
 * as one size and one baseline, not one per word (a word's own box is as tall as its letters: "FR" is
 * shorter than "John,"). A word the engine placed in no line keeps its own box. The font carries no
 * outlines: invisible text has nothing to paint.
 *
 * <p><b>Recognized text is a LAYER over the picture</b> (FORMAT §B4b): the picture stays in the page's
 * base stratum, the words go into a recognition layer — one {@link OCDLayer} for the document, naming the
 * engine that read it, and on each page an {@link OCDLayerContent} holding that page's words, painted over
 * the image.
 *
 * <p><b>The engine may read a PREPARED picture</b> ({@link ConvertOptions#OCR_PREP}): ZigZag gray — its
 * background removal, with a window sized from the image — flattens uneven lighting, shadows and printed
 * backgrounds before the engine sees the frame. It moves no pixel — same size, same geometry, never
 * upsampled — so the boxes the engine answers land on the ORIGINAL picture, which is the one the page keeps. The recognition layer states the preparation, because
 * a reading of a prepared picture is a different reading. Every word carries the engine's confidence ({@link OCDText#confidence}, §B4) when the engine
 * gave one — what a rule that extracts a value needs in order to doubt it.
 *
 * <p><b>A page set</b> is a ZIP of pictures, one page each (a TIFF's frames, a page each), whose first member is not
 * an EPUB's {@code mimetype} — the pages a browser cut from photos, sent as one document (FORMAT §A6b). An optional
 * {@code pages.json} gives their order and each one's resolution, {@code {"pages": ["1.jpg", {"file": "2.jpg", "dpi":
 * 300}]}}; without it, every member is a page, in the order of their names. Every member goes through the bounded zip
 * door ({@link OcdZip}), every page is sniffed as a picture, and a set holds {@value #MAX_PAGES} pages at most.
 *
 * <p>No engine bound, or an engine that fails, is not an error: the page is imported with its image and
 * no text layer.
 */
public final class ImageImporter {

    /** The recognition layer's id and name — the layer the importer writes its words into. */
    static final String LAYER_ID = "ocr", LAYER_NAME = "Recognized text";
    /** The OCR font: one resource for every page, glyphs minted as the words need them. */
    static final String FONT_ID = "OCR";
    /** Every OCR glyph's advance, in em — the unit the run transform stretches to the word box. */
    static final double ADVANCE = 0.5;
    /** Where {@link OCDText#bounds()} places a run's bottom, below the baseline, in em. */
    static final double DESCENT = 0.2;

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
        String lang = opts.get(ConvertOptions.OCR_LANG);
        String prep = knownPrep(opts.get(ConvertOptions.OCR_PREP));
        Redraw.Face face = Redraw.redrawn(opts.get(ConvertOptions.OCR_TEXT)) && ocr != null ? new Redraw.Face() : null;
        OCDDocument doc = new OCDDocument();
        OCDFont font = new OCDFont(FONT_ID).id(FONT_ID).ascent(1 - DESCENT).descent(DESCENT).spaceWidth(ADVANCE);
        glyph(font, ' ');                                   // the word break the analysis re-derives needs a face that maps U+0020

        List<Picture> pictures = isPages(data) ? pages(data, dpi) : List.of(new Picture("the image", data, dpi));
        for (Picture p : pictures) frames(doc, font, face, p, ocr, lang, prep);
        if (doc.pages().isEmpty()) throw new IOException("the image has no frame");
        if (font.glyphCount() > 1) doc.add(font);           // a font only when some page carries words
        if (face != null && face.font.glyphCount() > 1) doc.add(face.font);   // the redrawn words' face, when some were
        if (ocr != null && doc.pages().stream().anyMatch(p -> p.content().stream().anyMatch(OCDLayerContent.class::isInstance)))
            doc.add(new OCDLayer(LAYER_ID, LAYER_NAME).recognition(new OCDLayer.Recognition(ocr.engine(), prep)).order(doc.layers().size()));
        Analysis.run(doc, opts);
        return doc;
    }

    /** One picture → its pages, one per frame. A single-frame PNG or JPEG is stored as it came; a TIFF's frame, as PNG. */
    private static void frames(OCDDocument doc, OCDFont font, Redraw.Face face, Picture p, OcrClient ocr, String lang, String prep)
            throws IOException {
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
                    byte[] bytes = asIs ? p.bytes() : png(reader.read(f));
                    String ext = asIs && fmt.startsWith("jp") ? "jpg" : "png";
                    doc.add(page(doc, font, face, bytes, ext, w, h, doc.pages().size(), 72.0 / p.dpi(), ocr, lang, prep));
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

    /** One frame → one page: the image full-page, then one run per recognized word over it — invisible, or,
     *  with a {@code face} ({@code ocrText=redrawn}), drawn as text where the word was read with confidence
     *  and erased from the picture ({@link Redraw}); a picture left with no ink is not kept. */
    private static OCDPage page(OCDDocument doc, OCDFont font, Redraw.Face face, byte[] bytes, String ext, int w, int h,
                                int index, double s, OcrClient ocr, String lang, String prep) throws IOException {
        double pw = w * s, ph = h * s;
        OCDPage page = new OCDPage(pw, ph);
        Words read = ocr == null ? null : words(font, face, bytes, index, s, ocr, lang, prep, ph);
        byte[] picture = bytes;
        if (read != null && read.picture() != null) {                       // words were redrawn: the erased picture
            picture = Redraw.inkless(read.picture()) ? null : encode(read.picture(), ext);
            if (picture != null && !ext.equals("jpg")) ext = "png";
        }
        if (picture != null) {
            String ref = doc.newImageRef(ext);
            doc.addImage(ref, picture);
            OCDImage im = new OCDImage(ref).pixelSize(w, h);
            im.transform(new JxTransform(pw, 0, 0, ph, 0, 0)).z(0);
            page.add(im);
        }
        if (read != null) page.add(read.content().z(1));
        return page;
    }

    /** A page's words, and the picture with the redrawn ones erased ({@code null} when none was redrawn). */
    private record Words(OCDLayerContent content, BufferedImage picture) {}

    private static Words words(OCDFont font, Redraw.Face face, byte[] bytes, int index, double s,
                               OcrClient ocr, String lang, String prep, double ph) throws IOException {
        List<OcrClient.Word> words;
        try {
            words = ocr.read(prep == null ? bytes : prepared(bytes, prep), lang);
        } catch (Exception e) {                                             // never a page silently without its words: the conversion stops, said
            throw new IOException("OCR failed on page " + (index + 1) + " (" + ocr.engine() + "): " + e.getMessage(), e);
        }
        if (words.isEmpty())                                                // an engine that answers nothing is said, not taken in silence
            JxLog.warn(ImageImporter.class, "OCR read no word on page " + (index + 1) + " (" + ocr.engine() + ") \u2014 a blank page, or an engine that answered nothing");
        java.util.Map<Integer, JxRect> lines = new java.util.HashMap<>();   // engine line → its box (pixels)
        for (OcrClient.Word word : words)
            if (word.line() >= 0) lines.merge(word.line(), word.box(), JxRect::union);
        OCDLayerContent layer = new OCDLayerContent(LAYER_ID);              // over the picture: painted after it
        BufferedImage img = face == null ? null : JxRaster.decode(bytes, "the frame");
        java.util.Map<Integer, StringBuilder> said = new java.util.HashMap<>();   // engine line → its letters (the redrawn size)
        if (img != null) for (OcrClient.Word word : words) if (word.line() >= 0) said.computeIfAbsent(word.line(), k -> new StringBuilder()).append(word.text());
        // the redrawn reading measures every word in the picture before a single one is erased (Redraw#ink)
        java.util.Map<Integer, JxRect> inked = new java.util.HashMap<>();   // engine line → its ink down
        JxRect[][] at = new JxRect[words.size()][];                       // a word → {its ink across, its line's ink down}
        if (img != null) for (int i = 0; i < words.size(); i++) {
            OcrClient.Word word = words.get(i);
            JxRect box = word.line() >= 0 ? lines.get(word.line()) : word.box();
            JxRect down = word.line() >= 0 ? inked.computeIfAbsent(word.line(), k -> orElse(Redraw.ink(img, box), box)) : orElse(Redraw.ink(img, box), box);
            JxRect across = Redraw.ink(img, new JxRect(word.box().x(), down.y(), word.box().width(), down.height()));
            at[i] = new JxRect[]{ across == null ? word.box() : across, down };
        }
        Redraw.Tally tally = new Redraw.Tally();
        int n = words.size();
        Redraw.Fit[] fits = new Redraw.Fit[n];
        int[] lineOf = new int[n];                                          // a word → its line, in the lists below
        double[][] inkOf = new double[n][];
        double[] lineSize = new double[0], paragraphSize = new double[0], stretch = new double[0];   // a line → its …
        if (img != null) {
            // one size a paragraph, one stretch a line: the redrawn text reads as set, each word where it was read
            java.util.Map<Integer, Integer> place = new java.util.HashMap<>();   // engine line → its place in the lists
            List<JxRect> lineInk = new java.util.ArrayList<>();
            List<Double> sizes = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                OcrClient.Word word = words.get(i);
                inkOf[i] = face.ink((word.line() >= 0 ? said.get(word.line()).toString() : word.text()).codePoints().toArray());
                double size = Redraw.size(at[i][1], inkOf[i], s);
                Integer l = place.get(word.line() >= 0 ? word.line() : -(i + 1));
                if (l == null) {
                    l = lineInk.size();
                    place.put(word.line() >= 0 ? word.line() : -(i + 1), l);
                    lineInk.add(at[i][1]);
                    sizes.add(size);
                }
                lineOf[i] = l;
                fits[i] = Redraw.fit(face, word, at[i][0], size, s, tally);
            }
            lineSize = sizes.stream().mapToDouble(Double::doubleValue).toArray();
            int[] block = Redraw.blocks(lineInk, lineSize, s);
            paragraphSize = new double[lineSize.length];
            stretch = new double[lineSize.length];
            for (int l = 0; l < lineSize.length; l++) {
                final int b = block[l], line = l;
                final double[] ls = lineSize;
                paragraphSize[l] = Redraw.median(java.util.stream.IntStream.range(0, ls.length).filter(k -> block[k] == b).mapToDouble(k -> ls[k]).toArray());
                final double size = paragraphSize[l];
                stretch[l] = Redraw.median(java.util.stream.IntStream.range(0, n).filter(i -> lineOf[i] == line && fits[i] != null)
                        .mapToDouble(i -> at[i][0].width() * s / (fits[i].em() * size)).toArray());
            }
        }
        int z = 0;
        for (int i = 0; i < n; i++) {
            OcrClient.Word word = words.get(i);
            JxRect line = word.line() >= 0 ? lines.get(word.line()) : word.box();
            if (fits[i] != null) {                 // drawn; erased across the engine's box, down the line's ink
                int l = lineOf[i];
                JxRect down = at[i][1];
                OCDText drawn = Redraw.draw(face, word, fits[i], at[i][0], down, inkOf[i], lineSize[l], paragraphSize[l], stretch[l], s, ph);
                layer.add(drawn.fill(Redraw.erase(img, new JxRect(word.box().x(), down.y(), word.box().width(), down.height()), down.height())).z(z++));
                continue;
            }
            OCDText t = run(font, word, line, s, ph);
            if (t != null) layer.add(t.z(z++));
        }
        if (face != null) JxLog.info(ImageImporter.class, "page " + (index + 1) + " (" + ocr.engine() + "), " + words.size() + " word(s): " + tally);
        return new Words(layer, tally.redrawn > 0 ? img : null);
    }

    private static JxRect orElse(JxRect r, JxRect fallback) { return r != null ? r : fallback; }

    /** The erased picture, in the codec it came in: JPEG for a JPEG (quality 0.92, no alpha), PNG otherwise. */
    private static byte[] encode(BufferedImage img, String ext) throws IOException {
        if (!ext.equals("jpg")) return png(img);
        BufferedImage rgb = img;
        if (img.getColorModel().hasAlpha() || img.getType() == BufferedImage.TYPE_CUSTOM) {
            rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
            rgb.getGraphics().drawImage(img, 0, 0, null);
        }
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        var param = writer.getDefaultWriteParam();
        param.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(0.92f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            writer.write(null, new javax.imageio.IIOImage(rgb, null, null), param);
        } finally { writer.dispose(); }
        return out.toByteArray();
    }

    /** A word as an invisible run (see the class comment): its own box across, its line's box down —
     *  {@code line} is the word's own box when the engine named no line. {@code null} for a word with no
     *  text or no area. */
    static OCDText run(OCDFont font, OcrClient.Word word, JxRect line, double s, double pageHeight) {
        JxRect b = word.box();
        int[] cps = word.text().strip().codePoints().toArray();
        if (cps.length == 0 || b.width() <= 0 || line.height() <= 0) return null;
        double fs = line.height() * s;
        double em = ADVANCE * fs;
        double sx = b.width() * s / (cps.length * em);
        double x0 = b.x() * s;
        double baseline = pageHeight - (line.y() + line.height()) * s + DESCENT * fs;
        OCDText t = new OCDText(FONT_ID, fs).renderMode(OCDText.INVISIBLE);
        if (word.confidence() >= 0) t.confidence(Math.min(1, word.confidence()));
        t.transform(new JxTransform(sx, 0, 0, 1, x0, baseline));
        for (int i = 0; i < cps.length; i++) t.add(glyph(font, cps[i]), i * em, new String(Character.toChars(cps[i])));
        return t;
    }

    /** The gid of {@code cp} in the OCR font, minting an outline-less glyph the first time. */
    private static int glyph(OCDFont font, int cp) {
        Integer gid = font.gidOf(cp);
        if (gid != null) return gid;
        int g = font.glyphCount() + 1;                      // gid 0 stays .notdef
        font.add(new OCDGlyph(g, new String(Character.toChars(cp)), null, ADVANCE));
        font.map(cp, g);
        return g;
    }

    /** The preparations, each a name the option and the layer both use: ZigZag in GRAY mode — the background
     *  flattened, the ink kept in its grey levels (binary would throw away the anti-aliasing an engine reads,
     *  colour keeps the printed background it is meant to remove) — without, then with, ZigZag's despeckle
     *  (ink specks under its automatic area become paper). Two names because they are two readings. */
    static final String ZIGZAG_GRAY = "zigzag-gray", ZIGZAG_GRAY_DESPECKLE = "zigzag-gray-despeckle";
    static final List<String> PREPS = List.of(ZIGZAG_GRAY, ZIGZAG_GRAY_DESPECKLE);

    /** {@code null} for none, the preparation when it is one this importer knows; anything else is refused,
     *  in those words — a misspelt option must not silently mean "none". */
    static String knownPrep(String p) {
        if (p == null || p.isBlank()) return null;
        if (PREPS.contains(p)) return p;
        throw new IllegalArgumentException("unknown OCR preparation \"" + p + "\" (expected " + String.join(" or ", PREPS) + ")");
    }

    /** The frame as the ENGINE will see it: ZigZag gray at the frame's own size (nothing is upsampled), so every
     *  box the engine answers is a box on the original picture. The window is ZigZag's automatic size
     *  ({@code clamp(floor(diagonal / 45 + 0.5), 20, 250)}: a fixed 30 is too small for a phone photograph,
     *  whose shadows are wider than the window and taken for ink). {@code zigzag-gray} has no despeckle
     *  (the reading it has always named); {@code zigzag-gray-despeckle} takes ZigZag's automatic one. */
    static byte[] prepared(byte[] frame, String prep) throws IOException {
        BufferedImage img = JxRaster.decode(frame, "the frame");
        if (img == null) throw new IOException("unreadable frame");
        ZigZag.Options o = new ZigZag.Options();
        o.mode = "gray";
        o.size = ZigZag.AUTO;
        o.despeckle = prep.equals(ZIGZAG_GRAY_DESPECKLE) ? ZigZag.AUTO : 0;
        o.upsample = false;
        return png(ZigZag.process(img, o).image);
    }

    private static byte[] png(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(img, "png", out)) throw new IOException("cannot re-encode a frame as PNG");
        return out.toByteArray();
    }
}
