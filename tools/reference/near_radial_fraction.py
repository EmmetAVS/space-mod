"""Independent 80-digit classification of spans with a minimum-distance fraction f close to 1
(CORE-13, R1).

Writes core/src/test/resources/reference/near_radial_fraction.csv in the columns of
near_radial_boundary.csv: id,mu,rx,ry,rz,vx,vy,vz,dt,f,inside,kind. 1 - f is log-uniform from
2^-53 to 0.5. Ellipses (e down to 1e-9) start near apoapsis, near periapsis or anywhere;
hyperbolas and exact parabolas anywhere. Most spans end within 3 ulps of the time at which the
orbit crosses c = f |r0| (kind "edge"); the others have any duration (kind "any"). All rows are
inside CORE-01's supported range. The expected classification is d_min < c, from the classical
80-digit solution in generate_reference.Orbit; rows it cannot decide (within a relative 1e-50)
are skipped.

Usage: tools/reference/.venv/bin/python -I tools/reference/near_radial_fraction.py
"""
import math
import os
import random
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import generate_reference as g
from mpmath import mp, mpf
from near_radial_boundary import time_peri_to

mp.dps = 80
OUT = os.path.join(HERE, "..", "..", "core", "src", "test", "resources", "reference",
                   "near_radial_fraction.csv")
ROWS = 1000
SEED = 13
MAX_DT = 30 * 86400.0
# Integer vectors of integer length, so that |r||v|^2 = 2 mu can hold exactly in doubles.
WHOLE = [((1, 2, 2), 3), ((2, 3, 6), 7), ((1, 4, 8), 9), ((4, 4, 7), 9), ((2, 6, 9), 11),
         ((6, 6, 7), 11), ((3, 4, 12), 13), ((2, 5, 14), 15), ((2, 10, 11), 15)]


def parabola(rng):
    """(mu, r, v) with alpha = 0 exactly."""
    def pick():
        v, n = rng.choice(WHOLE)
        v = list(v)
        rng.shuffle(v)
        return [x * rng.choice([-1, 1]) for x in v], n
    (r, rn), (v, vn) = pick(), pick()
    i, j = 2.0 ** rng.randint(3, 36), 2.0 ** rng.randint(-3, 12)
    return rn * i * (vn * j) ** 2 / 2, tuple(x * i for x in r), tuple(x * j for x in v)


def conic(rng, kind):
    """(mu, r, v) of an ellipse or hyperbola."""
    mu = 10 ** rng.uniform(-2, 20.3)
    a = 10 ** rng.uniform(1.5, 12.5)
    if kind == "ell":
        e = min(0.999, 10 ** rng.uniform(-9, 0))
        small = 10 ** rng.uniform(-9, 0) * rng.choice([-1, 1]) * (rng.random() > 0.2)
        nu = rng.choice([mp.pi + small, mp.pi + small, small, rng.uniform(-3.14, 3.14)])
        p = a * (1 - mpf(e) ** 2)
    else:
        e = 1 + 10 ** rng.uniform(-6, 0.9)
        nu = rng.uniform(-0.95, 0.95) * mp.acos(-1 / mpf(e))
        p = a * (1 + mpf(e))
    pos, vel = g.anomaly_state(mu, p, e, nu)
    turn = g.rotation(*(mpf(rng.uniform(0, 6)) for _ in range(3)))
    return (mu, tuple(float(x) for x in g.apply(turn, [mpf(x) for x in pos])),
            tuple(float(x) for x in g.apply(turn, [mpf(x) for x in vel])))


def row(rng):
    """One row without its id, or None if the draw is unusable."""
    f = min(1.0 - 2.0 ** rng.uniform(-53, -1), math.nextafter(1.0, 0.0))
    kind = rng.choice(["ell", "ell", "ell", "ell", "hyp", "par"])
    mu, r, v = parabola(rng) if kind == "par" else conic(rng, kind)
    try:
        o = g.Orbit(mu, r, v)
    except ValueError:
        return None
    if (o.conic == "PARABOLIC") != (kind == "par"):
        return None
    if not (1e-2 <= mu <= 2e20 and 10.01 < o.rm0 < 1.49e13 and o.e < 9.99):
        return None
    c = mpf(f) * o.rm0
    edge = rng.random() < 0.75 and o.periapsis_distance() < c
    if edge:
        t = o.time_to_periapsis() + rng.choice([-1, 1]) * time_peri_to(o, c)
        if o.conic == "ELLIPTIC":
            t += o.period * rng.choice([-1, 0, 0, 1])
        dt = float(t)
        for _ in range(rng.randrange(4)):
            dt = math.nextafter(dt, rng.choice([-math.inf, math.inf]))
    else:
        scale = float(2 * mp.pi * mp.sqrt(o.rm0 ** 3 / o.mu))
        dt = rng.choice([-1, 1]) * scale * 10 ** rng.uniform(-6, 0.5)
    if dt == 0 or not abs(dt) <= MAX_DT:
        return None
    nearest = o.min_distance_in_span(dt)
    if abs(nearest - c) < c * mpf(10) ** -50:
        return None
    return (",".join(repr(x) for x in (mu, *r, *v, dt, f))
            + f",{int(nearest < c)},{'edge' if edge else 'any'}-{kind}")


def main():
    rng = random.Random(SEED)
    wrote = 0
    with open(OUT, "w", encoding="utf-8", newline="\n") as out:
        out.write("id,mu,rx,ry,rz,vx,vy,vz,dt,f,inside,kind\n")
        while wrote < ROWS:
            line = row(rng)
            if line is not None:
                out.write(f"fraction_{wrote:04d},{line}\n")
                wrote += 1


if __name__ == "__main__":
    main()
