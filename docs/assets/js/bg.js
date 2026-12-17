// Page background below the hero: crushed velvet with a cursor-driven grazing light plus soft projector
// shafts from an off-screen source. One fragment shader on a canvas inside .bg, drawn through ticker.js.
// No WebGL: nothing happens and the CSS blobs stay. Lite path (phones / low-end): 2 octaves, 0.4x, every other frame.
import { addTask } from './ticker.js';
import { isPaused, onMotionChange } from './motion.js';
import { ease } from './scroll.js';

const lite = matchMedia('(pointer: coarse)').matches || navigator.hardwareConcurrency <= 4 || navigator.deviceMemory <= 4;
const STILL = 14, root = document.documentElement;

const FS = `#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
#define OCT ${lite ? 2 : 4}
uniform vec2 R,M,Mo;uniform float T,S,E,V;uniform sampler2D Mk;
float h(vec2 p){p=fract(p*vec2(.1031,.103));p+=dot(p,p.yx+33.33);return fract((p.x+p.y)*p.x);}
float n(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+1.),f.x),f.y);}
float fb(vec2 p){float a=.5,s=0.;for(int i=0;i<OCT;i++){s+=a*n(p);p=p*2.03+7.1;a*=.5;}return s;}
float F(vec2 p){p.y+=S*.4;vec2 w=vec2(fb(p+vec2(1.7,9.2)+T*.02),fb(p+vec2(8.3,2.8)-T*.017));return fb(p+2.6*w);}
void main(){
vec2 uv=gl_FragCoord.xy/R;float a=R.x/R.y;vec2 q=vec2(uv.x*a,uv.y);
float dm=length(q-vec2(M.x*a,M.y))/(a*.13),pool=exp(-dm*dm*.5);
vec2 p=q*1.5+E*pool*(vec2(n(q*6.+T*.7),n(q*6.+9.-T*.6))-.5)*1.1+vec2(0.,V*.12);
float f=F(p);vec2 g=vec2(F(p+vec2(.02,0.))-f,F(p+vec2(0.,.02))-f)/.02;
vec3 N=normalize(vec3(-g*vec2(.28,1.)*.9,1.));
vec3 L=vec3(M.x*a,M.y,.4)-vec3(q,0.);float dl=length(L);L/=dl;
float at=1./(1.+7.*dl*dl);
float sp=pow(max(dot(N,normalize(L+vec3(0,0,1))),0.),18.);
float gz=pow(1.-max(N.z,0.),1.5);
vec3 am=mix(vec3(.02,.012,.012),vec3(.2,.04,.06),smoothstep(.25,.75,f))*.62+vec3(.55,.1,.15)*gz*.5*(.25+at*.6);
vec3 po=vec3(.55,.1,.15)*gz*.5*pool+vec3(1.,.55,.45)*sp*(at*.3+pool)*.55+vec3(.5,.1,.14)*pool*.12;
vec2 d=q-vec2(a*(.2+.12*(M.x-.5))-S*.04,1.55);
float rel=atan(d.x,-d.y)-(.4+(M.x-.5)*.5+S*.06+V*.1+.05*sin(T*.05));
float sh=smoothstep(.2,.85,fb(vec2(rel*9.,T*.035)))*.8+.2;
float I=exp(-rel*rel*3.)*sh*sh*(.6+.8*fb(q*vec2(1.5,2.5)+vec2(T*.015,-T*.03)))*exp(-length(d)*.7);
vec3 be=am*2.2*I*(.4+gz)+vec3(.95,.82,.65)*I*.15;
vec3 mk=smoothstep(.1,.55,texture2D(Mk,vec2(uv.x,Mo.x+(1.-uv.y)*Mo.y)).rgb);
float s=1.-max(mk.g,mk.r*.25);
vec3 c=vec3(.047,.039,.035)+(am*mix(.26,.78,s)+po*mix(.08,1.25,s*s)+be*mix(.16,1.,s))*(1.-.25*smoothstep(.5,1.2,length(uv-.5)));
c+=(fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))))-.5)*1.5/255.;
gl_FragColor=vec4(c,1.);}`;

const bg = document.querySelector('.bg'), hero = document.getElementById('top');
const boot = () => { try { init(); } catch (e) { console.warn('bg: static fallback', e); } };
// Nothing is built (no shader compile) until the page is first scrolled past the hero.
if (bg && hero) new IntersectionObserver((es, io) => { if (es[0].intersectionRatio < .35) { io.disconnect(); boot(); } }, { threshold: [0, .35] }).observe(hero);
else if (bg) (window.requestIdleCallback || setTimeout)(boot);

