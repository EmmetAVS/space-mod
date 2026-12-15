"""Independent 80-digit classification of near-boundary spans for the near-radial rule
(ExecPlan 001, D30 and Milestone 8; task spec, near-radial rule).

Writes core/src/test/resources/reference/near_radial_boundary.csv with columns
id,mu,rx,ry,rz,vx,vy,vz,dt,f,inside,kind. Two populations: f = 1e-6 ("small") and f drawn from
[1e-6, 0.9] ("wide", which also exercises elliptic spans over several periods). A third population ("outer") starts moderate ellipses in
their outer half, which the classifier measures from apoapsis. Spans are built
around three boundaries: the periapsis distance itself (kind "rp"), the time at which the orbit
crosses radius c = f·|r0| (kind "edge", the double nearest that time and up to 4 ulps either
side), and deep passages (kind "deep"). The expected classification is d_min < c, with d_min from
the classical 80-digit solution in generate_reference.Orbit. Cases whose d_min lies within a
relative 1e-50 of c are skipped, because the reference itself cannot decide them.

Usage: tools/reference/.venv/bin/python -I tools/reference/near_radial_boundary.py
"""
import sys, random, math
import os
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import generate_reference as g
from mpmath import mp, mpf
mp.dps = 80
F0 = 1e-6
OUT = os.path.join(HERE, "..", "..", "core", "src", "test", "resources", "reference",
                   "near_radial_boundary.csv")
ROWS_PER_MODE = 1000

def unit():
    z = rng.uniform(-1, 1); t = rng.uniform(0, 2 * math.pi); q = math.sqrt(1 - z * z)
    return (q * math.cos(t), q * math.sin(t), z)

def make_state(mu, r0, rp, e):
    p = rp * (1 + e); h = math.sqrt(mu * p); vt = h / r0
    vr2 = mu * (2 / r0 - (1 - e * e) / p) - vt * vt
    if not vr2 > 0: return None
    u = unit(); w = unit()
    d = sum(a * b for a, b in zip(u, w)); w = [a - d * b for a, b in zip(w, u)]
    wn = math.sqrt(sum(x * x for x in w)); w = [x / wn for x in w]
    r = tuple(x * r0 for x in u)
    v = tuple(-math.sqrt(vr2) * a + vt * b for a, b in zip(u, w))
    return r, v

def time_peri_to(o, c):
    """Time from periapsis to radius c (c > rp), 80 digits."""
    c = mpf(c)
    if o.conic == "ELLIPTIC":
        E = mp.acos((1 - c / o.a) / o.e); return (E - o.e * mp.sin(E)) / o.n
    if o.conic == "HYPERBOLIC":
        H = mp.acosh((1 + c / o.a) / o.e); return (o.e * mp.sinh(H) - H) / o.n
    D = mp.sqrt(2 * c / o.p - 1); return mp.sqrt(o.p ** 3 / o.mu) / 2 * (D + D ** 3 / 3)

def generate(mode, seed, rows, out):
    global MODE, rng
    MODE = mode
    rng = random.Random(seed)
    n = wrote = 0
    while wrote < rows:
        n += 1
        mu = 10 ** rng.uniform(-2, 20); r0 = 10 ** rng.uniform(1, 13)
        kind = rng.choice(["edge", "edge", "rp", "deep"])
        F = F0 if MODE == 'small' else 10 ** rng.uniform(-6, math.log10(0.9))
        cls = rng.choice(["ell", "near1", "hyp"] if MODE == 'small' else ["ell", "ell", "near1", "hyp"])
        e = {"ell": 1 - 10 ** rng.uniform(-3, -0.3), "near1": 1 + rng.choice([-1, 1]) * 10 ** rng.uniform(-12, -6),
             "hyp": 1 + 10 ** rng.uniform(-3, 0.95)}[cls]
        if kind == "rp":
            frac = F * (1 + rng.choice([-1, 1]) * 10 ** rng.uniform(-15.5, -12))
        elif kind == "deep":
            frac = F * 10 ** rng.uniform(-6, -0.01)
        else:
            frac = F * 10 ** rng.uniform(-3, -0.01)
        if MODE == "outer":
            # Moderate ellipse started in its outer half (a < |r0| < r_a), where the classifier
            # measures the start from apoapsis.
            cls = "ell"
            e = rng.uniform(0.3, 0.95)
            frac = 1 / rng.uniform(1 / (1 - e), 0.999 * (1 + e) / (1 - e))
            if kind == "rp":
                F = frac / (1 + rng.choice([-1, 1]) * 10 ** rng.uniform(-15.5, -12))
            elif 0.9 / frac < 1.05:
                continue
            else:
                F = frac * 10 ** rng.uniform(0.01, math.log10(0.9 / frac))
            if not F < 1:
                continue
        if frac >= 1: continue
        st = make_state(mu, r0, frac * r0, e)
        if st is None: continue
        r, v = st
        try:
            o = g.Orbit(mu, r, v)
        except Exception:
            continue
        tp = o.time_to_periapsis()
        if not tp > 0: continue
        c = F * o.rm0
        if kind == "edge":
            if not o.periapsis_distance() < c: continue
            tc = time_peri_to(o, c)
            edge = tp - tc if rng.random() < 0.5 else tp + tc   # inbound or outbound crossing of c
            if o.conic == 'ELLIPTIC' and MODE != 'small':
                edge += rng.randint(0, 5) * o.period
            dt = float(edge)
            for _ in range(rng.randint(-3, 3) if rng.random() < 0.7 else 0):
                pass
            k = rng.randint(-4, 4)
            for _ in range(abs(k)):
                dt = math.nextafter(dt, math.inf if k > 0 else -math.inf)
        else:
            dt = float(tp * mpf(rng.uniform(1.05, 3)))
        if o.conic == "ELLIPTIC" and kind != 'edge' and MODE != 'small':
            dt = float(tp + mpf(rng.uniform(-0.5, 6)) * o.period)
        if abs(dt) > 30 * 86400 or dt == 0: continue
        sgn = 1
        if rng.random() < 0.3:   # mirror: reverse velocity, negative duration
            v = tuple(-x for x in v); dt = -dt
            o = g.Orbit(mu, r, v)
        dmin = o.min_distance_in_span(dt)
        margin = (dmin - c) / c
        if abs(margin) < mpf(10) ** -50: continue
        out.write("%s_%04d," % (mode, wrote) + ",".join(repr(x) for x in (mu, *r, *v, dt, F))
                  + ",%d,%s-%s\n" % (1 if dmin < c else 0, kind, cls))
        wrote += 1
    print(mode, "wrote", wrote, "of", n, "attempts")


def main():
    with open(OUT, "w") as out:
        out.write("id,mu,rx,ry,rz,vx,vy,vz,dt,f,inside,kind\n")
        generate("small", 7, ROWS_PER_MODE, out)
        generate("wide", 8, ROWS_PER_MODE, out)
        generate("outer", 9, ROWS_PER_MODE // 2, out)


if __name__ == "__main__":
    main()
