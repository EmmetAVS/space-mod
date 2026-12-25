#!/usr/bin/env python3
"""Reference states for the CORE-14 acceptance suite.

    python3 acceptance/core14/reference/generate.py             # writes coast.csv

Uses the CORE-01 suite's independent propagator (acceptance/reference/generate_fixtures.py: classical
anomalies in decimal arithmetic) at 110 digits, checked at 150. The suite's Java reference solves the
universal Kepler equation in binary arithmetic instead; ReferenceTest compares the two. Nothing here
comes from the engine.

Columns: id, family, position and velocity (doubles), mu, elapsed microseconds, exact position and
velocity, eccentricity, periapsis distance, period (empty if open), and the first instant at or after
the start at which the distance falls through 1e-6 |r0| (empty if never). Times are in seconds.
"""

import importlib.util
import math
import os
import random
import sys
from decimal import Decimal as D, InvalidOperation, localcontext

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, os.path.join(ROOT, "reference"))
import generate_fixtures as g  # noqa: E402

spec = importlib.util.spec_from_file_location("core13_generate",
                                              os.path.join(ROOT, "core13", "reference", "generate.py"))
core13 = importlib.util.module_from_spec(spec)
spec.loader.exec_module(core13)

OUT = os.path.join(ROOT, "src", "test", "resources", "core14", "coast.csv")
LIMIT = 1 << 62
YEAR = 31_557_600_000_000
MARKS = [YEAR, 100 * YEAR, 1000 * YEAR, 100_000 * YEAR, LIMIT]
BODIES = [(1.3271244e20, 695_700_000.0), (3.98600435507e14, 6_371_008.8), (4.902800118e12, 1_737_400.0)]


def log(rng, lo, hi):
    return 10 ** rng.uniform(math.log10(lo), math.log10(hi))


FAMILIES = {
    "circular": lambda rng: rng.choice((0.0, log(rng, 1e-17, 1e-3))),
    "ordinary": lambda rng: rng.uniform(1e-3, 0.72),
    "elongated": lambda rng: rng.uniform(0.72, 0.99),
    "very": lambda rng: 1 - log(rng, 1e-12, 1e-2),
    "nearpar": lambda rng: 1 + rng.choice((-1, 1)) * log(rng, 1e-14, 1e-9),
    "hyperbolic": lambda rng: 1 + log(rng, 1e-8, 9),
    "radial": lambda rng: rng.choice((1 - log(rng, 1e-9, 0.05), 1 + log(rng, 1e-9, 8))),
    "parabola": None,
}


def parabola(rng):
    tri, m = rng.choice(core13.TRIPLES)
    k = 2.0 ** rng.randint(8, 34)
    r = tuple(x * k for x in tri)
    w = [rng.randint(-1000, 1000) for _ in range(3)]
    s = 2.0 ** rng.randint(-12, 0)
    v = tuple(x * s for x in w)
    mu = sum(x * x for x in w) * s * s * m * k / 2
    return r, v, mu


def case(name, n):
    rng = random.Random(f"core14-{name}-{n}")
    while True:
        if name == "parabola":
            r, v, mu = parabola(rng)
            if not any(g.cross([D(x) for x in r], [D(x) for x in v])):
                continue
        else:
            e = FAMILIES[name](rng)
            if n % 4 < 3:
                mu, radius = BODIES[n % 4]
                r0 = radius * log(rng, 0.6, 1e4)
            else:
                mu, r0 = log(rng, 1e-2, 2e20), log(rng, 10, 1.5e13)
            de = D(e)
            top = g.dpi() if e < 1 else core13.acos(-1 / de)
            if name == "radial":
                ratio = 1 + D(log(rng, *rng.choice(((1e3, 1e6), (1.1e6, 1e9)))))
                cnu = ((1 + de) / ratio - 1) / de
                if not -1 < cnu < 1:
                    continue
                nu = core13.acos(cnu) * rng.choice((-1, 1))
            elif e == 0:
                nu = D(0)
            else:
                nu = top * D(rng.uniform(-0.98, 0.98))
            try:
                r, v = g.from_elements(mu, r0, repr(e), nu, *core13.angles(rng))
            except (ValueError, InvalidOperation):
                continue
        rr = math.sqrt(sum(x * x for x in r))
        if not (1e-2 <= mu <= 2e20 and 10 <= rr <= 1.5e13 and math.sqrt(rr ** 3 / mu) >= 100):
            continue
        sign = rng.choice((-1, 1, 1))
        micros = sign * (rng.choice(MARKS) if n % 2 else int(log(rng, 1, LIMIT)))
        t = D(micros) / 1_000_000
        res = g.propagate(r, v, mu, float(t), prec=110, dt_exact=t)
        res2 = g.propagate(r, v, mu, float(t), prec=150, dt_exact=t)
        if res2.e > 10:
            continue
        break
    for a, b, start in ((res.r, res2.r, res2.r0n), (res.v, res2.v, g.norm(res2.v0))):
        size = max(start, g.norm(b))
        assert g.norm([a[i] - b[i] for i in range(3)]) <= size * D(10) ** -60, (name, n)
    close = core13.crossing(r, v, mu, D("9.99999999999999954748111825886258685613938723690807819366455078125e-7"))
    cells = [f"{name}-{n}", name] + [repr(x) for x in list(r) + list(v) + [mu]] + [str(micros)]
    cells += [format(x, ".59e") for x in list(res2.r) + list(res2.v) + [res2.e, res2.q]]
    cells += ["" if x is None else format(x, ".59e") for x in (res2.period, close)]
    return ",".join(cells)


def main():
    assert D(1e-6) == D("9.99999999999999954748111825886258685613938723690807819366455078125e-7")
    rows = []
    for name in FAMILIES:
        for n in range(48):
            with localcontext() as c:
                c.prec = 150
                rows.append(case(name, n))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as fh:
        fh.write("# Written by acceptance/core14/reference/generate.py; 60 significant digits.\n")
        fh.write("id,family,r0x,r0y,r0z,v0x,v0y,v0z,mu,micros,rx,ry,rz,vx,vy,vz,e,q,period,close\n")
        fh.writelines(row + "\n" for row in rows)
    print(len(rows), "cases")


if __name__ == "__main__":
    main()
