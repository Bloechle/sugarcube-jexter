/*
 * TexMath — a formula's LaTeX as MathML, and the symbols it draws.
 */
package sugarcube.jexter.assist;

import java.util.*;

/**
 * A formula's LaTeX turned into presentation MathML — the subset a model writes for a page's displayed formulas:
 * letters, numbers, operators and relations, Greek, scripts and limits, fractions, roots, the maths alphabets
 * ({@code \mathbb}, {@code \mathcal}…), text, accents, sized and {@code \left…\right} delimiters, and the matrix and
 * alignment environments. Anything else is REFUSED (an {@link IllegalArgumentException} naming it), never
 * guessed: a formula it cannot write keeps the page's own words.
 *
 * <p>The MathML keeps its source as an {@code application/x-tex} annotation, so one field carries both. Beside it
 * comes what the formula DRAWS — the characters of its tokens, its drawn decorations (a bar, a radical, a fence)
 * left out — which a caller checks against the glyphs of the page ({@link FormulaPass}).
 */
public final class TexMath {

    /** A formula: its {@code <math>} element, the characters its tokens draw, and those its decorations draw
     *  (fences, radicals, accents: sized or built by the page's fonts their own way, so checked one way only). */
    public record Formula(String mathml, String symbols, String decorations) {}

    /** {@code tex} as a displayed formula; refused (IllegalArgumentException) when it uses what this subset does not know. */
    public static Formula block(String tex) {
        TexMath m = new TexMath(tex);
        String body = m.table(null);
        if (m.at < m.toks.size()) throw new IllegalArgumentException("unbalanced: " + m.toks.get(m.at));
        return new Formula("<math xmlns=\"http://www.w3.org/1998/Math/MathML\" display=\"block\"><semantics>" + body
                + "<annotation encoding=\"application/x-tex\">" + esc(tex.strip()) + "</annotation></semantics></math>", m.drawn.toString(), m.decor.toString());
    }

    /** The LaTeX a {@code <math>} element carries in its annotation, or "" when it has none. */
    public static String tex(String mathml) {
        int a = mathml.indexOf("encoding=\"application/x-tex\">");
        if (a < 0) return "";
        int from = a + "encoding=\"application/x-tex\">".length(), to = mathml.indexOf("</annotation>", from);
        return to < 0 ? "" : unesc(mathml.substring(from, to));
    }

    // ── tokens ───────────────────────────────────────────────────────────────────────────────────────────

    private final List<String> toks = new ArrayList<>();   // \cmd, \x, a char, a number, " " (a space, kept for \text)
    private final String src;
    private int at;
    private String variant;                                // the maths alphabet in force (\mathbb{…}), null when none
    private final StringBuilder drawn = new StringBuilder(), decor = new StringBuilder();

    private TexMath(String tex) {
        src = tex == null ? "" : tex;
        for (int i = 0; i < src.length(); ) {
            char c = src.charAt(i);
            if (c == '\\' && i + 1 < src.length()) {
                int j = i + 1;
                if (Character.isLetter(src.charAt(j))) { while (j < src.length() && Character.isLetter(src.charAt(j))) j++; }
                else j++;
                toks.add(src.substring(i, j));
                i = j;
            } else if (Character.isDigit(c)) {
                int j = i;
                while (j < src.length() && (Character.isDigit(src.charAt(j)) || src.charAt(j) == '.' && j + 1 < src.length() && Character.isDigit(src.charAt(j + 1)))) j++;
                toks.add(src.substring(i, j));
                i = j;
            } else if (Character.isWhitespace(c)) {
                if (toks.isEmpty() || !toks.getLast().equals(" ")) toks.add(" ");
                i++;
            } else {
                int cp = src.codePointAt(i);
                toks.add(new String(Character.toChars(cp)));
                i += Character.charCount(cp);
            }
        }
    }

    private String peek() { skip(); return at < toks.size() ? toks.get(at) : null; }
    private String next() { skip(); if (at >= toks.size()) throw new IllegalArgumentException("ends too early"); return toks.get(at++); }
    private void skip() { while (at < toks.size() && toks.get(at).equals(" ")) at++; }
    private void expect(String t) { String n = next(); if (!n.equals(t)) throw new IllegalArgumentException("expected " + t + ", found " + n); }

    // ── the grammar: a table of rows of cells of atoms ───────────────────────────────────────────────────

