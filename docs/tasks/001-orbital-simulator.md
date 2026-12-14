# Task 001 — Headless orbital simulator

Roadmap node: CORE-01. Status is recorded only in `docs/roadmap.md`.

Verification level: V2

All requirements in this document are **binding**. Decisions P1–P9 and finding F1 were approved by the requester on 2026-12-13; see [Decisions](#decisions).

## Reconciliation record (2026-12-13)

This revision reconciles the original specification with the requester's recorded decisions. It was made at the requester's instruction during the CORE-01 requirements audit (`docs/decisions/CORE-01-requirements-audit.md`), which holds the evidence for every change below.

- **Applied: explicitly approved by the requester.** Each was answered in a recorded decision; times are 2026-12-13 UTC.
  - The minimum-distance fraction is confirmed at `1e-6` (planning, 10:24).
  - Energy drift is divided by `μ / min(|r₀|, |r_f|)` instead of `μ/|r₀|` (planning, 10:24).
  - The angular-momentum drift limit gains an output-rounding term (implementation, 11:02).
  - The position and velocity limits gain a conditioning allowance, `8κ` (implementation, 11:02).
- **Approved individually on 2026-12-13 (P1), after originally being approved only as part of the whole ExecPlan** ("Implement ExecPlan 001 as outlined"):
  - the agreed position and velocity targets between 1 and 100 periods, and for orbits without a period;
  - the relative term `1e-14·R`;
  - the supported operating range;
  - parabolic support;
  - the chained-step limits;
  - the performance ceiling and the threshold rule.

- **Approved 2026-12-13: resolutions of the audit's ambiguities P2–P9 and finding F1** (`docs/decisions/CORE-01-requirements-decisions.md`).
- The original provisional table is kept, unchanged, in [History](#history-original-provisional-targets).

## Objective

Build a bounded, independently testable orbital simulation engine, separate from any Minecraft-related code. The engine should be reusable beyond this project for any restricted two-body problem within its documented range.

## Functional requirements

- Model Newtonian restricted two-body orbital mechanics in three dimensions.
- Given an initial state, a central gravitational parameter and a propagation duration, return the resulting physical state and diagnostic information.
- Support circular, elliptical, parabolic and hyperbolic trajectories. (Original text: parabolic support was conditional on robustness. It is supported, including exactly parabolic double inputs; approved P1.)
- Support negative propagation durations, returning the state that precedes the initial state by that duration.
- Apply the same accuracy targets to eccentricities near 1 as to other supported orbits. There is no excluded band around 1.
- For near-radial trajectories, fail explicitly as unsupported only if the requested time span, including its endpoints, brings the object closer to the centre than `1e-6 × |r₀|`. A closer periapsis outside the requested span is not a reason to fail. See [Near-radial rule](#near-radial-rule) for the exact contract, including which failure reason takes precedence.
- Maximize performance subject to justified, measurable accuracy requirements. Unbounded precision is not a goal.
- Be deterministic: identical inputs, settings, build and runtime environment produce identical physical results. Timing measurements are exempt.
- Report invalid or unsupported inputs explicitly. Never return a silently invalid state (see [Result validity](#result-validity)).
- Compile, run and be tested headlessly, without Minecraft, NeoForge or any third-party gameplay mod. No Minecraft or mod types appear in the engine.
- Include only the build infrastructure this task needs, using a Gradle wrapper.

The choice of propagation algorithm is left to research and planning, and must be recorded with its candidates and evidence. (Recorded in `docs/decisions/CORE-01-orbital-propagation-method.md`.)

## Physical assumptions

- There is one central body, treated as a point mass (equivalently, spherically symmetric) and fixed at the origin of an inertial frame.
- The orbiting object has negligible mass and does not affect the central body. This is not a mutual two-body or N-body model.
- The only force is Newtonian gravity: acceleration `a = -μ r / |r|³`, where `μ` is the central gravitational parameter.
- The central body has no radius in this model. Surface impact is not detected.

## Inputs and outputs

All quantities use SI units. Vectors are three-dimensional Cartesian vectors in the central body's inertial frame. Inputs are IEEE 754 double-precision values. "Exact" below means the exact mathematical solution for exactly those double inputs.

| Input | Unit |
| --- | --- |
| Initial position `r₀` | m |
| Initial velocity `v₀` | m/s |
| Central gravitational parameter `μ` | m³/s² |
| Propagation duration `Δt` (positive, zero or negative) | s |

The output contains:

- The final position (m) and velocity (m/s), and the elapsed simulated time (s), which equals the requested duration bit for bit (including the sign of `-0.0`).
- Diagnostics sufficient to verify the result without reading the engine's internals: status, algorithm and settings, work performed, and specific orbital energy and specific angular momentum at the initial and (on success) final states.

## Behavioral contract

This section is the complete contract for independent acceptance tests. It does not depend on the ExecPlan.

### Programming interface

Package `spacemod.orbit`, Java 21, no runtime dependencies.

```java
public record Vector3(double x, double y, double z)
public record StateVector(Vector3 position, Vector3 velocity)          // nulls rejected: NullPointerException
public record SolverSettings(int maxIterations, double relativeTolerance, double minimumDistanceFraction)
    // DEFAULT = (64, 2^-51, 1e-6); maxIterations < 1, relativeTolerance outside (0, 1)
    // or minimumDistanceFraction outside [0, 1) throw IllegalArgumentException
public record Invariants(double specificEnergy, Vector3 angularMomentum)   // E = |v|²/2 − μ/|r|, h = r × v
public enum FailureReason { INVALID_INPUT, UNSUPPORTED_RADIAL, UNSUPPORTED_MIN_DISTANCE,
                            SOLVER_NOT_CONVERGED, NUMERICAL_FAILURE }
public enum Conic { ELLIPTIC, PARABOLIC, HYPERBOLIC }                    // informational only
public record Diagnostics(String algorithm, SolverSettings settings, int iterations, int bisections,
    long revolutionsSkipped, Conic conic, double keplerResidualSeconds, double lagrangeIdentityResidual,
    Invariants initial, Invariants finalInvariants, double energyDrift, double angularMomentumDrift,
    double minimumDistanceInSpan)
public sealed interface PropagationResult {
    Diagnostics diagnostics();
    record Success(StateVector state, double elapsedTime, Diagnostics diagnostics) implements PropagationResult
    record Failure(FailureReason reason, String message, Diagnostics diagnostics) implements PropagationResult
}
public final class KeplerPropagator {                                   // immutable, thread-safe
    public KeplerPropagator()                                           // SolverSettings.DEFAULT
    public KeplerPropagator(SolverSettings settings)                    // null: NullPointerException
    public PropagationResult propagate(StateVector initial, double mu, double duration)  // null initial: NullPointerException
}
```

- Invalid *values* never throw. They return a `Failure`. Null references and invalid `SolverSettings` are programming errors and throw as stated.
- A `Failure` carries no state.
- Guarantees under `SolverSettings` (approved P6):
  - `maxIterations ≥ 1`: any value. A `Success` carries full guarantees; fewer iterations only make `SOLVER_NOT_CONVERGED` more likely.
  - `relativeTolerance` in `(0, 2⁻⁵¹]` (the default or tighter): full guarantees.
  - `relativeTolerance` in `(2⁻⁵¹, 1)`: diagnostic mode. [Result validity](#result-validity) holds; the accuracy targets do not, and `accuracyGuaranteed` is false.
  - `minimumDistanceFraction` in `[1e-6, 1)`: full guarantees, with the near-radial rule using the configured value.
  - `minimumDistanceFraction < 1e-6`, including 0, is not supported: the `SolverSettings` constructor throws `IllegalArgumentException`.

Diagnostics on `Success`:

- `algorithm` is a non-empty constant.
- `settings` is the settings used.
- `iterations`, `bisections` and `revolutionsSkipped` are ≥ 0.
- `conic` is non-null.
- `initial` and `finalInvariants` are the invariants of the input and the returned state.
- `energyDrift` and `angularMomentumDrift` follow the definitions below, using the returned state.
- `minimumDistanceInSpan` is ≥ `minimumDistanceFraction × |r₀|`.
- `accuracyGuaranteed` (approved P6) is true if and only if the inputs are inside the [supported operating range](#supported-operating-range) and the settings give full guarantees. Near the edges of the range it may be decided conservatively (false when uncertain), never true outside it.

Diagnostics on `Failure`:

- `algorithm` and `settings` are present.
- `finalInvariants` is null.
- `energyDrift`, `angularMomentumDrift` and `minimumDistanceInSpan` are NaN.
- For `INVALID_INPUT`, `conic` and `initial` are null.
- `accuracyGuaranteed` is false.

Command line: `./gradlew -q :core:run --args="--mu <μ> --r x,y,z --v x,y,z --dt <Δt>"`, plus optional `--max-iterations`, `--tolerance` and `--min-distance-fraction`. It prints one JSON line with these fields:

- `status`, `failureReason`, `message`, `elapsedTime`, `position` and `velocity`;
- `diagnostics`, which holds every `Diagnostics` field, with `finalInvariants` printed as `final`.

Numbers print in Java's shortest round-trip form, and non-finite numbers print as `null`. Exit codes:

- 0: success;
- 2: propagation failure (the JSON is still printed);
- 64: argument error.

### Failure behaviour and precedence

The checks below apply in this order. The first condition that holds determines the result.

1. `INVALID_INPUT`, if any of these holds:
   - any input component, `μ` or `Δt` is NaN or infinite;
   - `μ ≤ 0`;
   - the position is the zero vector (any combination of `±0.0`);

   The message names the offending input. Finite inputs are never `INVALID_INPUT` because of their magnitude (approved P5): outside the supported range they are propagated on a best-effort basis with `accuracyGuaranteed` false, and an intermediate quantity that cannot be represented gives `NUMERICAL_FAILURE` naming that quantity. Inside the supported range no intermediate may overflow.
2. `UNSUPPORTED_RADIAL`, if `r₀ × v₀` is exactly the zero vector for the double inputs, decided exactly (including when products underflow). Zero velocity is included. Radial means mathematically zero angular momentum for the represented doubles, not a cross product that merely rounds to zero; states that are parallel only to within rounding are subject to the near-radial rule (approved P4).
3. `Success` returning the initial state, if `Δt` is `±0.0`. The returned values equal the inputs bit for bit, `elapsedTime` equals `Δt` bit for bit, and the drifts are 0. A radial state with zero duration returns `UNSUPPORTED_RADIAL`; this precedence is part of the contract (approved P8).
4. `UNSUPPORTED_MIN_DISTANCE`, under the [near-radial rule](#near-radial-rule). This reason takes precedence over `SOLVER_NOT_CONVERGED` and `NUMERICAL_FAILURE`. A span that meets the rule must fail with this reason, never with a numerical reason, and never succeed.
5. `SOLVER_NOT_CONVERGED` or `NUMERICAL_FAILURE`. Inside the supported range with full-guarantee settings, every input not covered by 1–4 must succeed; these reasons are allowed only outside the range, under diagnostic settings, or as the engine's refusal of a result that fails [Result validity](#result-validity) (which is itself a defect inside the range).

### Near-radial rule

Let the closed span be `[min(0, Δt), max(0, Δt)]`, and let `d_min` be the minimum of `|r(t)|` over the span along the exact trajectory. The endpoints are included. If the span contains a periapsis passage, `d_min` is the periapsis distance; otherwise it is the smaller endpoint distance.

Let `c = f × |r₀|` computed exactly, where `f` is the configured `minimumDistanceFraction` (default: the double nearest `1e-6`).

- If `d_min < c` for the represented inputs: `Failure(UNSUPPORTED_MIN_DISTANCE)`. Equality succeeds.
- Otherwise the propagation must succeed and meet every accuracy target. Near the boundary, the energy normalisation below is what makes this achievable.
- The comparison is exact for the represented inputs; there is no tolerance band (approved P3). The engine may decide it with a floating-point filter and a rigorous error bound, escalating to higher or exact precision only when the filter cannot decide.
- Acceptance tests classify each case with an independent tool at ≥ 80 significant digits. Cases may lie arbitrarily close to the boundary; only cases that 80 digits cannot decide are excluded.

### Accuracy targets

These apply to every successful propagation inside the [supported operating range](#supported-operating-range), for positive and negative durations alike. Definitions:

- `r_ref`, `v_ref`: the exact final state, computed in high precision (at least 40 significant digits) from the double inputs.
- Position error is `|r − r_ref|`; velocity error is `|v − v_ref|` (Euclidean).
- `N = |Δt| / P` for ellipses, where `P = 2π √(a³/μ)` of the exact inputs. Conic class is taken from the exact sign of `α = 2/|r₀| − |v₀|²/μ`.
- `R = max(|r₀|, |r_ref|)` and `V = max(|v₀|, |v_ref|)`.
- `κ_pos` and `κ_vel` (the conditioning allowance): the largest change in the exact final position (respectively velocity) when any one of the eight double inputs (`μ`, the three components of `r₀`, the three of `v₀`, and `Δt`) is replaced by the next larger double, with all others unchanged.

| Measure | Limit |
| --- | --- |
| Position error, ellipses | `0.01 m × clamp(N, 1, 100) + 1e-14·R + 8·κ_pos` |
| Position error, parabolas and hyperbolas | `0.01 m + 1e-14·R + 8·κ_pos` |
| Velocity error, ellipses | `1e-5 m/s × clamp(N, 1, 100) + 1e-14·V + 8·κ_vel` |
| Velocity error, parabolas and hyperbolas | `1e-5 m/s + 1e-14·V + 8·κ_vel` |
| Energy drift `\|E_f − E₀\| / (μ / min(\|r₀\|, \|r_f\|))` | `≤ 1e-10 + 1e-14·(\|v_ref\|²·min(\|r₀\|, \|r_ref\|)/μ + 1)` |
| Angular-momentum drift `\|h_f − h₀\| / \|h₀\|` | `≤ 1e-10 + 1e-14·\|r_ref\|·\|v_ref\| / \|h₀\|` |

Notes:

- The clamp and the non-elliptic limits were approved (P1). They give 0.01 m at one period and 1 m at 100 periods, linear in between. Parabolas and hyperbolas keep the one-period limits at every duration, which is stricter than the original text.
- The `1e-14·R` and `1e-14·V` terms were approved (P1).
- Every allowance is computed from the inputs and the reference (`r_ref`, `v_ref`, κ), never from the candidate's output (approved P2). The candidate's output enters only as the quantity measured.
- κ is computed only by the reference tool, at ≥ 40 significant digits. `8κ` is the error budget for input conditioning (a one-ulp componentwise backward error); everything else is the algorithmic budget. Acceptance reports list error, algorithmic budget and `8κ` separately, and flag any pass that uses more than half of `8κ`.
- `8κ` was explicitly approved. It is negligible for every analytical reference case below. It dominates only where one ulp of input moves the answer by more than the absolute limit: very many revolutions, far-out or near-parabolic hyperbolas, and endpoints at a deep periapsis.
- The energy rounding term `1e-14·(|v_ref|²·min(|r₀|, |r_ref|)/μ + 1)` was approved (F1): the exact answer rounded to doubles cannot meet `1e-10` alone for some near-radial flybys. It is below `1e-14` for every analytical reference case.
- The energy denominator was explicitly approved. It equals `μ/|r₀|` whenever `|r_f| ≥ |r₀|`, which includes every analytical reference case. Energy is computed from the returned doubles; evaluating it in higher precision is recommended.
- The angular-momentum term was explicitly approved and uses the reference values (P2). Reference-free runtime checks use the returned state instead; see [Result validity](#result-validity).
- Durations up to ±30 days are required. Durations beyond 30 days are not rejected for their length. The error at ±1 year is measured and reported, with no pass limit.

### Supported operating range

Approved (P1). The accuracy targets are required for:

- `μ` from `1e-2` to `2e20` m³/s²;
- `|r₀|` from 10 m to `1.5e13` m;
- eccentricity from 0 to 10;
- `|Δt|` up to 30 days.

This includes near-radial spans that stay outside the minimum distance, of every conic type; verification must sample each conic type with near-radial spans explicitly. Mathematically valid inputs outside the range are still propagated with `accuracyGuaranteed` false; accuracy is not guaranteed there, but [Result validity](#result-validity) still applies.

### Result validity

Approved (P7). Every `Success`, under any supported settings and inside or outside the supported range, satisfies, with `k = 16`:

1. the returned state is finite, and `elapsedTime` equals `Δt` bit for bit;
2. `minimumDistanceInSpan ≥ f × |r₀|`, decided as in the [near-radial rule](#near-radial-rule);
3. energy drift `≤ k·(1e-10 + 1e-14·(|v_f|²·min(|r₀|, |r_f|)/μ + 1))`;
4. angular-momentum drift `≤ k·(1e-10 + 1e-14·|r_f|·|v_f|/|h₀|)`.

These thresholds use the returned state because no reference exists at run time; they are runtime thresholds, not acceptance tolerances. The engine must also check that the returned state is consistent with its solved anomaly (radius, radial velocity and Kepler residual within rounding bounds); the bounds are an implementation matter documented in the ExecPlan.

If any check fails, the result is `Failure(NUMERICAL_FAILURE)` with a message naming the check. A result failing these checks is never returned as `Success`. These checks supplement independent trajectory validation and do not replace it.

### Determinism

- Identical inputs, settings, build and runtime give bit-identical results: every field of `Success`, `Failure` and `Diagnostics`, excluding nothing.
- This holds across repeated calls, and for concurrent calls on a shared `KeplerPropagator`.
- Identity across platforms is not required.

### Repeated small steps

Advance the analytical circular, elliptical (e = 0.5) and hyperbolic (e = 1.5) cases in steps of 1/20 s, feeding each result into the next call. At 1 s, 1 min, 1 h and 1 day, the chained result must meet the accuracy targets of a single call of that total duration (approved P1). Also report 30 days. Report how the difference from a single call grows.

### Solver convergence

As `relativeTolerance` is tightened through `{1e-2, 1e-4, 1e-8, 1e-12, default}` (all but the default are diagnostic mode), the position error on a reference case must not increase, and it must meet the targets at the default. Lowering `maxIterations` must either keep the result within targets or produce `SOLVER_NOT_CONVERGED`; it must never produce a silently worse `Success`.

### Performance

- Measurements must be reproducible from documented instructions: hardware, operating system, JDK, JVM flags, workload, warm-up procedure and command. They must be reported together with the accuracy achieved on the same workload.
- Approved (P1, P9): the mean single-threaded time per propagation on the 2000-case envelope workload is at most 2.5 µs on the reference machine. Also report a game-representative mix.
- Measure with JMH from the standalone benchmark jar, on an otherwise idle machine: at least 3 forks, warm-up and measurement iterations stated, average time with confidence interval, percentiles, and `-prof gc`. Report workload, hardware, JVM and flags, and the accuracy on the same workload.
- The baseline B is the larger envelope mean of two such runs at least 10 minutes apart. The regression threshold is 1.5 × B.

## Verification

Expected values must come from analytical results or another independent source, not only from comparing the engine's own implementations.

### Analytical reference cases

All cases use `μ = 3.986004418e14 m³/s²`.

**Circular orbit.** Initial position `(7 000 000, 0, 0)`, initial velocity `(0, 7546.053290107542, 0)`. The period is `5828.516637686015 s`. Check at a quarter period, a full period and 100 periods.

**Elliptical orbit.** Eccentricity 0.5, semi-major axis 14 000 000 m. Initial position (periapsis) `(7 000 000, 0, 0)`, initial velocity `(0, 9241.990066306838, 0)`. The period is `16485.534555065587 s`.

| Time (s) | Position (m) | Velocity (m/s) |
| --- | --- | --- |
| `2809.5064817909283` | `(-7 000 000, 12124355.65298214, 0)` | `(-5335.865452630101, 0, 0)` |
| `8242.767277532794` (half period) | `(-21 000 000, 0, 0)` | `(0, -3080.6633554356126, 0)` |

Check also at a full period and 100 periods, where the state returns to the initial state.

**Hyperbolic trajectory.** Eccentricity 1.5, periapsis distance 7 000 000 m. Initial position (periapsis) `(7 000 000, 0, 0)`, initial velocity `(0, 11931.35787087359, 0)`.

| Time (s) | Position (m) | Velocity (m/s) |
| --- | --- | --- |
| `2001.4044884238851` | `(-603128.887413412, 18394808.293585036, 0)` | `(-4769.979847385357, 7002.4166458265445, 0)` |

**Parabolic trajectory.** Initial position (periapsis) `(7 000 000, 0, 0)`, initial velocity `(0, 10671.730905260201, 0)`.

| Time (s) | Position (m) | Velocity (m/s) |
| --- | --- | --- |
| `1749.1695426339586` | `(0, 14 000 000, 0)` | `(-5335.865452630101, 5335.865452630101, 0)` |

**Negative durations.** Each case above starts at periapsis, so the state at time `-t` mirrors the state at `t`: position `(x, y, 0)` becomes `(x, -y, 0)` and velocity `(vx, vy, 0)` becomes `(-vx, vy, 0)`. Check this for each case. Also check that propagating by `t` and then by `-t` returns the initial state.

**Three dimensions.** Repeat every case with the initial state rotated out of the reference plane, so that all three components are non-zero. The expected result is the exact solution for the rotated double inputs. Comparing against the rotated planar result must allow for the rounding of the rotated inputs, which is `κ`.

**Eccentricity near 1.** Test eccentricities 0.97, `1 ± 1e-3`, `1 ± 1e-6` and exactly 1, with expected values computed independently in high precision.

**Near-radial.** Test spans whose minimum distance lies just inside and just outside `1e-6 × |r₀|`, with spans ending before, at and after periapsis. Cover ellipses, near-parabolic orbits and hyperbolas up to e = 10, and spans that start inbound far from the centre and pass periapsis. Also test spans that pass far inside the threshold, down to `1e-17 × |r₀|`; these must fail with `UNSUPPORTED_MIN_DISTANCE`.

### Conservation checks

Specific orbital energy `v²/2 - μ/|r|` and specific angular momentum `r × v` must stay within the targets above, using the definitions there. Conservation alone does not show that a result is correct, because an error along the orbit can leave both unchanged. It supplements the reference cases and does not replace them.

### Other tests

- Zero duration returns the initial state.
- Invalid inputs produce explicit failures with the reasons above; finite out-of-range inputs are not `INVALID_INPUT`.
- Unsupported settings throw; diagnostic settings report `accuracyGuaranteed` false.
- Purely radial initial states produce `UNSUPPORTED_RADIAL`.
- The near-radial rule, as above.
- Repeated small steps, as above.
- Solver convergence, as above.
- Determinism, as above, including concurrent calls.

## Acceptance criteria

- The engine builds and its tests run headlessly through the Gradle wrapper, with no Minecraft, NeoForge or mod artifact on any classpath.
- The behavioral contract above is met. Every analytical reference case and conservation check meets the accuracy targets.
- Invalid and unsupported inputs fail explicitly, with the stated reasons and precedence.
- Performance measurements can be reproduced from documented instructions.
- The algorithm choice, accuracy targets and known limitations (including the supported range) are documented.
- Independent acceptance tests pass. They are maintained separately and must not be modified by the implementer.

## Out of scope

- Minecraft-related code.
- Spacecraft-specific designs.
- Propulsion.
- Collisions and collision detection (deferred).
- Purely radial trajectories (deferred).
- Rendering.
- Multiplayer.
- General N-body simulation.

## Decisions

All approved by the requester on 2026-12-13. Evidence: `docs/decisions/CORE-01-requirements-audit.md`. Proposals, rationale and references: `docs/decisions/CORE-01-requirements-decisions.md`.

- **P1.** Targets, relative terms, supported range, parabolic support, chained-step limits and performance workload (rows A–M).
- **P2.** Acceptance allowances come from the reference; runtime thresholds are separate; `8κ` covers input conditioning.
- **P3.** Exact boundary classification for the represented inputs, with no tolerance band.
- **P4.** Radial means exactly zero angular momentum for the represented doubles.
- **P5.** Out-of-range input, invalid input and internal numerical failure are distinguished.
- **P6.** Guarantees per setting; `minimumDistanceFraction < 1e-6` rejected; `accuracyGuaranteed` added.
- **P7.** Success postconditions with runtime checks; failure is `NUMERICAL_FAILURE`.
- **P8.** Validation precedence as in [Failure behaviour](#failure-behaviour-and-precedence).
- **P9.** Performance baseline re-measured with JMH on an idle machine.
- **F1.** Energy limit gains an output-rounding term.

## Contract documents

None. Implementer documentation such as `docs/orbit-engine.md` must conform to this spec but is not part of the contract.

## Change history

| CR | Date | Sections | Summary | Decision |
| --- | --- | --- | --- | --- |
| P1 | 2026-12-13 | Functional requirements; Accuracy targets; Supported operating range; Repeated small steps; Performance | Targets between 1 and 100 periods and for orbits without a period, `1e-14·R`/`1e-14·V` terms, supported range, parabolic support, chained-step limits, performance ceiling and threshold rule | Approved |
| P2 | 2026-12-13 | Accuracy targets; Result validity | Acceptance allowances come from the reference; runtime thresholds are separate; `8κ` covers input conditioning | Approved |
| P3 | 2026-12-13 | Near-radial rule | Exact boundary classification for the represented inputs, no tolerance band | Approved |
| P4 | 2026-12-13 | Failure behaviour and precedence | Radial means exactly zero angular momentum for the represented doubles | Approved |
| P5 | 2026-12-13 | Failure behaviour and precedence | Out-of-range, invalid input and internal numerical failure are distinguished | Approved |
| P6 | 2026-12-13 | Programming interface | Guarantees per setting; `minimumDistanceFraction < 1e-6` rejected; `accuracyGuaranteed` added | Approved |
| P7 | 2026-12-13 | Result validity | Success postconditions with runtime checks; failure is `NUMERICAL_FAILURE` | Approved |
| P8 | 2026-12-13 | Failure behaviour and precedence | Validation precedence | Approved |
| P9 | 2026-12-13 | Performance | Baseline re-measured with JMH on an idle machine | Approved |
| F1 | 2026-12-13 | Accuracy targets | Energy limit gains an output-rounding term | Approved |
| — | 2026-12-13 | Header | Approved text moved from the node branch to `main`; verification level V2 and this table added | Requester instruction |

## History: original provisional targets

This is the original provisional table, kept for the record. It is superseded by [Accuracy targets](#accuracy-targets).

| Measure, for the reference cases | After 1 period | After 100 periods |
| --- | --- | --- |
| Position error (Euclidean) | ≤ 0.01 m | ≤ 1 m |
| Velocity error (Euclidean) | ≤ 1e-5 m/s | ≤ 1e-3 m/s |
| Energy drift, divided by `μ/\|r₀\|` | ≤ 1e-10 | ≤ 1e-10 |
| Relative angular momentum drift (vector) | ≤ 1e-10 | ≤ 1e-10 |

The original text also said:

- Checks at less than one period, and the hyperbolic and parabolic reference times, use the one-period limits.
- Beyond 100 periods, and for orbits without a period, the 100-period limits apply up to 30 days.
- The minimum distance of `1e-6 × |r₀|` was an estimate to be tested at the boundary.
- An open question asked for the ranges of `μ`, distance and eccentricity, suggesting a small asteroid to the Sun, up to 100 AU, and e up to 10.
