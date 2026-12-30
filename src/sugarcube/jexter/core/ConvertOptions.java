package sugarcube.jexter.core;


import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;

/**
 * The configuration of a conversion, from the source document to any artifact.
 *
 * <p>It lives in {@code core} because it is what every layer reads: the importer, the analysis passes,
 * every projection, and the hosts that render its controls. Sitting in {@code convert} it forced the two
 * analysis classes that need it to import UPWARDS — the only two backward edges in the whole dependency
 * graph. Configuration is a primitive here, not a stage's private business.
 *
 * <p>Each option is a self-describing {@link Opt} (stable key + UI metadata + typed default +
 * {@link Group}), registered in {@link #ALL}. UIs (Prism, PDFInspector) iterate {@code ALL} to
 * render controls generically — no per-option UI code — and may section them by {@code group};
 * values cross the {@code /api} boundary through the {@code String}-map (de)serialization.
 *
 * <p>Adding a setting = add one {@code Opt} constant (with its group) and list it in {@code ALL};
 * nothing else changes in the importer plumbing or the UI wiring. Behaviour lives elsewhere — the
 * analysis groups map onto the render-neutral passes in {@code sugarcube.jexter.ocd.analysis};
 * this class is only the introspectable configuration façade.
 */
public final class ConvertOptions {

    public enum Type { BOOL, INT, DOUBLE, STRING }

    /** UI section a setting belongs to: the conversion mechanics, one of the analysis facets,
     *  or the per-target export/projection settings consumed by the {@code write.*} writers. */
    public enum Group { CONVERSION, STRUCTURE, TEXT, METADATA, EXPORT }

    /** A self-describing, typed option: stable {@code key}, UI {@code label}/{@code help}, default, group. */
    public record Opt<T>(String key, String label, String help, Type type, T def, Group group) {}

    // ── CONVERSION — import & render mechanics (fidelity / output) ───────────────
    public static final Opt<Boolean> MERGE_GLYPH_CLIPS = new Opt<>(
            "mergeGlyphClips",
            "Merge per-glyph auto-clips",
            "Drops clips applied letter by letter (identical rendering, cleaner model). "
                    + "Disable to keep the faithful raw model (one run per clipped glyph).",
            Type.BOOL, Boolean.TRUE, Group.CONVERSION);

    public static final Opt<Boolean> RASTERIZE_GROUPS = new Opt<>(
            "rasterizeGroups",
            "Rasterize composited groups",
            "When a transparency group must be composited as a unit (a blend mode or opacity < 1), "
                    + "render it once to an image instead of applying the blend to every path (which "
                    + "over-darkens overlapping areas). Disable to keep the vector model (lower fidelity "
                    + "on dense facets, vector re-export).",
            Type.BOOL, Boolean.TRUE, Group.CONVERSION);

    public static final Opt<Integer> GROUP_RASTER_DPI = new Opt<>(
            "groupRasterDpi",
            "Group rasterization resolution (dpi)",
            "Resolution of the images produced for rasterized composited groups.",
            Type.INT, 300, Group.CONVERSION);

    public static final Opt<Integer> IMAGE_DPI = new Opt<>(
            "imageDpi",
            "Image resolution (dpi)",
            "Resolution an imported image (PNG, JPEG, TIFF) is taken to have: it sets the page size, "
                    + "pixels \u00d7 72 / dpi points. Only read when the source is an image.",
            Type.INT, 300, Group.CONVERSION);

    public static final Opt<Integer> OCR_PAGES = new Opt<>(
            "ocrPages",
            "Picture pages to read",
            "How many pages of a PDF that are pictures (a scan, with no text of their own) the bound OCR engine "
                    + "may read. Whole or nothing: a document with more of them than that keeps its pictures "
                    + "unread, and so does every document at 0, the default \u2014 a page read can be a page paid "
                    + "for. An image source is always read.",
            Type.INT, 0, Group.CONVERSION);

