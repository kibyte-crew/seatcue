// Seat-field background (docs/assets/js/bg.js) regression checks. Usage: node check-bg.mjs [baseUrl]   (default http://127.0.0.1:8871/)
// Needs a real GPU path: Chromium runs with --use-angle=metal --ignore-gpu-blocklist. Prints PASS/FAIL lines, exits 1 on any FAIL.
//  (a) top of index (hero in view): html has no .sf-on and the seat canvas is transparent
//  (b) scrolled to #features: .sf-on, canvas opaque and painted, blobs and .cursor-light hidden
//  (c) scrolled back to the top: .sf-on removed and the canvas fades out again (guards the old "background stays over the hero" bug)
//  (d) reduced motion, and the page's own Pause motion button: a still frame is painted and does not change over 600 ms
//  (e) 1440x900@2 load, a live resize to 390 wide, and a fresh 390 load: zero page errors and zero console errors
//  (f) 1440x900@2, mouse sweeping for 4 s: frame-interval p95 <= 18 ms (main-thread busy % is printed, not asserted)
// privacy.html has no hero, so the background is on from the top there: (a) and (c) apply to index only.
import { chromium } from 'playwright';
const base = process.argv[2]?.startsWith('http') ? process.argv[2] : 'http://127.0.0.1:8871/';
const browser = await chromium.launch({ args: ['--use-angle=metal', '--ignore-gpu-blocklist'] });
let fails = 0;
const ok = (c, m) => { console.log(`${c ? 'PASS' : 'FAIL'} ${m}`); if (!c) fails++; };
const PAGES = [['index', ''], ['privacy', 'privacy.html']];
const MIN_PAINTED = 3000; // non-transparent canvas pixels expected from a seat map

const watch = (page, errs) => {
  page.on('pageerror', (e) => errs.push('pageerror: ' + e.message));
  page.on('console', (m) => m.type() === 'error' && errs.push('console: ' + m.text()));
};
const open = async (ctxOpts, file, errs) => {
  const ctx = await browser.newContext(ctxOpts);
  const page = await ctx.newPage();
  if (errs) watch(page, errs);
  await page.goto(base + file, { waitUntil: 'load' });
  await page.waitForTimeout(900);
  return { ctx, page };
};
const goFeatures = (page) => page.evaluate(() => {
  const el = document.getElementById('features');
  scrollTo({ top: el ? el.getBoundingClientRect().top + scrollY - 40 : 400, behavior: 'instant' });
});
const state = (page) => page.evaluate(() => {
  const cv = document.querySelector('.bg__seats'), cs = (s) => { const e = document.querySelector(s); return e ? +getComputedStyle(e).opacity : null; };
  let painted = 0, sum = 0;
  if (cv) { const d = new Uint32Array(cv.getContext('2d').getImageData(0, 0, cv.width, cv.height).data.buffer); for (let i = 0; i < d.length; i++) { if (d[i] >>> 24) painted++; sum = (sum * 31 + d[i]) | 0; } }
  return { on: document.documentElement.classList.contains('sf-on'), seats: cs('.bg__seats'), blob: cs('.bg__blob--a'), cursor: cs('.cursor-light'), painted, sum, has: !!cv };
});

// A still frame can be redrawn once or twice right after load (the page lays out, the text map settles); wait for it to stop.
// A frame that never stops changing never settles, and the 600 ms comparison below then fails.
const settle = async (page) => { let prev = await state(page); for (let i = 0; i < 20; i++) { await page.waitForTimeout(300); const s = await state(page); if (s.sum === prev.sum) return s; prev = s; } return prev; };

