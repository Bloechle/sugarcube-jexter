package sugarcube.jexter.write;

import sugarcube.jexter.ocd.io.EpubPackage;
import sugarcube.jexter.core.JxBlend;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.blend.BlendMode;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.shading.PDShading;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.util.Matrix;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBoolean;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSFloat;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitWidthDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination;

import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxCmyk;
import sugarcube.jexter.core.JxLog;
import sugarcube.jexter.core.JxClock;
import sugarcube.jexter.core.JxOrigin;
import sugarcube.jexter.core.JxPath;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxStroke;
import sugarcube.jexter.core.JxTransform;
import sugarcube.jexter.font.JxFont;
import sugarcube.jexter.ocd.analysis.Spacer;
import sugarcube.jexter.ocd.model.OCDClip;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDGlyph;
import sugarcube.jexter.ocd.model.OCDGradient;
import sugarcube.jexter.ocd.model.OCDGroup;
import sugarcube.jexter.ocd.model.OCDImage;
import sugarcube.jexter.ocd.model.OCDMedia;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDOutputIntent;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDPath;
import sugarcube.jexter.ocd.model.OCDEcho;
import sugarcube.jexter.ocd.model.OCDText;

import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Deque;
import java.util.ArrayDeque;

/**
 * Writes an {@link OCDDocument} as a PDF via PDFBox content streams, in one of
 * two text modes:
 *
 * <ul>
 *   <li><b>outline</b> (default) — text is drawn as filled glyph outlines:
 *       pixel-exact, but not selectable/searchable.</li>
 *   <li><b>selectable</b> — each run's font is embedded as a {@link PDType0Font}
 *       (compiled from the OCD glyph outlines by {@link JxFont#toOtf}), and
 *       glyphs are shown with {@code showText} so the text is selectable and
 *       searchable, with a ToUnicode CMap written from the model (what each glyph
 *       reads, two glyphs of one letter included). Each glyph is
 *       placed by its own text matrix (baseline · translate(x,0)), so positions
 *       stay pixel-exact instead of relying on the font's advance widths.
 *       Glyphs that read nothing fall back to an outline fill.</li>
 * </ul>
 *
 * <p>PDF user space is Y-up, the same as OCD page space, so page-space path
 * geometry maps directly with no flip; text/image nodes carry their own
 * transform. Per-node clip and fill/stroke alpha + blend (via ExtGState) are
 * applied inside a q…Q pair so they don't leak.
 */
public final class PdfWriter {

    private final PDDocument pdf;
    private final boolean selectable;
    private final Map<String, PDFont> fonts = new HashMap<>();
    private final Map<String, PdfImages.Placed> images = new HashMap<>();
    private final Map<String, PDImageXObject> masks = new HashMap<>();
    private final Map<OCDGlyph, org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject> glyphForms = new java.util.IdentityHashMap<>();
    private final PdfTags tags;              // null = untagged
    private int pageIndex;

    private PdfWriter(PDDocument pdf, boolean selectable, PdfTags tags) {
        this.pdf = pdf; this.selectable = selectable || tags != null; this.tags = tags;
    }

    /** Uniform projection. {@link ConvertOptions#SELECTABLE} = embed fonts and place real,
     *  copyable text; otherwise a pixel-exact outline facsimile (text not selectable).
     *  {@link ConvertOptions#TAGGED} = a tagged PDF, PDF/UA-1 ({@link PdfTags}): selectable text, every
     *  painted node marked as an element's content or an artifact, the same pixels. */
    public static void write(OCDDocument doc, OutputStream out, ConvertOptions opt) throws IOException {
        try (PDDocument pdf = new PDDocument()) {
            PdfTags tags = opt.get(ConvertOptions.TAGGED) ? new PdfTags(doc) : null;
            PdfWriter w = new PdfWriter(pdf, opt.get(ConvertOptions.SELECTABLE), tags);
            for (OCDPage p : doc.pages()) { sugarcube.jexter.core.JxProgress.checkpoint(); w.page(doc, p); }
            PdfForms.write(pdf, doc, tags != null);   // the model fields → a real, fillable AcroForm
            PdfAnnots.write(pdf, doc);               // the annotation layer: live links, review markup
            outline(pdf, doc);                       // navigable bookmarks: the source's, else the headings
            outputIntent(pdf, doc);                  // what the device colours mean — as the source said
            stamp(pdf, doc);                         // deterministic trailer /ID
            if (tags != null) tags.finish(pdf);      // the tag tree, the parent tree, the PDF/UA catalog entries
            describe(pdf, doc, tags);                // what the model says of the document → the /Info and the XMP
            pdf.save(out);
        }
    }

