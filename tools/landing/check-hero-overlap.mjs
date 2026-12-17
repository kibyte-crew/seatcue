// Samples the hero's decor boxes against its clear zones (+30 px) for >= 2 signature cycles
// at three viewports, once more with reduced motion. Exits non-zero on any intersection.
// Needs the site served: python3 tools/landing/serve.py 8801 docs
import { chromium } from 'playwright';

const URL = process.env.URL || 'http://127.0.0.1:8801/index.html';
const MARGIN = 30;
const SECONDS = Number(process.env.SECONDS || 75);
const VIEWPORTS = [[1440, 900], [1024, 768], [390, 844]];   // also run with reduced motion
const STANDARD = [[1024, 768], [1280, 720], [1366, 768], [1440, 900], [1920, 1080], [768, 1024], [390, 844], [375, 667], [360, 740]];

const hits = (a, c) => a.x < c.x + c.w + MARGIN && a.x + a.w > c.x - MARGIN && a.y < c.y + c.h + MARGIN && a.y + a.h > c.y - MARGIN;
const fmt = (r) => `${r.kind} @ (${r.x.toFixed(0)},${r.y.toFixed(0)}) ${r.w.toFixed(0)}x${r.h.toFixed(0)}`;


// Magnified seats inside the glass: no two boxes overlap by more than 1 px, and matched seats are drawn last.
function checkLens(list, res, label) {
  for (let i = 0; i < list.length && !res.lensFirst; i++) for (let j = i + 1; j < list.length; j++) {
    const a = list[i], b = list[j];
    const ox = Math.min(a.x + a.w, b.x + b.w) - Math.max(a.x, b.x), oy = Math.min(a.y + a.h, b.y + b.h) - Math.max(a.y, b.y);
    if (ox > 1 && oy > 1) { res.lensFirst = `${label}lens seats overlap ${ox.toFixed(1)}x${oy.toFixed(1)} px (${a.s} vs ${b.s})`; break; }
  }
  const m = list.filter((r) => r.s === 'matched'), n = list.filter((r) => r.s !== 'matched' && r.s !== 'wanted');
  if (m.length && n.length && !res.lensFirst && Math.min(...m.map((r) => r.o)) < Math.max(...n.map((r) => r.o))) res.lensFirst = `${label}matched seat drawn before a neighbour`;
  if (m.length) res.matchedSeen = (res.matchedSeen || 0) + 1;
}

async function run([w, h], reduced) {
  const browser = await chromium.launch();
  const ctx = await browser.newContext({ viewport: { width: w, height: h }, reducedMotion: reduced ? 'reduce' : 'no-preference' });
  const page = await ctx.newPage();
  const errors = [];
  page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
  page.on('pageerror', (e) => errors.push(e.message));
  for (let i = 0; ; i++) { try { await page.goto(URL); break; } catch (e) { if (i > 5) throw e; await page.waitForTimeout(500); } }
  await page.waitForFunction(() => window.__seatcueHero && window.__seatcueHero.state().seats > 0, null, { timeout: 40000, polling: 200 });
  await page.waitForTimeout(800);

  const res = { name: `${w}x${h}${reduced ? ' reduced-motion' : ''}`, samples: 0, first: null, beats: new Set(), noLens: new Set(), kinds: new Set(), errors, arc: [] };
  const checkArc = async () => {
    const a = await page.evaluate(() => ({ s: window.__seatcueHero.screenRect(), c: window.__seatcueHero.clearRects() }));
    const navB = Math.max(...a.c.filter((c) => c.kind === 'nav').map((c) => c.y + c.h));
    const s = a.s;
    if (s.x < 90 - 0.5) res.arc.push(`arc left end ${s.x.toFixed(0)} < 90`);
    if (s.x + s.w > w - 90 + 0.5) res.arc.push(`arc right end ${(w - s.x - s.w).toFixed(0)} from edge < 90`);
    if (s.y - s.glow < navB + 24 - 0.5) res.arc.push(`arc+glow top ${(s.y - s.glow).toFixed(0)} < nav ${navB.toFixed(0)} + 24`);
    if (s.y + s.h > h) res.arc.push('arc below viewport');
  };
  await checkArc();

  const end = Date.now() + (reduced ? 1500 : SECONDS * 1000);
  while (Date.now() < end) {
    const snap = await page.evaluate(() => ({ d: window.__seatcueHero.decorRects(), c: window.__seatcueHero.clearRects(), st: window.__seatcueHero.state(), l: window.__seatcueHero.lensSeatRects() }));
    res.samples++; checkLens(snap.l, res, '');
    if (snap.st.beat) { res.beats.add(snap.st.beat.a + snap.st.beat.b); if (snap.st.beat.noLens) res.noLens.add(snap.st.beat.a + snap.st.beat.b); }
    for (const d of snap.d) {
      res.kinds.add(d.kind);
      for (const c of snap.c) {
        if (hits(d, c) && !res.first) res.first = `${fmt(d)}  vs clear ${fmt(c)}`;
      }
    }
    await page.waitForTimeout(100);
  }
  await browser.close();
  return res;
}

