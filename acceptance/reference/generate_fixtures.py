#!/usr/bin/env python3
"""Independent reference generator for the Task 001 (CORE-01) acceptance suite.

Written without reference to the engine, its ExecPlan, its development tests or its
reference generator. Uses only the Python standard library (``decimal``), so the
results do not depend on any third-party numerical package.

Method (deliberately different from the engine's universal-variable formulation):

* Classical anomalies. Ellipse: eccentric anomaly E and Kepler's equation
  M = E - e sin E. Hyperbola: hyperbolic anomaly H and M = e sinh H - H. The exactly
  parabolic case (specific energy exactly zero in exact arithmetic on the double
  inputs) is solved through the cubic (Barker-type) time equation in the parabolic
  anomaly. The state follows from the classical f and g expressions in the anomaly
  difference.
* All arithmetic in decimal at PREC significant digits; every case is recomputed at
  VERIFY_PREC digits and the two results must agree to far below the 25 digits written.
* Inputs are the exact binary64 values the Java tests pass to the engine
  (Decimal(float) is exact), so the expected value is the exact solution for those
  inputs, not for an idealised orbit.

Independent self-checks written to reference/selfcheck.txt:

1. Agreement with every number published in docs/tasks/001-orbital-simulator.md.
2. Agreement with a separate high-order Taylor-series integration of the equations of
   motion (r'' = -mu r/|r|^3), a method that shares no formula with the Kepler solution.
3. Conservation of energy, angular momentum and the Laplace-Runge-Lenz vector by every
   reference state, and the Lagrange identity f*gdot - fdot*g = 1.

Also computed per case:

* kappa_r, kappa_v: conditioning. The largest change in the exact final position
  (velocity) when any single one of the 8 inputs moves by one ulp. A binary64
  implementation cannot be expected to beat this.
* min_dist: the exact minimum distance from the centre over the closed span.

Usage: python3 generate_fixtures.py [output_dir]   (default: ../src/test/resources/task001)
"""

import decimal
import math
import os
import random
import sys
import time
from decimal import Decimal as D, localcontext

PREC = 80
VERIFY_PREC = 110
KAPPA_PREC = 60
MU_E = 3.986004418e14
DAY = 86400.0
DAYS30 = 30 * DAY
YEAR = 365.25 * DAY

# ---------------------------------------------------------------------------
# Decimal transcendental functions
# ---------------------------------------------------------------------------

_pi_cache = {}


def _eps(extra=5):
    return D(10) ** (-(decimal.getcontext().prec + extra))


def _atan_series(x):
    """atan(x) for |x| <= 0.2 by its Taylor series."""
    eps = _eps()
    x2 = x * x
    term = x
    s = x
    k = 1
    while abs(term) > eps:
        term = -term * x2
        s += term / (2 * k + 1)
        k += 1
    return s


def dpi():
    prec = decimal.getcontext().prec
    if prec not in _pi_cache:
        with localcontext() as c:
            c.prec = prec + 15
            p = 4 * (4 * _atan_series(D(1) / 5) - _atan_series(D(1) / 239))
        _pi_cache[prec] = p
    return +_pi_cache[prec]


def sincos(x):
    """(sin x, cos x), argument reduced with enough guard digits for |x| up to ~1e30."""
    prec = decimal.getcontext().prec
    mag = max(0, x.adjusted()) if x != 0 else 0
    with localcontext() as c:
        c.prec = prec + mag + 15
        twopi = 2 * dpi()
        k = (x / twopi).to_integral_value(rounding=decimal.ROUND_HALF_EVEN)
        y = x - k * twopi
        c.prec = prec + 15
        y = +y
        # halve the argument 4 times, then use the series, then double back
        y = y / 16
        eps = _eps()
        y2 = y * y
        term = y
        s = y
        n = 1
        while abs(term) > eps:
            term = -term * y2 / ((2 * n) * (2 * n + 1))
            s += term
            n += 1
        cc = (1 - s * s).sqrt()  # |y| <= pi/16 so cos > 0
        for _ in range(4):
            s, cc = 2 * s * cc, cc * cc - s * s
    return +s, +cc


def datan(t):
    if t == 0:
        return D(0)
    sign = 1 if t > 0 else -1
    t = abs(t)
    with localcontext() as c:
        c.prec += 15
        inv = t > 1
        if inv:
            t = 1 / t
        n = 0
        while t > D("0.1"):
            t = t / (1 + (1 + t * t).sqrt())
            n += 1
        r = _atan_series(t) * (2 ** n)
        if inv:
            r = dpi() / 2 - r
        r = sign * r
    return +r


def datan2(y, x):
    if x > 0:
        return datan(y / x)
    if x < 0:
        return datan(y / x) + (dpi() if y >= 0 else -dpi())
    if y > 0:
        return dpi() / 2
    if y < 0:
        return -dpi() / 2
    return D(0)


def dsinh_cosh(x):
    with localcontext() as c:
        c.prec += 15 + max(0, x.adjusted())
        if abs(x) < D("0.01"):
            # series avoids cancellation in sinh for tiny x
            eps = _eps()
            x2 = x * x
            term = x
            s = x
            n = 1
            while abs(term) > eps * abs(s):
                term = term * x2 / ((2 * n) * (2 * n + 1))
                s += term
                n += 1
            ch = (1 + s * s).sqrt()
        else:
            ex = x.exp()
            s = (ex - 1 / ex) / 2
            ch = (ex + 1 / ex) / 2
    return +s, +ch


def dasinh(x):
    if x == 0:
        return D(0)
    sign = 1 if x > 0 else -1
    x = abs(x)
    with localcontext() as c:
        c.prec += 15
        if x < D("1e-3"):
            # asinh x = x - x^3/6 + 3x^5/40 - ... ; use Newton on sinh instead
            y = x
            for _ in range(200):
                s, ch = dsinh_cosh(y)
                dy = (s - x) / ch
                y -= dy
                if abs(dy) <= _eps() * abs(y):
                    break
            r = y
        else:
            r = (x + (x * x + 1).sqrt()).ln()
    return +(sign * r)


