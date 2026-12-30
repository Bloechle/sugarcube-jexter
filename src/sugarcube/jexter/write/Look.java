package sugarcube.jexter.write;

import org.apache.fontbox.ttf.TTFParser;
import org.apache.fontbox.ttf.TTFSubsetter;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.io.RandomAccessReadBuffer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * How the reflowable book looks: one stylesheet over one markup, four looks scoped by {@code data-jx-look} on the
 * root element — {@code original} (the book's measured {@link BookIdentity}), {@code book} (a novel's page),
 * {@code clean} (a screen's) and {@code editorial} (a magazine's). The sheet is {@code look/look.css}, the ONE
 * source; a book's own {@code :root} block (its identity) and the {@code @font-face} rules of the fonts it
 * embeds come before it. Every look leaves the text's size, the measure, the margins and the paper to the
 * reading system.
 *
 * <p>The fonts are vendored under {@code look/fonts/} (SIL Open Font License 1.1, the licence beside each):
 * Literata and Inter in four styles, JetBrains Mono regular. A book embeds only the family its look reads in,
 * only the styles its text uses, each SUBSET to the characters of the book (and basic Latin) — the layout tables
 * are left out, since they name glyphs the subset renumbers, and their pair kerning rides in a {@code kern} table.
 */
public enum Look {
    ORIGINAL, BOOK, CLEAN, EDITORIAL;

    /** @return the look's name, as the option and the {@code data-jx-look} attribute write it */
    public String id() { return name().toLowerCase(Locale.ROOT); }

    /**
     * The look a caller names; blank is {@code original}.
     *
     * @param name the option's value
     * @return the look
     * @throws IllegalArgumentException on a name no look has
     */
    public static Look of(String name) {
        if (name == null || name.isBlank()) return ORIGINAL;
        for (Look l : values()) if (l.id().equals(name.strip().toLowerCase(Locale.ROOT))) return l;
        throw new IllegalArgumentException("unknown look \"" + name + "\" (expected original, book, clean or editorial)");
    }

    private static final String DIR = "/sugarcube/jexter/write/look/";
    private static final String SHEET = text(DIR + "look.css");

    /** The root element's attributes the sheet keys on: the look, and the book's paragraph model and alignment.
     *
     * @param id the book's identity
     * @return {@code data-jx-look="…" data-par="…" data-align="…"}, led by a space
     */
    public String attributes(BookIdentity id) {
        return " data-jx-look=\"" + id() + "\" data-par=\"" + (id.indent() ? "indent" : "space") + "\" data-align=\"" + (id.justify() ? "justify" : "start") + "\"";
    }

    /**
     * The book's stylesheet: its identity as custom properties, the {@code @font-face} of what it embeds, the sheet.
     *
     * @param id    the book's identity
     * @param fonts the fonts it embeds, under {@code fonts/} beside the sheet (none for a standalone page)
     * @return the CSS
     */
    public static String css(BookIdentity id, List<Font> fonts) {
        StringBuilder b = new StringBuilder(sugarcube.jexter.core.JxOrigin.CSS).append(":root{--jx-stack:var(--jx-").append(switch (id.face()) {
            case SERIF -> "serif"; case SANS -> "sans"; case MONO -> "mono"; })
          .append(");--jx-scale:").append(String.format(Locale.ROOT, "%.2f", id.scale()));
        if (id.hasAccent()) b.append(";--jx-accent:").append(id.accent());
        b.append(";--jx-head-align:").append(id.headCentred() ? "center" : "start").append("}\n");
        for (Font f : fonts)
            b.append("@font-face{font-family:\"").append(f.family).append("\";font-style:").append(f.italic ? "italic" : "normal")
             .append(";font-weight:").append(f.bold ? 700 : 400).append(";src:url(\"").append(f.href()).append("\") format(\"truetype\")}\n");
        return b.append(SHEET).toString();
    }

    /** A vendored face: its family as the stacks name it, its file, its style. */
    public enum Font {
        LITERATA("Literata", "Literata-Regular", false, false), LITERATA_ITALIC("Literata", "Literata-Italic", false, true),
        LITERATA_BOLD("Literata", "Literata-Bold", true, false), LITERATA_BOLD_ITALIC("Literata", "Literata-BoldItalic", true, true),
        INTER("Inter", "Inter-Regular", false, false), INTER_ITALIC("Inter", "Inter-Italic", false, true),
        INTER_BOLD("Inter", "Inter-Bold", true, false), INTER_BOLD_ITALIC("Inter", "Inter-BoldItalic", true, true),
        MONO("JetBrains Mono", "JetBrainsMono-Regular", false, false);

        final String family, file;
        final boolean bold, italic;
        Font(String family, String file, boolean bold, boolean italic) { this.family = family; this.file = file; this.bold = bold; this.italic = italic; }

        /** @return where the book carries it, beside its stylesheet */
        public String href() { return "fonts/" + file + ".ttf"; }

