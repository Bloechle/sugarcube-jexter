package sugarcube.jexter.core;

import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferByte;
import java.awt.image.IndexColorModel;
import java.awt.image.MultiPixelPackedSampleModel;
import java.awt.image.Raster;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The PNGs the engine writes, by whole rows and one shape a kind, so that a PDF takes their data as it lies ({@link #plain}): PDF's Flate with a PNG predictor
 * IS a PNG's data. Decoding them to compress them anew was half of the time a PDF took to write.
 * <ul><li>a few colours ({@link #write}): a table of them, no row filter;
 *     <li>grey or colour, eight bits ({@link #samples}): the filter Sub on every row, the one filter every PDF reader gets right ({@code PdfImages}).</ul>
 * ImageIO tries every filter on every row, in twice the time and for a larger file. And it moves a packed raster one bit at a time through its sample model: a
 * scan is thousands of them, and a book of 3,100 stencils spent over a minute there. {@link #read} takes the one-bit shape alone and answers null to any
 * other, which ImageIO then reads.
 */
public final class JxPng {

    private JxPng() {}

    private static final byte[] SIGNATURE = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n' };

    /** The rows of a one-bit raster, eight pixels a byte, each row on its own bytes; null when {@code img} is no such raster. */
    static byte[] bits(BufferedImage img) {
        if (!(img.getSampleModel() instanceof MultiPixelPackedSampleModel sm) || sm.getPixelBitStride() != 1 || sm.getDataBitOffset() != 0
                || !(img.getRaster().getDataBuffer() instanceof DataBufferByte b) || b.getNumBanks() != 1 || b.getOffset() != 0
                || img.getRaster().getSampleModelTranslateX() != 0 || img.getRaster().getSampleModelTranslateY() != 0) return null;
        int stride = (img.getWidth() + 7) / 8, h = img.getHeight(), from = sm.getScanlineStride();
        byte[] held = b.getData();
        if (from == stride && held.length == stride * h) return held;
        byte[] out = new byte[stride * h];
        for (int y = 0; y < h; y++) System.arraycopy(held, y * from, out, y * stride, stride);
        return out;
    }

    /** The one-bit raster over {@code bits}, its two values seen as {@code colours} (ARGB). */
    static BufferedImage image(byte[] bits, int w, int h, int[] colours) {
        boolean alpha = (colours[0] & colours[1]) >>> 24 != 0xFF;
        var cm = new IndexColorModel(1, 2, colours, 0, alpha, -1, DataBuffer.TYPE_BYTE);
        return new BufferedImage(cm, Raster.createPackedRaster(new DataBufferByte(bits, bits.length), w, h, 1, null), false, null);
    }

    /** {@code bits}: the pixels, {@code depth} bits each (1, 2, 4 or 8), a row on its own bytes; {@code colours}: what they say, ARGB. */
    static byte[] write(byte[] bits, int w, int h, int depth, int[] colours) {
        int stride = (w * depth + 7) / 8, edge = w * depth % 8, last = edge == 0 ? 0xFF : 0xFF00 >> edge & 0xFF;
        var out = begun(w, h, depth, 3, bits.length);
        byte[] plte = new byte[colours.length * 3], trns = new byte[colours.length];
        boolean opaque = true;
        for (int i = 0; i < colours.length; i++) {
            int c = colours[i];
            opaque &= c >>> 24 == 255;
            plte[i * 3] = (byte) (c >> 16); plte[i * 3 + 1] = (byte) (c >> 8); plte[i * 3 + 2] = (byte) c;
            trns[i] = (byte) (c >>> 24);
        }
        chunk(out, "PLTE", plte, plte.length);
        if (!opaque) chunk(out, "tRNS", trns, trns.length);
        byte[] data = deflated(h, stride, NONE, (y, row) -> {
            System.arraycopy(bits, y * stride, row, 1, stride);
            row[stride] &= (byte) last;                                            // past the edge: nothing, the same bytes every time
        });
        chunk(out, "IDAT", data, data.length);
        chunk(out, "IEND", new byte[0], 0);
        return out.toByteArray();
    }

    /** {@code samples}: eight bits each, {@code n} a pixel (1 grey, 3 red, green and blue), row after row. */
    static byte[] samples(byte[] samples, int w, int h, int n) {
        var out = begun(w, h, 8, n == 1 ? 0 : 2, samples.length);
        byte[] data = plain(samples, w, h, n).data();
        chunk(out, "IDAT", data, data.length);
        chunk(out, "IEND", new byte[0], 0);
        return out.toByteArray();
    }

    /** The same, as the data alone. */
    public static Plain plain(byte[] samples, int w, int h, int n) {
        int stride = w * n;
        return new Plain(w, h, 8, n, null, deflated(h, stride, SUB, (y, row) -> {
            int i = y * stride;
            System.arraycopy(samples, i, row, 1, n);
            for (int k = n; k < stride; k++) row[k + 1] = (byte) (samples[i + k] - samples[i + k - n]);
        }));
    }
    private static final byte NONE = 0, SUB = 1;       // a row's filter

    private static ByteArrayOutputStream begun(int w, int h, int depth, int type, int size) {
        var out = new ByteArrayOutputStream(size / 8 + 256);
        out.writeBytes(SIGNATURE);
        chunk(out, "IHDR", ByteBuffer.allocate(13).putInt(w).putInt(h).put(new byte[] { (byte) depth, (byte) type, 0, 0, 0 }).array(), 13);
        return out;
    }

    private interface Row { void fill(int y, byte[] row); }
    /** {@code h} rows deflated one at a time, each after its filter's number: a picture of a hundred million pixels is not held twice. */
    private static byte[] deflated(int h, int stride, byte filter, Row rows) {
        var out = new ByteArrayOutputStream(1 << 14);
        byte[] row = new byte[stride + 1], some = new byte[1 << 14];
        row[0] = filter;
        var z = new Deflater(JxZip.LEVEL);
        try {
            for (int y = 0; y < h; y++) {
                rows.fill(y, row);
                z.setInput(row);
                for (int n; (n = z.deflate(some)) > 0; ) out.write(some, 0, n);
            }
            z.finish();
            while (!z.finished()) out.write(some, 0, z.deflate(some));
            return out.toByteArray();
        } finally { z.end(); }
    }

    /** A PNG's data as a PDF takes it.
     *  @param depth    bits a sample
     *  @param channels samples a pixel: 3 for red, green and blue, 1 for a grey or a place in {@code palette}
     *  @param palette  red, green and blue of each colour, or null
     *  @param data     its rows after their filters, deflated */
    public record Plain(int w, int h, int depth, int channels, byte[] palette, byte[] data) {}

    /** {@code png} as {@link Plain}, or null when it is of another shape: with alpha, interlaced, in several pieces, its colours calibrated, or a row under
     *  another filter than this class writes. The rows are inflated to know it, and to know that they are all there. Its size has passed {@link JxRaster#check}. */
    public static Plain plain(byte[] png) {
        if (png.length < 57 || !java.util.Arrays.equals(png, 0, 8, SIGNATURE, 0, 8)) return null;
        var in = ByteBuffer.wrap(png);
        int w = in.getInt(16), h = in.getInt(20), depth = png[24], type = png[25], channels = type == 2 ? 3 : 1;
        if (w <= 0 || h <= 0 || png[28] != 0 || !(type == 3 && depth >= 1 && depth <= 8 || (type == 0 || type == 2) && depth == 8)) return null;
        byte[] palette = null, data = null;
        for (int at = 33; at + 12 <= png.length; ) {
            int length = in.getInt(at), from = at + 8;
            if (length < 0 || length > png.length - at - 12) return null;
            switch (new String(png, at + 4, 4, StandardCharsets.US_ASCII)) {
                case "PLTE" -> palette = java.util.Arrays.copyOfRange(png, from, from + length);
                case "IDAT" -> { if (data != null) return null; data = java.util.Arrays.copyOfRange(png, from, from + length); }
                case "IEND" -> { }
                default -> { return null; }
            }
            at = from + length + 4;
        }
        if (data == null || (type == 3) != (palette != null) || palette != null && (palette.length == 0 || palette.length % 3 != 0 || palette.length > 768)) return null;
        byte[] row = new byte[(int) (((long) w * channels * depth + 7) / 8) + 1];
        var z = new Inflater();
        try {
            z.setInput(data);
            for (int y = 0; y < h; y++) {
                for (int got = 0, n; got < row.length; got += n) if ((n = z.inflate(row, got, row.length - got)) <= 0) return null;
                if (row[0] != (type == 3 ? NONE : SUB)) return null;
            }
            if (!z.finished() && (z.inflate(row) > 0 || !z.finished())) return null;
        } catch (DataFormatException broken) {
            return null;
        } finally { z.end(); }
        return new Plain(w, h, depth, channels, palette, data);
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data, int length) {
        byte[] name = type.getBytes(StandardCharsets.US_ASCII);
        var crc = new CRC32();
        crc.update(name);
        crc.update(data, 0, length);
        out.writeBytes(ByteBuffer.allocate(4).putInt(length).array());
        out.writeBytes(name);
        out.write(data, 0, length);
        out.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    /** The picture, or null when it is not of the plain shape. Its size has passed {@link JxRaster#check}. */
    static BufferedImage read(byte[] png) {
        if (png.length < 33 || !java.util.Arrays.equals(png, 0, 8, SIGNATURE, 0, 8)) return null;
        var in = ByteBuffer.wrap(png);
        int w = in.getInt(16), h = in.getInt(20);
        if (png[24] != 1 || png[25] != 3 || png[28] != 0 || w <= 0 || h <= 0) return null;
        int[] colours = { 0xFF000000, 0xFF000000 };
        byte[] rows = new byte[((w + 7) / 8 + 1) * h];
        int got = 0;
        var z = new Inflater();
        try {
            for (int at = 33; at + 12 <= png.length; ) {
                int length = in.getInt(at), type = in.getInt(at + 4), data = at + 8;
                if (length < 0 || length > png.length - at - 12) return null;
                switch (type) {
                    case 0x504C5445 -> {                                           // PLTE
                        if (length != 6) return null;
                        for (int i = 0; i < 2; i++) colours[i] = 0xFF000000 | (png[data + i * 3] & 255) << 16 | (png[data + i * 3 + 1] & 255) << 8 | png[data + i * 3 + 2] & 255;
                    }
                    case 0x74524E53 -> {                                           // tRNS
                        for (int i = 0; i < Math.min(2, length); i++) colours[i] = colours[i] & 0xFFFFFF | png[data + i] << 24;
                    }
                    case 0x49444154 -> {                                           // IDAT
                        z.setInput(png, data, length);
                        for (int n; got < rows.length && (n = z.inflate(rows, got, rows.length - got)) > 0; ) got += n;
                    }
                    default -> { }
                }
                at = data + length + 4;
            }
        } catch (DataFormatException broken) {
            return null;
        } finally { z.end(); }
        if (got < rows.length) return null;
        int stride = (w + 7) / 8;
        byte[] bits = new byte[stride * h];
        for (int y = 0; y < h; y++) {
            if (rows[y * (stride + 1)] != 0) return null;
            System.arraycopy(rows, y * (stride + 1) + 1, bits, y * stride, stride);
        }
        return image(bits, w, h, colours);
    }
}
