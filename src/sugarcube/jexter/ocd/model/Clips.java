package sugarcube.jexter.ocd.model;

import sugarcube.jexter.core.JxPath;
import sugarcube.jexter.core.JxRect;

import java.awt.geom.Area;
import java.awt.geom.PathIterator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The clips of a page that cut something, each once. A producer clips by habit: every tile of a texture to its own square,
 * every line to its frame. A page of 8,760 tiles held 7,596 clips, half of them twice and nearly all round what they
 * did not touch: a wrapper and a shape each, in every projection. A node well inside a rectangular clip lets go of it; two
 * clips of one shape are one.
 */
public final class Clips {

    private Clips() {}

    /** How far inside its clip a node of the model must lie to let go of it, in points. On the clip's own edge the two do not
     *  paint alike: PDFBox and poppler round a picture out to whole pixels and a clip to their centres, a row of them more. */
    public static final double INSIDE = 1;
    /** For a page a browser paints, which draws both edges smooth: on the edge is inside, but for what a producer rounds away. */
    public static final double ON_THE_EDGE = -0.005;

    /** Lets go of the page's idle clips.
     *
     * @param page   the page, changed in place
     * @param margin {@link #INSIDE} or {@link #ON_THE_EDGE}
     * @return the page
     */
    public static OCDPage tidy(OCDPage page, double margin) {
        if (page.clips().isEmpty()) return page;
        Map<String, JxRect> boxes = new HashMap<>();                               // of the rectangular ones
        Map<String, String> same = new HashMap<>(), first = new HashMap<>();
        page.clips().forEach((id, c) -> {
            if (c.path() == null) return;
            if (rectangular(c.path())) boxes.put(id, JxRect.of(c.path().getBounds2D()));
            same.put(id, first.computeIfAbsent(c.path().getWindingRule() + c.path().toSvg(), k -> id));
        });
        Set<String> used = new HashSet<>();
        tidy(page.content(), true, margin, boxes, same, used);
        page.clips().keySet().retainAll(used);
        return page;
    }

    /** {@code placed}: the nodes' boxes are in the page's space, where a clip is. A group with a matrix of its own has its own. */
    private static void tidy(List<OCDNode> nodes, boolean placed, double margin, Map<String, JxRect> boxes, Map<String, String> same, Set<String> used) {
        for (OCDNode n : nodes) {
            if (n.clipId() != null) {
                JxRect box = placed ? boxes.get(n.clipId()) : null, ink = box == null ? null : reach(n);
                if (ink != null && !ink.isEmpty() && ink.x() >= box.x() + margin && ink.y() >= box.y() + margin
                        && ink.x() + ink.width() <= box.x() + box.width() - margin && ink.y() + ink.height() <= box.y() + box.height() - margin) n.clipId(null);
                else {
                    n.clipId(same.getOrDefault(n.clipId(), n.clipId()));
                    used.add(n.clipId());
                }
            }
            if (n instanceof OCDGroup g) tidy(g.children(), placed && g.transform().isIdentity(), margin, boxes, same, used);
        }
    }

    /** All a node can paint, or more; null when it is not known. */
    private static JxRect reach(OCDNode n) {
        return switch (n) {
            case OCDText t -> reach(t);
            case OCDEcho e -> reach(e.run());
            case OCDPath p -> p.isStroked() ? p.ink().inflate(2 * p.pen().width(), 2 * p.pen().width()) : p.bounds();   // a mitre reaches past half a pen
            case OCDImage im -> im.bounds();
            default -> null;
        };
    }
    private static JxRect reach(OCDText t) {
        double em = Math.abs(t.fontSize()), lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (OCDText.Glyph g : t.glyphs()) { lo = Math.min(lo, g.x()); hi = Math.max(hi, g.x()); }
        return lo > hi ? null : t.transform().apply(new JxRect(lo - 0.5 * em, -0.5 * em, hi - lo + 2 * em, 1.8 * em));
    }

    private static boolean rectangular(JxPath p) {
        int n = 0;
        for (PathIterator it = p.getPathIterator(null); !it.isDone(); it.next()) if (++n > 7) return false;
        return new Area(p).isRectangular();
    }
}