    public static final Opt<String> OCR_PREP = new Opt<>(
            "ocrPrep",
            "OCR preparation",
            "What a picture goes through before the OCR engine reads it: "
                    + "\"zigzag-gray\" (ZigZag background removal — uneven lighting, shadows and printed "
                    + "backgrounds flattened, the ink kept in its grey levels, with a window sized from the image), or "
                    + "\"zigzag-gray-despeckle\" (the same, then ink specks too small to be text removed). "
                    + "Empty = the picture as is. Only the engine's input changes: the page keeps the original "
                    + "picture, and the recognition layer states the preparation.",
            Type.STRING, "", Group.CONVERSION);

    public static final Opt<String> OCR_TEXT = new Opt<>(
            "ocrText",
            "Recognized text",
            "What becomes of the words the OCR engine reads: \"invisible\" (the "
                    + "picture is the page, the words lie over it as invisible text — searchable and selectable, "
                    + "the document exactly as photographed), or \"redrawn\" (each word read with confidence is "
                    + "erased from the picture and drawn again as real text in a sans-serif face — sharp at any "
                    + "zoom and in print; logos, signatures and words read with doubt keep their pixels, and a "
                    + "picture left with no ink is dropped). A misread word is VISIBLE when redrawn.",
            Type.STRING, "invisible", Group.CONVERSION);

    public static final Opt<String> OCR_LANG = new Opt<>(
            "ocrLang",
            "OCR language",
            "Language hint for the OCR engine, in the engine's own vocabulary "
                    + "(e.g. \"fra+deu\" for Tesseract). Empty = the engine's default.",
            Type.STRING, "", Group.CONVERSION);

    public static final Opt<Boolean> RENDER_ANNOTATIONS = new Opt<>(
            "renderAnnotations",
            "Render annotation layer",
            "Paint the page annotation layer — review markup (highlights, underlines, strike-outs, "
                    + "notes, free text) and form-field widgets — on top of the content when rendering and "
                    + "projecting to SVG/EPUB. The annotations are always captured in the model; this only "
                    + "controls their display. Disable to see the bare content (handy for debugging).",
            Type.BOOL, Boolean.TRUE, Group.CONVERSION);

    // ── STRUCTURE — layout, tables, vector grouping, reading order ───────────────
    public static final Opt<Boolean> STRUCTURE = new Opt<>(
            "structure",
            "Detect text structure (paragraphs/lines)",
            "Group the page's text runs into a paragraph → line → run hierarchy from their "
                    + "geometry. Purely structural (rendering is identical); the logical layer the "
                    + "structured format builds on. Disable to keep the flat run list.",
            Type.BOOL, Boolean.TRUE, Group.STRUCTURE);

    public static final Opt<Boolean> DETECT_HEADERS = new Opt<>(
            "detectHeaders",
            "Detect headers & footers",
            "Tag running heads, feet and page numbers: the lines at the edge of a page that come back on the next "
                    + "page of the same side. They stay on the page and leave the text.",
            Type.BOOL, Boolean.TRUE, Group.STRUCTURE);

    public static final Opt<Boolean> IGNORE_TAGS = new Opt<>(
            "ignoreTags",
            "Ignore the PDF tag structure",
            "Skip the PDF/UA structure tree even when the PDF is tagged: navigation and heading "
                    + "detection fall back to the bookmarks (then the heuristic), and the outline "
                    + "alignment works from those instead. The escape hatch for badly tagged PDFs \u2014 "
                    + "the document read without trusting its tags.",
            Type.BOOL, Boolean.FALSE, Group.STRUCTURE);

    public static final Opt<Boolean> GRAPHICS = new Opt<>(
            "graphics",
            "Group vector graphics",
            "Cluster contiguous vector paths that form one drawing into a graphic node (logos, charts), "
                    + "leaving page furniture (frames, rules, backgrounds) loose. Structural only "
                    + "(rendering identical). Disable to keep the flat path list.",
            Type.BOOL, Boolean.TRUE, Group.STRUCTURE);

