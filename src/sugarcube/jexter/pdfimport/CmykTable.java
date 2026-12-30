package sugarcube.jexter.pdfimport;

import org.apache.pdfbox.pdmodel.graphics.color.PDColorSpace;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceCMYK;
import org.apache.pdfbox.pdmodel.graphics.color.PDICCBased;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferInt;
import java.awt.image.PixelInterleavedSampleModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The colours of a CMYK photograph, read from a table of its profile instead of asked one by one. PDFBox hands every
 * pixel to the JDK's colour engine (LittleCMS through {@code ColorConvertOp}): 0.22 s a million of them, ten times what
 * the JPEG itself takes to decode. The table IS that engine's answer, at {@value #GRID} steps a colorant (1.2 million
 * colours, 0.3 s, once a profile), and a pixel is set between its five nearest nodes (the simplex it falls in): 0.03 s a
 * million. Against the engine, on a photograph: 0.2 of a level off on average, 5 at most (14 where a gradient crosses
 * inks no press lays, two samples in a thousand past 3); the JPEG it is stored as moves it more.
 */
final class CmykTable {

    static final int GRID = 33;
    /** A picture smaller than this is not worth a table. */
    static final int WORTH = 100_000;

    private static final Map<Object, CmykTable> TABLES = new WeakHashMap<>();      // by the profile's stream: gone with its document

    private final int[] nodes;                                                     // C, M, Y, K, the last the fastest

    private CmykTable(int[] nodes) { this.nodes = nodes; }

    /** The picture's colours without its mask; null when it is no large CMYK picture of 8 bits, its samples as they are or inverted. */
    static BufferedImage picture(PDImageXObject xo) throws IOException {
        int w = xo.getWidth(), h = xo.getHeight();
        if ((long) w * h < WORTH || xo.isStencil() || xo.getBitsPerComponent() != 8 || xo.getColorKeyMask() != null) return null;
        PDColorSpace cs = xo.getColorSpace();
        CmykTable table = of(cs);
        if (table == null) return null;
        boolean[] inverted = new boolean[4];
        if (xo.getDecode() != null) {
            float[] d = xo.getDecode().toFloatArray();
            if (d.length < 8) return null;
            for (int c = 0; c < 4; c++) {
                inverted[c] = d[2 * c] == 1 && d[2 * c + 1] == 0;
                if (!inverted[c] && !(d[2 * c] == 0 && d[2 * c + 1] == 1)) return null;
            }
        }
        byte[] samples = new byte[Math.multiplyExact(Math.multiplyExact(w, h), 4)];
        try (var in = xo.createInputStream()) { if (in.readNBytes(samples, 0, samples.length) < samples.length) return null; }
        return table.colours(samples, inverted, w, h);
    }

    /** {@code cs.toRGBImage(raster)}, by the table when it is worth it. */
    static BufferedImage picture(PDColorSpace cs, WritableRaster r) throws IOException {
        boolean plain = (long) r.getWidth() * r.getHeight() >= WORTH && r.getNumBands() == 4 && r.getDataBuffer() instanceof DataBufferByte b && b.getNumBanks() == 1
                && r.getSampleModel() instanceof PixelInterleavedSampleModel m && m.getPixelStride() == 4 && m.getScanlineStride() == 4 * r.getWidth()
                && java.util.Arrays.equals(m.getBandOffsets(), new int[] { 0, 1, 2, 3 }) && b.getOffset() == 0;
        CmykTable table = plain ? of(cs) : null;
        return table == null ? cs.toRGBImage(r) : table.colours(((DataBufferByte) r.getDataBuffer()).getData(), new boolean[4], r.getWidth(), r.getHeight());
    }

    private static CmykTable of(PDColorSpace cs) throws IOException {
        Object key = cs instanceof PDDeviceCMYK ? cs : cs instanceof PDICCBased icc && icc.getNumberOfComponents() == 4 ? icc.getPDStream().getCOSObject() : null;
        if (key == null) return null;
        synchronized (TABLES) {
            CmykTable t = TABLES.get(key);
            if (t == null) TABLES.put(key, t = new CmykTable(ask(cs)));
            return t;
        }
    }

