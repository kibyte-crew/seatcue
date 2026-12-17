// Contrast of the ghost labels against their real backdrop (text hidden, backdrop sampled from a screenshot).
import { chromium } from 'playwright';
import zlib from 'node:zlib';
const base = process.argv[2] || 'http://127.0.0.1:8802/';
const lum = ([r, g, b]) => { const f = c => { c /= 255; return c <= .03928 ? c / 12.92 : ((c + .055) / 1.055) ** 2.4; }; return .2126 * f(r) + .7152 * f(g) + .0722 * f(b); };
const ratio = (a, b) => { const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p); return (x + .05) / (y + .05); };
function pngPixels(buf) { // minimal PNG (8-bit RGB/RGBA) decoder
  let o = 8, w, h, bpp, idat = [];
  while (o < buf.length) { const len = buf.readUInt32BE(o), t = buf.toString('ascii', o + 4, o + 8), d = buf.subarray(o + 8, o + 8 + len); if (t === 'IHDR') { w = d.readUInt32BE(0); h = d.readUInt32BE(4); bpp = d[9] === 6 ? 4 : 3; } if (t === 'IDAT') idat.push(d); o += 12 + len; }
  const raw = zlib.inflateSync(Buffer.concat(idat)), stride = w * bpp, out = Buffer.alloc(h * stride);
  for (let y = 0; y < h; y++) { const f = raw[y * (stride + 1)]; for (let x = 0; x < stride; x++) { const v = raw[y * (stride + 1) + 1 + x], a = x >= bpp ? out[y * stride + x - bpp] : 0, b = y ? out[(y - 1) * stride + x] : 0, c = x >= bpp && y ? out[(y - 1) * stride + x - bpp] : 0; out[y * stride + x] = (f === 0 ? v : f === 1 ? v + a : f === 2 ? v + b : f === 3 ? v + ((a + b) >> 1) : v + (() => { const p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c); return pa <= pb && pa <= pc ? a : pb <= pc ? b : c; })()) & 255; } }
  return { w, h, bpp, px: out };
}
const browser = await chromium.launch();
let worst = 99;
for (const mode of ['motion', 'paused (toggle)', 'reduced-motion']) for (const [w, hh] of [[1440, 900], [390, 844], [320, 640]]) {
  const page = await (await browser.newContext({ viewport: { width: w, height: hh }, reducedMotion: mode === 'reduced-motion' ? 'reduce' : 'no-preference' })).newPage();
  await page.goto(base, { waitUntil: 'load' });
  if (mode === 'paused (toggle)') { await page.evaluate(() => document.querySelector('.credits .motion-toggle').click()); }
  for (const sel of ['.dgm__lblx', '.dgm__ghost small', '.dgm__scr small', '.dgm__sec', '.dgm__tk .st i', '.dgm__tk .st b', '.dgm__tk .v', '.dgm__tk .s']) {
    if (!(await page.evaluate(s => { const e = document.querySelector(s); return !!e && e.getBoundingClientRect().width > 0; }, sel))) continue;
    await page.evaluate(s => document.querySelector(s).scrollIntoView({ block: 'center', behavior: 'instant' }), sel);
    await page.waitForTimeout(1800);
    const info = await page.evaluate(s => { const e = document.querySelector(s); e.dataset.c = getComputedStyle(e).color; e.style.color = 'transparent'; e.style.textDecoration = 'none'; const r = e.getBoundingClientRect(); let op = 1; for (let n = e; n; n = n.parentElement) op *= +getComputedStyle(n).opacity; return { op, c: e.dataset.c, x: r.x, y: r.y, w: r.width, h: r.height }; }, sel);
    const buf = await page.screenshot({ clip: { x: Math.max(0, info.x), y: info.y, width: info.w, height: info.h } });
    const { px, bpp, w: pw, h: ph } = pngPixels(buf);
    let r = 0, g = 0, b = 0; const n = pw * ph; for (let i = 0; i < n; i++) { r += px[i * bpp]; g += px[i * bpp + 1]; b += px[i * bpp + 2]; }
    const bg = [r / n, g / n, b / n], fg = info.c.match(/[\d.]+/g).map(Number);
    if (info.op < 0.999) { console.log(`FAIL ${mode} ${w}px ${sel}: ancestor opacity ${info.op}`); worst = 0; }
    worst = Math.min(worst, ratio(fg, bg));
    console.log(`${mode} ${w}px ${sel}: ${ratio(fg, bg).toFixed(2)}:1 (fg rgb(${fg.slice(0, 3)}), bg rgb(${bg.map(Math.round)}))`);
    await page.evaluate(s => { const e = document.querySelector(s); e.style.color = ''; e.style.textDecoration = ''; }, sel);
  }
}
await browser.close();
console.log(`lowest ratio ${worst.toFixed(2)}:1 ${worst >= 4.5 ? 'PASS' : 'FAIL'}`);
process.exit(worst >= 4.5 ? 0 : 1);
