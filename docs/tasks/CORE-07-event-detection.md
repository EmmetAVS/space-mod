# CORE-07: Event detection and the shared event schedule

> **Superseded in part by [BODY-03](BODY-03-orbital-gravity-parameters.md), in force once that node is `done`:** R2, "Segments", the meaning of `mu`, for body trajectories.

> **Superseded in part by [CORE-14](CORE-14-long-duration-coasting.md), in force once that node is `done`:** R3.1 (states, hop limit, segments and bounds of `KeplerCoast`); R7 (apsides for each hop, and at hop boundaries); acceptance criteria, items 3, 6 and 9, where they mention hops or the rule in R3.1.

Roadmap node: **CORE-07** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V1

Requirements in this document are binding. They tighten the roadmap's "Done when" for CORE-07 and do not loosen it, with one exception: "no event is skipped" is not promised for an object from the first instant at which it leaves the smooth range (R3.4): closer to a body's centre than half its radius, or without CORE-01's accuracy guarantee. Where this spec and a contract document differ, this spec governs; the differences from the CORE-04 record are listed under "Differences from the CORE-04 record".

## Contract documents

- `docs/decisions/CORE-04-trajectory-events-prediction.md`: §2 (the trajectory contract), §3 (determinism and record changes), §5 (events and their detection, including "What no event is skipped means"), §6 (predictability and the invariants W1 to W4, invalidation). This spec fixes the Java API that §2 only illustrates. §1, §4, §7 to §11 place no requirement on this node.
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §2 (universe instants), §3 (body-centred frames, conversion through the nearest common ancestor, coasting states and the 30-day anchor grid), §8 (identities).
- `docs/tasks/CORE-03-frames-and-time.md`: R4 (`BodyFrames.convert` and `BodyTree`), which defines how states about different bodies are compared.
- `docs/tasks/CORE-06-initial-powered-flight.md`: R1 to R5 (`FlightPath`, burns as `[start, end)`, `thrusting`, `propellantExhaustedAt`, query history independence).
- `docs/tasks/001-orbital-simulator.md`: "Programming interface" and "Result validity" (`KeplerPropagator`, `accuracyGuaranteed`, failure reasons).
- `docs/tasks/CORE-11-exact-time-propagation.md`: R2 (propagation by whole microseconds), R3 (where computed positions are smooth, and the constant K), R5 (`HopCoast`, `FlightPath`, `BodyCatalog`).

## Objective

Provide, in the headless `core` project, the one mechanism by which navigation, planning, warp, collision detection, rendezvous and region preparation learn when something happens to an object: searches that find events over any interval from a trajectory's state at an instant, and one per-world schedule that holds the predicted events of every object and pair, invalidates them when a record changes, and delivers them in time order without letting the clock pass one. No Minecraft classes, no mod wiring, no gameplay.

## Terms

- **Instant:** universe time in integer microseconds (CORE-02 §2). **Span** `(from, to]`: the integers `t` with `from < t ≤ to`.
- **Trajectory:** an object's motion from its anchor instant on, as in CORE-04 §2. **Segment:** a span of it over which one provider computes states about one central body.
- **Subject:** a trajectory with an identity, or a body's centre.
- **Distance** `d(t)` between two subjects: defined in R4. **Inside** a threshold `D` at `t` means `d(t) ≤ D`; **outside** means `d(t) > D`. A **change of side** at `t` means inside at `t` differs from inside at `t − 1`.
- **Computed value:** what a provider returns, rounding included; never the exact physics.
- **ε:** `2⁻⁵³`. **Shell:** the range `[minDistance, maxDistance]` of a `Bound`.
- **Smooth range:** an instant `t` of a `KeplerCoast`, a `PoweredTrajectory` or a body trajectory is *outside* it when `at(t)` succeeds and either `|p(t)|` is less than half the mean radius `R` of `segment(t).body`, or `accuracyGuaranteed` is false and would be false with `accuracyLost` false too. Every other instant is in it, as is every instant of a `centreOf` trajectory and of a trajectory written by anyone else. An interval or span lies in it when none of its instants is outside.
- **Now:** the schedule's clock reading.

## Public API

Java 21, in `core`, no dependencies beyond the JDK and existing `core` classes. These existing types are used unchanged: `spacemod.orbit.Vector3`, `StateVector`, `KeplerPropagator`, `spacemod.flight.FlightPath`, `FlightState`, `Burn`, `Propulsion`, `spacemod.bodies.BodyCatalog`, `spacemod.frames.AstroState`, `BodyTree`, `BodyFrames`, `spacemod.time.UniverseClock`, `UniverseTime`, `spacemod.motion.HopCoast`.

The signatures below must exist and be public. Additional members and non-public types are the implementer's choice.

