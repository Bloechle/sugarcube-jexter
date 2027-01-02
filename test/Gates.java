// Gates — the engine's functional gate: every check, over every PDF given, in one JVM. CI runs it on push.
//
//   REPRO     same input converted twice is byte-identical, for every target (pin SOURCE_DATE_EPOCH).
//   ROUTE     pdf -> md == pdf -> ocd -> md: the logical projection must not depend on the route (html is not
//             gated: a baked picture is encoded again after a re-read — same page, other bytes).
//   STABLE    write(read(x)) == x, byte for byte. A drift is a diagnosis away: run ContainerDiff.
//   MODEL     read(write(m)) == m field by field, and paint order kept. Bytes agree when a field is
//             written wrong and read back wrong the same way; this is the gate that sees it.
//   TIERS     readMembers / readPage / pageCount give what read gives, page for page.
//   NAV       every bookmark and internal link lands where PDFBox resolves it (names and GoTo included); the
//             fixed EPUB's nav and NCX and a written PDF's outline are the source's bookmarks as written (title,
//             nesting, page), and the default nav (navPerPage) reaches every page.
//   TAGS      a tagged PDF's tree lands as the author wrote it, by STANDARD type, no content claimed twice —
//             and a tree that marks little of the text (a layout program's skeleton, a few tagged objects)
//             is no structure at all: the page is read as untagged; a page the tree says nothing of (an annex merged
//             in afterwards) is given back to it, its words read (tagged_half).
//   PIXELS    the model paints what PDFBox paints (< 1 % of a page off), and the direct renderer agrees
//             with the model's render (< 0.25 %): a gap there is lost in the model, not in the painting; and the
//             written PDF (the default, its glyphs as forms) paints the source (< 5 % of the page's ink).
//   FURNITURE running heads and folios stay on the page and out of every structure the writers read — and a
//             section heading at the top of every page, the same words but its number, is no running head;
//             a paragraph the press cut at the foot of a page or of a column reads as one.
//   AGAIN     a second Analysis.run writes the same container, and reading the stages changes nothing.
//   WORDS     a fixture that declares its text reads it word for word and in order: no space glued, none
//             invented, no column read across — and never reads what it paints where no engine shows it
//             (a spread's other half, past the page's edge: once a table of contents read twice). Among them the text
//             that once vanished or ran together: Type 3 fonts as Chrome prints them (text_type3), Korean and the Latin
//             words of a Chinese line (text_cjk_words), a page its producer turned (doc_turned).
//   STRADDLE  no paragraph wraps a paint span another node sits inside (it could not be stored atomically).
//   CLIPS     every clip reference resolves, on the imported model and on the model read back.
//   COPY      a page and its copy project identically, and editing the copy leaves the page alone.
//   DRAWN     every glyph a run paints is reached through its compiled font: the codepoint the text
//             writers emit maps, in the font's own cmap, to that glyph (a ligature drew an « f » and a gap).
//   EDITED    a path a viewer moved (Prism's editor composes the move in front of the page flip)
//             reads back moved — once, it was read back where it started.
//   CELL      a gradient with transparency as a browser writes it (a pattern of one cell, a soft mask in it) is seen
//             where the page puts it.
//   STENCIL   a one-bit picture painted in an ink is stored one bit a pixel, once an ink however many pages draw it,
//             and written back as an /ImageMask.
//   LARGE     the pictures decoded ahead of their page: PDFBox's own pixels, a scan kept at one bit a pixel; a CMYK
//             photograph, set by its profile's table, within a few levels of what the profile says.
//   TONES     the page's colours, by the mean of each block of eight pixels (two fixtures): PIXELS counts a pixel off
//             from 64 levels, and a stencil half as dark was 63 off.
//   LAYERS    a layer switched off is painted and read out by no projection (pdf, epub, md, html), a layer
//             left on by every one — once the clean PDF of a privacy check SHOWED a hidden draft layer, in
//             blue, and every text target read it out.
//   REDACT    once: what a zone removes is gone from every output, with what quotes it (a bookmark, its children kept; an
//             alt, a MathML), a halo and a shadow with their word; the audit sees what a fill, a thick pen or an
//             annotation hides, and nothing that is plain to see: it tells white on white from white on a disc.
//   TRAITS    once: the facts whose loss shows nowhere else (doc_traits), each asserted in what is written: a field whose
//             widget names no page, that it is required and its length; an output intent, a highlight's colour, a dash's phase, a
//             gradient's end, a numbered list;  the program a document was made with, its producer and its date, kept in the PDF.
//   FIGURES   every picture the body shows is a FIGURE of the structure the writers read (a tagged PDF's
//             own tree aside; a panel holding copy is that copy's, no figure), and the reflow book draws each one: a <figure> always holds its <img> —
//             once, 81 of 83 documents with pictures lost every one in the reflowable EPUB.
//             Two drawings, each with its caption, are two figures, the captions text — once they were one picture.
//             The Markdown marks each FIGURE as docling does, <!-- image -->, never a link to nothing (](#)).
//   BOOK      the reflow book is cut in chapters that stand: none is only a heading, none too short to
//             read unless it is the whole book, and its table of contents reaches every heading, nested
//             as the headings are — once a stamp in the margin and half of a wrapped title were chapters.
//   REFLOW    the reflow book says what the page shows: a TeX font's series names its weight (CMBX10 is bold,
//             with no /FontWeight said); a word set in italic or bold inside a line is <em> or <strong>, a
//             figure raised or lowered off the line <sup> or <sub>, words under a URI link an <a> — and a
//             paragraph set wholly in one style marks nothing, a math italic is no emphasis; items set as a list
//             (a marker, a bullet no code names among them, and a gap, a hang or an indent) are a <ul> or an <ol>, a paragraph that only opens on
//             a number is none (and a page selected alone writes no empty list of the pages left out); paragraphs
//             parted by a first-line indent alone are one each (doc_indented: an item's hang, a centred line, a full
//             last line, a page break kept as they are); a printed contents list, a bold line, an italic paragraph, a
//             program, a drop cap keep what they are, and a folio or a plot's tick is not read (doc_reading); an accent
//             set apart joins its letter, and text no code names is drawn; and a line set alone takes no indent (centred, a byline, a
//             date; at an opening, a label) and opens nothing: the text after the title block opens flush; a paragraph set right under or over a figure is its <figcaption>, the text
//             further away stays a paragraph; the nav's page-list leads to every page of the source, in order,
//             each entry to a mark that is in its chapter; what comes before the first bookmark opens the book, a
//             heading's own text comes before the sections nested in it, and a
//             bookmark names its title when the spacer cut a word of it, or when it lands before the page break;
//             a table ruled with thin rules stays text, never a picture that takes its words; a tagged table
//             of contents lists its entries, each with its words. And its look: the reading system keeps size,
//             measure, margins and paper (the sheet sets none of them, no !important, no inline style), every
//             chapter is a chapter section under a root naming its look, language, paragraphs and alignment, the
//             fonts it embeds are declared, faced, say their licence and load, the package says what it offers a reader and that it
//             embeds fonts; a novel's identity (doc_look_book) and a sans book's (doc_chapters) are measured as set,
//             its figures sized against their column, each look embeds its own faces, an unknown look is refused.
//   FIXED     the fixed-layout EPUB is accessible: each page's facsimile is the page's paint, unchanged, hidden from
//             assistive technology, with no link inside it; its text layer holds every block's words on the page in the
//             structure's reading order, no running furniture, each box on the page, every link of the page in the text,
//             never hidden, opened by the page break; each page titled with its number and in its language; the nav's
//             landmarks and page-list; the package claims what the pages hold — conformance (WCAG Level A, never AA,
//             never certified) and textual sufficiency only when every figure is described.
//   FACTS     what the EPUBs tell a reading app (the « jexter: » vocabulary, declared where it is used, never in the OCD-EPUB): the
//             words of each chapter of the reflowable one; the size most pages of the fixed one have and that of each other page, as
//             its viewport says it.
//   ORIGIN    every page of a written PDF, every XHTML member and style sheet of an EPUB, and the metadata of both, carry
//             every mark of origin (core.JxOrigin), and a file jexter did not write reads as unmarked. The command says how many
//             pages are its own, goes on after a file it cannot read, and knows a mark whatever its spaces and quotes.
//   TABLES    a table drawn with rules or bands reads cell by cell, row by row, its merged cells spanning what
//             they span, its header row marked, and reaches Markdown and the reflow book as a table; prose
//             between rules, a boxed paragraph, a fixture with no table: none (no TABLE on any other fixture).
//   HOSTILE   broken and malicious variants of the container: refused with context, or read with a
//             warning — never read in silence, never a leaked file, never an entity expansion, never a
//             nesting left to the stack; a passenger is data under a clean path, never markup, script or a
//             path out of the package; a link leads only to http, https or mailto; and a request naming a
//             file of the engine's machine (ConvertOptions.LOCAL) refused.
//   UA        the tagged PDF (tagged=true, PDF/UA-1) paints what the untagged one paints, pixel for pixel; every
//             painting operator of every page is inside an element's marked content or an artifact; each MCID
//             is used once, its parent-tree entry the element that holds it, each annotation's the element of
//             its OBJR; headings start at H1 and skip no level, a figure and a formula carry an /Alt; the catalog
//             says Marked, a language, a title shown; and the tree read back (TaggedStructureBuilder) is the
//             tree written — the same elements, in the same order, with the same words.
//   BOUNDS    once, not per PDF: a small hostile input costs bounded memory — a zip bomb in a container, a
//             picture declaring 40000² pixels (in a container and in a PDF), a transparency group on a
//             4000-pt page, a cyclic outline and tag tree, a page selection repeating a page 3000 times —
//             and a host whose locale writes its own digits writes the same bytes; one font program named by 3000
//             dictionaries is parsed once, not 3000 times; forms nested so deep that the page never ends are stopped
//             by the host's interrupt.
//
//   CALLER    once: a mistyped option refused on a command line, and what a caller states over the source — a title alone above its chapters (the heuristic's levels), the style rules (styleRoles: the styles target's verdict
//             rebuilds the headings, a rule wins over bookmarks, skip and unnamed styles), the picture settings
//             (imageMaxDpi, imageQuality, 200 dpi / 85 by default: the reading books only), the metadata options reach the OPF of every EPUB (well-formed whatever they hold), the
//             PDF's /Info and the model, and an empty one keeps the source's; detectLinks makes each e-mail and web address written in the
//             text a link (its sentence's punctuation left out), drawn in the fixed EPUB, never doubling a source link.
//   ALIGN     once: the reflow bench's alignment (the skill's ReflowBench, compiled here) shares a block's words
//             out among every element a model made of it — three cells set on one line of the page, two
//             paragraphs the engine kept in one block — never all to the first and nothing to the others; and a
//             tree over ids (the aiview arms) reads back with the page's own words, an unknown id refused, and
//             the engine's given decisions (a bookmarked book's headings) hold over the model's; an answer that
//             starts over is read from its last tree, and a run of lines (b2.1-3) is one ref.
//
//   FORMULA   once: a displayed formula set in a maths font is found by the analysis and drawn in the reflow as
//             the page draws it (an inline SVG, its words its accessible name, declared in the book); a host's
//             formula pass (assist.FormulaPass) asks only the pages set in a maths font, and keeps
//             a model's displayed formula only where the page proves it — whole lines, LaTeX written as MathML,
//             every glyph of the lines drawn as often as the page draws it, none invented — as a FORMULA element in a MODEL structure that
//             keeps the lines' words (no word lost: the reflow writes them as the formula's alttext), survives a
//             container trip, and reaches the reflow book as MathML its manifest declares; a formula inventing a
//             symbol, leaving one out, taking part of a line or written with an unknown command is refused, said.
//
//   ORDER     once: XY-Cut reads a line a formula's wide space cuts in pieces as ONE line, left to right — the left
//             piece's index lowered its box, and on a page of fragments the space passed for a gutter: GeoTopo
//             p. 13 read « → Y eine Abbildung. » before « Seien (X, T_X) … f : X », then the page's fragments
//             between; an uncut region reads row by row, each row left to right.
//
//   READ      once: a transcript (a host's model reading the picture) laid on the picture's own lines and words, each
//             word on its box, a line the picture does not have counted and left out; a failing engine stops the
//             conversion, its reason said; and a picture's words, both readings — invisible over the picture (the picture is the page), or
//             redrawn: each confident word erased from the picture and drawn as selectable text, a doubtful
//             word kept in its pixels, a picture left with no ink dropped; an engine's padded boxes give the
//             size its snug ones give (the words are measured in the picture); the text is set, not pasted: one
//             size a paragraph, one stretch a line, the spacing absorbing the rest; an unknown reading refused.
//
//   node nimbus-jexter.cjs --run=test     the whole run, on any OS: compile src/ and test/, corpus, every gate
//
// With no PDF named, the corpus is written first into target/corpus by Fixtures (PDFBox, nothing else);
// it is produced, so it is never committed. Name PDFs to gate those instead:
//   java -cp "target/test-classes:target/classes:lib/*" Gates a.pdf …   (SOURCE_DATE_EPOCH set; `;` on Windows)

import sugarcube.jexter.Conversion;
import sugarcube.jexter.assist.FormulaPass;
import sugarcube.jexter.assist.PageView;
import sugarcube.jexter.assist.TexMath;
import sugarcube.jexter.cli.Origin;
import sugarcube.jexter.ocd.io.SvgOcdWriter;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDMarkedContentReference;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionGoTo;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxStroke;
import sugarcube.jexter.core.JxTransform;
import sugarcube.jexter.ocd.analysis.Analysis;
import sugarcube.jexter.ocd.io.OCDReader;
import sugarcube.jexter.ocd.io.OCDVocab;
import sugarcube.jexter.ocd.model.*;
import sugarcube.jexter.ocd.render.OCDRenderer;
import sugarcube.jexter.pdfimport.PdfImporter;
import sugarcube.jexter.pdfimport.PdfRenderer;

import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.UnaryOperator;
import java.util.logging.*;
import java.util.zip.*;

public final class Gates {

    private static final String[] TARGETS = { "ocd", "epub", "epub-reflow", "pdf", "html", "md", "svg" };
    private static final double TOLERANCE = 1e-3;        // export precision is 4 decimals
    private static final String PAGE = "page-001.xhtml", FONTS = "pages/fonts.svg";

    private static final List<String> warnings = new ArrayList<>();
    private static String current;          // the PDF being gated, printed once if one of its gates fails
    private static boolean reported;
    private static final Logger READER = Logger.getLogger(OCDReader.class.getName());   // held: JUL keeps loggers weakly
    private static int failed, checks;

    public static void main(String[] args) throws Exception {
        if (System.getenv("SOURCE_DATE_EPOCH") == null) {      // an unpinned clock alone fails REPRO
            System.err.println("SOURCE_DATE_EPOCH is not set - run `node nimbus-jexter.cjs --run=test`, or set it (e.g. 1000000000)");
            System.exit(2);
        }
        captureWarnings();                                     // before the corpus: PDFBox logs while writing it too
        if (args.length == 0) args = corpus();
        Path tmp = Files.createTempDirectory("gates");
        for (String a : args) {
            File pdf = new File(a);
            current = pdf.getName();
            reported = false;
            byte[] src = Files.readAllBytes(pdf.toPath());
            byte[] ocd = to(src, "ocd");
            Path container = tmp.resolve(pdf.getName() + ".ocd.epub");
            Files.write(container, ocd);

            gate("REPRO",    () -> repro(src));
            gate("ROUTE",    () -> Arrays.equals(to(src, "md"), to(ocd, "md"))
                    ? ok() : List.of("routes differ"));
            gate("STABLE",   () -> Arrays.equals(ocd, to(ocd, "ocd")) ? ok() : List.of("drift - ContainerDiff " + container));
            OCDDocument model = PdfImporter.convert(pdf);
            gate("MODEL",    () -> model(model, tmp.resolve(pdf.getName() + ".model.ocd.epub")));
            gate("TIERS",    () -> tiers(container.toFile()));
            gate("NAV",      () -> nav(pdf, model, src));
            gate("TAGS",     () -> tags(pdf, model));
            gate("PIXELS",   () -> pixels(pdf, model));
            gate("FURNITURE",() -> furniture(model));
            gate("WORDS",    () -> words(pdf.getName(), ocd));
            gate("AGAIN",    () -> again(pdf));
            gate("STRADDLE", () -> straddle(model));
            gate("CLIPS",    () -> clips(model, OCDReader.read(container.toFile())));
            if (current.equals("vector_idle_clips.pdf")) gate("CLIPS", () -> {
                long cut = model.page(0).nodes().filter(n -> n.clipId() != null).count();
                List<String> bad = new ArrayList<>();
                if (model.page(0).clips().size() != 13 || cut != 14) bad.add(model.page(0).clips().size() + " clips round " + cut + " nodes, expected the twelve tiles' own and the one that cuts, round its two");
                String page = member(Conversion.convert(Files.readAllBytes(pdf.toPath()), "epub", Map.of()).bytes(), "page-001.xhtml");
                int drawn = page.split("<clipPath ", -1).length - 1, round = page.split("clip-path=\"", -1).length - 1;
                if (drawn != 1 || round != 2) bad.add("the EPUB's page states " + drawn + " clips round " + round + " nodes, expected the one that cuts, round its two");
                return bad;
            });
            gate("COPY",     () -> copies(OCDReader.read(container.toFile())));
            gate("DRAWN",    () -> drawn(model));
            gate("EDITED",   () -> edited(ocd, tmp));
            gate("LAYERS",   () -> layers(src, model));
            if (current.equals("tagged_doubled.pdf")) gate("DOUBLED", () -> model.page(0).texts().filter(t -> squeeze(t.text()).equals("Propertyoftheworkshop")).count() == 1 ? ok() : List.of("a footer drawn twice under two tags is read twice"));
            if (current.equals("text_doubled.pdf")) gate("DOUBLED", () -> doubled(model));
            if (current.equals("image_masked.pdf")) gate("MASKED", () -> masked(pdf, model));
            if (current.equals("vector_lone_cell.pdf")) gate("CELL", () -> cell(model));
            if (current.equals("image_stencil.pdf")) gate("STENCIL", () -> stencils(model));
            if (current.equals("image_large.pdf")) gate("LARGE", () -> large(pdf, model));
            if (List.of("image_stencil.pdf", "page_fractional.pdf", "image_large.pdf").contains(current)) gate("TONES", () -> tones(pdf, model));
            gate("FIGURES",  () -> figures(model, src));
            gate("BOOK",     () -> book(pdf.getName(), src));
            gate("TABLES",   () -> tables(pdf.getName(), model, src));
            gate("REFLOW",   () -> reflow(pdf.getName(), model, src));
            gate("FIXED",    () -> fixed(pdf.getName(), model, src));
            gate("FACTS",    () -> facts(pdf.getName(), model, src));
            gate("HOSTILE",  () -> hostile(ocd, tmp));
            gate("UA",       () -> ua(src, model));
            gate("ORIGIN",   () -> origin(src, tmp));
        }
        current = "(once)";
        reported = false;
        gate("BOUNDS",   () -> bounds(tmp));
        gate("ALIGN",    Gates::align);
        gate("FORMULA",  () -> formula(tmp));
        gate("ORDER",    Gates::order);
        gate("JPX",      Gates::jpx);
        gate("REDACT",   Gates::redact);
        gate("TRAITS",   Gates::traits);
        List<Path> corpus;
        try (var l = Files.list(CORPUS)) { corpus = l.filter(f -> f.toString().endsWith(".pdf")).sorted().toList(); }
        gate("FORMAT",   () -> format(corpus, tmp));
        gate("READ",     Gates::read);
        gate("CALLER",   () -> caller(tmp));
        System.out.println(failed == 0 ? "ALL GATES GREEN: " + checks + " checks on " + args.length + " PDFs" : failed + " GATE(S) FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    // ── the corpus ───────────────────────────────────────────────────────────────

    private static final Path CORPUS = Path.of("target", "corpus");
    private static final String WELCOME = "src/sugarcube/jexter/ui/pdf/web/welcome.pdf";

    /** Writes the fixtures into target/corpus; returns them, plus the app's welcome page (a real document). */
    private static String[] corpus() throws Exception {
        if (!Files.exists(Path.of(WELCOME))) throw new IllegalStateException("run from the repo root: no " + WELCOME);
        if (Files.exists(CORPUS)) try (var walk = Files.walk(CORPUS)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
        List<String> pdfs = new ArrayList<>(Fixtures.write(CORPUS).stream().map(Path::toString).toList());
        pdfs.add(WELCOME);
        return pdfs.toArray(String[]::new);
    }

    // ── the runner ───────────────────────────────────────────────────────────────

    private interface Check { List<String> run() throws Exception; }

    private static void gate(String name, Check c) {
        List<String> problems;
        checks++;
        try { problems = c.run(); }
        catch (Throwable t) { problems = List.of("threw " + t); }
        if (problems.isEmpty()) return;
        failed++;
        if (!reported) { System.out.println(current); reported = true; }
        System.out.printf("   %-9s FAILED%n", name);
        problems.stream().limit(12).forEach(p -> System.out.println("      " + p));
        if (problems.size() > 12) System.out.println("      … " + (problems.size() - 12) + " more");
    }

    private static List<String> ok() { return List.of(); }

    private static byte[] to(byte[] in, String target) throws Exception {
        return Conversion.convert(in, target, Map.<String, String>of()).bytes();
    }

    // ── REPRO ────────────────────────────────────────────────────────────────────

    private static List<String> repro(byte[] src) throws Exception {
        List<String> bad = new ArrayList<>();
        for (String t : TARGETS) if (!Arrays.equals(to(src, t), to(src, t))) bad.add(t + " is not reproducible");
        return bad;
    }

    // ── MODEL ────────────────────────────────────────────────────────────────────

    private static List<String> model(OCDDocument src, Path file) throws Exception {
        Files.write(file, Conversion.convert(src, "ocd", Map.<String, String>of()).bytes());
        OCDDocument back = OCDReader.read(file.toFile());
        List<String> bad = new ArrayList<>();
        if (src.pageCount() != back.pageCount()) bad.add("pages " + src.pageCount() + " -> " + back.pageCount());
        if (src.fonts().size() != back.fonts().size()) bad.add("fonts " + src.fonts().size() + " -> " + back.fonts().size());
        for (var f : src.fonts().values())                            // a cmap entry names the glyph OF that character
            for (var e : f.cmap().entrySet()) {
                var g = f.glyph(e.getValue());
                String ch = new String(Character.toChars(e.getKey()));
                if (g == null || !ch.equals(g.unicode())) bad.add(f.id() + " maps '" + ch + "' to glyph " + e.getValue() + (g == null ? "" : " (" + g.unicode() + ")"));
            }
        for (String ext : List.of("png", "jpg")) {                    // a document read back already holds names
            String fresh = back.newImageRef(ext);
            if (back.images().containsKey(fresh)) bad.add("a new image ref collides with a stored one: " + fresh);
        }
        if (src.structures().size() != back.structures().size())
            bad.add("structures " + src.structures().size() + " -> " + back.structures().size());
        for (int p = 0; p < Math.min(src.pageCount(), back.pageCount()); p++) {
            bad.addAll(samePage("p" + (p + 1), src.page(p), back.page(p), true));
            if (!paintRank(src.page(p)).equals(paintRank(back.page(p)))) bad.add("p" + (p + 1) + " paint order changed");
        }
        return bad;
    }

    /** Every node of {@code a} found in {@code b} with the same fields. {@code fromImport}: the one documented
     *  write-time drop, a render-transparent OCDGraphic wrapper. A path with no segment is never imported: kept,
     *  it held a reading slot the page could not give back. */
    private static List<String> samePage(String where, OCDPage a, OCDPage b, boolean fromImport) {
        List<String> bad = new ArrayList<>();
        Map<String, OCDNode> A = byId(a), B = byId(b);
        for (var e : A.entrySet()) {
            OCDNode x = e.getValue(), y = B.get(e.getKey());
            if (y == null) {
                if (fromImport && x instanceof OCDGraphic) continue;
                bad.add(where + " lost " + e.getKey() + " (" + x.getClass().getSimpleName() + ")");
            } else for (String d : fields(x, y)) bad.add(where + " " + e.getKey() + " " + d);
        }
        for (String k : B.keySet()) if (!A.containsKey(k)) bad.add(where + " gained " + k);
        if (a.clips().size() != b.clips().size()) bad.add(where + " clips " + a.clips().size() + " -> " + b.clips().size());
        if (a.links().size() != b.links().size()) bad.add(where + " links " + a.links().size() + " -> " + b.links().size());
        return bad;
    }

    private static List<String> fields(OCDNode x, OCDNode y) {
        List<String> d = new ArrayList<>();
        if (x.getClass() != y.getClass()) d.add("class " + x.getClass().getSimpleName() + " -> " + y.getClass().getSimpleName());
        diff(d, "role", nz(x.role()), nz(y.role()));
        diff(d, "name", nz(x.name()), nz(y.name()));
        diff(d, "blend", nz(x.blend()), nz(y.blend()));
        diff(d, "clip", nz(x.clipId()), nz(y.clipId()));
        if (Math.abs(x.alpha() - y.alpha()) > TOLERANCE) d.add("alpha " + x.alpha() + " -> " + y.alpha());
        if (delta(x.transform(), y.transform()) > TOLERANCE) d.add("transform " + x.transform() + " -> " + y.transform());
        if (x instanceof sugarcube.jexter.ocd.model.OCDEcho a && y instanceof sugarcube.jexter.ocd.model.OCDEcho b) {
            diff(d, "of", a.of() == null ? "" : a.of().id(), b.of() == null ? "" : b.of().id());
            diff(d, "letters", a.run().glyphs().stream().map(OCDText.Glyph::gid).toList(), b.run().glyphs().stream().map(OCDText.Glyph::gid).toList());
            d.addAll(fields(a.run(), b.run()));
        }
        if (x instanceof OCDImage a && y instanceof OCDImage b) {
            diff(d, "picture", nz(a.resourceRef()), nz(b.resourceRef()));
            diff(d, "mask", nz(a.maskRef()), nz(b.maskRef()));
            if (a.pixelWidth() > 0) diff(d, "pixels", a.pixelWidth() + " x " + a.pixelHeight(), b.pixelWidth() + " x " + b.pixelHeight());
        }
        if (x instanceof OCDText a && y instanceof OCDText b) {
            if (Double.compare(a.confidence(), b.confidence()) != 0 && !(Math.abs(a.confidence() - b.confidence()) <= TOLERANCE)) d.add("confidence " + a.confidence() + " -> " + b.confidence());
            diff(d, "text", a.text(), b.text());
            diff(d, "font", a.fontId(), b.fontId());
            if (Math.abs(a.fontSize() - b.fontSize()) > TOLERANCE) d.add("fontSize " + a.fontSize() + " -> " + b.fontSize());
            if (a.renderMode() != b.renderMode()) d.add("renderMode " + a.renderMode() + " -> " + b.renderMode());
            if (a.fill() != b.fill()) d.add(String.format("fill %08X -> %08X", a.fill(), b.fill()));
            if (a.paintsStroke() != b.paintsStroke() || a.paintsStroke() && a.stroke() != b.stroke())
                d.add(String.format("stroke %08X -> %08X", a.stroke(), b.stroke()));
            if (a.paintsStroke() && !samePen(a.pen(), b.pen())) d.add("pen " + a.pen() + " -> " + b.pen());
        }
        if (x instanceof OCDPath a && y instanceof OCDPath b) {
            if (a.fill() != b.fill()) d.add(String.format("fill %08X -> %08X", a.fill(), b.fill()));
            if (a.stroke() != b.stroke()) d.add(String.format("stroke %08X -> %08X", a.stroke(), b.stroke()));
            if (a.isStroked() && !samePen(a.pen(), b.pen())) d.add("pen " + a.pen() + " -> " + b.pen());
            if (!sameGradient(a.fillGradient(), b.fillGradient())) d.add("gradient");
            if (!sameShape(a.geometry(), b.geometry())) d.add("geometry");
        }
        return d;
    }

    /** The same segments, each point where it was to what four decimals of the page's own frame can say. */
    private static boolean sameShape(java.awt.Shape a, java.awt.Shape b) {
        var i = a.getPathIterator(null);
        var j = b.getPathIterator(null);
        double[] p = new double[6], q = new double[6];
        for (; !i.isDone() && !j.isDone(); i.next(), j.next()) {
            if (i.currentSegment(p) != j.currentSegment(q)) return false;
            for (int k = 0; k < 6; k++) if (Math.abs(p[k] - q[k]) > 1.01e-4) return false;
        }
        return i.isDone() == j.isDone();
    }

    /** Equal at export precision: the container writes four decimals. */
    private static boolean samePen(JxStroke a, JxStroke b) {
        double[] x = a.dash(), y = b.dash();
        if ((x == null) != (y == null) || x != null && x.length != y.length) return false;
        if (x != null) for (int i = 0; i < x.length; i++) if (Math.abs(x[i] - y[i]) > TOLERANCE) return false;
        return a.cap() == b.cap() && a.join() == b.join() && Math.abs(a.width() - b.width()) <= TOLERANCE
                && Math.abs(a.miterLimit() - b.miterLimit()) <= TOLERANCE && Math.abs(a.dashPhase() - b.dashPhase()) <= TOLERANCE;
    }

    /** Same kind, both circles or the axis, both extends, the matrix and the stops — at export precision. */
    private static boolean sameGradient(OCDGradient a, OCDGradient b) {
        if (a == null || b == null) return a == b;
        if (a.kind() != b.kind() || a.extend0() != b.extend0() || a.extend1() != b.extend1()
                || a.coords().length != b.coords().length || a.offsets().length != b.offsets().length
                || delta(a.transform(), b.transform()) > TOLERANCE) return false;
        for (int i = 0; i < a.coords().length; i++) if (Math.abs(a.coords()[i] - b.coords()[i]) > TOLERANCE) return false;
        for (int i = 0; i < a.offsets().length; i++)
            if (Math.abs(a.offsets()[i] - b.offsets()[i]) > TOLERANCE || a.colors()[i] != b.colors()[i]) return false;
        return true;
    }

    private static void diff(List<String> out, String what, Object a, Object b) {
        if (!Objects.equals(a, b)) out.add(what + " " + a + " -> " + b);
    }

    /** z values are re-derived on read; their RANK is the paint order and must not move. */
    private static List<String> paintRank(OCDPage p) {
        return p.nodes().filter(n -> n.id() != null && !n.id().isEmpty() && !(n instanceof OCDGraphic))
                .sorted(Comparator.comparingDouble(OCDNode::z)).map(OCDNode::id).toList();
    }

    // ── TIERS ────────────────────────────────────────────────────────────────────

    private static List<String> tiers(File file) throws Exception {
        OCDDocument full = OCDReader.read(file);
        List<String> bad = new ArrayList<>();
        if (OCDReader.pageCount(file) != full.pageCount()) bad.add("pageCount " + OCDReader.pageCount(file) + " != " + full.pageCount());
        OCDDocument members = OCDReader.readMembers(file);
        if (members.pageCount() != 0) bad.add("readMembers parsed " + members.pageCount() + " page(s)");
        if (!members.fonts().keySet().equals(full.fonts().keySet())) bad.add("readMembers fonts differ");
        for (int i = 0; i < full.pageCount(); i++) {
            OCDDocument one = OCDReader.readPage(file, i);
            if (one.pageCount() != 1) { bad.add("readPage(" + i + ") holds " + one.pageCount() + " pages"); continue; }
            bad.addAll(samePage("readPage(" + i + ")", full.page(i), one.page(0), false));
        }
        return bad;
    }

    // ── STRADDLE ─────────────────────────────────────────────────────────────────

    // ── WORDS ────────────────────────────────────────────────────────────────────

    /** The read-out holds every line the fixture declares, word for word and in the declared order: a glued
     *  word, a split one, or columns read across each break it. Only fixtures that declare their words are
     *  checked. */
    private static List<String> words(String name, byte[] ocd) throws Exception {
        String id = name.replaceFirst("\\.pdf$", "");
        List<String> lines = Fixtures.WORDS.get(id);
        if (lines == null) return ok();
        String md = new String(to(ocd, "md"), java.nio.charset.StandardCharsets.UTF_8).replaceAll("\\s+", " ");
        List<String> bad = new ArrayList<>();
        for (String w : Fixtures.ABSENT.getOrDefault(id, List.of()))
            if (md.contains(w)) bad.add("read what no engine shows: \"" + w + "\"");
        String text = " " + md + " ";
        int from = 0;
        for (String l : lines) {
            int at = text.indexOf(" " + l + " ", from);
            if (at < 0) bad.add(text.contains(" " + l + " ") ? "read out of order: \"" + l + "\"" : "not read as written: \"" + l + "\"");
            else from = at + l.length();
        }
        return bad;
    }

    // ── NAV ──────────────────────────────────────────────────────────────────────

    /** Every bookmark and every internal link lands where PDFBox resolves it — an explicit destination, a name
     *  in {@code /Names /Dests}, a name in the catalog's {@code /Dests}, or a GoTo action carrying any of them. */
    private static List<String> nav(File pdf, OCDDocument model, byte[] bytes) throws Exception {
        List<String> bad = new ArrayList<>();
        try (PDDocument src = Loader.loadPDF(pdf)) {
            var outline = src.getDocumentCatalog().getDocumentOutline();
            List<String> want = new ArrayList<>(), got = new ArrayList<>();
            if (outline != null) for (PDOutlineItem it : outline.children()) bookmarks(src, it, want);
            for (OCDOutline o : model.outline()) bookmarks(o, got);
            if (!want.equals(got)) bad.add("outline " + got + ", PDFBox says " + want);
            for (int i = 0; i < src.getNumberOfPages(); i++) {
                List<Integer> pages = new ArrayList<>();
                for (var an : src.getPage(i).getAnnotations())
                    if (an instanceof PDAnnotationLink lk && !(lk.getAction() instanceof PDActionURI)) {
                        PDDestination d = lk.getDestination();
                        if (d == null && lk.getAction() instanceof PDActionGoTo go) d = go.getDestination();
                        if (d instanceof PDNamedDestination n) d = src.getDocumentCatalog().findNamedDestinationPage(n);
                        if (d instanceof PDPageDestination pd && pd.retrievePageNumber() >= 0) pages.add(pd.retrievePageNumber());
                    }
                List<Integer> mine = model.page(i).links().stream().filter(l -> !l.isExternal()).map(OCDLink::pageIndex).toList();
                if (!pages.equals(mine)) bad.add("page " + (i + 1) + " links to " + mine + ", PDFBox says " + pages);
            }
            // The contents a reader is given are the author's bookmarks, as written: a heading read from the page
            // stood in for them (« Copyright » became the page's first sentence) and a normalized PDF lost them.
            List<String> contents = new ArrayList<>();
            if (outline != null) for (PDOutlineItem it : outline.children()) contents(src, it, 1, contents);
            if (!contents.isEmpty()) {
                byte[] epub = Conversion.convert(bytes, "epub", Map.of("navPerPage", "false")).bytes();
                List<String> nav = navToc(zipMember(epub, "nav.xhtml"), "<ol>", "</ol>", "<a href=\"pages/page-(\\d+)\\.xhtml\">([^<]*)</a>");
                List<String> ncx = navToc(zipMember(epub, "toc.ncx"), "<navPoint", "</navPoint>", "<text>([^<]*)</text></navLabel><content src=\"pages/page-(\\d+)\\.xhtml\"");
                if (!nav.equals(contents)) bad.add("the EPUB's nav is " + nav + ", the bookmarks say " + contents);
                if (!ncx.equals(contents)) bad.add("the EPUB's NCX is " + ncx + ", the bookmarks say " + contents);
                List<String> written = new ArrayList<>();
                try (PDDocument out = Loader.loadPDF(to(bytes, "pdf"))) {
                    var o = out.getDocumentCatalog().getDocumentOutline();
                    if (o != null) for (PDOutlineItem it : o.children()) contents(out, it, 1, written);
                }
                if (!written.equals(contents)) bad.add("the written PDF's bookmarks are " + written + ", the source's " + contents);
            }
            String every = zipMember(to(bytes, "epub"), "nav.xhtml");      // navPerPage is the default
            every = every.substring(every.indexOf("epub:type=\"toc\""), every.indexOf("</nav>"));
            for (int p = 1; p <= src.getNumberOfPages(); p++)
                if (!every.contains(String.format("pages/page-%03d.xhtml\"", p))) { bad.add("navPerPage: page " + p + " has no entry"); break; }
        }
        return bad;
    }

    /** A bookmark as the contents should give it: « depth|title@page », the title's white space folded, the page
     *  its own destination's or else its first descendant's; a branch that leads nowhere is left out, its
     *  children raised. Written here from PDFBox, apart from the engine's walk. */
    private static void contents(PDDocument src, PDOutlineItem it, int depth, List<String> out) throws Exception {
        int page = leads(src, it);
        if (page >= 0) out.add(depth + "|" + title(it).replaceAll("\\s+", " ").strip() + "@" + page);
        for (PDOutlineItem c : it.children()) contents(src, c, page >= 0 ? depth + 1 : depth, out);
    }

    private static int leads(PDDocument src, PDOutlineItem it) throws Exception {
        PDPage p = it.findDestinationPage(src);
        if (p != null) return src.getPages().indexOf(p);
        for (PDOutlineItem c : it.children()) { int q = leads(src, c); if (q >= 0) return q; }
        return -1;
    }

    /** A nav's or an NCX's entries as « depth|title@page », the depth counted by the {@code open}/{@code close}
     *  tags around them (the toc nav only), the entry read by {@code entry} (page and title, in either order). */
    private static List<String> navToc(String doc, String open, String close, String entry) {
        int from = doc.contains("epub:type=\"toc\"") ? doc.indexOf("epub:type=\"toc\"") : 0;
        int to = doc.contains("epub:type=\"toc\"") ? doc.indexOf("</nav>", from) : doc.length();
        String toc = doc.substring(from, to);
        var tag = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(open) + "|" + java.util.regex.Pattern.quote(close) + "|" + entry).matcher(toc);
        List<String> out = new ArrayList<>();
        int depth = 0;
        boolean ncx = open.equals("<navPoint");
        while (tag.find()) {
            if (tag.group().startsWith(close)) depth--;
            else if (tag.group().startsWith(open)) depth++;
            else {
                String page = ncx ? tag.group(2) : tag.group(1), title = ncx ? tag.group(1) : tag.group(2);
                title = title.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&");
                out.add(depth + "|" + title + "@" + (Integer.parseInt(page) - 1));
            }
        }
        return out;
    }

    private static String zipMember(byte[] zip, String name) throws Exception {
        try (ZipInputStream z = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; )
                if (e.getName().endsWith("/" + name)) return new String(z.readAllBytes(), StandardCharsets.UTF_8);
        }
        return "";
    }

    private static void bookmarks(PDDocument src, PDOutlineItem it, List<String> out) throws Exception {
        PDPage p = it.findDestinationPage(src);
        out.add(title(it) + "@" + (p == null ? -1 : src.getPages().indexOf(p)));
        for (PDOutlineItem c : it.children()) bookmarks(src, c, out);
    }

    private static void bookmarks(OCDOutline o, List<String> out) {
        out.add(o.title() + "@" + o.pageIndex());
        for (OCDOutline c : o.children()) bookmarks(c, out);
    }

    // ── PIXELS ───────────────────────────────────────────────────────────────────

    /** The model paints what PDFBox paints: at 72 dpi, without annotations, under 1 % of a page's pixels may
     *  differ by more than a quarter of the range on any channel (antialiasing and font hinting stay well
     *  under it). The direct renderer — our painting straight from the PDF, fed what the importer is fed —
     *  must agree with the model's render to 0.25 %: a gap there is lost in the model, not in the painting. */
    private static List<String> pixels(File pdf, OCDDocument model) throws Exception {
        List<String> bad = new ArrayList<>();
        try (PDDocument src = Loader.loadPDF(pdf);
             PDDocument written = Loader.loadPDF(Conversion.convert(model, "pdf", Map.<String, String>of()).bytes())) {
            PDFRenderer reference = new PDFRenderer(src), again = new PDFRenderer(written);
            reference.setAnnotationsFilter(a -> false);
            again.setAnnotationsFilter(a -> false);
            for (int i = 0; i < src.getNumberOfPages(); i++) {
                BufferedImage ocd = OCDRenderer.render(model.page(i), model, 72, false), source = reference.renderImage(i, 1f);
                double ref = differs(source, ocd), direct = differs(PdfRenderer.render(src, i, 72), ocd);
                if (ref > 1)     bad.add(String.format("page %d: %.2f %% of pixels differ from PDFBox", i + 1, ref));
                if (direct > 0.25) bad.add(String.format("page %d: %.2f %% of pixels differ from the direct render", i + 1, direct));
                // the written PDF (the default: text as glyph outlines, each glyph a form drawn by name) paints the
                // source — measured against the page's INK, since a lost line of text is a fraction of a page
                double out = i < written.getNumberOfPages() ? differs(source, again.renderImage(i, 1f)) / Math.max(inked(source), 0.01) * 100 : 100;
                if (out > INK_OFF) bad.add(String.format("page %d: %.1f %% of the ink differs in the written PDF", i + 1, out));
            }
        }
        return bad;
    }

    /** What the written PDF may differ from its source, as a share of the source's ink (anti-aliasing at most). */
    private static final double INK_OFF = 5;

    /** Percentage of pixels that carry ink: some channel darker than 191. */
    private static double inked(BufferedImage a) {
        long n = 0;
        for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) {
            int p = a.getRGB(x, y);
            if (((p >> 16) & 255) < 192 || ((p >> 8) & 255) < 192 || (p & 255) < 192) n++;
        }
        return 100.0 * n / Math.max(1, (long) a.getWidth() * a.getHeight());
    }

