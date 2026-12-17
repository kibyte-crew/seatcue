// Side-by-side proof for the hero phone: the app's alarm mock on the left, the landing's alarm on the right.
// The phone is rendered at 1 CSS px per Android dp (the screen is 360 dp wide), then both are drawn at the same height.
// Output: shots/compare-hero-alarm.png (and shots/compare-hero-lock.png, the lock screen alone).
// Needs the site served: python3 tools/landing/serve.py 8801 docs
import { chromium } from 'playwright';
import { readFileSync, mkdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const here = path.dirname(fileURLToPath(import.meta.url));
const URL = process.env.URL || 'http://127.0.0.1:8801/index.html';
const MOCK = path.resolve(here, '../../android/e2e/mocks/alarm.png');
mkdirSync(path.join(here, 'shots'), { recursive: true });

const browser = await chromium.launch();
const ctx = await browser.newContext({ viewport: { width: 1200, height: 1000 }, deviceScaleFactor: 2, reducedMotion: 'reduce' });
const page = await ctx.newPage();
await page.goto(URL);
await page.waitForFunction(() => window.__seatcueHero && window.__seatcueHero.state().seats > 0, null, { timeout: 20000 });
await page.evaluate(() => document.fonts.ready);
await page.waitForTimeout(1500);   // let the layout settle so it stops rewriting the labels
await page.addStyleTag({ content: '.hero-phone{position:fixed!important;left:20px!important;top:20px!important;right:auto!important;bottom:auto!important;transform:none!important;--pw:376px!important;z-index:99!important}.hero-phone::before{display:none!important}.hero__toast,.hero__chip{display:none!important}' });
await page.evaluate(() => {
  const set = (s, t) => { document.querySelector(s).textContent = t; };
  document.querySelector('.hp-seats').innerHTML = '<span>G10</span><span>G11</span>';
  document.querySelector('.hero-phone').classList.add('is-ringing');
  document.querySelector('.hp-status').textContent = '9:41';
});
await page.waitForTimeout(800);
const shot = async (sel) => (await page.locator(sel).screenshot()).toString('base64');
const alarm = await shot('.hero-phone .hp-body');
await page.evaluate(() => document.querySelector('.hero-phone').classList.remove('is-ringing'));
await page.waitForTimeout(800);
const lock = await shot('.hero-phone .hp-body');

const mock = readFileSync(MOCK).toString('base64');
const compose = async (left, right, labels, out) => {
  const p = await ctx.newPage();
  await p.setContent(`<body style="margin:0;background:#16181c;display:flex;gap:32px;padding:24px;font:600 14px system-ui;color:#9aa;align-items:flex-start">
    <div><div style="margin-bottom:8px">${labels[0]}</div><img style="height:1480px;display:block" src="data:image/png;base64,${left}"></div>
    ${right ? `<div><div style="margin-bottom:8px">${labels[1]}</div><img style="height:1480px;display:block" src="data:image/png;base64,${right}"></div>` : ''}</body>`);
  await p.waitForTimeout(300);
  await p.screenshot({ path: path.join(here, 'shots', out), fullPage: true });
  await p.close();
};
await compose(mock, alarm, ['android/e2e/mocks/alarm.png (older mock; the app now shows the ticket instead of the two text lines)', 'landing .hero-phone alarm (1 px per dp)'], 'compare-hero-alarm.png');
await compose(lock, null, ['landing lock screen: the app\'s ongoing notification (OngoingNotification.kt), 2 alerts, healthy', ''], 'compare-hero-lock.png');
await browser.close();
console.log('wrote shots/compare-hero-alarm.png and shots/compare-hero-lock.png');
