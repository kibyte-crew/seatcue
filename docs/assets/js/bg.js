// Page background below the hero: a Canvas 2D theatre seat map.
// A neutral torch (with a soft floor-light pool) follows the pointer and leaves an afterglow. Seats flip
// booked/free over time; free seats open in mint, and every 4th one sends a depth wave (crests are bigger,
// brighter, lifted and shadowed, with faint rings on the crests). A click sends a wave too; touch is ignored.
// Seats under text are dimmed and never lit or turned mint.
// Renders below the hero only, at most 60 times a second. It pauses when the tab is hidden, motion is paused
// or the hero is in view. Reduced motion or paused motion gives one still frame.
import { addTask } from './ticker.js';
import { isPaused, onMotionChange } from './motion.js';

const bg = document.querySelector('.bg'), hero = document.getElementById('top'), root = document.documentElement;
const ARM = [
  'M20.556 10c.44 0 .832.145 1.094.36c.257.21.35.447.35.64v5a3 3 0 0 1-.879 2.121c-.319.32-.704.555-1.121.703V20a1 1 0 1 1-2 0v-1H6v1a1 1 0 1 1-2 0v-1.176a3 3 0 0 1-1.121-.703A3 3 0 0 1 2 16v-5c0-.193.093-.43.35-.64c.262-.215.654-.36 1.094-.36s.834.145 1.096.36c.257.21.349.447.349.64v1.5c0 .47.23.87.546 1.128c.31.254.695.372 1.065.372h11c.37 0 .755-.118 1.065-.372a1.46 1.46 0 0 0 .546-1.128V11c0-.193.092-.43.349-.64c.262-.215.655-.36 1.096-.36',
  'M17 3a3 3 0 0 1 3 3v2.041a4 4 0 0 0-.457.092c-.493.13-.957.357-1.35.679c-.66.54-1.082 1.32-1.082 2.188v1H6.89v-1c0-.868-.423-1.649-1.082-2.188a3.6 3.6 0 0 0-1.384-.687A4 4 0 0 0 4 8.041V6a3 3 0 0 1 3-3z',
].map((d) => new Path2D(d));

const LEVELS = 28;                                                   // brightness steps per seat sprite
// values picked with a tuning panel on 2026-12-18
const P = { crest: .7, trough: .3, ring: .35, ringW: 2, rings: 3, depth: .5, lift: 7, shade: 1.1, len: 250, speed: 375, life: 1.7, packet: 1.1, every: 4,
  torchR: 270, torchLight: 1.05, grow: .8, pool: .10, sx: 45, sy: 40, seat: 15, block: 11, mob: .5 };
const MAXS = 1.8;                                                    // max seat scale under the torch (no push or lift)
let dpr = Math.min(devicePixelRatio || 1, 2);
const cv = document.createElement('canvas');
cv.className = 'bg__seats';
bg.appendChild(cv);
const g = cv.getContext('2d');

const mix = (a, b, t) => a.map((v, i) => Math.round(v + (b[i] - v) * t));
const CRIMSON = [150, 38, 56], CRIMSON_LIT = [236, 92, 112], MINT = [116, 228, 201], MINT_DIM = [93, 182, 161];
function sprite(fill, stroke, alpha, glow) {
  const pad = glow ? 12 : 2, s = (P.seat * MAXS + pad * 2) * dpr, c = document.createElement('canvas');
  c.width = c.height = Math.ceil(s);
  const x = c.getContext('2d'), k = (P.seat * MAXS * dpr) / 24;
  x.translate(pad * dpr, pad * dpr); x.scale(k, k);
  if (glow) { x.shadowColor = `rgba(${MINT},.95)`; x.shadowBlur = 12 * dpr / k; }
  if (fill) { x.fillStyle = `rgba(${fill},${alpha})`; ARM.forEach((p) => x.fill(p)); }
  if (stroke) { x.strokeStyle = `rgba(${stroke},${alpha})`; x.lineWidth = 1.6 / (k / dpr); ARM.forEach((p) => x.stroke(p)); }
  return { c, pad };
}
let booked = [], free = [], mint, shadow;
function buildSprites() {
booked = []; free = [];
for (let i = 0; i < LEVELS; i++) {
  const t = i / (LEVELS - 1), a = (0.24 + 0.76 * t).toFixed(3);
  booked.push(sprite(mix(CRIMSON, CRIMSON_LIT, Math.pow(t, 1.2)), null, a));
  free.push(sprite(null, mix(MINT_DIM, MINT, Math.pow(t, 1.1)), (0.22 + 0.7 * t).toFixed(3)));
}
mint = sprite(MINT, null, 1, true);
shadow = document.createElement('canvas'); shadow.width = shadow.height = Math.ceil(40 * dpr);
{ const x = shadow.getContext('2d'), r = 20 * dpr, gr = x.createRadialGradient(r, r, 0, r, r, r); gr.addColorStop(0, 'rgba(0,0,0,.75)'); gr.addColorStop(1, 'rgba(0,0,0,0)'); x.fillStyle = gr; x.fillRect(0, 0, r * 2, r * 2); }
}
buildSprites();

