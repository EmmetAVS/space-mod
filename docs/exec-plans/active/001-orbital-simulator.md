# Build a headless, deterministic two-body orbit propagator (Task 001)

Roadmap node: CORE-01 (status in `docs/roadmap.md`).

Contract revision: b8754eddff35c9e1721250a4cdd5c6d5419f2cbf

The binding requirements are `docs/tasks/001-orbital-simulator.md` as of that commit on `main`. Where this plan restates them differently, the spec wins.

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root. Read `PLANS.md` before you change this file.


## Purpose / Big Picture

After this work, anyone with a JDK 21 can clone the repository and run one Gradle command, with no Minecraft or mod code involved. Given a spacecraft's position and velocity, the gravitational parameter of a planet or star, and a time span that may be positive, zero or negative, the engine returns where the craft will be and how fast it will be moving. It also returns diagnostics that let a reviewer check the answer without reading the code. It handles circular, elliptical, parabolic and hyperbolic paths, including those whose eccentricity is very close to 1. It refuses explicitly any input it cannot answer correctly. It returns bit-identical answers every time on the same build and runtime.

To see it working, run from the repository root:

    ./gradlew -q :core:run --args="--mu 3.986004418e14 --r 7000000,0,0 --v 0,7546.053290107542,0 --dt 5828.516637686015"

This prints one line of JSON. It reports status `SUCCESS`, a position within a centimetre of `(7000000, 0, 0)` (one full circular orbit), and the energy and angular-momentum diagnostics. `./gradlew :core:test` runs the verification suite headlessly.

This propagator is the orbital core of the mod (`docs/vision.md`; CORE-01 in `docs/roadmap.md`). Later work, such as on-rails time warp for inactive craft, patched-conic trajectory planning and drift steps inside future numerical integrators, builds on this propagator.


## Progress

- [x] (2026-12-13) Research and planning: read the task, vision, architecture and PLANS.md; surveyed methods; measured the rounding floor near the minimum distance; recorded decisions D1–D14.
- [x] (2026-12-13) Plan saved to `docs/exec-plans/active/001-orbital-simulator.md` for review; implementation not started.
- [x] (2026-12-13) Milestone 0: Gradle 9.9.4 wrapper (SHA-256 pinned), `core` project, smoke test passing. Committed.
- [x] (2026-12-13) Milestone 1: reference generator (`tools/reference/`, mpmath 1.4.1 pinned) with seven fixtures (spec, rotated, near-one, long, envelope, near-radial, chained), κ columns (D16), and self-checks against the task tables and `odefun` (D17), which pass (see Surprises & Discoveries).
- [x] (2026-12-13) Milestone 2: RK4 and velocity Verlet spike (`core/src/test/java/spacemod/orbit/baseline/`); evidence in Surprises & Discoveries; D1 confirmed.
- [x] (2026-12-13) Milestone 3: production propagator with validation, near-radial rule and the numerical refinements D18, D20, D21, D23 and D24 (D19 tried and reverted). SmokeTest removed.
- [x] (2026-12-13) Milestone 4: full verification suite: 304 fast tests in 12 classes, all passing. The slow reports (±1 year, 30-day chained) and the comparison test also pass. Determinism fingerprint recorded.
- [x] (2026-12-13) Milestone 5: JMH baseline (`envelope` 390 ns mean), D14 threshold set to 585 ns, and `AccuracyReport` on the same workloads. Figures are in `docs/orbit-engine.md`, Performance.
- [x] (2026-12-13) Milestone 6: CLI (`./gradlew :core:run`); `docs/orbit-engine.md`; decision record `docs/decisions/CORE-01-orbital-propagation-method.md`; architecture §4 sentence. Per D26 the task spec was not edited.
- [x] (2026-12-13) Independent acceptance suite run by the implementer without reading it: test 3711/3713 (failing: `InvalidInputTest.nearRadialCrossingRegression`, `nearRadialCrossingFuzz`), performanceTest 1/1.
- [x] (2026-12-13) Requirements-drift audit (`docs/decisions/CORE-01-requirements-audit.md`): corrections C1–C4 required. Requester approved P1–P9 and F1 (`docs/decisions/CORE-01-requirements-decisions.md`); the task spec now has no pending items.
- [x] (2026-12-13) Milestone 7: contract and API corrections (P4, P5, P6, P8). Settings floor, `accuracyGuaranteed` (also in the CLI JSON), scaled norms, `NUMERICAL_FAILURE` for unrepresentable quantities, exact radial test. New `ContractTest`; the two overflow rows moved out of `InvalidInputTest`. 320 tests pass; determinism fingerprint unchanged.
- [x] (2026-12-13) Milestone 8: exact near-radial classification before the solve (P3, P8; fixes C1 and C2). `NearRadialClassifier` agrees with an independent 80-digit classification on all 2500 rows of the new fixture `near_radial_boundary.csv` (`tools/reference/near_radial_boundary.py`, including 535 outer-half elliptic starts) and on 6000 scratch rows, with no undecided case.
  - C1 probe: all 13,565 deep crossings (`r_p/|r₀|` from 1e-8 down to 1e-17) now return `UNSUPPORTED_MIN_DISTANCE`, where 645 previously returned `NUMERICAL_FAILURE`.
  - The 400,000-case wide probe has no call over 100 ms; 64,112 reached stage 2 and none needed the `BigDecimal` fallback.
  - 325 tests pass, and the determinism fingerprint is unchanged.
  - C3 is unchanged, as expected (Milestone 9).
- [x] (2026-12-13) Milestone 9: near-radial flyby accuracy (C3). D31 implemented with the trigger at a Lagrange cancellation factor of 64 (measured below); D33's reference-based allowances with the F1 term were brought forward from Milestone 11, because M9's acceptance needs them. New fixture `near_radial_flyby.csv` (360 rows: hyperbolic, near-parabolic and elliptic, `r_p/|r₀|` from 1.0001e-6 to 1e-2, ending before, just after and well past periapsis, both directions).
  - All 360 rows meet the spec targets. The worst fractions of the limit used are 0.15 for state and 0.25 for drifts. With D31 disabled, 22 rows fail, with energy drift up to 300× its limit.
  - The C3 probe (8,220 spans) is now entirely within the spec's conservation limits: worst energy drift 2.2e-9 against limits that include F1, worst angular-momentum drift 0.90 of its limit. Before, these were 3.9e-4 and 4e4×.
  - 326 tests pass, and the determinism fingerprint is unchanged.
- [x] (2026-12-14) Milestone 10: success postconditions and runtime checks (P7, D32), and the final-state corrections they exposed (D34).
  - The checks found a pre-existing defect: in-range near-parabolic spans that grow from a small |r₀| drifted in angular momentum by up to 327× the approved limit. D34 fixes it.
  - New fixture `near_parabolic_long.csv` (120 rows): all meet the spec targets; on the M9 engine 45 fail, with angular-momentum drift up to 134× its limit.
  - Measured check ratios (anomaly checks raw, i.e. before the margin of 1024): fixtures worst 9.0 for radius, 2.6 for radial velocity, 2.2 for Kepler residual. Random populations (192,872 general, 100,144 near-radial, 200,000 near-parabolic in-range spans): worst 6.3, 2.9 and 30.3; no check fires. The margin over the worst measurement is 34×, and `SuccessChecksTest` requires every fixture to stay 16× inside every check.
  - 330 tests pass. The determinism fingerprint was re-recorded (D34).
- [x] (2026-12-14) Milestone 11: reference-based test allowances (P2, F1; done in Milestone 9), the D33 conditioning report (`ConditioningReport`, slow tag), documentation corrections (C4) in `docs/orbit-engine.md` and the method decision record, determinism fingerprint (re-recorded in Milestone 10, D34), provisional benchmark, and full suites.
  - `:core:test` (330), `:core:slowTest` (4 reports) and `:core:comparisonTest` all pass.
  - Provisional JMH (busy machine): `envelope` 710 ± 24 ns. In a same-conditions comparison the work since M7 costs about 20%.
  - The full reference regeneration (2026-12-14, 99 minutes on a busy machine) reproduces every committed fixture byte for byte, and its self-checks pass: `self-check: spec tables OK (8 rows, worst 1.13e-08 m, 2.79e-12 m/s), odefun cross-check OK (30 rows, worst relative 8.13e-42)`.
- [x] (2026-12-14) Merged `main` into the node branch (D35) and submitted candidate C1.
- [x] (2026-12-14) Verification report R001 (C1 failed: 829 cases, five defects). Fixed all five (D36), added `VerificationR001Test`, and submitted candidate C2.
- [x] (2026-12-14) Verification report R002: C2 passes the disclosed suite v1 apart from one suite defect; not a final evaluation. The verifier has since frozen suite v2 for that defect.
- [x] (2026-12-14) The current `main` is merged into the node branch (the merge that conflicted was made outside the implementer sandbox). Engine and build files are identical to C2; all three test tasks were rerun on the merged head (337 fast, 4 slow, 1 comparison, all passing) and candidate C3 submitted.
- [x] (2026-12-14) Verification report R003: C3 passes suite v2 and the held-out set; verdict `incomplete` only for the JMH measurement (A10).
- [x] (2026-12-14) PLAT-02 reached `main` with build changes, which made C3 stale. Merged `main` (run by the requester), made the benchmark instructions in `docs/orbit-engine.md` match the spec (standalone jar, `-prof gc`), and submitted candidate C4.
- [ ] Verifier: run the final evaluation of C4. Requester: record the idle-machine JMH baseline (P9) and accept.
- [ ] After acceptance: move this file to `docs/exec-plans/completed/`.


## Surprises & Discoveries

- Observation: under the task's own energy metric, the provisional minimum-distance fraction 1e-6 and the energy-drift limit 1e-10 conflict. A state that sits at 1e-6·|r₀| near periapsis, with each coordinate perturbed by up to half a unit in the last place (a "ulp", the gap between adjacent doubles), already shows an energy error of about 1.4e-10 on average and 4.9e-10 at worst, when divided by μ/|r₀|. No implementation can do better than the rounding of its own output. Repeating the measurement at other fractions gave 1e-4: worst 4.3e-12; 1e-5: worst 5.6e-11; 1e-7: worst 4.4e-9. The floor scales as about 5e-16 / f.
  Evidence: a planning-time Python experiment. It took 3000 random directions at r = f·7e6 m with near-escape speed and perturbed the state by one rounding. It computed the energy difference exactly with `fractions.Fraction` and printed `1e-06 worst=4.88e-10 mean=1.41e-10`. Resolved by D6.
- Observation: the circular-orbit inputs in the task document are self-consistent in double precision: sqrt(μ/7e6) = 7546.053290107542 and 2π·sqrt(7e6³/μ) = 5828.516637686015.
  Evidence: the same experiment printed `7546.053290107542 5828.516637686015`.
- Observation: the first envelope sweep failed 27 cases on position or velocity and 134 on angular-momentum drift. The angular-momentum failures are a rounding floor: even the exactly rounded 80-digit reference state fails, by up to 5e-3, because far out on a hyperbola |r_f||v_f|/|h| reaches 1e12. The position/velocity failures are ill-conditioned problems: 18 ellipses with 1e4 to 3e11 revolutions in the span (|r₀| of tens of metres around heavy bodies) and 9 far-out or near-parabolic hyperbolas. For all 27, moving one input by one ulp moves the exact answer by about the limit or more.
  Evidence: `rounded REFERENCE states exceeding h-drift 1e-10: 134 worst 5.09e-03`; `env0001 N=1.25e+06 1-ulp input sensitivity: pos 2.587e-03 m, vel 4.003e-02 m/s` (engine 2.7e-2 m/s); `env1464 HYPERBOLIC 1-ulp input sensitivity: pos 5.503e+01 m` (engine 12.7 m). Resolved by the user's decisions D15 and D16.
- Observation: three far-out hyperbolas (env0132, env0926, env1444) were 40–100× worse than their one-ulp sensitivity, about 135 ulps of |r_f|. Two causes. First, the Stumpff functions were evaluated at a rounded z = αχ² and s = √|z|; cosh and sinh multiply the relative rounding of s by s ≈ ln(|r_f|/|r₀|) ≈ 26. Second, g = (r₀U1 + σ₀U2)/√μ cancels for these trajectories. D18 and D19 fixed most of it. env0132 went from 3.38 m to within limits and env1444 from 0.064 m to within limits. env0926 went from 3.70 m to 2.83 m. D19 was then reverted (see D19) and replaced by D21, which brought env0926 to 0.36 m, about 6κ.
  Evidence: EnvelopeSweepTest output before and after (`env0926 ... position error 3.6952464317561082 m` → `2.8296892255654593 m` → `0.36 m`).
