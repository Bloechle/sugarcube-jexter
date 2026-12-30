package sugarcube.jexter.imageimport;

import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.core.JxRaster;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxTransform;
import sugarcube.jexter.core.OcrClient;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDGlyph;
import sugarcube.jexter.ocd.model.OCDLayer;
import sugarcube.jexter.ocd.model.OCDLayerContent;
import sugarcube.jexter.ocd.model.OCDText;

import sugarcube.zigzag.ZigZag;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * A document's recognized text: the words the bound {@link OcrClient} reads in its pictures, laid over them as one
 * recognition layer — for an image ({@link ImageImporter}) and for a PDF's page that is one
 * ({@code pdfimport.PicturePages}) alike. {@link #read} a picture, {@link #lay} its words, {@link #finish} the document.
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
 */
public final class Recognition {

    /** The recognition layer's id and name — the layer the words go into. */
    static final String LAYER_ID = "ocr", LAYER_NAME = "Recognized text";
    /** The OCR font: one resource for every page, glyphs minted as the words need them. */
    static final String FONT_ID = "OCR";
    /** Every OCR glyph's advance, in em — the unit the run transform stretches to the word box. */
    static final double ADVANCE = 0.5;
    /** Where {@link OCDText#bounds()} places a run's bottom, below the baseline, in em. */
    static final double DESCENT = 0.2;

    private final OCDDocument doc;
    private final OcrClient ocr;
    private final String lang, prep;
    private final OCDFont font = new OCDFont(FONT_ID).id(FONT_ID).ascent(1 - DESCENT).descent(DESCENT).spaceWidth(ADVANCE);
    private final Redraw.Face face;                         // the redrawn words' face; null = the words stay invisible
    private boolean laid;

    public Recognition(OCDDocument doc, OcrClient ocr, ConvertOptions opts) throws IOException {
        this.doc = doc;
        this.ocr = ocr;
        this.lang = opts.get(ConvertOptions.OCR_LANG);
        this.prep = knownPrep(opts.get(ConvertOptions.OCR_PREP));
        this.face = Redraw.redrawn(opts.get(ConvertOptions.OCR_TEXT)) ? new Redraw.Face() : null;
        glyph(font, ' ');                                   // the word break the analysis re-derives needs a face that maps U+0020
    }

    /** Refuse an OCR option that is none of the known ones, in those words. */
    static void check(ConvertOptions opts) {
        knownPrep(opts.get(ConvertOptions.OCR_PREP));
        Redraw.redrawn(opts.get(ConvertOptions.OCR_TEXT));
    }

    /** Whether the words are drawn in place of the picture's ({@code ocrText=redrawn}). */
    public boolean redraws() { return face != null; }

    /** Whether a picture has no ink left once its words are redrawn: nothing to keep. */
    public static boolean inkless(BufferedImage picture) { return Redraw.inkless(picture); }

    /** The fonts the words took and the layer that says who read them — once, when every picture is laid. */
    public void finish() {
        if (font.glyphCount() > 1) doc.add(font);           // a font only when some page carries words
        if (face != null && face.font.glyphCount() > 1) doc.add(face.font);   // the redrawn words' face, when some were
        if (laid) doc.add(new OCDLayer(LAYER_ID, LAYER_NAME).recognition(new OCDLayer.Recognition(ocr.engine(), prep)).order(doc.layers().size()));
    }

    /** A page's words, and the picture with the redrawn ones erased ({@code null} when none was redrawn). */
    public record Laid(OCDLayerContent content, BufferedImage picture) {}

    /** The words of one picture (PNG or JPEG bytes), as the engine answers them. May run beside others ({@link OcrClient#parallel}). */
    public List<OcrClient.Word> read(byte[] picture, int index) throws IOException {
        List<OcrClient.Word> words;
        try {
            words = ocr.read(prep == null ? picture : prepared(picture, prep), lang);
        } catch (Exception e) {                                             // never a page silently without its words: the conversion stops, said
            throw new IOException("OCR failed on page " + (index + 1) + " (" + ocr.engine() + "): " + e.getMessage(), e);
        }
        if (words.isEmpty())                                                // an engine that answers nothing is said, not taken in silence
            JxLog.warn(Recognition.class, "OCR read no word on page " + (index + 1) + " (" + ocr.engine() + ") \u2014 a blank page, or an engine that answered nothing");
        return words;
    }

    /** The words of one picture laid over it, in a frame of {@code s} points a pixel and {@code ph} points high, y up, its
     *  origin the picture's bottom-left corner. One page at a time: the fonts' glyphs are minted here. */
    public Laid lay(List<OcrClient.Word> words, byte[] bytes, int index, double s, double ph) throws IOException {
        laid = true;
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
        if (face != null) JxLog.info(Recognition.class, "page " + (index + 1) + " (" + ocr.engine() + "), " + words.size() + " word(s): " + tally);
        return new Laid(layer, tally.redrawn > 0 ? img : null);
    }

    private static JxRect orElse(JxRect r, JxRect fallback) { return r != null ? r : fallback; }

    /** The erased picture, in the codec it came in: JPEG for a JPEG (quality 0.92, no alpha), PNG otherwise. */
    public static byte[] encode(BufferedImage img, String ext) throws IOException {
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

    /** A raster as PNG. */
    public static byte[] png(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(img, "png", out)) throw new IOException("cannot re-encode a frame as PNG");
        return out.toByteArray();
    }
}
