# Orbit engine (`core`)

Roadmap node: CORE-01 (status in `docs/roadmap.md`). Implemented by ExecPlan 001 (`docs/exec-plans/active/001-orbital-simulator.md`) for Task 001 (`docs/tasks/001-orbital-simulator.md`). The method choice is recorded in `docs/decisions/CORE-01-orbital-propagation-method.md`.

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

- `INVALID_INPUT`: a non-finite value, μ ≤ 0, a zero position, or magnitudes that overflow.
- `UNSUPPORTED_RADIAL`: r × v = 0, including zero velocity.
- `UNSUPPORTED_MIN_DISTANCE`: see the near-radial rule below.
- `SOLVER_NOT_CONVERGED`: the solver did not converge within its iteration limit.
- `NUMERICAL_FAILURE`: overflow, or a failed self-check.

`KeplerPropagator` is immutable and thread-safe. `SolverSettings` controls three parameters:

- `maxIterations`, default 64.
- `relativeTolerance`, default 2⁻⁵¹ ≈ 4.4e-16.
- `minimumDistanceFraction`, default 1e-6.

`Diagnostics` reports:

- the algorithm and settings used;
- the solver iterations and bisections;
- the whole revolutions removed before solving;
- the conic type;
- the Kepler-equation residual (s) and the Lagrange-identity residual |fġ − ḟg − 1|;
- the energy and angular momentum at the start and end, and their drifts;
- the minimum distance reached during the span.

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
- D24: a restart from periapsis when the span ends much closer to the centre than it started.

## Accuracy targets and their justification

The targets are the task's provisional targets, confirmed or revised with recorded reasoning (ExecPlan D6, D7, D15, D16).

- **Position error:** at most P_lim + 1e-14·R + 8·κ_r, where R = max(|r₀|, |r_ref|). For ellipses P_lim = 0.01 m × clamp(N, 1, 100), with N the duration in periods; for parabolas and hyperbolas P_lim = 0.01 m at every duration up to 30 days. This gives 0.01 m at one period and 1 m at 100 periods, growing linearly between them because the error of an analytical propagator is a phase error proportional to elapsed time.
- **Velocity error:** the same form with V_lim = 1e-5 m/s × the same factor, + 1e-14·V + 8·κ_v.
- **Energy drift:** |E_f − E₀| / (μ / min(|r₀|, |r_f|)) ≤ 1e-10 (D6). The task's denominator μ/|r₀| is used whenever |r_f| ≥ |r₀|, which covers every analytical reference case. Near a deep periapsis the scale of the potential energy at the closer endpoint is used instead, because a perfectly rounded state there already exceeds 1e-10 under μ/|r₀|.
- **Angular-momentum drift:** |h_f − h₀| / |h₀| ≤ 1e-10 + 1e-14·|r_ref|·|v_ref|/|h₀| (D15). The added term is the rounding floor of the output state itself: far out on a hyperbola |r||v|/|h| reaches 1e12.
- **The relative term 1e-14·R:** about 90 unit roundoffs. It matters only at large distances: at 100 AU adjacent doubles are 0.002 m apart.
- **The conditioning allowance κ (D16):** the largest change in the exact answer when any single input moves by one ulp, computed for every test case by the reference generator. No double-precision implementation can guarantee better than κ. It is negligible for all task reference cases. It matters for ellipses that complete 10⁴–10¹¹ revolutions within the span (metre-scale orbits around heavy bodies) and for far-out or near-parabolic hyperbolas.

All targets apply equally to negative durations and to eccentricities near 1.

## Validated envelope

Accuracy is verified for:

- μ from 1e-2 to 2e20 m³/s²;
- |r₀| from 10 m to 1.5e13 m (100 AU);
- eccentricity 0–10, with 20% of random cases within 1e-3 of e = 1;
- |Δt| up to 30 days, in both directions.

