# jexter: the card

> **PUBLIC REPOSITORY (PolyForm Noncommercial, or commercial).** Everything committed here is public: code, docs, this card, the skill and every commit message.
> Never write into it: hosting, servers, private URLs, keys or tokens; customers (names, documents, contacts, prices) or market
> notes; the content or names of private repositories and services; anyone's personal data. When in doubt, leave it out and ask the
> maintainer.

jexter reads a PDF or a picture into **one** model, the **OCD** (Open Canonical Document), recovers its structure, and writes every output from that
model. This card is for whoever changes the code, person or agent.

```
PDF ─[pdfimport]→ OCDDocument ─[ocd.analysis]→ structured OCDDocument ─┬─[write.*]→ PDF · EPUB · HTML · SVG · MD
                                                                        └─[ocd.io]⇄ OCD-EPUB
```

## Read first

| For | Read |
|---|---|
| where things are | [doc/CODE.md](doc/CODE.md) |
| structure, reading order, tables, figures | [doc/ANALYSIS.md](doc/ANALYSIS.md) |
| the container, its pages and fonts | [doc/FORMAT.md](doc/FORMAT.md) |
| Prism, the HTTP contract, any script of `ui/` | [doc/FRONTEND.md](doc/FRONTEND.md) |
| commands and options | [doc/USAGE.md](doc/USAGE.md) |
| how to work here: gates, probes, traps already paid for, release | `.claude/skills/sugarcube-jexter/SKILL.md` |
| the engine drawn in one page | `ARCHITECTURE.html` |

**The source decides.** `Analysis.java` owns the order of the stages, `Conversion.java` the targets, `ConvertOptions.java` the options, `Gates.java` the gates. A
document that disagrees is corrected in the same commit. When a tab of `ARCHITECTURE.html` changes, recount its figures and open it in a browser.

## Rules that hold the engine together

- **The page is sacred.** Analysis sets roles, orders the content and builds trees that reference it. It never repaints. Rendering first, structure second.
- **Draw in document order, read in `data-order`.** Mixing them up is silent: the page looks right and the words come out wrong.
- **Geometry first.** No word list and no pattern on content in the analysis. Bookmarks are an exception that is none: they quote the document itself.
- **Detect the obvious, defer the ambiguous.** What geometry cannot establish stays text.
- **One authority per concern.** One pass for lines, one for spaces, one for reading order; one clock, one number formatter, one order for a matrix (PDF's).
- **The format is versioned, never patched.** A change to the grammar is a new version, designed in FORMAT first. No backward compatibility: the reader
  takes one version.
- **What removes content proves that it is invisible**: every reference engine paints nothing there.
- **No JavaScript in a document**, ever. Data travels, behaviour stays in the viewer.
- **Hostile input costs bounded memory.** Every member, picture, canvas, depth and page count has a limit, checked before memory is taken. A new limit gets
  its check in `BOUNDS` or `HOSTILE`, seen red first.
- **No language model, key or network call in the engine.** A host brings its own.
- **Names say what a thing promises**, not how it works. Simple, short, without a second way of doing the same thing. Code, comments and docs in English.
- **A public class is a contract.** jexter is a library before it is an application: a rename or a move is said in the changelog.

## Build and test

```bash
node nimbus-jexter.cjs --run=test           # every gate, a few minutes: « ALL GATES GREEN »
node nimbus-jexter.cjs --run=jar "$PWD"     # _artifacts/sugarcube-jexter.jar
node nimbus-jexter.cjs                      # the same, and the packaged applications, in a window
node nimbus-jexter.cjs --run=sweep          # the engine measured over a library of real PDFs (the skill, § 4)
```

A JDK (25 is the floor) and Node are all it takes. CI (`.github/workflows/build.yml`) compiles with every warning an error, resolves every `{@link}`, parses the browser
scripts, checks the links of the documents and runs the gates. Reproduce it before a push to `main`.

- **A change is done when the gates are green.** A new kind of defect gets a page in `test/Fixtures.java` and a check in `test/Gates.java`.
- **Real documents never enter the repository**, nor their names.
- Files starting with `_`, and `target/`, are never committed. `.env` is: it configures the build and holds no secret.
- Write LF. A comment at the head of a file is `/*`, never `/**` (javac warns, and the warning cannot be silenced).

## Gotchas

- **Spaces do not come from the source.** `Cleaner` removes every blank glyph, `Spacer` works the spaces out again.
- **Invisible text is text.** The words over a scan are in render mode 3. Dropping them changes no pixel, so no pixel gate sees it.
- **A group's blend and opacity apply to the group as one**, never to each child.
- **PDFBox is blind to** a page's CMYK blending space, the output intent and a pen that is wider one way. Judge colours and strokes with poppler and MuPDF too, on
  the whole file: an extracted page has lost its catalogue.
- **A font's descent is negative.** Heights go up everywhere but in SVG.
- **A path that paints nothing is not written**: the operators left behind would be stroked by the next one.
- **Fonts in an OCD-EPUB are outlines and subsets.** A real font is compiled when a PDF or an EPUB is written.
- **The applications serve only themselves.** Every route goes through `WebApp`'s guard, and a request's options through `ConvertOptions.fromRequest`.
- **The browser libraries are vendored**, in `ui/shared/web/vendor/`, copied as they are. A module imports `qry-app.js`, never `qry-web.js`. Icons are `<i data-icon="name">`,
  drawn from `shared/web/js/icons.js`; an unknown name shows a dashed square and logs an error.
- **The look is `/shared/sugarcube.css`.** An application's own sheet never restates it.
