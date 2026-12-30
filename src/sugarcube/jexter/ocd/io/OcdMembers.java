package sugarcube.jexter.ocd.io;

import sugarcube.jexter.core.JxColor;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxStringer;
import sugarcube.jexter.ocd.model.OCDAnnotation;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFormField;
import sugarcube.jexter.ocd.model.OCDMeta;
import sugarcube.jexter.ocd.model.OCDOutline;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDStructure;

import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * The {@code ocd/} JSON members of an OCD-EPUB — only what has NO home in the pages. Since
 * grammar v2 the SVG-OCD pages are self-contained (text, reading order, lines, links, boxes), so
 * the members reduce to {@code meta.json}, {@code outline.json}, {@code structures.json} (refs by
 * page + node id) and a sparse {@code annots.json} (PDF annotations and form fields).
 */
public final class OcdMembers {

    private OcdMembers() {}

    // ── annots member: ocd/annots.json (sparse — only pages that carry any) ──

    /** Non-paintable page payloads that have no SVG home: PDF annotations (notes, highlight
     *  quads) and form fields. Links are NOT here — they are native {@code <a>} in the pages. */
    public static String annotsJson(OCDDocument doc) {
        JxStringer js = new JxStringer(1024).obj().obj("pages");
        int index = 0;
        for (OCDPage p : doc.pages()) {
            int at = index++;
            if (p.annotations().isEmpty() && p.fields().isEmpty()) continue;
            // Keyed by POSITION, like every other member and like the reader that parses these keys
            // back (OCDVocab.pageId ↔ pageIndex). It used to key by the page's own id, which agrees
            // only for as long as nothing moves a page: the ids are minted positionally at import and
            // at read, so after a reorder a page carries the id of where it USED to be, and its
            // annotations and form fields were written onto whichever page now holds that id.
            // Measured on the rich fixture reversed: two fields and two annotations came back on the
            // wrong page while the link on the same page was right. One authority for "which page".
            js.obj(OCDVocab.pageId(at));
            js.arr("annots");
            for (OCDAnnotation a : p.annotations()) {
                js.obj().str("type", a.type().name().toLowerCase(Locale.ROOT));
                if (a.rect() != null)        rect(js, "rect", a.rect());
                if (a.color() != null)       js.str("color", new JxColor(a.color().argb()).hex());
                if (!a.author().isEmpty())   js.str("author", a.author());
                if (!a.modified().isEmpty()) js.str("modified", a.modified());
                if (!a.contents().isEmpty()) js.str("contents", a.contents());
                if (!a.quads().isEmpty()) {
                    js.arr("quads");
                    for (JxRect q : a.quads()) { js.arr().num(q.x()).num(q.y()).num(q.width()).num(q.height()).end(); }
                    js.end();
                }
                js.end();
            }
            js.end();
            js.arr("fields");
            for (OCDFormField f : p.fields()) {
                js.obj().str("type", f.type().name().toLowerCase(Locale.ROOT));
                if (f.rect() != null)            rect(js, "rect", f.rect());
                if (!f.name().isEmpty())         js.str("name", f.name());
                if (!f.value().isEmpty())        js.str("value", f.value());
                if (!f.defaultValue().isEmpty()) js.str("default", f.defaultValue());
                if (!f.onState().isEmpty())      js.str("on", f.onState());   // WHICH button of the group
                if (!f.options().isEmpty())      { js.arr("options"); for (String o : f.options()) js.str(o); js.end(); }
                if (f.readOnly())                js.bool("readonly", true);
                if (f.required())                js.bool("required", true);
                if (f.multiline())               js.bool("multiline", true);
                if (f.rotation() != 0)           js.num("rotate", f.rotation());
                if (f.align() != 0)              js.num("align", f.align());
                if (f.fontSize() != 0)           js.num("size", f.fontSize());
                if (f.textColor() != 0)          js.str("color", new JxColor(f.textColor()).hex());
                if (f.borderColor() != 0)        js.str("border", new JxColor(f.borderColor()).hex());
                if (f.backColor() != 0)          js.str("back", new JxColor(f.backColor()).hex());
                if (f.borderWidth() != 1)        js.num("borderWidth", f.borderWidth());
                if (f.maxLen() != 0)             js.num("maxlen", f.maxLen());
                if (f.hidden())                  js.bool("hidden", true);
                js.end();
            }
            js.end();
            js.end();
        }
        return js.end().end().toString();
    }

