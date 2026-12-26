# Event detection and the event schedule (`core`)

Roadmap node: CORE-07 (status in `docs/roadmap.md`). Requirements are in `docs/tasks/CORE-07-event-detection.md`, which is authoritative; this page describes the implementation and how to use it. The design behind it is [CORE-04](decisions/CORE-04-trajectory-events-prediction.md).

## Purpose

`spacemod.events` finds the instants at which something happens to a craft: it reaches an apsis, crosses a distance (the top of an atmosphere, a surface, a watch range, a collision radius), passes another craft, or starts or ends a burn. `EventSearch` answers one question over one span of time. `EventSchedule` keeps the answers for a whole world: every object, every pair, a lookahead horizon, delivered in time order, with the clock moved by the schedule itself so that it cannot pass an event nobody has received.

Everything works on `spacemod.trajectory.Trajectory`: a state at any instant, the segment (model, central body, cause) in force at an instant, and a bound on the distance and acceleration over an interval. Nothing assumes Keplerian elements; apsides alone need a `KeplerCoast`.

## Providers

| Class | Motion | Warp eligible |
| --- | --- | --- |
| `KeplerCoast` | two-body coast, one endless segment from its anchor, bit for bit `spacemod.motion.Coast` (CORE-14), which `mod`'s `CoastingOrbit` also uses | yes |
| `PoweredTrajectory` | CORE-06 `FlightPath` with segments at burn starts, ends and exhaustion | no |
| `BodyTrajectories.of` | a catalog body on its rails; `centreOf` makes a body a subject (its centre) | yes |

All three report the same `error` in a `Bound`: `2048 ε × maxDistance` (ε = 2⁻⁵³), CORE-11's constant K and half the ceiling R3.4 allows.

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

**The smooth range.** The providers' positions stay within `error` of a smooth path only in the smooth range: at least half the central body's radius from its centre, with the provider's accuracy guarantee (for a `KeplerCoast`, that of its supported coast, which holds for the whole path or not at all). Deep inside a body rounding is larger, so a midpoint there says little about the rest of an interval. The search therefore never rules out, on `B2`, an interval whose start is in the range and which may leave it (its bound comes closer than half a radius, or the guarantee present at its start is gone at its end); it halves it. Intervals run left to right, so every change of side before the first instant outside, `Z`, is found as if nothing lay beyond it. The shell test uses `B1` only, which holds everywhere. This costs about one halving chain (a few tens of nodes) each time a path enters that region. From `Z` on a change of side may be missed, but none is invented: an instant is reported only if the computed sides there and one microsecond before differ, and the schedule reads entry or exit from the computed side at the instant.

Apsides are analytic: a coast has one conic, that of its anchor, and passage `k` is a whole or half number of periods from the first, in double-double arithmetic. Each is therefore reported exactly once, within 10 µs, however far from the anchor; an orbit with `e < 10⁻³` has none. Each reported instant is rounded to the microsecond. None is reported at or after an instant without a state.

## The schedule

The schedule holds one feed for each searched quantity: an object's structural events, its apsides, its prediction end, and each (object, body), (object, object) and watch threshold. A feed knows its events through an instant and is extended on demand, in chunks of at least an eighth of the horizon. Changing an object drops the feeds that involve it and none other; this is why replacing X does not search the pair (Y, Z) again. Events are held in one ordered set. A `SEARCH_LIMIT` event blocks only its own feed until delivered, and the clock is held at its instant like any event.

## Adding a provider

Implement `Trajectory`. Obey P1 to P4 (history independence, no effect before a change, the same bits whenever and however often it is asked, permanent failure and lost accuracy), make `segment` tile time with a cause for each boundary, and make `bound` honest: B1, B2 and B3 on every interval, and an `error` of at least the largest second difference of the computed positions on it (R2). Unlike the three shipped providers, a new one has no smooth range to hide behind. Return an empty `Optional` when no bound can be shown; the search then evaluates instant by instant and the work limit stops it. Add the provider to `ProvidersTest`.

## Limitations

- **Outside the smooth range (R3.4).** A path predicted to go on through a body (every suborbital path, as far as the prediction is concerned) has exact events up to the first instant closer to the centre than half the radius, which is after its atmosphere entry and surface contact. After that, events are true but the list may be incomplete, two divisions of a span may omit different ones, and a schedule's clock may pass an omitted one. IMPACT-01 should act at surface contact and not on later events of the same path. The same holds after an accuracy guarantee is lost. For a record built with `accuracyLost` true every state already reports no guarantee, so the search cannot see a later loss for another reason (a powered path leaving CORE-06's supported range) and halves only on distance there.
- **`error` comes from samples.** K = 2048 is CORE-11's measured bound with headroom, not a proof (CORE-11, "Terms").
- **Slow crossings are dearer.** A search costs evaluations in proportion to the time the computed distance spends within the margin of the threshold, which is at least the sum of the two `error`s. Two craft in 400 km orbits drifting across 2 km at 17 µm/s take about 1.08 million evaluations (0.6 s), just over the default limit: `crossings` ends with `WORK_LIMIT` and resumes, and the schedule delivers one `SEARCH_LIMIT` and continues.
- `apsides` returns every apsis of the span, so its time and memory grow with the span over the period: a path 20 to 60 km from the Earth's centre has about two million in 30 days.
- An extremum search that reaches its work limit returns the extremum over a finished prefix, not the full span.
- The schedule delivers `SEARCH_LIMIT` for a pair that sits on its threshold for longer than the limit allows; IMPACT-01 decides what to do with such a pair.
- `EventSchedule` is not thread-safe, and every call throws `IllegalStateException` if anything but `advance` has moved its clock.

## Cost (R12)

Measured by `ScheduleCostTest` (`./gradlew :core:slowTest`), Apple M5 Pro, 15 cores, 24 GB, Java 21, one thread, numbers vary by run:

| Case | Result |
| --- | --- |
| CORE-04 S1, crossing orbits, 2 km over a day | 6 instants, 2,768 evaluations, 22 ms |
| S1, closest approach, 20 s window, tolerance 1 mm | 300.000 m, 168 evaluations, 3 ms |
| S2, co-orbiting craft, 2 km over a day | 31 instants, 16,656 evaluations, 32 ms |
| S2, closest approach, 6,000 s window, tolerance 1 mm | 990.960 m, 1,192 evaluations, 2 ms |
| S3, atmosphere top over a day | 31 instants, 8,419 evaluations, 3 ms |
| S3, surface (not reached) and apsides, a day | 0 instants, 6 evaluations; 31 apsides, 6 ms |
| S10, 50 craft, 300 to 2,000 km, 1,225 pairs searched at 2 km over a day | 0 instants, 205,794 evaluations, 0.14 s |
| Schedule of 50 craft, 300 to 2,000 km, all pairs watched at 100 km, one-day horizon | initial prediction 97,578 trajectory calls, 0.08 s, 34 events known |
| The same schedule advanced at 50 ms ticks for a day (1,728,000 ticks) | 0.017 ms per tick amortised, worst tick 13.8 ms, 0.1 trajectory calls per tick, 32 events delivered |
