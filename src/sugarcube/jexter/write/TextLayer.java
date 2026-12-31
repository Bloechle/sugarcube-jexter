package sugarcube.jexter.write;

import sugarcube.jexter.core.JxName;
import sugarcube.jexter.core.JxPath;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxText;
import sugarcube.jexter.core.JxTransform;
import sugarcube.jexter.ocd.analysis.Furniture;
import sugarcube.jexter.ocd.io.OCDVocab;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDGlyph;
import sugarcube.jexter.ocd.model.OCDIndex;
import sugarcube.jexter.ocd.model.OCDLink;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDText;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static sugarcube.jexter.core.JxNum.fmt;
import static sugarcube.jexter.ocd.model.OCDStructNode.Type;

/**
 * The TEXT LAYER of a fixed-layout page: its words as semantic HTML, in reading order, laid over the page's
 * {@linkplain SvgWriter#facsimile facsimile} — the technique of pdf.js's text layer. The facsimile paints the page
 * and is hidden from assistive technology; the layer is what a screen reader, read-aloud, selection and search meet.
 *
 * <p>The layer is the default structure ({@link OCDDocument#structure()}, the one the reflow book reads), cut to
 * the page: a heading is an {@code <h1>}–{@code <h6>}, a paragraph a {@code <p>}, a list {@code <ul>}/{@code <ol>}
 * of {@code <li>}, a table {@code <table>} of {@code <tr>} and {@code <th scope>}/{@code <td>}, a figure a
 * {@code <figure>} with its {@code <figcaption>}, a displayed formula {@code role="math"} named by its words. Every
 * LINE of words is one box set over its own glyphs: placed and sized from the model's geometry, its font the
 * page's own, stretched to the line's width ({@code scaleX}), turned with the line, its colour transparent — so
 * touch exploration and a read-aloud highlight land on the page. Nothing hides it ({@code display}, {@code
 * visibility}, opacity, a zero size or an off-page box would take it from assistive technology too): it is
 * transparent and nothing else. A link is a box of its own words, an {@code <a>}, so it is reached in the text.
 *
 * <p>What the structure leaves out stays out: running heads and folios ({@code Furniture}) are no text of the
 * page. A figure is an image to a screen reader only when it has a name — its text alternative, else its caption;
 * one with neither is left to the picture.
 */
final class TextLayer {

    /** The layer's one stylesheet: the page a positioned frame, the layer over it, every box placed, nothing shown. */
    static final String CSS = """
            .jx-page{position:relative}
            .jx-text{position:absolute;left:0;top:0;overflow:hidden;color:transparent;line-height:1}
            .jx-text *{margin:0;padding:0;border:0;color:inherit;font-weight:inherit;font-style:inherit;text-decoration:none;list-style:none}
            .jx-text .l,.jx-text .f{position:absolute;white-space:pre;transform-origin:0 0}
            """;

    /** The face that sets the layer's word spaces, and their width in ems. The page's fonts carry no space (the
     *  analysis drew the spaces from the glyphs' geometry), so a space would fall back to whatever face the reading
     *  system has, its width unknown and the line stretched by a guess: this face holds the space alone, at a width
     *  the layer measures by. */
    static final String SPACE_FACE = "jx-space";
    private static final double SPACE = 0.25;

    /** {@link #SPACE_FACE}: a font of two blank glyphs, the space and the no-break space, {@link #SPACE} em wide.
     *
     * @return the font
     */
    static OCDFont spaceFont() {
        OCDFont f = new OCDFont(SPACE_FACE).id(SPACE_FACE).ascent(0.8).descent(-0.2);
        f.addChar(' ', new JxPath(), SPACE);
        f.addChar('\u00A0', new JxPath(), SPACE);
        return f;
    }

    private final OCDDocument doc;
    private final OCDIndex ix;
    private final Map<OCDStructNode, BitSet> pages = new IdentityHashMap<>();
    private final Set<Integer> mathPages = new TreeSet<>();
    private int figures, described, headings;
    private boolean whole = true;

    TextLayer(OCDDocument doc) {
        this.doc = doc;
        this.ix = OCDIndex.of(doc);
    }

