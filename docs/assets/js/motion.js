// Motion state shared by every animated part of the page.
// Paused when the user pressed "Pause motion", or (with no explicit choice) when
// the OS asks for reduced motion. An explicit "Play motion" overrides the OS setting.
// <html> gets the class "motion-paused" while paused; CSS keys still frames off it.

const KEY = 'seatcue:motion'; // 'paused' | 'playing' | absent
const mq = matchMedia('(prefers-reduced-motion: reduce)');
const subs = new Set();

function readChoice() {
  try { return localStorage.getItem(KEY); } catch { return null; }
}

export function isPaused() {
  const choice = readChoice();
  return choice ? choice === 'paused' : mq.matches;
}

export function setPaused(paused) {
  try { localStorage.setItem(KEY, paused ? 'paused' : 'playing'); } catch { /* storage blocked: session only */ }
  apply();
}

export function onMotionChange(cb) {
  subs.add(cb);
  return () => subs.delete(cb);
}

function apply() {
  const paused = isPaused();
  document.documentElement.classList.toggle('motion-paused', paused);
  for (const cb of subs) cb(paused);
}

mq.addEventListener('change', apply);
apply();
