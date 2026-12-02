/* שאלו את שחר — a full-screen conversation with the local model, typed out live.
   The conversation is remembered per user, and exposes a small API (Shachar.chat) so the
   learning flows (learn.js) can post lessons, questions and cards into the same chat.
   What keeps people talking (see core.js for the research): Shachar answers in their form of
   address, offers quick follow-ups, welcomes them back with what they talked about last time,
   and has a small "question of the day" to start from. */
(function () {
  'use strict';
  const S = window.Shachar;
  const { $, $$, esc, rich, icon, hydrateIcons, toast, store, local, kb, reduced, sleep } = S;
  const A = S.account;
  const Viz = window.ShacharViz;

  const log = $('[data-log]'), form = $('[data-form]'), input = $('[data-input]');
  const send = $('[data-send]'), stop = $('[data-stop]'), pii = $('[data-pii]'), status = $('[data-status]'), dot = $('[data-dot]');
  let empty = $('[data-empty]');
  const PH = input.getAttribute('placeholder');

  /* ---------- the user's form of address (Hebrew is gendered; neutral is the default) ---------- */
  const addr = () => (A ? A.mem.get('addr', '') : '');
  const g = (f, m, n) => ({ f, m }[addr()] || n); // pick the right wording

  const SUGGEST = [
    'איך מתכוננים למבחן כשנשאר רק שבוע?',
    'נכשלתי בקורס, מה האפשרויות שלי?',
    'קשה לי לחזור לשגרה אחרי מילואים',
    'תסביר לי בפשטות מה זו סטיית תקן',
    'איך כותבים מייל למרצה על הארכה?',
  ];
  // a small daily spark: curiosity is the easiest way into a conversation
  const SPARKS = [
    { k: 'חידה של היום', q: 'בכיתה יש חמישה ציונים: 60, 70, 80, 90 ו-100. מה יקרה לממוצע ולחציון אם ה-100 יהפוך ל-1000?' },
    { k: 'שאלה טובה לשאול את עצמך', q: 'מה הדבר האחד שאם אסיים אותו היום, השבוע ירגיש קל יותר?' },
    { k: 'טיפ למידה', q: 'למה ללמוד בכמה פעמים קצרות עובד יותר טוב מלילה לבן לפני המבחן?' },
    { k: 'אתגר אנגלית', q: 'מה ההבדל בין however ל-therefore? אפשר דוגמה לכל אחת?' },
    { k: 'כתיבה', q: 'איך כותבים משפט פתיחה טוב לעבודה אקדמית?' },
    { k: 'מוטיבציה', q: 'מה עושים ביום שאין בכלל כוח ללמוד?' },
    { k: 'חידה של היום', q: 'הטלתי מטבע חמש פעמים ויצא עץ בכולן. מה הסיכוי שבפעם השישית ייצא עץ?' },
    { k: 'זמן', q: 'איך מחלקים שבוע עמוס בין עבודה, לימודים וקצת חיים?' },
    { k: 'מוח', q: 'למה דווקא כשמנסים להיזכר בלי להציץ, החומר נשאר יותר טוב?' },
    { k: 'אתגר אנגלית', q: 'מה פירוש המילה unreliable, ואיך אפשר לנחש את זה בלי מילון?' },
  ];

  /* ---------- privacy: mask IDs, phones, e-mails before anything is shown, sent or saved ---------- */
  function maskPII(s) {
    let hit = false;
    const out = s
      .replace(/[\w.+-]+@[\w-]+\.[\w.-]+/g, () => { hit = true; return '[דוא״ל הוסתר]'; })
      .replace(/(?:\+?972[-\s]?|0)(?:[23489]|5\d|7\d)[-\s]?\d{3}[-\s]?\d{4}\b/g, () => { hit = true; return '[טלפון הוסתר]'; })
      .replace(/\b\d{9}\b/g, () => { hit = true; return '[ת״ז הוסתרה]'; });
    return { text: out, hit };
  }

  /* ---------- history: remembered per user ---------- */
  const mem = A ? A.mem : { get: (k, d) => store.get(k, d), set: (k, v) => store.set(k, v) };
  let history = mem.get('chat', []);
  const save = () => mem.set('chat', history.filter((m) => !m.pending).slice(-80));
  const atBottom = () => log.scrollHeight - log.scrollTop - log.clientHeight < 80;
  const toBottom = () => { log.scrollTop = log.scrollHeight; };
  const asTurn = (m) => ({ role: m.role === 'user' ? 'user' : 'assistant', content: m.kind === 'card' ? (m.sum || '') : m.role === 'user' || !Viz ? (m.text || '') : Viz.forModel(m.text) });

  /* ---------- how Shachar answers (Settings → "איך שחר עונה") ---------- */
  const pref = (k, d) => (A ? A.mem.get(k, d) : store.get(k, d));
  // ask about the level and the goal before teaching: the default; "auto" answers right away
  const AREAS = [
    ['stats', 'סטטיסטיקה', /סטטיסט|ממוצע|חציון|שכיח|סטיית תקן|סטית תקן|שונות|התפלגות|הסתברות|מתאם|רגרסי|מדגם|השער|מובהק|ציון תקן|ציוני תקן|אחוזון|רבעון|היסטוגרמ|נתונים/i],
    ['writing', 'כתיבה אקדמית', /כתיבה|לכתוב|עבודה (אקדמית|סמינריונית)|עבודת|סמינריון|מאמר|ציטוט|לצטט|פרפרזה|\bapa\b|ביבליוגרפ|רשימת מקורות|פסקה|מבוא|טיעון/i],
    ['english', 'אנגלית', /אנגלית|english|הבנת הנקרא|מילות קישור|vocabulary|grammar|דקדוק|אוצר מילים|reading/i],
  ];
  const LEARN = /(תלמד|תלמדי|ללמוד|ללמד|למד אותי|לימוד של|תסביר|תסבירי|להסביר|הסבר על|להבין|מה זה|מה זו|מה ההבדל|איך (מחשבים|פותרים|כותבים|עושים|לומדים|מוצאים|מתכוננים)|להתכונן|הכנה ל|לתרגל|תרגול|לפתור|קורס ב|לשפר את ה)/;
  const RULES = /מועד|ערעור|תקנון|מלג|הרשמ|מזכירות|שכר לימוד|דיקנאט|מילואים|התאמות|נגישות|חניה|מעונות|טופס|ציון שלי|הממוצע שלי|המבחן (הקרוב|הבא) שלי/;
  function areaOf(q) {
    const a = AREAS.find((x) => x[2].test(q));
    if (a) return a[0];
    const w = q.replace(LEARN, ' ').replace(/[?!.,:;"״׳']/g, ' ').split(/\s+/).filter((x) => x.length > 2 && !/^(אותי|אותך|רוצה|אני|בבקשה|עליו|עליה|קצת|משהו|יותר|ממש|איך|למה|לגבי|בנושא|הנושא|של|את|על|עם)$/.test(x));
    return 'other:' + (w[0] || '');
  }
  const levels = () => (A ? A.mem.get('levels', {}) : {});
  /** should Shachar first ask about the level and the goal? (a request to learn or explain, in an area not asked about yet) */
  function askFirst(q, extra) {
    if (extra.voice || extra.chosen || pref('clarify', 'ask') !== 'ask' || S.ai.which() !== 'claude') return '';
    if (q.length < 8 || !LEARN.test(q) || RULES.test(q) || kb.EMO.test(q)) return '';
    const area = areaOf(q);
    const known = levels()[area];
    if (known && Date.now() - known.at < 14 * 864e5) return ''; // chosen in the last two weeks: it is in the memory
    if (history.some((m) => m.ask === area)) return ''; // asked already in this chat (answered or skipped)
    return area;
  }
  // for the three courses the questions are ready, so the card shows at once (no wait, nothing sent);
  // any other subject gets questions written by the model for it
  const CARDS = {
    stats: () => [
      { q: 'רמת הלימוד', options: [g('מתחילה מאפס', 'מתחיל מאפס', 'מתחילים מאפס'), 'סטטיסטיקה בסיסית, תחילת הקורס', 'אמצע הקורס', g('מתקשה ורוצה להתחיל מהבסיס', 'מתקשה ורוצה להתחיל מהבסיס', 'קשה לי, רוצה להתחיל מהבסיס')] },
      { q: 'מה המטרה שלך?', options: ['ללמוד מהבסיס ולהבין לעומק', 'לפתור תרגילים ברמה אקדמית', 'לקבל ציון גבוה במבחן', 'לתרגל גרפים והמחשות'] },
    ],
    writing: () => [
      { q: g('איפה את בכתיבה אקדמית?', 'איפה אתה בכתיבה אקדמית?', 'הניסיון בכתיבה אקדמית'), options: ['עוד לא כתבתי עבודה אקדמית', 'כתבתי כמה, רוצה להשתפר', g('כותבת עבודה ממש עכשיו', 'כותב עבודה ממש עכשיו', 'יש עבודה שאני כותב/ת עכשיו')] },
      { q: 'מה המטרה שלך?', options: ['להבין את המבנה של עבודה', 'לנסח בשפה אקדמית', 'ציטוטים ורשימת מקורות', 'עזרה בעבודה מסוימת'] },
    ],
    english: () => [
      { q: 'רמת האנגלית', options: ['בסיסית', 'בינונית', 'טובה', 'לפני מבחן פטור או אמיר"ם'] },
      { q: 'מה המטרה שלך?', options: ['הבנת הנקרא של מאמרים', 'אוצר מילים', 'מילות קישור ומבנה משפט', 'להתכונן למבחן'] },
    ],
  };
  const cardText = (area) => g('בכיף! שתי שאלות קצרות כדי שאתאים לך את ההסבר:', 'בכיף! שתי שאלות קצרות כדי שאתאים לך את ההסבר:', 'בכיף! שתי שאלות קצרות כדי להתאים את ההסבר:') +
    '\n```viz\n' + JSON.stringify({ type: 'choices', title: 'כדי להתאים את הלמידה', groups: CARDS[area](), button: 'להתחיל ללמוד' }) + '\n```';
  if (A) A.mem.providers.push({ profile() {
    const L = levels(), names = Object.fromEntries(AREAS.map((x) => [x[0], x[1]]));
    const t = Object.keys(L).filter((k) => L[k] && L[k].t).map((k) => (names[k] || k.replace(/^other:/, '')) + ': ' + L[k].t);
    return t.length ? 'הרמה והמטרה שבחר ללמידה (התאם אליהן את ההסבר): ' + t.join(' | ') + '.' : '';
  } });

  /* ---------- a readable pace ----------
     The model sends text in big bursts. Shown as it arrives, a whole answer lands in a second and the eye loses it.
     So the words are let out at a steady pace (faster when far behind, never more than a few seconds behind),
     a short beat at each new line, and a visual appears whole once its block is complete. */
  function pacer(paint, instant) {
    let target = '', shown = 0, raf = 0, last = 0, hold = 0, wait = null;
    const fenceOpen = (i) => (target.slice(0, i).match(/```/g) || []).length % 2 === 1;
    // a page in the background (or a phone call, where the voice reads it) gets everything at once
    // the next frame; a timer stands by in case the screen draws no frames (a covered window), so it never stalls
    const later = () => {
      if (document.hidden || instant) return setTimeout(() => step(performance.now()), 40);
      let fired = false, a = 0, b = 0;
      const go = () => { if (fired) return; fired = true; cancelAnimationFrame(a); clearTimeout(b); step(performance.now()); };
      a = requestAnimationFrame(go); b = setTimeout(go, 150);
      return a || b || 1;
    };
    function step(now) {
      raf = 0;
      if (document.hidden || instant) {
        if (shown < target.length) { shown = target.length; paint(target); }
        if (wait) { const w = wait; wait = null; w(); }
        return;
      }
      const dt = Math.min(1000, last ? now - last : 16); last = now; // a slow or throttled screen still keeps the pace
      if (hold > 0) { hold -= dt; raf = later(); return; }
      if (shown >= target.length) { if (wait) { const w = wait; wait = null; w(); } return; }
      const backlog = target.length - shown;
      // characters a second: about 7 words a second, a little quicker when far behind but never a jump to the end
      // (2026-11-29: "too fast, at least twice slower, more personal": it was 90 and up to backlog/3, a whole answer in ~3 s)
      const rate = Math.min(90, Math.max(40, backlog / 8));
      let next = Math.min(target.length, shown + Math.max(1, Math.round(rate * dt / 1000)));
      if (fenceOpen(next)) { // inside a visual's block: all of it at once, or wait at its start until it is complete
        const open = target.lastIndexOf('```', next - 1), close = target.indexOf('```', open + 3);
        next = close >= 0 ? close + 3 : target.length;
      } else {
        const sp = target.slice(next).search(/\s/); // end on a whole word
        if (sp > 0 && sp < 16) next += sp;
      }
      const piece = target.slice(shown, next);
      shown = next;
      paint(target.slice(0, shown));
      if (/\n/.test(piece)) hold = 140; // a short beat at each new line, as when someone writes
      raf = later();
    }
    const kick = () => { if (!raf) { last = 0; raf = later(); } };
    return {
      push(full) { target = String(full || ''); if (shown > target.length) shown = 0; kick(); },
      /** resolves once everything in `full` is on screen */
      done(full) { if (full != null) target = String(full); kick(); return new Promise((r) => { if (shown >= target.length && !raf) r(); else wait = r; }); },
      /** show the rest now (the stop button, or a tap on the answer) */
      skip() { if (shown < target.length) { shown = target.length; paint(target); } hold = 0; kick(); },
      get busy() { return shown < target.length; },
    };
  }

  /* ---------- the new question goes to the top of the screen, and the answer is written under it ----------
     Nothing jumps while it is written; a round button shows when there is more below. */
  const dock = $('.lg-dock');
  const clearRoom = () => $$('.row[data-room]', log).forEach((r) => { r.style.minHeight = ''; r.removeAttribute('data-room'); });
  function anchor(meRow) {
    clearRoom(); room();
    const last = log.lastElementChild;
    if (!meRow || !last) return toBottom(); // (meRow may be the answer itself, when no question was posted)
    const cs = getComputedStyle(log), pt = parseFloat(cs.paddingTop) || 0, pb = parseFloat(cs.paddingBottom) || 0;
    const need = log.clientHeight - pt - pb - (last.offsetTop - meRow.offsetTop) - 6;
    if (need > 0) { last.style.minHeight = need + 'px'; last.dataset.room = '1'; }
    log.scrollTo({ top: Math.max(0, meRow.offsetTop - pt - 4), behavior: reduced() ? 'auto' : 'smooth' });
  }
  const jump = document.createElement('button');
  jump.type = 'button'; jump.className = 'jump'; jump.hidden = true; jump.setAttribute('aria-label', 'לגלול לסוף התשובה');
  jump.innerHTML = icon('arrowD');
  if (dock) dock.prepend(jump);
  function below() { // how far the end of the conversation is under the composer
    const row = log.lastElementChild; if (!row || !dock) return 0;
    const col = $('.col', row) || row;
    return col.getBoundingClientRect().bottom - dock.getBoundingClientRect().top - 8;
  }
  let jumpRaf = 0;
  // the first screen (no conversation yet) has nothing "below": no arrow there
  const checkJump = () => { if (jumpRaf) return; jumpRaf = requestAnimationFrame(() => { jumpRaf = 0; room(); jump.hidden = (!!empty && empty.isConnected) || below() < 40; }); };
  /* the first screen fits the phone's screen whole, without scrolling (2026-11-29: the ideas were under the composer and
     the courses scrolled sideways): if it is still taller than the room, it gets tighter (smaller Shachar, no subtitle) */
  function fitHello() {
    if (!empty || !empty.isConnected) return;
    empty.classList.remove('tight', 'tighter');
    const cs = getComputedStyle(log), room = log.clientHeight - (parseFloat(cs.paddingTop) || 0) - (parseFloat(cs.paddingBottom) || 0) - 8;
    if (empty.offsetHeight > room) empty.classList.add('tight');
    if (empty.offsetHeight > room) empty.classList.add('tighter');
    checkJump();
  }
  /* the end of the conversation always clears the composer: its height changes (the chips, a long question, the
     privacy note), and a fixed room under the last message was too small on a phone (2026-11-29: the buttons under the
     last answer stayed hidden under it, and the down arrow never went away) */
  // measured again whenever it matters, not only when a resize is reported: the chips row above the box is drawn a moment
  // after this runs, and the room measured before it was 50 px short (2026-11-29)
  function room() {
    if (!dock) return;
    const want = Math.ceil(dock.getBoundingClientRect().height + 18) + 'px';
    if (log.style.paddingBottom !== want) log.style.paddingBottom = want;
  }
  document.addEventListener('shachar:chips', () => requestAnimationFrame(() => { room(); checkJump(); fitHello(); }));
  if (dock) {
    const fitRoom = () => { room(); checkJump(); fitHello(); };
    if ('ResizeObserver' in window) {
      new ResizeObserver(fitRoom).observe(dock);
      if (empty) { // the courses are added a moment later, and the fonts change the heights
        let fh = 0; const ro = new ResizeObserver(() => { cancelAnimationFrame(fh); fh = requestAnimationFrame(fitHello); });
        ro.observe(log); ro.observe(empty);
      }
    }
    addEventListener('resize', fitRoom, { passive: true });
    fitRoom();
  }
  log.addEventListener('scroll', checkJump, { passive: true });

  /* following an answer while it is written (2026-11-29: "I can't get to the end": the end kept moving away as the text
     grew, and the buttons added at the very end pushed it under the composer again, so the down arrow stayed).
     A reader at the end stays at the end, a frame at a time, so the text grows into view smoothly; scrolling up lets go,
     coming back down to the end follows again. A finger on the screen (or a mouse wheel) always wins. */
  let touching = false, wheelAt = 0, stick = false;
  log.addEventListener('touchstart', () => { touching = true; }, { passive: true });
  const untouch = () => setTimeout(() => { touching = false; }, 150);
  log.addEventListener('touchend', untouch, { passive: true });
  log.addEventListener('touchcancel', untouch, { passive: true });
  log.addEventListener('wheel', () => { wheelAt = performance.now(); }, { passive: true });
  const userBusy = () => touching || performance.now() - wheelAt < 400;
  const nearEnd = () => log.scrollHeight - log.scrollTop - log.clientHeight < 64;
  log.addEventListener('scroll', () => { if (userBusy()) stick = nearEnd(); }, { passive: true }); // the reader decides
  const follow = () => { if (stick && !userBusy()) log.scrollTop = log.scrollHeight; checkJump(); };
  // while an answer is written, and a few seconds after (its buttons, a picture that loads), whatever grows is followed
  let growRO = null, growT = 0;
  function watchGrow(row, ms) {
    if (!('ResizeObserver' in window) || !row) return;
    if (growRO) growRO.disconnect();
    growRO = new ResizeObserver(follow); growRO.observe(row);
    clearTimeout(growT); if (ms) growT = setTimeout(() => { if (growRO) growRO.disconnect(); growRO = null; }, ms);
  }
  jump.addEventListener('click', () => { stick = true; log.scrollBy({ top: below() + 12, behavior: reduced() ? 'auto' : 'smooth' }); });

  function clearHello() {
    if (empty && empty.isConnected) { empty.remove(); empty = null; log.insertAdjacentHTML('afterbegin', '<div class="spacer"></div>'); }
  }
  // soft: only follow to the end when the reader is already there (lines from a call must not pull someone who scrolled up)
  function add(html, soft) {
    const stay = soft && !atBottom();
    clearHello(); clearRoom(); log.insertAdjacentHTML('beforeend', html);
    const el = log.lastElementChild; hydrateIcons(el);
    if (stay) checkJump(); else toBottom();
    return el;
  }
  const faceSrc = () => (A && A.faceSrc ? A.faceSrc() : 'assets/img/owl-face.webp');
  const AV = () => '<img class="av" data-dress src="' + faceSrc() + '" alt="">';
  const meHTML = (t) => '<div class="row me"><div class="bubble">' + esc(t) + '</div></div>';
  const validTo = (d) => (d.course ? 'חומר הקורס' : d.source ? 'אתר המכללה · נבדק ' + d.checked.split('-').reverse().join('.') : d.validTo ? 'בתוקף עד ' + d.validTo.split('-').reverse().join('.') : '');
  function extrasHTML(m) {
    const src = (m.hits || []).length ? '<details class="srcs-toggle"><summary class="mbtn" style="list-style:none;cursor:pointer">' + icon('book') + 'מקורות (' + m.hits.length + ')</summary><div class="srcs" style="margin-top:6px">' +
      m.hits.map((h) => '<details><summary>' + icon('file') + '<span>' + esc(h.title) + ' · ' + esc(h.h) + '</span><span class="v">' + esc(h.valid) + '</span></summary><p>' + rich(h.t) + '</p></details>').join('') + '</div></details>' : '';
    const mode = m.mode === 'extract' ? '<span class="mbtn" style="cursor:default">' + icon('book') + 'ציטוט מהמקור</span>' : '';
    return '<div class="meta">' + src + mode + '<button class="mbtn ic" type="button" data-copy title="העתקה" aria-label="העתקה">' + icon('copy') + '</button><button class="mbtn ic" type="button" data-speak title="השמעה" aria-label="השמעה">' + icon('headphones') + '</button><button class="mbtn" type="button" data-handoff title="העברה לרכזת">' + icon('inbox') + '<span>העברה לרכזת</span></button></div>';
  }
  function botShell(label) {
    return add('<div class="row bot">' + AV() + '<div class="col"><div class="bubble think-b"><span class="think"><span class="dots3"><i></i><i></i><i></i></span><span data-th>' + esc(label || 'שחר חושב…') + '</span></span></div></div></div>');
  }
  function botHTML(m) {
    if (m.kind === 'card') return '<div class="row bot lx-row lx-done lx-old">' + AV() + '<div class="col">' + m.html + '</div></div>';
    return '<div class="row bot">' + AV() + '<div class="col">' +
      (m.crisis ? '<div class="care"><b>לא לבד:</b> ער"ן 1201 (24/7) · מד"א 101 · דיקנאט הסטודנטים</div>' : '') +
      (m.trace && m.trace.length ? '<div class="trace">' + traceHTML(m.trace.map((t) => ({ detail: t })), false) + '</div>' : '') +
      // every answer is drawn by viz.js (also after a reload), so the same clean-up applies: no stray notes or code on screen
      '<div class="ans">' + (Viz ? '' : '<div class="bubble">' + rich(m.text) + '</div>') + '</div>' + (m.plain ? '' : extrasHTML(m)) + '</div></div>';
  }
  /* what Shachar checked in the college folder: shown live while it reads, then as a quiet line */
  function traceHTML(steps, live) {
    return '<span class="tr-h">' + icon('db') + (live ? 'שחר בודק' : 'שחר בדק') + '</span>' + steps.map((st, i) => {
      const now = live && i === steps.length - 1;
      return '<span class="tr-i' + (now ? ' on' : '') + '">' + icon(now ? (st.icon || 'search') : 'check') + esc(st.detail || st.label || '') + '</span>';
    }).join('');
  }

  /* ---------- live writing: the answer is typed out as it arrives ---------- */
  let typeTokenCancelled = false;
  async function typeOut(el, text) {
    if (reduced()) { el.innerHTML = rich(text); return; }
    el.textContent = '';
    const caret = document.createElement('span'); caret.className = 'caret';
    const tn = document.createTextNode(''); el.append(tn, caret);
    const parts = text.match(/\S+\s*/g) || [text];
    const pace = parts.length > 70 ? .55 : 1; // long answers flow faster
    for (let i = 0; i < parts.length; i++) {
      if (typeTokenCancelled) break;
      const follow = atBottom();
      tn.data += parts[i];
      if (follow) toBottom();
      const w = parts[i];
      await sleep((w.length > 8 ? 38 : 22 + Math.random() * 20 + (/[.,!?:]\s*$/.test(w) ? 80 : 0)) * pace);
    }
    el.innerHTML = rich(text);
  }

  /* ---------- quick replies: one tap to keep going ---------- */
  function clearQR() { $$('.qr', log).forEach((q) => q.remove()); }
  function showQR(col, items) {
    clearQR();
    if (!items || !items.length) return;
    const box = document.createElement('div');
    box.className = 'qr';
    items.forEach((it) => {
      const b = document.createElement('button');
      b.type = 'button'; b.textContent = it.t;
      b.addEventListener('click', () => { clearQR(); if (it.act) it.act(); else ask(it.say || it.t); });
      box.appendChild(b);
    });
    col.appendChild(box);
    if (atBottom()) toBottom();
  }
  const learnGo = (id) => () => (S.learn ? S.learn.go(id) : null);
  function repliesFor(q, res, steps) {
    // a question in English: the buttons in English too
    if (!/[֐-׿]/.test(q) && (q.match(/[A-Za-z]{2,}/g) || []).length >= 3) return [
      { t: 'Tell me more', say: 'Can you tell me more about this?' },
      { t: 'My week', say: 'What do I have this week?' },
      { t: 'Back to studying', say: 'Let\'s get back to studying' },
    ];
    // an answer from the student's own record: the next useful things to check, not "a tip?" (2026-11-29)
    if ((steps || []).some((x) => x.name === 'get_my_record' || /הרשומה האישית|המבחנים שלך|ציונים|נקודות זכות|מטלות/.test((x.label || '') + ' ' + (x.detail || '')))) {
      return [
        { t: 'מתי המבחן הקרוב?', say: 'מתי המבחן הכי קרוב שלי, ואיפה?' },
        { t: 'מה יש לי השבוע?', say: 'מה מחכה לי השבוע בלימודים?' },
        { t: 'הממוצע שלי בגרף', say: 'תראה לי בגרף איך הממוצע שלי השתנה מסמסטר לסמסטר' },
      ].filter((x) => !q.includes(x.t.replace('?', '').split(' ').slice(-1)[0]));
    }
    const course = /מה זה|מה זו|מה ההבדל|תסביר|תסבירי|הסבר|למה|איך|ללמוד|לתרגל|תרגיל|דוגמה|נוסח|לחשב|חישוב|מושג/.test(q) ? (res.hits || []).find((h) => h.doc.course) : null;
    const official = (res.hits || []).some((h) => !h.doc.course);
    if (res.crisis) return [];
    if (kb.EMO.test(q)) return [
      { t: g('בא לי לפרוק עוד', 'בא לי לפרוק עוד', 'בא לי לפרוק עוד') },
      { t: 'צעד קטן להיום', say: g('תני לי צעד אחד קטן להיום', 'תן לי צעד אחד קטן להיום', 'אפשר צעד אחד קטן להיום?') },
      { t: 'מי יכול לעזור במכללה?' },
    ];
    if (course) {
      const id = course.doc.id.replace('course-', '');
      return [
        { t: 'דוגמה מהחיים', say: 'אפשר דוגמה מהחיים על זה?' },
        { t: 'שאלת תרגול', say: g('תבחן אותי בשאלה אחת על זה', 'תבחן אותי בשאלה אחת על זה', 'אפשר שאלת תרגול אחת על זה?') },
        { t: 'ללמוד את זה כקורס', act: learnGo(id) },
      ];
    }
    if (official) return [
      { t: 'איך פונים אליהם?' },
      { t: 'להעביר לרכזת', act: () => openHandoff() },
      { t: 'יש עוד משהו שכדאי לדעת?' },
    ];
    if (/מה זה|מה זו|תסביר|תסבירי|הסבר|למה|איך/.test(q) && S.ai.which() === 'claude') return [
      { t: 'תראה לי בהמחשה', say: 'אפשר להראות לי את זה בהמחשה?' },
      { t: 'בחן אותי', say: g('תבחן אותי בשאלה אחת על זה', 'תבחן אותי בשאלה אחת על זה', 'אפשר שאלת בדיקה אחת על זה?') },
      { t: 'כרטיסיות לחזרה', say: 'אפשר כרטיסיות לחזרה על זה?' },
    ];
    if (/מה זה|מה זו|תסביר|תסבירי|הסבר|למה|איך/.test(q)) return [
      { t: 'בפשטות יותר', say: 'אפשר להסביר את זה בפשטות יותר?' },
      { t: 'דוגמה', say: 'אפשר דוגמה?' },
      { t: 'שאלת תרגול', say: 'אפשר שאלת תרגול על זה?' },
    ];
    // a short reply with no visual is a refusal or a side question: the way back is to the studies, not "tell me more"
    // (2026-11-29 audit: "אפשר להרחיב?" under a refusal)
    const plainLen = (Viz ? Viz.plain(res.text || '') : String(res.text || '')).length;
    if (plainLen < 260 && !/```(viz|html)/.test(res.text || '')) return [
      { t: g('בואי נחזור לחומר', 'בוא נחזור לחומר', 'נחזור לחומר'), say: 'בוא נחזור לחומר שלמדנו' },
      { t: 'מה יש לי השבוע?', say: 'מה מחכה לי השבוע בלימודים?' },
      { t: 'שאלת תרגול', say: 'אפשר שאלת תרגול על מה שלמדתי?' },
    ];
    return [
      { t: g('ספרי לי עוד', 'ספר לי עוד', 'אפשר להרחיב?') },
      { t: 'יש לך טיפ?' },
      { t: 'ללמוד משהו קצר', act: () => S.learn && S.learn.openCourses() },
    ];
  }

  /* ---------- a visual for a spoken answer ----------
     In a call Shachar answers aloud; one visual of what he talks about is asked for at the same time (kb.drawFor).
     It appears on the call screen and under his words in the chat, and stays in the history.
     Not for small talk, thanks, greetings, distress or hard feelings. */
  const SMALL = /^(תודה( רבה)?|סבבה|אוקי+|אוקיי|יופי|מעולה|אחלה|ביי|להתראות|שלום|היי|הי|הלו|בוקר טוב|ערב טוב|לילה טוב|מה נשמע|מה קורה|מה המצב|כן|לא|אה+|אמ+|רגע|שניה|שנייה)[\s!.?,]*$/;
  function wantsDraw(me) {
    me = String(me || '').trim();
    if (!Viz || !S.claude || !S.claude.ok || me.length < 4 || SMALL.test(me)) return false;
    if (kb.CRISIS && kb.CRISIS.test(me)) return false;
    return !(kb.EMO.test(me) && !/שמח|הצלחתי|התרגשתי/.test(me));
  }
  /** row: the answer's row; entry: its history entry (the visual is kept in it); p: the drawing request */
  async function attachVisual(row, entry, p) {
    const block = await p;
    if (!block || !row || !row.isConnected || $('.call-vz', row)) return;
    const seg = Viz.split(block, true).find((s) => s.k === 'viz' || s.k === 'html');
    if (!seg || (seg.k === 'viz' && /^(quiz|choices)$/i.test(String(seg.spec.type || '')))) return;
    const box = document.createElement('div'); box.className = 'ans call-vz';
    $('.col', row).appendChild(box);
    Viz.live(box, { noCaret: true }).finish(block);
    if (!box.querySelector('.vz-slot')) { box.remove(); return; }
    box._block = block; // a turn still being said picks it up when it is saved
    if (entry) { entry.text = String(entry.text || '').replace(/\s+$/, '') + '\n\n' + block; save(); }
    follow(); // a reader at the end (in a call: whoever has not scrolled up) sees the picture come in
    document.dispatchEvent(new CustomEvent('shachar:callviz', { detail: { block } }));
  }
  const drawFor = (me, said) => kb.drawFor({ q: me, said: said || '', recent: S.chat ? S.chat.recent(6) : [], profile: A ? A.profileText({ voice: true }) : '' });

  /* ---------- free conversation ---------- */
  let ctl = null, busy = false, pace = null;
  /** extra: { voice: true } in a phone call (short spoken answers), onPartial(fullTextSoFar) as the answer streams,
      chosen: { area, vals } when the student just answered the level-and-goal card (vals null: skipped) */
  async function ask(raw, extra) {
    extra = extra || {};
    const { text: q, hit } = maskPII(String(raw).trim());
    if (!q || busy) return;
    busy = true; typeTokenCancelled = false;
    clearQR();
    pii.hidden = !hit;
    const prior = history.filter((m) => !m.pending).map(asTurn).filter((m) => m.content);
    const drawP = extra.voice && wantsDraw(q) ? drawFor(q) : null; // a call: the visual is drawn while he speaks
    // extra.hidden: a button asked (a full explanation, another question): no message is posted for it, Shachar just starts
    const askArea = extra.hidden ? null : askFirst(q, extra); // a request to learn: first two quick questions (the level, the goal)
    history.push(extra.hidden ? { role: 'user', text: q, hidden: true } : { role: 'user', text: q }); save();
    if (A) A.mem.set('lastSeen', Date.now());
    const meRow = extra.hidden ? null : add(meHTML(q));
    const kept = !extra.hidden && A && A.learnFrom(q);
    if (kept) add('<div class="row me mem-row"><span class="mem-chip">' + icon('brain') + 'שחר יזכור: ' + esc(kept) + '</span></div>');
    const firstLabel = askArea ? 'שחר מכין שתי שאלות קצרות…' : extra.label || '';
    const shell = botShell(firstLabel);
    anchor(meRow || shell);
    const th = $('[data-th]', shell);
    send.hidden = true; stop.hidden = false;
    ctl = new AbortController();
    let res, streamed = false, live = null, trace = null;
    const col0 = $('.col', shell), steps = [], srcs = [];
    const ans = document.createElement('div'); ans.className = 'ans';
    const vizOpts = { ask, choose: (t, vals) => chooseLevel(ans, askArea || areaOf(q), t, vals) };
    const startWriting = () => {
      if (live || !Viz) return;
      const b = $('.think-b', col0); if (b) b.remove();
      col0.appendChild(ans); live = Viz.live(ans, vizOpts);
      stick = true; watchGrow(shell, 0); // the question is at the top and the room under it is the end: follow from here
      pace = pacer((part) => { live.update(part); follow(); }, !!extra.voice);
      if (trace) trace.innerHTML = traceHTML(steps, false);
    };
    const onEvent = (ev) => { // the model reads the college folder on the server: show what it is checking
      if (ev.tool) {
        const key = (ev.tool.label || '') + '|' + (ev.tool.detail || '');
        if (!steps.some((x) => x.key === key)) steps.push(Object.assign({ key }, ev.tool));
        if (!trace) { trace = document.createElement('div'); trace.className = 'trace'; col0.prepend(trace); }
        trace.innerHTML = traceHTML(steps, !streamed || !!$('.ans-wait', ans));
        if (th) th.textContent = ev.tool.label + '…';
        checkJump();
      }
      if (ev.src) ev.src.forEach((x) => { if (!srcs.some((y) => y.title === x.title && y.h === x.h)) srcs.push(x); });
    };
    const onText = (full) => { // the answer streams in; the pacer lets it out at a readable pace
      if (extra.onPartial) { try { extra.onPartial(full); } catch (e) { /* the voice keeps up on its own */ } }
      if (!streamed) { streamed = true; startWriting(); }
      // the model took back its "let me check…" and is reading the college folder: keep a quiet "checking" line
      const empty = !full.trim(), hold = $('.ans-wait', ans);
      if (empty && !hold) ans.insertAdjacentHTML('afterbegin', '<div class="bubble think-b ans-wait"><span class="think"><span class="dots3"><i></i><i></i><i></i></span><span>שחר בודק…</span></span></div>');
      if (!empty && hold) hold.remove();
      if (trace) trace.innerHTML = traceHTML(steps, empty);
      if (pace) pace.push(full); else ans.innerHTML = '<div class="bubble">' + rich(full) + '</div>';
    };
    try {
      if (askArea && CARDS[askArea]) { await sleep(reduced() ? 0 : 550); res = { text: cardText(askArea), mode: 'clarify', hits: [] }; } // ready questions: at once
      else res = await kb.converse(prior, q, {
        addr: addr(), profile: A ? A.profileText({ voice: !!extra.voice }) : '', study: !!(A && A.mem.get('study', false)), voice: !!extra.voice,
        clarify: askArea ? 'ask' : '', chosen: extra.chosen ? (extra.chosen.vals ? 'chosen' : 'skip') : '', length: pref('length', 'short'),
        signal: ctl.signal, onText, onEvent, onTick: (s) => { th.textContent = s < 4 ? firstLabel || 'שחר חושב…' : 'שחר כותב… ' + Math.round(s) + ' שנ׳'; },
      });
    } catch (e) {
      res = { text: ctl.signal.aborted || e.message === 'בוטל' ? 'עצרתי. אפשר לשאול שוב, או לנסח אחרת.' : 'משהו השתבש בחיבור. נסו שוב בעוד רגע.', hits: [], mode: 'none' };
    }
    const kbHits = (res.hits || []).map((h) => ({ title: h.doc.title, h: h.h, t: h.t, valid: validTo(h.doc) }));
    // an answer that sends someone to ער"ן is a serious one, even when the question did not match (2026-11-28 audit)
    const m = { role: 'bot', text: res.text, mode: res.mode, crisis: !!res.crisis || (res.mode === 'llm' && /ער["״]ן|\b1201\b/.test(res.text || '')), hits: srcs.concat(kbHits.filter((h) => !srcs.some((x) => x.title === h.title && x.h === h.h))), trace: steps.map((x) => x.detail || x.label) };
    if (askArea) m.ask = askArea; // asked (or tried to) once in this chat
    const col = col0;
    if (trace) trace.innerHTML = traceHTML(steps, false);
    const hold = $('.ans-wait', ans); if (hold) hold.remove();
    if (m.crisis) col.insertAdjacentHTML('afterbegin', '<div class="care"><b>לא לבד:</b> ער"ן 1201 (24/7) · מד"א 101 · דיקנאט הסטודנטים</div>');
    // the rest of the answer comes out at the same calm pace, then the last touches are drawn
    if (Viz) {
      startWriting();
      if (ctl.signal.aborted) pace.skip();
      await pace.done(m.text);
      live.finish(m.text);
    } else { const b = $('.think-b', col); if (b) b.remove(); col.appendChild(ans); ans.innerHTML = '<div class="bubble"></div>'; await typeOut($('.bubble', ans), m.text); }
    pace = null;
    $('.av', shell).classList.add('pop');
    const asked = !!$('.vz-choices', ans);
    // a teaching answer that came without any visual gets the illustration of its topic
    const hard = kb.EMO.test(q) && !/שמח|הצלחתי|התרגשתי/.test(q);
    if (Viz && res.mode === 'llm' && !m.crisis && !hard && !extra.voice && !asked) { const auto = Viz.autoVisual(ans, q, m.text); if (auto) m.auto = auto; }
    // the model failed this time: say what happened, keep what arrived, one tap to retry or continue
    if (res.mode === 'error') {
      const row = shell;
      col.insertAdjacentHTML('beforeend', '<p class="ans-err">' + icon(res.partial ? 'clock' : 'alert') + '<span>' + (res.partial ? 'התשובה נעצרה באמצע.' : 'לא הצלחתי לענות הפעם.') + '</span></p>');
      hydrateIcons(col);
      if (res.partial) { history.push(Object.assign(m, { mode: 'llm', cut: true })); save(); }
      else { // the question goes back out of the history, and comes back with the retry
        const k = history.map((x) => x.role).lastIndexOf('user'); if (k >= 0) history.splice(k, 1); save();
      }
      showQR(col, res.partial ? [{ t: 'להמשיך', say: 'המשך בבקשה מהמקום שבו נעצרת' }] : [{ t: 'לנסות שוב', act: () => { const me = row.previousElementSibling; if (me && me.classList.contains('me')) me.remove(); row.remove(); ask(q, extra); } }]);
      checkJump();
      ctl = null; busy = false; send.hidden = false; stop.hidden = true;
      document.dispatchEvent(new CustomEvent('shachar:answer', { detail: { text: m.text, row: shell, q } }));
      return m;
    }
    if (!asked) { col.insertAdjacentHTML('beforeend', extrasHTML(m)); hydrateIcons(col); }
    // the buttons under the answer: what the model suggests next (```next), or the courses when someone wants to learn
    const nx = Viz ? Viz.nexts(m.text).map((t) => ({ t })) : [];
    const LD = S.learnData, wantsToLearn = LD && (res.mode === 'canned' || !LD.get().active) && q.length < 60 && /ללמוד|תלמד|ללמד|לתרגל|חומר|קורס|עזור לי|תעזור לי|במה נתחיל|רוצה ללמוד|^(היי|הי|שלום|מה נשמע)/.test(q);
    if (asked) { /* the card is the next step */ }
    else if (wantsToLearn && !extra.chosen) showQR(col, LD.COURSES.map((c) => ({ t: c.title, act: learnGo(c.id) })).concat(nx.filter((x) => !LD.COURSES.some((c) => c.title === x.t)).slice(0, 1)));
    else if (nx.length) showQR(col, nx);
    else if (res.mode !== 'none' || res.hits.length) showQR(col, repliesFor(q, res, steps));
    follow(); watchGrow(shell, 4000); // the buttons just added (and a picture still loading) stay in view for a reader at the end
    history.push(m); save();
    ans._m = m;
    if (drawP && !m.crisis) attachVisual(shell, m, drawP);
    ctl = null; busy = false; send.hidden = false; stop.hidden = true;
    if (!matchMedia('(pointer: coarse)').matches) input.focus();
    document.dispatchEvent(new CustomEvent('shachar:answer', { detail: { text: m.text, row: shell, q } })); // the voice reads it aloud when asked by voice
    return m;
  }
  /** the student answered the level-and-goal card (vals null: skipped): remember it, then the lesson starts */
  function chooseLevel(ans, area, text, vals) {
    const m = ans._m || [...history].reverse().find((x) => x.role === 'bot' && x.ask);
    if (m) { m.picks = vals || null; save(); }
    if (vals && A) { const L = levels(); L[area] = { t: text.replace(/\n/g, '; '), at: Date.now() }; A.mem.set('levels', L); }
    if (busy) return;
    ask(vals ? text : 'אפשר לדלג על השאלות, פשוט לענות', { chosen: { area, vals } });
  }

  /* ---------- the composer: free questions, or an answer the learning flow is waiting for ---------- */
  let waiting = null;
  function waitText(placeholder) {
    cancelWait();
    return new Promise((resolve) => {
      waiting = resolve;
      input.setAttribute('placeholder', placeholder || PH);
      form.classList.add('awaiting');
      if (!matchMedia('(pointer: coarse)').matches) input.focus();
      document.dispatchEvent(new CustomEvent('shachar:wait', { detail: true }));
    });
  }
  function cancelWait() {
    if (!waiting) return;
    const r = waiting; waiting = null;
    input.setAttribute('placeholder', PH); form.classList.remove('awaiting');
    document.dispatchEvent(new CustomEvent('shachar:wait', { detail: false }));
    r(null);
  }
  form.addEventListener('submit', (e) => {
    e.preventDefault();
    const v = input.value;
    if (!v.trim()) return;
    input.value = ''; autosize(); form.classList.remove('has-text');
    // a phone: the keyboard closes once the message is sent, so the answer has the whole screen to be read and scrolled
    // (2026-11-29: with the keyboard still open, only a thin strip of the conversation was left to swipe)
    if (matchMedia('(pointer: coarse)').matches) input.blur();
    if (waiting) {
      const { text } = maskPII(v.trim());
      const r = waiting; waiting = null;
      input.setAttribute('placeholder', PH); form.classList.remove('awaiting');
      document.dispatchEvent(new CustomEvent('shachar:wait', { detail: false }));
      clearQR();
      history.push({ role: 'user', text }); save(); add(meHTML(text));
      r(text);
      return;
    }
    ask(v);
  });
  input.addEventListener('keydown', (e) => { if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); form.requestSubmit(); } });
  function autosize() { input.style.height = ''; input.style.height = Math.min(160, input.scrollHeight) + 'px'; }
  input.addEventListener('input', () => { autosize(); form.classList.toggle('has-text', !!input.value.trim()); });
  stop.addEventListener('click', () => { typeTokenCancelled = true; if (pace) pace.skip(); if (ctl) ctl.abort(); });
  // a tap on the answer while it is being written shows all of it at once
  log.addEventListener('click', (e) => { if (pace && pace.busy && e.target.closest('.row.bot:last-of-type .ans') && !e.target.closest('button, a, input, label')) pace.skip(); });
  $('[data-clear]').addEventListener('click', () => { history = []; save(); location.reload(); });

  /* ---------- copy / handoff ---------- */
  const dlg = $('#handoff');
  function openHandoff() {
    const lastQ = [...history].reverse().find((m) => m.role === 'user');
    dlg.querySelector('textarea').value = lastQ ? 'שאלתי את שחר: "' + lastQ.text + '". אשמח לעזרה.' : '';
    dlg.showModal ? dlg.showModal() : dlg.setAttribute('open', '');
  }
  log.addEventListener('click', async (e) => {
    const c = e.target.closest('[data-copy]');
    if (c) {
      const text = Array.from(c.closest('.col').querySelectorAll('.ans > .bubble:not(.think-b), .col > .bubble:not(.think-b)')).map((b) => (b.innerText || b.textContent).trim()).join('\n\n');
      try { await navigator.clipboard.writeText(text); toast('הועתק'); } catch { toast('לא הצלחתי להעתיק', 'warn'); }
    }
    if (e.target.closest('[data-handoff]')) openHandoff();
  });
  $$('[data-close]', dlg).forEach((b) => b.addEventListener('click', () => dlg.close()));
  dlg.addEventListener('click', (e) => { if (e.target === dlg) dlg.close(); });
  $('[data-ticket]').addEventListener('submit', async (e) => {
    e.preventDefault();
    const f = e.target, { text } = maskPII(f.body.value);
    const t = { id: 'P-' + Date.now().toString(36).toUpperCase().slice(-6), fac: f.fac.value, body: text, at: new Date().toISOString() };
    const ts = store.get('tickets', []); ts.unshift(t); store.set('tickets', ts.slice(0, 30));
    try { await navigator.clipboard.writeText('פנייה ' + t.id + '\n' + t.fac + '\n' + t.body); } catch { /* clipboard may be blocked */ }
    dlg.close(); toast('הפנייה ' + t.id + ' נשמרה במכשיר והועתקה. אפשר להדביק אותה במייל לרכזת'); // a demo: nothing is sent anywhere, so it does not promise an answer
  });

  /* ---------- API for the learning flows ---------- */
  S.chat = {
    log, form, input, add, typeOut, waitText, cancelWait, maskPII, toBottom, atBottom, showQR, clearQR, g, ask,
    get waiting() { return !!waiting; },
    /** a user line (data.js), remembered like any question */
    me(t) { const { text } = maskPII(t); history.push({ role: 'user', text }); save(); return add(meHTML(text)); },
    /** remember a bot line without drawing it (the drawing is someone else's) */
    remember(t) { history.push({ role: 'bot', text: t, plain: true }); save(); },
    /** a plain bot message, typed out live and remembered (remember:false for a passing line) */
    async say(text, opts) {
      typeTokenCancelled = false;
      clearQR();
      const row = add('<div class="row bot">' + AV() + '<div class="col"><div class="bubble"></div></div></div>');
      if (!opts || opts.remember !== false) { history.push({ role: 'bot', text, plain: true }); save(); }
      await typeOut($('.bubble', row), text);
      $('.av', row).classList.add('pop');
      if (atBottom()) toBottom();
      return row;
    },
    thinking(label) { return botShell(label); },
    /** a turn of a live call: both sides are written in as they are said, and remembered when the turn ends */
    voiceTurn() {
      clearQR();
      let meRow = null, botRow = null, view = null, me = '', him = '', ended = false, care = false, entry = null, drawP = null;
      const bot = () => {
        if (botRow) return;
        botRow = add('<div class="row bot voice-turn">' + AV() + '<div class="col"><div class="ans"></div></div></div>', true);
        view = Viz ? Viz.live($('.ans', botRow), { animate: false, noCaret: true }) : null;
        // his answer has started, so the question is whole: ask for its visual now (a moment later, for the last words)
        setTimeout(() => {
          if (drawP || care || !wantsDraw(me)) return;
          drawP = drawFor(me, him);
          drawP.then(() => { if (!care) attachVisual(botRow, entry, drawP); });
        }, 700);
      };
      // a call that touches on distress gets the same "not alone" card as the written chat (2026-11-28: a number
      // said aloud can come out wrong in the transcript, "201" for 1201, so the right numbers stay in writing)
      const careCheck = () => {
        if (care || !botRow || !((kb.CRISIS && kb.CRISIS.test(me)) || /ער["״]ן|1201/.test(him))) return;
        care = true;
        $('.col', botRow).insertAdjacentHTML('afterbegin', '<div class="care"><b>לא לבד:</b> ער"ן 1201 (24/7) · מד"א 101 · דיקנאט הסטודנטים</div>');
      };
      /* the chat follows what is said in the call (2026-11-29: "it should scroll with what he says, so I don't have to
         scroll every second"): each new turn brings the end into view, and while it is said the end stays in view, its
         picture too. Scrolling up during a turn lets go (the same rule as a written answer); the next turn follows again. */
      return {
        you(t) {
          me = maskPII(String(t || '').replace(/\s+/g, ' ').trim()).text; if (!me) return;
          if (meRow) { $('.bubble', meRow).textContent = me; follow(); return; }
          if (botRow) { botRow.insertAdjacentHTML('beforebegin', meHTML(me)); meRow = botRow.previousElementSibling; } else meRow = add(meHTML(me), true);
          stick = true; follow();
        },
        him(t) {
          him = (Viz && Viz.untag ? Viz.untag(t) : String(t || '')).replace(/[ \t]+/g, ' ').trim(); if (!him) return;
          const first = !botRow; bot(); careCheck();
          if (first) { stick = true; watchGrow(botRow, 0); }
          if (view) view.update(him); else $('.ans', botRow).textContent = him;
          follow();
        },
        end() {
          if (ended) return; ended = true;
          if (me) history.push({ role: 'user', text: me });
          if (him) {
            careCheck();
            // a visual that already arrived goes into the entry with the words; one that comes later is added by attachVisual
            const drawn = botRow && $('.call-vz', botRow) && drawP ? $('.call-vz', botRow)._block : '';
            entry = { role: 'bot', text: him + (drawn ? '\n\n' + drawn : ''), mode: 'llm', voice: true, plain: true, crisis: care };
            history.push(entry); if (view) view.finish(him);
            follow(); watchGrow(botRow, 6000); // the picture of this turn may still be on its way
          }
          if (me || him) save();
          if (A) A.mem.set('lastSeen', Date.now());
        },
      };
    },
    /** the last few messages as plain text (a call picks the conversation up from here) */
    recent(n) { return history.filter((m) => !m.pending && m.kind !== 'card' && m.text).slice(-(n || 6)).map((m) => ({ role: m.role === 'user' ? 'user' : 'bot', text: (m.role === 'user' || !Viz ? m.text : Viz.plain(m.text)).slice(0, 600) })); },
    /** an interactive card; it is remembered (as a static copy) once persist() is called */
    card(html) {
      clearQR();
      const row = add('<div class="row bot lx-row lx-live">' + AV() + '<div class="col">' + html + '</div></div>');
      const entry = { role: 'bot', kind: 'card', html: '', sum: '', pending: true };
      history.push(entry);
      row._entry = entry;
      return row;
    },
    persist(row, sum) {
      row.classList.remove('lx-live'); row.classList.add('lx-done');
      const e = row._entry; if (!e) return;
      e.html = $('.col', row).innerHTML; e.sum = sum || ''; delete e.pending; save();
    },
    /** drop cards nobody answered (when the user jumps to something else) */
    dropLive() {
      $$('.lx-row.lx-live', log).forEach((row) => { const i = history.indexOf(row._entry); if (i >= 0) history.splice(i, 1); row.remove(); });
      cancelWait();
    },
    hello: () => (empty && empty.isConnected ? empty : null),
    hasHistory: () => history.some((m) => !m.pending),
  };

  /* ---------- the empty chat: greeting, form of address, question of the day ---------- */
  const name = A ? (A.nameHe ? A.nameHe() : A.firstName()) : ''; // in Hebrew when known (2026-11-29: "היי Noam!")
  const lastSeen = A ? A.mem.get('lastSeen', 0) : 0;
  const away = Date.now() - lastSeen;
  // a calm first screen: a greeting, the courses (learn.js), and three short ideas. Nothing else.
  if (empty) {
    const h1 = $('h1', empty), p = $('h1 + p', empty), say = $('[data-say]', empty);
    h1.textContent = name ? 'היי ' + name + '!' : 'היי, אני שחר!';
    // Shachar says it himself, in a speech bubble: the course is the main thing here
    say.textContent = g('בחרי את הקורס שלך', 'בחר את הקורס שלך', 'בחרו את הקורס שלכם');
    say.hidden = false;
    p.textContent = lastSeen ? g('טוב לראות אותך שוב. או פשוט כתבי לי כל שאלה.', 'טוב לראות אותך שוב. או פשוט כתוב לי כל שאלה.', 'טוב לראות אותך שוב. אפשר גם פשוט לשאול אותי כל דבר.')
      : g('או פשוט כתבי לי כל שאלה.', 'או פשוט כתוב לי כל שאלה.', 'אפשר גם פשוט לשאול אותי כל דבר.');
    const day = Math.floor(Date.now() / 864e5);
    const sp = SPARKS[day % SPARKS.length];
    const basic = [{ t: sp.k, q: sp.q, spark: true }, { t: 'מתכוננים למבחן', q: SUGGEST[0] }, { t: 'נכשלתי בקורס', q: SUGGEST[1] }];
    const smart = [
      { t: 'מתי המבחן הקרוב שלי?', q: 'מתי המבחן הכי קרוב שלי, ומה עוד מחכה לי עד אז?', i: 'calendar' },
      { t: 'הממוצע שלי בגרף', q: 'תראה לי בגרף איך הממוצע שלי השתנה מסמסטר לסמסטר', i: 'chart' },
      { t: 'סטיית תקן, בהמחשה', q: 'תסביר לי בפשטות מה זו סטיית תקן, עם המחשה', i: 'sparkle' },
    ];
    const sugs = $('[data-sugs]');
    const paint = () => {
      const ideas = S.claude && S.claude.ok && S.claude.tools ? smart : basic;
      if (sugs.dataset.kind === (ideas === smart ? 's' : 'b')) return;
      sugs.dataset.kind = ideas === smart ? 's' : 'b';
      sugs.innerHTML = ideas.map((x) => '<button class="sug' + (x.spark ? ' spark-sug' : '') + '" type="button" data-q="' + esc(x.q) + '" title="' + esc(x.q) + '">' + (x.spark ? icon('sparkle') : x.i ? icon(x.i) : '') + esc(x.t) + '</button>').join('');
    };
    paint(); local.on(paint);
    sugs.addEventListener('click', (e) => { const b = e.target.closest('.sug'); if (b) ask(b.dataset.q); });
  }
  let lastQ = '';
  if (history.length) history.forEach((m, i) => {
    if (m.role === 'user' && m.hidden) { lastQ = m.text; return; } // asked by a button: never shown as a message
    const el = add(m.role === 'user' ? meHTML(m.text) : botHTML(m));
    if (m.role === 'user') { lastQ = m.text; return; }
    if (m.kind !== 'card' && Viz) {
      const a = $('.ans', el);
      if (!a) return;
      a._m = m;
      const q0 = lastQ, open = m.ask && m.picks === undefined && i === history.length - 1; // the card is still waiting for an answer
      Viz.live(a, { ask, animate: false, noCaret: true, picks: open ? undefined : m.ask ? (m.picks || null) : undefined, choose: (t, vals) => chooseLevel(a, m.ask || areaOf(q0), t, vals) }).finish(m.text);
      if (m.auto) Viz.autoVisual(a, lastQ, m.text);
    }
  });

  // the form of address is guessed from the name (account.js) and can be changed in "הזיכרון שלי"

  // the subject of the last conversation, in a few words: the last clear question, without its question words
  function topicOf(list) {
    const asks = list.filter((m) => m.role === 'user' && !m.hidden && m.text).map((m) => m.text.replace(/\s+/g, ' ').trim());
    for (let i = asks.length - 1; i >= 0; i--) {
      const q = asks[i].split(/[?？!.]/)[0].trim();
      let m = q.match(/^(?:אז\s+)?מה\s+ההבדל\s+(בין\s+.{3,40})$/), t = m ? 'ההבדל ' + m[1] : '';
      if (!t) {
        m = q.match(/^(?:אז\s+)?(?:מה\s+(?:זה|זו|זאת|הם|הן)\s+(?:בעצם\s+)?|תסביר(?:י)?\s+(?:לי\s+)?(?:מה\s+(?:זה|זו)\s+|על\s+|את\s+)?|הסבר\s+(?:על\s+)?|אפשר\s+להסביר\s+(?:לי\s+)?(?:מה\s+(?:זה|זו)\s+|על\s+)?)(.{3,40})$/);
        t = m ? m[1] : '';
      }
      t = t.replace(/\s+(?:עם|בעזרת)\s+(?:המחשה|אנימציה|דוגמה).*$/, '').replace(/\s+(?:בעצם|בבקשה|בקצרה|שוב)$/, '').trim();
      if (t.length >= 3 && !/(?:^|\s)(?:את\s+)?(?:זה|זו|זאת|הזה|הזו|הזאת|הם|הן)$/.test(t)) return t;
    }
    return '';
  }
  // welcome back, with a thread to the last conversation (continuity keeps people coming back)
  if (!empty && history.length && away > 3 * 36e5) {
    const lastUser = [...history].reverse().find((m) => m.role === 'user' && !m.hidden && m.text && m.text.length > 6);
    const topic = topicOf(history);
    const hi = (name ? 'היי ' + name + '! ' : 'היי! ') + g('טוב שחזרת.', 'טוב שחזרת.', 'טוב לראות אותך שוב.');
    const line = hi + (topic ? ' בפעם הקודמת דיברנו על ' + topic + '. איך זה הסתדר?' : ' על מה בא לך לדבר היום?');
    S.chat.say(line, { remember: false }).then((row) => showQR($('.col', row), topic ? [
      { t: 'הסתדר!', say: 'זה הסתדר, תודה!' }, { t: 'עוד לא ממש', say: 'עוד לא ממש הסתדר' }, { t: 'משהו אחר', act: () => input.focus() },
    ] : [{ t: 'ללמוד משהו קצר', act: () => S.learn && S.learn.openCourses() }, { t: 'סתם לדבר', say: 'בא לי סתם לדבר קצת' }]));
  }
  if (A) A.mem.set('lastSeen', Date.now());

  // the status line shows only when a model is actually connected (no "sources only" note, no connect button)
  local.on((m) => {
    const on = m.state === 'ok' || m.state === 'busy';
    const eng = S.ai.which();
    status.textContent = m.state === 'busy' ? 'שחר כותב…' : eng === 'claude' ? 'מחובר · ' + (S.claude.label || 'Claude') : on ? 'מחובר · רץ על המחשב הזה' : '';
    status.parentElement.hidden = !status.textContent;
    if (dot) dot.className = 'st-dot' + (m.state === 'busy' ? ' busy' : on || eng === 'claude' ? ' on' : '');
  });

  // "new chat" sits in the top bar (as in ChatGPT): a clean chat, while what was learned and remembered stays
  const newBtn = $('[data-clear]'), navEnd = $('.nav-end');
  if (newBtn && navEnd) { navEnd.appendChild(newBtn); newBtn.setAttribute('aria-label', 'שיחה חדשה'); newBtn.title = 'שיחה חדשה. ההתקדמות והזיכרון נשמרים'; }

  /* ---------- liquid glass on the composer ----------
     Only with a mouse: on a phone the moving glass is redrawn every frame and made scrolling stutter;
     phones keep the same frosted glass, still. */
  const touch = matchMedia('(pointer: coarse)').matches;
  if (window.Liquid && !touch) {
    const comp = Liquid.attach(form, { radius: 26, band: 30, scale: 40, ripple: .25, blur: 4, saturate: 180, freq: .011 });
    let lastTop = log.scrollTop;
    log.addEventListener('scroll', () => { const v = log.scrollTop - lastTop; lastTop = log.scrollTop; Liquid.kick(v, [comp]); }, { passive: true });
  }

  /* ---------- the page stays put ----------
     Only the conversation scrolls. A phone browser may still move the whole page (to show the box over the keyboard, or
     when its address bar hides); once the keyboard is closed it goes back, so the composer and the scrolling never get stuck. */
  const settle = () => {
    const kb = window.visualViewport && visualViewport.height < innerHeight - 120; // the keyboard is open
    if (!kb && (scrollY || document.documentElement.scrollTop)) scrollTo(0, 0);
  };
  addEventListener('scroll', settle, { passive: true });
  if (window.visualViewport) visualViewport.addEventListener('resize', () => setTimeout(settle, 60));
  input.addEventListener('blur', () => setTimeout(settle, 250));

  /* a finger moving up or down anywhere on the chat screen scrolls the conversation (2026-11-29: on a phone, a swipe that
     started on the composer, its buttons or the top bar did nothing; with the keyboard open that was most of the screen).
     A tap stays a tap, a sideways move is left alone, and a quick flick glides on a little. */
  if (touch) {
    const zones = [dock, $('.chat-page .nav')].filter(Boolean);
    let y0 = 0, x0 = 0, last = 0, lastT = 0, v = 0, on = false, moved = false, fling = 0;
    const start = (e) => {
      if (e.touches.length !== 1) { on = false; return; }
      if (e.target.closest('textarea') && input.scrollHeight > input.clientHeight + 2) return; // a long message scrolls in its own box
      cancelAnimationFrame(fling);
      on = true; moved = false; y0 = last = e.touches[0].clientY; x0 = e.touches[0].clientX; lastT = performance.now(); v = 0;
    };
    const move = (e) => {
      if (!on || e.touches.length !== 1) return;
      const y = e.touches[0].clientY, x = e.touches[0].clientX;
      if (!moved) {
        if (Math.abs(y - y0) < 8 && Math.abs(x - x0) < 8) return;
        if (Math.abs(x - x0) > Math.abs(y - y0)) { on = false; return; }
        moved = true;
      }
      const now = performance.now(), dy = y - last;
      log.scrollTop -= dy; v = dy / Math.max(1, now - lastT); last = y; lastT = now;
    };
    const end = () => {
      if (!on) return;
      on = false;
      if (!moved) return;
      let vel = v * 16; // px per frame
      const glide = () => { if (Math.abs(vel) < .4) return; log.scrollTop -= vel; vel *= .94; fling = requestAnimationFrame(glide); };
      if (Math.abs(vel) > 1) fling = requestAnimationFrame(glide);
    };
    zones.forEach((z) => {
      z.addEventListener('touchstart', start, { passive: true });
      z.addEventListener('touchmove', move, { passive: true });
      z.addEventListener('touchend', end, { passive: true });
      z.addEventListener('touchcancel', end, { passive: true });
    });
    log.addEventListener('touchstart', () => cancelAnimationFrame(fling), { passive: true });
  }

  hydrateIcons();
  S.owlLive && S.owlLive($('[data-owl]'));
  const q = new URLSearchParams(location.search).get('q');
  if (q) { // a request from the home page: drop it from the address (a reload must not ask again), then ask it once
    // the AI server is still being found when the page opens, so wait for it (a few seconds at most) before asking
    try { window.history.replaceState(null, '', location.pathname + location.hash); } catch (e) { /* ignore */ } // `history` here is the chat's own list
    let asked = false, off = null;
    const go = () => { if (asked) return; asked = true; if (off) off(); ask(q.slice(0, 300)); };
    off = local.on(() => { if (S.ai.which() === 'claude') go(); });
    if (asked) off();
    setTimeout(go, 9000); // no AI by then: answer from what is on the site
  }
})();
