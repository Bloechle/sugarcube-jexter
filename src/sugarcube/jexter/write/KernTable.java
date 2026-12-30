package sugarcube.jexter.write;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The pair kerning of a subset face, written as a legacy {@code kern} table. A subset keeps no GPOS: its lookups
 * name glyphs by the ids the subset renumbers. So the pairs of the source's {@code kern} feature (GPOS pair
 * adjustment, formats 1 and 2, behind an extension lookup or not) are read for the glyphs kept, renumbered, and
 * written in the one table every shaper applies to a face without GPOS (HarfBuzz, CoreText, DirectWrite). Only the
 * horizontal advance of the first glyph is a kern; a lookup's first subtable that covers a pair decides it, and the
 * lookups add up, as GPOS applies them.
 */
final class KernTable {

    private KernTable() {}

    /** Pairs a subtable holds at most: its length is a 16-bit count of bytes, six a pair. */
    static final int MAX_PAIRS = 10_000;

    /**
     * The kerning of the kept glyphs.
     *
     * @param gpos     the source face's GPOS table, or {@code null}
     * @param newToOld the subset's glyph map: new id → source id
     * @return (left new id &lt;&lt; 16 | right new id) → kern in font units, sorted; empty when there is none
     */
    static TreeMap<Integer, Integer> pairs(byte[] gpos, Map<Integer, Integer> newToOld) {
        TreeMap<Integer, Integer> out = new TreeMap<>();
        if (gpos == null || gpos.length < 10) return out;
        Map<Integer, Integer> oldToNew = new HashMap<>();
        newToOld.forEach((n, o) -> oldToNew.put(o, n));
        ByteBuffer b = ByteBuffer.wrap(gpos);
        int features = u16(b, 6), lookups = u16(b, 8);
        TreeSet<Integer> kern = new TreeSet<>();                   // the lookups of every 'kern' feature, in their order
        for (int i = 0, n = u16(b, features); i < n; i++) {
            int rec = features + 2 + 6 * i;
            if (!"kern".equals(tag(b, rec))) continue;
            int feature = features + u16(b, rec + 4);
            for (int k = 0, m = u16(b, feature + 2); k < m; k++) kern.add(u16(b, feature + 4 + 2 * k));
        }
        int lookupCount = u16(b, lookups);
        for (int index : kern) {
            if (index >= lookupCount) continue;
            int lookup = lookups + u16(b, lookups + 2 + 2 * index);
            int type = u16(b, lookup);
            Map<Integer, Integer> own = new HashMap<>();            // a lookup's first subtable that covers a pair decides it
            for (int s = 0, n = u16(b, lookup + 4); s < n; s++) {
                int sub = lookup + u16(b, lookup + 6 + 2 * s);
                int kind = type;
                if (type == 9) { kind = u16(b, sub + 2); sub += b.getInt(sub + 4); }   // an extension: its own type and offset
                if (kind == 2) pairPos(b, sub, oldToNew, own);
            }
            own.forEach((k, v) -> out.merge(k, v, Integer::sum));
        }
        out.values().removeIf(v -> v == 0);
        return out;
    }

    /** A pair adjustment subtable, format 1 (pairs listed) or 2 (pairs by class). */
    private static void pairPos(ByteBuffer b, int sub, Map<Integer, Integer> oldToNew, Map<Integer, Integer> own) {
        int format = u16(b, sub), coverage = sub + u16(b, sub + 2), vf1 = u16(b, sub + 4), vf2 = u16(b, sub + 6);
        int size1 = 2 * Integer.bitCount(vf1 & 0xFF), size2 = 2 * Integer.bitCount(vf2 & 0xFF);
        if ((vf1 & 0x4) == 0) return;                               // no x advance on the first glyph: no kern
        int advance = 2 * Integer.bitCount(vf1 & 0x3);
        Map<Integer, Integer> covered = coverage(b, coverage, oldToNew);   // kept source id → coverage index
        if (format == 1) {
            for (Map.Entry<Integer, Integer> e : covered.entrySet()) {
                int set = sub + u16(b, sub + 10 + 2 * e.getValue());
                Integer left = oldToNew.get(e.getKey());
                for (int i = 0, n = u16(b, set); i < n; i++) {
                    int rec = set + 2 + i * (2 + size1 + size2);
                    Integer right = oldToNew.get(u16(b, rec));
                    if (right != null) own.putIfAbsent(left << 16 | right, (int) b.getShort(rec + 2 + advance));
                }
            }
        } else if (format == 2) {
            int def1 = sub + u16(b, sub + 8), def2 = sub + u16(b, sub + 10), count2 = u16(b, sub + 14);
            Map<Integer, Integer> class2 = new HashMap<>();
            for (int old : oldToNew.keySet()) class2.put(old, classOf(b, def2, old));
            for (int old1 : covered.keySet()) {
                int c1 = classOf(b, def1, old1), row = sub + 16 + c1 * count2 * (size1 + size2);
                Integer left = oldToNew.get(old1);
                for (Map.Entry<Integer, Integer> e : class2.entrySet()) {
                    if (e.getValue() >= count2) continue;
                    int v = b.getShort(row + e.getValue() * (size1 + size2) + advance);
                    if (v != 0) own.putIfAbsent(left << 16 | oldToNew.get(e.getKey()), v);
                }
            }
        }
    }

