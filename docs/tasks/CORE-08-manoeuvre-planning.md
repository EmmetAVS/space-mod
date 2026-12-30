# CORE-08: Manoeuvre planning

Roadmap node: **CORE-08** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`. Evidence for the numbers below: [`prototypes/CORE-08/`](../../prototypes/CORE-08/README.md).

Verification level: V1

Requirements in this document are binding. They tighten the roadmap's "Done when" for CORE-08 and do not loosen it.

## Contract documents

- `docs/tasks/CORE-06-initial-powered-flight.md`: R1 to R7 (`Propulsion`, `FlightState`, `Burn`, `FlightPath` and their accuracy).
- `docs/tasks/CORE-07-event-detection.md`: R2 (the `Trajectory` contract) and R3.2 (`PoweredTrajectory`).
- `docs/tasks/CORE-14-long-duration-coasting.md`: R1 to R3 (`Coast`, the supported coast, coast accuracy).
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §1 (units), §2 (universe time), §3 (body-centred inertial frames).

## Objective

Provide, in the headless `core` project, what a map view, a flight computer or time warp needs to plan a flight about one central body:

- turn manoeuvres, each an instant and a change of velocity, into engine burns, and predict the path and the propellant left;
- find the two manoeuvres that raise or lower an orbit (Hohmann) or that meet a moving target (Lambert);
- say when leaving is cheap.

A planned burn is finite, but it puts the craft on the path the instantaneous manoeuvre would have given. Plans therefore hold when flown, with no correction afterwards.

No Minecraft class, user interface, autopilot, persistence or change in `mod` is part of this node.

## Terms

- **Craft:** a central body, an engine with its dry mass, and a state with propellant. It coasts from that state unless a plan burns.
- **Node:** an instant and a change of velocity `Δv`, applied at that instant.
- **Node axes,** at a state `(r, v)`: prograde `P = v/|v|`; normal `N = (r × v)/|r × v|`; radial `R = P × N`, which points away from the body on a circular orbit. A triple `(p, n, q)` in node axes means `pP + nN + qR`.
- **Intended path:** the motion if every node took effect at once: a coast from the craft's state, at each node the velocity changed by its `Δv` in the node axes of the state just before it, then a coast from there.
- **Full-throttle time** `T` of a node: `(m/ṁ)(1 − exp(−|Δv|/v_e))`, with `m` the craft's mass before the burn and `ṁ = maxThrust/v_e`. **Burn angle:** `T √(μ/|r|³)` radians at the node: the angle a circular orbit there turns through meanwhile.
- **Transfer:** a departure, a coast and an arrival, with a node at each end.
- **Period scale** of a path at an instant: `2π √(|r|³/μ)`.

## Public API

Package `spacemod.plan` in `core`, Java 21, depending only on the JDK and existing `core` packages. The signatures below must exist and be public. Further members and types are the implementer's choice.

```java
public record Craft(String body, Propulsion propulsion, FlightState state)

public record ManoeuvreNode(long time, Vector3 deltaV) {        // µs; m/s in node axes: x prograde, y normal, z radial
    public static ManoeuvreNode between(long time, StateVector before, Vector3 velocityAfter);
    public Vector3 inertial(StateVector before);                // the change of velocity in astronomical axes
}

public final class ManoeuvrePlanner {
    public ManoeuvrePlanner(BodyCatalog catalog);
    public PlanResult plan(Craft craft, List<ManoeuvreNode> nodes);
}

public sealed interface PlanResult {
    String body();
    record Success(ManoeuvrePlan plan) implements PlanResult
    record Failure(String body, PlanFailure reason, int node, String message) implements PlanResult   // node: index in the list
}

public enum PlanFailure { NO_STATE, INSUFFICIENT_PROPELLANT, NO_TIME, NO_BURN_FOUND }

public record ManoeuvrePlan(Craft craft, List<PlannedBurn> burns, PoweredTrajectory trajectory) {
    public String body();
}

public record PlannedBurn(ManoeuvreNode node, Burn burn, AstroState intended, AstroState predicted,
                          double propellantUsed, double propellantLeft)

public final class Lambert {
    public record Arc(Vector3 departureVelocity, Vector3 arrivalVelocity) {}
    public static List<Arc> solve(double mu, Vector3 from, Vector3 to, long micros, Vector3 normal, int revolutions);
}

