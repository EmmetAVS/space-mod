# Task 001 — Headless orbital simulator

Roadmap node: CORE-01. Status is recorded only in `docs/roadmap.md`.

Requirements in this document are **binding** unless they are marked **PENDING**. A PENDING item states the recommended rule, which awaits the requester's decision; the decision is listed in [Pending decisions](#pending-decisions). Until it is decided, acceptance tests should not fail an implementation on a PENDING item alone.

## Reconciliation record (2026-12-13)

This revision reconciles the original specification with the requester's recorded decisions. It was made at the requester's instruction during the CORE-01 requirements audit (`docs/decisions/CORE-01-requirements-audit.md`), which holds the evidence for every change below.

- **Applied: explicitly approved by the requester.** Each was answered in a recorded decision; times are 2026-12-13 UTC.
  - The minimum-distance fraction is confirmed at `1e-6` (planning, 10:24).
  - Energy drift is divided by `μ / min(|r₀|, |r_f|)` instead of `μ/|r₀|` (planning, 10:24).
  - The angular-momentum drift limit gains an output-rounding term (implementation, 11:02).
  - The position and velocity limits gain a conditioning allowance, `8κ` (implementation, 11:02).
- **PENDING confirmation: approved only as part of the whole ExecPlan** ("Implement ExecPlan 001 as outlined") and not individually:
  - the agreed position and velocity targets between 1 and 100 periods, and for orbits without a period;
  - the relative term `1e-14·R`;
  - the supported operating range;
  - parabolic support;
  - the chained-step limits;
  - the performance ceiling and the threshold rule.

  These are written below as the recommended binding text.
