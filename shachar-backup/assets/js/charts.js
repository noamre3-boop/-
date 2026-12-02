/* Shachar charts: small animated SVG charts for answers about data.
   Forms: bar (categories, read right-to-left), hbar (ranked lists), line (change over time), kpi (headline numbers).
   Method (dataviz skill): form first, then color by job; fixed categorical order (blue, orange, aqua), thin marks,
   4px rounded data ends on the baseline, 2px lines, >= 8px markers, recessive grid, hover tooltip on every chart,
   a legend for 2+ series plus direct end labels, and a table view for every chart. */
(function () {
  'use strict';
  const SERIES = ['#2a78d6', '#eb6834', '#1baf7a'];      // categorical slots 1-3 (validated all-pairs, light surface)
  const NS = 'http://www.w3.org/2000/svg';
  const esc = (s) => String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const reduced = () => (window.Shachar && window.Shachar.reduced ? window.Shachar.reduced() : matchMedia('(prefers-reduced-motion: reduce)').matches);

  function fmt(v, unit) {
    if (v == null || Number.isNaN(v)) return '—';
    const a = Math.abs(v);
    const s = a >= 1000 ? Math.round(v).toLocaleString('he-IL') : (Math.round(v * 10) / 10).toLocaleString('he-IL');
    return unit === '%' ? s + '%' : unit ? s + ' ' + unit : s;
  }
  function niceTicks(min, max, n) {
    if (min === max) { max = min + 1; }
    const span = max - min, step0 = span / Math.max(1, n), mag = Math.pow(10, Math.floor(Math.log10(step0)));
    const step = [1, 2, 2.5, 5, 10].map((k) => k * mag).find((s) => s >= step0) || 10 * mag;
    const lo = Math.floor(min / step) * step, hi = Math.ceil(max / step) * step, out = [];
    for (let v = lo; v <= hi + step / 2; v += step) out.push(Math.round(v * 1e6) / 1e6);
    return out;
  }
  const el = (tag, attrs, parent) => { const e = document.createElementNS(NS, tag); for (const k in attrs) e.setAttribute(k, attrs[k]); if (parent) parent.appendChild(e); return e; };

  /* ---------------- the frame every chart shares: title, legend, plot, tooltip, table view ---------------- */
  function frame(host, spec) {
    const fig = document.createElement('figure');
    fig.className = 'sc-fig';
    const multi = spec.series && spec.series.length > 1;
    fig.innerHTML =
      (spec.title ? '<figcaption class="sc-title">' + esc(spec.title) + (spec.sub ? '<small>' + esc(spec.sub) + '</small>' : '') + '</figcaption>' : '') +
      (spec.legend ? '<div class="sc-legend">' + spec.legend.map((l) => '<span><i style="background:' + l.color + '"></i>' + (l.icon && window.Shachar ? window.Shachar.icon(l.icon) : '') + esc(l.label) + '</span>').join('') + '</div>' : '') +
      (multi ? '<div class="sc-legend">' + spec.series.map((s, i) => '<span><i style="background:' + SERIES[i % SERIES.length] + '"></i>' + esc(s.name) + '</span>').join('') + '</div>' : '') +
      '<div class="sc-plot" dir="ltr"><div class="sc-tip" role="status" hidden></div></div>' +
      '<div class="sc-foot"><button type="button" class="sc-tbtn" aria-expanded="false">הצגה כטבלה</button></div>' +
      '<div class="sc-table" hidden></div>';
    host.appendChild(fig);
    const plot = fig.querySelector('.sc-plot'), tip = fig.querySelector('.sc-tip');
    const tbtn = fig.querySelector('.sc-tbtn'), tbox = fig.querySelector('.sc-table');
    tbox.innerHTML = tableHTML(spec);
    tbtn.addEventListener('click', () => { const open = tbox.hidden; tbox.hidden = !open; tbtn.setAttribute('aria-expanded', String(open)); tbtn.textContent = open ? 'הסתרת הטבלה' : 'הצגה כטבלה'; });
    function showTip(html, x, y) {
      tip.innerHTML = html; tip.hidden = false;
      const pw = plot.clientWidth, tw = tip.offsetWidth;
      tip.style.left = Math.max(4, Math.min(pw - tw - 4, x - tw / 2)) + 'px';
      tip.style.top = Math.max(0, y - tip.offsetHeight - 10) + 'px';
    }
    const hideTip = () => { tip.hidden = true; };
    plot.addEventListener('pointerleave', hideTip);
    return { fig, plot, showTip, hideTip };
  }
  function tableHTML(spec) {
    if (spec.type === 'kpi') return '';
    const head = '<tr><th>' + esc(spec.xLabel || '') + '</th>' + spec.series.map((s) => '<th>' + esc(s.name) + '</th>').join('') + '</tr>';
    const rows = spec.categories.map((c, i) => '<tr><td>' + esc(c) + '</td>' + spec.series.map((s) => '<td>' + esc(fmt(s.values[i], spec.unit)) + '</td>').join('') + '</tr>').join('');
    return '<table><thead>' + head + '</thead><tbody>' + rows + '</tbody></table>';
  }

  /* ---------------- vertical bars: categories right-to-left; 2-3 series become grouped bars ---------------- */
  function bar(host, spec, anim) {
    const f = frame(host, spec), S = spec.series.slice(0, 3), k = S.length, n = spec.categories.length;
    const W0 = Math.max(280, f.plot.clientWidth || 520), fit = Math.max(4, Math.floor((W0 - 46) / n / 7));
    const two = spec.categories.some((c) => String(c).length > fit); // long names get a second line instead of "…"
    const W = W0, H = Math.round(Math.min(300, Math.max(240, W * .62))) + (two ? 14 : 0), padT = 28, padB = two ? 50 : 36, padR = 40, padL = 6;
    const vals = S.flatMap((s) => s.values).filter((v) => v != null), max = Math.max(0, ...vals), min = Math.min(0, ...vals);
    // percentages stop at 100%: a "150%" gridline would only invite questions
    const ticks = spec.unit === '%' && min >= 0 && max <= 100 && max > 40 ? [0, 25, 50, 75, 100] : [4, 5].map((c) => niceTicks(min, max * 1.06, c)).sort((p, q) => p[p.length - 1] - q[q.length - 1])[0], top = ticks[ticks.length - 1], bot = ticks[0]; // the tightest top: the bars use the height
    const y = (v) => padT + (top - v) / (top - bot) * (H - padT - padB);
    const band = (W - padL - padR) / n, gap = 2;
    const bw = k === 1 ? Math.max(12, Math.min(84, band * .74)) : Math.max(6, Math.min(40, (band * .82 - gap * (k - 1)) / k));
    const cx = (i) => W - padR - band * (i + .5); // first category on the right (RTL reading)
    const bx = (i, j) => cx(i) + (k - 1) * (bw + gap) / 2 - j * (bw + gap); // series 1 on the right of its group
    const svg = el('svg', { viewBox: '0 0 ' + W + ' ' + H, width: W, height: H, role: 'img', 'aria-label': spec.title || '' }, null);
    ticks.forEach((t) => {
      el('line', { x1: padL, x2: W - padR, y1: y(t), y2: y(t), class: t === 0 ? 'sc-base' : 'sc-grid' }, svg);
      const tx = el('text', { x: W - padR + 6, y: y(t) + 4, class: 'sc-tick', 'text-anchor': 'start' }, svg); tx.textContent = fmt(t, spec.unit === '%' ? '%' : '');
    });
    const label = n * k <= 10 && (k === 1 || bw >= 24); // thin grouped bars: values live in the tooltip and the table
    spec.categories.forEach((cat, i) => {
      S.forEach((s, j) => {
        const v = s.values[i];
        if (v == null) return;
        const x = bx(i, j) - bw / 2, y0 = y(0), y1 = y(v), r = Math.min(Math.max(4, bw / 6), 12, Math.abs(y0 - y1) / 2, bw / 2);
        const d = v >= 0
          ? 'M' + x + ',' + y0 + 'V' + (y1 + r) + 'Q' + x + ',' + y1 + ' ' + (x + r) + ',' + y1 + 'H' + (x + bw - r) + 'Q' + (x + bw) + ',' + y1 + ' ' + (x + bw) + ',' + (y1 + r) + 'V' + y0 + 'Z'
          : 'M' + x + ',' + y0 + 'V' + (y1 - r) + 'Q' + x + ',' + y1 + ' ' + (x + r) + ',' + y1 + 'H' + (x + bw - r) + 'Q' + (x + bw) + ',' + y1 + ' ' + (x + bw) + ',' + (y1 - r) + 'V' + y0 + 'Z';
        const fill = k > 1 ? SERIES[j] : spec.highlight != null && spec.highlight !== i ? '#a9c5ea' : SERIES[0];
        const p = el('path', { d, fill, class: 'sc-bar' + (anim ? ' grow' : '') }, svg);
        if (anim) p.style.animationDelay = (i * 70 + j * 40) + 'ms';
        if (label) { const t = el('text', { x: bx(i, j), y: (v >= 0 ? y1 - 8 : y1 + 17), class: 'sc-val' + (k === 1 ? ' big' : '') + (anim ? ' fade' : ''), 'text-anchor': 'middle' }, svg); t.textContent = fmt(v, spec.unit); if (anim) t.style.animationDelay = (300 + i * 70) + 'ms'; }
      });
      const c = el('text', { x: cx(i), y: H - (two ? 26 : 12), class: 'sc-cat', 'text-anchor': 'middle' }, svg);
      if (!two) c.textContent = short(cat, band);
      else { // up to two lines, split between words
        const max = Math.max(4, Math.floor(band / 7)), words = String(cat).split(/\s+/);
        let a = '';
        while (words.length && (a + ' ' + words[0]).trim().length <= max) a = (a + ' ' + words.shift()).trim();
        if (!a) a = words.shift() || '';
        [short(a, band), short(words.join(' '), band)].filter(Boolean).forEach((t, k) => { const ts = el('tspan', { x: cx(i), dy: k ? 14 : 0 }, c); ts.textContent = t; });
      }
      const hit = el('rect', { x: cx(i) - band / 2, y: padT, width: band, height: H - padT - padB, fill: 'transparent' }, svg);
      const topV = Math.max(...S.map((s) => (s.values[i] == null ? -Infinity : s.values[i])));
      hit.addEventListener('pointerenter', () => f.showTip('<b>' + esc(cat) + '</b>' + S.map((s, j) => (k > 1 ? '<span><i style="background:' + SERIES[j] + '"></i>' + esc(s.name) + ': ' : '<span>') + esc(fmt(s.values[i], spec.unit)) + '</span>').join(''), cx(i) / W * f.plot.clientWidth, y(topV) / H * f.plot.clientHeight));
    });
    f.plot.prepend(svg);
    return f.fig;
  }
  const short = (s, room) => { s = String(s); const max = Math.max(4, Math.floor(room / 7)); return s.length > max ? s.slice(0, max - 1) + '…' : s; };

  /* ---------------- horizontal bars: ranked lists, anchored on the right ---------------- */
  function hbar(host, spec, anim) {
    const f = frame(host, spec), s = spec.series[0], n = spec.categories.length;
    const W = Math.max(280, f.plot.clientWidth || 520), labW = Math.min(170, W * .42), valW = 52;
    const fit = Math.max(4, Math.floor(labW / 7)), two = spec.categories.some((c) => String(c).length > fit); // a long name takes two lines
    const row = two ? 40 : 30, padT = 6, H = padT + n * row + 6;
    const max = Math.max(...s.values, 0) || 1, span = W - labW - valW - 8;
    const svg = el('svg', { viewBox: '0 0 ' + W + ' ' + H, width: W, height: H, role: 'img', 'aria-label': spec.title || '' }, null);
    s.values.forEach((v, i) => {
      const yy = padT + i * row, w = Math.max(2, v / max * span), x1 = W - labW - 6, x0 = x1 - w, r = Math.min(4, w / 2), h = 16, top = yy + (row - h) / 2;
      const name = String(spec.categories[i]);
      const c = el('text', { x: W - 2, y: top + (two && name.length > fit ? 5 : 12), class: 'sc-cat', 'text-anchor': 'end' }, svg);
      if (name.length <= fit) c.textContent = name;
      else {
        const words = name.split(/\s+/);
        let a = '';
        while (words.length && (a + ' ' + words[0]).trim().length <= fit) a = (a + ' ' + words.shift()).trim();
        if (!a) a = words.shift() || '';
        [short(a, labW), short(words.join(' '), labW)].filter(Boolean).forEach((t, k) => { const ts = el('tspan', { x: W - 2, dy: k ? 14 : 0 }, c); ts.textContent = t; });
      }
      const d = 'M' + x1 + ',' + top + 'H' + (x0 + r) + 'Q' + x0 + ',' + top + ' ' + x0 + ',' + (top + r) + 'V' + (top + h - r) + 'Q' + x0 + ',' + (top + h) + ' ' + (x0 + r) + ',' + (top + h) + 'H' + x1 + 'Z';
      const p = el('path', { d, fill: spec.colors && spec.colors[i] ? spec.colors[i] : SERIES[0], class: 'sc-bar' + (anim ? ' grow-x' : '') }, svg);
      if (anim) p.style.animationDelay = (i * 45) + 'ms';
      const t = el('text', { x: x0 - 6, y: top + 12, class: 'sc-val' + (anim ? ' fade' : ''), 'text-anchor': 'end' }, svg); t.textContent = fmt(v, spec.unit);
      if (anim) t.style.animationDelay = (250 + i * 45) + 'ms';
      const hit = el('rect', { x: 0, y: yy, width: W, height: row, fill: 'transparent' }, svg);
      hit.addEventListener('pointerenter', () => f.showTip('<b>' + esc(spec.categories[i]) + '</b>' + esc(fmt(v, spec.unit)), (x0 + x1) / 2 / W * f.plot.clientWidth, top / H * f.plot.clientHeight));
    });
    f.plot.prepend(svg);
    return f.fig;
  }

  /* ---------------- lines: change over time, read left-to-right like any time axis ---------------- */
  function line(host, spec, anim) {
    const f = frame(host, spec), n = spec.categories.length;
    const W = Math.max(280, f.plot.clientWidth || 520), H = 240, padT = 16, padB = 34, padL = 40, padR = spec.series.length > 1 ? 86 : 22;
    const all = spec.series.flatMap((s) => s.values).filter((v) => v != null);
    const lo = Math.min(...all), hi = Math.max(...all), pad = (hi - lo) * .15 || 1;
    const ticks = niceTicks(lo - pad, hi + pad, 4), top = ticks[ticks.length - 1], bot = ticks[0];
    const x = (i) => padL + (n === 1 ? .5 : i / (n - 1)) * (W - padL - padR);
    const y = (v) => padT + (top - v) / (top - bot) * (H - padT - padB);
    const svg = el('svg', { viewBox: '0 0 ' + W + ' ' + H, width: W, height: H, role: 'img', 'aria-label': spec.title || '' }, null);
    ticks.forEach((t) => {
      el('line', { x1: padL, x2: W - padR, y1: y(t), y2: y(t), class: 'sc-grid' }, svg);
      const tx = el('text', { x: padL - 6, y: y(t) + 4, class: 'sc-tick', 'text-anchor': 'end' }, svg); tx.textContent = fmt(t, spec.unit === '%' ? '%' : '');
    });
    const every = Math.ceil(n / Math.max(2, Math.floor((W - padL - padR) / 44)));
    spec.categories.forEach((c, i) => { if (i % every === 0 || i === n - 1) { const t = el('text', { x: x(i), y: H - 12, class: 'sc-cat', 'text-anchor': 'middle' }, svg); t.textContent = c; } });
    const ends = [];
    spec.series.forEach((s, k) => {
      const col = SERIES[k % SERIES.length];
      const pts = s.values.map((v, i) => [x(i), y(v)]);
      const p = el('path', { d: 'M' + pts.map((q) => q[0].toFixed(1) + ',' + q[1].toFixed(1)).join('L'), class: 'sc-line', stroke: col }, svg);
      if (anim) { const L = p.getTotalLength ? 2000 : 0; p.style.strokeDasharray = L; p.style.strokeDashoffset = L; p.classList.add('draw'); p.style.animationDelay = (k * 180) + 'ms'; }
      const last = pts[pts.length - 1];
      const dot = el('circle', { cx: last[0], cy: last[1], r: 4.5, fill: col, class: 'sc-dot' + (anim ? ' fade' : '') }, svg);
      if (anim) dot.style.animationDelay = (900 + k * 180) + 'ms';
      ends.push({ y: last[1], name: s.name, col, k });
    });
    if (spec.series.length > 1) { // direct end labels, nudged apart so they never overlap
      ends.sort((a, b) => a.y - b.y);
      for (let i = 1; i < ends.length; i++) if (ends[i].y - ends[i - 1].y < 14) ends[i].y = ends[i - 1].y + 14;
      ends.forEach((e) => { const t = el('text', { x: W - padR + 8, y: e.y + 4, class: 'sc-end' + (anim ? ' fade' : '') }, svg); t.textContent = short(e.name, padR - 8); if (anim) t.style.animationDelay = (1000 + e.k * 180) + 'ms'; });
    }
    const cross = el('line', { y1: padT, y2: H - padB, class: 'sc-cross', visibility: 'hidden' }, svg);
    const marks = spec.series.map((s, k) => el('circle', { r: 4, fill: '#fff', stroke: SERIES[k % SERIES.length], 'stroke-width': 2, visibility: 'hidden' }, svg));
    const hit = el('rect', { x: padL - 10, y: padT, width: W - padL - padR + 20, height: H - padT - padB, fill: 'transparent' }, svg);
    hit.addEventListener('pointermove', (e) => {
      const r = svg.getBoundingClientRect(), px = (e.clientX - r.left) / r.width * W;
      const i = Math.max(0, Math.min(n - 1, Math.round((px - padL) / (W - padL - padR) * (n - 1))));
      cross.setAttribute('x1', x(i)); cross.setAttribute('x2', x(i)); cross.setAttribute('visibility', 'visible');
      marks.forEach((m, k) => { m.setAttribute('cx', x(i)); m.setAttribute('cy', y(spec.series[k].values[i])); m.setAttribute('visibility', 'visible'); });
      const html = '<b>' + esc((spec.xLabel ? spec.xLabel + ' ' : '') + spec.categories[i]) + '</b>' + spec.series.map((s, k) => '<span><i style="background:' + SERIES[k % SERIES.length] + '"></i>' + (spec.series.length > 1 ? esc(s.name) + ': ' : '') + esc(fmt(s.values[i], spec.unit)) + '</span>').join('');
      f.showTip(html, x(i) / W * f.plot.clientWidth, Math.min(...spec.series.map((s) => y(s.values[i]))) / H * f.plot.clientHeight);
    });
    hit.addEventListener('pointerleave', () => { cross.setAttribute('visibility', 'hidden'); marks.forEach((m) => m.setAttribute('visibility', 'hidden')); });
    f.plot.prepend(svg);
    if (anim) requestAnimationFrame(() => svg.querySelectorAll('.sc-line').forEach((p) => { const L = p.getTotalLength(); p.style.strokeDasharray = L; p.style.strokeDashoffset = L; p.style.setProperty('--len', L); }));
    return f.fig;
  }

  /* ---------------- headline numbers: when the answer is one number, it is not a chart ---------------- */
  function kpi(host, spec, anim) {
    const box = document.createElement('div');
    box.className = 'sc-kpis';
    box.innerHTML = spec.items.map((k) => '<div class="sc-kpi"><small>' + esc(k.label) + '</small><b data-v="' + k.value + '" data-u="' + esc(k.unit || '') + '">' + esc(fmt(anim ? 0 : k.value, k.unit)) + '</b>' + (k.sub ? '<span>' + esc(k.sub) + '</span>' : '') + '</div>').join('');
    host.appendChild(box);
    if (anim) box.querySelectorAll('b[data-v]').forEach((b) => {
      const to = +b.dataset.v, u = b.dataset.u, t0 = performance.now(), d = 900;
      (function step(now) { const p = Math.min(1, (now - t0) / d), e = 1 - Math.pow(1 - p, 3); b.textContent = fmt(to * e, u); if (p < 1) requestAnimationFrame(step); else b.textContent = fmt(to, u); })(t0);
    });
    return box;
  }

  function render(host, spec, opts) {
    const anim = !(opts && opts.animate === false) && !reduced();
    if (spec.type === 'kpi') return kpi(host, spec, anim);
    if (spec.type === 'line') return line(host, spec, anim);
    if (spec.type === 'hbar') return hbar(host, spec, anim);
    // on a phone, long names under narrow columns were cut to "מבו…" (2026-11-28 audit): one series reads better
    // as horizontal bars, with the whole name beside each bar (in the order given)
    const w = host.clientWidth || 520, band = (w - 46) / Math.max(1, spec.categories.length);
    if (spec.series.length === 1 && spec.categories.length > 2 && spec.categories.some((c) => String(c).length > Math.max(4, Math.floor(band / 7)) + 2)) return hbar(host, Object.assign({}, spec, { type: 'hbar' }), anim);
    return bar(host, spec, anim);
  }
  window.ShacharCharts = { render, fmt, SERIES };
})();
