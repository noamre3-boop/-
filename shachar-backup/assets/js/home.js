/* Home page: product-window demo, carousels, integration map, memory, team. */
(function () {
  'use strict';
  const { $, $$, esc, sleep, icon, hydrateIcons, toast, reduced, kb, local } = window.Shachar;

  const PEOPLE = {
    shachar: { name: 'שחר', av: 'assets/img/owl-face.webp', bot: true },
    noa: { name: 'נועה', av: 'assets/img/av-noa.webp' },
    yossi: { name: 'יוסי', av: 'assets/img/av-yossi.webp' },
    rina: { name: 'רינה', av: 'assets/img/av-rina.webp' },
    daniel: { name: 'דניאל', av: 'assets/img/av-daniel.webp' },
    maya: { name: 'מאיה', av: 'assets/img/av-maya.webp' },
    tamar: { name: 'תמר', av: 'assets/img/av-tamar.webp' },
    me: { name: 'אני', av: null },
  };
  const M = (s) => s.replace(/@([֐-׿\w-]+)/g, '<span class="mention">@$1</span>').replace(/#([֐-׿\w-]{2,}[֐-׿\w])/g, '<span class="chan-ref">#$1</span>');

  function msgHTML(m) {
    const p = PEOPLE[m.who] || PEOPLE.me;
    const av = p.av ? '<img src="' + p.av + '" alt="' + esc(p.name) + '">' : icon('user');
    const body = (m.html ? m.html : (Array.isArray(m.text) ? m.text : [m.text]).map((t) => '<p>' + M(esc(t)) + '</p>').join(''));
    return '<div class="msg"><span class="av' + (p.bot ? ' bot' : '') + '"' + (p.av ? '' : ' style="display:grid;place-items:center;color:#667"') + '>' + av + '</span><div style="min-width:0"><div class="who"><b>' + esc(p.name) + '</b>' + (p.bot ? '<span class="app-tag">AI</span>' : '') + '<time>' + esc(m.t || '') + '</time></div>' + body + (m.extra || '') + '</div></div>';
  }

  /* ---------------- scripted conversations (a student's view; demo data) ---------------- */
  const src = (t) => '<span class="src">' + icon('book') + esc(t) + '</span>';
  const weekCard =
    '<div class="attach"><div class="attach-head"><span>השבוע שלי</span><span>3 מטלות</span></div>' +
    '<div class="attach-row"><span class="chip">יום ג׳</span><span><b>הצעת מחקר</b> · שיטות מחקר</span><span class="chip">בעבודה</span></div>' +
    '<div class="attach-row"><span class="chip">יום ה׳</span><span><b>Reading quiz 3</b> · אנגלית אקדמית</span><span class="chip">עוד לא התחלתי</span></div>' +
    '<div class="attach-row"><span class="chip">8.12</span><span><b>טיוטת סקירת ספרות</b> · כתיבה אקדמית</span><span class="chip">עוד לא התחלתי</span></div></div>';
  /* 2026-11-30: the explanation shows a moving visual (two groups, the same mean, a different spread: the numbers as the
     chat's own visual computes them), the practice question is a study-mode card the student taps, and the call has
     its live call bar */
  const SPREAD = [
    { name: 'קבוצה א׳', c: '#2b6fd6', v: [66, 68, 70, 72, 74] },
    { name: 'קבוצה ב׳', c: '#e0703f', v: [46, 58, 70, 82, 94] },
  ];
  const POS = (v) => ((v - 40) / 60 * 100).toFixed(2) + '%';
  const sdOf = (a) => { const m = a.reduce((x, y) => x + y, 0) / a.length; return Math.sqrt(a.reduce((x, y) => x + (y - m) * (y - m), 0) / a.length); };
  const sdText = (v) => (v < 10 ? v.toFixed(1) : String(Math.round(v)));
  function tween(ms, f) { // eased 0 -> 1; at once under reduced motion
    return new Promise((done) => {
      if (!ms || reduced()) { f(1); done(); return; }
      const t0 = performance.now();
      (function step(t) { const p = Math.min(1, Math.max(0, (t - t0) / ms)); f(1 - Math.pow(1 - p, 3)); if (p < 1) requestAnimationFrame(step); else done(); })(t0);
    });
  }
  const sdCard =
    '<div class="attach viz-sd"><div class="attach-head"><span>אותו ממוצע (70), פיזור שונה</span><span>סטיית תקן</span></div>' +
    SPREAD.map((g) => '<div class="sd-row" style="--c:' + g.c + '"><span class="sd-name">' + g.name + '</span><div class="sd-line"><i class="sd-mean"></i>' +
      '<i class="sd-span" style="--a:' + POS(Math.min(...g.v)) + ';--b:' + POS(Math.max(...g.v)) + '"></i>' +
      g.v.map((v, k) => '<i class="sd-dot" style="--x:' + POS(v) + ';transition-delay:' + (k * 0.07).toFixed(2) + 's"></i>').join('') +
      '</div><b class="sd-val" data-sd="' + sdOf(g.v) + '">0</b></div>').join('') +
    '<div class="sd-axis"><i></i><div><span>40</span><span>70</span><span>100</span></div><i></i></div></div>';
  async function spreadGo(node, instant) {
    if (!instant) await sleep(250);
    $$('.sd-line', node).forEach((l) => l.classList.add('go'));
    const vals = $$('[data-sd]', node);
    await tween(instant ? 0 : 1100, (p) => vals.forEach((n) => { n.textContent = sdText(+n.dataset.sd * p); }));
  }
  const quizCard =
    '<div class="attach quiz" data-quiz><div class="attach-head"><span class="mode">' + icon('target') + 'מצב לימוד</span><span>שאלה 1 מתוך 3</span></div>' +
    '<p class="q">הממוצע 50 וסטיית התקן 5. מה ציון התקן (z) של 40?</p><div class="opts">' +
    ['−1', '−2', '2', '0.5'].map((t, k) => '<span' + (k === 1 ? ' data-ok' : '') + '>' + t + '</span>').join('') + '</div></div>';
  function pickRight(log) { // the student taps the right answer on the card
    const q = $$('[data-quiz]', log).pop();
    if (!q) return;
    const ok = $('[data-ok]', q);
    ok.classList.add('ok', 'tap');
    $$('.opts span', q).forEach((s) => { if (s !== ok) s.classList.add('dim'); });
  }
  const progCard =
    '<div class="attach prog"><div class="prog-top"><b>ציוני תקן</b><span class="xp">' + icon('star') + '+10 נק׳</span></div>' +
    '<div class="bar"><i data-bar style="width:60%"></i></div><small><span data-pct>60</span>% מהנושא · עוד שאלה אחת לסיום</small></div>';
  async function progGo(node, instant) {
    const bar = $('[data-bar]', node), pct = $('[data-pct]', node);
    if (!instant) await sleep(350);
    await tween(instant ? 0 : 1000, (p) => { const v = Math.round(60 + 20 * p); bar.style.width = v + '%'; pct.textContent = v; });
  }
  const examCard = '<div class="attach exam"><div class="ex-date"><small>ינו׳</small><b>20</b></div><div><b>פסיכולוגיה התפתחותית · מועד א׳</b><span>09:00 · בניין 5, אולם 2</span></div></div>';
  const callBar = '<div class="callbar" data-callbar><span class="cb-orb"><img src="assets/img/owl-face.webp" alt=""></span>' +
    '<span class="cb-txt"><b>שיחה קולית עם שחר</b><small data-cbs>מקשיב…</small></span>' +
    '<span class="cb-wave" aria-hidden="true"><i></i><i></i><i></i><i></i><i></i></span><span class="cb-time" data-cbt>00:00</span><span class="cb-end">סיום</span></div>';
  const said = '<span class="src">' + icon('sound') + 'נאמר בקול</span>';

  const SCENES = [
    { ch: 'שחר', dm: true, members: 2, day: 'היום', msgs: [
      { who: 'maya', t: '08:02', text: 'בוקר! מה יש לי השבוע?' },
      { who: 'shachar', t: '08:02', text: 'בוקר טוב! אלה המטלות הקרובות:', extra: weekCard },
      { who: 'shachar', t: '08:03', text: 'ועוד משהו: בסטטיסטיקה ב׳ הנוכחות שלך 71%. בקורס עם חובת נוכחות מותר להיעדר עד 20% מהמפגשים. היעדרות בגלל מילואים או מחלה לא נספרת, אם מגישים אישור לרכזת בתוך 14 יום.', extra: src('נוכחות בשיעורים · תקנון הלימודים') },
      { who: 'maya', t: '08:05', text: 'וואו, לא שמתי לב. תודה! 🙏' },
    ] },
    { ch: 'שחר', dm: true, members: 2, day: 'יום שלישי', msgs: [
      { who: 'maya', t: '18:40', text: 'נכשלתי במבחן בסטטיסטיקה 😕 מה האפשרויות שלי עכשיו?' },
      { who: 'shachar', t: '18:40', text: 'זה קורה, ויש מה לעשות. אפשר להיבחן במועד ב׳, וההרשמה אליו בפורטל האישי עד 5 ימים לפני הבחינה. הציון האחרון הוא הקובע. בינתיים אפשר לתרגל איתי את הנושאים שהיו קשים.', extra: src('מועדי בחינה · תקנון הלימודים') },
      { who: 'maya', t: '18:42', text: 'ואם אני במילואים בשבוע של מועד ב׳?' },
      { who: 'shachar', t: '18:42', text: 'אז מגיע לך מועד מיוחד. מגישים בקשה בפורטל האישי בתוך 7 ימים מהבחינה שהוחמצה, עם אישור השירות. להכין לך נוסח לבקשה?', extra: src('מועד מיוחד · תקנון הלימודים') },
      { who: 'maya', t: '18:43', text: 'כן בבקשה 🙏' },
      { who: 'shachar', t: '18:43', text: 'הנה נוסח מוכן עם פרטי הקורס והמועד. מעתיקים לפורטל, מצרפים את אישור השירות, וזהו. בהצלחה!', extra: '<div class="acts"><span class="go">העתקת הנוסח</span><span>העברה לרכזת</span></div>' },
    ] },
    { ch: 'סטטיסטיקה-ב', members: 38, day: 'יום שני', msgs: [
      { who: 'daniel', t: '21:14', text: '@שחר לא הבנתי מה זה סטיית תקן 🙈 ומחר יש תרגול' },
      { who: 'shachar', t: '21:14', text: 'סטיית תקן אומרת כמה הנתונים מפוזרים סביב הממוצע. הנה שתי קבוצות עם אותו ממוצע:', extra: sdCard, after: spreadGo },
      { who: 'shachar', t: '21:15', text: 'רוצה לבדוק את עצמך בשאלה אחת?', extra: '<div class="acts"><span class="go">שאלת תרגול</span><span>קורס קצר בסטטיסטיקה</span></div>' },
      { who: 'daniel', t: '21:16', text: 'יאללה' },
      { who: 'shachar', t: '21:16', text: 'שאלה ראשונה, בלי לחץ:', extra: quizCard },
      { pick: true },
      { who: 'shachar', t: '21:17', text: 'נכון! 40 נמצא שתי סטיות תקן מתחת לממוצע. בהצלחה מחר.', extra: progCard, after: progGo },
    ] },
    { ch: 'שחר', dm: true, members: 2, day: 'שיחה קולית · היום', call: true, msgs: [
      { who: 'maya', t: '17:30', text: '🎙️ שחר, מתי המבחן הבא שלי?' },
      { who: 'shachar', t: '17:30', text: 'ב-20 בינואר, בפסיכולוגיה התפתחותית. בשעה 9:00, בבניין 5, אולם 2.', extra: examCard + said },
      { who: 'maya', t: '17:31', text: '🎙️ ואיך אני עומדת בקורס הזה?' },
      { who: 'shachar', t: '17:31', text: 'מצוין: 91 בבוחן הראשון ונוכחות של 95%. אפשר לעבור יחד על הנושאים למבחן כבר השבוע.', extra: said },
      { who: 'maya', t: '17:31', text: '🎙️ סבבה, תודה!' },
    ] },
  ];

  /* ---------------- product window ---------------- */
  function demo() {
    const root = $('#demo');
    if (!root) return;
    const log = $('[data-log]', root), tabs = $$('.tab', root), ind = $('.tab-ind', root);
    const title = $('[data-chan-title]', root), members = $('[data-members]', root), side = $('[data-side]', root);
    const form = $('[data-form]', root), input = $('[data-input]', root), composer = $('[data-composer]', root);
    let cur = -1, token = 0, timer = null, live = false, progT = null;

    function placeInd() {
      const t = tabs[Math.max(cur, 0)];
      if (!t || !ind) return;
      const r = t.getBoundingClientRect(), pr = t.parentElement.getBoundingClientRect();
      ind.style.width = r.width + 'px';
      ind.style.insetInlineStart = (pr.right - r.right) + 'px';
    }
    addEventListener('resize', placeInd, { passive: true });

    function setChannel(sc) {
      title.innerHTML = sc.dm ? '<span class="av" style="width:20px;height:20px;border-radius:5px;overflow:hidden;display:inline-block;vertical-align:-4px;margin-inline-end:6px"><img src="assets/img/owl-face.webp" alt="" style="width:100%;height:100%"></span>שחר' : esc(sc.ch);
      members.textContent = sc.members;
      $$('.it[data-ch]', side).forEach((it) => it.classList.toggle('on', it.dataset.ch === sc.ch));
      input.placeholder = sc.dm ? 'הודעה לשחר…' : 'הודעה ל' + sc.ch + '… (נסו לתייג את @שחר)';
    }
    function scrollEnd() { log.scrollTop = log.scrollHeight; }
    function append(html) { const d = document.createElement('div'); d.innerHTML = html; const el = d.firstChild; log.appendChild(el); scrollEnd(); return el; }
    function typing(who) {
      return append('<div class="msg" data-typing><span class="av bot"><img src="' + PEOPLE[who].av + '" alt=""></span><div><div class="who"><b>' + esc(PEOPLE[who].name) + '</b>' + (PEOPLE[who].bot ? '<span class="app-tag">AI</span>' : '') + '</div><span class="typing"><i></i><i></i><i></i></span></div></div>');
    }

    async function play(i, opts) {
      const my = ++token;
      cur = i; live = false;
      tabs.forEach((t, k) => t.setAttribute('aria-selected', String(k === i)));
      placeInd();
      // phone: tabs are a scrolling row, keep the active one in view without moving the page
      const bar = tabs[i].parentElement;
      if (bar.scrollWidth > bar.clientWidth + 2) {
        const tr = tabs[i].getBoundingClientRect(), br = bar.getBoundingClientRect();
        bar.scrollBy({ left: (tr.left + tr.width / 2) - (br.left + br.width / 2), behavior: reduced() ? 'auto' : 'smooth' });
      }
      ind && ind.style.setProperty('--p', 0);
      const sc = SCENES[i];
      setChannel(sc);
      log.innerHTML = (sc.call ? callBar : '') + '<div class="spacer"></div><div class="chan-day"><span>' + esc(sc.day) + '</span></div>';
      const instant = (opts && opts.instant) || reduced();
      const cb = sc.call && $('[data-callbar]', log);
      if (cb) { // the call's own bar: who is talking, and the time
        let secs = 0; const tEl = $('[data-cbt]', cb);
        const tick = setInterval(() => { if (my !== token || !cb.isConnected) { clearInterval(tick); return; } secs++; tEl.textContent = '00:' + String(Math.min(59, secs)).padStart(2, '0'); }, 1000);
      }
      const talk = (bot) => { if (!cb) return; cb.classList.toggle('talk', bot); $('[data-cbs]', cb).textContent = bot ? 'שחר מדבר…' : 'מקשיב…'; };
      for (const m of sc.msgs) {
        if (my !== token) return;
        if (m.pick) { if (!instant) await sleep(1100); if (my !== token) return; pickRight(log); if (!instant) await sleep(700); continue; }
        const isBot = PEOPLE[m.who].bot;
        talk(isBot);
        if (!instant) {
          if (isBot) { const ty = typing(m.who); await sleep(900 + Math.min(1400, (m.text || '').length * 9)); ty.remove(); }
          else await sleep(650);
          if (my !== token) return;
        }
        const node = append(msgHTML(m));
        if (m.after) { await m.after(node, instant); scrollEnd(); if (my !== token) return; }
        if (!instant) await sleep(500);
      }
      talk(false);
      if (my !== token) return;
      // progress then auto-advance
      clearInterval(progT);
      const t0 = performance.now(), dur = 6500;
      progT = setInterval(() => {
        if (my !== token || live) { clearInterval(progT); return; }
        const p = Math.min(1, (performance.now() - t0) / dur);
        ind && ind.style.setProperty('--p', p);
        if (p >= 1) { clearInterval(progT); if (inView) play((cur + 1) % SCENES.length); }
      }, 60);
    }

    tabs.forEach((t, k) => t.addEventListener('click', () => { clearInterval(progT); play(k); }));
    tabs.forEach((t, k) => t.addEventListener('keydown', (e) => {
      if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
        e.preventDefault();
        const n = (k + (e.key === 'ArrowLeft' ? 1 : -1) + tabs.length) % tabs.length;
        tabs[n].focus(); tabs[n].click();
      }
    }));

    // live composer → local model
    input.addEventListener('input', () => composer.classList.toggle('has-text', !!input.value.trim()));
    input.addEventListener('focus', () => { live = true; clearInterval(progT); token++; });
    let busy = false;
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      const q = input.value.trim();
      if (!q || busy) return;
      busy = true; live = true; token++;
      input.value = ''; composer.classList.remove('has-text');
      const now = new Date().toLocaleTimeString('he-IL', { hour: '2-digit', minute: '2-digit' });
      append(msgHTML({ who: 'me', t: now, text: q }));
      const ty = typing('shachar');
      const tyText = $('.typing', ty);
      try {
        const res = await kb.answer(q.replace(/@שחר/g, '').trim(), { onTick: (s) => { if (s > 3 && tyText) tyText.setAttribute('title', 'שחר חושב… ' + Math.round(s) + ' שנ׳'); } });
        ty.remove();
        const srcs = (res.hits || []).slice(0, 2).map((h) => src(h.doc.title + ' · ' + h.h)).join(' ');
        const modeTag = res.mode === 'llm' ? '<span class="src" style="border-color:rgba(12,163,12,.3)">' + icon('cpu') + 'נענה עם AI</span>'
          : res.mode === 'extract' ? '<span class="src">' + icon('book') + 'ציטוט מהמקור (הדגמה)</span>' : '';
        append(msgHTML({ who: 'shachar', t: new Date().toLocaleTimeString('he-IL', { hour: '2-digit', minute: '2-digit' }), text: res.text, extra: '<div class="chips" style="gap:6px;margin-top:2px">' + srcs + modeTag + '</div>' }));
      } catch (err) {
        ty.remove();
        append(msgHTML({ who: 'shachar', t: '', text: 'משהו השתבש בחיבור. נסו שוב, או פתחו את "שאלו את שחר".' }));
      } finally { busy = false; }
    });

    let inView = true, started = false;
    if ('IntersectionObserver' in window) {
      new IntersectionObserver((en) => {
        inView = en[0].isIntersecting;
        if (inView && !started) { started = true; play(0); }
      }, { threshold: .25 }).observe(root);
    } else { started = true; play(0); }
    requestAnimationFrame(placeInd);
  }

  /* ---------------- integration constellation ---------------- */
  const SYS = [
    { n: 'ציונים', i: 'cap', c: '#2b5cff', hot: true }, { n: 'מטלות', i: 'book', c: '#f98012', hot: true }, { n: 'תקנון', i: 'file', c: '#0e7c66', hot: true },
    { n: 'לוח בחינות', i: 'calendar', c: '#25a35a' }, { n: 'מלגות', i: 'card', c: '#6b4ce6' }, { n: 'אנשי קשר', i: 'phone', c: '#0a64c8' },
  ];
  const MISC = ['calendar', 'mail', 'phone', 'chart', 'pie', 'folder', 'file', 'globe', 'library', 'db', 'shield', 'users', 'clock', 'inbox', 'key', 'flag', 'target', 'route', 'star', 'log', 'gauge', 'video', 'mic', 'hand'];
  const MISC_C = ['#e0703f', '#0a64c8', '#2b5cff', '#8a5cf6', '#d03b3b', '#0e7c66', '#555', '#1f9bd1', '#c98a00', '#6b4ce6', '#25a35a', '#ff5d8f'];
  function constellation() {
    const host = $('[data-constel]');
    if (!host) return;
    const W = 560, H = 520, cx = 280, cy = 330; // antenna tip of the owl roughly here
    const hot = [[150, 168], [280, 120], [404, 172]];
    const ring = [];
    // arc-ish cloud of points above the owl
    let seed = 7; const rnd = () => (seed = (seed * 9301 + 49297) % 233280) / 233280;
    for (let r = 0; r < 4; r++) {
      const rad = 150 + r * 52, count = 7 + r * 3;
      for (let k = 0; k < count; k++) {
        const a = Math.PI * (0.06 + 0.88 * (k + .5) / count) + (rnd() - .5) * .08;
        const x = cx - Math.cos(a) * rad * 1.08, y = cy - 40 - Math.sin(a) * rad * .92;
        if (y > 300 && Math.abs(x - cx) < 170) continue;
        if (hot.some(([hx, hy]) => Math.hypot(hx - x, hy - y) < 56)) continue;
        ring.push([x, y, r]);
      }
    }
    const svg = $('svg.links', host);
    let paths = '';
    hot.forEach(([x, y]) => { paths += '<path d="M' + x + ' ' + (y + 26) + ' Q ' + ((x + cx) / 2) + ' ' + (y + 120) + ' ' + cx + ' ' + (cy - 92) + '"/>'; });
    svg.innerHTML = paths;
    const frag = document.createDocumentFragment();
    hot.forEach(([x, y], k) => {
      const s = SYS[k];
      const d = document.createElement('span');
      d.className = 'node hot';
      d.style.cssText = 'left:' + (x / W * 100) + '%;top:' + (y / H * 100) + '%;--c:' + s.c + ';--d:' + (k * .7) + 's';
      d.innerHTML = icon(s.i) + '<span class="lbl">' + esc(s.n) + '</span>';
      frag.appendChild(d);
    });
    ring.forEach(([x, y, r], k) => {
      const d = document.createElement('span');
      const isSys = k % 9 === 2 && SYS[3 + (k % 3)];
      const s = isSys ? SYS[3 + (k % 3)] : null;
      d.className = 'node';
      const size = r === 0 ? 34 : r === 1 ? 30 : r === 2 ? 26 : 22;
      d.style.cssText = 'left:' + (x / W * 100) + '%;top:' + (y / H * 100) + '%;--s:' + size + 'px;--c:' + (s ? s.c : MISC_C[k % MISC_C.length]) + ';--d:' + ((k % 7) * .45) + 's;opacity:' + (1 - r * .14);
      d.innerHTML = icon(s ? s.i : MISC[k % MISC.length]);
      if (s) d.title = s.n;
      frag.appendChild(d);
    });
    host.appendChild(frag);
  }

  /* ---------------- stacked coworker cards ---------------- */
  const CARDS = [
    { ch: 'לחץ לפני מבחנים', msgs: [
      { who: 'maya', t: '23:40', text: 'יש לי שלושה מבחנים בשבוע אחד ואני ממש בלחץ' },
      { who: 'shachar', t: '23:40', text: 'זה הרבה, והגיוני להרגיש ככה. בואו נפרק את זה: איזה מבחן ראשון, ומה הכי מלחיץ בו?' },
      { who: 'maya', t: '23:42', text: 'סטטיסטיקה. אני מרגישה שלא הבנתי כלום' },
      { who: 'shachar', t: '23:42', text: 'נתחיל משם, נושא אחד בכל פעם. ואם הלחץ לא עוזב, אפשר לדבר עם מישהו בדיקנאט הסטודנטים.' },
    ] },
    { ch: 'חזרה ממילואים', msgs: [
      { who: 'daniel', t: '19:05', text: 'חזרתי ממילואים אחרי חודשיים, ופספסתי שני תרגילים ובוחן 😬' },
      { who: 'shachar', t: '19:05', text: 'טוב שחזרת! ההיעדרות לא נספרת אם מגישים אישור לרכזת בתוך 14 יום, ומבחן שהוחמץ מזכה במועד מיוחד.' },
      { who: 'daniel', t: '19:06', text: 'ומה עם התרגילים?' },
      { who: 'shachar', t: '19:06', text: 'הכנתי פנייה קצרה לרכזת עם רשימת מה שפספסת ואישור השירות. אפשר להעתיק ולשלוח במייל.' },
    ] },
    { ch: 'כשאין תשובה בתקנון', msgs: [
      { who: 'tamar', t: '12:10', text: 'אפשר להגיש את הצעת המחקר בזוג במקום לבד?' },
      { who: 'shachar', t: '12:10', text: 'את זה לא מצאתי בתקנון, אז לא אנחש. זו החלטה של המרצה.' },
      { who: 'shachar', t: '12:11', text: 'הכנתי פנייה קצרה לרכזת הפקולטה עם השאלה ופרטי הקורס. אפשר להעתיק ולשלוח במייל.' },
      { who: 'tamar', t: '12:12', text: 'מעולה, תודה!' },
    ] },
    { ch: 'עבודה סמינריונית', msgs: [
      { who: 'daniel', t: '16:20', text: 'תכתוב לי את העבודה הסמינריונית? 🙏' },
      { who: 'shachar', t: '16:20', text: 'את העבודה עצמה לא אכתוב, היא צריכה להיות שלך. אבל אפשר לעבוד עליה יחד: לחדד שאלת מחקר, לבנות מבנה ולשפר ניסוח.' },
      { who: 'daniel', t: '16:21', text: 'אוקיי. יש לי נושא, אבל הוא רחב מדי' },
      { who: 'shachar', t: '16:21', text: 'מעולה, נתחיל משם. מה הנושא, ומה הכי מעניין אותך בו?' },
    ] },
  ];
  function stack() {
    const host = $('[data-stack]');
    if (!host) return;
    const dots = $('[data-dots]', host);
    const els = CARDS.map((c, k) => {
      const el = document.createElement('article');
      el.className = 'card-chat';
      el.innerHTML = '<div class="cc-head">' + esc(c.ch) + '</div><div class="cc-body">' + c.msgs.map(msgHTML).join('') + '</div>';
      host.insertBefore(el, host.firstChild);
      const b = document.createElement('button');
      b.type = 'button'; b.setAttribute('aria-label', 'שיחה ' + (k + 1)); b.innerHTML = '<i></i>';
      b.addEventListener('click', () => go(k));
      dots.appendChild(b);
      return el;
    });
    let cur = 0, t = null;
    function layout() {
      els.forEach((el, k) => {
        const d = (k - cur + els.length) % els.length;
        el.style.zIndex = String(10 - d);
        el.style.transform = d === 0 ? 'none' : 'translateY(' + (-d * 15) + 'px) scale(' + (1 - d * .04) + ')';
        el.style.opacity = d > 3 ? '0' : '1';
        el.style.filter = d ? 'brightness(' + (1 - d * .02) + ')' : 'none';
        el.setAttribute('aria-hidden', String(d !== 0));
        el.querySelector('.cc-body').style.visibility = d > 0 ? 'hidden' : 'visible';
      });
      $$('button', dots).forEach((b, k) => b.setAttribute('aria-current', String(k === cur)));
    }
    function go(k) { cur = (k + els.length) % els.length; layout(); restart(); }
    function restart() { clearInterval(t); if (!reduced()) t = setInterval(() => go(cur + 1), 7000); }
    $('[data-prev]', host.parentElement).addEventListener('click', () => go(cur - 1));
    $('[data-next]', host.parentElement).addEventListener('click', () => go(cur + 1));
    layout(); restart();
  }

  /* ---------------- memory pills ---------------- */
  const MEMS = [
    ['העדפה', 'הסברים קצרים, עם דוגמה'],
    ['מסלול', 'פסיכולוגיה, שנה ב׳'],
    ['מטרה', 'ממוצע 85 בסוף השנה'],
    ['התאמה', 'מועד מיוחד בגלל מילואים'],
    ['לחזור על', 'ציון תקן (z) לפני המבחן'],
    ['מקור', 'תקנון הלימודים תשפ"ז'],
  ];
  function memory() {
    const list = $('[data-mem-list]');
    if (!list) return;
    let i = 0;
    function render() {
      const items = [0, 1, 2, 3].map((k) => MEMS[(i + k) % MEMS.length]);
      list.innerHTML = items.map(([a, b], k) => '<div class="mem' + (k === 0 ? ' fresh' : '') + (k === 3 ? ' ghost' : '') + '"><small>' + esc(a) + '</small><i></i><span>' + esc(b) + '</span></div>').join('');
      const first = list.firstChild;
      if (first && !reduced()) first.animate([{ opacity: 0, transform: 'translateY(-14px) scale(.97)' }, { opacity: 1, transform: 'none' }], { duration: 650, easing: 'cubic-bezier(.22,1,.36,1)' });
    }
    render();
    if (!reduced()) setInterval(() => { i = (i - 1 + MEMS.length) % MEMS.length; render(); }, 3200);
  }

  /* ---------------- team carousel ---------------- */
  const TEAM = [
    { name: 'דרור', handle: '@דרור', role: 'מוקד שירות 24/7', img: 'assets/img/mate-dror.webp', tools: [['קומבוקס', 'whatsapp', '#25a35a'], ['תקנונים', 'book', '#f98012'], ['Microsoft 365', 'cloud', '#0a64c8']], ch: 'שירות-סטודנטים',
      chat: [{ who: 'noa', t: '10:24', text: '@שחר אני רוצה עמית שעונה לסטודנטים בוואטסאפ גם בלילה, רק מתוך התקנונים.' },
        { who: 'shachar', t: '10:24', text: ['✅ נוצר. הכירו את @דרור, עמית השירות החדש שלכם.', '@דרור, הציגו את עצמכם'] },
        { who: 'dror', t: '10:24', text: '👋 אני דרור. אני עונה על שאלות מנהליות מסביב לשעון, רק מתוך התקנונים ועם הפניה למקור. כשמשהו דורש שיקול דעת, אני מעביר לרכזת עם סיכום קצר, כדי שאף סטודנט לא יצטרך להסביר הכל מחדש.' }] },
    { name: 'נוגה', handle: '@נוגה', role: 'אוריינות AI ו-AI Hub', img: 'assets/img/mate-noga.webp', tools: [['Moodle', 'book', '#f98012'], ['הספרייה', 'library', '#6b4ce6'], ['יומן', 'calendar', '#e0703f']], ch: 'ai-hub',
      chat: [{ who: 'rina', t: '11:02', text: '@שחר צריך עמיתה שמלווה את סדנאות הפתיחה ב-AI Hub ועונה לסטודנטים אחרי הסדנה.' },
        { who: 'shachar', t: '11:02', text: ['✅ מוכן. הכירו את @נוגה.', '@נוגה, ספרי מה את עושה'] },
        { who: 'noga', t: '11:03', text: '✨ אני נוגה. אני שולחת תזכורות לסדנאות, עונה על שאלות בנושא שימוש אחראי בכלי AI ויושרה אקדמית, ומסכמת לרינה מה הסטודנטים שאלו הכי הרבה בכל שבוע.' }] },
    { name: 'אופק', handle: '@אופק', role: 'רישום ו-Lead Scoring', img: 'assets/img/mate-ofek.webp', tools: [['CRM', 'users', '#2b5cff'], ['מרכזייה', 'phone', '#0e7c66'], ['Power BI', 'chart', '#c98a00']], ch: 'רישום',
      chat: [{ who: 'yossi', t: '14:10', text: '@שחר אנחנו צריכים מישהו שיעזור ליועצי הרישום לדעת למי להתקשר קודם.' },
        { who: 'shachar', t: '14:10', text: ['✅ נוצר. הכירו את @אופק, עמית הרישום.', '@אופק, הציגו את עצמכם'] },
        { who: 'ofek', t: '14:11', text: '📈 אני אופק. בכל בוקר אני מדרג את המתעניינים לפי הסיכוי שירשמו, ומכין ליועצים רשימת שיחות עם הסיבה לכל שורה. כך הזמן הולך למי שהכי צריך שיחה.' }] },
    { name: 'גפן', handle: '@גפן', role: 'כספים וגבייה', img: 'assets/img/mate-gefen.webp', tools: [['Priority', 'card', '#0e7c66'], ['מכלול', 'cap', '#2b5cff'], ['דוא״ל', 'mail', '#d03b3b']], ch: 'כספים',
      chat: [{ who: 'daniel', t: '16:40', text: '@שחר מגיע לנו עמית שמזהה פיגורי תשלום לפני שהם נהיים בעיה.' },
        { who: 'shachar', t: '16:40', text: ['✅ בוצע. הכירו את @גפן.', '@גפן, הציגי את עצמך'] },
        { who: 'gefen', t: '16:41', text: '💳 אני גפן. אני עוקבת אחרי פיגורים ב-Priority, מציעה פריסת תשלומים או בדיקת מלגה, ומתריעה לרכזת כשפיגור מצטרף לסימני סיכון אחרים.' }] },
    { name: 'אלון', handle: '@אלון', role: 'משילות ואיכות נתונים', img: 'assets/img/mate-alon.webp', tools: [['קטלוג נתונים', 'db', '#6b4ce6'], ['dbt', 'check', '#e0703f'], ['Power BI', 'chart', '#c98a00']], ch: 'פורום-משילות',
      chat: [{ who: 'yossi', t: '08:30', text: '@שחר אני רוצה שמישהו ישמור על מילון המונחים ויתריע כשמספרים לא מתיישבים.' },
        { who: 'shachar', t: '08:30', text: ['✅ נוצר. הכירו את @אלון.', '@אלון, הציגו את עצמכם'] },
        { who: 'alon', t: '08:31', text: '🧭 אני אלון. אני מריץ בדיקות איכות על כל טעינה, מסמן כפילויות ושדות חסרים, ומוודא ש"סטודנט פעיל" אומר אותו דבר בכל יחידה ובכל דוח.' }] },
  ];
  ['dror', 'noga', 'ofek', 'gefen', 'alon'].forEach((k, i) => { PEOPLE[k] = { name: TEAM[i].name, av: TEAM[i].img, bot: true }; });
  function team() {
    const chat = $('[data-team-chat]'), prof = $('[data-team-profile]'), dots = $('[data-team-dots]');
    if (!chat) return;
    let cur = 0, t = null;
    TEAM.forEach((m, k) => {
      const pre = new Image(); pre.src = 'assets/img/art-' + m.img.replace(/^.*mate-|\.webp$/g, '') + '.webp';
      const b = document.createElement('button');
      b.type = 'button'; b.setAttribute('aria-label', m.name); b.innerHTML = '<i></i>';
      b.addEventListener('click', () => go(k));
      dots.appendChild(b);
    });
    function render() {
      const m = TEAM[cur];
      chat.innerHTML = '<div class="chan-head"><b>' + esc(m.ch) + '</b></div><div class="body">' + m.chat.map(msgHTML).join('') + '</div>';
      const key = m.img.replace(/^.*mate-|\.webp$/g, '');
      prof.innerHTML = '<img class="p-bg" src="assets/img/art-' + key + '.webp" alt="איור רקע של ' + esc(m.name) + '">' +
        '<div class="p-glass"><div class="p-top"><div><p class="p-name">' + esc(m.name) + '</p><p class="p-role">' + esc(m.role) + '</p></div><span class="handle">' + esc(m.handle) + '</span></div>' +
        '<p class="p-label">גישה ל</p><div class="p-tools">' + m.tools.map(([n, i, c]) => '<span class="tool-chip" style="--c:' + c + '">' + icon(i) + esc(n) + '</span>').join('') + '</div></div>' +
        '<div class="p-art"><img src="' + m.img + '" alt="' + esc(m.name) + ', ' + esc(m.role) + '"></div>';
      $$('button', dots).forEach((b, k) => b.setAttribute('aria-current', String(k === cur)));
    }
    async function go(k) {
      cur = (k + TEAM.length) % TEAM.length;
      chat.classList.add('out'); prof.classList.add('out');
      await sleep(reduced() ? 0 : 280);
      render();
      chat.classList.remove('out'); prof.classList.remove('out');
      restart();
    }
    function restart() { clearInterval(t); if (!reduced()) t = setInterval(() => go(cur + 1), 8000); }
    $('[data-team-prev]').addEventListener('click', () => go(cur - 1));
    $('[data-team-next]').addEventListener('click', () => go(cur + 1));
    render(); restart();
  }

  /* ---------------- dark section lamp follows pointer ---------------- */
  function lamp() {
    const st = $('[data-stage]');
    if (!st || reduced()) return;
    const l = $('.lamp', st);
    let tx = 50, ty = 40, x = 50, y = 40, auto = true, last = 0;
    st.parentElement.addEventListener('pointermove', (e) => {
      const r = st.getBoundingClientRect();
      tx = ((e.clientX - r.left) / r.width) * 100; ty = ((e.clientY - r.top) / r.height) * 100; auto = false; last = performance.now();
    });
    (function f(now) {
      requestAnimationFrame(f);
      if (performance.now() - last > 2500) auto = true;
      if (auto) { tx = 50 + Math.cos(now / 2100) * 26; ty = 42 + Math.sin(now / 1500) * 22; }
      x += (tx - x) * .06; y += (ty - y) * .06;
      l.style.setProperty('--lx', x + '%'); l.style.setProperty('--ly', y + '%');
    })(0);
  }

  /* ---------------- CTA mini grid + peek + faq ---------------- */
  function misc() {
    const g = $('[data-mini-grid]');
    if (g) {
      const all = SYS.map((s) => [s.i, s.c]).concat(MISC.slice(0, 22).map((i, k) => [i, MISC_C[k % MISC_C.length]]));
      g.innerHTML = all.slice(0, 28).map(([i, c]) => '<span style="--c:' + c + '">' + icon(i) + '</span>').join('');
    }
    const peek = $('[data-peek]');
    if (peek && 'IntersectionObserver' in window) {
      new IntersectionObserver((en) => { peek.style.setProperty('--py', en[0].isIntersecting ? '18px' : '120px'); }, { threshold: .4 }).observe(peek);
      peek.style.setProperty('--py', '120px');
    }
    const dlg = $('#faq');
    $$('[data-open-faq]').forEach((b) => b.addEventListener('click', () => { if (dlg.showModal) dlg.showModal(); else dlg.setAttribute('open', ''); }));
    $$('[data-close]', dlg).forEach((b) => b.addEventListener('click', () => dlg.close()));
    dlg.addEventListener('click', (e) => { if (e.target === dlg) dlg.close(); });
  }

  /* ---------------- live mascot: tilts toward the pointer, eyes track it and blink ---------------- */
  function boot() { demo(); constellation(); stack(); memory(); team(); lamp(); misc(); window.Shachar.owlLive(); hydrateIcons(); }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot); else boot();
})();
