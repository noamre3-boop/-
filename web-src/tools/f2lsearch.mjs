import * as C from '../src/core.js';
import fs from 'fs';
const {covered, all} = JSON.parse(fs.readFileSync('/tmp/f2l_pool.json'));
const have = new Set(covered.map(c => c[0]));
const missing = all.filter(k => !have.has(k) && k !== '4,0,8,0');
console.error('missing', missing);
const GEN = [0, 1, 2, 3, 4, 5, 6, 7, 8]; // U R F (indices f*3+k: U=0..2, R=3..5, F=6..8)
const ctr = [], etr = [];
for (const m of GEN) {
  const M = C.MOVES[m]; const ct = new Array(24), et = new Array(24);
  for (let i = 0; i < 8; i++) for (let o = 0; o < 3; o++) ct[M.cp[i] * 3 + o] = i * 3 + (o + M.co[i]) % 3;
  for (let i = 0; i < 12; i++) for (let o = 0; o < 2; o++) et[M.ep[i] * 2 + o] = i * 2 + (o + M.eo[i]) % 2;
  ctr.push(ct); etr.push(et);
}
// pieces: [type, cubie]; type 0 corner, 1 edge
const A = [[0, 4], [1, 8], [1, 4], [1, 5]], B = [[0, 7], [1, 11], [0, 5], [1, 9]];
function table(P) {
  const T = new Int8Array(24 ** 4).fill(-1);
  const goal = P.map(([t, c]) => t ? c * 2 : c * 3);
  const enc = v => ((v[0] * 24 + v[1]) * 24 + v[2]) * 24 + v[3];
  let fr = [goal]; T[enc(goal)] = 0; let d = 0;
  while (fr.length) { const nx = []; d++;
    for (const v of fr) for (let g = 0; g < 9; g++) { const w = v.map((x, j) => P[j][0] ? etr[g][x] : ctr[g][x]); const k = enc(w); if (T[k] < 0) { T[k] = d; nx.push(w); } }
    fr = nx; }
  return [T, enc];
}
const [TA, encA] = table(A), [TB] = table(B);
const PIECES = A.concat(B);
const loc = s => PIECES.map(([t, c]) => { if (t) { const p = s.ep.indexOf(c); return p * 2 + s.eo[p]; } const p = s.cp.indexOf(c); return p * 3 + s.co[p]; });
const h = v => Math.max(TA[encA(v.slice(0, 4))], TB[encA(v.slice(4))]);
function solveAll(v, extra) {
  let best = h(v), sols = [];
  let first = -1;
  for (let lim = best; lim <= 13 && (first < 0 || lim <= first + 2); lim++) {
    const path = [];
    (function dfs(v, g, last) {
      const hv = h(v); if (g + hv > lim) return;
      if (hv === 0) { if (g === lim) { sols.push(path.slice()); if (first < 0) first = lim; } return; }
      for (let m = 0; m < 9; m++) { const f = (m / 3) | 0; if (f === last) continue;
        path.push(m); dfs(v.map((x, j) => PIECES[j][0] ? etr[m][x] : ctr[m][x]), g + 1, f); path.pop(); }
    })(v, 0, -1);
  }
  return sols;
}
// build a state for each missing key: search a state by BFS over U R F scrambles until canon matches
const kc = s => { const ci = s.cp.indexOf(4), ei = s.ep.indexOf(8); return [ci, s.co[ci], ei, s.eo[ei]]; };
const canon = s => { let b = null; for (const a of [[], [0], [1], [2]]) { const k = kc(C.applyMoves(s, a)).join(','); if (b === null || k < b) b = k; } return b; };
const KEEP_C = [5, 6, 7], KEEP_E = [4, 5, 6, 7, 9, 10, 11];
const valid = s => KEEP_C.every(c => s.cp[c] === c && !s.co[c]) && KEEP_E.every(e => s.ep[e] === e && !s.eo[e]);
const found = {};
// enumerate valid states via known 'sexy' combos: random RUF sequences + solve back other pieces is hard; instead use inverse of search: random states then solve with tables
for (let tries = 0; tries < 200000 && Object.keys(found).length < missing.length; tries++) {
  let s = C.solved(); const n = 6 + (tries % 14);
  for (let i = 0; i < n; i++) s = C.mult(s, C.MOVES[GEN[(Math.random() * 9) | 0]]);
  // repair: solve tracked pieces except FR pair? we need a valid case: run search to restore B pieces + cross while leaving FR pair free is complex; just test validity directly
  if (!valid(s)) continue;
  const k = canon(s); if (missing.includes(k) && !found[k]) found[k] = s;
}
console.error('found states', Object.keys(found).length);
const score = ms => ms.filter(m => ((m / 3) | 0) === 2).length * 8 + ms.filter(m => m % 3 === 1 && ((m / 3) | 0) !== 0).length * 6 + ms.length * 10 + 0* ms.length * 10 + ms.filter(m => ((m / 3) | 0) === 2).length * 3 + ms.filter(m => m % 3 === 1 && ((m / 3) | 0) !== 0).length * 2 + (((ms[0] / 3) | 0) === 2 ? 2 : 0);
const out = {};
for (const k of missing) {
  const [cp, co, ep, eo] = k.split(',').map(Number);
  const v = [cp * 3 + co, ep * 2 + eo, 4 * 2, 5 * 2, 7 * 3, 11 * 2, 5 * 3, 9 * 2];
  const sols = solveAll(v);
  sols.sort((a, b) => score(a) - score(b));
  out[k] = C.fmt(sols[0]); console.error(k, sols.length, 'best', out[k], '| alt', sols.slice(1, 4).map(C.fmt).join(' / '));
}
fs.writeFileSync('/tmp/f2l_extra.json', JSON.stringify(out));