    /** True when {@link #annotsJson} would carry anything. */
    public static boolean hasAnnots(OCDDocument doc) {
        for (OCDPage p : doc.pages())
            if (!p.annotations().isEmpty() || !p.fields().isEmpty()) return true;
        return false;
    }

    // ── document members ─────────────────────────────────────────────────────────

    /** The output intent's ICC profile, a member of its own under {@code ocd/} — binary, so not in the JSON. */
    public static final String OUTPUT_INTENT_PROFILE = "output-intent.icc";

    /** {@code ocd/meta.json} (FORMAT §A2); {@code coverKey} is page 1's {@link OCDVocab#coverKey}, null when the
     *  container carries no cover that matches it. */
    public static String metaJson(OCDDocument doc, String coverKey) {
        OCDMeta m = doc.meta();
        JxStringer js = new JxStringer(512).obj()
                .str("format", "ocd-epub")
                .str("version", OCDVocab.VERSION);
        if (coverKey != null) js.str("cover", coverKey);
        if (doc.id() != null && !doc.id().isEmpty()) js.str("id", doc.id());
        if (doc.textSegmented() || doc.headingsDetected()) {
            js.obj("analysis");
            if (doc.textSegmented())    js.bool("textSegmented", true);
            if (doc.headingsDetected()) js.bool("headingsDetected", true);
            js.end();
        }
        if (!doc.layers().isEmpty()) {
            js.arr("layers");
            for (var l : doc.layers().values())
            {
                js.obj().str("id", l.id()).str("name", l.name()).bool("visible", l.visible()).num("order", (long) l.order());
                if (l.isRecognition()) {                 // FORMAT §B4b: a recognition layer, and how it was read
                    js.obj("ocr").str("engine", l.recognition().engine());
                    if (l.recognition().prep() != null) js.str("prep", l.recognition().prep());
                    js.end();
                }
                js.end();
            }
            js.end();
        }
        var oi = doc.outputIntent();
        if (oi != null) {                        // FORMAT §A2: what the device colours mean; the profile rides beside
            js.obj("outputIntent").str("subtype", oi.subtype());
            str(js, "conditionId", oi.conditionId());
            str(js, "condition", oi.condition());
            str(js, "info", oi.info());
            str(js, "registry", oi.registry());
            if (oi.profile() != null) js.str("profile", OUTPUT_INTENT_PROFILE).num("components", (long) oi.components());
            js.end();
        }
        str(js, "title", m.title());
        if (!m.authors().isEmpty()) { js.arr("authors"); for (String a : m.authors()) js.str(a); js.end(); }
        str(js, "subject", m.subject());
        if (!m.keywords().isEmpty()) { js.arr("keywords"); for (String k : m.keywords()) js.str(k); js.end(); }
        str(js, "creator", m.creator());
        str(js, "producer", m.producer());
        str(js, "language", m.language());
        str(js, "created", m.created());
        str(js, "modified", m.modified());
        if (!m.custom().isEmpty()) {
            js.obj("custom");
            for (Map.Entry<String, String> e : m.custom().entrySet()) js.str(e.getKey(), e.getValue());
            js.end();
        }
        return js.end().toString();
    }

    public static String outlineJson(OCDDocument doc) {
        JxStringer js = new JxStringer(1024).obj();
        js.arr("bookmarks");
        for (OCDOutline o : doc.outline()) bookmark(js, o);
        js.end();
        return js.end().toString();
    }

