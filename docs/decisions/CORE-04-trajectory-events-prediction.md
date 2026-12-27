# CORE-04: Trajectory prediction and event architecture

> **Superseded in part by [CORE-14](../tasks/CORE-14-long-duration-coasting.md), in force once that node is `done`:** §3 P3, "the Kepler coast names its 30-day hops"; §4, "Kepler coast (CORE-01)".

Roadmap node CORE-04; [the roadmap](../roadmap.md) holds its status. Requirements: [task spec](../tasks/CORE-04-trajectory-events-prediction.md). Evidence: [prototype](../../prototypes/CORE-04/README.md), cited below by case number (S1 to S12).

## 1. Context

Navigation, planning, autopilot, warp, collisions, rendezvous and region preparation must get future positions and events from one predictor that uses the same physics as flight ([DR-001](DR-001-revised-product-direction.md) decision 9, [architecture](../architecture.md) §8). This record fixes what a trajectory supplies, what every physics model must guarantee, how events are found over an interval, and when warp may skip over one. It builds on CORE-01, [CORE-02](CORE-02-coordinate-time-identity.md) and CORE-06 and changes none of their requirements. No product code changes here; CORE-07 builds the first implementation.

**Decision.** A trajectory is *a state at an instant, divided into segments, with conservative bounds over any interval*. Events are found by one search over those three things, never by reading orbital elements and never by sampling.

## 2. The trajectory contract

A **trajectory** is an object's motion as a function of universe time from its record's anchor instant onwards. It is divided into **segments**: spans `[start, end)` over which one provider computes states about one central body. `end` is `Long.MAX_VALUE` while no later change is known. Burn starts and ends, propellant exhaustion, changes of central body or model, and a provider's own re-anchoring instants are segment boundaries. Position and velocity are continuous across every boundary.

A trajectory answers three questions. Times are CORE-02 §2 universe instants (integer µs); states are CORE-02 §3 body-centred states.

- **`at(t)`**, `t ≥ start`: the state, the propellant where the model has it, and whether accuracy is guaranteed; or a failure with a reason. A failure is an answer, not an exception: it ends the prediction there.
- **`segment(t)`**: the segment containing `t`: its `start` and `end`, central body and μ, model name (such as `spacemod:kepler-coast`), and whether the model is warp-eligible.
- **`bound(from, to)`**, a closed interval inside one segment: values true of the provider's own output at every instant in it, namely `minDistance` and `maxDistance` from the central body's centre and `otherAcceleration`, the largest acceleration other than that body's point-mass gravity (0 for a coast). It may answer "no bound", and the search then halves the interval.

Illustrative Java only; CORE-07's task spec fixes the API:

    interface Trajectory {
        long start();
        Segment segment(long t);
        TrajectoryResult at(long t);    // Success(AstroState, propellant?, accuracyGuaranteed) | Failure(reason)
        Optional<Bound> bound(long from, long to);
    }
    record Segment(long start, long end, String body, double mu, String model, boolean warpEligible) {}
    record Bound(double minDistance, double maxDistance, double otherAcceleration) {}

The contract holds no elements, period, apsides or conic type. A provider may use them internally. "True of the provider's own output" means the simulation's states, not physical truth; how accurate those are is each provider's contract (CORE-01, CORE-06).

## 3. Determinism

Every provider must have these properties (CORE-06 R5, generalised):

- **P1, history independence.** `at(t)` depends only on the record and `t`: not on what was asked before, in what order or from which thread. Bit for bit.
- **P2, future independence.** An input that takes effect at `T` changes nothing before `T`.
- **P3, continuation.** Re-anchoring at an instant the provider names as a re-anchoring point gives bit-identical states afterwards. CORE-06 names burn boundaries (not exhaustion); the Kepler coast names its 30-day hops.
- **P4, permanent failure.** Once `at(t)` fails, it fails at every later instant, so "predictable until the first failure" is well defined.

**Why warp equals ticking.** Advancing from `t0` to `t1` in one step evaluates `at(t1)` on the same record as ticking there. By P1 the intermediate queries cannot matter, and by P3 neither can re-anchoring on the way, so the states agree bit for bit. Events agree because what a search reports depends only on the trajectories, not on how the span was divided (§5).

**Record changes.** A *continuation* (P3) keeps the revision and every prediction. Anything else is a *change*: a new burn or plan, a debug placement, a collision outcome, docking. It bumps the object's revision and takes effect at an instant `T`; predictions before `T` stay true.

