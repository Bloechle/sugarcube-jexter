package sugarcube.jexter.write;

import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDIndex;
import sugarcube.jexter.ocd.model.OCDLink;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDText;

import java.util.ArrayList;
import java.util.List;

import static sugarcube.jexter.core.JxText.attr;
import static sugarcube.jexter.core.JxText.text;

/**
 * A block's text as HTML with the marks its runs carry — what the page shows, said in the reflow book's own
 * elements: {@code <em>} and {@code <strong>} from the run's font, {@code <sup>} and {@code <sub>} from its
 * baseline against the line it sits on, {@code <a>} from a link the page lays over it.
 *
 * <p>Every mark is read from the model, never from the words: the font says italic or bold (its descriptor, or a
 * TeX name, {@link OCDFont#isBold}), the geometry says raised or lowered, the page's link rectangles say where a
 * link is. A mark is CONTRAST: a paragraph set wholly in italic is not emphasised, only the words of another
 * style inside it are; and a math font's italic is notation, not emphasis ({@link OCDFont#isTexMath}). The words
 * are {@link OCDIndex#pieces}, the read-out's own, so the marked text reads exactly as the plain one; where NFKC
 * would join two pieces differently than it reads each, the block is written plain.
 */
final class InlineMarks {

    private InlineMarks() {}

    /** A run smaller than this × the line's size can be raised or lowered (a figure, an index); larger, it is the line. */
    static final double SMALLER = 0.88;
    /** Baseline raised by at least this × the line's size: a superscript. */
    static final double RAISED = 0.15;
    /** Baseline lowered by at least this × the line's size: a subscript (TeX lowers an index ~0.15 em). */
    static final double LOWERED = 0.08;

    /** {@code s}'s text as escaped HTML, its runs' marks written in; the plain escaped text when it has none. */
    static String html(OCDStructNode s, OCDDocument doc, OCDIndex ix) {
        String plain = ix.text(s);
        List<OCDIndex.Piece> pieces = ix.pieces(s);
        if (pieces.isEmpty()) return text(plain);
        Style body = Style.of(pieces, doc);
        List<String> texts = new ArrayList<>();
        List<Mark> marks = new ArrayList<>();
        StringBuilder joined = new StringBuilder();
        boolean any = false;
        for (OCDIndex.Piece p : pieces) {
            Mark m = mark(p, pieces, doc, body);
            for (String[] seg : links(p, doc)) {                    // a link may cover a few words of a run
                Mark sm = new Mark(seg[1], m.strong, m.em, m.shift);
                String f = OCDIndex.nfkc(seg[0]);
                texts.add(f);
                marks.add(sm);
                joined.append(f);
                any |= !sm.isNone() && !f.isBlank();
            }
        }
        if (!any || !joined.toString().strip().equals(plain)) return text(plain);   // nothing marked, or NFKC joined two runs

        StringBuilder out = new StringBuilder();
        List<String> open = new ArrayList<>();                    // the elements open now, outermost first
        String pending = "";                                      // white space between two pieces: outside a mark that ends there
        boolean started = false;
        for (int i = 0; i < texts.size(); i++) {
            String t = texts.get(i);
            if (t.isBlank()) { if (started) pending += t; continue; }
            String lead = t.substring(0, t.length() - t.stripLeading().length());
            String core = t.strip(), tail = t.substring(lead.length() + core.length());
            String gap = started ? pending + lead : "";
            List<String> want = marks.get(i).tags();
            int keep = 0;
            while (keep < open.size() && keep < want.size() && open.get(keep).equals(want.get(keep))) keep++;
            if (keep < open.size() || keep < want.size()) {      // a mark changes: the space between stays outside it
                close(out, open, keep);
                out.append(text(gap));
                for (int k = keep; k < want.size(); k++) { open(out, want.get(k)); open.add(want.get(k)); }
            } else out.append(text(gap));
            out.append(text(core));
            pending = tail;
            started = true;
        }
        close(out, open, 0);
        return out.toString();
    }

