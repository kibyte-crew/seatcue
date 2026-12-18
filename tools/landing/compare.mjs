// Side-by-side proof that the landing phone screens match the real app.
// Left: the real screenshot (docs/screenshots) or the e2e mock; right: the landing screen at the same width (540 px = 1.375 x 392.7 dp).
// Usage: node compare.mjs [baseUrl]   ->  shots/compare-{movie,theatres,show,seats,review,alarm,pill-and-themes}.png
import { chromium } from 'playwright';
import { mkdirSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
const base = process.argv[2]?.startsWith('http') ? process.argv[2] : 'http://127.0.0.1:8802/';
const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const shots = path.join(root, 'tools/landing/shots');
mkdirSync(shots, { recursive: true });
const real = n => path.join(root, 'docs/screenshots', n + '.png');
const jobs = [
  ['movie', real('movie'), '.screen--movie'],
  ['theatres', real('theatres'), '.screen--where'],
  ['show', path.join(root, 'android/e2e/mocks/create3-show.png'), '.screen--show'],
  ['seats', real('seats'), '.screen--seats'],
  ['review', real('review'), '.screen--review'],
  ['alarm', path.join(root, 'android/e2e/mocks/alarm.png'), '.screen--alarm'],
];
const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 540, height: 1110 } });
await page.goto(base, { waitUntil: 'load' });
await page.waitForTimeout(800);
const frame = await browser.newPage({ viewport: { width: 1140, height: 1170 } });
async function pair(name, left, rightPng, note) {
  writeFileSync(`/tmp/cmp-${name}.html`, `<body style="margin:0;background:#222;color:#ddd;font:14px sans-serif"><div style="display:flex;gap:20px;padding:20px;align-items:flex-start"><div><div style="padding:0 0 6px">real app / mock</div><img src="file://${left}" style="width:540px;display:block"></div><div><div style="padding:0 0 6px">landing ${note || ''}</div><img src="file://${rightPng}" style="width:540px;display:block"></div></div></body>`);
  await frame.goto(`file:///tmp/cmp-${name}.html`);
  await frame.waitForTimeout(200);
  await frame.screenshot({ path: path.join(shots, `compare-${name}.png`), fullPage: true });
}
for (const [name, left, sel] of jobs) {
  // scroll 0 for a like-for-like crop of the header and first rows; bezel and rounded corners removed
  await page.evaluate(sel => {
    document.querySelectorAll('.cmp-clone').forEach(e => e.remove());
    const el = document.querySelector('.chapter__phone ' + sel);
    const c = el.cloneNode(true);
    c.classList.add('cmp-clone', 'is-live');
    c.style.cssText = 'position:fixed;left:0;top:0;z-index:99999;transform:scale(1.375);transform-origin:0 0;border:0;border-radius:0;margin:0;--body-scroll:0px;--k:1.375';
    document.body.append(c);
  }, sel);
  await page.waitForTimeout(250);
  const out = path.join(shots, `landing-${name}.png`);
  await page.screenshot({ path: out, clip: { x: 0, y: 0, width: 540, height: 1110 } });
  await pair(name, left, out);
}
await page.evaluate(() => document.querySelectorAll('.cmp-clone').forEach(e => e.remove()));
// status pills + theme tiles: the Appearance screen vs the feature-card visuals
await page.setViewportSize({ width: 1200, height: 900 });
await page.goto(base + '#features', { waitUntil: 'load' });
await page.waitForTimeout(600);
await page.addStyleTag({ content: '.pillcycle{height:auto!important}.sp{position:static!important;opacity:1!important;animation:none!important;margin-bottom:10px}' });
await page.evaluate(() => { document.documentElement.classList.add('motion-paused'); document.querySelectorAll('.reveal').forEach(e => e.classList.add('is-in')); });
const el = await page.$('.f-theme .fcard__viz');
await el.scrollIntoViewIfNeeded();
const st = await page.$('.f-status .fcard__viz');
const a = path.join(shots, 'landing-themes.png'), b = path.join(shots, 'landing-pills.png');
await el.screenshot({ path: a }); await st.screenshot({ path: b });
writeFileSync('/tmp/cmp-pt.html', `<body style="margin:0;background:#222;color:#ddd;font:14px sans-serif"><div style="display:flex;gap:20px;padding:20px;align-items:flex-start"><div><div style="padding:0 0 6px">real app: Appearance (MATCH FOUND pill, theme tiles)</div><img src="file://${real('appearance')}" style="width:540px;display:block"></div><div><div style="padding:0 0 6px">landing: feature-card visuals (1x)</div><img src="file://${b}" style="display:block;margin-bottom:20px"><img src="file://${a}" style="display:block"></div></div></body>`);
await frame.setViewportSize({ width: 1240, height: 1170 });
await frame.goto('file:///tmp/cmp-pt.html'); await frame.waitForTimeout(200);
await frame.screenshot({ path: path.join(shots, 'compare-pill-and-themes.png'), fullPage: true });
await browser.close();
console.log('compare images written to tools/landing/shots/compare-*.png');
