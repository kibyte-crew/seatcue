// The page's single requestAnimationFrame loop. Every canvas registers a task here.
// Stops while the tab is hidden or no task is registered. Callers remove their task
// when their canvas leaves the viewport (IntersectionObserver) or motion is paused.

const tasks = new Set();
let raf = 0;
let last = 0;

function frame(now) {
  const dt = last ? Math.min(0.05, (now - last) / 1000) : 1 / 60;
  last = now;
  for (const fn of tasks) {
    // One broken task must not stop the loop for every other canvas.
    try { fn(now / 1000, dt); } catch (err) { tasks.delete(fn); console.error(err); }
  }
  raf = tasks.size && !document.hidden ? requestAnimationFrame(frame) : 0;
}

function start() {
  if (!raf && tasks.size && !document.hidden) {
    last = 0;
    raf = requestAnimationFrame(frame);
  }
}

function stop() {
  if (raf) cancelAnimationFrame(raf);
  raf = 0;
}

/** Register fn(timeSeconds, dtSeconds). Returns a function that removes it. */
export function addTask(fn) {
  tasks.add(fn);
  start();
  return () => {
    tasks.delete(fn);
    if (!tasks.size) stop();
  };
}

document.addEventListener('visibilitychange', () => (document.hidden ? stop() : start()));
