# Analysis: how a flat page becomes a structured document

A PDF says where each glyph is painted. It rarely says what is a heading, where a paragraph ends or which column
comes first. The analysis layer (`sugarcube.jexter.ocd.analysis`) recovers that from geometry: lines, spaces,
paragraphs, reading order, running heads, headings, lists, figures with their captions, tables, displayed
formulas. It uses no machine learning and no vocabulary, so it behaves the same on a born-digital page, on the
output of an OCR engine and in a language nobody tested.

**Contents** · [Three rules](#three-rules) · [The pipeline](#the-pipeline) · [Where the structure comes from](#where-the-structure-comes-from)
· [1 Cleaning](#1-cleaning) · [2 Ids](#2-ids) · [3 Running heads and feet](#3-running-heads-and-feet)
· [4 Lines, spaces, paragraphs](#4-lines-spaces-paragraphs) · [5 Drawings](#5-drawings)
· [6 Headings, lists, paragraphs](#6-headings-lists-paragraphs) · [6b Figures](#6b-figures) · [6c Tables](#6c-tables)
· [6d Formulas](#6d-formulas) · [7 Reading order](#7-reading-order) · [8 A model's pass](#8-a-models-pass-in-the-host)
· [Verification](#verification)

## Three rules

**1. Nothing here moves a pixel.** A pass sets a node's role, orders the page's content, wraps nodes in groups that
paint nothing of their own, or builds a tree that *references* nodes by id. The renderer paints by `z`, which no pass
changes. So the structure can be wrong without the page ever being wrong, and it can be thrown away and redone.

**2. Detect the obvious, defer the ambiguous.** A heading style that *recurs*, a column the white space *cuts*, a
table whose rules are *drawn* are facts. A bare « § 4 », or a table that only white space suggests, is an opinion:
it stays plain text for a person in the editor or for [a model's pass](#8-a-models-pass-in-the-host). A wrong
structure is worse than none.

**3. One authority per concern.** One class owns lines, one owns spaces, one owns reading order. When two places
could decide the same thing, one of them is removed.

| Concern | Authority | Decides by |
|---|---|---|
| lines | `Liner` | vertical overlap |
| word spaces | `Spacer` | the gaps of the line itself |
| columns, blocks, reading order | `XYCut` | white corridors |
| paragraphs | `Segmenter`, `Paragrapher` | size, weight, leading, indents |
| running heads and feet | `Furniture` | what recurs on the next page of the same side |
| drawings | `GraphicClusterer` | proximity and paint order |
| headings | `FontProfile`, `StructureBuilder` | styles that are elevated and recur |
| heading text against the bookmarks | `OutlineAligner` | the document's own navigation |
| list items | `Lists` | a marker set off its text |
| figures and captions | `Figures` | zones free of body copy |
| tables | `Tables` | rules and bands the page draws |
| displayed formulas | `Formulas` | maths fonts |
| style rules given by the caller | `StyleRoles` | the caller |

## The pipeline

`Analysis.run` takes any document in memory, whether imported from a PDF or read back from an OCD-EPUB.
**[`Analysis.java`](../src/sugarcube/jexter/ocd/analysis/Analysis.java) is the authority on the order**; it gives the
reason for each position beside it.

```
Cleaner.clean                 back to pure ink; leaf ids
Tables.cut                    a run across a table's columns becomes one run a cell
Paragrapher.recompose         lines, spaces, blocks, paragraphs
Furniture.detect              running heads and feet get their role
GraphicClusterer.cluster      vector paths become drawings
OutlineAligner.align          title blocks re-cut on the bookmarks
IdStamper.fill                ids for what was just created
TagGaps.fill                  a tagged PDF only: the pages its tags leave out
buildOutline                  bookmarks, or the heuristic (see below)
Tables.place                  tables replace the blocks they cover
Figures.place                 the body's pictures become figures, with their captions
Formulas.place                displayed formulas are gathered
HeadingRoles.project          the best structure tags the headings on the pages
LanguageDetector.detect       the language, when none is declared
```

Three options gate it, all on by default: `structure`, `detectHeaders`, `graphics`. It is idempotent: a second run
writes the same container. `restructureText` and `restructureHierarchy` are two partial re-runs that Prism offers, each
a subset of `run`.

## Where the structure comes from

A document can carry several structures side by side, each named with its source. They coexist; the reader chooses.

| Id | Source | Built by |
|---|---|---|
| `pdf` | the PDF's own tag tree (PDF/UA) | `TaggedStructureBuilder`, at import |
| `outline` | the bookmarks | `BookmarkStructureBuilder` |
| `heuristic` | geometry | `StructureBuilder` |
| `model` | a language model run by the host | [§ 8](#8-a-models-pass-in-the-host) |

A tagged PDF keeps its own tree. Otherwise the bookmarks build one. Otherwise geometry does. `generateOutline` asks for
the heuristic as well.

- **A tag tree is trusted only if it says something.** One that marks less than half of the text (a skeleton written
  with tagging off) is ignored and the page is read as untagged. The text of an `/Artifact` is not counted. Pages that a
  good tree leaves out, an annex merged in afterwards for example, are read by geometry and added (`TagGaps`).
- **Bookmarks that match no text are navigation only.** A layout program's file names, one per spread, build no
  structure. A title without a word (« 4 », « 1-19 ») is never matched as text.

**The navigation is ground truth, not a vocabulary.** A bookmark's title is a string quoted from the page itself. Where
the geometry disagrees with it, the title wins: `OutlineAligner` merges a title split over two blocks, cuts one fused
with the text under it, and tags it `heading-N` from its depth in the tree.

`BookmarkStructureBuilder` then finds the block each bookmark stands for: the one whose words *are* the title, else
the closest match on the page, else the exact title on the next page (hyperref sets the destination before the page
break), else the block nearest the destination. Every other block is attached as a paragraph under the heading before
it, because the writers project the structure tree as their only source of content.

`HeadingRoles` writes the result back on the pages: whatever the source, a paragraph referenced by a heading gets
`data-role="heading-N"`. A consumer that reads only pages needs nothing else.

## 1. Cleaning

`Cleaner` brings any document back to the same base, in one pass:

- wrappers that paint nothing (`OCDParagraph`, `OCDGraphic`, `OCDBreak`) are dissolved; groups that do paint
  (opacity, blend, clip) are kept and entered;
- every blank glyph is removed from every run. Spaces are not trusted from the source, they are worked out again
  by `Spacer`;
- references held by an existing structure follow the nodes to their new place.

**Whether a glyph is blank is decided by its outline, never by its text.** The character a font claims is only the
producer's word. Some press subsets map a capital letter to U+0020; trusting them deleted that letter everywhere.

## 2. Ids

`IdStamper.fill` is the only place ids are given. It runs twice, for the leaves after cleaning and for the wrappers once
they exist. It never changes an id that is already set.

## 3. Running heads and feet

A running head is a line that comes back on the *next page of the same side*. Odd and even pages are therefore two
stacks, and each is judged against itself.

- A line at the edge of page *p* is compared with the line in the same position on *p−2* and *p+2*: the whole string,
  upper-cased, digits kept, by normalised Levenshtein distance. A mean of 0.60 or more makes it furniture. When that pair
  is inconclusive, *p−1* and *p+1* are tried.
- Only lines at the very edge qualify. A header is the contiguous run going down from the top, a footer the one going up
  from the bottom, each line within twice its height of the previous one. A legal note repeated on every page is just as
  stable as a folio, but it is not at the edge.

- A chapter opens with its page number at the foot where the other pages carry it at the head, and nothing repeats it. A
  number alone on the outermost line, clear of the text, is the folio when at least three pages agree on its distance to their
  place in the document.
- Text turned along the margin is at no edge, and never a heading (arXiv's stamp).

No pattern such as « page 3 of 12 » is looked for. A title page escapes by itself, since nothing resembles it two pages
later. `Furniture.isRunning` is what every later pass asks.

## 4. Lines, spaces, paragraphs

```
runs ── Liner ──▶ lines ── XYCut ──▶ regions ── Liner + Spacer ──▶ frozen lines ── Segmenter ──▶ blocks ── Paragrapher ──▶ paragraphs
```

### Lines: `Liner`

Two runs share a line when their vertical bands overlap by at least a third of the smaller one. Nothing else is
consulted: no size, font or character. A raised or lowered index therefore belongs to its line without a special rule.

- A line's band is that of its **tallest run**, never the union of its runs. A union grows with each run it takes, and
  two columns on offset baselines end up chained into one line.
- Runs of one line stand side by side. A run lying *across* another that is at least twice or at most half its size is on
  another line: a 9 pt line fits inside the descenders of a 103 pt word.
- Before the columns are known, a band is cut at any gap over half an em. A bullet that opens its band stays with the
  words that follow within 3 em, otherwise bullets would form a column of their own.

### Spaces: `Spacer`

Once a line is final it is **frozen**: its runs are ordered left to right, its spaces are placed, and it is never
touched again.

At each seam between two glyphs, the space left over is measured as a fraction of the font's own space width. The line
then names its own threshold. Going up its sorted gaps, the first value that stands clearly above the tight cluster below
it opens the word spaces. It is the *first* valley and not the widest: in a justified column a tight space (0.36) and a
loose one (1.2) sit further apart than a letter gap and a space.

- The threshold never falls below 0.28 on a line that has wider gaps, nor below 0.10 on a line set tight. A single loose
  pair of letters between the two is not a space (« Symb ol »).
- A line with no valley gets no space rather than a guess. A line with too few seams uses the default, but for letters alone, all
  as far from one another and nearer than words are: a short word set wide (« S P O R T »).
- On a line set wide, a pair or two drawn together (« AV ») stand under the other letters and look like the tight cluster. When more
  than half of the seams stand at one distance, nearer than words are, they are the letters.
- Beside a Chinese or Japanese character no gap is a space. A Hebrew or Arabic line is left as its producer ordered it.
- Each line ends on a space, unless it ends on a hyphen. The hyphen stays painted and is resolved when the text is
  read out: it is kept when the document writes the compound whole elsewhere (`allers-retours`), dropped when it writes
  the joined word, and otherwise dropped before a lowercase letter and kept before a capital (`Saint-Gall`).

- An accent set as a glyph of its own over the letter after it (TeX, many publishers' fonts) goes with that letter: no space
  beside it, and the read-out writes « é ».

A space is stored as a **sentinel**: a glyph numbered −1, with the text `" "` and no outline. No renderer paints it, every
reader sees it. `OCDBreak` marks where a line ends for reflow and never stands for a space.

*Known limit.* A table header set at 90° is read correctly from the model. Extracted again from any PDF's text layer,
ours or the source's, it comes out as isolated letters.

### Columns: `XYCut`

One engine serves both segmentation and reading order: XY-Cut++, after Nagy and Seth (1984) and Liu et al.,
*Advanced Layout Ordering via Hierarchical Mask Mechanism* (arXiv:2504.10258, 2025). A region is cut along its white
corridors, then each part again. Three things make it work on real pages:

- **Wide items are set aside.** A banner across two columns fills the gutter and hides it. An item much wider than the
  median that overlaps two others is removed before the cut and put back by its height on the page.
- **A corridor is judged by its depth**, relative to the text on each side. One that is nearly empty still cuts; a page
  margin never does.
- **Thresholds come from the text's own line height**, not from the width of the blocks. Newspaper gutters are 11 to 22 pt,
  narrower than any threshold taken from their columns. A narrow gutter also needs a column on each side, taller than two
  lines, so that a label and its value stay together.

Only text cuts a page. Drawings and photographs are placed afterwards. Adding them to the cut bridges the gutters: on
one test page, 21 clean regions became 8.

### Paragraphs: `Segmenter` and `Paragrapher`

Inside a region, a new block opens on a jump in size (1.20 times), a change of weight, a marker or enumerator, a raised
note number, or an abnormal leading. The leading is judged against the region's own rhythm, scaled to the size of the
lines. A change of **font name never opens a block**: an italic word in a sentence would cut it.

Running text set without space between paragraphs is cut at its **first-line indents**. The line must start half an em to
four ems in from a margin that most lines keep, after a line that ends short, or anywhere in a justified text. Centred
lines, drop caps and hanging indents are recognised and left alone. The measure must be fifteen ems wide at least, so an
index is not read as prose.

Many texts have neither white nor indent: the only sign is **a line ended on purpose**. A line that had room for the first word of the
next one, and half more, ended its paragraph. What it is measured against, and what it is not asked of:

- The measure is the one the block's lines reach, or the column's for three lines and fewer. A line with a hole in it says nothing of the measure.
- **Entries that hang** (a bibliography, a glossary) are cut at each line that comes back to the margin, full or not, when what hangs
  always follows a full line.
- **A text that goes round a picture** is not cut: its lines end a little further each time. Nor is a line that ends on a hyphen, a
  title, a verse, an index or a centred text, whose lines stand at several edges, nor code. A single word longer than the measure (an address) is not it.
- **A bold line within a sentence** opens no block: the line before it is full, so is its own, and the leading is the text's. A heading has
  room somewhere.
- Most lines drawn in turn, one over the other and back, are two things side by side: they are left to the column cut.

A full line that `XYCut` took for a banner is put back in its paragraph: one size, one left edge, the same leading, no marker.

When in doubt the pass cuts too much rather than too little. Every line ends on a word boundary, so the text stays
right across the cut. `Paragrapher` wraps each block in an `OCDParagraph` and marks its line ends.

## 5. Drawings

`GraphicClusterer` gathers neighbouring paths, contiguous in paint order, into one `OCDGraphic`, with the small labels and
images inside. It leaves out page backgrounds and frames, uniform grids and lone paths. A run made only of rules is
a table's, and a column of copy is never swallowed.

`OCDGraphic` is a presentation object: this is one drawing. `FIGURE` is a logical one: the text shows this picture. A logo
in a page header is the first and never the second.

## 6. Headings, lists, paragraphs

### Headings

`FontProfile` reads the document once and counts, for each style (size to the half point, bold or not over the whole
line), its ink, its pages and its occurrences. The style with the most ink is the body. Then:

> A style is a heading when it is **elevated** (larger than the body, or bold at its size) **and recurs**, on two pages
> or three times.

Recurrence is what keeps a decoration or a label in a figure from becoming a heading. The block must also be short: two
lines (four when it is larger than the text) and 160 characters at most. Recurring styles are ranked by size. Four refinements:

- **The title** is the largest style above everything else. It stands alone at level 1 and the chapters start at level 2.
- **A magazine sets each title in its own size**, so none recurs. Styles that are each the largest text of their pages,
  and that cover three pages together, form the first level.
- **A lone label** is a heading: bold, set once, four lines at most, centred or flush over the body text that starts right below. This is
  a paper's « Abstract ».
- **Another dress at the text's own size** (italic, another face, a colour) makes a heading when at least three blocks that wear it, and a third of
  all that do, stand as one: a line or two, more white above than under, the text right below at the same left edge.
- **The title of a paper** is often smaller than the journal's name. On the first page a block a quarter larger than the text, of three
  words and more, is a heading; further on, so is a page's largest text when it is half as large again.
- **A title over several lines** set as blocks of their own is one heading, unless a line opens on a marker or a larger title stands above: those are
  a slide's points.
- **A sentence drawn out large** between two paragraphs, the summary under a title, a byline and a caption in italic head nothing.
- **Labels side by side, names one under the other**: three short blocks on a line, or three in a row in one style with nothing between
  them, head nothing, unless they are larger than the text. A bold label over its own text of two lines is one, whatever stands beside it.
- **A style that also sets running text is no heading**, however large. Two paragraphs of four lines are enough to rule
  it out.

*Known limit.* A bold enumerator before a long regular title (« **Art. 10** Traitement médical ») stays a paragraph,
unless the bookmarks or the caller's rules say otherwise.

### Style rules from the caller

A layout program gives each level one style, so a caller can state the structure in one line:
`styleRoles="18pt bold=h1; #1f4e79 11pt=h2; 7pt=skip"`. The first rule that matches a block's dominant style decides:
`h1` to `h6`, `p`, `skip` (left out of the text, still on the page) or `auto`. The rules then *are* the structure, above
tags and bookmarks. The `styles` target lists the styles of a document with the rule that names each.

### Lists

A block is a list item when its first line opens on a marker, recognised by character class (`core.ListMarker`), **and**
the page sets it as one: the marker stands off its text, or the following lines hang past it, or the block is indented, or
it belongs to a column of the same bullet. A paragraph that merely starts with « 1. » stays a paragraph. A bullet
whose font names no character is recognised by its place: one glyph, a gap, then text. The item keeps the page's marker; a list is ordered when its marker holds a letter or a digit.

### Paragraphs cut by a page or a column

A block continues the paragraph before it when that one ended on a full line, had wrapped at least once, has the same
text size, and the new block opens the next page or column without an indent. A caption or a chart's labels read in
between do not break the link. A drop cap joins the paragraph it opens, and its word reads whole.

## 6b. Figures

A structure made of text alone loses every picture. `Figures.place` gives each picture of the body a `FIGURE`, where it
is first read, in the `outline` and `heuristic` trees. A tagged PDF's own tree is left as it is.

- **What counts**: a picture or drawing with ink, at least 24 pt on each side, that is not running furniture, not
  repeated on most pages, and not the background or the frame of a text.
- **What is one figure**: pieces grow together while they are within 12 pt and the box around them holds no body text.
  Short labels between two pieces join them. Two figures that each have a caption stay two.
- **Label or text**: 100 characters or more is body text, unless half of it lies on the drawing. A column of four lines is
  always text, whatever photograph lies under it. A paragraph only partly inside a drawing keeps its words: each word has
  one owner.
- **A mark beside a drawing** — a line no wider than 2.5 times its size, not flush with the text around — is its label: a tick, the
  name of an axis. No caption is that short.
- **The caption** is the paragraph right under or over the picture, within two text sizes, a few lines long, and set for it:
  centred on it, within its width or flush with its left edge. No word such as « Figure » is looked for.
- A picture tiled three times or more over a page is shown once.

## 6c. Tables

`Tables` reads only what the page draws.

- **A grid.** Horizontal and vertical rules are snapped to shared lines within 3 pt. Each smallest box closed by four rules
  is a cell. A cell over several rows or columns is merged, unless its words stand in several of them. Where only the groups of
  rows are ruled (a header, a body, a total), each line that fills every column the group fills is a row.
- **Rules or bands alone.** Three horizontal rules with the same ends, or alternating bands. The columns are then the white
  gaps of 6 pt or more that every line leaves.
- **The header** is the first rows set in a font or size that no row below uses, or the row above a rule of its own.
- **Not a table**: cells that overlap or are mostly empty, a grid that a curve or a bar crosses (a plot), cells of more
  than 25 words (framed prose), fewer than two rows.

The importer sets one run per baseline, so a row arrives as one run across its cells. `Tables.cut` splits it at the column
lines before the lines are built. `Tables.place` later puts each `TABLE`, `ROW` and `CELL` where its blocks were.

On the ICDAR 2013 set (156 tables, those without rules included), regions are found with a precision of 0.93 and a
recall of 0.46. The rest are tables that only white space suggests, which this pass does not guess.

## 6d. Formulas

A TeX formula arrives in pieces: an arrow, an index, the two halves of a fraction. `Formulas.place` starts from paragraphs
mostly set in a maths font and joins the neighbours that are close or on the same lines. The result is one `FORMULA` that
references every piece. The reflowable book draws it as the page does, as vector paths in the text's colour, with its words
as its accessible name. Its MathML, if any, comes from a model's pass.

## 6e. What the reflowable book adds

The writer (`BookIdentity`, `HtmlWriter`) reads a few facts of the setting that the tree does not hold. Each is a class of the
book's sheet, never a change to the structure.

| On the page | In the book |
|---|---|
| a printed table of contents: three lines or more ending on a leader and a number | one entry a line, its number at the right, a link to its page, no leader |
| one or two lines set whole in bold, or larger than the body, and no heading | a label (`label`): it keeps its weight |
| a paragraph wholly in italic in a roman body | `slanted` |
| a paragraph wholly in a fixed pitch in a body that is not | `<pre>`, its lines and indents kept |
| text whose font names no character | drawn as the page draws it: a picture that reads nothing is better than a paragraph lost |

## 7. Reading order

`Paragrapher` applies `XYCut.order` once to the page's content. The order of the content **is** the reading order, and paint
order is each node's `z`. Every later pass, and the read-out (`OCDIndex`), follows it.

- A drawing never cuts a column, and no horizontal cut passes through it, unless it is the ground the whole region is set on.
- A region that nothing cuts is read row by row, each row from left to right.
- A gap is not a gutter when one side is a single line that continues a line of the other side. In a page of maths, the space
  around a relation is as wide as a small gutter.

## 8. A model's pass, in the host

The engine holds no language model: no key, no network call, no cost. A program that embeds it may ask a model, and the
engine provides what makes the answer safe. It is all data, in `sugarcube.jexter.assist`.

- **`PageView`: the page as text.** One line per text line, with its id, its place on a grid from 0 to 100, its style, its
  words, and the marks the engine already knows. Each block says what the engine decided: `=h2` is given by tags or
  bookmarks, `~li` is a guess. A text model can then reason on the layout without a picture.
- **`Tree`: the answer, read back over those ids.** The model names words, it never writes them. An unknown id is refused,
  a word is used once. The prompt is the contract and is fingerprinted, so a recorded answer is replayed only for the prompt
  it answered.
- **`FormulaPass`: the pass reduced to formulas.** Only pages with a maths font are asked. A formula is kept only when its LaTeX
  can be written as MathML (`TexMath`, a known subset) and draws exactly the glyphs of the lines it names, as many times each,
  no more and no fewer. Refusals are reported with their reason.
- **`StructureReconciler`** (`ocd.analysis`) brings pages that were asked one by one back to one hierarchy, from the sizes
  of their headings.

Whoever runs the pass, four rules hold. An answer that covers less than half of the blocks is refused whole. A failure
changes nothing. The result is a structure of its own, with its source, *beside* the others. And the words always stay the
page's.

## Verification

`node nimbus-jexter.cjs --run=test` runs the gates (`test/Gates.java`). For this layer:

| Gate | Holds |
|---|---|
| `PIXELS` | the analysed page renders what PDFBox renders |
| `AGAIN` | a second analysis writes the same container |
| `ROUTE` | PDF to Markdown, and PDF to OCD to Markdown, give the same bytes |
| `NAV`, `TAGS`, `FURNITURE`, `STRADDLE` | bookmarks, tags, running heads and page breaks are honoured |
| `FIGURES`, `TABLES`, `FORMULA`, `ORDER`, `REFLOW` | what the structure says, and what a reader gets |

The `stages` target exports the geometry of every stage (`runs`, `lines`, `leaves`, `blocks`, `labeled`), recomputed with
the same classes; Prism draws it over the page. A change is measured on real documents before it is kept, and reverted
when a gate says so.