    private static int[] ask(PDColorSpace cs) throws IOException {
        int side = GRID * GRID;
        WritableRaster r = Raster.createInterleavedRaster(java.awt.image.DataBuffer.TYPE_BYTE, side, side, 4, null);
        byte[] b = ((DataBufferByte) r.getDataBuffer()).getData();
        int o = 0;
        for (int c = 0; c < GRID; c++) for (int m = 0; m < GRID; m++) for (int y = 0; y < GRID; y++) for (int k = 0; k < GRID; k++) {
            b[o++] = level(c); b[o++] = level(m); b[o++] = level(y); b[o++] = level(k);
        }
        return cs.toRGBImage(r).getRGB(0, 0, side, side, null, 0, side);
    }
    private static byte level(int node) { return (byte) Math.round(node * 255f / (GRID - 1)); }

    /** Each pixel between the nodes around it: from the lowest, one step along each colorant, the one it is furthest along
     *  first; the five nodes met weigh what the distances between those steps say. */
    private BufferedImage colours(byte[] s, boolean[] inverted, int w, int h) {
        int[][] node = new int[4][256], part = new int[4][256];
        int[] step = { GRID * GRID * GRID, GRID * GRID, GRID, 1 };
        for (int c = 0; c < 4; c++) for (int v = 0; v < 256; v++) {
            float at = (inverted[c] ? 255 - v : v) * (GRID - 1) / 255f;
            int i = Math.min((int) at, GRID - 2);
            node[c][v] = i * step[c];
            part[c][v] = Math.round((at - i) * 256);
        }
        int[] n0 = node[0], n1 = node[1], n2 = node[2], n3 = node[3], p0 = part[0], p1 = part[1], p2 = part[2], p3 = part[3], nodes = this.nodes;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] px = ((DataBufferInt) out.getRaster().getDataBuffer()).getData();
        for (int i = 0, o = 0; i < px.length; i++, o += 4) {
            int c = s[o] & 255, m = s[o + 1] & 255, y = s[o + 2] & 255, k = s[o + 3] & 255;
            int f0 = p0[c], f1 = p1[m], f2 = p2[y], f3 = p3[k], a0 = GRID * GRID * GRID, a1 = GRID * GRID, a2 = GRID, a3 = 1, t;
            if (f0 < f1) { t = f0; f0 = f1; f1 = t; t = a0; a0 = a1; a1 = t; }
            if (f2 < f3) { t = f2; f2 = f3; f3 = t; t = a2; a2 = a3; a3 = t; }
            if (f0 < f2) { t = f0; f0 = f2; f2 = t; t = a0; a0 = a2; a2 = t; }
            if (f1 < f3) { t = f1; f1 = f3; f3 = t; t = a1; a1 = a3; a3 = t; }
            if (f1 < f2) { t = f1; f1 = f2; f2 = t; t = a1; a1 = a2; a2 = t; }
            int at = n0[c] + n1[m] + n2[y] + n3[k];
            int v0 = nodes[at], v1 = nodes[at += a0], v2 = nodes[at += a1], v3 = nodes[at += a2], v4 = nodes[at + a3];
            int w0 = 256 - f0, w1 = f0 - f1, w2 = f1 - f2, w3 = f2 - f3;
            long rb = (long) (v0 & 0xFF00FF) * w0 + (long) (v1 & 0xFF00FF) * w1 + (long) (v2 & 0xFF00FF) * w2 + (long) (v3 & 0xFF00FF) * w3 + (long) (v4 & 0xFF00FF) * f3 + 0x800080;
            int g = (v0 >> 8 & 255) * w0 + (v1 >> 8 & 255) * w1 + (v2 >> 8 & 255) * w2 + (v3 >> 8 & 255) * w3 + (v4 >> 8 & 255) * f3 + 128;
            px[i] = (int) (rb >> 8) & 0xFF00FF | g & 0xFF00;
        }
        return out;
    }
}
