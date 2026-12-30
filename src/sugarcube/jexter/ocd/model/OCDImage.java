package sugarcube.jexter.ocd.model;

import sugarcube.jexter.core.JxRect;
import java.util.Locale;

/**
 * A raster image placed on the page.
 *
 * <p>The bytes live once in the document resources (keyed by {@link #resourceRef});
 * many nodes may reference the same key. The model normalises to two formats only
 * — PNG (lossless / alpha) and JPG (opaque photographic); every other PDF image
 * codec is decoded into one of these at extraction.
 *
 * <p>A photograph seen through a mask keeps the two apart, as PDF states them: {@link #resourceRef} is the opaque
 * picture, its source's own JPEG, and {@link #maskRef} a grey one laid over the same square, whose value is the
 * photograph's opacity there. One PNG with alpha said the same in ten times the bytes. The two sizes need not match.
 *
 * <p>Like a PDF image, it occupies the unit square [0,1]² mapped through the base
 * {@code transform} (the CTM), so its bounds are derived — no stored box. Opacity
 * and blend come from the base node.
 */
public final class OCDImage extends OCDNode {

    private static final JxRect UNIT = new JxRect(0, 0, 1, 1);

    private String resourceRef;        // key into the document image resources (e.g. "p1_img0.png")
    private String maskRef;            // the grey picture that is this one's opacity; null: opaque, or its own alpha
    private int    pixelWidth;         // intrinsic size (metadata: dpi, info) — optional
    private int    pixelHeight;

    public OCDImage() {}
    public OCDImage(String resourceRef) { this.resourceRef = resourceRef; }

    public String   resourceRef()             { return resourceRef; }
    public OCDImage resourceRef(String ref)   { this.resourceRef = ref; return this; }

    public String   maskRef()                 { return maskRef; }
    public OCDImage maskRef(String ref)       { this.maskRef = ref; return this; }
    public boolean  hasMask()                 { return maskRef != null; }

    /** The size it shows, in pixels: its picture's, or its mask's where that is finer (letters of 300 dpi cut in
     *  colours of 75). */
    public int      pixelWidth()              { return pixelWidth; }
    public int      pixelHeight()             { return pixelHeight; }
    public OCDImage pixelSize(int w, int h)   { this.pixelWidth = w; this.pixelHeight = h; return this; }

    /** Image format inferred from the resource extension ("png" / "jpg"). */
    public String format() {
        if (resourceRef == null) return null;
        int dot = resourceRef.lastIndexOf('.');
        return dot < 0 ? null : resourceRef.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** A full copy. The pixels are a DOCUMENT resource addressed by {@link #resourceRef()}, so the two
     *  images share the bytes — which is what the resource table is for. */
    @Override public OCDImage copy() {
        OCDImage im = copyInto(new OCDImage(resourceRef));
        im.maskRef = maskRef;
        im.pixelWidth = pixelWidth; im.pixelHeight = pixelHeight;
        return im;
    }

    @Override public JxRect bounds() { return transform.apply(UNIT); }
}
