package sugarcube.jexter.write;

import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.core.JxParallel;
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
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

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
 *       transparency of its own, a photograph's mask, or a GRAPHIC (a diagram, a scan of text, a logo: few colours laid in flat areas), stays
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
    public record Report(long before, long after, int resized, int jpeg, Runnable undo) {}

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
        boolean photo = quality > 0 && !graphic(img);
        byte[] data = encode(img, photo ? quality : 0);
        return data == null ? null : photo ? new Encoded(data, "jpg", "image/jpeg") : new Encoded(data, "png", "image/png");
    }

    /**
     * A picture that stands alone, in one file, where a page is reflowed: fitted as in {@link #fit}; a photograph with
     * an opacity on the page's white, as a drawn figure is.
     *
     * @param data the picture's bytes
     * @param mask its opacity's, or null
     * @param ref  its name
     * @param pt   the largest size it is shown at, in points
     * @return its encoding, or null when nobody can read it
     */
    Encoded alone(byte[] data, byte[] mask, String ref, double[] pt) throws IOException {
        BufferedImage img = !any() && mask == null ? null : JxRaster.seen(data, mask, ref);
        Fitted f = img == null ? null : fitted(img, pt, false, Clear.WHITE);
        if (mask == null && (f == null || f.data == null || f.data.length >= data.length * (f.lighter ? HEAVIER : 1)))
            return new Encoded(data, ref.endsWith(".jpg") ? "jpg" : "png", ref.endsWith(".jpg") ? "image/jpeg" : "image/png");
        if (img == null) return null;
        return f.data == null ? new Encoded(JxRaster.png(img), "png", "image/png") : f.photo ? new Encoded(f.data, "jpg", "image/jpeg") : new Encoded(f.data, "png", "image/png");
    }

    /** The largest size each picture of the document is shown at, in points. */
    static Map<String, double[]> shown(OCDDocument doc) {
        Map<String, double[]> shown = new HashMap<>();
        for (var page : doc.pages()) placements(page.content(), JxTransform.IDENTITY, shown, new HashSet<>());
        return shown;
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
        Set<String> masks = new HashSet<>();                                       // the greys that are a photograph's opacity
        for (var page : doc.pages()) placements(page.content(), JxTransform.IDENTITY, shown, masks);
        Set<String> masked = new HashSet<>();                                      // pictures that have an opacity beside them already
        for (var page : doc.pages()) page.nodes().forEach(n -> { if (n instanceof OCDImage im && im.hasMask()) masked.add(im.resourceRef()); });
        long before = 0, after = 0;
        int resized = 0, jpeg = 0;
        Map<String, String> renamed = new LinkedHashMap<>();
        Map<String, byte[]> images = doc.images(), own = new LinkedHashMap<>(images);
        List<String> names = List.copyOf(images.keySet());
        List<Callable<Fitted>> work = new ArrayList<>();
        List<Long> pixels = new ArrayList<>();
        for (String name : names) {
            byte[] data = images.get(name);
            double[] pt = shown.get(name);
            int[] wh = pt == null ? null : JxRaster.dims(data);
            work.add(() -> wh == null ? null : fitted(JxRaster.decode(data, name), pt, masks.contains(name), masked.contains(name) ? Clear.KEPT : Clear.PARTED));     // not shown, or no reader knows it: as it is
            pixels.add(wh == null ? 0 : (long) wh[0] * wh[1]);
        }
        List<Fitted> fitted = JxParallel.all(work, pixels);
        Map<String, String> parted = new HashMap<>();                              // a picture's new name → its opacity's
        List<Runnable> back = new ArrayList<>();
        for (var page : doc.pages()) names(page.content(), back);
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            Fitted f = fitted.get(i);
            byte[] data = images.get(name);
            before += data.length;
            int now = f == null || f.data == null ? Integer.MAX_VALUE : f.data.length + (f.mask == null ? 0 : f.mask.length);
            if (now >= data.length * (f != null && f.lighter ? HEAVIER : 1)) { after += data.length; continue; }
            after += now;
            if (f.smaller) resized++;
            String target = withExtension(name, f.photo ? "jpg" : "png", images.keySet());
            if (!target.equals(name)) {
                images.remove(name);
                renamed.put(name, target);
            }
            images.put(target, f.data);
            if (f.mask != null) {
                String mask = withExtension(target.substring(0, target.lastIndexOf('.')) + "-mask", "png", images.keySet());
                images.put(mask, f.mask);
                parted.put(target, mask);
            }
            if (f.photo) jpeg++;
        }
        if (!renamed.isEmpty() || !parted.isEmpty()) for (var page : doc.pages()) rename(page.content(), renamed, parted);
        if (resized + jpeg > 0)
            JxLog.info(Pictures.class, "pictures for reading: " + before / 1024 + " KB → " + after / 1024 + " KB ("
                    + resized + " resized to " + maxDpi + " dpi, " + jpeg + " photographs as JPEG " + quality + ")");
        return new Report(before, after, resized, jpeg, () -> {
            images.clear();
            images.putAll(own);
            back.forEach(Runnable::run);
        });
    }

    /** What gives each node back the pictures it names now. */
    private static void names(List<OCDNode> nodes, List<Runnable> back) {
        for (OCDNode n : nodes) {
            if (n instanceof OCDImage im) {
                String ref = im.resourceRef(), mask = im.maskRef();
                back.add(() -> im.resourceRef(ref).maskRef(mask));
            } else if (n instanceof OCDVideo v) {
                String poster = v.poster();
                back.add(() -> v.poster(poster));
            } else if (n instanceof OCDGroup g) names(g.children(), back);
        }
    }

    private static final double HEAVIER = 1.25;     // what a scan of far fewer pixels may weigh of its own bytes

    /** One picture made for reading: its bytes, or null when it is to stay; its opacity's when the two were parted; whether
     *  it holds far fewer pixels, worth a few more bytes. */
    private record Fitted(byte[] data, byte[] mask, boolean photo, boolean smaller, boolean lighter) {}
    /** What becomes of a photograph's own opacity: a grey picture beside it, the white it lies on, or nothing (as PNG). */
    private enum Clear { PARTED, WHITE, KEPT }
    private Fitted fitted(BufferedImage img, double[] pt, boolean mask, Clear clear) throws IOException {
        if (img == null) return null;
        double scale = maxDpi <= 0 ? 1 : Math.min(1, Math.max(maxDpi * pt[0] / 72 / img.getWidth(), maxDpi * pt[1] / 72 / img.getHeight()));
        boolean smaller = scale < WORTH;
        int w = smaller ? Math.max(1, (int) Math.round(img.getWidth() * scale)) : img.getWidth(), h = smaller ? Math.max(1, (int) Math.round(img.getHeight() * scale)) : img.getHeight();
        byte[] bits = JxRaster.bits(img);
        if (bits != null)                                                          // a scan or a stencil: never a photograph
            return !smaller ? null : new Fitted(JxRaster.toned(bits, img.getWidth(), img.getHeight(), img.getColorModel().getRGB(0), img.getColorModel().getRGB(1), w, h), null, false, true, scale <= 0.7);
        if (smaller) img = JxRaster.reduced(mask ? JxRaster.channels(img) : img, w, h);
        boolean holes = !mask && transparent(img), photo = quality > 0 && !mask && !(holes && clear == Clear.KEPT) && !graphic(img);
        if (photo && holes) return clear == Clear.WHITE ? new Fitted(encode(JxRaster.onWhite(img), quality), null, true, smaller, false)
                : new Fitted(encode(JxRaster.unmasked(img), quality), JxRaster.png(JxRaster.alpha(img)), true, smaller, false);
        if (smaller && mask) img = JxRaster.mask(JxRaster.levels(img), w, h);
        return new Fitted(smaller || photo ? encode(img, photo ? quality : 0) : null, null, photo, smaller, false);
    }

    /** The largest size, in points, each picture resource is shown at (an image is a unit square, placed by its
     *  transform through its groups'). */
    private static void placements(List<OCDNode> nodes, JxTransform outer, Map<String, double[]> shown, Set<String> masks) {
        for (OCDNode n : nodes) {
            JxTransform t = outer.concat(n.transform());
            if (n instanceof OCDImage im && im.resourceRef() != null) {
                JxPoint o = t.apply(0, 0), x = t.apply(1, 0), y = t.apply(0, 1);
                double w = Math.hypot(x.x() - o.x(), x.y() - o.y()), h = Math.hypot(y.x() - o.x(), y.y() - o.y());
                for (String ref : im.hasMask() ? List.of(im.resourceRef(), im.maskRef()) : List.of(im.resourceRef()))
                    shown.merge(ref, new double[] { w, h }, (a, b) -> new double[] { Math.max(a[0], b[0]), Math.max(a[1], b[1]) });
                if (im.hasMask()) masks.add(im.maskRef());
            } else if (n instanceof OCDVideo v && v.poster() != null) {
                shown.putIfAbsent(v.poster(), new double[] { Double.MAX_VALUE, Double.MAX_VALUE });   // a poster is never resized
            } else if (n instanceof OCDGroup g) {
                placements(g.children(), t, shown, masks);
            }
        }
    }

    private static void rename(List<OCDNode> nodes, Map<String, String> renamed, Map<String, String> parted) {
        for (OCDNode n : nodes) {
            if (n instanceof OCDImage im) {
                im.resourceRef(renamed.getOrDefault(im.resourceRef(), im.resourceRef()));
                if (im.hasMask()) im.maskRef(renamed.getOrDefault(im.maskRef(), im.maskRef()));
                else if (parted.containsKey(im.resourceRef())) im.maskRef(parted.get(im.resourceRef()));
            } else if (n instanceof OCDVideo v && renamed.containsKey(v.poster())) v.poster(renamed.get(v.poster()));
            else if (n instanceof OCDGroup g) rename(g.children(), renamed, parted);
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
                int c = img.getRGB(x, y);
                if (c >>> 24 == 0) continue;                                       // not seen: it says nothing
                c &= 0xFFFFFF;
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
