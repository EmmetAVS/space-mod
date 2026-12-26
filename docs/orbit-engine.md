# Orbit engine (`core`)

Roadmap node: CORE-01 (status in `docs/roadmap.md`). Implemented by ExecPlan 001 (`docs/exec-plans/active/001-orbital-simulator.md`) for Task 001 (`docs/tasks/001-orbital-simulator.md`). The method choice is recorded in `docs/decisions/CORE-01-orbital-propagation-method.md`, and the approved requirements decisions (P1–P9, F1) in `docs/decisions/CORE-01-requirements-decisions.md`.

## Purpose

`spacemod.orbit.KeplerPropagator` advances the state of a negligible-mass object about one point-mass central body fixed at the origin of an inertial frame. Given a position (m), a velocity (m/s), the gravitational parameter μ (m³/s²) and a duration (s; positive, zero or negative), it returns the final state and diagnostics. It handles circular, elliptic, parabolic and hyperbolic paths, including eccentricities arbitrarily close to 1. It has no dependencies beyond the JDK and no Minecraft or mod types, and its output is bit-identical for identical inputs.

## API by example

    import spacemod.orbit.*;

    var start = new StateVector(new Vector3(7_000_000, 0, 0), new Vector3(0, 7546.053290107542, 0));
    PropagationResult result = new KeplerPropagator().propagate(start, 3.986004418e14, 5828.516637686015);
    switch (result) {
        case PropagationResult.Success ok -> use(ok.state(), ok.diagnostics());
        case PropagationResult.Failure f -> report(f.reason(), f.message());
    }

A `Failure` carries no state, so an invalid state cannot be read by accident. Its reasons are:

- `INVALID_INPUT`: a non-finite value, μ ≤ 0 or a zero position. Nothing else: finite inputs are never invalid because of their size (P5).
- `UNSUPPORTED_RADIAL`: r × v is exactly zero for the represented doubles, including zero velocity and cross products that underflow (P4).
- `UNSUPPORTED_MIN_DISTANCE`: see the near-radial rule below.
- `SOLVER_NOT_CONVERGED`: the solver did not converge within its iteration limit.
- `NUMERICAL_FAILURE`: a derived quantity is not representable in double precision, or the result failed a success check (below).

When several apply, the first in this order is reported: invalid input, radial, zero duration (which succeeds with the input state), near-radial, then solver and numerical failures (P8).

**Success checks (P7, ExecPlan D32).** Before returning a success the engine checks, on the returned state, that it is finite; that the energy and angular-momentum drifts are within 16 times the approved limits; and that the state agrees with the solved anomaly: its radius with r(χ), its radial velocity with σ(χ), and the Kepler residual, each within a first-order rounding bound with a measured 34× margin. A failed check returns `NUMERICAL_FAILURE` naming the check. The checks use the returned state because no reference exists at run time; they supplement, and do not replace, validation against independent references.

`KeplerPropagator` is immutable and thread-safe. `SolverSettings` controls three parameters:

- `maxIterations`, default 64.
- `relativeTolerance`, default 2⁻⁵¹ ≈ 4.4e-16. A looser tolerance is a diagnostic mode: results are still returned, but without the accuracy guarantee.
- `minimumDistanceFraction`, default 1e-6. Values below 1e-6 (the validated floor) or at least 1 are rejected by the constructor (P6).

`Diagnostics` reports:

- the algorithm and settings used;
- the solver iterations and bisections;
- the whole revolutions removed before solving;
- the conic type;
- the Kepler-equation residual (s) and the Lagrange-identity residual |fġ − ḟg − 1|;
- the energy and angular momentum at the start and end, and their drifts;
- the minimum distance reached during the span;
- `accuracyGuaranteed`: true when the inputs are inside the supported range below and the settings are not in diagnostic mode. Outside the range the engine still propagates valid inputs, but the accuracy targets are not promised.

Each field is documented in `Diagnostics.java`.

## Command line

    ./gradlew -q :core:run --args="--mu 3.986004418e14 --r 7000000,0,0 --v 0,7546.053290107542,0 --dt 5828.516637686015"

This prints one JSON line with `status`, `failureReason`, `message`, `elapsedTime`, `position`, `velocity` and `diagnostics`. The diagnostics object holds every `Diagnostics` field, with the final invariants under `final`. Numbers use Java's shortest round-trip form; NaN is written as `null`.

