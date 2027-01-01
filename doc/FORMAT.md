# OCD-EPUB: the format

An OCD-EPUB (`.ocd.epub`) is a valid fixed-layout **EPUB 3** and the complete **OCD model** in one file. Any EPUB reader
displays it. jexter reads it back to the model it was written from.

Extension **`.ocd.epub`**, media type `application/epub+zip`, current version
**8**.

This document is normative. Part A is the container, part B the grammar of its pages and fonts. Examples show version 8. In a
tag, `[brackets]` mark what may be absent.

**Contents** · [Versions](#versions) · Container: [A1 Layout](#a1-layout) · [A2 Metadata](#a2-ocdmetajson)
· [A3 Outline](#a3-ocdoutlinejson) · [A4 Structures](#a4-ocdstructuresjson) · [A5 Annotations and fields](#a5-ocdannotsjson)
· [A6 Reading](#a6-reading-contract) · [A7 Determinism](#a7-determinism) · [A8 What it is not](#a8-what-it-is-not)
· Pages: [B1 Principles](#b1-principles) · [B2 The page](#b2-the-page) · [B3 Content](#b3-content-nodes) · [B4 Text](#b4-text-runs)
· [B4b Layers](#b4b-layers) · [B4c Echoes](#b4c-echoes) · [B5 Links](#b5-links) · [B6 Fonts](#b6-fonts)
· [B7 What pages never hold](#b7-what-pages-never-hold)

## Versions

The format is the model of a document, not a container that collects options.

- **A change to the grammar is a new version**, designed here first. The engine states it in one place (`OCDVocab.VERSION`), the
  client in one (`OCD_VERSION` in `ocd.js`).
- **A new version owes nothing to the previous one.** It may rename, reshape or drop anything.
- **A reader refuses every version but its own**, and says so. Half-understanding a format is how a document is silently
  misread. To move a document to a new version, convert its source again.

| Version | Date | What changed |
|---|---|---|
| 8 | 2026-12-29 | Everything on a page is stated in the page's own frame: paths and gradients too, and an image has one matrix. A clip that cuts nothing, and the second of two identical ones, are not kept. |
| 7 | 2026-12-28 | A photograph and its mask are two pictures (§B3). They were one PNG, up to ten times larger. |
| 6 | 2026-12-28 | What is painted twice is read once: the echo (§B4c). |
| 5 | 2026-12-13 | A formula is a structure element, with its MathML when known (§A4). |
| 4 | 2026-10-19 | Gradients without loss. The cover names the page it was made from. |
| 3 | 2026-10-04 | Recognised text is a layer that names its engine and its confidence (§B4b). |
| 2 | 2026-08 | A page holds its own text, order, lines, links and boxes. Fonts are stored once. |

---

# Part A: the container

## A1. Layout

```
mimetype                        first, not compressed (OCF)
META-INF/container.xml
OEBPS/
  content.opf                   manifest, spine, metadata
  nav.xhtml, toc.ncx            navigation, made from the outline
  pages/page-001.xhtml …        the pages, one spine item each (§B2)
  pages/fonts.svg               every font, once (§B6)
  images/<ref>                  pictures
  images/cover.jpg              page 1 as a picture
  media/<ref>                   audio and video
  ocd/meta.json                 metadata (§A2)
  ocd/outline.json              navigation tree (§A3)
  ocd/structures.json           logical structures (§A4), when there are any
  ocd/annots.json               annotations and form fields (§A5), when there are any
  ocd/output-intent.icc         the output intent's profile, when the source embeds one
```

Members under `ocd/` are declared in the manifest (`jx-meta`, `jx-outline`, `jx-structures`, `jx-annots`, `jx-output-intent`), as is
`fonts.svg` (`glyphs`). A plain EPUB reader ignores them. A container without `ocd/meta.json` is an ordinary book, not a model.

**Pictures are PNG or JPEG.** Any other codec (JPEG 2000, JBIG2, fax) is decoded at import. An opaque picture that was already lossy
becomes a JPEG (4:4:4, quality 95), everything else a PNG. A lossy picture seen through a mask is two members: the JPEG, and its
mask as a grey PNG of 1 or 8 bits.

**The cover** is page 1 on white, 600 pixels on its long side, as a JPEG, for every document. A file browser or a shelf has to
show something without opening the book. Page thumbnails are not stored: a page is vector and scales by itself.

## A2. `ocd/meta.json`

```jsonc
{
  "format": "ocd-epub", "version": "8",
  "cover": "sha256:…",                                 // the page 1 the cover was made from
  "id": "…",                                           // SHA-256 of the source
  "analysis": { "textSegmented": true, "headingsDetected": true },     // when the analysis ran
  "layers": [ { "id": "…", "name": "…", "visible": true, "order": 0,    // §B4b
                "ocr": { "engine": "tesseract", "prep": "zigzag-gray" } } ],
  "outputIntent": { "subtype": "GTS_PDFX", "conditionId": "FOGRA39", "condition": "…", "info": "…", "registry": "…",
                    "profile": "output-intent.icc", "components": 4 },
  "title": "…", "authors": ["…"], "subject": "…", "keywords": ["…"], "creator": "…", "producer": "…",
  "language": "fr-CH", "created": "…", "modified": "…",
  "custom": { "…": "…" }                               // XMP fields
}
```

Empty fields are left out. `language` is the document's, declared or detected; each page also states its own (§B2).

- **`cover`** is the SHA-256 of the bytes of `pages/page-001.xhtml`. When they differ, the cover is out of date and the next write
  makes a new one. A tool that edits or redacts page 1 need not know that a cover exists.
- **`outputIntent`** says what the source's device colours mean. It is kept as it is and written back to a PDF. A CMYK profile is
  also used at import to convert `DeviceCMYK` colours to sRGB.

## A3. `ocd/outline.json`

```jsonc
{ "bookmarks": [ { "title": "Art. 10", "page": "p6", "y": 640.2, "children": [ … ] } ] }
```

`page` is a page id, `y` a height in page space. `nav.xhtml` and `toc.ncx` are written from this member.

## A4. `ocd/structures.json`

```jsonc
{ "default": "pdf",
  "structures": [ {
    "id": "pdf", "label": "…",
    "source": "pdf",                       // pdf · heuristic · model · manual · other
    "by": "…", "at": 1789371763139, "how": "…", "purpose": "…",      // provenance; at: epoch, milliseconds
    "root": { "type": "document", "kids": [
      { "type": "h1", "level": 1, "text": "…", "lang": "…", "alt": "…",
        "refs": [ … ],                     // page + node id
        "kids": [ … ] } ] } } ] }
```

A structure is a tree that **references** content by page and node id. It never moves a pixel. Several can coexist, and the reader
chooses. Table cells add `colspan`, `rowspan` and `header`, lists add `ordered`. A `formula` may add `math`, its `<math>` element, with
the LaTeX it came from as an `application/x-tex` annotation.

A page that appears twice in a document appears once in its structure, because the tree is about what is said. Reordering pages does
reorder the tree.

## A5. `ocd/annots.json`

What a page carries and does not paint. Only pages that have any are listed. Links are not here, they are in the page (§B5).

```jsonc
{ "pages": { "p4": {
    "annots": [ { "type": "highlight", "rect": [x, y, w, h], "color": "#rrggbb", "author": "…", "modified": "…",
                  "contents": "…", "quads": [ … ] } ],
    "fields": [ { "type": "text", "rect": [x, y, w, h], "name": "…", "value": "…", "default": "…",
                  "on": "…", "options": [ … ],                    // which button; the values of a choice
                  "readonly": true, "required": true, "multiline": true, "hidden": true, "maxlen": 0,
                  "rotate": 90, "align": 0, "size": 9, "color": "#000000ff",
                  "border": "#808080ff", "back": "#ffffffff", "borderWidth": 1 } ] } } }
```

`quads`: the regions of the text a markup marks; on a shape, an ink or a text box, what it hides of the page (none: one sees through
it). Annotation types: `highlight`, `note`, `redact` and the other PDF markups. Field types: `text`, `checkbox`, `radio`, `choice`, `button`,
`signature`, `other`. A key is written only when it differs from its default.

**A field is data, never ink.** No appearance is imported and none is painted into the page, so this member is the only place where
the form exists. It therefore says what each widget *is*. `rotate` is the widget's own turn, independent of the page's: without it, the
values of a form laid out on a turned page are written across their boxes. `size` 0 means automatic. A PDF gets its form back
from these keys alone.

## A6. Reading contract

**What a file is, is read from its bytes.** `%PDF` is a PDF. A ZIP whose first member is `mimetype` is a container. Any other ZIP is a set
of page pictures (PNG, JPEG, TIFF), in the order of their names or of an optional `pages.json`:
`{"pages": ["1.jpg", {"file": "2.jpg", "dpi": 300}]}`, with a dpi from 10 to 2400 and at most 1000 pages.

**The order of pages is the spine's**, never that of the file names. A page the spine does not name is added at the end.

**A container is read in three tiers**, all from the ZIP: the *skeleton* (spine, `ocd/` members, fonts), *one page*, or the *whole model*.

**Passengers.** A member under `OEBPS/` that the format does not know is carried along and written back unchanged, if it is data under
a clean path: segments of `[A-Za-z0-9._-]`, none starting with a dot, and not a document a reader would display or run (`html`, `htm`,
`xhtml`, `xht`, `svg`, `svgz`, `js`, `mjs`). Others are left behind, and counted.

### What a reader must do with a broken container

A reader is liberal but never silent.

- An unknown attribute or element is ignored.
- A reference that leads nowhere (a clip, a mask, a font, a node) is dropped and reported.
- A malformed value is refused, with the rule it broke and what was found.
- A `transform` is read whole: a list of `matrix`, `translate`, `scale` and `rotate`. Any other function is refused by name.
- Path data accepts `M L H V C Q Z` and numbers. Anything else is refused with its position.
- A DOCTYPE is refused, so no entity can reach the parser.
- JSON and page elements nest at most 256 deep.
- Every member is counted as it inflates: 256 MB for one, 1 GB for all. The sizes a ZIP declares are not trusted.
- An `id` holds letters, digits, `.`, `_` and `-`. Any other is refused: a writer states it as it is.
- A formula's `math` is one MathML element, with no link, script, comment or foreign markup. Any other is dropped, its words kept.
- A picture is measured from its header before it is decoded: 100 million pixels at most.
- A link leads to a page, or to `http`, `https` or `mailto`. Any other scheme is dropped.

### What a round-trip preserves

`write(read(x)) = x`, byte for byte. `read(write(m)) = m`, with four exceptions:

- **`z`** is taken from the order of the document. Its values may change, the order never does.
- **Coordinates** are rounded to four decimals.
- **An `OCDGraphic` that paints nothing of its own** is dissolved. It groups for the analysis, which finds it again.
- **A path without any segment** is not written. It paints nothing.

## A7. Determinism

The same model gives the same bytes: one number formatter, sorted fonts, glyphs and character maps, stable ids. Every date that
reaches the output follows `SOURCE_DATE_EPOCH` when it is set, for every target. Set it, and two conversions of a file are identical.

CI holds all of this at each push ([`test/Gates.java`](../test/Gates.java)), and checks that this document names every attribute found in the pages
of the test corpus.

## A8. What it is not

- **Not the EPUB to distribute.** The `epub` target is: ordinary text and fonts, and no `ocd/` members.
- **Not scripted.** Pages are data and viewers bring the behaviour.

---

# Part B: pages and fonts

## B1. Principles

1. **Valid EPUB, typed SVG.** Pages are XHTML and SVG, but not free SVG: each node has an id and a kind, `data-ocd`.
2. **A page is complete.** It holds its text, reading order, lines, links and boxes. It has no JSON beside it.
3. **A font exists once**, in `fonts.svg`, for painting and for reading.
4. **Document order is paint order.** Reading order is stated beside it and never moves anything.
5. **The format states, it does not let the reader infer.**

## B2. The page

`pages/page-NNN.xhtml` is an XHTML document whose body is one `<svg>`:

```xml
<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink"
     viewBox="0 0 595.3 841.9" width="595.3" height="841.9"
     data-ocd="page" data-version="8" xml:lang="fr"
     data-mediabox="0 0 595.3 841.9" [data-bleedbox data-trimbox data-artbox]
     [data-dpi] [data-rotate] [data-blending]>
```

It holds, in order: `<style>` (shared paint classes `s0`, `s1`…), `<defs>` (clips, gradients, masks), the content, the links. File names are
given by `OCDVocab.pageFile` in the engine and `pageFile` in `ocd.js`, and nowhere else.

**One frame.** Everything is stated in SVG space, anchored on the **media box** (`OCDPage.toSvg`).

- **`viewBox` is the crop**, a window over that frame, as `x y w h`. Cropping a page changes this attribute and no node.
- **`data-rotate` is the rotation**, as PDF's `/Rotate`. The viewer turns the page, no node is touched. `width` and `height` are those of
  the page before it is turned.
- **`data-mediabox`, `data-bleedbox`, `data-trimbox`, `data-artbox`** are PDF's boxes, when present and distinct.
- **`data-blending="cmyk"`**: the source composites this page in CMYK. A property of the page, not of its colours, which stay
  sRGB. A PDF gets it back as the page's group. A browser cannot show it.
- **`data-dpi`**: the resolution of a page that came from a picture.
- **`xml:lang`**: the page's language, detected on its text, else the document's.

**Gradients** are `<linearGradient>` or `<radialGradient>` in `userSpaceOnUse`, with a `gradientTransform`. A radial one states both circles, `fx fy fr` and
`cx cy r`. `data-extend="1 0"` says that the end does not extend, which SVG cannot express; absent, both do.

**Clips** are applied natively. A clipped node, whatever its kind, is wrapped:

```xml
<g data-ocd="clip" data-clip="c7" clip-path="url(#c7)">
  <g id="t42" data-ocd="run" …>…</g>
</g>
```

The wrapper is paint, not a node, and is removed when read. The `<clipPath>` has the clip's own id. A rectangular clip that lies a point or more
outside its node cuts nothing and is not kept.

## B3. Content nodes

| Node | Written as |
|---|---|
| `OCDParagraph` | `<g id="p1" data-ocd="paragraph" [data-order] [data-role] [data-flow]>` |
| a line of it | `<g data-ocd="line">`, a pure grouping |
| `OCDText` | `<g id="t1" data-ocd="run" data-font data-size data-text … class transform>` (§B4) |
| `OCDEcho` | `<g id="e1" data-ocd="echo" data-font data-size [data-of] … class transform>` (§B4c) |
| `OCDPath` | `<path id d class>` |
| `OCDImage` | `<image id xlink:href="../images/…" transform [mask]>` |
| `OCDGroup`, `OCDGraphic`, layer | `<g id data-ocd="group\|graphic\|layer" [data-matrix] [data-layer] [style]>` |
| `OCDMedia` | `<g id data-ocd="media" data-kind="video\|audio" data-src [data-poster] [data-controls] [data-autoplay] [data-loop] [data-muted]>` |

Any node may also carry `data-name`, `data-role`, `data-blend` and `data-alpha`. A path's blend and opacity are in its class, an image's in its
`style` and `opacity`. A group or a media node states its own matrix in `data-matrix`.

**A matrix is six numbers in PDF's order**, `a b c d e f`, so that `x' = a·x + c·y + e`. PDF, SVG and Java2D share it, and nothing is
ever reordered.

**A path has no transform.** One that a viewer added is folded into its geometry when read.

### Order: draw in document order, read in `data-order`

Children appear in the order they are painted. A program that draws takes them as they come and gets the page, with nothing to know about its
structure.

`data-order` is the position in **reading** order, written only where the two differ: two columns, a page painted from the bottom, a label set
over its box. A program that *reads* (search, speech, extraction) sorts by it first. The key is `data-order` when present, else the
node's own position. Forgetting this is silent: the page looks perfect and the words come out in the wrong order.

### Roles and flows

- **`data-role`**: `heading-1` to `heading-6`, `page-header`, `page-footer`. Anything richer is in `structures.json`.
- **`data-flow`**: this paragraph is one fragment of a longer one. A paragraph must be contiguous in paint order; when something else is painted
  between its runs, it is stored in several pieces with the same `data-flow`. A whole paragraph has none.

### Groups

A group's blend and opacity apply to the group **as one**: its children are composed first, then the result is blended. The writer adds the
matching CSS, `mix-blend-mode` and `opacity`, in `style`. This is for painting; a reader takes `data-blend` and `data-alpha`.

### Colour

Colours are sRGB. A run, a path or a group whose colour the source gave in CMYK also carries it: `data-cmyk` for the fill and `data-cmyk-stroke` for the
outline, each as `"c m y k #rrggbb"`. The last part is the sRGB it was converted to. If the node's colour is no longer that one, it was
recoloured since, and the CMYK is ignored. It is stated for `DeviceCMYK`, and for `Separation` and `DeviceN` over it.

### A photograph and its mask

```xml
<mask id="mask0" maskUnits="userSpaceOnUse" x="0" y="0" width="1" height="1">
  <image xlink:href="../images/img_0002.png" x="0" y="0" width="1" height="1" preserveAspectRatio="none"/>
</mask>
…
<image id="i1" xlink:href="../images/img_0001.jpg" x="0" y="0" width="1" height="1" … mask="url(#mask0)"/>
```

The mask is a grey picture whose value is the opacity, as PDF's `/SMask`. It is stated in the unit square in which every image is drawn, so
one mask serves every picture seen through it. The two need not have the same size. The `<image>` in a mask has no id: it is paint, not a
node. A picture that was never lossy, or whose colours are mixed with its mask (`/Matte`), stays one PNG with alpha.

A picture drawn so large that each of its pixels covers two points or more, each way, carries `image-rendering="pixelated"`, unless it is a JPEG: PDF paints
such pixels as squares. This is paint too: it is worked out when the page is written, and not read.

## B4. Text runs

```xml
<g id="t42" data-ocd="run" data-font="TimesNewRomanPSMT" data-size="9" class="s0"
   data-text="Traitement médical " transform="matrix(9 0 0 -9 365.1 565.08)">
  <use href="fonts.svg#f5-49" x="0"/><use href="fonts.svg#f5-47" x="0.7533"/>…
</g>
```

- **`data-text`** is the whole text, spaces included. It is the only source of words. A tab, a line feed and a return are written `&#9;`, `&#10;`
  and `&#13;` here and in every attribute, since an XML parser would turn them into spaces.
- **`data-size`** is the size in points. The matrix contains it too, but it cannot be recovered from a run that is also stretched.
- **`data-font`** names the font. The glyph is the number at the end of the `<use>`. Text never chooses a glyph.
- **`data-chars`** gives the number of characters of each glyph, when it is not always one (ligatures).
- **`data-blanks`** lists the glyphs that paint nothing, as `position:x` or `position:glyph:x`.
- **`data-render`** is PDF's text render mode when it is not a plain fill: `1` outline, `2` both, `3` invisible, `4` to `7` clipping.
- **`data-fill`** is the colour `#rrggbbaa` of a run whose mode paints no fill, so that it is not lost.
- **`data-conf`** is an OCR engine's confidence in this word, from 0 to 1.

**Every character is accounted for**: painted by a `<use>`, or listed in `data-blanks`. A program that writes a run and forgets one shifts all the
others, and the end of the text is cut.

## B4b. Layers

A layer is a stratum of the whole page: `<g id data-ocd="layer" data-layer="ID">`, a direct child of the `<svg>`. What is outside any layer is the
source. Name, visibility and order are stated once, in `meta.json`. A layer switched off also carries `display="none"`: paint, so that a
browser shows what the page shows. A reader takes the state from `meta.json`.

**Recognised text is a layer over its picture.**

```xml
<image id="i1" xlink:href="../images/img_0001.jpg" …/>
<g id="g1" data-ocd="layer" data-layer="ocr">
  <g id="p1" data-ocd="paragraph" data-order="0"><g data-ocd="line">
    <g id="t1" data-ocd="run" data-font="OCR" data-size="7.92" data-text="Plate " data-render="3"
       data-conf="0.96" data-blanks="0:24:0 …" class="s0" transform="matrix(9.984 0 0 -7.92 46.56 116.256)"></g>
  </g></g>
</g>
```

- The picture is stored byte for byte. The reading never touches it.
- The layer's entry says who read (`ocr.engine`) and from what: `ocr.prep` names a preparation, `zigzag-gray` or `zigzag-gray-despeckle`.
- A word is an invisible run. It has a place, a width, a text and a confidence, but no shape: its font has no outlines. Words of one line
  share its height and baseline.
- Reading again replaces the layer.
- With `ocrText=redrawn`, a word read with confidence is erased from the picture and becomes an ordinary visible run. The layer then has visible
  runs, and the picture is no longer the original.
- A scanned PDF that arrives with its own invisible text keeps it unlabelled. The format does not guess who read it.

## B4c. Echoes

A producer that wants a word to stand out paints it more than once: a white outline under a label, a grey shadow, a second strike for bold. All
copies are ink. One of them is text, the others are echoes:

```xml
<g id="e7" data-ocd="echo" data-of="t42" data-font="Univers" data-size="9" class="s3" transform="…"><use …/>…</g>
<g id="t42" data-ocd="run" data-font="Univers" data-size="9" data-text="Traitement" …>…</g>
```

- **It paints as a run does**, at its own place in the order.
- **It says nothing**: no `data-text`, no paragraph, no reference from a structure. A reader that knows nothing of echoes reads the page once.
- **`data-of`** names the run that says the words. A tool that moves or removes the run takes its echoes with it.
- **A redaction** removes from an echo every glyph that touches the zone, even slightly. A shadow left beside a removed word still shows it.
- **In other formats** it is drawn as a shape, so that nobody selects, finds or hears it twice.

A copy of which nothing shows is not kept.

## B5. Links

```xml
<g data-ocd="links">
  <a href="page-012.xhtml" data-y="640.2"><rect … style="fill-opacity:0"/></a>
  <a href="https://…"><rect …/></a>
</g>
```

A link is a native SVG anchor, so it works in any reader. `data-y` is the height to reach on the target page.

## B6. Fonts

```xml
<svg xmlns="http://www.w3.org/2000/svg" data-ocd="fonts" data-version="8"><defs>
<g id="f0" data-font="ArialMT" data-id="ArialMT" [data-name] [data-family] [data-weight="bold"] [data-style="italic"] [data-embedded="1"]
   data-ascent=".75" data-descent="-.25" data-capheight=".716" data-xheight=".519" data-space=".25"
   data-cmap="40:36 41:37 …">
  <path id="f0-36" d="M…Z" data-advance=".556" data-text="("/>
  <path id="f0-3"  d=""    data-advance=".278" data-text=" "/>
</g>
…
</defs></svg>
```

- **`f0`, `f1`…** follow the sorted names of the fonts and are given again at each write. A font is identified by `data-font`.
- Measures are in ems, upwards, so a descent is negative. `data-cmap` maps code points to glyphs, sorted.
- **Every glyph is there**, those without ink too, with an empty `d`: their advance is needed. `data-glyphname` is optional.
- Pages use glyphs through `<use href="fonts.svg#f0-36">`, which needs a current browser. The `epub` target is for the others.
- A real font (OTF) is compiled from this data when a PDF or an EPUB is written.

Stored once, fonts made the pages of a 60-page law about half as heavy.

## B7. What pages never hold

- **Scripts**, for any purpose.
- **`<text>` or font files.** Glyphs are outlines. Ordinary text is what the `epub` target is for.
- **A second copy of anything** the page already says.
