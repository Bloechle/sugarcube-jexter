# What the loops over real documents taught

The procedure is in SKILL.md, § 4. This is what eight loops (December 2026 and January 2027, public and local libraries, up to 1000 documents each) fixed, taught and left. Documents are never named.

## Lessons

- **Doubt the measure first.** Two families of « added » and « lost » letters were the sweep's own: PDFBox places letters from the crop box, and gives no width to letters written upwards. PDFBox
  reads no JPEG 2000 there, so « model » and « shared » are high together and « blind » alone speaks.
- **A better measure can look like a worse engine.** « model » once read pages after an EPUB had reduced their pictures, which flattered them: some 0.3 % « worse » was that error ending, proved on nine
  documents. A tenth « lost » 2.3 % of its letters: the reference counted those of the next page, up to two sizes past the edge. One letter was lost, not 933.
- **No measure, no defect**: seven loops said that all was well of the page a browser shows and of where words are cut. Nothing looked. The first look found
  six defects in an evening.
- **Before and after are measured by the SAME script**: a branch with the old engine and the new script, or a change of the measure passes for the engine's.
- **An explanation that finds nothing must say so**: one that compared attributes alone hid a drift of style sheets for two hours.
- **A reader that disagrees may be the one in error**: a face that names its letters falsely reads as rubbish in PDFBox, whose « letters » we then « lose ».
- **A fresh reader breaks what its author thought of**: one that had not written the code broke six of nine corrections in seven minutes, every gate green (« A B C D » read
  « ABCD », a palette taken for a text, 7 MB out of 2 KB). Have it done before a merge, and make each proof a fixture.
- **Green on its fixture is not fixed on the document.** The first rule against doubled text ran before the fonts were one, and did nothing where it was needed. Measure again on the document it was made
  for.
- **A guess is measured before it is written.** Slow four-ink pictures were blamed on one loop of PDFBox; on the first document they came from its colour profile. On documents without a profile the
  same change won three quarters of the time: measure on two kinds before dropping an idea.
- **PIXELS counts a pixel wrong from 64 levels.** A stencil half as dark was 63 levels off: gate TONES reads the tone of blocks.
- **A figure that disagrees with itself is a bug.** A PDF of 17 MB, of 54 after an EPUB was asked, meant that the model had kept reduced pictures.
- **Ask of each step what became of its result.** Scans were reduced, came out heavier and were thrown away, the work lost.
- **A size is explained by its members** before any code: `--container --explain=<id>`.
- **State everything a parallel piece may open.** Figures that declared two million pixels and opened thirty exhausted the memory of the document after them.
- **A rasterizer rounds a clip and a picture differently.** Removing a clip that lies on its picture's edge paints one row of pixels more.

- **A tagged PDF is a judge that costs nothing**, if the engine cannot see the tags. It is no infallible one: some tag every line as a heading, others none. Compare two engines with it, over hundreds of
  documents, and look at the medians: a few absurd tag trees own the mean.
- **Split and joined pull against each other.** A rule that cuts is judged by both, document by document, or it only moves the fault.
- **Write the fixture of what must NOT happen too.** The page of bold that heads nothing found a defect that a thousand documents had not shown.

## What they changed, by effect

| | Before | After |
|---|---|---|
| « blind » pixels, mean over the tune lot | 0.82 % | 0.06 % |
| documents over the time limit, of 1000 | 21 | 6 |
| mean time of a document | 4.9 s | 3.1 s |
| a container, against its PDF, mean | 145 % | 131 % |
| 48 photographs seen through masks | 95 MB | 3.7 MB |
| a scanned book of 277 pages, written as PDF | 162 MB | 36 MB |
| words cut or glued, mean: 1000 of the base | 1.72 % | 1.26 % |
| words cut, two newspapers of the base | 85 %, 71 % | 0.1 %, 1.3 % |
| a brochure never seen before, words read in its Markdown | 176 | 6518 |
| tagged paragraphs we run into the one before, median of the held-out lot | 9.6 % | 4.7 % |
| tagged headings missed, median: tune lot, held-out lot | 20 %, 10 % | 4.3 %, 0 % |
| bookmarks that are no heading of ours, median of the tune lot | 14.3 % | 3.4 % |
| documents whose paragraphs and headings got better, or worse, of 1005 | | 175, 38 |
| words and their order, 1000 documents never seen: better, or worse | | 39, 5 |

## Left

- Headings in bold in the cells of a layout table, over their own text: read as headings, which is what they look like, but the figure `hfalse` counts them.
- Two leaflets of a wave of 1000 read some lines in another order than before (`mixed` 0 → 3 %, 3 → 8 %): a marker put back before its text, or a line `XYCut` set apart put back in its
  paragraph. Not explained.
- Two lines alone, narrower than their column, are cut: nothing says whether they are one paragraph or two.

- A face with false widths (one for all its letters, each then set back): its words run together, in PDFBox and poppler too. Tried: the line's usual seam as
  zero, then the letters' ink. Each was green on a fixture and cut the document it was made for letter by letter (94 %, 97 % of its words). Left alone.
- Arabic in visual order; labels of a diagram read as headings; two tables one above the other read as one, or one in halves.
- A glow under white discs in a soft mask: poppler shows the discs, the model hides them, PDFBox shows nothing.
- JPEG 2000 scans of 50 colour pages at 600 dpi, near the time limit. Two books of drawings whose containers are too large to read back in 2 GB.
- A capitals-only font whose « a » and « A » are one glyph reads one case for both.
- In the reflowable book, a photograph under a mask is still a PNG with alpha: an `<img>` is one file.
- On designed annual reports: about 2 % of pixels on two pages; two titles of a contents page side by side read as one; a box read in the middle of a column's sentence.