```java
package spacemod.trajectory;

public interface Trajectory {
    long start();                                  // first instant at which the trajectory is defined
    Segment segment(long t);                       // t >= start()
    TrajectoryResult at(long t);                   // t >= start()
    Optional<Bound> bound(long from, long to);     // start() <= from <= to <= segment(from).end()
}

public record Segment(long start, long end, String body, double mu, String model,
                      boolean warpEligible, Cause cause) {
    public enum Cause { ANCHOR, REANCHOR, BURN_START, BURN_END, PROPELLANT_EXHAUSTED, MODEL_CHANGE }
}

public record Bound(double minDistance, double maxDistance, double otherAcceleration, double error)

public sealed interface TrajectoryResult {
    record Success(AstroState state, OptionalDouble propellant, boolean accuracyGuaranteed)
            implements TrajectoryResult {}
    record Failure(String reason) implements TrajectoryResult {}
}

public final class KeplerCoast implements Trajectory {
    public static final long HOP_MICROS = 2_592_000_000_000L;       // 30 days
    public static final String MODEL = "spacemod:kepler-coast";
    public KeplerCoast(BodyCatalog catalog, AstroState anchor, boolean accuracyLost);
    public AstroState anchor();
}

public final class PoweredTrajectory implements Trajectory {
    public static final String MODEL = "spacemod:powered-flight";
    public PoweredTrajectory(BodyCatalog catalog, String body, Propulsion propulsion,
                             FlightState anchor, List<Burn> burns, boolean accuracyLost);
}

public final class BodyTrajectories {                                // static methods only
    public static final String RAILS_MODEL = "spacemod:body-rails";
    public static final String CENTRE_MODEL = "spacemod:body-centre";
    public static Trajectory of(BodyCatalog catalog, String body);        // a body's motion about its parent
    public static Trajectory centreOf(BodyCatalog catalog, String body);  // a body's centre, as a subject
}
```

```java
package spacemod.events;

public enum EventKind {          // declaration order is the order of events at one instant
    SEGMENT_CHANGE, BURN_START, BURN_END, PROPELLANT_EXHAUSTED,
    PERIAPSIS, APOAPSIS,
    ATMOSPHERE_ENTRY, ATMOSPHERE_EXIT, SURFACE_CONTACT,
    RANGE_ENTRY, RANGE_EXIT, IMPACT_CANDIDATE,
    NEAREST, FARTHEST, CLOSEST_APPROACH,
    PREDICTION_END, SEARCH_LIMIT
}

public record SubjectState(AstroState state, boolean accuracyGuaranteed, long revision)

public record Event(EventKind kind, long instant, List<String> subjects, double parameter,
                    double value, List<SubjectState> states, boolean initial) {
    public static final Comparator<Event> ORDER;
    public EventId id();
}

public record EventId(EventKind kind, List<String> subjects, double parameter,
                      List<Long> revisions, long instant)

public record Subject(String id, Trajectory trajectory, long revision) {
    public static Subject object(UUID id, Trajectory trajectory);       // id is the lower-case UUID text, revision 0
    public static Subject body(BodyCatalog catalog, String body);       // the body's centre; id is the body's id
}

public final class EventSearch {
    public record Limits(long maxEvaluations) { public static Limits defaults(); }  // 1,000,000; at least 1,000
    public enum End { COMPLETE, FAILURE, WORK_LIMIT }
    public record Crossings(boolean insideAtStart, List<Long> instants, long completeThrough,
                            End end, long evaluations) {}
    public record Extremum(Optional<Event> event, double effectiveTolerance, long completeThrough,
                           End end, long evaluations) {}

    public EventSearch(BodyCatalog catalog);
    public EventSearch(BodyCatalog catalog, Limits limits);
    public Crossings crossings(Subject a, Subject b, double threshold, long from, long to);
    public Extremum extremum(Subject a, Subject b, boolean minimum, long from, long to, double tolerance);
    public List<Event> apsides(Subject object, long from, long to);
}

public final class EventSchedule {
    public record Settings(long horizonMicros, EventSearch.Limits limits) {
        public static Settings defaults();                               // one day; EventSearch.Limits.defaults()
    }
    public record Registration(Trajectory trajectory, double boundingRadius, long committedUntil) {
        public Registration(Trajectory trajectory, double boundingRadius);   // committedUntil = Long.MAX_VALUE
    }
    public record Watch(String body, double distance) {}                 // body == null: every pair of objects
    public record Delivery(long reached, List<Event> events) {}

    public EventSchedule(BodyCatalog catalog, UniverseClock clock, Settings settings);
    public long now();
    public void add(UUID id, Registration registration);
    public void replace(UUID id, Registration registration);
    public void remove(UUID id);
    public void watch(Watch watch);
    public void unwatch(Watch watch);
    public Delivery advance(long target);
    public List<Event> upcoming();
    public long predictedThrough();
    public boolean isCurrent(Event event);
    public Trajectory trajectory(UUID id);
    public long revision(UUID id);
    public long predictableUntil(UUID id);
}
```

## Requirements

### R1. Units, purity and concurrency

Distances, radii and thresholds are in metres, velocities in m/s, accelerations in m/s², instants in microseconds, propellant in kg, as in CORE-02 §1. Records are immutable. `Trajectory` implementations and `EventSearch` are safe to use from several threads; every `Trajectory` operation and every search is a pure function of its arguments and the construction arguments (CORE-04 P1). `EventSchedule` is not thread-safe. `core` still depends on no Minecraft class (`checkCoreBoundary`).

### R2. The trajectory contract