    public static final Opt<Boolean> RESTRUCTURE_TEXT = new Opt<>(
            "restructureText",
            "Restructure text (re-segment)",
            "Re-run text segmentation (paragraphs / lines) on an already-loaded document, without re-importing "
          + "a PDF. Used by Prism to restructure a standalone OCD-EPUB; off by default so loading one never "
          + "re-analyses it.",
            Type.BOOL, Boolean.FALSE, Group.STRUCTURE);

    public static final Opt<Boolean> RESTRUCTURE_HIERARCHY = new Opt<>(
            "restructureHierarchy",
            "Restructure hierarchy (re-detect headings)",
            "Re-run heading / hierarchy detection on an already-loaded document, without re-segmenting the text "
          + "or re-importing a PDF. Used by Prism to restructure a standalone OCD-EPUB; off by default.",
            Type.BOOL, Boolean.FALSE, Group.STRUCTURE);

    public static final Opt<Boolean> GENERATE_OUTLINE = new Opt<>(
            "generateOutline",
            "Generate a heuristic outline",
            "Force the heuristic HEADING/PARAGRAPH detection even when the document already carries its own "
          + "structure (a PDF/UA tag tree or a resolved bookmark outline). When off (default), the heuristic "
          + "runs only for documents with no native structure of their own. The 'Generate outline' button sets "
          + "this; the generated outline is added alongside the existing one (it is never replaced).",
            Type.BOOL, Boolean.FALSE, Group.STRUCTURE);

    public static final Opt<String> STYLE_ROLES = new Opt<>(
            "styleRoles",
            "Style roles",
            "Rules that give a text style its role, over the heuristic: 'selector=role' separated by ';', the first "
          + "match deciding. A selector holds conditions on a block's dominant style, all of which must hold: a size "
          + "(14pt, or 12-16pt), bold or regular, italic or upright, font:name (part of the font's name), #rrggbb, or "
          + "* for any block. A role is h1 to h6, p (body text, never a heading), skip (no part of the text) or auto "
          + "(the heuristic judges). Example: '18pt bold=h1; #1f4e79 11pt=h2; 7pt=skip'. The rules ARE the structure: "
          + "a block no rule names is body text ('*=auto' last lets the heuristic judge them), and their tree becomes "
          + "the document's own, over a tag tree or bookmarks. The 'styles' target lists the document's styles, a "
          + "selector each, and the present verdict as rules to edit.",
            Type.STRING, "", Group.STRUCTURE);

    // ── METADATA — the document's own description, set by the caller over what the source says ──
    // Applied to the model before any projection (Conversion), so every target agrees: the OPF of the
    // EPUBs, the PDF's info, the OCD-EPUB. An empty value leaves the source's own untouched.
    public static final Opt<String> TITLE = new Opt<>(
            "title", "Title", "The document's title, in place of the source's.",
            Type.STRING, "", Group.METADATA);

    public static final Opt<String> AUTHORS = new Opt<>(
            "authors", "Authors", "The authors, separated by ';' — they replace the source's.",
            Type.STRING, "", Group.METADATA);

    public static final Opt<String> DESCRIPTION = new Opt<>(
            "description", "Description", "A short description of the document (PDF subject, EPUB dc:description).",
            Type.STRING, "", Group.METADATA);

    public static final Opt<String> PUBLISHER = new Opt<>(
            "publisher", "Publisher", "The publisher (EPUB dc:publisher).",
            Type.STRING, "", Group.METADATA);

    public static final Opt<String> IDENTIFIER = new Opt<>(
            "identifier", "Identifier", "The book's identifier, e.g. an ISBN (\"urn:isbn:978…\"): the EPUB's "
                    + "dc:identifier in place of the one derived from the content.",
            Type.STRING, "", Group.METADATA);

    public static final Opt<String> LANGUAGE = new Opt<>(
            "language", "Language", "The document's language as a BCP-47 tag (\"fr\", \"en-GB\").",
            Type.STRING, "", Group.METADATA);

