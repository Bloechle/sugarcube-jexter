---
name: "sugarcube-jexter"
description: "Dev + fidelity + release skill for the Sugarcube jexter document engine — one model, OCD, the Open Canonical Document (PDF ↔ OCD-EPUB / EPUB / HTML / SVG / Markdown, PDFBox 3.x, JDK 21 floor, repo Bloechle/sugarcube-jexter). DEV — bootstrap a JDK in the JRE-only sandbox, reproduce the CI gate, run the CLI, the apps and the functional gates. UI — Prism's tool architecture and the Chromium bench (references/ui-seam.md). CONTAINER — the OCD-EPUB grammar and its traps (references/ocd-container.md). FIDELITY — the probe points, the surfaces no gate covers, pixel and text comparison against PDFBox, poppler and MuPDF, the engine traps already paid for. RELEASE — the recipe and the commands for Jean-Luc's machine. Use when working on jexter, the OCD model, the analysis pipeline, write.* projections, Jx*/OCD* classes, the client, or any fidelity / round-trip / release question. Lives in the repo, updated by commit."
---

# jexter — development + fidelity workflow

The card **`AGENTS.md`** (package map, conventions, gotchas), **`README.md`** and the four documents
under **`doc/`** — `FORMAT.md` (the OCD-EPUB container and the SVG-OCD grammar), `ANALYSIS.md` (the
geometry-first pass), `FRONTEND.md` (the convert contract, the Prism tool architecture), `TRACER.md` —
say what the project IS. This skill says how to WORK on it: the procedures and the traps. It does
not restate the card. Where any document and the source disagree, the source is right:
`ocd/analysis/Analysis.java` owns the stage order, `Conversion.java` the target registry, `Gates.java`
the gate list.

