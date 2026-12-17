// Story. HTML is a plain stack of chapters, each with its own phone (works without JS, when paused, and on tablets).
// With motion on, JS builds a pinned phone that cross-fades the five screens:
//   desktop (>= 1024): chapters left, sticky phone right.
//   mobile (< 768): one sticky stage = phone + rail + caption box; the chapters' own text becomes the captions.
import { isPaused, onMotionChange } from './motion.js';
import { onScrollFrame, ease } from './scroll.js';

export function initStory() {
  const story = document.getElementById('how');
  const track = story?.querySelector('.story__track');
  if (!track) return;
  const list = track.querySelector('.story__chapters');
  const chapters = [...list.querySelectorAll('.chapter')];
  const mqDesk = matchMedia('(min-width: 1024px) and (min-height: 560px)');
  const mqMob = matchMedia('(max-width: 767px)');
  let pin = null, rm = null, cur = 0, active = -1, mode = '';

  // phones in stacked mode glow/pulse only while visible
  const live = new IntersectionObserver(es => es.forEach(e => e.target.classList.toggle('is-live', e.isIntersecting)), { rootMargin: '80px' });
  story.querySelectorAll('.chapter__phone .ph').forEach(p => live.observe(p));

  // stable small-viewport height (the mobile URL bar must not resize the stage)
  const probe = document.createElement('div');
  probe.style.cssText = 'position:fixed;left:0;top:0;width:0;height:100svh;visibility:hidden;pointer-events:none';
  document.body.append(probe);
  const svh = () => probe.offsetHeight || innerHeight;
  const navH = () => parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--nav-h')) || 72;

  function parts() {
    const phone = document.createElement('div');
    phone.className = 'phone';
    phone.setAttribute('aria-hidden', 'true');
    chapters.forEach(c => phone.append(c.querySelector('.ph').cloneNode(true)));
    const rail = document.createElement('div');
    rail.className = 'rail';
    rail.setAttribute('aria-hidden', 'true');
    rail.innerHTML = '<div class="rail__nums">' + chapters.map((_, i) => `<span>0${i + 1}</span>`).join('') + '</div><div class="rail__line"><i class="rail__fill"></i></div>';
    return { phone, rail, screens: [...phone.children], nums: [...rail.querySelectorAll('.rail__nums span')], fill: rail.querySelector('.rail__fill') };
  }

  function setter(p) {
    active = -1;
    return i => {
      if (i === active) return;
      active = i;
      p.screens.forEach((s, k) => { s.classList.toggle('is-active', k === i); s.classList.toggle('is-live', k === i); });
      chapters.forEach((c, k) => c.classList.toggle('is-active', k === i));
      p.nums.forEach((n, k) => n.classList.toggle('is-on', k <= i));
    };
  }

  function buildDesk() {
    const p = parts();
    pin = document.createElement('div');
    pin.className = 'story__pin';
    pin.append(p.phone, p.rail);
    track.append(pin);
    const set = setter(p);
    cur = 0;
    rm = onScrollFrame((instant, dt) => {
      const mid = innerHeight / 2;
      const a = chapters[0].getBoundingClientRect(), z = chapters[chapters.length - 1].getBoundingClientRect();
      const c0 = a.top + a.height / 2, c1 = z.top + z.height / 2;
      const target = Math.min(1, Math.max(0, (mid - c0) / (c1 - c0)));
      cur = instant ? target : ease(cur, target, dt);
      p.fill.style.transform = `scaleX(${cur.toFixed(4)})`;
      set(Math.round(target * (chapters.length - 1)));
      return Math.abs(cur - target) > 0.0005;
    });
    return true;
  }

  function buildMob() {
    const H = svh(), nh = navH();
    if (H < 560) return false;
    const p = parts();
    pin = document.createElement('div');
    pin.className = 'story__stage';
    const caps = document.createElement('div');
    caps.className = 'story__caps';
    pin.append(p.phone, p.rail, caps);
    track.append(pin);
    caps.append(list); // the chapters' own text are the captions, so all of it stays in the DOM and readable in order
    story.classList.add('story--mpin');
    const S = H - nh;
    track.style.setProperty('--stage-h', S + 'px');
    // largest phone for which every caption still fits its own box
    let fit = false;
    for (let f = H >= 700 ? 0.54 : 0.46; f >= 0.34; f -= 0.02) {
      const phoneH = f * H;
      p.phone.style.setProperty('--k', (phoneH / 823).toFixed(4));
      const capH = S - 10 - phoneH - 14 - p.rail.offsetHeight - 14 - 14;
      caps.style.height = capH + 'px';
      if (chapters.every(c => c.querySelector('.chapter__text').scrollHeight <= capH)) { fit = true; break; }
    }
    if (!fit) return false;
    const set = setter(p);
    cur = 0;
    rm = onScrollFrame((instant, dt) => {
      const r = track.getBoundingClientRect();
      const target = Math.min(1, Math.max(0, (nh - r.top) / (r.height - S)));
      cur = instant ? target : ease(cur, target, dt);
      p.fill.style.transform = `scaleX(${cur.toFixed(4)})`;
      set(Math.min(chapters.length - 1, Math.floor(target * chapters.length)));
      return Math.abs(cur - target) > 0.0005;
    });
    return true;
  }

  function teardown() {
    rm?.(); rm = null;
    if (mode === 'mob') track.prepend(list);
    pin?.remove(); pin = null;
    story.classList.remove('story--pinned', 'story--mpin');
    track.style.removeProperty('--stage-h');
    chapters.forEach(c => c.classList.remove('is-active'));
    mode = '';
  }

  let lastKey = '';
  function update() {
    const want = isPaused() ? '' : mqDesk.matches ? 'desk' : mqMob.matches ? 'mob' : '';
    const key = want + (want === 'mob' ? innerWidth + 'x' + svh() : '');
    if (key === lastKey && (!want || pin)) return;
    lastKey = key;
    if (pin) teardown();
    if (!want) return;
    mode = want;
    if (want === 'desk') { story.classList.add('story--pinned'); buildDesk(); }
    else if (!buildMob()) teardown();
  }
  mqDesk.addEventListener('change', update);
  mqMob.addEventListener('change', update);
  let rt = 0;
  addEventListener('resize', () => { clearTimeout(rt); rt = setTimeout(update, 150); }, { passive: true }); // re-evaluate both directions: stacked <-> pinned <-> desktop
  onMotionChange(update);
  update();
}
