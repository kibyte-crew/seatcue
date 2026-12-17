// Console errors, horizontal scroll at 375, motion toggles, paused/reduced-motion layout, a11y basics.
import { chromium } from 'playwright';
import { fileURLToPath } from 'node:url';
import { mkdirSync } from 'node:fs';
const SHOTS = fileURLToPath(new URL('./shots/', import.meta.url)); // always tools/landing/shots, whatever the cwd
mkdirSync(SHOTS, { recursive: true });
const base = process.argv[2] || 'http://127.0.0.1:8802/';
const browser = await chromium.launch();
let fails = 0;
const ok = (c, m) => { console.log(`${c ? 'PASS' : 'FAIL'} ${m}`); if (!c) fails++; };
for (const file of ['', 'privacy.html']) {
  const ctx = await browser.newContext({ viewport: { width: 375, height: 800 } });
  const page = await ctx.newPage();
  const errs = [];
  const HERO = /\/(hero\.css|hero\.js|finale\.js|auditorium\.js|og\.png)$/; // owned by the hero agent / not built yet
  page.on('console', m => m.type() === 'error' && !/Failed to load resource/.test(m.text()) && errs.push(m.text()));
  page.on('response', r => r.status() >= 400 && !HERO.test(r.url()) && errs.push(r.status() + ' ' + r.url()));
  page.on('pageerror', e => errs.push(String(e)));
  page.on('requestfailed', r => !HERO.test(r.url()) && errs.push('requestfailed ' + r.url()));
  await page.goto(base + file, { waitUntil: 'load' });
  await page.waitForTimeout(800);
  for (let y = 0; y < 30000; y += 700) { await page.evaluate(y => scrollTo(0, y), y); await page.waitForTimeout(60); }
  const sw = await page.evaluate(() => [document.documentElement.scrollWidth, innerWidth]);
  ok(sw[0] <= sw[1], `${file || 'index'} no horizontal scroll at 375 (${sw[0]}/${sw[1]})`);
  ok(!errs.length, `${file || 'index'} no console errors${errs.length ? ': ' + errs.join(' | ') : ''}`);
  const a11y = await page.evaluate(() => ({
    h1: document.querySelectorAll('h1').length,
    lang: !!document.documentElement.lang,
    main: document.querySelectorAll('main').length,
    unlabeledBtn: [...document.querySelectorAll('button')].filter(b => !(b.textContent.trim() || b.getAttribute('aria-label'))).length,
    imgNoAlt: document.querySelectorAll('img:not([alt])').length,
    dupIds: (() => { const s = new Set(); let d = 0; document.querySelectorAll('[id]').forEach(e => { if (s.has(e.id)) d++; s.add(e.id); }); return d; })(),
    licence: document.querySelectorAll('[data-licence]').length,
  }));
  ok(a11y.h1 === 1 && a11y.lang && a11y.main === 1 && !a11y.unlabeledBtn && !a11y.imgNoAlt && !a11y.dupIds && a11y.licence === 1, `${file || 'index'} a11y basics ${JSON.stringify(a11y)}`);
  await ctx.close();
}
// toggles + paused layout at desktop
{
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  const page = await ctx.newPage();
  await page.goto(base, { waitUntil: 'load' });
  const cls = () => page.evaluate(() => document.documentElement.classList.contains('motion-paused'));
  await page.waitForTimeout(500);
  ok(await page.evaluate(() => document.documentElement.classList.contains('story--x') || !!document.querySelector('.story--pinned')), 'desktop playing: story is pinned');
  await page.evaluate(() => document.querySelector('.credits .motion-toggle').scrollIntoView());
  await page.click('.credits .motion-toggle');
  ok(await cls(), 'footer toggle pauses (html.motion-paused)');
  ok(await page.evaluate(() => document.querySelector('.credits .motion-toggle').getAttribute('aria-pressed') === 'true' && /Play/.test(document.querySelector('.credits .motion-toggle').textContent)), 'footer toggle label + aria-pressed synced');
  ok(!(await page.evaluate(() => !!document.querySelector('.story--pinned'))), 'paused: story chapters stacked (no pin)');
  ok(await page.evaluate(() => document.querySelectorAll('.chapter .phone').length === 5), 'paused: each chapter has its own phone');
  ok(await page.evaluate(() => getComputedStyle(document.querySelector('.bg__blob--a')).animationName === 'none'), 'paused: aurora stopped');
  await page.click('.credits .motion-toggle');
  ok(!(await cls()), 'footer toggle plays again');
  await ctx.close();
  // nav: no download link anywhere in it, desktop links never wrap
  for (const file of ['', 'privacy.html']) {
    for (const w of [1440, 1024, 768, 390, 320]) {
      const c2 = await browser.newContext({ viewport: { width: w, height: 800 } });
      const pg = await c2.newPage();
      await pg.goto(base + file, { waitUntil: 'load' });
      const r = await pg.evaluate(() => {
        const nav = document.querySelector('#nav');
        const tall = [...nav.querySelectorAll('.nav__links a')].map(a => a.getBoundingClientRect().height);
        const lr = nav.querySelector('.nav__links').getBoundingClientRect();
        return { dl: !!nav.querySelector('a[href*="releases"], .btn'), tall: Math.max(...tall), right: lr.right, sw: document.documentElement.scrollWidth };
      });
      const tag = `${file || 'index'} @${w}`;
      ok(!r.dl, `${tag}: no download link/button in the nav`);
      ok(r.sw <= w, `${tag}: no horizontal scroll`);
      if (w >= 768) ok(r.tall <= 50 && Math.abs(r.right - (w - Math.max(20, Math.min(80, w * 0.05)))) <= 20, `${tag}: links on one line, right-aligned to the gutter (right ${Math.round(r.right)})`);
      await c2.close();
    }
  }
  // mobile dropdown behaviour
  for (const w of [390, 320]) {
    const m = await browser.newContext({ viewport: { width: w, height: 800 }, hasTouch: false });
    const mp = await m.newPage();
    await mp.goto(base, { waitUntil: 'load' });
    const t = `dropdown @${w}`;
    const st = () => mp.evaluate(() => ({ exp: document.querySelector('.nav__menu').getAttribute('aria-expanded'), lab: document.querySelector('.nav__menu-label').textContent, vis: getComputedStyle(document.querySelector('.nav__links')).visibility, inLinks: !!document.activeElement.closest('.nav__links'), first: document.activeElement === document.querySelector('.nav__links a'), onBtn: document.activeElement === document.querySelector('.nav__menu') }));
    const bb = await mp.evaluate(() => { const b = document.querySelector('.nav__menu').getBoundingClientRect(); return { w: b.width, h: b.height, right: b.right }; });
    ok(bb.w >= 48 && bb.h >= 48 && w - bb.right >= 12, `${t}: menu button 48x48 with >=12px gutter (right gap ${Math.round(w - bb.right)})`);
    ok((await st()).vis === 'hidden', `${t}: closed by default (hidden)`);
    await mp.click('.nav__menu');
    await mp.waitForTimeout(300);
    let s = await st();
    ok(s.exp === 'true' && s.vis === 'visible' && s.first && s.lab === 'Close menu', `${t}: opens, aria-expanded, label "Close menu", focus on first item`);
    const box = await mp.evaluate(() => { const l = document.querySelector('.nav__links').getBoundingClientRect(), b = document.querySelector('.nav__menu').getBoundingClientRect(); return { l: l.left, r: l.right, t: l.top, bt: b.bottom, br: b.right, w: l.width, bg: getComputedStyle(document.querySelector('.nav__links')).backgroundColor }; });
    ok(box.l >= 0 && box.r <= w && box.t >= 0 && Math.abs(box.r - box.br) <= 6 && box.w <= 230 && !/, 0\)$|\/ /.test(box.bg), `${t}: card inside viewport, right-aligned under the button, ${Math.round(box.w)}px wide, opaque (${box.bg})`);
    if (w === 390) await mp.screenshot({ path: SHOTS + '390-nav-open.png' }); else await mp.screenshot({ path: SHOTS + '320-nav-open.png' });
    await mp.keyboard.press('Escape');
    s = await st();
    ok(s.exp === 'false' && s.onBtn && s.lab === 'Menu', `${t}: Escape closes and returns focus to the button`);
    await mp.click('.nav__menu'); await mp.waitForTimeout(250);
    await mp.mouse.click(w / 2, 600); await mp.waitForTimeout(250);
    ok((await st()).exp === 'false', `${t}: outside tap closes`);
    await mp.click('.nav__menu'); await mp.waitForTimeout(250);
    await mp.click('.nav__links a[href="#faq"]'); await mp.waitForTimeout(400);
    ok((await st()).exp === 'false' && await mp.evaluate(() => location.hash === '#faq'), `${t}: link tap closes and navigates`);
    await mp.evaluate(() => scrollTo(0, 0));
    await mp.click('.nav__menu'); await mp.waitForTimeout(250);
    for (let i = 0; i < 5; i++) await mp.keyboard.press('Tab');
    s = await st();
    ok(s.exp === 'false', `${t}: tabbing past the last item closes it`);
    await mp.click('.nav__menu'); await mp.waitForTimeout(250);
    await mp.click('.nav__motion');
    const both = await mp.evaluate(() => ({ p: document.documentElement.classList.contains('motion-paused'), nav: document.querySelector('.nav__motion').getAttribute('aria-pressed') + '/' + document.querySelector('.nav__motion .mt-label').textContent, foot: document.querySelector('.credits .motion-toggle').getAttribute('aria-pressed') + '/' + document.querySelector('.credits .motion-toggle .mt-label').textContent }));
    ok(both.p && both.nav === 'true/Play motion' && both.foot === 'true/Play motion', `${t}: motion toggle inside works and stays in sync with the footer (${both.nav})`);
    await m.close();
  }
  const r = await browser.newContext({ viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce' });
  const rp = await r.newPage();
  await rp.goto(base, { waitUntil: 'load' });
  ok(await rp.evaluate(() => document.documentElement.classList.contains('motion-paused') && !document.querySelector('.story--pinned')), 'reduced motion: paused + stacked story');
  ok(await rp.evaluate(() => [...document.querySelectorAll('.stat__v')].map(e => e.textContent).join(',') === '60,5,5,0,0,0'), 'reduced motion: final stat values');
  await r.close();
}
// mobile pinned story: stage pins, screen + caption change per step, no overlap, one caption visible
for (const [w, h] of [[390, 844], [375, 667]]) {
  const ctx = await browser.newContext({ viewport: { width: w, height: h }, hasTouch: true });
  const page = await ctx.newPage();
  await page.goto(base, { waitUntil: 'load' });
  await page.waitForTimeout(600);
  ok(await page.evaluate(() => !!document.querySelector('.story--mpin .story__stage')), `${w}x${h}: story builds the pinned stage`);
  const seen = { screens: new Set(), caps: new Set() };
  let overlap = false, multi = false, pinned = true, fits = true;
  for (let i = 0; i < 5; i++) {
    await page.evaluate(i => { const t = document.querySelector('.story__track'); const st = document.querySelector('.story__stage'); const nav = 72; const top = t.getBoundingClientRect().top + scrollY; scrollTo({ top: top - nav + ((i + 0.5) / 5) * (t.offsetHeight - st.offsetHeight), behavior: 'instant' }); }, i);
    await page.waitForTimeout(900);
    const r = await page.evaluate(() => {
      const q = s => document.querySelector(s).getBoundingClientRect();
      const st = q('.story__stage'), ph = q('.story__stage .phone'), rail = q('.rail'), caps = q('.story__caps');
      const hit = (a, b) => a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top;
      const vis = [...document.querySelectorAll('.chapter')].map(c => +getComputedStyle(c).opacity > 0.5);
      const scr = [...document.querySelectorAll('.story__stage .ph')].findIndex(s => s.classList.contains('is-active'));
      const texts = [...document.querySelectorAll('.chapter__text')].map(t => t.getBoundingClientRect().bottom <= caps.bottom + 0.5);
      return { top: st.top, overlap: hit(ph, caps) || hit(rail, caps) || hit(ph, rail), nvis: vis.filter(Boolean).length, cap: vis.indexOf(true), scr, fit: texts.every(Boolean), sw: document.documentElement.scrollWidth, iw: innerWidth };
    });
    seen.screens.add(r.scr); seen.caps.add(r.cap);
    if (r.overlap) overlap = true;
    if (r.nvis !== 1) multi = true;
    if (Math.abs(r.top - 72) > 2) pinned = false;
    if (!r.fit || r.sw > r.iw) fits = false;
  }
  ok(pinned, `${w}x${h}: stage stays pinned below the nav through all 5 steps`);
  ok(seen.screens.size === 5 && seen.caps.size === 5, `${w}x${h}: screen + caption change at every step (${seen.screens.size}/${seen.caps.size})`);
  ok(!overlap, `${w}x${h}: caption box never overlaps phone or rail`);
  ok(!multi, `${w}x${h}: exactly one caption visible at a time`);
  ok(fits, `${w}x${h}: captions fit their box, no horizontal scroll`);
  ok(await page.evaluate(() => document.querySelectorAll('.chapter .chapter__text h3').length === 5 && ![...document.querySelectorAll('.chapter')].some(c => c.closest('[aria-hidden="true"]'))), `${w}x${h}: all 5 captions stay in the DOM, not aria-hidden`);
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await page.evaluate(() => { localStorage.setItem('seatcue:motion', 'paused'); });
  await page.reload({ waitUntil: 'load' });
  ok(await page.evaluate(() => !document.querySelector('.story--mpin') && document.querySelectorAll('.chapter .phone').length === 5), `${w}x${h}: paused falls back to stacked chapters`);
  await ctx.close();
}
// story rebuilds in both directions on resize
{
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const page = await ctx.newPage();
  await page.goto(base, { waitUntil: 'load' });
  await page.waitForTimeout(500);
  const mode = () => page.evaluate(() => document.getElementById('how').classList.contains('story--mpin') ? 'mob' : document.getElementById('how').classList.contains('story--pinned') ? 'desk' : 'stacked');
  ok(await mode() === 'mob', 'resize: 390x844 starts pinned');
  await page.setViewportSize({ width: 390, height: 430 }); await page.waitForTimeout(500);
  ok(await mode() === 'stacked', 'resize: 390x430 falls back to stacked');
  await page.setViewportSize({ width: 390, height: 844 }); await page.waitForTimeout(500);
  ok(await mode() === 'mob', 'resize: 844 -> 430 -> 844 ends pinned');
  await page.setViewportSize({ width: 1440, height: 900 }); await page.waitForTimeout(500);
  ok(await mode() === 'desk', 'resize: 390 -> 1440 becomes desktop pinned');
  await page.setViewportSize({ width: 390, height: 844 }); await page.waitForTimeout(500);
  await page.setViewportSize({ width: 1440, height: 900 }); await page.waitForTimeout(500);
  ok(await mode() === 'desk', 'resize: 1440 -> 390 -> 1440 ends in desktop mode');
  // skip link moves focus into <main>
  await page.keyboard.press('Tab');
  await page.keyboard.press('Enter');
  ok(await page.evaluate(() => document.activeElement.id === 'main'), 'skip link moves focus to #main');
  await ctx.close();
  const bctx = await browser.newContext({ viewport: { width: 320, height: 700 } });
  const bp = await bctx.newPage();
  await bp.goto(base, { waitUntil: 'load' });
  const br = await bp.evaluate(() => { const q = s => document.querySelector(s).getBoundingClientRect(); const b = q('.nav__brand'), w = q('.wordmark'), m = q('.nav__menu'); return { wmW: w.width, left: b.left, right: 320 - m.right, gap: m.left - b.right, vis: getComputedStyle(document.querySelector('.wordmark')).clip }; });
  ok(br.wmW > 40 && br.left >= 12 && br.right >= 12 && br.gap >= 0, `320: wordmark visible, brand + menu fit (gutters ${Math.round(br.left)}/${Math.round(br.right)}, gap ${Math.round(br.gap)})`);
  await bctx.close();
}
await browser.close();
console.log(fails ? `${fails} FAILED` : 'ALL PASS');
process.exit(fails ? 1 : 0);
