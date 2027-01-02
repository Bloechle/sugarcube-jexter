package sugarcube.jexter.write;

import sugarcube.jexter.core.JxPng;
import sugarcube.jexter.core.JxRaster;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSInteger;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.filter.FilterFactory;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.image.BufferedImage;
import java.awt.color.ColorSpace;
import java.awt.image.ColorModel;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * The model's lossless images (PNG bytes) written back as PDF image XObjects that every reader decodes
 * the same way: 8-bit DeviceRGB or DeviceGray samples, an alpha channel as a separate {@code /SMask},
 * Flate with the PNG predictor restricted to ONE row filter, Sub.
 *
 * <p>Why not hand the PNG to PDFBox ({@code createFromByteArray})? Because the predictor rows then keep
 * the filters the PNG encoder chose — measured on a press page, three quarters of the rows Paeth, the rest
 * Up, Average and None. The PDF is correct and Acrobat, PDFBox, poppler and MuPDF agree on it; a
 * downstream PDF→OCD converter did not, and painted flat colours as drifting cyan and magenta stripes —
 * the signature of a Paeth or Average decoder that is subtly wrong. The source it read correctly used Sub
 * on every row (the iText encoder). Sub is the one filter that needs nothing but the current row, so it is
 * the one every decoder gets right; it costs a little compression on photographs and nothing on the flat
 * areas where the stripes showed.
 *
 * <p>A PNG the engine wrote is of that shape already ({@link JxPng}): its data is taken as it lies, without being decoded. One of a few colours goes so
 * too, as {@code /Indexed}, a byte a pixel where RGB takes three.
 *
 * <p>A black-and-white image (a 1-bit PNG: every bilevel scan, every TIFF G4 page re-encoded at import)
 * is written 1-bit DeviceGray, as a fax ({@code CCITTFaxDecode}, G4) or in Flate, whichever is smaller — no row
 * filter at all to get wrong.
 *
 * <p>JPEG bytes are not touched: they go through PDFBox as before and stay DCT, under the {@code /SMask} that
 * {@link #mask} writes when the photograph has one. A 16-bit PNG goes through
 * PDFBox too, which writes it 8-bit DeviceRGB without a predictor — the behaviour before this class.
 */
final class PdfImages {

    private PdfImages() {}

    /** An image ready to be drawn; {@code ink} is the colour to set first when it is a stencil, 0 when it is not. */
    record Placed(PDImageXObject image, int ink) {}

    /** The XObject for one model image: JPEG passes through, PNG is re-encoded as above, anything else
     *  falls back to PDFBox's own reading of the bytes. */
    static Placed create(PDDocument pdf, byte[] bytes, String name) throws IOException {
        int[] wh = JxRaster.dims(bytes);                     // every codec below decodes: the header first
        if (wh != null) JxRaster.check(wh[0], wh[1], "image " + name);
        if (isPng(bytes)) {
            JxPng.Plain plain = JxPng.plain(bytes);
            if (plain != null && plain.depth() > 1) return new Placed(taken(pdf, plain), 0);
            BufferedImage bi = JxRaster.decode(bytes, "image " + name);
            if (bi != null && bilevel(bi)) return new Placed(bilevelImage(pdf, bi), 0);
            if (bi != null && ink(bi) != 0) return new Placed(stencil(pdf, bi), ink(bi));
            if (bi != null && eightBit(bi)) return new Placed(lossless(pdf, bi), 0);
        }
        return new Placed(PDImageXObject.createFromByteArray(pdf, bytes, name), 0);
    }

    /** A photograph's mask as the {@code /SMask} its image names: DeviceGray, 1 or 8 bits, whatever the picture that holds
     *  it; null when no reader knows its bytes. */
    static PDImageXObject mask(PDDocument pdf, byte[] bytes, String name) throws IOException {
        int[] wh = JxRaster.dims(bytes);
        if (wh != null) JxRaster.check(wh[0], wh[1], "mask " + name);
        JxPng.Plain plain = JxPng.plain(bytes);
        if (plain != null && plain.palette() == null && plain.channels() == 1) return taken(pdf, plain);
        BufferedImage bi = JxRaster.decode(bytes, "mask " + name);
        if (bi == null) return null;
        bi = JxRaster.mask(JxRaster.levels(bi), bi.getWidth(), bi.getHeight());
        return bilevel(bi) ? bilevelImage(pdf, bi) : lossless(pdf, bi);
    }

    private static boolean isPng(byte[] b) {
        return b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
    }

    /** Every band 8 bits deep — what {@link #lossless} writes. A 16-bit image keeps PDFBox's own path. */
    private static boolean eightBit(BufferedImage bi) {
        for (int bits : bi.getColorModel().getComponentSize()) if (bits != 8) return false;
        return true;
    }

    /** A 1-bit image, opaque: a 1-bit grey PNG, or a palette of at most two entries that are black and
     *  white. Decided from the PNG's own colour model, never from the pixels — an RGB image that merely
     *  looks black and white stays RGB, because a press reader with a CMYK output intent paints DeviceGray
     *  (black only) and DeviceRGB (rich black) differently. */
    private static boolean bilevel(BufferedImage bi) {
        ColorModel cm = bi.getColorModel();
        if (cm.hasAlpha()) return false;
        if (cm instanceof IndexColorModel icm) {
            if (icm.getMapSize() > 2 || icm.getTransparentPixel() >= 0) return false;
            for (int i = 0; i < icm.getMapSize(); i++) {
                int rgb = icm.getRGB(i) & 0xFFFFFF;
                if (rgb != 0 && rgb != 0xFFFFFF) return false;
            }
            return true;
        }
        return cm.getColorSpace().getType() == ColorSpace.TYPE_GRAY && cm.getComponentSize(0) == 1;
    }

    /** 1-bit DeviceGray, 1 = white. */
    private static PDImageXObject bilevelImage(PDDocument pdf, BufferedImage bi) throws IOException {
        int w = bi.getWidth(), h = bi.getHeight(), stride = (w + 7) / 8;
        byte[] bits = JxRaster.bits(bi);
        ColorModel cm = bi.getColorModel();
        if (bits == null || (cm.getRGB(0) & 0xFFFFFF) != 0 || (cm.getRGB(1) & 0xFFFFFF) != 0xFFFFFF) {       // not said that way: written so
            int[] px = new int[w];
            bits = new byte[stride * h];
            for (int y = 0; y < h; y++) {
                JxRaster.argb(bi, y, px);
                for (int x = 0; x < w; x++) if ((px[x] & 0xFFFFFF) == 0xFFFFFF) bits[y * stride + (x >> 3)] |= (byte) (0x80 >>> (x & 7));
            }
        }
        COSStream st = oneBit(pdf, bits, w, h);
        st.setItem(COSName.COLORSPACE, COSName.DEVICEGRAY);
        return new PDImageXObject(new org.apache.pdfbox.pdmodel.common.PDStream(st), null);
    }

    /** One bit a pixel in the smaller of its two ordinary codings: fax G4, what a scan of letters is written in, and Flate,
     *  which only a dither or a drawing of repeats prefers — tried where G4 gains little. Flate alone made 162 MB of a
     *  book scanned in 20. */
    private static COSStream oneBit(PDDocument pdf, byte[] bits, int w, int h) throws IOException {
        COSStream st = pdf.getDocument().createCOSStream();
        st.setItem(COSName.TYPE, COSName.XOBJECT);
        st.setItem(COSName.SUBTYPE, COSName.IMAGE);
        st.setInt(COSName.WIDTH, w);
        st.setInt(COSName.HEIGHT, h);
        st.setInt(COSName.BITS_PER_COMPONENT, 1);
        byte[] black = new byte[bits.length];                                      // the encoder takes 1 for black, and is read back 0 for black
        for (int i = 0; i < bits.length; i++) black[i] = (byte) ~bits[i];
        COSDictionary fax = new COSDictionary();
        fax.setInt(COSName.COLUMNS, w);
        fax.setInt(COSName.ROWS, h);
        var g4 = new ByteArrayOutputStream(bits.length / 16 + 64);
        FilterFactory.INSTANCE.getFilter(COSName.CCITTFAX_DECODE).encode(new ByteArrayInputStream(black), g4, fax, 0);
        if (g4.size() > bits.length / 12) {
            try (OutputStream out = st.createOutputStream(COSName.FLATE_DECODE)) { out.write(bits); }
            if (st.getLength() <= g4.size()) return st;
        }
        fax.setInt(COSName.K, -1);
        try (OutputStream out = st.createRawOutputStream()) { g4.writeTo(out); }
        st.setItem(COSName.FILTER, COSName.CCITTFAX_DECODE);
        st.setItem(COSName.DECODE_PARMS, fax);
        return st;
    }

    /** The one colour of a picture that is a stencil (a 1-bit palette of an opaque ink and nothing), else 0. */
    private static int ink(BufferedImage bi) {
        if (!(bi.getColorModel() instanceof IndexColorModel cm) || cm.getMapSize() != 2 || JxRaster.bits(bi) == null) return 0;
        int a = cm.getRGB(0), b = cm.getRGB(1);
        return a >>> 24 == 0 && b >>> 24 == 255 ? b : b >>> 24 == 0 && a >>> 24 == 255 ? a : 0;
    }

    /** A stencil as PDF has it, {@code /ImageMask}: a bit a pixel, 0 where the current colour is painted ({@link #ink},
     *  the caller's to set). As RGB under an {@code /SMask} a scanned book of 16 MB was written in 68. */
    private static PDImageXObject stencil(PDDocument pdf, BufferedImage bi) throws IOException {
        int w = bi.getWidth(), h = bi.getHeight(), nothing = ((IndexColorModel) bi.getColorModel()).getAlpha(0) == 0 ? 0 : 1;
        byte[] bits = JxRaster.bits(bi);
        if (nothing == 0) {
            bits = bits.clone();
            for (int i = 0; i < bits.length; i++) bits[i] = (byte) ~bits[i];
        }
        COSStream st = oneBit(pdf, bits, w, h);
        st.setBoolean(COSName.IMAGE_MASK, true);
        return new PDImageXObject(new org.apache.pdfbox.pdmodel.common.PDStream(st), null);
    }

    /** A PNG's data as it lies. */
    private static PDImageXObject taken(PDDocument pdf, JxPng.Plain png) throws IOException {
        COSStream st = pdf.getDocument().createCOSStream();
        try (OutputStream out = st.createRawOutputStream()) { out.write(png.data()); }
        st.setItem(COSName.FILTER, COSName.FLATE_DECODE);
        COSBase space = png.channels() == 3 ? COSName.DEVICERGB : COSName.DEVICEGRAY;
        if (png.palette() != null) {
            COSArray table = new COSArray();
            table.setDirect(true);
            table.add(COSName.INDEXED);
            table.add(COSName.DEVICERGB);
            table.add(COSInteger.get(png.palette().length / 3 - 1));
            table.add(new COSString(png.palette()));
            space = table;
        }
        return new PDImageXObject(new org.apache.pdfbox.pdmodel.common.PDStream(said(st, png.w(), png.h(), png.channels(), png.depth(), space)), null);
    }

    private static PDImageXObject lossless(PDDocument pdf, BufferedImage bi) throws IOException {
        int w = bi.getWidth(), h = bi.getHeight();
        ColorModel cm = bi.getColorModel();
        boolean gray = cm.getNumColorComponents() == 1 && cm.getColorSpace().getType() == ColorSpace.TYPE_GRAY;
        boolean alpha = cm.hasAlpha();
        int n = gray ? 1 : 3;
        byte[] samples = new byte[w * h * n];
        byte[] mask = alpha ? new byte[w * h] : null;
        boolean translucent = false;
        if (gray && !cm.isAlphaPremultiplied()) {
            // Grey is read from the raster, never through getRGB: Java's grey space is LINEAR, so getRGB
            // would re-encode every sample to sRGB and lighten the image. The PNG's samples ARE the values.
            var r = bi.getRaster();
            int[] g = new int[w], a = alpha ? new int[w] : null;
            for (int y = 0, s = 0, m = 0; y < h; y++) {
                r.getSamples(0, y, w, 1, 0, g);
                if (alpha) r.getSamples(0, y, w, 1, 1, a);
                for (int x = 0; x < w; x++) {
                    samples[s++] = (byte) g[x];
                    if (alpha) { mask[m++] = (byte) a[x]; translucent |= a[x] != 255; }
                }
            }
        } else {
            n = 3; samples = gray ? new byte[w * h * 3] : samples; gray = false;
            int[] row = new int[w];
            for (int y = 0, s = 0, m = 0; y < h; y++) {
                JxRaster.argb(bi, y, row);          // sRGB, un-premultiplied, whatever the PNG's own layout
                for (int x = 0; x < w; x++) {
                    int argb = row[x];
                    samples[s++] = (byte) (argb >> 16); samples[s++] = (byte) (argb >> 8); samples[s++] = (byte) argb;
                    if (alpha) { int a = argb >>> 24; mask[m++] = (byte) a; translucent |= a != 255; }
                }
            }
        }
        COSStream image = stream(pdf, samples, w, h, n, gray ? COSName.DEVICEGRAY : COSName.DEVICERGB);
        if (translucent) image.setItem(COSName.SMASK, stream(pdf, mask, w, h, 1, COSName.DEVICEGRAY));
        return new PDImageXObject(new org.apache.pdfbox.pdmodel.common.PDStream(image), null);
    }

    /** One 8-bit image stream: Flate, PNG predictor 15, every row filtered with Sub (type 1). */
    private static COSStream stream(PDDocument pdf, byte[] samples, int w, int h, int n, COSName space) throws IOException {
        COSStream st = pdf.getDocument().createCOSStream();
        int stride = w * n;
        byte[] rowOut = new byte[stride + 1];
        rowOut[0] = 1;   // Sub
        try (OutputStream out = st.createOutputStream(COSName.FLATE_DECODE)) {
            for (int y = 0; y < h; y++) {
                int o = y * stride;
                for (int i = 0; i < stride; i++)
                    rowOut[i + 1] = (byte) (samples[o + i] - (i >= n ? samples[o + i - n] : 0));
                out.write(rowOut);
            }
        }
        return said(st, w, h, n, 8, space);
    }

    /** What the rows of a PNG in {@code st} are. */
    private static COSStream said(COSStream st, int w, int h, int n, int depth, COSBase space) {
        st.setItem(COSName.TYPE, COSName.XOBJECT);
        st.setItem(COSName.SUBTYPE, COSName.IMAGE);
        st.setInt(COSName.WIDTH, w);
        st.setInt(COSName.HEIGHT, h);
        st.setInt(COSName.BITS_PER_COMPONENT, depth);
        st.setItem(COSName.COLORSPACE, space);
        COSDictionary parms = new COSDictionary();
        parms.setDirect(true);   // inline in the image, as every producer writes it — not one object each
        parms.setInt(COSName.PREDICTOR, 15);
        parms.setInt(COSName.COLORS, n);
        parms.setInt(COSName.BITS_PER_COMPONENT, depth);
        parms.setInt(COSName.COLUMNS, w);
        st.setItem(COSName.DECODE_PARMS, parms);
        return st;
    }
}