    private void page(OCDDocument doc, OCDPage p) throws IOException {
        JxRect box = p.effectiveBox();
        // The page box KEEPS its origin. Model coordinates are media-absolute, so a CropBox that does
        // not start at (0,0) — a trimmed page, very common in print-ready books — must be re-stated as
        // a box at that same origin. Building PDRectangle(w, h) instead put the page at (0,0) while the
        // content stayed at media coordinates, shifting every node by the crop origin: measured 28.35 pt
        // on a real 600-page book, a visibly displaced cover, and 1.9% of pixels on the synthetic
        // page_mediabox_cropbox feature. Invisible to every container gate — only a pixel compare
        // against PDFBox sees it.
        PDPage page = new PDPage(new PDRectangle((float) box.minX(), (float) box.minY(),
                                                 (float) box.width(), (float) box.height()));
        if (p.rotation() != 0) page.setRotation(p.rotation());   // content stays in unrotated user space
        if (p.cmykBlending()) {                                   // stated back: the page composites in CMYK
            COSDictionary grp = new COSDictionary();
            grp.setItem(COSName.TYPE, COSName.GROUP);
            grp.setItem(COSName.S, COSName.TRANSPARENCY);
            grp.setItem(COSName.CS, COSName.DEVICECMYK);
            page.getCOSObject().setItem(COSName.GROUP, grp);
        }
        origin(page);
        pdf.addPage(page);
        pageIndex = pdf.getNumberOfPages() - 1;
        try (PDPageContentStream cs = new PDPageContentStream(pdf, page)) {
            cs.setMarkedContentPoint(COSName.getPDFName(JxOrigin.TAG));   // paints nothing: where the page comes from
            paintAll(cs, p.content(), doc, p, tags != null);
        }
    }

    /** The page's own data of origin, beside the mark in its content ({@link JxOrigin}): a page-piece dictionary (PDF 32000 § 14.5). */
    private static void origin(PDPage page) {
        java.util.Calendar at = calendar(JxClock.millis());
        COSDictionary data = new COSDictionary(), pieces = new COSDictionary();
        data.setDate(COSName.LAST_MODIFIED, at);
        data.setString(COSName.getPDFName("Private"), JxOrigin.BY);
        pieces.setItem(COSName.getPDFName(JxOrigin.TAG), data);
        page.getCOSObject().setItem(COSName.getPDFName("PieceInfo"), pieces);
        page.getCOSObject().setDate(COSName.LAST_MODIFIED, at);          // required beside a PieceInfo
    }

    /** Paint {@code nodes} in paint order. When {@code tag}, each maximal run of consecutive nodes with one owner
     *  ({@link PdfTags#owner}) is one marked-content sequence, opened OUTSIDE the first node's {@code q} and closed
     *  after the last one's {@code Q}; a plain group whose leaves have several owners is marked inside. */
    private void paintAll(PDPageContentStream cs, List<OCDNode> nodes, OCDDocument doc, OCDPage page, boolean tag) throws IOException {
        Object open = null;
        for (OCDNode n : OCDNode.inPaintOrder(nodes)) {
            if (!tag) { paint(cs, n, doc, page, false); continue; }
            Object o = tags.owner(n);
            if (o == PdfTags.MIXED) {
                if (open != null) { tags.end(cs); open = null; }
                paint(cs, n, doc, page, true);
                continue;
            }
            if (o != null && o != open) {
                if (open != null) tags.end(cs);
                tags.begin(cs, o, pageIndex);
                open = o;
            }
            if (o != null) n.stream().forEach(tags::note);
            paint(cs, n, doc, page, false);
        }
        if (open != null) tags.end(cs);
    }

    private void paint(PDPageContentStream cs, OCDNode n, OCDDocument doc, OCDPage page, boolean tag) throws IOException {
        // A layer switched off: this writer does not carry layers, and painting it would SHOW what the
        // source hides (the clean PDF of a redaction once revealed a hidden draft layer, in blue).
        if (doc.hides(n)) return;
        cs.saveGraphicsState();
        try {
            if (n.hasClip()) {
                OCDClip c = page.clip(n.clipId());
                // A clip with no geometry must not be written: `W n` with no current path is
                // undefined, and a strict reader rejects the page for it — PDFBox guards against
                // the same shape in its own renderer (PDFBOX-4949, "don't clip if W n only").
                // Measured: six of these on one press cover, and Acrobat refused the page while
                // PDFBox, poppler, MuPDF, Ghostscript and pdf.js all read it without a word.
                if (c != null && c.path() != null && !c.path().isEmpty()) {
                    emitGeom(cs, c.path());
                    if (c.path().isEvenOdd()) cs.clipEvenOdd(); else cs.clip();
                }
            }
            applyState(cs, n);
            switch (n) {
                case OCDPath p   -> paintPath(cs, p);
                // An invisible run (a scan's OCR layer) has no ink to make pixel-exact, so it is always written
                // as real text: the outline mode keeps the page searchable instead of dropping the layer.
                case OCDText t   -> { if (selectable || t.isInvisible()) paintTextEmbedded(cs, t, doc); else paintTextOutline(cs, t, doc); }
                case OCDEcho e   -> paintTextOutline(cs, e.run(), doc);   // shapes, never text: a reader of the PDF would read it twice
                case OCDImage im -> paintImage(cs, im, doc);
                case OCDMedia m  -> { /* media has no PDF re-export representation */ }
                case OCDGroup g  -> {
                    // A read-back group carries its own transform (the importer flattens, the
                    // reader preserves) — push it around the children or every grouped mark
                    // paints unscaled at the origin. q/Q come from the enclosing save/restore.
                    if (g.transform() != null && !g.transform().isIdentity())
                        cs.transform(new org.apache.pdfbox.util.Matrix(g.transform().awt()));
                    if (g.compositesAsOne()) paintGroupForm(cs, g, doc, page);
                    else paintAll(cs, g.children(), doc, page, tag);
                }
                default -> { }
            }
        } finally {
            cs.restoreGraphicsState();
        }
    }

