package sugarcube.jexter.pdfimport;

import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDSimpleFont;
import org.apache.pdfbox.pdmodel.font.encoding.GlyphList;
import org.apache.pdfbox.pdmodel.font.encoding.StandardEncoding;

import java.util.HashMap;
import java.util.Map;

/**
 * The Unicode of a glyph the PDF leaves unmapped: no {@code /ToUnicode} entry, and a glyph name outside the
 * Adobe Glyph List PDFBox reads. TeX's math fonts (Computer Modern's cmmi, cmsy, cmex and the AMS msam,
 * msbm) name their glyphs their own way — {@code negationslash}, {@code uniondisplay},
 * {@code summationdisplay} — so a pdfLaTeX textbook lost every ≠, ⋃ and ∑ from its text (8 of 10 symbol
 * kinds on a page of GeoTopo, measured with the reflow bench). The names are TeX's, the Unicode the
 * character each glyph draws; a size variant ({@code parenleftbigg}) is its character, and a glyph that is
 * only a piece of one (a brace's tip, a radical's extension) stays unmapped: it reads as nothing.
 *
 * <p>{@code negationslash} is TeX's overlay: {@code \neq} is the slash painted over {@code =}. It maps to
 * U+0338 (combining long solidus overlay) and the read-out moves it after its base, where NFKC composes
 * ≠, ∉, ≢ ({@code OCDIndex}).
 */
final class GlyphNames {

    private GlyphNames() {}

    /** A glyph's Unicode: the PDF's own, else its TeX glyph name's, else {@code null}. */
    static String unicode(PDFont font, int code) throws java.io.IOException {
        String u = font.toUnicode(code);
        if (u != null || !(font instanceof PDSimpleFont simple) || simple.getEncoding() == null) return u;
        String name = simple.getEncoding().getName(code);
        String tex = name == null ? null : TEX.get(name);
        return tex != null || !numbered(simple) ? tex : GlyphList.getAdobeGlyphList().toUnicode(StandardEncoding.INSTANCE.getName(code));
    }

    /**
     * Whether a font names its glyphs by their codes: {@code C65} at 65, {@code C66} at 66 (a journal publisher's fonts:
     * a whole article read as nothing). The number says the character then, in the encoding a Type 1 font is born with.
     * Every such name must say its own code, and none under 32: a subset numbered by its glyphs starts at 1, and its
     * numbers say nothing.
     */
    private static boolean numbered(PDSimpleFont font) {
        return NUMBERED.computeIfAbsent(font, f -> {
            int n = 0;
            for (var e : ((PDSimpleFont) f).getEncoding().getCodeToNameMap().entrySet()) {
                String name = e.getValue();
                int digits = name.length();
                while (digits > 0 && Character.isDigit(name.charAt(digits - 1))) digits--;
                if (digits < 1 || digits > 2 || name.length() - digits < 1 || name.length() - digits > 3) continue;
                if (Integer.parseInt(name.substring(digits)) != e.getKey() || e.getKey() < 32) return false;
                n++;
            }
            return n >= 8;                                                         // a few may agree by chance
        });
    }
    private static final Map<PDFont, Boolean> NUMBERED = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static final Map<String, String> TEX = new HashMap<>();

    private static void put(String chars, String... names) { for (String n : names) TEX.put(n, chars); }

    /** A delimiter or an operator in its four sizes (cmex): {@code big}, {@code Big}, {@code bigg}, {@code Bigg}. */
    private static void sized(String chars, String base) { put(chars, base + "big", base + "Big", base + "bigg", base + "Bigg"); }

    /** A big operator in its two sizes (cmex): {@code text} and {@code display}. */
    private static void operator(String chars, String base) { put(chars, base + "text", base + "display"); }