**Segments.** `segment(t)` returns the segment with `start ≤ t < end`. Segments tile `[start(), Long.MAX_VALUE)` with no gap or overlap; the last has `end = Long.MAX_VALUE`; the first has cause `ANCHOR` and no other does. `body` is a `BodyCatalog` id and `mu` the body's gravitational parameter in m³/s² (0 for no gravity). `segment` does not depend on whether `at` fails. `t < start()` throws `IllegalArgumentException`.

**States.** `at(t)` with `t ≥ start()` never throws. On `Success`, `state.body()` equals `segment(t).body()` and `state.t()` equals `t`; `propellant` is present only if the model tracks it; `accuracyGuaranteed` is as in CORE-01 and CORE-06, and also false whenever the record says accuracy was lost. A `Failure` has a non-empty reason. Position and velocity are continuous across every segment boundary.

**Bounds.** `bound(from, to)` with `start() ≤ from ≤ to ≤ segment(from).end()` returns either empty ("no bound") or values `(minDistance, maxDistance, otherAcceleration, error)`, all finite and non-negative with `minDistance ≤ maxDistance`, that hold for every integer `t` in `[from, to]` at which `at(t)` succeeds, with `p(t)`, `v(t)` the success state's position and velocity and `A = otherAcceleration + (mu > 0 ? mu / minDistance² : 0)`:

- **B1.** `minDistance ≤ |p(t)| ≤ maxDistance`.
- **B2.** For every such `s` and `t`: `|p(t) − p(s) − v(s)·(t − s)/10⁶| ≤ A·((t − s)/10⁶)²/2 + error`.
- **B3.** The motion obeys `p̈ = −μ p/|p|³ + a(t)` with `|a(t)| ≤ otherAcceleration`, up to computation error `error` in position. `otherAcceleration` is 0 for a coast.

If `mu > 0` and the provider cannot show `minDistance > 0`, it returns empty. `error` is the amount by which computed positions may depart from a smooth path obeying B2 and B3: rounding and, for a numerical model, step error. A wrong `error` breaks R5. The three shipped providers are held to B2, B3 and this meaning of `error` only on a `bound` interval that lies in the smooth range (R3.4); everything else in this requirement holds for every interval. A trajectory written by anyone else is held to all of it.

**Provider properties** (CORE-04 §3). **P1** `at(t)` depends only on construction arguments and `t`, bit for bit. **P2** an input that takes effect at `T` changes nothing before `T`. **P3** re-anchoring at an instant the provider names as a re-anchoring point gives bit-identical states afterwards. **P4** once `at(t)` fails, or reports `accuracyGuaranteed` false, it does so at every later instant. P4's second half tightens CORE-04 §3, which states only failures.

### R3. The three providers

**R3.1 `KeplerCoast`.** The central body is `anchor.body()`, `mu` its catalog value. `start()` is `anchor.t()`. The state at `t` is that of `HopCoast.stateAt(anchor, mu, t)` (CORE-11 R5.1), bit for bit, which is also what `mod`'s `CoastingOrbit` returns for the same anchor. Its failure is a `Failure` whose reason names the `FailureReason`; `accuracyGuaranteed` is true only if `accuracyLost` is false and `HopCoast.stateAt` reports it. More than 2²⁰ hops from the anchor (about 86,000 years) `at` may return a `Failure` instead. Segments are the hops `[anchor.t + k·HOP_MICROS, anchor.t + (k+1)·HOP_MICROS)`; the first has cause `ANCHOR`, later ones `REANCHOR`; model `MODEL`; warp eligible. `bound` follows CORE-04 §4: `minDistance` from `Diagnostics.minimumDistanceInSpan`, `maxDistance` from the larger end distance or `a(1 + e)` for a closed conic, `otherAcceleration` 0, distances widened by a relative `10⁻⁹`.