    /**
     * A group whose blend or opacity acts on the whole ({@link OCDGroup#compositesAsOne}) goes back
     * to PDF as what it came from: a transparency-group form XObject, drawn under the ExtGState
     * {@link #applyState} has just set for the group. A group resets blend, alpha and soft mask on
     * entry (PDF 32000 §11.6.6), so the children composite normally among themselves and only their
     * result is blended — written flat in the page's stream instead, every child inherited the
     * group's Multiply.
     *
     * <p>The form is a {@link PDAppearanceStream} only because that is the form XObject PDFBox 3
     * opens a {@link PDPageContentStream} on: the painting helpers all take that type, and the
     * common base is package-private. An appearance stream IS a form XObject — nothing else is set.
     * It is born without resources, and fonts, images and states land there, so they are given.
     */
    private void paintGroupForm(PDPageContentStream cs, OCDGroup g, OCDDocument doc, OCDPage page) throws IOException {
        PDAppearanceStream form = new PDAppearanceStream(pdf);
        form.setResources(new PDResources());
        form.setBBox(groupBBox(g, page));
        COSDictionary grp = new COSDictionary();
        grp.setItem(COSName.TYPE, COSName.GROUP);
        grp.setItem(COSName.S, COSName.TRANSPARENCY);
        form.getCOSObject().setItem(COSName.GROUP, grp);
        try (PDPageContentStream fs = new PDPageContentStream(pdf, form)) {
            paintAll(fs, g.children(), doc, page, false);   // tagged as a whole, by the Do
        }
        cs.drawForm(form);
    }

    /** The form's BBox, in the group's own space: the page box brought back through the group's
     *  transform. A box that crops nothing the page shows — the children carry their own clips. */
    private static PDRectangle groupBBox(OCDGroup g, OCDPage page) {
        JxRect b = page.effectiveBox();
        java.awt.geom.Rectangle2D r = new java.awt.geom.Rectangle2D.Double(b.minX(), b.minY(), b.width(), b.height());
        if (g.transform() != null && !g.transform().isIdentity()) {
            try { r = g.transform().awt().createInverse().createTransformedShape(r).getBounds2D(); }
            catch (java.awt.geom.NoninvertibleTransformException e) { /* degenerate: keep the page box */ }
        }
        return new PDRectangle((float) r.getMinX(), (float) r.getMinY(), (float) r.getWidth(), (float) r.getHeight());
    }

    // ── paths ────────────────────────────────────────────────────────────────
    private void paintPath(PDPageContentStream cs, OCDPath p) throws IOException {
        if (p.geometry() == null) return;
        // A path that paints nothing must not be written at all. Its construction operators with
        // no painting operator leave it as the CURRENT PATH across the Q that follows (the path is
        // not graphics state), so the next `S` in the stream strokes it too: measured on a press
        // ad whose zero-alpha placeholder rectangles came out as orange frames around every star
        // and photo, in the colour and width of the border stroked right after them.
        if (!p.isFilled() && !p.isStroked()) return;
        boolean eo = p.geometry().isEvenOdd();

        // Gradient fill → re-emit a faithful PDF axial/radial shading clipped to the path,
        // then stroke on top if needed. (Solid fills take the plain path below.)
        if (p.hasGradient()) {
            paintGradient(cs, p);
            if (p.isStroked()) {
                strokeColor(cs, p, p.stroke());
                pen(cs, p.pen());
                emitGeom(cs, p.geometry());
                cs.stroke();
            }
            return;
        }
        if (p.isStroked()) {
            strokeColor(cs, p, p.stroke());
            pen(cs, p.pen());
        }
        if (p.isFilled()) fillColor(cs, p, p.fill());

        emitGeom(cs, p.geometry());
        if (p.isFilled() && p.isStroked()) { if (eo) cs.fillAndStrokeEvenOdd(); else cs.fillAndStroke(); }
        else if (p.isFilled())            { if (eo) cs.fillEvenOdd();         else cs.fill(); }
        else if (p.isStroked())           cs.stroke();
    }

    /** Fill a path with a re-emitted PDF axial/radial shading, clipped to the geometry. The
     *  shading is painted in its own space; the gradient→page matrix is applied as CTM so the
     *  ramp lands exactly where it did in the source. */
    private void paintGradient(PDPageContentStream cs, OCDPath p) throws IOException {
        OCDGradient grad = p.fillGradient();
        PDShading shading = buildShading(grad);
        cs.saveGraphicsState();
        int a0 = (grad.colors()[0] >>> 24) & 0xFF;        // shadings carry no per-stop alpha → ca
        if (a0 < 255) {
            PDExtendedGraphicsState egs = new PDExtendedGraphicsState();
            egs.setNonStrokingAlphaConstant(a0 / 255f);
            cs.setGraphicsStateParameters(egs);
        }
        emitGeom(cs, p.geometry());
        if (p.geometry().isEvenOdd()) cs.clipEvenOdd(); else cs.clip();
        // PDFBox's Matrix takes the SIX NUMBERS IN PDF ORDER — the same order JxTransform.toMatrix6
        // writes and JxTransform.fromMatrix6 reads. Going through that one authority is what keeps
        // a rotated or sheared gradient from being transposed here, as it once was.
        cs.transform(matrixOf(grad.transform()));
        cs.shadingFill(shading);
        cs.restoreGraphicsState();
    }

