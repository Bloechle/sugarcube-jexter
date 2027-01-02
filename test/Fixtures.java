// Fixtures — the corpus the gates run on, written by PDFBox: one PDF per feature, each isolating ONE
// trait, plus `rich` (the tracks beside the ink) and `tagged` (a real structure tree). Nothing outside
// the JDK and lib/: the Latin font is the Liberation Sans PDFBox carries, and the scripts it lacks
// (CJK, Arabic) get a box font compiled by the engine's own GlyfOtf — what those features test is the
// encoding and the Unicode mapping, not the drawing of a glyph.
//
// Every page starts with the marker "MATRIX::<id>", so a gate or a person can tell the files apart.

import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDNumberTreeNode;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.function.PDFunctionType2;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.*;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.pdfbox.pdmodel.font.encoding.WinAnsiEncoding;
import org.apache.pdfbox.pdmodel.graphics.color.*;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.*;
import org.apache.pdfbox.pdmodel.graphics.optionalcontent.*;
import org.apache.pdfbox.pdmodel.graphics.shading.*;
import org.apache.pdfbox.pdmodel.graphics.state.*;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionGoTo;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.*;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.*;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.*;
import org.apache.pdfbox.util.Matrix;
import sugarcube.jexter.core.JxPath;
import sugarcube.jexter.font.JxFont;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDGlyph;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

final class Fixtures {

    private Fixtures() {}

    private static final float MM = 72f / 25.4f;
    private static final PDRectangle A4 = PDRectangle.A4;
    private static final float H = A4.getHeight();

    private interface Page { void draw(Doc d, PDPageContentStream cs) throws IOException; }
    private interface Whole { void build(Doc d) throws IOException; }

    /** id → a one-page A4 feature (drawn under its header), or a whole document. */
    private static final Map<String, Object> FEATURES = new LinkedHashMap<>();
    static {
        FEATURES.put("text_base14", (Page) Fixtures::base14);
        FEATURES.put("text_embedded_ttf", (Page) Fixtures::embeddedTtf);
        FEATURES.put("text_cjk_cid", (Page) Fixtures::cjk);
        FEATURES.put("text_unicode", (Page) Fixtures::unicode);
        FEATURES.put("text_rtl", (Page) Fixtures::rtl);
        FEATURES.put("text_rotated", (Page) Fixtures::rotated);
        FEATURES.put("text_render_modes", (Page) Fixtures::renderModes);
        FEATURES.put("text_clip_image", (Page) Fixtures::clipImage);
        FEATURES.put("text_tiny_leading", (Page) Fixtures::tinyLeading);
        FEATURES.put("text_ligature", (Page) Fixtures::ligature);
        FEATURES.put("text_tex_names", (Page) Fixtures::texNames);
        FEATURES.put("text_press", (Page) Fixtures::press);
        FEATURES.put("text_set_wide", (Page) Fixtures::setWide);
        FEATURES.put("text_tex_bold", (Page) Fixtures::texBold);
        FEATURES.put("text_inline_marks", (Page) Fixtures::inlineMarks);
        FEATURES.put("doc_lists", (Whole) Fixtures::lists);
        FEATURES.put("doc_bullets_tabbed", (Whole) Fixtures::bulletsTabbed);
        FEATURES.put("doc_bullets_dashed", (Whole) Fixtures::bulletsDashed);
        FEATURES.put("doc_captions", (Whole) Fixtures::captions);
        FEATURES.put("doc_front_matter", (Whole) Fixtures::frontMatter);
        FEATURES.put("doc_ruled_table", (Whole) Fixtures::ruledTable);
        FEATURES.put("vector_shapes", (Page) Fixtures::shapes);
        FEATURES.put("vector_chart", (Page) Fixtures::chart);
        FEATURES.put("vector_clipping", (Page) Fixtures::clipping);
        FEATURES.put("vector_idle_clips", (Page) Fixtures::idleClips);
        FEATURES.put("vector_transforms", (Page) Fixtures::transforms);
        FEATURES.put("vector_gradient", (Page) Fixtures::gradient);
        FEATURES.put("vector_dash_caps", (Page) Fixtures::dashCaps);
        FEATURES.put("vector_svg_like", (Page) Fixtures::svgLike);
        FEATURES.put("vector_soft_mask", (Whole) Fixtures::softMask);
        FEATURES.put("vector_tiling", (Page) Fixtures::tiling);
        FEATURES.put("vector_lone_cell", (Page) Fixtures::loneCell);
        FEATURES.put("color_rgb", (Page) Fixtures::rgb);
        FEATURES.put("color_cmyk", (Page) Fixtures::cmyk);
        FEATURES.put("color_spot", (Page) Fixtures::spot);
        FEATURES.put("color_alpha", (Page) Fixtures::alpha);
        FEATURES.put("image_jpeg_rgb", (Page) Fixtures::jpegRgb);
        FEATURES.put("image_png_alpha", (Page) Fixtures::pngAlpha);
        FEATURES.put("image_cmyk_jpeg", (Page) Fixtures::jpegCmyk);
        FEATURES.put("image_1bit", (Page) Fixtures::bilevel);
        FEATURES.put("image_reduced", (Page) Fixtures::reduced);
        FEATURES.put("image_pictures", (Page) Fixtures::pictures);
        FEATURES.put("image_jpeg_marked", (Page) Fixtures::jpegMarked);
        FEATURES.put("vector_clip_nothing", (Page) Fixtures::clipNothing);
        FEATURES.put("image_coarse", (Page) Fixtures::coarse);
        FEATURES.put("image_shared", (Whole) Fixtures::sharedImages);
        FEATURES.put("image_masked", (Whole) Fixtures::masked);
        FEATURES.put("image_stencil", (Whole) Fixtures::stencils);
        FEATURES.put("image_large", (Whole) Fixtures::large);
        FEATURES.put("font_subsets", (Whole) Fixtures::fontSubsets);
        FEATURES.put("font_shared_char", (Whole) Fixtures::fontSharedChar);
        FEATURES.put("page_mixed_sizes", (Whole) Fixtures::mixedSizes);
        FEATURES.put("page_rotate", (Whole) Fixtures::rotate);
        FEATURES.put("page_mediabox_cropbox", (Whole) Fixtures::cropBox);
        FEATURES.put("doc_outline_links", (Whole) Fixtures::outlineLinks);
        FEATURES.put("doc_metadata", (Whole) Fixtures::metadata);
        FEATURES.put("doc_utf8", (Whole) Fixtures::utf8);
        FEATURES.put("doc_run_in", (Whole) Fixtures::runIn);
        FEATURES.put("doc_paragraph_ends", (Whole) Fixtures::paragraphEnds);
        FEATURES.put("doc_bold_no_heading", (Whole) Fixtures::boldNoHeading);
        FEATURES.put("doc_set_apart", (Whole) Fixtures::setApart);
        FEATURES.put("doc_secret", (Whole) Fixtures::secret);
        FEATURES.put("doc_covered", (Whole) Fixtures::covered);
        FEATURES.put("doc_traits", (Whole) Fixtures::traits);
        FEATURES.put("text_outlined", (Whole) Fixtures::outlined);
        FEATURES.put("doc_addresses", (Whole) Fixtures::addresses);
        FEATURES.put("doc_link_targets", (Whole) Fixtures::linkTargets);
        FEATURES.put("doc_table_grid", (Whole) Fixtures::tableGrid);
        FEATURES.put("doc_table_rules", (Whole) Fixtures::tableRules);
        FEATURES.put("doc_table_groups", (Whole) Fixtures::tableGroups);
        FEATURES.put("doc_table_bands", (Whole) Fixtures::tableBands);
        FEATURES.put("doc_table_prose", (Whole) Fixtures::tableProse);
        FEATURES.put("doc_running_heads", (Whole) Fixtures::runningHeads);
        FEATURES.put("doc_page_break", (Whole) Fixtures::pageBreak);
        FEATURES.put("doc_magazine", (Whole) Fixtures::magazine);
        FEATURES.put("doc_columns_page_break", (Whole) Fixtures::columnsPageBreak);
        FEATURES.put("doc_three_columns", (Whole) Fixtures::threeColumns);
        FEATURES.put("doc_grid_background", (Whole) Fixtures::gridBackground);
        FEATURES.put("doc_wallpaper", (Whole) Fixtures::wallpaper);
        FEATURES.put("doc_confetti", (Whole) Fixtures::confetti);
        FEATURES.put("doc_break_labels", (Whole) Fixtures::breakLabels);
        FEATURES.put("doc_two_figures", (Whole) Fixtures::twoFigures);
        FEATURES.put("doc_two_text_styles", (Whole) Fixtures::twoTextStyles);
        FEATURES.put("doc_display_titles", (Whole) Fixtures::displayTitles);
        FEATURES.put("doc_display_spread", (Whole) Fixtures::displaySpread);
        FEATURES.put("doc_column_widths", (Whole) Fixtures::columnWidths);
        FEATURES.put("doc_sections", (Whole) Fixtures::sections);
        FEATURES.put("doc_chapters", (Whole) Fixtures::chapters);
        FEATURES.put("doc_chapters_outline", (Whole) Fixtures::chaptersOutline);
        FEATURES.put("doc_look_book", (Whole) Fixtures::lookBook);
        FEATURES.put("doc_indented", (Whole) Fixtures::indented);
        FEATURES.put("doc_index", (Whole) Fixtures::index);
        FEATURES.put("doc_reading", (Whole) Fixtures::reading);
        FEATURES.put("text_accents", (Page) Fixtures::accents);
        FEATURES.put("text_mute", (Whole) Fixtures::mute);
        FEATURES.put("rich", (Whole) Fixtures::rich);
        FEATURES.put("text_doubled", (Whole) Fixtures::doubled);
        FEATURES.put("layer_objects", (Whole) Fixtures::layerObjects);
        FEATURES.put("tagged", (Whole) Fixtures::tagged);
        FEATURES.put("tagged_empty", (Whole) Fixtures::taggedEmpty);
        FEATURES.put("tagged_partial", (Whole) Fixtures::taggedPartial);
        FEATURES.put("tagged_figure", (Whole) Fixtures::taggedFigure);
        FEATURES.put("tagged_toc", (Whole) Fixtures::taggedToc);
        FEATURES.put("tagged_half", (Whole) Fixtures::taggedHalf);
        FEATURES.put("tagged_doubled", (Whole) Fixtures::taggedDoubled);
        FEATURES.put("tagged_table", (Whole) d -> taggedTable(d, false));
        FEATURES.put("tagged_paragraph_table", (Whole) d -> taggedTable(d, true));
        FEATURES.put("tagged_groups", (Whole) Fixtures::taggedGroups);
        FEATURES.put("tagged_captions", (Whole) Fixtures::taggedCaptions);
        FEATURES.put("text_past_edge", (Page) Fixtures::pastEdge);
        FEATURES.put("text_on_disc", (Page) Fixtures::onDisc);
        FEATURES.put("text_type3", (Whole) Fixtures::type3);
        FEATURES.put("text_type3_alone", (Whole) Fixtures::drawnLine);
        FEATURES.put("font_numbered_names", (Whole) Fixtures::numberedNames);
        FEATURES.put("page_fractional", (Whole) Fixtures::fractional);
        FEATURES.put("text_cjk_words", (Page) Fixtures::cjkWords);
        FEATURES.put("doc_turned", (Whole) Fixtures::turned);
    }

    /** Writes every fixture into {@code dir}; returns their paths in a stable order. */
    static List<Path> write(Path dir) throws IOException {
        Files.createDirectories(dir);
        List<Path> out = new ArrayList<>();
        for (var e : FEATURES.entrySet()) {
            Path f = dir.resolve(e.getKey() + ".pdf");
            try (Doc d = new Doc()) {
                d.pdf.getDocumentInformation().setTitle("Fixture " + e.getKey());
                d.pdf.getDocumentInformation().setCreator("test/Fixtures.java");
                if (e.getValue() instanceof Page p) {
                    try (var cs = d.page(A4)) { d.header(cs, e.getKey()); p.draw(d, cs); }
                } else ((Whole) e.getValue()).build(d);
                d.pdf.save(f.toFile());
            }
            out.add(f);
        }
        return out;
    }

    // ── a document and its fonts ─────────────────────────────────────────────────

    private static final class Doc implements Closeable {
        final PDDocument pdf = new PDDocument();
        private PDType0Font sans;

        PDPageContentStream page(PDRectangle size) throws IOException {
            PDPage p = new PDPage(size);
            pdf.addPage(p);
            return new PDPageContentStream(pdf, p);
        }

        /** Liberation Sans, from inside PDFBox: embedded as a subset Type0 / CIDFontType2. */
        PDType0Font sans() throws IOException {
            if (sans == null) sans = PDType0Font.load(pdf, liberation());
            return sans;
        }

        void header(PDPageContentStream cs, String id) throws IOException {
            text(cs, sans(), 9, 20 * MM, H - 18 * MM, "MATRIX::" + id);
        }

        @Override public void close() throws IOException { pdf.close(); }
    }

    private static InputStream liberation() {
        return PDFont.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf");
    }

    private static void text(PDPageContentStream cs, PDFont f, float size, float x, float y, String s) throws IOException {
        cs.beginText();
        cs.setFont(f, size);
        cs.newLineAtOffset(x, y);
        cs.showText(s);
        cs.endText();
    }

    /** What a fixture's text must read, line by line, word for word and in this order (the WORDS gate). */
    static final Map<String, List<String>> WORDS = new LinkedHashMap<>();

    /** Words a fixture paints where no engine shows them: the WORDS gate fails when any is read. */
    static final Map<String, List<String>> ABSENT = new LinkedHashMap<>();

    /** Fixtures whose tag tree is no structure of the text (it marks nothing, or too little): read as untagged. */
    static final Set<String> UNTAGGED = Set.of("tagged_empty", "tagged_partial");

