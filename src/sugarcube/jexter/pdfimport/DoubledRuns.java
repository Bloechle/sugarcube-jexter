package sugarcube.jexter.pdfimport;

import sugarcube.jexter.ocd.model.OCDEcho;
import sugarcube.jexter.ocd.model.OCDGroup;
import sugarcube.jexter.ocd.model.OCDLayerContent;
import sugarcube.jexter.ocd.model.OCDNode;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDText;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Text a producer draws more than once in one place is READ once. The upper run says the words; what becomes of the lower
 * one depends on what shows of it:
 *
 * <ul>
 *   <li><b>Nothing</b> (Keynote repeats a whole object, a web page's shadow with no offset): its fill lies wholly under the
 *       upper one's, opaque. It goes, as ink beyond the page does.</li>
 *   <li><b>An outline and a fill of one colour</b> (a producer's bold, a printer's slug): one run painted both ways,
 *       which is what render mode 2 says.</li>
 *   <li><b>Anything else</b> — a halo, a shadow a little aside, a bold struck twice, a word in two colours through two
 *       clips: it stays painted, as an {@link OCDEcho}, which says no word.</li>
 *   <li><b>One of the two is invisible</b> (a clip, a text layer over the letters it names, a fill of no opacity): that
 *       one goes.</li>
 * </ul>
 *
 * Two copies a little aside that two different tags claim both stay: the document says they are two texts. On the very
 * same spot they are one, whatever the tags (a slide's footer and its master's: a deck of 280 pages read it twice on
 * each), and the lower one's element is left without it. Copies in two layers, or one in a layer and one out of it, stay: a
 * reader may see either alone. A copy in a group of its own is a copy all the same (a
 * drawing program puts an effect's text in one: a children's book read its titles twice).
 */
final class DoubledRuns {

    private static final double SAME = 0.01;     // points, and ems of a glyph's place: one spot, written twice

    private DoubledRuns() {}

    /** The page's content, then each group's; {@code marked} follows. */
    static void drop(OCDPage page, Map<PdfStreamEngine.Mcid, List<OCDNode>> marked) {
        Map<OCDNode, PdfStreamEngine.Mcid> tag = new IdentityHashMap<>();
        marked.forEach((id, nodes) -> { if (id != PdfStreamEngine.ARTIFACT) nodes.forEach(n -> tag.put(n, id)); });
        layer(page, page.content(), marked, tag);
    }

    /** What one layer, or the page outside any, paints: its runs and those of its groups are compared together. */
    private static void layer(OCDPage page, List<OCDNode> content, Map<PdfStreamEngine.Mcid, List<OCDNode>> marked, Map<OCDNode, PdfStreamEngine.Mcid> tag) {
        new Layer(page, marked, tag).drop(content);
    }

    private static final class Layer {
        final OCDPage page;
        final Map<PdfStreamEngine.Mcid, List<OCDNode>> marked;
        final Map<OCDNode, PdfStreamEngine.Mcid> tag;
        final Map<List<Object>, List<OCDText>> seen = new HashMap<>();
        final Map<OCDNode, List<OCDNode>> home = new IdentityHashMap<>();   // a run -> the list that holds it
        final Map<OCDNode, OCDText> echoes = new IdentityHashMap<>();       // a run that still shows -> the one that is read
        final Map<OCDNode, OCDText> gones = new IdentityHashMap<>();        // every run that is not to be read

        Layer(OCDPage page, Map<PdfStreamEngine.Mcid, List<OCDNode>> marked, Map<OCDNode, PdfStreamEngine.Mcid> tag) {
            this.page = page;
            this.marked = marked;
            this.tag = tag;
        }

        void drop(List<OCDNode> content) {
            level(content);
            if (gones.isEmpty()) return;
            var lists = java.util.Collections.newSetFromMap(new IdentityHashMap<List<OCDNode>, Boolean>());
            gones.keySet().forEach(n -> lists.add(home.get(n)));
            for (List<OCDNode> nodes : lists) {
                nodes.replaceAll(n -> echoes.containsKey(n) ? new OCDEcho((OCDText) n).of(read(n, gones)) : n);
                nodes.removeIf(gones::containsKey);
            }
        }

        void level(List<OCDNode> nodes) {
            for (OCDNode n : nodes) {                                          // in paint order: what is met first lies under
                if (n instanceof OCDLayerContent l) layer(page, l.children(), marked, tag);
                else if (n instanceof OCDGroup g) level(g.children());
                if (!(n instanceof OCDText up)) continue;
                String words = up.text().replaceAll("\\s+", "");
                if (words.isEmpty()) continue;
                home.put(up, nodes);
                List<OCDText> under = seen.computeIfAbsent(List.of(up.fontId(), words), k -> new ArrayList<>());
                for (int i = under.size() - 1; i >= 0; i--) {
                    OCDText low = under.get(i);
                    double away = apart(low, up);
                    if (Double.isNaN(away)) continue;
                    PdfStreamEngine.Mcid mine = tag.get(up), its = tag.get(low);
                    if (mine != null && its != null && !mine.equals(its) && away > SAME) continue;
                    boolean unseen = unseen(up) && !unseen(low);                 // the reading over the letters it names
                    OCDText gone = unseen ? up : low, kept = unseen ? low : up;
                    boolean shows = !unseen(gone) && !(home.get(low) == nodes && away <= SAME && sameClip(page, low, up) && solid(up) && absorb(low, up));
                    follow(gone, kept, marked, tag);
                    gones.put(gone, kept);
                    if (shows) echoes.put(gone, kept);
                    if (unseen) { up = null; break; }
                    under.remove(i);
                }
                if (up != null) under.add(up);
            }
        }
    }

    /** Whether a run paints nothing: no ink by its mode, or an ink of no opacity. */
    private static boolean unseen(OCDText t) {
        return t.isInvisible() || t.alpha() <= 0 || (!t.paintsFill() || t.fill() >>> 24 == 0) && (!t.paintsStroke() || t.stroke() >>> 24 == 0);
    }

    /** The run that is read in the end: of three copies, the second is itself an echo of the third. */
    private static OCDText read(OCDNode n, Map<OCDNode, OCDText> gones) {
        OCDText t = gones.get(n);
        while (gones.containsKey(t)) t = gones.get(t);
        return t;
    }

    /** The tag that held {@code gone} holds {@code kept}. */
    private static void follow(OCDText gone, OCDText kept, Map<PdfStreamEngine.Mcid, List<OCDNode>> marked, Map<OCDNode, PdfStreamEngine.Mcid> tag) {
        PdfStreamEngine.Mcid its = tag.get(gone);
        if (its == null) return;
        if (tag.get(kept) == null) { marked.get(its).replaceAll(x -> x == gone ? kept : x); tag.put(kept, its); }
        else marked.get(its).removeIf(x -> x == gone);
    }

    /** Paint that hides what is under it: opaque, unblended, filled or stroked and nothing else. */
    private static boolean solid(OCDText t) {
        int m = t.renderMode();
        return m <= 2 && t.alpha() >= 1f && !t.hasBlend()
                && (!t.hasFill() || t.fill() >>> 24 == 255) && (!t.hasStroke() || t.stroke() >>> 24 == 255);
    }

    /** How far two runs of the same words lie from one another, in points, when no one could read them as two: the same
     *  letters at the same places of a run, set alike, less than a shadow's length aside. NaN otherwise. */
    private static double apart(OCDText a, OCDText b) {
        var m = a.transform();
        var n = b.transform();
        double away = Math.hypot(m.tx() - n.tx(), m.ty() - n.ty()), em = Math.abs(b.fontSize()) * Math.max(n.scaleX(), Math.hypot(n.c(), n.d()));
        if (away > SAME && away > (b.count() >= 3 ? 0.2 : 0.1) * em) return Double.NaN;    // « ll » in two runs is two letters, a quarter em apart
        if (Math.abs(a.fontSize() - b.fontSize()) > SAME || Math.abs(m.a() - n.a()) > SAME || Math.abs(m.b() - n.b()) > SAME
                || Math.abs(m.c() - n.c()) > SAME || Math.abs(m.d() - n.d()) > SAME) return Double.NaN;
        List<OCDText.Glyph> seen = inked(a), other = inked(b);
        if (seen.size() != other.size()) return Double.NaN;
        for (int i = 0; i < seen.size(); i++) {
            OCDText.Glyph g = seen.get(i), h = other.get(i);
            if (g.gid() != h.gid() || Math.abs(g.x() - h.x()) > SAME) return Double.NaN;
        }
        return away;
    }

    /** The glyphs that show: one copy may end on a space the other leaves out. */
    private static List<OCDText.Glyph> inked(OCDText t) {
        return t.glyphs().stream().filter(g -> !g.isBlank()).toList();
    }

    /** One clip, or two that cut neither: a producer boxes each object in a clip of its own. */
    private static boolean sameClip(OCDPage page, OCDText a, OCDText b) {
        return Objects.equals(a.clipId(), b.clipId()) || uncut(page, a) && uncut(page, b);
    }
    private static boolean uncut(OCDPage page, OCDText t) {
        if (!t.hasClip()) return true;
        var clip = page.clip(t.clipId());
        var ink = t.ink();
        return clip != null && clip.path() != null && clip.path().contains(ink.x(), ink.y(), ink.width(), ink.height());
    }

    /** {@code up} says all {@code low} paints — made to, when one is the outline and the other the fill of one colour. */
    private static boolean absorb(OCDText low, OCDText up) {
        if (low.renderMode() == 0 && up.renderMode() != 1) return true;      // a fill under a fill
        if (!solid(low)) return false;
        if (low.renderMode() == up.renderMode())
            return (!up.hasFill() || low.fill() == up.fill()) && (!up.hasStroke() || low.stroke() == up.stroke() && low.pen().equals(up.pen()));
        OCDText line = low.renderMode() == 1 ? low : up.renderMode() == 1 ? up : null, body = low.renderMode() == 0 ? low : up.renderMode() == 0 ? up : null;
        if (line == null || body == null || line.stroke() != body.fill() || !Objects.equals(line.strokeCmyk(), body.fillCmyk())) return false;
        if (up == line) up.fill(body.fill()).fillCmyk(body.fillCmyk());
        else { up.stroke(line.stroke()).pen(line.pen()); up.strokeCmyk(line.strokeCmyk()); }
        up.renderMode(2);
        return true;
    }
}