def dcbrt(x):
    if x == 0:
        return D(0)
    sign = 1 if x > 0 else -1
    x = abs(x)
    with localcontext() as c:
        c.prec += 10
        y = D(float(x) ** (1.0 / 3.0)) if float(x) not in (0.0, math.inf) else (x.ln() / 3).exp()
        for _ in range(200):
            dy = (y * y * y - x) / (3 * y * y)
            y -= dy
            if abs(dy) <= _eps() * y:
                break
    return +(sign * y)


# ---------------------------------------------------------------------------
# Vector helpers
# ---------------------------------------------------------------------------

def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def cross(a, b):
    return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]


def norm(a):
    return dot(a, a).sqrt()


def lin(f, a, g, b):
    return [f * a[i] + g * b[i] for i in range(3)]


# ---------------------------------------------------------------------------
# Kepler solvers (safeguarded Newton on a strictly increasing function)
# ---------------------------------------------------------------------------

def solve_increasing(fdf, target, lo, hi, x0):
    """Root of F(x) = target with F strictly increasing on [lo, hi]."""
    tol = _eps(-8)
    x = x0 if lo < x0 < hi else (lo + hi) / 2
    for _ in range(5000):
        fx, dfx = fdf(x)
        r = fx - target
        if r == 0:
            return x
        if r > 0:
            hi = x
        else:
            lo = x
        xn = x - r / dfx if dfx > 0 else None
        if xn is None or not (lo < xn < hi):
            xn = (lo + hi) / 2
        if abs(xn - x) <= tol * (1 + abs(x)):
            return xn
        x = xn
    raise RuntimeError("Kepler solve did not converge")


def kepler_elliptic(e, M):
    """E with E - e sin E = M, M in [-pi, pi]."""
    pi = dpi()

    def fdf(E):
        s, c = sincos(E)
        return E - e * s, 1 - e * c

    if abs(M) < D("0.1") and e > D("0.9"):
        x0 = dcbrt(6 * M)
    else:
        x0 = M + e * sincos(M)[0]
    return solve_increasing(fdf, M, -pi, pi, x0)


def kepler_hyperbolic(e, M):
    """H with e sinh H - H = M."""

    def fdf(H):
        s, c = dsinh_cosh(H)
        return e * s - H, e * c - 1

    B = D(1)
    while fdf(B)[0] < abs(M):
        B *= 2
    if abs(M) > 1:
        x0 = dasinh(M / e)
    else:
        x0 = dcbrt(6 * M)
        if abs(x0) >= B:
            x0 = D(0)
    return solve_increasing(fdf, M, -B, B, x0)


# ---------------------------------------------------------------------------
# Two-body propagation from exact binary64 inputs
# ---------------------------------------------------------------------------

class Result:
    pass


FRACTION = 1e-6  # the contract's default minimumDistanceFraction: the double nearest 1e-6


def classify(res, frac=FRACTION):
    """Exact near-radial classification for the represented inputs (contract: near-radial rule).

    d_min < c = frac * |r0| fails; equality succeeds. Both sides are known to ~PREC digits;
    cases closer to the boundary than 1e-70 relative are reported UNDECIDED and excluded.
    """
    with localcontext() as c:
        c.prec = PREC
        lim = D(frac) * res.r0n
        diff = res.min_dist - lim
        if abs(diff) <= lim * D(10) ** -70:
            return "UNDECIDED"
        return "FAIL_MIN_DISTANCE" if diff < 0 else "OK"


def propagate(r0f, v0f, muf, dtf, prec=PREC, dt_exact=None):
    """Exact (to prec digits) solution of the restricted two-body problem.

    r0f, v0f: tuples of floats; muf, dtf: floats. dt_exact optionally overrides the
    duration with an exact Decimal (used for chained-step totals n * 0.05).
    """
    with localcontext() as c:
        c.prec = prec
        r0 = [D(x) for x in r0f]
        v0 = [D(x) for x in v0f]
        mu = D(muf)
        dt = D(dtf) if dt_exact is None else +dt_exact
        rr = norm(r0)
        vv2 = dot(v0, v0)
        rv = dot(r0, v0)
        hv = cross(r0, v0)
        h2 = dot(hv, hv)
        if h2 == 0:
            raise ValueError("radial")
        E = vv2 / 2 - mu / rr
        lo, hi = (dt, D(0)) if dt < 0 else (D(0), dt)
        res = Result()
        res.energy = E
        if E < 0:
            res.conic = "ELLIPTIC"
            a = -mu / (2 * E)
            n = (mu / (a * a * a)).sqrt()
            ec = 1 - rr / a
            es = rv / (mu * a).sqrt()
            e = (ec * ec + es * es).sqrt()
            E0 = datan2(es, ec) if (es != 0 or ec != 0) else D(0)
            M0 = E0 - es
            M = M0 + n * dt
            twopi = 2 * dpi()
            k = (M / twopi).to_integral_value(rounding=decimal.ROUND_HALF_EVEN)
            Mr = M - k * twopi
            Er = kepler_elliptic(e, Mr)
            dE = Er + k * twopi - E0
            s, cs = sincos(dE)
            sh, _ = sincos(dE / 2)
            one_m_cos = 2 * sh * sh
            f = 1 - a / rr * one_m_cos
            g = dt - (dE - s) / n
            rf = lin(f, r0, g, v0)
            rn = norm(rf)
            fd = -(mu * a).sqrt() * s / (rn * rr)
            gd = 1 - a / rn * one_m_cos
            vf = lin(fd, r0, gd, v0)
            period = twopi / n
            res.period = period
            res.periods = abs(dt) / period
            # periapsis passages t_k = (2 pi k - M0) / n
            kmin = ((M0 + n * lo) / twopi).to_integral_value(rounding=decimal.ROUND_CEILING)
            tk = (kmin * twopi - M0) / n
            passage = lo <= tk <= hi
        elif E > 0:
            res.conic = "HYPERBOLIC"
            a = -mu / (2 * E)  # negative
            n = (mu / (-(a * a * a))).sqrt()
            ech = 1 - rr / a
            esh = rv / (-mu * a).sqrt()
            e = (ech * ech - esh * esh).sqrt()
            H0 = dasinh(esh / e)
            M0 = esh - H0
            M = M0 + n * dt
            H = kepler_hyperbolic(e, M)
            dH = H - H0
            s, ch = dsinh_cosh(dH)
            sh2, _ = dsinh_cosh(dH / 2)
            one_m_cosh = -2 * sh2 * sh2
            f = 1 - a / rr * one_m_cosh
            g = dt - (s - dH) / n
            rf = lin(f, r0, g, v0)
            rn = norm(rf)
            fd = -(-mu * a).sqrt() * s / (rn * rr)
            gd = 1 - a / rn * one_m_cosh
            vf = lin(fd, r0, gd, v0)
            res.period = None
            res.periods = None
            tp = -M0 / n
            passage = lo <= tp <= hi
        else:
            res.conic = "PARABOLIC"
            e = D(1)
            sm = mu.sqrt()
            sig = rv / sm

            def fdf(x):
                return rr * x + sig * x * x / 2 + x * x * x / 6, rr + sig * x + x * x / 2

            target = sm * dt
            B = D(1)
            while fdf(B)[0] < abs(target) or fdf(-B)[0] > -abs(target):
                B *= 2
            chi = solve_increasing(fdf, target, -B, B, dcbrt(6 * target))
            f = 1 - chi * chi / (2 * rr)
            g = dt - chi * chi * chi / (6 * sm)
            rf = lin(f, r0, g, v0)
            rn = norm(rf)
            fd = -sm * chi / (rn * rr)
            gd = 1 - chi * chi / (2 * rn)
            vf = lin(fd, r0, gd, v0)
            res.period = None
            res.periods = None
            tp = fdf(-sig)[0] / sm
            passage = lo <= tp <= hi
        if res.conic == "PARABOLIC":
            res.tp = fdf(-sig)[0] / sm if sig < 0 else None
        else:
            res.tp = -M0 / n if M0 < 0 else None
        res.e = e
        res.f, res.g, res.fd, res.gd = f, g, fd, gd
        q = h2 / (mu * (1 + e))
        res.q = q
        res.min_dist = q if passage else min(rr, rn)
        res.r = [+x for x in rf]
        res.v = [+x for x in vf]
        res.r0n = rr
        res.h0 = hv
        res.mu = mu
        res.r0 = r0
        res.v0 = v0
        return res


