/* שחר · voice — talk instead of typing, and hear Shachar answer in a natural Hebrew voice.
   Mic: a short recording (it stops by itself when you stop talking) goes to the AI server, and the AI writes
   down what was said. Voice: the AI's speech reads the answer; the audio streams in, so it starts in under a second.
   Voice conversation: listen → answer → speak → listen again, hands-free, until you end it.
   Without the server (the public demo), the browser's own speech recognition and voice are used when it has them. */
(function () {
  'use strict';
  const S = window.Shachar, C = S.chat;
  if (!C) return;
  const { $, icon, toast } = S;
  const Viz = window.ShacharViz;
  const server = () => (S.claude && S.claude.ok && S.claude.voice ? S.claude.base : null);
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  const micOK = () => !!(navigator.mediaDevices && navigator.mediaDevices.getUserMedia);
  const canListen = () => (server() && micOK()) || !!SR;

  /* ---------------- sound out ---------------- */
  let actx = null, analyser = null, player = null, speakingRow = null;
  /* Shachar's voice, louder (2026-11-28, "barely audible" on a phone). The voice arrives at a normal level
     (peaks about -1.5 dBFS, average about -18), but a phone with its mic open plays it quietly. So it goes through
     +9.5 dB, a compressor that evens out loud and soft words, and a soft clipper that never lets it crack:
     about 5 dB louder on average (measured: -16.7 → -11.4 dBFS), with the peaks where they were. */
  function louder(c) {
    const g1 = c.createGain(); g1.gain.value = 3;
    const comp = c.createDynamicsCompressor();
    comp.threshold.value = -18; comp.knee.value = 6; comp.ratio.value = 6; comp.attack.value = .003; comp.release.value = .15;
    const g2 = c.createGain(); g2.gain.value = 1.3;
    const soft = c.createWaveShaper(), curve = new Float32Array(2049);
    for (let i = 0; i < 2049; i++) { const v = i / 1024 - 1, a = Math.abs(v); curve[i] = a < .8 ? v : Math.sign(v) * (.8 + .2 * Math.tanh((a - .8) / .2)); }
    soft.curve = curve; soft.oversample = 'none';
    g1.connect(comp); comp.connect(g2); g2.connect(soft); soft.connect(c.destination);
    return g1;
  }
  function audio() {
    if (!actx) {
      actx = new (window.AudioContext || window.webkitAudioContext)();
      analyser = actx.createAnalyser(); analyser.fftSize = 512; analyser.connect(louder(actx));
    }
    if (actx.state === 'suspended') actx.resume();
    return actx;
  }
  function speakable(text) {
    const t = Viz ? Viz.plain(text) : String(text || '');
    // headings and bullets end with a full stop, so they are read as separate sentences
    return t.replace(/https?:\/\/\S+/g, '').replace(/[*#_`>|]+/g, '').replace(/^[ \t]*([-•]|\d{1,2}[.)])\s+/gm, '').replace(/([^.!?:,\s])[ \t]*\n/g, '$1.\n').replace(/\s+/g, ' ').trim();
  }
  function newPlayer() {
    let done; const finished = new Promise((r) => { done = r; });
    const p = { ctl: new AbortController(), sources: [], stopped: false, finished, timer: 0,
      stop() { if (p.stopped) return; p.stopped = true; try { p.ctl.abort(); } catch (e) { /* */ } p.sources.forEach((s) => { try { s.stop(); } catch (e) { /* */ } }); clearTimeout(p.timer); done(); },
      endIn(ms) { p.timer = setTimeout(() => { p.stopped = true; done(); }, ms); } };
    return p;
  }
  function heVoice() {
    if (!('speechSynthesis' in window)) return null;
    const vs = speechSynthesis.getVoices() || [];
    return vs.find((v) => /^he/i.test(v.lang) && /natural|online|neural/i.test(v.name)) || vs.find((v) => /^he/i.test(v.lang)) || null;
  }
  if ('speechSynthesis' in window) { try { speechSynthesis.getVoices(); } catch (e) { /* */ } }
  async function viaServer(words, p) { // streamed 16-bit PCM, played as it arrives
    const c = audio();
    const r = await fetch(server() + '/api/tts', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ text: words }), signal: p.ctl.signal });
    if (!r.ok || !r.body) throw new Error('tts ' + r.status);
    const rate = +r.headers.get('X-Sample-Rate') || 24000, reader = r.body.getReader();
    let t = c.currentTime + .15, carry = new Uint8Array(0);
    for (;;) {
      const { value, done } = await reader.read();
      if (done || p.stopped) break;
      const bytes = new Uint8Array(carry.length + value.length); bytes.set(carry); bytes.set(value, carry.length);
      const even = bytes.length - (bytes.length % 2); carry = bytes.slice(even);
      const n = even / 2; if (!n) continue;
      const buf = c.createBuffer(1, n, rate), ch = buf.getChannelData(0), dv = new DataView(bytes.buffer, 0, even);
      for (let i = 0; i < n; i++) ch[i] = dv.getInt16(i * 2, true) / 32768;
      const src = c.createBufferSource(); src.buffer = buf; src.connect(analyser);
      t = Math.max(t, c.currentTime + .03); src.start(t); t += buf.duration; p.sources.push(src);
    }
    if (!p.stopped) p.endIn(Math.max(0, (t - c.currentTime) * 1000) + 150);
    return p.finished;
  }
  function viaBrowser(words, p) {
    if (!('speechSynthesis' in window)) throw new Error('no voice');
    const v = heVoice(); // phones often list no voices up front: asking for Hebrew is enough there
    const u = new SpeechSynthesisUtterance(words); if (v) u.voice = v; u.lang = v ? v.lang : 'he-IL'; u.rate = 1.03;
    u.onend = u.onerror = () => p.stop();
    const stop = p.stop; p.stop = () => { try { speechSynthesis.cancel(); } catch (e) { /* */ } stop(); };
    speechSynthesis.cancel(); speechSynthesis.speak(u);
    return p.finished;
  }
  function stopSpeaking() {
    if (player) { player.stop(); player = null; }
    setSpeaking(null);
  }
  /** reads the answer aloud; resolves when it is over (or stopped) */
  async function speak(text, row) {
    stopSpeaking();
    const words = speakable(text).slice(0, 1600);
    if (!words) return;
    let p = player = newPlayer();
    setSpeaking(row);
    try {
      if (server()) await viaServer(words, p);
      else await viaBrowser(words, p);
    } catch (e) {
      if (!p.stopped && server() && 'speechSynthesis' in window) { p = player = newPlayer(); try { await viaBrowser(words, p); } catch (e2) { /* nothing more to try */ } }
      else if (!p.stopped) toast('לא הצלחתי להשמיע את התשובה כרגע', 'warn');
    }
    if (player === p) { player = null; setSpeaking(null); }
  }

  /* the answer that is speaking glows, and its button turns into "stop" */
  let meterRAF = 0;
  function setSpeaking(row) {
    if (speakingRow) { speakingRow.classList.remove('speaking'); const b = speakingRow.querySelector('[data-speak]'); if (b) b.innerHTML = icon('headphones') + '<span>השמעה</span>'; }
    speakingRow = row || null;
    document.documentElement.classList.toggle('shachar-speaking', !!row);
    if (row) { row.classList.add('speaking'); const b = row.querySelector('[data-speak]'); if (b) b.innerHTML = icon('stop') + '<span>עצירה</span>'; }
    cancelAnimationFrame(meterRAF);
    if (row && analyser) {
      const data = new Uint8Array(analyser.fftSize);
      (function meter() {
        analyser.getByteTimeDomainData(data);
        let sum = 0; for (let i = 0; i < data.length; i++) { const x = (data[i] - 128) / 128; sum += x * x; }
        level(Math.min(1, Math.sqrt(sum / data.length) * 4));
        meterRAF = requestAnimationFrame(meter);
      })();
    } else level(0);
  }
  function level(v) { document.documentElement.style.setProperty('--vlv', v.toFixed(3)); }

  /* ---------------- sound in ---------------- */
  let rec = null; // the recording in progress: { stop, cancel }
  function wav(chunks, inRate, outRate) {
    let len = 0; chunks.forEach((c) => { len += c.length; });
    const all = new Float32Array(len); let o = 0; chunks.forEach((c) => { all.set(c, o); o += c.length; });
    const ratio = inRate / outRate, n = Math.floor(len / ratio), pcm = new Int16Array(n);
    for (let i = 0; i < n; i++) { // average the samples that fall into each output sample (a gentle low-pass)
      const a = Math.floor(i * ratio), b = Math.min(len, Math.floor((i + 1) * ratio)); let s = 0;
      for (let j = a; j < b; j++) s += all[j];
      const v = Math.max(-1, Math.min(1, s / Math.max(1, b - a))); pcm[i] = v < 0 ? v * 32768 : v * 32767;
    }
    const buf = new ArrayBuffer(44 + n * 2), dv = new DataView(buf);
    const str = (off, s) => { for (let i = 0; i < s.length; i++) dv.setUint8(off + i, s.charCodeAt(i)); };
    str(0, 'RIFF'); dv.setUint32(4, 36 + n * 2, true); str(8, 'WAVE'); str(12, 'fmt '); dv.setUint32(16, 16, true); dv.setUint16(20, 1, true); dv.setUint16(22, 1, true);
    dv.setUint32(24, outRate, true); dv.setUint32(28, outRate * 2, true); dv.setUint16(32, 2, true); dv.setUint16(34, 16, true); str(36, 'data'); dv.setUint32(40, n * 2, true);
    new Int16Array(buf, 44).set(pcm);
    return new Blob([buf], { type: 'audio/wav' });
  }
  const b64 = (blob) => new Promise((res) => { const r = new FileReader(); r.onload = () => res(String(r.result).split(',')[1] || ''); r.readAsDataURL(blob); });
  /** records until you stop talking; resolves with the words (or null) */
  async function listen(o) {
    o = o || {};
    if (server() && micOK()) return listenServer(o);
    if (SR) return listenBrowser(o);
    toast('הדפדפן הזה לא מאפשר דיבור. אפשר לנסות ב-Chrome או ב-Edge', 'warn');
    return null;
  }
  async function listenServer(o) {
    let stream;
    try { stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true } }); }
    catch (e) { toast('צריך לאשר גישה למיקרופון כדי לדבר עם שחר', 'warn'); return null; }
    const c = audio(), src = c.createMediaStreamSource(stream), proc = c.createScriptProcessor(4096, 1, 1), mute = c.createGain();
    mute.gain.value = 0;
    const chunks = [], t0 = performance.now(), waitMs = o.waitMs || 8000, maxMs = o.maxMs || 45000;
    let heard = false, quietSince = 0, noise = .01;
    const bufs = await new Promise((resolve) => {
      let over = false;
      const finish = (keep) => {
        if (over) return; over = true;
        try { proc.disconnect(); src.disconnect(); mute.disconnect(); } catch (e) { /* */ }
        stream.getTracks().forEach((t) => t.stop());
        rec = null; level(0);
        resolve(keep && heard ? chunks : null);
      };
      rec = { stop: () => finish(true), cancel: () => finish(false) };
      proc.onaudioprocess = (e) => {
        const d = e.inputBuffer.getChannelData(0);
        chunks.push(new Float32Array(d));
        let sum = 0; for (let i = 0; i < d.length; i++) sum += d[i] * d[i];
        const rms = Math.sqrt(sum / d.length);
        // the room's own noise: follows the quietest moments (people often start talking the instant they press)
        noise = rms < noise ? rms : Math.min(.05, noise * 1.003);
        const th = Math.max(.014, noise * 3), now = performance.now();
        level(Math.min(1, rms / .1));
        if (o.onLevel) o.onLevel(Math.min(1, rms / .1));
        if (rms > th) { heard = true; quietSince = 0; } else if (heard) { quietSince = quietSince || now; if (now - quietSince > 1300) finish(true); }
        if (!heard && now - t0 > waitMs) finish(false);
        if (now - t0 > maxMs) finish(true);
      };
      src.connect(proc); proc.connect(mute); mute.connect(c.destination);
    });
    if (!bufs) return null;
    if (o.onState) o.onState('transcribing');
    try {
      const r = await fetch(server() + '/api/stt', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ audio: await b64(wav(bufs, c.sampleRate, 16000)), mime: 'audio/wav' }) });
      const j = await r.json();
      return String(j.text || '').trim() || null;
    } catch (e) { toast('לא הצלחתי להבין את ההקלטה. אפשר לנסות שוב', 'warn'); return null; }
  }
  function listenBrowser(o) {
    return new Promise((resolve) => {
      const r = new SR(); r.lang = 'he-IL'; r.interimResults = true; r.maxAlternatives = 1; r.continuous = false;
      let text = '', over = false, idle = 0, cap = 0;
      // phones (Android Chrome) do not always end the recognition by themselves, or end it with an error
      // after the words arrived: what was heard is kept, and a short pause after the last words ends it
      const end = (v) => { if (over) return; over = true; clearTimeout(idle); clearTimeout(cap); rec = null; level(0); C.input.value = ''; try { r.abort(); } catch (e) { /* */ } resolve(v); };
      r.onresult = (e) => {
        text = ''; for (let i = 0; i < e.results.length; i++) text += e.results[i][0].transcript;
        C.input.value = text; level(.6);
        clearTimeout(idle); idle = setTimeout(() => end(text.trim() || null), 1600);
        if (e.results[e.results.length - 1].isFinal) { clearTimeout(idle); idle = setTimeout(() => end(text.trim() || null), 400); }
      };
      r.onerror = () => end(text.trim() || null);
      r.onend = () => end(text.trim() || null);
      cap = setTimeout(() => end(text.trim() || null), o.waitMs ? o.waitMs + 15000 : 20000);
      rec = { stop: () => end(text.trim() || null), cancel: () => end(null) };
      try { r.start(); } catch (e) { end(null); }
      if (o.onState) o.onState('listening');
    });
  }

  /* ---------------- the mic button in the composer ---------------- */
  const mic = document.createElement('button');
  mic.type = 'button'; mic.className = 'lg-mic'; mic.setAttribute('data-mic', '');
  mic.setAttribute('aria-label', 'דיבור במקום כתיבה'); mic.title = 'דיבור במקום כתיבה';
  mic.innerHTML = icon('mic') + '<i class="lg-mic-ring" aria-hidden="true"></i>';
  const sendBtn = $('[data-send]', C.form);
  C.form.insertBefore(mic, sendBtn);
  const PH = () => C.input.getAttribute('placeholder');
  let phBefore = '', spokeLast = false;
  function micState(st) {
    mic.classList.toggle('rec', st === 'rec'); mic.classList.toggle('busy', st === 'busy');
    if (st === 'rec') { phBefore = phBefore || PH(); C.input.setAttribute('placeholder', 'מקשיב… אפשר לדבר עכשיו'); }
    else if (st === 'busy') C.input.setAttribute('placeholder', 'שחר מתמלל…');
    else if (phBefore) { C.input.setAttribute('placeholder', phBefore); phBefore = ''; }
  }
  mic.addEventListener('click', async () => {
    if (mode) return toggleMute(); // in a call, the mic in the composer mutes and unmutes
    if (rec) { rec.stop(); return; }
    if (!canListen()) { toast('אין כאן חיבור לזיהוי דיבור. אפשר לנסות ב-Chrome או ב-Edge', 'warn'); return; }
    audio(); stopSpeaking();
    micState('rec');
    const text = await listen({ onState: (s) => micState(s === 'transcribing' ? 'busy' : 'rec') });
    micState('');
    if (!text) { toast('לא שמעתי. אפשר ללחוץ שוב ולדבר', 'info'); return; }
    spokeLast = true;
    C.ask(text);
  });
  // an answer to a spoken question is spoken too
  let lastAnswer = null;
  document.addEventListener('shachar:answer', (e) => {
    lastAnswer = e.detail;
    if (!spokeLast || mode) return; // in a call, the call speaks for itself
    spokeLast = false;
    speak(e.detail.text, e.detail.row);
  });
  C.form.addEventListener('submit', (e) => {
    if (mode && !C.waiting) { // in a call, what you type is answered out loud
      e.preventDefault(); e.stopImmediatePropagation();
      const v = C.input.value.trim(); if (!v) return;
      C.input.value = ''; C.input.dispatchEvent(new Event('input'));
      if (call.live) liveType(v);
      else { const gen = ++call.gen; if (talk) { talk.stop(); talk = null; } reply(v, gen); }
      return;
    }
    stopSpeaking(); if (rec) rec.cancel();
  }, true);

  /* ---------------- "listen" on every answer ---------------- */
  C.log.addEventListener('click', (e) => {
    const b = e.target.closest('[data-speak]'); if (!b) return;
    const row = b.closest('.row'), col = b.closest('.col');
    if (speakingRow === row) { stopSpeaking(); return; }
    audio();
    // every heading and bullet is read as its own sentence (a full stop where it has none)
    const said = (t) => t.trim().replace(/[^.!?:]$/, '$&.');
    const text = Array.from(col.querySelectorAll('.ans > .bubble:not(.think-b), .col > .bubble:not(.think-b)')).map((x) => (x.classList.contains('ans-text') ? Array.from(x.children).map((c) => (c.tagName === 'UL' || c.tagName === 'OL' ? Array.from(c.children).map((li) => said(li.textContent)).join(' ') : said(c.textContent))).join(' ') : x.textContent.trim())).join('\n\n');
    speak(text, row);
  });

  /* ---------------- the phone call ----------------
     Like a real call: Shachar picks up and greets you, the mic stays open, a short pause ends your turn,
     he starts speaking as soon as the first sentence of the answer is written (sentence by sentence, while the
     rest is still coming), and if you start talking while he speaks, he stops and listens (barge-in). */
  let mode = false; // a call is on
  const call = { state: '', muted: false, stream: null, src: null, proc: null, sink: null, timer: 0, t0: 0, server: false, gen: 0 };
  const face = () => (S.account && S.account.faceSrc ? S.account.faceSrc() : 'assets/img/owl-face.webp');
  const ui = document.createElement('div');
  ui.className = 'call'; ui.hidden = true;
  ui.setAttribute('role', 'dialog'); ui.setAttribute('aria-label', 'שיחה קולית עם שחר');
  ui.innerHTML = '<div class="call-top"><span class="call-dot"></span><b>שחר</b><span class="call-time">00:00</span>' +
    '<button type="button" class="call-min" data-call="min" aria-label="להקטין את השיחה ולהמשיך להשתמש באתר" title="להקטין"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 9l6 6 6-6" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/></svg></button></div>' +
    '<div class="call-orb" aria-hidden="true"><i class="r1"></i><i class="r2"></i><i class="r3"></i><img alt=""></div>' +
    '<p class="call-state" aria-live="polite">מתחבר…</p>' +
    '<p class="call-cap"><span class="call-you"></span><span class="call-him"></span></p>' +
    '<div class="call-viz" hidden></div>' +
    '<div class="call-btns">' +
    '<button type="button" class="call-btn" data-call="speaker" aria-pressed="false">' + icon('sound') + '<small>רמקול</small></button>' +
    '<button type="button" class="call-btn" data-call="mute" aria-pressed="false">' + icon('mic') + '<small>השתקה</small></button>' +
    '<button type="button" class="call-btn end" data-call="end" aria-label="סיום השיחה"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3.6 14.6c4.7-4.1 12.1-4.1 16.8 0 .6.5.7 1.4.2 2l-1.4 1.7c-.4.5-1.2.6-1.8.3l-2.3-1.2c-.5-.3-.8-.8-.7-1.4l.1-1.2c-2-.7-4.1-.7-6.1 0l.1 1.2c.1.6-.2 1.1-.7 1.4l-2.3 1.2c-.6.3-1.4.2-1.8-.3L3.4 16.6c-.5-.6-.4-1.5.2-2z" fill="currentColor"/></svg><small>סיום</small></button>' +
    '<button type="button" class="call-btn" data-call="min">' + icon('chat') + '<small>לצ׳אט</small></button></div>';
  document.body.appendChild(ui);
  const $c = (s) => ui.querySelector(s);
  const STATE = { connecting: 'מתחבר…', listening: 'מקשיב…', hearing: 'מקשיב…', transcribing: 'רגע…', thinking: 'חושב…', checking: 'בודק במידע של המכללה…', speaking: 'מדבר…', muted: 'המיקרופון מושתק' };
  /* the small call bar has room for a word or two (2026-11-28: the long hint pushed the red button off a phone's
     screen), so a long state also carries a short one; the CSS shows the short one only in the small bar */
  const SHORT = { speaking: 'מדבר…', checking: 'בודק…', muted: 'מושתק' };
  function paintState(full, short) {
    const el = $c('.call-state'); el.textContent = '';
    const a = document.createElement('span'); a.textContent = full; el.appendChild(a);
    if (short && short !== full) {
      a.className = 'st-full';
      const b = document.createElement('span'); b.className = 'st-short'; b.textContent = short; el.appendChild(b);
    }
  }
  /* the visual of what he is talking about (chat.js asks for it while he speaks); a new question dims the old one */
  function callViz(block) {
    const box = $c('.call-viz');
    box.innerHTML = '';
    if (block && S.viz) {
      const inner = document.createElement('div'); inner.className = 'ans';
      box.appendChild(inner);
      S.viz.live(inner, { noCaret: true }).finish(block);
      if (!inner.querySelector('.vz-slot')) box.innerHTML = '';
    }
    box.hidden = !box.firstChild; box.scrollTop = 0;
    ui.classList.toggle('has-viz', !box.hidden); ui.classList.remove('viz-stale');
  }
  document.addEventListener('shachar:callviz', (e) => { if (mode && e.detail && e.detail.block) callViz(e.detail.block); });
  function setState(st) {
    if (st === 'hearing' && ui.classList.contains('has-viz')) ui.classList.add('viz-stale');
    if (st === 'speaking' && call.state !== 'speaking') call.spokeAt = performance.now();
    if (st === 'speaking' || st === 'hearing') call.lastAct = Date.now();
    call.state = st;
    ui.dataset.state = st;
    const shown = call.muted && (st === 'listening' || st === 'hearing') ? 'muted' : st;
    paintState(shown === 'speaking' && call.server ? (call.speaker ? 'מדבר… נגיעה בשחר עוצרת אותו' : 'מדבר… אפשר לקטוע אותו בדיבור') : STATE[shown] || '', SHORT[shown]);
    if ((st === 'listening' || st === 'hearing') && mode && call.server && !call.stream) micOn(); // his turn is over: the mic again
  }
  const untag = (t) => (S.viz && S.viz.untag ? S.viz.untag(t).replace(/\s+/g, ' ').trim() : t);
  const cap = (who, text) => { $c(who === 'you' ? '.call-you' : '.call-him').textContent = untag(text || ''); };
  /* speech-to-text writes a name the way it hears it ("נואם" for נועם, 2026-11-28): in the call's transcripts,
     known mishearings of the account name, and its English spelling, are written in Hebrew, the right way */
  const HE = '\\u05d0-\\u05ea\\u05f3\\u05f4"\'A-Za-z';
  let fixFor = null, fixRe = null;
  function fixName(t) {
    const A = S.account, he = A && A.nameHe ? A.nameHe() : '';
    const bad = he && A.nameMisheard ? A.nameMisheard().filter((w) => w && w !== he) : [];
    if (!bad.length) return t;
    const k = he + '|' + bad.join('|');
    if (fixFor !== k) { fixFor = k; fixRe = new RegExp('(^|[^' + HE + '])(' + bad.map((w) => w.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|') + ')(?![' + HE + '])', 'gi'); }
    return String(t || '').replace(fixRe, (m, a) => a + he);
  }
  function tick() {
    const s = Math.floor((Date.now() - call.t0) / 1000); $c('.call-time').textContent = String(Math.floor(s / 60)).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0');
    // a call left open with nobody talking for 5 minutes hangs up by itself (a forgotten call costs and drains the battery)
    if (mode && call.lastAct && Date.now() - call.lastAct > 5 * 60e3) { endCall(); toast('השיחה הסתיימה אחרי כמה דקות של שקט', 'info'); }
  }
  /* the screen stays on during a call (a phone that locks itself cuts the microphone) */
  let lock = null;
  async function wake() { try { if (mode && 'wakeLock' in navigator && document.visibilityState === 'visible' && !lock) { lock = await navigator.wakeLock.request('screen'); lock.addEventListener('release', () => { lock = null; }); } } catch (e) { lock = null; } }
  function unwake() { try { if (lock) lock.release(); } catch (e) { /* */ } lock = null; }
  document.addEventListener('visibilitychange', () => { // back on the page: the screen lock and the sound come back
    if (!mode || document.visibilityState !== 'visible') return;
    wake();
    try { if (actx && actx.state !== 'running') actx.resume(); } catch (e) { /* */ }
  });

  /* "רמקול", the speakerphone (2026-11-28: "can't hear him, I need the phone's loud button"). A phone with its mic open
     plays sound the way it plays a phone call: quietly, often from the small ear speaker at the top. With the speaker on,
     the mic is let go while Shachar speaks, so the phone plays him like any other sound, out loud, and it opens again
     the moment he is done. The cost: you cannot cut in by talking, so a tap on him stops him. On by default on phones. */
  const coarse = () => !!(window.matchMedia && matchMedia('(pointer: coarse)').matches);
  /* 2026-11-29 (user: "I should be able to cut in with a question while he speaks"): the speaker is now OFF by default,
     so the mic stays open, with the phone's echo cancelling, and talking over him stops him and he answers. The speaker
     button is still there for a quiet phone (louder, but then a tap stops him). A new key, so the old default is not kept. */
  call.speaker = !!S.store.get('callSpeaker2', false);
  const speakingNow = () => call.state === 'speaking' || live.sources.length > 0; // (not live.until: it runs 250 ms past his last word)
  function paintSpeaker() { const b = $c('[data-call="speaker"]'); if (b) b.setAttribute('aria-pressed', String(!!call.speaker)); }
  paintSpeaker();
  /** opens the mic for the call; resolves true when it is open, 'denied' when it may not be */
  async function micOn() {
    if (call.stream) return true;
    if (call.grabbing) return call.grabbing;
    call.grabbing = (async () => {
      const c = audio();
      let stream;
      // with the speaker on there is no echo to cancel (the mic is closed while he speaks), and without echo
      // cancelling the phone does not switch into its quiet "phone call" sound
      try { stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: !call.speaker, noiseSuppression: true, autoGainControl: true } }); }
      catch (e) { return 'denied'; }
      if (!mode || call.stream || (call.speaker && speakingNow())) { stream.getTracks().forEach((t) => t.stop()); return !!call.stream; }
      call.stream = stream;
      // the mic went away (headphones unplugged, another app took it): say so instead of a silent call
      stream.getAudioTracks().forEach((t) => { t.onended = () => { if (mode && call.stream === stream) { endCall(); toast('המיקרופון התנתק, אז השיחה הסתיימה', 'warn'); } }; });
      call.rate = c.sampleRate; pre = [];
      call.src = c.createMediaStreamSource(stream);
      call.proc = c.createScriptProcessor(2048, 1, 1);
      call.sink = c.createGain(); call.sink.gain.value = 0;
      call.proc.onaudioprocess = onFrame;
      call.src.connect(call.proc); call.proc.connect(call.sink); call.sink.connect(c.destination);
      return true;
    })();
    const ok = await call.grabbing; call.grabbing = null;
    if (ok === 'denied' && mode && call.t0 && Date.now() - call.t0 > 4000) { endCall(); toast('המיקרופון לא זמין, אז השיחה הסתיימה', 'warn'); }
    return ok;
  }
  function micOff() {
    const st = call.stream; if (!st) return;
    st.getAudioTracks().forEach((t) => { t.onended = null; });
    try { if (call.proc) { call.proc.onaudioprocess = null; call.proc.disconnect(); } if (call.src) call.src.disconnect(); if (call.sink) call.sink.disconnect(); } catch (e) { /* */ }
    st.getTracks().forEach((t) => t.stop());
    call.stream = call.src = call.proc = call.sink = null;
    hearing = false; loud = 0; live.loud = 0;
  }
  /** he is about to speak: with the speaker on, let go of the mic first. Returns true when it was just let go. */
  function speakerOut() {
    if (!call.speaker || !call.stream) return false;
    if (live.open) liveClose();
    micOff();
    return true;
  }
  function toggleSpeaker() {
    call.speaker = !call.speaker; S.store.set('callSpeaker2', call.speaker); paintSpeaker();
    toast(call.speaker ? 'רמקול: שחר מדבר בקול רם יותר. כדי לעצור אותו נוגעים בו' : 'הרמקול כבוי: אפשר לקטוע את שחר פשוט בדיבור', 'info');
    if (!mode || !call.server) return;
    if (call.stream) micOff(); // the mic opens again with the matching settings
    if (!(call.speaker && speakingNow())) micOn();
    setState(call.state);
  }
  function hush() { // a tap on Shachar while he speaks (with the speaker on, talking over him does not reach him)
    if (call.live) { liveHush(); live.skip = true; live.done = true; setState('listening'); }
    else if (talk) talk.stop();
  }

  /* sentences are read aloud as soon as each one is complete */
  function sentencer() {
    let done = 0, last = Promise.resolve(), t = 0, stopped = false;
    const parts = [], ctl = new AbortController();
    const c = call.server ? audio() : null;
    async function pcm(text) { // one sentence, the whole audio (it is made ~3x faster than it plays)
      const r = await fetch(server() + '/api/tts', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ text }), signal: ctl.signal });
      if (!r.ok) throw new Error('tts ' + r.status);
      const rate = +r.headers.get('X-Sample-Rate') || 24000, bytes = new Uint8Array(await r.arrayBuffer());
      const n = Math.floor(bytes.length / 2), buf = c.createBuffer(1, Math.max(1, n), rate), ch = buf.getChannelData(0), dv = new DataView(bytes.buffer, 0, n * 2);
      for (let i = 0; i < n; i++) ch[i] = dv.getInt16(i * 2, true) / 32768;
      return buf;
    }
    function play(text) {
      if (call.server) {
        const audioP = pcm(text).catch(() => null); // fetched right away, played in turn
        last = last.then(async () => {
          const buf = await audioP; if (stopped || !buf) return;
          if (call.state !== 'speaking') setState('speaking');
          cap('him', text);
          const src = c.createBufferSource(); src.buffer = buf; src.connect(analyser); parts.push(src);
          t = Math.max(t, c.currentTime + (speakerOut() ? .3 : .04)); src.start(t); t += buf.duration;
          await new Promise((res) => { src.onended = res; setTimeout(res, (t - c.currentTime) * 1000 + 400); });
        });
      } else { // the browser's own voice
        last = last.then(() => new Promise((res) => {
          if (stopped || !('speechSynthesis' in window)) return res();
          if (call.state !== 'speaking') setState('speaking');
          cap('him', text);
          const v = heVoice(), u = new SpeechSynthesisUtterance(text); if (v) u.voice = v; u.lang = v ? v.lang : 'he-IL'; u.rate = 1.05;
          u.onend = u.onerror = () => res();
          speechSynthesis.speak(u);
        }));
      }
    }
    return {
      push(full, final) {
        const said = speakable(full);
        const pieces = said.split(/(?<=[.!?…])\s+|\n+/).map((x) => x.trim()).filter(Boolean);
        const ready = final ? pieces.length : Math.max(0, pieces.length - 1); // the last piece may still be growing
        for (; done < ready; done++) if (pieces[done].replace(/[^֐-׿A-Za-z0-9]/g, '').length) play(pieces[done]);
      },
      finished: () => last,
      stop() { stopped = true; try { ctl.abort(); } catch (e) { /* */ } parts.forEach((p) => { try { p.stop(); } catch (e) { /* */ } }); try { speechSynthesis.cancel(); } catch (e) { /* */ } },
    };
  }
  let talk = null; // the answer being spoken now

  /* the open mic: one stream for the whole call; a short pause ends your turn */
  let noise = .01, hearing = false, quietSince = 0, loud = 0, pre = [], got = [];
  function onFrame(e) {
    const d = new Float32Array(e.inputBuffer.getChannelData(0));
    let sum = 0; for (let i = 0; i < d.length; i++) sum += d[i] * d[i];
    const rms = Math.sqrt(sum / d.length), now = performance.now();
    if (call.state !== 'speaking') noise = rms < noise ? rms : Math.min(.05, noise * 1.002);
    const th = Math.max(.016, noise * 3);
    pre.push(d); if (pre.length > 18) pre.shift(); // ~0.75 s said just before the voice was noticed (so the first words are kept)
    if (call.live) { liveFrame(d, rms); return; }
    if (call.muted) { loud = 0; return; }
    if (call.state === 'listening' || call.state === 'hearing') {
      level(Math.min(1, rms / .1));
      if (!hearing) {
        if (rms > th) { if (++loud >= 2) { hearing = true; got = pre.slice(); quietSince = 0; setState('hearing'); } } else loud = 0;
      } else {
        got.push(d);
        if (rms > th) quietSince = 0; else { quietSince = quietSince || now; if (now - quietSince > 700) turnOver(); }
        if (got.length * d.length / call.rate > 25) turnOver();
      }
    } else if (call.state === 'speaking' && call.server) { // barge-in: a clear voice while he speaks
      // not in his first moments, and only a voice that lasts (~0.3 s), so his own sound from a speaker does not cut him off
      if (now - call.spokeAt > 700 && rms > Math.max(.06, noise * 7)) {
        if (++loud >= 7) { loud = 0; if (talk) talk.stop(); talk = null; call.gen++; hearing = true; got = pre.slice(); quietSince = 0; cap('him', ''); setState('hearing'); }
      } else loud = Math.max(0, loud - 1);
    }
  }
  function turnOver() {
    const bufs = got; got = []; hearing = false; loud = 0; quietSince = 0;
    setState('transcribing'); level(0);
    const gen = ++call.gen;
    (async () => {
      let text = null;
      try {
        const r = await fetch(server() + '/api/stt', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ audio: await b64(wav(bufs, call.rate, 16000)), mime: 'audio/wav' }) });
        text = String((await r.json()).text || '').trim();
      } catch (e) { text = null; }
      if (!mode || gen !== call.gen) return;
      if (!text) { setState('listening'); return; }
      reply(text, gen);
    })();
  }
  async function reply(text, gen) {
    text = fixName(text);
    cap('you', text); cap('him', '');
    setState('thinking');
    talk = sentencer();
    const me = talk;
    const m = await C.ask(text, { voice: true, onPartial: (full) => { if (gen === call.gen && me === talk) me.push(full, false); } });
    if (!mode || gen !== call.gen || me !== talk) return;
    me.push(m ? m.text : 'סליחה, משהו השתבש. אפשר לנסות שוב?', true);
    await me.finished();
    if (!mode || gen !== call.gen) return;
    talk = null;
    if (call.server) setState('listening');
  }

  /* on a browser without the server (the public demo), turns go through the browser's speech recognition */
  async function browserLoop() {
    let misses = 0;
    while (mode) {
      setState('listening');
      const text = call.muted ? null : await listenBrowser({ waitMs: 9000 });
      if (!mode) break;
      if (!text) { if (!call.muted && ++misses >= 3) { endCall(); toast('לא שמעתי כלום, אז סיימתי את השיחה', 'info'); } else await new Promise((r) => setTimeout(r, call.muted ? 600 : 50)); continue; }
      misses = 0;
      const gen = ++call.gen;
      await reply(text, gen);
    }
  }

  /* ---------------- the live call ----------------
     One open line to the AI: the mic streams in, his voice streams out, and he starts answering about a second
     after you stop talking (no separate "write it down, then think, then read aloud" steps; measured 1.1-1.4 s in Hebrew).
     The AI server only hands out a one-time ticket (the key never comes here; the voice, tools and instructions
     are locked in the ticket). Words on both sides are written into the chat as they are said.
     Only speech is sent: noise and silence stay here (they set off false turns, and they are paid for).
     A line lasts about 10 minutes; before it closes the call moves to a new one and picks up where it was.
     If that fails too, the call goes on the old way (record, write down, answer, read aloud). */
  const live = { ws: null, t: 0, sources: [], until: 0, turn: null, you: '', him: '', greet: false, done: false, typed: false, tool: false,
    open: false, loud: 0, lastLoud: 0, handle: '', alt: 0, moving: false, moveT: 0, resuming: false };
  const toB64 = (u8) => { let s = ''; for (let i = 0; i < u8.length; i += 0x8000) s += String.fromCharCode.apply(null, u8.subarray(i, i + 0x8000)); return btoa(s); };
  const fromB64 = (b) => { const s = atob(b), u = new Uint8Array(s.length); for (let i = 0; i < s.length; i++) u[i] = s.charCodeAt(i); return u; };
  function liveSystem() {
    const A = S.account, kb = S.kb;
    const parts = kb.systemParts({ voice: true, addr: A ? A.mem.get('addr', 'n') : 'n', profile: A ? A.profileText({ voice: true }) : '' });
    const past = C.recent ? C.recent(6) : [];
    return parts.join('\n\n') + (past.length ? '\n\nהשיחה בצ׳אט עד עכשיו (להמשך טבעי, אל תחזור עליה):\n' + past.map((m) => (m.role === 'user' ? 'הסטודנט: ' : 'שחר: ') + m.text).join('\n') : '') +
      '\n\nבשיחה הזו אפשר גם לכתוב לך בצ׳אט: הודעה כתובה עונים בקול, כמו כל דבר אחר בשיחה.' +
      '\n\nמספרי חירום אומרים לאט וברור, ספרה אחרי ספרה: ער"ן אחת, שתיים, אפס, אחת. מד"א מאה ואחת.' +
      '\n\nשמיעה: הסטודנט מדבר עברית. רעש, מילה בודדת לא ברורה או מילים בשפה אחרת שנקלטו בטעות: אל תגיב עליהן בכלל. משפט שלא הבנת: בקש בקצרה לחזור עליו. ענה תמיד בעברית.';
  }
  /** opens a line (handle: the same conversation, on a new line) */
  async function liveConnect(handle) {
    const base = server();
    if (!base || !('WebSocket' in window) || !window.btoa) return false;
    const system = liveSystem();
    for (let alt = handle ? live.alt : 0; alt < 2; alt++) {
      let j = null;
      try { const r = await fetch(base + '/api/live', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ system, alt, handle: handle || '' }) }); j = await r.json(); if (!r.ok || !j.token) { if (j && j.more && !handle) continue; return false; } }
      catch (e) { return false; }
      if (!mode) return false;
      const ws = await liveOpen(j);
      if (ws) { liveUse(ws); live.alt = alt; return true; }
      if (handle || !j.more) return false; // a conversation is picked up only on the line it started on
    }
    return false;
  }
  function liveOpen(j) { // resolves with the open line (set up and ready), or null
    return new Promise((resolve) => {
      let settled = false, to = 0, ws;
      const done = (v) => { if (settled) return; settled = true; clearTimeout(to); resolve(v); };
      try { ws = new WebSocket(j.url + '?access_token=' + encodeURIComponent(j.token)); } catch (e) { return done(null); }
      ws.binaryType = 'arraybuffer';
      const dec = new TextDecoder();
      to = setTimeout(() => { try { ws.close(); } catch (e) { /* */ } done(null); }, 8000);
      ws.onopen = () => ws.send(JSON.stringify({ setup: { model: 'models/' + j.model } })); // the rest of the setup is locked in the ticket
      ws.onmessage = (ev) => {
        let m; try { m = JSON.parse(typeof ev.data === 'string' ? ev.data : dec.decode(ev.data)); } catch (e) { return; }
        if (m.setupComplete) return done(ws);
        if (live.ws === ws) onLive(m);
      };
      ws.onerror = () => done(null);
      ws.onclose = () => { if (!settled) done(null); else if (live.ws === ws) liveLost(); };
    });
  }
  function liveUse(ws) { // the new line takes over; the old one (if any) is closed quietly
    const old = live.ws; live.ws = ws; live.moving = false; clearTimeout(live.moveT); live.moveT = 0;
    if (old && old !== ws) { try { old.close(); } catch (e) { /* */ } }
  }
  const liveSend = (obj) => { try { if (live.ws && live.ws.readyState === 1) live.ws.send(JSON.stringify(obj)); } catch (e) { /* the line closed */ } };
  // the mic, 16 kHz 16-bit, ~40 ms at a time. Only speech goes out: a voice clearly above the room's noise opens the
  // line (with the moment just before it, so the first word is whole), and about a second of quiet closes it again.
  // While he speaks, the bar is higher, so his own sound from a speaker does not cut him off but a real voice does.
  function liveFrame(d, rms) {
    if (call.muted) return;
    const now = performance.now(), speaking = now < live.until;
    const typing = document.activeElement === C.input && C.input.value.trim(); // keys being typed are not words said
    if (typing) { liveClose(); return; }
    const th = speaking ? Math.max(.05, noise * 6) : Math.max(.014, noise * 3);
    if (rms > th) { live.loud++; live.lastLoud = now; } else live.loud = 0;
    if (!speaking) level(Math.min(1, rms / .1));
    if (!live.open) {
      if (live.loud < 2) return;
      live.open = true; call.lastAct = Date.now();
      pre.slice(-8, -1).forEach(liveAudio);
    } else if (now - live.lastLoud > 1100) { liveClose(); return; }
    liveAudio(d);
  }
  function liveAudio(d) {
    const ratio = call.rate / 16000, n = Math.floor(d.length / ratio), pcm = new Int16Array(n);
    for (let i = 0; i < n; i++) { const a = Math.floor(i * ratio), b = Math.min(d.length, Math.floor((i + 1) * ratio)); let s = 0; for (let k = a; k < b; k++) s += d[k]; const v = Math.max(-1, Math.min(1, s / Math.max(1, b - a))); pcm[i] = v < 0 ? v * 32768 : v * 32767; }
    liveSend({ realtimeInput: { audio: { data: toB64(new Uint8Array(pcm.buffer)), mimeType: 'audio/pcm;rate=16000' } } });
  }
  function liveClose() { // the voice stopped: tell the line, so it ends the turn at once and nothing more is sent
    if (!live.open) return;
    live.open = false; live.loud = 0;
    liveSend({ realtimeInput: { audioStreamEnd: true } });
  }
  function livePlay(b64) { // 24 kHz 16-bit from the model, played in order as it arrives
    const c = audio(), u = fromB64(b64), n = u.length >> 1;
    if (!n) return;
    const buf = c.createBuffer(1, n, 24000), ch = buf.getChannelData(0), dv = new DataView(u.buffer, 0, n * 2);
    for (let i = 0; i < n; i++) ch[i] = dv.getInt16(i * 2, true) / 32768;
    const src = c.createBufferSource(); src.buffer = buf; src.connect(analyser);
    const freed = speakerOut(); // the phone moves him to the loud speaker: give it a moment
    const start = Math.max(live.t, c.currentTime + (freed ? .3 : live.sources.length ? .02 : .08)); // a small cushion at the start of a turn
    src.start(start); live.t = start + buf.duration; live.sources.push(src);
    live.until = performance.now() + (live.t - c.currentTime) * 1000 + 250;
    if (call.state !== 'speaking') setState('speaking');
    src.onended = () => { live.sources = live.sources.filter((x) => x !== src); if (!live.sources.length && live.done && mode) setState('listening'); };
  }
  function liveHush() { live.sources.forEach((s) => { try { s.onended = null; s.stop(); } catch (e) { /* */ } }); live.sources = []; live.t = 0; live.until = 0; }
  const turn = () => (live.turn = live.turn || C.voiceTurn());
  function liveTurnOver() {
    if (live.turn) live.turn.end();
    live.turn = null; live.you = ''; live.him = ''; live.greet = false; live.typed = false;
    live.done = true; live.skip = false;
    if (!live.sources.length && mode) setState('listening');
    if (live.moving) setTimeout(liveMoveNow, 0); // the line is about to close: move now, between turns
  }
  function onLive(m) {
    if (m.sessionResumptionUpdate) { const u = m.sessionResumptionUpdate; if (u.resumable && u.newHandle) live.handle = u.newHandle; }
    if (m.goAway) liveMove(m.goAway.timeLeft);
    const sc = m.serverContent;
    if (sc) {
      if (sc.interrupted) { liveHush(); live.done = true; live.skip = false; } // you started talking over him: he stops at once
      if (sc.inputTranscription && sc.inputTranscription.text && !live.typed) {
        live.you += sc.inputTranscription.text;
        // a stray word or two heard as Spanish or English with no Hebrew at all (noise in the room, 2026-11-29: "Venga")
        // is not written down as the student's words; real speech shows as soon as it has Hebrew in it
        const said = fixName(live.you.trim()), stray = !/[\u0590-\u05FF]/.test(said) && said.split(/\s+/).length <= 3;
        if (!stray) { cap('you', said); cap('him', ''); if (!live.greet) turn().you(said); }
        if (call.state === 'listening') setState('hearing');
      }
      if (sc.modelTurn && sc.modelTurn.parts && !live.skip) sc.modelTurn.parts.forEach((p) => { if (p.inlineData && p.inlineData.data) { live.done = false; livePlay(p.inlineData.data); } }); // skip: the rest of a turn you stopped
      if (sc.outputTranscription && sc.outputTranscription.text) {
        live.him += sc.outputTranscription.text; cap('him', fixName(live.him.trim()));
        if (!live.greet) turn().him(fixName(live.him));
      }
      if (sc.turnComplete && !live.tool) liveTurnOver(); // a turn that only asked for a lookup goes on with its answer
    }
    if (m.toolCall && m.toolCall.functionCalls) liveTools(m.toolCall.functionCalls);
  }
  async function liveTools(calls) { // he looks something up in the college folder (the same tools as the chat, on the server)
    live.tool = true; setState('checking');
    const out = await Promise.all(calls.map(async (fc) => {
      try {
        const r = await fetch(server() + '/api/tool', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ name: fc.name, args: fc.args || {} }) });
        const j = await r.json();
        return { id: fc.id, name: fc.name, response: { output: r.ok ? j.result : { error: 'not available' } } };
      } catch (e) { return { id: fc.id, name: fc.name, response: { output: { error: 'not available' } } }; }
    }));
    live.tool = false;
    liveSend({ toolResponse: { functionResponses: out } });
    if (mode && call.state === 'checking') setState('thinking');
  }
  /* a line lasts about 10 minutes: the server says so a little before ("goAway"). The call moves to a new line
     with the conversation's handle, between turns (or just before the time is up), so nothing said is cut. */
  const liveIdle = () => live.done && !live.tool && !live.sources.length && !live.open;
  function liveMove(left) {
    if (live.moving || !mode || !call.live) return;
    live.moving = true;
    const ms = Math.max(0, (parseFloat(String(left || '')) || 8) * 1000 - 2500);
    if (liveIdle()) liveMoveNow(); else live.moveT = setTimeout(liveMoveNow, ms);
  }
  function liveMoveNow() {
    if (!live.moving || !mode || !call.live) return;
    clearTimeout(live.moveT); live.moveT = 0;
    if (live.handle) liveResume(); // with no handle yet there is nothing to pick up; the close falls back below
  }
  async function liveResume() {
    if (live.resuming) return false;
    live.resuming = true;
    let ok = false;
    for (let k = 0; k < 3 && !ok && mode && call.live; k++) {
      if (k) await new Promise((r) => setTimeout(r, [0, 1000, 3000][k]));
      ok = await liveConnect(live.handle);
    }
    live.resuming = false;
    if (!ok && mode && call.live) liveDropped();
    else if (ok && mode && liveIdle()) setState('listening');
    return ok;
  }
  function liveLost() { // the line closed by itself (time, network): the same conversation on a new line, if it can
    live.ws = null; live.open = false;
    if (!mode || !call.live) return;
    if (live.turn) live.turn.end();
    live.turn = null; live.you = live.him = ''; live.done = true; live.tool = false;
    if (live.handle) { setState('connecting'); liveResume(); } else liveDropped();
  }
  function liveDropped() { // no line at all: the call goes on the old way
    const ws = live.ws; live.ws = null; liveHush();
    if (live.turn) live.turn.end();
    live.turn = null; live.you = live.him = '';
    if (!mode) return;
    call.live = false;
    toast('החיבור המהיר נותק, ממשיכים בשיחה רגילה', 'info');
    setState('listening');
    try { ws && ws.close(); } catch (e) { /* */ }
  }
  function liveEnd() {
    const ws = live.ws; live.ws = null;
    liveHush();
    if (live.turn) live.turn.end();
    live.turn = null; live.you = live.him = ''; live.greet = false;
    live.open = false; live.loud = 0; live.handle = ''; live.moving = false; clearTimeout(live.moveT); live.moveT = 0;
    try { if (ws) ws.close(); } catch (e) { /* */ }
  }
  /** a message typed during the call is answered by voice */
  function liveType(text) {
    liveHush();
    if (live.turn) live.turn.end();
    live.turn = null; live.you = ''; live.him = ''; live.typed = true; live.done = false;
    turn().you(text); cap('you', text); cap('him', '');
    setState('thinking');
    liveSend({ realtimeInput: { text } });
  }

  async function startCall() {
    if (mode) return;
    if (!canListen()) { toast('הדפדפן הזה לא מאפשר דיבור. אפשר לנסות ב-Chrome או ב-Edge', 'warn'); return; }
    const c = audio();
    stopSpeaking();
    mode = true; call.muted = false; call.gen = 0; call.server = !!(server() && micOK()); call.live = false;
    ui.hidden = false; ui.classList.remove('mini'); document.documentElement.classList.add('in-call');
    $c('.call-orb img').src = face(); cap('you', ''); cap('him', ''); callViz('');
    $c('[data-call="mute"]').setAttribute('aria-pressed', 'false'); ui.classList.remove('muted');
    setState('connecting');
    call.t0 = call.lastAct = Date.now(); tick(); call.timer = setInterval(tick, 1000);
    wake();
    paintSpeaker();
    // once: with the speaker on, talking does not cut him off, a tap does
    if (coarse() && call.speaker && call.server && !S.store.get('speakerTip', false)) {
      S.store.set('speakerTip', true);
      setTimeout(() => { if (mode && call.speaker) toast('הרמקול פועל, אז שומעים את שחר חזק. כדי לעצור אותו באמצע, נוגעים בו', 'info'); }, 5000);
    }
    const lineP = call.server ? liveConnect() : Promise.resolve(false);
    if (call.server) {
      const ok = await micOn();
      if (ok === 'denied') { endCall(); toast('צריך לאשר גישה למיקרופון כדי לדבר עם שחר', 'warn'); return; }
      if (!mode) return;
    }
    meter();
    // he picks up first, like a phone call
    const name = S.account && S.account.nameHe ? S.account.nameHe() : '';
    const line = await Promise.race([lineP, new Promise((r) => setTimeout(() => r('late'), 6500))]);
    if (line === 'late') lineP.then((v) => { if (v && !call.live) liveEnd(); });
    if (!mode) { if (line === true) liveEnd(); return; }
    if (line === true) {
      call.live = true; live.greet = true; live.done = false;
      setState('thinking');
      liveSend({ realtimeInput: { text: '(השיחה התחילה עכשיו. ענה רק בברכה קצרה אחת' + (name ? ' בשם ' + name : '') + ' ושאלה במה אפשר לעזור.)' } });
      return; // from here the line listens and answers by itself
    }
    const hello = (name ? 'היי ' + name + ', ' : 'היי, ') + 'כאן שחר. במה אפשר לעזור?';
    const gen = ++call.gen;
    talk = sentencer(); talk.push(hello, true);
    await talk.finished();
    if (!mode || gen !== call.gen) return;
    talk = null;
    if (call.server) setState('listening'); else browserLoop();
  }
  function endCall() {
    if (!mode) return;
    mode = false; call.gen++;
    liveEnd(); call.live = false; ui.classList.remove('mini'); document.documentElement.classList.remove('in-call-mini');
    unwake();
    if (talk) { talk.stop(); talk = null; }
    if (rec) rec.cancel();
    micOff();
    clearInterval(call.timer); cancelAnimationFrame(meterRAF); level(0);
    hearing = false; got = []; pre = [];
    ui.hidden = true; document.documentElement.classList.remove('in-call');
    callViz('');
    stopSpeaking();
  }
  function meter() { // the orb breathes with whoever is speaking
    cancelAnimationFrame(meterRAF);
    const data = new Uint8Array(analyser ? analyser.fftSize : 32);
    (function frame() {
      if (!mode) return;
      if (call.state === 'speaking' && analyser) {
        analyser.getByteTimeDomainData(data);
        let s = 0; for (let i = 0; i < data.length; i++) { const x = (data[i] - 128) / 128; s += x * x; }
        level(Math.min(1, Math.sqrt(s / data.length) * 4));
      } else if (call.state !== 'listening' && call.state !== 'hearing') level(0);
      meterRAF = requestAnimationFrame(frame);
    })();
  }
  function toggleMute() {
    const b = $c('[data-call="mute"]');
    call.muted = !call.muted; b.setAttribute('aria-pressed', String(call.muted)); ui.classList.toggle('muted', call.muted);
    b.querySelector('small').textContent = call.muted ? 'מושתק' : 'השתקה';
    if (call.muted) { hearing = false; got = []; if (rec) rec.cancel(); if (call.live) liveClose(); }
    mic.classList.toggle('muted', call.muted);
    setState(call.state);
  }
  /* small: a floating bubble that shows the call is on, while the page can be scrolled, read and typed in */
  function mini(on) {
    ui.classList.toggle('mini', on);
    document.documentElement.classList.toggle('in-call', !on);
    document.documentElement.classList.toggle('in-call-mini', on);
    ui.setAttribute('aria-modal', on ? 'false' : 'true');
  }
  ui.addEventListener('click', (e) => {
    const b = e.target.closest('[data-call]');
    if (!b) { // a tap on the bubble opens the call again; a tap on Shachar while he speaks stops him
      if (ui.classList.contains('mini')) mini(false);
      else if (e.target.closest('.call-orb') && call.state === 'speaking') hush();
      return;
    }
    const k = b.dataset.call;
    if (k === 'end') endCall();
    if (k === 'min') mini(!ui.classList.contains('mini'));
    if (k === 'mute') toggleMute();
    if (k === 'speaker') toggleSpeaker();
  });
  addEventListener('keydown', (e) => { if (mode && e.key === 'Escape') endCall(); });
  document.addEventListener('click', (e) => { const b = e.target.closest('[data-c="voice"]'); if (b) { if (mode) endCall(); else startCall(); } });
  addEventListener('pagehide', () => { endCall(); if (rec) rec.cancel(); stopSpeaking(); });

  S.voice = { speak, stopSpeaking, listen, startCall, endCall, startMode: startCall, endMode: endCall, mini, get on() { return mode; }, get state() { return call.state; }, get live() { return !!call.live; },
    get speaker() { return !!call.speaker; }, get micOpen() { return !!call.stream; } };
})();
