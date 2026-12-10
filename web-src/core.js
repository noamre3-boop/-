// ===== Cube core: cubie model, parsing, CFOP solver =====
const FACES = 'URFDLB';
const SUF = ['', '2', "'"];
const _CP = {U:[3,0,1,2,4,5,6,7],R:[4,1,2,0,7,5,6,3],F:[1,5,2,3,0,4,6,7],D:[0,1,2,3,5,6,7,4],L:[0,2,6,3,4,1,5,7],B:[0,1,3,7,4,5,2,6]};
const _CO = {U:[0,0,0,0,0,0,0,0],R:[2,0,0,1,1,0,0,2],F:[1,2,0,0,2,1,0,0],D:[0,0,0,0,0,0,0,0],L:[0,1,2,0,0,2,1,0],B:[0,0,1,2,0,0,2,1]};
const _EP = {U:[3,0,1,2,4,5,6,7,8,9,10,11],R:[8,1,2,3,11,5,6,7,4,9,10,0],F:[0,9,2,3,4,8,6,7,1,5,10,11],D:[0,1,2,3,5,6,7,4,8,9,10,11],L:[0,1,10,3,4,5,9,7,8,2,6,11],B:[0,1,2,11,4,5,6,10,8,9,3,7]};
const _EO = {U:[0,0,0,0,0,0,0,0,0,0,0,0],R:[0,0,0,0,0,0,0,0,0,0,0,0],F:[0,1,0,0,0,1,0,0,1,1,0,0],D:[0,0,0,0,0,0,0,0,0,0,0,0],L:[0,0,0,0,0,0,0,0,0,0,0,0],B:[0,0,0,1,0,0,0,1,0,0,1,1]};

function solved() { return {cp:[0,1,2,3,4,5,6,7],co:[0,0,0,0,0,0,0,0],ep:[0,1,2,3,4,5,6,7,8,9,10,11],eo:[0,0,0,0,0,0,0,0,0,0,0,0]}; }
function mult(a, b) {
  const r = {cp:[],co:[],ep:[],eo:[]};
  for (let i = 0; i < 8; i++) { r.cp[i] = a.cp[b.cp[i]]; r.co[i] = (a.co[b.cp[i]] + b.co[i]) % 3; }
  for (let i = 0; i < 12; i++) { r.ep[i] = a.ep[b.ep[i]]; r.eo[i] = (a.eo[b.ep[i]] + b.eo[i]) % 2; }
  return r;
}
const MOVES = []; // 18 cubie moves, index f*3+k (k:0=cw,1=2,2=ccw)
for (let f = 0; f < 6; f++) {
  const F = FACES[f], base = {cp:_CP[F],co:_CO[F],ep:_EP[F],eo:_EO[F]};
  let m = base; MOVES.push(m); m = mult(m, base); MOVES.push(m); m = mult(m, base); MOVES.push(m);
}
const moveName = m => FACES[(m/3)|0] + SUF[m%3];
function applyMoves(s, ms) { for (const m of ms) s = mult(s, MOVES[m]); return s; }
function isSolved(s) { for (let i=0;i<8;i++) if (s.cp[i]!==i||s.co[i]) return false; for (let i=0;i<12;i++) if (s.ep[i]!==i||s.eo[i]) return false; return true; }
function invertMoves(ms) { return ms.slice().reverse().map(m => (m - m%3) + (2 - m%3)); }

// ---- notation parsing (with wide/slice/rotations → fixed-centre face moves) ----
function rot(map, axis) { // returns new label->face map after rotation (quarter)
  const n = Object.assign({}, map);
  if (axis === 'x') { n.U = map.F; n.F = map.D; n.D = map.B; n.B = map.U; }
  if (axis === 'y') { n.F = map.R; n.R = map.B; n.B = map.L; n.L = map.F; }
  if (axis === 'z') { n.R = map.U; n.D = map.R; n.L = map.D; n.U = map.L; }
  return n;
}
const WIDE = { r:[['L',1],['x',1]], l:[['R',1],['x',-1]], u:[['D',1],['y',1]], d:[['U',1],['y',-1]], f:[['B',1],['z',1]], b:[['F',1],['z',-1]],
  M:[['R',1],['L',-1],['x',-1]], E:[['U',1],['D',-1],['y',-1]], S:[['F',-1],['B',1],['z',1]] };
