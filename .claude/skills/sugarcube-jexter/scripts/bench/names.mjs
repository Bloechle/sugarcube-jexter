// names.mjs — a name redacted leaves the container's metadata too, the package's with it (book: the gates' doc_secret.pdf, converted as secret.ocd.epub)
import { serve, openPrism, ribbon, watchToasts } from './prism_bench.mjs';
const srv = serve(); await new Promise(d => srv.listen(8110, d));
const { browser, page, errors } = await openPrism({ book: '/secret.ocd.epub', dev: true });
const names = () => page.evaluate(() => { const f = window.prism.state.files, d = new TextDecoder(); return Object.keys(f).filter(k => /\.(xhtml|json|opf|ncx)$/.test(k) && /John|Doe/.test(d.decode(f[k]))); });
const opf = () => page.evaluate(() => { const f = window.prism.state.files; return new TextDecoder().decode(f['OEBPS/content.opf']); });
const before = await names(), items = (s) => (s.match(/<item /g) || []).length, was = items(await opf());
const toasts = await watchToasts(page);
await page.evaluate(() => window.prism.setTool('redact')); await page.waitForTimeout(900);
await page.fill('#ribbon [data-ribbon="redact"] input[placeholder^="regex"]', 'John Doe');
await ribbon(page, 'redact', 'Find'); await page.waitForTimeout(4000);
await ribbon(page, 'redact', 'Apply'); await page.waitForTimeout(7000);
const after = await names(), pkg = await opf(), doc = await page.evaluate(() => JSON.parse(new TextDecoder().decode(window.prism.state.files['OEBPS/ocd/meta.json'])));
console.log(JSON.stringify({ before, after, items: [was, items(pkg)], pages: (pkg.match(/<itemref /g) || []).length, metadata: (pkg.match(/<metadata/g) || []).length, title: doc.title ?? '', subject: doc.subject, stray: await page.evaluate(() => Object.keys(window.prism.state.files).filter(k => k.endsWith('.metadata'))), toasts, errors }, null, 1));
await browser.close(); srv.close(); process.exit(0);