const hash = (x, y, s = 0) => { let h = (x * 374761393 + y * 668265263 + s * 2246822519) | 0; h = (h ^ (h >>> 13)) * 1274126177; return ((h ^ (h >>> 16)) >>> 0) / 4294967296; };
let W = 0, H = 0, tx = innerWidth * .5, ty = innerHeight * .5, px = tx, py = ty, lastMove = -99, acc = 0, rm = null, past = !hero, vis = !document.hidden;
let pairN = 0, pairs = [], nextPair = .6, ripples = [], now = 0;
// text protection: document-space occupancy of text boxes, so seats under words stay dim
const OB = 8; let occ = new Uint8Array(0), occCols = 0, occRows = 0;
function buildOcc() {
  occCols = Math.ceil(innerWidth / OB) + 1; occRows = Math.ceil(document.documentElement.scrollHeight / OB) + 1;
  occ = new Uint8Array(occCols * occRows);
  const mark = (r) => {
    if (!r.width || !r.height) return;
    const x0 = Math.max(0, Math.floor((r.left - 8) / OB)), x1 = Math.min(occCols - 1, Math.ceil((r.right + 8) / OB));
    const y0 = Math.max(0, Math.floor((r.top + scrollY - 6) / OB)), y1 = Math.min(occRows - 1, Math.ceil((r.bottom + scrollY + 6) / OB));
    for (let y = y0; y <= y1; y++) occ.fill(1, y * occCols + x0, y * occCols + x1 + 1);
  };
  const wk = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, { acceptNode: (n) => n.nodeValue.trim() && !n.parentElement.closest('.hero,.bg,script,style,[hidden]') ? 1 : 2 });
  const rg = document.createRange();
  for (let n; (n = wk.nextNode());) { rg.selectNodeContents(n); for (const r of rg.getClientRects()) mark(r); }
}
const covered = (x, y) => { const cx = Math.floor(x / OB), cy = Math.floor((y + scrollY) / OB); return cx >= 0 && cx < occCols && cy >= 0 && cy < occRows && occ[cy * occCols + cx] === 1; };
let ob; const laterOcc = () => { clearTimeout(ob); ob = setTimeout(buildOcc, 150); };
addEventListener('load', laterOcc); addEventListener('resize', laterOcc, { passive: true }); addEventListener('toggle', laterOcc, true);
document.fonts && document.fonts.ready.then(laterOcc); new ResizeObserver(laterOcc).observe(document.body);
const glow = new Map();      // afterglow per seat key "c,wy" -> light 0..1
const flips = new Map();     // seats that flipped state -> { free, t0 }

let WLEN = 92, MOB = false, Z = 1, sx = 0, sy = 0, ox = 0, NC = 0, RR = 0;               // NC = number of seat columns drawn
const aisle = (c) => ((c % (P.block + 1)) + P.block + 1) % (P.block + 1) === P.block;
const colX = (c) => ox + c * sx + sx * .5;
function size() {
  W = innerWidth; H = innerHeight; MOB = W < 768; Z = MOB ? P.mob : 1; sx = P.sx * Z; sy = P.sy * Z; 
  const n = Math.floor(W / sx); ox = (W - n * sx) / 2; NC = n + 1;
  const d = Math.min(devicePixelRatio || 1, 2); if (d !== dpr) { dpr = d; buildSprites(); }
  cv.width = Math.round(W * dpr); cv.height = Math.round(H * dpr); }
size(); addEventListener('resize', () => { size(); if (isPaused()) draw(0, 0, true); }, { passive: true });
let hasMouse = false, inside = true;           // a resting mouse keeps the torch; drift is for touch or an absent pointer
const aim = (x, y) => { tx = x; ty = y; lastMove = performance.now() / 1000; inside = true; };
addEventListener('pointermove', (e) => { if (e.pointerType === 'touch') return; if (e.pointerType === 'mouse' || e.pointerType === 'pen') hasMouse = true; aim(e.clientX, e.clientY); }, { passive: true });
document.documentElement.addEventListener('pointerleave', () => { inside = false; });
addEventListener('blur', () => { inside = false; });
addEventListener('pointerdown', (e) => { if (e.pointerType === 'touch') return; aim(e.clientX, e.clientY); if (past) ripples.push({ x: e.clientX, y: e.clientY + scrollY * .3, t0: now, k: 1 }); }, { passive: true });