    /** Figures shown as images, so far. */
    int figures()            { return figures; }
    /** Of those, the ones with a text alternative. */
    int described()          { return described; }
    /** Headings written, so far. */
    int headings()           { return headings; }
    /** Whether every page written so far has its words in its layer: one that paints and says nothing (its letters drawn as
     *  shapes), or whose structure leaves more than a line of it out, is read as less than it shows. */
    boolean whole()          { return whole; }
    /** The 0-based pages whose layer holds MathML. */
    Set<Integer> mathPages() { return mathPages; }

    // ── a page ─────────────────────────────────────────────────────────────────

    /** One page's state while its layer is written: the page, its frame, its links and which were met. */
    private final class Page {
        final int index;
        final OCDPage page;
        final JxTransform view;
        final List<OCDLink> links;
        final boolean[] met;
        int ids;

        Page(int index) {
            this.index = index;
            this.page = doc.page(index);
            this.view = SvgWriter.view(page);
            this.links = page.links().stream().filter(l -> l.rect() != null && l.hasTarget()).toList();
            this.met = new boolean[links.size()];
        }
    }

    /**
     * The layer of the 0-based page {@code p}: a {@code <div class="jx-text">} the size of the page, opening on
     * its page break ({@code doc-pagebreak}, {@code id="page-N"}, the target of the nav's page-list).
     *
     * @param p the page
     * @return the layer's markup
     */
    String page(int p) {
        Page pg = new Page(p);
        var sb = new StringBuilder(8192);
        OCDPage page = pg.page;
        sb.append("<div class=\"jx-text\" style=\"width:").append(px(page.displayWidth())).append("px;height:")
          .append(px(page.displayHeight())).append("px\">\n");
        sb.append("<span epub:type=\"pagebreak\" role=\"doc-pagebreak\" id=\"page-").append(p + 1)
          .append("\" aria-label=\"").append(p + 1).append("\"></span>\n");
        OCDStructNode root = doc.structure();
        if (root != null) for (OCDStructNode c : OCDStructNode.flow(root.children())) render(c, pg, sb);
        else for (OCDNode n : page.content())            // no structure: the page's blocks, in reading order
            if (n.id() != null) block("p", new OCDStructNode(Type.PARAGRAPH).addRef(p, n.id()), pg, sb);
        for (int i = 0; i < pg.links.size(); i++)        // a link over no words (a picture's): its box, named
            if (!pg.met[i]) {
                OCDLink l = pg.links.get(i);
                String name = l.isExternal() ? l.uri() : "Page " + (l.pageIndex() + 1);
                sb.append("<a class=\"f\" href=\"").append(href(l)).append("\" aria-label=\"").append(JxText.attr(name))
                  .append("\" style=\"").append(rect(l.rect(), pg)).append("\"></a>\n");
            }
        sb.append("</div>\n");
        long shown = page.texts().filter(t -> t.renderMode() != 3 && !Furniture.isRunning(t)).mapToLong(t -> letters(t.text())).sum();
        long said = letters(sb.toString().replaceAll("<[^>]*>", "").replaceAll("&[#\\w]+;", "x"));
        if (shown - said > Math.max(40, shown * 0.02) || page.texts().findAny().isEmpty() && !page.content().isEmpty() && sb.indexOf("role=\"img\"") < 0) whole = false;
        return sb.toString();
    }

    private static long letters(String s) { return s == null ? 0 : s.codePoints().filter(Character::isLetterOrDigit).count(); }