function parseAlg(str) {
  const out = []; let map = {U:'U',R:'R',F:'F',D:'D',L:'L',B:'B'};
  const toks = (str || '').replace(/[’`]/g, "'").match(/[URFDLBurfdlbMESxyz]w?[2']*\d*'?/g) || [];
  for (let t of toks) {
    let base = t[0]; if (t[1] === 'w') base = base.toLowerCase();
    const rest = t.slice(1).replace('w', '');
    let amt = 1; if (rest.includes('2')) amt = 2; if (rest.includes("'")) amt = amt === 2 ? 2 : 3;
    const doFace = (L, a) => { const f = FACES.indexOf(map[L]); const k = ((a % 4) + 4) % 4; if (k) out.push(f*3 + (k===1?0:k===2?1:2)); };
    const doRot = (ax, a) => { const k = ((a % 4) + 4) % 4; for (let i=0;i<k;i++) map = rot(map, ax); };
    if ('URFDLB'.includes(base)) doFace(base, amt);
    else if ('xyz'.includes(base)) doRot(base, amt);
    else if (WIDE[base]) for (const [p, s] of WIDE[base]) { if ('xyz'.includes(p)) doRot(p, s*amt); else doFace(p, s*amt); }
  }
  return out;
}
function simplify(ms) { // merge same-face consecutive moves (also across opposite face)
  const out = [];
  for (const m of ms) {
    const f = (m/3)|0, k = m%3===0?1:m%3===1?2:3;
    let j = out.length - 1;
    if (j >= 0 && ((out[j]/3)|0) !== f && ((out[j]/3)|0) % 3 === f % 3 && j >= 1 && ((out[j-1]/3)|0) === f) j = j - 1; // U D U
    else if (!(j >= 0 && ((out[j]/3)|0) === f)) { out.push(m); continue; }
    const pk = out[j]%3===0?1:out[j]%3===1?2:3, nk = (pk + k) % 4;
    if (nk === 0) out.splice(j, 1); else out[j] = f*3 + (nk===1?0:nk===2?1:2);
  }
  return out;
}
const fmt = ms => ms.map(moveName).join(' ');
// WCA (white top, green front) scramble → our frame (yellow top) via z2
function wcaToOurs(ms) { const map = [3,4,2,0,1,5]; return ms.map(m => map[(m/3)|0]*3 + m%3); }

// ---- facelets ----
const CF = [[8,9,20],[6,18,38],[0,36,47],[2,45,11],[29,26,15],[27,44,24],[33,53,42],[35,17,51]];
const EF = [[5,10],[7,19],[3,37],[1,46],[32,16],[28,25],[30,43],[34,52],[23,12],[21,41],[50,39],[48,14]];
const CC = ['URF','UFL','ULB','UBR','DFR','DLF','DBL','DRB'];
const EC = ['UR','UF','UL','UB','DR','DF','DL','DB','FR','FL','BL','BR'];
function toFacelets(s) {
  const f = []; for (let i = 0; i < 6; i++) for (let j = 0; j < 9; j++) f[i*9+j] = FACES[i];
  for (let i = 0; i < 8; i++) for (let n = 0; n < 3; n++) f[CF[i][(n + s.co[i]) % 3]] = CC[s.cp[i]][n];
  for (let i = 0; i < 12; i++) for (let n = 0; n < 2; n++) f[EF[i][(n + s.eo[i]) % 2]] = EC[s.ep[i]][n];
  return f.join('');
}
function fromFacelets(str) { // returns state or null
  const s = {cp:[],co:[],ep:[],eo:[]};
  for (let i = 0; i < 8; i++) {
    let o = 0; for (; o < 3; o++) if (str[CF[i][o]] === 'U' || str[CF[i][o]] === 'D') break;
    if (o === 3) return null;
    const c1 = str[CF[i][(o+1)%3]], c2 = str[CF[i][(o+2)%3]];
    let j = 0; for (; j < 8; j++) if (CC[j][1] === c1 && CC[j][2] === c2) break;
    if (j === 8) return null; s.cp[i] = j; s.co[i] = o % 3;
  }
  for (let i = 0; i < 12; i++) {
    let j = 0, ok = false;
    for (; j < 12; j++) {
      if (str[EF[i][0]] === EC[j][0] && str[EF[i][1]] === EC[j][1]) { s.ep[i] = j; s.eo[i] = 0; ok = true; break; }
      if (str[EF[i][0]] === EC[j][1] && str[EF[i][1]] === EC[j][0]) { s.ep[i] = j; s.eo[i] = 1; ok = true; break; }
    }
    if (!ok) return null;
  }
  return s;
}
// facelet index → 3D position + normal (our frame)
function faceletGeo(idx) {
  const f = (idx/9)|0, r = ((idx%9)/3)|0, c = idx%3;
  switch (FACES[f]) {
    case 'U': return {p:[c-1, 1, r-1], n:[0,1,0]};
    case 'R': return {p:[1, 1-r, 1-c], n:[1,0,0]};
    case 'F': return {p:[c-1, 1-r, 1], n:[0,0,1]};
    case 'D': return {p:[c-1, -1, 1-r], n:[0,-1,0]};
    case 'L': return {p:[-1, 1-r, c-1], n:[-1,0,0]};
    case 'B': return {p:[1-c, 1-r, -1], n:[0,0,-1]};
  }
}
// GAN facelets (WCA frame, letters by WCA face) → our facelets
function wcaFaceletsToOurs(w) {
  const key = g => g.p.join(',') + '|' + g.n.join(',');
  const idx = {}; for (let i = 0; i < 54; i++) idx[key(faceletGeo(i))] = i;
  const L = {U:'D', D:'U', R:'L', L:'R', F:'F', B:'B'};
  let out = '';
  for (let i = 0; i < 54; i++) { const g = faceletGeo(i); const wg = {p:[-g.p[0], -g.p[1], g.p[2]], n:[-g.n[0] || 0, -g.n[1] || 0, g.n[2]]}; out += L[w[idx[key(wg)]]]; }
  return out;
}

// ---- piece-coordinate tables ----
const EMOV = [], CMOV = [];
for (let m = 0; m < 18; m++) {
  const M = MOVES[m], et = new Int8Array(24), ct = new Int8Array(24);
  for (let p = 0; p < 12; p++) { const q = M.ep.indexOf(p); for (let o = 0; o < 2; o++) et[p*2+o] = q*2 + (o + M.eo[q]) % 2; }
  for (let p = 0; p < 8; p++) { const q = M.cp.indexOf(p); for (let o = 0; o < 3; o++) ct[p*3+o] = q*3 + (o + M.co[q]) % 3; }
  EMOV.push(et); CMOV.push(ct);
}
const edgeCoord = (s, j) => { const i = s.ep.indexOf(j); return i*2 + s.eo[i]; };
const cornCoord = (s, j) => { const i = s.cp.indexOf(j); return i*3 + s.co[i]; };
// generic 4-piece table: kinds = array of 'e'|'c'
function buildTable(kinds, pieces) {
  const T = new Uint8Array(331776).fill(255);
  const mv = kinds.map(k => k === 'e' ? EMOV : CMOV);
  const s0 = solved(); const start = pieces.map((p, i) => kinds[i] === 'e' ? edgeCoord(s0, p) : cornCoord(s0, p));
  const enc = a => ((a[0]*24 + a[1])*24 + a[2])*24 + a[3];
  let frontier = [enc(start)]; T[frontier[0]] = 0; let d = 0;
  while (frontier.length) {
    const next = [];
    for (const x of frontier) {
      const a = [((x/13824)|0), ((x/576)|0)%24, ((x/24)|0)%24, x%24];
      for (let m = 0; m < 18; m++) {
        const y = ((mv[0][m][a[0]]*24 + mv[1][m][a[1]])*24 + mv[2][m][a[2]])*24 + mv[3][m][a[3]];
        if (T[y] === 255) { T[y] = d + 1; next.push(y); }
      }
    }
    frontier = next; d++;
  }
  return T;
}
const SLOTS = [ // corner, edge, crossA, crossB
  {name:'FR', c:4, e:8, a:4, b:5}, {name:'FL', c:5, e:9, a:5, b:6},
  {name:'BL', c:6, e:10, a:6, b:7}, {name:'BR', c:7, e:11, a:7, b:4} ];
const SLOT_HE = {FR:'ימין-קדימה', FL:'שמאל-קדימה', BL:'שמאל-אחורה', BR:'ימין-אחורה'};
let CROSS_T = null, SLOT_T = null;
function initTables() {
  if (CROSS_T) return;
  CROSS_T = buildTable(['e','e','e','e'], [4,5,6,7]);
  SLOT_T = SLOTS.map(sl => buildTable(['c','e','e','e'], [sl.c, sl.e, sl.a, sl.b]));
}
const skipMove = (m, prev) => {
  if (prev < 0) return false; const f = (m/3)|0, pf = (prev/3)|0;
  return f === pf || (f % 3 === pf % 3 && f < pf);
};
// coords: X = [e4,e5,e6,e7, c4,e8, c5,e9, c6,e10, c7,e11]
function coordsOf(s) { return [edgeCoord(s,4),edgeCoord(s,5),edgeCoord(s,6),edgeCoord(s,7), cornCoord(s,4),edgeCoord(s,8), cornCoord(s,5),edgeCoord(s,9), cornCoord(s,6),edgeCoord(s,10), cornCoord(s,7),edgeCoord(s,11)]; }
const EIDX = {4:0,5:1,6:2,7:3};
function hCross(X) { return CROSS_T[((X[0]*24+X[1])*24+X[2])*24+X[3]]; }
function hSlot(X, i) { const sl = SLOTS[i]; return SLOT_T[i][((X[4+2*i]*24 + X[5+2*i])*24 + X[EIDX[sl.a]])*24 + X[EIDX[sl.b]]]; }
function stepX(X, m) { const Y = new Array(12); for (let i = 0; i < 4; i++) Y[i] = EMOV[m][X[i]]; for (let i = 0; i < 4; i++) { Y[4+2*i] = CMOV[m][X[4+2*i]]; Y[5+2*i] = EMOV[m][X[5+2*i]]; } return Y; }

function solveCross(s) {
  let X = coordsOf(s); const path = []; let prev = -1;
  while (hCross(X) > 0) {
    const h = hCross(X);
    for (let m = 0; m < 18; m++) { if (skipMove(m, prev)) continue; const Y = stepX(X, m); if (hCross(Y) === h - 1) { path.push(m); X = Y; prev = m; break; } }
  }
  return path;
}
// shortest sequence that keeps cross + done slots and solves one more slot
function solveNextPair(s, done, budget) {
  const X0 = coordsOf(s); const todo = [0,1,2,3].filter(i => !done.includes(i));
  const H = X => { let h = hCross(X); for (const i of done) h = Math.max(h, hSlot(X, i)); let mn = 99; for (const i of todo) mn = Math.min(mn, hSlot(X, i)); return Math.max(h, mn); };
  const path = []; let found = -1, nodes = 0;
  function dfs(X, g, lim, prev) {
    const h = H(X); if (h === 0) { for (const i of todo) if (hSlot(X, i) === 0) { found = i; return true; } }
    if (g + h > lim) return false;
    if (++nodes > budget) throw new Error('budget');
    for (let m = 0; m < 18; m++) { if (skipMove(m, prev)) continue; path.push(m); if (dfs(stepX(X, m), g + 1, lim, m)) return true; path.pop(); }
    return false;
  }
  for (let lim = H(X0); lim <= 16; lim++) if (dfs(X0, 0, lim, -1)) return {moves: path.slice(), slot: found};
  return null;
}

// ---- last layer algorithm tables ----
const OLL = ["R U2 R2 F R F' U2 R' F R F'","F R U R' U' F' f R U R' U' f'","f R U R' U' f' U' F R U R' U' F'","f R U R' U' f' U F R U R' U' F'","r' U2 R U R' U r","r U2 R' U' R U' r'","r U R' U R U2 r'","l' U' L U' L' U2 l","R U R' U' R' F R2 U R' U' F'","R U R' U R' F R F' R U2 R'","r U R' U R' F R F' R U2 r'","M' R' U' R U' R' U2 R U' R r'","F U R U' R2 F' R U R U' R'","R' F R U R' F' R F U' F'","r' U' r R' U' R U r' U r","r U r' R U R' U' r U' r'","F R' F' R2 r' U R U' R' U' M'","r U R' U R U2 r2 U' R U' R' U2 r","r' R U R U R' U' M' R' F R F'","r U R' U' M2 U R U' R' U' M'","R U2 R' U' R U R' U' R U' R'","R U2 R2 U' R2 U' R2 U2 R","R2 D' R U2 R' D R U2 R","r U R' U' r' F R F'","F' r U R' U' r' F R","R U2 R' U' R U' R'","R U R' U R U2 R'","r U R' U' r' R U R U' R'","R U R' U' R U' R' F' U' F R U R'","F R' F R2 U' R' U' R U R' F2","R' U' F U R U' R' F' R","L U F' U' L' U L F L'","R U R' U' R' F R F'","R U R2 U' R' F R U R U' F'","R U2 R2 F R F' R U2 R'","L' U' L U' L' U L U L F' L' F","F R' F' R U R U' R'","R U R' U R U' R' U' R' F R F'","L F' L' U' L U F U' L'","R' F R U R' U' F' U R","R U R' U R U2 R' F R U R' U' F'","R' U' R U' R' U2 R F R U R' U' F'","F' U' L' U L F","F U R U' R' F'","F R U R' U' F'","R' U' R' F R F' U R","R' U' R' F R F' R' F R F' U R","F R U R' U' R U R' U' F'","r U' r2 U r2 U r2 U' r","r' U r2 U' r2 U' r2 U r'","F U R U' R' U R U' R' F'","R U R' U R U' B U' B' R'","l' U2 L U L' U' L U L' U l","r U2 R' U' R U R' U' R U' r'","R' F R U R U' R2 F' R2 U' R' U R U R'","r' U' r U' R' U R U' R' U R r' U r","R U R' U' M' U R U' r'"];
const PLL = [["Aa","x R' U R' D2 R U' R' D2 R2 x'"],["Ab","x R2 D2 R U R' D2 R U' R x'"],["E","x' R U' R' D R U R' D' R U R' D R U' R' D' x"],["F","R' U' F' R U R' U' R' F R2 U' R' U' R U R' U R"],["Ga","R2 U R' U R' U' R U' R2 U' D R' U R D'"],["Gb","R' U' R U D' R2 U R' U R U' R U' R2 D"],["Gc","R2 U' R U' R U R' U R2 U D' R U' R' D"],["Gd","R U R' U' D R2 U' R U' R' U R' U R2 D'"],["H","M2 U M2 U2 M2 U M2"],["Ja","x R2 F R F' R U2 r' U r U2 x'"],["Jb","R U R' F' R U R' U' R' F R2 U' R'"],["Na","R U R' U R U R' F' R U R' U' R' F R2 U' R' U2 R U' R'"],["Nb","R' U R U' R' F' U' F R U R' F R' F' R U' R"],["Ra","R U' R' U' R U R D R' U' R D' R' U2 R'"],["Rb","R2 F R U R U' R' F' R U2 R' U2 R"],["T","R U R' U' R' F R2 U' R' U' R U R' F'"],["Ua","M2 U M U2 M' U M2"],["Ub","M2 U' M U2 M' U' M2"],["V","R' U R' U' y R' F' R2 U' R' U R' F R F"],["Y","F R U' R' U' R U R' F' R U R' U' R' F R F'"],["Z","M' U M2 U M2 U M' U2 M2"]];
const AUF = [[], [0], [2], [1]];
const OLL_P = OLL.map(a => parseAlg(a)), PLL_P = PLL.map(([n, a]) => [n, a, parseAlg(a)]);
function llOriented(s) { for (let i = 0; i < 4; i++) if (s.co[i] || s.eo[i]) return false; return true; }
function solveOLL(s) {
  if (llOriented(s)) return {moves: [], name: 'OLL Skip', alg: ''};
  let best = null;
  OLL_P.forEach((a, i) => AUF.forEach(pre => {
    const ms = simplify(pre.concat(a)); const t = applyMoves(s, ms);
    if (llOriented(t) && (!best || ms.length < best.moves.length)) best = {moves: ms, name: 'OLL ' + (i+1), alg: OLL[i], pre};
  }));
  return best;
}
function solvePLL(s) {
  for (const post of AUF) if (isSolved(applyMoves(s, post))) return {moves: post, name: post.length ? 'AUF' : 'PLL Skip', alg: ''};
  let best = null;
  PLL_P.forEach(([n, a, p]) => AUF.forEach(pre => AUF.forEach(post => {
    const ms = simplify(pre.concat(p, post));
    if (isSolved(applyMoves(s, ms)) && (!best || ms.length < best.moves.length)) best = {moves: ms, name: 'PLL ' + n, alg: a, pre};
  })));
  return best;
}
function solveCFOP(s0) {
  initTables();
  const stages = []; let s = s0;
  const cross = solveCross(s); stages.push({key:'cross', title:'צלב (Cross)', moves: cross, info:'הצלב הלבן הכי קצר שיש – ' + cross.length + ' מהלכים (אופטימלי).'});
  s = applyMoves(s, cross);
  const done = [0,1,2,3].filter(i => hSlot(coordsOf(s), i) === 0);
  let k = 1;
  while (done.length < 4) {
    const r = solveNextPair(s, done, 4e6);
    if (!r) throw new Error('F2L failed');
    done.push(r.slot); s = applyMoves(s, r.moves);
    stages.push({key:'f2l'+k, slot:r.slot, before:done.slice(0,-1), title:'F2L זוג ' + k + ' · ' + SLOT_HE[SLOTS[r.slot].name], moves: r.moves, info:'הזוג הכי קל לסגור עכשיו – חריץ ' + SLOT_HE[SLOTS[r.slot].name] + ' (' + SLOTS[r.slot].name + '), ' + r.moves.length + ' מהלכים בלי לשבור את מה שכבר בנוי.'});
    k++;
    // bonus: other slots solved for free
    for (let i = 0; i < 4; i++) if (!done.includes(i) && hSlot(coordsOf(s), i) === 0) { done.push(i); stages.push({key:'f2l'+k, slot:i, before:done.slice(0,-1), title:'F2L זוג ' + k + ' · ' + SLOT_HE[SLOTS[i].name], moves: [], info:'הזוג הזה נסגר לבד – בונוס!'}); k++; }
  }
  const o = solveOLL(s); s = applyMoves(s, o.moves);
  stages.push({key:'oll', title:'OLL · ' + o.name, moves: o.moves, info: o.alg ? 'כיוון השכבה העליונה. אלגוריתם סטנדרטי: ' + o.alg : 'השכבה העליונה כבר מכוונת!', alg: o.alg});
  const p = solvePLL(s); s = applyMoves(s, p.moves);
  stages.push({key:'pll', title:'PLL · ' + p.name, moves: p.moves, info: p.alg ? 'סידור השכבה העליונה. אלגוריתם סטנדרטי: ' + p.alg : 'רק לסובב את השכבה העליונה למקום.', alg: p.alg});
  if (!isSolved(s)) throw new Error('not solved');
  return stages;
}


// ---- extra helpers for app ----
function inverseState(s) {
  const r = {cp:[],co:[],ep:[],eo:[]};
  for (let i = 0; i < 8; i++) { r.cp[s.cp[i]] = i; }
  for (let i = 0; i < 8; i++) { r.co[i] = (3 - s.co[r.cp[i]]) % 3; }
  for (let i = 0; i < 12; i++) { r.ep[s.ep[i]] = i; }
  for (let i = 0; i < 12; i++) { r.eo[i] = s.eo[r.ep[i]]; }
  return r;
}
function sameState(a, b) { for (let i=0;i<8;i++) if (a.cp[i]!==b.cp[i]||a.co[i]!==b.co[i]) return false; for (let i=0;i<12;i++) if (a.ep[i]!==b.ep[i]||a.eo[i]!==b.eo[i]) return false; return true; }
function crossDone(s) { for (let i = 4; i < 8; i++) if (s.ep[i] !== i || s.eo[i]) return false; return true; }
function pairsDone(s) { let n = 0; for (let k = 0; k < 4; k++) { const c = 4 + k, e = 8 + k; if (s.cp[c] === c && !s.co[c] && s.ep[e] === e && !s.eo[e]) n++; } return n; }
function f2lDone(s) { return crossDone(s) && pairsDone(s) === 4; }
function solvedUpToAUF(s) { for (const a of [[], [0], [1], [2]]) if (isSolved(applyMoves(s, a))) return true; return false; }
function moveFromName(n) { const ms = parseAlg(n); return ms.length === 1 ? ms[0] : -1; }
function stateKey(s) { return s.cp.join('') + s.co.join('') + s.ep.join(',') + s.eo.join(''); }
export {FACES, MOVES, CF, EF, SLOTS, SLOT_HE, mult, solved, applyMoves, isSolved, invertMoves, parseAlg, simplify, fmt, moveName,
  wcaToOurs, toFacelets, fromFacelets, faceletGeo, wcaFaceletsToOurs, initTables, solveCross, solveCFOP, solveOLL, solvePLL,
  llOriented, OLL, PLL, inverseState, sameState, crossDone, pairsDone, f2lDone, solvedUpToAUF, moveFromName, stateKey};
