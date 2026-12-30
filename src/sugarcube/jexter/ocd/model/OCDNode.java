package sugarcube.jexter.ocd.model;

import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxTransform;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Base of every paintable node in the OCD model.
 *
 * <p>One z-ordered item carrying the presentational state shared by all nodes —
 * placement {@link #transform}, {@link #clipId}, scalar {@link #alpha}, and
 * {@link #blend} mode — plus an optional {@link #name} and an optional semantic
 * {@link #role}. Geometry and paint specifics (outlines, colours, glyphs, image
 * bytes) live in the leaves; containment lives in {@link OCDGroup}.
 *
 * <p>The {@code role} is orthogonal to a node's container type: a node can be a
 * graphical group (or an {@link OCDLayerContent layer}) <i>and</i> carry a structure
 * tag (Figure, Section…) at the same time — graphical and/or semantic, as the OCD model allows.
 *
 * <p>{@code z} is the authoritative <b>paint order</b> (content-stream order at
 * import), a float so analysis can re-insert a node between two siblings without
 * renumbering. The OCD flow — child order — carries <b>reading order</b> instead;
 * every rasteriser and exporter walks {@link #inPaintOrder} so the two stay
 * independent. The model holds reading order; the OCD-EPUB page stores paint order and states reading
 * order in {@code data-order} (FORMAT §B), so a consumer draws in document order and reads by that.
 */
public sealed abstract class OCDNode permits OCDText, OCDEcho, OCDPath, OCDImage, OCDGroup, OCDMedia, OCDBreak {

    protected String id;                                  // page-scoped, unique
    protected float  z;                                   // paint order (float: insert between siblings); flow carries reading order
    protected String name = "";                           // optional human / source name
    protected String role;                                // optional semantic tag — orthogonal to container type

    // shared presentational state — every node, groups included
    protected JxTransform transform = JxTransform.IDENTITY; // local→page placement; for groups, applies to children
    protected String clipId;                                // ref into the page clip table; null = inherit page clip
    protected float  alpha = 1f;                            // scalar opacity 0..1 (multiplies any per-leaf colour alpha)
    protected String blend;                                 // blend-mode name; null = Normal
    protected sugarcube.jexter.core.JxCmyk fillCmyk, strokeCmyk;   // source CMYK behind fill/stroke; null = none stated

    // ── identity / order ─────────────────────────────────────────────────────
    public String  id()             { return id; }
    public OCDNode id(String v)      { this.id = v; return this; }
    public float   z()              { return z; }
    public OCDNode z(float v)        { this.z = v; return this; }

    /** A copy of {@code nodes} in <b>paint order</b> — sorted by {@link #z()}, stable so equal-{@code z}
     *  ties keep their flow position. The OCD flow carries reading order; paint order lives in {@code z};
     *  every rasteriser/exporter walks this so the flow can be stored as the document reads while the
     *  painted result stays byte-identical. */
    public static List<OCDNode> inPaintOrder(List<OCDNode> nodes) {
        List<OCDNode> flat = new ArrayList<>(nodes.size());
        splice(flat, nodes);
        flat.sort(Comparator.comparingDouble(OCDNode::z));
        return flat;
    }

    /** Splice render-transparent analysis wrappers (an {@link OCDParagraph}/{@link OCDGraphic} with identity
     *  transform, no clip/blend, opaque) into the paint list, recursively, so {@code z} is a faithful GLOBAL
     *  paint order: a logical grouping never paints as a single z-block. Opaque or transformed groups keep a
     *  paint context and stay atomic. */
    private static void splice(List<OCDNode> out, List<OCDNode> in) {
        for (OCDNode n : in) {
            if ((n instanceof OCDParagraph || n instanceof OCDGraphic)
                    && n.transform().isIdentity() && !n.hasClip() && !n.hasBlend() && n.alpha() == 1f)
                splice(out, ((OCDGroup) n).children());
            else
                out.add(n);
        }
    }
    public String  name()           { return name; }
    public OCDNode name(String v)    { this.name = v == null ? "" : v; return this; }

    // ── semantic role (orthogonal facet) ─────────────────────────────────────
    public String  role()           { return role; }
    public OCDNode role(String v)    { this.role = v; return this; }
    public boolean hasRole()         { return role != null && !role.isEmpty(); }

    // ── presentational state ─────────────────────────────────────────────────
    public JxTransform transform()              { return transform; }
    public OCDNode     transform(JxTransform t) { this.transform = t == null ? JxTransform.IDENTITY : t; return this; }
    public String      clipId()                 { return clipId; }
    public OCDNode     clipId(String v)         { this.clipId = v; return this; }
    public boolean     hasClip()                { return clipId != null && !clipId.isEmpty(); }
    public float       alpha()                  { return alpha; }
    public OCDNode     alpha(float a)           { this.alpha = a; return this; }
    public String      blend()                  { return blend; }
    public OCDNode     blend(String b)          { this.blend = b; return this; }
    public boolean     hasBlend()               { return blend != null && !blend.isEmpty(); }

    /** The source CMYK behind the fill / stroke colour, when the document stated one — see
     *  {@link sugarcube.jexter.core.JxCmyk}. Paint-only: nothing reads it but a CMYK-capable writer. */
    public sugarcube.jexter.core.JxCmyk fillCmyk()                                    { return fillCmyk; }
    public OCDNode                      fillCmyk(sugarcube.jexter.core.JxCmyk k)      { this.fillCmyk = k; return this; }
    public sugarcube.jexter.core.JxCmyk strokeCmyk()                                  { return strokeCmyk; }
    public OCDNode                      strokeCmyk(sugarcube.jexter.core.JxCmyk k)    { this.strokeCmyk = k; return this; }

    // ── geometry ─────────────────────────────────────────────────────────────
    /** Axis-aligned bounds in page space, derived from content. */
    public abstract JxRect bounds();

    /** The bounds of what shows against the paper: {@link #bounds()}, less the paper-coloured shapes a
     *  producer lays under a drawing (a white canvas wider than the figure it carries). */
    public JxRect ink() { return bounds(); }

    // ── copy ───────────────────────────────────────────────────────────────────
    /**
     * An independent copy of this node — the whole subtree for a group. Declared here, and abstract,
     * so the compiler names every type that forgets it: a copy that silently drops a field is a
     * document that quietly differs from the one it was copied from.
     *
     * <p>Node ids are copied as they are. They are <b>page-local by contract</b>
     * ({@link IdStamper}), so a copy placed on another page keeps every structure reference valid;
     * a copy placed on the SAME page must be re-stamped by its caller.
     *
     * <p>The gate is byte equality of the projection: a page and its copy must serialize identically
     * ({@code SvgOcdWriter.render}). Anything that reaches the output and was not copied shows up
     * there immediately.
     */
    public abstract OCDNode copy();

    /** Copy the state every node shares, into a fresh node of the right type. */
    protected <T extends OCDNode> T copyInto(T n) {
        n.id = this.id;
        n.z = this.z;
        n.name = this.name;
        n.role = this.role;
        n.transform = this.transform;      // immutable
        n.clipId = this.clipId;
        n.alpha = this.alpha;
        n.blend = this.blend;
        n.fillCmyk = this.fillCmyk;        // immutable
        n.strokeCmyk = this.strokeCmyk;
        return n;
    }

    // ── traversal ──────────────────────────────────────────────────────────────
    /** This node and all its descendants, pre-order (paint order). A leaf yields only itself;
     *  {@link OCDGroup} overrides to include its subtree. The one place tree-walking lives:
     *  callers filter/map instead of re-coding the {@code instanceof OCDGroup} recursion.
     *  Examples: {@code node.stream().filter(OCDText.class::isInstance)}; for whole pages prefer
     *  {@link OCDPage#texts()} / {@link OCDPage#paths()} / {@link OCDPage#nodes()}. */
    public java.util.stream.Stream<OCDNode> stream() { return java.util.stream.Stream.of(this); }

    @Override public String toString() {
        return getClass().getSimpleName() + "[" + id + " z=" + z + (hasRole() ? " role=" + role : "") + "]";
    }
}
