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
        return ImageIO.read(new ByteArrayInputStream(data));
    }

    /**
     * The one PNG encoding of a raster the engine stores: one byte a pixel and a colour table when it holds 256
     * colours or fewer, else as it is. A PDF's indexed image (a photograph reduced to 256 colours, a logo) decoded
     * to 24-bit and written back took two to three times its source's bytes — 2.1 MB for a 1.3 MB picture. The
     * pixels are the same, exactly; a raster already paletted, 1-bit or grey is written as it is.
     */
    public static byte[] png(BufferedImage img) throws IOException {
        BufferedImage out = img.getColorModel() instanceof IndexColorModel || img.getColorModel().getPixelSize() <= 8
                ? img : paletted(img);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        if (!ImageIO.write(out == null ? img : out, "png", b)) throw new IOException("no PNG writer for this raster");
        return b.toByteArray();
    }

    /** {@code img} as an 8-bit paletted raster of the same ARGB values, or null past 256 colours. */
    static BufferedImage paletted(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        var index = new java.util.HashMap<Integer, Integer>();
        int[] colours = new int[256], row = new int[w];
        byte[] samples = new byte[w * h];
        boolean alpha = false;
        for (int y = 0; y < h; y++) {
            img.getRGB(0, y, w, 1, row, 0, w);
            for (int x = 0; x < w; x++) {
                Integer i = index.get(row[x]);
                if (i == null) {
                    if (index.size() == 256) return null;
                    i = index.size();
                    index.put(row[x], i);
                    colours[i] = row[x];
                    alpha |= (row[x] >>> 24) != 0xFF;
                }
                samples[y * w + x] = (byte) (int) i;
            }
        }
        int n = index.size();
        byte[] r = new byte[n], g = new byte[n], bl = new byte[n], a = new byte[n];
        for (int i = 0; i < n; i++) {
            r[i] = (byte) (colours[i] >> 16); g[i] = (byte) (colours[i] >> 8); bl[i] = (byte) colours[i]; a[i] = (byte) (colours[i] >>> 24);
        }
        IndexColorModel cm = alpha ? new IndexColorModel(8, n, r, g, bl, a) : new IndexColorModel(8, n, r, g, bl);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_INDEXED, cm);
        out.getRaster().setDataElements(0, 0, w, h, samples);
        return out;
    }
}
