// A run and what is painted under it: moved, its halo and its shadow make the same move; removed, they go with it; one
// Ctrl+Z puts all of it back. An echo is never what a click picks. Book: the gates' text_doubled.pdf, as /doubled.ocd.epub.
import { serve, openPrism } from './prism_bench.mjs';
const srv = serve(); await new Promise(d => srv.listen(+(process.env.BENCH_PORT || 8110), d));
const { browser, page, errors } = await openPrism({ dev: true, book: '/doubled.ocd.epub', viewport: { width: 1500, height: 980 } });
await page.evaluate(() => window.prism.setTool('edit'));
await page.waitForTimeout(900);
const read = () => page.evaluate(() => {
  const svg = document.querySelector('.prism-page[data-index="0"] .prism-frame').contentDocument.querySelector('svg[data-ocd="page"]');
  const run = [...svg.querySelectorAll('[data-ocd="run"]')].find(g => g.getAttribute('data-text').trim() === 'Shadowed');
  const at = (g) => { const m = g.getCTM(); return [m.e, m.f]; };
  const echoes = [...svg.querySelectorAll('[data-ocd="echo"]')], own = run && echoes.find(e => e.getAttribute('data-of') === run.id);
  return { echoes: echoes.length, of: echoes.every(e => e.hasAttribute('data-of') && !e.hasAttribute('data-text')), run: run ? at(run) : null,
           apart: run && own ? at(run).map((v, i) => +(v - at(own)[i]).toFixed(3)) : null };
});
const centre = () => page.evaluate(() => {
  const f = document.querySelector('.prism-page[data-index="0"] .prism-frame'), svg = f.contentDocument.querySelector('svg[data-ocd="page"]');
  const b = [...svg.querySelectorAll('[data-ocd="run"]')].find(g => g.getAttribute('data-text').trim() === 'Shadowed').getBoundingClientRect(), o = f.getBoundingClientRect();
  const k = o.width / f.contentWindow.innerWidth;
  return { x: o.x + (b.x + b.width / 2) * k, y: o.y + (b.y + b.height / 2) * k };
});
const out = { start: await read() };
const c = await centre();
await page.mouse.click(c.x, c.y);
await page.waitForTimeout(300);
await page.mouse.move(c.x, c.y); await page.mouse.down(); await page.mouse.move(c.x + 30, c.y + 12, { steps: 6 }); await page.mouse.up();
await page.waitForTimeout(500);
out.moved = await read();
await page.keyboard.press('Control+z'); await page.waitForTimeout(400);
out.undone = await read();
await page.mouse.click(c.x, c.y); await page.waitForTimeout(300);
await page.keyboard.press('Delete'); await page.waitForTimeout(400);
out.removed = await read();
await page.keyboard.press('Control+z'); await page.waitForTimeout(400);
out.back = await read();
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
const bad = [];
if (out.start.echoes !== 3 || !out.start.of) bad.push('the page does not hold its three echoes');
if (!out.moved.run || same(out.moved.run, out.start.run)) bad.push('the run did not move');
if (!same(out.moved.apart, out.start.apart)) bad.push('the shadow did not follow');
if (!same(out.undone, out.start)) bad.push('undo did not put the move back');
if (out.removed.run || out.removed.echoes !== 2) bad.push('removed: the shadow stayed, or the run');
if (!same(out.back, out.start)) bad.push('undo did not put the removal back');
if (errors.length) bad.push(...errors);
console.log(JSON.stringify(out, null, 1));
console.log(bad.length ? 'FAILED\n  ' + bad.join('\n  ') : 'echo: all checks passed');
await browser.close(); srv.close(); process.exit(bad.length ? 1 : 0);
