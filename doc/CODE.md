# Inside the code

Where things are, and what each package promises. The [architecture page](../ARCHITECTURE.html) draws the same engine. The source
decides when they disagree.

```
PDF, picture ──[pdfimport, imageimport]──▶ OCDDocument ──[ocd.analysis]──▶ structured OCDDocument
                                               │
                     ┌─────────────────────────┼──────────────────────────┐
               [write.*]                    [ocd.io]                 [ocd.render]
     PDF · EPUB · HTML · SVG · Markdown     OCD-EPUB, both ways      raster
```

Everything is under `sugarcube.jexter`, in `src/`, except two vendored packages.

| Package | Role |
|---|---|
| *(root)* | `Conversion`: the one entry point, the list of targets, the command line |
| [`core`](#core) | geometry, colour, JSON, options, limits, progress |
| [`ocd.model`](#ocdmodel) | the model |
| [`pdfimport`](#pdfimport) | a PDF into the model |
| [`imageimport`](#imageimport) | a picture into the model, and OCR |
| [`ocd.analysis`](ANALYSIS.md) | structure from geometry |
| [`ocd.io`](#ocdio) | the OCD-EPUB, read and written |
| `ocd.render` | `OCDRenderer`: the model into pixels, with Java2D |
| [`write`](#write) | the projections |
| [`redact`](#redact) | the audit and the removal |
| [`font`](#font) | fonts rebuilt from outlines |
| [`trace`](TRACER.md) | pixels into curves |
| `assist` | what a host's language model is given and gives back ([ANALYSIS, § 8](ANALYSIS.md#8-a-models-pass-in-the-host)) |
| `bind`, `cli` | Tesseract; the commands `Redact` and `Origin` |
| [`ui`](FRONTEND.md) | Prism, Jexter and PDFInspector |
| `jj2000`, `sugarcube.zigzag` | vendored: the JPEG 2000 decoder; ZigZag |

**PDFBox** is the parser and the reference renderer. Only `pdfimport`, the PDF half of `write` and two of the applications use it. The model, the analysis and
the container know nothing of it.

## core

- `JxTransform`, `JxRect`, `JxPath`, `JxStroke`, `JxColor`: geometry and paint. A matrix has one order, PDF's.
- `ConvertOptions`: every option, once. The command line, HTTP and the applications all read this list.
- `JxRaster`: a picture is measured before it is decoded. `JxPng`: the PNGs we write, in the shape a PDF takes as it is.
- `JxProgress`: progress, and `checkpoint()`, where an interrupted conversion stops.
- `JxParallel`: pieces of work side by side, sharing one allowance of pixels.
- `JxBuild`: which build this is. `Args`: how every command line is read.

## ocd.model

`OCDDocument` holds pages, fonts, pictures, metadata and structures. A page holds nodes:

| Node | |
|---|---|
| `OCDText` | a run of glyphs |
| `OCDEcho` | glyphs painted and not read: a halo, a shadow |
| `OCDPath`, `OCDImage`, `OCDMedia` | a shape, a picture, audio or video |
| `OCDGroup` | nodes composed as one; `OCDParagraph`, `OCDGraphic` and `OCDLayerContent` are groups |
| `OCDBreak` | the end of a line |

What always holds:

- y goes up. Glyphs are in ems, pictures and media in the unit square, paths in page space.
- The order of a page's content is the reading order. `z` is the paint order.
- Colours are sRGB with alpha. A CMYK source colour rides beside (`JxCmyk`).
- Bounds are computed, never stored. Ids start at 1.
- `OCDStructNode` trees reference nodes by page and id, and never change them.

`OCDIndex` is how text is read out: in order, ligatures folded, split words joined. Every writer uses it, so they all say the same words. The model itself
keeps the source's characters.

## pdfimport

The only package that reads PDFs.

- `PdfImporter` is the door. `unlock` opens a protected file and gives back one without a password.
- `PdfStreamEngine` follows a page's instructions and makes nodes. `PdfColors` converts colours, through the document's output intent when it has one.
- `PdfCatalog` reads what is outside the pages: metadata, bookmarks, links, layers, annotations, forms, page boxes. `Utf8Strings` first says PDF 2.0's strings in
  an encoding PDFBox reads.
- **Fonts.** `FontExtractor` turns them into outlines. `FontCache` loads each once. `TrueTypeRepair` mends what cannot be parsed. `SubsetMerger` joins the subsets
  of one face when no character is drawn two ways. `Type3Glyphs` makes text of a drawn font when its glyphs are plain outlines. `GlyphNames` reads glyphs named by
  TeX or by number.
- **Pictures.** `PictureStore` decodes each once, the large ones ahead of their page. `PictureMask` keeps a photograph and its mask apart. `CmykJpeg` and `CmykTable`
  read four inks, `JpxImage` JPEG 2000.
- **Paint that has no vector form** (soft masks, meshes, patterns of several cells) is cut out of `ReferenceRaster`, where PDFBox draws only that.
- `DoubledRuns` finds text drawn twice: the hidden copy goes, a visible one becomes an echo.
- `PicturePages` reads scanned pages through the OCR engine, when the caller allows it.
- `TaggedStructureBuilder` reads the tags of a PDF by their standard type.
- `PdfRenderer` paints a page directly, to compare.

## imageimport

`ImageImporter` makes a page of each picture, stored as it came. `Recognition` lays the engine's words over it, for a picture and for a scanned page of a PDF alike.
`Redraw` replaces words by drawn text. `TranscriptOcr` lays a plain transcript, a language model's for example, on the lines and words found in the picture.
An engine is any `core.OcrClient`. If it fails, the conversion fails.

## ocd.io

`OcdEpubWriter`, `SvgOcdWriter` and `OcdMembers` write the container, `OCDReader` and `SvgOcdReader` read it. `OCDVocab` holds the version and every name, for both.
`SvgPaint` states the paint of a node and is shared with `write.SvgWriter`. `EpubPackage` is the EPUB envelope that all three EPUBs share. `OcdZip` is the one door through
which a member is inflated, counted.

## write

One contract, `write(document, stream, options)`.

- `PdfWriter`, with `PdfTags` for PDF/UA, `PdfForms`, `PdfImages`, and `PdfXmp` for the metadata. The tags are the exact inverse of `TaggedStructureBuilder`.
- `EpubWriter`: the page as SVG. With `textLayer`, a silent facsimile under `TextLayer`, whose lines lie on their glyphs.
- `ReflowEpubWriter` and `HtmlWriter` share one markup and one stylesheet (`look/look.css`). `BookIdentity` measures the original's typography. `InlineMarks` finds
  emphasis, indices and links. `KernTable` keeps the kerning of the embedded fonts. A stylesheet never sets what belongs to the reader: text size, margins, paper colour.
- `MarkdownWriter`, `SvgWriter`.
- `Pictures` fits pictures to reading, and gives the model its own back afterwards.

## redact

`RedactionAudit` finds what is still under opaque shapes, thick strokes and the annotations that hide, from paint order alone. `Redactor` removes glyphs,
shapes, pixels, links, annotations and fields, and the bookmarks and descriptions that quote them, then audits the result. Nothing is written if it is not clean.

## font

`GlyfOtf` and `CffOtf` compile a real font from outlines when a PDF or an EPUB needs one. `Foundry` makes one from drawn letters.

## Vendored code

- **`jj2000`**: the JPEG 2000 decoder, without its encoder. Kept as upstream but for one faster loop and its warnings. Its licence is in
  [LICENSE-JJ2000](../LICENSE-JJ2000).
- **`sugarcube.zigzag`**: [ZigZag](https://github.com/Bloechle/zigzag), one file. Changed there, then copied.
- **`ui/shared/web/vendor`**: the browser libraries, with their licences.

## Tests

`test/Fixtures.java` writes about a hundred small PDFs, each showing one trait. `test/Gates.java` checks them; its header describes each gate. Real documents never enter the
repository: the sweep (`--run=sweep`) measures the engine on a library that stays where it is.
