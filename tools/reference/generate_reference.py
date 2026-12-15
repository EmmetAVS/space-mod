#!/usr/bin/env python3
"""Independent high-precision reference data for the two-body propagator (ExecPlan 001, D10).

This script deliberately uses a different formulation from the engine. The engine solves the
universal-variable Kepler equation in double precision. This script works at 80 significant
digits with classical anomalies: Kepler's equation in eccentric anomaly for ellipses, in
hyperbolic anomaly for hyperbolas, and Barker's equation for exact parabolas. It then rebuilds
the state from perifocal coordinates.

Every input is first rounded to an IEEE double and then read exactly (mpf(float)), so each
expected value describes precisely the double inputs the engine sees. Expected values are
rounded once to the nearest double and written with 17 significant digits.

Run from the repository root:

    tools/reference/.venv/bin/python -I tools/reference/generate_reference.py

It writes core/src/test/resources/reference/*.csv and exits non-zero if a self-check fails.
Rows are written in a fixed order, so repeated runs produce byte-identical files.
"""

import math
import os
import random
import sys
from fractions import Fraction

from mpmath import mp, mpf

mp.dps = 80

OUT_DIR = os.path.join("core", "src", "test", "resources", "reference")

MU_EARTH = 3.986004418e14
DAY = 86400.0
YEAR = 365.25 * DAY
MIN_DISTANCE_FRACTION = 1e-6
ENVELOPE_SEED = 20261213
ENVELOPE_COUNT = 2000

HEADER = ("id,mu,rx,ry,rz,vx,vy,vz,dt,ex_rx,ex_ry,ex_rz,ex_vx,ex_vy,ex_vz,"
          "conic,period_or_nan,kappa_pos,kappa_vel,note")


# ---------------------------------------------------------------------------
# Small vector helpers on mpf triples.

def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1],
            a[2] * b[0] - a[0] * b[2],
            a[0] * b[1] - a[1] * b[0])


def norm(a):
    return mp.sqrt(dot(a, a))


def scale(s, a):
    return (s * a[0], s * a[1], s * a[2])


def add(a, b):
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


# ---------------------------------------------------------------------------
# Classical-element propagation.

def is_exact_parabola(mu, r, v):
    """True when 2/|r| - |v|^2/mu is exactly zero for the exact binary inputs."""
    fr = [Fraction(x) for x in r]
    fv = [Fraction(x) for x in v]
    fmu = Fraction(mu)
    r2 = sum(x * x for x in fr)
    v2 = sum(x * x for x in fv)
    # alpha == 0  <=>  4 * mu^2 == v2^2 * r2   (both sides non-negative)
    return 4 * fmu * fmu == v2 * v2 * r2


def solve_monotone(fun, dfun, target, lo, hi):
    """Safeguarded Newton for an increasing function: find x in [lo, hi] with fun(x) = target."""
    assert fun(lo) <= target <= fun(hi), "bracket does not contain the root"
    x = (lo + hi) / 2
    tol = mpf(10) ** (-(mp.dps - 6))
    for _ in range(2000):
        fx = fun(x) - target
        if fx > 0:
            hi = x
        else:
            lo = x
        d = dfun(x)
        nx = x - fx / d if d != 0 else (lo + hi) / 2
        if not (lo < nx < hi):
            nx = (lo + hi) / 2
        if abs(nx - x) <= tol * max(1, abs(nx)) or hi - lo <= tol * max(1, abs(hi)):
            return nx
        x = nx
    raise RuntimeError("Kepler solve did not converge")