const jobs = [];

// Resize walk: viewport changes mid-run must not throw, stall the lens, stop beats, or cause overlaps.
const STEPS = [[1280, 720], [1024, 792], [1440, 900], [390, 844], [1920, 1080], [768, 1024]];
async function runResize() {
  const browser = await chromium.launch();
  const ctx = await browser.newContext({ viewport: { width: 1280, height: 720 }, reducedMotion: 'no-preference' });
  const page = await ctx.newPage();
  const errors = [];
  page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
  page.on('pageerror', (e) => errors.push(e.message));
  for (let i = 0; ; i++) { try { await page.goto(URL); break; } catch (e) { if (i > 5) throw e; await page.waitForTimeout(500); } }
  await page.waitForFunction(() => window.__seatcueHero && window.__seatcueHero.state().seats > 0, null, { timeout: 40000, polling: 200 });
  await page.waitForTimeout(2500);
  const res = { name: 'resize walk', samples: 0, first: null, beats: new Set(), noLens: new Set(), kinds: new Set(), errors, arc: [], notes: [] };

  const watch = async (w, h, label, ms) => {
    const end = Date.now() + ms;
    let p0 = null, moved = 0, beat = false;
    // A parked lens (a beat in progress) is not a stall: start the window once it has moved on.
    await page.waitForFunction(() => window.__seatcueHero.state().phase !== 'hold', null, { timeout: 9000, polling: 100 }).catch(() => {});
    p0 = await page.evaluate(() => window.__seatcueHero.decorRects().find((d) => d.kind === 'lens-ring') || null);   // before the beat starts, so a slow sampler cannot miss the move
    await page.evaluate(() => window.__seatcueHero.forceBeat());
    while (Date.now() < end) {
      const snap = await page.evaluate(() => ({ d: window.__seatcueHero.decorRects(), c: window.__seatcueHero.clearRects(), st: window.__seatcueHero.state(), l: window.__seatcueHero.lensSeatRects() }));
      res.samples++; checkLens(snap.l, res, `[${label}] `);
      if (snap.st.beat) { beat = true; res.beats.add(label + snap.st.beat.a + snap.st.beat.b); }
      for (const d of snap.d) res.kinds.add(d.kind);
      const lens = snap.d.find((d) => d.kind === 'lens-ring');
      if (lens) { if (!p0) p0 = lens; moved = Math.max(moved, Math.hypot(lens.x - p0.x, lens.y - p0.y)); }
      for (const d of snap.d) for (const c of snap.c) if (hits(d, c) && !res.first) res.first = `[${label}] ${fmt(d)}  vs clear ${fmt(c)}`;
      await page.waitForTimeout(100);
    }
    const a = await page.evaluate(() => ({ s: window.__seatcueHero.screenRect(), c: window.__seatcueHero.clearRects() }));
    const navB = Math.max(...a.c.filter((c) => c.kind === 'nav').map((c) => c.y + c.h));
    if (a.s.x < 89.5 || a.s.x + a.s.w > w - 89.5 || a.s.y - a.s.glow < navB + 23.5) res.arc.push(`[${label}] arc out of bounds`);
    if (moved < 3) res.notes.push(`[${label}] lens did not move (${moved.toFixed(1)} px)`);
    if (!beat) res.notes.push(`[${label}] no beat after resize`);
  };

  for (const [w, h] of STEPS) {
    await page.setViewportSize({ width: w, height: h });
    await page.waitForTimeout(1500);
    await watch(w, h, `${w}x${h}`, 6500);
  }
  // slow drag from 1280 to 1000 wide, ten steps
  await page.setViewportSize({ width: 1280, height: 720 });
  await page.waitForTimeout(1500);
  for (let i = 1; i <= 10; i++) { await page.setViewportSize({ width: 1280 - i * 28, height: 720 }); await page.waitForTimeout(150); }
  await page.waitForTimeout(1500);
  await watch(1000, 720, 'drag-1000x720', 6500);
  await browser.close();
  return res;
}


