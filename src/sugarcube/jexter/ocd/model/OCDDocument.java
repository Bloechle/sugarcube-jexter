package sugarcube.jexter.ocd.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The document model: ordered {@link OCDPage}s plus the document-scoped shared
 * resources — fonts (by name), image bytes (by ref), and the layer registry —
 * and metadata. Pages own their own clip tables; everything else shared lives
 * here.
 *
 * <p>Fully self-contained: once built it has no dependency on PDFBox, so it can
 * be projected to EPUB, PDF, an AI format, or serialized to the OCD-EPUB working format.
 */
public final class OCDDocument {

    private String id;

    private final List<OCDPage>          pages    = new ArrayList<>();
    private final OCDMeta                 meta     = new OCDMeta();
    private final Map<String, OCDFont>   fonts    = new LinkedHashMap<>();  // name → font
    private final Map<String, byte[]>    images   = new LinkedHashMap<>();  // ref  → bytes (png/jpg)
    private final Map<String, byte[]>    media    = new LinkedHashMap<>();  // ref  → bytes (mp3/mp4)
    private final Map<String, OCDLayer>  layers   = new LinkedHashMap<>();  // id   → layer
    private final List<OCDOutline>       outline  = new ArrayList<>();      // bookmark tree (top-level items)
    private final List<OCDStructure>     structures = new ArrayList<>();    // logical structures (each a tree of refs); may be several
    private String                        defaultStructureId;                // id of the structure exporters/viewer use by default
    private boolean                       textSegmented;                     // analysis provenance: text segmentation (paragraphs/lines) was performed
    private boolean                       headingsDetected;                  // analysis provenance: heading/hierarchy detection was performed

    public OCDDocument()          { this.id = UUID.randomUUID().toString().substring(0, 8); }
    public OCDDocument(String id) { this.id = id; }

    public String      id()           { return id; }
    public OCDDocument id(String v)   { this.id = v; return this; }

    // ── pages ──────────────────────────────────────────────────────────────────
    public OCDDocument add(OCDPage page) { if (page != null) pages.add(page); return this; }
    public List<OCDPage> pages()          { return pages; }
    public int           pageCount()      { return pages.size(); }
    public OCDPage       page(int i)      { return (i >= 0 && i < pages.size()) ? pages.get(i) : null; }

    // ── metadata ────────────────────────────────────────────────────────────────
    public OCDMeta meta() { return meta; }

    // ── fonts (document-scoped) ───────────────────────────────────────────────
    public OCDDocument add(OCDFont font) {
        if (font != null && font.id() != null) fonts.put(font.id(), font);
        return this;
    }
    public OCDFont font(String id)           { return id == null ? null : fonts.get(id); }
    public Map<String, OCDFont> fonts()      { return fonts; }

    /** Resolve a font reference: by id (the normal case), tolerant of a stale name match. */
    public OCDFont findFont(String ref) {
        if (ref == null) return null;
        OCDFont f = fonts.get(ref);
        if (f != null) return f;
        for (OCDFont g : fonts.values()) if (ref.equals(g.name())) return g;   // fallback: descriptive name
        return null;
    }

    // ── output intent (document resource) ───────────────────────────────────────
    private OCDOutputIntent outputIntent;
    /** The printing condition the document's device colours were prepared for — see {@link OCDOutputIntent}. */
    public OCDOutputIntent outputIntent()                  { return outputIntent; }
    public OCDDocument     outputIntent(OCDOutputIntent v) { this.outputIntent = v; return this; }