    public static final Opt<String> RIGHTS = new Opt<>(
            "rights", "Rights", "The rights statement (EPUB dc:rights).",
            Type.STRING, "", Group.METADATA);

    // ── EXPORT — per-target projection settings consumed by the write.* writers ──
    public static final Opt<Boolean> NAV_PER_PAGE = new Opt<>(
            "navPerPage",
            "One navigation entry per page (EPUB)",
            "Give every page an entry in the fixed-layout EPUB's navigation: the document's own "
                    + "contents (its bookmarks, else its headings), and a plain \"Page N\" for each page none "
                    + "of them opens, nested under the entry before it — every page one tap away in a reader "
                    + "that navigates by its table of contents. Off, the nav holds the contents alone; the "
                    + "page-list reaches every page either way. Affects the fixed-layout EPUB only; the model "
                    + "and every other projection are untouched.",
            Type.BOOL, Boolean.TRUE, Group.EXPORT);

    public static final Opt<Boolean> DETECT_LINKS = new Opt<>(
            "detectLinks",
            "Link the addresses written in the text",
            "Make every e-mail address and web address written in the text (\"name@site.ch\", "
                    + "\"www.site.ch\", \"https://…\") a link over its words, for every target — where the "
                    + "source has no link there already. The words and the page are untouched; only links are added.",
            Type.BOOL, Boolean.FALSE, Group.EXPORT);

    public static final Opt<Integer> IMAGE_MAX_DPI = new Opt<>(
            "imageMaxDpi",
            "Picture resolution, at most (EPUB, HTML)",
            "For the reading targets (both EPUBs, HTML): no picture keeps more pixels than this resolution "
                    + "needs at the largest size the document shows it — a 600 dpi scan shown two inches wide "
                    + "becomes what a screen needs. 200 by default — a tablet's sharpness at a full page; 0 keeps "
                    + "every picture as it is, and a PDF or an OCD-EPUB always does.",
            Type.INT, 200, Group.EXPORT);

    public static final Opt<Integer> IMAGE_QUALITY = new Opt<>(
            "imageQuality",
            "Photograph quality, JPEG (EPUB, HTML)",
            "For the reading targets: an opaque photograph is written as a JPEG of this quality, 1 to 100 (85 by "
                    + "default); a picture with transparency, or a graphic (a diagram, text, a logo: few colours in "
                    + "flat areas), stays lossless. A picture is only ever replaced by fewer bytes. 0 keeps the source's "
                    + "encoding; a PDF or an OCD-EPUB always does.",
            Type.INT, 85, Group.EXPORT);

    public static final Opt<String> LOOK = new Opt<>(
            "look",
            "Look (reflowable EPUB, HTML)",
            "How the reflowable book reads, over one markup: \"original\" (the book's own identity, measured on its "
                    + "pages: its face's class, its heading scale and colour, indented or spaced paragraphs, justified or "
                    + "not), \"book\" (a novel's page: Literata, justified, indented), \"clean\" (a screen's: Inter, ragged, "
                    + "spaced) or \"editorial\" (a magazine's: Literata under Inter headings, a standfirst, wide figures). "
                    + "The reflowable EPUB embeds the fonts its look reads in, cut down to the book's characters; the reading "
                    + "system keeps the text's size, the margins and the paper. Every look is in the stylesheet: a reader "
                    + "switches by the root's data-jx-look.",
            Type.STRING, "original", Group.EXPORT);

    public static final Opt<Integer> PAGE = new Opt<>(
            "page",
            "Page (SVG)",
            "0-based page index for the single-page SVG projection. Ignored by whole-document "
                    + "targets (PDF, EPUB, HTML, Markdown), which always cover every page.",
            Type.INT, 0, Group.EXPORT);

    public static final Opt<Boolean> SELECTABLE = new Opt<>(
            "selectable",
            "Selectable text (PDF)",
            "Embed fonts and place real, copyable text in the PDF projection. Off = a pixel-exact "
                    + "outline facsimile (text not selectable). Only affects the PDF target.",
            Type.BOOL, Boolean.FALSE, Group.EXPORT);