One thing does not survive continuation by itself: `accuracyGuaranteed`. A `FlightPath` built on a new anchor starts at `true` again (CORE-06 R5.3 allows this). The record must therefore keep "accuracy lost" and apply it to every continuation.

## 4. Current providers

**Kepler coast (CORE-01).** States come from `KeplerPropagator` on the hop grid of the mod's `CoastingOrbit`: the anchor moves only by whole 30-day hops, so predicted and flown bits agree (CORE-02 §3). Hops are re-anchoring points and segment boundaries. `bound` takes `minDistance` from `Diagnostics.minimumDistanceInSpan` of a call spanning the interval, `maxDistance` from the larger end distance, or the apoapsis distance `a(1 + e)` if the conic is closed, and `otherAcceleration` 0, each distance widened by a relative 1e-9. P4 holds for CORE-01's near-radial and radial failures by their definitions; for its solver and numerical failures it is hypothesis HA.
*Gap:* the hop grid lives in `mod`, and `core` has no trajectory type. CORE-07 adds the provider to `core`; the first mod node that consumes events switches craft to it.

**Powered flight (CORE-06).** An adapter over `FlightPath`, which is given μ only, so the adapter names the body. Boundaries are burn starts and ends and `propellantExhaustedAt()`. CORE-06 R5 gives P1 to P3. `otherAcceleration` is `throttle × maxThrust / (dryMass + propellant at the interval's end)` while thrusting, else 0. Distances can be had from the state at the interval's midpoint `m`: with `h` the half-width and `A = μ/(|r(m)|/2)² + otherAcceleration`, the path moves at most `d = |v(m)|h + Ah²/2`, provided `d ≤ |r(m)|/2`; otherwise there is no bound (S5). `BurnIntegrator`'s own extremes are taken at grid points only and are not conservative as they stand.
*Gap:* `FlightPath` has no segment or bound queries. CORE-07 adds the adapter. Powered segments are not warp-eligible until TIME-04; today a craft returns to the Kepler coast after each burn.

**Bodies on rails (BODY-01).** `BodyCatalog.state` is a Kepler coast from a fixed epoch in the parent's frame, one call for any `t`, with no hops. It is deterministic, and its bounds come from the fixed conic. BODY-01 claims no accuracy beyond 30 days from the epoch; see §6 for why that does not stop warp.

## 5. Events and their detection

"Canonical" means found to the microsecond by the search below. Distances are between object and body centres or between object centres.

| Kind | Subjects and condition | Definition; instant |
| --- | --- | --- |
| `PERIAPSIS`, `APOAPSIS` | object, its central body: `r·v` turns − to +, or + to − | conic segments only; analytic, to a stated tolerance |
| `NEAREST`, `FARTHEST` | object, any body: extremum of distance over a consumer's window | general; value to a tolerance |
| `ATMOSPHERE_ENTRY`, `_EXIT` | object, any body with an atmosphere: distance crosses `radius + atmosphereLimit` | general; canonical |
| `SURFACE_CONTACT` | object, any body: distance falls to body radius + object's bounding radius (mean radius; surfaces are not mapped) | general; canonical |
| `RANGE_ENTRY`, `_EXIT` | two subjects: distance crosses a consumer's `D`. Two objects: encounters. Object and body: spheres of influence | general; canonical |
| `CLOSEST_APPROACH` | two objects: minimum distance over a window, reported if at most `D` | general; value to a tolerance |
| `IMPACT_CANDIDATE` | two objects: `RANGE_ENTRY` with `D` = sum of bounding radii | general; canonical |
| `BURN_START`, `BURN_END`, `PROPELLANT_EXHAUSTED`, `SEGMENT_CHANGE` | one object | read from the record; exact |
| `PREDICTION_END` | one object: first failing instant, or the end of committed control (§6) | canonical |

"Any body" matters: before CORE-05 a craft about Earth does not feel the Moon but can still fly through it (S6). `IMPACT_CANDIDATE` and `SURFACE_CONTACT` change records when resolved; `PREDICTION_END` limits warp; the rest, and every extremum, are informational.

Crossings report changes only. A search therefore also says whether each condition **already holds at its start**, and a subscriber is told so: a launch, a load or a debug placement can put a craft inside a range that nothing will ever cross.

