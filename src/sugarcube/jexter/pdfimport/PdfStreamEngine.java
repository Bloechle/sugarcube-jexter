package sugarcube.jexter.pdfimport;

import sugarcube.jexter.core.JxRaster;
import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType3Font;
import org.apache.pdfbox.pdmodel.font.PDVectorFont;
import org.apache.pdfbox.pdmodel.graphics.PDLineDashPattern;
import org.apache.pdfbox.pdmodel.graphics.blend.BlendMode;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDTransparencyGroup;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;
import org.apache.pdfbox.pdmodel.graphics.state.PDGraphicsState;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.color.PDColorSpace;
import org.apache.pdfbox.pdmodel.graphics.color.PDPattern;
import org.apache.pdfbox.pdmodel.graphics.shading.PDShading;
import org.apache.pdfbox.pdmodel.graphics.pattern.PDAbstractPattern;
import org.apache.pdfbox.pdmodel.graphics.pattern.PDShadingPattern;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.util.Matrix;
import org.apache.pdfbox.util.Vector;

import sugarcube.jexter.core.JxColor;
import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.core.JxPath;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxStroke;
import sugarcube.jexter.core.JxTransform;
import sugarcube.jexter.ocd.model.OCDClip;
import sugarcube.jexter.ocd.io.SvgPaint;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDGradient;
import sugarcube.jexter.ocd.model.OCDImage;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDPath;
import sugarcube.jexter.ocd.model.OCDText;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.GeneralPath;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Abstract base that walks a PDF page's content stream with PDFBox's
 * {@link PDFGraphicsStreamEngine} and turns each paint operation into an {@link OCDNode}, in
 * content-stream z-order. It owns ALL the shared extraction — paths, glyph runs, shadings, images,
 * clips, colours, stroke style, blend-mode mapping — and hands each finished node to the abstract
 * {@link #addNode} sink. Subclasses decide what a node becomes and how transparency groups
 * composite:
 * <ul>
 *   <li>{@link PdfImporter} stores nodes into an {@link OCDDocument} (groups become an OCDGroup
 *       tree, low-alpha multi-child groups are baked);</li>
 *   <li>{@link PdfRenderer} paints nodes straight to a raster (groups composite as offscreen
 *       layers).</li>
 * </ul>
 *
 * <p>Path callbacks deliver page-space coordinates (PDFBox applies the CTM), so geometry is built
 * straight into a {@link JxPath} with an identity node transform. Colours resolve through
 * {@code PDColorSpace.toRGB} to sRGB {@code int} argb, with the fill/stroke alpha (ca/CA) folded in.
 *
 * <p>Group descent is exposed via {@link #descendGroup} so a subclass can wrap PDFBox's default
 * {@code Do} handling with its own composite policy. One engine instance per page.
 */
public abstract class PdfStreamEngine extends PDFGraphicsStreamEngine {

    protected final OCDDocument doc;
    protected final OCDPage page;
    private final FontExtractor fonts;
    private final boolean mergeGlyphClips;   // drop neutral per-glyph self-clips so runs stay merged
    protected int z = 0;
    private JxPath path = new JxPath();

    /** Hand a finished node to the sink: store it (importer) or paint it (renderer). */
    protected abstract void addNode(OCDNode n);

    // ── marked-content / MCID tracking (for tagged-PDF structure ingestion) ──────

    /** A marked-content id in the numbering it belongs to: the page's ({@code stream} null), or a form XObject's
     *  own when the form states {@code /StructParents} — its MCIDs restart at 0 and the structure tree reaches
     *  them through a reference that names the stream ({@code /Stm}, PDF 14.7.4.3). Keyed by the page alone,
     *  a form's MCID 0 was filed under the page's MCID 0 and the two elements shared their content. */
    public record Mcid(COSStream stream, int id) {}

    private static final Mcid NO_MCID = new Mcid(null, -1);
    /** The key the content of an {@code /Artifact} sequence is filed under: no element's, and no text a tag tree
     *  is expected to mark (a running head, a folio, a rule). */
    public static final Mcid ARTIFACT = new Mcid(null, -2);
    private final java.util.Deque<Mcid> mcidStack = new java.util.ArrayDeque<>();
    // the form XObjects being descended that number their own marked content, innermost first
    private final java.util.Deque<COSStream> mcidScopes = new java.util.ArrayDeque<>();
    // optional-content (/OC) nesting, parallel to mcidStack: each entry is a layer id, or "" when
    // the marked-content sequence is not optional content.
    private final java.util.Deque<String> ocStack = new java.util.ArrayDeque<>();

    /** Innermost enclosing marked-content id, or null if the content is untagged. */
    protected Mcid currentMcid() {
        for (Mcid m : mcidStack) if (m.id() >= 0 || m == ARTIFACT) return m;
        return null;
    }

    @Override public void showForm(PDFormXObject form) throws IOException {
        boolean own = ownsMcids(form);
        if (own) mcidScopes.push(form.getCOSObject());
        try { super.showForm(form); } finally { if (own) mcidScopes.pop(); }
    }

    private static boolean ownsMcids(PDFormXObject form) {
        return form.getCOSObject().containsKey(COSName.STRUCT_PARENTS);
    }

    /** Hooks for optional-content layers: a subclass (the importer) opens an OCDLayerContent on
     *  {@code beginLayer} and closes it on {@code endLayer}. No-op in the base / renderer. */
    protected void beginLayer(String layerId, String name) { }
    protected void endLayer() { }

    @Override
    protected void processOperator(org.apache.pdfbox.contentstream.operator.Operator operator,
                                   List<org.apache.pdfbox.cos.COSBase> operands) throws IOException {
        sugarcube.jexter.core.JxProgress.checkpoint();
        String op = operator.getName();
        if (ENDS_LETTERS.contains(op)) placeLetters();
        if ("BDC".equals(op) || "BMC".equals(op)) {
            flushText();                       // commit the run under its current MCID before the context changes
            int id = mcidOf(operands);
            boolean artifact = !operands.isEmpty() && operands.get(0) instanceof COSName n && "Artifact".equals(n.getName());
            mcidStack.push(id >= 0 ? new Mcid(mcidScopes.peek(), id) : artifact ? ARTIFACT : NO_MCID);
            String[] layer = "BDC".equals(op) ? layerOf(operands) : null;   // optional content (/OC) only on BDC
            ocStack.push(layer != null ? layer[0] : "");                    // "" = not an OC sequence
            if (layer != null) beginLayer(layer[0], layer[1]);
        } else if ("EMC".equals(op)) {
            flushText();                       // commit the marked run before popping its MCID
            if (!mcidStack.isEmpty()) mcidStack.pop();
            if (!ocStack.isEmpty()) { String id = ocStack.pop(); if (!id.isEmpty()) endLayer(); }
        }
        String[] own = "Do".equals(op) ? layerOfObject(operands) : null;        // the object drawn carries its layer itself
        if (own != null) { flushText(); beginLayer(own[0], own[1]); }
        try { super.processOperator(operator, operands); }
        finally { if (own != null) { flushText(); endLayer(); } }
    }

    private int mcidOf(List<org.apache.pdfbox.cos.COSBase> operands) {
        if (operands.size() < 2) return -1;
        org.apache.pdfbox.cos.COSBase props = operands.get(1);
        if (props instanceof COSDictionary d) return d.getInt(COSName.MCID, -1);
        if (props instanceof COSName n) {
            try {
                var pl = getResources().getProperties(n);
                if (pl != null) return pl.getCOSObject().getInt(COSName.MCID, -1);
            } catch (Exception ignore) {}
        }
        return -1;
    }

    /** If a {@code BDC} marks an optional-content sequence ({@code /OC}), resolve the OCG and
     *  return {@code [layerId, name]}; else null. Handles a direct OCG dict, a named property
     *  resolved via the page {@code /Properties}, and an OCMD membership dict (first OCG). */
    private String[] layerOf(List<org.apache.pdfbox.cos.COSBase> operands) {
        if (operands.size() < 2 || !(operands.get(0) instanceof COSName tag) || !"OC".equals(tag.getName()))
            return null;
        try {
            org.apache.pdfbox.cos.COSBase props = operands.get(1);
            COSDictionary ocg = null;
            if (props instanceof COSDictionary d) ocg = d;
            else if (props instanceof COSName n) {
                var pl = getResources().getProperties(n);
                if (pl != null) ocg = pl.getCOSObject();
            }
            return layerOf(ocg);
        } catch (Exception e) {
            JxLog.debug(PdfStreamEngine.class, "optional-content resolve failed", e);
            return null;
        }
    }

    /** The layer an XObject names in its own {@code /OC} (a form, a group, an image: a watermark, a drawing's
     *  stratum), as {@link #layerOf(List)}. */
    private String[] layerOfObject(List<org.apache.pdfbox.cos.COSBase> operands) {
        if (operands.isEmpty() || !(operands.get(0) instanceof COSName name) || getResources() == null) return null;
        COSDictionary all = getResources().getCOSObject().getCOSDictionary(COSName.XOBJECT);
        COSDictionary object = all == null ? null : all.getCOSDictionary(name);
        return object == null ? null : layerOf(object.getCOSDictionary(COSName.OC));
    }

    /** An OCG, or an OCMD's first → {@code [layerId, name]}; null for none. */
    private static String[] layerOf(COSDictionary ocg) {
        if (ocg == null) return null;
        if (COSName.getPDFName("OCMD").equals(ocg.getCOSName(COSName.TYPE))) {   // membership → first OCG
            org.apache.pdfbox.cos.COSBase ocgs = ocg.getDictionaryObject(COSName.getPDFName("OCGs"));
            if (ocgs instanceof COSArray a && a.size() > 0 && a.getObject(0) instanceof COSDictionary first) ocg = first;
            else if (ocgs instanceof COSDictionary single) ocg = single;
        }
        String name = ocg.getString(COSName.NAME);
        if (name == null || name.isBlank()) name = "Layer";
        name = name.trim();
        return new String[]{ "L_" + name.replaceAll("\\s+", "_"), name };
    }

    /** Descend into a transparency-group form's content (PDFBox's default {@code Do} handling).
     *  Exposed so a subclass can reuse the descent while replacing the group composite policy. */
    protected void descendGroup(PDTransparencyGroup form) throws IOException {
        boolean own = ownsMcids(form);
        if (own) mcidScopes.push(form.getCOSObject());
        try { super.showTransparencyGroup(form); } finally { if (own) mcidScopes.pop(); }
    }

    /** PDF blend-mode name for a PDFBox {@link BlendMode} (null for Normal/unmapped). */
    protected static String blendName(BlendMode bm) { return PdfColors.blendName(bm); }

    // open text run (glyphs grouped by font/fill/mode/baseline)
    private OCDText run;
    private AffineTransform runInverse;    // its inverse (page→em)
    private double runSize;                // effective point size of the run
    private String runKey;
    private String runClipId;              // clip active for this run (part of run state)
    private boolean runClippedOut;         // …and whether that clip had no area AT THE TIME

    // deferred clip (PageDrawer pattern): W marks pending, applied after the paint op
    private int pendingClipRule = -1;
    private int clipSeq = 0;
    private Area lastClipArea;     // dedup cache: consecutive nodes usually share a clip
    private String lastClipId;

    // getCurrentClippingPath() caches only while ONE clip path is stacked; with two or more — a boxed
    // article, a form inside a page — PDFBox re-intersects the whole stack on every call and hands back a
    // fresh Area, so the dedup below cannot short-circuit on identity either. Asked once per glyph, that
    // was 30% of a press page. The live clip is therefore fetched once per change of it. The id stays
    // lazy: asking for the bounds must not register a clip the caller may discard, or the c-numbering moves.
    private boolean clipFetched;
    private Area liveClip;
    private boolean clipIdKnown;
    private String clipIdCache;

    private void dropClip() { clipFetched = false; clipIdKnown = false; }

    /** The live clip, fetched at most once between two changes of it. */
    private Area liveClip() {
        if (!clipFetched) { liveClip = getGraphicsState().getCurrentClippingPath(); clipFetched = true; }
        return liveClip;
    }

    // text clipping (Tr 4–7): glyph outlines buffered between BT/ET, then unioned and intersected
    // into the clip at ET. The base engine — unlike PageDrawer — does not build the text clip, so we
    // reconstruct each glyph's outline ourselves (we already know the font + code) and apply it.
    private List<Shape> textClippings;

    protected PdfStreamEngine(PDPage pdPage, OCDDocument doc, OCDPage page, FontExtractor fonts, boolean mergeGlyphClips) {
        super(pdPage);
        this.doc = doc;
        this.page = page;
        this.fonts = fonts;
        this.mergeGlyphClips = mergeGlyphClips;
    }

    // ── path construction (page-space) ─────────────────────────────────────────
    @Override public void moveTo(float x, float y)                                  { path.moveTo(x, y); }
    @Override public void lineTo(float x, float y)                                  { path.lineTo(x, y); }
    @Override public void curveTo(float x1, float y1, float x2, float y2, float x3, float y3) { path.curveTo(x1, y1, x2, y2, x3, y3); }
    @Override public void closePath()                                               { path.closePath(); }
    @Override public void appendRectangle(Point2D p0, Point2D p1, Point2D p2, Point2D p3) {
        path.moveTo(p0.getX(), p0.getY());
        path.lineTo(p1.getX(), p1.getY());
        path.lineTo(p2.getX(), p2.getY());
        path.lineTo(p3.getX(), p3.getY());
        path.closePath();
    }
    @Override public Point2D getCurrentPoint() {
        Point2D p = path.getCurrentPoint();
        return p != null ? p : new Point2D.Float(0, 0);
    }
    @Override public void endPath() { applyPendingClip(); path = new JxPath(); }   // e.g. W n

    // q/Q swap the whole state, clip included — and PDFBox clips every nested stream to its own BBox
    // (form XObject, Type3 glyph, tiling pattern, annotation, transparency group) between such a pair.
    @Override public void saveGraphicsState()    { super.saveGraphicsState();    dropClip(); }
    @Override public void restoreGraphicsState() { super.restoreGraphicsState(); dropClip(); }

    // ── painting ────────────────────────────────────────────────────────────────
    @Override public void fillPath(int windingRule) throws IOException {
        path.setWindingRule(windingRule);
        if (beyondVectors(getGraphicsState(), false) && emitFromReference(new Area(path)))
            { applyPendingClip(); path = new JxPath(); return; }
        emit(fillPaint(new OCDPath(path)));
        applyPendingClip();
        path = new JxPath();
    }

    @Override public void strokePath() throws IOException {
        if (beyondVectors(getGraphicsState(), true) && emitFromReference(strokedArea()))
            { applyPendingClip(); path = new JxPath(); return; }
        OCDPath outline = strokeOutline();
        if (outline != null) emit(outline);
        else {
            OCDPath n = new OCDPath(path).stroke(strokeArgb()).pen(pen());
            n.strokeCmyk(strokeCmyk());
            emit(n);
        }
        applyPendingClip();
        path = new JxPath();
    }

    @Override public void fillAndStrokePath(int windingRule) throws IOException {
        path.setWindingRule(windingRule);
        PDGraphicsState gs = getGraphicsState();
        if (beyondVectors(gs, false) || beyondVectors(gs, true)) {
            Area ink = new Area(path);
            ink.add(strokedArea());
            if (emitFromReference(ink)) { applyPendingClip(); path = new JxPath(); return; }
        }
        OCDPath outline = strokeOutline();
        if (outline != null) { emit(fillPaint(new OCDPath(path))); emit(outline); }
        else {
            OCDPath n = fillPaint(new OCDPath(path)).stroke(strokeArgb()).pen(pen());
            n.strokeCmyk(strokeCmyk());
            emit(n);
        }
        applyPendingClip();
        path = new JxPath();
    }

    /**
     * The stroke as the FILLED outline it paints, when one width cannot say it — or null.
     *
     * <p>A PDF pen is a circle in USER space: under a CTM that scales x and y differently it lands
     * on the page as an ellipse, and a line is as thick as that ellipse is across it. The model's
     * stroke has one page-space width, which PDFBox's {@code transformWidth} averages over both
     * axes. A chart drew its year gridlines as horizontal segments turned upright by
     * {@code 0 -6.9853 0.14316 0 cm}, 2.407 wide: the ellipse is 0.34 pt across the line and
     * 16.8 pt along it, the average said 11.8, and every gridline came out a black bar.
     * Here the pen is traced where it lives — the path brought back to user space, stroked there
     * with the full line style, the outline carried forward by the CTM — so it is exact for any
     * direction, dashes and caps included. Isotropic CTMs (translation, rotation, uniform scale)
     * keep the ordinary stroke, and so does a hairline, which has no width to distort.
     */
    private OCDPath strokeOutline() {
        PDGraphicsState gs = getGraphicsState();
        float lw = gs.getLineWidth();
        if (lw <= 0) return null;
        AffineTransform ctm = gs.getCurrentTransformationMatrix().createAffineTransform();
        double a = ctm.getScaleX(), b = ctm.getShearY(), c = ctm.getShearX(), d = ctm.getScaleY();
        double p = a * a + b * b + c * c + d * d, det = Math.abs(a * d - b * c);
        double disc = Math.sqrt(Math.max(0, p * p - 4 * det * det));
        double smax = Math.sqrt((p + disc) / 2), smin = Math.sqrt(Math.max(0, (p - disc) / 2));
        if (smin <= 1e-9 || smax / smin < 1.02) return null;          // isotropic enough, or degenerate
        if (transformWidth(lw) < 0.05 || lw * smin < 0.05) return null;   // a hairline stays a hairline
        Shape ink = penOutline(0);
        if (ink == null) return null;
        JxPath outline = new JxPath(ink);
        outline.setWindingRule(java.awt.geom.Path2D.WIND_NON_ZERO);
        OCDPath o = new OCDPath(outline).fill(strokeArgb());
        o.fillCmyk(strokeCmyk());                                     // the pen's colour, now a fill
        return o;
    }

    /** The current path as the stroke paints it, in page space: the pen traced in USER space (untransformed
     *  width and dash, never thinner than {@code minWidth} there), the outline carried forward by the CTM —
     *  exact under any CTM, dashes and caps included. Null when the CTM cannot be inverted. */
    private Shape penOutline(double minWidth) {
        PDGraphicsState gs = getGraphicsState();
        AffineTransform ctm = gs.getCurrentTransformationMatrix().createAffineTransform();
        try {
            Shape local = ctm.createInverse().createTransformedShape(path);
            double[] dash = null;
            PDLineDashPattern dp = gs.getLineDashPattern();
            if (dp != null && dp.getDashArray() != null && dp.getDashArray().length > 0) {
                float[] da = dp.getDashArray();
                dash = new double[da.length];
                for (int i = 0; i < da.length; i++) dash[i] = da[i];
            }
            java.awt.BasicStroke pen = new JxStroke(gs.getLineWidth(), JxStroke.Cap.of(gs.getLineCap()), JxStroke.Join.of(gs.getLineJoin()),
                    gs.getMiterLimit(), dash, dp == null ? 0 : dp.getPhase()).awt(1, minWidth);
            return ctm.createTransformedShape(pen.createStrokedShape(local));
        } catch (java.awt.geom.NoninvertibleTransformException | IllegalArgumentException e) {
            return null;
        }
    }

    /** What a stroke of the current path covers, for cropping it from the reference: a hairline is given
     *  one page unit, and a pen that cannot be traced the path's own bounds. */
    private Area strokedArea() {
        Shape ink = penOutline(1 / Math.max(1e-6, transformWidth(1)));
        return new Area(ink != null ? ink : path.getBounds2D());
    }

    /** Apply the current non-stroking paint to a path: the solid argb, plus a first-class gradient
     *  when the fill colour is an axial/radial shading pattern (the solid stays as the flat fallback). */
    private OCDPath fillPaint(OCDPath n) {
        n.fill(fillArgb());
        OCDGradient g = fillGradientOrNull();
        if (g != null) n.fill(g.flatArgb()).fillGradient(g);
        else n.fillCmyk(fillCmyk());
        return n;
    }

    /** Lazily-rendered PDFBox reference raster of the CURRENT page (page space, ~2 px/unit),
     *  installed by the importer. Null when unavailable (e.g. fidelity probes). */
    protected java.util.function.Supplier<BufferedImage> referenceRaster;
    private BufferedImage refRasterCache;

    /** True when a paint in this state cannot be expressed by the model as vectors: anything under a soft
     *  mask (ExtGState /SMask) — fill, stroke, glyph, image, gradient and {@code sh} alike — or a tiling
     *  pattern, or a shading pattern that is neither axial nor radial (a mesh, a function: TikZ/pgfplots fills each
     *  patch of a surface with one), in the paint used ({@code stroking} or not). The model has a gradient; it has
     *  no mask, no mesh — a Möbius band's 300 mesh-filled patches came out as grey slabs. Checked
     *  for fills alone, a soft-masked stroke, glyph or image painted opaque, and a blue gradient fading over a
     *  photo came back as a slab hiding it (a press cover ad, measured). The importer and the reference
     *  raster ({@link ReferenceRaster}) ask the same question, so the crop holds exactly what is cropped. */
    static boolean beyondVectors(PDGraphicsState gs, boolean stroking) {
        if (gs.getSoftMask() != null) return true;
        PDColorSpace cs = stroking ? gs.getStrokingColorSpace() : gs.getNonStrokingColorSpace();
        if (cs instanceof PDPattern pcs) {
            try {
                PDAbstractPattern p = pcs.getPattern(stroking ? gs.getStrokingColor() : gs.getNonStrokingColor());
                if (p instanceof org.apache.pdfbox.pdmodel.graphics.pattern.PDTilingPattern) return true;
                if (p instanceof PDShadingPattern sp && sp.getShading() != null) {
                    int type = sp.getShading().getShadingType();       // a mesh or a function: no ramp the model holds
                    return type != 2 && type != 3;
                }
            } catch (Exception e) { return true; }
        }
        return false;
    }

    /** Emit {@code area} (page space) as an image cropped from the PDFBox reference raster —
     *  the same "PDFBox is the reference rasteriser" principle as mesh shadings. The region
     *  looks exactly right; content painted later still covers it (z order preserved). */
    private boolean emitFromReference(Area area) {
        if (referenceRaster == null) return false;
        if (refRasterCache == null) refRasterCache = referenceRaster.get();
        BufferedImage ref = refRasterCache;
        if (ref == null) return false;
        Area a = new Area(area);
        Area clip = getGraphicsState().getCurrentClippingPath();
        if (clip != null) a.intersect(clip);
        if (a.isEmpty()) return true;                       // nothing visible: consumed
        if (a.getBounds2D().getWidth() < 0.5 || a.getBounds2D().getHeight() < 0.5) return true;
        JxRect pb = page.effectiveBox();
        double sx = ref.getWidth() / pb.width(), sy = ref.getHeight() / pb.height();
        // The reference holds the offending paint alone, so the crop may reach past its exact outline: one pixel
        // more keeps the antialiased edge the reference drew, which a hard clip on the outline would cut away.
        a.add(new Area(new java.awt.BasicStroke((float) (2 / Math.min(sx, sy))).createStrokedShape(a)));
        Rectangle2D b0 = a.getBounds2D();
        // Snap the crop to the reference pixel grid: the copy becomes an exact 1:1 pixel
        // transfer (no sub-pixel phase — decisive on high-frequency fills like tilings).
        Rectangle2D b = new Rectangle2D.Double(
                Math.floor(b0.getMinX() * sx) / sx, Math.floor(b0.getMinY() * sy) / sy,
                (Math.ceil(b0.getMaxX() * sx) - Math.floor(b0.getMinX() * sx)) / sx,
                (Math.ceil(b0.getMaxY() * sy) - Math.floor(b0.getMinY() * sy)) / sy);
        int w = Math.max(1, (int) Math.round(b.getWidth() * sx));
        int h = Math.max(1, (int) Math.round(b.getHeight() * sy));
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // page space → crop pixels (top-down flip), then draw the full-page raster through it
            g.setTransform(new AffineTransform(sx, 0, 0, -sy, -b.getMinX() * sx, b.getMaxY() * sy));
            g.clip(a);
            g.drawImage(ref, new AffineTransform(1 / sx, 0, 0, -1 / sy, pb.x(), pb.y() + pb.height()), null);
        } finally { g.dispose(); }
        try { emit(placed(img, b)); } catch (IOException e) { return false; }
        return true;
    }

    /** The pixels per page unit for a crop of the reference raster of {@code w × h} page units: ~2, capped at
     *  {@value #RASTER_BUDGET} pixels so a huge region cannot blow up memory. What the import renders from the
     *  MODEL (a baked group) is bounded by the renderer's own canvas budget, {@code OCDRenderer.MAX_CANVAS}. */
    static double rasterScale(double w, double h) {
        double scale = 2.0;
        long px = (long) Math.ceil(w * scale) * (long) Math.ceil(h * scale);
        return px > RASTER_BUDGET ? scale * Math.sqrt((double) RASTER_BUDGET / px) : scale;
    }

    private static final long RASTER_BUDGET = 4_000_000;

    /** A raster stored once as a PNG resource; its ref. */
    protected String storePng(BufferedImage img) throws IOException {
        return doc.storeImage("png", sugarcube.jexter.core.JxRaster.png(img));
    }

    /** A raster as the image node that paints it over {@code box} (page space, Y-up; the image is top-down). */
    protected OCDImage placed(BufferedImage img, Rectangle2D box) throws IOException {
        OCDImage n = new OCDImage(storePng(img)).pixelSize(img.getWidth(), img.getHeight());
        n.transform(JxTransform.of(new AffineTransform(box.getWidth(), 0, 0, box.getHeight(), box.getMinX(), box.getMinY())));
        return n;
    }

    @Override public void clip(int windingRule)        { pendingClipRule = windingRule; }
    @Override public void shadingFill(COSName shading) {
        // The `sh` operator paints a shading across the current clip region. OCD has no
        // gradient primitive, so we rasterize the shading (via PDFBox's own PDShading.toPaint
        // — the reference rasteriser) and emit it as an OCDImage. The fill area mirrors
        // PageDrawer exactly: the shading's OWN extent (BBox, or its computed axis bounds)
        // intersected with the clip — NOT the whole clip. A non-extended axial/radial gradient
        // only covers its axis span, so filling the whole clip would flood past it and bury
        // whatever is painted behind (e.g. the maroon background under this cover's gradients).
        try {
            PDShading sh = getResources().getShading(shading);
            if (sh == null) return;
            Matrix ctm = getGraphicsState().getCurrentTransformationMatrix();
            Area clip = getGraphicsState().getCurrentClippingPath();

            Area area;
            PDRectangle sbbox = sh.getBBox();
            if (sbbox != null) {
                area = new Area(sbbox.transform(ctm));
                if (clip != null) area.intersect(clip);
            } else {
                Rectangle2D rb = sh.getBounds(new AffineTransform(), ctm);
                if (rb != null) {
                    rb.add(Math.floor(rb.getMinX() - 1), Math.floor(rb.getMinY() - 1));
                    rb.add(Math.ceil(rb.getMaxX() + 1), Math.ceil(rb.getMaxY() + 1));
                    area = new Area(rb);
                    if (clip != null) area.intersect(clip);
                } else if (clip != null) {
                    area = clip;
                } else {
                    JxRect pb = page.effectiveBox();
                    area = new Area(new Rectangle2D.Double(pb.x(), pb.y(), pb.width(), pb.height()));
                }
            }
            if (area.isEmpty()) return;
            Rectangle2D b = area.getBounds2D();
            if (b.getWidth() < 0.5 || b.getHeight() < 0.5) return;
            if (beyondVectors(getGraphicsState(), false) && emitFromReference(area)) return;
            float alpha = (float) getGraphicsState().getNonStrokeAlphaConstant();

            // Axial/radial → first-class gradient: emit the fill region (extent ∩ clip) as an OCDPath
            // carrying the gradient paint, instead of rasterising. Mesh/function shadings fall through.
            OCDGradient grad = PdfColors.gradientOf(sh, ctm, alpha);
            if (grad != null) {
                emit(new OCDPath(new JxPath(area)).fill(grad.flatArgb()).fillGradient(grad));
                return;
            }

            double scale = rasterScale(b.getWidth(), b.getHeight());
            int w = Math.max(1, (int) Math.ceil(b.getWidth() * scale));
            int h = Math.max(1, (int) Math.ceil(b.getHeight() * scale));

            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                // page space → image pixels: x→(X-minX)*sx ; y→(maxY-Y)*sy (flip to top-down)
                double sx = w / b.getWidth(), sy = h / b.getHeight();
                g.setTransform(new AffineTransform(sx, 0, 0, -sy, -b.getMinX() * sx, b.getMaxY() * sy));
                g.clip(area);                                   // restrict to shading-extent ∩ clip, in page space
                g.setPaint(sh.toPaint(ctm));                    // gradient in page space (ctm maps shading→page)
                g.fill(b);
            } finally { g.dispose(); }

            OCDImage n = placed(img, b);
            n.alpha(alpha);
            emit(n);
        } catch (Exception e) {   // unsupported / malformed shading → skip, never crash the page
            JxLog.debug(PdfStreamEngine.class, "shading skipped (unsupported/malformed)", e);
        }
    }

    @Override public void drawImage(PDImage pdImage) throws IOException {
        if (getGraphicsState().getSoftMask() != null) {                // the image under its mask, from the reference
            AffineTransform ctm = getGraphicsState().getCurrentTransformationMatrix().createAffineTransform();
            if (emitFromReference(new Area(ctm.createTransformedShape(new Rectangle2D.Double(0, 0, 1, 1))))) return;
        }
        if (pictures == null) pictures = new PictureStore(doc);
        var at = getGraphicsState().getCurrentTransformationMatrix();
        double pixel = Math.min(at.getScalingFactorX() / pdImage.getWidth(), at.getScalingFactorY() / pdImage.getHeight());   // in points
        boolean smooth = pdImage.getInterpolate() && !pdImage.isStencil() && pixel >= SvgPaint.COARSE;
        var p = pictures.of(pdImage, pdImage.isStencil() ? fillArgb() | 0xFF000000 : 0, smooth);       // a stencil's opacity is the node's, said once
        if (p == null) return;
        OCDImage n = new OCDImage(p.ref()).pixelSize(p.width(), p.height());
        if (p.mask() != null) n.maskRef(p.mask());
        n.transform(JxTransform.of(getGraphicsState().getCurrentTransformationMatrix().createAffineTransform()));
        n.alpha((float) getGraphicsState().getNonStrokeAlphaConstant());
        emit(n);
    }

    /** The pictures of the document, shared by its pages. */
    private PictureStore pictures;
    void pictures(PictureStore shared) { this.pictures = shared; }

    /** BT — start a fresh text-clip buffer (alongside the base text-matrix reset). */
    @Override public void beginText() throws IOException {
        super.beginText();
        textClippings = new ArrayList<>();
        maskedInk = null;
    }

    // glyphs painted under a soft mask in this text object: their ink comes from the reference, once, at ET
    private Area maskedInk;

    /** ET — fold any accumulated text clip (Tr modes 4–7) into the graphics-state clip, so content
     *  painted "through" the clipping text (e.g. an image filling textured/gradient glyphs) is masked
     *  to the glyph shapes. Mirrors {@code PageDrawer.endTextClip}; without it the following content
     *  would only see the rectangular {@code W} clip and render as solid boxes. */
    @Override public void endText() throws IOException {
        if (textClippings != null && !textClippings.isEmpty()
                && getGraphicsState().getTextState().getRenderingMode().isClip()) {
            GeneralPath clip = new GeneralPath(Path2D.WIND_NON_ZERO, textClippings.size());
            for (Shape s : textClippings) clip.append(s, false);   // union of the glyph outlines
            getGraphicsState().intersectClippingPath(clip);
            lastClipArea = null;   // clip mutated in place — drop the dedup cache so it re-registers
            dropClip();
        }
        textClippings = null;
        if (maskedInk != null) { flushText(); emitFromReference(maskedInk); maskedInk = null; }
        super.endText();
    }

    /** A Type 3 glyph is a tiny content stream. One that is a plain outline is text like any other font's
     *  ({@link Type3Glyphs}: Chrome writes whole documents so). Any other — a bitmap, its own colours, a pattern or a soft
     *  mask painted through it — goes through THIS engine: its path and image operators fire under the glyph's
     *  matrix and land in the model as vector content, the exact ink; the character it stands for follows as a run with no
     *  ink of its own, as a scan's words do: dropped, the page looked the same and read as nothing. It follows once the whole
     *  text object is drawn, or a letter of another kind comes ({@link #placeLetters}). */
    @Override protected void showType3Glyph(Matrix trm, PDType3Font font, int code, Vector displacement) throws IOException {
        PDGraphicsState gs = getGraphicsState();
        String uni = sugarcube.jexter.core.JxText.sanitize(GlyphNames.unicode(font, code));
        AffineTransform at = trm.createAffineTransform();
        at.concatenate(Type3Glyphs.frame(font));
        boolean outline = fonts.hasOutline(font, code, getPage());      // asked first: what capture() stores
        if (outline && gs.getSoftMask() == null && !gs.getNonStrokingColor().isPattern() && at.getDeterminant() != 0) {
            place(fonts.capture(font, code, uni), fonts.gid(font, code), uni, 0, at);       // the text rendering mode says nothing to a Type 3 font
            return;
        }
        var proc = font.getCharProc(code);
        if (proc == null) return;
        commitRun();                                       // marks interleave with runs: keep z order
        boolean nested = inGlyph;
        inGlyph = true;
        try { processType3Stream(proc, trm); } finally { inGlyph = nested; }
        if (uni != null && !uni.isBlank() && at.getDeterminant() != 0) drawnLetters.add(new DrawnLetter(fonts.capture(font, code, uni), fonts.gid(font, code), uni, at, fillArgb(), fillCmyk()));
    }

    /** A letter painted by its own little stream, its character still to be put on the page. */
    private record DrawnLetter(String fontId, int gid, String uni, AffineTransform at, int fill, sugarcube.jexter.core.JxCmyk cmyk) {}
    private final List<DrawnLetter> drawnLetters = new ArrayList<>();
    private boolean inGlyph;
    /** What ends a text object, or changes the clip its letters are seen through. A mark, a group or the page's end comes by {@link #flushText}. */
    private static final java.util.Set<String> ENDS_LETTERS = java.util.Set.of("ET", "Do", "BI", "q", "Q", "W", "W*", "cm");

    /** The characters of the letters drawn so far, together. They paint nothing, so their place in the paint order is free; and one put after
     *  each drawing was a run alone between two drawings, hence a paragraph alone: a newspaper's page held 3,400 of them, one a letter. */
    private void placeLetters() {
        if (drawnLetters.isEmpty() || inGlyph) return;
        List<DrawnLetter> letters = List.copyOf(drawnLetters);
        drawnLetters.clear();
        for (DrawnLetter l : letters) place(l.fontId, l.gid, l.uni, 3, l.at, l.fill, l.cmyk);
        commitRun();
    }

    @Override protected void showGlyph(Matrix trm, PDFont font, int code, Vector displacement) throws IOException {
        // PDFBox's DEFAULT showGlyph is the type3 dispatcher (instanceof → showType3Glyph);
        // overriding it severs that route, so restore it explicitly before glyph capture.
        if (font instanceof PDType3Font t3) { showType3Glyph(trm, t3, code, displacement); return; }
        String uni = sugarcube.jexter.core.JxText.sanitize(GlyphNames.unicode(font, code));
        String fontId = fonts.capture(font, code, uni);
        if (fontId == null) return;

        int mode = getGraphicsState().getTextState().getRenderingMode().intValue();
        // Under a soft mask the INK comes from the reference (cropped at ET) and the run stays as text with
        // no ink of its own — invisible text is text: dropped, it would repaint identically and de-OCR the page.
        if (referenceRaster != null && getGraphicsState().getSoftMask() != null && mode != 3 && mode != 7) {
            Shape ink = clipGlyph(trm, font, code);
            if (ink != null) {
                if (maskedInk == null) maskedInk = new Area();
                maskedInk.add(new Area(ink));
                mode = mode >= 4 ? 7 : 3;
            }
        }
        // Tr 4–7 add the glyph to the text clip. The base engine does not accumulate it, so we
        // rebuild the glyph's page-space outline from the font and buffer it for ET.
        if (textClippings != null && getGraphicsState().getTextState().getRenderingMode().isClip()) {
            Shape gc = clipGlyph(trm, font, code);
            if (gc != null) textClippings.add(gc);
        }
        place(fontId, code, uni, mode, trm.createAffineTransform());
    }

    /** A glyph into the current run, or a new one: {@code at} its em frame on the page. */
    private void place(String fontId, int code, String uni, int mode, AffineTransform at) {
        placeLetters();                                    // an emoji in a sentence is read where it stands
        place(fontId, code, uni, mode, at, fillArgb(), fillCmyk());
    }
    private void place(String fontId, int code, String uni, int mode, AffineTransform at, int fill, sugarcube.jexter.core.JxCmyk fk) {
        // Stroke paint is run state, but only in stroking modes (Tr 1/2/5/6): two stroked runs differing
        // only in stroke colour/width/style must split, else the run captures the first glyph's stroke for
        // all. In fill-only modes the stroke is unused, so it stays out of the key (no spurious split).
        String strokeSig = ((mode & 3) == 1 || (mode & 3) == 2)
                ? "|" + strokeArgb() + ":" + pen() : "";                // the whole pen: a dash alone splits too
        // Blend mode is run state too (the renderer composites text by node.blend, like paths). Non-Normal
        // only — Normal/unmapped is null, so the key is unchanged for the overwhelming fill+Normal case.
        String blend = blendName(getGraphicsState().getBlendMode());
        // The source CMYK is run state as well: two CMYK colours may land on one sRGB value.
        String key = fontId + "|" + fill + "|" + mode + "|" + sig(at)
                + strokeSig + (blend != null ? "|bm:" + blend : "") + (fk != null ? "|k:" + fk.toData() : "");
        // A clip no larger than one glyph cell is a per-glyph self-clip (some generators clip
        // each letter to its own outline): visually neutral for the glyph it accompanies, so we
        // ignore it — keeps runs merged and avoids registering a tiny clip per letter.
        Area clip = liveClip();
        String cid = (mergeGlyphClips && isGlyphClip(at, clip)) ? null : clipIdOf(clip);   // clip is run state: a real clip change starts a new run

        // continue the current run only if state matches AND the glyph sits on its baseline
        double localX = 0;
        boolean cont = run != null && key.equals(runKey) && java.util.Objects.equals(cid, runClipId);
        if (cont) {
            double[] o = { at.getTranslateX(), at.getTranslateY() };
            runInverse.transform(o, 0, o, 0, 1);
            // Off the run's baseline → a new run. A run stores ONE baseline and x per glyph, so a
            // glyph kept despite an offset is silently put back on the line: at 0.2 em a phone
            // number whose digits sit 1.82 pt (0.096 em) higher than its prefix — a text rise done
            // with Tm — came back with every digit after "06" dropped onto the prefix's baseline.
            // 0.01 em is far under what an eye sees (0.1 pt at 10 pt) and far over generator
            // rounding (a 3-decimal Tm at 6 pt is 0.0002 em).
            if (Math.abs(o[1]) > 0.01) cont = false;
            else localX = o[0];
        }
        if (!cont) startRun(fontId, fill, fk, mode, at, key, cid);

        double curX = localX * runSize;

        // Pure ink: the importer records only painted glyphs. Word spaces are NOT trusted from the source —
        // they are derived once, from glyph geometry, when lines are frozen (see Spacer).
        run.add(code, curX, uni);
    }

    private void startRun(String fontId, int fill, sugarcube.jexter.core.JxCmyk fk, int mode, AffineTransform at, String key, String cid) {
        commitRun();
        double fs = Math.hypot(at.getShearX(), at.getScaleY());   // effective em height = point size
        if (fs < 1e-6) fs = 1;
        AffineTransform base = new AffineTransform(at);
        base.scale(1.0 / fs, 1.0 / fs);                           // strip size, keep rotation/shear/pos
        runSize = fs;
        runKey = key;
        runClipId = cid;
        // The verdict is taken HERE, with the run's own clip. flushText() runs later, in a
        // graphics state that has usually moved on — judging there let runs clipped to nothing
        // through, and a press cover showed two hidden advertisements over its masthead.
        runClippedOut = clippedOut();
        try { runInverse = at.createInverse(); } catch (Exception e) { runInverse = new AffineTransform(); }
        run = new OCDText(fontId, fs).fill(fill).renderMode(mode);
        run.fillCmyk(fk);
        if (run.hasStroke()) {
            run.stroke(strokeArgb()).pen(pen());                    // the same pen a path gets
            run.strokeCmyk(strokeCmyk());
        }
        run.transform(JxTransform.of(base));
        if (cid != null) run.clipId(cid);
        String bm = blendName(getGraphicsState().getBlendMode());   // blend rides on the node; renderer composites text by it
        if (bm != null) run.blend(bm);
    }

    /** The text so far put on the page: the letters drawn and still to be placed, and the open run. */
    void flushText() {
        placeLetters();
        commitRun();
    }

    private void commitRun() {
        // A run clipped to nothing is invisible, exactly like a path or an image (see emit): the
        // decision belongs here too, because a run is committed by its own route and would
        // otherwise be the one kind of node that survives a clip with no area.
        if (run != null) cutAtEdge(run);
        if (run != null && !run.glyphs().isEmpty() && !runClippedOut && !offPage(run)) {
            run.z(z++);   // paint order; id minted later by IdStamper (clipId captured at startRun)
            addNode(run);
        }
        run = null;
        runClippedOut = false;
        runInverse = null;
        runKey = null;
        runClipId = null;
    }

    /** The run-continuation key's matrix part. Called ONCE PER GLYPH, so `String.format` is the wrong
     *  tool here: it parses its format string and spins up a Formatter every time, and it measured 13%
     *  of a 600-page import's samples. This writes the same fixed-3-decimal text by hand — same
     *  rounding (HALF_UP on the magnitude, sign kept for a negative that rounds to zero, exactly what
     *  {@code %.3f} does), so runs group identically and the output stays byte-for-byte the same. */
    private static String sig(AffineTransform at) {
        StringBuilder b = new StringBuilder(28);
        f3(b, at.getScaleX()); b.append(',');
        f3(b, at.getShearY()); b.append(',');
        f3(b, at.getShearX()); b.append(',');
        f3(b, at.getScaleY());
        return b.toString();
    }

    /** {@code %.3f} for a finite double, without the Formatter. */
    private static void f3(StringBuilder b, double v) {
        if (!Double.isFinite(v)) { b.append(v); return; }        // NaN/Inf: let the JDK spell it
        boolean neg = v < 0 || (v == 0 && 1 / v < 0);            // keep the sign of -0.0, as %.3f does
        long n = Math.round(Math.abs(v) * 1000.0);
        if (neg) b.append('-');
        b.append(n / 1000).append('.');
        long f = n % 1000;
        if (f < 100) b.append('0');
        if (f < 10) b.append('0');
        b.append(f);
    }

    // ── emission ──────────────────────────────────────────────────────────────
    private void emit(OCDNode n) {
        // A node whose live clip is EMPTY paints nothing — every renderer agrees, and both
        // reference rasterisers (PDFBox, poppler) simply show nothing there. Keeping it costs more
        // than the bytes: a clip with no area is the kind of thing a consumer "helpfully" ignores,
        // and then the hidden content appears. Measured on a press cover whose producer leaves a
        // stale rectangle clipped against each block's real one: 22 of 66 clips with no area, and
        // an advertisement photo spilling over the masthead in the normalised PDF while the source
        // shows it small and framed. Not emitted is not a loss: it was already invisible.
        if (clippedOut()) { commitRun(); return; }
        commitRun();   // commit any open text run first (z-order)
        if (offPage(n)) return;
        // A path with no segment paints nothing, and the page writes no d for it: kept, it held a reading slot
        // the container could not give back (GeoTopo: 43 of them, 15 pages that read back in another order).
        if (n instanceof OCDPath p && (p.geometry() == null || p.geometry().getPathIterator(null).isDone())) return;
        n.z(z++);   // paint order; id minted later by IdStamper
        String cid = currentClipId();
        if (cid != null) n.clipId(cid);
        String name = blendName(getGraphicsState().getBlendMode());
        if (name != null) n.blend(name);
        addNode(n);
    }

    /**
     * True when the node's ink lies wholly outside the MEDIA box: no crop can ever show it, every engine paints
     * nothing there. A layout program exporting spreads writes the whole double page into each of its two
     * pages, the neighbour's half beyond the edge — kept, a table of contents read twice in every text
     * target, and pdftotext once. The media box, not the crop box: a page re-cropped later shows what it holds.
     */
    private boolean offPage(OCDNode n) {
        JxRect ink = n.ink();
        return !ink.isEmpty() && page.mediaBox().intersection(ink).isEmpty();
    }

    /** Drops the letters of a run that lie wholly past the page's edge, as {@link #offPage} drops a run: of a spread
     *  whose next page starts six points before this one's edge, every line was read here too. */
    private void cutAtEdge(OCDText t) {
        JxRect media = page.mediaBox(), ink = t.ink();
        if (ink.isEmpty() || media.contains(ink)) return;
        List<OCDText.Glyph> all = List.copyOf(t.glyphs());
        double em = Math.abs(t.fontSize());
        t.glyphs().clear();
        for (int i = 0; i < all.size(); i++) {
            double x = all.get(i).x(), end = i + 1 < all.size() ? all.get(i + 1).x() : x + em;
            if (end < x) end = x + em;                                              // set right to left
            JxRect cell = t.transform().apply(new JxRect(x, -0.4 * em, Math.max(end - x, 0.05 * em), 1.6 * em));
            if (!media.intersection(cell).isEmpty()) t.add(all.get(i));
        }
    }

    /** True when the live clip has no area at all: whatever would be painted is already invisible. */
    private boolean clippedOut() {
        Area live = liveClip();
        return live != null && live.isEmpty();
    }

    /** Intersect the just-built path into the graphics-state clip (deferred from W). With no path, W says nothing, to PDFBox (PDFBOX-4949) as to
     *  poppler: taken for a clip with no area, it hid the rest of the page, words and pictures. */
    private void applyPendingClip() {
        if (pendingClipRule == -1) return;
        if (path.getPathIterator(null).isDone()) { pendingClipRule = -1; return; }
        path.setWindingRule(pendingClipRule);
        getGraphicsState().intersectClippingPath(new Area(path));
        pendingClipRule = -1;
        dropClip();
    }

    /** True when the active clip is no larger than one glyph cell: a per-glyph self-clip that
     *  cannot cut the glyph it accompanies, so it is a no-op for text. A real text clip (column,
     *  box) is many times the point size and is not matched here. */
    private boolean isGlyphClip(AffineTransform at, Area clip) {
        if (clip == null || clip.isEmpty()) return false;
        double fs = Math.hypot(at.getShearX(), at.getScaleY());
        Rectangle2D b = clip.getBounds2D();
        return fs > 0 && b.getWidth() <= fs * 1.6 && b.getHeight() <= fs * 1.6;
    }

    /** Page-space outline of one glyph for text clipping: {@code trm × fontMatrix × normalizedPath}
     *  — the same convention as {@link FontExtractor} and {@code PageDrawer.showFontGlyph}. Returns
     *  null for Type3 / bitmap fonts (no vector outline to clip with). */
    private static Shape clipGlyph(Matrix trm, PDFont font, int code) {
        if (!(font instanceof PDVectorFont vf)) return null;
        try {
            GeneralPath gp = vf.getNormalizedPath(code);
            if (gp == null) return null;
            AffineTransform at = trm.createAffineTransform();
            at.concatenate(font.getFontMatrix().createAffineTransform());   // glyph space → em, then trm → page
            return at.createTransformedShape(gp);
        } catch (Exception e) {
            return null;
        }
    }

    /** The id of the live clip — the page-table id, or null while it still covers the whole page. The
     *  clip is passed IN rather than fetched: {@link PDGraphicsState#getCurrentClippingPath()} rebuilds
     *  it on every call, and the glyph path needs it twice in one expression. Between two changes of the clip the answer cannot move, so it is settled
     *  once: {@link Area#equals} computes a symmetric difference, and PDFBox hands back a fresh Area on
     *  every call so the dedup cannot even short-circuit on identity — 21% of a press page went there. */
    private String clipIdOf(Area clip) {
        if (clipIdKnown) return clipIdCache;
        clipIdCache = registerClip(clip);
        clipIdKnown = true;
        return clipIdCache;
    }

    private String registerClip(Area clip) {
        if (clip == null || coversPage(clip)) return null;
        if (lastClipArea != null && clip.equals(lastClipArea)) return lastClipId;
        String id = "c" + (++clipSeq);
        page.addClip(new OCDClip(id, new JxPath(clip)));
        lastClipArea = clip;
        lastClipId = id;
        return id;
    }

    private String currentClipId() { return clipIdOf(liveClip()); }

    private boolean coversPage(Area clip) {
        JxRect b = page.effectiveBox();
        Rectangle2D r = clip.getBounds2D();
        return r.getMinX() <= b.minX() + 0.5 && r.getMinY() <= b.minY() + 0.5
            && r.getMaxX() >= b.maxX() - 0.5 && r.getMaxY() >= b.maxY() - 0.5;
    }

    /**
     * The current pen: width, cap, join, miter and dash, the lengths through the CTM — one for paths and runs.
     *
     * <p>PDF line width 0 means "the thinnest device line" (~1 device px). The SVG projection cannot say that
     * (width 0 paints nothing, the CSS default 1 over-inks), so the ONE import convention maps it to 0.75 pt —
     * one device pixel at 96 dpi — for every consumer alike.
     */
    private JxStroke pen() {
        PDGraphicsState gs = getGraphicsState();
        double w = transformWidth(gs.getLineWidth());
        double[] dash = null;
        double phase = 0;
        PDLineDashPattern d = gs.getLineDashPattern();
        if (d != null && d.getDashArray() != null && d.getDashArray().length > 0) {
            float[] da = d.getDashArray();
            dash = new double[da.length];
            for (int i = 0; i < da.length; i++) dash[i] = transformWidth(da[i]);
            phase = transformWidth(d.getPhase());
        }
        return new JxStroke(w < 0.05 ? 0.75 : w, JxStroke.Cap.of(gs.getLineCap()), JxStroke.Join.of(gs.getLineJoin()),
                gs.getMiterLimit(), dash, phase);
    }

    /** A paint as the model takes it: its sRGB, and the CMYK it was stated in or null. */
    private record Paint(PDColorSpace space, PDColor color, float alpha, int argb, sugarcube.jexter.core.JxCmyk cmyk) {}
    private Paint filling, stroking;

    /** {@code last} when the state still holds that very colour, else the colour resolved: asked for each glyph, and a
     *  colour behind an ink's function or a profile costs more than the glyph (two fifths of a press book's import). */
    private Paint paint(Paint last, PDColorSpace space, PDColor color, double constant) {
        float alpha = (float) constant;
        if (last != null && last.space == space && last.color == color && last.alpha == alpha) return last;
        int argb = resolveArgb(space, color, alpha);
        return new Paint(space, color, alpha, argb, PdfColors.cmykOf(space, color, argb));
    }
    private Paint filling() {
        PDGraphicsState gs = getGraphicsState();
        return filling = paint(filling, gs.getNonStrokingColorSpace(), gs.getNonStrokingColor(), gs.getNonStrokeAlphaConstant());
    }
    private Paint stroking() {
        PDGraphicsState gs = getGraphicsState();
        return stroking = paint(stroking, gs.getStrokingColorSpace(), gs.getStrokingColor(), gs.getAlphaConstant());
    }

    private int fillArgb() { return filling().argb; }

    /** The fill's colour AS THE DOCUMENT STATED IT, when that was CMYK — see {@link sugarcube.jexter.core.JxCmyk}. */
    private sugarcube.jexter.core.JxCmyk fillCmyk() { return filling().cmyk; }

    private sugarcube.jexter.core.JxCmyk strokeCmyk() { return stroking().cmyk; }

    /** The document's CMYK output intent, when it has one — installed by the importer, shared by every
     *  page. Null: {@code DeviceCMYK} converts through PDFBox's built-in profile, as it always did. */
    private OutputIntentCmyk intentCmyk;
    void intentCmyk(OutputIntentCmyk c) { this.intentCmyk = c; }

    private int strokeArgb() { return stroking().argb; }

    /**
     * Resolve a paint color to sRGB argb. A pattern colour space has no single colour —
     * {@code PDPattern.toRGB} throws — but a SHADING pattern has a colour ramp, and a node that
     * cannot carry a ramp is better served by a point on it than by a neutral grey: a mauve
     * headline filled with an axial shading came out as exactly rgb(128,128,128) over 4457 pixels
     * of a press page, which is not a colour, it is our fallback showing through. So the ramp is
     * sampled and averaged (see {@link #shadingArgb}). Paths do better still — they carry the real
     * {@link OCDGradient} (see {@link #fillGradientOrNull}) and only land here when the shading is
     * a mesh; text has one {@code int} of paint and this is the closest honest value for it.
     *
     * <p>A tiling pattern (PatternType 1) has no ramp at all — it is a drawing — and still
     * flattens to neutral, as does any other {@code toRGB} failure, rather than crashing on a
     * malformed real-world colour space.
     */
    private int resolveArgb(PDColorSpace cs, PDColor color, float alpha) {
        try {
            if (cs instanceof PDPattern pcs) {
                Integer sampled = shadingArgb(pcs, color, alpha);
                return sampled != null ? sampled : neutral(alpha);
            }
            if (intentCmyk != null) {                          // CMYK means what the output intent says it means
                float[] k = PdfColors.cmykComponents(cs, color);
                if (k != null) return JxColor.ofRgb(intentCmyk.toRGB(k), alpha).argb();
            }
            float[] rgb = cs.toRGB(color.getComponents());
            return JxColor.ofRgb(rgb, alpha).argb();
        } catch (Exception e) {   // IOException, UnsupportedOperationException (patterns), malformed CS
            JxLog.debug(PdfStreamEngine.class, "color conversion failed \u2192 neutral grey", e);
            return neutral(alpha);
        }
    }

    private static int neutral(float alpha) { return JxColor.rgba(128, 128, 128, Math.round(alpha * 255)).argb(); }

    /** The average colour of a shading pattern's ramp, or null when the pattern has no ramp to
     *  sample (a tiling pattern, a mesh shading, anything that will not evaluate). */
    private Integer shadingArgb(PDPattern pcs, PDColor color, float alpha) {
        try {
            if (!(pcs.getPattern(color) instanceof PDShadingPattern sp)) return null;   // tiling: a drawing, not a colour
            PDShading sh = sp.getShading();
            if (sh == null) return null;
            int type = sh.getShadingType();
            if (type != 1 && type != 2 && type != 3) return null;                        // mesh: no function to walk
            float[] dom = PdfColors.toArr(sh.getCOSObject().getCOSArray(COSName.DOMAIN));
            float d0 = (dom != null && dom.length >= 2) ? dom[0] : 0f;
            float d1 = (dom != null && dom.length >= 2) ? dom[1] : 1f;
            PDColorSpace cs = sh.getColorSpace();
            final int N = 9;
            long r = 0, g = 0, b = 0;
            int n = 0;
            for (int i = 0; i < N; i++) {
                float[] rgb;
                try { rgb = cs.toRGB(sh.evalFunction(new float[]{ d0 + (d1 - d0) * i / (float) (N - 1) })); }
                catch (Exception skip) { continue; }
                r += JxColor.unit(rgb[0]);
                g += JxColor.unit(rgb[1]);
                b += JxColor.unit(rgb[2]);
                n++;
            }
            if (n == 0) return null;
            return JxColor.rgba((int) (r / n), (int) (g / n), (int) (b / n), JxColor.unit(alpha)).argb();
        } catch (Exception e) {
            JxLog.debug(PdfStreamEngine.class, "shading sample failed \u2192 neutral grey", e);
            return null;
        }
    }

    // ── gradients (axial/radial shadings → first-class OCDGradient) ───────────────
    /** If the current non-stroking colour is an axial/radial shading <i>pattern</i>, build its
     *  gradient (its colour ramp + the pattern→page matrix); else null. */
    private OCDGradient fillGradientOrNull() {
        PDGraphicsState gs = getGraphicsState();
        if (!(gs.getNonStrokingColorSpace() instanceof PDPattern pcs)) return null;
        try {
            PDAbstractPattern pat = pcs.getPattern(gs.getNonStrokingColor());
            if (pat instanceof PDShadingPattern sp) {
                Matrix m = Matrix.concatenate(getInitialMatrix(), sp.getMatrix());   // pattern space → page
                return PdfColors.gradientOf(sp.getShading(), m, (float) gs.getNonStrokeAlphaConstant());
            }
        } catch (Exception e) {
            JxLog.debug(PdfStreamEngine.class, "shading pattern resolve failed", e);
        }
        return null;
    }


}
