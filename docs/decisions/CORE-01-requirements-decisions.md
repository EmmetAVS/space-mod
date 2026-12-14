# CORE-01 requirements decisions: proposals for approval

Roadmap node: CORE-01 (status in `docs/roadmap.md`). Follows `CORE-01-requirements-audit.md`; its findings C1–C4 stand unchanged. Prepared 2026-12-13.

All decisions below (P1–P9 and F1) are approved by the requester. P4, P8 and P9 were approved in the resolution request; P1, P2, P3, P5, P6 (including rejecting `minimumDistanceFraction < 1e-6` and adding `accuracyGuaranteed`), P7 and F1 were approved on 2026-12-13 in reply to these proposals. A1–A4 from the audit are approved earlier and unchanged. The binding wording is in the task spec.

Nothing here changes production code or acceptance tests. The binding contract is in `docs/tasks/001-orbital-simulator.md`.

## References used

| Reference | What it contributes |
| --- | --- |
| Orekit development and validation guidelines, <https://test.orekit.org/site-orekit-latest/guidelines.html> | Reference values should "come from available published references". Validate by several methods, then keep the results as non-regression tests with "an intentionally very small tolerance", reviewed by a human before any loosening. Cover "realistic operational cases but also contingency cases". |
| NASA JPL NAIF SPICE, `CONICS` and `PROP2B`, <https://naif.jpl.nasa.gov/pub/naif/toolkit_docs/FORTRAN/spicelib/conics.html> | `PROP2B` "uses a universal variables formulation", the same family as D1. It signals distinct errors for distinct causes: invalid input (`NONPOSITIVEMASS`, `ZEROPOSITION`, `ZEROVELOCITY`), unsupported geometry (`NONCONICMOTION`, when the cross product "has squared length of zero"), and a separate run-time range check (`DTOUTOFRANGE`). |
| Shewchuk, adaptive-precision predicates, <https://www.cs.cmu.edu/~quake/robust.html>; *Discrete & Computational Geometry* 18:305–363 (1997) | Decide a sign exactly for the represented inputs: "do only as much work as necessary to guarantee a correct result". Evaluate fast with an error bound, and fall back to exact arithmetic only when the sign is uncertain. |
| OpenJDK JMH, <https://github.com/openjdk/jmh> | "Forking also allows to estimate run-to-run variance". Guard against dead-code elimination and constant folding. Avoid uncontrolled environments; the standalone benchmark jar is the "preferred" way to run. |
| Higham, *Accuracy and Stability of Numerical Algorithms*, 2nd ed. (SIAM 2002), §1.5–1.6 | Forward error ≲ condition number × backward error. This separates input conditioning from algorithmic error (P2). |
| Jeannerod, Louvet & Muller, *Math. Comp.* 82 (2013) | Kahan's fma-based `ab − cd` has relative error ≤ 2u, so it returns exactly zero only when the exact value is zero, unless underflow occurs (P4). |

## New finding F1: the approved energy target is infeasible in part of the range

The approved D6 metric is `|E_f − E₀| / (μ / min(|r₀|, |r_f|)) ≤ 1e-10`. It cannot be met even by the exact answer rounded to doubles for near-radial hyperbolic flybys inside the range.

- Experiment: 788 such flybys (`r_p/|r₀|` in `(1e-6, 1e-4]`, `e ≤ 10`). Each exact 80-digit answer was rounded to doubles, and its energy drift computed exactly.
- Result: 9 cases exceed `1e-10`, the worst at `3.1e-10`.
- The floor is the rounding of the output velocity: about `u·(|v|²·min(|r₀|, |r|)/μ + 1)` with `u = 2⁻⁵³`. That model bounds every case (worst ratio 0.9).
- This is the same mechanism the requester accepted for angular momentum in D15.

Proposal (part of P1, row E): energy limit `1e-10 + 1e-14·(|v_ref|²·min(|r₀|, |r_ref|)/μ + 1)`, using reference values only (P2).

- It changes nothing for the analytical reference cases, where the term is below `1e-14`.
- It is not a loosening to accommodate the engine. The C3 engine errors are 10³–10⁶× above this floor and remain failures.

