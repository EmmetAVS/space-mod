#!/usr/bin/env python3
"""Two-body states of the Earth and the Moon from BODY-01 R4's elements, in 60-digit decimal.

Independent of the engine: standard library only. The gravity parameter of each orbit is BODY-03 R1's
double sum of the parent's and the body's own. `--model parent` uses the parent's alone, the model
before BODY-03; it only validates the suite's harness against the earlier build.

    python3 generate.py [--model sum|parent] OUTPUT.csv
"""
import sys
from decimal import Decimal as D, getcontext

getcontext().prec = 60

SUN, EARTH, MOON = 1.3271244e20, 3.98600435507e14, 4.902800118e12


def atan_inv(n):
    x = D(1) / n
    x2, term, total, k = x * x, x, x, 1
    while abs(term) > D(10) ** -58:
        term *= -x2
        k += 2
        total += term / k
    return total


PI = 16 * atan_inv(5) - 4 * atan_inv(239)


def sincos(x):
    x = x % (2 * PI)
    if x > PI:
        x -= 2 * PI
    s, c, term, k = D(0), D(1), D(1), 0
    while abs(term) > D(10) ** -58 or k < 4:
        k += 1
        term = term * x / k
        if k % 2:
            s += term if k % 4 == 1 else -term
        else:
            c += term if k % 4 == 0 else -term
    return s, c


def rad(degrees):
    return D(degrees) * PI / 180


# a (m), e, i, node, argument of periapsis, mean anomaly (degrees). The Earth's table entry is a mean
# longitude, so its mean anomaly is that less the longitude of perihelion.
ELEMENTS = {
    "earth": ("149597870700", "0.0167086", "0", "0", "102.9372", str(D("100.46435") - D("102.9372"))),
    "moon": ("384400000", "0.0549", "5.145", "125.08", "318.15", "135.27"),
}
PARENT = {"earth": (SUN, EARTH), "moon": (EARTH, MOON)}


def state(body, micros, model):
    a, e, i, node, argp, m0 = ELEMENTS[body]
    a, e = D(a), D(e)
    parent, own = PARENT[body]
    mu = D(parent + own) if model == "sum" else D(parent)
    n = (mu / a ** 3).sqrt()
    m = (rad(m0) + n * D(micros) / D(1000000)) % (2 * PI)
    ea = m
    for _ in range(40):
        s, c = sincos(ea)
        step = (ea - e * s - m) / (1 - e * c)
        ea -= step
        if abs(step) < D(10) ** -50:
            break
    s, c = sincos(ea)
    b = (1 - e * e).sqrt()
    rp = (a * (c - e), a * b * s)
    rate = a * n / (1 - e * c)
    vp = (-rate * s, rate * b * c)
    so, co = sincos(rad(node))
    sw, cw = sincos(rad(argp))
    si, ci = sincos(rad(i))
    p = (co * cw - so * sw * ci, so * cw + co * sw * ci, sw * si)
    q = (-co * sw - so * cw * ci, -so * sw + co * cw * ci, cw * si)
    return [p[k] * rp[0] + q[k] * rp[1] for k in range(3)] + [p[k] * vp[0] + q[k] * vp[1] for k in range(3)]


S = 1000000
DAY = 86400 * S
YEAR = 36525 * DAY // 100


def instants():
    out = [0, 1, S, -S, 60 * S, 3600 * S, DAY, -DAY, 7 * DAY, 27 * DAY, 2357389941000, 29 * DAY, 30 * DAY,
           31 * DAY, 100 * DAY, YEAR, 31558148600000, 10 * YEAR, 100 * YEAR, -100 * YEAR, 300 * YEAR,
           1000 * YEAR]
    x = 12345
    for _ in range(300):
        x = (x * 6364136223846793005 + 1442695040888963407) % (1 << 64)
        kind = x % 3
        span = (400 * DAY, 100 * YEAR, 300 * YEAR)[kind]
        out.append((x >> 8) % span)
    return out


def main():
    model = "sum"
    args = sys.argv[1:]
    if args[0] == "--model":
        model, args = args[1], args[2:]
    with open(args[0], "w") as f:
        f.write("body,micros,x,y,z,vx,vy,vz\n")
        for body in ("earth", "moon"):
            for t in instants():
                f.write("%s,%d,%s\n" % (body, t, ",".join("%.25e" % v for v in state(body, t, model))))


if __name__ == "__main__":
    main()
