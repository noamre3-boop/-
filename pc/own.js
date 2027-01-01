/* OpenGI: the window around the talk. The talk itself is a page that the model writes (harness/screen.html) and lives in a closed frame. */
const KEY = location.hash.slice(1), $ = i => document.getElementById(i), all = q => document.querySelectorAll(q), H = document.documentElement, B = document.body;
const n = (k, ...a) => fetch('/n/' + k, { method: 'POST', headers: { 'X-Key': KEY }, body: JSON.stringify(a) }).then(r => r.text());
const js = (k, ...a) => n(k, ...a).then(t => { try { return JSON.parse(t); } catch (e) { return {}; } });
const el = (tag, cls, t) => { const e = document.createElement(tag); if (cls) e.className = cls; if (t != null) e.textContent = t; return e; };
let on = false, talk = [], chatId = '', waiting = 0, tiles = {}, buf = '', drawn = 0, inject = '', steps = [], where = 'chat', shutByUser = false;

/* ---- the frame of the talk: it has no way out but the messages. It gets the font, and glass() ---- */
const SAFE = `<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; media-src data: blob:; form-action 'none'">`;
const wrap = h => /<head[^>]*>/i.test(h) ? h.replace(/<head[^>]*>/i, m => m + SAFE + inject) : SAFE + inject + h;
const tell = d => $('live').contentWindow.postMessage(d, '*');
const room = () => tell({ room: { top: B.classList.contains('bare') ? 34 : 0, end: B.classList.contains('slim') ? 76 : 282, start: $('panel').hidden || $('panel').classList.contains('wide') ? 0 : $('panel').offsetWidth + 10 } });
const panes = {};
const screen1 = h => { if (!h) return; for (const k in panes) { unglass(panes[k]); panes[k].remove(); delete panes[k]; } $('draft').hidden = true; $('live').srcdoc = wrap(h); };
$('live').onload = () => { room(); tell({ dark: H.classList.contains('dark') }); tell({ history: talk, waiting }); };
const b64 = async u => { const b = new Uint8Array(await (await fetch(u)).arrayBuffer()); let t = ''; for (let i = 0; i < b.length; i += 8000) t += String.fromCharCode(...b.subarray(i, i + 8000)); return btoa(t); };
/* glass() inside the frame: it tells where its panes are, picture by picture while they move, and the glass is drawn out here */
const SHIM = `(()=>{let k=0,until=0,going=false;const P=[],tell=()=>{let moved=false;for(const q of P){if(!q.el.isConnected)continue;const r=q.el.getBoundingClientRect(),t=[r.x,r.y,r.width,r.height,parseFloat(getComputedStyle(q.el).borderTopLeftRadius)||0].map(v=>Math.round(v*4)/4).join();if(t!=q.was){q.was=t;moved=true;parent.postMessage({pane:{id:q.id,at:t.split(',').map(Number),o:q.o}},'*')}}return moved};
const loop=()=>{if(tell())until=Math.max(until,performance.now()+300);if(performance.now()<until)requestAnimationFrame(loop);else going=false},wake=(ms=900)=>{until=Math.max(until,performance.now()+ms);if(!going){going=true;requestAnimationFrame(loop)}};
window.glass=(el,o)=>{if(!el||el._g)return;const q={el,id:'p'+ ++k,o:o||{},was:''};el._g=q.id;P.push(q);new ResizeObserver(()=>wake(300)).observe(el);wake(1500);for(const [e,v] of [['pointerenter',3],['pointerdown',-4],['input',.6]])el.addEventListener(e,()=>parent.postMessage({ripple:q.id,by:v},'*'))};
window.ripple=(el,v)=>el&&el._g&&parent.postMessage({ripple:el._g,by:v||3},'*');addEventListener('message',()=>wake(600));addEventListener('resize',()=>wake());for(const e of ['transitionrun','animationstart'])addEventListener(e,()=>wake(),true);
let h=null;addEventListener('pointermove',e=>{if(!h)requestAnimationFrame(()=>{parent.postMessage({hand:h},'*');h=null});h=[e.clientX,e.clientY]});addEventListener('pointerdown',e=>parent.postMessage({drop:[e.clientX,e.clientY]},'*'))})()`;
const gifts = async () => { let s = ''; for (const w of [400, 700]) for (const [k, r] of [['hebrew', 'U+0590-05FF,U+20AA'], ['latin', 'U+0000-02FF,U+2000-206F']]) try { s += `@font-face{font-family:Plex;font-weight:${w};unicode-range:${r};src:url(data:font/woff2;base64,${await b64(`fonts/ibm-plex-sans-hebrew-${k}-${w}-normal.woff2`)})}`; } catch (e) {} inject = `<style>${s}</style><script>${SHIM}<\/script>`; };
const pane1 = p => { let g = panes[p.id]; if (!g) { g = panes[p.id] = el('div'); $('pads').append(g); } const [x, y, w, h, r] = p.at; g.style.cssText = `left:${x}px;top:${y}px;width:${w}px;height:${h}px;border-radius:${r}px`; glass(g, { ...p.o, off: () => where != 'chat' }); };

/* ---- light and dark ---- */
const theme = v => { H.classList.toggle('dark', v); tell({ dark: v }); return Scene.dark(v); };
$('sun').onclick = () => { const v = !H.classList.contains('dark'), q = $('sun').getBoundingClientRect(); H.style.setProperty('--sx', q.x + 16 + 'px'); H.style.setProperty('--sy', q.y + 16 + 'px'); document.startViewTransition ? document.startViewTransition(() => theme(v)) : theme(v); n('ownDark', v); };

