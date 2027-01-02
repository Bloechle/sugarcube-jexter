package sugarcube.jexter.pdfimport;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.graphics.color.PDColorSpace;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.color.PDICCBased;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.core.JxParallel;
import sugarcube.jexter.core.JxRaster;
import sugarcube.jexter.ocd.model.OCDDocument;

import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/**
 * The pictures of a PDF as the document holds them: each decoded and stored once however many pages draw it, a JPEG a
 * browser shows as it is left as it is, a photograph's mask beside it, a picture of one bit a pixel kept at one bit.
 *
 * <p>The large ones that must be decoded are begun AHEAD of the page that draws them ({@link #ahead}), side by side: a
 * scan of 277 pages spent a minute there, one page at a time. A piece works on a copy of its own, for a parsed PDF is
 * read by one thread only, and gives back bytes; the document is written here, in the pages' order.
 */
final class PictureStore implements AutoCloseable {

    /** A picture of the source as the document holds it: its resource, its mask's or null, the pixels it is seen at. */
    record Picture(String ref, String mask, int width, int height) {}
    /** What tells one stored picture from another: its stream, and the ink of a stencil (0 for any other). */
    private record Key(COSStream stream, int ink, boolean smooth) {}
    /** A picture ready to be stored. */
    private record Made(String ext, byte[] data, byte[] mask, int width, int height) {}

    private final OCDDocument doc;
    private final Map<Key, Picture> stored = new HashMap<>();
    PictureStore(OCDDocument doc) { this.doc = doc; }

    /** The picture put in the document, once; null when nothing of it can be read. {@code ink}: a stencil's, else 0.
     *  {@code smooth}: it is drawn large, and its source asks that its few pixels melt into one another. They do, here:
     *  nothing downstream carries the wish. Once a picture, whatever the sizes it is drawn at. */
    Picture of(PDImage pdImage, int ink, boolean smooth) throws IOException {
        if (!(pdImage instanceof PDImageXObject xo)) return put(make(pdImage, ink, smooth));
        var key = new Key(xo.getCOSObject(), ink, smooth);
        if (!stored.containsKey(key)) {
            Future<Made> begun = begunAhead.remove(xo.getCOSObject());
            Made made = null;
            if (begun != null) try { made = JxParallel.get(begun); } catch (ExecutionException again) { begun = null; }   // here, it says why
            stored.put(key, put(begun != null ? made : make(pdImage, ink, smooth)));
        }
        return stored.get(key);
    }

    private Picture put(Made m) {
        return m == null ? null : new Picture(doc.storeImage(m.ext, m.data), m.mask == null ? null : doc.storeImage("png", m.mask), m.width, m.height);
    }

    // ── ahead of the pages ──

    /** A picture under this is decoded when its page comes. */
    private static final int LARGE = 500_000;
    /** A page naming more pictures than this may be sharing the whole book's list: nothing says it draws them. */
    private static final int LISTED = 8;
    /** How deep in its forms a page's pictures are looked for. */
    private static final int NESTED = 2;

    private final Map<COSStream, Future<Made>> begunAhead = new HashMap<>();
    private final Map<COSBase, COSBase> shared = new IdentityHashMap<>();          // the copies of what many pictures name: a profile, JBIG2's symbols
    private int seen;                                                              // the pages looked at

