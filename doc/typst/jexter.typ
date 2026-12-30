// jexter, a technical overview. The one source of the PDF attached to each release.
//
//   typst compile --root . --font-path src/sugarcube/jexter/write/look/fonts doc/typst/jexter.typ jexter-overview.pdf
//
// Run from the repository's root (Typst 0.13 or newer). The typefaces are the ones the reflowable book embeds (Literata, Inter,
// JetBrains Mono, all OFL), so nothing has to be installed. Typst replaces a missing family without a word: if the page
// looks wrong, check --font-path first. The PDF is never committed.

#let ink    = rgb("#17212b")
#let soft   = rgb("#566370")
#let hair   = rgb("#dbe2ea")
#let brand  = rgb("#33699f")
#let deep   = rgb("#1b3a5b")
#let sky    = rgb("#bfd9f2")
#let pale   = rgb("#eef4fa")
#let sans   = "Inter"
#let mono   = "JetBrains Mono"

#let MARK = ```
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100" role="img" aria-label="Sugarcube">
  <title>Sugarcube</title>
  <path d="M50 8 L88 28 L50 48 L12 28 Z" fill="#BFD9F2"/>
  <path d="M12 28 L50 48 L50 92 L12 72 Z" fill="#5E9BD6"/>
  <path d="M88 28 L50 48 L50 92 L88 72 Z" fill="#33699F"/>
  <path d="M50 8 L88 28 L50 48 L12 28 Z M12 28 L50 48 L50 92 L12 72 Z M88 28 L50 48 L50 92 L88 72 Z"
        fill="none" stroke="#0F1318" stroke-width="3" stroke-linejoin="round"/>
</svg>
```.text
#let XYCUT = ```
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 780 320" font-family="Inter">
  <defs>
    <marker id="ord" markerWidth="9" markerHeight="9" refX="6.5" refY="3" orient="auto"><path d="M0,0 L6.5,3 L0,6 Z" fill="#3b5b7a"/></marker>
    <marker id="bad" markerWidth="9" markerHeight="9" refX="6.5" refY="3" orient="auto"><path d="M0,0 L6.5,3 L0,6 Z" fill="#c1452f"/></marker>
  </defs>

  <!-- LEFT: plain XY-cut fails -->
  <g transform="translate(28,20)">
    <text x="160" y="0" text-anchor="middle" font-size="13.5" font-weight="600" fill="#c1452f">Plain XY-cut</text>
    <rect x="0" y="14" width="320" height="250" rx="6" fill="#ffffff" stroke="#dfe1db" stroke-width="1.5"/>
    <!-- banner spanning full width -->
    <rect x="18" y="32" width="284" height="38" rx="5" fill="#e7edf4" stroke="#cdd9e6"/>
    <text x="160" y="56" text-anchor="middle" font-size="12" fill="#27425c">full-width banner erases the gutter</text>
    <!-- two columns -->
    <rect x="18" y="86" width="130" height="160" rx="5" fill="#f6f7f4" stroke="#e6e7e2"/>
    <rect x="172" y="86" width="130" height="160" rx="5" fill="#f6f7f4" stroke="#e6e7e2"/>
    <g stroke="#d7dad4" stroke-width="4" stroke-linecap="round">
      <line x1="32" y1="104" x2="134" y2="104"/><line x1="32" y1="118" x2="134" y2="118"/><line x1="32" y1="132" x2="120" y2="132"/>
      <line x1="186" y1="104" x2="288" y2="104"/><line x1="186" y1="118" x2="288" y2="118"/><line x1="186" y1="132" x2="276" y2="132"/>
    </g>
    <!-- wrong serpentine order crossing the gutter -->
    <path d="M83 150 H 237" fill="none" stroke="#c1452f" stroke-width="2" stroke-dasharray="5 4" marker-end="url(#bad)"/>
    <path d="M237 175 H 83" fill="none" stroke="#c1452f" stroke-width="2" stroke-dasharray="5 4" marker-end="url(#bad)"/>
    <text x="160" y="225" text-anchor="middle" font-size="11.5" fill="#c1452f">rows read across the columns</text>
  </g>

  <!-- RIGHT: XY-Cut++ -->
  <g transform="translate(432,20)">
    <text x="160" y="0" text-anchor="middle" font-size="13.5" font-weight="600" fill="#2b567f">XY-Cut++</text>
    <rect x="0" y="14" width="320" height="250" rx="6" fill="#ffffff" stroke="#dfe1db" stroke-width="1.5"/>
    <!-- banner masked out -->
    <rect x="18" y="32" width="284" height="38" rx="5" fill="#e7eff8" stroke="#8ec63f" stroke-dasharray="5 4"/>
    <text x="160" y="50" text-anchor="middle" font-size="11" fill="#33699f">banner set aside</text>
    <text x="160" y="64" text-anchor="middle" font-size="11" fill="#33699f">put back by its height</text>
    <!-- columns now cut cleanly -->
    <rect x="18" y="86" width="130" height="160" rx="5" fill="#f6f7f4" stroke="#e6e7e2"/>
    <rect x="172" y="86" width="130" height="160" rx="5" fill="#f6f7f4" stroke="#e6e7e2"/>
    <line x1="160" y1="86" x2="160" y2="246" stroke="#8ec63f" stroke-width="2" stroke-dasharray="3 3"/>
    <text x="160" y="262" text-anchor="middle" font-size="10.5" fill="#6a8a4a">the gutter cuts</text>
    <g stroke="#d7dad4" stroke-width="4" stroke-linecap="round">
      <line x1="32" y1="104" x2="134" y2="104"/><line x1="32" y1="118" x2="134" y2="118"/><line x1="32" y1="132" x2="120" y2="132"/>
      <line x1="186" y1="104" x2="288" y2="104"/><line x1="186" y1="118" x2="288" y2="118"/><line x1="186" y1="132" x2="276" y2="132"/>
    </g>
    <!-- correct order: banner -> left down -> right down -->
    <circle cx="284" cy="51" r="9" fill="#3b5b7a"/><text x="284" y="55" text-anchor="middle" font-size="11" font-weight="600" fill="#fff">1</text>
    <path d="M83 150 V 200" fill="none" stroke="#3b5b7a" stroke-width="2" marker-end="url(#ord)"/>
    <circle cx="83" cy="148" r="9" fill="#3b5b7a"/><text x="83" y="152" text-anchor="middle" font-size="11" font-weight="600" fill="#fff">2</text>
    <path d="M237 150 V 200" fill="none" stroke="#3b5b7a" stroke-width="2" marker-end="url(#ord)"/>
    <circle cx="237" cy="148" r="9" fill="#3b5b7a"/><text x="237" y="152" text-anchor="middle" font-size="11" font-weight="600" fill="#fff">3</text>
  </g>