    /** The kept glyphs a coverage table lists, each with its coverage index. */
    private static Map<Integer, Integer> coverage(ByteBuffer b, int at, Map<Integer, Integer> kept) {
        Map<Integer, Integer> out = new HashMap<>();
        int format = u16(b, at), n = u16(b, at + 2);
        for (int i = 0; i < n; i++) {
            if (format == 1) {
                int g = u16(b, at + 4 + 2 * i);
                if (kept.containsKey(g)) out.put(g, i);
            } else if (format == 2) {
                int r = at + 4 + 6 * i, start = u16(b, r), end = u16(b, r + 2), index = u16(b, r + 4);
                for (int g : kept.keySet()) if (g >= start && g <= end) out.put(g, index + g - start);
            }
        }
        return out;
    }

    /** A glyph's class in a class definition table; 0 for a glyph it does not list. */
    private static int classOf(ByteBuffer b, int at, int glyph) {
        int format = u16(b, at);
        if (format == 1) {
            int start = u16(b, at + 2), n = u16(b, at + 4);
            return glyph >= start && glyph < start + n ? u16(b, at + 6 + 2 * (glyph - start)) : 0;
        }
        if (format == 2)
            for (int i = 0, n = u16(b, at + 2); i < n; i++) {
                int r = at + 4 + 6 * i;
                if (glyph >= u16(b, r) && glyph <= u16(b, r + 2)) return u16(b, r + 4);
            }
        return 0;
    }

    /**
     * A {@code kern} table, version 0, of format-0 subtables of at most {@link #MAX_PAIRS} pairs each.
     *
     * @param pairs the pairs, sorted as a subtable must list them
     * @return the table
     */
    static byte[] table(TreeMap<Integer, Integer> pairs) {
        List<Map.Entry<Integer, Integer>> all = new ArrayList<>(pairs.entrySet());
        int tables = (all.size() + MAX_PAIRS - 1) / MAX_PAIRS;
        ByteBuffer out = ByteBuffer.allocate(4 + tables * 14 + all.size() * 6);
        out.putShort((short) 0).putShort((short) tables);
        for (int t = 0; t < tables; t++) {
            List<Map.Entry<Integer, Integer>> part = all.subList(t * MAX_PAIRS, Math.min(all.size(), (t + 1) * MAX_PAIRS));
            int n = part.size(), pow = Integer.highestOneBit(n);
            out.putShort((short) 0).putShort((short) (14 + 6 * n)).putShort((short) 0x0001);   // horizontal, format 0
            out.putShort((short) n).putShort((short) (6 * pow)).putShort((short) Integer.numberOfTrailingZeros(pow))
               .putShort((short) (6 * n - 6 * pow));
            for (Map.Entry<Integer, Integer> e : part)
                out.putShort((short) (e.getKey() >>> 16)).putShort((short) (e.getKey() & 0xFFFF)).putShort((short) (int) e.getValue());
        }
        return out.array();
    }

    /**
     * A font program with one table more, or one replaced, the directory and the checksums written again.
     *
     * @param sfnt  the font
     * @param tag   the table's tag
     * @param table the table
     * @return the font with the table
     */
    static byte[] with(byte[] sfnt, String tag, byte[] table) {
        ByteBuffer in = ByteBuffer.wrap(sfnt);
        TreeMap<String, byte[]> tables = new TreeMap<>();
        for (int i = 0, n = u16(in, 4); i < n; i++) {
            int rec = 12 + 16 * i, offset = in.getInt(rec + 8), length = in.getInt(rec + 12);
            byte[] t = new byte[length];
            System.arraycopy(sfnt, offset, t, 0, length);
            tables.put(tag(in, rec), t);
        }
        tables.put(tag, table);
        int n = tables.size(), pow = Integer.highestOneBit(n), at = 12 + 16 * n;
        byte[] head = tables.get("head");
        if (head != null) ByteBuffer.wrap(head).putInt(8, 0);       // checkSumAdjustment, measured below
        ByteBuffer dir = ByteBuffer.allocate(at);
        dir.putInt(in.getInt(0)).putShort((short) n).putShort((short) (16 * pow))
           .putShort((short) Integer.numberOfTrailingZeros(pow)).putShort((short) (16 * n - 16 * pow));
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (Map.Entry<String, byte[]> e : tables.entrySet()) {
            byte[] t = e.getValue();
            dir.put(e.getKey().getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)).putInt((int) checksum(t))
               .putInt(at + data.size()).putInt(t.length);
            data.writeBytes(t);
            data.writeBytes(new byte[(4 - t.length % 4) % 4]);
        }
        ByteArrayOutputStream font = new ByteArrayOutputStream();
        font.writeBytes(dir.array());
        font.writeBytes(data.toByteArray());
        byte[] out = font.toByteArray();
        if (head != null) {                                         // the whole font sums to 0xB1B0AFBA
            int headAt = at;
            for (Map.Entry<String, byte[]> e : tables.entrySet()) {
                if (e.getKey().equals("head")) break;
                headAt += (e.getValue().length + 3) & ~3;
            }
            ByteBuffer.wrap(out).putInt(headAt + 8, (int) (0xB1B0AFBAL - checksum(out)));
        }
        return out;
    }

    /** The sum of a table's 32-bit words, zero-padded. */
    private static long checksum(byte[] t) {
        long sum = 0;
        for (int i = 0; i < t.length; i += 4) {
            long w = 0;
            for (int k = 0; k < 4; k++) w = w << 8 | (i + k < t.length ? t[i + k] & 0xFF : 0);
            sum += w;
        }
        return sum & 0xFFFFFFFFL;
    }

    private static int u16(ByteBuffer b, int at) { return b.getShort(at) & 0xFFFF; }

    private static String tag(ByteBuffer b, int at) {
        byte[] t = new byte[4];
        b.get(at, t);
        return new String(t, java.nio.charset.StandardCharsets.ISO_8859_1);
    }
}