**Event report:** kind; instant; subjects (object UUIDs, CORE-02 §8, or body names); direction; parameter (`D` or window); value, for extrema; each subject's `AstroState` at the instant, its accuracy flag and its record revision. Its **identity** is (kind, subjects, parameter, revisions, instant).

### Search

1. Each searched quantity is the distance `|p(t)|` of a relative position (object from body centre, or one object from another) against a threshold. The two sides are "at most the threshold" and "beyond it".
2. The span `(from, to]` is split at every segment boundary of either subject.
3. A sub-interval `[a, b]` is discarded if a test shows no crossing, **with a margin `δ`**:
   - *shell test* (subjects about one body): their `[minDistance, maxDistance]` shells cannot come within `D + δ`, or a shell lies more than `δ` to one side of a body threshold;
   - *enclosure*: with integer midpoint `m`, `h = max(m − a, b − m)` in seconds, `p`, `ṗ` from `at(m)` and `A ≥ |p̈|`, every `p(t)` is within `Ah²/2` of the segment `p + ṗτ`, `|τ| ≤ h`. So the distance lies between that segment's distance from the origin minus `Ah²/2` and its larger end distance plus `Ah²/2`. If that range is more than `δ` to one side, discard.
4. Otherwise halve at `m`. At width 1 µs, a change of side between `a` and `b` is an event at `b`.
5. `A` sums `μ/minDistance² + otherAcceleration` over the subjects. For two about the same body it is the smaller of that and the *tidal bound* `2μ D_max/ρ³ + other₁ + other₂`, where `D_max` is the enclosure's upper distance using the summed `A`, `ρ² = r² − D_max²/4` and `r` the smaller `minDistance` (only when `ρ² > 0`).
6. Extrema use the same enclosure in a branch and bound, discarding sub-intervals that cannot beat the best value by more than the tolerance.
7. Subjects about different bodies are compared in their nearest common ancestor's frame at one instant (CORE-02 §3). Each body in the chain adds its own acceleration bound; the shell and tidal tests are not used.

`h = (b − a)/2` is wrong when `b − a` is odd: it understates one side by half a microsecond, and in planning that dropped a real crossing.

### What "no event is skipped" means

A search over `(from, to]` of any length reports **every integer microsecond at which the provider's computed value is on a different side from the microsecond before**. Consequences:

- The answer is independent of how the span is split, at any warp rate (S7, S8, S9).
- Two changes of side within one microsecond count as none.
- Computed states jitter by rounding. A slow crossing therefore changes sides repeatedly: at 17 µm/s, 63 times in 194 µs (S9). All are reported, alternating, so a consumer tracking "inside or outside" ends correct. A consumer acting once takes the first: resolving it changes the record, which discards the rest.

This holds only if `δ` exceeds everything by which the computed value can differ from a smooth path obeying `A`: rounding jitter and, for a numerical provider, step error. **It is not optional.** With `δ = 0` the S9 crossing is missed entirely, all 63 changes of side. The jitter is 6 nm at 400 km after ten minutes, 19 nm after 30 days and 0.5 µm at lunar distance (S9), so `δ` must grow with distance from the central body. CORE-07 chooses it, and states the physical tolerance that follows: an excursion shallower than the provider's own error may or may not appear in the computed values at all.

### Cost

About 40 evaluations per event (bisection to 1 µs), plus the sub-intervals needed to rule out the rest of the span, which grow with how close the subjects stay to the threshold rather than with the span's length. Near a crossing every microsecond in which the value is within `δ` of the threshold is visited, about `δ/rate`. A subject that stays there (two craft holding exactly `D` apart) would make this unbounded: CORE-07 must cap the work and report failure, never hang or drop silently.

| Case (one day unless stated) | Events | Calls | Sampling comparison |
| --- | --- | --- | --- |
| Crossing low orbits, 2 km (S1) | 6 | 7,058 | every tick agrees; every second finds 2 (S11) |
| Flying together, 2 km, tidal / without (S2) | 31 | 36,414 / 356,114 | agrees |
| Atmosphere top (S3) | 31 | 6,719 | agrees |
| Powered arc, 3,000 s (S5) | 1 each of 3 | 104 to 156 | agrees |
| Across bodies, 10 days (S6) | 2, 2, 4 | 994 to 3,675 | 1 s agrees |
| 50 craft, all pairs, 2 km (S10) | 0 | 490,578 | 0.17 s; 0.32 s without the shell test |