/* ---- places ---- */
const mark = () => { const b = document.querySelector(`.nav[data-v=${where}]`); if (!b) return; $('mark').style.setProperty('--y', b.offsetTop + 'px'); $('mark').style.height = b.offsetHeight + 'px'; $('mark').style.opacity = 1; };
const calm = () => { Scene.calm(on || waiting > 0); Scene.veil(where != 'chat' ? .45 : talk.length ? .8 : 0); };
const go = v => { where = v; all('[data-v]').forEach(b => b.setAttribute('aria-current', b.dataset.v == v)); mark(); for (const m of all('main')) m.hidden = m.id != v; B.classList.toggle('chatting', v == 'chat'); $('live').style.visibility = v == 'chat' ? '' : 'hidden'; calm(); ripple($('side'), 5); if (v == 'road') road(true); if (v == 'pics') gallery(); if (v == 'lab') requestAnimationFrame(fit); };
all('[data-v]').forEach(b => b.onclick = () => go(b.dataset.v)); $('pulse').onclick = () => go('lab');
const tab = p => { all('#panel [data-p]').forEach(b => b.setAttribute('aria-selected', b.dataset.p == p)); for (const d of all('.pane')) d.hidden = d.id != p; if (p == 'files') files(); };
const panel = (v, p) => { if (p) tab(p); if ($('panel').hidden == !v) return; $('panel').hidden = !v; if (v) setTimeout(() => ripple($('panel'), 6), 60); B.classList.toggle('open', v); room(); setTimeout(fit, 480); };
all('#panel [data-p]').forEach(b => b.onclick = () => tab(b.dataset.p));
all('[data-open]').forEach(b => b.onclick = () => { const p = b.dataset.open, open = !$('panel').hidden && !$(p).hidden; shutByUser = open; panel(!open, open ? null : p); });
$('off').onclick = () => { shutByUser = true; panel(false); };
const slim = v => { B.classList.toggle('slim', v); room(); ripple($('side'), 6); requestAnimationFrame(mark); setTimeout(fit, 480); };
$('fold').onclick = () => { const v = !B.classList.contains('slim'); slim(v); n('ownSlim', v); }; $('wide').onclick = () => { $('panel').classList.toggle('wide'); room(); };
/* what depends on how much room there is */
const fit = () => { if (where == 'pics') page(); if (where == 'road') climb(); };
let fitting; onresize = () => { room(); mark(); clearTimeout(fitting); fitting = setTimeout(fit, 120); };
const say = (t, undo, late) => { clearTimeout(say.t); if (say.late) { say.late(); say.late = null; } const [s, b] = $('note').children; s.textContent = t; b.hidden = !undo; say.late = late || null; b.onclick = () => { say.late = null; $('note').hidden = true; undo(); }; $('note').hidden = false; say.t = setTimeout(() => { $('note').hidden = true; if (say.late) { say.late(); say.late = null; } }, 6000); };
const open1 = f => { const v = $('view'); v.replaceChildren(); $('what').textContent = f.name; if (f.kind == 'page' && /^http:\/\/127\.0\.0\.1:\d+\//.test(f.url || '')) { const i = el('iframe'); i.title = f.name; i.allow = 'fullscreen; autoplay'; i.src = f.url; v.append(i); i.focus(); } else if (/^data:image\//.test(f.data || '')) { const i = el('img'); i.src = f.data; i.alt = f.name; v.append(i); } else { n('folder'); return; } $('stand').hidden = false; };
$('shut').onclick = () => { $('stand').hidden = true; $('view').replaceChildren(); }; $('full').onclick = () => $('view').requestFullscreen();
onkeydown = e => { if (e.key == 'Escape' && !$('stand').hidden) return $('shut').click(); const d = { ArrowRight: -1, ArrowLeft: 1 }[e.key]; if (d && where == 'road') pickBy(d); if (d && where == 'pics') turn(d); };

/* ---- talks ---- */
const chats = async () => { const l = await js('ownChats'); $('chats').replaceChildren(...(Array.isArray(l) ? l : []).map(c => { const b = el('button', 'nav'), x = el('i', '', '✕'); x.title = 'למחוק'; b.append(el('span', '', c.t || 'שיחה'), x); b.setAttribute('aria-current', c.id == chatId); b.onclick = async e => { if (e.target == x) { await n('ownDrop', c.id); if (c.id == chatId) $('fresh').click(); return chats(); } if (waiting) return say('הוא באמצע תשובה'); const o = await js('ownOpen', c.id); chatId = c.id; talk = o.talk || []; go('chat'); tell({ history: talk, waiting }); chats(); }; return b; })); };
const keep = () => { if (!talk.length) return; if (!chatId) chatId = '' + Date.now(); n('ownSave', chatId, (talk.find(x => x.me) || talk[0]).t, talk.map(x => ({ me: x.me, t: x.t, ms: x.ms, files: (x.files || []).map(f => ({ name: f.name, kind: f.kind == 'picture' ? 'file' : f.kind, url: f.url })) }))).then(chats); };
$('fresh').onclick = () => { if (waiting) return say('הוא באמצע תשובה'); talk = []; chatId = ''; n('ownNew'); go('chat'); tell({ history: talk, waiting }); chats(); };

/* ---- how fast it writes. The engine writes in bursts, so what is shown is the speed of the last seconds of writing ---- */
let speed = 0, lastN = 0, lastAt = 0; const wave = []; let steady = 0;
const pace = (v, k) => {
  const now = performance.now(), dt = (now - lastAt) / 1000, same = k > lastN && dt < 3; const inst = same ? (k - lastN) / Math.max(.05, dt) : v; lastN = k || 0; lastAt = now;
  if (!same && speed) return; speed = speed ? speed + (inst - speed) * (1 - Math.exp(-(same ? dt : .4) / 7)) : v; count($('tv'), speed); count($('pv'), speed);
};
/* numbers that run to where they go */
const running = new Map(); const count = (e, to) => { if (!Number.isFinite(to)) return; const r = running.get(e); running.set(e, { now: r ? r.now : parseFloat(e.textContent) || 0, to }); };
const plot = (c, dt) => { if (!c.offsetParent) return; const k = Math.min(devicePixelRatio, 2), W = Math.round(c.clientWidth * k), Hh = Math.round(c.clientHeight * k); if (c.width != W || c.height != Hh) { c.width = W; c.height = Hh; c._s = null; } const g = c.getContext('2d'); g.clearRect(0, 0, W, Hh); if (wave.length < 3) return;
  const top = plot.top = (plot.top || 30) + (Math.max(20, ...wave.map(p => p.v)) * 1.2 - (plot.top || 30)) * Math.min(1, dt * 3), T = 45, x = p => W - (steady - p.t) / T * W, y = p => Hh - 2 * k - p.v / top * (Hh - 6 * k); if (!c._s) { c._s = g.createLinearGradient(0, 0, W, 0); c._s.addColorStop(0, '#0a3cff'); c._s.addColorStop(.55, '#18a8f5'); c._s.addColorStop(1, '#a31fb0'); }
  g.beginPath(); g.moveTo(x(wave[0]), y(wave[0])); for (let i = 1; i < wave.length - 1; i++) { const a = wave[i], b = wave[i + 1]; g.quadraticCurveTo(x(a), y(a), (x(a) + x(b)) / 2, (y(a) + y(b)) / 2); } const e = wave.at(-1); g.lineTo(W, y(e)); g.strokeStyle = c._s; g.lineWidth = 2.2 * k; g.lineJoin = 'round'; g.stroke(); g.lineTo(W, Hh); g.lineTo(x(wave[0]), Hh); g.globalAlpha = .16; g.fillStyle = c._s; g.fill(); g.globalAlpha = 1; };
const meter = d => { for (const [k, id, u] of [['gu', 'm_gu', '%'], ['gm', 'm_gm', ' GB'], ['cpu', 'm_cpu', '%'], ['gt', 'm_gt', '°'], ['ram', 'm_ram', ' GB']]) if (d[k] != null) $(id).textContent = d[k] + u; };
const stage = t => { $('stage').textContent = t; $('ps').textContent = t || (on ? 'לומד' : 'מוכן'); };

/* ---- what he can do ---- */
const AREAS = { talk: 'שיחה וזיכרון', numbers: 'חישובים', files: 'קבצים', documents: 'מסמכים', pictures: 'תמונות', web: 'אינטרנט', thinking: 'חשיבה מקצועית', build: 'משחקים ודפים', code: 'קוד' }, SAYS = { pass: 'עובר', fail: 'עוד לא עובר', now: 'נבדק עכשיו', none: 'עוד לא נבדק' }, HUE = { talk: 158, numbers: 205, files: 42, documents: 26, pictures: 325, web: 225, thinking: 268, build: 14, code: 180 };
const areas = () => { $('areas').replaceChildren(...Object.keys(AREAS).map(k => { const a = el('div', 'area'), h = el('h3', '', AREAS[k]); a.dataset.a = k; a.style.setProperty('--hue', `hsl(${HUE[k]} 72% 46%)`); h.append(el('span')); a.append(h, el('div', 'tiles')); a.onpointerenter = () => mind.focus = k; a.onpointerleave = () => mind.focus = ''; return a; })); };
const add = t => { const a = document.querySelector(`[data-a=${t.area}]`); if (!a) return; const x = el('span', 'tile none' + (t.own ? ' own' : '')); x.dataset.area = t.area; x.dataset.t = t.t; tiles[t.id] = x; a.lastChild.append(x); cell(t.id, t.how || 'none'); };
const cell = (id, how) => { const c = tiles[id]; if (!c) return; c.classList.remove('pass', 'fail', 'now', 'none'); c.classList.add(how); c.title = c.dataset.t + ': ' + SAYS[how]; if (c.dataset.h != how && mind.p[id]) { if (how == 'now') spark(id, 7); else if (how == 'pass') spark(id, 16); } c.dataset.h = how; const l = Object.values(tiles), ok = x => x.dataset.h == 'pass', any = l.some(x => /pass|fail/.test(x.dataset.h)); $('num').textContent = $('nScore').textContent = any ? l.filter(ok).length + ' / ' + l.length : l.length; const a = c.closest('.area'), t = a ? [...a.querySelectorAll('.tile')] : []; if (a) a.querySelector('h3 span').textContent = t.filter(ok).length + ' / ' + t.length; };
const clock = t => new Date(t || Date.now()).toLocaleTimeString('he', { hour: '2-digit', minute: '2-digit' });
const line = (t, c) => { const d = $('log'), p = el('p'), s = el('span', c, t); s.dir = 'auto'; s.title = t; d.querySelector('.none')?.remove(); p.append(el('time', '', clock()), s); d.prepend(p); while (d.children.length > 30) d.lastChild.remove(); };
const files = async () => { const o = await js('freeFiles'), b = el('button', 'nav', 'לפתוח את התיקייה במחשב'); b.style.direction = 'rtl'; b.onclick = () => n('freeOpen'); $('files').replaceChildren(b, ...(o.files || []).map(f => { const x = el('button', 'nav', f.n); x.append(el('b', '', f.b < 1000 ? f.b + ' B' : Math.round(f.b / 1000) + ' KB')); x.onclick = async () => { const t = await n('freeFile', f.n); tab('code'); head(f.n, ''); paint(t.split('\n').map(t => ['', t])); }; return x; })); };

/* ---- the mind: every point is something he can do, or not yet ---- */
const mind = { p: {}, sparks: [], t: 0, focus: '', at: null, over: null };
const wire = () => { const keys = Object.keys(AREAS).filter(k => Object.keys(tiles).some(i => tiles[i].dataset.area == k)), old = mind.p; mind.p = {}; keys.forEach((k, a) => { const ids = Object.keys(tiles).filter(i => tiles[i].dataset.area == k), t = a / keys.length * Math.PI * 2 - 1.15, s = Math.min(1, 62 / (15 * Math.sqrt(ids.length))); ids.forEach((id, i) => { const g = i * 2.4 + a, d = ids.length == 1 ? 0 : (11 + 15 * Math.sqrt(i)) * s; mind.p[id] = { id, k, c: Math.cos(t), s: Math.sin(t), dx: Math.cos(g) * d, dy: Math.sin(g) * d, on: old[id] ? old[id].on : 0, lit: 1, seed: i * 1.7 + a, size: Math.max(.6, s) }; }); }); };
const spark = (id, k = 9) => { const to = mind.p[id]; if (!to) return; const l = Object.values(mind.p).filter(q => q != to); for (let i = 0; i < k && l.length; i++) mind.sparks.push({ f: l[Math.random() * l.length | 0], to, t: -Math.random() * .7 }); };
/* a soft light, painted once for each colour: a shadow drawn anew for every point would cost the whole picture */
const lights = {}; const light = (hue, d) => { const key = hue + (d ? 'd' : ''); if (lights[key]) return lights[key]; const c = document.createElement('canvas'); c.width = c.height = 64; const g = c.getContext('2d'), r = g.createRadialGradient(32, 32, 0, 32, 32, 32), h = `hsl(${hue} ${d ? 92 : 80}% ${d ? 66 : 48}% / `; r.addColorStop(0, h + '.75)'); r.addColorStop(.3, h + '.28)'); r.addColorStop(1, h + '0)'); g.fillStyle = r; g.fillRect(0, 0, 64, 64); return lights[key] = c; };
$('brain').onpointermove = e => mind.at = [e.offsetX, e.offsetY]; $('brain').onpointerleave = () => mind.at = null;
const think = dt => {
  const c = $('brain'); if (!c.offsetParent) return; mind.t += dt; const k = Math.min(devicePixelRatio, 2), w = c.clientWidth, h = c.clientHeight, W = Math.round(w * k), Hh = Math.round(h * k); if (c.width != W || c.height != Hh) { c.width = W; c.height = Hh; } const g = c.getContext('2d'), d = H.classList.contains('dark'), P = Object.values(mind.p), ease = Math.min(1, dt * 5); g.setTransform(k, 0, 0, k, 0, 0); g.clearRect(0, 0, w, h);
  const mx = w / 2, my = h * .55, rx = Math.min(w * .37, h * .95), ry = h * .31, tight = Math.min(1, h / 420), col = (q, a) => `hsl(${HUE[q.k]} ${d ? 90 : 76}% ${d ? 68 : 42}% / ${a * q.lit})`; let over = null, best = 20;
  for (const q of P) { q.x = mx + q.c * rx + q.dx * tight + Math.sin(mind.t * .7 + q.seed) * 4; q.y = my + q.s * ry + q.dy * tight + Math.cos(mind.t * .6 + q.seed * 1.3) * 4; const how = tiles[q.id]?.dataset.h; q.now = how == 'now'; q.on += (({ pass: 1, now: .8, fail: .22 }[how] ?? .1) - q.on) * ease; q.lit += ((mind.focus && mind.focus != q.k ? .2 : 1) - q.lit) * ease; if (mind.at) { const l = Math.hypot(q.x - mind.at[0], q.y - mind.at[1]); if (l < best) { best = l; over = q; } } }
  g.lineCap = 'round'; for (const q of P) { g.beginPath(); g.moveTo(q.x, q.y); g.quadraticCurveTo((q.x + mx) / 2 + (q.y - my) * .22, (q.y + my) / 2 - (q.x - mx) * .22, mx, my); g.strokeStyle = col(q, q == over ? .9 : .1 + q.on * .32); g.lineWidth = .7 + q.on * 1.1 + (q == over ? 1 : 0); g.stroke(); }
  for (let i = 0; i < P.length; i++) for (let j = i + 1; j < P.length && j < i + 7; j++) if (P[i].k == P[j].k) { g.beginPath(); g.moveTo(P[i].x, P[i].y); g.lineTo(P[j].x, P[j].y); g.strokeStyle = col(P[i], .1 + Math.min(P[i].on, P[j].on) * .3); g.lineWidth = .9; g.stroke(); }
  mind.sparks = mind.sparks.filter(z => (z.t += dt * .95) < 1); for (const z of mind.sparks) { if (z.t < 0) continue; for (let b = 0; b < 4; b++) { const t = Math.max(0, z.t - b * .022), u = 1 - t, x = u * u * z.f.x + 2 * u * t * mx + t * t * z.to.x, y = u * u * z.f.y + 2 * u * t * my + t * t * z.to.y, s = 20 - b * 4; g.globalAlpha = 1 - b * .24; g.drawImage(light(HUE[z.to.k], d), x - s / 2, y - s / 2, s, s); if (!b) { g.beginPath(); g.arc(x, y, 2.3, 0, 7); g.fillStyle = col(z.to, 1); g.fill(); } } g.globalAlpha = 1; }
  const beat = on ? 1 + Math.sin(mind.t * 3) * .08 : 1 + Math.sin(mind.t) * .02, share = P.length ? P.filter(q => q.on > .9).length / P.length : 0, R = (20 + 26 * share) * beat * tight, o = g.createRadialGradient(mx - R * .3, my - R * .35, 1, mx, my, R * 1.7); o.addColorStop(0, '#fff'); o.addColorStop(.25, d ? '#9cc9ff' : '#5aa9ff'); o.addColorStop(.5, d ? 'rgb(140 90 255 / .6)' : 'rgb(110 80 235 / .55)'); o.addColorStop(1, 'rgb(120 90 255 / 0)'); g.fillStyle = o; g.beginPath(); g.arc(mx, my, R * 1.7, 0, 7); g.fill();
  const near = {}; for (const q of P) { const r = (3.2 + q.on * 4.3) * q.size * (q.now ? 1.35 + Math.sin(mind.t * 8) * .3 : q == over ? 1.4 : 1); if (q.on > .4) { const s = r * 5.4; g.globalAlpha = q.on * q.lit; g.drawImage(light(HUE[q.k], d), q.x - s / 2, q.y - s / 2, s, s); g.globalAlpha = 1; } g.beginPath(); g.arc(q.x, q.y, r, 0, 7); g.fillStyle = col(q, .25 + q.on * .75); g.fill(); if (q.on < .5) { g.strokeStyle = col(q, .8); g.lineWidth = 1.1; g.stroke(); } const s = near[q.k] = near[q.k] || { x: 0, n: 0, y: 1e9, b: 0, q }; s.x += q.x; s.n++; s.y = Math.min(s.y, q.y); s.b = Math.max(s.b, q.y); }
  g.textAlign = 'center'; g.font = '13.5px Plex, sans-serif'; const ink = d ? '#f3f5fc' : '#0f1626'; for (const s of Object.values(near)) { g.globalAlpha = s.q.lit; g.fillStyle = ink; g.fillText(AREAS[s.q.k], s.x / s.n, s.q.s > .05 ? Math.min(h - 8, s.b + 23) : s.y - 13); } g.globalAlpha = 1;
  if (over) { const t = tiles[over.id].dataset.t + ': ' + SAYS[tiles[over.id].dataset.h], l = g.measureText(t).width + 24, x = Math.max(l / 2 + 6, Math.min(w - l / 2 - 6, over.x)), y = Math.max(22, over.y - 30); g.fillStyle = ink; g.beginPath(); g.roundRect(x - l / 2, y - 14, l, 28, 14); g.fill(); g.fillStyle = d ? '#0b0f1e' : '#fff'; g.fillText(t, x, y + 5); }
};

/* ---- his thoughts, letter after letter, rising as they grow ---- */
const thoughts = { full: '', wait: '', lift: 0, tall: 0 };
const muses = t => { if (!thoughts.full && !thoughts.wait) $('mind').firstElementChild.textContent = ''; thoughts.wait += t; };
const muse = dt => { const p = $('mind').firstElementChild; if (thoughts.wait) { const k = Math.ceil(thoughts.wait.length * Math.min(1, dt * 5) + .5); thoughts.full = (thoughts.full + thoughts.wait.slice(0, k)).slice(-2600); thoughts.wait = thoughts.wait.slice(k); if (p.offsetParent) { const was = p.offsetHeight; p.textContent = thoughts.full; const now = p.offsetHeight; if (now > was) thoughts.lift = Math.min(80, thoughts.lift + now - was); } } if (thoughts.lift > .1) { thoughts.lift *= Math.exp(-dt * 8); p.style.transform = `translateY(${thoughts.lift}px)`; } else if (thoughts.lift) { thoughts.lift = 0; p.style.transform = ''; } };

/* ---- one clock for everything that moves ---- */
let sampled = 0, told = 0;
Scene.each = (dt, now) => {
  const writing = now - lastAt < 1500; if (writing || steady < 1) steady += dt; if (writing && steady - sampled > .25) { sampled = steady; wave.push({ t: steady, v: speed }); while (wave.length > 190) wave.shift(); }
  for (const [e, r] of running) { r.now += (r.to - r.now) * Math.min(1, dt * 6); if (Math.abs(r.to - r.now) < .3) { r.now = r.to; running.delete(e); } const t = '' + Math.round(r.now); if (e.textContent != t) e.textContent = t; }
  if (writing || running.size || plot.again) { plot($('wave1'), dt); plot($('wave2'), dt); } think(dt); muse(dt); if (now - told > 500) { told = now; $('m_fps').textContent = Scene.fps() + ' FPS'; }
};

/* ---- the browser he uses: the page, the mouse, and where he was ---- */
const web = (s, live) => { const q = $('shot'), i = q.querySelector('img') || q.insertBefore(el('img'), $('cur')); i.src = s.img; i.alt = s.title || ''; $('url').textContent = s.url; $('does').textContent = s.t; const c = $('cur'); c.removeAttribute('hidden'); const x = s.x * q.clientWidth, y = s.y * q.clientHeight; c.style.transform = `translate(${x}px, ${y}px)`; q.querySelector('.ring')?.remove(); if (s.press) { const r = el('i', 'ring'); r.style.left = x + 'px'; r.style.top = y + 'px'; q.append(r); } if (!live) return; steps.push(s); steps = steps.slice(-40); const b = el('button'), t = el('img'); t.src = s.img; t.alt = s.t; b.title = s.t; b.append(t); b.onclick = () => { all('#trail button').forEach(x => x.setAttribute('aria-current', x == b)); web(s); }; $('trail').append(b); while ($('trail').children.length > 40) $('trail').firstChild.remove(); all('#trail button').forEach(x => x.setAttribute('aria-current', x == b)); $('trail').scrollTo({ left: -1e6, behavior: 'smooth' }); if (!shutByUser) panel(true, 'web'); };

/* ---- the whole way he came: a climb of points, and the one that is chosen ---- */
let way = [], first = 0, pick = -1, roadKey = '';
const road = async force => { const s = await js('freeNow'), h = (s.history || []).slice(-60), key = h.map(x => x.ts).join(); if (!force && key == roadKey) return; const at = pick < 0 || pick == way.length - 1 ? -1 : pick; roadKey = key; way = h; first = Math.round(s.first / 5) || 0; pick = at < 0 ? h.length - 1 : Math.min(at, h.length - 1); climb(); choose(pick); };
const worth = v => v.score ?? (v.b >= 0 && v.all ? Math.round(v.b / v.all * 100) : null);
const climb = () => {
  const c = $('chart'); if (!way.length) return c.replaceChildren(el('p', 'none', 'כשהוא יסיים למדוד את עצמו תופיע כאן נקודת ההתחלה, ואחריה כל גרסה.')); const ok = way.filter(v => v.ok && worth(v) != null), l = ok.at(-1);
  c.replaceChildren(el('h2', 't', l ? `ציון ${worth(l)} מ-100, ${l.b >= 0 ? l.b + ' מתוך ' + l.all + ' מבחנים עוברים' : ''}` : 'ההתקדמות שלו')); const W = Math.max(300, c.clientWidth - 40), T = Math.max(90, c.clientHeight - 66), x = i => way.length == 1 ? W / 2 : 26 + i * (W - 52) / (way.length - 1); let last = ok.length ? worth(ok[0]) : 0; const y = way.map(v => { const w = v.ok ? worth(v) : null; if (w != null) last = w; return T - 16 - last / 100 * (T - 34); });
  const line = way.map((v, i) => [x(i), y[i], v.ok]).filter(p => p[2]); let d = ''; line.forEach((p, i) => d += i ? `C${(line[i - 1][0] + p[0]) / 2} ${line[i - 1][1]} ${(line[i - 1][0] + p[0]) / 2} ${p[1]} ${p[0]} ${p[1]}` : `M${p[0]} ${p[1]}`);
  const s = el('div'); s.innerHTML = `<svg id="climb" viewBox="0 0 ${W} ${T}"><defs><linearGradient id="lg" gradientUnits="userSpaceOnUse" x1="0" x2="${W}"><stop stop-color="#0a3cff"/><stop offset=".55" stop-color="#18a8f5"/><stop offset="1" stop-color="#a31fb0"/></linearGradient></defs>${[25, 50, 75, 100].map(v => `<path d="M0 ${T - 16 - v / 100 * (T - 34)}H${W}" stroke="currentColor" opacity=".09" style="animation:none"/>`).join('')}<path d="${d}" fill="none" stroke="url(#lg)" stroke-width="3" stroke-linecap="round" pathLength="1"/>${way.map((v, i) => `<circle class="dot" data-i="${i}" cx="${x(i)}" cy="${v.ok ? y[i] : Math.min(T - 8, y[i] + 20)}" r="${v.ok ? 6 : 4}" fill="${v.ok ? 'url(#lg)' : 'none'}" stroke="${v.ok ? 'none' : 'currentColor'}" stroke-opacity=".5"/>`).join('')}</svg>`;
  const g = s.firstChild; g.onclick = e => { const i = e.target.dataset?.i; if (i != null) choose(+i); }; c.append(g); all('#climb .dot').forEach(q => q.classList.toggle('pick', +q.dataset.i == pick));
};
const pickBy = d => { if (way.length) choose(Math.max(0, Math.min(way.length - 1, pick + d))); };
const fact = (b, t) => { const d = el('div'); d.append(el('b', '', b), el('span', '', t)); return d; };
const choose = async i => {
  pick = i; const v = way[i], o = $('one'); $('older').disabled = i <= 0; $('newer').disabled = i >= way.length - 1; all('#climb .dot').forEach(q => q.classList.toggle('pick', +q.dataset.i == i)); if (!v) return o.replaceChildren(el('p', 'none', 'עוד אין גרסאות. ב-AGI, "להתחיל ללמוד" מתחיל את המסע.'));
  const a = el('div'), b = el('div'), f = el('div', 'facts'), k = el('div', 'chips'); a.append(el('h3', '', v.t), el('p', 'none', v.ok ? `גרסה ${v.v}, ${clock(v.ts)}` : `ניסיון שנשבר, ${clock(v.ts)}. הוא חזר אחורה` + ((v.lost || []).length ? ': ' + v.lost.join(', ') : ''))); if (v.ok) { if (worth(v) != null) f.append(fact(worth(v), 'ציון')); if (v.b >= 0) f.append(fact(`${v.b} / ${v.all}`, 'מבחנים עוברים')); if (v.sec) f.append(fact(Math.round(v.sec), 'שניות למשימה')); a.append(f); } if ((v.gained || []).length) a.append(el('p', 'good', 'חדש שעובר: ' + v.gained.join(', ')));
  const look = async (q, x) => { k.querySelectorAll('button').forEach(z => z.setAttribute('aria-pressed', z == x)); const r = await js('freeDiff', v.v, q.n), l = diff(r.was || '', r.t || ''), at = Math.max(0, l.findIndex(z => z[0]) - 2), p = el('pre'); if (pick != i) return; p.append(...l.slice(at, at + 30).map(z => code1(z[0], z[1]))); p.onclick = () => { paint(l); head(q.n, 'גרסה ' + v.v); shutByUser = false; panel(true, 'code'); }; p.title = 'לראות את כל הקובץ'; b.replaceChildren(p); };
  (v.files || []).slice(0, 9).forEach(q => { const x = el('button', '', q.n); if (q.in) x.append(el('span', 'good', '+' + q.in)); if (q.out) x.append(el('span', 'ill', '-' + q.out)); x.onclick = () => look(q, x); k.append(x); }); if (k.children.length) a.append(k); o.replaceChildren(a, b); if (v.pic) { const q = el('button', 'pic'), m = el('img'); m.src = v.pic; m.alt = 'המסך בגרסה ' + v.v; q.append(m); q.onclick = () => open1({ name: 'גרסה ' + v.v, kind: 'picture', data: v.pic }); b.append(q); } else if (k.children.length) look(v.files[0], k.firstChild);
};
$('older').onclick = () => pickBy(-1); $('newer').onclick = () => pickBy(1);
const bench = s => { const h = (s.history || []).filter(x => x.ok && x.score != null), b = $('bench'), key = h.length + '/' + (h.at(-1)?.ts || 0); b.hidden = !h.length; if (b.dataset.k == key) return; b.dataset.k = key; b.lastChild.replaceChildren(...h.slice(-4).reverse().map(v => { const r = el('button'), u = el('u'); u.style.setProperty('--w', v.score / 100); r.append(el('span', '', 'גרסה ' + v.v), u, el('b', '', v.score)); r.title = `${v.b} מתוך ${v.all} מבחנים, ${Math.round(v.sec || 0)} שניות למשימה`; r.onclick = () => go('road'); return r; })); };

/* ---- what he made: pages of pictures, and each can be thrown away ---- */
let made = [], turned = 0; const kept = new Map();
const gallery = async () => { const l = await js('galAll'); made = (Array.isArray(l) ? l : []).filter(x => !gone.has(x.id)); $('nPic').textContent = made.length || ''; if (where == 'pics') page(); }; const gone = new Set();
const turn = d => { turned += d; page(); }; $('back').onclick = () => turn(-1); $('more').onclick = () => turn(1);
const page = () => { const g = $('gal'), cols = Math.max(1, Math.round(g.clientWidth / 270)), rows = Math.max(1, Math.round(g.clientHeight / 220)), many = cols * rows, last = Math.max(0, Math.ceil(made.length / many) - 1); turned = Math.max(0, Math.min(last, turned)); $('back').disabled = turned <= 0; $('more').disabled = turned >= last; $('where').textContent = last ? `${turned + 1} / ${last + 1}` : ''; if (!made.length) { g.style.cssText = ''; return g.replaceChildren(el('p', 'none', 'תמונה או משחק שהוא ייצור יופיעו כאן.')); }
  const now = made.slice(turned * many, turned * many + many); g.style.gridTemplateColumns = `repeat(${cols}, minmax(0, 1fr))`; g.style.gridTemplateRows = `repeat(${rows}, minmax(0, 1fr))`; g.replaceChildren(...now.map((o, i) => { const d = el('div', 'made'), b = el('button'), m = el('img'), s = el('span'), x = el('button', 'drop'); d.style.setProperty('--i', i); m.alt = o.t; s.append(el('em', '', o.t)); if (o.kind == 'game' && o.app) s.append(el('b', '', 'לשחק')); b.append(m, s); x.title = 'למחוק'; x.setAttribute('aria-label', 'למחוק את ' + o.t); x.innerHTML = '<svg class="i" viewBox="0 0 24 24"><path d="M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13M10 11v5M14 11v5"/></svg>'; d.append(b, x);
    const get = async () => { if (!kept.has(o.id)) { kept.set(o.id, await js('galOne', o.id)); if (kept.size > 40) kept.delete(kept.keys().next().value); } return kept.get(o.id); }; get().then(f => m.src = f.img || ''); b.onclick = async () => { const f = await get(); open1(f.url ? { kind: 'page', url: f.url, name: o.t } : { kind: 'picture', data: f.img, name: o.t }); };
    x.onclick = () => { const at = made.indexOf(o); gone.add(o.id); made.splice(at, 1); page(); $('nPic').textContent = made.length || ''; say('נמחק', () => { gone.delete(o.id); gallery(); }, () => { n('galDrop', o.id); kept.delete(o.id); }); }; return d; })); };
/* a picture from a talk: kept small enough to be quick, and large enough to look at */
const save = f => { const i = new Image(); i.onload = () => { const k = Math.min(1, 1280 / Math.max(i.width, i.height)), c = el('canvas'); c.width = i.width * k; c.height = i.height * k; const g = c.getContext('2d'); g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height); g.drawImage(i, 0, 0, c.width, c.height); n('galAdd', { t: f.name, kind: 'picture', img: c.toDataURL('image/jpeg', .86) }).then(gallery); }; i.src = f.data; };

const state = async () => {
  const s = await js('freeNow'); if (!s.tests) return; if (Object.keys(tiles).length != s.tests.length || s.tests.some(t => !tiles[t.id])) { tiles = {}; areas(); s.tests.forEach(add); wire(); } else s.tests.forEach(t => { if (tiles[t.id].dataset.h != 'now') cell(t.id, t.how); });
  $('ver').textContent = s.version ? 'גרסה ' + s.version : ''; $('nVer').textContent = s.version || ''; count($('fFound'), s.found || 0); count($('fSolved'), s.solved || 0); $('fSec').textContent = s.seconds ? Math.round(s.seconds) : '-';
  bench(s); $('goal').textContent = on ? s.goal || (s.measured ? 'מתחיל' : 'מודד מה הוא כבר יודע') : s.wishes.length ? 'מחכה לבנייה: ' + s.wishes[0].split('\n')[0] : 'מוכן להתחיל'; if (where == 'road') road();
};
const busy = v => { on = v; calm(); $('brainSays').textContent = v ? '' : 'כל נקודה היא יכולת. מלאה: הוא כבר יודע'; $('go').textContent = v ? 'לעצור' : 'להתחיל ללמוד'; $('go').className = v ? 'on' : ''; if (!v) { stage(''); thoughts.full = thoughts.wait = ''; $('mind').firstElementChild.textContent = 'כשהוא לומד רואים כאן כל מה שהוא חושב.'; } };
$('go').onclick = () => { if (on) { n('stop'); stage('עוצר'); } else { n('freely'); stage('מתחיל'); } };

/* ---- code: written live, run, and what changed in it ---- */
const head = (f, t) => { $('name').firstElementChild.textContent = f; $('name').lastElementChild.textContent = t; };
const WORDS = /("(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'|`(?:[^`\\]|\\.)*`)|((?:^|\s)(?:#|\/\/).*$)|\b(def|class|return|if|elif|else|for|while|in|import|from|as|with|try|except|finally|raise|not|and|or|None|True|False|lambda|const|let|var|function|new|await|async|null|true|false|this|switch|case|break|continue)\b|\b(\d+(?:\.\d+)?)\b/g;
const code1 = (c, t) => { const d = el('div', c); let at = 0; if (t.length < 400) for (const m of t.matchAll(WORDS)) { if (m.index > at) d.append(t.slice(at, m.index)); d.append(el('span', m[1] ? 's' : m[2] ? 'c' : m[3] ? 'w' : 'm', m[0])); at = m.index + m[0].length; } d.append(t.slice(at) || (at ? '' : ' ')); d._t = c + '|' + t; return d; };
const diff = (a, b) => { const x = a.split('\n'), y = b.split('\n'); let p = 0, q = 0; while (p < x.length && p < y.length && x[p] == y[p]) p++; while (q < x.length - p && q < y.length - p && x[x.length - 1 - q] == y[y.length - 1 - q]) q++; const out = [], lost = x.slice(p, x.length - q), came = y.slice(p, y.length - q), old = new Set(lost), neu = new Set(came), whole = lost.length > 25 && came.length > 25; y.slice(Math.max(0, p - 30), p).forEach(t => out.push(['', t])); (whole ? [] : lost.filter(t => !neu.has(t)).slice(0, 80)).forEach(t => out.push(['d', t])); came.forEach(t => out.push([old.has(t) ? '' : 'a', t])); y.slice(y.length - q, y.length - q + 30).forEach(t => out.push(['', t])); return out; };
/* only the lines that changed are made anew, so that code can be written here many times a second */
const paint = (l, follow) => { const p = $('lines'), c = p.children; l = l.slice(0, 900); l.forEach(([k, t], i) => { if (!c[i]) p.append(code1(k, t)); else if (c[i]._t != k + '|' + t) c[i].replaceWith(code1(k, t)); }); while (c.length > l.length) p.lastChild.remove(); if (follow) { p.scrollTop = 1e9; return; } const a = p.querySelector('.a,.d'); p.scrollTop = a ? Math.max(0, a.offsetTop - p.offsetTop - 80) : 0; };
const typed = () => { const m = /"(?:text|new|code)"\s*:\s*"([\s\S]*)$/.exec(buf), f = /"path"\s*:\s*"([^"]+)"/.exec(buf), t0 = /"name"\s*:\s*"([^"]+)"/.exec(buf); if (!m || !f && !t0) return; const t = m[1].replace(/"\s*}?\s*$/, ''), l = t.split('\n'); paint(l.slice(-120).map(x => ['', x]), true); head(f ? f[1] : 'מבחן: ' + t0[1], 'כותב עכשיו, שורה ' + l.length); if (where == 'lab' && !shutByUser) panel(true, 'code'); if (f && /screen\.html$/.test(f[1]) && /<body/i.test(t) && Date.now() - drawn > 900 && where == 'chat') { drawn = Date.now(); $('draft').srcdoc = wrap(t.replace(/<script[\s\S]*$/i, '')); $('draft').hidden = false; } };
const codeLive = t => { const k = /^```(\w*)[^\n]*\n?/.exec(t) || ['', ''], l = t.slice(k[0].length).replace(/\n```[\s\S]*$/, '').split('\n'); paint(l.slice(-400).map(x => ['', x]), true); head(k[1] == 'html' ? 'הדף' : 'הקוד', 'כותב עכשיו, שורה ' + l.length); if (!shutByUser) panel(true, 'code'); };
const codeRan = s => { paint([...(s.code || '').split('\n').map(x => ['', x]), ['', ''], ...(s.out || '').split('\n').map(x => ['a', x])]); $('lines').scrollTop = 0; head('הקוד שרץ', 'בירוק: מה שיצא ממנו'); };

