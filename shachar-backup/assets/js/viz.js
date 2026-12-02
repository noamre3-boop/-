/* שחר · visual answers.
   The model can put a visual inside its answer: a ```viz block with a small JSON spec (drawn here by ready-made,
   animated components), or a ```html block with its own drawing (run in a locked sandbox, assets/viz/sandbox.html).
   Why (learning research): words + a picture beat words alone (dual coding), learning by doing beats watching
   (Brilliant, PhET), a worked example shown step by step lowers the load (Photomath), and recalling beats re-reading,
   best when spaced out over days (retrieval practice + spaced repetition: quiz, cards and the review deck).
   Components: chart (bar/hbar/line), kpi, steps, timeline, compare, concept, math, progress, quiz, cards, sim, html. */
(function () {
  'use strict';
  const S = window.Shachar || {};
  const esc = S.esc || ((s) => String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])));
  const rich = S.rich || esc;
  const icon = S.icon || (() => '');
  const reduced = () => (S.reduced && S.reduced()) || (window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches);
  const COL = ['#2a78d6', '#eb6834', '#1baf7a'];
  const NS = 'http://www.w3.org/2000/svg';
  const num = (v) => { const n = typeof v === 'number' ? v : parseFloat(String(v == null ? '' : v).replace(/[,%₪\s]/g, '')); return Number.isFinite(n) ? n : null; };
  const round = (v, d) => { const p = Math.pow(10, d == null ? 1 : d); return Math.round(v * p) / p; };
  const nf = (v, d) => (v == null || !Number.isFinite(v) ? '—' : round(v, d).toLocaleString('he-IL'));
  const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
  // text inside a visual: Hebrew with English/math runs kept left-to-right, and **bold**
  // (a bit with no Hebrew at all, like "-2" or "z = 0.7", is set left-to-right as a whole)
  const HEB = /[֐-׿]/;
  /* a question written as tags ("<quiz topic=…><question>…<option>…</option><answer>…</answer></quiz>") showed as raw
     code in a call's transcript (2026-11-29): the tags go, the options become a list, the answer is not given away */
  const untag = (s) => String(s == null ? '' : s)
    .replace(/<(answer|explain|explanation|work|solution)\b[^<>]{0,80}>[\s\S]*?(<\/\1\s*>|$)/gi, '')
    .replace(/<option\b[^<>]{0,80}>/gi, '\n- ').replace(/<question\b[^<>]{0,80}>/gi, '\n')
    .replace(/<\/?(?:quiz|question|questions|option|options|answers?|topic|choices?|item|items|viz|json|explain|explanation)\b[^<>]{0,80}>/gi, ' ')
    .replace(/\btopic\s*=\s*["'][\w-]{1,20}["']/gi, '').replace(/[ \t]{2,}/g, ' ');
  // math written the LaTeX way ("$60 / 3 = 20$", "\times") → plain math; the dollar signs showed on the page
  // (also "x^2" and "sqrt(4)", written the calculator way, 2026-11-28 audit)
  const unTex = (s) => untag(s)
    .replace(/(\w|\))\^2(?![\d.])/g, '$1²').replace(/(\w|\))\^3(?![\d.])/g, '$1³').replace(/\bsqrt\s*\(\s*([^()]{1,30})\s*\)/g, '√$1')
    .replace(/\s?\[\d{1,2}\](?!\()/g, '') // a source mark like "[1]": the sources are listed under the answer
    .replace(/מילואמניק/g, 'מילואימניק').replace(/(^|[^֐-׿])שמפ(?![֐-׿])/g, '$1שמ״פ') // spellings the AI got wrong (audit)
    .replace(/\$\$?([^$\n]{0,160}?[\d=+\-*/^×÷][^$\n]{0,160}?)\$\$?/g, '$1')
    .replace(/\\(?:times)\b/g, '×').replace(/\\cdot\b/g, '·').replace(/\\div\b/g, '÷').replace(/\\pm\b/g, '±').replace(/\\approx\b/g, '≈').replace(/\\(?:le|leq)\b/g, '≤').replace(/\\(?:ge|geq)\b/g, '≥')
    .replace(/\\frac\{([^{}]+)\}\{([^{}]+)\}/g, '($1) / ($2)').replace(/\\sqrt\{([^{}]+)\}/g, '√($1)').replace(/\\(?:left|right)\b/g, '').replace(/\\%/g, '%').replace(/\\([{}])/g, '$1');
  // English kept left-to-right inside Hebrew, as an element (2026-11-29: the invisible direction marks around "however"
  // broke a caption into three lines on a phone)
  const isoTags = (h) => h.replace(/⁦([^⁦⁩]*)⁩/g, '<bdi dir="ltr">$1</bdi>').replace(/[⁦⁩]/g, '');
  const txt = (s) => {
    s = unTex(s);
    if (!HEB.test(s) && /[\dA-Za-z]/.test(s)) return '<bdi dir="ltr">' + esc(s.replace(/[⁦⁩]/g, '')) + '</bdi>';
    return isoTags(rich(s)).replace(/^[ \t]*#{1,4}[ \t]+(.+)$/gm, '<b>$1</b>') // "### heading" → a bold line
      .replace(/\*\*([^*\n]+)\*\*/g, '<b>$1</b>') // **bold**
      .replace(/^[ \t]*[-•*][ \t]+/gm, '• ') // "- " / "* " list items → bullets
      .replace(/\*([^*\n]*[֐-׿][^*\n]*)\*/g, '<b>$1</b>'); // *emphasis*
  };
  // "z = 0.7: a bit above the average" → the math on its own, left-to-right, then the words
  const mixed = (s) => { const m = String(s || '').match(/^([^֐-׿:]+?)\s*[:：]\s*(.+)$/); return m && /[\d=]/.test(m[1]) ? '<bdi dir="ltr">' + esc(m[1]) + '</bdi>: ' + txt(m[2]) : txt(s); };
  const svgEl = (tag, attrs, parent) => { const e = document.createElementNS(NS, tag); for (const k in attrs) e.setAttribute(k, attrs[k]); if (parent) parent.appendChild(e); return e; };
  const LET = ['א', 'ב', 'ג', 'ד', 'ה', 'ו'];

  /* ---------------- reading the model's answer ---------------- */
  function parseJSON(s) {
    s = String(s || '').trim().replace(/[“”„]/g, '"').replace(/[‘’]/g, "'");
    // Hebrew abbreviations written with a plain quote (נ"ז, ש"ח, תשפ"ו) break JSON strings: make them gershayim
    const heb = s.replace(/([א-ת])"([א-ת])/g, '$1״$2');
    const noTrail = (x) => x.replace(/,\s*([}\]])/g, '$1');
    const tries = [s, noTrail(s), heb, noTrail(heb), balance(noTrail(heb))];
    const a = s.indexOf('{'), b = s.lastIndexOf('}');
    if (a >= 0 && b > a) tries.push(s.slice(a, b + 1).replace(/,\s*([}\]])/g, '$1'));
    for (const t of tries) { try { const o = JSON.parse(t); if (o && typeof o === 'object') return Array.isArray(o) ? o[0] : o; } catch (e) { /* next */ } }
    console.warn('viz: a visual block that is not valid JSON was skipped:', s.slice(0, 160));
    return null;
  }
  /** models slip on brackets in long JSON: a closer that does not match is dropped, missing closers are added at the end */
  function balance(s) {
    let out = '', inStr = false, bs = false;
    const stack = [];
    for (const ch of s) {
      if (inStr) { out += ch; if (bs) bs = false; else if (ch === '\\') bs = true; else if (ch === '"') inStr = false; continue; }
      if (ch === '"') { inStr = true; out += ch; continue; }
      if (ch === '{' || ch === '[') { stack.push(ch === '{' ? '}' : ']'); out += ch; continue; }
      if (ch === '}' || ch === ']') { if (stack.length && stack[stack.length - 1] === ch) { stack.pop(); out += ch; } continue; }
      out += ch;
    }
    while (stack.length) out += stack.pop();
    return out;
  }
  // the model's own planning slipping into the answer (English notes to itself, like "silently: The user is asking…"
  // or "Let's create the SVG…"), and pieces of a drawing's code that lost their fence
  // English that belongs to the answer stays: an example sentence in the English course ("The student has finished…"),
  // a phrase to translate ("I should explain this better"). So in the middle of an answer only an unmistakable note
  // goes (it talks about the user, its persona, or the visual it is about to make); before the Hebrew starts, a bit more.
  const META_MID = /(\b(the )?(user|student) (is |was |has )?(asking|asks|asked|wants|wanted|requests|requested|requesting|seems to|might be)\b|\bmy persona\b|\bin line with my\b|\blet'?s (create|draw|build|make|write|use) (the |a |an |some |simple )?(svg|animation|visual|drawing|html|quiz|viz|json)\b|\bI('ll| will| should| need to| must)( now| also| then)? (create|draw|add|write|output|generate|use|include|make|provide|put) (a |an |the |some )?(svg|animation|anim|visual|drawing|viz|quiz|json|html|chart|diagram)\b|\b(the )?(viz|json|svg|anim|quiz) (block|spec|code)\b|\bdata for (the )?animation\b|^\s*\W*\s*(silent(ly)?\s+)?(silently|thoughts?|thinking|plan|reasoning|note to self|draft)\W*\s*:|\b(this|it) is (a|an|another|yet another) (\w+ ){0,3}(question|request)\b)/im;
  const META_LEAD = /(\bthe user\b|\bI (should|need to|will|must) (also |now )?(explain|keep|reiterate|answer|respond|mention|start|provide|give|ask|address|acknowledge|be)\b|\bbased on these values\b)/i;
  function unleak(s) {
    s = String(s || '')
      .replace(/<script\b[\s\S]*?(<\/script>|$)/gi, '')
      .replace(/\bsteps\(\s*\[[\s\S]*?(\]\s*\)\s*;?|$)/g, '')
      .replace(/^.*\{\s*show\s*:.*$/gm, '') // {show:…, say:…} lines of a drawing's script
      .replace(/^\s*say\s*:\s*["'].*["']\s*[,}]?\s*$/gm, '');
    let heb = false; // has the Hebrew answer started?
    return s.split(/\n{2,}/).map((p) => {
      const h = p.search(HEB), lead = h < 0 ? p : p.slice(0, h);
      const note = !/^\s*["“„'«]/.test(lead) && (META_MID.test(lead) || (!heb && META_LEAD.test(lead)));
      if (h >= 0) heb = true;
      if (!note) return p;
      // a paragraph of notes to itself (2026-11-30: also one that only quotes a Hebrew rule inside its English)
      if (h < 0 || (p.match(/[A-Za-z]/g) || []).length > (p.match(/[֐-׿]/g) || []).length) return '';
      return /[A-Za-z]{3}/.test(lead) ? p.slice(h) : p; // notes glued to the start of the Hebrew answer
    }).join('\n\n');
  }
  const isDrawing = (lang, body) => lang === 'html' || lang === 'svg' || (/^(viz|json|js|javascript|xml|xhtml)?$/.test(lang) && /^\s*<(svg|div|canvas|style|section|figure)\b/i.test(body));
  /** text → [{k:'text',v} | {k:'viz',spec} | {k:'html',v} | {k:'code',lang,v} | {k:'pending'}] */
  function split(text, final) {
    text = String(text || '');
    const segs = [], re = /```([a-zA-Z]*)[^\n`]*\n?([\s\S]*?)(```|$)/g;
    let last = 0, m;
    while ((m = re.exec(text))) {
      if (m.index > last) segs.push({ k: 'text', v: text.slice(last, m.index) });
      const lang = (m[1] || '').toLowerCase(), body = m[2];
      if (m[3] !== '```' && final) { // the answer ended inside a block (cut off): draw what is there instead of "drawing…" forever
        if (isDrawing(lang, body) && body.length > 60) segs.push({ k: 'html', v: body });
        else if (lang === 'viz' || lang === 'json' || TYPES[lang]) { const o = parseJSON(body); if (o && !o.type && TYPES[lang]) o.type = lang; if (o && o.type) segs.push({ k: 'viz', spec: o }); }
        last = text.length; break;
      }
      if (m[3] !== '```') { if (lang !== 'next' && lang !== 'nex' && lang !== 'ne' && lang !== 'n') segs.push({ k: 'pending', lang }); last = text.length; break; }
      if (lang === 'next') { const o = parseNext(body); if (o.length) segs.push({ k: 'next', v: o }); last = m.index + m[0].length; continue; }
      if (isDrawing(lang, body)) segs.push({ k: 'html', v: body }); // an SVG put in a ```viz block (or any other) is still a drawing, never code on screen
      else if (lang === 'viz' || lang === 'json' || TYPES[lang]) {
        const o = parseJSON(body);
        if (o && !o.type && TYPES[lang]) o.type = lang;
        segs.push(o && o.type ? { k: 'viz', spec: o } : lang === 'json' ? { k: 'code', lang, v: body } : { k: 'bad' });
      } else segs.push({ k: 'code', lang, v: body });
      last = m.index + m[0].length;
    }
    if (last < text.length) segs.push({ k: 'text', v: text.slice(last) });
    // a model sometimes writes a drawing without its ``` fence: a real one (SVG, canvas, a script) is drawn,
    // anything else that looks like markup is dropped, so raw tags never show up in a bubble
    const out = [];
    segs.forEach((s) => {
      if (s.k !== 'text') return out.push(s);
      const m = s.v.match(/<(svg|div|section|figure)\b[\s\S]*<\/\1>(\s*<script[\s\S]*?<\/script>)?/i);
      if (m && /<(svg|canvas)\b|<script\b/i.test(m[0])) {
        out.push({ k: 'text', v: unleak(s.v.slice(0, m.index)) }, { k: 'html', v: m[0] }, { k: 'text', v: unleak(s.v.slice(m.index + m[0].length)) });
      } else out.push({ k: 'text', v: unleak((m ? s.v.replace(m[0], '') : s.v).replace(/<\/?(?:div|span|p|br|section|figure|svg|script|style)\b[^>]*>/gi, '')) });
    });
    return out.filter((s) => s.k !== 'text' || s.v.trim());
  }
  const has = (text) => /```/.test(String(text || ''));
  function parseNext(body) {
    try { const a = JSON.parse(String(body).trim().replace(/[“”„]/g, '"')); if (Array.isArray(a)) return a.map((x) => String(x).trim()).filter((x) => x && x.length <= 60).slice(0, 3); } catch (e) { /* lines */ }
    return String(body).split('\n').map((x) => x.replace(/^[\s\-•*\d.)"]+|["\s]+$/g, '').trim()).filter((x) => x && x.length <= 60).slice(0, 3);
  }
  const nexts = (text) => (split(text).find((x) => x.k === 'next') || { v: [] }).v;
  const plain = (text) => split(text).filter((s) => s.k === 'text').map((s) => unTex(s.v).trim()).join('\n\n');
  /** the answer as earlier turns are sent back to the model: the viz JSON stays (it shows the format), drawings shrink to a note */
  const forModel = (text) => String(text || '').replace(/```(?:html|svg)[\s\S]*?(```|$)/gi, '(כאן הוצג ציור)').replace(/```next[\s\S]*?(```|$)/gi, '').trim().slice(0, 3500);

  /* ---------------- the shared frame ---------------- */
  function shell(cls, title, sub, kicker) {
    const f = document.createElement('figure');
    f.className = 'vz ' + cls;
    f.innerHTML = (kicker ? '<div class="vz-kick">' + icon(kicker.i) + '<span>' + esc(kicker.t) + '</span></div>' : '') +
      (title ? '<figcaption class="vz-t">' + txt(title) + (sub ? '<small>' + txt(sub) + '</small>' : '') + '</figcaption>' : '');
    return f;
  }
  const TYPES = {
    bar: 'bar', column: 'bar', columns: 'bar', grouped: 'bar', hbar: 'hbar', barh: 'hbar', ranking: 'hbar', rank: 'hbar', pie: 'hbar', donut: 'hbar',
    line: 'line', trend: 'line', area: 'line', kpi: 'kpi', stats: 'kpi', numbers: 'kpi', number: 'kpi',
    steps: 'steps', process: 'steps', flow: 'steps', procedure: 'steps', timeline: 'timeline', schedule: 'timeline', calendar: 'timeline', dates: 'timeline',
    compare: 'compare', comparison: 'compare', table: 'compare', concept: 'concept', mindmap: 'concept', map: 'concept', tree: 'concept',
    math: 'math', formula: 'math', solution: 'math', worked: 'math', progress: 'progress', rings: 'progress', goal: 'progress',
    video: 'video', movie: 'video', clip: 'video', explainer: 'video', story: 'video',
    quiz: 'quiz', question: 'quiz', mcq: 'quiz', cards: 'cards', flashcards: 'cards', flashcard: 'cards', sim: 'sim', simulation: 'sim', interactive: 'sim',
    anim: 'anim', animation: 'anim', animated: 'anim', scene: 'anim', puzzle: 'anim',
    image: 'image', illus: 'image', illustration: 'image', picture: 'image', art: 'image', img: 'image',
    choices: 'choices', choice: 'choices', clarify: 'choices', ask: 'choices', form: 'choices', options: 'choices', poll: 'choices',
  };

  /* ---------------- charts (charts.js draws them) ---------------- */
  function chart(host, s, T, anim) {
    if (!window.ShacharCharts) return false;
    let cats = (s.categories || s.labels || s.x || []).map(String).slice(0, 24);
    let series = Array.isArray(s.series) ? s.series : [{ name: s.name || '', values: s.values || s.data || s.y || [] }];
    series = series.slice(0, 3).map((x) => ({ name: String(x.name || x.label || ''), values: (x.values || x.data || []).map(num).slice(0, cats.length) }));
    if (!cats.length && Array.isArray(s.data) && s.data.length && typeof s.data[0] === 'object') { // [{label, value}]
      cats = s.data.map((d) => String(d.label || d.name || d.x || '')).slice(0, 24);
      series = [{ name: s.name || '', values: s.data.map((d) => num(d.value != null ? d.value : d.y)).slice(0, 24) }];
    }
    if (!cats.length || !series.length || series[0].values.every((v) => v == null)) return false;
    let type = T;
    if (type === 'hbar' && series.length > 1) type = 'bar';
    const spec = { type, title: s.title || '', sub: s.sub || s.subtitle || '', unit: s.unit || '', categories: cats, series, xLabel: s.xLabel || s.x_label || '' };
    if (type === 'hbar' && s.sort !== false) { // ranked lists read best from the largest
      const order = cats.map((c, i) => i).sort((a, b) => (series[0].values[b] || 0) - (series[0].values[a] || 0));
      spec.categories = order.map((i) => cats[i]); spec.series = [{ name: series[0].name, values: order.map((i) => series[0].values[i]) }];
    }
    const box = document.createElement('div');
    box.className = 'vz vz-chart';
    host.appendChild(box);
    window.ShacharCharts.render(box, spec, { animate: anim });
    if (s.note) box.insertAdjacentHTML('beforeend', '<p class="vz-note">' + txt(s.note) + '</p>');
    return box;
  }
  function kpi(host, s, anim) {
    const items = (s.items || s.values || []).slice(0, 4).map((k) => ({ label: String(k.label || k.name || ''), value: num(k.value), unit: k.unit || '', sub: k.sub || k.note || '' })).filter((k) => k.value != null);
    if (!items.length || !window.ShacharCharts) return false;
    const f = shell('vz-kpi', s.title, s.sub);
    host.appendChild(f);
    window.ShacharCharts.render(f, { type: 'kpi', items }, { animate: anim });
    return f;
  }

  /* ---------------- steps: a process, drawn one step after the other ---------------- */
  function steps(host, s) {
    const list = (s.steps || s.items || []).slice(0, 8).map((x) => (typeof x === 'string' ? { t: x } : { t: x.t || x.title || x.step || '', d: x.d || x.detail || x.text || '' }));
    if (!list.length) return false;
    const f = shell('vz-steps', s.title, s.sub);
    f.insertAdjacentHTML('beforeend', '<ol>' + list.map((x, i) => '<li style="--i:' + i + '"><span class="vz-n">' + (i + 1) + '</span><div><b>' + txt(x.t) + '</b>' + (x.d ? '<p>' + txt(x.d) + '</p>' : '') + '</div></li>').join('') + '</ol>');
    host.appendChild(f);
    return f;
  }

  /* ---------------- timeline: dates, with "next up" and a countdown ---------------- */
  function parseDate(d) {
    const m = String(d || '').match(/(\d{1,2})[./](\d{1,2})(?:[./](\d{2,4}))?/);
    if (!m) return null;
    const now = new Date(); let y = m[3] ? +m[3] : now.getFullYear(); if (y < 100) y += 2000;
    const dt = new Date(y, +m[2] - 1, +m[1]);
    return isNaN(dt) ? null : dt;
  }
  function timeline(host, s) {
    const items = (s.items || s.events || []).slice(0, 10).map((x) => ({ date: String(x.date || x.when || ''), t: x.t || x.title || x.what || '', d: x.d || x.detail || '', at: parseDate(x.date || x.when) }));
    if (!items.length) return false;
    const today = new Date(); today.setHours(0, 0, 0, 0);
    // "next" is the first real event from today on; a plain "today" marker the AI added is not one
    const isMark = (x) => /^(היום|עכשיו|אנחנו כאן)$/.test(String(x.t).trim());
    const next = items.find((x) => x.at && x.at >= today && !isMark(x)) || items.find((x) => x.at && x.at >= today);
    const f = shell('vz-tl', s.title, s.sub);
    f.insertAdjacentHTML('beforeend', '<ol>' + items.map((x, i) => {
      const st = x.at ? (x === next ? 'next' : x.at < today ? 'past' : '') : '';
      const days = x === next ? Math.round((x.at - today) / 864e5) : null;
      const pill = days == null ? '' : days === 0 ? 'היום' : days === 1 ? 'מחר' : 'בעוד ' + days + ' ימים';
      return '<li class="' + st + '" style="--i:' + i + '"><time>' + esc(x.date) + '</time><span class="vz-dot"></span><div><b>' + txt(x.t) + '</b>' +
        (pill && String(x.t).indexOf(pill) < 0 ? '<em class="vz-pill">' + pill + '</em>' : '') + (x.d ? '<p>' + txt(x.d) + '</p>' : '') + '</div></li>';
    }).join('') + '</ol>');
    host.appendChild(f);
    return f;
  }

  /* ---------------- compare: side by side ---------------- */
  function compare(host, s) {
    const cols = (s.cols || s.columns || s.headers || []).map(String).slice(0, 3);
    const rows = (s.rows || []).slice(0, 10).map((r) => (Array.isArray(r) ? { k: r[0], v: r.slice(1) } : { k: r.k || r.key || r.label || '', v: r.v || r.values || [] }));
    if (!cols.length || !rows.length) return false;
    const f = shell('vz-cmp', s.title, s.sub);
    f.insertAdjacentHTML('beforeend', '<div class="vz-cmp-grid" style="--n:' + cols.length + '"><span class="h k"></span>' + cols.map((c, j) => '<span class="h" style="--c:' + COL[j] + '">' + txt(c) + '</span>').join('') +
      rows.map((r, i) => '<span class="k" style="--i:' + i + '">' + txt(r.k) + '</span>' + cols.map((c, j) => '<span style="--i:' + i + '">' + txt(r.v[j] == null ? '' : r.v[j]) + '</span>').join('')).join('') + '</div>');
    host.appendChild(f);
    return f;
  }

  /* ---------------- concept map: a center and its branches; a tap opens the detail ---------------- */
  function concept(host, s, anim) {
    const center = s.center || s.title || s.topic || '';
    const br = (s.branches || s.items || s.nodes || []).slice(0, 7).map((b) => (typeof b === 'string' ? { t: b } : { t: b.t || b.title || b.name || '', d: b.d || b.detail || b.text || '' }));
    if (!center || !br.length) return false;
    const f = shell('vz-map', s.title && s.center ? s.title : '', s.sub);
    f.insertAdjacentHTML('beforeend', '<div class="vz-map-in"><svg class="vz-wires" aria-hidden="true"></svg><div class="vz-hub">' + txt(center) + '</div><div class="vz-leaves">' +
      br.map((b, i) => '<button type="button" class="vz-leaf" style="--i:' + i + ';--c:' + COL[i % 3] + '" data-i="' + i + '"' + (b.d ? '' : ' disabled') + '>' + txt(b.t) + '</button>').join('') +
      '</div></div><p class="vz-detail" hidden></p>' + (br.some((b) => b.d) ? '<p class="vz-hint">' + icon('hand') + 'אפשר ללחוץ על ענף כדי לפתוח אותו</p>' : ''));
    host.appendChild(f);
    const svg = f.querySelector('.vz-wires'), hub = f.querySelector('.vz-hub'), leaves = [...f.querySelectorAll('.vz-leaf')], det = f.querySelector('.vz-detail');
    function wire() {
      const box = f.querySelector('.vz-map-in').getBoundingClientRect(), h = hub.getBoundingClientRect();
      if (!box.width) return;
      svg.setAttribute('viewBox', '0 0 ' + box.width + ' ' + box.height);
      svg.innerHTML = '';
      const x0 = h.left + h.width / 2 - box.left, y0 = h.bottom - box.top;
      leaves.forEach((l, i) => {
        const r = l.getBoundingClientRect(), x1 = r.left + r.width / 2 - box.left, y1 = r.top - box.top;
        const p = svgEl('path', { d: 'M' + x0 + ',' + y0 + ' C' + x0 + ',' + (y0 + y1) / 2 + ' ' + x1 + ',' + (y0 + y1) / 2 + ' ' + x1 + ',' + y1, stroke: COL[i % 3], class: 'vz-wire' }, svg);
        if (anim && !f.dataset.wired) { const L = p.getTotalLength(); p.style.strokeDasharray = L; p.style.strokeDashoffset = L; p.style.animationDelay = (120 + i * 90) + 'ms'; p.classList.add('draw'); }
      });
      f.dataset.wired = '1';
    }
    requestAnimationFrame(() => requestAnimationFrame(wire));
    if (window.ResizeObserver) new ResizeObserver(() => { if (f.dataset.wired) wire(); }).observe(f);
    f.addEventListener('click', (e) => {
      const l = e.target.closest('.vz-leaf'); if (!l) return;
      const on = l.classList.toggle('on');
      leaves.forEach((x) => { if (x !== l) x.classList.remove('on'); });
      const b = br[+l.dataset.i];
      det.hidden = !on; det.innerHTML = on ? '<b>' + txt(b.t) + '</b> ' + txt(b.d) : '';
    });
    return f;
  }

  /* ---------------- a worked example, one step at a time (the student sets the pace) ---------------- */
  function math(host, s, anim) {
    const list = (s.steps || []).slice(0, 8).map((x) => (typeof x === 'string' ? { expr: x } : { expr: x.expr || x.math || x.formula || '', note: x.note || x.t || x.text || '' }));
    if (!list.length) return false;
    const f = shell('vz-math', s.title || 'פתרון צעד אחר צעד', s.sub);
    f.insertAdjacentHTML('beforeend', '<ol>' + list.map((x, i) => '<li style="--i:' + i + '"' + (anim && i > 0 ? ' hidden' : '') + '>' + (x.note ? '<span class="vz-note2">' + txt(x.note) + '</span>' : '') + (x.expr ? '<code dir="ltr">' + esc(x.expr) + '</code>' : '') + '</li>').join('') + '</ol>' +
      (s.result ? '<div class="vz-res"' + (anim && list.length > 1 ? ' hidden' : '') + '>' + icon('check') + '<span>' + mixed(s.result) + '</span></div>' : '') +
      (anim && list.length > 1 ? '<div class="vz-act"><button type="button" class="vz-btn" data-next>' + icon('play') + 'הצעד הבא</button><button type="button" class="vz-ghost" data-all>הכול</button><span class="vz-count">1 / ' + list.length + '</span></div>' : ''));
    host.appendChild(f);
    const lis = [...f.querySelectorAll('li')], res = f.querySelector('.vz-res'), act = f.querySelector('.vz-act');
    let shown = 1;
    function show(n) {
      shown = Math.min(lis.length, n);
      lis.forEach((li, i) => { if (i < shown && li.hidden) { li.hidden = false; li.classList.add('in'); } });
      if (act) act.querySelector('.vz-count').textContent = shown + ' / ' + lis.length;
      if (shown >= lis.length) { if (res) res.hidden = false; if (act) act.remove(); }
    }
    f.addEventListener('click', (e) => { if (e.target.closest('[data-next]')) show(shown + 1); if (e.target.closest('[data-all]')) show(lis.length); });
    return f;
  }

  /* ---------------- progress rings ---------------- */
  function progress(host, s, anim) {
    const items = (s.items || []).slice(0, 4).map((x) => ({ label: x.label || x.name || '', v: num(x.value), max: num(x.max) || 100, unit: x.unit || '' })).filter((x) => x.v != null);
    if (!items.length) return false;
    const f = shell('vz-prog', s.title, s.sub);
    const R = 34, C = 2 * Math.PI * R;
    f.insertAdjacentHTML('beforeend', '<div class="vz-rings">' + items.map((x, i) => {
      const p = clamp(x.v / x.max, 0, 1);
      return '<div class="vz-ring" style="--i:' + i + '"><svg viewBox="0 0 84 84" aria-hidden="true"><circle cx="42" cy="42" r="' + R + '" class="tr"/><circle cx="42" cy="42" r="' + R + '" class="fg" stroke="' + COL[i % 3] + '" stroke-dasharray="' + C.toFixed(1) + '" stroke-dashoffset="' + (anim ? C : C * (1 - p)).toFixed(1) + '" data-off="' + (C * (1 - p)).toFixed(1) + '"/></svg>' +
        '<b>' + Math.round(p * 100) + '%</b><span>' + txt(x.label) + '</span><small>' + nf(x.v, 1) + ' מתוך ' + nf(x.max, 1) + (x.unit ? ' ' + esc(x.unit) : '') + '</small></div>';
    }).join('') + '</div>');
    host.appendChild(f);
    if (anim) requestAnimationFrame(() => requestAnimationFrame(() => f.querySelectorAll('.fg').forEach((c) => { c.style.strokeDashoffset = c.dataset.off; })));
    return f;
  }

  /* ---------------- quiz: recall, with instant feedback ---------------- */
  function quiz(host, s, anim, opts) {
    const q = s.q || s.question || '', options = (s.options || s.o || s.choices || []).map(String).slice(0, 5);
    let ans = num(s.answer); if (ans == null && typeof s.answer === 'string') ans = options.indexOf(s.answer);
    if (!q || options.length < 2 || ans == null || ans < 0 || ans >= options.length) return false;
    const order = options.map((o, i) => i);
    for (let i = order.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [order[i], order[j]] = [order[j], order[i]]; }
    const f = shell('vz-quiz', '', '', { i: 'target', t: s.title || 'שאלת בדיקה' });
    f.insertAdjacentHTML('beforeend', '<p class="vz-q">' + txt(q) + '</p><div class="vz-opts">' + order.map((k, i) => '<button type="button" data-k="' + k + '" style="--i:' + i + '"><span class="vz-let">' + LET[i] + '</span><span>' + txt(options[k]) + '</span></button>').join('') + '</div><div class="vz-fb" hidden></div>');
    host.appendChild(f);
    f.addEventListener('click', (e) => {
      const b = e.target.closest('.vz-opts button'); if (!b || f.dataset.done) return;
      f.dataset.done = '1';
      const ok = +b.dataset.k === ans;
      f.querySelectorAll('.vz-opts button').forEach((x) => { x.disabled = true; if (+x.dataset.k === ans) x.classList.add('good'); else if (x === b) x.classList.add('bad'); else x.classList.add('dim'); });
      const fb = f.querySelector('.vz-fb');
      fb.hidden = false; fb.className = 'vz-fb ' + (ok ? 'good' : 'bad');
      fb.innerHTML = '<b>' + icon(ok ? 'check' : 'x') + (ok ? ['נכון!', 'בדיוק!', 'יפה מאוד!'][Math.floor(Math.random() * 3)] : 'לא בדיוק.') + (ok ? '<em>+5 XP</em>' : '') + '</b>' + (s.explain || s.e || s.work ? '<p>' + txt(s.explain || s.e || s.work) + '</p>' : '') +
        (opts.ask ? '<div class="vz-act"><button type="button" class="vz-ghost" data-more>' + icon('refresh') + 'עוד שאלה כזו</button>' + (ok ? '' : '<button type="button" class="vz-ghost" data-why>' + icon('sparkle') + 'הסבר מלא</button>') + '</div>' : '');
      if (ok) { burst(f); if (S.learnXP) S.learnXP(5); }
      document.dispatchEvent(new CustomEvent('shachar:quiz', { detail: { ok, topic: s.topic ? String(s.topic) : '' } })); // the course topic, when the model tagged it
    });
    // the buttons do not post a message on the student's behalf: Shachar just starts preparing it
    f.addEventListener('click', (e) => {
      const more = e.target.closest('[data-more]'), why = e.target.closest('[data-why]');
      if (!(more || why) || !opts.ask) return;
      (more || why).disabled = true;
      if (more) opts.ask('עוד שאלת תרגול אחת על אותו נושא, באותה רמה.', { hidden: true, label: 'שחר מכין עוד שאלה…' });
      else opts.ask('הסבר מלא: למה התשובה הנכונה היא הנכונה ולמה הבחירה שלי לא, צעד אחר צעד ועם דוגמה.', { hidden: true, label: 'שחר מכין הסבר מלא…' });
    });
    return f;
  }
  function burst(f) {
    if (reduced()) return;
    const box = document.createElement('div'); box.className = 'vz-burst'; box.setAttribute('aria-hidden', 'true');
    for (let i = 0; i < 18; i++) { const sp = document.createElement('i'); sp.style.cssText = '--a:' + (i * 20) + 'deg;--d:' + (40 + Math.random() * 50).toFixed(0) + 'px;background:' + ['#2a78d6', '#eb6834', '#1baf7a', '#f5c400'][i % 4]; box.appendChild(sp); }
    f.appendChild(box); setTimeout(() => box.remove(), 900);
  }

  /* ---------------- flashcards, and the spaced-review deck they feed ---------------- */
  const BOX_DAYS = [1, 3, 7, 16, 35];
  const mem = () => (S.account && S.account.mem) || { get: (k, d) => (S.store ? S.store.get(k, d) : d), set: (k, v) => S.store && S.store.set(k, v) };
  const dayNum = () => Math.floor((Date.now() - new Date().getTimezoneOffset() * 6e4) / 864e5);
  const srs = {
    all: () => mem().get('srs', {}),
    /** a card was answered: knew it → wait longer; missed it → see it again tomorrow */
    mark(card, ok, deck) {
      const all = srs.all(), id = card.id || (card.f + '|' + card.b).slice(0, 160);
      const c = all[id] || { f: card.f, b: card.b, deck: deck || '', box: 0 };
      c.box = ok ? Math.min(BOX_DAYS.length, (c.box || 0) + 1) : 0;
      c.due = dayNum() + (ok ? BOX_DAYS[c.box - 1] : 1);
      all[id] = c;
      const ids = Object.keys(all); if (ids.length > 300) ids.sort((a, b) => all[a].due - all[b].due).slice(0, ids.length - 300).forEach((k) => delete all[k]);
      mem().set('srs', all);
      document.dispatchEvent(new CustomEvent('shachar:srs'));
    },
    due() { const t = dayNum(), all = srs.all(); return Object.keys(all).filter((k) => all[k].due <= t).map((k) => Object.assign({ id: k }, all[k])); },
    size: () => Object.keys(srs.all()).length,
  };
  function cards(host, s, anim, opts) {
    let deck = (s.cards || s.items || []).slice(0, 12).map((c) => ({ id: c.id, f: String(c.f || c.front || c.q || c.term || ''), b: String(c.b || c.back || c.a || c.def || '') })).filter((c) => c.f && c.b);
    if (!deck.length) return false;
    const review = !!s.review, title = s.title || (review ? 'חזרה של היום' : 'כרטיסיות לחזרה');
    const f = shell('vz-cards', '', '', { i: 'brain', t: title + ' · ' + deck.length + ' כרטיסיות' });
    f.insertAdjacentHTML('beforeend', '<div class="vz-deck"><button type="button" class="vz-card" aria-live="polite"><span class="vz-in"><span class="vz-face f"></span><span class="vz-face b"></span></span></button></div>' +
      '<p class="vz-hint">' + icon('hand') + 'לחיצה הופכת את הכרטיס</p><div class="vz-act" hidden><button type="button" class="vz-ghost" data-miss>' + icon('refresh') + 'עוד לא</button><button type="button" class="vz-btn" data-got>' + icon('check') + 'ידעתי</button></div>' +
      '<div class="vz-dots">' + deck.map(() => '<i></i>').join('') + '</div>');
    host.appendChild(f);
    const card = f.querySelector('.vz-card'), act = f.querySelector('.vz-act'), dots = [...f.querySelectorAll('.vz-dots i')];
    const queue = deck.map((c, i) => i), tries = {};
    let got = 0, missed = new Set();
    function show() {
      if (!queue.length) return finish();
      const c = deck[queue[0]];
      card.classList.remove('flip');
      f.querySelector('.f').innerHTML = txt(c.f); f.querySelector('.b').innerHTML = txt(c.b);
      act.hidden = true;
      dots.forEach((d, i) => d.classList.toggle('now', i === queue[0]));
    }
    function finish() {
      const n = deck.length;
      f.querySelector('.vz-deck').outerHTML = '<div class="vz-sum">' + icon('trophy') + '<b>ידעת ' + got + ' מתוך ' + n + '</b><span>' +
        (missed.size ? missed.size + (missed.size === 1 ? ' כרטיס יחזור' : ' כרטיסים יחזרו') + ' מחר לחזרה, ואלה שידעת יחזרו בעוד כמה ימים. ככה זה נשאר בזיכרון.' : 'כל הכבוד! הכרטיסים יחזרו בעוד כמה ימים, כדי שזה יישאר בזיכרון לאורך זמן.') + '</span></div>';
      f.querySelector('.vz-hint').remove(); act.remove();
      if (S.learnXP) S.learnXP(got * 2);
      document.dispatchEvent(new CustomEvent('shachar:cards', { detail: { got, n } }));
    }
    card.addEventListener('click', () => { card.classList.toggle('flip'); act.hidden = false; });
    f.addEventListener('click', (e) => {
      const ok = e.target.closest('[data-got]'), no = e.target.closest('[data-miss]');
      if (!ok && !no) return;
      const i = queue.shift(), c = deck[i];
      tries[i] = (tries[i] || 0) + 1;
      if (tries[i] === 1) srs.mark(c, !!ok, title); // the first answer decides when the card comes back
      if (ok) { if (!missed.has(i)) got++; dots[i].className = missed.has(i) ? 'miss' : 'ok'; }
      else { missed.add(i); dots[i].className = 'miss'; if (tries[i] < 3) queue.push(i); }
      show();
    });
    show();
    return f;
  }

  /* ---------------- simulations: learn by doing ---------------- */
  const SIMS = {};
  function simShell(s, title, sub) {
    const f = shell('vz-sim', '', '', { i: 'sparkle', t: 'הדמיה · נסו בעצמכם' });
    f.insertAdjacentHTML('beforeend', '<figcaption class="vz-t">' + txt(s.title || title) + (s.sub || sub ? '<small>' + txt(s.sub || sub) + '</small>' : '') + '</figcaption><div class="vz-stage" dir="ltr"></div><div class="vz-read"></div><div class="vz-ctl"></div>');
    return f;
  }
  const slider = (id, label, min, max, step, val) => '<label class="vz-sl"><span>' + label + ' <b data-o="' + id + '"></b></span><input type="range" data-s="' + id + '" min="' + min + '" max="' + max + '" step="' + step + '" value="' + val + '"></label>';
  const phi = (x) => Math.exp(-x * x / 2) / Math.sqrt(2 * Math.PI);
  function cdf(z) { // Abramowitz & Stegun 7.1.26
    const t = 1 / (1 + .3275911 * Math.abs(z) / Math.SQRT2), y = 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - .284496736) * t + .254829592) * t * Math.exp(-z * z / 2);
    return .5 * (1 + (z < 0 ? -y : y));
  }
  // the normal curve: move the score and the spread, see z and the percentile
  SIMS.normal = (s) => {
    const mu0 = num(s.mean) != null ? num(s.mean) : 75, sd0 = num(s.sd) != null ? num(s.sd) : 10, x0 = num(s.x) != null ? num(s.x) : mu0 + sd0 * .7;
    const unit = s.unit || 'ציון';
    const f = simShell(s, 'ההתפלגות הנורמלית: איפה הציון שלך?', 'הזיזו את הציון ואת סטיית התקן');
    const sdMin = Math.max(1, Math.round(sd0 * .6)), sdMax = Math.round(sd0 * 2);
    f.querySelector('.vz-ctl').innerHTML = slider('x', unit, Math.round(mu0 - 3 * sd0), Math.round(mu0 + 3 * sd0), 1, Math.round(x0)) + slider('sd', 'סטיית תקן (σ)', sdMin, sdMax, 1, Math.round(sd0));
    const W = 520, H = 210, pad = 18, base = H - 26, stage = f.querySelector('.vz-stage');
    const svg = svgEl('svg', { viewBox: '0 0 ' + W + ' ' + H, role: 'img', 'aria-label': 'עקומה נורמלית' }, stage);
    const lo = mu0 - 4 * sd0, hi = mu0 + 4 * sd0;
    const X = (v) => pad + (v - lo) / (hi - lo) * (W - 2 * pad);
    const Y = (p) => base - p / (phi(0) / sdMin) * (base - 26); // the narrowest curve just reaches the top
    const area = svgEl('path', { class: 'sim-area' }, svg), curve = svgEl('path', { class: 'sim-curve' }, svg);
    svgEl('line', { x1: pad, x2: W - pad, y1: base, y2: base, class: 'sim-axis' }, svg);
    const mline = svgEl('line', { y1: 24, y2: base, class: 'sim-mean' }, svg), xline = svgEl('line', { y1: 18, y2: base, class: 'sim-x' }, svg);
    const xlab = svgEl('text', { y: 13, class: 'sim-lab strong', 'text-anchor': 'middle' }, svg);
    const ticks = svgEl('g', {}, svg);
    function draw() {
      const x = +f.querySelector('[data-s="x"]').value, sd = +f.querySelector('[data-s="sd"]').value, mu = mu0;
      let d = '', a = 'M' + X(lo).toFixed(1) + ',' + base;
      for (let i = 0; i <= 140; i++) { const v = lo + (hi - lo) * i / 140, p = phi((v - mu) / sd) / sd; d += (i ? 'L' : 'M') + X(v).toFixed(1) + ',' + Y(p).toFixed(1); if (v <= x) a += 'L' + X(v).toFixed(1) + ',' + Y(p).toFixed(1); }
      a += 'L' + X(x).toFixed(1) + ',' + Y(phi((x - mu) / sd) / sd).toFixed(1) + 'L' + X(x).toFixed(1) + ',' + base + 'Z';
      curve.setAttribute('d', d); area.setAttribute('d', a);
      mline.setAttribute('x1', X(mu)); mline.setAttribute('x2', X(mu));
      xline.setAttribute('x1', X(x)); xline.setAttribute('x2', X(x)); xlab.setAttribute('x', clamp(X(x), 40, W - 40)); xlab.textContent = unit + ' ' + x;
      ticks.innerHTML = '';
      [-2, -1, 0, 1, 2].forEach((k) => {
        const v = mu + k * sd; if (v <= lo || v >= hi) return;
        svgEl('line', { x1: X(v), x2: X(v), y1: base - 4, y2: base + 4, class: 'sim-axis' }, ticks);
        const t = svgEl('text', { x: X(v), y: H - 6, class: 'sim-lab' + (k ? '' : ' strong'), 'text-anchor': 'middle' }, ticks);
        t.textContent = k ? (k > 0 ? '+' : '−') + Math.abs(k) + 'σ' : 'μ ' + nf(mu, 0);
      });
      const z = (x - mu) / sd, pct = cdf(z) * 100;
      f.querySelector('[data-o="x"]').textContent = x; f.querySelector('[data-o="sd"]').textContent = sd;
      f.querySelector('.vz-read').innerHTML = '<span class="wide"><small>ציון תקן</small><b dir="ltr" class="vz-eq">z = (' + x + ' − ' + nf(mu, 1) + ') / ' + sd + ' = ' + nf(z, 2) + '</b></span><span><small>אחוזון</small><b>' + nf(pct, 0) + '%</b><em>מהנבחנים קיבלו פחות</em></span><span><small>ממוצע</small><b>' + nf(mu, 1) + '</b><em>הקו הכתום</em></span>';
    }
    f.addEventListener('input', draw); draw();
    return f;
  };
  // mean vs median: drag the dots, add an outlier
  SIMS['mean-median'] = (s) => {
    let vals = (Array.isArray(s.values) ? s.values.map(num).filter((v) => v != null) : [62, 68, 71, 75, 80]).slice(0, 12);
    const lo = num(s.min) != null ? num(s.min) : 0, hi = num(s.max) != null ? num(s.max) : 100;
    const f = simShell(s, 'ממוצע מול חציון', 'גררו את הנקודות, או הוסיפו ערך קיצוני');
    f.querySelector('.vz-ctl').innerHTML = '<div class="vz-btns"><button type="button" class="vz-ghost" data-out>' + icon('plus') + 'ערך קיצוני</button><button type="button" class="vz-ghost" data-reset>' + icon('refresh') + 'איפוס</button></div>';
    const start = vals.slice();
    const W = 520, H = 150, pad = 26, X = (v) => pad + (v - lo) / (hi - lo) * (W - 2 * pad), V = (px) => clamp(lo + (px - pad) / (W - 2 * pad) * (hi - lo), lo, hi);
    const stage = f.querySelector('.vz-stage'), svg = svgEl('svg', { viewBox: '0 0 ' + W + ' ' + H, role: 'img', 'aria-label': 'ממוצע וחציון על ציר' }, stage);
    svgEl('line', { x1: pad, x2: W - pad, y1: 96, y2: 96, class: 'sim-axis' }, svg);
    for (let t = 0; t <= 4; t++) { const v = lo + (hi - lo) * t / 4, tx = svgEl('text', { x: X(v), y: 116, class: 'sim-lab', 'text-anchor': 'middle' }, svg); tx.textContent = nf(v, 0); }
    const mean = svgEl('g', { class: 'sim-mk m' }, svg), med = svgEl('g', { class: 'sim-mk d' }, svg);
    [mean, med].forEach((g, i) => { svgEl('line', { y1: i ? 30 : 20, y2: 96 }, g); svgEl('text', { y: i ? 26 : 14, 'text-anchor': 'middle' }, g); });
    const dots = svgEl('g', {}, svg);
    let drag = -1;
    function stats() { const sorted = vals.slice().sort((a, b) => a - b), n = sorted.length; return { mean: vals.reduce((a, b) => a + b, 0) / n, median: n % 2 ? sorted[(n - 1) / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2 }; }
    function draw() {
      dots.innerHTML = '';
      vals.forEach((v, i) => { const c = svgEl('circle', { cx: X(v), cy: 96, r: 9, class: 'sim-dot' + (i === drag ? ' on' : ''), 'data-i': i }, dots); c.style.cursor = 'grab'; });
      const st = stats();
      [[mean, st.mean, 'ממוצע'], [med, st.median, 'חציון']].forEach(([g, v, l]) => { g.querySelector('line').setAttribute('x1', X(v)); g.querySelector('line').setAttribute('x2', X(v)); const t = g.querySelector('text'); t.setAttribute('x', clamp(X(v), 36, W - 36)); t.textContent = l + ' ' + nf(v, 1); });
      f.querySelector('.vz-read').innerHTML = '<span><small>ממוצע</small><b style="color:' + COL[0] + '">' + nf(st.mean, 1) + '</b></span><span><small>חציון</small><b style="color:' + COL[1] + '">' + nf(st.median, 1) + '</b></span><span><small>הפער</small><b>' + nf(Math.abs(st.mean - st.median), 1) + '</b><em>' + (Math.abs(st.mean - st.median) > (hi - lo) * .06 ? 'ערך קיצוני מושך את הממוצע' : 'הם קרובים') + '</em></span>';
    }
    const toV = (e) => { const r = svg.getBoundingClientRect(); return V((e.clientX - r.left) / r.width * W); };
    svg.addEventListener('pointerdown', (e) => { const c = e.target.closest('.sim-dot'); if (!c) return; drag = +c.getAttribute('data-i'); svg.setPointerCapture(e.pointerId); e.preventDefault(); });
    svg.addEventListener('pointermove', (e) => { if (drag < 0) return; vals[drag] = Math.round(toV(e)); draw(); });
    const up = () => { if (drag >= 0) { drag = -1; draw(); } };
    svg.addEventListener('pointerup', up); svg.addEventListener('pointercancel', up);
    f.addEventListener('click', (e) => {
      if (e.target.closest('[data-out]') && vals.length < 12) { vals.push(hi); draw(); }
      if (e.target.closest('[data-reset]')) { vals = start.slice(); draw(); }
    });
    draw();
    return f;
  };
  // spread: same average, different standard deviation
  SIMS.spread = (s) => {
    const mu = num(s.mean) != null ? num(s.mean) : 75, sd0 = num(s.sd) != null ? num(s.sd) : 8;
    const f = simShell(s, 'סטיית תקן: כמה הנתונים מפוזרים', 'אותו ממוצע, פיזור אחר');
    f.querySelector('.vz-ctl').innerHTML = slider('sd', 'סטיית תקן (σ)', 1, 20, 1, Math.round(sd0));
    const Z = [-1.9, -1.4, -1.1, -.85, -.6, -.45, -.3, -.15, 0, .1, .22, .38, .52, .7, .9, 1.15, 1.5, 2, -.05, .3, -.7, 1.2, -1.2, .6];
    const W = 520, H = 120, pad = 24, lo = mu - 50, hi = mu + 50, X = (v) => pad + (clamp(v, lo, hi) - lo) / (hi - lo) * (W - 2 * pad);
    const svg = svgEl('svg', { viewBox: '0 0 ' + W + ' ' + H, role: 'img', 'aria-label': 'פיזור סביב הממוצע' }, f.querySelector('.vz-stage'));
    svgEl('line', { x1: pad, x2: W - pad, y1: 92, y2: 92, class: 'sim-axis' }, svg);
    const band = svgEl('rect', { y: 20, height: 72, class: 'sim-band' }, svg);
    svgEl('line', { x1: X(mu), x2: X(mu), y1: 14, y2: 92, class: 'sim-mean' }, svg);
    const ml = svgEl('text', { x: X(mu), y: 110, class: 'sim-lab', 'text-anchor': 'middle' }, svg); ml.textContent = 'ממוצע ' + mu;
    const dots = Z.map(() => svgEl('circle', { r: 6, class: 'sim-dot' }, svg));
    function draw() {
      const sd = +f.querySelector('[data-s="sd"]').value;
      // a dot plot: each dot sits on the lowest free level, so dots never cover each other
      const levels = [];
      Z.map((z, i) => ({ i, x: X(mu + z * sd) })).sort((a, b) => a.x - b.x).forEach((p) => {
        let lv = 0; while (levels[lv] != null && p.x - levels[lv] < 13) lv++;
        levels[lv] = p.x;
        dots[p.i].setAttribute('cx', p.x); dots[p.i].setAttribute('cy', 84 - Math.min(lv, 5) * 13);
      });
      band.setAttribute('x', X(mu - sd)); band.setAttribute('width', X(mu + sd) - X(mu - sd));
      f.querySelector('[data-o="sd"]').textContent = sd;
      const vs = Z.map((z) => mu + z * sd);
      f.querySelector('.vz-read').innerHTML = '<span><small>ממוצע</small><b>' + mu + '</b></span><span><small>סטיית תקן</small><b>' + sd + '</b></span><span><small>טווח</small><b dir="ltr">' + nf(Math.min(...vs), 0) + '–' + nf(Math.max(...vs), 0) + '</b><em>' + (sd <= 5 ? 'כולם קרובים לממוצע' : sd >= 14 ? 'פיזור גדול' : 'פיזור בינוני') + '</em></span>';
    }
    f.addEventListener('input', draw); draw();
    return f;
  };
  // correlation: move r and watch the cloud
  SIMS.correlation = (s) => {
    const r0 = num(s.r) != null ? clamp(num(s.r), -1, 1) : .6;
    const f = simShell(s, 'מתאם: מה הקשר בין שני משתנים?', 'הזיזו את r');
    f.querySelector('.vz-ctl').innerHTML = slider('r', 'מקדם מתאם r', -1, 1, .05, r0);
    let seed = 7; const rnd = () => { seed = (seed * 16807) % 2147483647; return seed / 2147483647; };
    const gauss = () => { const u = Math.max(1e-9, rnd()), v = rnd(); return Math.sqrt(-2 * Math.log(u)) * Math.cos(2 * Math.PI * v); };
    const A = Array.from({ length: 40 }, () => [gauss(), gauss()]);
    const W = 520, H = 230, pad = 30, X = (v) => pad + (clamp(v, -3, 3) + 3) / 6 * (W - 2 * pad), Y = (v) => H - pad - (clamp(v, -3, 3) + 3) / 6 * (H - 2 * pad);
    const svg = svgEl('svg', { viewBox: '0 0 ' + W + ' ' + H, role: 'img', 'aria-label': 'תרשים פיזור' }, f.querySelector('.vz-stage'));
    svgEl('line', { x1: pad, x2: W - pad, y1: H - pad, y2: H - pad, class: 'sim-axis' }, svg); svgEl('line', { x1: pad, x2: pad, y1: pad / 2, y2: H - pad, class: 'sim-axis' }, svg);
    const xl = svgEl('text', { x: W - pad, y: H - 8, class: 'sim-lab', 'text-anchor': 'end' }, svg); xl.textContent = s.x || 'שעות למידה';
    const yl = svgEl('text', { x: pad + 4, y: 14, class: 'sim-lab', 'text-anchor': 'start' }, svg); yl.textContent = s.y || 'ציון';
    const fit = svgEl('line', { class: 'sim-fit' }, svg);
    const dots = A.map(() => svgEl('circle', { r: 5, class: 'sim-dot' }, svg));
    function draw() {
      const r = +f.querySelector('[data-s="r"]').value;
      dots.forEach((c, i) => { const [a, b] = A[i]; c.setAttribute('cx', X(a)); c.setAttribute('cy', Y(r * a + Math.sqrt(Math.max(0, 1 - r * r)) * b)); });
      fit.setAttribute('x1', X(-3)); fit.setAttribute('y1', Y(-3 * r)); fit.setAttribute('x2', X(3)); fit.setAttribute('y2', Y(3 * r));
      f.querySelector('[data-o="r"]').textContent = nf(r, 2);
      const a = Math.abs(r), word = a < .1 ? 'אין קשר' : (a < .4 ? 'קשר חלש' : a < .7 ? 'קשר בינוני' : 'קשר חזק') + (r > 0 ? ' וחיובי' : ' ושלילי');
      f.querySelector('.vz-read').innerHTML = '<span><small>r</small><b dir="ltr">' + nf(r, 2) + '</b></span><span><small>פירוש</small><b>' + word + '</b><em>מתאם הוא לא סיבתיות</em></span>';
    }
    f.addEventListener('input', draw); draw();
    return f;
  };
  // coins: the law of large numbers (and why the coin has no memory)
  SIMS.coins = (s) => {
    const p = num(s.p) != null ? clamp(num(s.p), .01, .99) : .5;
    const f = simShell(s, 'חוק המספרים הגדולים', 'הטילו מטבע וראו לאן מתייצב השיעור');
    f.querySelector('.vz-ctl').innerHTML = '<div class="vz-btns"><button type="button" class="vz-btn" data-n="1">הטלה אחת</button><button type="button" class="vz-ghost" data-n="10">10 הטלות</button><button type="button" class="vz-ghost" data-n="100">100 הטלות</button><button type="button" class="vz-ghost" data-n="0">' + icon('refresh') + 'איפוס</button></div>';
    const W = 520, H = 190, pad = 30, svg = svgEl('svg', { viewBox: '0 0 ' + W + ' ' + H, role: 'img', 'aria-label': 'שיעור העץ לאורך ההטלות' }, f.querySelector('.vz-stage'));
    const Y = (v) => H - pad - v * (H - 2 * pad);
    [0, .5, 1].forEach((v) => { svgEl('line', { x1: pad, x2: W - 10, y1: Y(v), y2: Y(v), class: v === .5 ? 'sim-mean' : 'sim-grid' }, svg); const t = svgEl('text', { x: pad - 6, y: Y(v) + 4, class: 'sim-lab', 'text-anchor': 'end' }, svg); t.textContent = v * 100 + '%'; });
    const path = svgEl('path', { class: 'sim-curve' }, svg);
    let flips = [];
    function draw() {
      const n = flips.length; let h = 0, d = '';
      const X = (i) => pad + (n <= 1 ? 0 : i / (n - 1)) * (W - 10 - pad);
      flips.forEach((v, i) => { h += v; d += (i ? 'L' : 'M') + X(i).toFixed(1) + ',' + Y(h / (i + 1)).toFixed(1); });
      path.setAttribute('d', d);
      const last = flips.slice(-12).map((v) => (v ? 'עץ' : 'פלי')).join(' · ');
      f.querySelector('.vz-read').innerHTML = '<span><small>הטלות</small><b>' + n + '</b></span><span><small>עץ</small><b>' + (n ? nf(h / n * 100, 1) + '%' : '—') + '</b><em>' + (n < 20 ? 'בהתחלה זה קופץ' : 'מתקרב ל-' + nf(p * 100, 0) + '%') + '</em></span>' + (last ? '<span class="wide"><small>אחרונות</small><b class="vz-flips">' + last + '</b></span>' : '');
    }
    f.addEventListener('click', (e) => { const b = e.target.closest('[data-n]'); if (!b) return; const n = +b.dataset.n; if (!n) flips = []; for (let i = 0; i < n && flips.length < 2000; i++) flips.push(Math.random() < p ? 1 : 0); draw(); });
    draw();
    return f;
  };
  // the forgetting curve: what spaced reviews do to memory
  SIMS.forgetting = (s) => {
    const f = simShell(s, 'עקומת השכחה', 'מה קורה לזיכרון עם חזרות מרווחות');
    f.querySelector('.vz-ctl').innerHTML = '<div class="vz-btns"><button type="button" class="vz-btn" data-rev aria-pressed="false">' + icon('refresh') + 'הוספת חזרות (יום 1, 3, 7)</button></div>';
    const W = 520, H = 200, pad = 30, D = 14, svg = svgEl('svg', { viewBox: '0 0 ' + W + ' ' + H, role: 'img', 'aria-label': 'עקומת השכחה' }, f.querySelector('.vz-stage'));
    const X = (d) => pad + d / D * (W - 10 - pad), Y = (v) => H - pad - v * (H - 2 * pad);
    [0, .5, 1].forEach((v) => { svgEl('line', { x1: pad, x2: W - 10, y1: Y(v), y2: Y(v), class: 'sim-grid' }, svg); const t = svgEl('text', { x: pad - 6, y: Y(v) + 4, class: 'sim-lab', 'text-anchor': 'end' }, svg); t.textContent = v * 100 + '%'; });
    [0, 7, 14].forEach((d) => { const t = svgEl('text', { x: X(d), y: H - 10, class: 'sim-lab', 'text-anchor': 'middle' }, svg); t.textContent = 'יום ' + d; });
    const base = svgEl('path', { class: 'sim-curve faint' }, svg), withR = svgEl('path', { class: 'sim-curve' }, svg);
    const curve = (reviews) => { let d = '', S = 1.6, last = 0; for (let i = 0; i <= 140; i++) { const t = i / 10; if (reviews.includes(Math.round(t * 10) / 10) && t > last) { last = t; S *= 2.4; } d += (i ? 'L' : 'M') + X(t).toFixed(1) + ',' + Y(Math.exp(-(t - last) / S)).toFixed(1); } return d; };
    base.setAttribute('d', curve([]));
    let on = false;
    function draw() {
      withR.style.display = on ? '' : 'none';
      if (on) withR.setAttribute('d', curve([1, 3, 7]));
      f.querySelector('.vz-read').innerHTML = '<span><small>אחרי שבועיים, בלי חזרה</small><b>' + nf(Math.exp(-14 / 1.6) * 100, 0) + '%</b></span>' + (on ? '<span><small>עם 3 חזרות קצרות</small><b style="color:' + COL[2] + '">' + nf(Math.exp(-(14 - 7) / (1.6 * Math.pow(2.4, 3))) * 100, 0) + '%</b><em>כל חזרה מאטה את השכחה</em></span>' : '');
      f.querySelector('[data-rev]').setAttribute('aria-pressed', String(on));
    }
    f.addEventListener('click', (e) => { if (e.target.closest('[data-rev]')) { on = !on; draw(); } });
    draw();
    return f;
  };
  SIMS.sd = SIMS.spread; SIMS.mean = SIMS['mean-median']; SIMS.median = SIMS['mean-median']; SIMS.z = SIMS.normal; SIMS.coin = SIMS.coins; SIMS.memory = SIMS.forgetting;
  function sim(host, s) {
    const fn = SIMS[String(s.name || s.sim || s.kind || '').toLowerCase()];
    if (!fn) return false;
    const f = fn(s); host.appendChild(f); return f;
  }

  /* ---------------- ready-made animations: the "puzzle pieces" ----------------
     The model only names one and gives its numbers or words, e.g. {"type":"anim","name":"center","values":[60,70,70,80,90]}.
     The drawing, the motion and every number in it are made here: it appears at once, and the math is always right
     (a model drawing its own SVG is slow, breaks, and gets averages wrong). Each one plays by itself, step by step
     with a caption, loops, and can be stepped through by hand. Text-heavy ones are HTML, so they stay readable on a phone. */
  const ANIMS = {};
  const fmt = (v) => nf(v, Math.abs(v - Math.round(v)) < 1e-9 ? 0 : 2);
  const iso = (s) => '⁦' + s + '⁩'; // a formula or a range kept left-to-right inside a Hebrew sentence
  const quote = (s) => (HEB.test(s) ? '"' + s + '"' : iso('"' + s + '"')); // English in quotes stays in its place in a Hebrew caption
  const list = (a, d) => { const v = (Array.isArray(a) ? a : []).map(num).filter((x) => x != null).slice(0, 14); return v.length >= 2 ? v : d; };
  // the model does not always use the field names of the guide: "percent" for "value", "scores" for "values"…
  const pick = (s, keys) => { for (const k of keys) if (s[k] != null && s[k] !== '') return s[k]; return undefined; };
  const numOf = (s, keys) => num(pick(s, keys));
  const meanOf = (a) => a.reduce((x, y) => x + y, 0) / a.length;
  const sdOf = (a) => { const m = meanOf(a); return Math.sqrt(a.reduce((x, y) => x + (y - m) * (y - m), 0) / a.length); };
  const medOf = (a) => { const b = a.slice().sort((x, y) => x - y), m = b.length; return m % 2 ? b[(m - 1) / 2] : (b[m / 2 - 1] + b[m / 2]) / 2; };
  const strs = (a, keys) => (Array.isArray(a) ? a : []).map((p) => (typeof p === 'string' ? { t: p } : p && typeof p === 'object' ? Object.fromEntries(Object.entries(keys).map(([k, alts]) => [k, String(alts.map((x) => p[x]).find((x) => x != null && x !== '') || '')])) : null)).filter((p) => p && p.t);
  function label(parent, x, y, text, cls) {
    const t = svgEl('text', { x, y, class: 'an-t ' + (cls || ''), 'text-anchor': 'middle' }, parent);
    t.textContent = text;
    if (HEB.test(text)) t.setAttribute('direction', 'rtl'); // "ממוצע 74" reads right to left; "r = 0.8" stays as is
    return t;
  }
  const hid = (el) => { el.classList.add('a-h'); return el; };
  const on = (el, yes) => { if (el) el.classList.toggle('a-on', yes !== false); return el; };
  const at = (el, x, y) => { el.style.transform = 'translate(' + (+x).toFixed(1) + 'px,' + (+y).toFixed(1) + 'px)'; return el; };
  function niceTicks(lo, hi, k) {
    const raw = (hi - lo) / (k || 4), p = Math.pow(10, Math.floor(Math.log10(raw || 1))), st = [1, 2, 2.5, 5, 10].map((m) => m * p).find((m) => m >= raw) || raw, out = [];
    for (let v = Math.ceil(lo / st) * st; v <= hi + 1e-9 && out.length < 12; v += st) out.push(Math.round(v * 1e6) / 1e6);
    return out;
  }
  function axis(svg, X, lo, hi, y, x1, x2) {
    svgEl('line', { x1, x2, y1: y, y2: y, class: 'sim-axis' }, svg);
    niceTicks(lo, hi, 5).forEach((v) => { svgEl('line', { x1: X(v), x2: X(v), y1: y - 3, y2: y + 3, class: 'sim-axis' }, svg); label(svg, X(v), y + 16, fmt(v), 'an-tick'); });
  }
  function animShell(s, title, htmlStage, demo) {
    // demo: the model gave no numbers, so the numbers are an example (said so, never passed off as the student's)
    const f = shell('vz-anim', '', '');
    const sub = s.sub || (demo ? 'מספרים לדוגמה' : '');
    f.insertAdjacentHTML('beforeend', '<figcaption class="vz-t">' + txt(s.title || title) + (sub ? '<small>' + txt(sub) + '</small>' : '') + '</figcaption>' +
      '<div class="an-stage' + (htmlStage ? ' an-html' : '') + '" dir="' + (htmlStage ? 'rtl' : 'ltr') + '"></div><p class="an-cap" aria-live="polite"><span></span></p>');
    return f;
  }
  const newSvg = (f, H, aria) => svgEl('svg', { viewBox: '0 0 440 ' + H, role: 'img', 'aria-label': aria || '' }, f.querySelector('.an-stage'));
  // the key numbers in big type under the drawing, as in a good textbook chart; each lights up with its step.
  // The number is in ink; the small colored bar ties it to its mark in the drawing.
  function tiles(f, items) {
    const box = document.createElement('div'); box.className = 'an-stats';
    box.dataset.n = items.length;
    box.innerHTML = items.map((t) => '<div class="an-st a-h ' + (t.c || '') + '"><b' + (HEB.test(t.v) ? '' : ' dir="ltr"') + '>' + esc(t.v) + '</b><span>' + txt(t.l) + '</span>' + (t.s ? '<small dir="ltr">' + esc(t.s) + '</small>' : '') + '</div>').join('');
    f.querySelector('.an-stage').after(box);
    return [...box.children];
  }
  const setTile = (el, v, l) => { if (!el) return; el.querySelector('b').textContent = v; if (l != null) el.querySelector('span').innerHTML = txt(l); };
  // a pointer (or a finger) over a drawing: where it is, in the drawing's own units
  const svgX = (svg, e) => { const r = svg.getBoundingClientRect(); return (e.clientX - r.left) / (r.width || 1) * 440; };
  /* plays the steps ({say, on}) as one short animation that loops by itself, like a GIF: each beat flows into the
     next (1.5 to 3 seconds, by how long its caption is), the caption under it follows, the whole picture holds a moment,
     then it fades and starts over. Not slides: no dots, no step numbers. A tap pauses it; it rests while off screen.
     reset() puts the drawing back to where it starts. */
  function play(f, steps, reset) {
    steps = steps.filter((x) => x && x.say);
    const stage = f.querySelector('.an-stage'), sp = f.querySelector('.an-cap span'), still = reduced();
    let i = -1, timer = null, visible = true, paused = false;
    // 1.8 times quicker than the first loop (2026-11-27): each beat 0.7 to 1.4 s, a short hold, a short fade
    const beat = (k) => clamp(440 + steps[k].say.length * 12, 720, 1450);
    /* one height for the whole loop (2026-11-29, a phone: a one-line caption, then a three-line one, so the card grew and
       shrank with every beat and pushed the chat below it up and down): the caption keeps the height of its tallest line,
       and the card never shrinks while it plays (measured again when the screen's width changes) */
    const cap = f.querySelector('.an-cap');
    function fitCap() {
      if (!cap || !sp.isConnected || !steps.length) return;
      const keep = sp.innerHTML; let h = 0;
      cap.style.minHeight = ''; f.style.minHeight = ''; f._maxH = 0;
      steps.forEach((x) => { sp.innerHTML = txt(x.say); h = Math.max(h, cap.offsetHeight); });
      sp.innerHTML = keep;
      if (h) cap.style.minHeight = h + 'px';
    }
    const hold = () => { const h = f.offsetHeight; if (h > (f._maxH || 0)) { f._maxH = h; f.style.minHeight = h + 'px'; } };
    let fitT = 0; addEventListener('resize', () => { clearTimeout(fitT); fitT = setTimeout(() => { fitCap(); hold(); }, 200); }, { passive: true });
    function say(k) { sp.classList.add('out'); setTimeout(() => { sp.innerHTML = txt(steps[k].say); sp.classList.remove('out'); hold(); }, 70); }
    function step(k) { steps[k].on(); i = k; say(k); }
    function loop() {
      clearTimeout(timer);
      if (paused || !visible || still || !steps.length) return;
      timer = setTimeout(() => {
        if (i + 1 < steps.length) { step(i + 1); loop(); return; }
        timer = setTimeout(() => { // the whole picture held a moment: fade, back to the start, and again
          stage.classList.add('an-fade');
          timer = setTimeout(() => { stage.classList.add('nt'); reset(); void stage.offsetWidth; stage.classList.remove('nt', 'an-fade'); step(0); loop(); }, 160);
        }, 670);
      }, i < 0 ? 0 : beat(i));
    }
    f.addEventListener('click', (e) => {
      if (still || e.target.closest('button, a, input, label')) return;
      paused = !paused; f.classList.toggle('paused', paused);
      if (paused) clearTimeout(timer); else loop();
    });
    if ('IntersectionObserver' in window) new IntersectionObserver((en) => { const v = en[0].isIntersecting; if (v && !visible) { visible = true; loop(); } else if (!v) { visible = false; clearTimeout(timer); } }, { threshold: .2 }).observe(f);
    stage.classList.add('nt'); reset();
    requestAnimationFrame(() => { // once it is on the page (positions are measured)
      stage.classList.remove('nt');
      if (!steps.length) return;
      fitCap();
      if (still) { steps.forEach((x) => x.on()); i = steps.length - 1; sp.innerHTML = txt(steps[i].say); return; }
      step(0); loop();
    });
    return f;
  }

  // mean, median and mode: the values line up, sort themselves, the middle lights up, repeats glow,
  // then they drop onto a number line that balances on the mean (and an outlier shows who moves)
  ANIMS.center = (s) => {
    const given = list(pick(s, ['values', 'data', 'scores', 'grades', 'numbers', 'list', 'items']), null);
    const vals = (given || [60, 70, 70, 80, 90]).slice(0, 11), out = numOf(s, ['outlier', 'extreme', 'add']);
    const n = vals.length, M = meanOf(vals), Md = medOf(vals), sorted = vals.slice().sort((a, b) => a - b);
    const cnt = {}; vals.forEach((v) => { cnt[v] = (cnt[v] || 0) + 1; });
    const top = Math.max(...Object.values(cnt)), modes = top > 1 ? Object.keys(cnt).filter((k) => cnt[k] === top).map(Number) : [];
    const f = animShell(s, 'ממוצע, חציון ושכיח', false, !given), svg = newSvg(f, 250, 'ממוצע, חציון ושכיח');
    const W = 440, pad = 30, LINE = 188, all = out != null ? vals.concat(out) : vals, span = (Math.max(...all) - Math.min(...all)) || 10;
    const lo = Math.min(...all) - span * .08, hi = Math.max(...all) + span * .08, X = (v) => pad + (v - lo) / (hi - lo) * (W - 2 * pad);
    axis(svg, X, lo, hi, LINE, pad - 8, W - pad + 8);
    const rowX = (r) => pad + 6 + r * ((W - 2 * pad - 12) / Math.max(1, n - 1));
    const rank = []; vals.map((v, k) => k).sort((a, b) => vals[a] - vals[b] || a - b).forEach((k, r) => { rank[k] = r; });
    const seen = {}, lvl = vals.map((v) => (seen[v] = (seen[v] || 0) + 1) - 1);
    const dot = (v, cls) => { const g = svgEl('g', { class: 'a-h a-mv an-dot ' + (cls || '') }, svg); svgEl('circle', { r: 14 }, g); label(g, 0, 4.5, fmt(v), 'an-dv'); return g; };
    const dots = vals.map((v) => dot(v));
    const midR = n % 2 ? [(n - 1) / 2] : [n / 2 - 1, n / 2], medX = midR.reduce((a, r) => a + rowX(r), 0) / midR.length;
    const medL = hid(label(svg, medX, 104, 'חציון ' + fmt(Md), 'an-lab or'));
    const modeXs = vals.map((v, k) => (modes.includes(v) ? rowX(rank[k]) : null)).filter((x) => x != null);
    const modeL = hid(label(svg, modeXs.length ? meanOf(modeXs) : W / 2, 30, modes.length ? 'שכיח ' + modes.map(fmt).join(' ו-') : 'אין שכיח', 'an-lab gr'));
    const ful = svgEl('g', { class: 'a-h a-mv' }, svg); svgEl('polygon', { points: '-13,19 13,19 0,3', class: 'an-ful' }, ful);
    const meanL = svgEl('text', { x: 0, y: LINE + 42, class: 'an-t an-lab bl a-h a-mv', 'text-anchor': 'middle', direction: 'rtl' }, svg);
    const oDot = out != null ? dot(out, 'out') : null, M2 = out != null ? meanOf(vals.concat(out)) : M, Md2 = out != null ? medOf(vals.concat(out)) : Md;
    const onLine = (v, l) => [X(v), LINE - 17 - l * 29];
    function reset() {
      dots.forEach((g, k) => { on(g, false); g.classList.remove('med', 'mode'); at(g, rowX(k), 64); });
      [medL, modeL, meanL, ful].forEach((e) => on(e, false));
      at(ful, X(M), LINE); at(meanL, X(M), 0); meanL.textContent = 'ממוצע ' + fmt(M);
      if (oDot) { on(oDot, false); at(oDot, W - 24, 24); }
    }
    const sumTxt = n <= 7 ? '(' + vals.map(fmt).join(' + ') + ') ÷ ' + n : fmt(vals.reduce((a, b) => a + b, 0)) + ' ÷ ' + n;
    const [tMean, tMed, tMode] = tiles(f, [{ v: fmt(M), l: 'ממוצע', c: 'bl' }, { v: fmt(Md), l: 'חציון', c: 'or' }, { v: modes.length ? modes.map(fmt).join(', ') : '—', l: modes.length ? 'שכיח' : 'אין שכיח', c: 'gr' }]);
    const reset0 = reset;
    const resetAll = () => { reset0(); [tMean, tMed, tMode].forEach((e) => on(e, false)); setTile(tMean, fmt(M), 'ממוצע'); setTile(tMed, fmt(Md), 'חציון'); };
    const steps = [
      { say: 'הנתונים: ' + iso(vals.map(fmt).join(', ')), on: () => dots.forEach((g) => on(g)) },
      { say: 'קודם מסדרים אותם מהקטן לגדול', on: () => dots.forEach((g, k) => at(g, rowX(rank[k]), 64)) },
      { say: n % 2 ? 'החציון הוא הערך שבדיוק באמצע: ' + fmt(Md) : 'באמצע יש שני ערכים, ' + fmt(sorted[n / 2 - 1]) + ' ו-' + fmt(sorted[n / 2]) + ', והחציון הוא האמצע ביניהם: ' + fmt(Md),
        on: () => { dots.forEach((g, k) => { if (midR.includes(rank[k])) g.classList.add('med'); }); on(medL); on(tMed); } },
      { say: modes.length ? 'השכיח הוא הערך שחוזר הכי הרבה פעמים: ' + modes.map(fmt).join(' ו-') + ' (' + top + ' פעמים)' : 'אין שכיח: כל ערך מופיע רק פעם אחת',
        on: () => { dots.forEach((g, k) => { if (modes.includes(vals[k])) g.classList.add('mode'); }); on(modeL); on(tMode); } },
      { say: 'הממוצע הוא נקודת האיזון של כל הערכים: ' + iso(sumTxt + ' = ' + fmt(M)),
        on: () => { on(medL, false); on(modeL, false); dots.forEach((g, k) => { const p = onLine(vals[k], lvl[k]); at(g, p[0], p[1]); }); on(ful); on(meanL); on(tMean); } },
    ];
    if (oDot) {
      steps.push({ say: 'ועכשיו נוסף ערך קיצוני, ' + fmt(out) + ': הממוצע זז מ-' + fmt(M) + ' ל-' + fmt(M2) + ', והחציון רק מ-' + fmt(Md) + ' ל-' + fmt(Md2),
        on: () => { on(oDot); const p = onLine(out, cnt[out] || 0); at(oDot, p[0], p[1]); at(ful, X(M2), LINE); at(meanL, X(M2), 0); meanL.textContent = 'ממוצע ' + fmt(M2); setTile(tMean, fmt(M2), 'ממוצע (היה ' + fmt(M) + ')'); setTile(tMed, fmt(Md2), 'חציון (היה ' + fmt(Md) + ')'); } });
    }
    return play(f, steps, resetAll);
  };

  // spread: two groups with the same mean; arms reach from each value to the mean, then the ±σ band
  ANIMS.spread = (s) => {
    // two groups ("a"/"b", or "groups":[{label, values}]), or one ("values")
    const gs = Array.isArray(s.groups) ? s.groups.filter((g) => g && typeof g === 'object') : [];
    const ga = gs[0] ? list(gs[0].values || gs[0].data, null) : list(pick(s, ['a', 'group_a', 'groupA', 'first', 'class_a']), null);
    const gb = gs[1] ? list(gs[1].values || gs[1].data, null) : list(pick(s, ['b', 'group_b', 'groupB', 'second', 'class_b']), null);
    const g1 = ga || list(pick(s, ['values', 'data', 'scores', 'grades', 'numbers']), null);
    const one = !!g1 && !gb && (!ga || !!list(pick(s, ['values', 'data', 'scores', 'grades', 'numbers']), null));
    const demo = !g1;
    const A = g1 || [70, 72, 74, 75, 76, 78, 80], B = one ? null : gb || (demo ? [52, 60, 68, 75, 82, 90, 98] : null);
    const lbls = gs.length ? gs.map((g) => g.label || g.name) : s.labels;
    const groups = B ? [A, B] : [A], names = (Array.isArray(lbls) && lbls.length >= groups.length && lbls.every(Boolean) ? lbls : B ? ['קבוצה א׳', 'קבוצה ב׳'] : ['הנתונים']).map(String);
    const H = B ? 300 : 150, f = animShell(s, 'סטיית תקן: כמה הנתונים מפוזרים', false, demo), svg = newSvg(f, H, 'פיזור סביב הממוצע');
    const allv = groups.flat(), span = (Math.max(...allv) - Math.min(...allv)) || 10, lo = Math.min(...allv) - span * .1, hi = Math.max(...allv) + span * .1;
    const W = 440, pad = 28, X = (v) => pad + (v - lo) / (hi - lo) * (W - 2 * pad);
    const rows = groups.map((g, r) => {
      const y = 116 + r * 150, m = meanOf(g), sd = sdOf(g);
      const band = hid(svgEl('rect', { x: X(m - sd), width: Math.max(2, X(m + sd) - X(m - sd)), y: y - 86, height: 86, rx: 6, class: 'an-band' }, svg));
      const bandL = hid(label(svg, X(m), y - 92, 'σ ≈ ' + nf(sd, 1), 'an-lab bl'));
      axis(svg, X, lo, hi, y, pad - 6, W - pad + 6);
      const name = hid(label(svg, W - 52, y - 104, names[r], 'an-lab ink'));
      const mk = hid(svgEl('line', { x1: X(m), x2: X(m), y1: y - 80, y2: y + 4, class: 'sim-mean' }, svg));
      // a dot plot: each dot sits on the lowest level where it does not touch another
      const levels = [];
      const pts = g.map((v, k) => ({ v, k })).sort((a, b) => a.v - b.v).map((p) => {
        let l = 0; while (levels[l] != null && X(p.v) - levels[l] < 17) l++;
        levels[l] = X(p.v);
        return { v: p.v, cy: y - 14 - Math.min(l, 3) * 18 };
      });
      const arms = pts.map((p) => hid(svgEl('line', { x1: X(p.v), x2: X(m), y1: p.cy, y2: p.cy, class: 'an-arm a-dr', pathLength: 1 }, svg)));
      const dots = pts.map((p, k) => { const c = hid(svgEl('circle', { cx: X(p.v), cy: p.cy, r: 8, class: 'an-pt' }, svg)); c.style.transitionDelay = k * 33 + 'ms'; return c; });
      return { m, sd, band, bandL, name, mk, arms, dots };
    });
    const tl = tiles(f, rows.map((r, k) => ({ v: 'σ ≈ ' + nf(r.sd, 1), l: (B ? names[k] + ': ' : '') + 'ממוצע ' + fmt(r.m) + ', טווח ' + fmt(Math.max(...groups[k]) - Math.min(...groups[k])), c: k ? 'or' : 'bl' })));
    const reset = () => { rows.forEach((r) => [r.band, r.bandL, r.name, r.mk].concat(r.arms, r.dots).forEach((e) => on(e, false))); tl.forEach((e) => on(e, false)); };
    const same = B && Math.abs(rows[0].m - rows[1].m) < .5;
    const steps = [
      { say: B ? (same ? 'שתי קבוצות, ובשתיהן הממוצע ' + fmt(rows[0].m) : 'שתי קבוצות: הממוצעים ' + fmt(rows[0].m) + ' ו-' + fmt(rows[1].m)) : 'הנתונים: ' + iso(A.map(fmt).join(', ')),
        on: () => rows.forEach((r) => { on(r.name); r.dots.forEach((d) => on(d)); }) },
      { say: B ? 'הקו המקווקו הוא הממוצע של כל קבוצה' : 'הקו המקווקו הוא הממוצע: ' + fmt(rows[0].m), on: () => rows.forEach((r) => on(r.mk)) },
      { say: B ? 'ב' + names[0] + ' הערכים ' + (rows[0].sd <= rows[1].sd ? 'קרובים לממוצע' : 'רחוקים מהממוצע') : 'כמה רחוק כל ערך מהממוצע?', on: () => rows[0].arms.forEach((a) => on(a)) },
      B && { say: 'וב' + names[1] + ' הם ' + (rows[1].sd >= rows[0].sd ? 'הרבה יותר רחוקים' : 'קרובים יותר'), on: () => rows[1].arms.forEach((a) => on(a)) },
      { say: 'סטיית התקן (σ) היא המרחק הטיפוסי מהממוצע: ' + rows.map((r, k) => (B ? names[k] + ' ' : '') + nf(r.sd, 1)).join(', '),
        on: () => { rows.forEach((r) => { on(r.band); on(r.bandL); }); tl.forEach((e) => on(e)); } },
    ];
    return play(f, steps, reset);
  };

  // the normal curve draws itself; 68% and 95% fill in; then one score: its z and its percentile
  ANIMS.normal = (s) => {
    const m0 = numOf(s, ['mean', 'mu', 'average', 'avg', 'm']), s0 = numOf(s, ['sd', 'std', 'sigma', 'stdev', 'stddev', 'standard_deviation']);
    const mu = m0 != null ? m0 : 75, sd = Math.max(.1, s0 != null ? Math.abs(s0) : 10), x = numOf(s, ['x', 'score', 'value', 'point', 'grade']);
    const f = animShell(s, 'ההתפלגות הנורמלית', false, m0 == null || s0 == null), H = 262, svg = newSvg(f, H, 'עקומה נורמלית');
    const W = 440, pad = 22, base = 176, lo = mu - 3.5 * sd, hi = mu + 3.5 * sd;
    const X = (v) => pad + (v - lo) / (hi - lo) * (W - 2 * pad), Y = (v) => base - phi((v - mu) / sd) / phi(0) * 138;
    const area = (a, b, cls) => { let d = 'M' + X(a).toFixed(1) + ',' + base; for (let k = 0; k <= 60; k++) { const v = a + (b - a) * k / 60; d += 'L' + X(v).toFixed(1) + ',' + Y(v).toFixed(1); } return hid(svgEl('path', { d: d + 'L' + X(b).toFixed(1) + ',' + base + 'Z', class: cls }, svg)); };
    const a3 = area(mu - 3 * sd, mu + 3 * sd, 'an-area3'), a2 = area(mu - 2 * sd, mu + 2 * sd, 'an-area2'), a1 = area(mu - sd, mu + sd, 'an-area1'), ax = x != null ? area(lo, clamp(x, lo, hi), 'an-areax') : null;
    let cd = ''; for (let k = 0; k <= 120; k++) { const v = lo + (hi - lo) * k / 120; cd += (k ? 'L' : 'M') + X(v).toFixed(1) + ',' + Y(v).toFixed(1); }
    const curve = hid(svgEl('path', { d: cd, class: 'sim-curve a-dr', pathLength: 1 }, svg));
    svgEl('line', { x1: pad, x2: W - pad, y1: base, y2: base, class: 'sim-axis' }, svg);
    [-2, -1, 0, 1, 2].forEach((k) => { svgEl('line', { x1: X(mu + k * sd), x2: X(mu + k * sd), y1: base, y2: base + 4, class: 'sim-axis' }, svg); label(svg, X(mu + k * sd), base + 18, fmt(mu + k * sd), 'an-tick'); });
    const mline = hid(svgEl('line', { x1: X(mu), x2: X(mu), y1: Y(mu) - 6, y2: base, class: 'sim-mean' }, svg));
    const br = (k, y, t, c) => { const g = hid(svgEl('g', {}, svg)); svgEl('path', { d: 'M' + X(mu - k * sd) + ',' + (y - 6) + 'V' + y + 'H' + X(mu + k * sd) + 'V' + (y - 6), class: 'an-br ' + c }, g); label(g, X(mu), y + 16, t, 'an-lab ' + c); return g; };
    const b1 = br(1, 206, '68%', 'bl'), b2 = br(2, 238, '95%', 'gr');
    let xl = null, xt = null, z = 0, pct = 0;
    if (x != null) {
      z = (x - mu) / sd; pct = cdf(z) * 100;
      xl = hid(svgEl('line', { x1: X(clamp(x, lo, hi)), x2: X(clamp(x, lo, hi)), y1: 20, y2: base, class: 'an-xl' }, svg));
      xt = hid(label(svg, clamp(X(x), 50, W - 50), 14, (s.unit ? s.unit + ' ' : '') + fmt(x), 'an-lab ink'));
    }
    const rng = (k) => fmt(mu - k * sd) + '–' + fmt(mu + k * sd);
    const tl = tiles(f, [{ v: '68.3%', l: 'סטיית תקן אחת', s: rng(1), c: 'bl' }, { v: '95.4%', l: 'שתי סטיות תקן', s: rng(2), c: 'gr' }, { v: '99.7%', l: 'שלוש סטיות תקן', s: rng(3), c: 'or' }]
      .concat(x != null ? [{ v: 'z = ' + nf(z, 2), l: 'ציון התקן של ' + fmt(x) + ', אחוזון ' + nf(pct, 0), c: 'ink' }] : []));
    // touch or hover anywhere on the curve: the value there, and how many are below it
    const hv = svgEl('g', { class: 'an-hover' }, svg), hl = svgEl('line', { y1: 24, y2: base, class: 'an-hl' }, hv), hd = svgEl('circle', { r: 5.5, class: 'an-hd' }, hv), ht = label(hv, 0, 16, '', 'an-lab ink');
    const hover = (e) => {
      const v = clamp(lo + (svgX(svg, e) - pad) / (W - 2 * pad) * (hi - lo), lo, hi), xv = X(v);
      hl.setAttribute('x1', xv); hl.setAttribute('x2', xv); hd.setAttribute('cx', xv); hd.setAttribute('cy', Y(v));
      ht.setAttribute('x', clamp(xv, 74, W - 74)); ht.textContent = fmt(round(v, sd >= 5 ? 0 : 1)) + ': ' + nf(cdf((v - mu) / sd) * 100, 0) + '% מתחת';
      hv.classList.add('on');
    };
    svg.addEventListener('pointermove', hover); svg.addEventListener('pointerdown', hover);
    svg.addEventListener('pointerleave', () => hv.classList.remove('on'));
    const reset = () => { [curve, mline, a1, a2, a3, ax, b1, b2, xl, xt].forEach((e) => on(e, false)); tl.forEach((e) => on(e, false)); };
    const steps = [
      { say: 'רוב הערכים מתרכזים סביב הממוצע, ' + fmt(mu) + ', וככל שמתרחקים ממנו יש פחות', on: () => { on(curve); on(mline); } },
      { say: 'בטווח של סטיית תקן אחת לכל צד, ' + iso(rng(1)) + ', נמצאים כ-68% מהערכים', on: () => { on(a1); on(b1); on(tl[0]); } },
      { say: 'ובטווח של שתי סטיות תקן, ' + iso(rng(2)) + ', כ-95%', on: () => { on(a2); on(b2); on(tl[1]); } },
      { say: 'ובשלוש סטיות תקן, ' + iso(rng(3)) + ', כמעט כולם: 99.7%', on: () => { on(a3); on(tl[2]); } },
    ];
    if (x != null) {
      steps.push({ say: 'ציון התקן של ' + fmt(x) + ': ' + iso('z = (' + fmt(x) + ' − ' + fmt(mu) + ') ÷ ' + fmt(sd) + ' = ' + nf(z, 2)), on: () => { on(a1, false); on(a2, false); on(a3, false); on(xl); on(xt); on(tl[3]); } });
      steps.push({ say: z >= 0 ? 'כלומר ' + fmt(x) + ' גבוה מכ-' + nf(pct, 0) + '% מהערכים' : 'כלומר ' + fmt(x) + ' נמוך מכ-' + nf(100 - pct, 0) + '% מהערכים', on: () => { on(a1, false); on(a2, false); on(a3, false); on(ax); } });
    }
    return play(f, steps, reset);
  };

  // correlation: the points appear, the trend line draws, r is read out
  ANIMS.correlation = (s) => {
    const P0 = pick(s, ['points', 'data', 'pairs']);
    let pts = (Array.isArray(P0) ? P0 : []).map((p) => (Array.isArray(p) ? [num(p[0]), num(p[1])] : p && typeof p === 'object' ? [num(p.x), num(p.y)] : [null, null])).filter((p) => p[0] != null && p[1] != null).slice(0, 40);
    const r0 = numOf(s, ['r', 'correlation', 'coef', 'rho', 'value']), demo = pts.length < 3 && r0 == null;
    let r;
    const pear = (P) => { const mx = meanOf(P.map((p) => p[0])), my = meanOf(P.map((p) => p[1])); let a = 0, b = 0, c = 0; P.forEach(([u, v]) => { a += (u - mx) * (v - my); b += (u - mx) ** 2; c += (v - my) ** 2; }); return b && c ? a / Math.sqrt(b * c) : 0; };
    if (pts.length >= 3) r = pear(pts);
    else {
      r = r0 != null ? clamp(r0, -1, 1) : .7;
      let seed = 11; const rnd = () => { seed = (seed * 16807) % 2147483647; return seed / 2147483647; };
      const g = () => Math.sqrt(-2 * Math.log(Math.max(1e-9, rnd()))) * Math.cos(2 * Math.PI * rnd());
      pts = Array.from({ length: 18 }, () => { const a = g(), b = g(); return [a, r * a + Math.sqrt(Math.max(0, 1 - r * r)) * b]; });
    }
    const xs = pts.map((p) => p[0]), ys = pts.map((p) => p[1]), mx = meanOf(xs), my = meanOf(ys);
    const slope = pts.reduce((a, [u, v]) => a + (u - mx) * (v - my), 0) / (pts.reduce((a, [u]) => a + (u - mx) ** 2, 0) || 1);
    const xn = String(s.x || s.xLabel || 'שעות למידה'), yn = String(s.y || s.yLabel || 'ציון');
    const f = animShell(s, 'מתאם: ' + xn + ' ו' + yn, false, demo), H = 250, svg = newSvg(f, H, 'תרשים פיזור');
    const W = 440, pad = 34, x0 = Math.min(...xs), x1 = Math.max(...xs), y0 = Math.min(...ys), y1 = Math.max(...ys);
    const X = (v) => pad + (v - x0) / ((x1 - x0) || 1) * (W - 2 * pad), Y = (v) => H - pad - (v - y0) / ((y1 - y0) || 1) * (H - 2 * pad - 20);
    svgEl('line', { x1: pad - 10, x2: W - pad + 10, y1: H - pad + 10, y2: H - pad + 10, class: 'sim-axis' }, svg);
    svgEl('line', { x1: pad - 10, x2: pad - 10, y1: 18, y2: H - pad + 10, class: 'sim-axis' }, svg);
    label(svg, W / 2, H - 6, xn + ' ←', 'an-tick');
    const yl = label(svg, 0, 0, yn + ' ←', 'an-tick'); yl.setAttribute('transform', 'translate(12 ' + (H / 2) + ') rotate(-90)');
    const dots = pts.map((p, k) => { const c = hid(svgEl('circle', { cx: X(p[0]), cy: Y(p[1]), r: 7, class: 'an-pt' }, svg)); c.style.transitionDelay = k * 25 + 'ms'; return c; });
    const fit = hid(svgEl('line', { x1: X(x0), y1: Y(my + slope * (x0 - mx)), x2: X(x1), y2: Y(my + slope * (x1 - mx)), class: 'sim-fit a-dr', pathLength: 1 }, svg));
    const a = Math.abs(r), word = a < .1 ? 'כמעט אין קשר' : (a < .4 ? 'קשר חלש' : a < .7 ? 'קשר בינוני' : 'קשר חזק') + (r > 0 ? ' וחיובי' : ' ושלילי');
    const rl = hid(label(svg, W / 2, 16, 'r = ' + nf(r, 2), 'an-lab bl'));
    const tl = tiles(f, [{ v: 'r = ' + nf(r, 2), l: 'מקדם המתאם', c: 'bl' }, { v: word.replace(/^קשר /, ''), l: 'עוצמה וכיוון', c: 'gr' }, { v: String(pts.length), l: 'נקודות', c: 'ink' }]);
    dots.forEach((c, k) => { if (!demo && pts.length >= 3) svgEl('title', {}, c).textContent = xn + ' ' + fmt(pts[k][0]) + ', ' + yn + ' ' + fmt(pts[k][1]); });
    const reset = () => { [fit, rl].concat(dots).forEach((e) => on(e, false)); tl.forEach((e) => on(e, false)); };
    const steps = [
      { say: 'כל נקודה היא ' + (s.unitName ? String(s.unitName) : 'סטודנט אחד') + ': ' + xn + ' מול ' + yn, on: () => { dots.forEach((d) => on(d)); on(tl[2]); } },
      { say: a < .1 ? 'הנקודות מפוזרות בלי כיוון ברור' : 'כש' + xn + ' עולה, ' + yn + (r > 0 ? ' נוטה לעלות' : ' נוטה לרדת'), on: () => { on(fit); on(tl[1]); } },
      { say: 'מקדם המתאם ' + iso('r = ' + nf(r, 2)) + ': ' + word, on: () => { on(rl); on(tl[0]); } },
      { say: 'וזהירות: מתאם הוא לא סיבתיות. ייתכן שמשהו שלישי משפיע על שניהם', on: () => {} },
    ];
    return play(f, steps, reset);
  };

  // a small sample misleads, a big one settles: coin flips after 10, 100 and 1,000
  ANIMS.sample = (s) => {
    let p0 = numOf(s, ['p', 'prob', 'probability', 'chance', 'rate', 'percent']); if (p0 != null && p0 > 1) p0 /= 100; // "50" means 50%
    const p = p0 != null ? clamp(p0, .05, .95) : .5;
    let flips = null;
    for (let seed = 3; seed < 400 && !flips; seed++) { // a run whose first 10 clearly miss and whose 1,000 land close
      let x = seed; const rnd = () => { x = (x * 16807) % 2147483647; return x / 2147483647; };
      const t = Array.from({ length: 1000 }, () => (rnd() < p ? 1 : 0)), sum = (n) => t.slice(0, n).reduce((a, b) => a + b, 0) / n;
      if (Math.abs(sum(10) - p) >= .2 && Math.abs(sum(100) - p) <= .07 && Math.abs(sum(1000) - p) <= .015) flips = t;
    }
    flips = flips || Array.from({ length: 1000 }, (v, k) => (k % 2 ? 1 : 0));
    const rate = (n) => flips.slice(0, n).reduce((a, b) => a + b, 0) / n;
    const f = animShell(s, 'למה מדגם קטן מטעה'), H = 230, svg = newSvg(f, H, 'השיעור לאורך ההטלות');
    const W = 440, pad = 40, X = (n) => pad + Math.log10(n) / 3 * (W - pad - 16), Y = (v) => H - 34 - v * (H - 64);
    [0, .5, 1].forEach((v) => { svgEl('line', { x1: pad, x2: W - 16, y1: Y(v), y2: Y(v), class: 'sim-grid' }, svg); label(svg, pad - 18, Y(v) + 4, v * 100 + '%', 'an-tick'); });
    [1, 10, 100, 1000].forEach((n) => label(svg, X(n), H - 12, n.toLocaleString('he-IL'), 'an-tick'));
    const truth = hid(svgEl('line', { x1: pad, x2: W - 16, y1: Y(p), y2: Y(p), class: 'sim-mean' }, svg));
    const seg = (a, b) => { let d = '', h = flips.slice(0, a - 1).reduce((x, y) => x + y, 0); for (let n = a; n <= b; n++) { h += flips[n - 1]; d += (n === a ? 'M' : 'L') + X(n).toFixed(1) + ',' + Y(h / n).toFixed(1); } return hid(svgEl('path', { d, class: 'sim-curve a-dr', pathLength: 1 }, svg)); };
    const s1 = seg(1, 10), s2 = seg(10, 100), s3 = seg(100, 1000);
    const mark = (n) => { const g = hid(svgEl('g', {}, svg)); svgEl('circle', { cx: X(n), cy: Y(rate(n)), r: 6, class: 'an-pt or' }, g); label(g, X(n), Y(rate(n)) - 12, nf(rate(n) * 100, 0) + '%', 'an-lab or'); return g; };
    const m1 = mark(10), m2 = mark(100), m3 = mark(1000);
    const tl = tiles(f, [{ v: nf(rate(10) * 100, 0) + '%', l: 'אחרי 10 הטלות', c: 'or' }, { v: nf(rate(100) * 100, 0) + '%', l: 'אחרי 100', c: 'gr' }, { v: nf(rate(1000) * 100, 1) + '%', l: 'אחרי 1,000 (האמת: ' + nf(p * 100, 0) + '%)', c: 'bl' }]);
    const reset = () => { [truth, s1, s2, s3, m1, m2, m3].forEach((e) => on(e, false)); tl.forEach((e) => on(e, false)); };
    const steps = [
      { say: 'מטילים מטבע. הסיכוי האמיתי לעץ: ' + nf(p * 100, 0) + '% (הקו המקווקו)', on: () => on(truth) },
      { say: 'אחרי 10 הטלות יצא ' + nf(rate(10) * 100, 0) + '% עץ: מדגם קטן קופץ ומטעה', on: () => { on(s1); on(m1); on(tl[0]); } },
      { say: 'אחרי 100 הטלות: ' + nf(rate(100) * 100, 0) + '%', on: () => { on(s2); on(m2); on(tl[1]); } },
      { say: 'ואחרי 1,000: ' + nf(rate(1000) * 100, 1) + '%. ככל שהמדגם גדול יותר, התוצאה קרובה יותר לאמת', on: () => { on(s3); on(m3); on(tl[2]); } },
    ];
    return play(f, steps, reset);
  };
  ANIMS.coins = ANIMS.sample;

  // percent: a grid of 100 squares fills up; a target shows what is missing
  ANIMS.percent = (s) => {
    const part = numOf(s, ['part', 'count', 'n', 'have']), whole = numOf(s, ['whole', 'total', 'of', 'out_of']);
    let v = numOf(s, ['value', 'percent', 'pct', 'percentage', 'p', 'v']); if (v != null && v > 0 && v < 1 && String(pick(s, ['value', 'percent', 'pct', 'percentage', 'p', 'v'])).indexOf('%') < 0 && v !== Math.round(v)) v *= 100; // 0.4 means 40%
    if (v == null && part != null && whole) v = part / whole * 100;
    const demo = v == null;
    v = clamp(demo ? 70 : v, 0, 100);
    const tg = numOf(s, ['target', 'goal', 'required', 'min']), t = tg != null ? clamp(tg, 0, 100) : null, lab = s.label ? String(s.label) : '';
    const f = animShell(s, lab || 'אחוזים: חלק מתוך 100', false, demo), H = 220, svg = newSvg(f, H, 'רשת של 100 ריבועים');
    const cell = 18, gap = 3, gx = 440 - 24 - 10 * (cell + gap), gy = 6;
    const sq = []; // filled from the top right, row by row (the way Hebrew is read)
    for (let k = 0; k < 100; k++) { const r = Math.floor(k / 10), c = k % 10; const e = svgEl('rect', { x: gx + (9 - c) * (cell + gap), y: gy + r * (cell + gap), width: cell, height: cell, rx: 4, class: 'an-sq' }, svg); e.style.transitionDelay = k * 8 + 'ms'; sq.push(e); }
    const big = hid(label(svg, (gx - 10) / 2, 100, nf(v, v % 1 ? 1 : 0) + '%', 'an-big'));
    const sub = hid(label(svg, (gx - 10) / 2, 128, lab || (part != null && whole ? fmt(part) + ' מתוך ' + fmt(whole) : ''), 'an-lab ink'));
    const tl = t != null ? hid(label(svg, (gx - 10) / 2, 160, 'יעד ' + fmt(t) + '%', 'an-lab or')) : null;
    const reset = () => { sq.forEach((e) => e.classList.remove('fill', 'gap')); [big, sub, tl].forEach((e) => on(e, false)); };
    const n = Math.round(v), tn = t != null ? Math.round(t) : null;
    const steps = [
      { say: 'כל ריבוע הוא 1%. מאה ריבועים הם הכול', on: () => sq.forEach((e) => e.classList.add('show')) },
      { say: (lab ? lab + ': ' : '') + nf(v, v % 1 ? 1 : 0) + '%' + (part != null && whole ? ', כלומר ' + fmt(part) + ' מתוך ' + fmt(whole) : '') + ' (' + n + ' ריבועים)', on: () => { sq.forEach((e, k) => { if (k < n) e.classList.add('fill'); }); on(big); on(sub); } },
      tn != null && { say: tn > n ? 'היעד הוא ' + fmt(t) + '%: חסרים עוד ' + fmt(Math.round((t - v) * 10) / 10) + '% (הריבועים המסומנים)' : 'היעד, ' + fmt(t) + '%, כבר הושג', on: () => { sq.forEach((e, k) => { if (k >= n && k < tn) e.classList.add('gap'); }); on(tl); } },
    ];
    sq.forEach((e) => e.classList.add('show'));
    return play(f, steps, () => { reset(); sq.forEach((e) => e.classList.remove('show')); });
  };

  /* --- text pieces (HTML: wraps and stays readable on a phone) --- */
  const ltr = (s) => (/[֐-׿]/.test(s) ? '' : ' dir="ltr"');
  // a structure built piece by piece, like a puzzle snapping together (a paragraph, a paper, an argument)
  ANIMS.build = (s) => {
    const parts = strs(s.parts || s.items || s.steps, { t: ['t', 'title', 'name', 'h'], d: ['d', 'text', 'desc', 'body'], say: ['say'] }).slice(0, 6);
    if (parts.length < 2) return null;
    const f = animShell(s, 'בונים את זה חלק אחרי חלק', true), st = f.querySelector('.an-stage');
    st.innerHTML = '<div class="an-build">' + parts.map((p, k) => '<div class="an-pc a-h" style="--k:' + k + '"><i>' + (k + 1) + '</i><div><b' + ltr(p.t) + '>' + txt(p.t) + '</b>' + (p.d ? '<span' + ltr(p.d) + '>' + txt(p.d) + '</span>' : '') + '</div></div>').join('') + '</div>';
    const pcs = st.querySelectorAll('.an-pc'), wrapEl = st.querySelector('.an-build');
    const reset = () => { pcs.forEach((e) => on(e, false)); wrapEl.classList.remove('done'); };
    const steps = parts.map((p, k) => ({ say: p.say || (p.d ? p.t + ': ' + p.d : p.t), on: () => on(pcs[k]) }));
    steps.push({ say: s.end ? String(s.end) : 'וזה המבנה השלם: כל חלק נשען על הקודם', on: () => { pcs.forEach((e) => on(e)); wrapEl.classList.add('done'); } });
    return play(f, steps, reset);
  };
  ANIMS.structure = ANIMS.build; ANIMS.puzzle = ANIMS.build;
  // a process that moves from stage to stage: a token travels down the path
  ANIMS.flow = (s) => {
    const items = strs(s.steps || s.items || s.parts, { t: ['t', 'title', 'name'], d: ['d', 'text', 'desc'], say: ['say'] }).slice(0, 7);
    if (items.length < 2) return null;
    const f = animShell(s, 'שלב אחרי שלב', true), st = f.querySelector('.an-stage');
    st.innerHTML = '<div class="an-flow"><span class="an-rail"><i class="an-fill"></i></span><span class="an-tok"></span>' + items.map((p, k) => '<div class="an-fs a-h"><i>' + (k + 1) + '</i><div><b' + ltr(p.t) + '>' + txt(p.t) + '</b>' + (p.d ? '<span' + ltr(p.d) + '>' + txt(p.d) + '</span>' : '') + '</div></div>').join('') + '</div>';
    const fs = st.querySelectorAll('.an-fs'), tok = st.querySelector('.an-tok'), fill = st.querySelector('.an-fill');
    const place = (k) => { const e = fs[k]; tok.style.transform = 'translateY(' + (e.offsetTop + 13) + 'px)'; fill.style.height = (e.offsetTop + 20) + 'px'; };
    const reset = () => { fs.forEach((e) => { on(e, false); e.classList.remove('now'); }); tok.style.opacity = 0; place(0); fill.style.height = '0px'; };
    const steps = items.map((p, k) => ({ say: p.say || (p.d ? p.t + ': ' + p.d : p.t), on: () => { fs.forEach((e) => e.classList.remove('now')); on(fs[k]); fs[k].classList.add('now'); tok.style.opacity = 1; place(k); } }));
    return play(f, steps, reset);
  };
  ANIMS.process = ANIMS.flow; ANIMS.steps = ANIMS.flow;
  // a cycle that comes back to its start
  ANIMS.cycle = (s) => {
    const items = strs(s.items || s.steps || s.parts, { t: ['t', 'title', 'name'], d: ['d', 'text', 'desc'], say: ['say'] }).slice(0, 6);
    if (items.length < 3) return null;
    const f = animShell(s, 'מעגל שחוזר על עצמו'), n = items.length, H = 300, svg = newSvg(f, H, 'מעגל');
    const cx = 220, cy = 150, R = 112, ang = (k) => -Math.PI / 2 + k * 2 * Math.PI / n, P = (k, r) => [cx + (r || R) * Math.cos(ang(k)), cy + (r || R) * Math.sin(ang(k))];
    const ring = hid(svgEl('circle', { cx, cy, r: R, class: 'an-ring a-dr', pathLength: 1, transform: 'rotate(-90 ' + cx + ' ' + cy + ')' }, svg));
    const nodes = items.map((p, k) => {
      const [x, y] = P(k), g = svgEl('g', { class: 'a-h an-node' }, svg), wd = Math.min(170, 30 + p.t.length * 9.6);
      svgEl('rect', { x: x - wd / 2, y: y - 20, width: wd, height: 40, rx: 20 }, g); label(g, x, y + 6, p.t.length > 17 ? p.t.slice(0, 16) + '…' : p.t, 'an-nt');
      return g;
    });
    // the token travels the ring between the stages (drawn on top, so a stage never hides it)
    const tok = svgEl('g', { class: 'a-h an-orbit' }, svg); svgEl('circle', { cx, cy: cy - R, r: 8, class: 'an-pt or' }, tok); tok.style.transformOrigin = cx + 'px ' + cy + 'px';
    const reset = () => { [ring, tok].concat(nodes).forEach((e) => on(e, false)); nodes.forEach((e) => e.classList.remove('now')); tok.classList.remove('spin'); tok.style.transform = 'rotate(' + (180 / n) + 'deg)'; };
    const steps = items.map((p, k) => ({ say: p.say || (p.d ? p.t + ': ' + p.d : p.t), on: () => { on(ring); on(tok); nodes.forEach((e) => e.classList.remove('now')); on(nodes[k]); nodes[k].classList.add('now'); tok.style.transform = 'rotate(' + ((k + .5) * 360 / n) + 'deg)'; } }));
    steps.push({ say: s.end ? String(s.end) : 'ומשם חוזרים להתחלה, והמעגל ממשיך', on: () => { on(ring); on(tok); nodes.forEach((e) => on(e)); tok.classList.add('spin'); } });
    return play(f, steps, reset);
  };
  // before → after: a phrasing is crossed out and rewritten (everyday → academic, quote → paraphrase, a mistake → fixed)
  ANIMS.transform = (s) => {
    const pairs = (Array.isArray(s.pairs) ? s.pairs : Array.isArray(s.items) ? s.items : Array.isArray(s.examples) ? s.examples : [])
      .map((p) => (Array.isArray(p) ? { from: String(p[0] || ''), to: String(p[1] || ''), why: String(p[2] || '') } // ["before", "after", "why"]
        : p && typeof p === 'object' ? { from: String(p.from || p.before || p.a || p.wrong || p.informal || ''), to: String(p.to || p.after || p.b || p.right || p.formal || ''), why: String(p.why || p.say || p.note || p.reason || '') } : null))
      .filter((p) => p && p.from && p.to).slice(0, 4);
    if (!pairs.length) return null;
    const f = animShell(s, 'לפני ואחרי', true), st = f.querySelector('.an-stage');
    const heads = Array.isArray(s.cols) && s.cols.length === 2 ? s.cols.map(String) : ['במקום', 'כותבים'];
    st.innerHTML = '<div class="an-tf"><div class="an-tfh"><span>' + txt(heads[0]) + '</span><span></span><span>' + txt(heads[1]) + '</span></div>' + pairs.map((p) => '<div class="an-tfr"><div class="an-from a-h"' + ltr(p.from) + '><s>' + txt(p.from) + '</s></div><div class="an-arr a-h">' + icon('arrowL') + '</div><div class="an-to a-h"' + ltr(p.to) + '>' + txt(p.to) + '</div></div>').join('') + '</div>';
    const rows = [...st.querySelectorAll('.an-tfr')];
    const reset = () => rows.forEach((r) => { r.querySelectorAll('.a-h').forEach((e) => on(e, false)); r.classList.remove('cross'); });
    const steps = [];
    pairs.forEach((p, k) => {
      steps.push({ say: (k ? 'ועוד אחד: ' : 'במקום ') + quote(p.from), on: () => on(rows[k].querySelector('.an-from')) });
      steps.push({ say: (p.why ? p.why + ': ' : 'כותבים: ') + quote(p.to), on: () => { rows[k].classList.add('cross'); on(rows[k].querySelector('.an-arr')); on(rows[k].querySelector('.an-to')); } });
    });
    return play(f, steps, reset);
  };
  ANIMS['before-after'] = ANIMS.transform;
  // a sentence whose parts light up one by one, each with its role (linking words, the main idea, parts of a sentence)
  ANIMS.highlight = (s) => {
    // a mark is found whatever its case or the punctuation around it ("however" in "…; However, …"); one that is not there is skipped, not the whole drawing
    const text = String(s.text || s.sentence || s.paragraph || ''), low = text.toLowerCase();
    const marks = (Array.isArray(s.marks) ? s.marks : Array.isArray(s.parts) ? s.parts : []).map((m) => (typeof m === 'string' ? { t: m } : m))
      .map((m) => {
        if (!m || typeof m !== 'object') return null;
        const want = String(m.t || m.text || m.word || m.phrase || '').trim().replace(/^[\s"'“”.,;:!?]+|[\s"'“”.,;:!?]+$/g, '');
        const i = want ? low.indexOf(want.toLowerCase()) : -1;
        return i < 0 ? null : { t: text.slice(i, i + want.length), i, label: String(m.label || m.role || m.tag || ''), say: String(m.say || m.why || m.note || '') };
      }).filter(Boolean).slice(0, 6);
    if (!text || !marks.length) return null;
    const f = animShell(s, 'מה כל חלק עושה', true), st = f.querySelector('.an-stage');
    let html = '', pos = 0; const spots = marks.map((m, k) => ({ k, i: m.i, m })).sort((a, b) => a.i - b.i);
    spots.forEach((x) => { if (x.i < pos) return; html += esc(text.slice(pos, x.i)) + '<mark class="an-mk" data-k="' + x.k + '">' + esc(x.m.t) + '<sup>' + (x.k + 1) + '</sup></mark>'; pos = x.i + x.m.t.length; });
    html += esc(text.slice(pos));
    st.innerHTML = '<p class="an-sent"' + ltr(text) + '>' + html + '</p><div class="an-tags">' + marks.map((m, k) => '<span class="an-tag a-h" data-k="' + k + '"><i>' + (k + 1) + '</i>' + (m.label ? txt(m.label) : '') + ' <bdi>' + esc(m.t) + '</bdi></span>').join('') + '</div>';
    const mk = (k) => st.querySelector('.an-mk[data-k="' + k + '"]'), tg = (k) => st.querySelector('.an-tag[data-k="' + k + '"]');
    const reset = () => marks.forEach((m, k) => { mk(k) && mk(k).classList.remove('on', 'now'); on(tg(k), false); });
    const steps = [{ say: s.intro ? String(s.intro) : 'קוראים את המשפט', on: () => {} }].concat(marks.map((m, k) => ({ say: m.say || ((m.label ? m.label + ': ' : '') + quote(m.t)), on: () => { st.querySelectorAll('.an-mk.now').forEach((e) => e.classList.remove('now')); if (mk(k)) mk(k).classList.add('on', 'now'); on(tg(k)); } })));
    return play(f, steps, reset);
  };
  ANIMS.sentence = ANIMS.highlight;
  // a word comes apart into its pieces, each with its meaning, then clicks back together
  ANIMS.word = (s) => {
    const word = String(s.word || ''), parts = (Array.isArray(s.parts) ? s.parts : []).map((p) => (typeof p === 'string' ? { p, m: '' } : p && { p: String(p.p || p.part || p.t || ''), m: String(p.m || p.meaning || p.d || '') })).filter((p) => p && p.p).slice(0, 5);
    if (!word || parts.length < 2) return null;
    const f = animShell(s, 'מפרקים את המילה', true), st = f.querySelector('.an-stage');
    st.innerHTML = '<div class="an-word"' + ltr(word) + '>' + parts.map((p, k) => '<span class="an-wp" style="--k:' + k + '"><b>' + esc(p.p) + '</b><em class="a-h" dir="rtl">' + (p.m ? txt(p.m) : '') + '</em></span>').join('') + '</div>' + (s.meaning ? '<p class="an-wm a-h">' + txt(word + ' = ' + s.meaning) + '</p>' : '');
    const w = st.querySelector('.an-word'), ems = st.querySelectorAll('.an-wp em'), wm = st.querySelector('.an-wm');
    const reset = () => { w.classList.remove('apart'); ems.forEach((e) => on(e, false)); on(wm, false); };
    const steps = [{ say: 'המילה: ' + word, on: () => {} }, { say: 'מפרקים אותה לחלקים', on: () => w.classList.add('apart') }]
      .concat(parts.map((p, k) => ({ say: p.p + (p.m ? ' = ' + p.m : ''), on: () => { w.classList.add('apart'); on(ems[k]); } })));
    if (s.meaning) steps.push({ say: 'וביחד: ' + word + ' = ' + s.meaning, on: () => { ems.forEach((e) => on(e)); w.classList.remove('apart'); on(wm); } });
    return play(f, steps, reset);
  };
  function animate(host, s) {
    const fn = ANIMS[String(s.name || s.anim || s.kind || '').toLowerCase()];
    if (!fn) { const sm = SIMS[String(s.name || '').toLowerCase()]; return sm ? sim(host, s) : false; } // a sim name given as an animation
    const f = fn(s); if (!f) return false;
    host.appendChild(f); return f;
  }

  /* ---------------- explainer video: scenes with animated visuals, subtitles and (when the browser has a Hebrew voice) narration ----------------
     Like NotebookLM's video overviews, but drawn live from a small script the model writes:
     {"type":"video","title":"…","scenes":[{"t":"…","say":"…","show":{"big"|"list"|"bars"|"dots"|"formula"|"flow"|"vs"|"emoji"|"viz": …}}]} */
  const PLAY = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 5.5v13l11-6.5z" fill="currentColor"/></svg>';
  const PAUSE = '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="6.5" y="5" width="4" height="14" rx="1.2" fill="currentColor"/><rect x="13.5" y="5" width="4" height="14" rx="1.2" fill="currentColor"/></svg>';
  function heVoice() {
    if (!('speechSynthesis' in window)) return null;
    const vs = speechSynthesis.getVoices() || [];
    return vs.find((v) => /^he/i.test(v.lang) && /natural|online|neural/i.test(v.name)) || vs.find((v) => /^he/i.test(v.lang)) || null;
  }
  if ('speechSynthesis' in window) { try { speechSynthesis.getVoices(); speechSynthesis.addEventListener('voiceschanged', () => document.dispatchEvent(new CustomEvent('vz:voices'))); } catch (e) { /* no voices */ } }
  const words = (s) => String(s || '').trim().split(/\s+/).filter(Boolean).length;
  function sceneHTML(sc) {
    const sh = sc.show || {};
    let body = '';
    if (sh.big != null) body = '<div class="vd-big"><b data-count="' + esc(sh.big) + '">' + txt(sh.big) + '</b>' + (sh.label ? '<span>' + txt(sh.label) + '</span>' : '') + (sh.sub ? '<small>' + txt(sh.sub) + '</small>' : '') + '</div>';
    else if (Array.isArray(sh.list)) body = '<ul class="vd-list">' + sh.list.slice(0, 5).map((x, i) => '<li style="--i:' + i + '">' + txt(x) + '</li>').join('') + '</ul>';
    else if (sh.bars && Array.isArray(sh.bars.values)) {
      const vals = sh.bars.values.map(num).slice(0, 8), mx = Math.max(1, ...vals.map((v) => Math.abs(v || 0)));
      body = '<div class="vd-bars2" dir="ltr">' + vals.map((v, i) => '<div class="vd-b' + (sh.bars.highlight === i ? ' hi' : '') + '" style="--h:' + Math.max(3, Math.abs(v || 0) / mx * 100).toFixed(1) + '%;--i:' + i + '"><em>' + nf(v, 1) + (sh.bars.unit || '') + '</em><i></i><span>' + txt((sh.bars.labels || [])[i] || '') + '</span></div>').join('') + '</div>';
    } else if (sh.dots && Array.isArray(sh.dots.values)) {
      const vals = sh.dots.values.map(num).filter((v) => v != null).slice(0, 14);
      const lo = Math.min(...vals), hi = Math.max(...vals), pad = (hi - lo) * .12 || 5, a = lo - pad, b = hi + pad, X = (v) => ((v - a) / (b - a) * 100).toFixed(1) + '%';
      const sorted = vals.slice().sort((p, q) => p - q), n = sorted.length, mean = vals.reduce((p, q) => p + q, 0) / n, med = n % 2 ? sorted[(n - 1) / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2;
      const marks = (sh.dots.marks || sh.dots.show || []).map(String);
      body = '<div class="vd-line" dir="ltr"><div class="vd-axis"></div>' + vals.map((v, i) => '<i class="vd-dot" style="left:' + X(v) + ';--i:' + i + '"></i>').join('') +
        (marks.includes('mean') ? '<span class="vd-mk m" style="left:' + X(mean) + ';--d:' + (vals.length * 120 + 300) + 'ms"><b>ממוצע ' + nf(mean, 1) + '</b></span>' : '') +
        (marks.includes('median') ? '<span class="vd-mk d" style="left:' + X(med) + ';--d:' + (vals.length * 120 + 800) + 'ms"><b>חציון ' + nf(med, 1) + '</b></span>' : '') +
        '<div class="vd-ticks">' + [a, (a + b) / 2, b].map((v) => '<small>' + nf(v, 0) + '</small>').join('') + '</div></div>';
    } else if (sh.formula) { // a formula in words ("ממוצע = סכום / כמות") reads right-to-left in a normal font
      const heb = HEB.test(sh.formula);
      body = '<div class="vd-formula' + (heb ? ' heb' : '') + '" dir="' + (heb ? 'rtl' : 'ltr') + '"><code data-type="' + esc(sh.formula) + '"></code>' + (sh.note ? '<p dir="rtl">' + txt(sh.note) + '</p>' : '') + '</div>';
    }
    else if (Array.isArray(sh.flow)) body = '<div class="vd-flow">' + sh.flow.slice(0, 5).map((x, i) => (i ? '<span class="vd-arrow" style="--i:' + i + '">←</span>' : '') + '<span class="vd-node" style="--i:' + i + '">' + txt(x) + '</span>').join('') + '</div>';
    else if (sh.vs) body = '<div class="vd-vs"><div class="a"><b>' + txt(sh.vs.a) + '</b><p>' + txt(sh.vs.aText || '') + '</p></div><span class="vd-vs-x">מול</span><div class="b"><b>' + txt(sh.vs.b) + '</b><p>' + txt(sh.vs.bText || '') + '</p></div></div>';
    else if (sh.emoji || sh.icon) body = '<div class="vd-hero"><span class="vd-emo">' + (sh.emoji ? esc(sh.emoji) : icon(sh.icon)) + '</span>' + (sh.text ? '<p>' + txt(sh.text) + '</p>' : '') + '</div>';
    else if (sh.viz && typeof sh.viz === 'object') body = '<div class="vd-embed" data-embed></div>';
    else body = '<div class="vd-hero"><p class="vd-say">' + txt(sc.say || sc.t || '') + '</p></div>';
    return (sc.t ? '<div class="vd-st">' + txt(sc.t) + '</div>' : '') + body;
  }
  function video(host, s, anim, opts) {
    const scenes = (s.scenes || []).slice(0, 9).map((x) => (typeof x === 'string' ? { say: x } : x)).filter((x) => x && (x.say || x.show || x.t));
    if (scenes.length < 2) return false;
    const dur = scenes.map((x) => clamp(num(x.dur) ? num(x.dur) * 1000 : words(x.say) * 430 + 1700, 3500, 13000));
    const total = dur.reduce((p, q) => p + q, 0);
    const f = shell('vz-video', '', '', { i: 'video', t: 'סרטון הסבר' });
    f.insertAdjacentHTML('beforeend',
      '<div class="vd-stage"><div class="vd-bg" aria-hidden="true"><i></i><i></i><i></i></div>' +
      '<div class="vd-prog">' + scenes.map(() => '<i><b></b></i>').join('') + '</div>' +
      '<div class="vd-scene"></div><p class="vd-cap" aria-live="polite"></p>' +
      '<button type="button" class="vd-cover"><span class="vd-play">' + PLAY + '</span><b>' + txt(s.title || 'סרטון הסבר') + '</b><small>' + scenes.length + ' סצנות · כ-' + Math.max(1, Math.round(total / 1000)) + ' שניות</small></button></div>' +
      '<div class="vd-ctl"><button type="button" data-v="prev" aria-label="הסצנה הקודמת">' + icon('chevR') + '</button><button type="button" data-v="play" class="vd-pp" aria-label="ניגון">' + PLAY + '</button>' +
      '<button type="button" data-v="next" aria-label="הסצנה הבאה">' + icon('chevL') + '</button><span class="vd-time">1 / ' + scenes.length + '</span>' +
      '<button type="button" data-v="voice" class="vd-voice" aria-pressed="true" hidden>' + icon('headphones') + '<span>קריינות</span></button></div>');
    host.appendChild(f);
    const stage = f.querySelector('.vd-stage'), box = f.querySelector('.vd-scene'), cap = f.querySelector('.vd-cap'), cover = f.querySelector('.vd-cover');
    const bars = [...f.querySelectorAll('.vd-prog i b')], pp = f.querySelector('.vd-pp'), time = f.querySelector('.vd-time'), vbtn = f.querySelector('.vd-voice');
    let i = 0, playing = false, t0 = 0, spent = 0, raf = 0, said = true, voiceOn = A_VOICE(), timers = [];
    function A_VOICE() { try { return localStorage.getItem('shachar:voice') !== 'off'; } catch (e) { return true; } }
    const showVoice = () => { vbtn.hidden = !heVoice(); vbtn.setAttribute('aria-pressed', String(voiceOn)); vbtn.classList.toggle('off', !voiceOn); };
    showVoice(); document.addEventListener('vz:voices', showVoice);
    function speak(text) {
      said = true;
      const v = voiceOn && heVoice();
      if (!v || !text) return;
      try {
        speechSynthesis.cancel();
        const u = new SpeechSynthesisUtterance(String(text).replace(/\*\*/g, ''));
        u.voice = v; u.lang = v.lang; u.rate = 1.03; said = false;
        u.onend = u.onerror = () => { said = true; };
        speechSynthesis.speak(u);
      } catch (e) { said = true; }
    }
    function animateScene() {
      const b = box.querySelector('[data-count]');
      if (b) { const to = num(b.dataset.count), raw = b.dataset.count; if (to != null && /^[\d.,\s%₪-]+$/.test(raw)) { const st = performance.now(), dec = (String(raw).split('.')[1] || '').replace(/\D/g, '').length; (function step(now) { const p = Math.min(1, (now - st) / 900), e = 1 - Math.pow(1 - p, 3); b.textContent = (to * e).toFixed(dec) + (raw.includes('%') ? '%' : ''); if (p < 1 && b.isConnected) requestAnimationFrame(step); else b.innerHTML = txt(raw); })(st); } }
      const code = box.querySelector('[data-type]');
      if (code) { const full = code.dataset.type; let k = 0; const step = () => { if (!code.isConnected) return; code.textContent = full.slice(0, ++k); if (k < full.length) timers.push(setTimeout(step, Math.max(18, 900 / full.length))); }; step(); }
      const emb = box.querySelector('[data-embed]');
      if (emb) render(emb, { k: 'viz', spec: scenes[i].show.viz }, { animate: true, ask: opts.ask });
    }
    function captions(text, ms) {
      const w = String(text || '').split(/\s+/).filter(Boolean);
      cap.innerHTML = w.map((x) => '<span>' + txt(x) + '</span> ').join('');
      const spans = [...cap.querySelectorAll('span')];
      spans.forEach((sp, k) => timers.push(setTimeout(() => sp.classList.add('on'), (k / Math.max(1, w.length)) * ms * .82)));
    }
    function go(n, play) {
      timers.forEach(clearTimeout); timers = [];
      i = clamp(n, 0, scenes.length - 1); spent = 0; t0 = performance.now();
      const sc = scenes[i];
      box.classList.remove('in'); void box.offsetWidth;
      box.innerHTML = sceneHTML(sc); box.classList.add('in');
      const hasBody = sc.show && Object.keys(sc.show).length;
      cap.hidden = !hasBody || !sc.say;
      if (hasBody && sc.say) captions(sc.say, dur[i]);
      bars.forEach((b, k) => { b.style.width = k < i ? '100%' : '0%'; });
      time.textContent = (i + 1) + ' / ' + scenes.length;
      animateScene();
      if (play !== false && playing) speak(sc.say || sc.t);
    }
    function frame(now) {
      if (!playing) return;
      const el = spent + (now - t0), p = Math.min(1, el / dur[i]);
      bars[i].style.width = (p * 100).toFixed(1) + '%';
      if (p >= 1 && said) {
        if (i < scenes.length - 1) { go(i + 1); } else { end(); return; }
      }
      raf = requestAnimationFrame(frame);
    }
    function play() {
      if (playing) return;
      document.dispatchEvent(new CustomEvent('vz:play', { detail: f }));
      playing = true; cover.hidden = true; f.classList.add('playing'); pp.innerHTML = PAUSE; pp.setAttribute('aria-label', 'השהיה');
      if (f.dataset.ended) { delete f.dataset.ended; go(0); } else { t0 = performance.now(); speak(scenes[i].say || scenes[i].t); }
      raf = requestAnimationFrame(frame);
    }
    function pause() {
      if (!playing) return;
      playing = false; spent += performance.now() - t0; cancelAnimationFrame(raf);
      f.classList.remove('playing'); pp.innerHTML = PLAY; pp.setAttribute('aria-label', 'ניגון');
      try { if (heVoice()) speechSynthesis.cancel(); } catch (e) { /* ignore */ } said = true;
    }
    function end() {
      pause(); f.dataset.ended = '1'; bars.forEach((b) => { b.style.width = '100%'; });
      cover.hidden = false; cover.classList.add('end');
      cover.innerHTML = '<span class="vd-play">' + icon('refresh') + '</span><b>לצפות שוב</b>' + (opts.ask ? '<small class="vd-q" data-v="quiz">' + icon('target') + 'בדיקה קצרה על מה שראית</small>' : '');
      document.dispatchEvent(new CustomEvent('shachar:video', { detail: { title: s.title || '' } }));
    }
    cover.addEventListener('click', (e) => {
      if (e.target.closest('[data-v="quiz"]')) { e.stopPropagation(); opts.ask('תבחן אותי בשאלה אחת על מה שראיתי בסרטון'); return; }
      play();
    });
    f.querySelector('.vd-ctl').addEventListener('click', (e) => {
      const b = e.target.closest('[data-v]'); if (!b) return;
      const k = b.dataset.v;
      if (k === 'play') { if (playing) pause(); else play(); }
      if (k === 'next' && i < scenes.length - 1) { cover.hidden = true; go(i + 1); }
      if (k === 'prev' && i > 0) { cover.hidden = true; go(i - 1); }
      if (k === 'voice') { voiceOn = !voiceOn; try { localStorage.setItem('shachar:voice', voiceOn ? 'on' : 'off'); } catch (er) { /* ignore */ } showVoice(); if (!voiceOn) { try { speechSynthesis.cancel(); } catch (er) { /* ignore */ } said = true; } }
    });
    stage.addEventListener('click', (e) => { if (!e.target.closest('.vd-cover') && !e.target.closest('button') && !e.target.closest('.vd-embed')) { if (playing) pause(); else play(); } });
    document.addEventListener('vz:play', (e) => { if (e.detail !== f) pause(); }); // one video at a time
    if ('IntersectionObserver' in window) new IntersectionObserver((en) => { if (!en[0].isIntersecting) pause(); }, { threshold: .15 }).observe(stage);
    go(0, false);
    return f;
  }

  /* ---------------- a drawing written by the model, run in a locked sandbox ---------------- */
  function html(host, code) {
    code = String(code || '').trim();
    if (code.length < 20) return false;
    const f = shell('vz-draw', '', '');
    f.insertAdjacentHTML('afterbegin', '<button type="button" class="vz-replay corner" aria-label="להריץ שוב מההתחלה">' + icon('refresh') + '</button>');
    f.querySelector('.vz-replay').addEventListener('click', () => { f.classList.add('loading'); fr.src = 'assets/viz/sandbox.html'; }); // the page asks for the code again when it is ready
    const fr = document.createElement('iframe');
    fr.setAttribute('sandbox', 'allow-scripts'); // no same-origin: it cannot read the page, the account or the chat
    fr.setAttribute('referrerpolicy', 'no-referrer');
    fr.setAttribute('loading', 'lazy');
    fr.title = 'המחשה';
    fr.src = 'assets/viz/sandbox.html';
    fr.style.height = '220px';
    f.appendChild(fr);
    f.classList.add('loading');
    host.appendChild(f);
    function onMsg(e) {
      if (e.source !== fr.contentWindow || !e.data) return;
      if (e.data.vz === 'ready') fr.contentWindow.postMessage({ vz: 'code', code, motion: !reduced() }, '*');
      if (e.data.vz === 'h') { fr.style.height = clamp(+e.data.h || 0, 80, 760) + 'px'; f.classList.remove('loading'); }
    }
    addEventListener('message', onMsg);
    return f;
  }
  /* ---------------- ready-made illustrations (drawn ahead of time: assets/illus/<name>.webp) ----------------
     The model names one ({"type":"image","name":"exam-prep"}), or the page adds one by itself when an answer
     about a known topic came without any visual (autoVisual). d: what it shows (alt text and the model's list),
     k: words that bring it up. */
  const ILLUS = {
    'stats-center': { d: 'נדנדה מאוזנת: הממוצע כנקודת האיזון של הנתונים', k: /ממוצע|חציון|שכיח|מדדי מרכז|ממוצעים/ },
    'stats-spread': { d: 'קבוצה צפופה מול קבוצה מפוזרת: פיזור וסטיית תקן', k: /סטיית תקן|סטית תקן|פיזור|שונות|טווח הנתונים/ },
    'stats-normal': { d: 'גבעה בצורת פעמון: רוב האנשים באמצע ומעטים בקצוות', k: /התפלגות נורמלית|עקומת פעמון|פעמון|ציון תקן|ציוני תקן|אחוזון/ },
    'stats-correlation': { d: 'שעות למידה ונקודות שעולות כמו מדרגות: מתאם', k: /מתאם|קורלציה|פירסון|קשר בין שני/ },
    'stats-sample': { d: 'כפית גולות מתוך צנצנת גדולה: מדגם מתוך אוכלוסייה', k: /מדגם|אוכלוסייה|מובהקות|מובהק|השערת האפס/ },
    'stats-percent': { d: 'פשטידה פרוסה ולוח של 100 ריבועים: אחוזים', k: /אחוז(?!ון)|אחוזים|חלק מתוך/ },
    'stats-probability': { d: 'מטבעות ניטלים וקוביות: הסתברות וסיכוי', k: /הסתברות|סיכוי|מטבע|קובי(יה|ות)|הגרלה/ },
    'stats-data': { d: 'סטודנטית מנתחת נתונים עם גרפים סביבה', k: /נתונים|גרף|גרפים|ניתוח|דאטה|אקסל|טבלה/ },
    'writing-structure': { d: 'בונים עבודה כמו בית: בסיס, קומה ותקרה (מבוא, גוף, סיכום)', k: /מבנה (של )?(ה)?עבודה|מבוא|סיכום של עבודה|שלד|פרקי העבודה|עבודה סמינריונית|עבודה אקדמית/ },
    'writing-paragraph': { d: 'חלקי פאזל שמתחברים לפסקה אחת שלמה', k: /פסקה|משפט נושא|טענה מרכזית|תזה|טיעון/ },
    'writing-citation': { d: 'מירכאות מעל ספרים וחוט שמחבר מקור למחברת: ציטוט ופרפרזה', k: /ציטוט|לצטט|פרפרזה|העתקה|גניבה ספרותית|פלגיאט/ },
    'writing-references': { d: 'קטלוג כרטיסיות בספרייה: הפניות ורשימת מקורות', k: /\bapa\b|הפני(ה|ות)|רשימת מקורות|ביבליוגרפיה|מקורות/i },
    'writing-style': { d: 'פתק מקומט שהופך למסמך מסודר: סגנון אקדמי', k: /סגנון אקדמי|שפה אקדמית|ניסוח|לנסח|כתיבה אקדמית/ },
    'english-linking': { d: 'איים שמחוברים בגשרים: מילות קישור', k: /מילות קישור|מילת קישור|\b(however|therefore|although|moreover)\b/i },
    'english-skim': { d: 'זכוכית מגדלת שעוברת מהר על הדף: קריאה מהירה', k: /skimming|scanning|קריאה מהירה|סקימינג|לקרוא מהר/i },
    'english-mainidea': { d: 'נורה שעולה מתוך ספר פתוח: הרעיון המרכזי', k: /רעיון מרכזי|main idea|topic sentence|הנקודה העיקרית/i },
    'english-vocab': { d: 'מילה שמתפרקת לחלקי פאזל: משמעות מילים', k: /משמעות (של )?מיל|מילה לא מוכרת|אוצר מילים|תחילית|סיומת|prefix|suffix|vocabulary/i },
    'english-inference': { d: 'בלש עם זכוכית מגדלת מול רמזים: הסקת מסקנות', k: /הסקה|הסקת מסקנות|inference|עמדת הכותב|לקרוא בין השורות/i },
    'exam-prep': { d: 'שולחן לימוד בערב, לוח שנה עם יום מסומן: הכנה למבחן', k: /מבחן|מבחנים|בחינה|להתכונן|הכנה ל|מועד א|מועד ב/ },
    time: { d: 'סטודנטית מלהטטת בין שעון, מחשב ותיק: ניהול זמן', k: /ניהול זמן|זמן|לוח זמנים|דחיינות|לדחות|עמוס|מתכנן|תכנון השבוע/ },
    stress: { d: 'נשימה רגועה וענן שמתפוגג: התמודדות עם לחץ', k: /לחץ|לחוץ|לחוצה|חרדה|מתוח|עומס רגשי|להירגע|נשימה/ },
    motivation: { d: 'מדרגות של ספרים אל דגל בפסגה: מוטיבציה', k: /מוטיבציה|אין (לי )?כוח|להתחיל ללמוד|דחיפה|להתמיד/ },
    'second-chance': { d: 'שביל שמתפצל ועולה אל קמפוס מואר: הזדמנות נוספת', k: /נכשלתי|נכשל|כישלון|לחזור על (ה)?קורס|ציון נמוך|מועד ב/ },
    'reserve-duty': { d: 'סטודנט במדים עם מחשב וספרים, וחבר שמביא סיכומים: מילואים', k: /מילואים|צו 8|צו שמונה|מילואימניק/ },
    appeal: { d: 'מסמך שעובר אל פקידה אדיבה, וסימן וי: ערעור ובקשות', k: /ערעור|לערער|בקשה מיוחדת|טופס|בקשה ל/ },
    scholarship: { d: 'כובע סיום עם מטבע זהב ומתנה: מלגות', k: /מלגה|מלגות|סיוע כספי|שכר לימוד|הנחה/ },
    'email-lecturer': { d: 'מייל שעף אל מרצה חייכן: פנייה למרצה', k: /מייל|אימייל|דוא"ל|דוא״ל|לפנות למרצה|לכתוב למרצה|הארכה/ },
    'group-work': { d: 'ארבעה סטודנטים סביב שולחן עם פתקים: עבודה בקבוצה', k: /עבודה בקבוצה|עבודה קבוצתית|שותפים|צוות|קבוצת לימוד/ },
    memory: { d: 'כרטיסיות ומוח זוהר: שליפה מהזיכרון', k: /זיכרון|לזכור|לשנן|שליפה|כרטיסיות|לשכוח/ },
    'spaced-review': { d: 'לוח שנה עם כרטיסיות במרווחים: חזרה מרווחת', k: /חזרה מרווחת|חזרות|לחזור על החומר|עקומת השכחה/ },
    focus: { d: 'סטודנט עם אוזניות וטיימר עגבנייה: ריכוז', k: /ריכוז|להתרכז|פומודורו|הסחות|טלפון מסיח/ },
    sleep: { d: 'סטודנטית ישנה בשקט, ספרים ליד המיטה: שינה ולמידה', k: /שינה|לישון|עייף|עייפה|לילה לבן/ },
    campus: { d: 'קמפוס שמשי עם סטודנטים ודקלים', k: /קמפוס|המכללה|שירותי|מזכירות|דיקנאט|ספרייה|חניה/ },
    accessibility: { d: 'סטודנטית בכיסא גלגלים ליד עמדה נגישה: נגישות והתאמות', k: /נגישות|התאמות|לקות|הפרעת קשב|זמן נוסף/ },
    feedback: { d: 'מרצה וסטודנט מעיינים יחד בדף עם הערות: משוב', k: /משוב|פידבק|הערות על העבודה|לשפר את העבודה|בדיקת עבודה/ },
  };
  function illus(host, s) {
    const name = String(s.name || s.id || s.src || '').toLowerCase().replace(/^.*\/|\.(webp|png|jpg)$/g, '');
    const it = ILLUS[name];
    if (!it) return false;
    const f = shell('vz-illus', '', '');
    const labels = (Array.isArray(s.labels) ? s.labels : []).map(String).filter(Boolean).slice(0, 4);
    // a caption that only repeats what the picture shows (the model copied its description) is left out
    const flat = (t) => String(t || '').replace(/[\s:.,"'״׳-]+/g, '');
    let cap = String(s.caption || s.title || '').trim();
    if (cap && (flat(it.d).indexOf(flat(cap).slice(0, 18)) >= 0 || flat(cap).indexOf(flat(it.d).slice(0, 18)) >= 0)) cap = '';
    f.insertAdjacentHTML('beforeend', '<div class="il-frame"><img src="assets/illus/' + name + '.webp" alt="' + esc(s.alt || it.d) + '" decoding="async" width="960" height="600"></div>' +
      (cap ? '<figcaption class="il-cap">' + txt(cap) + '</figcaption>' : '') +
      (labels.length ? '<div class="il-tags">' + labels.map((l, k) => '<span style="--k:' + k + '">' + txt(l) + '</span>').join('') + '</div>' : ''));
    const img = f.querySelector('img');
    img.addEventListener('load', () => f.classList.add('in'));
    img.addEventListener('error', () => f.remove()); // an unknown or missing picture is left out quietly
    if (img.complete && img.naturalWidth) f.classList.add('in');
    host.appendChild(f);
    return f;
  }
  /** the best illustration for a question and its answer, or null (the question counts double) */
  function illusFor(q, a) {
    q = String(q || ''); a = String(a || '').slice(0, 600);
    let best = null, top = 0;
    const hits = (re, t) => Math.min(3, (t.match(new RegExp(re.source, re.flags.replace('g', '') + 'g')) || []).length);
    let alt = null, altTop = 0; // when the question names no topic, an answer that clearly is about one (2+ mentions) still gets its picture
    Object.keys(ILLUS).forEach((name) => {
      const k = ILLUS[name].k, inQ = hits(k, q), inA = hits(k, a), sc = inQ * 2 + inA;
      if (inQ && sc > top) { top = sc; best = name; } // the question is about it; the answer decides between close ones
      if (!inQ && inA >= 3 && inA > altTop) { altTop = inA; alt = name; }
    });
    return best || alt;
  }
  function codeBlock(host, lang, v) {
    const pre = document.createElement('pre');
    pre.className = 'vz-code'; pre.dir = 'ltr';
    pre.innerHTML = (lang ? '<span class="lang">' + esc(lang) + '</span>' : '') + '<code>' + esc(String(v).replace(/\n$/, '')) + '</code>';
    host.appendChild(pre);
    return pre;
  }

  /* ---------------- render one block ---------------- */
  function render(host, seg, opts) {
    opts = opts || {};
    const anim = opts.animate !== false && !reduced();
    try {
      if (seg.k === 'html') return html(host, seg.v);
      if (seg.k === 'code') return codeBlock(host, seg.lang, seg.v);
      if (seg.k !== 'viz') return false;
      const s = seg.spec, T = TYPES[String(s.type || '').toLowerCase()] || '';
      if (T === 'bar' || T === 'hbar' || T === 'line') return chart(host, s, T, anim);
      if (T === 'kpi') return kpi(host, s, anim);
      if (T === 'steps') return steps(host, s);
      if (T === 'timeline') return timeline(host, s);
      if (T === 'compare') return compare(host, s);
      if (T === 'concept') return concept(host, s, anim);
      if (T === 'math') return math(host, s, anim);
      if (T === 'progress') return progress(host, s, anim);
      if (T === 'quiz') return quiz(host, s, anim, opts);
      if (T === 'cards') return cards(host, s, anim, opts);
      if (T === 'sim') return sim(host, s);
      if (T === 'anim') return animate(host, s);
      if (T === 'image') return illus(host, s);
      if (T === 'choices') return choices(host, s, opts);
      if (T === 'video') return video(host, s, anim, opts);
    } catch (e) { console.warn('viz', e); }
    return false;
  }
  const title = (seg) => (seg.k === 'viz' ? (seg.spec.title || seg.spec.center || seg.spec.q || seg.spec.type || '') : seg.k === 'html' ? 'ציור' : '');

  /* ---------------- the answer's own words: a small, safe Markdown ----------------
     The model writes short headed sections ("### …"), bullets ("- …"), numbered steps ("1. …") and **bold**.
     They become real headings and lists. While the answer is written, only what changed is touched,
     so every new line and bullet fades in on its own instead of the whole answer flickering. */
  const inl = (s) => rich(unTex(s)).replace(/\*\*([^*\n]+?)\*\*/g, '<b>$1</b>').replace(/\*\*/g, '')
    .replace(/(^|[\s(])\*([^*\n]*[֐-׿][^*\n]*)\*(?=[\s.,:;!?)]|$)/g, '$1<b>$2</b>');
  function mdBlocks(s) {
    const out = [];
    let cur = null;
    String(s || '').replace(/\r/g, '').split('\n').forEach((raw) => {
      const line = raw.replace(/\s+$/, '');
      let m;
      if (!line.trim()) { cur = null; return; }
      if ((m = line.match(/^\s*#{1,6}\s*(.+)$/)) || (m = line.match(/^\s*\*\*([^*]{2,70})\*\*\s*:?\s*$/))) { out.push({ t: 'h', v: m[1].replace(/\*\*/g, '').replace(/:$/, '') }); cur = null; return; }
      if ((m = line.match(/^\s*[-•*]\s+(.+)$/))) { if (!cur || cur.t !== 'ul') { cur = { t: 'ul', items: [] }; out.push(cur); } cur.items.push(m[1]); return; }
      if ((m = line.match(/^\s*(\d{1,2})[.)]\s+(.+)$/))) { if (!cur || cur.t !== 'ol') { cur = { t: 'ol', items: [], start: +m[1] }; out.push(cur); } cur.items.push(m[2]); return; }
      if (cur && cur.items && /^\s{2,}\S/.test(raw)) { cur.items[cur.items.length - 1] += ' ' + line.trim(); return; }
      if (cur && cur.t === 'p') { cur.v += '\n' + line; return; }
      cur = { t: 'p', v: line }; out.push(cur);
    });
    return out;
  }
  const TAG = { h: 'H4', p: 'P', ul: 'UL', ol: 'OL' };
  function md(el, s, o) {
    o = o || {};
    const blocks = mdBlocks(s);
    const old = el.querySelector(':scope .caret'); if (old) old.remove();
    const fresh = (tag) => { const k = document.createElement(tag); if (o.fade) k.className = 'md-in'; return k; };
    blocks.forEach((b, i) => {
      let k = el.children[i];
      if (k && k.tagName !== TAG[b.t]) { while (el.children.length > i) el.lastElementChild.remove(); k = null; }
      if (!k) { k = fresh(TAG[b.t]); el.appendChild(k); }
      if (b.items) {
        if (b.t === 'ol' && b.start > 1) { k.setAttribute('start', b.start); k.style.counterReset = 'n ' + (b.start - 1); }
        b.items.forEach((x, j) => {
          let li = k.children[j];
          if (!li) { li = fresh('li'); k.appendChild(li); }
          const h = inl(x);
          if (li._h !== h) { li.innerHTML = h; li._h = h; }
        });
        while (k.children.length > b.items.length) k.lastElementChild.remove();
      } else {
        const h = inl(b.v).replace(/\n/g, '<br>');
        if (k._h !== h) { k.innerHTML = h; k._h = h; }
      }
    });
    while (el.children.length > blocks.length) el.lastElementChild.remove();
    if (o.caret && el.lastElementChild) {
      const last = el.lastElementChild, leaf = last.tagName === 'UL' || last.tagName === 'OL' ? last.lastElementChild || last : last;
      leaf.insertAdjacentHTML('beforeend', '<span class="caret"></span>');
    }
  }

  /* ---------------- choices: a tutor's quick questions before teaching (the level, the goal) ----------------
     The first option of each group starts picked, so one tap is enough. Once answered, the card stays as a record. */
  function choices(host, s, opts) {
    opts = opts || {};
    const str = (o) => String(o && typeof o === 'object' ? (o.t || o.label || o.text || o.title || '') : o == null ? '' : o).trim();
    const raw = Array.isArray(s.groups) ? s.groups : Array.isArray(s.questions) ? s.questions : [s];
    const groups = raw.slice(0, 3).map((g) => ({ q: str(g.q || g.question || g.title || g.label || ''), options: (g.options || g.choices || g.items || []).map(str).filter(Boolean).slice(0, 5) }))
      .filter((g) => g.options.length >= 2);
    if (!groups.length) return false;
    const f = shell('vz-choices', s.title || '', '');
    const id = 'ch' + Math.random().toString(36).slice(2, 8);
    f.insertAdjacentHTML('beforeend', groups.map((g, gi) => '<div class="ch-g" role="radiogroup" aria-labelledby="' + id + '-q' + gi + '"><p class="ch-q" id="' + id + '-q' + gi + '">' + txt(g.q || 'מה מתאים לך?') + '</p>' +
      g.options.map((o, oi) => '<label class="ch-o"><input type="radio" name="' + id + '-' + gi + '" value="' + esc(o) + '"' + (oi === 0 ? ' checked' : '') + '><i aria-hidden="true"></i><span>' + txt(o) + '</span></label>').join('') + '</div>').join('') +
      '<div class="ch-act"><button type="button" class="ch-go">' + txt(s.button || s.cta || 'להתחיל') + '</button><button type="button" class="ch-skip">דילוג, פשוט לענות</button></div>');
    host.appendChild(f);
    const picked = () => groups.map((g, gi) => { const c = f.querySelector('input[name="' + id + '-' + gi + '"]:checked'); return c ? c.value : g.options[0]; });
    function lock(values, note) {
      f.classList.add('done');
      f.querySelectorAll('input').forEach((x) => { x.disabled = true; });
      if (values) groups.forEach((g, gi) => f.querySelectorAll('input[name="' + id + '-' + gi + '"]').forEach((x) => { x.checked = x.value === values[gi]; }));
      const act = f.querySelector('.ch-act');
      act.innerHTML = '<span class="ch-note">' + icon(values ? 'check' : 'arrowL') + esc(note || (values ? 'נבחר. מתאים את הלמידה' : 'דילגנו על השאלות')) + '</span>';
    }
    if (opts.picks !== undefined) lock(opts.picks || null, opts.picks ? 'נבחר' : 'דילגנו על השאלות');
    f.querySelector('.ch-go') && f.querySelector('.ch-go').addEventListener('click', () => {
      const vals = picked();
      const text = groups.map((g, gi) => (g.q ? g.q.replace(/[?:：\s]+$/, '') + ': ' : '') + vals[gi]).join('\n');
      lock(vals);
      if (opts.choose) opts.choose(text, vals); else if (opts.ask) opts.ask(text);
    });
    f.querySelector('.ch-skip') && f.querySelector('.ch-skip').addEventListener('click', () => {
      lock(null);
      if (opts.choose) opts.choose(null, null); else if (opts.ask) opts.ask('אפשר פשוט לענות, בלי שאלות התאמה');
    });
    return f;
  }

  /* ---------------- live: an answer that is still being written ----------------
     Text segments update as words arrive; a finished visual is drawn once (its animation plays once);
     a visual that is still being written shows a "drawing…" placeholder. */
  function live(col, opts) {
    opts = opts || {};
    const nodes = []; // one per segment: {el, key}
    function text(el, v, caret) { md(el, v.replace(/`{1,2}$/, '').trim(), { caret, fade: opts.animate !== false && !reduced() }); }
    function update(full, done) {
      const segs = split(full, done);
      segs.forEach((seg, i) => {
        const key = seg.k + ':' + (seg.k === 'text' ? '' : i);
        let n = nodes[i];
        if (n && n.key !== key) { nodes.splice(i).forEach((x) => x.el.remove()); n = null; }
        if (seg.k === 'next') { if (!n) nodes[i] = { key, el: document.createElement('span') }; return; }
        if (seg.k === 'pending') {
          if (!n) { const el = document.createElement('div'); el.className = 'vz-pending'; el.innerHTML = icon('palette') + '<span>' + (seg.lang === 'html' || seg.lang === 'svg' ? 'שחר מצייר…' : 'שחר מכין המחשה…') + '</span><i></i>'; col.appendChild(el); nodes[i] = { key, el }; }
          return;
        }
        if (seg.k === 'text') {
          if (!n) { const el = document.createElement('div'); el.className = 'bubble ans-text'; col.appendChild(el); n = nodes[i] = { key, el }; }
          text(n.el, seg.v, !done && i === segs.length - 1 && !opts.noCaret);
          return;
        }
        if (!n) {
          const holder = document.createElement('div'); holder.className = 'vz-slot'; col.appendChild(holder);
          const ok = render(holder, seg, opts);
          if (!ok) holder.remove();
          nodes[i] = { key, el: ok ? holder : document.createElement('span') };
        }
      });
      nodes.splice(segs.length).forEach((n) => n.el.remove());
    }
    return {
      update: (full) => update(full, false),
      finish(full) { update(full, true); const segs = split(full, true); return { text: plain(full), visuals: segs.filter((s) => s.k === 'viz' || s.k === 'html').map(title) }; },
    };
  }

  /** an answer that teaches or explains but came with no visual at all gets one by itself:
      the illustration of its topic (it never shows numbers, so it cannot contradict the text) */
  function autoVisual(col, q, text) {
    if (!col || col.querySelector('.vz')) return null;
    const segs = split(text, true);
    if (segs.some((x) => x.k === 'viz' || x.k === 'html')) return null;
    if (plain(text).length < 110) return null; // a short, social or emotional reply stays words only
    const name = illusFor(q, plain(text));
    if (!name) return null;
    const slot = document.createElement('div'); slot.className = 'vz-slot vz-auto';
    const firstText = col.querySelector('.bubble');
    if (firstText && firstText.nextSibling) col.insertBefore(slot, firstText.nextSibling); else col.appendChild(slot); // right after the first paragraph, as a textbook would
    if (!illus(slot, { name })) { slot.remove(); return null; }
    return name;
  }

  window.ShacharViz = { split, has, plain, nexts, forModel, render, live, srs, unleak, untag, autoVisual, illusFor, md, mdBlocks, SIMS: Object.keys(SIMS), ANIMS: Object.keys(ANIMS), ILLUS: Object.keys(ILLUS), illusList: () => Object.keys(ILLUS).map((n) => n + ': ' + ILLUS[n].d) };
  S.viz = window.ShacharViz;
})();
