package sugarcube.jexter.pdfimport;

import jj2000.j2k.codestream.HeaderInfo;
import jj2000.j2k.codestream.reader.BitstreamReaderAgent;
import jj2000.j2k.codestream.reader.HeaderDecoder;
import jj2000.j2k.decoder.DecoderSpecs;
import jj2000.j2k.entropy.decoder.EntropyDecoder;
import jj2000.j2k.fileformat.reader.FileFormatReader;
import jj2000.j2k.image.BlkImgDataSrc;
import jj2000.j2k.image.Coord;
import jj2000.j2k.image.DataBlkInt;
import jj2000.j2k.image.ImgDataConverter;
import jj2000.j2k.image.invcomptransf.InvCompTransf;
import jj2000.j2k.io.RandomAccessIO;
import jj2000.j2k.quantization.dequantizer.Dequantizer;
import jj2000.j2k.roi.ROIDeScaler;
import jj2000.j2k.util.ISRandomAccessIO;
import jj2000.j2k.util.ParameterList;
import jj2000.j2k.wavelet.synthesis.InverseWT;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.graphics.color.*;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import sugarcube.jexter.core.JxRaster;

/**
 * JPEG 2000 ({@code JPXDecode}) images, decoded with the vendored JJ2000 codec.
 *
 * <p>PDFBox does not decode JPX on its own: it asks ImageIO for a "JPEG2000" reader and, when the
 * JAI Image I/O tools are not installed, throws {@code MissingImageReaderException}. The importer
 * used to lose the image there, silently — a full-page press advertisement simply gone, with
 * whatever sat underneath showing through.
 *
 * <p>This decoder produces the raw component <b>samples</b> and nothing else; the PDF colour space
 * is then applied by PDFBox itself ({@link PDColorSpace#toRGBImage}), so DeviceN, Separation,
 * Indexed, ICCBased and CMYK behave exactly as they do for every other codec — one authority for
 * colour, here as everywhere. What this class owns is the codestream, not the colour.
 *
 * <p>Limits, stated: no progressive delivery (JJ2000 signals it; we take the block as it is), and
 * component depths above 8 bits are scaled down to 8. A JPX image carrying its own colour space
 * with no {@code /ColorSpace} entry falls back to gray/RGB/CMYK by component count.
 */
final class JpxImage {

    private JpxImage() { }

    /** True when this image is a JPEG 2000 one. The declared filter is only the first half of the
     *  question: a portfolio page in the corpus declares {@code /FlateDecode} on an image PDFBox
     *  then hands to its JPX filter, so the BYTES have the last word — a JP2 container signature or
     *  a raw codestream SOC marker. */
    static boolean isJpx(PDImageXObject xo) {
        var filters = xo.getCOSObject().getFilters();
        if (filters != null && filters.toString().contains(COSName.JPX_DECODE.getName())) return true;
        byte[] head = codestream(xo);
        return head != null && looksJpx(head);
    }

    private static final byte[] JP2_SIGNATURE = { 0, 0, 0, 0x0C, 0x6A, 0x50, 0x20, 0x20 };

    /** A JP2 container ("jP  " box) or a raw JPEG 2000 codestream (SOC + SIZ). */
    private static boolean looksJpx(byte[] b) {
        if (b.length >= 4 && (b[0] & 255) == 0xFF && (b[1] & 255) == 0x4F
                && (b[2] & 255) == 0xFF && (b[3] & 255) == 0x51) return true;
        if (b.length < JP2_SIGNATURE.length) return false;
        for (int i = 0; i < JP2_SIGNATURE.length; i++) if (b[i] != JP2_SIGNATURE[i]) return false;
        return true;
    }

    /** The stream with every filter BUT the JPX one applied — the codestream itself. */
    private static byte[] codestream(PDImageXObject xo) {
        try (var in = xo.getStream().createInputStream(java.util.List.of(COSName.JPX_DECODE.getName()))) {
            return in.readAllBytes();
        } catch (Exception e) { return null; }
    }

    /**
     * Everything this class can do for an image PDFBox refused, in one call.
     *
     * <p>Two shapes, and the second is the one that bites: the image itself is JPEG 2000, OR the
     * image is ordinary and its SOFT MASK is JPEG 2000. In the second case {@code getImage()} dies
     * on the mask and the whole image is lost — measured on a portfolio page whose base is plain
     * FlateDecode: two images gone, the page short of a binder and its shadow. The base is then
     * taken opaque, from PDFBox, and the mask decoded here.
     */
    static BufferedImage rescue(PDImageXObject xo) {
        BufferedImage jpxBase = decode(xo);              // the image itself is a codestream (mask applied inside)
        if (jpxBase != null) return jpxBase;
        try {
            PDImageXObject mask = xo.getSoftMask();
            if (mask == null || !isJpx(mask)) return null;   // not our failure to rescue
            BufferedImage opaque = xo.getOpaqueImage();
            return opaque == null ? null : masked(opaque, xo);
        } catch (Exception | StackOverflowError e) {
            return null;
        }
    }

