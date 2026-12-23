"""Scores the rows of Seams' seams.csv against an 80-digit reference.

Uses the classical-element propagator of tools/reference (independent of the engine) and the
accuracy limits of the CORE-01 task spec, including the 8-kappa conditioning allowance.

    <venv with tools/reference/requirements.txt>/bin/python -I prototypes/PLAT-06/reference.py seams.csv
"""
import collections
import sys

sys.path.insert(0, "tools/reference")
import generate_reference as ref  # noqa: E402
from mpmath import mp, mpf  # noqa: E402

cache = {}


def reference(mu, r, v, dt):
    key = (mu, tuple(r), tuple(v), dt)
    if key not in cache:
        row = ref.Row("probe", mu, r, v, dt)
        cache[key] = row
    return cache[key]


def ratio(row, state):
    r = [mpf(x) for x in state[:3]]
    v = [mpf(x) for x in state[3:]]
    factor = mpf(1)
    if row.orbit.conic == "ELLIPTIC":
        factor = max(1, min(100, abs(row.dt) / row.orbit.period))
    big_r = max(ref.norm(row.orbit.r0), ref.norm(row.exp_r))
    big_v = max(ref.norm(row.orbit.v0), ref.norm(row.exp_v))
    position = factor * mpf("0.01") + mpf("1e-14") * big_r + 8 * row.kappa_pos
    velocity = factor * mpf("1e-5") + mpf("1e-14") * big_v + 8 * row.kappa_vel
    dr = ref.norm([a - b for a, b in zip(r, row.exp_r)])
    dv = ref.norm([a - b for a, b in zip(v, row.exp_v)])
    return float(max(dr / position, dv / velocity))


def detail(numbers):
    """The worst shipped row of a group, described, and re-scored at twice the precision."""
    mu, r, v, dt = numbers[0], numbers[1:4], numbers[4:7], numbers[7]
    state = [mpf(x) for x in numbers[8:14]]
    for digits in (80, 160):
        mp.dps = digits
        cache.clear()
        row = reference(mu, r, v, dt)
        dr = ref.norm([a - b for a, b in zip(state[:3], row.exp_r)])
        dv = ref.norm([a - b for a, b in zip(state[3:], row.exp_v)])
        print(f"  {digits} digits: error/limit {ratio(row, numbers[8:14]):.4f}, position error {float(dr):.4g} m, "
              f"velocity error {float(dv):.4g} m/s, kappa {float(row.kappa_pos):.3g} m {float(row.kappa_vel):.3g} m/s, "
              f"|r| {float(ref.norm(row.exp_r)):.4g} m, |v| {float(ref.norm(row.exp_v)):.4g} m/s, "
              f"e {float(row.orbit.e):.6g}, {row.orbit.conic}")
    mp.dps = 80
    cache.clear()


def main():
    groups = collections.OrderedDict()
    worst_rows = {}
    with open(sys.argv[1]) as fh:
        for line in fh:
            p = line.rstrip("\n").split(",")
            population, variant = p[0], p[1]
            numbers = [float(x) for x in p[2:]]
            mu, r, v, dt = numbers[0], numbers[1:4], numbers[4:7], numbers[7]
            group = groups.setdefault((population, variant), [0, 0, 0, 0.0, 0.0, 0])
            try:
                row = reference(mu, r, v, dt)
            except Exception:  # eccentricity below 1e-60, or a solve that did not converge
                group[5] += 1
                continue
            a = ratio(row, numbers[8:14])
            b = ratio(row, numbers[14:20])
            group[0] += 1
            group[1] += a > 1
            group[2] += b > 1
            if a > group[3]:
                worst_rows[(population, variant)] = p[2:]
            group[3] = max(group[3], a)
            group[4] = max(group[4], b)
    print("population, variant: rows | shipped over limit, variant over limit | "
          "worst shipped, worst variant (error/limit) | unscored")
    for (population, variant), (n, a_over, b_over, a, b, skipped) in groups.items():
        print(f"{population}, {variant}: {n} | {a_over}, {b_over} | {a:.3g}, {b:.3g} | {skipped}")
    for key, inputs in worst_rows.items():
        if groups[key][1]:
            print("shipped over limit:", key, "mu,rx,ry,rz,vx,vy,vz,dt =", ",".join(inputs[:8]))
            detail([float(x) for x in inputs])


main()