/* pages are tried out here, out of sight */
const check = d => { if (document.hidden) { n('checked', d.n, '{"hidden":true}'); return; } const w = el('iframe'); w.title = 'בדיקה'; w.style.cssText = 'position:fixed;left:0;top:0;width:960px;height:600px;opacity:.01;pointer-events:none;border:0;z-index:1'; const got = e => { if (e.source == w.contentWindow && e.data && e.data.qiu == 'checked' && e.data.n == d.n) { removeEventListener('message', got); w.remove(); const x = e.data; n('checked', d.n, JSON.stringify(x.r || { errors: x.errors, shown: x.shown, found: x.found, photo: x.photo })); } }; addEventListener('message', got); w.src = d.url; B.append(w); setTimeout(() => { if (w.isConnected) { removeEventListener('message', got); w.remove(); } }, d.wait || 19000); };

/* ---- what happens: in the talk, and while he learns ---- */
const own = d => { switch (d.k) {
  case 'code': codeLive(d.t); tell({ code: d.t }); break;
  case 'words': tell({ words: d.t }); break;
  case 'status': tell({ status: d.t }); if (!on) stage(d.t); break;
  case 'thought': tell({ thought: d.t }); break;
  case 'step': { const s = d.s; if (s.kind == 'web') web(s, true); if (s.kind == 'run' && s.code) codeRan(s); tell({ step: s }); break; }
  case 'pace': if (!on) pace(d.v, d.n); tell({ pace: on ? d.v : speed || d.v, tokens: d.n }); break;
  case 'game': gallery(); break;
  case 'answer': { if (!d.extra) waiting = Math.max(0, waiting - 1); calm(); if (!on) stage(''); const a = { t: d.t, files: d.files || [], ms: d.ms }; talk.push(a); talk = talk.slice(-80); for (const f of a.files) if (f.data) save(f); tell({ answer: d.t, files: a.files, extra: !!d.extra, ms: d.ms }); keep(); const g = a.files.find(f => f.kind == 'page'); if (g) open1(g); }
} };
const lab = d => { switch (d.k) {
  case 'new': buf = ''; if (thoughts.full && !/\n\n$/.test(thoughts.full + thoughts.wait)) thoughts.wait += '\n\n'; break;
  case 'pace': pace(d.v, d.n); break;
  case 'write': buf += d.t; if (!/^\s*\{/.test(buf)) muses(d.t); typed(); break;
  case 'think': muses(d.t.replace(/[*`#]/g, '')); break;
  case 'step': if (d.s.kind == 'run' && d.s.code && where == 'lab') codeRan(d.s); if (d.s.kind == 'web') web(d.s, where == 'lab'); if (d.s.kind != 'web' || d.s.press) line(d.s.t); break;
  case 'goal': $('goal').textContent = d.t; line(d.t); break;
  case 'do': line(d.t); break;
  case 'ask': line('מחפש: ' + d.t); break;
  case 'site': line('קורא את ' + d.t); break;
  case 'wish': line('ביקשת: ' + d.t, 'good'); state(); break;
  case 'idea': line('רשם לעצמו: ' + d.t); break;
  case 'out': line(String(d.t).replace(/^Exit code 0\s*/, '').slice(0, 160) || 'עבר בלי שגיאות'); break;
  case 'invented': if (!tiles[d.id]) { add({ id: d.id, t: d.t, area: d.area, own: true }); wire(); spark(d.id, 14); } break;
  case 'found': ripple($('now'), 5); line('מצא חולשה: ' + d.t, 'ill'); state(); break;
  case 'aside': line('שם בצד אחרי כמה ניסיונות: ' + d.t); state(); break;
  case 'game': gallery(); break;
  case 'test': cell(d.id, d.how); if (tiles[d.id] && (d.how == 'pass' || d.how == 'fail')) line((d.how == 'pass' ? 'עבר: ' : 'לא עבר: ') + tiles[d.id].dataset.t, d.how == 'pass' ? 'good' : 'ill'); break;
  case 'measured': state(); break;
  case 'verdict': ripple($('side'), 6); ripple($('brainBox'), 7); line(d.ok ? `גרסה ${d.v}${d.b < 0 ? '' : `, ${d.b} מבחנים עוברים`}: ${d.t}` : 'משהו נשבר, אז חזר אחורה: ' + d.t, d.ok ? 'good' : 'ill'); state(); if (!d.ok) n('freeFile', 'screen.html').then(screen1); break;
  case 'file': { const l = diff(d.was || '', d.t || ''); head(d.n, d.was ? 'השתנו ' + l.filter(x => x[0] == 'a').length + ' שורות' : 'קובץ חדש'); paint(l); line((d.was ? 'שינה את ' : 'הוסיף את ') + d.n); if (where == 'lab' && !shutByUser) panel(true, 'code'); if (/^screen\.html$/.test(d.n)) screen1(d.t); break; }
} };
const live = d => { switch (d.type) {
  case 'check': return check(d); case 'own': return own(d); case 'lab': return lab(d); case 'meter': return meter(d); case 'note': return say(d.t);
  case 'learning': shutByUser = false; busy(true); return state();
  case 'stage': if (on) stage(d.t); return;
  case 'end': return js('learned').then(l => { busy(!!l.on); for (const [k, c] of Object.entries(tiles)) if (c.dataset.h == 'now') cell(k, 'none'); state(); });
  case 'state': return js('learned').then(l => { if (on != !!l.on) { busy(!!l.on); state(); } });
} };
addEventListener('message', e => {
  if (e.source != $('live').contentWindow || !e.data) return; const d = e.data; if (d.pane) return pane1(d.pane); if (d.hand) return Scene.hand(+d.hand[0], +d.hand[1]); if (d.drop) return Scene.drop(+d.drop[0], +d.drop[1]); if (d.ripple) return ripple(panes[d.ripple], +d.by || 3); if (d.open) return open1(d.open); if (d.seeCode) { shutByUser = false; codeRan(d.seeCode); return panel(true, 'code'); } if (d.web) { web(d.web); return panel(true, 'web'); } if (d.fresh) return $('fresh').click();
  if (typeof d.ask != 'string' || !d.ask.trim()) return; shutByUser = false; const f = Array.isArray(d.files) ? d.files.slice(0, 8).map(x => ({ name: String(x.name), data: String(x.data) })) : []; talk.push({ me: true, t: d.ask.slice(0, 20000), files: f.map(x => ({ name: x.name })) }); waiting++; calm(); n('ownAsk', d.ask.slice(0, 20000), f, String(d.think || 'auto')); keep();
});

/* ---- it begins ---- */
if (window.chrome && chrome.webview) { B.classList.add('bare'); $('frame').classList.add('gem'); all('#frame button').forEach(b => b.onclick = () => chrome.webview.postMessage(b.dataset.w)); }
(async () => {
  areas(); tab('code'); const o = await js('ownReady'); H.classList.toggle('dark', !!(o.dark ?? matchMedia('(prefers-color-scheme: dark)').matches)); Scene.dark(H.classList.contains('dark')); Scene.start($('wall')); go('chat'); slim(!!o.slim);
  glass($('side')); all('main .card').forEach(c => glass(c, { band: 34, bend: 80 })); glass($('panel'));
  const es = new EventSource('/events?k=' + KEY); es.onmessage = e => { try { live(JSON.parse(e.data)); } catch (x) { console.warn(x); } };
  await gifts(); screen1(await n('freeFile', 'screen.html')); busy(!!(await js('learned')).on); if (on) go('lab'); await state(); chats(); gallery();
})();
