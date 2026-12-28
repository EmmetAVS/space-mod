# CORE-11: Exact-time propagation

> **Superseded in part by [BODY-03](BODY-03-orbital-gravity-parameters.md), in force once that node is `done`:** R5.3, "with the parent's `μ`"; R3, "Where S1 and S2 hold", the catalog `μ` for the `BodyCatalog.state` row.

> **Superseded in part by [CORE-14](CORE-14-long-duration-coasting.md), in force once that node is `done`:** R3, table row for `FlightPath.at`, the 30-day limit on coast intervals, and CORE-06 R7's conditions after the tank runs dry; R5.2, first two sentences; R5.4.

> **Superseded in part by [CORE-13](CORE-13-propagator-audit-fixes.md), in force once that node is `done`:** R4, first bullet (bit-identical results for spans ending at `0.3 |r₀|` or more); R4, third bullet (no input that succeeded before fails now); R4, fourth bullet (only results of spans ending closer than `0.3 |r₀|` may differ); R5.5, second sentence (states of a hop coast at whole hops).

Roadmap node: **CORE-11** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`. Background: [DR-002](../decisions/DR-002-exact-time-propagation.md) and its amendment.

Verification level: V1

Requirements in this document are binding. Where this spec and a contract document differ, this spec governs; the statements it replaces are listed under "Supersedes".

## Contract documents

- `docs/tasks/001-orbital-simulator.md`: CORE-01's contract (`KeplerPropagator`, its accuracy targets, supported range, `accuracyGuaranteed`, failure reasons, determinism and P9).
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §1 (units), §2 (universe time in microseconds), §3 (body-centred frames, conversion through the nearest common ancestor, the 30-day anchor grid).
- `docs/tasks/CORE-03-frames-and-time.md`: `AstroState`.
- `docs/tasks/CORE-06-initial-powered-flight.md`: `FlightPath`, R1 to R8.
- `docs/tasks/BODY-01-body-catalog.md`: the catalog, its constants and `EPOCH_UT`.
- `docs/tasks/FLY-01-craft-in-orbit.md`: R2 (coasting of an orbiting craft).

## Objective

Universe time is an integer number of microseconds, but a long elapsed time does not fit a `double` exactly, and `KeplerPropagator` also loses precision when a span ends much closer to the body than it started. Computed positions at neighbouring microseconds therefore jump by more than CORE-07's search can allow. This node removes both losses in `core`, so that computed positions behave like a smooth path up to one stated constant, everywhere a craft or a body can be, and gives the 30-day hop rule one implementation.

No gameplay, event detection, persistence format or display is part of this node.

## Terms

- **Instant:** universe time in integer microseconds.
- **Exact duration** of `micros`: the real number `micros / 10⁶` seconds.
- **ε:** `2⁻⁵³`. **K:** the constant `2048` (`2¹¹`). It comes from samples, not from a proof: the worst reading on the planning prototype, over the cases of R3's table, was 1,062.
- **R:** the mean radius of the central body (BODY-01 R2).
- **Distance:** from the centre of the central body, unless stated otherwise.
- **Earlier propagator:** `KeplerPropagator` as it is on `main` when this spec is approved.
- **Hop:** 30 days, 2,592,000,000,000 µs.

## Requirements

### R1. Public API

Package `spacemod.motion` in `core`, Java 21, depending only on the JDK and existing `core` packages. It imports no game class, and `./gradlew :core:check` passes.

```java
public final class ExactPropagation {
    public static PropagationResult propagate(StateVector state, double mu, long micros);
}

public final class HopCoast {
    public static final long HOP_MICROS = 2_592_000_000_000L;
    public static CoastResult reanchor(AstroState anchor, double mu, long t);
    public static CoastResult stateAt(AstroState anchor, double mu, long t);
}