    public static final Opt<Boolean> TAGGED = new Opt<>(
            "tagged",
            "Tagged PDF, PDF/UA-1 (PDF)",
            "Write the PDF tagged for accessibility (PDF/UA-1, ISO 14289-1): the document's structure becomes its "
                    + "tag tree (headings, paragraphs, lists, tables, figures with their alternate text, formulas, "
                    + "links), running heads, folios and decoration are marked as artifacts, and the catalog states "
                    + "the language, the title and the PDF/UA identification. Implies selectable text. The page "
                    + "paints exactly as without it. Only affects the PDF target.",
            Type.BOOL, Boolean.FALSE, Group.EXPORT);

    public static final Opt<Boolean> TEXT_LAYER = new Opt<>(
            "textLayer",
            "Accessible replica: a text layer (EPUB)",
            "Write the fixed-layout EPUB accessible: each page's picture is silent (hidden from assistive "
                    + "technology) under a text layer — the page's words as semantic HTML in reading order (headings, "
                    + "paragraphs, lists, tables, figures with their alternate text, formulas, links), each line over its "
                    + "glyphs — with the landmarks, a page-list to each page's break and the accessibility metadata. Off: "
                    + "each page is its picture alone, its text the picture's own. The page paints exactly as without it. "
                    + "Only affects the EPUB target.",
            Type.BOOL, Boolean.FALSE, Group.EXPORT);

    public static final Opt<String> DEFAULT_STRUCTURE = new Opt<>(
            "defaultStructure",
            "Default structure (export)",
            "Id of the structure every exporter treats as the document default (e.g. \"heuristic\", \"pdf\", "
                    + "\"model\", \"manual\"). When set and present in the document it becomes the default before "
                    + "writing — so HTML/EPUB/Markdown and the PDF outline project from it, and a re-saved "
                    + "the OCD-EPUB records it. Blank keeps the document's own default.",
            Type.STRING, "", Group.EXPORT);

    public static final Opt<String> PAGES = new Opt<>(
            "pages",
            "Page set (order / keep / insert)",
            "The pages the output holds, as the RESULT rather than a list of operations: \"1,4-6,2\" keeps "
                    + "those pages in that order, so an omission deletes, a repetition duplicates and the order "
                    + "reorders; \"+\" inserts a blank page. 1-based, like the redaction spec. Blank = every page, "
                    + "untouched. Applied after redaction, so a redaction spec always names the pages of the "
                    + "SOURCE document.",
            Type.STRING, "", Group.EXPORT);

    public static final Opt<String> REDACT = new Opt<>(
            "redact",
            "Redaction zones",
            "What to remove, applied to the model BEFORE any projection so every target agrees: "
                    + "\"audit\" takes the zones the redaction audit itself found, or an explicit "
                    + "\"page:x,y,w,h;…\" list in page space. Blank = no redaction. The engine refuses to "
                    + "write unless its own audit of the result is clean.",
            Type.STRING, "", Group.EXPORT);

    public static final Opt<String> REDACT_FILL = new Opt<>(
            "redactFill",
            "Redaction fill",
            "Colour of the box painted over a redacted zone, as #rrggbb or #rrggbbaa (alpha last). What the zone covered has "
                    + "left the document whatever the colour. Blank keeps each zone's own colour (an audited box "
                    + "keeps the one it had). Only read when redaction runs.",
            Type.STRING, "", Group.EXPORT);

    public static final Opt<String> MATCH = new Opt<>(
            "match",
            "Search pattern (zones)",
            "Java regular expression matched against the page text by the \"zones\" projection, which "
                    + "reports every hit in the audit's JSON shape — the zones a search would redact. "
                    + "Blank reports nothing.",
            Type.STRING, "", Group.EXPORT);

