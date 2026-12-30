# Client traps: Prism, the Inspector, Jexter

`references/ui-seam.md` is the architecture and the hard rules; `scripts/bench/README.md` the scenarios.
**Run the bench after ANY client change** — every client defect this project found was invisible to the
Java gates. The traps that cost the most:

- **A book's script never runs as Prism.** Members are served from Prism's own origin into frames the tools
  reach into, so a `<script>` in a page ran on open and a `javascript:` link on click, both able to call the
  app's `/api`. The worker serves every member with `script-src 'none'` (`prism-sw.js` `BOOK_CSP`): the tools
  drive frames from the parent, which the frame's policy does not touch, and the engine drops a link that is
  not http/https/mailto besides. Never `sandbox` the page frames instead: the tools need their documents
  scriptable from outside. Bench `bookscript.mjs`.
- **A frame is its own document**: a global the chassis gets from qry (`$`, `$.clamp`) is not there in the
  Inspector's stage frame, which imports qry itself — a find-and-replace of `clamp(` into `$.clamp(` once killed
  the Inspector's viewer and wrote `font:… $.clamp(…)` into Augment's CSS, inside containers. Read a replace's
  hits in strings and frames before committing it.
- **A view mode keys its look on the frame's `<html>`**, never on the page `<svg>`: `persist` writes the svg, and
  a pick mode's class on it rode into the member (`class="pg-crop-pick"`).
- **Draw in DOM order, read in `data-order`.** A page is stored in PAINT order; anything that paints,
  hit-tests or measures takes the DOM as it stands, anything that READS (search, read-aloud, Flow,
  extraction) re-sorts first through `ocd.js` `inReadingOrder`. Backwards is silent: only the words
  come out wrong, on exactly the pages where the order was worth stating.
- **The chrome contract**: anything a tool injects into a page carries `data-ui` and is stripped by
  `OcdPage.xhtml()`; a frame stylesheet goes through `book.frameCss`. A view mode never sets an
  ATTRIBUTE on a content node (it rides into the member) and is re-applied to a reloaded frame.
- **A tool that only LOOKS writes nothing**; anything that writes is a verb the reader presses
  (Redact's verdict vs its item list, which every export passes to `--redact`).
- **The client and the engine are two authors of one grammar**, and nothing makes them agree. After any
  grammar change, list every `data-*` the client uses that the writers never state:

  ```bash
  grep -ohE 'data-[a-z][a-z0-9-]*' src/sugarcube/jexter/ocd/io/*.java | sort -u > /tmp/eng
  grep -ohE 'data-[a-z][a-z0-9-]*' $(find src/sugarcube/jexter/ui -name '*.js' -not -path '*vendor*') | sort -u | comm -23 - /tmp/eng
  ```
  Chrome names (`data-ui`, `data-icon`…) are expected; a grammar name there is a bug (once: the
  blanks, the paragraph kinds and every font metric).
- **A regex parser owes you what the DOM would do**: decode entities in ONE pass, anchor attribute names
  (`d` matched inside `id=`).
- **Fix the CLASS, not the instance.** When a symptom is reported, enumerate its siblings — every view
  mode, every node kind, every nesting level, every tool — and check them all. A bug reported three
  times in different clothes is a class treated as an instance.
- **A hardcoded list of tool ids** is this codebase's recurring defect, and it comes in pairs (CSS and
  JS): a condition is a STATE (`body.has-drawer`), never a name.
- A `const` read by module-init code is declared ABOVE it (TDZ; `node --check` passes it, CI's TDZ step
  and a page load do not). Never a backtick inside a CSS template literal.
- Centred content that can outgrow its box is `safe center`. A rule that re-shows an element restores
  what it was (`display:flex`, not `block`).
- Inside a CSS-scaled frame, pointer coordinates are UNSCALED and `getBoundingClientRect` ignores a
  turned frame: map with `prism.frameToClient`. `getScreenCTM` stops at the SVG viewport.
- Focus given in a pointerdown capture is taken back by the default action: `preventDefault()` and
  focus on the next task; focus the iframe itself.
- `pointer-events: bounding-box` on BOTH runs and paragraphs: glyph outlines are the only painted
  geometry, and the gaps lose the pointer. Verify by sweeping points, not one hover.
- A `$('#id')` with no element warns on every boot — diff the modules' ids against `index.html`.
  `installLogCapture` wraps `console.*`: read the message, not the reported line.
- **Verify a style with computed styles**, not screenshots alone; check the EMPTY state of any surface
  whose controls act on a document (the footer hides without a book).
- An unfinished tool is `experimental: true` — hidden outside dev mode (Ctrl/Cmd+Shift+D), never
  removed; shipping it is deleting one word.

**A green bench can have measured nothing.** Say which engine build is behind `/api/convert`
(`JEXTER_CP_FULL`, or `JEXTER_CP` + `PDFBOX_JAR`); drive with `page.mouse` and `page.keyboard`, never a
synthetic `dispatchEvent` (it bypasses hit-testing and focus); a handle on the frame's edge is one pixel
outside it; a scenario that selects nothing must FAIL, not print `null`. Three scenarios once read a
dead attribute and asserted nothing for weeks.

**File System Access in the sandbox**: `jexter_hotfolder.mjs` stubs `showDirectoryPicker` with OPFS
directories — real handles, cloneable into IndexedDB.