    /** Before page {@code i} is read: the large pictures of the pages that follow begun, as many as there are threads for. */
    void ahead(PDDocument pdf, int i) {
        if (JxParallel.WIDTH == 1) return;
        long busy = begunAhead.values().stream().filter(f -> !f.isDone()).count();
        for (seen = Math.max(seen, i); seen < Math.min(pdf.getNumberOfPages(), i + 4 * JxParallel.WIDTH) && busy < 2L * JxParallel.WIDTH; seen++)
            for (PDImageXObject xo : large(pdf.getPage(seen).getResources())) try {
                COSStream alone = (COSStream) copy(xo.getCOSObject(), 0);
                // a device space, or one the page names, is the page's to say (/DefaultRGB): the copy, which has no page, is told
                if (xo.getCOSObject().getDictionaryObject(COSName.COLORSPACE, COSName.CS) instanceof COSName && xo.getColorSpace().getCOSObject() instanceof COSArray said)
                    alone.setItem(COSName.COLORSPACE, shared.computeIfAbsent(said, k -> copied(said)));
                PDImageXObject own = new PDImageXObject(new PDStream(alone), null);
                begunAhead.put(xo.getCOSObject(), JxParallel.begin((long) xo.getWidth() * xo.getHeight(), () -> make(own, 0, false)));
                busy++;
            } catch (IOException | RuntimeException left) { /* its page will say what is wrong with it */ }
    }

    /** The large pictures {@code r} names, and those of the forms it names: an article's figure is a form, its photographs inside. */
    private List<PDImageXObject> large(PDResources r) {
        List<PDImageXObject> out = new ArrayList<>();
        large(r, 0, out);
        return out;
    }
    private void large(PDResources r, int deep, List<PDImageXObject> out) {
        if (r == null) return;
        int pictures = 0, forms = 0;
        for (COSName name : r.getXObjectNames()) if (r.isImageXObject(name)) pictures++; else forms++;
        for (COSName name : r.getXObjectNames()) try {
            if (!r.isImageXObject(name)) {
                if (deep < NESTED && forms <= LISTED && r.getXObject(name) instanceof PDFormXObject form) large(form.getResources(), deep + 1, out);
                continue;
            }
            if (r.getXObject(name) instanceof PDImageXObject xo && pictures <= LISTED && out.stream().noneMatch(o -> o.getCOSObject() == xo.getCOSObject()) && !xo.isStencil() && (long) xo.getWidth() * xo.getHeight() >= LARGE
                    && !begunAhead.containsKey(xo.getCOSObject()) && !stored.containsKey(new Key(xo.getCOSObject(), 0, false)) && !travels(xo)) out.add(xo);
        } catch (IOException | RuntimeException left) { /* idem */ }
    }

    private static final Set<COSName> LEFT = Set.of(COSName.METADATA, COSName.OC, COSName.PARENT, COSName.getPDFName("PieceInfo"), COSName.getPDFName("Alternates"),
            COSName.getPDFName("OPI"), COSName.getPDFName("StructParent"));
    private static final Set<COSName> SHARED = Set.of(COSName.COLORSPACE, COSName.DECODE_PARMS);

    private COSBase copied(COSBase o) {
        try { return copy(o, 1); } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
    }
    /** {@code o} and all it names, in memory, read from the file now. */
    private COSBase copy(COSBase o, int deep) throws IOException {
        if (deep > 32) throw new IOException("a picture's dictionary nests too deep");
        if (o instanceof COSObject ref) o = ref.getObject();
        if (o instanceof COSArray a) {
            COSArray out = new COSArray();
            for (int i = 0; i < a.size(); i++) out.add(copy(a.get(i), deep + 1));
            return out;
        }
        if (!(o instanceof COSDictionary d)) return o;
        COSDictionary out = d instanceof COSStream ? new COSStream() : new COSDictionary();
        for (var e : d.entrySet()) {
            if (LEFT.contains(e.getKey()) || COSName.LENGTH.equals(e.getKey())) continue;
            COSBase v = e.getValue() instanceof COSObject ref ? ref.getObject() : e.getValue();
            if (v == null) continue;
            if (SHARED.contains(e.getKey())) { if (!shared.containsKey(v)) shared.put(v, copy(v, deep + 1)); v = shared.get(v); }
            else v = copy(v, deep + 1);
            out.setItem(e.getKey(), v);
        }
        if (d instanceof COSStream s) try (var in = s.createRawInputStream(); var to = ((COSStream) out).createRawOutputStream()) { in.transferTo(to); }
        return out;
    }