Optional arguments are `--max-iterations`, `--tolerance` and `--min-distance-fraction`. The exit code is 0 on success, 2 for a propagation failure (the JSON is still printed) and 64 for bad arguments (usage on stderr).

## Method

The engine solves the universal-variable form of Kepler's equation for the universal anomaly χ:

    √μ·Δt = |r₀|·U1 + σ₀·U2 + U3

Here σ₀ = r₀·v₀/√μ, and U0…U3 are the universal functions of χ and α = 2/|r₀| − |v₀|²/μ. The state then follows from the Lagrange f and g coefficients. The solver is a Laguerre–Conway iteration of order 5 inside a bracket that is always kept, with bisection as a fallback. The equation is strictly increasing in χ, so the solver either converges or reports failure.

Numerical care, each choice justified in the ExecPlan:

- D2: half-angle and series forms of the Stumpff functions, and g = (r₀U1 + σ₀U2)/√μ.
- D4: whole periods are removed with a fused multiply-add before solving.
- D5: `StrictMath` for every transcendental function.
- D18: z = αχ² and √|z| are carried with their rounding errors.
- D20: a sub-ulp final correction. CORE-13 also applies it when a restarted hyperbolic leg's bracket shrinks to two adjacent doubles. χ could otherwise miss by 1 ulp, which moves the time by about |H| roundings, H being the hyperbolic anomaly (41 in the worst flyby found, 0.96 of the position limit).
- D21: an anomaly form of g and r for hyperbolic spans that swing through periapsis, used when the universal form cancels more than 4 times as much. χ is corrected once in that form.
- D23: an increment form of the final state for short spans.
- D24, D31: a restart from periapsis when the span ends at less than a quarter of its starting distance (0.35 of it for a hyperbola), or when it passes a periapsis and the Lagrange sums cancel by more than 64. The quarter is CORE-11's (it was 1/1000): the cancelling sums made positions at neighbouring microseconds scatter. A hyperbola's sums cancel several times more at the same distance, so CORE-13 restarts it earlier: at a quarter, one falling toward the Moon still read 2,232 of CORE-11's 2,048. The time and direction of periapsis are formed without cancellation. The end is timed from the periapsis passage nearest to it, not nearest the start: a whole period earlier, the rounding of that long time alternates between neighbouring microseconds.
- CORE-13: a finish in double-double arithmetic (`PreciseLeg`; an unevaluated sum of two doubles, about 31 digits) for the few spans whose rounding in double could exceed the accuracy target. It starts from the χ found in double, corrects it, and forms the final state. When the periods were removed in double-double, χ is first solved again for that duration, since the finish's Newton steps diverge from a start many revolutions off. The first solve alone decides success or failure, as before; the second is not held to a lowered `maxIterations`. It is used, only when `accuracyGuaranteed` would be reported, in two cases:
  - the estimated loss exceeds the target. There are two losses, each compared with the target on its own: the cancellation in Kepler's equation times the final distance or speed, and the time by which χ, being one double, misses the root, times the final speed. This happens far out or at very high speed. They are not summed, because the second is rounding noise and would switch the finish on and off between neighbouring microseconds;
  - an ellipse's period is so short, or the orbit so barely bound, that the rounding of the period matters over 30 days. This depends on the orbit alone, never on the duration. Whole periods are then removed in double-double too.
- D36: when a span ends so close to a deep periapsis that a few ulps of the periapsis time would move the velocity by more than 1e-6 m/s, and the pull there is above 1,200 m/s², the time from periapsis is computed with 40-digit interval arithmetic. CORE-13 added the second condition. The exact time comes from the unrounded orbit and differs from the double-precision legs' by up to a millimetre, so positions jump where it sets in; without the condition that happened as far out as one radius from the Sun's centre and read up to 34,412 of CORE-11's 2,048 (CORE-13 report R001).
- D30: exact near-radial classification before the solve (below).
- D34: the final state is formed in polar coordinates in the orbital plane, with transverse speed |h|/r, so angular momentum is conserved to rounding; and ġ is formed as (r₀U0 + σ₀U1)/r when 1 − U2/r would cancel.

## Accuracy targets and their justification

