import * as C from './core.js';
import {createCube3D, SKINS} from './cube3d.js';
import {Smart, isNative, Diag} from './ble.js';
import {SETS, SET_ORDER, SET_SHORT, LESSONS} from './data.js';
import {artAcademy, artGuided, artAlgs, artTimer, artCross, llDiagram, caseDiagram} from './art.js';
import workerSrc from './gen/worker.wjs';

// ---------- helpers ----------
const $ = id => document.getElementById(id);
const esc = s => String(s).replace(/[&<>"']/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c]));
// bidi-safe text: Latin runs (moves, names, numbers) isolated as LTR inside Hebrew
const bd = t => String(t).split(/([A-Za-z0-9](?:[A-Za-z0-9'’+\-=/×]|\.(?=[0-9]))*(?:[ ]+[A-Za-z0-9](?:[A-Za-z0-9'’+\-=/×]|\.(?=[0-9]))*)*)/).map((x, i) => i % 2 ? `<bdi dir="ltr">${esc(x)}</bdi>` : esc(x)).join('');
const svg = id => `<svg class="i"><use href="#${id}"/></svg>`;
const store = {
  get(k, d) { try { const v = localStorage.getItem('ct.' + k); return v ? JSON.parse(v) : d; } catch (e) { return d; } },
  set(k, v) { try { localStorage.setItem('ct.' + k, JSON.stringify(v)); } catch (e) {} },
};
const settings = Object.assign({name: 'נועם', speed: 1, hl: true, gyroOn: true, arrows: true, insp: false, skin: 'real', ghost: true, letters: true, sound: true, fingers: true, test: false}, store.get('settings', {}));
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
  const half = new Map(), swp = new Map();
  moves.forEach((m, i) => { if (m % 3 === 1) { for (const q of [m - 1, m + 1]) { const k = C.stateKey(C.mult(states[i], C.MOVES[q])); if (!half.has(k)) half.set(k, i); } } });
  // opposite faces commute (R L' = L' R): accept the second one first
  moves.forEach((m, i) => { const n = moves[i + 1]; if (n == null) return; const f = (m / 3) | 0, g = (n / 3) | 0; if (f !== g && f % 3 === g % 3) { const k = C.stateKey(C.mult(states[i], C.MOVES[n])); if (!idx.has(k) && !swp.has(k)) swp.set(k, i); } });
  const t = {
    states, moves, i: 0, half: -1, sw: -1, off: [], get done() { return t.i === moves.length && !t.off.length && t.half < 0 && t.sw < 0; },
    status: '',
    next() { return t.off.length ? t.fix()[0] : t.i < moves.length ? moves[t.i] : null; },
    step(m, s) {
      const k = C.stateKey(s), bi = t.i, bh = t.half, bo = t.off.length;
      if (idx.has(k)) { t.i = idx.get(k); t.half = -1; t.sw = -1; t.off = []; }
      else if (half.has(k)) { t.i = half.get(k); t.half = t.i; t.sw = -1; t.off = []; }
      else if (swp.has(k)) { t.i = swp.get(k); t.sw = t.i; t.half = -1; t.off = []; if (!bo) { t.status = 'ok'; return t; } }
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
  tick(accent) { this.tone(accent ? 1760 : 1180, 0.035, 'triangle', accent ? 0.09 : 0.06); },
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
function cntGet(k) { return (store.get('cnt', {})[k]) || 0; }
function dayInc(k, n) { const c = store.get('cnt', {}); c[k] = (c[k] || 0) + (n || 1); store.set('cnt', c); const t = today(); let d = store.get('today', {}); if (d.d !== t) d = {d: t}; d[k] = (d[k] || 0) + (n || 1); store.set('today', d); }
function dayGet(k) { const d = store.get('today', {}); return d.d === today() ? (d[k] || 0) : 0; }
const SRS_DAYS = [0, 1, 2, 4, 7, 15, 30];
function srsGrade(id, ok) { const st = store.get('algs', {}); const s = st[id] || {n: 0}; s.box = ok ? Math.min((s.box || 0) + 1, 6) : 1; s.due = Date.now() + SRS_DAYS[s.box] * 86400000 - 3600000; if (!ok) s.miss = (s.miss || 0) + 1; st[id] = s; store.set('algs', st); }
function dueList() { const st = store.get('algs', {}), now = Date.now(), out = []; for (const k of SET_ORDER) for (const c of SETS[k].cases) { const s = st[c.id]; if (s && s.box && s.due <= now) out.push({set: k, c}); } return out; }
function recommendSet() { const st = store.get('algs', {}); return ['oll2', 'pll2', 'f2l', 'pll', 'oll'].find(k => SETS[k].cases.some(c => !(st[c.id] || {}).known)) || 'pll'; }
// coach: where does time go in the last solves?
function insights(list) {
  const rs = (list || solves()).filter(r => r.sp && r.rc).slice(-12); if (rs.length < 3) return [];
  const av = f => rs.reduce((a, r) => a + f(r), 0) / rs.length, out = [];
  const crossX = av(r => r.op ? Math.max(0, r.mv[0] - r.op[0]) : 0), crossT = av(r => r.sp[0]);
  if (crossX >= 1.5) out.push({k: 'cross', loss: crossX * crossT / Math.max(1, av(r => r.mv[0])), t: 'צלב ארוך מדי', x: 'הצלב שלך ארוך בממוצע ב-' + crossX.toFixed(1) + ' מהלכים מהקצר. תרגל במאמן הצלב: תכנן לפני הסיבוב הראשון.', go: 'cross'});
  const f2lP = av(r => r.pz[1]), f2lT = av(r => r.sp[1]);
  if (f2lP > 0.18 * f2lT) out.push({k: 'look', loss: f2lP - 0.12 * f2lT, t: 'עצירות ב-F2L', x: 'בממוצע ' + (f2lP / 1000).toFixed(1) + ' שניות של עצירות ב-F2L. פתרונות איטיים עם מטרונום מלמדים להסתכל קדימה בלי לעצור.', go: 'slow'});
  const oR = av(r => r.rc[2]), pR = av(r => r.rc[3]);
  if (oR > 900) out.push({k: 'ollr', loss: oR - 600, t: 'זיהוי OLL איטי', x: 'לוקח לך ' + (oR / 1000).toFixed(1) + ' שניות לזהות את ה-OLL. תרגל זיהוי מהיר במאמן האלגוריתמים.', go: 'recog:' + (SETS.oll.cases.some(c => (store.get('algs', {})[c.id] || {}).known) ? 'oll' : 'oll2')});
  if (pR > 900) out.push({k: 'pllr', loss: pR - 600, t: 'זיהוי PLL איטי', x: 'לוקח לך ' + (pR / 1000).toFixed(1) + ' שניות לזהות את ה-PLL. תרגל זיהוי מהיר במאמן האלגוריתמים.', go: 'recog:' + (SETS.pll.cases.some(c => (store.get('algs', {})[c.id] || {}).known) ? 'pll' : 'pll2')});
  const ollMv = av(r => r.mv[2]), pllMv = av(r => r.mv[3]);
  if (ollMv > 16) out.push({k: 'oll', loss: (ollMv - 10) * 120, t: 'OLL בשני שלבים', x: 'ה-OLL שלך לוקח ' + ollMv.toFixed(0) + ' מהלכים. כל OLL מלא שתלמד חוסך מהלכים וזמן זיהוי.', go: 'trainer:oll'});
  if (pllMv > 17) out.push({k: 'pll', loss: (pllMv - 12) * 120, t: 'PLL בשני שלבים', x: 'ה-PLL שלך לוקח ' + pllMv.toFixed(0) + ' מהלכים. ה-PLL המלא (21) הוא הצעד הבא הכי משתלם.', go: 'trainer:pll'});
  return out.sort((a, b) => b.loss - a.loss);
}
// personal course: built from a real solve, targets what went worst, then the next course follows
function buildCourse(rec) {
  const ins = insights(), items = [], st = store.get('algs', {});
  const add = it => { if (items.length < 4 && !items.some(x => x.k === it.k)) items.push(it); };
  try {
    if (rec.op && rec.mv[0] > rec.op[0] + 1 && rec.st) add({k: 'guided', t: 'הצלב הקצר של הפתרון שלך', x: 'עשית ' + rec.mv[0] + ' מהלכים, אפשר היה ' + rec.op[0] + '. תראה איך.', n: 1, go: 'guided:' + rec.st});
    const S0 = C.fromFacelets(rec.st), seq = [...(rec.ms || '')].map(ch => ch.charCodeAt(0) - 97);
    if (S0 && rec.mk) {
      const sF = C.applyMoves(S0, seq.slice(0, rec.mk[1] + 1)), sO = C.applyMoves(S0, seq.slice(0, rec.mk[2] + 1));
      const o = C.solveOLL(sF), q = C.solvePLL(sO);
      const oid = o && o.name.startsWith('OLL ') ? 'oll-' + o.name.slice(4) : null, pid = q && q.name.startsWith('PLL ') ? 'pll-' + q.name.slice(4) : null;
      if (oid && !(st[oid] || {}).known && rec.mv[2] > (rec.op ? rec.op[2] : 10) + 3) add({k: 'learn', id: oid, set: 'oll', t: 'למד את ה-OLL שהיה לך', x: o.name + ' – עם אלגוריתם אחד במקום שניים.', n: 1});
      if (pid && !(st[pid] || {}).known && rec.mv[3] > (rec.op ? rec.op[3] : 12) + 3) add({k: 'learn', id: pid, set: 'pll', t: 'למד את ה-PLL שהיה לך', x: q.name + '-Perm – אלגוריתם אחד במקום שניים.', n: 1});
    }
  } catch (e) {}
  for (const x of ins) {
    if (x.go === 'cross') add({k: 'cross', t: '5 צלבים במאמן הצלב', x: x.x, n: 5});
    else if (x.go === 'slow') add({k: 'slow', t: '3 פתרונות רצף איטיים', x: x.x, n: 3});
    else if (x.go.startsWith('recog')) add({k: 'recog', set: x.go.slice(6), t: '20 זיהויים מהירים', x: x.x, n: 20});
  }
  if (items.length < 2) add({k: 'slow', t: '2 פתרונות רצף איטיים', x: 'מסובבים לאט בלי לעצור – משפר את ההסתכלות קדימה.', n: 2});
  if (items.length < 3 && dueList().length) add({k: 'rev', t: 'חזרה על אלגוריתמים', x: 'כדי שלא תשכח את מה שלמדת.', n: Math.min(5, dueList().length)});
  items.push({k: 'solves', t: '5 פתרונות לבדיקה', x: 'נראה אם השתפרת, ואז אבנה את הקורס הבא.', n: 5});
  items.forEach(it => it.base = cntGet(it.k));
  const avg = solves().filter(r => r.sp).slice(-5);
  const c = {id: Date.now(), items, before: avg.length ? Math.round(avg.reduce((a, r) => a + r.t, 0) / avg.length) : null, num: (store.get('course', null) || {num: 0}).num + 1};
  store.set('course', c); return c;
}
function itemDone(it) { if (it.k === 'learn') return !!(store.get('algs', {})[it.id] || {}).known; if (it.k === 'guided') return !!it.done; return cntGet(it.k) - it.base >= it.n; }
function itemProg(it) { return it.k === 'learn' || it.k === 'guided' ? (itemDone(it) ? 1 : 0) : Math.min(it.n, cntGet(it.k) - it.base); }
function courseState() { const c = store.get('course', null); if (!c) return null; const d = c.items.filter(itemDone).length; return {c, d, all: d === c.items.length}; }
function courseHTML(cs) {
  const {c, d, all} = cs, after = all ? solves().filter(r => r.d > c.id).slice(-5) : [], av = after.length ? after.reduce((a, r) => a + r.t, 0) / after.length : null;
  return `<div class="course"><div class="hd"><h2>הקורס האישי שלך · ${c.num}</h2><span class="tag ${all ? 'okt' : ''}">${d}/${c.items.length}</span></div>
    ${all ? `<div class="callout ok"><b>הקורס הושלם!</b><span>${c.before && av ? 'ממוצע לפני: ' + fmtT(c.before) + ' · אחרי: ' + fmtT(av) + (av < c.before ? ' – השתפרת!' : ' – ממשיכים.') : ''} הפתרון הבא בטיימר יבנה קורס חדש.</span></div>` : ''}
    ${c.items.map((it, i) => { const dn = itemDone(it); return `<button class="citem ${dn ? 'done' : ''}" data-ci="${i}"><span class="cn">${dn ? svg('i-chk') : i + 1}</span><div><b>${bd(it.t)}</b><small>${bd(it.x)}</small></div><span class="mono">${it.k === 'learn' || it.k === 'guided' ? '' : itemProg(it) + '/' + it.n}</span></button>`; }).join('')}</div>`;
}
function courseGo(i) {
  const cs = courseState(); if (!cs) return; const it = cs.c.items[i]; closeSheet();
  if (it.k === 'guided') { it.done = true; store.set('course', cs.c); const st = C.fromFacelets(it.go.slice(7)); if (st) go('guided', {state: st, text: 'הצלב הקצר של הפתרון שלך'}); }
  else if (it.k === 'learn') go('trainer', {set: it.set, learn: it.id});
  else if (it.k === 'cross') go('cross'); else if (it.k === 'slow') go('timer', {slow: true});
  else if (it.k === 'recog') go('trainer', {set: it.set, recog: true}); else if (it.k === 'rev') go('trainer', {review: true}); else go('timer');
}
function openCourse() { const cs = courseState(); if (!cs) { toast('פתור פתרון אחד בטיימר עם הקובייה החכמה, ואבנה לך קורס'); return; } sheet(courseHTML(cs) + `<div class="acts2"><button class="btn" data-close>סגור</button></div>`, b => b.querySelectorAll('.citem').forEach(x => x.onclick = () => courseGo(+x.dataset.ci))); }
function goTarget(g) { if (g === 'course') { openCourse(); return; } if (g === 'review') go('trainer', {review: true}); else if (g === 'slow') go('timer', {slow: true}); else if (g.startsWith('recog:')) go('trainer', {set: g.slice(6), recog: true}); else if (g.startsWith('trainer:')) go('trainer', g.slice(8)); else go(g); }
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
let lastMoveT = 0, gyroKickT = 0;
Smart.on('move', ev => {
  lastMoveT = performance.now();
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
let userOff = false, reconT = [], lastSt = 'off';
Smart.on('status', s => { const was = lastSt; lastSt = s; if (s === 'off') { live = null; stopGyro(); if (!userOff && was === 'on' && store.get('dev', null)) { toast('החיבור לקובייה נותק – מתחבר מחדש'); reconT.forEach(clearTimeout); reconT = [1500, 6000, 15000, 30000].map(ms => setTimeout(autoReconnect, ms)); } } else if (s === 'on') { reconT.forEach(clearTimeout); reconT = []; userOff = false; } renderDev(); if (screen && screen.onStatus) screen.onStatus(s); });
// Gyro: map GAN frame (+X red, +Y blue, +Z white) to the view, calibrate to "yellow up, green front",
// smooth in the render loop and lead the motion slightly to hide Bluetooth latency.
const GY = {ref: null, prev: null, prevT: 0, last: 0, flip: null, tmp: null, out: null};
function stopGyro() { GY.ref = null; GY.prev = null; GY.prevOut = null; GY.last = 0; cube.setGyroTarget(null); renderGyroBtn(); }
function calibrateGyro() { GY.prevOut = null; GY.ref = null; toast('כויל – החזק צהוב למעלה וירוק מקדימה'); vibrate(20); }
Smart.on('gyro', ev => {
  if (!settings.gyroOn || !ev.quaternion) return;
  const T = cube.THREE, q = ev.quaternion, now = performance.now();
  if (!GY.flip) { GY.flip = new T.Quaternion().setFromAxisAngle(new T.Vector3(0, 0, 1), Math.PI); GY.tmp = new T.Quaternion(); GY.out = new T.Quaternion(); }
  const A = new T.Quaternion(q.x, q.z, -q.y, q.w).normalize().multiply(GY.flip);
  const firstSeen = !GY.last; GY.last = now; GY.everOn = true;
  if (!GY.ref) GY.ref = A.clone().invert();
  // orientation now + angular velocity: the 3D cube extrapolates every frame (60 fps) between the cube's ~25 Hz samples
  GY.out.copy(cube.defaultQuat()).multiply(GY.tmp.copy(GY.ref).multiply(A));
  let axis = null, rate = 0;
  if (GY.prevOut) {
    const dtE = now - GY.prevT;
    if (dtE > 4 && dtE < 160) {
      const d = GY.out.clone().multiply(GY.prevOut.clone().invert());
      if (d.w < 0) { d.x = -d.x; d.y = -d.y; d.z = -d.z; d.w = -d.w; }
      const ang = 2 * Math.acos(Math.min(1, d.w)), sn = Math.sqrt(Math.max(0, 1 - d.w * d.w));
      if (ang > 1e-4 && sn > 1e-6) { axis = new T.Vector3(d.x / sn, d.y / sn, d.z / sn); rate = Math.min(0.03, ang / dtE); }
    }
  }
  GY.prev = A; GY.prevT = now; GY.prevOut = (GY.prevOut || new T.Quaternion()).copy(GY.out);
  cube.setGyroTarget(GY.out, axis, rate);
  if (firstSeen) renderGyroBtn();
});
setInterval(() => {
  const now = performance.now();
  if (GY.last && now - GY.last > 1500) { GY.prev = null; GY.prevOut = null; }
  if (Smart.status === 'on' && settings.gyroOn && GY.everOn && now - GY.last > 4000 && lastMoveT > GY.last + 2500 && now - gyroKickT > 60000) restartGyro(true);
}, 1000);
async function restartGyro(auto) { gyroKickT = performance.now(); toast(auto ? 'הג׳יירו נעצר – מחבר מחדש את הקובייה' : 'מפעיל מחדש את הג׳יירו'); userOff = false; GY.last = 0; try { await Smart.disconnect(); } catch (e) {} }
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
// browser (desktop) connection: explain exactly what went wrong and how to fix it
const inFrame = (() => { try { return window.self !== window.top; } catch (e) { return true; } })();
function btTrouble(e) {
  const m = String((e && (e.message || e)) || ''), n = (e && e.name) || '';
  if (!navigator.bluetooth) return {t: 'הדפדפן הזה לא תומך ב-Bluetooth', x: inFrame ? 'הדף פתוח בתוך חלון אחר (כמו התצוגה באפליקציית Claude), ושם אין גישה ל-Bluetooth. פתח את הקובץ CubeTrainer.html ישירות ב-Chrome או ב-Edge.' : 'פתח את הקובץ ב-Chrome או ב-Edge במחשב. Firefox ו-Safari לא תומכים ב-Bluetooth מדפדפן.', open: inFrame};
  if (n === 'SecurityError' || /permissions policy|disallowed|not allowed/i.test(m)) return {t: 'החלון הזה חוסם Bluetooth', x: 'פתח את הקובץ CubeTrainer.html ישירות ב-Chrome או ב-Edge, לא בתוך תצוגה מקדימה.', open: inFrame};
  if (n === 'NotFoundError' && /cancel/i.test(m)) return {t: 'לא נבחרה קובייה', x: 'בחלון שנפתח צריך ללחוץ על שם הקובייה (GANi4_...) ואז "התאם/Pair".'};
  if (n === 'NotFoundError' || /no devices|not found/i.test(m)) return {t: 'הקובייה לא נמצאה', x: '1. הקובייה מחוברת רק למכשיר אחד: סגור את האפליקציה בטלפון ואת CubeStation (גם מהרקע).\n2. סובב את הקובייה כדי להעיר אותה.\n3. ודא שה-Bluetooth במחשב דלוק.'};
  if (n === 'TimeoutError') return {t: 'החיבור לקח יותר מדי זמן', x: 'סגור את האפליקציה בטלפון ואת CubeStation, סובב את הקובייה ונסה שוב.'};
  if (/GATT|network|disconnected|connection/i.test(m + n)) return {t: 'הקובייה נמצאה אבל החיבור נפל', x: 'כנראה היא עדיין מחוברת לטלפון. סגור שם את האפליקציה, ונסה שוב. אם זה חוזר – כבה והדלק את ה-Bluetooth במחשב.'};
  return {t: 'החיבור נכשל', x: m || n};
}
function btTroubleSheet(e) {
  const r = btTrouble(e);
  sheet(`<h3>${esc(r.t)}</h3><p style="white-space:pre-line">${esc(r.x)}</p><div class="acts2">${r.open ? `<button class="btn pri" id="bWin">${svg('i-play')}פתח בחלון נפרד</button>` : `<button class="btn pri" id="bAgain">${svg('i-bt')}נסה שוב</button>`}<button class="btn" data-close>סגור</button></div>`, b => {
    const w = b.querySelector('#bWin'); if (w) w.onclick = () => { try { window.open(location.href, '_blank'); } catch (x) {} };
    const a = b.querySelector('#bAgain'); if (a) a.onclick = () => { closeSheet(); setTimeout(openDevice, 50); };
  });
}
const ERR = {perm: 'צריך לאשר הרשאת בלוטות׳ כדי לחבר את הקובייה.', off: 'הבלוטות׳ כבוי. הדלק אותו ונסה שוב.', nobt: 'אין בלוטות׳ במכשיר הזה.'};
function openDevice() {
  if (Smart.status === 'on') {
    sheet(`<h3>${esc(Smart.name || 'קובייה חכמה')}</h3><p>מחוברת${Smart.battery != null ? ' · סוללה ' + Smart.battery + '%' : ''}${Smart.mac ? ' · <span class="mono">' + esc(Smart.mac) + '</span>' : ''}</p>
      <div class="rowx"><div><b>הקובייה פתורה אבל באפליקציה לא?</b><small>פתור אותה ביד ולחץ כאן כדי לאפס את המעקב</small></div><button class="btn" id="dReset">${svg('i-sync')}אפס לפתור</button></div>
      <div class="rowx"><div><b>סנכרון מצב</b><small>קורא מחדש את מצב הקובייה</small></div><button class="btn" id="dSync">${svg('i-sync')}סנכרן</button></div>
      <div class="rowx"><div><b>ג׳יירו</b><small id="dGyro"></small></div><button class="btn" id="dCal">${svg('i-target')}כייל</button><button class="btn" id="dGyR">${svg('i-rep')}הפעל מחדש</button></div>
      <div class="diag mono" id="dDiag"></div>
      <div class="acts2"><button class="btn" id="dCopy">העתק אבחון</button><button class="btn dark" id="dOff">נתק</button><button class="btn" data-close>סגור</button></div>`, b => {
      const upd = () => { const g = b.querySelector('#dGyro'); if (!g) return; g.textContent = gyroStatus(); b.querySelector('#dDiag').textContent = diagText(); };
      upd(); const iv = setInterval(upd, 500); sheetCleanup = () => clearInterval(iv);
      b.querySelector('#dCal').onclick = () => { calibrateGyro(); };
      b.querySelector('#dGyR').onclick = () => { closeSheet(); restartGyro(false); };
      b.querySelector('#dCopy').onclick = () => copyText(diagText());
      b.querySelector('#dReset').onclick = async () => { await Smart.markSolved(); toast('המעקב אופס למצב פתור'); closeSheet(); };
      b.querySelector('#dSync').onclick = () => { Smart.requestFacelets(); toast('מסנכרן'); closeSheet(); };
      b.querySelector('#dOff').onclick = async () => { userOff = true; await Smart.disconnect(); closeSheet(); };
    });
    return;
  }
  if (!isNative) {
    sheet(`<h3>חיבור קובייה חכמה</h3><p>1. סגור את האפליקציה בטלפון ואת CubeStation – הקובייה מתחברת רק למכשיר אחד.<br>2. סובב את הקובייה, לחץ "חפש" ובחר אותה מהרשימה.</p>${!navigator.bluetooth ? `<p class="warnmsg">${esc(btTrouble(null).x)}</p>` : ''}<div class="acts2"><button class="btn pri" id="bGo">${svg('i-bt')}חפש קובייה</button><button class="btn" data-close>ביטול</button></div>`, b => {
      b.querySelector('#bGo').onclick = async () => {
        if (!navigator.bluetooth) { btTroubleSheet(null); return; }
        try { await Smart.connect(null, askMac); closeSheet(); toast('מחובר'); vibrate(30); }
        catch (e) { btTroubleSheet(e); }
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
const TITLES = {academy: 'אקדמיה', guided: 'אימון מודרך', trainer: 'מאמן אלגוריתמים', cross: 'מאמן צלב', timer: 'טיימר', progress: 'התקדמות', settings: 'הגדרות', skins: 'מראה הקובייה', replay: 'שחזור פתרון'};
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
  const p = $('panel'); p.innerHTML = ''; p.classList.remove('swap'); void p.offsetWidth; p.classList.add('swap'); screen.enter(p); cube.pop();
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
    const done = store.get('lessons', []).length, st = store.get('algs', {}), known = Object.values(st).filter(x => x.known).length, xs = store.get('cross', []);
    p.innerHTML = `<div class="hello"><div><b>שלום, ${esc(settings.name)}</b><span>${Smart.status === 'on' ? 'הקובייה מחוברת – בוא נתאמן' : 'חבר את הקובייה החכמה, או התחל בלי'}</span></div>
        <button class="hstats" data-go="progress"><span><i>שיא</i><b class="mono">${fmtT(best)}</b></span><span><i>ao5</i><b class="mono">${fmtT(a5)}</b></span><span><i>רצף</i><b class="mono">${streak()}</b></span></button></div>
      <div class="plan" id="plan">${planHTML()}</div>
      <div class="cards">
        <button class="card g-acad" data-go="academy"><div class="art">${artAcademy()}</div><b>אקדמיה</b><small>${done}/${LESSONS.length} שיעורים</small></button>
        <button class="card big g-guide" data-go="guided"><div class="art">${artGuided()}</div><b>אימון מודרך</b><small>הפתרון הכי קצר, שלב אחרי שלב</small></button>
        <button class="card g-timer" data-go="timer"><div class="art">${artTimer()}</div><b>טיימר</b><small>עם ניתוח לכל פתרון</small></button>
        <button class="card g-alg" data-go="trainer"><div class="art">${artAlgs()}</div><b>אלגוריתמים</b><small>${known ? known + ' מקרים למדת' : '<bdi>F2L · OLL · PLL</bdi>'}</small></button>
        <button class="card g-cross" data-go="cross"><div class="art">${artCross()}</div><b>מאמן צלב</b><small>${xs.length ? xs.length + ' ניסיונות' : 'צעד אחרי צעד'}</small></button>
      </div>`;
    p.querySelectorAll('[data-go]').forEach(b => b.onclick = () => go(b.dataset.go));
    p.querySelectorAll('[data-pg]').forEach(b => b.onclick = () => goTarget(b.dataset.pg));
    if (live) cube.snap(live); else { cube.snap(C.solved()); cube.setAutoSpin(true); }
  },
  onSync() { cube.setAutoSpin(false); cube.snap(live); },
  onStatus(s) { if (s === 'on') { cube.setAutoSpin(false); } go('home'); },
});

// today's plan: short focused blocks, chosen from due reviews, the learning path and the weakest stage
function planHTML() {
  const due = dueList().length, ins = insights(), focus = ins[0], rs = recommendSet(), items = [], cs = courseState();
  if (cs) items.push({g: 'course', t: 'הקורס שלך', v: cs.d, of: cs.c.items.length});
  if (due) items.push({g: 'review', t: 'חזרה', v: dayGet('rev'), of: due + dayGet('rev')});
  items.push({g: 'trainer:' + rs, t: 'למד חדשים', v: dayGet('learn'), of: 3});
  if (focus && focus.go === 'slow') items.push({g: 'slow', t: 'רצף איטי', v: dayGet('slow'), of: 3});
  else if (focus && focus.go.startsWith('recog')) items.push({g: focus.go, t: 'זיהוי', v: dayGet('recog'), of: 20});
  else items.push({g: 'cross', t: 'צלב', v: dayGet('cross'), of: 5});
  if (!focus || focus.go !== 'slow') items.push({g: 'slow', t: 'רצף איטי', v: dayGet('slow'), of: 2});
  items.push({g: 'timer', t: 'פתרונות', v: dayGet('solves'), of: 5});
  return `<span class="pl-t">האימון של היום</span>` + items.slice(0, 5).map(x => { const d = x.v >= x.of; return `<button class="pchip ${d ? 'done' : ''}" data-pg="${x.g}"><b>${x.t}</b><span class="mono">${Math.min(x.v, x.of)}/${x.of}</span><i style="width:${Math.min(100, Math.round(x.v / x.of * 100))}%"></i></button>`; }).join('');
}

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
    const a = sts.querySelector('.act'); if (a) sts.scrollBy({left: a.getBoundingClientRect().left - sts.getBoundingClientRect().left - (sts.clientWidth - a.offsetWidth) / 2});
    const tag = st.key === 'oll' || st.key === 'pll' ? st.title.split(' · ')[1] : st.slot !== undefined ? 'F2L · ' + C.SLOTS[st.slot].name : st.key === 'cross' ? 'Cross' : 'Kociemba';
    const info = st.alg ? (st.key === 'oll' ? 'מכוונים את כל השכבה העליונה לצהוב, בלי לשבור את שתי השכבות התחתונות.' : 'מסדרים את חלקי השכבה העליונה במקומם – השלב האחרון.') : (st.info || '');
    box.innerHTML = `<div class="hd"><h2>${bd(st.title.split(' · ')[0])}</h2><span class="tag">${bd(tag)}</span></div><p>${bd(info)}</p>` +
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
Screens.timer = (arg) => {
  let phase = 'idle', seq = [], track = null, t0 = 0, tEnd = 0, raf = 0, log = [], startState = null, armT = 0, armed = false, inspT = 0, last = null;
  let P, met = arg && arg.slow ? store.get('metBpm', 90) : 0, beatT = 0, beatN = 0, lastMv = 0, flagged = false, pauses = 0, lastSlow = null;
  const BPMS = [0, 60, 90, 120, 150];
  function metLabel() { const b = P.querySelector('#tMet'); if (b) { b.innerHTML = svg('i-bolt') + (met ? met + ' BPM' : 'מטרונום'); b.classList.toggle('pri', !!met); } }
  function beat() {
    beatN++; SND.tick(beatN % 4 === 1); const c = P.querySelector('#tClock'); if (c) { c.classList.remove('pulse'); void c.offsetWidth; c.classList.add('pulse'); }
  }
  function pauseCheck() { if (met && phase === 'solving' && Smart.status === 'on' && performance.now() - lastMv > 1.75 * 60000 / met && !flagged) { flagged = true; pauses++; vibrate(60); $('stage').classList.add('fb-bad'); setTimeout(() => $('stage').classList.remove('fb-bad'), 320); sub('<b class="bad">עצירה!</b> המשך לסובב בקצב · עצירות: <span class="mono">' + pauses + '</span>'); } }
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
    else if (phase === 'ready' && met) { sub('פתרון איטי בקצב ' + met + ' BPM: מהלך על כל ביט, ואסור לעצור. תסתכל על הזוג הבא בזמן שאתה מסובב. הטיימר מתחיל בסיבוב הראשון.'); setReadout(null); }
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
    if (met) {
      const sl = store.get('slow', []), l5 = sl.slice(-5), clean = sl.slice(-3).filter(r => !r.pz && r.bpm >= met).length;
      h = `<div class="box gl"><div class="hd"><h2>פתרונות רצף</h2><span class="tag">${sl.length} פתרונות</span></div>
        <p>${lastSlow ? (lastSlow.pz ? `<b>${lastSlow.pz} עצירות</b> בפתרון האחרון. נסה לסובב לאט יותר ולהסתכל על החלק הבא.` : '<b class="okc">אפס עצירות – מצוין!</b>') : 'מסובבים לאט בקצב קבוע ולא עוצרים אף פעם. זו הדרך הכי יעילה לשפר את ההסתכלות קדימה (lookahead).'}</p>
        ${clean >= 3 ? `<div class="callout ok"><b>3 פתרונות בלי עצירות</b><span>הגיע הזמן להעלות קצב.</span></div>` : ''}
        <div class="mini3">${l5.map(r => `<div><span class="k">${r.bpm} BPM · ${fmtT(r.t)}</span><b class="mono ${r.pz ? 'badc' : 'okc'}">${r.pz}</b></div>`).join('') || '<div><span class="k">עוד אין</span><b>—</b></div>'}</div></div>`;
    } else {
      if (last && last.mv) h = analysisHTML(last) + h;
      const cst = courseState(); if (cst) h = `<button class="crow gl" id="tCourse"><span class="cn2">${svg('i-target')}</span><div><b>הקורס האישי שלך · ${cst.c.num}</b><small>${cst.all ? 'הושלם! הפתרון הבא יבנה קורס חדש' : 'הבא: ' + esc((cst.c.items.find(x => !itemDone(x)) || {}).t || '')}</small></div><span class="mono">${cst.d}/${cst.c.items.length}</span></button>` + h;
      const ins = insights();
      if (ins.length) h += `<div class="box gl coach"><div class="hd"><h2>איפה הזמן הולך</h2><span class="tag">12 אחרונים</span></div>${ins.slice(0, 2).map((x, i) => `<button class="ins" data-g="${x.go}"><b>${bd(x.t)}</b><small>${bd(x.x)}</small><span class="mono">~${(x.loss / 1000).toFixed(1)}s</span></button>`).join('')}</div>`;
    }
    side.innerHTML = h;
    side.querySelectorAll('.ins').forEach(b => b.onclick = () => goTarget(b.dataset.g));
    const tc = side.querySelector('#tCourse'); if (tc) tc.onclick = openCourse;
    const lb = side.querySelector('#learn'); if (lb) lb.onclick = () => { const st = C.fromFacelets(last.st); if (st) go('guided', {state: st, text: last.sc}); };
    const rb = side.querySelector('#replay'); if (rb) rb.onclick = () => go('replay', last);
  }
  function tick() { if (phase !== 'solving') return; pauseCheck(); const el = performance.now() - t0; tEl().textContent = fmtT(el); if (log.length > 1 && Smart.status === 'on' && !flagged) sub('<span class="mono">' + log.length + '</span> מהלכים · <span class="mono">' + (log.length / (el / 1000)).toFixed(1) + '</span> TPS'); raf = requestAnimationFrame(tick); }
  function startSolve() { clearInterval(inspT); phase = 'solving'; t0 = performance.now(); log = []; lastMv = t0; flagged = false; pauses = 0; startState = live ? live : null; tEl().className = 't'; draw(); raf = requestAnimationFrame(tick); try { window.CubeNative && window.CubeNative.keepAwake(true); } catch (e) {} }
  function stopSolve() {
    tEnd = performance.now(); cancelAnimationFrame(raf); phase = 'done'; const t = tEnd - t0; tEl().textContent = fmtT(t);
    if (met) {
      const r = {t: Math.round(t), d: Date.now(), pz: pauses, bpm: met, n: log.length};
      const sl = store.get('slow', []); sl.push(r); store.set('slow', sl.slice(-300)); lastSlow = r; dayInc('slow'); markDay();
      if (!pauses) { SND.win(); confetti(60); } else SND.stage();
      sub(`<span class="mono">${log.length}</span> מהלכים · <b class="${pauses ? 'bad' : 'okc'}">${pauses} עצירות</b>`); drawSide();
      setTimeout(() => { if (screen && screen.name === 'timer' && phase === 'done') prepare(); }, 2200); return;
    }
    const rec = {t: Math.round(t), d: Date.now(), sc: C.fmt(seq)};
    if (startState && log.length) Object.assign(rec, analyze(startState, log), {n: log.length, st: C.toFacelets(startState), ms: log.map(e => String.fromCharCode(97 + e.m)).join('')});
    const list = solves(); list.push(rec); if (list.length > 1000) list.splice(0, list.length - 1000); store.set('solves', list);
    const best = Math.min(...list.map(s => s.t));
    if (rec.t === best && list.length > 1) { toast('שיא אישי חדש!'); vibrate(80); SND.win(); confetti(140); $('stage').classList.add('pb'); setTimeout(() => $('stage').classList.remove('pb'), 2600); } else { vibrate(30); SND.stage(); }
    markDay(); checkAch(); dayInc('solves');
    if (rec.mv && rec.st) { const cs = courseState(); if (!cs || cs.all) { buildCourse(rec); toast('בניתי לך קורס אישי לפי הפתרון'); } }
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
      P.innerHTML = `<div class="bar"><div class="scr gl" id="tScr" style="flex:1;margin:0"></div><button class="btn" id="tMet"></button><button class="btn pri" id="tNew">${svg('i-shuf')}ערבוב</button></div>
        <div class="tbox tmr2"><div class="clock gl" id="tClock"><div class="t mono" id="tT">0.00</div><div class="sub" id="tSub"></div></div><div class="scroll" id="tSide"></div></div>`;
      P.querySelector('#tNew').onclick = prepare; metLabel();
      P.querySelector('#tMet').onclick = () => { met = BPMS[(BPMS.indexOf(met) + 1) % BPMS.length]; if (met) store.set('metBpm', met); metLabel(); clearInterval(beatT); if (met) { beatN = 0; beatT = setInterval(beat, 60000 / met); } if (phase === 'ready') draw(); else drawSide(); };
      if (met) beatT = setInterval(beat, 60000 / met);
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
      else if (phase === 'solving') { lastMv = performance.now(); flagged = false; log.push({m, t: lastMv - t0}); if (C.isSolved(live)) stopSolve(); }
      return true;
    },
    onSync(first) { cube.snap(live); if (first) prepare(); },
    refresh() { if (live) cube.snap(live); draw(); },
    onStatus() { prepare(); },
    leave() { cancelAnimationFrame(raf); clearInterval(inspT); clearInterval(beatT); removeEventListener('keydown', key); removeEventListener('keyup', key); try { window.CubeNative && window.CubeNative.keepAwake(false); } catch (e) {} },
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
  const pr = []; let pd = 0;
  states.forEach((st, i) => { if (i > mk.cross && i <= mk.f2l) { const k = C.pairsDone(st); if (k > pd) { for (let j = pd; j < k; j++) pr.push(Math.round(log[i].t)); pd = k; } } });
  const bnd = [0, mk.cross + 1, mk.f2l + 1, mk.oll + 1, n], rc = [], pz = [];
  for (let k = 0; k < 4; k++) {
    const a = bnd[k], b = bnd[k + 1] - 1;
    rc.push(k === 0 || a > b ? 0 : Math.round(log[a].t - log[a - 1].t));
    let p = 0; for (let j = a + 1; j <= b; j++) { const g = log[j].t - log[j - 1].t; if (g > 450) p += g; }
    pz.push(Math.round(p));
  }
  return {mv, sp: sp.map(Math.round), op, mk: [mk.cross, mk.f2l, mk.oll], rc, pz, pr, tm: log.map(e => Math.round(e.t / 10).toString(36)).join(',')};
}
function tpsGraph(r) {
  if (!r.tm) return '';
  const ts = r.tm.split(',').map(x => parseInt(x, 36) * 10), T = ts[ts.length - 1] || 1, B = Math.max(8, Math.min(40, Math.round(T / 400))), bw = T / B, h = new Array(B).fill(0);
  ts.forEach(t => h[Math.min(B - 1, Math.floor(t / bw))]++);
  const tps = h.map(c => c / (bw / 1000)), mx = Math.max(4, ...tps), W = 300, H = 64, cols = ['#2cc3ae', '#5b6cff', '#ffb020', '#f2556f'];
  const stageAt = t => t <= r.sp[0] ? 0 : t <= r.sp[0] + r.sp[1] ? 1 : t <= r.sp[0] + r.sp[1] + r.sp[2] ? 2 : 3;
  const bars = tps.map((v, i) => { const x = i * W / B, bh = v / mx * (H - 12); return `<rect x="${(W - x - W / B + 1).toFixed(1)}" y="${(H - bh).toFixed(1)}" width="${(W / B - 2).toFixed(1)}" height="${bh.toFixed(1)}" rx="2" fill="${cols[stageAt((i + 0.5) * bw)]}" opacity="${v ? 0.9 : 0.15}"/>`; }).join('');
  const avg = ts.length / (T / 1000);
  return `<div class="tpsg"><div class="tpsh"><span>TPS לאורך הפתרון</span><b>ממוצע <bdi class="mono">${avg.toFixed(2)}</bdi> · שיא <bdi class="mono">${Math.max(...tps).toFixed(1)}</bdi></b></div><svg viewBox="0 0 ${W} ${H}" preserveAspectRatio="none"><line x1="0" x2="${W}" y1="${(H - avg / mx * (H - 12)).toFixed(1)}" y2="${(H - avg / mx * (H - 12)).toFixed(1)}" stroke="#7c6dff" stroke-dasharray="4 4" stroke-width="1"/>${bars}</svg></div>`;
}
function analysisHTML(r) {
  const names = ['צלב', 'F2L', 'OLL', 'PLL'];
  const tot = r.sp.reduce((a, b) => a + b, 0) || 1, cols = ['#2cc3ae', '#5b6cff', '#ffb020', '#f2556f'];
  return `<div class="box gl" style="margin-bottom:8px"><div class="hd"><h2>ניתוח הפתרון</h2><span class="tag mono">${fmtT(r.t)}</span></div>
    <div class="split">${r.sp.map((v, i) => `<i style="flex:${Math.max(v, 1)};background:${cols[i]}"><b>${names[i]}</b></i>`).join('')}</div>
    <table class="an t2"><tr><th></th>${names.map(n => `<th>${n}</th>`).join('')}</tr>
    <tr><td>זמן</td>${names.map((n, i) => `<td class="num">${(r.sp[i] / 1000).toFixed(2)}</td>`).join('')}</tr>
    <tr><td>זיהוי</td>${names.map((n, i) => `<td class="num ${r.rc && i ? (r.rc[i] > 900 ? 'meh' : 'good') : ''}">${r.rc && i ? (r.rc[i] / 1000).toFixed(2) : '—'}</td>`).join('')}</tr>
    <tr><td>עצירות</td>${names.map((n, i) => `<td class="num ${r.pz ? (r.pz[i] > 0.2 * r.sp[i] ? 'meh' : 'good') : ''}">${r.pz ? (r.pz[i] / 1000).toFixed(1) : '—'}</td>`).join('')}</tr>
    <tr><td>מהלכים</td>${names.map((n, i) => `<td class="num ${r.op && r.mv[i] <= r.op[i] + 2 ? 'good' : 'meh'}">${r.mv[i]}${r.op ? `<small>/${r.op[i]}</small>` : ''}</td>`).join('')}</tr>
    <tr><td>TPS</td>${names.map((n, i) => { const ex = Math.max(100, r.sp[i] - (r.rc ? r.rc[i] : 0)); return `<td class="num">${r.mv[i] ? (r.mv[i] / ex * 1000).toFixed(1) : '—'}</td>`; }).join('')}</tr>
    </table>${tpsGraph(r)}${r.pr && r.pr.length === 4 ? `<div class="pairs"><span>זוגות F2L</span>${r.pr.map((t, i) => `<i><b class="mono">${((t - (i ? r.pr[i - 1] : r.sp[0])) / 1000).toFixed(2)}</b><small>זוג ${i + 1}</small></i>`).join('')}</div>` : ''}<div class="acts" style="margin-top:8px">${r.st ? `<button class="btn" id="learn">${svg('i-eye')}הפתרון המיטבי</button>` : ''}${r.ms ? `<button class="btn" id="replay">${svg('i-play')}שחזור הפתרון שלך</button>` : ''}</div></div>`;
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
      <div class="box gl"><div class="hd"><h2>למידה</h2><span class="tag">${Object.values(store.get('algs', {})).filter(x => x.known).length} מקרים</span></div>${SET_ORDER.map(k => { const set = SETS[k], st = store.get('algs', {}), kn = set.cases.filter(c => (st[c.id] || {}).known).length; return `<button class="lrow" data-set="${k}"><b>${bd(SET_SHORT[k])}</b><div class="prog"><i style="width:${Math.round(kn / set.cases.length * 100)}%"></i></div><span class="mono">${kn}/${set.cases.length}</span></button>`; }).join('')}<button class="lrow" data-x="1"><b>צלב</b><small>${store.get('cross', []).length} ניסיונות · ${store.get('cross', []).filter(r => r.n <= r.o && !r.h).length} בדרך הכי קצרה</small></button></div>
      </div><div class="scroll"><div class="hist" id="hist"></div></div></div>`;
    P.querySelectorAll('.lrow[data-set]').forEach(b => b.onclick = () => go('trainer', b.dataset.set));
    const lx = P.querySelector('.lrow[data-x]'); if (lx) lx.onclick = () => go('cross');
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
  let setId = (arg && SETS[arg]) ? arg : (arg && arg.set && SETS[arg.set]) ? arg.set : store.get('lastSet', 'oll2'), view = 'list', cur = null, auf = [], track = null, phase = '', t0 = 0, reveal = false, P, player = null, L = null, raf = 0, revQ = null, runN = 0, R = null, rMode = store.get('recMode', 'top');
  const LV = ['מודרך', 'רמזים', 'מהזיכרון'];
  const killPlayer = () => { if (player) { player.destroy(); player = null; } };
  const stats = () => store.get('algs', {});
  const smartOn = () => !!(live && Smart.status === 'on');
  const caseState = (c, a) => C.applyMoves(C.solved(), C.invertMoves(C.parseAlg(c.alg)).concat(a || []));
  const setupMoves = (c, a) => C.simplify(C.invertMoves(C.parseAlg(c.alg)).concat(a || []));
  const nextToLearn = () => SETS[setId].cases.find(c => !(stats()[c.id] || {}).known) || null;
  const pips = lv => `<span class="pips">${[0, 1, 2].map(i => `<i class="${i < (lv || 0) ? 'on' : ''}"></i>`).join('')}</span>`;
  function pickRandom() {
    const cs = SETS[setId].cases, st = stats();
    const w = cs.map(c => { const s = st[c.id]; return s && s.known ? 1 : 3; });
    let r = Math.random() * w.reduce((a, b) => a + b, 0);
    for (let i = 0; i < cs.length; i++) { r -= w[i]; if (r <= 0) return cs[i]; }
    return cs[0];
  }
  function upd(c, f) { const st = stats(); const s = st[c.id] || {n: 0}; f(s); st[c.id] = s; store.set('algs', st); }
  function record(c, ms) { upd(c, s => { s.n++; if (ms) { s.last = ms; s.best = s.best ? Math.min(s.best, ms) : ms; } }); }
  function setKnown(c, k) { upd(c, s => { s.known = k; s.lv = k ? 3 : Math.min(s.lv || 0, 2); }); }
  function header() {
    return `<div class="bar"><div class="seg scrollx" id="tSets">${SET_ORDER.map(k => `<button data-set="${k}" class="${k === setId ? 'act' : ''}">${bd(SET_SHORT[k])}</button>`).join('')}</div><span class="sp"></span>${view !== 'list' ? `<button class="btn" id="toList">${svg('i-grid')}הכול</button>` : ''}</div>`;
  }
  function wire() {
    P.querySelectorAll('[data-set]').forEach(b => b.onclick = () => { setId = b.dataset.set; store.set('lastSet', setId); toList(); });
    const tl = P.querySelector('#toList'); if (tl) tl.onclick = toList;
    const ts = P.querySelector('#tSets .act'); if (ts) { const box = P.querySelector('#tSets'); box.scrollBy({left: ts.getBoundingClientRect().left - box.getBoundingClientRect().left - (box.clientWidth - ts.offsetWidth) / 2}); }
  }
  function toList() { view = 'list'; track = null; phase = ''; L = null; R = null; revQ = null; cancelAnimationFrame(raf); setReadout(null); draw(); }
  function draw() {
    killPlayer();
    if (view === 'list') drawList(); else if (view === 'case') drawCase(); else if (view === 'learn') drawLearn(); else if (view === 'recog') drawRecog(); else drawDrill();
  }
  // ---- list ----
  function drawList() {
    const set = SETS[setId], st = stats(), known = set.cases.filter(c => (st[c.id] || {}).known).length, nx = nextToLearn();
    let groups = [], g = null;
    set.cases.forEach((c, i) => { const k = c.step || ''; if (!g || g.k !== k) { g = {k, items: []}; groups.push(g); } g.items.push([c, i]); });
    P.innerHTML = header() + `<div class="scroll fill">
      <div class="lp gl"><div class="lpt"><b>${bd(set.title)}</b><small>${bd(set.sub)}</small></div><div class="prog"><i style="width:${Math.round(known / set.cases.length * 100)}%"></i></div><span class="mono lpn">${known}/${set.cases.length}</span></div>
      <div class="acts">${nx ? `<button class="btn pri" id="lNext">${svg('i-play')}למד את הבא · ${bd(nx.name)}</button>` : `<span class="okmsg">${svg('i-chk')}למדת את כל הסט</span>`}${dueList().length ? `<button class="btn hot" id="lRev">${svg('i-rep')}חזרה · ${dueList().length}</button>` : ''}${set.kind !== 'f2l' ? `<button class="btn" id="lRec">${svg('i-eye')}זיהוי מהיר</button>` : ''}<button class="btn" id="drill">${svg('i-bolt')}תרגול אקראי</button></div>
      ${groups.map(gr => (gr.k && groups.length > 1 ? `<div class="gh">${bd(gr.k)}</div>` : '') + `<div class="tiles">${gr.items.map(([c, i]) => { const s = st[c.id] || {}; return `<button class="tile ${s.known ? 'known' : ''}" data-i="${i}">${caseDiagram(caseState(c), set.kind)}<b>${bd(c.name)}</b>${pips(s.lv)}</button>`; }).join('')}</div>`).join('')}
    </div>`;
    P.querySelectorAll('.tile').forEach(b => b.onclick = () => { cur = set.cases[+b.dataset.i]; auf = []; view = 'case'; draw(); });
    const ln = P.querySelector('#lNext'); if (ln) ln.onclick = () => learnStart(nx);
    P.querySelector('#drill').onclick = () => { revQ = null; view = 'drill'; nextCase(); };
    const lr = P.querySelector('#lRev'); if (lr) lr.onclick = startReview;
    const lc = P.querySelector('#lRec'); if (lc) lc.onclick = recogStart;
    wire(); viewLiveOrSolved();
  }
  // ---- case ----
  function drawCase() {
    const c = cur, s = stats()[c.id] || {}, set = SETS[setId];
    P.innerHTML = header() + `<div class="scroll fill"><div class="case">
      <div class="dg gl">${caseDiagram(caseState(c), set.kind)}</div>
      <div class="cinfo"><div class="chd"><h2>${bd(c.name)}</h2>${c.en ? `<span class="tag">${bd(c.en)}</span>` : ''}${pips(s.lv)}</div>
        <div class="alg"><small>${c.step ? bd(c.step) + ' · ' : ''}${C.parseAlg(c.alg).length} מהלכים${s.best ? ' · שיא ' + fmtT(s.best) : ''}</small>${algHTML(c.alg)}</div>
        <div class="acts"><button class="btn pri" id="cLearn">${svg('i-play')}למד חי מקובייה פתורה</button><button class="btn" id="cPr">${svg('i-bolt')}תרגל</button><button class="btn ${s.known ? 'ok' : ''}" id="cKn">${svg('i-chk')}${s.known ? 'יודע' : 'אני יודע'}</button></div>
      </div></div><div id="player"></div></div>`;
    wire();
    P.querySelector('#cLearn').onclick = () => learnStart(c);
    P.querySelector('#cPr').onclick = () => { view = 'drill'; nextCase(c); };
    P.querySelector('#cKn').onclick = () => { setKnown(c, !s.known); checkAch(); draw(); };
    player = algPlayer(P.querySelector('#player'), {start: caseState(c), moves: C.parseAlg(c.alg)});
  }
  // ---- live learning: solved -> case (setup) -> solved (algorithm), 3 levels ----
  function learnStart(c, lv) {
    cur = c; view = 'learn';
    const s = stats()[c.id] || {};
    L = {c, lv: lv != null ? lv : Math.min(2, s.lv || 0), alg: C.parseAlg(c.alg), phase: '', track: null, hints: 0, bad: 0, t0: 0, peek: false, res: null};
    L.setup = C.simplify(C.invertMoves(L.alg));
    learnBegin();
  }
  function learnBegin() {
    Object.assign(L, {hints: 0, bad: 0, t0: 0, peek: false, track: null}); cancelAnimationFrame(raf);
    if (!smartOn()) { L.phase = 'virtual'; cube.snap(C.solved()); }
    else { cube.snap(live); if (!C.solvedUpToAUF(live)) L.phase = 'need'; else { L.phase = 'setup'; L.track = makeTracker(live, L.setup); } }
    drawLearn();
  }
  function chipsSeq(ms, active, finished, hidden) {
    const t = L.track;
    return ms.map((m, i) => {
      const st = finished ? 'past' : !active ? '' : (i < t.i || (t.sw === i - 1 && t.sw >= 0)) ? 'past' : i === t.i ? (t.half === i ? 'cur half' : 'cur') : '';
      const show = !hidden || st === 'past' || (L.peek && active && i === t.i);
      return show ? `<span class="mvc sm f-${C.FACES[(m / 3) | 0]} ${st}">${C.moveName(m)}</span>` : `<span class="mvc sm hid ${st}">?</span>`;
    }).join('');
  }
  function phasesHTML() {
    const inSetup = L.phase === 'setup', inAlg = L.phase === 'alg', t = L.track;
    return `<div class="phs ${inSetup ? 'act' : 'done'}"><div class="ph"><span class="n">${inSetup ? '1' : svg('i-chk')}</span><b>מפתור למקרה</b><small>${inSetup ? t.i + '/' + L.setup.length : 'בוצע'}</small></div><div class="mvs sm">${chipsSeq(L.setup, inSetup, !inSetup, false)}</div></div>
      <div class="phs ${inAlg ? 'act' : L.phase === 'win' ? 'done' : ''}"><div class="ph"><span class="n">${L.phase === 'win' ? svg('i-chk') : '2'}</span><b>האלגוריתם – בחזרה לפתור</b><small>${inAlg ? t.i + '/' + L.alg.length : L.phase === 'win' ? 'נפתר' : 'אחר כך'}</small>${L.lv === 2 && (inAlg || L.phase === 'win') ? `<span class="mono tmr" id="lT">${L.res ? fmtT(L.res.ms) : '0.00'}</span>` : ''}</div><div class="mvs sm">${chipsSeq(L.alg, inAlg, L.phase === 'win', L.lv === 2)}</div></div>`;
  }
  function drawLearn() {
    killPlayer();
    const c = L.c, set = SETS[setId], s = stats()[c.id] || {};
    const lvls = LV.map((t, i) => `<span class="lvp ${L.phase !== 'virtual' && i === L.lv ? 'act' : ''} ${i < (s.lv || 0) ? 'done' : ''}"><i>${i < (s.lv || 0) ? svg('i-chk') : i + 1}</i>${t}</span>`).join('');
    let body = '';
    if (L.phase === 'virtual') body = `<div class="callout"><b>אין קובייה חכמה מחוברת</b><span>עקוב עם הקובייה שלך אחרי ההדגמה: קודם מקובייה פתורה אל המקרה, ואז האלגוריתם שמחזיר אותה לפתורה. אפשר לעצור, להאט ולחזור אחורה.</span></div><div id="player"></div>`;
    else if (L.phase === 'need') body = `<div class="callout warn"><b>מתחילים מקובייה פתורה</b><span>פתור את הקובייה. אם היא כבר פתורה והמסך לא מראה את זה – לחץ "הקובייה פתורה".</span><div class="acts"><button class="btn pri" id="lSync">${svg('i-sync')}הקובייה פתורה</button><button class="btn" id="lGuide">${svg('i-cube')}פתור איתי</button></div></div>`;
    else if (L.phase === 'done') body = `<div class="callout ok"><b>למדת את ${bd(c.name)}!</b><span>סבב מהזיכרון בלי טעויות${L.res && L.res.ms ? ' · ' + fmtT(L.res.ms) : ''}. המקרה סומן כ"יודע".</span><div class="acts">${nextToLearn() ? `<button class="btn pri" id="lNx">${svg('i-skip')}המקרה הבא · ${bd(nextToLearn().name)}</button>` : ''}<button class="btn" id="lAg">${svg('i-rep')}עוד סבב מהזיכרון</button></div></div>`;
    else body = `<div id="lPh">${phasesHTML()}</div><div class="acts" id="lActs"></div>`;
    P.innerHTML = header() + `<div class="scroll fill"><div class="lhd"><div class="dg sm gl">${caseDiagram(caseState(c), set.kind)}</div><div class="lht"><h2>${bd(c.name)}</h2><div class="lvs">${lvls}</div></div></div>${body}</div>`;
    wire();
    const q = id => P.querySelector(id);
    if (q('#lSync')) q('#lSync').onclick = () => { Smart.markSolved(); live = C.solved(); learnBegin(); };
    if (q('#lGuide')) q('#lGuide').onclick = () => go('guided');
    if (q('#lNx')) q('#lNx').onclick = () => learnStart(nextToLearn());
    if (q('#lAg')) q('#lAg').onclick = () => { L.lv = 2; learnBegin(); };
    if (L.phase === 'virtual') player = algPlayer(q('#player'), {start: C.solved(), moves: L.setup.concat(L.alg), labels: {0: 'מפתור למקרה', [L.setup.length]: 'האלגוריתם'}});
    learnActs(); learnReadout();
  }
  function learnActs() {
    const a = P.querySelector('#lActs'); if (!a) return;
    a.innerHTML = (L.phase === 'alg' && L.lv > 0 ? `<button class="btn" id="lHint">${svg('i-eye')}רמז</button>` : '') + `<button class="btn" id="lRe">${svg('i-rep')}מההתחלה</button>` + (L.lv > 0 ? `<button class="btn" id="lEasy">חזור למודרך</button>` : '');
    const h = a.querySelector('#lHint'); if (h) h.onclick = () => { if (!L.peek) { L.peek = true; L.hints++; } learnUpd(); };
    a.querySelector('#lRe').onclick = () => { if (live && smartOn() && !C.solvedUpToAUF(live) && L.track && L.phase !== 'need') { const back = C.simplify(C.invertMoves(L.phase === 'alg' ? L.setup.concat(L.alg.slice(0, L.track.i)) : L.setup.slice(0, L.track.i))); toast('קודם החזר לפתור: ' + C.fmt(back), 3500); } learnBegin(); };
    const e = a.querySelector('#lEasy'); if (e) e.onclick = () => { L.lv = 0; learnBegin(); };
  }
  function learnUpd() { const ph = P.querySelector('#lPh'); if (ph) ph.innerHTML = phasesHTML(); learnActs(); learnReadout(); }
  function learnReadout() {
    if (!L || view !== 'learn') return;
    const t = L.track;
    if ((L.phase === 'setup' || L.phase === 'alg') && t) {
      if (t.off.length) { const f = t.fix()[0]; setReadout(C.moveName(f), 'טעות – חזור אחורה · ' + moveText(f), false, f, RED); return; }
      const m = t.next(); if (m == null) { setReadout(null); return; }
      if (L.phase === 'setup' || L.lv === 0 || L.peek) setReadout(C.moveName(m), (L.phase === 'setup' ? 'מפתור למקרה · ' : 'האלגוריתם · ') + moveText(m), false, m);
      else setReadout(L.lv === 1 ? 'לפי הרשימה' : 'מהזיכרון', L.lv === 1 ? 'עשה את המהלך הבא מהרשימה. תקוע? לחץ רמז' : 'בלי עזרה. תקוע? לחץ רמז', true);
    } else if (L.phase === 'need') setReadout('קובייה פתורה', 'מתחילים מקובייה פתורה', true);
    else if (L.phase === 'win') setReadout('נכון!', L.lv < 2 ? 'עוד סבב, הפעם עם פחות עזרה' : 'עוד סבב', true);
    else if (L.phase === 'done') setReadout('למדת!', 'המקרה סומן כ"יודע"', true);
    else setReadout(null);
  }
  function learnTick() { const e = P.querySelector('#lT'); if (L && L.phase === 'alg' && L.t0) { if (e) e.textContent = fmtT(performance.now() - L.t0); raf = requestAnimationFrame(learnTick); } }
  function learnWin() {
    cancelAnimationFrame(raf);
    const ms = L.t0 ? Math.round(performance.now() - L.t0) : 0, clean = !L.hints && !L.bad, passed = L.lv < 2 || clean;
    record(L.c, L.lv === 2 ? ms : 0);
    if (passed) upd(L.c, s => { s.lv = Math.max(s.lv || 0, L.lv + 1); });
    L.res = {ms}; L.phase = 'win'; vibrate(30); SND.stage(); markDay();
    if (L.lv === 2 && clean) { setKnown(L.c, true); srsGrade(L.c.id, true); dayInc('learn'); confetti(70); checkAch(); }
    learnUpd();
    const lv = L.lv, ses = L;
    setTimeout(() => {
      if (L !== ses || view !== 'learn') return;
      if (lv === 2 && clean) { L.phase = 'done'; drawLearn(); }
      else { if (passed && L.lv < 2) L.lv++; learnBegin(); }
    }, 1500);
  }
  function learnMove(m) {
    let col = null;
    if ((L.phase === 'setup' || L.phase === 'alg') && L.track) {
      const before = L.track.i; L.track.step(m, live); col = feedbackColor(L.track.status);
      if (L.track.status === 'bad' && L.phase === 'alg') L.bad++;
      if (L.track.i > before) L.peek = false;
    }
    cube.move(m, true, col);
    if (L.phase === 'need') { if (C.solvedUpToAUF(live)) learnBegin(); return; }
    if (L.phase === 'setup' && L.track.done) { L.phase = 'alg'; L.track = makeTracker(live, L.alg); vibrate(25); learnUpd(); return; }
    if (L.phase === 'alg') {
      if (!L.t0) { L.t0 = performance.now(); if (L.lv === 2) raf = requestAnimationFrame(learnTick); }
      if (C.solvedUpToAUF(live)) { learnWin(); return; }
    }
    if (L.phase === 'win' || L.phase === 'done') return;
    learnUpd();
  }
  // ---- random drill (from solved: guided setup, then timed algorithm) ----
  function drawDrill() {
    const c = cur, s = stats()[c.id] || {}, set = SETS[setId];
    const smart = smartOn();
    P.innerHTML = header() + `<div class="scroll fill"><div class="case"><div class="dg gl">${caseDiagram(caseState(c, auf), set.kind)}</div><div class="cinfo">
      <div class="chd">${revQ ? `<span class="tag hot">חזרה · נשארו ${revQ.length}</span>` : ''}<h2>${reveal ? bd(c.name) : 'איזה מקרה זה?'}</h2><span class="tag">${s.best ? 'שיא ' + fmtT(s.best) : (s.n ? s.n + ' ניסיונות' : 'חדש')}</span></div>
      ${reveal ? `<div class="alg"><small>אלגוריתם</small>${algHTML(c.alg)}</div>` : `<p class="note">זהה את המקרה לפי התמונה ובצע את האלגוריתם.</p>`}
      <div class="acts" id="cActs"></div></div></div><div id="player"></div></div>`;
    wire();
    const acts = P.querySelector('#cActs');
    if (smart) {
      if (phase === 'need') acts.innerHTML = `<span class="warnmsg">קודם פתור את הקובייה</span><button class="btn" id="cSync">${svg('i-sync')}היא פתורה</button>`;
      else if (phase === 'setup') acts.innerHTML = `<span class="note">הכן את המקרה – עקוב אחרי החצים</span>`;
      else if (phase === 'go') acts.innerHTML = `<span class="gomsg">בצע את האלגוריתם! הזמן מתחיל בסיבוב הראשון</span>` + (revQ ? `<button class="btn" id="cForgot">שכחתי</button>` : '');
      else if (phase === 'run') acts.innerHTML = `<span class="mono big" id="aT">0.00</span>`;
      else if (phase === 'done') acts.innerHTML = `<span class="mono big">${fmtT(s.last)}</span><button class="btn pri" id="cNext">${svg('i-skip')}הבא</button>`;
      acts.innerHTML += `<button class="btn" id="cRev">${svg('i-eye')}${reveal ? 'הסתר' : 'הראה פתרון'}</button>`;
      const cs = acts.querySelector('#cSync'); if (cs) cs.onclick = () => { Smart.markSolved(); live = C.solved(); nextCase(cur); };
      const fg = acts.querySelector('#cForgot'); if (fg) fg.onclick = () => { srsGrade(c.id, false); dayInc('rev'); revQ.push({set: setId, c}); reveal = true; phase = 'learnit'; draw(); toast('נחזור עליו בסוף החזרה'); setTimeout(() => { if (view === 'drill') learnStart(c, 0); }, 900); };
      if (reveal) P.querySelector('#player').innerHTML = `<div class="mvs">${C.parseAlg(c.alg).map(m => chip(m)).join('')}</div>`;
    } else {
      acts.innerHTML = reveal
        ? `<button class="btn ok" id="cYes">${svg('i-chk')}ידעתי</button><button class="btn" id="cNo">עוד לא</button><button class="btn" id="cAgain">${svg('i-play')}הראה שוב</button>`
        : `<button class="btn pri" id="cRev">${svg('i-eye')}הראה פתרון</button>`;
      const y = acts.querySelector('#cYes'); if (y) y.onclick = () => { record(c); if (revQ) { srsGrade(c.id, true); dayInc('rev'); } else setKnown(c, true); markDay(); checkAch(); nextCase(); };
      const n = acts.querySelector('#cNo'); if (n) n.onclick = () => { record(c); if (revQ) { srsGrade(c.id, false); dayInc('rev'); revQ.push({set: setId, c}); } else setKnown(c, false); nextCase(); };
      const ag = acts.querySelector('#cAgain'); if (ag) ag.onclick = () => { killPlayer(); player = algPlayer(P.querySelector('#player'), {start: caseState(c, auf), moves: C.parseAlg(c.alg), autoplay: true}); };
      if (reveal) player = algPlayer(P.querySelector('#player'), {start: caseState(c, auf), moves: C.parseAlg(c.alg), autoplay: true});
    }
    const rv = acts.querySelector('#cRev'); if (rv) rv.onclick = () => { reveal = !reveal; draw(); };
    const nx = acts.querySelector('#cNext'); if (nx) nx.onclick = () => nextCase();
  }
  function startReview() { revQ = dueList(); if (!revQ.length) { revQ = null; toast('אין מקרים לחזרה היום'); return; } view = 'drill'; nextCase(); }
  function nextCase(force) {
    if (revQ && !force) { if (!revQ.length) { revQ = null; toast('סיימת את החזרה להיום!'); confetti(60); SND.win(); toList(); return; } const it = revQ.shift(); setId = it.set; force = it.c; }
    cur = force || pickRandom(); auf = set2look() ? [] : [[], [0], [1], [2]][(Math.random() * 4) | 0]; reveal = false;
    if (smartOn()) {
      if (!C.solvedUpToAUF(live)) { phase = 'need'; track = null; setReadout(null); cube.snap(live); }
      else { phase = 'setup'; track = makeTracker(live, setupMoves(cur, auf)); cube.snap(live); showTrack(); }
    } else { phase = 'manual'; track = null; setReadout(null); cube.snap(caseState(cur, auf)); }
    draw(); if (phase === 'setup') showTrack();
  }
  const set2look = () => SETS[setId].kind === 'f2l';
  function showTrack() {
    if (!track) return;
    const nm = track.next();
    setReadout(nm != null ? C.moveName(nm) : '', (track.off.length ? 'חזור אחורה · ' : 'הכנה ' + (track.i + 1) + '/' + track.moves.length + ' · ') + (nm != null ? moveText(nm) : ''), false, nm, track.off.length ? RED : null);
  }
  function tick() { const e = P.querySelector('#aT'); if (phase !== 'run') return; if (e) e.textContent = fmtT(performance.now() - t0); raf = requestAnimationFrame(tick); }
  // ---- recognition drill: name the case as fast as possible ----
  function recogStart() { if (SETS[setId].kind === 'f2l') setId = 'pll'; view = 'recog'; R = {n: 0, ok: 0, sum: 0, last: 0}; recogNext(); }
  function recogNext() {
    const cs = SETS[setId].cases, st = stats();
    const w = cs.map(c => { const x = st[c.id] || {}; return 1 + (x.rt ? Math.min(4, x.rt / 1000) : 2) + Math.min(3, x.rmiss || 0); });
    let r = Math.random() * w.reduce((a, b) => a + b, 0), q = cs[0];
    for (let i = 0; i < cs.length; i++) { r -= w[i]; if (r <= 0) { q = cs[i]; break; } }
    if (R.q === q && cs.length > 1) q = cs[(cs.indexOf(q) + 1) % cs.length];
    const same = cs.filter(c => c !== q && c.step === q.step), rest = cs.filter(c => c !== q && c.step !== q.step);
    const pick = a => a.sort(() => Math.random() - 0.5);
    R.opts = pick([q].concat(pick(same).concat(pick(rest)).slice(0, 3))); R.q = q; R.ans = null;
    R.auf = [[], [0], [1], [2]][(Math.random() * 4) | 0];
    cube.snap(caseState(q, R.auf)); drawRecog(); R.t0 = performance.now();
  }
  function drawRecog() {
    const kind = SETS[setId].kind;
    P.innerHTML = header() + `<div class="scroll fill"><div class="bar sub"><div class="seg"><button data-rm="top" class="${rMode === 'top' ? 'act' : ''}">תמונה מלמעלה</button><button data-rm="3d" class="${rMode === '3d' ? 'act' : ''}">מהקובייה (דו-צדדי)</button></div></div>
      <div class="rq">${rMode === 'top' ? `<div class="dg big gl">${caseDiagram(caseState(R.q, R.auf), kind)}</div>` : `<div class="dg big gl hint3d">${svg('i-cube')}<span>זהה לפי שני הצדדים של הקובייה</span></div>`}
      <div class="ropts">${R.opts.map((c, i) => `<button class="ro ${R.ans ? (c === R.q ? 'ok' : c === R.ans ? 'bad' : 'dim') : ''}" data-i="${i}">${bd(c.name)}</button>`).join('')}</div></div>
      <div class="mini3"><div><span class="k">נכונות</span><b class="mono">${R.ok}/${R.n}</b></div><div><span class="k">ממוצע</span><b class="mono">${R.ok ? (R.sum / R.ok / 1000).toFixed(2) : '—'}</b></div><div><span class="k">אחרון</span><b class="mono">${R.last ? (R.last / 1000).toFixed(2) : '—'}</b></div></div></div>`;
    wire();
    P.querySelectorAll('[data-rm]').forEach(b => b.onclick = () => { rMode = b.dataset.rm; store.set('recMode', rMode); drawRecog(); });
    P.querySelectorAll('.ro').forEach(b => b.onclick = () => recogAnswer(R.opts[+b.dataset.i]));
    setReadout(null);
  }
  function recogAnswer(c) {
    if (R.ans) return; const ms = performance.now() - R.t0, ok = c === R.q; R.ans = c; R.n++;
    upd(R.q, x => { if (ok) x.rt = x.rt ? Math.round(x.rt * 0.6 + ms * 0.4) : Math.round(ms); else x.rmiss = (x.rmiss || 0) + 1; });
    if (ok) { R.ok++; R.sum += ms; R.last = ms; SND.good(); } else { SND.bad(); vibrate(50); }
    dayInc('recog'); drawRecog();
    setTimeout(() => { if (view === 'recog' && R) recogNext(); }, ok ? 600 : 1700);
  }
  return {
    enter(p) { P = p; if (arg && arg.review) { startReview(); if (view !== 'drill') draw(); return; } if (arg && arg.recog) { recogStart(); return; } if (arg && typeof arg === 'object' && arg.learn) { setId = arg.set; const c = SETS[setId].cases.find(x => x.id === arg.learn); if (c) { learnStart(c); return; } } draw(); },
    onMove(m, prev) {
      if (cube.idle() && !C.sameState(cube.state, prev)) cube.snap(prev);
      if (view === 'learn' && L) { learnMove(m); return true; }
      if (view === 'recog') return true;
      let col = null;
      if (view === 'drill' && phase === 'setup' && track) { track.step(m, live); col = feedbackColor(track.status); }
      cube.move(m, true, col);
      if (view !== 'drill') return true;
      if (phase === 'need' && C.solvedUpToAUF(live)) { nextCase(cur); return true; }
      if (phase === 'setup' && track) { showTrack(); if (track.done) { phase = 'go'; track = null; setReadout('GO', 'בצע את האלגוריתם', true); vibrate(40); draw(); } return true; }
      if (phase === 'go') { phase = 'run'; runN = 0; t0 = performance.now(); setReadout(null); draw(); raf = requestAnimationFrame(tick); }
      if (phase === 'run') runN++;
      if (phase === 'run' && C.solvedUpToAUF(live)) { cancelAnimationFrame(raf); const ms = Math.round(performance.now() - t0), pb = (stats()[cur.id] || {}).best; record(cur, ms); if (revQ) { const ok = ms < Math.max(9000, (pb || 0) * 2.5) && runN <= C.parseAlg(cur.alg).length + 6; srsGrade(cur.id, ok); dayInc('rev'); if (!ok) { revQ.push({set: setId, c: cur}); toast('לקח יותר מדי – נחזור עליו שוב'); } } phase = 'done'; vibrate(30); SND.stage(); confetti(40); markDay(); draw(); setTimeout(() => { if (screen && screen.name === 'trainer' && view === 'drill' && phase === 'done') nextCase(); }, 1400); }
      return true;
    },
    onSync() { if (view === 'learn' && L) { if (L.phase === 'need' || L.phase === 'virtual') learnBegin(); else cube.snap(live); return; } cube.snap(live); if (view === 'drill') nextCase(cur); },
    refresh() { if (live) cube.snap(live); else if (cur) cube.snap(caseState(cur, auf)); if (track) showTrack(); learnReadout(); },
    onStatus() { if (view === 'drill') nextCase(cur); if (view === 'learn' && L) learnBegin(); },
    back() { if (view !== 'list') { toList(); return true; } return false; },
    leave() { cancelAnimationFrame(raf); killPlayer(); },
  };
};

// ----- Cross trainer: try alone with live distance feedback, or follow the optimal cross -----
Screens.cross = () => {
  let P, phase = 'idle', track = null, S0 = null, opt = [], user = [], dist = 0, hints = 0, peek = -1, t0 = 0, res = null, player = null, scrTxt = '';
  let mode = store.get('crossMode', 'try');
  const HLX = new Set(['e4', 'e5', 'e6', 'e7', 'center']);
  const smartOn = () => !!(live && Smart.status === 'on');
  const hist = () => store.get('cross', []);
  const killPlayer = () => { if (player) { player.destroy(); player = null; } };
  const chipsOf = (t) => t.moves.map((m, i) => `<span class="mvc sm f-${C.FACES[(m / 3) | 0]} ${i < t.i ? 'past' : i === t.i ? 'cur' : ''}">${C.moveName(m)}</span>`).join('');
  async function newScramble() {
    killPlayer(); res = null; user = []; hints = 0; peek = -1; phase = 'idle'; upd();
    const scr = await genScramble(); scrTxt = C.fmt(scr);
    if (smartOn()) { phase = 'scr'; track = makeTracker(live, scr); cube.snap(live); }
    else { S0 = C.applyMoves(C.solved(), scr); opt = C.solveCross(S0); phase = 'virtual'; cube.snap(S0); }
    draw();
  }
  function begin() {
    S0 = live; opt = C.solveCross(S0); user = []; hints = 0; peek = -1; dist = opt.length; t0 = 0; res = null;
    if (mode === 'show' || !opt.length) { phase = 'show'; track = makeTracker(live, opt); } else { phase = 'try'; track = null; }
    upd(); readout();
  }
  function readout() {
    if ((phase === 'scr' || phase === 'show' || phase === 'back') && track) {
      const t = track, nm = t.next(); if (nm == null) { setReadout(null); return; }
      const lbl = t.off.length ? 'טעות – חזור אחורה · ' : phase === 'scr' ? 'ערבוב ' + (t.i + 1) + '/' + t.moves.length + ' · ' : phase === 'back' ? 'חוזרים לערבוב · ' : 'צלב ' + (t.i + 1) + '/' + t.moves.length + ' · ';
      setReadout(C.moveName(nm), lbl + moveText(nm), false, nm, t.off.length ? RED : null);
    } else if (phase === 'try') {
      if (peek >= 0) setReadout(C.moveName(peek), 'רמז · ' + moveText(peek), false, peek);
      else setReadout(String(dist), 'מהלכים שנשארו לצלב (בדרך הכי קצרה)', false);
    } else if (phase === 'res' && res) setReadout(res.great ? 'מושלם!' : 'הצלב מוכן', res.wasTry ? res.n + ' מהלכים · הכי קצר: ' + res.o : 'עכשיו נסה לבד', true);
    else setReadout(null);
  }
  function finish() {
    const wasTry = phase === 'try', n = C.simplify(user).length, ms = t0 ? Math.round(performance.now() - t0) : 0;
    if (wasTry) { const h = hist(); h.push({n, o: opt.length, h: hints, t: ms, d: Date.now()}); store.set('cross', h.slice(-300)); markDay(); dayInc('cross'); }
    res = {wasTry, n, o: opt.length, ms, great: wasTry && n <= opt.length && !hints};
    phase = 'res'; SND.stage(); vibrate(30); if (res.great) confetti(60);
    draw();
  }
  function draw() {
    killPlayer();
    const h = hist(), last = h.slice(-20), ex = last.length ? last.reduce((a, r) => a + Math.max(0, r.n - r.o), 0) / last.length : null, perfect = h.filter(r => r.n <= r.o && !r.h).length;
    P.innerHTML = `<div class="bar"><div class="seg"><button data-m="try" class="${mode === 'try' ? 'act' : ''}">נסה לבד</button><button data-m="show" class="${mode === 'show' ? 'act' : ''}">הראה לי</button></div><span class="sp"></span><button class="btn" id="xNew">${svg('i-shuf')}ערבוב חדש</button></div>
      <div class="scroll fill"><div class="box gl" id="xBox"></div>
      <div class="mini3"><div><span class="k">ניסיונות</span><b class="mono">${h.length}</b></div><div><span class="k">מושלמים</span><b class="mono">${perfect}</b></div><div><span class="k">מעל הקצר (ממוצע)</span><b class="mono">${ex == null ? '—' : '+' + ex.toFixed(1)}</b></div></div></div>`;
    P.querySelectorAll('[data-m]').forEach(b => b.onclick = () => { mode = b.dataset.m; store.set('crossMode', mode); P.querySelectorAll('[data-m]').forEach(x => x.classList.toggle('act', x === b));
      if (phase === 'try' && mode === 'show') showOpt(); else if (phase === 'show' && mode === 'try' && !track.i) { phase = 'try'; track = null; upd(); readout(); } });
    P.querySelector('#xNew').onclick = newScramble;
    upd();
  }
  function showOpt() { if (user.length) { phase = 'back'; track = makeTracker(live, C.simplify(C.invertMoves(user))); } else { phase = 'show'; track = makeTracker(live, opt); } user = []; upd(); readout(); }
  function upd() {
    const box = P && P.querySelector('#xBox'); if (!box) return;
    let x = '';
    if (phase === 'idle') x = `<span class="busy">מכין ערבוב</span>`;
    else if (phase === 'scr') x = `<div class="hd"><h2>ערבב את הקובייה</h2><span class="tag">${track.i}/${track.moves.length}</span></div><p>צהוב למעלה, ירוק מקדימה. עקוב אחרי החצים; אם טעית יופיע איך לתקן.</p><div class="mvs sm">${chipsOf(track)}</div>`;
    else if (phase === 'try') x = `<div class="hd"><h2>בנה את הצלב הלבן</h2><span class="tag">הכי קצר: ${opt.length}</span></div><p>הצלב נבנה למטה, בפאה הלבנה. אחרי כל סיבוב המספר מתחת לקובייה מראה כמה נשאר: ירוק = התקרבת, אדום = התרחקת.</p>
      <div class="kv"><div><span>עשית</span><b class="mono">${C.simplify(user).length}</b></div><div><span>נשארו</span><b class="mono">${dist}</b></div><div><span>רמזים</span><b class="mono">${hints}</b></div></div>
      <div class="acts"><button class="btn" id="xHint">${svg('i-eye')}רמז</button><button class="btn" id="xShow">${svg('i-play')}הראה לי את הקצר</button></div>`;
    else if (phase === 'back') x = `<div class="hd"><h2>חוזרים לערבוב</h2><span class="tag">${track.i}/${track.moves.length}</span></div><p>קודם מחזירים את המהלכים שעשית, ואז רואים את הצלב הכי קצר.</p><div class="mvs sm">${chipsOf(track)}</div>`;
    else if (phase === 'show') x = `<div class="hd"><h2>הצלב הכי קצר</h2><span class="tag">${opt.length} מהלכים</span></div><p>עקוב אחרי החצים. שים לב איך כל מהלך מקרב קצה לבן למקום שלו.</p><div class="mvs sm">${chipsOf(track)}</div>`;
    else if (phase === 'res' && res) x = `<div class="hd"><h2>${res.great ? 'מושלם – הדרך הכי קצרה!' : res.wasTry ? 'הצלב מוכן' : 'זה הצלב הכי קצר'}</h2>${res.ms ? `<span class="tag mono">${fmtT(res.ms)}</span>` : ''}</div>
      ${res.wasTry ? `<div class="kv"><div><span>אתה</span><b class="mono">${res.n}</b></div><div><span>הכי קצר</span><b class="mono">${res.o}</b></div><div><span>הפרש</span><b class="mono">${res.n - res.o > 0 ? '+' + (res.n - res.o) : '0'}</b></div></div>` : `<p>עכשיו ערבוב חדש – והפעם נסה לבד.</p>`}
      <div class="acts"><button class="btn pri" id="xNext">${svg('i-shuf')}ערבוב חדש</button>${res.wasTry && res.n > res.o ? `<button class="btn" id="xBack">${svg('i-eye')}איך עושים ב-${res.o}?</button>` : ''}</div>`;
    else if (phase === 'virtual') x = `<div class="hd"><h2>תרגול צלב</h2><span class="tag">הכי קצר: ${opt.length}</span></div><p>ערבב את הקובייה שלך לפי הרצף, נסה לבנות את הצלב הלבן למטה, ואז השווה להדגמה.</p><div class="alg"><small>ערבוב</small>${esc(scrTxt)}</div><div id="xPl"></div>`;
    box.innerHTML = x;
    const q = id => box.querySelector(id);
    if (q('#xHint')) q('#xHint').onclick = () => { const s = C.solveCross(live); if (s.length) { peek = s[0]; hints++; upd(); readout(); } };
    if (q('#xShow')) q('#xShow').onclick = showOpt;
    if (q('#xNext')) q('#xNext').onclick = newScramble;
    if (q('#xBack')) q('#xBack').onclick = () => { phase = 'back'; track = makeTracker(live, C.simplify(C.invertMoves(user))); user = []; res = null; upd(); readout(); };
    if (phase === 'virtual' && q('#xPl')) player = algPlayer(q('#xPl'), {start: S0, moves: opt});
    readout();
  }
  return {
    enter(p) { P = p; cube.setView('bottom'); if (settings.hl) cube.setHighlight(HLX); draw(); newScramble(); },
    onMove(m, prev) {
      if (cube.idle() && !C.sameState(cube.state, prev)) cube.snap(prev);
      let col = null;
      if ((phase === 'scr' || phase === 'show' || phase === 'back') && track) col = feedbackColor(track.step(m, live).status);
      else if (phase === 'try') {
        if (!t0) t0 = performance.now();
        user.push(m); const nd = C.solveCross(live).length;
        col = nd < dist ? GREEN : nd > dist ? RED : null; if (nd < dist) SND.good(); else if (nd > dist) { SND.bad(); vibrate(40); }
        dist = nd; peek = -1;
      }
      cube.move(m, true, col);
      if (phase === 'scr' && track.done) { begin(); return true; }
      if (phase === 'back' && track.done) { phase = 'show'; track = makeTracker(live, opt); upd(); return true; }
      if ((phase === 'try' || phase === 'show') && C.crossDone(live)) { finish(); return true; }
      upd(); return true;
    },
    onSync() { cube.snap(live); },
    onStatus() { newScramble(); },
    refresh() { readout(); },
    leave() { killPlayer(); cube.setView('default'); },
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
    P.innerHTML = `<div class="two"><div class="list scroll">${LESSONS.map((l, i) => `<button class="li ${l.id === cur.id ? 'act' : ''} ${done.includes(l.id) ? 'done' : ''}" data-id="${l.id}"><span class="n">${done.includes(l.id) ? svg('i-chk') : i + 1}</span><span><b>${bd(l.title)}</b><small>${l.mins} דקות</small></span></button>`).join('')}</div>
      <article class="lesson gl scroll"><h1>${bd(cur.title)}</h1>${cur.blocks.map((b, i) => {
        if (b.t === 'p') return `<p>${bd(b.x)}</p>`;
        if (b.t === 'tip') return `<div class="tip">${bd(b.x)}</div>`;
        if (b.t === 'moves') return `<div class="acts mono">${b.list.map(m => `<button class="mvc f-${esc(m.charAt(0))}" data-mv="${esc(m)}">${esc(m)}</button>`).join('')}</div>`;
        if (b.t === 'demo') return `<div class="acts"><button class="btn" data-demo="${i}">${svg('i-play')}${bd(b.label)}</button></div>`;
        if (b.t === 'hl') return `<button class="btn" data-hl="${b.set}" style="margin:2px 0 2px 6px">${svg('i-eye')}${bd(b.label)}</button>`;
        if (b.t === 'go') return `<div class="acts"><button class="btn pri" data-to="${b.to}">${svg('i-bolt')}${bd(b.label)}</button></div>`;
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
window.__app = {go, cube, C, Smart, makeTracker, get live() { return live; }, set live(v) { live = v; }};
