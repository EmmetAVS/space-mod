# CORE-06: Powered flight

> **Superseded in part by [CORE-14](CORE-14-long-duration-coasting.md), in force once that node is `done`:** R4, first bullet, as replaced by CORE-11 R5.2; R4, the paragraph on a burn interval in which exhaustion occurs; R6, the limits for `t` after an exhaustion inside the interval; R7, the condition for a coast interval with `μ > 0` and for the coast after exhaustion, and "throughout `[b, t]`" for a burn interval in which the tank runs dry.

> **Superseded in part by [CORE-11](CORE-11-exact-time-propagation.md), in force once that node is `done`:** "Contract documents", the CORE-01 line (coasting as a call to `KeplerPropagator`); R4, first bullet (coasting as a direct `KeplerPropagator` call); R7, the condition for a coast interval with `μ > 0` (which call reports `accuracyGuaranteed`); acceptance criteria item 4 (bit-identity with CORE-01).

Roadmap node: **CORE-06** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V1

Requirements in this document are binding. They tighten the roadmap's "Done when" for CORE-06 ("Burns agree with the rocket equation and analytic cases within stated tolerances; flight and prediction give the same result for the same inputs") and do not loosen it.

## Contract documents

- `docs/tasks/001-orbital-simulator.md`: CORE-01's contract. Coasting about a body with μ > 0 is defined as a call to its `KeplerPropagator` (R4), including when that call fails.
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §1 (units), §2 (universe time in microseconds and how a duration in seconds is formed), §3 (astronomical axes, anchored states) and §7 (attitude: rotation at constant angular velocity, which R2 matches).

## Objective

Provide, in the headless `core` project, the state of a craft that fires an engine while orbiting one body: position, velocity and remaining propellant at any universe time, given a starting state and a list of burns. One function answers both "where is the craft now?" for actual flight and "where will it be?" for prediction, and the two answers are identical to the bit (R5).

No Minecraft classes, mod wiring, controls, persistence or display are part of this node.

## Terms

- **Anchor:** the known starting point: a universe time, a position and velocity about the central body, and a propellant mass.
- **Burn:** a half-open interval of universe time `[start, end)` during which the engine is commanded on, with a throttle, a thrust direction and a rate at which that direction turns.
- **Boundary:** the anchor's time, and every burn's `start` and `end`.
- **Interval:** the time from one boundary to the next, or from the last boundary onwards. It is a **burn interval** if a burn covers it and a **coast interval** otherwise.
- **Exhaustion:** the instant at which the propellant reaches zero. It need not be a whole number of microseconds.

## Requirements

### R1. Public API

Package `spacemod.flight` in `core`, Java 21, depending only on the JDK and `spacemod.orbit`. It imports no game class, and `./gradlew :core:check` passes.

```java
public record Propulsion(double dryMass, double maxThrust, double exhaustVelocity)  // kg, N, m/s

public record FlightState(long time, StateVector state, double propellant)          // µs; m and m/s; kg

public record Burn(long start, long end, double throttle,
                   Vector3 direction, Vector3 angularVelocity)                      // µs, µs, 1, 1, rad/s

public final class FlightPath {
    public FlightPath(double mu, Propulsion propulsion, FlightState anchor, List<Burn> burns)
    public FlightResult at(long time)
    public OptionalLong propellantExhaustedAt()
}

public sealed interface FlightResult {
    record Success(FlightState state, boolean thrusting, boolean accuracyGuaranteed) implements FlightResult
    record Failure(FlightFailure reason, String message) implements FlightResult
}

public enum FlightFailure { COAST_FAILED, WORK_LIMIT, NUMERICAL_FAILURE }
```

`StateVector` and `Vector3` are the existing types in `spacemod.orbit`. The types may have further public members, but nothing below depends on them.

Malformed arguments are programming errors and throw. A null reference, including a null element of `burns`, throws `NullPointerException`. The following throw `IllegalArgumentException`:

| Where | Condition |
| --- | --- |
| `Propulsion` | any component is not finite, or is not `> 0` |
| `FlightState` | `time < 0`; a position or velocity component is not finite; `propellant` is not finite or is `< 0` |
| `Burn` | `start >= end`; `throttle` is not in `(0, 1]`; a component of `direction` or `angularVelocity` is not finite; `\|\|direction\| − 1\| > 1e-9` |
| `FlightPath` constructor | `mu` is not finite or is `< 0`; `mu > 0` and the anchor position is the zero vector; a burn starts before `anchor.time`; the burns are not in increasing time order or overlap (`burns[i].end > burns[i+1].start`) |
| `FlightPath.at` | `time < anchor.time` |

Everything else is accepted: `mu = 0` (no gravity), an empty burn list, burns that touch (`burns[i].end == burns[i+1].start`), and an open-ended burn with `end = Long.MAX_VALUE`. `FlightPath` copies `burns`; changing the caller's list afterwards has no effect. A `direction` within the accepted tolerance is used normalised to unit length.

Failures that depend on evaluating the trajectory are returned by `at` as a `Failure`, never thrown. A `Failure` carries no state. A `Success` never contains a NaN or an infinity.

### R2. Physical model

The central body is a point mass at the origin of its inertial frame, with gravitational parameter `μ` (m³/s²). The craft has dry mass `m_d`, propellant `p`, maximum thrust `F` and effective exhaust velocity `v_e` from `Propulsion`.

During a burn `b`, while `p > 0`:

    dr/dt = v
    dv/dt = −μ r / |r|³  +  (b.throttle · F / (m_d + p)) · u(t)
    dp/dt = −b.throttle · F / v_e

where `u(t)` is `b.direction` rotated by `|Ω| · (t − b.start) / 1e6` radians about `Ω / |Ω|` by the right-hand rule, with `Ω = b.angularVelocity` in astronomical axes, and `u(t) = b.direction` if `Ω = 0`. This is the direction `q(t)(d)` of a craft-fixed thrust axis under CORE-02 §7. When `μ = 0` the gravity term is absent.

Outside burns, and from the instant of exhaustion onwards, there is no thrust, `p` is constant and the craft moves under gravity alone. Exhaustion takes effect at its exact instant, part-way through a burn and between microseconds if that is where it falls.

There is no other force, no surface and no impact detection.

### R3. What `at` returns

`at(t)` returns, as `Success.state`, the state of the craft at `t` (with `state.time == t`) under R2, starting from the anchor. In addition:

- `at(anchor.time)` succeeds and returns the anchor's position, velocity and propellant bit for bit. This holds for every constructible path, including an anchor at rest or moving purely radially.
- `thrusting` is true if and only if some burn has `start <= t < end` and the returned `propellant` is `> 0`.
- The returned propellant is never negative, never increases with `t`, and is bit-identical at any two times with no burn time between them.

### R4. Coasting

The trajectory is evaluated interval by interval: each interval starts from the position, velocity and propellant that `at` returns for its starting boundary.

For a coast interval starting at boundary `b`, a burn interval whose propellant at `b` is already zero, and any `t > b` inside that interval:

- **If `μ > 0`,** the returned position and velocity are bit-identical to `new KeplerPropagator().propagate(at(b).state.state, μ, (t − b) / 1e6)`, with `t − b` subtracted as integers first. If that call returns a `Failure`, `at(t)` returns `Failure(COAST_FAILED, message)` and `message` contains the name of CORE-01's failure reason.
- **If `μ = 0`,** the returned velocity is bit-identical to the velocity at `b`, and the position is within `1e-6 m + 1e-14 · R` of `r_b + v_b · (t − b)/1e6`, with `R = max(|r_b|, |r_b + v_b · (t − b)/1e6|)`.

No coasting is needed to reach a boundary from itself: a burn that starts at `anchor.time` starts from the anchor even where CORE-01 would reject the anchor as radial. A craft at rest relative to the body can therefore ignite.

A burn interval in which exhaustion occurs after `b` coasts from the exhaustion state for the rest of the interval, by CORE-01 when `μ > 0` and linearly when `μ = 0`. A CORE-01 failure of that coast is `COAST_FAILED` in the same way. Bit-identity is not required here, because the exhaustion state is internal; R6 applies.

If `at(b)` fails for a boundary `b`, `at(t)` fails with the same `reason` for every `t > b`.

### R5. Flight and prediction agree

For the same build and runtime, all comparisons in this requirement are bit for bit on position, velocity and propellant. Two failures agree if their `reason` is the same.

