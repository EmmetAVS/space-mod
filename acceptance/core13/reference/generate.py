#!/usr/bin/env python3
"""Reference cases for the CORE-13 acceptance suite.

    python3 acceptance/core13/reference/generate.py             # writes the two CSV files
    python3 acceptance/core13/reference/generate.py --confirm FILE   # recomputes inputs listed in FILE

Uses the CORE-01 suite's independent propagator (acceptance/reference/generate_fixtures.py: classical
anomalies in decimal arithmetic) at 110 digits. Every classification and expected state is computed
again at 150 digits and must agree. Nothing here comes from the engine.

rule.csv      R1. Spans just inside and just outside the near-radial boundary, for fractions from
              1e-6 to the largest double below 1. The boundary is approached in both ways: the
              fraction is one of the two doubles around the exact d_min/|r0|, or the duration is a
              double next to the exact instant at which |r(t)| = f|r0|.
accuracy.csv  R2. Spec cases D to G, and seeded cases over the whole range, in the corner
              mu >= 1e18 with |r0| <= 1 km, and in the regions R2 names.
"""

import decimal
import math
import os
import random
import subprocess
import sys
from decimal import Decimal as D, localcontext

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, os.path.join(ROOT, "reference"))
import generate_fixtures as g  # noqa: E402

PREC = 110
CHECK = 150
DAYS30 = 2592000.0
OUT = os.path.join(ROOT, "src", "test", "resources", "core13")
BELOW_ONE = math.nextafter(1.0, 0.0)


def supported(r, mu, dt, e):
    n = g.norm([D(x) for x in r])
    return 1e-2 <= mu <= 2e20 and 10 <= n <= D("1.5e13") and abs(dt) <= DAYS30 and e <= 10


def classify(res, f):
    """True if the span must fail. Refuses to decide within 1e-60 relative."""
    lim = D(f) * res.r0n
    if abs(res.min_dist - lim) <= lim * D(10) ** -60:
        return None
    return res.min_dist < lim


def acos(u):
    return 2 * g.datan2((1 - u).sqrt(), (1 + u).sqrt())


def crossing(r, v, mu, f):
    """First instant t > 0 at which |r| falls through f|r0|, or None. Decimal at the current precision."""
    r0 = [D(x) for x in r]
    v0 = [D(x) for x in v]
    m = D(mu)
    rr = g.norm(r0)
    c = D(f) * rr
    rv = g.dot(r0, v0)
    h = g.cross(r0, v0)
    en = g.dot(v0, v0) / 2 - m / rr
    if en == 0:
        s = rv / m.sqrt()
        disc = s * s - 2 * (rr - c)
        if s >= 0 or disc < 0:
            return None
        x = -s - disc.sqrt()
        return (rr * x + s * x * x / 2 + x * x * x / 6) / m.sqrt()
    a = -m / (2 * en)
    e = (1 + 2 * en * g.dot(h, h) / (m * m)).sqrt()
    u = (1 - c / a) / e
    if en < 0:
        if abs(u) >= 1:
            return None
        n = (m / a ** 3).sqrt()
        es = rv / (m * a).sqrt()
        e0 = g.datan2(es, 1 - rr / a)
        x = -acos(u)
        while x <= e0:
            x += 2 * g.dpi()
        return ((x - e * g.sincos(x)[0]) - (e0 - es)) / n
    if u <= 1 or rv >= 0:
        return None
    n = (m / (-a) ** 3).sqrt()
    esh = rv / (-m * a).sqrt()
    h0 = g.dasinh(esh / e)
    x = -g.dasinh((u * u - 1).sqrt())
    if x <= h0:
        return None
    return ((e * g.dsinh_cosh(x)[0] - x) - (esh - h0)) / n


class Row:
    pass