    /** A JxTransform as a PDFBox {@link Matrix}: both hold the six in PDF order, so this is a copy. */
    private static Matrix matrixOf(JxTransform t) {
        return new Matrix((float) t.a(), (float) t.b(), (float) t.c(),
                          (float) t.d(), (float) t.tx(), (float) t.ty());
    }

    /** Build a DeviceRGB axial (type 2) / radial (type 3) shading from an OCDGradient. */
    private static PDShading buildShading(OCDGradient g) throws IOException {
        COSDictionary d = new COSDictionary();
        d.setInt(COSName.SHADING_TYPE, g.isLinear() ? 2 : 3);
        d.setItem(COSName.COLORSPACE, COSName.DEVICERGB);
        d.setItem(COSName.COORDS, floats(g.coords()));
        d.setItem(COSName.DOMAIN, floats(new double[]{0, 1}));
        d.setItem(COSName.FUNCTION, buildFunction(g));
        COSArray ext = new COSArray();
        ext.add(COSBoolean.getBoolean(g.extend0()));
        ext.add(COSBoolean.getBoolean(g.extend1()));
        d.setItem(COSName.EXTEND, ext);
        return PDShading.create(d);
    }

    /** A piecewise-linear stitching function (type 3 over type-2 segments) that reproduces the
     *  gradient's colour stops exactly — the inverse of how the importer sampled them. */
    private static COSDictionary buildFunction(OCDGradient g) {
        float[] off = g.offsets();
        int[]   col = g.colors();
        int n = off.length;
        COSArray funcs = new COSArray(), bounds = new COSArray(), encode = new COSArray();
        for (int i = 0; i < n - 1; i++) {
            COSDictionary seg = new COSDictionary();
            seg.setInt(COSName.FUNCTION_TYPE, 2);
            seg.setItem(COSName.DOMAIN, floats(new double[]{0, 1}));
            seg.setItem(COSName.C0, rgbArr(col[i]));
            seg.setItem(COSName.C1, rgbArr(col[i + 1]));
            seg.setItem(COSName.N, new COSFloat(1f));
            funcs.add(seg);
            encode.add(new COSFloat(0f));
            encode.add(new COSFloat(1f));
        }
        for (int i = 1; i < n - 1; i++) bounds.add(new COSFloat(off[i]));
        COSDictionary d = new COSDictionary();
        d.setInt(COSName.FUNCTION_TYPE, 3);
        d.setItem(COSName.DOMAIN, floats(new double[]{0, 1}));
        d.setItem(COSName.FUNCTIONS, funcs);
        d.setItem(COSName.BOUNDS, bounds);
        d.setItem(COSName.ENCODE, encode);
        return d;
    }

    private static COSArray floats(double[] v) {
        COSArray a = new COSArray();
        for (double x : v) a.add(new COSFloat((float) x));
        return a;
    }

    private static COSArray rgbArr(int argb) {
        COSArray a = new COSArray();
        a.add(new COSFloat(((argb >> 16) & 0xFF) / 255f));
        a.add(new COSFloat(((argb >> 8)  & 0xFF) / 255f));
        a.add(new COSFloat(( argb        & 0xFF) / 255f));
        return a;
    }

    // ── text: filled glyph outlines (pixel-exact, not selectable) ────────────
    private void paintTextOutline(PDPageContentStream cs, OCDText t, OCDDocument doc) throws IOException {
        if (t.isInvisible() || t.glyphs().isEmpty()) return;
        OCDFont font = doc.findFont(t.fontId());
        if (font == null) return;
        boolean doStroke = t.paintsStroke();
        boolean doFill   = t.paintsFill();
        fillColor(cs, t, t.fill());
        double fs = t.fontSize();
        if (doStroke) setGlyphStroke(cs, t, fs);   // line params in em space (glyph outline drawn scaled by fs)
        AffineTransform base = t.transform().awt();
        for (OCDText.Glyph gl : t.glyphs()) {
            OCDGlyph fg = font.glyph(gl.gid());
            if (fg == null || fg.outline() == null || fg.isSpace()) continue;
            AffineTransform at = new AffineTransform(base);
            at.translate(gl.x(), 0);
            at.scale(fs, fs);
            paintGlyph(cs, fg, at, doFill, doStroke);
        }
    }

    /** Paint one glyph's outline under {@code at} by fill / stroke / both. A filled glyph — nearly every one — is
     *  written ONCE, as a form of its outline in em, and drawn by its name wherever it is painted: written out at
     *  every placement, a 62-page booklet's text took 7.4 MB where its source took 0.4. The form's content is the
     *  very path and fill, under the same matrix, and inherits the colour: the same pixels. A stroked glyph is
     *  written out (its pen would have to bound the form). */
    private void paintGlyph(PDPageContentStream cs, OCDGlyph glyph, AffineTransform at, boolean doFill, boolean doStroke) throws IOException {
        cs.saveGraphicsState();
        cs.transform(new Matrix(at));
        if (!doStroke) cs.drawForm(glyphForm(glyph));
        else {
            emitGeom(cs, glyph.outline());
            if (doFill) cs.fillAndStroke(); else cs.stroke();
        }
        cs.restoreGraphicsState();
    }