## P1: consolidated targets for approval

All error measures compare against the exact solution for the represented inputs (P2).

| # | Item | Proposed value | Rationale | Feasibility (evidence) | Relevance to intended workloads |
| --- | --- | --- | --- | --- | --- |
| A | Position error, ellipses | `0.01 m × clamp(N,1,100) + 1e-14·R + 8κ_pos` | Matches the original 0.01 m at 1 period and 1 m at 100 periods. Linear in between, because an analytical propagator's error is an along-track phase error that grows with time. | Envelope ellipses use at most 9% of the limit; analytical cases ≤ 1.8e-6 m; ±1 year in LEO ≤ 1e-4 m. | 1 m is one block, the scale of rendezvous and docking. 100 LEO periods is about 6.7 days of time warp. |
| B | Velocity error, ellipses | `1e-5 m/s × clamp(N,1,100) + 1e-14·V + 8κ_vel` | Original values at 1 and 100 periods; same scaling. | Same runs, within limits. | Velocity error of 1e-5 m/s is about 1 m of drift per day. |
| C | Parabolas and hyperbolas | `0.01 m` and `1e-5 m/s` (one-period limits) at every duration up to the required span, plus the same relative and κ terms | Stricter than the original "100-period limits". Gives equal treatment across e = 1: an e = 1 − 1e-6 ellipse never reaches N = 1 within 30 days. | Hyperbolic envelope cases use at most 21% of the limit, except near-radial flybys (C3, to be fixed). | Escape and capture trajectories, lunar and planetary flybys. |
| D | Relative terms `1e-14·R`, `1e-14·V` | about 90u | At 100 AU adjacent doubles are 0.002 m apart, so an absolute 0.01 m limit would be 5 ulps. The term adds ≥ 10% to the limit only when R ≳ 1e11 m (0.7 AU). | Rounding the output alone costs about `u·R`. | Interplanetary distances. Negligible in the Earth–Moon system (R ≤ 4e8 m adds ≤ 4e-6 m). |
| E | Energy drift | `1e-10 + 1e-14·(\|v_ref\|²·min(\|r₀\|,\|r_ref\|)/μ + 1)`, normalised by `μ/min(\|r₀\|,\|r_ref\|)` | Approved D6 normalisation plus an output-rounding term (F1). | Exact rounded answers stay within 0.9 of the term. Engine: analytical cases ≤ 1.6e-16; envelope ≤ 9.4e-14. | Conservation of orbital energy, as displayed to players and used by planners. |
| F | Angular-momentum drift | `1e-10 + 1e-14·\|r_ref\|·\|v_ref\|/\|h₀\|` | Approved D15, using reference values (P2). | The rounded reference itself needs the term (up to 5e-3 for far-out hyperbolas). | Orbit plane and shape for planning. |
| G | Conditioning allowance | `8κ` (approved D16), justified in P2 | Bounds the forward effect of a 1-ulp componentwise backward error. | Worst envelope case uses 21% of the total limit. | Matters only for ill-conditioned cases: very many revolutions, far-out hyperbolas, endpoints at a deep periapsis. |
| H | Required span | ±30 days with pass limits; ±1 year reported only | Original requirement. | ±1 year measured on 12 analytical rows: ≤ 1e-4 m. | **Option H′**: interplanetary transfers take 0.5–3 years. Requiring ±1 year needs a 1-year envelope fixture first. Recommendation: approve 30 days now, and add H′ as a later tightening node. |
| I | Supported range | μ ∈ [1e-2, 2e20] m³/s²; \|r₀\| ∈ [10 m, 1.5e13 m]; e ∈ [0, 10]; \|Δt\| per H | μ spans a 100 m rubble-pile asteroid (about 0.07) to above the Sun (1.327e20). \|r₀\| spans close proximity at 10 m to 100 AU. e ≤ 10 covers any realistic flyby. | Covered by 2000 random cases, but near-radial hyperbolas fail today (C3). Fixtures must sample each conic × near-radial explicitly (audit S4). | Earth–Moon, then the solar system and small bodies, per `docs/vision.md`. |
| J | Near-radial threshold | `f = 1e-6` (approved), decided exactly for the represented inputs (P3) | Below about 1e-5·\|r₀\| the energy floor grows as about 5e-16/f; 1e-6 is the approved compromise. | Spans down to 1e-6 pass after the F1 term. | A path within 1e-6·\|r₀\| of the centre is inside any real body (7 m from Earth's centre, starting in LEO). Impact detection is deferred. |
| K | Parabolic support | Supported, including exactly parabolic double inputs | Universal variables are continuous through e = 1 (D1; SPICE `PROP2B` uses the same family). | Exact-parabola fixtures pass; the task's parabolic row is within limits. | Escape at exactly escape speed; near-parabolic comets. |
| L | Chained 1/20 s steps | At 1 s, 1 min, 1 h and 1 day, the same limits as one call of that duration; 30 days reported | 20 ticks per second, chained between saves. | 1 day: 2.2e-5 m against a 0.15 m limit; 30 days: 2.8e-3 m (reported). | Per-tick propagation of active craft. Documentation recommends anchoring to saved epochs. |
| M | Performance | Workload: the 2000-case envelope, single-threaded, mean time per call. Ceiling 2.5 µs. Regression threshold 1.5 × idle baseline (P9). Also report a game-representative mix. | 1000 craft × 20 ticks/s using 5% of a 50 ms tick gives 2.5 µs per call. The envelope is a worst-case mix and not game-like, hence the extra report. | Measured envelope mean is about 0.4 µs, 6× under the ceiling (P9 below). | On-rails time warp of many inactive craft; per-tick stepping of active ones. |

P1 approves rows A–M as written, including F1 (row E) and the recommendation on H (30 days required; ±1 year a possible later tightening).

## P2: acceptance allowances come from the reference, not the candidate

**Rule.** Every acceptance allowance is a function of the represented inputs and the independently computed reference: `R`, `V`, `min(|r₀|, |r_ref|)`, `|r_ref||v_ref|/|h₀|`, `|v_ref|`, and κ. The candidate's output enters only as the quantity being measured. A wrong output therefore cannot widen its own tolerance.

**Acceptance tolerances and runtime diagnostic thresholds are different things.**

| | Acceptance tolerance | Runtime threshold (P7) |
| --- | --- | --- |
| Purpose | Decides whether the engine is correct | Lets the engine refuse to return a state it can detect is wrong |
| Inputs | Inputs and reference | Inputs and the engine's own output (no reference exists at run time) |
| Where | Independent acceptance tests and the reference generator | Inside `propagate`, reported in `Diagnostics` |
| Strictness | The targets in P1 | Looser by a margin (`k = 16`), so that a correct result is never refused |

**Why 8κ, independently justified.** Let `y(x)` be the exact final position (or velocity) as a function of the eight inputs `x = (μ, r₀, v₀, Δt)`. Define `κ_i = |y(x with x_i → next double up) − y(x)|`. To first order this is `|∂y/∂x_i|·ulp(x_i)`: the change in the exact answer when input `i` moves by one ulp. Suppose an algorithm returns the exact answer for inputs perturbed by at most one ulp each, i.e. a componentwise backward error of one ulp. Then its forward error is at most `Σ κ_i ≤ 8·max κ_i` (Higham §1.5–1.6).

- The `8κ` term is therefore the error budget for **input conditioning**. A good double-precision algorithm cannot avoid it, because it must round derived quantities such as `α`, `|r₀|` and the period at its first step. No algorithm is credited with more than one ulp of backward error per input.
- Everything else is **algorithmic error**. Its budget is the absolute terms (`0.01 m`, `1e-5 m/s`, scaled by duration) plus the output-rounding terms (`1e-14·R`, `1e-14·V`, F1, D15).
- Recommendation for reporting:
  - acceptance reports should list, per failing or near-failing case, the error, the algorithmic budget and `8κ` separately;
  - a pass that needs more than half of `8κ` is flagged for review;
  - κ is computed only by the reference tool, at no fewer than 40 significant digits, never by the engine.
- A tighter alternative is `2·Σκ_i`. It differs from `8·max κ_i` only when one input dominates. Not recommended now: it would change an approved rule without evidence that it matters.

## P3: exact boundary classification for the represented inputs

**Proposed rule.** Let `f` be the double nearest `1e-6` (the configured value, P6), and let `c = f·|r₀|` computed exactly. A span fails with `UNSUPPORTED_MIN_DISTANCE` if and only if the exact minimum distance over the closed span, `d_min`, satisfies `d_min < c` for the represented inputs. Equality succeeds. There is no tolerance band, so the supported physical domain is exactly the specified one.

**Decision procedure.** This is an adaptive filter with an exact fallback, after Shewchuk.

1. **Periapsis below the threshold?** `r_p < c` is an algebraic predicate in the inputs.
   - `r_p = |h|²/(μ(1+e))`, with `e² = 1 − α|h|²/μ`.
   - Squaring both sides (with the sign conditions handled) reduces it to the sign of a polynomial in the exact rational inputs and `|r₀|²`.
   - Evaluate in double with an error bound. Use exact `BigInteger` or rational arithmetic only when the result is within the bound.
   - Measured: the engine's double `r_p` has a worst relative error of 8.6u over 19,948 near-boundary states. With a fallback band of 2⁻⁴⁰ (about 900× that), exact arithmetic is needed for about 1 in 10¹² random inputs.
   - If `r_p ≥ c`: the span succeeds. Decided.
2. **Is a periapsis passage inside the span?** The direction of travel comes from the sign of `r₀·v₀` (algebraic, so exact). The time `t_p` to periapsis is transcendental.
   - Compare `t_p` with `Δt`, and for ellipses with `Δt − kP`, using a rigorous error bound.
   - If the comparison is ambiguous, `|Δt − t_p|` is within that bound, so the span ends essentially at periapsis. The endpoint distance then exceeds `r_p` only by a second-order amount, `½·r̈·(Δt − t_p)²`, which leaves it below `c` unless `r_p` is itself within that amount of `c`.
   - Only in that doubly ambiguous case, escalate to higher precision: double-double first, then arbitrary precision.
3. **No passage inside the span:** compare the endpoint distance `|r(Δt)|` with `c` using the solver's error bound, escalating precision only when ambiguous.

The cost is negligible in practice. The exact paths run only for inputs within a few hundred ulps of the boundary.

For acceptance tests: classify each case with the reference tool at ≥ 80 digits. Cases may lie arbitrarily close to the boundary, provided the reference itself decides them; exclude only cases where 80 digits cannot.

**Not recommended:** a relative tolerance band of 1e-9 (the audit's first suggestion). It would make the supported domain implementation-defined.

## P4: purely radial (approved)

`UNSUPPORTED_RADIAL` if and only if `r₀ × v₀ = 0` exactly for the represented doubles. A nearly radial state is subject to the near-radial rule.

Implementation note: Kahan's fma difference of products returns exactly zero if and only if the exact value is zero, unless products underflow (Jeannerod et al. 2013). When any product component may be subnormal, the zero test must fall back to exact arithmetic.

SPICE `PROP2B` makes the same distinction (`NONCONICMOTION` for a cross product of "squared length of zero").

## P5: invalid input versus out-of-range input versus numerical failure

| Situation | Reason | Notes |
| --- | --- | --- |
| Non-finite input; `μ ≤ 0`; zero position | `INVALID_INPUT` | A caller contract violation; SPICE `NONPOSITIVEMASS`, `ZEROPOSITION`. |
| Finite inputs outside the supported range (P1 row I) | Not a failure in itself. Propagated on a best-effort basis; P7 validity postconditions still apply; `Diagnostics` reports that accuracy is not guaranteed (P6). | Analogous to SPICE's separate range check, but non-fatal. |
| An internal quantity is not representable (for example `\|r₀\|²` overflows) | `NUMERICAL_FAILURE`, naming the quantity | Not `INVALID_INPUT`. It must never happen inside the supported range, where every intermediate is far from overflow; the implementation should use scaled norms. |

Correction implied (added to the audit's list): the engine today returns `INVALID_INPUT` with "position or velocity magnitude out of range" and "magnitude out of range relative to mu" for finite inputs. Under this decision both become `NUMERICAL_FAILURE`, or succeed if scaling makes them computable.

## P6: guarantees under non-default settings

| Setting | Supported values | Guarantee |
| --- | --- | --- |
| `maxIterations` | ≥ 1 | A `Success` always carries full guarantees, because success means the stopping test passed. Lower values only make `SOLVER_NOT_CONVERGED` more likely. |
| `relativeTolerance` | `(0, 2⁻⁵¹]` (default or tighter) | Full guarantees. |
| | `(2⁻⁵¹, 1)` (looser) | **Diagnostic mode.** P7 validity postconditions hold; the accuracy targets do not, and `Diagnostics` must say so. Kept because the spec requires convergence tests on numerical control parameters. |
| `minimumDistanceFraction` | `[1e-6, 1)` | Full guarantees; the rule uses the configured value. |
| | below `1e-6`, including 0 | **Not supported. Recommendation: reject in the `SolverSettings` constructor** (`IllegalArgumentException`). Below 1e-6 the energy target is infeasible (the floor grows as 5e-16/f), and audit C2 showed what lies there. No intended workload needs it: such paths pass inside the central body, and collisions are out of scope. |

API addition proposed for approval: `Diagnostics.accuracyGuaranteed` (boolean). It is true if and only if the inputs are inside the supported range and the settings are in a "full guarantees" row. Range membership near its edges may be decided conservatively (false when uncertain). This way unsafe or exploratory settings can never silently return results that look like default-configuration results.

## P7: success postconditions, runtime checks and failure behaviour

**Postconditions of every `Success`, under any settings, inside or outside the range:**

1. The state is finite, and `elapsedTime` equals `Δt` bit for bit.
2. `minimumDistanceInSpan ≥ f·|r₀|`, as decided by P3.
3. Energy self-consistency: `|E_f − E₀| / (μ/min(|r₀|,|r_f|)) ≤ k·(1e-10 + 1e-14·(|v_f|²·min(|r₀|,|r_f|)/μ + 1))`.
4. Angular-momentum self-consistency: `|h_f − h₀|/|h₀| ≤ k·(1e-10 + 1e-14·|r_f||v_f|/|h₀|)`.
5. Anomaly consistency (proposed; to be measured during implementation):
   - the norm of the returned position equals the distance `r(χ)` implied by the solved anomaly, within a rounding bound;
   - the radial velocity `r_f·v_f/√μ` matches `σ(χ)`;
   - the Kepler residual satisfies `|F(χ)|/√μ ≤ c·u·(|Δt′| + |χ|·r_max/√μ)`.

   Together with 3–4 and the eccentricity vector, these pin all six degrees of freedom of the returned state to the solved anomaly. They catch cancellation errors such as C3, which keep the state on a plausible orbit.

If any check fails, the result is `Failure(NUMERICAL_FAILURE)`, with a message naming the check, no state, and diagnostics as specified. It is never a `Success`.

Runtime thresholds use the engine's output, because no reference exists at run time, with `k = 16`. Measured with `k = 1`, on the current engine:

| Population | Results | Over threshold | Worst ratio |
| --- | --- | --- | --- |
| Correct in-range results, random geometry | 299,993 | 0 | 0.69 |
| Near-radial flybys (C3 population) | 173,035 | 91,015 (>1), 75,999 (>10), 2,620 (>10⁴) | 6.0e4 |
| Audit C2 case | 1 | 1 | ~1e23 |

With `k = 16` no correct result comes close to refusal (a margin of 23× over the worst correct ratio), while gross errors (C2) and most C3 errors are refused. Checks 3–4 reuse invariants already computed for `Diagnostics`, so they cost about 10 flops. Check 5 adds about 20.

**These checks supplement, not replace, independent validation.** Conservation and self-consistency cannot detect an error along the orbit. That is detected only by comparing with independent reference trajectories (Orekit: references from "available published references", validated by several methods). Acceptance therefore remains reference-based (P2). The runtime checks are a safety net that converts gross internal failure into an explicit failure. C1–C3 must still be fixed, so that inside the range the guard never fires.

## P8: validation precedence (approved)

Checks apply in this order; the first that holds decides the result:

1. `INVALID_INPUT` (P5 rows 1).
2. `UNSUPPORTED_RADIAL` (P4), including zero duration.
3. Zero duration: `Success` with the initial state.
4. `UNSUPPORTED_MIN_DISTANCE` (P3), decided before any numerical solve where possible, and taking precedence over 5.
5. `SOLVER_NOT_CONVERGED` or `NUMERICAL_FAILURE` (P5, P7).

## P9: benchmark under controlled conditions (approved)

**Run 2026-12-13 20:20–20:28, recorded but not accepted as the baseline.**

Setup:

- Hardware: Apple M5 Pro (5 performance and 10 efficiency cores), 24 GB, macOS 26.6.2.
- JVM: Temurin 21.0.13.1 with default flags, run through the Gradle JMH plugin (`:core:jmh`, `--no-daemon`).
- JMH settings:
  - 3 forks; warm-up 5 × 1 s; measurement 10 × 1 s per fork (30 samples).
  - Modes: average time and sample time (percentiles).
  - Results are returned to JMH, and inputs come from non-final `@State` fields, to avoid dead-code elimination and constant folding.
- Workloads:
  - `envelope`: the 2000-case range fixture, cycled.
  - `referenceMix`: the analytical reference cases.
  - `chainedStep`: 1/20 s steps.
  - `mathMix` and `strictMathMix`: calibration loops.

| Benchmark | Mean ± 99.9% CI (ns/op) | p50 | p99 | Earlier contaminated run |
| --- | --- | --- | --- | --- |
| envelope | 344.5 ± 2.6 | 209 | 1124 | 390 ± 8 |
| referenceMix | 192.3 ± 2.1 | 167 | 417 | 208 |
| chainedStep | 138.6 ± 1.7 | 166 | 209 | 152 |
| strictMathMix | 16.1 ± 1.7 | 41 | 42 | 18.0 |
| mathMix | 17.5 ± 10.6 | ≈0 | 42 | 13.2 ± 7.7 |

Accuracy of the measured workloads is the D7 result for the same fixtures (`AccuracyReport`): envelope ellipses use at most 9% of their limit, and analytical cases are at most 1.8e-6 m. Speed was not bought with accuracy.

Why this run is not yet the baseline: the machine was not idle. The one-minute load average was 2.7 before the run and 2.9 after; no other build or generator was running from this session. The confidence intervals are tight and every result is 7–12% below the contaminated run. The `mathMix` interval is wide because its forks disagree (bimodal JIT outcome), a calibration loop only.

Recommended procedure, for the requester to run on a quiet machine:

1. Close other applications.
2. Build the JMH jar (`./gradlew :core:jmhJar`).
3. Run `java -jar core/build/libs/*-jmh.jar -f 5 -wi 5 -i 10 -prof gc` twice, at least 10 minutes apart. JMH recommends the standalone jar over build-tool runs.
4. Accept the baseline B as the larger of the two `envelope` means.
5. Set the regression threshold to 1.5 × B. `-prof gc` also confirms the allocation per call.

Provisionally, the envelope mean of about 0.34–0.39 µs is 6–7× under the 2.5 µs ceiling (P1 row M), so the ceiling is not in doubt. Only the regression threshold waits on the idle baseline.

## Corrections implied by these decisions

These are in addition to C1–C4 and are not yet implemented, as instructed:

- P5: the overflow cases return `NUMERICAL_FAILURE`, not `INVALID_INPUT` (or are made computable).
- P6: reject `minimumDistanceFraction < 1e-6`; add `Diagnostics.accuracyGuaranteed`.
- P7: add the postcondition checks.
- P3: exact boundary classification, done before the solve.
- P4: exact zero test robust to underflow.
- F1: the acceptance energy allowance gains the output-rounding term. The engine's internal test suite (`AccuracyLimits`) must switch to reference-based allowances (P2).
