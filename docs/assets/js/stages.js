// Stages: timeline draws itself on scroll; each node's log line updates in place, like a live process.
import { addTask } from './ticker.js';
import { isPaused, onMotionChange } from './motion.js';
import { onScrollFrame, ease } from './scroll.js';

const fmt1 = s => `${Math.floor(s / 60)}m ${String(s % 60).padStart(2, '0')}s`;
// per log: countdown start, reset value, formatter. "flash" = how long state A (checking...) shows.
const CFG = {
  1: { start: 282, reset: 300, f: fmt1 },
  2: { start: 42, reset: 60, f: s => `${s}s` },
  3: { start: null },
};

export function initStages() {
  const sec = document.getElementById('stages');
  const tl = sec?.querySelector('.timeline');
  if (!tl) return;
  const nodes = [...tl.querySelectorAll('.node')];
  const fill = tl.querySelector('.timeline__fill');
  let cur = 0;

  onScrollFrame((instant, dt) => {
    const r = tl.getBoundingClientRect();
    const target = isPaused() ? 1 : Math.min(1, Math.max(0, (innerHeight * 0.8 - r.top) / (r.height * 0.9 + innerHeight * 0.1)));
    cur = instant ? target : ease(cur, target, dt);
    fill.style.setProperty('--p', cur.toFixed(4));
    nodes.forEach((n, i) => n.classList.toggle('is-on', cur >= i / (nodes.length - 1) - 0.02 || isPaused()));
    return Math.abs(cur - target) > 0.0005;
  });

  const logs = nodes.map((n, i) => {
    const el = n.querySelector('.log'), c = CFG[i + 1];
    return { el, a: el.querySelector('.log__a'), b: el.querySelector('.log__b'), next: el.querySelector('.log__next b'), c, t0: 0, last: -1, count: c.start, phase: 'a', until: 0 };
  });
  const setState = (L, s) => { L.phase = s; L.a.classList.toggle('is-on', s === 'a'); L.b.classList.toggle('is-on', s === 'b'); };

  let remove = null, visible = false;
  const tick = (t) => {
    logs.forEach((L, i) => {
      if (!L.t0) { L.t0 = t; L.secT = t; L.until = t + 1.8 + i * 0.5; setState(L, 'a'); }
      if (L.phase === 'a' && t >= L.until) { setState(L, 'b'); L.nextFlip = t + 6; }
      if (L.c.start === null) {
        if (L.phase === 'b' && t >= L.nextFlip) { setState(L, 'a'); L.until = t + 1.8; }
      } else if (t - L.secT >= 1) {
        L.secT += 1; L.count -= 1;
        if (L.count < 0) { L.count = L.c.reset; setState(L, 'a'); L.until = t + 1.8; }
        L.next.textContent = L.c.f(L.count);
      }
    });
  };
  function sync() {
    const want = visible && !isPaused();
    if (want && !remove) { logs.forEach(L => { L.t0 = 0; }); remove = addTask(tick); }
    if (!want && remove) {
      remove(); remove = null;
      logs.forEach(L => { setState(L, 'b'); L.count = L.c.start; if (L.next && L.c.start !== null) L.next.textContent = L.c.f(L.c.start); });
    }
  }
  new IntersectionObserver(es => { visible = es[0].isIntersecting; sync(); }, { rootMargin: '-10% 0px' }).observe(tl);
  onMotionChange(sync);
}
