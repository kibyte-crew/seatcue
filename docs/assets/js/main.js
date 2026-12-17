// SeatCue page script. Self-initialising; each part guards for elements that don't exist (privacy.html).
const pal = new URLSearchParams(location.search).get('palette');
if (pal) document.documentElement.dataset.palette = pal;

import { isPaused, setPaused, onMotionChange } from './motion.js';
import { addTask } from './ticker.js';
import { onScrollFrame, ease } from './scroll.js';
import { initStory } from './story.js';
import { initStages } from './stages.js';
import { initDiagram } from './privacy.js';

const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const hero = $('#top');

/* nav: transparent over the hero, hairline + blur after 40px; mobile = brand + menu button + small dropdown */
function initNav() {
  const nav = $('#nav');
  if (!nav) return;
  const set = () => nav.classList.toggle('is-scrolled', scrollY > 40);
  set();
  addEventListener('scroll', set, { passive: true });
  const btn = $('.nav__menu', nav), label = $('.nav__menu-label', nav), links = $('.nav__links', nav);
  const open = () => {
    nav.classList.add('is-open');
    btn.setAttribute('aria-expanded', 'true');
    label.textContent = 'Close menu';
    $('a', links).focus();
  };
  const close = (refocus) => {
    if (!nav.classList.contains('is-open')) return;
    nav.classList.remove('is-open');
    btn.setAttribute('aria-expanded', 'false');
    label.textContent = 'Menu';
    if (refocus) btn.focus();
  };
  btn.addEventListener('click', () => (nav.classList.contains('is-open') ? close(true) : open()));
  $$('a', links).forEach(a => a.addEventListener('click', () => close(false)));
  addEventListener('keydown', e => { if (e.key === 'Escape') close(true); });
  addEventListener('pointerdown', e => { if (!nav.contains(e.target)) close(false); });
  nav.addEventListener('focusout', e => { if (e.relatedTarget && !nav.contains(e.relatedTarget)) close(false); });
  matchMedia('(min-width: 768px)').addEventListener('change', () => close(false));
}

/* skip link: also move focus to <main> so the next Tab starts inside the content */
function initSkip() {
  const a = $('.skip-link'), main = $('#main');
  if (a && main) a.addEventListener('click', () => main.focus({ preventScroll: true }));
}

/* motion toggles */
function initToggles() {
  const btns = $$('.motion-toggle');
  const sync = paused => btns.forEach(b => {
    b.setAttribute('aria-pressed', String(paused));
    const l = $('.mt-label', b);
    if (l) l.textContent = paused ? 'Play motion' : 'Pause motion';
  });
  btns.forEach(b => b.addEventListener('click', () => setPaused(!isPaused())));
  onMotionChange(sync);
  sync(isPaused());
}

/* reveals */
function initReveal() {
  const els = $$('.reveal');
  if (!('IntersectionObserver' in window)) return els.forEach(e => e.classList.add('is-in'));
  const io = new IntersectionObserver(es => es.forEach(e => {
    if (e.isIntersecting) { e.target.classList.add('is-in'); io.unobserve(e.target); }
  }), { rootMargin: '0px 0px -8% 0px', threshold: 0.05 });
  els.forEach(e => io.observe(e));
}

/* cursor light: page-wide, hidden while the hero (which draws its own) is in view */
function initCursorLight() {
  const el = $('.cursor-light');
  if (!el || !matchMedia('(hover: hover) and (pointer: fine)').matches) return;
  const root = document.documentElement;
  let x = innerWidth / 2, y = innerHeight / 2, tx = x, ty = y, rm = null;
  const step = (t, dt) => {
    x = ease(x, tx, dt); y = ease(y, ty, dt);
    el.style.transform = `translate3d(${x.toFixed(1)}px,${y.toFixed(1)}px,0)`;
    if (Math.abs(x - tx) + Math.abs(y - ty) < 0.5) { rm?.(); rm = null; }
  };
  addEventListener('pointermove', e => {
    if (isPaused()) return;
    tx = e.clientX; ty = e.clientY;
    root.classList.add('cl-on');
    if (!rm) rm = addTask(step);
  }, { passive: true });
  if (hero) new IntersectionObserver(es => root.classList.toggle('hero-in-view', es[0].isIntersecting), { threshold: 0.35 }).observe(hero);
}

