---
name: "sugarcube-jexter"
description: "How to work on Sugarcube jexter, the document engine built on one model, OCD (PDF, pictures and OCD-EPUB in; PDF, PDF/UA, EPUB, HTML, SVG, Markdown out; PDFBox 3, JDK 25). Set up a JDK, reproduce the CI gate, run the command line, the applications and the gates; find where a divergence comes from; compare pixels and text with PDFBox, poppler and MuPDF; measure on real PDFs (the sweep); test Prism in Chromium; the traps already paid for in the engine and in the client; the release. Use when changing jexter, the OCD model, the analysis, a writer, a Jx* or OCD* class, Prism, or for any question of fidelity, round trip or release. Lives in the repository, updated by commit."
---

# jexter — development + fidelity workflow

The card, **`AGENTS.md`**, and the documents under **`doc/`** say what the project is. This skill says how to work on it: procedures and traps. The source decides when they
disagree.

> **PUBLIC REPOSITORY.** No customer document, name, contact or price, no private host, service or repository, no market note: not in code, docs, commit messages or here. A
> case is named by what it shows (« a press cover »).

For any **Prism / client** task, read **`references/ui-seam.md`** first. Before touching the
**container**, read **`references/ocd-container.md`**.

## Already built — look here before writing a harness

A session once set out to build "a renderer to compare PDF outputs visually": it existed, but its
documented command had rotted. **If a command below fails, fix the command, never replace the tool.**
Paths under `scripts/` and `references/` are relative to this skill's folder,
`.claude/skills/sugarcube-jexter/`.