Objects are compared pair by pair and against bodies, so the cost grows with the square of their number. The shell test comes first (for coasts it can rule a pair out for good). A spatial index is added only if measurement shows the need (hypothesis HB).

## 6. Predictability and time warp

An object is **predictable over an interval** when all of these hold:

1. its committed record determines its states there without further input;
2. nothing outside the core (Minecraft movement, contact, attachment) can move it;
3. every segment there is from a warp-eligible model;
4. evaluation succeeds with the accuracy guarantee over the whole interval.

Bodies are exempt from 4: in this simulation a body is by definition where the catalog computes it, and requiring CORE-01's guarantee would end all warp 30 days after the epoch.

| Case | Predictable? |
| --- | --- |
| Coasting, engine not commanded (including a seated pilot with the engine off) | Yes, until the first failure or lost guarantee. An input is a record change. |
| Manual piloting with the engine commanded | No, beyond what is committed. Each committed interval is searched. |
| Executing a committed plan of burns | Determined and searched; warp-eligible only from TIME-04. |
| In contact with, or attached to, another object | No: local rules move it. ORB-03 may define a combined trajectory. |
| Moved by Minecraft (EVA player, dropped item) | Has no trajectory; kept out of warp (DR-001 decision 9). |
| Unloaded | As when loaded: predictability belongs to the record. |
| Deployed station | Yes, as a coast. |
| Celestial body | Always. |
| Destroyed | No trajectory. |

**Accuracy** is required for warp and only reported otherwise, because bounds are trusted only inside a provider's supported range. So coasts that start beyond CORE-01's range (distance over 1.5e13 m, eccentricity over 10) cannot be warped, and TIME-04 must split or exclude burns outside CORE-06 R7's range. **Eligibility** is per model: its node marks it and tests that warp and normal time agree. A new model is never eligible automatically.

**Every advance of the clock, normal or warped,** obeys:

- **W1.** Events in the interval, among predictable subjects, are found before the clock passes them and delivered in time order (same instant: by kind, then subjects). The clock never passes an undelivered event.
- **W2.** An unpredictable object's interval is searched when it is committed, and its events delivered before the clock advances again. Warp requires every object with a trajectory to be predictable over the advance.
- **W3.** States after an advance come from records at the new instant, never from integrating across it.
- **W4.** An event is delivered only once no record change can still take effect before its instant, and a change takes effect no earlier than the latest delivered instant. After a change, only later instants are searched again. So no delivered event is undone or repeated.

W4 is concrete today: the mod commits a tick's burn *after* the clock reaches the end of that tick, so a tick's events are delivered after every craft has ticked.

**Invalidation.** Predictions are derived data: never saved, recomputed from records. A change (§3) discards only the predictions that involve that object; a new object adds only its own pairs, from its creation. Unrelated predictions, and warp, are undisturbed. After a restart, searching resumes after the saved clock value; earlier events' effects are already in the records (PERSIST-01 must save records and clock consistently).

Consent, rates, which events stop warp, how a warp target is chosen and lead times for region preparation belong to TIME-02 to TIME-04.

## 7. Consumers and ownership

- **Navigation.** UI-02's conic readout remains valid on Kepler segments. On others it shows apsis events where they exist, else `NEAREST`/`FARTHEST`. UI-03 draws sampled `at` of committed or planned trajectories.
- **Planning (CORE-08).** Builds *uncommitted* trajectories from the same providers (for example a `FlightPath` with planned burns), reads target states with `at`, and searches plan against target. Uncommitted trajectories never enter the schedule.
- **Autopilot (TIME-04).** Committing a plan makes it the record; executing it is evaluating that trajectory. Any deviation is a record change.
- **Warp (TIME-02, TIME-03).** §6. TIME-03 warps to apsis, `RANGE_ENTRY`, `CLOSEST_APPROACH` or burn events; launches and changes recompute only what they touch.
- **Collisions (IMPACT-01).** Consumes `IMPACT_CANDIDATE` and `SURFACE_CONTACT`, confirms, and resolves once by identity and W4. REGION-03 decides which contacts belong to local rules instead.
- **Rendezvous (ORB-01).** `CLOSEST_APPROACH`, `RANGE` events and relative states.
- **Region preparation (TIME-03, REGION-04).** `RANGE_ENTRY` at REGION-03's range plus a lead. A region origin `O(t)` is itself a trajectory under this contract.

