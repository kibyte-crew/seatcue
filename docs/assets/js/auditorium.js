// Shared 3D room for the hero and the finale: geometry, projection, seat sprites,
// backdrop layers. All colours come from CSS custom properties (tokens.css) via readPalette().

const clamp = (v, a, b) => (v < a ? a : v > b ? b : v);
export const smooth = (a, b, x) => { const t = clamp((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); };

/* ---------- palette ---------- */
const TOKENS = {
  ink: '--ink', mint: '--mint', lilac: '--lilac', bg: '--bg', bgDeep: '--bg-deep', amber: '--amber',
  seatFree: '--seat-free-stroke', seatBooked: '--seat-booked-fill', wantedFill: '--seat-wanted-fill',
  wantedStroke: '--seat-wanted-stroke', matched: '--seat-matched-fill',
  screenEdge: '--hero-screen-edge', screenA: '--hero-screen-a', screenB: '--hero-screen-b',
  coneA: '--hero-cone-a', coneB: '--hero-cone-b', tread: '--hero-tread', dust: '--hero-dust',
  pool: '--hero-pool', ripple: '--hero-ripple', freeFill: '--hero-seat-free-fill',
  strike: '--hero-seat-booked-strike', detail: '--hero-seat-detail', lens: '--hero-lens',
  glint: '--hero-lens-glint', fringeA: '--hero-lens-fringe-a', fringeB: '--hero-lens-fringe-b',
  shade: '--hero-lens-shade', exit: '--hero-exit',
};
let pc;
function parse(str) {
  pc = pc || document.createElement('canvas').getContext('2d');
  pc.fillStyle = '#000';
  pc.fillStyle = (str || '').trim() || '#000';
  const v = pc.fillStyle;
  if (v[0] === '#') return [parseInt(v.slice(1, 3), 16), parseInt(v.slice(3, 5), 16), parseInt(v.slice(5, 7), 16), 1];
  const m = v.match(/[\d.]+/g).map(Number);
  return [m[0], m[1], m[2], m.length > 3 ? m[3] : 1];
}
export function readPalette() {
  const cs = getComputedStyle(document.documentElement);
  const p = {};
  for (const k in TOKENS) p[k] = parse(cs.getPropertyValue(TOKENS[k]));
  return p;
}
/** CSS colour string from a parsed colour, multiplying its own alpha by a. */
export const rgba = (c, a = 1) => `rgba(${c[0]},${c[1]},${c[2]},${(c[3] * a).toFixed(3)})`;

/* ---------- noise (seat clusters) ---------- */
function hash(i, j, s) {
  let h = Math.imul(i, 374761393) ^ Math.imul(j, 668265263) ^ Math.imul(s, 2147483647);
  h = Math.imul(h ^ (h >>> 13), 1274126177);
  return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
}
function vnoise(x, y, s) {
  const xi = Math.floor(x), yi = Math.floor(y), xf = x - xi, yf = y - yi;
  const u = xf * xf * (3 - 2 * xf), v = yf * yf * (3 - 2 * yf);
  const a = hash(xi, yi, s), b = hash(xi + 1, yi, s), c = hash(xi, yi + 1, s), d = hash(xi + 1, yi + 1, s);
  return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
}

/* ---------- room ---------- */
export const GLOW = 46; // px the screen's upward glow reaches above the arc
const LETTERS = 'ABCDEFGHIJKLMNOP';

/**
 * o: { rows, cx, screenW, screenTop, bottom, wide, seed }
 * Rows are concentric circles (stepped tiers) about the same centre as the screen arc.
 * Camera sits at the back, raised; camera height is solved so the last row lands on `bottom`.
 */
export function buildRoom(o) {
  const K = o.rows, wide = !!o.wide, seed = o.seed || 7;
  const Rs = clamp(o.screenW / 36, 6.5, 24), phiS = wide ? 0.9 : 0.74, gap = wide ? 2.6 : 3.4, DR = wide ? 1.7 : 2.0;
  const SW = 0.8, P = SW * 1.08, SH = 0.84, AIS = 1.7, STEP = wide ? 0.2 : 0.24;
  const a = wide ? 1.05 : o.half || 0.78;
  const r0 = Rs + gap, rmax = r0 + (K - 1) * DR;
  const wallX = 1.1 * Rs * Math.sin(phiS);   // side walls ~10% beyond the screen ends
  const scrY0 = 1.2, scrY1 = scrY0 + Rs * (wide ? 0.16 : 0.145);
  let camZ = -rmax - 13;

  // seat list
  const rowsMeta = [], S_k = [], S_num = [], S_blk = [], S_th = [], S_r = [];
  for (let k = 0; k < K; k++) {
    const r = r0 + k * DR;
    const tm = Math.min(a, Math.asin(Math.min(1, (wallX - 0.7) / r)));
    const n = Math.max(6, Math.floor((2 * tm * r - 2 * AIS) / P));
    const b1 = Math.round(n * 0.28), sizes = [b1, n - 2 * b1, b1];
    let s = -(n * P + 2 * AIS) / 2, num = 0, start = S_k.length;
    for (let blk = 0; blk < 3; blk++) {
      for (let m = 0; m < sizes[blk]; m++) {
        s += P / 2;
        S_k.push(k); S_num.push(++num); S_blk.push(blk); S_th.push(s / r); S_r.push(r);
        s += P / 2;
      }
      if (blk < 2) s += AIS;
    }
    rowsMeta.push({ k, letter: LETTERS[k], r, start, end: S_k.length, y: k * STEP });
  }
  const N = S_k.length;

  // camera: pitch aims at the middle of the rows; f=1 normalised coordinates
  function norm(x, y, z, camY, pitch) {
    const dy = y - camY, dz = z - camZ, sp = Math.sin(pitch), cp = Math.cos(pitch);
    const zc = -dy * sp + dz * cp, yc = dy * cp + dz * sp;
    return [x / zc, yc / zc, zc];
  }
  const scr = [];
  const M = 56;
  for (let i = 0; i <= M; i++) {
    const f = -phiS + (2 * phiS * i) / M;
    scr.push([Rs * Math.sin(f), -Rs * Math.cos(f)]);
  }
  const lastRow = rowsMeta[K - 1];
  const aimZ = -(r0 + rmax) / 2;
  const lastPts = [];
  for (let i = lastRow.start; i < lastRow.end; i += 2) lastPts.push([lastRow.r * Math.sin(S_th[i]), -lastRow.r * Math.cos(S_th[i])]);
  const elev = o.elev || 0.75;
  let lo = 2, hi = 120, camY = 20, S = 1, ty = 0, pitch = 0.5;
  for (let it = 0; it < 40; it++) {
    const D = (lo + hi) / 2;
    camZ = -rmax - D;
    const dist = aimZ - camZ;
    camY = 1.5 + dist * Math.tan(elev);
    pitch = elev;
    let nx0 = 1e9, nx1 = -1e9, ny0 = 1e9;
    for (const [x, z] of scr) {
      const q = norm(x, scrY1, z, camY, pitch);
      nx0 = Math.min(nx0, q[0]); nx1 = Math.max(nx1, q[0]); ny0 = Math.min(ny0, -q[1]);
    }
    S = o.screenW / (nx1 - nx0);
    ty = o.screenTop - S * ny0;
    let by = -1e9;
    for (const [x, z] of lastPts) by = Math.max(by, ty - S * norm(x, lastRow.y, z, camY, pitch)[1]);
    if (by < o.bottom) hi = D; else lo = D;
  }
  const proj = (x, y, z) => { const q = norm(x, y, z, camY, pitch); return [o.cx + S * q[0], ty - S * q[1], q[2]]; };

  // seats
  const sx = new Float32Array(N), sy = new Float32Array(N), sw = new Float32Array(N), sh = new Float32Array(N);
  const rc = new Float32Array(N).fill(1), rs = new Float32Array(N);
  const free = new Uint8Array(N), rowOf = new Uint8Array(N), numOf = new Uint8Array(N), blkOf = new Uint8Array(N);
  for (let i = 0; i < N; i++) {
    const k = S_k[i], r = S_r[i], th = S_th[i], y = rowsMeta[k].y;
    const x = r * Math.sin(th), z = -r * Math.cos(th);
    const b = proj(x, y, z), t = proj(x, y + SH, z);
    const vx = x, vz = z - camZ, vl = Math.hypot(vx, vz);
    const fore = Math.max(0.88, Math.abs((-x * Math.sin(th) + vz * Math.cos(th)) / vl));
    sw[i] = (S * SW / b[2]) * fore;
    sh[i] = b[1] - t[1];
    sx[i] = b[0];
    sy[i] = t[1] + sh[i] / 2;
    const q0 = proj((r * Math.sin(th - 0.02)), y, -r * Math.cos(th - 0.02)), q1 = proj(r * Math.sin(th + 0.02), y, -r * Math.cos(th + 0.02));
    const ang = clamp(Math.atan2(q1[1] - q0[1], q1[0] - q0[0]), -0.1396, 0.1396);
    rc[i] = Math.cos(ang); rs[i] = Math.sin(ang);
    rowOf[i] = k; numOf[i] = S_num[i]; blkOf[i] = S_blk[i];
    const score = 0.65 * vnoise(S_num[i] * 0.33, k * 0.8, seed) + 0.35 * hash(S_num[i], k, seed);
    free[i] = score > 0.6 ? 1 : 0;
  }
  // Where a row runs steeply on screen, neighbours would touch: shrink such seats uniformly (aspect kept) until their boxes clear.
  const fs = new Float32Array(N).fill(1);
  for (let i = 0; i + 1 < N; i++) {
    if (S_k[i] !== S_k[i + 1] || S_blk[i] !== S_blk[i + 1]) continue;
    const dx = Math.abs(sx[i + 1] - sx[i]), dy = Math.abs(sy[i + 1] - sy[i]);
    const w = Math.max(sw[i], sw[i + 1]), h = Math.max(sh[i], sh[i + 1]);
    const f = clamp(Math.max(dx / w, dy / h) / 1.03, 0.7, 1);
    fs[i] = Math.min(fs[i], f); fs[i + 1] = Math.min(fs[i + 1], f);
  }
  for (let i = 0; i < N; i++) { sw[i] *= fs[i]; sh[i] *= fs[i]; }
  for (const rm of rowsMeta) {
    let w = 0, h = 0;
    for (let i = rm.start; i < rm.end; i++) { w += sw[i]; h += sh[i]; }
    rm.w = w / (rm.end - rm.start); rm.h = h / (rm.end - rm.start);
  }

  // floor treads + aisles (projected polylines)
  const treads = [], aisles = [];
  const arcPts = (r, y, t0, t1, n) => {
    const out = [];
    for (let i = 0; i <= n; i++) { const t = t0 + ((t1 - t0) * i) / n; const p = proj(r * Math.sin(t), y, -r * Math.cos(t)); out.push(p[0], p[1]); }
    return out;
  };
  for (const rm of rowsMeta) {
    const th = Math.min(a, Math.asin(Math.min(1, (wallX - 0.5) / rm.r))) + 0.04;
    treads.push({ front: arcPts(rm.r - DR / 2, rm.y, -th, th, 28), back: arcPts(rm.r + DR / 2, rm.y, -th, th, 28) });
    const al = [];
    for (let i = rm.start + 1; i < rm.end; i++) {
      if (blkOf[i] !== blkOf[i - 1]) {
        const t0 = S_th[i - 1] + P / 2 / rm.r, t1 = S_th[i] - P / 2 / rm.r;
        const f0 = proj((rm.r - DR / 2) * Math.sin(t0), rm.y, -(rm.r - DR / 2) * Math.cos(t0));
        const f1 = proj((rm.r - DR / 2) * Math.sin(t1), rm.y, -(rm.r - DR / 2) * Math.cos(t1));
        const b1 = proj((rm.r + DR / 2) * Math.sin(t1), rm.y, -(rm.r + DR / 2) * Math.cos(t1));
        const b0 = proj((rm.r + DR / 2) * Math.sin(t0), rm.y, -(rm.r + DR / 2) * Math.cos(t0));
        al.push([f0[0], f0[1], f1[0], f1[1], b1[0], b1[1], b0[0], b0[1]]);
      }
    }
    aisles.push(al);
  }

  // screen outline (projected)
  const top = [], bot = [];
  let bx0 = 1e9, bx1 = -1e9, by0 = 1e9, by1 = -1e9;
  for (const [x, z] of scr) {
    const t = proj(x, scrY1, z), b = proj(x, scrY0, z);
    top.push(t[0], t[1]); bot.push(b[0], b[1]);
    bx0 = Math.min(bx0, t[0], b[0]); bx1 = Math.max(bx1, t[0], b[0]);
    by0 = Math.min(by0, t[1]); by1 = Math.max(by1, b[1]);
  }

  // side walls: plane x = +-wallX from the screen ends to just past the last row
  const wallH = Rs * 0.55, zA = -Rs * Math.cos(phiS), zB = -(rmax + 6);
  const walls = { left: null, right: null, exits: [], sconces: [] };
  for (const sg of [-1, 1]) {
    const base = [], topP = [];
    for (let i = 0; i <= 12; i++) {
      const z = zA + ((zB - zA) * i) / 12, k = clamp((Math.hypot(wallX, z) - r0) / DR, 0, K), yb = k * STEP;
      const b = proj(sg * wallX, yb, z), t = proj(sg * wallX, yb + wallH, z);
      base.push(b[0], b[1]); topP.push(t[0], t[1]);
    }
    walls[sg < 0 ? 'left' : 'right'] = { base, top: topP };
    const at = (zf, yf, rad) => { const z = zA + (zB - zA) * zf, k = clamp((Math.hypot(wallX, z) - r0) / DR, 0, K), p = proj(sg * wallX, k * STEP + wallH * yf, z); return { x: p[0], y: p[1], r: rad * S / p[2] }; };
    walls.exits.push(at(0.02, 0.5, 1.6));
    for (const zf of [0.3, 0.55, 0.8]) walls.sconces.push(at(zf, 0.62, 2.2));
  }

  return {
    walls, N, K, rows: rowsMeta, sx, sy, sw, sh, rc, rs, free, rowOf, numOf, blkOf,
    treads, aisles, screen: { top, bot, x0: bx0, x1: bx1, y0: by0, y1: by1 }, cx: o.cx,
    label: (i) => rowsMeta[rowOf[i]].letter + numOf[i],
  };
}

/* ---------- seat sprites ---------- */
let DPR = 1;
export const setDpr = (d) => { DPR = d; };

const GLYPH = ['M20.556 10c.44 0 .832.145 1.094.36c.257.21.35.447.35.64v5a3 3 0 0 1-.879 2.121c-.319.32-.704.555-1.121.703V20a1 1 0 1 1-2 0v-1H6v1a1 1 0 1 1-2 0v-1.176a3 3 0 0 1-1.121-.703A3 3 0 0 1 2 16v-5c0-.193.093-.43.35-.64c.262-.215.654-.36 1.094-.36s.834.145 1.096.36c.257.21.349.447.349.64v1.5c0 .47.23.87.546 1.128c.31.254.695.372 1.065.372h11c.37 0 .755-.118 1.065-.372a1.46 1.46 0 0 0 .546-1.128V11c0-.193.092-.43.349-.64c.262-.215.655-.36 1.096-.36',
  'M17 3a3 3 0 0 1 3 3v2.041a4 4 0 0 0-.457.092c-.493.13-.957.357-1.35.679c-.66.54-1.082 1.32-1.082 2.188v1H6.89v-1c0-.868-.423-1.649-1.082-2.188a3.6 3.6 0 0 0-1.384-.687A4 4 0 0 0 4 8.041V6a3 3 0 0 1 3-3z'];
let glyphPaths;
/** Brand armchair (Lucide "armchair-filled", as in #mark) fitted into the box, aspect kept, centred. mode: 'fill' | 'stroke' */
function drawGlyph(c, x, y, w, h, mode, lwPx) {
  glyphPaths = glyphPaths || GLYPH.map((d) => new Path2D(d));
  const s = Math.min(w / 20, h / 18);
  c.save();
  c.translate(x + (w - 20 * s) / 2 - 2 * s, y + (h - 18 * s) / 2 - 3 * s);
  c.scale(s, s);
  if (mode === 'stroke') { c.lineWidth = lwPx / s; c.lineJoin = 'round'; for (const p of glyphPaths) c.stroke(p); }
  else for (const p of glyphPaths) c.fill(p);
  c.restore();
}
function mk(w, h) { const c = document.createElement('canvas'); c.width = Math.max(1, Math.ceil(w)); c.height = Math.max(1, Math.ceil(h)); return c; }

/** One sprite set per row (size bucket). Sizes are CSS px; canvases are dpr-scaled. k > 1 = larger bucket for magnified draws. */
export function makeSprites(room, pal, dpr, k = 1) {
  return room.rows.map((rm) => {
    const w = Math.max(6, rm.w) * k, h = Math.max(6, rm.h) * k, pad = Math.ceil(w * 0.75);
    const make = (draw) => {
      const cv = mk((w + pad * 2) * dpr, (h + pad * 2) * dpr), c = cv.getContext('2d');
      c.scale(dpr, dpr); c.translate(pad, pad); draw(c); return cv;
    };
    const lw = Math.max(1.2, Math.min(1.5, w * 0.1));   // ~1.5 px outline, device-independent
    return {
      w, h, pad,
      booked: make((c) => {
        c.fillStyle = rgba(pal.seatBooked); drawGlyph(c, 0, 0, w, h, 'fill');
        if (k > 1 && w >= 18) {   // strike only where it is legible: seats magnified in the lens
          c.strokeStyle = rgba(pal.strike, 1); c.lineWidth = Math.max(1, w * 0.04); c.lineCap = 'round';
          c.beginPath(); c.moveTo(w * 0.2, h * 0.2); c.lineTo(w * 0.8, h * 0.8); c.stroke();
        }
      }),
      free: make((c) => {
        c.fillStyle = rgba(pal.freeFill); drawGlyph(c, 0, 0, w, h, 'fill');
        c.strokeStyle = rgba(pal.seatFree); drawGlyph(c, 0, 0, w, h, 'stroke', lw);
      }),
      wanted: make((c) => {
        c.fillStyle = rgba(pal.wantedFill); drawGlyph(c, 0, 0, w, h, 'fill');
        c.strokeStyle = rgba(pal.wantedStroke); drawGlyph(c, 0, 0, w, h, 'stroke', lw);
      }),
      matched: make((c) => {
        c.fillStyle = rgba(pal.matched);
        c.shadowColor = rgba(pal.matched, 0.9); c.shadowBlur = w * 0.45 * dpr; drawGlyph(c, 0, 0, w, h, 'fill');
        c.shadowBlur = w * 0.18 * dpr; drawGlyph(c, 0, 0, w, h, 'fill');
      }),
      lit: make((c) => { c.fillStyle = rgba(pal.mint, 0.55); drawGlyph(c, 0, 0, w, h, 'fill'); }),
      rim: make((c) => {   // top edge catching the screen's light
        c.strokeStyle = rgba(pal.screenA, 0.95); drawGlyph(c, 0, 0, w, h, 'stroke', Math.max(1.2, w * 0.07));
        c.globalCompositeOperation = 'destination-in';
        const g = c.createLinearGradient(0, 0, 0, h * 0.5);
        g.addColorStop(0, 'rgba(0,0,0,1)'); g.addColorStop(1, 'rgba(0,0,0,0)');
        c.fillStyle = g; c.fillRect(-pad, -pad, w + pad * 2, h + pad * 2);
      }),
    };
  });
}

/** Blit a sprite so its seat body fills the box (cx, top, w, h), optionally rotated about its centre. */
export function blit(ctx, spr, img, cx, top, w, h, rc = 1, rs = 0) {
  const kx = w / spr.w, ky = h / spr.h;
  const dw = (spr.w + spr.pad * 2) * kx, dh = (spr.h + spr.pad * 2) * ky;
  if (rs > 0.026 || rs < -0.026) {
    const cy = top + h / 2;
    ctx.setTransform(rc * DPR, rs * DPR, -rs * DPR, rc * DPR, cx * DPR, cy * DPR);
    ctx.drawImage(img, -dw / 2, -h / 2 - spr.pad * ky, dw, dh);
    ctx.setTransform(DPR, 0, 0, DPR, 0, 0);
  } else ctx.drawImage(img, cx - dw / 2, top - spr.pad * ky, dw, dh);
}

/* ---------- backdrop layers ---------- */
function polyPath(c, a, b) {
  c.beginPath(); c.moveTo(a[0], a[1]);
  for (let i = 2; i < a.length; i += 2) c.lineTo(a[i], a[i + 1]);
  for (let i = b.length - 2; i >= 0; i -= 2) c.lineTo(b[i], b[i + 1]);
  c.closePath();
}

/** Feathered cut-out around rectangles (destination-out via an off-canvas shadow). */
export function softCut(c, rects, grow, feather) {
  const BIG = 6000;
  c.save(); c.globalCompositeOperation = 'destination-out';
  c.shadowColor = '#000'; c.shadowBlur = feather; c.shadowOffsetX = BIG; c.fillStyle = '#000';
  for (const z of rects) c.fillRect(z.x0 - grow - BIG, z.y0 - grow, z.x1 - z.x0 + grow * 2, z.y1 - z.y0 + grow * 2);
  c.restore();
}

/** Returns { back, light, cone } canvases (CSS-pixel resolution). `cut` = rects light must not reach. */
export function bakeBackdrop(room, pal, W, H, cut, o = {}) {
  const back = mk(W, H), light = mk(W, H);
  const b = back.getContext('2d'), l = light.getContext('2d');
  const sc = room.screen, scx = room.cx, scMidY = (sc.y0 + sc.y1) / 2, scW = sc.x1 - sc.x0;

  // ambient wash around the screen
  let g = b.createRadialGradient(scx, scMidY, 0, scx, scMidY, Math.max(60, Math.min(scx, W - scx, scMidY, H - scMidY) * 0.97));
  g.addColorStop(0, rgba(pal.tread, 0.07)); g.addColorStop(1, rgba(pal.tread, 0));
  b.fillStyle = g; b.fillRect(0, 0, W, H);

  // side walls: dark planes with a vertical falloff and a faint floor line
  for (const wl of [room.walls.left, room.walls.right]) {
    const base = wl.base, top = wl.top;
    let yMin = 1e9, yMax = -1e9;
    for (let i = 1; i < base.length; i += 2) { yMin = Math.min(yMin, top[i]); yMax = Math.max(yMax, base[i]); }
    polyPath(b, top, base);
    g = b.createLinearGradient(base[0], 0, base[base.length - 2], 0);
    g.addColorStop(0, rgba(pal.screenA, 0.1)); g.addColorStop(0.4, rgba(pal.tread, 0.12)); g.addColorStop(1, rgba(pal.bgDeep, 0.35));
    b.fillStyle = g; b.fill();
    // fade the wall out toward its top so no hard edge shows
    b.save(); b.globalCompositeOperation = 'destination-out';
    g = b.createLinearGradient(0, Math.max(0, yMin), 0, Math.min(H, yMax));
    g.addColorStop(0, 'rgba(0,0,0,1)'); g.addColorStop(0.55, 'rgba(0,0,0,0)');
    polyPath(b, top, base); b.fillStyle = g; b.fill(); b.restore();
    b.strokeStyle = rgba(pal.screenA, 0.07); b.lineWidth = 1; b.beginPath();   // wall panel seams
    for (let i = 4; i < base.length - 2; i += 4) { b.moveTo(base[i], base[i + 1]); b.lineTo(top[i], top[i + 1]); }
    b.stroke();
    b.strokeStyle = rgba(pal.tread, 0.3); b.beginPath();
    for (let i = 0; i < base.length; i += 2) i ? b.lineTo(base[i], base[i + 1]) : b.moveTo(base[i], base[i + 1]);
    b.stroke();
  }

  // stepped tiers, far to near
  for (let k = 0; k < room.K; k++) {
    const t = room.treads[k], fall = 1 - (k / room.K) * 0.55;
    polyPath(b, t.front, t.back); b.fillStyle = rgba(pal.tread, 0.06 * fall); b.fill();
    b.strokeStyle = rgba(pal.tread, 0.24 * fall); b.lineWidth = 1; b.beginPath();
    b.moveTo(t.front[0], t.front[1]);
    for (let i = 2; i < t.front.length; i += 2) b.lineTo(t.front[i], t.front[i + 1]);
    b.stroke();
    for (const q of room.aisles[k]) {
      b.beginPath(); b.moveTo(q[0], q[1]); b.lineTo(q[2], q[3]); b.lineTo(q[4], q[5]); b.lineTo(q[6], q[7]); b.closePath();
      b.fillStyle = rgba(pal.tread, 0.06 * fall); b.fill();
    }
  }

  if (o.vignette) {
  g = b.createRadialGradient(scx, scMidY + (H - scMidY) * 0.25, Math.min(W, H) * 0.25, scx, scMidY + (H - scMidY) * 0.25, Math.max(W, H) * 0.78);
  g.addColorStop(0, rgba(pal.bgDeep, 0)); g.addColorStop(1, rgba(pal.bgDeep, 0.82));
  b.fillStyle = g; b.fillRect(0, 0, W, H);
  }

  // projector cone: stacked trapezoids = soft edges
  const coneTop = sc.y1 - (sc.y1 - sc.y0) * 0.25, coneBot = Math.min(H * 0.97, sc.y1 + (H - sc.y1) * 0.92);
  const cx0 = scx, topHalf = scW * 0.34, botHalf = Math.min(scW * 0.95, W * 0.46);
  const cg = l.createLinearGradient(0, coneTop, 0, coneBot);
  cg.addColorStop(0, rgba(pal.coneA, 0)); cg.addColorStop(0.12, rgba(pal.coneA, 0.36)); cg.addColorStop(0.5, rgba(pal.coneA, 0.1)); cg.addColorStop(1, rgba(pal.coneB, 0));
  l.fillStyle = cg;
  for (let i = 0; i < 7; i++) {
    const f = 1 - i * 0.07;
    l.globalAlpha = 0.2;
    l.beginPath(); l.moveTo(cx0 - topHalf * f, coneTop); l.lineTo(cx0 + topHalf * f, coneTop);
    l.lineTo(cx0 + botHalf * f, coneBot); l.lineTo(cx0 - botHalf * f, coneBot); l.closePath(); l.fill();
  }
  l.globalAlpha = 1;
  for (let i = -3; i <= 3; i++) {
    const sg = l.createLinearGradient(0, coneTop, 0, coneBot);
    sg.addColorStop(0, rgba(pal.coneA, 0)); sg.addColorStop(0.15, rgba(pal.coneA, 0.1)); sg.addColorStop(1, rgba(pal.coneB, 0));
    l.fillStyle = sg; l.beginPath();
    l.moveTo(cx0 + i * topHalf * 0.3 - 6, coneTop); l.lineTo(cx0 + i * topHalf * 0.3 + 6, coneTop);
    l.lineTo(cx0 + i * botHalf * 0.3 + 26, coneBot); l.lineTo(cx0 + i * botHalf * 0.3 - 26, coneBot); l.closePath(); l.fill();
  }

  // screen face: emissive projector white. Drawn on its own canvas so the ends can be masked to dark.
  {
    const fx0 = Math.floor(sc.x0) - 4, fy0 = Math.floor(sc.y0) - 4, fw = Math.ceil(sc.x1 - sc.x0) + 8, fh = Math.ceil(sc.y1 - sc.y0) + 8;
    const fc = mk(fw, fh), f = fc.getContext('2d');
    f.translate(-fx0, -fy0);
    const yAt = (arr, x) => {   // interpolate the projected edge at pixel column x
      for (let j = 0; j < arr.length - 2; j += 2) if (x <= arr[j + 2] || j === arr.length - 4) { const k = clamp((x - arr[j]) / ((arr[j + 2] - arr[j]) || 1), 0, 1); return arr[j + 1] + (arr[j + 3] - arr[j + 1]) * k; }
      return arr[1];
    };
    for (let x = Math.floor(sc.x0); x < Math.ceil(sc.x1); x++) {   // 1 px columns: no seams, each with its own falloff
      const ty = yAt(sc.top, x + 0.5), by = yAt(sc.bot, x + 0.5);
      const qg = f.createLinearGradient(0, ty, 0, by);
      qg.addColorStop(0, rgba(pal.screenA, 1)); qg.addColorStop(0.3, rgba(pal.screenA, 0.62)); qg.addColorStop(1, rgba(pal.screenB, 0.05));
      f.fillStyle = qg; f.fillRect(x, ty, 1, by - ty);
    }
    let fg;
    f.globalCompositeOperation = 'source-atop';
    fg = f.createRadialGradient(scx, sc.y0 + (sc.y1 - sc.y0) * 0.5, 0, scx, sc.y0 + (sc.y1 - sc.y0) * 0.5, scW * 0.5);
    fg.addColorStop(0, rgba(pal.screenA, 0.6)); fg.addColorStop(1, rgba(pal.screenB, 0));
    f.fillStyle = fg; f.fillRect(fx0, fy0, fw, fh);
    f.globalCompositeOperation = 'destination-in';
    fg = f.createLinearGradient(sc.x0, 0, sc.x1, 0);
    fg.addColorStop(0, 'rgba(0,0,0,0)'); fg.addColorStop(0.16, 'rgba(0,0,0,1)'); fg.addColorStop(0.84, 'rgba(0,0,0,1)'); fg.addColorStop(1, 'rgba(0,0,0,0)');
    f.fillStyle = fg; f.fillRect(fx0, fy0, fw, fh);
    l.globalCompositeOperation = 'lighter'; l.drawImage(fc, fx0, fy0); l.globalCompositeOperation = 'source-over';
    // soft bloom halo: an ellipse that is zero before any canvas edge and before the nav clearance above the arc
    const hx = Math.min(scW * 0.8, scx - 4, W - scx - 4), hcy = sc.y0 + (sc.y1 - sc.y0) * 0.35;
    const up = hcy - (sc.y0 - GLOW), dn = Math.min(sc.y1 - sc.y0 + 150, H - hcy - 6);
    l.globalCompositeOperation = 'lighter';
    for (const [ry, a0, y0] of [[up, 0.18, -1], [dn, 0.18, 0]]) {
      l.save(); l.translate(scx, hcy); l.scale(hx, ry);
      const rg = l.createRadialGradient(0, 0, 0, 0, 0, 1);
      rg.addColorStop(0, rgba(pal.screenA, a0)); rg.addColorStop(0.5, rgba(pal.screenA, a0 * 0.35)); rg.addColorStop(1, rgba(pal.screenA, 0));
      l.fillStyle = rg; l.fillRect(-1, y0, 2, 1); l.restore();
    }
    l.globalCompositeOperation = 'source-over';
  }

  // upward glow above the top edge (fades to zero within GLOW px)
  l.globalCompositeOperation = 'lighter';
  const passes = 12;
  for (let i = 0; i < passes; i++) {
    const u = i / passes;
    l.strokeStyle = rgba(pal.screenEdge, 0.1 * (1 - u) * (1 - u));
    l.lineWidth = 2 + i * 2; l.lineJoin = 'round'; l.lineCap = 'round';
    l.beginPath();
    for (let j = 0; j < sc.top.length; j += 2) {
      const x = sc.top[j], y = sc.top[j + 1] - i * 2.8;
      j ? l.lineTo(x, y) : l.moveTo(x, y);
    }
    l.stroke();
  }
  l.globalCompositeOperation = 'source-over';

  // wall lights: exit signs near the front and a few very dim sconces; every one fades to zero before the canvas edge
  const inset = (x, y, r) => x - r > 24 && x + r < W - 24 && y - r > 24 && y + r < H - 24;
  const glowDot = (x, y, r, col, a0, core) => {
    const gg = l.createRadialGradient(x, y, 0, x, y, r);
    gg.addColorStop(0, rgba(col, a0)); gg.addColorStop(1, rgba(col, 0));
    l.fillStyle = gg; l.fillRect(x - r, y - r, r * 2, r * 2);
    if (core) { l.fillStyle = rgba(col, 0.85); l.fillRect(x - core, y - core * 0.45, core * 2, core * 0.9); }
  };
  if (!o.noExit) {
    for (const e of room.walls.exits) { const r = clamp(e.r * 3, 12, 30); if (inset(e.x, e.y, r)) glowDot(e.x, e.y, r, pal.exit, 0.4, clamp(e.r * 0.7, 3, 7)); }
    for (const sc2 of room.walls.sconces) { const r = clamp(sc2.r * 4, 14, 46); if (inset(sc2.x, sc2.y, r)) glowDot(sc2.x, sc2.y, r, pal.screenA, 0.13, 0); }
  }

  if (cut && cut.length) { softCut(b, cut, 24, 60); softCut(l, cut, 24, 60); }
  return { back, light, cone: { x0: cx0 - botHalf, x1: cx0 + botHalf, y0: coneTop, y1: coneBot, topHalf, botHalf } };
}
const sc_top = (s) => s.top;
const sc_bot = (s) => s.bot;

export function strokeScreenEdge(c, pal, room) {
  const t = room.screen.top;
  c.lineJoin = 'round'; c.lineCap = 'round';
  const g = c.createLinearGradient(room.screen.x0, 0, room.screen.x1, 0);
  g.addColorStop(0, rgba(pal.screenEdge, 0.35)); g.addColorStop(0.12, rgba(pal.screenEdge, 1)); g.addColorStop(0.88, rgba(pal.screenEdge, 1)); g.addColorStop(1, rgba(pal.screenEdge, 0.35));
  for (const [lw, a] of [[7, 0.22], [2.6, 1]]) {
    c.strokeStyle = g; c.globalAlpha = a; c.lineWidth = lw; c.beginPath();
    for (let j = 0; j < t.length; j += 2) j ? c.lineTo(t[j], t[j + 1]) : c.moveTo(t[j], t[j + 1]);
    c.stroke();
  }
  c.globalAlpha = 1;
}

/** Radial glow sprite (radius 1 unit = half the canvas). */
export function glowSprite(col, alpha, size = 128) {
  const cv = mk(size, size), c = cv.getContext('2d');
  const g = c.createRadialGradient(size / 2, size / 2, 0, size / 2, size / 2, size / 2);
  g.addColorStop(0, rgba(col, alpha)); g.addColorStop(0.4, rgba(col, alpha * 0.4)); g.addColorStop(1, rgba(col, 0));
  c.fillStyle = g; c.fillRect(0, 0, size, size);
  return cv;
}
