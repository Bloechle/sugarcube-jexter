package sugarcube.jexter.pdfimport;

import sugarcube.jexter.core.JxName;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDFont;
import sugarcube.jexter.ocd.model.OCDGlyph;
import sugarcube.jexter.ocd.model.OCDPage;
import sugarcube.jexter.ocd.model.OCDText;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One font for one face: the subsets of a face a PDF embeds again and again, merged back into one.
 *
 * <p>A producer that writes each page on its own (a document assembled page by page, a PDF library that subsets
 * per page) embeds the same face once a page, each time with the few glyphs that page uses, each time under its
 * own codes: a 145-page booklet carried 6,502 font subsets — 15 MB of fonts in its EPUB, for four faces.
 *
 * <p>Merging is safe only where it changes no glyph, and subsets of one face can disagree: the same code, or the
 * same character, may name DIFFERENT glyphs in two subsets (a code reused, a small capital or an alternate behind
 * a letter). So:
 * <ul>
 *   <li>two fonts are candidates only when they are the same face as the model describes it — family, weight,
 *       style, embedding, serif and every metric equal;</li>
 *   <li>a font joins a merged one only when every character both map draws the SAME glyph — the same outline,
 *       advance and text; one conflict and it stays apart (or joins another merged font of the face);</li>
 *   <li>its glyphs are matched by drawing, not by code: a glyph the merged font already holds is reused, any other
 *       is added under its own code, or under a free one when that code names another glyph there;</li>
 *   <li>every run that painted with it is rewritten to the merged font and its glyph ids — the outlines a run
 *       paints are exactly the ones it painted before.</li>
 * </ul>
 * Runs keep their own text, so what a page reads never depends on the font. Run once, at import, after every
 * glyph is captured and before the analysis (whose style signals then see one face as one style).
 */
final class SubsetMerger {

    private SubsetMerger() {}

    /** The highest glyph id a merged font may hand out: fonts are compiled to OpenType, 16-bit glyph ids. */
    private static final int MAX_GID = 0xFFFF;

    /** Merge the document's subsets; returns how many fonts were folded into another. */
    static int merge(OCDDocument doc) {
        Map<String, List<OCDFont>> merged = new LinkedHashMap<>();     // face → the merged fonts of that face
        Map<OCDFont, Map<String, Integer>> drawings = new java.util.IdentityHashMap<>();   // merged font → what it draws, by gid
        Map<String, Remap> into = new HashMap<>();                     // folded font id → where its glyphs went
        for (OCDFont f : new ArrayList<>(doc.fonts().values())) {
            List<OCDFont> faces = merged.computeIfAbsent(face(f), k -> new ArrayList<>());
            Remap r = null;
            for (OCDFont m : faces) if ((r = fold(f, m, drawings.computeIfAbsent(m, SubsetMerger::drawings))) != null) break;
            if (r == null) faces.add(f);
            else into.put(f.id(), r);
        }
        if (into.isEmpty()) return 0;
        for (OCDPage page : doc.pages())
            page.texts().forEach(t -> {
                Remap r = into.get(t.fontId());
                if (r == null) return;
                t.fontId(r.font().id());
                List<OCDText.Glyph> gs = t.glyphs();
                for (int i = 0; i < gs.size(); i++) {
                    OCDText.Glyph g = gs.get(i);
                    Integer to = r.gids().get(g.gid());
                    if (to != null && to != g.gid()) gs.set(i, new OCDText.Glyph(to, g.x(), g.unicode()));
                }
            });
        doc.fonts().keySet().removeAll(into.keySet());
        return into.size();
    }

    /** Where a folded font's glyphs went: the merged font, and each of its glyph ids there. */
    private record Remap(OCDFont font, Map<Integer, Integer> gids) {}

    /** What makes two fonts the same face to the model: every field but the subset prefix and the glyphs. */
    private static String face(OCDFont f) {
        return String.join("|", Objects.toString(JxName.unsubset(f.name())), Objects.toString(f.family()), f.weight(),
                f.style(), Boolean.toString(f.embedded()), Boolean.toString(f.isSerif()),
                Double.toString(f.ascent()), Double.toString(f.descent()), Double.toString(f.capHeight()),
                Double.toString(f.xHeight()), Double.toString(f.spaceWidth()));
    }

    /** What a glyph is: its outline, its advance and the text it stands for — two glyphs drawn alike for two
     *  characters (a hyphen and a minus) stay two, so a cmap entry always names the glyph OF its character. */
    private static String drawn(OCDGlyph g) {
        return (g.outline() == null ? "" : g.outline().toSvg()) + "|" + g.advance() + "|" + g.unicode();
    }

    private static Map<String, Integer> drawings(OCDFont m) {
        Map<String, Integer> held = new HashMap<>();
        for (OCDGlyph g : m.glyphs().values()) held.putIfAbsent(drawn(g), g.gid());
        return held;
    }

    /** Fold {@code f} into {@code m} and say where its glyphs went, or leave both untouched and return null when
     *  a character both map would draw two different glyphs, or the ids would overflow. {@code held} is what
     *  {@code m} draws, kept up to date as glyphs join it. */
    private static Remap fold(OCDFont f, OCDFont m, Map<String, Integer> held) {
        Map<Integer, String> mine = new HashMap<>();
        for (OCDGlyph g : f.glyphs().values()) mine.put(g.gid(), drawn(g));
        for (var e : f.cmap().entrySet()) {
            Integer there = m.gidOf(e.getKey());
            if (there != null && !Objects.equals(held.get(mine.get(e.getValue())), there)
                    && !drawn(m.glyph(there)).equals(mine.get(e.getValue()))) return null;
        }
        Map<String, Integer> joining = new HashMap<>();
        int next = m.glyphs().keySet().stream().mapToInt(Integer::intValue).max().orElse(0) + 1;
        Map<Integer, Integer> gids = new LinkedHashMap<>();
        List<OCDGlyph> added = new ArrayList<>();
        java.util.Set<Integer> taken = new java.util.HashSet<>(m.glyphs().keySet());
        for (OCDGlyph g : f.glyphs().values()) {
            String d = mine.get(g.gid());
            Integer same = held.containsKey(d) ? held.get(d) : joining.get(d);
            if (same != null) { gids.put(g.gid(), same); continue; }
            int gid = taken.contains(g.gid()) ? next++ : g.gid();
            if (gid > MAX_GID) return null;
            taken.add(gid);
            joining.put(d, gid);
            gids.put(g.gid(), gid);
            added.add(new OCDGlyph(gid, g.unicode(), g.outline(), g.advance(), g.name()));
        }
        for (OCDGlyph g : added) m.add(g);
        held.putAll(joining);
        for (var e : f.cmap().entrySet())
            if (m.gidOf(e.getKey()) == null) m.map(e.getKey(), gids.get(e.getValue()));
        return new Remap(m, gids);
    }
}
