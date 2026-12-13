/*
 * ReflowBench — the reflow measured before the model's pass is built (the plan's step 2).
 *
 * Five arms on the same pages, scored against the same truth:
 *   engine   the reflow today: the engine's HTML of the page (HtmlWriter), no model.
 *   image    a model writes the page's HTML from the page IMAGE alone.
 *   aligned  a model is given the image AND the page's text blocks with their ids; it writes HTML whose
 *            block elements name the ids they hold (data-ref), and the bench ALIGNS it on the text layer:
 *            the words are the PDF's (a model's word survives only where the text layer is a doubtful OCR
 *            word), a formula's MathML is kept only when its symbols are the page's glyphs, every block is
 *            placed once (its words shared out among every element the model made of it: the cells of one
 *            line, two paragraphs of one block — gate ALIGN), and a page the model covers under half falls
 *            back to the engine's.
 *   aiview   a model is given the page's AI VIEW alone — one line per text line: its id, its place on a 0–100
 *            grid, its style (the book's style table, sent once per book), its text with the marks the engine
 *            knows (**bold**, *italic*, $maths$, ^{raised}, _{lowered}, |x| a column gap), a picture or a drawing
 *            one line, the page's rules — and answers a TREE over ids, one node per line (Tree.PROMPT: h1–h6,
 *            p, ul/ol/li, fig/cap, tbl with rows as word ranges of a line, eq with LaTeX, code, note, skip;
 *            refs b7, b7.2, b7.2:3-9). It never writes the page's words: the bench writes them from the ids,
 *            refuses a line naming an unknown id, uses a word once, puts back what it left out, and falls back
 *            to the engine's page under half covered. The view is kept in <out>/html/<page>.aiview.txt.
 *            Each block's first line carries the engine's decision: =h2 GIVEN (the document's tags, or a heading
 *            its bookmarks name: the model writes it as given, and the bench holds it — a heading the model
 *            makes where the bookmarks give them all is a paragraph), ~li a GUESS from the layout (the model's
 *            to keep or correct). A page wholly given, with no formula and no picture, is not asked. An answer
 *            is keyed by the tree prompt's fingerprint: a new prompt asks again, the old answers stay.
 *   formulas the engine's own pass (assist.FormulaPass) on the aiview arm's answer — the same question, so the
 *            same recorded answer: only its displayed formulas (eq) are taken, each kept only where it names whole
 *            lines, its LaTeX is written as MathML and it draws the glyphs of those lines and no other; the rest is
 *            the engine's page. A page with no maths font is not asked. Refusals are printed and kept in
 *            <out>/html/<page>.formulas.<model>.refused.txt.
 *   aiview-crops  the same, plus crops at 150 dpi of the regions an image is irreplaceable for (the pictures
 *            and drawings, a block with a line mostly in a maths font), each named by the block it covers. That is the
 *            prototype of the chain's alignment (step 3); its rules are measured here first.
 *
 * The corpus is public and fetched on the first run: py-pdf/sample-files at a pinned commit (GeoTopo, a
 * pdfLaTeX textbook, 117 pages of mathematics in German; a two-column LaTeX article; a tagged PDF), the
 * engine's own overview (doc/typst/jexter.typ — a tagged Typst PDF with tables, figures and code, built
 * when `typst` is on the PATH), and a SCAN made here from two of those pages (rotated, noisy, JPEG), read
 * by the OCR engine bound from the environment (JEXTER_OCR), or with --ocr=claude by the first model through the
 * engine's TranscriptOcr (the boxes found in the picture, the model's lines laid on them; without one the scan is skipped; an engine that fails
 * stops the conversion and the bench says why, one that reads no word leaves the scan out of the scores).
 * The arms never see the tags (ignoreTags): a tagged PDF's own tags are its truth.
 *
 * What each page is scored on:
 *   words    recall and precision of the page's words (NFKC, letters and digits) against its text layer,
 *            running heads and feet left out — a word lost, a word invented or changed;
 *   order    of the matched words, the share in the true order (LCS): the tag tree's order for a tagged
 *            PDF, the content stream's for the others (pdfLaTeX writes in reading order: «stream»);
 *   headings recall and precision against the outline's titles (untagged) or the heading tags (tagged);
 *   tables   <table> elements, against the table tags when the PDF has them;
 *   symbols  the share of the page's math characters (Greek, operators, super/subscripts, letterlike
 *            symbols) still in the output — what « Rⁿ → Rn » and a lost ≠ cost; <math> elements counted;
 *   cost     the model's input and output tokens and the seconds it took (--price turns tokens into money).
 *
 * Every model answer is written to <out>/answers/ and REUSED on the next run, so a run is paid once and
 * can be replayed and re-scored for free (--replay refuses to call the model at all; --fresh asks again).
 *
 *   java -Xmx3g -cp "_artifacts/sugarcube-jexter.jar:lib/*" .claude/skills/sugarcube-jexter/scripts/ReflowBench.java \
 *        [--out=_artifacts/reflow-bench] [--models=claude-sonnet-5-5,claude-haiku-5-5] [--arms=engine,image,aligned,aiview,aiview-crops,formulas]
 *        [--only=geotopo,scan] [--replay] [--fresh] [--price=<in $/Mtok>,<out $/Mtok>] [--ocr=claude]
 *   (the key: ANTHROPIC_API_KEY; on Windows the classpath separator is ';')
 */
import sugarcube.jexter.Conversion;
import sugarcube.jexter.assist.FormulaPass;
import sugarcube.jexter.assist.Tree;
import sugarcube.jexter.bind.OcrEngines;
import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxJson;
import sugarcube.jexter.core.JxRect;
import sugarcube.jexter.core.JxStringer;
import sugarcube.jexter.ocd.analysis.Furniture;
import sugarcube.jexter.ocd.model.*;
import sugarcube.jexter.ocd.render.OCDRenderer;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static sugarcube.jexter.assist.PageView.*;

public class ReflowBench {

    // ── the corpus ─────────────────────────────────────────────────────────────────────────────────────
    static final String SAMPLES = "https://raw.githubusercontent.com/py-pdf/sample-files/ef81aaf7595f8662f063375a9cd5cb6671ffb295/";

    /** A source PDF and the pages benched (1-based): chosen for what is hard — a table of contents, prose
     *  with formulas, dense mathematics, figures with labels, diagrams, a two-column page, a table, code. */
    record Source(String name, String file, String url, int[] pages, boolean tagged) {}

    static final List<Source> SOURCES = List.of(
            new Source("geotopo", "GeoTopo.pdf", SAMPLES + "009-pdflatex-geotopo/GeoTopo.pdf", new int[]{4, 13, 29, 35, 43, 68, 106}, false),
            new Source("multicolumn", "multicolumn.pdf", SAMPLES + "026-latex-multicolumn/multicolumn.pdf", new int[]{1, 2, 3}, false),
            new Source("tagged", "tagged.pdf", SAMPLES + "030-tagged-pdf/tagged.pdf", new int[]{1, 2, 3}, true),
            new Source("overview", "overview.pdf", null, new int[]{2, 5, 8, 11, 12}, true));

    /** The scan: these source pages, photographed — its truth is theirs. */
    static final String[][] SCAN = {{"multicolumn", "1"}, {"geotopo", "29"}};

    static final double COVERAGE_FLOOR = 0.5;   // a model answer covering less of the page's words is not used

    // ── options ────────────────────────────────────────────────────────────────────────────────────────
    static Path out;
    static List<String> models = List.of("claude-sonnet-5-5");
    static Set<String> arms = new LinkedHashSet<>(List.of("engine", "image", "aligned"));
    static Set<String> only = Set.of();
    static boolean replay, fresh;
    static String ocrBy = "";                                  // --ocr=claude: the scan read by the first model, through TranscriptOcr
    static double[] price;
    static String apiKey = System.getenv("ANTHROPIC_API_KEY");

