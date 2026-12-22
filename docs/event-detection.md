# Event detection and the event schedule (`core`)

Roadmap node: CORE-07 (status in `docs/roadmap.md`). Requirements are in `docs/tasks/CORE-07-event-detection.md`, which is authoritative; this page describes the implementation and how to use it. The design behind it is [CORE-04](decisions/CORE-04-trajectory-events-prediction.md).

## Purpose

`spacemod.events` finds the instants at which something happens to a craft: it reaches an apsis, crosses a distance (the top of an atmosphere, a surface, a watch range, a collision radius), passes another craft, or starts or ends a burn. `EventSearch` answers one question over one span of time. `EventSchedule` keeps the answers for a whole world: every object, every pair, a lookahead horizon, delivered in time order, with the clock moved by the schedule itself so that it cannot pass an event nobody has received.

Everything works on `spacemod.trajectory.Trajectory`: a state at any instant, the segment (model, central body, cause) in force at an instant, and a bound on the distance and acceleration over an interval. Nothing assumes Keplerian elements; apsides alone need a `KeplerCoast`.

## Providers

| Class | Motion | Warp eligible |
| --- | --- | --- |
| `KeplerCoast` | CORE-01 two-body coast in 30-day hops, bit for bit the rule of `mod`'s `CoastingOrbit` | yes |
| `PoweredTrajectory` | CORE-06 `FlightPath` with segments at burn starts, ends and exhaustion | no |
| `BodyTrajectories.of` | a catalog body on its rails; `centreOf` makes a body a subject (its centre) | yes |

## Usage

