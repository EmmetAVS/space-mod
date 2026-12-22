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
- D20: a sub-ulp final correction.
- D21: an anomaly form of g and r for hyperbolic spans that swing through periapsis.
- D23: an increment form of the final state for short spans.
- D24, D31: a restart from periapsis when the span ends at less than a quarter of its starting distance, or when it passes a periapsis and the Lagrange sums cancel by more than 64. The quarter is CORE-11's (it was 1/1000): the cancelling sums made positions at neighbouring microseconds scatter. Results that end at 0.3 of the starting distance or more have the bits they had before. The time and direction of periapsis are formed without cancellation.
- D36: when a span ends so close to a deep periapsis that a few ulps of the periapsis time would move the velocity by more than 1e-6 m/s, the time from periapsis is computed with 40-digit interval arithmetic.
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

The evidence is the fixtures below. Every row meets its limits; that is verified on these fixtures, not proven for the whole range:

- `envelope.csv`: 2000 seeded random cases over the range, 20% within 1e-3 of e = 1;
- every task reference case and its 3-D rotations;
- e ∈ {0.97, 1 ± 1e-3, 1 ± 1e-6, 1} and 30-day spans;
- `near_radial_flyby.csv`: 360 hyperbolic, near-parabolic and elliptic spans with periapsis from 1.0001e-6 to 1e-2 of |r₀|, before, through and well past periapsis;
- `near_parabolic_long.csv`: 120 spans with |e − 1| down to 1e-12 that grow from 10–10⁴ m by up to 1e9;
- `near_radial_boundary.csv`: 2500 spans placed at the near-radial boundary, for classification.

Earlier versions of this document said accuracy was verified for the whole range; the requirements audit (finding C4) showed that near-radial flybys inside the range failed the drift limits. Those spans, and long near-parabolic spans found later by the success checks, are now fixed and covered by the last fixtures above (ExecPlan D31, D34). Random probes of 500,000 further in-range spans trip no success check, but they are not compared with a reference.

Inputs outside the range are still propagated when they are mathematically valid, with `accuracyGuaranteed` false. Durations longer than 30 days are never rejected; errors at ±1 year are reported by `./gradlew :core:slowTest`.