    @Override public void close() {
        for (var f : begunAhead.values()) f.cancel(true);
        begunAhead.clear();
        shared.clear();
    }

    // ── one picture ──

    /** The picture as it will be stored, by this thread or a piece's; null when nothing of it can be read. */
    private static Made make(PDImage pdImage, int ink, boolean smooth) throws IOException {
        // A stencil (ImageMask) has no colours of its own: it paints the CURRENT non-stroking
        // colour through its 1-bit mask. getImage() would give black — it is stored in the live
        // fill colour instead (what PageDrawer paints).
        // The pass-through decision is taken FIRST: when the compressed bytes travel as they are, the
        // only thing wanted from the image is its pixel size, which the dictionary already states.
        // Decoding a photograph to read two integers and throw the raster away is pure loss — the
        // newspaper corpus spends most of its image time there.
        // A photograph under a mask stays a photograph: its JPEG and its mask are stored apart, as PDF states them. One
        // PNG with alpha held 256 of them in 365 MB for a file of 32.
        PDImageXObject xo = pdImage instanceof PDImageXObject x ? x : null;
        boolean lossy = wasLossy(pdImage), masked = xo != null && !xo.isStencil() && PictureMask.any(xo);
        BufferedImage mask = lossy && masked && PictureMask.apart(xo) ? PictureMask.of(xo) : null;
        byte[] jpeg = masked && mask == null ? null : passThrough(pdImage);
        if (jpeg != null) {                                    // already a browser-ready JPEG — keep it
            int w = pdImage.getWidth(), h = pdImage.getHeight();
            return w <= 0 || h <= 0 ? null : made("jpg", jpeg, mask, w, h);
        }
        // PDF states the size in the dictionary, and a few bytes of deflate can back 40000 × 40000 pixels: PDFBox
        // buffers the whole decoded stream before a pixel is drawn, so the size is checked BEFORE decoding.
        JxRaster.check(pdImage.getWidth(), pdImage.getHeight(), pdImage.isStencil() ? "a stencil mask" : "an image");
        BufferedImage bi = pdImage.isStencil() ? PictureMask.stencil(pdImage, ink)
                : masked && mask == null ? decoded(pdImage)                    // its mask made one with it
                : xo == null ? decoded(pdImage) : opaque(xo);
        if (bi == null) return null;
        boolean photo = !bi.getColorModel().hasAlpha() && lossy;
        if (smooth && !photo) bi = JxRaster.smoothed(bi);
        return made(photo ? "jpg" : "png", photo ? JxRaster.jpeg(bi) : JxRaster.png(bi), mask, bi.getWidth(), bi.getHeight());
    }
    private static Made made(String ext, byte[] data, BufferedImage mask, int w, int h) throws IOException {
        return mask == null || JxRaster.full(mask) ? new Made(ext, data, null, w, h)              // one that hides nothing is none
                : new Made(ext, data, JxRaster.png(mask), Math.max(w, mask.getWidth()), Math.max(h, mask.getHeight()));
    }

    /**
     * The image's pixels — with the one codec PDFBox cannot read on its own handled here.
     *
     * <p>PDFBox asks ImageIO for a "JPEG2000" reader and throws {@code MissingImageReaderException}
     * when the JAI tools are absent, which they are: the engine ships PDFBox and jbig2 and nothing
     * else. The image was then lost WITHOUT A WORD — on a press page that is a full-page
     * advertisement gone, and whatever sits under it showing through. {@link JpxImage} decodes the
     * codestream with the vendored JJ2000 instead. PDFBox is still asked first, so a host that does
     * have a JAI plugin keeps using it; only a JPX image takes this path, and a failure anywhere
     * else propagates exactly as before.
     */
    private static BufferedImage decoded(PDImage pdImage) throws IOException {
        if (!(pdImage instanceof PDImageXObject xo)) return pdImage.getImage();
        try {
            return pdImage.getImage();
        } catch (IOException | RuntimeException unreadable) {
            // The ASK is the failure itself, not the declared filter: one corpus image declares
            // /FlateDecode and is handed to PDFBox's JPX filter all the same. JpxImage checks the
            // bytes and returns null when they are not a codestream, so a non-JPX failure costs one
            // read and the image is reported lost exactly as it was before.
            BufferedImage bi = JpxImage.rescue(xo);
            if (bi == null) JxLog.warn(PictureStore.class, "image dropped, cannot decode: " + unreadable.getMessage());
            return bi;
        }
    }