The targets are the approved targets of the task spec (decision P1 and finding F1; ExecPlan D6, D7, D15, D16, D33). Every allowance is computed from the inputs and the reference state, never from the engine's output (P2).

- **Position error:** at most P_lim + 1e-14·R + 8·κ_r, where R = max(|r₀|, |r_ref|). For ellipses P_lim = 0.01 m × clamp(N, 1, 100), with N the duration in periods; for parabolas and hyperbolas P_lim = 0.01 m at every duration up to 30 days. This gives 0.01 m at one period and 1 m at 100 periods, growing linearly between them because the error of an analytical propagator is a phase error proportional to elapsed time.
- **Velocity error:** the same form with V_lim = 1e-5 m/s × the same factor, + 1e-14·V + 8·κ_v.
- **Energy drift:** |E_f − E₀| / (μ / min(|r₀|, |r_f|)) ≤ 1e-10 + 1e-14·(|v_ref|²·min(|r₀|, |r_ref|)/μ + 1) (D6 with F1). The task's denominator μ/|r₀| is used whenever |r_f| ≥ |r₀|, which covers every analytical reference case. Near a deep periapsis the scale of the potential energy at the closer endpoint is used instead, because a perfectly rounded state there already exceeds 1e-10 under μ/|r₀|. The F1 term is the rounding floor of the output state's kinetic energy: of 788 exactly rounded answers, 9 exceed a bare 1e-10 (worst 3.1e-10).
- **Angular-momentum drift:** |h_f − h₀| / |h₀| ≤ 1e-10 + 1e-14·|r_ref|·|v_ref|/|h₀| (D15). The added term is the rounding floor of the output state itself: far out on a hyperbola |r||v|/|h| reaches 1e12.
- **The relative term 1e-14·R:** about 90 unit roundoffs. It matters only at large distances: at 100 AU adjacent doubles are 0.002 m apart.
- **The conditioning allowance κ (D16):** the largest change in the exact answer when any single input moves by one ulp, computed for every test case by the reference generator. No double-precision implementation can guarantee better than κ. It is negligible for all task reference cases. It matters for ellipses that complete 10⁴–10¹¹ revolutions within the span (metre-scale orbits around heavy bodies) and for far-out or near-parabolic hyperbolas.

All targets apply equally to negative durations and to eccentricities near 1.

## Supported range and evidence

The accuracy targets are promised (`accuracyGuaranteed`) for:

- μ from 1e-2 to 2e20 m³/s²;
- |r₀| from 10 m to 1.5e13 m (100 AU);
- eccentricity 0–10, including exactly parabolic double inputs;
- |Δt| up to 30 days, in both directions;
- `minimumDistanceFraction` = 1e-6 or more, and the default tolerance.

The evidence is samples, not a proof. Every row of these fixtures meets its limits:

- `envelope.csv`: 2000 seeded random cases over the range, 20% within 1e-3 of e = 1;
- every task reference case and its 3-D rotations;
- e ∈ {0.97, 1 ± 1e-3, 1 ± 1e-6, 1} and 30-day spans;
- `near_radial_flyby.csv`: 360 hyperbolic, near-parabolic and elliptic spans with periapsis from 1.0001e-6 to 1e-2 of |r₀|, before, through and well past periapsis;
- `near_parabolic_long.csv`: 120 spans with |e − 1| down to 1e-12 that grow from 10–10⁴ m by up to 1e9;
- `near_radial_boundary.csv`: 2500 spans placed at the near-radial boundary, for classification;
- `near_radial_fraction.csv`: 1000 spans with a minimum-distance fraction close to 1, for classification;
- `apse_arrivals.csv`: 62 ellipses from apoapsis to near periapsis, of eccentricity 0.6 to 0.98 and the two cases of the CORE-13 task spec;
- `threshold_guards.csv`: 43 spans that lose the most precision when a threshold below, or the correction of a restarted leg (D20), is degraded.

Earlier versions of this document said accuracy was verified for the whole range; the requirements audit (finding C4) showed that near-radial flybys inside the range failed the drift limits. Those spans, and long near-parabolic spans found later by the success checks, were fixed and are covered by fixtures above (ExecPlan D31, D34). The PLAT-06 audit (finding 4) then found spans over the limit about heavy bodies from small starting distances, and CORE-13 found more: up to 4.3 times the limit, in hyperbolas that fly past periapsis or start near it and end very far out or very fast, and in ellipses that are barely bound or complete very many revolutions. The double-double finish corrects them.