class Orbit:
    """Classical description of the conic through an exact double state."""

    def __init__(self, mu, r, v):
        self.mu = mpf(mu)
        self.r0 = tuple(mpf(x) for x in r)
        self.v0 = tuple(mpf(x) for x in v)
        mu = self.mu
        r0, v0 = self.r0, self.v0
        rm = norm(r0)
        v2 = dot(v0, v0)
        rv = dot(r0, v0)
        self.rm0 = rm
        self.h = cross(r0, v0)
        self.hm = norm(self.h)
        if self.hm == 0:
            raise ValueError("radial state")
        self.exact_parabola = is_exact_parabola(mu_f(mu), [float(x) for x in r0],
                                                [float(x) for x in v0])
        self.alpha = 0 if self.exact_parabola else 2 / rm - v2 / mu
        if not self.exact_parabola and abs(self.alpha) * rm < mpf(10) ** -60:
            # Parabolic to within 1e-60 relative (e.g. an exact parabola perturbed by one ulp);
            # Barker's equation is then exact to far below double precision.
            self.exact_parabola = True
            self.alpha = 0
        evec = scale(1 / mu, add(scale(v2 - mu / rm, r0), scale(-rv, v0)))
        self.e = norm(evec)
        self.p = self.hm ** 2 / mu
        if self.e < mpf(10) ** -60:
            raise ValueError("eccentricity too small for a periapsis direction")
        self.P = scale(1 / self.e, evec)
        self.W = scale(1 / self.hm, self.h)
        self.Q = cross(self.W, self.P)
        self.sigma0 = rv / mp.sqrt(mu)
        if self.exact_parabola:
            self.conic = "PARABOLIC"
            self.D0 = rv / mp.sqrt(mu * self.p)
        elif self.alpha > 0:
            self.conic = "ELLIPTIC"
            a = 1 / self.alpha
            self.a = a
            self.n = mp.sqrt(mu / a ** 3)
            self.period = 2 * mp.pi / self.n
            ecosE = 1 - rm / a
            esinE = rv / mp.sqrt(mu * a)
            self.E0 = mp.atan2(esinE, ecosE)
            self.M0 = self.E0 - self.e * mp.sin(self.E0)
        else:
            self.conic = "HYPERBOLIC"
            a = -1 / self.alpha  # positive
            self.a = a
            self.n = mp.sqrt(mu / a ** 3)
            esinhH = rv / mp.sqrt(mu * a)
            self.H0 = mp.asinh(esinhH / self.e)
            self.M0 = self.e * mp.sinh(self.H0) - self.H0

    def periapsis_distance(self):
        return self.p / (1 + self.e)

    def time_to_periapsis(self):
        """Time from the initial state to the nearest periapsis passage (signed)."""
        if self.conic == "PARABOLIC":
            D = self.D0
            return -mp.sqrt(self.p ** 3 / self.mu) / 2 * (D + D ** 3 / 3)
        return -self.M0 / self.n

    def state_at(self, dt):
        dt = mpf(dt)
        mu, e = self.mu, self.e
        if self.conic == "ELLIPTIC":
            a = self.a
            M = self.M0 + self.n * dt
            twopi = 2 * mp.pi
            k = mp.floor((M + mp.pi) / twopi)
            Mr = M - k * twopi
            E = solve_monotone(lambda x: x - e * mp.sin(x), lambda x: 1 - e * mp.cos(x),
                               Mr, Mr - 1 - mpf(1) / 10, Mr + 1 + mpf(1) / 10)
            cE, sE = mp.cos(E), mp.sin(E)
            b = mp.sqrt((1 - e) * (1 + e))
            x = a * (cE - e)
            y = a * b * sE
            r = a * (1 - e * cE)
            s = mp.sqrt(mu * a) / r
            vx = -s * sE
            vy = s * b * cE
        elif self.conic == "HYPERBOLIC":
            a = self.a
            M = self.M0 + self.n * dt
            # e*sinh(H) - H = M; |H| <= asinh(|M|/(e-1)) bounds the root generously.
            bound = mp.asinh(abs(M) / (e - 1)) + 1
            H = solve_monotone(lambda x: e * mp.sinh(x) - x, lambda x: e * mp.cosh(x) - 1,
                               M, -bound, bound)
            cH, sH = mp.cosh(H), mp.sinh(H)
            b = mp.sqrt((e - 1) * (e + 1))
            x = a * (e - cH)
            y = a * b * sH
            r = a * (e * cH - 1)
            s = mp.sqrt(mu * a) / r
            vx = -s * sH
            vy = s * b * cH
        else:
            p = self.p
            B = self.D0 + self.D0 ** 3 / 3 + 2 * mp.sqrt(mu / p ** 3) * dt
            bound = abs(B) + 2
            D = solve_monotone(lambda x: x + x ** 3 / 3, lambda x: 1 + x * x, B, -bound, bound)
            x = p / 2 * (1 - D * D)
            y = p * D
            s = mp.sqrt(mu / p)
            vx = -s * 2 * D / (1 + D * D)
            vy = s * 2 / (1 + D * D)
        pos = add(scale(x, self.P), scale(y, self.Q))
        vel = add(scale(vx, self.P), scale(vy, self.Q))
        return pos, vel

    def min_distance_in_span(self, dt):
        """Smallest distance reached over the closed span [0, dt] (or [dt, 0])."""
        dt = mpf(dt)
        lo, hi = (0, dt) if dt >= 0 else (dt, 0)
        candidates = [self.rm0, norm(self.state_at(dt)[0])]
        tp = self.time_to_periapsis()
        passages = []
        if self.conic == "ELLIPTIC":
            T = self.period
            k0 = mp.ceil((lo - tp) / T)
            t = tp + k0 * T
            if t <= hi:
                passages.append(t)
        elif lo <= tp <= hi:
            passages.append(tp)
        if passages:
            candidates.append(self.periapsis_distance())
        return min(candidates)


