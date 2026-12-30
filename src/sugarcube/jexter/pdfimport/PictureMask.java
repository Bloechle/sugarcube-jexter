package sugarcube.jexter.pdfimport;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import sugarcube.jexter.core.JxRaster;

import java.awt.image.BufferedImage;
import java.io.IOException;

/**
 * The mask a PDF image names — its soft mask, else the stencil of its {@code /Mask} — as ONE thing: a grey picture whose
 * value is the image's opacity. The model carries it beside a photograph ({@code OCDImage.maskRef}), and
 * {@link JpxImage} applies it to what it decodes.
 */
final class PictureMask {

    private PictureMask() {}

    /** Whether {@code xo} is seen through a mask of any kind, a range of colours left out included. */
    static boolean any(PDImageXObject xo) {
        if (xo.getCOSObject().getDictionaryObject(COSName.SMASK) instanceof COSStream || xo.getCOSObject().getDictionaryObject(COSName.MASK) instanceof COSArray) return true;
        try { return stencil(xo) != null; } catch (IOException | RuntimeException e) { return true; }    // whatever it is, the slow path judges it
    }

    /** Whether the image and its mask can be told apart: not where the mask says {@code /Matte} — the colours are then
     *  mixed with it, and mean nothing until it is undone — nor where it is a range of the image's own colours. */
    static boolean apart(PDImageXObject xo) throws IOException {
        PDImageXObject soft = xo.getSoftMask();
        return soft != null ? !soft.getCOSObject().containsKey(COSName.MATTE) : stencil(xo) != null;
    }

    /** The mask as a grey picture, 255 where the image is painted whole; null when it has none, or none that can be read.
     *  It is often a JPEG 2000 of its own, whatever the image's codec. One coarser than the image that asks to be
     *  interpolated is, here: nothing downstream carries the wish. */
    static BufferedImage of(PDImageXObject xo) throws IOException {
        PDImageXObject soft = xo.getSoftMask(), mask = soft != null ? soft : stencil(xo);
        if (mask == null) return null;
        JxRaster.check(mask.getWidth(), mask.getHeight(), "a mask");
        BufferedImage m;
        try { m = mask.getOpaqueImage(); }
        catch (IOException | RuntimeException unreadable) { m = JpxImage.opaque(mask); }
        if (m == null) return null;
        byte[] levels = JxRaster.levels(m);
        if (soft == null) for (int i = 0; i < levels.length; i++) levels[i] = (byte) ~levels[i];   // a stencil says where it is NOT painted
        BufferedImage grey = JxRaster.mask(levels, m.getWidth(), m.getHeight());
        return mask.getInterpolate() && (m.getWidth() < xo.getWidth() || m.getHeight() < xo.getHeight())
                ? JxRaster.enlarged(grey, Math.max(m.getWidth(), xo.getWidth()), Math.max(m.getHeight(), xo.getHeight())) : grey;
    }

    /** A stencil painted in {@code ink}: its own bits under two colours, the ink and nothing — an OCR program writes a
     *  page's letters as dozens of them, and as 32-bit pixels one book held 1.6 billion. What its data lacks is painted. */
    static BufferedImage stencil(PDImage s, int ink) throws IOException {
        int w = s.getWidth(), h = s.getHeight(), stride = (w + 7) / 8;
        COSArray decode = s.getDecode();
        boolean reverse = decode != null && decode.size() >= 2 && decode.toFloatArray()[0] > decode.toFloatArray()[1];   // 1 is painted
        byte[] bits = new byte[stride * h];
        try (var in = s.createInputStream()) {
            int read = in.readNBytes(bits, 0, bits.length);
            if (reverse) java.util.Arrays.fill(bits, read, bits.length, (byte) 0xFF);
        }
        return reverse ? JxRaster.ofBits(bits, w, h, 0, ink) : JxRaster.ofBits(bits, w, h, ink, 0);
    }

    /** The image's {@code /Mask} when it is a stencil; one that is not declared so masks nothing (PDFBox's rule too). */
    private static PDImageXObject stencil(PDImageXObject xo) throws IOException {
        PDImageXObject mask = xo.getMask();
        return mask != null && mask.isStencil() ? mask : null;
    }
}
