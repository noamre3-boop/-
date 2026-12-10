import * as C from '../src/core.js';
import fs from 'fs';
const {covered} = JSON.parse(fs.readFileSync('/tmp/f2l_pool.json'));
const extra = JSON.parse(fs.readFileSync('/tmp/f2l_extra.json'));
const list = covered.map(([k, a]) => [k, a]).concat(Object.entries(extra));
const grp = k => { const [cp, co, ep] = k.split(',').map(Number);
  if (cp < 4 && ep < 4) return co === 0 ? 1 : (C.parseAlg(list.find(x => x[0] === k)[1]).length <= 4 ? 0 : 2);
  if (cp === 4 && ep < 4) return 3; if (cp < 4 && ep === 8) return 4; return 5; };
const G = ['הכנסה ישירה', 'לבן למעלה', 'שניהם למעלה', 'פינה בחריץ', 'קצה בחריץ', 'שניהם בחריץ'];
list.sort((a, b) => grp(a[0]) - grp(b[0]) || C.parseAlg(a[1]).length - C.parseAlg(b[1]).length);
// verify each: inverse from solved keeps cross + other slots, alg restores fully
for (const [k, a] of list) { const ms = C.parseAlg(a); const s = C.applyMoves(C.solved(), C.invertMoves(ms)); if (!C.crossDone(s) || C.pairsDone(s) !== 3 || !C.isSolved(C.applyMoves(s, ms))) throw new Error('bad ' + a); }
if (new Set(list.map(x => x[0])).size !== 41) throw new Error('count ' + list.length);
const out = '// 41 F2L cases (front-right slot), verified by tools/f2lbuild.mjs\nexport const F2L = ' + JSON.stringify(list.map(([k, a], i) => ({id: 'f2l-' + (i + 1), name: 'F2L ' + (i + 1), alg: a, step: G[grp(k)], key: k}))).replace(/\},\{/g, '},\n  {') + ';\n';
fs.writeFileSync('src/f2l.js', out);
console.log(list.length, G.map((g, i) => g + ':' + list.filter(x => grp(x[0]) === i).length).join(' '));