    public static final Opt<String> ADD_FONT = new Opt<>(
            "addFont",
            "Add a font to the document",
            "Path to a TrueType/OpenType file whose glyphs are added to the document's own font library, "
                    + "so a client can write text in it: the container carries the outlines (pages/fonts.svg), "
                    + "not the font program, exactly like every font the import produced. Which glyphs is "
                    + "\"addFontChars\" — a font is added for the characters you will type, not wholesale. "
                    + "Blank = no font added.",
            Type.STRING, "", Group.EXPORT);

    public static final Opt<String> ADD_FONT_CHARS = new Opt<>(
            "addFontChars",
            "Characters to take from it",
            "The characters \"addFont\" contributes, as a plain string — duplicates and characters the font "
                    + "does not map or does not outline are dropped. Blank takes printable ASCII, which is "
                    + "what a first \"write something here\" needs and costs a few KB rather than a megabyte.",
            Type.STRING, "", Group.EXPORT);

    public static final Opt<Boolean> REDACT_META = new Opt<>(
            "redactMeta",
            "Purge metadata (redaction)",
            "Strip all the document metadata when redacting: title, subject, authors, keywords. Without it, "
                    + "only what quotes the removed words goes. Only read when redaction runs.",
            Type.BOOL, Boolean.FALSE, Group.EXPORT);

    /** The single source of truth UIs iterate over, declared in {@link Group} order. */
    public static final List<Opt<?>> ALL = List.<Opt<?>>of(
            MERGE_GLYPH_CLIPS, RASTERIZE_GROUPS, GROUP_RASTER_DPI, IMAGE_DPI, OCR_PAGES, OCR_PREP, OCR_TEXT, OCR_LANG, RENDER_ANNOTATIONS,
            STRUCTURE, DETECT_HEADERS, IGNORE_TAGS,
            GRAPHICS, GENERATE_OUTLINE, STYLE_ROLES, RESTRUCTURE_TEXT, RESTRUCTURE_HIERARCHY,
            TITLE, AUTHORS, DESCRIPTION, PUBLISHER, IDENTIFIER, LANGUAGE, RIGHTS,
            NAV_PER_PAGE, DETECT_LINKS, IMAGE_MAX_DPI, IMAGE_QUALITY, LOOK, PAGE, PAGES, SELECTABLE, TAGGED, TEXT_LAYER, DEFAULT_STRUCTURE, REDACT, REDACT_FILL, REDACT_META, MATCH, ADD_FONT, ADD_FONT_CHARS);

    /** The options that name a FILE of the machine running the engine. The command line may set them;
     *  a request may not ({@link #fromRequest}) — over HTTP that path is the server's disk, never the
     *  client's, and the file would be read for whoever asked. A browser sends the font's bytes instead. */
    public static final Set<String> LOCAL = Set.of(ADD_FONT.key(), ADD_FONT_CHARS.key());

    // ── values (sparse: only overrides are stored; missing keys fall back to def) ─
    private final Map<String, Object> values = new LinkedHashMap<>();

    /** Where this conversion reports its progress. Not an {@link Opt}: it is a channel, not a setting —
     *  it has no key, no default to show in a UI and nothing to parse from a query string. It lives here
     *  because these options are the one object that already travels through every stage, which keeps the
     *  channel per conversion rather than global — see {@link JxProgress}. */
    private JxProgress.Sink progress = JxProgress.Sink.NONE;

    public static ConvertOptions defaults() { return new ConvertOptions(); }

    /** Bind the host that watches this conversion. Null unbinds. */
    public ConvertOptions progress(JxProgress.Sink sink) {
        this.progress = sink == null ? JxProgress.Sink.NONE : sink;
        return this;
    }

    /** Report one step — a {@link JxProgress#checkpoint} too. A host that fails never reaches the pipeline: it stops being told. */
    public void at(JxProgress.Stage stage, int done, int total, String detail) {
        JxProgress.checkpoint();
        try { progress.at(new JxProgress(stage, done, total, detail)); }
        catch (RuntimeException hostFailed) { progress = JxProgress.Sink.NONE; }
    }

