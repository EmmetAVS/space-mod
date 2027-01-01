// The flight view of the same window at the game's own GUI scale: 4 screen pixels to one.
const W = 378, H = 270, BACK = 'rgba(8,15,25,0.62)', SHADE = '#05080C';
const HUDS = {
  orbit: [[1, 'Craft 9c41d7e2', 82, 1.8, 225, 120], [2, 'Craft 3f2a91c0', 330, 0.4, 265, 175], [3, 'Alex', 920, -0.2, 318, 140], [4, 'Craft 1b7e40aa', 5350, 9.1, 222, 199],
    [5, 'Craft e6d0c384', 41000, -2.2, null, -38], [6, 'Craft 51aa0f6d', 7130000, 1240, null, 158]],
  station: [[1, 'Craft 5c5581d4', 24, 0.3, 236, 160], [2, 'PlayerB', 31, -0.1, 248, 158], [3, 'PlayerC', 38, 0.0, 256, 129], [4, 'Craft 08d12dfd', 52, 0.1, 270, 154],
    [5, 'Sam', 44, 0.2, 287, 174], [6, 'Craft be1e0823', 61, 0.0, 325, 165], [7, 'Craft 4540215f', 2600, -4.0, null, 205], [8, 'Craft 6a99b44c', 8200, 12.0, null, 18]],
  bright: [[1, 'Craft 56e27d59', 14, 0.3, 250, 162], [2, 'Craft f519f70a', 62, -0.1, 320, 140], [3, 'PlayerB', 27, -0.1, 224, 214], [4, 'Craft 935170bb', 5200, 3.0, 308, 214],
    [5, 'Craft 3188ea6c', 1290000, -1020, null, 190], [6, 'Craft cfc0641d', 412000, -86, null, 62]],
};
const short = (n) => n.replace('Craft ', '');
// The orbit panel as NavigationHud lays it out today, in the new colours.
function orbitPanel(g, size) {
  const compact = size === 'compact', mini = size === 'mini';
  const w = mini ? 158 : compact ? 118 : 200, h = mini ? 14 : compact ? 89 : 164;
  g.box(8, 8, w, h, 'rgba(17,30,45,0.84)'); g.frame(8, 8, w, h, C.line);
  const t = (x, y, s, c, right) => g.text(8 + x, 8 + y, s, { c, right });
  const pair = (k, v, x, r, y) => { t(x, y, k, C.dim); t(r, y, v, C.text, true); };
  if (mini) {
    t(4, 2, 'Alt 400.0 km  7,672.6 m/s', C.text);
    return [8, 8, 8 + w, 8 + h];
  }
  if (compact) {
    t(6, 5, 'EARTH ORBIT', C.accent);
    [['Alt', '400.0 km'], ['Speed', '7,672.6 m/s'], ['Ap', '400.0 km'], ['Pe', '400.0 km'], ['Period', '1h 32m 25s'], ['Fuel', '200 kg']].forEach(([k, v], i) => pair(k, v, 6, w - 6, 17 + i * 10));
    pair('Throttle', '0% · Off', 6, w - 6, 77);
    return [8, 8, 8 + w, 8 + h];
  }
  t(8, 8, 'EARTH ORBIT', C.accent); t(8, 19, 'Craft 8d10c2aa', C.dim); g.box(16, 37, w - 16, 1, C.line);
  g.box(16, 41, 90, 27, 'rgba(8,15,25,0.7)'); g.box(110, 41, 90, 27, 'rgba(8,15,25,0.7)');
  t(12, 36, 'ALTITUDE', C.dim); t(106, 36, 'SPEED', C.dim); t(94, 48, '400.0 km', C.text, true); t(188, 48, '7,672.6 m/s', C.text, true);
  pair('Apoapsis', '400.0 km', 8, 192, 65); pair('Periapsis', '400.0 km', 8, 192, 76); pair('Period', '1h 32m 25s', 8, 192, 87); pair('Fuel', '200 / 200 kg (100%)', 8, 192, 98);
  g.box(16, 117, w - 16, 1, C.line); t(8, 114, 'Body-centered position (km)', C.dim);
  pair('X', '6,771.0', 8, 92, 126); pair('Y', '0.0', 108, 192, 126); pair('Z', '15.2', 8, 92, 137);
  t(8, 150, 'Throttle 0% · Off', C.text);
  return [8, 8, 8 + w, 8 + h];
}
function trackingPanel(g, list, primary, pick, mini) {
  if (mini) {
    const c = list.find((o) => o.ch === primary);
    if (!c) return [370, 8, 370, 8];
    const d = distS(c.d), v = clos(c.v) + ' m/s', w = 4 + 9 + 4 + d.length * 6 + 8 + v.length * 6 + 4, x = 370 - w;
    g.box(x, 8, w, 14, 'rgba(17,30,45,0.72)'); g.frame(x, 8, w, 14, C.line);
    chip(g, x + 4, 10, c.ch - 1, COL[c.ch - 1]); g.text(x + 17, 10, d, { c: C.text }); g.text(370 - 4, 10, v, { right: true, c: C.dim });
    return [x, 8, 370, 22];
  }
  const x = 242, y = 8, w = 128, h = 17 + list.length * 11 + (primary ? 11 : 0);
  g.box(x, y, w, h, 'rgba(17,30,45,0.72)'); g.frame(x, y, w, h, C.line);
  g.text(x + 4, y + 3, 'TRACKING', { c: C.dim }); g.text(x + w - 4, y + 3, list.length + '/8', { right: true, c: C.dim });
  let ry = y + 14;
  list.forEach((c) => {
    const pri = c.ch === primary, rh = pri ? 22 : 11;
    if (pri) { g.box(x + 1, ry, w - 2, rh, C.sel); g.box(x + 1, ry, 1, rh, C.accent); }
    chip(g, x + 4, ry + 1, c.ch - 1, COL[c.ch - 1]);
    g.text(x + 16, ry + 1, short(c.name), { c: pri ? C.text : C.dim });
    g.text(x + w - 4, ry + 1, distS(c.d), { right: true, c: C.text });
    if (pri) g.text(x + 16, ry + 11, 'closing ' + clos(c.v) + ' m/s', { c: C.dim });
    g.hit(x, ry, w, rh, () => pick(c.ch), 'Primary: ' + c.name);
    ry += rh;
  });
  return [x, y, x + w, y + h];
}
const HOTBAR = [98, 248, 280, 270];
function hotbar(g) {
  g.box(98, 248, 182, 22, 'rgba(10,10,10,0.55)'); g.frame(98, 248, 182, 22, '#77777A');
  for (let i = 0; i < 9; i++) g.frame(99 + i * 20, 249, 20, 20, '#55555A');
  g.frame(97, 247, 24, 24, '#D9D9D9');
}
const crosshair = (g) => { g.box(185, 135, 9, 1, '#B8C4CE'); g.box(189, 131, 1, 9, '#B8C4CE'); };
const over = (a, b) => a[0] < b[2] && a[2] > b[0] && a[1] < b[3] && a[3] > b[1];
// A label block: rows of [text, colour, chip channel?] on one faint backing.
const measure = (rows) => ({ w: Math.max(...rows.map((r) => r[0].length * 6 + (r[2] ? 11 : 0))) + 3, h: rows.length * 10 + 2 });
function block(g, x, y, rows) {
  const { w, h } = measure(rows);
  g.box(x, y, w, h, BACK);
  rows.forEach((r, i) => {
    let tx = x + 2;
    if (r[2]) { chip(g, tx, y + 1 + i * 10, r[2] - 1, COL[r[2] - 1]); tx += 11; }
    g.text(tx, y + 1 + i * 10, r[0], { c: r[1], shadow: true });
  });
}
function marker(g, c, pri) {
  const col = COL[c.ch - 1];
  if (pri) {
    g.diamond(c.x, c.y, 7, SHADE, true); g.diamond(c.x, c.y, 4, SHADE, true); g.diamond(c.x, c.y, 6, col, true); g.diamond(c.x, c.y, 5, col, true);
    [[-1, 0], [1, 0], [0, -1], [0, 1], [1, 1]].forEach(([i, j]) => g.brackets(c.x + i, c.y + j, 11, SHADE)); g.brackets(c.x, c.y, 11, C.text);
  } else { g.diamond(c.x, c.y, 4, SHADE, true); g.diamond(c.x, c.y, 2, SHADE, true); g.diamond(c.x, c.y, 3, col, true); }
}
// A pixel triangle pointing one of eight ways, like the radar's wedges, with a dark edge.
function wedge(g, x, y, deg, n, col) {
  const a = Math.round(deg / 45) * 45 * D2R, dx = Math.round(Math.cos(a)), dy = Math.round(Math.sin(a));
  x = Math.round(x); y = Math.round(y);
  if (dx && dy) n += 2;
  const draw = (ox, oy, c) => {
    for (let i = 0; i <= n; i++) {
      if (dx && dy) { const len = n - i + 1, tx = x + dx * 3 + ox; g.box(dx > 0 ? tx - len + 1 : tx, y + dy * 3 - dy * i + oy, len, 1, c); }
      else if (dx) g.box(x + dx * (3 - i) + ox, y - i + oy, 1, 2 * i + 1, c);
      else g.box(x - i + ox, y + dy * (3 - i) + oy, 2 * i + 1, 1, c);
    }
  };
  [[-1, 0], [1, 0], [0, -1], [0, 1]].forEach(([ox, oy]) => draw(ox, oy, SHADE));
  draw(0, 0, col);
}
// Where a direction leaves the screen, kept clear of the panels, the hotbar and other wedges.
function onEdge(deg, avoid, placed, room) {
  const l = 10, t = 10, r = W - 11, b = H - 11, w = r - l, h = b - t, per = 2 * (w + h);
  const at = (s) => { s = ((s % per) + per) % per; return s < w ? [l + s, t] : s < w + h ? [r, t + s - w] : s < 2 * w + h ? [r - (s - w - h), b] : [l, b - (s - 2 * w - h)]; };
  const a = deg * D2R, dx = Math.cos(a), dy = Math.sin(a), k = Math.min(dx ? (w / 2) / Math.abs(dx) : 1e9, dy ? (h / 2) / Math.abs(dy) : 1e9);
  const x = l + w / 2 + dx * k, y = t + h / 2 + dy * k;
  const s0 = Math.abs(y - t) < 0.5 ? x - l : Math.abs(x - r) < 0.5 ? w + y - t : Math.abs(y - b) < 0.5 ? w + h + r - x : 2 * w + h + b - y;
  const ok = (p) => !avoid.some((q) => p[0] > q[0] - 9 && p[0] < q[2] + 9 && p[1] > q[1] - 9 && p[1] < q[3] + 9) && !placed.some((q) => Math.hypot(q[0] - p[0], q[1] - p[1]) < 30) && !!room(p);
  for (let d = 0; d < per / 2; d += 3) { if (ok(at(s0 + d))) return at(s0 + d); if (ok(at(s0 - d))) return at(s0 - d); }
  return at(s0);
}
class Component extends DCLogic {
  state = { primary: 1, look: 0, size: 'compact', hidden: false };
  renderVals() {
    const st = this.state, set = (s) => this.setState(s), g = new G(4);
    const list = HUDS[SCENE].map(([ch, name, d, v, x, y]) => x === null ? { ch, name, d, v, off: y } : { ch, name, d, v, x, y });
    crosshair(g);
    if (!st.hidden) {
      const panels = [orbitPanel(g, st.size), trackingPanel(g, list, st.primary, (ch) => set({ primary: ch }), st.size === 'mini')];
      hotbar(g);
      const solid = panels.concat([HOTBAR]);
      const seen2 = list.filter((c) => c.off === undefined), taken = solid.concat([[183, 129, 196, 142]]);
      seen2.forEach((c) => taken.push([c.x - (c.ch === st.primary ? 11 : 4), c.y - (c.ch === st.primary ? 11 : 4), c.x + (c.ch === st.primary ? 12 : 5), c.y + (c.ch === st.primary ? 12 : 5)]));
      seen2.slice().sort((a, b) => (a.ch === st.primary) - (b.ch === st.primary)).forEach((c) => marker(g, c, c.ch === st.primary));
      // Markers within a label's reach of each other share one label, the primary first.
      const groups = [];
      seen2.slice().sort((a, b) => (b.ch === st.primary) - (a.ch === st.primary) || a.ch - b.ch).forEach((c) => {
        const near = groups.filter((q) => q.some((o) => Math.hypot(o.x - c.x, o.y - c.y) < 22));
        const merged = [].concat(...near, [c]);
        near.forEach((q) => groups.splice(groups.indexOf(q), 1));
        groups.push(merged.sort((a, b) => (b.ch === st.primary) - (a.ch === st.primary) || a.ch - b.ch));
      });
      groups.sort((a, b) => (b[0].ch === st.primary) - (a[0].ch === st.primary)).forEach((q) => {
        const rows = [];
        q.forEach((c) => {
          const look = st.look === c.ch;
          if (c.ch === st.primary) rows.push([short(c.name), C.text, c.ch], [distS(c.d) + '  ' + clos(c.v) + ' m/s', C.dim]);
          else if (look) rows.push([short(c.name), C.text, c.ch], [distS(c.d), C.dim]);
          else rows.push([distS(c.d), C.dim, c.ch]);
        });
        const { w, h } = measure(rows), x0 = Math.min(...q.map((c) => c.x)), x1 = Math.max(...q.map((c) => c.x)), y0 = Math.min(...q.map((c) => c.y)), y1 = Math.max(...q.map((c) => c.y));
        const pad = q.some((c) => c.ch === st.primary) ? 14 : 7, mx = (x0 + x1) / 2, my = (y0 + y1) / 2;
        const spots = [];
        [0, 8, 18, 30, 44].forEach((more) => spots.push([x1 + pad + more, my - h / 2], [x0 - pad - w - more, my - h / 2], [mx - w / 2, y1 + pad + more], [mx - w / 2, y0 - pad - h - more],
          [x1 + pad + more, y1 + 2 + more], [x0 - pad - w - more, y1 + 2 + more], [x1 + pad + more, y0 - h - 2 - more], [x0 - pad - w - more, y0 - h - 2 - more]));
        const [sx, sy] = spots.find(([x, y]) => x >= 2 && y >= 2 && x + w <= W - 2 && y + h <= H - 2 && !taken.some((t) => over([x, y, x + w, y + h], t))) || spots[0];
        const x = Math.round(sx), y = Math.round(sy);
        const lx = x > mx ? x : x + w, ly = Math.max(y, Math.min(y + h, my));
        if (Math.hypot(lx - mx, ly - my) > pad + (x1 - x0) / 2 + 5) g.line(mx, my, lx, ly, C.dim, 1, 1);
        taken.push([x, y, x + w, y + h]); block(g, x, y, rows);
      });
      seen2.forEach((c) => g.hit(c.x - 6, c.y - 6, 12, 12, () => set({ look: st.look === c.ch ? 0 : c.ch }), 'Look at ' + c.name));
      const placed = [];
      list.filter((c) => c.off !== undefined).sort((a, b) => (b.ch === st.primary) - (a.ch === st.primary)).forEach((c) => {
        const pri = c.ch === st.primary;
        const rows = pri ? [[short(c.name), C.text, c.ch], [distS(c.d), C.dim]] : [[distS(c.d), C.dim, c.ch]];
        const { w, h } = measure(rows);
        const room = ([x, y]) => {
          const spots = [[x - w / 2, y + 9], [x - w / 2, y - 9 - h], [x - 10 - w, y - h / 2], [x + 10, y - h / 2], [x - 10 - w, y - 14 - h], [x + 10, y - 14 - h]];
          if (x > W - 24) spots.unshift(spots[2]); if (x < 24) spots.unshift([x + 10, y - h / 2]);
          return spots.find(([a, b]) => a >= 1 && b >= 1 && a + w <= W - 1 && b + h <= H - 1 && !taken.some((t) => over([a, b, a + w, b + h], t)));
        };
        const [x, y] = onEdge(c.off, solid, placed, room);
        placed.push([x, y]);
        wedge(g, x, y, c.off, pri ? 6 : 4, COL[c.ch - 1]);
        const [sx, sy] = room([x, y]) || [x - w / 2, y + 9];
        const bx = Math.round(Math.max(1, Math.min(W - w - 1, sx))), by = Math.round(Math.max(1, Math.min(H - h - 1, sy)));
        taken.push([bx, by, bx + w, by + h], [x - 7, y - 7, x + 7, y + 7]); block(g, bx, by, rows);
      });
    }
    const k = new G(3, 0, 1078);
    k.box(0, 0, 504, 20, '#2B2B2B');
    const sw = (x, w, label, go, on) => { k.box(x, 4, w, 13, on ? '#C9C9C9' : '#444444'); k.text(x + w / 2, 6, label, { mid: true, c: on ? '#111111' : '#F0F0F0' }); k.hit(x, 4, w, 13, go, label); };
    k.text(8, 6, 'PANELS  [ key:', { c: '#C9C9C9' });
    [['compact', 'compact', 46], ['mini', 'minimised', 62], ['full', 'full', 32]].reduce((x, [key, label, w]) => { sw(x, w, label, () => set({ size: key }), st.size === key); return x + w + 2; }, 98);
    k.text(250, 6, 'HUD:', { c: '#C9C9C9' });
    sw(278, 24, 'on', () => set({ hidden: false }), !st.hidden); sw(304, 24, 'off', () => set({ hidden: true }), st.hidden);
    k.text(338, 6, 'click a marker to look', { c: '#9A9A9A' });
    return { boxes: g.boxes.concat(k.boxes), texts: g.texts.concat(k.texts), hits: g.hits.concat(k.hits), wheel: null };
  }
}
