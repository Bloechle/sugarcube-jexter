package sugarcube.jexter.ocd.model;

import sugarcube.jexter.core.JxCmyk;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxTransform;

/**
 * Letters that are painted and stand for no text: the halo, the shadow, the second strike a producer draws under a run
 * so that it stands out. The run it doubles says the words; an echo says none.
 *
 * <p>It is a node of its own, not a run with a flag: every reader of the text — analysis, search, projections, read-aloud —
 * takes {@link OCDText}s, and so passes an echo by with nothing to remember. Only what paints, and what removes ink
 * (redaction), has to know it.
 *
 * <p>What it paints is a run's: the font's glyphs by number, a paint, a place. {@link #run} holds it, its glyphs with no
 * character left; the node's own state (matrix, clip, alpha, blend, CMYK) IS that run's, so a painter hands it over whole.
 */
public final class OCDEcho extends OCDNode {

    private final OCDText run;
    private OCDText of;                                  // the run it doubles; null when that one is gone

    /** The echo painted as {@code painted} is: its place in the paint order, its state and its glyphs, without its words. */
    public OCDEcho(OCDText painted) {
        run = painted.copyState();
        run.name("").role(null);                              // what it is called is the node's to say
        for (OCDText.Glyph g : painted.glyphs()) if (!g.isBlank()) run.add(g.gid(), g.x(), "");
        z = painted.z();
        name = painted.name();
        role = painted.role();
    }

    /** What to paint. Never text: its glyphs carry no character. */
    public OCDText run() { return run; }

    /** The run that says what these letters say. An editor that moves or removes it takes its echoes along. */
    public OCDText of()          { return of; }
    public OCDEcho of(OCDText t) { of = t; return this; }

    @Override public JxTransform transform()              { return run.transform(); }
    @Override public OCDNode     transform(JxTransform t) { run.transform(t); return this; }
    @Override public String      clipId()                 { return run.clipId(); }
    @Override public OCDNode     clipId(String v)         { run.clipId(v); return this; }
    @Override public boolean     hasClip()                { return run.hasClip(); }
    @Override public float       alpha()                  { return run.alpha(); }
    @Override public OCDNode     alpha(float a)           { run.alpha(a); return this; }
    @Override public String      blend()                  { return run.blend(); }
    @Override public OCDNode     blend(String b)          { run.blend(b); return this; }
    @Override public boolean     hasBlend()               { return run.hasBlend(); }
    @Override public JxCmyk      fillCmyk()               { return run.fillCmyk(); }
    @Override public OCDNode     fillCmyk(JxCmyk k)       { run.fillCmyk(k); return this; }
    @Override public JxCmyk      strokeCmyk()             { return run.strokeCmyk(); }
    @Override public OCDNode     strokeCmyk(JxCmyk k)     { run.strokeCmyk(k); return this; }

    @Override public JxRect bounds() { return run.bounds(); }

    @Override public OCDEcho copy() {
        OCDEcho e = new OCDEcho(run).of(of);
        e.id = id;
        e.z = z;
        e.name = name;
        e.role = role;
        return e;
    }
}