    private static void bookmark(JxStringer js, OCDOutline o) {
        js.obj().str("title", o.title() != null ? o.title() : "");
        if (o.hasDestination()) js.str("page", OCDVocab.pageId(o.pageIndex()));
        if (o.hasY())           js.num("y", o.y());
        js.arr("children");
        for (OCDOutline c : o.children()) bookmark(js, c);
        js.end();
        js.end();
    }

    public static String structuresJson(OCDDocument doc) {
        Map<String, List<String>> dissolved = dissolved(doc);
        JxStringer js = new JxStringer(8192);
        js.obj();
        if (doc.defaultStructureId() != null) js.str("default", doc.defaultStructureId());
        js.arr("structures");
        for (OCDStructure s : doc.structures()) {
            js.obj()
              .str("id", s.id() == null ? "" : s.id())
              .str("label", s.label())
              .str("source", s.source().name().toLowerCase(Locale.ROOT))
              .str("by", s.by());
            if (s.at() > 0)             js.num("at", s.at());
            if (!s.how().isEmpty())     js.str("how", s.how());
            if (!s.purpose().isEmpty()) js.str("purpose", s.purpose());
            if (s.root() != null)       struct(js, "root", s.root(), dissolved);
            js.end();
        }
        js.end();
        js.end();
        return js.toString();
    }

    /** page + id of every graphic the page writer dissolves ({@link SvgOcdWriter#dissolves}) → the ids it
     *  writes in its place: a ref to it would dangle in the container, so it is written as refs to those. */
    private static Map<String, List<String>> dissolved(OCDDocument doc) {
        Map<String, List<String>> out = new java.util.HashMap<>();
        for (int pi = 0; pi < doc.pageCount(); pi++) {
            int page = pi;
            doc.page(pi).nodes().filter(SvgOcdWriter::dissolves).forEach(g -> out.put(refKey(page, g.id()),
                    SvgOcdWriter.spliceGraphics(((sugarcube.jexter.ocd.model.OCDGraphic) g).children()).stream()
                            .map(sugarcube.jexter.ocd.model.OCDNode::id).filter(java.util.Objects::nonNull).toList()));
        }
        return out;
    }

    private static String refKey(int page, String id) { return page + "\u0000" + id; }

    private static void struct(JxStringer js, String key, OCDStructNode s, Map<String, List<String>> dissolved) {
        (key == null ? js.obj() : js.obj(key)).str("type", s.type().name().toLowerCase(Locale.ROOT));
        if (s.level() > 0)                            js.num("level", (long) s.level());
        if (s.colSpan() > 1)                          js.num("colspan", (long) s.colSpan());
        if (s.rowSpan() > 1)                          js.num("rowspan", (long) s.rowSpan());
        if (s.ordered())                              js.bool("ordered", true);
        if (s.header() != OCDStructNode.HeaderKind.NONE)  js.str("header", s.header().name().toLowerCase(Locale.ROOT));
        if (!s.text().isEmpty())                      js.str("text", s.text());
        if (!s.lang().isEmpty())                      js.str("lang", s.lang());
        if (!s.alt().isEmpty())                       js.str("alt", s.alt());
        if (!s.math().isEmpty())                      js.str("math", s.math());
        if (!s.refs().isEmpty()) {
            js.arr("refs");
            for (OCDStructNode.Ref r : s.refs())
                for (String id : dissolved.getOrDefault(refKey(r.page(), r.nodeId()), List.of(r.nodeId())))
                    js.obj().str("page", OCDVocab.pageId(r.page())).str("node", id).end();
            js.end();
        }
        if (!s.children().isEmpty()) {
            js.arr("children");
            for (OCDStructNode c : s.children()) struct(js, null, c, dissolved);
            js.end();
        }
        js.end();
    }

    // ── helpers ─────────────────────────────────────────────────────────────────

    private static void rect(JxStringer js, String key, JxRect r) {
        js.arr(key).num(r.x()).num(r.y()).num(r.width()).num(r.height()).end();
    }

    private static void str(JxStringer js, String key, String v) {
        if (v != null && !v.isEmpty()) js.str(key, v);
    }
}
