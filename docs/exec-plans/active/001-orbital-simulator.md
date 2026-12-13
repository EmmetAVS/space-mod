# Build a headless, deterministic two-body orbit propagator (Task 001)

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root. Read `PLANS.md` before you change this file.


## Purpose / Big Picture

After this work, anyone with a JDK 21 can clone the repository and run one Gradle command, with no Minecraft or mod code involved. Given a spacecraft's position and velocity, the gravitational parameter of a planet or star, and a time span that may be positive, zero or negative, the engine returns where the craft will be and how fast it will be moving. It also returns diagnostics that let a reviewer check the answer without reading the code. It handles circular, elliptical, parabolic and hyperbolic paths, including those whose eccentricity is very close to 1. It refuses explicitly any input it cannot answer correctly. It returns bit-identical answers every time on the same build and runtime.

To see it working, run from the repository root:

    ./gradlew -q :core:run --args="--mu 3.986004418e14 --r 7000000,0,0 --v 0,7546.053290107542,0 --dt 5828.516637686015"

This prints one line of JSON. It reports status `SUCCESS`, a position within a centimetre of `(7000000, 0, 0)` (one full circular orbit), and the energy and angular-momentum diagnostics. `./gradlew :core:test` runs the verification suite headlessly.

This is the first engineering deliverable named in `docs/vision.md`. Later work, such as on-rails time warp for inactive craft, patched-conic trajectory planning and drift steps inside future numerical integrators, builds on this propagator.


## Progress

- [x] (2026-12-13) Research and planning: read the task, vision, architecture and PLANS.md; surveyed methods; measured the rounding floor near the minimum distance; recorded decisions D1–D14.
- [x] (2026-12-13) Plan saved to `docs/exec-plans/active/001-orbital-simulator.md` for review; implementation not started.
- [ ] Milestone 0: generate the Gradle wrapper; create an empty `core` project with one passing smoke test.
- [ ] Milestone 1: high-precision reference generator (`tools/reference/`), with fixtures committed and the generator self-checked against the task document's tables.
- [ ] Milestone 2: comparison spike for numerical integrators (RK4, velocity Verlet), with the evidence recorded in Surprises & Discoveries.
- [ ] Milestone 3: production universal-variable propagator, input validation and the near-radial rule.
- [ ] Milestone 4: full verification suite (reference cases, conservation, near-1, 3-D, negative durations, invalid inputs, near-radial boundary, chained small steps, solver convergence, determinism).
- [ ] Milestone 5: JMH performance baseline; set the throughput threshold; produce the accuracy report on the same workload.
- [ ] Milestone 6: command-line interface, engine documentation, decision record, architecture and task-status updates, final full validation.
- [ ] After acceptance: move this file to `docs/exec-plans/completed/`.


## Surprises & Discoveries

- Observation: under the task's own energy metric, the provisional minimum-distance fraction 1e-6 and the energy-drift limit 1e-10 conflict. A state that sits at 1e-6·|r₀| near periapsis, with each coordinate perturbed by up to half a unit in the last place (a "ulp", the gap between adjacent doubles), already shows an energy error of about 1.4e-10 on average and 4.9e-10 at worst, when divided by μ/|r₀|. No implementation can do better than the rounding of its own output. Repeating the measurement at other fractions gave 1e-4: worst 4.3e-12; 1e-5: worst 5.6e-11; 1e-7: worst 4.4e-9. The floor scales as about 5e-16 / f.
  Evidence: a planning-time Python experiment. It took 3000 random directions at r = f·7e6 m with near-escape speed and perturbed the state by one rounding. It computed the energy difference exactly with `fractions.Fraction` and printed `1e-06 worst=4.88e-10 mean=1.41e-10`. Resolved by D6.
- Observation: the circular-orbit inputs in the task document are self-consistent in double precision: sqrt(μ/7e6) = 7546.053290107542 and 2π·sqrt(7e6³/μ) = 5828.516637686015.
  Evidence: the same experiment printed `7546.053290107542 5828.516637686015`.
- Observation: no JDK is on `PATH`, and `/usr/libexec/java_home` fails, but Temurin 21.0.13.1 is installed at `/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home`. The environment sets `JAVA_TOOL_OPTIONS=-Djava.net.preferIPv4Stack=true`. No Gradle is installed. Python 3.15.2 is available, without mpmath.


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
  Rationale: since JDK 17 (JEP 306), all Java floating-point arithmetic is strict IEEE 754. `Math`'s transcendental functions may still differ by an ulp between JVM builds and processors, because the JIT may use platform intrinsics. `StrictMath` is specified to return the fdlibm results exactly on every platform. `fma` and `sqrt` are correctly rounded by specification. The task only demands determinism within one environment. Determinism across platforms comes almost free, though, and a future multiplayer server and client may need it (architecture §8). Milestone 5 measures the cost. If StrictMath costs more than 25% in throughput, revisit this decision with the numbers.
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


## Outcomes & Retrospective

(To be written at the end of each milestone.)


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

Each CSV row holds: `id, mu, rx, ry, rz, vx, vy, vz, dt, ex_rx, ex_ry, ex_rz, ex_vx, ex_vy, ex_vz, conic, period_or_nan, note`. All numbers are written with 17 significant digits, so they round-trip exactly to doubles.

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
- `docs/decisions/0001-orbital-propagation-method.md`: a short decision record with the candidates, the evidence (literature plus Milestone 2 tables), the choice and the consequences.

Update `docs/tasks/001-orbital-simulator.md`. Change its status line to point to this ExecPlan and to `docs/orbit-engine.md`, and record that the provisional targets were resolved by D6 and D7. Keep the provisional table itself for history.

Add one sentence to `docs/architecture.md` §4 "First increment", saying that the universal-variable propagator was chosen and linking the decision record.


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
- Every row of every reference fixture meets the D7 limits. That covers all analytical reference cases, both signs of duration, the 3-D rotations, e in {0.97, 1±1e-3, 1±1e-6, 1}, 30-day spans and the 2000-case envelope. Energy drift (D6) and angular-momentum drift are at most 1e-10 everywhere.
- Parabolic trajectories are supported. The task's parabolic row at t = 1749.1695426339586 s returns (0, 1.4e7, 0) within 0.01 m.
- Invalid inputs, radial starts and spans that pass inside 1e-6·|r₀| produce the specified `Failure` reasons, with no state.
- Chained 1/20 s steps meet D7 at 1 s, 1 min, 1 h and 1 day, and the growth table is printed.
- Determinism: repeated and parallel runs are bit-identical, and the fingerprint matches.
- Solver convergence: the printed error sequence decreases and plateaus.
- Performance: running `./gradlew :core:jmh` with the documented settings gives a mean `envelope` score at or below the D14 threshold. The accompanying accuracy report gives errors within D7.
- `docs/orbit-engine.md` and the decision record exist, and state the algorithm, the targets, the envelope and the limitations.
- When the separately maintained `acceptance/` suite is present, `./gradlew test` (all projects) passes without any edit to `acceptance/`.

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
