// Screenshots of each section at 1440 / 1024 / 390 into shots/. Usage: node shoot.mjs [baseUrl] [--paused]
import { chromium } from 'playwright';
import { fileURLToPath } from 'node:url';
const SHOTS = fileURLToPath(new URL('./shots/', import.meta.url)); // always tools/landing/shots, whatever the cwd
import { mkdirSync } from 'node:fs';
const base = process.argv[2]?.startsWith('http') ? process.argv[2] : 'http://127.0.0.1:8802/';
const paused = process.argv.includes('--paused');
const widths = [[1440, 900], [1024, 768], [768, 1024], [390, 844], [320, 640]];
const ONLY = process.env.ONLY?.split(',');
const sections = ['top', 'numbers', 'how', 'stages', 'features', 'privacy', 'install', 'faq', 'finale', 'credits'];
mkdirSync(new URL('./shots/', import.meta.url), { recursive: true });
const browser = await chromium.launch();
for (const [w, h] of widths) {
  const ctx = await browser.newContext({ viewport: { width: w, height: h }, deviceScaleFactor: 1, reducedMotion: paused ? 'reduce' : 'no-preference' });
  const page = await ctx.newPage();
  await page.goto(base, { waitUntil: 'load' });
  await page.waitForTimeout(600);
  for (const id of sections) {
    if (ONLY && !ONLY.includes(id)) continue;
    // scroll through gradually so reveals, scroll-linked parts and IO fire
    const box = await page.evaluate(id => { const e = document.getElementById(id); const r = e.getBoundingClientRect(); return { top: r.top + scrollY, h: r.height }; }, id);
    if (id === 'how' && w >= 1024 && !paused) {
      // story: one shot per chapter
      for (let i = 0; i < 6; i++) {
        const y = await page.evaluate(i => { const c = document.querySelectorAll('.chapter')[i]; const r = c.getBoundingClientRect(); return r.top + scrollY + r.height / 2 - innerHeight / 2; }, i);
        await page.evaluate(y => scrollTo(0, y), y); await page.waitForTimeout(900);
        await page.screenshot({ path: `${SHOTS}${w}-how-${i + 1}${paused ? '-paused' : ''}.png` });
      }
      continue;
    }
    const step = h * 0.8;
    const shots = Math.min(Math.ceil(box.h / step), id === 'how' ? 6 : 3);
    for (let i = 0; i < shots; i++) {
      await page.evaluate(y => scrollTo(0, y), id === 'top' ? 0 : box.top + i * step - 60);
      await page.waitForTimeout(1300);
      await page.screenshot({ path: `${SHOTS}${w}-${id}${shots > 1 ? '-' + (i + 1) : ''}${paused ? '-paused' : ''}.png` });
    }
  }
  await ctx.close();
}
await browser.close();
console.log('shots written to tools/landing/shots/');

if (process.argv.includes('--pin')) {
  const b2 = await chromium.launch();
  for (const [w, h] of [[390, 844], [375, 667]]) {
    const page = await (await b2.newContext({ viewport: { width: w, height: h }, hasTouch: true })).newPage();
    await page.goto(base, { waitUntil: 'load' }); await page.waitForTimeout(600);
    for (let i = 0; i < 6; i++) {
      await page.evaluate(i => { const t = document.querySelector('.story__track'), st = document.querySelector('.story__stage'); scrollTo({ top: t.getBoundingClientRect().top + scrollY - 72 + ((i + 0.5) / 6) * (t.offsetHeight - st.offsetHeight), behavior: 'instant' }); }, i);
      await page.waitForTimeout(1000);
      await page.screenshot({ path: `${SHOTS}${w}${h === 844 ? '' : 'x' + h}-how-pin-${i + 1}.png` });
    }
  }
  await b2.close();
}