def invariants_check(res):
    """Relative violations of energy, h, LRL vector and the Lagrange identity."""
    with localcontext() as c:
        c.prec = PREC
        mu = res.mu
        r0, v0, rf, vf = res.r0, res.v0, res.r, res.v
        e0 = dot(v0, v0) / 2 - mu / norm(r0)
        e1 = dot(vf, vf) / 2 - mu / norm(rf)
        escale = mu / min(norm(r0), norm(rf)) + dot(v0, v0) + dot(vf, vf)
        h0 = cross(r0, v0)
        h1 = cross(rf, vf)
        hscale = norm(r0) * norm(v0) + norm(rf) * norm(vf)
        dh = norm([h1[i] - h0[i] for i in range(3)])

        def lrl(r, v, h):
            vxh = cross(v, h)
            rn = norm(r)
            return [vxh[i] / mu - r[i] / rn for i in range(3)]

        A0 = lrl(r0, v0, h0)
        A1 = lrl(rf, vf, h1)
        dA = norm([A1[i] - A0[i] for i in range(3)])
        lag = abs(res.f * res.gd - res.fd * res.g - 1)
        return float(abs(e1 - e0) / escale), float(dh / hscale), float(dA / (1 + norm(A0))), float(lag)


# ---------------------------------------------------------------------------
# Independent cross-check: Taylor-series integration of r'' = -mu r / |r|^3
# ---------------------------------------------------------------------------

def taylor_integrate(r0f, v0f, muf, dtf, prec=50, order=36, frac=D("0.04")):
    with localcontext() as c:
        c.prec = prec
        mu = D(muf)
        x = [D(v) for v in r0f]
        v = [D(w) for w in v0f]
        total = D(dtf)
        sgn = 1 if total >= 0 else -1
        remaining = abs(total)
        steps = 0
        while remaining > 0:
            rn = norm(x)
            vn = norm(v)
            hstep = frac * min(rn / vn, (rn * rn * rn / mu).sqrt())
            if hstep > remaining:
                hstep = remaining
            # Taylor coefficients
            X = [[x[i]] for i in range(3)]
            V = [[v[i]] for i in range(3)]
            S = []
            W = []
            for k in range(order):
                S.append(sum(X[i][j] * X[i][k - j] for i in range(3) for j in range(k + 1)))
                if k == 0:
                    W.append(S[0] ** D("-1.5"))
                else:
                    acc = D(0)
                    for j in range(1, k + 1):
                        acc += (D(-3) / 2 * j - (k - j)) * S[j] * W[k - j]
                    W.append(acc / (k * S[0]))
                for i in range(3):
                    A = -mu * sum(X[i][j] * W[k - j] for j in range(k + 1))
                    X[i].append(V[i][k] / (k + 1))
                    V[i].append(A / (k + 1))
            hs = sgn * hstep
            nx = []
            nv = []
            for i in range(3):
                acc = D(0)
                for coef in reversed(X[i]):
                    acc = acc * hs + coef
                nx.append(acc)
                acc = D(0)
                for coef in reversed(V[i]):
                    acc = acc * hs + coef
                nv.append(acc)
            x, v = nx, nv
            remaining -= hstep
            steps += 1
        return x, v, steps


# ---------------------------------------------------------------------------
# Case construction
# ---------------------------------------------------------------------------

def to_f(x):
    return float(x)  # correctly rounded Decimal -> binary64


