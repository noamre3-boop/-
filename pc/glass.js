/*
 * The picture behind everything and every pane of glass, drawn together by the graphics chip, in one pass, sixty times a second.
 * The picture is a still that flows like a liquid. A pane bends what is behind it at its rim, each colour a little differently, and its edge catches
 * the light that follows the mouse. The panes themselves are ordinary elements: glass(element) says "draw glass here", wherever it moves.
 *
 *   glass(el, {band, bend})   a pane. band: how wide the rim is, bend: how strongly it bends, in pixels
 *   ripple(el, by)            sets a pane swinging like a drop
 *   Scene.dark(true) .veil(0..1) .calm(true) .fps()
 * Without WebGL there is the still picture and plain see-through panes (body.flat).
 */
(() => {
  const MOST = 16, DROPS = 6, still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const panes = [], drops = [], mouse = { x: -999, y: -999, tx: -999, ty: -999, vx: 0, vy: 0 };
  let canvas, gl, at = {}, tex = null, size = [1, 1], dark = false, shownDark = 0, veil = 0, shownVeil = 0, calm = false, time = 20, last = 0, quality = window.SCENE_Q || 1, slow = 0, rate = 60, skip = 0, loading = '';

  const VERTEX = `#version 300 es
    in vec2 p; void main() { gl_Position = vec4(p, 0., 1.); }`;
  const FRAGMENT = `#version 300 es
    precision highp float;
    uniform sampler2D wall; uniform vec2 screen, image; uniform float t, k, night, veil, lod; uniform vec4 hand; uniform int count;
    uniform vec4 box[${MOST}], how[${MOST}], drop[${DROPS}];
    out vec4 color;
    /* where the liquid carries a point to, in parts of the height of the screen */
    vec2 flow(vec2 p) {
      vec2 q = p / screen.y;
      vec2 w = vec2(sin(q.y * 2.3 + t * .31 + 1.4 * sin(q.x * 1.6 - t * .21)), cos(q.x * 2.1 - t * .27 + 1.3 * sin(q.y * 1.9 + t * .18))) * .026;
      w += vec2(sin(q.y * 6.1 - t * .5 + q.x * 3.), cos(q.x * 5.3 + t * .43 - q.y * 2.)) * .005;
      vec2 h = q - hand.xy / screen.y; w -= hand.zw * exp(-dot(h, h) * 26.);
      for (int i = 0; i < ${DROPS}; i++) { if (drop[i].w <= 0.) continue; vec2 d = q - drop[i].xy / screen.y; float l = length(d) + 1e-4, a = drop[i].z, r = l - a * .62; w += d / l * sin(r * 46.) * exp(-r * r * 130.) * exp(-a * 1.9) * drop[i].w * .02; }
      return w;
    }
    vec2 place(vec2 p) { float s = max(screen.x / image.x, screen.y / image.y) * 1.07; return (p - screen * .5) / (image * s) + .5; }
    vec3 turn(vec3 c, float a) { const vec3 g = vec3(.57735); float s = sin(a), o = cos(a); return c * o + cross(g, c) * s + g * dot(g, c) * (1. - o); }
    float edge(vec2 p, vec4 b, float r) { vec2 q = abs(p - b.xy) - b.zw + r; return min(max(q.x, q.y), 0.) + length(max(q, 0.)) - r; }
    vec2 normal(vec2 p, vec4 b, float r) { vec2 d = p - b.xy, q = abs(d) - b.zw + r, s = vec2(d.x < 0. ? -1. : 1., d.y < 0. ? -1. : 1.); return s * (q.x > 0. && q.y > 0. ? normalize(q) : q.x > q.y ? vec2(1., 0.) : vec2(0., 1.)); }
    void main() {
      vec2 p = vec2(gl_FragCoord.x, screen.y * k - gl_FragCoord.y) / k, side = vec2(screen.y / (image * max(screen.x / image.x, screen.y / image.y) * 1.07));
      int top = -1; float in1 = 1e5, shade = 0.;
      for (int i = 0; i < count; i++) {
        float r = how[i].x, a = how[i].w, e = edge(p, box[i], r); if (e < .7) { top = i; in1 = e; }
        float s = edge(p - vec2(0., 12.), box[i], r); shade = max(shade, a * (1. - smoothstep(-16., 34., s)));
      }
      vec2 w = flow(p); float glow = .45 * sin(t * .23 + p.x / screen.y * 2.2 + p.y / screen.y * 1.4);
      vec3 c = textureLod(wall, place(p) + w * side, lod).rgb; c = turn(c, glow * .8);
      c = mix(c, night > .5 ? c * .3 + vec3(.008, .012, .03) : mix(c, vec3(.89, .915, .955), .62), veil);
      c *= 1. - shade * (night > .5 ? .5 : .17);
      if (top >= 0) {
        vec4 b = box[top], h = how[top]; float deep = -in1, x = clamp(1. - deep / h.y, 0., 1.), f = x * x * (3. - 2. * x) * x; vec2 n = normal(p, b, h.x), o = -n * f * h.z; o += vec2(sin(p.y * .018 + t * .9), cos(p.x * .016 - t * .8)) * 2.2;
        vec2 q = p + o, v = flow(q) * side; float soft = lod + 1.9;
        vec3 g = vec3(textureLod(wall, place(q) + v, soft).r, textureLod(wall, place(p + o * .86) + v, soft).g, textureLod(wall, place(p + o * .72) + v, soft).b); g = turn(g, glow * .8 + .25 * x);
        float high = clamp((p.y - b.y) / max(b.w, 1.) * .5 + .5, 0., 1.), lamp = exp(-dot(p - hand.xy, p - hand.xy) / 52000.);
        if (night > .5) { g *= 1. / (1. + 1.5 * max(0., dot(g, vec3(.3, .5, .2)) - .3)); g = g * .46 + vec3(.03, .037, .075); g *= 1. - .34 * veil; g += vec3(.035, .04, .07) * (1. - high) + lamp * vec3(.05, .06, .1); }
        else { g = mix(g, vec3(1.), .37 + .17 * (1. - high) + .1 * veil); g += lamp * .05; }
        vec2 to = normalize(hand.xy - p + vec2(.01)), sun = normalize(vec2(cos(t * .17), sin(t * .17)));
        float angle = atan(n.y, n.x) / 6.2832, line = smoothstep(2.1, .5, deep) * smoothstep(-.6, .5, deep), inner = exp(-deep / 9.) , lit = .34 + .5 * pow(abs(dot(n, sun)), 2.) + .8 * max(0., dot(n, to)) * lamp;
        vec3 rainbow = .5 + .5 * cos(6.2832 * (angle * 1.6 + t * .05 + (p.x + p.y) / 900. + vec3(0., .33, .67)));
        g += (night > .5 ? .5 : .9) * line * lit * mix(vec3(1.), rainbow, .45) + inner * lit * (night > .5 ? .1 : .16) * mix(vec3(1.), rainbow, .6);
        c = mix(c, g, h.w * clamp(.5 - in1, 0., 1.));
      }
      c += (fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - .5) / 255.;
      color = vec4(c, 1.);
    }`;

  const build = () => {
    gl = canvas.getContext('webgl2', { alpha: false, antialias: false, depth: false, stencil: false, powerPreference: 'low-power', preserveDrawingBuffer: false, desynchronized: false });
    if (!gl) return false; const part = (k, s) => { const x = gl.createShader(k); gl.shaderSource(x, s); gl.compileShader(x); if (!gl.getShaderParameter(x, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(x)); return x; };
    const p = gl.createProgram(); gl.attachShader(p, part(gl.VERTEX_SHADER, VERTEX)); gl.attachShader(p, part(gl.FRAGMENT_SHADER, FRAGMENT)); gl.linkProgram(p); if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p)); gl.useProgram(p);
    gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer()); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW); const a = gl.getAttribLocation(p, 'p'); gl.enableVertexAttribArray(a); gl.vertexAttribPointer(a, 2, gl.FLOAT, false, 0, 0);
    at = {}; for (const n of ['screen', 'image', 't', 'k', 'night', 'veil', 'lod', 'hand', 'count', 'box', 'how', 'drop']) at[n] = gl.getUniformLocation(p, n); tex = null; return true;
  };
  /* only the picture that is shown is held, and no larger than the screen can show: the memory belongs to the model */
  const picture = async v => {
    const name = v ? 'wall-dark.jpg' : 'wall.jpg'; loading = name; const wide = Math.min(3840, Math.ceil(Math.max(innerWidth, innerHeight * 1.6) * devicePixelRatio / 640 + .4) * 640);
    const b = await createImageBitmap(await (await fetch(name)).blob(), { resizeWidth: wide, resizeQuality: 'high' }); if (loading != name || !gl) return b.close(); const x = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, x); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB8, gl.RGB, gl.UNSIGNED_BYTE, b); gl.generateMipmap(gl.TEXTURE_2D);
    for (const [k, w] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, gl.MIRRORED_REPEAT], [gl.TEXTURE_WRAP_T, gl.MIRRORED_REPEAT]]) gl.texParameteri(gl.TEXTURE_2D, k, w);
    if (tex) gl.deleteTexture(tex); tex = x; size = [b.width, b.height]; shownDark = v ? 1 : 0; b.close(); canvas.classList.add('on');
  };

  const box = new Float32Array(MOST * 4), how = new Float32Array(MOST * 4), rain = new Float32Array(DROPS * 4);
  const frame = now => {
    requestAnimationFrame(frame); if (document.hidden) { last = 0; return; } const gap = last ? now - last : 16.7; last = now; const dt = Math.min(.05, gap / 1000); rate += (1000 / Math.max(4, gap) - rate) * .06; window.Scene.each && window.Scene.each(dt, now); if (!gl || !tex) return;
    let moving = false, n = 0;
    for (const q of panes) { const r = q.el.getBoundingClientRect(); if (r.width < 8 || r.height < 8 || q.off && q.off()) { q.born = 0; continue; } if (!q.born) { q.born = now; q.x = 0; } q.v += (-150 * q.x - 7 * q.v) * dt; q.x += q.v * dt; const age = Math.min(1, (now - q.born) / 420); if (age < 1 || Math.abs(q.v) > .05 || r.x != q.rx || r.y != q.ry || r.width != q.rw) moving = true; q.rx = r.x; q.ry = r.y; q.rw = r.width; if (!q.r || q.rh != r.height) q.r = parseFloat(getComputedStyle(q.el).borderTopLeftRadius) || 0; q.rh = r.height; if (n >= MOST) continue;
      const scale = q.el.offsetWidth ? r.width / q.el.offsetWidth : 1; box.set([r.x + r.width / 2, r.y + r.height / 2, r.width / 2, r.height / 2], n * 4); how.set([Math.min(q.r * scale, r.width / 2, r.height / 2), q.band, q.bend * (1 + q.x), age * (2 - age)], n * 4); n++; }
    mouse.vx += ((mouse.tx - mouse.x) * .0006 - mouse.vx) * Math.min(1, dt * 7); mouse.vy += ((mouse.ty - mouse.y) * .0006 - mouse.vy) * Math.min(1, dt * 7); mouse.x += (mouse.tx - mouse.x) * Math.min(1, dt * 9); mouse.y += (mouse.ty - mouse.y) * Math.min(1, dt * 9);
    for (let i = drops.length - 1; i >= 0; i--) if ((drops[i].a += dt) > 2.6) drops.splice(i, 1); shownVeil += (veil - shownVeil) * Math.min(1, dt * 6); if (!still) time += dt * (calm ? .6 : 1);
    /* while the model writes, every second picture is enough for the liquid; what the hand moves keeps its full speed */
    if ((calm || !document.hasFocus()) && !moving && !drops.length && skip++ % 2) return;
    /* a chip that cannot keep up gets fewer pixels, not fewer pictures */
    if (!window.SCENE_Q) { if (gap > 23 && gap < 200 && !calm) slow++; else slow = Math.max(0, slow - .25); if (slow > 40 && quality > .55) { quality = quality > .9 ? .8 : quality > .7 ? .66 : .5; slow = 0; } }
    const k = Math.min(devicePixelRatio, 2) * quality, W = Math.round(innerWidth * k), H = Math.round(innerHeight * k); if (canvas.width != W || canvas.height != H) { canvas.width = W; canvas.height = H; gl.viewport(0, 0, W, H); }
    rain.fill(0); drops.slice(-DROPS).forEach((d, i) => rain.set([d.x, d.y, d.a, d.s], i * 4)); const clip = v => Math.max(-.05, Math.min(.05, v));
    gl.uniform2f(at.screen, innerWidth, innerHeight); gl.uniform2f(at.image, size[0], size[1]); gl.uniform1f(at.t, time); gl.uniform1f(at.k, H / innerHeight); gl.uniform1f(at.night, shownDark); gl.uniform1f(at.veil, shownVeil); gl.uniform1f(at.lod, Math.max(0, Math.log2(size[0] / (Math.max(innerWidth, innerHeight * size[0] / size[1]) * 1.07 * k))));
    gl.uniform4f(at.hand, mouse.x, mouse.y, clip(mouse.vx), clip(mouse.vy)); gl.uniform1i(at.count, n); gl.uniform4fv(at.box, box); gl.uniform4fv(at.how, how); gl.uniform4fv(at.drop, rain); gl.drawArrays(gl.TRIANGLES, 0, 3);
  };

  window.Scene = {
    start(c) { canvas = c; try { if (!build()) throw new Error('no WebGL'); picture(dark).catch(() => document.body.classList.add('flat')); } catch (e) { console.warn('glass: ' + e.message); gl = null; document.body.classList.add('flat'); }
      c.addEventListener('webglcontextlost', e => { e.preventDefault(); gl = null; tex = null; }); c.addEventListener('webglcontextrestored', () => { try { if (build()) picture(dark); } catch (e) { document.body.classList.add('flat'); } });
      addEventListener('pointermove', e => Scene.hand(e.clientX, e.clientY)); addEventListener('pointerdown', e => Scene.drop(e.clientX, e.clientY)); requestAnimationFrame(frame); },
    hand(x, y) { if (mouse.tx < -900) { mouse.x = x; mouse.y = y; } mouse.tx = x; mouse.ty = y; }, drop(x, y, s = 1) { if (!still) drops.push({ x, y, a: 0, s }); if (drops.length > DROPS) drops.shift(); },
    dark(v) { if (v == dark && loading) return Promise.resolve(); dark = v; return gl ? picture(v).catch(() => {}) : Promise.resolve(); }, veil(v) { veil = v; }, calm(v) { calm = v; }, fps: () => Math.round(Math.min(rate, 240)), quality: () => quality, each: null
  };
  const find = el => panes.find(q => q.el == el);
  window.ripple = (el, by = 3) => { const q = el && find(el); if (q && !still) q.v = Math.max(-9, Math.min(9, q.v + by)); };
  window.glass = (el, o = {}) => { if (!el || find(el)) return; el.classList.add('glass'); panes.push({ el, band: o.band || 40, bend: o.bend || 110, off: o.off, x: 0, v: 0, born: 0 }); el.addEventListener('pointerenter', () => ripple(el, 3)); el.addEventListener('pointerdown', () => ripple(el, -4)); };
  window.unglass = el => { const i = panes.findIndex(q => q.el == el); if (i >= 0) panes.splice(i, 1); };
})();
