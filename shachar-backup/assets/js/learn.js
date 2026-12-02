/* שחר · learn — learning inside an open chat.
   There is no course track and nothing to click through: you just talk with Shachar and learn. He teaches with live
   animations and simulations, checks with questions, and keeps track by himself of how much of each course you know:
   every quiz on course material carries its topic, and a topic counts as mastered after 3 right answers at 70%+.
   "הלמידה שלי" shows the percent per course and every topic; a new chat starts clean but remembers all of it.
   Without a model on the server (the public demo), a topic opens its written lesson, its simulation and practice. */
(function () {
  'use strict';
  const S = window.Shachar;
  const { $, esc, icon, hydrateIcons, toast } = S;
  const A = S.account, C = S.chat;
  const COURSES = window.SHACHAR_COURSES || [];
  if (!A || !COURSES.length) return;
  const byId = (id) => COURSES.find((c) => c.id === id);

  /* ---------- state, per user (the old fixed-track state is converted once) ---------- */
  function migrate(o) {
    o = o || {};
    o.courses = o.courses || {}; o.xp = o.xp || 0; o.days = o.days || { last: '', streak: 0 }; o.log = o.log || {};
    o.stats = Object.assign({ answers: 0, correct: 0, videos: 0, reviews: 0 }, o.stats || {});
    Object.keys(o.courses).forEach((id) => {
      const s = o.courses[id];
      if (s && !s.topics) {
        const t = {};
        (s.done || []).forEach((u) => { t[u] = { seen: true, right: 3, total: 3, at: 0 }; });
        o.courses[id] = { cur: s.placed ? s.unit || null : null, topics: t };
      }
    });
    if (o.active && !byId(o.active)) o.active = null;
    return o;
  }
  let L = migrate(A.mem.get('learn', null));
  const save = () => A.mem.set('learn', L);
  const cs = (id) => (L.courses[id] = L.courses[id] || { cur: null, topics: {} });
  const tp = (id, u) => (cs(id).topics[u] = cs(id).topics[u] || { seen: false, right: 0, total: 0, at: 0 });
  /** '' (not yet) · 'learning' · 'mastered' (3+ right answers, 70%+) */
  function stateOf(id, u) {
    const t = ((L.courses[id] || {}).topics || {})[u];
    if (!t) return '';
    if (t.right >= 3 && t.right / Math.max(1, t.total) >= .7) return 'mastered';
    return t.seen || t.total ? 'learning' : '';
  }
  // each of the 5 topics is worth 20%: 4% once it was learned, +5% for each right answer, all 20% when mastered,
  // so every right answer visibly moves the percent
  function topicPct(id, u) {
    const t = ((L.courses[id] || {}).topics || {})[u], st = stateOf(id, u);
    if (st === 'mastered') return 20;
    if (!t || !st) return 0;
    return Math.min(19, 4 + Math.min(3, t.right || 0) * 5);
  }
  const pct = (id) => Math.min(100, byId(id).units.reduce((p, U, i) => p + topicPct(id, i + 1), 0));
  const started = (id) => byId(id).units.some((U, i) => stateOf(id, i + 1));
  const mastered = (id) => byId(id).units.filter((U, i) => stateOf(id, i + 1) === 'mastered').length;
  const today = (d) => (d || new Date()).toLocaleDateString('en-CA');
  function touchDay() {
    const t = today();
    if (L.days.last === t) return;
    L.days.streak = L.days.last === today(new Date(Date.now() - 864e5)) ? (L.days.streak || 0) + 1 : 1;
    L.days.last = t;
  }
  function addXP(n) {
    L.xp = (L.xp || 0) + n; const t = today(); L.log[t] = (L.log[t] || 0) + n;
    Object.keys(L.log).sort().slice(0, -60).forEach((k) => delete L.log[k]);
    touchDay(); save();
  }
  const LABEL = { mastered: 'שולט', learning: 'בתהליך', '': 'עוד לא' };

  /* ---------- what the model knows about the learning ---------- */
  // every course topic has an id the model puts on its quizzes, so progress is kept without any course "mode"
  const CATALOG = 'מזהי הנושאים בקורסים (ל-topic בשאלות quiz): ' + COURSES.map((c) => c.title + ': ' + c.units.map((U, i) => c.id + '-' + (i + 1) + ' ' + U.t).join(', ')).join(' | ') + '.';
  const TUTOR = 'איך מלמדים: צעד קטן בכל תשובה, בגוף שני, חם וברור. ' +
    'כשפותחים נושא: משפט או שניים של אינטואיציה, ואז המחשה אחת בלבד (אנימציה מוכנה, anim, שמתאימה לנושא) שמראה את הרעיון, ובסוף חובה שאלת בדיקה אחת כבלוק quiz עם topic. ' +
    'שאלת בדיקה עם תשובה אחת נכונה תמיד נכתבת כבלוק quiz עם topic (כפתורים שהסטודנט לוחץ, וכך נשמרת ההתקדמות שלו), לא כשאלה בטקסט. שאלה פתוחה רק כשמבקשים להסביר במילים. ' +
    'כשהסטודנט עונה: אמור לו אם צדק ולמה, בגוף שני ובלי ציון מספרי. אם טעה או לא יודע, תן רמז או דוגמה אחרת ושאלה קלה יותר. כשהוא מצליח, העלה קצת את הרמה. ' +
    'כשמבקשים ללמוד קורס, "את כל החומר" או "הסבר קצר" בלי נושא: סקירה קצרה של הקורס במפת מושגים או באנימציה, ואז התחל מהנושא הראשון שעוד לא נלמד. ' +
    'כשהנושא ידוע, אל תשאל "על איזה נושא". אפשר לחרוג מהנושאים כשהסטודנט מבקש משהו קרוב. ' +
    'שאלות טובות: מגוונות (חישוב קצר, מקרה מהחיים, "מה יקרה אם…", מציאת טעות), עם 3 או 4 תשובות סבירות, והסבר קצר לתשובה הנכונה.';
  /* a phone call has no buttons: a quiz "block" came out as raw <quiz><option> tags in the call's transcript
     (2026-11-29, live site). In a call, practice questions are asked aloud and answered aloud. */
  const TUTOR_VOICE = 'איך מלמדים בשיחה קולית: צעד קטן בכל פעם, במשפטים קצרים ומדוברים. ' +
    'שאלת תרגול שואלים בעל פה: אומרים את השאלה, ואם יש אפשרויות, אומרים אותן במילים ("אפשרות ראשונה…, שנייה…, שלישית…"), ומחכים שהסטודנט יענה בקול. ' +
    'אף פעם לא כותבים ולא אומרים quiz, תגיות (כמו <option>), JSON, topic או קוד. ' +
    'כשהסטודנט עונה: אמור אם צדק ולמה, ואם טעה תן רמז ושאלה קלה יותר. כשהוא מצליח, העלה קצת את הרמה.';
  A.mem.providers.push({
    profile(opts) {
      const voice = !!(opts && opts.voice);
      const c = L.active && byId(L.active);
      const parts = COURSES.filter((x) => started(x.id)).map((x) => x.title + ' ' + pct(x.id) + '% (' + x.units.map((U, i) => U.t + ': ' + LABEL[stateOf(x.id, i + 1)]).join('; ') + ')');
      let t = (parts.length ? 'מה הסטודנט כבר למד איתך: ' + parts.join(' | ') + '.' + (voice ? '' : '\n') : '') + (voice ? '' : CATALOG);
      if (c) {
        const cur = cs(c.id).cur, U = cur ? c.units[cur - 1] : null;
        t += '\nלאחרונה למדתם את הקורס "' + c.title + '".' +
          (U ? ' הנושא האחרון: "' + U.t + '". חומר הלימוד הרשמי שלו (התבסס עליו ואל תסתור אותו): ' + U.lesson + ' דימוי שעוזר: ' + U.tip : '');
      }
      return (t + '\n' + (voice ? TUTOR_VOICE : TUTOR)).trim();
    },
    panel() {
      const rows = COURSES.filter((c) => started(c.id)).map((c) =>
        '<li><span class="lx-ic">' + icon(c.icon) + '</span><div><b>' + esc(c.title) + ' · ' + pct(c.id) + '%</b><small>' + mastered(c.id) + ' מתוך 5 נושאים בשליטה</small><span class="lx-bar"><i style="width:' + pct(c.id) + '%"></i></span></div></li>').join('');
      return '<h3 class="me-h3">' + icon('cap') + 'לימודים</h3>' + (rows
        ? '<p class="me-stats">' + icon('star') + (L.xp || 0) + ' XP · ' + icon('flame') + 'רצף ' + (L.days.streak || 0) + ' ימים</p><ul class="me-learn">' + rows + '</ul>'
        : '<p class="me-empty">עוד לא התחלת ללמוד. פשוט כותבים לשחר מה בא ללמוד.</p>');
    },
  });

  S.learnData = { get: () => L, byId, COURSES, stateOf, pct, started, LABEL };
  S.learnXP = addXP;

  /* ---------- learn by doing: one hands-on visual per topic (the lesson when no model is connected) ---------- */
  const LESSON_VIZ = {
    'stats-1': { type: 'anim', name: 'center', values: [60, 70, 70, 80, 90], outlier: 100, title: 'ממוצע, חציון ושכיח' },
    'stats-2': { type: 'anim', name: 'spread', a: [70, 72, 74, 75, 76, 78, 80], b: [52, 60, 68, 75, 82, 90, 98], labels: ['כיתה א׳', 'כיתה ב׳'], title: 'אותו ממוצע, פיזור אחר' },
    'stats-3': { type: 'anim', name: 'normal', mean: 75, sd: 10, x: 85, title: 'איפה הציון שלך בפעמון?' },
    'stats-4': { type: 'anim', name: 'correlation', r: .7, x: 'שעות למידה', y: 'ציון', title: 'מתאם: מה הקשר?' },
    'stats-5': { type: 'anim', name: 'sample', p: .5, title: 'למה מדגם קטן מטעה' },
    'writing-1': { type: 'anim', name: 'build', title: 'שלד של עבודה אקדמית', parts: [
      { t: 'מבוא', d: 'הנושא, למה הוא חשוב, שאלת העבודה או הטענה המרכזית, ומפת דרכים קצרה' },
      { t: 'גוף העבודה', d: 'פרקים, שבכל אחד טענת משנה אחת עם ראיות ממקורות' },
      { t: 'סיכום', d: 'התשובה לשאלה, המשמעות שלה, ומה המגבלות' }] },
    'writing-2': { type: 'anim', name: 'build', title: 'מבנה של פסקה טובה', parts: [
      { t: 'משפט נושא', d: 'הטענה של הפסקה, במשפט אחד' }, { t: 'הסבר', d: 'מה בדיוק הטענה אומרת' },
      { t: 'ראיה', d: 'נתון, מחקר או ציטוט, עם הפניה' }, { t: 'ניתוח', d: 'איך הראיה תומכת בטענה' }, { t: 'קישור', d: 'איך זה מקדם את הטענה המרכזית של העבודה' }] },
    'writing-3': { type: 'compare', title: 'ציטוט ישיר מול פרפרזה', cols: ['ציטוט ישיר', 'פרפרזה'], rows: [
      { k: 'מה עושים', v: ['מעתיקים את המילים בדיוק', 'מנסחים את הרעיון במילים שלכם'] },
      { k: 'מירכאות', v: ['כן', 'לא'] },
      { k: 'הפניה למקור', v: ['כן, עם מספר עמוד', 'כן, תמיד'] },
      { k: 'מתי מתאים', v: ['כשהניסוח עצמו חשוב', 'רוב הזמן: מראה שהבנתם'] }] },
    'writing-4': { type: 'compare', title: 'APA בקצרה', cols: ['בגוף הטקסט', 'ברשימת המקורות'], rows: [
      { k: 'מחבר אחד', v: ['(כהן, 2020)', 'כהן, ר. (2020). שם הספר. הוצאה.'] },
      { k: 'שני מחברים', v: ['(כהן ולוי, 2020)', 'כהן, ר., ולוי, ד. (2020). ...'] },
      { k: 'ציטוט ישיר', v: ['(כהן, 2020, עמ׳ 14)', 'כמו בכל הפניה'] }] },
    'writing-5': { type: 'anim', name: 'transform', title: 'מה מחליפים בכתיבה אקדמית', pairs: [
      { from: 'כולם יודעים ש...', to: 'מחקרים מראים ש... (מקור)', why: 'הכללה מחליפים בראיה' },
      { from: 'זה ממש נורא', to: 'זו בעיה משמעותית', why: 'רגש מחליפים בניסוח ענייני' },
      { from: 'תמיד / אף פעם', to: 'לרוב / במקרים רבים', why: 'ודאות מוחלטת מרככים' },
      { from: 'אני חושב ש...', to: 'ניתן לטעון ש..., משום ש...', why: 'דעה מגבים בנימוק' }] },
    'english-1': { type: 'anim', name: 'highlight', title: 'מילות קישור: לאן הטקסט הולך?', text: 'Online courses are flexible. However, many students feel isolated. Therefore, universities add live sessions.', marks: [
      { t: 'However', label: 'ניגוד', say: 'However: ניגוד. הכיוון מתהפך, ועכשיו מגיע החיסרון' },
      { t: 'Therefore', label: 'תוצאה', say: 'Therefore: תוצאה. מה נובע ממה שנאמר קודם' }] },
    'english-2': { type: 'compare', title: 'skimming מול scanning', cols: ['skimming', 'scanning'], rows: [
      { k: 'המטרה', v: ['להבין על מה הטקסט', 'למצוא פרט מסוים'] },
      { k: 'מה קוראים', v: ['כותרת, תקציר, משפטים ראשונים', 'מחפשים מילה, מספר או שם'] },
      { k: 'מתי', v: ['לפני קריאה מעמיקה', 'כשיש שאלה ממוקדת'] }] },
    'english-3': { type: 'anim', name: 'flow', title: 'איך מוצאים את הרעיון המרכזי', steps: [
      { t: 'קוראים את משפט הנושא', d: 'בדרך כלל המשפט הראשון בפסקה' }, { t: 'מחפשים מילים שחוזרות', d: 'הן מסמנות את הנושא' },
      { t: 'שואלים: על מה כל השאר מדבר?', d: 'דוגמאות ונתונים תומכים ברעיון אחד' }, { t: 'מנסחים במשפט אחד בעברית', d: 'אם אפשר, הבנתם' }] },
    'english-4': { type: 'anim', name: 'word', title: 'מפרקים מילה כדי לנחש אותה', word: 'unbelievable', parts: [{ p: 'un', m: 'לא' }, { p: 'believ', m: 'להאמין' }, { p: 'able', m: 'שאפשר' }], meaning: 'שאי אפשר להאמין לו' },
    'english-5': { type: 'compare', title: 'כתוב במפורש מול הסקה', cols: ['כתוב במפורש', 'הסקה (inference)'], rows: [
      { k: 'מה זה', v: ['מופיע בטקסט מילה במילה', 'נובע מהטקסט, אבל לא כתוב'] },
      { k: 'איך מזהים', v: ['מוצאים את המשפט', 'מילים טעונות, דוגמאות שנבחרו, מה שחסר'] },
      { k: 'שאלה טיפוסית', v: ['According to the text...', 'The author implies...'] }] },
  };
  if (!C) return; // the rest runs inside the chat only

  const rich = S.rich;
  const strong = () => S.ai.which() === 'claude'; // a real model on the server teaches; otherwise the written lessons

  /* ---------- gentle sounds (also used by the settings panel) ---------- */
  let actx = null;
  function sfx(kind) {
    if (A.mem.get('sound', true) === false) return;
    try {
      actx = actx || new (window.AudioContext || window.webkitAudioContext)();
      const t0 = actx.currentTime + .01;
      const seq = { ok: [[784, 0], [1175, .08]], bad: [[247, 0], [196, .11]], win: [[659, 0], [784, .09], [988, .18], [1319, .27]], tap: [[620, 0]] }[kind] || [];
      seq.forEach(([fq, t]) => {
        const o = actx.createOscillator(), gn = actx.createGain();
        o.type = kind === 'bad' ? 'triangle' : 'sine'; o.frequency.value = fq;
        gn.gain.setValueAtTime(0, t0 + t);
        gn.gain.linearRampToValueAtTime(kind === 'tap' ? .035 : .07, t0 + t + .012);
        gn.gain.exponentialRampToValueAtTime(.0001, t0 + t + (kind === 'win' ? .38 : .24));
        o.connect(gn); gn.connect(actx.destination); o.start(t0 + t); o.stop(t0 + t + .42);
      });
    } catch { /* no audio here */ }
  }
  S.sfx = sfx;

  /* ---------- progress comes from the answers, wherever they happen in the chat ---------- */
  const TOPIC = /^([a-z]+)-([1-5])$/;
  document.addEventListener('shachar:quiz', (e) => {
    const d = e.detail || {}, ok = !!d.ok;
    L.stats.answers++; if (ok) L.stats.correct++;
    let id = null, u = null;
    const m = TOPIC.exec(String(d.topic || '').trim().toLowerCase());
    if (m && byId(m[1])) { id = m[1]; u = +m[2]; }
    else if (L.active && cs(L.active).cur && Date.now() - (tp(L.active, cs(L.active).cur).at || 0) < 30 * 6e4) { id = L.active; u = cs(id).cur; } // the topic being learned right now
    if (id && u) {
      L.active = id; cs(id).cur = u;
      const t = tp(id, u), before = stateOf(id, u);
      t.total++; if (ok) t.right++; t.at = Date.now(); t.seen = true;
      if (before !== 'mastered' && stateOf(id, u) === 'mastered') { addXP(15); sfx('win'); toast('שולט/ת ב"' + byId(id).units[u - 1].t + '"! ' + byId(id).short + ' עכשיו ' + pct(id) + '%'); }
    }
    sfx(ok ? 'ok' : 'bad');
    touchDay(); save(); chips();
  });
  document.addEventListener('shachar:cards', () => { L.stats.reviews++; save(); });

  /* learning just by talking counts too: the topic is recognized from the question (and the start of the answer) */
  const KEYS = {
    'stats-1': ['ממוצע', 'חציון', 'שכיח', 'מדדי מרכז'], 'stats-2': ['סטיית תקן', 'סטית תקן', 'פיזור', 'טווח', 'שונות'],
    'stats-3': ['התפלגות נורמלית', 'פעמון', 'ציון תקן', 'ציוני תקן', 'אחוזון'], 'stats-4': ['מתאם', 'קורלציה', 'פירסון'],
    'stats-5': ['מובהקות', 'מובהק', 'מדגם', 'השערת האפס', 'p-value', 'ערך p'],
    'writing-1': ['מבנה של עבודה', 'מבנה עבודה', 'מבוא לעבודה', 'פרק הסיכום', 'שלד של עבודה'], 'writing-2': ['טענה מרכזית', 'תזה', 'פסקה', 'משפט נושא'],
    'writing-3': ['ציטוט', 'פרפרזה', 'העתקה', 'גניבה ספרותית', 'פלגיאט'], 'writing-4': ['apa', 'הפניה', 'הפניות', 'רשימת מקורות', 'ביבליוגרפיה'],
    'writing-5': ['סגנון אקדמי', 'כתיבה אקדמית', 'שפה אקדמית'],
    'english-1': ['מילות קישור', 'however', 'therefore', 'although', 'moreover'], 'english-2': ['skimming', 'scanning', 'קריאה מהירה', 'סקימינג'],
    'english-3': ['רעיון מרכזי', 'main idea', 'topic sentence', 'משפט הנושא'], 'english-4': ['משמעות מילים', 'מילה לא מוכרת', 'מתוך ההקשר', 'תחיליות', 'prefix'],
    'english-5': ['הסקה', 'הסקת מסקנות', 'inference', 'עמדת הכותב'],
  };
  function topicOf(q, a) {
    q = String(q || '').toLowerCase(); a = String(a || '').toLowerCase().slice(0, 300);
    let best = null, top = 0;
    Object.keys(KEYS).forEach((k) => {
      const s = KEYS[k].reduce((n, w) => n + (q.includes(w) ? 2 : 0) + (a.includes(w) ? 1 : 0), 0);
      if (s > top) { top = s; best = k; }
    });
    return top >= 2 ? best : null;
  }
  document.addEventListener('shachar:answer', (e) => {
    const k = topicOf(e.detail && e.detail.q, e.detail && e.detail.text);
    if (!k) return;
    const [id, u] = [k.split('-')[0], +k.split('-')[1]];
    if (!byId(id)) return;
    L.active = id; cs(id).cur = u;
    const t = tp(id, u); t.seen = true; t.at = Date.now();
    touchDay(); save(); chips();
  });

  /* ---------- "הלמידה שלי": the percent per course and every topic ---------- */
  function topicsHTML(c) {
    const cur = cs(c.id).cur;
    return '<ol class="lx-topics">' + c.units.map((U, i) => {
      const u = i + 1, st = stateOf(c.id, u);
      return '<li><button type="button" class="lx-topic ' + st + (u === cur && L.active === c.id ? ' cur' : '') + '" data-lx-topic="' + c.id + ':' + u + '">' +
        '<i>' + (st === 'mastered' ? icon('check') : u) + '</i><span>' + esc(U.t) + '</span><em>' + (u === cur && L.active === c.id && st !== 'mastered' ? 'כאן עצרת' : LABEL[st]) + '</em></button></li>';
    }).join('') + '</ol>';
  }
  let dlg = null;
  function openLearning(focus) {
    if (!dlg) {
      dlg = document.createElement('dialog');
      dlg.className = 'dlg lx-dlg';
      dlg.setAttribute('aria-labelledby', 'lx-dlg-h');
      document.body.appendChild(dlg);
      dlg.addEventListener('click', (e) => {
        if (e.target === dlg || e.target.closest('[data-close]')) return dlg.close();
        const t = e.target.closest('[data-lx-topic]');
        if (t) { dlg.close(); const [id, u] = t.dataset.lxTopic.split(':'); learnTopic(id, +u); }
        const k = e.target.closest('[data-lx-course]');
        if (k) { dlg.close(); go(k.dataset.lxCourse); }
      });
    }
    dlg.innerHTML = '<div class="dlg-in" data-lenis-prevent><div class="dlg-head"><h2 id="lx-dlg-h">הלמידה שלי</h2><button class="round-btn" type="button" data-close aria-label="סגירה">' + icon('x') + '</button></div>' +
      '<p class="lx-dlg-sub">' + icon('flame') + 'רצף ' + (L.days.streak || 0) + ' ימים · ' + icon('star') + (L.xp || 0) + ' XP · נושא נחשב "שולט" אחרי 3 תשובות נכונות</p>' +
      COURSES.map((c) => '<section class="lx-dlg-c' + (focus === c.id ? ' focus' : '') + '"><div class="lx-course-top"><span class="lx-ic">' + icon(c.icon) + '</span><div><h3>' + esc(c.title) + '</h3><small>' + mastered(c.id) + ' מתוך 5 נושאים בשליטה</small></div>' +
        '<span class="lx-ring" style="--p:' + pct(c.id) + '" role="img" aria-label="' + pct(c.id) + '% מהקורס"><b>' + pct(c.id) + '%</b></span></div>' + topicsHTML(c) +
        '<button class="lx-ghost lx-go" type="button" data-lx-course="' + c.id + '">' + icon('play') + (started(c.id) ? 'להמשיך ללמוד' : 'להתחיל ללמוד') + '</button></section>').join('') +
      '<a class="lx-dlg-more" href="progress.html">' + icon('chart') + 'כל ההתקדמות וההישגים</a></div>';
    hydrateIcons(dlg);
    if (dlg.showModal) dlg.showModal(); else dlg.setAttribute('open', '');
    const f = focus && dlg.querySelector('.lx-dlg-c.focus');
    if (f) { const box = dlg.querySelector('.dlg-in'), head = dlg.querySelector('.dlg-head'); box.scrollTop = Math.max(0, f.offsetTop - (head ? head.offsetHeight : 0) - 12); } // the close button stays in view
  }

  /* ---------- learning: just a message in the open chat ---------- */
  function go(id) { // a course: start (or continue) where it stands
    const c = byId(id);
    if (!c) return openLearning();
    if (!strong()) return openLearning(id);
    L.active = id; touchDay(); save(); chips();
    const next = c.units.findIndex((U, i) => stateOf(id, i + 1) !== 'mastered') + 1;
    if (next) { cs(id).cur = next; tp(id, next).at = Date.now(); save(); }
    C.ask(started(id) ? 'בוא נמשיך ב' + c.title + (next ? ', בנושא "' + c.units[next - 1].t + '"' : '') : 'אני רוצה ללמוד ' + c.title + '. בוא נתחיל.');
  }
  function learnTopic(id, u) {
    const c = byId(id), U = c && c.units[u - 1];
    if (!U) return;
    L.active = id; cs(id).cur = u;
    const t = tp(id, u); t.seen = true; t.at = Date.now();
    touchDay(); save(); chips();
    if (strong()) return C.ask('בוא נלמד את "' + U.t + '"');
    staticLesson(c, u);
  }
  /* no model: the written lesson, its hands-on visual, and three questions */
  function staticLesson(c, u) {
    const U = c.units[u - 1];
    C.dropLive();
    const kick = '<div class="lx-kick">' + icon(c.icon) + '<span>' + esc(c.title) + ' · נושא ' + u + ' מתוך 5</span></div>';
    const row = C.card('<div class="lx-card lx-lesson">' + kick + '<h3>' + rich(U.t) + '</h3><p class="lx-body">' + rich(U.lesson) + '</p>' +
      '<p class="lx-tip">' + icon('sparkle') + '<span>' + rich(U.tip) + '</span></p><div class="lx-viz" data-v="lesson"></div>' +
      '<h4 class="lx-sub">' + icon('target') + 'בדקו את עצמכם</h4><div class="lx-viz" data-v="q"></div>' +
      '<div class="lx-actions">' + (u < 5 ? '<button class="lx-btn" type="button" data-lx-topic="' + c.id + ':' + (u + 1) + '">' + icon('play') + 'לנושא הבא</button>' : '') +
      '<button class="lx-ghost" type="button" data-lx-open="' + c.id + '">' + icon('list') + 'הלמידה שלי</button></div></div>');
    const V = window.ShacharViz;
    const spec = LESSON_VIZ[c.id + '-' + u];
    if (spec) V.render($('[data-v="lesson"]', row), { k: 'viz', spec }, {});
    U.mcq.forEach((q) => V.render($('[data-v="q"]', row), { k: 'viz', spec: { type: 'quiz', title: 'שאלה', q: q.q, options: q.o, answer: 0, explain: q.e, topic: c.id + '-' + u } }, {}));
    hydrateIcons(row);
    C.persist(row, '[נושא: ' + U.t + ']');
  }
  // buttons inside written lessons (also on lessons saved in the history)
  C.log.addEventListener('click', (e) => {
    const t = e.target.closest('[data-lx-topic]'), o = e.target.closest('[data-lx-open]');
    if (t && !e.target.closest('dialog')) { const [id, u] = t.dataset.lxTopic.split(':'); learnTopic(id, +u); }
    if (o) openLearning(o.dataset.lxOpen);
  });

  /* ---------- spaced review: the cards that are due come back (spacing + retrieval practice) ---------- */
  function review() {
    const V = window.ShacharViz; if (!V) return;
    const due = V.srs.due().slice(0, 10);
    if (!due.length) { toast('אין כרטיסים לחזרה היום. כל הכבוד!', 'info'); return; }
    C.dropLive();
    const row = C.card('<div class="lx-review"><div class="lx-viz"></div></div>');
    V.render($('.lx-viz', row), { k: 'viz', spec: { type: 'cards', review: true, title: 'חזרה מרווחת של היום', cards: due.map((c) => ({ id: c.id, f: c.f, b: c.b })) } }, {});
    const done = (e) => { document.removeEventListener('shachar:cards', done); C.persist(row, '[חזרה: ידעתי ' + e.detail.got + ' מתוך ' + e.detail.n + ']'); chips(); };
    document.addEventListener('shachar:cards', done);
  }

  /* ---------- the quick bar inside the composer ---------- */
  let bar = null;
  function chips() {
    if (!bar) {
      bar = document.createElement('div');
      bar.className = 'lx-chips'; bar.setAttribute('data-chips', '');
      C.form.insertBefore(bar, C.form.firstChild);
      bar.addEventListener('click', (e) => {
        const b = e.target.closest('[data-c]');
        if (!b) return;
        const k = b.dataset.c;
        if (k === 'learning') openLearning(L.active);
        if (k === 'review') review();
        if (k === 'study') { const on = !A.mem.get('study', false); A.mem.set('study', on); chips(); toast(on ? 'מצב לימוד: שחר ישאל שאלות מכוונות במקום לתת מיד תשובה' : 'מצב לימוד כבוי', 'info'); }
        if (k === 'settings') A.openPanel();
        if (k === 'cancel') C.cancelWait();
        // 'voice' is handled by voice.js
      });
      document.addEventListener('shachar:wait', (e) => { const x = $('[data-c="cancel"]', bar); if (x) x.hidden = !e.detail; });
      document.addEventListener('shachar:srs', () => chips());
    }
    const due = window.ShacharViz ? window.ShacharViz.srs.due().length : 0, study = A.mem.get('study', false);
    const act = L.active && byId(L.active), shown = act || COURSES.find((c) => started(c.id));
    // a phone shows every chip at once, with short words (2026-11-29: "שיחה עם שחר … מצב ל" ran off the screen);
    // .full is the wide screen's wording, .sh the phone's
    bar.innerHTML =
      '<button type="button" data-c="voice" class="lx-voice" aria-label="שיחה קולית עם שחר">' + icon('phone') + '<span>שיחה<em class="full"> עם שחר</em></span></button>' +
      '<button type="button" data-c="learning"' + (shown ? ' class="hot"' : '') + ' aria-label="הלמידה שלי' + (shown ? ', ' + pct(shown.id) + '%' : '') + '">' + icon('cap') + '<span><em class="full">הלמידה שלי</em><em class="sh">למידה</em>' + (shown ? '<em class="cn"> · ' + esc(shown.short) + '</em><em class="pc"> ' + pct(shown.id) + '%</em>' : '') + '</span></button>' +
      (due ? '<button type="button" data-c="review" class="due" aria-label="חזרה על ' + due + ' כרטיסיות">' + icon('brain') + '<span><em class="full">חזרה · </em>' + due + '</span></button>' : '') +
      '<button type="button" data-c="study" aria-pressed="' + study + '"' + (study ? ' class="on"' : '') + '>' + icon('target') + '<span>מצב לימוד</span></button>' +
      '<button type="button" data-c="settings" aria-label="הגדרות">' + icon('gear') + '<span class="full">הגדרות</span></button>' +
      '<button type="button" data-c="cancel" class="cancel"' + (C.waiting ? '' : ' hidden') + '>' + icon('x') + '<span>ביטול</span></button>';
    document.dispatchEvent(new CustomEvent('shachar:chips'));
  }

  /* ---------- the empty chat: a new, clean chat that remembers what was learned ---------- */
  function hello(h) {
    const p = $('h1 + p', h) || $('p:last-of-type', h);
    const act = L.active && byId(L.active);
    if (act && started(act.id)) {
      const cur = cs(act.id).cur;
      p.textContent = 'אני זוכר איפה עצרנו: ' + act.title + ', ' + pct(act.id) + '%' + (cur ? ', בנושא "' + act.units[cur - 1].t + '"' : '') + '. להמשיך משם, או לשאול כל דבר אחר?';
      const say = $('[data-say]', h); if (say) say.textContent = 'להמשיך מאיפה שעצרנו?';
    }
    const rec = act ? act.id : (COURSES.find((c) => !started(c.id)) || COURSES[0]).id;
    const box = document.createElement('div');
    box.className = 'hello-courses';
    box.innerHTML = COURSES.map((c) => {
      const line = !started(c.id) ? 'לומדים מה שבא לך, עם אנימציות' : pct(c.id) + '% · ' + mastered(c.id) + ' מתוך 5 נושאים';
      return '<button type="button" class="hc' + (c.id === rec ? ' rec' : '') + '" data-course="' + c.id + '" data-tone="' + c.id + '">' +
        (c.id === rec ? '<span class="hc-badge">' + (act ? 'להמשיך' : 'מומלץ') + '</span>' : '') +
        '<span class="lx-ic">' + icon(c.icon) + '</span><b>' + esc(c.title) + '</b><small>' + esc(line) + '</small>' +
        '<span class="lx-bar"><i style="width:' + pct(c.id) + '%"></i></span></button>';
    }).join('');
    p.after(box);
    box.addEventListener('click', (e) => { const b = e.target.closest('[data-course]'); if (b) go(b.dataset.course); });
  }

  /* ---------- boot ---------- */
  save(); chips();
  const h = C.hello();
  const params = new URLSearchParams(location.search);
  if (params.has('learn')) {
    const want = params.get('learn');
    try { history.replaceState(null, '', location.pathname); } catch { /* ignore */ }
    // the model's status is still being checked: give it a moment, then start the course (or open the learning panel)
    setTimeout(() => (want && byId(want) ? go(want) : openLearning()), 1600);
  }
  if (h) hello(h);
  hydrateIcons();
  S.learn = { openCourses: openLearning, openLearning, go, learnTopic, review, resume: () => (L.active ? go(L.active) : openLearning()) };
})();