    private void render(OCDStructNode s, Page pg, StringBuilder out) {
        if (!touches(s, pg.index)) return;
        switch (s.type()) {
            case HEADING -> {
                int lv = s.headingLevel();
                String words = lines(s, pg);
                if (!words.isEmpty()) {
                    out.append("<h").append(lv).append('>').append(words).append("</h").append(lv).append(">\n");
                    headings++;
                }
                for (OCDStructNode c : s.children()) if (!c.isInline()) render(c, pg, out);   // its words are in the <h>
            }
            case PARAGRAPH, CAPTION -> block("p", s, pg, out);   // a caption outside a figure reads as a paragraph
            case CODE      -> block("pre", s, pg, out);
            case LIST      -> wrap(s.ordered() ? "ol" : "ul", s, pg, out, false);
            case ITEM      -> wrap("li", s, pg, out, true);
            case QUOTE     -> wrap("blockquote", s, pg, out, true);
            case NOTE      -> wrap("aside", s, pg, out, true);
            case TABLE     -> table(s, pg, out);
            case FIGURE    -> figure(s, pg, out);
            case FORMULA   -> formula(s, pg, out);
            case TOC       -> toc(s, pg, out);
            default        -> {                                  // DOCUMENT, SECTION, a wrapper: its own words, then its children
                block("p", ownWords(s), pg, out);
                for (OCDStructNode c : OCDStructNode.flow(s.children())) render(c, pg, out);   // loose words: one paragraph
            }
        }
    }

    /** {@code s}'s own refs alone, as a paragraph: a container's words that are not its children's. */
    private static OCDStructNode ownWords(OCDStructNode s) {
        OCDStructNode own = new OCDStructNode(Type.PARAGRAPH);
        own.refs().addAll(s.refs());
        return own;
    }

    /** {@code <tag>} holding {@code s}'s own lines on this page; nothing when it has none here. */
    private void block(String tag, OCDStructNode s, Page pg, StringBuilder out) {
        String words = lines(s, pg);
        if (!words.isEmpty()) out.append('<').append(tag).append('>').append(words).append("</").append(tag).append(">\n");
    }

    /** {@code <tag>}, its own lines when {@code own}, then its blocks; nothing when both are empty on this page. */
    private void wrap(String tag, OCDStructNode s, Page pg, StringBuilder out, boolean own) {
        String words = own ? lines(s, pg) : "";
        var kids = new StringBuilder();
        boolean list = tag.equals("ul") || tag.equals("ol");
        for (OCDStructNode c : own ? s.children() : OCDStructNode.flow(s.children())) {
            if (own && c.isInline()) continue;                   // its words are in the lines
            if (!list || c.type() == Type.ITEM) { render(c, pg, kids); continue; }
            var one = new StringBuilder();                       // a list holds items only
            render(c, pg, one);
            if (!one.isEmpty()) kids.append("<li>").append(one).append("</li>\n");
        }
        if (words.isEmpty() && kids.isEmpty()) return;
        out.append('<').append(tag).append(lang(s)).append('>').append(words).append(words.isEmpty() ? "" : "\n")
           .append(kids).append("</").append(tag).append(">\n");
    }

    /** A table's rows on this page, each cell kept (an empty one keeps its row's columns); what else the table
     *  holds (a caption, a note) follows it. */
    private void table(OCDStructNode s, Page pg, StringBuilder out) {
        var rows = new StringBuilder();
        var rest = new StringBuilder();
        for (OCDStructNode r : s.children()) {
            if (r.type() != Type.ROW) { render(r, pg, rest); continue; }
            if (!touches(r, pg.index)) continue;
            rows.append("<tr>");
            for (OCDStructNode c : r.children()) {
                boolean th = c.header() != OCDStructNode.HeaderKind.NONE;
                rows.append(th ? "<th" : "<td");
                if (th) rows.append(" scope=\"").append(c.header() == OCDStructNode.HeaderKind.ROW ? "row" : "col").append('"');
                if (c.colSpan() > 1) rows.append(" colspan=\"").append(c.colSpan()).append('"');
                if (c.rowSpan() > 1) rows.append(" rowspan=\"").append(c.rowSpan()).append('"');
                rows.append('>').append(lines(c, pg));
                for (OCDStructNode k : c.children()) if (!k.isInline()) render(k, pg, rows);
                rows.append(th ? "</th>" : "</td>");
            }
            rows.append("</tr>\n");
        }
        if (!rows.isEmpty()) out.append("<table>\n").append(rows).append("</table>\n");
        out.append(rest);
    }

