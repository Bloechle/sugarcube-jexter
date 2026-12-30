package sugarcube.jexter.cli;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import sugarcube.jexter.core.JxOrigin;
import sugarcube.jexter.ocd.io.OCDVocab;
import sugarcube.jexter.ocd.io.OcdZip;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;

/**
 * Origin: was this file written by jexter? It reads back the marks of {@link JxOrigin}, each counted apart, and says how many of
 * the pages carry one.
 *
 * <pre>
 *   Origin &lt;file.pdf|file.epub|file.html&gt;…      exit 0 every file is marked, in whole or in part · 1 one is not · 2 one cannot be read, or usage
 * </pre>
 */
public final class Origin {

    private Origin() {}

    /** @param args the files */
    public static void main(String[] args) {
        if (args.length == 0) { System.err.println("Origin <file.pdf|file.epub|file.html>…"); System.exit(2); }
        System.exit(run(System.out, args));
    }

    /** Says of each file what its marks say; a file that cannot be read is said so, and the next one is read.
     *  @param out   where to say it
     *  @param files the files
     *  @return the exit code */
    public static int run(PrintStream out, String... files) {
        int code = 0;
        for (String f : files) {
            try {
                List<Mark> marks = of(Path.of(f));
                String verdict = verdict(marks);
                if (verdict == null) code = Math.max(code, 1);
                out.println(f + ": " + (verdict == null ? "no mark" : verdict));
                for (Mark m : marks) out.println("   " + m.where() + ": " + m.found() + " of " + m.of());
            } catch (IOException | RuntimeException | StackOverflowError e) {
                code = 2;
                out.println(f + ": cannot be read: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage().lines().findFirst().orElse("")));
            }
        }
        return code;
    }

    /** What the marks allow to say, {@code null} for nothing. Pages of several origins are counted: the marks of a few are not the whole's. */
    private static String verdict(List<Mark> marks) {
        if (marks.stream().allMatch(m -> m.found() == 0)) return null;
        Mark pages = marks.stream().filter(m -> m.where().startsWith("page")).max(java.util.Comparator.comparingInt(Mark::found)).orElse(null);
        if (pages == null || pages.found() == pages.of()) return "written by " + JxOrigin.NAME;
        return pages.found() + " of " + pages.of() + " pages written by " + JxOrigin.NAME;
    }

    /** One kind of mark, counted in a file.
     *  @param where the place it stands in
     *  @param found how many carry it
     *  @param of    how many could */
    public record Mark(String where, int found, int of) {}

    /** The marks of a PDF, an EPUB or an HTML page, told apart by their first bytes. A file where none is found was not written by
     *  jexter, or lost them. */
    public static List<Mark> of(Path file) throws IOException {
        String head;
        try (InputStream in = Files.newInputStream(file)) { head = new String(in.readNBytes(HEAD), StandardCharsets.UTF_8); }
        if (head.startsWith("PK")) return epub(file);
        if (head.lastIndexOf("%PDF-", 1024) >= 0) return pdf(file);
        if (HTML.matcher(head).find()) return List.of(new Mark("head", count(META, head), 1), new Mark("style", count(STYLE, head), 1));
        throw new IOException("neither a PDF, an EPUB nor an HTML page");
    }

    /** What is read of an HTML page: its marks stand in its head. */
    private static final int HEAD = 1 << 20;
    private static final Pattern HTML = Pattern.compile("(?i)<html[\\s>]|<!doctype html");
    // the marks as any XML or HTML writer may state them again: other spaces, other quotes, another order
    private static final Pattern META = Pattern.compile("(?i)<meta\\b(?=[^>]*\\sname\\s*=\\s*[\"']generator[\"'])(?=[^>]*\\scontent\\s*=\\s*[\"']" + JxOrigin.NAME + "[\"'])");
    private static final Pattern CONTRIBUTOR = Pattern.compile("<(?:\\w+:)?contributor\\b[^>]*>\\s*" + JxOrigin.NAME + "\\s*</");
    private static final Pattern STYLE = Pattern.compile("(?i)<style[^>]*>\\s*(?:<!\\[CDATA\\[\\s*)?/\\*\\s*" + JxOrigin.BY + "\\s*\\*/");
    private static final Pattern SHEET = Pattern.compile("^\\s*(?:@charset[^;]*;\\s*)?/\\*\\s*" + JxOrigin.BY + "\\s*\\*/");

    private static int count(Pattern mark, String in) { return mark.matcher(in).find() ? 1 : 0; }

    private static List<Mark> pdf(Path file) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(file.toFile())) {
            String producer = pdf.getDocumentInformation().getProducer();        // a tool that edits the file may add its name to it
            int points = 0, pieces = 0, n = pdf.getNumberOfPages();
            for (PDPage page : pdf.getPages()) {
                if (point(page)) points++;
                COSDictionary data = page.getCOSObject().getCOSDictionary(COSName.getPDFName("PieceInfo"));
                if (data != null && data.containsKey(COSName.getPDFName(JxOrigin.TAG))) pieces++;
            }
            return List.of(new Mark("properties", producer != null && producer.contains(JxOrigin.NAME) ? 1 : 0, 1),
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
            boolean ocd = zip.entry(OCDVocab.MEMBERS + "meta.json") != null;     // its pages are its format's, and carry no mark
            for (ZipEntry e : zip.entries()) {
                String name = e.getName();
                if (!name.matches(".*\\.(?:opf|x?html?|css)") || ocd && OCDVocab.isPageMember(name)) continue;
                String text = new String(zip.bytes(e), StandardCharsets.UTF_8);
                if (name.endsWith(".opf")) named += count(META, text) + count(CONTRIBUTOR, text);
                else if (name.endsWith(".css")) { ofSheets++; sheets += count(SHEET, text); }
                else { ofPages++; pages += count(META, text); }
            }
        }
        List<Mark> marks = new ArrayList<>(List.of(new Mark("package", named, 2), new Mark("pages", pages, ofPages)));
        if (ofSheets > 0) marks.add(new Mark("style sheets", sheets, ofSheets));
        return marks;
    }
}