def mu_f(x):
    return float(x)


def f17(x):
    x = float(x)
    if math.isnan(x):
        return "NaN"
    return format(x, ".17g")


# ---------------------------------------------------------------------------
# Case construction helpers (all inputs are Python floats, i.e. exact doubles).

def periapsis_state(mu, rp, e):
    """State at periapsis on +x, moving in +y, for periapsis distance rp and eccentricity e."""
    v = math.sqrt(mu * (1 + e) / rp)
    return (rp, 0.0, 0.0), (0.0, v, 0.0)


def anomaly_state(mu, p, e, nu):
    """Planar state at true anomaly nu (radians) for semi-latus rectum p, computed at 80 digits."""
    p, e, nu = mpf(p), mpf(e), mpf(nu)
    r = p / (1 + e * mp.cos(nu))
    s = mp.sqrt(mpf(mu) / p)
    pos = (r * mp.cos(nu), r * mp.sin(nu), mpf(0))
    vel = (-s * mp.sin(nu), s * (e + mp.cos(nu)), mpf(0))
    return tuple(float(x) for x in pos), tuple(float(x) for x in vel)


def rotation(Om, inc, om):
    """3-1-3 Euler rotation matrix R = Rz(Om) Rx(inc) Rz(om), at 80 digits."""
    cO, sO = mp.cos(Om), mp.sin(Om)
    ci, si = mp.cos(inc), mp.sin(inc)
    co, so = mp.cos(om), mp.sin(om)
    return ((cO * co - sO * so * ci, -cO * so - sO * co * ci, sO * si),
            (sO * co + cO * so * ci, -sO * so + cO * co * ci, -cO * si),
            (so * si, co * si, ci))


def apply(R, a):
    return tuple(R[i][0] * a[0] + R[i][1] * a[1] + R[i][2] * a[2] for i in range(3))


class Row:
    def __init__(self, ident, mu, r, v, dt, note=""):
        self.ident, self.mu, self.r, self.v, self.dt, self.note = ident, mu, r, v, dt, note
        self.orbit = Orbit(mu, r, v)
        self.exp_r, self.exp_v = self.orbit.state_at(dt)
        self.kappa_pos, self.kappa_vel = self.conditioning()

    def conditioning(self):
        """kappa (D16): the largest change in the exact answer when any single one of the eight
        inputs (mu, three position and three velocity components, duration) moves up by one
        ulp. It measures how ill-conditioned the problem itself is in double precision."""
        worst_r = worst_v = mpf(0)
        for i in range(8):
            mu, r, v, dt = self.mu, list(self.r), list(self.v), self.dt
            if i == 0:
                mu = math.nextafter(mu, math.inf)
            elif i <= 3:
                r[i - 1] = math.nextafter(r[i - 1], math.inf)
            elif i <= 6:
                v[i - 4] = math.nextafter(v[i - 4], math.inf)
            else:
                dt = math.nextafter(dt, math.inf)
            pr, pv = Orbit(mu, r, v).state_at(dt)
            worst_r = max(worst_r, norm(tuple(pr[k] - self.exp_r[k] for k in range(3))))
            worst_v = max(worst_v, norm(tuple(pv[k] - self.exp_v[k] for k in range(3))))
        return worst_r, worst_v

    def period(self):
        return self.orbit.period if self.orbit.conic == "ELLIPTIC" else float("nan")

    def line(self, extra=None):
        cols = [self.ident, f17(self.mu)]
        cols += [f17(x) for x in self.r] + [f17(x) for x in self.v] + [f17(self.dt)]
        cols += [f17(x) for x in self.exp_r] + [f17(x) for x in self.exp_v]
        cols += [self.orbit.conic, f17(self.period()), f17(self.kappa_pos),
                 f17(self.kappa_vel), self.note]
        if extra is not None:
            cols += extra
        return ",".join(cols)


def write_csv(name, rows, header=HEADER, extras=None):
    os.makedirs(OUT_DIR, exist_ok=True)
    path = os.path.join(OUT_DIR, name)
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(header + "\n")
        for i, row in enumerate(rows):
            fh.write(row.line(None if extras is None else extras[i]) + "\n")
    return path


# ---------------------------------------------------------------------------
# The task document's cases.

CIRC_R, CIRC_V = (7000000.0, 0.0, 0.0), (0.0, 7546.053290107542, 0.0)
CIRC_P = 5828.516637686015
ELL_R, ELL_V = (7000000.0, 0.0, 0.0), (0.0, 9241.990066306838, 0.0)
ELL_P = 16485.534555065587
HYP_R, HYP_V = (7000000.0, 0.0, 0.0), (0.0, 11931.35787087359, 0.0)
PAR_R, PAR_V = (7000000.0, 0.0, 0.0), (0.0, 10671.730905260201, 0.0)

