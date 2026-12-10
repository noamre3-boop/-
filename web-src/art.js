// SVG illustrations and case diagrams
import {toFacelets} from './core.js';

export const HEX = {U: '#ffd21f', D: '#f6f7fa', F: '#12b85c', B: '#1f6fe8', R: '#ff6a1a', L: '#e2263c', X: '#c9d1de'};

function pt(o, a, b, u, v) { return [o[0] + a[0] * u + b[0] * v, o[1] + a[1] * u + b[1] * v]; }
function face(o, a, b, cols, g) {
  let s = '';
  for (let r = 0; r < 3; r++) for (let c = 0; c < 3; c++) {
    const u0 = c / 3 + g, u1 = (c + 1) / 3 - g, v0 = r / 3 + g, v1 = (r + 1) / 3 - g;
    const p = [pt(o, a, b, u0, v0), pt(o, a, b, u1, v0), pt(o, a, b, u1, v1), pt(o, a, b, u0, v1)];
    s += `<polygon points="${p.map(q => q[0].toFixed(1) + ',' + q[1].toFixed(1)).join(' ')}" fill="${Array.isArray(cols) ? cols[r * 3 + c] : cols}"/>`;
  }
  return s;
}
// isometric cube: top/left/right are a colour or 9 colours
export function isoCube(cx, cy, s, top, left, right) {
  const k = 0.866 * s;
  const T = [cx, cy - s], Rr = [cx + k, cy - s / 2], Cc = [cx, cy], Ll = [cx - k, cy - s / 2], Bt = [cx, cy + s], LB = [cx - k, cy + s / 2], RB = [cx + k, cy + s / 2];
  const hex = [T, Rr, RB, Bt, LB, Ll].map(p => p.join(',')).join(' ');
  return `<polygon points="${hex}" fill="#12151c" stroke="#12151c" stroke-width="${s * 0.06}" stroke-linejoin="round"/>` +
    face(T, [k, s / 2], [-k, s / 2], top, 0.045) +
    face(Ll, [k, s / 2], [0, s], left, 0.045) +
    face(Cc, [k, -s / 2], [0, s], right, 0.045);
}
const Y = '#ffd21f', G = '#12b85c', R = '#ff6a1a', B = '#1f6fe8', W = '#f6f7fa', Rd = '#e2263c';

