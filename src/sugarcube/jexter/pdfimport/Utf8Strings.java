package sugarcube.jexter.pdfimport;

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.pdmodel.PDDocument;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * The text strings PDF 2.0 writes in UTF-8, behind its byte order mark (ISO 32000-2, 7.9.2.2). PDFBox knows UTF-16 and
 * PDFDocEncoding only, and read a title, a bookmark, a layer's name or a picture's description as « ï»¿… », some bytes lost for
 * good. Said again in UTF-16 before anything is read, they are text to everyone: one place, not one a reader. Under the keys that hold
 * text only: a palette, an identifier or a signature may start with the same three bytes.
 */
final class Utf8Strings {

    private Utf8Strings() {}

    private static final Set<String> TEXT = Set.of("Title", "Author", "Subject", "Keywords", "Creator", "Producer", "Name", "Alt", "ActualText", "E", "T", "TU", "TM",
            "Contents", "Subj", "V", "DV", "Opt", "Lang");

    /** Every object is visited once. Only where such strings are to be expected: a PDF 2.0, or one whose properties hold one. */
    static void decode(PDDocument pdf) {
        COSDictionary trailer = pdf.getDocument().getTrailer();
        COSDictionary info = trailer == null ? null : trailer.getCOSDictionary(COSName.INFO);
        if (pdf.getVersion() < 2 && (info == null || info.getValues().stream().noneMatch(Utf8Strings::marked))) return;
        Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<COSBase> todo = new ArrayDeque<>();
        if (info != null) todo.add(info);
        todo.add(pdf.getDocumentCatalog().getCOSObject());
        while (!todo.isEmpty()) {
            COSBase o = todo.pop();
            if (!seen.add(o)) continue;
            if (o instanceof COSDictionary d) for (COSName k : List.copyOf(d.keySet())) {
                COSBase v = direct(d.getItem(k));
                boolean text = TEXT.contains(k.getName());
                if (text && marked(v)) d.setItem(k, said((COSString) v));
                else if (text && v instanceof COSArray a) choices(a, 0);
                if (v instanceof COSDictionary || v instanceof COSArray) todo.push(v);
            } else if (o instanceof COSArray a) for (int i = 0; i < a.size(); i++) {
                COSBase v = direct(a.get(i));
                if (v instanceof COSDictionary || v instanceof COSArray) todo.push(v);
            }
        }
    }

    /** A field's choices: a list of strings, or of pairs of them. */
    private static void choices(COSArray a, int deep) {
        for (int i = 0; i < a.size(); i++) {
            COSBase v = direct(a.get(i));
            if (marked(v)) a.set(i, said((COSString) v));
            else if (v instanceof COSArray pair && deep == 0) choices(pair, 1);
        }
    }

    private static COSBase direct(COSBase o) { return o instanceof COSObject ref ? ref.getObject() : o; }

    private static boolean marked(COSBase o) {
        if (!(direct(o) instanceof COSString s)) return false;
        byte[] b = s.getBytes();
        return b.length >= 3 && b[0] == (byte) 0xEF && b[1] == (byte) 0xBB && b[2] == (byte) 0xBF;
    }

    private static COSString said(COSString s) {
        byte[] b = s.getBytes();
        return new COSString(new String(b, 3, b.length - 3, StandardCharsets.UTF_8));
    }
}
