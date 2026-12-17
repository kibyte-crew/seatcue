// Scroll-linked updates. Callbacks run on the shared ticker only while something is still moving.
// fn(instant, dt) returns true while it is still easing. Paused: callbacks jump straight to target on scroll.
import { addTask } from './ticker.js';
import { isPaused, onMotionChange } from './motion.js';

const subs = new Set();
let remove = null;

function runAll(instant, dt) {
  let busy = false;
  for (const fn of subs) busy = fn(instant, dt) || busy;
  return busy;
}

function wake() {
  if (isPaused()) return runAll(true, 0);
  if (remove) return;
  remove = addTask((t, dt) => {
    if (!runAll(false, dt)) { remove(); remove = null; }
  });
}

export function onScrollFrame(fn) {
  subs.add(fn);
  wake();
  return () => subs.delete(fn);
}

addEventListener('scroll', wake, { passive: true });
addEventListener('resize', wake, { passive: true });
onMotionChange(() => { if (remove) { remove(); remove = null; } runAll(true, 0); });

export const ease = (cur, target, dt) => cur + (target - cur) * (1 - Math.pow(0.0004, dt));