    static {
        // cmex — delimiters in four sizes, big operators in two, wide accents in three
        sized("(", "parenleft"); sized(")", "parenright"); sized("[", "bracketleft"); sized("]", "bracketright");
        sized("{", "braceleft"); sized("}", "braceright"); sized("⌊", "floorleft"); sized("⌋", "floorright");
        sized("⌈", "ceilingleft"); sized("⌉", "ceilingright"); sized("⟨", "angbracketleft"); sized("⟩", "angbracketright");
        sized("/", "slash"); sized("\\", "backslash"); sized("√", "radical");
        operator("∑", "summation"); operator("∏", "product"); operator("∐", "coproduct"); operator("∫", "integral");
        operator("∮", "contintegral"); operator("⋃", "union"); operator("⋂", "intersection"); operator("⨄", "unionmulti");
        operator("⋀", "logicaland"); operator("⋁", "logicalor"); operator("⨀", "circledot"); operator("⨁", "circleplus");
        operator("⨂", "circlemultiply"); operator("⨆", "unionsq");
        put("ˆ", "hatwide", "hatwider", "hatwidest"); put("˜", "tildewide", "tildewider", "tildewidest");
        put("∣", "vextendsingle"); put("∥", "vextenddouble");
        // cmsy — operators, relations, arrows, symbols
        put("−", "minus"); put("·", "periodcentered"); put("×", "multiply"); put("∗", "asteriskmath"); put("÷", "divide");
        put("⋄", "diamondmath"); put("±", "plusminus"); put("∓", "minusplus"); put("⊕", "circleplus"); put("⊖", "circleminus");
        put("⊗", "circlemultiply"); put("⊘", "circledivide"); put("⊙", "circledot"); put("◯", "circlecopyrt");
        put("∘", "openbullet"); put("∙", "bullet"); put("≍", "equivasymptotic"); put("≡", "equivalence");
        put("⊆", "reflexsubset"); put("⊇", "reflexsuperset"); put("≤", "lessequal"); put("≥", "greaterequal");
        put("⪯", "precedesequal"); put("⪰", "followsequal"); put("∼", "similar"); put("≈", "approxequal");
        put("⊂", "propersubset"); put("⊃", "propersuperset"); put("≪", "lessmuch"); put("≫", "greatermuch");
        put("≺", "precedes"); put("≻", "follows"); put("←", "arrowleft"); put("→", "arrowright"); put("↑", "arrowup");
        put("↓", "arrowdown"); put("↔", "arrowboth"); put("↗", "arrownortheast"); put("↘", "arrowsoutheast");
        put("≃", "similarequal"); put("⇐", "arrowdblleft"); put("⇒", "arrowdblright"); put("⇑", "arrowdblup");
        put("⇓", "arrowdbldown"); put("⇔", "arrowdblboth"); put("↖", "arrownorthwest"); put("↙", "arrowsouthwest");
        put("∝", "proportional"); put("′", "prime"); put("∞", "infinity"); put("∈", "element"); put("∋", "owner");
        put("△", "triangle"); put("▽", "triangleinv"); put("̸", "negationslash"); put("∅", "emptyset");
        put("ℜ", "Rfractur"); put("ℑ", "Ifractur"); put("⊤", "latticetop"); put("⊥", "perpendicular"); put("ℵ", "aleph");
        put("∪", "union"); put("∩", "intersection"); put("⊎", "unionmulti"); put("∧", "logicaland"); put("∨", "logicalor");
        put("⊢", "turnstileleft"); put("⊣", "turnstileright"); put("⌊", "floorleft"); put("⌋", "floorright");
        put("⌈", "ceilingleft"); put("⌉", "ceilingright"); put("⟨", "angbracketleft"); put("⟩", "angbracketright");
        put("∣", "bar"); put("‖", "bardbl"); put("↕", "arrowbothv"); put("⇕", "arrowdblbothv"); put("≀", "wreathproduct");
        put("√", "radical"); put("∐", "coproduct"); put("∇", "nabla"); put("∫", "integral"); put("⊔", "unionsq");
        put("⊓", "intersectionsq"); put("⊑", "subsetsqequal"); put("⊒", "supersetsqequal"); put("♣", "club");
        put("♢", "diamond"); put("♡", "heart"); put("♠", "spade"); put("∀", "universal"); put("∃", "existential");
        put("¬", "logicalnot");
        // cmmi — the variant Greek letters and the symbols of the math italic
        put("ϵ", "epsilon"); put("ε", "epsilon1"); put("ϑ", "theta1"); put("ϖ", "pi1"); put("ϱ", "rho1"); put("ς", "sigma1");
        put("ϕ", "phi"); put("φ", "phi1"); put("ȷ", "dotlessj"); put("℘", "weierstrass"); put("ℓ", "lscript");
        put("⋆", "star"); put("▷", "triangleright"); put("◁", "triangleleft"); put("♭", "flat"); put("♮", "natural");
        put("♯", "sharp"); put("⌣", "slurbelow"); put("⌢", "slurabove"); put("↼", "harpoonleftup");
        put("↽", "harpoonleftdown"); put("⇀", "harpoonrightup"); put("⇁", "harpoonrightdown");
        // msam / msbm — the AMS symbols met in practice
        put("■", "squaresolid"); put("□", "square"); put("∡", "measuredangle"); put("⊊", "subsetnoteql");
        put("⊋", "supersetnoteql"); put("∄", "notexistential"); put("∖", "setminus"); put("≠", "notequal");
    }
}
