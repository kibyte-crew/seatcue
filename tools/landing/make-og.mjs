// Renders docs/assets/og.jpg (1200x630, JPEG so it stays under WhatsApp's ~300 KB preview limit): the share card.
// Left: eyebrow, headline, one-line explanation and meta, in the hero's own type. Right: the still auditorium at its
// natural wide proportions, bleeding off the right edge and fading out before the text.
// Needs the site served: python3 tools/landing/serve.py 8801 docs
import { chromium } from 'playwright';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const URL = process.env.URL || 'http://127.0.0.1:8801/index.html';
const OUT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../docs/assets/og.jpg');

const browser = await chromium.launch();
const ctx = await browser.newContext({ viewport: { width: 1200, height: 630 }, reducedMotion: 'reduce', deviceScaleFactor: 1 });
const page = await ctx.newPage();
// Restyle the hero before it measures itself, so the room lays out for the card.
await page.addInitScript(() => {
  document.addEventListener('DOMContentLoaded', () => {
    const st = document.createElement('style');
    st.textContent = `
      .nav,.hero__ctas,.hero-phone,.hero__toast,.hero__chip,.skip-link{display:none!important}
      .hero{min-height:630px!important;height:630px;align-items:center!important;padding:0 72px!important}
      .hero__content{max-width:640px!important}
      .hero__stage{left:330px!important;right:-330px!important;
        -webkit-mask-image:linear-gradient(90deg,transparent 0,transparent 120px,#000 380px)!important;
        mask-image:linear-gradient(90deg,transparent 0,transparent 120px,#000 380px)!important}
      .og-eyebrow{display:flex;align-items:center;gap:12px;width:fit-content;margin:0 0 26px;font:600 17px/1 var(--font-mono);letter-spacing:.16em;text-transform:uppercase;color:var(--mint)}
      .og-eyebrow svg{width:30px;height:30px;color:var(--mark)}
      .hero__title{font-size:104px!important}
      .hero__sub{font-size:26px!important;line-height:1.4!important;max-width:600px!important;text-wrap:balance;margin-top:22px!important;color:var(--ink)!important;opacity:.82}
      .hero__meta{font-size:15px!important;margin-top:26px!important}`;
    document.head.appendChild(st);
    const c = document.querySelector('.hero__content');
    const eb = document.createElement('p');
    eb.className = 'og-eyebrow';
    eb.innerHTML = '<svg viewBox="0 0 100 100"><use href="#mark"/></svg>SeatCue · Seat alarm for BookMyShow';
    c.prepend(eb);
    c.querySelector('.hero__sub').textContent = 'Watches BookMyShow for the exact seats you want, and rings like an alarm the second they open.';
    c.querySelector('.hero__meta').textContent = 'Free · Open source · Android · No account';
    // The room sits to the right and fades out before the text, so seats need not clear around it.
    document.querySelectorAll('[data-clear]').forEach((e) => e.removeAttribute('data-clear'));
  });
});
await page.goto(URL);
await page.evaluate(() => document.fonts.ready);
await page.waitForTimeout(1500);
await page.screenshot({ path: OUT, type: 'jpeg', quality: 82, clip: { x: 0, y: 0, width: 1200, height: 630 } });
await browser.close();
console.log('wrote', OUT);