    /** A table of contents: an {@code <ol>} of its entries, each an {@code <li>}. */
    private void toc(OCDStructNode s, Page pg, StringBuilder out) {
        block("p", ownWords(s), pg, out);
        var items = new StringBuilder();
        for (OCDStructNode c : OCDStructNode.flow(s.children())) {
            if (c.type() == Type.ITEM) { render(c, pg, items); continue; }
            var one = new StringBuilder();
            render(c, pg, one);
            if (!one.isEmpty()) items.append("<li>").append(one).append("</li>\n");
        }
        if (!items.isEmpty()) out.append("<ol>\n").append(items).append("</ol>\n");
    }

    /** A figure: its picture as an image over its box when it has a name — the text alternative, else its caption
     *  (by reference) — then what it holds and its caption, one {@code <figcaption>}. */
    private void figure(OCDStructNode s, Page pg, StringBuilder out) {
        JxRect box = null;
        for (OCDStructNode.Ref r : s.refs()) {
            if (r.page() != pg.index) continue;
            OCDNode n = ix.node(r.page(), r.nodeId());
            if (n != null && ix.shows(n) && !n.bounds().isEmpty()) box = box == null ? n.bounds() : box.union(n.bounds());
        }
        var caption = new StringBuilder();
        var inside = new StringBuilder();
        for (OCDStructNode c : s.children())
            if (c.type() == Type.CAPTION) {
                String words = lines(c, pg);
                if (!words.isEmpty()) caption.append(caption.isEmpty() ? "" : "\n").append(words);
            } else render(c, pg, inside);
        String capId = caption.isEmpty() ? null : "jx-cap-" + (pg.index + 1) + "-" + ++pg.ids;
        String picture = "";
        if (box != null) {
            figures++;
            if (!s.alt().isBlank()) {
                described++;
                picture = "<div class=\"f\" role=\"img\" aria-label=\"" + JxText.attr(s.alt().strip()) + "\" style=\"" + rect(box, pg) + "\"></div>\n";
            } else if (capId != null)
                picture = "<div class=\"f\" role=\"img\" aria-labelledby=\"" + capId + "\" style=\"" + rect(box, pg) + "\"></div>\n";
        }
        if (picture.isEmpty() && inside.isEmpty() && caption.isEmpty()) return;
        out.append("<figure>\n").append(picture).append(inside);
        if (capId != null) out.append("<figcaption id=\"").append(capId).append("\">").append(caption).append("</figcaption>\n");
        out.append("</figure>\n");
    }

    /** A displayed formula over its box: its MathML when a model's pass gave one, the page's words its
     *  {@code alttext}; else {@code role="math"} named by the words. */
    private void formula(OCDStructNode s, Page pg, StringBuilder out) {
        String words = ix.text(s, pg.index).strip();
        if (words.isEmpty()) return;
        JxRect box = null;
        for (OCDIndex.Piece p : ix.pieces(s))
            if (p.page() == pg.index) box = box == null ? p.run().bounds() : box.union(p.run().bounds());
        for (OCDStructNode.Ref r : s.refs()) {                   // the rules and pieces drawn with it
            OCDNode n = r.page() == pg.index ? ix.node(r.page(), r.nodeId()) : null;
            if (n != null && !n.bounds().isEmpty()) box = box == null ? n.bounds() : box.union(n.bounds());
        }
        if (box == null) { block("p", s, pg, out); return; }
        if (s.math().startsWith("<math ")) {
            mathPages.add(pg.index);
            out.append("<div class=\"f\" style=\"").append(rect(box, pg)).append("\"><math alttext=\"").append(JxText.attr(words))
               .append('"').append(s.math().substring("<math".length())).append("</div>\n");
        } else
            out.append("<div class=\"f\" role=\"math\" aria-label=\"").append(JxText.attr(words)).append("\" style=\"")
               .append(rect(box, pg)).append("\"></div>\n");
    }

    // ── lines ──────────────────────────────────────────────────────────────────