**R3.2 `PoweredTrajectory`.** Wraps `FlightPath` about the named body (`mu` from the catalog), so `at(t)` equals `FlightPath.at(t)` with the body added. `thrusting` is as in CORE-06 (a burn covers `t` and propellant remains). Segment boundaries are the anchor and each instant at which `thrusting` becomes true (cause `BURN_START`) or false (cause `BURN_END` if a burn's end stopped it, `PROPELLANT_EXHAUSTED` if the propellant ran out). Model `MODEL`; **not** warp eligible (TIME-04 changes that). `otherAcceleration` over an interval is the largest `throttle × maxThrust / (dryMass + propellant at the interval's end)` of the burns thrusting in it, else 0. Where a state at the interval's midpoint cannot support a distance bound (CORE-04 §4), `bound` returns empty.

**R3.3 `BodyTrajectories`.** `of(catalog, body)` is the body's motion about its parent, from `catalog.state`: one segment from `BodyCatalog.EPOCH_UT` (cause `ANCHOR`), model `RAILS_MODEL`, warp eligible, `accuracyGuaranteed` always true, shells from the fixed conic `[a(1 − e), a(1 + e)]` widened by a relative `10⁻⁹`. It throws `IllegalArgumentException` for the root. `centreOf(catalog, body)` is a trajectory whose state is zero about the body itself at every instant from `EPOCH_UT`, with model `CENTRE_MODEL`, shell `[0, 0]`, `otherAcceleration` 0 and `mu` 0; it is how a body takes part in a search as a subject.

**R3.4 Error values.** For `KeplerCoast`, the body trajectories and `PoweredTrajectory`, `error` is at most `2¹² ε × maxDistance` in every `bound` (the ceiling keeps the margin of R5 small enough to be affordable), and on an interval in the smooth range it is at least the largest second difference `|p(t+1) − 2p(t) + p(t−1)|` that `at` produces on the interval. The second differences on an interval `[from, to]` are those with `t − 1`, `t` and `t + 1` all in it. Within the smooth range there is no exception: the floor, the ceiling, B2 and B3 all hold. CORE-11 R3 makes that possible: there the second difference and the departure that B2 limits are at most K ε × distance, with K = 2048 = 2¹¹, half the ceiling. K comes from samples, not from a proof (CORE-11, "Terms").

**Outside the smooth range** the computed positions may jitter by more than `error` can cover, chiefly deep inside a body. The providers do nothing different there: `at` and `segment` are unchanged, no failure or prediction end is introduced, and `bound` returns values as it does elsewhere (it is not empty merely because the path comes close to the centre). B1, the ceiling and P1 to P4 hold; the floor on `error`, B2 and B3 are not required. What the searches and the schedule then promise is in R5, R6 and R10.10.

### R4. Distance and sides

For subjects `a` and `b` at an instant `t` at which both `at` calls succeed: let `C` be the nearest common ancestor (CORE-02 §3) of `segment(t).body` of each; convert each state to `C` with `BodyFrames.convert(BodyTree.of(catalog), state, C)`; then `d(t) = pa.minus(pb).norm()`, `pa`, `pb` the converted positions, `a` first. When both are about `C` this is the plain difference. A body's centre is the zero state about that body. This arithmetic is the definition: a reference built from the public API reproduces `d(t)` bit for bit.

### R5. Crossings: no event is skipped

`crossings(a, b, threshold, from, to)` with `threshold ≥ 0`, `start ≤ from ≤ to` for both subjects, returns `(insideAtStart, instants, completeThrough = T, end, evaluations)` such that, **when the provider's bounds obey R2**:

1. `insideAtStart` is `d(from) ≤ threshold`. `instants` is, in increasing order, exactly the `t` in `(from, T]` at which the side changes. No change of side is omitted, however long the span, however fast the subjects move, and however the providers' segments fall. Two changes of side within one microsecond count as none; a slow crossing therefore reports every alternation of the computed values.
2. `end = COMPLETE` and `T = to`, unless a subject has no state at some instant (`FAILURE`) or the work limit is reached (`WORK_LIMIT`).
3. `FAILURE`: let `F` be the first instant in `[from, to]` at which a state is missing, found to the microsecond. Then `T = max(from, F − 1)`; the result is exact through `T`.
4. `WORK_LIMIT`: the search made more than `maxEvaluations` calls to `at` and `bound`. Then `T < to`, the result is exact through `T`, and no instant beyond `T` is reported. Searching again from `T` makes progress. Where the subjects' computed distance stays within the margin of `threshold` for so long that the limit is reached, the search says so; it never hangs, never drops an instant silently and never reports a wrong one.
5. **Independence.** For `from ≤ m ≤ to` with both parts `COMPLETE`, the `instants` of `(from, m]` followed by those of `(m, to]` equal those of `(from, to]`. Odd and even widths of the span make no difference.
6. **No sampling.** If the shells of the two subjects over every segment pair stay farther apart than `threshold` plus the margin, the search costs at most 64 evaluations per segment of either subject, whatever the span.
7. **Different bodies.** Subjects about different bodies are compared as R4 defines, with the accelerations of every body between a subject and `C` added to its own. A craft about Earth that passes through the Moon is found.

The margin that makes item 1 true is the search's own. It is at least the sum of the two subjects' `error` over the interval, and at most 16 times that sum plus `2⁻⁴⁰` times the larger of the two subjects' distances from the comparison body `C` over the interval plus 10⁻¹² m (room for the search's own rounding). Its physical meaning: the search reports all changes of side of the computed values; an excursion across the threshold shallower than the providers' own `error` may or may not appear in the computed values at all.

**Outside the smooth range (R3.4).** Let `Z` be the first instant in `[from, to]` at which a subject, or the rails of a body between a subject and `C` (R4), is outside the smooth range. If there is one (in practice, a craft whose predicted path goes on through a body):

- Before `Z` nothing changes: every change of side at a `t` with `from < t < Z` is reported, and items 1 and 5 hold for them.
- From `Z` on, no reported instant is false: `d(t − 1)` and `d(t)` are on different sides of `threshold`. Changes of side may be omitted, so reported changes need not alternate, and two divisions of a span may differ in which are omitted.
- The rest holds as written: the result is deterministic (R1), `insideAtStart` is computed, `completeThrough` is still the instant searched to, and items 2 to 4 (completion, failure, work limit; the search never hangs) and 6 apply, "exact through `T`" being limited by the two bullets above.

A craft that starts above a body's surface crosses its atmosphere top and its surface at least `R` from the centre, so before it can come within `R / 2`: while its accuracy is guaranteed, both crossings are found exactly.

### R6. Closest approach and extrema

`extremum(a, b, minimum, from, to, tolerance)` with `from ≤ to`, `tolerance ≥ 0` finds, over the integers in `[from, to]`, an instant `t*` whose computed distance `d(t*)` is within `effectiveTolerance` of the smallest (or, if `minimum` is false, largest) `d` over all of them. `effectiveTolerance = max(tolerance, the margin of R5)` is returned, so it exceeds `tolerance` only by the margin, whose limits are those of R5. The event's `value` is `d(t*)`, its kind `CLOSEST_APPROACH` if `minimum` and both subjects are objects, `NEAREST` if `minimum` and one is a body's centre (model `CENTRE_MODEL`), `FARTHEST` otherwise; `end` and `completeThrough` are as in R5 (the extremum is then over `[from, completeThrough]`). The result is deterministic. The window ends are candidates. If there is a `Z ≤ completeThrough` (R5), only this is promised about the value: `d(t*)` is within `effectiveTolerance` of, or better than, every `d(t)` with `t` in `[from, Z − 1]`; nothing is claimed against instants from `Z` on.

### R7. Apsides

`apsides(object, from, to)` requires a `KeplerCoast` and returns the `PERIAPSIS` and `APOAPSIS` events in `(from, to]`, for each segment (hop) from the state `(r₀, v₀)` at that segment's start: the conic through it has eccentricity `e`; if `e < 10⁻³` the segment has no apsis events. An ellipse has periapsis at `t_p + kP` and apoapsis at `t_p + (k + ½)P`; a parabola or hyperbola has one periapsis. Each reported instant is an integer within **10 µs** of the exact apsis time of that conic (the doubles of `(r₀, v₀)` taken as exact), and lies in the segment and in the span; `value` is the exact apsis distance, within relative `10⁻⁹`. Subjects are the object and its central body. Apsides are not canonical in the sense of R5 (CORE-04 §5): each hop computes its own conic, so an apsis within a microsecond of a hop boundary may be reported twice or not at all. Elsewhere each is reported exactly once.

### R8. Events

**Kinds.** Subjects are `String` ids (object UUID text, or body id); an object's list entry precedes a body's, and two objects are in id order. `parameter` is the threshold in metres, else 0; `value` is the distance `d` between the subjects at the instant (the distance from the central body at an apsis; 0 for single-subject kinds).

| Kind | Subjects | Definition and instant |
| --- | --- | --- |
| `PERIAPSIS`, `APOAPSIS` | object, central body | R7 |
| `ATMOSPHERE_ENTRY`, `ATMOSPHERE_EXIT` | object, a body with an atmosphere | change of side of `d` against `radius + atmosphereLimit`: to inside, to outside; canonical (R5) |
| `SURFACE_CONTACT` | object, a body | change to inside of `radius + the object's bounding radius`; canonical. Surfaces are spheres of mean radius. |
| `RANGE_ENTRY`, `RANGE_EXIT` | two subjects | change to inside, to outside, of a watch's distance; canonical |
| `IMPACT_CANDIDATE` | two objects | change to inside of the sum of their bounding radii; canonical. Found at any relative speed: the bounding spheres are swept over the whole interval, not sampled. |
| `NEAREST`, `FARTHEST`, `CLOSEST_APPROACH` | two subjects | R6; produced on request, never scheduled |
| `BURN_START`, `BURN_END`, `PROPELLANT_EXHAUSTED`, `SEGMENT_CHANGE` | object | the instant at which a segment with that cause begins (`SEGMENT_CHANGE` for `MODEL_CHANGE`); exact. `REANCHOR` and `ANCHOR` produce no event. |
| `PREDICTION_END` | object | R9 |
| `SEARCH_LIMIT` | the pair | the work limit stopped the search of one threshold (`parameter`); its instant is the last instant through which that search is complete (R10.8) |

