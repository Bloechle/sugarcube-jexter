// A photograph and its mask are two pictures of the container and ONE image of the page: seen through the mask on the
// page and in the rail, picked and moved as one, never the grey picture alone; redacted, the photograph is painted anew
// and its original leaves the book. Book: the gates' image_masked.pdf, as /masked.ocd.epub.
import { serve, openPrism, drag, ribbon, bookBytes, watchToasts } from './prism_bench.mjs';
const srv = serve(); await new Promise(d => srv.listen(+(process.env.BENCH_PORT || 8110), d));
const { browser, page, errors } = await openPrism({ dev: true, book: '/masked.ocd.epub', viewport: { width: 1500, height: 1300 } });
const toasts = await watchToasts(page);
const MM = 72 / 25.4;
const at = (x, y) => page.evaluate(([x, y]) => {
  const p = window.prism.frameToClient(document.querySelector('.prism-page[data-index="0"] .prism-frame'), x, y); return { x: p.x, y: p.y };
}, [x * MM, y * MM]);
/** The colours a PNG or a data URI shows at points given as shares of its size. */
const colours = (src, points) => page.evaluate(async ([src, points]) => {
  const im = new Image(); im.src = src; await im.decode();
  const c = document.createElement('canvas'); c.width = im.naturalWidth; c.height = im.naturalHeight;
  const g = c.getContext('2d'); g.drawImage(im, 0, 0);
  return points.map(([x, y]) => [...g.getImageData(Math.round(x * c.width), Math.round(y * c.height), 1, 1).data].slice(0, 3));
}, [src, points]);
const near = (a, b, d = 14) => a.every((v, i) => Math.abs(v - b[i]) <= d);
const PAPER = [255, 255, 255], BAND = [0x2E, 0x8B, 0x57];
const POINTS = [[60, 45], [20.6, 21], [20.6, 45]];                                   // the first photograph's middle, its corner, its edge over the band
const seen = ([middle, corner, edge]) => !near(middle, PAPER, 40) && !near(middle, BAND, 40) && near(corner, PAPER) && near(edge, BAND);
const bad = [], out = {};

const o = await at(0, 0), e = await at(210, 297);
const shot = await page.screenshot({ clip: { x: o.x, y: o.y, width: e.x - o.x, height: Math.min(1300, e.y) - o.y } });
const tall = (Math.min(1300, e.y) - o.y) / (e.y - o.y);
out.page = await colours('data:image/png;base64,' + shot.toString('base64'), POINTS.map(([x, y]) => [x / 210, y / 297 / tall]));
if (!seen(out.page)) bad.push('the page does not show the photograph through its mask');
await page.waitForFunction(() => document.querySelector('#page-list .pg-thumb img')?.src, null, { timeout: 15000 });
out.rail = await colours(await page.evaluate(() => document.querySelector('#page-list .pg-thumb img').src), POINTS.map(([x, y]) => [x / 210, y / 297]));
if (!seen(out.rail)) bad.push('the thumbnail does not show the photograph through its mask');

// picked and moved as one
const state = () => page.evaluate(() => {
  const d = document.querySelector('.prism-page[data-index="0"] .prism-frame').contentDocument, im = d.querySelector('svg image:not(mask *)');
  return { images: d.querySelectorAll('svg image:not(mask *)').length, masks: d.querySelectorAll('mask image').length, id: im.id, mask: im.getAttribute('mask'), x: +im.getBoundingClientRect().x.toFixed(1) };
});
await page.evaluate(() => window.prism.setTool('edit')); await page.waitForTimeout(900);
out.start = await state();
const c = await at(60, 30);
await page.mouse.click(c.x, c.y); await page.waitForTimeout(300);
await drag(page, c, { x: c.x + 40, y: c.y + 10 }); await page.waitForTimeout(500);
out.moved = await state();
if (out.start.images !== 8 || out.start.masks !== 4) bad.push('the page holds ' + out.start.images + ' images and ' + out.start.masks + ' masks, expected 8 and 4');
if (out.moved.x === out.start.x) bad.push('the photograph did not move');
if (out.moved.mask !== out.start.mask || out.moved.masks !== 4) bad.push('moved, it lost its mask');
await page.keyboard.press('Control+z'); await page.waitForTimeout(500);
if ((await state()).x !== out.start.x) bad.push('undo did not put it back');

// redacted: the third photograph, which nothing else shows
const members = () => page.evaluate(() => { const f = window.prism.state.files; return { pictures: Object.keys(f).filter(k => /\/images\/img/.test(k)).sort(), opf: new TextDecoder().decode(f[window.prism.state.opfPath]) }; });
const third = () => page.evaluate(() => { const im = document.querySelector('.prism-page[data-index="0"] .prism-frame').contentDocument.querySelectorAll('svg image:not(mask *)')[2]; return { href: im.getAttribute('xlink:href').split('/').pop(), mask: im.getAttribute('mask') }; });
const was = await third(), had = await members();
await page.evaluate(() => window.prism.setTool('redact')); await page.waitForTimeout(800);
await drag(page, await at(50, 95), await at(75, 110)); await page.waitForTimeout(400);
await ribbon(page, 'redact', 'Apply');
await page.waitForFunction((n) => !window.prism.state.files[n], had.pictures.find(p => p.endsWith('/' + was.href)), { timeout: 40000 }).catch(() => bad.push('the whole photograph is still in the book'));
await page.waitForTimeout(1500);
const now = await third(), has = await members();
out.redacted = { was, now, toast: (await toasts()).at(-1)?.text };
if (now.href === was.href || now.mask) bad.push('the page still shows the photograph as it was');
if (has.opf.includes('/' + was.href + '"') || !has.opf.includes('/' + now.href + '"')) bad.push('the manifest does not say what the book holds');
if (!has.pictures.some(p => p.endsWith('/' + now.href))) bad.push('the page names a picture the book does not hold');
if ((await bookBytes(page)).includes('images/' + was.href)) bad.push('the book written still holds it');
if (errors.length) bad.push(...errors);
console.log(JSON.stringify(out, null, 1));
console.log(bad.length ? 'FAILED\n  ' + bad.join('\n  ') : 'mask: all checks passed');
await browser.close(); srv.close(); process.exit(bad.length ? 1 : 0);