CORE-13 tested the whole range, and separately μ ≥ 1e18 with |r₀| ≤ 1 km, against a 31-digit reference (`prototypes/CORE-13/`). There are seven kinds of orbit in each: arbitrary, near-radial, hyperbolas of every shape, hyperbolas past periapsis for up to 30 days, hyperbolas outbound for as long, ellipses of every shape, and near-parabolic orbits.

- 13 million random spans: none above 0.5 of the position or velocity limit.
- Targeted searches, each starting from the worst of 1000 random spans and keeping every small change that made it worse: 1260 searches, then 16,800, then 4,000 longer ones on the worst population: at most 0.57 of the limit. Random sampling alone misses such peaks, and a small search understates them: before restarted legs got the D20 correction, these sizes reached 0.63, 0.82 and 0.93.
- The same kind of search on the drifts: at most 0.36 of the energy limit and 0.03 of the angular-momentum limit.

Ellipses of eccentricity at most 0.59 about the Sun, the Earth and the Moon that start and end at least half a mean radius from the centre, for up to 30 days, have the bits they had before CORE-13, and so do the Earth's and the Moon's catalog states at every instant. `UnchangedSpansTest` repeats a sample of each. More eccentric ellipses can differ by the rounding of their timing (by less than the accuracy limits), and `apse_arrivals.csv` checks the accuracy of those that run from apoapsis to periapsis.

Inputs outside the range are still propagated when they are mathematically valid, with `accuracyGuaranteed` false. Durations longer than 30 days are never rejected; errors at ±1 year are reported by `./gradlew :core:slowTest`.

### Thresholds and their guards

These numbers in `KeplerPropagator` decide which form is used, and accuracy rests on them. `ThresholdGuardTest` compares the spans of `threshold_guards.csv` with 80-digit references. Its tolerance is 32 roundings (2⁻⁵³) of the final distance or speed plus 8κ, or the accuracy limit if that is less. The engine loses at most about 5 roundings beyond 8κ on them. Most of the changes below would stay inside the accuracy limits on every sampled span, which is why the tolerance is tighter.

| Name | Value | Basis | Change its guard cases detect |
| --- | --- | --- | --- |
| `ANOMALY_FORM_GAIN` | 4 | Range tested: hyperbolas about the Sun, Earth and Moon | Doubled: at least 340 roundings lost |
| `RESTART_CANCELLATION` | 64 | Range tested, and 64 roundings are 0.7 of the relative target 1e-14 | Doubled: at least 220 roundings lost |
| `LEG_LOSS` | 32 | Range tested: the whole supported range. Roundings per unit of cancellation, compared with the accuracy target | Set to 0: at least 200 roundings lost. Switching off only the velocity comparison: at least 290 |
| `LATE_LOSS` | 4 | Derived: χ's error in time, times the speed, is a position error, so 4 keeps it below a quarter of the target. On the ellipses whose bits are kept the whole estimate stays below a third of the target (sampled) | Set to 0: at least 70 roundings lost |
| `PHASE_LOSS` | 1e4 | Lower bound derived: at most 8194 for orbits from half a radius out about the Sun, Earth and Moon, so none of those whose bits are kept is affected. Upper bound from the range tested: at 1e6 searches reached 4.95 times the limit | Switched off: 2.8 times the accuracy limit |

The number that ended the refinement of the anomaly form (2 ulp) no longer exists: one correction does the same work. `RESTART_RATIO` (a quarter) and `HYPERBOLA_RESTART_RATIO` (0.35) serve smoothness, and `SmoothnessTest` guards them. The second rests on targeted searches over hyperbolas about the three bodies, which read at most about 1,800 of 2,048. `TIMING_ACCELERATION` (1,200 m/s²) serves smoothness too: the Sun pulls 1,097 m/s² at half its radius, the Earth 39 and the Moon 6.5, and below 1,200 m/s² 8 ulps of a 48-day periapsis time are at most 4.5e-6 m/s. Set to 0, `SmoothnessTest`'s three falls toward the Sun read up to 14,255; set so high that the exact time is never used, an accuracy reference case (`VerificationR001Test`) misses the velocity target. The correction of a restarted leg (D20) has no threshold of its own; without it five guard cases, the group `restarted root`, lose over twice their tolerance.

