/* Glass that bends the light: clear in the middle, and at its rim what lies behind is pulled in, each colour a little differently. */
(() => {
  const NS = 'http://www.w3.org/2000/svg'; let box, count = 0;
  const map = (w, h, r, band) => {
    const c = document.createElement('canvas'), k = Math.min(1, 700 / Math.max(w, h)), W = Math.max(8, Math.round(w * k)), H = Math.max(8, Math.round(h * k)); c.width = W; c.height = H;
    const g = c.getContext('2d'), d = g.createImageData(W, H), R = Math.min(r, w / 2, h / 2);
    for (let j = 0; j < H; j++) for (let i = 0; i < W; i++) {
      const x = (i + .5) / k, y = (j + .5) / k, qx = Math.abs(x - w / 2) - (w / 2 - R), qy = Math.abs(y - h / 2) - (h / 2 - R), sx = x < w / 2 ? -1 : 1, sy = y < h / 2 ? -1 : 1;
      let nx, ny, e; if (qx > 0 && qy > 0) { const l = Math.hypot(qx, qy) || 1; e = R - l; nx = qx / l * sx; ny = qy / l * sy; } else if (qx > qy) { e = R - qx; nx = sx; ny = 0; } else { e = R - qy; nx = 0; ny = sy; }
      const t = Math.max(0, Math.min(1, 1 - e / band)), f = t * t * (3 - 2 * t) * t, p = (j * W + i) * 4;
      d.data[p] = 128 - nx * f * 127; d.data[p + 1] = 128 - ny * f * 127; d.data[p + 2] = 128; d.data[p + 3] = 255;
    }
    g.putImageData(d, 0, 0); return c.toDataURL();
  };
  const make = (el, o) => {
    const w = Math.round(el.offsetWidth), h = Math.round(el.offsetHeight); if (w < 20 || h < 20 || el._gw == w && el._gh == h) return; el._gw = w; el._gh = h;
    if (!box) { box = document.createElementNS(NS, 'svg'); box.setAttribute('style', 'position:absolute;width:0;height:0'); document.body.append(box); }
    const id = el._gid = el._gid || 'glass' + ++count, s = o.bend, r = parseFloat(getComputedStyle(el).borderTopLeftRadius) || 0; document.getElementById(id)?.remove();
    const f = document.createElementNS(NS, 'filter'); f.id = id; for (const [k, v] of Object.entries({ x: 0, y: 0, width: w, height: h, filterUnits: 'userSpaceOnUse', primitiveUnits: 'userSpaceOnUse', 'color-interpolation-filters': 'sRGB' })) f.setAttribute(k, v);
    const one = (n, m, k) => `<feDisplacementMap data-k="${k}" in="soft" in2="map" scale="${k}" xChannelSelector="R" yChannelSelector="G" result="d${n}"/><feColorMatrix in="d${n}" values="${m}" result="c${n}"/>`;
    f.innerHTML = `<feImage href="${map(w, h, r, o.band)}" x="0" y="0" width="${w}" height="${h}" preserveAspectRatio="none" result="map"/><feGaussianBlur in="SourceGraphic" stdDeviation="${o.blur}" result="soft"/>` + one('r', '1 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 1 0', s) + one('g', '0 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 1 0', s * .88) + one('b', '0 0 0 0 0 0 0 0 0 0 0 0 1 0 0 0 0 0 1 0', s * .76) + '<feBlend in="cr" in2="cg" mode="screen" result="rg"/><feBlend in="rg" in2="cb" mode="screen"/>';
    box.append(f); el._parts = [...f.querySelectorAll('feDisplacementMap')]; el.style.backdropFilter = `url(#${id}) saturate(1.5) brightness(var(--lit, 1.04))`;
  };
  /* a touch sets it swinging like a drop, and it comes to rest: then it costs nothing */
  const swing = new Set(); let last = 0;
  const frame = t => { const dt = Math.min(.04, (t - last) / 1000 || .016); last = t; for (const el of swing) { el._v += (-150 * el._x - 7 * el._v) * dt; el._x += el._v * dt; for (const d of el._parts || []) d.setAttribute('scale', d.dataset.k * (1 + el._x)); if (Math.abs(el._x) < .004 && Math.abs(el._v) < .04) { for (const d of el._parts || []) d.setAttribute('scale', d.dataset.k); swing.delete(el); } } if (swing.size) requestAnimationFrame(frame); };
  window.ripple = (el, by = 3) => { if (!el || !el._glass || matchMedia('(prefers-reduced-motion: reduce)').matches) return; el._x = el._x || 0; el._v = Math.max(-9, Math.min(9, (el._v || 0) + by)); if (!swing.size) { last = performance.now(); requestAnimationFrame(frame); } swing.add(el); };
  window.glass = (el, o) => { o = Object.assign({ blur: 5, band: 40, bend: 150 }, o); if (!el || el._glass) return; el._glass = 1; el.classList.add('glass'); el.addEventListener('pointerenter', () => ripple(el, 4)); el.addEventListener('pointerdown', () => ripple(el, -5)); let t; new ResizeObserver(() => { clearTimeout(t); t = setTimeout(() => make(el, o), el._gw ? 140 : 0); }).observe(el); make(el, o); };
})();
