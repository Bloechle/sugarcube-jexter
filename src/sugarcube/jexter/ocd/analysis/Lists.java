package sugarcube.jexter.ocd.analysis;

import sugarcube.jexter.core.ListMarker;
import sugarcube.jexter.ocd.analysis.Segmenter.Block;
import sugarcube.jexter.ocd.analysis.Segmenter.Line;

import java.util.List;

/**
 * The one authority on list items: which text block is an ITEM of a list, and whether that list is ordered.
 *
 * <p>Geometry first. A block is an item when its first line opens on a marker ({@link ListMarker}: a bullet glyph
 * or a short enumerator, {@code 1.}, {@code b)}, {@code (iv)}), in the line's own size, AND the page sets it as an
 * item: the marker stands off its text by a gap wider than the line's
 * word spaces ({@link Line#enumLead}), the lines after the first hang under the text past the marker, or the
 * block is indented from the text it follows, or it heads a column of the same bullet ({@link #siblings},
 * {@link #heads}). A paragraph that merely opens on « 1. » or a dash, flush with
 * the text around it, stays a paragraph, and so does one whose wrapped lines go back to the margin (a first-line
 * indent: a line of dialogue opening on a dash). The marker's text says nothing else: no word, no list of numerals.
 * {@link Segmenter} cuts a block where an item opens ({@link #opens}); the structure builders group the items.
 *
 * <p>The marker stays in the item's words (the model references content, it never cuts a run); a writer that
 * draws its own bullet strips it ({@link ListMarker#strip}), the reflow book shows it as the page did.
 */
final class Lists {

    private Lists() {}

    /** × the size: an item set this far right of the text it follows is indented. */
    static final double INDENT = 0.6;
    /** × the size: the lines after the first hang this far right of the marker (the text's own margin). */
    static final double HANG = 0.6;
    /** × the size: two items whose markers start this close are in one list. */
    static final double SAME_X = 1.0;

    /** The marker of {@code b}'s first line, when {@code b} is set as an item ({@code reference}: the left edge of the
     *  text it follows, {@code NaN} for none; {@code itemX}: where the open list's last item starts, {@code NaN} for
     *  no list — an item set where the one before it was carries the list on); else {@code null}. */
    static String marker(Block b, double reference, double itemX) {
        if (b.lines.isEmpty()) return null;
        Line first = b.lines.get(0);
        String marker = lead(first);
        if (marker == null) return null;
        double em = Math.max(b.size, 1);
        for (Line l : b.lines.subList(1, b.lines.size()))        // wrapped back to the margin: a first-line indent, no item
            if (l.bounds.x() < first.bounds.x() - 0.2 * em) return null;
        if (!Double.isNaN(itemX) && sameList(b, itemX)) return marker;
        boolean hangs = b.lines.size() > 1 && b.lines.subList(1, b.lines.size()).stream()
                .allMatch(l -> l.bounds.x() >= first.bounds.x() + HANG * em);
        boolean indented = !Double.isNaN(reference) && first.bounds.x() >= reference + INDENT * em;
        return first.enumLead || mute(first) || hangs || indented ? marker : null;
    }

    /** {@code ln} opens an item inside a stack of lines ({@code prev}: the line above, {@code itemX}: where the last item
     *  of the stack started, {@code NaN} for none): it opens on a marker set off its text, or indented from the line
     *  above, or set where the item before it was. {@link Segmenter} cuts a block there, so each item is one. */
    static boolean opens(Line ln, Line prev, double itemX) {
        if (prev == null || lead(ln) == null) return false;
        double em = Math.max(ln.size, 1);
        return ln.enumLead || mute(ln) || ln.bounds.x() >= prev.bounds.x() + INDENT * em
            || !Double.isNaN(itemX) && Math.abs(ln.bounds.x() - itemX) <= SAME_X * em;
    }