    /** The image as RGB, its mask applied, or null when the codestream cannot be read. */
    static BufferedImage decode(PDImageXObject xo) {
        try {
            return masked(opaque(xo), xo);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The image as RGB without its mask, or null when the codestream cannot be read. */
    static BufferedImage opaque(PDImageXObject xo) {
        try {
            // Everything BUT the JPX filter is run: a chain like [FlateDecode, JPXDecode] must be
            // unwrapped down to the codestream, and no further.
            byte[] codestream = codestream(xo);
            if (codestream == null || !looksJpx(codestream)) return null;   // not ours to decode
            WritableRaster raster = raster(codestream);
            if (raster == null) return null;
            PDColorSpace cs = colorSpace(xo, raster.getNumBands());
            if (cs == null) return null;
            return CmykTable.picture(cs, raster);
        } catch (Exception | StackOverflowError e) {   // a malformed codestream must cost the image, not the page
            return null;
        }
    }

    /**
     * The image's mask applied as alpha, because {@code getImage()} would have applied it and this path replaces it
     * whole: its soft mask, else the stencil of its {@code /Mask}. Without the second, a scan in layers (the paper, then
     * the ink's colours through a stencil of the letters: what an OCR program writes) was a dark sheet over its own page.
     */
    private static BufferedImage masked(BufferedImage rgb, PDImageXObject xo) throws IOException {
        BufferedImage mask = rgb == null ? null : PictureMask.of(xo);
        return mask == null ? rgb : JxRaster.masked(rgb, mask);
    }

    /** The PDF's colour space, or one deduced from the component count when the PDF states none. */
    private static PDColorSpace colorSpace(PDImageXObject xo, int bands) {
        try {
            PDColorSpace cs = xo.getColorSpace();
            if (cs != null && cs.getNumberOfComponents() == bands) return cs;
        } catch (Exception ignored) { /* JPX may carry its own: fall through */ }
        return switch (bands) {
            case 1 -> PDDeviceGray.INSTANCE;
            case 3 -> PDDeviceRGB.INSTANCE;
            case 4 -> PDDeviceCMYK.INSTANCE;
            default -> null;
        };
    }

    /** Where the codestream starts (its SOC and SIZ markers), or -1. */
    private static int codestreamAt(byte[] b) {
        for (int i = 0; i + 3 < b.length; i++)
            if (b[i] == (byte) 0xFF && b[i + 1] == 0x4F && b[i + 2] == (byte) 0xFF && b[i + 3] == 0x51) return i;
        return -1;
    }

    /** {@link #samples}, with what JJ2000 cannot read said as an exception: it throws bare {@link Error}s, which went
     *  through every handler of the engine and ended the conversion for one picture. */
    private static WritableRaster raster(byte[] codestream) throws IOException {
        try { return samples(codestream); }
        catch (Error e) {
            if (e.getClass() != Error.class) throw e;
            throw new IOException(e.getMessage());
        }
    }

    /** Decode the codestream into one 8-bit band per component, tile by tile, line by line. */
    private static WritableRaster samples(byte[] codestream) throws IOException {
        RandomAccessIO in = new ISRandomAccessIO(new ByteArrayInputStream(codestream));
        FileFormatReader ff = new FileFormatReader(in);
        int start = 0;
        try {
            ff.readFileFormat();
            if (ff.JP2FFUsed) start = ff.getFirstCodeStreamPos();   // raw codestream inside a JP2 wrapper
        } catch (Error e) {                                         // a wrapper JJ2000 refuses: the codestream speaks for itself
            if (e.getClass() != Error.class) throw e;
            start = codestreamAt(codestream);
            if (start < 0) throw new IOException(e.getMessage());
        }
        in.seek(start);

        ParameterList params = defaults();
        HeaderInfo header = new HeaderInfo();
        HeaderDecoder hd = new HeaderDecoder(in, params, header);
        DecoderSpecs specs = hd.getDecoderSpecs();
        int comps = hd.getNumComps();
        int[] depth = new int[comps];
        for (int i = 0; i < comps; i++) depth[i] = hd.getOriginalBitDepth(i);

        BitstreamReaderAgent breader = BitstreamReaderAgent.createInstance(in, hd, params, specs, false, header);
        EntropyDecoder entdec = hd.createEntropyDecoder(breader, params);
        ROIDeScaler roids = hd.createROIDeScaler(entdec, params, specs);
        Dequantizer deq = hd.createDequantizer(roids, depth, specs);
        InverseWT invWT = InverseWT.createInstance(deq, specs);
        invWT.setImgResLevel(breader.getImgRes());
        BlkImgDataSrc src = new InvCompTransf(new ImgDataConverter(invWT, 0), specs, depth, params);

        int w = src.getImgWidth(), h = src.getImgHeight(), n = src.getNumComps();
        if (w <= 0 || h <= 0 || n <= 0) return null;
        for (int c = 0; c < n; c++)                                  // one plane per component, same size
            if (src.getCompImgWidth(c) != w || src.getCompImgHeight(c) != h) return null;

        WritableRaster raster = Raster.createBandedRaster(DataBuffer.TYPE_BYTE, w, h, n, null);
        DataBlkInt[] blk = new DataBlkInt[n];
        int[] shift = new int[n], max = new int[n], fixed = new int[n];
        for (int c = 0; c < n; c++) {
            blk[c] = new DataBlkInt();
            shift[c] = 1 << (src.getNomRangeBits(c) - 1);            // DC level shift back to unsigned
            max[c] = (1 << src.getNomRangeBits(c)) - 1;
            fixed[c] = src.getFixedPoint(c);
        }

        Coord tiles = src.getNumTiles(null);
        var held = (java.awt.image.DataBufferByte) raster.getDataBuffer();     // one bank a component, w bytes a row
        for (int ty = 0, tile = 0; ty < tiles.y; ty++)
            for (int tx = 0; tx < tiles.x; tx++, tile++) {
                src.setTile(tx, ty);
                int tw = src.getTileCompWidth(tile, 0), th = src.getTileCompHeight(tile, 0);
                int ox = src.getCompULX(0) - (int) Math.ceil(src.getImgULX() / (double) src.getCompSubsX(0));
                int oy = src.getCompULY(0) - (int) Math.ceil(src.getImgULY() / (double) src.getCompSubsY(0));
                for (int y = 0; y < th; y++)
                    for (int c = 0; c < n; c++) {
                        blk[c].ulx = 0; blk[c].uly = y; blk[c].w = tw; blk[c].h = 1;
                        src.getInternCompData(blk[c], c);
                        int[] data = blk[c].data;
                        int k = blk[c].offset;
                        int py = oy + y, from = Math.max(0, -ox), to = Math.min(tw, w - ox);
                        if (py < 0 || py >= h) continue;
                        byte[] band = held.getData(c);
                        k += from;
                        for (int x = from, at = py * w + ox + from; x < to; x++, k++) {
                            int v = (data[k] >> fixed[c]) + shift[c];
                            v = v < 0 ? 0 : (v > max[c] ? max[c] : v);
                            band[at++] = (byte) (max[c] == 255 ? v : v * 255 / max[c]);   // every band ends up 8-bit
                        }
                    }
            }
        return raster;
    }

    /**
     * JJ2000's own defaults, assembled the way its decoder does: every module contributes its
     * parameter table and its default value. Hand-listing a subset looks tidy and fails on the
     * first option a module reads and the list does not carry — measured: a missing "Cer" threw
     * out of {@code createEntropyDecoder} and cost the image.
     */
    private static ParameterList defaults() {
        ParameterList p = new ParameterList();
        for (String[][] table : new String[][][] {
                BitstreamReaderAgent.getParameterInfo(),
                EntropyDecoder.getParameterInfo(),
                ROIDeScaler.getParameterInfo(),
                Dequantizer.getParameterInfo(),
                InvCompTransf.getParameterInfo(),
                HeaderDecoder.getParameterInfo(),
                jj2000.icc.ICCProfiler.getParameterInfo(),
        }) {
            if (table == null) continue;
            for (String[] def : table) if (def[3] != null) p.put(def[0], def[3]);
        }
        // The handful the decoder itself owns (jj2000.j2k.decoder.Decoder's own pinfo), defaults only.
        p.put("rate", "-1");
        p.put("nbytes", "-1");
        p.put("parsing", "on");
        p.put("ncb_quit", "-1");
        p.put("l_quit", "-1");
        p.put("m_quit", "-1");
        p.put("poc_quit", "off");
        p.put("one_tp", "off");
        p.put("comp_transf", "on");
        p.put("cdstr_info", "off");
        p.put("nocolorspace", "off");
        p.put("colorspace_debug", "off");
        return p;
    }
}