    /** A piece cut where a page link begins or ends, glyph by glyph: {text, target or null} — one part when the
     *  page has no external link over the run. */
    private static List<String[]> links(OCDIndex.Piece p, OCDDocument doc) {
        OCDText r = p.run();
        List<OCDLink> over = new ArrayList<>();
        if (p.page() >= 0 && p.page() < doc.pageCount())
            for (OCDLink l : doc.page(p.page()).links())
                if (l.isExternal() && l.rect() != null && l.rect().intersects(r.bounds())) over.add(l);
        String t = p.text(), x = r.text();
        if (over.isEmpty()) return List.<String[]>of(new String[] { t, null });
        int lead = t.endsWith(x) ? t.length() - x.length() : t.length() - x.length() + 1;   // the space join set before it
        if (lead < 0) return List.<String[]>of(new String[] { t, link(r.bounds(), over) });
        List<String[]> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder(t.substring(0, lead));
        String href = null;
        boolean first = true;
        int at = lead;
        List<OCDText.Glyph> gs = r.glyphs();
        for (int i = 0; i < gs.size() && at < t.length(); i++) {
            OCDText.Glyph g = gs.get(i);
            if (g.unicode() == null || g.unicode().isEmpty()) continue;
            double right = i + 1 < gs.size() ? gs.get(i + 1).x() : g.x() + 0.5 * r.fontSize();
            var mid = r.transform().apply((g.x() + right) / 2, 0.3 * r.fontSize());
            String h = link(new JxRect(mid.x(), mid.y(), 0, 0), over);
            if (!first && !java.util.Objects.equals(h, href)) { out.add(new String[] { cur.toString(), href }); cur.setLength(0); }
            first = false;
            href = h;
            int end = Math.min(t.length(), at + g.unicode().length());
            cur.append(t, at, end);
            at = end;
        }
        cur.append(t.substring(at));
        out.add(new String[] { cur.toString(), href });
        return out;
    }

    private static void open(StringBuilder out, String tag) {
        if (tag.startsWith("a ")) out.append("<a href=\"").append(attr(tag.substring(2))).append("\">");
        else out.append('<').append(tag).append('>');
    }

    private static void close(StringBuilder out, List<String> open, int keep) {
        while (open.size() > keep) {
            String t = open.removeLast();
            out.append("</").append(t.startsWith("a ") ? "a" : t).append('>');
        }
    }

    /** The marks of one run: a link (its target), strong, em, and sup or sub — nested in that order. */
    private record Mark(String href, boolean strong, boolean em, String shift) {
        boolean isNone() { return href == null && !strong && !em && shift == null; }
        List<String> tags() {
            List<String> t = new ArrayList<>(4);
            if (href != null) t.add("a " + href);
            if (strong) t.add("strong");
            if (em) t.add("em");
            if (shift != null) t.add(shift);
            return t;
        }
    }

    private static Mark mark(OCDIndex.Piece p, List<OCDIndex.Piece> all, OCDDocument doc, Style body) {
        OCDText r = p.run();
        if (p.text().isBlank()) return new Mark(null, false, false, null);
        OCDFont f = doc.findFont(r.fontId());
        boolean math = f != null && f.isTexMath();
        boolean strong = f != null && !math && f.isBold() && !body.bold;
        boolean em = f != null && !math && f.isItalic() && !body.italic;
        return new Mark(null, strong, em, shift(r, all));
    }

    /** {@code sup} or {@code sub} when the run is smaller than the line beside it and set off its baseline. */
    private static String shift(OCDText r, List<OCDIndex.Piece> all) {
        if (r.transform().quarterTurns() != 0 || r.fontSize() <= 0) return null;
        double base = r.transform().apply(0, 0).y();
        JxRect box = r.bounds();
        OCDText line = null;
        double gap = Double.MAX_VALUE;
        for (OCDIndex.Piece q : all) {                            // the nearest larger run on the same line
            OCDText t = q.run();
            if (t == r || t.fontSize() * SMALLER < r.fontSize() || t.transform().quarterTurns() != 0) continue;
            if (t.fontSize() >= 1.8 * r.fontSize() && t.text().strip().length() == 1) continue;   // a drop cap: the text beside it is no exponent
            double dy = base - t.transform().apply(0, 0).y();
            if (Math.abs(dy) > 0.6 * t.fontSize()) continue;
            JxRect b = t.bounds();
            double dx = Math.max(0, Math.max(b.x() - box.right(), box.x() - b.right()));
            if (dx < gap) { gap = dx; line = t; }
        }
        if (line == null || gap > 2 * line.fontSize()) return null;
        double dy = base - line.transform().apply(0, 0).y();      // Y-up: raised is positive
        if (dy >= RAISED * line.fontSize()) return "sup";
        if (dy <= -LOWERED * line.fontSize()) return "sub";
        return null;
    }

    /** The target of the first link whose rectangle holds the middle of {@code box}, or {@code null}. */
    private static String link(JxRect box, List<OCDLink> links) {
        double cx = box.cx(), cy = box.y() + box.height() / 2;
        for (OCDLink l : links) if (l.rect().contains(cx, cy)) return l.uri();
        return null;
    }

    /** The block's own style, by characters: the style most of it is set in — a mark is what differs from it. */
    private record Style(boolean bold, boolean italic) {
        static Style of(List<OCDIndex.Piece> pieces, OCDDocument doc) {
            int total = 0, bold = 0, italic = 0;
            for (OCDIndex.Piece p : pieces) {
                int n = p.text().strip().length();
                OCDFont f = doc.findFont(p.run().fontId());
                total += n;
                if (f != null && f.isBold()) bold += n;
                if (f != null && f.isItalic()) italic += n;
            }
            return new Style(total > 0 && 2 * bold > total, total > 0 && 2 * italic > total);
        }
    }
}