    /** The filled outline of {@code glyph} as a form in em space, made once per document. */
    private org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject glyphForm(OCDGlyph glyph) throws IOException {
        var form = glyphForms.get(glyph);
        if (form != null) return form;
        // an appearance stream IS a form XObject, and the one form PDFBox opens a PDPageContentStream on
        var ap = new org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream(pdf);
        var b = glyph.outline().bounds();
        ap.setBBox(new PDRectangle((float) Math.floor(b.getMinX()) - 1, (float) Math.floor(b.getMinY()) - 1,
                (float) Math.ceil(b.getWidth()) + 3, (float) Math.ceil(b.getHeight()) + 3));
        try (PDPageContentStream fc = new PDPageContentStream(pdf, ap)) {
            emitGeom(fc, glyph.outline());
            fc.fill();
        }
        glyphForms.put(glyph, ap);
        return ap;
    }

    /** Stroke graphics state for an em-scaled glyph outline: the pen is in text space, the outline in em. */
    private void setGlyphStroke(PDPageContentStream cs, OCDText t, double fs) throws IOException {
        strokeColor(cs, t, t.stroke());
        pen(cs, t.pen().scaled(1 / fs));
    }

    /** Stroke graphics state for {@code showText}: the line width is user space (the text matrix scales the
     *  glyph by font size, not the line width), so the pen goes as it is. */
    private void setTextStroke(PDPageContentStream cs, OCDText t) throws IOException {
        strokeColor(cs, t, t.stroke());
        pen(cs, t.pen());
    }

    /** The pen as PDF graphics state ({@code w J j M d}) — the one place, for paths and runs. */
    private static void pen(PDPageContentStream cs, JxStroke pen) throws IOException {
        cs.setLineWidth((float) Math.max(pen.width(), 0));
        cs.setLineCapStyle(pen.cap().ordinal());
        cs.setLineJoinStyle(pen.join().ordinal());
        if (pen.miterLimit() > 0) cs.setMiterLimit((float) pen.miterLimit());
        if (pen.hasDash()) {
            double[] d = pen.dash();
            float[] f = new float[d.length];
            for (int i = 0; i < d.length; i++) f[i] = (float) d[i];
            cs.setLineDashPattern(f, (float) pen.dashPhase());
        }
    }

    // ── text: faithful VISIBLE real text via the embedded font ───────────────
    // The OTF cmap now maps codepoint→gid correctly, so we render each glyph by
    // the codepoint that maps to its gid (reverse of the font cmap — reliable,
    // unlike the source ToUnicode), giving real selectable text with exact
    // shapes. Glyphs absent from the cmap fall back to an exact outline fill.
    // An INVISIBLE run is shown in mode 3 (NEITHER): searchable and selectable, no ink — and a glyph the
    // face cannot encode is skipped, never filled as an outline.
    private void paintTextEmbedded(PDPageContentStream cs, OCDText t, OCDDocument doc) throws IOException {
        if (t.glyphs().isEmpty()) return;
        boolean invisible = t.isInvisible();
        OCDFont font = doc.findFont(t.fontId());
        if (font == null) return;
        PDFont pdFont = fonts.computeIfAbsent(t.fontId(), k -> loadFont(font));
        if (pdFont == null) { if (!invisible) paintTextOutline(cs, t, doc); return; }
        Map<Integer, Integer> rev = font.reverseCmap();   // gid → encodable codepoint (cached)
        Map<Integer, Integer> draw = font.drawCodepoints();   // + a ligature's presentation form, a letter's alternate

        int fill = t.fill();
        double fs = t.fontSize();
        boolean doStroke = t.paintsStroke();
        boolean doFill   = t.paintsFill();
        RenderingMode rm = invisible ? RenderingMode.NEITHER
                : !doStroke ? RenderingMode.FILL
                : (doFill ? RenderingMode.FILL_STROKE : RenderingMode.STROKE);
        AffineTransform base = t.transform().awt();
        boolean inText = false;
        for (OCDText.Glyph gl : t.glyphs()) {
            // A glyph the cmap does not name — a ligature (« ffi » in one glyph), a letter's second glyph — is shown by
            // the codepoint the compiled font draws it with (OCDFont.drawCodepoints): its presentation form, its
            // letter, or a Private Use codepoint when its letter is taken (two glyphs that read « b »); the font's
            // ToUnicode says what each glyph reads (toUnicode), so the text reads either way. Before, a Private Use
            // glyph was filled as an outline and the tagged PDF's text lost the letter. A glyph that reads nothing
            // stays an outline.
            Integer cp = rev.get(gl.gid());
            if (cp == null && reads(font.glyph(gl.gid()))) cp = draw.get(gl.gid());
            // A Spacer sentinel is in no font (gid -1), so the reverse cmap cannot answer for it: name the
            // space here or the text layer loses every word break the geometry re-derived. Only when the face
            // maps U+0020 itself. That guard is not only defensive — showing a space a face cannot encode
            // leaves PDFBox subsetting a font whose every shown glyph is .notdef and PDDocument.save throws
            // "The font has no glyphs" — it is also the better answer: forcing an inkless U+0020 into every
            // compiled face was measured on the newspaper and traded 8 welds for 85 over-splits, because a
            // face that never painted a space is exactly where the geometry's word breaks are least reliable.
            if (cp == null && gl.gid() == Spacer.SENTINEL && font.gidOf(0x20) != null) cp = 0x20;
            String s = (cp != null && cp >= 0x20) ? new String(Character.toChars(cp)) : null;
            boolean shown = false;
            if (s != null) {
                try {
                    if (!inText) {
                        if (doStroke) setTextStroke(cs, t);   // line params before BT; showText stroke width is user-space (not /fs)
                        cs.beginText(); cs.setRenderingMode(rm); cs.setFont(pdFont, (float) fs); fillColor(cs, t, t.fill()); inText = true;
                    }
                    AffineTransform at = new AffineTransform(base);
                    at.translate(gl.x(), 0);
                    cs.setTextMatrix(new Matrix(at));
                    cs.showText(s);
                    shown = true;
                } catch (RuntimeException ignore) { /* not encodable → outline below */ }
            }
            if (!shown && !invisible) {
                if (inText) { cs.endText(); inText = false; }
                OCDGlyph fg = font.glyph(gl.gid());
                if (fg != null && fg.outline() != null && !fg.isSpace()) {
                    fillColor(cs, t, t.fill());
                    if (doStroke) setGlyphStroke(cs, t, fs);   // fallback outline is em-scaled
                    AffineTransform at = new AffineTransform(base);
                    at.translate(gl.x(), 0);
                    at.scale(fs, fs);
                    paintGlyph(cs, fg, at, doFill, doStroke);
                }
            }
        }
        if (inText) cs.endText();
    }