    /** A picture's pixels without its mask, which it has not or is stored beside it. */
    private static BufferedImage opaque(PDImageXObject xo) {
        try {
            BufferedImage bi = bits(xo);
            if (bi == null) bi = CmykJpeg.decode(xo);
            if (bi == null) bi = CmykTable.picture(xo);
            return bi != null ? bi : xo.getOpaqueImage();
        }
        catch (IOException | RuntimeException unreadable) {
            BufferedImage bi = JpxImage.opaque(xo);
            if (bi == null) JxLog.warn(PictureStore.class, "image dropped, cannot decode: " + unreadable.getMessage());
            return bi;
        }
    }

    /** A picture of one bit a pixel as it is, seen in its two colours; null when it is none. PDFBox gives a byte a pixel, and
     *  a scan of 63 million went eight times through the deflater. What the data lacks says 0, as there. */
    private static BufferedImage bits(PDImageXObject xo) throws IOException {
        if (xo.isStencil() || xo.getBitsPerComponent() != 1 || xo.getColorKeyMask() != null || chain(xo).matches(".*(DCT|JPX)Decode.*")) return null;
        PDColorSpace cs = xo.getColorSpace();
        if (cs == null || cs.getNumberOfComponents() != 1) return null;
        int w = xo.getWidth(), h = xo.getHeight(), read;
        byte[] bits = new byte[Math.multiplyExact((w + 7) / 8, h)];
        try (var in = xo.createInputStream()) { read = in.readNBytes(bits, 0, bits.length); }
        COSArray decode = xo.getDecode();
        if (decode != null && decode.size() >= 2 && decode.toFloatArray()[0] > decode.toFloatArray()[1]) for (int i = 0; i < read; i++) bits[i] = (byte) ~bits[i];
        int zero = 0xFF000000, one = 0xFFFFFFFF;
        if (cs != PDDeviceGray.INSTANCE) {                                         // the space's own word on its two values, as PDFBox asks it
            WritableRaster two = Raster.createBandedRaster(DataBuffer.TYPE_BYTE, 2, 2, 1, null);
            for (int y = 0; y < 2; y++) two.setSample(1, y, 0, 255);
            BufferedImage said = cs.toRGBImage(two);
            zero = said.getRGB(0, 0) | 0xFF000000;
            one = said.getRGB(1, 0) | 0xFF000000;
        }
        return JxRaster.ofBits(bits, w, h, zero, one);
    }

    private static String chain(PDImageXObject xo) {
        COSBase filters = xo.getCOSObject().getFilters();
        return filters == null ? "" : filters.toString();
    }

    /** Whether the source's own codec already threw pixels away: a JPEG, or a JPEG 2000 under a quarter of its samples (a
     *  reversible one never gets there). Decoded (a CMYK photograph, a codec no browser reads), it is stored lossy again. */
    private static boolean wasLossy(PDImage pdImage) {
        if (!(pdImage instanceof PDImageXObject xo)) return false;
        String chain = chain(xo);
        if (chain.contains("DCTDecode")) return true;
        return chain.contains("JPXDecode") && xo.getCOSObject().getLength() * 4L < (long) xo.getWidth() * xo.getHeight() * Math.max(1, bands(xo));
    }
    private static int bands(PDImageXObject xo) {
        try { return xo.getColorSpace().getNumberOfComponents(); } catch (IOException | RuntimeException e) { return 3; }   // a JPX may keep its colour space to itself
    }

