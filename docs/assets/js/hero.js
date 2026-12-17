// Hero: the living auditorium. One 3D room, one lens, one signature beat every ~8 s.
// Drawn through the shared ticker. Paused / reduced motion renders a composed still instead.
import { isPaused, onMotionChange } from './motion.js';
import { addTask } from './ticker.js';
import { buildRoom, makeSprites, blit, setDpr, bakeBackdrop, strokeScreenEdge, glowSprite, readPalette, rgba, smooth, GLOW } from './auditorium.js';

try { const p = new URLSearchParams(location.search).get('palette'); if (p) document.documentElement.dataset.palette = p; } catch { /* no query access */ }

const TAU = Math.PI * 2;
const MARGIN = 32;      // seats / lens / toast stay this far from clear zones (brief: 30)
const FADE = 80;        // seats dissolve over this distance beyond the margin
const clamp = (v, a, b) => (v < a ? a : v > b ? b : v);
const LOGOS = { 'Dolby Cinema': ['fmt-dolby-cinema', '0 0 538.66 200'], IMAX: ['fmt-imax', '0 0 1055.67 200'], '4DX': ['fmt-4dx', '0 0 497.51 200'] };
const FORMATS = ['Dolby Cinema', 'IMAX', '4DX'];
// [toast text, ticket time, ticket date, ticket tag]. Tags follow the app's startsInLabel: "in N h" under 24 h, none beyond.
// The phone's clock reads 5:28 PM, so a 7:30 PM show is "in 2 h".
const SLOTS = [['Sat 7:30 PM', '7:30 PM', 'Sat 19 Dec', 'in 2 h'], ['Sun 9:45 PM', '9:45 PM', 'Sun 20 Dec', ''], ['Sat 10:15 PM', '10:15 PM', 'Sat 19 Dec', 'in 4 h']];

const hero = document.querySelector('.hero');
if (hero) init(hero);