    /** Percentage of pixels (over the common area) whose largest channel difference exceeds 64. */
    private static double differs(BufferedImage a, BufferedImage b) {
        int w = Math.min(a.getWidth(), b.getWidth()), h = Math.min(a.getHeight(), b.getHeight());
        long n = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = a.getRGB(x, y), q = b.getRGB(x, y);
            for (int s = 0; s < 24; s += 8) if (Math.abs(((p >> s) & 255) - ((q >> s) & 255)) > 64) { n++; break; }
        }
        return 100.0 * n / Math.max(1, (long) w * h);
    }

    // ── AGAIN ────────────────────────────────────────────────────────────────────

    /** Reading the analysis leaves the document as it was, and running it again finds the same document: the
     *  stages export changes nothing, a second {@code Analysis.run} writes the same container byte for byte,
     *  and Prism's "restructure text" keeps every heading role. */
    private static List<String> again(File pdf) throws Exception {
        List<String> bad = new ArrayList<>();
        OCDDocument d = PdfImporter.convert(pdf);
        byte[] first = Conversion.convert(d, "ocd", Map.<String, String>of()).bytes();
        Conversion.convert(d, "stages", Map.<String, String>of());
        if (!Arrays.equals(first, Conversion.convert(d, "ocd", Map.<String, String>of()).bytes())) bad.add("the stages export edited the document");
        Analysis.run(d, ConvertOptions.defaults());
        if (!Arrays.equals(first, Conversion.convert(d, "ocd", Map.<String, String>of()).bytes())) bad.add("a second analysis changed the container");
        List<String> roles = headingRoles(d);
        Analysis.restructureText(d, ConvertOptions.defaults());
        if (!roles.equals(headingRoles(d))) bad.add("restructure text: heading roles " + roles + " -> " + headingRoles(d));
        return bad;
    }

    private static List<String> headingRoles(OCDDocument d) {
        List<String> out = new ArrayList<>();
        for (int p = 0; p < d.pageCount(); p++)
            d.page(p).nodes().filter(OCDParagraph.class::isInstance).map(OCDParagraph.class::cast)
             .filter(q -> q.role() != null && q.role().startsWith("heading-")).forEach(q -> out.add(q.role()));
        return out;
    }

    // ── ORIGIN ───────────────────────────────────────────────────────────────────

    private static List<String> origin(byte[] src, Path tmp) throws Exception {
        List<String> bad = new ArrayList<>();
        Path file = tmp.resolve("origin");
        if (Origin.of(Files.write(file, src)).stream().anyMatch(m -> m.found() > 0)) bad.add("the source, that jexter did not write, reads as marked");
        for (String t : List.of("pdf", "pdf tagged", "epub", "epub textLayer", "epub-reflow", "ocd", "html")) {
            String[] w = t.split(" ");
            for (var m : Origin.of(Files.write(file, Conversion.convert(src, w[0], w.length > 1 ? Map.of(w[1], "true") : Map.<String, String>of()).bytes())))
                if (m.of() == 0 || m.found() != m.of()) bad.add(t + ": " + m);
        }
        if (!"rich.pdf".equals(current)) return bad;                                    // the rest once: what the command says
        Path ours = Files.write(tmp.resolve("ours.pdf"), to(src, "pdf")), theirs = Files.write(tmp.resolve("theirs.pdf"), src), both = tmp.resolve("both.pdf");
        var merger = new org.apache.pdfbox.multipdf.PDFMergerUtility();
        merger.addSource(ours.toFile());
        merger.addSource(theirs.toFile());
        merger.setDestinationFileName(both.toString());
        merger.mergeDocuments(null);
        Path broken = Files.write(tmp.resolve("broken.pdf"), Arrays.copyOf(src, 40)), cut = Files.write(tmp.resolve("cut.epub"), Arrays.copyOf(to(src, "epub"), 3000));
        Path other = Files.writeString(tmp.resolve("other.txt"), "words"), page = Files.writeString(tmp.resolve("page.html"), "<!doctype html><title>x</title>");
        Path spaced = Files.write(tmp.resolve("spaced.epub"), rezip(to(src, "epub-reflow"), (n, b) -> !n.matches(".*\\.(opf|xhtml|css)") ? b
                : new String(b, StandardCharsets.UTF_8).replace("/>", " />").replaceAll("name=\"generator\" content=\"([^\"]*)\"", "content='$1'\n name='generator'").replace("/* ", "/*").getBytes(StandardCharsets.UTF_8)));
        for (var m : Origin.of(spaced)) if (m.found() != m.of()) bad.add("an EPUB written again with other spaces and quotes: " + m);
        for (var e : Map.of(List.of(ours), "0 written by", List.of(theirs), "1 no mark", List.of(page), "1 no mark", List.of(both), "0 2 of 4 pages written by",
                List.of(broken, ours), "2 cannot be read|written by", List.of(cut, theirs), "2 cannot be read|no mark", List.of(other), "2 cannot be read").entrySet()) {
            var said = new ByteArrayOutputStream();
            int code = Origin.run(new java.io.PrintStream(said, true, StandardCharsets.UTF_8), e.getKey().stream().map(Path::toString).toArray(String[]::new));
            String[] want = e.getValue().split(" ", 2);
            List<String> lines = said.toString(StandardCharsets.UTF_8).lines().filter(l -> !l.startsWith(" ")).toList();
            String[] verdicts = want[1].split("\\|");
            boolean ok = code == Integer.parseInt(want[0]) && lines.size() == verdicts.length;
            for (int i = 0; ok && i < verdicts.length; i++) ok = lines.get(i).startsWith(e.getKey().get(i) + ": " + verdicts[i]);
            if (!ok) bad.add("Origin says " + code + " " + lines + ", expected " + e.getValue());
        }
        return bad;
    }

    // ── FIXED ────────────────────────────────────────────────────────────────────

    /** The fixed-layout EPUB is accessible: each page its facsimile, unchanged and hidden from assistive
     *  technology, and its text layer — every block's words, in reading order, no running furniture, each box on
     *  the page, the links in the text — titled, in its language, with its page break; the nav's landmarks and
     *  page-list; the package claiming only what the pages hold. */
    private static List<String> fixed(String name, OCDDocument model, byte[] src) throws Exception {
        List<String> bad = new ArrayList<>();
        Map<String, byte[]> plain = entries(to(src, "epub"));                                  // the default: no layer
        for (var e : plain.entrySet())
            if (e.getKey().endsWith(".xhtml") && new String(e.getValue(), StandardCharsets.UTF_8).contains("jx-text"))
                bad.add(e.getKey() + ": a text layer written without the option textLayer");
        // what the default replica claims: it writes no heading, no alternative and no page break; its text says all it shows only
        // when each page has some and none shows a picture
        String claims = new String(plain.get("OEBPS/content.opf"), StandardCharsets.UTF_8);
        for (String no : List.of("alternativeText", "structuralNavigation", "printPageNumbers", "conformsTo"))
            if (claims.contains(no)) bad.add("the default replica claims " + no);
        boolean says = model.pages().stream().allMatch(p -> p.texts().anyMatch(t -> !t.text().isBlank())), silent = model.pages().stream().noneMatch(p -> p.texts().anyMatch(t -> !t.text().isBlank()));
        if (claims.contains("accessModeSufficient\">textual<") && (!says || !model.images().isEmpty())) bad.add("the default replica claims that its text suffices");
        if (silent == claims.contains("accessMode\">textual<")) bad.add("the default replica " + (silent ? "claims a text it has not" : "does not say it holds text"));
        if (plain.containsKey("OEBPS/layer.css")) bad.add("the default replica carries the text layer's sheet");
        for (int p = 1; p <= model.pageCount(); p++)                                            // a reader shows a page's title
            if (!new String(plain.getOrDefault(String.format("OEBPS/pages/page-%03d.xhtml", p), new byte[0]), StandardCharsets.UTF_8)
                    .contains("<title>Page " + p + "</title>")) { bad.add("page " + p + " of the default replica is not titled « Page " + p + " »"); break; }
        Map<String, byte[]> m = entries(Conversion.convert(src, "epub", Map.of("textLayer", "true")).bytes());   // the option's replica
        String opf = new String(m.getOrDefault("OEBPS/content.opf", new byte[0]), StandardCharsets.UTF_8);
        String nav = new String(m.getOrDefault("OEBPS/nav.xhtml", new byte[0]), StandardCharsets.UTF_8);
        OCDIndex ix = OCDIndex.of(model);
        OCDDocument shown = PdfImporter.convert(src, ConvertOptions.defaults());   // as the EPUB is made: pictures fitted for reading
        sugarcube.jexter.write.Pictures.of(ConvertOptions.defaults()).fit(shown);
        StringBuilder all = new StringBuilder();
        for (int p = 0; p < model.pageCount(); p++) {
            String at = "page " + (p + 1) + ": ";
            String page = new String(m.getOrDefault(String.format("OEBPS/pages/page-%03d.xhtml", p + 1), new byte[0]), StandardCharsets.UTF_8);
            if (!page.matches("(?s).*<html [^>]*lang=\"[^\"]+\" xml:lang=\"[^\"]+\">.*")) bad.add(at + "names no language");
            if (!page.matches("(?s).*<title>[^<]+ \u2014 page " + (p + 1) + "</title>.*")) bad.add(at + "its title names no page");
            int s0 = page.indexOf("<svg "), s1 = page.indexOf("</svg>\n<div class=\"jx-text\"");
            if (s0 < 0 || s1 < 0) { bad.add(at + "no facsimile with a text layer after it"); continue; }
            String svg = page.substring(s0, s1 + 7), layer = page.substring(s1 + 7);
            String paint = sugarcube.jexter.write.SvgWriter.render(shown, shown.page(p), true)   // annotations drawn: renderAnnotations' default
                    .replaceFirst("(?s)^<\\?xml[^>]*\\?>\\s*", "").replaceFirst("(?s)<g data-ocd=\"links\">.*?</g>\n", "");
            if (!svg.startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" aria-hidden=\"true\" focusable=\"false\" "))
                bad.add(at + "the facsimile is not hidden from assistive technology");
            else if (!svg.replace(" aria-hidden=\"true\" focusable=\"false\"", "").equals(paint)) bad.add(at + "the facsimile is not the page's paint");
            if (svg.contains("<a ")) bad.add(at + "a link inside the hidden facsimile");
            if (!layer.contains("<span epub:type=\"pagebreak\" role=\"doc-pagebreak\" id=\"page-" + (p + 1) + "\" aria-label=\"" + (p + 1) + "\"></span>"))
                bad.add(at + "no page break");
            for (String hide : List.of("display:none", "visibility:hidden", "opacity:0", "font-size:0px", "font-size:0;"))
                if (layer.contains(hide)) bad.add(at + "the text layer is hidden: " + hide);
            double w = model.page(p).displayWidth(), h = model.page(p).displayHeight();
            var box = java.util.regex.Pattern.compile("left:(-?[\\d.]+)px;top:(-?[\\d.]+)px").matcher(layer);
            while (box.find()) {
                double x = Double.parseDouble(box.group(1)), y = Double.parseDouble(box.group(2));
                if (x < -1 || y < -1 || x > w + 1 || y > h + 1) { bad.add(at + "a box off the page at " + x + "," + y); break; }
            }
            for (OCDLink l : model.page(p).links())
                if (l.rect() != null && l.hasTarget()) {
                    String href = l.isExternal() ? sugarcube.jexter.core.JxText.attr(l.uri()) : String.format("page-%03d.xhtml", l.pageIndex() + 1);
                    if (!layer.contains("href=\"" + href + "\"")) bad.add(at + "the link to " + href + " is not in the text layer");
                }
            // every block's words on this page, in the structure's order (the layer's DOM order)
            // the words as a reader meets them: the markup gone, then the entities read (a « < » in the text is no tag)
            String text = layer.replaceAll("<[^>]*>", "").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&").replaceAll("\\s+", "");
            List<String> want = new ArrayList<>();
            if (model.structure() != null) for (OCDStructNode c : OCDStructNode.flow(model.structure().children())) blocks(c, ix, p, want);
            int from = 0;
            for (String e : want) {
                int i = text.indexOf(e, from);
                if (i >= 0) { from = i + e.length(); continue; }
                bad.add(at + (text.contains(e) ? "out of reading order: " : "lost: ") + e);
                break;
            }
            String body = String.join("", want);
            for (OCDText t : model.page(p).texts().filter(t -> "page-header".equals(t.role()) || "page-footer".equals(t.role())).toList()) {
                String f = OCDIndex.text(t).replaceAll("\\s+", "");
                if (f.length() >= 3 && text.contains(f) && !body.contains(f)) { bad.add(at + "running furniture in the text layer: " + f); break; }
            }
            all.append(layer);
        }
        // what the layer holds, by the fixtures that hold it
        String layers = all.toString();
        Map<String, String> holds = Map.of("doc_lists.pdf", "<li>", "doc_table_grid.pdf", "<th scope=\"col\">", "doc_captions.pdf", "<figcaption",
                "doc_chapters.pdf", "<h1>", "doc_outline_links.pdf", "<a class=\"l\" href=\"page-");
        if (holds.containsKey(name) && !layers.contains(holds.get(name))) bad.add("the text layer holds no " + holds.get(name));
        // the package claims what the pages hold, and no more
        int figures = 0, described = 0;
        if (model.structure() != null) for (int[] fd : figures(model.structure(), ix)) { figures += fd[0]; described += fd[1]; }
        boolean every = figures == described;
        if (opf.contains("Level AA") || opf.contains("certifiedBy")) bad.add("the package claims WCAG AA or a certification");
        if (every != opf.contains("<meta property=\"dcterms:conformsTo\">EPUB Accessibility 1.2 - WCAG 2.2 Level A</meta>"))
            bad.add("conformance claimed " + !every + " with " + described + " of " + figures + " figures described");
        if (every != opf.contains("<meta property=\"schema:accessModeSufficient\">textual</meta>")) bad.add("textual sufficiency claimed wrongly");
        if ((figures > 0 && every) != opf.contains(">alternativeText<")) bad.add("alternativeText claimed wrongly");
        if (layers.contains("<math ") != opf.contains(">MathML<")) bad.add("MathML claimed wrongly");
        for (String want : List.of("<meta property=\"schema:accessibilityFeature\">readingOrder</meta>", "<meta property=\"schema:accessibilityFeature\">pageNavigation</meta>",
                "<meta property=\"schema:accessibilityHazard\">none</meta>", "<meta property=\"pageBreakSource\">", "<meta property=\"rendition:layout\">pre-paginated</meta>",
                " xml:lang=\"", "<itemref idref=\"nav\" linear=\"no\" properties=\"rendition:layout-reflowable\"/>", "text cannot be resized or reflowed"))
            if (!opf.contains(want)) bad.add("the package does not say " + want);
        for (String want : List.of("<a epub:type=\"cover\"", "<a epub:type=\"toc\" href=\"nav.xhtml#toc\">", "<a epub:type=\"bodymatter\"", " lang=\""))
            if (!nav.contains(want)) bad.add("the nav does not hold " + want);
        for (int p = 1; p <= model.pageCount(); p++)
            if (!nav.contains(String.format("<a href=\"pages/page-%03d.xhtml#page-%d\">%d</a>", p, p, p))) { bad.add("the page-list misses page " + p); break; }
        return bad;
    }

    // ── FACTS: what a reading app is told ──
    private static List<String> facts(String name, OCDDocument model, byte[] src) throws Exception {
        List<String> bad = new ArrayList<>();
        String vocabulary = "jexter: https://jexter.ch/vocab/";
        if (member(to(src, "ocd"), ".opf").contains("jexter:")) bad.add("the OCD-EPUB's package speaks the reading app's vocabulary");
        for (String t : List.of("epub", "epub textLayer", "epub-reflow")) {
            Map<String, byte[]> m = entries(Conversion.convert(src, t.split(" ")[0], t.contains(" ") ? Map.of("textLayer", "true") : Map.<String, String>of()).bytes());
            org.w3c.dom.Element opf = xml(m.get("OEBPS/content.opf")).getDocumentElement();
            if (!(" " + opf.getAttribute("prefix")).contains(" " + vocabulary)) { bad.add(t + ": the vocabulary is not declared"); continue; }
            Map<String, String> said = new HashMap<>();                                   // property#item → value
            var metas = opf.getElementsByTagNameNS("*", "meta");
            for (int i = 0; i < metas.getLength(); i++) {
                var e = (org.w3c.dom.Element) metas.item(i);
                if (e.getAttribute("property").startsWith("jexter:") && said.put(e.getAttribute("property") + e.getAttribute("refines"), e.getTextContent()) != null)
                    bad.add(t + ": said twice: " + e.getAttribute("property") + e.getAttribute("refines"));
            }
            Map<String, Integer> sizes = new HashMap<>();
            var items = opf.getElementsByTagNameNS("*", "item");
            int words = 0, parts = 0;
            for (int i = 0; i < items.getLength(); i++) {
                var e = (org.w3c.dom.Element) items.item(i);
                String id = e.getAttribute("id"), count = said.remove("jexter:words#" + id);
                if (!id.matches("(page|chapter)-\\d+")) { if (count != null) bad.add(t + ": words of " + id); continue; }
                parts++;
                if ((count != null) != t.equals("epub-reflow")) { bad.add(t + ": words said of " + id + ": " + count); continue; }
                byte[] part = m.get("OEBPS/" + e.getAttribute("href"));
                if (count != null) {
                    words += Integer.parseInt(count);
                    long read = Arrays.stream(seen(xml(part).getElementsByTagName("body").item(0)).split("[\\s\\u00A0\\u202F]+")).filter(w -> w.codePoints().anyMatch(Character::isLetterOrDigit)).count();
                    if (read != Integer.parseInt(count)) bad.add(t + ": " + id + " says " + count + " words and shows " + read);
                } else {
                    var port = java.util.regex.Pattern.compile("content=\"width=([\\d.]+), height=([\\d.]+)\"").matcher(new String(part, StandardCharsets.UTF_8));
                    String size = port.find() ? port.group(1) + " " + port.group(2) : "none", own = said.remove("jexter:size#" + id);
                    sizes.merge(size, 1, Integer::sum);
                    if (own != null && own.equals(said.get("jexter:size"))) bad.add(t + ": " + id + " says again the size of most");
                    if (!size.equals(own != null ? own : said.get("jexter:size"))) bad.add(t + ": " + id + " is " + size + ", said " + own + " / " + said.get("jexter:size"));
                }
            }
            String most = said.remove("jexter:size");
            if (!t.equals("epub-reflow") && !Objects.equals(sizes.get(most), Collections.max(sizes.values()))) bad.add(t + ": " + most + " is not the size of most pages");
            if (parts == 0 || !said.isEmpty()) bad.add(t + ": " + parts + " parts, and facts about nothing: " + said);
            if (name.equals("doc_secret.pdf") && t.equals("epub-reflow") && words != 30) bad.add(t + ": 30 words are counted " + words);
        }
        return bad;
    }

    /** The words an XHTML element shows: inline elements join their text, every other parts it; a formula's source is not shown. */
    private static String seen(org.w3c.dom.Node n) {
        if (n.getNodeType() == org.w3c.dom.Node.TEXT_NODE) return n.getNodeValue();
        String tag = n.getLocalName() == null ? "" : n.getLocalName();
        if (Set.of("annotation", "svg").contains(tag)) return " ";
        StringBuilder sb = new StringBuilder();
        for (var c = n.getFirstChild(); c != null; c = c.getNextSibling()) sb.append(seen(c));
        boolean inline = Set.of("a", "em", "strong", "sup", "sub", "span", "code", "math", "semantics").contains(tag) || tag.matches("m[a-z]+");
        return inline ? sb.toString() : " " + sb + " ";
    }

    /** The words the text layer writes for {@code s} on page {@code p}, white space gone, in the order it writes them: a
     *  heading's, a paragraph's, an item's or a cell's own words, then its blocks; a figure's blocks, then its
     *  captions (its picture is an image, a displayed formula a named one: no text). */
    private static void blocks(OCDStructNode s, OCDIndex ix, int p, List<String> out) {
        switch (s.type()) {
            case FIGURE -> {
                for (OCDStructNode c : s.children()) if (c.type() != OCDStructNode.Type.CAPTION) blocks(c, ix, p, out);
                for (OCDStructNode c : s.children()) if (c.type() == OCDStructNode.Type.CAPTION) blocks(c, ix, p, out);
            }
            case FORMULA -> { }
            case HEADING, PARAGRAPH, CAPTION, CODE, ITEM, QUOTE, NOTE, CELL -> {
                String t = ix.text(s, p).replaceAll("\\s+", "");
                if (!t.isEmpty()) out.add(t);
                boolean leaf = s.type() == OCDStructNode.Type.PARAGRAPH || s.type() == OCDStructNode.Type.CAPTION || s.type() == OCDStructNode.Type.CODE;
                if (!leaf) for (OCDStructNode c : s.children()) if (!c.isInline()) blocks(c, ix, p, out);
            }
            case TABLE -> {
                for (OCDStructNode c : s.children()) if (c.type() == OCDStructNode.Type.ROW) blocks(c, ix, p, out);
                for (OCDStructNode c : s.children()) if (c.type() != OCDStructNode.Type.ROW) blocks(c, ix, p, out);
            }
            default -> {
                OCDStructNode own = new OCDStructNode(OCDStructNode.Type.PARAGRAPH);
                if (!s.type().equals(OCDStructNode.Type.LIST) && !s.type().equals(OCDStructNode.Type.ROW)) own.refs().addAll(s.refs());
                String t = ix.text(own, p).replaceAll("\\s+", "");
                if (!t.isEmpty()) out.add(t);
                for (OCDStructNode c : s.type() == OCDStructNode.Type.ROW ? s.children() : OCDStructNode.flow(s.children())) blocks(c, ix, p, out);
            }
        }
    }

    /** Each FIGURE that shows a picture: {1, 1 if it has a text alternative}. */
    private static List<int[]> figures(OCDStructNode s, OCDIndex ix) {
        List<int[]> out = new ArrayList<>();
        if (s.type() == OCDStructNode.Type.FIGURE && s.refs().stream().map(r -> ix.node(r.page(), r.nodeId()))
                .anyMatch(n -> n != null && ix.shows(n) && !n.bounds().isEmpty())) out.add(new int[] { 1, s.alt().isBlank() ? 0 : 1 });
        for (OCDStructNode c : s.children()) out.addAll(figures(c, ix));
        return out;
    }

    // ── FURNITURE ────────────────────────────────────────────────────────────────

    /** Running heads and folios stay on the page and out of every structure the writers read. */
    private static List<String> furniture(OCDDocument model) {
        List<String> bad = new ArrayList<>();
        for (OCDStructure st : model.structures()) {
            if ("pdf".equals(st.id())) continue;                      // the author's tags say what they say
            List<String> hits = new ArrayList<>();
            furnitureRefs(st.root(), model, hits);
            if (!hits.isEmpty()) bad.add(st.id() + " reads running furniture: " + hits);
        }
        if (current.equals("doc_sections.pdf")) {                    // a section at the top of every page is no running head
            String md = sugarcube.jexter.write.MarkdownWriter.toMarkdown(model);
            for (int i = 1; i <= 4; i++)
                if (!md.contains("Section " + i + ": terms")) bad.add("the heading of section " + i + " was read as a running head");
            if (md.lines().anyMatch(l -> l.strip().matches("\\d+"))) bad.add("a bare folio is read as text");
        }
        if (current.equals("doc_columns_page_break.pdf")) {          // the last column of a page flows into the first of the next
            String md = sugarcube.jexter.write.MarkdownWriter.toMarkdown(model);
            if (md.lines().noneMatch(l -> l.contains("page break to the next page"))) bad.add("the paragraph the page break cut is still two");
            if (md.lines().anyMatch(l -> l.contains("short last line.") && l.contains("The right column of the second"))) bad.add("an indented paragraph was joined to the one before");
        }
        if (current.equals("doc_magazine.pdf")) {                    // a paragraph cut at the foot of a column
            String md = sugarcube.jexter.write.MarkdownWriter.toMarkdown(model);
            if (md.lines().noneMatch(l -> l.contains("keeps the night watch over the shelves"))) bad.add("the paragraph the column break cut is still two");
            if (md.lines().anyMatch(l -> l.contains("comes.") && l.contains("The reading room"))) bad.add("an indented paragraph was joined to the one before");
            if (md.lines().noneMatch(l -> l.startsWith("#") && l.contains("The archive at night"))) bad.add("a title set on two lines is two headings");
        }
        if (current.equals("doc_column_widths.pdf")) {               // a paragraph cut at the foot of a narrower column
            String md = sugarcube.jexter.write.MarkdownWriter.toMarkdown(model);
            if (md.lines().noneMatch(l -> l.contains("cut it in the middle of a sentence"))) bad.add("the paragraph the column break cut is still two");
        }
        if (current.equals("doc_display_spread.pdf")) {              // a 90 pt title over two columns of 9 pt
            String md = sugarcube.jexter.write.MarkdownWriter.toMarkdown(model);
            if (md.lines().noneMatch(l -> l.startsWith("#") && l.contains("Never walk alone"))) bad.add("a title of two lines at display size is not one heading");
            if (md.lines().anyMatch(l -> l.contains("alone") && l.contains("The fans"))) bad.add("the title's last word is read with the body's first line");
        }
        if (current.equals("doc_page_break.pdf")) {                  // a bare folio, and a paragraph the press cut
            String md = sugarcube.jexter.write.MarkdownWriter.toMarkdown(model);
            if (md.lines().anyMatch(l -> l.strip().matches("\\d+"))) bad.add("a bare folio is read as text");
            if (md.lines().noneMatch(l -> l.contains("carried over the page break"))) bad.add("the paragraph the page break cut is still two");
            if (md.lines().anyMatch(l -> l.contains("short.") && l.contains("A new paragraph"))) bad.add("an indented paragraph was joined to the one before");
        }
        return bad;
    }

    private static void furnitureRefs(OCDStructNode n, OCDDocument model, List<String> hits) {
        for (var r : n.refs()) {
            OCDNode x = model.page(r.page()).nodes().filter(q -> r.nodeId().equals(q.id())).findFirst().orElse(null);
            List<OCDText> words = x == null ? List.of() : x.stream().filter(OCDText.class::isInstance).map(OCDText.class::cast)
                    .filter(t -> t.text() != null && !t.text().isBlank()).toList();      // a run of no word reads nothing
            if (!words.isEmpty() && words.stream().allMatch(t -> "page-header".equals(t.role()) || "page-footer".equals(t.role())))
                hits.add(r.nodeId());
        }
        for (OCDStructNode c : n.children()) furnitureRefs(c, model, hits);
    }

    // ── TAGS ─────────────────────────────────────────────────────────────────────

    /** A tagged PDF's tree lands as the author wrote it: every heading, paragraph, list and item, typed by its
     *  STANDARD type (the RoleMap followed), an LBody folded into its item, each with content when it marks
     *  some — and no content claimed by two elements (a form's MCIDs are not the page's). */
    private static List<String> tags(File pdf, OCDDocument model) throws Exception {
        List<String> bad = new ArrayList<>();
        try (PDDocument src = Loader.loadPDF(pdf)) {
            var root = src.getDocumentCatalog().getStructureTreeRoot();
            if (root == null || root.getKids().isEmpty()) return bad;
            OCDStructure pdfTree = model.structureById("pdf");
            if (Fixtures.UNTAGGED.contains(pdf.getName().replaceFirst("\\.pdf$", "")))   // a tree that marks (almost) nothing
                return pdfTree == null ? bad : List.of("a tag tree marking little of the text became the \"pdf\" structure");
            if (pdfTree == null) return List.of("tagged, but no \"pdf\" structure");
            List<String> want = new ArrayList<>(), got = new ArrayList<>();
            for (Object k : root.getKids()) if (k instanceof PDStructureElement e) tokens(e, want);
            tokens(pdfTree.root(), got);
            if (pdf.getName().equals("tagged_doubled.pdf")) want.set(want.indexOf("P*") + 1, "P");       // its words are the element's after it, on the same spot
            // a page the tree says nothing of is given back to it, after what its author tagged (Analysis' TagGaps)
            if (pdf.getName().equals("tagged_half.pdf") ? !got.subList(0, want.size()).equals(want) || got.size() != want.size() + 1 : !want.equals(got))
                bad.add("tree " + got + ", source " + want);
            var seen = new HashSet<OCDStructNode.Ref>();
            refs(pdfTree.root(), seen, bad);
            if (!pdfTree.id().equals(model.defaultStructureId())) bad.add("default structure is " + model.defaultStructureId() + ", not the PDF's own");
            if (model.outline().isEmpty()) headingRoles(pdfTree.root(), model, bad);   // no nav to win: the tags decide
            headingWords(pdfTree.root(), OCDIndex.of(model), bad);
            int heads = headings(pdfTree.root());
            int reached = sugarcube.jexter.write.HtmlWriter.chapters(model, null, sugarcube.jexter.write.Pictures.NONE).stream().mapToInt(c -> c.headings().size()).sum();
            if (reached < heads) bad.add(heads + " headings, but the reflow book's table of contents reaches " + reached);
            if (pdf.getName().equals("tagged_table.pdf")) {          // rows under THead and TBody; code line by line
                String md = new String(to(Files.readAllBytes(pdf.toPath()), "md"), StandardCharsets.UTF_8);
                if (!md.contains("| Lamp | Range | \n| --- | --- |\n| Jetty | Nine miles | \n")) bad.add("the table's rows are not in the Markdown: " + md);
                if (!md.contains("```\nlight on {\n    turn slow-\n}\n\nlight off\n```")) bad.add("the code is not line by line: " + md);
                String html = new String(to(Files.readAllBytes(pdf.toPath()), "html"), StandardCharsets.UTF_8).replaceAll(">\\s+<", "><");
                if (!html.matches("(?s).*<table[^>]*><tr[^>]*><th.*")) bad.add("a <table> does not open on its row in the HTML");
            }
            if (pdf.getName().equals("tagged_groups.pdf")) {         // groups around blocks, not one paragraph
                String md = new String(to(Files.readAllBytes(pdf.toPath()), "md"), StandardCharsets.UTF_8);
                if (!md.contains("# The two groups\n") || md.lines().anyMatch(l -> l.contains("Seven hours") && l.contains("The path"))) bad.add("blocks in nested groups are one paragraph: " + md);
            }
            if (pdf.getName().equals("tagged_captions.pdf")) {       // HTML takes a <figcaption> in a figure, a <caption> first in its table
                String html = new String(to(Files.readAllBytes(pdf.toPath()), "html"), StandardCharsets.UTF_8).replaceAll(">\\s+", ">").replaceAll("\\s+<", "<").replaceAll("<span[^>]*pagebreak[^>]*></span>", "");
                if (html.contains("<figcaption")) bad.add("a <figcaption> stands outside a figure");
                for (String w : List.of("<p class=\"caption\">Figure 1: The jetty, drawn from memory.</p>", "<table><caption>Table 1: The range of a lamp.</caption><tr>",
                        "<p class=\"caption\">What the keeper carries</p><ul>"))
                    if (!html.contains(w)) bad.add("the HTML does not hold " + w);
                String md = new String(to(Files.readAllBytes(pdf.toPath()), "md"), StandardCharsets.UTF_8);
                for (String w : List.of("Figure 1: The jetty", "Table 1: The range", "What the keeper carries")) if (!md.contains(w)) bad.add("the Markdown lost the caption « " + w + " »");
            }
            if (pdf.getName().equals("tagged.pdf")) {                // its callout: two loose Spans, one paragraph
                String md = new String(to(Files.readAllBytes(pdf.toPath()), "md"), StandardCharsets.UTF_8);
                if (md.lines().noneMatch(l -> l.contains("Un encadre ecrit en deux morceaux")))
                    bad.add("the callout's two pieces are not one paragraph");
            }
        }
        return bad;
    }

    /** Every heading reads as its words, whatever wraps them: a heading whose text sits in a Div (as Typst
     *  writes them) read as nothing, and the contents of every EPUB said « Heading 1 ». */
    private static void headingWords(OCDStructNode n, OCDIndex ix, List<String> bad) {
        if (n.type() == OCDStructNode.Type.HEADING && ix.text(n).isBlank()) bad.add("an H" + n.level() + " reads as nothing");
        for (OCDStructNode c : n.children()) headingWords(c, ix, bad);
    }

    private static int headings(OCDStructNode n) {
        int k = n.type() == OCDStructNode.Type.HEADING ? 1 : 0;
        for (OCDStructNode c : n.children()) k += headings(c);
        return k;
    }

    /** Every paragraph a PDF/UA heading references carries that heading's role. */
    private static void headingRoles(OCDStructNode n, OCDDocument model, List<String> bad) {
        if (n.type() == OCDStructNode.Type.HEADING)
            for (var r : n.refs()) {
                String want = "heading-" + Math.max(1, Math.min(6, n.level()));
                OCDParagraph p = model.page(r.page()).nodes().filter(OCDParagraph.class::isInstance).map(OCDParagraph.class::cast)
                        .filter(q -> r.nodeId().equals(q.id()) || q.children().stream().anyMatch(c -> r.nodeId().equals(c.id())))
                        .findFirst().orElse(null);
                if (p != null && !want.equals(p.role())) bad.add("heading " + r.nodeId() + " has role " + p.role() + ", the tags say " + want);
            }
        for (OCDStructNode c : n.children()) headingRoles(c, model, bad);
    }

    private static void tokens(PDStructureElement e, List<String> out) {
        String t = e.getStandardStructureType();
        if ("TOCI".equals(t)) t = "LI";                                   // a contents entry is an item of the TOC
        if (t != null && t.matches("H[1-6]?|P|L|LI")) out.add(t + (marks(e) ? "*" : ""));
        for (Object k : e.getKids())
            if (k instanceof PDStructureElement c && !"LBody".equals(c.getStandardStructureType())) tokens(c, out);
            else if (k instanceof PDStructureElement body) for (Object kk : body.getKids()) if (kk instanceof PDStructureElement c) tokens(c, out);
    }

    /** Whether the element marks content of its own — directly, or through its LBody. */
    private static boolean marks(PDStructureElement e) {
        for (Object k : e.getKids())
            if (k instanceof Integer || k instanceof PDMarkedContentReference) return true;
            else if (k instanceof PDStructureElement c && "LBody".equals(c.getStandardStructureType()) && marks(c)) return true;
        return false;
    }

    private static void tokens(OCDStructNode n, List<String> out) {
        String t = switch (n.type()) {
            case HEADING   -> n.level() > 0 ? "H" + n.level() : "H";
            case PARAGRAPH -> "P";
            case LIST      -> "L";
            case ITEM      -> "LI";
            default        -> null;
        };
        if (t != null) out.add(t + (n.refs().isEmpty() ? "" : "*"));
        for (OCDStructNode c : n.children()) tokens(c, out);
    }

    private static void refs(OCDStructNode n, Set<OCDStructNode.Ref> seen, List<String> bad) {
        for (var r : n.refs()) if (!seen.add(r)) bad.add("node " + r.nodeId() + " on page " + (r.page() + 1) + " claimed twice");
        for (OCDStructNode c : n.children()) refs(c, seen, bad);
    }

    private static List<String> straddle(OCDDocument doc) {
        List<String> bad = new ArrayList<>();
        for (int p = 0; p < doc.pageCount(); p++) {
            List<OCDNode> all = doc.page(p).nodes().toList();
            for (OCDNode n : all) {
                if (!(n instanceof OCDParagraph para)) continue;
                Set<OCDNode> mine = Collections.newSetFromMap(new IdentityHashMap<>());
                para.stream().forEach(mine::add);
                double lo = mine.stream().filter(k -> k != para && !(k instanceof OCDBreak)).mapToDouble(OCDNode::z).min().orElse(0);
                double hi = mine.stream().filter(k -> k != para && !(k instanceof OCDBreak)).mapToDouble(OCDNode::z).max().orElse(0);
                for (OCDNode o : all)
                    if (!mine.contains(o) && !(o instanceof OCDParagraph) && !(o instanceof OCDBreak) && o.z() > lo && o.z() < hi)
                        bad.add("p" + (p + 1) + " " + para.id() + " spans z " + lo + ".." + hi + " over " + o.id());
            }
        }
        return bad;
    }

    // ── CLIPS ────────────────────────────────────────────────────────────────────

    private static List<String> clips(OCDDocument... docs) {
        List<String> bad = new ArrayList<>();
        for (OCDDocument doc : docs)
            for (int p = 0; p < doc.pageCount(); p++) {
                OCDPage page = doc.page(p);
                String where = "p" + (p + 1);
                page.nodes().filter(n -> n.clipId() != null && !page.clips().containsKey(n.clipId()))
                        .forEach(n -> bad.add(where + " " + n.id() + " names missing clip " + n.clipId()));
            }
        return bad;
    }

    // ── COPY ─────────────────────────────────────────────────────────────────────

    /** Page surgery duplicates pages with {@link OCDPage#copy}: a field it forgets reaches the output as a
     *  difference here, and a shared list (an alias) shows when the copy is edited. */
    private static List<String> copies(OCDDocument doc) {
        List<String> bad = new ArrayList<>();
        var glyphs = new SvgOcdWriter.Fonts(doc);
        for (int i = 0; i < doc.pageCount(); i++) {
            OCDPage page = doc.page(i), copy = page.copy();
            String before = SvgOcdWriter.render(doc, page, glyphs);
            if (!before.equals(SvgOcdWriter.render(doc, copy, glyphs))) bad.add("p" + (i + 1) + " copy projects differently");
            copy.content().clear();
            copy.links().clear();
            if (!before.equals(SvgOcdWriter.render(doc, page, glyphs))) bad.add("p" + (i + 1) + " copy is aliased to the page");
        }
        return bad;
    }

    // ── DRAWN ────────────────────────────────────────────────────────────────────

    /** The SVG and EPUB pages write each glyph as the codepoint {@link OCDFont#drawCodepoints} names, in a face
     *  compiled from the model: that codepoint must map, in the compiled font's OWN cmap (parsed back by
     *  FontBox), to that glyph. The font's glyphs are dense in model-gid order, .notdef first. */
    private static List<String> drawn(OCDDocument doc) throws Exception {
        List<String> bad = new ArrayList<>();
        Map<String, org.apache.fontbox.ttf.CmapLookup> cmaps = new HashMap<>();
        for (int i = 0; i < doc.pageCount(); i++) {
            for (OCDText t : doc.page(i).texts().toList()) {
                OCDFont f = doc.findFont(t.fontId());
                if (f == null) continue;
                org.apache.fontbox.ttf.CmapLookup cmap = cmaps.get(f.id());
                if (cmap == null) {
                    byte[] otf = sugarcube.jexter.font.JxFont.toOtf(f);
                    try (var font = new org.apache.fontbox.ttf.OTFParser().parse(new org.apache.pdfbox.io.RandomAccessReadBuffer(otf))) {
                        cmap = font.getUnicodeCmapLookup();
                    }
                    cmaps.put(f.id(), cmap);
                }
                List<Integer> order = new ArrayList<>(new TreeSet<>(f.glyphs().keySet()));
                for (OCDText.Glyph g : t.glyphs()) {
                    if (!f.hasGlyph(g.gid())) continue;
                    Integer cp = f.drawCodepoints().get(g.gid());
                    int want = order.indexOf(g.gid()) + 1;
                    if (cp == null) bad.add("p" + (i + 1) + " " + f.id() + " gid " + g.gid() + " has no codepoint");
                    else if (cmap.getGlyphId(cp) != want)
                        bad.add("p" + (i + 1) + " " + f.id() + " gid " + g.gid() + " (" + g.unicode() + ") drawn by U+"
                                + Integer.toHexString(cp) + " which the font maps to glyph " + cmap.getGlyphId(cp) + ", not " + want);
                }
            }
        }
        return bad.size() > 5 ? bad.subList(0, 5) : bad;
    }

    // ── EDITED ───────────────────────────────────────────────────────────────────

    private static List<String> edited(byte[] good, Path tmp) throws Exception {
        List<String> bad = new ArrayList<>();
        // The cover is page 1 rasterized (FORMAT §A2 "cover"): kept while page 1 is the page it was made
        // from, dropped the moment page 1 is edited outside the engine — even by one byte.
        OCDDocument same = OCDReader.read(tmpWrite(tmp, good));
        if (same.cover() == null) bad.add("the cover of an unedited container was not kept");
        Path touched = tmp.resolve("touched.ocd.epub");
        Files.write(touched, onPage(good, s -> s + "\n"));
        if (OCDReader.read(touched.toFile()).cover() != null) bad.add("page 1 was edited and its stale cover was kept");

        var m = java.util.regex.Pattern.compile("<path id=\"([^\"]+)\"[^>]* transform=\"").matcher(member(good, PAGE));
        if (!m.find()) return bad;                                     // no content path on page 1
        String id = m.group(1), at = m.group();
        Path f = tmp.resolve("edited.ocd.epub");
        Files.write(f, onPage(good, s -> once(s, at, at + "translate(7 0) ")));
        double before = pathX(same, id), after = pathX(OCDReader.read(f.toFile()), id);
        if (Math.abs(after - before - 7) >= TOLERANCE) bad.add(id + " moved by " + (after - before) + ", expected 7");
        return bad;
    }

    private static File tmpWrite(Path tmp, byte[] bytes) throws Exception {
        Path f = tmp.resolve("unedited.ocd.epub");
        Files.write(f, bytes);
        return f.toFile();
    }

    private static double pathX(OCDDocument d, String id) {
        return d.page(0).nodes().filter(n -> id.equals(n.id())).findFirst().orElseThrow().bounds().x();
    }

    // ── UA ───────────────────────────────────────────────────────────────────────

    private static final Set<String> PAINTS = Set.of("Tj", "TJ", "'", "\"", "Do", "f", "F", "f*", "B", "B*", "b", "b*", "S", "s", "sh", "BI");

    /** A tagged PDF is the untagged one, marked: the same pixels, every mark owned, the tree read back as written. */
    private static List<String> ua(byte[] src, OCDDocument model) throws Exception {
        List<String> bad = new ArrayList<>();
        byte[] tagged = Conversion.convert(src, "pdf", Map.of("tagged", "true")).bytes();
        byte[] plain  = Conversion.convert(src, "pdf", Map.of("selectable", "true")).bytes();
        try (PDDocument t = Loader.loadPDF(tagged); PDDocument u = Loader.loadPDF(plain)) {
            PDFRenderer rt = new PDFRenderer(t), ru = new PDFRenderer(u);
            rt.setAnnotationsFilter(a -> false);
            ru.setAnnotationsFilter(a -> false);
            for (int i = 0; i < t.getNumberOfPages(); i++)
                if (!samePixels(rt.renderImage(i, 1f), ru.renderImage(i, 1f))) bad.add("page " + (i + 1) + " paints otherwise tagged");
            var cat = t.getDocumentCatalog();
            var root = cat.getStructureTreeRoot();
            if (root == null) return List.of("no StructTreeRoot");
            if (cat.getMarkInfo() == null || !cat.getMarkInfo().isMarked()) bad.add("not /Marked");
            if (cat.getLanguage() == null || cat.getLanguage().isBlank()) bad.add("no /Lang");
            if (cat.getViewerPreferences() == null || !cat.getViewerPreferences().displayDocTitle()) bad.add("no DisplayDocTitle");
            String title = t.getDocumentInformation().getTitle();
            if (title == null || title.isBlank()) bad.add("no title");
            else if (cat.getMetadata() == null || !new String(cat.getMetadata().toByteArray(), StandardCharsets.UTF_8).contains("<pdfuaid:part>1</pdfuaid:part>"))
                bad.add("no XMP pdfuaid:part 1");
            var parents = root.getParentTree();
            for (int i = 0; i < t.getNumberOfPages(); i++) marked(t.getPage(i), i, parents, bad);
            List<Integer> levels = new ArrayList<>();
            for (Object k : root.getKids()) if (k instanceof PDStructureElement e) written(e, levels, bad);
            for (int i = 0, prev = 0; i < levels.size(); prev = levels.get(i++))
                if (levels.get(i) > prev + 1) { bad.add("headings H" + prev + " then H" + levels.get(i)); break; }
        }
        if (!bad.isEmpty()) return bad;
        OCDDocument back = PdfImporter.convert(tagged, ConvertOptions.defaults());
        OCDStructure pdfTree = back.structureById("pdf");
        if (pdfTree == null) return model.structure() == null ? bad : List.of("read back with no \"pdf\" structure");
        List<String> want = new ArrayList<>(), got = new ArrayList<>();
        uaTokens(model.structure(), OCDIndex.of(model), want);
        uaTokens(pdfTree.root(), OCDIndex.of(back), got);
        if (!want.equals(got)) {
            int i = 0;
            while (i < Math.min(want.size(), got.size()) && want.get(i).equals(got.get(i))) i++;
            bad.add("tree read back differs at element " + i + ": written " + (i < want.size() ? want.get(i) : "(end)")
                    + ", read " + (i < got.size() ? got.get(i) : "(end)") + " (" + want.size() + " / " + got.size() + ")");
        }
        return bad;
    }

    private static boolean samePixels(BufferedImage a, BufferedImage b) {
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) return false;
        for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) if (a.getRGB(x, y) != b.getRGB(x, y)) return false;
        return true;
    }

    /** Every painting operator of the page's stream inside an MCID or an artifact; every MCID once, its parent
     *  the element that names it; every annotation reached from its element's OBJR. */
    private static void marked(PDPage page, int i, org.apache.pdfbox.pdmodel.common.PDNumberTreeNode parents, List<String> bad) throws Exception {
        var parser = new org.apache.pdfbox.pdfparser.PDFStreamParser(page);
        Deque<Integer> stack = new ArrayDeque<>();          // per open sequence: its MCID, -1 an artifact, -2 neither
        List<Object> operands = new ArrayList<>();
        Set<Integer> mcids = new TreeSet<>();
        int unmarked = 0;
        for (Object tok = parser.parseNextToken(); tok != null; tok = parser.parseNextToken()) {
            if (!(tok instanceof org.apache.pdfbox.contentstream.operator.Operator op)) { operands.add(tok); continue; }
            String name = op.getName();
            if (name.equals("BDC") || name.equals("BMC")) {
                Object tag = operands.isEmpty() ? null : operands.get(0), props = operands.size() > 1 ? operands.get(1) : null;
                int mcid = props instanceof org.apache.pdfbox.cos.COSDictionary d ? d.getInt(org.apache.pdfbox.cos.COSName.MCID, -2) : -2;
                if (tag instanceof org.apache.pdfbox.cos.COSName n && n.getName().equals("Artifact")) mcid = -1;
                if (mcid >= 0 && !mcids.add(mcid)) bad.add("p" + (i + 1) + " MCID " + mcid + " used twice");
                stack.push(mcid);
            } else if (name.equals("EMC")) { if (!stack.isEmpty()) stack.pop(); }
            else if (PAINTS.contains(name) && stack.stream().noneMatch(m -> m >= -1)) unmarked++;
            operands.clear();
        }
        if (unmarked > 0) bad.add("p" + (i + 1) + ": " + unmarked + " painting operators neither tagged nor artifact");
        if (!mcids.isEmpty()) {
            Object v = parents == null ? null : parents.getValue(page.getStructParents());
            var arr = v instanceof org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDParentTreeValue pv
                    && pv.getCOSObject() instanceof org.apache.pdfbox.cos.COSArray a ? a : null;
            if (arr == null) bad.add("p" + (i + 1) + ": no parent-tree entry");
            else for (int m : mcids) {
                if (m >= arr.size() || !(arr.getObject(m) instanceof org.apache.pdfbox.cos.COSDictionary d)) { bad.add("p" + (i + 1) + " MCID " + m + " has no parent"); continue; }
                PDStructureElement e = new PDStructureElement(d);
                boolean holds = false;
                for (Object k : e.getKids())
                    holds |= k instanceof Integer n && n == m && e.getPage() != null && e.getPage().getCOSObject() == page.getCOSObject()
                          || k instanceof PDMarkedContentReference r && r.getMCID() == m && r.getPage() != null && r.getPage().getCOSObject() == page.getCOSObject();
                if (!holds) bad.add("p" + (i + 1) + " MCID " + m + ": its parent " + e.getStructureType() + " does not hold it");
            }
        }
        for (var a : page.getAnnotations()) {
            if (a instanceof org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup) continue;
            Object v = parents == null ? null : parents.getValue(a.getStructParent());
            var d = v instanceof org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDParentTreeValue pv
                    && pv.getCOSObject() instanceof org.apache.pdfbox.cos.COSDictionary x ? x : null;
            boolean held = false;
            if (d != null) for (Object k : new PDStructureElement(d).getKids())
                held |= k instanceof org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDObjectReference o
                        && o.getReferencedObject() != null && o.getReferencedObject().getCOSObject() == a.getCOSObject();
            if (!held) bad.add("p" + (i + 1) + ": a " + a.getSubtype() + " annotation is in no element");
            if (a.getContents() == null || a.getContents().isBlank()) bad.add("p" + (i + 1) + ": a " + a.getSubtype() + " annotation says nothing");
        }
        if (!page.getAnnotations().isEmpty() && !org.apache.pdfbox.cos.COSName.S.equals(page.getCOSObject().getCOSName(org.apache.pdfbox.cos.COSName.getPDFName("Tabs"))))
            bad.add("p" + (i + 1) + ": annotations, no /Tabs /S");
    }

    /** The written tree: the heading levels in order, and an /Alt on every figure and formula. */
    private static void written(PDStructureElement e, List<Integer> levels, List<String> bad) {
        String t = e.getStructureType();
        if (t.matches("H[1-6]")) levels.add(t.charAt(1) - '0');
        if ((t.equals("Figure") || t.equals("Formula")) && (e.getAlternateDescription() == null || e.getAlternateDescription().isBlank()))
            bad.add("a " + t + " with no /Alt");
        for (Object k : e.getKids()) if (k instanceof PDStructureElement c) written(c, levels, bad);
    }

    private static void formulas(PDStructureElement e, List<String> alts) {
        if ("Formula".equals(e.getStructureType())) alts.add(e.getAlternateDescription());
        for (Object k : e.getKids()) if (k instanceof PDStructureElement c) formulas(c, alts);
    }

    /** The elements a reader meets, in order: each block that reads as words, with its words (white space aside). */
    private static void uaTokens(OCDStructNode n, OCDIndex ix, List<String> out) {
        String t = switch (n.type()) {
            case HEADING -> "H"; case PARAGRAPH -> "P"; case LIST -> "L"; case ITEM -> "LI";
            case TABLE -> "Table"; case ROW -> "TR"; case CELL -> n.header() != OCDStructNode.HeaderKind.NONE ? "TH" : "TD"; case FIGURE -> "Figure";
            case CAPTION -> "Caption"; case FORMULA -> "Formula"; case NOTE -> "Note"; case QUOTE -> "Quote";
            default -> null;
        };
        if (t != null) {
            String w = ix.text(n).replaceAll("\\s+", "");
            if (!w.isEmpty()) out.add(t + " " + w);
        }
        for (OCDStructNode c : n.children()) uaTokens(c, ix, out);
    }

    // ── JPX: a JPEG 2000 picture takes its /Mask (PDFBox reads no JPX here: no fixture of the corpus could compare) ──
    /** 16 × 16 of (40, 50, 60), a bare codestream: OpenJPEG's, there is no encoder here. */
    private static final String JPX = "/0//UQAvAAAAAAAQAAAAEAAAAAAAAAAAAAAAEAAAABAAAAAAAAAAAAADBwEBBwEBBwEB/1IADAAAAAEAAAQEAAH/XAAEQED/ZAAlAAFDcmVhdGVkIGJ5IE9wZW5KUEVHIHZlcnNpb24gMi41LjT/kAAKAAAAAABcAAH/k8+0SBFQVK/0nSMkAAAAAAGEhL//f8+0bBFQVK/0x7A3AAAAAGEhL/woTAAAAAAMJCX/f8+0YBFQVK/0yCN/gAAAAAGEhL9o8AAAAwkJf//Z";
    private static List<String> jpx() throws Exception {
        List<String> bad = new ArrayList<>();
        for (boolean turned : new boolean[] { false, true }) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (PDDocument pdf = new PDDocument()) {
                var page = new org.apache.pdfbox.pdmodel.PDPage(new org.apache.pdfbox.pdmodel.common.PDRectangle(64, 64));
                pdf.addPage(page);
                byte[] bits = new byte[32 * 4];                                   // 32 × 32, twice the picture's: its left half says 1
                for (int i = 0; i < bits.length; i++) bits[i] = (byte) (i % 4 < 2 ? 0xFF : 0);
                var mask = new org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject(pdf, new java.io.ByteArrayInputStream(bits), null, 32, 32, 1, org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray.INSTANCE);
                mask.getCOSObject().removeItem(org.apache.pdfbox.cos.COSName.COLORSPACE);
                mask.setStencil(true);
                if (turned) mask.setDecode(new org.apache.pdfbox.cos.COSArray(List.of(org.apache.pdfbox.cos.COSInteger.ONE, org.apache.pdfbox.cos.COSInteger.ZERO)));
                var picture = new org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject(pdf, new java.io.ByteArrayInputStream(Base64.getDecoder().decode(JPX)),
                        org.apache.pdfbox.cos.COSName.JPX_DECODE, 16, 16, 8, org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB.INSTANCE);
                picture.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.MASK, mask);
                try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(pdf, page)) { cs.drawImage(picture, 0, 0, 64, 64); }
                pdf.save(out);
            }
            OCDDocument doc = PdfImporter.convert(out.toByteArray(), new ConvertOptions());
            var m = OCDRenderer.render(doc.page(0), doc, 72, false);
            int left = m.getRGB(15, 32) & 0xFFFFFF, right = m.getRGB(48, 32) & 0xFFFFFF;
            if (left != (turned ? 0x28323C : 0xFFFFFF) || right != (turned ? 0xFFFFFF : 0x28323C))   // 1: not painted, unless Decode turns it
                bad.add("a /Mask" + (turned ? " with its Decode turned" : "") + String.format(": left %06x, right %06x", left, right));
        }
        // what was lossy is stored as a JPEG again: its colours whole (red and blue columns a pixel wide; halved, both turn purple)
        BufferedImage stripes = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) stripes.setRGB(x, y, x % 2 == 0 ? 0xC02020 : 0x2020C0);
        BufferedImage back = sugarcube.jexter.core.JxRaster.decode(sugarcube.jexter.core.JxRaster.jpeg(stripes), "stripes");
        int off = 0;
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) for (int c = 0; c < 24; c += 8) off = Math.max(off, Math.abs((back.getRGB(x, y) >> c & 255) - (stripes.getRGB(x, y) >> c & 255)));
        if (off > 24) bad.add("a decoded picture stored as JPEG moves a colour by " + off + " levels");
        return bad;
    }

    // ── REDACT: a word redacted is gone from the model, the PDF and the picture, its halo and its shadow with it ──
    private static List<String> redact() throws Exception {
        List<String> bad = new ArrayList<>();
        var white = sugarcube.jexter.redact.RedactionAudit.audit(PdfImporter.convert(CORPUS.resolve("text_on_disc.pdf").toFile())).findings();
        if (white.size() != 1 || !white.getFirst().text().equals("Unseen")) bad.add("white on white: " + white + ", not « Unseen » alone");
        for (String word : List.of("Haloed", "Shadowed", "Seen under", "Copied exactly")) {
            OCDDocument doc = PdfImporter.convert(CORPUS.resolve("text_doubled.pdf").toFile());
            var found = sugarcube.jexter.redact.Redactor.match(doc, word);
            if (found.findings().size() != 1) { bad.add(word + ": matched " + found.findings().size() + " times"); continue; }
            sugarcube.jexter.core.JxRect zone = found.findings().getFirst().rect();
            sugarcube.jexter.redact.Redactor.apply(doc, sugarcube.jexter.redact.Redactor.Zones.of(found), 0xFF000000);
            if (doc.page(0).texts().anyMatch(t -> squeeze(t.text()).contains(squeeze(word)))) bad.add(word + ": still in the model");
            long left = doc.page(0).nodes().filter(n -> n instanceof sugarcube.jexter.ocd.model.OCDEcho && n.bounds().intersects(zone)).count();
            if (left > 0) bad.add(word + ": " + left + " echo(es) left beside it");
            byte[] pdf = Conversion.convert(doc, "pdf", Map.of("selectable", "true")).bytes();
            try (PDDocument out = Loader.loadPDF(pdf)) {
                if (squeeze(new org.apache.pdfbox.text.PDFTextStripper().getText(out)).contains(squeeze(word))) bad.add(word + ": still in the PDF's text");
                BufferedImage m = new org.apache.pdfbox.rendering.PDFRenderer(out).renderImage(0, 2);
                int h = m.getHeight(), odd = 0;
                for (int y = (int) (h - 2 * zone.maxY()) + 2; y < h - 2 * zone.y() - 2; y++)
                    for (int x = (int) (2 * zone.x()) + 2; x < 2 * zone.right() - 2; x++) if ((m.getRGB(x, y) & 0xFFFFFF) != 0) odd++;
                if (odd > 0) bad.add(word + ": " + odd + " pixels of the zone show something");
            }
        }
        byte[] covered = Files.readAllBytes(CORPUS.resolve("doc_covered.pdf"));
        for (byte[] in : List.of(covered, to(covered, "ocd"))) {                             // the source, and the model read back
            Path at = Files.write(Files.createTempFile("covered", ""), in);
            OCDDocument doc = Conversion.load(at.toFile(), ConvertOptions.defaults());
            Files.delete(at);
            var hidden = sugarcube.jexter.redact.RedactionAudit.audit(doc).findings().stream().map(f -> squeeze(f.text())).sorted().toList();
            if (!hidden.equals(List.of("Hiddenbyhighlight", "Hiddenbyink", "Hiddenbyline", "Hiddenbypen", "Hiddenbysquare", "Hiddenbystamp", "Hiddenbytextbox"))) bad.add("the audit finds " + hidden);
            else {
                String out = said(Conversion.convert(doc, "pdf", Map.of("redact", "audit", "selectable", "true")).bytes());
                if (out.contains("Hidden")) bad.add("a cover was repaired and its text kept");
                if (!List.of("struck", "framed", "highlighted", "squared", "signed", "through", "stamped").stream().allMatch(w -> out.contains("Seen " + w))) bad.add("a repair took a line plain to see: " + out);
            }
        }
        // what quotes the removed words goes with them: the document's metadata, bookmarks (their children kept), a figure's alt, a formula's MathML
        for (String zones : List.of("1:60,590,300,30", "1:122,590,68,30")) {                 // the line; « John Doe » alone
            OCDDocument doc = PdfImporter.convert(CORPUS.resolve("doc_secret.pdf").toFile());
            var formula = new OCDStructNode(OCDStructNode.Type.FORMULA).math("<math><mi>John</mi></math>").alt("John");
            var line = doc.page(0).texts().filter(t -> t.text().contains("John")).findFirst().orElseThrow();
            doc.structure().add(formula.addRef(0, line.id()));
            doc.structure().add(new OCDStructNode(OCDStructNode.Type.FIGURE).alt("The badge of John Doe"));
            for (String t : List.of("pdf", "epub", "epub-reflow", "ocd", "md", "html")) {
                String out = said(Conversion.convert(doc, t, Map.of("redact", zones, "selectable", "true")).bytes());
                if (out.contains("John") || out.contains("Doe")) bad.add("a redaction leaves the name in " + t);
                if (t.equals("pdf") && !out.contains("A public file")) bad.add("a redaction clears metadata that quotes nothing");
                if (!t.equals("md") && !t.equals("html") && !out.contains("Public line after.")) bad.add(t + ": the redaction lost the bookmark under the one it drops");
            }
        }
        byte[] ocd = to(Files.readAllBytes(CORPUS.resolve("doc_secret.pdf")), "ocd");
        Map<String, byte[]> whole = entries(ocd), patch = entries(Conversion.convert(ocd, "patch", Map.of("redact", "1:60,590,300,30")).bytes());
        String words = new String(patch.getOrDefault("OEBPS/content.opf.metadata", new byte[0]), StandardCharsets.UTF_8);            // as Prism does (redact.js)
        whole.computeIfPresent("OEBPS/content.opf", (k, v) -> new String(v, StandardCharsets.UTF_8).replaceFirst("(?s)<metadata.*?</metadata>", java.util.regex.Matcher.quoteReplacement(words)).getBytes(StandardCharsets.UTF_8));
        patch.remove("OEBPS/content.opf.metadata");
        if (!words.isEmpty()) whole.putAll(patch); else bad.add("a patch says nothing of the package's metadata");
        for (var e : whole.entrySet()) if (new String(e.getValue(), StandardCharsets.UTF_8).contains("John")) bad.add("a patched container keeps the name in " + e.getKey());
        OCDDocument scripted = PdfImporter.convert(CORPUS.resolve("doc_secret.pdf").toFile());    // Markdown lets HTML through: a page's words are no markup
        scripted.structure().add(new OCDStructNode(OCDStructNode.Type.PARAGRAPH).text("Type <script>alert(1)</script> when a < b"));
        scripted.structure().add(new OCDStructNode(OCDStructNode.Type.FIGURE).alt("<img src=x onerror=alert(1)>"));
        String md = sugarcube.jexter.write.MarkdownWriter.toMarkdown(scripted);
        if (md.contains("<script") || md.contains("<img") || md.contains("</")) bad.add("the Markdown lets a page's words through as HTML: " + md);
        if (!md.contains("Type &lt;script>alert(1)&lt;/script> when a < b")) bad.add("the Markdown lost what a page says of HTML: " + md);
        OCDDocument pictured = PdfImporter.convert(CORPUS.resolve("tagged_figure.pdf").toFile());
        if (said(Conversion.convert(pictured, "ocd", Map.of("redact", "1:60,520,50,50")).bytes()).contains("A gradient")) bad.add("the alt of a figure redacted in part is kept");
        return bad;
    }

    // ── TRAITS: what changes nothing in most documents, so that its loss is seen by no other gate ──
    private static List<String> traits() throws Exception {
        List<String> bad = new ArrayList<>();
        byte[] src = Files.readAllBytes(CORPUS.resolve("doc_traits.pdf"));
        byte[] ocd = to(src, "ocd");
        for (byte[] in : List.of(src, ocd)) {                                                 // by the source, and by the container
            String by = in == ocd ? " (through the container)" : "";
            try (PDDocument pdf = Loader.loadPDF(to(in, "pdf"))) {
                var form = pdf.getDocumentCatalog().getAcroForm();
                var field = form == null ? null : form.getField("orphan");
                if (field == null || !field.getValueAsString().equals("Ada")) bad.add("a field whose widget names no page is lost: " + field + by);
                else {
                    if (!field.isRequired()) bad.add("a required field is not required any more" + by);
                    int max = ((org.apache.pdfbox.pdmodel.interactive.form.PDTextField) field).getMaxLen();
                    if (max != 12) bad.add("a field of 12 characters at most takes " + max + by);
                }
                var intents = pdf.getDocumentCatalog().getOutputIntents();
                if (intents.size() != 1 || !"TRAIT_CONDITION".equals(intents.getFirst().getOutputConditionIdentifier())
                        || intents.getFirst().getDestOutputIntent() == null || intents.getFirst().getDestOutputIntent().createInputStream().readAllBytes().length < 1000) bad.add("the output intent is lost" + by);
                float[] colour = pdf.getPage(0).getAnnotations().stream().filter(a -> "Highlight".equals(a.getSubtype()) && a.getColor() != null)
                        .map(a -> a.getColor().getComponents()).findFirst().orElse(new float[3]);
                if (Math.abs(colour[0] - 0.2) + Math.abs(colour[1] - 0.8) + Math.abs(colour[2] - 0.4) > 0.02) bad.add("the highlight's colour is " + Arrays.toString(colour) + by);
                if (!new String(pdf.getPage(0).getContents().readAllBytes(), StandardCharsets.ISO_8859_1).contains("] 5 d"))
                    bad.add("the dash does not start inside its pattern in the PDF" + by);
            }
            // the gradient, before its ramp, on it, past its end: painted twice, never the third
            try (PDDocument pdf = Loader.loadPDF(to(in, "pdf"))) {
                BufferedImage page = new PDFRenderer(pdf).renderImage(0);
                for (int x : new int[] { 90, 200, 350 }) {
                    boolean painted = (page.getRGB(x, 842 - 350) & 0xFFFFFF) != 0xFFFFFF;
                    if (painted == (x == 350)) bad.add("the gradient at x = " + x + (painted ? " goes on past its end" : " is not painted") + by);
                }
            }
            if (!member(to(in, "epub"), "page-001.xhtml").contains("stroke-dashoffset:5")) bad.add("the dash does not start inside its pattern in the EPUB" + by);
            String md = new String(to(in, "md"), StandardCharsets.UTF_8);
            if (!md.contains("\n1. sign the register") || !md.contains("\n3. bring the boat back")) bad.add("a numbered list is not numbered in Markdown" + by);
        }

        OCDDocument utf8 = PdfImporter.convert(CORPUS.resolve("doc_utf8.pdf").toFile());        // PDF 2.0's strings
        String names = utf8.meta().title() + " / " + utf8.outline().getFirst().title() + " / " + utf8.layers().values().iterator().next().name();
        if (!names.equals("Éléphant 表 Ÿ / Première partie ✓ / Brouillon œ")) bad.add("strings in UTF-8 are read as " + names);

        long alone = PdfImporter.convert(CORPUS.resolve("text_type3.pdf").toFile()).page(0).texts()    // letters painted by drawings are words all the same
                .filter(t -> t.isInvisible() && t.glyphs().stream().filter(g -> !g.isBlank()).count() == 1).count();
        if (alone > 0) bad.add(alone + " runs of one letter: the drawings of a word part it");

        if (new String(Conversion.convert(Files.readAllBytes(CORPUS.resolve("text_type3_alone.pdf")), "md", Map.<String, String>of()).bytes(), StandardCharsets.UTF_8).contains("<!--"))
            bad.add("a line of painted letters is a picture");
        PdfImporter.convert(CORPUS.resolve("image_jpeg_marked.pdf").toFile()).images().forEach((ref, b) -> {     // the page's word on a picture is its dictionary's
            String said = new String(b, 0, Math.min(b.length, 4000), StandardCharsets.ISO_8859_1);
            if (said.contains("Exif") || said.contains("ICC_PROFILE")) bad.add("a JPEG keeps what only a browser obeys: " + ref);
        });
        byte[] swatches = Files.readAllBytes(CORPUS.resolve("image_coarse.pdf"));             // large pixels: square, unless the source asks otherwise
        for (String target : List.of("ocd", "epub")) {
            String page = member(Conversion.convert(swatches, target, Map.<String, String>of()).bytes(), "page-001.xhtml");
            if (page.split("<image ", -1).length != 4 || page.replaceAll("(?s)<image [^>]*images/(img_\\d+).*?>", "\n@$1\n").lines().filter(l -> l.startsWith("@")).distinct().count() != 2)
                bad.add("a picture smoothly enlarged is stored once for each size it is drawn at (" + target + ")");
            if (page.split("image-rendering=\"pixelated\"", -1).length != 2) bad.add("of two pictures of large pixels, one is to keep them square (" + target + ")");
        }

        byte[] made = Files.readAllBytes(CORPUS.resolve("doc_metadata.pdf"));                // who made the document, who wrote this file
        for (String tagged : List.of("false", "true")) {
            byte[] out = Conversion.convert(made, "pdf", Map.of("tagged", tagged)).bytes();
            try (PDDocument pdf = Loader.loadPDF(out)) {
                var info = pdf.getDocumentInformation();
                String said = info.getCreator() + " / " + info.getProducer() + " / " + info.getCreationDate().getTimeInMillis() + " / " + info.getModificationDate().getTimeInMillis();
                String want = "A Word Processor / Sugarcube jexter / 1100000000000 / " + sugarcube.jexter.core.JxClock.millis();
                if (!said.equals(want)) bad.add("the PDF's properties say " + said + ", expected " + want);
                var meta = pdf.getDocumentCatalog().getMetadata();
                String xmp = meta == null ? "" : new String(meta.toByteArray(), StandardCharsets.UTF_8);
                for (String w : List.of("<xmp:CreatorTool>A Word Processor<", "<pdf:Producer>Sugarcube jexter<", "<stEvt:softwareAgent>Some PDF Library 9<", "Author AUTHOR_TOKEN", "KEYWORD_TOKEN", "TITLE_TOKEN", "SUBJECT_TOKEN"))
                    if (!xmp.contains(w)) bad.add("the PDF's XMP lacks " + w);
            }
            OCDMeta again = PdfImporter.convert(out, ConvertOptions.defaults()).meta();
            if (!(again.creator() + " / " + again.producer()).equals("A Word Processor / Some PDF Library 9")) bad.add("read again, the PDF comes from " + again.creator() + " / " + again.producer());
        }
        return bad;
    }

    /** Everything a file says in clear: a PDF's text and bookmarks, else its text or its members' ({@code UTF-8}). */
    private static String said(byte[] file) throws Exception {
        if (file[0] == 'P') {
            StringBuilder all = new StringBuilder();
            for (var e : entries(file).entrySet()) all.append(e.getKey()).append('\n').append(new String(e.getValue(), StandardCharsets.UTF_8));
            return all.toString();
        }
        if (file[0] != '%') return new String(file, StandardCharsets.UTF_8);
        try (PDDocument pdf = Loader.loadPDF(file)) {
            List<String> marks = new ArrayList<>();
            var outline = pdf.getDocumentCatalog().getDocumentOutline();
            if (outline != null) for (PDOutlineItem o : outline.children()) bookmarks(pdf, o, marks);
            var info = pdf.getDocumentInformation();
            return new org.apache.pdfbox.text.PDFTextStripper().getText(pdf) + marks + info.getTitle() + info.getSubject() + info.getAuthor() + info.getKeywords();
        }
    }

    // ── FORMAT: the document says what the engine writes ──
    /** FORMAT.md states this version, and names every attribute, node kind and member the corpus' containers hold; and a
     *  node of any kind keeps its name and role, a run its tabs. */
    private static List<String> format(List<Path> pdfs, Path tmp) throws Exception {
        List<String> bad = new ArrayList<>();
        String spec = Files.readString(Path.of("doc/FORMAT.md")), v = sugarcube.jexter.ocd.io.OCDVocab.VERSION;
        if (!spec.contains("current version\n**" + v + "**")) bad.add("FORMAT.md does not open on version " + v);
        if (!spec.contains("\n| " + v + " | ")) bad.add("FORMAT.md, « Versions », has no line for " + v);
        for (var m = java.util.regex.Pattern.compile("(?:data-version|\"version\": )=?\"(\\d+)\"").matcher(spec); m.find(); )
            if (!m.group(1).equals(v)) bad.add("FORMAT.md shows version " + m.group(1) + " in an example");
        Set<String> said = new TreeSet<>();
        for (Path pdf : pdfs) {
            byte[] c = to(Files.readAllBytes(pdf), "ocd");
            try (var in = new ZipInputStream(new java.io.ByteArrayInputStream(c))) {
                for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                    if (!e.getName().matches("OEBPS/pages/.*")) continue;
                    var m = java.util.regex.Pattern.compile(" (data-[a-z-]+)=|data-ocd=\"([a-z]+)\"").matcher(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                    while (m.find()) said.add(m.group(1) != null ? m.group(1) : "data-ocd=\"" + m.group(2));
                }
            }
        }
        for (String s : said) if (!spec.contains(s)) bad.add("a page says " + s + ", which FORMAT.md does not");

        String usage = Files.readString(Path.of("doc/USAGE.md"));                 // and USAGE.md names every target and option
        for (String t : Conversion.targets()) if (!usage.contains("`" + t + "`")) bad.add("USAGE.md does not name the target " + t);
        for (var o : ConvertOptions.ALL) if (!usage.contains("`" + o.key() + "`")) bad.add("USAGE.md does not name the option " + o.key());

        OCDDocument doc = PdfImporter.convert(CORPUS.resolve("text_doubled.pdf").toFile());
        Conversion.convert(doc, "ocd", Map.<String, String>of());                 // ids are minted
        OCDImage pic = new OCDImage(doc.storeImage("png", sugarcube.jexter.core.JxRaster.png(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB))));
        pic.transform(new sugarcube.jexter.core.JxTransform(20, 0, 0, 20, 300, 20)).id("i900").z(900);
        doc.page(0).add(pic);
        doc.page(0).nodes().filter(n -> n.id() != null).forEach(n -> n.name("a\tname \"of\" " + n.id()).role("role-" + n.id()));
        OCDText tabbed = doc.page(0).texts().findFirst().orElseThrow();
        OCDText.Glyph g = tabbed.glyphs().getFirst();
        tabbed.glyphs().set(0, new OCDText.Glyph(g.gid(), g.x(), "\t"));
        Path at = tmp.resolve("state.ocd.epub");
        try (var out = Files.newOutputStream(at)) { sugarcube.jexter.ocd.io.OcdEpubWriter.write(doc, out, new ConvertOptions()); }
        bad.addAll(samePage("p1", doc.page(0), OCDReader.read(at.toFile()).page(0), true));
        return bad;
    }

    // ── CELL: a gradient seen through a soft mask in a pattern's one cell, where the page puts it (PDFBox does not) ──
    private static List<String> cell(OCDDocument model) throws Exception {
        List<String> bad = new ArrayList<>();
        BufferedImage page = OCDRenderer.render(model.page(0), model, 72, false);
        for (int i = 0; i < 5; i++) {                                              // y down the square, 60 tall from 560
            int y = 6 + i * 12, p = page.getRGB(230, (int) (model.page(0).effectiveBox().height() - 560) + y);
            double a = 1 - (y + 0.5) / 60;
            int red = (int) Math.round(255 - a * (255 - 25.5)), blue = (int) Math.round(120 + a * (204 - 120));
            if (Math.abs((p >> 16 & 255) - red) > 8 || Math.abs((p & 255) - blue) > 8)
                bad.add(String.format("%d down: red %d blue %d, not %d and %d", y, p >> 16 & 255, p & 255, red, blue));
        }
        return bad;
    }

    // ── STENCIL: a one-bit picture painted in an ink stays one bit a pixel, stored once an ink, and goes back as an /ImageMask ──
    private static List<String> stencils(OCDDocument model) throws Exception {
        List<String> bad = new ArrayList<>();
        var refs = new java.util.TreeSet<String>();
        for (int i = 0; i < 2; i++) model.page(i).images().forEach(im -> refs.add(im.resourceRef()));
        if (refs.size() != 5) bad.add(refs.size() + " pictures stored for 5 inks and shapes");
        for (String ref : refs)
            if (ImageIO.read(new java.io.ByteArrayInputStream(model.image(ref))).getColorModel().getPixelSize() != 1) bad.add(ref + " is not one bit a pixel");
        try (PDDocument out = Loader.loadPDF(Conversion.convert(model, "pdf", Map.<String, String>of()).bytes())) {
            for (var n : out.getPage(0).getResources().getXObjectNames())
                if (out.getPage(0).getResources().getXObject(n) instanceof org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject x && !x.isStencil()) bad.add("the PDF holds a stencil as a picture");
        }
        return bad;
    }

    // ── LARGE: a picture decoded ahead of its page is PDFBox's, pixel for pixel; one bit stays one bit; CMYK by the table ──
    private static List<String> large(File pdf, OCDDocument model) throws Exception {
        List<String> bad = new ArrayList<>();
        try (PDDocument src = Loader.loadPDF(pdf)) {
            for (int p = 0; p < src.getNumberOfPages(); p++) {
                var r = src.getPage(p).getResources();
                var drawn = r.getXObject(r.getXObjectNames().iterator().next());
                if (drawn instanceof org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject form) drawn = form.getResources().getXObject(form.getResources().getXObjectNames().iterator().next());
                var theirs = ((org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject) drawn).getImage();
                byte[] held = model.image(model.page(p).images().findFirst().orElseThrow().resourceRef());
                var ours = sugarcube.jexter.core.JxRaster.decode(held, "page " + p);
                boolean cmyk = p == 4 || p == 5;
                if (p < 4 && ours.getColorModel().getPixelSize() != 1) bad.add("page " + (p + 1) + ": a scan of one bit a pixel is stored with " + ours.getColorModel().getPixelSize());
                int worst = 0;
                long off = 0, far = 0;
                for (int y = 0; y < ours.getHeight(); y++) for (int x = 0; x < ours.getWidth(); x++) {
                    int a = ours.getRGB(x, y), b = theirs.getRGB(x, y);
                    for (int s = 0; s < 24; s += 8) { int d = Math.abs((a >> s & 255) - (b >> s & 255)); worst = Math.max(worst, d); off += d; if (d > 3) far++; }
                }
                double mean = off / 3.0 / ours.getWidth() / ours.getHeight();
                double share = far / 3.0 / ours.getWidth() / ours.getHeight();
                if (worst > (cmyk ? 20 : 0) || mean > 0.5 || share > 0.004) bad.add("page " + (p + 1) + ": " + worst + " levels from PDFBox at most, " + mean + " on average, " + share + " of them past 3");
            }
        }
        // what the engine wrote, a PDF takes as it lies; what is cut short, calibrated or filtered another way is decoded as any other
        byte[] held = model.image(model.page(model.pageCount() - 1).images().findFirst().orElseThrow().resourceRef());
        var plain = sugarcube.jexter.core.JxPng.plain(held);
        if (plain == null) return List.of("a picture of eight bits is not stored as a PDF takes it");
        try (PDDocument written = Loader.loadPDF(Conversion.convert(model, "pdf", Map.<String, String>of()).bytes())) {
            var r = written.getPage(written.getNumberOfPages() - 1).getResources();
            try (var in = ((org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject) r.getXObject(r.getXObjectNames().iterator().next())).getCOSObject().createRawInputStream()) {
                if (!Arrays.equals(in.readAllBytes(), plain.data())) bad.add("a picture's data is compressed anew in the PDF");
            }
        }
        var theirs = new java.io.ByteArrayOutputStream();
        ImageIO.write(photo(held), "png", theirs);
        if (sugarcube.jexter.core.JxPng.plain(theirs.toByteArray()) != null) bad.add("rows under every filter are taken for rows under one");
        byte[] taller = held.clone();
        java.nio.ByteBuffer.wrap(taller).putInt(20, plain.h() + 1);
        if (sugarcube.jexter.core.JxPng.plain(taller) != null) bad.add("a picture that says more rows than it has is taken as it lies");
        return bad;
    }
    private static BufferedImage photo(byte[] png) throws java.io.IOException {
        BufferedImage in = ImageIO.read(new java.io.ByteArrayInputStream(png)), out = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < out.getHeight(); y++) for (int x = 0; x < out.getWidth(); x++) out.setRGB(x, y, in.getRGB(x, y));
        return out;
    }

    // ── TONES: the page's colours, by the mean of each block of 8 pixels: PIXELS passes a wash 63 levels off ──
    private static List<String> tones(File pdf, OCDDocument model) throws Exception {
        List<String> bad = new ArrayList<>();
        try (PDDocument src = Loader.loadPDF(pdf);
             PDDocument written = Loader.loadPDF(Conversion.convert(model, "pdf", Map.<String, String>of()).bytes())) {
            for (int i = 0; i < src.getNumberOfPages(); i++) {
                BufferedImage source = new PDFRenderer(src).renderImage(i, 1f);
                int ours = blocksOff(source, OCDRenderer.render(model.page(i), model, 72, false)), again = blocksOff(source, new PDFRenderer(written).renderImage(i, 1f));
                if (ours > 0) bad.add("page " + (i + 1) + ": " + ours + " blocks of another colour in the model's render");
                if (again > 0) bad.add("page " + (i + 1) + ": " + again + " blocks of another colour in the written PDF");
            }
        }
        return bad;
    }

    private static int blocksOff(BufferedImage a, BufferedImage b) {
        int off = 0, w = Math.min(a.getWidth(), b.getWidth()), h = Math.min(a.getHeight(), b.getHeight());
        for (int y = 0; y + 8 <= h; y += 8)
            for (int x = 0; x + 8 <= w; x += 8) {
                int[] d = new int[3];
                for (int k = 0; k < 64; k++) {
                    int p = a.getRGB(x + k % 8, y + k / 8), q = b.getRGB(x + k % 8, y + k / 8);
                    for (int c = 0; c < 3; c++) d[c] += (p >> 8 * c & 255) - (q >> 8 * c & 255);
                }
                if (Math.max(Math.abs(d[0]), Math.max(Math.abs(d[1]), Math.abs(d[2]))) > 64 * TONE) off++;
            }
        return off;
    }
    /** Levels a block's mean may be off: an edge drawn by another engine's anti-aliasing moves it less. */
    private static final int TONE = 14;

    // ── MASKED: a photograph under a soft mask is its own JPEG and a grey picture beside it, in the model and in every target ──
    private static List<String> masked(File pdf, OCDDocument model) throws Exception {
        List<String> bad = new ArrayList<>();
        List<byte[]> jpegs = new ArrayList<>();                                    // the source's, as its producer wrote them
        try (PDDocument src = Loader.loadPDF(pdf)) {
            for (var n : src.getPage(0).getResources().getXObjectNames())
                try (var in = ((org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject) src.getPage(0).getResources().getXObject(n)).getStream().createInputStream(List.of("DCTDecode"))) { jpegs.add(in.readAllBytes()); }
        }
        List<OCDImage> all = model.page(0).images().sorted(Comparator.comparingDouble(OCDNode::z)).toList();
        if (all.size() != 8) return List.of(all.size() + " pictures, expected 8");
        String[] what = { "a JPEG that fades", "a mask of half its size", "a CMYK JPEG", "a deflated JPEG", "a stencil", "a mask that hides nothing", "a matte", "a profile of its own" };
        for (int i = 0; i < 8; i++) {
            OCDImage im = all.get(i);
            byte[] held = model.image(im.resourceRef());
            if (im.hasMask() != (i < 5 || i == 7)) bad.add(what[i] + ": mask " + im.maskRef());
            if (!"jpg".equals(im.format()) != (i == 6)) bad.add(what[i] + ": stored as " + im.resourceRef());
            if (i != 6 && jpegs.stream().anyMatch(j -> Arrays.equals(j, held)) == (i == 2 || i == 7)) bad.add(what[i] + (i == 2 || i == 7 ? ": its JPEG travels bare, and shows other colours" : ": not the source's own JPEG"));
            if (im.hasMask() && ImageIO.read(new java.io.ByteArrayInputStream(model.image(im.maskRef()))).getRaster().getNumBands() != 1) bad.add(what[i] + ": its mask is not grey");
        }
        if (!all.get(0).resourceRef().equals(all.get(1).resourceRef())) bad.add("one photograph under two masks is stored twice");
        if (all.get(4).pixelWidth() != 800) bad.add("a stencil finer than its picture: " + all.get(4).pixelWidth() + " pixels wide, expected 800");
        // the PDF: the same JPEG, its mask an /SMask
        try (PDDocument out = Loader.loadPDF(Conversion.convert(model, "pdf", Map.<String, String>of()).bytes())) {
            int dct = 0, soft = 0;
            for (var n : out.getPage(0).getResources().getXObjectNames())
                if (out.getPage(0).getResources().getXObject(n) instanceof org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject x && String.valueOf(x.getCOSObject().getFilters()).contains("DCTDecode")) {
                    dct++;
                    if (x.getSoftMask() != null) soft++;
                    try (var in = x.getCOSObject().createRawInputStream()) { byte[] b = in.readAllBytes(); if (model.images().values().stream().noneMatch(v -> Arrays.equals(v, b))) bad.add("the PDF wrote a photograph anew"); }
                }
            if (dct != 7 || soft != 6) bad.add("the PDF holds " + dct + " JPEGs, " + soft + " under an /SMask, expected 7 and 6");
        }
        // a book for reading: each picture resized to its page, a mask lossless and saying the same; the reflow's <img> is one file
        Map<String, byte[]> fixed = images(Conversion.convert(PdfImporter.convert(pdf), "epub", Map.of("imageMaxDpi", "72", "imageQuality", "80")).bytes());
        int greys = 0;
        for (var e : fixed.entrySet()) {
            BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(e.getValue()));
            if (img.getRaster().getNumBands() == 3 && img.getWidth() > 341) bad.add("imageMaxDpi left " + e.getKey() + " " + img.getWidth() + " pixels wide");
            if (img.getRaster().getNumBands() != 1 || !e.getKey().endsWith(".png")) continue;
            greys++;
            byte[] v = sugarcube.jexter.core.JxRaster.levels(img);
            int middle = v[img.getHeight() / 4 * img.getWidth() + img.getWidth() / 4] & 255;   // what the source says there
            if (v[0] != 0 || middle != 255 && Math.abs(middle - 202) > 6) bad.add("resized, the mask " + e.getKey() + " says " + (v[0] & 255) + " in its corner, " + middle + " a quarter in");
        }
        if (greys != 5) bad.add(greys + " masks in the fixed EPUB, expected 5: the four of the source, and the opacity of the photograph it holds in one picture");
        int alone = 0;
        for (var e : images(Conversion.convert(PdfImporter.convert(pdf), "epub-reflow", Map.<String, String>of()).bytes()).entrySet()) {
            BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(e.getValue()));
            if (img.getRaster().getNumBands() == 1) bad.add("the reflow book ships a mask alone: " + e.getKey());
            if (e.getKey().endsWith(".jpg") && !e.getKey().contains("cover") && !e.getKey().contains("figure-") && (img.getRGB(0, 0) & 0xF8F8F8) == 0xF8F8F8 && (img.getRGB(img.getWidth() / 2, img.getHeight() / 2) & 0xF8F8F8) != 0xF8F8F8) alone++;
        }
        if (alone != 1) bad.add("the reflow book shows " + alone + " photographs through their mask, expected the one by itself, a JPEG on the page's white");
        String svg = new String(Conversion.convert(model, "svg", Map.<String, String>of()).bytes(), java.nio.charset.StandardCharsets.UTF_8);
        if (svg.contains("../images/") || !svg.contains("<mask") || !svg.contains("data:image/jpeg;base64,")) bad.add("the standalone SVG does not hold its photographs and their masks");
        // redacted: the zone is gone from the photograph and from its mask, and no copy of the whole one is left
        for (int i : new int[] { 0, 2 }) {
            OCDDocument doc = PdfImporter.convert(pdf);
            OCDImage im = doc.page(0).images().sorted(Comparator.comparingDouble(OCDNode::z)).toList().get(i);
            byte[] whole = doc.image(im.resourceRef());
            var b = im.bounds();
            var zone = new sugarcube.jexter.core.JxRect(b.x() + 1, b.y() + 1, 40, 30);
            sugarcube.jexter.redact.Redactor.apply(doc, sugarcube.jexter.redact.Redactor.Zones.parse(String.format(Locale.ROOT, "1:%f,%f,%f,%f", zone.x(), zone.y(), zone.width(), zone.height()), doc), 0xFF000000);
            BufferedImage m = OCDRenderer.render(doc.page(0), doc, 72, false);
            if ((m.getRGB((int) zone.x() + 20, (int) (m.getHeight() - zone.y() - 15)) & 0xFFFFFF) != 0) bad.add(what[i] + ": its redacted zone shows");
            if (im.hasMask()) bad.add(what[i] + ": redacted, it kept its mask");
            boolean shared = i == 0;                                                // still shown, under another mask
            if (doc.images().values().stream().anyMatch(v -> Arrays.equals(v, whole)) != shared) bad.add(what[i] + ": redacted, the whole photograph is " + (shared ? "gone though another shows it" : "still in the document"));
        }
        // redacted on one page, the other left out: the photograph both showed is in no book any more
        var kept = Conversion.convert(Files.readAllBytes(pdf.toPath()), "ocd", Map.of("redact", "2:60,480,300,190", "pages", "2")).bytes();
        long pictures = images(kept).size();
        if (pictures != 1) bad.add("a page set after a redaction left " + pictures + " pictures, expected the redacted one alone");
        return bad;
    }

    // ── DOUBLED: text drawn twice on one spot is one run; a copy that shows stays painted ──
    private static List<String> doubled(OCDDocument model) {
        List<String> bad = new ArrayList<>();
        List<String> runs = model.page(0).texts().map(t -> squeeze(t.text())).toList();
        Map.of("Copiedexactly", 1L, "Outlinedthenfilled", 1L, "Coveredwhole", 1L, "Seenunder", 1L, "Shadowed", 1L, "Haloed", 1L, "Titled", 1L).forEach((t, n) -> {
            long is = runs.stream().filter(t::equals).count();
            if (is != n) bad.add(t + ": " + is + " run(s), not " + n);
        });
        long echoes = model.page(0).nodes().filter(sugarcube.jexter.ocd.model.OCDEcho.class::isInstance).count();
        if (echoes != 3) bad.add(echoes + " echo(es), not the three copies that show");
        return bad;
    }

    // ── LAYERS ───────────────────────────────────────────────────────────────────

    private static List<String> layers(byte[] src, OCDDocument doc) throws Exception {
        List<String> off = new ArrayList<>(), on = new ArrayList<>();
        for (OCDPage p : doc.pages())
            p.nodes().filter(OCDLayerContent.class::isInstance).forEach(l -> {
                String t = squeeze(OCDIndex.text(l));
                if (t.length() >= 4) (doc.hides(l) ? off : on).add(t);
            });
        if (off.isEmpty() && on.isEmpty()) return ok();
        List<String> bad = new ArrayList<>();
        String pages = zipText(Conversion.convert(doc, "ocd", Map.<String, String>of()).bytes());       // kept there, and not displayed
        long hidden = doc.pages().stream().flatMap(OCDPage::nodes).filter(doc::hides).count();
        if (pages.split("display=\"none\"", -1).length - 1 != hidden) bad.add("a browser shows a layer switched off in the container");
        for (String target : List.of("pdf", "epub", "epub-reflow", "md", "html")) {
            byte[] out = Conversion.convert(src, target, Map.of("selectable", "true")).bytes();
            String text = squeeze(switch (target) {
                case "pdf" -> { try (PDDocument d = Loader.loadPDF(out)) { yield new org.apache.pdfbox.text.PDFTextStripper().getText(d); } }
                case "epub", "epub-reflow" -> zipText(out);
                default -> new String(out, StandardCharsets.UTF_8);
            });
            for (String t : off) if (text.contains(t)) bad.add(target + " shows a layer switched off: " + t);
            for (String t : on) if (!text.contains(t)) bad.add(target + " lost a layer left on: " + t);
        }
        return bad;
    }

    /** A bookmark's title, in UTF-8 too, which PDFBox does not read. */
    private static String title(org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem it) {
        byte[] b = it.getCOSObject().getDictionaryObject(org.apache.pdfbox.cos.COSName.TITLE) instanceof org.apache.pdfbox.cos.COSString s ? s.getBytes() : new byte[0];
        return b.length > 2 && b[0] == (byte) 0xEF && b[1] == (byte) 0xBB ? new String(b, 3, b.length - 3, StandardCharsets.UTF_8) : it.getTitle();
    }

    /** Text with every space and markup gap gone: « HIDDEN LAYER » is found however a target spaces it. */
    private static String squeeze(String s) { return s.replaceAll("<[^>]*>", "").replaceAll("\\s+", ""); }

    private static String zipText(byte[] zip) throws Exception {
        StringBuilder b = new StringBuilder();
        try (ZipInputStream z = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; )
                if (e.getName().endsWith(".xhtml") || e.getName().endsWith(".svg")) b.append(new String(z.readAllBytes(), StandardCharsets.UTF_8));
        }
        return b.toString();
    }

    // ── FIGURES ──────────────────────────────────────────────────────────────────

    /** Every painted leaf the elements reach (a ref to a paragraph or a group reaches its leaves), and those two
     *  elements reach. */
    private static void owners(OCDStructNode n, OCDIndex ix, Map<String, OCDStructNode> owner, List<String> twice) {
        for (OCDStructNode.Ref r : n.refs()) {
            OCDNode at = ix.node(r.page(), r.nodeId());
            if (at == null) continue;
            at.stream().filter(x -> !(x instanceof OCDGroup) && x.id() != null).forEach(x -> {
                OCDStructNode was = owner.putIfAbsent(r.page() + "/" + x.id(), n);
                if (was != null && was != n) twice.add("p" + (r.page() + 1) + " " + x.id() + " (" + was.type() + ", " + n.type() + ")");
            });
        }
        for (OCDStructNode c : n.children()) owners(c, ix, owner, twice);
    }

    private static List<String> figures(OCDDocument model, byte[] src) throws Exception {
        List<String> bad = new ArrayList<>();
        OCDStructure s = model.structureById(model.defaultStructureId());
        int figs = 0;
        if (s != null && !"pdf".equals(s.id())) {
            OCDIndex index = OCDIndex.of(model);
            Map<String, OCDStructNode> owner = new HashMap<>();              // one owner a node: a tagged PDF marks it once
            List<String> twice = new ArrayList<>();
            owners(s.root(), index, owner, twice);
            if (!twice.isEmpty()) bad.add(twice.size() + " node(s) read by two elements, " + twice.subList(0, Math.min(4, twice.size())));
            Set<String> shown = new HashSet<>();
            figs = figureRefs(s.root(), model, shown);
            for (int p = 0; p < model.pageCount(); p++) {
                int page = p;
                Map<String, Integer> copies = new HashMap<>();                  // a picture tiled on the page is shown once
                model.page(p).images().forEach(im -> copies.merge(bytesOf(model, im), 1, Integer::sum));
                Set<String> once = new HashSet<>();
                model.page(p).images().filter(im -> index.shows(im) && !sugarcube.jexter.ocd.analysis.Furniture.isRunning(im))
                     .filter(im -> copies.get(bytesOf(model, im)) < 3 || once.add(bytesOf(model, im)))
                     .filter(im -> Math.max(im.ink().width(), im.ink().height()) >= 24)
                     .filter(im -> !framesCopy(model.page(page), im))
                     .filter(im -> !shown.contains(page + "/" + im.id()))
                     .forEach(im -> bad.add("page " + (page + 1) + ": picture " + im.id() + " is in no FIGURE"));
            }
        }
        String book = zipText(to(src, "epub-reflow"));
        int open = 0, drawn = 0;
        for (int at = book.indexOf("<figure"); at >= 0; at = book.indexOf("<figure", at + 1)) {
            open++;
            int end = book.indexOf("</figure>", at);
            if (end > at && book.substring(at, end).contains("<img")) drawn++;
        }
        if (drawn != open) bad.add((open - drawn) + " of " + open + " <figure> without a picture in the reflow book");
        if (current.equals("doc_wallpaper.pdf") && figs != 1) bad.add("a picture tiled six times on the page makes " + figs + " FIGUREs, not 1");
        if (current.equals("doc_confetti.pdf") && figs != 1) bad.add("six tiles strewn down a column make " + figs + " FIGUREs, not 1");
        if (current.equals("doc_two_figures.pdf") && figs != 2) bad.add("two drawings, each with its caption, make " + figs + " FIGUREs, not 2");
        if (s != null && !"pdf".equals(s.id()) && open < figs) bad.add(figs + " FIGUREs, " + open + " drawn in the reflow book");
        // the Markdown has no picture to link to: a FIGURE is docling's placeholder, never a link that leads nowhere
        String md = sugarcube.jexter.write.MarkdownWriter.toMarkdown(model);
        if (md.contains("](#)")) bad.add("the Markdown links a figure to nothing: ](#)");
        if (figs > 0 && !md.contains("<!-- image -->")) bad.add(figs + " FIGUREs, no <!-- image --> in the Markdown");
        return bad;
    }

    private static String bytesOf(OCDDocument model, OCDNode im) {
        byte[] b = model.image(((sugarcube.jexter.ocd.model.OCDImage) im).resourceRef());
        return b == null ? "?" + im.id() : b.length + ":" + java.util.Arrays.hashCode(b);
    }

    /** A picture holding a paragraph of copy whole (100 characters or more) is that text's panel, no figure. */
    private static boolean framesCopy(OCDPage page, OCDNode im) {
        var box = im.ink();
        return page.nodes().filter(n -> n instanceof sugarcube.jexter.ocd.model.OCDParagraph && OCDIndex.text(n).length() >= 100)
                   .map(OCDNode::ink).anyMatch(t -> t.x() >= box.x() && t.y() >= box.y() && t.right() <= box.right() && t.maxY() <= box.maxY());
    }

    /** Count the FIGUREs under {@code n}, and note every node they reach (descendants included) as page/id. */
    private static int figureRefs(OCDStructNode n, OCDDocument model, Set<String> shown) {
        int count = 0;
        if (n.type() == OCDStructNode.Type.FIGURE) {
            count++;
            OCDIndex ix = OCDIndex.of(model);
            for (OCDStructNode.Ref r : n.refs()) {
                OCDNode node = ix.node(r.page(), r.nodeId());
                if (node != null) node.stream().forEach(x -> shown.add(r.page() + "/" + x.id()));
            }
        }
        for (OCDStructNode c : n.children()) count += figureRefs(c, model, shown);
        return count;
    }

    // ── BOOK ─────────────────────────────────────────────────────────────────────

    private static List<String> book(String name, byte[] src) throws Exception {
        List<String> bad = new ArrayList<>();
        Map<String, String> files = new TreeMap<>();
        try (ZipInputStream z = new ZipInputStream(new java.io.ByteArrayInputStream(to(src, "epub-reflow")))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; )
                if (e.getName().endsWith(".xhtml")) files.put(e.getName().substring(e.getName().lastIndexOf('/') + 1), new String(z.readAllBytes(), StandardCharsets.UTF_8));
        }
        String nav = files.remove("nav.xhtml");
        nav = nav.substring(nav.indexOf("epub:type=\"toc\""), nav.indexOf("</nav>"));
        Set<String> targets = new HashSet<>();
        var href = java.util.regex.Pattern.compile("href=\"([^\"]+)\"").matcher(nav);
        while (href.find()) targets.add(href.group(1));
        var heading = java.util.regex.Pattern.compile("<h[1-6] id=\"([^\"]+)\">");
        for (var f : files.entrySet()) {
            String body = f.getValue().substring(f.getValue().indexOf("<body>"));
            String rest = body.replaceAll("(?s)<h[1-6][^>]*>.*?</h[1-6]>", "");
            int text = rest.replaceAll("<[^>]*>", "").strip().length();
            boolean picture = rest.contains("<img") || rest.contains("<table") || rest.contains("<video") || rest.contains("<audio");
            if (text == 0 && !picture) bad.add(f.getKey() + " is only a heading");
            else if (files.size() > 1 && text < sugarcube.jexter.write.HtmlWriter.MIN_CHAPTER && !picture) bad.add(f.getKey() + " holds " + text + " characters: too short to stand");
            var h = heading.matcher(body);
            while (h.find()) if (!targets.remove(f.getKey() + "#" + h.group(1))) bad.add(f.getKey() + "#" + h.group(1) + " is in no table of contents entry");
        }
        targets.removeIf(t -> !t.contains("#") && files.containsKey(t));
        if (!targets.isEmpty()) bad.add("table of contents entries lead nowhere: " + targets);
        if (name.startsWith("doc_display_titles"))
            for (String t : List.of("Night shift", "Paper trails", "Lost and found", "Open doors"))
                if (!nav.contains(t)) bad.add("the contents miss the article \"" + t + "\": a title in a size of its own is a title still");
        if (name.startsWith("doc_two_text_styles") && (nav.contains("so the two lines") || !nav.contains("A feature set larger")))
            bad.add("the contents hold two lines of an article set larger than the report, or miss its title");
        if (name.startsWith("doc_magazine") && (!nav.contains("The archive at night") || nav.contains("MAG_p1")))
            bad.add("the contents are not the text's headings: bookmarks that name nothing in it stood in for them");
        if (name.startsWith("doc_chapters")) {                  // the book under one title: cut at its parts, details nested
            if (files.size() != 3) bad.add(files.size() + " chapters, not 3 (the parts, the stub joined to the last)");
            if (!java.util.regex.Pattern.compile("1 The first part</a>\\s*<ol>\\s*<li><a href=\"[^\"]+\">1\\.1 ").matcher(nav).find())
                bad.add("1.1 is not nested under 1 in the table of contents");
        }
        return bad;
    }

    // ── REFLOW ───────────────────────────────────────────────────────────────────

    private static List<String> reflow(String name, OCDDocument model, byte[] src) throws Exception {
        List<String> bad = new ArrayList<>();
        byte[] epub = to(src, "epub-reflow");
        String book = zipText(epub);
        Map<String, String> chapters = new HashMap<>();
        String nav = "";
        try (ZipInputStream z = new ZipInputStream(new java.io.ByteArrayInputStream(epub))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String f = e.getName().substring(e.getName().lastIndexOf('/') + 1);
                if (f.equals("nav.xhtml")) nav = new String(z.readAllBytes(), StandardCharsets.UTF_8);
                else if (f.endsWith(".xhtml")) chapters.put(f, new String(z.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        int plist = nav.indexOf("epub:type=\"page-list\"");
        if (plist < 0) bad.add("the reflow book has no page-list");
        else {
            var entry = java.util.regex.Pattern.compile("<a href=\"([^\"#]+)#([^\"]+)\">(\\d+)</a>").matcher(nav.substring(plist, nav.indexOf("</nav>", plist)));
            int n = 0;
            while (entry.find()) {
                if (Integer.parseInt(entry.group(3)) != ++n) { bad.add("page-list entry " + n + " reads page " + entry.group(3)); break; }
                String ch = chapters.get(entry.group(1));
                if (ch == null || !ch.contains("id=\"" + entry.group(2) + "\"")) { bad.add("page " + n + " leads to no mark: " + entry.group(1) + "#" + entry.group(2)); break; }
            }
            if (n != model.pageCount() && bad.isEmpty()) bad.add("the page-list holds " + n + " pages of " + model.pageCount());
        }
        if (name.startsWith("text_tex_bold")) {
            if (!book.contains("<strong>Definition 1</strong>")) bad.add("the TeX label set in CMBX10 is no <strong>");
            if (book.contains("<em>x</em>")) bad.add("a variable in CMMI10, math italic, is written as emphasis");
        }
        if (name.startsWith("text_inline_marks")) {
            for (String m : List.of("<em>emphasis</em>", "<strong>strength</strong>", "H<sub>2</sub>O", "m<sup>2</sup>",
                                    "<a href=\"https://example.org/marks\">example.org/marks</a>"))
                if (!book.contains(m)) bad.add("the reflow book misses " + m);
            int whole = book.indexOf("A paragraph set wholly in italic");
            if (whole < 0 || book.substring(whole, book.indexOf("</p>", whole)).contains("<em>")) bad.add("a paragraph set wholly in italic is marked as emphasis");
        }
        if (name.startsWith("doc_lists")) {
            var ul = java.util.regex.Pattern.compile("(?s)<ul>(.*?)</ul>").matcher(book);
            var ol = java.util.regex.Pattern.compile("(?s)<ol>(.*?)</ol>").matcher(book);
            if (!ul.find() || ul.group(1).split("<li>", -1).length - 1 != 3) bad.add("the three bullets are no <ul> of three items");
            if (!ol.find() || ol.group(1).split("<li>", -1).length - 1 != 3 || !ol.group(1).contains("posted, leave the boat"))
                bad.add("the three numbered items are no <ol> of three, the second with its wrapped line");
            if (!opens(book, "4 boats were lost")) bad.add("a paragraph that opens on a number, flush with the text, became an item");
            String alone = new String(Conversion.convert(src, "html", Map.of("pages", "2")).bytes(), StandardCharsets.UTF_8);
            var empty = java.util.regex.Pattern.compile("<(li|ul|ol|tr|table)>\\s*</\\1>").matcher(alone);
            if (empty.find()) bad.add("page 2 alone writes the lists of page 1 as empty elements: " + empty.group());
        }
        if (name.startsWith("doc_bullets_tabbed")) {             // a bullet a tab before its text opens its item
            String md = new String(to(src, "md"), StandardCharsets.UTF_8);
            for (String w : List.of("The tape typewriter", "The dedicated word processor", "The personal computer"))
                if (!java.util.regex.Pattern.compile("(?m)^\\s*[-*\u2022]\\s+" + w).matcher(md).find()) bad.add("the item « " + w + " » is not read right after its bullet");
            var ul = java.util.regex.Pattern.compile("(?s)<ul>(.*?)</ul>").matcher(book);  // its bullet a little smaller than its text
            if (!ul.find() || ul.group(1).split("<li>", -1).length - 1 != 3) bad.add("the three tabbed bullets are no <ul> of three items");
        }
        if (name.startsWith("doc_bullets_dashed")) {             // a column of dashes: each line that opens one is an item
            var ul = java.util.regex.Pattern.compile("(?s)<ul>(.*?)</ul>").matcher(book);
            if (!ul.find() || ul.group(1).split("<li>", -1).length - 1 != 4 || !ul.group(1).contains("before dark"))
                bad.add("the four dashed items are no <ul> of four, the first, one line long, among them");
            if (!opens(book, "A boat away")) bad.add("the paragraph after the dashed list is no paragraph of its own");
        }
        if (name.startsWith("doc_indented")) {                   // paragraphs parted by a first-line indent alone
            List<String> md = new String(to(src, "md"), StandardCharsets.UTF_8).lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
            for (String w : List.of("Alder", "Birch", "Cedar", "Damson", "Elder", "Fir", "Gorse", "Hazel"))
                if (md.stream().noneMatch(l -> l.startsWith(w + " "))) bad.add("the paragraph that opens on « " + w + " » is no paragraph of its own");
            if (md.stream().noneMatch(l -> l.startsWith("Damson") && l.contains("sugar plus fruit equals jam by a rule")))
                bad.add("a centred line cut its paragraph");
            if (md.stream().noneMatch(l -> l.contains("trimmed at dusk") && l.endsWith("evening soot.")))
                bad.add("the item's hanging line is not the item's, or the paragraph after it joined it");
            if (md.stream().noneMatch(l -> l.startsWith("Gorse") && l.endsWith("harbour gate at last.")))
                bad.add("the paragraph the page break cut is not joined to its short last line");
            for (String line : List.of("Anna Keeper", "March 3, 2025"))     // a line set alone, centred, is no running text
                if (!book.contains("<p class=\"centred\">" + line + "</p>")) bad.add("« " + line + " », centred alone on its line, is not set centred");
            if (!java.util.regex.Pattern.compile("<h[1-6][^>]*>Abstract</h[1-6]>").matcher(book).find())
                bad.add("« Abstract », a bold label set alone over the text in a style no section shares, is no heading");
            if (!java.util.regex.Pattern.compile("<p class=\"opener[^\"]*\">Alder").matcher(book).find()) bad.add("the abstract, the first paragraph after the title block, is no opener");
            if (!book.contains("<p>Birch")) bad.add("the paragraph after the abstract is set as an opener");
        }
        if (name.startsWith("doc_reading")) {                     // what a reader meets between the paragraphs
            for (String c : List.of("1 The lamp</a> <span class=\"folio\">2</span>", "2 The keeper at night</a> <span class=\"folio\">4</span>", "Index</a> <span class=\"folio\">6</span>"))
                if (!book.contains(c)) bad.add("the printed contents do not read « " + c.replaceAll("<[^>]*>", "") + " », led to its page");
            if (book.contains(". . .") || book.contains("....")) bad.add("the leaders of the printed contents are read");
            var to = java.util.regex.Pattern.compile("<p class=\"contents\">(?:<span[^>]*></span>)*<a href=\"([^\"#]+)#page-2\">1 The lamp").matcher(book);
            if (!to.find() || !chapters.getOrDefault(to.group(1), "").contains("id=\"page-2\"")) bad.add("a contents entry leads to no page mark of the book");
            if (!book.contains("<p class=\"label\">Rule 1</p>")) bad.add("« Rule 1 », a bold line over its text, lost its weight");
            if (!java.util.regex.Pattern.compile("<p class=\"[^\"]*slanted\">A lamp is never left alone").matcher(book).find()) bad.add("a paragraph set wholly in italic in a roman body reads as any other");
            if (!book.contains("<pre><code>light on {\n    turn slowly\n    if (fog) sound\n}</code></pre>")) bad.add("a program set in a fixed pitch lost its lines or its indents");
            for (String f : List.of(">2</p>", ">3 THE LAMP", ">4 THE LAMP")) if (book.contains(f)) bad.add("a page number or a running head is read: " + f);
            if (!book.contains("</span>Yesterday the boat came back")) bad.add("a drop cap is cut from its word");
            if (book.contains("<p>-4</p>") || java.util.regex.Pattern.compile("<p[^>]*>(-4|x)</p>").matcher(book).find()) bad.add("a tick or an axis' name beside a drawing is read as a paragraph");
        }
        if (name.startsWith("text_accents"))
            for (String w : List.of("précédé", "Galvão", "Hervé", "naïf"))
                if (!book.contains(w)) bad.add("an accent set over its letter as a glyph of its own is cut from it: " + w);
        if (name.startsWith("text_mute")) {                       // a font with no code for what it draws
            if (book.split("<svg [^>]*class=\"drawn\"", -1).length != 2) bad.add("a paragraph whose font says no character leaves the book without a trace");
            if (book.split("<li class=\"disc\">", -1).length != 4) bad.add("three items opened by a bullet no code names are no list");
        }
        if (name.startsWith("tagged_paragraph_table") && !book.contains("<table")) bad.add("a table tagged inside a paragraph is lost");
        if (name.startsWith("doc_index")) {                      // a paragraph set line by line keeps its lines
            for (String run : List.of("Anchor, 12<br/>\nbower, 14<br/>\nkedge, 15<br/>\nBeacon, 3<br/>\nBell, 22<br/>\nBuoy<br/>\ncan, 31",
                                      "Fog signal, 60<br/>\nFoghorn worked by compressed air from the engine house, 61<br/>\nGallery, 70"))
                if (!book.contains(run)) bad.add("the index's lines are not kept, one entry a line, the wrapped one whole: " + run.replace("<br/>\n", " / "));
        } else if (Files.exists(CORPUS.resolve(name)) && book.contains("class=\"lines\""))   // a fixture's text runs on;
            bad.add("running text is set line by line");                                   // a book of yours may hold an index
        if (name.startsWith("doc_chapters_outline")) {           // a part's own text, then its sections
            List<String> md = new String(to(src, "md"), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank()).toList();
            int one = md.indexOf("## 1 The first part");
            if (one < 0 || one + 1 >= md.size() || md.get(one + 1).startsWith("#")) bad.add("the text of « 1 The first part » is read after its section 1.1");
        }
        if (name.startsWith("doc_front_matter")) {
            String md = new String(to(src, "md"), StandardCharsets.UTF_8);
            int preface = md.indexOf("A preface, before any chapter"), first = md.indexOf("1 The first keeper");
            if (preface < 0 || first < 0 || preface > first) bad.add("the preface, under no bookmark, is read after the chapters");
            if (book.indexOf("A preface, before any chapter") > book.indexOf("1 The first keeper</h")) bad.add("the reflow book opens on a chapter, the preface after it");
            List<String> heads = md.lines().filter(l -> l.startsWith("#")).toList();
            if (heads.size() != 3 || !heads.get(1).contains("2 The sec") || !heads.get(2).contains("3 The third keeper"))
                bad.add("the bookmarks do not name their titles (a word cut in two, a destination before the page break): " + heads);
        }
        if (name.startsWith("doc_link_targets")) {               // what each target writes for the source's links
            List<String> want = List.of("https://www.example.org/guide", "https://example.org/report#:~:text=one%20two%7Cthree");
            String page = zipMember(to(src, "epub"), "page-001.xhtml");
            for (String w : want) {
                if (!book.contains("href=\"" + w + "\"")) bad.add("the reflow book does not link " + w);
                if (!page.contains(w)) bad.add("the fixed EPUB does not link " + w);
            }
            if (book.contains("12.3.4\"") || page.contains("12.3.4\"")) bad.add("a section number became a link");
            List<String> written = new ArrayList<>();
            try (PDDocument out = Loader.loadPDF(to(src, "pdf"))) {
                for (var an : out.getPage(0).getAnnotations())
                    if (an instanceof PDAnnotationLink lk && lk.getAction() instanceof PDActionURI u) written.add(u.getURI());
            }
            if (!written.equals(want)) bad.add("the written PDF links " + written + ", not " + want);
        }
        if (name.startsWith("tagged_toc")) {
            var toc = java.util.regex.Pattern.compile("(?s)<nav class=\"toc\">(.*?)</nav>").matcher(book);
            if (!toc.find() || !toc.group(1).contains("1 The jetty") || !toc.group(1).contains("2 The lamp"))
                bad.add("the tagged table of contents is written without its entries: " + (toc.find(0) ? toc.group(1).replaceAll("\\s+", " ") : "no <nav class=\"toc\">"));
            else if (toc.group(1).contains("<nav")) bad.add("a contents entry is a <nav> of its own");
        }
        if (name.startsWith("doc_ruled_table")) {
            if (book.contains("<figure")) bad.add("the ruled table became a picture");
            String md = new String(to(src, "md"), StandardCharsets.UTF_8);
            for (String w : List.of("Keeper", "Bruno", "1988", "15")) if (!md.contains(w)) { bad.add("the table's words are not read: " + w); break; }
        }
        if (name.startsWith("doc_run_in")) {
            for (String whole : List.of("keeper\\.(?:</strong>)?\\s*Nobody climbs there after dark but the keeper himself, who counts every step aloud\\.",
                    "The loose page was typed on an old machine .* along the margin\\.", "<figcaption>The stair in the year of the storm, .* boat that never came back\\.</figcaption>"))
                if (!java.util.regex.Pattern.compile(whole).matcher(book).find()) bad.add("not read as one: " + whole);
            if (book.replaceAll("<[^>]+>", "").contains("typed It was found")) bad.add("a short bold line is one with the text under it");
        }
        if (name.startsWith("doc_paragraph_ends")) {
            String md = new String(to(src, "md"), StandardCharsets.UTF_8).replace("\\", "");
            List<String> blocks = List.of(md.split("\\R+"));
            for (String t : List.of("An account of the harbour and its keepers", "1.1 The first winter", "1.2 What the keeper counted", "1.3 What he did not"))
                if (blocks.stream().noneMatch(l -> l.matches("#+ .*") && l.replaceFirst("#+ ", "").equals(t))) bad.add("no heading: " + t);
            for (String p : List.of("The harbour was built before .* nobody came by land\\.", "Boats came in the morning .* asked them to stay\\.", "The keeper wrote .* beside the oil\\.",
                    "1\\. the boats that came in with the morning tide", "2\\. the boats that left again .*", "3\\. the days without .*",
                    "Adams, J\\. .* Harbour Press, 1931\\.", "Brown, M\\. .* the storm and the wall\\.", "Clark, R\\. .* Privately printed, 1954\\.", "The picture shows the tower .* no more to the jetty\\."))
                if (blocks.stream().noneMatch(l -> l.matches(p))) bad.add("no paragraph of its own, whole: " + p);
        }
        if (name.startsWith("doc_bold_no_heading")) {
            String md = new String(to(src, "md"), StandardCharsets.UTF_8).replace("\\", "").replace("**", "");
            if (!java.util.regex.Pattern.compile("(?m)^#+ On the keeping of lamps in small ports$").matcher(md).find()) bad.add("the paper's title, under a larger name, is no heading");
            for (String w : List.of("Port", "Keeper", "Boats", "Anna Adams", "Rose Clark", "Lena Ellis", "the lamp was lit"))
                if (java.util.regex.Pattern.compile("(?m)^#+ .*" + w).matcher(md).find()) bad.add("a heading that heads nothing: " + w);
            if (!java.util.regex.Pattern.compile("(?m)^The books agree .* from the sea\\.$").matcher(md).find()) bad.add("a bold line within a sentence cuts it");
        }
        if (name.startsWith("doc_set_apart")) {
            String md = new String(to(src, "md"), StandardCharsets.UTF_8).replace("\\", "").replace("**", "");
            for (String h : List.of("Delivery", "Returns", "Payment", "Storage", "Repairs", "Visits", "The lamp goes out", "No boat on Sunday", "The year in the harbour"))
                if (!java.util.regex.Pattern.compile("(?m)^#+ " + h + "$").matcher(md).find()) bad.add("no heading: " + h);
            for (String p : List.of("By Anna Adams", "He never told us"))
                if (java.util.regex.Pattern.compile("(?m)^#+ .*" + p).matcher(md).find()) bad.add("a heading that heads nothing: " + p);
            if (java.util.regex.Pattern.compile("(?m)^#+ .*Nine boats").matcher(md).find()) bad.add("a slide's points read as one title");
            if (!java.util.regex.Pattern.compile("(?m)^The book of the keeper, .*can be read at .*the keeper is given\\.$").matcher(md.replaceAll("[<>]", "")).find()) bad.add("an address longer than the measure cuts its paragraph");
        }
        if (name.startsWith("doc_captions")) {
            var figs = java.util.regex.Pattern.compile("(?s)<figure[^>]*>(.*?)</figure>").matcher(book);
            List<String> caps = new ArrayList<>();
            while (figs.find()) { var c = java.util.regex.Pattern.compile("(?s)<figcaption>(.*?)</figcaption>").matcher(figs.group(1)); caps.add(c.find() ? c.group(1) : ""); }
            if (caps.size() != 2 || !caps.get(0).startsWith("The harbour at dawn") || !caps.get(0).endsWith("at their moorings."))
                bad.add("the caption under the first picture is not its <figcaption>: " + caps);
            if (caps.size() != 2 || !caps.get(1).startsWith("The ledger, open")) bad.add("the caption over the second picture is not its <figcaption>: " + caps);
            if (!opens(book, "Further down, the text goes on")) bad.add("the text further down was taken as a caption");
        }
        var fig = java.util.regex.Pattern.compile("(?s)<figure[^>]*>(.*?)</figure>").matcher(book);   // HTML gives a figure one caption
        while (fig.find()) if (fig.group(1).split("<figcaption>", -1).length > 2) { bad.add("a <figure> holds more than one <figcaption>"); break; }
        var list = java.util.regex.Pattern.compile("(?s)<(ul|ol)>(.*?)</\\1>").matcher(book);   // a list holds items, and items only
        while (list.find())
            if (!list.group(2).replaceAll("(?s)<li[^>]*>.*?</li>", "").isBlank()) { bad.add("a <" + list.group(1) + "> holds what is no <li>: " + list.group(2).replaceAll("(?s)<li[^>]*>.*?</li>", "").strip().lines().findFirst().orElse("")); break; }
        bad.addAll(look(name, model, src, epub));
        if (name.startsWith("text_tex_bold"))
            for (OCDFont f : model.fonts().values()) {
                String fam = f.family() == null ? "" : f.family();
                boolean bold = fam.matches(".*(CMBX10|SFBX1095|SFSX1440)");
                if (fam.matches(".*(CMR10|CMBX10|SFBX1095|SFSX1440|CMMI10)") && f.isBold() != bold)
                    bad.add("the TeX font " + fam + " reads " + (bold ? "regular" : "bold") + ": its series names its weight");
            }
        return bad;
    }

    /** Whether {@code html} holds a paragraph that opens on {@code words}, whatever its class (an opener). */
    private static boolean opens(String html, String words) {
        return java.util.regex.Pattern.compile("<p( class=\"[^\"]*\")?>" + java.util.regex.Pattern.quote(words)).matcher(html).find();
    }

    /** A member as XML, its doctype (which the engine's own reader refuses) left out. */
    private static org.w3c.dom.Document xml(byte[] member) throws Exception {
        return sugarcube.jexter.core.JxXml.secureBuilder().parse(new java.io.ByteArrayInputStream(
                new String(member, StandardCharsets.UTF_8).replaceFirst("<!DOCTYPE html>", "").getBytes(StandardCharsets.UTF_8)));
    }

    /** Every member of a zip, by name. */
    private static Map<String, byte[]> entries(byte[] zip) throws Exception {
        Map<String, byte[]> out = new TreeMap<>();
        try (ZipInputStream z = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) out.put(e.getName(), z.readAllBytes());
        }
        return out;
    }

    /** The fonts a reflow book embeds, by file name, each checked: declared font/ttf, given an @font-face, a TrueType
     *  that loads, maps a letter and kerns the pairs its source kerns. */
    private static List<String> embedded(Map<String, byte[]> m, List<String> bad) throws Exception {
        String opf = new String(m.getOrDefault("OEBPS/content.opf", new byte[0]), StandardCharsets.UTF_8);
        String css = new String(m.getOrDefault("OEBPS/style.css", new byte[0]), StandardCharsets.UTF_8);
        List<String> out = new ArrayList<>();
        for (var e : m.entrySet()) {
            if (!e.getKey().startsWith("OEBPS/fonts/")) continue;
            String href = e.getKey().substring("OEBPS/".length());
            out.add(href.substring("fonts/".length()));
            if (!opf.contains("href=\"" + href + "\" media-type=\"font/ttf\"")) bad.add(href + " is not declared font/ttf");
            if (!css.contains("url(\"" + href + "\")")) bad.add(href + " has no @font-face");
            try (var ttf = new org.apache.fontbox.ttf.TTFParser().parse(new org.apache.pdfbox.io.RandomAccessReadBuffer(e.getValue()))) {
                var cmap = ttf.getUnicodeCmapLookup();
                if (cmap.getGlyphId('e') <= 0) bad.add(href + " does not draw an « e »");
                for (int id : new int[] { 0, 13, 14 }) {                // the copyright, the licence, its address
                    String said = ttf.getNaming().getName(id, 3, 1, 0x409);
                    if (said == null || said.isBlank()) bad.add(href + " lost its name " + id + ": the licence travels with the font");
                }
                var os2 = ttf.getTableMap().get("OS/2");
                int size = List.of(78, 86, 96, 96, 96, 100).get(ttf.getOS2Windows().getVersion());
                if (os2.getLength() != size) bad.add(href + ": an OS/2 table of version " + ttf.getOS2Windows().getVersion() + " and " + os2.getLength() + " bytes, not " + size);
                var kern = ttf.getKerning() == null ? null : ttf.getKerning().getHorizontalKerningSubtable();
                boolean held = false, kerned = false;                // a pair its source kerns, among the letters it holds
                for (String pair : List.of("To", "Te", "Ta", "Yo", "Vo", "Wo", "AV", "AT", "LT", "P.", "F.", "r.")) {
                    int l = cmap.getGlyphId(pair.charAt(0)), r = cmap.getGlyphId(pair.charAt(1));
                    if (l <= 0 || r <= 0) continue;
                    held = true;
                    kerned |= kern != null && kern.getKerning(l, r) < 0;
                }
                boolean mono = ttf.getPostScript() != null && ttf.getPostScript().getIsFixedPitch() != 0;   // a fixed pitch kerns nothing
                if (held && !kerned && !mono) bad.add(href + " lost its kerning: no pair of « To Te Ta Yo Vo Wo AV AT LT P. F. r. » it holds is kerned");
            }
        }
        return out;
    }

    /**
     * The reflow book's look, part of REFLOW: on every book, the reading system keeps the text's size, the measure,
     * the margins and the paper (no !important, no px or pt font size, nothing of the kind on html or body, no style
     * but a drawn formula's); every chapter is a chapter section under a root that names its look, its language,
     * its paragraphs and its alignment; the fonts it embeds are declared, given a face, and load; the package says
     * what it offers a reader (reading order, no WCAG claim it cannot make, the source of its page numbers) and
     * that it embeds fonts; its landmarks lead to its contents and its text. On the book set as a novel
     * (doc_look_book) the identity is measured — serif, scale 1.45, its blue, indented, justified, headings
     * centred — its figures sized small and wide, and each look embeds its own faces; on doc_chapters, sans, no
     * accent, spaced, ragged, flush; an unknown look is refused by name.
     */
    private static List<String> look(String name, OCDDocument model, byte[] src, byte[] epub) throws Exception {
        List<String> bad = new ArrayList<>();
        Map<String, byte[]> m = entries(epub);
        String css = new String(m.getOrDefault("OEBPS/style.css", new byte[0]), StandardCharsets.UTF_8);
        String opf = new String(m.getOrDefault("OEBPS/content.opf", new byte[0]), StandardCharsets.UTF_8);
        String nav = new String(m.getOrDefault("OEBPS/nav.xhtml", new byte[0]), StandardCharsets.UTF_8);
        String rules = css.replaceAll("(?s)/\\*.*?\\*/", "");
        if (rules.contains("!important")) bad.add("the stylesheet says !important");
        if (java.util.regex.Pattern.compile("font-size:\\s*[\\d.]+(px|pt)").matcher(rules).find()) bad.add("the stylesheet sets a font size in px or pt");
        var root = java.util.regex.Pattern.compile("(?:^|[}\\s,])(html|body)\\s*\\{([^}]*)\\}").matcher(rules);
        while (root.find()) {
            String owned = root.group(1).equals("html") ? "width|max-width|margin|background|color|font-size" : "width|max-width|margin|background|color";
            if (java.util.regex.Pattern.compile("(^|;)\\s*(" + owned + ")[a-z-]*\\s*:").matcher(root.group(2)).find())
                bad.add("the stylesheet sets what the reading system owns on " + root.group(1) + ": " + root.group(2));
        }
        for (var e : m.entrySet()) {
            if (!e.getKey().matches("OEBPS/chapter-\\d+\\.xhtml")) continue;
            String ch = new String(e.getValue(), StandardCharsets.UTF_8);
            if (!ch.matches("(?s).*<html [^>]*lang=\"[^\"]+\" xml:lang=\"[^\"]+\" data-jx-look=\"original\" data-par=\"(indent|space)\" data-align=\"(justify|start)\">.*"))
                { bad.add(e.getKey() + ": its root names no language, look, paragraphs or alignment"); break; }
            if (!ch.contains("<body>\n<section epub:type=\"chapter\" role=\"doc-chapter\">")) { bad.add(e.getKey() + " is no chapter section"); break; }
            var styled = java.util.regex.Pattern.compile("<(?!svg\\b)[a-z][a-z0-9]*\\b[^>]*\\sstyle=").matcher(ch);
            if (styled.find()) { bad.add(e.getKey() + " styles an element inline: " + styled.group()); break; }
        }
        List<String> fonts = embedded(m, bad);
        if (!fonts.isEmpty() && !(opf.contains("ibooks: http://vocabulary.itunes.apple.com/rdf/ibooks/vocabulary-extensions-1.0/")
                && opf.contains("<meta property=\"ibooks:specified-fonts\">true</meta>"))) bad.add("the package does not say it embeds fonts");
        for (String want : List.of("<meta property=\"schema:accessibilityFeature\">readingOrder</meta>", "<meta property=\"schema:accessibilityHazard\">none</meta>",
                                   "<meta property=\"schema:accessModeSufficient\">"))
            if (!opf.contains(want)) bad.add("the package does not say " + want);
        if (opf.contains("conformsTo")) bad.add("the package claims a conformance a conversion cannot judge");
        if (nav.contains("epub:type=\"page-list\"") && !opf.contains("<meta property=\"pageBreakSource\">")) bad.add("the page-list's source is not named");
        if (!nav.contains("<a epub:type=\"toc\" href=\"nav.xhtml#toc\">") || !nav.contains("epub:type=\"bodymatter\"")) bad.add("the landmarks do not lead to the contents and the text");

        String measured = sugarcube.jexter.write.BookIdentity.of(model, OCDIndex.of(model)).toString();
        if (name.startsWith("doc_look_book")) {
            String id = measured;
            if (!id.equals("serif, scale 1.45, accent #2f6db5, indent, justify, headings centred")) bad.add("the novel's identity is measured " + id);
            for (String want : List.of("--jx-stack:var(--jx-serif)", "--jx-scale:1.45", "--jx-accent:#2f6db5", "--jx-head-align:center"))
                if (!css.contains(want)) bad.add("the book's sheet misses " + want);
            String book = zipText(epub);
            if (!book.contains("data-par=\"indent\" data-align=\"justify\"")) bad.add("the chapters do not say indent and justify");
            if (!book.matches("(?s).*</h1>\n<p class=\"opener lead\">.*")) bad.add("the paragraph that follows a chapter's heading is no opener");
            if (!book.contains("<figure class=\"small\">") || !book.contains("<figure class=\"wide\">")) bad.add("the figures are not sized small and wide against their column");
            if (!fonts.equals(List.of("Literata-Bold.ttf", "Literata-Regular.ttf"))) bad.add("the original look of a serif book embeds " + fonts);
            Map<String, List<String>> faces = Map.of("book", List.of("Literata-Bold.ttf", "Literata-Regular.ttf"),
                    "clean", List.of("Inter-Bold.ttf", "Inter-Regular.ttf"), "editorial", List.of("Inter-Bold.ttf", "Literata-Regular.ttf"));
            for (var f : new TreeMap<>(faces).entrySet()) {
                Map<String, byte[]> other = entries(Conversion.convert(src, "epub-reflow", Map.of("look", f.getKey())).bytes());
                List<String> got = embedded(other, bad);
                if (!got.equals(f.getValue())) bad.add("the " + f.getKey() + " look embeds " + got + ", not " + f.getValue());
                if (!new String(other.get("OEBPS/chapter-1.xhtml"), StandardCharsets.UTF_8).contains("data-jx-look=\"" + f.getKey() + "\"")) bad.add("the " + f.getKey() + " look is not named on the root");
            }
            try { Conversion.convert(src, "epub-reflow", Map.of("look", "fancy")); bad.add("an unknown look is written"); }
            catch (Exception refused) { if (!String.valueOf(refused.getMessage()).contains("unknown look \"fancy\"")) bad.add("an unknown look is refused without its name: " + refused); }
            String html = new String(Conversion.convert(src, "html", Map.of("look", "book")).bytes(), StandardCharsets.UTF_8);
            if (!html.contains("data-jx-look=\"book\"") || !html.contains(":root[data-jx-look=book]") || html.contains("@font-face"))
                bad.add("the HTML page does not carry the look's sheet, or embeds a font");
        }
        if (name.equals("doc_chapters.pdf")) {
            String id = measured;
            if (!id.startsWith("sans, ") || !id.endsWith("accent none, space, start, headings start")) bad.add("a sans book set ragged with spaced paragraphs is measured " + id);
            if (css.contains("--jx-accent:")) bad.add("a book with no accent has one");
            if (!fonts.equals(List.of("Inter-Bold.ttf", "Inter-Regular.ttf"))) bad.add("the original look of a sans book embeds " + fonts);
        }
        return bad;
    }

    // ── ALIGN ────────────────────────────────────────────────────────────────────

    private static final String BENCH = ".claude/skills/sugarcube-jexter/scripts/ReflowBench.java";

    private static List<String> align() throws Exception {
        var javac = javax.tools.ToolProvider.getSystemJavaCompiler();
        if (javac == null) return List.of("no Java compiler in this runtime: the bench cannot be checked");
        Path out = Files.createTempDirectory("bench");
        var err = new ByteArrayOutputStream();
        if (javac.run(null, null, err, "-nowarn", "-encoding", "UTF-8", "-cp", System.getProperty("java.class.path"), "-d", out.toString(), BENCH) != 0)
            return List.of("the bench does not compile: " + err.toString(StandardCharsets.UTF_8).lines().findFirst().orElse(""));
        try (var loader = new java.net.URLClassLoader(new java.net.URL[] { out.toUri().toURL() }, Gates.class.getClassLoader())) {
            Class<?> bench = loader.loadClass("ReflowBench");
            Object row = new PageView.Block("b1", "text", "Keeper From Years", "Keeper From Years", new int[4], 11.0, false, false, false, Map.of(), List.of());
            Object two = new PageView.Block("b2", "text", "", "The jetty is long. The lamp turns.", new int[4], 11.0, false, false, false, Map.of(), List.of());
            String model = "<table><tr><td data-ref=\"b1\">Keeper</td><td data-ref=\"b1\">From</td><td data-ref=\"b1\">Years</td></tr></table>"
                         + "<p data-ref=\"b2\">The jetty is long.</p><p data-ref=\"b2\">The lamp turns.</p>";
            var align = bench.getDeclaredMethod("align", String.class, List.class, String.class);
            align.setAccessible(true);
            Object aligned = align.invoke(null, model, List.of(row, two), "");
            var html = aligned.getClass().getDeclaredMethod("html");
            html.setAccessible(true);
            String got = ((String) html.invoke(aligned)).replaceAll("\\s+", " ");
            List<String> bad = new ArrayList<>();
            for (String want : List.of(">Keeper</td>", ">From</td>", ">Years</td>", ">The jetty is long.</p>", ">The lamp turns.</p>"))
                if (!got.contains(want)) bad.add("the aligned page misses " + want + ": " + got);
            // the tree arms: a tree over ids read back with the page's own words — a row as word ranges of a line,
            // a paragraph by its line, an unknown id refused, a word left out put back
            Map<String, PageView.ViewLine> lines = new LinkedHashMap<>();
            lines.put("b1.1", new PageView.ViewLine("b1.1", List.of("Keeper", "From", "Years"), List.of()));
            lines.put("b2.1", new PageView.ViewLine("b2.1", List.of("The", "jetty", "is", "long.", "Left", "out."), List.of()));
            PageView.View page = new PageView.View("", lines, Map.of(), Map.of(), true);
            var tree = bench.getDeclaredMethod("tree", String.class, PageView.View.class, String.class);
            tree.setAccessible(true);
            Object read = tree.invoke(null, "tbl cols=3 head=1\n  b1.1 1|2|3\np b2.1:1-4\nh1 b9.4\n", page, "");
            // a model that thinks aloud and starts over: its last tree is read, the first one dropped
            Object again = tree.invoke(null, "p b2.1\nWait, the table comes first.\ntbl cols=3 head=1\n  b1.1 1|2|3\np b2.1-1\n", page, "");
            String twice = ((String) html.invoke(again)).replaceAll("\\s+", " ");
            if (twice.indexOf("The jetty") != twice.lastIndexOf("The jetty") || !twice.startsWith("<table>"))
                bad.add("an answer that starts over is read twice: " + twice);
            String t = ((String) html.invoke(read)).replaceAll("\\s+", " ");
            for (String want : List.of("<th>Keeper</th><th>From</th><th>Years</th>", "<p>The jetty is long.</p>", ">Left out.</p>"))
                if (!t.contains(want)) bad.add("the tree read back misses " + want + ": " + t);
            var refused = aligned.getClass().getDeclaredMethod("mathRefused");
            refused.setAccessible(true);
            if ((int) refused.invoke(read) != 1) bad.add("a tree line naming an unknown id is not refused");
            // the givens hold: where the bookmarks give the headings, a heading the model makes elsewhere is a paragraph
            PageView.View given = new PageView.View("", lines, Map.of(), Map.of("*", "headings"), true);
            String g = ((String) html.invoke(tree.invoke(null, "p b1.1\nh3 b2.1\n", given, ""))).replaceAll("\\s+", " ");
            if (!g.contains("<p>The jetty is long. Left out.</p>")) bad.add("a heading the model made where the bookmarks give them all is kept: " + g);
            return bad;
        }
    }

    // ── FORMULA ──────────────────────────────────────────────────────────────────

    private static List<String> formula(Path tmp) throws Exception {
        List<String> bad = new ArrayList<>();
        // the LaTeX subset: written, or refused by name
        String m = TexMath.block("\\bigcup_{i\\in I} U_i = \\frac{a}{\\sqrt{b}} \\not\\in \\mathbb{R}^n").mathml();
        for (String want : List.of("<munder><mo>⋃</mo>", "<mfrac>", "<msqrt>", "<mo>∉</mo>", "mathvariant=\"double-struck\"", "<msup>", "application/x-tex"))
            if (!m.contains(want)) bad.add("TexMath misses " + want + ": " + m);
        try { TexMath.block("\\foo{x}"); bad.add("an unknown command is written"); } catch (IllegalArgumentException refused) { /* expected */ }

        // a page: prose, a displayed formula in a maths font (Symbol), prose
        Path pdf = tmp.resolve("formula.pdf");
        try (PDDocument d = new PDDocument()) {
            PDPage p = new PDPage(org.apache.pdfbox.pdmodel.common.PDRectangle.A4);
            d.addPage(p);
            var sans = new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA);
            var sym = new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.SYMBOL);
            try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(d, p)) {
                Object[][] runs = { { sans, 12f, 72f, 700f, "The two angles of the triangle are bound by the rule" },
                                    { sym, 12f, 250f, 676f, "\u03B1 \u2264 \u03B2" },
                                    { sym, 8f, 250f + sym.getStringWidth("\u03B1 \u2264 \u03B2") / 1000 * 12, 681f, "2" },   // β², raised: two dimensions, drawn
                                    { sym, 12f, 250f + sym.getStringWidth("\u03B1 \u2264 \u03B2") / 1000 * 12 + 5, 676f, " + 1" },
                                    { sans, 12f, 72f, 652f, "for every triangle drawn in the plane of the page." },
                                    { sym, 12f, 72f, 628f, "\u03B3 \u2265 \u03B4 + 2" } };                  // one baseline, one size: stays text
                for (Object[] r : runs) {
                    cs.beginText(); cs.setFont((org.apache.pdfbox.pdmodel.font.PDFont) r[0], (Float) r[1]); cs.newLineAtOffset((Float) r[2], (Float) r[3]);
                    cs.showText((String) r[4]); cs.endText();
                }
            }
            d.save(pdf.toFile());
        }
        // found by the analysis, with no model: drawn as the page draws it, its words its name
        OCDDocument plain = Conversion.load(pdf.toFile(), ConvertOptions.fromMap(Map.of()));
        String drawn = new String(Conversion.convert(plain, "html", Map.<String, String>of()).bytes(), StandardCharsets.UTF_8);
        if (!drawn.matches("(?s).*<svg [^>]*class=\"formula\"[^>]*aria-label=\"α ≤ β2 \\+ 1\".*<path d=\"M.*") || !drawn.contains("plane of the page"))
            bad.add("the analysis's formula is not drawn with its words: " + drawn.replaceAll("(?s).*<body>|</body>.*", "").replaceAll("<path[^>]*>", ""));
        if (!opens(drawn, "γ ≥ δ + 2</p>")) bad.add("a formula on one baseline, in one size, is not left as its text");
        // the tagged PDF: a Formula element, its words its /Alt, and the tree read back as written (UA)
        try (PDDocument t = Loader.loadPDF(Conversion.convert(plain, "pdf", Map.of("tagged", "true")).bytes())) {
            List<String> alts = new ArrayList<>();
            for (Object k : t.getDocumentCatalog().getStructureTreeRoot().getKids()) if (k instanceof PDStructureElement e) formulas(e, alts);
            if (!alts.equals(List.of("α ≤ β2 + 1"))) bad.add("the tagged PDF's formulas say " + alts);
        }
        for (String u : ua(Files.readAllBytes(pdf), plain)) bad.add("tagged: " + u);
        if (!member(Conversion.convert(plain, "epub-reflow", Map.<String, String>of()).bytes(), ".opf").contains("properties=\"svg\""))
            bad.add("the reflow book does not declare its drawn formula");
        java.util.function.Function<String, Object[]> run = latex -> {
            try {
                OCDDocument doc = Conversion.load(pdf.toFile(), ConvertOptions.fromMap(Map.of()));
                FormulaPass pass = new FormulaPass(doc);
                if (!pass.pages().equals(List.of(0))) bad.add("the page set in a maths font is not the one asked: " + pass.pages());
                String view = pass.request(0).text();
                StringBuilder answer = new StringBuilder();
                for (String line : view.split("\n")) {
                    String id = line.split(" ")[0];
                    if (!id.matches("b\\d+\\.\\d+")) continue;
                    String part = latex.startsWith("PART ") ? ":1-1" : "";
                    answer.append(line.contains("\u03B1") ? "eq " + id + part + " $" + latex.replace("PART ", "") + "$" : "p " + id).append('\n');
                }
                return new Object[] { doc, pass.apply(Map.of(0, answer.toString()), "a model") };
            } catch (Exception e) { throw new RuntimeException(e); }
        };
        Object[] good = run.apply("\\alpha \\le \\beta^2 + 1");
        OCDDocument doc = (OCDDocument) good[0];
        FormulaPass.Outcome o = (FormulaPass.Outcome) good[1];
        if (o.kept() != 1) bad.add("the page's formula is not kept: " + o.refused());
        OCDStructure model = doc.defaultStructure();
        List<OCDStructNode> formulas = new ArrayList<>();
        if (model != null) collect(model.root(), OCDStructNode.Type.FORMULA, formulas);
        if (model == null || !FormulaPass.STRUCTURE.equals(model.id()) || model.source() != OCDStructure.Source.MODEL || formulas.size() != 1)
            bad.add("no MODEL structure with one FORMULA: " + (model == null ? null : model.id()));
        String html = new String(Conversion.convert(doc, "html", Map.<String, String>of()).bytes(), StandardCharsets.UTF_8);
        if (!html.contains("<mi>α</mi>") || !html.matches("(?s).*<math alttext=\"α ≤ β2 \\+ 1\".*")) bad.add("the reflow lacks the MathML or its words: " + html.replaceAll("(?s).*<body>|</body>.*", ""));
        for (String w : List.of("bound by the rule", "plane of the page")) if (!html.contains(w)) bad.add("a word around the formula is lost: " + w);
        String opf = member(Conversion.convert(doc, "epub-reflow", Map.<String, String>of()).bytes(), ".opf");
        if (!opf.contains("properties=\"mathml\"")) bad.add("the reflow book does not declare its MathML");
        if (!new String(Conversion.convert(doc, "md", Map.<String, String>of()).bytes(), StandardCharsets.UTF_8).contains("$$\n\\alpha \\le \\beta^2 + 1\n$$"))
            bad.add("the Markdown lacks the formula's LaTeX");
        Path c = tmp.resolve("formula.ocd.epub");
        Files.write(c, Conversion.convert(doc, "ocd", Map.<String, String>of()).bytes());
        OCDDocument back = OCDReader.read(c.toFile());
        List<OCDStructNode> again = new ArrayList<>();
        if (back.defaultStructure() != null) collect(back.defaultStructure().root(), OCDStructNode.Type.FORMULA, again);
        if (again.size() != 1 || formulas.isEmpty() || !again.get(0).math().equals(formulas.get(0).math()) || again.get(0).refs().size() != formulas.get(0).refs().size())
            bad.add("the FORMULA does not survive the container");
        // refused, each said: a symbol invented, a symbol left out, an unknown command
        for (String[] r : new String[][] { { "\\alpha \\le \\gamma^2 + 1", "draws what its lines do not" }, { "\\alpha \\le 1", "leaves out" },
                                          { "\\alpha \\lesssim \\beta^2 + 1", "not written" }, { "PART \\alpha", "part of line" },
                                          { "\\alpha \\le \\beta^2 + 1 + 1", "draws what its lines do not: 1" } }) {
            FormulaPass.Outcome no = (FormulaPass.Outcome) run.apply(r[0])[1];
            if (no.kept() != 0 || no.refused().isEmpty() || !no.refused().get(0).why().contains(r[1])) bad.add(r[0] + " is not refused for « " + r[1] + " »: " + no.refused());
        }
        return bad;
    }

    // ── ORDER ────────────────────────────────────────────────────────────────────

    private static List<String> order() {
        Map<String, sugarcube.jexter.core.JxRect> b = new LinkedHashMap<>();                     // GeoTopo p. 13, in points
        b.put("eine Abbildung.", new sugarcube.jexter.core.JxRect(394.6, 525.0, 77.5, 10.9));
        b.put("Y", new sugarcube.jexter.core.JxRect(382.2, 525.0, 5.5, 10.9));
        b.put("→", new sugarcube.jexter.core.JxRect(368.3, 525.0, 5.5, 10.9));
        b.put("Seien (X, T_X) … f : X", new sugarcube.jexter.core.JxRect(110.0, 523.9, 250.8, 12.0));   // the index lowers it
        b.put("Definition 12", new sugarcube.jexter.core.JxRect(90.1, 538.5, 69.9, 10.9));
        for (int i = 0; i < 12; i++) b.put("x" + i, new sugarcube.jexter.core.JxRect(110 + 40 * (i % 4), 450 - 20 * (i / 4), 6, 10.9));
        List<String> got = sugarcube.jexter.ocd.analysis.XYCut.order(new ArrayList<>(b.keySet()), b::get, k -> true);
        List<String> want = new ArrayList<>(List.of("Definition 12", "Seien (X, T_X) … f : X", "→", "Y", "eine Abbildung."));
        for (int i = 0; i < 12; i++) want.add("x" + i);
        return got.equals(want) ? ok() : List.of("read " + got);
    }

    // ── HOSTILE ──────────────────────────────────────────────────────────────────

    private static List<String> hostile(byte[] good, Path tmp) throws Exception {
        String page = member(good, PAGE);
        String chain = "<!ENTITY a \"AAAAAAAAAA\">" + "<!ENTITY b \"" + "&a;".repeat(10) + "\">"
                     + "<!ENTITY c \"" + "&b;".repeat(10) + "\">" + "<!ENTITY d \"" + "&c;".repeat(10) + "\">";
        var edits = new LinkedHashMap<String, UnaryOperator<String>>();     // name -> edit of the first page
        edits.put("xxe", s -> once(once(s, "<svg", "<!DOCTYPE svg [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>\n<svg"),
                "data-text=\"", "data-text=\"&xxe;"));
        edits.put("billion", s -> once(once(s, "<svg", "<!DOCTYPE svg [" + chain + "]>\n<svg"), "data-text=\"", "data-text=\"&d;"));
        edits.put("badmat", s -> s.replaceFirst("transform=\"matrix\\([^\"]*\\)\"", "transform=\"matrix(nope)\""));
        edits.put("badfont", s -> s.replaceFirst("data-font=\"[^\"]*\"", "data-font=\"NoSuchFont\""));
        edits.put("badclip", s -> once(s, "url(#c", "url(#zz"));
        edits.put("badpath", s -> s.replaceFirst("(<path id=\"[^\"]+\"[^>]*? d=\"M[^\"]*)\"", "$1 L1 1#\""));   // once looped forever
        edits.put("deepsvg", s -> last(s, "</svg>", "<g>".repeat(20_000) + "</g>".repeat(20_000) + "</svg>"));   // once a StackOverflowError

        boolean text = page.contains("data-font=\"");                     // a page with no text has no font to break
        Set<String> optional = text ? Set.of("badclip", "badpath") : Set.of("badclip", "badpath", "badfont", "badmat");
        List<String> bad = new ArrayList<>();
        var variants = new LinkedHashMap<String, byte[]>();
        for (var e : edits.entrySet()) {
            String edited = e.getValue().apply(page);
            if (edited.equals(page)) {                 // a payload that hits nothing tests nothing
                if (!optional.contains(e.getKey())) bad.add(e.getKey() + ": the payload found nothing to hit");
                continue;                              // a page with no clip, path or text has none to break
            }
            variants.put(e.getKey(), rezip(good, (n, b) -> n.endsWith(PAGE) ? edited.getBytes(StandardCharsets.UTF_8) : b));
        }
        if (text) variants.put("nofonts", rezip(good, (n, b) -> n.endsWith(FONTS) ? null : b));
        variants.put("deepjson", rezip(good, (n, b) -> n.endsWith("meta.json")                       // once a StackOverflowError
                ? ("[".repeat(100_000) + "]".repeat(100_000)).getBytes(StandardCharsets.UTF_8) : b));
        variants.put("trunc", Arrays.copyOf(good, good.length / 2));
        // A version this reader is not (FORMAT, Versions): an older one and none at all are refused like a newer one.
        String meta = member(good, "meta.json"), ver = "\"version\":\"" + OCDVocab.VERSION + "\"";
        if (!meta.contains(ver)) bad.add("meta.json states no " + ver);
        for (String[] v : new String[][] { { "oldver", "\"version\":\"4\"" }, { "nover", "\"v\":\"\"" } }) {
            byte[] edited = meta.replace(ver, v[1]).getBytes(StandardCharsets.UTF_8);
            variants.put(v[0], rezip(good, (n, b) -> n.endsWith("meta.json") ? edited : b));
        }

        // A request may not name a file of the engine's machine (ConvertOptions.LOCAL): over HTTP it would be
        // read for whoever asked. The command line may.
        for (String key : ConvertOptions.LOCAL) {
            try { ConvertOptions.fromRequest(Map.of(key, "/etc/passwd")); bad.add("a request set " + key); }
            catch (IllegalArgumentException refused) { /* the expected answer */ }
            if (!"/etc/passwd".equals(ConvertOptions.fromMap(Map.of(key, "/etc/passwd")).toMap().get(key)))
                bad.add("the command line lost " + key);
            try { Conversion.convert(good, "ocd", Map.of(key, "/etc/passwd")); bad.add("the Map form of convert took " + key); }
            catch (IllegalArgumentException refused) { /* the Map form is a request's */ }
        }

        for (var v : variants.entrySet()) {
            Path f = tmp.resolve("hostile-" + v.getKey() + ".ocd.epub");
            Files.write(f, v.getValue());
            String verdict = readHostile(f.toFile());
            // A missing reference may be read (and dropped) with a warning; everything else must be refused.
            boolean warnable = Set.of("badfont", "badclip", "nofonts").contains(v.getKey());
            boolean pass = verdict.startsWith("refused") || warnable && verdict.startsWith("warned");
            if (!pass) bad.add(v.getKey() + ": " + verdict);
        }

        // Passengers: the sidecar travels; markup, script and a path out of the package never do (once both were
        // written back into a container the engine signs).
        Path carried = tmp.resolve("hostile-passengers.ocd.epub");
        Files.write(carried, withMembers(good, Map.of("OEBPS/prism/augment.json", "{}", "OEBPS/evil.xhtml", "<script/>",
                "OEBPS/../../escape.txt", "x", "OEBPS/.hidden", "x")));
        Set<String> kept = OCDReader.read(carried.toFile()).passengers().keySet();
        if (!kept.equals(Set.of("prism/augment.json"))) bad.add("passengers carried: " + kept);

        // A link leads only to http, https or mailto: a javascript: href once ran in every viewer of the page.
        Path linked = tmp.resolve("hostile-jslink.ocd.epub");
        Files.write(linked, onPage(good, s -> last(s, "</svg>", "<g data-ocd=\"links\"><a href=\"javascript:alert(1)\">"
                + "<rect x=\"0\" y=\"0\" width=\"9\" height=\"9\"/></a></g></svg>")));
        for (OCDLink l : OCDReader.read(linked.toFile()).page(0).links())
            if (l.uri() != null && !l.uri().startsWith("http")) bad.add("a link kept " + l.uri());

        // An id is written back as it is: one that could close its attribute is refused. A formula's MathML too: what is no
        // MathML is dropped, the words of the formula kept.
        for (String tag : List.of("g", "clipPath")) {
            String named = page.replaceFirst("(<" + tag + " id=\"[^\"]*)\"", "$1&quot;/>&lt;script/>\"");
            if (named.equals(page)) continue;
            Path at = Files.write(tmp.resolve("hostile-id.ocd.epub"), onPage(good, s -> named));
            String verdict = readHostile(at.toFile());
            if (!verdict.startsWith("refused")) bad.add("an id with markup on a " + tag + ": " + verdict);
        }
        if (!"rich.pdf".equals(current)) return bad;                                          // the rest once: it owes nothing to the page
        String ns = "<math xmlns=\"http://www.w3.org/1998/Math/MathML\"", ok = ns + " display=\"block\"><semantics><mrow><mi>x</mi><mo fence=\"true\">(</mo></mrow><annotation encoding=\"application/x-tex\">x</annotation></semantics></math>";
        for (String m : List.of(ok, ns + "><mtext><script>alert(1)</script></mtext></math>", ns + "><mi onclick=\"alert(1)\">x</mi></math>", ns + " href=\"javascript:alert(1)\"><mi>x</mi></math>",
                ns + "><annotation-xml encoding=\"text/html\"><p xmlns=\"http://www.w3.org/1999/xhtml\"/></annotation-xml></math>", ns + "><mtext><![CDATA[><script>alert(1)</script>]]></mtext></math>",
                ns + "/><script>alert(1)</script>", "<math ><mi>x</mi></math>", ns + "><mi>x</mi>")) {
            OCDDocument doc = new OCDDocument();
            doc.add(new OCDPage(200, 200));
            doc.addStructure(new OCDStructure("s", "s", OCDStructure.Source.MODEL).root(new OCDStructNode(OCDStructNode.Type.DOCUMENT)
                    .add(new OCDStructNode(OCDStructNode.Type.FORMULA).text("x").math(m))));
            Path at = Files.write(tmp.resolve("hostile-math.ocd.epub"), Conversion.convert(doc, "ocd", Map.<String, String>of()).bytes());
            String read = OCDReader.read(at.toFile()).structures().getFirst().root().children().getFirst().math();
            if (!read.equals(m.equals(ok) ? ok : "")) bad.add("a formula read as " + read);
        }
        return bad;
    }

    // ── READ ─────────────────────────────────────────────────────────────────────

    /** A page of ink blocks standing for words, read by an engine that answers their boxes: both readings. */
    private static List<String> read() throws Exception {
        List<String> bad = new ArrayList<>();
        int[][] blocks = { {60, 60, 120, 30}, {200, 60, 90, 30}, {310, 60, 140, 30}, {60, 140, 110, 30} };
        String[] text = { "alpha", "beta", "gamma", "omega" };
        java.util.function.Function<double[], List<sugarcube.jexter.core.OcrClient.Word>> read = conf -> {
            List<sugarcube.jexter.core.OcrClient.Word> ws = new ArrayList<>();
            for (int i = 0; i < blocks.length; i++) ws.add(new sugarcube.jexter.core.OcrClient.Word(text[i],
                    new sugarcube.jexter.core.JxRect(blocks[i][0], blocks[i][1], blocks[i][2], blocks[i][3]), conf[i], i < 3 ? 0 : 1));
            return ws;
        };
        BufferedImage page = new BufferedImage(520, 240, BufferedImage.TYPE_INT_RGB);
        var g = page.createGraphics();
        g.setColor(java.awt.Color.WHITE); g.fillRect(0, 0, 520, 240);
        g.setColor(java.awt.Color.BLACK);
        for (int[] b : blocks) g.fillRect(b[0] + 2, b[1] + 2, b[2] - 4, b[3] - 4);
        g.dispose();
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(page, "png", png);
        byte[] picture = png.toByteArray();

        sugarcube.jexter.core.OcrClient sure = engine(read.apply(new double[]{0.99, 0.95, 0.9, 0.97}));
        sugarcube.jexter.core.OcrClient doubt = engine(read.apply(new double[]{0.99, 0.95, 0.9, 0.3}));
        var invisible = sugarcube.jexter.core.ConvertOptions.fromMap(Map.of());
        var redrawn = sugarcube.jexter.core.ConvertOptions.fromMap(Map.of("ocrText", "redrawn"));

        // the first reading: the picture is the page, every word invisible over it
        OCDDocument a = sugarcube.jexter.imageimport.ImageImporter.convert(picture, invisible, sure);
        if (a.page(0).images().count() != 1) bad.add("invisible: the picture is not the page");
        if (a.page(0).texts().count() != 4 || a.page(0).texts().anyMatch(t -> !t.isInvisible())) bad.add("invisible: a word is not invisible text");

        // a PAGE SET: pictures zipped, pages.json their order and resolution; a zip opening with mimetype stays a container
        java.util.function.Function<java.util.Map<String, byte[]>, byte[]> zipOf = members -> {
            try {
                ByteArrayOutputStream z = new ByteArrayOutputStream();
                try (var out = new java.util.zip.ZipOutputStream(z)) {
                    for (var m : members.entrySet()) { out.putNextEntry(new java.util.zip.ZipEntry(m.getKey())); out.write(m.getValue()); out.closeEntry(); }
                }
                return z.toByteArray();
            } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        };
        BufferedImage small = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream smallPng = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(small, "png", smallPng);
        var pageSet = new java.util.LinkedHashMap<String, byte[]>();
        pageSet.put("a.png", picture); pageSet.put("b.png", smallPng.toByteArray());
        pageSet.put("pages.json", "{\"pages\": [{\"file\": \"b.png\", \"dpi\": 144}, \"a.png\"]}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        byte[] pagesZip = zipOf.apply(pageSet);
        if (!sugarcube.jexter.imageimport.ImageImporter.isPages(pagesZip)) bad.add("page set: not known as one");
        OCDDocument ps = sugarcube.jexter.imageimport.ImageImporter.convert(pagesZip, invisible, sure);
        if (ps.pageCount() != 2) bad.add("page set: " + ps.pageCount() + " pages, not 2");
        else if (Math.abs(ps.page(0).mediaBox().width() - 20) > 0.01 || Math.abs(ps.page(1).mediaBox().width() - 520 * 72.0 / 300) > 0.5)
            bad.add("page set: not in pages.json's order and resolution (" + ps.page(0).mediaBox().width() + ", " + ps.page(1).mediaBox().width() + ")");
        var epubish = new java.util.LinkedHashMap<String, byte[]>();
        epubish.put("mimetype", "application/epub+zip".getBytes(java.nio.charset.StandardCharsets.US_ASCII)); epubish.put("a.png", picture);
        if (sugarcube.jexter.imageimport.ImageImporter.isPages(zipOf.apply(epubish))) bad.add("page set: a zip opening with mimetype taken for one");
        for (var hostile : List.of(java.util.Map.of("a.txt", new byte[]{1, 2, 3}),
                java.util.Map.of("a.png", picture, "pages.json", "{\"pages\": [\"gone.png\"]}".getBytes(java.nio.charset.StandardCharsets.UTF_8)))) {
            try { sugarcube.jexter.imageimport.ImageImporter.convert(zipOf.apply(hostile), invisible, null); bad.add("page set: " + hostile.keySet() + " accepted"); }
            catch (java.io.IOException expected) { /* refused, with its reason */ }
        }
        var many = new java.util.TreeMap<String, byte[]>();
        for (int i = 0; i <= sugarcube.jexter.imageimport.ImageImporter.MAX_PAGES; i++) many.put(String.format("%04d.png", i), smallPng.toByteArray());
        try { sugarcube.jexter.imageimport.ImageImporter.convert(zipOf.apply(many), invisible, null); bad.add("page set: more than MAX_PAGES pages accepted"); }
        catch (java.io.IOException expected) { /* the bound */ }

        // redrawn, every word sure: drawn as text, and the picture — nothing but those words — dropped
        OCDDocument b = sugarcube.jexter.imageimport.ImageImporter.convert(picture, redrawn, sure);
        if (b.page(0).images().count() != 0) bad.add("redrawn: a picture left with no ink was kept");
        if (b.page(0).texts().filter(t -> !t.isInvisible()).count() != 4) bad.add("redrawn: not every sure word was drawn");
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        sugarcube.jexter.write.PdfWriter.write(b, pdf, sugarcube.jexter.core.ConvertOptions.fromMap(Map.of("selectable", "true")));
        String copied = pdfText(pdf.toByteArray());
        for (String w : text) if (!copied.contains(w)) bad.add("redrawn: \"" + w + "\" cannot be copied from the PDF (" + copied.strip() + ")");

        // an engine that pads its boxes (some engines' boxes are taller than the letters): the words are measured in the
        // picture, so they come out the size the snug boxes give, not set at the padding (where all were refused)
        List<sugarcube.jexter.core.OcrClient.Word> padded = new ArrayList<>();
        for (var w : read.apply(new double[]{0.99, 0.95, 0.9, 0.97})) padded.add(new sugarcube.jexter.core.OcrClient.Word(
                w.text(), w.box().inflate(8, 14), w.confidence(), w.line()));
        OCDDocument p = sugarcube.jexter.imageimport.ImageImporter.convert(picture, redrawn, engine(padded));
        var snug = b.page(0).texts().filter(t -> !t.isInvisible()).toList();
        var loose = p.page(0).texts().filter(t -> !t.isInvisible()).toList();
        if (loose.size() != 4) bad.add("redrawn, padded boxes: " + loose.size() + " of 4 words drawn");
        else for (int i = 0; i < 4; i++)
            if (Math.abs(loose.get(i).fontSize() / snug.get(i).fontSize() - 1) > 0.03)
                bad.add("redrawn, padded boxes: \"" + text[i] + "\" set at " + loose.get(i).fontSize() + ", not " + snug.get(i).fontSize());

        // set, not pasted: one size a paragraph (two lines a few pixels apart in height), one stretch a line (two
        // words whose boxes want 1.10 and 1.15: the line takes one, the spacing between letters absorbs the rest)
        // — and a line far below, taller, is a paragraph of its own, at its own size
        {
            var ttf = new org.apache.fontbox.ttf.TTFParser().parse(new org.apache.pdfbox.io.RandomAccessReadBuffer(sugarcube.jexter.pdfimport.TtfImporter.standardSans()));
            var cmap = ttf.getUnicodeCmapLookup();
            double upm = ttf.getUnitsPerEm();
            java.util.function.ToDoubleFunction<String> em = w -> w.codePoints().mapToDouble(c -> {
                try { return ttf.getAdvanceWidth(cmap.getGlyphId(c)) / upm; } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            }).sum();
            String[][] said = { {"same", "move"}, {"once", "more"}, {"secure"} };
            int[][] lineAt = { {40, 20}, {66, 21}, {200, 30} };              // y, ink height (px)
            double[][] want = { {1.10, 1.15}, {1.12, 1.12}, {1.0} };         // the stretch each word's box asks
            BufferedImage set = new BufferedImage(700, 300, BufferedImage.TYPE_INT_RGB);
            var gs = set.createGraphics();
            gs.setColor(java.awt.Color.WHITE); gs.fillRect(0, 0, 700, 300);
            gs.setColor(java.awt.Color.BLACK);
            List<sugarcube.jexter.core.OcrClient.Word> ws = new ArrayList<>();
            for (int l = 0; l < said.length; l++) {
                int x = 40, y = lineAt[l][0], h = lineAt[l][1];
                for (int k = 0; k < said[l].length; k++) {
                    int w = (int) Math.round(em.applyAsDouble(said[l][k]) * h / 0.53 * want[l][k]);
                    gs.fillRect(x, y, w, h);
                    ws.add(new sugarcube.jexter.core.OcrClient.Word(said[l][k], new sugarcube.jexter.core.JxRect(x - 2, y - 2, w + 4, h + 4), 0.99, l));
                    x += w + h;
                }
            }
            gs.dispose();
            ByteArrayOutputStream setPng = new ByteArrayOutputStream();
            javax.imageio.ImageIO.write(set, "png", setPng);
            var drawn = sugarcube.jexter.imageimport.ImageImporter.convert(setPng.toByteArray(), redrawn, engine(ws)).page(0).texts()
                    .filter(t -> !t.isInvisible()).collect(java.util.stream.Collectors.toMap(t -> t.text().strip(), t -> t, (x, y) -> x));
            if (!drawn.keySet().containsAll(List.of("same", "move", "once", "more", "secure"))) bad.add("set: not every word drawn " + drawn.keySet());
            else {
                if (Math.abs(drawn.get("same").transform().a() - drawn.get("move").transform().a()) > 1e-9)
                    bad.add("set: the words of one line are stretched apart (" + drawn.get("same").transform().a() + ", " + drawn.get("move").transform().a() + ")");
                if (drawn.get("same").fontSize() != drawn.get("more").fontSize())
                    bad.add("set: one paragraph, two sizes (" + drawn.get("same").fontSize() + ", " + drawn.get("more").fontSize() + ")");
                if (Math.abs(drawn.get("secure").fontSize() / drawn.get("same").fontSize() - 1) < 0.3)
                    bad.add("set: a taller line far below took the paragraph's size");
            }
        }

        // redrawn, one word in doubt: it keeps its pixels (and lies invisible over them); the others are erased
        OCDDocument c = sugarcube.jexter.imageimport.ImageImporter.convert(picture, redrawn, doubt);
        var kept = c.page(0).images().findFirst();
        if (kept.isEmpty()) bad.add("redrawn: the picture of a doubtful word was dropped");
        else {
            BufferedImage stored = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(c.image(kept.get().resourceRef())));
            if ((stored.getRGB(120, 75) & 0xFF) < 200) bad.add("redrawn: a redrawn word's pixels were not erased");
            if ((stored.getRGB(115, 155) & 0xFF) > 60) bad.add("redrawn: the doubtful word's pixels were erased");
        }
        if (c.page(0).texts().filter(t -> !t.isInvisible()).count() != 3) bad.add("redrawn: the doubtful word was drawn, or a sure one was not");
        // and the redrawn reading is an ordinary container: written, read back, written again the same
        byte[] ocd = Conversion.convert(c, "ocd", sugarcube.jexter.core.ConvertOptions.fromMap(Map.of())).bytes();
        if (!Arrays.equals(ocd, to(ocd, "ocd"))) bad.add("redrawn: the container drifts when written again");
        if (!pdfText(Conversion.convert(ocd, "pdf", Map.of("selectable", "true")).bytes()).contains("gamma"))
            bad.add("redrawn: the container's PDF lost a drawn word");

        try { sugarcube.jexter.imageimport.ImageImporter.convert(picture, sugarcube.jexter.core.ConvertOptions.fromMap(Map.of("ocrText", "maybe")), sure); bad.add("ocrText=maybe was taken"); }
        catch (IllegalArgumentException refused) { /* in those words */ }
        // a transcript laid on the picture's own lines and words: each word on its box, in order; a line the picture
        // does not have is counted, never placed somewhere
        BufferedImage typed = new BufferedImage(900, 300, BufferedImage.TYPE_INT_RGB);
        var tg = typed.createGraphics();
        tg.setColor(java.awt.Color.WHITE); tg.fillRect(0, 0, 900, 300);
        tg.setColor(java.awt.Color.BLACK); tg.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 36));
        tg.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        String[] typedLines = { "Keeper From Years", "The jetty is long", "and the lamp turns" };
        for (int i = 0; i < typedLines.length; i++) tg.drawString(typedLines[i], 40, 80 + 70 * i);
        tg.dispose();
        var tout = new ByteArrayOutputStream();
        ImageIO.write(typed, "png", tout);
        var transcript = new sugarcube.jexter.imageimport.TranscriptOcr("gate", (img, lang) -> List.of("Keeper From Years", "The jetty is long", "Fig. 3", "and the lamp turns"));
        List<sugarcube.jexter.core.OcrClient.Word> laid = transcript.read(tout.toByteArray(), null);
        String order = String.join(" ", laid.stream().map(sugarcube.jexter.core.OcrClient.Word::text).toList());
        if (!order.equals("Keeper From Years The jetty is long and the lamp turns")) bad.add("transcript: laid as " + order);
        if (transcript.unplaced() != 1) bad.add("transcript: a line the picture does not have was placed, or more were lost: " + transcript.unplaced());
        var fm = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics().getFontMetrics(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 36));
        for (var wd : laid)
            if (wd.text().equals("jetty")) {
                double x = 40 + fm.stringWidth("The ");
                if (Math.abs(wd.box().x() - x) > 6 || wd.confidence() < 0.8) bad.add("transcript: « jetty » not on its own box: " + wd.box() + " (" + wd.confidence() + "), drawn at " + x);
            }
        // two justified columns: a line is cut at the gutter only, never at its own wide spaces — the other column's
        // lines beside it are no evidence of a gutter (they cut every line of the bench's scan); and every line has
        // one height, set on its baseline, so « massa. » with no ascender reads as the same type, not a new paragraph
        String[][] cols = {
            { "Lorem ipsum dolor sit amet, con-", "sectetuer adipiscing elit. Ut purus", "elit, vestibulum ut, placerat ac,", "adipiscing vitae, felis. Curabitur", "dictum gravida mauris nam arcu", "massa." },
            { "Nulla malesuada porttitor diam.", "Donec felis erat, congue non,", "volutpat at, tincidunt tristique,", "libero. Vivamus viverra fermentum", "felis. Donec nonummy pellentesque", "ante. Phasellus adipiscing semper." } };
        BufferedImage two = new BufferedImage(1100, 320, BufferedImage.TYPE_INT_RGB);
        var wg = two.createGraphics();
        wg.setColor(java.awt.Color.WHITE); wg.fillRect(0, 0, 1100, 320);
        wg.setColor(java.awt.Color.BLACK); wg.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.PLAIN, 26));
        wg.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        var wm = wg.getFontMetrics();
        int measure = 0;                                                     // the column's width: its longest line, set loose
        for (String[] cl : cols) for (String l : cl) measure = Math.max(measure, wm.stringWidth(l) + 40);
        for (int col = 0; col < 2; col++)
            for (int l = 0; l < cols[col].length; l++) {
                String[] ws = cols[col][l].split(" ");
                int x = 30 + (measure + 34) * col, y = 60 + 40 * l, inked = 0;
                for (String w : ws) inked += wm.stringWidth(w);
                double gap = l == cols[col].length - 1 || ws.length < 2 ? wm.stringWidth(" ") : (measure - inked) / (double) (ws.length - 1);   // justified
                double at = x;
                for (String w : ws) { wg.drawString(w, (float) at, y); at += wm.stringWidth(w) + gap; }
            }
        wg.dispose();
        var wout = new ByteArrayOutputStream();
        ImageIO.write(two, "png", wout);
        List<String> both = new ArrayList<>(Arrays.asList(cols[0]));
        both.addAll(Arrays.asList(cols[1]));
        var twoRead = new sugarcube.jexter.imageimport.TranscriptOcr("gate", (img, lang) -> both);
        OCDDocument td = sugarcube.jexter.imageimport.ImageImporter.convert(wout.toByteArray(), sugarcube.jexter.core.ConvertOptions.fromMap(Map.of()), twoRead);
        String tmd = sugarcube.jexter.write.MarkdownWriter.toMarkdown(td);
        if (twoRead.unplaced() != 0) bad.add("transcript, two columns: lines left out " + twoRead.leftOut());
        String joined = String.join(" ", both).replace("con- sectetuer", "consectetuer");
        if (!tmd.replaceAll("\\s+", " ").strip().equals(joined)) bad.add("transcript, two columns: read as « " + tmd.replaceAll("\\s+", " ").strip() + " »");
        var sizes = td.page(0).texts().mapToDouble(t -> t.fontSize()).summaryStatistics();
        if (sizes.getMax() > 1.1 * sizes.getMin()) bad.add("transcript, two columns: the lines are set at sizes from " + sizes.getMin() + " to " + sizes.getMax());
        // a line ending on the hyphen a transcript writes — the Unicode one, the soft one — joins its word again:
        // read only as « - », « con‐ » + « sectetuer » came out as two words
        for (String hy : List.of("\u2010", "\u00AD")) {
            String[] broken = { "Lorem ipsum dolor sit amet, con" + hy, "sectetuer adipiscing elit." };
            BufferedImage hp = new BufferedImage(900, 160, BufferedImage.TYPE_INT_RGB);
            var hg = hp.createGraphics();
            hg.setColor(java.awt.Color.WHITE); hg.fillRect(0, 0, 900, 160);
            hg.setColor(java.awt.Color.BLACK); hg.setFont(new java.awt.Font(java.awt.Font.SERIF, java.awt.Font.PLAIN, 34));
            hg.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            hg.drawString("Lorem ipsum dolor sit amet, con-", 40, 60);
            hg.drawString(broken[1], 40, 110);
            hg.dispose();
            var hout = new ByteArrayOutputStream();
            ImageIO.write(hp, "png", hout);
            OCDDocument hd = sugarcube.jexter.imageimport.ImageImporter.convert(hout.toByteArray(), sugarcube.jexter.core.ConvertOptions.fromMap(Map.of()),
                    new sugarcube.jexter.imageimport.TranscriptOcr("gate", (img, lang) -> List.of(broken)));
            String hmd = sugarcube.jexter.write.MarkdownWriter.toMarkdown(hd).strip();
            if (!hmd.contains("amet, consectetuer adipiscing")) bad.add("transcript: a line-final U+" + String.format("%04X", (int) hy.charAt(0)) + " did not join its word: " + hmd);
        }
        bad.addAll(readPdf(page, sure));
        // an engine that fails stops the conversion, its reason said: never a page silently without its words
        sugarcube.jexter.core.OcrClient down = new sugarcube.jexter.core.OcrClient() {
            @Override public List<Word> read(byte[] image, String lang) throws java.io.IOException { throw new java.io.IOException("the endpoint does not resolve"); }
            @Override public String engine() { return "gate"; }
        };
        try { sugarcube.jexter.imageimport.ImageImporter.convert(picture, sugarcube.jexter.core.ConvertOptions.fromMap(Map.of()), down); bad.add("a failing engine gave a page without its words"); }
        catch (java.io.IOException said) { if (!said.getMessage().contains("does not resolve")) bad.add("a failing engine's reason is lost: " + said.getMessage()); }
        return bad;
    }

    /** A PDF's pages that are pictures: read when {@code ocrPages} allows them all, else none; a page with words of its
     *  own is never asked; a page turned by {@code /Rotate} comes out upright, its words where they are seen. */
    private static List<String> readPdf(BufferedImage picture, sugarcube.jexter.core.OcrClient sure) throws Exception {
        List<String> bad = new ArrayList<>();
        float w = picture.getWidth() * 72f / 300, h = picture.getHeight() * 72f / 300;
        BufferedImage onSide = new BufferedImage(picture.getHeight(), picture.getWidth(), BufferedImage.TYPE_INT_RGB);   // a quarter turn left
        for (int y = 0; y < picture.getHeight(); y++) for (int x = 0; x < picture.getWidth(); x++)
            onSide.setRGB(y, picture.getWidth() - 1 - x, picture.getRGB(x, y));
        byte[] pdf;
        try (PDDocument d = new PDDocument()) {
            var sans = new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA);
            for (String kind : List.of("scan", "strips", "turned", "words")) {
                boolean turned = kind.equals("turned");
                PDPage p = new PDPage(turned ? new org.apache.pdfbox.pdmodel.common.PDRectangle(h, w) : new org.apache.pdfbox.pdmodel.common.PDRectangle(w, h));
                if (turned) p.setRotation(90);
                d.addPage(p);
                try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(d, p)) {
                    if (kind.equals("strips")) for (int k = 0; k < 3; k++)
                        cs.drawImage(org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(d,
                                picture.getSubimage(0, k * 80, picture.getWidth(), 80)), 0, h / 3 * (2 - k), w, h / 3);
                    else cs.drawImage(org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(d, turned ? onSide : picture), 0, 0, turned ? h : w, turned ? w : h);
                    if (kind.equals("words") || kind.equals("scan")) {          // words of its own amid the page; a stamp at its foot
                        cs.beginText(); cs.setFont(sans, 4); cs.newLineAtOffset(5, kind.equals("scan") ? 1 : h / 2); cs.showText("its own"); cs.endText();
                    }
                }
            }
            var out = new ByteArrayOutputStream();
            d.save(out);
            pdf = out.toByteArray();
        }
        var asked = new java.util.concurrent.atomic.AtomicInteger();
        sugarcube.jexter.core.OcrClient.bind(new sugarcube.jexter.core.OcrClient() {
            @Override public List<Word> read(byte[] image, String lang) throws java.io.IOException { asked.incrementAndGet(); return sure.read(image, lang); }
            @Override public String engine() { return "gate"; }
            @Override public int parallel() { return 2; }
        });
        try {
            for (int allowed : new int[]{ 0, 2, 3 }) {
                int[] said = { -1, -1 };
                var opts = ConvertOptions.fromMap(Map.of("ocrPages", "" + allowed));
                opts.progress(p -> { if (p.stage() == sugarcube.jexter.core.JxProgress.Stage.OCR) { said[0] = p.done(); said[1] = p.total(); } });
                asked.set(0);
                OCDDocument doc = PdfImporter.convert(pdf, opts);
                int read = allowed == 3 ? 3 : 0;
                if (asked.get() != read || said[0] != read || said[1] != 3)
                    bad.add("picture pages, ocrPages=" + allowed + ": " + asked.get() + " read, said " + said[0] + " of " + said[1]);
                if (read == 0) { if (!doc.layers().isEmpty()) bad.add("picture pages: a recognition layer with nothing read"); continue; }
                for (int i = 0; i < 4; i++) {
                    OCDPage p = doc.page(i);
                    var words = p.texts().filter(OCDText::isInvisible).toList();
                    if (words.size() != (i < 3 ? 4 : 0)) { bad.add("picture page " + (i + 1) + ": " + words.size() + " word(s) laid"); continue; }
                    if (i == 3) continue;
                    if (p.rotation() != 0 || Math.abs(p.mediaBox().width() - w) > 0.01) bad.add("picture page " + (i + 1) + ": not upright");
                    var b = words.stream().filter(t -> t.text().strip().equals("omega")).findFirst().orElseThrow().bounds();
                    if (Math.abs(b.x() - 60 * 0.24) > 0.5 || Math.abs(b.cy() - (h - 155 * 0.24)) > 1) bad.add("picture page " + (i + 1) + ": « omega » at " + b);
                }
                if (new String(Conversion.convert(doc, "md", ConvertOptions.defaults()).bytes(), java.nio.charset.StandardCharsets.UTF_8).split("<!-- image -->", -1).length > 2)
                    bad.add("a scan's own picture came out as a figure");
            }
        } finally {
            sugarcube.jexter.core.OcrClient.bind(null);
        }
        return bad;
    }

    private static sugarcube.jexter.core.OcrClient engine(List<sugarcube.jexter.core.OcrClient.Word> words) {
        return new sugarcube.jexter.core.OcrClient() {
            @Override public List<Word> read(byte[] image, String lang) { return words; }
            @Override public String engine() { return "gate"; }
        };
    }

    private static String pdfText(byte[] pdf) throws Exception {
        try (PDDocument d = Loader.loadPDF(pdf)) { return new org.apache.pdfbox.text.PDFTextStripper().getText(d); }
    }

    // ── BOUNDS ───────────────────────────────────────────────────────────────────

    /** Small hostile inputs, built here (they are not corpus documents: every other gate would trip on them). Each
     *  once cost the heap or the stack; now each is refused with a reason, or read with what it can bear. */
    private static List<String> bounds(Path tmp) throws Exception {
        List<String> bad = new ArrayList<>();
        byte[] picture = pdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(200, 200), (d, p) -> {
            var img = org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(d, new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB));
            try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(d, p)) { cs.drawImage(img, 20, 20, 100, 100); }
        });
        byte[] ocd = to(picture, "ocd");

        // One font program named by 3000 font dictionaries that say the same thing (a page-by-page producer: 6,501
        // for 31 distinct). PDFBox caches a font by the object naming it, and parsed the program 3000 times.
        byte[] named = pdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(400, 400), (d, p) -> {
            var face = org.apache.pdfbox.pdmodel.font.PDTrueTypeFont.load(d,
                    org.apache.pdfbox.pdmodel.font.PDFont.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf"),
                    org.apache.pdfbox.pdmodel.font.encoding.WinAnsiEncoding.INSTANCE);
            var fonts = new org.apache.pdfbox.cos.COSDictionary();
            StringBuilder ops = new StringBuilder();
            face.encode("Ab");                                       // the subset is the whole face: two codes used
            for (int i = 0; i < 3000; i++) {
                var same = new org.apache.pdfbox.cos.COSDictionary(face.getCOSObject());
                same.setDirect(false);
                fonts.setItem("F" + i, same);
                ops.append("BT /F").append(i).append(" 8 Tf ").append(10 + i % 30 * 12).append(' ').append(380 - i / 30 * 3.5).append(" Td (Ab) Tj ET\n");
            }
            var res = new org.apache.pdfbox.pdmodel.PDResources();
            res.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.FONT, fonts);
            p.setResources(res);
            p.setContents(new org.apache.pdfbox.pdmodel.common.PDStream(d, new java.io.ByteArrayInputStream(ops.toString().getBytes(StandardCharsets.US_ASCII))));
        });
        long t0 = System.nanoTime();
        OCDDocument once = PdfImporter.convert(named, ConvertOptions.defaults());
        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (once.fonts().size() != 1) bad.add("3000 dictionaries of one font: " + once.fonts().size() + " fonts");
        if (ms > 4000) bad.add("3000 dictionaries of one font took " + ms + " ms to import, expected the program parsed once");

        // Forms nested twelve deep, each drawn ten times by the one around it: 10¹² times nothing, in 3 KB. It has no end
        // of its own: the host interrupts its thread, and the engine stops at the next operator.
        byte[] nested = pdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(300, 300), (d, p) -> {
            org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject inner = null;
            for (int level = 0; level <= 12; level++) {
                var form = new org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject(d);
                form.setBBox(new org.apache.pdfbox.pdmodel.common.PDRectangle(300, 300));
                form.setResources(new org.apache.pdfbox.pdmodel.PDResources());
                String ops = "q Q\n";
                if (inner != null) ops = ("/" + form.getResources().add(inner).getName() + " Do\n").repeat(10);
                try (var os = form.getContentStream().createOutputStream()) { os.write(ops.getBytes(StandardCharsets.US_ASCII)); }
                inner = form;
            }
            try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(d, p)) { cs.drawForm(inner); }
        });
        String[] ended = { "still running 10 s after it was stopped" };
        Thread bombed = new Thread(() -> {
            try { PdfImporter.convert(nested, ConvertOptions.defaults()); ended[0] = "finished by itself"; }
            catch (java.util.concurrent.CancellationException stopped) { ended[0] = "stopped"; }
            catch (Throwable t) { ended[0] = "threw " + t; }
        });
        bombed.setDaemon(true);
        bombed.start();
        bombed.join(1000);
        bombed.interrupt();
        bombed.join(10_000);
        if (!ended[0].equals("stopped")) bad.add("forms nested twelve deep, interrupted: " + ended[0]);

        // 300 MB of zeros in a 300 KB member: once an OutOfMemoryError, now refused by the container's door.
        Path bomb = tmp.resolve("bounds-bomb.ocd.epub");
        Files.write(bomb, withZeros(ocd, 300L << 20, "OEBPS/extra/bomb.bin"));
        String verdict = readHostile(bomb.toFile());
        if (!verdict.startsWith("refused")) bad.add("zip bomb: " + verdict);

        // Members each under their own ceiling, together past the container's: refused too, as they inflate.
        byte[] many = withZeros(ocd, 250L << 20, "OEBPS/extra/1.bin", "OEBPS/extra/2.bin", "OEBPS/extra/3.bin", "OEBPS/extra/4.bin", "OEBPS/extra/5.bin");
        try (var zip = new sugarcube.jexter.ocd.io.OcdZip(Files.write(tmp.resolve("bounds-many.ocd.epub"), many).toFile())) {
            for (var e : zip.entries()) try (var in = zip.open(e)) { in.transferTo(java.io.OutputStream.nullOutputStream()); }
            bad.add("a container inflated past 1 GB, member by member");
        } catch (java.io.IOException refused) { if (!refused.getMessage().contains("container inflates past")) bad.add("a container past 1 GB: " + refused.getMessage()); }

        // A picture just past the budget (10001², 300 MB decoded from 300 KB): refused before a pixel is decoded.
        byte[] wide = png(10_001, 10_001);
        byte[] huge = rezip(ocd, (n, b) -> n.contains("/images/img_") ? wide : b);
        if (Arrays.equals(huge, ocd)) bad.add("the picture fixture stored no image member");
        else refused(bad, "a container's 10001² picture exported to pdf", () -> to(huge, "pdf"));

        // The same in a PDF: the dictionary states the size, a few bytes back it.
        survives(bad, "a PDF image declaring 40000²", () -> to(pdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(200, 200), (d, p) -> {
            var s = d.getDocument().createCOSStream();
            try (var o = s.createRawOutputStream()) { o.write(new byte[16]); }
            s.setItem(org.apache.pdfbox.cos.COSName.TYPE, org.apache.pdfbox.cos.COSName.XOBJECT);
            s.setItem(org.apache.pdfbox.cos.COSName.SUBTYPE, org.apache.pdfbox.cos.COSName.IMAGE);
            s.setInt(org.apache.pdfbox.cos.COSName.WIDTH, 40_000);
            s.setInt(org.apache.pdfbox.cos.COSName.HEIGHT, 40_000);
            s.setInt(org.apache.pdfbox.cos.COSName.BITS_PER_COMPONENT, 8);
            s.setItem(org.apache.pdfbox.cos.COSName.COLORSPACE, org.apache.pdfbox.cos.COSName.DEVICEGRAY);
            var img = new org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject(new org.apache.pdfbox.pdmodel.common.PDStream(s), null);
            try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(d, p)) { cs.drawImage(img, 20, 20, 100, 100); }
        }), "ocd"));

        // A transparency group on a 4000-pt page, baked at 300 dpi: once 2.7 billion pixels from a 1 KB PDF.
        survives(bad, "a group on a 4000-pt page", () -> to(pdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(4000, 4000), (d, p) -> {
            var form = new org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject(d);
            form.setBBox(new org.apache.pdfbox.pdmodel.common.PDRectangle(4000, 4000));
            var group = new org.apache.pdfbox.cos.COSDictionary();
            group.setItem(org.apache.pdfbox.cos.COSName.S, org.apache.pdfbox.cos.COSName.TRANSPARENCY);
            form.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.GROUP, group);
            try (var o = form.getContentStream().createOutputStream()) {
                o.write("0 0 1 rg 0 0 3000 3000 re f 1 0 0 rg 1000 1000 3000 3000 re f".getBytes(StandardCharsets.US_ASCII));
            }
            var gs = new org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState();
            gs.setNonStrokingAlphaConstant(0.5f);
            try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(d, p)) { cs.setGraphicsStateParameters(gs); cs.drawForm(form); }
        }), "ocd"));

        // An outline item that is its own child, a tag that is its own kid: once a StackOverflowError each.
        survives(bad, "a cyclic outline and tag tree", () -> to(pdf(new org.apache.pdfbox.pdmodel.common.PDRectangle(200, 200), (d, p) -> {
            var outline = new org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline();
            var item = new PDOutlineItem();
            item.setTitle("loop");
            outline.addLast(item);
            item.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.FIRST, item);
            item.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.LAST, item);
            d.getDocumentCatalog().setDocumentOutline(outline);
            var root = new org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureTreeRoot();
            var el = new PDStructureElement("P", root);
            el.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.K, el);
            root.appendKid(el);
            d.getDocumentCatalog().setStructureTreeRoot(root);
            var mark = new org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDMarkInfo();
            mark.setMarked(true);
            d.getDocumentCatalog().setMarkInfo(mark);
        }), "md"));

        // Repetition is a feature, a 3000-fold one is not: 9 KB of request once made a 152 MB PDF of one page.
        refused(bad, "a selection of 3000 copies of one page", () -> Pages.parse("1-,".repeat(3000), 1));

        // A host whose locale writes its own digits writes the same container (once page-۰۰۱, and images that
        // collapsed onto one name).
        Locale was = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("fa"));
            if (!Arrays.equals(ocd, to(picture, "ocd"))) bad.add("a Persian locale changed the container's bytes");
        } finally { Locale.setDefault(was); }
        return bad;
    }

    private interface Build { void on(PDDocument d, PDPage p) throws Exception; }

    /** A one-page PDF of {@code size}, built by {@code b}. */
    private static byte[] pdf(org.apache.pdfbox.pdmodel.common.PDRectangle size, Build b) throws Exception {
        try (PDDocument d = new PDDocument()) {
            PDPage p = new PDPage(size);
            d.addPage(p);
            b.on(d, p);
            var out = new ByteArrayOutputStream();
            d.save(out);
            return out.toByteArray();
        }
    }

    private interface Run { Object run() throws Exception; }

    /** {@code r} must be refused (an exception), never accepted, never a crash. */
    private static void refused(List<String> bad, String what, Run r) {
        try { r.run(); bad.add(what + ": accepted"); }
        catch (Exception expected) { /* the answer */ }
        catch (Error e) { bad.add(what + ": " + e); }
    }

    /** {@code r} must come back, whatever it keeps. */
    private static void survives(List<String> bad, String what, Run r) {
        try { r.run(); } catch (Exception | Error e) { bad.add(what + ": " + e); }
    }

    /** A black {@code w × h} PNG, 8-bit RGB, written row by row so it never exists decoded here. */
    private static byte[] png(int w, int h) throws Exception {
        var idat = new ByteArrayOutputStream();
        try (var z = new DeflaterOutputStream(idat)) { byte[] row = new byte[1 + 3 * w]; for (int y = 0; y < h; y++) z.write(row); }
        var buf = new ByteArrayOutputStream();
        var out = new java.io.DataOutputStream(buf);
        out.write(new byte[] { (byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10 });
        chunk(out, "IHDR", java.nio.ByteBuffer.allocate(13).putInt(w).putInt(h).put((byte) 8).put((byte) 2).array());
        chunk(out, "IDAT", idat.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return buf.toByteArray();
    }

    private static void chunk(java.io.DataOutputStream out, String type, byte[] data) throws Exception {
        byte[] t = type.getBytes(StandardCharsets.US_ASCII);
        var crc = new CRC32();
        crc.update(t);
        crc.update(data);
        out.writeInt(data.length);
        out.write(t);
        out.write(data);
        out.writeInt((int) crc.getValue());
    }

    /** The same container with a member of {@code n} zeros added, deflated as it is written. */
    private static byte[] withZeros(byte[] zip, long n, String... names) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zi = new ZipInputStream(new java.io.ByteArrayInputStream(zip)); var zo = new ZipOutputStream(out)) {
            for (ZipEntry e; (e = zi.getNextEntry()) != null; ) { zo.putNextEntry(new ZipEntry(e.getName())); zo.write(zi.readAllBytes()); }
            byte[] zeros = new byte[1 << 20];
            for (String name : names) {
                zo.putNextEntry(new ZipEntry(name));
                for (long left = n; left > 0; left -= zeros.length) zo.write(zeros, 0, (int) Math.min(zeros.length, left));
            }
        }
        return out.toByteArray();
    }

    /** The same container with {@code extra} members added (name → text). */
    private static byte[] withMembers(byte[] zip, Map<String, String> extra) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zi = new ZipInputStream(new java.io.ByteArrayInputStream(zip)); var zo = new ZipOutputStream(out)) {
            for (ZipEntry e; (e = zi.getNextEntry()) != null; ) { zo.putNextEntry(new ZipEntry(e.getName())); zo.write(zi.readAllBytes()); }
            for (var e : new TreeMap<>(extra).entrySet()) {
                zo.putNextEntry(new ZipEntry(e.getKey()));
                zo.write(e.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return out.toByteArray();
    }

    /** "refused: …", "warned: …", "crashed: …", "LEAK …" or "silent". A read that never returns fails too. */
    private static String readHostile(File f) throws Exception {
        warnings.clear();
        ExecutorService ex = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });
        try {
            return ex.submit(() -> {
                try {
                    OCDDocument d = OCDReader.read(f);
                    String text = d.pageCount() == 0 ? "" : String.join("", d.page(0).texts().map(OCDText::text).filter(Objects::nonNull).toList());
                    if (text.contains("root:")) return "LEAK: a local file reached the text";
                    if (text.length() > 1_000_000) return "LEAK: an entity was expanded";
                    return warnings.isEmpty() ? "silent" : "warned: " + warnings.get(0);
                } catch (Exception e) {
                    return "refused: " + e.getClass().getSimpleName();
                } catch (Error e) {                    // a StackOverflowError is not a refusal, it is a crash
                    return "crashed: " + e.getClass().getSimpleName();
                }
            }).get(60, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            return "no answer in 60 s";
        } finally { ex.shutdownNow(); }
    }

    private static byte[] onPage(byte[] zip, UnaryOperator<String> edit) throws Exception {
        return rezip(zip, (n, b) -> n.endsWith(PAGE) ? edit.apply(new String(b, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8) : b);
    }

    private interface Member { byte[] edit(String name, byte[] bytes); }

    /** The same container, each member passed through {@code m}; a null drops the member. */
    private static byte[] rezip(byte[] zip, Member m) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zi = new ZipInputStream(new java.io.ByteArrayInputStream(zip)); var zo = new ZipOutputStream(out)) {
            for (ZipEntry e; (e = zi.getNextEntry()) != null; ) {
                byte[] b = m.edit(e.getName(), zi.readAllBytes());
                if (b == null) continue;
                zo.putNextEntry(new ZipEntry(e.getName()));
                zo.write(b);
            }
        }
        return out.toByteArray();
    }

    // ── TABLES ───────────────────────────────────────────────────────────────────

    private static List<String> tables(String name, OCDDocument model, byte[] src) throws Exception {
        String key = name.replaceFirst("\\.pdf$", "");
        List<List<String>> want = Fixtures.TABLES.get(key);
        List<String> bad = new ArrayList<>();
        OCDIndex ix = OCDIndex.of(model);
        List<OCDStructNode> found = new ArrayList<>();
        collect(model.structure(), OCDStructNode.Type.TABLE, found);
        if (want == null) {                                     // every other fixture: no table drawn, none found
            if (!found.isEmpty() && model.structureById("pdf") == null && Files.exists(CORPUS.resolve(name)))   // a book of yours may draw some
                bad.add(found.size() + " table(s) found where none is drawn");
            return bad;
        }
        if (want.isEmpty()) { if (!found.isEmpty()) bad.add("copy read as a table"); return bad; }
        if (found.size() != 1) { bad.add(found.size() + " tables, expected 1"); return bad; }
        List<List<String>> got = new ArrayList<>();
        for (OCDStructNode row : found.get(0).children()) {
            List<String> cells = new ArrayList<>();
            for (OCDStructNode c : row.children()) cells.add(ix.text(c).strip());
            got.add(cells);
        }
        if (!got.equals(want)) bad.add("read " + got + ", expected " + want);
        int headed = Fixtures.HEADED.getOrDefault(key, 0);
        for (int r = 0; r < found.get(0).children().size(); r++)
            for (OCDStructNode c : found.get(0).children().get(r).children())
                if ((c.header() == OCDStructNode.HeaderKind.COLUMN) != (r < headed)) { bad.add("row " + r + ": header " + c.header() + ", " + headed + " header row(s) expected"); break; }
        if (key.equals("doc_table_grid")) {
            var row0 = found.get(0).children().get(0).children();
            if (row0.get(0).rowSpan() != 2 || row0.get(1).colSpan() != 2) bad.add("merged cells: Region rowSpan " + row0.get(0).rowSpan() + ", Sales colSpan " + row0.get(1).colSpan());
        }
        String md = new String(to(src, "md"), StandardCharsets.UTF_8);
        String line = "| " + String.join(" | ", want.get(want.size() - 1)) + " |";
        if (!md.contains(line)) bad.add("Markdown lacks the row " + line);
        if (!member(to(src, "epub-reflow"), ".xhtml").contains("<table") && !String.join("", members(to(src, "epub-reflow"), ".xhtml")).contains("<table"))
            bad.add("the reflow book draws no <table>");
        return bad;
    }

    private static void collect(OCDStructNode n, OCDStructNode.Type type, List<OCDStructNode> out) {
        if (n == null) return;
        if (n.type() == type) out.add(n);
        for (OCDStructNode c : n.children()) collect(c, type, out);
    }

    private static List<String> members(byte[] zip, String suffix) throws Exception {
        List<String> out = new ArrayList<>();
        try (var zi = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = zi.getNextEntry()) != null; )
                if (e.getName().endsWith(suffix)) out.add(new String(zi.readAllBytes(), StandardCharsets.UTF_8));
        }
        return out;
    }

    // ── CALLER ───────────────────────────────────────────────────────────────────

    private static List<String> caller(Path tmp) throws Exception {
        List<String> bad = new ArrayList<>();
        byte[] src = Files.readAllBytes(CORPUS.resolve("doc_addresses.pdf"));
        Map<String, String> meta = Map.of("title", "A Caller Title", "authors", "Ann Author; Bob Writer",
                "description", "What it is about", "publisher", "Sugarcube Press", "identifier", "urn:isbn:9780000000002",
                "language", "fr", "rights", "All rights reserved");
        for (String target : List.of("epub", "epub-reflow", "ocd")) {
            String opf = member(Conversion.convert(src, target, meta).bytes(), ".opf");
            for (String want : List.of(">A Caller Title</dc:title>", ">Ann Author</dc:creator>", ">Bob Writer</dc:creator>",
                    "<dc:description>What it is about</dc:description>", "<dc:publisher>Sugarcube Press</dc:publisher>",
                    ">urn:isbn:9780000000002</dc:identifier>", ">fr</dc:language>", "<dc:rights>All rights reserved</dc:rights>"))
                if (!opf.contains(want)) bad.add(target + ": the OPF lacks " + want);
        }
        Map<String, String> marked = new HashMap<>();                                         // what XML reserves, in every field
        for (String k : meta.keySet()) if (!k.equals("language")) marked.put(k, k + " ?a=1&b=<c>\"d\" 'e'");
        for (String target : List.of("epub", "epub-reflow", "ocd"))
            for (var e : entries(Conversion.convert(src, target, marked).bytes()).entrySet())
                if (e.getKey().matches(".*\\.(opf|ncx|xhtml|xml)"))
                    try { xml(e.getValue()); } catch (Exception x) { bad.add(target + ": " + e.getKey() + " is no XML with an & in the metadata: " + x.getMessage()); }
        try (PDDocument pdf = Loader.loadPDF(Conversion.convert(src, "pdf", meta).bytes())) {
            var info = pdf.getDocumentInformation();
            if (!"A Caller Title".equals(info.getTitle()) || !"Ann Author; Bob Writer".equals(info.getAuthor())
                    || !"What it is about".equals(info.getSubject()))
                bad.add("pdf: /Info " + info.getTitle() + " / " + info.getAuthor() + " / " + info.getSubject());
        }
        for (String[] l : new String[][] { { "en_US", "en-US" }, { " zh_Hans_CN ", "zh-Hans-CN" }, { "de-DE", "de-DE" }, { "English", "" }, { "fr_CH.UTF-8", "fr-CH" }, { "x", "" } })
            if (!new OCDMeta().language(l[0]).language().equals(l[1]) || !new OCDStructNode().lang(l[0]).lang().equals(l[1])) bad.add("the language « " + l[0] + " » is not read « " + l[1] + " »");
        if (!member(to(src, "epub"), ".opf").contains(">Fixture doc_addresses</dc:title>"))
            bad.add("with no option, the source's title is lost");

        bad.addAll(commandLines(src, tmp));

        // a protected PDF: its password opens it, the PDF that comes out needs none and says the same words
        byte[] locked;
        try (PDDocument pdf = Loader.loadPDF(src)) {
            pdf.protect(new StandardProtectionPolicy("owner", "s\u00e9same", new AccessPermission()));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            pdf.save(out);
            locked = out.toByteArray();
        }
        if (!Arrays.equals(to(PdfImporter.unlock(locked, "s\u00e9same"), "md"), to(src, "md"))) bad.add("unlock: the opened PDF reads differently");
        if (PdfImporter.unlock(src, "any") != src) bad.add("unlock: a PDF with no password was written again");
        try { PdfImporter.unlock(locked, "wrong"); bad.add("unlock: a wrong password opened it"); }
        catch (IllegalArgumentException expected) { /* said, not guessed */ }

        Path linked = tmp.resolve("addresses.ocd.epub");
        Files.write(linked, Conversion.convert(src, "ocd", Map.of("detectLinks", "true")).bytes());
        List<String> uris = OCDReader.read(linked.toFile()).page(0).links().stream().map(l -> l.uri()).sorted().toList();
        List<String> want = List.of("https://example.com/manual", "https://example.net/home", "https://www.example.org/docs",
                "mailto:info@example.org");
        if (!uris.equals(want)) bad.add("detectLinks: links " + uris + ", expected " + want);
        if (!OCDReader.read(linked.toFile()).page(0).links().stream()
                .allMatch(l -> l.rect() != null && l.rect().width() > 20)) bad.add("detectLinks: a link without its words' box");
        Path plain = tmp.resolve("plain.ocd.epub");
        Files.write(plain, to(src, "ocd"));
        if (OCDReader.read(plain.toFile()).page(0).links().size() != 1) bad.add("without detectLinks, a link was added");
        String page = member(Conversion.convert(src, "epub", Map.of("detectLinks", "true")).bytes(), "page-001.xhtml");
        for (String u : want) if (!page.contains("href=\"" + u + "\"")) bad.add("fixed EPUB: no anchor to " + u);
        OCDDocument asked = PdfImporter.convert(CORPUS.resolve("image_pictures.pdf").toFile(), new ConvertOptions());
        byte[] first = Conversion.convert(asked, "ocd", Map.<String, String>of()).bytes();
        for (String target : List.of("epub", "epub-reflow", "html")) Conversion.convert(asked, target, Map.<String, String>of());
        if (!Arrays.equals(first, Conversion.convert(asked, "ocd", Map.<String, String>of()).bytes())) bad.add("a model converted for reading is not the model it was: its pictures stayed reduced");
        bad.addAll(pictures());
        bad.addAll(sharedImages(tmp));
        bad.addAll(fax());
        bad.addAll(subsets());
        bad.addAll(styleRoles());
        return bad;
    }

    /** A mistyped option is refused, exit 2, before anything is written: a secret once went out under « --redcat ». */
    private static List<String> commandLines(byte[] src, Path tmp) throws Exception {
        List<String> bad = new ArrayList<>();
        Path in = Files.write(tmp.resolve("caller.pdf"), src), out = tmp.resolve("caller-out.pdf");
        String[][] lines = { { "sugarcube.jexter.cli.Redact", "apply", in.toString(), out.toString(), "--redcat=1:10,10,50,50" }, { "sugarcube.jexter.cli.Redact", "audit", in.toString(), "--jsn" },
                { "sugarcube.jexter.cli.Redact", "apply", in.toString(), out.toString(), "--redactMeta=yes" }, { "sugarcube.jexter.Conversion", in.toString(), out.toString(), "--titel=x" }, { "sugarcube.jexter.ui.jx.Jexter", in.toString(), out.toString(), "--threds=2" } };
        for (String[] line : lines) {
            List<String> cmd = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp", System.getProperty("java.class.path")));
            cmd.addAll(List.of(line));
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            String said = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            String typo = line[line.length - 1].replaceFirst("^--", "").replaceFirst("=.*", "");
            if (p.waitFor() != 2 || !said.contains(typo) || said.contains("\tat ")) bad.add(String.join(" ", line) + ": exit " + p.exitValue() + ", " + said);
            if (Files.deleteIfExists(out)) bad.add(String.join(" ", line) + " wrote its output");
        }
        Path face = Files.write(tmp.resolve("face.ttf"), org.apache.pdfbox.pdmodel.font.PDFont.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf").readAllBytes());
        Process font = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp", System.getProperty("java.class.path"),
                "sugarcube.jexter.Conversion", in.toString(), out.toString(), "--addFont=" + face, "--addFontChars=abc").redirectErrorStream(true).start();
        font.getInputStream().readAllBytes();
        if (font.waitFor() != 0 || !Files.exists(out)) bad.add("addFont, which only a command line may set, is refused on one");
        return bad;
    }

    /** imageMaxDpi / imageQuality: the photograph comes down to what 150 dpi needs at its size and goes JPEG, the
     *  transparent and the 1-bit pictures stay PNG, every image named exists; the OCD-EPUB and the PDF keep every
     *  pixel; at 0 / 0 the reading book ships the source's pictures, and with no option it is fitted at 200 dpi / 85. */
    private static List<String> pictures() throws Exception {
        List<String> bad = new ArrayList<>();
        byte[] src = Files.readAllBytes(CORPUS.resolve("image_pictures.pdf"));
        Map<String, String> fit = Map.of("imageMaxDpi", "150", "imageQuality", "80"), none = Map.of("imageMaxDpi", "0", "imageQuality", "0");
        for (String target : List.of("epub", "epub-reflow")) {
            if (!Arrays.equals(to(src, target), Conversion.convert(src, target, Map.of("imageMaxDpi", "200", "imageQuality", "85")).bytes()))
                bad.add(target + ": with no option, the pictures are not fitted at 200 dpi / 85");
            Map<String, byte[]> plain = images(Conversion.convert(src, target, none).bytes()), fitted = images(Conversion.convert(src, target, fit).bytes());
            long before = plain.values().stream().mapToLong(b -> b.length).sum(), after = fitted.values().stream().mapToLong(b -> b.length).sum();
            if (after * 2 > before) bad.add(target + ": pictures " + before + " → " + after + " bytes, expected half at most");
            int jpeg = 0, png = 0;
            for (var e : fitted.entrySet()) {
                BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(e.getValue()));
                if (img == null) { bad.add(target + ": " + e.getKey() + " unreadable"); continue; }
                if (e.getKey().endsWith(".jpg")) jpeg++; else png++;
                // the fixed book ships the source's pictures (the photograph is 60 mm wide); the reflow one DRAWS
                // the page's three as one figure, never wider than the page
                double mm = target.equals("epub") && e.getKey().endsWith(".jpg") ? 60 : 210;
                if (img.getWidth() > mm / 25.4 * 150 + 2) bad.add(target + ": " + e.getKey() + " kept " + img.getWidth() + " px for " + mm + " mm at 150 dpi");
            }
            if (target.equals("epub") && (jpeg != 1 || png < 2)) bad.add(target + ": " + jpeg + " JPEG and " + png + " PNG, expected the photograph alone as JPEG");
            String text = members(Conversion.convert(src, target, fit).bytes());
            for (String name : fitted.keySet())
                if (!text.contains(name.substring(name.lastIndexOf('/') + 1))) bad.add(target + ": no page names " + name);
            if (text.contains(".png\"") && fitted.keySet().stream().noneMatch(n -> n.endsWith(".png"))) bad.add(target + ": a stale .png reference");
        }
        Map<String, byte[]> a = images(Conversion.convert(src, "ocd", fit).bytes()), b = images(to(src, "ocd"));
        if (!a.keySet().equals(b.keySet()) || a.keySet().stream().anyMatch(k -> !java.util.Arrays.equals(a.get(k), b.get(k))))
            bad.add("ocd: the picture settings reached the model's container");
        return bad;
    }

    /** A page of letters scanned in black and white goes back in the coding it came in, fax G4, bit for bit; a dither,
     *  which G4 swells past its own size, in Flate. One bit a pixel in the model for both. */
    private static List<String> fax() throws Exception {
        List<String> bad = new ArrayList<>();
        BufferedImage letters = new BufferedImage(1203, 900, BufferedImage.TYPE_BYTE_BINARY), dither = new BufferedImage(1203, 900, BufferedImage.TYPE_BYTE_BINARY);
        var g = letters.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, 1203, 900);
        g.setColor(java.awt.Color.BLACK);
        for (int y = 40; y < 880; y += 40) for (int x = 60; x < 1140; x += 24) g.fillOval(x, y, 9 + x * y % 11, 22);
        g.dispose();
        for (int y = 0; y < 900; y++) for (int x = 0; x < 1203; x++) if ((x * 7 + y * 3) % 5 < 2) dither.setRGB(x, y, 0xFFFFFFFF);
        for (BufferedImage scan : List.of(letters, dither)) {
            String name = scan == letters ? "fax: the letters" : "fax: the dither";
            ByteArrayOutputStream src = new ByteArrayOutputStream();
            try (PDDocument d = new PDDocument()) {
                var page = new org.apache.pdfbox.pdmodel.PDPage();
                d.addPage(page);
                try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(d, page)) {
                    cs.drawImage(org.apache.pdfbox.pdmodel.graphics.image.CCITTFactory.createFromImage(d, scan), 0, 0, 600, 450);
                }
                d.save(src);
            }
            OCDDocument model = PdfImporter.convert(src.toByteArray(), new ConvertOptions());
            for (byte[] stored : model.images().values())
                if (ImageIO.read(new java.io.ByteArrayInputStream(stored)).getColorModel().getPixelSize() != 1) bad.add(name + " are not one bit a pixel in the model");
            try (PDDocument out = Loader.loadPDF(Conversion.convert(model, "pdf", new ConvertOptions()).bytes())) {
                var res = out.getPage(0).getResources();
                int seen = 0;
                for (var n : res.getXObjectNames()) {
                    if (!(res.getXObject(n) instanceof org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject x)) continue;
                    seen++;
                    String filter = x.getCOSObject().getNameAsString(org.apache.pdfbox.cos.COSName.FILTER), want = scan == letters ? "CCITTFaxDecode" : "FlateDecode";
                    if (!want.equals(filter)) bad.add(name + " written in " + filter + ", expected " + want);
                    BufferedImage back = x.getImage();
                    int off = 0;
                    for (int y = 0; y < 900; y++) for (int c = 0; c < 1203; c++) if ((back.getRGB(c, y) ^ scan.getRGB(c, y)) << 8 != 0) off++;
                    if (off > 0) bad.add(name + ": " + off + " pixels are not the source's");
                }
                if (seen != 1) bad.add(name + ": " + seen + " pictures in the PDF, expected 1");
            }
        }
        return bad;
    }

    /** One picture, one resource: a logo drawn four times, through two XObjects holding the same pixels, is stored
     *  once beside the other pictures — in the model, read back from its container, and in the fixed EPUB. A picture
     *  of 256 colours or fewer is stored one byte a pixel (paletted), the same pixels; under imageQuality the
     *  four-colour graphic stays PNG, and the photograph reduced to 200 colours goes JPEG like the gradient. */
    private static List<String> sharedImages(Path tmp) throws Exception {
        List<String> bad = new ArrayList<>();
        byte[] src = Files.readAllBytes(CORPUS.resolve("image_shared.pdf"));
        Path ocd = tmp.resolve("image_shared.ocd.epub");
        Files.write(ocd, to(src, "ocd"));
        OCDDocument model = OCDReader.read(ocd.toFile());
        Set<String> painted = new java.util.TreeSet<>();
        for (int p = 0; p < model.pageCount(); p++)
            model.page(p).nodes().filter(n -> n instanceof OCDImage).forEach(n -> painted.add(((OCDImage) n).resourceRef()));
        if (model.images().size() != 3 || painted.size() != 3) bad.add("image_shared: " + model.images().size() + " resources, " + painted.size() + " painted, expected 3 and 3");
        int fixed = images(to(src, "epub")).size();
        if (fixed != 3) bad.add("image_shared: the fixed EPUB ships " + fixed + " pictures, expected 3");
        for (var e : model.images().entrySet()) {
            BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(e.getValue()));
            boolean few = img.getWidth() == 120 && img.getHeight() == 60 && (img.getRGB(0, 0) & 0xFFFFFF) == 0x1F4E79 || img.getWidth() == 600;
            if (few && !(img.getColorModel() instanceof java.awt.image.IndexColorModel)) bad.add("image_shared: " + e.getKey() + " of few colours is not paletted");
        }
        Map<String, byte[]> fitted = images(Conversion.convert(src, "epub", Map.of("imageQuality", "80")).bytes());
        for (var e : fitted.entrySet()) {
            int w = dims(e.getValue())[0];
            BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(e.getValue()));
            boolean graphic = w == 120 && img.getColorModel() instanceof java.awt.image.IndexColorModel;
            if (w == 600 && !e.getKey().endsWith(".jpg")) bad.add("image_shared: under imageQuality the photograph reduced to 200 colours stays " + e.getKey());
            if (w == 120 && e.getKey().endsWith(".png") != graphic) bad.add("image_shared: under imageQuality " + e.getKey() + " is " + (graphic ? "a graphic gone JPEG" : "a gradient kept lossless"));
        }
        return bad;
    }

    /** One font for one face: Liberation Sans embedded as three subsets (two pages and the header's) is one font
     *  to the model; the same face embedded whole with a character naming ANOTHER glyph stays apart. Each run
     *  paints the glyph it painted (PIXELS, per document), and reads what its source said. */
    private static List<String> subsets() throws Exception {
        List<String> bad = new ArrayList<>();
        OCDDocument doc = PdfImporter.convert(CORPUS.resolve("font_subsets.pdf").toFile());
        List<String> ids = new ArrayList<>(doc.fonts().keySet());
        if (ids.size() != 2) bad.add("font_subsets: fonts " + ids + ", expected the subsets as one and the odd font apart");
        Set<String> used = new java.util.TreeSet<>();
        for (OCDPage p : doc.pages()) p.texts().forEach(t -> used.add(t.fontId()));
        if (!used.equals(new java.util.TreeSet<>(ids))) bad.add("font_subsets: runs paint with " + used + ", the document holds " + ids);
        String page3 = doc.page(2).texts().map(OCDText::text).collect(java.util.stream.Collectors.joining(" "));
        if (!page3.contains("reqd")) bad.add("font_subsets: the odd font's text reads « " + page3 + " », not what its ToUnicode says");
        return bad;
    }

    private static int[] dims(byte[] img) { return sugarcube.jexter.core.JxRaster.dims(img); }

    /** styleRoles and the styles target: the present verdict sent back as rules rebuilds the same headings (a
     *  heuristic book, a bookmarked one); a rule decides over the heuristic and the bookmarks (a level changed, a
     *  heading made body text, a style left out of the reading text but kept on the page); a style no rule names is
     *  body text, `*=auto` hands it back to the heuristic; a rule that does not parse says why. */
    private static List<String> styleRoles() throws Exception {
        List<String> bad = new ArrayList<>();
        for (String name : List.of("doc_chapters", "doc_chapters_outline")) {
            byte[] src = Files.readAllBytes(CORPUS.resolve(name + ".pdf"));
            var styles = sugarcube.jexter.core.JxJson.asObj(sugarcube.jexter.core.JxJson.parse(
                    new String(to(src, "styles"), StandardCharsets.UTF_8)));
            String rules = (String) styles.get("rules");
            List<String> plain = headings(to(src, "md"));
            if (plain.size() < 4) bad.add(name + ": only " + plain.size() + " headings to check against");
            if (!headings(Conversion.convert(src, "md", Map.of("styleRoles", rules)).bytes()).equals(plain))
                bad.add(name + ": the styles target's rules « " + rules + " » do not rebuild its headings");
            if (!headings(Conversion.convert(src, "md", Map.of("styleRoles", "*=auto")).bytes()).equals(plain)
                    && name.equals("doc_chapters")) bad.add(name + ": *=auto is not the heuristic");
        }
        // a document with a title: the title alone at level 1, its chapters under it (both at 1 read as five documents)
        List<String> titled = headings(to(Files.readAllBytes(CORPUS.resolve("doc_chapters.pdf")), "md"));
        if (titled.isEmpty() || !titled.get(0).startsWith("# ") || titled.stream().skip(1).anyMatch(x -> x.startsWith("# "))
                || titled.stream().noneMatch(x -> x.startsWith("## 1 The first part")))
            bad.add("the title is not alone above its chapters: " + titled);
        byte[] src = Files.readAllBytes(CORPUS.resolve("doc_chapters_outline.pdf"));
        List<String> h = headings(Conversion.convert(src, "md", Map.of("styleRoles", "24pt=h1; 16pt=h1; 14pt=p")).bytes());
        if (h.stream().noneMatch(x -> x.startsWith("# 1 The first part")) || h.stream().anyMatch(x -> x.contains("1.1 Where the river")))
            bad.add("a rule did not win over the bookmarks: " + h);
        String md = new String(Conversion.convert(src, "md", Map.of("styleRoles", "16pt=h1; 14pt=skip")).bytes(), StandardCharsets.UTF_8);
        if (md.contains("Where the river begins")) bad.add("a skipped style is still in the reading text");
        if (!new String(Conversion.convert(src, "md", Map.of("styleRoles", "16pt=h1")).bytes(), StandardCharsets.UTF_8).contains("Where the river begins"))
            bad.add("an unnamed style is not body text");
        if (!members(Conversion.convert(src, "epub", Map.of("styleRoles", "14pt=skip")).bytes()).contains("Where the river begins"))
            bad.add("a skipped style left the page");
        for (String wrong : List.of("12pt boldd=h2", "14pt=h7", "nothing here"))
            try { Conversion.convert(src, "md", Map.of("styleRoles", wrong)); bad.add("« " + wrong + " » was accepted"); }
            catch (IllegalArgumentException e) { if (!e.getMessage().startsWith("styleRoles:")) bad.add("« " + wrong + " »: " + e.getMessage()); }
        return bad;
    }

    /** The heading lines of a Markdown. */
    private static List<String> headings(byte[] md) {
        return new String(md, StandardCharsets.UTF_8).lines().filter(l -> l.startsWith("#")).toList();
    }

    /** The image members of a zip, by name. */
    private static Map<String, byte[]> images(byte[] zip) throws Exception {
        Map<String, byte[]> out = new java.util.TreeMap<>();
        try (var zi = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = zi.getNextEntry()) != null; )
                if (e.getName().matches("(?i).*\\.(png|jpe?g)$") && !e.getName().contains("cover")) out.put(e.getName(), zi.readAllBytes());
        }
        return out;
    }

    /** Every text member of a zip, joined. */
    private static String members(byte[] zip) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (var zi = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = zi.getNextEntry()) != null; )
                if (e.getName().matches(".*\\.(xhtml|html|svg|opf|css)$")) sb.append(new String(zi.readAllBytes(), StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private static String member(byte[] zip, String suffix) throws Exception {
        try (var zi = new ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = zi.getNextEntry()) != null; )
                if (e.getName().endsWith(suffix)) return new String(zi.readAllBytes(), StandardCharsets.UTF_8);
        }
        return "";
    }

    private static String once(String s, String old, String now) {
        int i = s.indexOf(old);
        return i < 0 ? s : s.substring(0, i) + now + s.substring(i + old.length());
    }

    private static String last(String s, String old, String now) {
        int i = s.lastIndexOf(old);
        return i < 0 ? s : s.substring(0, i) + now + s.substring(i + old.length());
    }

    // ── helpers ──────────────────────────────────────────────────────────────────

    /** Engine logs stay quiet; the reader's warnings are collected, since a warning is a verdict here. */
    private static void captureWarnings() {
        Logger root = LogManager.getLogManager().getLogger("");
        root.setLevel(Level.OFF);
        for (Handler h : root.getHandlers()) root.removeHandler(h);
        READER.setLevel(Level.WARNING);
        READER.addHandler(new Handler() {
            @Override public void publish(LogRecord r) { if (r.getLevel().intValue() >= Level.WARNING.intValue()) warnings.add(r.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
    }

    private static double delta(JxTransform a, JxTransform b) {
        return Math.max(Math.max(Math.abs(a.a() - b.a()), Math.abs(a.b() - b.b())),
               Math.max(Math.max(Math.abs(a.c() - b.c()), Math.abs(a.d() - b.d())),
                        Math.max(Math.abs(a.tx() - b.tx()), Math.abs(a.ty() - b.ty()))));
    }

    private static String nz(String s) { return s == null || s.isEmpty() ? null : s; }

    private static Map<String, OCDNode> byId(OCDPage p) {
        Map<String, OCDNode> m = new LinkedHashMap<>();
        p.nodes().filter(n -> n.id() != null && !n.id().isEmpty()).forEach(n -> m.put(n.id(), n));
        return m;
    }
}
