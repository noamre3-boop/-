import * as C from '../src/core.js';
import {SETS, LESSONS} from '../src/data.js';
let bad = 0, n = 0;
for (const [k, set] of Object.entries(SETS)) for (const c of set.cases) {
  n++; const ms = C.parseAlg(c.alg), s = C.applyMoves(C.solved(), C.invertMoves(ms));
  const ok = set.kind === 'f2l' ? (C.crossDone(s) && C.pairsDone(s) === 3) : set.kind === 'oll' ? C.f2lDone(s) : (C.f2lDone(s) && C.llOriented(s));
  if (!ok || !C.isSolved(C.applyMoves(s, ms))) { bad++; console.log('BAD', k, c.id, c.alg); }
}
for (const l of LESSONS) for (const b of l.blocks) if (b.alg) { const ms = C.parseAlg(b.alg); if (!ms.length) { bad++; console.log('BAD demo', b.label); } }
console.log('cases', n, 'bad', bad);