    /** {@code s}'s own words on this page (its refs and its inline children), line by line, each line cut where a
     *  link begins or ends: one box a piece, a link's an {@code <a>}. Empty when it has no words here. */
    private String lines(OCDStructNode s, Page pg) {
        List<OCDIndex.Piece> pieces = new ArrayList<>();
        for (OCDIndex.Piece p : ix.pieces(s)) if (p.page() == pg.index) pieces.add(p);
        overlays(pieces);
        var out = new StringBuilder();
        List<OCDIndex.Piece> seg = new ArrayList<>();
        int segLink = -2;
        OCDText prev = null;
        for (OCDIndex.Piece p : pieces) {
            int link = linkOf(p.run(), pg);
            if (!seg.isEmpty() && (link != segLink || !sameLine(prev, p.run(), pg) || !sameFace(seg.get(0).run(), p.run()))) {
                segment(seg, segLink, pg, out);
                seg.clear();
            }
            seg.add(p);
            segLink = link;
            prev = p.run();
        }
        if (!seg.isEmpty()) segment(seg, segLink, pg, out);
        return out.toString().strip();
    }

    /** The read-out's overlay rule ({@link OCDIndex#nfkc}: TeX paints its negation slash BEFORE the sign it crosses,
     *  and the slash follows it, the one space between them dropped) applied ACROSS the pieces, the slash going into
     *  the piece of the sign it crosses: each box is then composed alone ({@link #segment}) and reads ≠, as the
     *  read-out does, not a stray slash and an equals sign — the slash is often a run of its own. */
    private static void overlays(List<OCDIndex.Piece> pieces) {
        List<int[]> cps = new ArrayList<>();                     // {code point, piece}
        for (int i = 0; i < pieces.size(); i++) {
            int owner = i;
            pieces.get(i).text().codePoints().forEach(c -> cps.add(new int[] { c, owner }));
        }
        boolean moved = false;
        for (int j = 0; j < cps.size(); j++) {
            if (cps.get(j)[0] != 0x0338) continue;
            int b = j + 1;
            if (b < cps.size() && regexSpace(cps.get(b)[0])) b++;
            if (b >= cps.size() || regexSpace(cps.get(b)[0])) continue;
            int[] slash = cps.get(j), base = cps.get(b);
            for (int k = b; k >= j; k--) cps.remove(k);          // the slash, the space, the sign…
            cps.add(j, base);                                    // …become the sign, then the slash, in the sign's piece
            cps.add(j + 1, new int[] { slash[0], base[1] });
            moved = true;
            j++;
        }
        if (!moved) return;
        var texts = new StringBuilder[pieces.size()];
        for (int i = 0; i < texts.length; i++) texts[i] = new StringBuilder();
        for (int[] c : cps) texts[c[1]].appendCodePoint(c[0]);
        for (int i = 0; i < texts.length; i++)
            pieces.set(i, new OCDIndex.Piece(pieces.get(i).page(), pieces.get(i).run(), texts[i].toString()));
    }