A search between two subjects, in the frames of CORE-02 (the distance is defined by the arithmetic of `EventSearch`'s R4: both states converted to the nearest common ancestor):

    var catalog = new BodyCatalog();
    var search = new EventSearch(catalog);                       // default limit: 1,000,000 evaluations
    var craft = Subject.object(id, new KeplerCoast(catalog, anchor, false));
    var earth = Subject.body(catalog, BodyCatalog.EARTH);
    double top = catalog.body(BodyCatalog.EARTH).radius() + 100_000;
    EventSearch.Crossings c = search.crossings(craft, earth, top, from, to);
    // c.insideAtStart(), c.instants() (every change of side in (from, to]),
    // c.completeThrough(): exact through here; c.end(): COMPLETE, FAILURE or WORK_LIMIT.
    EventSearch.Extremum near = search.extremum(craft, other, true, from, to, 0.001);
    List<Event> apsides = search.apsides(craft, from, to);

After `WORK_LIMIT` or `FAILURE`, `completeThrough` is the last instant the answer covers; search again from it. A limit never drops or invents an instant, and a retry makes progress.

A schedule, driven by a loop that is the only thing that moves the clock:

    var clock = new UniverseClock();
    var schedule = new EventSchedule(catalog, clock, EventSchedule.Settings.defaults());   // one-day horizon
    schedule.add(id, new EventSchedule.Registration(trajectory, 10.0));                    // bounding radius, m
    schedule.watch(new EventSchedule.Watch(null, 2_000));                                  // any pair within 2 km
    while (clock.micros() < end) {
        EventSchedule.Delivery d = schedule.advance(Math.min(end, clock.micros() + 50_000));
        for (Event e : d.events()) { /* every event at exactly d.reached() */ }
    }

`advance(target)` first delivers events pending at now (initial notices, structural events of a change just made) without moving the clock. Otherwise it moves the clock to the earliest undelivered event in `(now, target]`, or to `target`, and returns the events at that instant. A call may therefore return before `target`; loop. When the flight record of an object changes, call `replace(id, newRegistration)` at the current instant: the object's undelivered events are discarded, the others are untouched, and the new record's events are found from now on. `isCurrent(event)` tells a consumer holding an old event whether it still stands.

`predictableUntil(id)` is CORE-04's predictability rule: the least of the commitment instant, the first failure or lost accuracy guarantee, and the first non-warp-eligible segment at or after now. The caller expresses "nothing outside `core` moves the object" through `committedUntil`.

## How a search is made

For each pair of segments the search asks both providers for a `Bound` over an interval and encloses the distance: the straight line through the state at the interval's integer midpoint, widened by `A h²/2` (`h` the larger half-width, taken from the integer midpoint so that odd widths are covered), plus a margin. The margin is the providers' `error` summed over the interval and the chain of bodies between them and the comparison body, plus `2⁻⁴⁶` of the larger distance from that body and `10⁻¹³ m`. An interval whose enclosure lies wholly on one side of the threshold is skipped; otherwise it is split at its midpoint. Intervals of up to 8 µs are evaluated instant by instant. Two subjects about the same body also use the tidal bound `2μD/ρ³` for their relative acceleration. Because the margin is part of the rule, a computed distance that changes side many times within a few hundred microseconds (CORE-04 S9) is reported in full, and a pair whose shells stay apart costs at most 64 evaluations per segment however long the span.

The work limit is counted in calls to `at` and `bound`, checked once per node. The search runs from left to right, so on reaching the limit the result is exact through the last finished interval. An extremum search works in pieces that double in length (1 s, 1 s, 2 s, 4 s, ...) so that a limit leaves a finished prefix.

Apsides are analytic, for each hop from the state at its start, using 50-digit arithmetic for the conic's anomaly; an orbit with `e < 10⁻³` has none. Each reported instant is rounded to the microsecond.

## The schedule

The schedule holds one feed for each searched quantity: an object's structural events, its apsides, its prediction end, and each (object, body), (object, object) and watch threshold. A feed knows its events through an instant and is extended on demand, in chunks of at least an eighth of the horizon. Changing an object drops the feeds that involve it and none other; this is why replacing X does not search the pair (Y, Z) again. Events are held in one ordered set. A `SEARCH_LIMIT` event blocks only its own feed until delivered, and the clock is held at its instant like any event.

## Adding a provider

Implement `Trajectory`. Obey P1 to P4 (history independence, no effect before a change, bit-identical re-anchoring, permanent failure and lost accuracy), make `segment` tile time with a cause for each boundary, and make `bound` honest: B1, B2 and an `error` of at least the largest second difference of the computed positions on the interval, or `2¹² ε × maxDistance` if that is less, and at most `2¹² ε × maxDistance` (R3.4). A provider whose computed positions jitter by more than that ceiling is in the ceiling case below. Return an empty `Optional` when no bound can be shown; the search then evaluates instant by instant and the work limit stops it. Add the provider to `ProvidersTest`.

## Limitations

- **The ceiling case (R3.4, approved as CR-1).** `at` takes the time since the anchor as a double number of seconds (`UniverseTime.secondsBetween`), so a position computed late in a 30-day hop jitters by about `|v| × ulp(τ)`: 3.6 µm for a low Earth orbit at the end of a hop, about 4,760 `ε r`, more than the ceiling `2¹² ε × maxDistance`. The providers never report more than the ceiling; measured, the largest second difference over `error` is 1.14 for low Earth orbit late in a hop, 1.18 for powered flight and 2.79 for the Moon's rails near the year 100 of the mission. Where the jitter exceeds the ceiling the spec limits the guarantees to these: every excursion across a threshold deeper than `W` (the summed largest second differences of the trajectories in the distance) is found; each reported instant has the threshold between `d(t − 1)` and `d(t)`, widened by `W`; an extremum is within `effectiveTolerance + W`. A crossing shallower than `W` may be missed, or reported where the computed values have none, and then two searches that divide time differently, or a schedule stepped differently, may differ in those changes of side, and the clock may pass an omitted one. The bit-for-bit rule of R3.1 forbids improving `at`. `CeilingCaseTest` checks the statements on a low orbit late in a hop (the radius is flat near apoapsis, so the computed distance alternates many times within the jitter) and checks that the same orbit early in a hop still gives exactly the computed changes of side.
- **Loose `error` for some craft.** Only elliptic coasts of eccentricity up to 0.9 (and the body rails) have an `error` estimated from the orbit: rounding of the time argument, curvature, and 256 ε × distance for the propagation's arithmetic, about 3.7 times the worst measured. Near-parabolic and hyperbolic coasts, and all powered flight, report the ceiling, because no smaller bound is known for them (a far-out hyperbola jitters by about 180 ε × distance, and the integrator has not been measured). The ceiling is up to some 60 times larger, so there a slow crossing costs as many times more evaluations and reaches the work limit sooner, and `effectiveTolerance` of an extremum is as much looser.
- Apsides cap at one million instants per hop (periods below about 2.6 s) and the Kepler coast at about 10⁶ hops (about 86,000 years); beyond either, `at` fails or the extra apsides are not reported.
- An apsis within a microsecond of a hop boundary may be reported twice or not at all (R7); each hop computes its own conic.
- An extremum search that reaches its work limit returns the extremum over a finished prefix, not the full span.
- The schedule delivers `SEARCH_LIMIT` for a pair that sits on its threshold for longer than the limit allows; IMPACT-01 decides what to do with such a pair.
- `EventSchedule` is not thread-safe, and every call throws `IllegalStateException` if anything but `advance` has moved its clock.

## Cost (R12)

Measured by `ScheduleCostTest` (`./gradlew :core:slowTest`), Apple M5 Pro, 15 cores, 24 GB, Java 21, one thread, numbers vary by run:

| Case | Result |
| --- | --- |
| CORE-04 S1, crossing orbits, 2 km over a day | 6 instants, 2,754 evaluations, 16 ms |
| S2, closest approach, 20 s window, tolerance 1 mm | 166 evaluations, 2 ms |
| S3, atmosphere top over a day | 31 instants, 8,356 evaluations, 7 ms |
| S10, 50 craft, 300 to 2,000 km, all pairs watched at 100 km, one-day horizon | initial prediction 97,144 trajectory calls, 0.10 s, 34 events known |
| The same schedule advanced at 50 ms ticks for a day (1,728,000 ticks) | 0.022 ms per tick amortised, worst tick 11.9 ms, 0.1 trajectory calls per tick, 32 events delivered |