</svg>
```.text

#let mark(..a) = image(bytes(MARK), format: "svg", ..a)

#set document(title: "jexter: one model for every document", author: "Sugarcube Information Technology Sàrl",
  description: "A technical overview of jexter, a document engine", keywords: ("PDF", "EPUB", "PDF/UA", "redaction", "OCD"))
#set text(font: "Literata", size: 10.2pt, fill: ink, lang: "en")
#set par(justify: true, leading: 0.74em, spacing: 1.15em)

// ── cover ────────────────────────────────────────────────────────────────────────────────────────────────────────
#page(margin: (x: 2.4cm, top: 3cm, bottom: 2cm), fill: deep)[
  #set text(font: sans, fill: white)
  #set par(justify: false)
  #mark(width: 58pt)
  #v(5.2cm)
  #text(size: 66pt, weight: 700, tracking: -2pt)[jexter]
  #v(-0.7cm)
  #text(size: 20pt, fill: sky)[One model for every document.]
  #v(0.9cm)
  #block(width: 11.5cm, text(font: "Literata", size: 12pt, fill: white)[
    jexter reads a PDF, a scan or a photograph into one model, recovers its structure, and writes it back as PDF,
    EPUB, HTML, SVG or Markdown. The page stays exact. The text becomes usable.
  ])
  #v(1fr)
  #line(length: 100%, stroke: 0.5pt + sky.transparentize(60%))
  #text(size: 9pt, fill: sky)[Technical overview #h(1fr) Java 25 · Apache PDFBox · Noncommercial or commercial licence]
]

// ── pages ────────────────────────────────────────────────────────────────────────────────────────────────────────
#set page(margin: (x: 2.4cm, top: 2.5cm, bottom: 2.2cm),
  footer: context [
    #set text(font: sans, size: 8pt, fill: soft)
    © 2026 Sugarcube Information Technology Sàrl #h(1fr) #counter(page).display()
  ])
#show heading: set text(font: sans, fill: deep)
#show heading.where(level: 1): it => block(above: 2.2em, below: 0.9em, sticky: true, text(size: 19pt, weight: 700, tracking: -0.3pt, it.body))
#show heading.where(level: 2): it => block(above: 1.7em, below: 0.7em, sticky: true, text(size: 12pt, weight: 700, fill: brand, it.body))
#show raw.where(block: false): it => text(font: mono, size: 8.8pt, fill: brand, it.text)
#show raw.where(block: true): it => block(width: 100%, fill: deep, radius: 5pt, inset: 13pt, breakable: false)[
  #set text(font: mono, size: 8.2pt, fill: white)
  #set par(justify: false, leading: 0.75em)
  #for l in it.lines { l.text; linebreak() }
]
#show figure.caption: it => block(width: 88%, text(font: sans, size: 8.4pt, fill: soft, it))
#show figure: set block(above: 1.6em, below: 1.6em, breakable: false)
#show link: set text(fill: brand)

#let sheet(widths, ..rows) = {
  let r = rows.pos()
  set text(font: sans, size: 8.8pt)
  set par(justify: false, leading: 0.6em)
  table(columns: widths, stroke: none, inset: (x: 0pt, y: 6pt), column-gutter: 14pt, align: left,
    table.hline(stroke: 1pt + brand),
    table.header(..r.first().map(c => text(weight: 700, fill: brand, c))),
    table.hline(stroke: 0.5pt + brand),
    ..r.slice(1).map(row => (..row, table.hline(stroke: 0.4pt + hair))).flatten())
}
#let card(title, body, fill: pale, fg: ink) = block(width: 100%, fill: fill, radius: 6pt, inset: 11pt)[
  #set text(font: sans, size: 8.6pt, fill: fg)
  #set par(justify: false, leading: 0.6em, spacing: 0.8em)
  #text(size: 10pt, weight: 700, title) \
  #body
]
#let chip(t, fill: pale, fg: deep) = box(fill: fill, radius: 4pt, inset: (x: 8pt, y: 6pt), text(font: sans, size: 9pt, weight: 700, fill: fg, t))

= One model in the middle

Most converters go straight from one format to another. Each pair needs its own code, and each makes its own mistakes.
jexter goes through a single model, the *Open Canonical Document* (OCD). Everything it reads becomes that model, and
everything it writes is a view of it. Positions, fonts, colours and reading order are settled once, for every output.

#figure(caption: [Every input is read into one model. Every output is written from it.])[
  #grid(columns: (1fr, auto, 1.1fr, auto, 1.5fr), align: horizon + center, column-gutter: 12pt,
    stack(spacing: 7pt, chip("PDF"), chip("Scan, photo"), chip("OCD-EPUB")),
    text(fill: brand, size: 18pt, font: sans)[→],
    block(fill: deep, radius: 8pt, inset: (x: 14pt, y: 22pt), width: 100%)[
      #text(font: sans, size: 19pt, weight: 700, fill: white)[OCD] \
      #text(font: sans, size: 8.4pt, fill: sky)[the page · its meaning]
    ],
    text(fill: brand, size: 18pt, font: sans)[→],
    grid(columns: 2, gutter: 7pt, align: left, chip("PDF, PDF/UA"), chip("EPUB, fixed"), chip("EPUB, reflow"), chip("HTML"), chip("Markdown"), chip("SVG"),
      chip("OCD-EPUB"), chip("Raster")),
  )
]

The model keeps two layers apart.

#grid(columns: (1fr, 1fr), column-gutter: 14pt,
  card("Presentation: what is painted")[Text runs, paths, pictures, groups, media. Glyph outlines, gradients, masks, blend
    modes, clips. In the order in which they are painted.],
  card("Logic: what it means", fill: deep, fg: white)[Headings, paragraphs, lists, tables, figures, formulas. In the order in which they are read.
    It only points at the page, and never changes it.],
)

#v(0.4em)
This is why the result can be both an exact replica and a clean text. It is also why a mistake in the structure can never damage
the page.

== A format that can be opened anywhere

Saved to disk, the model is an *OCD-EPUB* (`.ocd.epub`): a valid fixed-layout EPUB 3 that any reader displays, and at the same time
the complete model, which jexter opens again without loss. Pages are strongly typed SVG. Fonts are stored once, as
outlines. No script is ever embedded. The format is versioned and specified in full.

= Reading a page

A PDF is a list of painting instructions. jexter follows them one by one and keeps what they say, down to the details that usually
get lost.

#sheet((3.2cm, 1fr),
  ("What", "What is kept"),
  ("Text", "Faces, sizes, kerning, rotation, letter by letter. Subsets of one font are merged. Damaged fonts are repaired. Text drawn twice for a shadow or a halo is painted twice and read once."),
  ("Drawings", "Fills, strokes, gradients, blend modes, transparency groups, clips."),
  ("Pictures", "JPEG, JPEG 2000, JBIG2, fax and four-ink pictures. A photograph stays its own JPEG, a scan stays one bit a pixel."),
  ("Colour", "sRGB for the screen, with the CMYK values and the output intent kept beside it for print."),
  ("The rest", "Links, bookmarks, layers, annotations, form fields, metadata, PDF/UA tags."),
)

A scan or a photograph goes the same way. The picture is the page, and the words an OCR engine finds are laid over it as a separate
layer that names the engine and how sure it was of each word.

= Recovering the structure

What comes out of a PDF is exact and flat: it has no paragraph, no heading and no order. The analysis rebuilds them *by geometry
alone*. There is no machine learning and no word list, so it works on the output of an OCR engine and in any language, and
gives the same answer every time.

#sheet((3.2cm, 1fr),
  ("Step", "How it decides"),
  ("Lines", "Two runs share a line when they overlap by a third of the smaller one. Indices and exponents need no special rule."),
  ("Word spaces", "Worked out from the gaps of each line, never taken from the file."),
  ("Paragraphs", "Changes in size, weight, leading and indent."),
  ("Reading order", "The white space cuts the page into columns, and the columns into blocks."),
  ("Running heads", "What comes back on the next page of the same side, at the edge."),
  ("Headings", "Styles that stand out from the body and recur. Bookmarks, when present, have the last word."),
  ("Lists, figures", "Markers set off their text. Pictures, each with the caption set for it."),
  ("Tables", "The ones the page draws, with rules or bands, cell by cell."),
  ("Formulas", "Found by their maths fonts, and drawn as the page draws them."),
)

#figure(caption: [A banner across two columns hides the gutter, and a simple cut then reads across. jexter sets the banner aside, cuts,
and puts it back.])[#image(bytes(XYCUT), format: "svg", width: 100%)]

A tagged PDF brings its own structure, and it is used. A document can carry several structures side by side, each with its source.
Whatever geometry cannot establish is left alone: a wrong structure is worse than none. A program that embeds jexter can ask a
language model for the rest. The engine gives it the page as data and accepts only answers that point at words the page really
has. jexter itself contains no model, no key and no network call.

= Writing it back

#sheet((4.2cm, 1fr),
  ("Output", "What it is for"),
  ("PDF", "A clean, normalised file. Selectable text on request."),
  ("PDF/UA-1", "The same page with its tag tree: headings, lists, tables, alternative texts, reading order."),
  ("EPUB, fixed layout", "The exact page on any reader. With a text layer, it is also read aloud and searched."),
  ("EPUB, reflowable", "A real book for small screens, in the look of the original or one of three others, its fonts embedded."),
  ("HTML", "One semantic page, with the same looks."),
  ("Markdown", "Plain structured text, for notes, search and language models."),
  ("SVG", "One page as a self-contained vector drawing."),
  ("OCD-EPUB", "The model itself."),
)

Pages can be extracted, reordered, repeated or inserted on the way, for every output.

== Accessibility

The tagged PDF paints exactly the same pixels as the untagged one. Running heads and decoration are marked as such, tables name their
header cells, and pictures carry their description. The accessible EPUB states only what is true: it claims WCAG level A when every
figure has a text alternative, and says so otherwise.

== Redaction that can be proved

A black box over a name hides it from the eye, not from the file. jexter answers two questions.

#grid(columns: (1fr, 1fr), column-gutter: 14pt,
  card("Is this file really redacted?")[The audit looks for text and pictures under opaque shapes, and shows what can still be read.],
  card("Remove it for good.")[Letters, shapes and pixels under a zone leave the document. The result is audited, and written only if it is clean.],
)

= Checked, not promised

PDFBox is both the parser and the reference renderer, so the model can be compared with the original pixel by pixel. Every change must
pass the same gates before it is published:

- the page read, written and read again is identical, byte for byte;
- the analysed page renders what PDFBox renders, and a tagged PDF renders what the untagged one does;
- the same input gives the same output, for every format;
- broken and hostile files are refused within fixed limits of memory and time.

The fixtures are small and each shows one trait. Beside them, a sweep converts hundreds of real documents and compares the figures
with those of the last accepted version, a held-out set included.

= Using it

Java 25 or newer is all it takes. With `sugarcube-jexter.jar` from a release:

```
java -jar sugarcube-jexter.jar                  # opens Prism

java -cp sugarcube-jexter.jar sugarcube.jexter.Conversion in.pdf book.epub
java -cp sugarcube-jexter.jar sugarcube.jexter.Conversion in.pdf text.md
java -cp sugarcube-jexter.jar sugarcube.jexter.Conversion in.pdf accessible.pdf --tagged

java -cp sugarcube-jexter.jar sugarcube.jexter.cli.Redact audit in.pdf
```

Three applications come with the engine. They run in a browser window, on your machine only, and load nothing from the network.

#sheet((3.2cm, 1fr),
  ("Application", "What it does"),
  ("Prism", "Read, search and listen; reorder and crop pages, fill forms, export. In development: redaction, editing, comparison."),
  ("Jexter", "Normalise PDFs: a window, a command line, or a folder that is watched."),
  ("PDFInspector", "What PDFBox sees: the object tree, the page, the text."),
)

== Licence

jexter is free for noncommercial use, under the *PolyForm Noncommercial License 1.0.0*. Any commercial use needs a commercial
licence. Source, documentation and releases: #link("https://github.com/Bloechle/sugarcube-jexter")[github.com/Bloechle/sugarcube-jexter].
