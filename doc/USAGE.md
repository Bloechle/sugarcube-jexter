# Using jexter

Everything below needs **Java 25 or newer** and nothing else. Commands are written for the jar of a
[release](https://github.com/Bloechle/sugarcube-jexter/releases). From a clone, build it first (`node nimbus-jexter.cjs --run=jar "$PWD"`
writes `_artifacts/sugarcube-jexter.jar`).

```bash
JX="java -cp sugarcube-jexter.jar"
```

**Contents** · [Convert](#convert) · [Pages](#pages) · [Accessibility](#accessibility) · [Books](#books) · [Structure](#structure)
· [Redaction](#redaction) · [What an EPUB tells a reading app](#what-an-epub-tells-a-reading-app) · [Where a file comes from](#where-a-file-comes-from)
· [Scans and photographs](#scans-and-photographs) · [Normalise many PDFs](#normalise-many-pdfs)
· [Applications](#applications) · [In your own program](#in-your-own-program) · [Over HTTP](#over-http) · [Options](#options)

## Convert

```bash
$JX sugarcube.jexter.Conversion in.pdf out.epub
$JX sugarcube.jexter.Conversion in.pdf out.md
$JX sugarcube.jexter.Conversion in.pdf book.epub --to=epub-reflow
```

The input is recognised from its content: a PDF, a picture (PNG, JPEG, TIFF), a ZIP of page pictures, or an OCD-EPUB. The
target comes from the extension of the output, or from `--to`. Any [option](#options) is given as `--key=value`.
Without arguments, a window opens where files can be dropped.

| Target | Extension | Writes |
|---|---|---|
| `pdf` | `.pdf` | a normalised PDF: outlines by default, real text with `--selectable`, PDF/UA with `--tagged` |
| `epub` | `.epub` | a fixed-layout EPUB 3, one page a page |
| `epub-reflow` | with `--to` | a reflowable EPUB 3 |
| `html` | `.html` | one semantic page |
| `md` | `.md` | Markdown |
| `svg` | `.svg` | one page, complete in itself (`--page`, counted from 0) |
| `ocd` | `.ocd.epub` | [the model itself](FORMAT.md), which every command accepts as input |
| `audit` | with `--to` | what can still be read under opaque boxes, as JSON |
| `zones` | with `--to` | every match of `--match=<regex>`, as zones ready to redact, as JSON |
| `styles` | with `--to` | the text styles of the document, each with the rule that names it, as JSON |
| `stages`, `patch` | with `--to` | what Prism uses: the geometry of the analysis; the members a redaction changed |

## Pages

`--pages` describes the result, counted from 1: what is left out is deleted, what is repeated is repeated, and `+` inserts a
blank page. It works for every target.

```bash
$JX sugarcube.jexter.Conversion in.pdf extract.pdf --pages=1-3
$JX sugarcube.jexter.Conversion in.pdf reordered.pdf --pages=6,1,+,3-4
```

## Accessibility

```bash
$JX sugarcube.jexter.Conversion in.pdf accessible.pdf --tagged       # PDF/UA-1
$JX sugarcube.jexter.Conversion in.pdf accessible.epub --textLayer    # fixed layout, with the text laid over each page
```

Both paint exactly what they paint without the option. The structure comes from the document's own tags or bookmarks, or from
[its geometry](ANALYSIS.md). Pictures need a description that no program can guess: a figure without one is reported as such.
Check the result with a validator such as veraPDF or Ace before you claim conformance.

## Books

The reflowable EPUB and the HTML page share four looks: `original` (measured on the document: its kind of typeface, its
headings, its paragraphs), `book`, `clean` and `editorial`.

```bash
$JX sugarcube.jexter.Conversion in.pdf book.epub --to=epub-reflow --look=book \
    --title="The Lighthouse" --authors="A. Keeper; B. Painter" --language=en
```

Pictures are reduced to 200 dpi and quality 85 for reading targets. `--imageMaxDpi=0 --imageQuality=0` keeps them whole.

## Structure

When headings are not found as you want them, name the styles yourself:

```bash
$JX sugarcube.jexter.Conversion in.pdf styles.json --to=styles
$JX sugarcube.jexter.Conversion in.pdf out.html --styleRoles="18pt bold=h1; #1f4e79 11pt=h2; 7pt=skip"
```

`--ignoreTags` leaves out the tags of a badly tagged PDF. `--generateOutline` adds the heuristic structure beside an existing one.

## Redaction

```bash
$JX sugarcube.jexter.cli.Redact audit in.pdf                      # exit 0: clean, 1: something can be recovered
$JX sugarcube.jexter.cli.Redact apply in.pdf out.pdf              # removes what the boxes only cover
$JX sugarcube.jexter.cli.Redact apply in.pdf out.pdf --redact="1:160,696,66,14; 3:72,700,200,12"
```

A zone is `page:x,y,width,height`: the page counted from 1, the rest in points from the lower left corner. To find them by their text:

```bash
$JX sugarcube.jexter.Conversion in.pdf zones.json --to=zones --match='\d{4}-\d{4}'
```

What lies under a zone is removed: letters, shapes, pixels, links, annotations and fields. So are the bookmarks, the descriptions
and the metadata (title, subject, authors, keywords) that quote it. The result is audited, and the file is written only if it is clean. `--redactMeta` clears all
the metadata, whatever it says. The option `--redact` works with every
target.

**Read the result before you publish it.** The audit covers what lies under a zone, under opaque shapes, pen strokes
and pictures, and under the annotations that hide a page: filled shapes and text boxes, thick ink and lines, dark highlights, stamps drawn
on a plate. It cannot know that a name
also stands on another page.

## What an EPUB tells a reading app

The package of an EPUB says what a reading app would otherwise have to guess, in standard EPUB 3 metadata. The prefix
`jexter: https://jexter.ch/vocab/` is declared on the package; an app that does not know it ignores it.

| Property | About | Says |
|---|---|---|
| `jexter:words` | each chapter of a reflowable book (`refines` its manifest item) | how many words it shows: progress and reading time by length, not by file |
| `jexter:size` | a fixed-layout book; each of its pages of another size | the width and height of most pages, as their viewport writes them: room for a page before it is loaded |

```xml
<meta refines="#chapter-2" property="jexter:words">1234</meta>    <!-- reflowable -->

<meta property="jexter:size">595 842</meta>                       <!-- fixed layout -->
<meta refines="#page-3" property="jexter:size">842 595</meta>
```

A word is a run between white space that holds a letter or a digit. An OCD-EPUB says none of this: its [format](FORMAT.md) is its own.

## Where a file comes from

A PDF, an EPUB or an HTML page that jexter writes says so. Nothing is painted. The marks stand in several places:

- **PDF**: « Sugarcube jexter » as the producer in the document's properties, then a mark in each page's content and another in its data.
- **EPUB**: in the package's metadata, in each page or chapter, and in each style sheet. An OCD-EPUB: in its package and its navigation.
- **HTML**: in the page's head and in its style.

They name the engine and nothing else: no user, nothing of the document. A converted PDF stays its author's document: the program it
was made with and its date of creation are kept, and its history (in the XMP) names what produced the source. To read them back:

```bash
$JX sugarcube.jexter.cli.Origin in.pdf book.epub                  # exit 0: every file is marked, 1: one is not, 2: one cannot be read
```

It counts the pages: a merged file is « 5 of 7 pages written by Sugarcube jexter ».

The marks in the pages are made to outlive a change of the metadata, a merge and an extraction. They are indications, not a signature:
whoever rewrites the file can remove or copy them.

## Scans and photographs

Install [Tesseract](https://tesseract-ocr.github.io/), then:

```bash
export JEXTER_OCR=tesseract                       # JEXTER_TESSERACT names the program if it is not on the path
$JX sugarcube.jexter.Conversion photo.jpg searchable.pdf --ocrLang=fra+deu --selectable
$JX sugarcube.jexter.Conversion scan.pdf text.md --ocrPages=50
```

- Pictures are always read. In a PDF, up to `ocrPages` scanned pages are, or none if there are more: 0 by default, because an engine
  may charge for each page.
- `--ocrPrep=zigzag-gray` evens out shadows and paper before the engine reads, with
  [ZigZag](https://github.com/Bloechle/zigzag). The page keeps the original picture.
- `--ocrText=redrawn` draws the words again as sharp text instead of leaving them invisible over the picture.
- Another engine is bound by implementing `core.OcrClient`.

## Normalise many PDFs

```bash
$JX sugarcube.jexter.ui.jx.Jexter in.pdf out.pdf
$JX sugarcube.jexter.ui.jx.Jexter inbox outbox --recursive --threads=4
$JX sugarcube.jexter.ui.jx.Jexter --hotfolder inbox outbox --done
```

The last one watches a folder and converts what arrives. `--done` then moves each source into `Done`. Outputs are written whole
or not at all.

## Applications

| | Start | |
|---|---|---|
| **Prism** | `java -jar sugarcube-jexter.jar` | read, search, listen, reorder and crop pages, fill forms, export |
| **Jexter** | `$JX sugarcube.jexter.ui.jx.Jexter` | normalise PDFs by dropping them |
| **PDFInspector** | `$JX sugarcube.jexter.ui.pdf.PDFInspector` | the PDF as PDFBox sees it |

In Prism, `Ctrl+Shift+D` shows the tools still in development: redaction, editing, comparison, the structure drawn over the page.

They open in a browser window and serve this machine only. Documents never leave it.

## In your own program

Put the release's jar on your classpath.

```java
import sugarcube.jexter.Conversion;
import java.nio.file.*;
import java.util.Map;

byte[] pdf = Files.readAllBytes(Path.of("in.pdf"));
Conversion.Output book = Conversion.convert(pdf, "epub", Map.of("textLayer", "true"));
Files.write(Path.of(book.filename()), book.bytes());
```

Or work on the model:

```java
OCDDocument doc = PdfImporter.convert(new File("in.pdf"));              // or OCDReader.read(file) for an .ocd.epub
BufferedImage page = OCDRenderer.render(doc.page(0), doc, 144);
OCDIndex index = OCDIndex.of(doc);
walk(doc.defaultStructure().root(), index);

static void walk(OCDStructNode node, OCDIndex index) {
    if (node.type() == OCDStructNode.Type.HEADING) System.out.println(node.level() + " " + index.text(node));
    node.children().forEach(child -> walk(child, index));
}
```

A protected PDF is opened first with `PdfImporter.unlock(bytes, password)`. A conversion stops when its thread is interrupted. In a
service, pass a request's options through `ConvertOptions.fromRequest`, which refuses the ones that name a file.

A program that contains jexter needs the right licence too: noncommercial, or [a commercial one](../COMMERCIAL.md).

## Over HTTP

Prism's server speaks a small contract that any service can offer: see [FRONTEND](FRONTEND.md#the-contract).

```bash
$JX sugarcube.jexter.ui.prism.Prism --serve --port 7345 &
curl --data-binary @in.pdf "http://127.0.0.1:7345/api/convert?to=md"
```

## Options

The same names everywhere: `--key=value` on a command line, `key=value` in a query, a map in Java. A command line refuses a name it
does not know (exit 2).

### Reading the source

| Option | Default | |
|---|---|---|
| `imageDpi` | 300 | the resolution a picture is taken to have; it sets the size of its page |
| `ocrPages` | 0 | how many scanned pages of a PDF the OCR engine may read, all or none |
| `ocrPrep` | | what a picture goes through before it is read: `zigzag-gray` or `zigzag-gray-despeckle` |
| `ocrText` | `invisible` | what becomes of the words read: `invisible` over the picture, or `redrawn` in its place |
| `ocrLang` | | the language, in the engine's own terms (`fra+deu`) |
| `renderAnnotations` | true | show highlights, notes and form fields |
| `mergeGlyphClips` | true | drop clips set letter by letter, which change nothing |
| `rasterizeGroups` | true | turn a transparency group that must be blended as a whole into a picture |
| `groupRasterDpi` | 300 | the resolution of those pictures |

### Structure

| Option | Default | |
|---|---|---|
| `structure` | true | find lines, paragraphs, headings, lists, figures and tables |
| `detectHeaders` | true | find running heads, feet and page numbers, and leave them out of the text |
| `graphics` | true | gather the paths of one drawing |
| `ignoreTags` | false | read a tagged PDF as if it had no tags |
| `generateOutline` | false | add the heuristic structure even if the document has its own |
| `styleRoles` | | rules that give styles their role: `18pt bold=h1; 7pt=skip` |
| `defaultStructure` | | the structure to write from: `pdf`, `outline`, `heuristic`, `model`, `manual` |
| `restructureText`, `restructureHierarchy` | false | redo the paragraphs, or the headings, of an OCD-EPUB |

### Metadata

`title` · `authors` (separated by `;`) · `description` · `publisher` · `identifier` (an ISBN for example) · `language` (`fr`, `en-GB`)
· `rights`. Each replaces what the source says.

### Writing

| Option | Default | |
|---|---|---|
| `pages` | | the pages of the result, from 1: `1-3`, `6,1,+,3-4` |
| `page` | 0 | the page of the `svg` target, from 0 |
| `selectable` | false | PDF: real text, with its fonts embedded |
| `tagged` | false | PDF: tagged for accessibility, PDF/UA-1 |
| `textLayer` | false | fixed EPUB: the words laid over each page for screen readers, search and selection |
| `navPerPage` | true | fixed EPUB: an entry for every page in the contents |
| `look` | `original` | reflowable EPUB and HTML: `original`, `book`, `clean`, `editorial` |
| `imageMaxDpi` | 200 | EPUB and HTML: the finest a picture is kept, 0 for all of it |
| `imageQuality` | 85 | EPUB and HTML: the JPEG quality of photographs, 0 for the source's |
| `detectLinks` | false | make addresses written in the text clickable |
| `addFont`, `addFontChars` | | add the glyphs of a font file to the document (command line only) |

### Redaction

| Option | Default | |
|---|---|---|
| `redact` | | `audit`, or zones: `1:160,696,66,14; 3:72,700,200,12` |
| `redactFill` | | the colour of the box left behind, `#rrggbb` |
| `redactMeta` | false | clear all the metadata, not only what quotes the removed words |
| `match` | | the regular expression of the `zones` target |
