// Three.js cube renderer with fast move animation
import * as THREE from 'three';
import {FACES, MOVES, CF, EF, mult, solved, toFacelets, faceletGeo} from './core.js';

const COLORS = {U: 0xffd21f, D: 0xf6f7fa, F: 0x12b85c, B: 0x1f6fe8, R: 0xff6a1a, L: 0xe2263c};
const AXIS = {U:['y',-1,1,1], D:['y',1,1,-1], R:['x',-1,0,1], L:['x',1,0,-1], F:['z',-1,2,1], B:['z',1,2,-1]};

export function createCube3D(host) {
  const renderer = new THREE.WebGLRenderer({antialias: true, alpha: true, powerPreference: 'high-performance'});
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.75));
  host.appendChild(renderer.domElement);
  const scene = new THREE.Scene();
  scene.add(new THREE.HemisphereLight(0xffffff, 0xc9d8ff, 2.3));
  const key = new THREE.DirectionalLight(0xffffff, 1.7); key.position.set(4, 8, 6); scene.add(key);
  const rim = new THREE.DirectionalLight(0xffc6ea, 0.7); rim.position.set(-6, -2, -4); scene.add(rim);
  const camera = new THREE.PerspectiveCamera(30, 1, 0.1, 100);
  const root = new THREE.Group(); scene.add(root);
  const spin = new THREE.Group(); root.add(spin);
  const cubeG = new THREE.Group(); spin.add(cubeG);
  const pivot = new THREE.Group(); cubeG.add(pivot);
  const defaultRot = new THREE.Euler(0.5, -0.72, 0);
  root.rotation.copy(defaultRot);

  const cubies = [], stickers = new Array(54), at = {};
  const bodyMat = new THREE.MeshStandardMaterial({color: 0x14171e, roughness: 0.45, metalness: 0.3});
  const boxGeo = new THREE.BoxGeometry(0.97, 0.97, 0.97);
  const shp = new THREE.Shape(), h = 0.43, r = 0.15;
  shp.moveTo(-h + r, -h); shp.lineTo(h - r, -h); shp.quadraticCurveTo(h, -h, h, -h + r); shp.lineTo(h, h - r); shp.quadraticCurveTo(h, h, h - r, h);
  shp.lineTo(-h + r, h); shp.quadraticCurveTo(-h, h, -h, h - r); shp.lineTo(-h, -h + r); shp.quadraticCurveTo(-h, -h, -h + r, -h);
  const stGeo = new THREE.ShapeGeometry(shp, 6);
  for (let x = -1; x <= 1; x++) for (let y = -1; y <= 1; y++) for (let z = -1; z <= 1; z++) {
    if (!x && !y && !z) continue;
    const g = new THREE.Group(); g.position.set(x, y, z); g.userData.home = [x, y, z];
    g.add(new THREE.Mesh(boxGeo, bodyMat)); cubeG.add(g); cubies.push(g); at[[x, y, z].join()] = g;
  }
  for (let i = 0; i < 54; i++) {
    const geo = faceletGeo(i), n = new THREE.Vector3(...geo.n);
    const m = new THREE.Mesh(stGeo, new THREE.MeshStandardMaterial({color: 0xffffff, roughness: 0.3, metalness: 0.02}));
    m.position.copy(n.clone().multiplyScalar(0.487)); m.lookAt(n.clone().multiplyScalar(2));
    at[geo.p.join()].add(m); stickers[i] = m;
  }
  const pieceOf = [];
  for (let i = 0; i < 54; i++) { pieceOf[i] = null; CF.forEach((f, c) => { if (f.includes(i)) pieceOf[i] = ['c', c]; }); EF.forEach((f, e) => { if (f.includes(i)) pieceOf[i] = ['e', e]; }); }

  let shown = solved(), highlight = null, zoom = 1, gyroTarget = null, onDbl = null;
  // ---- move arrows: a ring hugging the turning layer, with heads showing the direction ----
  const arrowG = new THREE.Group(); cubeG.add(arrowG);
  const arrowMat = new THREE.MeshBasicMaterial({color: 0x6b2cff, transparent: true, opacity: 1});
  const headMat = new THREE.MeshBasicMaterial({color: 0xffffff});
  const glowMat = new THREE.MeshBasicMaterial({color: 0xb69cff, transparent: true, opacity: 0.22, depthWrite: false});
  function clearArrow() { for (const c of [...arrowG.children]) { arrowG.remove(c); if (c.geometry) c.geometry.dispose(); } }
  function showArrow(m) {
    clearArrow(); if (m == null || m < 0) return;
    const [ax, sg, ci, lv] = AXIS[FACES[(m / 3) | 0]], k = m % 3;
    const o = [0, 1, 2].filter(i => i !== ci), hs = 1.56, rr = 0.34, pts = [];
    const P = (u, v) => { const p = [0, 0, 0]; p[ci] = lv; p[o[0]] = u; p[o[1]] = v; return new THREE.Vector3(p[0], p[1], p[2]); };
    const c = hs - rr;
    for (let q = 0; q < 4; q++) {
      const cx = q === 0 || q === 3 ? c : -c, cy = q < 2 ? c : -c, a0 = q * Math.PI / 2;
      for (let j = 0; j <= 8; j++) { const a = a0 + j / 8 * Math.PI / 2; pts.push(P(cx + rr * Math.cos(a), cy + rr * Math.sin(a))); }
    }
    const curve = new THREE.CatmullRomCurve3(pts, true, 'centripetal');
    arrowG.add(new THREE.Mesh(new THREE.TubeGeometry(curve, 120, 0.075, 10, true), arrowMat));
    arrowG.add(new THREE.Mesh(new THREE.TubeGeometry(curve, 120, 0.16, 10, true), glowMat));
    const w = new THREE.Vector3(); w[ax] = sg * (k === 2 ? -1 : 1);
    const heads = k === 1 ? [-0.26, 0.26] : [0];
    for (const [u, v] of [[hs, 0], [-hs, 0], [0, hs], [0, -hs]]) {
      const p = P(u, v), t = new THREE.Vector3().crossVectors(w, p).normalize();
      for (const off of heads) {
        const cone = new THREE.Mesh(new THREE.ConeGeometry(0.23, 0.46, 20), arrowMat);
        cone.position.copy(p).addScaledVector(t, off); cone.quaternion.setFromUnitVectors(new THREE.Vector3(0, 1, 0), t);
        const tip = new THREE.Mesh(new THREE.ConeGeometry(0.11, 0.22, 14), headMat);
        tip.position.copy(cone.position).addScaledVector(t, 0.07).addScaledVector(p.clone().normalize(), 0.06); tip.quaternion.copy(cone.quaternion);
        arrowG.add(cone, tip);
      }
    }
  }
  const dim = new THREE.Color(0x3b404c);
  function recolor() {
    const f = toFacelets(shown);
    for (let i = 0; i < 54; i++) {
      const col = new THREE.Color(COLORS[f[i]]), p = pieceOf[i];
      if (highlight) {
        let on;
        if (!p) on = highlight.has('center');
        else on = highlight.has(p[0] + (p[0] === 'c' ? shown.cp[p[1]] : shown.ep[p[1]])) || highlight.has(p[0] === 'c' ? 'corners' : 'edges');
        if (!on) col.lerp(dim, 0.9);
      }
      stickers[i].material.color.copy(col);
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

  const queue = []; let anim = null, speed = 1;
  function reset() { for (const c of cubies) { cubeG.attach(c); c.position.set(...c.userData.home); c.rotation.set(0, 0, 0); } pivot.rotation.set(0, 0, 0); }
  function start(item) {
    const {m, fast} = item, k = m % 3, [ax, sg, ci, lv] = AXIS[FACES[(m / 3) | 0]];
    for (const c of cubies) if (c.userData.home[ci] === lv) pivot.attach(c);
    let dur = fast ? 75 : (k === 1 ? 380 : 260) / speed;
    if (queue.length > 2) dur = Math.min(dur, 60);
    anim = {m, ax, target: sg * (k === 0 ? 1 : k === 1 ? 2 : -1) * Math.PI / 2, t0: performance.now(), dur};
  }
  function finish(apply) { if (apply) shown = mult(shown, MOVES[anim.m]); anim = null; reset(); recolor(); }
  // gestures
  let drag = null, autoSpin = false;
  host.addEventListener('pointerdown', e => { if (gyroTarget) return; drag = {x: e.clientX, y: e.clientY, rx: root.rotation.x, ry: root.rotation.y}; try { host.setPointerCapture(e.pointerId); } catch (er) {} });
  host.addEventListener('pointermove', e => { if (!drag) return; root.rotation.y = drag.ry + (e.clientX - drag.x) * 0.01; root.rotation.x = Math.max(-1.4, Math.min(1.4, drag.rx + (e.clientY - drag.y) * 0.01)); });
  host.addEventListener('pointerup', () => drag = null);
  host.addEventListener('pointercancel', () => drag = null);
  host.addEventListener('dblclick', () => { if (onDbl) onDbl(); else root.rotation.copy(defaultRot); });
  let running = true, last = performance.now();
  (function loop(now) {
    requestAnimationFrame(loop);
    if (!running) return;
    const dt = Math.min(0.05, (now - last) / 1000); last = now;
    if (!anim && queue.length) { const it = queue.shift(); if (queue.length > 6) { while (queue.length) { shown = mult(shown, MOVES[it.m]); const n = queue.shift(); it.m = n.m; } } start(it); }
    if (anim) {
      const t = Math.min(1, (performance.now() - anim.t0) / anim.dur), e = 1 - Math.pow(1 - t, 3);
      pivot.rotation[anim.ax] = anim.target * e;
      if (t >= 1) finish(true);
    }
    if (autoSpin && !drag) spin.rotation.y += dt * 0.35;
    if (gyroTarget) root.quaternion.slerp(gyroTarget, 1 - Math.exp(-dt * 32));
    if (arrowG.children.length) { const k = 0.8 + 0.2 * Math.sin(now / 160); arrowMat.opacity = k; glowMat.opacity = 0.3 * k; }
    renderer.render(scene, camera);
  })(performance.now());

  return {
    get state() { return shown; },
    move(m, fast) { queue.push({m, fast}); },
    snap(state) { queue.length = 0; if (anim) finish(false); shown = state; recolor(); },
    idle() { return !anim && !queue.length; },
    setHighlight(set) { highlight = set; recolor(); },
    setSpeed(s) { speed = s; },
    resetView() { root.rotation.copy(defaultRot); spin.rotation.set(0, 0, 0); },
    setAutoSpin(on) { autoSpin = on; if (!on) spin.rotation.set(0, 0, 0); },
    setZoom(z) { zoom = z; resize(); },
    setQuaternion(q) { if (q) root.quaternion.copy(q); else root.rotation.copy(defaultRot); },
    setGyroTarget(q) { if (q) { if (!gyroTarget) gyroTarget = q.clone(); else gyroTarget.copy(q); } else { gyroTarget = null; root.rotation.copy(defaultRot); } },
    gyroActive() { return !!gyroTarget; },
    onDoubleTap(fn) { onDbl = fn; },
    showArrow,
    defaultQuat() { return new THREE.Quaternion().setFromEuler(defaultRot); },
    THREE,
    pause(p) { running = !p; },
  };
}