# Task tables: (case, t, expected position, expected velocity).
TASK_TABLE = [
    ("elliptic", 2809.5064817909283, (-7000000.0, 12124355.65298214, 0.0),
     (-5335.865452630101, 0.0, 0.0)),
    ("elliptic", 8242.767277532794, (-21000000.0, 0.0, 0.0), (0.0, -3080.6633554356126, 0.0)),
    ("hyperbolic", 2001.4044884238851, (-603128.887413412, 18394808.293585036, 0.0),
     (-4769.979847385357, 7002.4166458265445, 0.0)),
    ("parabolic", 1749.1695426339586, (0.0, 14000000.0, 0.0),
     (-5335.865452630101, 5335.865452630101, 0.0)),
]

BASE = {
    "circular": (CIRC_R, CIRC_V),
    "elliptic": (ELL_R, ELL_V),
    "hyperbolic": (HYP_R, HYP_V),
    "parabolic": (PAR_R, PAR_V),
}

SPEC_TIMES = [
    ("circular", "quarter", CIRC_P / 4),
    ("circular", "period", CIRC_P),
    ("circular", "100periods", 100 * CIRC_P),
    ("elliptic", "table1", 2809.5064817909283),
    ("elliptic", "half", 8242.767277532794),
    ("elliptic", "period", ELL_P),
    ("elliptic", "100periods", 100 * ELL_P),
    ("hyperbolic", "table1", 2001.4044884238851),
    ("parabolic", "table1", 1749.1695426339586),
]

ROT_ANGLES = (0.7, 1.1, -0.4)


def spec_rows():
    rows = []
    for case, label, t in SPEC_TIMES:
        r, v = BASE[case]
        for sign, tag in ((1.0, "pos"), (-1.0, "neg")):
            rows.append(Row(f"{case}_{label}_{tag}", MU_EARTH, r, v, sign * t, f"task:{case}"))
    return rows


def rotated_rows():
    R = rotation(mpf(ROT_ANGLES[0]), mpf(ROT_ANGLES[1]), mpf(ROT_ANGLES[2]))
    rows = []
    for case, label, t in SPEC_TIMES:
        r, v = BASE[case]
        rr = tuple(float(x) for x in apply(R, tuple(mpf(x) for x in r)))
        rv = tuple(float(x) for x in apply(R, tuple(mpf(x) for x in v)))
        for sign, tag in ((1.0, "pos"), (-1.0, "neg")):
            planar = f"{case}_{label}_{tag}"
            rows.append(Row(f"rot_{planar}", MU_EARTH, rr, rv, sign * t, f"planar:{planar}"))
    return rows


NEAR_ONE_E = [("e0.97", 0.97), ("e1m1e-3", 1 - 1e-3), ("e1m1e-6", 1 - 1e-6), ("e1", 1.0),
              ("e1p1e-6", 1 + 1e-6), ("e1p1e-3", 1 + 1e-3)]
NEAR_ONE_DT = [("600s", 600.0), ("1h", 3600.0), ("1d", DAY), ("30d", 30 * DAY)]


def near_one_rows():
    rows = []
    rp = 7.0e6
    for elabel, e in NEAR_ONE_E:
        p = rp * (1 + e)
        starts = [("peri",) + periapsis_state(MU_EARTH, rp, e),
                  ("nu-120",) + anomaly_state(MU_EARTH, p, e, -2 * mp.pi / 3)]
        for slabel, r, v in starts:
            dts = list(NEAR_ONE_DT)
            if elabel == "e0.97":
                period = float(Orbit(MU_EARTH, r, v).period)
                dts += [("P", period), ("2P", 2 * period)]
            for dlabel, dt in dts:
                for sign, tag in ((1.0, "pos"), (-1.0, "neg")):
                    rows.append(Row(f"{elabel}_{slabel}_{dlabel}_{tag}", MU_EARTH, r, v,
                                    sign * dt, f"e={e!r}"))
    # An exactly parabolic double state: alpha = 2/2^23 - 2^26/2^48 = 0 exactly.
    mu, r, v = 2.0 ** 48, (2.0 ** 23, 0.0, 0.0), (0.0, 2.0 ** 13, 0.0)
    for dlabel, dt in NEAR_ONE_DT:
        for sign, tag in ((1.0, "pos"), (-1.0, "neg")):
            rows.append(Row(f"exact_parabola_{dlabel}_{tag}", mu, r, v, sign * dt,
                            "alpha exactly 0"))
    return rows