"Any body" includes bodies the craft does not orbit (CORE-04 §5, S6).

**Report.** `states` holds one `SubjectState` per subject in subject order: the subject's state at the instant (an object's about its central body; a body's centre in its parent's frame, zero in its own for the root), whether its accuracy is guaranteed (true for bodies), and its record revision (0 for bodies). `initial` is true only for the notices of R10.3.

**Identity and order.** `id()` is `(kind, subjects, parameter, revisions of the subjects, instant)`; two events with equal ids are the same event. `Event.ORDER` sorts by instant, then kind (declaration order), then subjects (lexicographically), then parameter. An event is never delivered twice.

### R9. Predictability

An object's **prediction ends** at `min(F, committedUntil)`, `F` the first instant at which `at` fails, found to the microsecond; if neither exists, never. `PREDICTION_END` is its event. The schedule searches an object's events through that instant and not beyond.

`predictableUntil(id)` returns the least of: `committedUntil`; the first instant at which `at` fails or reports `accuracyGuaranteed` false; the first instant at or after now at which a segment that is not warp eligible is in force (now itself if the current one is not). It looks ahead at most 10¹⁵ µs and returns `Long.MAX_VALUE` if nothing ends it by then. This is CORE-04 §6 conditions 1, 3 and 4; condition 2 (nothing outside `core` moves the object) is expressed by the caller through `committedUntil`. Bodies are always predictable and are not registered.

### R10. The schedule