function draw(t, dt, still) {
  now = t; WLEN = P.len * (MOB ? .6 : 1); RR = P.torchR * (MOB ? .7 : 1);
  const par = scrollY * 0.3;                       // parallax: the seat map drifts slower than the page
  if (!still) {
    if ((!hasMouse || !inside) && t - lastMove > 4) { tx = W * (.5 + .34 * Math.sin(t * .23)); ty = H * (.5 + .3 * Math.sin(t * .31 + 1.3)); }
    const far = Math.hypot(tx - px, ty - py) > 120;   // catch up fast when the torch is far from the cursor
    const k = 1 - Math.exp(-dt * (far ? 24 : 12)); px += (tx - px) * k; py += (ty - py) * k;
    if (t > nextPair && pairs.length < 7) {         // a pair opens: mint, and every Nth sends a depth wave
      const c = Math.floor(Math.random() * (NC - 1)), wy = Math.floor((par + H * (.15 + Math.random() * .7)) / sy);
      const cc = aisle(c + 1) || aisle(c) ? Math.max(0, c - 1) : c;
      const py0 = wy * sy - par + sy * .5;
      if (covered(colX(cc), py0) || covered(colX(cc + 1), py0)) { nextPair = t + .3; } else {
      const one = Math.random() < .35;   // some single free seats, mostly pairs
      pairs.push({ c: cc, wy, t0: t, one, life: 2.4 + Math.random() * 1.6 });
      if (++pairN % P.every === 0) ripples.push({ x: colX(cc) + sx * .5, y: wy * sy + sy * .5, t0: t, k: 1 });
      nextPair = t + .35 + Math.random() * .55; }
    }
    if (Math.random() < dt * 9) {                   // the map is live: a few seats flip booked/free each second
      const c = Math.floor(Math.random() * NC), wy = Math.floor((par + Math.random() * H) / sy);
      flips.set(`${c},${wy}`, { t0: t, free: hash(c, wy) >= .34 });
    }
  }
  g.setTransform(dpr, 0, 0, dpr, 0, 0); g.clearRect(0, 0, W, H);

  // floor light pool under the torch: a soft neutral spill that makes the torch read as a light
  if (!still) {
    const pool = g.createRadialGradient(px, py, 0, px, py, RR * 1.15);
    pool.addColorStop(0, `rgba(235,235,240,${P.pool})`); pool.addColorStop(.45, `rgba(235,235,240,${P.pool * .45})`); pool.addColorStop(1, 'rgba(235,235,240,0)');
    g.fillStyle = pool; g.fillRect(px - RR * 1.2, py - RR * 1.2, RR * 2.4, RR * 2.4);
  }

  if (!still) for (const rp of ripples) {         // faint lines on the crests of the packet
    const tau = t - rp.t0, front = tau * P.speed, fade = 1 - tau / P.life;
    for (let n = 0; n < P.rings; n++) { const rad = front - n * WLEN; if (rad <= 4) continue;
      const q = (rad - front) / (WLEN * P.packet), a = Math.min(1, P.ring * Math.exp(-q * q) * fade * rp.k);
      g.strokeStyle = `rgba(116,228,201,${a.toFixed(3)})`; g.lineWidth = P.ringW; g.beginPath(); g.arc(rp.x, rp.y - par, rad, 0, 6.2832); g.stroke(); }
  }
  const off = par % sy, r0 = Math.floor(par / sy);
  const cols = NC, rows = Math.ceil(H / sy) + 2, decay = Math.exp(-dt * 1.6);
  for (const [key, v] of glow) { const nv = v * decay; if (nv < .02) glow.delete(key); else glow.set(key, nv); }
  ripples = ripples.filter((r) => t - r.t0 < P.life);
  pairs = pairs.filter((p) => t - p.t0 < p.life + 1);

  for (let r = 0; r < rows; r++) {
    const wy = r0 + r, y = r * sy - off + sy * .5;
    for (let c = -1; c < cols; c++) {
      if (aisle(c)) continue;
      const x = colX(c), key = `${c},${wy}`, h = hash(c, wy);
      // state: base map + live flips (crossfade over .6 s)
      let isFree = h < .34, flipA = 1;
      const fl = flips.get(key);
      if (fl) { const a = (t - fl.t0) / .6; if (a >= 1) { flips.delete(key); } else { flipA = a; isFree = fl.free; } }
      // light: per-seat variance + house-light wave + torch + afterglow + depth waves
      const wave = still ? .35 : .5 + .5 * Math.sin(x / 210 + y / 260 + t * .6 - par / 220);
      let l = .05 + h * .12 + .22 * wave * wave, sc = 1, dx = 0, dy = 0, f = 0, zz = 0;
      const prot = covered(x, y);
      if (prot) l *= .55;
      if (!still && !prot) {
        const ddx = x - px, ddy = y - py, d = Math.hypot(ddx, ddy);
        if (d < RR) f = (1 - d / RR) ** 1.6;
        const gv = glow.get(key) || 0; if (f > gv) glow.set(key, f);
        const lit = Math.max(f, gv * .8);
        l += lit * P.torchLight; sc = 1 + P.grow * Math.max(f, gv * .45);
        let z = 0;                                   // depth wave: crests rise toward you (bigger, brighter), troughs sink (smaller, dimmer)
        for (const rp of ripples) {
          const tau = t - rp.t0, d = Math.hypot(x - rp.x, (wy * sy + sy * .5) - rp.y), front = tau * P.speed;
          const q = (d - front) / (WLEN * P.packet), amp = Math.exp(-q * q) * (1 - tau / P.life) * rp.k;
          if (amp > .02 && d < front + WLEN) z += amp * Math.cos(6.2832 * (d - front) / WLEN);
        }
        if (z) { z = Math.max(-1, Math.min(1, z)); zz = z; sc *= 1 + P.depth * z; l += z > 0 ? z * P.crest : z * P.trough; dy = -z * P.lift * Z; }
      }
      let pa = 0;
      for (const p of pairs) if (wy === p.wy && (c === p.c || (!p.one && c === p.c + 1))) { const a = t - p.t0; pa = Math.max(pa, a < .3 ? a / .3 : a < p.life ? 1 : Math.max(0, 1 - (a - p.life) / .7)); }
      if (still && wy === r0 + Math.floor(rows * .4) && (c === Math.floor(cols * .66) || c === Math.floor(cols * .66) + 1)) pa = 1;
      if (prot) pa = 0;                          // never light a mint seat under text
      sc = Math.max(.45, Math.min(MAXS, sc));
      const size = P.seat * Z * sc, scale = size / (P.seat * MAXS);
      if (pa > 0) {
        const ms = P.seat * Z * 1.25, sk = ms / (P.seat * MAXS);
        g.globalAlpha = pa; g.drawImage(mint.c, x - ms / 2 - mint.pad * sk, y - ms / 2 - mint.pad * sk, mint.c.width / dpr * sk, mint.c.height / dpr * sk); g.globalAlpha = 1;
        if (pa >= 1) continue;
      }
      const lv = Math.round(Math.max(0, Math.min(1, l)) * (LEVELS - 1));
      const sp = (isFree ? free : booked)[lv];
      if (flipA < 1) g.globalAlpha = .35 + .65 * flipA;
      if (zz > .05) { const sw = P.seat * Z * (1.3 + .6 * zz), sh = sw * .55; g.globalAlpha = Math.min(1, zz * P.shade); g.drawImage(shadow, x - sw / 2, y + P.seat * Z * .35 - sh / 2, sw, sh); g.globalAlpha = 1; }
      g.drawImage(sp.c, x + dx - size / 2 - sp.pad * scale, y + dy - size / 2 - sp.pad * scale, sp.c.width / dpr * scale, sp.c.height / dpr * scale);
      if (flipA < 1) g.globalAlpha = 1;
    }
  }
}

let occT = 0;
const tick = (t, dt) => { if (t - occT > 1.5) { occT = t; buildOcc(); } acc += dt; if (acc < 1 / 60 - 0.001) return; draw(t, Math.min(acc, .1)); acc = 0; };
function update() {
  root.classList.toggle('sf-on', past);
  const run = past && vis && !isPaused();
  if (run && !rm) rm = addTask(tick); else if (!run && rm) { rm(); rm = null; }
  if (past && isPaused()) draw(0, 0, true);
}
if (hero) new IntersectionObserver((es) => { past = es[0].intersectionRatio < .35; update(); }, { threshold: [0, .35] }).observe(hero);
document.addEventListener('visibilitychange', () => { vis = !document.hidden; update(); });
onMotionChange(update);
update();