def long_rows():
    rows = []
    for case in ("circular", "elliptic", "hyperbolic"):
        r, v = BASE[case]
        for dlabel, dt in (("30d", 30 * DAY), ("1y", YEAR)):
            for sign, tag in ((1.0, "pos"), (-1.0, "neg")):
                rows.append(Row(f"{case}_{dlabel}_{tag}", MU_EARTH, r, v, sign * dt,
                                f"task:{case}"))
    return rows


def log_uniform(rng, lo, hi):
    return math.exp(math.log(lo) + (math.log(hi) - math.log(lo)) * rng.random())


def envelope_rows():
    rng = random.Random(ENVELOPE_SEED)
    rows = []
    redraws = 0
    while len(rows) < ENVELOPE_COUNT:
        mu = log_uniform(rng, 1e-2, 2e20)
        r0 = log_uniform(rng, 10.0, 1.5e13)
        if rng.random() < 0.2:
            e = 1.0 + (2.0 * rng.random() - 1.0) * 1e-3
        else:
            e = 10.0 * rng.random()
        if e < 1.0:
            nu = (2.0 * rng.random() - 1.0) * math.pi
        else:
            nu_inf = math.acos(-1.0 / e)
            nu = (2.0 * rng.random() - 1.0) * 0.95 * nu_inf
        Om = 2.0 * math.pi * rng.random()
        inc = math.acos(1.0 - 2.0 * rng.random())
        om = 2.0 * math.pi * rng.random()
        dt = log_uniform(rng, 1.0, 30 * DAY) * (1.0 if rng.random() < 0.5 else -1.0)

        # Planar state at radius r0 and anomaly nu, then rotate; everything at 80 digits.
        mnu, me = mpf(nu), mpf(e)
        p = mpf(r0) * (1 + me * mp.cos(mnu))
        s = mp.sqrt(mpf(mu) / p)
        pos = (mpf(r0) * mp.cos(mnu), mpf(r0) * mp.sin(mnu), mpf(0))
        vel = (-s * mp.sin(mnu), s * (me + mp.cos(mnu)), mpf(0))
        R = rotation(mpf(Om), mpf(inc), mpf(om))
        r = tuple(float(x) for x in apply(R, pos))
        v = tuple(float(x) for x in apply(R, vel))
        try:
            orbit = Orbit(mu, r, v)
        except ValueError:
            redraws += 1
            continue
        if orbit.min_distance_in_span(dt) < MIN_DISTANCE_FRACTION * orbit.rm0:
            redraws += 1
            continue
        idx = len(rows)
        rows.append(Row(f"env{idx:04d}", mu, r, v, dt, f"e={e!r}"))
    return rows, redraws


FLYBY_SEED = 20261213
FLYBY_COUNT = 360


def near_radial_flyby_rows():
    """Near-radial spans that must succeed (audit finding C3; ExecPlan Milestone 9).

    Three equal groups: hyperbolas (e from 1 + 1e-6 to 10), near-parabolic orbits
    (|e - 1| from 1e-12 to 1e-3, both sides) and near-radial ellipses. Periapsis r_p/|r0| is
    log-uniform in (1.0001e-6, 1e-2]. Each starts inbound at |r0| with random orientation, and
    the span ends before periapsis (0.3-0.99 t_p), just after it (1.01-1.2 t_p) or well past it
    (1.2-3 t_p). A third of the rows are mirrored (velocity reversed, negative duration).
    mu, |r0| and |dt| stay inside the supported range.
    """
    rng = random.Random(FLYBY_SEED)
    rows = []
    attempts = 0
    groups = ("hyp", "near1", "ell")
    while len(rows) < FLYBY_COUNT:
        attempts += 1
        if attempts > 100 * FLYBY_COUNT:
            raise RuntimeError("near-radial flyby sampling is not producing rows")
        group = groups[len(rows) % 3]
        mu = log_uniform(rng, 1e-2, 2e20)
        r0 = log_uniform(rng, 10.0, 1.5e13)
        frac = log_uniform(rng, 1.0001e-6, 1e-2)
        if group == "hyp":
            e = 1.0 + log_uniform(rng, 1e-6, 9.0)
        elif group == "near1":
            e = 1.0 + (1.0 if rng.random() < 0.5 else -1.0) * log_uniform(rng, 1e-12, 1e-3)
        else:
            # |r0| must not exceed apoapsis r_p(1+e)/(1-e), so 1 - e < 2 r_p/|r0| (roughly).
            e = 1.0 - log_uniform(rng, 1e-3 * frac, 1.9 * frac / (1.0 + frac))
        me, rp = mpf(e), mpf(frac) * mpf(r0)
        p = rp * (1 + me)
        if me < 1 and mpf(r0) > p / (1 - me):
            continue  # beyond apoapsis
        # True anomaly at r0 on the inbound leg, then the perifocal state and a rotation.
        cnu = (p / mpf(r0) - 1) / me
        if abs(cnu) > 1:
            continue
        nu = -mp.acos(cnu)
        s = mp.sqrt(mpf(mu) / p)
        pos = (mpf(r0) * mp.cos(nu), mpf(r0) * mp.sin(nu), mpf(0))
        vel = (-s * mp.sin(nu), s * (me + mp.cos(nu)), mpf(0))
        R = rotation(mpf(2 * math.pi * rng.random()), mpf(math.acos(1 - 2 * rng.random())),
                     mpf(2 * math.pi * rng.random()))
        r = tuple(float(x) for x in apply(R, pos))
        v = tuple(float(x) for x in apply(R, vel))
        try:
            orbit = Orbit(mu, r, v)
        except ValueError:
            continue
        tp = orbit.time_to_periapsis()
        if not tp > 0:
            continue
        span = rng.choice(("before", "after", "past"))
        factor = {"before": rng.uniform(0.3, 0.99), "after": rng.uniform(1.01, 1.2),
                  "past": rng.uniform(1.2, 3.0)}[span]
        dt = float(tp * mpf(factor))
        mirrored = rng.random() < 1 / 3
        if mirrored:
            v = tuple(-x for x in v)
            dt = -dt
            orbit = Orbit(mu, r, v)
        if not (0 < abs(dt) <= 30 * DAY):
            continue
        if orbit.min_distance_in_span(dt) < MIN_DISTANCE_FRACTION * orbit.rm0:
            continue
        idx = len(rows)
        rows.append(Row(f"fly{idx:03d}_{group}_{span}{'_m' if mirrored else ''}", mu, r, v, dt,
                        f"e={e!r} rp/r0={frac!r}"))
    return rows


