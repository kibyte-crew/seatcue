// Checks in-page anchors, privacy.html, and lists external link HTTP statuses. Usage: node check-links.mjs [baseUrl]
import { chromium } from 'playwright';
const base = process.argv[2] || 'http://127.0.0.1:8802/';
const browser = await chromium.launch();
const page = await browser.newPage();
let bad = 0;
const external = new Set();
for (const file of ['', 'privacy.html']) {
  await page.goto(base + file, { waitUntil: 'load' });
  const links = await page.$$eval('a[href]', as => as.map(a => a.getAttribute('href')));
  for (const h of links) {
    if (/^https?:/.test(h)) { external.add(h); continue; }
    if (h.startsWith('#')) {
      const ok = h === '#' || await page.evaluate(id => !!document.getElementById(id), h.slice(1));
      if (!ok) { bad++; console.log(`FAIL anchor ${file || 'index'} ${h}`); }
    } else {
      const [path, hash] = h.split('#');
      const r = await fetch(new URL(path, base + file));
      if (!r.ok) { bad++; console.log(`FAIL local ${h} -> ${r.status}`); }
      else if (hash) {
        const html = await r.text();
        if (!html.includes(`id="${hash}"`)) { bad++; console.log(`FAIL local anchor ${h}`); }
      }
    }
  }
}
await browser.close();
console.log(`in-page + local links: ${bad ? bad + ' broken' : 'all resolve'}`);
for (const u of [...external].sort()) {
  let s;
  try { s = (await fetch(u, { redirect: 'follow', headers: { 'user-agent': 'seatcue-link-check' } })).status; } catch (e) { s = 'error ' + e.cause?.code; }
  console.log(`${s}\t${u}`);
}
process.exit(bad ? 1 : 0);
