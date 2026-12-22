# DR-002: Keep the whole microsecond when propagating (2026-12-21)

Not tied to one roadmap node. It adds CORE-11 and changes what CORE-07 must do; status is in [the roadmap](../roadmap.md). Raised by CORE-07's change requests CR-1 and CR-2.

## Context

Universe time is an integer count of microseconds. Every caller of `KeplerPropagator` turns an elapsed time into one `double` of seconds (`(t1 - t0) / 1e6`). A double cannot hold every microsecond once the elapsed time is long: after 29 days neighbouring doubles are 4.7e-10 s apart, after 100 years 4.8e-7 s. The computed position is therefore the right position for a slightly wrong time, and the size of the slip changes from one microsecond to the next. At orbital speed that is micrometres; for the Moon in the far future it is centimetres and more.

CORE-07's search needs positions that behave like a smooth path up to a stated `error`. Its requirement R3.4 caps `error` at `2^12 ε × distance` (ε = 2^-53). The slip exceeds that cap for ordinary low orbits near day 29. CR-1 (approved) and CR-2 (proposed) describe the slip with exceptions: a "ceiling case", extra allowances `J`, `J'` and `W`, a widened measuring window, and a date after which body trajectories are exempt. They also weaken the promise that matters: in the ceiling case a crossing may be missed or reported falsely, and two ways of dividing time may disagree.

## Decision

Fix the loss where it happens, before CORE-07 is accepted.

1. `core` gets one function that propagates a state by an **integer** number of microseconds. It splits the time exactly into `hi + lo` seconds, where `hi` is the nearest double, calls `KeplerPropagator` with `hi`, then applies the remainder to first order: `r += v·lo`, `v += a·lo`, with `a = -μ r/|r|³`. The first term left out is `a·lo²/2`; `lo` is at most half the spacing of doubles near `hi`.
2. `core` also gets the one implementation of the 30-day hop rule. The mod's `CoastingOrbit` delegates to it.
3. `BodyCatalog`, `FlightPath` (its coasts, including the coast after the tank runs dry) and later CORE-07's `KeplerCoast` use these. `KeplerPropagator` and CORE-01's contract do not change.

This is node **CORE-11**. CORE-07 waits for it.

## Evidence

Throwaway probes compiled against `main` (not committed). `J` is the largest second difference of position over three neighbouring microseconds, as a multiple of R3.4's cap; above 1 breaks the cap. 4,000 random instants per case.

| Case | J now | J with the remainder |
| --- | --- | --- |
| Low Earth orbit, day 29 | 1.17 | 0.0073 |
| e = 0.5, day 29 | 0.287 | 0.0048 |
| e = 0.9, day 29 | 0.013 | 0.004 |
| e = 0.99, 1, 2, 9.9, day 29 | about 0.003 | about 0.003 |
| Geostationary, day 29 | 0.076 | 0.0024 |
| Low lunar orbit, day 29 | 0.944 | 0.004 |
| Around the Sun, e = 0.02 and 0.9, day 29 | about 0.002 | about 0.002 |
| Moon's own path, 1 / 100 / 3,000 / 150,000 years | 0.056 / 3.11 / 199 / 6,310 | at most 0.0085 |
| Earth's own path, 1 / 100 / 3,000 / 150,000 years | 0.009 / 0.216 / 13.8 / 419 | at most 0.0084 |
| Coast after a burn, day 29 | 1.04 | 0.005 |
| During a 600 s burn | 0.0006 | 0.0006 |

- CORE-07's condition B2 (the path stays inside its acceleration bound) was exceeded by at most 0.006 of the cap with the fix, on intervals of up to 3 ms and over 10 ms. Without it the excess reached 12,500 caps on the Moon's path at 150,000 years.
- Points where the propagator changes its internal method were scanned separately with the fix: the half-period switch of the Moon's path after 0, 1,300, 39,000 and 2,000,000 revolutions (worst 0.0112), and one span each at e = 0.9, 0.99 and 0.999 (worst 0.0061). No jumps were seen.

**Not shown by the probes**, and therefore CORE-11's job to confirm: random near-parabolic and hyperbolic orbits (a comment on CORE-07's branch reports 182ε there, 0.044 of the cap), a turning thrust direction, the tank running dry part-way through a burn, distances between objects about different bodies, a dense scan of the propagator's periapsis-restart switches, and the existing test suites. The case for the fix is strong but it is a prototype result until CORE-11 passes.

## Alternatives rejected

| Alternative | Why not |
| --- | --- |
| Approve CR-2 and keep the exceptions | Leaves the promise weakened exactly where long warps need it, adds rules every consumer (IMPACT-01, TIME-02 to TIME-04, CORE-08) must know, and exempts bodies after a date. It describes a defect that a few lines remove. |
| Put it inside `KeplerPropagator`, or add an overload | Reopens CORE-01's V2 contract and suite, for no gain in accuracy: the probes meet the cap with a wrapper. Carrying the remainder through period reduction would help only ellipses. |
| Let each caller do it | Three or four copies that must agree bit for bit. The hop rule is already duplicated between `core` and `mod`; this would add another. |
| Shorter hops | Changes CORE-02's 30-day grid and every saved anchor's path, and does nothing for bodies, which are propagated from one epoch. |
| Raise the cap to `2^16 ε` | Still fails for the Moon after about 100 to 3,000 years, and every slow crossing costs more to search. |
| Carry time as two doubles everywhere | Spreads through every signature; the integer is already exact. |

## Consequences

- **Determinism.** The function is still pure, so CORE-04's P1 to P4 hold. Results change in their last digits compared with today, once.
- **Saves.** A 30-day hop is exactly 2,592,000 s, so `lo = 0` and saved anchors and hop states stay bit-identical. States between hops move by the slip that is being removed.
- **Done nodes.** The code of CORE-06, BODY-01 and FLY-01 changes. Three approved statements fix the lossy conversion and are **superseded by CORE-11's approved spec**, which must quote each one: CORE-06 R4 first bullet (and its acceptance item 4), BODY-01 R6 first bullet, and the line in CORE-02 §2 that a duration for CORE-01 is `(t1 - t0)/1e6` as a double. CORE-06 R5's equalities must still hold: both sides of each use the same function. CORE-03's `secondsBetween` stays; it is right for spans that need only a double.
- **Tests.** CORE-11's verifier retires CORE-06's acceptance assertions of the superseded bullet and says so in the freeze record. The game test `OrbitGameTests.orbitPlacedByStateAndReplaced` compares with a direct propagator call and is a development test the implementer updates.
- **Bodies far from the epoch.** CORE-11 must say what is claimed there: smoothness at every representable time, not agreement with the real sky.
- **Not affected.** `Rotation.advanced` and `BodyFixedFrame` also use double seconds, but CORE-03 R9 states a tolerance that grows with the angle, so nothing is hidden.

## What CORE-07's planner must do after CORE-11 is done

1. Record CR-2 as **rejected** (superseded by this record). Its text is on the node branch only and must not be published.
2. Raise a new CR that **reverses CR-1**: R3.4 again requires second difference ≤ `error` ≤ `2^12 ε × maxDistance` without exception. Remove the ceiling case, `J`, `J'` and `W`, the widened window and the `2^42 s` limit, and every qualification that refers to them: introduction, R2, R5 (lead, items 1, 4, 5 and the margin), R6, the passages that inherit from it (R8, R10.4, R10.5, R10.9), item 7 of the differences from CORE-04, and the acceptance rules.
3. Rewrite R3.1: `KeplerCoast` equals CORE-11's hop coast in `core`, not a class in the mod, and list CORE-11's spec as a contract document.
4. Replace the timing term, the 0.9 eccentricity cutoff and the fitted 256ε in `Jitter` with one constant justified by CORE-11's measured worst case.
5. Fix the `maxDistance` defect in [DR-003](DR-003-engineering-audit.md), finding 3.
6. The verifier then revises the suite; the next candidate is evaluated against it. Report R001 stands as the record for C2.

The roadmap cannot yet show CORE-07's dependency on CORE-11 as an edge: `check-invariants` R5 rejects any started node with an unfinished dependency, `blocked` included, although its own hint and roadmap rule 4 expect such nodes to be `blocked`. The Status cell names CORE-11 instead. Add the edge when R5 allows it or when CORE-11 is done, whichever comes first.