    /** {@code leaf.get(i)} opens on a bullet and the next line of {@code leaf} opening on a marker opens on the SAME
     *  one, at the same place, with no line between them going back left of it: a column of bullets, each an item
     *  — LaTeX's itemize sets its dash a word space from the text and flush with nothing around it. */
    static boolean siblings(List<Line> leaf, int i) {
        Line ln = leaf.get(i);
        String m = lead(ln);
        if (m == null || ordered(m)) return false;                // an enumerator never repeats: « z. B. », « z. z. » are words
        double em = Math.max(ln.size, 1);
        for (Line next : leaf.subList(i + 1, leaf.size())) {
            if (next.bounds.x() < ln.bounds.x() - 0.2 * em) return false;
            String n = lead(next);
            if (n != null) return n.equals(m) && Math.abs(next.bounds.x() - ln.bounds.x()) <= 0.2 * em;
        }
        return false;
    }

    /** {@code before}, the block read just before the item {@code b} that opens a list, is that list's first item:
     *  it opens on the same marker, where {@code b} does, and none of its lines goes back left of it — a one-line
     *  item with nothing to show it is one but the column of bullets it heads. */
    static boolean heads(Block before, Block b, String marker) {
        if (before == null || before.lines.isEmpty() || before.page != b.page) return false;
        Line first = before.lines.get(0);
        double em = Math.max(b.size, 1);
        if (ordered(marker) || !marker.equals(lead(first)) || Math.abs(first.bounds.x() - b.bounds.x()) > 0.2 * em) return false;
        return before.lines.stream().allMatch(l -> l.bounds.x() >= first.bounds.x() - 0.2 * em);
    }

    /** {@code ln} opens on a marker as the page sets one — what {@link Segmenter} asks before reading an indent:
     *  an item's hang is the item's, never a paragraph's first-line indent. */
    static boolean marked(Line ln) {
        return lead(ln) != null;
    }

    /** The marker {@code ln} opens on, as the page sets one: in the line's own size (a raised, smaller glyph is an
     *  exponent or a degree, no marker; a bullet may be a little smaller), and a bare number ({@code 3}, no {@code .} or {@code )}) only when a wide
     *  gap stands it off its text — set on, it is the text's first word. */
    private static String lead(Line ln) {
        if (mute(ln)) return MUTE;
        String m = ListMarker.lead(ln.text);
        if (m == null || ln.runs.isEmpty()) return null;
        if (ln.runs.get(0).fontSize() < (ordered(m) ? SMALLER : BULLET_SMALLER) * ln.size) return null;
        if (m.chars().allMatch(Character::isDigit) && !ln.enumLead) return null;
        return m;
    }

    /** What stands for a bullet whose font does not say what it draws. */
    static final String MUTE = "\u2022";

    /** {@code ln} opens on one inked glyph that reads as nothing (a symbol font with no code for it), set apart from the text by
     *  a gap wider than half its size: a bullet, whatever it draws. */
    private static boolean mute(Line ln) {
        if (ln.runs.size() < 2) return false;
        var lead = ln.runs.get(0);
        if (!mute(lead) || ln.runs.get(1).text() == null || ln.runs.get(1).text().isBlank()) return false;
        return ln.runs.get(1).bounds().x() - lead.bounds().x() > ln.size;
    }

    /** One inked glyph alone, which reads as nothing. */
    static boolean mute(sugarcube.jexter.ocd.model.OCDText run) {
        return run.glyphs().stream().filter(g -> !g.isBlank()).count() == 1 && run.glyphs().stream().allMatch(g -> g.isBlank() || g.isMute());
    }

    /** × the line's size: a marker set smaller than this is an exponent or an index, not a marker. */
    static final double SMALLER = 0.88;
    /** × the line's size: a bullet glyph may be set smaller than its text — a word processor's « Symbol » bullet is
     *  0.84 of it — and stays a bullet; below this it is a dot of the text, no marker. */
    static final double BULLET_SMALLER = 0.75;

    /** An enumerator (letters or digits: 1., a), (iv)) orders its list; a bullet does not. */
    static boolean ordered(String marker) {
        return marker.codePoints().anyMatch(Character::isLetterOrDigit);
    }

    /** {@code b} carries on the list whose last item started at {@code itemX}. */
    static boolean sameList(Block b, double itemX) {
        return Math.abs(b.bounds.x() - itemX) <= SAME_X * Math.max(b.size, 1);
    }
}
