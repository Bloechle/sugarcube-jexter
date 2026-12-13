/*
 * TranscriptOcr — a picture's words: the boxes found in the picture, the text read by someone else.
 */
package sugarcube.jexter.imageimport;

import sugarcube.jexter.core.JxRaster;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.OcrClient;
import sugarcube.jexter.ocd.analysis.XYCut;
import sugarcube.zigzag.ZigZag;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;

/**
 * An OCR engine made of two halves: the engine finds where the words are — the picture binarized
 * ({@link ZigZag}), its ink cut into components, the components into lines and words by their blanks, the lines
 * in reading order ({@link XYCut}) — and a {@link Transcriber} says what they are: the page's text, one printed
 * line per line, in reading order. A host's model reads well and boxes badly; geometry boxes well and reads
 * nothing: each does its half. No model here — the host passes its transcriber (doc/ANALYSIS.md § 8).
 *
 * <p>The transcript is laid on the lines by an alignment of their lengths (a line's characters against its
 * width) and their words (as many said as the picture shows), so a line the transcriber missed or a picture's stray ink costs that line, not the page. On a line
 * whose words match the transcript's one for one, each word gets its own box (confidence {@link #SURE}); on
 * any other, the words share the line by their lengths ({@link #SHARED}: below the redrawn threshold, so they
 * stay invisible over their pixels). A transcript line no picture line takes is lost, and counted
 * ({@link #unplaced}).
 */
public final class TranscriptOcr implements OcrClient {

    /** What the picture says: its printed lines, in reading order. */
    @FunctionalInterface
    public interface Transcriber {
        List<String> lines(byte[] image, String lang) throws IOException;
    }

    static final double SURE = 0.9, SHARED = 0.5;

    /** What a model transcriber is asked, the picture beside it: one place, the bench and every host alike. */
    public static final String PROMPT = """
            Transcribe the text of this page picture exactly as printed: one printed line per line of your answer,             in reading order (a column read to its end before the next one). Keep every word, number and symbol as             printed, a hyphen at a line's end included. Leave nothing out and add nothing: no comment, no heading of             your own, no markdown, no line numbers. Mathematics as its printed characters (x², ≤, ∑). A page with             no text: answer nothing.""";

    private final String engine;
    private final Transcriber transcriber;
    private int unplaced;
    private final List<String> leftOut = new ArrayList<>();

    public TranscriptOcr(String engine, Transcriber transcriber) {
        this.engine = engine;
        this.transcriber = transcriber;
    }

    @Override public String engine() { return engine; }

    /** The transcript lines no picture line took, over every page read so far. */
    public int unplaced() { return unplaced; }

    /** Each transcript line left out, with the picture lines around it, so a bench can say why. */
    public List<String> leftOut() { return List.copyOf(leftOut); }

    @Override public List<Word> read(byte[] image, String lang) throws IOException {
        BufferedImage img = JxRaster.decode(image, "the picture");
        if (img == null) throw new IOException("unreadable picture");
        List<Line> lines = lines(img);
        List<String> text = new ArrayList<>();
        for (String s : transcriber.lines(image, lang)) if (!s.isBlank()) text.add(s.strip());
        return place(text, lines);
    }

    // ── where the words are ──────────────────────────────────────────────────────────────────────────

    /** A line found in the picture: its box and its words' boxes, left to right (pixels, y down). */
    record Line(JxRect box, List<JxRect> words) {}