    public static void main(String[] args) throws Exception {
        out = Path.of("_artifacts/reflow-bench");
        for (String a : args) {
            String v = a.contains("=") ? a.substring(a.indexOf('=') + 1) : "";
            if (a.startsWith("--out=")) out = Path.of(v);
            else if (a.startsWith("--models=")) models = List.of(v.split(","));
            else if (a.startsWith("--arms=")) arms = new LinkedHashSet<>(List.of(v.split(",")));
            else if (a.startsWith("--only=")) only = Set.of(v.split(","));
            else if (a.equals("--replay")) replay = true;
            else if (a.equals("--fresh")) fresh = true;
            else if (a.startsWith("--ocr=")) ocrBy = v;
            else if (a.startsWith("--price=")) price = Arrays.stream(v.split(",")).mapToDouble(Double::parseDouble).toArray();
            else { System.err.println("unknown argument " + a); System.exit(2); }
        }
        for (String d : List.of("corpus", "ocd", "answers", "html", "pages")) Files.createDirectories(out.resolve(d));
        var log = java.util.logging.Logger.getLogger("");   // a page set's dropped references and PDFBox's missing glyph names are expected
        log.setLevel(java.util.logging.Level.SEVERE);
        for (var h : log.getHandlers()) h.setLevel(java.util.logging.Level.SEVERE);
        if (apiKey == null && !replay) System.out.println("- no ANTHROPIC_API_KEY: the model arms use the recorded answers only");
        if (ocrBy.equals("claude")) {                          // the engine finds the boxes, the model reads the words
            String model = models.get(0);
            sugarcube.jexter.core.OcrClient.bind(new sugarcube.jexter.imageimport.TranscriptOcr("claude:" + model, (img, lang) -> transcribe(model, img)));
        } else if (!ocrBy.isEmpty()) { System.err.println("--ocr=" + ocrBy + ": only claude (else JEXTER_OCR decides)"); System.exit(2); }
        var bound = OcrEngines.bindFromEnv();
        boolean ocr = bound != null;
        if (ocr) System.out.println("- OCR engine: " + bound.engine() + (ocrBy.isEmpty() ? " (JEXTER_OCR=" + System.getenv("JEXTER_OCR") + ")" : " (--ocr=" + ocrBy + ")"));

        // the truth of every page any item needs, keyed "source:page"
        Map<String, Truth> truths = new HashMap<>();
        List<Item> items = new ArrayList<>();
        Map<String, File> pdfs = new HashMap<>();
        for (Source s : SOURCES) {
            File pdf = fetch(s);
            if (pdf == null) continue;
            pdfs.put(s.name, pdf);
            boolean wanted = only.isEmpty() || only.contains(s.name);
            boolean scanned = (only.isEmpty() || only.contains("scan")) && Arrays.stream(SCAN).anyMatch(x -> x[0].equals(s.name));
            if (!wanted && !scanned) continue;
            System.out.println("- " + s.name + ": truth");
            OCDDocument truthDoc = Conversion.load(pdf, ConvertOptions.fromMap(Map.of()));
            try (PDDocument pdd = Loader.loadPDF(pdf)) {
                Set<Integer> pages = new TreeSet<>();
                if (wanted) for (int p : s.pages) pages.add(p);
                for (String[] x : SCAN) if (scanned && x[0].equals(s.name)) pages.add(Integer.parseInt(x[1]));
                for (int p : pages) truths.put(s.name + ":" + p, truth(truthDoc, pdd, p, s.tagged));
            }
            if (!wanted) continue;
            File ocd = ocd(s.name, pdf);
            for (int p : s.pages) items.add(new Item(s.name + "-p" + p, ocd, p, truths.get(s.name + ":" + p)));
        }
        if (only.isEmpty() || only.contains("scan")) {
            if (!ocr) System.out.println("- scan skipped: no OCR engine bound (JEXTER_OCR=tesseract, or --ocr=claude)");
            else if (!pdfs.keySet().containsAll(Arrays.stream(SCAN).map(x -> x[0]).toList())) System.out.println("- scan skipped: its sources are missing");
            else {
                File zip = makeScan(pdfs);
                File ocd = null;
                try { ocd = ocd("scan", zip); }
                catch (java.io.IOException e) { System.out.println("- scan left out: " + e.getMessage()); }   // a failing engine stops the conversion, said
                long read = ocd == null ? 0 : Conversion.load(ocd, ConvertOptions.fromMap(Map.of())).pages().stream()
                        .flatMap(OCDPage::texts).filter(t -> t.text() != null && !t.text().isBlank()).count();
                if (ocd != null && read == 0) System.out.println("- scan left out: " + bound.engine() + " answered, and read no word");
                if (read > 0) {
                    System.out.println("- scan: " + bound.engine() + " read " + read + " runs"
                            + (bound instanceof sugarcube.jexter.imageimport.TranscriptOcr t ? ", " + t.unplaced() + " transcript lines the picture did not take" : ""));
            if (bound instanceof sugarcube.jexter.imageimport.TranscriptOcr t) for (String l : t.leftOut()) System.out.println("    - left out: " + l);
                    for (int i = 0; i < SCAN.length; i++)
                        items.add(new Item("scan-p" + (i + 1), ocd, i + 1, truths.get(SCAN[i][0] + ":" + SCAN[i][1])));
                }
            }
        }

        List<Result> results = new ArrayList<>();
        Map<File, OCDDocument> loaded = new HashMap<>();
        Map<File, Map<String, String>> styles = new HashMap<>();   // the book's style table, built once
        for (Item it : items) {
            OCDDocument doc = loaded.computeIfAbsent(it.ocd, f -> { try { return Conversion.load(f, ConvertOptions.fromMap(Map.of())); } catch (Exception e) { throw new RuntimeException(e); } });
            List<Block> blocks = blocks(doc, it.page - 1);
            byte[] png = png(doc, it.page - 1);
            Files.write(out.resolve("pages/" + it.id() + ".png"), png);
            String engine = engineHtml(it);
            if (arms.contains("engine")) results.add(result(it, "engine", "-", engine, null, null));
            View view = arms.contains("aiview") || arms.contains("aiview-crops") || arms.contains("formulas") ? view(doc, it.page - 1, blocks, styles.computeIfAbsent(it.ocd, f -> styles(doc))) : null;
            List<Crop> crops = arms.contains("aiview-crops") ? crops(doc, it.page - 1, blocks) : List.of();
            if (view != null) Files.writeString(out.resolve("html/" + it.id() + ".aiview.txt"), view.text());
            for (String model : models) {
                for (String arm : List.of("aiview", "aiview-crops")) {
                    if (!arms.contains(arm)) continue;
                    if (!view.ask()) {                                 // every decision given: nothing to ask, the engine's page
                        results.add(result(it, arm, model, engine, new Answer(engine, 0, 0, 0, false), new Aligned(engine, 1, false, 0, 0, 0, 0, 0, true)));
                        continue;
                    }
                    String text = "Style table of the book:\n" + styleTable(styles.get(it.ocd)) + "\nThe page:\n" + view.text()
                            + (arm.equals("aiview-crops") && !crops.isEmpty() ? CROPS_NOTE : "");
                    String key = it.id() + "." + arm + "." + model + "." + Tree.FINGERPRINT;   // a new prompt is asked again, the old answers kept
                    Answer a = ask(key, model, Tree.PROMPT, 4000L, arm.equals("aiview") ? List.of() : crops, text);
                    if (a != null) Files.writeString(out.resolve("answers/" + key + ".tree.txt"), a.html);
                    Aligned al = a == null ? null : tree(a.html, view, engine);
                    results.add(result(it, arm, model, al == null ? null : al.html, a, al));
                }
                if (arms.contains("formulas")) results.add(formulas(it, model, engine, view));
                if (arms.contains("image")) {
                    Answer a = ask(it.id() + ".image." + model, model, png, IMAGE_PROMPT);
                    results.add(result(it, "image", model, a == null ? null : a.html, a, null));
                }
                if (arms.contains("aligned")) {
                    Answer a = ask(it.id() + ".aligned." + model, model, png, ALIGNED_PROMPT + payload(blocks));
                    Aligned al = a == null ? null : align(a.html, blocks, engine);
                    results.add(result(it, "aligned", model, al == null ? null : al.html, a, al));
                }
            }
        }
        report(results);
    }

    record Item(String id, File ocd, int page, Truth truth) {}

    // ── corpus: fetch, build, photograph ───────────────────────────────────────────────────────────────

    static File fetch(Source s) throws Exception {
        File f = out.resolve("corpus/" + s.file).toFile();
        if (f.isFile() && f.length() > 0) return f;
        if (s.url == null) {   // the overview, built from this repository
            try {
                Process p = new ProcessBuilder("typst", "compile", "doc/typst/jexter.typ", f.getPath(), "--root", ".")
                        .redirectErrorStream(true).start();
                String log = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                if (p.waitFor() == 0 && f.isFile()) return f;
                System.out.println("- " + s.name + " skipped: typst said " + log.strip().lines().findFirst().orElse("?"));
            } catch (java.io.IOException e) {
                System.out.println("- " + s.name + " skipped: no typst on the PATH");
            }
            return null;
        }
        System.out.println("- fetch " + s.url);
        HttpResponse<byte[]> r = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()
                .send(HttpRequest.newBuilder(URI.create(s.url)).build(), HttpResponse.BodyHandlers.ofByteArray());
        if (r.statusCode() != 200) { System.out.println("- " + s.name + " skipped: HTTP " + r.statusCode()); return null; }
        Files.write(f.toPath(), r.body());
        return f;
    }

    /** The model the arms read: the source converted to an OCD-EPUB by THIS engine, its tags ignored. */
    static File ocd(String name, File src) throws Exception {
        File f = out.resolve("ocd/" + name + ".ocd.epub").toFile();
        System.out.println("- " + name + ": to OCD");
        Files.write(f.toPath(), Conversion.convert(Files.readAllBytes(src.toPath()), "ocd",
                Map.of("ignoreTags", "true")).bytes());
        return f;
    }

