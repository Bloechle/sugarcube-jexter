package sugarcube.jexter.pdfimport;

import org.apache.pdfbox.contentstream.PDFGraphicsStreamEngine;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFontDescriptor;
import org.apache.pdfbox.pdmodel.font.PDType3CharProc;
import org.apache.pdfbox.pdmodel.font.PDType3Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImage;

import java.awt.geom.AffineTransform;
import java.awt.geom.GeneralPath;
import java.awt.geom.Point2D;
import java.io.IOException;

/**
 * The outline of a Type 3 glyph, when its little content stream is one: it states {@code d1} (a shape, painted in
 * the text's own colour) and only fills paths. That is what Chrome's « Print to PDF » writes for every web font it
 * may not embed: taken as anonymous paths, a whole document was a book without one word. Such a glyph is captured like any
 * font's ({@link FontExtractor}); a glyph that draws otherwise — its own colours, a stroke, a bitmap, another font's
 * text — has no outline here and is painted by its stream.
 *
 * <p>A Type 3 font states its own units: {@link #frame} brings its text space to 1 unit an em, so that a run's size and its
 * metrics read as any font's. The font matrix has set the glyphs upright by then (Skia writes them upside down).
 */
final class Type3Glyphs extends PDFGraphicsStreamEngine {

    private final GeneralPath ink = new GeneralPath(), path = new GeneralPath();
    private boolean plain = true;

    private Type3Glyphs(PDPage page) { super(page); }

    /** The glyph's outline in {@link #frame}'s units; {@code null} when its stream is not a plain outline. */
    static GeneralPath outline(PDType3Font font, int code, PDPage page) {
        try {
            PDType3CharProc proc = font.getCharProc(code);
            if (proc == null || proc.getGlyphBBox() == null) return null;      // no box: d0, a glyph of its own colours
            Type3Glyphs g = new Type3Glyphs(page);
            g.processChildStream(proc, page);
            if (!g.plain) return null;
            g.ink.transform(frame(font).createInverse());
            return g.ink;
        } catch (Exception e) {
            return null;                                                         // painted by its stream, whatever it holds
        }
    }

    /** The glyphs' frame, 1 unit to the em → the font's text space. */
    static AffineTransform frame(PDType3Font font) {
        AffineTransform m = font.getFontMatrix().createAffineTransform();
        COSArray box = font.getCOSObject().getCOSArray(COSName.FONT_BBOX);        // read here: PDFBox puts it upright
        double h = box == null || box.size() < 4 ? 0 : Math.abs((number(box, 3) - number(box, 1)) * m.getScaleY());
        double em = h == 0 || h > 0.3 && h < 3 ? 1 : h / 1.2;                    // a box 1.2 em high is a text face's
        return AffineTransform.getScaleInstance(em, em);
    }

    private static double number(COSArray a, int i) { return a.getObject(i) instanceof COSNumber n ? n.floatValue() : 0; }

    /** The font's name: its own, its descriptor's, or what it is. */
    static String name(PDType3Font font) {
        PDFontDescriptor d = font.getFontDescriptor();
        String n = d != null ? d.getFontName() : null;
        return n != null && !n.isBlank() ? n : font.getName() != null && !font.getName().isBlank() ? font.getName() : "Type3";
    }

    @Override public void fillPath(int rule) { if (!inked(rule)) plain = false; path.reset(); }
    /** The path into the ink: one winding rule for the whole glyph. */
    private boolean inked(int rule) {
        if (ink.getCurrentPoint() != null && ink.getWindingRule() != rule) return false;
        ink.setWindingRule(rule);
        ink.append(path, false);
        return true;
    }
    @Override public void appendRectangle(Point2D a, Point2D b, Point2D c, Point2D d) {
        path.moveTo(a.getX(), a.getY()); path.lineTo(b.getX(), b.getY()); path.lineTo(c.getX(), c.getY()); path.lineTo(d.getX(), d.getY()); path.closePath();
    }
    @Override public void moveTo(float x, float y) { path.moveTo(x, y); }
    @Override public void lineTo(float x, float y) { if (started(x, y)) path.lineTo(x, y); }
    @Override public void curveTo(float a, float b, float c, float d, float x, float y) { if (started(x, y)) path.curveTo(a, b, c, d, x, y); }
    private boolean started(float x, float y) { if (path.getCurrentPoint() == null) { path.moveTo(x, y); return false; } return true; }
    @Override public Point2D getCurrentPoint() { return path.getCurrentPoint(); }
    @Override public void closePath() { if (path.getCurrentPoint() != null) path.closePath(); }
    @Override public void endPath() { path.reset(); }
    @Override public void clip(int rule) { plain = false; }
    @Override public void strokePath() { plain = false; path.reset(); }
    @Override public void fillAndStrokePath(int rule) { plain = false; path.reset(); }
    @Override public void drawImage(PDImage image) { plain = false; }
    @Override public void shadingFill(COSName shading) { plain = false; }
    @Override public void showTextString(byte[] string) throws IOException { plain = false; }
    @Override public void showTextStrings(COSArray array) throws IOException { plain = false; }
}