/* numbers */
function initNumbers() {
  const stats = $$('.stat__v');
  if (!stats.length) return;
  const run = (el, delay) => {
    const to = +el.dataset.count, from = +el.dataset.from, dur = 1.7;
    let t0 = null;
    el.textContent = from;
    const rm = addTask(t => {
      t0 ??= t + delay;
      const p = Math.min(1, Math.max(0, (t - t0) / dur));
      el.textContent = Math.round(from + (to - from) * (1 - Math.pow(2, -10 * p)));
      if (p >= 1) { el.textContent = to; rm(); }
    });
  };
  const io = new IntersectionObserver(es => {
    if (!es[0].isIntersecting) return;
    io.disconnect();
    if (!isPaused()) stats.forEach((el, i) => run(el, i * 0.08));
  }, { threshold: 0.5 });
  io.observe(stats[0].closest('.stats'));
}

/* feature cards: cursor-tracked spotlight (input-driven, not a loop) */
function initSpotlight() {
  if (!matchMedia('(hover: hover) and (pointer: fine)').matches) return;
  $$('.fcard').forEach(c => {
    let ev = null, rm = null;
    c.addEventListener('pointermove', e => {
      ev = e;
      if (rm) return;
      rm = addTask(() => {
        const r = c.getBoundingClientRect();
        c.style.setProperty('--mx', ev.clientX - r.left + 'px');
        c.style.setProperty('--my', ev.clientY - r.top + 'px');
        rm(); rm = null;
      });
    });
  });
}

/* install: copy sha256 command */
function initCopy() {
  $$('[data-copy]').forEach(btn => {
    const code = $(btn.dataset.copy), status = btn.parentElement.querySelector('[data-copy-status]'), label = $('.copy__label', btn);
    btn.addEventListener('click', async () => {
      let ok = false;
      try { await navigator.clipboard.writeText(code.textContent); ok = true; } catch { /* fall through */ }
      if (!ok) {
        const r = document.createRange(); r.selectNodeContents(code);
        const s = getSelection(); s.removeAllRanges(); s.addRange(r);
        try { ok = document.execCommand('copy'); } catch { /* selection stays so the user can copy */ }
      }
      label.textContent = ok ? 'Copied' : 'Press Ctrl+C';
      status.textContent = ok ? 'Copied to clipboard' : 'Command selected. Press Ctrl+C or Cmd+C to copy.';
      setTimeout(() => { label.textContent = 'Copy'; status.textContent = ''; }, 2200);
    });
  });
}

/* finale: the house lights come up as the end of the page nears */
function initHouseLights() {
  const el = $('.house-lights'), fin = $('#finale');
  if (!el || !fin) return;
  let cur = 0;
  onScrollFrame((instant, dt) => {
    const r = fin.getBoundingClientRect();
    const target = Math.min(1, Math.max(0, (innerHeight * 0.9 - r.top) / (innerHeight * 1.1)));
    cur = instant ? target : ease(cur, target, dt);
    el.style.opacity = cur.toFixed(3);
    return Math.abs(cur - target) > 0.002;
  });
}

/* offscreen feature micro-animations pause (CSS keys off .is-live on the viz) */
function initFeatureLive() {
  const io = new IntersectionObserver(es => es.forEach(e => e.target.classList.toggle('is-live', e.isIntersecting)), { rootMargin: '60px' });
  $$('.fcard').forEach(c => io.observe(c));
}

initNav(); initSkip(); initToggles(); initReveal(); initCursorLight(); initNumbers(); initSpotlight(); initCopy(); initHouseLights(); initFeatureLive(); initStory(); initStages(); initDiagram();
