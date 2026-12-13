# Sugarcube jexter

**A faithful, *structured* document engine built on one normalized model — OCD.**

Sugarcube jexter (artifactId `sugarcube-jexter`) parses a PDF with
Apache PDFBox, normalizes it into a single in-memory model — the **Open Canonical
Document** (**OCD**) — and writes it back out to PDF, EPUB3 fixed-layout
(**epubcheck-validated**), **reflowable HTML**, SVG, or the self-contained
**OCD-EPUB** (`.ocd.epub`) working format.

**Rendering first, structure second — in that order, always.** The presentation is
what may never regress: a page is stored in PAINT order, so drawing it in document
order reproduces the document exactly, with no structure involved. The logical layer
is recovered ON TOP of a rendering that is already right, and it is purely additive —
it states things BY REFERENCE and never moves a pixel. Reading order is the clearest
case: it is stated in `data-order`, only where it differs from the paint order, so a
consumer *draws in DOM order and reads in `data-order`* (see `doc/FORMAT.md` §B3).

Beyond faithful presentation it
recovers a **logical structure layer** — reading order, headings, paragraphs, figures and
the tables a page draws by geometry (richer roles — lists, captions, borderless tables — from tagged-PDF
ingestion, or a language model's pass run by the host), accessibility text — and embeds
**audio/video** as first-class resources. PDFBox is both the parser
**and** the reference rasterizer, so the raster fallback and the fidelity check
agree by construction. The on-disk format — a valid fixed-layout EPUB that is
also the lossless model container — is specified in
[doc/FORMAT.md](doc/FORMAT.md): Part A the container, Part B the page & font
grammar.

```
PDF ─[pdfimport.PdfImporter]→ OCDDocument ─[write.*]→ PDF · EPUB · HTML · SVG · MD
                            (the model)        ├─[ocd.io]→ OCD-EPUB ─[ocd.io.OCDReader]→ OCDDocument
                                               └─[ocd.render.OCDRenderer]→ raster
```

## Features

- **Faithful conversion** — text (faces, sizes, colours, TJ kerning, rotation,
  z-order; word spaces are re-derived from glyph geometry, not trusted from the
  source), vectors (fills, strokes, dashes,
  caps/joins/miter, bézier, opacity, blend modes, even-odd winding), images
  (RGB/gray, scaling, **rotation**, inline & XObject, JBIG2), and **clipping**
  (deferred clip regions, per-glyph self-clips dropped).
- **Real, selectable text** — glyph outlines are re-emitted as embeddable fonts
  with a reverse cmap, so output PDFs/EPUBs carry searchable text, not just shapes.
  (The OCD-EPUB container stores every font once in `pages/fonts.svg` — outlines,
  metrics, cmap; an embeddable `.ttf`/`.otf` is recompiled on demand when a
  PDF/EPUB is written.)
- **Structured & accessible** — a logical structure tree (reading order via
  recursive XY-cut, **headings, paragraphs, figures and ruled tables** by geometry; lists,
  captions and borderless tables from **tagged PDF (PDF/UA)** ground truth, or from a structure a
  host's language model gives back), carrying alt text and language; projected to EPUB navigation +
  EPUB Accessibility 1.1 metadata, and to a **tagged PDF (PDF/UA-1)** — the tag tree, artifacts, `/Lang`,
  title and `pdfuaid` — that paints exactly as the untagged one (`--tagged=true`).
- **Accessible fixed layout** — the fixed-layout EPUB lays a TEXT LAYER over each page's
  facsimile (hidden from assistive technology): the structure's words as semantic HTML in
  reading order (headings, paragraphs, lists, tables with header scopes, figures and their
  captions, formulas, links), each line a transparent box set on its own glyphs — selectable,
  searchable, read aloud, explored by touch — the running furniture left out; each page titled
  and marked as a page break, a page-list and landmarks in the nav, and EPUB Accessibility
  metadata that claims WCAG 2.2 Level A at most, and only when every figure is described.
- **Reflowable HTML** — semantic HTML5 (headings, paragraphs, lists, tables,
  figures, `<video>`/`<audio>`) generated from the structure tree, beyond the
  fixed-layout SVG/EPUB facsimile; in one of four looks (`look`: the book's own
  identity measured on its pages, or `book`, `clean`, `editorial`), the reflowable
  EPUB embedding the OFL fonts its look reads in, cut down to its characters.
- **Embedded media** — audio (mp3) and video (mp4) as first-class resources and
  content nodes, with manifest dimensions/duration/size/hash.
- **Font compilers** — `GlyfOtf` (TrueType/glyf, embeddable by PDFBox and
  browsers) and `CffOtf` (native cubic CFF, for web/EPUB). Fonts get explicit slug
  ids (`CambriaMath`, `ArialMT-Bold`).
- **Font repair** — corrupt embedded TrueType `post` tables are patched so the
  real glyphs render instead of falling back to Arial.
- **Three web apps** (zero-dependency, JDK HTTP server, no JavaFX) sharing one
  front-end look — glass chrome, Poppins titles, the Sugarcube blue — on the qry 3 stack, vendored
  under `/shared/` with Poppins and the line icons: nothing is fetched, they work offline:
  - `Prism` — the jexter document workbench: open a PDF (the engine lifts it) or an
    OCD-EPUB (served as-is), pages render **natively** — the book is unzipped in the
    browser and served to iframes by a Service Worker; nothing is uploaded. Reader
    (scroll / page / spread, anchored zoom, editable pager), page-scoped **search**
    (case- and accent-folded, click-to-locate), **read-aloud** (per-page language,
    furniture skipped, paragraph prosody), an **edit mode** (media augmentations),
    a **Pages** tab — organise the document on a light table (move, insert a blank,
    duplicate, delete; the engine remaps the outline, the links and the structure),
    crop a page with handles or by the numbers, turn it —
    and an **Analysis** mode — **Display bounds** / **Display flow** overlays (roles
    in the gutter, reading-order arrows) with a bidirectional page DOM tree. A
    **Settings** drawer carries the conversion toggles (applied at import and at
    export). **Export** to PDF · EPUB PRISM (the OCD model) · EPUB FL · HTML ·
    Markdown, each through the browser save dialog under the document's name.
    **F2** opens the log console (client + server `JxLog` over SSE, level filter).
  - `PDFInspector` — see exactly what PDFBox produces: the **COS** object tree,
    the reference raster (with **PDFBox · Direct · OCD · OCD-reread** rasterizers
    side by side), and text extraction — with no Jexter conversion in between.
- **`Jexter`** — regenerate a clean, normalized PDF (repaired fonts, regular
  structure) with a selectable text layer or outlined glyphs: a window, a CLI over a
  file or a folder, and a hot-folder daemon.
- **Redaction, proven** (`sugarcube.jexter.redact`) — two verbs on one model.
  **Audit** — *is this PDF actually redacted?* A geometric query, no rendering: an
  opaque box painted **over** text or an image (paint order is the test) is
  reported with the hidden text itself as the proof; `/Redact` annotations never
  applied are reported too. **Redact** — nothing is covered, what is under a zone
  is *removed*: glyphs, vector fills, image **pixels**, annotations, links,
  fields; then the result is audited and the export only happens when it is
  clean. `--redact=audit` repairs a badly redacted PDF in one pass, keeping its
  look (the covering boxes stay, what they hid is gone). Pixel-identical outside
  the zones. In Prism, the **Redact** tab answers the question on entry,
  without being asked: the audit runs by itself and paints what is still under the
  boxes in red (hidden text on hover), as a verdict that writes nothing — **Repair**
  is what turns those findings into zones. Then pick a zone (drag), a block (click; Shift =
  one run), the whole page, or Find a regex — the engine returns each match's
  exact glyph span (`--to=zones --match=…`); every item previews at once, opaque.
  Apply is page-scoped (`--to=patch`): the engine reads only the touched pages,
  proves the zones clean and returns just the changed members — those pages,
  their images, `structures.json` — which are put into the open container and
  reloaded. Export applies whatever is still pending, in one pass. `--redactMeta`
  also clears title, subject, authors, keywords and custom metadata.

## Requirements

- **JDK 21 or newer** (the code targets 21; a newer JDK builds and runs it unchanged)
- Two jars in `lib/` (already vendored): `pdfbox-app-3.0.7.jar` (PDFBox + FontBox
  + commons-logging, shaded) and `jbig2-imageio-3.0.5.jar` (JBIG2 image decoding).
- No jar for JPEG 2000: PDFBox needs the JAI tools for `JPXDecode` and they are not
  shipped, so the JJ2000 codec is vendored as source in `src/jj2000/` and compiles
  with the tree. Nothing to install.
- BouncyCastle is only needed at runtime to open encrypted PDFs (optional).

## Build

`nimbus-jexter.cjs` is the build — zero npm dependencies, straight `javac`/`jar`/`jpackage`,
the same `-Xlint:all -Werror` gate as CI. It opens a local deck, or runs headless:

```bash
node nimbus-jexter.cjs                      # deck: jar · build (jar + app-image)
node nimbus-jexter.cjs --run=jar  $(pwd)    # _artifacts/sugarcube-jexter.jar
node nimbus-jexter.cjs --run=build $(pwd)   # + _artifacts/SugarcubeJexter/ (bundled runtime, one .exe per tool)
```

Or compile directly with the bundled jars (`lib/`):

```bash
javac --release 21 -Xlint:all -Werror -cp "lib/*" -d target/classes $(find src -name "*.java")
```

`mvn -q package` works too (IDE convenience; the `pom.xml` points at the same jars).

Then the functional gate, as CI runs it — any OS, nothing to install beyond the JDK and Node:

```bash
node nimbus-jexter.cjs --run=test           # compile, build the corpus, ALL GATES GREEN (~30 s)
```

> On Windows / PowerShell, use `;` as the classpath separator instead of `:`
> (e.g. `-cp "lib/*;target/classes"`).

## Run

```bash
CP="lib/*:target/classes"

# Convert + rasterize a page (0-based page index, dpi) → PNG
java -cp "$CP" sugarcube.jexter.pdfimport.PdfImporter in.pdf 0 out.png 144

# Convert to any projection — the one CLI for every target. The target is inferred
# from the output extension (or --to=pdf|epub|epub-reflow|html|md|ocd|svg), and
# any ConvertOptions / export key passes through as --key=value (e.g. --page=2,
# --selectable, --renderAnnotations=false). No args → a drop-a-file window.
java -cp "$CP" sugarcube.jexter.Conversion in.pdf out.epub
java -cp "$CP" sugarcube.jexter.Conversion in.pdf accessible.pdf --tagged=true   # tagged PDF, PDF/UA-1
java -cp "$CP" sugarcube.jexter.Conversion in.pdf page.svg --page=0

# Page set — the pages the output holds, stated as the RESULT (1-based): omission deletes, order
# reorders, repetition duplicates, "+" inserts a blank. Composes with every target.
java -cp "$CP" sugarcube.jexter.Conversion in.pdf pages1-3.pdf --pages=1-3      # extract
java -cp "$CP" sugarcube.jexter.Conversion book.ocd.epub out.ocd.epub --pages=6,1,+,3-4

# Normalize a PDF through OCD (PDF → OCD → PDF); --outline = vectorized glyphs,
# --<key>=<value> for any ConvertOptions setting (e.g. --mergeGlyphClips=false)
java -cp "$CP" sugarcube.jexter.ui.jx.Jexter in.pdf out.pdf

# Redaction — audit (exit 1 = recoverable) and apply (written only when the result audits clean)
java -cp "$CP" sugarcube.jexter.cli.Redact audit in.pdf [--json]
java -cp "$CP" sugarcube.jexter.cli.Redact apply in.pdf out.pdf                 # --redact=audit: repair the boxes
java -cp "$CP" sugarcube.jexter.cli.Redact apply in.pdf out.pdf --redact="1:160,696,66,14;3:72,700,200,12"
# the same through the one entry point (and /api/convert): --to=audit, --redact=… on any target
java -cp "$CP" sugarcube.jexter.Conversion in.pdf audit.json --to=audit
java -cp "$CP" sugarcube.jexter.Conversion in.pdf out.md --redact=audit
java -cp "$CP" sugarcube.jexter.Conversion in.pdf zones.json --to=zones --match='\d{4}-\d{4}'   # every match, as zones

# Prism — the document workbench (PRISM reader chassis + engine API); --serve = dev URL only
java -cp "$CP" sugarcube.jexter.ui.prism.Prism [--port N] [--web DIR] [--serve]

# Raw PDFBox inspector (COS tree / reference raster / text)
java -cp "$CP" sugarcube.jexter.ui.pdf.PDFInspector
```

## Project layout

`nimbus-jexter.cjs` at the root is the build orchestrator — zero npm dependencies, run
it with `node nimbus-jexter.cjs`. Everything else is the engine, all under
`sugarcube.jexter`:

| Package | Responsibility |
|---|---|
| `core` | The `Jx*` toolkit: `JxPath` (single path type), `JxStroke` (the pen: width, cap, join, miter, dash — for paths and text alike), `JxTransform`/`JxRect`/`JxPoint`, `JxColor` (sRGB int argb), `JxStringer` (streaming JSON), `JxJson` (JSON parser), `JxMedia` (mp4/mp3 probe), `JxName`/`JxNum`/`JxText`, `JxZip`, `JxLog` (thin `System.Logger` facade). |
| `ocd.model` | The model (28 classes, `OCDIndex` the read-out among them). *Presentation:* `OCDNode` (sealed → `OCDText`/`OCDPath`/`OCDImage`/`OCDGroup`/`OCDMedia`/`OCDBreak`), container subtypes of `OCDGroup` (`OCDParagraph` — text block with `OCDBreak` line breaks, `OCDLayerContent` — bound to an `OCDLayer`, `OCDGraphic` — clustered vector drawing), `OCDMedia` (sealed → `OCDVideo`/`OCDAudio`), `OCDGradient` (linear/radial fill on `OCDPath`), `OCDFont`/`OCDGlyph`, `OCDClip`, `OCDLayer`, `OCDPage`, `OCDDocument`. *Annotations:* `OCDLink`, `OCDAnnotation` (review markup), `OCDFormField` (AcroForm widgets). *Logical:* `OCDMeta`, `OCDOutline`, `OCDStructNode` (a structure-tree node) + `OCDStructure` (a named, provenance-carrying tree; a document holds several). |
| `ocd.io` | The OCD-EPUB codec, read and write side by side: `OCDReader` (the container — three tiers: skeleton, one page, full model) + `SvgOcdReader` (a page, the font sheet `pages/fonts.svg`), the inverse of `OcdEpubWriter` + `SvgOcdWriter` + `OcdMembers`; `SvgPaint` (the SVG paint of a node, shared with `write.SvgWriter`), `EpubPackage` (the EPUB3 package the three EPUBs share), `OCDVocab` (the serialization vocabulary). |
| `ocd.render` | `OCDRenderer` (model → Java2D raster) + `BlendComposite`. |
| `ocd.analysis` | `Cleaner` (flatten to the ink base — drop blank glyphs/runs and `OCDBreak`s, splice render-neutral wrappers, mint leaf ids) → `Liner` / `Segmenter` (line clustering + recursive XY-cut block segmentation on the shared `XYCut` engine, which also owns reading order via `XYCut.order`) + `Spacer` (the single word-space authority) + `Paragrapher` (one `OCDParagraph` per block, `OCDBreak` line breaks); `StructureBuilder` / `BookmarkStructureBuilder` (heuristic & PDF-bookmark structure trees), `Furniture` (running header/footer — single authority), `GraphicClusterer` (vector clustering → `OCDGraphic`), `FontProfile` (heading typography), `LanguageDetector`, `BlockSignals` + `StructureReconciler` (what a host's model pass reads, and the one hierarchy it needs: doc/ANALYSIS.md § 8), `AnalysisStages` (pipeline-stage projection for Prism). |
| `pdfimport` | `PdfImporter` + `PdfStreamEngine` (paths, glyph runs, MCID tracking), `FontExtractor`, `TaggedStructureBuilder` (PDF/UA), `PdfRenderer`. The only PDFBox-coupled **import** layer (`write.PdfWriter` uses PDFBox for PDF export). |
| `font` | `GlyfOtf`, `CffOtf`, `JxFont` (facade + reverse cmap), `Foundry` (build an embeddable font from traced glyph outlines). |
| `trace` | From-scratch **Potrace** raster→vector tracer (`Potrace`, `MedianCut`, `Bitmap`, `TracedShape`, `TraceOptions`, `Tracer`): a raster image → `OCDGraphic`, no PDFBox. See [doc/TRACER.md](doc/TRACER.md). |
| *(root)* | `Conversion` — the one entry point + target registry (PDF · EPUB · EPUB-reflow · HTML · Markdown · SVG · OCD-EPUB) and CLI; `WriterCli`, its drop-a-file window. |
| `write` | The projections, one contract (`write(doc, OutputStream, ConvertOptions)`): `PdfWriter` (+ `PdfTags`, its tag tree when `tagged`: PDF/UA-1), `EpubWriter` (fixed-layout) + `ReflowEpubWriter` (reflowable) over the shared `ocd.io.EpubPackage`, `HtmlWriter` (reflowable), `SvgWriter`, `MarkdownWriter` (the readable view a model consumes). |
| `redact` | `RedactionAudit` — what is still under the boxes (the `audit` target); `Redactor` — remove it, then prove it with the audit (the `redact` option, applied before any projection). |
| `bind` | The host bindings: `TesseractOcrClient`; `OcrEngines` binds it from the environment. No language model: that is the host's (doc/ANALYSIS.md § 8). |
| `cli` | `Redact` — the audit/apply CLI with exit codes. |
| `ui` | `WebApp` — shared zero-dep HTTP-server base (single-instance, sidecar MIME, the `/shared/` root); `ui.shared/web` — what the three apps share, served at `/shared/`: the Sugarcube mark, `sugarcube.css` (the one look: qry knobs, Poppins, dialog signature), `js/icons.js` (the apps' line icons: Lucide drawings registered with qry's `icons.add`), the client OCD grammar and document authority (`js/ocd.js`, `js/book.js`, `js/shot.js`), and `vendor/` (qry 3, fflate, Poppins). Pages render natively — there is no client renderer. |
| `ui.prism` | `Prism` — the document workbench: fixed-layout reader (Service-Worker-served pages), editor (media augmentations), Pages (light table: order, insert, duplicate, delete; crop as the page window, rotation as page metadata), Redact, Analysis mode (bounds/flow overlays, page DOM tree, Inspect), search, TTS, exports. |
| `ui.pdf` | `PDFInspector` — the raw PDFBox web inspector (standalone, same look as Prism). |
| `ui.jx` | `Jexter` — a standalone **PDF normalizer** (crude PDF in, clean selectable PDF out): drag-and-drop `WebApp` **and** headless — single file, folder batch, and a `--hotfolder` daemon (`--recursive` mirrors the sub-tree, `--threads` runs in parallel, `--done` moves each processed source into a `Done` sub-folder (or any folder: `--done=<path>`), `--suffix=` names the outputs as the window's Settings do, outputs written atomically; a source delivered again under the same name is normalized again). The window's Settings (gear, top right; a **?** beside an option explains it) hold where results go, the name ending, how many PDFs convert at once and the hot folder; the command line does not read them. `Jexter` is the engine + server; `JexterCli` owns the headless orchestration. |

`test/` holds the functional gate CI runs on every push: `test/Gates.java` builds the
fixture corpus (`test/Fixtures.java`, PDFBox only) into `target/corpus` and gates it
(`node nimbus-jexter.cjs --run=test`) — reproducibility of every target, byte and model round-trips, the read tiers,
clip references and hostile containers.

**Model invariants:** page user space is Y-up; geometry is local + per-node
transform (glyphs in em, images/media in the unit square, paths in page space);
colours are sRGB `int` argb with alpha folded; bounds are derived, never stored;
identifiers are 1-based with `0` reserved as a sentinel; presentation and the
logical `OCDStructNode` tree are separate (the latter references content and never
alters pixels).

## Documentation

**[ARCHITECTURE.html](ARCHITECTURE.html)**, at the root, draws the whole engine in one page: the layers and
who may call whom, the model, the container, the analysis pass, the interfaces, the client, the main flows,
the bounds and the gates. Open it in a browser from a clone; it needs nothing else.

Four documents under [`doc/`](doc/), one per subsystem:

- **[doc/FORMAT.md](doc/FORMAT.md)** — the **OCD-EPUB** working format, normative.
  *Part A* is the container (OCF layout, manifest, the `ocd/` JSON members field
  by field); *Part B* is the page & font grammar, the strongly-typed SVG dialect
  the pages are written in (`data-version="4"`).
- **[doc/ANALYSIS.md](doc/ANALYSIS.md)** — the geometry-first structure recovery
  pass: single-authority stages, XY-Cut++ reading order, nav-guided heading
  recovery, and what is deliberately deferred. `ocd/analysis/Analysis.java` remains the
  authority on the stage order; this document carries the reasoning and the
  measurements behind it.
- **[doc/FRONTEND.md](doc/FRONTEND.md)** — the HTTP **convert contract** shared by
  the Prism server and the conversion service, the transport seam (`backend.js`),
  the layout, and the three-layer tool architecture of the Prism workbench.
- **[doc/TRACER.md](doc/TRACER.md)** — the from-scratch Potrace raster→vector
  tracer (`sugarcube.jexter.trace`), with measured rasterize-back fidelity.

The Typst source of the technical overview lives in
[`doc/typst/`](doc/typst/) — see its `README.txt` to build the PDF.

## Third-party

- Apache **PDFBox** & **FontBox** — Apache License 2.0.
- **jbig2-imageio** — Apache License 2.0.
- **JJ2000** — the JPEG 2000 codec, vendored as source under `src/jj2000/`
  (159 files, the decode path only — no encoder, no image writers). Copyright © 1999/2000 JJ2000 Partners — see
  [LICENSE-JJ2000](LICENSE-JJ2000). Its notice must be reproduced in every copy
  and derivative work, and its grant covers JPEG 2000 conforming products.
- **BouncyCastle** (optional, runtime) — MIT-style Bouncy Castle license.
- **qry 3** (MIT), **fflate** (MIT), **Poppins** (OFL) and **Lucide** drawings (ISC) — vendored in
  `src/sugarcube/jexter/ui/shared/web/vendor/` with their licences; the web front-ends fetch nothing.

## License

Sugarcube jexter is **dual-licensed**.

- **Open source — AGPL-3.0.** It is free software under the GNU Affero General
  Public License v3.0 — see [LICENSE](LICENSE). You may use, modify, and
  redistribute it freely, **including over a network**, provided your derivative
  works (and any service built on it) are also released under the AGPL-3.0 and
  their source is made available to users.
- **Commercial.** If the AGPL's copyleft does not fit your use case — e.g. a
  closed-source product or a proprietary SaaS — a commercial license is available.
  See [Commercial licensing](#commercial-licensing).

Copyright © 2026 Sugarcube Information Technology Sàrl.

This project bundles Apache PDFBox, FontBox, and jbig2-imageio (Apache License
2.0) and vendors the JJ2000 JPEG 2000 codec as source; their notices must be
preserved on redistribution, under either license above — see [NOTICE](NOTICE).

## Commercial licensing

The AGPL-3.0 requires any software that incorporates jexter — including
software offered as a network/hosted service — to be released under the AGPL-3.0
with its source available. If that does not work for you, **Sugarcube Information
Technology Sàrl** grants commercial licenses that waive the copyleft obligations,
so you can integrate jexter into proprietary or closed-source products.

Typical cases: PDF/UA remediation services and redaction / compliance workflows
built on the engine, embedded document pipelines, hosted converters.

Contact: **contact [at] sugarcube.ch** — subject `jexter commercial licence`.
Please state your intended use (product, hosted service, internal tool), the
expected scale, and whether you need support or only the licence grant.