        /** The face cut down to {@code chars}: the outlines, metrics, hinting and names, no layout tables — its pair
         *  kerning carried over as a {@code kern} table ({@link KernTable}).
         *
         * @param chars the code points to keep
         * @return the subset font program
         */
        public byte[] subset(Set<Integer> chars) {
            try (InputStream in = Look.class.getResourceAsStream(DIR + "fonts/" + file + ".ttf")) {
                if (in == null) throw new IllegalStateException("the font " + file + " is not on the class path");
                try (TrueTypeFont ttf = new TTFParser().parse(new RandomAccessReadBuffer(in))) {
                    TTFSubsetter s = new TTFSubsetter(ttf, KEEP);
                    s.addAll(chars);
                    ByteArrayOutputStream cut = new ByteArrayOutputStream();
                    s.writeToStream(cut);
                    byte[] font = cut.toByteArray();                 // two tables PDFBox cuts short, taken whole: the names (the licence
                    for (String t : List.of("name", "OS/2"))         // is two of them) and OS/2 (its version's last fields)
                        font = KernTable.with(font, t, ttf.getTableBytes(ttf.getTableMap().get(t)));
                    var gpos = ttf.getTableMap().get("GPOS");
                    var pairs = KernTable.pairs(gpos == null ? null : ttf.getTableBytes(gpos), s.getGIDMap());
                    return pairs.isEmpty() ? font : KernTable.with(font, "kern", KernTable.table(pairs));
                }
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }

        /** GSUB, GPOS and GDEF name glyphs by the ids a subset renumbers: kept, they would substitute the wrong ones. */
        private static final List<String> KEEP = List.of("head", "hhea", "maxp", "loca", "glyf", "hmtx", "cmap", "OS/2", "post", "name", "cvt ", "fpgm", "prep", "gasp");
    }

    /**
     * The faces a book in this look embeds: the family it reads in — for {@code original} the one of the book's
     * class (Literata, Inter, or JetBrains Mono alone), Literata for {@code book}, Inter for {@code clean},
     * Literata and Inter Bold (its headings) for {@code editorial} — in the regular style and the styles its text
     * uses: italic for emphasis (and the captions a book sets in italic, the quotes an editorial page does), bold
     * for strength, headings and header cells, both where one mark holds the other.
     *
     * @param id   the book's identity
     * @param html the book's chapters
     * @return the faces, in a fixed order
     */
    public List<Font> fonts(BookIdentity id, String html) {
        boolean heads = HEADING.matcher(html).find(), strong = html.contains("<strong>") || html.contains("<th");
        boolean italic = html.contains("<em>") || this == BOOK && html.contains("caption") || this == EDITORIAL && html.contains("<blockquote");
        boolean both = NESTED.matcher(html).find();
        List<Font> out = new ArrayList<>();
        boolean serif = this == BOOK || this == EDITORIAL || this == ORIGINAL && id.face() == BookIdentity.Face.SERIF;
        if (this == ORIGINAL && id.face() == BookIdentity.Face.MONO) return List.of(Font.MONO);
        boolean bold = strong || heads && this != EDITORIAL;
        if (serif) family(out, Font.LITERATA, Font.LITERATA_ITALIC, Font.LITERATA_BOLD, Font.LITERATA_BOLD_ITALIC, italic, bold, both);
        else family(out, Font.INTER, Font.INTER_ITALIC, Font.INTER_BOLD, Font.INTER_BOLD_ITALIC, italic, bold, both);
        if (this == EDITORIAL && heads) out.add(Font.INTER_BOLD);
        return out;
    }

    private static final java.util.regex.Pattern HEADING = java.util.regex.Pattern.compile("<h[1-6][ >]"),
            NESTED = java.util.regex.Pattern.compile("<strong>[^<]*<em>|<em>[^<]*<strong>");

    private static void family(List<Font> out, Font regular, Font italic, Font bold, Font boldItalic, boolean i, boolean b, boolean bi) {
        out.add(regular);
        if (i) out.add(italic);
        if (b) out.add(bold);
        if (bi) out.add(boldItalic);
    }

    /** The characters a book's text holds, and basic Latin: what its fonts are cut down to.
     *
     * @param html the book's chapters
     * @return the code points
     */
    public static Set<Integer> chars(String html) {
        Set<Integer> out = new TreeSet<>();
        for (int c = 0x20; c < 0x7F; c++) out.add(c);
        String text = html.replaceAll("(?s)<[^>]*>", "");
        var ent = java.util.regex.Pattern.compile("&#(x?)([0-9a-fA-F]+);").matcher(text);
        while (ent.find()) out.add(Integer.parseInt(ent.group(2), ent.group(1).isEmpty() ? 10 : 16));
        text.codePoints().filter(c -> c >= 0xA0).forEach(out::add);
        return out;
    }

    private static String text(String resource) {
        try (InputStream in = Look.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException(resource + " is not on the class path");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
}