1. **Query history does not matter.** `at(t)` depends only on the constructor arguments and `t`. It is the same whatever was asked before, in whatever order, on the same or another instance, and from concurrent threads. (A flight loop asking every tick and a predictor asking once get the same answer.)
2. **The future does not matter.** Let two paths have equal `mu`, `propulsion` and `anchor`, and burn lists that become equal when each is truncated at some time `T` (drop burns with `start >= T`; replace each remaining `end` by `min(end, T)`). Then `at(t)` agrees on the state for every `t <= T`, and on `thrusting` and `accuracyGuaranteed` for every `t < T`. (A prediction made with burns planned for later, and live flight that does not know them yet, agree until those burns begin. An open-ended burn that the pilot later cuts at `T` has already produced the right states up to `T`.)
3. **Re-anchoring at a boundary does not matter.** Let `b` be a boundary of path `P` with `P.at(b)` a success `s`, and let `Q` be built from the same `mu` and `propulsion`, anchor `s.state`, and the burns of `P` with `start >= b`. Then `Q.at(t)` agrees with `P.at(t)` on the state and on `thrusting` for every `t >= b`. `accuracyGuaranteed` may differ, because `Q` does not know how `s` was obtained. (The game may re-anchor when a burn starts or stops and drop the history.)

Re-anchoring at a time that is not a boundary, or splitting one burn into two, is not required to be bit-identical; R6 bounds the difference.

### R6. Accuracy

Let `b` be a boundary with `at(b)` a success, and `t > b` a time no later than the next boundary. The reference `(r_ref, v_ref, p_ref)` is the exact solution of R2 from exactly the doubles that `at(b)` returned, evolved to `t`. When the path's `accuracyGuaranteed` is true at `t` (R7):

| Quantity | Limit |
| --- | --- |
| Position, `\|r − r_ref\|` | `0.01 m + 1e-12 · max(\|r_b\|, \|r_ref\|)` |
| Velocity, `\|v − v_ref\|` | `1e-5 m/s + 1e-12 · max(\|v_b\|, \|v_ref\|)` |
| Propellant, `\|p − p_ref\|` | `1e-9 kg + 1e-12 · (m_d + p_b)` |

These are per interval. Coast intervals with `μ > 0` are covered by R4 and CORE-01's own targets instead. For `t` after an exhaustion that occurs inside the interval, with `μ > 0`, the coast is CORE-01's and its own error allowance is larger, so the position and velocity limits are `1 m + 1e-12 · max(|r_b|, |r_ref|)` and `1e-3 m/s + 1e-12 · max(|v_b|, |v_ref|)`; the propellant limit is unchanged.

**Chained intervals.** A 600 s burn flown as 12,000 touching one-tick (50,000 µs) burns with identical throttle and direction and no rotation, using the values of case C in the table below except `maxThrust = 60000`, ends within `0.01 m` and `1e-4 m/s` of the exact solution of the single 600 s burn, and within `1e-6 kg` of its exact propellant.

**Exhaustion time.** `propellantExhaustedAt()` returns the smallest `t >= anchor.time` at which the propellant of R3 is exactly zero, or empty if there is no such `t` in the range of a `long`. Concretely:

- an anchor with zero propellant gives `anchor.time`;
- if it returns `T > anchor.time` and `at(T)` and `at(T − 1)` succeed, their propellants are `== 0` and `> 0` respectively;
- `T` is within `1 µs + 1e-12 · (T − anchor.time)` of the exact exhaustion instant under R2 starting from the propellant at `b`, where `b` is the last boundary before `T`;
- it depends only on the burns and the propellant, so it is answered even where `at` would fail.

### R7. Operating range and `accuracyGuaranteed`

`accuracyGuaranteed` on `at(t)` describes every interval from the anchor to `t`. An interval, up to `t`, is inside the supported range when all of the following hold.

For a coast interval with `μ > 0`: CORE-01 reports `accuracyGuaranteed` for the call in R4.

For a coast interval with `μ = 0`: `t − b` is at most 30 days.

A burn interval whose propellant at `b` is already zero counts as a coast interval here, as in R4. If exhaustion occurs inside a burn interval before `t` and `μ > 0`, CORE-01 must also report `accuracyGuaranteed` for the coast from the exhaustion state; if it does not, the flag is false.

