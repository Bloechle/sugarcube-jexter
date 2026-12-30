package sugarcube.jexter.cli;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import sugarcube.jexter.core.JxOrigin;
import sugarcube.jexter.ocd.io.OcdZip;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;

/**
 * Origin: was this file written by jexter? It reads back the marks of {@link JxOrigin}, each counted apart.
 *
 * <pre>
 *   Origin &lt;file.pdf|file.epub&gt;…      exit 0 every file is marked · 1 one is not · 2 usage
 * </pre>
 */
public final class Origin {

    private Origin() {}

    /** @param args the files */
    public static void main(String[] args) throws IOException {
        if (args.length == 0) { System.err.println("Origin <file.pdf|file.epub>…"); System.exit(2); }
        boolean all = true;
        for (String a : args) {
            List<Mark> marks = of(Path.of(a));
            boolean marked = marks.stream().anyMatch(m -> m.found() > 0);
            all &= marked;
            System.out.println(a + ": " + (marked ? "written by " + JxOrigin.NAME : "no mark"));
            for (Mark m : marks) System.out.println("   " + m.where() + ": " + m.found() + " of " + m.of());
        }
        System.exit(all ? 0 : 1);
    }

    /** One kind of mark, counted in a file.
     *  @param where the place it stands in
     *  @param found how many carry it
     *  @param of    how many could */
    public record Mark(String where, int found, int of) {}

    /** The marks of a PDF or an EPUB, told apart by their first bytes. A file where none is found was not written by jexter, or lost them. */
    public static List<Mark> of(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] head = in.readNBytes(2);
            return head.length == 2 && head[0] == 'P' && head[1] == 'K' ? epub(file) : pdf(file);
        }
    }

    private static List<Mark> pdf(Path file) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(file.toFile())) {
            var info = pdf.getDocumentInformation();
            int points = 0, pieces = 0, n = pdf.getNumberOfPages();
            for (PDPage page : pdf.getPages()) {
                if (point(page)) points++;
                COSDictionary data = page.getCOSObject().getCOSDictionary(COSName.getPDFName("PieceInfo"));
                if (data != null && data.containsKey(COSName.getPDFName(JxOrigin.TAG))) pieces++;
            }
            return List.of(new Mark("properties", (JxOrigin.NAME.equals(info.getProducer()) ? 1 : 0) + (JxOrigin.BY.equals(info.getCreator()) ? 1 : 0), 2),
                    new Mark("page contents", points, n), new Mark("page data", pieces, n));
        }
    }

    private static boolean point(PDPage page) throws IOException {
        PDFStreamParser parser = new PDFStreamParser(page);
        Object before = null;
        for (Object t = parser.parseNextToken(); t != null; t = parser.parseNextToken()) {
            if (t instanceof Operator op && op.getName().equals("MP") && before instanceof COSName n && n.getName().equals(JxOrigin.TAG)) return true;
            before = t;
        }
        return false;
    }

    private static List<Mark> epub(Path file) throws IOException {
        int named = 0, pages = 0, ofPages = 0, sheets = 0, ofSheets = 0;
        try (OcdZip zip = new OcdZip(file.toFile())) {
            for (ZipEntry e : zip.entries()) {
                String name = e.getName();
                if (!name.endsWith(".opf") && !name.endsWith(".xhtml") && !name.endsWith(".css")) continue;
                String text = new String(zip.bytes(e), StandardCharsets.UTF_8);
                if (name.endsWith(".opf")) {
                    if (text.contains(JxOrigin.META)) named++;
                    if (text.contains(JxOrigin.CONTRIBUTOR)) named++;
                } else if (name.endsWith(".xhtml")) { ofPages++; if (text.contains(JxOrigin.META)) pages++; }
                else { ofSheets++; if (text.startsWith(JxOrigin.CSS)) sheets++; }
            }
        }
        List<Mark> marks = new ArrayList<>(List.of(new Mark("package", named, 2), new Mark("pages", pages, ofPages)));
        if (ofSheets > 0) marks.add(new Mark("style sheets", sheets, ofSheets));
        return marks;
    }
}