    private static boolean reads(OCDGlyph g) { return g != null && g.unicode() != null && !g.unicode().isEmpty(); }

    /** The compiled face, embedded whole — the model's font is already the document's subset — with a ToUnicode
     *  that says what each glyph READS: the model's text for it, not the codepoint it is shown by (PDFBox's own
     *  ToUnicode maps a code back through the cmap, one glyph a character, so the second glyph of a letter, shown
     *  by a Private Use codepoint, read nothing). */
    private PDFont loadFont(OCDFont font) {
        try {
            byte[] otf = JxFont.toOtf(font);
            if (otf == null || otf.length == 0) return null;
            PDType0Font pd = PDType0Font.load(pdf, new ByteArrayInputStream(otf), false);
            toUnicode(pd, font);
            return pd;
        } catch (Exception e) {
            JxLog.debug(PdfWriter.class, "font embed failed \u2192 outline fallback: " + font.name(), e);
            return null;   // fall back to outline rendering
        }
    }

    /** Replace {@code pd}'s ToUnicode with what each of {@code font}'s glyphs reads, by the code it is shown with. */
    private void toUnicode(PDType0Font pd, OCDFont font) throws IOException {
        Map<Integer, Integer> draw = font.drawCodepoints();
        java.util.TreeMap<Integer, String> reads = new java.util.TreeMap<>();
        for (OCDGlyph g : font.glyphs().values()) {
            Integer cp = draw.get(g.gid());
            if (cp == null || !reads(g)) continue;
            byte[] code;
            try { code = pd.encode(new String(Character.toChars(cp))); } catch (IllegalArgumentException notEncoded) { continue; }
            if (code.length == 2) reads.putIfAbsent((code[0] & 0xFF) << 8 | code[1] & 0xFF, g.unicode());
        }
        StringBuilder c = new StringBuilder("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n"
                + "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n"
                + "/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n");
        var entries = new java.util.ArrayList<>(reads.entrySet());
        for (int i = 0; i < entries.size(); i += 100) {
            var block = entries.subList(i, Math.min(entries.size(), i + 100));
            c.append(block.size()).append(" beginbfchar\n");
            for (var e : block) {
                c.append(String.format("<%04X> <", e.getKey()));
                for (char ch : e.getValue().toCharArray()) c.append(String.format("%04X", (int) ch));
                c.append(">\n");
            }
            c.append("endbfchar\n");
        }
        c.append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n");
        var stream = pdf.getDocument().createCOSStream();
        try (var out = stream.createOutputStream(org.apache.pdfbox.cos.COSName.FLATE_DECODE)) {
            out.write(c.toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }
        pd.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.TO_UNICODE, stream);
    }

