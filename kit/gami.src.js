/* Gami Kit — ready, tested building blocks the model assembles like a puzzle.
   Games: Gami.game({...}) gives canvas, loop, menu, HUD, game over, input, touch controls, sound, particles.
   Apps:  CSS components (topbar, tabs, cards, buttons, bars, stage/pad/figure...) + Gami.toast/store/sound/confetti. */
(function () {
  'use strict';
  if (window.Gami && window.Gami.v) return;
  var W = window, D = document;
  var Gami = W.Gami = { v: 1 };
  var KIT_LINE = 0;
  try { throw new Error('x'); } catch (e) { var m0 = /:(\d+):\d+\)?\s*$/m.exec((e.stack || '').split('\n')[1] || ''); KIT_LINE = m0 ? +m0[1] : 0; }

  /* ------------------------------------------------------------------ CSS */
  var CSS = ':root{--bg:#0b1020;--bg2:#121a33;--panel:rgba(18,26,51,.78);--line:rgba(255,255,255,.1);--txt:#eef2ff;--mu:#94a3b8;--acc:#7c5cff;--acc2:#22d3ee;--ok:#22c55e;--warn:#facc15;--bad:#f43f5e;--r:14px}' +
    '*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}' +
    'html,body{margin:0;min-height:100%;background:radial-gradient(1200px 700px at 50% -10%,#1b2550 0%,var(--bg) 60%) fixed;color:var(--txt);font:15px/1.45 system-ui,-apple-system,"Segoe UI",Roboto,Arial,sans-serif}' +
    'button{font:inherit;color:inherit}' +
    '.app{min-height:100vh;display:flex;flex-direction:column}' +
    '.topbar{display:flex;align-items:center;gap:12px;padding:10px 16px;background:var(--panel);backdrop-filter:blur(10px);border-bottom:1px solid var(--line);position:sticky;top:0;z-index:5;flex-wrap:wrap}' +
    '.logo{font-weight:900;letter-spacing:.06em;text-transform:uppercase;font-size:1.35em;text-shadow:0 0 18px rgba(124,92,255,.6)}' +
    '.tabs{display:flex;gap:4px;overflow-x:auto;scrollbar-width:none;flex:1;justify-content:center}.tabs::-webkit-scrollbar{display:none}' +
    '.tab{border:0;background:transparent;color:var(--mu);font-weight:700;font-size:.8em;letter-spacing:.06em;text-transform:uppercase;padding:8px 12px;border-radius:8px;cursor:pointer;white-space:nowrap;transition:.2s}' +
    '.tab:hover{color:var(--txt);background:rgba(255,255,255,.06)}.tab.active{color:#111;background:var(--warn);box-shadow:0 0 16px rgba(250,204,21,.45)}' +
    '.page{display:none}.page.active{display:block;animation:gfade .3s}' +
    '.card{background:var(--panel);border:1px solid var(--line);border-radius:var(--r);padding:14px;backdrop-filter:blur(8px);box-shadow:0 8px 30px rgba(0,0,0,.25)}' +
    '.card h3,.card .title{margin:0 0 6px}' +
    '.btn{display:inline-flex;align-items:center;justify-content:center;gap:8px;border:1px solid var(--line);background:rgba(255,255,255,.06);color:var(--txt);padding:10px 16px;border-radius:10px;font-weight:700;cursor:pointer;transition:transform .12s,box-shadow .2s,background .2s;user-select:none}' +
    '.btn:hover{background:rgba(255,255,255,.12);box-shadow:0 0 18px rgba(124,92,255,.35)}.btn:active{transform:scale(.96)}' +
    '.btn.primary{background:linear-gradient(135deg,var(--acc),var(--acc2));border:0;color:#fff}.btn.white{background:#fff;color:#0b1020;border:0}' +
    '.btn.big{font-size:1.25em;padding:14px 28px;letter-spacing:.04em}.btn.ghost{background:transparent}.btn.round{border-radius:999px}.btn.full{width:100%}.btn[disabled]{opacity:.5;pointer-events:none}' +
    '.bar{height:8px;background:rgba(255,255,255,.1);border-radius:99px;overflow:hidden}.bar>i{display:block;height:100%;width:50%;background:linear-gradient(90deg,var(--warn),#fb923c);border-radius:99px;transition:width .4s}' +
    '.bar.green>i{background:linear-gradient(90deg,#22c55e,#86efac)}.bar.blue>i{background:linear-gradient(90deg,var(--acc2),var(--acc))}' +
    '.badge,.pill{display:inline-flex;align-items:center;gap:6px;padding:3px 10px;border-radius:99px;background:rgba(255,255,255,.08);border:1px solid var(--line);font-size:.8em;font-weight:700}' +
    '.row{display:flex;gap:10px;align-items:center}.col{display:flex;flex-direction:column;gap:10px}.wrap{flex-wrap:wrap}.spread{justify-content:space-between}.center{display:flex;align-items:center;justify-content:center;text-align:center}.grow{flex:1}' +
    '.grid{display:grid;gap:12px;grid-template-columns:repeat(auto-fill,minmax(150px,1fr))}.grid2{display:grid;gap:12px;grid-template-columns:repeat(2,1fr)}.grid3{display:grid;gap:12px;grid-template-columns:repeat(3,1fr)}' +
    '.main{flex:1;padding:16px;width:100%;max-width:1100px;margin:0 auto}' +
    '.muted{color:var(--mu)}.small{font-size:.82em}.big-num{font-size:2.6em;font-weight:900;line-height:1}.title{font-weight:900;letter-spacing:.03em}.upper{text-transform:uppercase;letter-spacing:.06em}' +
    '.green{color:var(--ok)}.red{color:var(--bad)}.yellow{color:var(--warn)}.cyan{color:var(--acc2)}' +
    '.glow{text-shadow:0 0 14px currentColor}.neon{box-shadow:0 0 22px rgba(34,211,238,.45);border-color:rgba(34,211,238,.6)}' +
    '.list{display:flex;flex-direction:column;gap:8px}.item{display:flex;align-items:center;gap:10px;padding:10px 12px;border-radius:12px;background:rgba(255,255,255,.04);border:1px solid var(--line)}' +
    '.input{width:100%;padding:11px 13px;border-radius:10px;border:1px solid var(--line);background:rgba(0,0,0,.25);color:var(--txt);font:inherit;outline:none}.input:focus{border-color:var(--acc)}' +
    '.avatar{width:42px;height:42px;border-radius:50%;display:inline-flex;align-items:center;justify-content:center;background:linear-gradient(135deg,var(--acc),var(--acc2));font-weight:900;flex:none}' +
    '.stage{position:relative;min-height:340px;display:flex;align-items:flex-end;justify-content:center;gap:4vw;padding:20px 10px 40px;overflow:hidden;perspective:700px}' +
    '.stage:before{content:"";position:absolute;left:-50%;right:-50%;bottom:-30%;height:80%;background-image:linear-gradient(rgba(34,211,238,.22) 1px,transparent 1px),linear-gradient(90deg,rgba(34,211,238,.22) 1px,transparent 1px);background-size:46px 46px;transform:rotateX(68deg);transform-origin:bottom;-webkit-mask-image:linear-gradient(transparent,#000 60%);mask-image:linear-gradient(transparent,#000 60%)}' +
    '.slot{position:relative;display:flex;flex-direction:column;align-items:center;gap:6px;z-index:1}' +
    '.pad{width:150px;height:38px;border-radius:50%;background:radial-gradient(closest-side,rgba(34,211,238,.9),rgba(34,211,238,.25) 60%,transparent);box-shadow:0 0 40px rgba(34,211,238,.6);animation:gpulse 2.4s ease-in-out infinite}' +
    '.pad.off{background:radial-gradient(closest-side,rgba(148,163,184,.45),rgba(148,163,184,.1) 65%,transparent);box-shadow:none;animation:none}' +
    '.figure{width:120px;height:250px;margin-bottom:-14px;animation:gfloat 4s ease-in-out infinite}.figure svg{width:100%;height:100%;filter:drop-shadow(0 10px 18px rgba(0,0,0,.5))}' +
    '.plus{width:34px;height:34px;border:2px solid rgba(255,255,255,.8);border-radius:6px;display:flex;align-items:center;justify-content:center;font-size:22px;font-weight:300;cursor:pointer;background:rgba(0,0,0,.2);transition:.2s}.plus:hover{background:rgba(255,255,255,.15);transform:scale(1.08)}' +
    '.shield{width:56px;height:64px;clip-path:polygon(50% 0,100% 18%,92% 70%,50% 100%,8% 70%,0 18%);background:linear-gradient(160deg,#4ade80,#15803d);display:flex;align-items:center;justify-content:center;font-size:26px;box-shadow:0 0 20px rgba(34,197,94,.5)}' +
    '.overlay{position:fixed;inset:0;background:rgba(5,8,20,.72);backdrop-filter:blur(6px);display:flex;align-items:center;justify-content:center;z-index:50;animation:gfade .25s}' +
    '.hide{display:none!important}.fade-in{animation:gfade .4s}.pulse{animation:gpulse 1.8s infinite}.float{animation:gfloat 4s ease-in-out infinite}.spin{animation:gspin 1s linear infinite}' +
    '#gami-toast{position:fixed;left:50%;bottom:28px;transform:translateX(-50%) translateY(30px);opacity:0;background:rgba(15,23,42,.95);border:1px solid var(--line);color:#fff;padding:11px 18px;border-radius:12px;font-weight:600;z-index:99;transition:.3s;pointer-events:none;box-shadow:0 10px 30px rgba(0,0,0,.4);max-width:90vw;text-align:center}' +
    '#gami-toast.on{opacity:1;transform:translateX(-50%) translateY(0)}' +
    '#gami-err{position:fixed;left:8px;right:8px;top:8px;background:#7f1d1d;color:#fff;font:12px monospace;padding:8px 10px;border-radius:8px;z-index:100;white-space:pre-wrap}' +
    '@keyframes gfade{from{opacity:0;transform:translateY(6px)}to{opacity:1;transform:none}}@keyframes gpulse{0%,100%{opacity:.75;transform:scale(1)}50%{opacity:1;transform:scale(1.05)}}' +
    '@keyframes gfloat{0%,100%{transform:translateY(0)}50%{transform:translateY(-8px)}}@keyframes gspin{to{transform:rotate(360deg)}}' +
    '@media(max-width:640px){.grid3{grid-template-columns:repeat(2,1fr)}.topbar .tabs{order:9;flex:1 1 100%;justify-content:flex-start}.stage{gap:2vw}.pad{width:110px}.figure{width:96px;height:200px}}';
  if (!D.querySelector('meta[name=viewport]')) { var mv = D.createElement('meta'); mv.name = 'viewport'; mv.content = 'width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no'; (D.head || D.documentElement).appendChild(mv); }
  (function () { var s = D.createElement('style'); s.id = 'gami-css'; s.textContent = CSS; var h = D.head || D.documentElement; h.insertBefore(s, h.firstChild); })();

  /* ---------------------------------------------------------------- utils */
  Gami.$ = function (s, r) { return (r || D).querySelector(s); };
  Gami.$$ = function (s, r) { return Array.prototype.slice.call((r || D).querySelectorAll(s)); };
  Gami.on = function (sel, ev, fn) { D.addEventListener(ev, function (e) { var t = e.target && e.target.closest ? e.target.closest(sel) : null; if (t) fn(t, e); }); };
  Gami.rand = function (a, b) { if (Array.isArray(a)) return a[Math.random() * a.length | 0]; if (b === undefined) { b = a === undefined ? 1 : a; a = 0; } return a + Math.random() * (b - a); };
  Gami.randInt = function (a, b) { return Math.floor(Gami.rand(a, b + 1)); };
  Gami.pick = function (arr) { return arr[Math.random() * arr.length | 0]; };
  (function () { var ok = true; try { var t = '__g'; W.localStorage.setItem(t, t); W.localStorage.removeItem(t); } catch (e) { ok = false; }
    if (!ok) { var mem = {}; var fake = { getItem: function (k) { return k in mem ? mem[k] : null; }, setItem: function (k, v) { mem[k] = String(v); }, removeItem: function (k) { delete mem[k]; }, clear: function () { mem = {}; }, key: function (i) { return Object.keys(mem)[i] || null; } };
      Object.defineProperty(fake, 'length', { get: function () { return Object.keys(mem).length; } }); try { Object.defineProperty(W, 'localStorage', { value: fake, configurable: true }); } catch (e) { } } })();
  // small DOM helper models expect: Gami.element('button',{text:'Add',className:'btn',onclick:fn}, parent)
  Gami.element = Gami.el = function (tag, o, parent) { var e = D.createElement(tag || 'div'); o = o || {};
    for (var k in o) { if (k === 'text') e.textContent = o[k]; else if (k === 'html') e.innerHTML = o[k]; else if (k === 'style' && typeof o[k] === 'object') Object.assign(e.style, o[k]); else if (k === 'class') e.className = o[k]; else try { e[k] = o[k]; } catch (x) { e.setAttribute(k, o[k]); } }
    var host = typeof parent === 'string' ? D.querySelector(parent) : parent; var ex = o.id && D.getElementById(o.id); if (ex) return ex; (host || D.body || D.documentElement).appendChild(e); return e; };
  Gami.shuffle = function (arr) { for (var i = arr.length - 1; i > 0; i--) { var j = Math.random() * (i + 1) | 0, t = arr[i]; arr[i] = arr[j]; arr[j] = t; } return arr; };
  Gami.chance = function (p) { return Math.random() < p; };
  Gami.clamp = function (v, a, b) { return v < a ? a : v > b ? b : v; };
  Gami.lerp = function (a, b, t) { return a + (b - a) * t; };
  Gami.dist = function (a, b, c, d) { return c === undefined ? Math.hypot(a.x - b.x, a.y - b.y) : Math.hypot(a - c, b - d); };
  Gami.angle = function (a, b) { return Math.atan2(b.y - a.y, b.x - a.x); };
  Gami.hit = function (a, b) {
    if (!a || !b) return false;
    if (a.r != null && b.r != null) return Math.hypot(a.x - b.x, a.y - b.y) < a.r + b.r;
    if (a.r != null || b.r != null) { var c = a.r != null ? a : b, q = a.r != null ? b : a; var nx = Gami.clamp(c.x, q.x, q.x + (q.w || 0)), ny = Gami.clamp(c.y, q.y, q.y + (q.h || 0)); return Math.hypot(c.x - nx, c.y - ny) < c.r; }
    return a.x < b.x + (b.w || 0) && a.x + (a.w || 0) > b.x && a.y < b.y + (b.h || 0) && a.y + (a.h || 0) > b.y;
  };
  Gami.store = function (k, v) { try { if (v === undefined) { var s = localStorage.getItem('gami_' + k); return s == null ? null : JSON.parse(s); } localStorage.setItem('gami_' + k, JSON.stringify(v)); return v; } catch (e) { return v === undefined ? null : v; } };
  Gami.vibrate = function (ms) { try { var ua = navigator.userActivation; if (ua && !ua.hasBeenActive) return; navigator.vibrate && navigator.vibrate(ms || 20); } catch (e) { } };   // no browser warning before the first tap
  var toastT = 0;
  Gami.toast = function (msg, ms) {
    var t = D.getElementById('gami-toast'); if (!t) { t = D.createElement('div'); t.id = 'gami-toast'; D.body.appendChild(t); }
    t.textContent = msg; t.classList.add('on'); clearTimeout(toastT); toastT = setTimeout(function () { t.classList.remove('on'); }, ms || 2200);
  };

  /* ---------------------------------------------------------------- sound */
  var AC = null;
  function ac() { if (!AC) { try { AC = new (W.AudioContext || W.webkitAudioContext)(); } catch (e) { AC = false; } } if (AC && AC.state === 'suspended') AC.resume(); return AC; }
  var SFX = { jump: [[0, 'square', 300, 640, .12, .08]], coin: [[0, 'square', 880, 880, .06, .07], [.06, 'square', 1320, 1320, .1, .07]], hit: [[0, 'sawtooth', 220, 60, .18, .12]],
    boom: [[0, 'noise', 0, 0, .35, .25]], shoot: [[0, 'square', 900, 200, .1, .06]], click: [[0, 'triangle', 660, 660, .04, .08]], power: [[0, 'triangle', 300, 1200, .3, .1]],
    win: [[0, 'triangle', 523, 523, .12, .1], [.12, 'triangle', 659, 659, .12, .1], [.24, 'triangle', 784, 784, .25, .1]], lose: [[0, 'triangle', 392, 392, .15, .1], [.15, 'triangle', 330, 330, .15, .1], [.3, 'triangle', 262, 262, .3, .1]] };
  Gami.sound = function (name) {
    var a = ac(); if (!a) return; var list = SFX[name] || SFX.click, now = a.currentTime;
    try {
      list.forEach(function (s) {
        var t0 = now + s[0], g = a.createGain(); g.gain.setValueAtTime(s[5], t0); g.gain.exponentialRampToValueAtTime(.001, t0 + s[4]); g.connect(a.destination);
        if (s[1] === 'noise') { var n = a.createBuffer(1, a.sampleRate * s[4], a.sampleRate), d = n.getChannelData(0); for (var i = 0; i < d.length; i++) d[i] = (Math.random() * 2 - 1) * (1 - i / d.length); var b = a.createBufferSource(); b.buffer = n; b.connect(g); b.start(t0); }
        else { var o = a.createOscillator(); o.type = s[1]; o.frequency.setValueAtTime(s[2], t0); o.frequency.exponentialRampToValueAtTime(Math.max(30, s[3]), t0 + s[4]); o.connect(g); o.start(t0); o.stop(t0 + s[4] + .02); }
      });
    } catch (e) { }
  };

  /* ------------------------------------------------------------- confetti */
  Gami.confetti = function () {
    var c = D.createElement('canvas'), x = c.getContext('2d'), w = c.width = innerWidth, h = c.height = innerHeight, ps = [], cols = ['#f43f5e', '#facc15', '#22c55e', '#22d3ee', '#7c5cff', '#fff'];
    c.style.cssText = 'position:fixed;inset:0;pointer-events:none;z-index:98'; D.body.appendChild(c);
    for (var i = 0; i < 140; i++) ps.push({ x: w / 2, y: h / 3, vx: (Math.random() - .5) * 14, vy: Math.random() * -12 - 2, s: 4 + Math.random() * 6, c: cols[i % 6], r: Math.random() * 6 });
    var f = 0; (function loop() { x.clearRect(0, 0, w, h); ps.forEach(function (p) { p.vy += .35; p.x += p.vx; p.y += p.vy; p.r += .2; x.save(); x.translate(p.x, p.y); x.rotate(p.r); x.fillStyle = p.c; x.fillRect(-p.s / 2, -p.s / 4, p.s, p.s / 2); x.restore(); }); if (++f < 150) requestAnimationFrame(loop); else c.remove(); })();
  };

  /* -------------------------------------------------- figure (character) */
  Gami.figureSVG = function (col, skin) {
    col = col || '#2dd4bf'; skin = skin || '#f1c27d';
    return '<svg viewBox="0 0 100 210" xmlns="http://www.w3.org/2000/svg"><defs><linearGradient id="gb" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="' + col + '"/><stop offset="1" stop-color="#0f172a"/></linearGradient></defs>' +
      '<ellipse cx="50" cy="22" rx="14" ry="16" fill="' + skin + '"/><path d="M36 18c2-12 26-12 28 0c-6-5-22-5-28 0z" fill="#3b2a1a"/>' +
      '<rect x="44" y="36" width="12" height="8" fill="' + skin + '"/><path d="M28 46q22-8 44 0l4 52q-26 8-52 0z" fill="url(#gb)"/>' +
      '<path d="M28 48l-12 44 8 3 12-40zM72 48l12 44-8 3-12-40z" fill="' + skin + '"/><rect x="31" y="92" width="38" height="9" rx="3" fill="#1e293b"/>' +
      '<path d="M32 100l-2 100h14l6-78 6 78h14l-2-100z" fill="#334155"/><rect x="28" y="194" width="18" height="10" rx="4" fill="#0f172a"/><rect x="54" y="194" width="18" height="10" rx="4" fill="#0f172a"/></svg>';
  };

  /* ------------------------------------------------- auto-wired DOM parts */
  function wire() {
    Gami.$$('.figure').forEach(function (f) { if (!f.firstChild) f.innerHTML = Gami.figureSVG(f.dataset.color, f.dataset.skin); });
  }
  D.addEventListener('click', function (e) {
    var t = e.target && e.target.closest ? e.target.closest('.tab') : null;
    if (t && t.parentNode) {
      Gami.$$('.tab', t.parentNode).forEach(function (x) { x.classList.toggle('active', x === t); });
      var p = t.dataset.page; if (p) Gami.$$('.page').forEach(function (x) { x.classList.toggle('active', x.dataset.page === p); });
    }
    var q = e.target && e.target.closest ? e.target.closest('[data-toast]') : null; if (q) Gami.toast(q.dataset.toast);
    if (e.target && e.target.closest && e.target.closest('.btn,.tab,.plus')) Gami.sound('click');
  });
  if (D.readyState === 'loading') D.addEventListener('DOMContentLoaded', wire); else wire();
  setTimeout(wire, 50);

  /* ------------------------------------------------------- error report */
  var failed = false;
  function userLine(e) {
    var st = (e && e.stack || '').split('\n');
    for (var i = 0; i < st.length; i++) { var m = /:(\d+):\d+\)?\s*$/.exec(st[i]); if (m && +m[1] !== KIT_LINE) return +m[1]; }
    return 0;
  }
  function report(e, where) {
    if (failed) return; failed = true;
    var ln = userLine(e), msg = (e && e.message || String(e)) + (where ? ' in ' + where + '()' : '') + (ln ? ' (line ' + ln + ')' : '');
    console.error(msg);
    try { var b = D.createElement('div'); b.id = 'gami-err'; b.textContent = '⚠ ' + msg; D.body.appendChild(b); } catch (x) { }
    if (W.__gami) W.__gami.errors.push(msg);
  }

  /* ----------------------------------------------------------------- game */
  var KEYMAP = { arrowleft: 'left', a: 'left', arrowright: 'right', d: 'right', arrowup: 'up', w: 'up', arrowdown: 'down', s: 'down', ' ': 'action', enter: 'action', z: 'action', x: 'action', spacebar: 'action' };
  Gami.game = function (def) {
    def = def || {};
    if (!D.body) { D.addEventListener('DOMContentLoaded', function () { Gami.game(def); }); return; }
    ['init', 'update', 'draw'].forEach(function (k) { if (def[k] && typeof def[k] !== 'function') throw new Error('Gami.game: ' + k + ' must be a function'); });
    var cv = D.createElement('canvas'); cv.id = 'gami';
    cv.style.cssText = 'position:fixed;inset:0;width:100%;height:100%;display:block;touch-action:none;background:' + (def.bg || '#0b1020');
    D.body.appendChild(cv); D.body.style.overflow = 'hidden';
    var ctx = cv.getContext('2d'), dpr = 1, scale = 1, ox = 0, oy = 0;
    var title = def.title || D.title || 'Game', bestKey = 'best_' + title;
    var he = def.lang ? def.lang === 'he' : (/[\u0590-\u05FF]/.test(title + (def.hint || '')) || D.documentElement.lang === 'he');
    var T = he ? { tap: 'לחצו כדי להתחיל', key: 'לחצו או רווח כדי להתחיל', over: 'המשחק נגמר', win: 'ניצחתם!', score: 'ניקוד', best: 'שיא', nb: '★ שיא חדש', again: 'לחצו כדי לשחק שוב', paused: 'הפסקה', resume: 'לחצו כדי להמשיך' }
      : { tap: 'Tap to start', key: 'Click / Space to start', over: 'Game Over', win: 'You Win!', score: 'Score', best: 'Best', nb: '★ NEW BEST', again: 'Tap to play again', paused: 'Paused', resume: 'Press P / tap' };
    var light = (function (c) { var m = /^#?([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(c || ''); if (!m) return false; var h = m[1]; if (h.length === 3) h = h[0] + h[0] + h[1] + h[1] + h[2] + h[2]; var n = parseInt(h, 16); return ((n >> 16) * 299 + ((n >> 8) & 255) * 587 + (n & 255) * 114) / 1000 > 150; })(def.bg);
    var HUD = def.hudColor || (light ? '#1f2937' : '#fff');
    var held = {}, pressed = {}, parts = [], floats = [], timers = [], shakeA = 0, flashA = 0, flashC = '#fff', emo = {};
    var g = {
      ctx: ctx, W: 0, H: 0, t: 0, dt: 0, frame: 0, score: 0, best: Gami.store(bestKey) || 0, lives: def.lives || 1, level: 1, state: 'menu',
      mouse: { x: 0, y: 0, down: false }, stick: { x: 0, y: 0 },
      key: function (n) { return !!held[String(n).toLowerCase()]; },
      pressed: function (n) { return !!pressed[String(n).toLowerCase()]; },
      add: function (n, m) { if (typeof n === 'string') n = typeof m === 'number' ? m : 1; g.score += n == null ? 1 : +n || 0; },   // g.add('points',10) works too
      rect: function (x, y, w, h, c, r) { ctx.fillStyle = c || '#fff'; if (r) { ctx.beginPath(); if (ctx.roundRect) ctx.roundRect(x, y, w, h, r); else ctx.rect(x, y, w, h); ctx.fill(); } else ctx.fillRect(x, y, w, h); },
      box: function (x, y, w, h, c, lw) { ctx.strokeStyle = c || '#fff'; ctx.lineWidth = lw || 2; ctx.strokeRect(x, y, w, h); },
      circle: function (x, y, r, c) { ctx.fillStyle = c || '#fff'; ctx.beginPath(); ctx.arc(x, y, Math.max(0, r), 0, 6.2832); ctx.fill(); },
      ring: function (x, y, r, c, lw) { ctx.strokeStyle = c || '#fff'; ctx.lineWidth = lw || 2; ctx.beginPath(); ctx.arc(x, y, Math.max(0, r), 0, 6.2832); ctx.stroke(); },
      line: function (x1, y1, x2, y2, c, w) { ctx.strokeStyle = c || '#fff'; ctx.lineWidth = w || 2; ctx.lineCap = 'round'; ctx.beginPath(); ctx.moveTo(x1, y1); ctx.lineTo(x2, y2); ctx.stroke(); },
      poly: function (pts, c) { ctx.fillStyle = c || '#fff'; ctx.beginPath(); pts.forEach(function (p, i) { i ? ctx.lineTo(p[0] != null ? p[0] : p.x, p[1] != null ? p[1] : p.y) : ctx.moveTo(p[0] != null ? p[0] : p.x, p[1] != null ? p[1] : p.y); }); ctx.closePath(); ctx.fill(); },
      text: function (s, x, y, size, c, align) { ctx.fillStyle = c || '#fff'; ctx.font = '800 ' + (size || 20) + 'px system-ui,-apple-system,Segoe UI,Roboto,sans-serif'; ctx.textAlign = align || 'center'; ctx.textBaseline = 'middle'; ctx.fillText(String(s), x, y); },
      emoji: function (ch, x, y, size, rot) {
        if (typeof ch === 'number') { if (typeof size === 'string' && !/^#/.test(size)) { var c0 = size; size = y; y = x; x = ch; ch = c0; } else return; }   // g.emoji(x,y,…) with no emoji: skip instead of crashing
        if (ch == null) return; ch = String(ch); size = size || 32; var k = ch + '|' + Math.round(size * dpr * scale), im = emo[k];
        if (!im) { im = D.createElement('canvas'); var s = Math.ceil(size * dpr * scale * 1.25) + 2; im.width = im.height = s; var x2 = im.getContext('2d'); x2.font = (s * .78) + 'px "Apple Color Emoji","Segoe UI Emoji","Noto Color Emoji",sans-serif'; x2.textAlign = 'center'; x2.textBaseline = 'middle'; x2.fillText(ch, s / 2, s / 2 + s * .05); emo[k] = im; }
        var d = size * 1.25; if (rot) { ctx.save(); ctx.translate(x, y); ctx.rotate(rot); ctx.drawImage(im, -d / 2, -d / 2, d, d); ctx.restore(); } else ctx.drawImage(im, x - d / 2, y - d / 2, d, d);
      },
      glow: function (c, b) { ctx.shadowColor = c || '#fff'; ctx.shadowBlur = b == null ? 16 : b; },
      noGlow: function () { ctx.shadowBlur = 0; },
      alpha: function (a) { ctx.globalAlpha = a == null ? 1 : a; },
      shake: function (n) { shakeA = Math.max(shakeA, n == null ? 8 : n); },
      flash: function (c) { flashC = c || '#fff'; flashA = .5; },
      burst: function (x, y, c, n, speed) { n = n || 14; speed = speed || 220; for (var i = 0; i < n; i++) { var a = Math.random() * 6.2832, v = speed * (.3 + Math.random() * .7); parts.push({ x: x, y: y, vx: Math.cos(a) * v, vy: Math.sin(a) * v, life: .5 + Math.random() * .4, max: .9, c: c || '#fff', s: 2 + Math.random() * 3 }); } },
      float: function (s, x, y, c) { floats.push({ s: String(s), x: x, y: y, c: c || '#facc15', life: 1 }); },
      sound: Gami.sound, vibrate: Gami.vibrate,
      every: function (sec, fn) { timers.push({ every: sec, left: sec, fn: fn }); },
      after: function (sec, fn) { timers.push({ left: sec, fn: fn }); },
      grid: function (cols, rows, top) {
        top = top == null ? 54 : top; var pad = 10, size = Math.floor(Math.min((g.W - pad * 2) / cols, (g.H - top - pad - (touch && def.controls === 'dpad' ? 170 : 0)) / rows));
        var x = Math.floor((g.W - size * cols) / 2), y = Math.floor(top + (g.H - top - pad - size * rows - (touch && def.controls === 'dpad' ? 170 : 0)) / 2);
        return { cols: cols, rows: rows, size: size, x: x, y: y, w: size * cols, h: size * rows, at: function (c, r) { return { x: x + c * size + size / 2, y: y + r * size + size / 2 }; },
          cell: function (px, py) { return { c: Math.floor((px - x) / size), r: Math.floor((py - y) / size) }; } };
      },
      over: function (msg, fn) { if (typeof fn === 'function' || typeof msg === 'function') return; if (g.state !== 'play') return; g.state = 'over'; g.won = !!g.winning; g.winning = false; g.msg = msg || (g.won ? T.win : T.over); overT = 0; if (g.score > g.best) { g.best = g.score; Gami.store(bestKey, g.best); g.newBest = true; } Gami.sound(g.won ? 'win' : 'lose'); if (!g.won) g.shake(10); Gami.vibrate(80); if (W.__gami) W.__gami.overAt = g.t; },
      win: function (msg, fn) { if (typeof fn === 'function' || typeof msg === 'function') return; g.winning = true; g.over(msg || T.win); },
      // hurt(): lose a life, flash + shake, game over at 0 — the usual "player got hit"
      hurt: function (n) { g.lives -= (n || 1); g.shake(10); g.flash('#f43f5e'); Gami.sound('hit'); Gami.vibrate(60); if (g.lives <= 0) g.over(); },
      start: function () { start(); }
    };
    Gami.g = g;
    Object.keys(Gami).forEach(function (k) { if (g[k] === undefined && typeof Gami[k] === 'function' && k !== 'game') g[k] = Gami[k]; });   // models mix up g.* and Gami.*
    /* ------------------------------------------------ building blocks --------
       Entities (x,y = CENTER) move, bounce, collide, get drawn and cleaned up by the kit.
       The model only composes them: spawn + control + onHit + onTap + background + map. */
    var ents = [], hitRules = [], tapRules = [], ctrls = [], taps = [], bgKind = null, bgA, bgB, bgDots = [], extraU = [], extraD = [];
    g.update = function (fn) { if (typeof fn === 'function') extraU.push(fn); };   // models also register loops this way
    g.draw = function (fn) { if (typeof fn === 'function') extraD.push(fn); };
    var SOLID = { wall: 1, solid: 1, ground: 1, platform: 1, block: 1 }, bounceRules = [], uidN = 0;
    function half(e) { return e.r != null ? [e.r, e.r] : [(e.w || e.size || 32) / 2, (e.h || e.size || 32) / 2]; }
    function overlap(a, b) {
      if (a.r != null && b.r != null) return Math.hypot(a.x - b.x, a.y - b.y) < a.r + b.r;
      if (a.r == null && b.r == null) { var A = half(a), B = half(b); return Math.abs(a.x - b.x) < A[0] + B[0] && Math.abs(a.y - b.y) < A[1] + B[1]; }
      var c = a.r != null ? a : b, q = a.r != null ? b : a, Q = half(q);
      var nx = Gami.clamp(c.x, q.x - Q[0], q.x + Q[0]), ny = Gami.clamp(c.y, q.y - Q[1], q.y + Q[1]); return Math.hypot(c.x - nx, c.y - ny) < c.r;
    }
    function isSolid(e) { return !e.dead && (e.solid === true || (SOLID[e.group] && e.solid !== false)); }
    g.spawn = function (group, o) {
      var e = o || {}; e.group = group || 'thing';
      if (e.x == null) e.x = g.W / 2; if (e.y == null) e.y = g.H / 2;
      if (e.r == null && e.w == null && e.h == null) e.r = (e.size || 32) / 2;
      e.vx = e.vx || 0; e.vy = e.vy || 0; e.angle = e.angle || 0; e.age = 0;
      e.kill = function () { e.dead = true; }; e.toward = function (t, sp) { if (t === e) { t = sp; sp = arguments[2]; } return g.toward(e, t, sp || e.speed || 120); };
      // helpers small models reach for: they simply work
      e.moveTo = function (x, y) { e.x = x; e.y = y; return e; };
      e.teleport = e.respawn = e.relocate = e.randomize = e.reset = function () { var H = half(e); e.x = Gami.rand(H[0] + 10, g.W - H[0] - 10); e.y = Gami.rand(H[1] + 60, g.H - H[1] - 10); e.dead = false; return e; };
      e.jump = function (p) { if (e.gravity) { if (e.onGround || e.coyote > 0 || p) { e.vy = -(p || e.jumpPower || 640); e.onGround = false; Gami.sound('jump'); } } else e.teleport(); return e; };
      e.bounceX = function () { e.vx = -e.vx; return e; }; e.bounceY = function () { e.vy = -e.vy; return e; };
      e.stop = function () { e.vx = e.vy = 0; return e; };
      e.hide = function () { e.hidden = true; return e; }; e.show = function () { e.hidden = false; return e; };
      e.remove = e.destroy = e.die = e.kill;
      e.uid = ++uidN;
      if (ents.length >= 400) { var live = 0, old = null; for (var q = 0; q < ents.length; q++) if (!ents[q].dead) { live++; if (!old && ents[q].group === e.group && e.group !== 'player') old = ents[q]; }
        if (live >= 400) { if (old) old.dead = true; else if (!W.__gami.capWarned) { W.__gami.capWarned = 1; (W.__gami.errors = W.__gami.errors || []).push('Over 400 objects alive: something is spawned far too often'); } } }
      ents.push(e); return e;
    };
    g.all = function (group) { var o = []; for (var i = 0; i < ents.length; i++) if (!ents[i].dead && (!group || ents[i].group === group)) o.push(ents[i]); return o; };
    g.first = function (group) { for (var i = 0; i < ents.length; i++) if (!ents[i].dead && ents[i].group === group) return ents[i]; return null; };
    g.count = function (group) { return g.all(group).length; };
    g.clear = function (group) { ents.forEach(function (e) { if (!group || e.group === group) e.dead = true; }); };
    g.touching = function (a, b) { return !!a && !!b && !a.dead && !b.dead && overlap(a, b); };
    g.out = function (e, m) { m = m || 0; return e.x < -m || e.x > g.W + m || e.y < -m || e.y > g.H + m; };
    g.onHit = function (a, b, fn) { if (typeof fn !== 'function') return; for (var i = 0; i < hitRules.length; i++) if (hitRules[i][0] === a && hitRules[i][1] === b && String(hitRules[i][2]) === String(fn)) return; hitRules.push([a, b, fn]); };
    // ball games in one line: group a bounces off group b (paddles, bricks…); the hit point steers it like real pong
    g.bounce = function (a, b, fn) { bounceRules.push([a, b, fn]); };
    // shooters in one line: e fires every `every` seconds while playing
    g.autoFire = function (e, every, o) { g.every(every || 0.25, function () { if (!e.dead && g.state === 'play') { var s = g.shoot(e, o); Gami.sound('shoot'); return s; } }); return e; };
    g.onTap = function (group, fn) { if (typeof group === 'function') { fn = group; group = '*'; } if (typeof fn === 'function') tapRules.push([group, fn]); };
    var CTRL_PAD = { move8: 'joystick', move: 'joystick', platformer: 'buttons', leftright: 'mouse', flap: 'tap', drag: 'mouse' };
    g.control = function (e, kind, o) {
      o = typeof o === 'number' ? { speed: o } : (o || {}); ctrls.push({ e: e, k: kind, o: o });
      if (e.walls == null) e.walls = true; if (kind !== 'flap' && e.stay == null) e.stay = true;
      if ((kind === 'platformer' || kind === 'flap') && e.gravity == null) e.gravity = o.gravity || (kind === 'flap' ? 900 : 1800);
      if (!def.controls && CTRL_PAD[kind]) { def.controls = CTRL_PAD[kind]; layoutPad(); }
      return e;
    };
    g.shoot = function (from, o) {
      o = o || {}; var a = o.angle != null ? o.angle : -Math.PI / 2, sp = o.speed || 600, d = o.offset != null ? o.offset : 20;
      return g.spawn(o.group || 'bullet', { x: from.x + Math.cos(a) * d, y: from.y + Math.sin(a) * d, vx: Math.cos(a) * sp, vy: Math.sin(a) * sp, r: o.r || 4,
        color: o.color || '#fde047', glow: o.glow || o.color || '#fde047', emoji: o.emoji, size: o.size, life: o.life || 3, angle: o.emoji ? a + Math.PI / 2 : 0 });
    };
    g.edge = function (side, m) {
      m = m == null ? 30 : m; side = side || Gami.pick(['top', 'left', 'right', 'bottom']);
      return side === 'top' ? { x: Gami.rand(m, g.W - m), y: -m } : side === 'bottom' ? { x: Gami.rand(m, g.W - m), y: g.H + m } : side === 'left' ? { x: -m, y: Gami.rand(m, g.H - m) } : { x: g.W + m, y: Gami.rand(m, g.H - m) };
    };
    g.toward = function (e, t, speed) { var a = Math.atan2(t.y - e.y, t.x - e.x); e.vx = Math.cos(a) * speed; e.vy = Math.sin(a) * speed; return a; };
    g.background = function (kind, a, b) { bgKind = kind; bgA = a; bgB = b; bgDots = []; };
    g.map = function (rows, legend, size) {
      var R = rows.length, C = Math.max.apply(null, rows.map(function (r) { return r.length; }));
      size = size || Math.floor(Math.min(g.W / C, (g.H - 50) / R)); var x0 = (g.W - size * C) / 2 + size / 2, y0 = Math.max(50, (g.H - size * R) / 2 + 25) + size / 2 - 25;
      var out = { size: size, cols: C, rows: R, at: function (c, r) { return { x: x0 + c * size, y: y0 + r * size }; } };
      rows.forEach(function (row, r) { for (var c = 0; c < row.length; c++) { var L = legend[row[c]]; if (!L) continue; var o = {}; for (var k in L) if (k !== 'group') o[k] = L[k];
        o.x = x0 + c * size; o.y = y0 + r * size; if (o.r == null && !o.emoji && o.w == null) { o.w = size; o.h = size; } else if (o.r == null && o.w == null) o.r = size * 0.42;
        if (o.emoji && o.size == null) o.size = size * 0.9; var e = g.spawn(L.group || row[c], o); if (L.group === 'player' || row[c] === 'P') out.player = e; } });
      return out;
    };
    g.bar = function (x, y, w, h, v, max, col) { ctx.fillStyle = 'rgba(255,255,255,.15)'; ctx.fillRect(x, y, w, h); ctx.fillStyle = col || '#22c55e'; ctx.fillRect(x, y, w * Gami.clamp(v / (max || 1), 0, 1), h); };

    function runControls(dt) {
      ctrls.forEach(function (c) {
        var e = c.e, o = c.o; if (e.dead) return; var sp = o.speed || (c.k === 'platformer' ? 260 : 280);
        var lx = (held.right ? 1 : 0) - (held.left ? 1 : 0), ly = (held.down ? 1 : 0) - (held.up ? 1 : 0);
        if (c.k === 'move8' || c.k === 'move') {
          var dx = lx || g.stick.x, dy = ly || g.stick.y, m = Math.hypot(dx, dy); if (m > 1) { dx /= m; dy /= m; }
          if (g.mouse.down && !stickO && def.controls !== 'joystick') { var a = Math.atan2(g.mouse.y - e.y, g.mouse.x - e.x), d = Math.hypot(g.mouse.x - e.x, g.mouse.y - e.y); if (d > 8) { dx = Math.cos(a); dy = Math.sin(a); } else dx = dy = 0; }
          e.vx = dx * sp; e.vy = dy * sp; if (o.rotate && (dx || dy)) e.angle = Math.atan2(dy, dx) + (o.rotate === true ? 0 : o.rotate);
        } else if (c.k === 'leftright') {
          if (g.mouse.down) { e.vx = 0; e.x += (g.mouse.x - e.x) * Math.min(1, dt * 16); } else e.vx = (lx || g.stick.x) * sp;
        } else if (c.k === 'platformer') {
          e.vx = (lx || g.stick.x) * sp;
          if ((pressed.action || pressed.up) && (e.onGround || e.coyote > 0)) { e.vy = -(o.jump || 640); e.onGround = false; e.coyote = 0; Gami.sound('jump'); }
          if (e.vy < 0 && !held.action && !held.up) e.vy += (e.gravity || 1800) * dt;   // short tap = short jump
          e.coyote = e.onGround ? 0.1 : Math.max(0, (e.coyote || 0) - dt);
        } else if (c.k === 'flap') {
          if (pressed.action || pressed.up) { e.vy = -(o.flap || 330); Gami.sound('jump'); }
          if (e.y < (e.r || 16)) { e.y = e.r || 16; if (e.vy < 0) e.vy = 0; }
        } else if (c.k === 'drag') {
          if (g.mouse.down) { e.vx = e.vy = 0; e.x += (g.mouse.x - e.x) * Math.min(1, dt * 14); e.y += (g.mouse.y - (o.above || 0) - e.y) * Math.min(1, dt * 14); }
          else { e.vx = lx * sp; e.vy = ly * sp; }
        }
      });
    }
    function moveEnt(e, dt, solids) {
      var H = half(e);
      e.x += e.vx * dt;
      if (e.walls && solids.length) for (var i = 0; i < solids.length; i++) { var s = solids[i]; if (s === e || !overlap(e, s)) continue; var S = half(s);
        if (e.vx > 0) e.x = s.x - S[0] - H[0]; else if (e.vx < 0) e.x = s.x + S[0] + H[0]; else continue; if (e.bounce) e.vx = -e.vx; else e.vx = 0; }
      e.y += e.vy * dt; if (e.gravity) e.onGround = false;
      if (e.walls && solids.length) for (var j = 0; j < solids.length; j++) { var q = solids[j]; if (q === e || !overlap(e, q)) continue; var Q = half(q);
        if (e.vy > 0) { e.y = q.y - Q[1] - H[1]; e.onGround = true; } else if (e.vy < 0) e.y = q.y + Q[1] + H[1]; else continue; if (e.bounce) e.vy = -e.vy; else e.vy = 0; }
      if (e.bounce === 'y') {   // top/bottom only: left/right are open (pong goals)
        if (e.y < H[1]) { e.y = H[1]; e.vy = Math.abs(e.vy); } if (e.y > g.H - H[1]) { e.y = g.H - H[1]; e.vy = -Math.abs(e.vy); }
        if (!e.keep && g.out(e, 400)) e.dead = true;
      } else if (e.bounce === 'x') {
        if (e.x < H[0]) { e.x = H[0]; e.vx = Math.abs(e.vx); } if (e.x > g.W - H[0]) { e.x = g.W - H[0]; e.vx = -Math.abs(e.vx); }
        if (!e.keep && g.out(e, 400)) e.dead = true;
      } else if (e.bounce) {
        if (e.x < H[0]) { e.x = H[0]; e.vx = Math.abs(e.vx); } if (e.x > g.W - H[0]) { e.x = g.W - H[0]; e.vx = -Math.abs(e.vx); }
        if (e.y < H[1]) { e.y = H[1]; e.vy = Math.abs(e.vy); } if (e.y > g.H - H[1] && !e.gravity) { e.y = g.H - H[1]; e.vy = -Math.abs(e.vy); }
      } else if (e.wrap) {
        if (e.x < -H[0]) e.x = g.W + H[0]; if (e.x > g.W + H[0]) e.x = -H[0]; if (e.y < -H[1]) e.y = g.H + H[1]; if (e.y > g.H + H[1]) e.y = -H[1];
      } else if (e.stay) {
        if (e.x < H[0]) { e.x = H[0]; e.vx = 0; } if (e.x > g.W - H[0]) { e.x = g.W - H[0]; e.vx = 0; }
        if (e.y < H[1]) { e.y = H[1]; if (e.vy < 0) e.vy = 0; } if (e.y > g.H - H[1]) { e.y = g.H - H[1]; if (e.vy > 0) e.vy = 0; if (e.gravity) e.onGround = true; }
      } else if (!e.keep && g.out(e, 160)) e.dead = true;
    }
    function world(dt) {
      runControls(dt);
      var solids = ents.filter(isSolid);
      for (var i = 0; i < ents.length; i++) {
        var e = ents[i]; if (e.dead) continue; e.age += dt;
        if (e.life != null && e.age >= e.life) { e.dead = true; continue; }
        if (e.follow && !e.follow.dead) g.toward(e, e.follow, e.speed || 120);
        if (e.track && !e.track.dead) { var ax = e.axis || 'y', dd = e.track[ax] - e[ax], mx = (e.speed || 220) * dt; e[ax] += Math.max(-mx, Math.min(mx, dd)); }
        if (typeof e.update === 'function') safe(function () { e.update.call(e, g, dt, e); }, 'update');
        if (e.gravity) e.vy += e.gravity * dt; if (e.ax) e.vx += e.ax * dt; if (e.ay) e.vy += e.ay * dt;
        if (e.friction) { var f = Math.max(0, 1 - e.friction * dt); e.vx *= f; if (!e.gravity) e.vy *= f; }
        if (e.spin) e.angle += e.spin * dt;
        if (e.vx || e.vy || e.gravity || e.stay) moveEnt(e, dt, isSolid(e) ? [] : solids);
      }
      taps.forEach(function (p) {
        tapRules.forEach(function (rule) { if (/^(\*|screen|world|any|background|bg)$/.test(rule[0])) { safe(function () { rule[1](p, p); }, 'onTap'); return; } var L = g.all(rule[0]); for (var k = L.length - 1; k >= 0; k--) { var e = L[k]; var H = half(e);
          if (Math.abs(p.x - e.x) < H[0] + 14 && Math.abs(p.y - e.y) < H[1] + 14) { safe(function () { rule[1](e, p); }, 'onTap'); break; } } });
      }); taps = [];
      bounceRules.forEach(function (rule) {
        g.all(rule[0]).forEach(function (b) { g.all(rule[1]).forEach(function (p) { if (b === p || b.dead || p.dead || !overlap(b, p)) return; var P = half(p), B = half(b);
          var dx = (b.x - p.x) / (P[0] + B[0]), dy = (b.y - p.y) / (P[1] + B[1]), sp = Math.min(Math.hypot(b.vx, b.vy) * 1.04, 1400) || 300;
          if (Math.abs(dx) * (P[1] + B[1]) >= Math.abs(dy) * (P[0] + B[0])) { var a = dy * 1.0472, sx = dx >= 0 ? 1 : -1; b.vx = sx * Math.cos(a) * sp; b.vy = Math.sin(a) * sp; b.x = p.x + sx * (P[0] + B[0] + 1); }
          else { var a2 = dx * 1.0472, sy = dy >= 0 ? 1 : -1; b.vy = sy * Math.cos(a2) * sp; b.vx = Math.sin(a2) * sp; b.y = p.y + sy * (P[1] + B[1] + 1); }
          Gami.sound('click'); if (rule[2]) safe(function () { rule[2](b, p); }, 'bounce'); }); });
      });
      // a hit rule fires ONCE when two things start touching, not on every frame they overlap
      hitRules.forEach(function (rule) {
        var A = g.all(rule[0]), B = rule[0] === rule[1] ? A : g.all(rule[1]), was = rule[3] || {}, now = {};
        for (var i = 0; i < A.length; i++) for (var j = rule[0] === rule[1] ? i + 1 : 0; j < B.length; j++) {
          var a = A[i], b = B[j]; if (a === b || a.dead || b.dead || g.state !== 'play') continue;
          if (overlap(a, b)) { var k = a.uid + ':' + b.uid; now[k] = 1; if (!was[k]) safe(function () { rule[2](a, b); }, 'onHit'); }
        }
        rule[3] = now;
      });
      if (ents.length > 60 && ents.some(function (e) { return e.dead; })) ents = ents.filter(function (e) { return !e.dead; });
    }
    function drawEnts() {
      var L = ents.filter(function (e) { return !e.dead && !e.hidden; }); L.sort(function (a, b) { return (a.z || 0) - (b.z || 0); });
      L.forEach(function (e) {
        ctx.globalAlpha = e.alpha == null ? 1 : e.alpha; if (e.glow) g.glow(e.glow, 14); else ctx.shadowBlur = 0;
        var H = half(e);
        if (e.emoji) g.emoji(e.emoji, e.x, e.y, e.size || Math.max(H[0], H[1]) * 2, e.angle);
        else if (e.r != null) g.circle(e.x, e.y, e.r, e.color || '#e2e8f0');
        else if (e.angle) { ctx.save(); ctx.translate(e.x, e.y); ctx.rotate(e.angle); g.rect(-H[0], -H[1], H[0] * 2, H[1] * 2, e.color || '#e2e8f0', e.radius); ctx.restore(); }
        else g.rect(e.x - H[0], e.y - H[1], H[0] * 2, H[1] * 2, e.color || '#e2e8f0', e.radius);
        ctx.shadowBlur = 0;
        if (e.text != null) g.text(e.text, e.x, e.y, e.textSize || 16, e.textColor || '#fff');
        if (e.hp != null && e.maxHp) g.bar(e.x - H[0], e.y - H[1] - 8, H[0] * 2, 4, e.hp, e.maxHp, '#22c55e');
      });
      ctx.globalAlpha = 1;
    }
    function drawBg(dt) {
      if (!bgKind) return; var W2 = g.W, H2 = g.H, i;
      if (bgKind === 'stars' || bgKind === 'space') {
        if (bgKind === 'space') { var gr = ctx.createRadialGradient(W2 * .3, H2 * .2, 10, W2 * .5, H2 * .5, Math.max(W2, H2)); gr.addColorStop(0, bgA || '#1e1b4b'); gr.addColorStop(1, bgB || '#020617'); ctx.fillStyle = gr; ctx.fillRect(0, 0, W2, H2); }
        if (!bgDots.length) for (i = 0; i < 90; i++) bgDots.push({ x: Math.random() * W2, y: Math.random() * H2, s: Math.random() * 1.8 + .3, p: Math.random() * 6 });
        bgDots.forEach(function (d) { if (g.state === 'play') { d.y += d.s * 40 * dt; if (d.y > H2) { d.y = 0; d.x = Math.random() * W2; } } ctx.globalAlpha = .5 + .5 * Math.sin(g.frame * .05 + d.p); ctx.fillStyle = '#fff'; ctx.fillRect(d.x, d.y, d.s, d.s); });
        ctx.globalAlpha = 1;
      } else if (bgKind === 'grid') {
        ctx.fillStyle = bgB || '#0b1020'; ctx.fillRect(0, 0, W2, H2); ctx.strokeStyle = bgA || 'rgba(124,92,255,.35)'; ctx.lineWidth = 1; var off = (g.t * 40) % 40;
        for (i = -1; i < H2 / 40 + 1; i++) { ctx.beginPath(); ctx.moveTo(0, i * 40 + off); ctx.lineTo(W2, i * 40 + off); ctx.stroke(); }
        for (i = 0; i < W2 / 40 + 1; i++) { ctx.beginPath(); ctx.moveTo(i * 40, 0); ctx.lineTo(i * 40, H2); ctx.stroke(); }
      } else if (bgKind === 'sky' || bgKind === 'gradient' || bgKind === 'ocean' || bgKind === 'sunset') {
        var P = { sky: ['#38bdf8', '#e0f2fe'], ocean: ['#0c4a6e', '#0369a1'], sunset: ['#f97316', '#7c3aed'], gradient: ['#1e293b', '#0f172a'] }[bgKind];
        var lg = ctx.createLinearGradient(0, 0, 0, H2); lg.addColorStop(0, bgA || P[0]); lg.addColorStop(1, bgB || P[1]); ctx.fillStyle = lg; ctx.fillRect(0, 0, W2, H2);
        if (bgKind === 'sky' || bgKind === 'ocean') {
          if (!bgDots.length) for (i = 0; i < (bgKind === 'sky' ? 5 : 25); i++) bgDots.push({ x: Math.random() * W2, y: Math.random() * H2 * (bgKind === 'sky' ? .5 : 1), s: Math.random() * .6 + .4 });
          bgDots.forEach(function (d) {
            if (bgKind === 'sky') { d.x -= d.s * 15 * dt; if (d.x < -60) d.x = W2 + 60; ctx.globalAlpha = .9; g.emoji('☁️', d.x, d.y, 50 * d.s + 20); }
            else { d.y -= d.s * 30 * dt; if (d.y < -10) { d.y = H2 + 10; d.x = Math.random() * W2; } ctx.globalAlpha = .25; g.ring(d.x, d.y, d.s * 6, '#e0f2fe', 1.5); }
          }); ctx.globalAlpha = 1;
        }
      }
    }

    var touch = ('ontouchstart' in W) || (navigator.maxTouchPoints > 0);
    var overT = 0;
    W.__gami = { frames: 0, errors: [], state: 'menu', startedAt: -1, overAt: -1 };

    function resize() {
      dpr = Math.min(W.devicePixelRatio || 1, 2); var cw = innerWidth, ch = innerHeight;
      cv.width = Math.round(cw * dpr); cv.height = Math.round(ch * dpr);
      if (def.size) { var sw = def.size[0], sh = def.size[1]; scale = Math.min(cw / sw, ch / sh); ox = (cw - sw * scale) / 2; oy = (ch - sh * scale) / 2; g.W = sw; g.H = sh; }
      else { scale = 1; ox = oy = 0; g.W = cw; g.H = ch; }
      emo = {}; layoutPad();
      if (def.resize) safe(def.resize, 'resize');
    }
    // the g the game code gets: names small models invent are mapped to the real ones, and an invented
    // "do something" call (g.setup(), g.reset(), g.velocity(...)) does nothing instead of crashing the game
    var ALIAS = { controls: 'control', bg: 'background', setBackground: 'background', setBg: 'background', score_add: 'add', addScore: 'add', gameOver: 'over', end: 'over', lose: 'over',
      hit: 'onHit', onCollide: 'onHit', onCollision: 'onHit', collide: 'onHit', tap: 'onTap', onClick: 'onTap', click: 'onTap', interval: 'every', timer: 'every', repeat: 'every',
      wait: 'after', delay: 'after', timeout: 'after', create: 'spawn', add_entity: 'spawn', addEntity: 'spawn', make: 'spawn', fire: 'shoot', damage: 'hurt', loseLife: 'hurt', restart: 'restart' };
    var unknownSeen = {};
    var gp = typeof Proxy === 'function' ? new Proxy(g, { get: function (t, k) {
      if (k in t || typeof k !== 'string') return t[k];
      if (ALIAS[k] && typeof t[ALIAS[k]] === 'function') return t[ALIAS[k]];
      if (k === 'velocity' || k === 'setVelocity') return function (e, vx, vy) { if (e && typeof e === 'object') { e.vx = +vx || 0; e.vy = +vy || 0; } };
      if (k === 'get') return function (n) { return (t.vars || {})[n]; };
      if (k === 'set') return function (n, v) { t.vars = t.vars || {}; t.vars[n] = v; };
      if (/^(set|get|add|create|make|start|init|setup|reset|load|register|enable|disable|apply|play|stop|show|hide|move|update|draw|render|use|config)/.test(k)) {
        if (!unknownSeen[k]) { unknownSeen[k] = 1; (W.__gami.unknown = W.__gami.unknown || []).push('g.' + k); }
        return function () { };
      }
      return undefined;
    } }) : g;
    function safe(fn, where, a) { if (failed) return; try { return fn.call(def, gp, a); } catch (e) { report(e, where); } }

    /* input ---------------------------------------------------------- */
    function press(n) { n = String(n).toLowerCase(); if (!held[n]) pressed[n] = true; held[n] = true; }
    function release(n) { held[String(n).toLowerCase()] = false; }
    W.addEventListener('keydown', function (e) { var k = (e.key || '').toLowerCase(); if (KEYMAP[k] || k.indexOf('arrow') === 0 || k === ' ') e.preventDefault(); if (e.repeat) return; press(k); if (KEYMAP[k]) press(KEYMAP[k]); if (k === 'p' && g.state === 'play') paused = !paused; if ((g.state === 'menu' || (g.state === 'over' && overT > .6)) && (KEYMAP[k] === 'action')) start(); });
    W.addEventListener('keyup', function (e) { var k = (e.key || '').toLowerCase(); release(k); if (KEYMAP[k]) release(KEYMAP[k]); });
    function toLocal(cx, cy) { return { x: (cx - ox) / scale, y: (cy - oy) / scale }; }
    var sx = 0, sy = 0, st = 0, padDown = {}, stickId = null, stickO = null;
    function padHit(p) { for (var i = 0; i < pads.length; i++) { var b = pads[i]; if (Math.hypot(p.x - b.x, p.y - b.y) < b.r * 1.25) return b; } return null; }
    cv.addEventListener('pointerdown', function (e) {
      ac(); var p = { x: e.clientX, y: e.clientY }, L = toLocal(p.x, p.y); try { cv.setPointerCapture(e.pointerId); } catch (x) { }
      if (g.state !== 'play') { if (g.state === 'menu' || overT > .6) start(); return; }
      var b = padHit(p); if (b) { padDown[e.pointerId] = b.n; press(b.n); return; }
      if (def.controls === 'joystick' && p.x < innerWidth / 2) { stickId = e.pointerId; stickO = p; return; }
      g.mouse.x = L.x; g.mouse.y = L.y; g.mouse.down = true; sx = p.x; sy = p.y; st = performance.now(); taps.push({ x: L.x, y: L.y });
      if (def.controls !== 'swipe') press('action'); press('mouse');
    });
    cv.addEventListener('pointermove', function (e) {
      var L = toLocal(e.clientX, e.clientY); g.mouse.x = L.x; g.mouse.y = L.y;
      if (e.pointerId === stickId && stickO) { var dx = e.clientX - stickO.x, dy = e.clientY - stickO.y, m = Math.hypot(dx, dy), R = 50; if (m > R) { dx *= R / m; dy *= R / m; } g.stick.x = dx / R; g.stick.y = dy / R; dirFromStick(); }
      if (def.controls === 'swipe' && g.mouse.down) { var ddx = e.clientX - sx, ddy = e.clientY - sy; if (Math.hypot(ddx, ddy) > 28) { swipe(ddx, ddy); sx = e.clientX; sy = e.clientY; st = -1; } }
    });
    function up(e) {
      if (padDown[e.pointerId]) { release(padDown[e.pointerId]); delete padDown[e.pointerId]; return; }
      if (e.pointerId === stickId) { stickId = null; stickO = null; g.stick.x = g.stick.y = 0; ['left', 'right', 'up', 'down'].forEach(release); return; }
      if (def.controls === 'swipe' && g.mouse.down && st > 0) { var dx = e.clientX - sx, dy = e.clientY - sy; if (Math.hypot(dx, dy) > 24) swipe(dx, dy); else press('action'); }
      g.mouse.down = false; release('action'); release('mouse');
    }
    cv.addEventListener('pointerup', up); cv.addEventListener('pointercancel', up);
    function swipe(dx, dy) { var n = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? 'right' : 'left') : (dy > 0 ? 'down' : 'up'); press(n); setTimeout(function () { release(n); }, 90); }
    function dirFromStick() { var t = .35; (g.stick.x < -t ? press : release)('left'); (g.stick.x > t ? press : release)('right'); (g.stick.y < -t ? press : release)('up'); (g.stick.y > t ? press : release)('down'); }
    var paused = false;
    D.addEventListener('visibilitychange', function () { if (D.hidden && g.state === 'play') paused = true; });

    /* on-screen controls (touch devices) ---------------------------- */
    var pads = [];
    function layoutPad() {
      pads = []; if (!touch) return; var h = innerHeight, w = innerWidth, r = 30;
      if (def.controls === 'dpad') { var cx = 26 + r * 2.4, cy = h - 26 - r * 2.4; pads.push({ n: 'up', x: cx, y: cy - r * 1.9, r: r, l: '▲' }, { n: 'down', x: cx, y: cy + r * 1.9, r: r, l: '▼' }, { n: 'left', x: cx - r * 1.9, y: cy, r: r, l: '◀' }, { n: 'right', x: cx + r * 1.9, y: cy, r: r, l: '▶' }); pads.push({ n: 'action', x: w - 26 - r * 1.6, y: h - 26 - r * 2.2, r: r * 1.4, l: '●' }); }
      if (def.controls === 'joystick' || def.controls === 'buttons') pads.push({ n: 'action', x: w - 26 - r * 1.6, y: h - 26 - r * 2.2, r: r * 1.4, l: '●' });
      if (def.controls === 'buttons') pads.push({ n: 'left', x: 30 + r, y: h - 26 - r * 2.2, r: r * 1.2, l: '◀' }, { n: 'right', x: 30 + r * 4, y: h - 26 - r * 2.2, r: r * 1.2, l: '▶' });
    }
    function drawPads() {
      if (!pads.length || g.state !== 'play') return;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      pads.forEach(function (b) { ctx.globalAlpha = held[b.n] ? .5 : .25; ctx.fillStyle = '#fff'; ctx.beginPath(); ctx.arc(b.x, b.y, b.r, 0, 6.2832); ctx.fill(); ctx.globalAlpha = .9; ctx.fillStyle = '#0b1020'; ctx.font = '700 ' + (b.r * .8) + 'px sans-serif'; ctx.textAlign = 'center'; ctx.textBaseline = 'middle'; ctx.fillText(b.l, b.x, b.y + 1); });
      if (stickO) { ctx.globalAlpha = .25; ctx.fillStyle = '#fff'; ctx.beginPath(); ctx.arc(stickO.x, stickO.y, 50, 0, 6.2832); ctx.fill(); ctx.globalAlpha = .6; ctx.beginPath(); ctx.arc(stickO.x + g.stick.x * 50, stickO.y + g.stick.y * 50, 22, 0, 6.2832); ctx.fill(); }
      ctx.globalAlpha = 1;
    }

    /* flow ----------------------------------------------------------- */
    function start() {
      ac(); g.state = 'play'; g.score = 0; g.lives = def.lives || 1; g.level = 1; g.t = 0; g.newBest = false; g.msg = '';
      parts = []; floats = []; timers = []; held = {}; pressed = {}; paused = false;
      Object.keys(g).forEach(function (k) { if (Gami[k] === undefined && typeof g[k] === 'function') Gami[k] = g[k]; });   // Gami.spawn(...) works too
      ents = []; hitRules = []; bounceRules = []; tapRules = []; ctrls = []; taps = []; extraU = []; extraD = [];
      if (def.init) safe(def.init, 'init');
      if (W.__gami) { W.__gami.startedAt = 0; W.__gami.overAt = -1; }
    }
    function overlay(lines) {
      ctx.fillStyle = 'rgba(5,8,20,.62)'; ctx.fillRect(0, 0, g.W, g.H); if (he) ctx.direction = 'rtl';
      var y = g.H / 2 - (lines.length - 1) * 22;
      lines.forEach(function (l) { if (!l) { y += 22; return; } g.text(l[0], g.W / 2, y, l[1], l[2]); y += l[1] * 1.5; });
    }
    function hud() {
      if (def.hud === false) return;
      ctx.shadowBlur = 0; g.text(g.score, g.W / 2, 30, 28, HUD);
      if (g.best) { ctx.globalAlpha = .6; g.text(T.best + ' ' + g.best, g.W - 12, 22, 13, HUD, 'right'); ctx.globalAlpha = 1; }
      if ((def.lives || 1) > 1) g.text('❤'.repeat(Math.max(0, g.lives)), 12, 22, 16, '#f43f5e', 'left');
    }
    var last = 0, hardPause = false, idleN = 0;
    // the app pauses games in its chat while the model is writing (they would steal CPU from it)
    W.addEventListener('message', function (e) { var d = e.data || {}; if (d.gami === 'pause') hardPause = true; else if (d.gami === 'resume' && hardPause) { hardPause = false; last = 0; requestAnimationFrame(frame); } });
    function frame(now) {
      if (hardPause) return;
      requestAnimationFrame(frame);
      if (g.state !== 'play' && (idleN++ % 4)) return;   // menus and game-over screens: 15 fps is plenty
      var dt = Math.min(.05, (now - (last || now)) / 1000); last = now; if (failed) return;
      g.dt = dt; g.frame++; W.__gami.frames++; W.__gami.state = g.state; W.__gami.ents = ents.length; W.__gami.custom = !!(def.draw || def.update || extraU.length || extraD.length);
      if (g.state === 'play' && !paused) {
        g.t += dt; W.__gami.t = g.t; g.difficulty = 1 + g.t / 30;   // grows with time: use it for harder waves
        for (var i = timers.length - 1; i >= 0; i--) { var tm = timers[i]; tm.left -= dt; if (tm.left <= 0) { safe(tm.fn, 'timer'); if (tm.every) tm.left += tm.every; else timers.splice(i, 1); } }
        if (def.update) safe(def.update, 'update', dt);
        for (var u = 0; u < extraU.length && !failed; u++) safe(function () { extraU[u](g, dt); }, 'update');
        if (!failed && g.state === 'play') world(dt);
      }
      if (g.state === 'over') overT += dt;
      pressed = {};
      /* draw */
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0); ctx.globalAlpha = 1; ctx.shadowBlur = 0;
      ctx.fillStyle = def.bg || '#0b1020'; ctx.fillRect(0, 0, innerWidth, innerHeight);
      var sh = shakeA > .3 ? shakeA : 0; shakeA *= .88;
      ctx.setTransform(dpr * scale, 0, 0, dpr * scale, dpr * (ox + (sh ? (Math.random() - .5) * sh : 0)), dpr * (oy + (sh ? (Math.random() - .5) * sh : 0)));
      if (def.size) { ctx.save(); ctx.beginPath(); ctx.rect(0, 0, g.W, g.H); ctx.clip(); }
      drawBg(dt);
      if (def.draw) safe(def.draw, 'draw');
      for (var dd = 0; dd < extraD.length && !failed; dd++) safe(function () { extraD[dd](g); }, 'draw');
      ctx.globalAlpha = 1; ctx.shadowBlur = 0;
      drawEnts();
      for (var j = parts.length - 1; j >= 0; j--) { var p = parts[j]; p.life -= dt; if (p.life <= 0) { parts.splice(j, 1); continue; } p.x += p.vx * dt; p.y += p.vy * dt; p.vx *= .96; p.vy = p.vy * .96 + 300 * dt; ctx.globalAlpha = Math.max(0, p.life / p.max); ctx.fillStyle = p.c; ctx.fillRect(p.x - p.s / 2, p.y - p.s / 2, p.s, p.s); }
      for (var k = floats.length - 1; k >= 0; k--) { var f = floats[k]; f.life -= dt; if (f.life <= 0) { floats.splice(k, 1); continue; } f.y -= 40 * dt; ctx.globalAlpha = f.life; g.text(f.s, f.x, f.y, 18, f.c); }
      ctx.globalAlpha = 1;
      if (flashA > .01) { ctx.globalAlpha = flashA; ctx.fillStyle = flashC; ctx.fillRect(0, 0, g.W, g.H); flashA *= .85; ctx.globalAlpha = 1; }
      if (g.state === 'play') hud();
      if (g.state === 'menu' && def.menu !== false) overlay([[title, Math.min(52, g.W / 9), '#fff'], def.hint ? [def.hint, 15, 'rgba(255,255,255,.75)'] : null, null, [touch ? T.tap : T.key, 18, '#facc15'], g.best ? [T.best + ' ' + g.best, 14, 'rgba(255,255,255,.6)'] : null]);
      if (g.state === 'over') overlay([[g.msg, Math.min(46, g.W / 9), g.won ? '#22c55e' : '#f43f5e'], [T.score + ' ' + g.score + (g.newBest ? '  ' + T.nb : ''), 20, '#fff'], [T.best + ' ' + g.best, 14, 'rgba(255,255,255,.6)'], null, overT > .6 ? [T.again, 17, '#facc15'] : ['', 17, '#000']]);
      if (paused && g.state === 'play') overlay([[T.paused, 40, '#fff'], [T.resume, 15, 'rgba(255,255,255,.7)']]);
      ctx.direction = 'inherit';
      if (def.size) ctx.restore();
      drawPads();
    }
    W.addEventListener('resize', resize);
    resize();
    if (def.init) safe(def.init, 'init');
    if (def.menu !== false) { hitRules = []; tapRules = []; ctrls.length = ctrls.length; }
    if (def.menu === false) start();
    cv.addEventListener('click', function () { if (paused) paused = false; });
    requestAnimationFrame(frame);
    return g;
  };

  W.addEventListener('error', function (e) { if (W.__gami) W.__gami.errors.push(e.message); });
})();
