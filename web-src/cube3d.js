// Realistic Three.js cube: rounded pieces, reflections, skins, flowing move arrows, ghost nudge, feedback flashes
import * as THREE from 'three';
import {RoundedBoxGeometry} from 'three/examples/jsm/geometries/RoundedBoxGeometry.js';
import {RoomEnvironment} from 'three/examples/jsm/environments/RoomEnvironment.js';
import {FACES, MOVES, CF, EF, mult, solved, toFacelets, faceletGeo} from './core.js';

const AXIS = {U: ['y', -1, 1, 1], D: ['y', 1, 1, -1], R: ['x', -1, 0, 1], L: ['x', 1, 0, -1], F: ['z', -1, 2, 1], B: ['z', 1, 2, -1]};
const BASE = {U: 0xffd21f, D: 0xf6f7fa, F: 0x12b85c, B: 0x1f6fe8, R: 0xff6a1a, L: 0xe2263c};

function carbonTexture() {
  const c = document.createElement('canvas'); c.width = c.height = 64; const g = c.getContext('2d');
  g.fillStyle = '#121318'; g.fillRect(0, 0, 64, 64);
  for (let y = 0; y < 64; y += 8) for (let x = 0; x < 64; x += 8) {
    const odd = ((x + y) / 8) % 2;
    const gr = g.createLinearGradient(x, y, odd ? x + 8 : x, odd ? y : y + 8);
    gr.addColorStop(0, '#1c1e25'); gr.addColorStop(0.5, '#3a3d48'); gr.addColorStop(1, '#16171c');
    g.fillStyle = gr; g.fillRect(x + 0.5, y + 0.5, 7, 7);
  }
  const t = new THREE.CanvasTexture(c); t.wrapS = t.wrapT = THREE.RepeatWrapping; t.repeat.set(2, 2); t.colorSpace = THREE.SRGBColorSpace; return t;
}
function letterTexture(ch) {
  const c = document.createElement('canvas'); c.width = c.height = 128; const g = c.getContext('2d');
  g.font = '800 92px JB, Heebo, monospace'; g.textAlign = 'center'; g.textBaseline = 'middle';
  g.lineWidth = 10; g.strokeStyle = 'rgba(255,255,255,.85)'; g.strokeText(ch, 64, 70);
  g.fillStyle = '#141824'; g.fillText(ch, 64, 70);
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; return t;
}

export const SKINS = [
  {id: 'real', name: 'אמיתי', sub: 'פלסטיק מט כמו קובייה חכמה'},
  {id: 'classic', name: 'קלאסי', sub: 'גוף שחור מבריק'},
  {id: 'stickerless', name: 'ללא מדבקות', sub: 'פלסטיק צבעוני'},
  {id: 'chrome', name: 'כרום', sub: 'מתכת מראה'},
  {id: 'gold', name: 'זהב', sub: 'מהדורה מיוחדת'},
  {id: 'pearl', name: 'פנינה', sub: 'צבעי קשת'},
  {id: 'carbon', name: 'קרבון', sub: 'סיבי פחמן'},
  {id: 'neon', name: 'ניאון', sub: 'זוהר בחושך'},
];