def rotation(Om, inc, om):
    """R = Rz(Om) Rx(inc) Rz(om) as a Decimal matrix."""
    with localcontext() as c:
        c.prec = PREC + 10
        sO, cO = sincos(D(Om))
        si, ci = sincos(D(inc))
        sw, cw = sincos(D(om))
        return [
            [cO * cw - sO * sw * ci, -cO * sw - sO * cw * ci, sO * si],
            [sO * cw + cO * sw * ci, -sO * sw + cO * cw * ci, -cO * si],
            [sw * si, cw * si, ci],
        ]


def rot_apply(R, vec):
    with localcontext() as c:
        c.prec = PREC + 10
        vv = [D(x) for x in vec]
        return tuple(to_f(sum(R[i][j] * vv[j] for j in range(3))) for i in range(3))


ROT = rotation("0.7", "0.9", "0.3")  # same angles as the Java spec-table rotation


def from_elements(mu, rmag, e, nu, Om, inc, om):
    """binary64 state for the given elements (all Decimal / float), true anomaly nu."""
    with localcontext() as c:
        c.prec = PREC + 10
        mu = D(mu)
        rmag = D(rmag)
        e = D(e)
        snu, cnu = sincos(D(nu))
        p = rmag * (1 + e * cnu)
        if p <= 0:
            raise ValueError("p <= 0")
        rp = [rmag * cnu, rmag * snu, D(0)]
        k = (mu / p).sqrt()
        vp = [-k * snu, k * (e + cnu), D(0)]
        R = rotation(Om, inc, om)
        r = tuple(to_f(sum(R[i][j] * rp[j] for j in range(3))) for i in range(3))
        v = tuple(to_f(sum(R[i][j] * vp[j] for j in range(3))) for i in range(3))
        return r, v


def periapsis_state(mu, q, e):
    """Planar state at periapsis on the +x axis, velocity along +y."""
    with localcontext() as c:
        c.prec = PREC
        vq = (D(mu) * (1 + D(e)) / D(q)).sqrt()
        return (float(q), 0.0, 0.0), (0.0, to_f(vq), 0.0)


class Case:
    def __init__(self, cid, group, r, v, mu, dt, expect="OK", dt_exact=None, note=""):
        self.cid, self.group, self.r, self.v, self.mu, self.dt = cid, group, tuple(r), tuple(v), mu, dt
        self.expect = expect
        self.dt_exact = dt_exact
        self.note = note


def build_cases():
    cases = []
    P_c = 5828.516637686015
    P_e = 16485.534555065587
    circ = ((7_000_000.0, 0.0, 0.0), (0.0, 7546.053290107542, 0.0))
    ell = ((7_000_000.0, 0.0, 0.0), (0.0, 9241.990066306838, 0.0))
    hyp = ((7_000_000.0, 0.0, 0.0), (0.0, 11931.35787087359, 0.0))
    par = ((7_000_000.0, 0.0, 0.0), (0.0, 10671.730905260201, 0.0))
    spec = [
        ("circ", circ, [P_c / 4, P_c, 100 * P_c]),
        ("ell", ell, [2809.5064817909283, 8242.767277532794, P_e, 100 * P_e]),
        ("hyp", hyp, [2001.4044884238851]),
        ("par", par, [1749.1695426339586]),
    ]
    for name, (r, v), times in spec:
        for t in times:
            for sgn in (1, -1):
                dt = sgn * t
                cases.append(Case(f"spec-{name}-{dt!r}", "spec", r, v, MU_E, dt))
                cases.append(Case(f"spec3d-{name}-{dt!r}", "spec3d", rot_apply(ROT, r), rot_apply(ROT, v), MU_E, dt))
        for sgn in (1, -1):
            dt = sgn * DAYS30
            cases.append(Case(f"long30-{name}-{dt!r}", "long30", r, v, MU_E, dt))
            cases.append(Case(f"long30-3d-{name}-{dt!r}", "long30", rot_apply(ROT, r), rot_apply(ROT, v), MU_E, dt))
            dty = sgn * YEAR
            cases.append(Case(f"year-{name}-{dty!r}", "year", r, v, MU_E, dty))

    # Eccentricity near 1 (periapsis 7000 km), planar and rotated, many durations,
    # starting at periapsis and starting 3000 s before periapsis.
    near = [("0.97", "e0.97"), ("0.999", "e1-1e-3"), ("1.001", "e1+1e-3"),
            ("0.999999", "e1-1e-6"), ("1.000001", "e1+1e-6")]
    durations = [600.0, 3000.0, 20000.0, DAY, DAYS30]
    for e, tag in near:
        r, v = periapsis_state(MU_E, 7_000_000.0, e)
        # state 3000 s before periapsis, rounded to binary64
        pre = propagate(r, v, MU_E, -3000.0)
        rp = tuple(to_f(x) for x in pre.r)
        vp = tuple(to_f(x) for x in pre.v)
        for dur in durations:
            for sgn in (1, -1):
                dt = sgn * dur
                cases.append(Case(f"near1-{tag}-peri-{dt!r}", "near1", r, v, MU_E, dt))
                cases.append(Case(f"near1-{tag}-peri3d-{dt!r}", "near1", rot_apply(ROT, r), rot_apply(ROT, v), MU_E, dt))
                cases.append(Case(f"near1-{tag}-pre-{dt!r}", "near1", rp, vp, MU_E, dt))
        cases.append(Case(f"near1-{tag}-pre-through-6000.0", "near1", rp, vp, MU_E, 6000.0))
        cases.append(Case(f"near1-{tag}-pre3d-through-6000.0", "near1", rot_apply(ROT, rp), rot_apply(ROT, vp), MU_E, 6000.0))

    # Exactly parabolic in exact arithmetic on the binary64 inputs (energy exactly 0).
    exact = [
        ("planar", (8_000_000.0, 0.0, 0.0), (0.0, 10_000.0, 0.0), 4e14),
        ("3d", (2_000_000.0, 3_000_000.0, 6_000_000.0), (1000.0, 4000.0, 8000.0), 2.835e14),
    ]
    for tag, r, v, mu in exact:
        with localcontext() as c:
            c.prec = 50
            assert dot([D(x) for x in v], [D(x) for x in v]) / 2 == D(mu) / norm([D(x) for x in r])
        for dur in [1.0, 600.0, 5000.0, DAY, DAYS30]:
            for sgn in (1, -1):
                cases.append(Case(f"parabola-{tag}-{sgn * dur!r}", "parabola", r, v, mu, sgn * dur))

    cases.extend(near_radial_cases())
    cases.extend(boundary_cases())
    cases.extend(nearradial_fuzz_cases(240, seed=6001))
    cases.extend(chained_cases())
    cases.extend(envelope_cases(320, seed=20261213))
    return cases