    // ── images ────────────────────────────────────────────────────────────────
    private void paintImage(PDPageContentStream cs, OCDImage im, OCDDocument doc) throws IOException {
        String ref = im.resourceRef();
        if (ref == null) return;
        String held = im.hasMask() ? ref + " " + im.maskRef() : ref;
        PdfImages.Placed img = images.get(held);
        if (img == null) {
            byte[] bytes = doc.image(ref);
            if (bytes == null) return;
            img = PdfImages.create(pdf, bytes, ref);
            byte[] mask = im.hasMask() ? doc.image(im.maskRef()) : null;
            if (mask != null) {
                PDImageXObject m = masks.get(im.maskRef());
                if (m == null) masks.put(im.maskRef(), m = PdfImages.mask(pdf, mask, im.maskRef()));
                if (m != null) img.image().getCOSObject().setItem(COSName.SMASK, m.getCOSObject());
            }
            images.put(held, img);
        }
        if (img.ink() != 0) cs.setNonStrokingColor(r(img.ink()), g(img.ink()), b(img.ink()));
        cs.drawImage(img.image(), new Matrix(im.transform().awt()));   // unit square → page
    }

    /** The document's output intent, stated back verbatim (see {@link OCDOutputIntent}). Without it every
     *  {@code k} this writer emits is read through the reader's DEFAULT CMYK profile instead of the one
     *  the source was prepared for — the same colour, shown differently. */
    private static void outputIntent(PDDocument pdf, OCDDocument doc) throws IOException {
        OCDOutputIntent oi = doc.outputIntent();
        if (oi == null) return;
        COSDictionary d = new COSDictionary();
        d.setItem(COSName.TYPE, COSName.getPDFName("OutputIntent"));
        d.setItem(COSName.S, COSName.getPDFName(oi.subtype()));
        d.setString(COSName.getPDFName("OutputConditionIdentifier"), oi.conditionId() == null ? "" : oi.conditionId());
        if (oi.condition() != null) d.setString(COSName.getPDFName("OutputCondition"), oi.condition());
        if (oi.info() != null)      d.setString(COSName.INFO, oi.info());
        if (oi.registry() != null)  d.setString(COSName.getPDFName("RegistryName"), oi.registry());
        if (oi.profile() != null) {
            org.apache.pdfbox.cos.COSStream st = pdf.getDocument().createCOSStream();
            try (OutputStream o = st.createOutputStream(COSName.FLATE_DECODE)) { o.write(oi.profile()); }
            st.setInt(COSName.N, oi.components());
            d.setItem(COSName.DEST_OUTPUT_PROFILE, st);
        }
        COSArray list = new COSArray();
        list.add(d);
        pdf.getDocumentCatalog().getCOSObject().setItem(COSName.OUTPUT_INTENTS, list);
    }

    // ── colour: the source CMYK when it still stands, else the model's sRGB ──────────
    /** The fill colour as the source stated it — {@code k} when the node carries a CMYK that still
     *  matches its argb ({@link JxCmyk#stands}), else {@code rg}. A reader then shows the CMYK through
     *  its own profile, exactly as it shows the original. */
    private static void fillColor(PDPageContentStream cs, OCDNode n, int argb) throws IOException {
        JxCmyk k = n.fillCmyk();
        if (k != null && k.stands(argb)) cs.setNonStrokingColor(k.c(), k.m(), k.y(), k.k());
        else cs.setNonStrokingColor(r(argb), g(argb), b(argb));
    }

    private static void strokeColor(PDPageContentStream cs, OCDNode n, int argb) throws IOException {
        JxCmyk k = n.strokeCmyk();
        if (k != null && k.stands(argb)) cs.setStrokingColor(k.c(), k.m(), k.y(), k.k());
        else cs.setStrokingColor(r(argb), g(argb), b(argb));
    }

    // ── per-node alpha (fill/stroke) + blend via ExtGState ───────────────────
    private void applyState(PDPageContentStream cs, OCDNode n) throws IOException {
        if (n instanceof OCDEcho e) n = e.run();
        float na = n.alpha();
        float fillA = na, strokeA = na;
        if (n instanceof OCDPath p) {
            if (p.isFilled())  fillA   = na * a(p.fill());
            if (p.isStroked()) strokeA = na * a(p.stroke());
        } else if (n instanceof OCDText t) {
            fillA = na * a(t.fill());
            if (t.hasStrokePaint()) strokeA = na * a(t.stroke());
        }
        String blend = n.blend();
        JxBlend mode = JxBlend.of(blend);
        BlendMode bm = mode == JxBlend.NORMAL ? null : BlendMode.getInstance(COSName.getPDFName(mode.pdf));
        if (fillA < 1f || strokeA < 1f || bm != null) {
            PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
            gs.setNonStrokingAlphaConstant(fillA);
            gs.setStrokingAlphaConstant(strokeA);
            if (bm != null) gs.setBlendMode(bm);
            cs.setGraphicsStateParameters(gs);
        }
    }