| Part | Built by |
| --- | --- |
| Contract types, the three providers, searches, event reports | CORE-07 |
| Shared per-world schedule: horizon, revisions, ordered delivery, W1 to W4 | CORE-07 (roadmap) |
| Switching craft from `CoastingOrbit` to the core provider | first mod node that consumes events |
| Records hold model, anchor, plan and accuracy state, never predictions | PERSIST-01 |
| Warp eligibility of powered plans | TIME-04 |
| Interaction ranges; impact confirmation | REGION-03; IMPACT-01 |
| Patched-conic, drag and higher-fidelity providers | CORE-05, CORE-09, SOL-06 |

## 8. Later providers

A later model supplies the three queries with P1 to P4, certifies its bounds within its supported range, states its error so `δ` can cover it, reports accuracy, and is saved as model name, parameters and anchor. Its node decides and tests warp eligibility.

**Patched conics (CORE-05).** Each arc is a Kepler segment. The hand-off is the first change of side of `RANGE` against the body's sphere of influence; the new segment is anchored there by the CORE-02 §3 conversion at that one instant, preserving position and velocity. The instant depends only on the earlier segment and the body, so P1 and P2 hold. CORE-05 must use a slightly larger radius to leave than to enter, or rounding jitter will hand a craft back and forth.

**A numerical model** (restricted three-body in SOL-06, or drag in CORE-09). A fixed step grid anchored at the segment start, as CORE-06 does, gives P1. A rotating integration frame is internal; output is in CORE-02 frames. `otherAcceleration` comes from the force model's maximum over the interval: a third body's `μ₃/d₃²` at its nearest, or drag at the densest altitude the distance bound allows. It is not warp-eligible until its node tests it.

Nothing else is built now: no registry, plugin interface or library.

## 9. Hypotheses

| | Claim | Tested by | Refuted by |
| --- | --- | --- | --- |
| HA | Current providers' failures are permanent in time (P4), and the bounds of §4 are conservative for their outputs. | CORE-07 | a failing instant followed by a succeeding one; a state outside its interval's bound beyond the margin |
| HB | Pairwise searches with the shell test are fast enough for a server's craft at TIME-02's warp rates. (S10: 50 craft, about 0.2 s of one core per simulated day; cost grows with the square of the count.) | TIME-02, IMPACT-01 | a measured schedule cost that limits warp below those rates |
| HC | The search, with tidal bound and margin, finds every change of side at a cost independent of span length for well-separated subjects. This is DR-001's interval-detection hypothesis. | CORE-07 | a change of side that evaluating every microsecond finds and the search does not; such growth |
| HD | Region preparation needs only distance thresholds. | REGION-03 | an interaction criterion no event kind can express, which then gets one |

## 10. Rejected alternatives

- **Keplerian elements as the interface:** undefined for powered or numerical paths and replaced at every patched-conic hand-off.
- **Sampling at a fixed or warp-sized step:** misses short passes (S11: 2 of 6 at one second) and costs in proportion to the span.
- **Sign sampling with a maximum check interval,** as orbital libraries do: misses a pair of crossings within one step.
- **A first-order (speed only) bound:** 37 times the calls (S11).
- **Exclusion with no margin:** misses slow crossings (S9). **Subdividing on cells aligned to universe time** instead did not cure it (unverified: tried in an earlier version of the prototype, not kept).
- **Apsides and closest approach as generic roots** of `r·v` and `Δr·Δv`: ill-posed for circular or co-moving paths (S4).
- **Orekit:** a large dependency with its own time scales and frames. **Interval arithmetic or Taylor models:** heavier than needed.
- **A predictor per consumer** (DR-001 decision 9), **saving predictions**, **gating warp on loading**, and **admitting unguaranteed intervals into warp.**

## 11. Consequences and open points

CORE-07 specifies the API, location tolerances, `δ`, the work cap for a subject sitting on a threshold, the eccentricity below which no apsis is reported, and reference cases that include slow crossings and odd microsecond offsets. Until ASSY-02 derives bounding radii from geometry, the placeholder craft's size (VEH-02) is used. Whether atmosphere events stay informational is for CORE-09. DEPLOY-02 keeps its own safe-orbit rule and can watch it with `ATMOSPHERE_ENTRY`, `SURFACE_CONTACT` or `NEAREST`. PERSIST-01 stores the accuracy state of §3. Nodes that depend on CORE-07 (TIME-02 to TIME-04, CORE-08, IMPACT-01, DEPLOY-02, CORE-05) specify against this record through it.
