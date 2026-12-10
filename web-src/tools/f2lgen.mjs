import * as C from '../src/core.js';
const S0 = C.solved();
const pool = `U R U' R'|U' F' U F|F' U' F|R U R'|U' R U R' U2 R U' R'|U F' U' F U2 F' U F|U' R U2 R' U2 R U' R'|U F' U2 F U2 F' U F|U' R U' R' U F' U' F|U' R U R' U R U R'|U' R U2 R' U F' U' F|R U2 R' U' R U R'|U F' U F U' F' U' F|U' R U' R' U R U R'|R U' R' U2 F' U' F|R U2 R' U' R U R'|F' U2 F U F' U' F|U R U2 R' U R U' R'|U' F' U2 F U' F' U F|U2 R U R' U R U' R'|U2 F' U' F U' F' U F|R U' R' U2 R U R'|F' U F U2 F' U' F|U R U' R' U' R U' R' U R U' R'|U2 R2 U2 R' U' R U' R2|U F' U F U2 F' U F U' F' U F|U' R' F R F' R U' R'|U R U' R' F R' F' R|R U' R' U R U' R'|F' U F U' F' U F|R U R' U' R U R'|R U R' U2 R U R' U' R U R'|U R U' R' U R U' R' U R U' R'|U' R U' R' U2 R U' R'|U R U R' U2 R U R'|U' R U R' U F' U' F|U F' U F U' F' U' F|R2 U2 F R2 F' U2 R' U R'|R U' R' U' R U R' U2 R U' R'|R U' R' U R U2 R' U R U' R'|R U' R' F' U2 F|R U2 R U R' U R U2 R2|R U R' U' R U R' U' R U R'|U R U' R' U R U2 R'|U' F' U F U' F' U2 F|R U' R' U' R U R' U' R U2 R'|U F' U' F U' R U R'|R U2 R' U R U' R'|F' U2 F U' F' U F|R U' R' F R' F' R|F' U F R' F R F'|U2 R U' R' U' R U R'|U' R U' R' U R U' R' U2 R U' R'|R U R' U' U' R U R' U' R U R'|U R U' R' U2 R U' R' U R U R'|U' R U R' U' F' U' F|R' F R F' U R U' R'|U2 R U R' U R U' R'|U' F' U' F U' F' U F`.split('|');
const kc = s => { const ci = s.cp.indexOf(4), ei = s.ep.indexOf(8); return [ci, s.co[ci], ei, s.eo[ei]]; };
const KEEP_C = [5, 6, 7], KEEP_E = [4, 5, 6, 7, 9, 10, 11];
function validCase(s) { for (const c of KEEP_C) if (s.cp[c] !== c || s.co[c]) return false; for (const e of KEEP_E) if (s.ep[e] !== e || s.eo[e]) return false; return true; }
function canon(s) { // case key modulo pre-AUF
  let best = null;
  for (const a of [[], [0], [1], [2]]) { const t = C.applyMoves(s, a); const k = kc(t).join(','); if (best === null || k < best) best = k; }
  return best;
}
const cases = new Map();
const score = ms => ms.length * 10 + ms.filter(m => ((m / 3) | 0) === 2).length * 3 + ms.filter(m => m % 3 === 1 && ((m / 3) | 0) !== 0).length * 2;
let bad = [];
for (const a of pool) {
  const ms = C.simplify(C.parseAlg(a));
  const cs = C.applyMoves(S0, C.invertMoves(ms));
  if (!validCase(cs)) { bad.push(a); continue; }
  const k = canon(cs);
  if (k === canon(S0)) { bad.push(a + ' (identity)'); continue; }
  const prev = cases.get(k);
  if (!prev || score(ms) < score(prev.ms)) cases.set(k, {ms, src: a});
}
console.error('invalid:', bad);
console.error('covered', cases.size);
// enumerate all 41 keys
const all = new Set();
for (let cp = 0; cp < 8; cp++) for (let co = 0; co < 3; co++) for (let ep = 0; ep < 12; ep++) for (let eo = 0; eo < 2; eo++) {
  if (![0, 1, 2, 3, 4].includes(cp) || ![0, 1, 2, 3, 8].includes(ep)) continue;
  // build a state with FR pieces placed: find via search later; just key by canon over U
  const rot = k => { let c = cp, e = ep; for (let i = 0; i < k; i++) { if (c < 4) c = [1, 2, 3, 0][c]; if (e < 4) e = [1, 2, 3, 0][e]; } return [c, co, e, eo].join(','); };
  all.add([0, 1, 2, 3].map(rot).sort()[0]);
}
console.error('all keys', all.size);
import fs from 'fs';
fs.writeFileSync('/tmp/f2l_pool.json', JSON.stringify({covered: [...cases].map(([k, v]) => [k, C.fmt(v.ms), v.src]), all: [...all]}));
