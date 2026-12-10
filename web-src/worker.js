const Cube = require('cubejs');
let ready = false;
self.onmessage = (e) => {
  const {id, cmd, facelets} = e.data;
  try {
    if (!ready) { Cube.initSolver(); ready = true; }
    if (cmd === 'init') return self.postMessage({id, ok: true});
    if (cmd === 'solve') return self.postMessage({id, ok: true, solution: Cube.fromString(facelets).solve()});
    if (cmd === 'random') { const c = Cube.random(); return self.postMessage({id, ok: true, facelets: c.asString(), solution: c.solve()}); }
  } catch (err) { self.postMessage({id, ok: false, error: String(err && err.message || err)}); }
};