    // ── cover (container resource) ──────────────────────────────────────────────
    // The EPUB cover is page 1 rasterized. Rendering the model read back is not pixel-identical to
    // rendering the import (the export rounds to 4 decimals), so a re-export reuses the cover it read, or
    // write(read(x)) = x breaks on one member. A copy is only true while page 1 is: every model operation
    // that changes pages calls dropCover() — a redacted document once shipped its unredacted first page.
    // The key is the container's own proof of the same fact (FORMAT §A2 "cover"): what page-1 member the
    // cover was rasterized from, so an edit made OUTSIDE the engine (Prism's editor) is caught on read too.
    private byte[] cover;
    private String coverKey;
    /** The cover read back, and the {@code meta.json} key that proved it still matched its page. */
    public OCDDocument cover(byte[] jpg, String key) { this.cover = jpg; this.coverKey = key; return this; }
    public byte[]      cover()           { return cover; }
    public String      coverKey()        { return coverKey; }
    /** Page 1 may have changed: the next write rasterizes a fresh cover. */
    public OCDDocument dropCover()       { this.cover = null; this.coverKey = null; return this; }

    // ── images (document-scoped) ────────────────────────────────────────────────
    private int imageSeq = 0;
    /** Allocate a document-scoped image resource name, {@code img_0001.png}, that no image holds yet. A
     *  document read back already holds names its counter never saw: allocating blindly once handed the
     *  redactor {@code img_0001.png} again, and it overwrote an image other pages still painted. */
    public String newImageRef(String ext) { return fresh("img", ext, images, () -> ++imageSeq); }

    public OCDDocument addImage(String ref, byte[] data) {
        images.put(ref, data);
        imageByBytes.putIfAbsent(java.nio.ByteBuffer.wrap(data), ref);
        return this;
    }

    /** Store an image resource ONCE: bytes the document already holds give back the name they are held under,
     *  else a fresh name ({@link #newImageRef}). A logo or a background drawn on every page is one resource
     *  painted many times — every page's own copy multiplied a book's pictures (one course: 324 images for 46
     *  pictures, 4.2 MB for 0.6). Content-addressed by the bytes themselves, so two images are one only when
     *  they are the same file; a node is changed by a fresh resource, never in place (the redactor's way). */
    public String storeImage(String ext, byte[] data) {
        String held = imageByBytes.get(java.nio.ByteBuffer.wrap(data));
        if (held != null && java.util.Arrays.equals(images.get(held), data)) return held;
        String ref = newImageRef(ext);
        addImage(ref, data);
        return ref;
    }
    /** Every picture resource a page shows: an image's, its mask's, a poster's. */
    public java.util.Set<String> shownImages() {
        var refs = new java.util.HashSet<String>();
        for (OCDPage p : pages) p.nodes().forEach(n -> {
            if (n instanceof OCDImage im) { refs.add(im.resourceRef()); refs.add(im.maskRef()); }
            else if (n instanceof OCDVideo v) refs.add(v.poster());
        });
        return refs;
    }

    /** Let go of the pictures that were {@code shown} and no page shows any more. An EPUB ships every resource, so what
     *  removes a page or paints a picture anew owes this: a redacted photograph went out whole beside its copy. A
     *  resource no page ever showed is not judged (a passenger another tool placed). */
    public void dropUnseen(java.util.Set<String> shown) {
        var gone = new java.util.HashSet<>(shown);
        gone.removeAll(shownImages());
        images.keySet().removeAll(gone);
    }

    private final Map<java.nio.ByteBuffer, String> imageByBytes = new java.util.HashMap<>();
    public byte[]      image(String ref)                 { return images.get(ref); }
    public Map<String, byte[]> images()                  { return images; }

    // ── media: embedded audio / video resources (document-scoped) ────────────────
    private int audioSeq = 0, videoSeq = 0;
    /** Allocate a media resource name no member holds yet: {@code audio_0001.mp3}. */
    public String newAudioRef(String ext) { return fresh("audio", ext, media, () -> ++audioSeq); }
    /** Allocate a media resource name no member holds yet: {@code video_0001.mp4}. */
    public String newVideoRef(String ext) { return fresh("video", ext, media, () -> ++videoSeq); }