**R10.1 Objects.** `add(id, registration)` registers an object whose records govern from now on: `registration.trajectory.start() ≤ now`, `boundingRadius ≥ 0` finite, `committedUntil ≥ now`; its revision is 0. `replace` is a record change taking effect at now: the revision increases by 1. `remove` retires the object. A change never takes effect before now, and changes in the past are not possible. `trajectory`, `revision` and `predictableUntil` read the registered record. An id registered twice without `remove`, or an unknown id, is an error (R11).

**R10.2 What is searched.** For every registered object and every catalog body: `ATMOSPHERE_ENTRY`/`EXIT` (where the body has an atmosphere) and `SURFACE_CONTACT`. For every pair of objects: `IMPACT_CANDIDATE`. For every object whose trajectory is a `KeplerCoast`: apsides. For every object: its structural events and `PREDICTION_END`. For each `Watch`, `RANGE_ENTRY`/`EXIT` of every pair of objects (`body == null`) or of every object and that body. `watch` and `unwatch` are idempotent.

**R10.3 Conditions that already hold.** When an object is added, and when a watch is added, each `ATMOSPHERE_ENTRY`, `SURFACE_CONTACT`, `RANGE_ENTRY` or `IMPACT_CANDIDATE` condition that is already inside at now yields one event with `initial = true` at instant now, for the pairs involving the new object (or the watch). A `replace` makes none, since states do not change at the instant of a change.

**R10.4 Horizon.** After every call that changes the schedule, `predictedThrough() ≥ now + horizonMicros` (saturating at `Long.MAX_VALUE`), with every undelivered event through that instant known, except beyond an object's prediction end (R9) and beyond the instant of an undelivered `SEARCH_LIMIT` for a pair (R10.8). The schedule may search further ahead. `upcoming()` returns every known undelivered event, in `Event.ORDER`, including those pending at now.

**R10.5 Delivery and the clock.** `advance(target)` with `target ≥ now`:

1. If events are pending at now (R10.3, R10.7), it delivers them (in order) without moving the clock: `reached = now`.
2. Otherwise it makes sure events are known through `target` (searching beyond the horizon if needed), and lets `E` be the instant of the earliest undelivered event in `(now, target]`. It advances the clock to `E`, or to `target` if there is none, and returns `reached` with the events at exactly `reached`, in order. Each event is delivered once.

The clock is advanced only by `advance`, by exactly `reached − now`, and never past `target` or past an undelivered event (CORE-04 W1). A call that returns `reached = now` delivers at least one event. If the call throws, the clock is unchanged. If the clock was moved by anything else since the last call, every call throws `IllegalStateException` and changes nothing. Delivery is independent of the step pattern: for the same record changes at the same instants, the events delivered between two instants are the same in the same order whether the clock crosses them in one `advance` or many (provided no `SEARCH_LIMIT` is delivered in either run).

**R10.6 Invalidation (CORE-04 W4).** `replace(id, …)` and `remove(id)` discard every undelivered event that involves the object (those of its pairs and bodies included), and nothing else; the new record's events are then found from now on (events at instant now only for segments of the new record that begin at now with a structural cause). Delivered events are never undone or repeated. A record change repeats no search for a pair that does not involve the changed object: after `replace(X)`, the calls made to the trajectories of two other objects Y and Z are those of the pairs (X, Y) and (X, Z), however expensive the pair (Y, Z) was to search. `add` searches only the new object's pairs. A `replace` also discards the object's undelivered initial notices and remakes them from the new record only if they were undelivered.

**R10.7 Same-instant changes.** Changes made while handling a delivery take effect at that delivery's instant, so events they cause at that instant (structural events of the new record) are delivered by the next `advance`, before the clock moves again. `isCurrent(event)` is true while the revisions in the event's `id` are the objects' current revisions and the objects are registered.

**R10.8 Work limit.** Searches made by the schedule use `Settings.limits` per search call. When one stops with `WORK_LIMIT`, the schedule delivers a `SEARCH_LIMIT` event for that pair at the last instant through which its events are known, holds the clock there like any event, and continues that pair's search from there at the next `advance` with a fresh limit. The clock never passes an instant for which the pair's search is incomplete.

**R10.9 Restart.** A schedule built with the clock at the saved value, and the same records registered, predicts the same later events (same kinds, instants and subjects) as one that was never restarted. Revisions start at 0 again.

**R10.10 Outside the smooth range.** The schedule inherits R5. For an object, `Z` is the first instant, from the one at which its current record took effect, at which it is outside the smooth range. Events involving it before `Z` are subject to R10.1 to R10.9 in full. From `Z` on, every delivered crossing event is a true change of side whose kind agrees with the side at its instant (entry inside, exit outside), but changes of side may be omitted: R10.4, the step-pattern independence of R10.5 and R10.9 do not require the same crossing events there, and the clock may pass an omitted change of side. The clock still never passes an event the schedule knows, and no event is delivered twice.

### R11. Errors

A null argument throws `NullPointerException`. A non-finite number, a negative threshold, radius or tolerance, `from > to`, a time before `start()` or before now, an unknown body or object id, a duplicate registration, `horizonMicros ≤ 0`, `maxEvaluations < 1000`, a `bound` call outside the preconditions, `centreOf`/`of` on an unknown body, `BodyTrajectories.of` on the root, and a `Subject` or `apsides` argument that does not fit (a non-`KeplerCoast` trajectory) throws `IllegalArgumentException`. Provider failures are never exceptions: they are `Failure` values, `FAILURE` ends and `PREDICTION_END` events. Messages are not specified.