The evidence is 2000 seeded random cases in `core/src/test/resources/reference/envelope.csv`, plus every task reference case, their 3-D rotations, e ∈ {0.97, 1 ± 1e-3, 1 ± 1e-6, 1} including an exactly parabolic state, and 30-day spans. Inputs outside the envelope are still propagated when they are mathematically valid. Durations longer than 30 days are never rejected; errors at ±1 year are reported by `./gradlew :core:slowTest`.

Expected values come from `tools/reference/generate_reference.py`. It runs at 80 significant digits with a different formulation from the engine (classical anomalies, with Barker's equation for parabolas). It is self-checked against the task's published tables and against direct high-precision numerical integration (`mpmath.odefun`).

## Near-radial rule

A span fails with `UNSUPPORTED_MIN_DISTANCE` if, endpoints included, it brings the object closer to the centre than `minimumDistanceFraction`·|r₀|. A closer periapsis outside the requested span does not count. The engine finds the periapsis passage time in closed form (continuous across e = 1). It then checks whether a passage, or for ellipses any passage t_p + kP, falls inside the closed span. Purely radial starts are rejected as `UNSUPPORTED_RADIAL`.

## Determinism

Identical inputs on the same build and runtime give bit-identical results. All transcendental functions come from `StrictMath`, which is specified to return the same fdlibm results on every platform. `Math.fma` and `Math.sqrt` are correctly rounded by specification, and there is no multithreading inside a call. `DeterminismTest` checks repeated and parallel runs and compares a SHA-256 fingerprint of every output bit over the envelope with a committed constant. Bit-identity across platforms is expected from this design but has been verified only on the reference platform.

## Performance

Reproduce with:

    ./gradlew :core:jmh

Results go to `core/build/results/jmh/results.txt`. The benchmark is `core/src/jmh/java/spacemod/orbit/bench/PropagatorBenchmark.java`. Each benchmark runs 3 forks, each with 5 warm-up iterations of 1 s and 10 measured iterations of 1 s, in average-time and sample-time modes, single-threaded.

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

The envelope maxima are its ill-conditioned cases. The 12.7 m is on a hyperbola with κ = 55 m, and the 1.9e5 m/s is on an ellipse that completes 2e11 revolutions in the span. Every envelope case is within its limits; the worst uses 21% of its state limit and 61% of its drift limit (`EnvelopeSweepTest`).

**Threshold (ExecPlan D14).** The product ceiling is a mean of 2.5 µs per propagation: 5% of a 50 ms tick spent on 1000 craft. The measured `envelope` baseline B = 390 ns is 6.4× below it. The regression threshold is 1.5 × B = **585 ns** mean on `envelope` under the settings above.

**Cost of `StrictMath` (D5).** A sin + cos + sinh + cosh mix costs 18.0 ± 0.7 ns with `StrictMath` and 13.2 ± 7.7 ns with `Math`. That is about 1.2 ns per call, roughly a dozen calls per propagation, so about 5% of the `envelope` mean. This is well under the 25% that would reopen D5.

## Limitations

- **Two-body model only.** The central body is a point mass with no radius, so surface impact is not detected. There is no thrust, drag, non-spherical gravity or third body.
- **Radial and near-radial spans.** Purely radial trajectories are rejected, and so are spans passing inside 1e-6·|r₀|.
- **Verified envelope.** Accuracy is verified only inside the envelope above and up to 30 days. At ±1 year it is reported but not enforced.
- **Ill-conditioned cases.** Where the problem is ill-conditioned (huge revolution counts, far-out hyperbolas), the answer is only as good as κ allows; see the accuracy targets.
- **Chained calls.** Chained calls accumulate rounding: about 2e-5 m after a day of 1/20 s steps in low Earth orbit (`ChainedStepTest`). Game code should propagate inactive craft from a saved epoch state ("anchor to epochs") rather than chain calls indefinitely.
- **Cross-platform bit-identity** is expected but has not yet been demonstrated on a second platform.