def finish(cid, group, r, v, mu, dt, f):
    """The CSV row for one case, or None if it cannot be decided."""
    with localcontext() as c:
        c.prec = PREC
        try:
            res = g.propagate(r, v, mu, dt, prec=PREC)
            res2 = g.propagate(r, v, mu, dt, prec=CHECK)
        except (ValueError, decimal.InvalidOperation, decimal.DivisionByZero):
            return None
        bad = classify(res, f)
        if bad is None:
            return None
        assert bad == classify(res2, f), cid
        ok = supported(r, mu, dt, float(res2.e))
        margin = float(res2.min_dist / (D(f) * res2.r0n) - 1)
        row = [cid, group, "FAIL" if bad else "OK", "in" if ok else "out", repr(f)]
        row += [repr(x) for x in list(r) + list(v) + [mu, dt]]
        if not bad:
            scale_r = max(res2.r0n, g.norm(res2.r))
            scale_v = max(g.norm(res2.v0), g.norm(res2.v))
            assert g.norm([res.r[i] - res2.r[i] for i in range(3)]) <= scale_r * D(10) ** -40, cid
            assert g.norm([res.v[i] - res2.v[i] for i in range(3)]) <= scale_v * D(10) ** -40, cid
            case = g.Case(cid, group, r, v, mu, dt)
            kr, kv = g.kappa(case, res2) if ok else (D(0), D(0))
            row += [format(x, ".34e") for x in list(res2.r) + list(res2.v)]
            row += [repr(float(kr)), repr(float(kv))]
        else:
            row += [""] * 8
        row += [res2.conic, repr(float(res2.e)), "" if res2.period is None else repr(float(res2.periods)), repr(margin)]
        return ",".join(row)


HEADER = ("id,group,expect,range,fraction,r0x,r0y,r0z,v0x,v0y,v0z,mu,dt,rx,ry,rz,vx,vy,vz,"
          "kappa_r,kappa_v,conic,e,periods,margin")


# ---------------------------------------------------------------------------
# R1
# ---------------------------------------------------------------------------

def angles(rng):
    return repr(rng.uniform(0, 2 * math.pi)), repr(rng.uniform(0, math.pi)), repr(rng.uniform(0, 2 * math.pi))


def log(rng, lo, hi):
    return 10 ** rng.uniform(math.log10(lo), math.log10(hi))


def pick_fraction(rng, small):
    if small:
        return rng.choice((1e-6, log(rng, 1e-6, 0.5), log(rng, 1e-6, 0.5)))
    u = rng.random()
    if u < 0.12:
        return 1 - 2 ** -53
    if u < 0.2:
        return 1 - rng.choice((2, 3, 4, 8, 64, 1024)) * 2 ** -53
    return 1 - log(rng, 2 ** -53, 0.5)


def pick_e(rng, kind):
    return {"circular": lambda: log(rng, 1e-7, 1e-2),
            "ellipse": lambda: rng.uniform(0.01, 0.99),
            "nearpar-": lambda: 1 - log(rng, 1e-13, 1e-2),
            "nearpar+": lambda: 1 + log(rng, 1e-13, 1e-2),
            "hyperbola": lambda: rng.choice((rng.uniform(1.01, 2), rng.uniform(2, 9.9)))}[kind]()


def scale(rng, dtmax):
    """mu and |r0| inside the supported range with a dynamic time below dtmax."""
    while True:
        r0 = log(rng, 10.5, 1.4e13)
        t = log(rng, 1e-7, dtmax)
        mu = r0 ** 3 / t ** 2
        if 1.1e-2 <= mu <= 1.9e20:
            return r0, mu


TRIPLES = [((1, 2, 2), 3), ((2, 3, 6), 7), ((1, 4, 8), 9), ((4, 4, 7), 9), ((2, 6, 9), 11), ((6, 6, 7), 11)]