    /** The image's own compressed bytes when they can be shown as they are, else {@code null}.
     *
     *  <p>Decoding a JPEG and re-encoding it as PNG is lossless in pixels and ruinous in bytes: measured
     *  26× on a newspaper page, where 38 KB of source photographs became 997 KB and made up most of the
     *  container. A JPEG that a browser already renders correctly should simply travel.
     *
     *  <p>Every condition below is a case where it would NOT render correctly, so the pixels must be
     *  decoded after all: a stencil paints the fill colour through a mask rather than its own content; a
     *  {@code /Decode} array inverts or remaps samples the codec knows nothing about; a profile that is not sRGB's
     *  means other colours than the samples say ({@link PdfColors#showsAsStated}); and a CMYK JPEG is the classic browser trap — Adobe's
     *  inverted APP14 flavour renders with swapped colours in engines that accept it at all. A mask is the
     *  caller's: a JPEG has no alpha channel, so it travels beside the photograph. */
    private static byte[] passThrough(PDImage pdImage) {
        if (!(pdImage instanceof PDImageXObject xo) || !travels(xo)) return null;
        try {
            byte[] raw;                      // a chain like [FlateDecode, DCTDecode] holds the JPEG once its outer filters ran
            try (var in = xo.getStream().createInputStream(java.util.List.of(COSName.DCT_DECODE.getName()))) { raw = in.readAllBytes(); }
            if (raw.length < 4 || (raw[0] & 0xFF) != 0xFF || (raw[1] & 0xFF) != 0xD8) return null;
            return bare(raw);
        } catch (Exception e) {
            return null;   // anything unexpected → decode it, the slow path is always correct
        }
    }
    /** A JPEG without what a PDF takes no notice of and a browser obeys: a colour profile of its own (APP2), a camera's orientation (APP1). The
     *  page's word on a picture is its dictionary's. A cover in DeviceRGB came out dark, its file holding another space. */
    private static byte[] bare(byte[] jpeg) {
        var out = new java.io.ByteArrayOutputStream(jpeg.length);
        out.write(jpeg, 0, 2);
        int at = 2;
        while (at + 4 <= jpeg.length && (jpeg[at] & 0xFF) == 0xFF) {
            int marker = jpeg[at + 1] & 0xFF;
            if (marker == 0xFF) { at++; continue; }                                  // a fill byte
            if (marker == 0xDA) break;                                               // the picture itself
            int end = at + 2 + ((jpeg[at + 2] & 0xFF) << 8 | jpeg[at + 3] & 0xFF);
            if (marker < 0xC0 || end > jpeg.length || end < at + 4) return jpeg;       // no file to take apart
            if (marker != 0xE1 && marker != 0xE2) out.write(jpeg, at, end - at);
            at = end;
        }
        out.write(jpeg, at, jpeg.length - at);
        return out.size() == jpeg.length ? jpeg : out.toByteArray();
    }

    private static boolean travels(PDImageXObject xo) {
        try {
            if (xo.isStencil() || xo.getDecode() != null) return false;
            var cs = xo.getColorSpace();
            // DeviceRGB / DeviceGray, and the ICCBased spaces that ACTUALLY carry them: a photograph
            // written by any real producer is ICCBased, never DeviceRGB, and rejecting it would leave the
            // fast path firing on nothing. What matters is the component count — 3 or 1 — because that is
            // what decides whether a browser's JPEG decoder gets it right. Four components is CMYK, the
            // classic trap: Adobe's inverted APP14 flavour renders with swapped colours where it renders
            // at all, so it goes down the decode path.
            int comps = cs == null ? 0 : cs.getNumberOfComponents();
            boolean plain = cs instanceof PDDeviceRGB || cs instanceof PDDeviceGray
                    || (cs instanceof PDICCBased && (comps == 3 || comps == 1) && PdfColors.showsAsStated(cs));
            return plain && chain(xo).contains("DCTDecode");
        } catch (IOException | RuntimeException unread) { return false; }
    }
}
