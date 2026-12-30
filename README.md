<div align="center">

<img src="src/sugarcube/jexter/ui/shared/web/sugarcube-mark.svg" width="84" alt="">

# Sugarcube jexter

**One model for every document.**
Read a PDF, a scan or a photograph. Recover its structure. Write it back as PDF, EPUB, HTML, SVG or Markdown.

[![build](https://github.com/Bloechle/sugarcube-jexter/actions/workflows/build.yml/badge.svg)](https://github.com/Bloechle/sugarcube-jexter/actions/workflows/build.yml)
[![release](https://img.shields.io/github/v/release/Bloechle/sugarcube-jexter?color=33699f)](https://github.com/Bloechle/sugarcube-jexter/releases/latest)
![Java 25+](https://img.shields.io/badge/Java-25%2B-33699f)
[![licence](https://img.shields.io/badge/licence-noncommercial%20or%20commercial-33699f)](#licence)

[Quick start](#quick-start) · [What it does](#what-it-does) · [How it works](#how-it-works) · [Documentation](#documentation) · [Licence](#licence)

<img src="doc/img/jexter.webp" width="100%" alt="One page three times: the PDF, the same text reflowed in an EPUB on a phone, and its Markdown with headings and a table.">

<sub>Real output: a page of the technical overview, its reflowable EPUB and its Markdown.</sub>

</div>

A PDF knows where every letter is painted and nothing of what it means. Most tools choose: keep the page and lose the text, or keep the
text and lose the page. jexter keeps both, in one model. The page stays exact, and headings, paragraphs, lists, tables, figures and
reading order are laid over it without ever moving a pixel.

It is a Java library, a command line and three desktop applications. It has no language model, no account and no network call:
documents stay on your machine.

## Quick start

With Java 25 or newer, take `sugarcube-jexter.jar` from the [latest release](https://github.com/Bloechle/sugarcube-jexter/releases/latest)
and open **Prism**, the document workbench:

```bash
java -jar sugarcube-jexter.jar
```

Or convert from the command line:

```bash
java -cp sugarcube-jexter.jar sugarcube.jexter.Conversion in.pdf out.md
java -cp sugarcube-jexter.jar sugarcube.jexter.Conversion in.pdf out.epub
```

Or from Java:

```java
byte[] pdf = Files.readAllBytes(Path.of("in.pdf"));
Conversion.Output out = Conversion.convert(pdf, "md", Map.of());
```

This page describes `main`; [the changelog](CHANGELOG.md) says what the latest release does not have yet. On Windows, a release also
holds a ZIP that brings its own Java.

<details>
<summary><b>Build it yourself</b></summary>

Java 25 and Node are all it takes. The libraries are in the repository.

```bash
git clone https://github.com/Bloechle/sugarcube-jexter && cd sugarcube-jexter
node nimbus-jexter.cjs --run=jar "$PWD"      # writes _artifacts/sugarcube-jexter.jar
node nimbus-jexter.cjs --run=test            # every check CI runs, a few minutes
```

</details>

## What it does

| | |
|---|---|
| **Exact pages** | Text, vectors, gradients, blend modes, masks, clips, CMYK and output intents, compared with PDFBox pixel by pixel. |
| **Real structure** | Reading order, headings, paragraphs, lists, tables, figures with their captions, formulas. From the document's tags or bookmarks when it has them, otherwise [from geometry alone](doc/ANALYSIS.md). |
| **Books** | A fixed-layout EPUB that is the page, or a reflowable one made for reading, in the look of the original or one of three others. |
| **Accessibility** | Tagged PDF (PDF/UA-1) and EPUB with a text layer, both painting the very same page. |
| **Redaction that is proved** | Finds what can still be read under a black box. Removes it for good, then checks the result before writing it. |
| **Scans** | Reads scans and photographs with the OCR engine you bind, and keeps how sure it was of each word. |
| **Text for machines** | Clean Markdown and semantic HTML, for search, archives and language models. |

### Three applications

<img src="doc/img/prism.webp" width="100%" alt="Prism with a document open: thumbnails on the left, the page in the middle, the tools above.">

- **Prism** reads, searches, reads aloud, reorders and crops pages, fills forms and exports. `Ctrl+Shift+D` shows the tools still in
  development: redaction, editing, comparison, the structure drawn over the page.
- **Jexter** turns any PDF into a clean one: in a window, on the command line, or from a watched folder.
- **PDFInspector** shows a PDF as PDFBox sees it, object by object.

They open in your browser, work offline and answer to your machine only.

## How it works

```
PDF · scan · photo ──▶  OCD, the Open Canonical Document  ──▶ PDF · PDF/UA · EPUB · HTML · SVG · Markdown
                         what is painted │ what it means              ▲
                                         └──▶ .ocd.epub ──────────────┘
```

Every input becomes one model, and every output is a view of it. The model holds two layers: what is **painted**, and what it
**means**. The second only points at the first, so a mistake in the structure can never damage a page.

Saved, the model is an **OCD-EPUB**: a valid EPUB that any reader opens, and the complete model that jexter opens again without
loss. [The format](doc/FORMAT.md) is versioned and specified.

**It is checked, not promised.** At every push, CI compares pixels with PDFBox, reads back every container byte for byte, runs every target
twice, and feeds the engine broken and hostile files that must be refused within fixed limits.

### What it does not do

- It does not guess. A table that only white space suggests stays text, and so does an ambiguous number.
- It does not describe pictures. A missing alternative text is reported, not invented.
- It does not order Hebrew or Arabic lines yet. They keep the order their producer wrote.
- It certifies nothing. Check a PDF/UA or an accessible EPUB with a validator before you claim conformance.

## Documentation

| | |
|---|---|
| **[Using jexter](doc/USAGE.md)** | the command line, the Java API, every option |
| [The format](doc/FORMAT.md) | OCD-EPUB, the specification |
| [The analysis](doc/ANALYSIS.md) | how structure is recovered from geometry |
| [The front-end](doc/FRONTEND.md) | the HTTP contract, Prism and its tools |
| [Inside the code](doc/CODE.md) | the packages and what each promises |
| [The tracer](doc/TRACER.md) | from pixels to curves |
| [Architecture](ARCHITECTURE.html) | the whole engine drawn in one page; open it from a clone |
| [Changelog](CHANGELOG.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) | |

A PDF that jexter gets wrong is the best contribution there is:
[send it](https://github.com/Bloechle/sugarcube-jexter/issues/new/choose).

## Licence

jexter is **dual-licensed**.

- **[PolyForm Noncommercial 1.0.0](LICENSE.md)**: free to use, change and share for any noncommercial purpose: personal study, schools,
  universities, public research, charities, government institutions.
- **[Commercial](COMMERCIAL.md)**: for every other use, a company's internal use included. The first 30 days of evaluation are free.
  Write to **contact [at] sugarcube.ch**, subject *jexter commercial licence*.

The files jexter writes [say that they come from it](doc/USAGE.md#where-a-file-comes-from), unseen on the page and without any data about you.

The source is public, but this is not an open-source licence. Earlier versions were published under the AGPL-3.0 and stay under it.

Copyright © 2026 Sugarcube Information Technology Sàrl. jexter stands on [Apache PDFBox](https://pdfbox.apache.org/), jbig2-imageio, JJ2000,
fflate, Lucide, Literata, Inter, JetBrains Mono and Poppins; their notices are in [NOTICE](NOTICE) and must be kept.
