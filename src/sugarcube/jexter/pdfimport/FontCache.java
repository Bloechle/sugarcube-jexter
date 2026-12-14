package sugarcube.jexter.pdfimport;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.DefaultResourceCache;
import org.apache.pdfbox.pdmodel.font.PDFont;
import sugarcube.jexter.core.JxName;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * One font loaded once, however many font dictionaries name it.
 *
 * <p>A producer that writes each page on its own gives every page its own font dictionaries, though they say the
 * same thing: a 145-page booklet held 6,501 of them, 31 distinct — and PDFBox, which caches a font by the object
 * that names it, inflated and parsed the shared font program 6,501 times (half of the import). This cache keys a
 * font by what its dictionary SAYS: every entry, every stream's own bytes (encoded, never inflated; a large
 * program by identity, which is how it is shared), the subset tag of its name left out. Two dictionaries that say
 * the same thing paint the same glyphs by the same codes, so they get the same {@link PDFont} — and the importer,
 * which knows a font by its dictionary, sees one font.
 */
final class FontCache extends DefaultResourceCache {

    /** A stream larger than this is keyed by identity: a font program shared between dictionaries is one object. */
    private static final int HASHED = 64 * 1024;

    private final Map<String, PDFont> byContent = new HashMap<>();
    private final Map<COSBase, String> keys = new IdentityHashMap<>();

    @Override
    public PDFont getFont(COSObject indirect) {
        PDFont f = super.getFont(indirect);
        return f != null ? f : byContent.get(key(indirect));
    }

    @Override
    public void put(COSObject indirect, PDFont font) {
        super.put(indirect, font);
        byContent.putIfAbsent(key(indirect), font);
    }

    private String key(COSObject indirect) {
        return key(indirect.getObject(), 0);
    }

    /** What {@code o} says, as a string; null below the nesting bound (no key, no sharing). */
    private String key(COSBase o, int depth) {
        if (o instanceof COSObject ref) o = ref.getObject();
        if (o == null) return "null";
        if (depth > 32) return "deep" + id(o);
        String known = keys.get(o);
        if (known != null) return known;
        keys.put(o, "cycle" + id(o));                                // a cycle reads as this object itself
        StringBuilder b = new StringBuilder();
        if (o instanceof COSStream s) b.append("S").append(s.getLength() > HASHED ? "#" + id(s) : digest(s));
        if (o instanceof COSDictionary d) {
            b.append('{');
            for (var e : new java.util.TreeMap<>(asMap(d)).entrySet()) {
                b.append(e.getKey()).append('=');
                COSBase v = e.getValue();
                if ((e.getKey().equals("BaseFont") || e.getKey().equals("FontName")) && v instanceof COSName n)
                    b.append(JxName.unsubset(n.getName()));
                else b.append(key(v, depth + 1));
                b.append(';');
            }
            b.append('}');
        } else if (o instanceof COSArray a) {
            b.append('[');
            for (COSBase v : a) b.append(key(v, depth + 1)).append(',');
            b.append(']');
        } else if (!(o instanceof COSStream)) b.append(o.getClass().getSimpleName()).append(':').append(o);
        String k = b.toString();
        keys.put(o, k);
        return k;
    }

    private static Map<String, COSBase> asMap(COSDictionary d) {
        Map<String, COSBase> m = new HashMap<>();
        for (var e : d.entrySet()) m.put(e.getKey().getName(), e.getValue());
        return m;
    }

    /** A number for this very object, never shared with another (an identity hash can be). */
    private int id(Object o) { return ids.computeIfAbsent(o, k -> ids.size()); }
    private final Map<Object, Integer> ids = new IdentityHashMap<>();

    /** A small stream by its encoded bytes, never inflated. */
    private String digest(COSStream s) {
        try (InputStream in = s.createRawInputStream()) {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));
        } catch (IOException | java.security.NoSuchAlgorithmException e) {
            return "#" + id(s);
        }
    }
}
