package sugarcube.jexter.redact;

import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxColor;
import sugarcube.jexter.core.JxPath;
import sugarcube.jexter.core.JxJson;
import sugarcube.jexter.core.JxPoint;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxStringer;
import sugarcube.jexter.ocd.model.OCDAnnotation;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDImage;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDPath;
import sugarcube.jexter.ocd.model.OCDText;

import java.awt.geom.Area;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Is this document <em>actually</em> redacted? A pure geometric query on the OCD model — no rendering, no
 * OCR, no pixel darkness: every content-bearing node is there, in paint order.
 *
 * <p>The failure this catches is the classic one: a black (or white) rectangle drawn <b>over</b> the text
 * instead of the text being removed. On screen the two are identical; in the file the glyphs are still
 * selectable, searchable, copyable. In the model it is an opaque, box-shaped {@link OCDPath} (filled, or drawn with a
 * pen as thick as the line) painted <em>after</em> ({@code z} above) a node it covers, or an annotation that hides what it
 * lies on: a filled shape or text box, thick ink or line, a black highlight, a stamp drawn on a plate. Paint order is the whole test: a background drawn
 * before the text (a table cell, a highlight) is legitimate; the same box drawn after it hides something.
 *
 * <p>Three kinds of finding, each carrying its proof:
 * <ul>
 *   <li>{@link Kind#TEXT_UNDER_BOX} — glyphs under an opaque box; the finding carries the hidden text
 *       verbatim. Invisible OCR text (render mode 3) counts: a scan "redacted" with a box keeps its
 *       recognised text layer underneath.</li>
 *   <li>{@link Kind#IMAGE_UNDER_BOX} — an image partly or wholly covered by an opaque box; the pixels under
 *       the box are still in the image bytes. A scanned page redacted with a rectangle is this.</li>
 *   <li>{@link Kind#PENDING_REDACT} — a {@code /Redact} annotation that was marked but never applied; what it
 *       points at is untouched.</li>
 * </ul>
 *
 * <p>Out of scope, on purpose: metadata, bookmarks and form-field values that may quote redacted text. The audit does not know
 * the words that were removed; {@link Redactor#apply} does, and takes away the metadata and the bookmarks that quote them.
 * The report is the one shape shared with {@link Redactor}: its findings are the zones of a repair.
 */
public final class RedactionAudit {

    private RedactionAudit() {}

    /** What was found under, or instead of, a redaction — or, for {@link #MATCH}, text a search asked to redact
     *  ({@link Redactor#match}): the same shape carries findings and zone requests. */
    public enum Kind {
        /** Text painted BEFORE an opaque cover that sits over it — the classic: a bar was drawn, nothing removed. */
        TEXT_UNDER_BOX,
        /** An image in the same position. */
        IMAGE_UNDER_BOX,
        /** Text painted in the colour of the opaque thing DIRECTLY UNDER IT — a word processor's black
         *  highlighter. Geometrically nothing is hidden: the glyphs are on top. They are simply the same
         *  colour as their background, so the page shows a smear and the text layer is untouched, which is
         *  the most common failure of all and the one a purely "what is underneath" rule never sees. */
        INVISIBLE_TEXT,
        PENDING_REDACT, MATCH }

    /**
     * One leak. {@code page} is 1-based; {@code box} the id of the covering path (empty for an annotation, which has none); {@code rect} its bounds in page space; {@code color} its fill as {@code #rrggbb}; {@code node}
     * the id of the covered node; {@code text} the hidden text, or the covered fraction of an image.
     */
    public record Finding(int page, Kind kind, String box, JxRect rect, String color, String node, String text) {

        String line() {
            String proof = kind == Kind.IMAGE_UNDER_BOX ? "covered=" + text : '"' + text + '"';
            return "p" + page + " " + kind + " " + box + " " + color + " " + node + " " + proof;
        }
    }

    /** The whole answer: no findings means no box hides anything that survives. */
    public record Report(int pages, List<Finding> findings) {

        public boolean clean() { return findings.isEmpty(); }

        /** One line per finding, then the verdict — the CLI read-out. */
        public String toText() {
            StringBuilder sb = new StringBuilder();
            for (Finding f : findings) sb.append(f.line()).append('\n');
            return sb.append(clean() ? "CLEAN: nothing recoverable under any box"
                    : findings.size() + " recoverable item(s) over " + pages + " page(s)").toString();
        }

        public String toJson() {
            JxStringer js = new JxStringer().obj().num("pages", pages).bool("clean", clean()).arr("findings");
            for (Finding f : findings) {
                js.obj().num("page", f.page()).str("kind", f.kind().name().toLowerCase(Locale.US)).str("box", f.box());
                js.arr("rect").num(cent(f.rect().x())).num(cent(f.rect().y())).num(cent(f.rect().width())).num(cent(f.rect().height())).end();
                js.str("color", f.color()).str("node", f.node()).str("text", f.text()).end();
            }
            return js.end().end().toString();
        }

        /** The inverse of {@link #toJson}: a report, or a bare findings array, back into the shape. */
        public static Report fromJson(String json) {
            Object root = JxJson.parse(json);
            List<Object> items = root instanceof Map<?, ?> m ? JxJson.arr(JxJson.asObj(m), "findings") : JxJson.asArr(root);
            List<Finding> out = new ArrayList<>();
            for (Object o : items) {
                Map<String, Object> f = JxJson.asObj(o);
                List<Object> r = JxJson.arr(f, "rect");
                out.add(new Finding((int) JxJson.lng(f, "page"), kindOf(JxJson.str(f, "kind")),
                        nz(JxJson.str(f, "box")),
                        new JxRect(num(r.get(0)), num(r.get(1)), num(r.get(2)), num(r.get(3))),
                        nz(JxJson.str(f, "color")), nz(JxJson.str(f, "node")), nz(JxJson.str(f, "text"))));
            }
            return new Report(0, out);
        }

        /** A client's own zone kinds ({@code zone}, {@code block}, {@code page}…) are requests, like a match. */
        private static Kind kindOf(String s) {
            try { return s == null ? Kind.MATCH : Kind.valueOf(s.toUpperCase(Locale.US)); } catch (IllegalArgumentException e) { return Kind.MATCH; }
        }
        private static String nz(String s)  { return s == null ? "" : s; }
        private static double num(Object o) { return ((Number) o).doubleValue(); }

        /** A page coordinate to the hundredth of a point (1/7200 inch): a reader of the report sees 681.42, not 681.4199. */
        private static double cent(double v) { return Math.round(v * 100) / 100.0; }
    }

    // ── thresholds ─────────────────────────────────────────────────────────────
    private static final double OPAQUE   = 0.9;   // fill alpha × node alpha at or above this hides what is under
    private static final int    INK      = 12;    // per channel: same ink to the eye, different numbers in the file
    private static final int    DARK     = 64;    // per channel: ink that a highlighter of this colour hides
    private static final double MIN_SIDE = 2.0;   // page units: rules and underlines are not boxes
    private static final double MIN_PEN  = 6.0;   // page units: a thinner line over a picture is drawing

    // ── the query ───────────────────────────────────────────────────────────────

    /** Audit every page. */
    public static Report audit(OCDDocument doc) {
        List<Finding> out = new ArrayList<>();
        int no = 0;
        for (OCDPage page : doc.pages()) auditPage(page, ++no, out);
        return new Report(no, out);
    }

    /** A thing that hides what is painted before it: an opaque filled path, or an opaque image. A cover is
     *  not a shape — it is a RECTANGLE OF INK AT A DEPTH — so the rule states exactly that, and a producer
     *  who reaches for an image instead of a rectangle makes no difference to the verdict. An image's own
     *  fill colour is unknown without decoding it, which this audit will not do; it reports none. {@code pen} is the
     *  width of a stroke, 0 for anything else: it hides the letters it runs over, when it is as thick as they are. */
    private record Cover(String id, JxRect rect, float z, String color, int fill, boolean hasFill, Area ink, double pen) {

        static Cover filled(String id, float z, int argb, Area ink, double pen) {
            return new Cover(id, JxRect.of(ink.getBounds2D()), z, new JxColor(argb).css(), argb, true, ink, pen);
        }

        /** The glyphs of {@code t} it hides or underlies, as text; empty when none is. */
        String covers(OCDText t) {
            if (pen == 0) return covered(t, rect);
            JxPoint base = t.transform().apply(0, 0), top = t.transform().apply(0, t.fontSize());
            if (pen < Math.hypot(top.x() - base.x(), top.y() - base.y()) / 2) return "";         // a line through a word strikes it
            StringBuilder sb = new StringBuilder();
            for (OCDText.Glyph g : t.glyphs()) {
                JxPoint p = body(t, g);
                if (ink.contains(p.x(), p.y()) && g.unicode() != null) sb.append(g.unicode());
            }
            return sb.toString().strip();
        }

        /** Whether the text {@code t} above {@code below} is read against THIS shape: it is painted between the two, in
         *  another ink, under every glyph of {@code t} that {@code below} lies under. A white figure on a blue disc on
         *  a white panel is plain to see, and was reported as white on white. */
        boolean shows(OCDText t, Cover below) {
            if (!hasFill || z <= below.z || z >= t.z() || sameInk(t.fill(), fill)) return false;
            for (OCDText.Glyph g : t.glyphs()) {
                JxPoint p = body(t, g);
                if (below.rect.contains(p) && !ink.contains(p.x(), p.y())) return false;
            }
            return true;
        }
    }

    private static void auditPage(OCDPage page, int no, List<Finding> out) {
        List<Cover> covers = new ArrayList<>();
        page.paths().forEach(p -> {
            JxPath stroke;
            if (isOpaqueBox(p)) covers.add(new Cover(p.id(), p.bounds(), p.z(), new JxColor(p.fill()).css(), p.fill(), true,
                    p.geometry().area().createTransformedArea(p.transform().awt()), 0));
            else if ((stroke = thickStroke(p)) != null)
                covers.add(Cover.filled(p.id(), p.z(), p.stroke(), stroke.area(), p.pen().width() * p.transform().scaleX()));
        });
        page.images().filter(RedactionAudit::isOpaqueCover)
            .forEach(i -> covers.add(new Cover(i.id(), i.bounds(), i.z(), "", 0, false, null, 0)));
        for (OCDAnnotation a : page.annotations())                              // painted above the page, whatever its order
            for (JxRect r : hidden(a))
                covers.add(Cover.filled("", Float.MAX_VALUE, (a.color() == null ? JxColor.ofHex("#000000") : a.color()).argb(),
                        new Area(new java.awt.geom.Rectangle2D.Double(r.x(), r.y(), r.width(), r.height())), 0));

        if (!covers.isEmpty()) {
            List<OCDText>  texts  = page.texts().toList();
            List<OCDImage> images = page.images().toList();
            for (Cover box : covers) {
                JxRect r = box.rect();
                for (OCDText t : texts) {
                    String covered = box.covers(t);
                    if (covered.isEmpty()) continue;
                    if (t.z() < box.z()) {
                        out.add(new Finding(no, Kind.TEXT_UNDER_BOX, box.id(), r, box.color(), t.id(), covered));
                    } else if (box.hasFill() && sameInk(t.fill(), box.fill()) && covers.stream().noneMatch(o -> o.shows(t, box))) {
                        // The glyphs are ABOVE the cover and the same colour as it. Nothing is under
                        // anything; the text is merely unreadable, and fully selectable.
                        out.add(new Finding(no, Kind.INVISIBLE_TEXT, box.id(), r, box.color(), t.id(), covered));
                    }
                }
                for (OCDImage im : images) {
                    // An image cover reports the TEXT it hides and nothing else. An image stacked on an
                    // image is page furniture — a shadow under a gradient, artwork in layers — and a
                    // document of rounded boxes is built of dozens of them: six false findings on an
                    // ordinary form, measured. A filled RECTANGLE over an image is a redaction gesture;
                    // one picture over another is not.
                    if (!box.hasFill() || box.pen() > 0 && box.pen() < MIN_PEN || im.id().equals(box.id()) || im.z() >= box.z()) continue;
                    JxRect ib = im.bounds(), x = ib.intersection(r);
                    if (x.isEmpty()) continue;
                    String frac = String.format(Locale.US, "%.2f", (x.width() * x.height()) / (ib.width() * ib.height()));
                    out.add(new Finding(no, Kind.IMAGE_UNDER_BOX, box.id(), r, box.color(), im.id(), frac));
                }
            }
        }
        for (OCDAnnotation a : page.annotations())
            if (a.type() == OCDAnnotation.Markup.REDACT)
                out.add(new Finding(no, Kind.PENDING_REDACT, "", a.rect() == null ? JxRect.EMPTY : a.rect(),
                        a.color() == null ? "" : a.color().css(), "", a.contents()));
    }

    /** An image with no transparency, big enough to hide something: the same cover a filled rectangle is.
     *  A producer that blacks out a passage with a pasted rectangle of pixels has made exactly the mistake
     *  {@link #isOpaqueBox} was written for, and an audit that only knows about paths says the page is clean. */
    public static boolean isOpaqueCover(OCDImage im) {
        if (im.alpha() < OPAQUE) return false;
        JxRect b = im.bounds();
        return b.width() >= MIN_SIDE && b.height() >= MIN_SIDE;
    }

    /** Two paints the eye cannot tell apart. Not equality: a producer writes the bar in DeviceGray and the
     *  text in DeviceRGB, and the two round to values a few units apart. Alpha is ignored — both are opaque
     *  by the time this is asked. */
    static boolean sameInk(int a, int b) {
        JxColor x = new JxColor(a), y = new JxColor(b);
        return Math.abs(x.r() - y.r()) <= INK && Math.abs(x.g() - y.g()) <= INK && Math.abs(x.b() - y.b()) <= INK;
    }

    /** A filled path that hides what is under it: opaque, box-shaped, bigger than a rule. */
    public static boolean isOpaqueBox(OCDPath p) {
        if (!p.isFilled() || p.hasGradient() || p.geometry() == null) return false;
        if (new JxColor(p.fill()).alpha() * p.alpha() < OPAQUE) return false;
        JxRect b = p.bounds();
        if (b.width() < MIN_SIDE || b.height() < MIN_SIDE) return false;
        return p.geometry().isBox();                              // the ratio is affine-invariant: measured in path space
    }

    /** The outline, on the page, of a pen that hides what it runs over: opaque, wider than a rule, box-shaped (a line, a
     *  dense scribble, no frame nor curve); {@code null} for any other path. */
    private static JxPath thickStroke(OCDPath p) {
        double scale = p.transform().scaleX();
        if (!p.isStroked() || p.geometry() == null || p.pen().width() * scale < MIN_SIDE) return null;
        if (new JxColor(p.stroke()).alpha() * p.alpha() < OPAQUE) return null;
        JxPath ink = new JxPath(p.pen().awt(scale, 0.1).createStrokedShape(p.geometry().transformed(p.transform().awt())));
        return ink.isBox() ? ink : null;
    }

    /** What an annotation hides of the page. The importer leaves on a shape, a line, an ink or a text box the regions it paints over
     *  ({@link OCDAnnotation#quads}), on a stamp those its artwork does; a highlighter, a line and ink are see-through but for a dark colour. */
    private static List<JxRect> hidden(OCDAnnotation a) {
        return switch (a.type()) {
            case SHAPE, FREETEXT, STAMP, OTHER -> a.quads();
            case INK, LINE       -> dark(a) ? a.quads() : List.of();
            case HIGHLIGHT       -> !dark(a) ? List.of() : !a.quads().isEmpty() ? a.quads() : a.rect() == null ? List.of() : List.of(a.rect());
            default              -> List.of();
        };
    }

    private static boolean dark(OCDAnnotation a) {
        JxColor c = a.color();
        return c != null && c.r() <= DARK && c.g() <= DARK && c.b() <= DARK;
    }

    /** The glyphs of {@code t} under {@code r}, as text; empty when none is. */
    static String covered(OCDText t, JxRect r) {
        if (!t.bounds().intersects(r)) return "";
        StringBuilder sb = new StringBuilder();
        for (OCDText.Glyph g : t.glyphs())
            if (under(t, g, r) && g.unicode() != null) sb.append(g.unicode());
        return sb.toString().strip();                                 // a Spacer sentinel at the seam is not hidden content
    }

    /** Whether glyph {@code g} of run {@code t} lies under {@code r}: the glyph's <i>body</i> is sampled — a quarter
     *  em in, a third em up the x-height — not its origin. THE definition of "under", shared with {@link Redactor}
     *  so what the audit reveals is exactly what the redactor removes. */
    public static boolean under(OCDText t, OCDText.Glyph g, JxRect r) {
        return r.contains(body(t, g));
    }

    private static JxPoint body(OCDText t, OCDText.Glyph g) {
        double fs = t.fontSize();
        return t.transform().apply(g.x() + 0.25 * fs, 0.35 * fs);
    }

    /** Whether any of glyph {@code g} may show inside {@code r}: its em square, not its body alone. */
    static boolean touched(OCDText t, OCDText.Glyph g, JxRect r) {
        double fs = t.fontSize();
        return t.transform().apply(new JxRect(g.x(), -0.25 * fs, 0.6 * fs, 1.1 * fs)).intersects(r);
    }

    // ── the projection: Conversion target "audit" ───────────────────────────────

    /** The JSON report as a {@link sugarcube.jexter.write.Projection}. */
    public static void write(OCDDocument doc, OutputStream out, ConvertOptions opt) throws IOException {
        out.write(audit(doc).toJson().getBytes(StandardCharsets.UTF_8));
    }
}
