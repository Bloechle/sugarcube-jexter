# Engine traps already paid for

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
- **A picture's opacity is said once, on its node**: a stencil is stored in its ink, OPAQUE. And what is stored depends on the
  picture and the ink alone: that is what lets `stored` keep it for the next page. Something new that `store` reads from the
  graphics state must join `PictureKey`.
- `jj2000` throws bare `Error`s on a file it dislikes: `JpxImage.raster` turns those (that very class, never an OOM) into an
  `IOException`, and looks for the codestream itself when only the JP2 wrapper is wrong.
- A glyph is blank when the FONT says so (`OCDGlyph.isSpace()`, no outline), never when `toUnicode`
  claims a space: a subset mapped a capital to U+0020.
- One predicate per partition: `glyphDef == null` decides both "not painted" and "recorded blank" —
  NBSP is not `Character.isWhitespace`, and a glyph between two predicates truncated the run's tail.
- `TrueTypeRepair` must never take the `post` NAMES away: on a TrueType with no `cmap` they ARE the code
  → glyph map; a downgraded `post` loads, maps everything to `.notdef` and paints nothing while every
  text gate stays green. `FontProbe.java` counts empty outlines per face, with and without the repair.
- **What follows a drawing parts it from the next one.** A Type 3 letter with no outline is paint, then an unseen run: one
  run after each drawing was a paragraph a letter (3,400 on a newspaper's page, the container twice its PDF), while the text read
  right, a flow's fragments being joined at read-out. Unseen runs wait for the end of their text object (`placeLetters`), or for a letter of
  another kind (an emoji in a sentence). Once together, the drawings looked like ONE drawing and the line became a picture, its words the labels: a path under an
  unseen run is a letter (`GraphicClusterer.letters`). A stream may end inside its text object: `flushText` places what is left.
- `W n` with no path clips nothing (PDFBOX-4949, poppler too). Here it clipped everything until the next `Q`: 424 letters and a picture of one page,
  with « lost » as the only sign. When letters are missing, `--explain` says what clip they were drawn under.
- A JPEG that travels as it is carries orders only a browser obeys: an ICC profile (PDFBox obeys it too: poppler is right), an EXIF orientation. `bare` drops them.
- PDFBox reads no UTF-8 string (PDF 2.0): `Utf8Strings` rewrites them before anything is read. The bytes are needed: some are lost
  in what `getString` gives.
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
- JPEG 2000 hides in a SOFT MASK too, and the declared filter lies: `JpxImage` checks the BYTES. It applies the picture's
  mask itself, the soft one or the `/Mask` stencil (gate JPX), at the larger of the two sizes.
- **A photograph and its mask are two pictures** (`PictureMask`, `OCDImage.maskRef`, gate MASKED, bench `mask.mjs`), and
  every reader of `resourceRef` owes the mask a thought: `JxRaster.seen` is the two as one (the renderer, the
  redactor, the reflow's `<img>`), `Pictures` resizes a mask and never makes it a JPEG, a `patch` ships both. Together
  only where the source was lossy: a `/Matte` mask cannot be told apart from its colours, and a Flate picture stays one
  PNG. Java's grey space is linear: a mask is read and written by its raster (`JxRaster.levels`, `mask`) and resampled
  as three equal channels, or 149 comes out 202 — `LosslessFactory` does that to a fixture's, before the engine sees it.
  A coarse mask that says `/Interpolate` is enlarged at import; a photograph coarser than its mask that says so is not.
  In the client, `image` finds the masks' pictures too: `image:not(mask *)` is the page's own.
- **A JPEG travels as it is only where its profile shows its samples as sRGB would** (`PdfColors.showsAsStated`): the bare
  bytes lose the profile, and a book cover in a screen's own went from (237, 64, 51) to (240, 1, 33). Any ICC space of
  three components passed before; a masked photograph was spared only because it was decoded. The sweep skips what is over
  `--most` pages: that book was one, and a fresh reviewer found it, not the loop.
- **A redacted picture's original leaves the document** (`OCDDocument.dropUnseen`, after a redaction AND after a page set: a page left out may have been the last to show it; `book.drop` in Prism). An EPUB ships every
  resource, shown or not: the photograph went out whole beside its redacted copy, and the audit, which reads nodes, said clean.
- **A baked group keeps its words.** A low-alpha group is baked into one image; its runs follow it as
  invisible text (`emitBaked`), as under a soft mask. Before, a column of copy set over a translucent
  highlight became a picture and every text target lost the article — no pixel gate sees that.
- **Ink wholly outside the MEDIA box is not imported** (`offPage`): a layout program exporting spreads
  writes the whole double page into each page, the neighbour's half past the edge, and a table of
  contents was read twice. The media box, not the crop box: a page re-cropped later shows what it holds.
- **Text drawn twice on one spot is one run** (`DoubledRuns`): Keynote repeats a whole object, a printer's slug
  and a producer's bold draw the outline then the fill. A fill wholly under an opaque one is dropped, whatever
  its colour (nothing of it shows; judged after `SubsetMerger`: two copies may come in two subsets); an
  outline and a fill of ONE colour become render mode 2. A copy that shows (a shadow, a halo, a bold struck twice) is an
  `OCDEcho`: painted, no word in it (FORMAT §B4c). A node of its own and not a flag on `OCDText`: every reader of the text
  passes it by with nothing to remember. What REMOVES ink must know it: without its case in `Redactor`, a redacted word
  stayed readable by its halo. Fixture `text_doubled`, gates DOUBLED and REDACT, bench `echo.mjs`.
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
- **A default is judged as it is WRITTEN** (`SvgPaint.says`): a miter limit of 10.00001 was written « 10 », read as unsaid, and not written again.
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
  and `doc/FORMAT.md` together — then run the client/engine name check (`client-traps.md`).
- Known-benign: `pdf→svg` vs `pdf→ocd→svg` differ in the last decimal (em-grid laundering). Quantizing
  at import would rewrite every golden — deliberately, never as a drive-by.

Rendering (`ocd.render`)
- **Premultiplied or straight is part of a raster's type, and Java checks it nowhere**: `getScaledInstance` averages a
  premultiplied picture into other colours, a `Composite` gets its samples as they lie (`srcCM.isAlphaPremultiplied()`).
- The page is placed by its own size, the canvas is what is rounded. A grey raster becomes three channels before any
  `getRGB` or `getScaledInstance` (Java's grey is linear).

Writers (`write`)
- **A browser knows nothing of our viewers' rules**: what only `OCDDocument.hides` or the renderer knew (a layer switched off, square pixels) was shown
  wrong in a book opened elsewhere, every gate green. `web` and `fixed` of the sweep are the only measures that see it.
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
- **A rule learnt on one document is a rule learnt on nothing** (no overfitting). Before a heuristic change is pushed, run it BEFORE and AFTER over real documents:
  `scripts/real_corpus.sh` (docling's sources, pdfplumber's examples, two of pdf.js'), the reflow EPUB of each, then
  `scripts/reflow_diff.py before/ after/` — headings, paragraphs kept line by line, tables and the words that moved. Then
  `scripts/reflow_coverage.py pdfs/ books/`: the words that left the book. It found two whole classes of silent loss (a table inside
  a tagged paragraph, a font that names no character) no fixture had shown.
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
  `Tree.PROMPT` makes every recorded answer unreplayable (a run that is paid for), and a change to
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