public sealed interface CoastResult {
    record Success(AstroState state, boolean accuracyGuaranteed) implements CoastResult {}
    record Failure(FailureReason reason, String message) implements CoastResult {}
}
```

`PropagationResult`, `StateVector`, `FailureReason` and `AstroState` are the existing types. Additional members and non-public types are the implementer's choice. A null reference throws `NullPointerException`. Every operation is a pure function of its arguments, safe to call from several threads, and returns bit-identical results for identical arguments on the same build and runtime.

### R2. Propagation by an integer number of microseconds

`ExactPropagation.propagate(state, mu, micros)` gives the state after the exact duration of `micros`, with `KeplerPropagator`'s default settings. `micros` may be any `long`.

1. **Exact durations.** If the exact duration is exactly representable as a `double` (every whole number of seconds up to `2⁵³` µs, and so every whole hop), the whole result, success or failure, equals `new KeplerPropagator().propagate(state, mu, d)` for that double `d`.
2. **Other durations.** `elapsedTime` is `micros / 1e6` (Java `double` arithmetic) when `|micros| ≤ 2⁵³`, and within one unit in the last place of the exact duration otherwise. The result succeeds or fails, with the same reason and diagnostics, as `KeplerPropagator` does for `elapsedTime`.
3. **Accuracy.** A successful state reported `accuracyGuaranteed` is within CORE-01's position and velocity limits of the exact two-body motion over the exact duration.

### R3. Computed positions are smooth

Below, `p(t)` and `v(t)` are the position and velocity returned for instant `t`, in the frame they are returned in. Both statements apply to the returned doubles:

- **S1, second difference.** `|p(t+1) − 2 p(t) + p(t−1)| ≤ K ε |p(t)|`.
- **S2, bound on departure.** With `τ = (t − s) / 10⁶` seconds, `|p(t) − p(s) − v(s) τ| ≤ A τ² / 2 + K ε max(|p(s)|, |p(t)|)`, where `A = μ / m² + a`, `m` is the smallest distance from `s` to `t`, and `a` the largest thrust acceleration from `s` to `t` (0 when coasting).

S1 is evaluated as `(p(t+1) − p(t)) − (p(t) − p(t−1))`. `s` may be before or after `t`.

**Where S1 and S2 hold.** The central body is the Sun, the Earth or the Moon with its catalog `μ`. Every instant used (for S2, every instant between `s` and `t`) has a successful result and distance at least `R / 2`. No condition is placed on the periapsis: steep and near-radial falls are included.

| Path | Instants | Further conditions |
| --- | --- | --- |
| `ExactPropagation.propagate(state, μ, t)` | `t ≥ 0` µs from the state | the results report `accuracyGuaranteed` (so at most one hop) |
| `HopCoast.stateAt(anchor, μ, t)` | `t ≥ anchor.t` | the results report `accuracyGuaranteed`. S2 only for `s` and `t` within one closed hop `[anchor.t + k·HOP_MICROS, anchor.t + (k+1)·HOP_MICROS]`; S1 also across hop boundaries |
| `FlightPath.at(t)`: fixed or turning thrust, the tank running dry part-way, coasts before, between and after burns | `t ≥ anchor.time` | every interval from the anchor to `t` meets CORE-06 R7's conditions, except that an interval may last up to 30 days. S2 only for `s` and `t` within one closed interval between boundaries |
| `BodyCatalog.state` of the Earth and of the Moon | every instant from `EPOCH_UT` to `Long.MAX_VALUE` | none. This is a claim of smoothness, not of agreement with the real bodies |

**Between bodies.** For two objects on the paths above about different bodies, their relative position formed through the nearest common ancestor (CORE-02 §3) satisfies S1 with `|p(t)|` replaced by the sum of the magnitudes of all the positions added or subtracted to form it.

The candidate's message and the verification report state, for each family of cases, the largest measured ratio of each statement to `ε` times its distance. K is not raised to make a case pass; a case above it fails this node.

### R4. CORE-01's propagator

`KeplerPropagator` changes so that R3 can be met for spans that end much closer to the body than they started. CORE-01's contract is unchanged and the propagator meets all of it.

- For a span that ends at a distance of at least `0.3 |r₀|`, the result, success or failure, is bit-identical to the earlier propagator's in every field. The end distance is that of the earlier success, or of the exact motion when the earlier result is a failure.
- Every `INVALID_INPUT`, `UNSUPPORTED_RADIAL` and `UNSUPPORTED_MIN_DISTANCE` result is unchanged.
- No input inside CORE-01's supported range that succeeded before fails now.
- Only results of spans that end closer than `0.3 |r₀|` may differ from the earlier propagator's.

### R5. Users of these functions

**R5.1 `HopCoast`.** Let `a` start as `anchor`. While `t − a.t > HOP_MICROS`, `a` is replaced by the state `ExactPropagation.propagate(a.state, mu, HOP_MICROS)` at instant `a.t + HOP_MICROS`. `reanchor` returns that `a`. `stateAt` returns `a` if `t == a.t`, and otherwise the state `ExactPropagation.propagate(a.state, mu, t − a.t)` at instant `t`. Positions and velocities are bit for bit those just described. The body identifier is kept. The first failing propagation gives `CoastResult.Failure` with its reason. `accuracyGuaranteed` is true only if every propagation used reported it (true when none was needed). `t − anchor.t` overflowing a `long` throws `ArithmeticException`.

**R5.2 `FlightPath`.** For a coast interval of CORE-06 R4 starting at boundary `b` with `μ > 0`, and any `t > b` inside it, position and velocity are bit-identical to `ExactPropagation.propagate(at(b).state.state, μ, t − b)`. If that returns a `Failure`, `at(t)` returns `Failure(COAST_FAILED, message)` and `message` contains the name of CORE-01's failure reason. Burn intervals, including the coast after the tank runs dry inside one, are evaluated at the exact duration (R3). CORE-06 R3, R5, R6 and R8 continue to hold.

**R5.3 `BodyCatalog`.** `state(id, t)` of a body with a parent is bit-identical to `ExactPropagation.propagate` of the body's state at `EPOCH_UT`, with the parent's `μ`, over `t − EPOCH_UT`.

**R5.4 The mod.** `spacemod.coast.CoastingOrbit` uses `HopCoast`: its `stateAt(t)` gives the state or failure of `HopCoast.stateAt` for its anchor, `advanceTo(now)` moves the anchor to the state of `HopCoast.reanchor` and leaves it unchanged on failure, and it contains no hop or propagation rule of its own. FLY-01 R2 continues to hold.

**R5.5 What stays the same.** Stored anchors are not rewritten. The state a hop coast computes at a whole hop is bit-identical to what the earlier propagator and the earlier hop rule gave, whenever each hop up to it ends at a distance of at least `0.3` times its starting distance.

### R6. Cost

CORE-01's P9 holds: on the reference machine the mean on the `envelope` workload is at most 2.5 µs and at most 518.8 ns (1.5 × B, B = 345.9 ns, [DR-003](../decisions/DR-003-engineering-audit.md) finding 10). CORE-06 R8's ceilings hold.

### R7. Documentation

`docs/orbit-engine.md` states the baseline B = 345.9 ns, the regression limit 518.8 ns and how B was measured, as recorded in DR-003 finding 10, in place of the statements that the threshold is not set. It and `docs/powered-flight.md` describe the behaviour of this node.

## Acceptance criteria

The level is V1: a passing final report from an independent suite, authored from this contract. The suite covers at least:

1. **R2:** bit equality at exact durations; accuracy against an independent high-precision reference at other durations, including `|micros| > 2⁵³`.
2. **R3:** every row of the table and "Between bodies", by dense and random sampling. Coasts that are low, eccentric, near-parabolic, hyperbolic, lunar and heliocentric, up to a full hop; falls and returns toward a body from far out (start distance from 2 to 1000 times the periapsis); steep falls; dense scans where a span's end first comes within a quarter and within 0.3 of its starting distance, at hop boundaries, at half-period multiples and around periapsis passages; the reference cases below.
3. **R4:** bit equality with the earlier propagator where required; accuracy of changed results against an independent reference; and CORE-01's accepted verification, rerun on the candidate, because this node changes a V2 component:
   - **Suite.** CORE-01's accepted acceptance suite (`acceptance/CORE-01/v2`, or the form of it on `main` at the final evaluation) passes, except assertions that fix output bits which R4 allows to change, each listed in the freeze record.
   - **Held-out set.** CORE-01's snapshot `1734079c16a53b99` (360 cases) passes, with no exceptions.
   - **Who runs it.** CORE-11's verification agent runs both. It runs the held-out set as part of its final evaluation, after `tools/harness/heldout verify CORE-01 1734079c16a53b99`, with the command in `docs/verification/CORE-01/suite.md`, and reports counts and any failing case as verification policy §7 requires. That agent needs a session that can read CORE-01's snapshot: a Claude Code verifier can, while the OpenCode backend limits a verifier to its own node's snapshots. A held-out set that was not run makes the verdict `incomplete`.
4. **R5:** each equality bit for bit; CORE-06 R5's equalities; the mod's `CoastingOrbit` against `HopCoast`.
5. **R6:** as CORE-01 P9 prescribes, and CORE-06 R8.
6. All other `core` and `mod` tests, including the game tests, pass. CORE-06 acceptance assertions of the superseded statements are retired and listed in the freeze record.

### Reference cases

For each, S1 holds at every instant from `t0 − 1000` to `t0 + 1000` µs on `ExactPropagation.propagate(state, μ, t)`. Inputs are the doubles nearest the decimals shown. The last row is what `main` gives at approval, in units of `ε |p|`, for information only.

| | A: return from lunar distance | B: fall to the Moon from far out | C: low orbit on day 29 |
| --- | --- | --- | --- |
| `μ` | 3.98600435507e14 | 4.902800118e12 | 3.98600435507e14 |
| `r₀` x (m) | −162686489 | 71734671.44971739 | 6771008.8 |
| `r₀` y | −301374050 | 75089920.9430781 | 0 |
| `r₀` z | −164641394 | 359834904.08529806 | 0 |
| `v₀` x (m/s) | 235.887 | −39.404231404005685 | 0 |
| `v₀` y | 49.847 | −33.63943534407223 | 6750 |
| `v₀` z | 27.232 | −153.28877224439154 | 3650 |
| `t0` (µs) | 372032049091 | 1549993978466 | 2505600000000 |
| On `main` | 5025 | 45586 | 4775 |

## Supersedes

- `docs/tasks/CORE-06-initial-powered-flight.md`: "Contract documents", the CORE-01 line (coasting as a call to `KeplerPropagator`)
- `docs/tasks/CORE-06-initial-powered-flight.md`: R4, first bullet (coasting as a direct `KeplerPropagator` call)
- `docs/tasks/CORE-06-initial-powered-flight.md`: R7, the condition for a coast interval with `μ > 0` (which call reports `accuracyGuaranteed`)
- `docs/tasks/CORE-06-initial-powered-flight.md`: acceptance criteria item 4 (bit-identity with CORE-01)
- `docs/tasks/BODY-01-body-catalog.md`: "Contract documents", the `docs/orbit-engine.md` line (`KeplerPropagator` as the only propagation method)
- `docs/tasks/BODY-01-body-catalog.md`: R6, first bullet (one `KeplerPropagator` call over a `double` duration)
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §2, the bullet on a duration for CORE-01

## Replaced statements

**CORE-06 "Contract documents", first line:**

> `docs/tasks/001-orbital-simulator.md`: CORE-01's contract. Coasting about a body with μ > 0 is defined as a call to its `KeplerPropagator` (R4), including when that call fails.

The document is still a contract document. Coasting about a body with μ > 0 is defined by R5.2's function, which calls `KeplerPropagator`, including when that call fails.

**BODY-01 "Contract documents", second line:**

> `docs/orbit-engine.md` and the CORE-01 contract it describes: `KeplerPropagator` is the only propagation method used.

The documents are still contract documents. A body's state comes from R5.3's function, which calls `KeplerPropagator` and accounts for the remainder of the duration.

**CORE-06 R4, first bullet:**

> **If `μ > 0`,** the returned position and velocity are bit-identical to `new KeplerPropagator().propagate(at(b).state.state, μ, (t − b) / 1e6)`, with `t − b` subtracted as integers first. If that call returns a `Failure`, `at(t)` returns `Failure(COAST_FAILED, message)` and `message` contains the name of CORE-01's failure reason.

Replaced by R5.2.

**CORE-06 R7:**

> For a coast interval with `μ > 0`: CORE-01 reports `accuracyGuaranteed` for the call in R4.

It now reads: for a coast interval with `μ > 0`, `ExactPropagation.propagate` of R5.2 reports `accuracyGuaranteed`.

**CORE-06 acceptance criteria, item 4:**

> **Coasting.** R4, including bit-identity with CORE-01, ignition from rest, and `COAST_FAILED`.

It now requires bit-identity with R5.2's function; the rest stands.

**BODY-01 R6, first bullet:**

> Each body's state at universe time `t` is computed directly from its anchor by one `KeplerPropagator` call over `(t − EPOCH_UT)`, converted with CORE-02's rule to seconds as a `double` (subtract the integers first). Anchors are derived from the elements once per catalog instance.

Replaced by R5.3. Anchors are still derived from the elements once per catalog instance.

**CORE-02 §2:**

> A duration for CORE-01 is `(t1 − t0) / 1e6` as a `double`: subtract the integers first.

It now reads: subtract the integers first, and propagate by that integer number of microseconds (R2). CORE-03's `secondsBetween` is unchanged and serves spans that need only a `double`.

## Out of scope

- Event detection, the event schedule and CORE-07's `error` values.
- Instants closer to the centre than `R / 2`, μ other than the catalog's three, `μ = 0`, and results without `accuracyGuaranteed` (beyond what R3's table includes for burns and bodies): no smoothness is claimed.
- Smoothness of velocity.
- `Rotation.advanced` and `BodyFixedFrame`, whose tolerances already grow with the angle (CORE-03 R9).
- Persistence formats (PERSIST-01) and agreement with real ephemerides.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-21 | First version. Includes a change to `KeplerPropagator` (R4), decided by the requester during planning and recorded in DR-002's amendment. Requires CORE-01's suite and held-out set to be rerun. | Splitting the time alone leaves coasts anchored far out up to about 19 times CORE-07's cap near periapsis. |
