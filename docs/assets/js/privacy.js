// Privacy diagram: draws the beam and the cut connectors from the measured node edges (so every line meets its node exactly,
// at every width), and runs the small live details ("checked ... ago", request/response captions) on the shared ticker.
import { addTask } from './ticker.js';
import { isPaused, onMotionChange } from './motion.js';

export function initDiagram() {
  const root = document.getElementById('dgm');
  if (!root) return;
  const grid = root.querySelector('.dgm__grid');
  const $ = s => root.querySelector(s);
  const phone = $('[data-node="phone"]'), bms = $('[data-node="bms"]'), ghost = $('.dgm__gbox');
  const svg = $('#dgm-svg'), cap = $('#dgm-cap');
  const mq = matchMedia('(max-width: 719px)');
  const f = n => n.toFixed(1);

  function rect(el) {
    const g = grid.getBoundingClientRect(), b = el.getBoundingClientRect();
    return { l: b.left - g.left, r: b.right - g.left, t: b.top - g.top, b: b.bottom - g.top, cx: (b.left + b.right) / 2 - g.left, cy: (b.top + b.bottom) / 2 - g.top };
  }
  const mid = (pathEl) => pathEl.getPointAtLength(pathEl.getTotalLength() / 2);

  function layout() {
    const g = grid.getBoundingClientRect();
    svg.setAttribute('viewBox', `0 0 ${f(g.width)} ${f(g.height)}`);
    const p = rect(phone), b = rect(bms), s = rect(ghost);
    let beam, c1, c2, p1, p2;
    if (!mq.matches) {
      p1 = [p.r, p.cy]; p2 = [b.l, b.cy];
      const dx = (p2[0] - p1[0]) * 0.36, sag = 46;
      beam = `M${f(p1[0])} ${f(p1[1])}C${f(p1[0] + dx)} ${f(p1[1] + sag)} ${f(p2[0] - dx)} ${f(p2[1] + sag)} ${f(p2[0])} ${f(p2[1])}`;
      // the detour through the server: up from each node, into the ghost box's sides
      const y1 = Math.min(p.t + 40, p.b - 40);
      c1 = `M${f(p.r)} ${f(y1)}C${f(p.r + 60)} ${f(y1)} ${f(s.l - 60)} ${f(s.cy)} ${f(s.l)} ${f(s.cy)}`;
      c2 = `M${f(b.cx)} ${f(b.t)}C${f(b.cx)} ${f(s.cy)} ${f(s.r + 50)} ${f(s.cy)} ${f(s.r)} ${f(s.cy)}`;
    } else {
      p1 = [p.cx, p.b]; p2 = [b.cx, b.t];
      const dy = (p2[1] - p1[1]) * 0.4;
      beam = `M${f(p1[0])} ${f(p1[1])}C${f(p1[0] - 16)} ${f(p1[1] + dy)} ${f(p2[0] + 16)} ${f(p2[1] - dy)} ${f(p2[0])} ${f(p2[1])}`;
      c1 = `M${f(p.r)} ${f(p.cy)}C${f(p.r + 30)} ${f(p.cy)} ${f(s.cx)} ${f(s.t - 40)} ${f(s.cx)} ${f(s.t)}`;
      c2 = `M${f(b.r)} ${f(b.cy)}C${f(b.r + 30)} ${f(b.cy)} ${f(s.cx)} ${f(s.b + 40)} ${f(s.cx)} ${f(s.b)}`;
    }
    $('#dgm-glow').setAttribute('d', beam);
    $('#dgm-core').setAttribute('d', beam);
    const grad = $('#dgm-grad');
    grad.setAttribute('x1', f(p1[0])); grad.setAttribute('y1', f(p1[1])); grad.setAttribute('x2', f(p2[0])); grad.setAttribute('y2', f(p2[1]));
    $('#dgm-p1').setAttribute('cx', f(p1[0])); $('#dgm-p1').setAttribute('cy', f(p1[1]));
    $('#dgm-p2').setAttribute('cx', f(p2[0])); $('#dgm-p2').setAttribute('cy', f(p2[1]));
    [['#dgm-c1', '#dgm-m1', '#dgm-s1', c1], ['#dgm-c2', '#dgm-m2', '#dgm-s2', c2]].forEach(([cs, ms, ss, d]) => {
      const el = $(cs); el.setAttribute('d', d);
      const m = mid(el);
      const mc = $(ms + ' circle'); mc.setAttribute('cx', f(m.x)); mc.setAttribute('cy', f(m.y));
      $(ss).setAttribute('transform', `translate(${f(m.x)} ${f(m.y)})`);
    });
    // packets follow the beam, in the grid's coordinates; the caption sits under its middle
    grid.style.setProperty('--beam', `path("${beam}")`);
    const bm = mid($('#dgm-core'));
    cap.style.transform = mq.matches ? `translate(${f(b.cx)}px,${f(b.b + 16)}px) translateX(-50%)` : `translate(${f(bm.x)}px,${f(bm.y + 18)}px) translateX(-50%)`;
    cap.style.left = '0'; cap.style.top = '0';
  }

  let to = 0;
  const relayout = () => { clearTimeout(to); to = setTimeout(layout, 60); };
  new ResizeObserver(relayout).observe(grid);
  mq.addEventListener('change', layout);
  document.fonts?.ready.then(layout);
  layout();

  // live details: the mini phone's "checked ... ago" (the app's agoLabel wording) and the beam captions, on the ticker, only while on screen with motion on
  const ago = $('[data-ago]');
  const spans = [...cap.children];
  const agoLabel = s => (s < 5 ? 'just now' : `${s} s ago`);
  let rm = null, visible = false, tick = 0, phase = 0, agoN = 0;
  const show = i => spans.forEach((s, k) => s.classList.toggle('on', k === i));
  const step = (t) => {
    if (t - tick >= 1) { tick = t; agoN += 1; ago.textContent = agoLabel(agoN); }
    const ph = Math.floor((t % 6) / 3);
    if (ph !== phase) {
      phase = ph; show(ph);
      if (ph === 1) { agoN = 0; tick = t; ago.textContent = agoLabel(0); } // a response just landed: the check is fresh again
    }
  };
  function sync() {
    const want = visible && !isPaused();
    if (want && !rm) { tick = 0; rm = addTask(step); }
    if (!want && rm) { rm(); rm = null; agoN = 0; show(1); ago.textContent = agoLabel(12); }
  }
  new IntersectionObserver(es => { visible = es[0].isIntersecting; sync(); }, { rootMargin: '60px' }).observe(root);
  onMotionChange(sync);
  show(1); ago.textContent = agoLabel(12);
}