def solve_vt_for_q(r0, vr, mu, qfrac):
    """Tangential speed at r0 (with radial speed vr) that gives periapsis q = qfrac*r0."""
    with localcontext() as c:
        c.prec = PREC
        r0 = D(r0)
        vr = D(vr)
        mu = D(mu)
        target = D(qfrac) * r0
        lo, hi = D(0), D(1)

        def qof(vt):
            h2 = (r0 * vt) ** 2
            E = (vr * vr + vt * vt) / 2 - mu / r0
            e = (1 + 2 * E * h2 / (mu * mu)).sqrt()
            return h2 / (mu * (1 + e))

        while qof(hi) < target:
            hi *= 2
        for _ in range(400):
            mid = (lo + hi) / 2
            if qof(mid) < target:
                lo = mid
            else:
                hi = mid
        return to_f((lo + hi) / 2)


def time_to_radius(r, v, mu, target_r, t_lo, t_hi):
    """Time in [t_lo, t_hi] at which |r(t)| = target_r, assuming monotone |r| there."""
    with localcontext() as c:
        c.prec = 50
        lo, hi = D(t_lo), D(t_hi)
        f_lo = norm(propagate(r, v, mu, 0.0, prec=50, dt_exact=lo).r) - D(target_r)
        for _ in range(200):
            mid = (lo + hi) / 2
            fm = norm(propagate(r, v, mu, 0.0, prec=50, dt_exact=mid).r) - D(target_r)
            if (fm > 0) == (f_lo > 0):
                lo, f_lo = mid, fm
            else:
                hi = mid
        return float((lo + hi) / 2)


def periapsis_time(r, v, mu):
    """Time of the next periapsis passage (Decimal) for an inbound state."""
    with localcontext() as c:
        c.prec = PREC
        lo, hi = D(0), D(1)
        # radial velocity changes sign at periapsis
        def rdot(t):
            res = propagate(r, v, mu, 0.0, dt_exact=t)
            return dot(res.r, res.v)
        while rdot(hi) < 0:
            hi *= 2
        for _ in range(300):
            mid = (lo + hi) / 2
            if rdot(mid) < 0:
                lo = mid
            else:
                hi = mid
        return (lo + hi) / 2


def near_radial_cases():
    out = []
    r0 = 7_000_000.0
    mu = MU_E
    fr = 1e-6
    for qfac, vr, tag in [(0.5, -5000.0, "ell-q0.5"), (0.9, -5000.0, "ell-q0.9"),
                          (1.1, -5000.0, "ell-q1.1"), (2.0, -5000.0, "ell-q2"),
                          (0.5, -15000.0, "hyp-q0.5"), (2.0, -15000.0, "hyp-q2")]:
        vt = solve_vt_for_q(r0, vr, mu, qfac * fr)
        r, v = (r0, 0.0, 0.0), (vr, vt, 0.0)
        tp = float(periapsis_time(r, v, mu))
        res0 = propagate(r, v, mu, 1.0)
        q = float(res0.q)
        below = q < fr * r0
        g = f"radial-{tag}"

        def add(cid, rr, vv, dt):
            ex = classify(propagate(rr, vv, mu, dt))
            if ex != "UNDECIDED":
                out.append(Case(cid, "radial", rr, vv, mu, dt, ex))

        add(f"{g}-half", r, v, 0.5 * tp)
        add(f"{g}-back", r, v, -1000.0)
        # end just outside 2*min distance before periapsis (allowed whatever q is)
        if q < 2 * fr * r0 * 0.999:
            t2 = time_to_radius(r, v, mu, 2 * fr * r0, 0.5 * tp, tp)
            add(f"{g}-to2e-6", r, v, t2)
        add(f"{g}-to-peri", r, v, tp)
        add(f"{g}-through", r, v, 2 * tp)
        add(f"{g}-through-3d", rot_apply(ROT, r), rot_apply(ROT, v), 2 * tp)
        if below:
            # end point inside the limit while periapsis lies beyond the span
            t09 = time_to_radius(r, v, mu, 0.5 * (q + fr * r0), 0.5 * tp, tp)
            add(f"{g}-endpoint-inside", r, v, t09)
        if res0.conic == "ELLIPTIC":
            P = float(res0.period)
            # previous periapsis at tp - P: backward span reaching it fails, stopping short succeeds
            add(f"{g}-back-short", r, v, 0.98 * (tp - P))
            add(f"{g}-back-through", r, v, 1.02 * (tp - P))
    return out


def inbound_state(mu, r0, q, e, Om, inc, om):
    """binary64 state at distance r0, inbound towards a periapsis q, eccentricity e."""
    with localcontext() as c:
        c.prec = PREC + 10
        q, e, r0 = D(q), D(e), D(r0)
        p = q * (1 + e)
        cnu = (p / r0 - 1) / e
        if not (-1 < cnu < 1):
            raise ValueError("r0 not reachable on this conic")
        snu = -(1 - cnu * cnu).sqrt()  # inbound: true anomaly in (-pi, 0)
        nu = datan2(snu, cnu)
    return from_elements(mu, r0, e, nu, Om, inc, om)