### R12. Cost reporting

Not acceptance targets, but the candidate's message reports them: evaluations and time for the reference cases of CORE-04's prototype (S1 to S3, S10), and the schedule's cost for 50 craft over a one-day horizon with all pairs watched and its amortised cost per 50 ms tick, on a stated machine. TIME-02 tests hypothesis HB with them.

## Differences from the CORE-04 record

1. `Segment` carries a `cause`, so burn and propellant events are read from segments without a model-specific interface.
2. `Bound` carries `error`, as §8 of the record requires of later providers ("states its error so δ can cover it").
3. P4 covers `accuracyGuaranteed`, so predictability "until the first failure or lost guarantee" is well defined.
4. A record change always takes effect at now, never at a later chosen instant: a plan that starts later is part of the new trajectory. This makes "no earlier than the latest delivered instant" exact.
5. `advance` stops the clock at every event it knows, informational kinds included; which events stop warp is TIME-02's choice, made by looping.
6. New kinds and fields: `SEARCH_LIMIT`, `initial`, `isCurrent`, `predictableUntil`. `NEAREST`, `FARTHEST` and `CLOSEST_APPROACH` are produced on request and never scheduled.
7. CORE-04 §5 requires every change of side of the computed values. Outside the smooth range (R3.4) this spec does not.

## Acceptance criteria

The level is V1: a passing final report from an independent suite written from this spec and its contract documents. The suite must include at least the items below.

**The smooth range in tests.** A test finds it from `at` alone (distance and `accuracyGuaranteed`, on records built with `accuracyLost` false), never from the implementation. Exact lists, extrema and equality between divisions of time are required only for instants before `Z` (R5, R6, R10.10).

1. **Closed-form cases.** Trajectories written by the suite, not by `core`, with exact answers computed independently in arithmetic precise enough to resolve the tolerance: uniform linear motion pairs, uniform circular motion (`mu = 0`, `otherAcceleration = ω²R`), and a harmonic oscillator. Every crossing instant is within 1 µs of the exact one when the relative speed at it is at least 1 m/s; closest approach and extrema are within `effectiveTolerance`. The same cases with `bound` always empty, and with honest but very loose bounds, give identical results.
2. **Independent Kepler references.** For `KeplerCoast`: radius crossings of ellipses and hyperbolas (including CORE-04 S1 to S3: atmosphere top at 100 km for an orbit with 90 km periapsis, 31 events in a day) against exact times from Kepler's equation in high-precision arithmetic, within 2 µs where the radial speed at the crossing is at least 10 m/s; coasts that begin outside CORE-01's range report `accuracyGuaranteed` false.
3. **Apsides.** `e` over `10⁻³`, `0.01`, `0.1`, `0.5` and a hyperbola, with Earth-orbit, lunar-distance and heliocentric states, spans beyond several hops, against exact times in high precision: within 10 µs, each apsis reported once where it is more than 10 µs from a hop boundary; none for `e = 5 × 10⁻⁴` and for a circular orbit.
4. **Powered flight.** Radius crossings during and after a burn, and across exhaustion, against CORE-06's reference cases and an independent integration, within the tolerance CORE-06 states; burn events at their exact instants; open-ended burns.
5. **Every instant.** For each crossing case of items 1, 2, 4 and 6, brute-force evaluation of `d` at every microsecond in windows around each reported instant and at coarse steps elsewhere (chosen so that no crossing can hide between samples) agrees exactly with `instants`. This includes slow crossings: relative speeds between 10⁻⁵ and 10⁻² m/s at distances of 7 × 10⁶ m, 4 × 10⁸ m and 1.5 × 10¹¹ m, where the computed distance changes side many times within a few hundred microseconds (CORE-04 S9).
6. **Splitting and shifting.** The answer is identical for spans split once, into 24 and into 1,000 parts (equal, odd and random widths), for spans of 1 µs, 2 µs and 3 µs, for events exactly on segment boundaries (hop starts, burn starts), and with anchors shifted by 1 and 3 µs, where every crossing at a relative speed of at least 1 m/s moves by exactly the shift.
7. **Different bodies.** An Earth-orbit craft that reaches the Moon's surface; a lunar-orbit craft and an Earth-orbit craft crossing a range; both checked against the definition of R4 built from `BodyFrames`.
8. **Failure and limit.** A trajectory that starts failing at an odd instant `F` gives `FAILURE` with `T = F − 1`; a pair whose distance holds at `threshold` to within rounding for a day gives `WORK_LIMIT` within the limit, with `evaluations` at most `maxEvaluations` plus one node's work and no instant wrongly reported, and a retry from `T` makes progress. A search over 365 days of subjects that never come near each other costs at most 64 evaluations per segment (R5.6).
9. **Provider properties.** P1 to P4, B1, B2 and R3.4 for all three shipped providers (B3 is exercised through items 1 to 7), by dense and random sampling within and across segments, at Earth, lunar and heliocentric distances; B2 and the floor on `error` in the smooth range, including powered intervals that span several burn starts and ends; B1 and the ceiling also outside it; B1 on nearly circular orbits (eccentricity 10⁻⁹ to 10⁻⁶) with the apoapsis inside the interval; `KeplerCoast` agrees bit for bit with the rule in R3.1.
10. **Schedule.** Scenarios with several objects, covering: every kind of R10.2 and the structural kinds, in order and with the tie-break; delivery by one `advance` over a day equal to delivery in 1,000 random steps; the clock never ahead of an undelivered event, with the real `UniverseClock`, including a step of a year; `replace` and `remove` discarding exactly the right events, with counting wrappers showing that an expensive pair (Y, Z) is not searched again when X is replaced; no event delivered twice (identities distinct); `isCurrent`; initial notices; `committedUntil` and failures giving `PREDICTION_END` and `predictableUntil`; `SEARCH_LIMIT` holding the clock; a clock moved behind the schedule's back; restart equivalence; the horizon invariant of R10.4.
11. **Errors.** Each rule of R11.
12. **Contrast.** For each failure mode that CORE-04 §5 and §10 name, the suite contains a case that a naive implementation of that mode written by the suite's author fails and a conforming implementation passes: sampling once a second, exclusion with no margin, a half-width taken as `(b − a)/2` for odd widths, and a clock allowed past the first event of a step.
13. **Paths through a body.** A coast from 200 km above the Earth whose periapsis is inside `R / 2` (for example 4,000 m/s sideways), a near-radial drop, and a powered path of the same kind: atmosphere entry and surface contact agree with brute force; every later reported instant is a true change of side; the first of these three, searched over a day against the Earth, ends `COMPLETE` within the default limits.

