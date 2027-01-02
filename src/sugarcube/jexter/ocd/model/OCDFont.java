package sugarcube.jexter.ocd.model;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;

/**
 * A normalized document font: vector glyph outlines plus metrics, fully
 * self-contained (no binary font program). Compiled to a real {@code .otf} for
 * delivery; this is the editable in-memory pivot.
 *
 * <p><b>Keyed by glyph id, with a separate cmap.</b> Glyphs live in a {@code gid →
 * OCDGlyph} map; a separate {@code codepoint → gid} cmap maps text to glyphs.
 * This is deliberately the inverse of the old codepoint-keyed map: it lets
 * distinct glyphs that share a Unicode value (ligatures, small caps, alternates)
 * or have none (.notdef) coexist without overwriting each other.
 *
 * <p>Outlines and metrics are in normalized em units (1 em = 1); {@link OCDGlyph} derives its bounds
 * from its {@link sugarcube.jexter.core.JxPath}, at any time, including after a load.
 *
 * <p>Serialization (OCD-EPUB members / OTF compilation) lives in the writer layer, not here.
 */
public final class OCDFont {

    private String  id;                   // document-scoped resource id = slug, e.g. "CambriaMath" (run ref + file base)
    private String  name;                 // descriptive source name, e.g. "BCDEFG+TimesNewRoman"
    private String  family;
    private String  weight = "normal";    // "normal" | "bold"
    private String  style  = "normal";    // "normal" | "italic" | "oblique"
    private double  ascent     = 0.75;
    private double  descent    = -0.25;   // below the baseline, so NEGATIVE: Y-up, the PDF convention
    private double  capHeight  = 0.66;
    private double  xHeight    = 0.45;
    private double  spaceWidth = 0.25;
    private boolean embedded;

    private final Map<Integer, OCDGlyph> glyphs = new LinkedHashMap<>(); // gid → glyph
    private final Map<Integer, Integer>  cmap   = new LinkedHashMap<>(); // codepoint → gid
    private       Map<Integer, Integer>  reverseCmap;                    // gid → codepoint, built once on demand
    private       Map<Integer, Integer>  drawCodepoints;                 // gid → the codepoint that draws it, every glyph

    public OCDFont() {}
    public OCDFont(String name) { this.name = name; this.family = name; }

    // ── identity / style ─────────────────────────────────────────────────────
    public String  id()              { return id; }
    public OCDFont id(String v)      { this.id = v; return this; }
    public String  name()            { return name; }
    public OCDFont name(String n)    { this.name = n; bold = null; return this; }
    public String  family()          { return family; }
    public OCDFont family(String f)  { this.family = f; bold = null; return this; }
    public String  weight()          { return weight; }
    public OCDFont weight(String w)  { this.weight = w; bold = null; return this; }
    public String  style()           { return style; }
    public OCDFont style(String s)   { this.style = s; return this; }
    public boolean embedded()        { return embedded; }
    public OCDFont embedded(boolean e){ this.embedded = e; return this; }

    // ── metrics (em) ──────────────────────────────────────────────────────────
    public double ascent()     { return ascent; }
    public double descent()    { return descent; }
    public double capHeight()  { return capHeight; }
    public double xHeight()    { return xHeight; }
    public double spaceWidth() { return spaceWidth; }
    public OCDFont ascent(double v)     { this.ascent = v; return this; }
    /** In em, below the baseline, so negative (Y-up, the PDF convention). A positive value is taken as
     *  its magnitude: producers disagreed, and every compiled font with a positive one had its descender
     *  inverted (hhea positive, winDescent wrapped to ~65000). */
    public OCDFont descent(double v)    { this.descent = -Math.abs(v); return this; }
    public OCDFont capHeight(double v)  { this.capHeight = v; return this; }
    public OCDFont xHeight(double v)    { this.xHeight = v; return this; }
    public OCDFont spaceWidth(double v) { this.spaceWidth = v; return this; }

    // ── glyphs (keyed by gid) ──────────────────────────────────────────────────
    public OCDFont add(OCDGlyph g) {
        if (g != null) { glyphs.put(g.gid(), g); drawCodepoints = null; }   // every glyph gets a codepoint: a new one too
        return this;
    }
    /** A font BUILT character by character (a loaded TTF, a drawn hand): the next glyph id, its outline, and
     *  the cmap entry naming it — the one way the font builders add a glyph. */
    public OCDFont addChar(int codepoint, sugarcube.jexter.core.JxPath outline, double advance) {
        int gid = glyphs.keySet().stream().mapToInt(Integer::intValue).max().orElse(0) + 1;
        add(new OCDGlyph(gid, new String(Character.toChars(codepoint)), outline, advance));
        return map(codepoint, gid);
    }
    public OCDGlyph glyph(int gid)             { return glyphs.get(gid); }
    public boolean  hasGlyph(int gid)          { return glyphs.containsKey(gid); }
    public Map<Integer, OCDGlyph> glyphs()     { return glyphs; }
    public int      glyphCount()               { return glyphs.size(); }