    /** The white space of the read-out's pattern ({@code \\s}: ASCII's six). */
    private static boolean regexSpace(int c) { return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r'; }

    /** Whether {@code cur} goes on {@code prev}'s line: its baseline within half its size, and further along. */
    private static boolean sameLine(OCDText prev, OCDText cur, Page pg) {
        JxTransform a = pg.view.concat(prev.transform()), b = pg.view.concat(cur.transform());
        double len = Math.hypot(a.a(), a.b());
        if (len < 1e-9) return false;
        double ux = a.a() / len, uy = a.b() / len;
        var pa = a.apply(firstX(prev), 0);
        var pb = b.apply(firstX(cur), 0);
        double along = (pb.x() - pa.x()) * ux + (pb.y() - pa.y()) * uy;
        double across = -(pb.x() - pa.x()) * uy + (pb.y() - pa.y()) * ux;
        double size = cur.fontSize() * Math.hypot(b.c(), b.d());
        return Math.abs(across) < 0.5 * size && along > -0.01;
    }

    /** Whether {@code b} is set as {@code a} is — one font at one size: a box is set in ONE face and size, so it
     *  is measured right only over the runs that share them (an italic, a superscript start a box of their own). */
    private static boolean sameFace(OCDText a, OCDText b) {
        return a.fontId() != null && a.fontId().equals(b.fontId()) && Math.abs(a.fontSize() - b.fontSize()) <= 0.02 * a.fontSize()
                && Math.abs(a.transform().det() - b.transform().det()) <= 0.04 * Math.abs(a.transform().det());
    }

    private static double firstX(OCDText t) {
        double lo = Double.MAX_VALUE;
        for (OCDText.Glyph g : t.glyphs()) lo = Math.min(lo, g.x());
        return lo == Double.MAX_VALUE ? 0 : lo;
    }

    /** The page link {@code run} is under (its centre in the link's box), marked met; -1 for none. */
    private static int linkOf(OCDText run, Page pg) {
        if (pg.links.isEmpty()) return -1;
        JxRect b = run.bounds();
        for (int i = 0; i < pg.links.size(); i++)
            if (pg.links.get(i).rect().contains(b.cx(), b.cy())) { pg.met[i] = true; return i; }
        return -1;
    }

    /** One box: the pieces' words (the space before them outside it), placed over their runs' glyphs. */
    private void segment(List<OCDIndex.Piece> seg, int link, Page pg, StringBuilder out) {
        var text = new StringBuilder();
        for (OCDIndex.Piece p : seg) text.append(p.text());
        String words = Normalizer.normalize(OCDIndex.accented(text.toString()), Normalizer.Form.NFKC);   // overlays already set after their sign
        String strip = words.strip();
        String style = strip.isEmpty() ? null : box(seg, strip, pg);
        boolean before = !words.isEmpty() && Character.isWhitespace(words.charAt(0)), after = !words.isEmpty() && Character.isWhitespace(words.charAt(words.length() - 1));
        if ((before || style == null && after) && !out.isEmpty() && out.charAt(out.length() - 1) != ' ') out.append(' ');
        if (style == null) return;
        if (link >= 0) out.append("<a class=\"l\" href=\"").append(href(pg.links.get(link))).append("\" style=\"").append(style).append("\">");
        else out.append("<span class=\"l\" style=\"").append(style).append("\">");
        out.append(JxText.text(strip)).append(link >= 0 ? "</a>" : "</span>");
        if (after) out.append(' ');             // the word space a line ends on: the next line's words are another word
    }

    /**
     * The box of a line's words, as CSS: in the frame of its first run — along the baseline from the first glyph to
     * the last one's advance, across from its font's ascent to its descent, the metrics the compiled font carries,
     * so the browser sets the words on the run's own baseline — at the run's size in the page's font, stretched to
     * the measured width ({@code scaleX}, the text's natural width estimated from the font's advances), turned with
     * the line. {@code null} for a degenerate run.
     */
    private String box(List<OCDIndex.Piece> seg, String words, Page pg) {
        OCDText r0 = seg.get(0).run();
        JxTransform t0 = pg.view.concat(r0.transform());
        double len = Math.hypot(t0.a(), t0.b());
        double size = r0.fontSize() * Math.hypot(t0.c(), t0.d());
        if (len < 1e-9 || size < 1e-6) return null;
        double ux = t0.a() / len, uy = t0.b() / len, dx = -uy, dy = ux;
        double a0 = Double.MAX_VALUE, a1 = -Double.MAX_VALUE;
        for (OCDIndex.Piece p : seg) {
            OCDText r = p.run();
            OCDFont f = doc.findFont(r.fontId());
            JxTransform t = pg.view.concat(r.transform());
            for (OCDText.Glyph g : r.glyphs()) {
                OCDGlyph og = f == null ? null : f.glyph(g.gid());
                for (double x : new double[] { g.x(), g.x() + (og == null ? 0.5 : og.advance()) * r.fontSize() }) {
                    var q = t.apply(x, 0);
                    double a = q.x() * ux + q.y() * uy;
                    a0 = Math.min(a0, a); a1 = Math.max(a1, a);
                }
            }
        }
        if (a0 > a1) return null;
        OCDFont f0 = doc.findFont(r0.fontId());
        double asc = f0 != null && f0.ascent() > 0 ? f0.ascent() : 0.8, desc = f0 != null && f0.descent() < 0 ? f0.descent() : -0.2;
        var o = t0.apply(0, 0);
        double base = o.x() * dx + o.y() * dy, b0 = base - asc * size;
        double natural = natural(words, f0) * size;
        long spaces = words.chars().filter(c -> c == ' ').count();
        // the words keep their letters' widths and their spaces take up the rest — a justified line is set so —, the
        // box stretched only where it has no space to share it out, or its spaces would have to close up past nothing
        double gap = spaces == 0 ? 0 : (a1 - a0 - natural) / spaces;
        boolean spread = spaces > 0 && gap > -SPACE * size;
        double k = spread || natural <= 0 ? 1 : Math.max(0.1, Math.min(10, (a1 - a0) / natural));
        double theta = Math.atan2(uy, ux);
        var css = new StringBuilder(160);
        css.append("left:").append(px(a0 * ux + b0 * dx)).append("px;top:").append(px(a0 * uy + b0 * dy))
           .append("px;font-size:").append(px(size)).append("px;line-height:").append(px((asc - desc) * size))
           .append("px;font-family:").append(SvgWriter.stack(doc, JxName.safe(r0.fontId()) + "," + SPACE_FACE, r0.fontId()));
        if (spread && Math.abs(gap) >= 0.005) css.append(";word-spacing:").append(px(gap)).append("px");
        boolean turn = Math.abs(theta) > 1e-3, stretch = Math.abs(k - 1) > 1e-3;
        if (turn || stretch) css.append(";transform:");
        if (turn) css.append("rotate(").append(fmt(Math.round(theta * 1e4) / 1e4)).append("rad)").append(stretch ? " " : "");
        if (stretch) css.append("scaleX(").append(fmt(Math.round(k * 1e4) / 1e4)).append(')');
        return css.toString();
    }

    /** The width of {@code words} in ems as the browser sets them: the page's font where its compiled cmap draws the
     *  character, a space {@link #SPACE_FACE}'s, anything else the generic face's (half an em, a guess). */
    private static double natural(String words, OCDFont f) {
        Map<Integer, Integer> cmap = f == null ? Map.of() : f.drawCmap();
        double w = 0;
        for (int i = 0; i < words.length(); ) {
            int cp = words.codePointAt(i);
            i += Character.charCount(cp);
            Integer gid = cmap.get(cp);
            OCDGlyph g = gid == null ? null : f.glyph(gid);
            w += g != null && g.advance() > 0 ? g.advance() : cp == ' ' || cp == 0xA0 ? SPACE : 0.5;
        }
        return w;
    }

    // ── helpers ────────────────────────────────────────────────────────────────

    /** A box given in page space, as CSS over the page (its axis-aligned extent in the page's frame). */
    private static String rect(JxRect r, Page pg) {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (double x : new double[] { r.minX(), r.maxX() })
            for (double y : new double[] { r.minY(), r.maxY() }) {
                var q = pg.view.apply(x, y);
                x0 = Math.min(x0, q.x()); x1 = Math.max(x1, q.x()); y0 = Math.min(y0, q.y()); y1 = Math.max(y1, q.y());
            }
        return "left:" + px(x0) + "px;top:" + px(y0) + "px;width:" + px(x1 - x0) + "px;height:" + px(y1 - y0) + "px";
    }

    private static String href(OCDLink l) {
        return l.isExternal() ? JxText.attr(l.uri()) : OCDVocab.pageLink(l.pageIndex());
    }

    private static String lang(OCDStructNode s) {
        return s.lang().isEmpty() ? "" : " lang=\"" + JxText.attr(s.lang()) + "\"";
    }

    /** A CSS length: hundredths of a pixel are below anything a screen shows. */
    private static String px(double v) { return fmt(Math.round(v * 100) / 100.0); }

    /** Whether {@code s} holds anything on page {@code p}: a ref of its own or of a descendant (cached). */
    private boolean touches(OCDStructNode s, int p) {
        return pagesOf(s, 0).get(p);
    }

    private BitSet pagesOf(OCDStructNode s, int depth) {
        BitSet b = pages.get(s);
        if (b != null) return b;
        b = new BitSet();
        for (OCDStructNode.Ref r : s.refs()) if (r.page() >= 0) b.set(r.page());
        if (depth < 256) for (OCDStructNode c : s.children()) b.or(pagesOf(c, depth + 1));
        pages.put(s, b);
        return b;
    }
}
