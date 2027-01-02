package sugarcube.jexter.core;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * The one decode of a stored picture, and it is bounded.
 *
 * <p>A PNG states its size in its header and a few bytes of deflate can back it: 1.5 MB declaring
 * 40000 × 40000 pixels decodes to 6.4 GB. The engine stores pictures as they come (a scan byte for byte, a
 * container's images as given) and decodes them later — to render, to export, to redact — so the size is read
 * from the HEADER first, and a picture past {@link #MAX_PIXELS} is refused with its dimensions instead of
 * being decoded. A 600 dpi A3 scan is about 70 million pixels.
 */
public final class JxRaster {

    private JxRaster() {}

    /** The most pixels a picture may declare. */
    public static final long MAX_PIXELS = 100_000_000L;

    /** Refuse {@code w × h} past {@link #MAX_PIXELS}, naming {@code what}. */
    public static void check(long w, long h, String what) throws IOException {
        if (w * h > MAX_PIXELS)
            throw new IOException(what + " is " + w + " × " + h + " pixels, past the " + MAX_PIXELS / 1_000_000
                    + " million a picture may have — refused");
    }

    /** Width and height from the header alone, or null when no reader knows the bytes. */
    public static int[] dims(byte[] data) {
        if (data == null || data.length == 0) return null;
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> it = in == null ? null : ImageIO.getImageReaders(in);
            if (it == null || !it.hasNext()) return null;
            ImageReader r = it.next();
            try { r.setInput(in); return new int[]{ r.getWidth(0), r.getHeight(0) }; }
            finally { r.dispose(); }
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    /** The picture decoded, after its header passed {@link #check}; null when no reader knows the bytes. */
    public static BufferedImage decode(byte[] data, String what) throws IOException {
        int[] wh = dims(data);
        if (wh == null) return null;
        check(wh[0], wh[1], what);
        BufferedImage bits = JxPng.read(data);
        return bits != null ? bits : ImageIO.read(new ByteArrayInputStream(data));
    }

    /**
     * The one PNG encoding of a raster the engine stores: one byte a pixel and a colour table when it holds 256
     * colours or fewer, else as it is. A PDF's indexed image (a photograph reduced to 256 colours, a logo) decoded
     * to 24-bit and written back took two to three times its source's bytes — 2.1 MB for a 1.3 MB picture. The
     * pixels are the same, exactly; a raster already paletted, 1-bit or grey is written as it is. By {@link JxPng} but for alpha and sixteen bits.
     */
    public static byte[] png(BufferedImage img) throws IOException {
        BufferedImage out = img.getColorModel() instanceof IndexColorModel || img.getColorModel().getPixelSize() <= 8
                ? img : paletted(img);
        if (out != null && out.getColorModel() instanceof IndexColorModel cm && cm.getPixelSize() == 1) {
            byte[] bits = JxPng.bits(out);
            if (bits != null) return JxPng.write(bits, out.getWidth(), out.getHeight(), 1, new int[] { cm.getRGB(0), cm.getMapSize() > 1 ? cm.getRGB(1) : 0xFF000000 });
        }
        byte[] plain = plain(out == null ? img : out);
        if (plain != null) return plain;
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        if (!ImageIO.write(out == null ? img : out, "png", b)) throw new IOException("no PNG writer for this raster");
        return b.toByteArray();
    }

    /** {@code img} by {@link JxPng}: a byte a pixel in a table of opaque colours, or opaque samples of eight bits; else null. */
    private static byte[] plain(BufferedImage img) throws IOException {
        int w = img.getWidth(), h = img.getHeight(), n = img.getRaster().getNumBands();
        var cm = img.getColorModel();
        if (cm.hasAlpha() || img.getRaster().getTransferType() != java.awt.image.DataBuffer.TYPE_BYTE && img.getType() != BufferedImage.TYPE_INT_RGB) return null;
        for (int bits : cm.getComponentSize()) if (bits != 8) return null;
        if (cm instanceof IndexColorModel ? cm.getPixelSize() != 8 || n != 1 : n != 1 && n != 3) return null;
        byte[] samples = new byte[w * h * n];
        if (img.getType() == BufferedImage.TYPE_INT_RGB) {
            int[] row = new int[w];
            for (int y = 0, i = 0; y < h; y++) {
                img.getRaster().getDataElements(0, y, w, 1, row);
                for (int p : row) { samples[i++] = (byte) (p >> 16); samples[i++] = (byte) (p >> 8); samples[i++] = (byte) p; }
            }
        } else {
            byte[] row = new byte[w * n];
            for (int y = 0; y < h; y++) System.arraycopy((byte[]) img.getRaster().getDataElements(0, y, w, 1, row), 0, samples, y * w * n, w * n);
        }
        if (!(cm instanceof IndexColorModel table)) return JxPng.samples(samples, w, h, n);
        int[] colours = new int[table.getMapSize()];
        table.getRGBs(colours);
        return JxPng.write(samples, w, h, 8, colours);
    }

    /** An opaque {@code img} as a JPEG that keeps every pixel's colour (4:4:4) at a quality no eye parts from the original:
     *  for a picture that WAS lossy and had to be decoded. As PNG it is five to ten times its source, the source's own
     *  losses kept exactly: a book of 89 MB of CMYK photographs made a container of 475. */
    public static byte[] jpeg(BufferedImage img) throws IOException {
        boolean gray = img.getColorModel().getNumColorComponents() == 1;
        BufferedImage in = new BufferedImage(img.getWidth(), img.getHeight(), gray ? BufferedImage.TYPE_BYTE_GRAY : BufferedImage.TYPE_INT_RGB);
        var g = in.createGraphics();
        try { g.drawImage(img, 0, 0, null); } finally { g.dispose(); }
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        var b = new ByteArrayOutputStream();
        try (var out = ImageIO.createImageOutputStream(b)) {
            var how = writer.getDefaultWriteParam();
            how.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
            how.setCompressionQuality(0.95f);
            var meta = writer.getDefaultImageMetadata(new javax.imageio.ImageTypeSpecifier(in), how);
            if (!gray) {                                                   // the JDK halves the colours unless told
                var root = meta.getAsTree("javax_imageio_jpeg_image_1.0");
                var parts = ((org.w3c.dom.Element) root).getElementsByTagName("componentSpec");
                for (int i = 0; i < parts.getLength(); i++) {
                    ((org.w3c.dom.Element) parts.item(i)).setAttribute("HsamplingFactor", "1");
                    ((org.w3c.dom.Element) parts.item(i)).setAttribute("VsamplingFactor", "1");
                }
                meta.setFromTree("javax_imageio_jpeg_image_1.0", root);
            }
            writer.setOutput(out);
            writer.write(null, new javax.imageio.IIOImage(in, null, meta), how);
        } finally { writer.dispose(); }
        return b.toByteArray();
    }

    // ── one bit a pixel ──

    /** The rows of a one-bit raster, eight pixels a byte; null when it is no such raster. Not to be written to. */
    public static byte[] bits(BufferedImage img) { return JxPng.bits(img); }

    /** The one-bit picture over {@code bits} (rows on whole bytes), its values 0 and 1 seen as two ARGB colours. */
    public static BufferedImage ofBits(byte[] bits, int w, int h, int zero, int one) { return JxPng.image(bits, w, h, new int[] { zero, one }); }

    private static final int TONES = 4;
    private static final java.lang.invoke.VarHandle LONG = java.lang.invoke.MethodHandles.byteArrayViewVarHandle(long[].class, java.nio.ByteOrder.BIG_ENDIAN);

    /**
     * A one-bit picture down to {@code w × h} as a PNG of four tones between its two colours: each pixel says how much of
     * the second it covers. A scan's 600 dots an inch read as well at 200 so, for less than its own bytes and a tenth of
     * its pixels, which a reader holds in memory four bytes each.
     *
     * @param bits its rows ({@link #bits})
     * @param zero what 0 is seen as, ARGB
     * @param one  what 1 is seen as
     */
    public static byte[] toned(byte[] bits, int sw, int sh, int zero, int one, int w, int h) throws IOException {
        int[] colours = new int[TONES];
        for (int k = 0; k < TONES; k++) {
            int o = (one >>> 24) * k, z = (zero >>> 24) * (TONES - 1 - k), seen = o + z, c = (seen + (TONES - 1) / 2) / (TONES - 1) << 24;
            for (int s = 16; s >= 0 && seen > 0; s -= 8) c |= ((one >> s & 255) * o + (zero >> s & 255) * z + seen / 2) / seen << s;
            colours[k] = c;
        }
        if (sw / w > 48) return png(reduced(ofBits(bits, sw, sh, zero, one), w, h));                   // past what one read holds
        int stride = (sw + 7) / 8, line = (w * 2 + 7) / 8;
        byte[] out = new byte[line * h], in = java.util.Arrays.copyOf(bits, bits.length + 8);
        int[][] xs = spans(sw, w), ys = spans(sh, h);
        int[] ones = new int[w];
        for (int y = 0; y < h; y++) {
            java.util.Arrays.fill(ones, 0);
            for (int k = ys[0][y]; k <= ys[1][y]; k++) {
                int share = k == ys[0][y] ? ys[2][y] : k == ys[1][y] ? ys[3][y] : UNIT;
                for (int x = 0; x < w; x++) {                                      // the bits of a target at once: all of them, less what of the outer two is its neighbours'
                    int first = xs[0][x], n = xs[1][x] - first + 1;
                    long b = (long) LONG.get(in, k * stride + (first >> 3)) << (first & 7) >>> 64 - n;
                    ones[x] += share * (Long.bitCount(b) * UNIT - (int) (b >>> n - 1) * (UNIT - xs[2][x]) - (n == 1 ? 0 : (int) (b & 1) * (UNIT - xs[3][x])));
                }
            }
            for (int x = 0; x < w; x++) {
                int all = ys[4][y] * xs[4][x];
                out[y * line + (x >> 2)] |= (byte) ((ones[x] * (TONES - 1) + all / 2) / all << 6 - (x & 3) * 2);
            }
        }
        return JxPng.write(out, w, h, 2, colours);
    }

    // ── a picture and its mask ──

    /** What a picture with alpha shows, without its alpha: what is not seen takes the mean of what is seen beside it, by the
     *  square a JPEG codes, so that no edge is drawn there. */
    public static BufferedImage unmasked(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight(), last = 0xFFFFFF;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] px = ((java.awt.image.DataBufferInt) out.getRaster().getDataBuffer()).getData(), row = new int[w];
        for (int y = 0; y < h; y++) { argb(img, y, row); System.arraycopy(row, 0, px, y * w, w); }
        for (int by = 0; by < h; by += 16) for (int bx = 0; bx < w; bx += 16) {
            long r = 0, g = 0, b = 0, n = 0;
            int ey = Math.min(h, by + 16), ex = Math.min(w, bx + 16), none = 0;
            for (int y = by; y < ey; y++) for (int x = bx; x < ex; x++) {
                int p = px[y * w + x], a = p >>> 24;
                if (a == 0) none++;
                r += (p >> 16 & 255) * a; g += (p >> 8 & 255) * a; b += (p & 255) * a; n += a;
            }
            if (none == 0) continue;
            if (n > 0) last = (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
            for (int y = by; y < ey; y++) for (int x = bx; x < ex; x++) if (px[y * w + x] >>> 24 == 0) px[y * w + x] = last;
        }
        return out;
    }

    /** The alpha of a picture as the mask it is ({@link #mask}). */
    public static BufferedImage alpha(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        byte[] levels = new byte[w * h];
        int[] row = new int[w];
        for (int y = 0, i = 0; y < h; y++) { argb(img, y, row); for (int x = 0; x < w; x++) levels[i++] = (byte) (row[x] >>> 24); }
        return mask(levels, w, h);
    }

    /** A picture as it is seen on white paper. */
    public static BufferedImage onWhite(BufferedImage img) {
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        try { g.drawImage(img, 0, 0, java.awt.Color.WHITE, null); } finally { g.dispose(); }
        return out;
    }

    /** What each pixel of a mask says, 0 (nothing seen) to 255: its grey, or the luminance of a coloured one (the rule
     *  of an SVG {@code <mask>}). A grey is read from the raster: Java's grey space is linear, {@code getRGB} lightens it. */
    public static byte[] levels(BufferedImage mask) {
        int w = mask.getWidth(), h = mask.getHeight();
        byte[] out = new byte[w * h];
        int[] row = new int[w];
        boolean grey = mask.getRaster().getNumBands() == 1 && !(mask.getColorModel() instanceof IndexColorModel);
        int bits = mask.getColorModel().getComponentSize(0), top = (1 << bits) - 1;
        byte[] packed = JxPng.bits(mask);
        if (packed != null) {
            byte[] of = new byte[2];                                               // what each of its two values says
            for (int v = 0; v < 2; v++) of[v] = grey ? (byte) -v : level(mask.getColorModel().getRGB(v));
            int stride = (w + 7) / 8;
            for (int y = 0, i = 0; y < h; y++) for (int x = 0; x < w; x++) out[i++] = of[packed[y * stride + (x >> 3)] >> 7 - (x & 7) & 1];
            return out;
        }
        for (int y = 0, i = 0; y < h; y++) {
            if (grey) mask.getRaster().getSamples(0, y, w, 1, 0, row);
            else argb(mask, y, row);
            for (int x = 0; x < w; x++) {
                int p = row[x];
                out[i++] = (byte) (grey ? bits == 8 ? p : (int) (p * 255L / top) : level(p));
            }
        }
        return out;
    }
    private static byte level(int argb) {
        return (byte) ((77 * (argb >> 16 & 255) + 150 * (argb >> 8 & 255) + 29 * (argb & 255) >> 8) * (argb >>> 24) / 255);
    }

    /** {@code levels} as the grey picture a mask is stored as, one bit a pixel when it only says all or nothing. */
    public static BufferedImage mask(byte[] levels, int w, int h) {
        boolean bilevel = true;
        for (int i = 0; bilevel && i < levels.length; i++) bilevel = levels[i] == 0 || levels[i] == -1;
        BufferedImage out = new BufferedImage(w, h, bilevel ? BufferedImage.TYPE_BYTE_BINARY : BufferedImage.TYPE_BYTE_GRAY);
        byte[] held = ((java.awt.image.DataBufferByte) out.getRaster().getDataBuffer()).getData();
        if (!bilevel) System.arraycopy(levels, 0, held, 0, w * h);
        else for (int y = 0, i = 0, stride = (w + 7) / 8; y < h; y++)
            for (int x = 0; x < w; x++) if (levels[i++] != 0) held[y * stride + (x >> 3)] |= (byte) (0x80 >> (x & 7));
        return out;
    }

    /** A grey picture as three equal channels: Java2D resamples a grey raster through its linear space, and its values move. */
    public static BufferedImage channels(BufferedImage grey) {
        int w = grey.getWidth(), h = grey.getHeight();
        byte[] levels = levels(grey);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] px = ((java.awt.image.DataBufferInt) out.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < px.length; i++) px[i] = (levels[i] & 255) * 0x010101;
        return out;
    }

    /** The pixels a smoothly enlarged picture is given on its longer side, about: more than a page shows of it at two points a pixel. */
    private static final int SMOOTH = 600;

    /** A picture of few pixels enlarged, they melted into one another; one that has enough, as it is. */
    public static BufferedImage smoothed(BufferedImage img) {
        int times = SMOOTH / Math.max(img.getWidth(), img.getHeight());
        if (times < 2) return img;
        int w = img.getWidth() * times, h = img.getHeight() * times;
        boolean alpha = img.getColorModel().hasAlpha();
        BufferedImage out = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            double v = Math.clamp((y + 0.5) / times - 0.5, 0, img.getHeight() - 1);
            int y0 = (int) v, y1 = Math.min(y0 + 1, img.getHeight() - 1);
            for (int x = 0; x < w; x++) {
                double u = Math.clamp((x + 0.5) / times - 0.5, 0, img.getWidth() - 1);
                int x0 = (int) u, x1 = Math.min(x0 + 1, img.getWidth() - 1);
                out.setRGB(x, y, mix(mix(img.getRGB(x0, y0), img.getRGB(x1, y0), u - x0), mix(img.getRGB(x0, y1), img.getRGB(x1, y1), u - x0), v - y0));
            }
        }
        return out;
    }
    /** {@code t} of the way from one colour to another, each weighed by its opacity. */
    private static int mix(int a, int b, double t) {
        double pa = (a >>> 24) * (1 - t), pb = (b >>> 24) * t, all = pa + pb;
        if (all <= 0) return 0;
        int c = (int) Math.round(all) << 24;
        for (int s = 0; s < 24; s += 8) c |= (int) Math.round((((a >> s) & 255) * pa + ((b >> s) & 255) * pb) / all) << s;
        return c;
    }

    /** A mask smoothly enlarged to {@code w × h}. */
    public static BufferedImage enlarged(BufferedImage mask, int w, int h) throws IOException {
        check(w, h, "an enlarged mask");
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        try {
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(channels(mask), 0, 0, w, h, null);
        } finally { g.dispose(); }
        return mask(levels(out), w, h);
    }

    /** Whether a mask hides nothing. */
    public static boolean full(BufferedImage mask) {
        for (byte v : levels(mask)) if (v != -1) return false;
        return true;
    }

    /** {@code picture} seen through {@code mask}, as one raster with alpha at the larger of the two sizes, each sampled
     *  by ratio. A pixel not seen is empty: its colour says nothing, and a PNG is a tenth the size for it. */
    public static BufferedImage masked(BufferedImage picture, BufferedImage mask) throws IOException {
        int cw = picture.getWidth(), ch = picture.getHeight(), mw = mask.getWidth(), mh = mask.getHeight();
        int w = Math.max(cw, mw), h = Math.max(ch, mh);
        check(w, h, "a masked picture");
        byte[] levels = levels(mask);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        BufferedImage in = picture;
        if (picture.getRaster().getNumBands() == 1 && !(picture.getColorModel() instanceof IndexColorModel)) in = channels(picture);   // a grey photograph: its samples as they are
        int[] row = new int[w], colours = new int[cw];
        for (int y = 0, cy = -1; y < h; y++) {
            int c = (int) ((long) y * ch / h), m = (int) ((long) y * mh / h) * mw;
            if (c != cy) argb(in, cy = c, colours);
            for (int x = 0; x < w; x++) {
                int alpha = levels[m + (int) ((long) x * mw / w)] & 255;
                row[x] = alpha == 0 ? 0 : alpha << 24 | colours[(int) ((long) x * cw / w)] & 0xFFFFFF;
            }
            out.getRaster().setDataElements(0, y, w, 1, row);
        }
        return out;
    }

    /** A stored picture as it is seen: decoded, through its mask when it has one; null when no reader knows its bytes.
     *  A mask nobody can read hides nothing: the reader of a container has said so and let go of it. */
    public static BufferedImage seen(byte[] picture, byte[] mask, String what) throws IOException {
        BufferedImage p = decode(picture, what), m = p == null ? null : decode(mask, "the mask of " + what);
        return m == null ? p : masked(p, m);
    }

    /** Row {@code y} of {@code img} as sRGB values with their alpha: {@code getRGB}'s answer, read from the raster where
     *  its layout is ours to know — {@code getRGB} asks the colour model for each pixel, and a page scan has millions. */
    public static void argb(BufferedImage img, int y, int[] row) {
        int w = img.getWidth();
        switch (img.getType()) {
            case BufferedImage.TYPE_INT_ARGB -> img.getRaster().getDataElements(0, y, w, 1, row);
            case BufferedImage.TYPE_INT_RGB -> {
                img.getRaster().getDataElements(0, y, w, 1, row);
                for (int x = 0; x < w; x++) row[x] |= 0xFF000000;
            }
            case BufferedImage.TYPE_3BYTE_BGR -> {
                byte[] b = (byte[]) img.getRaster().getDataElements(0, y, w, 1, null);      // in band order: R, G, B
                for (int x = 0, i = 0; x < w; x++, i += 3) row[x] = 0xFF000000 | (b[i] & 255) << 16 | (b[i + 1] & 255) << 8 | b[i + 2] & 255;
            }
            case BufferedImage.TYPE_BYTE_BINARY, BufferedImage.TYPE_CUSTOM -> {
                if (!(img.getColorModel() instanceof IndexColorModel cm) || cm.getPixelSize() != 1 || !(img.getRaster().getDataBuffer() instanceof java.awt.image.DataBufferByte b)
                        || !(img.getSampleModel() instanceof java.awt.image.MultiPixelPackedSampleModel sm) || sm.getDataBitOffset() != 0 || img.getRaster().getSampleModelTranslateX() != 0
                        || img.getRaster().getSampleModelTranslateY() != 0) { img.getRGB(0, y, w, 1, row, 0, w); return; }
                int zero = cm.getRGB(0), one = cm.getMapSize() > 1 ? cm.getRGB(1) : zero, at = b.getOffset() + y * sm.getScanlineStride();
                byte[] bits = b.getData();
                for (int x = 0; x < w; x++) row[x] = (bits[at + (x >> 3)] >> 7 - (x & 7) & 1) == 0 ? zero : one;
            }
            default -> {
                int n = img.getRaster().getNumBands();
                if (!(img.getColorModel() instanceof java.awt.image.ComponentColorModel cm) || !cm.getColorSpace().isCS_sRGB() || cm.isAlphaPremultiplied() || cm.getPixelSize() != n * 8
                        || cm.getTransferType() != java.awt.image.DataBuffer.TYPE_BYTE || n != (cm.hasAlpha() ? 4 : 3)) { img.getRGB(0, y, w, 1, row, 0, w); return; }
                byte[] b = (byte[]) img.getRaster().getDataElements(0, y, w, 1, null);
                for (int x = 0, i = 0; x < w; x++, i += n) row[x] = (n == 4 ? b[i + 3] & 255 : 255) << 24 | (b[i] & 255) << 16 | (b[i + 1] & 255) << 8 | b[i + 2] & 255;
            }
        }
    }

    /** {@code img} down to {@code w × h}, each pixel the average of the area it covers, whatever the ratio: nothing of the
     *  picture is skipped, and nothing invented. A grey one by its samples, not by Java's linear grey, which lightens them. */
    public static BufferedImage reduced(BufferedImage img, int w, int h) {
        int sw = img.getWidth(), sh = img.getHeight(), bands = img.getRaster().getNumBands();
        boolean alpha = img.getColorModel().hasAlpha();
        // the samples as they lie in memory, where that is one after the other; else row by row, as colours
        boolean plain = !(img.getColorModel() instanceof IndexColorModel) && (bands == 1 || bands == 3) && img.getColorModel().getComponentSize(0) == 8
                && img.getSampleModel() instanceof java.awt.image.PixelInterleavedSampleModel sm && sm.getPixelStride() == bands
                && img.getRaster().getDataBuffer() instanceof java.awt.image.DataBufferByte b && b.getNumBanks() == 1
                && img.getRaster().getSampleModelTranslateX() == 0 && img.getRaster().getSampleModelTranslateY() == 0;
        byte[] samples = plain ? ((java.awt.image.DataBufferByte) img.getRaster().getDataBuffer()).getData() : null;
        int[] of = !plain ? new int[] { 0, sw, 2 * sw } : bands == 1 ? new int[] { 0, 0, 0 } : ((java.awt.image.PixelInterleavedSampleModel) img.getSampleModel()).getBandOffsets();
        int stride = plain ? ((java.awt.image.PixelInterleavedSampleModel) img.getSampleModel()).getScanlineStride() : 0, from = plain ? img.getRaster().getDataBuffer().getOffset() : 0;
        int[] row = plain ? null : new int[sw];
        int step = plain ? bands : 1, channels = plain && bands == 1 ? 1 : 3;
        int[][] xs = spans(sw, w), ys = spans(sh, h);
        double[] over = new double[w];
        for (int x = 0; x < w; x++) over[x] = 1.0 / xs[4][x];
        BufferedImage small = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        int[] px = ((java.awt.image.DataBufferInt) small.getRaster().getDataBuffer()).getData();
        int[] column = new int[plain ? sw * bands : sw * (alpha ? 4 : 3)];         // the rows of a target summed
        long[] sums = new long[4];
        for (int y = 0, read = -1; y < h; y++) {
            java.util.Arrays.fill(column, 0);
            for (int k = ys[0][y]; k <= ys[1][y]; k++) {
                int share = k == ys[0][y] ? ys[2][y] : k == ys[1][y] ? ys[3][y] : UNIT;
                if (plain) { add(column, samples, from + k * stride, share); continue; }
                if (read != k) argb(img, read = k, row);
                add(column, row, share, alpha);
            }
            double down = 1.0 / ys[4][y];
            for (int x = 0; x < w; x++) {
                int a = xs[0][x], z = xs[1][x], head = xs[2][x], tail = xs[3][x];
                for (int c = 0; c < (alpha ? 4 : channels); c++) {
                    int i = c == 3 ? 3 * sw + a : of[c] + a * step;
                    long sum = (long) column[i] * head;
                    if (z > a) {
                        for (int k = a + 1; k < z; k++) sum += (long) column[i += step] * UNIT;
                        sum += (long) column[i + step] * tail;
                    }
                    sums[c] = sum;
                }
                double one = down * over[x];
                if (alpha) {                                                       // colours came weighed by their alpha
                    if (sums[3] == 0) continue;
                    double by = 1.0 / sums[3];
                    px[y * w + x] = (int) (sums[3] * one + 0.5) << 24 | (int) (sums[0] * by + 0.5) << 16 | (int) (sums[1] * by + 0.5) << 8 | (int) (sums[2] * by + 0.5);
                } else if (channels == 1) px[y * w + x] = (int) (sums[0] * one + 0.5) * 0x010101;
                else px[y * w + x] = (int) (sums[0] * one + 0.5) << 16 | (int) (sums[1] * one + 0.5) << 8 | (int) (sums[2] * one + 0.5);
            }
        }
        return small;
    }
    private static final int UNIT = 64;

    // one row more, in loops the machine does many samples at a time
    private static void add(int[] sums, byte[] samples, int from, int share) {
        for (int i = 0; i < sums.length; i++) sums[i] += (samples[from + i] & 255) * share;
    }
    private static void add(int[] sums, int[] row, int share, boolean alpha) {
        int n = row.length;
        if (!alpha) {
            for (int x = 0; x < n; x++) sums[x] += (row[x] >> 16 & 255) * share;
            for (int x = 0; x < n; x++) sums[n + x] += (row[x] >> 8 & 255) * share;
            for (int x = 0; x < n; x++) sums[2 * n + x] += (row[x] & 255) * share;
            return;
        }
        for (int x = 0; x < n; x++) sums[x] += (row[x] >> 16 & 255) * (row[x] >>> 24) * share;
        for (int x = 0; x < n; x++) sums[n + x] += (row[x] >> 8 & 255) * (row[x] >>> 24) * share;
        for (int x = 0; x < n; x++) sums[2 * n + x] += (row[x] & 255) * (row[x] >>> 24) * share;
        for (int x = 0; x < n; x++) sums[3 * n + x] += (row[x] >>> 24) * share;
    }

    /** What each of {@code n} targets takes of {@code of} sources: the first, the last, their shares and the whole, in {@link #UNIT}s. */
    private static int[][] spans(int of, int n) {
        int[][] s = new int[5][n];
        for (int t = 0; t < n; t++) {
            long a = Math.round((double) t * of * UNIT / n), b = Math.max(a + 1, Math.round((double) (t + 1) * of * UNIT / n));
            int first = (int) (a / UNIT), last = (int) ((b - 1) / UNIT);
            s[0][t] = first;
            s[1][t] = last;
            s[2][t] = (int) (Math.min(b, (first + 1L) * UNIT) - a);
            s[3][t] = first == last ? 0 : (int) (b - (long) last * UNIT);
            s[4][t] = (int) (b - a);
        }
        return s;
    }

    /** {@code img} as a paletted raster of the same ARGB values — 1, 2, 4 or 8 bits a pixel, the fewest its colours need —
     *  or null past 256 of them. */
    static BufferedImage paletted(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] colours = new int[256], row = new int[w];
        int[] slots = new int[1024];                       // colour → its index + 1, open addressing: a photograph is told in its first rows, a page of flat colours is all look-ups
        int n = 0, last = 0, lastIndex = -1;
        byte[] samples = new byte[w * h];
        boolean alpha = false;
        for (int y = 0; y < h; y++) {
            argb(img, y, row);
            for (int x = 0; x < w; x++) {
                int c = row[x];
                if (c != last || lastIndex < 0) {
                    int s = (c * 0x9E3779B9) >>> 22;
                    while (slots[s] != 0 && colours[slots[s] - 1] != c) s = s + 1 & 1023;
                    if (slots[s] == 0) {
                        if (n == 256) return null;
                        colours[n] = c;
                        slots[s] = ++n;
                        alpha |= c >>> 24 != 0xFF;
                    }
                    last = c;
                    lastIndex = slots[s] - 1;
                }
                samples[y * w + x] = (byte) lastIndex;
            }
        }
        byte[] r = new byte[n], g = new byte[n], bl = new byte[n], a = new byte[n];
        for (int i = 0; i < n; i++) {
            r[i] = (byte) (colours[i] >> 16); g[i] = (byte) (colours[i] >> 8); bl[i] = (byte) colours[i]; a[i] = (byte) (colours[i] >>> 24);
        }
        int bits = n <= 2 ? 1 : n <= 4 ? 2 : n <= 16 ? 4 : 8;
        IndexColorModel cm = alpha ? new IndexColorModel(bits, n, r, g, bl, a) : new IndexColorModel(bits, n, r, g, bl);
        BufferedImage out = new BufferedImage(w, h, bits == 8 ? BufferedImage.TYPE_BYTE_INDEXED : BufferedImage.TYPE_BYTE_BINARY, cm);
        out.getRaster().setDataElements(0, 0, w, h, samples);
        return out;
    }
}
