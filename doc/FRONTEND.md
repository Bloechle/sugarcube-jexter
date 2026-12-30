# Front-end: the HTTP contract, Prism and its tools

Prism, the document workbench, is a web page talking to a small Java server. Both ends speak one contract, which any other
host of the engine can serve as is: `sugarcube.jexter.Conversion` stands behind it, so a target or an option added there is
available everywhere at once.

```
browser   Prism ── engine.js ── backend.js ──HTTP──▶ Prism's local server ──▶ Conversion
program   any HTTP client ───────────────────HTTP──▶ a service of yours ────▶ Conversion
```

**Contents** · [The contract](#the-contract) · [Local routes and their guard](#local-routes-and-their-guard)
· [The transport seam](#the-transport-seam) · [Files](#files) · [Three layers](#three-layers)
· [Reading and drawing](#reading-and-drawing) · [Writing a tool](#writing-a-tool) · [Writing text](#writing-text)
· [Checking the client](#checking-the-client)

## The contract

| Method | Route | Answer |
|---|---|---|
| `POST` | `/api/convert?to=<target>&<option>=<value>…` | the converted file, with its media type and name |
| `GET` | `/api/targets` | `{ "targets": ["svg", "pdf", "epub", …] }` |
| `GET` | `/api/options` | `{ "options": [{ key, label, help, type, group, local, def }, …] }` |
| `GET` | `/api/health` | `ok` |

- **The body is the document.** There is no URL to fetch and no path to read.
- **The input is recognised from its bytes**, never from a name or a declared type. A PDF or an image is imported, a ZIP that
  opens with `mimetype` is an OCD-EPUB, any other ZIP is a set of page images ([FORMAT, § A6](FORMAT.md#a6-reading-contract)).
- **One verb is enough.** `to=ocd` on a PDF opens it, the same with options reconverts it, and any other target exports.
- **Every query key but `to` is an option.** The list is `ConvertOptions`, described in [USAGE](USAGE.md#options) and served by
  `/api/options`, from which Prism builds its settings. An option marked `local` names a file on the engine's machine, and a
  request that sets one is refused.
- **Nothing is kept.** The client holds the document and sends what each call needs.

A refused request answers 400 with `{"error": …}`, a failure 500. How a service signs its users in, queues long jobs or
stores files is its own business.

## Local routes and their guard

The desktop apps add a few routes: `/api/font` (the glyphs of a font file, as the container stores them), `/api/log`,
`/api/progress` and `/api/alive` (event streams: the console, a conversion's progress, a heartbeat that lets the process exit
with its window) and `/api/app`.

Binding to 127.0.0.1 keeps other machines out, but not other web pages: any site can post to a local port. Every route
therefore goes through one guard, `WebApp.guarded`. A request is served only when:

- its `Host` is `127.0.0.1` or `localhost` with the right port;
- its `Origin`, when sent, is the app itself, and `Sec-Fetch-Site`, when sent, is `same-origin` or `none`;
- its method is GET, HEAD or POST, and its body is under 512 MB.

Anything else answers 403, 405 or 413.

## The transport seam

`backend.js` is the only file that knows a route:

```js
convert(source, to = 'ocd', options = {}, onStep)   // → { blob, bytes, filename, mediaType }
stages(source) · options() · health() · font(bytes, chars, id)
logStreamUrl · progressUrl · aliveUrl
```

Opening, reconverting and exporting are all `convert`. Upload and download progress are reported in the same
`{ stage, done, total, detail }` shape as the engine's own.

## Files

| In `ui/prism/web/` | |
|---|---|
| `prism.js`, with `events.js`, `tools.js`, `search.js` | the chassis: layout, reader, menus, console; the event bus; the tool registry and its ribbon; search |
| `engine.js`, `backend.js` | the engine seam and the transport seam |
| `analysis.js`, `trace.js` | overlays of the structure and the reading order, the page's tree; point at anything to see what it is |
| `editor.js`, `augment.js`, `pages.js`, `forms.js` | edit the page; add media beside it; order, crop and turn pages; fill forms |
| `redact.js`, `compare.js`, `ocr.js` | audit and redact; compare two documents; see what an OCR engine read |
| `tts.js`, `gizmo.js`, `prism-sw.js` | read aloud; the handles shared by the tools; the service worker that serves the open book |

| In `ui/shared/web/js/`, for the three apps | |
|---|---|
| `ocd.js` | the page grammar: read, adopt, write a page |
| `book.js` | the open document: the one authority over its members |
| `shot.js`, `icons.js` | one small picture per page; the icon set |

Third-party files are vendored in `ui/shared/web/vendor/` with their licences. Nothing is fetched: the apps work offline.

## Three layers

The displayed page is the truth, and the file is how it travels.

1. **The grammar, `ocd.js`**, reads and writes pages exactly as [FORMAT](FORMAT.md) states. A page is rebuilt around its
   serialised `<svg>`, never patched as text. It has no DOCTYPE, which the engine refuses. Numbers have four decimals,
   as the engine's.
2. **The document, `book.js`.** Tools never touch a member directly.

   | Concern | Verbs |
   |---|---|
   | lifecycle | `open` · `bytes` |
   | reading | `get` · `json` · `isOpen` · `member` · `pagePath` · `fonts` |
   | writing | `put` (the one hub, which notifies `onChange`) · `declare` (the manifest) |
   | resources | `addImage` · `addMedia` · `addFont` · `freeAlias` |
   | shown pages | `page` · `eachFrame` · `frameDoc` · `frameCss` · `onFrame` · `refreshPage` |
   | saving | `persist` · `flush` |

3. **The tools**, one script each. Remove the script and the tab is gone.

**The client and the engine are two authors of one format, and nothing in the browser makes them agree.** A misspelt
attribute returns nothing and complains to nobody. After a change to the grammar, compare the names `SvgOcdWriter` writes
with those the client reads.

## Reading and drawing

A page is stored in paint order, because rendering comes first. Whatever paints, measures or hits the page walks the DOM
as it stands. Whatever *reads* it (search, reading aloud, any text a tool quotes) sorts by `data-order` first, through
`inReadingOrder` in `ocd.js`. Getting this wrong is silent: the page looks perfect and the words come out in the wrong
order. The attribute is present only where the two orders differ, so most pages need no sorting.

A page's geometry lives on its root: the crop is the `viewBox`, the rotation is `data-rotate`, the frame is
`data-mediabox`. Something placed on the page takes its flip from the frame, never from the `viewBox`.

## Writing a tool

```js
P.registerTool({ id, label, icon, onEnter, onLeave });      // experimental: true hides its tab outside developer mode
P.ribbon(id, groups, help);                                 // its commands and controls, declared
P.on('page', handler);                                      // 'tool' · 'book' · 'close' · 'page' · 'frame'
P.hooks.ttsNodes = …;                                       // a service offered to the chassis
```

- **The ribbon is declared.** An item is a command (`icon`, `label`, `on`, `active`, `disabled`) or a control (`field`,
  `value`, `on`). Values come from the tool's own state, never from the DOM, because the row is rebuilt at each declaration.
  Focus and caret survive.
- **What a tool draws carries `data-ui`** and is removed before saving. Only elements are removed: an attribute set on a
  content node would be saved, so a view mode never sets one. It adds a stylesheet through `book.frameCss`.
- **What a tool does unasked writes nothing.** Redact audits the document on entry and shows its verdict. Only *Repair*,
  which the reader presses, creates zones, because zones are applied at every export.
- **Without a document, every command is disabled.**
- `frame` is replayed for each mounted page when the tool changes, on the way out as well: dress a page only while your
  tool is active. Shortcuts go through `P.keyFor(id, event)`.
- The chassis lends `P.setPageBox` (a page changed shape), `P.frameToClient` (from a point in a page to the window),
  `shots.url` (a picture of a page) and `createGizmo` (move, scale, rotate handles). None of these should be redone.

## Writing text

`OcdPage.text()` writes a run. Three things must be stated, and each is silent when missing:

1. `data-size`, or the text is read back with a size of zero;
2. every character, either drawn by a `<use>` or listed in `data-blanks`, or the end of the run is cut;
3. glyphs of the shared library, `fonts.svg#f0-36`, never of a copy local to the page.

The fonts in a container are subsets: they hold the glyphs its pages use. Text written with a missing glyph is in the
document but shows nothing, so Edit names the characters that will not paint. *Font…* sends a font file to `/api/font` and
merges the answer with `book.addFont`. The alias of a font (`f0`, `f1`) is given again at each write, so a font is always
identified by `data-font`.

## Checking the client

CI parses every script as a module and looks for constants read before they are defined, tabs without a panel and broken
links. That is syntax only. What the client got wrong in the past needed a real browser to be seen, so a change is tried in
one, against a running engine: open a PDF, reconvert it, export every target, open each tool. The scenarios are in
[`scripts/bench/`](../.claude/skills/sugarcube-jexter/scripts/bench/README.md) of the development skill.
