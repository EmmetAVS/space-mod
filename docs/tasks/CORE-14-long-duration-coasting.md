# CORE-14: Long-duration coasting accuracy

> **Superseded in part by [CORE-17](CORE-17-repair-server-suites.md), in force once that node is `done`:** R7, "`Format` stays `1`", as replaced by REGION-04 R10; R8, first bullet, "without conversion", for a `Format` 1 file, which REGION-04 R10 reads and next writes as `Format` 2; acceptance criteria, item 6, "every saved number unchanged", for `Format` and for the `Position` of an orbiting craft What stays of CORE-14 R8: position, velocity, `Time` and "accuracy lost" of each saved trajectory are kept bit for bit.

> **Superseded in part by [BODY-03](BODY-03-orbital-gravity-parameters.md), in force once that node is `done`:** R9, first sentence, for `BodyCatalog`.

Roadmap node: **CORE-14** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`. Evidence: [`prototypes/CORE-14/`](../../prototypes/CORE-14/README.md).

Verification level: V1

Requirements in this document are binding. Where this spec and a contract document differ, this spec governs; the statements it replaces are listed under "Supersedes".

## Contract documents

- `docs/tasks/001-orbital-simulator.md`: CORE-01's failure reasons and their precedence, near-radial rule and supported range.
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §2 (universe time) and §3 (body-centred states and conversion between bodies).
- `docs/decisions/CORE-04-trajectory-events-prediction.md`: §3 (P1 to P4) and §4 (Kepler coast).
- `docs/tasks/CORE-06-initial-powered-flight.md`: R4 to R8.
- `docs/tasks/CORE-07-event-detection.md`: R2, R3, R5 to R7 and R10.
- `docs/tasks/CORE-11-exact-time-propagation.md`: R3 (S1, S2, K) and R5.
- `docs/tasks/CORE-13-propagator-audit-fixes.md`: R2 and R3.
- `docs/tasks/BODY-01-body-catalog.md`: `μ` and mean radius `R` of the Sun, the Earth and the Moon.
- `docs/tasks/FLY-01-craft-in-orbit.md`: R2.
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R3 and R6 to R10.
- `docs/tasks/PLAT-03-astronomical-clock.md`: R4.

## Objective

A coasting craft's saved state is replaced every 30 days by a computed one. Each replacement rounds, and the errors add up: after 1,000 years a low Earth orbit is about 40 m from where its saved state leads, and some elongated solar orbits are 10 km off. Time warp would expose this. The clock also stops at about 285 years.

After this node a coast is always computed from the state that was saved when something last changed the orbit. Its error does not grow with elapsed time, and the clock runs for about 146,000 years.

## Terms

- **Saved state** (anchor): the central body, instant, position and velocity from which a coast is computed.
- **Exact motion:** two-body motion with the body's `μ`, starting from the doubles of the saved state taken as exact numbers.
- **Clock limit:** `2^62` = 4,611,686,018,427,387,904 µs, about 146,000 years.
- **`r₀`, `v₀`; `r`, `v`:** the saved position and velocity; those of the exact motion at the instant asked for.
- **Time scale** at distance `d`: `√(d³/μ)`. It is 806 s at the Earth's mean radius, 1,034 s at the Moon's and 1,593 s at the Sun's.
- **Supported coast:** `μ` from `1e-2` to `2e20` m³/s², `|r₀|` from 10 m to `1.5e13` m, eccentricity at most 10, time scale at `|r₀|` at least 100 s, and not exactly radial.
- **ε**, **K**, **S1**, **S2:** as in CORE-11 (`2⁻⁵³`, 2048, the two smoothness statements).

## Requirements

### R1. Public API

In `core`, package `spacemod.motion`:

```java
public final class Coast {
    public static Coast of(AstroState anchor, double mu);
    public AstroState anchor();
    public CoastResult at(long t);
}
```

- `at(t)` gives the state at universe instant `t`, before or after the anchor's. The body identifier is the anchor's. The elapsed time is exact for every pair of `long` values.
- At the anchor's own instant the result is a `Success` with the anchor's position and velocity bit for bit, whatever the anchor.
- Otherwise it is a `Failure` with CORE-01's reason and precedence: `INVALID_INPUT` and `UNSUPPORTED_RADIAL` as CORE-01 defines them, and `UNSUPPORTED_MIN_DISTANCE` when the exact motion between the anchor's instant and `t` comes closer to the centre than `10⁻⁶ |r₀|`. The instant from which that failure is given is within 1 ms of the exact one. A supported coast has no other failure.
- Apart from `NullPointerException` for a null anchor, neither method throws.
- `Coast` is immutable and thread-safe. `at` depends only on the anchor, `mu` and `t`, bit for bit, on the same build and runtime.

Additional members and non-public types are the implementer's choice.

### R2. Accuracy at any elapsed time

For a supported coast about any body, every `Success` at an instant where the time scale at `|r|` is at least 100 s satisfies:

- position error at most `0.01 m + 10⁻¹⁴ · max(|r₀|, |r|)`;
- velocity error at most `10⁻⁵ m/s + 10⁻¹⁴ · max(|v₀|, |v|)`.

The errors are measured from the exact motion. The limits hold at every instant up to the clock limit in either direction, and do not contain the elapsed time or the number of revolutions. They are the same for circular, very elongated, parabolic and hyperbolic paths.

What this means:

| Path | Position limit |
| --- | --- |
| Any orbit about the Earth or the Moon that stays within 10⁹ m | 1.001 cm |
| About the Sun, at 1 au | 1.2 cm |
| Any bound orbit whose farthest point is below 9.9 × 10¹³ m (660 au) | below 1 m |
| Escape at 30 km/s for 146,000 years (1.4 × 10¹⁷ m) | 1.4 km, where neighbouring `double` values are 16 m apart |

An escaping craft recedes without bound, so its limit grows with its distance, and only with that. Instants with a shorter time scale lie deep inside the body (within 0.25 radii of the Earth's centre, 0.21 of the Moon's, 0.16 of the Sun's) and have no accuracy limit.

### R3. The accuracy guarantee

- `accuracyGuaranteed` is true in every `Success` of a supported coast, and false in every `Success` of any other. It does not depend on `t`. Within a relative `10⁻⁹` of a bound of the supported coast it may be either.
- For a supported coast about the Sun, the Earth or the Moon, S1 and S2 hold with K = 2048 at all instants whose distance is at least `R / 2`, over the whole coast and up to the clock limit. S2 has no restriction to 30-day spans.

### R4. The saved state changes only when the orbit changes

- Ticking, saving, loading, unloading, time passing on a client, and any later faster passage of time leave the saved state as it is, bit for bit. Only a burn, a command, or a change of central body or model replaces it.
- The state shown, flown or predicted at an instant is therefore bit-identical whether universe time reached that instant by ticks, in one step, or across any number of saves and restarts.
- The guarantee is stated for each arc: from one saved state to the next. A new arc is measured from its own saved state, including an arc that starts at a change of central body.

### R5. Every coast uses the same function

Each statement is bit for bit, with failures corresponding by reason.

- **`KeplerCoast`:** its state at `t` is that of `Coast.of(anchor, mu).at(t)`.
- **The mod:** `CoastingOrbit.stateAt(t)` gives the state or failure of `Coast` for its anchor. The mod has no rule of its own for moving an anchor in time.
- **`FlightPath`:** in a coast interval (CORE-06 R4) starting at boundary `b` with `μ > 0`, the state at `t > b` is that of `Coast` with the state at `b` as its anchor. A failure is `COAST_FAILED`, with a message containing the reason's name. The same holds after the tank runs dry inside a burn interval, for `t > T` with `T = propellantExhaustedAt()` and the state that `at(T)` returns as the anchor.
- **`accuracyGuaranteed`** for these coasts follows R3, with `KeplerCoast` still reporting false when accuracy was lost before the anchor.

### R6. Trajectory segments, bounds and apsides

- A `KeplerCoast` has one segment, `[anchor.t, Long.MAX_VALUE)`, with cause `ANCHOR`. No 2²⁰-hop limit applies.
- `bound(from, to)` meets CORE-07's B1, B2, B3 and R3.4 over intervals of any length. `minDistance` is at least `(1 − 10⁻⁸)` times the smallest distance on the interval, and `maxDistance` at most `(1 + 10⁻⁸)` times the apoapsis distance, or the larger end distance if the path is not closed. It is empty if there is no state at `from` or at `to`.
- `apsides` reports each apsis in `(from, to]` exactly once, within 10 µs of the exact motion's, however far from the anchor. No apsis is reported at or after an instant without a state. The eccentricity threshold (`10⁻³`) and the tolerance of `value` are unchanged.
- CORE-07 R5, R6 and R10 hold for spans of any length up to the clock limit.

### R7. The clock limit and saved data

- The universe clock advances up to the clock limit and stops there. It is still saved and shown exactly.
- `Clock` in the universe file, and the value of an old clock file, may be from 0 to the clock limit. A trajectory's `Time` may be from 0 to `Clock` + 50,000. Values outside are refused as PERSIST-01 R8 and R9 say. `Format` stays `1`.
- No accepted value makes loading, a tick, a command or a query take longer because of the time between `Time` and `Clock`.
- "Accuracy lost" becomes true only when a burn (including the coast up to its start) reports accuracy not guaranteed. A saved true value stays true, as before.

### R8. Existing saves

- Existing universe files load without conversion. Position, velocity, `Time` and "accuracy lost" are kept bit for bit.
- Within 30 days of a saved state, the craft is where the previous build would have put it to within the sum of CORE-01's limit and R2's. The largest changes measured over 100,000 orbits of each kind:

| Orbits | Earth | Moon | Sun |
| --- | --- | --- | --- |
| Eccentricity below 0.72 | 0.03 mm | 0.01 mm | 1.6 mm |
| Eccentricity 0.72 to 0.99 | 0.2 mm | 0.04 mm | 5.3 mm |

- Error that 30-day replacement has already put into a saved state stays: the original state is gone. In a low Earth orbit it was at most 0.7 mm after one year of running time, 9 mm after five and 3 cm after ten (200 orbits each). From the first load on, nothing is added to it.

### R9. What stays the same

- This node does not change what `KeplerPropagator`, `ExactPropagation`, `HopCoast` or `BodyCatalog` compute. CORE-13 R2 and R3 continue to hold. `HopCoast` is deprecated and nothing in the main sources of `core` or `mod` uses it.
- `KeplerCoast.HOP_MICROS` and `Segment.Cause.REANCHOR` remain, so that existing code compiles. Both are deprecated and no shipped provider uses them.

### R10. Cost

On the reference machine, once the JVM is warm and with no other heavy load:

- `at` takes at most 1 µs on average, and `of` at most 5 µs, over a mix of supported ellipses and hyperbolas;
- no single call to either takes more than 1 ms because of its inputs, whatever they are;
- the average cost of `at` 100,000 years from the anchor is at most 1.5 times that within 30 days.

CORE-01's P9 and CORE-06 R8's ceilings hold.

### R11. Documentation

`docs/architecture.md`, `docs/orbit-engine.md`, `docs/event-detection.md` and `docs/powered-flight.md` describe this behaviour where they now describe 30-day hops. `docs/orbit-engine.md` states R2's limits, the supported coast, and the limitations below.

## Limitations

- **Circular orbits placed by command** are not exactly circular, because their speed is rounded to a `double`. By estimate, a low orbit drifts from the ideal circle by up to about 10 m in 146,000 years. It is a property of the saved state, not an error of the coast.
- **The Earth and the Moon** still follow a single propagation from their epoch. They are by definition where the catalog puts them, so craft states about them are unaffected. After 146,000 years they are 82 m and 0.6 m from the exact motion of their elements.
- **Rotation angles** are computed from seconds in a `double`. By estimate, a point on the Earth's equator is then placed to about 1 mm at 285 years and about half a metre at the clock limit. Orbits are unaffected.
- **Older builds** refuse a universe file whose clock is above 2^53, and change nothing.

## Acceptance criteria

The level is V1: a passing final report from an independent suite, authored from this contract. The suite covers at least:

1. **R2:** errors against an independent high-precision reference (at least 40 significant digits), at 1, 100, 1,000 and 100,000 years, at the clock limit, and at random instants between.
   - Bodies: the Sun, the Earth and the Moon, and other `μ` and distances across the supported range.
   - Paths: circular and nearly circular (eccentricity 0 and 10⁻¹⁷ to 10⁻³), ordinary, 0.72 to 0.99, 0.99 to `1 − 10⁻¹²`, within 10⁻⁹ of 1 and exactly parabolic, hyperbolic up to 10, and near-radial.
   - Instants: random, and concentrated near periapsis passages and half periods.
   - Both random sampling and a targeted search that starts from the worst cases. The report states the largest error as a fraction of the limit for each family, and shows that it does not rise with elapsed time.
2. **R1 and R3:** failures, precedence, `long` extremes, the near-radial instant, and the flag just inside and outside each limit of the supported coast.
3. **R3 smoothness:** S1 and S2 by dense and random sampling and a targeted search, around half periods, periapsis passages and the anchor, up to the clock limit.
4. **R4 and R5:** each equality bit for bit; one step against many; random query order and several threads; `FlightPath` coasts longer than 30 days before, between and after burns and after exhaustion; arcs that start in one body's frame from a state converted from another's.
5. **R6:** bounds over intervals from 1 µs to 100,000 years; apsides at 1, 1,000 and 100,000 years; crossings of an atmosphere 1,000 years from the anchor against exact times; a year-long search and schedule.
6. **R7 and R8:** files with `Clock` and `Time` just inside and outside the limits, including the clock limit with `Time` 0 on 100 craft, for which the server starts and ticks normally; the clock stopping at the limit; a world written by the build on `main` at approval, reopened with every saved number unchanged; saved states unchanged after ticks, saves and restarts.
7. **R9 and R10**, with P9 as CORE-01 prescribes.
8. **Everything else.** `./gradlew build` and `./gradlew :mod:runGameTestServer` pass with this node's suite in place. Where an accepted suite still asserts a statement listed under "Supersedes", CORE-14's verification agent changes that assertion to this spec, and nothing else in that suite. The freeze record lists each such change, with the updated manifest and a new tag for that suite.

CORE-01's held-out set need not be rerun if `KeplerPropagator` and the classes it uses are unchanged except for the visibility of their members. Otherwise it is rerun as CORE-13's acceptance criterion 6 describes.

## Supersedes

- `docs/decisions/CORE-02-coordinate-time-identity.md`: §3, "Coasting states"
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §3, "What CORE-01's range means over time", first and second bullets, for coasting craft
- `docs/decisions/CORE-04-trajectory-events-prediction.md`: §3 P3, "the Kepler coast names its 30-day hops"
- `docs/decisions/CORE-04-trajectory-events-prediction.md`: §4, "Kepler coast (CORE-01)"
- `docs/tasks/CORE-06-initial-powered-flight.md`: R4, first bullet, as replaced by CORE-11 R5.2
- `docs/tasks/CORE-06-initial-powered-flight.md`: R4, the paragraph on a burn interval in which exhaustion occurs
- `docs/tasks/CORE-06-initial-powered-flight.md`: R6, the limits for `t` after an exhaustion inside the interval
- `docs/tasks/CORE-06-initial-powered-flight.md`: R7, the condition for a coast interval with `μ > 0` and for the coast after exhaustion, and "throughout `[b, t]`" for a burn interval in which the tank runs dry
- `docs/tasks/CORE-07-event-detection.md`: R3.1 (states, hop limit, segments and bounds of `KeplerCoast`)
- `docs/tasks/CORE-07-event-detection.md`: R7 (apsides for each hop, and at hop boundaries)
- `docs/tasks/CORE-07-event-detection.md`: acceptance criteria, items 3, 6 and 9, where they mention hops or the rule in R3.1
- `docs/tasks/CORE-11-exact-time-propagation.md`: R3, table row for `FlightPath.at`, the 30-day limit on coast intervals, and CORE-06 R7's conditions after the tank runs dry
- `docs/tasks/CORE-11-exact-time-propagation.md`: R5.2, first two sentences
- `docs/tasks/CORE-11-exact-time-propagation.md`: R5.4
- `docs/tasks/FLY-01-craft-in-orbit.md`: R2, first bullet, "re-anchored as CORE-02 §3 requires"
- `docs/tasks/FLY-01-craft-in-orbit.md`: R2, second bullet, second sentence
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R3, first bullet (`HopCoast.stateAt`) and second bullet (`Clock − Time`)
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R6, `state_guaranteed`
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R7, second and third bullets, where they mention hops
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R8, R9 and R10, the limit of 2^53
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: acceptance criteria, items 1 and 5, where they mention hops
- `docs/tasks/PLAT-03-astronomical-clock.md`: R4, for a clock that has reached its limit, as replaced by PERSIST-01

## Replaced statements

**CORE-02 §3, "Coasting states":**

> Its state at `t` is computed from the anchor in one CORE-01 call, never by stepping tick by tick, and is not written back as the new anchor each tick. A new anchor is taken when the trajectory changes (a burn, a change of central body) and before `|t − epoch|` exceeds 30 days.

It now reads: its state at `t` is computed from the anchor by `Coast` (R1), never by stepping, and is never written back. A new anchor is taken only when the trajectory changes (R4).

**CORE-02 §3, "What CORE-01's range means over time":**

> Accuracy is promised only for `|Δt|` ≤ 30 days (2,592,000 s), and only for μ, distance and eccentricity inside its supported range.

> Re-anchoring chains calls. Each is within tolerance for its own inputs, but CORE-01 promises nothing about the error accumulated over months of anchors. A node that needs long-term accuracy states and tests its own tolerance.

Both remain true of `KeplerPropagator`. For coasting craft, R2 and R3 apply instead.

**CORE-04 §3, P3:**

> CORE-06 names burn boundaries (not exhaustion); the Kepler coast names its 30-day hops.

It now reads: CORE-06 names burn boundaries (not exhaustion); the Kepler coast names no instant.

**CORE-04 §4, "Kepler coast (CORE-01)":**

> States come from `KeplerPropagator` on the hop grid of the mod's `CoastingOrbit`: the anchor moves only by whole 30-day hops, so predicted and flown bits agree (CORE-02 §3). Hops are re-anchoring points and segment boundaries. `bound` takes `minDistance` from `Diagnostics.minimumDistanceInSpan` of a call spanning the interval, […] P4 holds for CORE-01's near-radial and radial failures by their definitions; for its solver and numerical failures it is hypothesis HA.

Replaced by R5 and R6. Predicted and flown bits agree because both use `Coast` with the same anchor. P4 holds by R1 and R3 for supported coasts. HA remains a hypothesis for unsupported ones.

**CORE-06 R4, first bullet, as replaced by CORE-11 R5.2:**

> For a coast interval of CORE-06 R4 starting at boundary `b` with `μ > 0`, and any `t > b` inside it, position and velocity are bit-identical to `ExactPropagation.propagate(at(b).state.state, μ, t − b)`. If that returns a `Failure`, `at(t)` returns `Failure(COAST_FAILED, message)` and `message` contains the name of CORE-01's failure reason.

Replaced by R5. The rest of CORE-11 R5.2 stands.

**CORE-06 R4, burn interval in which the tank runs dry:**

> A burn interval in which exhaustion occurs after `b` coasts from the exhaustion state for the rest of the interval, by CORE-01 when `μ > 0` and linearly when `μ = 0`. A CORE-01 failure of that coast is `COAST_FAILED` in the same way. Bit-identity is not required here, because the exhaustion state is internal; R6 applies.

It now reads: after the tank runs dry inside a burn interval, the rest of the interval is a coast interval that starts at `T = propellantExhaustedAt()` from the state `at(T)` returns (CR-1). R5 applies to it when `μ > 0`, and CORE-06 R4's second bullet when `μ = 0`.

**CORE-06 R6:**

> Let `b` be a boundary with `at(b)` a success, and `t > b` a time no later than the next boundary. […] For `t` after an exhaustion that occurs inside the interval, with `μ > 0`, the coast is CORE-01's and its own error allowance is larger, so the position and velocity limits are `1 m + 1e-12 · max(|r_b|, |r_ref|)` and `1e-3 m/s + 1e-12 · max(|v_b|, |v_ref|)`; the propellant limit is unchanged.

For a burn interval in which the tank runs dry, CORE-06 R6, measured from the start `b` of the interval, applies up to `T`. After `T` it applies only while `t − b` is at most 6 h (CR-1) and, when `μ > 0`, only at instants where the time scale at `|r|` is at least 100 s, as in R2 (CR-2). From `T` on, the coast is measured from the state at `T`, by R2 when `μ > 0` and by CORE-06 R4's second bullet when `μ = 0`.

**CORE-06 R7:**

> For a coast interval with `μ > 0`: CORE-01 reports `accuracyGuaranteed` for the call in R4.

> If exhaustion occurs inside a burn interval before `t` and `μ > 0`, CORE-01 must also report `accuracyGuaranteed` for the coast from the exhaustion state; if it does not, the flag is false.

In both, "CORE-01 reports" now means R3 for the coast from that state. There is no limit on its length.

> For any other burn interval, throughout `[b, t]`:

When the tank runs dry inside a burn interval, CORE-06 R7's conditions on that interval, including its length, apply up to exhaustion only (CR-1). The rest is a coast interval and has the conditions of one: R3 for the state at `T` when `μ > 0`, and at most 30 days from `T` when `μ = 0`.

**CORE-07 R3.1:**

> The state at `t` is that of `HopCoast.stateAt(anchor, mu, t)` (CORE-11 R5.1), bit for bit, which is also what `mod`'s `CoastingOrbit` returns for the same anchor. Its failure is a `Failure` whose reason names the `FailureReason`; `accuracyGuaranteed` is true only if `accuracyLost` is false and `HopCoast.stateAt` reports it. More than 2²⁰ hops from the anchor (about 86,000 years) `at` may return a `Failure` instead. Segments are the hops `[anchor.t + k·HOP_MICROS, anchor.t + (k+1)·HOP_MICROS)`; the first has cause `ANCHOR`, later ones `REANCHOR`; […] `bound` follows CORE-04 §4 […]

Replaced by R5 and R6. The model stays `MODEL`, the segment stays warp eligible, `otherAcceleration` stays 0, and a failure's reason still names the `FailureReason`.

**CORE-07 R7:**

> […] for each segment (hop) from the state `(r₀, v₀)` at that segment's start: the conic through it has eccentricity `e` […]

> Apsides are not canonical in the sense of R5 (CORE-04 §5): each hop computes its own conic, so an apsis within a microsecond of a hop boundary may be reported twice or not at all. Elsewhere each is reported exactly once.

There is one conic, that of the anchor, and each apsis is reported exactly once (R6). The rest of R7 stands.

**CORE-07 acceptance criteria:** item 3's "each apsis reported once where it is more than 10 µs from a hop boundary" has no exception now; item 6's events "exactly on segment boundaries (hop starts, burn starts)" are burn starts and former hop instants; item 9's "`KeplerCoast` agrees bit for bit with the rule in R3.1" means R5.

**CORE-11 R3, row `FlightPath.at`:**

> every interval from the anchor to `t` meets CORE-06 R7's conditions, except that an interval may last up to 30 days.

A coast interval with `μ > 0` may last up to the clock limit. Other intervals keep their limits; those of a burn interval in which the tank runs dry apply up to exhaustion only, as under CORE-06 R7 above.

**CORE-11 R5.4:**

> `spacemod.coast.CoastingOrbit` uses `HopCoast`: its `stateAt(t)` gives the state or failure of `HopCoast.stateAt` for its anchor, `advanceTo(now)` moves the anchor to the state of `HopCoast.reanchor` and leaves it unchanged on failure, and it contains no hop or propagation rule of its own. FLY-01 R2 continues to hold.

Replaced by R5. `advanceTo` is removed. CORE-11 R5.1 and R5.5, as replaced by CORE-13, still describe the deprecated `HopCoast`.

**FLY-01 R2:**

> […] computed by `core`'s propagator and re-anchored as CORE-02 §3 requires.

> A craft keeps coasting beyond 30 days; no accuracy beyond CORE-01's is promised there.

The first now ends: computed by `core`'s `Coast`. The second now reads: at any time R2 of CORE-14 holds, measured from the placed state. The 30-day comparison with closed-form circular motion stands (see Limitations).

**PERSIST-01 R3:**

> It is bit for bit what `HopCoast.stateAt` gives, with the catalog's gravitational parameter, for the anchor last set by a placement command or committed by a burn.

> In every universe file written after the server has run 20 ticks, `Clock − Time` of each trajectory is at most `HopCoast.HOP_MICROS + 1,000,000` µs, for unloaded craft too, unless `core` cannot compute the next hop.

In the first, `Coast` replaces `HopCoast.stateAt`. The second is removed: `Time` stays that of the last change (R4).

**PERSIST-01 R6, `state_guaranteed`:** "`HopCoast.stateAt` for the anchor at `time` reports accuracy not guaranteed" now means `Coast`.

**PERSIST-01 R7:**

> "Accuracy lost" becomes true when anything that moves the stored anchor, a 30-day hop or a burn (including the coast up to the start of the burn), reports accuracy not guaranteed.

Only a burn does so now (R7 of this spec). In the third bullet, "every later hop, burn, unload, save and restart" loses "hop".

**PERSIST-01 R8, R9 and R10:** "from 0 to 2^53" and

> The clock does not advance beyond 2^53 (9,007,199,254,740,992 µs, about 285 years).

The limit is now the clock limit, `2^62` µs. PLAT-03 R4's exception applies to a clock that has reached it.

**PERSIST-01 acceptance criteria:** in item 1, "times before, at and after hop boundaries" are now any times; item 5's "unguaranteed hop" no longer sets the flag.

## Out of scope

- Time warp itself (TIME-02), and changes of central body (CORE-05).
- Drag, uneven gravity, N-body effects, relativity and anything interstellar.
- Moving the Earth or the Moon, more precise rotation angles, and wider ranges for burns.
- Repairing states that earlier builds already replaced.

## Change requests

### CR-1: the guarantee once the tank is dry inside a long burn

- Requirement: R5, with the replacements for CORE-06 R4, R6 and R7 and CORE-11 R3 under "Replaced statements".
- Cause: the spec gave two answers for a burn interval longer than 6 h in which the tank runs dry. R5 said that the coast after exhaustion also meets R2 and R3, so its guarantee did not depend on time. But CORE-06 R7 limits the whole burn interval to 6 h, coast included, and this spec said that other intervals keep their limits. Behind both is that CORE-06 starts no new arc when the tank runs dry, although it does when a burn ends by command. Its R6 therefore keeps measuring from ignition, and any error at the end of the burn grows with time.
- Where the cause is: this spec, "Replaced statements", CORE-06 R7 and CORE-11 R3. It replaced the condition on the coast after exhaustion but not the limits on the interval that contains it. The missing arc is in CORE-06 R4 and R6 (`done`), where it did no harm because the guarantee ended after 6 h.
- Fix at the source: proposed, and it is this change: the interval's conditions apply up to exhaustion only. The code needs a small change, because candidates C1 and C2 apply the 6 h to the whole interval. The coast itself is accurate: after exhaustion C2 used at most 1.4 × 10⁻⁵ of R2's position limit over 8,000 states (report R002). Keeping the limit on the whole interval was rejected: a craft whose burn command outlasts its fuel would lose the guarantee, and with it warp, 6 h after ignition.
- A new arc at `T`: the coast starts from the state `at(T)` returns, a state a caller can see. The state at exhaustion lies between two microseconds and is internal, so an accuracy measured from it could not be checked. Without gravity the 30 days of every other coast with `μ = 0` follow. Nothing promised before is weakened: R6 still applies for the 6 h to which the guarantee was limited.
- Keeping R6 beyond 6 h was rejected. Measured from ignition, C2 is 0.84 m off after 100 years in low Earth orbit with the game's engine and 1.2 km at the clock limit, where R6 allows 1 m. A perfect burn whose final state is only rounded to `double` is still 1.1 to 41 m off there, depending on the orbit. Without gravity, turning burns exceed R6 by up to 9.7 times after 30 days. Meeting it would need more than double precision in the burn and in the state handed on, which the game loses when it commits a state.
- Inherited by: none.

### CR-2: CORE-06 R6 after the tank runs dry, deep inside the body

- Requirement: the replacement for CORE-06 R6 under "Replaced statements", as CR-1 wrote it.
- Cause: after `T`, R6 cannot be met close to the centre. It measures from the start of the interval, so it includes the burn's error at `T` and the rounding of the state at `T` to `double`, and a close pass by the centre magnifies both. R2 exempts instants where the time scale at `|r|` is below 100 s, but CR-1 did not carry that exemption over. CR-1 also brought more of these instants under tight limits. It put the limits of R6's table (`1e-5 m/s`) in place of the wider ones CORE-06 had after exhaustion (`1e-3 m/s`), and it made the guarantee depend on the state at `T` alone, so that paths which later dive to the centre have it too.
- Example: Earth, from `(7e6, 0, 0)` m at circular speed `(0, √(μ/7e6), 0)`; dry mass 1,000 kg, propellant 10,764 kg, thrust 117,640 N, exhaust velocity 3,000 m/s; one burn over `[0, 6 h)` towards `(0, −1, 0)`. The tank is dry at `T` = 274,498,470 µs. At 1,062,042,860 µs the craft is 6.6 km from the centre, where the time scale is 0.027 s, and the guarantee is true. The velocity is 1.7 × 10⁻⁴ m/s from that of an integration with 8 times finer steps, where R6 allows 1.03 × 10⁻⁵ m/s (implementer's measurement; the cause review confirmed the rest of this example). Changing one component of the state at `T` by its last digit alone moves the velocity there by up to 1.3 × 10⁻⁶ m/s.
- Extent, for candidate C3 over 1,500 retrograde burns that leave 0.2 % to 30 % of circular speed (implementer's measurements, not repeated by the cause review): at 100 s or more, at most 0.03 of R6's position limit and 0.06 of its velocity limit. Below that, the velocity error reaches 0.84 of its limit at 30 to 100 s, 2.4 times it at 10 to 30 s, 24 times at 1 to 10 s, and 1.4 × 10⁷ times under 1 s. Rounding the state at `T` alone, as R5 requires, accounts for up to 2.25 × 10⁴ times the velocity limit under 1 s.
- Where the cause is: this spec, "Replaced statements", CORE-06 R6, as CR-1 wrote it. That R6 measures from the start of the interval comes from CORE-06 (`done`).
- Fix at the source: proposed, and it is this change: the clause gets R2's condition. It needs no change to the code. A more precise burn or coast would not help, because the coast starts from the `double`s that `at(T)` returns (R5). Going back to CORE-06's wider limits was rejected: they are still exceeded nearest the centre, and where R6 still applies the tighter ones are met with a wide margin. Withholding the guarantee from such coasts was rejected: it would then depend on more than the saved state (R3), and differ between `FlightPath` and `Coast` (R5).
- Inherited by: STAR-01, if it adds very dense bodies. For the Sun, the Earth and the Moon the exempt instants are deep inside the body (R2). At one solar mass they reach about 110,000 km from the centre, far outside a white dwarf or a neutron star, so STAR-01 would have to revisit this exemption and R2's.
- Cause review: docs/decisions/CORE-14-cause-review.md

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-24 | First version. | Planning. |
| 2026-12-25 | CR-1: when the tank runs dry inside a burn interval, CORE-06 R7's conditions on that interval, including its length, apply up to exhaustion only (Supersedes; Replaced statements, CORE-06 R7 and CORE-11 R3). Approved by the requester as proposed. Also approved: the rest of the interval is a coast interval that starts at `T = propellantExhaustedAt()` from the state `at(T)` returns, so with `μ = 0` its guarantee lasts at most 30 days; CORE-06 R6, measured from the start of the interval, applies after `T` only up to 6 h (R5; Supersedes; Replaced statements, CORE-06 R4 and R6). | R5 and CORE-06 R7 gave different flags for such an interval longer than 6 h (verification reports R001 and R002), and CORE-06 R6 cannot be met over long spans when measured from ignition. |
| 2026-12-25 | CR-2: after the tank runs dry inside a burn interval with `μ > 0`, CORE-06 R6, measured from the start of the interval, applies only at instants where the time scale at `\|r\|` is at least 100 s, as R2 does (Replaced statements, CORE-06 R6). The limits of R6's table after `T` date from CR-1, whose row above does not say so: before it, CORE-06's wider limits (`1 m`, `1e-3 m/s`, plus relative terms) applied there. CR-2 keeps the table's limits. | Close to the centre the rounding of the state at `T` is magnified beyond R6's limits, whatever the code does. Reviewed in `docs/decisions/CORE-14-cause-review.md`. |