for (const [name, file] of PAGES) {
  const hero = name === 'index';
  // (a) (b) (c)
  {
    const { ctx, page } = await open({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 2 }, file);
    await page.mouse.move(700, 500);
    if (hero) {
      const s = await state(page);
      ok(s.has && !s.on && s.seats < .05, `(a) ${name}: top, hero in view: no sf-on, canvas transparent (opacity ${s.seats})`);
    }
    await goFeatures(page); await page.mouse.move(720, 520); await page.waitForTimeout(1400);
    const b = await state(page);
    ok(b.on && b.seats === 1, `(b) ${name}: scrolled down: sf-on, canvas opacity ${b.seats}`);
    ok(b.painted > MIN_PAINTED, `(b) ${name}: canvas painted (${b.painted} px)`);
    ok(b.blob === 0 && b.cursor === 0, `(b) ${name}: blobs and cursor-light hidden (blob ${b.blob}, cursor ${b.cursor})`);
    if (hero) {
      await page.evaluate(() => scrollTo({ top: 0, behavior: 'instant' })); await page.mouse.move(700, 500); await page.waitForTimeout(1400);
      const c = await state(page);
      ok(!c.on && c.seats < .05, `(c) ${name}: back at the top: sf-on removed, canvas faded (opacity ${c.seats})`);
    }
    await ctx.close();
  }
  // (d) reduced motion
  {
    const { ctx, page } = await open({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 2, reducedMotion: 'reduce' }, file);
    await goFeatures(page); await page.mouse.move(720, 520); await page.waitForTimeout(800);
    const s1 = await settle(page); await page.mouse.move(300, 300); await page.waitForTimeout(600); const s2 = await state(page);
    ok(s1.on && s1.painted > MIN_PAINTED, `(d) ${name}: reduced motion: still frame painted (${s1.painted} px)`);
    ok(s1.sum === s2.sum, `(d) ${name}: reduced motion: pixels unchanged over 600 ms`);
    await ctx.close();
  }
  // (d) page's own Pause motion control
  {
    const { ctx, page } = await open({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 2 }, file);
    await goFeatures(page); await page.mouse.move(720, 520); await page.waitForTimeout(800);
    await page.evaluate(() => document.querySelector('.credits .motion-toggle').scrollIntoView());
    await page.click('.credits .motion-toggle'); await page.waitForTimeout(800);
    const paused = await page.evaluate(() => document.documentElement.classList.contains('motion-paused'));
    const s1 = await settle(page); await page.mouse.move(300, 300); await page.waitForTimeout(600); const s2 = await state(page);
    ok(paused && s1.on && s1.painted > MIN_PAINTED, `(d) ${name}: Pause motion: still frame painted (${s1.painted} px)`);
    ok(s1.sum === s2.sum, `(d) ${name}: Pause motion: pixels unchanged over 600 ms`);
    await ctx.close();
  }
  // (e) errors: desktop load + live resize, fresh mobile load
  {
    const errs = [];
    const { ctx, page } = await open({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 2 }, file, errs);
    await goFeatures(page); await page.mouse.move(600, 400); await page.waitForTimeout(500);
    await page.setViewportSize({ width: 390, height: 844 }); await page.waitForTimeout(900);
    await goFeatures(page); await page.waitForTimeout(500);
    ok(!errs.length, `(e) ${name}: 1440x900@2 load + resize to 390: no page or console errors${errs.length ? ': ' + errs.join(' | ') : ''}`);
    await ctx.close();
    const errs2 = [];
    const m = await open({ viewport: { width: 390, height: 844 }, deviceScaleFactor: 3, hasTouch: true, isMobile: true }, file, errs2);
    await goFeatures(m.page); await m.page.waitForTimeout(900);
    const s = await state(m.page);
    ok(!errs2.length && s.on && s.painted > MIN_PAINTED, `(e) ${name}: fresh 390 load: no errors, canvas painted (${s.painted} px)${errs2.length ? ': ' + errs2.join(' | ') : ''}`);
    await m.ctx.close();
  }
}

// (f) perf
{
  const { ctx, page } = await open({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 2 }, '');
  await goFeatures(page); await page.mouse.move(200, 450); await page.waitForTimeout(800);
  const cdp = await ctx.newCDPSession(page); await cdp.send('Performance.enable');
  const task = async () => (await cdp.send('Performance.getMetrics')).metrics.find((x) => x.name === 'TaskDuration').value;
  const m0 = await task();
  await page.evaluate(() => { window.__ft = []; let l = 0; const f = (t) => { if (l) __ft.push(t - l); l = t; if (__ft.length < 240) requestAnimationFrame(f); }; requestAnimationFrame(f); });
  const t0 = Date.now();
  while (Date.now() - t0 < 4000) { const ph = ((Date.now() - t0) % 1200) / 1200; await page.mouse.move(100 + 1240 * (ph < .5 ? ph * 2 : 2 - ph * 2), 450); await page.waitForTimeout(16); }
  const m1 = await task();
  const ft = (await page.evaluate(() => __ft)).sort((a, b) => a - b);
  const p95 = ft[Math.floor(ft.length * .95)], max = ft[ft.length - 1];
  console.log(`INFO (f) main-thread busy ${(((m1 - m0) / 4) * 100).toFixed(1)}%, ${ft.length} frames, max ${max.toFixed(1)} ms`);
  ok(ft.length > 100 && p95 <= 18, `(f) perf: frame-interval p95 ${p95.toFixed(1)} ms <= 18`);
  await ctx.close();
}

await browser.close();
console.log(fails ? `\n${fails} FAILED` : '\nall passed');
process.exit(fails ? 1 : 0);