Expected values come from `tools/reference/generate_reference.py`. It runs at 80 significant digits with a different formulation from the engine (classical anomalies, with Barker's equation for parabolas). It is self-checked against the task's published tables and against direct high-precision numerical integration (`mpmath.odefun`).

## Near-radial rule

A span fails with `UNSUPPORTED_MIN_DISTANCE` if, endpoints included, it brings the object strictly closer to the centre than c = `minimumDistanceFraction`·|r₀|; reaching exactly c succeeds. A closer periapsis outside the requested span does not count. Purely radial starts are rejected as `UNSUPPORTED_RADIAL`.

The decision is exact for the represented double inputs, with no tolerance band (P3, ExecPlan D30), and is made before the solve:

1. Whether the periapsis is inside c: a sign test of a polynomial in the inputs, filtered in double interval arithmetic and decided exactly in `BigDecimal` when the filter cannot.
2. If so, whether a periapsis passage window (t_k − τ_c, t_k + τ_c) meets the span, with the anomalies measured from the nearer apse. This is done in double interval arithmetic, escalating to `BigDecimal` intervals of 50 to 3200 digits.

Typical calls never leave the double filter. The slowest call measured, on spans placed within a few ulps of the boundary, took 17 ms; the independent verification measured up to 24 ms on calls at or near the boundary (report R003).

## Determinism

Identical inputs on the same build and runtime give bit-identical results. All transcendental functions come from `StrictMath`, which is specified to return the same fdlibm results on every platform. `Math.fma` and `Math.sqrt` are correctly rounded by specification, and there is no multithreading inside a call. `DeterminismTest` checks repeated and parallel runs and compares a SHA-256 fingerprint of every output bit over the envelope with a committed constant. Bit-identity across platforms is expected from this design but has been verified only on the reference platform.

## Exact-time propagation

Universe time is an integer number of microseconds, and a long duration does not fit a `double`. `spacemod.motion.ExactPropagation.propagate(state, mu, micros)` splits it into the nearest seconds `hi` and a remainder `lo`, runs `KeplerPropagator` over `hi`, and carries the state over `lo` to first order (`r + v·lo`, `v + a·lo`). The split and correction live in `spacemod.orbit.MicrosecondPropagation`, so that `spacemod.flight` and `spacemod.bodies` can use them. `spacemod.motion.HopCoast` holds the one 30-day hop rule; the mod's `CoastingOrbit`, and the body catalog and flight paths through the same split, use these.

With that and the earlier restart, computed positions about the Sun, Earth and Moon, at least half the body's mean radius from its centre, have a second difference over three neighbouring microseconds of at most 2048 ε × distance (ε = 2⁻⁵³). The CORE-11 task spec states the claim and its limits. The constant comes from samples, not a proof; `SmoothnessTest` in `core` repeats them.

## Performance

**Threshold (P9).** The baseline is B = 345.9 ns and the regression limit is 1.5 × B = 518.8 ns on the `envelope` workload. The requester measured B on 2026-12-21 as two runs of `-f 5 -wi 5 -i 10 -prof gc`: `envelope` means of 345.857 ± 1.950 and 341.194 ± 0.601 ns, with the propagator code last changed in `a4b01cd`. The machine's load and the time between the runs were not recorded. B is the larger mean (DR-003, finding 10).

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

The envelope maxima are its ill-conditioned cases. The 12.7 m is on a hyperbola with κ = 55 m, and the 1.9e5 m/s is on an ellipse that completes 2e11 revolutions in the span. Every case of the envelope fixture is within its limits (`EnvelopeSweepTest`); after Milestone 10 the worst uses 20% of its state limit and 1% of its drift limit.

**Threshold (ExecPlan D14, P9).** The product ceiling is a mean of 2.5 µs per propagation: 5% of a 50 ms tick spent on 1000 craft. The regression threshold is 1.5 × B, with B measured by the requester as described above; it is not yet set. The 390 ns in the table was measured while another job ran and is not B.

**Cost of `StrictMath` (D5).** A sin + cos + sinh + cosh mix costs 18.0 ± 0.7 ns with `StrictMath` and 13.2 ± 7.7 ns with `Math`. That is about 1.2 ns per call, roughly a dozen calls per propagation, so about 5% of the `envelope` mean. This is well under the 25% that would reopen D5.

## Limitations

- **Two-body model only.** The central body is a point mass with no radius, so surface impact is not detected. There is no thrust, drag, non-spherical gravity or third body.
- **Radial and near-radial spans.** Purely radial trajectories are rejected, and so are spans passing strictly inside 1e-6·|r₀| (or the configured fraction).
- **Supported range.** Accuracy is promised only inside the range above and up to 30 days, and is verified on the listed fixtures rather than proven for every input. At ±1 year it is reported but not enforced.
- **Ill-conditioned cases.** Where the problem is ill-conditioned (huge revolution counts, far-out hyperbolas), the answer is only as good as κ allows; see the accuracy targets.
- **Cost of extreme cases.** A call takes about a microsecond for ordinary orbits. A span that ends very close to a deep periapsis takes about a millisecond (D36). Finite inputs far outside the supported range (for example speeds of 1e35 m/s) can spend seconds in the exact near-radial classification.
- **Chained calls.** Chained calls accumulate rounding: about 2e-5 m after a day of 1/20 s steps in low Earth orbit (`ChainedStepTest`). Game code should propagate inactive craft from a saved epoch state ("anchor to epochs") rather than chain calls indefinitely.
- **Cross-platform bit-identity** is expected but has not yet been demonstrated on a second platform.