    static List<Line> lines(BufferedImage picture) {
        ZigZag.Options o = new ZigZag.Options();
        o.mode = "binary";
        o.upsample = false;
        BufferedImage bw = ZigZag.process(picture, o).image;
        int w = bw.getWidth(), h = bw.getHeight();
        boolean[] ink = new boolean[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) ink[y * w + x] = (bw.getRGB(x, y) & 0xFF) < 128;
        List<int[]> comps = components(ink, w, h);                               // {x0, y0, x1, y1}
        if (comps.isEmpty()) return List.of();
        double mh = median(comps.stream().mapToDouble(c -> c[3] - c[1] + 1).toArray());
        comps.removeIf(c -> c[3] - c[1] + 1 > 4 * mh || c[2] - c[0] + 1 > 15 * mh && c[3] - c[1] + 1 < mh / 2);   // pictures and rules are no words
        comps.sort(Comparator.comparingInt(c -> c[0]));
        List<List<int[]>> rows = new ArrayList<>();
        List<int[]> bands = new ArrayList<>();                                   // each row's {x0, y0, x1, y1}
        for (int[] c : comps) {
            int best = -1;
            double most = 0;
            for (int i = 0; i < rows.size(); i++) {
                int[] b = bands.get(i);
                double overlap = Math.min(b[3], c[3]) - Math.max(b[1], c[1]) + 1;
                if (overlap >= 0.5 * Math.min(b[3] - b[1] + 1, c[3] - c[1] + 1) && c[0] - b[2] <= 3 * mh && overlap > most) { best = i; most = overlap; }
            }
            if (best < 0) { rows.add(new ArrayList<>()); bands.add(c.clone()); best = rows.size() - 1; }
            rows.get(best).add(c);
            int[] b = bands.get(best);
            b[0] = Math.min(b[0], c[0]); b[1] = Math.min(b[1], c[1]); b[2] = Math.max(b[2], c[2]); b[3] = Math.max(b[3], c[3]);
        }
        for (int i = rows.size() - 1; i >= 0; i--) {                             // an i's dot, an accent: into the line under it
            int[] b = bands.get(i);
            if (b[3] - b[1] + 1 >= 0.6 * mh) continue;
            for (int j = 0; j < rows.size(); j++) {
                int[] t = bands.get(j);
                if (j == i || t[3] - t[1] + 1 < 0.6 * mh || b[2] < t[0] || b[0] > t[2] || t[1] - b[3] > mh || b[1] > t[3]) continue;
                rows.get(j).addAll(rows.get(i));
                t[1] = Math.min(t[1], b[1]);
                rows.remove(i);
                bands.remove(i);
                break;
            }
        }
        // a column's gutter: a blank set at the same place in several lines (a word space never lines up so)
        for (List<int[]> r : rows) r.sort(Comparator.comparingInt(c -> c[0]));
        List<List<int[]>> pieces = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            List<int[]> cur = new ArrayList<>();
            int right = Integer.MIN_VALUE;
            for (int[] c : rows.get(i)) {
                if (!cur.isEmpty() && c[0] - right > 1.4 * mh && gutter(rows, bands, i, right, c[0], mh)) { pieces.add(cur); cur = new ArrayList<>(); }
                cur.add(c);
                right = Math.max(right, c[2]);
            }
            pieces.add(cur);
        }
        List<Line> out = new ArrayList<>();
        for (List<int[]> r : pieces) {
            int[] band = r.get(0).clone();
            for (int[] c : r) { band[0] = Math.min(band[0], c[0]); band[1] = Math.min(band[1], c[1]); band[2] = Math.max(band[2], c[2]); band[3] = Math.max(band[3], c[3]); }
            double xh = median(r.stream().mapToDouble(c -> c[3] - c[1] + 1).toArray());
            List<JxRect> words = new ArrayList<>();
            int[] cur = null;
            for (int[] c : r) {
                if (cur != null && c[0] - cur[2] > 0.35 * xh) { words.add(rect(cur)); cur = null; }
                if (cur == null) cur = c.clone();
                else { cur[0] = Math.min(cur[0], c[0]); cur[1] = Math.min(cur[1], c[1]); cur[2] = Math.max(cur[2], c[2]); cur[3] = Math.max(cur[3], c[3]); }
            }
            words.add(rect(cur));
            out.add(new Line(rect(band), words));
        }
        // reading order: XY-Cut reads y up, the picture's y goes down
        return XYCut.order(out, l -> new JxRect(l.box().x(), h - l.box().maxY(), l.box().width(), l.box().height()), l -> true);
    }

    /** Whether the blank {@code x0..x1} of row {@code i} is a gutter: in the rows right above and below it (within a
     *  few lines), more leave its middle clear than print across it, at least two. A justified line's wide space
     *  has ink above and below it; a gutter runs down the page (a column's short last line leaves it clear too). */
    private static boolean gutter(List<List<int[]>> rows, List<int[]> bands, int i, double x0, double x1, double mh) {
        double m0 = x0 + (x1 - x0) / 3, m1 = x1 - (x1 - x0) / 3, cy = (bands.get(i)[1] + bands.get(i)[3]) / 2.0;
        int clear = 0, across = 0;
        for (int j = 0; j < rows.size(); j++) {
            if (j == i || Math.abs((bands.get(j)[1] + bands.get(j)[3]) / 2.0 - cy) > 5 * mh) continue;
            boolean ink = rows.get(j).stream().anyMatch(c -> c[0] < m1 && c[2] > m0);
            if (ink) across++; else clear++;
        }
        return clear >= 2 && clear > across;
    }

    private static JxRect rect(int[] c) { return new JxRect(c[0], c[1], c[2] - c[0] + 1, c[3] - c[1] + 1); }

    /** The 8-connected ink components' boxes, specks of a pixel or two left out. */
    private static List<int[]> components(boolean[] ink, int w, int h) {
        boolean[] seen = new boolean[ink.length];
        int[] stack = new int[ink.length];
        List<int[]> out = new ArrayList<>();
        for (int start = 0; start < ink.length; start++) {
            if (!ink[start] || seen[start]) continue;
            int top = 0, n = 0, x0 = w, y0 = h, x1 = -1, y1 = -1;
            stack[top++] = start;
            seen[start] = true;
            while (top > 0) {
                int p = stack[--top], x = p % w, y = p / w;
                n++;
                x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                    int q = ny * w + nx;
                    if (ink[q] && !seen[q]) { seen[q] = true; stack[top++] = q; }
                }
            }
            if (n > 2) out.add(new int[] { x0, y0, x1, y1 });
        }
        return out;
    }

    private static double median(double[] v) {
        if (v.length == 0) return 0;
        double[] s = v.clone();
        Arrays.sort(s);
        return s[s.length / 2];
    }

    // ── what they say ────────────────────────────────────────────────────────────────────────────────

    /** The transcript laid on the lines: an alignment of their lengths, each line's words on its boxes. */
    List<Word> place(List<String> text, List<Line> lines) {
        int n = text.size(), m = lines.size();
        double chars = 0, width = 0;
        for (String t : text) chars += t.replace(" ", "").length();
        for (Line l : lines) for (JxRect b : l.words()) width += b.width();
        double k = chars == 0 ? 0 : width / chars;                           // pixels a character, over the page
        double[][] cost = new double[n + 1][m + 1];
        int[][] move = new int[n + 1][m + 1];                                // 0 pair, 1 text left out, 2 line left bare
        for (int i = 1; i <= n; i++) { cost[i][0] = i; move[i][0] = 1; }
        for (int j = 1; j <= m; j++) { cost[0][j] = 0.6 * j; move[0][j] = 2; }
        for (int i = 1; i <= n; i++)
            for (int j = 1; j <= m; j++) {
                double want = text.get(i - 1).replace(" ", "").length() * k, has = 0;
                for (JxRect b : lines.get(j - 1).words()) has += b.width();
                int said = text.get(i - 1).split("\\s+").length, seen = lines.get(j - 1).words().size();
                double pair = cost[i - 1][j - 1] + Math.abs(want - has) / Math.max(1, Math.max(want, has))
                        + 0.5 * Math.abs(said - seen) / Math.max(said, seen);      // two lines of a length: their words tell them apart
                double skipText = cost[i - 1][j] + 1, skipLine = cost[i][j - 1] + 0.6;
                cost[i][j] = Math.min(pair, Math.min(skipText, skipLine));
                move[i][j] = cost[i][j] == pair ? 0 : cost[i][j] == skipText ? 1 : 2;
            }
        int[] on = new int[n];                                               // the picture line each text line is on, -1 none
        Arrays.fill(on, -1);
        for (int i = n, j = m; i > 0 || j > 0; ) {
            switch (move[i][j]) {
                case 0 -> { on[i - 1] = j - 1; i--; j--; }
                case 1 -> i--;
                default -> j--;
            }
        }
        // two printed lines the picture took as one (a descender touching the next line's ascender): the line left
        // out beside a line twice as tall shares it — a line the picture does not have has no such neighbour
        double[] hs = lines.stream().mapToDouble(l -> l.box().height()).sorted().toArray();
        double one = hs.length == 0 ? 0 : hs[hs.length / 4];                // a line's height: few lines may be merged ones
        for (boolean moved = true; moved; ) {                                // three merged lines: the middle one first
            moved = false;
            for (int i = 0; i < n; i++) {
                if (on[i] >= 0) continue;
                for (int near : new int[] { i - 1, i + 1 })
                    if (near >= 0 && near < n && on[near] >= 0 && lines.get(on[near]).box().height() > 1.6 * one
                            && Arrays.stream(on).filter(x -> x == on[near]).count() < lines.get(on[near]).box().height() / one + 0.4) {
                        on[i] = on[near]; moved = true; break;
                    }
            }
        }
        for (int i = 0; i < n; i++)
            if (on[i] < 0) {
                unplaced++;
                int before = -1, after = -1;
                for (int p = i - 1; p >= 0 && before < 0; p--) before = on[p];
                for (int p = i + 1; p < n && after < 0; p++) after = on[p];
                leftOut.add("\u00ab" + text.get(i) + "\u00bb (" + text.get(i).split("\\s+").length + " words; picture lines "
                        + describe(lines, before) + " then " + describe(lines, after) + ", " + m + " picture lines for " + n + " transcript lines)");
            }
        List<Word> out = new ArrayList<>();
        for (int i = 0; i < n; ) {
            int j = on[i], end = i;
            if (j < 0) { i++; continue; }
            while (end < n && on[end] == j) end++;                             // the text lines on picture line j
            if (end - i == 1) words(text.get(i), lines.get(j), j, out);
            else {                                                             // stacked: each its band of the line
                JxRect b = lines.get(j).box();
                double h = b.height() / (end - i);
                for (int t = i; t < end; t++) {
                    JxRect band = new JxRect(b.x(), b.y() + h * (t - i), b.width(), h);
                    words(text.get(t), new Line(band, List.of()), j, out);
                }
            }
            i = end;
        }
        return out;
    }

    private static String describe(List<Line> lines, int j) {
        if (j < 0) return "none";
        Line l = lines.get(j);
        return "#" + j + " " + l.words().size() + " words " + Math.round(l.box().width()) + "\u00d7" + Math.round(l.box().height()) + " px";
    }

    /** A line's words: on its own boxes when they match one for one, else sharing the line by their lengths. */
    private static void words(String text, Line line, int index, List<Word> out) {
        String[] said = text.split("\\s+");
        if (said.length == line.words().size()) {
            for (int i = 0; i < said.length; i++) out.add(new Word(said[i], line.words().get(i), SURE, index));
            return;
        }
        JxRect b = line.box();
        double total = text.length(), x = b.x();
        for (String s : said) {
            double w = b.width() * s.length() / total;
            out.add(new Word(s, new JxRect(x, b.y(), w, b.height()), SHARED, index));
            x += w + b.width() / total;                                      // the space after it
        }
    }
}