| you want to… | it exists |
|---|---|
| every functional gate over the fixture corpus — what CI runs | `node nimbus-jexter.cjs --run=test` → `test/Gates.java` |
| which container member drifted, in context | `test/ContainerDiff.java` |
| a candidate against the PDFBox reference, pixel for pixel, with a heatmap | `scripts/compare.py` (+ `RenderPdf.java`, `RenderOcd.java`, `render_html.py`) |
| raster the MODEL, from a PDF or an `.ocd.epub` | `scripts/RenderOcd.java` |
| text read-out vs PDFBox's extractor: characters lost AND invented | `scripts/TextFid.java` |
| links, fields, annotations, layers, outline across a trip | `scripts/Rich.java` + the `rich` fixture |
| a batch: source vs an earlier output vs new, poppler + MuPDF, per page | `scripts/batch_score.py` |
| the real Prism in Chromium against the real engine | `scripts/bench/` (`prism_bench.mjs` + the scenarios, its `README.md`) |
| one container page in a real browser, overlaid on the reference | `scripts/ocd_page_bench.mjs` |
| model / source probes: fonts, glyphs in a band, images, colours, placement | `FontProbe` · `OcdFontProbe` · `MapProbe` · `GlyphDump` · `DrawProbe` · `AreaProbe` · `ImgProbe` · `ColorProbe` · `PlaceProbe` |
| PNG predictor rows of every image (Up/Average/Paeth → exit 1) | `scripts/predictor_rows.py` |
| the engine measured over a library of real PDFs, no model, against the build last accepted: crashes, hangs, text lost, pixels (PDFBox and poppler), the container and the fixed EPUB in a real browser, words glued or cut, what the structure became | `node nimbus-jexter.cjs --run=sweep` → `scripts/PdfSweep.java` (its header; the loop: § 4) |
| a folder of PDFs mapped before it is sampled: one CSV line a file (figures only), its family — scan, scan-ocr, form, latex, layout, office, broken… — and a summary; resumable | `scripts/PdfCorpusSurvey.java` (its header) |
| the reflow against a model's, page by page: words lost or changed, order, headings, tables, formulas, tokens and seconds; a model's answer aligned on the text layer (the chain's step 3, prototyped) | `scripts/ReflowBench.java` (its header; answers recorded, replayed for free; arms `engine`, `image`, `aligned`, `formulas` — the engine's own `assist.FormulaPass` on the aiview arm's RECORDED answer (same question, same key: `--replay` measures it for free; it prints each refusal and keeps them in `html/<page>.formulas.<model>.refused.txt`), and `aiview` / `aiview-crops`: the AI view in, a tree over ids out, read back with the page's own words — the view of each page is kept as `html/<page>.aiview.txt`, each block marked with the engine's decision, `=` given (held by the bench) or `~` a guess; a page wholly given is not asked; a ref names a word range `b7.2:3-9` or a run of lines `b7.2-5`, an answer that starts over after a line of prose is read from its last tree, and a view line ends where a run drops to a lower baseline (a table's column had come as one line); `align()` and `tree()` are gated by ALIGN, compiled in the gate's JVM). With a model: `node nimbus-jexter.cjs --run=reflow-bench --arms=engine,aiview,aiview-crops` — the jar first, the key « jexter-bench » from the Nimbus vault (`--key` asks it once, hidden, and keeps it), every other flag passed through. The scan is read by the OCR engine `JEXTER_OCR` binds; an engine that reads no word leaves the scan OUT of the scores and the bench prints what the import said (a 0 % in every arm, the engine's own included, was once a failing engine, its warning hidden by the bench's quiet logging) |
| a tagged PDF judged by veraPDF (PDF/UA-1), the rules failed with their clauses | the greenfield CLI from Maven Central (reachable from the sandbox; GitHub's API is not): `curl -O https://repo1.maven.org/maven2/org/verapdf/apps/greenfield-apps/1.28.2/greenfield-apps-1.28.2.jar`, then `java -cp greenfield-apps-1.28.2.jar org.verapdf.apps.GreenfieldCliWrapper --flavour ua1 --format json a.pdf b.pdf …` (`report.jobs[].validationResult.details.ruleSummaries`: clause, test, failed checks). Not in CI — gate UA holds the structure, veraPDF the standard: run it on the corpus (`--tagged=true` on every `target/corpus` PDF) after any change to `PdfTags` |
| an EPUB judged by DAISY Ace (axe in Chromium + the EPUB Accessibility metadata) | `npm i -g @daisy/ace`; as root the default Electron runner dies (« Running as root without --no-sandbox »): run the Puppeteer one, `PUPPETEER_EXECUTABLE_PATH=/usr/bin/google-chrome node "$(npm root -g)/@daisy/ace/bin/ace-puppeteer.js" -f -s -o <dir> book.epub`, then read `<dir>/report.json` (`assertions[].assertions[]`: impact, title, the member). Not in CI — gate FIXED holds the markup, Ace the checker's verdict: run it on GeoTopo and multicolumn after any change to `TextLayer` or the fixed package |
| one gate on a few fixtures, fast (~15 s, not the 1.5 min of the whole run): a scratch `One.java` in the default package that calls `Fixtures.write` then `Gates.main` on the names asked, compiled into `target/test-classes` | not committed — write it when needed (a `java Foo.java` cannot reach the package-private `Fixtures`) |

## 1 · Setup (the sandbox ships a JRE only)

```bash
bash scripts/setup.sh      # JDK 25 + python libs + qpdf/poppler + wkhtmltoimage + DejaVu/IPA fonts
export JAVA_HOME=/opt/jdk25; export PATH="$JAVA_HOME/bin:$PATH"
```

Detail and dead ends: `references/jdk-sandbox.md`. Each shell call is fresh: re-export, or use
absolute paths; `bash`, not `sh`.

- **PDFBox's source settles "us or PDFBox?"** — `https://raw.githubusercontent.com/apache/pdfbox/trunk/pdfbox/src/main/java/org/apache/pdfbox/…`
  (`rendering/PageDrawer.java` is the reference renderer). `trunk` works, a version path 404s,
  `api.github.com` answers 403. Read `PageDrawer` line by line before reasoning about what a renderer
  "should" do: it tells a bug from a deliberate guard (PDFBOX-4949: "don't clip if `W n` only").
- **Maven Central is blocked, GitHub is not**: a Java dependency whose source builds without a build
  tool can be compiled from `codeload.github.com`; otherwise fetch the source and type-check against
  stubs copied from it — and say which one you did.
- **Chromium** is in the sandbox (`/opt/pw-browsers`); only `playwright-core` needs installing.
- **`java Foo.java` cannot reach package-private members** of classpath classes (its own class
  loader → `IllegalAccessError` at RUN time). A harness that needs one is compiled into the tree's
  output instead.

## 2 · Get, build, gate

```bash
git clone --depth 1 https://github.com/Bloechle/sugarcube-jexter     # public; the clone IS the hand-off
node nimbus-jexter.cjs --run=test                                    # compile + corpus + every gate, ~1.5 min
```

The one vendored jar is `lib/pdfbox-app-3.0.8.jar`, from `downloads.apache.org/pdfbox/` (check its `.sha512`). It is shaded and
holds jbig2-imageio: a second jar of it beside is overwritten by the copy inside when the fat jar is packed (an old decoder shipped
that way under a new name). After an update, compare the outputs of the corpus before and after, not the gates alone. The engine is under
**PolyForm Noncommercial, or a commercial licence**; PDFBox is Apache-2.0 — never infer the project's licence from its dependencies.

**Reproduce CI before every push** (`.github/workflows/build.yml` is the authority):

```bash
find src -name '*.java' > /tmp/srcs
javac --release 25 -Xlint:all -Werror -encoding UTF-8 -cp "lib/*" -d target/classes @/tmp/srcs      # whole tree, jj2000 included
grep -v '^src/jj2000/' /tmp/srcs > /tmp/ours
javadoc -quiet -Xdoclint:all,-missing -encoding UTF-8 -cp "lib/*" -sourcepath src -d /tmp/doc @/tmp/ours
```

plus the workflow's client steps (every `src/**/*.js` parses as a module, no temporal dead zone, every
`data-tab` resolves, local links resolve), the functional gates and the skill scripts' compile.

