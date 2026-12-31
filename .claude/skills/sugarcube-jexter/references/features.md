# Fixture corpus — catalog

`test/Fixtures.java` (in the repo) writes the corpus the functional gate runs on, with PDFBox and
nothing else: one PDF per feature, each isolating ONE trait, plus `rich` and `tagged`. Every page
carries the marker `MATRIX::<id>`. The declared truth is the method that draws the fixture — read it
(there is no manifest any more; it went with the Python generators on 2026-10-19). For an arbitrary
PDF, derive the truth from PDFBox instead (`verify_pipeline.py --gt-from-pdf`).

Fonts: Liberation Sans, from inside the PDFBox jar (Type0/CIDFontType2 subset, and once as a simple
TrueType with WinAnsi); Base-14 where the trait IS the Base-14 font; and for the scripts Liberation
lacks (CJK, Arabic) a box font compiled by the engine's own `GlyfOtf` — those features test encoding
and Unicode mapping, not glyph drawing.

| id | trait |
|---|---|
| `text_base14` | Helvetica, Helvetica-Bold, Times-Roman, Times-Italic, Courier — not embedded |
| `text_embedded_ttf` | Liberation Sans as Type0/CIDFontType2 subset and as simple TrueType (WinAnsi) |
| `text_cjk_cid` | CJK codepoints in a Type0/CIDFontType2 font (engine-compiled boxes) |
| `text_unicode` | Latin accents, Greek, Cyrillic, symbols — ToUnicode round-trip |
| `text_rtl` | Hebrew (Liberation) and Arabic codepoints (boxes), logical order, no shaping |
| `text_rotated` | text matrices at 0 / 45 / 90 / 180 / 270° |
| `text_render_modes` | Tr 0, 1, 2 and 3 (invisible, the OCR-layer case) |
| `text_clip_image` | Tr 7: glyph outlines as the clip, a JPEG painted through them |
| `text_tiny_leading` | 4.5 pt text, 4 pt leading: overlapping baselines, 40 lines |
| `text_ligature` | one glyph whose ToUnicode is `ff` (pdfTeX's ligatures), after the single `f` — the cmap keeps `f` |
| `vector_shapes` | filled+stroked rect, circle, ellipse, a stroked Bézier; « m S S » first (a stroke of no path) |
| `vector_chart` | a plot as TikZ draws it: a frame, a dashed guide down and one across, a polyline curve, a legend box with words over the guides — boxes the rules close, and no table (TABLES) |
| `vector_clipping` | stripes clipped to a circle (`W n`) |
| `vector_idle_clips` | twelve tiles each clipped to its own square and a line in a wide frame (nothing cut), one real clip stated twice (CLIPS: the model keeps the tiles', the EPUB's page only the real one) |
| `vector_transforms` | rotate+scale and skew through `cm` |
| `vector_gradient` | axial (Type 2) and radial (Type 3) shadings under a clip; a radial with a start radius whose start does not extend (`fr`, `data-extend`); a triangle filled with a mesh shading PATTERN (type 4), cropped from the reference raster, never a grey slab |
| `vector_dash_caps` | four dash patterns, three caps, three joins |
| `vector_svg_like` | what a producer makes of an SVG: Y-down frame, rect, circle, polygon, curve |
| `vector_soft_mask` | a luminosity SMask over a fill, a stroke, text and an image, under text painted after; masked groups with a CMYK white `/BC` and an `/Alpha` mask; a masked fill on a `/Rotate 90` page |
| `color_rgb` / `color_cmyk` | DeviceRGB / DeviceCMYK swatches |
| `color_spot` | a real `/Separation` (PANTONE-1655-C) with a Type 2 tint transform to CMYK, tints 1 and .5 |
| `color_alpha` | ExtGState `/ca 0.5`, two overlapping discs |
| `image_jpeg_rgb` | DCTDecode, DeviceRGB |
| `image_png_alpha` | Flate RGB + `/SMask` over a coloured background |
| `image_cmyk_jpeg` | DCTDecode, DeviceCMYK — the flavour most tools mishandle |
| `image_1bit` | 1 bpc DeviceGray checkerboard |
| `vector_lone_cell` | a gradient a browser puts in a tiling pattern of one cell, in a form, under a soft mask (CELL) |
| `tagged_doubled` | one line drawn twice on one spot under two tags (DOUBLED, TAGS) |
| `text_past_edge` | two lines whose last words lie wholly past the edge of the media box (WORDS) |
| `image_large` | pictures large enough to be decoded ahead of their page: a scan of one bit, CMYK with a profile (LARGE) |
| `image_stencil` | `/ImageMask` in five inks and shapes: half seen, `/Decode` reversed, cut short, drawn again on a second page (STENCIL, TONES) |
| `page_fractional` | a page of 311.81 × 425.2 pt, finely ruled; a grey JPEG reduced; a Multiply said by a form inside a masked one (TONES) |
| `font_numbered_names` | a font with no `/ToUnicode` whose glyphs are named by their codes, `C65` (WORDS) |
| `image_pictures` | a 1500 × 1000 lossless photograph shown 60 mm wide, a transparent picture, a 1-bit one (CALLER: `imageMaxDpi`, `imageQuality` — the photograph resized and JPEG, the other two lossless, the OCD-EPUB untouched) |
| `page_mixed_sizes` | A4, Letter, A5 landscape: three MediaBoxes |
| `page_rotate` | `/Rotate 90` |
| `page_mediabox_cropbox` | CropBox inset 15 mm from the MediaBox |
| `doc_outline_links` | two pages, outline, an external URI link; the second bookmark and the internal link are NAMED destinations (`/Names /Dests` and the catalog `/Dests`, as hyperref and InDesign write them) |
| `doc_metadata` | Info dictionary: title, author, subject, keywords; its creator, producer and creation date (TRAITS) |
| `doc_secret` | a name to redact, and bookmarks that quote it (REDACT) |
| `doc_covered` | text hidden by a thick pen and by four kinds of annotation, and six lines plain to see beside them (REDACT) |
| `text_outlined` | letters drawn as shapes: a page that shows words and holds none (FIXED) |
| `doc_traits` | facts whose loss shows nowhere else: a required field of twelve characters whose widget names no page, an output intent, a highlight's colour, a dash's phase, a gradient that ends, a numbered list (TRAITS) |
| `doc_addresses` | an e-mail and web addresses written in the text, one already linked by the source (CALLER: `detectLinks`, the metadata options) |
| `doc_ruled_table` | a table ruled as pdfTeX does (each rule a filled box): its words stay text, and it reads as a TABLE (TABLES) |
| `doc_table_grid` | a ruled grid with merged cells (« Sales » over two years, « Region » over two rows), two header rows in bold (TABLES) |
| `doc_table_rules` | three rules, no vertical (booktabs): the header above the middle rule, columns in the white, the caption's descenders across the top rule, « Folders » set in two pieces a loose letter pair apart (TABLES) |
| `doc_table_bands` | rows on alternating shaded bands, no rule, no header (TABLES) |
| `doc_table_prose` | two columns of prose between three rules: never a table (TABLES) |
| `doc_running_heads` | five pages under one running head and a folio: furniture stays out of every logical tree |
| `text_tex_bold` | fonts named as TeX names them (`CMR10`, `CMBX10`, `SFBX1095`, `SFSX1440`, `CMMI10`), no `/FontWeight`: run-in bold labels, a math italic |
| `text_inline_marks` | an oblique and a bold word in a line, an index and an exponent by text rise, a URI link over a few words; a paragraph wholly italic |
| `doc_lists` | bullets indented with a gap, a numbered list with a hanging second line, a picture after the last bullet, a paragraph that opens on a number flush |
| `doc_captions` | a caption under a picture on two lines, the text further down, a caption over a second picture |
| `doc_front_matter` | a title page and preface under no bookmark; a title the spacer cuts (« sec ond »); a bookmark at the foot of the page before its title (hyperref) |
| `doc_ruled_table` | a table ruled across and down, each rule a thin filled box as pdfTeX paints it |
| `doc_look_book` | a novel's page: Times justified by word spacing, paragraphs opened by an indent with no space, headings centred in a mid blue at 16 pt over 11 pt; a small picture mid-column, one across it — the reflow's measured identity and figure sizes |
| `doc_indented` | an article as LaTeX sets one: title, author and date centred, a bold « Abstract » over a flush paragraph (a heading: a lone label), two justified columns of paragraphs parted by a first-line indent alone — one ending full, one holding a centred line, a bulleted item with a hanging line, one carried over the page break to a short line — each paragraph one block (REFLOW), the centred lines and the first paragraph set flush in the reflow |
| `doc_index` | a back-of-book index in two columns: entries one a line, sub-entries set in, groups parted by a blank, one entry wrapped under a hang — the reflow keeps the lines, the wrapped entry whole; no other fixture's running text is set line by line (REFLOW) |
| `doc_reading` | a small handbook, for what lies between the paragraphs: a printed contents list (leaders, one entry without, links), a folio at the foot of a chapter's first page, a bold line, an italic paragraph, a program in Courier, a plot with a tick and an axis' name beside it, a drop cap (REFLOW) |
| `text_accents` | accents as glyphs of their own over the next letter, one from another font (REFLOW) |
| `text_mute` | a font with no `/ToUnicode` and glyphs named by their order: a paragraph, and the bullets of a list (REFLOW) |
| `doc_table_groups` | a LaTeX table ruled round its header, body and total only: the body's rows told by their lines (TABLES) |
| `tagged_paragraph_table` | `tagged_table` with its Table inside a P, as a publisher tags it (REFLOW) |
| `rich` | the tracks beside the ink: a text field with a value, a checkbox on, a highlight, a note, two OCG layers (one off), two links, a two-level outline |
| `tagged` | StructTreeRoot, ParentTree, MarkInfo; a title typed `Titre` and made H1 by the RoleMap · P · H2 · ONE P holding TWO MCIDs · L > LI > (Lbl, LBody) · a P in a form XObject with its own `/StructParents`, reached by an MCR with `/Stm` (its MCID 0 is not the page's) |
| `tagged_toc` | a tagged TOC whose TOCIs hold their own MCIDs (no child element), then its two chapters |

Checked independently of PDFBox on 2026-10-19 (poppler `pdftotext`, `pdffonts`, `pdfimages`, qpdf): the
CJK and Arabic codepoints extract, the fonts embed as listed, the CMYK JPEG reads `cmyk 4 8 jpeg`,
the PNG carries its smask, and each structural token sits in its fixture and nowhere else.

What PDFBox-written fixtures cannot give: the quirks of OTHER producers (reportlab's CJK subset,
InDesign's content streams). That is the wild corpus' job (`scripts/fetch_wild_corpus.sh`), not CI's.