def conic_e(kind, qfrac, rng):
    """Eccentricity for a near-radial conic of the given kind with periapsis qfrac * r0."""
    with localcontext() as c:
        c.prec = PREC
        if kind == "ell":   # apoapsis Q between 1.05 and 50 r0
            Q = D(10 ** rng.uniform(math.log10(1.05), math.log10(50)))
            qq = D(qfrac)
            return (Q - qq) / (Q + qq)
        if kind == "par":   # |e - 1| far below q/r0: parabolic to within the state's own rounding
            return D(1) + D(rng.choice((-1, 1))) * D(qfrac) * D(10 ** rng.uniform(-6, -2))
        if kind == "hyp1":
            return D(1) + D(10 ** rng.uniform(-4, -1))
        return D(rng.uniform(1.1, 10.0))


def nearradial_fuzz_cases(count, seed, prefix="nrf", group="nrfuzz"):
    """Seeded near-radial spans inside the supported range, every conic type, classified exactly.

    Periapsis 1e-17 .. 1e-4 |r0| (30 % placed within 1e-12 .. 1e-2 relative of the limit),
    starting inbound far from the centre; spans stop before periapsis, end at it, pass
    through it, or run backwards.
    """
    rng = random.Random(seed)
    out = []
    kinds = ["ell", "par", "hyp1", "hyp"]
    modes = ["before", "at", "through", "through", "back"]
    while len(out) < count:
        kind = kinds[len(out) % 4]
        mode = rng.choice(modes)
        if rng.random() < 0.3:
            qfrac = FRACTION * (1 + rng.choice((-1, 1)) * 10 ** rng.uniform(-12, -2))
        else:
            qfrac = 10 ** rng.uniform(-17, -4)
        r0 = 10 ** rng.uniform(math.log10(20.0), math.log10(1e13))
        T = 10 ** rng.uniform(math.log10(30.0), math.log10(10 * DAY))
        mu = r0 ** 3 / (2 * T * T)
        if not (1e-2 <= mu <= 2e20):
            continue
        e = conic_e(kind, qfrac, rng)
        if e > 10:
            continue
        Om, inc, om = rng.uniform(0, 2 * math.pi), rng.uniform(0, math.pi), rng.uniform(0, 2 * math.pi)
        try:
            r, v = inbound_state(mu, r0, D(qfrac) * D(r0), e, repr(Om), repr(inc), repr(om))
            base = propagate(r, v, mu, 1.0, prec=50)
        except (ValueError, decimal.InvalidOperation):
            continue
        if base.tp is None or not (10.0 <= math.sqrt(sum(x * x for x in r)) <= 1.5e13):
            continue
        tp = float(base.tp)
        dt = {"before": tp * rng.uniform(0.2, 0.98), "at": tp, "through": tp * rng.uniform(1.02, 2.5),
              "back": -tp * rng.uniform(0.05, 1.0)}[mode]
        if not (0 < abs(dt) <= DAYS30):
            continue
        res = propagate(r, v, mu, dt)
        if float(res.e) > 10:
            continue
        ex = classify(res)
        if ex == "UNDECIDED":
            continue
        out.append(Case(f"{prefix}-{len(out):03d}-{kind}-{mode}", group, r, v, mu, dt, ex))
    return out


def boundary_cases():
    """Deterministic near-radial spans right at, far inside and just outside the limit."""
    out = []
    rng = random.Random(7)
    for scale, mu, r0 in [("leo", MU_E, 4.2e7), ("sun", 1.32712440018e20, 1.5e11)]:
        for kind in ["ell", "par", "hyp1", "hyp"]:
            for qtag, qfrac in [("1e-17", 1e-17), ("1e-12", 1e-12), ("lim-1e-9", FRACTION * (1 - 1e-9)),
                                ("lim-1e-12", FRACTION * (1 - 1e-12)), ("lim+1e-12", FRACTION * (1 + 1e-12)),
                                ("lim+1e-9", FRACTION * (1 + 1e-9)), ("lim+1e-6", FRACTION * (1 + 1e-6))]:
                e = conic_e(kind, qfrac, rng) if kind != "hyp" else D(10) if scale == "leo" else D("1.5")
                try:
                    r, v = inbound_state(mu, r0, D(qfrac) * D(r0), e, "0.4", "1.1", "2.3")
                except ValueError:
                    continue
                base = propagate(r, v, mu, 1.0)
                if float(base.e) > 10:
                    continue  # rounding the state moved e out of the supported range
                tp = float(base.tp)
                for mode, dt in [("through", 2 * tp), ("before", 0.999999 * tp)]:
                    if abs(dt) > DAYS30:
                        continue
                    ex = classify(propagate(r, v, mu, dt))
                    if ex != "UNDECIDED":
                        out.append(Case(f"bnd-{scale}-{kind}-q{qtag}-{mode}", "boundary", r, v, mu, dt, ex))
    return out


def chained_cases():
    out = []
    step = 0.05
    circ = ((7_000_000.0, 0.0, 0.0), (0.0, 7546.053290107542, 0.0))
    ell = ((7_000_000.0, 0.0, 0.0), (0.0, 9241.990066306838, 0.0))
    hyp = ((7_000_000.0, 0.0, 0.0), (0.0, 11931.35787087359, 0.0))
    for name, (r, v) in [("circ", circ), ("ell", ell), ("hyp", hyp)]:
        for n in [1, 20, 1200, 72000, 1728000, 51840000]:
            exact = D(n) * D(step)
            out.append(Case(f"chained-{name}-{n}", "chained", r, v, MU_E, float(exact), dt_exact=exact,
                            note=f"n={n}"))
    return out


