/*
 * PdfSweep — the engine measured over a library of real PDFs, with nobody watching and no model: what crashes, what
 * hangs, the text lost, the pixels that differ, what the structure became. One CSV line a document, then a report short
 * enough for an agent to start from, compared with the build last accepted.
 *
 *   node nimbus-jexter.cjs --run=sweep [--n=300] [--new=<wave>] [--from=<library>] [--accept] [--fresh] [--base=<commit>]
 *
 *
 * THE LIBRARY is a folder of PDFs in sub-folders. Without --from: JEXTER_LIBRARY, else the first drive holding
 * PDF-library/_index.csv — an external disk changes its letter, not its content. --n documents are drawn from it, the same
 * ones every time: one sub-folder after the other, so no producer fills the sample.
 *
 * NEW ONES: --new=1 draws the next --n documents after the base's, --new=2 those after, and so on: never seen, and the same
 * again once the fix is written. Measure the wave BEFORE the fix, then the wave and the base after it (--base=<commit> names the run
 * before). --keep-in-base=<id>,… adds documents that showed a defect to the base for good.
 *
 * TWO LOTS, by the hash of the document's path: « tune » is what a fix may be worked on; « held » (a third) is told as
 * totals only, never by document. A rule that helps the first and harms the second was learnt on its documents.
 *
 * PRIVACY: the documents are other people's. The report names each by an id (8 hex digits); paths stay in the CSV, in
 * the lab's folder on this machine (JEXTER_LAB, else ~/.jexter/lab), never in the report, a commit or a repository.
 *
 * A document is read in a child JVM, killed after --limit seconds (120) and started again: a parser looping on the CPU,
 * or out of memory, costs its own line and nothing else. RESUMABLE: a document already measured for this commit is
 * skipped, so a cut run is continued by running it again; --fresh starts over. A tree with uncommitted changes always does.
 *
 * MEASURED, on up to --pages pages (3) spread through the document for the pixels, on all of it for the text:
 *   lost, added   % of the letters PDFBox reads that the read-out lacks, or has beside
 *   model         % of pixels where the model's render differs from PDFBox's (72 dpi, > 64 on a channel)
 *   pdf           the same for the PDF written from the model
 *   blind         % where the model differs from poppler MORE than PDFBox does: ours alone. Empty without pdftoppm;
 *                 near 0, a high « model » is PDFBox's own fault: not listed, and a rise of it alone is not « worse »
 *   shared        % where PDFBox itself differs from poppler: a defect we may share, which no PDFBox gate sees
 *   trip          the OCD container written and read back: the worst page's % of pixels (> 8 on a channel: it is our own render
 *                 twice), 100 when a page reads other words
 *   drift         members that differ when what was read is written again: write(read(x)) = x says 0
 *   cut           % of our words that neither PDFBox nor poppler reads on that page: two glued, or one cut
 *                 (two readers that disagree with each other say little: --explain tells how much they do)
 *   mixed         % of the pairs of words that follow each other in one of our paragraphs, and in neither of the two: lines of two
 *                 columns read as one, a line in the wrong place. Both empty without pdftotext, and where letters are few
 *   split         % of the paragraphs, headings and items a tagged PDF names that we cut (on one page), its tags hidden from us
 *   joined        % of them that we run into the one before
 *   hmiss         % of its headings that are none of ours. Tags are their author's word and not always right: a figure to compare between two
 *                 engines, and to read where it is high. Empty without a good tag tree, or when it names none
 *   hfalse        % of our headings that stand in one of its tables, figures or contents. Not of those it calls paragraphs: most of them
 *                 are headings nobody tagged
 *   marks         % of the bookmarks whose title stands on their page and is no heading of ours, the bookmarks hidden from us
 *   web           the container's page in a real browser against the model's render: what a viewer shows and our own reader
 *                 cannot see. Both drawn at 144 dpi and halved, so that two rasterizers' edges agree
 *   fixed         the same for the fixed-layout EPUB. Both empty without a Chromium (JEXTER_BROWSER, else Chrome or Edge where
 *                 they install themselves), or when the document has used two thirds of its time
 *   size          the container, in % of the PDF
 *   heads, rows, items, figures, words   what the Markdown says: a move here is to be read, not a fault by itself
 *
 * --explain=<id>[,<id>] says WHERE a document of the « tune » lot fails, in facts that quote nothing: each worst page, the
 * code points lost and added with their counts, its fonts, what its stream uses, the boxes that differ and the nodes there.
 * It opens on the container: what each kind of member weighs, and what a second writing says otherwise; --container stops there.
 * --structure tells of the paragraphs and the headings alone: each fault by its geometry. Without --explain, a run measures nothing else
 * (minutes, filed apart) and leaves samples of the « tune » lot's faults in target/sweep-structure-<kind>.txt.
 * --keep=<folder> keeps the browser's pages and the model's there as pictures, for who may look at the document.
 * --profile instead says where its TIME goes: each step's seconds, and the methods found at work, ours and the innermost.
 * A step over --limit seconds is stopped at its next checkpoint. Without --explain it takes --n documents of the « tune » lot one after the other in
 * one warm JVM, and adds them up: where an hour of conversions goes, and the documents that take most of it.
 *
 * --accept makes this run the base of the next ones. Exit 3: a document got worse than the base, in either lot. Time is
 * told and never judged: documents are read side by side.
 */
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import sugarcube.jexter.Conversion;
import sugarcube.jexter.core.ConvertOptions;
import sugarcube.jexter.core.JxBuild;
import sugarcube.jexter.ocd.analysis.Analysis;
import sugarcube.jexter.ocd.analysis.FontProfile;
import sugarcube.jexter.ocd.analysis.Segmenter;
import sugarcube.jexter.ocd.model.OCDDocument;
import sugarcube.jexter.ocd.model.OCDIndex;
import sugarcube.jexter.ocd.model.OCDOutline;
import sugarcube.jexter.ocd.model.OCDParagraph;
import sugarcube.jexter.ocd.model.OCDStructNode;
import sugarcube.jexter.ocd.model.OCDStructNode.Type;
import sugarcube.jexter.ocd.model.OCDText;
import sugarcube.jexter.ocd.render.OCDRenderer;
import sugarcube.jexter.pdfimport.PdfImporter;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;

public class PdfSweep {

    static final List<String> COLUMNS = List.of("id", "lot", "group", "status", "pages", "seconds", "lost", "added", "model", "pdf", "blind", "shared",
            "trip", "drift", "cut", "mixed", "split", "joined", "hmiss", "hfalse", "marks", "web", "fixed", "size", "heads", "rows", "items", "figures", "words", "error", "path");
    static final List<String> SCORES = List.of("lost", "added", "model", "pdf", "blind", "trip", "drift", "cut", "mixed", "split", "joined", "hmiss", "hfalse", "marks", "web", "fixed");
    /** How much worse than the base is worse: below, it is anti-aliasing. In points of %. */
    static final double WORSE = 0.2;

    static final Map<String, String> ARGS = new HashMap<>();
    static String arg(String key, String otherwise) { return ARGS.getOrDefault(key, otherwise); }
    static int number(String key, int otherwise) { return Integer.parseInt(arg(key, String.valueOf(otherwise))); }

    public static void main(String[] args) throws Exception {
        System.setOut(new PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8));
        for (String a : args) {
            if (!a.matches("--(n|new|keep-in-base|explain|keep|container|structure|profile|from|accept|fresh|base|limit|pages|most|threads|lab|worker)(=.*)?")) { System.err.println("unknown: " + a); System.exit(2); }
            int eq = a.indexOf('=');
            ARGS.put(eq < 0 ? a.substring(2) : a.substring(2, eq), eq < 0 ? "" : a.substring(eq + 1));
        }
        if (ARGS.containsKey("worker")) { worker(); return; }

        Path library = library(), lab = Path.of(arg("lab", Objects.requireNonNullElse(System.getenv("JEXTER_LAB"), System.getProperty("user.home") + "/.jexter/lab")));
        Files.createDirectories(lab.resolve("runs"));
        String build = JxBuild.current().commit().isEmpty() ? "dev" : JxBuild.current().commit();
        boolean unsure = build.equals("dev") || build.endsWith("-dirty");
        String only = ARGS.containsKey("structure") ? "-structure" : "";      // a run of its own: minutes, and never the base of a whole one
        Path csv = lab.resolve("runs").resolve(build + only + ".csv");
        if (ARGS.containsKey("explain")) {
            Map<String, String> paths = new HashMap<>();
            for (Path p : sample(library, Integer.MAX_VALUE)) paths.put(id(library, p), rel(library, p));
            for (String id : arg("explain", "").split(",")) {
                if (!paths.containsKey(id)) System.out.println(id + ": no such document");
                else if (lot(id).equals("held")) System.out.println(id + ": held out, never looked at");
                else explain(id, library.resolve(paths.get(id)).toFile());
            }
            System.exit(0);                                                    // the browser's threads would hold the JVM
        }
        if (ARGS.containsKey("fresh") || unsure) Files.deleteIfExists(csv);

        Path kept = lab.resolve("kept.txt");                                   // ids only
        Set<String> more = new TreeSet<>(Files.exists(kept) ? Files.readAllLines(kept) : List.of());
        if (ARGS.containsKey("keep-in-base")) {
            more.addAll(List.of(arg("keep-in-base", "").split(",")));
            Files.write(kept, more);
            System.out.println("kept in the base: " + more.size());
            return;
        }
        int n = number("n", 300), wave = number("new", 0);
        if (ARGS.containsKey("profile")) { profiles(library, sample(library, n)); System.exit(0); }
        List<Path> sample = sample(library, wave > 0 ? n * (wave + 1) : more.isEmpty() ? n : Integer.MAX_VALUE);
        if (wave > 0) sample = sample.subList(Math.min(n * wave, sample.size()), sample.size());
        else if (sample.size() > n) { List<Path> rest = sample.subList(n, sample.size()); sample = new ArrayList<>(sample.subList(0, n)); for (Path p : rest) if (more.contains(id(library, p))) sample.add(p); }
        Map<String, Map<String, String>> done = read(csv);
        List<Path> drawn = sample;
        List<Path> todo = drawn.stream().filter(p -> !done.containsKey(id(library, p))).toList();
        System.out.printf("engine %s · %d documents of the library, %d already measured%n", build, sample.size(), sample.size() - todo.size());
        if (!todo.isEmpty()) measure(library, todo, csv);