function init(hero) {
  const stage = hero.querySelector('.hero__stage'), canvas = hero.querySelector('.hero__canvas');
  const content = hero.querySelector('.hero__content'), phone = hero.querySelector('.hero-phone');
  const toast = hero.querySelector('.hero__toast'), chip = hero.querySelector('.hero__chip');
  const ctx = canvas.getContext('2d');

  let W = 0, H = 0, dpr = 1, mobile = false, pal, room, sprites, lensSprites, rowAlpha, bk, lensSpr, poolSpr, bloomSpr, dustSpr;
  let clearZ = [], avoidZ = [], navB = 72, alpha, want, mt, runs, motes, cone, scrRect;
  const lens = { Ro: 58, Ri: 41, ext: 77, ox: 0, oy: 0, pulse: 1 };
  const L = { x: 0, y: 0, vx: 0, vy: 0 };        // ideal (unclamped) lens state
  const lp = { x: 0, y: 0 };                      // drawn lens position
  const ptr = { x: 0, y: 0, in: false }, pool = { x: 0, y: 0, a: 0 };
  let hover = -1, paused = isPaused(), running = null, visible = true, curT = 0, wantRelayout = false;
  let phase = 'scan', phaseT = 0, nextBeat = 2.4, beatNo = 0, beat = null, prevBeat = null, prevPrev = null, forceNext = false;
  const scan = { ki: 0, kd: 1, pos: 0, dir: 1 };
  let ringUntil = 0, toastUntil = 0;
  const active = new Set();
  let scrollP = -1, dbg = null, scanRi = 40, rimF, anchor = [0, 0];

  /* ---------- geometry helpers ---------- */
  function rel(el) {
    let x = 0, y = 0;
    for (let n = el; n && n !== hero; n = n.offsetParent) { x += n.offsetLeft; y += n.offsetTop; }
    return { x0: x, y0: y, x1: x + el.offsetWidth, y1: y + el.offsetHeight };
  }
  const hit = (a, b) => a.x0 < b.x1 && a.x1 > b.x0 && a.y0 < b.y1 && a.y1 > b.y0;
  const hitsAvoid = (r) => avoidZ.some((z) => hit(r, z));
  function distToZones(x, y) {
    let d = 1e9;
    for (const z of clearZ) d = Math.min(d, Math.max(Math.max(z.x0 - x, 0, x - z.x1), Math.max(z.y0 - y, 0, y - z.y1)));
    return d;
  }
  // Lens geometry in units of the glass radius G: ring 1..1.15, grip end ~1.44 (right/down). Padded for the focus pulse.
  const G_S = 84;
  const riBase = (sw) => (mobile ? 44 : clamp(66 + sw * 0.35, 70, 80));
  function setRi(ri) { lens.Ri = ri; lens.Ro = 1.15 * ri; lens.ext = 1.44 * ri; }
  // ring box + grip box (the empty corner between them may overlap a zone's neighbourhood only if it is clear)
  const ringBox = (x, y, g) => ({ x0: x - 1.15 * g - 3, y0: y - 1.15 * g - 3, x1: x + 1.15 * g + 3, y1: y + 1.15 * g + 3 });
  const gripBox = (x, y, g) => ({ x0: x + 0.7 * g - 3, y0: y + 0.7 * g - 3, x1: x + 1.42 * g + 3, y1: y + 1.42 * g + 3 });
  const lensBox = (x, y, ri) => { const g = ri || lens.Ri; return { x0: x - 1.15 * g - 5, y0: y - 1.15 * g - 5, x1: x + 1.44 * g + 5, y1: y + 1.44 * g + 5 }; };
  /** Largest lens radius (<= base) that fits at (x, y) clear of every zone. */
  function fitRi(x, y, base, relaxed) {
    for (const f of relaxed ? [1, 0.88, 0.76, 0.66, 0.56, 0.46, 0.4] : [1, 0.88, 0.76, 0.66, 0.56]) if (lensFeasible(x, y, base * f)) return base * f;
    return 0;
  }
  /** Last resort for tight layouts: the free spot nearest the pair that clears every zone. */
  function nearestFree(cx, cy, bw, bh, ext) {
    let best = null, bd = 1e9;
    for (let y = 12; y + bh < H - 12; y += 16) for (let x = 12; x + bw < W - 12; x += 16) {
      const r = { x0: x, y0: y, x1: x + bw, y1: y + bh };
      if (hitsAvoid(r)) continue;
      if (r.x1 > cx - ext.l && r.x0 < cx + ext.r && r.y1 > cy - ext.t && r.y0 < cy + ext.b) continue;
      const d = Math.hypot(x + bw / 2 - cx, y + bh / 2 - cy);
      if (d < bd) { bd = d; best = [x, y]; }
    }
    return best;
  }
  function lensFeasible(x, y, ri) {
    const g = ri || lens.Ri, r = ringBox(x, y, g), q = gripBox(x, y, g);
    return r.x0 > 6 && r.y0 > 6 && q.x1 < W - 6 && q.y1 < H - 6 && !hitsAvoid(r) && !hitsAvoid(q);
  }
  function clampLens(x, y) {
    const g = lens.Ri * (lens.pulse || 1);
    for (let it = 0; it < 3; it++) {
      for (const z of avoidZ) for (const b of [ringBox(x, y, g), gripBox(x, y, g)]) {
        if (!hit(b, z)) continue;
        const dl = b.x1 - z.x0, dr = z.x1 - b.x0, du = b.y1 - z.y0, dd = z.y1 - b.y0, m = Math.min(dl, dr, du, dd);
        if (m === dl) x -= dl; else if (m === dr) x += dr; else if (m === du) y -= du; else y += dd;
      }
    }
    return [clamp(x, 1.15 * g + 9, W - 1.42 * g - 9), clamp(y, 1.15 * g + 9, H - 1.42 * g - 9)];
  }
  function segClear(ax, ay, bx, by, ri) {
    for (let i = 0; i <= 14; i++) {
      const f = i / 14;
      if (!lensFeasible(ax + (bx - ax) * f, ay + (by - ay) * f, ri)) return false;
    }
    return true;
  }
  function rippleMax(x, y) {
    return Math.min(mobile ? 100 : 140, x - 4, W - x - 4, y - 4, H - y - 4, distToZones(x, y) - MARGIN - 3);
  }
  function placeBox(cx, cy, bw, bh, ext, order) {
    const g = 12;
    const c = [
      [cx - bw / 2, cy - ext.t - g - bh], [cx - bw / 2, cy + ext.b + g],
      [cx + ext.r + g, cy - bh / 2], [cx - ext.l - g - bw, cy - bh / 2],
    ];
    for (let n = 0; n < 4; n++) {
      let [x, y] = c[(n + order) % 4];
      x = clamp(x, 10, W - 10 - bw);
      const r = { x0: x, y0: y, x1: x + bw, y1: y + bh };
      if (y < 10 || y + bh > H - 10 || hitsAvoid(r)) continue;
      if (r.x1 > cx - ext.l && r.x0 < cx + ext.r && r.y1 > cy - ext.t && r.y0 < cy + ext.b) continue;   // never over the lens or the pair
      return [x, y];
    }
    return null;
  }

  /* ---------- layout ---------- */
  function layout() {
    const keepWanted = [];
    if (room) for (let i = 0; i < room.N; i++) if (want[i]) keepWanted.push(room.label(i));
    W = hero.clientWidth; H = hero.clientHeight;
    dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.round(W * dpr); canvas.height = Math.round(H * dpr);
    mobile = W < 768;
    pal = readPalette();

    // zones
    clearZ = [];
    hero.querySelectorAll('[data-clear]').forEach((el) => clearZ.push({ ...rel(el), kind: 'text' }));
    const nav = document.querySelector('.nav');
    navB = nav ? Math.max(nav.getBoundingClientRect().height, 56) : 72;
    clearZ.push({ x0: -50, y0: -300, x1: W + 50, y1: navB, kind: 'nav' });
    if (phone && getComputedStyle(phone).display !== 'none') {
      const pr = phone.getBoundingClientRect(), hr = hero.getBoundingClientRect();
      clearZ.push({ x0: pr.left - hr.left, y0: pr.top - hr.top, x1: pr.right - hr.left, y1: pr.bottom - hr.top, kind: 'phone' });
    }
    avoidZ = clearZ.map((z) => ({ x0: z.x0 - MARGIN, y0: z.y0 - MARGIN, x1: z.x1 + MARGIN, y1: z.y1 + MARGIN }));
    const textBottom = Math.max(navB, ...clearZ.filter((z) => z.kind === 'text').map((z) => z.y1));

    // room
    let o;
    if (mobile) {
      const sw = Math.max(120, Math.min(W - 180, 230));
      o = { rows: 7, cx: W / 2, screenW: sw, screenTop: textBottom + 14 + GLOW, bottom: H + 24, half: 0.7, camBack: 11 };
    } else {
      o = { rows: H >= 800 ? 12 : 11, cx: W * 0.53, screenW: Math.min(W - 2 * Math.max(90, W * 0.12), W * 0.52), screenTop: navB + 24 + GLOW + 4, bottom: H * 1.04 };
    }
    room = buildRoom(o);
    sprites = makeSprites(room, pal, dpr);
    rowAlpha = room.rows.map((r) => 0.86 + 0.14 * (r.k / Math.max(1, room.K - 1)));
    want = new Uint8Array(room.N); mt = new Float32Array(room.N);
    for (let i = 0; i < room.N; i++) if (keepWanted.includes(room.label(i)) && room.free[i]) want[i] = 1;

    // zone fade
    alpha = new Float32Array(room.N);
    for (let i = 0; i < room.N; i++) {
      const x0 = room.sx[i] - room.sw[i] / 2, x1 = room.sx[i] + room.sw[i] / 2, y0 = room.sy[i] - room.sh[i] / 2, y1 = room.sy[i] + room.sh[i] / 2;
      let a = 1;
      for (const z of clearZ) {
        const dx = Math.max(z.x0 - MARGIN - x1, x0 - (z.x1 + MARGIN), 0), dy = Math.max(z.y0 - MARGIN - y1, y0 - (z.y1 + MARGIN), 0);
        a = Math.min(a, dx === 0 && dy === 0 ? 0 : smooth(0, FADE, Math.hypot(dx, dy)));
      }
      alpha[i] = a;
    }
    // seats near the screen catch its light on their top edges
    rimF = new Float32Array(room.N);
    const Kr = room.K * 0.45, scW = room.screen.x1 - room.screen.x0;
    for (let i = 0; i < room.N; i++) {
      const k = room.rowOf[i];
      if (k < Kr) rimF[i] = (1 - k / Kr) * Math.max(0, 1 - Math.abs(room.sx[i] - room.cx) / (scW * 0.8)) ** 0.7 * 0.95;
    }
    // contiguous allowed runs per row, for the scan path
    runs = [];
    for (const rm of room.rows) {
      let best = [], cur = [];
      for (let i = rm.start; i < rm.end; i++) {
        const ok = alpha[i] > 0.55 && room.sx[i] > 30 && room.sx[i] < W - 30 && room.sy[i] < H - 40;
        if (ok) { cur.push(i); if (cur.length > best.length) best = cur.slice(); } else cur = [];
      }
      runs.push(best);
    }

    // lens
    setDpr(dpr);
    lensSprites = makeSprites(room, pal, dpr, 1.75);
    setRi(riBase(26));
    lensSpr = makeLensSprite();

    bk = bakeBackdrop(room, pal, W, H, clearZ.filter((z) => z.kind !== 'nav'), { vignette: true });
    cone = bk.cone;
    scrRect = { x0: room.screen.x0, y0: room.screen.y0, x1: room.screen.x1, y1: room.screen.y1 };
    poolSpr = glowSprite(pal.pool, 0.16); bloomSpr = glowSprite(pal.ripple, 0.6); dustSpr = glowSprite(pal.dust, 0.9, 32);

    const n = clamp(Math.round((W * H) / (mobile ? 30000 : 24000)), 12, 64);
    motes = Array.from({ length: n }, () => ({ x: Math.random(), y: Math.random(), vx: (Math.random() - 0.5) * 0.012, vy: 0.004 + Math.random() * 0.01, ph: Math.random() * TAU, s: 3 + Math.random() * 5 }));

    // reset dynamics
    beat = prevBeat = prevPrev = null; active.clear();
    hideToast(); chip.classList.remove('is-on'); phone && phone.classList.remove('is-ringing');
    // a point where a small lens fits, for tight layouts with no scan rows
    anchor = null;
    for (let d = 0; d < Math.max(W, H) && !anchor; d += 30) {
      for (let a = 0; a < 12 && !anchor; a++) {
        const x = W * 0.5 + Math.cos(a / 12 * TAU) * d, y = H * 0.4 + Math.sin(a / 12 * TAU) * d * 0.7;
        if (lensFeasible(x, y, 40)) anchor = [x, y];
      }
    }
    if (!anchor) anchor = [W / 2, H * 0.35];
    const rr = bestRun();
    const seed = rr ? rr[Math.floor(rr.length / 2)] : -1;
    L.x = lp.x = seed >= 0 ? room.sx[seed] : anchor[0]; L.y = lp.y = seed >= 0 ? room.sy[seed] : anchor[1]; L.vx = L.vy = 0;
    phase = 'scan'; phaseT = curT; nextBeat = curT + 2.4; scan.ki = -1; scan.kd = 1; scan.pos = 0; scan.dir = 1;
    hover = -1; forceNext = false; ringUntil = toastUntil = 0; lens.pulse = 1; scanRi = riBase(26); zoomCur = 1.6; recent = []; usedAt.clear();
    if (toast) toast.innerHTML = '';
    updateChip();
    if (paused) renderStill(); else if (!running) wantRelayout = true;
  }
  function bestRun() {
    let b = null;
    for (const r of runs) if (r.length > 5 && (!b || r.length > b.length)) b = r;
    return b;
  }

  function makeLensSprite() {
    // Thin ring around a big glass, short neck, thick round grip, glint. Drawn once at G_S, scaled per frame.
    const G = G_S, pad = 26, Ro = 1.15 * G, ext = 1.44 * G, ox = pad + Ro, oy = pad + Ro;
    const w = ox + ext + pad, h = oy + ext + pad;
    const cv = document.createElement('canvas'); cv.width = Math.ceil(w * dpr); cv.height = Math.ceil(h * dpr);
    const c = cv.getContext('2d'); c.scale(dpr, dpr); c.translate(ox, oy);
    lens.ox = ox; lens.oy = oy;
    // glass: faint tint, edge vignette, sheen
    c.fillStyle = rgba(pal.lens, 0.045); c.beginPath(); c.arc(0, 0, G, 0, TAU); c.fill();
    let g = c.createRadialGradient(0, 0, G * 0.55, 0, 0, G);
    g.addColorStop(0, rgba(pal.shade, 0)); g.addColorStop(0.82, rgba(pal.shade, 0.14)); g.addColorStop(1, rgba(pal.shade, 0.62));
    c.fillStyle = g; c.beginPath(); c.arc(0, 0, G, 0, TAU); c.fill();
    g = c.createLinearGradient(-G, -G, G * 0.5, G * 0.5);
    g.addColorStop(0, rgba(pal.glint, 0.1)); g.addColorStop(0.5, rgba(pal.glint, 0));
    c.fillStyle = g; c.beginPath(); c.arc(0, 0, G, 0, TAU); c.fill();
    // chromatic fringe
    const u = G / 25.5;
    c.globalCompositeOperation = 'lighter'; c.lineWidth = Math.max(1.4, G * 0.03);
    c.strokeStyle = rgba(pal.fringeA, 0.6); c.beginPath(); c.arc(-u * 0.5, -u * 0.3, G - c.lineWidth, 0, TAU); c.stroke();
    c.strokeStyle = rgba(pal.fringeB, 0.6); c.beginPath(); c.arc(u * 0.5, u * 0.3, G - c.lineWidth, 0, TAU); c.stroke();
    c.globalCompositeOperation = 'source-over';
    // ring (stroke ~15% of G) + neck + grip along the lower-right diagonal
    const d = Math.SQRT1_2, at = (r) => [r * d, r * d];
    const frame = (glow) => {
      c.strokeStyle = rgba(pal.lens);
      if (glow) { c.shadowColor = rgba(pal.lens, 0.55); c.shadowBlur = 16 * dpr; }
      c.lineCap = 'butt'; c.lineWidth = G * 0.15; c.beginPath(); c.arc(0, 0, G * 1.075, 0, TAU); c.stroke();
      let p0 = at(G * 1.12), p1 = at(G * 1.3);
      c.lineWidth = G * 0.12; c.beginPath(); c.moveTo(p0[0], p0[1]); c.lineTo(p1[0], p1[1]); c.stroke();
      p0 = at(G * 1.3); p1 = at(G * 1.78);
      c.lineCap = 'round'; c.lineWidth = G * 0.26; c.beginPath(); c.moveTo(p0[0], p0[1]); c.lineTo(p1[0], p1[1]); c.stroke();
      c.shadowBlur = 0;
    };
    frame(true); frame(false);
    c.strokeStyle = rgba(pal.glint, 0.6); c.lineWidth = G * 0.06; c.lineCap = 'round';
    c.beginPath(); c.arc(0, 0, G * 0.86, -2.75, -1.95); c.stroke();
    return cv;
  }

  /* ---------- DOM bits ---------- */
  function hideToast() { toast.classList.remove('is-on'); }
  function setPhone(b) {
    if (!phone) return;
    const q = (sel) => phone.querySelector(sel);
    const set = (sel, text) => { const el = q(sel); if (el) el.textContent = text; };
    set('.hp-ttime', b.slot[1]); set('.hp-tdate', b.slot[2]); set('.hp-tag', b.slot[3]);
    const seats = q('.hp-seats'); if (seats) seats.innerHTML = `<span>${b.la}</span><span>${b.lb}</span>`;
    set('.hp-count', '2');
    const logo = LOGOS[b.fmt], svg = q('.hp-fmt svg');   // the format badge shows the logo only (FormatBadge: chipText is empty for these)
    if (logo && svg) { svg.setAttribute('viewBox', logo[1]); svg.firstElementChild.setAttribute('href', `assets/brand/format-logos.svg#${logo[0]}`); }
  }
  const narrow = () => W < 520;
  const toastHtml = (la, lb, fmt, time) => `<i></i><b>${la} · ${lb}</b> just opened<span> · ${fmt}${narrow() ? '' : ' · ' + time}</span>`;
  function showToast(b) {
    toast.innerHTML = toastHtml(b.la, b.lb, b.fmt, b.time);
    toast.style.transform = `translate3d(${b.tx}px,${b.ty}px,0)`;
    toast.classList.add('is-on');
  }
  function updateChip() {
    for (let i = 0; i + 1 < room.N; i++) {
      if (want[i] && want[i + 1] && room.rowOf[i] === room.rowOf[i + 1] && room.blkOf[i] === room.blkOf[i + 1]) {
        chip.textContent = `Watching ${room.label(i)}, ${room.label(i + 1)}`;
        const bw = chip.offsetWidth || 150, bh = chip.offsetHeight || 30;
        const cx = (room.sx[i] + room.sx[i + 1]) / 2, cy = (room.sy[i] + room.sy[i + 1]) / 2;
        const p = placeBox(cx, cy, bw, bh, { l: room.sw[i], r: room.sw[i], t: room.sh[i], b: room.sh[i] }, 0);
        if (p) { chip.style.transform = `translate3d(${p[0]}px,${p[1]}px,0)`; chip.classList.add('is-on'); chip._r = { x0: p[0], y0: p[1], x1: p[0] + bw, y1: p[1] + bh }; return; }
      }
    }
    chip.classList.remove('is-on'); chip._r = null;
  }

  /* ---------- beat ---------- */
  function pickPair(still) {
    const fmt = FORMATS[beatNo % 3], slot = SLOTS[beatNo % 3];
    toast.innerHTML = toastHtml('M10', 'M11', fmt, slot[0]);
    const bw = toast.offsetWidth + 6, bh = toast.offsetHeight;
    let cand = [];
    for (const minA of [0.6, 0.25, 0.02]) {
      cand = [];   // tight layouts: accept dimmer seats rather than skip the beat
      for (let i = 0; i + 1 < room.N; i++) {
        if (room.free[i] || room.free[i + 1] || want[i] || want[i + 1]) continue;
        if (room.rowOf[i] !== room.rowOf[i + 1] || room.blkOf[i] !== room.blkOf[i + 1]) continue;
        if (alpha[i] < minA || alpha[i + 1] < minA) continue;
        if (room.sx[i] < 24 || room.sx[i + 1] > W - 24 || room.sy[i] > H - 40) continue;
        cand.push(i);
      }
      if (cand.length >= 14) break;   // enough variety that the same pair never repeats back to back
    }
    if (still) cand.sort((a, b) => Math.abs(room.rowOf[a] - 6) * 1000 + Math.abs(room.sx[a] - W * 0.6) - (Math.abs(room.rowOf[b] - 6) * 1000 + Math.abs(room.sx[b] - W * 0.6)));
    else for (let i = cand.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [cand[i], cand[j]] = [cand[j], cand[i]]; }
    if (!still) cand.sort((x, y) => (usedAt.get(x) ?? -1) - (usedAt.get(y) ?? -1));   // least recently used first (stable after the shuffle)
    dbg = { cand: cand.length, feas: 0, ripple: 0, toast: 0, seg: 0 };
    for (let pass = 0; pass < 3; pass++) for (const i of cand) {
      const cx = (room.sx[i] + room.sx[i + 1]) / 2, cy = (room.sy[i] + room.sy[i + 1]) / 2;
      const sww = Math.max(room.sw[i], room.sw[i + 1]);
      let ri = pass === 2 ? 0 : fitRi(cx, cy, riBase(sww), pass === 1);
      if (pass < 2 && (!ri || ri < 1.2 * sww)) continue;
      if (pass === 2) ri = lens.Ri;   // tight layout: the lens keeps orbiting where it fits; the match still plays
      dbg.feas++;
      if (!still) {
        if (pass === 0 && prevBeat && Math.hypot(cx - prevBeat.cx, cy - prevBeat.cy) < 100) continue;
        if (prevPrev && prevPrev.a === i && pass < 2) continue;
        if (prevBeat && prevBeat.a === i) continue;
        if (pass === 0 && recent.some((r) => Math.abs(r - i) <= 1)) continue;   // spread beats over the room
        if (pass === 0 && !segClear(L.x, L.y, cx, cy, ri * 0.56)) { dbg.seg++; continue; }
      }
      const rmax = rippleMax(cx, cy);
      if (rmax < (pass === 2 ? 30 : pass === 1 ? 1.03 * ri + 4 : 1.15 * ri + 8)) { dbg.ripple++; continue; }
      const ext = { l: 1.15 * ri + 5, r: 1.44 * ri + 5, t: 1.15 * ri + 5, b: 1.44 * ri + 5 };
      const tp = pass === 2 ? nearestFree(cx, cy, bw, bh, { l: 20, r: 20, t: 20, b: 20 }) : (placeBox(cx, cy, bw, bh, ext, beatNo) || (pass ? nearestFree(cx, cy, bw, bh, ext) : null));
      if (!tp) { dbg.toast++; continue; }
      return { a: i, b: i + 1, la: room.label(i), lb: room.label(i + 1), cx, cy, rmax, ri, lr: 2.3 * sww, fmt, time: slot[0], slot, tx: tp[0], ty: tp[1], bw, bh, matchT: 0, settleT: 0, sww, noLens: pass === 2 };
    }
    return null;
  }

  function startMatch(t) {
    beat.matchT = t; phase = 'hold'; phaseT = t;
    active.add(beat.a); active.add(beat.b);
    showToast(beat); setPhone(beat);
    if (phone) phone.classList.add('is-ringing');
    ringUntil = t + 4; toastUntil = t + 4.4;
  }
  function endMatch(t) {
    active.add(beat.a); active.add(beat.b);
    hideToast(); if (phone) phone.classList.remove('is-ringing');
    prevPrev = prevBeat; prevBeat = beat; recent.push(beat.a); if (recent.length > 5) recent.shift(); usedAt.set(beat.a, beatNo); beat = null; beatNo++;
    phase = 'scan'; phaseT = t; nextBeat = t + 0.8; scan.ki = -1; lens.pulse = 1;
  }

  /* ---------- lens motion ---------- */
  function damp(cur, vel, target, st, dt) {
    const om = 2 / st, x = om * dt, e = 1 / (1 + x + 0.48 * x * x + 0.235 * x * x * x);
    const ch = cur - target, tmp = (vel + om * ch) * dt;
    return [target + (ch + tmp) * e, (vel - om * tmp) * e];
  }
  function scanTarget(dt) {
    const rows = [];
    runs.forEach((r, k) => { if (r.length > 5) rows.push(k); });
    if (!rows.length) { scanRi = 40; return [anchor[0] + Math.cos(curT * 0.7) * 26, anchor[1] + Math.sin(curT * 0.9) * 16]; }
    if (scan.ki < 0) {
      let bi = 0, bd = 1e9;
      rows.forEach((k, i) => { const d = Math.abs(room.sy[runs[k][0]] - L.y); if (d < bd) { bd = d; bi = i; } });
      scan.ki = bi; const r = runs[rows[bi]];
      let bp = 0, pd = 1e9; r.forEach((s, i) => { const d = Math.abs(room.sx[s] - L.x); if (d < pd) { pd = d; bp = i; } });
      scan.pos = bp; scan.dir = bp < r.length / 2 ? 1 : -1;
    }
    scan.ki = clamp(scan.ki, 0, rows.length - 1);
    let r = runs[rows[scan.ki]];
    scan.pos = clamp(scan.pos + scan.dir * 4.2 * dt, -1, r.length);
    if (scan.pos > r.length - 1 || scan.pos < 0) {
      scan.pos = clamp(scan.pos, 0, r.length - 1); scan.dir = -scan.dir;
      if (rows.length < 2) scan.kd = 0;
      else {
        if (!scan.kd) scan.kd = 1;
        if (scan.ki + scan.kd < 0 || scan.ki + scan.kd >= rows.length) scan.kd = -scan.kd;
      }
      const nr = runs[rows[clamp(scan.ki + scan.kd, 0, rows.length - 1)]] || r;
      let bp = 0, pd = 1e9; const sx = room.sx[r[Math.round(scan.pos)]];
      nr.forEach((s, i) => { const d = Math.abs(room.sx[s] - sx); if (d < pd) { pd = d; bp = i; } });
      scan.ki = clamp(scan.ki + scan.kd, 0, rows.length - 1); scan.pos = bp; r = nr;
      scan.dir = bp < r.length / 2 ? 1 : -1;
    }
    const i0 = Math.floor(scan.pos), i1 = Math.min(r.length - 1, i0 + 1), f = scan.pos - i0;
    const tx = room.sx[r[i0]] * (1 - f) + room.sx[r[i1]] * f, ty = room.sy[r[i0]] * (1 - f) + room.sy[r[i1]] * f;
    scanSw = room.sw[r[i0]];
    const base = riBase(room.sw[r[i0]]);
    scanRi = fitRi(tx, ty, base) || base * 0.5;
    return [tx, ty];
  }

  const orbit = () => [anchor[0] + Math.cos(curT * 0.7) * 26, anchor[1] + Math.sin(curT * 0.9) * 16];
  function update(t, dt) {
    if (forceNext && phase === 'scan') { nextBeat = t; forceNext = false; }
    let target, st = 0.75;
    lens.pulse = 1;
    if (phase === 'scan') {
      target = scanTarget(dt);
      if (t >= nextBeat) {
        const b = pickPair(false);
        if (b) { beat = b; phase = 'approach'; phaseT = t; }
        else nextBeat = t + 0.6;
        toast.innerHTML = '';
      }
    } else if (phase === 'approach') {
      target = beat.noLens ? orbit() : [beat.cx, beat.cy]; st = 0.5;
      const sp = Math.hypot(L.vx, L.vy);
      if (beat.noLens ? t - phaseT > 0.8 : (Math.hypot(L.x - target[0], L.y - target[1]) < 2 && sp < 14 && t - phaseT > 0.7) || t - phaseT > 2.8) { phase = 'focus'; beat.settleT = t; }
    } else if (phase === 'focus') {
      // settle, hold ~250 ms, then a subtle focus pulse (1 > 1.04 > 1) before the flip
      target = beat.noLens ? orbit() : [beat.cx, beat.cy]; st = 0.35;
      const f = (t - beat.settleT - 0.25) / 0.45;
      lens.pulse = 1 + 0.04 * Math.sin(Math.PI * clamp(f, 0, 1));
      if (t - beat.settleT >= 0.7) startMatch(t);
    } else {
      target = beat.noLens ? orbit() : [beat.cx + Math.sin(t * 1.3) * 1.2, beat.cy + Math.cos(t * 1.7) * 1.2]; st = 0.35;
      if (t > toastUntil && toast.classList.contains('is-on')) hideToast();
      if (t > ringUntil && phone && phone.classList.contains('is-ringing')) phone.classList.remove('is-ringing');
      if (t - phaseT > 5.2) endMatch(t);
    }
    const tri = phase === 'scan' ? scanRi : beat.ri;
    setRi(lens.Ri + (tri - lens.Ri) * (1 - Math.exp(-dt * (tri < lens.Ri ? 9 : 3))));
    const tz = phase === 'scan' ? zoomFor(lens.Ri, scanSw) : zoomFor(beat.ri, beat.sww || scanSw);
    zoomCur += (tz - zoomCur) * (1 - Math.exp(-dt * 4));
    let r = damp(L.x, L.vx, target[0], st, dt); L.x = r[0]; L.vx = r[1];
    r = damp(L.y, L.vy, target[1], st, dt); L.y = r[0]; L.vy = r[1];
    [lp.x, lp.y] = clampLens(L.x, L.y);

    for (const i of active) {
      const on = beat && (i === beat.a || i === beat.b) && phase === 'hold' && t >= beat.matchT;
      mt[i] = clamp(mt[i] + (on ? 1 : -1) * dt / (on ? 0.22 : 0.6), 0, 1);
      if (!on && mt[i] === 0 && !(beat && (i === beat.a || i === beat.b))) active.delete(i);
    }
    const k = 1 - Math.exp(-dt * 9);
    if (ptr.in) { pool.x += (ptr.x - pool.x) * k; pool.y += (ptr.y - pool.y) * k; pool.a += (1 - pool.a) * k; } else pool.a += (0 - pool.a) * k;
    for (const m of motes) { m.x += m.vx * dt; m.y += m.vy * dt; if (m.y > 1) { m.y = 0; m.x = Math.random(); } if (m.x < 0 || m.x > 1) m.x = Math.random(); }
  }

  /* ---------- drawing ---------- */
  /** Local light pool lifted by the match: 0..1 */
  function liftEnv(t, still) {
    if (!beat || phase !== 'hold') return 0;
    if (still) return 0.7;
    const age = t - beat.matchT;
    return smooth(0, 0.18, age) * (0.3 + 0.7 * Math.exp(-age * 1.3));
  }
  let lift = 0, LZ = null, recLens = false, lrec = [], order = 0;
  let zoomCur = 1.6;
  const zoomFor = (ri, sww) => clamp(0.81 * ri / sww, 1.1, 1.6);   // keep the whole pair inside the glass
  let recent = [], scanSw = 22;
  const usedAt = new Map();
  function seat(c, i, x, y, w, h, a, t, set) {
    const spr = set[room.rowOf[i]], m = mt[i], rc = room.rc[i], rs = room.rs[i];
    if (LZ && recLens) { const gs = Math.min(w / 20, h / 18); lrec.push({ x, y, w: 20 * gs, h: 18 * gs, s: m > 0.005 ? 'matched' : want[i] ? 'wanted' : room.free[i] ? 'free' : 'booked', o: order++ }); }
    const top = y - h / 2;
    if (m > 0.005) {
      let pop = 1;
      if (beat && (i === beat.a || i === beat.b)) pop = 1 + 0.22 * Math.sin(Math.PI * clamp((t - beat.matchT) / 0.5, 0, 1));
      if (m < 0.995) { c.globalAlpha = a * (1 - m); blit(c, spr, spr.booked, x, top, w, h, rc, rs); }
      c.globalAlpha = m; blit(c, spr, spr.matched, x, y - (h * pop) / 2, w * pop, h * pop, rc, rs);
      return;
    }
    c.globalAlpha = a;
    const img = want[i] ? spr.wanted : room.free[i] ? spr.free : spr.booked;
    blit(c, spr, img, x, top, w, h, rc, rs);
    const rf = rimF[i];
    if (rf > 0.04) { c.globalAlpha = a * rf; blit(c, spr, spr.rim, x, top, w, h, rc, rs); }
    const px = LZ ? LZ.x + (x - LZ.x) / LZ.m : x, py = LZ ? LZ.y + (y - LZ.y) / LZ.m : y;
    let pf = 0;
    if (pool.a > 0.02) pf = pool.a * Math.max(0, 1 - Math.hypot(px - pool.x, py - pool.y) / (mobile ? 90 : 170)) ** 2;
    if (hover === i) pf = Math.max(pf, 0.9);
    if (lift > 0.01) pf = Math.max(pf, lift * Math.max(0, 1 - Math.hypot(px - beat.cx, py - beat.cy) / beat.lr) ** 1.5);
    if (pf > 0.04) { c.globalAlpha = a * Math.min(1, pf) * (room.free[i] ? 0.9 : 0.75); blit(c, spr, spr.lit, x, top, w, h, rc, rs); }
  }

  function ripples(t) {
    if (!beat || phase !== 'hold') return [];
    const out = [];
    for (const delay of [0, 0.3]) {
      const p = (t - beat.matchT - delay) / 1.7;
      if (p < 0 || p >= 1) continue;
      const e = 1 - (1 - p) * (1 - p) * (1 - p), r0 = Math.min(lens.Ro * 0.9, beat.rmax * 0.6);
      out.push({ p, r: r0 + (beat.rmax - r0) * e, a: (1 - p) * (1 - p) * (delay ? 0.6 : 1) });
    }
    return out;
  }

  function draw(t, still) {
    const c = ctx;
    c.setTransform(dpr, 0, 0, dpr, 0, 0); c.clearRect(0, 0, W, H);
    c.drawImage(bk.back, 0, 0, W, H);
    c.globalAlpha = still ? 1 : 0.9 + 0.1 * Math.sin(t * 0.9);
    c.drawImage(bk.light, 0, 0, W, H); c.globalAlpha = 1;
    strokeScreenEdge(c, pal, room);
    if (!still && pool.a > 0.02) {
      const R = mobile ? 100 : 190;
      c.globalCompositeOperation = 'lighter'; c.globalAlpha = pool.a;
      c.drawImage(poolSpr, pool.x - R, pool.y - R, R * 2, R * 2);
      c.globalAlpha = 1; c.globalCompositeOperation = 'source-over';
    }
    lift = liftEnv(t, still);
    const pulse = lens.pulse || 1;
    const lx = lp.x, ly = lp.y, Ri = lens.Ri;
    const { sx, sy, sw, sh, rowOf } = room;
    for (let pass = 0; pass < 2; pass++) {   // matched and wanted seats last, so the highlighted pair is always on top
      for (let i = 0; i < room.N; i++) {
        if ((mt[i] > 0.005 || want[i] === 1) !== (pass === 1)) continue;
        const a = alpha[i] * rowAlpha[rowOf[i]];
        if (a < 0.02) continue;
        const x = sx[i], y = sy[i];
        if (x < -40 || x > W + 40 || y < -20 || y > H + 60) continue;
        seat(c, i, x, y, sw[i], sh[i], a, t, sprites);
      }
    }
    // mint bloom around the pair
    if (beat && phase === 'hold') {
      const age = t - beat.matchT, env = still ? 0.8 : smooth(0, 0.12, age) * (0.35 + 0.65 * Math.exp(-Math.max(0, age) * 1.1));
      const R = Math.min(beat.rmax, beat.ri * 2.3);
      if (env > 0.01) {
        c.globalCompositeOperation = 'lighter'; c.globalAlpha = Math.min(1, env);
        c.drawImage(bloomSpr, beat.cx - R, beat.cy - R, R * 2, R * 2);
        if (!still && age < 0.5) { c.globalAlpha = (1 - age / 0.5) * 0.8; c.drawImage(bloomSpr, beat.cx - R * 0.6, beat.cy - R * 0.6, R * 1.2, R * 1.2); }
        c.globalAlpha = 1; c.globalCompositeOperation = 'source-over';
      }
    }
    // lens interior: opaque glass, one uniform zoom about the lens centre (position and size scale together)
    const Rp = Ri * pulse, m = zoomCur, Rs_ = Rp / m;
    c.save(); c.beginPath(); c.arc(lx, ly, Rp, 0, TAU); c.clip();
    c.fillStyle = rgba(pal.bg); c.fillRect(lx - Rp, ly - Rp, Rp * 2, Rp * 2);
    const mag = (layer, al) => {   // magnified copy of a backdrop layer, so nothing from the base seats shows through
      const x0 = Math.max(0, lx - Rs_), y0 = Math.max(0, ly - Rs_), x1 = Math.min(W, lx + Rs_), y1 = Math.min(H, ly + Rs_);
      if (x1 <= x0 || y1 <= y0) return;
      c.globalAlpha = al; c.drawImage(layer, x0, y0, x1 - x0, y1 - y0, lx + (x0 - lx) * m, ly + (y0 - ly) * m, (x1 - x0) * m, (y1 - y0) * m);
    };
    mag(bk.back, 1); mag(bk.light, still ? 1 : 0.9 + 0.1 * Math.sin(t * 0.9));
    if (beat && phase === 'hold') {
      const age = t - beat.matchT, env = still ? 0.8 : smooth(0, 0.12, age) * (0.35 + 0.65 * Math.exp(-Math.max(0, age) * 1.1));
      const R = Math.min(beat.rmax, beat.ri * 2.3) * m;
      c.globalCompositeOperation = 'lighter'; c.globalAlpha = Math.min(1, env) * 0.7;
      c.drawImage(bloomSpr, lx + (beat.cx - lx) * m - R, ly + (beat.cy - ly) * m - R, R * 2, R * 2);
      c.globalCompositeOperation = 'source-over';
    }
    c.globalAlpha = 1;
    LZ = { x: lx, y: ly, m }; order = 0; if (recLens) lrec.length = 0;
    for (let pass = 0; pass < 2; pass++) {
      for (let i = 0; i < room.N; i++) {
        if ((mt[i] > 0.005 || want[i] === 1) !== (pass === 1)) continue;
        const a = alpha[i] * rowAlpha[rowOf[i]];
        if (a < 0.02) continue;
        const dx = sx[i] - lx, dy = sy[i] - ly;
        if (Math.abs(dx) > Rs_ + sw[i] || Math.abs(dy) > Rs_ + sh[i]) continue;
        seat(c, i, lx + dx * m, ly + dy * m, sw[i] * m, sh[i] * m, a, t, lensSprites);
      }
    }
    LZ = null;
    c.restore();
    c.globalAlpha = 1;
    const kk = Rp / G_S;
    c.drawImage(lensSpr, lx - lens.ox * kk, ly - lens.oy * kk, (lensSpr.width / dpr) * kk, (lensSpr.height / dpr) * kk);
    // two staggered ripple rings
    let rps = ripples(still ? 0 : t);
    if (still && beat) rps = [{ p: 0.45, r: Math.min(lens.Ro * 0.9, beat.rmax * 0.6) + (beat.rmax - Math.min(lens.Ro * 0.9, beat.rmax * 0.6)) * 0.8, a: 0.4 }];
    for (const rp of rps) {
      c.strokeStyle = rgba(pal.ripple, rp.a * 0.9); c.lineWidth = 2.2;
      c.beginPath(); c.arc(beat.cx, beat.cy, rp.r, 0, TAU); c.stroke();
      c.strokeStyle = rgba(pal.ripple, rp.a * 0.35); c.lineWidth = 1;
      c.beginPath(); c.arc(beat.cx, beat.cy, rp.r * 0.82, 0, TAU); c.stroke();
    }
    // dust
    if (!still) {
      c.globalCompositeOperation = 'lighter';
      for (const m of motes) {
        const half = cone.topHalf + (cone.botHalf - cone.topHalf) * m.y, ux = m.x * 2 - 1;
        const x = room.cx + ux * half + Math.sin(t * 0.3 + m.ph) * 6, y = cone.y0 + m.y * (cone.y1 - cone.y0) + Math.cos(t * 0.25 + m.ph) * 4;
        const a = Math.sin(Math.PI * m.y) * (1 - ux * ux) * (0.35 + 0.35 * Math.sin(t * 0.8 + m.ph));
        if (a < 0.03) continue;
        const bx = { x0: x - 4, y0: y - 4, x1: x + 4, y1: y + 4 };
        if (hitsAvoid(bx)) continue;
        c.globalAlpha = a; c.drawImage(dustSpr, x - m.s, y - m.s, m.s * 2, m.s * 2);
      }
      c.globalAlpha = 1; c.globalCompositeOperation = 'source-over';
    }
  }

  function scrollFx() {
    const p = paused ? 0 : clamp(window.scrollY / (H * 0.9), 0, 1);
    if (Math.abs(p - scrollP) < 0.002) return;
    scrollP = p;
    stage.style.transform = p ? `perspective(1400px) rotateX(${(p * 25).toFixed(2)}deg) scale(${(1 - 0.07 * p).toFixed(4)})` : '';
    stage.style.opacity = p ? (1 - 0.6 * p).toFixed(3) : '';
  }

  function tick(t, dt) {
    curT = t;
    if (wantRelayout) { wantRelayout = false; nextBeat = t + 2.4; phaseT = t; }
    update(t, dt); draw(t, false); scrollFx();
  }

  /* ---------- still frame ---------- */
  function renderStill() {
    if (!room) return;
    toast.innerHTML = ''; hideToast();
    const b = pickPair(true);
    active.clear(); mt.fill(0);
    beat = b; phase = 'hold';
    if (b) {
      b.matchT = -1; mt[b.a] = mt[b.b] = 1;
      L.x = lp.x = b.cx; L.y = lp.y = b.cy; L.vx = L.vy = 0; setRi(b.ri); zoomCur = zoomFor(b.ri, b.sww);
      showToast(b); setPhone(b);
      if (phone) phone.classList.add('is-ringing');
    }
    pool.a = 0; scrollFx();
    draw(0, true);
  }

  /* ---------- run control ---------- */
  function sync() {
    const want = visible && !paused;
    if (want && !running) running = addTask(tick);
    else if (!want && running) { running(); running = null; }
  }
  function applyPause(p) {
    paused = p;
    if (p) { sync(); renderStill(); } else {
      beat = prevBeat = prevPrev = null; active.clear(); mt.fill(0); hideToast();
      if (phone) phone.classList.remove('is-ringing');
      phase = 'scan'; nextBeat = curT + 1.2; scan.ki = -1; scrollP = -1;
      sync();
    }
  }
  onMotionChange(applyPause);
  new IntersectionObserver((es) => { visible = es[es.length - 1].isIntersecting; sync(); }, { threshold: 0 }).observe(hero);
  addEventListener('scroll', () => { if (!running) scrollFx(); }, { passive: true });

  let rt = 0;
  const relayout = () => { clearTimeout(rt); rt = setTimeout(() => { layout(); if (!paused) sync(); }, 80); };
  new ResizeObserver(relayout).observe(hero);
  if (content) new ResizeObserver(relayout).observe(content);
  document.fonts && document.fonts.ready.then(relayout);

  /* ---------- pointer ---------- */
  function toLocal(e) { const r = hero.getBoundingClientRect(); return [e.clientX - r.left, e.clientY - r.top]; }
  function pick(x, y) {
    const { sx, sy, sw, sh } = room, pad = mobile ? 5 : 2;
    let px = x, py = y, pd = pad;
    if (Math.hypot(x - lp.x, y - lp.y) < lens.Ri * (lens.pulse || 1)) { px = lp.x + (x - lp.x) / zoomCur; py = lp.y + (y - lp.y) / zoomCur; pd = pad / zoomCur; }   // same inverse mapping as the glass
    for (let i = room.N - 1; i >= 0; i--) {
      if (alpha[i] < 0.5) continue;
      const cx = sx[i], cy = sy[i];
      if (Math.abs(px - cx) > 60 || Math.abs(py - cy) > 60) continue;
      if (Math.abs(px - cx) <= sw[i] / 2 + pd && Math.abs(py - cy) <= sh[i] / 2 + pd) return i;
    }
    return -1;
  }
  hero.addEventListener('pointermove', (e) => {
    if (e.pointerType === 'touch') return;
    [ptr.x, ptr.y] = toLocal(e);
    if (!ptr.in) { pool.x = ptr.x; pool.y = ptr.y; }
    ptr.in = !paused;
    const i = room ? pick(ptr.x, ptr.y) : -1;
    hover = i >= 0 && room.free[i] && mt[i] === 0 ? i : -1;
    hero.style.cursor = hover >= 0 ? 'pointer' : '';
    if (paused && room) draw(0, true);
  });
  hero.addEventListener('pointerleave', () => { ptr.in = false; hover = -1; hero.style.cursor = ''; });
  hero.addEventListener('click', (e) => {
    if (!room || e.target.closest('a,button,.nav')) return;
    const [x, y] = toLocal(e), i = pick(x, y);
    if (i < 0 || !room.free[i] || mt[i] > 0) return;
    want[i] = want[i] ? 0 : 1;
    updateChip();
    if (paused) draw(0, true);
  });

  /* ---------- test hook ---------- */
  const R = (r, kind, o) => ({ kind, x: r.x0 + o.left, y: r.y0 + o.top, w: r.x1 - r.x0, h: r.y1 - r.y0 });
  window.__seatcueHero = {
    clearRects() { const o = hero.getBoundingClientRect(); return clearZ.map((z) => R(z, z.kind, { left: o.left, top: o.top })); },
    decorRects() {
      if (!room) return [];
      const o = hero.getBoundingClientRect(), out = [], q = { left: o.left, top: o.top };
      for (let i = 0; i < room.N; i++) {
        const a = alpha[i] * rowAlpha[room.rowOf[i]];
        if (a < 0.04 || Math.hypot(room.sx[i] - lp.x, room.sy[i] - lp.y) < lens.Ri) continue;
        const x = room.sx[i], y = room.sy[i];
        if (x < -20 || x > W + 20 || y < -20 || y > H + 20) continue;
        out.push(R({ x0: x - room.sw[i] / 2, y0: y - room.sh[i] / 2, x1: x + room.sw[i] / 2, y1: y + room.sh[i] / 2 }, 'seat', q));
      }
      const g = lens.Ri * (lens.pulse || 1);
      out.push(R({ x0: lp.x - 1.15 * g, y0: lp.y - 1.15 * g, x1: lp.x + 1.15 * g, y1: lp.y + 1.15 * g }, 'lens-ring', q));
      out.push(R({ x0: lp.x + 0.72 * g, y0: lp.y + 0.72 * g, x1: lp.x + 1.39 * g, y1: lp.y + 1.39 * g }, 'lens-grip', q));
      for (const rp of ripples(curT)) out.push(R({ x0: beat.cx - rp.r - 1.5, y0: beat.cy - rp.r - 1.5, x1: beat.cx + rp.r + 1.5, y1: beat.cy + rp.r + 1.5 }, 'ripple', q));
      if (toast.classList.contains('is-on') && beat) out.push(R({ x0: beat.tx, y0: beat.ty, x1: beat.tx + toast.offsetWidth, y1: beat.ty + toast.offsetHeight }, 'toast', q));
      if (chip.classList.contains('is-on') && chip._r) out.push(R(chip._r, 'chip', q));
      return out;
    },
    /** Magnified seat boxes inside the glass (viewport coords) with state and draw order. Recording starts on first call. */
    lensSeatRects() { if (!recLens) { recLens = true; if (paused && room) draw(0, true); } const o = hero.getBoundingClientRect(); return lrec.map((r) => ({ kind: 'lens-seat', s: r.s, o: r.o, x: r.x - r.w / 2 + o.left, y: r.y - r.h / 2 + o.top, w: r.w, h: r.h })); },
    screenRect() { const o = hero.getBoundingClientRect(); return { x: scrRect.x0 + o.left, y: scrRect.y0 + o.top, w: scrRect.x1 - scrRect.x0, h: scrRect.y1 - scrRect.y0, glow: GLOW }; },
    forceBeat() { if (paused) renderStill(); else forceNext = true; },
    state() { return { mt: beat && [mt[beat.a], mt[beat.b], room.sx[beat.a] | 0, room.sy[beat.a] | 0, lp.x | 0, lp.y | 0], dbg, phase, paused, beat: beat && { a: beat.la, b: beat.lb, noLens: beat.noLens, ri: beat.ri | 0 }, rows: room && room.K, seats: room && room.N }; },
  };

  layout();
  sync();
}