export function artAcademy() {
  return `<svg viewBox="0 0 160 120">
    <path d="M18 92 L80 104 L142 92 L142 50 L80 62 L18 50 Z" fill="#fff" opacity=".22"/>
    <path d="M22 88 L80 99 L80 58 L22 47 Z" fill="#fff"/><path d="M138 88 L80 99 L80 58 L138 47 Z" fill="#eafff9"/>
    ${[0, 1, 2, 3].map(i => `<path d="M30 ${58 + i * 8} L72 ${66 + i * 8}" stroke="#7fd9c6" stroke-width="3" stroke-linecap="round"/><path d="M88 ${66 + i * 8} L130 ${58 + i * 8}" stroke="#a6e8da" stroke-width="3" stroke-linecap="round"/>`).join('')}
    <g transform="translate(0,-4)">${isoCube(80, 36, 22, Y, [G, G, G, G, G, G, G, G, G], R)}</g>
    <circle cx="44" cy="22" r="3" fill="#fff"/><circle cx="120" cy="16" r="2.5" fill="#fff"/><circle cx="128" cy="34" r="1.8" fill="#fff"/>
  </svg>`;
}
export function artGuided() {
  const steps = ['C', 'F', 'O', 'P'];
  return `<svg viewBox="0 0 200 170">
    <ellipse cx="100" cy="132" rx="78" ry="16" fill="#fff" opacity=".18"/>
    <ellipse cx="100" cy="132" rx="58" ry="10" fill="none" stroke="#fff" stroke-opacity=".7" stroke-width="2"/>
    ${isoCube(100, 74, 46, [Y, Y, Rd, Y, Y, Y, G, Y, Y], [G, G, G, G, G, G, W, G, G], [R, R, R, B, R, R, R, R, R])}
    ${steps.map((t, i) => { const x = 28 + i * 48, y = 156 - (i === 1 || i === 2 ? 6 : 0); return `<rect x="${x - 15}" y="${y - 13}" width="30" height="22" rx="8" fill="#fff" opacity="${0.55 + i * 0.15}"/><text x="${x}" y="${y + 3}" text-anchor="middle" font-family="JB,monospace" font-weight="800" font-size="13" fill="#2f4fd8">${t}</text>`; }).join('')}
  </svg>`;
}
export function artAlgs() {
  const pat = [1, 0, 1, 0, 1, 0, 1, 0, 1];
  let s = '<svg viewBox="0 0 150 120"><rect x="38" y="14" width="74" height="74" rx="10" fill="#12151c"/>';
  pat.forEach((p, i) => { const x = 42 + (i % 3) * 23.3, y = 18 + ((i / 3) | 0) * 23.3; s += `<rect x="${x}" y="${y}" width="20" height="20" rx="4" fill="${p ? Y : '#dfe3ff'}"/>`; });
  s += '<path d="M52 98 C 64 110, 86 110, 98 98" fill="none" stroke="#fff" stroke-width="4" stroke-linecap="round"/><path d="M92 92 L99 98 L90 103" fill="none" stroke="#fff" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>';
  s += '<path d="M124 34 C 136 46, 136 64, 124 76" fill="none" stroke="#fff" stroke-width="3.5" stroke-linecap="round" opacity=".8"/><path d="M26 34 C 14 46, 14 64, 26 76" fill="none" stroke="#fff" stroke-width="3.5" stroke-linecap="round" opacity=".8"/></svg>';
  return s;
}
export function artTimer() {
  return `<svg viewBox="0 0 150 120">
    <rect x="66" y="6" width="18" height="10" rx="3" fill="#fff"/><rect x="104" y="18" width="10" height="8" rx="2" fill="#fff" transform="rotate(40 109 22)"/>
    <circle cx="75" cy="64" r="44" fill="#fff" opacity=".25"/><circle cx="75" cy="64" r="38" fill="#fff"/>
    <circle cx="75" cy="64" r="31" fill="none" stroke="#ffe0d6" stroke-width="7"/>
    <path d="M75 33 A31 31 0 1 1 46 74" fill="none" stroke="#f2556f" stroke-width="7" stroke-linecap="round"/>
    <text x="75" y="70" text-anchor="middle" font-family="JB,monospace" font-weight="800" font-size="17" fill="#2b2140">8.42</text>
  </svg>`;
}
// top-view last layer diagram; kind: 'oll' greys out non-yellow
export function llDiagram(state, kind) {
  const f = toFacelets(state);
  const col = i => kind === 'oll' ? (f[i] === 'U' ? HEX.U : HEX.X) : HEX[f[i]];
  let s = '<svg viewBox="0 0 120 120"><rect x="16" y="16" width="88" height="88" rx="9" fill="#12151c"/>';
  for (let r = 0; r < 3; r++) for (let c = 0; c < 3; c++) s += `<rect x="${20 + c * 27.3}" y="${20 + r * 27.3}" width="25" height="25" rx="4.5" fill="${col(r * 3 + c)}"/>`;
  const top = [47, 46, 45], bot = [18, 19, 20], left = [36, 37, 38], right = [11, 10, 9];
  top.forEach((i, k) => { if (kind === 'oll' && f[i] !== 'U') return; s += `<rect x="${21 + k * 27.3}" y="4" width="23" height="8" rx="3" fill="${col(i)}"/>`; });
  bot.forEach((i, k) => { if (kind === 'oll' && f[i] !== 'U') return; s += `<rect x="${21 + k * 27.3}" y="108" width="23" height="8" rx="3" fill="${col(i)}"/>`; });
  left.forEach((i, k) => { if (kind === 'oll' && f[i] !== 'U') return; s += `<rect x="4" y="${21 + k * 27.3}" width="8" height="23" rx="3" fill="${col(i)}"/>`; });
  right.forEach((i, k) => { if (kind === 'oll' && f[i] !== 'U') return; s += `<rect x="108" y="${21 + k * 27.3}" width="8" height="23" rx="3" fill="${col(i)}"/>`; });
  return s + '</svg>';
}