For any other burn interval, throughout `[b, t]`:

| Quantity | Supported |
| --- | --- |
| `μ` | `0`, or `1e9` to `2e20` m³/s² |
| Orbital time scale `√(\|r\|³/μ)`, when `μ > 0` | at least 100 s (about `\|r\| ≥ 1.6e6 m` for Earth, `3.7e5 m` for the Moon) |
| Distance `\|r\|` | at most `1e12` m |
| Speed `\|v\|` | at most `1e5` m/s |
| Dry mass `m_d` | 1 to `1e9` kg |
| Propellant | at most `1e9` kg, and `(m_d + p_b)/m_d ≤ 100` |
| Exhaust velocity `v_e` | 100 to `1e5` m/s |
| Thrust acceleration `throttle · F / (m_d + p)` while thrusting | at most 200 m/s² |
| Length `t − b` | at most 21,600 s (6 h) |
| Turn rate `\|Ω\|` | at most 10 rad/s, and `\|Ω\| · (t − b) ≤ 1000` rad |

The flag is:

- **true** if every interval from the anchor to `t` meets every condition with a margin of 1 % of each bound;
- **false** if any interval violates a condition on an input or a duration (`μ`, masses, `v_e`, `t − b`, `|Ω|`), or violates a condition on distance, time scale, speed or acceleration by more than 1 % at its starting boundary or at its last instant up to `t`;
- **either** otherwise.

Inside the supported range with the 1 % margin, `at(t)` never returns `WORK_LIMIT` or `NUMERICAL_FAILURE`, except a coast with μ = 0 whose position is not representable as a finite double.

Outside the range the model still evaluates on a best-effort basis: `at(t)` returns a finite `Success` with `accuracyGuaranteed` false, or a `Failure`. `WORK_LIMIT` means the evaluation would take more work than the implementation is willing to spend; `NUMERICAL_FAILURE` means a value could not be represented or computed. Which of the two is returned, and where, is not specified, beyond being the same every time (R5.1).

### R8. Cost

On the verification machine, with no other heavy load:

