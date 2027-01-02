package sugarcube.jexter.core;

import java.util.regex.Pattern;

/**
 * The one definition of a list-item marker. Structure <i>detection</i> (the analysis layer: an item opens on
 * one, {@code ocd.analysis.Lists}) and marker <i>stripping</i> (a writer that draws its own bullet must not
 * repeat the page's) both derive from it, so the two can never drift.
 *
 * <p>A marker is the line's first token, followed by its text: a <b>bullet</b> — any one glyph that is a
 * dash, a symbol, an icon font's private-use glyph or a punctuation mark other than the sentence's own
 * ({@code • ◦ ▪ – ∗ ►}) — or an <b>enumerator</b>: one to three digits, one letter or a roman numeral, with a
 * closing {@code .} or {@code )} or between parentheses ({@code 1.}, {@code b)}, {@code (iv)}). Character
 * classes, not a list of glyphs: the marker's text is never a lexicon of the page's words. Whether a line that
 * opens on one IS an item is geometry, decided by the analysis.
 */
public final class ListMarker {

    private ListMarker() {}

    private static final Pattern ENUMERATOR = Pattern.compile(
            "\\(?(\\d{1,3}|\\p{L}|[ivxlcdm]{1,5}|[IVXLCDM]{1,5})[.)]|\\((\\d{1,3}|\\p{L}|[ivxlcdm]{1,5}|[IVXLCDM]{1,5})\\)|\\d{1,3}");
    private static final String SENTENCE = ".,:;!?'\"/\\&#%@_\u2032\u2033\u2034";   // punctuation a sentence or a formula carries (primes), never a bullet

    /** The marker {@code s} opens on, when content follows it; else {@code null}. */
    public static String lead(String s) {
        if (s == null) return null;
        String t = s.stripLeading();
        int end = 0;
        while (end < t.length() && !Character.isWhitespace(t.charAt(end))) end++;
        if (end == 0 || end == t.length() || t.substring(end).isBlank()) return null;
        String token = t.substring(0, end);
        return isBullet(token) || ENUMERATOR.matcher(token).matches() ? token : null;
    }

    /** {@code true} when {@code s}, stripped, is one bullet glyph and nothing else: a list's bullet set apart. */
    public static boolean isBulletAlone(String s) { return s != null && isBullet(s.strip()); }

    /** {@code true} when {@code s}, stripped, is a marker and nothing else: a bullet, or an enumerator with its closing sign. A bare number is none: it may
     *  be a line's, or a cell. */
    public static boolean isAlone(String s) {
        if (s == null) return false;
        String t = s.strip();
        return isBullet(t) || ENUMERATOR.matcher(t).matches() && !t.chars().allMatch(Character::isDigit);
    }

    private static boolean isBullet(String token) {
        if (token.codePointCount(0, token.length()) != 1) return false;
        int c = token.codePointAt(0);
        if (SENTENCE.indexOf(c) >= 0) return false;
        int type = Character.getType(c);
        return type == Character.OTHER_PUNCTUATION || type == Character.DASH_PUNCTUATION || type == Character.OTHER_SYMBOL
            || type == Character.PRIVATE_USE && !(c >= 0xF8E5 && c <= 0xF8FF)   // Adobe's pieces of brackets and braces, a formula's
            || c == '\u2217' || c == '\u2218' || c == '\u2219' || c == '\u22C6';   // ∗ ∘ ∙ ⋆: bullets coded as math symbols
    }

    /** {@code true} when {@code s} is a line that begins with a marker followed by content. */
    public static boolean isItemLine(String s) { return lead(s) != null; }

    /** {@code s} with its leading marker removed (content carries no bullet). */
    public static String strip(String s) {
        String m = lead(s);
        return m == null ? (s == null ? "" : s.strip()) : s.stripLeading().substring(m.length()).strip();
    }
}