Mutation testing of `core` is not required.

## Out of scope

- Any change in `mod`: switching craft from `CoastingOrbit` to `KeplerCoast`, running the schedule from the server tick, debug commands, persistence (PERSIST-01).
- Warp consent, rates and stop policy (TIME-02 to TIME-04); region interaction ranges (REGION-03); impact confirmation and resolution (IMPACT-01); manoeuvre and transfer planning (CORE-08).
- Patched-conic, drag, restricted three-body or other providers (CORE-05, CORE-09, SOL-06); apsides on non-Kepler segments.
- Terrain, non-spherical surfaces, occultation or eclipse events, body-to-body events.
- A spatial index or other pair culling beyond the shell test (hypothesis HB, TIME-02), and performance targets (R12 is a report).
- Deriving bounding radii from geometry (ASSY-02); the schedule takes them as given.
- Smooth positions or exact event lists outside the smooth range (R3.4).

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-21 | First version. | Planning. |
| 2026-12-21 | CR-1. R3.4: the floor on `error` is the second difference or the ceiling `2¹² ε × maxDistance`, whichever is less. Added the ceiling case: B2 and B3 allow `error + J`; a crossing shallower than the jitter may be missed or reported spuriously; extrema allow `W` more. Qualified to match: introduction, R2, R5 (lead, items 1, 4, 5, margin), R6, differences from CORE-04 (item 7), acceptance criteria (ceiling-case rules and items 5 to 10). | The floor and the ceiling could not both hold where the double time argument's jitter exceeds the ceiling (`at` is fixed bit for bit by R3.1). |
| 2026-12-22 | CR-2 rejected, superseded by DR-002 before it was published. No approved revision contains its wording. | CORE-11 removes the cause. |
| 2026-12-22 | CR-3, reversing CR-1. R3.4's floor and ceiling hold again without the ceiling case, and B2 and B3 lose its allowance; the ceiling case, `J`, `W` and every qualification that referred to them are removed. R3.1 is stated in terms of CORE-11's `HopCoast`, and CORE-11 is a contract document. New: the smooth range, what providers, searches and the schedule do outside it (R3.4, R5, R6, R10.10), and the test cases for it and for nearly circular orbits. | CORE-11 fixed the jitter at its source (DR-002); its smoothness claim ends at half a body radius. |

## Change requests

### CR-3: reverse CR-1 now that propagation keeps the microsecond

- Requirement: R3.4, with R2, R3.1, R5, R6, R10 and the acceptance criteria
- Cause: CR-1 let computed positions jitter beyond R3.4's ceiling. The jitter was not in the requirement: the code under this node lost part of the integer microsecond in one double of seconds, and `KeplerPropagator` cancelled away precision on spans ending much closer to the body than they started. CORE-11 removed both. What is left is a limit of the arithmetic: deep inside a body rounding exceeds the ceiling even on circular orbits, and nothing is claimed where CORE-01 does not guarantee accuracy.
- Where the cause is: `KeplerPropagator` (CORE-01), `BodyCatalog` (BODY-01) and `FlightPath` (CORE-06), all `done` and all changed by CORE-11
- Fix at the source: done by CORE-11 wherever a craft or body can physically be. Extending smoothness inside half a radius needs extended precision or another propagation method in `KeplerPropagator`; not proposed, because a craft gets there only after crossing the surface, and that crossing is found first.
- Inherited by: IMPACT-01 (act at surface contact, not on later events of the same path), TIME-02 to TIME-04 and CORE-08 (as consumers of the same events); CORE-05 and CORE-09 must say where their providers are smooth.
- Cause review: docs/decisions/DR-002-exact-time-propagation.md