- asking a new path for `at(t)` at every tick of one 6-hour burn in increasing order (432,000 calls; case C's state and body, `maxThrust = 0.5`, dry mass 900 kg, propellant 100 kg, `v_e = 30000`) takes less than 30 s in total;
- for any path with a single burn, every call to `at` returns within 30 s, including outside the supported range.

These are ceilings against algorithmic mistakes (re-integrating from the start on every tick, or not terminating), not performance targets.

## Acceptance criteria

The level is V1: a passing final report from an independent suite, authored from this contract. The suite covers at least:

1. **Rocket equation and analytic cases.** Cases A and B below, further free-space fixed-direction burns against the closed form `Δv = v_e ln(m₀/m)` and `Δx = v₀ τ + v_e (τ − (m/ṁ) ln(m₀/m))`, and a zero-thrust-time check against CORE-01.
2. **Powered flight under gravity.** Cases C to F below, and further cases across the supported range against a high-precision integration of R2 written by the verifier, including rotating thrust, exhaustion part-way through a burn, and near the limits of time scale, mass ratio and duration.
3. **Flight and prediction.** Each clause of R5, bit for bit, on paths with several burns, coasts and an exhaustion.
4. **Coasting.** R4, including bit-identity with CORE-01, ignition from rest, and `COAST_FAILED`.
5. **Propellant and exhaustion.** R3's propellant rules and every bullet of R6 "Exhaustion time".
6. **Range, failures and arguments.** The flag rules of R7, finite results or failures outside the range, and every row of R1's exception table.
7. **Chaining and cost.** R6 "Chained intervals" and R8.

### Reference cases

One burn starting at the anchor, `anchor.time = 0`, `throttle = 1`, evaluated at `t`. Inputs are the doubles nearest the decimals shown. Expected values are rounded to 1e-6 m and 1e-9 m/s. A and B are closed forms; C to F were computed by 34-digit RK4 with Richardson extrapolation. Each passes when it is within the R6 limits.

| | A: free space | B: free space, exhaustion | C: Earth orbit, prograde | D: Earth orbit, turning thrust | E: lunar braking | F: fast flyby of a light body |
| --- | --- | --- | --- | --- | --- | --- |
| `μ` | 0 | 0 | 3.98600435507e14 | 3.98600435507e14 | 4.902800118e12 | 1e9 |
| `m_d` (kg) | 1000 | 1000 | 5000 | 5000 | 5000 | 999 |
| `p₀` (kg) | 4000 | 4000 | 15000 | 15000 | 10000 | 1 |
| `F` (N) | 50000 | 50000 | 200000 | 100000, **throttle 0.5** | 45000 | 1 |
| `v_e` (m/s) | 3000 | 3000 | 3400 | 3400 | 3050 | 100000 |
| `r₀` (m) | (0, 0, 0) | (0, 0, 0) | (6771000, 0, 0) | (7000000, 0, 0) | (1838000, 0, 0) | (−900000, 25000, 0) |
| `v₀` (m/s) | (0, 0, 0) | (0, 0, 0) | (0, 7672.6, 0) | (0, 7546, 0) | (0, 1633, 0) | (90000, 0, 0) |
| `direction` | (1, 0, 0) | (1, 0, 0) | (0, 1, 0) | (0.6, 0.8, 0) | (0, −1, 0) | (0, 0, 1) |
| `Ω` (rad/s) | (0, 0, 0) | (0, 0, 0) | (0, 0, 0) | (0, 0, 0.5) | (0, 0, 0) | (0, 0, 0) |
| `end` (µs) | 120000000 | 360000000 | 200000000 | 1000000000 | 500000000 | 20000000 |
| `t` (µs) | 120000000 | 360000000 | 200000000 | 1000000000 | 500000000 | 20000000 |
| `r(t)` x | 84154.163166 | 1009698.824238 | 6598277.178623 | 3307280.037367 | 1654890.657064 | 900000.809153 |
| `r(t)` y | 0 | 0 | 1778151.510843 | 6169041.955038 | 337539.178742 | 24991.114530 |
| `r(t)` z | 0 | 0 | 0 | 0 | 0 | 0.199982 |
| `v(t)` x | 1532.476871298 | 4828.313737302 | −1713.119716565 | −6670.666492053 | −748.501318150 | 89999.999995606 |
| `v(t)` y | 0 | 0 | 10475.074668180 | 3572.800294296 | −542.931551729 | −0.888546274 |
| `v(t)` z | 0 | 0 | 0 | 0 | 0 | 0.019998220 |

In case B the propellant is exhausted at exactly 240 s; `propellantExhaustedAt()` is 240000000 within the R6 limit. Case F starts and ends far from the body and passes it at about 25 km in the middle of the burn; an integrator that sizes its steps from the orbital time scale alone misses the encounter.

## Out of scope

- Surface impact, atmosphere and drag (CORE-07, CORE-09), and any event detection other than propellant exhaustion.
- More than one gravitating body, or changing the central body (CORE-05).
- Steering laws other than a direction turning at constant angular velocity, such as holding prograde. Manoeuvre targeting is CORE-08.
- Staging, several engines, and deriving thrust or mass from blocks (CRAFT-02, CRAFT-03). `Propulsion` is one effective engine and is fixed for a path; a change is a new path.
- Attitude dynamics. A burn takes its direction and turn rate as input (CTRL-01 decides them).
- Controls, game wiring, networking, persistence, time warp and display (FLY-01, CTRL-01, UI-02, PERSIST-01, TIME-02 to TIME-04).
- Coasting states that CORE-01 does not support, such as purely radial coasting. R4 reports them; it does not add support for them.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-15 | First version. | Planning. |
| 2026-12-15 | CR-1: R6 "Exhaustion time", third bullet, measures the exact exhaustion instant from the propellant at the last boundary before `T`, not from the anchor. Approved by the requester as proposed. | Measured from the anchor it is jointly infeasible with R4 and R5.3, which round propellant to a double at every boundary. Evidence in the ExecPlan, CR-1. |
| 2026-12-15 | CR-2: R7 excepts a coast with μ = 0 whose position is not representable as a finite double from the promise of no `NUMERICAL_FAILURE`. Approved by the requester as proposed. | Such a coast is inside the range at any speed, and R1 forbids returning an infinity. Evidence in the ExecPlan, CR-2. |
