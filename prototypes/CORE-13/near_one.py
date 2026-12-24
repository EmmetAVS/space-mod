"""Spans with a minimum-distance fraction close to 1 (finding 2), classified at 80 digits.

    <venv>/bin/python -I prototypes/CORE-13/near_one.py out.csv [count] [seed]

1 - f is log-uniform from 2^-53 to 0.5; starts are near apoapsis, near periapsis or anywhere;
e is log-uniform down to 1e-9 for ellipses. Durations end near a crossing of c = f |r0|, or are
arbitrary. Columns: mu,rx,ry,rz,vx,vy,vz,dt,f,inside.
"""
import math, multiprocessing, os, random, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "tools", "reference"))
import generate_reference as g
from mpmath import mp, mpf


def block(args):
    seed, count = args
    rng = random.Random(seed)
    out = []
    while len(out) < count:
        gap = 2.0 ** rng.uniform(-53, -1)
        f = 1.0 - gap
        if f >= 1.0:
            f = math.nextafter(1.0, 0.0)
        mu = 10 ** rng.uniform(-2, 20.3)
        a = 10 ** rng.uniform(1.5, 12.5)
        kind = rng.choice(["ell", "ell", "ell", "hyp"])
        if kind == "ell":
            e = min(0.999, 10 ** rng.uniform(-9, 0))
            where = rng.choice(["apo", "apo", "peri", "any"])
            small = 10 ** rng.uniform(-9, 0) * rng.choice([-1, 1]) * (rng.random() > 0.2)
            nu = {"apo": mp.pi + small, "peri": small, "any": rng.uniform(-3.14, 3.14)}[where]
            p = a * (1 - mpf(e) ** 2)
            span = 2 * math.pi * math.sqrt(a) * a / math.sqrt(mu)
        else:
            e = 1 + 10 ** rng.uniform(-6, 0.9)
            nu = rng.uniform(-0.95, 0.95) * mp.acos(-1 / mpf(e))
            p = a * (1 + mpf(e))
            span = 2 * math.pi * math.sqrt(a) * a / math.sqrt(mu)
        pos, vel = g.anomaly_state(mu, p, e, nu)
        R = g.rotation(*(mpf(rng.uniform(0, 6)) for _ in range(3)))
        r = tuple(float(x) for x in g.apply(R, [mpf(x) for x in pos]))
        v = tuple(float(x) for x in g.apply(R, [mpf(x) for x in vel]))
        try:
            o = g.Orbit(mu, r, v)
        except ValueError:
            continue
        c = mpf(f) * o.rm0
        dt = rng.choice([-1, 1]) * span * 10 ** rng.uniform(-6, 0.5)
        if rng.random() < 0.6 and o.periapsis_distance() < c:  # end near a crossing of c
            if o.conic == "ELLIPTIC":
                E = mp.acos((1 - c / o.a) / o.e)
                tau, tp, P = (E - o.e * mp.sin(E)) / o.n, o.time_to_periapsis(), o.period
                t = tp + rng.choice([-1, 1]) * tau + P * rng.choice([-1, 0, 0, 1])
            elif o.conic == "HYPERBOLIC":
                H = mp.acosh((1 + c / o.a) / o.e)
                t = o.time_to_periapsis() + rng.choice([-1, 1]) * (o.e * mp.sinh(H) - H) / o.n
            else:
                continue
            dt = float(t)
            for _ in range(rng.randrange(4)):
                dt = math.nextafter(dt, rng.choice([-math.inf, math.inf]))
        if dt == 0 or not math.isfinite(dt):
            continue
        dmin = o.min_distance_in_span(dt)
        if abs(dmin - c) < c * mpf(10) ** -50:
            continue
        out.append(",".join(repr(x) for x in (mu, *r, *v, dt, f)) + f",{int(dmin < c)}")
    return out


if __name__ == "__main__":
    count = int(sys.argv[2]) if len(sys.argv) > 2 else 6000
    seed = int(sys.argv[3]) if len(sys.argv) > 3 else 1
    with multiprocessing.Pool(8) as pool:
        rows = pool.map(block, [(seed * 1000 + i, count // 24) for i in range(24)])
    with open(sys.argv[1], "w") as fh:
        for b in rows:
            fh.write("\n".join(b) + "\n")