    // ── geometry emission (quad → cubic for TrueType glyph outlines) ─────────
    private static void emitGeom(PDPageContentStream cs, JxPath path) throws IOException {
        double[] c = new double[6];
        double cx = 0, cy = 0, sx = 0, sy = 0;
        for (PathIterator it = path.getPathIterator(null); !it.isDone(); it.next()) {
            switch (it.currentSegment(c)) {
                case PathIterator.SEG_MOVETO -> { cs.moveTo((float) c[0], (float) c[1]); cx = sx = c[0]; cy = sy = c[1]; }
                case PathIterator.SEG_LINETO -> { cs.lineTo((float) c[0], (float) c[1]); cx = c[0]; cy = c[1]; }
                case PathIterator.SEG_QUADTO -> {
                    double q1x = cx + 2.0 / 3 * (c[0] - cx), q1y = cy + 2.0 / 3 * (c[1] - cy);
                    double q2x = c[2] + 2.0 / 3 * (c[0] - c[2]), q2y = c[3] + 2.0 / 3 * (c[1] - c[3]);
                    cs.curveTo((float) q1x, (float) q1y, (float) q2x, (float) q2y, (float) c[2], (float) c[3]);
                    cx = c[2]; cy = c[3];
                }
                case PathIterator.SEG_CUBICTO -> {
                    cs.curveTo((float) c[0], (float) c[1], (float) c[2], (float) c[3], (float) c[4], (float) c[5]);
                    cx = c[4]; cy = c[5];
                }
                case PathIterator.SEG_CLOSE -> { cs.closePath(); cx = sx; cy = sy; }
                default -> { }
            }
        }
    }

    private static float r(int argb) { return ((argb >> 16) & 0xff) / 255f; }
    private static float g(int argb) { return ((argb >> 8) & 0xff) / 255f; }
    private static float b(int argb) { return (argb & 0xff) / 255f; }
    private static float a(int argb) { return ((argb >>> 24) & 0xff) / 255f; }

    // ── bookmarks: the document's contents → a navigable PDF outline ──────────────────────────────
    /** The document outline (bookmarks): {@link EpubPackage#contents} — the source's own bookmarks as written,
     *  else the default structure's headings — nested by level, each to its page (and to its top where the
     *  source named one). The same contents as the fixed-layout EPUB's nav. Independent of the text mode. */
    private static void outline(PDDocument pdf, OCDDocument doc) {
        var contents = EpubPackage.contents(doc);
        if (contents.isEmpty()) return;
        int pages = pdf.getNumberOfPages();
        PDDocumentOutline outline = new PDDocumentOutline();
        Deque<Lvl> stack = new ArrayDeque<>();
        for (var e : contents) {
            PDOutlineItem item = new PDOutlineItem();
            item.setTitle(e.title());
            if (e.page() < pages) {
                if (Double.isNaN(e.y())) {
                    PDPageFitWidthDestination d = new PDPageFitWidthDestination();
                    d.setPage(pdf.getPage(e.page()));
                    item.setDestination(d);
                } else {
                    PDPageXYZDestination d = new PDPageXYZDestination();
                    d.setPage(pdf.getPage(e.page()));
                    d.setTop((int) Math.round(e.y()));
                    item.setDestination(d);
                }
            }
            while (!stack.isEmpty() && stack.peek().level() >= e.level()) stack.pop();
            if (stack.isEmpty()) outline.addLast(item); else stack.peek().node().addLast(item);
            stack.push(new Lvl(e.level(), item));
        }
        outline.openNode();
        pdf.getDocumentCatalog().setDocumentOutline(outline);
    }
    private record Lvl(int level, PDOutlineItem node) {}

    /** The document's own description, in its {@code /Info} and in the same words in its XMP ({@link PdfXmp}): what the source
     *  said, or what the caller set over it ({@code ConvertOptions} METADATA). The document stays the source's — its creator
     *  and its creation date are kept; this engine is the producer of the file, at the date of its modification. */
    private static void describe(PDDocument pdf, OCDDocument doc, PdfTags tags) throws IOException {
        var m = doc.meta();
        var info = pdf.getDocumentInformation();
        String title = tags != null ? tags.title() : m.title();
        info.setProducer(JxOrigin.NAME);
        info.setCreator(PdfXmp.creator(m));
        java.time.Instant made = JxClock.instant(m.created());
        info.setCreationDate(calendar(made == null ? JxClock.millis() : made.toEpochMilli()));
        info.setModificationDate(calendar(JxClock.millis()));
        if (!title.isBlank())        info.setTitle(title);
        if (!m.authors().isEmpty())  info.setAuthor(String.join("; ", m.authors()));
        if (!m.subject().isBlank())  info.setSubject(m.subject());
        if (!m.keywords().isEmpty()) info.setKeywords(String.join(", ", m.keywords()));
        var xmp = new org.apache.pdfbox.pdmodel.common.PDMetadata(pdf);
        xmp.importXMPMetadata(PdfXmp.of(doc, title, tags != null ? tags.language() : m.language(), tags != null)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        pdf.getDocumentCatalog().setMetadata(xmp);
    }

    private static java.util.Calendar calendar(long millis) {
        java.util.Calendar cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        cal.setTimeInMillis(millis);
        return cal;
    }

    /** Deterministic document identity: a trailer {@code /ID} derived from the model id — the same model saved twice is byte-identical
     *  (PDFBox would otherwise hash the wall clock into the {@code /ID}). */
    private static void stamp(PDDocument pdf, OCDDocument doc) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("MD5")
                    .digest(("jexter:" + doc.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var id = new org.apache.pdfbox.cos.COSArray();
            id.add(new org.apache.pdfbox.cos.COSString(h));
            id.add(new org.apache.pdfbox.cos.COSString(h));
            pdf.getDocument().getTrailer().setItem(org.apache.pdfbox.cos.COSName.ID, id);
        } catch (java.security.NoSuchAlgorithmException ignore) {}   // MD5 is mandatory in every JRE
    }
}