NEAR_PARABOLIC_SEED = 20261214
NEAR_PARABOLIC_COUNT = 120


def near_parabolic_long_rows():
    """Long near-parabolic spans (ExecPlan Milestone 10, D34): |e - 1| log-uniform from 1e-12
    to 1e-3 on both sides, periapsis 0.05-1 of |r0|, inbound or outbound, |r0| from 10 m to
    1e4 m and mu from 1e12 to 2e20, so the orbit grows by up to 1e9 over |dt| from 1 h to
    30 days. These spans exposed the cancellation in g-dot and the angular-momentum drift of
    the Cartesian final state."""
    rng = random.Random(NEAR_PARABOLIC_SEED)
    rows = []
    attempts = 0
    while len(rows) < NEAR_PARABOLIC_COUNT:
        attempts += 1
        if attempts > 100 * NEAR_PARABOLIC_COUNT:
            raise RuntimeError("near-parabolic sampling is not producing rows")
        mu = log_uniform(rng, 1e12, 2e20)
        r0 = log_uniform(rng, 10.0, 1e4)
        frac = 0.05 + 0.95 * rng.random()
        e = 1.0 + (1.0 if rng.random() < 0.5 else -1.0) * log_uniform(rng, 1e-12, 1e-3)
        me, rp = mpf(e), mpf(frac) * mpf(r0)
        p = rp * (1 + me)
        cnu = (p / mpf(r0) - 1) / me
        if abs(cnu) > 1:
            continue
        nu = (1 if rng.random() < 0.5 else -1) * mp.acos(cnu)
        s = mp.sqrt(mpf(mu) / p)
        pos = (mpf(r0) * mp.cos(nu), mpf(r0) * mp.sin(nu), mpf(0))
        vel = (-s * mp.sin(nu), s * (me + mp.cos(nu)), mpf(0))
        R = rotation(mpf(2 * math.pi * rng.random()), mpf(math.acos(1 - 2 * rng.random())),
                     mpf(2 * math.pi * rng.random()))
        r = tuple(float(x) for x in apply(R, pos))
        v = tuple(float(x) for x in apply(R, vel))
        dt = log_uniform(rng, 3600.0, 30 * DAY) * (1.0 if rng.random() < 0.5 else -1.0)
        try:
            orbit = Orbit(mu, r, v)
        except ValueError:
            continue
        if orbit.min_distance_in_span(dt) < MIN_DISTANCE_FRACTION * orbit.rm0:
            continue
        idx = len(rows)
        rows.append(Row(f"npl{idx:03d}", mu, r, v, dt, f"e={e!r} rp/r0={frac!r}"))
    return rows


CHAIN_STEP = 0.05
CHAIN_STEPS = [("1s", 20), ("1min", 1200), ("1h", 72000), ("1d", 1728000)]