### Reference values

Expected values come from `tools/reference/generate_reference.py`. It runs at 80 significant digits with a different formulation from the engine (classical anomalies, with Barker's equation for parabolas). It is self-checked against the task's published tables and against direct high-precision numerical integration (`mpmath.odefun`).

## Near-radial rule

A span fails with `UNSUPPORTED_MIN_DISTANCE` if, endpoints included, it brings the object strictly closer to the centre than c = `minimumDistanceFraction`·|r₀|; reaching exactly c succeeds. A closer periapsis outside the requested span does not count. Purely radial starts are rejected as `UNSUPPORTED_RADIAL`.

The decision is exact for the represented double inputs, with no tolerance band (P3, ExecPlan D30), and is made before the solve:

1. Whether the periapsis is inside c: a sign test of a polynomial in the inputs, filtered in double interval arithmetic and decided exactly in `BigDecimal` when the filter cannot.
2. If so, whether a periapsis passage window (t_k − τ_c, t_k + τ_c) meets the span, with the anomalies of the start and of radius c both measured from the nearer apse. Measured from periapsis, a c just inside apoapsis lies so close to half a period that no precision can enclose it; before CORE-13 such spans, which need a fraction close to 1, were wrongly accepted after about 11 seconds. This is done in double interval arithmetic, escalating to `BigDecimal` intervals of 50 to 3200 digits.

Typical calls never leave the double filter. On spans placed within a few ulps of the boundary the slowest call measured took 17 ms with small fractions (24 ms in CORE-01's independent verification, report R003) and 88 ms with fractions close to 1, among 14,000 spans that include nearly circular and nearly parabolic orbits. `NearRadialFractionTest` fails above 500 ms.

## Determinism

Identical inputs on the same build and runtime give bit-identical results. All transcendental functions come from `StrictMath`, which is specified to return the same fdlibm results on every platform. `Math.fma` and `Math.sqrt` are correctly rounded by specification, and there is no multithreading inside a call. `DeterminismTest` checks repeated and parallel runs and compares a SHA-256 fingerprint of every output bit over the envelope with a committed constant. Bit-identity across platforms is expected from this design but has been verified only on the reference platform.

## Exact-time propagation

Universe time is an integer number of microseconds, and a long duration does not fit a `double`. `spacemod.motion.ExactPropagation.propagate(state, mu, micros)` splits it into the nearest seconds `hi` and a remainder `lo`, runs `KeplerPropagator` over `hi`, and carries the state over `lo` to first order (`r + v·lo`, `v + a·lo`). The split and correction live in `spacemod.orbit.MicrosecondPropagation`, so that `spacemod.flight` and `spacemod.bodies` can use them. The body catalog uses the same split. Coasting craft do not use this: see the next section. `spacemod.motion.HopCoast`, the former rule of replacing the anchor every 30 days, is deprecated (`@Deprecated`) and unused.

With that and the earlier restart, computed positions about the Sun, Earth and Moon, at least half the body's mean radius from its centre, have a second difference over three neighbouring microseconds of at most 2048 ε × distance (ε = 2⁻⁵³). The CORE-11 task spec states the claim and its limits. The constant comes from samples, not a proof; `SmoothnessTest` in `core` repeats them.

## Coasting for any length of time

`spacemod.motion.Coast` (CORE-14) gives the state of an unpowered craft at any universe time from one saved state, its anchor:

    Coast coast = Coast.of(new AstroState(BodyCatalog.EARTH, t0, start), mu);   // prepare once, keep
    CoastResult result = coast.at(t);                                           // any long, before or after t0

`KeplerCoast`, `FlightPath` and the mod's `CoastingOrbit` all use it, so a predicted and a flown state have the same bits. Nothing moves the anchor as time passes; only a change of the orbit makes a new one.

**Method** (`spacemod.orbit.PreparedCoast`). The orbit is described once from its periapsis: two directions, the periapsis distance, the eccentricity and 1/a, formed in double-double arithmetic (about 31 digits). The time since periapsis and the period stay double-double. A query adds the elapsed time, an exact integer of microseconds, and removes the nearest whole number of periods in double-double. At most half a period is left, which is solved in `double` from periapsis, where nothing cancels. One path of code serves every conic. A coast with k = |r₀|·|v₀|²/μ above about 10²⁴ is the exception: gravity then changes nothing that a `double` can show, so it is calculated as a straight line, which also serves speeds whose square no `double` can hold. Lengths and times are first scaled by powers of two, which is exact.

**Supported coast.** μ from 1e-2 to 2e20 m³/s²; |r₀| from 10 m to 1.5e13 m; eccentricity at most 10; time scale √(|r₀|³/μ) at least 100 s; not exactly radial. Speed has no limit of its own. `accuracyGuaranteed` is true for every state of a supported coast and false for every state of any other. It depends on the anchor only, never on the time asked for.

**Limits (R2).** Measured from the exact two-body motion of the anchor's doubles, at every instant up to the clock limit of 2^62 µs (about 146,000 years) in either direction, wherever the time scale at |r| is at least 100 s:

- position error at most 0.01 m + 1e-14·max(|r₀|, |r|);
- velocity error at most 1e-5 m/s + 1e-14·max(|v₀|, |v|).

They contain neither the elapsed time nor the number of revolutions. That is about 1 cm for any orbit within 1e9 m of the Earth or the Moon and 1.2 cm at 1 au from the Sun. An escaping craft's limit grows with its distance: 1.4 km after 146,000 years at 30 km/s. `CoastAccuracyTest` compares every kind of path with a 100-digit reference; the worst of 200,000 random cases and a targeted search used 0.19 of the limit. `CoastSmoothnessTest` finds second differences of at most 52 of the 2048 units allowed.

**Failures** have CORE-01's reasons and order. `UNSUPPORTED_MIN_DISTANCE` starts within 1 ms of the exact instant. An unsupported coast can also give `NUMERICAL_FAILURE`, for a state no `double` can hold or more revolutions than double-double can count.

**Limitations.**

- An orbit placed by command as circular is not exactly circular, because its speed is rounded to a `double`. By estimate a low orbit drifts from the ideal circle by up to about 10 m in 146,000 years. This belongs to the saved state and is not an error of the coast.
- The Earth and the Moon still follow one propagation from their epoch. They are by definition where the catalog puts them, so craft about them are unaffected. After 146,000 years they are 82 m and 0.6 m from the exact motion of their elements.
- Rotation angles come from seconds in a `double`: by estimate, a point on the Earth's equator is placed to about 1 mm at 285 years and about half a metre at the clock limit.
- Error that 30-day replacement had already put into a saved state stays there (at most 3 cm after ten years in the low orbits sampled). Nothing is added to it.
- Builds before CORE-14 refuse a universe file whose clock is above 2^53 µs, and change nothing.

## Performance

**`Coast` (CORE-14 R10).** Over 2,048 supported ellipses and hyperbolas: `at` takes 128 ns within 30 days of the anchor and 148 ns 100,000 years from it (limits: 1 µs, and a ratio of 1.5), and making a coast 1.15 µs (limit 5 µs). Measured on 2026-12-25 with `CoastBenchmark -f 2 -wi 3 -i 5`, load average about 2. `CoastCostTest` finds no input, supported or not, for which making a coast and asking it once takes more than 0.2 ms (limit 1 ms for each).

**Threshold (P9).** The baseline is B = 345.9 ns and the regression limit is 1.5 × B = 518.8 ns on the `envelope` workload. The requester measured B on 2026-12-21 as two runs of `-f 5 -wi 5 -i 10 -prof gc`: `envelope` means of 345.857 ± 1.950 and 341.194 ± 0.601 ns, with the propagator code last changed in `a4b01cd`. The machine's load and the time between the runs were not recorded. B is the larger mean (DR-003, finding 10).

**CORE-13.** The double-double finish runs on 100 of the 2000 `envelope` spans. Two redundant evaluations were removed at the same time, and the cost stayed what it was. In short interleaved runs, the fastest iterations read 470 ns before and 473 ns after; on a busier machine they read 511 and 513 ns. The machine was shared, so these compare the two engines and are not a P9 measurement.

**The table below predates ExecPlan Milestones 7–11 and is superseded.**

Reproduce with the standalone benchmark jar and the allocation profiler, on a JDK 21 `java`:

    ./gradlew :core:jmhJar
    java -jar core/build/libs/core-<version>-jmh.jar -prof gc

Results are printed to the console; add `-rf text -rff <file>` to save the table. The benchmark is `core/src/jmh/java/spacemod/orbit/bench/PropagatorBenchmark.java`. Each benchmark runs 3 forks, each with 5 warm-up iterations of 1 s and 10 measured iterations of 1 s, in average-time and sample-time modes, single-threaded.

Its workloads read the same fixture files as the accuracy report (`./gradlew :core:slowTest`, `AccuracyReport`):

- `referenceMix`: the 18 task reference cases, cycled.
- `envelope`: the 2000 envelope cases, cycled.
- `chainedStep`: one 1/20 s step from an evolving circular low-Earth-orbit state.

The reference machine was measured on 2026-12-13:

- Apple M5 Pro (15 cores), 24 GB, macOS 26.6.2.
- Temurin 21.0.13.1+2 (OpenJDK 64-Bit Server VM).
- JVM options as reported by JMH: `-Djava.net.preferIPv4Stack=true -Dfile.encoding=UTF-8` (the first comes from `JAVA_TOOL_OPTIONS` in the measuring environment).

A single-threaded reference-generator job ran on another core during the measurement.

| Workload | Mean (ns/op) | Median (ns) | 99th percentile (ns) |
| --- | --- | --- | --- |
| `referenceMix` | 208 ± 2 | 167 | 417 |
| `envelope` | 390 ± 8 | 250 | 1208 |
| `chainedStep` | 152 ± 1 | 167 | 250 |

Accuracy on the same workloads:

| Workload | Position error (max / median) | Velocity error (max / median) | Energy drift (max) | h drift (max) | Mean iterations |
| --- | --- | --- | --- | --- | --- |
| `referenceMix` | 1.8e-6 m / 8.5e-9 m | 1.5e-9 / 2.2e-12 m/s | 1.6e-16 | 2.4e-16 | 2.9 |
| `envelope` | 12.7 m / 0 m | 1.9e5 / 0 m/s | 9.4e-14 | 6.8e-2 | 5.0 |

The envelope maxima are its ill-conditioned cases. The 12.7 m is on a hyperbola with κ = 55 m, and the 1.9e5 m/s is on an ellipse that completes 2e11 revolutions in the span. Every case of the envelope fixture is within its limits (`EnvelopeSweepTest`); since CORE-13 the worst uses 10% of its state limit and 1% of its drift limit.

**Threshold (ExecPlan D14, P9).** The product ceiling is a mean of 2.5 µs per propagation: 5% of a 50 ms tick spent on 1000 craft. The regression limit is the 518.8 ns stated above (1.5 × B). The 390 ns in the table was measured while another job ran and is not B.

**Cost of `StrictMath` (D5).** A sin + cos + sinh + cosh mix costs 18.0 ± 0.7 ns with `StrictMath` and 13.2 ± 7.7 ns with `Math`. That is about 1.2 ns per call, roughly a dozen calls per propagation, so about 5% of the `envelope` mean. This is well under the 25% that would reopen D5.

## Limitations

- **Two-body model only.** The central body is a point mass with no radius, so surface impact is not detected. There is no thrust, drag, non-spherical gravity or third body.
- **Radial and near-radial spans.** Purely radial trajectories are rejected, and so are spans passing strictly inside 1e-6·|r₀| (or the configured fraction).
- **Supported range.** For `KeplerPropagator`, accuracy is promised only inside the range above and up to 30 days, and is verified on the listed fixtures rather than proven for every input. At ±1 year it is reported but not enforced.
- **Ill-conditioned cases.** Where the problem is ill-conditioned (huge revolution counts, far-out hyperbolas), the answer is only as good as κ allows; see the accuracy targets.
- **Cost of extreme cases.** A call takes about a microsecond for ordinary orbits. A span that ends very close to a deep periapsis takes about a millisecond (D36). Finite inputs far outside the supported range (for example speeds of 1e35 m/s) can spend seconds in the exact near-radial classification.
- **Chained calls.** Chained calls accumulate rounding: about 2e-5 m after a day of 1/20 s steps in low Earth orbit (`ChainedStepTest`). Game code computes a coasting craft from its saved state with `Coast` instead.
- **Cross-platform bit-identity** is expected but has not yet been demonstrated on a second platform.