    // ── cmap (codepoint → gid) ──────────────────────────────────────────────────
    /** Map a codepoint; the reverse table is rebuilt on its next use (a font gains entries after its first
     *  encode when text is written into it). */
    public OCDFont map(int codepoint, int gid) { cmap.put(codepoint, gid); reverseCmap = null; drawCodepoints = null; return this; }
    public Integer gidOf(int codepoint)        { return cmap.get(codepoint); }
    /** Read-only: every change goes through {@link #map}, which keeps {@link #reverseCmap} true. */
    public Map<Integer, Integer> cmap()        { return java.util.Collections.unmodifiableMap(cmap); }

    /**
     * Reverse of the cmap: gid → a codepoint the embedded OTF maps to that gid.
     * Encoding a glyph as text via this codepoint makes every surface that renders
     * through the OTF cmap (PDF {@code showText}, EPUB/SVG {@code <text>}) select the
     * correct glyph. Codepoints the format-4 cmap cannot carry (control chars ≤ 32, or
     * beyond the BMP) are excluded so callers fall back. Built once per font instance.
     */
    public Map<Integer, Integer> reverseCmap() {
        if (reverseCmap == null) {
            Map<Integer, Integer> m = new HashMap<>();
            for (Map.Entry<Integer, Integer> e : cmap.entrySet()) {
                int cp = e.getKey();
                if (cp > 32 && cp <= 0xFFFF) m.putIfAbsent(e.getValue(), cp);   // gid → codepoint
            }
            reverseCmap = m;
        }
        return reverseCmap;
    }

    /** Unicode's presentation forms of the Latin ligatures (U+FB00–FB06): the one codepoint a ligature glyph
     *  can be drawn by while its text stays the letters (NFKC folds ﬁ to fi). */
    private static final int LIGATURES_FROM = 0xFB00, LIGATURES_TO = 0xFB06;

    /**
     * gid → the codepoint that DRAWS the glyph through the compiled font, for EVERY glyph — what a writer that
     * paints text by codepoint (SVG and EPUB {@code <text>}) needs. The cmap names only the glyphs that ARE a
     * character; a ligature ("fi" in one glyph, as pdfTeX writes it), or a second glyph for a letter the cmap
     * already gives to another, has no codepoint of its own, and writing its letters instead draws OTHER
     * glyphs — « fi » came out as an « f » and a gap. So such a glyph gets, in this order: the codepoint of its
     * text when that is one character the cmap leaves free; the presentation form whose NFKC is its text
     * (U+FB01 for "fi"), when free; else the next free codepoint of the Private Use Area. The cmap's own entries
     * come first and are never moved; {@link #drawCmap()} is the same table forwards — the one the font
     * builders compile, so the codepoint a writer emits is the one the font maps.
     */
    public Map<Integer, Integer> drawCodepoints() {
        if (drawCodepoints == null) {
            Map<Integer, Integer> m = new HashMap<>(reverseCmap());
            java.util.Set<Integer> taken = new java.util.HashSet<>(cmap.keySet());
            int pua = 0xE000;
            for (int gid : new java.util.TreeSet<>(glyphs.keySet())) {
                if (m.containsKey(gid)) continue;
                String text = glyphs.get(gid).unicode();
                Integer cp = null;
                if (text != null && text.codePointCount(0, text.length()) == 1) {
                    int c = text.codePointAt(0);
                    if (c > 32 && c <= 0xFFFF && !taken.contains(c)) cp = c;
                }
                if (cp == null && text != null && text.length() > 1)
                    for (int c = LIGATURES_FROM; c <= LIGATURES_TO && cp == null; c++)
                        if (!taken.contains(c) && java.text.Normalizer.normalize(Character.toString(c), java.text.Normalizer.Form.NFKC).equals(text)) cp = c;
                if (cp == null) { while (taken.contains(pua)) pua++; cp = pua; }
                taken.add(cp);
                m.put(gid, cp);
            }
            drawCodepoints = m;
        }
        return drawCodepoints;
    }

    /** {@link #drawCodepoints()} forwards: codepoint → gid, the cmap plus a codepoint for every glyph it leaves
     *  out — what a compiled font maps. */
    public Map<Integer, Integer> drawCmap() {
        Map<Integer, Integer> m = new LinkedHashMap<>(cmap);
        for (Map.Entry<Integer, Integer> e : drawCodepoints().entrySet()) m.putIfAbsent(e.getValue(), e.getKey());
        return m;
    }

    // ── style helpers ───────────────────────────────────────────────────────────
    public boolean isBold() {
        if (bold == null) bold = saysBold();
        return bold;
    }
    private Boolean bold;                 // null = not read from the names yet: the analysis asks at every run
    private boolean saysBold() {
        return "bold".equalsIgnoreCase(weight)
                || (name != null && name.toLowerCase(Locale.ROOT).contains("bold"))
                || texBold(family) || texBold(name) || name != null && NAMED_BOLD.matcher(name).find();
    }

