# Changelog

What changes for those who use jexter. The commits say the rest. Versions follow [Semantic Versioning](https://semver.org/); the
OCD-EPUB format has [its own version](doc/FORMAT.md#versions).

## Unreleased

### Added

- **EPUBs tell a reading app** the words of each chapter (reflowable) and the size of the pages (fixed layout)
  ([usage](doc/USAGE.md#what-an-epub-tells-a-reading-app)). Any other app ignores it.

- **The reflowable EPUB and HTML read better.** A printed table of contents becomes links to its pages, code keeps its lines and
  indents, bold lines and italic paragraphs keep their look. Text whose font names no character, lost until now, is drawn as the page
  shows it. A table tagged inside a paragraph is no longer lost ([analysis](doc/ANALYSIS.md#6e-what-the-reflowable-book-adds)).

### Changed

- **The analysis recognises more**: an accent set apart from its letter (« é » in TeX), a drop cap, a bullet that names no character, a
  page number a chapter carries at its foot, the ticks beside a drawing, the rows of a table ruled by groups, a bold that its name calls
  `Medi` or `Demi`.

- **Faster, and lighter files.** A PDF is written in two thirds of the time, a container in three quarters. A picture kept without loss takes about
  a tenth less, a grainy one half, and a PDF holds a picture of a few colours as a table of them.

- **Paragraphs and headings follow the page more closely** ([analysis](doc/ANALYSIS.md#paragraphs-segmenter-and-paragrapher)). Paragraphs set
  with neither white nor indent between them are told apart, and so are the entries of a bibliography and the items of a list whose
  numbers stand in a column of their own. A heading in italic, in another face or in a colour is one; so is a paper's title under the
  journal's name; a title over several lines is one heading. Labels in a row, lists of names and a bold line within a sentence are none.

- **A converted PDF says who made the document.** The program it was made with (`Creator`) and its creation date are the source's.
  jexter is the `Producer`, at the date of the modification. Every PDF carries an XMP packet with the same metadata, whose history
  names the program that produced the source.

- `cli.Origin` says how many pages of a file are jexter's, reads HTML too, and knows a mark that another program wrote again. A file it
  cannot read is said so (exit 2), and the next ones are read.

- **A command line refuses an option it does not know**, or a switch that is neither `true` nor `false`: exit 2, and nothing is written.

### Fixed

- **Words set wide are words**: a line with one pair of letters drawn together read « T H E  L A M P », as did a word of three letters.
- **A page of the container looks the same in any browser**: a layer switched off is not displayed, and a picture of a few large pixels
  keeps them square, in the EPUB and the SVG too. One whose source asks for a smooth enlargement is smooth everywhere.
- **Content that vanished**: after a clip with no path (`W n` alone), which every engine ignores, the words and pictures that followed were lost.
- A JPEG is kept without the colour profile and the orientation its own file states: a PDF ignores them, a browser does not.
- **The strings of a PDF 2.0** (title, bookmarks, layers, descriptions) are read when they are in UTF-8.
- A container read and written again is the same file, also when a pen or an opacity is a default but for its last figure, and when hard
  spaces are drawn twice.
- **Words**: a short word set wide (« S P O R T ») is one word. The letters of a font of drawings are read by words, where each was a
  paragraph of its own.
- **Paragraphs**: one that opens on words in bold is not cut after its first line, and a text set looser than the small type of its page is no
  longer a paragraph a line. A figure ends at the frame its picture is seen through, and finds its caption under labels of several lines, or
  when the caption has four lines or more.
- **Redaction** also removes what quotes the redacted words: bookmarks (the ones under them are kept), the description of a figure, the
  MathML of a formula, and each field of the metadata (title, subject, an author, a keyword). `redactMeta` still clears all of it. In a container open in
  Prism, the package forgets them too.
- **The redaction audit** also finds text under a thick pen stroke, and under an annotation that hides it: a filled shape or text box,
  thick ink, a thick line, a dark highlight, a stamp whose artwork paints a plate or an opaque picture.
- **Markdown** writes a page's `<script>` as text (`&lt;script>`): a page made from it runs nothing. A fence is longer than any its code holds.
- An identifier that holds `&` or `<` (an address, for example) no longer makes an EPUB that no reader opens.
- A language written `en_US` becomes `en-US`, as EPUB and PDF ask. One that is no language tag (« English ») is left out.
- An OCD-EPUB made to put a script in what is written from it (through an id, or the MathML of a formula) no longer does.
- The fonts of a reflowable EPUB keep the statement of their licence (SIL Open Font License), and font tools read them.
- `NOTICE` names everything the jar holds, with its version, its address, its licence and what was changed.
- `--addFont` works again on a command line.
- The fixed-layout EPUB without a text layer claims only what its pages hold: no headings, no text alternatives, and that its text
  suffices only when every page has some and none shows a picture.
- A form field whose widget does not name its page is kept, with its value.
- A tagged PDF made by a browser keeps its headings and paragraphs when its blocks sit in nested groups (a `div` in a `div`). They were read
  as one paragraph.

## 2.0.0 (2026-12-30)

Under the [PolyForm Noncommercial License 1.0.0](LICENSE.md), or a [commercial licence](COMMERCIAL.md) for every other use.

### Added

- **Marks of origin.** The PDFs, EPUBs and HTML pages jexter writes say that they come from it: unseen on the page, and without any data
  about the user or the document ([usage](doc/USAGE.md#where-a-file-comes-from)). `cli.Origin` reads them back.
- **Tagged PDF**: `--tagged` writes PDF/UA-1 from the document's structure, painting the same page.
- **Accessible fixed-layout EPUB**: `--textLayer` lays the words over each page for screen readers, search and selection.
- **Four looks** for the reflowable EPUB and the HTML page (`--look`), with embedded fonts. `original` is measured on the document.
- **Tables** drawn with rules or bands, **lists** and **displayed formulas** are found by geometry.
- **Scanned PDFs are read** by the OCR engine you bind (`--ocrPages`), and the words can be redrawn as sharp text
  (`--ocrText=redrawn`).
- **Style rules**: `--styleRoles` states which style is which heading, and the `styles` target lists the styles.
- Metadata can be set at conversion (`--title`, `--authors`, `--language`…), addresses in the text made clickable (`--detectLinks`).
- `PdfImporter.unlock` opens a protected PDF with its password.

### Changed

- **Java 25 is needed**, to run the jar and to build it. The packaged applications bring their own.
- PDFBox 3.0.8, with its JBIG2 decoder 3.0.5.
- **OCD-EPUB is at version 8**, and only version 8 is read. Convert older containers again from their source.
- **Pictures are lighter.** A photograph under a mask stays a JPEG, a black and white scan stays one bit a pixel and becomes fax G4 in a PDF, and a
  picture used on many pages is stored once. Pictures of the EPUBs and of HTML are fitted to reading (`--imageMaxDpi`, `--imageQuality`).
- **Large documents convert faster**, some several times, in less memory.
- The engine holds no language model any more (`refineStructure` and `llmModel` are gone). It gives a host what such a pass needs
  ([analysis, § 8](doc/ANALYSIS.md#8-a-models-pass-in-the-host)).
- An OCR engine that fails stops the conversion with its reason, instead of leaving pages without their words.

### Removed

- The DocTags target (`DocTagsWriter`). Markdown and HTML carry the same structure.
- The binding to Azure's OCR (`AzureOcrClient`). Bind an engine of your own through `core.OcrClient`.
- The model's classes: `LlmClient`, `HttpLlmClient`, `LlmEngines`, `Refiner`, `RefinerPrompts`.

### Fixed

- A caption that a tagged PDF sets outside a figure no longer makes an EPUB that checkers refuse: it is a paragraph with the look of a
  caption, and the `<caption>` of its table when it has one. The caption of a list is no longer lost in Markdown.
- The jar and the packaged applications carry jexter's licence and notices, in `META-INF/sugarcube-jexter/` and beside the launchers. They
  held only those of PDFBox.
- Text drawn twice for a shadow or a halo is read once. Text beyond the edge of the page is not read.
- In a tagged PDF, tables with `THead` and `TBody` keep their rows, and code keeps its lines and indents.
- Hidden layers stay hidden. Gradients inside patterns, JPEG 2000 pictures under a mask and four-ink JPEGs are painted right.
- Fonts that name their glyphs by number, Type 3 fonts and turned pages no longer lose their words.
- The redaction audit no longer reports white text on a coloured shape that lies on a white one.
- Prism's page number names the page being read.
