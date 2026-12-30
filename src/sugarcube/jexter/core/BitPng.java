package sugarcube.jexter.core;

import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferByte;
import java.awt.image.IndexColorModel;
import java.awt.image.MultiPixelPackedSampleModel;
import java.awt.image.Raster;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * A PNG of a few colours, written by whole rows, and a one-bit one read so. A scan is thousands of them, and ImageIO moves a packed raster one bit
 * at a time through its sample model: a book of 3,100 stencils spent over a minute there. Only the plain shape is taken
 * — grey or two colours, not interlaced, no row filter, what {@link #write} makes — and {@link #read} answers null to
 * any other, which ImageIO then reads.
 */
final class BitPng {

    private BitPng() {}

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
    static byte[] write(byte[] bits, int w, int h, int depth, int[] colours) throws IOException {
        int stride = (w * depth + 7) / 8, edge = w * depth % 8, last = edge == 0 ? 0xFF : 0xFF00 >> edge & 0xFF;
        byte[] rows = new byte[(stride + 1) * h];                                  // each row after its filter's number: 0, none
        for (int y = 0; y < h; y++) {
            System.arraycopy(bits, y * stride, rows, y * (stride + 1) + 1, stride);
            rows[y * (stride + 1) + stride] &= (byte) last;                        // past the edge: nothing, the same bytes every time
        }
        var out = new ByteArrayOutputStream(rows.length / 8 + 256);
        out.write(SIGNATURE);
        chunk(out, "IHDR", ByteBuffer.allocate(13).putInt(w).putInt(h).put(new byte[] { (byte) depth, 3, 0, 0, 0 }).array(), 13);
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
        var z = new Deflater();
        try {
            z.setInput(rows);
            z.finish();
            byte[] data = new byte[rows.length + rows.length / 1000 + 64];
            chunk(out, "IDAT", data, z.deflate(data));
        } finally { z.end(); }
        chunk(out, "IEND", new byte[0], 0);
        return out.toByteArray();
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