> **PUBLIC REPOSITORY.** No customer document, name, contact or price, no private host or service, no
> market note — in code, docs, commit messages or this skill. A customer case is named by what it
> shows ("a press cover", doc-A…). The private notes (market audit, consumers and their contacts) live
> in the account skill `repo-skills`.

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
| a customer batch: source vs delivered vs new, poppler + MuPDF, per page | `scripts/batch_score.py` |
| the real Prism in Chromium against the real engine | `scripts/bench/` (`prism_bench.mjs` + the scenarios, its `README.md`) |
| one container page in a real browser, overlaid on the reference | `scripts/ocd_page_bench.mjs` |
| model / source probes: fonts, glyphs in a band, images, colours, placement | `FontProbe` · `OcdFontProbe` · `MapProbe` · `GlyphDump` · `DrawProbe` · `AreaProbe` · `ImgProbe` · `ColorProbe` · `PlaceProbe` |
| PNG predictor rows of every image (Up/Average/Paeth → exit 1) | `scripts/predictor_rows.py` |
| a folder of PDFs mapped before it is sampled: one CSV line a file (figures only), its family — scan, scan-ocr, form, latex, layout, office, broken… — and a summary; resumable | `scripts/PdfCorpusSurvey.java` (its header) |
| the reflow against a model's, page by page: words lost or changed, order, headings, tables, formulas, tokens and seconds; a model's answer aligned on the text layer (the chain's step 3, prototyped) | `scripts/ReflowBench.java` (its header; answers recorded, replayed for free; arms `engine`, `image`, `aligned`, `formulas` — the engine's own `assist.FormulaPass` on the aiview arm's RECORDED answer (same question, same key: `--replay` measures it for free; it prints each refusal and keeps them in `html/<page>.formulas.<model>.refused.txt`), and `aiview` / `aiview-crops`: the AI view in, a tree over ids out, read back with the page's own words — the view of each page is kept as `html/<page>.aiview.txt`, each block marked with the engine's decision, `=` given (held by the bench) or `~` a guess; a page wholly given is not asked; a ref names a word range `b7.2:3-9` or a run of lines `b7.2-5`, an answer that starts over after a line of prose is read from its last tree, and a view line ends where a run drops to a lower baseline (a table's column had come as one line); `align()` and `tree()` are gated by ALIGN, compiled in the gate's JVM). On Jean-Luc's machine, with the model: `node nimbus-jexter.cjs --run=reflow-bench --arms=engine,aiview,aiview-crops` — the jar first, the key « jexter-bench » from the Nimbus vault (`--key` asks it once, hidden, and keeps it), every other flag passed through. The scan is read by the OCR engine `JEXTER_OCR` binds; an engine that reads no word leaves the scan OUT of the scores and the bench prints what the import said (a 0 % in every arm, the engine's own included, was once a failing engine, its warning hidden by the bench's quiet logging) |
| a tagged PDF judged by veraPDF (PDF/UA-1), the rules failed with their clauses | the greenfield CLI from Maven Central (reachable from the sandbox; GitHub's API is not): `curl -O https://repo1.maven.org/maven2/org/verapdf/apps/greenfield-apps/1.28.2/greenfield-apps-1.28.2.jar`, then `java -cp greenfield-apps-1.28.2.jar org.verapdf.apps.GreenfieldCliWrapper --flavour ua1 --format json a.pdf b.pdf …` (`report.jobs[].validationResult.details.ruleSummaries`: clause, test, failed checks). Not in CI — gate UA holds the structure, veraPDF the standard: run it on the corpus (`--tagged=true` on every `target/corpus` PDF) after any change to `PdfTags` |
| an EPUB judged by DAISY Ace (axe in Chromium + the EPUB Accessibility metadata) | `npm i -g @daisy/ace`; as root the default Electron runner dies (« Running as root without --no-sandbox »): run the Puppeteer one, `PUPPETEER_EXECUTABLE_PATH=/usr/bin/google-chrome node "$(npm root -g)/@daisy/ace/bin/ace-puppeteer.js" -f -s -o <dir> book.epub`, then read `<dir>/report.json` (`assertions[].assertions[]`: impact, title, the member). Not in CI — gate FIXED holds the markup, Ace the checker's verdict: run it on GeoTopo and multicolumn after any change to `TextLayer` or the fixed package |
| one gate on a few fixtures, fast (~15 s, not the 1.5 min of the whole run): a scratch `One.java` in the default package that calls `Fixtures.write` then `Gates.main` on the names asked, compiled into `target/test-classes` | not committed — write it when needed (a `java Foo.java` cannot reach the package-private `Fixtures`) |

## 1 · Setup (the sandbox ships a JRE only)

```bash
bash scripts/setup.sh      # JDK 21 + python libs + qpdf/poppler + wkhtmltoimage + DejaVu/IPA fonts
export JAVA_HOME=/opt/jdk21/usr/lib/jvm/java-21-openjdk-amd64; export PATH="$JAVA_HOME/bin:$PATH"
```

Detail and dead ends: `references/jdk-sandbox.md`. Each shell call is fresh: re-export, or use
absolute paths; `bash`, not `sh`.

- **JDK 25** (Jean-Luc's desktop JDK; it sees the JDK 22+ lints): `https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25%2B36/OpenJDK25U-jdk_x64_linux_hotspot_25_36.tar.gz`
  → `tar xzf` → `/tmp/jdk-25+36/bin/javac`. Its tarball has no `jmods/` (jpackage: see the `nimbus` skill).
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

The two vendored jars are in `lib/` (`pdfbox-app-3.0.7.jar`, shaded; `jbig2-imageio` — without it a
JBIG2 scan decodes to nothing and the pixel gate blames the renderer). The engine is **AGPL-3.0,
dual-licensed**; the jars are Apache-2.0 — never infer the project's licence from its dependencies.

**Reproduce CI before every push** (`.github/workflows/build.yml` is the authority):

```bash
find src -name '*.java' > /tmp/srcs
javac --release 21 -Xlint:all -Werror -encoding UTF-8 -cp "lib/*" -d target/classes @/tmp/srcs      # whole tree, jj2000 included
grep -v '^src/jj2000/' /tmp/srcs > /tmp/ours
javadoc -quiet -Xdoclint:all,-missing -encoding UTF-8 -cp "lib/*" -sourcepath src -d /tmp/doc @/tmp/ours
/tmp/jdk-25+36/bin/javac --release 21 -Xlint:all -Werror -encoding UTF-8 -cp "lib/*" -d /tmp/c25 @/tmp/srcs
```

plus the workflow's client steps (every `src/**/*.js` parses as a module, no temporal dead zone, every
`data-tab` resolves, local links resolve), the functional gates and the skill scripts' compile.

- **doclint is a gate, not a nicety**: it resolves every `{@link}`, so a rename breaks the build
  instead of rotting. What no tool sees is a MISATTACHED comment — delete a method and its doc
  silently describes the next declaration. Read the comment above anything you delete.
- **A file-header comment is `/*`, never `/**`**: JDK 23+'s `dangling-doc-comments` cannot be
  suppressed, and its flag is invalid on JDK 21.
- **A colon followed by a space in an unquoted YAML step name opens a mapping**: the workflow file
  becomes invalid and CI validates NOTHING, in silence. Explanations go in a comment above the step;
  parse the file before pushing a workflow edit.
- **The JDK floor has five homes** — `.env RELEASE`, `build.yml`, `pom.xml`, README, the card. All or none.
- **`javac` only reads `.java`**: a stray non-Java file under `src/` rides into every jar as a
  resource. Before a release, look at what `src/` holds that the compiler never saw.

The gates (`test/Gates.java`, one JVM, `SOURCE_DATE_EPOCH` pinned by the deck — Gates refuses to run
without it): REPRO · ROUTE · STABLE · MODEL · TIERS · NAV · TAGS · PIXELS · FURNITURE · WORDS · AGAIN ·
STRADDLE · CLIPS · COPY · DRAWN · EDITED · LAYERS · FIGURES · BOOK · TABLES · REFLOW · UA · HOSTILE per document, then BOUNDS, ALIGN, FORMULA, ORDER, READ and CALLER once,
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
- **Acrobat is a sixth engine we do not have**, and the one customers use. Five engines agreeing proved
  nothing on a page Acrobat refused (`W n` with no path). `references/pdf-forensics.md` has the install
  recipes, the font-forensics checklist and the bisecting protocol — read it before spending one of
  Jean-Luc's Acrobat clicks.
- **A downstream reader is a reference engine too**: one decoded Paeth rows wrong, so `PdfImages` writes
  Sub on every row (`predictor_rows.py` is the gate). The gates prove a PDF is RIGHT; a customer's reader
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

Import ~20 ms/page, ~60 % extraction and ~40 % optional analysis (turning `detectHeaders` / `graphics`
/ `structure` off saves that share for a text-only caller); the writers are noise. Model heap ≈ 1.1 KB
per node — at document-level concurrency the binding constraint is MEMORY: size a pool off the heap
and the largest document, not the cores. **Profile, do not split phases**: JFR named a per-glyph
`String.format` worth 11 % of the import; a call count is not a cost. Warm every target before timing
(the first one absorbs class loading), report medians. **One document is single-threaded on
purpose** (PDFBox's `PDDocument` is not thread-safe; concurrency belongs at the document level, three
lanes by default) — revisit only for a single-document latency target.

## 5 · Engine traps already paid for

Each line is a defect that shipped once. The fix is in the code; the trap is for the next change.

**Rendering first, structure second.** OCD-EPUB is a faithful replica that also carries a logical layer.
A change that REMOVES content must prove it invisible — every reference engine paints nothing there and
the ink measurement shows a gain, not a trade. Measured both ways: a node clipped to NO area is dropped
(0.94 % → 0.05 % ghost ink, nothing lost); a node whose clip lies elsewhere on the page is kept (dropping
it erased 0.36 % of real ink — its bounds are in a baked group's frame).

Hostile input (the bounds are the card's; these are the traps behind them)
- **A size a file STATES is never an allocation**: a zip's entry sizes, a PNG's header, a PDF image's
  `/Width`, a page box × an asked dpi. Count what arrives (`OcdZip`), or check before decoding (`JxRaster`),
  or lower the resolution (`OCDRenderer.MAX_CANVAS`) — and never decode to learn a size.
- **PDFBox buffers a filtered stream whole before a pixel is drawn**, so subsampling a huge PDF image does not
  save the heap: an image past `JxRaster.MAX_PIXELS` is refused at the `Do` (PDFBox logs it and the page goes
  on without it). A deflate bomb in a FONT or ICC stream is still PDFBox's to decode — open, unmeasured.
- **A walk over a source's tree is a walk over a graph**: an identity set and a depth, and a sibling loop stops
  at the first repeat (a `/Next` chain met twice iterates for ever).
- **An `Error` is not an `Exception`**: a host that catches `Exception` lets a `StackOverflowError` or an OOM
  through its handler. A new bound turns the `Error` into a refusal with a reason.
- **A check that never went red has measured nothing**: every BOUNDS/HOSTILE check was run against the engine
  before its fix (`git stash push -- src`, compile, run Gates on one PDF) and failed there.

Import (`pdfimport`)
- A glyph is blank when the FONT says so (`OCDGlyph.isSpace()`, no outline), never when `toUnicode`
  claims a space: a subset mapped a capital to U+0020.
- One predicate per partition: `glyphDef == null` decides both "not painted" and "recorded blank" —
  NBSP is not `Character.isWhitespace`, and a glyph between two predicates truncated the run's tail.
- `TrueTypeRepair` must never take the `post` NAMES away: on a TrueType with no `cmap` they ARE the code
  → glyph map; a downgraded `post` loads, maps everything to `.notdef` and paints nothing while every
  text gate stays green. `FontProbe.java` counts empty outlines per face, with and without the repair.
- Type3: any `showGlyph` override re-dispatches to `showType3Glyph` first, or every Type3 glyph vanishes.
- Non-embedded fonts are width-stretched at capture like `PageDrawer.drawGlyph` (only when non-embedded,
  non-vertical, non-standard-14, `/Widths` declares the code, both widths non-zero). Symptom when missing:
  text spaced out, glyphs narrower than their advances.
- A glyph with no ToUnicode and a name outside Adobe's list reads as NOTHING: TeX's math fonts name theirs their
  own way. `GlyphNames` maps them by name (data, never a guess); `negationslash` is an overlay painted BEFORE its
  base, moved after it at read-out (`OCDIndex`) so NFKC composes ≠. A brace's tip or a radical's extension stays
  unmapped: a formula's layout is the model's pass, not the importer's.
- **A glyph painted as an outline is written ONCE** (`PdfWriter.glyphForm`): the default PDF (text as outlines) wrote
  every placement's whole path — a 62-page booklet 0.4 MB → 7.4 MB, a 145-page one 3.3 → 11.7. Each filled glyph is
  now a form of its em outline, drawn by name under the same matrix, inheriting the colour (0.9 and 1.6 MB); a
  stroked glyph is still written out (its pen would have to bound the form). The written PDF was gated by NOTHING
  until then: PIXELS now renders it against the source, measured against the page's INK — a page-share threshold
  let a PDF whose every glyph was clipped away pass (text is a fraction of a page).
- **A written PDF's ToUnicode is the model's text, glyph by glyph** (`PdfWriter.toUnicode`): the compiled face is
  embedded whole (the model's font is already the document's subset: sizes within 0.1 % on five books) and its
  ToUnicode says what each glyph reads. PDFBox's own maps a code back through the cmap — one glyph a character — so
  a letter's SECOND glyph (an alternate, a glyph a source's ToUnicode names as another letter), shown by a Private
  Use codepoint, read nothing, and was filled as an outline: the tagged PDF lost the letter. Fixture
  `font_shared_char`, gate UA.
- **A font is loaded once, however many dictionaries name it** (`FontCache`, the document's `ResourceCache`):
  PDFBox caches a font by the object naming it, and a page-by-page producer names one program from thousands of
  dictionaries (a 145-page booklet: 6,501 dictionaries, 31 distinct, 14 programs) — the program was inflated and
  parsed 6,501 times, and `TrueTypeRepair` inflated it again per descriptor. Keyed by what the dictionary SAYS
  (every entry; small streams by their encoded bytes, never inflated; a large one by identity, how a program is
  shared; the subset tag left out), screened once per program, ids suffixed from a counter (`FontExtractor.unique`
  was quadratic): 28 s → 5.7 s, the same pages to the pixel; the analysis then read the booklet's contents
  better (one font per face from the start). Gate BOUNDS (3000 dictionaries: 13.7 s before).
- **One font for one face** (`SubsetMerger`, after `FontExtractor.finish`, before the analysis): a page-by-page
  producer embeds a face once a page, each a subset with its own codes — a 145-page booklet carried 6,502 fonts,
  15 MB of its 10 MB EPUB. Fonts merge only when the model sees one face (name, family, weight, style, embedding,
  serif, every metric) and no character both map names two different glyphs; a glyph is its outline, advance AND
  text (two glyphs drawn alike for a hyphen and a minus stay two — keyed by drawing alone, a cmap entry named another
  character's glyph, gate MODEL); glyphs are matched by drawing, ids remapped where they collide, every run rewritten.
  Merged blindly, a subset whose « a » reads « q » took the face's « q » and the tagged PDF lost every one of those
  letters. Fixture `font_subsets`, gate CALLER.
- JPEG 2000 hides in a SOFT MASK too, and the declared filter lies: `JpxImage` checks the BYTES.
- **A baked group keeps its words.** A low-alpha group is baked into one image; its runs follow it as
  invisible text (`emitBaked`), as under a soft mask. Before, a column of copy set over a translucent
  highlight became a picture and every text target lost the article — no pixel gate sees that.
- **Ink wholly outside the MEDIA box is not imported** (`offPage`): a layout program exporting spreads
  writes the whole double page into each page, the neighbour's half past the edge, and a table of
  contents was read twice. The media box, not the crop box: a page re-cropped later shows what it holds.
- A tagged PDF's grouping element (Div, Sect) INSIDE a heading, paragraph or caption groups nothing: it
  folds into a SPAN (`TaggedStructureBuilder`). Typst writes every heading as H1 › Div › Span: kept as a
  SECTION, the heading read as nothing and every EPUB's contents said « Heading 1 » (TAGS checks it).
- Layers are read at DOCUMENT level (`/OCProperties /D /OFF`), never discovered lazily from content —
  a hidden stratum painted on every surface while the layer COUNT round-tripped. And a layer switched
  off is honoured by ONE rule, `OCDDocument.hides`: the renderer, `PdfWriter`, `SvgWriter` (hence the
  fixed EPUB) and `OCDIndex` (hence every text target) skip it; only the OCD-EPUB keeps it, with its
  state. Before, only the renderer did — the PIXELS gate renders the MODEL, so it was blind while a
  redaction's clean PDF painted a hidden draft in blue. Gate LAYERS.
- Pattern fills: a shading pattern's ramp is sampled; grey (128,128,128) is the fallback showing through.
- Paint the model cannot vectorise (tiling patterns, anything under an ExtGState SMask) goes through ONE
  route, `beyondVectors()` → a crop of `ReferenceRaster`; a masked glyph keeps its run as invisible text.
  PDFBox draws a tiling pattern's CELL with the same page drawer on a canvas of its own: the raster must
  draw everything there (`getGraphics() != page`), or the cell's plain fills are skipped and the crop is
  transparent — every hatched bar of a chart vanished, invisible to PIXELS until fixture `vector_tiling`.
- Zero-width strokes map to 0.75 pt at import (`PdfStreamEngine.pen()`); clip winding is resolved by
  `Area` at import. An anisotropic CTM strokes the exact outline: PDFBox averages the axes.
- A run has ONE baseline: a glyph off it by more than 0.01 em starts a new run.
- A uniform leaf blend over a baked group is lifted onto the baked image (a white Multiply shadow baked
  in isolation is white).
- Colour: `DeviceCMYK` converts through the document's output intent with `ICC_ColorSpace.toRGB` (a
  `ColorConvertOp` over the same profile lands on PDFBox's numbers instead); the CMYK source colour rides
  beside the sRGB paint and is written back as `k`/`K`.

Model and format (`ocd.model`, `ocd.io`)
- **The format states, it never infers**: `data-size` (a size recovered from `√|det|` is wrong under
  `Tz`), `data-fill` when the render mode drops a real colour (an OCR layer made visible must not come
  back colourless).
- **Paths are DOUBLE everywhere**: float returns `164.007` as `164.0069` and breaks `write(read(x)) == x`.
  Never transform stored geometry to save a wrapper.
- A clip has ONE id (`SvgPaint.clipRef`, the model's) and a native carrier; nothing is clipped by a
  `data-*` attribute (pages carry no script).
- A paragraph wraps a CONTIGUOUS paint span: `Paragrapher` decides in `z`, cuts into z-contiguous
  fragments sharing a `flow`, and `StructureBuilder` rejoins them (STRADDLE).
- `spliceGraphics` is load-bearing; the reader's outer switch is on the SVG TAG — both in
  `references/ocd-container.md`.
- Node ids are PAGE-local; document resources (fonts, images, layers) and page INDEXES are not —
  `ocd.model.Pages` remaps all three positional reference kinds at once. Page order is the OPF spine.
- **`JxTransform` is `(a b c d) = (m00 m10 m01 m11)`**, PDF's order; `toMatrix6`/`fromMatrix6` are the
  only formatters. Realigning the record fixed four silent bugs at once.
- **A request never names a file of the engine's machine.** Every host turns a query into options with
  `ConvertOptions.fromRequest`, which refuses `LOCAL` (`addFont`, `addFontChars`); `fromMap` is for the
  command lines. Over HTTP a path is the SERVER's disk: `addFont=/etc/passwd` was read for whoever asked
  (the error even gave its size) — once by Prism, then by Jexter's own route, which passed its query to the
  `Map` form of `Conversion.convert`. So the `Map` forms read options AS A REQUEST'S, and a command line that may
  name a file builds `fromMap` itself. A new option that takes a path joins `LOCAL`; HOSTILE checks every door.
- Text entering the model is XML-clean (`JxText.sanitize`); every XML parse is `JxXml.secureBuilder()`
  (DOCTYPE refused); the input kind is sniffed from content, never a name.
- Reproducibility: one clock (`JxClock`, `SOURCE_DATE_EPOCH`); `doc.id()` is content-addressed. Test it
  BOTH ways — two different epochs must give different bytes, or the clock never reached them.
- **The format is VERSIONED, never patched**, and owes no backward compatibility: a container written
  before a fix is regenerated from its source. A grammar change moves the writer, the reader, `ocd.js`
  and `doc/FORMAT.md` together — then run the client/engine name check (§6).
- Known-benign: `pdf→svg` vs `pdf→ocd→svg` differ in the last decimal (em-grid laundering). Quantizing
  at import would rewrite every golden — deliberately, never as a drive-by.

Writers (`write`)
- **Never write `W n` with no current path**: Acrobat refuses the page, five other engines say nothing.
- A path that paints nothing is not written: it survives `Q` as the current path and the next `S`
  strokes it.
- A group's blend or opacity composites the group AS ONE (`compositesAsOne`): a transparency-group form
  in PDF, a styled `<g>` in SVG, a layer in the renderer. A transparent backdrop weights the blend by its
  alpha (PDF §11.3.6), never as black.
- A `CropBox` not at (0,0) keeps its origin (`PDRectangle(minX, minY, w, h)`): model coordinates are
  MEDIA-absolute.
- Images: Sub predictor on every row; grey read from the raster (`getRGB` is linear); 1-bit stays
  1-bit, decided by the colour model, never the pixels.
- Forms: a `PDAppearanceStream` is born without `/Resources` (NPE mid-field); ZapfDingbats' check is
  the CODEPOINT `U+2714`; `/QuadPoints` go UL, UR, LL, LR (the spec's order paints nothing).
- **A glyph the cmap does not name is still drawn by a codepoint**: a ligature ("fi" in one glyph) or a second
  glyph for a letter has no cmap entry, and writing its LETTERS draws other glyphs — « fi » showed as « f » and
  a gap in every replica EPUB. `OCDFont.drawCodepoints()` gives every glyph one (its letter if free, the
  presentation form ﬁ, else the Private Use Area) and the font builders compile `drawCmap()`; gate DRAWN.
- **The contents of a paged target are the author's bookmarks, as written** (`EpubPackage.contents`): the fixed EPUB's
  nav and NCX and a written PDF's outline take the source's titles, nesting and pages, never the headings read from
  the page (« Copyright » had become the page's first sentence, « Chapter 1: … » a bare « Chapter », and a
  normalized PDF lost its bookmarks); the headings only where there are no bookmarks. `navPerPage` (ON by default)
  adds a « Page N » for each page no entry opens, under the entry before it; the NCX carries the same list. The reflow book keeps the text's headings (BOOK). Gate NAV.
- **A link target is a URL once, at the model boundary** (`OCDLink.uri`): a bare host the author typed
  (`www.example.org/guide`, no scheme) gets `https://` — the same rule as `detectLinks` — and a character a URL may not
  hold is percent-encoded (a `#:~:text=` fragment with spaces and a `|` failed epubcheck in every reflow book). Before,
  the bare host was dropped (and an older pipeline wrote it as a path inside the book). A number like « 12.3.4 » is no
  host. Fixture `doc_link_targets`, gate REFLOW.
- A heading's INLINE children are its words — already in its title: the structure writers walk only its
  block children (they wrote « 1 What jexter is » twice). Reflow chapters split below a wrapper that only
  groups (Document › Sect: one chapter « Content » before; TAGS checks the TOC reaches every heading).
- The reflow book (`HtmlWriter.chapters`) lays the tree out flat (a heading's section and a section holding
  headings opened), joins a heading wrapped over two lines (same level and size, next line: « docu- » +
  « ments » were two chapters), cuts at the HIGHEST level that gives two chapters (a book under one title is
  cut at its parts), folds a chapter under `MIN_CHAPTER` characters into its neighbour (a margin stamp, an
  author line were chapters), anchors every heading and nests the TOC by level (nav and NCX). Gate BOOK,
  fixtures `doc_chapters` / `doc_chapters_outline`. A fixture of near-identical lines on each page is read
  as running furniture (stack stability) — give every line its own words.
- Loose inline nodes at block position (a tagged Div of Spans, one per styled piece — a Typst callout) are
  ONE paragraph to a reader: the structure writers walk containers through `OCDStructNode.flow`, which
  views each run of them as a transient PARAGRAPH. The tree is not changed (TAGS compares it to the source).
- PDFBox cannot embed CFF: `GlyfOtf` for PDF, `CffOtf` for web/EPUB. The per-format font table
  constants are tuned per upem grid — do not unify them.
- Invisible text is text: render mode 3 is written by every text projection (`Tr 3` in PDF, zero
  opacity in SVG); dropping it de-OCRs a scan and only `pdftotext` sees it.
- Standalone targets (`.svg`) embed every font and image as `data:` URIs.
- **A tagged PDF marks, it never repaints** (`PdfTags`, gate UA: the tagged and the untagged PDF render the
  same pixels). Each marked-content sequence opens OUTSIDE the node's `q` and closes after its `Q`; the MCID goes
  inline (`beginMarkedContent(name, int)`), an artifact's dictionary through `/Properties` (one shared property
  list per kind). The parent tree names the element that HOLDS the MCID: an item's content is in its `LBody`
  (naming the `LI` failed the parent-tree check). A leaf two unrelated elements reference (a figure's graphic
  engulfing a list item's words) is read where the text puts it, not behind the figure's `/Alt`. A table keeps
  every row and cell, empty or not, and a short row is completed with empty `TD` (veraPDF 7.2-42 on GeoTopo).
  Forms in a tagged PDF: the value font is Liberation Sans embedded WHOLE (a reader filling the field may type
  any letter; ~220 KB), the check and the dot are paths, each field gets a `/TU`. The round trip through
  `TaggedStructureBuilder` found three import defects at once (a run `Tables.cut` split lost its tail from its
  element; artifact glyphs counted against the tree's coverage; `/Formula` read as a figure) — read your own
  output back before trusting either side.
- **Not covered by the tagged PDF yet**: a glyph the compiled font can only draw by a Private Use codepoint
  (TeX's big delimiters, extension pieces) stays an outline with no text — no `/ActualText` for it yet; a group
  composited as one (a transparency-group form) whose leaves belong to several elements is marked as its first
  owner's; a `Link` element holds its annotation but not the link's words (ownership is per run, a link covers part
  of one); no `Lbl` (the marker stays in `LBody`); no `Note` fixture; the language falls back to « en », logged,
  when none is declared or detected.
- **A picture is stored once** (`OCDDocument.storeImage`, content-addressed by its bytes): a logo or a background
  drawn on every page was one resource per placement (a course: 324 images for 46 pictures, 4.2 MB for 0.6). A node is
  changed by a FRESH resource, never in place (the redactor's way), so a shared one is never altered under another page.
  Every raster the engine encodes goes through `JxRaster.png`: paletted when it holds 256 colours or fewer (a PDF's
  indexed photograph decoded to 24-bit took twice its source's bytes). Under `imageQuality`, few colours alone do not
  make a GRAPHIC (`Pictures.graphic`: flat areas too, or 64 colours at most): a photograph reduced to 256 colours is a
  photograph and goes JPEG (a report's full-page pictures, 1.2 MB of PNG each). Fixture `image_shared`, gate CALLER.
- **Pictures for reading** (`write.Pictures`, options `imageMaxDpi` · `imageQuality`, 200 dpi / 85 by default, 0 = off): Conversion fits the
  MODEL's pictures for the reading targets only (both EPUBs, HTML) — each sized to its LARGEST placement (group
  transforms composed), a photograph (opaque, not a graphic) as JPEG, transparency and graphics kept
  PNG, a picture replaced only by fewer bytes, renamed with every image and poster ref. The reflow book often DRAWS
  a figure (several pictures, a chart) instead of shipping a source picture: `HtmlWriter` draws it at
  `drawnDpi` and encodes it through `Pictures.drawn`, the same rule. Measured: a pdfLaTeX thesis with scans, fixed
  EPUB 5.7 → 2.4 MB, reflow 4.1 → 1.7 MB at 150 dpi / 80; the default, 200 / 85, took an illustrated report's
  fixed EPUB from 21 to 9 MB with the same pixel score. The PDF and the OCD-EPUB never see the setting (CALLER).
- **Inline marks read the read-out's own words** (`OCDIndex.pieces`: each run's share, the space before it
  included, a hyphen the next run took back excluded) — joined they ARE `text(node)`; where NFKC composes
  across two runs the block is written plain. A mark is contrast with the block's own style; a link is cut
  glyph by glyph (one run can hold the words before and after it). The space between two marks stays outside
  them.
- **The reflow book marks every source page** (an empty `doc-pagebreak` span inside the element that holds
  its first text — valid in a `<li>`, a `<td>`, a caption) and its nav carries a page-list in PDF numbers.
- **A tagged TOCI is an ITEM**: mapped to TOC, its own words were dropped and the book showed empty nested
  `<nav>`s. A TOC is one `<nav class="toc">` with an `<ol>` of its entries.
- **With `textLayer`, the fixed EPUB is a facsimile under a text layer** (off by default: the default replica is the page picture alone, byte for byte what it was before the layer) (`SvgWriter.facsimile`, `TextLayer`, gate FIXED). The facsimile
  is the page's paint byte for byte (FIXED compares it to `SvgWriter.render` minus the links; Chromium screenshots of
  the old and new page diff to 0 pixels) — `aria-hidden`, and a link inside it would be a focusable element in a hidden
  tree (axe: serious), so the links are `<a>` boxes of their own words in the layer. Traps paid for: a box spanning a
  line's runs in several fonts took its height from all of them, and the words sat a third of an em below their glyphs
  — a box is set in ONE face and size from its first run's baseline and that font's ascent (the compiled font carries
  the same metrics), and a change of face or size starts a new box; the page's fonts hold no space, so a space fell
  back to the reading system's face and every justified line drifted — the layer's spaces are `jx-space`, a two-glyph
  face of known width, and a line spreads by `word-spacing` (`scaleX` only where it has no space). TeX switches fonts
  per symbol: a maths line is many boxes — and its negation slash is a run of its own, painted BEFORE the sign: per box,
  the read-out's overlay rule could not compose ≠ (a stray slash, then « = », once composed with the tag's `>` into
  ≯); `TextLayer.overlays` applies the rule across the pieces, then each box is NFKC'd alone (never `OCDIndex.nfkc`
  again: it would move the slash a second time). Run FIXED on GeoTopo after a layer change (`java … Gates
  GeoTopo.pdf`; its STABLE, MODEL, PIXELS, FURNITURE, TABLES and UA are red on the code before too) — the fixtures
  hold no ≠ and no `<` in text (the gate once stripped « < δ … > » as a tag). Ace asks the package's `xml:lang` (epub-lang, serious): the accessible
  package states it (the OCD-EPUB's and the reflow's packages are untouched). Judge a change with the layer made visible:
  append `.jx-text{color:rgba(230,0,0,.6) !important} .jx-text .l{outline:.5px solid blue}` to `OEBPS/layer.css` of an
  unzipped book and screenshot a page (`google-chrome --headless --screenshot --window-size=596,842
  --virtual-time-budget=3000 file:///…/OEBPS/pages/page-013.xhtml`). Not done: the facsimile still holds its SVG
  `<text>` (hidden from assistive technology, but a reading system's read-aloud that walks the DOM, not the
  accessibility tree, may meet it); a figure with neither alt nor caption is left to the picture (no box); form field
  values stay in the facsimile.
- epubcheck 0/0/0 on all THREE flavours (`ocd`, `epub`, `epub-reflow`) —
  `https://github.com/w3c/epubcheck/releases/download/v5.3.0/epubcheck-5.3.0.zip` (5.1.0 agrees). NCX navPoints sharing a
  page share their `playOrder` (`EpubPackage`).
- **The reflow's look** (`BookIdentity`, `Look`, `write/look/`): one markup, one sheet, four looks under
  `:root[data-jx-look]`; the reading system owns size, measure, margins and paper (REFLOW checks the sheet). Traps paid for:
  FontBox's `TTFSubsetter` keeps GSUB/GPOS/GDEF WHOLE by default — tables naming glyph ids the subset renumbers, so a
  ligature or a kern lands on the wrong glyph: pass the table list (`Look.Font.KEEP`), and the GPOS pair kerning is carried
  over as a legacy `kern` table (`KernTable`: every shaper applies it to a face without GPOS; HarfBuzz splits each
  kern over the two glyphs, the line's width the same — measured with uharfbuzz against the full face), 30–35 KB a
  face for a book's characters, some 8 KB of it the kerns. A run's last glyph may be a BLANK the source set at the line's end: an edge taken from it
  read a justified column as ragged (`BookIdentity.extent` skips blanks). The landmarks' `toc` entry leads into
  `nav.xhtml`, which must then be a spine item (`linear="no"`, last) or epubcheck says RSC-011; `pageBreakSource` is a
  bare `<meta property>` — `a11y:pageBreakSource` is OPF-027. The deck's `test` stages `src/`'s resources beside the
  classes (deck 1.12): a class that reads a resource fails on a classpath of bare classes. The identity reads the
  indents line by line, column by column, whatever blocks the analysis cut. A line set alone is no running text
  (`BookIdentity.alone`): centred three ems clear of both edges of its column it is `centred` and the paragraph
  after it opens (a title page's byline and date were indented body text; at 1.5 em, every line of an indented
  definition block in GeoTopo passed for centred); one line before a chapter's first running text (« Definition 1 »; « Abstract » is a heading now,
  `StructureBuilder.isLoneLabel`) is an `opener` and leaves the opening to the next — only at the chapter's front: after every
  list, a run of one-line sentences went flush. A paragraph SET LINE BY LINE (`BookIdentity.lines`: an index, a
  symbol list, a proof's steps) keeps its lines, `<p class="lines">`; its measure was paid for three times — the
  union of the page's body boxes (a centred byline and a paragraph carried into the next column span two columns:
  every running line read short), the paragraph's own widest (an index group of entries alike in length read
  full), then the longest line at its left and size in blocks of three lines or more (a table row in white space
  above a press column set its measure); a narrow ragged column at the same left as a wider one also had to be
  uneven in itself. The Markdown keeps such a paragraph joined. Judge a look on the bench's `geotopo` and `multicolumn` and on `doc_look_book`, in Chromium at 800 and 390 px
  (`google-chrome --headless --screenshot --window-size=800,1000 file:///…/OEBPS/chapter-2.xhtml`).

Analysis (`ocd.analysis`)
- `Liner`, `XYCut`, `Spacer` are INSIDE `Paragrapher`, not stages; `BlockSignals` and `AnalysisStages`
  are read-only projections. One authority per concern — every bug here was a second authority.
- Font NAME is not a cut signal in `Segmenter` (an italic word would split a paragraph).
- Three structures coexist, priority `pdf` (PDF/UA, built at import) > `outline` > `heuristic`.
  Nav-guided alignment is self-reference: the matched strings come from the document itself.
- A bare folio (« 1 », « 3 ») differs from its neighbour in its only character: edit distance calls it
  unstable. `Furniture.counts` reads a line that COUNTS the pages (same shape, one number larger by the page
  offset) as fully stable — self-reference, no lexicon. Folios sat in every reflowable book before.
- A section that opens every page (« 1. Section 1: terms », « 2. Section 2: terms ») is as stable at the top
  edge as a running head: it was tagged one and dropped from the reflow book, Markdown and HTML — the
  reader's contents fell back to « Page 1, Page 2 ». A running head is not elevated: a line taller than 1.25×
  the document's median line ends the run from its edge (`Furniture.ELEVATED`). Fixture `doc_sections`.
- A paragraph the press cut is joined back by geometry alone (`StructureBuilder.Paragraphs`, both builders):
  last text of its page, its last line the column's full width; first text of the next page, same column,
  not indented. A heading between them keeps them apart. Fixture `doc_page_break`, gate FURNITURE.
- **A magazine is the stress test of `Figures`**: articles set over photographs, leads in mosaics, titles
  over their opening picture. A column of copy (`Figures.isCopy`, ≥ 4 lines) stays text over any picture
  and `GraphicClusterer` never engulfs one; text set larger than the body is never a label. Measure on
  words lost against `pdftotext` per page, not on figure counts: the counts looked fine while whole
  articles were labels. Decorative mosaics still come out as dozens of small FIGUREs — open.
- Bookmarks whose titles match no text (file names) build no `outline` structure: anchored by position
  alone they stood in front of every heading the text has (BOOK, fixture `doc_magazine`). A title with no
  word (« 4 ») is never matched as text: « contains » found it in any paragraph holding the digit.
- **A tag tree that marks little of the text is no structure.** A layout program writes `Document › Sect`
  with tagging off, or tags a few objects of a long document (no `/MarkInfo /Marked` either way); taken as
  PDF/UA it won over the heuristic and EVERY text target came out empty — no error, a 1-byte Markdown — or
  held a few captions. `TaggedStructureBuilder.build` adds the `pdf` structure only when the tree marks at
  least half of the glyphs (`MIN_COVERAGE`; TAGS, fixtures `tagged_empty`, `tagged_partial`, the list
  `Fixtures.UNTAGGED`); a document with no text at all keeps a tree that marks anything (`tagged_figure`).
  The 14 tagged PDFs of the wild corpus kept their trees.
- **A paragraph is cut at its first-line indent** (`Segmenter.indentSplit`, after the interline split): an indented
  book set with no space reached every target as whole columns. Each guard was a false cut met on GeoTopo or the
  fixture: an INDEX's sub-entries are indented one-liners (only a measure of 15 em and more is running text); a
  line beside a big sum sign starts right of the margin (nothing of the line above may reach down beside it); a
  FOLIO in the leaf made every line « short » (the measure is the upper quartile of the right edges); an item's hang
  (the line above opens on a marker; an item's lines are left out of the margin count). A paragraph's last line
  cut off at the top of the next page is a one-line block as wide as its words: `continues` measures its column on
  the blocks of its page that start where it does. Smaller blocks give XY-Cut more to order: two columns whose
  paragraphs end on the same baseline leave a row valley only as wide as the leading's white (under `minHGap`), but
  a title block whose gaps fall under it, with a byline set over the gutter, read the columns row by row
  (`doc_indented` sets its title block as LaTeX does, wider). Fixture `doc_indented`, gate REFLOW.
- A paragraph cut by a column break joins like one cut by a page break (`continuesBeside`); "full" is the
  paragraph's own shortest wrapped line (ragged text), and a one-line block never runs on (a label, a
  number, a contents entry: two side by side were each "full"). Fixtures `doc_magazine`,
  `doc_columns_page_break`, gate FURNITURE.
- A displayed formula is FOUND, not read (`Formulas`, ANALYSIS 6d): maths-font paragraphs gathered with the
  pieces TeX's segmentation leaves around them, drawn by the reflow as a vector cut of the page
  (`HtmlWriter.formulaSvg`: glyph outlines and the rules in the region, `currentColor`, the box from what is
  DRAWN — the runs' boxes clipped an italic M). A single flat paragraph (one baseline, one size, no rule) stays
  text; a formula cut in pieces never does (as text its pieces read apart — p106 « (i) Z ≠ » / « ∅, da M »).
  Judge a change on the bench's `geotopo` pages in Chromium, at 800 px and 390 px, light and dark.
- A model's OCR (`imageimport.TranscriptOcr`): the engine boxes, the model reads. What the boxes cost, measured
  on the bench's scan with a PERFECT transcript (the source PDF's own text, `--ocr=claude` replaying answers
  written by hand): a line grouped across a 3-x-height gap welded two columns (75 % of words); cut at every
  1.4-x-height blank it split justified lines (order 77 %); a gutter is a blank the rows above and below leave
  CLEAR, a word space has ink over it — 98.8 % words, 100 % order on the two-column page. The maths page's
  « transcript » from PDFBox is no model's, its 82 % says little: measure with the real model (his key).
  Measured with Claude (2026-12-13, sonnet, 2 pages): 95 % words, 98 % order — and the loss was the PICTURE'S
  LINES, not the model. What the bench prints for a scan is the diagnosis: the words lost, the words NOT ON THE
  PAGE beside them (a misread word shows on both sides), the symbols missing by code point, each transcript line
  left out with the picture lines around it — and the recorded answer itself (`answers/`). Read them before
  guessing: two guesses (lines merged by tight leading; a Unicode hyphen — U+2010, U+2011 and U+00AD do now
  rejoin, `OCDIndex.isBreakHyphen`) were not this page's loss. Rebuilt outside the bench (the scan made as
  `makeScan` does, the answer's lines as the transcriber), the picture gave 130 lines for 74 printed: the gutter
  rule counted the OTHER column's rows as clear and cut every justified line at its wide spaces; words shared a
  fragment's box, lines with no ascender came out smaller, the analysis broke paragraphs there and a split word
  never rejoined. A gutter is now a blank the six nearest rows THAT COME NEAR IT leave too (their own widest blank
  inside it, not its middle — an indented first line prints across a gutter's middle), and every line is set to
  one height on its baseline. The scan's page 1 then reads word for word as the PDF does (508 words, same
  paragraphs). What remains on the maths page is the measure: the model writes `Pₙ`, `x²` where the truth has
  `P n`, `x 2`, and it reads the running head the truth leaves out.
  GeoTopo (2026-12-14): a path filled with a mesh shading PATTERN (pgfplots paints each patch of a surface so)
  came out as a grey slab — `beyondVectors` now crops any pattern that is not an axial or radial shading. The
  HATCHES left (pages 39, 55 of the written PDF, 8–30 % of the ink) are tiling patterns: PDFBox itself draws
  pgf's fine hatch as dashes (poppler draws lines), and the crop bakes that in. A reference raster at 4 px/pt
  instead of 2 was tried: page 39 better, page 55 worse, 10 % more bytes — reverted. The fix is a tiling pattern
  the model and the PDF writer carry as vectors: postponed (not essential, and fidelity is at stake).
  Also on GeoTopo: TikZ's « m S S » (the second S strokes no path) made 43 paths with no segment, each holding a
  reading slot the container could not give back — no longer imported, the container now reads back as written.
  FIGURES checks that no painted leaf is read by two elements; GeoTopo went from 140 to 2. Page 23's sine chart
  (frame, dashed guides, legend box) was a ruled TABLE: a grid a drawing crosses, or whose cells overlap, is no
  table now (`vector_chart`). Left: on page 79 a FORMULA and a CAPTION take runs the FIGURE also holds (passes
  after `Figures`). The same on 2203.01017 p8: an illustration (a graphic cluster) that draws a table, whose cells
  `Tables` reads, and on many pages a drawing whose labels a paragraph reads. Tried: the FIGURE reading only the
  leaves no other element reads — the double reads went, but the reflow figure is drawn from its refs, so every
  diagram lost its labels (redp5110 p10 and p11 became empty boxes): reverted. The way is to draw a figure from
  everything painted in its box while the tags keep one owner a node — a writer change, postponed. UA's read-back then
  differs at a formula whose pieces the tagged PDF's own analysis orders otherwise: tried, cutting a marked
  sequence where the reading goes back changed nothing — reverted. FURNITURE: the outline reads running heads.
  Gate READ's « redrawn: the container drifts when written again » failed twice in about ten runs on 2026-12-13.
  Chased on 2026-12-14: 0 drifts in 550 runs of that very case (alone, and between corpus conversions), 0 in a
  dozen full gate runs. Its one known cause is the clock: unpinned, 2 % of the containers drift, every member
  equal and only the ZIP entries' times apart (`JxZip` stamps `JxClock`, two-second steps) — the gates pin
  `SOURCE_DATE_EPOCH`, a harness of your own must too. If it comes back, keep the two containers and diff their
  members before anything else.
- **A rule learnt on one document is a rule learnt on nothing** (Jean-Luc, 2026-12-14: « pas de surapprentissage,
  rester générique »). Before a heuristic change is pushed, run it BEFORE and AFTER over real documents:
  `scripts/real_corpus.sh` (docling's sources, pdfplumber's examples, two of pdf.js'), the reflow EPUB of each, then
  `scripts/reflow_diff.py before/ after/` — headings, paragraphs kept line by line, tables and the words that moved.
  Read every document that moved where nothing should have. First pass (2026-12-14, 28 documents): the
  line-by-line measure dropped a run that held no ink (« 175years »), read a right-to-left paragraph's lines from the
  left, and kept two columns read as one block line by line; « Abstract »'s rule made a bold lead-in a heading. All
  fixed from what the corpus showed, none from a fixture: the synthetic tries did not reproduce them. Open: a figure
  drawing a table (2203.01017 p8) is read as a FIGURE and a TABLE sharing their words; a list whose bullets stand
  apart from their text (Word's « Symbol » bullet at 90 pt, the text at 108: docling's multi_page) is cut by XYCut
  into a column of bullets read before every item — tried: no vertical cut when one side holds only glyph-wide
  marks each beside a line of the other: the bullets joined their items, but a table's narrow column joined its
  neighbour (« QIBM_DB_SYSMONNo », redp5110) and a table was lost (2305.03393) — reverted; the marks must be known
  as markers (`core.ListMarker`), which XYCut's items do not carry.
- Code, a formula's MathML and the tables only white space suggests are deferred to a host's model pass (doc/ANALYSIS.md
  § 8; the engine holds no model) — do not add a heuristic for those. The engine's HALF of that pass is
  `assist` (PageView, Tree, TexMath, FormulaPass): data in, data out, gate FORMULA. Its rules, paid for:
  the view and the tree prompt are a CONTRACT — `Tree.FINGERPRINT` keys every recorded answer, so a change to
  `Tree.PROMPT` makes every recorded answer unreplayable (a paid run on Jean-Luc's machine), and a change to
  what `PageView` writes changes what a recorded id means: move them verbatim or pay again. A formula is kept
  only by the page's glyphs, BOTH ways and COUNTED (`FormulaPass.missing`: nothing invented — a γ for a β —
  and nothing left out — a dropped x_i/x_i, whose letters appear elsewhere, passed a set check and not a
  count); a symbol's writings fold to one (`\cdots` is three dots on the page, `\mapsto` an arrow with its
  bar apart, `\circ` the page's ◦), and a refusal names each character with its code — Windows' console
  draws « ? » for most of them; a fence, a radical or an accent is drawn by the page's fonts their own way, so
  it counts only against leaving out (`TexMath.Formula.decorations`). A formula is cut out of a PARAGRAPH only
  (a list item, a heading, a cell: refused, said); its refs stay the lines' runs, so the reflow writes the
  page's words as its `alttext` and no word is lost. `TexMath` refuses what it does not know BY NAME — never
  add a guess for an unknown command: the refusal is the measure of what to add next. Lists, captions and the tables a page
  DRAWS are not (decided 2026-12-11):
  `Lists` reads an item from geometry, `Figures` places the body's pictures and their captions by geometry
  (doc/ANALYSIS.md 6b), gates FIGURES and REFLOW.
- **A list item is set as one, not only worded as one.** A marker alone (« 1. », « – ») opens many a paragraph:
  the item needs a gap after it, a hang, an indent or a column of the same BULLET under it (never an
  enumerator: a glossary's « z. B. », « z. z. » read as one), and its wrapped lines never go back to the margin (a line
  of dialogue). Real Word and LaTeX lists (docling's multi_page, 2305.03393) showed the two cases the fixtures had
  missed: a bullet 0.84 of its text a tab before it, and a one-line first item with only the column to say so.
  Tried and left: a column of SUCCESSIVE enumerators (« 1. », « 2. »…) as items — an item whose body sits on the
  lines after its label (« 3. Cross cell rule: » then its text) cut the list, and the next ones were renumbered
  from 1 by `<ol>`: the page's « 4. » read as « 1. », worse than one paragraph. TeX's fragmented formulas tried every shape of false item: a single letter « Q. », a bare « 0 »,
  a raised « ◦ » (interior), Adobe's bracket pieces U+F8E5–F8FF and primes — each is excluded by geometry or by
  character class (`ListMarker`). A FIGURE read after an item goes after its LIST: a `<figure>` in a `<ul>` broke
  epubcheck.
- **HTML allows ONE `<figcaption>`**: a figure's captions join in it (epubcheck refused the second). A caption
  is set FOR its picture (centred, within its width or flush with its edge): body text flush at the column's
  margin under a centred drawing is the text going on. The words a drawing holds (a graphic's runs) and the
  one-line labels on its edge come between a picture and its caption in reading order: pass over them.
- **A bookmark skeleton is built before the body**: whatever is appended to a heading lands AFTER the
  headings nested in it. Each heading's own text is gathered apart and put in front (the front matter at the
  root followed the index; « 1 »'s text followed « 1.1 »). An anchor by nearest-y alone was wrong both times
  it fired on a pdfLaTeX book: the title had a word cut in two by the spacer, or the destination sat at the
  foot of the page before (hyperref): match the title ignoring white space, then on the next page.
- **TeX says a font's weight in its name** (`CMBX10`, `SFBX1095`, `SFSX1440`), never in `/FontWeight`:
  `OCDFont.isBold` reads Berry's series, and a math font's italic (`CMMI`) is notation, not emphasis
  (`isTexMath`). A bold TeX label set on its own line is its own paragraph.
- **Rules alone are a ruled table, never a drawing** (`GraphicClusterer.isRule`): pdfTeX paints each rule as a
  thin filled box, and the run of them looked significant enough to engulf the cells' words. Measure a change
- **A table the page DRAWS is detected** (`Tables`, doc/ANALYSIS.md 6c, gate TABLES). Measure a change to it on
  ICDAR 2013 (camelot-dev/camelot, `tests/files/tabula/icdar2013-dataset`: PDFs with `-reg.xml` / `-str.xml`
  ground truth) for region precision and recall AND look at the false ones drawn on their page: a chart's
  gridlines read as a booktabs table, a chart's bars and tags as a grid, a page frame round copy, two tables
  framed side by side as one, a double rule as an empty column cutting a table in three — each was a guard.
  The importer's one run per baseline spans a row's cells: `Tables.cut` splits it BEFORE the lines are built
  (after, the second analysis would segment otherwise — gate AGAIN).
  to it on a corpus AND look at the pictures: the counts hid a chart split in 30 pieces, a figure spread
  into the next column by a white canvas rectangle, captions baked into the image, a heading banner
  swallowing its heading. Geometry there is `ink()`, never `bounds()`: a white fill is paper, a stroke
  reaches half its pen (a straight rule has no area by its bounds and binds nothing).
- A FIGURE's refs must survive the container: `SvgOcdWriter` dissolves a neutral `OCDGraphic` (identity,
  no clip, no blend, opaque) into its children, so `OcdMembers` writes the refs to such a graphic as its
  leaves (`SvgOcdWriter.dissolves`, one predicate) — a ref to it dangled and STABLE/ROUTE went red.
- Word spaces are judged against PDFBox's extractor in BOTH directions: glued (our long words the reference
  never has) and lost (its long words we never produce). A gate change that improves one and is not
  measured on the other has not been measured. The `text_press` fixture and the WORDS gate hold the press
  shapes (justified spaces, results tables, tracking, Tz, offset columns); a line's band is its tallest
  run, never a growing union; an inkless glyph with no text is a space whose ToUnicode was forgotten.
- Column order on a press page is checked with the paragraphs' boxes in content order, page by page — a
  gate that only reads words passes a page read row by row across its columns. Three shapes hid the
  columns: a proto-line cut at 1 em of the LARGER run (a newspaper gutter is ≈ 1 em), a photo or box over
  the gutter (only text cuts the order), a title set tight over a two-column list (`XYCut.headed`).
- A leading is measured where it runs: between the lines of ONE leaf (`Segmenter.bodyLeading`). Measured
  over a whole press page, three columns on shared baselines gave a median gap of 0, and every block of two
  lines — a title on two lines first — was cut in two: half of the « two headings in a row » of a run of annual
  reports. A lone gap is then scaled to its lines' size (a title set solid at 60 pt over 8.5 pt body). The
  `doc_three_columns` fixture is red on the old measure. A screen that holds the whole region (a page's coloured
  ground) screens no row: counted, it raised the floor under every valley, a contents grid lost every row cut
  and was read line by line across its cells (`doc_grid_background`). Declared WORDS end on a whole word
  followed by a space: « grid, » or « trade, » never match « grid » — three fixtures of this session paid for it. And
  WORDS folds every run of white space: it cannot see a paragraph cut in two — check that on the Markdown's
  LINES (the FURNITURE block of md checks), or the fixture is green on the code before (paid for twice).
- XY-Cut's profile is one bucket a point, and its gap thresholds were tuned WITH that rounding (an edge rounds
  down into the bucket it ends in: a 6.1 pt gutter counts 5). Measured at a quarter point (2026-10-25), it cut
  the last row of a contents grid right, but also split label and value on one line, a code listing's spaces
  and some 3 % more blocks of a run of annual reports, with more words lost against pdftotext: not shipped.
  A finer profile needs its thresholds re-tuned with it, on the whole corpus.
- A title of two lines at display size (80 pt) split in two (2026-10-25): its second line, wide enough to
  bridge the columns under it, was pulled out as a cross banner and put back as a leaf of its own —
  `Segmenter.titleGoesOn` rejoins the next line of a display title across leaves. Judging XY-Cut's row cut by
  the lines facing it instead merged wide-set lists of lines in three fixtures: tried, reverted. And a 9 pt
  line set under a 103 pt word lies inside the band its descenders reserve: `Liner` now keeps runs stacked one
  above the other (size ratio 2, across over half the narrower) on two lines (`doc_display_spread`).
- A page whose title and lead cross every gutter, with labels set ABOVE them, leaves XY-Cut no cut and
  `headed` does not apply (the wide items are not wholly above the rest): it reads row by row across the
  columns. Tried (2026-10-25): a wide item no other stands beside is a row of its own, the region cut over
  and under it. At the line level it cut every wide paragraph into lines (cuts 10 → 25); at the block
  level it fixed that page's column order, but the bottom box still came between a column and its sequel,
  and three new mid-sentence cuts appeared in other reports: a trade, not a gain — reverted. What is left of those pairs is a grid of short
  titles side by side read row by row (a contents page), not a leading.
- **Style rules** (`StyleRoles`, `styleRoles`, target `styles`): the caller's rules match a block's DOMINANT
  style and decide first. First design let an unnamed style fall back on the heuristic: one rule on a
  bookmarked thesis switched it from its bookmarks' tree to the heuristic's and 35 headings became 364. So
  the rules ARE the structure (unnamed = body text, `*=auto` to ask for the heuristic), and the styles
  target hands back the present verdict as a rule string to edit. « skip » in that table means NO block of
  the style is in the tree (labels inside drawings), never a majority: by majority, a style half in figures
  dropped its body text from the round trip.
- A line-final hyphen is judged by the document's own words (`OCDIndex` `Vocabulary`, mirrored by `ocd.js`
  `keepsHyphen` for read-aloud and search — the bench `hyphens.mjs` fails when they drift): the compound
  written whole keeps it, the word written whole drops it, else lowercase → rejoined, capital → kept; never a
  space. Every wider guess (both halves are words) traded compounds for syllable breaks one for one.

## 6 · Client traps (Prism, the Inspector, Jexter)

`references/ui-seam.md` is the architecture and the hard rules; `scripts/bench/README.md` the scenarios.
**Run the bench after ANY client change** — every client defect this project found was invisible to the
Java gates. The traps that cost the most:

- **A book's script never runs as Prism.** Members are served from Prism's own origin into frames the tools
  reach into, so a `<script>` in a page ran on open and a `javascript:` link on click, both able to call the
  app's `/api`. The worker serves every member with `script-src 'none'` (`prism-sw.js` `BOOK_CSP`): the tools
  drive frames from the parent, which the frame's policy does not touch, and the engine drops a link that is
  not http/https/mailto besides. Never `sandbox` the page frames instead: the tools need their documents
  scriptable from outside. Bench `bookscript.mjs`.
- **A frame is its own document**: a global the chassis gets from qry (`$`, `$.clamp`) is not there in the
  Inspector's stage frame, which imports qry itself — a find-and-replace of `clamp(` into `$.clamp(` once killed
  the Inspector's viewer and wrote `font:… $.clamp(…)` into Augment's CSS, inside containers. Read a replace's
  hits in strings and frames before committing it.
- **A view mode keys its look on the frame's `<html>`**, never on the page `<svg>`: `persist` writes the svg, and
  a pick mode's class on it rode into the member (`class="pg-crop-pick"`).
- **Draw in DOM order, read in `data-order`.** A page is stored in PAINT order; anything that paints,
  hit-tests or measures takes the DOM as it stands, anything that READS (search, read-aloud, Flow,
  extraction) re-sorts first through `ocd.js` `inReadingOrder`. Backwards is silent: only the words
  come out wrong, on exactly the pages where the order was worth stating.
- **The chrome contract**: anything a tool injects into a page carries `data-ui` and is stripped by
  `OcdPage.xhtml()`; a frame stylesheet goes through `book.frameCss`. A view mode never sets an
  ATTRIBUTE on a content node (it rides into the member) and is re-applied to a reloaded frame.
- **A tool that only LOOKS writes nothing**; anything that writes is a verb the reader presses
  (Redact's verdict vs its item list, which every export passes to `--redact`).
- **The client and the engine are two authors of one grammar**, and nothing makes them agree. After any
  grammar change, list every `data-*` the client uses that the writers never state:

  ```bash
  grep -ohE 'data-[a-z][a-z0-9-]*' src/sugarcube/jexter/ocd/io/*.java | sort -u > /tmp/eng
  grep -ohE 'data-[a-z][a-z0-9-]*' $(find src/sugarcube/jexter/ui -name '*.js' -not -path '*vendor*') | sort -u | comm -23 - /tmp/eng
  ```
  Chrome names (`data-ui`, `data-icon`…) are expected; a grammar name there is a bug (once: the
  blanks, the paragraph kinds and every font metric).
- **A regex parser owes you what the DOM would do**: decode entities in ONE pass, anchor attribute names
  (`d` matched inside `id=`).
- **Fix the CLASS, not the instance.** When a symptom is reported, enumerate its siblings — every view
  mode, every node kind, every nesting level, every tool — and check them all. A bug reported three
  times in different clothes is a class treated as an instance.
- **A hardcoded list of tool ids** is this codebase's recurring defect, and it comes in pairs (CSS and
  JS): a condition is a STATE (`body.has-drawer`), never a name.
- A `const` read by module-init code is declared ABOVE it (TDZ; `node --check` passes it, CI's TDZ step
  and a page load do not). Never a backtick inside a CSS template literal.
- Centred content that can outgrow its box is `safe center`. A rule that re-shows an element restores
  what it was (`display:flex`, not `block`).
- Inside a CSS-scaled frame, pointer coordinates are UNSCALED and `getBoundingClientRect` ignores a
  turned frame: map with `prism.frameToClient`. `getScreenCTM` stops at the SVG viewport.
- Focus given in a pointerdown capture is taken back by the default action: `preventDefault()` and
  focus on the next task; focus the iframe itself.
- `pointer-events: bounding-box` on BOTH runs and paragraphs: glyph outlines are the only painted
  geometry, and the gaps lose the pointer. Verify by sweeping points, not one hover.
- A `$('#id')` with no element warns on every boot — diff the modules' ids against `index.html`.
  `installLogCapture` wraps `console.*`: read the message, not the reported line.
- **Verify a style with computed styles**, not screenshots alone; check the EMPTY state of any surface
  whose controls act on a document (the footer hides without a book).
- An unfinished tool is `experimental: true` — hidden outside dev mode (Ctrl/Cmd+Shift+D), never
  removed; shipping it is deleting one word.

**A green bench can have measured nothing.** Say which engine build is behind `/api/convert`
(`JEXTER_CP_FULL`, or `JEXTER_CP` + `PDFBOX_JAR`); drive with `page.mouse` and `page.keyboard`, never a
synthetic `dispatchEvent` (it bypasses hit-testing and focus); a handle on the frame's edge is one pixel
outside it; a scenario that selects nothing must FAIL, not print `null`. Three scenarios once read a
dead attribute and asserted nothing for weeks.

**File System Access in the sandbox**: `jexter_hotfolder.mjs` stubs `showDirectoryPicker` with OPFS
directories — real handles, cloneable into IndexedDB.

## 7 · Commands for Jean-Luc's machine (Windows, PowerShell)

He pastes what he is given. Every rule was paid for.

- Start with `cd C:\Projects\SugarcubeJexter` — absolute paths; he has several repos open.
- **One command per line, never a backtick continuation**: a fragmented paste turned git's help text into
  seven files at the repo root (names ending in `.`, which Windows cannot delete without
  `[System.IO.File]::Delete('\\?\' + $_.FullName)`).
- A destructive command gets a dry run first, as its own line (`… | Select-Object Name, Length`).
- `git config --global core.pager cat` before any `git diff`/`git log`; prefer `--stat`.
- A commit plan states every file and flags the ones that are not this session's; a NEW file (`??`) is
  the one an incomplete `git add` drops without a word.
- PowerShell 5.1: git's stderr shows as a red `NativeCommandError` on success; a UTF-8 `—` displays as
  `ΓÇö` (the commit is fine); an argument with embedded `"` is split before reaching `gh`; a 400-char
  here-string line is cut by PSReadLine. Notes for `gh` go through a file written UTF-8 without BOM.
- Delivered archives: `rm -f` before `zip` (it ADDS), no brace expansion in the sandbox shell, `unzip -l`
  before shipping.

## 8 · Release

A release is a commit on `main` plus a tag — the public history is never rewritten again (clones and
forks exist). The build is the `nimbus` skill's: `node nimbus-jexter.cjs --run=build <abs path>` leaves
`_artifacts/sugarcube-jexter.jar` and `_artifacts/SugarcubeJexter-<v>-win.zip`; `typst compile
doc/typst/jexter.typ jexter-overview.pdf` the overview (gitignored, a release asset). jpackage names the
main launcher after `--name` (`SugarcubeJexter.exe`), the others after their label (`Prism.cmd`); the
`.exe` is javaw — headless work goes through `Jexter.cmd`. Verify a touched class in the shipped jar with
`javap -p -cp _artifacts/sugarcube-jexter.jar <Class>`.

```powershell
git tag -a v1.1.0 -m "Sugarcube jexter 1.1.0"
git push origin v1.1.0
gh release create v1.1.0 $assets --title "Sugarcube jexter 1.1.0" --notes-file $f --latest --verify-tag
gh release view v1.1.0 --json assets --jq '.assets[]|[.name,(.size/1048576|floor)]'
```

A release left as a DRAFT (its tag deleted and recreated) refuses `--latest`: `gh release edit
--draft=false --tag …` first, then `--latest`. Never open a commit title with lowercase `jexter`.

**A draft's assets are what was built at its tag, not what the tree says now.** The v1.0.0 draft (built
from the root commit) carried the private service's name — in `jexter-overview.pdf` and in `backend.js`
inside the jar — after the tree had been cleaned, and the engine before the 2026-10-22 bounds. It was
never published: deleted, and 1.1.0 released from `main` instead. Before publishing any release, scan
EVERY asset for the banner's names (`pdftotext` on the PDF, `unzip` + `grep -ril` on the jar), not only
the tree. The history keeps the name (a public domain, no secret); it is not rewritten — clones exist.

**jexter is a LIBRARY first.** Moving or renaming a public class breaks consumers on THEIR machine (CI
compiles jexter, not them): read the private consumer notes (`repo-skills`) before any such move, and
put the new launch line at the top of any delivery mail. `ConvertOptions` lives in `core`.

## 9 · Boundaries and the roadmap

- Projections of the model (PDF/UA writer, the redaction checker and remover, comparison) belong in
  this repo; product workflows built on the engine live outside it — never in the repo, `doc/` or here.
- Chosen sequence: redaction checker → PDF/UA writer + veraPDF gate → a tables/figures pass in Prism.
  Redaction as built: `references/redaction.md`. The PDF/UA writer is built (2026-12-13, `PdfTags`, option
  `tagged`): the fixture corpus, GeoTopo, multicolumn and py-pdf's tagged sample all pass veraPDF's PDF/UA-1
  profile; veraPDF is run by hand (§ Already built), not in CI.
- Page-scoped edits: `OCDReader.readPages` + `--to=patch` return only the members an edit changed —
  EVERY one of them (a purge of `meta.json` once ran on the server and was discarded).
- Open: a source JPEG with a soft mask is decoded at import and comes back Flate (keeping the DCT bytes
  needs the model to carry the mask beside the image); CMYK images still use PDFBox's default profile.
- TODO (2026-10-25, found running the gates on a run of designed annual reports; reproduce on such a file):
  - PIXELS: the model's render differs from PDFBox by ~2 % on two pages of one report (a diff map tool:
    render both, paint the pixels apart) — the one product-facing fidelity item.
  - The direct render (`PdfRenderer`, diagnostic only) differs ~80 % on one page, ~6 % on another, while the
    model's render matches PDFBox: the direct path paints what the importer does not, or the reverse.
  - MODEL: a page's clip count drops on the OCD round trip (6 → 0) with no node field and no pixel changed —
    check whether the writer drops unreferenced or duplicate clips (then the gate counts the wrong thing).
  - FURNITURE: one running line (t2) read into the heuristic tree.
  - Reading order: two contents titles side by side glued into one (a page number hanging into a ~6 pt
    gutter, counted 4 by the 1 pt profile — see the XY-Cut rounding note above); a box read in the middle of
    a column's sentence (the rows-of-wide-items trial above).

## Git and this skill

Work in the clone and push straight to `main` (Jean-Luc pulls before touching his copy). Every push
runs the CI gate — reproduce it first (§2): a red `main` is a red badge on a public repo. Write LF. A
shallow clone pushes a thin pack only after `git fetch origin main`. Produced files never enter git
(`_*`, `target/`).

**The skill rots like the code, and a rotted skill sends the next session off to rebuild.** A rename is
done when this folder is swept too — `SKILL.md`, `references/*.md`, every script, and the root's
`ARCHITECTURE.html` — and at least one
documented command per section has been RUN (CI compiles the Java scripts; nothing runs the Python or the
bench). Commit a skill change with the change it records; put a correction where the wrong claim was;
a current-tense instruction naming something gone is a defect. Keep it to procedures and traps: the
history of how a trap was found belongs in git, not here. `authortext.mjs` names dead v1 attributes on
purpose, to catch their return.

```
references/  jdk-sandbox · features (the fixture catalog) · corpora (real-PDF sources, the outline-GT corpus)
             ocd-facts (facts contract) · diagnosis (symptom → cause) · ui-seam (READ FIRST for client work)
             ocd-container (READ FIRST for format work) · pdf-forensics (the other engines, Acrobat)
             production-audit (the release bench) · redaction
scripts/     setup.sh · build.sh · RenderPdf/RenderOcd · compare.py · render_html.py · batch_score.py
             TextFid · Rich · SigDump (the signals a model's pass reads: a refactor diffs to zero) · Bench (warm first)
             OcdFacts + verify_pipeline.py (structural facts per stage) · StructDump + score_outline.py
             the probes (§ Already built) · predictor_rows.py · glyph_probe.py
             fetch_corpus.py · fetch_wild_corpus.sh (178 real PDFs from reader test suites: RUN IT — it found
             what every synthetic feature missed) · make_*.py (fixtures) · production_audit.sh
             ProbeMedia · FontLoop · Forge — the callers of JxMedia and Foundry, kept so the capabilities stay checked
             ocd_page_bench.mjs · bench/ (the Chromium scenarios, prism_bench.mjs, README.md)
```