def envelope_cases(count, seed, prefix="env", group="envelope"):
    rng = random.Random(seed)
    out = []
    lmu_lo, lmu_hi = math.log10(1e-2), math.log10(2e20)
    lr_lo, lr_hi = math.log10(10.0), math.log10(1.5e13)
    while len(out) < count:
        u = rng.random()
        if u < 0.25:
            e = rng.uniform(0.0, 0.3)
        elif u < 0.45:
            e = rng.uniform(0.3, 0.97)
        elif u < 0.65:
            e = 1.0 + rng.choice((-1, 1)) * 10 ** rng.uniform(-9, -3)
        elif u < 0.85:
            e = rng.uniform(1.001, 3.0)
        else:
            e = rng.uniform(3.0, 10.0)
        mu = 10 ** rng.uniform(lmu_lo, lmu_hi)
        rmag = 10 ** rng.uniform(lr_lo, lr_hi)
        if e < 1:
            nu = rng.uniform(-math.pi, math.pi)
        else:
            nuinf = math.acos(-1.0 / e)
            nu = rng.uniform(-0.9, 0.9) * nuinf
        if rng.random() < 0.5:
            dt = rng.choice((-1, 1)) * 10 ** rng.uniform(-2, math.log10(DAYS30))
        else:
            dt = rng.uniform(-DAYS30, DAYS30)
        Om, inc, om = rng.uniform(0, 2 * math.pi), rng.uniform(0, math.pi), rng.uniform(0, 2 * math.pi)
        try:
            r, v = from_elements(mu, rmag, repr(e), repr(nu), repr(Om), repr(inc), repr(om))
            res = propagate(r, v, mu, dt, prec=50)
        except ValueError:
            continue
        expect = classify(propagate(r, v, mu, dt))
        if expect == "UNDECIDED":
            continue
        out.append(Case(f"{prefix}-{len(out):03d}", group, r, v, mu, dt, expect))
    return out


# ---------------------------------------------------------------------------
# Output
# ---------------------------------------------------------------------------

def fmt(x):
    return format(x, ".24e")


def kappa(case, base):
    """Largest change of exact final position / velocity for a one-ulp change of any input."""
    inputs = list(case.r) + list(case.v) + [case.mu, case.dt]
    kr = D(0)
    kv = D(0)
    with localcontext() as c:
        c.prec = KAPPA_PREC
        for i in range(8):
            pert = list(inputs)
            pert[i] = math.nextafter(pert[i], math.inf)
            try:
                res = propagate(tuple(pert[0:3]), tuple(pert[3:6]), pert[6], pert[7], prec=KAPPA_PREC)
            except ValueError:
                continue
            dr = norm([res.r[j] - base.r[j] for j in range(3)])
            dv = norm([res.v[j] - base.v[j] for j in range(3)])
            kr = max(kr, dr)
            kv = max(kv, dv)
    return kr, kv


SPEC_TABLE = [
    # (orbit, t, position, velocity)  -- published in docs/tasks/001-orbital-simulator.md
    ("circ", 5828.516637686015, (7_000_000, 0, 0), (0, 7546.053290107542, 0)),
    ("circ", 5828.516637686015 / 4, (0, 7_000_000, 0), (-7546.053290107542, 0, 0)),
    ("ell", 2809.5064817909283, (-7_000_000, 12124355.65298214, 0), (-5335.865452630101, 0, 0)),
    ("ell", 8242.767277532794, (-21_000_000, 0, 0), (0, -3080.6633554356126, 0)),
    ("ell", 16485.534555065587, (7_000_000, 0, 0), (0, 9241.990066306838, 0)),
    ("hyp", 2001.4044884238851, (-603128.887413412, 18394808.293585036, 0), (-4769.979847385357, 7002.4166458265445, 0)),
    ("par", 1749.1695426339586, (0, 14_000_000, 0), (-5335.865452630101, 5335.865452630101, 0)),
]
SPEC_STATES = {
    "circ": ((7_000_000.0, 0.0, 0.0), (0.0, 7546.053290107542, 0.0)),
    "ell": ((7_000_000.0, 0.0, 0.0), (0.0, 9241.990066306838, 0.0)),
    "hyp": ((7_000_000.0, 0.0, 0.0), (0.0, 11931.35787087359, 0.0)),
    "par": ((7_000_000.0, 0.0, 0.0), (0.0, 10671.730905260201, 0.0)),
}


def selfcheck(cases, results, out):
    lines = []
    lines.append("Self-check of generate_fixtures.py (independent acceptance reference)")
    lines.append("")
    lines.append("1. Published task tables (docs/tasks/001-orbital-simulator.md), generator vs table:")
    worst_p = worst_v = 0.0
    for orbit, t, pos, vel in SPEC_TABLE:
        r, v = SPEC_STATES[orbit]
        res = propagate(r, v, MU_E, t)
        dp = math.sqrt(sum((float(res.r[i]) - pos[i]) ** 2 for i in range(3)))
        dv = math.sqrt(sum((float(res.v[i]) - vel[i]) ** 2 for i in range(3)))
        worst_p, worst_v = max(worst_p, dp), max(worst_v, dv)
        lines.append(f"   {orbit:4s} t={t!r:>22s}  |dr|={dp:.3e} m  |dv|={dv:.3e} m/s  ({res.conic}, e={float(res.e):.17g})")
    lines.append(f"   worst: {worst_p:.3e} m, {worst_v:.3e} m/s (table values carry ~16-17 significant digits)")
    assert worst_p < 1e-6 and worst_v < 1e-9, "generator disagrees with published task tables"

    lines.append("")
    lines.append("2. Taylor-series integration of the equations of motion (order 36, 50 digits) vs Kepler solution:")
    pick = [c for c in cases if c.group in ("spec", "spec3d") and abs(c.dt) <= 17000]
    pick += [c for c in cases if c.group == "near1" and abs(c.dt) <= 6000 and ("peri3d" in c.cid or "through" in c.cid)]
    pick += [c for c in cases if c.group == "parabola" and abs(c.dt) <= 5000]
    pick += [c for c in cases if c.group == "radial" and c.expect == "OK" and abs(c.dt) < 4000]
    pick += [c for c in cases if c.group == "chained" and c.dt <= 60]
    pick += [c for c in cases if c.group == "boundary" and c.expect == "OK" and c.cid.startswith("bnd-leo")
             and abs(c.dt) < 4000][:8]
    worst = 0.0
    for c in pick:
        res = results[c.cid]
        x, v, steps = taylor_integrate(c.r, c.v, c.mu, c.dt, prec=50) if c.dt_exact is None else \
            taylor_integrate(c.r, c.v, c.mu, c.dt_exact, prec=50)
        with localcontext() as cx:
            cx.prec = 50
            dr = float(norm([x[i] - res.r[i] for i in range(3)]) / norm(res.r))
            dv = float(norm([v[i] - res.v[i] for i in range(3)]) / norm(res.v))
        worst = max(worst, dr, dv)
        lines.append(f"   {c.cid:45s} steps={steps:5d}  rel|dr|={dr:.2e}  rel|dv|={dv:.2e}")
    lines.append(f"   worst relative disagreement: {worst:.2e} ({len(pick)} cases)")
    assert worst < 1e-25, "Taylor integration disagrees with Kepler solution"

    lines.append("")
    lines.append(f"3. Invariants of every reference state ({PREC} digits) and precision check vs {VERIFY_PREC} digits:")
    w = [0.0] * 5
    for c in cases:
        if c.cid not in results or c.expect != "OK":
            continue  # failing cases carry no expected state; their classification is checked at 80 vs 110 digits
        res = results[c.cid]
        inv = invariants_check(res)
        for i in range(4):
            w[i] = max(w[i], inv[i])
        w[4] = max(w[4], res.verify_rel)
    lines.append(f"   max relative energy violation       {w[0]:.2e}")
    lines.append(f"   max relative |h| violation          {w[1]:.2e}")
    lines.append(f"   max Laplace-Runge-Lenz violation    {w[2]:.2e}")
    lines.append(f"   max |f gdot - fdot g - 1|           {w[3]:.2e}")
    lines.append(f"   max relative change {PREC}->{VERIFY_PREC} digits  {w[4]:.2e}")
    assert max(w) < 1e-40, "reference states fail invariants or precision check"
    with open(out, "w") as fh:
        fh.write("\n".join(lines) + "\n")
    print("\n".join(lines))