def chained_rows():
    """Reference states for the chained 1/20 s step test (D13). The duration is k * 0.05 as a
    double product, exactly as the Java test forms it."""
    rows = []
    for case in ("circular", "elliptic", "hyperbolic"):
        r, v = BASE[case]
        for label, k in CHAIN_STEPS:
            rows.append(Row(f"{case}_{label}", MU_EARTH, r, v, float(k) * CHAIN_STEP,
                            f"steps={k}"))
    return rows


NEAR_RADIAL_FRACTIONS = [("f1.01e-6", 1.01e-6), ("f0.99e-6", 0.99e-6), ("f1e-3", 1e-3)]


def near_radial_rows():
    """Inbound states at |r0| = 7e6 m on an ellipse with a = |r0| and periapsis f*|r0|.

    With a = |r0| the start lies at eccentric anomaly -pi/2, so the time to periapsis is
    (pi/2 - e)/n. Spans end before periapsis (0.9 t_p), as close to it as a double allows
    (t_p), and after it (1.5 t_p).
    """
    rows, extras = [], []
    mu, r0 = MU_EARTH, 7.0e6
    for flabel, f in NEAR_RADIAL_FRACTIONS:
        e = 1 - mpf(f)
        a = mpf(r0)
        b = a * mp.sqrt((1 - e) * (1 + e))
        # Perifocal state at E = -pi/2, where r = a: position (a(cos E - e), b sin E) =
        # (-a e, -b); velocity sqrt(mu a)/r * (-sin E, (b/a) cos E) = (sqrt(mu/a), 0).
        px, py = -a * e, -b
        vx, vy = mp.sqrt(mu / a), mpf(0)
        # Rotate so that the start lies on the +x axis.
        ang = -mp.atan2(py, px)
        c, sn = mp.cos(ang), mp.sin(ang)
        r = (float(c * px - sn * py), float(sn * px + c * py), 0.0)
        v = (float(c * vx - sn * vy), float(sn * vx + c * vy), 0.0)
        orbit = Orbit(mu, r, v)
        tp = orbit.time_to_periapsis()
        assert tp > 0, "near-radial start must be inbound"
        for dlabel, dt in (("before", float(tp * mpf("0.9"))), ("at", float(tp)),
                           ("after", float(tp * mpf("1.5")))):
            row = Row(f"nr_{flabel}_{dlabel}", mu, r, v, dt,
                      f"rp/r0={float(orbit.periapsis_distance() / orbit.rm0)!r}")
            fail = orbit.min_distance_in_span(dt) < MIN_DISTANCE_FRACTION * orbit.rm0
            rows.append(row)
            extras.append(["true" if fail else "false"])
    return rows, extras


# ---------------------------------------------------------------------------
# Self-checks.

def check_task_tables():
    """Every row in the task's tables must match the generated values."""
    worst_r = worst_v = 0.0
    count = 0
    for case, t, er, ev in TASK_TABLE:
        r, v = BASE[case]
        for sign in (1.0, -1.0):
            o = Orbit(MU_EARTH, r, v)
            gr, gv = o.state_at(sign * t)
            # Mirror rule for negative durations: (x, -y, 0) and (-vx, vy, 0).
            mr = (er[0], sign * er[1], er[2])
            mv = (sign * ev[0], ev[1], ev[2])
            dr = float(norm(tuple(gr[i] - mr[i] for i in range(3))))
            dv = float(norm(tuple(gv[i] - mv[i] for i in range(3))))
            worst_r, worst_v = max(worst_r, dr), max(worst_v, dv)
            count += 1
            if dr > 1e-6 or dv > 1e-9:
                print(f"FAIL task table {case} t={sign * t}: dr={dr:.3e} m dv={dv:.3e} m/s")
                return False, count, worst_r, worst_v
    # Return-to-start rows: reported only. The task's stated periods are rounded doubles, and
    # the rounded initial states have their own periods, so 100P differs at the 1e-6 m level.
    for case, period in (("circular", CIRC_P), ("elliptic", ELL_P)):
        r, v = BASE[case]
        o = Orbit(MU_EARTH, r, v)
        for n in (1, 100):
            gr, gv = o.state_at(n * period)
            dr = float(norm(tuple(gr[i] - mpf(r[i]) for i in range(3))))
            print(f"  info: {case} at {n}P returns to start within {dr:.3e} m")
    return True, count, worst_r, worst_v


def ode_arc(row):
    """Duration of the odefun cross-check for a row: the full span, capped at 0.1 |r0|/|v0| so
    the Taylor-series integrator finishes in seconds (ExecPlan 001, D17)."""
    cap = 0.1 * float(norm(tuple(mpf(x) for x in row.r)) / norm(tuple(mpf(x) for x in row.v)))
    return math.copysign(min(abs(row.dt), cap), row.dt)


