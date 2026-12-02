/* הקורסים שלי — the learner's own page: topics, streak, XP, achievements and memory.
   Reads the same per-user state the chat writes (learn.js), so it is always in sync.
   A topic counts as mastered after 3 right answers at 70% or more; "in progress" once it was taught or practised. */
(function () {
  'use strict';
  const S = window.Shachar;
  const { $, esc, icon, hydrateIcons } = S;
  const A = S.account, D = S.learnData;
  if (!A || !D) return;
  const L = D.get(), COURSES = D.COURSES;
  const stats = L.stats || { answers: 0, correct: 0, videos: 0, reviews: 0 };
  const started = COURSES.filter((c) => D.started(c.id));
  const mastered = (c) => c.units.filter((U, i) => D.stateOf(c.id, i + 1) === 'mastered').length;
  const name = A.nameHe ? A.nameHe() : A.firstName();
  const day = (d) => d.toLocaleDateString('en-CA');

  /* hello + numbers */
  const masteredAll = COURSES.reduce((n, c) => n + mastered(c), 0);
  const acc = stats.answers ? Math.round(stats.correct / stats.answers * 100) : null;
  const active = L.active ? D.byId(L.active) : null;
  $('[data-who]').innerHTML = A.avatarHTML(64) + '<div><h1>' + esc(name ? 'היי ' + name + ',' : 'ההתקדמות שלי') + '</h1><p>' +
    // 2026-11-29 audit: "עוד לא צברת XP: כל תשובה נכונה… מוסיפה, ורצף של 2 ימים" read crooked: the streak now has its own sentence
    (started.length ? ((L.xp || 0) ? 'יש לך ' + L.xp + ' XP.' : 'עוד אין נקודות XP. כל תשובה נכונה בשאלת בדיקה מוסיפה נקודות.') + ((L.days.streak || 0) > 1 ? ' ' + L.days.streak + ' ימים ברצף, כל הכבוד!' : '') + ' ' + (active ? 'ממשיכים ב' + esc(active.title) + '?' : 'מה לומדים היום?')
      : 'עוד לא התחלת ללמוד. בוחרים קורס, אומרים לשחר מה בא לך ללמוד, והוא מסביר עם אנימציות ושאלות.') + '</p>' +
    '<a class="pg-cta" href="chat.html?learn=' + (active ? active.id : '') + '">' + icon('play') + (active ? 'להמשיך בצ׳אט' : 'להתחיל ללמוד') + '</a></div>';
  const kpi = (ic, v, t) => '<div class="pg-kpi"><span class="pg-kpi-ic">' + icon(ic) + '</span><b>' + v + '</b><small>' + t + '</small></div>';
  $('[data-kpis]').innerHTML = kpi('star', L.xp || 0, 'נקודות XP') + kpi('flame', L.days.streak || 0, (L.days.streak || 0) === 1 ? 'יום ברצף' : 'ימים ברצף') +
    kpi('check', masteredAll, 'נושאים בשליטה') + kpi('target', acc == null ? '—' : acc + '%', 'דיוק בתשובות');

  /* the last 7 days */
  const DAYS = ['א׳', 'ב׳', 'ג׳', 'ד׳', 'ה׳', 'ו׳', 'ש׳'];
  const week = [];
  for (let i = 6; i >= 0; i--) { const d = new Date(Date.now() - i * 864e5); week.push({ d, xp: (L.log || {})[day(d)] || 0 }); }
  const max = Math.max(20, ...week.map((w) => w.xp));
  $('[data-week]').innerHTML = week.map((w, i) => '<div class="pg-day' + (i === 6 ? ' today' : '') + (w.xp ? ' on' : '') + '"><span class="pg-bar"><i style="height:' + Math.round(w.xp / max * 100) + '%"></i></span><b>' + (w.xp || '') + '</b><small>' + DAYS[w.d.getDay()] + '</small></div>').join('');
  const weekXP = week.reduce((n, w) => n + w.xp, 0);
  $('[data-week-sub]').textContent = weekXP ? weekXP + ' XP השבוע' : 'עוד אין נקודות השבוע: כל תשובה נכונה מוסיפה';

  /* courses */
  function topicList(c) {
    const cur = (L.courses[c.id] || {}).cur;
    return '<ol class="pg-units">' + c.units.map((U, i) => {
      const u = i + 1, st = D.stateOf(c.id, u), t = ((L.courses[c.id] || {}).topics || {})[u];
      const cls = st === 'mastered' ? 'done' : st === 'learning' ? 'now' : '';
      const note = st === 'mastered' ? 'שולט' : st === 'learning' ? (t && t.total ? t.right + ' מתוך ' + t.total + ' נכונות' : 'בתהליך') : u === cur ? 'כאן עצרת' : '';
      return '<li class="' + cls + '"><i>' + (st === 'mastered' ? icon('check') : u) + '</i><span>' + esc(U.t) + '</span>' + (note ? '<em>' + note + '</em>' : '') + '</li>';
    }).join('') + '</ol>';
  }
  $('[data-courses]').innerHTML = COURSES.map((c) => {
    const p = D.pct(c.id), m = mastered(c), on = D.started(c.id);
    const right = c.units.reduce((n, U, i) => n + ((((L.courses[c.id] || {}).topics || {})[i + 1] || {}).right || 0), 0);
    return '<article class="pg-course' + (L.active === c.id ? ' cur' : '') + (m === 5 ? ' fin' : '') + '">' +
      '<div class="pg-c-top"><span class="lx-ic">' + icon(c.icon) + '</span><div class="pg-c-t"><h3>' + esc(c.title) + '</h3><p>' + esc(c.blurb) + '</p></div>' +
      '<div class="pg-ring" style="--p:' + p + '" role="img" aria-label="' + p + '% מהקורס"><b>' + p + '%</b></div></div>' +
      '<div class="pg-tags">' + (on ? '<span>' + icon('check') + m + ' מתוך 5 נושאים בשליטה</span><span>' + icon('target') + right + ' תשובות נכונות</span>' : '<span>' + icon('clock') + 'עוד לא התחלת</span>') +
      (m === 5 ? '<span class="gold">' + icon('trophy') + 'הושלם</span>' : '') + '</div>' +
      topicList(c) +
      '<a class="pg-go" href="chat.html?learn=' + c.id + '">' + icon('play') + (on ? 'להמשיך ללמוד' : 'להתחיל ללמוד') + '</a></article>';
  }).join('');

  /* achievements */
  const BADGES = [
    { i: 'target', t: 'צעד ראשון', d: 'ללמוד נושא ראשון', ok: started.length > 0 },
    { i: 'check', t: 'נושא בשליטה', d: '3 תשובות נכונות בנושא אחד', ok: masteredAll >= 1 },
    { i: 'flame', t: 'שלושה ימים ברצף', d: 'ללמוד 3 ימים רצוף', ok: (L.days.streak || 0) >= 3 },
    { i: 'star', t: '100 XP', d: 'לצבור 100 נקודות', ok: (L.xp || 0) >= 100 },
    { i: 'sparkle', t: 'מתאמנים', d: 'לענות על 5 שאלות תרגול', ok: (stats.answers || 0) >= 5 },
    { i: 'brain', t: 'זיכרון חזק', d: 'לסיים חזרה מרווחת', ok: (stats.reviews || 0) >= 1 },
    { i: 'bolt', t: 'חדות', d: '10 תשובות נכונות', ok: (stats.correct || 0) >= 10 },
    { i: 'trophy', t: 'סיום קורס', d: 'כל 5 הנושאים בשליטה', ok: COURSES.some((c) => mastered(c) === 5) },
  ];
  $('[data-badges]').innerHTML = BADGES.map((b) => '<div class="pg-badge' + (b.ok ? ' ok' : '') + '"><span>' + icon(b.ok ? b.i : 'lock') + '</span><b>' + b.t + '</b><small>' + b.d + '</small></div>').join('');
  $('[data-badge-sub]').textContent = BADGES.filter((b) => b.ok).length + ' מתוך ' + BADGES.length;

  /* memory */
  function paintMem() {
    const notes = A.mem.notes();
    const addr = { f: 'בלשון נקבה', m: 'בלשון זכר', n: 'בלי מגדר' }[A.mem.get('addr', '')] || 'עוד לא נבחר';
    $('[data-mem]').innerHTML = '<div class="pg-mem-row"><span>' + icon('smile') + 'פנייה: <b>' + addr + '</b></span></div>' +
      (notes.length ? '<ul class="pg-notes">' + notes.map((n) => '<li>' + icon('brain') + '<span>' + esc(n.t) + '</span></li>').join('') + '</ul>'
        : '<p class="pg-empty">עוד אין כאן כלום. בצ׳אט אפשר לכתוב "תזכור ש…", ושחר ישמור את זה כאן.</p>');
    hydrateIcons($('[data-mem]'));
  }
  paintMem();
  $('[data-open-mem]').addEventListener('click', () => { A.openPanel(); const d = $('#me-dlg'); if (d) d.addEventListener('close', paintMem, { once: true }); });
  hydrateIcons();
})();