- Observation (Milestone 2): fixed-step integrators are far from competitive. Rounding makes RK4's error rise again past about 1e4 steps per orbit, and near e = 1 both integrators fail by kilometres or more.
  Evidence: `./gradlew :core:comparisonTest` (`NumericalBaselineComparison`), position error against the analytical result:

  | Case | Method | Steps per orbit | Position error | Force evaluations (time) |
  | --- | --- | --- | --- | --- |
  | circular, 1 period | RK4 | 1,000 | 1.6e-3 m | 4,000 |
  | circular, 1 period | RK4 | 10,000 | 2.5e-7 m | 40,000 |
  | circular, 100 periods | RK4 | 10,000 | 9.0e-5 m | 4,000,000 (43–51 ms) |
  | circular, 100 periods | RK4 | 100,000 | 2.4e-4 m | 40,000,000 |
  | circular, 100 periods | Verlet | 100,000 | 5.8 m | 10,000,001 (147 ms) |
  | e = 0.5, 100 periods | RK4 | 100,000 | 1.3e-3 m | 40,000,000 (240 ms) |
  | e = 0.97, 1 period | RK4 | 100,000 | 228 m | 400,000 |
  | e = 0.97, 1 period | Verlet | 100,000 | 1.7e7 m | 100,001 |

  A single Kepler call took 0.014–0.7 ms cold in the same run (about 0.2–0.4 µs warmed up; see Milestone 5). This confirms D1.
- Observation: chained 1/20 s steps first drifted quadratically: 0.17 m after one day in the circular case, against D13's limit of 0.148 m. A drift that systematic is a bias, not a random walk. The cause was f and ġ rounding to doubles next to 1 in the same direction on every call. Fixed by D23: 2.2e-5 m after one day, 2.8e-3 m after 30 days.
  Evidence: `ChainedStepTest` before (`circular_1d: position error 0.17402360865787306 m > 0.148238852804534`) and after (`1728000 steps … 2.189e-05`); `ChainedStepSlowTest` for 7 and 30 days.
- Observation: at the near-radial boundary (periapsis 7.07 m from a start 7e6 m out) the energy drift was 3.9e-10, above D6's 1e-10 even under the closer-endpoint normalisation. The cause is r = f·r₀ + g·v₀ cancelling by 1e6 at periapsis, which leaves a 1e-9 m error that is not along the orbit. Fixed by D24: 2.0e-16.
  Evidence: `NearRadialBoundaryTest` output (`nr_f1.01e-6_at: energy drift 3.8951270549779076E-10 > 1.0E-10` before; `energy drift D6 2.019e-16` after).
- Observation: mpmath's `odefun` agrees with the analytic reference to about 1e-42, but costs about 85 s per 600 s of low-Earth-orbit flight at 40 digits (514 s for 3600 s). Thirty rows with spans up to 1 day would take hours. Resolved by D17.
  Evidence: `600.0 s span: 85.5 s wall, rel diff 6.68e-42`.
- Observation: the reference generator's self-checks pass for the committed generator. The task tables match within 1.13e-8 m and 2.79e-12 m/s, against tolerances of 1e-6 m and 1e-9 m/s. All 30 `odefun` arcs agree to a worst relative difference of 8.1e-42. Circular and elliptic orbits return to their start within 7.7e-9 m after 1 period and 5.2e-6 m after 100 periods. The run took 64 minutes because the `odefun` checks ran sequentially (see the sandbox note below).
  Evidence: `self-check: spec tables OK (8 rows, worst 1.13e-08 m, 2.79e-12 m/s), odefun cross-check OK (30 rows, worst relative 8.13e-42)`; `wrote 18 spec, 18 rotated, 112 near-one, 12 long, 2000 envelope (0 redraws), 9 near-radial, 12 chained rows`.