function init() {
  const cv = document.createElement('canvas');
  cv.className = 'bg__gl';
  const gl = cv.getContext('webgl', { alpha: false, antialias: false, depth: false });
  if (!gl) return;
  const st = document.createElement('style'); // only needed once GL runs; without GL the blobs in site.css stay
  st.textContent = `.bg__gl{position:absolute;inset:0;width:100%;height:100%;opacity:0;transition:opacity .9s}
.bg__blob,.bg__grain{transition:opacity .9s}
html.bg-gl .bg__gl{opacity:1}
html.bg-gl .bg__blob,html.bg-gl .cursor-light{opacity:0}
html.bg-gl .bg__blob{animation-play-state:paused}
html.bg-gl.bg-lite .bg__grain{display:none}`;
  document.head.append(st);
  const sh = (t, s) => {
    const o = gl.createShader(t);
    gl.shaderSource(o, s); gl.compileShader(o);
    if (!gl.getShaderParameter(o, 35713)) throw Error(gl.getShaderInfoLog(o));
    return o;
  };
  let pr, tex, uR, uM, uT, uS, uMo, uE, uV;
  function setup() { // also re-run after a lost context is restored
    pr = gl.createProgram();
    gl.attachShader(pr, sh(35633, 'attribute vec2 p;void main(){gl_Position=vec4(p,0.,1.);}'));
    gl.attachShader(pr, sh(35632, FS));
    gl.linkProgram(pr);
    if (!gl.getProgramParameter(pr, 35714)) throw Error('link');
    gl.useProgram(pr);
    gl.bindBuffer(34962, gl.createBuffer());
    gl.bufferData(34962, new Float32Array([-1, -1, 3, -1, -1, 3]), 35044);
    const at = gl.getAttribLocation(pr, 'p');
    gl.enableVertexAttribArray(at); gl.vertexAttribPointer(at, 2, 5126, false, 0, 0);
    const U = n => gl.getUniformLocation(pr, n);
    uR = U('R'); uM = U('M'); uT = U('T'); uS = U('S'); uMo = U('Mo'); uE = U('E'); uV = U('V');
    tex = gl.createTexture();
    gl.activeTexture(33984); gl.bindTexture(3553, tex);
    gl.texImage2D(3553, 0, 6408, 1, 1, 0, 6408, 5121, new Uint8Array([0, 0, 0, 255])); // covered until the first build
    for (const [k, v] of [[10240, 9729], [10241, 9729], [10242, 33071], [10243, 33071]]) gl.texParameteri(3553, k, v);
    gl.uniform1i(U('Mk'), 0);
  }
  setup();
  bg.prepend(cv); // under the film-grain layer
  root.classList.toggle('bg-lite', lite);

  // Adaptive text mask: boxes of text and cards (document space) rasterised at 1/16 into a texture; velvet darkens only under them.
  const mc = document.createElement('canvas'), mx2 = mc.getContext('2d');
  let mh = 1, bt = 0;
  function build() {
    const iw = innerWidth, dh = mh = Math.max(innerHeight, document.documentElement.scrollHeight), sy0 = scrollY;
    mc.width = Math.ceil(iw / 16); mc.height = Math.ceil(dh / 16);
    const sx = mc.width / iw, sy = mc.height / dh, B = mc.width + 20;
    // opaque black; cards add to red, text and pinned columns to green ('lighter' keeps the channels apart)
    mx2.globalCompositeOperation = 'source-over'; mx2.fillStyle = '#000'; mx2.fillRect(0, 0, mc.width, mc.height);
    mx2.globalCompositeOperation = 'lighter'; mx2.shadowOffsetX = B;
    const nar = iw < 600, add = (x, y, w, h, c, d = nar ? 14 : 30, bl = nar ? 4 : 5) => { mx2.shadowBlur = bl; mx2.fillStyle = mx2.shadowColor = c; mx2.fillRect((x - d) * sx - B, (y - d) * sy, (w + 2 * d) * sx, (h + 2 * d) * sy); };
    const rect = (r, c, d, bl) => add(r.left, r.top + sy0, r.width, r.height, c, d, bl);
    const sticky = [];
    const els = [...document.body.querySelectorAll('*')].filter(el => !el.closest('.bg,.house-lights,.nav,.skip-link,script,style'));
    for (const el of els) {
      const cs = getComputedStyle(el);
      if (cs.display === 'none') continue;
      const r = el.getBoundingClientRect();
      if (cs.position === 'sticky' && el.parentElement) { // pinned: cover its column over the parent's whole run
        const pr = el.parentElement.getBoundingClientRect();
        add(r.left, pr.top + sy0, r.width, pr.height, '#0f0', 40, 8); sticky.push(el); continue;
      }
      if (r.width < 40 || r.height < 24 || r.width > iw * 1.5 || r.height > innerHeight * 4) continue;
      if (cs.backgroundColor !== 'rgba(0, 0, 0, 0)' || cs.backgroundImage !== 'none' || cs.backdropFilter !== 'none' ||
        parseFloat(cs.borderTopWidth) + parseFloat(cs.borderBottomWidth) + parseFloat(cs.borderLeftWidth) > 0) rect(r, '#f00', 12, 6);
    }
    const wk = document.createTreeWalker(document.body, 4), rg = document.createRange();
    for (let t; (t = wk.nextNode());) {
      const el = t.parentElement;
      if (!t.textContent.trim() || el.closest('.bg,.house-lights,.nav,script,style,.visually-hidden') || sticky.some(s => s.contains(el))) continue;
      rg.selectNodeContents(t);
      const r = rg.getBoundingClientRect();
      if (r.width) rect(r, '#0f0');
    }
    gl.activeTexture(33984); gl.bindTexture(3553, tex);
    gl.texImage2D(3553, 0, 6408, 6408, 5121, mc);
    if (past && isPaused()) once();
  }
  const later = () => { clearTimeout(bt); bt = setTimeout(build, 120); };

  let mx = .5, my = .5, tx = .5, ty = .5, e = 0, sv = 0, sy = scrollY, last = -99, past = !hero, vis = 1, rm = null, pend = null, dead = 0, shown = 0, n = 0, acc = 0;
  function draw(t, dt) {
    const k = (lite ? .4 : .5) * Math.min(devicePixelRatio || 1, 2), iw = innerWidth, ih = innerHeight;
    const W = Math.max(1, Math.round(iw * k)), H = Math.max(1, Math.round(ih * k));
    if (W !== cv.width || H !== cv.height) { cv.width = W; cv.height = H; gl.viewport(0, 0, W, H); }
    if (t - last > 6) { tx = .5 + .3 * Math.sin(t * .21); ty = .5 + .2 * Math.sin(t * .17 + 1); } // idle or between touches: slow Lissajous
    if (dt) {
      sv = ease(sv, Math.max(-1, Math.min(1, (scrollY - sy) / ih / dt * .3)), dt); sy = scrollY;
      e = Math.max(e * Math.exp(-dt * 2.5), Math.min(1, Math.abs(sv) * .6));
      mx = ease(mx, tx, dt); my = ease(my, ty, dt);
    } else { mx = tx; my = ty; sv = e = 0; }
    const dh = mh;
    gl.uniform2f(uR, W, H); gl.uniform2f(uM, mx + sv * .12, my); gl.uniform1f(uT, t); gl.uniform1f(uE, e); gl.uniform1f(uV, sv);
    gl.uniform1f(uS, scrollY / ih); gl.uniform2f(uMo, scrollY / dh, ih / dh);
    gl.drawArrays(4, 0, 3);
    if (!shown) { shown = 1; root.classList.add('bg-gl'); }
  }
  const tick = (t, dt) => { acc += dt; if (lite && n++ & 1) return; draw(t, acc); acc = 0; };
  const once = () => {
    if (pend || dead) return;
    pend = addTask(() => { draw(STILL, 0); pend(); pend = null; });
  };
  function update() {
    if (dead) return;
    const p = isPaused();
    if (past && vis && !p) { if (!rm) rm = addTask(tick); }
    else if (rm) { rm(); rm = null; }
    if (past && vis && p) once();
  }
  new IntersectionObserver(es => { vis = es[0].isIntersecting; update(); }).observe(cv);
  if (hero) new IntersectionObserver(es => { past = es[0].intersectionRatio < .35; update(); }, { threshold: [0, .35] }).observe(hero);
  onMotionChange(update);
  build(); later();
  document.fonts && document.fonts.ready.then(later);
  addEventListener('load', later); addEventListener('resize', later, { passive: true }); addEventListener('toggle', later, true);
  new ResizeObserver(later).observe(document.body);
  const redo = () => { if (past && isPaused()) once(); };
  addEventListener('resize', redo, { passive: true });
  addEventListener('scroll', redo, { passive: true });
  const aim = (x, y, jump) => {
    if (isPaused()) return;
    const nx = x / innerWidth, ny = 1 - y / innerHeight;
    e = Math.max(e, Math.min(1, Math.hypot(nx - tx, ny - ty) * 60));
    tx = nx; ty = ny; last = performance.now() / 1000;
    if (jump) e = Math.max(e, .6);
  };
  addEventListener('pointermove', ev => aim(ev.clientX, ev.clientY), { passive: true });
  addEventListener('pointerdown', ev => aim(ev.clientX, ev.clientY, 1), { passive: true });
  addEventListener('touchmove', ev => aim(ev.touches[0].clientX, ev.touches[0].clientY), { passive: true });
  cv.addEventListener('webglcontextlost', e => {
    e.preventDefault(); dead = 1; // the old blobs show until it comes back
    if (rm) { rm(); rm = null; }
    if (pend) { pend(); pend = null; }
    root.classList.remove('bg-gl');
  });
  cv.addEventListener('webglcontextrestored', () => {
    try { setup(); } catch (err) { console.warn('bg: restore failed', err); return; }
    dead = 0; shown = 0; cv.width = 0; // the next draw re-adds .bg-gl
    build(); update();
  });
}