export function createCube3D(host) {
  const renderer = new THREE.WebGLRenderer({antialias: true, alpha: true, powerPreference: 'high-performance'});
  let dpr = Math.min(window.devicePixelRatio || 1, 2.25); renderer.setPixelRatio(dpr);
  renderer.toneMapping = THREE.NoToneMapping;
  host.appendChild(renderer.domElement);
  const scene = new THREE.Scene();
  const pmrem = new THREE.PMREMGenerator(renderer);
  scene.environment = pmrem.fromScene(new RoomEnvironment(), 0.04).texture;
  const hemi = new THREE.HemisphereLight(0xffffff, 0xc9d8ff, 0.55); scene.add(hemi);
  const key = new THREE.DirectionalLight(0xffffff, 1.25); key.position.set(4, 8, 6); scene.add(key);
  const rim = new THREE.DirectionalLight(0xffc6ea, 0.6); rim.position.set(-6, -2, -4); scene.add(rim);
  const camera = new THREE.PerspectiveCamera(30, 1, 0.1, 100);
  const root = new THREE.Group(); scene.add(root);
  // soft contact shadow under the floating cube
  const shC = document.createElement('canvas'); shC.width = shC.height = 128;
  { const g = shC.getContext('2d'), rg = g.createRadialGradient(64, 64, 0, 64, 64, 64); rg.addColorStop(0, 'rgba(24,34,70,.42)'); rg.addColorStop(.55, 'rgba(24,34,70,.14)'); rg.addColorStop(1, 'rgba(24,34,70,0)'); g.fillStyle = rg; g.fillRect(0, 0, 128, 128); }
  const shadow = new THREE.Mesh(new THREE.PlaneGeometry(4.4, 4.4), new THREE.MeshBasicMaterial({map: new THREE.CanvasTexture(shC), transparent: true, depthWrite: false}));
  shadow.rotation.x = -Math.PI / 2 + 0.32; shadow.position.y = -2.35; shadow.renderOrder = -1; scene.add(shadow);
  const spin = new THREE.Group(); root.add(spin);
  const cubeG = new THREE.Group(); spin.add(cubeG);
  const pivot = new THREE.Group(); cubeG.add(pivot);
  const defaultRot = new THREE.Euler(0.5, -0.72, 0);
  let viewRot = defaultRot;
  root.rotation.copy(defaultRot);

  // ---- geometry ----
  const cubies = [], stickers = new Array(54), at = {}, bodies = [];
  const bodyGeo = new RoundedBoxGeometry(0.96, 0.96, 0.96, 3, 0.11);
  function stickerGeo(size, r, depth) {
    const s = new THREE.Shape(), h = size / 2;
    s.moveTo(-h + r, -h); s.lineTo(h - r, -h); s.quadraticCurveTo(h, -h, h, -h + r); s.lineTo(h, h - r); s.quadraticCurveTo(h, h, h - r, h);
    s.lineTo(-h + r, h); s.quadraticCurveTo(-h, h, -h, h - r); s.lineTo(-h, -h + r); s.quadraticCurveTo(-h, -h, -h + r, -h);
    const g = new THREE.ExtrudeGeometry(s, {depth, bevelEnabled: true, bevelThickness: 0.012, bevelSize: 0.012, bevelSegments: 2, curveSegments: 6});
    g.translate(0, 0, -depth); return g;
  }
  const geoSticker = stickerGeo(0.82, 0.14, 0.015), geoStickerless = stickerGeo(0.93, 0.1, 0.02);
  const bodyMat = new THREE.MeshPhysicalMaterial({color: 0x14171e});
  for (let x = -1; x <= 1; x++) for (let y = -1; y <= 1; y++) for (let z = -1; z <= 1; z++) {
    if (!x && !y && !z) continue;
    const g = new THREE.Group(); g.position.set(x, y, z); g.userData.home = [x, y, z];
    const b = new THREE.Mesh(bodyGeo, bodyMat); g.add(b); bodies.push(b);
    cubeG.add(g); cubies.push(g); at[[x, y, z].join()] = g;
  }
  for (let i = 0; i < 54; i++) {
    const geo = faceletGeo(i), n = new THREE.Vector3(...geo.n);
    const m = new THREE.Mesh(geoSticker, new THREE.MeshPhysicalMaterial({color: 0xffffff}));
    m.position.copy(n.clone().multiplyScalar(0.49)); m.lookAt(n.clone().multiplyScalar(2));
    m.userData.face = FACES[(i / 9) | 0]; m.userData.layer = geo.p;
    at[geo.p.join()].add(m); stickers[i] = m;
  }
  // face letters on the six centres
  const letters = [];
  for (const f of FACES) {
    const i = FACES.indexOf(f) * 9 + 4, geo = faceletGeo(i), n = new THREE.Vector3(...geo.n);
    const mat = new THREE.MeshBasicMaterial({map: letterTexture(f), transparent: true, depthWrite: false});
    const pl = new THREE.Mesh(new THREE.PlaneGeometry(0.62, 0.62), mat);
    pl.position.copy(n.clone().multiplyScalar(0.515));
    if (f === 'U') pl.rotation.set(-Math.PI / 2, 0, 0); else if (f === 'D') pl.rotation.set(Math.PI / 2, 0, 0); else pl.lookAt(n.clone().multiplyScalar(2));
    at[geo.p.join()].add(pl); letters.push(pl); pl.visible = false;
  }
  const pieceOf = [];
  for (let i = 0; i < 54; i++) { pieceOf[i] = null; CF.forEach((f, c) => { if (f.includes(i)) pieceOf[i] = ['c', c]; }); EF.forEach((f, e) => { if (f.includes(i)) pieceOf[i] = ['e', e]; }); }

  // ---- skins ----
  let skin = 'classic', palette = {...BASE}, carbon = null;
  let shown = solved(), highlight = null, zoom = 1, gyroTarget = null, onDbl = null;
  const dim = new THREE.Color(0x3b404c), tmpC = new THREE.Color();
  function recolor() {
    const f = toFacelets(shown);
    for (let i = 0; i < 54; i++) {
      const col = new THREE.Color(palette[f[i]]), p = pieceOf[i];
      if (highlight) {
        let on;
        if (!p) on = highlight.has('center');
        else on = highlight.has(p[0] + (p[0] === 'c' ? shown.cp[p[1]] : shown.ep[p[1]])) || highlight.has(p[0] === 'c' ? 'corners' : 'edges');
        if (!on) col.lerp(dim, 0.9);
      }
      const m = stickers[i].material; m.color.copy(col);
      m.userData.baseEmissive = skin === 'neon' ? col.clone().multiplyScalar(0.85) : new THREE.Color(0);
      if (!m.userData.flash) m.emissive.copy(m.userData.baseEmissive);
    }
  }
  // frosted micro-texture: tiny roughness variation like real moulded plastic
  const frost = (() => { const c = document.createElement('canvas'); c.width = c.height = 128; const g = c.getContext('2d'), d = g.createImageData(128, 128);
    for (let i = 0; i < d.data.length; i += 4) { const v = 205 + Math.random() * 50; d.data[i] = d.data[i + 1] = d.data[i + 2] = v; d.data[i + 3] = 255; }
    g.putImageData(d, 0, 0); const t = new THREE.CanvasTexture(c); t.wrapS = t.wrapT = THREE.RepeatWrapping; return t; })();
  function applySkin(id) {
    skin = SKINS.some(s => s.id === id) ? id : 'classic';
    const setBody = o => { bodyMat.setValues(Object.assign({color: 0x14171e, metalness: 0.25, roughness: 0.38, clearcoat: 0.6, clearcoatRoughness: 0.25, iridescence: 0, map: null, emissive: 0x000000}, o)); bodyMat.needsUpdate = true; };
    let st = {metalness: 0.02, roughness: 0.3, clearcoat: 0.8, clearcoatRoughness: 0.12, iridescence: 0, envMapIntensity: 0.45, roughnessMap: frost};
    palette = {...BASE}; let geo = geoSticker;
    if (skin === 'classic') setBody({});
    if (skin === 'real') { setBody({color: 0x1d2027, metalness: 0, roughness: 0.72, clearcoat: 0}); geo = geoStickerless; palette = {U: 0xffd400, D: 0xf6f6f1, F: 0x12c457, B: 0x1660e8, R: 0xff690a, L: 0xe51d3a}; st = {...st, roughness: 0.48, clearcoat: 0.15, clearcoatRoughness: 0.5, envMapIntensity: 0.35}; }
    if (skin === 'stickerless') { setBody({color: 0x2a2d35, roughness: 0.5, clearcoat: 0.2}); geo = geoStickerless; palette = {U: 0xffe100, D: 0xffffff, F: 0x00d26a, B: 0x1a7bff, R: 0xff7a00, L: 0xff2a4a}; st = {...st, roughness: 0.32, clearcoat: 0.5}; }
    if (skin === 'chrome') { setBody({color: 0xdfe5ee, metalness: 1, roughness: 0.12, clearcoat: 1}); st = {...st, metalness: 0.55, roughness: 0.16}; }
    if (skin === 'gold') { setBody({color: 0xd9a948, metalness: 1, roughness: 0.22, clearcoat: 1}); st = {...st, metalness: 0.35, roughness: 0.2, iridescence: 0.4}; }
    if (skin === 'pearl') { setBody({color: 0xf4f1f8, metalness: 0.1, roughness: 0.2, clearcoat: 1, iridescence: 1}); st = {...st, iridescence: 0.6}; }
    if (skin === 'carbon') { carbon = carbon || carbonTexture(); setBody({color: 0xffffff, map: carbon, metalness: 0.45, roughness: 0.3, clearcoat: 1}); }
    if (skin === 'neon') { setBody({color: 0x07080c, metalness: 0.3, roughness: 0.5, clearcoat: 0.3}); st = {...st, roughness: 0.4}; }
    for (const s of stickers) { s.geometry = geo; s.material.setValues(st); s.material.needsUpdate = true; }
    recolor();
  }

  // ---- arrows: translucent ring + flowing chevrons around the turning layer ----
  const arrowG = new THREE.Group(); cubeG.add(arrowG);
  const ringMat = new THREE.MeshBasicMaterial({color: 0x6b2cff, transparent: true, opacity: 0.35, depthWrite: false});
  const chevMat = new THREE.MeshBasicMaterial({color: 0x6b2cff});
  const tipMat = new THREE.MeshBasicMaterial({color: 0xffffff});
  const chevGeo = new THREE.ConeGeometry(0.17, 0.36, 20), tipGeo = new THREE.ConeGeometry(0.08, 0.17, 14);
  let arrow = null, ghostOn = true, ghostT0 = 0, ghostAttached = null;
  function clearArrow() { for (const c of [...arrowG.children]) { arrowG.remove(c); if (c.userData.own) c.geometry.dispose(); } arrow = null; }
  function showArrow(m, color) {
    clearArrow(); if (m == null || m < 0) return;
    const col = color != null ? color : 0x6b2cff; ringMat.color.setHex(col); chevMat.color.setHex(col);
    const [ax, sg, ci, lv] = AXIS[FACES[(m / 3) | 0]], k = m % 3;
    const o = [0, 1, 2].filter(i => i !== ci), hs = 1.58, rr = 0.36, pts = [];
    const P = (u, v) => { const p = [0, 0, 0]; p[ci] = lv; p[o[0]] = u; p[o[1]] = v; return new THREE.Vector3(p[0], p[1], p[2]); };
    const c = hs - rr;
    for (let q = 0; q < 4; q++) {
      const cx = q === 0 || q === 3 ? c : -c, cy = q < 2 ? c : -c, a0 = q * Math.PI / 2;
      for (let j = 0; j <= 8; j++) { const a = a0 + j / 8 * Math.PI / 2; pts.push(P(cx + rr * Math.cos(a), cy + rr * Math.sin(a))); }
    }
    const curve = new THREE.CatmullRomCurve3(pts, true, 'centripetal');
    const tube = new THREE.Mesh(new THREE.TubeGeometry(curve, 120, 0.06, 10, true), ringMat); tube.userData.own = true; arrowG.add(tube);
    const w = new THREE.Vector3(); w[ax] = sg * (k === 2 ? -1 : 1);
    const p0 = curve.getPointAt(0), t0 = curve.getTangentAt(0), want = new THREE.Vector3().crossVectors(w, p0);
    const dir = t0.dot(want) >= 0 ? 1 : -1;
    const n = 7, chevs = [];
    for (let i = 0; i < n * (k === 1 ? 2 : 1); i++) {
      const cone = new THREE.Mesh(chevGeo, chevMat), tip = new THREE.Mesh(tipGeo, tipMat);
      arrowG.add(cone, tip); chevs.push({cone, tip, u0: (k === 1 ? Math.floor(i / 2) + (i % 2) * 0.32 : i) / n});
    }
    arrow = {curve, dir, chevs, m, speed: k === 1 ? 0.34 : 0.22};
    ghostT0 = performance.now();
  }
  const up = new THREE.Vector3(0, 1, 0), tv = new THREE.Vector3(), nv = new THREE.Vector3();
  function updateArrow(now) {
    if (!arrow) return;
    const s = (now / 1000) * arrow.speed * arrow.dir;
    for (const ch of arrow.chevs) {
      let u = (ch.u0 + s) % 1; if (u < 0) u += 1;
      const p = arrow.curve.getPointAt(u); tv.copy(arrow.curve.getTangentAt(u)).multiplyScalar(arrow.dir);
      ch.cone.position.copy(p); ch.cone.quaternion.setFromUnitVectors(up, tv);
      nv.copy(p).normalize();
      ch.tip.position.copy(p).addScaledVector(tv, 0.08).addScaledVector(nv, 0.07); ch.tip.quaternion.copy(ch.cone.quaternion);
    }
  }
  function updateGhost(now) {
    if (!ghostOn || !arrow || anim || queue.length) { ghostDetach(); return; }
    const m = arrow.m, k = m % 3, [ax, sg, ci, lv] = AXIS[FACES[(m / 3) | 0]];
    if (ghostAttached !== m) { ghostDetach(); for (const c of cubies) if (c.userData.home[ci] === lv) pivot.attach(c); ghostAttached = m; }
    const t = ((now - ghostT0) / 1000) % 1.7, max = 0.24 * (k === 1 ? 1.4 : 1);
    let a = 0; if (t < 0.4) a = Math.sin(t / 0.4 * Math.PI / 2); else if (t < 0.65) a = 1; else if (t < 1.05) a = Math.cos((t - 0.65) / 0.4 * Math.PI / 2);
    pivot.rotation.set(0, 0, 0); pivot.rotation[ax] = sg * (k === 2 ? -1 : 1) * max * a;
  }

  // ---- feedback flash on a layer ----
  const flashes = [];
  function flashLayer(m, color) {
    const [, , ci, lv] = AXIS[FACES[(m / 3) | 0]], col = new THREE.Color(color), t0 = performance.now();
    for (const s of stickers) if (s.userData.layer[ci] === lv) { s.material.userData.flash = true; flashes.push({s, col, t0}); }
  }
  function updateFlashes(now) {
    for (let i = flashes.length - 1; i >= 0; i--) {
      const f = flashes[i], t = (now - f.t0) / 560, m = f.s.material;
      if (t >= 1) { m.userData.flash = false; m.emissive.copy(m.userData.baseEmissive || tmpC.setRGB(0, 0, 0)); flashes.splice(i, 1); continue; }
      m.emissive.copy(f.col).multiplyScalar(0.85 * (1 - t) * (1 - t));
      if (m.userData.baseEmissive) m.emissive.add(m.userData.baseEmissive);
    }
  }

  function resize() {
    const w = host.clientWidth || 1, hh = host.clientHeight || 1;
    renderer.setSize(w, hh, false);
    camera.aspect = w / hh;
    const fit = Math.max(10.5, 10.5 / Math.min(1.1, camera.aspect));
    camera.position.set(0, 0, fit / zoom); camera.updateProjectionMatrix();
  }
  new ResizeObserver(resize).observe(host); resize();

  const queue = []; let anim = null, speed = 1, onDone = null;
  function reset() { for (const c of cubies) { cubeG.attach(c); c.position.set(...c.userData.home); c.rotation.set(0, 0, 0); } pivot.rotation.set(0, 0, 0); }
  function ghostDetach() { if (ghostAttached != null) { reset(); ghostAttached = null; } }
  function start(item) {
    ghostDetach();
    const {m, fast, dur: d} = item, k = m % 3, [ax, sg, ci, lv] = AXIS[FACES[(m / 3) | 0]];
    for (const c of cubies) if (c.userData.home[ci] === lv) pivot.attach(c);
    let dur = d || (fast ? 85 : (k === 1 ? 400 : 280) / speed);
    if (queue.length > 2) dur = Math.min(dur, 60);
    anim = {m, ax, target: sg * (k === 0 ? 1 : k === 1 ? 2 : -1) * Math.PI / 2, t0: performance.now(), dur, fb: item.fb};
  }
  function finish(apply) {
    const a = anim; if (apply) shown = mult(shown, MOVES[a.m]); anim = null; reset(); recolor();
    if (apply && a.fb) flashLayer(a.m, a.fb);
    if (apply && onDone) onDone(a.m);
  }
  // gestures
  let drag = null, autoSpin = false;
  host.addEventListener('pointerdown', e => { if (gyroTarget) return; drag = {x: e.clientX, y: e.clientY, rx: root.rotation.x, ry: root.rotation.y}; try { host.setPointerCapture(e.pointerId); } catch (er) {} });
  host.addEventListener('pointermove', e => { if (!drag) return; root.rotation.y = drag.ry + (e.clientX - drag.x) * 0.01; root.rotation.x = Math.max(-1.4, Math.min(1.4, drag.rx + (e.clientY - drag.y) * 0.01)); });
  host.addEventListener('pointerup', () => drag = null);
  host.addEventListener('pointercancel', () => drag = null);
  host.addEventListener('dblclick', () => { if (onDbl) onDbl(); else root.rotation.copy(viewRot); });
  let running = true, last = performance.now(), floatK = 0, popT = 0, fAcc = 0, fN = 0, gyroRate = 0, gyroT = 0;
  const gyroAxis = new THREE.Vector3(0, 1, 0), gPred = new THREE.Quaternion(), gTmpQ = new THREE.Quaternion();
  (function loop(now) {
    requestAnimationFrame(loop);
    if (!running) return;
    const dt = Math.min(0.05, (now - last) / 1000); last = now;
    // keep 60 fps: lower the render resolution if frames are slow, raise it back when there is headroom
    fAcc += dt; fN++; if (fN === 90) { const avg = fAcc / fN; fAcc = 0; fN = 0; const nd = avg > 0.021 ? Math.max(1.25, dpr - 0.25) : dpr; if (nd !== dpr) { dpr = nd; renderer.setPixelRatio(dpr); resize(); } }
    if (!anim && queue.length) { const it = queue.shift(); if (queue.length > 6) { while (queue.length) { shown = mult(shown, MOVES[it.m]); const n = queue.shift(); it.m = n.m; it.fb = n.fb; } } start(it); }
    if (anim) {
      const t = Math.min(1, (performance.now() - anim.t0) / anim.dur), e = 1 - Math.pow(1 - t, 3);
      pivot.rotation.set(0, 0, 0); pivot.rotation[anim.ax] = anim.target * e;
      if (t >= 1) finish(true);
    } else updateGhost(now);
    updateArrow(now); updateFlashes(now);
    if (arrow) ringMat.opacity = 0.3 + 0.12 * Math.sin(now / 180);
    if (autoSpin && !drag) spin.rotation.y += dt * 0.35;
    // alive: gentle float + sway when nobody is holding it, and a springy pop on screen change
    const fl = !gyroTarget && !drag ? 1 : 0; floatK += (fl - floatK) * Math.min(1, dt * 3);
    root.position.y = floatK * Math.sin(now / 950) * 0.07; spin.rotation.x = floatK * Math.sin(now / 1400) * 0.035; spin.rotation.z = floatK * Math.sin(now / 1700) * 0.02;
    shadow.scale.setScalar(1 - root.position.y * 0.6); shadow.material.opacity = 1 - root.position.y * 2;
    if (popT) { const k = (now - popT) / 1000; if (k > 1.2) { popT = 0; root.scale.setScalar(1); } else root.scale.setScalar(1 + 0.07 * Math.exp(-k * 5) * Math.sin(k * 18)); }
    if (gyroTarget) { const age = Math.min(70, performance.now() - gyroT); gPred.copy(gyroTarget); if (gyroRate > 0) gPred.premultiply(gTmpQ.setFromAxisAngle(gyroAxis, gyroRate * age)); root.quaternion.slerp(gPred, 1 - Math.exp(-dt * 38)); }
    renderer.render(scene, camera);
  })(performance.now());
  applySkin('classic');

  return {
    get state() { return shown; },
    pop() { popT = performance.now(); },
    move(m, fast, fb, dur) { queue.push({m, fast, fb, dur}); },
    snap(state) { queue.length = 0; if (anim) finish(false); ghostDetach(); shown = state; recolor(); },
    idle() { return !anim && !queue.length; },
    setHighlight(set) { highlight = set; recolor(); },
    setSpeed(s) { speed = s; },
    resetView() { root.rotation.copy(viewRot); spin.rotation.set(0, 0, 0); },
    setView(v) { viewRot = v === 'bottom' ? new THREE.Euler(-0.62, -0.72, 0) : defaultRot; if (!gyroTarget) { root.rotation.copy(viewRot); spin.rotation.set(0, 0, 0); } },
    setAutoSpin(on) { autoSpin = on; if (!on) spin.rotation.set(0, 0, 0); },
    setZoom(z) { zoom = z; resize(); },
    setQuaternion(q) { if (q) root.quaternion.copy(q); else root.rotation.copy(viewRot); },
    setGyroTarget(q, axis, rate) { if (q) { if (!gyroTarget) gyroTarget = q.clone(); else gyroTarget.copy(q); gyroRate = axis ? rate || 0 : 0; if (axis) gyroAxis.copy(axis); gyroT = performance.now(); } else { gyroTarget = null; gyroRate = 0; root.rotation.copy(viewRot); } },
    gyroActive() { return !!gyroTarget; },
    defaultQuat() { return new THREE.Quaternion().setFromEuler(defaultRot); },
    onDoubleTap(fn) { onDbl = fn; },
    onMoveDone(fn) { onDone = fn; },
    showArrow, flashLayer,
    setGhost(on) { ghostOn = on; if (!on) ghostDetach(); },
    setLetters(on) { for (const l of letters) l.visible = on; },
    setSkin: applySkin, get skin() { return skin; },
    THREE,
    pause(p) { running = !p; },
  };
}
