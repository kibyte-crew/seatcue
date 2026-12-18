// Renders docs/assets/og.jpg (1200x630, JPEG so it stays under WhatsApp's ~300 KB preview limit): the still auditorium frame with the SeatCue lockup.
// Needs the site served: python3 tools/landing/serve.py 8801 docs
import { chromium } from 'playwright';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const URL = process.env.URL || 'http://127.0.0.1:8801/index.html';
const OUT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../docs/assets/og.jpg');

const browser = await chromium.launch();
const ctx = await browser.newContext({ viewport: { width: 1200, height: 630 }, reducedMotion: 'reduce', deviceScaleFactor: 1 });
const page = await ctx.newPage();
// Hide the copy before the hero measures it, so seats fill the room instead of dissolving around invisible text.
await page.addInitScript(() => {
  const st = document.createElement('style');
  st.textContent = '.nav,.hero__content,.hero-phone,.hero__toast,.hero__chip,.skip-link{display:none!important}.hero{min-height:630px!important}';
  document.addEventListener('DOMContentLoaded', () => document.head.appendChild(st));
});
await page.goto(URL);
await page.evaluate(() => document.fonts.ready);
await page.waitForTimeout(1200);
await page.evaluate(() => {
  const hero = document.querySelector('.hero');
  const o = document.createElement('div');
  o.style.cssText = 'position:absolute;left:0;right:0;top:300px;z-index:5;display:flex;justify-content:center;align-items:center;gap:22px;pointer-events:none';
  o.innerHTML = '<div style="position:absolute;left:50%;top:50%;width:760px;height:260px;transform:translate(-50%,-50%);background:radial-gradient(closest-side,color-mix(in srgb,var(--bg-deep) 88%,transparent),transparent)"></div>' +
    '<svg viewBox="0 0 100 100" style="position:relative;width:132px;height:132px;color:var(--mark)"><use href="#mark"/></svg>' +
    '<span style="position:relative;font:800 112px/1 var(--font-wordmark);letter-spacing:-3px;color:var(--ink)">SeatCue</span>';
  hero.appendChild(o);
});
await page.waitForTimeout(300);
await page.screenshot({ path: OUT, type: 'jpeg', quality: 82, clip: { x: 0, y: 0, width: 1200, height: 630 } });
await browser.close();
console.log('wrote', OUT);