- **doclint is a gate, not a nicety**: it resolves every `{@link}`, so a rename breaks the build
  instead of rotting. What no tool sees is a MISATTACHED comment — delete a method and its doc
  silently describes the next declaration. Read the comment above anything you delete.
- **A file-header comment is `/*`, never `/**`**: javac's `dangling-doc-comments` cannot be
  suppressed.
- **A colon followed by a space in an unquoted YAML step name opens a mapping**: the workflow file
  becomes invalid and CI validates NOTHING, in silence. Explanations go in a comment above the step;
  parse the file before pushing a workflow edit.
- **The JDK floor has five homes** — `.env RELEASE`, `build.yml`, `pom.xml`, README, the card. All or none.
- **`javac` only reads `.java`**: a stray non-Java file under `src/` rides into every jar as a
  resource. Before a release, look at what `src/` holds that the compiler never saw.

The gates (`test/Gates.java`, one JVM, `SOURCE_DATE_EPOCH` pinned by the deck — Gates refuses to run
without it): REPRO · ROUTE · STABLE · MODEL · TIERS · NAV · TAGS · PIXELS · FURNITURE · WORDS · AGAIN ·
STRADDLE · CLIPS · COPY · DRAWN · EDITED · LAYERS · DOUBLED · MASKED · STENCIL · TONES · FIGURES · BOOK · TABLES · REFLOW · FACTS · UA · HOSTILE · ORIGIN per document, then BOUNDS, ALIGN, FORMULA, ORDER, REDACT, TRAITS, READ and CALLER once,
each described in the file's header. **A change is done
when they are green; a new defect class gets its check there.** Every check reports through the exit
code — a gate that prints a report someone greps can be wired never to go red, and two once were.

- A red **STABLE** says a byte moved: `test/ContainerDiff.java` says which member, in context.
- A red **MODEL** with a green STABLE is the interesting case: a field written wrong and read back
  wrong the same way. Reach for MODEL whenever a field is DERIVED rather than read.
- The corpus is `test/Fixtures.java` (PDFBox only): one PDF per trait, plus `rich` (links, fields
  with values, annotations, two OCG layers, a two-level outline) and `tagged` (a StructTreeRoot whose
  last `/P` holds TWO MCIDs — the paragraph a per-block mapping splits). Catalog: `references/features.md`.
  A new trait is a new method there.

## 3 · Run

```bash
CP="target/classes:lib/*"
# THE conversion CLI: target from the output extension or --to=; any ConvertOptions key as --key=value;
# the input is SNIFFED from its bytes (%PDF, PK, an image signature), never its name
java -cp "$CP" sugarcube.jexter.Conversion in.pdf out.ocd.epub
java -cp "$CP" sugarcube.jexter.Conversion out.ocd.epub out.md
java -cp "$CP" sugarcube.jexter.Conversion in.pdf page.svg --page=0
# normalize (PDF → OCD → PDF), headless; --hotfolder, --done, --suffix, --threads: the help
java -cp "$CP" sugarcube.jexter.ui.jx.Jexter in.pdf out.pdf
# rasters: the PDFBox reference, and the MODEL (from a PDF or a container) — both PAGE 1-based
java -cp "lib/*" scripts/RenderPdf.java in.pdf 1 ref.png 144
java -cp "$CP" scripts/RenderOcd.java in.pdf 1 ocd.png 144
```

