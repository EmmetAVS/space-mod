const C = { bg: '#080F19', panel: '#111E2D', line: '#22344A', sel: '#203B50', accent: '#8DE4ED', text: '#E2EAF0', dim: '#91A5B8', grid: '#1C2E43', ring: '#365671',
  rimNear: '#83BED3', rimFar: '#365671', fwd: '#0F1D2D', aft: '#0A1421', muted: '#6D8094', ship: '#C3CFD9' };
const COL = ['#E5AD6A', '#6CC9DF', '#C06F95', '#7CB09E', '#DDD58E', '#A394DA', '#C0604D', '#D3D9DF'];
const group = (n) => String(n).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
const fixed1 = (x) => { const [i, f] = x.toFixed(1).split('.'); return group(i) + '.' + f; };
// Whole metres below 10 km, one decimal below 100 km, whole kilometres beyond.
const dist = (m) => m < 1000 ? [String(Math.round(m)), 'm'] : m < 10000 ? [group(Math.round(m)), 'm'] : m < 100000 ? [fixed1(m / 1000), 'km'] : [group(Math.round(m / 1000)), 'km'];
const distS = (m) => dist(m).join(' ');
const clos = (v) => Math.abs(v) < 0.05 ? '0.0' : (v > 0 ? '+' : '-') + fixed1(Math.abs(v));
const signed = (e) => (e >= 0.5 ? '+' : e <= -0.5 ? '-' : '') + Math.abs(Math.round(e));
// Everything is whole GUI pixels, drawn `S` screen pixels each, from (ox, oy).
class G {
  constructor(S, ox = 0, oy = 0) { this.S = S; this.ox = ox; this.oy = oy; this.boxes = []; this.texts = []; this.hits = []; }
  box(x, y, w, h, c) { const S = this.S, q = { x: this.ox + x * S, y: this.oy + y * S, w: w * S, h: h * S, c }; q.st = `left:${q.x}px;top:${q.y}px;width:${q.w}px;height:${q.h}px;background:${c}`; this.boxes.push(q); }
  frame(x, y, w, h, c) { this.box(x, y, w, 1, c); this.box(x, y + h - 1, w, 1, c); this.box(x, y + 1, 1, h - 2, c); this.box(x + w - 1, y + 1, 1, h - 2, c); }
  dots(pts, c) {
    const rows = {};
    pts.forEach(([x, y]) => { (rows[Math.round(y)] ||= new Set()).add(Math.round(x)); });
    Object.entries(rows).forEach(([y, set]) => {
      const xs = [...set].sort((a, b) => a - b); let from = xs[0];
      xs.forEach((x, i) => { if (xs[i + 1] !== x + 1) { this.box(from, +y, x - from + 1, 1, c); from = xs[i + 1]; } });
    });
  }
  line(x1, y1, x2, y2, c, on = 1, off = 0) {
    const n = Math.max(1, Math.ceil(Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1)))), pts = [];
    for (let i = 0; i <= n; i++) if (i % (on + off) < on) pts.push([x1 + (x2 - x1) * i / n, y1 + (y2 - y1) * i / n]);
    this.dots(pts, c);
  }
  polygon(p, c) {
    const ys = p.map((q) => q[1]);
    for (let y = Math.floor(Math.min(...ys)); y <= Math.ceil(Math.max(...ys)); y++) {
      const xs = [];
      p.forEach(([x1, y1], i) => { const [x2, y2] = p[(i + 1) % p.length]; if ((y1 <= y + 0.5) !== (y2 <= y + 0.5)) xs.push(x1 + (x2 - x1) * (y + 0.5 - y1) / (y2 - y1)); });
      xs.sort((a, b) => a - b);
      for (let i = 0; i + 1 < xs.length; i += 2) { const a = Math.round(xs[i]), b = Math.round(xs[i + 1]); if (b >= a) this.box(a, y, b - a + 1, 1, c); }
    }
  }
  diamond(x, y, r, c, hollow) {
    x = Math.round(x); y = Math.round(y);
    for (let i = -r; i <= r; i++) {
      const w = r - Math.abs(i);
      if (hollow && w > 0) { this.box(x - w, y + i, 1, 1, c); this.box(x + w, y + i, 1, 1, c); } else this.box(x - w, y + i, 2 * w + 1, 1, c);
    }
  }
  brackets(x, y, r, c) {
    x = Math.round(x); y = Math.round(y);
    [[-1, -1], [1, -1], [-1, 1], [1, 1]].forEach(([i, j]) => { this.box(i < 0 ? x - r : x + r - 2, y + j * r, 3, 1, c); this.box(x + i * r, j < 0 ? y - r : y + r - 2, 1, 3, c); });
  }
  text(x, y, s, o = {}) {
    s = String(s);
    const S = this.S, size = o.size || 12, w = s.length * size / 2, c = o.c || C.text;
    const x0 = o.right ? x - w : o.mid ? x - w / 2 : x, px = this.ox + x0 * S, py = this.oy + y * S;
    const st = `left:${px}px;top:${py}px;font-size:${size * S}px;line-height:${10 * S}px;width:${w * S}px;color:${c};` + (o.shadow ? `text-shadow:${S}px ${S}px 0 #05080C;` : '');
    this.texts.push({ st, s, x0, x1: x0 + w, y0: y, y1: y + 10, px, py, size: size * S, c, shadow: !!o.shadow });
  }
  hit(x, y, w, h, go, label) { const S = this.S; this.hits.push({ st: `left:${this.ox + x * S}px;top:${this.oy + y * S}px;width:${w * S}px;height:${h * S}px;`, go, label }); }
  button(x, y, w, label, go, o = {}) {
    const h = o.h || 12;
    this.box(x, y, w, h, o.on ? C.sel : C.panel); this.frame(x, y, w, h, o.on ? C.accent : C.line);
    this.text(x + w / 2, y + 1, label, { mid: true, c: o.on ? C.accent : C.text });
    if (go) this.hit(x, y, w, h, go, label);
  }
}
function chip(g, x, y, slot, col) { g.box(x, y, 9, 9, col); g.text(x + 4.5, y, slot + 1, { mid: true, c: C.bg }); }
