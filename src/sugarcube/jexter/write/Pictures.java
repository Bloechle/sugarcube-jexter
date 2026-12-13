package sugarcube.jexter.write;

import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.core.JxPoint;
import sugarcube.jexter.core.JxRaster;
import sugarcube.jexter.core.JxTransform;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDGroup;
import sugarcube.jexter.ocd.model.OCDImage;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDVideo;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The pictures of a book made for reading, not for print: what a reading target ships (the EPUBs, HTML) is
 * sized to the page and encoded for its content, so a phone does not download a 600 dpi scan to show it two
 * inches wide. Two settings, 200 dpi and 85 by default — a tablet's sharpness at a full page, no difference an eye
 * finds at reading size (a 41-page illustrated report: fixed EPUB 21 MB → 9 MB, its pixel score unchanged); 0
 * keeps the source's pictures as they are:
 *
 * <ul>
 *   <li><b>{@code imageMaxDpi}</b> — no picture keeps more pixels than this resolution needs at the LARGEST size
 *       the document shows it (a picture placed twice is sized for its bigger placement); fewer are never
 *       invented.</li>
 *   <li><b>{@code imageQuality}</b> — an opaque photograph is written as a JPEG of this quality; a picture with
 *       transparency, or a GRAPHIC (a diagram, a scan of text, a logo: few colours laid in flat areas), stays
 *       lossless, where JPEG would blur its edges and ring its flat colours. Few colours alone do not make a
 *       graphic: a photograph a layout program reduced to 256 colours is still a photograph (a report's full-page
 *       pictures, 1.2 MB of PNG each, stayed PNG while a JPEG held them in a fifth).</li>
 * </ul>
 *
 * <p>A picture is replaced only by fewer bytes: a recompression that grows it is dropped. One whose format changes
 * is renamed with its new extension, and every image and poster naming it follows. {@link #fit} works on the model,
 * before the projection — the call Conversion makes for the reading targets only: a PDF or an OCD-EPUB keeps every
 * pixel. A picture the reflow book DRAWS (a chart, a figure of several pieces) follows the same settings through
 * {@link #drawn}.
 *
 * @param maxDpi  the resolution no picture keeps more pixels than, at its largest placement; 0: as they are
 * @param quality the JPEG quality of photographs, 1–100; 0: the source's encoding
 */
public record Pictures(int maxDpi, int quality) {

    /** The source's pictures, as they are. */
    public static final Pictures NONE = new Pictures(0, 0);

    /** The settings, clamped to their ranges. */
    public Pictures {
        maxDpi = Math.max(0, maxDpi);
        quality = Math.min(100, Math.max(0, quality));
    }

    /** The settings a conversion states ({@link ConvertOptions#IMAGE_MAX_DPI}, {@link ConvertOptions#IMAGE_QUALITY}).
     *
     * @param o the options
     * @return the settings
     */
    public static Pictures of(ConvertOptions o) {
        return o == null ? NONE : new Pictures(o.get(ConvertOptions.IMAGE_MAX_DPI), o.get(ConvertOptions.IMAGE_QUALITY));
    }

    /** Whether anything is to change.
     *
     * @return false for {@link #NONE}
     */
    public boolean any() { return maxDpi > 0 || quality > 0; }

    static final int FEW_COLOURS = 256;     // distinct colours at most in a graphic (sampled)
    static final int FEWEST = 64;           // a picture this sparing is a graphic however busy (an icon, a tint)
    static final double FLAT = 0.5;         // a graphic's share of pixels the same as their neighbour; a photograph's
                                            // measured 0.13–0.28 at 256 colours, diagrams and logos 0.5–0.99
    static final double WORTH = 0.95;      // a downscale under 5 % is not worth a re-encoding

    /** What the pass did: the pictures' bytes before and after, how many it resized and re-encoded. */
    public record Report(long before, long after, int resized, int jpeg) {}

    /** A picture ready to ship: its bytes, the extension and the media type they need.
     *
     * @param data the encoded bytes
     * @param ext  {@code png} or {@code jpg}
     * @param mime the media type
     */
    public record Encoded(byte[] data, String ext, String mime) {}

    /**
     * A picture the writer drew at {@code dpi} (opaque, on white), encoded as these settings say: drawn at
     * {@link #drawnDpi} beforehand, a photograph as JPEG when that is smaller, else PNG.
     *
     * @param img the drawing
     * @return its encoding, or null when no writer takes it
     */
    public Encoded drawn(BufferedImage img) {
        byte[] png = encode(img, 0);
        if (quality > 0 && !graphic(img)) {
            byte[] jpg = encode(img, quality);
            if (jpg != null && (png == null || jpg.length < png.length)) return new Encoded(jpg, "jpg", "image/jpeg");
        }
        return png == null ? null : new Encoded(png, "png", "image/png");
    }

    /** The resolution to draw a figure at, given the writer's own: never above {@link #maxDpi} when one is set.
     *
     * @param natural the writer's resolution
     * @return the resolution to draw at
     */
    public double drawnDpi(double natural) { return maxDpi > 0 ? Math.min(natural, maxDpi) : natural; }

    /**
     * Fits the document's pictures to {@link #maxDpi} and writes its photographs as JPEG of {@link #quality}.
     *
     * @param doc the document, changed in place
     * @return what changed
     */
    public Report fit(OCDDocument doc) {
        Map<String, double[]> shown = new HashMap<>();                             // resource → its largest placement, in points
        for (var page : doc.pages()) placements(page.content(), JxTransform.IDENTITY, shown);
        long before = 0, after = 0;
        int resized = 0, jpeg = 0;
        Map<String, String> renamed = new LinkedHashMap<>();
        Map<String, byte[]> images = doc.images();
        for (String name : List.copyOf(images.keySet())) {
            byte[] data = images.get(name);
            before += data.length;
            double[] pt = shown.get(name);
            BufferedImage img;
            try { img = pt == null ? null : JxRaster.decode(data, name); }
            catch (IOException | RuntimeException e) { img = null; }
            if (img == null) { after += data.length; continue; }                   // not shown, or no reader knows it: as it is

            boolean smaller = false;
            if (maxDpi > 0) {
                double scale = Math.min(1, Math.max(maxDpi * pt[0] / 72 / img.getWidth(), maxDpi * pt[1] / 72 / img.getHeight()));
                if (scale < WORTH) {
                    img = resample(img, Math.max(1, (int) Math.round(img.getWidth() * scale)), Math.max(1, (int) Math.round(img.getHeight() * scale)));
                    smaller = true;
                }
            }
            boolean photo = quality > 0 && !transparent(img) && !graphic(img);
            byte[] out = smaller || photo ? encode(img, photo ? quality : 0) : null;
            if (out == null || out.length >= data.length) { after += data.length; continue; }
            after += out.length;
            if (smaller) resized++;
            String target = photo ? withExtension(name, "jpg", images.keySet()) : withExtension(name, "png", images.keySet());
            if (!target.equals(name)) {
                images.remove(name);
                renamed.put(name, target);
            }
            images.put(target, out);
            if (photo) jpeg++;
        }
        if (!renamed.isEmpty()) for (var page : doc.pages()) rename(page.content(), renamed);
        if (resized + jpeg > 0)
            JxLog.info(Pictures.class, "pictures for reading: " + before / 1024 + " KB → " + after / 1024 + " KB ("
                    + resized + " resized to " + maxDpi + " dpi, " + jpeg + " photographs as JPEG " + quality + ")");
        return new Report(before, after, resized, jpeg);
    }

    /** The largest size, in points, each picture resource is shown at (an image is a unit square, placed by its
     *  transform through its groups'). */
    private static void placements(List<OCDNode> nodes, JxTransform outer, Map<String, double[]> shown) {
        for (OCDNode n : nodes) {
            JxTransform t = outer.concat(n.transform());
            if (n instanceof OCDImage im && im.resourceRef() != null) {
                JxPoint o = t.apply(0, 0), x = t.apply(1, 0), y = t.apply(0, 1);
                double w = Math.hypot(x.x() - o.x(), x.y() - o.y()), h = Math.hypot(y.x() - o.x(), y.y() - o.y());
                shown.merge(im.resourceRef(), new double[] { w, h }, (a, b) -> new double[] { Math.max(a[0], b[0]), Math.max(a[1], b[1]) });
            } else if (n instanceof OCDVideo v && v.poster() != null) {
                shown.putIfAbsent(v.poster(), new double[] { Double.MAX_VALUE, Double.MAX_VALUE });   // a poster is never resized
            } else if (n instanceof OCDGroup g) {
                placements(g.children(), t, shown);
            }
        }
    }

    private static void rename(List<OCDNode> nodes, Map<String, String> renamed) {
        for (OCDNode n : nodes) {
            if (n instanceof OCDImage im && renamed.containsKey(im.resourceRef())) im.resourceRef(renamed.get(im.resourceRef()));
            else if (n instanceof OCDVideo v && renamed.containsKey(v.poster())) v.poster(renamed.get(v.poster()));
            else if (n instanceof OCDGroup g) rename(g.children(), renamed);
        }
    }

    /** {@code name} with {@code ext} in place of its own, unique among {@code taken} (itself aside). */
    private static String withExtension(String name, String ext, Set<String> taken) {
        int dot = name.lastIndexOf('.');
        String base = dot < 0 ? name : name.substring(0, dot);
        if ((dot >= 0 && name.substring(dot + 1).equalsIgnoreCase(ext)) || ("jpg".equals(ext) && name.toLowerCase().endsWith(".jpeg"))) return name;
        String out = base + "." + ext;
        for (int k = 2; taken.contains(out); k++) out = base + "-" + k + "." + ext;
        return out;
    }

    /** Down to {@code w × h} by halving steps, then one bilinear step: no aliasing, no blur from a single big step. */
    static BufferedImage resample(BufferedImage src, int w, int h) {
        boolean alpha = src.getColorModel().hasAlpha();
        BufferedImage cur = src;
        int cw = src.getWidth(), ch = src.getHeight();
        do {
            cw = Math.max(w, cw / 2);
            ch = Math.max(h, ch / 2);
            BufferedImage next = new BufferedImage(cw, ch, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
            Graphics2D g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(cur, 0, 0, cw, ch, null);
            g.dispose();
            cur = next;
        } while (cw > w || ch > h);
        return cur;
    }

    private static boolean transparent(BufferedImage img) {
        if (!img.getColorModel().hasAlpha()) return false;
        int stepX = Math.max(1, img.getWidth() / 256), stepY = Math.max(1, img.getHeight() / 256);
        for (int y = 0; y < img.getHeight(); y += stepY)
            for (int x = 0; x < img.getWidth(); x += stepX)
                if ((img.getRGB(x, y) >>> 24) != 0xFF) return true;
        return false;
    }

    /** Whether the picture is a graphic — a diagram, text, a logo: on a sample, {@link #FEW_COLOURS} colours or
     *  fewer, laid in flat areas (a share of {@link #FLAT} the same as the pixel beside them) unless there are
     *  {@link #FEWEST} or fewer. */
    private static boolean graphic(BufferedImage img) {
        Set<Integer> seen = new HashSet<>();
        int stepX = Math.max(1, img.getWidth() / 256), stepY = Math.max(1, img.getHeight() / 256), same = 0, pairs = 0;
        for (int y = 0; y < img.getHeight(); y += stepY)
            for (int x = 0; x < img.getWidth(); x += stepX) {
                int c = img.getRGB(x, y) & 0xFFFFFF;
                if (seen.add(c) && seen.size() > FEW_COLOURS) return false;
                if (x + 1 < img.getWidth()) { pairs++; if ((img.getRGB(x + 1, y) & 0xFFFFFF) == c) same++; }
            }
        return seen.size() <= FEWEST || same >= FLAT * pairs;
    }

    /** PNG ({@code quality} 0) or JPEG of {@code quality}; null when no writer takes it. */
    private static byte[] encode(BufferedImage img, int quality) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (quality <= 0) return JxRaster.png(img);
            BufferedImage rgb = img;
            if (img.getType() != BufferedImage.TYPE_INT_RGB) {
                rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = rgb.createGraphics();
                g.drawImage(img, 0, 0, null);
                g.dispose();
            }
            ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam p = w.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(Math.min(100, quality) / 100f);
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
                w.setOutput(ios);
                w.write(null, new IIOImage(rgb, null, null), p);
            } finally {
                w.dispose();
            }
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }
}