    /**
     * Press setting, as a newspaper producer writes it: no space glyph anywhere, every word placed by a TJ
     * offset. A justified column whose word spaces vary from tight to loose, a results table whose names hold
     * a word space beside wide column gaps, tracked capitals, a headline under Tz, and two columns set on
     * baselines offset by half a line, running on under a photo set across their gutter, and a title set tight
     * over a two-column list, and three line-final hyphens — each one a way the words were lost (glued, read row
     * by row across the columns, or a compound's hyphen dropped).
     */
    private static void press(Doc d, PDPageContentStream cs) throws IOException {
        PDFont times = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN);
        PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        List<String> words = new ArrayList<>();
        float x = 20 * MM, y = H - 45 * MM;
        // offsets in thousandths of an em, between consecutive words
        Object[][] body = {
            { "Le conseil communal a voté", new int[]{ 90, 300, 110, 280 } },
            { "un crédit de deux millions", new int[]{ 95, 95, 320, 100 } },
            { "pour la rénovation du collège", new int[]{ 230, 230, 230, 230 } },
            { "une ligne serrée comme souvent", new int[]{ 85, 90, 88, 92 } } };
        for (Object[] l : body) { words.add(tj(cs, times, 9, x, y, (String) l[0], (int[]) l[1], 0, 100)); y -= 11.5f; }
        Object[][] table = {
            { "Young Boys 12 8 2 2 26", new int[]{ 250, 2400, 1800, 1800, 1800, 1800 } },
            { "FC Lausanne-Sport 12 6 3 3 21", new int[]{ 250, 1000, 1800, 1800, 1800, 1800 } } };
        for (Object[] l : table) { words.add(tj(cs, times, 7, x, y, (String) l[0], (int[]) l[1], 0, 100)); y -= 9; }
        y -= 12;
        words.add(tj(cs, bold, 14, x, y, "LE GRAND ENTRETIEN", new int[]{ 350, 350 }, 1.6f, 100));
        y -= 34;
        words.add(tj(cs, bold, 30, x, y, "Une rentrée sous tension", new int[]{ 200, 200, 200 }, 0, 93));
        // two columns as a newspaper sets them — narrow, a 4 mm gutter, the right one half a line lower: a
        // union band chained them into one line, and a gutter measured against the column's width (15 % of
        // it) was never cut, so the page read across its columns
        String[] left = { "La commune investit dans", "ses écoles cette année", "un montant record pour", "la ville et la région" };
        String[] right = { "Les travaux commencent", "au printemps prochain", "sous réserve du budget", "voté en décembre" };
        y -= 30;
        float col = 40 * MM, gutter = 4 * MM;
        for (int i = 0; i < left.length; i++) words.add(justified(cs, times, 9, x, y - i * 11, left[i], col));
        for (int i = 0; i < right.length; i++) words.add(justified(cs, times, 9, x + col + gutter, y - 5.5f - i * 11, right[i], col));
        // a photo set across the gutter, both columns running on under it: a shape that cut the order filled
        // the gutter and the region was sorted by y, row by row across the columns
        cs.setNonStrokingColor(new Color(200, 200, 200));
        cs.addRect(x + col - 10 * MM, y - 62.5f, gutter + 20 * MM, 20);
        cs.fill();
        cs.setNonStrokingColor(Color.BLACK);
        String[] left2 = { "et pour longtemps encore", "avec le soutien du canton", "comme chaque année" },
                 right2 = { "selon le calendrier prévu", "par le conseil communal", "lors de sa séance" };
        int at = words.size() - right.length;
        for (int i = 0; i < left2.length; i++) words.add(at + i, justified(cs, times, 9, x, y - 71.5f - i * 11, left2[i], col));
        for (int i = 0; i < right2.length; i++) words.add(justified(cs, times, 9, x + col + gutter, y - 77 - i * 11, right2[i], col));
        // a title over a two-column list with no gap under it, the rows on shared baselines: the title covers
        // the gutter and no horizontal valley parts it from the list, so no projection cut exists — the
        // region was read row by row across both columns
        y -= 130;
        words.add(tj(cs, bold, 11, x, y, "Les rendez-vous de la semaine dans la région", null, 0, 100));
        String[] l2 = { "Lundi", "Marché couvert", "Mardi", "Concert au parc" };
        String[] r2 = { "Jeudi", "Fête du village", "Samedi", "Course populaire" };
        for (int i = 0; i < l2.length; i++) words.add(tj(cs, i % 2 == 0 ? bold : times, 8, x, row(y, i), l2[i], null, 0, 100));
        for (int i = 0; i < r2.length; i++) words.add(tj(cs, i % 2 == 0 ? bold : times, 8, x + col + gutter, row(y, i), r2[i], null, 0, 100));
        // a line-final hyphen: a compound the page also writes whole keeps it, a syllable break whose joined
        // word the page writes rejoins (before a capital too), and with no evidence a lowercase continuation
        // rejoins (the common case) and a capital one keeps it — never a space either way
        y -= 70;
        String[] hy = { "les allers-retours entre", "les deux villes et les allers-", "retours du soir avec la pré-",
                        "vention routière et la prévention", "des chantiers de collabo-", "ration avec le canton",
                        "et le moteur TraceMonkey du Trace-", "Monkey du soir à Saint-", "Gall ce jeudi" };
        for (int i = 0; i < hy.length; i++) tj(cs, times, 9, x, y - i * 11, hy[i], null, 0, 100);
        words.add("les allers-retours entre les deux villes et les allers-retours du soir avec la prévention"
                + " routière et la prévention des chantiers de collaboration avec le canton"
                + " et le moteur TraceMonkey du TraceMonkey du soir à Saint-Gall ce jeudi");
        WORDS.put("text_press", words);
    }

    /** The baseline of row {@code i} of a list of entries — a day and its event — set {@code 8 pt} apart, the
     *  entries {@code 5 pt} further: each entry a paragraph of its own. */
    private static float row(float top, int i) { return top - 11 - i * 8 - i / 2 * 5; }

    /** One justified line: its word gaps share whatever {@code width} leaves after the words. */
    private static String justified(PDPageContentStream cs, PDFont f, float size, float x, float y, String line,
                                    float width) throws IOException {
        String[] w = line.split(" ");
        float ink = 0;
        for (String s : w) ink += f.getStringWidth(s) / 1000 * size;
        int gap = Math.round((width - ink) / (w.length - 1) / size * 1000);
        int[] gaps = new int[w.length - 1];
        java.util.Arrays.fill(gaps, gap);
        return tj(cs, f, size, x, y, line, gaps, 0, 100);
    }

    /** One line in one TJ: the words of {@code line}, each pair parted by {@code gaps[i]} thousandths of an em
     *  (0.25 em when null) and no space glyph; {@code tc} character spacing, {@code tz} horizontal scaling. */
    private static String tj(PDPageContentStream cs, PDFont f, float size, float x, float y, String line,
                             int[] gaps, float tc, float tz) throws IOException {
        String[] w = line.split(" ");
        List<Object> ops = new ArrayList<>();
        for (int i = 0; i < w.length; i++) {
            ops.add(w[i]);
            if (i + 1 < w.length) ops.add((float) -(gaps == null ? 250 : gaps[i]));
        }
        cs.beginText();
        cs.setFont(f, size);
        cs.setCharacterSpacing(tc);
        cs.setHorizontalScaling(tz);
        cs.newLineAtOffset(x, y);
        cs.showTextWithPositioning(ops.toArray());
        cs.endText();
        return line;
    }

    /** A short word set wide: too few letters for a line's own valley, and each was a word. And a line set wide where one pair is drawn together (« AV »): that
     *  pair alone passed for the line's letters, and the others for words. */
    private static void setWide(Doc d, PDPageContentStream cs) throws IOException {
        WORDS.put("text_set_wide", List.of(tj(cs, new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 20, 20 * MM, H - 50 * MM, "SPORT", null, 3.5f, 100),
                tj(cs, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12, 20 * MM, H - 70 * MM, "A B C D", new int[]{ 278, 278, 278 }, -0.05f, 100),     // four words, all the same
                tj(cs, new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 20, 20 * MM, H - 90 * MM, "ALL", null, 3.5f, 100),
                "THE LAMP AND THE NAVY BOATS"));
        tj(cs, new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12, 20 * MM, H - 110 * MM, "THE LAMP AND THE NA VY BOATS", new int[]{ 350, 350, 350, 350, -110, 350 }, 0.96f, 100);
    }

    /** A font for scripts Liberation lacks: one box glyph per character, compiled by the engine. */
    private static PDType0Font boxes(PDDocument pdf, String chars, double advance) throws IOException {
        return PDType0Font.load(pdf, new ByteArrayInputStream(JxFont.toOtf(boxFont(chars, advance))));
    }

    private static OCDFont boxFont(String chars, double advance) {
        OCDFont f = new OCDFont("FixtureBoxes").ascent(0.8).descent(0.2);
        f.add(new OCDGlyph(0, null, new JxPath(), advance));
        int gid = 0;
        for (int cp : chars.codePoints().distinct().toArray()) {
            if (Character.isWhitespace(cp)) continue;
            double w = advance * 0.8, inset = advance * 0.1 + (gid % 3) * 0.02;
            JxPath box = new JxPath().move(inset, 0).line(inset + w - 0.1, 0).line(inset + w - 0.1, 0.7 - (gid % 4) * 0.05).line(inset, 0.7).close();
            f.add(new OCDGlyph(++gid, new String(Character.toChars(cp)), box, advance));
            f.map(cp, gid);
        }
        f.add(new OCDGlyph(++gid, " ", new JxPath(), advance / 2));
        f.map(' ', gid);
        return f;
    }

    // ── text ─────────────────────────────────────────────────────────────────────

    private static void base14(Doc d, PDPageContentStream cs) throws IOException {
        float y = H - 45 * MM;
        for (var name : List.of(Standard14Fonts.FontName.HELVETICA, Standard14Fonts.FontName.HELVETICA_BOLD,
                Standard14Fonts.FontName.TIMES_ROMAN, Standard14Fonts.FontName.TIMES_ITALIC, Standard14Fonts.FontName.COURIER)) {
            text(cs, new PDType1Font(name), 13, 20 * MM, y, name.getName() + ": The quick brown fox 0123456789");
            y -= 9 * MM;
        }
    }

    private static void embeddedTtf(Doc d, PDPageContentStream cs) throws IOException {
        text(cs, d.sans(), 16, 20 * MM, H - 50 * MM, "Liberation Sans, Type0 / CIDFontType2 subset.");
        PDFont simple = PDTrueTypeFont.load(d.pdf, liberation(), WinAnsiEncoding.INSTANCE);
        text(cs, simple, 16, 20 * MM, H - 62 * MM, "Liberation Sans, simple TrueType with WinAnsi.");
    }

    /**
     * A ligature as pdfTeX writes one: ONE glyph whose ToUnicode is TWO letters ("ff"). The word "of" comes first,
     * so the font's single "f" is known before the ligature arrives — the ligature must not take its place.
     */
    private static void ligature(Doc d, PDPageContentStream cs) throws IOException {
        String chars = "ofice\uE000";                         // the ligature box sits at a private-use code point
        PDType0Font font = PDType0Font.load(d.pdf, new ByteArrayInputStream(JxFont.toOtf(boxFont(chars, 0.6))), false);
        StringBuilder bf = new StringBuilder();
        int[] cps = chars.codePoints().toArray();
        for (int cp : cps) {
            byte[] code = font.encode(new String(Character.toChars(cp)));     // Identity-H: two bytes
            String uni = cp == 0xE000 ? "ff" : new String(Character.toChars(cp));
            StringBuilder hex = new StringBuilder();
            for (char c : uni.toCharArray()) hex.append(String.format("%04X", (int) c));
            bf.append(String.format("<%02X%02X> <%s>%n", code[0] & 255, code[1] & 255, hex));
        }
        String cmap = "/CIDInit /ProcSet findresource begin 12 dict begin begincmap\n"
                + "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n"
                + "/CMapName /Adobe-Identity-UCS def /CMapType 2 def\n"
                + "1 begincodespacerange <0000> <FFFF> endcodespacerange\n"
                + cps.length + " beginbfchar\n" + bf + "endbfchar\n"
                + "endcmap CMapName currentdict /CMap defineresource pop end end\n";
        COSStream toUnicode = d.pdf.getDocument().createCOSStream();
        try (var out = toUnicode.createOutputStream()) { out.write(cmap.getBytes(java.nio.charset.StandardCharsets.US_ASCII)); }
        font.getCOSObject().setItem(COSName.TO_UNICODE, toUnicode);
        text(cs, font, 24, 20 * MM, H - 50 * MM, "of");
        text(cs, font, 24, 20 * MM, H - 62 * MM, "o\uE000ice");      // reads "office"
    }

    /**
     * Glyphs named as TeX's math fonts name them, with no ToUnicode: the codes of « A » and « B » re-encoded
     * as /negationslash and /uniondisplay. They read « ≠ » (the slash painted before « = », as \\neq is) and
     * « ⋃ » — unmapped, a pdfLaTeX textbook lost every one from its text.
     */
    private static void texNames(Doc d, PDPageContentStream cs) throws IOException {
        PDFont f = PDTrueTypeFont.load(d.pdf, liberation(), WinAnsiEncoding.INSTANCE);
        COSDictionary enc = new COSDictionary();
        enc.setItem(COSName.BASE_ENCODING, COSName.WIN_ANSI_ENCODING);
        COSArray diff = new COSArray();
        diff.add(org.apache.pdfbox.cos.COSInteger.get(65));
        diff.add(COSName.getPDFName("negationslash"));
        diff.add(COSName.getPDFName("uniondisplay"));
        enc.setItem(COSName.DIFFERENCES, diff);
        f.getCOSObject().setItem(COSName.ENCODING, enc);
        WORDS.put("text_tex_names", List.of("Union \u22C3 of the sets, and x \u2260 y."));
        text(cs, f, 14, 20 * MM, H - 50 * MM, "Union B of the sets, and x A= y.");
    }

    /**
     * Fonts named as TeX names them — the series in the name, the descriptor silent on the weight: a body in
     * « CMR10 » opening on a label in « CMBX10 », then a line in « SFBX1095 », « SFSX1440 » (cm-super's bold
     * roman and bold sans) and « CMMI10 » (math italic, not bold). pdfLaTeX writes no /FontWeight.
     */
    private static void texBold(Doc d, PDPageContentStream cs) throws IOException {
        PDFont roman = texFont(d, "CMR10");
        runIn(cs, H - 50 * MM, texFont(d, "CMBX10"), "Definition 1", roman, " A space is a set with a topology on it, and every point of it lies in an open set.");
        runIn(cs, H - 50 * MM - 20, texFont(d, "SFBX1095"), "Remark 2", roman, " The open sets are closed under finite intersections and arbitrary unions.");
        runIn(cs, H - 50 * MM - 40, texFont(d, "SFSX1440"), "Example 3", texFont(d, "CMMI10"), " x");
        text(cs, roman, 12, 20 * MM + 92, H - 50 * MM - 40, "lies in the real line, a metric space with the usual distance between points.");
    }

    /**
     * The marks a page shows inside a line: a word in Helvetica-Oblique and one in Helvetica-Bold within a
     * regular sentence, an index lowered (H₂O) and an exponent raised (m²) by the text rise in a smaller size,
     * and a URI link laid over a few words. Then a paragraph set wholly in italic — no word of it stands out,
     * so none is emphasised.
     */
    private static void inlineMarks(Doc d, PDPageContentStream cs) throws IOException {
        PDFont reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        PDFont obl = new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE);
        PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        float y = H - 50 * MM;
        cs.beginText();
        cs.newLineAtOffset(20 * MM, y);
        Object[][] pieces = { { reg, 12f, 0f, "The word " }, { obl, 12f, 0f, "emphasis" }, { reg, 12f, 0f, " stands out, and so does " },
                              { bold, 12f, 0f, "strength" }, { reg, 12f, 0f, "; water is H" }, { reg, 8f, -3f, "2" }, { reg, 12f, 0f, "O and an area in m" },
                              { reg, 8f, 5f, "2" }, { reg, 12f, 0f, "." } };
        for (Object[] p : pieces) { cs.setFont((PDFont) p[0], (Float) p[1]); cs.setTextRise((Float) p[2]); cs.showText((String) p[3]); }
        cs.setTextRise(0);
        cs.endText();
        y -= 16;
        text(cs, reg, 12, 20 * MM, y, "The notes are kept at");
        float at = 20 * MM + reg.getStringWidth("The notes are kept at ") / 1000 * 12;
        text(cs, reg, 12, at, y, "example.org/marks");
        text(cs, reg, 12, at + reg.getStringWidth("example.org/marks ") / 1000 * 12, y, "for anyone who asks.");
        d.pdf.getPage(d.pdf.getNumberOfPages() - 1).getAnnotations()
             .add(uriLink(new PDRectangle(at - 1, y - 3, reg.getStringWidth("example.org/marks") / 1000 * 12 + 2, 14), "https://example.org/marks"));
        y -= 40;
        text(cs, obl, 12, 20 * MM, y, "A paragraph set wholly in italic, from its first word to its last one,");
        text(cs, obl, 12, 20 * MM, y - 16, "reads as the text it is: nothing in it stands out from the rest.");
    }

    /**
     * Lists as a word processor sets them: a paragraph, three bullets indented under it with a gap after each
     * bullet, a picture under the last one (a figure goes after the list, never into it), a paragraph, three numbered items whose second wraps with its lines hanging under the text past
     * the number, then a paragraph that only OPENS on a number, flush with the text: no item. A second page holds
     * a paragraph alone.
     */
    private static void lists(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            PDFont f = d.sans();
            float x = 20 * MM, y = H - 30 * MM;
            text(cs, f, 11, x, y, "The harbour keeps three kinds of boats, each in its own basin:"); y -= 16;
            for (String b : List.of("rowing boats, moored by the old stone steps;", "sailing dinghies, along the pontoon;", "fishing boats, at the end of the quay."))
                { text(cs, f, 11, x + 12, y, "\u2022"); text(cs, f, 11, x + 24, y, b); y -= 15; }
            cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(256, 160), 0.88f), x + 24, y - 60, 96, 60);   // read after the last item
            y -= 76;
            text(cs, f, 11, x, y, "To take a boat out, the rules are simple and the same for everyone:"); y -= 16;
            text(cs, f, 11, x + 12, y, "1."); text(cs, f, 11, x + 26, y, "sign the register at the harbour office;"); y -= 15;
            text(cs, f, 11, x + 12, y, "2."); text(cs, f, 11, x + 26, y, "check the weather board, and if a storm warning is posted,"); y -= 13;
            text(cs, f, 11, x + 26, y, "leave the boat where it is until the warning is lifted;"); y -= 15;
            text(cs, f, 11, x + 12, y, "3."); text(cs, f, 11, x + 26, y, "bring the boat back before the light goes down."); y -= 23;
            text(cs, f, 11, x, y, "4 boats were lost last winter, none of them taken out by the rules above, and the"); y -= 13;
            text(cs, f, 11, x, y, "harbour master wrote the rules again after the storm that took them away."); y -= 15;
        }
        try (var cs = d.page(A4)) {                              // a page with no list: selected alone, it shows none
            text(cs, d.sans(), 11, 20 * MM, H - 30 * MM, "The second page holds a paragraph and nothing else, as the last page of a notice does.");
        }
    }

    /**
     * Bullets as a word processor sets them at its default tab: the bullet at the list's indent, the item's
     * text 1.5 em further on (the bullet in Symbol at 0.84 of the text's size, a space after it in another face, the item opening on a bold name), each item wrapping over two lines under its text, the items set at the line pitch. Cut at the bullet's gap, the
     * bullets stood as a column of their own, read before every item.
     */
    private static void bulletsTabbed(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            PDFont f = d.sans();
            float x = 20 * MM, y = H - 30 * MM;
            text(cs, f, 11, x, y, "Three machines changed how offices wrote their letters, one after the other:"); y -= 26;
            String[][] items = {
                { "The tape typewriter recorded what was typed, so a letter could be corrected", "and typed again by the machine itself, without the typist." },
                { "The dedicated word processor showed a few lines on a small screen and kept", "its documents on floppy disks, ready to be printed again." },
                { "The personal computer ran the same programs as any other software, and its", "word processors soon replaced the dedicated machines." } };
            PDFont symbol = new PDType1Font(Standard14Fonts.FontName.SYMBOL), bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            for (String[] it : items) {                          // the bullet in Symbol, the item opening on a bold name
                text(cs, symbol, 9.24f, x + 18, y, "\u2022"); text(cs, f, 9.24f, x + 18 + symbol.getStringWidth("\u2022") / 1000 * 9.24f, y, " ");
                String name = it[0].substring(0, it[0].indexOf(' ', 4));
                text(cs, bold, 11, x + 36, y, name); text(cs, f, 11, x + 36 + bold.getStringWidth(name + " ") / 1000 * 11, y, it[0].substring(name.length() + 1)); y -= 13;
                text(cs, f, 11, x + 36, y, it[1]); y -= 13;      // no space between items: one block, cut by no gap
            }
            y -= 13;
            text(cs, f, 11, x, y, "Each of them is still in use somewhere, kept by someone who learnt on it."); y -= 15;
        }
    }

    /**
     * Items as LaTeX's itemize sets them at its second level: a dash a word space from the text, the dashes set left
     * of the paragraph's first-line indent and flush with nothing around them; the first item one line long, the
     * second wrapping under its text. Nothing but the column of dashes says the first line is an item.
     */
    private static void bulletsDashed(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            PDFont f = d.sans();
            float x = 20 * MM, y = H - 30 * MM;
            text(cs, f, 11, x, y, "The harbour keeps a ledger of its boats, written by the keeper every evening of the"); y -= 13;
            text(cs, f, 11, x, y, "season, and each line of it says what the boat did that day."); y -= 13;
            text(cs, f, 11, x + 15, y, "The ledger uses four words, one for each kind of day:"); y -= 22;
            String[][] items = {
                { "\"out\" - the boat left the harbour and came back before dark" },
                { "\"late\" - the boat came back after dark, its lights lit, and the keeper", "waited on the jetty until it was moored" },
                { "\"in\" - the boat stayed at its mooring all day" },
                { "\"away\" - the boat spent the night at another harbour" } };
            float dash = f.getStringWidth("\u2013") / 1000 * 11, space = f.getStringWidth(" ") / 1000 * 11 * 1.6f;
            for (String[] it : items) {
                text(cs, f, 11, x + 6, y, "\u2013"); text(cs, f, 11, x + 6 + dash + space, y, it[0]); y -= 13;
                if (it.length > 1) { text(cs, f, 11, x + 6 + dash + space, y, it[1]); y -= 13; }
            }
            y -= 9;
            text(cs, f, 11, x + 15, y, "A boat away for three nights is reported to the harbour master."); y -= 13;
        }
    }

    /**
     * Captions as a book sets them: a paragraph, a picture with its caption set right under it on two lines, a
     * paragraph further down (the text going on, no caption), then a caption set right over a second picture,
     * and a last paragraph.
     */
    private static void captions(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            PDFont f = d.sans();
            float x = 20 * MM, y = H - 30 * MM;
            text(cs, f, 11, x, y, "The lighthouse stands at the end of the northern jetty, and its keeper rows out at dusk."); y -= 14;
            cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(256, 160), 0.88f), x + 40, y - 110, 176, 110);
            y -= 124;
            text(cs, f, 9, x + 40, y, "The harbour at dawn, seen from the top of the lighthouse, with the"); y -= 11;
            text(cs, f, 9, x + 40, y, "fishing boats still at their moorings."); y -= 40;
            text(cs, f, 11, x, y, "Further down, the text goes on: the keeper writes the weather in a ledger every evening."); y -= 40;
            text(cs, f, 9, x + 40, y, "The ledger, open at the page of the great storm."); y -= 6;
            cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(200, 120), 0.88f), x + 40, y - 90, 150, 90);
            y -= 120;
            text(cs, f, 11, x, y, "The ledger is kept in the lighthouse to this day, and visitors may read it on Sundays."); y -= 14;
        }
    }

    /**
     * What holds a paragraph together: one that opens on words in bold filling most of its first line; one set looser than the page's
     * small type is tall, so that its leading passed for a break. And a picture larger than the frame it is seen through, with a
     * caption of five lines in smaller type under it, which the picture's hidden half lies over.
     */
    private static void runIn(Doc d) throws IOException {
        PDFont f = d.sans(), b = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        float x = 20 * MM, y = H - 30 * MM, col = 120 * MM;
        try (var cs = d.page(A4)) {
            runIn(cs, y, b, "The lamp room, its stair and its keeper.", f, "  Nobody"); y -= 14;
            text(cs, f, 11, x, y, "climbs there after dark but the keeper himself, who counts"); y -= 14;
            text(cs, f, 11, x, y, "every step aloud."); y -= 40;
            cs.beginText(); cs.setFont(b, 11); cs.newLineAtOffset(x, y); cs.showText("The loose page,"); cs.setFont(f, 11); cs.showText(" typed"); cs.endText(); y -= 14;
            text(cs, f, 11, x, y, "It was found under the stair, in a tin that once held tea and now held"); y -= 14;
            text(cs, f, 11, x, y, "nothing else."); y -= 30;
            for (String l : new String[] { "The loose page was typed on an old machine whose lines", "stand so far apart that a reader may write between two of",
                    "them, and the keeper did so every evening of the long winter", "until no white was left on it and the last words ran down", "along the margin." }) {
                if (l.startsWith("along")) text(cs, f, 11, x, y, l); else justified(cs, f, 11, x, y, l, col);
                y -= 21;
            }
            y -= 20;
            cs.saveGraphicsState();
            cs.addRect(x + 40, y - 110, 176, 110);
            cs.clip();
            cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(256, 320), 0.88f), x + 40, y - 220, 176, 220);
            cs.restoreGraphicsState();
            y -= 124;
            for (String l : new String[] { "The stair in the year of the storm, drawn by the", "second keeper from memory, with the door that", "was walled up later, the lamp still unlit, the two",
                    "dogs asleep on the landing and, far below, the", "boat that never came back." }) { text(cs, f, 8, x + 40, y, l); y -= 9.5f; }
            y -= 40;
            for (int i = 0; i < 6; i++) { text(cs, f, 7, x, y, (i + 1) + ") A note of the keeper, number " + "one two three four five six".split(" ")[i] + "."); y -= 12; }
        }
    }

    /**
     * Paragraphs whose only sign is that a line was ended: no white between them and no indent. Page 1: a title over three lines, then a text flush with its
     * margin, its paragraphs ending short; a list whose numbers stand in a column of their own, smaller than the words. Page 2: entries whose lines hang,
     * one of them ending full; a text that goes round a picture, each line a little longer. Three headings in italic, at the text's own size and weight.
     */
    private static void paragraphEnds(Doc d) throws IOException {
        PDFont f = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN), b = new PDType1Font(Standard14Fonts.FontName.TIMES_BOLD), it = new PDType1Font(Standard14Fonts.FontName.TIMES_ITALIC);
        float x = 25 * MM, y = H - 30 * MM;
        try (var cs = d.page(A4)) {
            for (String l : new String[] { "An account", "of the harbour", "and its keepers" }) { text(cs, b, 26, x, y, l); y -= 42; }
            y -= 10;
            text(cs, it, 11, x, y, "1.1 The first winter"); y -= 18;
            for (String l : new String[] { "The harbour was built before the village, and the village before the road that", "leads to it, so nobody came by land.",
                    "Boats came in the morning with the tide and left before the evening, whatever the", "weather was and whoever had asked them to stay.",
                    "The keeper wrote the name of each in a book that was kept under the stair, beside", "the oil." }) { text(cs, f, 11, x, y, l); y -= 13.5f; }
            y -= 12;
            text(cs, it, 11, x, y, "1.2 What the keeper counted"); y -= 18;
            for (String l : new String[] { "He counted what he could see from the window, and in the winter that was little, for", "the glass was white until noon and dark again by four." }) { text(cs, f, 11, x, y, l); y -= 13.5f; }
            y -= 12;
            String[] items = { "the boats that came in with the morning tide", "the boats that left again before the lamp was lit", "the days without a boat, which were the most" };
            for (int i = 0; i < 3; i++) text(cs, f, 7, x, y - i * 13.5f, (i + 1) + ".");
            for (int i = 0; i < 3; i++) text(cs, f, 11, x + 26, y - i * 13.5f, items[i]);
            y -= 60;
            text(cs, it, 11, x, y, "1.3 What he did not"); y -= 18;
            for (String l : new String[] { "He never wrote of the sea itself, as if it had been a neighbour one does not speak of,", "and the book says so on its last page." }) { text(cs, f, 11, x, y, l); y -= 13.5f; }
        }
        try (var cs = d.page(A4)) {
            y = H - 30 * MM;
            for (String l : new String[] { "Adams, J. The lights of the northern coast, their builders and their keepers, from the", ">first towers to the last. Harbour Press, 1931.",
                    "Brown, M. On the counting of boats. Journal of Small Ports, volume 12, pages 31 to 58,", ">with a table of the tides and a map of the bay as it was before the storm and the wall.",
                    "Clark, R. A book under the stair: the keeper's own words, gathered and set in order by", ">his daughter. Privately printed, 1954." }) {
                boolean hung = l.startsWith(">");
                text(cs, f, 11, x + (hung ? 18 : 0), y, hung ? l.substring(1) : l);
                y -= 13.5f;
            }
            y -= 30;
            cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(160, 160), 0.88f), x + 330, y - 60, 90, 90);
            String[] round = { "The picture shows the tower in the year of the storm,", "seen from the jetty, its lamp unlit and its door open,", "with the wall behind it that was built the next spring",
                    "by the same hands that had carried the stones away, and", "which still stands, though no one remembers what it was", "meant to hold back, now that the sea has gone so far from",
                    "the door of the house and that the boats come no more to" };
            float[] wide = { 236, 242, 249, 257, 266, 276, 287 };
            for (int i = 0; i < round.length; i++) { justified(cs, f, 11, x, y, round[i], wide[i]); y -= 13.5f; }
            text(cs, f, 11, x, y, "the jetty.");
        }
    }

    /**
     * What stands out and heads nothing: the name of the journal is larger than the paper's title, which is a heading all the same; three bold labels side by
     * side over their values, five bold names one under the other, and a bold line in the middle of a sentence are none.
     */
    private static void boldNoHeading(Doc d) throws IOException {
        PDFont f = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN), b = new PDType1Font(Standard14Fonts.FontName.TIMES_BOLD);
        float x = 25 * MM, y = H - 30 * MM;
        try (var cs = d.page(A4)) {
            text(cs, f, 24, x, y, "Harbour Studies"); y -= 50;
            text(cs, f, 17, x, y, "On the keeping of lamps in small ports"); y -= 40;
            String[] prose = { "The lamp of a small port is kept by one person, who is seldom thanked and never replaced, and", "whose book is the only record of the boats that came. We read nine such books and set what they",
                    "say beside the accounts of the towns, which say less and say it later than the keepers did." };
            for (String l : prose) { justified(cs, f, 11, x, y, l, 440); y -= 13.5f; }
            y -= 26;
            String[] labels = { "Port", "Keeper", "Boats" }, values = { "Northern bay", "M. Brown", "three hundred" };
            for (int i = 0; i < 3; i++) { text(cs, b, 11, x + i * 150, y, labels[i]); text(cs, f, 11, x + i * 150, y - 16, values[i]); }
            y -= 60;
            for (String l : new String[] { "Anna Adams", "Mark Brown", "Rose Clark", "Paul Dunn", "Lena Ellis" }) { text(cs, b, 11, x, y, l); y -= 22; }
            y -= 20;
            justified(cs, f, 11, x, y, "The books agree on one thing, which the towns never wrote down: on the longest night of the year", 440); y -= 13.5f;
            justified(cs, b, 11, x, y, "the lamp was lit before noon and was not put out until the noon of the day that came", 440); y -= 13.5f;
            justified(cs, f, 11, x, y, "after it, whatever the oil had cost that winter and whoever was there to see the light of it from", 440); y -= 13.5f;
            text(cs, f, 11, x, y, "the sea.");
        }
    }

    /**
     * What a rule for titles takes too far. Page 1: bold labels side by side, each over its own text, are headings; an address longer than the measure does not cut
     * its paragraph. Page 2: three articles, their authors in italic under the titles: no headings. Page 3: a sentence of the text drawn out large, over three
     * lines. Page 4: a slide, whose three points are no title over several lines.
     */
    private static void setApart(Doc d) throws IOException {
        PDFont f = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN), b = new PDType1Font(Standard14Fonts.FontName.TIMES_BOLD), it = new PDType1Font(Standard14Fonts.FontName.TIMES_ITALIC);
        String[] prose = { "The keeper kept the lamp for forty years and wrote down the name of every boat that passed", "the jetty, whatever the weather was, in a book that nobody else was allowed to open until", "the day he left." };
        float x = 60, y = H - 30 * MM;
        try (var cs = d.page(A4)) {
            for (String[] row : new String[][] { { "Delivery", "Returns" }, { "Payment", "Storage" }, { "Repairs", "Visits" } }) {
                for (int c = 0; c < 2; c++) {
                    text(cs, b, 11, x + c * 250, y, row[c]);
                    text(cs, f, 11, x + c * 250, y - 13, "We do this on the first day of a month, or");
                    text(cs, f, 11, x + c * 250, y - 26, "on the next one when it is a holiday.");
                }
                y -= 50;
            }
            y -= 30;
            for (String l : new String[] { "The book of the keeper, with the tables of its tides, can be read", "at", "https://www.example.org/harbour/keepers/books/the-first-one-of-1931.html", "and may be copied by whoever wishes to, as long as the name of", "the keeper is given." }) { text(cs, f, 11, x, y, l); y -= 13.5f; }
        }
        try (var cs = d.page(A4)) {
            y = H - 30 * MM;
            for (String[] a : new String[][] { { "The lamp goes out", "By Anna Adams" }, { "A wall for the bay", "By Mark Brown" }, { "No boat on Sunday", "By Rose Clark" } }) {
                text(cs, b, 16, x, y, a[0]); y -= 24;
                text(cs, it, 11, x, y, a[1]); y -= 17;
                for (String l : prose) { text(cs, f, 11, x, y, l); y -= 13.5f; }
                y -= 24;
            }
        }
        try (var cs = d.page(A4)) {
            y = H - 30 * MM;
            for (String l : new String[] { "Of the last winter the book says little. The boats stayed in the bay for nine weeks, and the", "lamp was lit for no one, yet each evening has its line, with the hour and the wind and the", "height of the sea." }) { text(cs, f, 11, x, y, l); y -= 13.5f; }
            y -= 20;
            for (String l : new String[] { "He never told us what the book", "was for, and when we asked him", "he lit the lamp." }) { text(cs, it, 17, x + 40, y, l); y -= 21; }
            y -= 12;
            for (String l : new String[] { "The book was found in the tin where he kept his tea, with a dry flower at the last page and", "the key of the lamp room, which opens nothing now that the door is gone and that the tower", "has no stair." }) { text(cs, f, 11, x, y, l); y -= 13.5f; }
        }
        try (var cs = d.page(A4)) {
            y = H - 30 * MM;
            text(cs, b, 32, x, y, "The year in the harbour"); y -= 60;
            for (String l : new String[] { "Nine boats more than last year", "Two new lamps on the jetty", "The wall is slower than planned" }) { text(cs, f, 22, x, y, l); y -= 40; }
        }
    }

    /**
     * A book whose bookmarks start at its first chapter: a title page and a preface come before, under no
     * bookmark — they open the book, they do not follow its last chapter. The second chapter's title is set in
     * two pieces a gap apart (the spacer reads « sec ond »), and the third's bookmark lands at the foot of the
     * page before it, as hyperref anchors one: both name their title all the same.
     */
    private static void frontMatter(Doc d) throws IOException {
        String[][] pages = {
            { "Notes from the Harbour", "A preface, before any chapter: the notes were kept by three keepers over forty years,",
              "and this book gathers them in the order they were written, with the keepers' own words." },
            { "1 The first keeper", "She kept the light for twelve years and wrote down every ship that passed the jetty,",
              "the weather of each night and the name of every boat that came in after dark." },
            { "2 The second keeper", "He wrote less, but drew the clouds: a page of the ledger for each storm he watched",
              "come over the hills, and the hour the rain reached the harbour wall." },
            { "3 The third keeper", "The last keeper wrote the shortest notes of all, a line a night, and closed the ledger",
              "on the evening the light was switched over to the automatic lamp." } };
        for (int i = 0; i < pages.length; i++)
            try (var cs = d.page(A4)) {
                String[] p = pages[i];
                if (i == 2) {                                    // a display face's kerning: the spacer reads « sec ond »
                    text(cs, d.sans(), 18, 20 * MM, H - 30 * MM, "2 The sec");
                    text(cs, d.sans(), 18, 20 * MM + d.sans().getStringWidth("2 The sec") / 1000 * 18 + 5, H - 30 * MM, "ond keeper");
                } else text(cs, d.sans(), 18, 20 * MM, H - 30 * MM, p[0]);
                text(cs, d.sans(), 11, 20 * MM, H - 45 * MM, p[1]);
                text(cs, d.sans(), 11, 20 * MM, H - 45 * MM - 14, p[2]);
            }
        var outline = new PDDocumentOutline();
        outline.addLast(item("1 The first keeper", d.pdf.getPage(1), H));
        outline.addLast(item("2 The second keeper", d.pdf.getPage(2), H));
        outline.addLast(item("3 The third keeper", d.pdf.getPage(2), 40));   // hyperref's anchor: the foot of the page before
        outline.openNode();
        d.pdf.getDocumentCatalog().setDocumentOutline(outline);
    }

    /**
     * A table ruled as LaTeX's {@code tabular{|l|r|r|}} with {@code \\hline} sets it: thin horizontal and vertical
     * rules round every cell, each rule its own filled box as pdfTeX paints it, a word or a number in each. Rules and text, no drawing: the words stay text.
     */
    private static void ruledTable(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            PDFont f = d.sans();
            float x = 20 * MM, y = H - 30 * MM;
            text(cs, f, 11, x, y, "The keepers and their years at the light, as the ledger lists them:");
            String[][] rows = { { "Keeper", "From", "Years" }, { "Anna", "1961", "12" }, { "Bruno", "1973", "15" }, { "Clara", "1988", "13" } };
            float[] cols = { x, x + 110, x + 190, x + 260 };
            float top = y - 14, row = 18;
            for (int r = 0; r <= rows.length; r++) { cs.addRect(cols[0], top - r * row - 0.2f, cols[3] - cols[0], 0.4f); cs.fill(); }   // pdfTeX: a rule is a filled box
            for (float c : cols) { cs.addRect(c - 0.2f, top - rows.length * row, 0.4f, rows.length * row); cs.fill(); }
            for (int r = 0; r < rows.length; r++)
                for (int c = 0; c < 3; c++) text(cs, f, 11, cols[c] + 5, top - r * row - 13, rows[r][c]);
            text(cs, f, 11, x, top - rows.length * row - 24, "The fourth keeper never came: the lamp was made automatic the year Clara left.");
        }
    }

    /** A line opening on a run-in label: {@code label} in one font, the rest of the line in another, set on. */
    private static void runIn(PDPageContentStream cs, float y, PDFont labelFont, String label, PDFont font, String rest) throws IOException {
        cs.beginText();
        cs.newLineAtOffset(20 * MM, y);
        cs.setFont(labelFont, 12);
        cs.showText(label);
        cs.setFont(font, 12);
        cs.showText(rest);
        cs.endText();
    }

    /** Liberation Sans as a simple TrueType renamed as pdfTeX names a font: a subset tag and the TeX name, no weight. */
    private static PDFont texFont(Doc d, String name) throws IOException {
        PDTrueTypeFont f = PDTrueTypeFont.load(d.pdf, liberation(), WinAnsiEncoding.INSTANCE);
        String tagged = "ABCDEF+" + name;
        f.getCOSObject().setName(COSName.BASE_FONT, tagged);
        f.getFontDescriptor().setFontName(tagged);
        f.getFontDescriptor().getCOSObject().removeItem(COSName.FONT_WEIGHT);
        if (name.startsWith("CMMI")) f.getFontDescriptor().setItalicAngle(-14.04f);   // math italic, as TeX declares it
        return f;
    }

    private static void cjk(Doc d, PDPageContentStream cs) throws IOException {
        String s = "日本語のテキスト 漢字 ひらがな";
        text(cs, boxes(d.pdf, s, 1.0), 24, 20 * MM, H - 55 * MM, s);
        text(cs, d.sans(), 11, 20 * MM, H - 70 * MM, "(a glyf font compiled by the engine -> Type0 / CIDFontType2)");
    }

    private static void unicode(Doc d, PDPageContentStream cs) throws IOException {
        float y = H - 50 * MM;
        for (String r : List.of("Accents: àâ ä éè êë îï ôö ùû ç — Æœ ß", "Greek: αβγδ ΔΣΩ — μ ≈ π·r²",
                "Cyrillic: Привет мир — Здравствуйте", "Symbols: € £ ¥ © ® ™ † ‡ … — “ ” ‘ ’")) {
            text(cs, d.sans(), 15, 20 * MM, y, r);
            y -= 11 * MM;
        }
    }

    private static void rtl(Doc d, PDPageContentStream cs) throws IOException {
        text(cs, d.sans(), 16, 20 * MM, H - 52 * MM, "Hebrew: שלום עולם");
        String arabic = "السلام عليكم";                      // logical order, no shaping: the codepoints as stored
        text(cs, d.sans(), 16, 20 * MM, H - 66 * MM, "Arabic codepoints:");
        text(cs, boxes(d.pdf, arabic, 0.6), 16, 75 * MM, H - 66 * MM, arabic);
    }

    private static void rotated(Doc d, PDPageContentStream cs) throws IOException {
        for (int deg : new int[] { 0, 45, 90, 180, 270 }) {
            cs.saveGraphicsState();
            cs.transform(Matrix.getTranslateInstance(A4.getWidth() / 2, H / 2 - 10 * MM));
            cs.transform(Matrix.getRotateInstance(Math.toRadians(deg), 0, 0));
            text(cs, d.sans(), 14, 0, 0, "  rotated " + deg + "°");
            cs.restoreGraphicsState();
        }
    }

    private static void renderModes(Doc d, PDPageContentStream cs) throws IOException {
        float y = H - 50 * MM;
        cs.setStrokingColor(Color.BLACK);
        cs.setLineWidth(0.5f);
        Object[][] modes = { { RenderingMode.FILL, "Mode 0 fill", new Color(25, 50, 180) },
                             { RenderingMode.STROKE, "Mode 1 stroke", new Color(180, 25, 25) },
                             { RenderingMode.FILL_STROKE, "Mode 2 fill+stroke", new Color(25, 128, 50) },
                             { RenderingMode.NEITHER, "INVISIBLE_OCR_LAYER_TOKEN", Color.BLACK } };
        for (Object[] m : modes) {
            cs.setNonStrokingColor((Color) m[2]);
            cs.beginText();
            cs.setFont(d.sans(), 26);
            cs.setRenderingMode((RenderingMode) m[0]);
            cs.newLineAtOffset(20 * MM, y);
            cs.showText((String) m[1]);
            cs.endText();
            y -= 16 * MM;
        }
        // the clip modes paint as their low two bits say, THEN clip: each in its own q/Q, a stripe through it
        Object[][] clips = { { RenderingMode.FILL_CLIP, "Mode 4" }, { RenderingMode.STROKE_CLIP, "Mode 5" },
                             { RenderingMode.FILL_STROKE_CLIP, "Mode 6" } };
        float x = 20 * MM;
        for (Object[] m : clips) {
            cs.saveGraphicsState();
            cs.setNonStrokingColor(new Color(25, 50, 180));
            cs.beginText();
            cs.setFont(d.sans(), 26);
            cs.setRenderingMode((RenderingMode) m[0]);
            cs.newLineAtOffset(x, y);
            cs.showText((String) m[1]);
            cs.endText();
            cs.setNonStrokingColor(new Color(230, 128, 25));
            cs.addRect(x, y + 4, 60 * MM, 4);
            cs.fill();
            cs.restoreGraphicsState();
            x += 55 * MM;
        }
    }

    /** Big text as a CLIP (Tr 7 paints nothing), then a picture painted THROUGH the glyph outlines. */
    private static void clipImage(Doc d, PDPageContentStream cs) throws IOException {
        cs.saveGraphicsState();
        cs.beginText();
        cs.setFont(d.sans(), 64);
        cs.setRenderingMode(RenderingMode.NEITHER_CLIP);
        cs.newLineAtOffset(20 * MM, H - 80 * MM);
        cs.showText("CLIP");
        cs.endText();
        cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(256, 160), 0.88f), 18 * MM, H - 92 * MM, 130 * MM, 28 * MM);
        cs.restoreGraphicsState();
    }

    private static void tinyLeading(Doc d, PDPageContentStream cs) throws IOException {
        cs.beginText();
        cs.setFont(d.sans(), 4.5f);
        cs.setLeading(4.0f);                                  // leading < size: baselines overlap
        cs.newLineAtOffset(20 * MM, H - 45 * MM);
        for (int i = 0; i < 40; i++) {
            cs.showText(String.format("line %02d tiny-text-overlap-%02d 0123456789 abcdefghij", i, i));
            cs.newLine();
        }
        cs.endText();
    }

    // ── vector ───────────────────────────────────────────────────────────────────

    /** A plot as TikZ draws one: a frame, a dashed guide down and one across, a curve, and a legend box in a
     *  corner over the guides, its words inside. Rules that close boxes, and the boxes overlap: no table. */
    private static void chart(Doc d, PDPageContentStream cs) throws IOException {
        float x0 = 40 * MM, y0 = H - 140 * MM, w = 120 * MM, h = 70 * MM;
        cs.setStrokingColor(Color.BLACK);
        cs.setLineWidth(0.6f);
        cs.addRect(x0, y0, w, h);
        cs.stroke();
        cs.setLineDashPattern(new float[] { 2, 2 }, 0);
        cs.moveTo(x0 + 0.7f * w, y0); cs.lineTo(x0 + 0.7f * w, y0 + h);
        cs.moveTo(x0, y0 + 0.35f * h); cs.lineTo(x0 + w, y0 + 0.35f * h);
        cs.stroke();
        cs.setLineDashPattern(new float[0], 0);
        cs.setStrokingColor(new Color(200, 30, 30));
        cs.moveTo(x0, y0 + h / 2);
        for (int i = 1; i <= 60; i++) cs.lineTo(x0 + w * i / 60f, (float) (y0 + h / 2 + 0.4 * h * Math.sin(i / 4.0)));
        cs.stroke();
        cs.setStrokingColor(Color.BLACK);
        float lx = x0 + 0.62f * w, ly = y0 + 0.62f * h;
        cs.setNonStrokingColor(Color.WHITE);
        cs.addRect(lx, ly, 0.35f * w, 0.33f * h);
        cs.fillAndStroke();
        cs.setNonStrokingColor(Color.BLACK);
        text(cs, d.sans(), 9, lx + 4 * MM, ly + 0.33f * h - 7 * MM, "measured");
        text(cs, d.sans(), 9, lx + 4 * MM, ly + 0.33f * h - 13 * MM, "guide line");
        text(cs, d.sans(), 9, x0 + 0.7f * w + 1 * MM, y0 + 2 * MM, "0.7");
        text(cs, d.sans(), 9, x0 + 1 * MM, y0 + 0.35f * h + 1 * MM, "0.35");
        text(cs, d.sans(), 10, x0, y0 - 10 * MM, "Figure 1: a curve against its guides.");
    }

    private static void shapes(Doc d, PDPageContentStream cs) throws IOException {
        cs.setStrokingColor(Color.BLACK);
        cs.moveTo(20 * MM, H - 40 * MM);                                    // « m S S », as TikZ writes it: the
        cs.stroke();                                                        // second S strokes no path at all
        cs.stroke();
        cs.setNonStrokingColor(new Color(230, 217, 51));
        cs.addRect(20 * MM, H - 80 * MM, 40 * MM, 25 * MM);
        cs.fillAndStroke();
        cs.setNonStrokingColor(new Color(51, 153, 230));
        ellipse(cs, 110 * MM, H - 68 * MM, 14 * MM, 14 * MM);
        cs.fillAndStroke();
        cs.setNonStrokingColor(new Color(204, 77, 77));
        ellipse(cs, 157.5f * MM, H - 70 * MM, 17.5f * MM, 10 * MM);
        cs.fill();
        cs.setLineWidth(2);
        cs.moveTo(20 * MM, H - 110 * MM);
        cs.curveTo(50 * MM, H - 90 * MM, 90 * MM, H - 130 * MM, 120 * MM, H - 110 * MM);
        cs.stroke();
    }

    private static void clipping(Doc d, PDPageContentStream cs) throws IOException {
        cs.saveGraphicsState();
        ellipse(cs, 80 * MM, H - 80 * MM, 30 * MM, 30 * MM);
        cs.clip();
        cs.setNonStrokingColor(new Color(51, 128, 230));
        for (int i = 0; i < 200; i += 6) cs.addRect(20 * MM, H - 120 * MM + i, 120 * MM, 3);
        cs.fill();
        cs.restoreGraphicsState();
    }

    /** Clips that cut nothing — twelve tiles, each to its own square; a line of text in a wide frame — and one that does,
     *  stated anew for each of the two bars it cuts. */
    private static void idleClips(Doc d, PDPageContentStream cs) throws IOException {
        BufferedImage tile = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) tile.setRGB(x, y, x * 8 + 60 << 16 | y * 8 + 60 << 8 | 160);
        var im = LosslessFactory.createFromImage(d.pdf, tile);
        for (int i = 0; i < 12; i++) {
            float x = 20 * MM + i % 4 * 40, y = H - 80 * MM + i / 4 * 40;
            cs.saveGraphicsState();
            cs.addRect(x, y, 40, 40);
            cs.clip();
            cs.drawImage(im, x, y, 40, 40);
            cs.restoreGraphicsState();
        }
        for (int i = 0; i < 2; i++) {
            cs.saveGraphicsState();
            cs.addRect(20 * MM, H - 160 * MM, 60, 60);
            cs.clip();
            cs.setNonStrokingColor(new Color(20, 90 + i * 80, 60));
            cs.addRect(15 * MM, H - 158 * MM + i * 30, 120, 12);
            cs.fill();
            cs.restoreGraphicsState();
        }
        cs.saveGraphicsState();
        cs.addRect(15 * MM, H - 190 * MM, 160 * MM, 20 * MM);
        cs.clip();
        text(cs, d.sans(), 12, 20 * MM, H - 180 * MM, "A frame round this line cuts nothing of it.");
        cs.restoreGraphicsState();
    }

    private static void transforms(Doc d, PDPageContentStream cs) throws IOException {
        cs.saveGraphicsState();
        cs.transform(Matrix.getTranslateInstance(60 * MM, H - 80 * MM));
        cs.transform(Matrix.getRotateInstance(Math.toRadians(20), 0, 0));
        cs.transform(Matrix.getScaleInstance(1.4f, 0.8f));
        cs.setNonStrokingColor(new Color(102, 51, 179));
        cs.addRect(0, 0, 30 * MM, 18 * MM);
        cs.fill();
        cs.restoreGraphicsState();
        cs.saveGraphicsState();
        cs.transform(new Matrix(1, 0, 0.4f, 1, 110 * MM, H - 90 * MM));     // skew
        cs.setNonStrokingColor(new Color(230, 128, 25));
        cs.addRect(0, 0, 28 * MM, 18 * MM);
        cs.fill();
        cs.restoreGraphicsState();
    }

    private static void gradient(Doc d, PDPageContentStream cs) throws IOException {
        cs.saveGraphicsState();
        cs.addRect(20 * MM, H - 90 * MM, 75 * MM, 40 * MM);
        cs.clip();
        cs.shadingFill(shading(2, new float[] { 20 * MM, H - 90 * MM, 95 * MM, H - 50 * MM },
                new float[] { 1, 0.37f, 0.23f }, new float[] { 0.17f, 0.36f, 1 }));
        cs.restoreGraphicsState();
        cs.saveGraphicsState();
        ellipse(cs, 135 * MM, H - 70 * MM, 22 * MM, 22 * MM);
        cs.clip();
        cs.shadingFill(shading(3, new float[] { 135 * MM, H - 70 * MM, 0, 135 * MM, H - 70 * MM, 22 * MM },
                new float[] { 1, 1, 1 }, new float[] { 0.12f, 0.54f, 0.3f }));
        cs.restoreGraphicsState();
        // A radial whose start circle has a radius and whose START does not extend (nothing inside it): what
        // SVG cannot say (FORMAT §B3 fr, data-extend); `sh` under a clip lands as a gradient on a path.
        cs.saveGraphicsState();
        cs.addRect(20 * MM, H - 150 * MM, 60 * MM, 50 * MM);
        cs.clip();
        cs.shadingFill(shading(3, new float[] { 50 * MM, H - 125 * MM, 6 * MM, 50 * MM, H - 125 * MM, 20 * MM },
                new float[] { 0.95f, 0.8f, 0.2f }, new float[] { 0.5f, 0.1f, 0.6f }, false, true));
        cs.restoreGraphicsState();
        // A triangle filled with a mesh SHADING PATTERN (free-form, type 4: TikZ/pgfplots paints a surface's
        // patches so): no ramp the model holds, so the page's own pixels, never a grey slab.
        float x0 = 110 * MM, y0 = H - 150 * MM, x1 = 180 * MM, y1 = H - 100 * MM;
        COSStream mesh = d.pdf.getDocument().createCOSStream();
        mesh.setInt(COSName.SHADING_TYPE, 4);
        mesh.setItem(COSName.COLORSPACE, COSName.DEVICERGB);
        mesh.setInt(COSName.BITS_PER_COORDINATE, 16);
        mesh.setInt(COSName.BITS_PER_COMPONENT, 8);
        mesh.setInt(COSName.BITS_PER_FLAG, 8);
        mesh.setItem(COSName.DECODE, floats(x0, x1, y0, y1, 0, 1, 0, 1, 0, 1));
        try (var out = mesh.createOutputStream()) {
            int[][] v = { { 0, 0, 230, 20, 20 }, { 65535, 0, 20, 20, 230 }, { 0, 65535, 230, 20, 230 },     // green low
                          { 65535, 0, 20, 20, 230 }, { 65535, 65535, 120, 20, 240 }, { 0, 65535, 230, 20, 230 } };  // all over: no grey
            for (int[] p : v) out.write(new byte[] { 0, (byte) (p[0] >> 8), (byte) p[0], (byte) (p[1] >> 8), (byte) p[1],
                                                     (byte) p[2], (byte) p[3], (byte) p[4] });
        }
        var pattern = new org.apache.pdfbox.pdmodel.graphics.pattern.PDShadingPattern();
        pattern.setShading(PDShading.create(mesh));
        PDPage page = d.pdf.getPage(d.pdf.getNumberOfPages() - 1);
        COSName name = page.getResources().add(pattern);
        cs.setNonStrokingColor(new org.apache.pdfbox.pdmodel.graphics.color.PDColor(name,
                new org.apache.pdfbox.pdmodel.graphics.color.PDPattern(null)));
        cs.moveTo(x0 + 5 * MM, y0 + 5 * MM);
        cs.lineTo(x1 - 5 * MM, y0 + 10 * MM);
        cs.lineTo((x0 + x1) / 2, y1 - 5 * MM);
        cs.closePath();
        cs.fill();
    }

    /**
     * Soft masks, everywhere the model cannot say them: a luminosity mask (a white-to-black ramp) over a fill, a
     * stroke, a line of text and an image, each over a backdrop and under text painted after; then two masked
     * groups — a luminosity mask whose CMYK backdrop [0 0 0 0] is WHITE, and an alpha mask. Page 2 repeats a
     * masked fill on a page turned by /Rotate 90.
     */
    private static void softMask(Doc d) throws IOException {
        PDExtendedGraphicsState ramp = mask(d, COSName.LUMINOSITY, null, null, fcs -> {
            fcs.shadingFill(shading(2, new float[] { 20 * MM, 0, 190 * MM, 0 }, new float[] { 1, 1, 1 }, new float[] { 0, 0, 0 }));
        });
        try (var cs = d.page(A4)) {
            d.header(cs, "vector_soft_mask");
            cs.setNonStrokingColor(new Color(250, 236, 160));                       // the backdrop the mask lets through
            cs.addRect(15 * MM, H - 175 * MM, 180 * MM, 140 * MM);
            cs.fill();
            cs.saveGraphicsState();
            cs.setGraphicsStateParameters(ramp);
            cs.setNonStrokingColor(new Color(30, 70, 200));
            cs.addRect(20 * MM, H - 70 * MM, 170 * MM, 25 * MM);
            cs.fill();
            cs.setStrokingColor(new Color(200, 30, 30));
            cs.setLineWidth(8);
            cs.moveTo(20 * MM, H - 80 * MM);
            cs.lineTo(190 * MM, H - 80 * MM);
            cs.stroke();
            cs.setNonStrokingColor(new Color(20, 120, 40));
            text(cs, d.sans(), 28, 20 * MM, H - 98 * MM, "Masked text, fading out");
            cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(256, 160), 0.88f), 20 * MM, H - 125 * MM, 170 * MM, 22 * MM);
            cs.restoreGraphicsState();

            // A CMYK luminosity mask with a WHITE backdrop: everything shows but the black square it paints.
            PDExtendedGraphicsState white = mask(d, COSName.LUMINOSITY, PDDeviceCMYK.INSTANCE, new float[] { 0, 0, 0, 0 }, fcs -> {
                fcs.setNonStrokingColor(new PDColor(new float[] { 0, 0, 0, 1 }, PDDeviceCMYK.INSTANCE));
                fcs.addRect(40 * MM, H - 160 * MM, 15 * MM, 15 * MM);
                fcs.fill();
            });
            cs.saveGraphicsState();
            cs.setGraphicsStateParameters(white);
            cs.drawForm(group(d, new Color(0, 150, 90), 20 * MM, H - 170 * MM, 55 * MM, 35 * MM));
            cs.restoreGraphicsState();
            // An ALPHA mask: the group's coverage, not its colours — two bands at full and at 30 % alpha.
            PDExtendedGraphicsState alpha = mask(d, COSName.ALPHA, null, null, fcs -> {
                fcs.setNonStrokingColor(Color.BLACK);
                fcs.addRect(100 * MM, H - 170 * MM, 40 * MM, 35 * MM);
                fcs.fill();
                PDExtendedGraphicsState faint = new PDExtendedGraphicsState();
                faint.setNonStrokingAlphaConstant(0.3f);
                fcs.setGraphicsStateParameters(faint);
                fcs.addRect(140 * MM, H - 170 * MM, 45 * MM, 35 * MM);
                fcs.fill();
            });
            cs.saveGraphicsState();
            cs.setGraphicsStateParameters(alpha);
            cs.drawForm(group(d, new Color(150, 0, 120), 100 * MM, H - 170 * MM, 85 * MM, 35 * MM));
            cs.restoreGraphicsState();

            cs.setNonStrokingColor(Color.BLACK);                                     // painted AFTER, over the masks
            text(cs, d.sans(), 11, 22 * MM, H - 64 * MM, "Text painted after the mask, over it");
        }
        try (var cs = d.page(A4)) {
            cs.setNonStrokingColor(new Color(250, 236, 160));
            cs.addRect(15 * MM, H - 120 * MM, 120 * MM, 80 * MM);
            cs.fill();
            cs.saveGraphicsState();
            cs.setGraphicsStateParameters(ramp);
            cs.setNonStrokingColor(new Color(30, 70, 200));
            cs.addRect(25 * MM, H - 90 * MM, 90 * MM, 30 * MM);
            cs.fill();
            cs.restoreGraphicsState();
            cs.setNonStrokingColor(Color.BLACK);
            text(cs, d.sans(), 14, 25 * MM, H - 100 * MM, "Masked fill on a page turned by /Rotate 90");
        }
        d.pdf.getPage(1).setRotation(90);
    }

    private interface Drawing { void draw(PDFormContentStream cs) throws IOException; }

    /** An ExtGState whose /SMask is a group of the given subtype painted by {@code content} — in {@code cs}
     *  (none = the page's), with backdrop {@code bc} when given. */
    private static PDExtendedGraphicsState mask(Doc d, COSName subtype, PDColorSpace cs, float[] bc, Drawing content) throws IOException {
        PDFormXObject g = new PDFormXObject(d.pdf);
        g.setBBox(A4);
        g.setResources(new PDResources());
        COSDictionary attrs = new COSDictionary();
        attrs.setItem(COSName.S, COSName.TRANSPARENCY);
        if (cs != null) attrs.setItem(COSName.CS, cs.getCOSObject());
        g.getCOSObject().setItem(COSName.GROUP, attrs);
        try (var fcs = new PDFormContentStream(g)) { content.draw(fcs); }
        COSDictionary sm = new COSDictionary();
        sm.setItem(COSName.TYPE, COSName.MASK);
        sm.setItem(COSName.S, subtype);
        sm.setItem(COSName.G, g);
        if (bc != null) { COSArray a = new COSArray(); for (float v : bc) a.add(new COSFloat(v)); sm.setItem(COSName.BC, a); }
        PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
        gs.getCOSObject().setItem(COSName.SMASK, sm);
        return gs;
    }

    /** A transparency group painting one rectangle — what a masked {@code Do} draws. */
    private static PDFormXObject group(Doc d, Color c, float x, float y, float w, float h) throws IOException {
        PDFormXObject g = new PDFormXObject(d.pdf);
        g.setBBox(A4);
        g.setResources(new PDResources());
        COSDictionary attrs = new COSDictionary();
        attrs.setItem(COSName.S, COSName.TRANSPARENCY);
        g.getCOSObject().setItem(COSName.GROUP, attrs);
        try (var fcs = new PDFormContentStream(g)) {
            fcs.setNonStrokingColor(c);
            fcs.addRect(x, y, w, h);
            fcs.fill();
        }
        return g;
    }

    private static void dashCaps(Doc d, PDPageContentStream cs) throws IOException {
        float y = H - 50 * MM;
        float[][] dashes = { {}, { 6, 3 }, { 1, 4 }, { 10, 4, 2, 4 } };
        int[] caps = { 0, 1, 2, 0 };
        for (int i = 0; i < dashes.length; i++) {
            cs.saveGraphicsState();
            cs.setLineWidth(4);
            cs.setLineDashPattern(dashes[i], i == 3 ? 0.00001f : 0);           // with the two after it, a default but for the last figure,
            if (i == 3) {                                                      // as Corel states its own: written, it is the default
                cs.setMiterLimit(10.00001f);
                var full = new PDExtendedGraphicsState();
                full.setStrokingAlphaConstant(0.999999f);
                cs.setGraphicsStateParameters(full);
            }
            cs.setLineCapStyle(caps[i]);
            cs.setLineJoinStyle(i % 3);
            cs.moveTo(20 * MM, y);
            cs.lineTo(150 * MM, y);
            cs.stroke();
            cs.restoreGraphicsState();
            y -= 12 * MM;
        }
    }

    /** What an SVG becomes once a producer draws it: a stroked rect, a circle, a polygon, a quadratic. */
    private static void svgLike(Doc d, PDPageContentStream cs) throws IOException {
        cs.saveGraphicsState();
        cs.transform(new Matrix(1, 0, 0, -1, 20 * MM, H - 50 * MM));      // the SVG's Y-down frame
        cs.setNonStrokingColor(new Color(0xEE, 0xEE, 0xFF));
        cs.setStrokingColor(new Color(0x22, 0x22, 0x99));
        cs.setLineWidth(2);
        cs.addRect(2, 2, 176, 116);
        cs.fillAndStroke();
        cs.setNonStrokingColor(new Color(0xEE, 0x66, 0x33));
        ellipse(cs, 50, 60, 35, 35);
        cs.fill();
        cs.setNonStrokingColor(new Color(0x22, 0xAA, 0x88));
        cs.setStrokingColor(new Color(0x00, 0x66, 0x33));
        cs.setLineWidth(3);
        cs.moveTo(110, 20); cs.lineTo(160, 100); cs.lineTo(100, 100); cs.closePath();
        cs.fillAndStroke();
        cs.setStrokingColor(new Color(0x33, 0x00, 0x66));
        cs.setLineWidth(4);
        cs.moveTo(120, 30);
        cs.curveTo(140, 50, 140, 70, 120, 90);                     // Q150,60 raised to a cubic
        cs.stroke();
        cs.restoreGraphicsState();
    }

    // ── colour ───────────────────────────────────────────────────────────────────

    private static void rgb(Doc d, PDPageContentStream cs) throws IOException {
        float x = 20 * MM;
        for (Color c : List.of(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN, Color.MAGENTA)) {
            cs.setNonStrokingColor(c);
            cs.addRect(x, H - 70 * MM, 22 * MM, 22 * MM);
            cs.fillAndStroke();
            x += 26 * MM;
        }
    }

    private static void cmyk(Doc d, PDPageContentStream cs) throws IOException {
        float x = 20 * MM;
        for (float[] c : new float[][] { { 0, 1, 1, 0 }, { 1, 0, 1, 0 }, { 1, 1, 0, 0 }, { 0, 0, 0, 1 }, { 0, 0, 0, 0.4f } }) {
            cs.setNonStrokingColor(new PDColor(c, PDDeviceCMYK.INSTANCE));
            cs.addRect(x, H - 70 * MM, 26 * MM, 26 * MM);
            cs.fillAndStroke();
            x += 30 * MM;
        }
        cs.setNonStrokingColor(Color.BLACK);
        text(cs, d.sans(), 10, 20 * MM, H - 80 * MM, "CMYK 0,1,1,0 / 1,0,1,0 / 1,1,0,0 / K");
    }

    /** A gradient with transparency as a browser writes it: a square filled with a tiling pattern of ONE cell, large as
     *  the page, that paints a blue shading under a soft mask made of another; all of it in a form set down small and
     *  turned over. Opaque at its top, nothing at its foot (gate CELL). A quarter of the square lies past the cell,
     *  off what the form shows. */
    private static void loneCell(Doc d, PDPageContentStream cs) throws IOException {
        var toRight = new org.apache.pdfbox.util.Matrix(1, 0, 0, 1, 100, 0);
        var fade = shadingPattern(shading(2, new float[] { 0, 0, 0, 240 }, new float[] { 1, 1, 1 }, new float[] { 0, 0, 0 }), toRight);
        var blue = shadingPattern(shading(2, new float[] { 0, 0, 240, 0 }, new float[] { 0.1f, 0.2f, 0.8f }, new float[] { 0.1f, 0.2f, 0.8f }), toRight);
        PDExtendedGraphicsState seen = mask(d, COSName.LUMINOSITY, PDDeviceRGB.INSTANCE, null, m -> { });
        PDFormXObject g = new PDFormXObject(((COSDictionary) seen.getCOSObject().getDictionaryObject(COSName.SMASK)).getCOSStream(COSName.G));
        g.setBBox(new PDRectangle(0, 0, 1600, 2000));
        try (var fcs = new PDFormContentStream(g)) {
            fcs.setNonStrokingColor(new org.apache.pdfbox.pdmodel.graphics.color.PDColor(g.getResources().add(fade), new org.apache.pdfbox.pdmodel.graphics.color.PDPattern(g.getResources())));
            fcs.addRect(0, 0, 1600, 2000);
            fcs.fill();
        }
        var cell = new org.apache.pdfbox.pdmodel.graphics.pattern.PDTilingPattern();
        cell.setPaintType(org.apache.pdfbox.pdmodel.graphics.pattern.PDTilingPattern.PAINT_COLORED);
        cell.setTilingType(org.apache.pdfbox.pdmodel.graphics.pattern.PDTilingPattern.TILING_CONSTANT_SPACING);
        cell.setBBox(new PDRectangle(0, 0, 1600, 2000));
        cell.setXStep(1600);
        cell.setYStep(2000);
        cell.setResources(new PDResources());
        COSName gs = cell.getResources().add(seen), p = cell.getResources().add(blue);
        try (OutputStream out = cell.getContentStream().createOutputStream()) {
            out.write(("/" + gs.getName() + " gs /Pattern cs /" + p.getName() + " scn 0 0 1600 2000 re f").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }
        PDFormXObject form = new PDFormXObject(d.pdf);
        form.setResources(new PDResources());
        form.setBBox(new PDRectangle(100, 0, 240, 240));
        COSDictionary attrs = new COSDictionary();
        attrs.setItem(COSName.S, COSName.TRANSPARENCY);
        form.getCOSObject().setItem(COSName.GROUP, attrs);
        try (var fcs = new PDFormContentStream(form)) {
            fcs.setNonStrokingColor(new org.apache.pdfbox.pdmodel.graphics.color.PDColor(form.getResources().add(cell), new org.apache.pdfbox.pdmodel.graphics.color.PDPattern(form.getResources())));
            fcs.addRect(100, -80, 240, 320);
            fcs.fill();
        }
        cs.setNonStrokingColor(new Color(60, 60, 60));
        cs.addRect(40, 40, 510, 300);                          // ink enough that PDFBox's own mistake on the square is a trace of it
        cs.fill();
        cs.setNonStrokingColor(new Color(255, 220, 120));
        cs.addRect(200, 500, 60, 60);
        cs.fill();
        cs.saveGraphicsState();
        cs.transform(new org.apache.pdfbox.util.Matrix(0.25f, 0, 0, -0.25f, 175, 560));
        cs.drawForm(form);
        cs.restoreGraphicsState();
    }

    private static org.apache.pdfbox.pdmodel.graphics.pattern.PDShadingPattern shadingPattern(PDShading s, org.apache.pdfbox.util.Matrix at) {
        var p = new org.apache.pdfbox.pdmodel.graphics.pattern.PDShadingPattern();
        p.setShading(s);
        p.setMatrix(at.createAffineTransform());
        return p;
    }

    /** A hatched bar, as a chart draws one: a coloured tiling pattern (blue cell, white diagonal) fills a
     *  rectangle. The model cannot vectorise it and crops it from the reference raster — which must draw the
     *  cell's plain fills, or the bar tiles nothing. */
    private static void tiling(Doc d, PDPageContentStream cs) throws IOException {
        org.apache.pdfbox.pdmodel.graphics.pattern.PDTilingPattern hatch = new org.apache.pdfbox.pdmodel.graphics.pattern.PDTilingPattern();
        hatch.setPaintType(org.apache.pdfbox.pdmodel.graphics.pattern.PDTilingPattern.PAINT_COLORED);
        hatch.setTilingType(org.apache.pdfbox.pdmodel.graphics.pattern.PDTilingPattern.TILING_CONSTANT_SPACING);
        hatch.setBBox(new PDRectangle(0, 0, 12, 12));
        hatch.setXStep(12);
        hatch.setYStep(12);
        hatch.setResources(new org.apache.pdfbox.pdmodel.PDResources());
        try (OutputStream os = hatch.getContentStream().createOutputStream()) {
            os.write("0.25 0.35 0.95 rg 0 0 12 12 re f 1 1 1 RG 2 w 0 0 m 12 12 l S".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }
        org.apache.pdfbox.cos.COSName name = d.pdf.getPage(d.pdf.getNumberOfPages() - 1).getResources().add(hatch);
        cs.setNonStrokingColor(new PDColor(name, new org.apache.pdfbox.pdmodel.graphics.color.PDPattern(null)));
        cs.addRect(30 * MM, H - 160 * MM, 30 * MM, 110 * MM);
        cs.fill();
        cs.setNonStrokingColor(Color.BLACK);
        text(cs, d.sans(), 10, 70 * MM, H - 60 * MM, "A bar filled with a hatched tiling pattern");
    }

    /** A genuine Separation colour space with a Type 2 tint transform to DeviceCMYK. */
    private static void spot(Doc d, PDPageContentStream cs) throws IOException {
        PDSeparation sep = new PDSeparation();
        sep.setColorantName("PANTONE-1655-C");
        sep.setAlternateColorSpace(PDDeviceCMYK.INSTANCE);
        sep.setTintTransform(type2(new float[] { 0, 0, 0, 0 }, new float[] { 0, 0.9f, 1, 0 }));
        cs.setNonStrokingColor(new PDColor(new float[] { 1 }, sep));
        cs.addRect(56, 640, 150, 70);
        cs.fill();
        cs.setNonStrokingColor(new PDColor(new float[] { 0.5f }, sep));
        cs.addRect(230, 640, 150, 70);
        cs.fill();
        cs.setNonStrokingColor(Color.BLACK);
        text(cs, d.sans(), 10, 20 * MM, H - 95 * MM, "Two rects use a Separation 'PANTONE-1655-C' (tints 1.0 and 0.5)");
    }

    private static void alpha(Doc d, PDPageContentStream cs) throws IOException {
        PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
        gs.setNonStrokingAlphaConstant(0.5f);
        cs.saveGraphicsState();
        cs.setGraphicsStateParameters(gs);
        cs.setNonStrokingColor(new Color(230, 25, 25));
        ellipse(cs, 70 * MM, H - 70 * MM, 24 * MM, 24 * MM);
        cs.fill();
        cs.setNonStrokingColor(new Color(25, 77, 230));
        ellipse(cs, 95 * MM, H - 70 * MM, 24 * MM, 24 * MM);
        cs.fill();
        cs.restoreGraphicsState();
    }

    // ── images ───────────────────────────────────────────────────────────────────

    private static void jpegRgb(Doc d, PDPageContentStream cs) throws IOException {
        cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(256, 160), 0.88f), 20 * MM, H - 95 * MM, 80 * MM, 50 * MM);
    }

    private static void pngAlpha(Doc d, PDPageContentStream cs) throws IOException {
        cs.setNonStrokingColor(new Color(217, 217, 153));
        cs.addRect(18 * MM, H - 100 * MM, 90 * MM, 60 * MM);
        cs.fill();
        BufferedImage img = new BufferedImage(160, 160, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(220, 40, 40, 200));
        g.fillOval(10, 10, 140, 140);
        g.setColor(new Color(40, 80, 220, 140));
        g.fillRect(60, 60, 90, 90);
        g.dispose();
        cs.drawImage(LosslessFactory.createFromImage(d.pdf, img), 25 * MM, H - 95 * MM, 50 * MM, 50 * MM);   // SMask
    }

    /** DCTDecode in DeviceCMYK: the JPEG flavour most tools mishandle. */
    private static void jpegCmyk(Doc d, PDPageContentStream cs) throws IOException {
        cs.drawImage(cmykPhoto(d), 20 * MM, H - 90 * MM, 70 * MM, 45 * MM);
    }

    private static PDImageXObject cmykPhoto(Doc d) throws IOException {
        WritableRaster r = Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE, 200, 130, 4, null);
        for (int y = 0; y < 130; y++)
            for (int x = 0; x < 200; x++) r.setPixel(x, y, new int[] { x % 256, (130 - y) * 2 % 256, (x + y) % 256, 20 });
        var bytes = new ByteArrayOutputStream();
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (var io = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(io);
            writer.write(null, new IIOImage(r, null, null), null);
        } finally { writer.dispose(); }
        return JPEGFactory.createFromByteArray(d.pdf, bytes.toByteArray());
    }

    /** Photographs seen through a mask, on a coloured band that shows what lets it through. In paint order: a JPEG that
     *  fades into an oval; the same JPEG through a mask of half its size; a CMYK one; one deflated over its JPEG; one
     *  cut by a stencil twice as fine; one whose mask hides nothing; one whose colours are mixed with its mask
     *  (/Matte), which cannot be told apart from it; one in a profile that is not sRGB's. */
    private static void masked(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            d.header(cs, "image_masked");
            cs.setNonStrokingColor(new Color(0x2E, 0x8B, 0x57));
            for (int row = 0; row < 4; row++) { cs.addRect(15 * MM, H - (52 + 60 * row) * MM, 180 * MM, 12 * MM); cs.fill(); }
            byte[] jpeg = jpeg(photo(400, 250, 3)), other = jpeg(photo(400, 250, 5));
            var fades = JPEGFactory.createFromByteArray(d.pdf, jpeg);
            fades.getCOSObject().setItem(COSName.SMASK, oval(d, 400, 250));
            var half = JPEGFactory.createFromByteArray(d.pdf, jpeg);
            half.getCOSObject().setItem(COSName.SMASK, oval(d, 200, 125));
            var cmyk = cmykPhoto(d);
            cmyk.getCOSObject().setItem(COSName.SMASK, oval(d, 200, 130));
            var packed = new ByteArrayOutputStream();
            try (var z = new java.util.zip.DeflaterOutputStream(packed)) { z.write(other); }
            COSArray chain = new COSArray();
            chain.add(COSName.FLATE_DECODE);
            chain.add(COSName.DCT_DECODE);
            var deflated = new PDImageXObject(d.pdf, new ByteArrayInputStream(packed.toByteArray()), chain, 400, 250, 8, org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB.INSTANCE);
            deflated.getCOSObject().setItem(COSName.SMASK, oval(d, 400, 250));
            byte[] bits = new byte[100 * 500];                                   // 800 × 500, 1: not painted: a frame of 40 and a bar
            for (int y = 0; y < 500; y++) for (int x = 0; x < 100; x++) bits[y * 100 + x] = (byte) (y < 40 || y >= 460 || x < 5 || x >= 95 || x == 50 ? 0xFF : 0);
            var stencil = new PDImageXObject(d.pdf, new ByteArrayInputStream(bits), null, 800, 500, 1, org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray.INSTANCE);
            stencil.getCOSObject().removeItem(COSName.COLORSPACE);
            stencil.setStencil(true);
            var cut = JPEGFactory.createFromByteArray(d.pdf, other);
            cut.getCOSObject().setItem(COSName.MASK, stencil);
            BufferedImage white = new BufferedImage(40, 25, BufferedImage.TYPE_BYTE_GRAY);
            java.util.Arrays.fill(((java.awt.image.DataBufferByte) white.getRaster().getDataBuffer()).getData(), (byte) 255);
            var whole = JPEGFactory.createFromByteArray(d.pdf, jpeg);
            whole.getCOSObject().setItem(COSName.SMASK, LosslessFactory.createFromImage(d.pdf, white));
            var matte = JPEGFactory.createFromByteArray(d.pdf, jpeg);
            var mixed = oval(d, 400, 250);
            mixed.getCOSObject().setItem(COSName.MATTE, floats(0, 0, 0));
            matte.getCOSObject().setItem(COSName.SMASK, mixed);
            // the red of its own profile is not sRGB's: its bytes alone would change colour
            var screen = JPEGFactory.createFromByteArray(d.pdf, other);
            var icc = d.pdf.getDocument().createCOSStream();
            try (var out = icc.createOutputStream(COSName.FLATE_DECODE)) { out.write(java.awt.color.ICC_Profile.getInstance(java.awt.color.ColorSpace.CS_LINEAR_RGB).getData()); }
            icc.setInt(COSName.N, 3);
            COSArray based = new COSArray();
            based.add(COSName.ICCBASED);
            based.add(icc);
            screen.getCOSObject().setItem(COSName.COLORSPACE, based);
            screen.getCOSObject().setItem(COSName.SMASK, oval(d, 400, 250));
            int i = 0;
            for (var x : List.of(fades, half, cmyk, deflated, cut, whole, matte, screen)) {
                cs.drawImage(x, (20 + 90 * (i % 2)) * MM, H - (70 + 60 * (i / 2)) * MM, 80 * MM, 50 * MM);
                i++;
            }
            try (var alone = d.page(A4)) {                                     // one by itself, between two paragraphs: a figure of the text
                text(alone, d.sans(), 12, 20 * MM, H - 40 * MM, "The photograph below fades into the paper it is printed on.");
                alone.drawImage(fades, 20 * MM, H - 130 * MM, 120 * MM, 75 * MM);
                text(alone, d.sans(), 12, 20 * MM, H - 160 * MM, "The text goes on under it, as it does in any report.");
            }
        }
    }

    /** Stencils: one bit a pixel, painted in the current colour — what an OCR program and a fax write a page's letters
     *  as. In paint order: one in red; the same in blue; the same half seen, over a band; one whose {@code /Decode} says
     *  the reverse; one cut short in its data (what lacks is painted). On the second page, the first again. */
    private static void stencils(Doc d) throws IOException {
        int w = 604, h = 400, stride = (w + 7) / 8;                              // a width no byte ends on
        byte[] bits = new byte[stride * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if (Math.hypot(x - 300, (y - 200) * 1.4) > 260 || (x / 20 + y / 20) % 4 == 0) bits[y * stride + x / 8] |= (byte) (0x80 >> (x & 7));
        var one = stencil(d, bits, w, h);
        var reverse = stencil(d, bits, w, h);
        reverse.setDecode(floats(1, 0));
        var cut = stencil(d, java.util.Arrays.copyOf(bits, stride * 250), w, h);
        try (var cs = d.page(A4)) {
            d.header(cs, "image_stencil");
            cs.setNonStrokingColor(new Color(0xF2, 0xC1, 0x4E));
            cs.addRect(43, H - 411, 510, 34);                                    // on whole pixels: PDFBox gives a rectangle no soft edge
            cs.fill();
            Color[] ink = { new Color(200, 30, 40), new Color(20, 60, 180), Color.BLACK, new Color(0x2E, 0x8B, 0x57), new Color(90, 40, 120) };
            int i = 0;
            for (var x : List.of(one, one, one, reverse, cut)) {
                var gs = new org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState();
                gs.setNonStrokingAlphaConstant(i == 2 ? 0.5f : 1f);
                cs.setGraphicsStateParameters(gs);
                cs.setNonStrokingColor(ink[i]);
                cs.drawImage(x, (20 + 90 * (i % 2)) * MM, H - (90 + 65 * (i / 2)) * MM, 80 * MM, 53 * MM);
                i++;
            }
        }
        try (var cs = d.page(A4)) {
            cs.setNonStrokingColor(new Color(200, 30, 40));
            cs.drawImage(one, 20 * MM, H - 90 * MM, 80 * MM, 53 * MM);
        }
    }

    /** Pictures large enough to be decoded ahead of their page, one a page, all of a size: a scan of one bit a pixel, the same
     *  its values inverted, one in two colours of its own, one whose data stops half way, a CMYK photograph, the same inverted, one whose page calibrates its colours, one inside a form. */
    private static void large(Doc d) throws IOException {
        int w = 1213, h = 900, stride = (w + 7) / 8;
        byte[] bits = new byte[stride * h], ink = new byte[w * h * 4];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (Math.hypot(x - 600, y - 450) > 400 || (x / 40 + y / 40) % 4 == 0) bits[y * stride + x / 8] |= (byte) (0x80 >> (x & 7));
            int o = (y * w + x) * 4;
            ink[o] = (byte) (x * 255 / w); ink[o + 1] = (byte) (y * 255 / h); ink[o + 2] = (byte) (128 + 120 * Math.sin(x / 90.0 + y / 70.0)); ink[o + 3] = (byte) (x + y > 1700 ? 120 : y / 12);
        }
        var grey = org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray.INSTANCE;
        var cmyk = org.apache.pdfbox.pdmodel.graphics.color.PDDeviceCMYK.INSTANCE;
        var lookup = new COSArray();
        lookup.add(COSName.INDEXED); lookup.add(COSName.DEVICERGB); lookup.add(org.apache.pdfbox.cos.COSInteger.ONE);
        lookup.add(new org.apache.pdfbox.cos.COSString(new byte[] { 20, 40, 120, (byte) 250, (byte) 240, (byte) 200 }));
        byte[] half = java.util.Arrays.copyOf(bits, stride * 450);
        List<PDImageXObject> all = new ArrayList<>();
        for (byte[] b : List.of(bits, bits, bits, half)) all.add(new PDImageXObject(d.pdf, new ByteArrayInputStream(b), null, w, h, 1, grey));
        for (int i = 0; i < 2; i++) all.add(new PDImageXObject(d.pdf, new ByteArrayInputStream(ink), null, w, h, 8, cmyk));
        all.get(1).setDecode(floats(1, 0));
        all.get(2).getCOSObject().setItem(COSName.COLORSPACE, lookup);
        all.get(5).setDecode(floats(1, 0, 1, 0, 1, 0, 1, 0));
        for (int i = 0; i < all.size(); i++) try (var cs = d.page(A4)) {
            if (i == 0) d.header(cs, "image_large");
            cs.drawImage(all.get(i), 20 * MM, H - 170 * MM, 170 * MM, 126 * MM);
        }
        try (var cs = d.page(A4)) {                                                // the page says what DeviceRGB means on it: the picture alone does not
            var cal = new org.apache.pdfbox.pdmodel.graphics.color.PDCalRGB();
            cal.setGamma(new org.apache.pdfbox.pdmodel.graphics.color.PDGamma(floats(3, 3, 3)));
            ((org.apache.pdfbox.cos.COSDictionary) ((COSArray) cal.getCOSObject()).getObject(1)).setItem(COSName.WHITE_POINT, floats(1, 1, 1));
            cs.drawImage(LosslessFactory.createFromImage(d.pdf, photo(w, h, 5)), 20 * MM, H - 170 * MM, 170 * MM, 126 * MM);
            var page = d.pdf.getPage(d.pdf.getNumberOfPages() - 1);
            var spaces = new org.apache.pdfbox.cos.COSDictionary();
            spaces.setItem(COSName.DEFAULT_RGB, cal.getCOSObject());
            page.getResources().getCOSObject().setItem(COSName.COLORSPACE, spaces);
        }
        try (var cs = d.page(A4)) {
            PDFormXObject form = new PDFormXObject(d.pdf);
            form.setBBox(A4);
            form.setResources(new PDResources());
            try (var in = new org.apache.pdfbox.pdmodel.PDAppearanceContentStream(new org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream(form.getCOSObject()))) {
                in.drawImage(LosslessFactory.createFromImage(d.pdf, photo(w, h, 6)), 20 * MM, H - 170 * MM, 170 * MM, 126 * MM);
            }
            cs.drawForm(form);
        }
    }

    private static PDImageXObject stencil(Doc d, byte[] bits, int w, int h) throws IOException {
        var x = new PDImageXObject(d.pdf, new ByteArrayInputStream(bits), null, w, h, 1, org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray.INSTANCE);
        x.getCOSObject().removeItem(COSName.COLORSPACE);
        x.setStencil(true);
        return x;
    }

    /** A grained picture of many colours: what JPEG is for. */
    private static BufferedImage photo(int w, int h, long seed) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        java.util.Random rnd = new java.util.Random(seed);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int n = rnd.nextInt(16);
                img.setRGB(x, y, (40 + x * 180 / w + n) << 16 | (30 + y * 180 / h + n) << 8 | (int) (200 - seed * 20 + n));
            }
        return img;
    }

    private static byte[] jpeg(BufferedImage img) throws IOException {
        var b = new ByteArrayOutputStream();
        ImageIO.write(img, "jpeg", b);
        return b.toByteArray();
    }

    /** A soft mask: whole in the middle of an oval, fading to nothing at its edge. */
    private static PDImageXObject oval(Doc d, int w, int h) throws IOException {
        BufferedImage m = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                double r = Math.hypot((x + 0.5) / w * 2 - 1, (y + 0.5) / h * 2 - 1);
                m.getRaster().setSample(x, y, 0, (int) Math.round(255 * Math.clamp((1 - r) * 2, 0, 1)));
            }
        return LosslessFactory.createFromImage(d.pdf, m);
    }

    /** A screenshot at 600 dpi shown a sixth of its size: a table of one-pixel rules, every one of which falls
     *  between the pixels a renderer samples unless the picture is first averaged down (PDFBox's way). */
    private static void reduced(Doc d, PDPageContentStream cs) throws IOException {
        BufferedImage img = new BufferedImage(1800, 1200, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        try {
            g.setColor(java.awt.Color.WHITE); g.fillRect(0, 0, 1800, 1200);
            g.setColor(new java.awt.Color(0x1F3FBF));
            for (int x = 0; x < 1800; x += 41) g.fillRect(x, 0, 2, 1200);
            for (int y = 0; y < 1200; y += 37) g.fillRect(0, y, 1800, 2);
        } finally { g.dispose(); }
        cs.drawImage(LosslessFactory.createFromImage(d.pdf, img), 20 * MM, H - 120 * MM, 108 * MM, 72 * MM);
    }

    /** A clip with no path: no engine clips, and what follows shows. */
    private static void clipNothing(Doc d, PDPageContentStream cs) throws IOException {
        cs.saveGraphicsState();
        cs.clip();                                                              // « W n »
        cs.setNonStrokingColor(new Color(0x2060A0));
        cs.addRect(20 * MM, H - 90 * MM, 60 * MM, 30 * MM);
        cs.fill();
        text(cs, d.sans(), 14, 20 * MM, H - 50 * MM, "Words after an empty clip are on the page");
        cs.restoreGraphicsState();
        WORDS.put("vector_clip_nothing", List.of("Words after an empty clip are on the page"));
    }

    /** A JPEG that holds what a PDF takes no notice of and a browser obeys: a camera's « turn me » and a profile of its own. */
    private static void jpegMarked(Doc d, PDPageContentStream cs) throws IOException {
        byte[] jpeg = jpeg(photo(160, 100, 7)), turned = { (byte) 0xFF, (byte) 0xE1, 0, 34, 'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0 };
        byte[] icc = java.awt.color.ICC_Profile.getInstance(java.awt.color.ColorSpace.CS_sRGB).getData();          // PDFBox too obeys it, poppler does not: one that changes nothing
        var b = new ByteArrayOutputStream();
        b.write(jpeg, 0, 2);
        b.write(turned);
        b.write(new byte[] { (byte) 0xFF, (byte) 0xE2, (byte) (icc.length + 16 >> 8), (byte) (icc.length + 16) });
        b.write("ICC_PROFILE\0".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        b.write(1);
        b.write(1);
        b.write(icc);
        b.write(jpeg, 2, jpeg.length - 2);
        PDImageXObject im = new PDImageXObject(d.pdf, new ByteArrayInputStream(b.toByteArray()), COSName.DCT_DECODE, 160, 100, 8, org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB.INSTANCE);
        cs.drawImage(im, 20 * MM, H - 95 * MM, 80 * MM, 50 * MM);
    }

    /** Eight swatches of one pixel each, drawn 12 mm wide: square as PDF paints them, then melted, as the second asks. */
    private static void coarse(Doc d, PDPageContentStream cs) throws IOException {
        BufferedImage img = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        int[] colours = { 0xE6194B, 0x3CB44B, 0xFFE119, 0x0082C8, 0xF58231, 0x911EB4, 0x46F0F0, 0xF032E6 };
        for (int i = 0; i < 8; i++) img.setRGB(i % 4, i / 4, colours[i]);
        cs.drawImage(LosslessFactory.createFromImage(d.pdf, img), 20 * MM, H - 70 * MM, 48 * MM, 24 * MM);
        PDImageXObject smooth = LosslessFactory.createFromImage(d.pdf, img);
        smooth.setInterpolate(true);
        cs.drawImage(smooth, 20 * MM, H - 110 * MM, 48 * MM, 24 * MM);
        cs.drawImage(smooth, 90 * MM, H - 110 * MM, 30 * MM, 15 * MM);                 // melted once, whatever the sizes it is drawn at
    }

    private static void bilevel(Doc d, PDPageContentStream cs) throws IOException {
        BufferedImage img = new BufferedImage(120, 120, BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < 120; y++)
            for (int x = 0; x < 120; x++) img.setRGB(x, y, (x / 12 + y / 12) % 2 == 0 ? 0xFF000000 : 0xFFFFFFFF);
        cs.drawImage(LosslessFactory.createFromImage(d.pdf, img), 20 * MM, H - 90 * MM, 45 * MM, 45 * MM);
    }

    /** What a book for reading ships: a 1500 × 1000 lossless photograph shown 60 mm wide (far past 150 dpi), a
     *  picture with transparency and a 1-bit one — the last two stay lossless whatever the settings. */
    private static void pictures(Doc d, PDPageContentStream cs) throws IOException {
        BufferedImage photo = new BufferedImage(1500, 1000, BufferedImage.TYPE_INT_RGB);
        java.util.Random rnd = new java.util.Random(7);
        for (int y = 0; y < 1000; y++)
            for (int x = 0; x < 1500; x++) {
                int n = rnd.nextInt(24);
                photo.setRGB(x, y, ((x * 255 / 1500 + n) % 256) << 16 | ((y * 255 / 1000 + n) % 256) << 8 | ((x + y) / 10 + n) % 256);
            }
        cs.drawImage(LosslessFactory.createFromImage(d.pdf, photo), 20 * MM, H - 250 * MM, 60 * MM, 40 * MM);
        pngAlpha(d, cs);
        BufferedImage bits = new BufferedImage(600, 600, BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < 600; y++)
            for (int x = 0; x < 600; x++) bits.setRGB(x, y, (x / 30 + y / 30) % 2 == 0 ? 0xFF000000 : 0xFFFFFFFF);
        cs.drawImage(LosslessFactory.createFromImage(d.pdf, bits), 130 * MM, H - 180 * MM, 40 * MM, 40 * MM);
    }

    /** A logo drawn on every page and twice on the first, as one XObject, then once more as a SECOND XObject holding
     *  the same pixels (a layout program embedding the same file twice), beside two other pictures: a graphic of
     *  four flat colours, and a photograph a layout program reduced to 200 colours (busy, no flat area). */
    private static void sharedImages(Doc d) throws IOException {
        BufferedImage logo = new BufferedImage(120, 60, BufferedImage.TYPE_INT_RGB), stripes = new BufferedImage(120, 60, BufferedImage.TYPE_INT_RGB),
                      reduced = new BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB);
        int[] four = { 0x1F4E79, 0xF2C14E, 0xE5E5E5, 0xC0392B };
        java.util.Random rnd = new java.util.Random(11), grain = new java.util.Random(5);      // a photograph: a smooth one is smaller as it is
        for (int y = 0; y < 60; y++)
            for (int x = 0; x < 120; x++) { logo.setRGB(x, y, (x * 2 + grain.nextInt(12)) << 16 | (y * 4 + grain.nextInt(12)) << 8 | 160 + grain.nextInt(12)); stripes.setRGB(x, y, four[(x / 30 + y / 30) % 4]); }
        for (int y = 0; y < 400; y++)
            for (int x = 0; x < 600; x++) {
                int k = Math.min(199, Math.max(0, (x + y) * 200 / 1000 + rnd.nextInt(21) - 10));   // 200 levels, grained
                reduced.setRGB(x, y, (k + 40) << 16 | (k / 2 + 60) << 8 | (220 - k));
            }
        var once = LosslessFactory.createFromImage(d.pdf, logo);
        for (int p = 1; p <= 2; p++)
            try (var cs = d.page(A4)) {
                d.header(cs, "image_shared");
                text(cs, d.sans(), 12, 20 * MM, H - 40 * MM, "Page " + p + " of a report that carries its logo on every page.");
                cs.drawImage(once, 20 * MM, H - 80 * MM, 40 * MM, 20 * MM);
                if (p == 1) cs.drawImage(once, 120 * MM, H - 80 * MM, 40 * MM, 20 * MM);
                if (p == 2) {
                    cs.drawImage(LosslessFactory.createFromImage(d.pdf, logo), 120 * MM, H - 80 * MM, 40 * MM, 20 * MM);
                    cs.drawImage(LosslessFactory.createFromImage(d.pdf, stripes), 20 * MM, H - 120 * MM, 40 * MM, 20 * MM);
                    cs.drawImage(LosslessFactory.createFromImage(d.pdf, reduced), 20 * MM, H - 230 * MM, 150 * MM, 100 * MM);
                }
            }
    }

    /** One face embedded again and again, as a page-by-page producer does: Liberation Sans as a fresh subset on each
     *  of two pages (their own codes for the same glyphs) — one font to the model; then once more, whole, with a
     *  ToUnicode that names the « a » glyph « q »: the same character as the subsets' « q », another glyph — it
     *  must stay apart. */
    private static void fontSubsets(Doc d) throws IOException {
        String[] lines = { "Alpha bravo charlie on the first page of the booklet.", "Delta echo foxtrot quebec on the second page, set anew." };
        for (String line : lines)
            try (var cs = d.page(A4)) {
                d.header(cs, "font_subsets");
                text(cs, PDType0Font.load(d.pdf, liberation()), 12, 20 * MM, H - 40 * MM, line);
            }
        oddFont(d, "font_subsets", "Golf hotel india, and an a read as another letter.", 'q');
    }

    /** Two glyphs that read as one character — a ToUnicode names the « a » glyph « b », the « b » glyph stays « b » —
     *  each still reads « b » in every target: the text of the tagged PDF lost the real « b » once. */
    private static void fontSharedChar(Doc d) throws IOException {
        oddFont(d, "font_shared_char", "Golf hotel india, and an a read as b.", 'b');
    }

    /** One page set in Liberation Sans embedded whole, its ToUnicode naming the « a » glyph {@code as}. */
    private static void oddFont(Doc d, String name, String line, char as) throws IOException {
        PDTrueTypeFont odd = PDTrueTypeFont.load(d.pdf, liberation(), WinAnsiEncoding.INSTANCE);
        try (var cs = d.page(A4)) {
            d.header(cs, name);
            text(cs, odd, 12, 20 * MM, H - 40 * MM, line);
        }
        StringBuilder cmap = new StringBuilder("/CIDInit /ProcSet findresource begin 12 dict begin begincmap\n"
                + "/CMapName /Odd def /CMapType 2 def 1 begincodespacerange <00> <FF> endcodespacerange\n");
        cmap.append("95 beginbfchar\n");
        for (int c = 32; c < 127; c++) cmap.append(String.format("<%02X> <%04X>%n", c, c == 'a' ? (int) as : c));
        cmap.append("endbfchar endcmap CMapName currentdict /CMap defineresource pop end end\n");
        var stream = d.pdf.getDocument().createCOSStream();
        try (var out = stream.createOutputStream()) { out.write(cmap.toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII)); }
        odd.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.TO_UNICODE, stream);
    }

    // ── pages and documents ──────────────────────────────────────────────────────

    private static void mixedSizes(Doc d) throws IOException {
        var a5 = PDRectangle.A5;
        Object[][] pages = { { A4, "A4 portrait" }, { PDRectangle.LETTER, "Letter portrait" },
                             { new PDRectangle(a5.getHeight(), a5.getWidth()), "A5 landscape" } };
        for (Object[] p : pages) {
            PDRectangle size = (PDRectangle) p[0];
            try (var cs = d.page(size)) {
                text(cs, d.sans(), 11, 20 * MM, size.getHeight() - 20 * MM, "MATRIX::page_mixed_sizes  page=" + p[1]);
                text(cs, d.sans(), 18, 20 * MM, size.getHeight() - 35 * MM, (String) p[1]);
            }
        }
    }

    private static void rotate(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            d.header(cs, "page_rotate");
            text(cs, d.sans(), 18, 20 * MM, H - 40 * MM, "This page has /Rotate 90");
            cs.moveTo(20 * MM, H - 45 * MM);
            cs.lineTo(120 * MM, H - 45 * MM);
            cs.stroke();
        }
        d.pdf.getPage(0).setRotation(90);
    }

    private static void cropBox(Doc d) throws IOException {
        float in = 15 * MM;
        try (var cs = d.page(A4)) {
            d.header(cs, "page_mediabox_cropbox");
            cs.setStrokingColor(new Color(204, 0, 0));
            cs.setLineDashPattern(new float[] { 4, 3 }, 0);
            cs.addRect(in, in, A4.getWidth() - 2 * in, H - 2 * in);
            cs.stroke();
            text(cs, d.sans(), 14, 20 * MM, H / 2, "CropBox is inset 15mm from MediaBox (red dashes)");
        }
        d.pdf.getPage(0).setCropBox(new PDRectangle(in, in, A4.getWidth() - 2 * in, H - 2 * in));
    }

    /** A book under one title, as a reflowable book must cut it: the title alone is no chapter, so the cut
     *  falls at its sections; a subsection is an entry of its section, not a chapter; a section heading
     *  wrapped over two lines is one heading; a section of one line is too short to stand and joins the
     *  next. No bookmarks: the headings are the typography's (sizes that recur). */
    private static void chapters(Doc d) throws IOException {
        String[] words = ("river stone window garden letter harbour lantern meadow pencil orchard candle bridge winter "
                + "copper violin market forest ladder mirror thunder basket pepper silver castle feather ribbon "
                + "anchor marble cotton saddle ember valley tunnel kettle shadow walnut glacier compass").split(" ");
        Object[][] pages = {
            { "Title", "A Book Under One Title" },
            { "Section", "1 The first part" }, { "Body", 6 }, { "Sub", "1.1 Where the river begins" }, { "Body", 4 },
            { "Page" },
            { "Section", "2 The second part, whose heading is long enough that the" }, { "Section", "press wrapped it over two lines" },
            { "Body", 6 }, { "Sub", "2.1 Stones and windows in the old town" }, { "Body", 4 },
            { "Page" },
            { "Section", "3 A stub" }, { "Body", 0 },
            { "Section", "4 The last part" }, { "Body", 6 }, { "Sub", "4.1 Lanterns" }, { "Body", 4 },
        };
        PDPageContentStream cs = d.page(A4);
        float y = H - 30 * MM;
        int line = 1;
        try {
            for (Object[] e : pages) {
                switch ((String) e[0]) {
                    case "Page"    -> { cs.close(); cs = d.page(A4); y = H - 30 * MM; }
                    case "Title"   -> { text(cs, d.sans(), 24, 20 * MM, y, (String) e[1]); y -= 40; }
                    case "Section" -> { text(cs, d.sans(), 16, 20 * MM, y, (String) e[1]); y -= 20; }
                    case "Sub"     -> { y -= 6; text(cs, d.sans(), 14, 20 * MM, y, (String) e[1]); y -= 20; }
                    default        -> {
                        int n = (Integer) e[1];
                        if (n == 0) { text(cs, d.sans(), 11, 20 * MM, y, "One line."); y -= 14; }
                        for (int i = 0; i < n; i++, line++) {                // every line its own words: no two pages alike
                            StringBuilder t = new StringBuilder(words[(line * 13) % words.length]);
                            for (int w = 1; w < 11; w++) t.append(' ').append(words[(line * 13 + w * w * 3 + w) % words.length]);
                            text(cs, d.sans(), 11, 20 * MM, y, t.append('.').toString());
                            y -= 14;
                        }
                        y -= 12;
                    }
                }
            }
        } finally { cs.close(); }
    }

    /**
     * A book set as a novel is: a serif face (Times), every line but a paragraph's last justified to the column
     * (word spacing), paragraphs opened by a first-line indent with no space between them, chapter headings
     * centred over the column in one colour (a mid blue that reads on white and on a night blue) at 16 pt over
     * 11 pt body; a small picture set in the middle of the column, a picture across all of it. What the reflow's
     * « original » look measures: serif, scale 1.45, accent, indent, justify, headings centred; figures small and wide.
     */
    private static void lookBook(Doc d) throws IOException {
        PDFont roman = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN), bold = new PDType1Font(Standard14Fonts.FontName.TIMES_BOLD);
        String[] words = ("keeper harbour lantern ledger evening winter jetty storm boat tide window rope shutter gull "
                + "beacon cliff morning harbourmaster pier signal anchor island weather north candle supper chart "
                + "breakwater stair kettle compass lamp oil wick glass rain voyage mooring sail net harvest orchard "
                + "chapel bell meadow river stone bridge market violin copper basket feather ribbon marble saddle "
                + "ember valley tunnel shadow walnut glacier thunder mirror forest pepper silver castle letter").split(" ");
        String[] heads = { "1 The Keeper's Year", "2 The Winter Ledger", "3 The Last Lamp" };
        float x = 25 * MM, width = A4.getWidth() - 50 * MM, size = 11, lead = 14, indent = 1.5f * size;
        int w = 7;
        for (int page = 0; page < heads.length; page++)
            try (var cs = d.page(A4)) {
                float y = H - 35 * MM;
                cs.setNonStrokingColor(new Color(0x2F, 0x6D, 0xB5));
                text(cs, bold, 16, x + (width - bold.getStringWidth(heads[page]) / 1000 * 16) / 2, y, heads[page]);
                cs.setNonStrokingColor(Color.BLACK);
                y -= 30;
                for (int para = 0; para < 3; para++) {
                    for (int line = 0; line < 5; line++, y -= lead) {
                        float left = line == 0 ? indent : 0, room = width - left;
                        List<String> set = new ArrayList<>();
                        while (true) {                                 // every line its own words: no two pages alike
                            String next = words[(w >>> 8) % words.length];   // a congruential draw: no line repeats another
                            String tried = String.join(" ", set) + (set.isEmpty() ? "" : " ") + next;
                            if (!set.isEmpty() && roman.getStringWidth(tried) / 1000 * size > room) break;
                            set.add(next);
                            w = w * 1103515245 + 12345 & 0x7fffffff;
                        }
                        String s = String.join(" ", set) + (line == 4 ? "." : "");
                        if (line == 4) s = s.substring(0, s.length() / 2).strip() + ".";
                        float natural = roman.getStringWidth(s) / 1000 * size;
                        cs.beginText();
                        cs.setFont(roman, size);
                        if (line < 4) cs.setWordSpacing((room - natural) / (set.size() - 1));
                        cs.newLineAtOffset(x + left, y);
                        cs.showText(s);
                        cs.setWordSpacing(0);
                        cs.endText();
                    }
                    if (page == 1 && para == 1) {                  // a small picture, centred: a quarter of the column
                        y -= 6;
                        cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(120, 90), 0.88f), x + width * 3 / 8, y - 90, width / 4, 90);
                        y -= 104;
                    }
                    if (page == 2 && para == 1) {                  // a picture across the column
                        y -= 6;
                        cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(400, 120), 0.88f), x, y - 120, width, 120);
                        y -= 134;
                    }
                }
            }
    }

    /**
     * A back-of-book index in two columns, as LaTeX's {@code theindex} sets one: entries one a line, their
     * sub-entries set in under them, groups parted by a blank, and one entry too long for its line wrapped under a
     * hang. The reflow keeps the lines — each entry on its own, the wrapped one whole.
     */
    private static void index(Doc d) throws IOException {
        PDFont roman = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN), bold = new PDType1Font(Standard14Fonts.FontName.TIMES_BOLD);
        float[] xs = { 20 * MM, 110 * MM };
        float size = 10, lead = 12, sub = 1.5f * size, hang = 3 * size, top = H - 50 * MM;
        String[][] cols = {
            { "Anchor, 12", ">bower, 14", ">kedge, 15", "Beacon, 3", "Bell, 22", "Buoy", ">can, 31", ">spar, 32", "",
              "Chart, 40", "Compass, 41", "Current, see Tide" },
            { "Daymark, 50", "Davit, 51", "Dolphin and buoy, 52", "Drogue, 53", "", "Fog signal, 60", "Foghorn worked by compressed air from the", "]engine house, 61",
              "Gallery, 70", "Gong, 72" } };
        try (var cs = d.page(A4)) {
            text(cs, bold, 17, xs[0], H - 30 * MM, "Index");
            for (int c = 0; c < 2; c++) {
                float y = top;
                for (String e : cols[c]) {
                    if (e.isEmpty()) { y -= lead; continue; }
                    float in = e.startsWith(">") ? sub : e.startsWith("]") ? hang : 0;
                    text(cs, roman, size, xs[c] + in, y, in > 0 ? e.substring(1) : e);
                    y -= lead;
                }
            }
        }
    }

    /**
     * A small handbook, for what a reader meets between the paragraphs: a printed table of contents (leaders, an entry
     * with none and its number apart, each a link), a chapter that opens with its folio at the foot where the others carry
     * it in the running head, a bold line over its rule, a paragraph in italic, a program in a fixed pitch, a plot with a
     * tick and an axis' name beside it, and a drop cap.
     */
    private static void reading(Doc d) throws IOException {
        PDFont reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA), bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD),
               it = new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE), mono = new PDType1Font(Standard14Fonts.FontName.COURIER);
        float x = 25 * MM, right = 185 * MM, top = H - 40 * MM, lead = 13;
        String[] body = { "The keeper climbs to the lamp at dusk and lights it before the first boat leaves the harbour, then writes the",
                          "hour in the book with the wind and the state of the sea, as every keeper has done since the tower was built,",
                          "and goes down again only when the flame burns clear." };
        String[][] entries = { { "1 The lamp", "2" }, { "1.1 The wick", "3" }, { "2 The keeper at night", "4" }, { "3 The boat", "5" } };
        List<PDPageContentStream> pages = new ArrayList<>();
        for (int p = 0; p < 7; p++) pages.add(d.page(A4));
        var cs = pages.get(0);
        text(cs, bold, 17, x, top, "Contents");
        float y = top - 30;
        for (String[] e : entries) {
            text(cs, reg, 10, x, y, e[0]);
            float from = x + reg.getStringWidth(e[0]) / 100 + 4, n = right - reg.getStringWidth(e[1]) / 100;
            StringBuilder dots = new StringBuilder();
            while (from + reg.getStringWidth(dots + " .") / 100 < n - 4) dots.append(" .");
            text(cs, reg, 10, from, y, dots.toString().strip());
            text(cs, reg, 10, n, y, e[1]);
            d.pdf.getPage(0).getAnnotations().add(goTo(new PDRectangle(x, y - 3, right - x, 13), d.pdf.getPage(Integer.parseInt(e[1]) - 1), H));
            y -= lead;
        }
        y -= lead;
        text(cs, reg, 10, x, y, "Index");
        text(cs, reg, 10, right - reg.getStringWidth("6") / 100, y, "6");
        d.pdf.getPage(0).getAnnotations().add(goTo(new PDRectangle(x, y - 3, right - x, 13), d.pdf.getPage(5), H));
        for (int k = 0; k < 2; k++) for (String l : body) text(cs, reg, 10, x, y -= k + 1 < 2 && l == body[0] ? 3 * lead : lead, l);
        for (int p = 1; p < 7; p++) {
            cs = pages.get(p);
            y = top;
            if (p == 1) text(cs, reg, 10, 105 * MM, 15 * MM, "2");
            else text(cs, reg, 10, x, H - 18 * MM, (p + 1) + "    THE LAMP");
            if (p == 1) { text(cs, bold, 17, x, y, "1 The lamp"); y -= 30; }
            if (p == 3) { text(cs, bold, 17, x, y, "2 The keeper at night"); y -= 30; }
            if (p == 4) {                                              // the letter as tall as two lines, the text beside it
                text(cs, reg, 34, x, y - lead, "Y");
                text(cs, reg, 10, x + 25, y, "esterday the boat came back with the oil, the mail and two sacks of flour, and the crew stayed the night");
                text(cs, reg, 10, x + 25, y - lead, "for the wind had turned and the rocks could not be seen from the bridge, not even in the light of the lamp");
                text(cs, reg, 10, x, y - 2 * lead, "and nobody in the harbour wanted to lose a second boat that winter.");
                y -= 4 * lead;
            }
            for (int k = 0; k < 3; k++) { for (String l : body) { text(cs, reg, 10, x, y, l); y -= lead; } y -= lead; }
            if (p == 1) {
                text(cs, bold, 10, x, y, "Rule 1");
                y -= lead;
                text(cs, it, 10, x + 20, y, "A lamp is never left alone, for a flame unseen is a flame that no boat can trust, whatever the weather");
                text(cs, it, 10, x + 20, y - lead, "or the hour of the night.");
                y -= 3 * lead;
                for (String l : List.of("light on {", "    turn slowly", "    if (fog) sound", "}")) {
                    text(cs, mono, 9, x + (l.length() - l.stripLeading().length()) * 5.4f, y, l.strip());
                    y -= 11;
                }
            }
            if (p == 2) {                                              // a plot: its axes and two curves, a tick and « x » beside them
                float ox = 80 * MM, oy = y - 60 * MM;
                cs.moveTo(ox, oy); cs.lineTo(ox, oy + 50 * MM); cs.stroke();
                cs.moveTo(ox, oy); cs.lineTo(ox + 60 * MM, oy); cs.stroke();
                cs.moveTo(ox, oy); cs.curveTo(ox + 20 * MM, oy + 40 * MM, ox + 40 * MM, oy + 10 * MM, ox + 60 * MM, oy + 45 * MM); cs.stroke();
                cs.addRect(ox + 10 * MM, oy, 8 * MM, 22 * MM); cs.addRect(ox + 30 * MM, oy, 12 * MM, 14 * MM); cs.fill();
                cs.moveTo(ox, oy + 20 * MM); cs.lineTo(ox + 50 * MM, oy + 5 * MM);
                cs.stroke();
                text(cs, reg, 10, ox - 15, oy + 20 * MM, "-4");
                text(cs, reg, 10, ox + 60 * MM + 5, oy - 3, "x");
            }
        }
        for (var c : pages) c.close();
    }

    /** Accents as TeX sets them: a glyph of their own, painted over the letter that follows — wider than it or
     *  narrower, in the letter's font or in another. */
    private static void accents(Doc d, PDPageContentStream cs) throws IOException {
        PDFont serif = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN), other = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        String[][] words = { { "pr", "\u00b4e", "c", "\u00b4e", "d", "\u00b4e" }, { "Galv", "\u02dcao" }, { "Herv", "\u00b4e" }, { "na", "\u00a8i", "f" } };
        float x = 20 * MM, y = H - 40 * MM;
        for (int w = 0; w < words.length; w++) {
            for (String s : words[w]) {
                char a = s.charAt(0);
                if (a < 128) { text(cs, serif, 12, x, y, s); x += serif.getStringWidth(s) * 0.012f; continue; }
                PDFont f = w == 1 ? other : serif;                       // the tilde of another font, wider than its letter
                String rest = s.substring(1), letter = rest.substring(0, 1);
                text(cs, f, 12, x + (serif.getStringWidth(letter) - f.getStringWidth("" + a)) * 0.006f, y, "" + a);
                text(cs, serif, 12, x, y, rest);
                x += serif.getStringWidth(rest) * 0.012f;
            }
            x += 4;
        }
        text(cs, serif, 12, 20 * MM, y - 14, "come back in the evening with the boat, the four of them.");
    }

    /** A font that says nothing of what it draws, no {@code /ToUnicode} and glyphs named by their order: a paragraph set in
     *  it, and three items whose bullet it draws beside a text that reads. */
    private static void mute(Doc d) throws IOException {
        COSDictionary f = type3Font(d, "AAAAAA+FixtureMute", "abcdefghij*", false);
        f.removeItem(COSName.TO_UNICODE);
        PDPage page = new PDPage(A4);
        d.pdf.addPage(page);
        COSDictionary fonts = new COSDictionary(), resources = new COSDictionary();
        fonts.setItem("F", f);
        fonts.setItem("R", new PDType1Font(Standard14Fonts.FontName.HELVETICA).getCOSObject());
        resources.setItem(COSName.FONT, fonts);
        page.getCOSObject().setItem(COSName.RESOURCES, resources);
        StringBuilder c = new StringBuilder("BT /R 11 Tf 57 760 Td (The paragraph under this one is set in a font that names none of its letters.) Tj ET\n");
        for (int l = 0; l < 3; l++) c.append("BT /F 11 Tf 57 ").append(720 - 14 * l).append(" Td [<01020304> -400 <05060708090A> -400 <0102> -400 <0304050607> -400 <08090A01>] TJ ET\n");
        String[] items = { "Trim the wick before dusk", "Fill the lamp from the small can", "Write the hour in the book" };
        for (int i = 0; i < 3; i++)
            c.append("BT /F 11 Tf 57 ").append(650 - 14 * i).append(" Td <0B> Tj ET BT /R 11 Tf 77 ").append(650 - 14 * i).append(" Td (").append(items[i]).append(") Tj ET\n");
        page.getCOSObject().setItem(COSName.CONTENTS, stream(d, c.toString()));
    }

    /**
     * An article set as LaTeX sets one: a title, an author and a date centred over the page, a bold « Abstract »
     * over a flush paragraph, then two justified columns of paragraphs opened by a first-line indent with no space
     * between them — one ending on a full line, one holding a centred line, a bulleted item whose wrapped line
     * hangs, and the last one carried over the page break to a short line. Each paragraph opens on a word of its
     * own (Alder, Birch… Hazel): one block each, never two in one, and the item and the centred line kept whole. The
     * reflow sets the author and the date centred and opens its text on the abstract, flush.
     */
    private static void indented(Doc d) throws IOException {
        PDFont roman = new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN), bold = new PDType1Font(Standard14Fonts.FontName.TIMES_BOLD);
        float x1 = 20 * MM, x2 = 110 * MM, width = 80 * MM, size = 10, lead = 12, indent = 1.5f * size, hang = 2 * size;
        float top = H - 30 * MM;
        // a line: its column, its indent from the margin, its words, justified (to the column) or not, centred or not
        record L(int col, float in, String s, boolean just, boolean centre) {}
        List<List<L>> pages = List.of(List.of(
            new L(0, 0, "Alder trees grow along the shore where the old", true, false),
            new L(0, 0, "keepers planted them to break the winter wind,", true, false),
            new L(0, 0, "and this note describes their care.", false, false),
            new L(0, indent, "Birch bark was used by the first keepers to", true, false),
            new L(0, 0, "light the lamp when the oil ran short in a hard", true, false),
            new L(0, 0, "winter, and the habit stayed with them long", true, false),
            new L(0, 0, "after the supply boats came every week.", false, false),
            new L(0, indent, "Cedar chests held the logbooks of the", true, false),
            new L(0, 0, "station and the charts of the reefs that the", true, false),
            new L(0, 0, "pilots read before they brought a ship into the", true, false),
            new L(0, 0, "narrow bay on the tide, in the dark of winter.", true, false),
            new L(0, indent, "Damson jam was the pride of the station", true, false),
            new L(0, 0, "kitchen and the keepers measured the sugar", true, false),
            new L(0, 0, "sugar plus fruit equals jam", false, true),
            new L(0, 0, "by a rule their mothers had taught them.", false, false),
            new L(1, 0, "Elder flowers were dried on the gallery rail in", true, false),
            new L(1, 0, "the long days of June and kept in paper bags.", false, false),
            new L(1, 0, "\u2022", false, false),
            new L(1, hang, "The lamp is trimmed at dusk and its brass is", true, false),
            new L(1, hang, "wiped clean of the evening soot.", false, false),
            new L(1, indent, "Fir planks floored the lamp room and they", true, false),
            new L(1, 0, "were scrubbed each morning with sand and cold", true, false),
            new L(1, 0, "water by the youngest keeper on the roster.", false, false),
            new L(1, indent, "Gorse covers the headland in spring and the", true, false),
            new L(1, 0, "keepers cut it back from the path so that the", true, false),
            new L(1, 0, "relief crew can climb up from the landing to the", true, false)),
          List.of(
            new L(0, 0, "harbour gate at last.", false, false),
            new L(0, indent, "Hazel rods marked the edge of the cliff path", true, false),
            new L(0, 0, "where the fog came in so thick that a man", true, false),
            new L(0, 0, "could not see his own boots.", false, false)));
        for (int p = 0; p < pages.size(); p++)
            try (var cs = d.page(A4)) {
                float y0 = top, y;
                if (p == 0) {
                    centred(cs, bold, 17, top, "On the Keeping of Lighthouses");
                    centred(cs, roman, 12, top - 34, "Anna Keeper");
                    centred(cs, roman, 12, top - 58, "March 3, 2025");
                    y0 = top - 90;
                    text(cs, bold, 12, x1, y0, "Abstract");
                    y0 -= 18;
                }
                float[] at = { y0, y0 };                           // each column's next baseline
                for (L l : pages.get(p)) {
                    float x = (l.col() == 0 ? x1 : x2) + l.in(), room = width - l.in(), natural = roman.getStringWidth(l.s()) / 1000 * size;
                    if (natural > room) throw new IllegalStateException("a fixture line is wider than its column: " + l.s());
                    y = at[l.col()];
                    if (l.s().equals("\u2022")) { text(cs, roman, size, x + size, y, l.s()); continue; }   // the marker, an em in, on the item's line
                    if (l.centre()) x += (room - natural) / 2;
                    cs.beginText();
                    cs.setFont(roman, size);
                    if (l.just()) cs.setWordSpacing((room - natural) / (l.s().split(" ").length - 1));
                    cs.newLineAtOffset(x, y);
                    cs.showText(l.s());
                    cs.setWordSpacing(0);
                    cs.endText();
                    at[l.col()] -= lead;
                }
            }
    }

    /** One line centred over the page. */
    private static void centred(PDPageContentStream cs, PDFont f, float size, float y, String s) throws IOException {
        text(cs, f, size, (A4.getWidth() - f.getStringWidth(s) / 1000 * size) / 2, y, s);
    }

    /** {@link #chapters} with its bookmarks, nested as the book is: the title holds the parts, a part its
     *  detail — the table of contents must keep that nesting, the spine still cut at the parts. */
    private static void chaptersOutline(Doc d) throws IOException {
        chapters(d);
        PDPage p1 = d.pdf.getPage(0), p2 = d.pdf.getPage(1), p3 = d.pdf.getPage(2);
        var outline = new PDDocumentOutline();
        PDOutlineItem title = item("A Book Under One Title", p1, H);
        outline.addLast(title);
        PDOutlineItem one = item("1 The first part", p1, H), two = item("2 The second part, whose heading is long enough that the press wrapped it over two lines", p2, H);
        PDOutlineItem four = item("4 The last part", p3, H);
        title.addLast(one);
        one.addLast(item("1.1 Where the river begins", p1, H));
        title.addLast(two);
        two.addLast(item("2.1 Stones and windows in the old town", p2, H));
        title.addLast(item("3 A stub", p3, H));
        title.addLast(four);
        four.addLast(item("4.1 Lanterns", p3, H));
        title.openNode();
        outline.openNode();
        d.pdf.getDocumentCatalog().setDocumentOutline(outline);
    }

    /** Addresses written in the text, for {@code detectLinks} (the CALLER gate): an e-mail and a web address ending a
     *  sentence (its comma and full stop are not theirs), one with a scheme, and one the source already links. */
    private static void addresses(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            d.header(cs, "doc_addresses");
            text(cs, d.sans(), 12, 20 * MM, H - 40 * MM, "Write to info@example.org, or read www.example.org/docs.");
            text(cs, d.sans(), 12, 20 * MM, H - 50 * MM, "The manual is at https://example.com/manual today.");
            text(cs, d.sans(), 12, 20 * MM, H - 60 * MM, "Already linked: https://example.net/home here.");
        }
        d.pdf.getPage(0).getAnnotations().add(uriLink(new PDRectangle(20 * MM, H - 61 * MM, 120 * MM, 6 * MM), "https://example.net/home"));
    }

    /** Link targets as office suites and browsers write them: a bare host the author typed (no scheme), and a
     *  text fragment holding spaces and a bar — an href must be a URL, or the EPUB fails its check. */
    private static void linkTargets(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            d.header(cs, "doc_link_targets");
            text(cs, d.sans(), 12, 20 * MM, H - 40 * MM, "The guide sits on the publisher's site for every reader.");
            text(cs, d.sans(), 12, 20 * MM, H - 50 * MM, "The quoted passage is marked in the source report itself.");
            text(cs, d.sans(), 12, 20 * MM, H - 60 * MM, "Section 12.3.4 reads as a number and never as an address.");
        }
        var annots = d.pdf.getPage(0).getAnnotations();
        annots.add(uriLink(new PDRectangle(20 * MM, H - 41 * MM, 120 * MM, 6 * MM), "www.example.org/guide"));
        annots.add(uriLink(new PDRectangle(20 * MM, H - 51 * MM, 120 * MM, 6 * MM), "https://example.org/report#:~:text=one two|three"));
        annots.add(uriLink(new PDRectangle(20 * MM, H - 61 * MM, 120 * MM, 6 * MM), "12.3.4"));
    }

    // ── tables (the TABLES gate) ─────────────────────────────────────────────────
    // What each must read as, cell by cell, row by row (a merged cell once, its span the gate's to check); HEADED,
    // those whose first rows are set apart as a header (another weight, or a rule under them).
    static final Map<String, List<List<String>>> TABLES = new LinkedHashMap<>();
    static final Map<String, Integer> HEADED = Map.of("doc_table_grid", 2, "doc_table_rules", 1, "doc_table_groups", 1);
    static {
        TABLES.put("doc_table_grid", List.of(List.of("Region", "Sales"), List.of("2025", "2026"),
                List.of("North", "120", "135"), List.of("South", "98", "110")));
        TABLES.put("doc_table_rules", List.of(List.of("Item", "Unit", "Price"), List.of("Paper", "ream", "4.90"),
                List.of("Toner", "piece", "62.00"), List.of("Folders", "box", "11.50")));
        TABLES.put("doc_table_bands", List.of(List.of("Mon", "Swimming", "18:00"), List.of("Tue", "Choir", "19:30"),
                List.of("Wed", "Football", "17:15"), List.of("Thu", "Piano", "16:45")));
        TABLES.put("doc_table_prose", List.of());
        TABLES.put("doc_table_groups", List.of(List.of("Class", "First", "Second"), List.of("Caption", "84", "68"), List.of("Footnote", "83", "70"),
                List.of("Formula", "85", "60"), List.of("All", "82", "72")));
        TABLES.put("doc_ruled_table", List.of(List.of("Keeper", "From", "Years"), List.of("Anna", "1961", "12"),
                List.of("Bruno", "1973", "15"), List.of("Clara", "1988", "13")));
    }

    /** A ruled grid with a merged header cell: « Sales » over the two year columns, « Region » over two rows. */
    private static void tableGrid(Doc d) throws IOException {
        PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        try (var cs = d.page(A4)) {
            d.header(cs, "doc_table_grid");
            text(cs, d.sans(), 12, 20 * MM, H - 35 * MM, "Sales by region, in units, before and after the new catalogue.");
            float x0 = 20 * MM, top = H - 45 * MM, w = 40 * MM, h = 9 * MM;     // 3 columns, 4 rows
            cs.setLineWidth(0.75f);
            for (int r = 0; r <= 4; r++) {                                       // horizontals; the one under « Sales » spans the years only
                float y = top - r * h;
                if (r == 1) { cs.moveTo(x0 + w, y); cs.lineTo(x0 + 3 * w, y); }
                else { cs.moveTo(x0, y); cs.lineTo(x0 + 3 * w, y); }
            }
            for (int c = 0; c <= 3; c++) {                                       // verticals; none between the years in the header
                float x = x0 + c * w;
                if (c == 2) { cs.moveTo(x, top - h); cs.lineTo(x, top - 4 * h); }
                else { cs.moveTo(x, top); cs.lineTo(x, top - 4 * h); }
            }
            cs.stroke();
            float b = 3 * MM;
            text(cs, bold, 11, x0 + 2 * MM, top - h - b, "Region");
            text(cs, bold, 11, x0 + w + 2 * MM, top - b - 2 * MM, "Sales");
            text(cs, bold, 11, x0 + w + 2 * MM, top - 2 * h + b, "2025");
            text(cs, bold, 11, x0 + 2 * w + 2 * MM, top - 2 * h + b, "2026");
            String[][] body = { { "North", "120", "135" }, { "South", "98", "110" } };
            for (int r = 0; r < 2; r++) for (int c = 0; c < 3; c++)
                text(cs, reg, 11, x0 + c * w + 2 * MM, top - (r + 3) * h + b, body[r][c]);
            text(cs, d.sans(), 12, 20 * MM, top - 4 * h - 12 * MM, "The table above is followed by this paragraph, which stays a paragraph.");
        }
    }

    /** A table with three rules and no verticals: above, under the header, at the end (the « booktabs » style).
     *  Its caption sits on the top rule, its descenders across it (LaTeX's booktabs under a caption); one cell
     *  sets « Folders » in two pieces a third of a point apart, a letter pair fitted loose and no word space. */
    private static void tableRules(Doc d) throws IOException {
        PDFont bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        try (var cs = d.page(A4)) {
            d.header(cs, "doc_table_rules");
            float x0 = 20 * MM, x1 = 140 * MM, top = H - 45 * MM, line = 7 * MM;
            text(cs, d.sans(), 12, x0, top + 1.2f, "Office supplies ordered this month.");
            String[][] rows = { { "Item", "Unit", "Price" }, { "Paper", "ream", "4.90" }, { "Toner", "piece", "62.00" }, { "Folders", "box", "11.50" } };
            float[] xs = { x0 + 2 * MM, x0 + 50 * MM, x0 + 90 * MM };
            cs.setLineWidth(1f);
            cs.moveTo(x0, top); cs.lineTo(x1, top);
            cs.moveTo(x0, top - line - 2 * MM); cs.lineTo(x1, top - line - 2 * MM);
            cs.moveTo(x0, top - 4 * line - 4 * MM); cs.lineTo(x1, top - 4 * line - 4 * MM);
            cs.stroke();
            for (int r = 0; r < rows.length; r++) for (int c = 0; c < 3; c++) {
                float y = top - 5 * MM - r * line - (r > 0 ? 2 * MM : 0);
                if (!rows[r][c].equals("Folders")) { text(cs, r == 0 ? bold : reg, 11, xs[c], y, rows[r][c]); continue; }
                text(cs, reg, 11, xs[c], y, "Fol");
                text(cs, reg, 11, xs[c] + reg.getStringWidth("Fol") / 1000 * 11 + 0.35f, y, "ders");
            }
        }
    }

    /** A LaTeX table ruled round its header, its body and its total, and between its columns: its body's three rows are
     *  told by their lines alone. */
    private static void tableGroups(Doc d) throws IOException {
        PDFont reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        try (var cs = d.page(A4)) {
            d.header(cs, "doc_table_groups");
            String[][] rows = { { "Class", "First", "Second" }, { "Caption", "84", "68" }, { "Footnote", "83", "70" }, { "Formula", "85", "60" }, { "All", "82", "72" } };
            float x0 = 20 * MM, top = H - 45 * MM, line = 6 * MM, w = 35 * MM;
            cs.setLineWidth(0.5f);
            for (int r : new int[] { 0, 1, 4, 5 }) { cs.moveTo(x0, top - r * line); cs.lineTo(x0 + 3 * w, top - r * line); }
            for (int c = 0; c <= 3; c++) { cs.moveTo(x0 + c * w, top); cs.lineTo(x0 + c * w, top - 5 * line); }
            cs.stroke();
            for (int r = 0; r < 5; r++) for (int c = 0; c < 3; c++) text(cs, reg, 10, x0 + c * w + 2 * MM, top - r * line - 4 * MM, rows[r][c]);
            text(cs, d.sans(), 12, x0, top - 5 * line - 12 * MM, "The table above is followed by this paragraph, which stays a paragraph.");
        }
    }

    /** Rows on alternating bands, no rule at all: the shaded rows' edges are the row boundaries. */
    private static void tableBands(Doc d) throws IOException {
        PDFont reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        try (var cs = d.page(A4)) {
            d.header(cs, "doc_table_bands");
            text(cs, d.sans(), 12, 20 * MM, H - 35 * MM, "The week's activities.");
            float x0 = 20 * MM, w = 120 * MM, top = H - 45 * MM, h = 8 * MM;
            String[][] rows = { { "Mon", "Swimming", "18:00" }, { "Tue", "Choir", "19:30" }, { "Wed", "Football", "17:15" }, { "Thu", "Piano", "16:45" } };
            cs.setNonStrokingColor(new Color(225, 232, 245));
            for (int r = 0; r < rows.length; r += 2) { cs.addRect(x0, top - (r + 1) * h, w, h); cs.fill(); }
            cs.setNonStrokingColor(Color.BLACK);
            float[] xs = { x0 + 2 * MM, x0 + 30 * MM, x0 + 90 * MM };
            for (int r = 0; r < rows.length; r++) for (int c = 0; c < 3; c++)
                text(cs, reg, 11, xs[c], top - (r + 1) * h + 2.5f * MM, rows[r][c]);
            cs.setNonStrokingColor(new Color(225, 232, 245));       // the last band closes the table: a rule under it
            cs.addRect(x0, top - 4 * h - 0.6f, w, 0.6f); cs.fill();
            cs.setNonStrokingColor(Color.BLACK);
        }
    }

    /** Two columns of prose between three rules: rules and white gaps, but copy, never a table. */
    private static void tableProse(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            d.header(cs, "doc_table_prose");
            float x0 = 20 * MM, x1 = 190 * MM, top = H - 40 * MM;
            cs.setLineWidth(1f);
            cs.moveTo(x0, top); cs.lineTo(x1, top);
            cs.moveTo(x0, top - 8 * MM); cs.lineTo(x1, top - 8 * MM);
            cs.moveTo(x0, top - 70 * MM); cs.lineTo(x1, top - 70 * MM);
            cs.stroke();
            text(cs, d.sans(), 13, x0, top - 6 * MM, "The council meeting");
            String[] left = { "The council met on Tuesday evening to discuss the", "budget of the coming year and the repair of the",
                    "school roof, which leaked again during the storms", "of the autumn and closed two classrooms for a week." };
            String[] right = { "Several residents asked for a new crossing near the", "market square, where children walk to school each",
                    "morning; the council promised a study before the", "summer and a decision at its meeting in September." };
            for (int i = 0; i < 4; i++) {
                text(cs, d.sans(), 10, x0, top - 16 * MM - i * 5 * MM, left[i]);
                text(cs, d.sans(), 10, x0 + 88 * MM, top - 16 * MM - i * 5 * MM, right[i]);
            }
        }
    }

    private static void outlineLinks(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            d.header(cs, "doc_outline_links");
            text(cs, d.sans(), 20, 20 * MM, H - 40 * MM, "Chapter 1");
            text(cs, d.sans(), 12, 20 * MM, H - 60 * MM, "External link: https://example.org");
            text(cs, d.sans(), 12, 20 * MM, H - 75 * MM, "Internal link -> jump to Chapter 2");
        }
        try (var cs = d.page(A4)) {
            // The bookmark title is the first line of a body-size paragraph, painted over a fill: the outline
            // aligner must cut the title off into its own paragraph, and the cut must keep its paint slot.
            cs.setNonStrokingColor(new Color(235, 240, 250));
            cs.addRect(15 * MM, H - 70 * MM, 170 * MM, 40 * MM);
            cs.fill();
            cs.setNonStrokingColor(Color.BLACK);
            text(cs, d.sans(), 12, 20 * MM, H - 40 * MM, "Chapter 2");
            text(cs, d.sans(), 12, 20 * MM, H - 40 * MM - 14, "The chapter opens on a line that follows its title without a gap,");
            text(cs, d.sans(), 12, 20 * MM, H - 40 * MM - 28, "so the paragraph builder sees one block and the outline must cut it.");
        }
        PDPage p1 = d.pdf.getPage(0), p2 = d.pdf.getPage(1);
        p1.getAnnotations().add(uriLink(new PDRectangle(20 * MM, H - 63 * MM, 100 * MM, 6 * MM), "https://example.org"));
        outline(d.pdf, new Object[] { "Chapter 1", p1 }, new Object[] { "Chapter 2", p2 });
        // What LaTeX (hyperref) and InDesign write: NAMED destinations. The second bookmark names "chapter.2"
        // from the /Names /Dests tree, the internal link names "toc.2" from the catalog's older /Dests
        // dictionary — both must land on page 2 like an explicit destination.
        var tree = new PDDestinationNameTreeNode();
        tree.setNames(Map.of("chapter.2", xyz(p2, H)));
        var names = new PDDocumentNameDictionary(d.pdf.getDocumentCatalog());
        names.setDests(tree);
        d.pdf.getDocumentCatalog().setNames(names);
        COSDictionary dests = new COSDictionary();
        dests.setItem("toc.2", xyz(p2, H));
        d.pdf.getDocumentCatalog().getCOSObject().setItem(COSName.DESTS, dests);
        d.pdf.getDocumentCatalog().getDocumentOutline().getLastChild().setDestination(new PDNamedDestination("chapter.2"));
        var internal = new PDAnnotationLink();
        internal.setRectangle(new PDRectangle(20 * MM, H - 78 * MM, 100 * MM, 6 * MM));
        var go = new PDActionGoTo();
        go.setDestination(new PDNamedDestination("toc.2"));
        internal.setAction(go);
        internal.setBorderStyle(noBorder());
        p1.getAnnotations().add(internal);
    }

    /** Five pages under one running head and a folio — page furniture, which the logical tree must leave out. */
    private static void runningHeads(Doc d) throws IOException {
        for (int i = 1; i <= 5; i++)
            try (var cs = d.page(A4)) {
                text(cs, d.sans(), 9, 20 * MM, H - 12 * MM, "MATRIX::doc_running_heads");
                text(cs, d.sans(), 9, 20 * MM, H - 18 * MM, "A Treatise on Running Heads");
                float y = H - 40 * MM;
                for (int l = 0; l < 8; l++, y -= 6 * MM)
                    text(cs, d.sans(), 11, 20 * MM, y, "Page " + i + ", line " + (l + 1) + ": the body text that changes on every page.");
                text(cs, d.sans(), 9, A4.getWidth() / 2, 12 * MM, String.valueOf(i));
            }
    }

    /**
     * A contract whose every page opens on its section: « 1. Section 1: terms and conditions », then « 2. … 2: … »,
     * at the top edge where a running head would sit, the same words but for the numbers — as stable from page to
     * page as a running head, but set larger than the text. A heading is elevated; a running head is not.
     */
    private static void sections(Doc d) throws IOException {
        for (int i = 1; i <= 4; i++)
            try (var cs = d.page(A4)) {
                text(cs, d.sans(), 18, 20 * MM, H - 25 * MM, i + ". Section " + i + ": terms and conditions");
                float y = H - 38 * MM;
                for (int l = 0; l < 10; l++, y -= 6 * MM)
                    text(cs, d.sans(), 11, 20 * MM, y, "Clause " + i + "." + (l + 1) + ": the parties agree on the terms below.");
                text(cs, d.sans(), 9, A4.getWidth() / 2, 12 * MM, String.valueOf(i));
            }
    }

    /**
     * A paragraph the press cut: its lines run the full column to the foot of page 1 and carry on at the head
     * of page 2 — one paragraph to a reader. The pages are numbered by a BARE folio (« 1 », « 2 », « 3 »), which
     * no edit distance sees as stable. A short last line ends a paragraph; an indented first line starts one.
     */
    private static void pageBreak(Doc d) throws IOException {
        PDFont mono = new PDType1Font(Standard14Fonts.FontName.COURIER);
        String full = "the river ran on past the old mill and the bridge where";    // every body line: the same width
        String[][] pages = {
            { "First paragraph, short and complete in itself.", "", full, full, full, full, full, "and so this one long sentence of ours is carried over the" },
            { "page break and ends here, its last line short.", "", "    A new paragraph opens with an indent.", full, "and ends." },
            { "A third page, a paragraph of its own, ends.", "", full, "and ends too." } };
        for (int i = 0; i < pages.length; i++)
            try (var cs = d.page(A4)) {
                float y = H - 30 * MM;
                for (String line : pages[i]) { if (!line.isEmpty()) text(cs, mono, 11, 20 * MM, y, line); y -= 5 * MM; }
                text(cs, mono, 9, A4.getWidth() / 2, 12 * MM, String.valueOf(i + 1));
            }
    }

    /**
     * A magazine spread, as a layout program exports it: each page carries the whole spread, the other half
     * beyond its edge; the bookmarks are the layout's file names and spread numbers, naming nothing in the
     * text (the page holds a « 4 » all the same). Page 1: a
     * display line set over its photograph, two columns set ragged with a paragraph cut at the foot of the
     * first, the second column's next paragraph set over another photograph, and a note on a translucent
     * panel (a transparency group at 90 %: baked). Page 2: the article's title, two lines set solid at 30 pt over a
     * body of 10 pt, and its first paragraph.
     */
    private static void magazine(Doc d) throws IOException {
        PDFont f = d.sans();
        float col = 80 * MM, x1 = 20 * MM, x2 = 110 * MM, lead = 12, top = H - 110 * MM;
        WORDS.put("doc_magazine", List.of(
            "Every minute counts",
            "and the paper keeps the night watch over the shelves until the morning",
            "The reading room opens at nine",
            "A note set on a translucent panel stays readable: its words are text, whatever the panel is baked",
            "The archive at night",
            "A lead set in the middle of a mosaic of coloured tiles is still the article's text, not a label"));
        ABSENT.put("doc_magazine", List.of("neighbour"));
        PDPage first, second;
        try (var cs = d.page(A4)) {
            first = d.pdf.getPage(0);
            var photo = JPEGFactory.createFromImage(d.pdf, gradient(256, 160), 0.88f);
            cs.drawImage(photo, x1, H - 95 * MM, 110 * MM, 50 * MM);
            text(cs, f, 24, x1 + 70 * MM, H - 75 * MM, "Every minute counts");      // over the photo, past its edge
            String[] left = {                                                       // ragged: no line fills the column
                "In the cellars of the old town house the", "boxes stand in rows along the walls, each",
                "one labelled by a hand long gone. Nobody", "comes down after dark, the lamps are", 
                "switched off one by one at seven and the", "doors are locked behind the last clerk",
                "who leaves the building by the side gate", "and the paper keeps the night watch over" };
            for (int i = 0; i < left.length; i++) text(cs, f, 10, x1, top - i * lead, left[i]);
            cs.drawImage(photo, x2 + 15 * MM, top - 9 * lead, 75 * MM, 8 * lead);  // under most of the next paragraph
            String[] right = {
                "the shelves until the morning comes.", "",
                "    The reading room opens at nine and the", "first visitors are students with notes",
                "and laptops, then the historians arrive", "with their lists of boxes, and later the",
                "families looking for a name, a date, a", "house that stood here before the war and",
                "a photograph of a grandmother's wedding." };
            for (int i = 0; i < right.length; i++) if (!right[i].isEmpty()) text(cs, f, 10, x2, top - i * lead, right[i]);
            PDFormXObject note = new PDFormXObject(d.pdf);                      // a panel and its words, one group
            note.setBBox(A4);
            note.setResources(new PDResources());
            COSDictionary attrs = new COSDictionary();
            attrs.setItem(COSName.S, COSName.TRANSPARENCY);
            note.getCOSObject().setItem(COSName.GROUP, attrs);
            try (var fcs = new PDFormContentStream(note)) {
                fcs.setNonStrokingColor(new Color(250, 230, 90));
                fcs.addRect(x1, top - 14 * lead - 6, x2 + col - x1, 3 * lead + 10);   // under both columns
                fcs.fill();
                fcs.setNonStrokingColor(Color.BLACK);
                String[] lines = { "A note set on a translucent panel stays readable: its words are text,",
                                   "whatever the panel is baked into, and they read after both columns", "of the article." };
                for (int i = 0; i < lines.length; i++) {
                    fcs.beginText();
                    fcs.setFont(f, 10);
                    fcs.newLineAtOffset(x1 + 4, top - 12 * lead - i * lead);
                    fcs.showText(lines[i]);
                    fcs.endText();
                }
            }
            PDExtendedGraphicsState translucent = new PDExtendedGraphicsState();
            translucent.setNonStrokingAlphaConstant(0.9f);
            cs.saveGraphicsState();
            cs.setGraphicsStateParameters(translucent);
            cs.drawForm(note);
            cs.restoreGraphicsState();
            text(cs, f, 10, A4.getWidth() + 20 * MM, top, "The neighbour page, past the edge.");   // the spread's other half
        }
        try (var cs = d.page(A4)) {
            second = d.pdf.getPage(1);
            text(cs, f, 10, -150 * MM, top, "The neighbour page, past the edge.");
            text(cs, f, 30, x1, H - 30 * MM, "The archive");                   // a title on two lines, set solid
            text(cs, f, 30, x1, H - 30 * MM - 30, "at night");
            String[] body = { "Every city keeps a memory of paper, and this", "one keeps it in the cellars of a house that",
                              "has seen 4 centuries of clerks come and go and", "will see a few more." };
            for (int i = 0; i < body.length; i++) text(cs, f, 10, x1, H - 55 * MM - i * lead, body[i]);
            // a lead painted in the middle of a mosaic of tiles that runs all around it: one stretch of paint
            String[] lead2 = { "A lead set in the middle of a mosaic of", "coloured tiles is still the article's text,",
                               "not a label of the drawing around it, and", "it reads where it stands." };
            float mx = x1, my = H - 230 * MM;
            for (int k = 0; k < 2; k++) {                                       // tiles a point or two apart, a hole for the lead
                for (int r = 0; r < 12; r++)
                    for (int c = 0; c < 24; c++) {
                        if ((c == 23 ? 1 : 0) != k || r >= 3 && r <= 8 && c >= 3 && c <= 20) continue;
                        cs.setNonStrokingColor(new Color(40 + 8 * c, 90 + 12 * r, 160));
                        cs.addRect(mx + c * 15, my + r * 11, 13 + (r + c) % 2, 8 + (r * c) % 2);
                        cs.fill();
                    }
                if (k == 0) {
                    cs.setNonStrokingColor(Color.BLACK);
                    for (int i = 0; i < lead2.length; i++) text(cs, f, 11, mx + 3 * 15 + 6, my + 8 * 11 - 2 - i * 14, lead2[i]);
                }
            }
        }
        outline(d.pdf, new Object[] { "MAG_p1_layout_v3", first }, new Object[] { "4", second });   // file names, a spread's number
    }

    /**
     * Two pages set in two ragged columns: the paragraph at the foot of page 1's right column carries on at
     * the top of page 2's LEFT column — the flow of a page set in columns. Its last line is long, not full:
     * ragged text wraps short of the column, so only the paragraph's own lines say what full is.
     */
    private static void columnsPageBreak(Doc d) throws IOException {
        PDFont f = d.sans();
        float x1 = 20 * MM, x2 = 110 * MM, lead = 12, top = H - 40 * MM;
        String[][] cols = {
            { "The first column opens the story of a long", "night in the reading room, where the lamps", "burn low and the clocks are the only voice.", "",
              "    A second paragraph begins with an indent", "and ends after two lines of its own." },
            { "The right column runs to the foot of the", "page with lines that never fill the column", "because the text is set ragged, as many", "magazines set their columns, and this one",
              "sentence is carried over the page break to" },
            { "the next page, where it ends in the first", "column with a short last line." },
            { "    The right column of the second page opens", "a paragraph of its own and closes it." } };
        for (int p = 0; p < 2; p++)
            try (var cs = d.page(A4)) {
                for (int c = 0; c < 2; c++) {
                    String[] lines = cols[2 * p + c];
                    for (int i = 0; i < lines.length; i++)
                        if (!lines[i].isEmpty()) text(cs, f, 10, c == 0 ? x1 : x2, top - i * lead, lines[i]);
                }
            }
    }

    /**
     * A press page: a title on two lines set solid at 28 pt across the page, then three columns of 8 pt on the
     * same baselines, a paragraph of two lines closing the middle one. Over the whole page the lines of the
     * three columns share their baselines, so a leading measured across them is 0 — and every block of two
     * lines, the title first, was judged by it and cut in two.
     */
    private static void threeColumns(Doc d) throws IOException {
        PDFont f = d.sans();
        float lead = 10, top = H - 70 * MM, w = 58 * MM;
        WORDS.put("doc_three_columns", List.of(
            "The night shift of the city archive",
            "A short paragraph of two lines closes the middle column"));
        String[][] cols = {
            { "The archive keeps its doors shut after six,", "but the work goes on in the back rooms where", "the clerks sort the boxes that came in during", "the day, number them and carry them down to", "the cellars on a trolley that squeaks at every", "turn of the long corridor under the hall." },
            { "Nobody has oiled the trolley for years, and", "the clerks like it that way: they hear each", "other coming from the far end of the cellar.", "",
              "A short paragraph of two lines closes the", "middle column of the page." },
            { "At midnight the last box is down, the lamps", "go out one by one, and the night watchman", "takes his first round through the empty", "rooms, his torch on the shelves, his keys", "on a ring at his belt, until the morning", "when the first readers knock at the door." } };
        try (var cs = d.page(A4)) {
            text(cs, f, 28, 20 * MM, H - 30 * MM, "The night shift of");
            text(cs, f, 28, 20 * MM, H - 30 * MM - 28, "the city archive");
            for (int c = 0; c < 3; c++)
                for (int i = 0; i < cols[c].length; i++)
                    if (!cols[c][i].isEmpty()) text(cs, f, 8, 20 * MM + c * (w + 5 * MM), top - i * lead, cols[c][i]);
        }
    }

    /**
     * A contents page on a coloured ground: the whole page is a tinted rectangle, a title runs across the top
     * beside a page number (so it is no heading over the rest alone),
     * a note stands in a narrow column on the left, and a grid of two rows of two cells — a number, a title of
     * one or two lines, a short description — fills the right. The ground covers every row alike; counted as a
     * screen, it left no row to cut, and the grid was read line by line across its cells.
     */
    private static void gridBackground(Doc d) throws IOException {
        PDFont f = d.sans();
        String[][] cells = {
            { "18", "Working together", "for a missing child", "A child disappears near a village and", "the police of two countries search for", "him together until he is found." },
            { "24", "Silent witnesses", "", "Fingerprints and DNA profiles bring a", "murderer to trial after months of work", "in the laboratory." },
            { "38", "Faces for the victims", "", "Police and charities work hand in hand", "to recognise the victims of human", "trafficking on the street." },
            { "40", "A shameless trade", "in human beings", "In the present migration crisis, the", "smugglers run a very lucrative trade,", "alone or within criminal networks." } };
        WORDS.put("doc_grid_background", List.of(                              // the note first, then each cell whole
            "A note on the left runs down beside the first two rows of the",
            "Working together for a missing child", "A child disappears near a village and the police of two countries search for him together",
            "A shameless trade in human beings", "In the present migration crisis, the smugglers run a very lucrative"));   // by rows or by columns
        try (var cs = d.page(A4)) {
            cs.setNonStrokingColor(new Color(186, 206, 216));                    // the ground: the whole page
            cs.addRect(0, 0, A4.getWidth(), A4.getHeight());
            cs.fill();
            cs.setNonStrokingColor(Color.BLACK);
            text(cs, f, 36, 15 * MM, H - 30 * MM, "Contents of the year");
            text(cs, f, 20, 150 * MM, H - 28 * MM, "4");                        // a page number in the title's band
            String[] note = { "A note on the left runs", "down beside the first two", "rows of the grid, the way", "a foreword sits beside", "the contents of a report", "and reads before them.",
                              "It is long enough to stand", "beside both rows at once." };
            for (int i = 0; i < note.length; i++) text(cs, f, 8, 15 * MM, H - 60 * MM - i * 10, note[i]);
            float cw = 62 * MM, gut = 4 * MM, x0 = 62 * MM, rowH = 45 * MM;
            for (int k = 0; k < 4; k++) {
                float x = x0 + (k % 2) * (cw + gut), y = H - 60 * MM - (k / 2) * rowH;
                String[] c = cells[k];
                cs.setStrokingColor(new Color(90, 110, 125));                    // the rule over the cell
                cs.moveTo(x, y + 14);
                cs.lineTo(x + cw, y + 14);
                cs.stroke();
                text(cs, f, 20, x - 1, y - 12, c[0]);
                text(cs, f, 10, x + 9 * MM, y - 4, c[1]);
                if (!c[2].isEmpty()) text(cs, f, 10, x + 9 * MM, y - 16, c[2]);
                for (int i = 3; i < c.length; i++) text(cs, f, 7, x + 9 * MM, y - 30 - (i - 3) * 9, c[i]);
            }
        }
    }

    /**
     * A picture tiled over the page as a wallpaper: the same photograph placed six times in a grid (embedded six
     * times, the same bytes under six names, as a layout program does), a column of copy set over part of it.
     * A reader of the book sees the picture once.
     */
    private static void wallpaper(Doc d) throws IOException {
        PDFont f = d.sans();
        WORDS.put("doc_wallpaper", List.of("The same photograph is laid six times over the page"));
        try (var cs = d.page(A4)) {
            for (int k = 0; k < 6; k++)                                         // six embeddings, one picture
                cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(256, 160), 0.88f),
                             15 * MM + (k % 2) * 95 * MM, H - 15 * MM - (k / 2 + 1) * 62 * MM, 85 * MM, 55 * MM);
            String[] copy = { "The same photograph is laid six times over the", "page as a wallpaper, the way a designer fills a",
                              "spread with one picture, and the article runs over", "it in a column of its own, long enough to read as",
                              "copy and never as the label of a drawing." };
            for (int i = 0; i < copy.length; i++) text(cs, f, 10, 60 * MM, H - 120 * MM - i * 12, copy[i]);   // across the grid
        }
    }

    /**
     * Confetti: six small coloured tiles (two bars each) strewn down a column of copy, one under each of its six
     * paragraphs, so the text parts every tile from the next. One drawing for the reader, not six.
     */
    private static void confetti(Doc d) throws IOException {
        PDFont f = d.sans();
        WORDS.put("doc_confetti", List.of("The tiles of a pattern bleed in from the page before"));
        try (var cs = d.page(A4)) {
            float x = 30 * MM, y = H - 30 * MM;
            for (int p = 0; p < 6; p++) {
                String[] para = { p == 0 ? "The tiles of a pattern bleed in from the page before" : "Another paragraph of the article runs on down the",
                                  "and land between the paragraphs of the article, a", "few of them under each one, small and bright and", "with no word of their own to say what they are." };
                for (int i = 0; i < para.length; i++) text(cs, f, 10, x, y - i * 12, para[i]);
                y -= 4 * 12 + 4;
                for (int k = 0; k < 2; k++) {                                   // a tile: two bars side by side
                    cs.setNonStrokingColor(k == 0 ? new Color(230, 70, 60) : new Color(40, 150, 210));
                    cs.addRect(x + 40 * MM + p * 6 * MM + k * 14, y - 8, 14, 8);
                    cs.fill();
                }
                cs.setNonStrokingColor(Color.BLACK);
                y -= 20;
            }
        }
    }

    /**
     * Two drawings one above the other, each with its caption under it, the page's copy above them. Each
     * caption is text: once the two drawings were joined across their captions (no body text between them)
     * and the captions' words left every text target as labels of one picture.
     */
    private static void twoFigures(Doc d) throws IOException {
        PDFont f = d.sans();
        float x = 30 * MM;
        WORDS.put("doc_two_figures", List.of("Figure 1: Two boxes joined by a line", "Figure 2: Three boxes in a row"));
        try (var cs = d.page(A4)) {
            String[] copy = { "The report closes with two drawings of the archive's plan, the first of the old reading room",
                              "and the second of the new one, each with the caption that says what it shows." };
            for (int i = 0; i < copy.length; i++) text(cs, f, 10, x, H - 30 * MM - i * 12, copy[i]);
            for (int k = 0; k < 2; k++) {
                float top = H - 50 * MM - k * 80 * MM;                          // a drawing 50 mm tall, its caption under it
                cs.setStrokingColor(Color.DARK_GRAY);
                cs.addRect(x, top - 50 * MM, 120 * MM, 50 * MM);
                cs.stroke();
                cs.setNonStrokingColor(k == 0 ? new Color(230, 120, 60) : new Color(60, 140, 210));
                for (int b = 0; b < 2 + k; b++) { cs.addRect(x + 10 * MM + b * 38 * MM, top - 35 * MM, 25 * MM, 20 * MM); }
                cs.fill();
                cs.moveTo(x + 35 * MM, top - 25 * MM);
                cs.lineTo(x + 48 * MM, top - 25 * MM);
                cs.stroke();
                cs.setNonStrokingColor(Color.BLACK);
                text(cs, f, 9, x + 30 * MM, top - 50 * MM - 14, k == 0 ? "Figure 1: Two boxes joined by a line" : "Figure 2: Three boxes in a row");
            }
        }
    }

    /**
     * A paragraph the page break cuts, and an infographic at the top of the next page: its legend and two short
     * labels are read before the column goes on. They do not close the paragraph: its sequel joins it.
     */
    private static void breakLabels(Doc d) throws IOException {
        PDFont f = d.sans();
        float x = 20 * MM, lead = 12;
        WORDS.put("doc_break_labels", List.of(
            "and the sentence the press cut at the foot of the page goes on at the top of the next",
            "Four facts about the archive"));
        try (var cs = d.page(A4)) {
            String[] col = { "The archive opened its new reading room this year, and", "the visitors came in greater numbers than ever before,",
                             "students in the evening and historians in the morning,", "and the sentence the press cut at the foot of the page goes" };
            for (int i = 0; i < col.length; i++) text(cs, f, 10, x, 60 * MM - i * lead, col[i]);
        }
        try (var cs = d.page(A4)) {
            cs.setNonStrokingColor(new Color(120, 170, 90));                    // the infographic: a field of dots
            for (int r = 0; r < 8; r++) for (int c = 0; c < 30; c++) { cs.addRect(x + c * 5.5f * MM, H - 30 * MM - r * 5 * MM, 8, 8); }
            cs.fill();
            cs.setNonStrokingColor(Color.BLACK);
            text(cs, f, 8, x, H - 80 * MM, "Four facts about the archive");
            text(cs, f, 8, x + 90 * MM, H - 80 * MM, "Volume: the boxes it holds.");
            text(cs, f, 8, x + 140 * MM, H - 80 * MM, "Age: the oldest letter.");
            String[] col = { "on at the top of the next one, under the drawing, and", "ends here, a few lines down, as any paragraph does.", "",
                             "    A new paragraph opens with an indent and runs on", "for two lines of its own." };
            for (int i = 0; i < col.length; i++) if (!col[i].isEmpty()) text(cs, f, 10, x, H - 95 * MM - i * lead, col[i]);
        }
    }

    /**
     * A report set in 9 pt with an article set larger, in 11 pt: its paragraphs of copy make 11 pt a text style,
     * so the two lines that open its second page — the end of a sentence the page cut — are text, not a heading.
     * Its title, in 18 pt bold, is the heading.
     */
    private static void twoTextStyles(Doc d) throws IOException {
        PDFont f = d.sans(), b = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        String body = "The report is set in a small size, line after line of it, the way annual reports set their long accounts of the year";
        for (int pg = 0; pg < 2; pg++)
            try (var cs = d.page(A4)) {
                for (int i = 0; i < 40; i++) {                                  // no two lines alike: no running head
                    String[] w = body.split(" ");
                    int k = (pg * 40 + i * 7) % w.length;
                    text(cs, f, 9, 20 * MM, H - 25 * MM - i * 11, String.join(" ", java.util.Arrays.copyOfRange(w, k, w.length)) + " " + String.join(" ", java.util.Arrays.copyOfRange(w, 0, k)));
                }
            }
        String[] para = { "The article runs over two pages and is set larger than", "the report around it, the way a feature stands out in",
                          "a magazine, in paragraphs of five lines or more that", "make its size a size for reading and not for titles,", "however large it is." };
        try (var cs = d.page(A4)) {
            text(cs, b, 18, 20 * MM, H - 25 * MM, "A feature set larger");
            for (int p = 0; p < 3; p++) for (int i = 0; i < para.length; i++) text(cs, f, 11, 20 * MM, H - 40 * MM - p * 80 - i * 14, para[i]);
        }
        try (var cs = d.page(A4)) {
            text(cs, f, 11, 20 * MM, H - 25 * MM, "so the two lines that open this page end the sentence");
            text(cs, f, 11, 20 * MM, H - 25 * MM - 14, "the page cut, and read as text.");
            for (int p = 0; p < 2; p++) for (int i = 0; i < para.length; i++) text(cs, f, 11, 20 * MM, H - 50 * MM - p * 80 - i * 14, para[i]);
        }
    }

    /**
     * A magazine: four articles, each opening on a page under a title set in a size of its own, fitted to the
     * page (40, 48, 56 and 64 pt), over a 9 pt body. No title size recurs, and every one is the largest text of
     * its page: the four are the first level of the contents, not the largest alone as the document's title.
     */
    private static void displayTitles(Doc d) throws IOException {
        PDFont f = d.sans();
        String[] titles = { "Night shift", "Paper trails", "Lost and found", "Open doors" };
        String body = "Each article runs on in a small size under its title, line after line, the way a magazine sets its pages for reading";
        String[] w = body.split(" ");
        for (int a = 0; a < 4; a++)
            try (var cs = d.page(A4)) {
                text(cs, f, 40 + 8 * a, 20 * MM, H - 40 * MM, titles[a]);
                for (int i = 0; i < 30; i++) {                                  // no two lines alike: no running head
                    int k = (a * 30 + i * 5) % w.length;
                    text(cs, f, 9, 20 * MM, H - 60 * MM - i * 11, String.join(" ", java.util.Arrays.copyOfRange(w, k, w.length)) + " " + String.join(" ", java.util.Arrays.copyOfRange(w, 0, k)));
                }
            }
    }

    /**
     * A feature's opening page: a title of two lines set solid at 90 pt, its second line one short word over the
     * first of two columns of 9 pt that start right under it — inside the band its descenders reserve.
     * The title reads as one heading, and its last word is not glued to the body's first.
     */
    private static void displaySpread(Doc d) throws IOException {
        PDFont f = d.sans();
        WORDS.put("doc_display_spread", List.of("Never walk alone", "The fans arrive by the special train at"));
        try (var cs = d.page(A4)) {
            text(cs, f, 90, 15 * MM, H - 70 * MM, "Never walk");
            text(cs, f, 90, 15 * MM, H - 70 * MM - 90, "alone");
            String[][] cols = {
                { "The fans arrive by the special train at", "twenty past two, and the police are", "waiting for them on the platform with", "the dogs and the horses, as every", "season, in the cold of the afternoon." },
                { "In the control room the screens show", "the station, the bridge and the stadium,", "and the officers follow the march of", "the supporters from one camera to the", "next until the gates of the stadium." } };
            float top = H - 70 * MM - 90 - 11;                                   // inside the title's descender band
            for (int c = 0; c < 2; c++)
                for (int i = 0; i < cols[c].length; i++) text(cs, f, 9, 15 * MM + c * 95 * MM, top - i * 11, cols[c][i]);
        }
    }

    /**
     * A spread's two columns in two widths (Courier, so a line's width is its length): a paragraph runs to the
     * foot of the narrow one, its last line full by its own measure but short of the wide one's, and goes on at
     * the top of the wide one. One paragraph.
     */
    private static void columnWidths(Doc d) throws IOException {
        PDFont f = new PDType1Font(Standard14Fonts.FontName.COURIER);
        String[] left = { "A spread sets its two columns in widths", "of their own, the narrow one on the left", "and the wide one on the right, and this",
                          "paragraph runs on for a while in it, set", "ragged as the magazine sets its pages, a", "few words more on each line than in the",
                          "paragraph runs to the foot of the narrow", "column, where the press cut it in the" };
        String[] right = { "middle of a sentence that goes on at the top of the", "wide column and ends there a few lines further on,",
                           "when the story has been told and the reader turns", "the page to read the next one, set in the same way,",
                           "with its own title and its own pictures around it,", "as any paragraph does, with a short last line." };
        try (var cs = d.page(A4)) {
            text(cs, f, 8, 15 * MM, H - 50 * MM, "Two widths");                  // a one-line item: the text's line
            for (int i = 0; i < left.length; i++) text(cs, f, 8, 15 * MM, H - 60 * MM - i * 10, left[i]);
            for (int i = 0; i < right.length; i++) text(cs, f, 8, 15 * MM + 74 * MM, H - 60 * MM - i * 10, right[i]);
        }
    }

    /** A page whose letters are drawn as shapes, as a drawing program exports them: it shows words and holds none. */
    private static void outlined(Doc d) throws IOException {
        try (var cs = d.page(A4); var ttf = new org.apache.fontbox.ttf.TTFParser().parse(new org.apache.pdfbox.io.RandomAccessReadBuffer(liberation()))) {
            float x = 72;
            for (char c : "Shapes".toCharArray()) {
                double[] p = new double[6];
                for (var it = ttf.getPath(String.valueOf(c)).getPathIterator(java.awt.geom.AffineTransform.getTranslateInstance(0, 0)); !it.isDone(); it.next())
                    switch (it.currentSegment(p)) {
                        case java.awt.geom.PathIterator.SEG_MOVETO -> cs.moveTo(x + (float) p[0] / 80, 700 + (float) p[1] / 80);
                        case java.awt.geom.PathIterator.SEG_CLOSE  -> cs.closePath();
                        case java.awt.geom.PathIterator.SEG_LINETO -> cs.lineTo(x + (float) p[0] / 80, 700 + (float) p[1] / 80);
                        default -> cs.lineTo(x + (float) p[2] / 80, 700 + (float) p[3] / 80);       // a curve's chord will do
                    }
                cs.fill();
                x += ttf.getAdvanceWidth(ttf.nameToGID(String.valueOf(c))) / 80f;
            }
        }
    }

    /** Facts that change nothing in most documents, so that losing one shows nowhere else: gate TRAITS states each. A required field of
     *  twelve characters at most, whose widget names no page (/P is optional); an output intent; the colour of a highlight; a dash that
     *  starts inside its pattern; a gradient that goes on past its start and not past its end; a numbered list. */
    private static void traits(Doc d) throws IOException {
        PDFont font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        try (var cs = d.page(A4)) {
            text(cs, font, 14, 72, 700, "What a reader does not miss");
            text(cs, font, 11, 72, 560, "To take a boat out, the rules are the same for everyone:");
            for (int i = 0; i < 3; i++) {
                text(cs, font, 11, 84, 544 - 15 * i, (i + 1) + ".");
                text(cs, font, 11, 98, 544 - 15 * i, new String[] { "sign the register at the office;", "check the weather board;", "bring the boat back before dark." }[i]);
            }
            cs.setLineWidth(3);
            cs.setLineDashPattern(new float[] { 12, 6 }, 5);
            cs.moveTo(72, 450);
            cs.lineTo(400, 450);
            cs.stroke();
            cs.saveGraphicsState();
            cs.addRect(72, 300, 300, 100);
            cs.clip();
            cs.shadingFill(shading(2, new float[] { 150, 0, 250, 0 }, new float[] { 1, 0.4f, 0.2f }, new float[] { 0.2f, 0.4f, 1 }, true, false));
            cs.restoreGraphicsState();
        }
        var intent = new PDOutputIntent(d.pdf, new ByteArrayInputStream(java.awt.color.ICC_Profile.getInstance(java.awt.color.ColorSpace.CS_sRGB).getData()));
        intent.setOutputConditionIdentifier("TRAIT_CONDITION");
        d.pdf.getDocumentCatalog().addOutputIntent(intent);
        PDPage page = d.pdf.getPage(0);
        COSDictionary field = widget(page, "Tx", "orphan", 72, 600, 272, 620);
        field.removeItem(COSName.P);
        field.setString(COSName.V, "Ada");
        field.setInt(COSName.FF, 2);                                                       // required
        field.setInt(COSName.MAX_LEN, 12);
        field.setString(COSName.DA, "/Helv 0 Tf 0 g");
        COSDictionary form = new COSDictionary(), resources = new COSDictionary(), fonts = new COSDictionary();
        fonts.setItem("Helv", font);
        resources.setItem(COSName.FONT, fonts);
        form.setItem(COSName.DR, resources);
        form.setItem(COSName.FIELDS, new COSArray(List.of(field)));
        d.pdf.getDocumentCatalog().getCOSObject().setItem(COSName.ACRO_FORM, form);
        var mark = new PDAnnotationHighlight();
        mark.setRectangle(new PDRectangle(72, 696, 200, 18));
        mark.setQuadPoints(new float[] { 72, 714, 272, 714, 72, 696, 272, 696 });
        mark.setColor(new PDColor(new float[] { 0.2f, 0.8f, 0.4f }, PDDeviceRGB.INSTANCE));
        page.setAnnotations(new ArrayList<>(List.of(PDAnnotation.createAnnotation(field), mark)));
    }

    /** Lines a reader cannot see, each hidden another way and none removed: a pen as thick as the line, then the
     *  annotations that hide (a filled square, thick ink, a black highlight, a filled text box, a stamp drawn on a plate, a thick line). And lines that are plain to
     *  see: struck through, in a thick frame, under a yellow highlight, in an empty square, under a signature's thin ink, under
     *  a filled square one sees through, under a stamp that is a frame and its word. */
    private static void covered(Doc d) throws IOException {
        PDFont font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        String[] lines = { "Hidden by pen", "Hidden by square", "Hidden by ink", "Hidden by highlight", "Hidden by textbox",
                "Seen struck", "Seen framed", "Seen highlighted", "Seen squared", "Seen signed", "Seen through",
                "Hidden by stamp", "Hidden by line", "Seen stamped" };
        List<PDAnnotation> notes = new ArrayList<>();
        try (var cs = d.page(A4)) {
            for (int i = 0; i < lines.length; i++) {
                float y = 700 - 50 * i;
                PDRectangle r = new PDRectangle(70, y - 5, 200, 18);
                COSDictionary a = new COSDictionary();
                a.setItem(COSName.TYPE, COSName.ANNOT);
                a.setItem(COSName.RECT, r);
                a.setItem(COSName.C, floats(0, 0, 0));
                COSDictionary pen = new COSDictionary();
                a.setItem(COSName.BS, pen);
                COSArray strokes = new COSArray(List.of(floats(70, y + 4, 270, y + 4)));
                String kind = null;
                text(cs, font, i == 5 ? 30 : 14, 72, y, lines[i]);
                cs.setStrokingColor(Color.BLACK);
                switch (i) {
                    case 0 -> { cs.setLineWidth(18); cs.moveTo(70, y + 4); cs.lineTo(270, y + 4); cs.stroke(); }
                    case 1 -> { kind = "Square"; a.setItem(COSName.IC, floats(0, 0, 0)); }
                    case 2 -> { kind = "Ink"; pen.setInt(COSName.W, 18); a.setItem(COSName.INKLIST, strokes); }
                    case 3 -> kind = "Highlight";
                    case 4 -> { kind = "FreeText"; a.setItem(COSName.C, floats(1, 1, 1)); a.setString(COSName.CONTENTS, "removed"); }
                    case 5 -> { cs.setLineWidth(2.5f); cs.moveTo(70, y + 10); cs.lineTo(270, y + 10); cs.stroke(); }
                    case 6 -> { cs.setLineWidth(12); cs.addRect(62, y - 14, 100, 36); cs.stroke(); }
                    case 7 -> { kind = "Highlight"; a.setItem(COSName.C, floats(1, 1, 0)); }
                    case 8 -> kind = "Square";
                    case 9 -> { kind = "Ink"; pen.setInt(COSName.W, 1); a.setItem(COSName.INKLIST, strokes); }
                    case 11, 13 -> {
                        kind = "Stamp";
                        a.removeItem(COSName.C);
                        var look = new org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream(d.pdf);
                        look.setBBox(new PDRectangle(100, 9));                             // half its size on the page: the matrix is the viewer's to work out
                        try (var out = look.getCOSObject().createOutputStream()) {
                            out.write((i == 11 ? "0.8 0.1 0.1 rg 0 0 100 9 re f" : "1 0 0 RG 1 w 1 1 98 7 re S").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                        }
                        COSDictionary ap = new COSDictionary();
                        ap.setItem(COSName.N, look);
                        a.setItem(COSName.AP, ap);
                    }
                    case 12 -> { kind = "Line"; pen.setInt(COSName.W, 18); a.setItem(COSName.L, floats(70, y + 4, 270, y + 4)); }
                    default -> { kind = "Square"; a.setItem(COSName.IC, floats(1, 0, 0)); a.setItem(COSName.CA, new COSFloat(0.3f)); }
                }
                if (kind == null) continue;
                a.setItem(COSName.SUBTYPE, COSName.getPDFName(kind));
                notes.add(PDAnnotation.createAnnotation(a));
            }
        }
        d.pdf.getPage(0).setAnnotations(notes);
    }

    /** A name to redact, and what quotes it: two bookmarks (the line itself, a title of another page), the document's title, author and a keyword. */
    private static void secret(Doc d) throws IOException {
        PDFont font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        try (var cs = d.page(A4)) {
            text(cs, font, 14, 72, 700, "Public line before.");
            text(cs, font, 11, 72, 680, "The files of the month are kept at the office, open to all every morning.");
            text(cs, font, 14, 72, 600, "SECRET John Doe 1234");
            text(cs, font, 14, 72, 500, "Public line after.");
        }
        try (var cs = d.page(A4)) {
            text(cs, font, 14, 72, 700, "Public file of the month");
        }
        PDPage p1 = d.pdf.getPage(0), p2 = d.pdf.getPage(1);
        PDDocumentOutline outline = new PDDocumentOutline();
        PDOutlineItem quoted = item("SECRET John Doe 1234", p1, 614);
        quoted.addLast(item("Public line after.", p1, 514));
        outline.addLast(item("Public line before.", p1, 714));
        outline.addLast(quoted);
        outline.addLast(item("File of John Doe", p2, 714));
        d.pdf.getDocumentCatalog().setDocumentOutline(outline);
        var info = d.pdf.getDocumentInformation();
        info.setTitle("The file of John Doe");
        info.setSubject("A public file");
        info.setAuthor("J. Doe");
        info.setKeywords("public, John");
    }

    private static void metadata(Doc d) throws IOException {
        var info = d.pdf.getDocumentInformation();
        info.setTitle("Matrix Metadata Sample TITLE_TOKEN");
        info.setAuthor("Author AUTHOR_TOKEN");
        info.setSubject("Subject SUBJECT_TOKEN");
        info.setKeywords("alpha,beta,KEYWORD_TOKEN");
        info.setCreator("A Word Processor");
        info.setProducer("Some PDF Library 9");
        info.setCreationDate(new GregorianCalendar(TimeZone.getTimeZone("UTC")) {{ setTimeInMillis(1_100_000_000_000L); }});
        try (var cs = d.page(A4)) {
            d.header(cs, "doc_metadata");
            text(cs, d.sans(), 14, 20 * MM, H - 40 * MM, "The Info dictionary carries title/author/subject/keywords.");
        }
    }

    /** A PDF 2.0 that says its title, a bookmark, a hidden layer's name and a figure's description in UTF-8. */
    private static void utf8(Doc d) throws IOException {
        d.pdf.getDocument().setVersion(2.0f);
        d.pdf.getDocumentInformation().getCOSObject().setItem(COSName.TITLE, utf8("Éléphant 表 Ÿ"));
        var layers = new PDOptionalContentProperties();
        PDOptionalContentGroup off = new PDOptionalContentGroup("draft");
        off.getCOSObject().setItem(COSName.NAME, utf8("Brouillon œ"));
        layers.addGroup(off);
        layers.setGroupEnabled(off, false);
        d.pdf.getDocumentCatalog().setOCProperties(layers);
        try (var cs = d.page(A4)) {
            d.header(cs, "doc_utf8");
            text(cs, d.sans(), 14, 20 * MM, H - 40 * MM, "The strings of this file are in UTF-8.");
            cs.beginMarkedContent(COSName.OC, off);
            text(cs, d.sans(), 14, 20 * MM, H - 60 * MM, "HIDDEN WORDS");
            cs.endMarkedContent();
        }
        outline(d.pdf, new Object[] { "x", d.pdf.getPage(0), 800f });
        d.pdf.getDocumentCatalog().getDocumentOutline().getFirstChild().getCOSObject().setItem(COSName.TITLE, utf8("Première partie ✓"));
    }
    private static org.apache.pdfbox.cos.COSString utf8(String s) { return new org.apache.pdfbox.cos.COSString(("\uFEFF" + s).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }

    /**
     * Words drawn twice on one spot, read once: an exact copy, a box between the two and each in its own clip, an outline then a fill
     * of the same black. And two that must both stay painted: a shadow moved by 2 pt, a white outline under a fill.
     */
    private static void doubled(Doc d) throws IOException {
        PDFont helv = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        try (var cs = d.page(new PDRectangle(400, 300))) {
            text(cs, helv, 13, 40, 270, "MATRIX::text_doubled");
            for (int i = 0; i < 2; i++) {
                cs.saveGraphicsState();                          // each copy boxed in a clip of its own, as Quartz does
                cs.addRect(20 + i, 205, 230, 40);
                cs.clip();
                cs.setNonStrokingColor(new Color(230, 230, 240));
                cs.addRect(30, 212, 200, 26);
                cs.fill();
                cs.setNonStrokingColor(Color.BLACK);
                text(cs, helv, 14, 40, 220, "Copied exactly");
                cs.restoreGraphicsState();
            }
            cs.setLineWidth(0.6f);
            cs.setRenderingMode(RenderingMode.STROKE);
            text(cs, helv, 14, 40, 170, "Outlined then filled");
            cs.setRenderingMode(RenderingMode.FILL);
            text(cs, helv, 14, 40, 170, "Outlined then filled");
            var pale = new org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState();
            pale.setNonStrokingAlphaConstant(0.75f);
            cs.saveGraphicsState();
            cs.setGraphicsStateParameters(pale);
            cs.setNonStrokingColor(new Color(50, 50, 50));
            text(cs, PDType0Font.load(d.pdf, liberation()), 14, 40, 145, "Covered whole ");   // a subset of its own, a space the other has not; see-through, but wholly under the next
            cs.restoreGraphicsState();
            cs.setNonStrokingColor(new Color(120, 0, 0));
            text(cs, PDType0Font.load(d.pdf, liberation()), 14, 40, 145, "Covered whole");
            text(cs, helv, 14, 40, 16, "Seen under");
            cs.saveGraphicsState();
            cs.setGraphicsStateParameters(pale);
            cs.setNonStrokingColor(Color.BLUE);
            text(cs, helv, 14, 40, 16, "Seen under");           // see-through above: the first shows
            cs.restoreGraphicsState();
            cs.setNonStrokingColor(new Color(200, 200, 200));
            text(cs, helv, 24, 42, 118, "Shadowed");
            cs.setNonStrokingColor(new Color(20, 60, 140));
            text(cs, helv, 24, 40, 120, "Shadowed");
            cs.setNonStrokingColor(new Color(20, 60, 140));
            cs.addRect(30, 50, 220, 40);
            cs.fill();
            cs.setStrokingColor(Color.WHITE);
            cs.setLineWidth(3);
            cs.setRenderingMode(RenderingMode.STROKE);
            text(cs, helv, 24, 40, 62, "Haloed");
            cs.setRenderingMode(RenderingMode.FILL);
            cs.setNonStrokingColor(Color.RED);
            text(cs, helv, 24, 40, 62, "Haloed");
            PDFont blank = PDType0Font.load(d.pdf, liberation());   // hard spaces alone, twice: no ink to keep painted
            text(cs, blank, 24, 300, 62, "\u00A0\u00A0");
            text(cs, blank, 24, 300, 61, "\u00A0\u00A0");
            // what a drawing program leaves of an effect: the title again, in a group of its own, a little aside, in no ink
            cs.setNonStrokingColor(new Color(20, 60, 140));
            text(cs, helv, 24, 220, 120, "Titled");
            PDFormXObject effect = group(d, Color.WHITE, 0, 0, 0, 0);
            var none = new PDExtendedGraphicsState();
            none.setNonStrokingAlphaConstant(0f);
            try (var in = new PDFormContentStream(effect)) {
                in.setGraphicsStateParameters(none);
                in.beginText();
                in.setFont(helv, 24);
                in.newLineAtOffset(220, 117.5f);
                in.showText("Titled");
                in.endText();
            }
            cs.drawForm(effect);
        }
    }

    /**
     * Layers named by what is DRAWN, not by the page's marked content: a form and an image switched off by their own
     * {@code /OC} (the form's through an OCMD), and a form left on. A viewer hides the first two; an importer that
     * only knows {@code /OC … BDC} paints a hidden watermark over the page.
     */
    private static void layerObjects(Doc d) throws IOException {
        PDRectangle size = new PDRectangle(400, 300);
        var ocProps = new PDOptionalContentProperties();
        PDOptionalContentGroup on = new PDOptionalContentGroup("Shown object"), off = new PDOptionalContentGroup("Hidden object");
        ocProps.addGroup(on);
        ocProps.addGroup(off);
        ocProps.setGroupEnabled(off, false);
        d.pdf.getDocumentCatalog().setOCProperties(ocProps);
        PDFont helv = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        COSDictionary member = new COSDictionary();
        member.setItem(COSName.TYPE, COSName.getPDFName("OCMD"));
        member.setItem(COSName.getPDFName("OCGs"), off);
        BufferedImage red = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 400; i++) red.setRGB(i % 20, i / 20, 0xC00000);
        var image = org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(d.pdf, red);
        image.getCOSObject().setItem(COSName.OC, off);
        try (var cs = d.page(size)) {
            text(cs, helv, 13, 40, 270, "MATRIX::layer_objects");
            cs.drawForm(boxed(d, helv, "SHOWN FORM", on.getCOSObject(), 40));
            cs.drawForm(boxed(d, helv, "HIDDEN FORM", member, 210));
            cs.drawImage(image, 40, 20, 100, 60);
            text(cs, helv, 13, 210, 50, "beside a hidden image");
        }
    }
    /** A form of one filled box and a word on it, its layer in its own dictionary. */
    private static org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject boxed(Doc d, PDFont font, String word, COSDictionary layer, float x) throws IOException {
        var form = new org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject(d.pdf);
        form.setBBox(new PDRectangle(400, 300));
        form.setResources(new org.apache.pdfbox.pdmodel.PDResources());
        form.getCOSObject().setItem(COSName.OC, layer);
        try (var cs = new org.apache.pdfbox.pdmodel.PDFormContentStream(form)) {
            cs.setNonStrokingColor(new Color(200, 220, 255));
            cs.addRect(x, 120, 150, 100);
            cs.fill();
            cs.setNonStrokingColor(Color.BLACK);
            cs.beginText();
            cs.setFont(font, 13);
            cs.newLineAtOffset(x + 20, 165);
            cs.showText(word);
            cs.endText();
        }
        return form;
    }

    /**
     * The tracks that ride BESIDE the ink, one of each so a loss is unambiguous: a text field with a
     * value and a checkbox that is on, a highlight and a note, two layers (one on, one off) with real
     * content, an external and an internal link, a two-level outline. No paint or text gate sees these.
     * The hidden layer's name and the external URI carry quotes and markup: they are written into
     * attributes, and an unescaped quote once made the whole container unreadable.
     */
    private static void rich(Doc d) throws IOException {
        PDRectangle size = new PDRectangle(400, 300);
        var ocProps = new PDOptionalContentProperties();
        PDOptionalContentGroup on = new PDOptionalContentGroup("Visible layer"), off = new PDOptionalContentGroup("Hidden \"draft\" layer");
        ocProps.addGroup(on);
        ocProps.addGroup(off);
        ocProps.setGroupEnabled(off, false);
        d.pdf.getDocumentCatalog().setOCProperties(ocProps);
        PDFont helv = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        try (var cs = d.page(size)) {
            text(cs, helv, 13, 40, 270, "MATRIX::rich");
            text(cs, helv, 13, 40, 250, "RICH FIXTURE - page 1");
            text(cs, helv, 13, 40, 220, "external link below, internal link to page 2");
            cs.beginMarkedContent(COSName.OC, on);
            cs.setNonStrokingColor(Color.RED);
            text(cs, helv, 13, 40, 180, "VISIBLE LAYER");
            cs.endMarkedContent();
            cs.beginMarkedContent(COSName.OC, off);
            cs.setNonStrokingColor(Color.BLUE);
            text(cs, helv, 13, 40, 150, "HIDDEN LAYER");
            cs.endMarkedContent();
            cs.setNonStrokingColor(Color.BLACK);
            text(cs, helv, 13, 40, 110, "form field and annotations sit on this page");
        }
        try (var cs = d.page(size)) {
            text(cs, helv, 13, 40, 250, "RICH FIXTURE - page 2");
            text(cs, helv, 13, 40, 210, "internal target");
        }
        PDPage p1 = d.pdf.getPage(0), p2 = d.pdf.getPage(1);

        // AcroForm: fields as plain widget dictionaries, values stated, no appearance streams
        COSDictionary text = widget(p1, "Tx", "fullname", 220, 100, 380, 124);
        text.setString(COSName.V, "Ada Lovelace");
        text.setString(COSName.DA, "/Helv 0 Tf 0 g");
        COSDictionary box = widget(p1, "Btn", "agreed", 220, 60, 244, 84);
        box.setName(COSName.V, "Yes");
        box.setName(COSName.AS, "Yes");
        COSDictionary dr = new COSDictionary(), fonts = new COSDictionary();
        fonts.setItem("Helv", helv);
        dr.setItem(COSName.FONT, fonts);
        COSDictionary form = new COSDictionary();
        form.setItem(COSName.FIELDS, new COSArray(List.of(text, box)));
        form.setString(COSName.DA, "/Helv 0 Tf 0 g");
        form.setItem(COSName.DR, dr);
        d.pdf.getDocumentCatalog().getCOSObject().setItem(COSName.ACRO_FORM, form);

        var hl = new PDAnnotationHighlight();
        hl.setRectangle(new PDRectangle(38, 240, 212, 26));
        hl.setQuadPoints(new float[] { 38, 266, 250, 266, 38, 240, 250, 240 });
        hl.setColor(new PDColor(new float[] { 1, 1, 0 }, PDDeviceRGB.INSTANCE));
        hl.setTitlePopup("reviewer");
        hl.setContents("look at this title");
        var note = new PDAnnotationText();
        note.setRectangle(new PDRectangle(350, 240, 22, 22));
        note.setColor(new PDColor(new float[] { 1, 0.6f, 0 }, PDDeviceRGB.INSTANCE));
        note.setTitlePopup("reviewer");
        note.setContents("a sticky note");

        List<PDAnnotation> annots = new ArrayList<>(List.of(PDAnnotation.createAnnotation(text), PDAnnotation.createAnnotation(box), hl, note));
        annots.add(uriLink(new PDRectangle(40, 214, 180, 18), "https://example.org/?q=\"quoted\"&a=<b>"));   // markup in values
        annots.add(goTo(new PDRectangle(230, 214, 130, 18), p2, 300));
        p1.setAnnotations(annots);

        PDDocumentOutline outline = new PDDocumentOutline();
        PDOutlineItem top = item("Rich fixture", p1, 300), child = item("Sub-section on page 2", p2, 300);
        top.addLast(child);
        outline.addLast(top);
        outline.openNode();
        top.openNode();
        d.pdf.getDocumentCatalog().setDocumentOutline(outline);
    }

    /**
     * A tag tree that tags nothing: a Document holding one empty Sect and no marked content, as a layout
     * program writes it with tagging switched off (the catalog's /MarkInfo does not say /Marked). The
     * text is the document's, untagged — read by the heuristic like any untagged PDF.
     */
    private static void taggedEmpty(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            text(cs, d.sans(), 18, 20 * MM, H - 30 * MM, "A tree that tags nothing");
            text(cs, d.sans(), 10, 20 * MM, H - 42 * MM, "The words on this page are marked by no element of the tag tree,");
            text(cs, d.sans(), 10, 20 * MM, H - 47 * MM, "so they are read as the text of an untagged page.");
        }
        var root = new PDStructureTreeRoot();
        var top = new PDStructureElement("Document", root);
        root.appendKid(top);
        top.appendKid(new PDStructureElement("Sect", top));
        d.pdf.getDocumentCatalog().setStructureTreeRoot(root);
        WORDS.put("tagged_empty", List.of("A tree that tags nothing",
            "The words on this page are marked by no element of the tag tree, so they are read as the text of an untagged page."));
    }

    /**
     * A tree that tags one caption of a page of text: a layout program tagging only the objects an export
     * happened to mark. The rest of the page is the document — read by the heuristic, the caption with it.
     */
    private static void taggedPartial(Doc d) throws IOException {
        String[] body = { "Most of this page is text that no element of the tag tree marks,",
                          "set in a column like any article, line after line, as an",
                          "untagged page would be, and read all the same as its text." };
        try (var cs = d.page(A4)) {
            text(cs, d.sans(), 18, 20 * MM, H - 30 * MM, "A tree that tags one caption");
            for (int i = 0; i < body.length; i++) text(cs, d.sans(), 10, 20 * MM, H - 45 * MM - i * 12, body[i]);
            COSDictionary props = new COSDictionary();
            props.setInt(COSName.MCID, 0);
            cs.beginMarkedContent(COSName.P, PDPropertyList.create(props));
            text(cs, d.sans(), 8, 20 * MM, H - 80 * MM, "Caption.");
            cs.endMarkedContent();
        }
        paragraphs(d, 1, 1);
        WORDS.put("tagged_partial", List.of("A tree that tags one caption", String.join(" ", body)));
    }

    /** A slide's footer drawn by its master and by itself, on one spot, each with a tag of its own: read once. */
    private static void taggedDoubled(Doc d) throws IOException {
        String[] lines = { "The body of the slide says this.", "Property of the workshop", "Property of the workshop" };
        try (var cs = d.page(A4)) {
            for (int i = 0; i < lines.length; i++) {
                COSDictionary props = new COSDictionary();
                props.setInt(COSName.MCID, i);
                cs.beginMarkedContent(COSName.P, PDPropertyList.create(props));
                text(cs, d.sans(), 11, 20 * MM, H - (i == 0 ? 40 : 60) * MM, lines[i]);
                cs.endMarkedContent();
            }
        }
        paragraphs(d, 3, 1);
        WORDS.put("tagged_doubled", List.of(lines[0], lines[1]));
    }

    /** Captions where a tree may put them besides a figure: alone in a section, in a table after its row, in a list before its item. */
    private static void taggedCaptions(Doc d) throws IOException {
        String[] marks = { "Figure 1: The jetty, drawn from memory.", "Jetty", "Nine miles", "Table 1: The range of a lamp.", "What the keeper carries", "A lantern" };
        try (var cs = d.page(new PDRectangle(400, 400))) {
            for (int i = 0; i < marks.length; i++) {
                COSDictionary props = new COSDictionary();
                props.setInt(COSName.MCID, i);
                cs.beginMarkedContent(COSName.P, PDPropertyList.create(props));
                text(cs, d.sans(), 10, i == 2 ? 200 : 40, 340 - 40 * (i > 1 ? i - 1 : i), marks[i]);
                cs.endMarkedContent();
            }
        }
        PDPage page = d.pdf.getPage(0);
        page.setStructParents(0);
        var root = new PDStructureTreeRoot();
        var top = new PDStructureElement("Document", root);
        root.appendKid(top);
        COSArray byMcid = new COSArray();
        String[][] tree = { { "Sect", "Caption" }, { "Table", "TR", "TD" }, { "Table", "TR", "TD" }, { "Table", "Caption" }, { "L", "Caption" }, { "L", "LI", "LBody" } };
        var open = new java.util.HashMap<String, PDStructureElement>();
        for (int i = 0; i < tree.length; i++) {
            PDStructureElement at = top;
            for (int k = 0; k < tree[i].length; k++) {
                String type = tree[i][k];
                PDStructureElement e = k < tree[i].length - 1 ? open.get(type) : null;
                if (e == null) { e = new PDStructureElement(type, at); at.appendKid(e); open.put(type, e); }
                at = e;
            }
            at.setPage(page);
            at.appendKid(i);
            byMcid.add(at);
        }
        var parents = new PDNumberTreeNode(PDParentTreeValue.class);
        parents.setNumbers(Map.of(0, new PDParentTreeValue(byMcid)));
        root.setParentTree(parents);
        d.pdf.getDocumentCatalog().setStructureTreeRoot(root);
    }

    /** A page as a browser tags it: every div a NonStruct, one in the other, around a line, the title and two paragraphs. */
    private static void taggedGroups(Doc d) throws IOException {
        String[][] marks = { { "P", "Walks of the high country" }, { "H1", "The two groups" }, { "P", "Seven hours up, by the lake." }, { "P", "The path is easy at first." } };
        try (var cs = d.page(A4)) {
            for (int i = 0; i < marks.length; i++) {
                COSDictionary props = new COSDictionary();
                props.setInt(COSName.MCID, i);
                cs.beginMarkedContent(COSName.P, PDPropertyList.create(props));
                text(cs, d.sans(), i == 1 ? 24 : 11, 20 * MM, H - (40 + 12 * i) * MM, marks[i][1]);
                cs.endMarkedContent();
            }
        }
        PDPage page = d.pdf.getPage(0);
        page.setStructParents(0);
        var root = new PDStructureTreeRoot();
        PDStructureElement at = new PDStructureElement("Document", root);
        root.appendKid(at);
        for (int k = 0; k < 2; k++) { var group = new PDStructureElement("NonStruct", at); at.appendKid(group); at = group; }
        COSArray byMcid = new COSArray();
        for (int i = 0; i < marks.length; i++) {
            var block = new PDStructureElement(marks[i][0], at);
            at.appendKid(block);
            block.setPage(page);
            block.appendKid(i);
            byMcid.add(block);
        }
        var parents = new PDNumberTreeNode(PDParentTreeValue.class);
        parents.setNumbers(Map.of(0, new PDParentTreeValue(byMcid)));
        root.setParentTree(parents);
        d.pdf.getDocumentCatalog().setStructureTreeRoot(root);
        WORDS.put("tagged_groups", java.util.Arrays.stream(marks).map(m -> m[1]).toList());
    }

    /** A table whose rows sit in a THead and a TBody, as every recent producer tags one, then a block of code: five
     *  marked lines, one indented, one after a blank line. */
    private static void taggedTable(Doc d, boolean inParagraph) throws IOException {
        PDFont sans = d.sans(), mono = new PDType1Font(Standard14Fonts.FontName.COURIER);
        Object[][] marks = {   // font, x, y, text
            { sans, 40f, 340f, "Lamp" }, { sans, 200f, 340f, "Range" }, { sans, 40f, 320f, "Jetty" }, { sans, 200f, 320f, "Nine miles" },
            { mono, 40f, 260f, "light on {" }, { mono, 64f, 248f, "turn slow-" }, { mono, 40f, 236f, "}" }, { mono, 40f, 212f, "light off" } };
        try (var cs = d.page(new PDRectangle(400, 400))) {
            for (int i = 0; i < marks.length; i++) {
                COSDictionary props = new COSDictionary();
                props.setInt(COSName.MCID, i);
                cs.beginMarkedContent(COSName.P, PDPropertyList.create(props));
                text(cs, (PDFont) marks[i][0], 10, (Float) marks[i][1], (Float) marks[i][2], (String) marks[i][3]);
                cs.endMarkedContent();
            }
        }
        PDPage page = d.pdf.getPage(0);
        page.setStructParents(0);
        var root = new PDStructureTreeRoot();
        var top = new PDStructureElement("Document", root);
        root.appendKid(top);
        COSArray byMcid = new COSArray();
        var holder = inParagraph ? new PDStructureElement("P", top) : top;           // a publisher's: P › Table
        if (inParagraph) top.appendKid(holder);
        var table = new PDStructureElement("Table", holder);
        holder.appendKid(table);
        for (int r = 0, mcid = 0; r < 2; r++) {
            var part = new PDStructureElement(r == 0 ? "THead" : "TBody", table);
            var row = new PDStructureElement("TR", part);
            table.appendKid(part);
            part.appendKid(row);
            for (int c = 0; c < 2; c++) {
                var cell = new PDStructureElement(r == 0 ? "TH" : "TD", row);
                cell.setPage(page);
                cell.appendKid(mcid++);
                byMcid.add(cell);
                row.appendKid(cell);
            }
        }
        var code = new PDStructureElement("Code", top);
        code.setPage(page);
        for (int mcid = 4; mcid < marks.length; mcid++) { code.appendKid(mcid); byMcid.add(code); }
        top.appendKid(code);
        var tree = new PDNumberTreeNode(PDParentTreeValue.class);
        tree.setNumbers(Map.of(0, new PDParentTreeValue(byMcid)));
        root.setParentTree(tree);
        d.pdf.getDocumentCatalog().setStructureTreeRoot(root);
    }

    /** The first page's tags: {@code elements} paragraphs of {@code marks} marked contents each. */
    private static void paragraphs(Doc d, int elements, int marks) throws IOException {
        PDPage page = d.pdf.getPage(0);
        page.setStructParents(0);
        var root = new PDStructureTreeRoot();
        var top = new PDStructureElement("Document", root);
        root.appendKid(top);
        COSArray byMcid = new COSArray();
        for (int e = 0; e < elements; e++) {
            var p = new PDStructureElement("P", top);
            p.setPage(page);
            for (int i = 0; i < marks; i++) { p.appendKid(e * marks + i); byMcid.add(p); }
            top.appendKid(p);
        }
        var tree = new PDNumberTreeNode(PDParentTreeValue.class);
        tree.setNumbers(Map.of(0, new PDParentTreeValue(byMcid)));
        root.setParentTree(tree);
        d.pdf.getDocumentCatalog().setStructureTreeRoot(root);
    }

    /** A line of the next page of a spread, begun before this page's edge: read up to the edge, no further. */
    private static void pastEdge(Doc d, PDPageContentStream cs) throws IOException {
        PDFont f = d.sans();
        text(cs, f, 12, 20 * MM, H - 60 * MM, "This page ends at its edge");
        text(cs, f, 12, A4.getWidth() - f.getStringWidth("Over") / 1000 * 12 - 0.5f, H - 100 * MM, "Over there the other page goes on");
        WORDS.put("text_past_edge", List.of("This page ends at its edge", "Over"));
        ABSENT.put("text_past_edge", List.of("there", "other"));
    }

    /** White on white, twice: a figure on a blue disc between the two, plain to see, and one with nothing between. */
    private static void onDisc(Doc d, PDPageContentStream cs) throws IOException {
        cs.setNonStrokingColor(Color.WHITE);
        cs.addRect(20 * MM, H - 120 * MM, 160 * MM, 80 * MM);
        cs.fill();
        cs.setNonStrokingColor(new Color(0x33, 0x69, 0x9F));
        ellipse(cs, 60 * MM, H - 80 * MM, 30, 30);
        cs.fill();
        cs.setNonStrokingColor(Color.WHITE);
        text(cs, d.sans(), 14, 60 * MM - 10, H - 80 * MM - 5, "Seen");
        text(cs, d.sans(), 14, 120 * MM, H - 80 * MM, "Unseen");
        cs.setNonStrokingColor(Color.BLACK);
        for (int i = 0; i < 6; i++)
            text(cs, d.sans(), 14, 20 * MM, H - 140 * MM - i * 18, "The keeper wrote the weather down every evening, and drew it too.");
    }

    /**
     * A tagged book with its table of contents tagged as a word processor writes it: a TOC whose TOCI entries
     * hold their words themselves (their MCIDs, no child element), then the two chapters. Every line is tagged.
     */
    private static void taggedToc(Doc d) throws IOException {
        Object[][] lines = {   // page, element (a TOCI hangs in the TOC), size, text
            { 0, "H1", 18f, "Contents" }, { 0, "TOCI", 11f, "1 The jetty . . . . . . . . . . 2" }, { 0, "TOCI", 11f, "2 The lamp . . . . . . . . . . 2" },
            { 1, "H1", 18f, "1 The jetty" }, { 1, "P", 11f, "The jetty runs out four hundred metres into the bay, and the light stands at its end." },
            { 1, "H1", 18f, "2 The lamp" }, { 1, "P", 11f, "The lamp turns once every twelve seconds and is seen from twenty miles at sea." } };
        var root = new PDStructureTreeRoot();
        var top = new PDStructureElement("Document", root);
        root.appendKid(top);
        PDStructureElement toc = null;
        List<COSArray> parents = new ArrayList<>();
        PDPageContentStream cs = null;
        int page = -1, mcid = 0;
        float y = 0;
        try {
            for (Object[] l : lines) {
                if ((Integer) l[0] != page) {
                    if (cs != null) cs.close();
                    cs = d.page(A4);
                    page = (Integer) l[0];
                    d.pdf.getPage(page).setStructParents(page);
                    parents.add(new COSArray());
                    mcid = 0;
                    y = H - 30 * MM;
                }
                String type = (String) l[1];
                COSDictionary props = new COSDictionary();
                props.setInt(COSName.MCID, mcid);
                cs.beginMarkedContent(COSName.getPDFName(type), PDPropertyList.create(props));
                text(cs, d.sans(), (Float) l[2], 20 * MM, y, (String) l[3]);
                cs.endMarkedContent();
                y -= 2 * (Float) l[2];
                PDStructureElement parent = top;
                if (type.equals("TOCI")) {
                    if (toc == null) { toc = new PDStructureElement("TOC", top); top.appendKid(toc); }
                    parent = toc;
                }
                var e = new PDStructureElement(type, parent);
                e.setPage(d.pdf.getPage(page));
                e.appendKid(mcid++);
                parent.appendKid(e);
                parents.getLast().add(e);
            }
        } finally { if (cs != null) cs.close(); }
        var tree = new PDNumberTreeNode(PDParentTreeValue.class);
        Map<Integer, PDParentTreeValue> nums = new HashMap<>();
        for (int i = 0; i < parents.size(); i++) nums.put(i, new PDParentTreeValue(parents.get(i)));
        tree.setNumbers(nums);
        root.setParentTree(tree);
        d.pdf.getDocumentCatalog().setStructureTreeRoot(root);
    }

    /** A tagged document with no text at all: one picture, marked as a Figure — its tree is its structure. */
    private static void taggedFigure(Doc d) throws IOException {
        try (var cs = d.page(A4)) {
            COSDictionary props = new COSDictionary();
            props.setInt(COSName.MCID, 0);
            cs.beginMarkedContent(COSName.getPDFName("Figure"), PDPropertyList.create(props));
            cs.drawImage(JPEGFactory.createFromImage(d.pdf, gradient(256, 160), 0.88f), 20 * MM, H - 120 * MM, 120 * MM, 75 * MM);
            cs.endMarkedContent();
        }
        PDPage page = d.pdf.getPage(0);
        page.setStructParents(0);
        var root = new PDStructureTreeRoot();
        var top = new PDStructureElement("Document", root);
        root.appendKid(top);
        var fig = new PDStructureElement("Figure", top);
        fig.setPage(page);
        fig.setAlternateDescription("A gradient");
        fig.appendKid(0);
        top.appendKid(fig);
        var tree = new PDNumberTreeNode(PDParentTreeValue.class);
        COSArray kids = new COSArray();
        kids.add(fig);
        tree.setNumbers(Map.of(0, new PDParentTreeValue(kids)));
        root.setParentTree(tree);
        d.pdf.getDocumentCatalog().setStructureTreeRoot(root);
    }

    /**
     * A genuinely TAGGED page: marked content with MCIDs, a StructTreeRoot, a ParentTree, MarkInfo.
     * The case that matters is the last element: ONE P holding TWO MCIDs, a paragraph split over two
     * lines. A builder mapping one element per block passes every easy tag and still splits it.
     */
    private static void tagged(Doc d) throws IOException {
        PDFont font = new PDType1Font(Standard14Fonts.FontName.HELVETICA), bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        Object[][] blocks = { { "H1", bold, 16f, 340f, "Titre principal du document" },
                              { "P", font, 10f, 310f, "Premier paragraphe, marque comme P dans l'arbre de balises." },
                              { "H2", bold, 12f, 275f, "Sous-titre de section" },
                              { "P", font, 10f, 248f, "Second paragraphe. La structure vient du PDF, pas de la geometrie." },
                              { "P", font, 10f, 228f, "Sa suite, sur une autre ligne, mais le MEME element P." },
                              { "Lbl", font, 10f, 200f, "1." },
                              { "LBody", font, 10f, 186f, "Le corps de l'item, dans son LBody." },
                              { "Span", font, 10f, 160f, "Un encadre ecrit en" },
                              { "Span", bold, 10f, 148f, "deux morceaux" } };
        // A form XObject that numbers its OWN marked content (/StructParents): its MCID 0 is not the page's.
        PDFormXObject note = new PDFormXObject(d.pdf);
        note.setBBox(new PDRectangle(400, 400));
        note.setResources(new PDResources());
        note.getCOSObject().setInt(COSName.STRUCT_PARENTS, 1);
        try (var fcs = new PDFormContentStream(note)) {
            COSDictionary props = new COSDictionary();
            props.setInt(COSName.MCID, 0);
            fcs.beginMarkedContent(COSName.P, PDPropertyList.create(props));
            fcs.beginText();
            fcs.setFont(font, 9);
            fcs.newLineAtOffset(40, 120);
            fcs.showText("Une note dans un form XObject, MCID 0 de son propre flux.");
            fcs.endText();
            fcs.endMarkedContent();
        }
        try (var cs = d.page(new PDRectangle(400, 400))) {
            text(cs, font, 8, 40, 380, "MATRIX::tagged");
            for (int mcid = 0; mcid < blocks.length; mcid++) {
                Object[] b = blocks[mcid];
                COSDictionary props = new COSDictionary();
                props.setInt(COSName.MCID, mcid);
                cs.beginMarkedContent(COSName.getPDFName((String) b[0]), PDPropertyList.create(props));
                text(cs, (PDFont) b[1], (Float) b[2], 40, (Float) b[3], (String) b[4]);
                cs.endMarkedContent();
            }
            cs.drawForm(note);
        }
        PDPage page = d.pdf.getPage(0);
        page.setStructParents(0);
        var root = new PDStructureTreeRoot();
        // The title is a producer's OWN type ("Titre"), standard only through the RoleMap — what Word and
        // InDesign write for every style.
        root.setRoleMap(Map.of("Titre", "H1"));
        var top = new PDStructureElement("Document", root);
        root.appendKid(top);
        // Everything sits in one Sect, as Typst writes a document: a wrapper that only groups — the chapters
        // are below it, not one chapter called « Content ».
        var document = new PDStructureElement("Sect", top);
        top.appendKid(document);
        COSArray byMcid = new COSArray();
        Object[][] groups = { { "Titre", new int[] { 0 } }, { "P", new int[] { 1 } }, { "H2", new int[] { 2 } }, { "P", new int[] { 3, 4 } } };
        for (Object[] g : groups) {
            var e = new PDStructureElement((String) g[0], document);
            e.setPage(page);
            // The H2 holds its words through a Div, as Typst writes every heading: a grouping element inside a
            // heading groups nothing — the heading's text is still its words.
            var owner = "H2".equals(g[0]) ? new PDStructureElement("Div", e) : e;
            if (owner != e) { owner.setPage(page); e.appendKid(owner); }
            for (int mcid : (int[]) g[1]) {
                owner.appendKid(mcid);
                byMcid.add(owner);
            }
            document.appendKid(e);
        }
        // L > LI > (Lbl, LBody): the LBody is the item's body, not an item of its own.
        var list = new PDStructureElement("L", document);
        var item = new PDStructureElement("LI", list);
        var label = new PDStructureElement("Lbl", item);
        var body = new PDStructureElement("LBody", item);
        for (var e : List.of(list, item, label, body)) e.setPage(page);
        label.appendKid(5);
        body.appendKid(6);
        byMcid.add(label);
        byMcid.add(body);
        item.appendKid(label);
        item.appendKid(body);
        list.appendKid(item);
        document.appendKid(list);
        // A callout as Typst writes one: a Div of loose Spans, one per styled piece — ONE paragraph to a reader.
        var callout = new PDStructureElement("Div", document);
        callout.setPage(page);
        for (int mcid : new int[] { 7, 8 }) {
            var span = new PDStructureElement("Span", callout);
            span.setPage(page);
            span.appendKid(mcid);
            byMcid.add(span);
            callout.appendKid(span);
        }
        document.appendKid(callout);
        // The note reaches its MCID through a reference that names the form's stream.
        var noteP = new PDStructureElement("P", document);
        noteP.setPage(page);
        var mcr = new PDMarkedContentReference();
        mcr.setPage(page);
        mcr.setMCID(0);
        mcr.getCOSObject().setItem(COSName.getPDFName("Stm"), note.getCOSObject());
        noteP.appendKid(mcr);
        document.appendKid(noteP);
        var parentTree = new PDNumberTreeNode(PDParentTreeValue.class);
        parentTree.setNumbers(Map.of(0, new PDParentTreeValue(byMcid), 1, new PDParentTreeValue(new COSArray(List.of(noteP)))));
        root.setParentTree(parentTree);
        root.setParentTreeNextKey(2);
        d.pdf.getDocumentCatalog().setStructureTreeRoot(root);
        var mark = new PDMarkInfo();
        mark.setMarked(true);
        d.pdf.getDocumentCatalog().setMarkInfo(mark);
        d.pdf.getDocumentCatalog().setLanguage("fr-CH");
    }

    // ── helpers ──────────────────────────────────────────────────────────────────

    /** Four cubic arcs: an ellipse centred on (cx, cy). */
    private static void ellipse(PDPageContentStream cs, float cx, float cy, float rx, float ry) throws IOException {
        float k = 0.5523f, ox = rx * k, oy = ry * k;
        cs.moveTo(cx + rx, cy);
        cs.curveTo(cx + rx, cy + oy, cx + ox, cy + ry, cx, cy + ry);
        cs.curveTo(cx - ox, cy + ry, cx - rx, cy + oy, cx - rx, cy);
        cs.curveTo(cx - rx, cy - oy, cx - ox, cy - ry, cx, cy - ry);
        cs.curveTo(cx + ox, cy - ry, cx + rx, cy - oy, cx + rx, cy);
        cs.closePath();
    }

    private static BufferedImage gradient(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) img.setRGB(x, y, (x << 16) | (((int) (y * 1.6) % 256) << 8) | ((x + y) % 256));
        return img;
    }

    private static PDFunctionType2 type2(float[] c0, float[] c1) {
        COSDictionary f = new COSDictionary();
        f.setInt(COSName.FUNCTION_TYPE, 2);
        f.setItem(COSName.DOMAIN, floats(0, 1));
        f.setItem(COSName.C0, floats(c0));
        f.setItem(COSName.C1, floats(c1));
        f.setInt(COSName.N, 1);
        return new PDFunctionType2(f);
    }

    /** Type 2 (axial) or 3 (radial), RGB, extended at both ends. */
    private static PDShading shading(int type, float[] coords, float[] from, float[] to) {
        return shading(type, coords, from, to, true, true);
    }

    private static PDShading shading(int type, float[] coords, float[] from, float[] to, boolean e0, boolean e1) {
        PDShading s = type == 2 ? new PDShadingType2(new COSDictionary()) : new PDShadingType3(new COSDictionary());
        s.setShadingType(type);
        s.setColorSpace(PDDeviceRGB.INSTANCE);
        COSDictionary dict = s.getCOSObject();
        dict.setItem(COSName.COORDS, floats(coords));
        dict.setItem(COSName.FUNCTION, type2(from, to));
        dict.setItem(COSName.EXTEND, new COSArray(List.of(COSBoolean.getBoolean(e0), COSBoolean.getBoolean(e1))));
        return s;
    }

    private static COSArray floats(float... v) {
        COSArray a = new COSArray();
        for (float f : v) a.add(new COSFloat(f));
        return a;
    }

    private static COSDictionary widget(PDPage page, String type, String name, float x0, float y0, float x1, float y1) {
        COSDictionary w = new COSDictionary();
        w.setName(COSName.TYPE, "Annot");
        w.setName(COSName.SUBTYPE, "Widget");
        w.setName(COSName.FT, type);
        w.setString(COSName.T, name);
        w.setItem(COSName.RECT, floats(x0, y0, x1, y1));
        w.setInt(COSName.F, 4);
        w.setItem(COSName.P, page);
        return w;
    }

    private static PDAnnotationLink uriLink(PDRectangle at, String uri) {
        var link = new PDAnnotationLink();
        link.setRectangle(at);
        var action = new PDActionURI();
        action.setURI(uri);
        link.setAction(action);
        link.setBorderStyle(noBorder());
        return link;
    }

    private static PDAnnotationLink goTo(PDRectangle at, PDPage target, float top) {
        var link = new PDAnnotationLink();
        link.setRectangle(at);
        link.setDestination(xyz(target, top));
        link.setBorderStyle(noBorder());
        return link;
    }

    private static PDBorderStyleDictionary noBorder() {
        var b = new PDBorderStyleDictionary();
        b.setWidth(0);
        return b;
    }

    private static PDPageXYZDestination xyz(PDPage page, float top) {
        var dest = new PDPageXYZDestination();
        dest.setPage(page);
        dest.setLeft(0);
        dest.setTop((int) top);
        return dest;
    }

    private static PDOutlineItem item(String title, PDPage page, float top) {
        var i = new PDOutlineItem();
        i.setTitle(title);
        i.setDestination(xyz(page, top));
        return i;
    }

    /** One top-level entry per {title, page}, each anchored at the page's top. */
    private static void outline(PDDocument pdf, Object[]... entries) {
        var outline = new PDDocumentOutline();
        for (Object[] e : entries) outline.addLast(item((String) e[0], (PDPage) e[1], H));
        outline.openNode();
        pdf.getDocumentCatalog().setDocumentOutline(outline);
    }

    /** A tagged page, then one its producer merged in untagged: the tree names more than half the text and nothing of the
     *  second page, which every text target once lost without a word. */
    private static void taggedHalf(Doc d) throws IOException {
        String[] one = { "The first page was tagged by its word processor,", "every line of it named by an element of the tree,",
                         "so the tree is the structure of the document,", "as its author meant it to be read by everyone." };
        String[] two = { "The annex was merged in afterwards, untagged,", "and no element of the tree says a word of it." };
        try (var cs = d.page(A4)) {
            for (int i = 0; i < one.length; i++) {
                COSDictionary props = new COSDictionary();
                props.setInt(COSName.MCID, i);
                cs.beginMarkedContent(COSName.P, PDPropertyList.create(props));
                text(cs, d.sans(), 11, 20 * MM, H - 40 * MM - i * 14, one[i]);
                cs.endMarkedContent();
            }
        }
        try (var cs = d.page(A4)) { for (int i = 0; i < two.length; i++) text(cs, d.sans(), 11, 20 * MM, H - 40 * MM - i * 14, two[i]); }
        paragraphs(d, 1, one.length);
        WORDS.put("tagged_half", List.of(String.join(" ", one), String.join(" ", two)));
    }

    /**
     * Type 3 text as Chrome's « Print to PDF » writes it: outlines drawn upside down under a font matrix that turns
     * them over ({@code d1}), a face spread over several fonts, a word's letters with it — and one word of glyphs in
     * colours of their own ({@code d0}), which no outline can hold: painted as drawn, read all the same.
     */
    private static void type3(Doc d) throws IOException {
        String line = "Every word of this page is drawn by little streams", red = "Rouge";
        PDPage page = new PDPage(A4);
        d.pdf.addPage(page);
        COSDictionary fonts = new COSDictionary();
        String[] subsets = { "Every wodfthispag", "nbltrm" };
        for (int k = 0; k < subsets.length; k++) fonts.setItem("T" + k, type3Font(d, "AAAAA" + (char) ('A' + k) + "+FixtureDrawn", subsets[k], false));
        fonts.setItem("T2", type3Font(d, "AAAAAC+FixtureColours", red, true));
        StringBuilder c = new StringBuilder("BT 57 700 Td 0.2 0.2 0.2 rg\n");
        for (char ch : line.toCharArray()) {
            int k = subsets[0].indexOf(ch) >= 0 ? 0 : 1;
            c.append("/T").append(k).append(" 14 Tf <").append(String.format("%02X", subsets[k].indexOf(ch) + 1)).append("> Tj\n");
        }
        c.append("0 -40 Td /T2 14 Tf <");
        for (int i = 0; i < red.length(); i++) c.append(String.format("%02X", i + 1));
        c.append("> Tj ET");
        COSDictionary resources = new COSDictionary();
        resources.setItem(COSName.FONT, fonts);
        page.getCOSObject().setItem(COSName.RESOURCES, resources);
        page.getCOSObject().setItem(COSName.CONTENTS, stream(d, c.toString()));
        WORDS.put("text_type3", List.of(line, red));
    }

    /** A page with nothing on it but letters painted by drawings no outline can hold, in a stream that ends inside its text object: words, and no picture. */
    private static void drawnLine(Doc d) throws IOException {
        String line = "Painted letters are no picture", chars = "Paintedlrsocup";
        PDPage page = new PDPage(A4);
        d.pdf.addPage(page);
        COSDictionary fonts = new COSDictionary(), resources = new COSDictionary();
        fonts.setItem("T0", type3Font(d, "AAAAAD+FixturePainted", chars, true));
        StringBuilder c = new StringBuilder("BT 57 700 Td /T0 14 Tf\n");
        for (char ch : line.toCharArray()) c.append(ch == ' ' ? "5 0 Td\n" : String.format("<%02X> Tj 9 0 Td%n", chars.indexOf(ch) + 1));
        resources.setItem(COSName.FONT, fonts);
        page.getCOSObject().setItem(COSName.RESOURCES, resources);
        page.getCOSObject().setItem(COSName.CONTENTS, stream(d, c.toString()));
        WORDS.put("text_type3_alone", List.of(line));
    }

    /** A font that says its characters by its glyphs' names alone, {@code C65} at code 65 (a journal publisher's), with
     *  no {@code /ToUnicode}: the whole text read as nothing. */
    private static void numberedNames(Doc d) throws IOException {
        String line = "The names of these glyphs are their codes";
        String chars = line.chars().filter(c -> c != ' ').distinct().sorted().collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
        COSDictionary f = type3Font(d, "AAAAAA+FixtureNumbered", chars, false), procs = new COSDictionary(), enc = new COSDictionary();
        COSArray names = new COSArray(), widths = new COSArray();
        for (int i = 0; i < chars.length(); i++) {
            COSName name = COSName.getPDFName("C" + (int) chars.charAt(i));
            procs.setItem(name, f.getCOSDictionary(COSName.CHAR_PROCS).getItem("g" + (i + 1)));
            names.add(COSInteger.get(chars.charAt(i)));
            names.add(name);
        }
        for (int c = chars.charAt(0); c <= chars.charAt(chars.length() - 1); c++) widths.add(COSInteger.get(550));
        enc.setItem(COSName.DIFFERENCES, names);
        f.setItem(COSName.CHAR_PROCS, procs);
        f.setItem(COSName.ENCODING, enc);
        f.setInt(COSName.FIRST_CHAR, chars.charAt(0));
        f.setInt(COSName.LAST_CHAR, chars.charAt(chars.length() - 1));
        f.setItem(COSName.WIDTHS, widths);
        f.removeItem(COSName.TO_UNICODE);
        PDPage page = new PDPage(A4);
        d.pdf.addPage(page);
        COSDictionary fonts = new COSDictionary(), resources = new COSDictionary();
        fonts.setItem("F", f);
        resources.setItem(COSName.FONT, fonts);
        page.getCOSObject().setItem(COSName.RESOURCES, resources);
        StringBuilder c = new StringBuilder("BT /F 14 Tf 57 700 Td [");
        for (String w : line.split(" ")) c.append('(').append(w).append(") -400 ");
        page.getCOSObject().setItem(COSName.CONTENTS, stream(d, c.append("] TJ ET").toString()));
        WORDS.put("font_numbered_names", List.of(line));
    }

    /** What a renderer of the model gets wrong with every geometry right: a page no whole number of points tall, ruled
     *  finely (set on its rounded height it slid by 0.8 of a pixel); a grey photograph averaged down (Java's grey is
     *  linear: it came out lighter); a brown shadow under a soft mask, its Multiply said by the form within (baked, it
     *  lost the blend, and reduced, it glowed). */
    private static void fractional(Doc d) throws IOException {
        try (var cs = d.page(new PDRectangle(311.81f, 425.2f))) {
            for (int i = 0; i < 40; i++) { cs.addRect(20, 390 - i * 3, 270, 1); }
            cs.fill();
            BufferedImage grey = new BufferedImage(1200, 500, BufferedImage.TYPE_BYTE_GRAY);
            for (int y = 0; y < 500; y++) for (int x = 0; x < 1200; x++) grey.getRaster().setSample(x, y, 0, 40 + x / 12);
            cs.drawImage(JPEGFactory.createFromByteArray(d.pdf, jpeg(grey)), 20, 155, 270, 100);
            cs.setNonStrokingColor(new Color(225, 170, 120));
            cs.addRect(20, 20, 270, 120);
            cs.fill();
            PDExtendedGraphicsState ramp = mask(d, COSName.LUMINOSITY, null, null, m ->
                    m.shadingFill(shading(2, new float[] { 20, 0, 290, 0 }, new float[] { 1, 1, 1 }, new float[] { 0.4f, 0.4f, 0.4f }))),
                    multiply = new PDExtendedGraphicsState();
            multiply.setBlendMode(org.apache.pdfbox.pdmodel.graphics.blend.BlendMode.MULTIPLY);
            multiply.setNonStrokingAlphaConstant(0.6f);
            PDFormXObject outer = group(d, Color.WHITE, 0, 0, 0, 0);
            outer.getResources().getCOSObject().clear();
            try (var in = new PDFormContentStream(outer)) {
                in.setGraphicsStateParameters(multiply);
                in.drawForm(group(d, new Color(120, 50, 20), 30, 30, 250, 100));
            }
            cs.setGraphicsStateParameters(ramp);
            cs.drawForm(outer);
        }
    }

    private static COSStream stream(Doc d, String content) throws IOException {
        COSStream s = d.pdf.getDocument().createCOSStream();
        try (var out = s.createOutputStream()) { out.write(content.getBytes(java.nio.charset.StandardCharsets.US_ASCII)); }
        return s;
    }

    /** A Type 3 font of boxes, codes from 1: y down in its glyphs, turned over by its matrix. */
    private static COSDictionary type3Font(Doc d, String name, String chars, boolean coloured) throws IOException {
        COSDictionary f = new COSDictionary(), procs = new COSDictionary(), enc = new COSDictionary(), desc = new COSDictionary();
        COSArray widths = new COSArray(), names = new COSArray();
        StringBuilder map = new StringBuilder("/CIDInit /ProcSet findresource begin 12 dict begin begincmap /CMapName /X def /CMapType 2 def\n"
                + "1 begincodespacerange <00> <FF> endcodespacerange\n").append(chars.length()).append(" beginbfchar\n");
        names.add(COSInteger.get(1));
        for (int i = 0; i < chars.length(); i++) {
            char ch = chars.charAt(i);
            int top = -(500 + ch * 37 % 250), right = 420 + ch * 13 % 60;
            String box = ch == ' ' ? "" : "60 0 m 60 " + top + " l " + right + " " + top + " l " + right + " 0 l h 160 -100 m 260 -100 l 260 -300 l 160 -300 l h f";
            procs.setItem("g" + (i + 1), stream(d, coloured ? "550 0 d0 0.8 0.1 0.1 rg " + box : "550 0 0 " + top + " 550 0 d1 " + box));
            names.add(COSName.getPDFName("g" + (i + 1)));
            widths.add(COSInteger.get(550));
            map.append(String.format("<%02X> <%04X>%n", i + 1, (int) ch));
        }
        map.append("endbfchar endcmap CMapName currentdict /CMap defineresource pop end end");
        enc.setItem(COSName.TYPE, COSName.ENCODING);
        enc.setItem(COSName.DIFFERENCES, names);
        desc.setItem(COSName.TYPE, COSName.FONT_DESC);
        desc.setName(COSName.FONT_NAME, name);
        desc.setInt(COSName.FLAGS, 4);
        desc.setInt(COSName.FONT_WEIGHT, 400);
        f.setItem(COSName.TYPE, COSName.FONT);
        f.setItem(COSName.SUBTYPE, COSName.TYPE3);
        f.setItem(COSName.FONT_MATRIX, floats(0.001f, 0, 0, -0.001f, 0, 0));
        f.setItem(COSName.FONT_BBOX, floats(0, 0, 550, -760));
        f.setItem(COSName.CHAR_PROCS, procs);
        f.setItem(COSName.ENCODING, enc);
        f.setItem(COSName.FONT_DESC, desc);
        f.setInt(COSName.FIRST_CHAR, 1);
        f.setInt(COSName.LAST_CHAR, chars.length());
        f.setItem(COSName.WIDTHS, widths);
        f.setItem(COSName.TO_UNICODE, stream(d, map.toString()));
        return f;
    }

    /** Korean parts its words, Chinese and Japanese do not, and the Latin words they quote are parted as anywhere: a line
     *  of any of them once read as one word, and a paragraph's lines with none between them. */
    private static void cjkWords(Doc d, PDPageContentStream cs) throws IOException {
        String korean = "한국어 문장은 띄어쓰기가 있다", quoted = "漢字 and two words", one = "改行しても余計な空白が", two = "入らないことを確かめる";
        PDFont f = boxes(d.pdf, korean + quoted + one + two, 1.0);
        text(cs, f, 14, 20 * MM, H - 45 * MM, korean);
        text(cs, f, 14, 20 * MM, H - 70 * MM, quoted);
        text(cs, f, 14, 20 * MM, H - 95 * MM, one);
        text(cs, f, 14, 20 * MM, H - 95 * MM - 18, two);
        WORDS.put("text_cjk_words", List.of(korean, "漢字and two words", one + two));
    }

    /** A page its producer turned ({@code /Rotate 270}, the lines written up the sheet), its words in runs of several
     *  colours: banded on the sheet's y, each line fell into pieces and the pieces into other lines. */
    private static void turned(Doc d) throws IOException {
        String[] lines = { "Les visiteurs entrent par la grande porte du jardin,", "puis ils suivent les flèches jusqu'à la salle haute",
                           "où les œuvres sont signées, datées et numérotées.", "Aucun mot ne se coupe en chemin, aucun ne se colle." };
        try (var cs = d.page(A4)) {
            d.pdf.getPage(0).setRotation(270);
            cs.transform(new Matrix(0, -1, 1, 0, 0, H));
            for (int i = 0; i < lines.length; i++) {
                float x = 60, y = 480 - i * 16;
                for (int k = 0; k < lines[i].length(); k += 3) {
                    String part = lines[i].substring(k, Math.min(lines[i].length(), k + 3));
                    cs.setNonStrokingColor(new Color(k % 2 * 120, 40, 40));
                    text(cs, d.sans(), 12, x, y, part);
                    x += d.sans().getStringWidth(part) / 1000 * 12;
                }
            }
        }
        WORDS.put("doc_turned", List.of(String.join(" ", lines)));
    }
}