In code: `PdfImporter.convert(file[, opts])` → `OCDDocument`; `OCDReader.read` / `readMembers` /
`readPage` / `pageCount` (the three tiers); `OCDRenderer.render(page, doc, dpi)`;
`Conversion.convert(bytes, target, opts)` → bytes. A pageless document is refused («Document has no
pages», exit ≠ 0, no file); one empty page is a valid document.

**Bases differ, and the error does not say so**: `--page=` (SVG target) is 0-based; `--redact=1:x,y,w,h`
and `--pages=` are 1-based like the rasters. `--redactFill` takes `#rrggbb` or `#rrggbbaa` (alpha last).

**The apps** — Prism 7345 · PDFInspector 7346 · Jexter 7347. To smoke-test routes here:

```bash
nohup timeout 25 java -cp "$CP" sugarcube.jexter.ui.prism.Prism --serve --port 7330 \
      --web src/sugarcube/jexter/ui/prism/web > /tmp/srv.log 2>&1 &
sleep 7; curl -s -o /tmp/out.pdf -w "%{http_code} %{size_download}\n" --data-binary @in.pdf \
      "http://127.0.0.1:7330/api/convert?to=pdf"
```

Redirect the JVM to a file, or the server inherits the tool's pipe and the call returns −1.
`/api/alive` is SSE (curl hangs) — probe `/` or a JSON route. Every route is guarded: a foreign
`Host`/`Origin` or `Sec-Fetch-Site: cross-site` gets 403 — the guard working, not the route failing.
**Never `pkill -f <pattern>` on the same command line that started the server**: the pattern matches
the shell itself and the call dies with no output. Stop servers by their saved PID.

## 4 · Verify — where a divergence comes from

```
   GT ── DECLARED : the fixture corpus (each method states its truth)
      └─ DERIVED  : a real PDF → the PDFBox reference
   (1) OCD virtual (PdfImporter)  →  (2) OCD reread (OcdEpubWriter → OCDReader)  →  (3) a projection (write.*)
```

`GT↔1` fails → the importer (`pdfimport`); `1↔2` → the codec (`ocd.io`); `2↔3` → that writer. Start
narrow (one fixture that isolates the suspected trait), then widen to a corpus: one document says
nothing about a class of defect. **Split import from writer first**: if `RenderOcd` (the model, no
writer) already shows the defect, the writer is innocent.

### The loop over real documents (an agent alone)

`sweep` finds, a fixture explains, the gates and the sweep judge. One family of defects a loop:

1. `--run=sweep` on the machine that holds the library. Its report names documents by id; the paths stay in the lab's
   CSV there. A public corpus works too (`scripts/fetch_wild_corpus.sh`, then `--from=<it>`), and in the sandbox.
2. Take the « tune » lot's largest family that is OURS: « Failures », « blind », « lost ». Never look for a document of
   the held-out lot. « shared » is a defect PDFBox has too: poppler and MuPDF decide who is right.
   `--run=sweep --explain=<id>` says where it fails without a word of the document: read it before any theory.
   For paragraphs and headings, `--structure` (with `--n`, or `--explain`) measures them alone, in minutes, against a PDF's own tags and bookmarks,
   hidden from the engine: `split`, `joined`, `hmiss`, `hfalse`, `marks`. Read them together: a rule that lowers one usually raises another.
3. The cause in the source, then a fixture in `test/Fixtures.java` that shows the trait: red without the fix, green
   with it. A document of the library is never copied, quoted or named, here or in a commit.