def ode_state(mu, r, v, dt):
    """Integrate r'' = -mu r/|r|^3 directly with mpmath's Taylor-series ODE solver."""
    sgn = 1 if dt >= 0 else -1
    y0 = [mpf(x) for x in r] + [sgn * mpf(x) for x in v]
    mu = mpf(mu)

    def F(_t, y):
        rr = mp.sqrt(y[0] ** 2 + y[1] ** 2 + y[2] ** 2)
        k = -mu / rr ** 3
        return [y[3], y[4], y[5], k * y[0], k * y[1], k * y[2]]

    sol = mp.odefun(F, 0, y0)
    y = sol(abs(mpf(dt)))
    return tuple(y[:3]), tuple(sgn * y[i] for i in range(3, 6))


def ode_check_one(args):
    """Relative disagreement between odefun at 40 digits and the 80-digit analytic solution."""
    ident, mu, r, v, dt = args
    exp_r, exp_v = Orbit(mu, r, v).state_at(dt)
    with mp.workdps(40):
        gr, gv = ode_state(mu, r, v, dt)
        dr = norm(tuple(gr[i] - exp_r[i] for i in range(3))) / norm(exp_r)
        dv = norm(tuple(gv[i] - exp_v[i] for i in range(3))) / norm(exp_v)
    return ident, float(dt), float(dr), float(dv)


def check_odefun(candidates):
    from concurrent.futures import ProcessPoolExecutor
    jobs = [(row.ident, row.mu, row.r, row.v, ode_arc(row)) for row in candidates]
    try:
        with ProcessPoolExecutor() as pool:
            results = list(pool.map(ode_check_one, jobs))
    except Exception:  # noqa: BLE001 - any pool failure falls back to sequential
        # Some sandboxes forbid the semaphores or processes a pool needs; run sequentially.
        results = [ode_check_one(job) for job in jobs]
    worst = 0.0
    ok = True
    for ident, dt, dr, dv in results:
        worst = max(worst, dr, dv)
        if dr > 1e-20 or dv > 1e-20:
            print(f"FAIL odefun {ident} over {dt} s: rel dr={dr:.3e} dv={dv:.3e}")
            ok = False
    return ok, worst


def pick_ode_rows(groups):
    """30 rows with spans under 1 day, chosen deterministically across all files."""
    chosen = []
    per_group = {"spec": 8, "rotated": 6, "near_one": 8, "envelope": 5, "near_radial": 3}
    for name, rows in groups:
        eligible = [r for r in rows if abs(r.dt) < DAY]
        want = per_group[name]
        step = max(1, len(eligible) // want)
        chosen += eligible[::step][:want]
    return chosen


def main():
    if not os.path.isdir("core"):
        print("run from the repository root", file=sys.stderr)
        return 2
    spec = spec_rows()
    rotated = rotated_rows()
    near_one = near_one_rows()
    long_ = long_rows()
    envelope, redraws = envelope_rows()
    near_radial, nr_extra = near_radial_rows()
    chained = chained_rows()
    flyby = near_radial_flyby_rows()
    near_parabolic = near_parabolic_long_rows()

    write_csv("spec_cases.csv", spec)
    write_csv("rotated_cases.csv", rotated)
    write_csv("near_one.csv", near_one)
    write_csv("long.csv", long_)
    write_csv("envelope.csv", envelope)
    write_csv("near_radial.csv", near_radial, HEADER + ",expect_failure", nr_extra)
    write_csv("chained.csv", chained)
    write_csv("near_radial_flyby.csv", flyby)
    write_csv("near_parabolic_long.csv", near_parabolic)
    print(f"wrote {len(spec)} spec, {len(rotated)} rotated, {len(near_one)} near-one, "
          f"{len(long_)} long, {len(envelope)} envelope ({redraws} redraws), "
          f"{len(near_radial)} near-radial, {len(chained)} chained, "
          f"{len(flyby)} near-radial flyby, {len(near_parabolic)} near-parabolic rows")

    ok_tab, n_tab, wr, wv = check_task_tables()
    if not ok_tab:
        return 1
    ode_rows = pick_ode_rows([("spec", spec), ("rotated", rotated), ("near_one", near_one),
                              ("envelope", envelope), ("near_radial", near_radial)])
    ok_ode, worst = check_odefun(ode_rows)
    if not ok_ode:
        return 1
    print(f"self-check: spec tables OK ({n_tab} rows, worst {wr:.2e} m, {wv:.2e} m/s), "
          f"odefun cross-check OK ({len(ode_rows)} rows, worst relative {worst:.2e})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
