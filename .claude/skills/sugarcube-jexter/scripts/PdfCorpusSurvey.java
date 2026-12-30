/*
 * PdfCorpusSurvey — a map of a folder of PDFs: one CSV line a file, figures only (no text, no title), and the
 * family each file belongs to, so a corpus can be sorted and sampled for the gates and the benches.
 *
 *   java -Xmx4g -cp "lib/*" .claude/skills/sugarcube-jexter/scripts/PdfCorpusSurvey.java <folder> <survey.csv> [--excerpt=800]
 *
 * --excerpt=N adds two columns: the title the file declares and N characters of its sampled text, whitespace
 * folded — half from its start (the title page), half from its middle (the body: a cover says little) — what a person, or a model, needs to sort the files by what they ARE (a novel, a manual,
 * a score, a thesis). Without it the CSV holds figures only. With it the CSV carries the documents' words:
 * it stays with whoever owns them, never in a repository.
 *
 * The families, first match wins:
 *   broken     PDFBox cannot open it (the error is in the line), or it took more than two minutes
 *   encrypted  it needs a password to open
 *   scan       its pages are one picture each, with no text
 *   scan-ocr   one picture a page, with invisible text over it (a recognized scan)
 *   form       it has AcroForm fields
 *   latex      made by pdfTeX, LuaTeX or XeTeX, or set in TeX's fonts
 *   layout     made by a page-layout program (InDesign, QuarkXPress, Scribus, Affinity)
 *   office     made by an office suite (Word, LibreOffice, PowerPoint, Pages, Google Docs…)
 *   other      everything else
 * Beside the family, flags that cut across it: tagged (a structure tree), outline (bookmarks), huge (over
 * 500 pages or 200 MB). Everything is read on up to ten pages spread through the file, the first and the
 * last among them (three were too few: a figure and an index said nothing of the language). The language is guessed from the sample's common words (fr, de, en, it, es) and never stored.
 *
 * Resumable: a file already in the CSV is skipped, so a cut run is continued by running it again; a file found
 * broken is surveyed again (its line is taken out first), so a run's bad verdicts never stick. A summary
 * by family is printed at the end, and written beside the CSV (<survey>.summary.txt).
 */
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.text.SetTextRenderingMode;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public class PdfCorpusSurvey {

    static final List<String> FIGURES = List.of("file", "family", "bytes", "pages", "version", "producer", "creator", "tagged", "outline",
            "fields", "huge", "visibleChars", "invisibleChars", "pictures", "pagePictures", "fonts", "texFonts", "lang", "seconds", "error");
    static String[] COLUMNS = FIGURES.toArray(String[]::new);
    static int excerpt;   // characters of text kept a file; 0 = figures only

    static final Pattern TEX = Pattern.compile("(?i).*(pdftex|luatex|xetex|dvipdf|latex|tex live|miktex).*");
    static final Pattern TEX_FONT = Pattern.compile("(?i)(.*\\+)?(cm[a-z]{1,5}\\d+|lm[a-z]+\\d*|sfrm\\d+|msbm\\d+|msam\\d+|eufm\\d+|latinmodern.*)");
    static final Pattern LAYOUT = Pattern.compile("(?i).*(indesign|quark|xpress|scribus|affinity publisher|pagemaker|framemaker).*");
    static final Pattern OFFICE = Pattern.compile("(?i).*(word|libreoffice|openoffice|powerpoint|excel|pages|keynote|google docs|wps|onlyoffice|writer).*");
    static final Map<String, Set<String>> COMMON = Map.of(
            "fr", Set.of("le", "la", "les", "des", "est", "et", "une", "dans", "pour", "que", "qui", "du"),
            "de", Set.of("der", "die", "das", "und", "ist", "nicht", "mit", "den", "ein", "eine", "zu", "von"),
            "en", Set.of("the", "and", "of", "to", "is", "in", "that", "for", "with", "this", "are", "be"),
            "it", Set.of("il", "di", "che", "è", "la", "per", "non", "una", "sono", "del", "della", "gli"),
            "es", Set.of("el", "los", "las", "que", "y", "en", "por", "una", "con", "para", "del", "es"));

    public static void main(String[] args) throws Exception {
        List<String> pos = new ArrayList<>();
        for (String a : args) {
            if (a.startsWith("--excerpt=")) excerpt = Integer.parseInt(a.substring(10));
            else pos.add(a);
        }
        if (pos.size() != 2) { System.err.println("usage: PdfCorpusSurvey <folder> <survey.csv> [--excerpt=800]"); System.exit(2); }
        if (excerpt > 0) {
            List<String> c = new ArrayList<>(FIGURES);
            c.addAll(List.of("title", "excerpt"));
            COLUMNS = c.toArray(String[]::new);
        }
        Path root = Path.of(pos.get(0)).toAbsolutePath(), csv = Path.of(pos.get(1)).toAbsolutePath();
        var log = java.util.logging.Logger.getLogger("");                  // PDFBox's complaints about a file are its business
        log.setLevel(java.util.logging.Level.OFF);
        for (var h : log.getHandlers()) h.setLevel(java.util.logging.Level.OFF);

        Set<String> done = new HashSet<>();
        if (Files.isRegularFile(csv)) {                                     // keep what was read, survey the broken again
            List<String> kept = new ArrayList<>();
            for (String l : Files.readAllLines(csv, StandardCharsets.UTF_8)) {
                List<String> c = split(l);
                if (!kept.isEmpty() && c.size() > 1 && c.get(1).equals("broken")) continue;
                kept.add(l);
                if (kept.size() > 1) done.add(c.get(0));
            }
            Files.write(csv, kept, StandardCharsets.UTF_8);
        }
        List<Path> files;
        try (Stream<Path> s = Files.walk(root)) {
            files = s.filter(p -> Files.isRegularFile(p) && p.toString().toLowerCase(Locale.ROOT).endsWith(".pdf"))
                     .filter(p -> !done.contains(rel(root, p))).sorted().toList();
        }
        System.out.printf("%d PDF to survey (%d already in %s)%n", files.size(), done.size(), csv.getFileName());

        boolean header = !Files.isRegularFile(csv) || Files.size(csv) == 0;
        int threads = Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() - 1));
        // A file gets two minutes from the moment its reading starts. Past them it is broken, its line is written
        // and a fresh worker takes its place: an interrupt stops a read, not a parser looping on the CPU, so the
        // stuck worker is abandoned (a daemon), never waited for — before, a few such files froze the whole run.
        ExecutorService pool = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });
        ScheduledExecutorService clock = Executors.newScheduledThreadPool(1, r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });
        Semaphore slots = new Semaphore(threads);
        BlockingQueue<String> lines = new LinkedBlockingQueue<>();
        Map<Path, Long> running = new ConcurrentHashMap<>();
        long t0 = System.nanoTime();
        java.util.concurrent.atomic.AtomicInteger written = new java.util.concurrent.atomic.AtomicInteger();
        ScheduledFuture<?> beat = clock.scheduleAtFixedRate(() -> {           // every 30 s: where the run stands
            double s = (System.nanoTime() - t0) / 1e9;
            int n = written.get();
            var longest = running.entrySet().stream().min(Map.Entry.comparingByValue()).orElse(null);
            System.out.printf("  %d / %d  (%.0f min, about %s left)%s%n", n, files.size(), s / 60,
                    n == 0 ? "?" : String.format("%.0f min", s / n * (files.size() - n) / 60),
                    longest == null ? "" : String.format("  - longest now: %s, %.0f s", rel(root, longest.getKey()), (System.nanoTime() - longest.getValue()) / 1e9));
        }, 30, 30, TimeUnit.SECONDS);
        Thread feeder = new Thread(() -> {
            try {
                for (Path p : files) {
                    slots.acquire();
                    java.util.concurrent.atomic.AtomicBoolean over = new java.util.concurrent.atomic.AtomicBoolean();
                    pool.submit(() -> {
                        running.put(p, System.nanoTime());
                        Thread worker = Thread.currentThread();
                        ScheduledFuture<?> limit = clock.schedule(() -> {
                            if (over.compareAndSet(false, true)) {
                                worker.interrupt();
                                lines.add(row(rel(root, p), "broken", Map.of("error", "over 120 s")));
                                running.remove(p);
                                slots.release();
                            }
                        }, 120, TimeUnit.SECONDS);
                        String l;
                        try { l = line(root, p); }
                        catch (Throwable e) { l = row(rel(root, p), "broken", Map.of("error", String.valueOf(e))); }
                        limit.cancel(false);
                        if (over.compareAndSet(false, true)) { lines.add(l); running.remove(p); slots.release(); }
                    });
                }
            } catch (InterruptedException ignored) {}
        });
        feeder.setDaemon(true);
        feeder.start();
        try (BufferedWriter out = Files.newBufferedWriter(csv, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            if (header) { out.write(String.join(",", COLUMNS)); out.newLine(); }
            for (int i = 1; i <= files.size(); i++) {
                out.write(lines.take());
                out.newLine();
                written.set(i);
                if (i % 20 == 0) out.flush();
            }
        } finally {
            beat.cancel(false);
            pool.shutdownNow();
            clock.shutdownNow();
        }
        System.out.printf("  %d / %d  (%.0f min)%n", files.size(), files.size(), (System.nanoTime() - t0) / 60e9);
        summary(csv);
    }

    /** One file's line: everything read in one opening, the family last. */
    static String line(Path root, Path p) {
        long t0 = System.nanoTime();
        Map<String, String> v = new HashMap<>();
        String family;
        try (PDDocument d = Loader.loadPDF(p.toFile())) {
            int pages = d.getNumberOfPages();
            var info = d.getDocumentInformation();
            String producer = clean(info.getProducer()), creator = clean(info.getCreator());
            var cat = d.getDocumentCatalog();
            int fields = cat.getAcroForm() == null ? 0 : cat.getAcroForm().getFields().size();
            boolean tagged = cat.getStructureTreeRoot() != null;
            long bytes = Files.size(p);
            v.put("bytes", String.valueOf(bytes));
            v.put("pages", String.valueOf(pages));
            v.put("version", String.valueOf(d.getVersion()));
            v.put("producer", producer);
            v.put("creator", creator);
            v.put("tagged", tagged ? "1" : "0");
            v.put("outline", cat.getDocumentOutline() != null && cat.getDocumentOutline().getFirstChild() != null ? "1" : "0");
            v.put("fields", String.valueOf(fields));
            v.put("huge", pages > 500 || bytes > 200L << 20 ? "1" : "0");

            // fonts and pictures on up to ten pages spread through the document
            Set<String> fonts = new TreeSet<>();
            int pictures = 0, pagePictures = 0, looked = 0;
            for (int i : spread(pages, 10)) {
                PDPage page = d.getPage(i);
                looked++;
                PDResources res = page.getResources();
                if (res == null) continue;
                for (COSName n : res.getFontNames()) {
                    try { PDFont f = res.getFont(n); if (f != null && f.getName() != null) fonts.add(f.getName()); } catch (IOException ignored) {}
                }
                double pw = page.getMediaBox().getWidth(), ph = page.getMediaBox().getHeight();
                for (COSName n : res.getXObjectNames()) {
                    PDXObject x;
                    try { x = res.getXObject(n); } catch (IOException e) { continue; }
                    if (!(x instanceof PDImageXObject im)) continue;
                    pictures++;
                    double dpi = im.getWidth() / (pw / 72);
                    double ratio = (im.getWidth() / (double) im.getHeight()) / (pw / ph);
                    if (dpi >= 100 && Math.abs(ratio - 1) < 0.08) pagePictures++;  // a picture the shape of the page: a scan's
                }
            }
            long texFonts = fonts.stream().filter(f -> TEX_FONT.matcher(f).matches()).count();
            v.put("pictures", String.valueOf(pictures));
            v.put("pagePictures", String.valueOf(pagePictures));
            v.put("fonts", String.valueOf(fonts.size()));
            v.put("texFonts", String.valueOf(texFonts));

            // text on the same pages: visible and invisible characters, and the language
            Counter counter = new Counter();
            StringBuilder sample = new StringBuilder();
            for (int i : spread(pages, 10)) {
                counter.setStartPage(i + 1);
                counter.setEndPage(i + 1);
                sample.append(counter.getText(d)).append(' ');
            }
            v.put("visibleChars", String.valueOf(counter.visible));
            v.put("invisibleChars", String.valueOf(counter.invisible));
            v.put("lang", lang(sample.toString()));
            if (excerpt > 0) {
                v.put("title", clean(info.getTitle()));
                String t = sample.toString().replaceAll("\\s+", " ").strip();
                int half = excerpt / 2, mid = Math.max(half, t.length() / 2 - half / 2);
                v.put("excerpt", t.length() <= excerpt ? t : t.substring(0, half) + " [...] " + t.substring(mid, Math.min(t.length(), mid + half)));
            }

            String made = producer + " " + creator;
            boolean scanned = looked > 0 && pagePictures * 2 >= looked;
            if (scanned && counter.visible < 50) family = counter.invisible > 0 ? "scan-ocr" : "scan";
            else if (fields > 0) family = "form";
            else if (TEX.matcher(made).matches() || texFonts > 0) family = "latex";
            else if (LAYOUT.matcher(made).matches()) family = "layout";
            else if (OFFICE.matcher(made).matches()) family = "office";
            else family = "other";
        } catch (InvalidPasswordException e) {
            family = "encrypted";
        } catch (Throwable e) {                                              // an OutOfMemoryError is a verdict on the file too
            family = "broken";
            v.put("error", Thread.currentThread().isInterrupted() || e instanceof java.nio.channels.ClosedByInterruptException
                    ? "over 120 s" : e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        v.put("seconds", String.format(Locale.ROOT, "%.1f", (System.nanoTime() - t0) / 1e9));
        return row(rel(root, p), family, v);
    }

    /** Counts the characters a page paints and those it hides (render mode 3: a scan's recognized text). */
    static final class Counter extends PDFTextStripper {
        long visible, invisible;

        Counter() { super(); addOperator(new SetTextRenderingMode(this)); }

        @Override protected void processTextPosition(TextPosition t) {
            RenderingMode m = getGraphicsState().getTextState().getRenderingMode();
            if (m == RenderingMode.NEITHER) invisible++;
            else if (!t.getUnicode().isBlank()) visible++;
            super.processTextPosition(t);
        }
    }

    /** {@code n} page indexes spread evenly through the document, the first and the last among them. */
    static int[] spread(int pages, int n) {
        if (pages <= 0) return new int[0];
        if (pages <= n) return java.util.stream.IntStream.range(0, pages).toArray();
        return java.util.stream.IntStream.range(0, n).map(i -> (int) Math.round(i * (pages - 1) / (double) (n - 1))).distinct().toArray();
    }

    static String lang(String text) {
        Map<String, Integer> score = new HashMap<>();
        for (String w : text.toLowerCase(Locale.ROOT).split("[^\\p{L}]+"))
            for (var e : COMMON.entrySet()) if (e.getValue().contains(w)) score.merge(e.getKey(), 1, Integer::sum);
        List<Map.Entry<String, Integer>> best = score.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).toList();
        if (best.isEmpty() || best.get(0).getValue() < 5) return "";
        // a clear winner only: Latin's « et », « in » are French and English words too
        return best.size() == 1 || best.get(0).getValue() >= 2 * best.get(1).getValue() ? best.get(0).getKey() : "";
    }

    static String row(String file, String family, Map<String, String> v) {
        StringJoiner j = new StringJoiner(",");
        for (String c : COLUMNS) j.add(quote(c.equals("file") ? file : c.equals("family") ? family : v.getOrDefault(c, "")));
        return j.toString();
    }

    static String rel(Path root, Path p) { return root.relativize(p).toString().replace('\\', '/'); }

    static String clean(String s) { return s == null ? "" : s.replaceAll("[\\r\\n\\t]+", " ").strip(); }

    static String quote(String s) { return s.matches("[^,\"\\r\\n]*") ? s : "\"" + s.replace("\"", "\"\"") + "\""; }

    /** The first column of a CSV line, unquoted. */
    static String unquote(String line) {
        if (!line.startsWith("\"")) { int c = line.indexOf(','); return c < 0 ? line : line.substring(0, c); }
        StringBuilder b = new StringBuilder();
        for (int i = 1; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') { if (i + 1 < line.length() && line.charAt(i + 1) == '"') { b.append('"'); i++; } else break; }
            else b.append(c);
        }
        return b.toString();
    }

    /** Families, their files, pages and gigabytes; the flags; the twenty most frequent producers. */
    static void summary(Path csv) throws IOException {
        Map<String, long[]> families = new TreeMap<>();
        Map<String, Integer> producers = new HashMap<>();
        long[] flags = new long[3];
        List<String> lines = Files.readAllLines(csv, StandardCharsets.UTF_8);
        for (String l : lines.subList(1, lines.size())) {
            List<String> c = split(l);
            if (c.size() < COLUMNS.length) continue;
            long[] f = families.computeIfAbsent(c.get(1), k -> new long[3]);
            f[0]++;
            f[1] += c.get(3).isEmpty() ? 0 : Long.parseLong(c.get(3));
            f[2] += c.get(2).isEmpty() ? 0 : Long.parseLong(c.get(2));
            if (c.get(7).equals("1")) flags[0]++;
            if (c.get(8).equals("1")) flags[1]++;
            if (c.get(10).equals("1")) flags[2]++;
            String prod = c.get(5).isEmpty() ? "(none)" : c.get(5).replaceAll("[\\d.]+", "").strip();
            producers.merge(prod, 1, Integer::sum);
        }
        StringBuilder s = new StringBuilder(String.format("%-10s %7s %9s %8s%n", "family", "files", "pages", "GB"));
        families.forEach((k, f) -> s.append(String.format(Locale.ROOT, "%-10s %7d %9d %8.1f%n", k, f[0], f[1], f[2] / 1e9)));
        s.append(String.format("%ntagged %d, outline %d, huge %d%n%nproducers (versions folded):%n", flags[0], flags[1], flags[2]));
        producers.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(20)
                 .forEach(e -> s.append(String.format("  %5d  %s%n", e.getValue(), e.getKey())));
        System.out.println();
        System.out.print(s);
        Files.writeString(Path.of(csv + ".summary.txt"), s);
    }

    static List<String> split(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (q) { if (c == '"') { if (i + 1 < line.length() && line.charAt(i + 1) == '"') { b.append('"'); i++; } else q = false; } else b.append(c); }
            else if (c == '"') q = true;
            else if (c == ',') { out.add(b.toString()); b.setLength(0); }
            else b.append(c);
        }
        out.add(b.toString());
        return out;
    }
}