    private static String fresh(String prefix, String ext, Map<String, byte[]> taken, java.util.function.IntSupplier next) {
        String ref;
        do ref = String.format(Locale.ROOT, "%s_%04d.%s", prefix, next.getAsInt(), ext); while (taken.containsKey(ref));
        return ref;
    }

    public OCDDocument addMedia(String ref, byte[] data) { media.put(ref, data); return this; }
    public byte[]      media(String ref)                 { return media.get(ref); }
    public Map<String, byte[]> media()                   { return media; }

    // ── passengers: members the model does NOT own ──────────────────────────────

    /** Container members this model has no idea about, kept verbatim and written back at the same
     *  path: a viewer's sidecar ({@code prism/augment.json}), a house metadata file, anything a tool
     *  put beside the model.
     *
     *  <p>Without this a round trip is LOSSY for everything but the model itself — the client had to
     *  bypass the engine to keep its own edits, which is the sort of exception that quietly becomes
     *  the rule. The document owns what it understands; it CARRIES the rest.
     *
     *  <p>Keys are relative to the OPF directory ({@code prism/augment.json}), never absolute zip
     *  names, so a container read at one OPF root writes back at another without surprise. */
    private final Map<String, byte[]> passengers = new LinkedHashMap<>();
    public OCDDocument addPassenger(String path, byte[] data) { passengers.put(path, data); return this; }
    public Map<String, byte[]> passengers()                   { return passengers; }

    // ── layers (document-scoped registry) ────────────────────────────────────────
    public OCDDocument add(OCDLayer layer) { if (layer != null) layers.put(layer.id(), layer); return this; }
    public OCDLayer    layer(String id)    { return id == null ? null : layers.get(id); }

    /** {@code n} is the content of a layer switched off: no reader shows it, so no projection paints
     *  it or reads it out — the one rule the renderer, the writers and {@link OCDIndex} share. The
     *  OCD-EPUB keeps it, layer and state, so a viewer can switch it on. */
    public boolean hides(OCDNode n) {
        return n instanceof OCDLayerContent lc && layer(lc.layerId()) != null && !layer(lc.layerId()).visible();
    }
    public Map<String, OCDLayer> layers()  { return layers; }

    // ── outline (bookmark tree) ──────────────────────────────────────────────
    public OCDDocument addOutline(OCDOutline o) { if (o != null) outline.add(o); return this; }
    public List<OCDOutline> outline()           { return outline; }

    // ── logical structure tree ───────────────────────────────────────────────
    public OCDStructNode   structure()              { OCDStructure d = defaultStructure(); return d == null ? null : d.root(); }  // default tree (convenience)
    public List<OCDStructure> structures()      { return structures; }
    public OCDDocument addStructure(OCDStructure s) { if (s != null) { structures.add(s); if (defaultStructureId == null) defaultStructureId = s.id(); } return this; }
    public OCDStructure structureById(String id){ if (id != null) for (OCDStructure s : structures) if (id.equals(s.id())) return s; return null; }
    public OCDStructure defaultStructure()      { OCDStructure s = structureById(defaultStructureId); return s != null ? s : (structures.isEmpty() ? null : structures.get(0)); }
    public String      defaultStructureId()     { return defaultStructureId; }
    public OCDDocument defaultStructureId(String id) { this.defaultStructureId = id; return this; }

    // ── analysis provenance: which heuristic passes the document has been through ──
    /** Whether text segmentation (paragraphs/lines) has been performed on this document. */
    public boolean     textSegmented()              { return textSegmented; }
    public OCDDocument textSegmented(boolean v)     { this.textSegmented = v; return this; }
    /** Whether heading/hierarchy detection has been performed on this document. */
    public boolean     headingsDetected()           { return headingsDetected; }
    public OCDDocument headingsDetected(boolean v)  { this.headingsDetected = v; return this; }

    @Override public String toString() {
        return "OCDDocument[" + id + ", " + pages.size() + " pages, "
                + fonts.size() + " fonts, " + images.size() + " images, " + layers.size() + " layers]";
    }
}