public record Transfer(String body, long departure, long arrival, int revolutions,
                       List<ManoeuvreNode> nodes, double totalDeltaV)

public final class TransferPlanner {
    public TransferPlanner(BodyCatalog catalog);
    public Optional<Transfer> hohmann(Craft craft, long departure, double radius);
    public DepartureWindows rendezvous(Craft craft, Trajectory target, RendezvousRequest request);
}

public record RendezvousRequest(long earliest, long latest, int parts, long longestFlight,
                                double lowestDistance, Vector3 offset)

public record DepartureWindows(String body, List<Part> parts) {
    public record Part(long from, long to, Optional<Transfer> cheapest) {}
    public Optional<Transfer> best();
}
```

## Requirements

### R1. General

- Units are those of CORE-02 §1; instants are universe time in microseconds. `μ` is the catalog's value for the named body.
- Every operation is a pure function of its arguments and is safe to use from several threads. The same arguments give the same result bit for bit.
- Every plan, plan failure, transfer and set of windows names its central body, which is the craft's.
- Records copy the lists they are given.
- Nothing here changes what existing `core` classes compute. `./gradlew :core:check` passes.

### R2. Plans

`plan(craft, nodes)` returns a `Success` or the first `Failure` in node order.

- `burns` has one entry for each node, in order, except that some nodes get no burn and are treated as absent throughout. A node with `|Δv| < 1e-9 m/s` never gets one. `plan` first seeks a `Success` with a burn for every other node. If it finds none, it also leaves out every node with `|Δv| < 0.001 m/s`, and its result, success or failure, is that of this second attempt. An empty list, or one with only nodes that are left out, succeeds with no burns.
- `trajectory` is a `PoweredTrajectory` about the craft's body from the craft's state with exactly the burns in `burns`, `accuracyLost` false. It continues after the last burn as a coast.
- For each burn `b`: `predicted` is the state of `trajectory` at `b.end`, bit for bit. `intended` is the state of the intended path at `b.end`. `propellantLeft` is `trajectory`'s at `b.end`, and `propellantUsed` the difference from that at `b.start`.
- Burns do not overlap, and none starts before the craft's state.

### R3. Accuracy of a planned burn

In every `Success`, at the end of every burn, `trajectory` is within these limits of the exact intended path, `r` and `v` being the intended state there:

| Quantity | Limit |
| --- | --- |
| Position | `0.1 m + 4e-12 · \|r\|` |
| Velocity | `2e-5 m/s + 4e-12 · \|v\|` |

The limits are the same for every burn of a plan: errors do not add up from burn to burn, because each burn aims at the intended path and not at a change from the craft's actual one. If the planner cannot meet them it returns `NO_BURN_FOUND`, never a `Success` outside them.

The exact motion of the burns is given by CORE-06. An independent integration of them may differ from `trajectory` by CORE-06 R6's allowance in addition.

### R4. When a plan must succeed

`plan` returns a `Success` if all of the following hold for every node with `|Δv| ≥ 0.001 m/s`:

| Condition | Range |
| --- | --- |
| Each coast of the intended path | supported (CORE-14 R3), with a period scale of at least 630 s throughout the burns |
| Speed just before and just after | 0.2 to 2.5 times `√(μ/\|r\|)` |
| `\|Δv\|` | 0.01 m/s to `1.6 v_e` |
| Burn angle | at most 0.5 rad |
| Full-throttle time | at most 5 h |
| Acceleration `maxThrust / mass`, throughout | `1e-3` to 150 m/s² |
| Engine, masses | inside CORE-06 R7's range, with 1 % margin |
| Propellant before the burn | at least 1.1 times what `Δv` needs by the rocket equation |
| Time | the node is at least `T + 1 s` after the craft's state, and at least the sum of both full-throttle times plus 1 s after the previous node |
| Coast since the previous node | at most 40 of its own periods if it is an ellipse, otherwise at most the period scale at the previous node |
| Arrival sensitivity (below) | at most 100 m |

A node's **arrival sensitivity** is measured on the coast that starts from the intended state just after the previous node of at least 0.001 m/s. It is the distance by which that coast's position at the node's time moves if its starting velocity is multiplied by `1 + 2⁻⁵³`, about one step of a `double`, both coasts being exact. The first node of at least 0.001 m/s has none.

Then also:

- **Propellant.** The burn uses no more than the rocket equation gives for `1.03 |Δv| + 1e-4 m/s`.
- **Timing.** The burn contains the node's instant, or ends or starts within 1 ms of it.
- `accuracyGuaranteed` of `trajectory` is true at the end of the burn, unless the intended path up to there goes faster than 99 km/s or farther than 9.9e11 m from the body (CORE-06 R7's limits, with 1 % margin).

Outside these ranges `plan` still returns a `Success` that meets R2 and R3, or a `Failure`.

### R5. Failures of a plan

| Reason | When |
| --- | --- |
| `NO_STATE` | the intended path has no state at the node (CORE-14), or no node axes (`v` or `r × v` is zero) |
| `INSUFFICIENT_PROPELLANT` | the rocket equation needs more propellant for `\|Δv\|` than is left before the burn |
| `NO_TIME` | half the full-throttle time before the node is earlier than the craft's state or the previous burn's end |
| `NO_BURN_FOUND` | no burn meeting R3 was found for any other reason, too long a burn included |

If several of the first three apply to a node, the one listed first is returned. A node that meets none of the first three rows but fails near their limits (within 10 % of the propellant, or within the full-throttle time) may report any of the last three.

### R6. Lambert's problem

`solve(mu, from, to, micros, normal, revolutions)` returns the velocities at both ends of each coast that goes from `from` to `to` in exactly `micros` microseconds, turning anticlockwise about `normal`, with `revolutions` whole turns before the last part.

- With `revolutions = 0` there is exactly one. With `revolutions ≥ 1` there are two, or none if the time is too short. They are in increasing order of departure speed. Within a relative `1e-6` of the shortest possible time there may be none, one or two.
- **Plane.** It contains both positions. If they are within `1e-9` rad of opposite directions, it is the plane through `from` nearest to perpendicular to `normal`.
- **Accuracy.** The exact coast from `from` with `departureVelocity` is, after `micros`, within `0.001 m + 1e-8 · max(|from|, |to|)` of `to`, and its velocity within `1e-8` of `arrivalVelocity`, relative to the larger of the two speeds.
- **Range.** The first and third items hold when: `μ` is in CORE-01's range; the distances differ by a factor of at most 100; the directions are at least 0.01° apart; the plane's normal is at least 1° from perpendicular to `normal`; `micros` is 0.02 to 50 periods of a circular orbit of radius `(|from| + |to|)/2`; and the resulting coast is supported (CORE-14 R3). The number of turns has no limit of its own: the time decides how many are possible. Outside the range, `solve` returns a list of finite velocities, possibly empty.

### R7. Hohmann transfer

`hohmann(craft, departure, radius)` changes to a circular orbit of radius `radius` in the plane of the present orbit. With `r₁` the craft's distance at `departure` and `a = (r₁ + radius)/2`:

- The first node, at `departure`, makes the velocity horizontal, in the direction of motion, with speed `√(μ(2/r₁ − 1/a))`.
- The second node is at `departure + π√(a³/μ)`, to the nearest microsecond. It makes the velocity horizontal with speed `√(μ/radius)`.
- After both nodes, applied at once, the distance is within `0.1 m + 1e-8 · radius` of `radius` and the velocity within `1e-4 m/s` of circular. `totalDeltaV` is the sum of the two magnitudes, within `1e-4 m/s` of the closed form when the craft's orbit is circular.
- `revolutions` is 0. The result is empty if the craft has no state at `departure`, or its position and velocity are parallel.

The transfer is not checked against the body's surface or atmosphere. From an elliptical orbit it is cheapest at an apsis; choosing the instant is the caller's.

### R8. Rendezvous

`rendezvous(craft, target, request)` finds transfers from the craft's coast to a point that keeps still relative to the target.

**The point.** At arrival `t`, let `(r, v)` be the target's state. The craft arrives at `r + offset`, `offset` being in metres in the node axes of `(r, v)`, with velocity `v`. A player's craft should not be met at offset zero: that is a collision.

**Reading the target.** Only through `Trajectory.segment` and `Trajectory.at`. The target may be any kind of trajectory, burning or coasting, and no orbital elements are asked for. An instant at which it has not started, has no state, or is about another body than the craft's is not a possible arrival. A target about another body throughout gives parts without transfers.

**Parts.** `[earliest, latest]` is divided into `parts` equal parts, to the microsecond; `Part.from` of the first is `earliest`, `Part.to` of the last is `latest`, and each other part starts where the one before ends. `cheapest` is the cheapest transfer found that departs in `[from, to]`.

**Every transfer returned:**

1. departs in its part, and arrives after departure by at most `longestFlight`;
2. makes exactly `revolutions` whole turns, in the craft's direction of motion (turning anticlockwise about its `r × v`);
3. stays at least `lowestDistance` from the body's centre between departure and arrival, to a relative `1e-9`;
4. has two nodes, at `departure` and `arrival`, and applying them at once to the craft's coast brings it at `arrival` to within `0.1 m + 1e-8 · |r|` and `1e-4 m/s` of the point;
5. has `totalDeltaV` equal to the sum of the magnitudes of its nodes.

**Turns.** Every number of whole turns that fits in the flight is considered. The caller limits turns by `longestFlight`: going round more often is cheaper and slower.

**Cheapness.** Compare with any transfer that meets items 1 to 4 and whose directions at departure and arrival are not within 2° of the same or opposite directions. (There the plane of flight turns on small details, and isolated cheap transfers may be missed.) In the search range below:

- `cheapest` of each part costs at most 5 % + 1 m/s more than any such transfer departing in that part, and is present if there is one that costs less than twice the craft's speed;
- `best()` costs at most 1 % + 1 m/s more than any such transfer in the whole request.

**Search range.** The craft's and the target's paths over the request are supported coasts of eccentricity at most 0.75, more than `lowestDistance` from the centre; `longestFlight` is at least half the shorter of their periods and at most 34 times it; `latest − earliest` is at most 34 times it; and each part is at least 0.1 times that period. Outside it, items 1 to 5 still hold and the call still ends (R10), but transfers may be dearer or missing.

**Departure windows.** The parts show what leaving costs over time: a window is a run of parts whose `cheapest` is cheap, and its transfer gives the exact instant. `best()` is the cheapest of all parts, the earliest if equal, and empty if there is none.

### R9. From search to arrival

Let a transfer from R7 or R8 be planned with `plan(craft, transfer.nodes())` and succeed. At the end of its last burn the craft is within `0.3 m + 1e-8 · |r|` and `2e-4 m/s` of where R7 or R8 aims:

- for a rendezvous with a target that coasts through arrival, the coast through the point and velocity of R8 at `arrival` (at offset zero, the target itself);
- for a Hohmann transfer, the circular orbit through the arrival point.

### R10. Cost

On the verification machine, with the JVM warm and no other heavy load:

- `plan` takes at most 1 s for each node in R4's range, and at most 30 s for each node whatever the input;
- `rendezvous` takes at most 2 s for each of W1 to W3 and at most 120 s for any request in the search range; any other request ends within 240 s.

These are ceilings against algorithmic mistakes, not performance targets.

### R11. Errors

A null argument or element throws `NullPointerException`. The following throw `IllegalArgumentException`: an unknown body; a non-finite component or number; node times that are not strictly increasing, or are before the craft's state; `departure` or `earliest` before the craft's state; `radius ≤ 0`; `earliest ≥ latest`; `parts` below 1, above 1,000 or above `latest − earliest`; `longestFlight ≤ 0`; `latest + longestFlight` beyond a `long`; `revolutions` below 0; `lowestDistance < 0`; `mu ≤ 0`, `micros ≤ 0`, a zero position or a zero `normal` in `Lambert.solve`. `ManoeuvreNode.between` and `inertial` throw it for a state without node axes. Everything else is a result, never an exception.

### R12. Documentation

`docs/manoeuvre-planning.md` explains nodes, plans, transfers and windows for a reader who will build the map view on them, with an example, and states the limits of R3, R4 and R8. `docs/architecture.md` links to it.

## Where the numbers come from

Measurements are the prototype's; its README gives the ranges sampled.

| Number | Basis |
| --- | --- |
| Burn angle 0.5 rad (R4) | A burn covering the angle `θ` wastes about `θ²/24` of its Δv: 1 % at 0.5 rad. In a low Earth orbit that is 7 minutes. All 15,226 sampled burns up to it were found; from 0.7 rad on some are not. |
| Extra propellant 3 % (R4) | Twice the largest measured in any sweep, 1.5 %. |
| Speeds 0.2 to 2.5, Δv up to `1.6 v_e`, 40 periods (R4) | The ranges sampled. They include escape (1.41) and leave room beyond R8's 34 periods. |
| Arrival sensitivity 100 m (R4) | Measured at implementation, with two-node plans about the Sun and elongated chains of 2 to 8 nodes about the Sun and the Earth; the programs are not committed. No plan failed below 100 m (83,699); from 100 m to 1 km, 10 of 1,220 chains did. Ordinary flights are far inside: one step of a `double` moves the arrival by at most 0.09 m on the way to Neptune or Pluto and 3 m once round an orbit like Halley's comet, but 18 km once round an orbit of 99 years diving to 3.8e8 m from the Sun. |
| Position 0.1 m, velocity 2e-5 m/s (R3) | 16 and 3 times the largest measured at a burn's end, 6 mm and 7e-6 m/s. A burn starts on a whole microsecond, which alone leaves `\|Δv\| × 0.5 µs`. |
| Relative part `4e-12` (R3) | Rounding of a stored velocity to a `double`, carried over 40 orbits: 0.7 m at about 8e11 m measured, five times less than allowed. |
| 34 periods of flight and of departures (R8) | The standard Soyuz flight to the ISS took 34 orbits, two days. In a low Earth orbit it brings the dearest starting position in the same orbit to 74 m/s, a seventh of what the placeholder craft has. A search of 34 by 34 periods took 39 s. |
| Eccentricity 0.75 (R8) | Includes the transfer orbit from 400 km to geostationary height, 0.72. |
| Cheapness 5 % and 1 % (R8) | The largest excess over a grid three times as fine in 5,300 random parts was 1.6 %; the best of a request never measurably exceeded it. The 1 m/s keeps very cheap rendezvous from being judged on centimetres per second. |
| A part at least 0.1 periods (R8), 1,000 parts (R11) | Finer parts show nothing more, since costs vary over about a period. 1,000 is a guard on memory, three times what the range can use. |
| Lambert `1e-8` (R6) | Four times the largest miss measured, 2.3e-9. |
| Smallest node `1e-9 m/s`, second attempt below `0.001 m/s` (R2) | Measured at implementation and planning. Single nodes from 1e-10 to 1e-3 m/s all planned (30,035); from 1e-12 to 1e-10, 590 of 9,965 did not. After other burns, nodes from 1e-9 to 1e-7 m/s often cannot be planned (4,827 of 20,000 chains), hence the second attempt, which leaves out what was always left out. A node under 1e-9 m/s moves the craft by centimetres at most, even over half a year about the Sun. |

## Reference cases

`μ = 3.98600435507e14` (`spacemod:earth`). Values are rounded to the digits shown.

**Lambert.** `normal = (0, 0, 1)` except in L2. L1 is a published example (Vallado, *Fundamentals of Astrodynamics and Applications*, example 7-5), here with this catalog's `μ`. Each passes within `1e-5 m/s`.

| | `from` (m) | `to` (m) | Time (s) | Turns | Departure velocity (m/s) | Arrival velocity (m/s) |
| --- | --- | --- | --- | --- | --- | --- |
| L1 | (15945340, 0, 0) | (12214838.99, 10249467.31, 0) | 4560 | 0 | (2058.913317, 2915.964343, 0) | (−3451.564811, 910.314266, 0) |
| L2, `normal = (0, 0, −1)` | as L1 | as L1 | 4560 | 0 | (−3811.157955, −2003.853998, 0) | (4207.568833, 914.723961, 0) |
| L3 | (7000000, 0, 0) | (−4000000, 6000000, 1000000) | 1500 | 0 | (−2486.536219, 8246.147232, 1374.357872) | (−8177.711477, −2164.190440, −360.698407) |
| L4, first | as L3 | as L3 | 21600 | 2 | (5158.503841, 6260.861504, 1043.476917) | (−2337.312679, −7450.538613, −1241.756436) |
| L4, second | as L3 | as L3 | 21600 | 2 | (−2300.061263, 8190.902903, 1365.150484) | (−8029.621196, −2289.648286, −381.608048) |
| L5, hyperbolic | as L3 | as L3 | 600 | 0 | (−15359.841292, 12812.438876, 2135.406479) | (−19022.709037, 6112.295523, 1018.715920) |
| L6, opposite | (7000000, 0, 0) | (−9000000, 0, 0) | 3600 | 0 | (60.815878, 8003.798116, 0) | (60.815878, −6225.176312, 0) |

**Hohmann,** from a circular orbit of radius 6771000 m:

| | To (m) | First node (m/s) | Second node (m/s) | Time (s) |
| --- | --- | --- | --- | --- |
| H1 | 6791000 | 5.655340 | 5.651171 | 2778.571679 |
| H2 | 42164000 | 2399.467840 | 1457.221004 | 19044.316206 |

**Windows,** circular orbits in one plane, `lowestDistance` 6471008.8 m, offset zero:

- **W1.** Craft at 6771000 m, target at 6791000 m and 10° ahead; departures over 24 h in 8 parts; flights up to 3 h. `best()` costs at most 1 % + 1 m/s more than H1's total, 11.3065 m/s.
- **W2.** Craft at 6771000 m, target at 42164000 m; departures over 24 h in 8 parts; flights up to 12 h. The cheap alignment recurs every 5926.2 s, so every part contains one: every `cheapest` costs at most 5 % + 1 m/s more than H2's total, 3856.6888 m/s, and `best()` at most 1 % + 1 m/s.
- **W3.** Craft and target at 6771000 m, target 5° ahead; departures over 6 h in 4 parts; flights up to 12 h. Waiting never brings them together, and going round several times is cheap: the cheapest known transfer costs 10.17 m/s, so `best()` costs at most 1 % + 1 m/s more than that.

**Engines** for flown cases: small, `Propulsion(1000, 20000, 3000)` with 200 kg (the placeholder craft); large, `Propulsion(5000, 200000, 3400)` with 15,000 kg. W1 and W3 are flown with the small engine, W2 with the large one.

## Acceptance criteria

The level is V1: a passing final report from an independent suite, authored from this contract. The suite covers at least:

1. **Burns.** R2 to R4 on random cases about the Earth, the Moon and the Sun, spread over the whole of R4's range, near its limits included, against an intended path computed independently in high precision. Success is required for every case in range. Changes of velocity in every direction; circular, elliptical and hyperbolic paths.
2. **Several burns.** Plans of up to five nodes, with tiny burns up to 40 orbits after large ones, about the Earth and the Sun, showing that errors do not add up. Chains on very elongated paths with coasts of years are included, with cases near R4's limit on arrival sensitivity. A subset of all burns is also integrated by the suite's own integrator (R3).
3. **Failures.** Each reason of R5, and `NO_BURN_FOUND` or a conforming `Success` for burns far too long (such as case W2 with 5,000 N).
4. **Lambert.** Reference cases, and R6 on random cases over its range by independent propagation: from no turns to as many as fit, transfers near 0°, 180° and 360°, parabolic and hyperbolic. For the number of solutions, an independent shortest time.
5. **Hohmann.** R7, the reference cases, inward and outward, and from elliptical orbits.
6. **Rendezvous.** Items 1 to 5 of R8 on every transfer returned; cheapness against the suite's own Lambert solver and a grid at least three times as fine as 1/24 of the shorter period, on W1 to W3 and at least 200 random requests covering coplanar and inclined orbits, both directions of radius, eccentricities up to 0.75, a slow distant craft meeting a low fast target, flights of up to 34 periods, all three bodies, and offsets; targets that burn, fail, start late or are about another body, and a target written by the suite that offers only `segment` and `at` (`bound` empty).
7. **Search to arrival.** R9 for W1 to W3, for an inclined, an eccentric, a lunar and a heliocentric rendezvous, and for H1 and H2.
8. **Purity, errors, cost.** R1, R10 and each rule of R11.

No case uses the Moon's orbit about the Earth: BODY-03 changes it.

## Out of scope

- More than one central body: transfers to the Moon and back, their departure windows, and the pull of any other body (CORE-05, CORE-15). `BodyTrajectories.of` is a `Trajectory` and is not refused as a target, but such a plan ignores that body's gravity and nothing is promised about it.
- Drag (CORE-09), and warnings about impact on the paths before departure and after arrival: `EventSearch` finds those on `trajectory`.
- Manoeuvres split over several burns, low-thrust spirals, staging, throttle limits, and turning the craft towards the burn direction.
- Transfers with more than two nodes, flybys, interceptions without matching velocity, and transfers against the direction of motion.
- Cheapest use of propellant beyond R8, and corrections while flying. Executing plans is TIME-04's, and showing them UI-03's.

## Change requests

### CR-1: powered flight claims accuracy only within CORE-06's range

- Requirement: R4
- Cause: CORE-06 R7 requires `accuracyGuaranteed` to be false faster than 100 km/s or beyond 1e12 m, and R4's ranges include both.
- Where the cause is: CORE-06 R7 (node `done`), computed by `FlightPath`.
- Fix at the source: widen CORE-06 R7 to 1.2e6 m/s and 1.5e13 m, with its own measurements and verification. Deferred, not rejected: to be done before the solar-system phase. The first release (Earth and Moon) stays inside CORE-06's range.
- Inherited by: any node that plans or shows paths faster than 100 km/s or beyond 1e12 m, from the solar-system phase on.

### CR-3: the smallest node that gets a burn

- Requirement: R2
- Cause: R7 fixes both nodes of a Hohmann transfer, so one can be under 0.001 m/s; leaving it out misses by 7.3 m, against R9's 0.38 m. A lower cut-off alone does not serve: after other burns a tiny burn must also remove an error larger than its own `Δv`, and often none is found.
- Where the cause is: the cut-off chosen in CORE-08's own spec, and the burn fit of CORE-08's implementation, which sizes a burn from its node.
- Fix at the source: a fit that always finds tiny burns after others. Sizing them from the velocity actually owed only halved the failures, so it is not proposed; the second attempt keeps every plan that succeeded before.
- Inherited by: none.

### CR-4: a limit on how sensitive a coast's arrival may be

- Requirement: R4
- Cause: R4 counted a coast in periods, and a period has no bound. The state after a burn is held in `double`, and on a very elongated path one step of it moves the arrival at the next node far. A short burn there cannot move the craft, so the burn before must round to a state that arrives within R3, and which way a burn rounds can only be tried.
- Where the cause is: CORE-06 R4 (node `done`): each coast starts from the `double` state at its boundary (`FlightState`, `FlightPath`). And R4 of this spec, whose sampled ranges did not reach long, very elongated paths.
- Fix at the source: carry more than a `double` from a burn into the coast after it. This changes CORE-06 R4 and R5.3, `FlightState`, the saved form (PERSIST-01) and CORE-14, all `done`, and the burn integration would have to be as fine. Not proposed: it reopens accepted contracts for flights that no roadmap node plans. A harder search only draws more roundings and does not remove the limit.
- Inherited by: any node that plans coasts beyond the limit; no detailed node does. CORE-16 follows up the limit, STAR-01 and API-01 the precision of the stored state.
- Cause review: `docs/decisions/CORE-08-cause-review.md`
- No longer required: the cases of F8 (arrival sensitivity 175 m) and F9 (677 m) in verification report R004 fall outside R4's new range. F7 (at most 37 m) stays inside.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-26 | First version. | Planning. |
| 2026-12-27 | CR-1: R4 no longer promises `accuracyGuaranteed` where the intended path goes faster than 99 km/s or farther than 9.9e11 m from the body. | CORE-06 R7 requires the flag to be false there. |
| 2026-12-27 | CR-3: in R2 nodes from 1e-9 m/s get a burn; if no plan is found that way, those under 0.001 m/s are left out as before. | Leaving out a node under 0.001 m/s can break R9; a lower cut-off alone makes plans fail that succeeded before. |
| 2026-12-29 | CR-4: R4 requires success only where each node's arrival sensitivity is at most 100 m; acceptance item 2 names chains near that limit. | A coast starts from a state held in `double`, which on very elongated paths cannot fix the arrival finely enough. |