// No horizontal scroll, and every hero box (halos included) stays inside the viewport; phone + halo keep 24 px clear.
const LAYOUT_VPS = [[768, 1024], [820, 1180], [1024, 768], [1180, 820], [1280, 720], [1440, 900], [390, 844]];
async function runLayout() {
  const browser = await chromium.launch();
  const res = { name: 'layout bounds', samples: 0, first: null, beats: new Set(), kinds: new Set(['seat', 'lens-ring']), errors: [], arc: [], notes: [], matchedSeen: 1 };
  for (const [w, h] of LAYOUT_VPS) {
    const page = await (await browser.newContext({ viewport: { width: w, height: h } })).newPage();
    page.on('pageerror', (e) => res.errors.push(e.message));
    for (let i = 0; ; i++) { try { await page.goto(URL); break; } catch (e) { if (i > 5) throw e; await page.waitForTimeout(500); } }
    await page.waitForFunction(() => window.__seatcueHero && window.__seatcueHero.state().seats > 0, null, { timeout: 40000, polling: 200 });
    await page.waitForTimeout(2500);   // let a toast, chip and ripple show up
    const r = await page.evaluate(() => {
      const vw = document.documentElement.clientWidth, out = { sw: document.documentElement.scrollWidth, vw, bad: [] };
      const hero = document.querySelector('.hero'), hb = hero.getBoundingClientRect();
      if (hb.right > vw + 0.5 || hb.left < -0.5) out.bad.push(`hero box ${hb.left.toFixed(0)}..${hb.right.toFixed(0)}`);
      for (const el of hero.querySelectorAll('*')) {
        const cs = getComputedStyle(el); if (cs.display === 'none') continue;
        const b = el.getBoundingClientRect(); if (!b.width && !b.height) continue;
        if (el.closest('.hero__stage')) continue;   // the canvas is the hero box itself
        if (b.left < -0.5 || b.right > vw + 0.5) out.bad.push(`${el.className || el.tagName} ${b.left.toFixed(0)}..${b.right.toFixed(0)}`);
      }
      const ph = document.querySelector('.hero-phone');
      if (ph && getComputedStyle(ph).display !== 'none') {
        const b = ph.getBoundingClientRect(), p = getComputedStyle(ph, '::before');
        const l = b.left + parseFloat(p.left), r2 = b.right - parseFloat(p.right);
        if (l < 24 || r2 > vw - 24) out.bad.push(`phone halo ${l.toFixed(0)}..${r2.toFixed(0)} (needs 24 px inside ${vw})`);
        out.phone = true;
      }
      return out;
    });
    res.samples++;
    if (r.sw !== r.vw) res.notes.push(`${w}x${h}: scrollWidth ${r.sw} != clientWidth ${r.vw}`);
    for (const b of r.bad) res.notes.push(`${w}x${h}: ${b}`);
    await page.close();
  }
  await browser.close();
  return res;
}

let delay = 0;
const queue = (fn) => { const d = delay; delay += 500; jobs.push(new Promise((r) => setTimeout(r, d)).then(fn)); };
for (const vp of STANDARD) queue(() => run(vp, false));
for (const vp of VIEWPORTS) queue(() => run(vp, true));
jobs.push(new Promise((r) => setTimeout(r, delay)).then(() => runLayout()));
const out = await Promise.all(jobs);
// The resize walk times the lens, so it runs alone: alongside a dozen other browsers the
// CPU-starved page can render no frames for seconds and the walk fails without a real stall.
out.push(await runResize());

let bad = 0;
for (const r of out) {
  const reduced = r.name.includes('reduced');
  const resize = r.name === 'resize walk';
  const layoutOnly = r.name === 'layout bounds';
  const problems = [];
  if (r.notes) problems.push(...r.notes);
  if (r.first) problems.push(`overlap: ${r.first}`);
  if (r.lensFirst) problems.push(r.lensFirst);
  if (!layoutOnly && !r.matchedSeen) problems.push('never saw the matched pair inside the glass');
  problems.push(...r.arc);
  if (r.errors.length) problems.push(`console errors: ${r.errors[0]}`);
  if (!reduced && !layoutOnly && r.beats.size < (resize ? 6 : 2)) problems.push(`only ${r.beats.size} distinct beat(s) seen`);
  if (!reduced && !layoutOnly && !resize) {
    if (r.noLens.size) problems.push(`${r.noLens.size} beat(s) with no lens over the pair: ${[...r.noLens].join(', ')}`);
    if (r.name === '1024x768' && r.beats.size < 5) problems.push(`only ${r.beats.size} distinct pairs in ${SECONDS}s (need 5)`);
  }
  if (!layoutOnly && (!r.kinds.has('lens-ring') || !r.kinds.has('seat'))) problems.push('missing decor kinds');
  if (reduced && !r.kinds.has('toast')) problems.push('still frame has no toast');
  console.log(`${problems.length ? 'FAIL' : 'PASS'}  ${r.name.padEnd(26)} samples=${r.samples} beats=${r.beats.size} kinds=${[...r.kinds].join(',')}`);
  for (const p of problems) console.log(`      ${p}`);
  if (problems.length) bad++;
}
console.log(bad ? `\n${bad} run(s) failed` : '\nAll runs passed');
process.exit(bad ? 1 : 0);
