import * as C from './core.js';
import {createCube3D, SKINS} from './cube3d.js';
import {Smart, isNative, Diag} from './ble.js';
import {SETS, SET_ORDER, LESSONS} from './data.js';
import {artAcademy, artGuided, artAlgs, artTimer, llDiagram} from './art.js';
import workerSrc from './gen/worker.wjs';

// ---------- helpers ----------
const $ = id => document.getElementById(id);
const esc = s => String(s).replace(/[&<>"']/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c]));
const svg = id => `<svg class="i"><use href="#${id}"/></svg>`;
const store = {
  get(k, d) { try { const v = localStorage.getItem('ct.' + k); return v ? JSON.parse(v) : d; } catch (e) { return d; } },
  set(k, v) { try { localStorage.setItem('ct.' + k, JSON.stringify(v)); } catch (e) {} },
};
const settings = Object.assign({name: 'נועם', speed: 1, hl: true, gyroOn: true, arrows: true, insp: false, skin: 'classic', ghost: true, letters: true, sound: true, fingers: true, test: false}, store.get('settings', {}));
delete settings.gyro;
const saveSettings = () => store.set('settings', settings);
function toast(t, ms) { const e = $('toast'); e.textContent = t; e.classList.add('show'); clearTimeout(toast.t); toast.t = setTimeout(() => e.classList.remove('show'), ms || 2400); }
function vibrate(ms) { try { if (window.CubeNative && window.CubeNative.vibrate) window.CubeNative.vibrate(ms); else if (navigator.vibrate) navigator.vibrate(ms); } catch (e) {} }
const FACE_HE = {U: 'עליונה', D: 'תחתונה', R: 'ימנית', L: 'שמאלית', F: 'קדמית', B: 'אחורית'};
const moveText = m => 'פאה ' + FACE_HE[C.FACES[(m / 3) | 0]] + ' · ' + (m % 3 === 0 ? 'עם כיוון השעון' : m % 3 === 1 ? 'חצי סיבוב' : 'נגד כיוון השעון');
function fmtT(ms) { if (ms == null) return '—'; if (!isFinite(ms)) return 'DNF'; const s = ms / 1000; if (s < 60) return s.toFixed(2); const m = Math.floor(s / 60); return m + ':' + (s - m * 60).toFixed(2).padStart(5, '0'); }
function aoN(list, n) {
  if (list.length < n) return null;
  const a = list.slice(-n).map(s => s.t).sort((x, y) => x - y), k = Math.max(1, Math.ceil(n * 0.05));
  const mid = a.slice(k, n - k); return mid.reduce((x, y) => x + y, 0) / mid.length;
}
const solves = () => store.get('solves', []);

// ---------- 3D cube ----------
const cube = createCube3D($('gl'));
cube.setSpeed(settings.speed);
setTimeout(() => C.initTables(), 50);

// ---------- Kociemba worker ----------
let worker = null, wid = 0; const wcb = new Map();
function solver(cmd, data) {
  if (!worker) {
    try {
      worker = new Worker(URL.createObjectURL(new Blob([workerSrc], {type: 'text/javascript'})));
      worker.onmessage = e => { const p = wcb.get(e.data.id); if (p) { wcb.delete(e.data.id); e.data.ok ? p.res(e.data) : p.rej(new Error(e.data.error)); } };
      worker.onerror = e => { for (const p of wcb.values()) p.rej(new Error('solver')); wcb.clear(); };
    } catch (e) { return Promise.reject(e); }
  }
  return new Promise((res, rej) => { const id = ++wid; wcb.set(id, {res, rej}); worker.postMessage(Object.assign({id, cmd}, data || {})); });
}
let solverReady = false;
setTimeout(() => solver('init').then(() => { solverReady = true; }).catch(() => {}), 1200);
function randomMoves(n) {
  const out = []; let p = -1, pp = -1;
  while (out.length < n) { const m = (Math.random() * 18) | 0, f = (m / 3) | 0;
    if (p >= 0 && (f === ((p / 3) | 0) || (pp >= 0 && f === ((pp / 3) | 0) && f % 3 === ((p / 3) | 0) % 3))) continue; out.push(m); pp = p; p = m; }
  return out;
}
async function genScramble() {
  if (solverReady) { try { const r = await solver('random'); return C.invertMoves(C.parseAlg(r.solution)); } catch (e) {} }
  return randomMoves(22);
}

// ---------- tracker: follows a move sequence from a start state (handles double turns & mistakes) ----------
function makeTracker(start, moves) {
  const states = [start]; for (const m of moves) states.push(C.mult(states[states.length - 1], C.MOVES[m]));
  const idx = new Map(); states.forEach((s, i) => { const k = C.stateKey(s); if (!idx.has(k)) idx.set(k, i); });
  const half = new Map();
  moves.forEach((m, i) => { if (m % 3 === 1) { for (const q of [m - 1, m + 1]) { const k = C.stateKey(C.mult(states[i], C.MOVES[q])); if (!half.has(k)) half.set(k, i); } } });
  const t = {
    states, moves, i: 0, half: -1, off: [], get done() { return t.i === moves.length && !t.off.length && t.half < 0; },
    status: '',
    step(m, s) {
      const k = C.stateKey(s), bi = t.i, bh = t.half, bo = t.off.length;
      if (idx.has(k)) { t.i = idx.get(k); t.half = -1; t.off = []; }
      else if (half.has(k)) { t.i = half.get(k); t.half = t.i; t.off = []; }
      else t.off = C.simplify(t.off.concat([m]));
      if (t.off.length > bo || (t.off.length && t.off.length >= bo && bo)) t.status = 'bad';
      else if (bo && !t.off.length) t.status = 'fixed';
      else if (t.off.length < bo) t.status = 'undo';
      else if (t.i > bi || (t.half >= 0 && bh < 0 && t.i === bi)) t.status = 'ok';
      else t.status = 'bad';
      return t;
    },
    fix() { return C.invertMoves(t.off); },
  };
  return t;
}
function trackerHTML(t, label) {
  if (t.off.length) return `<span class="lbl">טעות – חזור אחורה:</span>` + t.fix().map(m => `<span class="s fix">${C.moveName(m)}</span>`).join('');
  return (label ? `<span class="lbl">${label}</span>` : '') + t.moves.map((m, i) => `<span class="s ${i < t.i ? 'done' : i === t.i ? (t.half === i ? 'half' : 'cur') : ''}">${C.moveName(m)}</span>`).join('');
}

// ---------- sound ----------
const SND = {
  ctx: null,
  ensure() { if (!this.ctx) { try { this.ctx = new (window.AudioContext || window.webkitAudioContext)(); } catch (e) { return null; } } if (this.ctx.state === 'suspended') this.ctx.resume(); return this.ctx; },
  tone(f, d, type, g, delay) {
    if (!settings.sound) return; const c = this.ensure(); if (!c) return;
    const o = c.createOscillator(), a = c.createGain(), t = c.currentTime + (delay || 0);
    o.type = type || 'sine'; o.frequency.setValueAtTime(f, t);
    a.gain.setValueAtTime(0.0001, t); a.gain.exponentialRampToValueAtTime(g || 0.08, t + 0.01); a.gain.exponentialRampToValueAtTime(0.0001, t + d);
    o.connect(a); a.connect(c.destination); o.start(t); o.stop(t + d + 0.02);
  },
  good() { this.tone(1320, 0.07, 'sine', 0.035); },
  bad() { this.tone(180, 0.16, 'square', 0.05); this.tone(150, 0.16, 'square', 0.04, 0.08); },
  stage() { this.tone(880, 0.12, 'sine', 0.07); this.tone(1320, 0.18, 'sine', 0.06, 0.09); },
  win() { [660, 880, 1100, 1320].forEach((f, i) => this.tone(f, 0.22, 'triangle', 0.07, i * 0.09)); },
};
addEventListener('pointerdown', () => { if (settings.sound) SND.ensure(); }, {once: true});
// ---------- confetti ----------
const fx = document.createElement('canvas'); fx.className = 'fx'; document.body.appendChild(fx);
let parts = [], fxRun = false;
function confetti(n, x, y) {
  const W = fx.width = innerWidth * 2, H = fx.height = innerHeight * 2; const cols = ['#ffd21f', '#12b85c', '#1f6fe8', '#ff6a1a', '#e2263c', '#ffffff', '#8f7dff'];
  const cx = (x != null ? x : innerWidth * 0.25) * 2, cy = (y != null ? y : innerHeight * 0.45) * 2;
  for (let i = 0; i < (n || 90); i++) { const a = Math.random() * Math.PI * 2, v = 8 + Math.random() * 16; parts.push({x: cx, y: cy, vx: Math.cos(a) * v, vy: Math.sin(a) * v - 10, s: 8 + Math.random() * 10, r: Math.random() * 6, vr: (Math.random() - .5) * .4, c: cols[i % cols.length], life: 1}); }
  if (!fxRun) { fxRun = true; requestAnimationFrame(fxLoop); }
}
function fxLoop() {
  const g = fx.getContext('2d'); g.clearRect(0, 0, fx.width, fx.height);
  parts = parts.filter(p => p.life > 0);
  for (const p of parts) { p.vy += 0.9; p.vx *= 0.985; p.x += p.vx; p.y += p.vy; p.r += p.vr; p.life -= 0.012; g.save(); g.globalAlpha = Math.max(0, Math.min(1, p.life * 1.5)); g.translate(p.x, p.y); g.rotate(p.r); g.fillStyle = p.c; g.fillRect(-p.s / 2, -p.s / 2, p.s, p.s * 0.7); g.restore(); }
  if (parts.length) requestAnimationFrame(fxLoop); else { fxRun = false; g.clearRect(0, 0, fx.width, fx.height); }
}
// ---------- feedback for a physical move against a tracker ----------
const GREEN = 0x22e08a, RED = 0xff2d55, AMBER = 0xffb020;
function feedbackColor(st) {
  if (st === 'ok' || st === 'fixed') { SND.good(); vibrate(8); return GREEN; }
  if (st === 'bad') { SND.bad(); vibrate(60); flashScreen('bad'); return RED; }
  if (st === 'undo') return AMBER;
  return null;
}
function flashScreen(kind) { const st = $('stage'); st.classList.remove('fb-bad', 'fb-ok'); void st.offsetWidth; st.classList.add(kind === 'bad' ? 'fb-bad' : 'fb-ok'); }
// ---------- finger-trick hints ----------
const FINGERS = {
  "R": 'יד ימין · שורש כף היד מסובב למעלה', "R'": 'יד ימין · שורש כף היד למטה', "R2": 'יד ימין · שתי תנועות שורש כף יד',
  "L": 'יד שמאל · שורש כף היד למטה', "L'": 'יד שמאל · שורש כף היד למעלה', "L2": 'יד שמאל · פעמיים',
  "U": 'אצבע מורה ימנית מושכת שמאלה', "U'": 'אצבע מורה שמאלית מושכת ימינה', "U2": 'שתי משיכות מורה ברצף',
  "D": 'קמיצה שמאלית מושכת לכיוונך', "D'": 'קמיצה ימנית מושכת לכיוונך', "D2": 'קמיצה פעמיים',
  "F": 'אגודל ימני דוחף למעלה', "F'": 'אגודל שמאלי דוחף למעלה', "F2": 'שתי דחיפות אגודל',
  "B": 'קמיצה ימנית מאחור מושכת', "B'": 'קמיצה שמאלית מאחור מושכת', "B2": 'פעמיים מאחור',
};
// ---------- algorithm triggers ----------
const TRIGGERS = [["R U R' U'", 'סקסי'], ["U R U' R'", 'סקסי הפוך'], ["R' F R F'", 'פטיש'], ["F R' F' R", 'פטיש הפוך'], ["R U2 R'", 'בית'], ["R U R'", 'הכנסה'], ["R U' R'", 'הכנסה הפוכה'], ["r U R' U'", 'סקסי רחב'], ["F R U R' U' F'", 'צלב צהוב']];
function algHTML(alg) {
  const tk = alg.trim().split(/\s+/); let out = '', i = 0;
  while (i < tk.length) {
    let hit = null;
    for (const [seq, name] of TRIGGERS) { const st = seq.split(' '); if (st.length <= tk.length - i && st.every((x, j) => x === tk[i + j]) && (!hit || st.length > hit[0].length)) hit = [st, name]; }
    if (hit) { out += `<span class="trg"><i>${hit[1]}</i>${hit[0].join(' ')}</span>`; i += hit[0].length; }
    else { out += `<span class="tk">${esc(tk[i])}</span>`; i++; }
  }
  return `<div class="algx mono">${out}</div>`;
}
const chip = (m, cls, i) => `<button class="mvc f-${C.FACES[(m / 3) | 0]} ${cls || ''}" ${i != null ? `data-i="${i}"` : ''}>${C.moveName(m)}</button>`;
// ---------- algorithm player: step / play at a chosen speed, with arrows before each turn ----------
const SPEEDS = [0.25, 0.5, 1, 1.5, 2];
function algPlayer(el, opt) {
  const {start, moves, labels, autoplay} = opt; let i = 0, playing = false, timer = 0, loop = false, dead = false;
  const sp = () => settings.speed;
  const dur = m => (m % 3 === 1 ? 560 : 400) / sp();
  function render() {
    if (dead) return;
    el.innerHTML = `<div class="mvs">${moves.map((m, k) => (labels && labels[k] ? `<span class="stl">${labels[k]}</span>` : '') + chip(m, k < i ? 'past' : k === i ? 'cur' : '', k)).join('')}</div>
      <div class="pl gl"><div class="seg sm">${SPEEDS.map(v => `<button data-sp="${v}" class="mono ${v === sp() ? 'act' : ''}">${v}×</button>`).join('')}</div><span class="sp"></span>
      <button class="cb" data-a="rs" aria-label="מההתחלה">${svg('i-rep')}</button><button class="cb" data-a="pv" ${i <= 0 ? 'disabled' : ''}>${svg('i-prev')}</button><button class="cb play" data-a="pl">${svg(playing ? 'i-pause' : 'i-play')}</button><button class="cb" data-a="nx" ${i >= moves.length ? 'disabled' : ''}>${svg('i-next')}</button><button class="cb ${loop ? 'on' : ''}" data-a="lp" aria-label="חזרה">${svg('i-loop')}</button></div>`;
    el.querySelectorAll('[data-sp]').forEach(b => b.onclick = () => { settings.speed = +b.dataset.sp; cube.setSpeed(settings.speed); saveSettings(); render(); });
    el.querySelectorAll('.mvc').forEach(b => b.onclick = () => { stop(); i = +b.dataset.i; cube.snap(C.applyMoves(start, moves.slice(0, i))); render(); });
    const A = a => el.querySelector(`[data-a="${a}"]`);
    A('rs').onclick = restart; A('pv').onclick = () => { stop(); back(); }; A('nx').onclick = () => { stop(); fwd(); }; A('pl').onclick = toggle; A('lp').onclick = () => { loop = !loop; render(); };
    if (i < moves.length) setReadout(C.moveName(moves[i]), moveText(moves[i]) + '  ·  ' + (i + 1) + '/' + moves.length, false, moves[i]);
    else setReadout('סיום', 'לחץ על החץ המעגלי כדי לראות שוב', true);
  }
  function fwd() { if (i < moves.length) { cube.move(moves[i], false, null, dur(moves[i])); i++; render(); } }
  function back() { if (i > 0) { i--; const m = C.invertMoves([moves[i]])[0]; cube.move(m, false, null, dur(m)); render(); } }
  function stop() { playing = false; clearTimeout(timer); }
  function restart() { stop(); i = 0; cube.snap(start); render(); }
  function toggle() { if (playing) { stop(); render(); return; } if (i >= moves.length) { i = 0; cube.snap(start); } playing = true; render(); tick(); }
  function tick() {
    if (!playing || dead) return;
    if (i >= moves.length) {
      if (loop) { timer = setTimeout(() => { if (!playing) return; i = 0; cube.snap(start); render(); timer = setTimeout(tick, 500 / sp()); }, 1100); return; }
      playing = false; render(); return;
    }
    timer = setTimeout(() => { if (!playing) return; fwd(); timer = setTimeout(tick, dur(moves[i - 1]) + 120 / sp()); }, 420 / sp());
  }
  cube.snap(start); render(); if (autoplay) toggle();
  return {destroy() { dead = true; stop(); setReadout(null); }};
}

// ---------- streak & achievements ----------
const today = () => { const d = new Date(); return d.getFullYear() + '-' + (d.getMonth() + 1) + '-' + d.getDate(); };
function markDay() { const d = store.get('days', []); const t = today(); if (!d.includes(t)) { d.push(t); store.set('days', d.slice(-400)); checkAch(); } }
function streak() {
  const set = new Set(store.get('days', [])); let n = 0; const d = new Date();
  if (!set.has(today())) d.setDate(d.getDate() - 1);
  while (set.has(d.getFullYear() + '-' + (d.getMonth() + 1) + '-' + d.getDate())) { n++; d.setDate(d.getDate() - 1); }
  return n;
}
const ACH = [
  ['first', 'פתרון ראשון', 'סיימת פתרון בטיימר', d => d.list.length >= 1],
  ['ten', '10 פתרונות', 'עשרה פתרונות בטיימר', d => d.list.length >= 10],
  ['fifty', '50 פתרונות', 'חמישים פתרונות', d => d.list.length >= 50],
  ['sub60', 'מתחת לדקה', 'פתרון מתחת ל-60 שניות', d => d.best < 60000],
  ['sub30', 'מתחת ל-30', 'פתרון מתחת ל-30 שניות', d => d.best < 30000],
  ['sub20', 'מתחת ל-20', 'פתרון מתחת ל-20 שניות', d => d.best < 20000],
  ['sub15', 'מתחת ל-15', 'פתרון מתחת ל-15 שניות', d => d.best < 15000],
  ['ao5', 'ממוצע יציב', 'ao5 מתחת ל-40 שניות', d => d.a5 != null && d.a5 < 40000],
  ['tps3', 'אצבעות מהירות', 'פתרון עם 3 TPS ומעלה', d => d.list.some(s => s.n && s.n / (s.t / 1000) >= 3)],
  ['eff', 'חסכוני', 'פתרון ב-60 מהלכים או פחות', d => d.list.some(s => s.n && s.n <= 60)],
  ['acad', 'בוגר האקדמיה', 'סיימת את כל השיעורים', d => d.lessons >= LESSONS.length],
  ['oll2', 'OLL בשני שלבים', 'יודע את כל 10 האלגוריתמים', d => SETS.oll2.cases.every(c => (d.algs[c.id] || {}).known)],
  ['pll2', 'PLL בשני שלבים', 'יודע את כל 6 האלגוריתמים', d => SETS.pll2.cases.every(c => (d.algs[c.id] || {}).known)],
  ['pllf', 'PLL מלא', 'יודע את כל 21 ה-PLL', d => SETS.pll.cases.every(c => (d.algs[c.id] || {}).known)],
  ['st3', 'רצף 3 ימים', 'התאמנת 3 ימים ברצף', d => d.streak >= 3],
  ['st7', 'שבוע ברצף', 'התאמנת 7 ימים ברצף', d => d.streak >= 7],
];
function achData() { const list = solves(); return {list, best: list.length ? Math.min(...list.map(s => s.t)) : Infinity, a5: aoN(list, 5), lessons: store.get('lessons', []).length, algs: store.get('algs', {}), streak: streak()}; }
function checkAch() {
  const got = store.get('ach', []), d = achData(); let neu = null;
  for (const [id, title, , test] of ACH) if (!got.includes(id) && test(d)) { got.push(id); neu = title; }
  if (neu) { store.set('ach', got); setTimeout(() => { toast('הישג חדש: ' + neu, 3000); SND.win(); confetti(70); }, 300); }
}

// ---------- live smart-cube state ----------
let live = null, screen = null;
Smart.on('move', ev => {
  const ms = C.wcaToOurs(C.parseAlg(ev.move)); if (!ms.length || !live) return;
  const prev = live; live = C.mult(live, C.MOVES[ms[0]]);
  const handled = screen && screen.onMove && screen.onMove(ms[0], prev);
  if (!handled) { if (cube.idle() && !C.sameState(cube.state, prev)) cube.snap(prev); cube.move(ms[0], true); }
});
Smart.on('facelets', ev => {
  const st = C.fromFacelets(C.wcaFaceletsToOurs(ev.facelets)); if (!st) return;
  const first = !live; live = st;
  if (screen && screen.onSync) screen.onSync(first); else cube.snap(live);
});
Smart.on('status', s => { if (s === 'off') { live = null; stopGyro(); } renderDev(); if (screen && screen.onStatus) screen.onStatus(s); });
// Gyro: map GAN frame (+X red, +Y blue, +Z white) to the view, calibrate to "yellow up, green front",
// smooth in the render loop and lead the motion slightly to hide Bluetooth latency.
const GY = {ref: null, prev: null, prevT: 0, last: 0, flip: null, tmp: null, out: null};
function stopGyro() { GY.ref = null; GY.prev = null; GY.last = 0; cube.setGyroTarget(null); renderGyroBtn(); }
function calibrateGyro() { GY.ref = null; toast('כויל – החזק צהוב למעלה וירוק מקדימה'); vibrate(20); }
Smart.on('gyro', ev => {
  if (!settings.gyroOn || !ev.quaternion) return;
  const T = cube.THREE, q = ev.quaternion, now = performance.now();
  if (!GY.flip) { GY.flip = new T.Quaternion().setFromAxisAngle(new T.Vector3(0, 0, 1), Math.PI); GY.tmp = new T.Quaternion(); GY.out = new T.Quaternion(); }
  const A = new T.Quaternion(q.x, q.z, -q.y, q.w).normalize().multiply(GY.flip);
  const firstSeen = !GY.last; GY.last = now;
  if (!GY.ref) GY.ref = A.clone().invert();
  let P = A;
  if (GY.prev) {
    const dtE = now - GY.prevT;
    if (dtE > 4 && dtE < 160) {
      const lead = Math.min(1.6, 45 / dtE);
      const d = A.clone().multiply(GY.prev.clone().invert());
      if (d.w < 0) { d.x = -d.x; d.y = -d.y; d.z = -d.z; d.w = -d.w; }
      P = new T.Quaternion().slerp(d, lead).multiply(A);
    }
  }
  GY.prev = A; GY.prevT = now;
  GY.out.copy(cube.defaultQuat()).multiply(GY.tmp.copy(GY.ref).multiply(P));
  cube.setGyroTarget(GY.out);
  if (firstSeen) renderGyroBtn();
});
setInterval(() => { if (GY.last && performance.now() - GY.last > 1500) GY.prev = null; }, 1000);
function renderGyroBtn() { const b = $('gyroBtn'); if (b) b.style.display = GY.last && settings.gyroOn ? '' : 'none'; }
cube.onDoubleTap(() => { if (cube.gyroActive()) calibrateGyro(); else cube.resetView(); });
function renderDev() {
  const d = $('dev'), on = Smart.status === 'on';
  d.classList.toggle('on', on);
  $('devTxt').textContent = on ? (Smart.name || 'GAN') + (Smart.battery != null ? ' · ' + Smart.battery + '%' : '') : Smart.status === 'connecting' ? 'מתחבר…' : 'חבר קובייה';
}
$('dev').onclick = () => openDevice();

// ---------- sheets ----------
const dlg = $('dlg'); let sheetCleanup = null;
function sheet(html, mount) { if (sheetCleanup) { const f = sheetCleanup; sheetCleanup = null; f(); } $('dlgBody').innerHTML = html; if (!dlg.open) dlg.showModal(); $('dlgBody').querySelectorAll('[data-close]').forEach(b => b.onclick = closeSheet); if (mount) mount($('dlgBody')); }
function closeSheet() { if (dlg.open) dlg.close(); }
dlg.addEventListener('close', () => { if (sheetCleanup) { const f = sheetCleanup; sheetCleanup = null; f(); } });
dlg.addEventListener('click', e => { if (e.target === dlg) closeSheet(); });
function confirmSheet(title, text, okLabel) {
  return new Promise(res => {
    sheet(`<h3>${title}</h3><p>${text}</p><div class="acts2"><button class="btn dark" id="cOk">${okLabel}</button><button class="btn" id="cNo">ביטול</button></div>`, b => {
      b.querySelector('#cOk').onclick = () => { res(true); closeSheet(); };
      b.querySelector('#cNo').onclick = () => { res(false); closeSheet(); };
    });
  });
}
function askMac(saved) {
  return new Promise(res => {
    sheet(`<h3>כתובת הקובייה</h3><p>הדפדפן לא חשף את כתובת ה-MAC. אפשר למצוא אותה ב-chrome://bluetooth-internals ליד שם הקובייה.</p><input type="text" id="macIn" value="${esc(saved || '')}" placeholder="AB:12:CD:34:EF:56"><div class="acts2"><button class="btn pri" id="mOk">התחבר</button><button class="btn" id="mNo">ביטול</button></div>`, b => {
      b.querySelector('#mOk').onclick = () => { const v = b.querySelector('#macIn').value.trim(); res(v || null); };
      b.querySelector('#mNo').onclick = () => { res(null); closeSheet(); };
    });
  });
}
const ERR = {perm: 'צריך לאשר הרשאת בלוטות׳ כדי לחבר את הקובייה.', off: 'הבלוטות׳ כבוי. הדלק אותו ונסה שוב.', nobt: 'אין בלוטות׳ במכשיר הזה.'};
function openDevice() {
  if (Smart.status === 'on') {
    sheet(`<h3>${esc(Smart.name || 'קובייה חכמה')}</h3><p>מחוברת${Smart.battery != null ? ' · סוללה ' + Smart.battery + '%' : ''}${Smart.mac ? ' · <span class="mono">' + esc(Smart.mac) + '</span>' : ''}</p>
      <div class="rowx"><div><b>הקובייה פתורה אבל באפליקציה לא?</b><small>פתור אותה ביד ולחץ כאן כדי לאפס את המעקב</small></div><button class="btn" id="dReset">${svg('i-sync')}אפס לפתור</button></div>
      <div class="rowx"><div><b>סנכרון מצב</b><small>קורא מחדש את מצב הקובייה</small></div><button class="btn" id="dSync">${svg('i-sync')}סנכרן</button></div>
      <div class="rowx"><div><b>ג׳יירו</b><small id="dGyro"></small></div><button class="btn" id="dCal">${svg('i-target')}כייל</button></div>
      <div class="diag mono" id="dDiag"></div>
      <div class="acts2"><button class="btn" id="dCopy">העתק אבחון</button><button class="btn dark" id="dOff">נתק</button><button class="btn" data-close>סגור</button></div>`, b => {
      const upd = () => { const g = b.querySelector('#dGyro'); if (!g) return; g.textContent = gyroStatus(); b.querySelector('#dDiag').textContent = diagText(); };
      upd(); const iv = setInterval(upd, 500); sheetCleanup = () => clearInterval(iv);
      b.querySelector('#dCal').onclick = () => { calibrateGyro(); };
      b.querySelector('#dCopy').onclick = () => copyText(diagText());
      b.querySelector('#dReset').onclick = async () => { await Smart.markSolved(); toast('המעקב אופס למצב פתור'); closeSheet(); };
      b.querySelector('#dSync').onclick = () => { Smart.requestFacelets(); toast('מסנכרן'); closeSheet(); };
      b.querySelector('#dOff').onclick = async () => { await Smart.disconnect(); closeSheet(); };
    });
    return;
  }
  if (!isNative) {
    sheet(`<h3>חיבור קובייה חכמה</h3><p>מדליקים את הקובייה, לוחצים "חפש" ובוחרים אותה מהרשימה.</p><div class="acts2"><button class="btn pri" id="bGo">${svg('i-bt')}חפש קובייה</button><button class="btn" data-close>ביטול</button></div>`, b => {
      b.querySelector('#bGo').onclick = async () => {
        try { await Smart.connect(null, askMac); closeSheet(); toast('מחובר'); }
        catch (e) { sheet(`<h3>החיבור נכשל</h3><p>${esc(e.message || e)}</p><div class="acts2"><button class="btn" data-close>סגור</button></div>`); }
      };
    });
    return;
  }
  const saved = store.get('dev', null); let found = [], stop = null, busy = false, auto = null;
  const sig = r => { const n = r > -60 ? 4 : r > -72 ? 3 : r > -84 ? 2 : 1; return `<span class="sig">${[1, 2, 3, 4].map(k => `<i class="${k <= n ? 'on' : ''}" style="height:${k * 3 + 2}px"></i>`).join('')}</span>`; };
  const draw = () => {
    const box = $('devs'); if (!box || busy) return;
    box.innerHTML = found.length ? found.map((d, i) => `<button class="devrow" data-i="${i}">${svg('i-cube')}<b>${esc(d.name)}</b>${sig(d.rssi)}</button>`).join('') : '<span class="busy">מחפש קוביות… סובב פאה כדי להעיר את הקובייה</span>';
    box.querySelectorAll('.devrow').forEach(el => el.onclick = () => pick(found[+el.dataset.i]));
  };
  const pick = async d => {
    if (busy) return; busy = true; clearTimeout(auto); if (stop) stop();
    $('devs').innerHTML = `<span class="busy">מתחבר ל-${esc(d.name)}…</span>`;
    try { await Smart.connect(d); store.set('dev', {id: d.id, name: d.name}); closeSheet(); toast('מחובר ל-' + d.name); vibrate(30); }
    catch (e) { busy = false; $('devs').innerHTML = `<span style="color:var(--bad)">${esc(e.message || 'החיבור נכשל')}</span>`; setTimeout(() => { if (dlg.open) startScan(); }, 1800); }
  };
  const startScan = () => {
    found = []; draw();
    stop = Smart.scan(d => {
      if (found.some(x => x.id === d.id)) return; found.push(d); draw();
      if (saved && d.id === saved.id) pick(d);
      else if (found.length === 1) { clearTimeout(auto); auto = setTimeout(() => { if (found.length === 1) pick(found[0]); }, 1800); }
    }, () => { if (!found.length && $('devs')) $('devs').innerHTML = `<span>לא נמצאה קובייה.</span> <button class="btn" id="again">חפש שוב</button>`; const a = $('again'); if (a) a.onclick = startScan; },
    code => { if ($('devs')) $('devs').innerHTML = `<span style="color:var(--bad)">${ERR[code] || 'שגיאת בלוטות׳ (' + esc(code) + ')'}</span> <button class="btn" id="again">נסה שוב</button>`; const a = $('again'); if (a) a.onclick = startScan; });
  };
  sheet(`<h3>חיבור קובייה חכמה</h3><p>מדליקים את הקובייה. האפליקציה תתחבר לבד ותזכור אותה לפעם הבאה.</p><div class="devs" id="devs"></div><div class="acts2"><button class="btn" data-close>ביטול</button></div>`, () => startScan());
  sheetCleanup = () => { clearTimeout(auto); if (stop) stop(); };
}
// silent reconnect to the saved cube on launch
function autoReconnect() {
  const saved = store.get('dev', null); if (!isNative || !saved || Smart.status !== 'off') return;
  let stop = null; const to = setTimeout(() => stop && stop(), 12000);
  stop = Smart.scan(d => { if (d.id === saved.id) { clearTimeout(to); stop(); Smart.connect(d).then(() => toast('מחובר ל-' + d.name)).catch(() => {}); } }, () => {}, () => {});
}

// ---------- diagnostics ----------
function gyroStatus() {
  if (!settings.gyroOn) return 'כבוי בהגדרות';
  if (Diag.gyro > 0) return 'עובד · ' + Diag.gyro + ' עדכונים התקבלו';
  if (Diag.hw && Diag.hw.gyroSupported === false && Diag.gen === 'gen4') return 'לא התקבלו נתונים – הקובייה מדווחת שהיא לא שולחת ג׳יירו';
  if (Diag.gen === 'gen3') return 'הקובייה מחוברת בפרוטוקול gen3 שלא כולל ג׳יירו – צריך את האבחון כדי להוסיף תמיכה';
  return 'עוד לא התקבלו נתוני ג׳יירו – סובב את כל הקובייה ביד';
}
function diagText() {
  const types = Object.entries(Diag.types).map(([t, n]) => (+t).toString(16).padStart(2, '0') + ':' + n).join(' ');
  const unk = Object.entries(Diag.unknown).map(([t, h]) => '  ' + (+t).toString(16).padStart(2, '0') + ' → ' + h).join('\n');
  const hw = Diag.hw ? `${Diag.hw.hardwareName || '?'} hw ${Diag.hw.hardwareVersion || '?'} sw ${Diag.hw.softwareVersion || '?'} gyro=${Diag.hw.gyroSupported}` : 'none';
  return `protocol: ${Diag.gen || '?'} | name: ${Smart.name || '?'}\nhardware: ${hw}\nmsgs: ${Diag.msgs} | moves: ${Diag.moves} | gyro: ${Diag.gyro}\ntypes: ${types || '-'}\nunknown:\n${unk || '  -'}`;
}
function copyText(t) {
  try { if (window.CubeNative && window.CubeNative.copyText) { window.CubeNative.copyText(t); toast('הועתק – הדבק לי בצ׳אט'); return; } } catch (e) {}
  if (navigator.clipboard) navigator.clipboard.writeText(t).then(() => toast('הועתק'), () => toast('ההעתקה נכשלה'));
}

// ---------- notation guide (side sheet, cube stays visible) ----------
function openNotation() {
  const saved = cube.state; let tm = [];
  const rows = [['R', 'ימין'], ['L', 'שמאל'], ['U', 'למעלה'], ['D', 'למטה'], ['F', 'קדימה'], ['B', 'אחורה']];
  dlg.classList.add('side');
  sheet(`<h3>מדריך מהלכים</h3><p>כל אות היא פאה. בלי סימן = עם כיוון השעון כשמסתכלים ישר על הפאה, ' = נגד, 2 = חצי סיבוב. לחץ כדי לראות על הקובייה.</p>
    ${rows.map(([f, he]) => `<div class="nrow"><b class="mono">${f}</b><span>${he}</span><div class="mono">${[f, f + "'", f + '2'].map(m => `<button class="mvc" data-n="${m}">${m}</button>`).join('')}</div></div>`).join('')}
    <div class="acts2"><button class="btn" data-close>סגור</button></div>`, b => {
    b.querySelectorAll('[data-n]').forEach(el => el.onclick = () => {
      tm.forEach(clearTimeout); tm = [];
      const m = C.moveFromName(el.dataset.n); cube.setHighlight(null); cube.snap(C.solved());
      setReadout(el.dataset.n, moveText(m), false, m);
      tm.push(setTimeout(() => cube.move(m), 450), setTimeout(() => cube.snap(C.solved()), 1700), setTimeout(() => cube.move(m), 2000));
    });
  });
  sheetCleanup = () => { tm.forEach(clearTimeout); dlg.classList.remove('side'); setReadout(null); cube.snap(saved); if (screen && screen.refresh) screen.refresh(); };
}
$('helpBtn').onclick = openNotation;
$('gyroBtn').onclick = calibrateGyro;

// ---------- chrome: top bar, nav, readout ----------
const TITLES = {academy: 'אקדמיה', guided: 'אימון מודרך', trainer: 'מאמן אלגוריתמים', timer: 'טיימר', progress: 'התקדמות', settings: 'הגדרות', skins: 'מראה הקובייה', replay: 'שחזור פתרון'};
function renderTop() {
  const home = screen.name === 'home', list = solves(), best = list.length ? Math.min(...list.map(s => s.t)) : null;
  $('top').innerHTML = (home
    ? `<div class="who"><div class="ava">${esc((settings.name || 'N').trim().charAt(0))}</div><div><b>${esc(settings.name)}</b><small>${best ? 'שיא אישי ' + fmtT(best) : 'מוכן להתאמן'}</small></div></div>`
    : `<div class="who"><button class="back" id="bk">${svg('i-back')}</button><span class="ttl">${TITLES[screen.name] || ''}</span></div>`) +
    `<div class="tacts">${home ? '' : '<span id="topx"></span>'}<button class="ib" id="setb" aria-label="הגדרות">${svg('i-set')}</button></div>`;
  const bk = $('bk'); if (bk) bk.onclick = () => window.__back();
  $('setb').onclick = () => go('settings');
}
$('nav').innerHTML = [['academy', 'i-book', 'אקדמיה', 'linear-gradient(145deg,#5fe3c3,#1592a8)'], ['trainer', 'i-grid', 'אלגוריתמים', 'linear-gradient(145deg,#a796ff,#4a53e4)'], ['progress', 'i-chart', 'התקדמות', 'linear-gradient(145deg,#ffb36b,#f2556f)'], ['skins', 'i-cube', 'מראה', 'linear-gradient(145deg,#e3d4ff,#8f7dff 50%,#ff9ccf)'], ['settings', 'i-set', 'הגדרות', 'linear-gradient(145deg,#8fa3c4,#4d5f80)']]
  .map(([k, ic, t, g]) => `<button data-go="${k}" style="--g:${g}">${svg(ic)}${t}</button>`).join('');
$('nav').querySelectorAll('button').forEach(b => b.onclick = () => go(b.dataset.go));
function setReadout(big, cap, isText, m, color) {
  const r = $('readout');
  cube.showArrow(settings.arrows && m != null && m >= 0 ? m : null, color);
  $('rfing').textContent = settings.fingers && m != null && m >= 0 ? FINGERS[C.moveName(m)] || '' : '';
  r.classList.toggle('bad', color === RED);
  if (big == null) { r.classList.remove('show'); return; }
  r.classList.add('show'); $('rmv').textContent = big; $('rmv').classList.toggle('txt', !!isText); $('rcap').textContent = cap || '';
}
function viewLiveOrSolved() { cube.snap(live || C.solved()); }

// ---------- router ----------
function go(name, arg) {
  if (screen && screen.leave) screen.leave();
  if (dlg.open) closeSheet();
  cube.setHighlight(null); cube.setAutoSpin(false); setReadout(null);
  $('hint').style.display = '';
  screen = Screens[name](arg) || {}; screen.name = name;
  renderTop(); $('nav').classList.toggle('show', name === 'home');
  const p = $('panel'); p.innerHTML = ''; screen.enter(p);
}
window.__back = () => {
  if (dlg.open) { closeSheet(); return true; }
  if (screen && screen.back && screen.back()) return true;
  if (screen && screen.name !== 'home') { go('home'); return true; }
  return false;
};
addEventListener('keydown', e => { if (e.key === 'Escape') window.__back(); });

// ---------- screens ----------
const Screens = {};

Screens.home = () => ({
  enter(p) {
    const list = solves(), a5 = aoN(list, 5), best = list.length ? Math.min(...list.map(s => s.t)) : null;
    const done = store.get('lessons', []).length;
    p.innerHTML = `<div class="hello"><b>שלום, ${esc(settings.name)}</b><span>${Smart.status === 'on' ? 'הקובייה מחוברת – בוא נתאמן' : 'חבר את הקובייה או התחל בלי'}</span></div>
      <div class="cards">
        <button class="card g-acad" data-go="academy"><div class="art">${artAcademy()}</div><b>אקדמיה</b><small>${done}/${LESSONS.length} שיעורים</small></button>
        <button class="card big g-guide" data-go="guided"><div class="art">${artGuided()}</div><b>אימון מודרך</b><small>הפתרון הכי קצר, שלב אחרי שלב</small></button>
        <button class="card g-timer" data-go="timer"><div class="art">${artTimer()}</div><b>טיימר</b><small>עם ניתוח לכל פתרון</small></button>
        <button class="card g-alg" data-go="trainer"><div class="art">${artAlgs()}</div><b>אלגוריתמים</b><small>OLL · PLL</small></button>
        <button class="stat" data-go="progress"><span class="k">שיא אישי</span><span class="v">${fmtT(best)}</span><div class="row"><span class="k">ao5</span><span class="mono" style="font-weight:700">${fmtT(a5)}</span></div><div class="row"><span class="k">רצף ימים</span><span class="mono streak" style="font-weight:800">${streak()}</span></div><div class="row"><span class="k">הישגים</span><span class="mono" style="font-weight:700">${store.get('ach', []).length}/${ACH.length}</span></div></button>
      </div>`;
    p.querySelectorAll('[data-go]').forEach(b => b.onclick = () => go(b.dataset.go));
    if (live) cube.snap(live); else { cube.snap(C.solved()); cube.setAutoSpin(true); }
  },
  onSync() { cube.setAutoSpin(false); cube.snap(live); },
  onStatus(s) { if (s === 'on') { cube.setAutoSpin(false); } go('home'); },
});

// ----- Guided solve -----
Screens.guided = (arg) => {
  let mode = 'cfop', S0 = null, plans = {}, plan = null, si = 0, pos = 0, playing = false, track = null, ptrack = null, busy = false, scrText = '', revealed = -1;
  const p0 = {};
  const stageEnd = () => plan.starts[si] + plan.stages[si].moves.length;
  function hlFor(st) {
    if (!settings.hl || !st) return null;
    if (st.key === 'cross') return new Set(['e4', 'e5', 'e6', 'e7', 'center']);
    if (st.slot !== undefined) { const h = new Set(['e4', 'e5', 'e6', 'e7', 'center']); for (const i of st.before.concat([st.slot])) { h.add('c' + C.SLOTS[i].c); h.add('e' + C.SLOTS[i].e); } return h; }
    return null;
  }
  function makePlan(stages) {
    const starts = [], flat = []; let n = 0;
    for (const s of stages) { starts.push(n); n += s.moves.length; flat.push(...s.moves); }
    const states = [S0]; for (const m of flat) states.push(C.mult(states[states.length - 1], C.MOVES[m]));
    return {stages, starts, flat, states};
  }
  async function compute() {
    busy = true; render();
    await new Promise(r => setTimeout(r, 20));
    try {
      if (!plans[mode]) {
        if (mode === 'cfop') plans.cfop = makePlan(C.solveCFOP(S0));
        else {
          if (C.isSolved(S0)) plans.min = makePlan([{key: 'k0', title: 'פתור', moves: [], info: ''}]);
          else {
            if (!solverReady) toast('מכין את האלגוריתם הקצר…', 3000);
            const r = await solver('solve', {facelets: C.toFacelets(S0)});
            const sol = C.parseAlg(r.solution); const st = [];
            for (let i = 0; i < sol.length; i += 5) st.push({key: 'k' + i, title: 'קטע ' + (st.length + 1), moves: sol.slice(i, i + 5), info: 'פתרון Kociemba של ' + sol.length + ' מהלכים בלבד, מחולק לקטעים של 5 כדי שיהיה קל לתרגל.'});
            plans.min = makePlan(st);
          }
        }
      }
      plan = plans[mode]; si = 0; pos = 0; playing = false;
      ptrack = live && Smart.status === 'on' ? makeTracker(S0, plan.flat) : null;
      cube.snap(S0);
    } catch (e) { toast('שגיאה בחישוב: ' + (e.message || e), 4000); }
    busy = false; render();
  }
  function setStart(state, text) { S0 = state; scrText = text || ''; plans = {}; track = null; compute(); }
  async function newScramble() {
    const seq = await genScramble();
    if (live && Smart.status === 'on') { track = makeTracker(live, seq); plan = null; ptrack = null; scrText = C.fmt(seq); cube.snap(live); render(); }
    else { setStart(C.applyMoves(C.solved(), seq), C.fmt(seq)); }
  }
  function render() {
    const P = p0.el; if (!P) return;
    P.querySelector('#gCF').classList.toggle('act', mode === 'cfop'); P.querySelector('#gMN').classList.toggle('act', mode === 'min');
    const liveBtn = P.querySelector('#gLive'); liveBtn.style.display = live && Smart.status === 'on' ? '' : 'none';
    const scr = P.querySelector('#gScr');
    if (track) scr.innerHTML = trackerHTML(track, 'ערבב:');
    else if (ptrack && ptrack.off.length) scr.innerHTML = trackerHTML(ptrack) + ` <button class="btn" id="gFix" style="height:26px;font-family:Heebo">פתור מכאן</button>`;
    else scr.innerHTML = scrText ? `<span class="lbl">ערבוב:</span><span class="s">${esc(scrText)}</span>` : `<span class="lbl">${live ? 'מצב מהקובייה החכמה' : ''}</span>`;
    const fx = P.querySelector('#gFix'); if (fx) fx.onclick = () => setStart(live, '');
    const box = P.querySelector('#gBox'), sts = P.querySelector('#gSt');
    if (track) {
      sts.innerHTML = ''; box.innerHTML = `<div class="hd"><h2>ערבב את הקובייה</h2><span class="tag">${track.i}/${track.moves.length}</span></div><p>עשה את מהלכי הערבוב שלמעלה כשהצהוב למעלה והירוק מקדימה. אם טעית, יופיע מה לעשות כדי לתקן.</p>`;
      const nm = track.off.length ? track.fix()[0] : track.moves[track.i];
      setReadout(nm != null ? C.moveName(nm) : '', nm != null ? (track.off.length ? 'חזור אחורה · ' : 'ערבוב · ') + moveText(nm) : '', false, nm, track.off.length ? RED : null);
      P.querySelector('.ctrl').style.visibility = 'hidden'; return;
    }
    P.querySelector('.ctrl').style.visibility = '';
    if (busy || !plan) { sts.innerHTML = ''; box.innerHTML = '<span class="busy">מחשב פתרון</span>'; setReadout(null); return; }
    const st = plan.stages[si], start = plan.starts[si], rel = pos - start, last = si === plan.stages.length - 1, done = rel >= st.moves.length;
    cube.setHighlight(hlFor(st));
    const short = s => s.key === 'cross' ? 'צלב' : s.key.startsWith('f2l') ? 'זוג ' + s.key.slice(3) : s.key === 'oll' ? 'OLL' : s.key === 'pll' ? 'PLL' : s.title;
    sts.innerHTML = plan.stages.map((s, i) => `<button class="st ${i === si ? 'act' : i < si ? 'done' : ''}" data-i="${i}"><span class="n">${i < si ? svg('i-chk') : i + 1}</span><span><b>${short(s)}</b><small>${s.moves.length} מהלכים</small></span></button>`).join('');
    sts.querySelectorAll('.st').forEach(b => b.onclick = () => goStage(+b.dataset.i));
    const a = sts.querySelector('.act'); if (a) a.scrollIntoView({inline: 'center', block: 'nearest'});
    const tag = st.key === 'oll' || st.key === 'pll' ? st.title.split(' · ')[1] : st.slot !== undefined ? 'F2L · ' + C.SLOTS[st.slot].name : st.key === 'cross' ? 'Cross' : 'Kociemba';
    const info = st.alg ? (st.key === 'oll' ? 'מכוונים את כל השכבה העליונה לצהוב, בלי לשבור את שתי השכבות התחתונות.' : 'מסדרים את חלקי השכבה העליונה במקומם – השלב האחרון.') : (st.info || '');
    box.innerHTML = `<div class="hd"><h2>${esc(st.title.split(' · ')[0])}</h2><span class="tag">${esc(tag)}</span></div><p>${esc(info)}</p>` +
      (st.alg ? `<div class="alg"><small>אלגוריתם סטנדרטי לשינון</small>${esc(st.alg)}</div>` : '') +
      `<div class="mvs">${st.moves.length ? st.moves.map((m, i) => (settings.test && i >= rel && start + i !== revealed) ? `<button class="mvc hid ${i === rel ? 'cur' : ''}" data-i="${i}">?</button>` : chip(m, i < rel ? 'past' : i === rel ? 'cur' : '', i)).join('') : '<span class="empty">אין מהלכים בשלב הזה – הוא כבר מוכן.</span>'}</div>` +
      `<div style="margin-top:8px;font-size:11.5px;color:var(--mu)">סה״כ פתרון: <b class="mono">${plan.flat.length}</b> מהלכים · שלב ${si + 1}/${plan.stages.length}</div>`;
    box.querySelectorAll('.mvc').forEach(b => b.onclick = () => { playing = false; jump(start + +b.dataset.i); });
    const next = st.moves[rel];
    P.querySelector('#gTest').classList.toggle('on', settings.test);
    P.querySelector('#gHint').style.display = settings.test ? '' : 'none';
    P.querySelector('#gSpd').textContent = settings.speed + '×';
    if (ptrack && ptrack.off.length) { const f = ptrack.fix()[0]; setReadout(C.moveName(f), 'חזור אחורה · ' + moveText(f), false, f, RED); }
    else if (next !== undefined && settings.test && pos !== revealed) setReadout('?', 'מצב מבחן – נסה לבד, או לחץ "רמז"', true);
    else if (next !== undefined) setReadout(C.moveName(next), moveText(next) + '  ·  ' + (rel + 1) + '/' + st.moves.length, false, next);
    else setReadout(last ? 'הקובייה פתורה' : 'השלב הושלם', last ? 'כל הכבוד' : 'חזור על השלב או המשך הלאה', true);
    P.querySelector('#gPrev').disabled = rel <= 0;
    P.querySelector('#gNext').disabled = P.querySelector('#gPlay').disabled = done;
    const cont = P.querySelector('#gGo'); cont.disabled = last; cont.classList.toggle('ready', done && !last);
    P.querySelector('#gPlay').innerHTML = svg(playing ? 'i-pause' : 'i-play');
  }
  function step(d) {
    const start = plan.starts[si], end = stageEnd();
    if (d > 0 && pos < end) { cube.move(plan.flat[pos]); pos++; }
    else if (d < 0 && pos > start) { pos--; cube.move(C.invertMoves([plan.flat[pos]])[0]); }
    render();
  }
  function jump(q) { pos = q; cube.snap(plan.states[pos]); render(); }
  function goStage(i) { si = Math.max(0, Math.min(plan.stages.length - 1, i)); playing = false; jump(plan.starts[si]); }
  async function play() {
    if (playing) { playing = false; render(); return; }
    playing = true; render();
    while (playing && plan && pos < stageEnd()) {
      await new Promise(r => setTimeout(r, 380 / settings.speed));
      if (!playing) break;
      step(1);
      await new Promise(r => { const chk = () => (cube.idle() || !playing) ? r() : setTimeout(chk, 30); chk(); });
      await new Promise(r => setTimeout(r, 260 / settings.speed));
    }
    playing = false; render();
  }
  return {
    enter(P) {
      p0.el = P;
      P.innerHTML = `<div class="bar"><div class="seg"><button id="gCF">למידה · CFOP</button><button id="gMN">הכי קצר</button></div><span class="sp"></span>
        <button class="btn" id="gTest">${svg('i-eye')}מבחן</button><button class="btn" id="gLive">${svg('i-cube')}מהמצב שלי</button><button class="btn" id="gIn" aria-label="הזן ערבוב">${svg('i-kb')}</button><button class="btn pri" id="gNew">${svg('i-shuf')}ערבוב</button></div>
        <div class="scr gl" id="gScr"></div><div class="stages" id="gSt"></div>
        <div class="box gl scroll" id="gBox" style="flex:1;min-height:0"></div>
        <div class="ctrl gl"><button class="cb spd mono" id="gSpd">1×</button><button class="cb" id="gHint" style="font-weight:800;font-size:13px">רמז</button><button class="cb" id="gRep" aria-label="שוב">${svg('i-rep')}</button><button class="cb" id="gPrev">${svg('i-prev')}</button><button class="cb play" id="gPlay">${svg('i-play')}</button><button class="cb" id="gNext">${svg('i-next')}</button><button class="cb go" id="gGo"><span>הבא</span>${svg('i-skip')}</button></div>`;
      P.querySelector('#gCF').onclick = () => { if (mode !== 'cfop') { mode = 'cfop'; if (S0) compute(); } };
      P.querySelector('#gMN').onclick = () => { if (mode !== 'min') { mode = 'min'; if (S0) compute(); } };
      P.querySelector('#gNew').onclick = newScramble;
      P.querySelector('#gLive').onclick = () => { if (live) setStart(live, ''); };
      P.querySelector('#gIn').onclick = () => sheet(`<h3>הזנת ערבוב</h3><p>בכתיב רשמי (לבן למעלה, ירוק מקדימה) – האפליקציה תהפוך אותו לבד.</p><textarea id="sIn" rows="3" placeholder="R U R' F2 D' L2 B ..."></textarea><div class="acts2"><button class="btn pri" id="sOk">פתור</button><button class="btn" data-close>ביטול</button></div>`, b => {
        b.querySelector('#sOk').onclick = () => { const ms = C.parseAlg(b.querySelector('#sIn').value); if (!ms.length) return toast('לא זוהו מהלכים'); closeSheet(); const our = C.wcaToOurs(ms); setStart(C.applyMoves(C.solved(), our), C.fmt(our)); };
      });
      P.querySelector('#gRep').onclick = () => { if (!plan) return; playing = false; jump(plan.starts[si]); setTimeout(play, 300); };
      P.querySelector('#gPrev').onclick = () => { playing = false; step(-1); };
      P.querySelector('#gNext').onclick = () => { playing = false; step(1); };
      P.querySelector('#gPlay').onclick = play;
      P.querySelector('#gTest').onclick = () => { settings.test = !settings.test; saveSettings(); revealed = -1; toast(settings.test ? 'מצב מבחן: המהלכים מוסתרים' : 'מצב למידה'); render(); };
      P.querySelector('#gHint').onclick = () => { revealed = pos; render(); };
      P.querySelector('#gSpd').onclick = () => { const L = [0.25, 0.5, 1, 1.5, 2]; settings.speed = L[(L.indexOf(settings.speed) + 1) % L.length] || 1; cube.setSpeed(settings.speed); saveSettings(); render(); };
      P.querySelector('#gGo').onclick = () => { playing = false; if (pos < stageEnd()) jump(stageEnd()); si++; render(); };
      if (arg && arg.state) setStart(arg.state, arg.text || '');
      else if (live && !C.isSolved(live)) setStart(live, '');
      else newScramble();
    },
    onMove(m, prev) {
      if (cube.idle() && !C.sameState(cube.state, prev)) cube.snap(prev);
      let col = null;
      if (track) { track.step(m, live); col = feedbackColor(track.status); }
      else if (ptrack && plan) { ptrack.step(m, live); col = feedbackColor(ptrack.status); }
      cube.move(m, true, col);
      if (track) {
        if (track.done) { SND.stage(); vibrate(40); toast('מעולה! עכשיו פותרים'); const t = scrText; track = null; setStart(live, t); return true; }
        render(); return true;
      }
      if (ptrack && plan) {
        if (!ptrack.off.length) {
          const prevSi = si; pos = ptrack.i; revealed = -1;
          let i = plan.stages.findIndex((s, k) => pos >= plan.starts[k] && pos < plan.starts[k] + s.moves.length);
          if (i < 0) i = plan.stages.length - 1;
          if (i > prevSi) { vibrate(25); SND.stage(); toast(plan.stages[prevSi].title.split(' · ')[0] + ' הושלם'); }
          si = i; playing = false;
          if (C.isSolved(live)) { SND.win(); confetti(120); markDay(); }
        }
        render();
      }
      return true;
    },
    onSync(first) { if (first && !plan && !track) { if (!C.isSolved(live)) setStart(live, ''); else newScramble(); } else cube.snap(live); },
    refresh() { if (track || (ptrack && live)) cube.snap(live); else if (plan) cube.snap(plan.states[pos]); render(); },
    onStatus() { if (plan && S0) ptrack = live && Smart.status === 'on' ? makeTracker(S0, plan.flat) : null; render(); },
    leave() { playing = false; },
  };
};

// ----- Timer -----
Screens.timer = () => {
  let phase = 'idle', seq = [], track = null, t0 = 0, tEnd = 0, raf = 0, log = [], startState = null, armT = 0, armed = false, inspT = 0, last = null;
  let P;
  const tEl = () => P.querySelector('#tT');
  function sub(t) { P.querySelector('#tSub').innerHTML = t; }
  async function prepare() {
    seq = await genScramble();
    if (live && Smart.status === 'on') { track = makeTracker(live, seq); phase = 'scramble'; cube.snap(live); }
    else { track = null; phase = 'idle'; cube.snap(C.applyMoves(C.solved(), seq)); }
    tEl().textContent = '0.00'; tEl().className = 't'; draw();
  }
  function draw() {
    const scr = P.querySelector('#tScr');
    if (track && phase === 'scramble') scr.innerHTML = trackerHTML(track, 'ערבב:');
    else scr.innerHTML = `<span class="lbl">ערבוב:</span><span class="s">${C.fmt(seq)}</span>`;
    if (phase === 'scramble') { sub('ערבב את הקובייה החכמה לפי הרצף. אחר כך הטיימר יתחיל לבד בסיבוב הראשון.'); const nm = track.off.length ? track.fix()[0] : track.moves[track.i]; setReadout(nm != null ? C.moveName(nm) : '', nm != null ? (track.off.length ? 'חזור אחורה · ' : '') + moveText(nm) : '', false, nm, track.off.length ? RED : null); }
    else if (phase === 'ready') {
      sub(settings.insp ? 'זמן בדיקה – 15 שניות להסתכל. הטיימר יתחיל בסיבוב הראשון' : 'מוכן! הטיימר יתחיל בסיבוב הראשון'); setReadout(null);
      if (settings.insp) { const st = performance.now(); clearInterval(inspT); inspT = setInterval(() => { if (phase !== 'ready') { clearInterval(inspT); return; } const left = 15 - (performance.now() - st) / 1000; tEl().textContent = left > 0 ? Math.ceil(left) : '+2'; tEl().className = 't' + (left < 3 ? ' hold' : left < 8 ? ' arm' : ''); }, 100); }
    }
    else if (phase === 'idle') { sub(Smart.status === 'on' ? '' : 'בלי קובייה חכמה: החזק את המסך עד שהזמן ירוק, ושחרר כדי להתחיל. לחיצה עוצרת.'); setReadout(null); }
    else if (phase === 'solving') { sub(''); setReadout(null); }
    drawSide();
  }
  function drawSide() {
    const side = P.querySelector('#tSide'), list = solves();
    const best = list.length ? Math.min(...list.map(s => s.t)) : null;
    let h = `<div class="stats"><div class="sv gl"><div class="k">ao5</div><div class="v">${fmtT(aoN(list, 5))}</div></div><div class="sv gl"><div class="k">ao12</div><div class="v">${fmtT(aoN(list, 12))}</div></div><div class="sv gl"><div class="k">שיא</div><div class="v">${fmtT(best)}</div></div><div class="sv gl"><div class="k">פתרונות</div><div class="v">${list.length}</div></div></div>`;
    if (last && last.mv) h = analysisHTML(last) + h;
    side.innerHTML = h;
    const lb = side.querySelector('#learn'); if (lb) lb.onclick = () => { const st = C.fromFacelets(last.st); if (st) go('guided', {state: st, text: last.sc}); };
    const rb = side.querySelector('#replay'); if (rb) rb.onclick = () => go('replay', last);
  }
  function tick() { if (phase !== 'solving') return; const el = performance.now() - t0; tEl().textContent = fmtT(el); if (log.length > 1 && Smart.status === 'on') sub('<span class="mono">' + log.length + '</span> מהלכים · <span class="mono">' + (log.length / (el / 1000)).toFixed(1) + '</span> TPS'); raf = requestAnimationFrame(tick); }
  function startSolve() { clearInterval(inspT); phase = 'solving'; t0 = performance.now(); log = []; startState = live ? live : null; tEl().className = 't'; draw(); raf = requestAnimationFrame(tick); try { window.CubeNative && window.CubeNative.keepAwake(true); } catch (e) {} }
  function stopSolve() {
    tEnd = performance.now(); cancelAnimationFrame(raf); phase = 'done'; const t = tEnd - t0; tEl().textContent = fmtT(t);
    const rec = {t: Math.round(t), d: Date.now(), sc: C.fmt(seq)};
    if (startState && log.length) Object.assign(rec, analyze(startState, log), {n: log.length, st: C.toFacelets(startState), ms: log.map(e => String.fromCharCode(97 + e.m)).join('')});
    const list = solves(); list.push(rec); if (list.length > 1000) list.splice(0, list.length - 1000); store.set('solves', list);
    const best = Math.min(...list.map(s => s.t));
    if (rec.t === best && list.length > 1) { toast('שיא אישי חדש!'); vibrate(80); SND.win(); confetti(140); $('stage').classList.add('pb'); setTimeout(() => $('stage').classList.remove('pb'), 2600); } else { vibrate(30); SND.stage(); }
    markDay(); checkAch();
    last = rec; renderTop(); sub(rec.n ? rec.n + ' מהלכים · ' + (rec.n / (t / 1000)).toFixed(2) + ' TPS' : 'לחץ על "ערבוב" לפתרון הבא');
    drawSide(); setTimeout(() => { if (screen && screen.name === 'timer' && phase === 'done') prepare(); }, Smart.status === 'on' ? 1500 : 0);
  }
  function onDown(e) {
    if (Smart.status === 'on') return;
    if (phase === 'solving') { stopSolve(); return; }
    armed = false; tEl().className = 't hold'; clearTimeout(armT); armT = setTimeout(() => { armed = true; tEl().className = 't arm'; tEl().textContent = '0.00'; }, 300);
  }
  function onUp() { if (Smart.status === 'on') return; clearTimeout(armT); if (armed && phase !== 'solving') { armed = false; startSolve(); } else if (phase !== 'solving') tEl().className = 't'; }
  const key = e => { if (e.code === 'Space') { e.preventDefault(); e.type === 'keydown' ? (!e.repeat && onDown()) : onUp(); } };
  return {
    enter(p) {
      P = p;
      P.innerHTML = `<div class="bar"><div class="scr gl" id="tScr" style="flex:1;margin:0"></div><button class="btn pri" id="tNew">${svg('i-shuf')}ערבוב</button></div>
        <div class="tbox"><div class="clock gl" id="tClock"><div class="t mono" id="tT">0.00</div><div class="sub" id="tSub"></div></div><div class="scroll" id="tSide"></div></div>`;
      P.querySelector('#tNew').onclick = prepare;
      const cl = P.querySelector('#tClock'); cl.addEventListener('pointerdown', onDown); cl.addEventListener('pointerup', onUp); cl.addEventListener('pointercancel', onUp);
      addEventListener('keydown', key); addEventListener('keyup', key);
      prepare();
    },
    onMove(m, prev) {
      if (cube.idle() && !C.sameState(cube.state, prev)) cube.snap(prev);
      let col = null;
      if (phase === 'scramble' && track) { track.step(m, live); col = feedbackColor(track.status); }
      cube.move(m, true, col);
      if (phase === 'scramble' && track) { if (track.done) { phase = 'ready'; vibrate(40); SND.stage(); } draw(); }
      else if (phase === 'ready' || phase === 'done' || phase === 'idle') { if (phase === 'ready') { startSolve(); startState = prev; log.push({m, t: 0}); } }
      else if (phase === 'solving') { log.push({m, t: performance.now() - t0}); if (C.isSolved(live)) stopSolve(); }
      return true;
    },
    onSync(first) { cube.snap(live); if (first) prepare(); },
    refresh() { if (live) cube.snap(live); draw(); },
    onStatus() { prepare(); },
    leave() { cancelAnimationFrame(raf); clearInterval(inspT); removeEventListener('keydown', key); removeEventListener('keyup', key); try { window.CubeNative && window.CubeNative.keepAwake(false); } catch (e) {} },
  };
};
function analyze(start, log) {
  let s = start; const mk = {cross: -1, f2l: -1, oll: -1}; const states = [];
  log.forEach((e, i) => {
    s = C.mult(s, C.MOVES[e.m]); states.push(s);
    if (mk.cross < 0 && C.crossDone(s)) mk.cross = i;
    if (mk.cross >= 0 && mk.f2l < 0 && C.f2lDone(s)) mk.f2l = i;
    if (mk.f2l >= 0 && mk.oll < 0 && C.f2lDone(s) && C.llOriented(s)) mk.oll = i;
  });
  if (mk.cross < 0 || mk.f2l < 0 || mk.oll < 0) return {};
  const n = log.length, tt = log[n - 1].t;
  const mv = [mk.cross + 1, mk.f2l - mk.cross, mk.oll - mk.f2l, n - 1 - mk.oll];
  const sp = [log[mk.cross].t, log[mk.f2l].t - log[mk.cross].t, log[mk.oll].t - log[mk.f2l].t, tt - log[mk.oll].t];
  let op = null;
  try {
    const crossOpt = C.solveCross(start).length;
    const f2lApp = C.solveCFOP(states[mk.cross]).filter(x => x.key.startsWith('f2l')).reduce((a, x) => a + x.moves.length, 0);
    const ollApp = C.solveOLL(states[mk.f2l]).moves.length, pllApp = C.solvePLL(states[mk.oll]).moves.length;
    op = [crossOpt, f2lApp, ollApp, pllApp];
  } catch (e) {}
  return {mv, sp: sp.map(Math.round), op, mk: [mk.cross, mk.f2l, mk.oll]};
}
function analysisHTML(r) {
  const names = ['צלב', 'F2L', 'OLL', 'PLL'];
  const tot = r.sp.reduce((a, b) => a + b, 0) || 1, cols = ['#2cc3ae', '#5b6cff', '#ffb020', '#f2556f'];
  return `<div class="box gl" style="margin-bottom:8px"><div class="hd"><h2>ניתוח הפתרון</h2><span class="tag mono">${fmtT(r.t)}</span></div>
    <div class="split">${r.sp.map((v, i) => `<i style="flex:${Math.max(v, 1)};background:${cols[i]}"><b>${names[i]}</b></i>`).join('')}</div>
    <table class="an"><tr><th>שלב</th><th>זמן</th><th>מהלכים</th><th>האפליקציה</th></tr>
    ${names.map((n, i) => `<tr><td>${n}</td><td class="num">${(r.sp[i] / 1000).toFixed(2)}</td><td class="num ${r.op && r.mv[i] <= r.op[i] + 2 ? 'good' : 'meh'}">${r.mv[i]}</td><td class="num">${r.op ? r.op[i] : '—'}</td></tr>`).join('')}
    </table><div class="acts" style="margin-top:8px">${r.st ? `<button class="btn" id="learn">${svg('i-eye')}הפתרון המיטבי</button>` : ''}${r.ms ? `<button class="btn" id="replay">${svg('i-play')}שחזור הפתרון שלך</button>` : ''}</div></div>`;
}

// ----- Progress -----
Screens.progress = () => ({
  enter(P) {
    const list = solves();
    const best = list.length ? Math.min(...list.map(s => s.t)) : null, mean = list.length ? list.reduce((a, s) => a + s.t, 0) / list.length : null;
    P.innerHTML = `<div class="tbox" style="grid-template-columns:minmax(0,1.2fr) minmax(0,1fr)"><div class="scroll" style="display:flex;flex-direction:column;gap:8px">
      <div class="box gl"><div class="hd"><h2>הזמנים שלך</h2><span class="tag">${list.length} פתרונות</span></div><div class="chart" id="chart"></div></div>
      <div class="stats"><div class="sv gl"><div class="k">שיא</div><div class="v">${fmtT(best)}</div></div><div class="sv gl"><div class="k">ממוצע</div><div class="v">${fmtT(mean)}</div></div><div class="sv gl"><div class="k">ao5</div><div class="v">${fmtT(aoN(list, 5))}</div></div><div class="sv gl"><div class="k">ao12</div><div class="v">${fmtT(aoN(list, 12))}</div></div><div class="sv gl"><div class="k">ao50</div><div class="v">${fmtT(aoN(list, 50))}</div></div><div class="sv gl"><div class="k">ao100</div><div class="v">${fmtT(aoN(list, 100))}</div></div></div>
      <div class="box gl"><div class="hd"><h2>הישגים</h2><span class="tag">${store.get('ach', []).length}/${ACH.length} · רצף ${streak()} ימים</span></div><div class="badges">${ACH.map(([id, t, d]) => `<div class="badge ${store.get('ach', []).includes(id) ? 'got' : ''}"><span class="medal">${svg('i-star')}</span><b>${t}</b><small>${d}</small></div>`).join('')}</div></div>
      </div><div class="scroll"><div class="hist" id="hist"></div></div></div>`;
    const ch = P.querySelector('#chart');
    const draw = () => {
      const W = ch.clientWidth, H = ch.clientHeight, pts = list.slice(-60);
      if (pts.length < 2) { ch.innerHTML = '<div class="empty" style="padding:30px 0;text-align:center">אחרי כמה פתרונות בטיימר יופיע כאן גרף</div>'; return; }
      const ts = pts.map(s => s.t), mx = Math.max(...ts), mn = Math.min(...ts), pad = 14;
      const x = i => pad + i * (W - pad * 2) / (pts.length - 1), y = v => pad + (mx === mn ? 0.5 : (mx - v) / (mx - mn)) * (H - pad * 2);
      const a5 = pts.map((_, i) => i >= 4 ? aoN(pts.slice(0, i + 1), 5) : null);
      ch.innerHTML = `<svg viewBox="0 0 ${W} ${H}"><defs><linearGradient id="lg" x1="0" x2="1"><stop offset="0" stop-color="#7c6dff"/><stop offset="1" stop-color="#2f6dff"/></linearGradient></defs>
        <polyline points="${ts.map((v, i) => x(i).toFixed(1) + ',' + y(v).toFixed(1)).join(' ')}" fill="none" stroke="#b9c3d6" stroke-width="1.5"/>
        <polyline points="${a5.map((v, i) => v == null ? '' : x(i).toFixed(1) + ',' + y(v).toFixed(1)).filter(Boolean).join(' ')}" fill="none" stroke="url(#lg)" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>
        <text x="${W - 4}" y="12" text-anchor="end" font-size="10" fill="#5a6a84">ao5</text></svg>`;
    };
    const ro = new ResizeObserver(draw); ro.observe(ch); this.ro = ro;
    const hist = P.querySelector('#hist');
    hist.innerHTML = list.length ? list.slice().reverse().slice(0, 200).map((s, k) => { const i = list.length - 1 - k; return `<button class="hr" data-i="${i}"><small>${i + 1}</small><span class="t">${fmtT(s.t)}</span><small>${s.n ? s.n + ' מהלכים' : ''}</small><small>${new Date(s.d).toLocaleDateString('he-IL')}</small></button>`; }).join('') : '<div class="empty">עוד אין פתרונות. היכנס לטיימר כדי להתחיל.</div>';
    hist.querySelectorAll('.hr').forEach(b => b.onclick = () => {
      const s = list[+b.dataset.i];
      sheet(`${s.mv ? analysisHTML(s) : `<h3>${fmtT(s.t)}</h3>`}<p class="mono" style="font-size:12px">${esc(s.sc || '')}</p><div class="acts2"><button class="btn" id="hDel">${svg('i-trash')}מחק</button><button class="btn" data-close>סגור</button></div>`, bd => {
        bd.querySelector('#hDel').onclick = () => { const l = solves(); l.splice(+b.dataset.i, 1); store.set('solves', l); closeSheet(); go('progress'); };
        const lb = bd.querySelector('#learn'); if (lb) lb.onclick = () => { const st = C.fromFacelets(s.st); closeSheet(); if (st) go('guided', {state: st, text: s.sc}); };
        const rb = bd.querySelector('#replay'); if (rb) rb.onclick = () => { closeSheet(); go('replay', s); };
      });
    });
    viewLiveOrSolved();
  },
  leave() { if (this.ro) this.ro.disconnect(); },
});

// ----- Algorithm trainer -----
Screens.trainer = (arg) => {
  let setId = (arg && SETS[arg]) ? arg : store.get('lastSet', 'oll2'), view = 'list', cur = null, auf = [], track = null, phase = '', t0 = 0, reveal = false, P, player = null;
  const killPlayer = () => { if (player) { player.destroy(); player = null; } };
  const stats = () => store.get('algs', {});
  const caseState = (c, a) => C.applyMoves(C.solved(), C.invertMoves(C.parseAlg(c.alg)).concat(a || []));
  const setupMoves = (c, a) => C.simplify(C.invertMoves(C.parseAlg(c.alg)).concat(a || []));
  function pickRandom() {
    const cs = SETS[setId].cases, st = stats();
    const w = cs.map(c => { const s = st[c.id]; return s && s.known ? 1 : 3; });
    let r = Math.random() * w.reduce((a, b) => a + b, 0);
    for (let i = 0; i < cs.length; i++) { r -= w[i]; if (r <= 0) return cs[i]; }
    return cs[0];
  }
  function record(c, ms) {
    const st = stats(); const s = st[c.id] || {n: 0}; s.n++; if (ms) { s.last = ms; s.best = s.best ? Math.min(s.best, ms) : ms; }
    st[c.id] = s; store.set('algs', st);
  }
  function setKnown(c, k) { const st = stats(); const s = st[c.id] || {n: 0}; s.known = k; st[c.id] = s; store.set('algs', st); }
  function animateAlg(c, a) {
    const st = caseState(c, a); cube.snap(st);
    const ms = C.parseAlg(c.alg); let i = 0;
    const tick = () => {
      if (!screen || screen.name !== 'trainer') return;
      if (i < ms.length) { const m = ms[i++]; setReadout(C.moveName(m), moveText(m) + '  ·  ' + i + '/' + ms.length, false, m); setTimeout(() => cube.move(m), 220 / settings.speed); setTimeout(tick, 620 / settings.speed); }
      else setReadout(null);
    };
    setTimeout(tick, 450);
  }
  function header() {
    return `<div class="bar"><div class="seg">${SET_ORDER.map(k => `<button data-set="${k}" class="${k === setId ? 'act' : ''}">${SETS[k].title}</button>`).join('')}</div><span class="sp"></span>${view === 'list' ? `<button class="btn pri" id="drill">${svg('i-bolt')}תרגל</button>` : `<button class="btn" id="toList">${svg('i-grid')}כל המקרים</button>`}</div>`;
  }
  function wire() {
    P.querySelectorAll('[data-set]').forEach(b => b.onclick = () => { setId = b.dataset.set; store.set('lastSet', setId); view = 'list'; draw(); });
    const d = P.querySelector('#drill'); if (d) d.onclick = startDrill;
    const tl = P.querySelector('#toList'); if (tl) tl.onclick = () => { view = 'list'; track = null; phase = ''; setReadout(null); draw(); };
  }
  function draw() {
    killPlayer();
    const set = SETS[setId], st = stats();
    if (view === 'list') {
      P.innerHTML = header() + `<div class="scroll" style="flex:1;min-height:0"><p style="margin:0 2px 8px;color:var(--mu);font-size:12.5px">${set.sub}. לחץ על מקרה כדי ללמוד אותו, או "תרגל" לתרגול אקראי. מסגרת ירוקה = אתה כבר יודע.</p><div class="tiles">${set.cases.map((c, i) => { const s = st[c.id]; return `<button class="tile ${s && s.known ? 'known' : ''}" data-i="${i}">${llDiagram(caseState(c), set.kind)}<b>${esc(c.name)}</b><small>${s && s.best ? fmtT(s.best) : (c.en ? esc(c.en) : '')}</small></button>`; }).join('')}</div></div>`;
      P.querySelectorAll('.tile').forEach(b => b.onclick = () => { cur = set.cases[+b.dataset.i]; auf = []; view = 'case'; draw(); });
      wire(); viewLiveOrSolved(); return;
    }
    const c = cur, s = st[c.id] || {};
    const showName = view === 'case' || reveal;
    let body = `<div class="case"><div class="dg gl">${llDiagram(caseState(c, auf), set.kind)}</div><div>
      <div class="hd" style="display:flex;justify-content:space-between;align-items:baseline"><h2 style="margin:0;font-size:19px;font-weight:800">${showName ? esc(c.name) : 'איזה מקרה זה?'}</h2><span class="tag">${s.best ? 'שיא ' + fmtT(s.best) : (s.n ? s.n + ' ניסיונות' : 'חדש')}</span></div>
      ${showName ? `<div class="alg"><small>${c.step ? 'שלב ' + c.step + ' · ' : ''}אלגוריתם · החלקים הצבעוניים הם רצפים מוכרים</small>${algHTML(c.alg)}</div><div id="player"></div>` : '<p style="color:var(--mu);font-size:13px;margin:6px 0">זהה את המקרה לפי התמונה ובצע את האלגוריתם.</p>'}
      <div class="acts" style="margin-top:8px" id="cActs"></div></div></div>`;
    P.innerHTML = header() + `<div class="scroll" style="flex:1;min-height:0">${body}</div>`;
    wire();
    const acts = P.querySelector('#cActs');
    if (view === 'case') {
      acts.innerHTML = `<button class="btn pri" id="cPr">${svg('i-bolt')}תרגל את זה</button><button class="btn ${s.known ? 'ok' : ''}" id="cKn">${svg('i-chk')}${s.known ? 'יודע' : 'סמן שאני יודע'}</button>`;
      acts.querySelector('#cPr').onclick = () => { view = 'drill'; reveal = false; nextCase(c); };
      acts.querySelector('#cKn').onclick = () => { setKnown(c, !s.known); checkAch(); draw(); };
      player = algPlayer(P.querySelector('#player'), {start: caseState(c, auf), moves: C.parseAlg(c.alg)});
    } else {
      const smart = live && Smart.status === 'on';
      if (smart) {
        if (phase === 'need') acts.innerHTML = `<span style="color:var(--warn);font-weight:700;font-size:13px">קודם פתור את הקובייה החכמה</span><button class="btn" id="cSolve">${svg('i-cube')}לאימון מודרך</button>`;
        else if (phase === 'setup') acts.innerHTML = `<span style="font-size:13px;font-weight:600;color:var(--mu)">הכן את המקרה – בצע את הרצף שמופיע מעל הקובייה</span>`;
        else if (phase === 'go') acts.innerHTML = `<span style="font-size:14px;font-weight:800;color:var(--ok)">בצע את האלגוריתם! הזמן מתחיל בסיבוב הראשון</span>`;
        else if (phase === 'run') acts.innerHTML = `<span class="mono" style="font-size:22px;font-weight:800" id="aT">0.00</span>`;
        else if (phase === 'done') acts.innerHTML = `<span class="mono" style="font-size:22px;font-weight:800">${fmtT(s.last)}</span><button class="btn pri" id="cNext">${svg('i-skip')}הבא</button>`;
        acts.innerHTML += `<button class="btn" id="cRev">${svg('i-eye')}${reveal ? 'הסתר' : 'הראה פתרון'}</button>`;
        const cs = acts.querySelector('#cSolve'); if (cs) cs.onclick = () => go('guided');
        const pd = P.querySelector('#player'); if (pd) pd.innerHTML = `<div class="mvs">${C.parseAlg(c.alg).map(m => chip(m)).join('')}</div>`;
      } else {
        acts.innerHTML = reveal
          ? `<button class="btn ok" id="cYes">${svg('i-chk')}ידעתי</button><button class="btn" id="cNo">עוד לא</button><button class="btn" id="cAgain">${svg('i-play')}הראה שוב</button>`
          : `<button class="btn pri" id="cRev">${svg('i-eye')}הראה פתרון</button>`;
        const y = acts.querySelector('#cYes'); if (y) y.onclick = () => { record(c); setKnown(c, true); markDay(); checkAch(); nextCase(); };
        const n = acts.querySelector('#cNo'); if (n) n.onclick = () => { record(c); setKnown(c, false); nextCase(); };
        const ag = acts.querySelector('#cAgain'); if (ag) ag.onclick = () => { killPlayer(); player = algPlayer(P.querySelector('#player'), {start: caseState(c, auf), moves: C.parseAlg(c.alg), autoplay: true}); };
        if (reveal && P.querySelector('#player')) player = algPlayer(P.querySelector('#player'), {start: caseState(c, auf), moves: C.parseAlg(c.alg), autoplay: true});
      }
      const rv = acts.querySelector('#cRev'); if (rv) rv.onclick = () => { reveal = !reveal; draw(); };
      const nx = acts.querySelector('#cNext'); if (nx) nx.onclick = () => nextCase();
    }
  }
  function startDrill() { view = 'drill'; nextCase(); }
  function nextCase(force) {
    cur = force || pickRandom(); auf = [[], [0], [1], [2]][(Math.random() * 4) | 0]; reveal = false;
    if (live && Smart.status === 'on') {
      if (!C.solvedUpToAUF(live)) { phase = 'need'; track = null; setReadout(null); cube.snap(live); }
      else { phase = 'setup'; track = makeTracker(live, setupMoves(cur, auf)); cube.snap(live); showTrack(); }
    } else { phase = 'manual'; track = null; setReadout(null); cube.snap(caseState(cur, auf)); }
    draw();
  }
  function showTrack() {
    if (!track) return;
    const nm = track.off.length ? track.fix()[0] : track.moves[track.i];
    setReadout(nm != null ? C.moveName(nm) : '', (track.off.length ? 'חזור אחורה · ' : 'הכנה ' + (track.i + 1) + '/' + track.moves.length + ' · ') + (nm != null ? moveText(nm) : ''), false, nm, track.off.length ? RED : null);
  }
  let raf = 0;
  function tick() { const e = P.querySelector('#aT'); if (phase !== 'run') return; if (e) e.textContent = fmtT(performance.now() - t0); raf = requestAnimationFrame(tick); }
  return {
    enter(p) { P = p; draw(); },
    onMove(m, prev) {
      if (cube.idle() && !C.sameState(cube.state, prev)) cube.snap(prev);
      let col = null;
      if (view === 'drill' && phase === 'setup' && track) { track.step(m, live); col = feedbackColor(track.status); }
      cube.move(m, true, col);
      if (view !== 'drill') return true;
      if (phase === 'need' && C.solvedUpToAUF(live)) { nextCase(cur); return true; }
      if (phase === 'setup' && track) { showTrack(); if (track.done) { phase = 'go'; track = null; setReadout('GO', 'בצע את האלגוריתם', true); vibrate(40); draw(); } return true; }
      if (phase === 'go') { phase = 'run'; t0 = performance.now(); setReadout(null); draw(); raf = requestAnimationFrame(tick); }
      if (phase === 'run' && C.solvedUpToAUF(live)) { cancelAnimationFrame(raf); const ms = Math.round(performance.now() - t0); record(cur, ms); phase = 'done'; vibrate(30); SND.stage(); confetti(40); markDay(); draw(); setTimeout(() => { if (screen && screen.name === 'trainer' && phase === 'done') nextCase(); }, 1400); }
      return true;
    },
    onSync() { cube.snap(live); if (view === 'drill') nextCase(cur); },
    refresh() { if (live) cube.snap(live); else if (cur) cube.snap(caseState(cur, auf)); if (track) showTrack(); },
    onStatus() { if (view === 'drill') nextCase(cur); },
    back() { if (view !== 'list') { view = 'list'; track = null; phase = ''; setReadout(null); draw(); return true; } return false; },
    leave() { cancelAnimationFrame(raf); killPlayer(); },
  };
};

// ----- Replay of a timed solve -----
Screens.replay = (rec) => {
  let player = null;
  return {
    enter(P) {
      const st = rec && rec.st ? C.fromFacelets(rec.st) : null;
      if (!st || !rec.ms) { P.innerHTML = '<div class="box gl"><p>אין נתוני שחזור לפתרון הזה.</p></div>'; return; }
      const moves = [...rec.ms].map(ch => ch.charCodeAt(0) - 97), labels = {0: 'צלב'};
      if (rec.mk) { labels[rec.mk[0] + 1] = 'F2L'; labels[rec.mk[1] + 1] = 'OLL'; labels[rec.mk[2] + 1] = 'PLL'; }
      P.innerHTML = `<div class="box gl scroll" style="flex:1;min-height:0"><div class="hd"><h2>הפתרון שלך · <span class="mono">${fmtT(rec.t)}</span></h2><span class="tag">${moves.length} מהלכים</span></div><p>כל מהלך שעשית, צעד אחרי צעד. בחר מהירות, עצור איפה שבא לך, והשווה לפתרון המיטבי.</p><div id="rp"></div>
        <div class="acts"><button class="btn" id="rOpt">${svg('i-eye')}הפתרון המיטבי לאותו ערבוב</button></div></div>`;
      player = algPlayer(P.querySelector('#rp'), {start: st, moves, labels});
      P.querySelector('#rOpt').onclick = () => go('guided', {state: st, text: rec.sc});
    },
    onMove() { return true; },
    leave() { if (player) player.destroy(); },
  };
};

// ----- Cube skins -----
Screens.skins = () => ({
  enter(P) {
    const draw = () => {
      P.innerHTML = `<div class="scroll" style="flex:1;min-height:0"><p style="margin:2px 4px 10px;color:var(--mu);font-size:13px">בחר איך הקובייה תיראה. התצוגה מתעדכנת מיד.</p><div class="skins">${SKINS.map(k => `<button class="skin sk-${k.id} ${cube.skin === k.id ? 'act' : ''}" data-s="${k.id}"><span class="sw3"><i></i><i></i><i></i></span><b>${k.name}</b><small>${k.sub}</small></button>`).join('')}</div></div>`;
      P.querySelectorAll('[data-s]').forEach(b => b.onclick = () => { settings.skin = b.dataset.s; saveSettings(); cube.setSkin(settings.skin); document.body.dataset.skin = settings.skin; SND.stage(); vibrate(15); draw(); });
    };
    draw(); cube.snap(live || C.applyMoves(C.solved(), C.parseAlg("R U R' U'"))); cube.setAutoSpin(true);
  },
  onMove() { return false; },
});

// ----- Academy -----
Screens.academy = (arg) => {
  let cur = LESSONS.find(l => l.id === arg) || LESSONS.find(l => !store.get('lessons', []).includes(l.id)) || LESSONS[0], P;
  const HL = {centers: ['center'], edges: ['edges'], corners: ['corners'], cross: ['e4', 'e5', 'e6', 'e7', 'center']};
  let timers = [];
  function clearT() { timers.forEach(clearTimeout); timers = []; }
  function demo(alg, plain) {
    clearT(); cube.setHighlight(null);
    const ms = C.parseAlg(alg), step = 900 / settings.speed;
    cube.snap(plain ? C.solved() : C.applyMoves(C.solved(), C.invertMoves(ms)));
    ms.forEach((m, i) => {
      timers.push(setTimeout(() => { cube.showArrow(settings.arrows ? m : null); setReadout(C.moveName(m), moveText(m) + '  ·  ' + (i + 1) + '/' + ms.length, false, m); }, 400 + i * step));
      timers.push(setTimeout(() => cube.move(m), 400 + i * step + 300 / settings.speed));
    });
    timers.push(setTimeout(() => setReadout(null), 400 + ms.length * step + 200));
  }
  function draw() {
    const done = store.get('lessons', []);
    P.innerHTML = `<div class="two"><div class="list scroll">${LESSONS.map((l, i) => `<button class="li ${l.id === cur.id ? 'act' : ''} ${done.includes(l.id) ? 'done' : ''}" data-id="${l.id}"><span class="n">${done.includes(l.id) ? svg('i-chk') : i + 1}</span><span><b>${esc(l.title)}</b><small>${l.mins} דקות</small></span></button>`).join('')}</div>
      <article class="lesson gl scroll"><h1>${esc(cur.title)}</h1>${cur.blocks.map((b, i) => {
        if (b.t === 'p') return `<p>${esc(b.x)}</p>`;
        if (b.t === 'tip') return `<div class="tip">${esc(b.x)}</div>`;
        if (b.t === 'moves') return `<div class="acts mono">${b.list.map(m => `<button class="mvc f-${esc(m.charAt(0))}" data-mv="${esc(m)}">${esc(m)}</button>`).join('')}</div>`;
        if (b.t === 'demo') return `<div class="acts"><button class="btn" data-demo="${i}">${svg('i-play')}${esc(b.label)}</button></div>`;
        if (b.t === 'hl') return `<button class="btn" data-hl="${b.set}" style="margin:2px 0 2px 6px">${svg('i-eye')}${esc(b.label)}</button>`;
        if (b.t === 'go') return `<div class="acts"><button class="btn pri" data-to="${b.to}">${svg('i-bolt')}${esc(b.label)}</button></div>`;
        return '';
      }).join('')}<div class="acts" style="margin-top:12px"><button class="btn ${done.includes(cur.id) ? 'ok' : 'dark'}" id="lDone">${svg('i-chk')}${done.includes(cur.id) ? 'הושלם' : 'סיימתי את השיעור'}</button></div></article></div>`;
    P.querySelectorAll('.li').forEach(b => b.onclick = () => { cur = LESSONS.find(l => l.id === b.dataset.id); clearT(); cube.setHighlight(null); cube.snap(C.solved()); draw(); });
    P.querySelectorAll('[data-mv]').forEach(b => b.onclick = () => { cube.setHighlight(null); const m = C.moveFromName(b.dataset.mv); if (m >= 0) { clearT(); cube.snap(C.solved()); setReadout(b.dataset.mv, moveText(m), false, m); timers.push(setTimeout(() => cube.move(m), 450)); timers.push(setTimeout(() => cube.snap(C.solved()), 1500)); timers.push(setTimeout(() => cube.move(m), 1800)); } });
    P.querySelectorAll('[data-demo]').forEach(b => b.onclick = () => { const bl = cur.blocks[+b.dataset.demo]; demo(bl.alg, bl.plain); });
    P.querySelectorAll('[data-hl]').forEach(b => b.onclick = () => { clearT(); cube.snap(C.solved()); cube.setHighlight(new Set(HL[b.dataset.hl])); });
    P.querySelectorAll('[data-to]').forEach(b => b.onclick = () => { const [s, a] = b.dataset.to.split(':'); go(s, a); });
    P.querySelector('#lDone').onclick = () => {
      const d = store.get('lessons', []); if (!d.includes(cur.id)) { d.push(cur.id); store.set('lessons', d); toast('כל הכבוד!'); SND.win(); confetti(80); markDay(); checkAch(); }
      const nxt = LESSONS[LESSONS.indexOf(cur) + 1]; if (nxt) { cur = nxt; cube.snap(C.solved()); cube.setHighlight(null); } draw();
    };
  }
  return {
    enter(p) { P = p; cube.snap(C.solved()); draw(); },
    onMove(m, prev) { return false; },
    onSync() {},
    leave() { clearT(); setReadout(null); },
  };
};

// ----- Settings -----
Screens.settings = () => ({
  enter(P) {
    const sw = (id, on) => `<label class="sw"><input type="checkbox" id="${id}" ${on ? 'checked' : ''}><span></span></label>`;
    P.innerHTML = `<div class="box gl scroll" style="flex:1;min-height:0;padding:4px 16px">
      <div class="rowx"><div><b>השם שלך</b><small>מופיע במסך הבית</small></div><input type="text" id="sName" value="${esc(settings.name)}" style="width:160px;height:36px;border-radius:12px;border:1px solid rgba(15,26,46,.12);padding:0 10px;font:600 14px Heebo;text-align:right;direction:rtl;background:#fff"></div>
      <div class="rowx"><div><b>מהירות אנימציה</b><small>בהדגמות ובאימון המודרך</small></div><input type="range" id="sSpd" min="0.4" max="3" step="0.1" value="${settings.speed}"></div>
      <div class="rowx"><div><b>הדגשת חלקי השלב</b><small>מעמעם את כל מה שלא קשור לשלב הנוכחי</small></div>${sw('sHl', settings.hl)}</div>
      <div class="rowx"><div><b>זמן בדיקה בטיימר</b><small>מציג תזכורת לפני שמתחילים</small></div>${sw('sInsp', settings.insp)}</div>
      <div class="rowx"><div><b>מראה הקובייה</b><small>${esc((SKINS.find(k => k.id === cube.skin) || SKINS[0]).name)}</small></div><button class="btn" id="sSkin">${svg('i-cube')}החלף</button></div>
      <div class="rowx"><div><b>חיצים על הקובייה</b><small>מראה איזו פאה לסובב ולאיזה כיוון</small></div>${sw('sArr', settings.arrows)}</div>
      <div class="rowx"><div><b>רמז תנועה</b><small>השכבה שצריך לסובב "נוטה" קצת לכיוון הסיבוב</small></div>${sw('sGhost', settings.ghost)}</div>
      <div class="rowx"><div><b>אותיות על המרכזים</b><small>U D R L F B על הקובייה, כדי ללמוד את השמות</small></div>${sw('sLet', settings.letters)}</div>
      <div class="rowx"><div><b>טיפ אצבעות</b><small>איזו אצבע עושה כל מהלך</small></div>${sw('sFing', settings.fingers)}</div>
      <div class="rowx"><div><b>צלילים</b><small>צליל קטן כשהסיבוב נכון, באזר כשטעית</small></div>${sw('sSnd', settings.sound)}</div>
      <div class="rowx"><div><b>ג׳יירו – הקובייה במסך זזה עם היד</b><small>${Smart.status === 'on' ? esc(gyroStatus()) : 'לכיול: החזק צהוב למעלה וירוק מקדימה ולחץ "כייל"'}</small></div>${sw('sGyro', settings.gyroOn)}</div>
      <div class="rowx"><div><b>כיול ג׳יירו</b><small>אם הקובייה במסך לא באותו כיוון כמו ביד</small></div><button class="btn" id="sCal">${svg('i-target')}כייל</button></div>
      <div class="rowx"><div><b>איפוס זווית מבט</b><small>או לחיצה כפולה על הקובייה</small></div><button class="btn" id="sView">${svg('i-sync')}אפס</button></div>
      <div class="rowx"><div><b>קובייה שמורה</b><small>${esc((store.get('dev', null) || {}).name || 'אין')}</small></div><button class="btn" id="sForget">שכח</button></div>
      <div class="rowx"><div><b>מחיקת היסטוריה</b><small>${solves().length} פתרונות שמורים</small></div><button class="btn" id="sClear">${svg('i-trash')}מחק</button></div>
      <div class="rowx"><div><b>גרסה</b><small>מאמן קובייה ${isNative ? 'לאנדרואיד' : 'לדפדפן'}</small></div></div></div>`;
    P.querySelector('#sName').oninput = e => { settings.name = e.target.value || 'נועם'; saveSettings(); };
    P.querySelector('#sSpd').oninput = e => { settings.speed = +e.target.value; cube.setSpeed(settings.speed); saveSettings(); };
    P.querySelector('#sHl').onchange = e => { settings.hl = e.target.checked; saveSettings(); };
    P.querySelector('#sInsp').onchange = e => { settings.insp = e.target.checked; saveSettings(); };
    P.querySelector('#sGyro').onchange = e => { settings.gyroOn = e.target.checked; saveSettings(); if (!settings.gyroOn) stopGyro(); else GY.ref = null; };
    P.querySelector('#sArr').onchange = e => { settings.arrows = e.target.checked; saveSettings(); if (!settings.arrows) cube.showArrow(null); };
    P.querySelector('#sGhost').onchange = e => { settings.ghost = e.target.checked; saveSettings(); cube.setGhost(settings.ghost); };
    P.querySelector('#sLet').onchange = e => { settings.letters = e.target.checked; saveSettings(); cube.setLetters(settings.letters); };
    P.querySelector('#sFing').onchange = e => { settings.fingers = e.target.checked; saveSettings(); };
    P.querySelector('#sSnd').onchange = e => { settings.sound = e.target.checked; saveSettings(); if (settings.sound) SND.good(); };
    P.querySelector('#sSkin').onclick = () => go('skins');
    P.querySelector('#sCal').onclick = () => calibrateGyro();
    P.querySelector('#sView').onclick = () => { GY.ref = null; cube.resetView(); toast('הזווית אופסה'); };
    P.querySelector('#sForget').onclick = () => { store.set('dev', null); toast('הקובייה נשכחה'); go('settings'); };
    P.querySelector('#sClear').onclick = async () => { if (await confirmSheet('למחוק את כל הפתרונות?', 'אי אפשר לשחזר את זה.', 'מחק הכל')) { store.set('solves', []); toast('נמחק'); go('settings'); } };
    viewLiveOrSolved();
  },
  leave() { renderTop(); },
});

// ---------- boot ----------
cube.setSkin(settings.skin); cube.setGhost(settings.ghost); cube.setLetters(settings.letters); cube.setSpeed(settings.speed);
document.body.dataset.skin = settings.skin;
renderDev();
go('home');
setTimeout(autoReconnect, 800);
window.__app = {go, cube, C, Smart, get live() { return live; }, set live(v) { live = v; }};