4. `--run=test`, then the sweep again against the base, on the machine that holds the library, from a pushed branch: a fix
   green on its own fixture can do nothing on the document it was made for (the second loop's first version did not). Worse in either lot (exit 3): not pushed. « Read differently »
   is read, line by line.
   New ground: `--new=1` (then 2, 3…) draws as many documents never seen. Measure the wave under the engine of `main` first, then under the fix;
   `--keep-in-base=<ids>` holds those that showed a defect in the base for good. Without what a browser shows it says less: `web` and `fixed`
   need Chrome or Edge.
5. Pushed, then `--accept` on the committed build. Stop when nothing of ours is left above the noise, or after five
   loops: what is left goes to « Open », with its measure.

What the loops taught and what they left: **`references/loops.md`**.

### The surfaces the gates do not cover

- **Text that is RIGHT, not just surviving** — `TextFid.java`. Three divergences are EXPECTED: NFKC
  folding at read-out (`²`→`2`, NBSP→space: the model keeps the codepoint, only `OCDIndex` folds), CJK/RTL
  word grouping (the geometry abstains from inventing word spaces outside LTR space-parted scripts), and
  PDFBox's own column mush on a `/Rotate` page. A `U+0000` "missing" is PDFBox emitting NUL for an
  unmapped glyph. Anything else is real.
- **The tracks** — links, fields, annotations, layers, outline ride outside the content tree, so a whole
  track can vanish with every paint and text gate green. `Rich.java` on `target/corpus/rich.pdf`. What
  each target keeps: ocd and pdf keep all (pdf drops the LAYERS), the fixed epub and a standalone svg
  keep the links (`SvgPaint.links`, the container's own anchors; the svg its external ones only),
  reflow/html/md keep link text only; none of them shows a
  layer switched off (LAYERS). Re-measure before promising a target.
- **A form field is live data**: no appearance stream is imported, the renderer draws a preview — a
  pixel diff confined to widget rects is expected.
- **Colour and stroke questions** are scored with **poppler AND MuPDF** too (`batch_score.py` does
  both), on the WHOLE file — a page extract drops the catalog, hence the output intent, the layers, the
  outline. PDFBox, our reference, ignores the page group's colour space, the output intent and the
  anisotropic pen: a PIXELS gate against it is green on exactly those defects. Read a disagreement
  between poppler and MuPDF as information.
- **Acrobat is a sixth engine we do not have**, and the one most readers use. Five engines agreeing proved
  nothing on a page Acrobat refused (`W n` with no path). `references/pdf-forensics.md` has the install
  recipes, the font-forensics checklist and the bisecting protocol — read it before asking someone to look in Acrobat.
- **A downstream reader is a reference engine too**: one decoded Paeth rows wrong, so `PdfImages` writes
  Sub on every row (`predictor_rows.py` is the gate). The gates prove a PDF is RIGHT; a reader's own program
  proves it is ORDINARY — prefer the encoding the source producer used. When a consumer's output is
  available, diff its decoded assets against ours before theorising.
- **The browser** — the written page needs a real SVG engine: the Java reader and Chromium can disagree
  completely. `ocd_page_bench.mjs` serves an unzipped container over HTTP (never `file://`: opaque
  origin, external `<use>` paints nothing) at the source's pixel scale.
- **Structure recovery** — scored against the OUTLINE (bookmarks), not the tag tree (legal corpora
  file most article headers as `/P`): `StructDump.java` per document, `score_outline.py` over a corpus,
  by enumerator recall and merge errors. The corpus aggregate is the signal, a single document is noise.

### Comparing pixels

```bash
python scripts/compare.py SOURCE.pdf CANDIDATE -o cmp.png [--page N | --all] [--dpi 144] [--heatmap]
```

`CANDIDATE` is a `.png`, an `.ocd.epub` (`RenderOcd`) or an `.epub`/`.xhtml`/`.html` (WebKit). Then
LOOK at the image; `references/diagnosis.md` maps symptom → cause. Rules that cost a day each:

- Same rasterizer on both sides when judging a writer (PDFBox vs PDFBox), same dpi; deltas ≤ 8 are AA.
- **Compare a band, not the page**: crop the suspect node's bbox through each raster's OWN scale (never
  resize one to the other) and score ink coverage — 6.08 % vs 16.32 % is unmissable where a whole-page
  mean of 7.38 vs 7.21 says nothing. Aggregates hide a missing letter or QR code: localise the worst
  tile, crop source/old/new into one strip.
- **Customer page numbers lie** ("page 3" was PDF page 37): grep the text for what the report names.
- When a report and the rasterisers disagree, instrument the MODEL (`OcdFontProbe`, `AreaProbe`) and the
  SOURCE stream (`DrawProbe`, `ImgProbe`), not the picture.
- **Prove a cosmetic change is cosmetic**: convert a few documents to `ocd · epub · pdf · md · html`
  with `SOURCE_DATE_EPOCH` pinned, before and after — byte-identical, or it was not cosmetic.

### Performance, measured

`--run=sweep --profile --n=500` adds up every step over the library in one warm JVM: seconds, the innermost methods, those on the way. January
2027, 8,800 pages: reading a PDF 40 %, writing one 21 %, a container 9 %, the fixed EPUB 13 %. **Pictures and deflate are nearly all of it**; the analysis of
the text is 4 ms a page and flat (no method over 5 %), the Markdown nothing. So:

- **A picture is decoded once and deflated once.** `JxPng` writes the rows as a PDF wants them, and the PDF takes them as they lie.
- **What costs is native and JFR's execution samples do not show it** (deflate, LCMS, JPEG): read `jdk.NativeMethodSample` too. An article seemed to take
  2 s and took 7: a colour profile with tables converts 3 million pixels a second.
- **Look ahead where the pictures are**: an article's are inside forms (`PictureStore.large`).
- Deflate at 5, not 6: two thirds of the time for 3 % more bytes. At 3, half the time for 13 %.
- Left alone, each worth under 5 % for a second way of doing things: a zip whose members are deflated side by side, a page's operators at a lighter level
  (PDFBox has one setting for the whole JVM), a picture deflated in pieces. Not ours: LCMS, JPEG 2000, `ImageIO`'s JPEG.

Model heap ≈ 1.1 KB per node — at document-level concurrency the binding constraint is MEMORY: size a pool off the heap and the largest document, not the
cores. **Profile, do not split phases**: a call count is not a cost. Warm every target before timing (the first one absorbs class loading). **One document is
single-threaded on purpose** (PDFBox's `PDDocument` is not thread-safe): only its pictures and an EPUB's pages are made side by side (`JxParallel`).

## 5 · Traps

Read the part that concerns the change before making it: each line is a defect that shipped once.
**`references/engine-traps.md`** (hostile input, import, fonts, pictures, analysis, writers) and **`references/client-traps.md`** (the browser side).

## 6 · Release

A release is a commit on `main` and a tag. History is never rewritten: clones and forks exist.

1. `APP_VERSION` in `.env` and `<version>` in `pom.xml` say the new version. `CHANGELOG.md`: « Unreleased » becomes the version and its date.
2. `node nimbus-jexter.cjs --run=build <absolute path>`, on Windows for its application image: `_artifacts/sugarcube-jexter.jar` and
   `_artifacts/SugarcubeJexter-<version>-win.zip`. The overview: the command at the head of `doc/typst/jexter.typ`, its PDF named `jexter-overview.pdf`.
3. **Open every asset** before it is published, not only the tree: an asset holds what was built, which may be older than what was cleaned. `pdftotext` on the PDF, `unzip`
   and `grep -ril` on the jar, for anything the card's banner forbids.
4. ```bash
   git tag -a v2.0.0 -m "Sugarcube jexter 2.0.0" && git push origin v2.0.0
   gh release create v2.0.0 <assets> --title "Sugarcube jexter 2.0.0" --notes-file notes.md --latest --verify-tag
   ```
   The notes are the changelog's section, and begin with any class that was renamed or moved. A release left as a draft refuses `--latest`: publish it first.

jpackage names the main launcher after the application (`SugarcubeJexter.exe`) and the others after their label. The `.exe` has no console: headless work goes through
`Jexter.cmd`.

## 7 · Open

- **PDF/UA**: veraPDF passes on the fixtures and on four public files, but is run by hand, not in CI. `TrueTypeRepair` has no fixture (it needs a font with a truncated `post`).
- **A drop cap is cut from its word**: a large first letter beside its lines reads « Y ou » in every text output, and in an untagged
  page its size makes the first line an odd one. No fixture yet.
- **Wanted, not built**: deskewing a scan; merging documents and splitting one into files (node ids are local to a page, so resources and page indexes are what must be
  remapped); right-to-left lines.
- **Kept on purpose, not dead code**: `OCDAudio`, `OCDVideo` (a media import will come) and the tracer's colour mode.
- **Page-scoped edits** (`OCDReader.readPages`, target `patch`) return every member that an edit changed. One that was forgotten once undid a redaction of the metadata.
- **A page that holds only a drawing with large labels**: a label that is also read as a heading is referenced twice, by the FIGURE and by the HEADING. Found with a fixture of two
  words on a disc; body text on the page hides it.
- What the sweeps left: `references/loops.md`.

## Git and this skill

Work in a clone and push to `main` once the gates are green: a red `main` is a red badge on a public repository. A shallow clone pushes only after `git fetch origin main`.
Another session may be at work on the same subject: `git ls-remote` before starting, not only before pushing.

**A skill rots like the code, and a rotted one sends the next session off to rebuild what exists.** A rename is done when this folder and `ARCHITECTURE.html` are swept too. CI
compiles the Java scripts; nothing runs the Python or the browser scenarios, so run the command you document. A correction goes where the wrong claim was. Keep to procedures and
traps: the story of how one was found belongs in git.