    /** What a face's name calls its bold without the word: URW's Times bold is {@code NimbusRomNo9L-Medi} — every LaTeX paper
     *  set in Times — and its families, as others, end their bold on {@code -Demi}, {@code -Heavy} or {@code -Black}. */
    private static final java.util.regex.Pattern NAMED_BOLD = java.util.regex.Pattern.compile("(?i)nimbus\\w*-medi|[-,](demi|heavy|black)");

    /** A TeX font's name says its series, and pdfLaTeX writes no {@code /FontWeight}: in Karl Berry's scheme
     *  (Computer Modern, the EC and cm-super fonts) the letters between the family and the design size carry
     *  « b » (bold: {@code CMB10}, {@code CMBXTI10}, {@code SFBI1095}), « bx » (bold extended: {@code CMSSBX10}),
     *  « rb » ({@code ECRB}) or « sx » (sans bold extended: {@code SFSX1440}), and math's {@code CMMIB}.
     *  « br » is CM Bright, a family, not a series. A convention of the fonts' names, not a lexicon of the text. */
    private static final java.util.regex.Pattern TEX = java.util.regex.Pattern.compile("(?:[A-Z]{6}\\+)?(cm|ec|tc|sf)([a-z]+)\\d+", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** A TeX math font — Computer Modern's math italic, symbols and extension ({@code CMMI10}, {@code CMSY10},
     *  {@code CMEX10}, {@code CMBSY10}) or the AMS and Euler faces ({@code MSAM10}, {@code MSBM10}, {@code EUFM10}):
     *  its italic is notation, never emphasis. Read from the name, as {@link #texBold}. */
    public boolean isTexMath() {
        for (String n : new String[] { family, name }) {
            if (n == null) continue;
            var m = TEX.matcher(n);
            if (m.matches() && m.group(1).equalsIgnoreCase("cm") && m.group(2).toLowerCase(Locale.ROOT).matches("mi.*|sy|ex|bsy")) return true;
            if (TEX_MATH.matcher(n).matches()) return true;
        }
        return false;
    }
    private static final java.util.regex.Pattern TEX_MATH = java.util.regex.Pattern.compile("(?:[A-Z]{6}\\+)?(msam|msbm|eufm|eufb|eurm|eurb|eusm|eusb)\\d+", java.util.regex.Pattern.CASE_INSENSITIVE);

    static boolean texBold(String fontName) {
        if (fontName == null) return false;
        var m = TEX.matcher(fontName);
        if (!m.matches()) return false;
        String series = m.group(2).toLowerCase(Locale.ROOT);
        return series.startsWith("b") && !series.startsWith("br") || series.startsWith("rb") || series.startsWith("sx")
                || series.contains("bx") || series.equals("mib");
    }
    private Boolean serif;   // null = the document did not say

    public boolean isItalic() {
        return "italic".equalsIgnoreCase(style) || "oblique".equalsIgnoreCase(style)
                || (name != null && name.toLowerCase(Locale.ROOT).matches(".*(italic|oblique).*"));
    }
    /** Serif, as the PRODUCER declared it: the {@code /Flags} serif bit of the PDF font descriptor,
     *  captured at import. Falls back to the name only when the document said nothing — a substituted
     *  standard-14 face, a descriptor-less Type3.
     *
     *  <p>The single use is the generic that closes a CSS font stack. It matters because a face can always
     *  fail to load — a compile failure, a container written without its fonts — and the browser then falls
     *  back to ITS default, which is a serif whatever the document was. Getting the generic from the font
     *  itself turns a silent disfigurement into a near miss. */
    public boolean isSerif() {
        if (serif != null) return serif;
        String s = (name == null ? "" : name.toLowerCase(Locale.ROOT)) + ' ' + (family == null ? "" : family.toLowerCase(Locale.ROOT));
        if (s.matches(".*(serif|times|georgia|garamond|minion|utopia|palatino|baskerville|caslon|cambria|book).*")
                && !s.contains("sans")) return true;
        return false;
    }
    public OCDFont serif(Boolean v) { this.serif = v; return this; }

    /** Fixed-pitch (monospace): every rendered glyph shares one advance, or the name says so. */
    public boolean isMono() {
        if (name != null) {
            String s = name.toLowerCase(Locale.ROOT);
            if (s.contains("mono") || s.contains("courier") || s.contains("consol")
                    || s.contains("typewriter") || s.contains("menlo") || s.contains("inconsol")
                    || s.contains("cmtt")) return true;
        }
        double w = -1; int n = 0;
        for (OCDGlyph g : glyphs.values()) {
            if (g.isSpace() || g.advance() <= 0) continue;
            if (w < 0) w = g.advance();
            else if (Math.abs(g.advance() - w) > 0.02 * w) return false;   // a differing advance → proportional
            n++;
        }
        return n >= 4;   // several equal-width glyphs → monospace
    }

    @Override public String toString() {
        return "OCDFont[" + name + " " + weight + " " + style + ", glyphs=" + glyphs.size()
                + (embedded ? ", embedded" : "") + ", cap=" + capHeight + ", x=" + xHeight + "]";
    }
}
