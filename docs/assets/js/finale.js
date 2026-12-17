// Finale: a closing mini-auditorium. Every seat starts booked-dim, then lights mint in a wave
// from the screen to the back when the stage scrolls into view. Paused = all lit, static.
import { isPaused, onMotionChange } from './motion.js';
import { addTask } from './ticker.js';
import { buildRoom, makeSprites, blit, bakeBackdrop, strokeScreenEdge, readPalette, smooth, GLOW } from './auditorium.js';

try { const p = new URLSearchParams(location.search).get('palette'); if (p) document.documentElement.dataset.palette = p; } catch { /* no query access */ }

const stage = document.querySelector('.finale__stage');
const canvas = stage && stage.querySelector('.finale__canvas');
if (canvas) init();

function init() {
  const ctx = canvas.getContext('2d');
  let W = 0, H = 0, dpr = 1, pal, room, sprites, bk, delay, edge, maxDelay = 0;
  let paused = isPaused(), started = false, t0 = 0, remove = null, visible = false;

  function layout() {
    W = stage.clientWidth; H = stage.clientHeight;
    if (!W || !H) return;
    dpr = Math.min(window.devicePixelRatio || 1, 2);
    canvas.width = Math.round(W * dpr); canvas.height = Math.round(H * dpr);
    pal = readPalette();
    const narrow = W < 600;
    room = buildRoom({ rows: narrow ? 6 : 8, cx: W / 2, screenW: W * (narrow ? 0.5 : 0.46), screenTop: GLOW + 6, bottom: H * 1.02, wide: true, seed: 11, camBack: narrow ? 9 : 12 });
    sprites = makeSprites(room, pal, dpr);
    bk = bakeBackdrop(room, pal, W, H, [], { noExit: true });
    delay = new Float32Array(room.N); edge = new Float32Array(room.N);
    maxDelay = 0;
    for (let i = 0; i < room.N; i++) {
      const j = ((i * 2654435761) >>> 0) / 4294967296;
      delay[i] = room.rowOf[i] * 0.2 + (Math.abs(room.sx[i] - W / 2) / W) * 0.9 + j * 0.25;
      maxDelay = Math.max(maxDelay, delay[i]);
      const x = room.sx[i], y = room.sy[i];
      edge[i] = smooth(10, 70, Math.min(x, W - x)) * smooth(0, 50, H - y - room.sh[i] / 2);
    }
    draw(started ? (paused ? 99 : performance.now() / 1000 - t0) : -1);
  }

  function draw(age) {
    const c = ctx;
    c.setTransform(dpr, 0, 0, dpr, 0, 0); c.clearRect(0, 0, W, H);
    c.drawImage(bk.back, 0, 0, W, H); c.drawImage(bk.light, 0, 0, W, H);
    strokeScreenEdge(c, pal, room);
    for (let i = 0; i < room.N; i++) {
      const a = edge[i] * (0.8 + 0.2 * room.rowOf[i] / room.K);
      if (a < 0.02) continue;
      const m = paused ? 1 : smooth(0, 0.55, age - delay[i]);
      const spr = sprites[room.rowOf[i]], x = room.sx[i], top = room.sy[i] - room.sh[i] / 2;
      c.globalAlpha = a * (1 - m); if (m < 1) blit(c, spr, spr.booked, x, top, room.sw[i], room.sh[i]);
      c.globalAlpha = a * m; if (m > 0) blit(c, spr, spr.matched, x, top, room.sw[i], room.sh[i]);
    }
    c.globalAlpha = 1;
  }

  function tick(t) {
    const age = t - t0;
    draw(age);
    if (age > maxDelay + 0.8) stop();
  }
  function stop() { if (remove) { remove(); remove = null; } }
  function sync() {
    if (paused || !started) { stop(); return; }
    if (!remove && visible) remove = addTask(tick);
  }

  new ResizeObserver(layout).observe(stage);
  onMotionChange((p) => { paused = p; if (room) draw(paused ? 99 : performance.now() / 1000 - t0); sync(); });
  new IntersectionObserver((es) => {
    visible = es[es.length - 1].isIntersecting;
    if (visible && !started) { started = true; t0 = performance.now() / 1000; }
    if (room && paused) draw(99);
    sync();
  }, { threshold: 0.35 }).observe(stage);
  document.fonts && document.fonts.ready.then(layout);
  layout();
  if (paused && room) { started = true; draw(99); }
}