- Observation: the sandbox in which this plan was implemented blocks local socket binding (Gradle's file-lock service needs it) and does not pass `HTTPS_PROXY` to Java. The user enabled local binding; Gradle was then run with JVM proxy flags and `--no-daemon`. Neither affects the repository. Gradle distributions now redirect from services.gradle.org to github.com. The JMH plugin resolves from repo.maven.apache.org, and the JVM's default temporary directory is not writable in the sandbox (so `-Djava.io.tmpdir=$TMPDIR` was added to the JVM flags). Python's `ProcessPoolExecutor` cannot create semaphores there, so the generator falls back to running the `odefun` checks sequentially.
- Observation: no JDK is on `PATH`, and `/usr/libexec/java_home` fails, but Temurin 21.0.13.1 is installed at `/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home`. The environment sets `JAVA_TOOL_OPTIONS=-Djava.net.preferIPv4Stack=true`. No Gradle is installed. Python 3.15.2 is available, without mpmath.
- (Milestone 8, 2026-12-13) The planned way to locate the nearest periapsis, a root of the start-based `σ(χ) = σ₀U0 + (1 − αr₀)U1`, cannot be certified in double precision for deep near-radial hyperbolas. Its two terms reach about 1e16 and cancel to zero, so the sign is uncertain for any `χ` near the root. Every such case went to the `BigDecimal` fallback, which needed 800+ digits: 1–2 s per call, and over 10 minutes for the C1 probe. Measuring from periapsis instead (radius equation `r_p + e·U2(Δ) = |r₀|`, times `(r_pU1 + U3)/√μ`) has no cancellation. On the 13,565-case C1 population, 3 cases (0.02%) needed the fallback, the slowest at 51 ms.
  Evidence: on 6000 spans placed within ±4 ulps of the window edge or of `r_p = c` (80-digit reference), there were 0 mismatches and 0 undecided cases. About 25% used the fallback, as expected that close to the boundary; the slowest took 16 ms.
- (Milestone 8, 2026-12-13) The first stage-2 design hung on a nearly-at-rest fall (`|v₀| ≈ 6e-9 m/s` at 3e13 m). Its start lies near apoapsis, where the anomaly from periapsis approaches half a period and `U2` stops increasing. The bracket was refused at every precision, and the `BigDecimal` path took minutes. Starts in the outer half of an ellipse (`1 − α|r₀| < 0`, certified) are now measured from apoapsis (`|r₀| + e·U2(Δ) = r_a`, time `(r_aU1 + U3)/√μ`), and the bracket-widening loop is bounded by the working precision.
- (Milestone 8, 2026-12-13) The audit's wide probe reports "grossly inconsistent" successes (angular-momentum drift above an absolute `1e-3`): 330 inside its μ/|r₀|/Δt envelope, before and after Milestones 7–8. The probe's envelope ignores eccentricity. Inside the real supported range (`accuracyGuaranteed`), 10 cases remain, all far-out hyperbolas starting 10–50 m from a massive body. Measured against their approved limits, the worst uses 12% of the angular-momentum limit and 5e-5 of the energy limit, so they are not defects. The 16,892 out-of-range cases are for Milestone 10's postconditions.
- (Milestone 9, 2026-12-13) A sampling bug in the new flyby generator, not the engine, made the reference run look slow. Its elliptic group drew `1 − e ≥ 2·r_p/|r₀|`, which always puts `|r₀|` beyond apoapsis, so every draw was rejected and the loop never ended. The range is now `1 − e < 1.9·r_p/|r₀|/(1 + r_p/|r₀|)`, and the loop raises an error after 100 attempts per row. The fixture generates in 4 s.
- (Milestone 10, 2026-12-14) The success checks exposed a pre-existing defect that no fixture covered: near-parabolic spans (|e − 1| down to 1e-12) from |r₀| of 10–10⁴ m at μ up to 2e20, which grow by up to 1e9 over the span. Position and velocity were within limits, but angular momentum drifted by up to 327× its approved limit. The pre-M7 engine and the M9 engine with the restart disabled give identical results.
  - Evidence: 40 sampled failures scored against the 80-digit reference (scratch probe), and the 120-row fixture `near_parabolic_long.csv`.
  - The two causes were the cancellation in `ġ = 1 − U2/r` when `r ≈ U2`, and the non-along-track rounding of the Cartesian Lagrange sums. D34 fixes both.
- (Milestone 10, 2026-12-14) The radial-velocity check first reported 231 false alarms per 200,000 near-parabolic spans. Evaluating `σ(χ)` exactly at the engine's own α and χ showed the formula was accurate to about u, while the state's radial velocity was off by up to 4.6e-12 relative. The check was right, and the cause was the cancelled ġ above.
- (R001, 2026-12-14) The D3 velocity errors came from the rounding of t_p alone: with the time from periapsis taken at 40 digits, the six disclosed states match the report's 80-digit values to the last digit or two. A sweep of 3000 near-radial spans ending around periapsis (80-digit references from the generator) gave 108 velocity and 1 position violations on C1 and none after the fix; the worst fraction of the velocity limit fell from 2.30 to 0.55. The mean call time on that extreme population rose from 17 µs to 760 µs. On the envelope fixture 1 of 2000 calls took over 100 µs.
- (R001, 2026-12-14) Finite inputs far outside the range (speeds around 1e35 m/s with tiny μ, or magnitudes near 1e200) spend 1 s to over 5 s in the exact near-radial classification. C1 behaves the same, so this is not new; the contract sets no time limit there. Not changed.


## Decision Log

- D1. Decision: propagate with the analytical two-body solution in universal variables. That is, solve the universal form of Kepler's equation for the universal anomaly χ, then form the Lagrange f and g coefficients. Do not use step-by-step numerical integration.
  Rationale: the task's physics is the pure Kepler problem, which has an exact closed-form solution. The universal-variable formulation (Stumpff 1959; Goodyear 1965, Astronomical Journal 70:189; Battin 1987, chapter 4; Vallado 2013, algorithm 8) uses one set of equations for circles, ellipses, parabolas and hyperbolas. It has no singularity at eccentricity 0, at inclination 0 or at eccentricity 1, which is exactly what the "same targets near e = 1" and "parabolic if robust" requirements need. Its cost does not depend on the duration: one call takes a handful of solver iterations whether the span is 1 s or 30 days. Its rounding error does not accumulate with time, beyond the phase error that comes from the period's own rounding (about 1e-16 relative per revolution; under 1e-4 m after a year in low Earth orbit). Numerical integrators have truncation error that grows with time. Even the best of them, at machine precision, still show Brouwer's law: rounding makes energy error grow as about t^½ and along-track position error as about t^(3/2) (Brouwer 1937, Astronomical Journal 46:149; demonstrated for the 15th-order IAS15 integrator by Rein & Spiegel 2015, MNRAS 446:1424). Fixed-step RK4 also drifts in energy without bound. Symplectic leapfrog keeps energy bounded but its along-track (phase) error grows linearly (Hairer, Lubich & Wanner 2006, Geometric Numerical Integration). Both need very small steps near periapsis when e is close to 1, unless the equations are regularized. Milestone 2 measures this rather than assuming it. The method also suits the long-term plan: the vision needs on-rails propagation of inactive craft under time warp and patched conics (`docs/architecture.md` §4). Modern symplectic N-body schemes (Wisdom & Holman 1991, Astronomical Journal 102:1528; WHFast, Rein & Tamayo 2015, MNRAS 452:376) and Encke's method use exactly this Kepler step as their "drift", so the component stays reusable when thrust or perturbations arrive.
  Date/Author: 2026-12-13, planning.
- D2. Decision: evaluate the f and g coefficients with Battin's universal functions U0…U3. Write `g = (r₀·U1 + σ₀·U2)/√μ` and `ġ = 1 − U2/r`; do not use the textbook `g = Δt − U3/√μ`. Evaluate the Stumpff function c2 by the half-angle form `c2 = ½·(sin(x/2)/(x/2))²` (with sinh for negative z). Evaluate c1, c2 and c3 by a fixed-length Taylor series when |z| < 1.
  Rationale: the textbook forms subtract two nearly equal numbers. For example, `1 − cos x` for small x, and `Δt − U3/√μ` near a full period. Each subtraction loses digits. The forms above have no such cancellation. Wisdom & Hernandez (2015, MNRAS 453:3015) show that careful universal-variable evaluation achieves accuracy near machine precision and is faster than truncated-series approaches. A fixed series length keeps the work identical on every call, which helps determinism.
- D3. Decision: solve the universal Kepler equation with the Laguerre–Conway iteration (order n = 5), safeguarded by a bracket and bisection. The equation is F(χ) = r₀U1 + σ₀U2 + U3 − √μ·Δt = 0.
  Rationale: F is strictly increasing, because dF/dχ = r(χ) > 0. A bracket [lo, hi] around the root can therefore always be kept, and bisection inside it can never fail. Laguerre's method uses F, F′ = r and F″ = σ (the scaled radial velocity), all of which come free from the U functions. It converges from poor starting guesses where Newton's method can overshoot (Conway 1986, Celestial Mechanics 39:199–211). The bracket turns "usually converges" into "always converges or reports failure".
- D4. Decision: for elliptical orbits, reduce the duration modulo the period before solving: k = rint(Δt/P), Δt′ = fma(−k, P, Δt). Report k as `revolutionsSkipped`.
  Rationale: this keeps χ and z small, so the series and trigonometric evaluations stay accurate for durations of a year or more. `Math.fma` computes k·P − Δt with a single rounding. The rounding left in P itself produces a phase error of about 1e-16 × revolutions × 2π × a, under 1e-4 m after 1 year in low Earth orbit.
- D5. Decision: compute transcendental functions (sin, cos, sinh, cosh, atan2, asinh) with `java.lang.StrictMath`, never `java.lang.Math`. `Math.fma` and `Math.sqrt` are allowed. Use no multithreading inside a call.
  Rationale: since JDK 17 (JEP 306), all Java floating-point arithmetic is strict IEEE 754. `Math`'s transcendental functions may still differ by an ulp between JVM builds and processors, because the JIT may use platform intrinsics. `StrictMath` is specified to return the fdlibm results exactly on every platform. `fma` and `sqrt` are correctly rounded by specification. The task only demands determinism within one environment. Determinism across platforms comes almost free, though, and a future multiplayer server and client may need it (architecture §9). Milestone 5 measures the cost. If StrictMath costs more than 25% in throughput, revisit this decision with the numbers.
- D6. Decision (made by the user during planning): keep the minimum-distance fraction at 1e-6. Define energy drift as |E_f − E₀| / (μ / min(|r₀|, |r_f|)), not as |E_f − E₀| / (μ/|r₀|).
  Rationale: see the first Surprises entry. With μ/|r₀| as the denominator, a perfectly rounded output lying near 1e-6·|r₀| would already exceed 1e-10. The new denominator is the scale of the potential energy at whichever endpoint is closer to the centre, which is where the rounding floor lives. It equals the task's definition whenever |r_f| ≥ |r₀|, which includes every analytical reference case in the task document (each starts at periapsis or on a circle). It still avoids dividing by the energy itself, which the task rightly rejects near e = 1.
- D7. Decision: accuracy limits (resolving the provisional targets and the open question about ranges). Position error must be at most P_lim + 1e-14·R. Velocity error must be at most V_lim + 1e-14·V. Here R = max(|r₀|, |r_ref|) and V = max(|v₀|, |v_ref|). For elliptical orbits, P_lim = 0.01 m × clamp(N, 1, 100) and V_lim = 1e-5 m/s × clamp(N, 1, 100), where N = |Δt|/period. For parabolic and hyperbolic orbits, P_lim = 0.01 m and V_lim = 1e-5 m/s at every duration up to 30 days. Energy drift (D6) must be at most 1e-10, and relative angular-momentum drift |h_f − h₀|/|h₀| at most 1e-10, at every duration up to 30 days. Error at ±1 year is reported, with no pass limit.
  Rationale: this reproduces the task's numbers exactly at 1 period and at 100 periods. Between them it grows linearly, because the dominant error of an analytical propagator is an along-track phase error proportional to elapsed time. The relative term addresses the task's own open question: at 1.5e13 m (100 AU), adjacent doubles are 0.002 m apart and a 0.01 m absolute limit is only 5 ulps. 1e-14 is about 90 unit roundoffs, which absorbs the solver's conditioning. It contributes under 3e-7 m for every reference case (all within 2.1e7 m), so the reference-case targets are unchanged. Non-elliptical orbits get the strict one-period limits at all durations, rather than the task's permitted 1 m, for two reasons. First, an ellipse with e = 1 − 1e-6 has a period of about 5.8e12 s, so N stays below 1 for 30 days. Giving the hyperbola with e = 1 + 1e-6 a 100× looser limit would contradict the requirement of equal treatment near e = 1. Second, the analytical error does not accumulate per revolution. This is stricter than the task, not looser. If Milestone 4 shows it cannot be met somewhere, stop and report to the user rather than loosening it silently.
- D8. Decision: the validated envelope is μ from 1e-2 to 2e20 m³/s², |r₀| from 10 m to 1.5e13 m, eccentricity from 0 to 10, and |Δt| up to 30 days for pass limits. The minimum μ is about that of a 100 m rubble-pile asteroid; the maximum exceeds the Sun's 1.327e20. Inputs outside the envelope are still propagated when they are mathematically valid. The documentation states that the accuracy limits are verified only inside it. Durations longer than 30 days are never rejected for their length.
  Rationale: this follows the task's provisional starting point, made concrete. 10 m gives a lower distance bound for small-body proximity operations.
- D9. Decision: the near-radial rule. First compute the periapsis distance r_p = p/(1+e), where p = |h|²/μ. Compute h with a fused multiply-add "difference of products" (Kahan's method), so that a nearly radial h stays accurate. If r_p ≥ f·|r₀| (f = 1e-6), the rule cannot trigger, so skip it. Otherwise, find out whether a periapsis passage falls in the closed time span. Fail with `UNSUPPORTED_MIN_DISTANCE` if one does, or if either endpoint distance is below f·|r₀|. The passage time comes from the universal anomaly χ_p that takes the initial state to the nearest periapsis:
  - For α > 0: E₀ = atan2(σ₀√α, 1 − α|r₀|), and χ_p = −E₀/√α.
  - For α < 0: H₀ = asinh(σ₀√(−α)/e), and χ_p = −H₀/√(−α).
  - For α = 0: χ_p = −σ₀.

  Then t_p = F(χ_p)/√μ, with further passages at t_p + kP for ellipses. Here α = 2/|r₀| − |v₀|²/μ (the reciprocal of the semi-major axis), σ₀ = r₀·v₀/√μ, and E₀ and H₀ are the eccentric and hyperbolic anomalies at the start.
  Rationale: this matches the task's wording (only the requested span counts) and is continuous across e = 1. As α → 0, both formulas approach −σ₀ without cancellation. A purely radial start (r × v exactly zero, including zero velocity) is rejected earlier as `UNSUPPORTED_RADIAL`.
- D10. Decision: independent expected values come from a Python generator using mpmath at 80 significant digits. It deliberately uses a different formulation from the engine: classical orbital elements, with Kepler's equation in eccentric anomaly for ellipses, hyperbolic anomaly for hyperbolas and Barker's equation for parabolas. It is cross-checked by high-precision Taylor-series numerical integration (`mpmath.odefun`) on a subset of cases, and against the published tables in the task document. Its outputs are committed as CSV fixtures, so Gradle tests never need Python.
  Rationale: the task requires expected values from an independent source, "not only from comparing the engine's own implementations". At 80 digits, the extra conditioning of classical elements near e = 1 (about 6–16 lost digits) leaves more than 60 correct digits. mpmath is a long-established, BSD-licensed arbitrary-precision library. It is a development tool only, never a runtime dependency, so it does not conflict with the "no mandatory gameplay dependencies" rule.
- D11. Decision: tooling. Use Gradle wrapper (latest stable 9.x at implementation time, with its distribution SHA-256 pinned), Java toolchain 21, JUnit Jupiter through its BOM, and JMH through the `me.champeau.jmh` Gradle plugin for benchmarks only. Use no runtime dependencies at all.
  Rationale: the architecture document sets Java 21 and the Gradle wrapper. JMH is the OpenJDK project's standard microbenchmark harness. It handles JIT warm-up, dead-code elimination and forking, which hand-written timing loops get wrong. The task requires reproducible performance measurements, which is a concrete need.
- D12. Decision: put everything in one Gradle subproject, `core`, with Java package `spacemod.orbit`. The CLI lives in `spacemod.orbit.cli` in the same subproject, run through the Gradle `application` plugin. If `acceptance/build.gradle.kts` exists, `settings.gradle.kts` includes `:acceptance`, so a separately maintained suite can depend on `project(":core")`.
  Rationale: the architecture document says to begin with a simple `core` project and add modules only when boundaries become useful. The package name is a neutral placeholder, because the mod has no published name or domain yet. Renaming it later is mechanical. The CLI has no dependencies and is a few dozen lines, so a separate module is not justified. The conditional include lets the independent suite plug in without the implementer reading or writing anything in `acceptance/`.
- D13. Decision: chained small steps. Advance by 1/20 s per call, feeding each output into the next call. Report the difference from a single call and from the reference at 1 s, 1 min, 1 h and 1 day. Pass limit: at each of those durations, the chained result must meet the same D7 limits as a single call of that total duration. Additionally, run 30 days chained in the slow suite, reported only.
  Rationale: one day is 1,728,000 calls, which a game would realistically chain between saves. Rounding produces a random walk in energy; an estimate gives about 1e-4 m after a day, or up to about 0.1 m if rounding were systematically biased. The limit therefore tests a real risk without being trivially loose. The documentation will recommend that game adapters propagate from a saved epoch state rather than chain calls forever.
- D14. Decision: performance threshold, set after measurement. The product ceiling is a mean of at most 2.5 µs per propagation, single-threaded, on the envelope workload on the reference machine. This comes from the budget: at 20 ticks per second, 5% of a 50 ms tick spent propagating 1000 craft allows 2.5 µs each. After Milestone 5 measures the baseline mean B, the recorded regression threshold becomes 1.5 × B, provided that is under the ceiling. If B exceeds the ceiling, stop and report.


- D15. Decision (made by the user after the first envelope sweep): the angular-momentum drift limit becomes |h_f − h₀|/|h₀| ≤ 1e-10 + 1e-14·|r_ref|·|v_ref|/|h₀|.
  Rationale: rounding the output state alone changes h by about u·|r_f||v_f|, which for far-out hyperbolas exceeds 1e-10·|h₀| by up to 7 orders of magnitude (see Surprises). The added term mirrors D7's existing 1e-14·R relative term (about 90 unit roundoffs). For the task's reference cases |r||v|/|h| ≤ about 2, so the change is immaterial there.
  Date/Author: 2026-12-13, user decision; implemented in `AccuracyLimits`.
- D16. Decision (made by the user after the first envelope sweep): the position and velocity limits gain a conditioning allowance of 8κ. The reference generator computes κ_pos and κ_vel for every fixture row: the largest change in the exact answer when any single one of the eight inputs (μ, the six state components, the duration) moves up by one ulp. The limits become P_lim + 1e-14·R + 8·κ_pos and V_lim + 1e-14·V + 8·κ_vel. Tests with literal expected values and no κ (SpecReferenceCasesTest) use κ = 0.
  Rationale: no double-precision engine can guarantee an answer more accurate than the problem's own sensitivity to its inputs' rounding. κ is negligible wherever the absolute D7 targets are meaningful, including every task reference case, so those targets are unchanged there. The alternative of shrinking the envelope (at most 100 revolutions, |r_f| ≤ 1.5e13 m) was rejected because near-parabolic hyperbolas such as env0522 (κ = 0.74 m against a 0.014 m limit) would still fail.
  Date/Author: 2026-12-13, user decision.
- D17. Decision: the `odefun` cross-check keeps 30 rows chosen across all files. Each row is integrated from its own initial state for min(|Δt|, 0.1·|r₀|/|v₀|) and compared at that same time with the 80-digit analytic reference. The rows run in parallel in a process pool when the system allows one, otherwise sequentially (about 5 minutes).
  Rationale: the full spans take hours (Surprises). The cross-check exists to validate the classical formulation (frames, signs, anomaly conventions), which a short arc from the same states validates equally. The task-table self-check covers long arcs against published values. Tolerance stays 1e-20 relative.
  Date/Author: 2026-12-13, implementation.
- D18. Decision: evaluate z = αχ² with its rounding error tracked by fma (z + zErr). For |z| ≥ 1, correct the closed-form Stumpff values to first order for the rounding of s = √|z| and for zErr, using dc0/ds = ∓s·c1 and dc_k/ds = (c_{k−1} − k·c_k)/s.
  Rationale: see Surprises. It costs a few flops and no extended-precision arithmetic.
  Date/Author: 2026-12-13, implementation.
- D19. (Superseded and reverted the same day; kept for the record.) Decision: compute g by whichever of two algebraically equal forms cancels less: (r₀U1 + σ₀U2)/√μ (D2), or (√μΔt′ − U3 + F)/√μ, where F is the solved residual. Compare their condition numbers (|a|+|b|)/|a+b| without dividing.
  Rationale: D2's form cancels for inbound starts whose span passes periapsis; the textbook form cancels only for short spans. Including F keeps the second form exactly consistent with the first.
  Date/Author: 2026-12-13, implementation.
  Why reverted: F is computed from the same terms, so the second form is never better conditioned. It only exchanges consistency between g and χ for timing accuracy, and that broke the Lagrange identity: env0805's angular-momentum drift was 1.2e-9 against a limit of 6.9e-10. D21 replaces it.
- D20. Decision: the solver accepts a Laguerre–Conway step only if it lies inside the bracket and is at most half the step taken two iterations earlier; otherwise it bisects. The hyperbolic initial guess uses the standard starter H ≈ sign(M)·ln(2|M|/e + 1.8), used only when it is smaller than the linear guess √μΔt′/|r₀|. When the stopping test |δ| ≤ tol·|χ| passes, the final sub-ulp correction δ is applied to U0…U3 by first-order updates rather than to χ, which keeps precision below one ulp of χ.
  A correction δ larger than 4 ulps of χ (possible only with a loose tolerance) is applied by re-evaluating at χ − δ, not to first order.
  Rationale: far out on a hyperbola F grows exponentially, so a Laguerre step from an overshoot advances only about 1.7/√(−α) per iteration (measured worst case before the guard: dozens of iterations). With the guard the envelope's worst case is 27 iterations.
  Date/Author: 2026-12-13, implementation.


- D21. Decision: for hyperbolas, after the main solve, compare the cancellation of the universal sums with that of the anomaly form. If the anomaly form is at least 4× better conditioned at the solution, switch to it and refine χ with up to 4 Newton steps. The anomaly form computes G1 = r₀U1 + σ₀U2 = (e·sinh H₁ − σ₀√−α − √−α·U1)/(√−α)³ and r = (e·cosh H₁ − 1)/(−α), with H₀ = asinh(σ₀√−α/e) and H₁ = H₀ + ΔH carried as a two-term sum. F, g and r then all come from the same form.
  Rationale: when a hyperbolic span starts far out on one leg and swings through periapsis onto the other, r₀U1 and σ₀U2 cancel by orders of magnitude; env0805 measured 170×. That inflates the noise in F (hence χ) and in g, and breaks f·ġ − ḟ·g = 1. In absolute anomalies sinh H₀ and sinh H₁ have opposite signs, so the same quantity cancels only about 3×. Measured: env0805's h drift fell from 1.4e-9 to 3.2e-11; env0926's position error fell from 3.46 m to 0.36 m, about 6κ instead of 60κ. The switch happens only when it helps, because the anomaly form itself cancels for short spans and for near-parabolic orbits.
  Date/Author: 2026-12-13, implementation.
- D22. Decision: the 3-D rotation check (rotated result against R × planar expected) allows the case's limits plus 1e-8 m and 1e-11 m/s for the rotation's own rounding, plus κ (D16) for the rounding of the rotated inputs. The plan's original text allowed only "plus 1e-8 m".
  Rationale: the rotated inputs are rounded to doubles, which changes the orbit by up to half an ulp per component. At 100 periods that moves the result by about 1e-6 m, more than 1e-8 m. κ measures exactly this sensitivity.
  Date/Author: 2026-12-13, implementation.
- D23. Decision: when |f − 1| < 0.5, form the final position as r₀ + ((f − 1)·r₀ + g·v₀), with f − 1 = −U2/r₀ computed directly; likewise the velocity when |ġ − 1| < 0.5. Otherwise use the classic form.
  Rationale: for short steps f and ġ are within 1e-8 of 1, and rounding them to doubles commits the same error on every call. Chained 1/20 s steps therefore drifted quadratically: 0.17 m after one day in a circular orbit, failing D13's 0.148 m limit. With the increment form the drift is 2.2e-5 m. Using it unconditionally made two near-parabolic hyperbolas cancel in v₀ + Δv (h drift 1.6× its limit), hence the switch at 0.5.
  Date/Author: 2026-12-13, implementation.
- D24. Decision: if |r_f| < 1e-3·|r₀| after the solve, restart from the periapsis state nearest the end of the span. That state is (r_p·P̂, (|h|/r_p)·Q̂), with r_p = p/(1+e), P̂ along the eccentricity vector and Q̂ = ĥ × P̂. Propagate it by Δt′ − t_p (reduced modulo the period for ellipses), and report the combined iteration count.
  Rationale: r = f·r₀ + g·v₀ cancels by |r₀|/|r_f| and leaves an absolute error of about u·|r₀| that is not along the orbit. At the near-radial boundary (periapsis 7.07 m from a start at 7e6 m) the energy drift was 3.9e-10 even under D6. From periapsis there is no such cancellation. The remaining error is the timing of t_p, which moves the state along the orbit and so leaves energy consistent. Measured: energy drift 2.0e-16; position error 4.8e-6 m; velocity error 3.6 m/s at 1.06e7 m/s, within the velocity κ of that case (a one-ulp change of the duration moves the answer by metres per second there).
  Date/Author: 2026-12-13, implementation.
- D26. Decision: do not edit `docs/tasks/001-orbital-simulator.md`, and name the decision record `docs/decisions/CORE-01-orbital-propagation-method.md`, not `0001-…`. Milestone 6 originally said to update the task's status line and to create `0001-…`.
  Rationale: `CLAUDE.md` changed during implementation. It now introduces `docs/roadmap.md` as the only record of status, forbids status lines in task specs, design documents and decision records, and forbids the implementation agent from editing the task spec. It also asks that new artifacts carry their node ID. CORE-01 is already `in-progress` in the roadmap with this plan linked; the decision record is now linked there too.
  Date/Author: 2026-12-13, implementation.
- D27. Decision: add `boolean accuracyGuaranteed` as the last component of `Diagnostics`, and print it in the CLI JSON. `SolverSettings` rejects `minimumDistanceFraction < 1e-6` (the double literal) with `IllegalArgumentException`.
  Rationale: requester decision P6. This changes the public API and the CLI contract, which the Interfaces section says requires a Decision Log entry.
  Date/Author: 2026-12-13, implementation (after requester approval of P1–P9).
- D28. Decision: `INVALID_INPUT` only for non-finite values, `μ ≤ 0` and a zero position. Norms use scaling, so no intermediate overflows or underflows inside the supported range. Any derived quantity that is still not representable (outside the range) gives `NUMERICAL_FAILURE` naming it.
  Rationale: requester decision P5; SPICE `PROP2B` likewise separates invalid input from run-time range problems.
  Date/Author: 2026-12-13, implementation.
- D29. Decision: decide `r₀ × v₀ = 0` exactly. A component is exactly zero when both products have a zero factor. Kahan's difference of products is non-zero whenever the exact value is non-zero, and exactly zero when the exact value is zero (the two roundings are of opposite values). It can be zero for a non-zero exact value only through underflow, so a computed zero with non-trivial operands is confirmed with exact `BigDecimal` products.
  Rationale: requester decision P4 (mathematically zero for the represented doubles). The exact check runs only when Kahan returns zero for non-trivial operands, which planar inputs never trigger.
  Date/Author: 2026-12-13, implementation.
- D30. Decision: decide the near-radial rule exactly, from the inputs alone, before the Kepler solve. Two stages:
  1. **Does any point of the orbit lie inside `c = f·|r₀|`?** The radius satisfies `q(r) = α r² − 2r + p ≥ 0` exactly on the orbit, with roots `(1 ± e)/α`, so `r_p < c ⟺ q(c) < 0`. Multiplying by `μ` and writing `s = |r₀|`: `q(c)·μ = (H² − f²S²V²) − 2f(1 − f)·μ·s`, where `H² = |r₀ × v₀|²`, `S² = |r₀|²`, `V² = |v₀|²`. With `A = H² − f²S²V²`: `r_p < c ⟺ A < 0 or A² < 4f²(1 − f)²μ²S²`. This is a sign of polynomials in the exact rational inputs. Evaluate it with double interval arithmetic (each correctly rounded operation widened outward by one ulp with `Math.nextDown`/`nextUp`). If the interval does not decide the sign, use exact `BigDecimal` arithmetic (no division, so exact). If `r_p ≥ c`, the span succeeds, because `d_min ≥ r_p`.
  2. **If `r_p < c`, does the span meet the open time window around a periapsis passage in which `|r| < c`?** Let `t_p` be the time to the nearest periapsis, `τ_c` the time from periapsis to radius `c`, and `P` the period (ellipses). The span `[lo, hi]` fails if and only if, for some passage `t_k = t_p + kP`, both `t_k − τ_c < hi` and `t_k + τ_c > lo` hold. Quantities, all measured from periapsis (revised during Milestone 8; see Surprises & Discoveries):
     - the start lies at the anomaly `Δ₀ > 0` with `r_p + e·U2(Δ₀) = |r₀|`, on the side given by the exact sign of `r₀·v₀`;
     - radius `c` lies at `±δ`, with `r_p + e·U2(δ) = c`;
     - times are `(r_p·U1 + U3)(Δ)/√μ`, a sum of terms of one sign that increases with `Δ`. So `t_p = ∓(r_pU1 + U3)(Δ₀)/√μ` and `τ_c = (r_pU1 + U3)(δ)/√μ`.

     Both roots are refined by Newton steps in the working precision, then enclosed by a bracket whose end values have certified opposite signs. For ellipses the bracket is refused if `αΔ²` could reach `π²` (beyond half a period, `U2` stops increasing). A near-parabolic ellipse whose `α` enclosure reaches 0 uses the lower bound `P ≥ 2π/(√μ·α_max^{3/2})`, and only its nearest passage. Evaluate first in double interval arithmetic. The Stumpff functions use enclosures: a series with a remainder bound for `|z| < 1`, otherwise `StrictMath` widened by 2 ulps (fdlibm guarantees < 1 ulp). Roots are enclosed by certified sign changes. If a comparison is undecided, repeat it in `BigDecimal` interval arithmetic with directed rounding at 50, 100, 200, … digits: Stumpff series with explicit tail bounds and bisection-certified roots, up to 3200 digits. An exact tie (`|r(Δt)| = c` exactly) is a transcendental coincidence that this cannot settle. If 3200 digits do not decide, the span succeeds (`d_min ≥ c` is the "equality succeeds" side). This is reported in `Diagnostics` through the message-free success path and documented as the only undecided case.
  Rationale: requester decisions P3 and P8, and Shewchuk's adaptive predicates: a cheap filter whose result is certified, and exact or higher-precision evaluation only when the filter cannot decide. Stage 1 runs on every call and costs about 30 flops. Stage 2 runs only when `r_p < c`, which is rare in normal use. Deciding before the solve fixes C1 (deep crossings failing inside the solver) and C2 (a missed passage leading to a bogus success). This replaces the post-solve D9 test.
  Date/Author: 2026-12-13, implementation.
- D31. Decision (confirmed by measurement in Milestone 9; see the end of this entry): generalise D24. Restart from the periapsis state whenever the span contains a periapsis passage and `r_p` is much smaller than the span's endpoints. Starting threshold: `r_p < 1e-2·min(|r₀|, |r_f|)`, tuned on the C3 probe population.
  Rationale: from periapsis, `r = f·r_p·P̂ + g·v_p·Q̂` adds orthogonal components and cannot cancel. The only remaining error is the timing of `t_p`, which moves the state along the orbit and leaves the invariants consistent. C3 shows that the current trigger (`|r_f| < 1e-3·|r₀|`) misses flybys that start and end far out.
  Date/Author: 2026-12-13, implementation.
  Implemented form (Milestone 9):
  - Trigger: restart when the span contains a periapsis passage and either Lagrange sum cancels by more than 64. The cancellation factors are `(|f|·|r₀| + |g|·|v₀|)/|r|` and `(|ḟ|·|r₀| + |ġ|·|v₀|)/|v|`, computed in `solveLeg`. The D24 trigger (`|r_f| < 1e-3·|r₀|`) is kept.
  - Time to periapsis is measured from the periapsis side, `t_p = (r_p·U1(χ_p) + U3(χ_p))/√μ`, whose terms share a sign. The start-based Kepler sum used before cancels on deep passages, exactly as Milestone 8 found.
  - The periapsis direction comes from the true anomaly at the start: `e·cos ν = p/|r₀| − 1`, `e·sin ν = σ₀√p/|r₀|` and `P̂ = cos ν·r̂ − sin ν·ŝ`. The eccentricity-vector formula subtracts `|v|²` and `v_r²`, which nearly cancel for near-radial states.

  Threshold tuning on the C3 probe:
  - 64: all spans within the spec's limits.
  - 16 and 4: more restarts, and a few near-radial ellipses got slightly worse.
  - ∞ (disabled): 1,565 spans over their limits.
- D32. Decision: success postconditions (P7), with `k = 16` and thresholds computed from the returned state:
  - a finite state;
  - `minimumDistanceInSpan ≥ f·|r₀|`; the reported value is clamped up to `c` when its double estimate is below `c` but D30 decided `d_min ≥ c`;
  - energy drift `≤ k·(1e-10 + 1e-14·(|v_f|²·min(|r₀|, |r_f|)/μ + 1))`;
  - angular-momentum drift `≤ k·(1e-10 + 1e-14·|r_f||v_f|/|h₀|)`;
  - anomaly consistency: `|r_f|` agrees with the solved `r(χ)`, `r_f·v_f/√μ` with `σ(χ)`, and the Kepler residual satisfies `|F(χ)|/√μ ≤ c_K·u·(|Δt′| + |χ|·r_max/√μ)`. The bounds `c_K` and the radius and radial-velocity tolerances are set in Milestone 10 from measured maxima on all fixtures, with at least a 16× margin.

  Any failed check returns `Failure(NUMERICAL_FAILURE)` naming the check. The existing Lagrange guard (`1e-6`) stays.

  Implemented bounds (Milestone 10): each anomaly check compares with `1024·` a first-order rounding bound.
  - Radius: `u·(r(χ)·C + |r_f| + g²|v₀|²/(2r)) + |σ(χ)|·δχ`.
  - Radial velocity: `u·(Σ|terms of σ(χ)| + |σ₀αU2| + C·|r_f||v_f|/√μ + |gġ||v₀|²/√μ) + |dσ/dχ|·δχ`.
  - Kepler residual: `u·(|r₀U1| + |σ₀U2| + |U3| + √μ|Δt′|)/√μ + 4·tol·|χ|·max(r, |r₀|)/√μ`. An exactly zero residual passes, because a whole number of periods reduces Δt′ and χ to zero.
  - Here `C = 1 +` the cancellation factors of the two Lagrange sums, `δχ = u|χ| + |F(χ)|/r`, and `g²|v₀|²`, `gġ|v₀|²` account for α being rounded separately from |v₀|².
  - The first version gave 0/0 for the Kepler check on full-period spans, and the radial check had no `δχ` term. Both were found by measurement.
  Rationale: requester decision P7. Measured before implementation: 0 of 299,993 correct in-range results exceed the energy and angular-momentum checks even at `k = 1` (worst ratio 0.69).
  Date/Author: 2026-12-13, implementation.
- D33. Decision: the implementation's own tests compute every allowance from the reference (P2):
  - `AccuracyLimits` uses `r_ref` and `v_ref` in the angular-momentum term;
  - it adds the F1 energy term `1e-14·(|v_ref|²·min(|r₀|, |r_ref|)/μ + 1)`.

  The measured energy drift keeps the spec's normalisation `μ/min(|r₀|, |r_f|)`, because the spec defines the quantity that way. Only allowances come from the reference.

  The reports list the error, the algorithmic budget and `8κ` separately, and flag passes that use more than half of `8κ`.
  Rationale: requester decisions P2 and F1. No limit is loosened except by the approved F1 term.
  Date/Author: 2026-12-13, implementation.
- D34. Decision: form the final state in polar coordinates within the initial orbital plane, and compute ġ without cancellation.
  - The Lagrange sums give the components along `r̂₀` and `ŝ₀ = ĥ × r̂₀`. Radius, direction and radial speed come from them; the transverse speed is `|h₀|/r`. Angular momentum is therefore conserved to rounding by construction, and rounding in the sums moves the state only along the orbit.
  - `ġ = (r₀U0 + σ₀U1)/r` (the identity `r − U2 = r₀U0 + σ₀U1`) whenever those terms are smaller than `|U2|`, instead of `1 − U2/r`. On a long span outwards from a small |r₀|, `r ≈ U2`, and the cancelled ġ multiplied `v₀` with an error of about `u·√(r/|r₀|)` relative to the final radial speed.
  - Alternatives measured on the fixtures and on 500,000 random spans:
    - radius from `r(χ)` and radial speed from `σ(χ)`: worse velocity and energy;
    - radial speed from `σ(χ)` alone: 267 near-radial energy-check failures, because `σ(χ)` cancels after a deep periapsis;
    - choosing per span by error estimate: unreliable until ġ was fixed.
  - The Cartesian form with only the ġ fix still exceeds the angular-momentum limit on some general and near-radial spans (1.03× and 1.18× of an output-based limit); the polar form stays at 0.016.
  - The determinism fingerprint changes from `a43b3100…` to `9d448184…`.
  Rationale: the approved angular-momentum limit was not met in range; found by the D32 checks.
  Date/Author: 2026-12-14, implementation.
- D25. Decision: Milestone 5's JMH source set reads the fixtures from the test resources (`includeTests = true`) through its own small loader, so the benchmark and `AccuracyReport` use byte-identical workloads.
  Date/Author: 2026-12-13, implementation.

- D35. Decision: the requester starts the merge of `main` outside the implementer sandbox; the implementer then resolves the remaining conflicts and commits it.
  Rationale: `git merge main` (2026-12-14) stopped with `unable to create file .claude/settings.json: Operation not permitted`, `unable to unlink old 'docs/tasks/001-orbital-simulator.md': Operation not permitted` and `cannot create directory at 'docs/verification': Operation not permitted`. The implementer role is denied edits to the task spec and the verification records, so writing them through git plumbing or by changing the sparse checkout would have bypassed that rule. The partial merge was undone. The requester then ran `git merge main` and took `main`'s task spec and roadmap. Resolutions, as the roadmap prescribes: `docs/architecture.md` from `main` with the method-decision link added to §4's coasting and powered-flight bullet, and `.gitignore` with the lines of both sides. No other file conflicted.
  Date/Author: 2026-12-14, implementation.

- D36. Decision: fix the five defects of verification report R001 as follows (extends D4, D28, D31, D32).
  - `revolutionsSkipped` is the absolute number of periods removed (R001 D1).
  - The Kepler residual check allows the residual left by the spacing of χ and one rounding of each side, which matters only when χ is subnormal, that is for near-zero durations (R001 D2).
  - A span that ends where `μ/r² · 8·ulp(t_p) > 1e-6 m/s` takes its time from periapsis from the classifier's `BigDecimal` intervals at 40 digits, subtracted from the duration before rounding (R001 D3).
  - `|h|` and `p` may be subnormal or zero for a state that is not exactly radial; the plane normal is then formed from power-of-two scaled vectors, and the angular-momentum check compares `|Δh|` with `|h₀|` times its threshold (R001 D4).
  - A radius or anomaly too large for the classifier's `double` seeds gives `NUMERICAL_FAILURE` instead of an exception (R001 D5).
  Rationale: each is an internal correction; no contract behaviour changes.
  Date/Author: 2026-12-14, implementation.


## Outcomes & Retrospective

(Rewritten after Milestone 11, 2026-12-14. The first version claimed that the engine "meets every limit" on the strength of its own fixtures; the requirements audit, finding C4, showed that claim was about the fixtures rather than the range.)

Achieved, measured against the approved task spec (P1–P9, F1):

- Every row of every reference fixture meets its limits, with allowances computed from the reference (P2):
  - 154 generated reference cases;
  - 2000 envelope cases;
  - 360 near-radial flybys;
  - 120 long near-parabolic spans;
  - the near-radial boundary set;
  - the chained-step checkpoints.
- Worst fraction of the limit used:
  - envelope: 0.20 for state and 0.013 for drifts;
  - flybys: 0.15 and 0.08;
  - long near-parabolic spans: 0.15 and 0.008.
  - Task reference cases: position errors at most 1.8e-6 m.
- Near-radial classification is exact for the represented inputs (P3), and decided before the solve: 0 mismatches against the 80-digit reference on 8,500 spans at the boundary. All 13,565 deep crossings of the audit's C1 probe report `UNSUPPORTED_MIN_DISTANCE`.
- Failure semantics follow P4–P8. Successes are guarded by the P7 checks; across 500,000 random in-range spans no check fires.
- The conditioning report shows no pass needing more than half of its 8κ allowance beyond the algorithmic budget.
- Tests: 330 fast tests, the slow reports and the comparison test all pass.

Performance (provisional, not B):
- A JMH run on a busy machine (load average 4.5–5.7, with the reference generator running) measured 710 ± 24 ns on `envelope`, 437 ns on `referenceMix` and 341 ns on `chainedStep`. That is 3.5× under the 2.5 µs ceiling.
- In a same-conditions comparison, the work of Milestones 7–10 costs about 20% over the pre-M7 engine (765 → 915 ns in a simple harness). The rest of the gap to the earlier 344 ns is the machine's load.
- B and the 1.5 × B threshold await the requester's idle-machine runs (P9).

Lessons:

- Most of the work went into cases where a correct formula cancels. Measuring each case against its own conditioning (κ) separated real defects from inherent limits.
  - The defects: D18, D21, D24, the chained-step bias D23, the near-radial flybys D31, and the near-parabolic ġ and Cartesian angular-momentum drift D34.
  - None was visible in the task's reference cases. D34 was found only because the runtime checks of P7 were measured on broad random populations before their bounds were fixed. A check whose bound is tuned only on the implementer's own fixtures would have hidden it.
- Twice a check bound looked wrong (a 0/0 at χ = 0, and radial-velocity false alarms). Both times, evaluating the quantity exactly at the engine's own inputs showed which side carried the error before anything was changed. In the second case the check was right and the state was wrong.
- The implementer's fixtures share its blind spots (audit S4). Each new fixture here (flybys, long near-parabolic spans) was added after a defect, and fails on the engine before the fix.
- Not done:
  - Cross-platform bit-identity is designed for, but not verified on a second platform.
  - The final independent evaluation, held-out set included, has not run. The verifier owns it (`docs/verification/README.md` §6).
  - The idle-machine baseline B (P9) is for the requester to measure.

## Context and Orientation

The repository is a planned Minecraft space mod. Today it contains only documentation:

- `CLAUDE.md` holds the working rules.
- `PLANS.md` defines how to write this document.
- `docs/vision.md` holds the product goals.
- `docs/architecture.md` sets the system boundaries. Of note: the scientific core must build and test with no Minecraft or mod code, Java 21, the Gradle wrapper, and a single `core` project to start.
- `docs/tasks/001-orbital-simulator.md` is the binding specification this plan implements.

There is no build, no source code and no Git commit yet. A directory `acceptance/` may appear later. It holds independent acceptance tests that implementers must never read or modify; local tooling blocks reading it.

Terms used in this plan:

The central gravitational parameter μ (m³/s²) is the gravitational constant times the central body's mass. The acceleration of the orbiting object is −μ·r/|r|³, where r is its position vector from the body's centre.

A state vector is a position r (m) and a velocity v (m/s), both three-dimensional and both in the body-centred inertial frame.

Specific orbital energy E = |v|²/2 − μ/|r|. Specific angular momentum h = r × v. Both are constant in exact two-body motion.

Eccentricity e describes the shape of the path: 0 is a circle, between 0 and 1 an ellipse, exactly 1 a parabola, above 1 a hyperbola.

α = 2/|r₀| − |v₀|²/μ is the reciprocal of the semi-major axis: positive for ellipses, zero for parabolas, negative for hyperbolas. An ellipse's period is P = 2π/(√μ·α^1.5).

Periapsis is the point of closest approach. Its distance is r_p = p/(1+e), where p = |h|²/μ.

The universal anomaly χ (units √m) measures progress along any conic. Write z = α·χ². The Stumpff functions are:

- c0(z) = cos√z and c1(z) = sin√z/√z for z > 0. For z < 0 they use cosh and sinh of √(−z). At z = 0 both equal 1.
- c2(z) = (1 − c0)/z, which is ½ at z = 0.
- c3(z) = (1 − c1)/z, which is 1/6 at z = 0.

The universal functions are U0 = c0(z), U1 = χ·c1(z), U2 = χ²·c2(z) and U3 = χ³·c3(z). With σ₀ = r₀·v₀/√μ, the universal Kepler equation is √μ·Δt = |r₀|·U1 + σ₀·U2 + U3. Its derivative with respect to χ is the distance r = |r₀|·U0 + σ₀·U1 + U2. Once χ is found, the Lagrange coefficients give the new state:

- f = 1 − U2/|r₀|
- g = (|r₀|·U1 + σ₀·U2)/√μ
- ḟ = −√μ·U1/(r·|r₀|)
- ġ = 1 − U2/r

Then r = f·r₀ + g·v₀ and v = ḟ·r₀ + ġ·v₀. In exact arithmetic f·ġ − ḟ·g = 1, which serves as a cheap self-check.

A ulp ("unit in the last place") is the spacing between adjacent double-precision numbers at a given magnitude. The unit roundoff u = 2⁻⁵³ ≈ 1.1e-16 is the largest relative rounding error of one operation.

"Deterministic" means that the same inputs, build and runtime environment produce bit-identical outputs. The tests compare outputs with `Double.doubleToRawLongBits`.


## Plan of Work

The work proceeds in seven milestones. Each leaves the repository building and its tests passing.

### Milestone 0 — build skeleton

This plan already lives at `docs/exec-plans/active/001-orbital-simulator.md`. Keep it there while work is in progress. After the task is accepted, move it to `docs/exec-plans/completed/001-orbital-simulator.md` with `git mv`, as `CLAUDE.md` requires. Append to `.gitignore`, keeping the existing line `.claude/settings.local.json`, the following entries: `.gradle/`, `build/`, `**/build/`, `tools/reference/.venv/`, `*.class`.

Create the Gradle wrapper. Gradle is not installed, so obtain a temporary copy with `brew install gradle`, or by downloading the binary zip from services.gradle.org and unzipping it under `$TMPDIR`. Run it once to generate the wrapper, then use only `./gradlew` from then on.

Create the following files:

- `settings.gradle.kts`, which sets `rootProject.name = "space-mod"`, includes `core`, and conditionally includes `acceptance` (D12). It also applies the `org.gradle.toolchains.foojay-resolver-convention` plugin, so a missing JDK 21 can be provisioned automatically.
- `gradle/libs.versions.toml`, a version catalog that pins the JUnit BOM, the JMH plugin and the JMH library.
- `core/build.gradle.kts`, which applies `java-library`, `application` and `me.champeau.jmh`. It sets the toolchain to 21, sets `mainClass = "spacemod.orbit.cli.PropagateCli"`, and configures the `test` task to use the JUnit Platform with `excludeTags("slow", "comparison")`. It also registers a `slowTest` task (tags `slow`) and a `comparisonTest` task (tag `comparison`), both of the `Test` type and both reusing the test classpath.
- `core/src/test/java/spacemod/orbit/SmokeTest.java`, which asserts `1 + 1 == 2`. It exists only to prove the toolchain works and is deleted in Milestone 3.

### Milestone 1 — independent reference data

Create `tools/reference/requirements.txt`, pinning `mpmath==<latest 1.x>`, and `tools/reference/generate_reference.py`. The script sets `mp.dps = 80`. It reads every input as an exact binary double (`mpf(float_value)`), so the reference describes exactly the double inputs the engine sees. It writes `core/src/test/resources/reference/*.csv`.

Each CSV row holds: `id, mu, rx, ry, rz, vx, vy, vz, dt, ex_rx, ex_ry, ex_rz, ex_vx, ex_vy, ex_vz, conic, period_or_nan, kappa_pos, kappa_vel, note` (κ columns per D16; `NaN` is written in Java's spelling). All numbers are written with 17 significant digits, so they round-trip exactly to doubles.

The propagation method in the script is classical (D10):

1. Compute α, h and the eccentricity vector, then the semi-major axis, mean motion and initial anomaly.
2. Advance the mean anomaly by Δt.
3. Solve Kepler's equation by Newton's method at 80 digits. For an exact parabola (α exactly zero in rational arithmetic), use Barker's cubic in closed form.
4. Rebuild r and v from perifocal coordinates.

The script writes the following fixture files:

- `spec_cases.csv`: every case in the task document. That is, circular at P/4, P and 100P; elliptic at both table times, P and 100P; hyperbolic and parabolic at their table times; and each of these at negative durations.
- `rotated_cases.csv`: the same cases with the initial state rotated by a fixed rotation, Euler angles Ω = 0.7, i = 1.1, ω = −0.4 rad, so all three components are non-zero. The rotated inputs are rounded to doubles before propagating.
- `near_one.csv`: periapsis 7e6 m and e in {0.97, 1−1e-3, 1−1e-6, 1, 1+1e-6, 1+1e-3}. Each starts at periapsis and also at true anomaly −120° (inbound, so the span crosses periapsis). Durations are ±600 s, ±1 h, ±1 day and ±30 days, plus P and 2P for e = 0.97 (P ≈ 1.12e6 s).
- `long.csv`: ±30 days and ±1 year for the circular, elliptic and hyperbolic cases.
- `envelope.csv`: 2000 seeded random cases (seed 20261213) inside the D8 envelope. Sampling is log-uniform in μ and |r₀|, with e uniform in [0, 10] plus 20% of cases concentrated within 1e-3 of e = 1. Orientation is uniform and the duration is log-uniform in [1 s, 30 days] with a random sign. Discard and redraw any case whose span reaches 1e-6·|r₀|, and record the number of redraws.
- `near_radial.csv`: |r₀| = 7e6 m, inbound, with r_p/|r₀| in {1.01e-6, 0.99e-6, 1e-3}. Spans end before periapsis, exactly at periapsis, and after it. The script also emits a column `expect_failure` (true when the span reaches below 1e-6·|r₀|).

The script then runs two self-checks and exits non-zero if either fails:

- Every row in the task document's tables matches the generated values to within 1e-6 m and 1e-9 m/s. The task's tables are themselves given to about 16 digits.
- For 30 rows chosen across all files (spans under 1 day), `mpmath.odefun` integrates the equations of motion directly at 40 digits. It must agree with the analytical reference to 1e-20 relative.

Rows are written in a fixed order, so running the script twice produces byte-identical files.

### Milestone 2 — comparison spike (prototype; labelled as such)

In `core/src/test/java/spacemod/orbit/baseline/`, add the following:

- `Rk4Propagator`: classical fixed-step fourth-order Runge–Kutta on the acceleration −μr/|r|³.
- `VerletPropagator`: velocity Verlet, a second-order symplectic method.
- `NumericalBaselineComparison`: a JUnit test tagged `comparison`. For the circular and e = 0.5 cases at 1 and 100 periods, and for e = 0.97 at 1 period, it runs each integrator with h = P/n, for n in {1e2, 1e3, 1e4, 1e5}. It prints a table of position error, energy drift, force evaluations and wall time. The table is printed, not asserted.

Copy the table into Surprises & Discoveries. Expected outcome: to stay at or below 1 m at 100 periods, RK4 needs on the order of 1e4 or more steps per orbit. Verlet's phase error grows linearly unless h is very small. Either way, the cost is thousands of times that of one analytical call, and it grows with duration.

These classes stay in test sources, so the evidence can be reproduced (`./gradlew :core:comparisonTest`). They are never used by production code. If the measurements contradict D1 (they are not expected to), stop and revise the Decision Log before Milestone 3.

### Milestone 3 — the propagator

Create the following in `core/src/main/java/spacemod/orbit/`:

- `Vector3.java`: a record of three doubles with `plus`, `minus`, `scale`, `dot`, `norm` and `cross`. `cross` computes each component as a difference of products using the fma form: `w = b·c; e = fma(−b, c, w); d = fma(a, d', −w); return d + e`. This keeps nearly radial h accurate.
- `StateVector.java`: a record of `position` and `velocity`.
- `SolverSettings.java`: a record of `maxIterations` (default 64), `relativeTolerance` (default 4·u ≈ 4.4e-16, the stopping threshold on |Δχ|/|χ|), and `minimumDistanceFraction` (default 1e-6). It has a static `DEFAULT`. The constructor validates ranges.
- `Invariants.java`: a record of `specificEnergy` and `angularMomentum` (a Vector3), with a static `of(StateVector, mu)`.
- `FailureReason.java`: an enum with `INVALID_INPUT`, `UNSUPPORTED_RADIAL`, `UNSUPPORTED_MIN_DISTANCE`, `SOLVER_NOT_CONVERGED` and `NUMERICAL_FAILURE`.
- `Conic.java`: an enum with `ELLIPTIC`, `PARABOLIC` and `HYPERBOLIC`, taken from the sign of α and reported only for information.
- `Diagnostics.java`: a record holding:
  - `algorithm` (the constant `"universal-variable-kepler/laguerre-conway"`) and `settings`
  - `iterations`, `bisections`, `revolutionsSkipped` and `conic` (null if the input was invalid)
  - `keplerResidualSeconds`, the solved equation's residual divided by √μ
  - `lagrangeIdentityResidual`, which is |fġ − ḟg − 1|
  - `initial` and `final`, both Invariants (`final` is null on failure)
  - `energyDrift` (D6) and `angularMomentumDrift`, both NaN on failure
  - `minimumDistanceInSpan`, with NaN on failure; when the near-radial check is skipped it is min(|r₀|, |r_f|, r_p if a passage is in the span)

  It is documented field by field in Javadoc.
- `PropagationResult.java`: `public sealed interface PropagationResult permits Success, Failure`. `Success` is a record of `StateVector state`, `double elapsedTime` and `Diagnostics diagnostics`. `Failure` is a record of `FailureReason reason`, `String message` and `Diagnostics diagnostics`. A failure carries no state, so it is impossible to read an invalid state by accident.
- `StumpffFunctions.java`: package-private static methods computing c0..c3 per D2. For |z| < 1, use Horner-form Taylor series with a fixed term count. Twelve terms put the truncation below 1e-20. Otherwise use `StrictMath` closed forms, with c2 in half-angle form. If √(−z) > 700, return NaN, which leads to `NUMERICAL_FAILURE` (cosh overflow).
- `KeplerPropagator.java`: a public final class with constructors `KeplerPropagator()` and `KeplerPropagator(SolverSettings)`, and the method `public PropagationResult propagate(StateVector initial, double mu, double duration)`.

The steps of `propagate`, in order:

1. Validate. Any non-finite component, non-finite μ, μ ≤ 0, non-finite duration, or |r₀| = 0 gives `INVALID_INPUT` with a message naming the offending field. Also, if |r₀|² or |v₀|² overflows to infinity, return `INVALID_INPUT` ("magnitude out of range").
2. Compute h. If h is exactly the zero vector, return `UNSUPPORTED_RADIAL`.
3. If the duration is ±0.0, return `Success` with the initial state's own objects, `elapsedTime = duration` (preserving −0.0), zero iterations and identical invariants.
4. Compute α, σ₀ and √μ. If α > 0 and |Δt| > P/2, apply D4.
5. Build the initial guess. If α > 0, use χ₀ = √μ·Δt′·α. Otherwise use χ₀ = √μ·Δt′/|r₀|.
6. Build the bracket. Set lo = 0 and hi = χ₀ (signs mirror for negative Δt′). Double hi until the residual changes sign, at most 2100 doublings; if χ becomes non-finite, return `NUMERICAL_FAILURE`.
7. Iterate the Laguerre–Conway step δ = 5F / (F′ + sign(F′)·√|16F′² − 20F·F″|). If χ − δ leaves the open bracket, replace it with the bracket midpoint and count a bisection. Update the bracket from the sign of the residual. Stop when |δ| ≤ relativeTolerance·|χ|, or when the bracket ends are adjacent doubles (`Math.nextUp(lo) >= hi`). If the step count reaches maxIterations, return `SOLVER_NOT_CONVERGED`.
8. Compute U0..U3, f, g, r, ḟ and ġ (D2), and form the final state.
9. If the final state is non-finite, or |fġ − ḟg − 1| exceeds 1e-6 relative to max(|fġ|, |ḟg|), return `NUMERICAL_FAILURE`. This is a gross-error guard, not an accuracy test.
10. Apply the near-radial rule (D9). Note that it checks the endpoints too.
11. Compute the final invariants and drifts, and return `Success`.

Delete `SmokeTest.java`.

### Milestone 4 — verification

Create the following in `core/src/test/java/spacemod/orbit/`:

- `ReferenceFixtures.java`: a CSV loader that uses `Double.parseDouble`.
- `AccuracyLimits.java`: one implementation of the D6 and D7 rules. It takes the expected state, the initial state, the duration and the period, and returns the four limits. Every test that checks accuracy uses this one helper.
- `SpecReferenceCasesTest`: the task document's numbers typed directly as literals, independent of the generator. Covers circular at P/4, P and 100P; elliptic at both table rows, P and 100P; hyperbolic; and parabolic. Each case runs at positive and negative duration. The negative case checks the mirror rule (x, −y, 0) / (−vx, vy, 0) against the positive expected values.
- `GeneratedReferenceTest`: a parameterised test over `spec_cases.csv`, `rotated_cases.csv`, `near_one.csv` and the 30-day rows of `long.csv`. It asserts all four D7 limits. For rotated cases it also checks agreement with R × (planar expected), with the limits plus 1e-8 m (the conditioning of rounding the rotated inputs).
- `EnvelopeSweepTest`: asserts the D7 limits on every row of `envelope.csv`. It prints the maximum error, in metres and in ulps of R, for each conic class.
- `RoundTripTest`: propagating by t and then by −t returns the initial state within the same limits.
- `ZeroDurationTest`: covers 0.0 and −0.0, and checks bit-identical state and preserved sign.
- `InvalidInputTest`: NaN or ±Infinity in each of the 7 inputs and in μ; μ = 0; μ < 0; zero position; overflow magnitudes. Each must produce `Failure(INVALID_INPUT)`.
- `RadialTest`: r ∥ v (outbound and inbound) and zero velocity must give `UNSUPPORTED_RADIAL`.
- `NearRadialBoundaryTest`, using `near_radial.csv`:
  - r_p = 1.01e-6·|r₀| succeeds and meets every D7 limit, including the endpoint-at-periapsis case where D6 normalisation matters.
  - r_p = 0.99e-6·|r₀| fails with `UNSUPPORTED_MIN_DISTANCE` when the span contains periapsis, and succeeds when the span ends before it.
- `SolverConvergenceTest`: on the e = 0.5 table time and on e = 1−1e-6 at 1 day, it loosens `relativeTolerance` through {1e-2, 1e-4, 1e-8, 1e-12, default}, and separately caps `maxIterations` at 1, 2, 3, …. It asserts that the position error is non-increasing as the tolerance tightens and reaches the D7 limit at the default. It prints the error sequence, which shows the expected super-linear drop and then a plateau at the rounding floor.
- `ChainedStepTest` (D13): for circular, elliptic (e = 0.5) and hyperbolic, it chains steps for 1 day, recording at 1 s, 1 min, 1 h and 1 day the distance to the single-call result and to the reference. It asserts the D7 limits at each checkpoint and prints the growth table. Its companion `ChainedStepSlowTest` (tag `slow`) runs 30 days and reports only.
- `DeterminismTest`:
  - The whole envelope fixture, propagated twice sequentially, gives bit-identical results.
  - Propagating it once on a parallel stream gives the same result as sequential.
  - A SHA-256 fingerprint of all output bits is compared with a constant committed in the test. The constant is recorded the first time the test passes; any change to it must be a deliberate numerical change with a Decision Log entry.
- `LongDurationReportTest` (tag `slow`): runs the ±1 year rows and prints the errors, with no assertion.

### Milestone 5 — performance

Create `core/src/jmh/java/spacemod/orbit/bench/PropagatorBenchmark.java` with three JMH benchmarks: `referenceMix` (all `spec_cases` rows, cycled), `envelope` (all 2000 `envelope.csv` rows, cycled) and `chainedStep` (one 1/20 s step from an evolving state). A `@State(Scope.Thread)` class holds the fixtures. Each method returns the result so it cannot be eliminated as dead code.

Settings are `@BenchmarkMode({AverageTime, SampleTime})`, `@OutputTimeUnit(NANOSECONDS)`, `@Fork(3)`, `@Warmup(iterations = 5, time = 1 s)` and `@Measurement(iterations = 10, time = 1 s)`.

Also add a `mathVsStrictMath` benchmark that compares a sin/cos/sinh/cosh mix, for D5.

Create `core/src/test/java/spacemod/orbit/AccuracyReport.java` (tag `slow`). It prints the maximum and median position and velocity errors, energy drift and angular-momentum drift, plus the mean iterations, over exactly the same `envelope` and `referenceMix` workloads. This way, performance is reported together with the accuracy achieved on the same workload.

Record the hardware, OS, JDK, JVM flags, `JAVA_TOOL_OPTIONS`, the commands and the results in `docs/orbit-engine.md`. Then set the D14 threshold and log it.

### Milestone 6 — CLI and documentation

Create `core/src/main/java/spacemod/orbit/cli/PropagateCli.java`. It takes the arguments `--mu`, `--r x,y,z`, `--v x,y,z` and `--dt`, plus optional `--max-iterations`, `--tolerance` and `--min-distance-fraction`. It prints exactly one JSON line with these fields:

- `status`, `failureReason`, `message`, `elapsedTime`, `position` and `velocity`
- `diagnostics`, containing every Diagnostics field

Numbers are printed with `Double.toString`, which round-trips exactly. The JSON is hand-written, with no library. The exit code is 0 on success, 2 when a propagation fails (the JSON is still printed), and 64 on argument errors (with usage text on stderr).

Write the documentation:

- `docs/orbit-engine.md`: purpose, the API by example, the CLI, the D6 and D7 targets with their justification, the D8 envelope, the near-radial rule, the determinism guarantees, the benchmark procedure and results, limitations (see below), and the advice to anchor game propagation to saved epoch states.
- `docs/decisions/CORE-01-orbital-propagation-method.md`: a short decision record with the candidates, the evidence (literature plus Milestone 2 tables), the choice and the consequences.

Update `docs/tasks/001-orbital-simulator.md`. Change its status line to point to this ExecPlan and to `docs/orbit-engine.md`, and record that the provisional targets were resolved by D6 and D7. Keep the provisional table itself for history.

Add one sentence to `docs/architecture.md` §4 "First increment", saying that the universal-variable propagator was chosen and linking the decision record.


### Milestone 7 — contract and API corrections

Scope: requester decisions P4, P5, P6 and P8; Decision Log D27–D29. Changes:

- `SolverSettings`: the compact constructor rejects `minimumDistanceFraction < 1e-6`. Update its Javadoc and the CLI usage text.
- `Diagnostics`: add `accuracyGuaranteed`.
  - It is true only if the settings are full-guarantee (`relativeTolerance ≤ 2⁻⁵¹`; `minimumDistanceFraction ≥ 1e-6`, which is always the case now) and the inputs lie inside the supported range.
  - The range: `μ ∈ [1e-2, 2e20]`, `|r₀| ∈ [10, 1.5e13]`, `e ≤ 10` and `|Δt| ≤ 2 592 000 s`.
  - `|r₀|` and `e` are tested with a relative margin of `1e-12` on the inside, so uncertain cases near the edges report false.
  - Failures report false.
- `KeplerPropagator.validate`: keep only the non-finite, `μ ≤ 0` and zero-position checks.
- The radial test uses D29. Precedence follows the spec: invalid → radial → zero duration → near-radial (Milestone 8) → solve and checks.
- Norms are computed with scaling when the plain sum of squares is outside `[2⁻⁹⁶⁰, 2⁹⁶⁰]`. A derived quantity that is not finite (`|v₀|²/μ`, `α`, `p`, the energy) gives `NUMERICAL_FAILURE` naming it.
- `Invariants` of an overflowing input are still reported, possibly infinite, for the zero-duration and radial results.
- The CLI prints `accuracyGuaranteed` in `diagnostics`.

Tests (in `core/src/test`), each failing before and passing after:

- settings rejection at `0`, `1e-7` and `Math.nextDown(1e-6)`; acceptance of `1e-6`;
- `accuracyGuaranteed` true for the spec cases, and false for each range edge exceeded and for loose tolerances;
- finite out-of-range inputs that previously returned `INVALID_INPUT` now return `NUMERICAL_FAILURE` or succeed;
- radial detection with subnormal components, for example `r = (1e-200, 0, 0)` and `v = (1e-200, 0, 0)`, where a naïve product underflows;
- a parallel-but-not-exactly state that is not radial.

Commit: `CORE-01: contract and API corrections (M7)`.

### Milestone 8 — exact near-radial classification before the solve

Scope: D30; fixes C1 and C2.

- Add package-private `spacemod.orbit.NearRadialClassifier` with one entry point. It takes the inputs, `f` and the duration, and returns `INSIDE`, `OUTSIDE`, or `OUTSIDE_UNDECIDED` (the transcendental-tie case).
- Supporting package-private classes:
  - `Interval` (double, outward rounding);
  - `BigInterval` (`BigDecimal` with `RoundingMode.FLOOR` and `CEILING`);
  - Stumpff enclosures for both.
- `propagate` calls the classifier after the zero-duration check and before the solve, and removes the post-solve D9 failure path. The post-solve `minimumDistanceInSpan` is still computed for the diagnostics (D32 clamp).

Tests:

- Exact-boundary cases built so that `q(c) = 0` exactly, or is off by one ulp of an input. Example: a periapsis state with `|r₀|` and `f` chosen so that `H²`, `S²` and `V²` are exact. Equality succeeds and one ulp inside fails.
- Spans whose end lies within a few ulps of the window edge in time, classified by the reference generator at 80+ digits. The generator gains a `near_radial_boundary` fixture with these decisions.
- Every C1 and C2 probe case now returns `UNSUPPORTED_MIN_DISTANCE`. The probes are re-run from the scratchpad and the counts recorded in Surprises & Discoveries.
- A counter test (package-private hook) shows that the `BigInterval` path runs only for constructed near-tie cases, and never across the envelope fixture.

Commit: `CORE-01: exact near-radial classification before the solve (M8)`.

### Milestone 9 — near-radial flyby accuracy

Scope: C3; D31.

Steps:

1. Extend `tools/reference/generate_reference.py` with fixtures `near_radial_hyperbolic` and `near_parabolic_radial`. They cover `r_p/|r₀| ∈ (1e-6, 1e-2]`, `e ∈ (1, 10]`, near-parabolic ellipses and hyperbolas, and spans that start inbound, pass periapsis and end outbound at 1.2–3× `t_p`. Each row carries κ. Rerun the self-checks.
2. Run them and the C3 probe against the current engine and record the failures.
3. Implement D31 and tune the threshold on these populations. Accept when:
   - every new fixture row meets the spec limits (position and velocity against the reference, energy with F1, angular momentum);
   - the C3 probe has no case over the limits;
   - no existing fixture regresses.
4. If some cases cannot meet the limits after this, record the evidence and ask the requester. Never loosen a limit.

Commit: `CORE-01: near-radial flyby accuracy (M9)`.

### Milestone 10 — success postconditions

Scope: D32 and P7.

- Add the checks at the end of `propagate`.
- Measure the anomaly-consistency maxima on every fixture and on 300,000 random in-range cases. Set the bounds with a 16× margin and log them in the Decision Log.

Tests:

- no in-range fixture trips a check;
- a package-private fault-injection hook (corrupting the returned state by a relative `1e-6`) produces `NUMERICAL_FAILURE` naming the check;
- the C2 state, fed through the checks directly, is refused.

Commit: `CORE-01: success postconditions (M10)`.

### Milestone 11 — test allowances, documentation and re-validation

Scope: D33 and C4.

- Update `AccuracyLimits` and the reports.
- Re-record the determinism fingerprint, with a Decision Log entry, because the diagnostics and the near-radial paths change.
- Update the documentation:
  - `docs/orbit-engine.md`: supported range and the guarantees per setting, `accuracyGuaranteed`, failure taxonomy, exact classification, postconditions, and limitations stated from evidence, not from fixtures alone (C4);
  - the decision record's consequences.
- Run `:core:test`, `:core:slowTest` and `:core:comparisonTest`, and a provisional JMH run.
- Report the results, labelled provisional because the idle-machine baseline is the requester's (P9).

Commit: `CORE-01: allowances, documentation and re-validation (M11)`.

Acceptance tests are not read, edited or committed by the implementer. Once Milestone 11 is done, the implementer submits a candidate and the verification agent evaluates it (`docs/verification/README.md` §6).

## Concrete Steps

All commands run from `/Users/aarush/dev/space-mod` (the repository root) in zsh on macOS. Set the JDK first, in every new shell:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export PATH="$JAVA_HOME/bin:$PATH"
    java -version        # expect: openjdk version "21.0.x"

Milestone 0 (wrapper bootstrap, done once):

    brew install gradle                      # or unzip a gradle-9.x-bin.zip under $TMPDIR
    gradle wrapper --gradle-version <9.x> --distribution-type bin \
        --gradle-distribution-sha256-sum <sha from gradle.org/release-checksums>
    ./gradlew --version                      # prints Gradle 9.x, JVM 21
    ./gradlew :core:test                     # BUILD SUCCESSFUL, 1 test passed

Milestone 1:

    python3 -m venv tools/reference/.venv
    tools/reference/.venv/bin/pip install -r tools/reference/requirements.txt
    tools/reference/.venv/bin/python -I tools/reference/generate_reference.py
    # expect: "self-check: spec tables OK (N rows), odefun cross-check OK (30 rows)"
    git diff --stat core/src/test/resources/reference   # second run: no changes

Milestone 2: run `./gradlew :core:comparisonTest -i` and copy the printed table into Surprises & Discoveries.

Milestones 3–4: run `./gradlew :core:test` (expect BUILD SUCCESSFUL with all tests passed), then `./gradlew :core:slowTest -i` (prints the chained 30-day and 1-year tables).

Milestone 5: run `./gradlew :core:jmh`. Results go to `core/build/results/jmh/results.txt`, and the score lines are copied into `docs/orbit-engine.md`.

Milestone 6:

    ./gradlew -q :core:run --args="--mu 3.986004418e14 --r 7000000,0,0 --v 0,7546.053290107542,0 --dt 5828.516637686015"
    {"status":"SUCCESS","failureReason":null,...,"position":[7000000.0000…,…],...}
    ./gradlew -q :core:run --args="--mu 0 --r 1,0,0 --v 0,1,0 --dt 1"; echo $?
    {"status":"FAILURE","failureReason":"INVALID_INPUT","message":"mu must be > 0",...}
    2

Commit at the end of each milestone, with a message such as `core: universal-variable Kepler propagator (ExecPlan 001 M3)`.


## Validation and Acceptance

The task is accepted when all of the following can be observed:

- `./gradlew :core:test` passes headlessly on a machine with only JDK 21 and network access for the Gradle distribution. No Minecraft, NeoForge or mod artifact appears on any classpath; check with `./gradlew :core:dependencies`, which lists only JUnit and JMH, in test and jmh configurations.
- (Amended after the audit; the task spec's behavioral contract is authoritative.) Every row of every reference fixture meets the spec's accuracy targets, with allowances computed from the reference (D33). That covers all analytical reference cases, both signs of duration, the 3-D rotations, e in {0.97, 1±1e-3, 1±1e-6, 1}, 30-day spans and the 2000-case envelope. Energy and angular-momentum drift meet the spec limits, including the approved rounding terms (D15, F1).
- Parabolic trajectories are supported. The task's parabolic row at t = 1749.1695426339586 s returns (0, 1.4e7, 0) within 0.01 m.
- Invalid inputs, radial starts and spans that pass inside 1e-6·|r₀| produce the specified `Failure` reasons, in the specified precedence, with no state. The near-radial decision is exact for the represented inputs (D30). Out-of-range finite inputs are never `INVALID_INPUT` (D28).
- Every `Success` satisfies the P7 postconditions; `accuracyGuaranteed` is reported per D27.
- Chained 1/20 s steps meet D7 at 1 s, 1 min, 1 h and 1 day, and the growth table is printed.
- Determinism: repeated and parallel runs are bit-identical, and the fingerprint matches.
- Solver convergence: the printed error sequence decreases and plateaus.
- Performance: running `./gradlew :core:jmh` with the documented settings gives a mean `envelope` score at or below the D14 threshold. The accompanying accuracy report gives errors within D7.
- `docs/orbit-engine.md` and the decision record exist, and state the algorithm, the targets, the envelope and the limitations.
- The verification agent's final evaluation of the candidate passes (`docs/verification/README.md` §6), without any edit to `acceptance/` by the implementer.

Tests that fail before and pass after: every test in Milestone 4 fails to compile or fails before Milestone 3 exists. `NearRadialBoundaryTest` specifically demonstrates D6. It fails if `energyDrift` is computed with μ/|r₀|.


## Idempotence and Recovery

All steps are additive and can be re-run safely. The reference generator is deterministic (fixed seed, fixed row order), so re-running it leaves the fixtures unchanged. If they do change, investigate before committing.

Regenerating the wrapper is harmless. `./gradlew clean` removes all build output. The venv under `tools/reference/.venv` is ignored by Git and can be deleted at any time.

If a milestone fails halfway, the previous milestone's commit is a known-good state; `git stash` or `git restore` back to it. Never edit `acceptance/` and never weaken a D7 limit to make a test pass. If a limit truly cannot be met, record the evidence in Surprises & Discoveries and ask the user.


## Artifacts and Notes

The rounding-floor experiment behind D6 (planning, 2026-12-13):

    f       worst energy error / (mu/|r0|)   mean
    1e-4    4.30e-12                         1.28e-12
    1e-5    5.59e-11                         1.02e-11
    1e-6    4.88e-10                         1.41e-10
    1e-7    4.36e-09                         1.36e-09

The reference machine for benchmarks is an Apple M5 Pro (arm64), running macOS 26.6.2 with Temurin 21.0.13.1+2 and `JAVA_TOOL_OPTIONS=-Djava.net.preferIPv4Stack=true`. Record the exact JVM flags that JMH reports.

Known limitations, which go in `docs/orbit-engine.md`:

- The model is two-body only: a point-mass central body with no radius, so surface impact is not detected.
- Purely radial trajectories are rejected, and so are spans passing inside 1e-6·|r₀|.
- Accuracy is verified only inside the D8 envelope and up to 30 days.
- Chained calls accumulate a random-walk rounding error. Anchor to epochs in game code.
- Cross-platform bit-identity is expected under D5 but has been verified only on the reference platform.

Unresolved technical risks:

- The near-radial success case at 1.01e-6 might miss the velocity limit near periapsis. There the speed is about 1e7 m/s, so 1e-5 m/s is a relative error of about 1e-12, which is roughly 1e4 ulps. The margin is expected to be adequate but is unmeasured.
- Angular-momentum drift for near-radial orbits is amplified by |r||v|/|h|, which can reach about 1e3, leaving a margin of about 100×.
- The chained-step bias could be systematic rather than random. D13's limit tests for this.
- StrictMath could cost more than 25% in speed (D5).
- The JUnit, JMH and Gradle versions are chosen at implementation time and must be recorded.


## Interfaces and Dependencies

There are no runtime dependencies. Test dependencies are JUnit Jupiter, through its BOM. Benchmark dependencies are JMH, through the `me.champeau.jmh` plugin. The tooling dependency is Python 3 with mpmath, used offline to regenerate fixtures only.

At the end of Milestone 3, `core/src/main/java/spacemod/orbit/` must provide:

    public record Vector3(double x, double y, double z) { ... }
    public record StateVector(Vector3 position, Vector3 velocity) { }
    public record SolverSettings(int maxIterations, double relativeTolerance,
                                 double minimumDistanceFraction) {
        public static final SolverSettings DEFAULT = ...; }
    public record Invariants(double specificEnergy, Vector3 angularMomentum) {
        public static Invariants of(StateVector s, double mu) { ... } }
    public enum FailureReason { INVALID_INPUT, UNSUPPORTED_RADIAL,
        UNSUPPORTED_MIN_DISTANCE, SOLVER_NOT_CONVERGED, NUMERICAL_FAILURE }
    public enum Conic { ELLIPTIC, PARABOLIC, HYPERBOLIC }
    public record Diagnostics(String algorithm, SolverSettings settings, int iterations,
        int bisections, long revolutionsSkipped, Conic conic, double keplerResidualSeconds,
        double lagrangeIdentityResidual, Invariants initial, Invariants finalInvariants,
        double energyDrift, double angularMomentumDrift, double minimumDistanceInSpan) { }
    public sealed interface PropagationResult {
        Diagnostics diagnostics();
        record Success(StateVector state, double elapsedTime, Diagnostics diagnostics)
            implements PropagationResult { }
        record Failure(FailureReason reason, String message, Diagnostics diagnostics)
            implements PropagationResult { } }
    public final class KeplerPropagator {
        public KeplerPropagator();
        public KeplerPropagator(SolverSettings settings);
        public PropagationResult propagate(StateVector initial, double mu, double duration); }

This API and the CLI's JSON fields are the contract on which the independent acceptance suite can rely. Change them only with a Decision Log entry.

Sources cited as evidence:

- Stumpff, *Himmelsmechanik* (1959).
- Goodyear, Astronomical Journal 70:189 (1965).
- Battin, *An Introduction to the Mathematics and Methods of Astrodynamics* (AIAA 1987), chapter 4.
- Danby, *Fundamentals of Celestial Mechanics* (1988).
- Vallado, *Fundamentals of Astrodynamics and Applications*, 4th edition (2013), algorithm 8.
- Conway, Celestial Mechanics 39:199–211 (1986).
- Wisdom & Hernandez, MNRAS 453:3015 (2015).
- Brouwer, Astronomical Journal 46:149 (1937).
- Rein & Spiegel, MNRAS 446:1424 (2015).
- Rein & Tamayo, MNRAS 452:376 (2015).
- Wisdom & Holman, Astronomical Journal 102:1528 (1991).
- Hairer, Lubich & Wanner, *Geometric Numerical Integration* (2006).
- Jeannerod, Louvet & Muller, Mathematics of Computation 82 (2013), on Kahan's 2×2 determinant algorithm.
- OpenJDK JEP 306, and the Java SE `StrictMath` specification.

All the knowledge needed to implement this plan is written out above. The sources justify the choices; you do not need to read them to follow the plan.


Revision note (2026-12-13): initial version written during planning. It incorporates the user's decision D6, made in response to the measured rounding floor.

Revision note (2026-12-13, implementation): Milestones 1–6 implemented. Added D15–D26: D15 and D16 are the user's decisions on the envelope failures; D19 was reverted; D26 adapts to the roadmap conventions that `CLAUDE.md` introduced during implementation. Added the Milestone 2 table and the chained-step and near-radial findings to Surprises, and wrote Outcomes.
Revision note (2026-12-13, implementation): recorded the result of the reference generator's self-check run.
Revision note (2026-12-13, implementation, after the requirements audit): added Milestones 7–11 and D27–D33 to implement the requester's decisions P1–P9 and F1 and corrections C1–C4; updated Progress and Validation. Outcomes written before the audit overstate envelope accuracy (C4) and will be rewritten in Milestone 11.
Revision note (2026-12-14, implementation, candidate preparation): recorded the contract revision; replaced the superseded "first engineering deliverable" wording, the architecture section number for multiplayer, and the requester-runs-acceptance step (the verification agent does this now); added D35 on the blocked merge.
Revision note (2026-12-14, implementation): `main` merged; D35 and Progress updated.
Revision note (2026-12-14, implementation, after R001): added D36, the two R001 observations and the C2 progress entry.