def compute_rows(cases):
    results = {}
    rows = []
    for c in cases:
        res = propagate(c.r, c.v, c.mu, c.dt, dt_exact=c.dt_exact)
        ver = propagate(c.r, c.v, c.mu, c.dt, prec=VERIFY_PREC, dt_exact=c.dt_exact)
        with localcontext() as cx:
            cx.prec = PREC
            dr = norm([res.r[i] - ver.r[i] for i in range(3)]) / norm(ver.r)
            dv = norm([res.v[i] - ver.v[i] for i in range(3)]) / norm(ver.v)
        res.verify_rel = float(max(dr, dv))
        assert classify(res) == classify(ver) == c.expect or c.group in ("spec", "spec3d", "long30", "year", "near1",
                                                                         "parabola", "chained"), c.cid
        results[c.cid] = res
        if c.expect == "OK":
            kr, kv = kappa(c, propagate(c.r, c.v, c.mu, c.dt, prec=KAPPA_PREC, dt_exact=c.dt_exact))
            state = [fmt(x) for x in res.r] + [fmt(x) for x in res.v]
        else:
            kr = kv = D(0)
            state = [""] * 6
        rows.append(",".join([c.cid, c.group, c.expect] + [repr(x) for x in c.r] + [repr(x) for x in c.v]
                             + [repr(c.mu), repr(c.dt)] + state
                             + [res.conic, fmt(res.e), fmt(res.periods) if res.periods is not None else "-1",
                                fmt(kr), fmt(kv), fmt(res.min_dist), fmt(res.q)]))
    return results, rows


HEADER = ("id,group,expect,x,y,z,vx,vy,vz,mu,dt,rx,ry,rz,wx,wy,wz,conic,e,periods,"
          "kappa_r,kappa_v,min_dist,q")


def write_csv(path, rows, note):
    with open(path, "w") as fh:
        fh.write("# Generated by acceptance/reference/generate_fixtures.py. Do not edit by hand.\n")
        fh.write("# Inputs are binary64 (shortest round-trip decimal); expected state is the exact solution\n")
        fh.write("# for those inputs to 25 significant digits. periods=-1: no period.\n")
        fh.write(f"# {note}\n")
        fh.write(HEADER + "\n")
        fh.write("\n".join(rows) + "\n")


def main():
    """Usage: generate_fixtures.py [output_dir]
              generate_fixtures.py --heldout OUTPUT_DIR SEED   (V2 held-out set; keep SEED private)"""
    here = os.path.dirname(os.path.abspath(__file__))
    t0 = time.time()
    if len(sys.argv) > 1 and sys.argv[1] == "--heldout":
        outdir, seed = sys.argv[2], int(sys.argv[3])
        os.makedirs(outdir, exist_ok=True)
        cases = envelope_cases(200, seed=seed, prefix="ho-env", group="envelope")
        cases += nearradial_fuzz_cases(160, seed=seed + 1, prefix="ho-nrf", group="nrfuzz")
        results, rows = compute_rows(cases)
        worst = max(max(max(invariants_check(results[c.cid])), results[c.cid].verify_rel) for c in cases if c.expect == "OK")
        assert worst < 1e-40, "held-out reference states fail invariants or precision check"
        write_csv(os.path.join(outdir, "heldout.csv"), rows, "Held-out cases (V2). Not for disclosure.")
        with open(os.path.join(outdir, "selfcheck.txt"), "w") as fh:
            fh.write(f"{len(rows)} cases; worst invariant / 80-vs-110-digit violation over OK cases: {worst:.2e}\n")
        print(f"{len(rows)} held-out cases written in {time.time() - t0:.1f} s")
        return
    outdir = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "..", "src", "test", "resources", "task001")
    os.makedirs(outdir, exist_ok=True)
    cases = build_cases()
    ids = [c.cid for c in cases]
    assert len(ids) == len(set(ids)), "duplicate case ids"
    results, rows = compute_rows(cases)
    write_csv(os.path.join(outdir, "fixtures.csv"), rows, "Contract revision b8754eddff35c9e1721250a4cdd5c6d5419f2cbf.")
    selfcheck(cases, results, os.path.join(here, "selfcheck.txt"))
    print(f"{len(rows)} cases written in {time.time() - t0:.1f} s")


if __name__ == "__main__":
    main()