    /** Rows split by {@code \\}, cells by {@code &}, up to {@code \end{env}} (or the end when env is null): one
     *  cell is a plain {@code <mrow>}, more a {@code <mtable>}. */
    private String table(String env) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        while (true) {
            row.add(row(env));
            String t = peek();
            if (t == null || t.equals("\\end")) break;
            if (t.equals("&")) { next(); continue; }
            if (t.equals("\\\\")) {
                next();
                if ("[".equals(peek())) while (!"]".equals(next())) { }   // \\[2pt]: a row's extra space, not drawn
                rows.add(row);
                row = new ArrayList<>();
                continue;
            }
            break;
        }
        rows.add(row);
        if (env != null) { expect("\\end"); expect("{"); String e = word(); if (!e.equals(env)) throw new IllegalArgumentException("\\end{" + e + "} closes " + env); }
        rows.removeIf(r -> r.size() == 1 && r.get(0).equals("<mrow></mrow>"));
        if (rows.isEmpty()) return "<mrow></mrow>";
        if (rows.size() == 1 && rows.get(0).size() == 1) return rows.get(0).get(0);
        StringBuilder b = new StringBuilder("<mtable>");
        for (List<String> r : rows) {
            b.append("<mtr>");
            for (String c : r) b.append("<mtd>").append(c).append("</mtd>");
            b.append("</mtr>");
        }
        return b.append("</mtable>").toString();
    }

    /** A run of atoms up to a closing brace, a cell or row break, {@code \right}, {@code \end} or the end. */
    private String row(String env) {
        StringBuilder b = new StringBuilder("<mrow>");
        while (true) {
            String t = peek();
            if (t == null || t.equals("}") || t.equals("&") || t.equals("\\\\") || t.equals("\\right") || t.equals("\\end") || t.equals("\\middle")) break;
            b.append(scripted());
        }
        return b.append("</mrow>").toString();
    }

    /** An atom with its scripts: {@code x_i^2}, a prime, and limits under and over a big operator. */
    private String scripted() {
        String[] base = atom();
        String sub = null, sup = null;
        while (true) {
            String t = peek();
            if ("_".equals(t) && sub == null) { next(); sub = argument(); }
            else if ("^".equals(t) && sup == null) { next(); sup = argument(); }
            else if ("'".equals(t) && sup == null) { StringBuilder p = new StringBuilder(); while ("'".equals(peek())) { next(); p.append('′'); } sup = mo(p.toString()); }
            else break;
        }
        boolean limits = base[1] != null;
        if (sub != null && sup != null) return limits ? "<munderover>" + base[0] + sub + sup + "</munderover>" : "<msubsup>" + base[0] + sub + sup + "</msubsup>";
        if (sub != null) return limits ? "<munder>" + base[0] + sub + "</munder>" : "<msub>" + base[0] + sub + "</msub>";
        if (sup != null) return limits ? "<mover>" + base[0] + sup + "</mover>" : "<msup>" + base[0] + sup + "</msup>";
        return base[0];
    }

    /** A script or an argument: a braced group, or one atom. */
    private String argument() {
        if ("{".equals(peek())) { next(); String r = row(null); expect("}"); return r; }
        return atom()[0];
    }

    /** One atom; {@code [1]} non-null when it takes limits (a big operator, lim, max…). */
    private String[] atom() {
        String t = next();
        if (t.equals("{")) { String r = row(null); expect("}"); return new String[] { r, null }; }
        if (t.length() > 1 && Character.isDigit(t.charAt(0)) || t.length() == 1 && Character.isDigit(t.charAt(0))) return new String[] { mn(t), null };
        if (!t.startsWith("\\")) {
            int cp = t.codePointAt(0);
            if (Character.isLetter(cp)) return new String[] { mi(t), null };
            if (t.equals("-")) return new String[] { mo("−"), null };
            if (t.equals("~")) return new String[] { "<mspace width=\"0.28em\"/>", null };
            if ("+=<>,;:!()[]|/*.?".contains(t) || Character.getType(cp) == Character.MATH_SYMBOL || cp > 0x7F) return new String[] { mo(t), null };
            throw new IllegalArgumentException("unexpected " + t);
        }
        String name = t.substring(1);
        if (GREEK.containsKey(name)) return new String[] { mi(GREEK.get(name)), null };
        if (ORD.containsKey(name)) return new String[] { mi(ORD.get(name)), null };
        if (OP.containsKey(name)) return new String[] { mo(OP.get(name)), null };
        if (BIG.containsKey(name)) return new String[] { mo(BIG.get(name)), name.contains("int") ? null : "limits" };
        if (FN.contains(name)) return new String[] { "<mi mathvariant=\"normal\">" + drawnText(name) + "</mi>", LIMITS.contains(name) ? "limits" : null };
        if (SPACE.containsKey(name)) return new String[] { SPACE.get(name).isEmpty() ? "" : "<mspace width=\"" + SPACE.get(name) + "\"/>", null };
        if (ALPHABET.containsKey(name)) {
            String was = variant;
            variant = ALPHABET.get(name);
            String r = argument();
            variant = was;
            return new String[] { r, null };
        }
        if (ACCENT.containsKey(name)) {
            String[] a = ACCENT.get(name);
            String r = argument();
            decor.append(a[1]);
            return new String[] { "<" + a[0] + " accent" + (a[0].equals("munder") ? "under" : "") + "=\"true\">" + r + "<mo>" + a[1] + "</mo></" + a[0] + ">", null };
        }
        switch (name) {
            case "frac", "dfrac", "tfrac", "cfrac": return new String[] { "<mfrac>" + argument() + argument() + "</mfrac>", null };
            case "binom", "dbinom", "tbinom": return new String[] { "<mrow><mo>(</mo><mfrac linethickness=\"0\">" + argument() + argument() + "</mfrac><mo>)</mo></mrow>", null };
            case "sqrt": {
                String index = "[".equals(peek()) ? optional() : null;
                String r = argument();
                decor.append('√');
                return new String[] { index == null ? "<msqrt>" + r + "</msqrt>" : "<mroot>" + r + index + "</mroot>", null };
            }
            case "text", "textrm", "textit", "textbf", "mbox", "textnormal", "textsf", "texttt": return new String[] { "<mtext>" + drawnText(group()) + "</mtext>", null };
            case "operatorname": return new String[] { "<mi mathvariant=\"normal\">" + drawnText(group().strip()) + "</mi>", null };
            case "left", "bigl", "Bigl", "biggl", "Biggl", "bigr", "Bigr", "biggr", "Biggr", "bigm", "Bigm", "big", "Big", "bigg", "Bigg": {
                String open = delimiter();
                if (!name.equals("left")) return new String[] { "<mo>" + open + "</mo>", null };
                StringBuilder b = new StringBuilder("<mrow>").append(open.isEmpty() ? "" : "<mo fence=\"true\">" + open + "</mo>");
                while (true) {
                    b.append(row(null));
                    String n = next();
                    if (n.equals("\\middle")) { b.append("<mo>").append(delimiter()).append("</mo>"); continue; }
                    if (!n.equals("\\right")) throw new IllegalArgumentException("\\left without \\right");
                    String close = delimiter();
                    return new String[] { b.append(close.isEmpty() ? "" : "<mo fence=\"true\">" + close + "</mo>").append("</mrow>").toString(), null };
                }
            }
            case "not": {
                String n = next();
                String base = n.startsWith("\\") ? OP.get(n.substring(1)) : n;
                if (base == null) throw new IllegalArgumentException("\\not" + n);
                String negated = NOT.getOrDefault(base, base + "̸");
                return new String[] { mo(negated), null };
            }
            case "begin": {
                expect("{");
                String env = word();
                if (env.equals("array") || env.startsWith("alignat") || env.startsWith("alignedat")) group();   // column spec, column count
                String[] fence = ENV.get(env.replace("*", ""));
                if (fence == null) throw new IllegalArgumentException("\\begin{" + env + "}");
                decor.append(fence[0]).append(fence[1]);
                String body = table(env);
                return new String[] { "<mrow>" + (fence[0].isEmpty() ? "" : "<mo fence=\"true\">" + fence[0] + "</mo>") + body
                        + (fence[1].isEmpty() ? "" : "<mo fence=\"true\">" + fence[1] + "</mo>") + "</mrow>", null };
            }
            case "overset", "stackrel": { String over = argument(); return new String[] { "<mover>" + argument() + over + "</mover>", null }; }
            case "underset": { String under = argument(); return new String[] { "<munder>" + argument() + under + "</munder>", null }; }
            case "displaystyle", "textstyle", "scriptstyle", "limits", "nolimits", "nonumber", "notag": return new String[] { "", null };
            case "label": group(); return new String[] { "", null };
            case "tag": return new String[] { "<mspace width=\"1em\"/><mtext>(" + drawnText(group()) + ")</mtext>", null };
            default: throw new IllegalArgumentException(t);
        }
    }

    /** {@code [ … ]}: an optional argument, as a row. */
    private String optional() {
        expect("[");
        StringBuilder b = new StringBuilder("<mrow>");
        while (!"]".equals(peek())) { if (peek() == null) throw new IllegalArgumentException("[ without ]"); b.append(scripted()); }
        next();
        return b.append("</mrow>").toString();
    }

    /** A braced group's raw source (spaces kept), for text. */
    private String group() {
        expect("{");
        StringBuilder b = new StringBuilder();
        int depth = 1;
        while (true) {
            if (at >= toks.size()) throw new IllegalArgumentException("{ without }");
            String t = toks.get(at++);
            if (t.equals("{")) depth++;
            if (t.equals("}") && --depth == 0) return b.toString();
            b.append(t.equals("\\ ") || t.equals("\\,") ? " " : t.startsWith("\\") && t.length() == 2 ? t.substring(1) : t);
        }
    }

    /** An environment's name: letters and a star. */
    private String word() {
        StringBuilder b = new StringBuilder();
        while (!"}".equals(peek())) b.append(next());
        next();
        return b.toString();
    }

    /** A delimiter after {@code \left}, {@code \right} or a size: drawn, not checked; "." is none. */
    private String delimiter() {
        String t = next();
        if (t.equals(".")) return "";
        String d = t.startsWith("\\") ? DELIM.get(t.substring(1)) : "()[]|/".contains(t) ? t : t.equals("<") ? "⟨" : t.equals(">") ? "⟩" : null;
        if (d == null) throw new IllegalArgumentException("delimiter " + t);
        decor.append(d);
        return esc(d);
    }

    private String mi(String s) {
        drawn.append(s);
        return variant == null ? "<mi>" + esc(s) + "</mi>" : "<mi mathvariant=\"" + variant + "\">" + esc(s) + "</mi>";
    }

    private String mn(String s) { drawn.append(s); return "<mn>" + s + "</mn>"; }

    private String mo(String s) { drawn.append(s); return "<mo>" + esc(s) + "</mo>"; }

    private String drawnText(String s) { drawn.append(s.replace(" ", "")); return esc(s); }

    static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }

    static String unesc(String s) { return s.replace("&quot;", "\"").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&"); }

    // ── the vocabulary ───────────────────────────────────────────────────────────────────────────────────

    private static final Map<String, String> GREEK = new HashMap<>(), ORD = new HashMap<>(), OP = new HashMap<>(),
            BIG = new HashMap<>(), SPACE = new HashMap<>(), ALPHABET = new HashMap<>(), DELIM = new HashMap<>(), NOT = new HashMap<>();
    private static final Map<String, String[]> ACCENT = new HashMap<>(), ENV = new HashMap<>();
    private static final Set<String> FN = new HashSet<>(), LIMITS = Set.of("lim", "liminf", "limsup", "max", "min", "sup", "inf", "det", "gcd", "Pr");

    private static void put(Map<String, String> m, String pairs) {
        String[] p = pairs.trim().split("\\s+");
        for (int i = 0; i + 1 < p.length; i += 2) m.put(p[i], p[i + 1]);
    }

    static {
        put(GREEK, "alpha α beta β gamma γ delta δ epsilon ϵ varepsilon ε zeta ζ eta η theta θ vartheta ϑ iota ι kappa κ "
                + "lambda λ mu μ nu ν xi ξ pi π varpi ϖ rho ρ varrho ϱ sigma σ varsigma ς tau τ upsilon υ phi ϕ varphi φ "
                + "chi χ psi ψ omega ω Gamma Γ Delta Δ Theta Θ Lambda Λ Xi Ξ Pi Π Sigma Σ Upsilon Υ Phi Φ Psi Ψ Omega Ω");
        put(ORD, "infty ∞ emptyset ∅ varnothing ∅ partial ∂ nabla ∇ ell ℓ hbar ℏ aleph ℵ Re ℜ Im ℑ wp ℘ top ⊤ bot ⊥ "
                + "angle ∠ triangle △ prime ′ imath ı jmath ȷ");
        put(OP, "le ≤ leq ≤ ge ≥ geq ≥ neq ≠ ne ≠ lt < gt > ll ≪ gg ≫ subset ⊂ subseteq ⊆ subsetneq ⊊ supset ⊃ supseteq ⊇ "
                + "in ∈ notin ∉ ni ∋ sim ∼ simeq ≃ cong ≅ approx ≈ equiv ≡ propto ∝ asymp ≍ prec ≺ succ ≻ preceq ⪯ succeq ⪰ "
                + "perp ⊥ parallel ∥ mid ∣ nmid ∤ vdash ⊢ dashv ⊣ models ⊨ "
                + "to → rightarrow → leftarrow ← gets ← leftrightarrow ↔ Rightarrow ⇒ Leftarrow ⇐ Leftrightarrow ⇔ "
                + "implies ⟹ impliedby ⟸ iff ⟺ mapsto ↦ longmapsto ⟼ longrightarrow ⟶ longleftarrow ⟵ hookrightarrow ↪ "
                + "hookleftarrow ↩ uparrow ↑ downarrow ↓ nearrow ↗ searrow ↘ rightharpoonup ⇀ "
                + "cup ∪ cap ∩ setminus ∖ times × div ÷ cdot · circ ∘ bullet ∙ ast ∗ star ⋆ pm ± mp ∓ oplus ⊕ ominus ⊖ "
                + "otimes ⊗ odot ⊙ wedge ∧ land ∧ vee ∨ lor ∨ neg ¬ lnot ¬ sqcup ⊔ sqcap ⊓ uplus ⊎ wr ≀ "
                + "forall ∀ exists ∃ nexists ∄ ldots … dots … cdots ⋯ vdots ⋮ ddots ⋱ colon : "
                + "vert | Vert ‖ lbrace { rbrace } langle ⟨ rangle ⟩ lfloor ⌊ rfloor ⌋ lceil ⌈ rceil ⌉ backslash \\ "
                + "{ { } } | ‖ # # % % _ _ & &");
        put(BIG, "sum ∑ prod ∏ coprod ∐ int ∫ iint ∬ iiint ∭ oint ∮ bigcup ⋃ bigcap ⋂ bigoplus ⨁ bigotimes ⨂ "
                + "bigodot ⨀ bigsqcup ⨆ bigvee ⋁ bigwedge ⋀ biguplus ⨄");
        FN.addAll(List.of("sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh",
                "coth", "log", "ln", "lg", "exp", "det", "dim", "ker", "deg", "arg", "gcd", "hom", "lim", "liminf", "limsup",
                "sup", "inf", "max", "min", "Pr", "id"));
        put(SPACE, ", 0.17em : 0.22em ; 0.28em quad 1em qquad 2em enspace 0.5em thinspace 0.17em");
        SPACE.put(" ", "0.28em");
        SPACE.put("!", "");
        put(ALPHABET, "mathrm normal mathup normal mathbf bold mathit italic mathbb double-struck mathcal script mathscr script "
                + "mathfrak fraktur mathsf sans-serif mathtt monospace boldsymbol bold-italic bm bold-italic");
        ACCENT.put("bar", new String[] { "mover", "¯" });
        ACCENT.put("overline", new String[] { "mover", "¯" });
        ACCENT.put("hat", new String[] { "mover", "^" });
        ACCENT.put("widehat", new String[] { "mover", "^" });
        ACCENT.put("tilde", new String[] { "mover", "~" });
        ACCENT.put("widetilde", new String[] { "mover", "~" });
        ACCENT.put("vec", new String[] { "mover", "→" });
        ACCENT.put("overrightarrow", new String[] { "mover", "→" });
        ACCENT.put("dot", new String[] { "mover", "˙" });
        ACCENT.put("ddot", new String[] { "mover", "¨" });
        ACCENT.put("check", new String[] { "mover", "ˇ" });
        ACCENT.put("breve", new String[] { "mover", "˘" });
        ACCENT.put("acute", new String[] { "mover", "´" });
        ACCENT.put("grave", new String[] { "mover", "`" });
        ACCENT.put("underline", new String[] { "munder", "_" });
        put(DELIM, "{ { } } lbrace { rbrace } langle ⟨ rangle ⟩ lfloor ⌊ rfloor ⌋ lceil ⌈ rceil ⌉ vert | Vert ‖ | ‖ "
                + "lvert | rvert | lVert ‖ rVert ‖ backslash \\ uparrow ↑ downarrow ↓");
        put(NOT, "= ≠ ∈ ∉ ⊂ ⊄ ⊃ ⊅ ⊆ ⊈ ⊇ ⊉ ≡ ≢ ∼ ≁ ≤ ≰ ≥ ≱ ∣ ∤ ∃ ∄");
        for (String e : List.of("matrix", "smallmatrix", "aligned", "align", "gathered", "gather", "split", "array", "eqnarray", "alignat", "alignedat"))
            ENV.put(e, new String[] { "", "" });
        ENV.put("pmatrix", new String[] { "(", ")" });
        ENV.put("bmatrix", new String[] { "[", "]" });
        ENV.put("Bmatrix", new String[] { "{", "}" });
        ENV.put("vmatrix", new String[] { "|", "|" });
        ENV.put("Vmatrix", new String[] { "‖", "‖" });
        ENV.put("cases", new String[] { "{", "" });
    }
}