        Set<String> ids = new HashSet<>();
        for (Path p : sample) ids.add(id(library, p));
        Map<String, Map<String, String>> now = read(csv);
        now.keySet().retainAll(ids);
        Path mark = lab.resolve("base.txt");
        String base = arg("base", Files.exists(mark) ? Files.readString(mark).strip() : "");
        Path before = lab.resolve("runs").resolve(base + only + ".csv");
        if (!base.isEmpty() && !Files.exists(before)) { System.err.println("no run of the base " + base); System.exit(2); }
        Report r = report(build, now, base.isEmpty() || base.equals(build) ? Map.of() : read(before), base);
        Files.writeString(lab.resolve("report.md"), r.text());
        System.out.println(r.text());
        if (ARGS.containsKey("accept") && only.isEmpty()) {
            if (unsure) { System.err.println("only a committed build can be the base"); System.exit(2); }
            Files.writeString(mark, build);
            System.out.println("base: " + build);
        } else if (r.worse() > 0) System.exit(3);
    }

    // ── the documents ──

    static Path library() {
        String said = arg("from", System.getenv("JEXTER_LIBRARY"));
        if (said != null) { if (Files.isDirectory(Path.of(said))) return Path.of(said).toAbsolutePath().normalize(); System.err.println("no such folder: --from"); System.exit(2); }
        for (File root : File.listRoots()) {
            Path p = root.toPath().resolve("PDF-library");
            if (Files.isRegularFile(p.resolve("_index.csv"))) return p;
        }
        System.err.println("the library is on none of the drives (" + Arrays.toString(File.listRoots()) + "): its disk is not plugged in? --from=<folder> names it");
        System.exit(2);
        return null;
    }

    static String rel(Path root, Path p) { return root.relativize(p).toString().replace('\\', '/'); }
    static String id(Path root, Path p) { return hash(rel(root, p)).substring(0, 8); }
    static String lot(String id) { return Integer.parseInt(id.substring(0, 4), 16) % 3 == 0 ? "held" : "tune"; }
    static String group(Path root, Path p) { Path r = root.relativize(p); return r.getNameCount() < 2 ? "-" : r.getName(0).toString(); }
    static String hash(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** {@code n} documents, one sub-folder after the other, each sub-folder's in the order of their hash: the same every time,
     *  and a longer sample holds the shorter one. */
    static List<Path> sample(Path root, int n) throws IOException {
        Map<String, Deque<Path>> groups = new TreeMap<>();
        try (Stream<Path> s = Files.walk(root)) {
            s.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".pdf") && Files.isRegularFile(p))
             .sorted(Comparator.comparing(p -> hash(rel(root, p)))).forEach(p -> groups.computeIfAbsent(group(root, p), k -> new ArrayDeque<>()).add(p));
        }
        List<Path> out = new ArrayList<>();
        while (out.size() < n && groups.values().stream().anyMatch(g -> !g.isEmpty()))
            for (var g : groups.values()) if (!g.isEmpty() && out.size() < n) out.add(g.poll());
        return out;
    }

    // ── the run: children that measure, one document at a time each ──

    static void measure(Path root, List<Path> todo, Path csv) throws Exception {
        int threads = number("threads", Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 2))), limit = number("limit", 120);
        Queue<Path> queue = new ConcurrentLinkedQueue<>(todo);
        boolean head = !Files.exists(csv);
        long t0 = System.nanoTime();
        int[] count = {0};
        Map<String, StringBuilder> faults = new TreeMap<>();                    // by kind: some of each document's, as many as are read at once
        try (BufferedWriter out = Files.newBufferedWriter(csv, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
             ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            if (head) { out.write(String.join(",", COLUMNS)); out.newLine(); }
            List<Future<?>> all = new ArrayList<>();
            for (int i = 0; i < threads; i++) all.add(pool.submit(() -> {
                Child child = null;
                try {
                    for (Path p; (p = queue.poll()) != null; ) {
                        if (child == null) child = new Child();
                        long at = System.nanoTime();
                        String said = child.ask(p.toString(), limit * 3 / 2);   // its measures have their own time
                        Map<String, String> v = new HashMap<>();
                        if (said == null) {                                     // silent: hung, or gone
                            v.put("status", child.process.isAlive() ? "timeout" : "died");
                            child.close();
                            child = null;
                        } else for (String kv : said.split("\t")) { int eq = kv.indexOf('='); v.put(kv.substring(0, eq), kv.substring(eq + 1)); }
                        String id = id(root, p);
                        v.putAll(Map.of("id", id, "lot", lot(id), "group", group(root, p), "path", rel(root, p)));
                        v.putIfAbsent("seconds", String.format(Locale.ROOT, "%.1f", (System.nanoTime() - at) / 1e9));
                        String told = v.remove("told");
                        synchronized (count) {
                            if (told != null && lot(id).equals("tune")) {
                                Map<String, List<String>> kinds = new HashMap<>();
                                for (String l : told.split("\u001e")) kinds.computeIfAbsent(l.split("[ :]")[0], k -> new ArrayList<>()).add(l);
                                for (var k : kinds.entrySet()) {
                                    var b = faults.computeIfAbsent(k.getKey(), x -> new StringBuilder());
                                    List<String> l = k.getValue();
                                    for (int i2 = 0, step = Math.max(1, l.size() / 4); i2 < l.size() && i2 < 4 * step && b.length() < 23000; i2 += step) b.append(id).append(' ').append(l.get(i2)).append('\n');
                                }
                            }
                            StringJoiner line = new StringJoiner(",");
                            for (String c : COLUMNS) line.add(quote(v.getOrDefault(c, "")));
                            out.write(line.toString()); out.newLine(); out.flush();
                            if (++count[0] % 25 == 0) System.out.printf("  %d / %d  (%.0f min)%n", count[0], todo.size(), (System.nanoTime() - t0) / 60e9);
                        }
                    }
                } finally { if (child != null) child.close(); }
                return null;
            }));
            for (Future<?> f : all) f.get();
        }
        for (var f : faults.entrySet()) Files.writeString(Files.createDirectories(Path.of("target")).resolve("sweep-structure-" + f.getKey() + ".txt"), f.getValue());
        System.out.printf("  %d documents in %.1f min%n", todo.size(), (System.nanoTime() - t0) / 60e9);
    }

    /** One child JVM: a path in, a line of figures out. */
    static final class Child implements AutoCloseable {
        static final String SOURCE = ".claude/skills/sugarcube-jexter/scripts/PdfSweep.java";   // from the project's root, where the deck runs it
        final Process process;
        final BufferedWriter to;
        final BlockingQueue<Optional<String>> answers = new LinkedBlockingQueue<>();

        Child() throws IOException {
            List<String> c = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx2g", "-Djava.awt.headless=true",
                    "-cp", System.getProperty("java.class.path"), SOURCE, ARGS.containsKey("structure") ? "--structure" : "--fresh", "--worker",
                    "--pages=" + number("pages", 3), "--most=" + number("most", 150), "--limit=" + number("limit", 120)));
            process = new ProcessBuilder(c).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            to = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
            Thread t = new Thread(() -> {
                try (var in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    for (String l; (l = in.readLine()) != null; ) if (l.startsWith("@@")) answers.add(Optional.of(l.substring(2)));
                } catch (IOException ignored) {}
                answers.add(Optional.empty());
            });
            t.setDaemon(true);
            t.start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> end(process)));
        }
        String ask(String path, int seconds) throws Exception {
            try { to.write(path); to.newLine(); to.flush(); } catch (IOException e) { return null; }
            Optional<String> a = answers.poll(seconds, TimeUnit.SECONDS);
            if (a != null && a.isEmpty()) process.waitFor(5, TimeUnit.SECONDS);
            return a == null ? null : a.orElse(null);
        }
        @Override public void close() { end(process); }
    }

    /** A process and those it started: a browser outlives the child that opened it. */
    static void end(Process p) {
        List<ProcessHandle> all = p.descendants().toList();
        p.destroyForcibly();
        all.forEach(ProcessHandle::destroyForcibly);
    }

    // ── the child ──

    static void worker() throws IOException {
        java.util.logging.LogManager.getLogManager().reset();                  // PDFBox's complaints about a file are its business
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        System.setOut(System.err);                                             // whatever the engine says: never an answer
        var in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        for (String l; (l = in.readLine()) != null; ) {
            StringJoiner s = new StringJoiner("\t");
            one(new File(l)).forEach((k, v) -> s.add(k + "=" + v.replaceAll("[\\t\\r\\n]+", " ")));
            out.println("@@" + s);
        }
    }

    static Map<String, String> one(File pdf) {
        Map<String, String> v = new TreeMap<>();
        String step = "open";
        long t0 = System.nanoTime(), start = t0;
        Path book = null;
        try (PDDocument src = Loader.loadPDF(pdf)) {
            book = Files.createTempFile("sweep", ".epub");
            int n = src.getNumberOfPages();
            v.put("pages", String.valueOf(n));
            if (n > number("most", 150)) { v.put("status", "skipped"); return v; }
            if (ARGS.containsKey("structure")) {
                step = "structure";
                var told = new java.io.ByteArrayOutputStream();
                structure(pdf, v, new PrintStream(told, true, StandardCharsets.UTF_8));
                if (told.size() > 0) v.put("told", told.toString(StandardCharsets.UTF_8).strip().replaceAll("\\R", "\u001e"));
                v.put("status", "ok");
                v.put("seconds", String.format(Locale.ROOT, "%.1f", (System.nanoTime() - start) / 1e9));
                return v;
            }
            step = "import";
            t0 = System.nanoTime();
            OCDDocument doc = PdfImporter.convert(pdf, new ConvertOptions());
            v.put("seconds", String.format(Locale.ROOT, "%.1f", (System.nanoTime() - t0) / 1e9));

            step = "markdown";
            String md = new String(Conversion.convert(doc, "md", Map.<String, String>of()).bytes(), StandardCharsets.UTF_8);
            v.put("heads", count(md, "(?m)^#{1,6} "));
            v.put("rows", count(md, "(?m)^\\|"));
            v.put("items", count(md, "(?m)^\\s*([-*+]|\\d+[.)]) "));
            v.put("figures", count(md, "<!-- image -->"));
            v.put("words", count(md, "\\p{L}{2,}"));
            step = "ocd";
            trip(doc, pdf, v);
            step = "epub";
            Files.write(book, Conversion.convert(doc, "epub", Map.<String, String>of()).bytes());   // on disk: what follows needs the memory
            step = "pdf";
            byte[] written = Conversion.convert(doc, "pdf", Map.<String, String>of()).bytes();
            boolean late = System.nanoTime() - start > number("limit", 120) * 1_000_000_000L;
            v.put("status", late ? "timeout" : "ok");                          // the engine did its work: what follows only measures it
            StringBuilder mine = new StringBuilder();
            for (int i = 0; i < doc.pageCount(); i++) mine.append(words(doc, i));
            try { letters(new OnPage(true).getText(src), new OnPage(false).getText(src), mine.toString(), v); } catch (OutOfMemoryError e) { v.put("error", "reference text: OutOfMemoryError"); }
            step = "segments";
            try { segments(pdf, src, doc, v, null); } catch (Exception | OutOfMemoryError e) { v.merge("error", "segments: " + e.getClass().getSimpleName(), (x, y) -> x + "; " + y); }
            step = "structure";
            try { structure(pdf, v, null); } catch (Exception | OutOfMemoryError e) { v.merge("error", "structure: " + e.getClass().getSimpleName(), (x, y) -> x + "; " + y); }
            step = "pixels";
            try { pixels(pdf, src, doc, written, v); } catch (OutOfMemoryError e) { v.merge("error", "pixels: OutOfMemoryError", (x, y) -> x + "; " + y); }   // four renderers side by side: not the engine's
            step = "browser";
            if (System.nanoTime() - start < number("limit", 120) * 2e9 / 3) try { browser(doc, Files.readAllBytes(book), v, null); } catch (Exception | OutOfMemoryError e) {
                Browser.leave();                                               // the next document gets another
                v.merge("error", "browser: " + e.getClass().getSimpleName(), (x, y) -> x + "; " + y);
            }
        } catch (InvalidPasswordException e) {
            v.put("status", "locked");
        } catch (Throwable e) {
            v.put("status", step.equals("open") ? "unreadable" : "error");      // PDFBox cannot open it: not ours to fix
            v.put("error", step + ": " + e.getClass().getSimpleName() + where(e));  // never the message: it may quote the document
        } finally { if (book != null) try { Files.deleteIfExists(book); } catch (IOException ignored) {} }
        return v;
    }

    /** The two books a browser shows, page by page against the model's render; with {@code said}, each page's figure and where. */
    static void browser(OCDDocument doc, byte[] book, Map<String, String> v, PrintStream said) throws Exception {
        Browser b = Browser.get();
        if (b == null) return;
        int n = doc.pageCount(), k = Math.min(n, number("pages", 3));
        for (String kind : List.of("web", "fixed")) {
            Map<String, byte[]> members = new HashMap<>();
            try (var in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(kind.equals("web") ? Conversion.convert(doc, "ocd", Map.<String, String>of()).bytes() : book))) {
                for (java.util.zip.ZipEntry e; (e = in.getNextEntry()) != null; ) members.put(e.getName(), in.readAllBytes());
            }
            double worst = 0;
            for (int j = 0; j < k; j++) {
                int i = k == 1 ? 0 : (int) Math.round(j * (n - 1) / (double) (k - 1));
                if (doc.page(i).effectiveBox().width() * doc.page(i).effectiveBox().height() > 4_000_000) continue;   // drawn at twice its size, it is past the model's canvas and the browser's
                BufferedImage ours = half(OCDRenderer.render(doc.page(i), doc, 144, kind.equals("fixed")));      // the fixed page paints its fields
                int turn = kind.equals("web") ? Math.floorMod(doc.page(i).rotation(), 360) / 90 : 0;            // the container states the turn, its viewer makes it
                int w = ours.getWidth(), h = ours.getHeight();
                if (w < 32 || h < 32) continue;                                 // under what a browser's window can be
                BufferedImage shot = b.shot(members, String.format("OEBPS/pages/page-%03d.xhtml", i + 1), turn % 2 == 0 ? w : h, turn % 2 == 0 ? h : w);
                if (shot == null) { v.merge("error", kind + ": no picture", (x, y) -> x + "; " + y); return; }
                shot = half(shot);
                for (int t = 0; t < turn; t++) shot = quarter(shot);
                double d = differs(ours, shot);
                worst = Math.max(worst, d);
                if (said != null) {
                    said.println(kind + " page " + (i + 1) + "  " + percent(d) + " %  " + cells(ours, shot));
                    if (d > 1) said.println("  the page paints with " + paints(new String(members.get(String.format("OEBPS/pages/page-%03d.xhtml", i + 1)), StandardCharsets.UTF_8)));
                    if (arg("keep", null) instanceof String at) { ImageIO.write(ours, "png", new File(at, "p" + (i + 1) + "-model.png")); ImageIO.write(shot, "png", new File(at, "p" + (i + 1) + "-" + kind + ".png")); }
                }
            }
            v.put(kind, percent(worst));
        }
    }
    /** The letters PDFBox reads that no glyph of the model stands for where they are, by how they were set. */
    static void lost(PDDocument src, OCDDocument doc, int page) throws IOException {
        Map<Long, List<Integer>> held = new HashMap<>();
        var origin = src.getPage(page).getCropBox();
        doc.page(page).texts().forEach(t -> { for (var g : t.glyphs()) {
            var at = t.transform().apply(g.x(), 0);
            if (g.unicode() != null && !g.unicode().isBlank()) held.computeIfAbsent(Math.round(at.x()) * 100_000L + Math.round(at.y()), k -> new ArrayList<>()).add(g.unicode().codePointAt(0));
        } });
        Map<String, Integer> how = new TreeMap<>();
        int[] objects = new int[2];
        new PDFRenderer(src) {
            @Override protected org.apache.pdfbox.rendering.PageDrawer createPageDrawer(org.apache.pdfbox.rendering.PageDrawerParameters with) throws IOException {
                return new org.apache.pdfbox.rendering.PageDrawer(with) {           // the one that knows the clip
                    @Override public void showForm(org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject f) throws IOException { objects[0]++; super.showForm(f); }
                    @Override public void showTransparencyGroup(org.apache.pdfbox.pdmodel.graphics.form.PDTransparencyGroup g) throws IOException { objects[1]++; super.showTransparencyGroup(g); }
                    @Override protected void showFontGlyph(org.apache.pdfbox.util.Matrix m, org.apache.pdfbox.pdmodel.font.PDFont f, int code, org.apache.pdfbox.util.Vector v) throws IOException {
                        super.showFontGlyph(m, f, code, v);
                        String u = Objects.requireNonNullElse(f.toUnicode(code), "");
                        if (u.isBlank() || !Character.isLetterOrDigit(u.codePointAt(0))) return;
                        double x = m.getTranslateX(), y = m.getTranslateY();
                        for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++)
                            if (held.containsKey((Math.round(x) + dx) * 100_000L + Math.round(y) + dy)) return;
                        var gs = getGraphicsState();
                        var clip = gs.getCurrentClippingPath();
                        var box = clip.getBounds2D();
                        double em = m.getScalingFactorY();
                        boolean off = x < origin.getLowerLeftX() - em || x > origin.getUpperRightX() || y < origin.getLowerLeftY() - em || y > origin.getUpperRightY();
                        how.merge(String.format(Locale.ROOT, "mode %d, alpha %.2f, soft mask %b, %s, clip %s", gs.getTextState().getRenderingMode().intValue(), gs.getNonStrokeAlphaConstant(), gs.getSoftMask() != null,
                                off ? "off the page" : "on the page", clip.isEmpty() ? "EMPTY" : clip.intersects(x, y, em / 3, em / 3) ? "shows it" : "elsewhere") + String.format(Locale.ROOT, " %.0f x %.0f", box.getWidth(), box.getHeight()), 1, Integer::sum);
                    }
                };
            }
        }.renderImage(page, 0.5f);
        System.out.println("forms " + objects[0] + ", transparency groups " + objects[1]);
        how.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8).forEach(e -> System.out.println("not in the model: " + e.getValue() + " letters, " + e.getKey()));
    }
    /** The headings, by what follows them: one whose text goes on in small letters, or that ends on a hyphen, is a sentence cut in two. */
    static void headings(String md) {
        List<String> l = md.lines().filter(x -> !x.isBlank()).toList();
        int all = 0, cut = 0, pairs = 0;
        for (int i = 0; i < l.size(); i++) if (l.get(i).matches("#{1,6} .*")) {
            all++;
            String next = i + 1 < l.size() ? l.get(i + 1) : "";
            if (l.get(i).endsWith("-") || !next.isEmpty() && Character.isLowerCase(next.codePointAt(0))) cut++;
            if (next.startsWith("#")) pairs++;
        }
        System.out.println("headings " + all + ", followed by a small letter or ending on a hyphen " + cut + ", by another heading " + pairs);
    }
    /** What a page asks of the browser beyond plain shapes, each with its count: blends, opacities, masks, clips, gradients, and what nests in what. */
    static Map<String, Integer> paints(String page) {
        Map<String, Integer> n = new TreeMap<>();
        var m = java.util.regex.Pattern.compile("<(\\w+)[^>]*?(mix-blend-mode:[\\w-]+|isolation:\\w+|data-blending=\"\\w+\"|\\bopacity[:=]\"?[\\d.]+|mask=\"|clip-path=\"|image-rendering|data-ocd=\"(?:group|graphic|layer)\")").matcher(page);
        while (m.find()) n.merge(m.group(1) + " " + m.group(2).replaceAll("[\"=]+$", ""), 1, Integer::sum);
        for (String css : page.split("\n")) if (css.startsWith(".s") && css.contains("{")) for (String d : css.replaceAll(".*\\{|\\}", "").split(";"))
            if (d.matches("(mix-blend-mode|opacity|fill-opacity|stroke-opacity):.*")) n.merge("class " + d, 1, Integer::sum);
        for (String e : List.of("linearGradient", "radialGradient", "image", "path", "use", "pattern", "filter")) n.merge("<" + e + ">", page.split("<" + e + "[ >]", -1).length - 1, Integer::sum);
        n.values().removeIf(v -> v == 0);
        return n;
    }
    /** A quarter turn, clockwise. */
    static BufferedImage quarter(BufferedImage a) {
        BufferedImage o = new BufferedImage(a.getHeight(), a.getWidth(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) o.setRGB(a.getHeight() - 1 - y, x, a.getRGB(x, y));
        return o;
    }
    /** Where two renders differ: the page in 8 x 12 cells, with both mean colours. */
    static String cells(BufferedImage a, BufferedImage b) {
        int cw = Math.max(1, a.getWidth() / 8), ch = Math.max(1, a.getHeight() / 12);
        List<String> out = new ArrayList<>();
        for (int y = 0; y + ch <= Math.min(a.getHeight(), b.getHeight()); y += ch) for (int x = 0; x + cw <= Math.min(a.getWidth(), b.getWidth()); x += cw) {
            double d = differs(a.getSubimage(x, y, cw, ch), b.getSubimage(x, y, cw, ch));
            if (d > 2) out.add(String.format(Locale.ROOT, "%d,%d %.0f%% (%s -> %s)", x, y, d, mean(a, x, y, cw, ch), mean(b, x, y, cw, ch)));
        }
        return out.stream().limit(8).toList() + (out.size() > 8 ? " of " + out.size() : "");
    }
    /** Two by two into one, each channel's mean, over white. */
    static BufferedImage half(BufferedImage a) {
        int w = a.getWidth() / 2, h = a.getHeight() / 2;
        BufferedImage o = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int sum = 0;
            int[] q = { a.getRGB(2 * x, 2 * y), a.getRGB(2 * x + 1, 2 * y), a.getRGB(2 * x, 2 * y + 1), a.getRGB(2 * x + 1, 2 * y + 1) };
            for (int s = 0; s < 24; s += 8) { int c = 0; for (int p : q) { int al = p >>> 24; c += (((p >> s) & 255) * al + 255 * (255 - al)) / 255; } sum |= (c + 2) / 4 << s; }
            o.setRGB(x, y, sum);
        }
        return o;
    }

    /** One Chromium a child, over its DevTools socket; a book is served from memory, since a file:// page paints no shared glyph. */
    static final class Browser implements java.net.http.WebSocket.Listener {
        static Browser one;
        static boolean none;
        final Process process;
        final com.sun.net.httpserver.HttpServer server;
        final java.net.http.WebSocket socket;
        final BlockingQueue<String> said = new LinkedBlockingQueue<>();
        final StringBuilder part = new StringBuilder();
        volatile Map<String, byte[]> book = Map.of();
        int calls;

        static Browser get() {
            if (one != null && one.process.isAlive() && !one.socket.isOutputClosed()) return one;
            leave();
            if (none) return null;
            try { return one = new Browser(); } catch (Exception e) { none = true; return null; }
        }
        static void leave() { if (one != null) { end(one.process); one.server.stop(0); one = null; } }
        static String program() {
            List<String> at = new ArrayList<>();
            if (System.getenv("JEXTER_BROWSER") instanceof String s) at.add(s);
            for (String root : new String[] { "ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA" }) if (System.getenv(root) instanceof String s)
                at.addAll(List.of(s + "/Google/Chrome/Application/chrome.exe", s + "/Microsoft/Edge/Application/msedge.exe"));
            at.addAll(List.of("/usr/bin/google-chrome", "/usr/bin/chromium", "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"));
            return at.stream().filter(p -> new File(p).isFile()).findFirst().orElse(null);
        }
        Browser() throws Exception {
            String program = program();
            if (program == null) throw new IOException("no browser");
            Path home = Files.createTempDirectory("sweep-browser");
            process = new ProcessBuilder(program, "--headless=new", "--remote-debugging-port=0", "--user-data-dir=" + home, "--no-first-run", "--disable-extensions", "--disable-gpu",
                    "--hide-scrollbars", "--disable-lcd-text", "--font-render-hinting=none", "--force-color-profile=srgb", "--proxy-server=direct://", "about:blank")
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> end(process)));
            Path port = home.resolve("DevToolsActivePort");
            for (int i = 0; i < 200 && !(Files.exists(port) && Files.size(port) > 0); i++) Thread.sleep(100);
            String at = "127.0.0.1:" + Files.readAllLines(port).getFirst();
            var http = java.net.http.HttpClient.newBuilder().proxy(java.net.http.HttpClient.Builder.NO_PROXY).build();
            String tabs = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://" + at + "/json/list")).build(), java.net.http.HttpResponse.BodyHandlers.ofString()).body();
            var m = java.util.regex.Pattern.compile("ws://[^\"]*/devtools/page/[^\"]*").matcher(tabs);
            if (!m.find()) throw new IOException("no tab");
            socket = http.newWebSocketBuilder().buildAsync(java.net.URI.create(m.group()), this).get(20, TimeUnit.SECONDS);
            server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
            server.createContext("/", x -> {
                String path = x.getRequestURI().getPath().replaceFirst("^/\\d+/", "");
                byte[] b = book.get(path);
                x.getResponseHeaders().set("Content-Type", switch (path.replaceAll(".*\\.", "")) {
                    case "xhtml" -> "application/xhtml+xml"; case "svg" -> "image/svg+xml"; case "css" -> "text/css"; case "png" -> "image/png"; case "jpg" -> "image/jpeg"; default -> "application/octet-stream"; });
                x.sendResponseHeaders(b == null ? 404 : 200, b == null ? -1 : b.length);
                if (b != null) x.getResponseBody().write(b);
                x.close();
            });
            server.start();
            ask("Page.enable", "");
        }
        /** The page, at two pixels a point; null when the browser does not answer. */
        BufferedImage shot(Map<String, byte[]> members, String page, int w, int h) throws Exception {
            book = members;
            try {
                ask("Emulation.setDeviceMetricsOverride", "\"width\":" + w + ",\"height\":" + h + ",\"deviceScaleFactor\":2,\"mobile\":false");
                said.clear();
                ask("Page.navigate", "\"url\":\"http://127.0.0.1:" + server.getAddress().getPort() + "/" + ++calls + "/" + page + "\"");   // a number before it: nothing of the book before is kept
                until("\"Page.loadEventFired\"");
                ask("Runtime.evaluate", "\"awaitPromise\":true,\"expression\":\"document.fonts.ready.then(() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))))\"");
                String png = ask("Page.captureScreenshot", "\"format\":\"png\"");
                int at = png.indexOf("\"data\":\"") + 8;
                return ImageIO.read(new java.io.ByteArrayInputStream(Base64.getDecoder().decode(png.substring(at, png.indexOf('"', at)))));
            } catch (TimeoutException e) { end(process); return null; }
        }
        final Deque<String> early = new ArrayDeque<>();
        String ask(String method, String params) throws Exception {
            int id = ++calls;
            socket.sendText("{\"id\":" + id + ",\"method\":\"" + method + "\",\"params\":{" + params + "}}", true).get(20, TimeUnit.SECONDS);
            early.clear();
            for (;;) {
                String s = said.poll(25, TimeUnit.SECONDS);
                if (s == null) throw new TimeoutException(method);
                if (s.startsWith("{\"id\":" + id + ",")) return s;
                early.add(s);                                                  // an event: it may be the one waited for next
            }
        }
        void until(String event) throws Exception {
            if (early.stream().anyMatch(s -> s.contains(event))) return;
            for (String s; (s = said.poll(25, TimeUnit.SECONDS)) != null; ) if (s.contains(event)) return;
            throw new TimeoutException(event);
        }
        @Override public CompletionStage<?> onText(java.net.http.WebSocket ws, CharSequence data, boolean last) {
            part.append(data);
            if (last) { said.add(part.toString()); part.setLength(0); }
            ws.request(1);
            return null;
        }
    }

    /** The container: what it costs, what a reader gets back, and whether writing that again says the same. */
    static void trip(OCDDocument doc, File pdf, Map<String, String> v) throws Exception {
        byte[] once = Conversion.convert(doc, "ocd", Map.<String, String>of()).bytes();
        Path at = Files.createTempFile("sweep", ".ocd.epub");
        try {
            Files.write(at, once);
            OCDDocument back = sugarcube.jexter.ocd.io.OCDReader.read(at.toFile());
            byte[] twice = Conversion.convert(back, "ocd", Map.<String, String>of()).bytes();
            Map<String, String> a = members(once), b = members(twice);
            Set<String> all = new TreeSet<>(a.keySet());
            all.addAll(b.keySet());
            List<String> moved = all.stream().filter(k -> !Objects.equals(a.get(k), b.get(k))).toList();
            v.put("drift", String.valueOf(moved.size()));
            v.put("size", percent(100.0 * once.length / Math.max(1, pdf.length())));
            double worst = doc.pageCount() == back.pageCount() ? 0 : 100;
            int n = Math.min(doc.pageCount(), back.pageCount()), k = Math.min(n, number("pages", 3));
            for (int i = 0; i < n; i++) if (!stored(doc, i).equals(stored(back, i))) worst = 100;
            for (int j = 0; j < k; j++) {
                int i = k == 1 ? 0 : (int) Math.round(j * (n - 1) / (double) (k - 1));
                worst = Math.max(worst, differs(OCDRenderer.render(doc.page(i), doc, 72, false), OCDRenderer.render(back.page(i), back, 72, false), 8));
            }
            v.put("trip", percent(worst));
            if (!moved.isEmpty()) v.put("error", "drift: " + moved.stream().map(m -> m.replaceAll("\\d+", "N")).distinct().limit(4).toList() + " "
                    + otherwise(texts(once, new TreeMap<>()), texts(twice, new TreeMap<>())).entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(4).map(e -> e.getValue() + " x " + e.getKey()).toList());
        } finally { Files.deleteIfExists(at); }
    }
    static Map<String, String> members(byte[] zip) throws IOException {
        Map<String, String> m = new HashMap<>();
        try (var in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (java.util.zip.ZipEntry e; (e = in.getNextEntry()) != null; ) m.put(e.getName(), hash(new String(in.readAllBytes(), StandardCharsets.ISO_8859_1)));
        }
        return m;
    }

    /** The deepest frame of ours, else the deepest of all: what makes two failures one. */
    static String where(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        StackTraceElement[] f = root.getStackTrace();
        String at = f.length == 0 ? "" : " at " + f[0].getClassName().replaceAll(".*\\.", "") + "." + f[0].getMethodName() + ":" + f[0].getLineNumber();
        for (StackTraceElement s : f) if (s.getClassName().startsWith("sugarcube.")) return (s == f[0] ? "" : at + " <-") + " " + s.getClassName().replaceAll(".*\\.", "") + "." + s.getMethodName() + ":" + s.getLineNumber();
        return at;
    }

    /** What a page's paragraphs hold, as they hold it: what a container must give back. */
    static String stored(OCDDocument doc, int page) {
        StringBuilder b = new StringBuilder();
        doc.page(page).nodes().filter(OCDParagraph.class::isInstance).forEach(p -> b.append(OCDIndex.text(p)).append(' '));
        return b.toString();
    }
    static String words(OCDDocument doc, int page) {
        StringBuilder b = new StringBuilder();
        for (String p : paragraphs(doc, page)) b.append(p).append(' ');
        return b.toString();
    }
    /** What a page's paragraphs say, the fragments of one (§B3, data-flow) together. */
    static List<String> paragraphs(OCDDocument doc, int page) {
        return flows(doc, page).stream().map(f -> f.size() == 1 ? OCDIndex.text(f.getFirst()) : Segmenter.fromParagraphs(doc, f, page).text()).toList();
    }
    static List<List<OCDParagraph>> flows(OCDDocument doc, int page) {
        Map<Integer, List<OCDParagraph>> all = new LinkedHashMap<>();
        doc.page(page).nodes().filter(OCDParagraph.class::isInstance).map(OCDParagraph.class::cast).forEach(p -> all.computeIfAbsent(p.isFragment() ? p.flow() : -1 - all.size(), k -> new ArrayList<>()).add(p));
        return List.copyOf(all.values());
    }

    // ── paragraphs and headings against what the document says of them itself: its tags, its bookmarks ──

    /** An element of the tag tree that holds words. Compared by identity: one an element. */
    static final class Tag {
        final Type type;
        final boolean aside;                                                   // in a table, a figure, a formula or a table of contents
        Tag(Type type, boolean aside) { this.type = type; this.aside = aside; }
    }
    static final Set<Type> ASIDE = EnumSet.of(Type.TABLE, Type.FIGURE, Type.FORMULA, Type.TOC), TEXT = EnumSet.of(Type.PARAGRAPH, Type.HEADING, Type.CAPTION, Type.NOTE);

    static void tags(OCDStructNode n, Tag in, boolean aside, Map<String, Tag> of) {
        aside |= ASIDE.contains(n.type());
        Tag here = in != null && n.isInline() ? in : new Tag(n.type(), aside);
        for (var r : n.refs()) of.put(r.page() + "/" + r.nodeId(), here);
        // an item and its one paragraph are one block: the marker stands in the item, its words in the paragraph
        boolean item = n.type() == Type.ITEM && n.children().stream().filter(c -> !c.isInline() && c.type() != Type.LIST).count() <= 1;
        for (var c : n.children()) {
            if (item && c.type() == Type.PARAGRAPH) {
                for (var r : c.refs()) of.put(r.page() + "/" + r.nodeId(), here);
                for (var d : c.children()) tags(d, here, aside, of);
            } else tags(c, TEXT.contains(n.type()) || item || n.isInline() ? here : null, aside, of);
        }
    }
    static void headingRuns(OCDStructNode n, Set<String> in) {
        if (n.type() == Type.HEADING) for (var r : n.refs()) in.add(r.page() + "/" + r.nodeId());
        for (var c : n.children()) headingRuns(c, in);
    }
    static void leaves(OCDStructNode n, Map<String, OCDStructNode> of) { for (var r : n.refs()) of.put(r.page() + "/" + r.nodeId(), n); for (var c : n.children()) leaves(c, of); }
    static void titles(List<OCDOutline> l, List<OCDOutline> all) { for (var o : l) { all.add(o); titles(o.children(), all); } }
    static String bare(String s) { return Normalizer.normalize(s, Normalizer.Form.NFKC).replaceAll("[^\\p{L}\\p{N}]+", "").toLowerCase(Locale.ROOT); }

    /** One of our paragraphs on a page, its fragments together, its runs that hold ink, and the element of our tree it is in: a paragraph goes on
     *  from a column to the next. */
    record Ours(int page, Segmenter.Block block, List<OCDText> runs, Object whole) { String key(OCDText t) { return page + "/" + t.id(); } }

    /** The pages read with the tags and the bookmarks hidden, then judged by them. With {@code said}, each fault as its geometry. */
    static void structure(File pdf, Map<String, String> v, PrintStream said) throws Exception {
        OCDDocument doc = PdfImporter.convert(pdf, new ConvertOptions().set(ConvertOptions.GRAPHICS, false));
        List<OCDOutline> marks = new ArrayList<>();
        titles(doc.outline(), marks);
        var tree = doc.structureById("pdf");
        if (tree == null && marks.isEmpty()) return;
        Map<String, Tag> of = new HashMap<>();
        if (tree != null) tags(tree.root(), null, false, of);
        try (PDDocument src = Loader.loadPDF(pdf)) {                            // a page no tag names had its text given to the tree by us (TagGaps)
            int i = 0;
            for (var page : src.getPages()) { String at = i++ + "/"; if (page.getStructParents() < 0) of.keySet().removeIf(k -> k.startsWith(at)); }
        }
        doc.outline().clear();
        doc.structures().clear();
        for (int i = 0; i < doc.pageCount(); i++) doc.page(i).nodes().filter(OCDParagraph.class::isInstance).map(OCDParagraph.class::cast).forEach(p -> p.role(null));
        Analysis.run(doc, new ConvertOptions());
        Set<String> heads = new HashSet<>();
        if (doc.structureById("heuristic") != null) headingRuns(doc.structureById("heuristic").root(), heads);
        Map<String, OCDStructNode> leaves = new HashMap<>();
        if (doc.structureById("heuristic") != null) leaves(doc.structureById("heuristic").root(), leaves);
        List<Ours> ours = new ArrayList<>();
        for (int i = 0; i < doc.pageCount(); i++)
            for (var f : flows(doc, i)) {
                var b = Segmenter.fromParagraphs(doc, f, i);
                var runs = b.lines.stream().flatMap(l -> l.runs.stream()).filter(t -> t.strippedLength() > 0 && t.fontSize() > 2).toList();   // smaller: for a screen reader, hidden beside what is shown
                if (!runs.isEmpty()) ours.add(new Ours(i, b, runs, Objects.requireNonNullElse(leaves.get(i + "/" + runs.getFirst().id()), b)));
            }
        if (!of.isEmpty()) tagged(doc, ours, of, heads, v, said);
        if (!marks.isEmpty()) marked(doc, ours, marks, heads, v, said);
    }

    static void tagged(OCDDocument doc, List<Ours> ours, Map<String, Tag> of, Set<String> heads, Map<String, String> v, PrintStream said) {
        record Element(Tag tag, List<Ours> in, long[] ink) {}                   // its letters, and those in a heading of ours
        Map<String, Element> elements = new LinkedHashMap<>();                  // by page: a page's break is the press's
        int held = 0, joined = 0, mine = 0, wrong = 0;
        for (Ours o : ours) {
            Map<Tag, Long> in = new LinkedHashMap<>();
            long head = 0, all = 0;
            for (OCDText t : o.runs()) {
                Tag g = of.get(o.key(t));
                if (g == null) continue;
                boolean h = heads.contains(o.key(t));
                in.merge(g, (long) t.count(), Long::sum);
                all += t.count();
                if (h) head += t.count();
                if (g.aside) continue;
                Element e = elements.computeIfAbsent(o.page() + "/" + System.identityHashCode(g), k -> new Element(g, new ArrayList<>(), new long[2]));
                e.ink()[0] += t.count();
                if (h) e.ink()[1] += t.count();
                if (!e.in().contains(o)) e.in().add(o);
            }
            if (in.isEmpty()) continue;
            if (2 * head > all) {
                mine++;
                Tag most = in.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
                if (most.aside) { wrong++; if (said != null) said.println("hfalse p" + (o.page() + 1) + " " + most.type + " aside: " + style(doc, o.block())); }
            }
            in.keySet().removeIf(g -> g.aside);
            if (in.isEmpty()) continue;
            held++;
            if (in.size() > 1) { joined += in.size() - 1; if (said != null) seamsIn(o, of, said); }
        }
        int cut = 0, want = 0, missed = 0;
        for (Element e : elements.values()) {
            List<Ours> in = e.in();
            if (in.stream().map(Ours::whole).distinct().count() > 1) {
                cut++;
                if (said != null) for (int i = 1; i < in.size(); i++) if (in.get(i).whole() != in.get(i - 1).whole()) said.println("split p" + (in.get(i).page() + 1) + " " + e.tag().type + ": " + seam(in.get(i - 1).block().lines, in.get(i).block().lines));
            }
            if (e.tag().type != Type.HEADING) continue;
            want++;
            if (2 * e.ink()[1] <= e.ink()[0]) { missed++; if (said != null) said.println("hmiss p" + (in.getFirst().page() + 1) + ": " + style(doc, in.getFirst().block())); }
        }
        if (said != null) said.println("tags: " + elements.size() + " elements, " + cut + " cut, " + joined + " joined to another; ours " + held + "; headings tagged " + want + ", " + missed + " missed; ours " + mine + ", " + wrong + " false");
        if (elements.size() < 20) return;
        v.put("split", percent(100.0 * cut / elements.size()));
        v.put("joined", percent(100.0 * joined / elements.size()));
        if (mine > 0) v.put("hfalse", percent(100.0 * wrong / mine));
        if (want >= 3) v.put("hmiss", percent(100.0 * missed / want));         // tags that name no heading say nothing of ours
    }

    static void marked(OCDDocument doc, List<Ours> ours, List<OCDOutline> marks, Set<String> heads, Map<String, String> v, PrintStream said) {
        Map<Integer, StringBuilder> pages = new HashMap<>(), titles = new HashMap<>();
        for (Ours o : ours) {
            String s = bare(o.block().text()) + "|";
            pages.computeIfAbsent(o.page(), k -> new StringBuilder("|")).append(s);
            if (o.runs().stream().filter(t -> heads.contains(o.key(t))).count() * 2 > o.runs().size()) titles.computeIfAbsent(o.page(), k -> new StringBuilder("|")).append(s);
        }
        int there = 0, none = 0, alone = 0;
        for (var m : marks) {
            String s = bare(m.title());
            if (s.length() < 4 || !s.matches(".*\\p{L}{2,}.*")) continue;
            String page = pages.getOrDefault(m.pageIndex(), new StringBuilder()).toString(), title = titles.getOrDefault(m.pageIndex(), new StringBuilder()).toString();
            if (!page.replace("|", "").contains(s)) continue;
            there++;
            if (title.replace("|", "").contains(s)) continue;
            List<Ours> parts = over(ours.stream().filter(o -> o.page() == m.pageIndex()).toList(), s);     // « Chapter 3 » over its title: the larger part is enough
            if (2 * parts.stream().filter(o -> o.runs().stream().anyMatch(t -> heads.contains(o.key(t)))).mapToLong(o -> bare(o.block().text()).length()).sum() > s.length()) continue;
            none++;
            if (page.contains("|" + s + "|")) {
                alone++;
                if (said != null) ours.stream().filter(o -> o.page() == m.pageIndex() && bare(o.block().text()).equals(s)).findFirst().ifPresent(o -> said.println("mark p" + (o.page() + 1) + ": " + style(doc, o.block())));
            } else if (said != null) said.println("mark p" + (m.pageIndex() + 1) + ": " + astray(doc, ours.stream().filter(o -> o.page() == m.pageIndex()).toList(), s));
        }
        if (said != null) said.println("bookmarks: " + there + " on their page, " + none + " no heading of ours, " + alone + " of these a paragraph of their own");
        if (there >= 5) v.put("marks", percent(100.0 * none / there));
    }

    /** Where a title that is no paragraph of ours stands: in one, among its lines; or over several. */
    static String astray(OCDDocument doc, List<Ours> page, String title) {
        for (Ours o : page) {
            if (!bare(o.block().text()).contains(title)) continue;
            var l = o.block().lines;
            for (int i = 0; i < l.size(); i++) for (int j = i + 1; j <= l.size(); j++) if (bare(String.join(" ", l.subList(i, j).stream().map(x -> x.text).toList())).equals(title))
                return "lines " + (i + 1) + " to " + j + " of " + l.size() + (i > 0 ? ", before: " + seam(l.subList(0, i), l.subList(i, j)) : "") + (j < l.size() ? ", after: " + seam(l.subList(i, j), l.subList(j, l.size())) : "");
            return "a part of a line, of " + l.size() + "; " + style(doc, o.block());
        }
        List<Ours> parts = over(page, title);
        return parts.isEmpty() ? "over several, with other words" : "over " + parts.size() + ": " + parts.stream().map(o -> style(doc, o.block())).toList();
    }
    static List<Ours> over(List<Ours> page, String title) {
        for (int i = 0; i < page.size(); i++) {
            StringBuilder b = new StringBuilder();
            for (int j = i; j < page.size() && b.length() < title.length(); j++) {
                b.append(bare(page.get(j).block().text()));
                if (b.toString().equals(title)) return page.subList(i, j + 1);
            }
        }
        return List.of();
    }

    /** How a paragraph is set, without a word of it. */
    static String style(OCDDocument doc, Segmenter.Block b) {
        return String.format(Locale.ROOT, "%d lines, %d letters, size %.1f, body %.1f, bold %.2f, at %.0f, level %d%s, %s", b.lines.size(), letters(b.text()), b.size, body(doc), b.boldFrac, b.bounds.x(), profile(doc).headingLevel(style(b, doc)), profile(doc).isElevated(style(b, doc)) ? "" : " not elevated", b.text().equals(b.text().toUpperCase(Locale.ROOT)) ? "capitals" : kind(b.text()));
    }
    static FontProfile.Style style(Segmenter.Block b, OCDDocument doc) { return FontProfile.styleOfLine(b.lines.stream().flatMap(l -> l.runs.stream()).toList(), doc); }
    static final Map<OCDDocument, FontProfile> PROFILES = new WeakHashMap<>();
    static FontProfile profile(OCDDocument doc) { return PROFILES.computeIfAbsent(doc, FontProfile::of); }
    static double body(OCDDocument doc) {
        Map<Double, Long> m = new HashMap<>();
        for (int i = 0; i < doc.pageCount(); i++) doc.page(i).texts().forEach(t -> m.merge(Math.round(2 * t.fontSize()) / 2.0, (long) t.count(), Long::sum));
        return m.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(0.0);
    }
    static String kind(String s) { int c = s.isBlank() ? ' ' : s.strip().codePointAt(0); return Character.isUpperCase(c) ? "A" : Character.isLowerCase(c) ? "a" : Character.isDigit(c) ? "1" : "sign"; }

    /** From the last of some lines to the first of others: sizes, weights, the step between, each side's own, the indents, and how far the line above
     *  stops short. All in the size of the line above. */
    static String seam(List<Segmenter.Line> a, List<Segmenter.Line> b) {
        var up = a.getLast(); var on = b.getFirst();
        double em = Math.max(1, up.size), left = Double.MAX_VALUE, right = 0;
        for (var l : a) { left = Math.min(left, l.bounds.x()); right = Math.max(right, l.bounds.right()); }
        for (var l : b) { left = Math.min(left, l.bounds.x()); right = Math.max(right, l.bounds.right()); }
        return String.format(Locale.ROOT, "%d+%d lines, size %.1f>%.1f, bold %.2f>%.2f, step %.2f, own %.2f>%.2f, indent %.1f>%.1f, short %.1f of %.0f, first %s%s%s", a.size(), b.size(), up.size, on.size, up.boldFrac, on.boldFrac,
                (up.yc - on.yc) / em, leading(a) / em, leading(b) / em, (up.bounds.x() - left) / em, (on.bounds.x() - left) / em, (right - up.bounds.right()) / em, (right - left) / em, kind(on.text), on.enumLead ? " set off" : "", on.raisedLead ? " raised" : "");
    }
    static double leading(List<Segmenter.Line> l) { return l.size() < 2 ? 0 : (l.getFirst().yc - l.getLast().yc) / (l.size() - 1); }

    /** Where a paragraph of ours passes from one element to another. */
    static void seamsIn(Ours o, Map<String, Tag> of, PrintStream said) {
        var l = o.block().lines;
        Tag was = null;
        int line = -1;
        for (int i = 0; i < l.size(); i++) for (OCDText t : l.get(i).runs) {
            Tag g = of.get(o.key(t));
            if (g == null || t.strippedLength() == 0) continue;
            if (was != null && g != was) said.println("joined p" + (o.page() + 1) + " " + was.type + ">" + g.type + ": " + (i == line ? "on one line" : seam(l.subList(0, i), l.subList(i, l.size()))));
            was = g;
            line = i;
        }
    }

    static String count(String s, String regex) { return String.valueOf(java.util.regex.Pattern.compile(regex).matcher(s).results().count()); }

    /** PDFBox's reading of a page, less the letters wholly beyond a box of it (the neighbour's half of a spread): the crop
     *  box, what the page shows and may not be lost; the media box and an em round it, all it may hold and nothing be added
     *  to: a letter on the very edge is neither. */
    static class OnPage extends PDFTextStripper {
        private final boolean shown;
        OnPage(boolean shown) { this.shown = shown; }
        @Override protected void processTextPosition(org.apache.pdfbox.text.TextPosition t) {
            var crop = getCurrentPage().getCropBox();                          // a TextPosition is measured from the crop box's corner
            var b = shown ? crop : getCurrentPage().getMediaBox();
            var m = t.getTextMatrix();                                          // an em is its unit: the letter's cell, from its start to the next one's
            float x = m.getTranslateX(), y = m.getTranslateY(), ux = m.getShearX(), uy = m.getScaleY();
            var cell = new java.awt.geom.Rectangle2D.Float(x - 0.4f * ux, y - 0.4f * uy, 0, 0);
            cell.add(x + 1.2f * ux, y + 1.2f * uy);
            cell.add(t.getEndX() - 0.4f * ux, t.getEndY() - 0.4f * uy);
            cell.add(t.getEndX() + 1.2f * ux, t.getEndY() + 1.2f * uy);
            if (!shown) { double em = Math.hypot(ux, uy); cell.setRect(cell.x - em, cell.y - em, cell.width + 2 * em, cell.height + 2 * em); }
            double left = b.getLowerLeftX() - crop.getLowerLeftX(), low = b.getLowerLeftY() - crop.getLowerLeftY();
            if (cell.getMaxX() > left && cell.getMinX() < left + b.getWidth() && cell.getMaxY() > low && cell.getMinY() < low + b.getHeight()) super.processTextPosition(t);
        }
    }

    static void letters(String shown, String held, String ours, Map<String, String> v) {
        Map<Integer, Integer> a = histogram(shown), most = histogram(held), b = histogram(ours);
        long all = 0, lost = 0, added = 0;
        for (var e : a.entrySet()) { all += e.getValue(); lost += Math.max(0, e.getValue() - b.getOrDefault(e.getKey(), 0)); }
        for (var e : b.entrySet()) added += Math.max(0, e.getValue() - most.getOrDefault(e.getKey(), 0));
        if (all < 50) return;                                                  // a scan, a drawing: a share of nothing
        v.put("lost", percent(100.0 * lost / all));
        v.put("added", percent(100.0 * added / all));
    }
    record Segment(int page, int words, int pairs, List<String> cut, List<String> mixed, int[] theirs) {}
    /** Words and their neighbours, page by page, against two readers that do not know each other: what neither says is ours alone. */
    static List<Segment> segments(File pdf, PDDocument src, OCDDocument doc, Map<String, String> v, List<Segment> out) throws Exception {
        if (out == null) out = new ArrayList<>();
        Path at = Files.createTempFile("sweep", ".txt");
        try {
            Process p = new ProcessBuilder("pdftotext", "-enc", "UTF-8", pdf.getPath(), at.toString()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (!p.waitFor(60, TimeUnit.SECONDS)) { p.destroyForcibly(); return out; }
            String[] theirs = new String(Files.readAllBytes(at), StandardCharsets.UTF_8).split("\f", -1);
            PDFTextStripper st = new PDFTextStripper();
            int words = 0, pairs = 0, cut = 0, mixed = 0;
            for (int i = 0; i < doc.pageCount() && i < theirs.length; i++) {
                st.setStartPage(i + 1);
                st.setEndPage(i + 1);
                Set<String> known = new HashSet<>(), next = new HashSet<>();
                for (String text : List.of(theirs[i], st.getText(src))) for (String t : List.of(text, text.replaceAll("[-\\u00AD\\u2010\\u2011]\\s*[\\r\\n]+\\s*", ""), text.replaceAll("([-\\u2010\\u2011/])\\s*[\\r\\n]+\\s*", "$1"))) {
                    List<String> w = tokens(t);
                    for (int k = 0; k < w.size(); k++) { known.add(w.get(k)); if (k > 0) next.add(w.get(k - 1) + " " + w.get(k)); }
                }
                if (known.size() < 20) continue;
                Segment s = new Segment(i, 0, 0, new ArrayList<>(), new ArrayList<>(), null);
                int nw = 0, np = 0;
                for (String said : paragraphs(doc, i)) {
                    List<String> w = tokens(said);
                    for (int k = 0; k < w.size(); k++) {
                        nw++;
                        boolean here = known.contains(w.get(k));
                        if (!here) s.cut().add(w.get(k));
                        if (k == 0 || !here || !known.contains(w.get(k - 1))) continue;       // a word of ours alone has no neighbour to judge
                        np++;
                        if (!next.contains(w.get(k - 1) + " " + w.get(k))) s.mixed().add(w.get(k - 1) + " " + w.get(k));
                    }
                }
                List<String> a = tokens(theirs[i]), b = tokens(st.getText(src));
                long same = a.stream().filter(new HashSet<>(b)::contains).count();
                out.add(new Segment(i, nw, np, s.cut(), s.mixed(), new int[] { a.size(), b.size(), (int) same }));
                words += nw; pairs += np; cut += s.cut().size(); mixed += s.mixed().size();
            }
            if (words >= 50) { v.put("cut", percent(100.0 * cut / words)); v.put("mixed", percent(100.0 * mixed / Math.max(1, pairs))); }
        } catch (IOException e) { /* no pdftotext here */ }
        finally { Files.deleteIfExists(at); }
        return out;
    }
    /** What is wrong with the words that are ours alone, without one of them: letters each, and how many hold several capitals or digits inside. */
    static String shape(List<Segment> all) {
        List<String> w = all.stream().flatMap(s -> s.cut().stream()).toList();
        if (w.isEmpty()) return "none";
        double mean = w.stream().mapToInt(String::length).average().orElse(0);
        return String.format(Locale.ROOT, "%d, %.1f characters each; of one character %d, over 20 %d, a sign within %d, outside Latin %d", w.size(), mean, w.stream().filter(x -> x.length() == 1).count(),
                w.stream().filter(x -> x.length() > 20).count(), w.stream().filter(x -> x.matches(".*[^\\p{L}\\p{N}].*")).count(), w.stream().filter(x -> x.codePoints().anyMatch(c -> c > 0x24F && Character.isLetter(c))).count());
    }
    /** How the runs that hold a page's wrong words are set: what the source drew a run with, and the gap after each glyph beyond its own advance, in the
     *  face's spaces, inside a word of ours and where we put a space. */
    static void seams(OCDDocument doc, Segment c) {
        Set<String> bad = new HashSet<>(c.cut());
        Map<String, List<Double>> in = new TreeMap<>(), at = new TreeMap<>();
        Map<String, Integer> runs = new TreeMap<>(), glyphs = new TreeMap<>();
        doc.page(c.page()).nodes().filter(OCDParagraph.class::isInstance).filter(p -> tokens(OCDIndex.text(p)).stream().anyMatch(bad::contains)).flatMap(p -> p.stream()).distinct()
                .filter(sugarcube.jexter.ocd.model.OCDText.class::isInstance).map(sugarcube.jexter.ocd.model.OCDText.class::cast).forEach(t -> {
            var f = doc.findFont(t.fontId());
            if (f == null) return;
            var m = t.transform();
            String k = String.format(Locale.ROOT, "%s, mode %d, space %.3f, glyphs %d of %.3f em, stretched %.1f", t.fontId().replaceAll("[A-Z]{6}\\+", ""), t.renderMode(), f.spaceWidth(), f.glyphs().size(),
                    t.glyphs().stream().filter(g -> !g.isBlank() && f.glyph(g.gid()) != null).mapToDouble(g -> f.glyph(g.gid()).advance()).average().orElse(-1) * 10 / 10, Math.round(10 * Math.hypot(m.a(), m.b()) / Math.hypot(m.c(), m.d())) / 10.0);
            k = k.replaceAll("of [-.0-9]+ em, ", "");
            runs.merge(k, 1, Integer::sum);
            var gs = t.glyphs();
            for (int i = 0; i < gs.size(); i++) {
                if (gs.get(i).isBlank()) continue;
                glyphs.merge(k, 1, Integer::sum);
                int j = i + 1;
                while (j < gs.size() && gs.get(j).isBlank()) j++;
                if (j == gs.size()) break;
                var g = f.glyph(gs.get(i).gid());
                (j > i + 1 ? at : in).computeIfAbsent(k, x -> new ArrayList<>()).add(((gs.get(j).x() - gs.get(i).x()) / t.fontSize() - (g == null ? 0 : g.advance())) / f.spaceWidth());
            }
        });
        runs.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(6).forEach(e -> System.out.println("set in " + e.getKey() + ": " + e.getValue() + " runs, " + glyphs.getOrDefault(e.getKey(), 0)
                + " glyphs; gaps within " + tenths(in.get(e.getKey())) + ", where we space " + tenths(at.get(e.getKey()))));
    }
    static String tenths(List<Double> d) {
        if (d == null) return "none";
        List<Double> s = d.stream().sorted().toList();
        return s.size() + " " + java.util.stream.IntStream.of(0, 10, 25, 50, 75, 90, 100).mapToObj(q -> String.format(Locale.ROOT, "%.2f", s.get(Math.min(s.size() - 1, s.size() * q / 100)))).toList();
    }
    /** The words of a text, without the signs round them. */
    static List<String> tokens(String s) {
        List<String> w = new ArrayList<>();
        for (String t : Normalizer.normalize(s, Normalizer.Form.NFKC).split("[\\s\\p{Z}\\p{Cntrl}]+")) {
            String bare = t.replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "");
            if (!bare.isEmpty()) w.add(bare);
        }
        return w;
    }
    static Map<Integer, Integer> histogram(String s) {
        Map<Integer, Integer> m = new HashMap<>();
        Normalizer.normalize(s, Normalizer.Form.NFKC).codePoints().filter(Character::isLetterOrDigit).forEach(c -> m.merge(c, 1, Integer::sum));
        return m;
    }
    static String percent(double d) { return String.format(Locale.ROOT, "%.2f", d); }

    static void pixels(File pdf, PDDocument src, OCDDocument doc, byte[] written, Map<String, String> v) throws Exception {
        double model = 0, out = 0, blind = 0, shared = 0;
        boolean second = false;
        try (PDDocument again = Loader.loadPDF(written)) {
            PDFRenderer a = new PDFRenderer(src), b = new PDFRenderer(again);
            a.setAnnotationsFilter(x -> false);
            b.setAnnotationsFilter(x -> false);
            int n = src.getNumberOfPages(), k = Math.min(n, number("pages", 3));
            for (int j = 0; j < k; j++) {                                      // the worst page speaks for the document
                int i = k == 1 ? 0 : (int) Math.round(j * (n - 1) / (double) (k - 1));
                BufferedImage box;
                try { box = a.renderImage(i, 1f); } catch (Throwable e) { continue; }   // the reference's own failure: nothing to compare with
                BufferedImage ours = OCDRenderer.render(doc.page(i), doc, 72, false);
                model = Math.max(model, differs(box, ours));
                out = Math.max(out, i < again.getNumberOfPages() ? differs(box, b.renderImage(i, 1f)) : 100);
                BufferedImage other = poppler(pdf, i + 1);
                if (other == null) continue;
                second = true;
                double theirs = differs(box, other);
                shared = Math.max(shared, theirs);
                blind = Math.max(blind, differs(ours, other) - theirs);
            }
        }
        v.put("model", percent(model));
        v.put("pdf", percent(out));
        if (second) { v.put("blind", percent(blind)); v.put("shared", percent(shared)); }
    }

    static boolean noPoppler;
    static BufferedImage poppler(File pdf, int page) throws Exception {
        if (noPoppler) return null;
        Path at = Files.createTempFile("sweep", "");
        File png = new File(at + ".png");
        try {
            Process p = new ProcessBuilder("pdftoppm", "-r", "72", "-cropbox", "-hide-annotations", "-f", "" + page, "-l", "" + page, "-png", "-singlefile", pdf.getPath(), at.toString())
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (!p.waitFor(30, TimeUnit.SECONDS)) { p.destroyForcibly(); return null; }
            return png.exists() ? ImageIO.read(png) : null;
        } catch (IOException e) { noPoppler = true; return null; }
        finally { Files.deleteIfExists(at); Files.deleteIfExists(png.toPath()); }
    }

    /** Percentage of pixels (over the common area) whose largest channel difference exceeds 64: Gates' PIXELS measure. */
    static double differs(BufferedImage a, BufferedImage b) { return differs(a, b, 64); }
    static double differs(BufferedImage a, BufferedImage b, int least) {
        int w = Math.min(a.getWidth(), b.getWidth()), h = Math.min(a.getHeight(), b.getHeight());
        long n = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = a.getRGB(x, y), q = b.getRGB(x, y);
            for (int s = 0; s < 24; s += 8) if (Math.abs(((p >> s) & 255) - ((q >> s) & 255)) > least) { n++; break; }
        }
        return 100.0 * n / Math.max(1, (long) w * h);
    }

    // ── one document, explained without a word of it ──

    record PageScore(int page, double value) {}

    static void explain(String id, File pdf) throws Exception {
        java.util.logging.LogManager.getLogManager().reset();
        System.out.println("## " + id);
        if (ARGS.containsKey("profile")) { profile(pdf); return; }
        try (PDDocument src = Loader.loadPDF(pdf)) {
            var info = src.getDocumentInformation();
            System.out.printf("%d pages, %d KB, PDF %.1f, producer « %s », tagged %b%n", src.getNumberOfPages(), pdf.length() / 1024, src.getVersion(), info.getProducer(), src.getDocumentCatalog().getStructureTreeRoot() != null);
            OCDDocument doc = PdfImporter.convert(pdf, new ConvertOptions());
            headings(new String(Conversion.convert(doc, "md", Map.<String, String>of()).bytes(), StandardCharsets.UTF_8));
            if (!ARGS.containsKey("structure")) container(doc, pdf);
            if (ARGS.containsKey("container")) try (Child child = new Child()) { System.out.println("as a child measures it: " + child.ask(pdf.toString(), 400).replaceAll("\tpath=[^\t]*", "").replace('\t', ' ')); }   // its heap is the sweep's
            if (ARGS.containsKey("container")) return;
            Map<String, String> told = new TreeMap<>();
            var all = new java.io.ByteArrayOutputStream();
            structure(pdf, told, new PrintStream(all, true, StandardCharsets.UTF_8));
            Map<String, List<String>> kinds = new TreeMap<>();
            for (String l : all.toString(StandardCharsets.UTF_8).split("\\R")) kinds.computeIfAbsent(l.split("[ :]")[0], k -> new ArrayList<>()).add(l);
            for (List<String> l : kinds.values()) for (int i = 0; i < 14; i++) if (i < l.size()) System.out.println(l.get(i * Math.max(1, l.size() / 14)));   // spread through the document
            System.out.println("structure: " + told);
            if (ARGS.containsKey("structure")) return;
            List<PageScore> text = new ArrayList<>(), ink = new ArrayList<>();
            Map<Integer, Integer> lost = new HashMap<>(), added = new HashMap<>();
            PDFTextStripper st = new OnPage(true), whole = new OnPage(false);
            PDFRenderer r = new PDFRenderer(src);
            r.setAnnotationsFilter(x -> false);
            for (int i = 0; i < doc.pageCount(); i++) {
                st.setStartPage(i + 1);
                st.setEndPage(i + 1);
                whole.setStartPage(i + 1);
                whole.setEndPage(i + 1);
                Map<Integer, Integer> a = histogram(st.getText(src)), held = histogram(whole.getText(src)), b = histogram(words(doc, i));
                int gone = 0, more = 0;
                for (var e : a.entrySet()) { int d = e.getValue() - b.getOrDefault(e.getKey(), 0); if (d > 0) { lost.merge(e.getKey(), d, Integer::sum); gone += d; } }
                for (var e : b.entrySet()) { int d = e.getValue() - held.getOrDefault(e.getKey(), 0); if (d > 0) { added.merge(e.getKey(), d, Integer::sum); more += d; } }
                if (gone + more > 0) text.add(new PageScore(i, gone + more));
                double d = differs(r.renderImage(i, 1f), OCDRenderer.render(doc.page(i), doc, 72, false));
                if (d > 0.5) ink.add(new PageScore(i, d));
            }
            Comparator<PageScore> most = Comparator.comparingDouble(p -> -p.value());
            text.sort(most);
            ink.sort(most);
            System.out.println("letters lost: " + points(lost) + "\nletters added: " + points(added));
            System.out.println("pages by letters: " + text.stream().limit(8).map(p -> (p.page() + 1) + " (" + (int) p.value() + ")").toList() + " of " + text.size());
            System.out.println("pages by pixels: " + ink.stream().limit(8).map(p -> (p.page() + 1) + " (" + percent(p.value()) + " %)").toList() + " of " + ink.size());
            Map<String, String> v = new TreeMap<>();                           // the sweep's own three pages: a page may differ from poppler alone
            pixels(pdf, src, doc, Conversion.convert(doc, "pdf", Map.<String, String>of()).bytes(), v);
            List<Segment> cuts = segments(pdf, src, doc, v, null);
            for (String k : List.of("cut", "mixed")) System.out.println(k + ", pages: " + cuts.stream().filter(s -> !(k.equals("cut") ? s.cut() : s.mixed()).isEmpty())
                    .sorted(Comparator.comparingInt((Segment s) -> -(k.equals("cut") ? s.cut() : s.mixed()).size())).limit(8).map(s -> (s.page() + 1) + " (" + (k.equals("cut") ? s.cut() : s.mixed()).size() + " of " + s.words() + "; poppler " + s.theirs()[0] + ", PDFBox " + s.theirs()[1] + ", the same " + s.theirs()[2] + ")").toList());
            System.out.println("words of ours alone: " + shape(cuts));
            if (arg("keep", null) instanceof String to) Files.write(Path.of(to, id + "-words.txt"), cuts.stream().map(s -> "page " + (s.page() + 1) + "\n  cut " + s.cut() + "\n  mixed " + s.mixed()).toList());
            browser(doc, Conversion.convert(doc, "epub", Map.<String, String>of()).bytes(), v, System.out);
            System.out.println("as the sweep measures: " + v);
            Set<Integer> worst = new LinkedHashSet<>();
            text.stream().limit(2).forEach(p -> worst.add(p.page()));
            if (Double.parseDouble(v.getOrDefault("web", "0")) > 1) worst.add(0);   // most often the cover
            cuts.stream().filter(c -> c.cut().size() > 2).max(Comparator.comparingInt(c -> c.cut().size())).ifPresent(c -> { worst.add(c.page()); seams(doc, c); });
            ink.stream().filter(q -> q.value() > 2).limit(2).forEach(p -> worst.add(p.page()));
            for (int i : worst) page(src, doc, r, i, st, pdf);
        }
    }

    /** What a step took over many documents: its seconds, and how often each method was found at work, innermost, or anywhere on the way. */
    static final class Sum { double seconds; int looks; final Map<String, Integer> inner = new HashMap<>(), way = new HashMap<>(); }
    static Map<String, Sum> sums;
    static void profiles(Path root, List<Path> docs) throws Exception {
        java.util.logging.LogManager.getLogManager().reset();
        PrintStream out = System.out;
        sums = new LinkedHashMap<>();
        Map<String, Double> cost = new HashMap<>();
        int pages = 0, n = 0, most = number("most", 150);
        for (Path p : docs) {
            String id = id(root, p);
            if (lot(id).equals("held")) continue;
            int count;
            try (PDDocument src = Loader.loadPDF(p.toFile())) { count = src.getNumberOfPages(); } catch (Exception e) { continue; }
            if (count > most) continue;
            double before = sums.values().stream().mapToDouble(s -> s.seconds).sum();
            System.setOut(new PrintStream(java.io.OutputStream.nullOutputStream()));
            try { profile(p.toFile()); } catch (Exception e) { } finally { System.setOut(out); }
            if (n == 0) { sums.values().forEach(s -> { s.seconds = 0; s.looks = 0; s.inner.clear(); s.way.clear(); }); n++; continue; }      // the first loads the classes
            cost.put(id + "  " + count + " p", sums.values().stream().mapToDouble(s -> s.seconds).sum() - before);
            pages += count;
            if (++n % 25 == 0) out.println("  " + n);
        }
        double all = sums.values().stream().mapToDouble(s -> s.seconds).sum();
        out.printf("%d documents, %d pages, %.0f s%n", n - 1, pages, all);
        for (var e : sums.entrySet()) {
            Sum s = e.getValue();
            out.printf("%n%-10s %6.0f s  %4.1f %%  %5.1f ms a page%n", e.getKey(), s.seconds, 100 * s.seconds / all, 1000 * s.seconds / Math.max(1, pages));
            out.println("  innermost   " + share(s.inner, s.looks, 14) + "\n  on the way  " + share(s.way, s.looks, 40));
        }
        out.println("\nmost of the time");
        cost.entrySet().stream().sorted((p, q) -> Double.compare(q.getValue(), p.getValue())).limit(15).forEach(e -> out.printf("  %s  %.1f s%n", e.getKey(), e.getValue()));
    }
    static String share(Map<String, Integer> m, int all, int most) {
        return String.join(", ", m.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(most).map(e -> e.getKey() + " " + Math.round(1000.0 * e.getValue() / Math.max(1, all)) / 10.0).toList());
    }

    interface Step { Object run() throws Exception; }
    /** The time of each step the sweep takes, and who was at work: the stacks of this thread and of its pieces' (JxParallel), looked at every 10 ms. */
    static void profile(File pdf) throws Exception {
        OCDDocument[] doc = new OCDDocument[1];
        byte[][] ocd = new byte[1][];
        try (PDDocument src = Loader.loadPDF(pdf)) {
            Map<String, Integer> pictures = new TreeMap<>();
            Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (var page : src.getPages()) if (page.getResources() != null) pictures(page.getResources(), pictures, seen, 0);
            System.out.println(src.getNumberOfPages() + " pages, " + pdf.length() / 1024 + " KB; pictures, in millions of pixels: "
                    + pictures.entrySet().stream().map(e -> e.getKey() + " " + e.getValue() / 1000.0).toList());
        }
        step("import", () -> doc[0] = PdfImporter.convert(pdf, new ConvertOptions()));
        if (doc[0] == null) return;
        step("markdown", () -> Conversion.convert(doc[0], "md", Map.<String, String>of()));
        step("ocd", () -> ocd[0] = Conversion.convert(doc[0], "ocd", Map.<String, String>of()).bytes());
        Path at = Files.createTempFile("sweep", ".ocd.epub");
        try {
            Files.write(at, ocd[0]);
            OCDDocument[] back = new OCDDocument[1];
            step("read", () -> back[0] = sugarcube.jexter.ocd.io.OCDReader.read(at.toFile()));
            step("ocd again", () -> Conversion.convert(back[0], "ocd", Map.<String, String>of()));
        } finally { Files.delete(at); }
        step("epub", () -> Conversion.convert(doc[0], "epub", Map.<String, String>of()));
        step("pdf", () -> Conversion.convert(doc[0], "pdf", Map.<String, String>of()));
        step("3 pages", () -> { for (int i : new int[] { 0, (doc[0].pageCount() - 1) / 2, doc[0].pageCount() - 1 }) OCDRenderer.render(doc[0].page(i), doc[0], 72, false); return null; });
    }
    /** Pixels by codec and colours of every picture drawn or not, each once, forms included. */
    static void pictures(org.apache.pdfbox.pdmodel.PDResources r, Map<String, Integer> sum, Set<Object> seen, int deep) {
        for (var n : r.getXObjectNames()) try {
            var x = r.getXObject(n);
            if (deep > 8 || !seen.add(x.getCOSObject())) continue;
            if (x instanceof org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject f && f.getResources() != null) pictures(f.getResources(), sum, seen, deep + 1);
            else if (x instanceof org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject i) {
                var filters = i.getCOSObject().getFilters();
                String how = filters == null ? "raw" : filters.toString().replaceAll("COS\\w+|[{}\\[\\];]|Decode", " ").trim().replaceAll("\\s+", "+"), colours;
                try { colours = i.isStencil() ? "stencil" : i.getColorSpace().getName() + i.getColorSpace().getNumberOfComponents(); } catch (Exception | Error e) { colours = "?"; }
                sum.merge(how + "/" + colours, (int) ((long) i.getWidth() * i.getHeight() / 1000), Integer::sum);
                sum.merge("count", 1000, Integer::sum);
            }
        } catch (Exception e) { sum.merge("unread", 1000, Integer::sum); }
    }
    static void step(String name, Step s) {
        Thread me = Thread.currentThread();
        Map<String, Integer> ours = new HashMap<>(), inner = new HashMap<>(), way = new HashMap<>();
        boolean[] over = { false };
        long t0 = System.nanoTime();
        Thread look = new Thread(() -> {
            while (!over[0]) {
                if (System.nanoTime() - t0 > number("limit", 120) * 1_000_000_000L) me.interrupt();     // it stops at its next checkpoint
                for (var t : Thread.getAllStackTraces().entrySet()) if (t.getKey() == me || t.getKey().getName().equals("jexter-piece")) {
                    StackTraceElement[] f = t.getValue();
                    if (f.length == 0 || f[0].getMethodName().equals("park")) continue;          // it waits for another's work
                    inner.merge(name(f[0]), 1, Integer::sum);
                    if (sums != null) {
                        Sum sum = sums.computeIfAbsent(name, k -> new Sum());
                        sum.looks++;
                        sum.inner.merge(name(f[0]), 1, Integer::sum);
                        Arrays.stream(f).filter(e -> e.getClassName().matches("(sugarcube|jj2000|org\\.apache|javax\\.imageio|java\\.util\\.zip|java\\.awt|java\\.util\\.regex)\\..*") && !e.getClassName().contains("$$")).map(PdfSweep::name).distinct().forEach(e -> sum.way.merge(e, 1, Integer::sum));
                    }
                    way.merge(String.join(" < ", Arrays.stream(f).filter(e -> e.getClassName().startsWith("sugarcube.")).limit(5).map(PdfSweep::name).toList()), 1, Integer::sum);
                    Arrays.stream(f).filter(e -> e.getClassName().startsWith("sugarcube.") || e.getClassName().startsWith("jj2000.")).findFirst().ifPresent(e -> ours.merge(name(e), 1, Integer::sum));
                }
                try { Thread.sleep(10); } catch (InterruptedException e) { return; }
            }
        });
        look.setDaemon(true);
        look.start();
        String failed = "";
        try { s.run(); } catch (Throwable e) { failed = "  " + e.getClass().getSimpleName() + where(e); }
        double seconds = (System.nanoTime() - t0) / 1e9;
        over[0] = true;
        Thread.interrupted();
        try { look.join(); } catch (InterruptedException ignored) {}
        if (sums != null) sums.computeIfAbsent(name, k -> new Sum()).seconds += seconds;
        System.out.printf("%-10s %6.1f s%s%n", name, seconds, failed);
        if (seconds > 1) System.out.println("    ours   " + most(ours) + "\n    inner  " + most(inner));
        if (seconds > 30) way.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(4).forEach(e -> System.out.println("    way    " + e.getValue() + " x " + e.getKey()));
    }
    static String name(StackTraceElement e) { return e.getClassName().replaceAll(".*\\.", "") + "." + e.getMethodName(); }
    static String most(Map<String, Integer> m) {
        int all = Math.max(1, m.values().stream().mapToInt(i -> i).sum());
        return String.join(", ", m.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(7).map(e -> e.getKey() + " " + 100 * e.getValue() / all + " %").toList());
    }

    /** The container by kind of member, and where writing it again says something else: attributes and figures, never text. */
    static void container(OCDDocument doc, File pdf) throws Exception {
        byte[] once = Conversion.convert(doc, "ocd", Map.<String, String>of()).bytes();
        Map<String, long[]> kinds = new TreeMap<>();
        Map<String, String> a = texts(once, kinds);
        System.out.println("container " + once.length / 1024 + " KB, PDF " + pdf.length() / 1024 + " KB: " + kinds.entrySet().stream()
                .map(e -> e.getKey() + " x" + e.getValue()[0] + " " + e.getValue()[1] / 1024 + " KB (" + e.getValue()[2] / 1024 + " inflated)").toList());
        Path at = Files.createTempFile("sweep", ".ocd.epub");
        Files.write(at, once);
        OCDDocument back = sugarcube.jexter.ocd.io.OCDReader.read(at.toFile());
        Files.delete(at);
        Map<String, String> b = texts(Conversion.convert(back, "ocd", Map.<String, String>of()).bytes(), new TreeMap<>());
        Map<String, Integer> moved = otherwise(a, b);
        if (!moved.isEmpty()) System.out.println("written again otherwise: " + moved.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(12).map(e -> "\n  " + e.getValue() + " x " + e.getKey()).reduce("", String::concat));
        for (int i = 0, said = 0; i < Math.min(doc.pageCount(), back.pageCount()) && said < 4; i++) {
            String p = words(doc, i), q = words(back, i);
            if (p.equals(q)) continue;
            said++;
            System.out.println("page " + (i + 1) + " read back: " + p.length() + " characters then " + q.length() + ", the same letters " + histogram(p).equals(histogram(q)) + ", paragraphs "
                    + doc.page(i).nodes().filter(OCDParagraph.class::isInstance).count() + " then " + back.page(i).nodes().filter(OCDParagraph.class::isInstance).count());
        }
    }
    /** Where two writings differ, as figures: the member's kind, the attribute, how many times. */
    static Map<String, Integer> otherwise(Map<String, String> a, Map<String, String> b) {
        Map<String, Integer> moved = new TreeMap<>();
        for (String k : a.keySet()) {
            if (a.get(k).equals(b.getOrDefault(k, ""))) continue;
            String[] x = a.get(k).split("(?=<)"), y = b.getOrDefault(k, "").split("(?=<)");
            String kind = k.replaceAll("\\d+", "N").replaceAll(".*/", "");
            if (x.length != y.length) moved.merge(kind + ": " + x.length + " elements, then " + y.length, 1, Integer::sum);
            for (int i = 0; i < Math.min(x.length, y.length); i++) if (!x[i].equals(y[i])) {
                Map<String, String> p = attributes(x[i]), q = attributes(y[i]);
                Set<String> names = new TreeSet<>(p.keySet());
                names.addAll(q.keySet());
                for (String n : names) if (!Objects.equals(p.get(n), q.get(n)))
                    moved.merge(kind + " " + x[i].split("[ >]")[0] + " " + n + ": " + shape(p.get(n), q.get(n)), 1, Integer::sum);
                if (p.equals(q)) {                                               // not in the tag: in what follows it. A style sheet quotes nothing
                    int c = 0;
                    while (c < Math.min(x[i].length(), y[i].length()) && x[i].charAt(c) == y[i].charAt(c)) c++;
                    moved.merge(kind + " " + x[i].split("[ >]")[0] + " content: " + (x[i].startsWith("<style") ? "« " + cssAt(x[i], c) + " » then « " + cssAt(y[i], c) + " »" : shape(x[i], y[i])), 1, Integer::sum);
                }
                if (x.length != y.length) break;                                 // what follows is only shifted
            }
        }
        return moved;
    }
    static Map<String, String> attributes(String tag) {
        Map<String, String> m = new TreeMap<>();
        var f = java.util.regex.Pattern.compile("([\\w:-]+)=\"([^\"]*)\"").matcher(tag);
        while (f.find()) m.put(f.group(1), f.group(2));
        return m;
    }
    static String cssAt(String s, int c) { return s.substring(Math.max(0, c - 50), Math.min(s.length(), c + 60)).replaceAll("\\s+", " "); }
    /** What differs, as figures: numbers as they are, characters as code points. */
    static String shape(String a, String b) {
        if (a == null || b == null) return a == null ? "none, then one" : "one, then none";
        int i = 0;
        while (i < Math.min(a.length(), b.length()) && a.charAt(i) == b.charAt(i)) i++;
        String p = a.substring(Math.max(0, i - 6), Math.min(a.length(), i + 10)), q = b.substring(Math.max(0, i - 6), Math.min(b.length(), i + 10));
        if ((p + q).matches("[-0-9., MLHVCQZ:]*")) return "« " + p + " » then « " + q + " »";
        return a.length() + " characters then " + b.length() + ", " + (i < a.length() ? String.format("U+%04X", a.codePointAt(i)) : "end") + " then " + (i < b.length() ? String.format("U+%04X", b.codePointAt(i)) : "end");
    }
    static Map<String, String> texts(byte[] zip, Map<String, long[]> kinds) throws IOException {
        Map<String, String> m = new TreeMap<>();
        Path at = Files.createTempFile("sweep", ".zip");
        Files.write(at, zip);
        try (var z = new java.util.zip.ZipFile(at.toFile())) {
            for (var e : Collections.list(z.entries())) {
                long[] k = kinds.computeIfAbsent(e.getName().contains("/images/") ? "images/*" + e.getName().replaceAll(".*(\\.\\w+)$", "$1") : e.getName().replaceAll("\\d+", "N").replaceAll(".*/", ""), x -> new long[3]);
                k[0]++; k[1] += e.getCompressedSize(); k[2] += e.getSize();
                if (e.getName().matches(".*\\.(xhtml|svg|json)")) m.put(e.getName(), new String(z.getInputStream(e).readAllBytes(), StandardCharsets.UTF_8));
            }
        } finally { Files.delete(at); }
        return m;
    }

    static void page(PDDocument src, OCDDocument doc, PDFRenderer r, int i, PDFTextStripper st, File pdf) throws Exception {
        var p = src.getPage(i);
        System.out.printf("### page %d  crop %s  rotate %d%n", i + 1, p.getCropBox(), p.getRotation());
        Map<String, Integer> ops = new TreeMap<>();
        try { for (Object t : new org.apache.pdfbox.pdfparser.PDFStreamParser(p).parse()) if (t instanceof org.apache.pdfbox.contentstream.operator.Operator o) ops.merge(o.getName(), 1, Integer::sum); } catch (IOException e) { System.out.println("stream: " + e.getClass().getSimpleName()); }
        System.out.println("operators " + ops);
        var res = p.getResources();
        if (res != null) {
            for (var n : res.getFontNames()) try {
                var f = res.getFont(n);
                System.out.println("font " + n.getName() + "  " + f.getSubType() + "  embedded " + f.isEmbedded() + "  ToUnicode " + f.getCOSObject().containsKey(org.apache.pdfbox.cos.COSName.TO_UNICODE)
                        + "  encoding " + (f.getCOSObject().getDictionaryObject(org.apache.pdfbox.cos.COSName.ENCODING) instanceof org.apache.pdfbox.cos.COSName e ? e.getName() : "own or none"));
            } catch (Exception e) { System.out.println("font " + n.getName() + "  " + e.getClass().getSimpleName()); }
            Map<String, Integer> same = new TreeMap<>();
            for (var n : res.getXObjectNames()) try {
                var d = (org.apache.pdfbox.cos.COSStream) res.getCOSObject().getCOSDictionary(org.apache.pdfbox.cos.COSName.XOBJECT).getDictionaryObject(n);
                same.merge("object " + d.getNameAsString(org.apache.pdfbox.cos.COSName.SUBTYPE) + "  filter " + (d.getDictionaryObject(org.apache.pdfbox.cos.COSName.FILTER) instanceof org.apache.pdfbox.cos.COSName f ? f.getName() : "several or none")
                        + Stream.of("SMask", "Mask", "ImageMask", "Decode", "Group", "OC", "Matrix").filter(k -> d.containsKey(org.apache.pdfbox.cos.COSName.getPDFName(k))).map(k -> " " + k).reduce("", String::concat), 1, Integer::sum);
            } catch (Exception e) { same.merge("object " + e.getClass().getSimpleName(), 1, Integer::sum); }
            for (var n : res.getExtGStateNames()) same.merge("state " + res.getExtGState(n).getCOSObject().entrySet().stream().filter(e -> List.of("BM", "ca", "CA", "SMask", "OPM").contains(e.getKey().getName()))
                    .map(e -> e.getKey().getName() + "=" + (e.getValue() instanceof org.apache.pdfbox.cos.COSNumber v ? "" + v.floatValue() : e.getValue() instanceof org.apache.pdfbox.cos.COSName v ? v.getName() : "...")).toList(), 1, Integer::sum);
            same.forEach((k, v) -> System.out.println(k + "  x" + v));
            for (var n : res.getColorSpaceNames()) try { System.out.println("colour " + n.getName() + "  " + res.getColorSpace(n).getName()); } catch (Exception e) { System.out.println("colour " + n.getName() + "  " + e.getClass().getSimpleName()); }
        }
        Map<String, Integer> kinds = new TreeMap<>();
        doc.page(i).nodes().forEach(n -> kinds.merge(n.getClass().getSimpleName() + (doc.hides(n) ? " hidden" : ""), 1, Integer::sum));
        System.out.println("model " + kinds);
        for (var n : doc.page(i).nodes().filter(sugarcube.jexter.ocd.model.OCDImage.class::isInstance).map(sugarcube.jexter.ocd.model.OCDImage.class::cast).toList()) {
            var pic = doc.image(n.resourceRef());
            var ink = n.ink();
            BufferedImage m = pic == null ? null : ImageIO.read(new java.io.ByteArrayInputStream(pic));
            System.out.printf(Locale.ROOT, "picture z %d  %s  drawn %.2f x %.2f at %.2f, %.2f  alpha %.2f  blend %b  clip %b%n", (long) n.z(), m == null ? "unread" : m.getWidth() + " x " + m.getHeight() + (m.getColorModel().hasAlpha() ? " with alpha" : "") + " mean " + mean(m, 0, 0, m.getWidth(), m.getHeight()),
                    ink.width(), ink.height(), ink.x(), ink.y(), n.alpha(), n.hasBlend(), n.clipId() != null);
        }
        // the letters: where PDFBox has them, and how far into the model they came
        int[] at = new int[3];
        var box = p.getCropBox();
        new PDFTextStripper() {
            @Override protected void processTextPosition(org.apache.pdfbox.text.TextPosition t) {
                int letters = (int) Objects.requireNonNullElse(t.getUnicode(), "").codePoints().filter(Character::isLetterOrDigit).count();
                float x = t.getTextMatrix().getTranslateX() + box.getLowerLeftX(), y = t.getTextMatrix().getTranslateY() + box.getLowerLeftY();
                at[0] += letters;
                if (!box.contains(x, y)) at[1] += letters;
                if (getGraphicsState().getTextState().getRenderingMode() == org.apache.pdfbox.pdmodel.graphics.state.RenderingMode.NEITHER) at[2] += letters;
            }
            { setStartPage(i + 1); setEndPage(i + 1); }
        }.getText(src);
        List<sugarcube.jexter.ocd.model.OCDText> all = doc.page(i).nodes().flatMap(n -> n.stream()).distinct().filter(sugarcube.jexter.ocd.model.OCDText.class::isInstance).map(sugarcube.jexter.ocd.model.OCDText.class::cast).toList();
        for (int j = 0, said = 0; j < all.size() && said < 8; j++) for (int k = 0; k < all.size(); k++) {
            var a = all.get(j);
            var b = all.get(k);
            if (k == j || a.z() >= b.z() || letters(a.text()) < 2 || !a.text().strip().equals(b.text().strip())) continue;
            double h = Math.max(0.1, a.ink().height()), dx = b.ink().x() - a.ink().x(), dy = b.ink().y() - a.ink().y();
            if (Math.hypot(dx, dy) > h) continue;
            said++;
            System.out.printf(Locale.ROOT, "drawn twice: %d letters, z %d then %d, moved %.2f, %.2f pt (height %.1f), same font %b, modes %d %d, alpha %.2f %.2f, fills %08x %08x, strokes %08x %08x, cmyk %s / %s, clips %s %s, blends %b %b, %s%n", letters(a.text()), (long) a.z(), (long) b.z(), dx, dy, h,
                    a.fontId().equals(b.fontId()), a.renderMode(), b.renderMode(), a.alpha(), b.alpha(), a.fill(), b.fill(), a.stroke(), b.stroke(), a.hasFill() ? a.fillCmyk() : a.strokeCmyk(), b.hasFill() ? b.fillCmyk() : b.strokeCmyk(), a.clipId(), b.clipId(), a.hasBlend(), b.hasBlend(), apart(a, b));
            break;
        }
        Map<String, Integer> echoes = new TreeMap<>();
        doc.page(i).nodes().filter(sugarcube.jexter.ocd.model.OCDEcho.class::isInstance).map(sugarcube.jexter.ocd.model.OCDEcho.class::cast).forEach(e -> {
            var of = e.of();
            double em = e.run().fontSize() * e.transform().scaleX(), away = of == null ? -1 : Math.hypot(e.transform().tx() - of.transform().tx(), e.transform().ty() - of.transform().ty());
            echoes.merge(String.format(Locale.ROOT, "%d letters, %.2f em aside, modes %d under %d, run hidden %b", e.run().count(), away / em, e.run().renderMode(), of == null ? -1 : of.renderMode(), of != null && (of.isInvisible() || of.alpha() == 0 || of.fill() >>> 24 == 0)), 1, Integer::sum);
        });
        if (!echoes.isEmpty()) System.out.println("echoes " + echoes.values().stream().mapToInt(x -> x).sum() + ": " + echoes.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(24).map(e -> "\n  " + e.getValue() + " x " + e.getKey()).reduce("", String::concat));
        StringBuilder runs = new StringBuilder(), read = new StringBuilder();
        doc.page(i).nodes().flatMap(n -> n.stream()).distinct().filter(sugarcube.jexter.ocd.model.OCDText.class::isInstance).forEach(n -> runs.append(OCDIndex.text(n)));
        read.append(words(doc, i));
        lost(src, doc, i);
        System.out.printf("letters: PDFBox %d (outside the crop box %d, invisible %d) · the model's runs %d · its paragraphs %d%n", at[0], at[1], at[2], letters(runs), letters(read));
        BufferedImage a = r.renderImage(i, 1f), b = OCDRenderer.render(doc.page(i), doc, 72, false), c = poppler(pdf, i + 1);
        if (c != null) System.out.printf("pixels: model-PDFBox %s, model-poppler %s, PDFBox-poppler %s%n", percent(differs(a, b)), percent(differs(b, c)), percent(differs(a, c)));
        // where: the page in 8 x 12 cells, the ones that differ, with what the model has there
        int cw = Math.max(1, a.getWidth() / 8), ch = Math.max(1, a.getHeight() / 12);
        List<String> cells = new ArrayList<>();
        for (int y = 0; y + ch <= Math.min(a.getHeight(), b.getHeight()); y += ch) for (int x = 0; x + cw <= Math.min(a.getWidth(), b.getWidth()); x += cw) {
            double d = differs(a.getSubimage(x, y, cw, ch), b.getSubimage(x, y, cw, ch));
            if (d > 2) cells.add(String.format(Locale.ROOT, "%d,%d %.0f%% (%s -> %s, poppler %s)", x, y, d, mean(a, x, y, cw, ch), mean(b, x, y, cw, ch),
                    c != null && x + cw <= c.getWidth() && y + ch <= c.getHeight() ? mean(c, x, y, cw, ch) : "-"));
        }
        if (!cells.isEmpty()) System.out.println("cells (x,y share, mean colour PDFBox -> ours): " + cells.stream().limit(8).toList() + (cells.size() > 8 ? " of " + cells.size() : ""));
    }
    /** What keeps two copies of one text from being one, as figures: the largest gap of a glyph's place, of the matrices, the glyphs of another number. */
    static String apart(sugarcube.jexter.ocd.model.OCDText a, sugarcube.jexter.ocd.model.OCDText b) {
        if (a.count() != b.count()) return "glyphs " + a.count() + " and " + b.count();
        double x = 0;
        int others = 0;
        for (int i = 0; i < a.count(); i++) { x = Math.max(x, Math.abs(a.glyphs().get(i).x() - b.glyphs().get(i).x())); if (a.glyphs().get(i).gid() != b.glyphs().get(i).gid()) others++; }
        var m = a.transform();
        var n = b.transform();
        double t = Math.max(Math.max(Math.abs(m.a() - n.a()), Math.abs(m.b() - n.b())), Math.max(Math.abs(m.c() - n.c()), Math.abs(m.d() - n.d())));
        return String.format(Locale.ROOT, "places %.4f, matrices %.4f, origins %.4f, sizes %.4f, other glyphs %d of %d", x, t, Math.hypot(m.tx() - n.tx(), m.ty() - n.ty()), Math.abs(a.fontSize() - b.fontSize()), others, a.count());
    }
    static long letters(CharSequence s) { return s.codePoints().filter(Character::isLetterOrDigit).count(); }
    static String mean(BufferedImage m, int x, int y, int w, int h) {
        long r = 0, g = 0, b = 0;
        for (int j = y; j < y + h; j++) for (int i = x; i < x + w; i++) { int p = m.getRGB(i, j); r += (p >> 16) & 255; g += (p >> 8) & 255; b += p & 255; }
        long n = (long) w * h;
        return String.format("%02x%02x%02x", r / n, g / n, b / n);
    }
    static String points(Map<Integer, Integer> m) {
        return m.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(16).map(e -> String.format("U+%04X x%d", e.getKey(), e.getValue())).toList() + " of " + m.values().stream().mapToInt(x -> x).sum();
    }

    // ── the report ──

    record Report(String text, int worse) {}

    static boolean failed(Map<String, String> r) { return List.of("error", "timeout", "died").contains(r.get("status")); }
    static double score(Map<String, String> r, String k) { String s = r.getOrDefault(k, ""); return s.isEmpty() ? Double.NaN : Double.parseDouble(s); }

    static Report report(String build, Map<String, Map<String, String>> now, Map<String, Map<String, String>> base, String baseName) {
        StringBuilder b = new StringBuilder("# Sweep of " + build + (base.isEmpty() ? "" : " against " + baseName) + "\n");
        int worse = 0;
        for (String lot : List.of("tune", "held")) {
            List<Map<String, String>> rows = now.values().stream().filter(r -> lot.equals(r.get("lot"))).toList();
            Map<String, Long> status = new TreeMap<>();
            rows.forEach(r -> status.merge(r.get("status"), 1L, Long::sum));
            b.append("\n## ").append(lot.equals("tune") ? "Tune" : "Held out (totals only)").append(": ").append(rows.size()).append(" documents, ").append(status).append("\n");
            for (String k : List.of("seconds", "lost", "added", "model", "pdf", "blind", "shared", "trip", "drift", "cut", "mixed", "split", "joined", "hmiss", "hfalse", "marks", "web", "fixed", "size")) {
                double[] s = rows.stream().filter(r -> "ok".equals(r.get("status"))).mapToDouble(r -> score(r, k)).filter(d -> !Double.isNaN(d)).sorted().toArray();
                if (s.length > 0) b.append(String.format(Locale.ROOT, "%-8s mean %.2f  median %.2f  p90 %.2f  max %.2f  (%d)%n", k, Arrays.stream(s).average().orElse(0), s[s.length / 2], s[(int) (s.length * 0.9)], s[s.length - 1], s.length));
            }
            List<String> down = new ArrayList<>(), up = new ArrayList<>(), moved = new ArrayList<>();
            int compared = 0;
            for (var r : rows) {
                var was = base.get(r.get("id"));
                if (was == null) continue;
                compared++;
                StringJoiner bad = new StringJoiner(", "), good = new StringJoiner(", "), other = new StringJoiner(", ");
                if (failed(r) != failed(was)) (failed(r) ? bad : good).add(was.get("status") + " -> " + r.get("status"));
                for (String k : SCORES) { double d = score(r, k) - score(was, k); if (d > WORSE && !(List.of("model", "pdf").contains(k) && score(r, "blind") - score(was, "blind") <= WORSE)) bad.add(k + " " + was.get(k) + " -> " + r.get(k)); else if (d < -WORSE) good.add(k + " " + was.get(k) + " -> " + r.get(k)); }
                for (String k : List.of("heads", "rows", "items", "figures", "words")) if (!failed(r) && !failed(was) && !Objects.equals(r.get(k), was.get(k))) other.add(k + " " + was.get(k) + " -> " + r.get(k));
                if (bad.length() > 0) down.add(r.get("id") + "  " + bad);
                if (good.length() > 0) up.add(r.get("id") + "  " + good);
                if (other.length() > 0) moved.add(r.get("id") + "  " + other);
            }
            worse += down.size();
            if (!base.isEmpty()) {
                b.append("\nAgainst the base, ").append(compared).append(" compared: ").append(down.size()).append(" worse, ").append(up.size()).append(" better, ").append(moved.size()).append(" read differently\n");
                if (lot.equals("held")) list(b, "Worse, in what", down.stream().map(d -> d.substring(d.indexOf("  ")).strip()).toList());    // what moved, not where
                if (lot.equals("tune")) { list(b, "Worse", down); list(b, "Better", up); list(b, "Read differently", moved); }
            }
            if (lot.equals("held")) {                                           // the step alone: where, never on which
                list(b, "Failures, by step", rows.stream().filter(r -> "error".equals(r.get("status"))).map(r -> r.getOrDefault("error", "").split(" at ")[0]).sorted().toList());
                continue;
            }
            Map<String, List<String>> families = new HashMap<>();
            rows.stream().filter(PdfSweep::failed).forEach(r -> families.computeIfAbsent(r.get("status").equals("error") ? r.get("error") : r.get("status"), k -> new ArrayList<>()).add(r.get("id")));
            list(b, "Failures, by where", families.entrySet().stream().sorted((x, y) -> y.getValue().size() - x.getValue().size()).map(e -> e.getValue().size() + " x " + e.getKey() + "  " + e.getValue().stream().limit(5).toList()).toList());
            Map<String, List<String>> drifts = new HashMap<>();
            rows.stream().filter(r -> r.getOrDefault("error", "").startsWith("drift")).forEach(r -> drifts.computeIfAbsent(r.get("error"), k -> new ArrayList<>()).add(r.get("id")));
            list(b, "Written again otherwise, by member", drifts.entrySet().stream().sorted((x, y) -> y.getValue().size() - x.getValue().size()).map(e -> e.getValue().size() + " x " + e.getKey() + "  " + e.getValue().stream().limit(5).toList()).toList());
            list(b, "Highest trip", rows.stream().filter(r -> score(r, "trip") > 0.05).sorted(Comparator.comparingDouble((Map<String, String> r) -> -score(r, "trip"))).limit(8).map(r -> r.get("id") + "  " + r.get("trip") + " %  " + r.get("pages") + " p").toList());
            for (String k : List.of("lost", "added", "model", "pdf", "blind", "shared", "cut", "mixed", "split", "joined", "hmiss", "hfalse", "marks", "web", "fixed"))
                list(b, "Highest " + k, rows.stream().filter(r -> score(r, k) > 1 && !(List.of("model", "pdf").contains(k) && score(r, "blind") <= 1)).sorted(Comparator.comparingDouble((Map<String, String> r) -> -score(r, k))).limit(8).map(r -> r.get("id") + "  " + r.get(k) + " %  " + r.get("pages") + " p").toList());
            list(b, "Heaviest container", rows.stream().filter(r -> score(r, "size") > 300).sorted(Comparator.comparingDouble((Map<String, String> r) -> -score(r, "size"))).limit(8).map(r -> r.get("id") + "  " + r.get("size") + " %  " + r.get("pages") + " p").toList());
            list(b, "Slowest", rows.stream().filter(r -> score(r, "seconds") > 60).sorted(Comparator.comparingDouble((Map<String, String> r) -> -score(r, "seconds"))).limit(8).map(r -> r.get("id") + "  " + r.get("seconds") + " s  " + r.get("pages") + " p").toList());
        }
        return new Report(b.toString(), worse);
    }
    static void list(StringBuilder b, String title, List<String> lines) {
        if (lines.isEmpty()) return;
        b.append("\n### ").append(title).append("\n");
        lines.stream().limit(20).forEach(l -> b.append("- ").append(l).append("\n"));
        if (lines.size() > 20) b.append("- … ").append(lines.size() - 20).append(" more\n");
    }

    // ── the CSV ──

    static String quote(String s) { return s.matches("[^,\"\\r\\n]*") ? s : "\"" + s.replace("\"", "\"\"") + "\""; }
    static List<String> split(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        boolean in = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') { if (in && i + 1 < line.length() && line.charAt(i + 1) == '"') { b.append('"'); i++; } else in = !in; }
            else if (c == ',' && !in) { out.add(b.toString()); b.setLength(0); }
            else b.append(c);
        }
        out.add(b.toString());
        return out;
    }
    /** The lines of a run by id; a line cut short by a stopped run is left out, and measured again. */
    static Map<String, Map<String, String>> read(Path csv) throws IOException {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        if (!Files.exists(csv)) return out;
        List<String> columns = COLUMNS;                                        // its own: a run of an older sweep measured less
        for (String l : Files.readAllLines(csv, StandardCharsets.UTF_8)) {
            List<String> c = split(l);
            if (c.get(0).equals("id")) columns = c;
            if (c.size() != columns.size() || c.get(0).equals("id")) continue;
            Map<String, String> r = new HashMap<>();
            for (int i = 0; i < c.size(); i++) r.put(columns.get(i), c.get(i));
            out.put(c.get(0), r);
        }
        return out;
    }
}