    public void at(JxProgress.Stage stage, int done, int total) { at(stage, done, total, ""); }

    @SuppressWarnings("unchecked")
    public <T> T get(Opt<T> o) {
        return values.containsKey(o.key()) ? (T) values.get(o.key()) : o.def();
    }

    public <T> ConvertOptions set(Opt<T> o, T value) {
        values.put(o.key(), value);
        return this;
    }

    /**
     * The full {@code /api/options} response body, as one JSON string — the single serialization
     * every convert host answers with: {@code { options:[ {key,label,help,type,group,def} … ] } }.
     */
    public static String optionsJson() {
        StringBuilder b = new StringBuilder("{\"options\":[");
        for (int i = 0; i < ALL.size(); i++) {
            Opt<?> o = ALL.get(i);
            JxStringer js = new JxStringer().obj()
                    .str("key", o.key()).str("label", o.label()).str("help", o.help())
                    .str("type", o.type().name().toLowerCase(Locale.ROOT))
                    .str("group", o.group().name().toLowerCase(Locale.ROOT))
                    .bool("local", LOCAL.contains(o.key()));
            switch (o.type()) {
                case BOOL   -> js.bool("def", Boolean.TRUE.equals(o.def()));
                case INT    -> js.num("def", o.def() instanceof Number n ? n.longValue() : 0L);
                case DOUBLE -> js.num("def", o.def() instanceof Number n ? n.doubleValue() : 0.0);
                default     -> js.str("def", String.valueOf(o.def()));
            }
            b.append(js.end().toString());
            if (i < ALL.size() - 1) b.append(',');
        }
        return b.append("]}").toString();
    }

    // ── API boundary: string map ⇄ options (the command lines, the apps, an HTTP request) ─────────
    /** Every key of the registry found in {@code m}; a value that does not parse names its key. */
    public static ConvertOptions fromMap(Map<String, String> m) {
        ConvertOptions o = new ConvertOptions();
        if (m != null)
            for (Opt<?> opt : ALL) {
                String raw = m.get(opt.key());
                if (raw == null) continue;
                try { o.values.put(opt.key(), parse(opt.type(), raw)); }
                catch (NumberFormatException e) {
                    throw new IllegalArgumentException(opt.key() + ": \"" + raw + "\" is not a number");
                }
            }
        return o;
    }

    /** {@link #fromMap} for a command line: what is no option, or a switch that is neither {@code true} nor {@code false}, is refused —
     *  a mistyped one, passed over, once let a secret out. */
    public static ConvertOptions fromCommandLine(Map<String, String> m) {
        for (Map.Entry<String, String> e : m.entrySet()) {
            Opt<?> opt = ALL.stream().filter(o -> o.key().equals(e.getKey())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("unknown option --" + e.getKey()));
            if (opt.type() == Type.BOOL && !e.getValue().matches("(?i)true|false"))
                throw new IllegalArgumentException("--" + e.getKey() + "=" + e.getValue() + ": expected true or false");
        }
        return fromMap(m);
    }

    /** {@link #fromMap} for a request that came over a network: an option of {@link #LOCAL} is refused. */
    public static ConvertOptions fromRequest(Map<String, String> m) {
        if (m != null) for (String key : LOCAL)
            if (m.containsKey(key))
                throw new IllegalArgumentException(key + " names a file on the machine running the engine: a request cannot set it");
        return fromMap(m);
    }

    /** Every option's effective value (overrides + defaults) — ready to send to a UI. */
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Opt<?> opt : ALL) m.put(opt.key(), values.getOrDefault(opt.key(), opt.def()));
        return m;
    }

    private static Object parse(Type t, String v) {
        return switch (t) {
            case BOOL   -> Boolean.parseBoolean(v);
            case INT    -> Integer.parseInt(v.trim());
            case DOUBLE -> Double.parseDouble(v.trim());
            case STRING -> v;
        };
    }
}