def rule_job(args):
    """Rows for one orbit and one fraction."""
    seed, n = args
    rng = random.Random(f"core13-rule-{seed}-{n}")
    kinds = ["circular", "ellipse", "nearpar-", "parabola", "nearpar+", "hyperbola"]
    kind = kinds[n % 6]
    starts = ["graze", "inbound", "apoapsis", "return"] if kind in ("circular", "ellipse", "nearpar-") \
        else ["graze", "inbound"]
    start = starts[(n // 6) % len(starts)]
    f = pick_fraction(rng, small=(n // 24) % 3 == 0)
    outside = n % 29 == 28
    with localcontext() as c:
        c.prec = PREC
        if kind == "parabola":
            start = "inbound"
            tri, m = rng.choice(TRIPLES)
            tri = [x * rng.choice((-1, 1)) for x in rng.sample(tri, 3)]
            k = 2.0 ** rng.randint(4, 38)
            r = tuple(x * k for x in tri)
            while True:
                w = [rng.randint(-1000, 1000) for _ in range(3)]
                if sum(w[i] * tri[i] for i in range(3)) < 0 and any(g.cross([D(x) for x in w], [D(x) for x in tri])):
                    break
            s = 2.0 ** rng.randint(-8, 12)
            v = tuple(x * s for x in w)
            mu = sum(x * x for x in w) * s * s * m * k / 2
            assert D(mu) * 2 == g.dot([D(x) for x in v], [D(x) for x in v]) * D(m * k)
            if rng.random() < 0.5:   # f placed at the periapsis
                q = g.propagate(r, v, mu, 1.0, prec=PREC).q
                start = "graze"
                f = float(q / (D(m) * D(k)))
        else:
            r0, mu = scale(rng, 1e6)
            e = pick_e(rng, kind)
            if outside:
                r0, mu = r0 * rng.choice((1, 1, 1e-3, 1e2)), mu * rng.choice((1, 1e-3, 1e2))
                if kind == "hyperbola":
                    e = rng.uniform(11, 100)
            de = D(e)
            if start == "graze":       # start just before periapsis (or far before, for small f): f = q/r0
                cnu = ((1 + de) * D(f) - 1) / de
                if not -1 < cnu < 1:
                    f = float((1 - de) / (1 + de) * D("1.2")) if e < 1 else 0.5
                    f = min(max(f, 2e-6), BELOW_ONE)
                    cnu = ((1 + de) * D(f) - 1) / de
                    if not -1 < cnu < 1:
                        return []
                nu = -acos(cnu)
            elif start == "inbound":
                top = g.dpi() if e < 1 else acos(-1 / de)
                nu = -top * D(rng.uniform(0.02, 0.98))
            elif start == "apoapsis":
                nu = g.dpi() + D(rng.choice((0.0, 1.0, -1.0)) * log(rng, 1e-12, 1e-1))
            else:
                nu = g.dpi() * D(rng.uniform(0.0, 0.98))
            try:
                r, v = g.from_elements(mu, r0, repr(e), nu, *angles(rng))
            except (ValueError, decimal.InvalidOperation):
                return []
            if start == "graze":
                probe = g.propagate(r, v, mu, 1.0, prec=PREC)
                f = float(probe.q / probe.r0n)
        if not 1e-6 <= f < 1:
            return []
        spans = []   # (tag, dt, fraction)
        around = [f, math.nextafter(f, 0), math.nextafter(f, 1), math.nextafter(math.nextafter(f, 1), 1)] \
            if start == "graze" else [f]
        probe = g.propagate(r, v, mu, 1.0, prec=PREC)
        for ff in around:
            if not 1e-6 <= ff < 1:
                continue
            t = crossing(r, v, mu, ff)
            if t is not None:
                x = float(t)
                if x > 0 and math.isfinite(x):
                    near = [x, math.nextafter(x, 0), math.nextafter(x, math.inf)]
                    far = [x * (1 + s * d) for s in (-1, 1) for d in (1e-15, 1e-12, 1e-8, 1e-4, 0.1)]
                    far += [2.0 * x, 10.0 * x]
                    for dt in near + rng.sample(far, 3 if start == "graze" else 5):
                        spans.append(("cross", dt, ff))
            if start == "graze" and probe.tp is not None:
                tp = float(probe.tp)
                for dt in (tp, 2 * tp, tp * (1 + 1e-9), tp * rng.uniform(1, 40)):
                    spans.append(("through", dt, ff))
            if probe.period is not None:
                spans.append(("many", float(probe.period) * log(rng, 1, 1e9), ff))
        if start in ("graze", "inbound"):
            spans.append(("away", -float(probe.tp or 1) * rng.uniform(0.01, 0.9), f))
        rows = []
        back = rng.random() < 0.5
        seen = set()
        for i, (tag, dt, ff) in enumerate(spans):
            rr, vv = r, v
            if back:
                vv, dt = tuple(-x for x in v), -dt
            if dt == 0 or (dt, ff) in seen:
                continue
            seen.add((dt, ff))
            if abs(dt) > DAYS30 * (100 if outside else 1):
                continue
            row = finish(f"rule-{n:04d}-{i:02d}-{kind}-{start}-{tag}", "outside" if outside else "rule", rr, vv, mu, dt, ff)
            if row and (outside or row.split(",")[3] == "in"):
                rows.append(row)
        return rows


SPEC_RULE = [
    ("A", 0.99999, 3.98600435507e14, (20000000.0, 0.0, 0.0), (0.0, 3156.7, 0.0), 7600.0),
    ("B", 0.9999999999997948, 115972.75271660631, (-2530850989.6088376, -1326300735.900742, -5058168983.225359),
     (0.0008540398183240754, -0.001968124132617554, 9.290384768410099e-05), 329.00302854382784),
    ("C", 0.9999999999975931, 26830923394.801453, (4398.533324859724, 240.78040676063608, -790.2466404570357),
     (-2.2428092228983143, -2334.9762320171494, -723.9279091155514), 7.132021652809838e-05),
]

SPEC_ACCURACY = [
    ("D", 1.1424550670246167e20, (1.747256562542293, -51.26811707910284, -1.6917845828520015),
     (-1.9802292802475584e8, 5.9013227617562e9, 1.961309494825702e8), 18561.396207292288),
    ("E", 2.0223657421893248e15, (-0.7327846188297944, -26.763462283986563, -2.3081637947512808),
     (-814191.8607138878, -2.9261592944872793e7, -2540541.034907246), -722711.371552772),
    ("F", 2.1494115395843633e19, (-3.5856670462806535, 10.353111961268079, 10.549010234340079),
     (-2.0337567591828352e8, 1.2632933970978348e9, 1.086850344699269e9), -701109.7894866697),
    ("G", 3.0986947966894383e9, (-6.521812891603538, 16.385637610194554, -29.779921640716),
     (4522.709100901147, -5993.815133743732, 11076.160585055351), -2461272.09747287),
]


# ---------------------------------------------------------------------------
# R2
# ---------------------------------------------------------------------------

def accuracy_job(args):
    group, n = args
    rng = random.Random(f"core13-accuracy-{group}-{n}")
    for _ in range(1000):
        if group == "corner" or (group != "range" and rng.random() < 0.5):
            mu, r0 = log(rng, 1e18, 2e20), log(rng, 10, 1000)
        else:
            mu, r0 = log(rng, 1e-2, 2e20), log(rng, 10, 1.5e13)
        dt = rng.choice((-1, 1)) * (log(rng, 1e-3, DAYS30) if rng.random() < 0.5 else rng.uniform(0, DAYS30))
        if group in ("range", "corner"):
            e = pick_e(rng, rng.choice(("circular", "ellipse", "nearpar-", "nearpar+", "hyperbola", "hyperbola")))
        elif group == "flyby":
            e = pick_e(rng, rng.choice(("nearpar+", "hyperbola", "hyperbola")))
        elif group == "revolutions":
            e = pick_e(rng, rng.choice(("circular", "ellipse", "nearpar-")))
        else:
            e = 1 - log(rng, 1e-16, 1e-3)
        with localcontext() as c:
            c.prec = PREC
            de = D(e)
            top = g.dpi() if e < 1 else acos(-1 / de)
            if group in ("flyby", "bound") and rng.random() < 0.6:
                # starting distance over periapsis from 1 to 1e6
                ratio = 1 + D(log(rng, 1e-6, 0.9e6))
                cnu = ((1 + de) / ratio - 1) / de
                if not -1 < cnu < 1:
                    continue
                nu = acos(cnu) * rng.choice((-1, 1))
            else:
                nu = top * D(rng.uniform(-0.99, 0.99))
            try:
                r, v = g.from_elements(mu, r0, repr(e), nu, *angles(rng))
                res = g.propagate(r, v, mu, dt, prec=60)
            except (ValueError, decimal.InvalidOperation):
                continue
            if group == "revolutions" and res.period is not None and res.periods < 1000:
                continue
            row = finish(f"{group}-{n:04d}", group, r, v, mu, dt, 1e-6)
        if row and row.split(",")[2] == "OK" and row.split(",")[3] == "in":
            return [row]
    raise RuntimeError(f"no case for {group} {n}")


def confirm(path):
    """Recomputes error and limit at 110/150 digits for lines: mu r0(3) v0(3) dt r(3) v(3)."""
    with open(path) as fh:
        for line in fh:
            x = [float(s) for s in line.split()[:14]]
            if len(x) < 14:
                continue
            mu, r, v, dt, rf, vf = x[0], tuple(x[1:4]), tuple(x[4:7]), x[7], x[8:11], x[11:14]
            with localcontext() as c:
                c.prec = PREC
                res = g.propagate(r, v, mu, dt, prec=PREC)
                kr, kv = g.kappa(g.Case("x", "x", r, v, mu, dt), res)
                n = 1 if res.period is None else min(max(float(res.periods), 1.0), 100.0)
                er = float(g.norm([D(rf[i]) - res.r[i] for i in range(3)]))
                ev = float(g.norm([D(vf[i]) - res.v[i] for i in range(3)]))
                lr = 0.01 * n + 1e-14 * float(max(res.r0n, g.norm(res.r))) + 8 * float(kr)
                lv = 1e-5 * n + 1e-14 * float(max(g.norm(res.v0), g.norm(res.v))) + 8 * float(kv)
                print(f"{res.conic} e={float(res.e):.6g} N={n:.4g} position {er:.4e} / {lr:.4e} = {er / lr:.4f}"
                      f"  velocity {ev:.4e} / {lv:.4e} = {ev / lv:.4f}  mu={mu!r} r={r} v={v} dt={dt!r}")


def write(name, rows):
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, name), "w") as fh:
        fh.write("# Written by acceptance/core13/reference/generate.py; expected states to 35 digits.\n")
        fh.write(HEADER + "\n")
        for row in rows:
            fh.write(row + "\n")
    print(name, len(rows))


def jobs():
    out = [("rule", (13, n)) for n in range(696)]
    for group, count in (("range", 700), ("corner", 500), ("flyby", 500), ("revolutions", 300), ("bound", 400)):
        out += [("accuracy", (group, n)) for n in range(count)]
    return out


def shard(i, n):
    """Job i, i + n, ... to standard output, each row prefixed with its job number."""
    for k, (kind, args) in enumerate(jobs()):
        if k % n == i:
            for row in (rule_job if kind == "rule" else accuracy_job)(args):
                print(f"{k}|{row}")


def main():
    if sys.argv[1:2] == ["--confirm"]:
        confirm(sys.argv[2])
        return
    if sys.argv[1:2] == ["--shard"]:
        shard(int(sys.argv[2]), int(sys.argv[3]))
        return
    # Plain child processes: a process pool needs semaphores, which a sandbox may refuse.
    n = os.cpu_count()
    children = [subprocess.Popen([sys.executable, os.path.abspath(__file__), "--shard", str(i), str(n)],
                                 stdout=subprocess.PIPE, text=True) for i in range(n)]
    found = {}
    outputs = [None] * n

    import threading

    def read(i):
        outputs[i] = children[i].communicate()[0]

    threads = [threading.Thread(target=read, args=(i,)) for i in range(n)]
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    if any(c.returncode for c in children):
        raise SystemExit("a shard failed")
    for text in outputs:
        for line in text.splitlines():
            k, row = line.split("|", 1)
            found.setdefault(int(k), []).append(row)
    rule = [finish(f"spec-{k}", "spec", r, v, mu, dt, f) for k, f, mu, r, v, dt in SPEC_RULE]
    accuracy = [finish(f"spec-{k}", "spec", r, v, mu, dt, 1e-6) for k, mu, r, v, dt in SPEC_ACCURACY]
    for k, (kind, _) in enumerate(jobs()):
        (rule if kind == "rule" else accuracy).extend(found.get(k, []))
    write("rule.csv", rule)
    write("accuracy.csv", accuracy)


if __name__ == "__main__":
    main()
