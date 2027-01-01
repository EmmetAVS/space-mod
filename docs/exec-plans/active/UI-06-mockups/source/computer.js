const W = 427, H = 240;
const bearing = (az) => Math.round(Math.abs(az)) + '°' + (Math.round(az) === 0 ? '' : az < 0 ? ' L' : ' R');
const elev = (el) => Math.round(Math.abs(el)) + '°' + (Math.round(el) === 0 ? '' : el < 0 ? ' DOWN' : ' UP');
const metres = (d) => d >= 1e6 ? group(Math.round(d / 1000)) + ' km' : d >= 1000 ? +(d / 1000).toFixed(1) + ' km' : Math.round(d) + ' m';
function row(g, x, y, c) {
  if (!c.on) return g.frame(x + 1, y + 1, 7, 7, C.line);
  if (c.pri) g.brackets(x + 4, y + 4, 6, C.text);
  chip(g, x, y, c.slot, c.col);
}
function chrome(g, m) {
  g.box(0, 0, W, H, C.bg); g.frame(4, 4, W - 8, H - 8, C.line);
  [[4, 4, 1, 1], [W - 16, 4, -1, 1], [4, H - 16, 1, -1], [W - 16, H - 16, -1, -1]].forEach(([x, y, dx, dy]) => {
    g.box(x, dy > 0 ? y : y + 10, 12, 2, C.ring); g.box(dx > 0 ? x : x + 10, y, 2, 12, C.ring);
  });
  g.text(12, 10, 'NAV COMPUTER', { c: C.accent }); g.text(96, 10, 'CRAFT 8d10c2aa', { c: C.dim });
  g.button(290, 8, 52, 'TRACK', null, { on: true }); g.frame(345, 8, 72, 12, C.line); g.text(381, 9, 'MAP offline', { mid: true, c: C.dim });
  g.box(8, 22, W - 16, 1, C.line); g.box(8, 218, W - 16, 1, C.line); g.box(198, 25, 1, 191, C.line);
  g.text(12, 224, `${m.marked.length} of 8 tracked · ${m.list.length} contacts`, { c: C.dim });
  g.button(277, 222, 34, 'SORT', m.sort); g.button(315, 222, 62, 'CLEAR ALL', m.clear); g.button(381, 222, 34, 'CLOSE', null);
}
function contactList(g, m) {
  const x = 202, w = 218, rows = 10, numR = x + w - 74;
  g.text(x + 14, 27, 'CONTACT', { c: C.dim });
  g.text(numR, 27, 'DISTANCE', { right: true, c: C.dim }); g.text(x + w - 5, 27, 'CLOSE m/s', { right: true, c: C.dim });
  const max = Math.max(0, m.list.length - rows), first = Math.min(m.scroll, max);
  m.list.slice(first, first + rows).forEach((c, i) => {
    const y = 37 + i * 12;
    if (c.sel) g.box(x, y, w - 4, 11, C.sel);
    row(g, x + 2, y + 1, c);
    g.text(x + 14, y + 1, c.name, { c: c.on ? c.col : C.text });
    const [n, u] = dist(c.d);
    g.text(numR, y + 1, n, { right: true }); g.text(numR + 2, y + 1, u, { c: C.dim });
    g.text(x + w - 5, y + 1, clos(c.v), { right: true, c: c.v < -0.05 ? C.dim : C.text });
    g.hit(x + 12, y, w - 16, 12, () => m.select(c.id), 'Select ' + c.name);
    g.hit(x, y, 12, 12, () => m.toggle(c.id), 'Mark or unmark ' + c.name);
  });
  if (max > 0) {
    const h = rows * 12, th = Math.max(8, Math.round(h * rows / m.list.length));
    g.box(x + w - 3, 37, 2, h, C.panel); g.box(x + w - 3, 37 + Math.round((h - th) * first / max), 2, th, C.ring);
    g.hit(x + w - 4, 37, 5, h / 2, () => m.scrollTo(Math.max(0, first - rows)), 'Scroll up');
    g.hit(x + w - 4, 37 + h / 2, 5, h / 2, () => m.scrollTo(Math.min(max, first + rows)), 'Scroll down');
  }
}
// Which way to turn for the primary: centre dead ahead, inner ring 90 degrees off, rim behind.
function aimBall(g, x, y, r, c) {
  const ring = (rr, col) => { const p = []; for (let a = 0; a < 360; a += 2) p.push([x + rr * Math.cos(a * D2R), y + rr * Math.sin(a * D2R)]); g.dots(p, col); };
  ring(r, C.rimFar); ring(r / 2, C.rimNear);
  g.box(x - 3, y, 7, 1, C.ring); g.box(x, y - 3, 1, 7, C.ring);
  if (!c) return;
  const rr = Math.min(1, c.theta / 180) * (r - 1);
  g.diamond(x + rr * Math.sin(c.phi), y - rr * Math.cos(c.phi), 2, c.col, c.theta > 90);
}
function detail(g, m) {
  const c = m.selected, x = 202, y = 159, w = 218;
  g.box(x, y, w, 57, C.panel); g.frame(x, y, w, 57, C.line);
  if (c.on) chip(g, x + 4, y + 3, c.slot, c.col); else g.frame(x + 5, y + 4, 7, 7, C.line);
  g.text(x + 16, y + 3, c.name, { c: c.on ? c.col : C.text });
  g.button(x + w - 92, y + 2, 40, c.on ? 'UNMARK' : 'MARK', () => m.toggle(c.id));
  g.button(x + w - 50, y + 2, 46, 'PRIMARY', c.pri ? null : () => m.setPrimary(c.id), { on: c.pri });
  const pair = (px, py, k, v) => { g.text(px, py, k, { c: C.dim }); g.text(px + (k.length + 1) * 6, py, v); };
  const col = x + 96;
  pair(x + 4, y + 18, 'DIST', distS(c.d)); pair(col, y + 18, 'BRG', Math.abs(c.el) > 85 ? '--' : bearing(c.az));
  pair(x + 4, y + 31, 'CLOSE', clos(c.v)); pair(col, y + 31, 'ELEV', elev(c.el));
  pair(x + 4, y + 44, 'REL', fixed1(c.rel) + ' m/s'); pair(col, y + 44, 'OFF NOSE', Math.round(c.theta) + '°');
  aimBall(g, x + w - 22, y + 36, 17, m.primary);
}
const STEPS = [100, 300, 1000, 3000, 10000, 30000, 100000, 0];
const rank = (c) => c.pri ? -3 : c.sel ? -2 : c.on ? c.slot : 100;
function radar(g, m) {
  const R = 85, tau = 47, zone = 0.34, ship = 0.10, cx = 102, cy = 128;
  const ct = Math.cos(tau * D2R), st = Math.sin(tau * D2R);
  const P = (x, y, z) => [cx + x * R, cy - (y * ct + z * st) * R, z * ct - y * st];
  const rawOf = (d) => m.range ? d / m.range : (Math.log10(d) - 1) / 7;
  const radius = (d) => zone + (1 - zone) * Math.max(0, Math.min(1, rawOf(d)));
  const circle = (r, step = 1) => { const p = []; for (let a = 0; a < 360; a += step) p.push([a, P(r * Math.sin(a * D2R), 0, r * Math.cos(a * D2R))]); return p; };
  g.polygon(circle(1, 2).map(([, p]) => p), C.aft);
  const ahead = []; for (let a = -90; a <= 90; a += 3) ahead.push(P(Math.sin(a * D2R), 0, Math.cos(a * D2R)));
  g.polygon(ahead, C.fwd);
  for (let a = 0; a < 360; a += 90) {
    const s = Math.sin(a * D2R), c = Math.cos(a * D2R), p = P(s * zone, 0, c * zone), q = P(s, 0, c);
    g.line(p[0], p[1], q[0], q[1], C.grid);
  }
  const rings = m.range ? [m.range / 2] : [100, 1e4, 1e6];
  rings.forEach((d) => g.dots(circle(radius(d), 1).filter(([a]) => a % 6 < 4).map(([, p]) => p), C.ring));
  const all = circle(1, 1);
  g.dots(all.filter(([, p]) => p[2] > 0).map(([, p]) => p), C.rimFar);
  g.dots(all.filter(([, p]) => p[2] <= 0).map(([, p]) => p), C.rimNear);
  g.dots(all.filter(([a]) => a > 135 && a < 225).map(([, p]) => [p[0], p[1] + 1]), C.rimNear);
  // Ring values down the lower left, each ending on its own ring.
  rings.forEach((d) => {
    const r = radius(d), p = P(-0.5 * r, 0, -0.866 * r), s = d >= 1000 ? group(+(d / 1000).toFixed(1)) + ' km' : d + ' m';
    const x = Math.round(p[0]), y = Math.round(p[1]) - 4;
    g.box(x - s.length * 3 - 1, y + 1, s.length * 6 + 2, 8, C.aft); g.text(x, y, s, { mid: true, c: C.dim });
  });
  const word = (p, dx, dy, s) => g.text(Math.round(p[0]) + dx, Math.round(p[1]) + dy, s, { mid: true, c: C.dim });
  word(P(0, 0, 1), 0, -12, 'NOSE'); word(P(0, 0, -1), 0, 4, 'AFT'); word(P(-1, 0, 0), -6, -5, 'L'); word(P(1, 0, 0), 6, -5, 'R');
  const points = m.list.map((c) => {
    const r = radius(c.d), p = P(c.x * r, c.y * r, c.z * r), f = P(c.x * r, 0, c.z * r);
    return { c, out: rawOf(c.d) > 1, x: p[0], y: p[1], fx: f[0], fy: f[1] };
  });
  const tracked = (p) => p.c.on || p.c.sel;
  const stem = (p) => {
    const col = p.c.on ? p.c.col : C.text, x = Math.round(p.x), top = Math.round(Math.min(p.y, p.fy)), h = Math.round(Math.abs(p.y - p.fy));
    if (p.c.y >= 0) g.box(x, top, 2, h, col); else for (let i = 0; i < h; i += 4) g.box(x, top + i, 2, Math.min(2, h - i), col);
    const fx = Math.round(p.fx), fy = Math.round(p.fy);
    g.dots([[fx - 1, fy - 2], [fx, fy - 2], [fx + 1, fy - 2], [fx - 3, fy - 1], [fx - 2, fy - 1], [fx + 2, fy - 1], [fx + 3, fy - 1], [fx - 3, fy], [fx + 3, fy], [fx - 3, fy + 1], [fx - 2, fy + 1], [fx + 2, fy + 1], [fx + 3, fy + 1], [fx - 1, fy + 2], [fx, fy + 2], [fx + 1, fy + 2]], col);
  };
  // Untracked contacts are wedges on the plane: up if they are above it, down if below.
  points.filter((p) => !tracked(p)).forEach((p) => {
    const x = Math.round(p.fx), y = Math.round(p.fy);
    [0, 1, 2].forEach((i) => g.box(x - i, p.c.y >= 0 ? y - 1 + i : y + 1 - i, 2 * i + 1, 1, C.muted));
  });
  points.filter((p) => tracked(p) && p.c.y < 0).forEach(stem);
  const hull = [P(0, 0, ship * 1.35), P(ship * 0.85, 0, -ship * 0.75), P(0, 0, -ship * 0.3), P(-ship * 0.85, 0, -ship * 0.75)];
  g.polygon(hull, C.ship);
  const fin = [P(0, 0, -ship * 0.1), P(0, ship * 0.9, -ship * 0.65), P(0, 0, -ship * 0.65)];
  g.polygon(fin, C.dim); g.line(fin[0][0], fin[0][1], fin[1][0], fin[1][1], C.rimNear);
  points.filter((p) => tracked(p) && p.c.y >= 0).forEach(stem);
  const primary = points.find((p) => p.c.pri);
  if (primary) g.line(cx, cy, primary.fx, primary.fy, primary.c.col, 2, 2);
  const shown = [];
  points.filter(tracked).sort((a, b) => rank(a.c) - rank(b.c)).forEach((p) => {
    const host = shown.find((q) => Math.hypot(q.p.x - p.x, q.p.y - p.y) < 5);
    if (host) host.under.push(p); else shown.push({ p, under: [] });
  });
  shown.slice().reverse().forEach((q) => {
    const p = q.p, c = p.c;
    g.diamond(p.x, p.y, 4, C.bg); g.diamond(p.x, p.y, 3, c.on ? c.col : C.text, p.out);
    if (c.sel && !c.pri) g.dots([-6, -5, 5, 6].flatMap((i) => [-6, 6].flatMap((j) => [[p.x + i, p.y + j], [p.x + j, p.y + i]])), C.text);
    if (c.pri) g.brackets(p.x, p.y, 7, C.text);
  });
  const taken = g.texts.map((t) => [t.x0, t.y0 + 1, t.x1, t.y1]).concat(shown.map((q) => [q.p.x - 4, q.p.y - 4, q.p.x + 4, q.p.y + 4]));
  if (primary) taken.push([primary.x - 8, primary.y - 8, primary.x + 8, primary.y + 8]);
  const free = (r) => r[0] >= 9 && r[2] <= 196 && r[1] >= 37 && r[3] <= 217 && !taken.some((t) => r[0] < t[2] - 0.5 && r[2] > t[0] + 0.5 && r[1] < t[3] - 1 && r[3] > t[1] + 1);
  shown.forEach((q) => {
    const c = q.p.c, chips = [q.p].concat(q.under).filter((p) => p.c.on).map((p) => p.c), tag = c.pri ? signed(c.el) + '°' : '';
    if (chips.length) {
      const cw = chips.length * 8 - 1, w = cw + (tag ? tag.length * 6 + 2 : 0), off = c.pri ? 10 : 7;
      const at = [[off, -5], [-off - w, -5], [-w / 2, -off - 8], [-w / 2, off - 1], [off, -13], [off, 4], [-off - w, -13], [-off - w, 4], [off + 8, -5], [-off - w - 8, -5], [-w / 2, -off - 17], [-w / 2, off + 8], [off + 6, -21], [off + 6, 12], [-off - w - 6, -21], [-off - w - 6, 12]];
      const spot = at.find(([dx, dy]) => free([q.p.x + dx, q.p.y + dy, q.p.x + dx + w, q.p.y + dy + 9])) || at[0];
      const x = Math.round(q.p.x + spot[0]), y = Math.round(q.p.y + spot[1]);
      taken.push([x, y, x + w, y + 9]);
      if (Math.abs(spot[1] + 5) > 9 || spot[0] > off + 2 || spot[0] + w < -off - 2) g.line(q.p.x, q.p.y, x + w / 2 < q.p.x ? x + w : x - 1, y + 4, c.on ? c.col : C.muted);
      g.box(x - 1, y - 1, w + 2, 11, C.bg);
      chips.forEach((k, i) => { g.box(x + i * 8, y, 7, 9, k.col); g.text(x + i * 8 + 3.5, y, k.slot + 1, { mid: true, c: C.bg }); });
      if (tag) g.text(x + cw + 2, y, tag, { c: c.col });
      chips.forEach((k, i) => g.hit(x + i * 8, y, 7, 9, () => m.select(k.id), 'Channel ' + (k.slot + 1)));
    }
    const cycle = [q.p].concat(q.under), next = cycle[(cycle.findIndex((p) => p.c.sel) + 1) % cycle.length].c;
    g.hit(Math.round(q.p.x) - 5, Math.round(q.p.y) - 5, 10, 10, () => m.select(next.id), next.name);
  });
  points.filter((p) => !tracked(p)).forEach((p) => g.hit(Math.round(p.fx) - 4, Math.round(p.fy) - 4, 8, 8, () => m.select(p.c.id), p.c.name));
  g.text(10, 207, m.range ? metres(m.range) + ' · linear' : 'ALL · log · rim 100,000 km', { c: C.dim });
}
const RANGES = [['ALL', 0], ['1 km', 1e3], ['10 km', 1e4], ['100 km', 1e5]];
class Component extends DCLogic {
  state = { scene: START, range: SCENES[START].range, at: LEVEL, marks: SCENES[START].marks, primary: SCENES[START].primary, sel: SCENES[START].primary, scroll: 0, tumble: false };
  componentWillUnmount() { clearInterval(this.timer); }
  renderVals() {
    const st = this.state, scene = SCENES[st.scene], list = scene.list.map((r) => seen(r, st.at)).sort((a, b) => a.d - b.d);
    list.forEach((c) => { c.on = c.id in st.marks; c.slot = st.marks[c.id]; c.col = c.on ? COL[c.slot] : C.dim; c.pri = st.primary === c.id; c.sel = st.sel === c.id; });
    const set = (s) => this.setState(s);
    const toggle = (id) => {
      const marks = Object.assign({}, this.state.marks);
      let primary = this.state.primary;
      if (id in marks) { delete marks[id]; if (primary === id) primary = null; }
      else { const used = Object.values(marks), free = [0, 1, 2, 3, 4, 5, 6, 7].find((i) => !used.includes(i)); if (free === undefined) return set({ sel: id }); marks[id] = free; if (!primary) primary = id; }
      set({ marks, primary, sel: id });
    };
    const load = (k) => set({ scene: k, scroll: 0, marks: SCENES[k].marks, primary: SCENES[k].primary, sel: SCENES[k].primary, range: SCENES[k].range });
    const rotate = (kind, deg) => set({ at: turn(this.state.at, kind, deg) });
    const tumble = () => {
      clearInterval(this.timer);
      if (!this.state.tumble) this.timer = setInterval(() => set({ at: turn(turn(turn(this.state.at, 'yaw', 2.4), 'pitch', 1.1), 'roll', 0.7) }), 140);
      set({ tumble: !this.state.tumble });
    };
    const m = { list, marked: list.filter((c) => c.on), selected: list.find((c) => c.sel) || list[0], primary: list.find((c) => c.pri), range: st.range,
      scroll: st.scroll, select: (id) => set({ sel: id }), toggle, scrollTo: (n) => set({ scroll: n }), sort: () => set({ scroll: 0 }),
      clear: () => set({ marks: {}, primary: null }), setPrimary: (id) => { if (!(id in this.state.marks)) toggle(id); set({ primary: id, sel: id }); } };
    const wheel = (e) => {
      const now = Date.now(); if (now - (this.wheeled || 0) < 160 || !e.deltaY) return; this.wheeled = now;
      const i = STEPS.indexOf(this.state.range);
      set({ range: STEPS[Math.max(0, Math.min(STEPS.length - 1, i + (e.deltaY > 0 ? 1 : -1)))] });
    };
    // The computer at 3 screen pixels to one, in the middle of a 1512 x 1078 window.
    const g = new G(3, 115, 179);
    chrome(g, m);
    RANGES.forEach(([s, d], i) => g.button(10 + i * 43, 25, 41, s, () => set({ range: d }), { on: st.range === d }));
    radar(g, m);
    contactList(g, m);
    detail(g, m);
    const k = new G(3, 0, 1078);
    k.box(0, 0, 504, 36, '#2B2B2B');
    const sw = (x, y, w, label, go, on) => { k.box(x, y, w, 13, on ? '#C9C9C9' : '#444444'); k.text(x + w / 2, y + 2, label, { mid: true, c: on ? '#111111' : '#F0F0F0' }); k.hit(x, y, w, 13, go, label); };
    k.text(8, 6, 'TURN YOUR CRAFT:', { c: '#C9C9C9' });
    [['nose up', 'pitch', 15], ['nose dn', 'pitch', -15], ['yaw L', 'yaw', -15], ['yaw R', 'yaw', 15], ['roll L', 'roll', -15], ['roll R', 'roll', 15]]
      .forEach(([label, kind, deg], i) => sw(112 + i * 48, 4, 46, label, () => rotate(kind, deg)));
    sw(406, 4, 36, 'level', () => set({ at: LEVEL })); sw(445, 4, 44, 'tumble', tumble, st.tumble);
    k.text(8, 22, 'SCENE:', { c: '#C9C9C9' });
    Object.entries(SCENES).forEach(([key, s], i) => sw(112 + i * 60, 20, 58, s.label, () => load(key), st.scene === key));
    return { boxes: g.boxes.concat(k.boxes), texts: g.texts.concat(k.texts), hits: g.hits.concat(k.hits), wheel };
  }
}