- **PENDING decision: ambiguities found by the audit.** These are marked in place.
- The original provisional table is kept, unchanged, in [History](#history-original-provisional-targets).

## Objective

Build a bounded, independently testable orbital simulation engine, separate from any Minecraft-related code. The engine should be reusable beyond this project for any restricted two-body problem within its documented range.

## Functional requirements

- Model Newtonian restricted two-body orbital mechanics in three dimensions.
- Given an initial state, a central gravitational parameter and a propagation duration, return the resulting physical state and diagnostic information.
- Support circular, elliptical, parabolic and hyperbolic trajectories. (Original text: parabolic support was conditional on robustness. It is supported; PENDING confirmation.)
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
- The accuracy and failure guarantees below hold for `SolverSettings.DEFAULT`. PENDING decision P6: the guarantees for non-default settings, and whether `minimumDistanceFraction` may be set below `1e-6`.

Diagnostics on `Success`:

- `algorithm` is a non-empty constant.
- `settings` is the settings used.
- `iterations`, `bisections` and `revolutionsSkipped` are ≥ 0.
- `conic` is non-null.
- `initial` and `finalInvariants` are the invariants of the input and the returned state.
- `energyDrift` and `angularMomentumDrift` follow the definitions below, using the returned state.
- `minimumDistanceInSpan` is ≥ `minimumDistanceFraction × |r₀|`.

Diagnostics on `Failure`:

- `algorithm` and `settings` are present.
- `finalInvariants` is null.
- `energyDrift`, `angularMomentumDrift` and `minimumDistanceInSpan` are NaN.
- For `INVALID_INPUT`, `conic` and `initial` are null.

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
   - PENDING decision P5: `|r₀|²` or `|v₀|²` overflows, or `|v₀|²/μ` or `2/|r₀|` overflows.

   The message names the offending input.
2. `UNSUPPORTED_RADIAL`, if `r₀ × v₀` is exactly the zero vector for the double inputs. Zero velocity is included. Approved (P4): radial means mathematically zero angular momentum for the represented doubles, not a cross product that merely rounds to zero; states that are parallel only to within rounding are subject to the near-radial rule.
3. `Success` returning the initial state, if `Δt` is `±0.0`. The returned values equal the inputs bit for bit, `elapsedTime` equals `Δt` bit for bit, and the drifts are 0. Approved (P8): a radial state with zero duration returns `UNSUPPORTED_RADIAL`; this precedence is part of the contract.
4. `UNSUPPORTED_MIN_DISTANCE`, under the [near-radial rule](#near-radial-rule). This reason takes precedence over `SOLVER_NOT_CONVERGED` and `NUMERICAL_FAILURE`. A span that meets the rule must fail with this reason, never with a numerical reason, and never succeed.
5. `SOLVER_NOT_CONVERGED` or `NUMERICAL_FAILURE`. These are allowed only outside the [supported operating range](#supported-operating-range), or when the engine detects that it cannot meet [Result validity](#result-validity). Inside the supported range, every input not covered by 1–4 must succeed.

### Near-radial rule

Let the closed span be `[min(0, Δt), max(0, Δt)]`, and let `d_min` be the minimum of `|r(t)|` over the span along the exact trajectory. The endpoints are included. If the span contains a periapsis passage, `d_min` is the periapsis distance; otherwise it is the smaller endpoint distance.

- If `d_min < 1e-6 × |r₀|`: `Failure(UNSUPPORTED_MIN_DISTANCE)`.
- Otherwise the propagation must succeed and meet every accuracy target. Near the boundary, the energy normalisation below is what makes this achievable.
- PENDING decision P3: cases where `d_min` lies within a relative `1e-9` of `1e-6 × |r₀|` may go either way, because the comparison itself is subject to rounding.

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
| Energy drift `\|E_f − E₀\| / (μ / min(\|r₀\|, \|r_f\|))` | `≤ 1e-10` |
| Angular-momentum drift `\|h_f − h₀\| / \|h₀\|` | `≤ 1e-10 + 1e-14·\|r_ref\|·\|v_ref\| / \|h₀\|` |

Notes:

- The clamp and the non-elliptic limits come from the plan, PENDING confirmation (P1). They give 0.01 m at one period and 1 m at 100 periods, linear in between. Parabolas and hyperbolas keep the one-period limits at every duration, which is stricter than the original text.
- The `1e-14·R` and `1e-14·V` terms also come from the plan, PENDING confirmation (P1).
- `8κ` was explicitly approved. It is negligible for every analytical reference case below. It dominates only where one ulp of input moves the answer by more than the absolute limit: very many revolutions, far-out or near-parabolic hyperbolas, and endpoints at a deep periapsis.
- The energy denominator was explicitly approved. It equals `μ/|r₀|` whenever `|r_f| ≥ |r₀|`, which includes every analytical reference case. Energy is computed from the returned doubles; evaluating it in higher precision is recommended.
- The angular-momentum term was explicitly approved in the form `1e-14·|r_f|·|v_f|/|h₀|`. PENDING decision P2: use `|r_ref|·|v_ref|` for tests that have a reference, and `|r_f|·|v_f|` for reference-free conservation checks.
- Durations up to ±30 days are required. Durations beyond 30 days are not rejected for their length. The error at ±1 year is measured and reported, with no pass limit.

### Supported operating range

PENDING confirmation (P1). The accuracy targets are required for:

- `μ` from `1e-2` to `2e20` m³/s²;
- `|r₀|` from 10 m to `1.5e13` m;
- eccentricity from 0 to 10;
- `|Δt|` up to 30 days.

This includes near-radial spans that stay outside the minimum distance, of every conic type. Mathematically valid inputs outside the range are still propagated; accuracy is not guaranteed there, but [Result validity](#result-validity) still applies.

### Result validity

Every `Success`, inside or outside the supported range, must be finite. It must also be consistent with its own invariants. PENDING decision P7, recommended test: energy drift `≤ 1e-6`, and angular-momentum drift `≤ 1e-6 + 1e-12·|r_f|·|v_f|/|h₀|`. An engine that cannot meet this must return `NUMERICAL_FAILURE` instead.

### Determinism

- Identical inputs, settings, build and runtime give bit-identical results: every field of `Success`, `Failure` and `Diagnostics`, excluding nothing.
- This holds across repeated calls, and for concurrent calls on a shared `KeplerPropagator`.
- Identity across platforms is not required.

### Repeated small steps

Advance the analytical circular, elliptical (e = 0.5) and hyperbolic (e = 1.5) cases in steps of 1/20 s, feeding each result into the next call. At 1 s, 1 min, 1 h and 1 day, the chained result must meet the accuracy targets of a single call of that total duration. PENDING confirmation (P1). Report how the difference from a single call grows.

### Solver convergence

As `relativeTolerance` is tightened through `{1e-2, 1e-4, 1e-8, 1e-12, default}`, the position error on a reference case must not increase, and it must meet the targets at the default. Lowering `maxIterations` must either keep the result within targets or produce `SOLVER_NOT_CONVERGED`; it must never produce a silently worse `Success`.

### Performance

- Measurements must be reproducible from documented instructions: hardware, operating system, JDK, JVM flags, workload, warm-up procedure and command. They must be reported together with the accuracy achieved on the same workload.
- PENDING confirmation (P1, P9): the mean single-threaded time per propagation on the 2000-case envelope workload is at most 2.5 µs on the reference machine. The regression threshold is 1.5 × the measured baseline, re-measured on an otherwise idle machine.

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
- Invalid inputs produce explicit failures with the reasons above.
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

## Pending decisions

The evidence is in `docs/decisions/CORE-01-requirements-audit.md`. The proposed resolutions, the consolidated target table (P1) and the new finding F1 (energy rounding floor) are in `docs/decisions/CORE-01-requirements-decisions.md`. The PENDING markers above are replaced by the approved wording once the requester approves those proposals.

- **P1.** Confirm targets that were approved only through the whole-plan hand-off:
  - the clamp between 1 and 100 periods;
  - the non-elliptic limits;
  - the `1e-14·R` and `1e-14·V` terms;
  - the operating range;
  - parabolic support;
  - the chained-step limits;
  - the performance ceiling.
- **P2.** Angular-momentum rounding term: reference state or returned state.
- **P3.** Boundary tolerance for the near-radial rule.
- **P4.** Approved 2026-12-13.
- **P5.** `INVALID_INPUT` for finite inputs whose magnitudes overflow intermediate quantities.
- **P6.** Guarantees under non-default `SolverSettings`, and the allowed range of `minimumDistanceFraction`.
- **P7.** A testable definition of "silently invalid".
- **P8.** Approved 2026-12-13.
- **P9.** Approved 2026-12-13; results in the proposals document.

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
