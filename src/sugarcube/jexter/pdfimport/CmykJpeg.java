package sugarcube.jexter.pdfimport;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.PixelInterleavedSampleModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;

/**
 * A four-ink JPEG's pixels, the ones PDFBox gives, without its road: PDFBox turns YCCK into CMYK one pixel at a time
 * through the raster's sample model, three quarters of the cost of a picture in DeviceCMYK (the colours are the rest:
 * {@link CmykTable}). The samples are PDFBox's to the unit (its formula, its rounding). What is not the plain case — another shape of samples, a {@code /Decode} that is
 * neither the identity nor its reverse — is null: PDFBox reads it.
 */
final class CmykJpeg {

    private CmykJpeg() {}

    /** The picture as RGB, no mask applied; null when it is not this class's. */
    static BufferedImage decode(PDImageXObject xo) {
        try {
            if (xo.isStencil() || xo.getBitsPerComponent() != 8 || xo.getStream().getFilters().stream().noneMatch(COSName.DCT_DECODE::equals)) return null;
            var cs = xo.getColorSpace();
            Boolean reversed = reversed(xo.getDecode());
            if (cs == null || cs.getNumberOfComponents() != 4 || reversed == null) return null;
            byte[] jpeg;
            try (var in = xo.getStream().createInputStream(List.of(COSName.DCT_DECODE.getName()))) { jpeg = in.readAllBytes(); }
            int transform = transform(jpeg);
            if (transform < 0) return null;
            WritableRaster r = raster(jpeg);
            if (r == null || r.getNumBands() != 4 || r.getWidth() != xo.getWidth() || r.getHeight() != xo.getHeight()
                    || !(r.getDataBuffer() instanceof DataBufferByte b) || !(r.getSampleModel() instanceof PixelInterleavedSampleModel sm)
                    || sm.getPixelStride() != 4 || sm.getScanlineStride() != 4 * r.getWidth()
                    || !java.util.Arrays.equals(sm.getBandOffsets(), new int[] { 0, 1, 2, 3 })) return null;
            byte[] s = b.getData();
            if (transform > 0) toCmyk(s);
            if (reversed) for (int i = 0; i < s.length; i++) s[i] = (byte) ~s[i];
            return CmykTable.picture(cs, r);
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    /** False for no {@code /Decode} or the identity, true for its reverse on every ink, null for any other. */
    private static Boolean reversed(COSArray decode) {
        if (decode == null) return false;
        float[] v = decode.toFloatArray();
        if (v.length != 8) return null;
        for (int i = 2; i < 8; i++) if (v[i] != v[i - 2]) return null;
        return v[0] == 0 && v[1] == 1 ? Boolean.FALSE : v[0] == 1 && v[1] == 0 ? Boolean.TRUE : null;
    }

    /** The transform the last Adobe marker before the picture's data states: 0, none (also without a marker); 2, YCCK;
     *  -1 when the bytes are no JPEG. */
    private static int transform(byte[] b) {
        if (b.length < 4 || b[0] != (byte) 0xFF || b[1] != (byte) 0xD8) return -1;
        int said = 0;
        for (int at = 2; at + 4 <= b.length && b[at] == (byte) 0xFF; ) {
            int marker = b[at + 1] & 255, length = (b[at + 2] & 255) << 8 | b[at + 3] & 255;
            if (marker == 0xFF) { at++; continue; }                                // a fill byte
            if (marker == 0xDA) return said;
            if (marker == 0xEE && length >= 14 && at + 16 <= b.length && b[at + 4] == 'A' && b[at + 5] == 'd' && b[at + 6] == 'o' && b[at + 7] == 'b' && b[at + 8] == 'e')
                said = b[at + 15] & 255;
            at += 2 + length;
        }
        return -1;
    }

    private static WritableRaster raster(byte[] jpeg) throws IOException {
        for (var readers = ImageIO.getImageReadersByFormatName("JPEG"); readers.hasNext(); ) {
            ImageReader reader = readers.next();
            try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(jpeg))) {
                if (!reader.canReadRaster()) continue;
                reader.setInput(in, true, true);
                Raster r = reader.readRaster(0, null);
                return r instanceof WritableRaster w ? w : null;
            } finally { reader.dispose(); }
        }
        return null;
    }

    /** YCCK as CMYK, in place: PDFBox's formula and its rounding ({@code DCTFilter}). */
    private static void toCmyk(byte[] s) {
        for (int i = 0; i + 3 < s.length; i += 4) {
            float y = s[i] & 255, cb = s[i + 1] & 255, cr = s[i + 2] & 255;
            s[i]     = (byte) (255 - clamp(y + 1.402f * cr - 179.456f));
            s[i + 1] = (byte) (255 - clamp(y - 0.34414f * cb - 0.71414f * cr + 135.45984f));
            s[i + 2] = (byte) (255 - clamp(y + 1.772f * cb - 226.816f));
        }
    }
    private static int clamp(float v) { return (int) (v < 0 ? 0 : v > 255 ? 255 : v); }
}