    /** A page picture read by {@code model}, its printed lines (TranscriptOcr.PROMPT); recorded and replayed by the
     *  picture's own fingerprint, like every answer. */
    static List<String> transcribe(String model, byte[] picture) throws java.io.IOException {
        try {
            BufferedImage im = sugarcube.jexter.core.JxRaster.decode(picture, "the picture");
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(im, "png", png);
            String id = String.format("%08x", Arrays.hashCode(picture)) + String.format("%08x", sugarcube.jexter.imageimport.TranscriptOcr.PROMPT.hashCode());
            Answer a = ask("ocr." + model + "." + id, model, sugarcube.jexter.imageimport.TranscriptOcr.PROMPT, 8000L,
                    List.of(new Crop(null, png.toByteArray())), "The page.");
            if (a == null) throw new java.io.IOException("no recorded transcript for this picture (run without --replay, with the key)");
            return List.of(a.html.split("\\R"));
        } catch (java.io.IOException e) { throw e; }
        catch (Exception e) { throw new java.io.IOException(e.getMessage(), e); }
    }

    /** The scan: each source page drawn at 200 dpi in grey, turned 0.4°, given sensor noise and saved as a
     *  JPEG — a page set (FORMAT §A6) the engine reads by OCR. Seeded: the same scan every run. */
    static File makeScan(Map<String, File> pdfs) throws Exception {
        File f = out.resolve("corpus/scan.zip").toFile();
        if (f.isFile()) return f;
        Random noise = new Random(7);
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(f.toPath()))) {
            z.putNextEntry(new ZipEntry("pages.json"));
            StringBuilder json = new StringBuilder("{\"pages\":[");
            for (int i = 0; i < SCAN.length; i++) json.append(i == 0 ? "" : ",").append("{\"file\":\"").append(i + 1).append(".jpg\",\"dpi\":200}");
            z.write(json.append("]}").toString().getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i < SCAN.length; i++) {
                BufferedImage page;
                try (PDDocument d = Loader.loadPDF(pdfs.get(SCAN[i][0]))) {
                    page = new PDFRenderer(d).renderImageWithDPI(Integer.parseInt(SCAN[i][1]) - 1, 200, ImageType.GRAY);
                }
                BufferedImage shot = new BufferedImage(page.getWidth(), page.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
                Graphics2D g = shot.createGraphics();
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, shot.getWidth(), shot.getHeight());
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.rotate(Math.toRadians(0.4), shot.getWidth() / 2.0, shot.getHeight() / 2.0);
                g.drawImage(page, 0, 0, null);
                g.dispose();
                var r = shot.getRaster();
                for (int y = 0; y < shot.getHeight(); y++)
                    for (int x = 0; x < shot.getWidth(); x++)
                        r.setSample(x, y, 0, Math.max(0, Math.min(255, r.getSample(x, y, 0) - 14 + (int) Math.round(noise.nextGaussian() * 9))));
                z.putNextEntry(new ZipEntry((i + 1) + ".jpg"));
                z.write(jpeg(shot, 0.75f));
            }
        }
        return f;
    }

    static byte[] jpeg(BufferedImage im, float quality) throws Exception {
        ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam p = w.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(quality);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream o = new MemoryCacheImageOutputStream(b)) {
            w.setOutput(o);
            w.write(null, new IIOImage(im, null, null), p);
        }
        w.dispose();
        return b.toByteArray();
    }

    /** The page as the model sees it: its long side near 1568 px. */
    static byte[] png(OCDDocument doc, int pi) throws Exception {
        JxRect mb = doc.page(pi).mediaBox();
        double dpi = 1568 / (Math.max(mb.width(), mb.height()) / 72);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        ImageIO.write(OCDRenderer.render(doc.page(pi), doc, dpi), "png", b);
        return b.toByteArray();
    }

    // ── the truth ──────────────────────────────────────────────────────────────────────────────────────

    /** @param orderKind « tags » or « stream »; headings null where the PDF says nothing; tables −1 likewise. */
    record Truth(List<String> bag, List<String> order, String orderKind, List<String> headings, int tables, Set<Integer> symbols) {}

    static Truth truth(OCDDocument d, PDDocument pdd, int page, boolean tagged) throws Exception {
        int pi = page - 1;
        List<String> bag = new ArrayList<>();
        Set<Integer> symbols = new TreeSet<>();
        for (Block b : blocks(d, pi)) {
            bag.addAll(words(b.text()));
            b.raw().codePoints().filter(ReflowBench::isMath).forEach(symbols::add);
        }
        OCDStructure pdf = d.structures().stream().filter(s -> s.source() == OCDStructure.Source.PDF).findFirst().orElse(null);
        if (tagged && pdf != null) {
            OCDIndex ix = OCDIndex.of(d);
            List<String> leaves = new ArrayList<>(), heads = new ArrayList<>();
            int[] tables = {0};
            walkTags(pdf.root(), pi, ix, leaves, heads, tables);
            List<String> order = new ArrayList<>();
            for (String l : leaves) order.addAll(words(l));
            return new Truth(bag, order, "tags", heads, tables[0], symbols);
        }
        PDFTextStripper st = new PDFTextStripper();
        st.setSortByPosition(false);
        st.setStartPage(page);
        st.setEndPage(page);
        List<String> heads = null;
        if (pdd.getDocumentCatalog().getDocumentOutline() != null) {
            heads = new ArrayList<>();
            outline(pdd, pdd.getDocumentCatalog().getDocumentOutline(), pi, heads);
        }
        return new Truth(bag, words(st.getText(pdd)), "stream", heads, -1, symbols);
    }

    static void walkTags(OCDStructNode s, int pi, OCDIndex ix, List<String> leaves, List<String> heads, int[] tables) {
        if (!touches(s, pi)) return;
        if (s.type() == OCDStructNode.Type.TABLE) tables[0]++;
        if (s.type() == OCDStructNode.Type.HEADING) heads.add(ix.text(s, pi));
        if (!s.hasBlockChild()) {
            String t = ix.text(s, pi);
            if (!t.isBlank()) leaves.add(t);
            return;
        }
        for (OCDStructNode c : s.children()) walkTags(c, pi, ix, leaves, heads, tables);
    }

    static boolean touches(OCDStructNode s, int pi) {
        for (OCDStructNode.Ref r : s.refs()) if (r.page() == pi) return true;
        for (OCDStructNode c : s.children()) if (touches(c, pi)) return true;
        return false;
    }

    static void outline(PDDocument pdd, PDOutlineNode node, int pi, List<String> heads) throws Exception {
        for (PDOutlineItem it : node.children()) {
            var dest = it.findDestinationPage(pdd);
            if (dest != null && pdd.getPages().indexOf(dest) == pi && it.getTitle() != null) heads.add(it.getTitle());
            outline(pdd, it, pi, heads);
        }
    }

    /** A character a formula is made of: an operator, a Greek or letterlike symbol, a super- or subscript, an arrow. */
    static boolean isMath(int c) {
        if (c < 0x80) return false;
        int t = Character.getType(c);
        Character.UnicodeBlock b = Character.UnicodeBlock.of(c);
        return t == Character.MATH_SYMBOL || b == Character.UnicodeBlock.GREEK || b == Character.UnicodeBlock.SUPERSCRIPTS_AND_SUBSCRIPTS
                || b == Character.UnicodeBlock.LETTERLIKE_SYMBOLS || b == Character.UnicodeBlock.ARROWS
                || b == Character.UnicodeBlock.MATHEMATICAL_OPERATORS || b == Character.UnicodeBlock.MATHEMATICAL_ALPHANUMERIC_SYMBOLS
                || b == Character.UnicodeBlock.SUPPLEMENTAL_MATHEMATICAL_OPERATORS || c == 0xB2 || c == 0xB3 || c == 0xB9 || c == 0xD7;
    }


    static String payload(List<Block> blocks) {
        StringBuilder b = new StringBuilder();
        for (Block k : blocks) {
            b.append(k.id()).append(" · ").append(k.kind()).append(" · ").append(k.box()[0]).append(',').append(k.box()[1]).append(',')
             .append(k.box()[2]).append(',').append(k.box()[3]).append(" · ").append(k.size()).append(" · ")
             .append(k.bold() ? "b" : "").append(k.italic() ? "i" : "").append(k.mathFont() ? "m" : "").append(k.bold() || k.italic() || k.mathFont() ? "" : "-")
             .append(" · ").append(k.raw().isEmpty() ? "" : k.text()).append('\n');
        }
        return b.toString();
    }


    /** The regions an image is irreplaceable for: the pictures and drawings, and the blocks with a line mostly
     *  in a maths font (a formula the text layer flattens). Each crop names the blocks it covers. */
    record Crop(String covers, byte[] png) {}

    static List<Crop> crops(OCDDocument d, int pi, List<Block> blocks) throws Exception {
        List<Crop> out = new ArrayList<>();
        JxRect mb = d.page(pi).mediaBox();
        BufferedImage page = OCDRenderer.render(d.page(pi), d, CROP_DPI);
        double k = CROP_DPI / 72;
        for (Block b : blocks) {
            boolean hard = !b.kind().equals("text");
            if (!hard) for (List<OCDText> ln : linesOf(b.nodes())) {
                int all = 0, maths = 0;
                for (OCDText t : ln) { all += t.strippedLength(); if (isMathFont(d.font(t.fontId()))) maths += t.strippedLength(); }
                if (all > 0 && maths >= 0.4 * all) { hard = true; break; }
            }
            if (!hard || out.size() >= MAX_CROPS) continue;
            JxRect r = b.nodes().get(0).bounds();
            for (OCDNode n : b.nodes()) r = union(r, n.bounds());
            int x0 = (int) Math.max(0, (r.minX() - mb.minX() - 4) * k), y0 = (int) Math.max(0, (mb.maxY() - r.maxY() - 4) * k);
            int x1 = (int) Math.min(page.getWidth(), (r.maxX() - mb.minX() + 4) * k), y1 = (int) Math.min(page.getHeight(), (mb.maxY() - r.minY() + 4) * k);
            if (x1 - x0 < 8 || y1 - y0 < 8) continue;
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(page.getSubimage(x0, y0, x1 - x0, y1 - y0), "png", png);
            out.add(new Crop(b.id(), png.toByteArray()));
        }
        return out;
    }

    static final double CROP_DPI = 150;   // 72 is too small for an index, 100 the floor for text
    static final int MAX_CROPS = 12;

    static final String CROPS_NOTE = "\nThe images are crops of the page, each named by the blocks it covers: read the formulas, "
            + "the tables and the drawings there.\n";

    // ── the formulas arm: the engine's FormulaPass on the aiview answer ──────────────────────────────────

    /** The engine's own formula pass ({@link FormulaPass}) on the page: asked as the aiview arm asks — the same
     *  question, so its recorded answer is the one replayed — and read back by the engine, which keeps a formula
     *  only where the page's glyphs prove it. The page's HTML is the engine's, its structure the pass's. A page
     *  with no maths font is not asked. */
    static Result formulas(Item it, String model, String engine, View view) throws Exception {
        OCDDocument doc = Conversion.load(it.ocd(), ConvertOptions.fromMap(Map.of()));
        int pi = it.page() - 1;
        if (!hasMathFont(doc, pi))
            return result(it, "formulas", model, engine, new Answer(engine, 0, 0, 0, false), new Aligned(engine, 1, false, 0, 0, 0, 0, 0, true));
        FormulaPass pass = new FormulaPass(doc);
        FormulaPass.Request q = pass.request(pi);
        String asked = "Style table of the book:\n" + styleTable(styles(doc)) + "\nThe page:\n" + view.text();
        if (!q.prompt().equals(asked) || !q.system().equals(Tree.PROMPT))
            System.out.println("  ! " + it.id() + ": the pass's question is not the aiview arm's — its recorded answer does not answer it");
        Answer a = ask(it.id() + ".aiview." + model + "." + Tree.FINGERPRINT, model, q.system(), 4000L, List.of(), q.prompt());
        if (a == null) return result(it, "formulas", model, null, null, null);
        FormulaPass.Outcome o = pass.apply(Map.of(pi, a.html), model);
        StringBuilder said = new StringBuilder();
        for (FormulaPass.Refusal r : o.refused()) said.append(r.why()).append("  ").append(r.latex()).append('\n');
        if (!o.refused().isEmpty()) {
            Files.writeString(out.resolve("html/" + it.id() + ".formulas." + model + ".refused.txt"), said.toString());
            for (FormulaPass.Refusal r : o.refused()) System.out.println("  - " + it.id() + ": refused, " + r.why());
        }
        String html = new String(Conversion.convert(doc, "html", Map.of("pages", String.valueOf(it.page()))).bytes(), StandardCharsets.UTF_8);
        return result(it, "formulas", model, html, a, new Aligned(html, 1, false, o.kept(), o.refused().size(), 0, 0));
    }

    // ── the tree: an aiview answer read back as HTML over the page's ids (the engine's Tree) ─────────────

    /** The tree read back over the page's ids: HTML with the page's own words (what the scoring reads), what was
     *  refused, and how much of the page it placed. Words it left out come back after the node that holds the
     *  word before them. */
    static Aligned tree(String answer, View v, String engineHtml) {
        Tree.Read read = Tree.read(answer, v);
        int formulas = 0;
        for (Tree.Node r : read.roots()) formulas += formulas(r);
        if (read.coverage() < COVERAGE_FLOOR) return new Aligned(engineHtml, read.coverage(), true, formulas, read.refused(), 0, 0);
        int overruled = 0;                                    // the givens hold: the model's word never beats the document's own
        for (Tree.Node r : read.roots()) overruled += Tree.enforce(r, v);
        // put back what was left out, after the top-level node holding the word before it
        int back = 0;
        Map<String, Integer> rootOf = new HashMap<>();
        for (int r = 0; r < read.roots().size(); r++) for (String key : read.roots().get(r).allKeys()) rootOf.put(key, r);
        Map<Integer, List<String>> after = new TreeMap<>();
        int at = -1;
        for (ViewLine l : v.lines().values())
            for (int i = 1; i <= l.words().size(); i++) {
                String key = l.id() + ":" + i;
                if (rootOf.containsKey(key)) { at = rootOf.get(key); continue; }
                after.computeIfAbsent(at, x -> new ArrayList<>()).add(l.words().get(i - 1));
                back++;
            }
        StringBuilder html = new StringBuilder();
        if (after.containsKey(-1)) html.append("<p data-src=\"unplaced\">").append(esc(String.join(" ", after.get(-1)))).append("</p>\n");
        for (int r = 0; r < read.roots().size(); r++) {
            html(read.roots().get(r), html, v);
            if (after.containsKey(r)) html.append("<p data-src=\"unplaced\">").append(esc(String.join(" ", after.get(r)))).append("</p>\n");
        }
        return new Aligned(html.toString(), read.coverage(), false, formulas, read.refused(), read.twice(), back, overruled, false);
    }

    static int formulas(Tree.Node n) {
        int f = n.type.equals("eq") && !n.latex.isEmpty() ? 1 : 0;
        for (Tree.Node k : n.kids) f += formulas(k);
        return f;
    }

    static String said(List<String> keys, View v) { return esc(Tree.words(keys, v)); }

    /** A node as the HTML the scoring reads: the page's own words, in the model's structure. */
    static void html(Tree.Node n, StringBuilder b, View v) {
        switch (n.type) {
            case "skip" -> { }
            case "ul", "ol" -> { b.append('<').append(n.type).append(">\n"); for (Tree.Node k : n.kids) html(k, b, v); b.append("</").append(n.type).append(">\n"); }
            case "li" -> { b.append("<li>").append(said(n.keys, v)); for (Tree.Node k : n.kids) html(k, b, v); b.append("</li>\n"); }
            case "fig" -> {
                b.append("<figure>");
                if (!n.keys.isEmpty()) b.append("<span data-labels>").append(said(n.keys, v)).append("</span>");
                for (Tree.Node k : n.kids) if (k.type.equals("cap")) b.append("<figcaption>").append(said(k.keys, v)).append("</figcaption>"); else html(k, b, v);
                b.append("</figure>\n");
            }
            case "tbl" -> {
                b.append("<table>\n");
                int r = 0;
                for (Tree.Node row : n.kids) {
                    String cell = r++ < n.head ? "th" : "td";
                    b.append("<tr>");
                    if (row.type.equals("row")) for (Tree.Node c : row.kids) b.append('<').append(cell).append('>').append(said(c.keys, v)).append("</").append(cell).append('>');
                    else for (List<String> c : row.cells) b.append('<').append(cell).append('>').append(said(c, v)).append("</").append(cell).append('>');
                    b.append("</tr>\n");
                }
                b.append("</table>\n");
            }
            case "eq" -> counted(b, "<math display=\"block\" data-latex=\"" + esc(n.latex) + "\">", said(n.keys, v), "</math>");
            case "code" -> counted(b, "<pre>", said(n.keys, v), "</pre>");
            case "note" -> counted(b, "<aside>", said(n.keys, v), "</aside>");
            case "cap" -> counted(b, "<p>", said(n.keys, v), "</p>");
            case "row", "cell" -> { }
            default -> { counted(b, "<" + n.type + ">", said(n.keys, v), "</" + n.type + ">"); for (Tree.Node k : n.kids) html(k, b, v); }
        }
    }

    static void counted(StringBuilder b, String open, String words, String close) {
        if (!words.isEmpty()) b.append(open).append(words).append(close).append('\n');
    }

    // ── the engine's arm ───────────────────────────────────────────────────────────────────────────────

    static String engineHtml(Item it) throws Exception {
        OCDDocument d = Conversion.load(it.ocd, ConvertOptions.fromMap(Map.of()));
        String html = new String(Conversion.convert(d, "html", Map.of("pages", String.valueOf(it.page))).bytes(), StandardCharsets.UTF_8);
        Files.writeString(out.resolve("html/" + it.id() + ".engine.html"), html);
        return html;
    }

    // ── the model's arms ───────────────────────────────────────────────────────────────────────────────

    static final String SYSTEM = """
            You turn one page of a document into semantic HTML for a reflowable e-book.
            Answer with HTML only: the content of the body — no <html>, <head> or <body>, no CSS, no class or style \
            attribute, no comment, no code fence.
            Use h1–h6, p, ul/ol/li, table with thead/tbody/tr/th/td (colspan, rowspan), figure/figcaption, blockquote, \
            pre/code, aside for a footnote, em, strong, sup, sub, and MathML <math> for EVERY formula, inline ones too \
            (display="block" for a displayed one).
            Follow the order a person reads in. Leave out running heads, running feet and page numbers.
            Keep the document's words exactly: never summarise, translate, correct or complete them.
            A picture or a diagram becomes a <figure> with its caption; the words drawn inside a diagram go in that \
            figure, in one <span data-labels>, in any order.""";

    static final String IMAGE_PROMPT = "The page is the image.";

    static final String ALIGNED_PROMPT = """
            The page is the image. Its text layer follows: the blocks in the order the engine read them (that order \
            may be wrong), one per line — id · kind · box x0,y0,x1,y1 on a 0–1000 grid from the top left · font size · \
            b bold, i italic, m math font · text. Running heads, feet and page numbers are already removed.
            On every element that holds text (h1–h6, p, li, td, th, figcaption, caption, pre, aside, a displayed <math>, \
            the <span data-labels> of a figure) put data-ref with the ids of the blocks it holds, in reading order. \
            Use every id once. A block holding two things (a heading run into its paragraph) goes with the first.
            The text layer's words are checked against yours: copy them, but write a formula as MathML from the image \
            (the layer flattens it: « Rn » for Rⁿ).

            """;

    record Answer(String html, long in, long outTokens, long ms, boolean truncated) {}

    /** The model's answer for this key, from <out>/answers/ when it was asked before. */
    static Answer ask(String key, String model, byte[] png, String text) throws Exception {
        return ask(key, model, SYSTEM, 16000L, png == null ? List.of() : List.of(new Crop(null, png)), text);
    }

    /** The same over a system prompt of its own and any number of images, each led by a line naming what it covers
     *  ({@link Crop#covers}; none for the whole page); the text last. */
    static Answer ask(String key, String model, String system, long maxTokens, List<Crop> images, String text) throws Exception {
        Path file = out.resolve("answers/" + key + ".json");
        if (!Files.isRegularFile(file) || fresh) {
            if (replay || apiKey == null) return null;
            JxStringer content = new JxStringer().obj()
                    .str("model", model).num("max_tokens", maxTokens).str("system", system)
                    .arr("messages").obj().str("role", "user").arr("content");
            for (Crop c : images) {
                if (c.covers() != null) content.obj().str("type", "text").str("text", "Crop of " + c.covers() + ":").end();
                content.obj().str("type", "image").obj("source").str("type", "base64").str("media_type", "image/png")
                       .str("data", Base64.getEncoder().encodeToString(c.png())).end().end();
            }
            String body = content.obj().str("type", "text").str("text", text).end().end().end().end().end().toString();
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();
            for (int attempt = 0; ; attempt++) {
                long t0 = System.nanoTime();
                HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("https://api.anthropic.com/v1/messages"))
                        .timeout(Duration.ofMinutes(10)).header("content-type", "application/json")
                        .header("x-api-key", apiKey).header("anthropic-version", "2023-06-01")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
                long ms = (System.nanoTime() - t0) / 1_000_000;
                if (r.statusCode() == 200) {
                    Files.writeString(file, "{\"ms\":" + ms + ",\"response\":" + r.body() + "}");
                    System.out.println("- asked " + key + " (" + ms / 1000.0 + " s)");
                    break;
                }
                boolean again = r.statusCode() == 429 || r.statusCode() == 529 || r.statusCode() >= 500;
                if (!again || attempt == 4) throw new IllegalStateException(key + ": HTTP " + r.statusCode() + " " + r.body());
                Thread.sleep((long) (5000 * Math.pow(2, attempt)));
            }
        }
        Map<String, Object> saved = JxJson.asObj(JxJson.parse(Files.readString(file)));
        Map<String, Object> resp = JxJson.obj(saved, "response");
        StringBuilder html = new StringBuilder();
        for (Object c : JxJson.arr(resp, "content")) {
            Map<String, Object> m = JxJson.asObj(c);
            if ("text".equals(JxJson.str(m, "type"))) html.append(JxJson.str(m, "text"));
        }
        Map<String, Object> usage = JxJson.obj(resp, "usage");
        return new Answer(unfence(html.toString()), JxJson.lng(usage, "input_tokens"), JxJson.lng(usage, "output_tokens"),
                JxJson.lng(saved, "ms"), "max_tokens".equals(JxJson.str(resp, "stop_reason")));
    }

    static String unfence(String s) {
        s = s.strip();
        if (s.startsWith("```")) s = s.substring(s.indexOf('\n') + 1);
        if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        return s.strip();
    }

    // ── the alignment (prototype of step 3) ────────────────────────────────────────────────────────────

    record Aligned(String html, double coverage, boolean fallback, int mathKept, int mathRefused, int modelWords, int placed,
                   int overruled, boolean unasked) {
        Aligned(String html, double coverage, boolean fallback, int mathKept, int mathRefused, int modelWords, int placed) {
            this(html, coverage, fallback, mathKept, mathRefused, modelWords, placed, 0, false);
        }
    }

    static Aligned align(String modelHtml, List<Block> blocks, String engineHtml) {
        El root = parse(modelHtml);
        Map<String, Block> byId = new LinkedHashMap<>();
        for (Block b : blocks) byId.put(b.id(), b);
        // the elements that hold text: a data-ref with no data-ref inside. A block may have several holders — the
        // cells the model set on one line of the page, two paragraphs the engine kept in one block: its words are
        // shared out among them (share). Given to its first holder alone, the others came out empty.
        List<El> holders = new ArrayList<>();
        Map<String, List<El>> holderOf = new LinkedHashMap<>();
        for (El e : root.all()) {
            if (!e.attrs.containsKey("data-ref") || e.all().stream().anyMatch(c -> c != e && c.attrs.containsKey("data-ref"))) continue;
            List<Block> refs = new ArrayList<>();
            for (String id : e.attrs.get("data-ref").trim().split("[\\s,]+"))
                if (byId.containsKey(id) && !refs.contains(byId.get(id))) { holderOf.computeIfAbsent(id, k -> new ArrayList<>()).add(e); refs.add(byId.get(id)); }
            e.refs = refs;
            holders.add(e);
        }
        Map<El, Map<Block, List<Tok>>> shares = new IdentityHashMap<>();
        for (var h : holderOf.entrySet()) {
            Block b = byId.get(h.getKey());
            List<List<Tok>> parts = share(b, h.getValue());
            for (int i = 0; i < parts.size(); i++) shares.computeIfAbsent(h.getValue().get(i), k -> new IdentityHashMap<>()).put(b, parts.get(i));
        }
        for (El e : holders) {
            List<Tok> source = new ArrayList<>();
            for (Block b : e.refs) source.addAll(shares.getOrDefault(e, Map.of()).getOrDefault(b, List.of()));
            e.source = source;
        }
        int total = 0, covered = 0;
        for (Block b : blocks) {
            int n = words(b.text()).size();
            total += n;
            if (holderOf.containsKey(b.id())) covered += n;
        }
        double coverage = total == 0 ? 1 : covered / (double) total;
        if (coverage < COVERAGE_FLOOR) return new Aligned(engineHtml, coverage, true, 0, 0, 0, 0);

        int[] counts = new int[3];   // maths kept, maths refused, model words kept
        for (El e : holders) rebuild(e, counts);
        // a block the model left out is placed after the holder of the block before it
        int placed = 0;
        El previous = null;
        for (Block b : blocks) {
            if (holderOf.containsKey(b.id())) { previous = holderOf.get(b.id()).getLast(); continue; }
            if (b.text().isEmpty()) continue;
            El p = new El("p", Map.of("data-ref", b.id(), "data-src", "unplaced"));
            p.kids.add(b.text());
            if (previous == null) { root.kids.add(0, p); p.parent = root; }
            else { El par = previous.parent; par.kids.add(par.kids.indexOf(previous) + 1, p); p.parent = par; }
            previous = p;
            placed++;
        }
        return new Aligned(root.html(), coverage, false, counts[0], counts[1], counts[2], placed);
    }

    record Tok(String surface, String key, double confidence) {}

    /** {@code b}'s words shared out among its holders, in order: each word goes to the holder whose own word it
     *  matches (a longest common subsequence over the holders' words, read one after the other); a word no holder
     *  wrote goes with the word before it (the first ones with the first matched). One holder takes them all. */
    static List<List<Tok>> share(Block b, List<El> holders) {
        List<Tok> source = new ArrayList<>();
        for (String w : b.text().split("\\s+")) if (!w.isEmpty()) source.add(tok(w, b.doubtful()));
        List<List<Tok>> parts = new ArrayList<>();
        for (int i = 0; i < holders.size(); i++) parts.add(new ArrayList<>());
        if (holders.size() == 1) { parts.get(0).addAll(source); return parts; }
        List<String> model = new ArrayList<>();
        List<Integer> owner = new ArrayList<>();
        for (int h = 0; h < holders.size(); h++) {
            List<Object> items = new ArrayList<>();
            collectItems(holders.get(h), items);
            for (Object o : items) if (o instanceof Tok t && !t.key.isEmpty()) { model.add(t.key); owner.add(h); }
        }
        List<Integer> keyed = new ArrayList<>();                     // index in source of each word with a key
        for (int i = 0; i < source.size(); i++) if (!source.get(i).key.isEmpty()) keyed.add(i);
        int[] match = lcsMatch(model, keyed.stream().map(i -> source.get(i).key).toList());
        int[] to = new int[source.size()];
        Arrays.fill(to, -1);
        for (int m = 0; m < match.length; m++) if (match[m] >= 0) to[keyed.get(match[m])] = owner.get(m);
        int first = 0;
        for (int t : to) if (t >= 0) { first = t; break; }
        for (int i = 0, last = first; i < source.size(); i++) {
            if (to[i] < 0) to[i] = last; else last = to[i];
            parts.get(to[i]).add(source.get(i));
        }
        return parts;
    }

    /** The holder's words become the text layer's, in the model's structure: matched words are the layer's,
     *  the layer's words the model left out come back where they stood, the model's own words are dropped —
     *  except over a run of doubtful OCR words; a formula stays MathML when its symbols are the page's glyphs,
     *  and the flattened words it replaces go. */
    static void rebuild(El e, int[] counts) {
        List<Tok> source = e.source;                                 // the holder's share of its blocks' words
        StringBuilder glyphs = new StringBuilder();
        for (Block b : e.refs) glyphs.append(Normalizer.normalize(b.raw(), Normalizer.Form.NFKC)).append(b.text());
        Set<Integer> glyphSet = new HashSet<>();
        glyphs.codePoints().forEach(glyphSet::add);
        // the model's items, in order: its words, and its formulas
        List<Object> items = new ArrayList<>();
        collectItems(e, items);
        Set<Integer> mathChars = new HashSet<>();
        for (Iterator<Object> it = items.iterator(); it.hasNext(); ) {
            if (!(it.next() instanceof El m)) continue;
            String t = Normalizer.normalize(m.text(), Normalizer.Form.NFKC);
            boolean ok = t.codePoints().filter(c -> !Character.isWhitespace(c) && "()[]{},.;:=+-−·/|".indexOf(c) < 0).allMatch(glyphSet::contains);
            if (ok) { counts[0]++; t.codePoints().forEach(mathChars::add); }
            else { counts[1]++; it.remove(); }
        }
        List<Tok> model = new ArrayList<>();
        for (Object o : items) if (o instanceof Tok t && !t.key.isEmpty()) model.add(t);
        List<Tok> keyed = source.stream().filter(t -> !t.key.isEmpty()).toList();
        int[] match = lcsMatch(model.stream().map(Tok::key).toList(), keyed.stream().map(Tok::key).toList());   // model index → keyed index
        Map<Tok, Integer> pos = new IdentityHashMap<>();
        for (int i = 0; i < source.size(); i++) pos.put(source.get(i), i);

        List<Object> kids = new ArrayList<>();
        List<Object> pending = new ArrayList<>();   // since the last matched word: model words and formulas
        int[] from = {0};
        int mi = 0;
        for (Object o : items) {
            if (o instanceof Tok t && !t.key.isEmpty()) {
                int k = match[mi++];
                if (k < 0) { pending.add(t); continue; }
                int at = pos.get(keyed.get(k));
                flush(source, from[0], at, pending, mathChars, kids, counts);
                kids.add(source.get(at).surface);
                from[0] = at + 1;
            } else if (o instanceof El) pending.add(o);
        }
        flush(source, from[0], source.size(), pending, mathChars, kids, counts);
        e.kids.clear();
        for (int i = 0; i < kids.size(); i++) {
            if (i > 0) e.kids.add(" ");
            Object k = kids.get(i);
            if (k instanceof El c) c.parent = e;
            e.kids.add(k);
        }
    }

    /** The gap between two matched words: the layer's words come back, unless a kept formula stands for them
     *  (their characters are the formula's), or they are all doubtful OCR words and the model read the gap. */
    static void flush(List<Tok> source, int from, int to, List<Object> pending, Set<Integer> mathChars, List<Object> kids, int[] counts) {
        List<Tok> gap = source.subList(from, to);
        boolean formula = pending.stream().anyMatch(El.class::isInstance);
        List<Tok> modelWords = pending.stream().filter(Tok.class::isInstance).map(Tok.class::cast).toList();
        List<Tok> gapWords = gap.stream().filter(t -> !t.key.isEmpty()).toList();   // punctuation has no confidence of its own
        boolean doubtful = !gapWords.isEmpty() && !modelWords.isEmpty() && gapWords.stream().allMatch(t -> t.confidence < LOW_CONFIDENCE);
        if (doubtful) {
            for (Tok t : modelWords) {
                El s = new El("span", Map.of("data-src", "model"));
                s.kids.add(t.surface);
                kids.add(s);
                counts[2]++;
            }
        } else {
            for (Tok t : gap) {
                boolean explained = formula && Normalizer.normalize(t.surface, Normalizer.Form.NFKC).codePoints()
                        .allMatch(c -> mathChars.contains(c) || "()[]{},.;:=+-−·/|".indexOf(c) >= 0);
                if (!explained) kids.add(t.surface);
            }
        }
        for (Object o : pending) if (o instanceof El m) kids.add(m);
        pending.clear();
    }

    static void collectItems(El e, List<Object> items) {
        for (Object k : e.kids) {
            if (k instanceof String s) { for (String w : s.split("\\s+")) if (!w.isEmpty()) items.add(tok(w, Map.of())); }
            else if (k instanceof El c) { if (c.tag.equals("math")) items.add(c); else collectItems(c, items); }
        }
    }

    static Tok tok(String surface, Map<String, Double> doubtful) {
        String key = String.join("", words(surface));
        return new Tok(surface, key, doubtful.getOrDefault(key, 1.0));
    }

    /** For each element of {@code a}, the index in {@code b} it is matched to by a longest common subsequence, or −1. */
    static int[] lcsMatch(List<String> a, List<String> b) {
        int n = a.size(), m = b.size();
        int[][] L = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--)
            for (int j = m - 1; j >= 0; j--)
                L[i][j] = a.get(i).equals(b.get(j)) ? L[i + 1][j + 1] + 1 : Math.max(L[i + 1][j], L[i][j + 1]);
        int[] match = new int[n];
        Arrays.fill(match, -1);
        for (int i = 0, j = 0; i < n && j < m; ) {
            if (a.get(i).equals(b.get(j))) { match[i++] = j++; }
            else if (L[i + 1][j] >= L[i][j + 1]) i++;
            else j++;
        }
        return match;
    }

    static int lcs(List<String> a, List<String> b) {
        int[] prev = new int[b.size() + 1], cur = new int[b.size() + 1];
        for (int i = a.size() - 1; i >= 0; i--) {
            for (int j = b.size() - 1; j >= 0; j--)
                cur[j] = a.get(i).equals(b.get(j)) ? prev[j + 1] + 1 : Math.max(prev[j], cur[j + 1]);
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[0];
    }

    // ── scoring ────────────────────────────────────────────────────────────────────────────────────────

    record Result(String item, String arm, String model, boolean answered, double recall, double precision, double order,
                  String orderKind, Double headRecall, Double headPrecision, int tables, int tablesTruth, Double symbols,
                  int maths, long in, long outTokens, long ms, boolean truncated, Aligned aligned,
                  int lists, int items, int captions, int heads, int headsTruth) {}

    static Result result(Item it, String arm, String model, String html, Answer a, Aligned al) throws Exception {
        if (html == null) return new Result(it.id(), arm, model, false, 0, 0, 0, "", null, null, 0, 0, null, 0, 0, 0, 0, false, null, 0, 0, 0, 0, 0);
        if (!arm.equals("engine")) Files.writeString(out.resolve("html/" + it.id() + "." + arm + "." + model + ".html"), html);
        El root = parse(html);
        El body = root.find("body");
        El scope = body != null ? body : root;
        String text = scope.readText();
        List<String> words = words(text);
        Truth t = it.truth;
        int common = common(words, t.bag);
        int orderCommon = common(words, t.order);
        double order = orderCommon == 0 ? 0 : lcs(words, t.order) / (double) orderCommon;
        List<String> heads = scope.all().stream().filter(e -> e.tag.matches("h[1-6]")).map(El::readText).toList();
        Double hr = null, hp = null;
        if (t.headings != null && !t.headings.isEmpty()) {
            hr = t.headings.stream().filter(h -> heads.stream().anyMatch(x -> same(h, x))).count() / (double) t.headings.size();
            hp = heads.isEmpty() ? 0.0 : heads.stream().filter(x -> t.headings.stream().anyMatch(h -> same(h, x))).count() / (double) heads.size();
        }
        int tables = (int) scope.all().stream().filter(e -> e.tag.equals("table")).count();
        int maths = (int) scope.all().stream().filter(e -> e.tag.equals("math") || e.tag.equals("svg") && "formula".equals(e.attrs.get("class"))).count();
        Set<Integer> present = new HashSet<>();
        text.codePoints().forEach(present::add);
        scope.text().codePoints().forEach(present::add);       // a formula's symbols are in its MathML, its alttext the page's words
        Double symbols = t.symbols.isEmpty() ? null : t.symbols.stream().filter(present::contains).count() / (double) t.symbols.size();
        StringBuilder lostSym = new StringBuilder();             // what a score below 100 % is made of, said by name
        t.symbols.stream().filter(c -> !present.contains(c)).forEach(c -> lostSym.append(' ').appendCodePoint(c).append(String.format("U+%04X", c)));
        if (!lostSym.isEmpty()) System.out.println("  - " + it.id() + " " + arm + ": symbols missing:" + lostSym);
        if (it.id().startsWith("scan")) {                        // an OCR's words: the page's words the output does not have
            Map<String, Integer> have = new HashMap<>();
            for (String w : words) have.merge(w, 1, Integer::sum);
            List<String> lost = new ArrayList<>();
            for (String w : t.bag) if (have.merge(w, -1, Integer::sum) < 0) lost.add(w);
            if (!lost.isEmpty()) System.out.println("  - " + it.id() + " " + arm + ": " + lost.size() + " words lost: " + String.join(" ", lost.subList(0, Math.min(40, lost.size()))));
            Map<String, Integer> truthHas = new HashMap<>();
            for (String w : t.bag) truthHas.merge(w, 1, Integer::sum);
            List<String> added = new ArrayList<>();                 // read otherwise: a word misspelt shows here and above
            for (String w : words) if (truthHas.merge(w, -1, Integer::sum) < 0) added.add(w);
            if (!added.isEmpty()) System.out.println("  - " + it.id() + " " + arm + ": " + added.size() + " words not on the page: " + String.join(" ", added.subList(0, Math.min(40, added.size()))));
        }
        return new Result(it.id(), arm, model, true, t.bag.isEmpty() ? 1 : common / (double) t.bag.size(),
                words.isEmpty() ? 0 : common / (double) words.size(), order, t.orderKind, hr, hp, tables, t.tables, symbols, maths,
                a == null ? 0 : a.in, a == null ? 0 : a.outTokens, a == null ? 0 : a.ms, a != null && a.truncated, al,
                (int) scope.all().stream().filter(e -> e.tag.equals("ul") || e.tag.equals("ol")).count(),
                (int) scope.all().stream().filter(e -> e.tag.equals("li")).count(),
                (int) scope.all().stream().filter(e -> e.tag.equals("figcaption")).count(),
                heads.size(), t.headings == null ? -1 : t.headings.size());
    }

    static int common(List<String> a, List<String> b) {
        Map<String, Integer> m = new HashMap<>();
        for (String s : b) m.merge(s, 1, Integer::sum);
        int n = 0;
        for (String s : a) { Integer c = m.get(s); if (c != null && c > 0) { n++; m.put(s, c - 1); } }
        return n;
    }

    /** Two headings are the same when their words are, or one holds the other and is at least 60 % of it. */
    static boolean same(String a, String b) {
        String x = String.join(" ", words(a)).toLowerCase(Locale.ROOT), y = String.join(" ", words(b)).toLowerCase(Locale.ROOT);
        if (x.isEmpty() || y.isEmpty()) return false;
        if (x.equals(y)) return true;
        String shorter = x.length() < y.length() ? x : y, longer = x.length() < y.length() ? y : x;
        return longer.contains(shorter) && shorter.length() >= 0.6 * longer.length();
    }


    // ── the report ─────────────────────────────────────────────────────────────────────────────────────

    static void report(List<Result> results) throws Exception {
        JxStringer j = new JxStringer().arr();
        for (Result r : results) {
            j.obj().str("item", r.item).str("arm", r.arm).str("model", r.model).bool("answered", r.answered)
             .num("recall", r.recall).num("precision", r.precision).num("order", r.order).str("orderTruth", r.orderKind);
            if (r.headRecall != null) j.num("headRecall", r.headRecall).num("headPrecision", r.headPrecision);
            j.num("tables", (long) r.tables).num("tablesTruth", (long) r.tablesTruth);
            if (r.symbols != null) j.num("symbols", r.symbols);
            j.num("lists", (long) r.lists).num("items", (long) r.items).num("captions", (long) r.captions)
             .num("headings", (long) r.heads).num("headingsTruth", (long) r.headsTruth);
            j.num("maths", (long) r.maths).num("inTokens", r.in).num("outTokens", r.outTokens).num("ms", r.ms).bool("truncated", r.truncated);
            if (r.aligned != null) j.num("coverage", r.aligned.coverage).bool("fallback", r.aligned.fallback)
                    .num("mathKept", (long) r.aligned.mathKept).num("mathRefused", (long) r.aligned.mathRefused)
                    .num("modelWords", (long) r.aligned.modelWords).num("placed", (long) r.aligned.placed);
            j.end();
        }
        Files.writeString(out.resolve("results.json"), j.end().toString());

        StringBuilder md = new StringBuilder("# Reflow bench\n\nOne row per arm and source: the mean over its pages.\n\n");
        md.append("| source | arm | model | pages | words R | words P | order | headings R/P | headings (truth) | lists / items | captions | tables (truth) | symbols | formulas | tokens in/out a page | s a page |")
          .append(price == null ? "" : " $ a page |").append(" notes |\n");
        md.append("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|").append(price == null ? "" : "---|").append("---|\n");
        Map<String, List<Result>> rows = new LinkedHashMap<>();
        for (Result r : results) {
            rows.computeIfAbsent(r.item.replaceAll("-p\\d+$", "") + "\u0000" + r.arm + "\u0000" + r.model, k -> new ArrayList<>()).add(r);
            rows.computeIfAbsent("all\u0000" + r.arm + "\u0000" + r.model, k -> new ArrayList<>()).add(r);
        }
        rows.entrySet().stream().sorted(Comparator.comparingInt((Map.Entry<String, List<Result>> e) -> e.getKey().startsWith("all\u0000") ? 1 : 0)).forEach(e -> {
            String[] k = e.getKey().split("\u0000");
            List<Result> rs = e.getValue().stream().filter(r -> r.answered).toList();
            if (rs.isEmpty()) { md.append("| ").append(k[0]).append(" | ").append(k[1]).append(" | ").append(k[2]).append(" | 0 | no answer recorded |\n"); return; }
            double in = mean(rs, r -> (double) r.in), o = mean(rs, r -> (double) r.outTokens);
            long fallbacks = rs.stream().filter(r -> r.aligned != null && r.aligned.fallback).count();
            long truncated = rs.stream().filter(r -> r.truncated).count();
            int refused = rs.stream().mapToInt(r -> r.aligned == null ? 0 : r.aligned.mathRefused).sum();
            int placed = rs.stream().mapToInt(r -> r.aligned == null ? 0 : r.aligned.placed).sum();
            boolean tree = k[1].startsWith("aiview");
            int twice = rs.stream().mapToInt(r -> r.aligned == null ? 0 : r.aligned.modelWords).sum();
            int overruled = rs.stream().mapToInt(r -> r.aligned == null ? 0 : r.aligned.overruled).sum();
            long unasked = rs.stream().filter(r -> r.aligned != null && r.aligned.unasked).count();
            String notes = (fallbacks > 0 ? fallbacks + " fell back " : "") + (truncated > 0 ? truncated + " truncated " : "")
                    + (refused > 0 ? refused + (tree ? " lines refused " : " formulas refused ") : "")
                    + (placed > 0 ? placed + (tree ? " words put back " : " blocks placed ") : "")
                    + (tree && twice > 0 ? twice + " words named twice " : "")
                    + (overruled > 0 ? overruled + " overruled by a given " : "") + (unasked > 0 ? unasked + " pages not asked " : "");
            md.append("| ").append(k[0]).append(" | ").append(k[1]).append(" | ").append(k[2]).append(" | ").append(rs.size())
              .append(" | ").append(pct(mean(rs, Result::recall))).append(" | ").append(pct(mean(rs, Result::precision)))
              .append(" | ").append(pct(mean(rs, Result::order)))
              .append(" | ").append(opt(rs, Result::headRecall)).append(" / ").append(opt(rs, Result::headPrecision))
              .append(" | ").append(rs.stream().mapToInt(Result::heads).sum()).append(" (")
              .append(rs.stream().allMatch(r -> r.headsTruth < 0) ? "?" : String.valueOf(rs.stream().mapToInt(r -> Math.max(0, r.headsTruth)).sum())).append(")")
              .append(" | ").append(rs.stream().mapToInt(Result::lists).sum()).append(" / ").append(rs.stream().mapToInt(Result::items).sum())
              .append(" | ").append(rs.stream().mapToInt(Result::captions).sum())
              .append(" | ").append(rs.stream().mapToInt(Result::tables).sum()).append(" (")
              .append(rs.stream().allMatch(r -> r.tablesTruth < 0) ? "?" : String.valueOf(rs.stream().mapToInt(r -> Math.max(0, r.tablesTruth)).sum())).append(")")
              .append(" | ").append(opt(rs, Result::symbols)).append(" | ").append(rs.stream().mapToInt(Result::maths).sum())
              .append(" | ").append(k[1].equals("engine") ? "-" : Math.round(in) + " / " + Math.round(o))
              .append(" | ").append(k[1].equals("engine") ? "-" : String.format(Locale.ROOT, "%.1f", mean(rs, r -> r.ms / 1000.0)));
            if (price != null) md.append(" | ").append(k[1].equals("engine") ? "-" : String.format(Locale.ROOT, "%.4f", (in * price[0] + o * price[1]) / 1e6));
            md.append(" | ").append(notes.strip()).append(" |\n");
        });
        md.append("\nOrder truth: the tag tree for a tagged PDF, the content stream for the others. ")
          .append("Headings: the outline's titles or the heading tags; - where the page has none. ")
          .append("Headings (truth): every heading written, against the outline's titles or heading tags — a theorem label made a heading counts against precision. ")
          .append("Lists, captions, formulas (MathML or drawn): what each arm writes, counted (the truth has none). ")
          .append("Symbols: the page's math characters still in the output. Answers: ").append(out.resolve("answers")).append('\n');
        Files.writeString(out.resolve("report.md"), md);
        System.out.println(md);
    }

    static double mean(List<Result> rs, java.util.function.ToDoubleFunction<Result> f) { return rs.stream().mapToDouble(f).average().orElse(0); }

    static String opt(List<Result> rs, java.util.function.Function<Result, Double> f) {
        var v = rs.stream().map(f).filter(Objects::nonNull).mapToDouble(Double::doubleValue).toArray();
        return v.length == 0 ? "-" : pct(Arrays.stream(v).average().orElse(0));
    }

    static String pct(double v) { return Math.round(v * 100) + " %"; }

    // ── a small tolerant HTML reader: enough for the engine's HTML and a model's ───────────────────────

    static final Pattern TAG = Pattern.compile("<!--.*?-->|<!\\[CDATA\\[.*?]]>|<![^>]*>|<\\?[^>]*>|<(/?)([A-Za-z][A-Za-z0-9:-]*)((?:\\s+[^\\s=>/]+(?:\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+))?)*)\\s*(/?)>", Pattern.DOTALL);
    static final Pattern ATTR = Pattern.compile("([^\\s=>/]+)(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+)))?");
    static final Set<String> VOID = Set.of("br", "img", "hr", "meta", "link", "input", "col", "wbr", "source", "mspace", "none", "mprescripts");
    static final Set<String> SKIP = Set.of("head", "style", "script", "title");
    static final Set<String> INLINE = Set.of("a", "em", "strong", "b", "i", "u", "sup", "sub", "span", "code", "small", "mark", "abbr", "cite", "q", "s");

    static final class El {
        final String tag;
        final Map<String, String> attrs;
        final List<Object> kids = new ArrayList<>();
        El parent;
        List<Block> refs = List.of();
        List<Tok> source = List.of();                                  // its share of the words of the blocks it names

        El(String tag, Map<String, String> attrs) { this.tag = tag; this.attrs = new LinkedHashMap<>(attrs); }

        List<El> all() {
            List<El> l = new ArrayList<>();
            l.add(this);
            for (Object k : kids) if (k instanceof El e) l.addAll(e.all());
            return l;
        }

        El find(String t) { return all().stream().filter(e -> e.tag.equals(t)).findFirst().orElse(null); }

        /** Its raw text, as written. */
        String text() {
            StringBuilder b = new StringBuilder();
            for (Object k : kids) b.append(k instanceof El e ? e.text() : (String) k);
            return b.toString();
        }

        /** Its text as read: blocks apart, inline marks and a formula's parts joined (mo spaced). */
        String readText() {
            StringBuilder b = new StringBuilder();
            read(b);
            return b.toString().replaceAll("\\s+", " ").strip();
        }

        private void read(StringBuilder b) {
            if (SKIP.contains(tag)) return;
            if (tag.equals("math") && attrs.containsKey("alttext")) { b.append(' ').append(attrs.get("alttext")).append(' '); return; }   // the page's own words for it
            if (tag.equals("svg") && attrs.containsKey("aria-label")) { b.append(' ').append(attrs.get("aria-label")).append(' '); return; }   // a formula drawn: its words
            boolean apart = !INLINE.contains(tag) && !(inMath() && !tag.equals("mo") && !tag.equals("math"));
            if (apart) b.append(' ');
            for (Object k : kids) {
                if (k instanceof El e) e.read(b);
                else b.append(inMath() ? ((String) k).strip() : (String) k);
            }
            if (apart) b.append(' ');
        }

        private boolean inMath() {
            for (El e = this; e != null; e = e.parent) if (e.tag.equals("math")) return true;
            return false;
        }

        String html() {
            StringBuilder b = new StringBuilder();
            write(b);
            return b.toString();
        }

        private void write(StringBuilder b) {
            boolean root = tag.equals("#root");
            if (!root) {
                b.append('<').append(tag);
                attrs.forEach((k, v) -> b.append(' ').append(k).append("=\"").append(esc(v)).append('"'));
                b.append('>');
            }
            for (Object k : kids) { if (k instanceof El e) e.write(b); else b.append(esc((String) k)); }
            if (!root && !VOID.contains(tag)) b.append("</").append(tag).append('>');
        }
    }

    static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }

    static El parse(String html) {
        El root = new El("#root", Map.of()), cur = root;
        Matcher m = TAG.matcher(html);
        int at = 0;
        while (m.find()) {
            if (m.start() > at) { String t = decode(html.substring(at, m.start())); if (!t.isEmpty()) cur.kids.add(t); }
            at = m.end();
            if (m.group(2) == null) continue;   // a comment, a doctype, CDATA
            String tag = m.group(2).toLowerCase(Locale.ROOT);
            if (tag.contains(":")) tag = tag.substring(tag.indexOf(':') + 1);   // m:math
            if (m.group(1).equals("/")) {
                for (El e = cur; e != root; e = e.parent) if (e.tag.equals(tag)) { cur = e.parent; break; }
                continue;
            }
            Map<String, String> attrs = new LinkedHashMap<>();
            Matcher a = ATTR.matcher(m.group(3));
            while (a.find()) {
                String v = a.group(2) != null ? a.group(2) : a.group(3) != null ? a.group(3) : a.group(4) != null ? a.group(4) : "";
                attrs.put(a.group(1).toLowerCase(Locale.ROOT), decode(v));
            }
            El e = new El(tag, attrs);
            e.parent = cur;
            cur.kids.add(e);
            if (!VOID.contains(tag) && m.group(4).isEmpty()) cur = e;
        }
        if (at < html.length()) { String t = decode(html.substring(at)); if (!t.isEmpty()) cur.kids.add(t); }
        return root;
    }

    static final Map<String, String> ENTITIES = Map.of("amp", "&", "lt", "<", "gt", ">", "quot", "\"", "apos", "'", "nbsp", "\u00a0",
            "shy", "\u00ad", "ndash", "–", "mdash", "—", "hellip", "…");

    static String decode(String s) {
        if (s.indexOf('&') < 0) return s;
        Matcher m = Pattern.compile("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);").matcher(s);
        StringBuilder b = new StringBuilder();
        while (m.find()) {
            String g = m.group(1);
            String r = g.startsWith("#x") ? Character.toString(Integer.parseInt(g.substring(2), 16))
                     : g.startsWith("#") ? Character.toString(Integer.parseInt(g.substring(1)))
                     : ENTITIES.getOrDefault(g, m.group());
            m.appendReplacement(b, Matcher.quoteReplacement(r));
        }
        return m.appendTail(b).toString();
    }
}
