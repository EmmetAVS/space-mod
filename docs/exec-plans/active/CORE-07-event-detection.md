# CORE-07: Event detection and the shared event schedule (ExecPlan)

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with [PLANS.md](../../../PLANS.md).

Roadmap node: **CORE-07** in [the roadmap](../../roadmap.md), verification level V1. The binding requirements, including the whole public API, every tolerance and all error behaviour, are in [the task spec](../../tasks/CORE-07-event-detection.md). Where this plan and the spec differ, the spec governs. This plan was written before the spec was approved; the implementer records the contract revision with `git log -1 --format=%H main -- docs/tasks/CORE-07-event-detection.md docs/decisions/CORE-04-trajectory-events-prediction.md docs/decisions/CORE-02-coordinate-time-identity.md docs/tasks/CORE-03-frames-and-time.md docs/tasks/CORE-06-initial-powered-flight.md docs/tasks/001-orbital-simulator.md` and names it in each candidate. The implementer never reads or edits acceptance suites and never edits the spec.

## Purpose / Big Picture

A spacecraft simulation must know when things happen to a craft: it reaches the lowest or highest point of its orbit, enters the atmosphere, touches the ground, passes another craft, or hits it. Time warp, collision handling, region preparation and manoeuvre planning all need those instants, and they must get them from one mechanism that cannot miss an event however large the time step is. After this work `core` has that mechanism. There are searches that find, to the microsecond, every instant at which a distance between two things crosses a threshold; a way to find closest approaches and apsides; and a per-world schedule that predicts all of these for every object and pair over a lookahead window, throws away the predictions of an object when its flight record changes, delivers events in time order, and moves the world clock itself so that the clock can never be carried past an event nobody has received.

Nothing changes in the game, because wiring into the mod belongs to later nodes. You see it working by running `./gradlew :core:test` from the repository root: new tests in `spacemod.trajectory` and `spacemod.events` reproduce the CORE-04 prototype's cases (two low orbits that come within 2 km six times in a day; an atmosphere top crossed 31 times in a day; a craft from Earth orbit that strikes the Moon), compare every answer with evaluating each microsecond, and run a small scenario in which a schedule advances a clock over a year in one call and over the same year in a thousand calls, with identical events delivered in identical order.

## Progress

- [x] (2026-12-21) Planning: read the roadmap row, verification policy, CORE-04 decision record and prototype, the `core` sources and the mod's `CoastingOrbit`; re-ran the CORE-04 prototype (output below); drafted the task spec and this plan.
- [ ] Requester approves the spec and plan; record the contract revision here.
- [ ] M1: contract types and the three providers, with tests of P1 to P4, B1 to B3, R3.4 and the hop-grid rule.
- [ ] M2: the crossing search, with brute-force comparison, splitting, shifting, slow-crossing and work-limit tests.
- [ ] M3: extrema, closest approach and apsides, with high-precision references.
- [ ] M4: events: kinds, reports, identity, order, and the per-pair finders (atmosphere, surface, range, impact, structural, prediction end).
- [ ] M5: the schedule: registration, watches, horizon, delivery and clock, invalidation, initial notices, limits, predictability.
- [ ] M6: scenario and property tests, cost report, `docs/event-detection.md`, architecture pointer, full build; submit `CORE-07: candidate C1`.
- [ ] Independent evaluation on `verify/CORE-07` and requester acceptance.

## Surprises & Discoveries

- Observation: the CORE-04 prototype still reproduces exactly at this commit. Evidence, from `javac` of `core` followed by `java prototypes/CORE-04/EventSearchSpike.java` (timings vary, counts do not):

      S1 crossing orbits, 2 km range          6 events     7058 calls  tick sampling 6 agree
      S2 co-orbiting, tidal / no tidal       31 events    36414 / 356114 calls
      S3 atmosphere top (100 km)             31 events     6719 calls
      S6 Earth craft hits the Moon            2 events      994 calls
      S9 slow crossing near 587 s            63 sign changes over 194 us
      S9 search with margin 0.0 m             0 events, NOT the truth
      S9 search with margin 1e-7 m           63 events, = truth, 299334 calls
      S10 50 craft, with shell test          408 of 1225 pairs searched, 490578 calls

- Observation (planning arithmetic, to be confirmed by M2): the cost of a slow crossing is about 25 evaluations per microsecond that the computed distance spends within the margin of the threshold (S9: 299,334 calls for a band of about 11,800 µs). The band lasts `2 × margin / relative speed`. With a margin of `2⁸ ε` times the distance from the central body, a crossing at 1 mm/s costs a few hundred microseconds of band at 400 km, but a crossing at 0.2 m/s or slower at 1 au costs more than the default work limit of 1,000,000 evaluations. Such a search ends in `WORK_LIMIT` and resumes, so the answer is still complete, but arrives as several `SEARCH_LIMIT` events. That is why R3.4 caps `error` at `2¹² ε × maxDistance` and why the limit is part of the contract.

- Observation (planning arithmetic): the time of an apsis computed from a state is ill-conditioned for small eccentricity. The radial-velocity product `r·v` changes at a rate of about `e μ / a` at an apsis, and its rounding error is about `ε |r| |v|`, so the timing error is about `ε |r||v| a / (e μ)`. For a 400 km orbit this is `8.5 × 10⁻¹⁴ / e` seconds, at lunar distance `3.8 × 10⁻¹¹ / e`, and at 1 au `5 × 10⁻¹⁰ / e`. At `e = 10⁻³` the worst is 0.5 µs, inside the 10 µs of R7 with a factor of twenty to spare; at `e = 10⁻⁶` heliocentric apsides would be 500 µs wrong. That is the basis for the eccentricity floor of `10⁻³` and the 10 µs tolerance, and it is why apsides are not found as roots of `r·v` (the prototype's S4 shows that this search also exhausts its budget for near-circular orbits).

- Observation: `mod` has `spacemod.coast.CoastingOrbit`, which holds the hop-grid rule that `KeplerCoast` must reproduce, and `mod/src/test/java/spacemod/coast/CoastingOrbitTest.java` is an ordinary JUnit test. `core` cannot depend on `mod`, so an equality test between the two classes can live only in `mod`'s tests. In the CORE-03 implementer sandbox `./gradlew :mod:test` ran only with a prepared `GRADLE_USER_HOME` (see Concrete Steps); if it cannot run here, the core test of the rule is the evidence and the gap is stated in the candidate.

## Decision Log

- Decision: keep one node, and order the milestones so that M1 to M4 (contract, providers, searches, events) are independently useful and testable before the schedule (M5) is built on them. Rationale: the roadmap makes this one node and gives it V1; splitting it would need a roadmap change that no evidence yet justifies. If M5 and M6 threaten the node, the implementer says so in the candidate message and the requester decides whether the schedule becomes its own node. Date/Author: 2026-12-21, planner.

- Decision: the schedule owns the clock advance. `advance(target)` moves a `UniverseClock` it was constructed with, only as far as the next undelivered event, and refuses to work if the clock was moved by anything else. Rationale: the node's "Done when" says the schedule never lets the clock advance past an undelivered event. A schedule that only returned a limit for the caller to apply could not guarantee that and the property could not be tested without a hostile caller. Rejected: a pure `limit(target)` query. Date/Author: 2026-12-21, planner.

- Decision: a record change takes effect at now, never at a later chosen instant. Rationale: CORE-04 W4 says a change takes effect no earlier than the latest delivered instant. Allowing any later instant `T` creates questions (which predictions in `(now, T)` survive, which side of `T` owns an event at `T`) that no consumer needs, because a plan that starts later is simply part of the new trajectory. With changes at now, "predictions before the change stay true" reduces to "delivered events are never undone". Date/Author: 2026-12-21, planner.

- Decision: providers report `error` in `Bound`, and the search margin is built from it. Rationale: CORE-04 S9 showed that without a margin the search misses slow crossings completely, and the jitter of computed states grows with distance from the central body. Only a provider knows its own error (a numerical model adds step error the search cannot see). The ceiling `2¹² ε × maxDistance` (R3.4) stops a provider from buying safety with a margin so large that searches cost too much. Rejected: a margin the search derives from distance alone, which is wrong for numerical providers. Date/Author: 2026-12-21, planner.

- Decision: `Segment` carries a `cause`; burn and exhaustion events are read from it. Rationale: the schedule must emit `BURN_START`, `BURN_END` and `PROPELLANT_EXHAUSTED` without knowing about `PoweredTrajectory`, so that a later provider supplies them the same way. Rejected: an extra provider-specific interface. Date/Author: 2026-12-21, planner.

- Decision: the distance `d(t)` is defined in the spec by the arithmetic of R4 (convert both states with `BodyFrames.convert`, subtract, `norm`), not as "the true distance". Rationale: R5 promises every change of side of the computed values, which is only testable if a reference can reproduce the computed values bit for bit from the public API. Date/Author: 2026-12-21, planner.

- Decision: apsides are analytic, from each hop's start state; none below eccentricity `10⁻³`; tolerance 10 µs. Rationale: see Surprises. Hop-boundary duplication is possible only for an apsis within a microsecond of a boundary and is documented rather than engineered away. Date/Author: 2026-12-21, planner.

- Decision: the work limit is per search call, default 1,000,000 evaluations (at most about half a second of one core in the prototype's cost model), minimum 1,000 so that every retry makes progress. On reaching it the schedule delivers `SEARCH_LIMIT` and retries from there at the next `advance`. Rationale: CORE-04 requires a cap that reports and never hangs or drops. Resuming rather than abandoning means that a consumer that ignores the event still never has the clock pass an incomplete search. The cost is that a pair that really sits on its threshold (two objects in resting contact registered separately) stalls warp until the consumer merges or removes one; IMPACT-01 owns that rule. Date/Author: 2026-12-21, planner.

- Decision: `advance` stops the clock at every event it knows, informational kinds included. Rationale: it keeps the invariant simple and testable. Which events stop warp, and how a driver loops over stops cheaply, is TIME-02's decision. Date/Author: 2026-12-21, planner.

- Decision: `NEAREST`, `FARTHEST` and `CLOSEST_APPROACH` are produced on request by `EventSearch.extremum` and are not scheduled. Rationale: they need a consumer's window, and the schedule's purpose is the events nobody asks for repeatedly. A consumer takes a trajectory from `EventSchedule.trajectory(id)` and searches. Date/Author: 2026-12-21, planner.

- Decision: `predictableUntil` is in the schedule. Rationale: CORE-04 §6 defines predictability once; TIME-02 and TIME-03 should call that definition and not rewrite it. Date/Author: 2026-12-21, planner.

- Decision: `mod` is not changed. `KeplerCoast` duplicates the hop rule of `CoastingOrbit` until the first node that consumes events switches craft over (CORE-04 §4). Rationale: keeps this node to `core` and keeps the V1 evaluation free of game builds. The duplication is guarded by a core test of the rule and, if the environment allows, a `mod` test of equality. Date/Author: 2026-12-21, planner.

- Decision: the verifier validates its suite with contrast implementations (R12 item of the spec: sampling, no margin, odd-width half, clock allowed past an event) rather than by mutating `core`, because the verifier may not read implementation. Rationale: policy §4 and §5; keeps V1 proportionate. Date/Author: 2026-12-21, planner.

- Decision: tiers stay `advanced / advanced / advanced`. Escalate to `frontier` and record why here if the margin and work-limit design repeatedly fails the brute-force comparison, or two consecutive candidates fail on the same schedule defect. Date/Author: 2026-12-21, planner.

## Outcomes & Retrospective

(To be written at acceptance: what was achieved, tiers used, number of candidates, requester interventions, remaining limitations, and what TIME-02 learns from the cost report.)

## Context and Orientation

The repository is a Minecraft mod with a headless simulation library. `core/` is plain Java 21 with no Minecraft code (a Gradle task, `checkCoreBoundary`, fails the build if any appears) and no dependency except JUnit for tests. `mod/` embeds `core`. This node touches only `core/` and `docs/`. The compiler runs with `-Xlint:all -Werror`, so any warning (unchecked cast, missing `serialVersionUID`, raw type) fails the build.

Time is a signed 64-bit count of microseconds called universe time (`spacemod.time.UniverseTime` converts to and from seconds; `spacemod.time.UniverseClock` is the world's clock, with `micros()` and `advance(stepMicros)`, which accepts only positive steps). Every body and craft has an astronomical state: a position in metres and a velocity in metres per second relative to the centre of a named body, in axes shared by all bodies (`spacemod.frames.AstroState(body, t, state)` holds the body id, the instant and a `spacemod.orbit.StateVector(position, velocity)` of two `Vector3`). The bodies are a tree: the Sun, Earth about the Sun, the Moon about Earth (`spacemod.bodies.BodyCatalog`, with `body(id)` giving radius, `mu` (gravitational parameter in m³/s²) and `atmosphereLimit` (height of the atmosphere top above the radius, or null), and `state(id, t)` giving a body's state about its parent at any instant). Two states about different bodies are compared by converting both into the frame of their nearest common ancestor body; `spacemod.frames.BodyFrames.convert(BodyTree.of(catalog), state, toBody)` does that and is the only conversion to use.

Craft move in two ways. A coasting craft follows a two-body orbit: `spacemod.orbit.KeplerPropagator.propagate(state, mu, seconds)` returns a `PropagationResult.Success` (with a state and `Diagnostics`, including `minimumDistanceInSpan` and `accuracyGuaranteed`) or a `Failure` with a `FailureReason`. A craft under power follows `spacemod.flight.FlightPath(mu, propulsion, anchor, burns)`, whose `at(t)` returns a `FlightResult.Success` (a `FlightState` of time, state and propellant, plus `thrusting` and `accuracyGuaranteed`) or a `Failure`; a burn covers `[start, end)`; `propellantExhaustedAt()` gives the instant the propellant reaches zero. Both are deterministic: asking for the state at `t` gives the same bits whatever was asked before. The mod holds a coasting craft as `spacemod.coast.CoastingOrbit`: an anchor state that only ever moves by whole 30-day hops, with the state at `t` computed from the anchor by repeated hops and one final propagation. That exact rule (the spec's R3.1) is what `KeplerCoast` must reproduce in `core`.

The design rests on the CORE-04 decision record, restated here so that you need not read it. A **trajectory** is an object's motion as a function of time, divided into **segments** over which one model computes states about one central body. A trajectory answers three questions: its state at an instant (`at`), which segment an instant falls in (`segment`), and, for a closed interval inside one segment, three conservative numbers (`bound`): the nearest and farthest the object can be from the central body's centre, and the largest acceleration it can have apart from that body's point-mass gravity. The spec adds a fourth number, `error`, the most by which the computed positions can depart from a smooth path that obeys those numbers (rounding, and step error in a numerical model). From a state at an interval's midpoint and these numbers an interval can often be shown to contain no crossing of a threshold without sampling it, which is the heart of the search.

The search method, in the form to implement. Let `p(t)` be the relative position of two subjects in their common frame. For an interval `[a, b]` take the integer midpoint `m = a + (b − a)/2` (rounded down), and `h = max(m − a, b − m)` expressed in seconds. Taking the larger of the two sides matters: using `(b − a)/2` is wrong when `b − a` is odd, understates one side by half a microsecond, and in the prototype dropped a real crossing. For every `t` in `[a, b]` with `τ = (t − m)` in seconds, the contract property B2 says `p(t)` lies within `A h²/2 + error` of the straight line `p(m) + ṗ(m) τ` (with `ṗ` the relative velocity), where `A` bounds the relative acceleration. So the distance `|p(t)|` lies between the distance from the origin to that line segment (for `|τ| ≤ h`) minus `w`, and the larger of its two end distances plus `w`, where `w = A h²/2 + error_a + error_b` plus an allowance for the search's own rounding. If that whole range lies above the threshold, or below it, the interval cannot contain a change of side and is discarded. Otherwise it is halved at `m`. An interval of width 1 µs is a leaf: compare the side at `a` with the side at `b`, and a difference is an event at `b`. Intervals are visited left to right, so that when the work limit stops the search everything to the left is complete. `A` is the sum of the two subjects' own bounds (`otherAcceleration` plus `mu / minDistance²`, and for a subject about a body that itself moves, the same for that body's motion about its parent, added). When two subjects are about the same body there is a tighter bound on their *relative* acceleration, the tidal bound: gravity's gradient has size at most `2 μ / ρ³`, so two craft a distance `D` apart whose distances from the centre are at least `r` feel a relative gravitational acceleration of at most `2 μ D / ρ³` with `ρ² = r² − D²/4` (valid only when that is positive), to which their two `otherAcceleration` values are added. Use whichever bound is smaller. In the prototype it cut the work for two craft flying together by a factor of ten (S2). Before any of this, a cheap **shell test** discards a whole segment pair when the two subjects' `[minDistance, maxDistance]` ranges about the same body are farther apart than the threshold plus the margin; it also discards an object against a body's centre when the object's shell lies wholly on one side of the threshold. Subjects about different bodies skip the shell and tidal tests and add the chain bodies' accelerations. The search splits `(from, to]` at every segment boundary of either subject first.

Failure and limits. A provider can fail to give a state; it then fails at every later instant (property P4), so the first failing instant can be found by halving, and the crossings before it are still reported. The search counts calls to `at` and `bound`; past `maxEvaluations` it stops and reports how far it got.

The per-world schedule is new. It holds, for each registered object, a trajectory, a revision number, a bounding radius and the instant to which its future is committed. For each registered object, each catalog body, each pair of objects, each consumer watch and each Kepler coast it keeps events found by the searches, sorted by `Event.ORDER`, through a lookahead window of `horizonMicros` beyond now. `advance(target)` stops the clock at the earliest undelivered event or at `target`, whichever is first, and hands out the events at that instant. A change to a record discards that object's undelivered events and recomputes them; nothing else is recomputed.

Related documents to read: [the task spec](../../tasks/CORE-07-event-detection.md) (binding), [the CORE-04 decision record](../../decisions/CORE-04-trajectory-events-prediction.md) (rationale and rejected alternatives), [the CORE-04 prototype](../../../prototypes/CORE-04/README.md) and its source `prototypes/CORE-04/EventSearchSpike.java` (evidence; not product code, do not copy it), [docs/orbit-engine.md](../../orbit-engine.md) and [docs/powered-flight.md](../../powered-flight.md) (the two providers' own documentation, as a model for the document this node writes). The CORE-03 test helper `core/src/test/java/spacemod/frames/Exact.java` shows how this repository compares against high-precision `BigDecimal` references.

## Plan of Work

Work in the node's worktree on its branch. Commit at the end of each milestone with a message that starts with the node ID. Each milestone ends with `./gradlew :core:test` passing.

### M1. The trajectory contract and the three providers

Create package `spacemod.trajectory` with the interface and records of the spec's Public API: `Trajectory`, `Segment` (with nested `Cause`), `Bound`, `TrajectoryResult` (sealed, `Success` and `Failure`). Validate record arguments in compact constructors as `AstroState` does. Then write the providers.

`KeplerCoast`: implement the rule of R3.1 literally, with one `KeplerPropagator` instance (it is thread-safe, as `CoastingOrbit` uses a shared static one). Make `at(t)` cost proportional to the number of hops by caching the hop states in a growing, thread-safe array so that a query a year ahead does not redo twelve propagations each time; property P1 requires that the cache change nothing observable. Segments are the hops; guard the end instant against `long` overflow. `bound(from, to)` calls `propagate(at(from).state, mu, seconds(from, to))` to read `minimumDistanceInSpan`, takes `maxDistance` as the larger end distance or `a(1 + e)` for an ellipse, widens each distance by a relative `10⁻⁹`, and sets `error` from a measured constant (below). If the span's propagation fails, or `at(from)` fails, return empty.

Choosing `error`: R3.4 wants at least the largest second difference of `|p|` that `at` produces, and at most `2¹² ε × maxDistance`. The prototype measured second differences of 5.6e-9 m at 400 km after 10 minutes, 1.9e-8 m after 30 days and 5.4e-7 m at lunar distance, which is 7 to 25 times `ε × distance`. Write a test that measures the largest second difference over many random orbits and distances (a few hundred thousand consecutive microseconds each) and choose a constant such as `2⁸ ε × maxDistance` that exceeds the worst measured value by a factor of at least four; record the measurements in Surprises & Discoveries.

`BodyTrajectories`: `of` wraps `BodyCatalog.state(body, t)` (which can throw `IllegalStateException` on a propagation failure; turn that into `Failure`), `centreOf` returns the zero state; the shells come from the catalog's orbital elements. `PoweredTrajectory`: build a `FlightPath` inside; compute segment boundaries from the burns and `propellantExhaustedAt()` as the spec's R3.2 describes (instants at which `thrusting` changes); answer `bound` using the midpoint method of CORE-04 §4: with `m` the interval's midpoint, `h` its half-width in seconds, `r = |p(m)|`, and `A = μ/(r/2)² + otherAcceleration`, the path moves at most `d = |v(m)| h + A h²/2` from `p(m)` provided `d ≤ r/2`, so its distance lies in `[r − d, r + d]`; otherwise return empty and let the search halve. A burn's thrust bound is `throttle × maxThrust / (dryMass + propellant at the interval's end)`. The adapter must work for open-ended burns (`end = Long.MAX_VALUE`).

Tests (in `core/src/test/java/spacemod/trajectory/`): P1 (same bits however queried, including from several threads), P4 (failure and lost accuracy are permanent, for a radial coast and an out-of-range one), segment tiling and causes, `bound` validity by dense and random sampling at Earth, lunar and heliocentric distances (B1, B2 checked for random pairs `s`, `t` in the interval, across segment ends too), R3.4, the hop-grid rule against an independent in-test implementation of R3.1 written directly on `KeplerPropagator`, `PoweredTrajectory` against `FlightPath` at many instants, and body trajectories against `BodyCatalog`. Add, if the environment allows, `mod/src/test/java/spacemod/coast/KeplerCoastEquivalenceTest.java` comparing `CoastingOrbit.stateAt` with `KeplerCoast` over random anchors and instants, including failing ones.

### M2. The crossing search

Create `spacemod.events` with `Subject`, `EventSearch`, `EventSearch.Limits`, `Crossings` and `End`. Implement `crossings` as in Context and Orientation. Structure it as small pieces you can test alone: the distance function of R4 (build it first and test it against a reference written straight from the spec), an interval enclosure computation (a pure function of `p(m)`, `ṗ(m)`, `h`, `A`, `w` returning a distance range), the shell test, the tidal bound, the left-to-right halving loop with an evaluation counter, and the failure handler (when `at` fails at an instant, the interval cannot be excluded; at a leaf the failing instant is the first failure; stop with `FAILURE`). Evaluate states once per instant and pass them down the recursion rather than calling `at` again at shared endpoints, and use an explicit stack if recursion depth could exceed a few hundred (the span of 2⁶³ µs has depth 63, so recursion is fine).

Begin with objects about the same body, then add the common-ancestor conversion and chain accelerations for different bodies (CORE-04 S6: an Earth-orbit craft aimed at the Moon). To find the chain bodies' acceleration use `BodyTrajectories.of(catalog, id).bound(from, to)` for each body between a subject and the comparison body, adding `mu / minDistance²` for each.

Tests (in `core/src/test/java/spacemod/events/`): build the test infrastructure first. A package-private test helper provides synthetic trajectories (uniform linear motion, uniform circular motion and a harmonic oscillator, all with `mu = 0`; a wrapper that counts calls; a wrapper that returns empty bounds; one that returns very loose but honest bounds; one that fails from an instant `F`), a brute-force reference that evaluates R4's `d` at every microsecond in a window, and a high-precision Kepler reference (see `Exact.java` for the style). Then reproduce the prototype's cases S1, S2, S3, S6 against brute force, the splitting and shifting cases S7 and S8, the slow crossing S9 across the three distances of the spec's acceptance item 5, odd microsecond offsets and spans of 1, 2 and 3 µs, events exactly on hop boundaries and burn starts, `FAILURE` at an odd `F`, and `WORK_LIMIT` with two stationary points exactly `threshold` apart (the computed distance equals the threshold, so no interval can ever be excluded: the search must stop at the limit, report `insideAtStart` true and no instants, and a retry from `completeThrough` must advance). Also test the 365-day non-meeting case of R5.6 for its call count.

### M3. Extrema and apsides

`extremum`: a branch and bound over `[from, to]` using the same enclosure: evaluate the midpoint, keep the best value, discard an interval whose enclosure's lower end is not below the best value minus the effective tolerance, and otherwise halve; the effective tolerance is the larger of the request and the search's margin. Choose the event kind from the subjects (a subject whose segment model is `BodyTrajectories.CENTRE_MODEL` is a body). `apsides`: for each hop segment overlapping `(from, to]` take the start state, compute the specific orbital energy, the eccentricity vector's magnitude, and if `e ≥ 10⁻³`, the time of the next periapsis from the state and the period of an ellipse (hyperbola and parabola: the single periapsis, in the past or future of the segment start, kept only if it falls inside the segment); take care of the `e` near 1 and the near-parabolic cases using universal-variable or hyperbolic anomaly forms so that the formulas do not lose accuracy; round to the nearest microsecond and keep the instants that fall in the segment and the span. Report the exact apsis distance `a(1 ∓ e)` as `value`.

Tests: the closest approach of two lines and of the prototype's S1 (30,000 s, 300 m) and S2 (about 2,773 s, 991 m) cases; extrema against a brute-force scan; apsides for the grid of cases in the spec's acceptance item 3 against a high-precision `BigDecimal` or exact-arithmetic reference computed from the same start state; the 100-day, hop-crossing span; absence below `e = 10⁻³`.

### M4. Events

Add `EventKind`, `SubjectState`, `Event`, `EventId` and `Event.ORDER`, and the finders that turn crossings into events: for a pair (or an object and a body) and a threshold, call `crossings`, track the side, and emit the entry or exit kind (`ATMOSPHERE_ENTRY` and `_EXIT`, `RANGE_ENTRY` and `_EXIT`, only the entry for `SURFACE_CONTACT` and `IMPACT_CANDIDATE`) with `parameter` the threshold, `value` the distance at the instant, and the two subjects' states, accuracy flags and revisions. For structural kinds, walk a trajectory's segments from `segment(t)` and emit by cause. For `PREDICTION_END`, find the first failure by halving, using P4, and compare with the committed instant. Test the tie-break order, identity equality, and that each kind is produced from synthetic and real trajectories with the right parameter and states.

### M5. The schedule

Implement `EventSchedule`. Suggested structure (internal, not binding): an `ObjectRecord` per object (trajectory, revision, bounding radius, committed instant, whether initial notices are still pending); a map from search key (subject pair or object-and-body, kind group, threshold) to the instant through which it is complete and the current side; a sorted set of undelivered events with an index from subject id to its events, so that `replace` and `remove` can discard in proportion to what they touch; the list of watches. Provide one internal method `extendTo(T)` that, for each key that is not complete through `T`, runs the search over `(completeThrough, T]` and appends the events. Extend in chunks of at least `horizon / 8` beyond what is needed, so that a 50 ms tick costs a little, not a search per pair per tick; the invariant of R10.4 is about what is known, not about when it was computed.

Then, in this order, implement and test: `add` with initial notices (R10.3), the horizon invariant, `upcoming`, `advance` for the three outcomes (pending events at now, an event inside the step, no event), the clock handling (`IllegalStateException` for a clock moved elsewhere, no change on exception), `replace` and `remove` with invalidation (R10.6) and the same-instant behaviour (R10.7) including `isCurrent`, watches, `committedUntil` with `PREDICTION_END`, `predictableUntil`, and the work-limit handling of R10.8 (a `SEARCH_LIMIT` event whose parameter is the stuck threshold; the retry at the next `advance`).

Take care over three subtleties. First, `advance` with `target == now` is legal and delivers only pending events. Second, events at the same instant created by a change made while handling a delivery must be delivered by the next `advance` without moving the clock, never lost and never delivered before the clock is at that instant. Third, an event's identity contains the subjects' revisions at the time it was found, so a `replace` must not change the identity of events that stay (it discards all of that object's undelivered events, so none stays) and a restart (a new schedule) starts revisions at zero.

### M6. Scenarios, cost, documentation, candidate

Write scenario tests for the schedule that mirror the spec's acceptance item 10: several objects in a day; one `advance` of a day against 1,000 random steps; a step of a year with real `UniverseClock` and a check after each call that the clock is not ahead of any event still in `upcoming()`; a restart built from the same records; counting wrappers around unrelated objects showing zero calls after another object's `replace`. Add the demonstration of the Purpose section as a test, `ScheduleDemoTest`, which builds the prototype's S1 pair, watches 2 km, advances over a day, prints the timeline and asserts 6 range events and, by `EventSearch.extremum` over `[29_990 s, 30_010 s]`, a closest approach near `t = 30,000 s` and `d = 300 m`.

Measure the cost for the spec's R12 with a test tagged `slow` (the existing `slowTest` task runs those): the prototype's S10 setup, 50 craft in orbits between 300 and 2,000 km with all pairs watched at 2 km over a one-day horizon, reporting evaluations and wall time for the initial prediction and the amortised cost of one 50 ms tick, on a stated machine. Put the numbers in the candidate message and in `docs/event-detection.md`.

Write `docs/event-detection.md` in the style of `docs/powered-flight.md`: purpose, usage with a short code example for a search and for a schedule loop, the margin and limit rules, how to add a provider, and the limitations. Add one line to `docs/architecture.md` §8 pointing at it. Do not edit the spec, the CORE-04 record or the roadmap. Run the whole build, then commit `CORE-07: candidate C1` (an empty commit is fine) whose message states the contract revision, the commands below with their results, the cost report, significant decisions and limitations.

## Concrete Steps

Run all commands from the repository root, which is the node's worktree (`/Users/aarush/dev/space-mod/.claude/worktrees/CORE-07-event-detection`).

To re-run the planning evidence (under a minute):

    javac -d "$TMPDIR/core04/classes" $(find core/src/main/java -name '*.java')
    java -cp "$TMPDIR/core04/classes" prototypes/CORE-04/EventSearchSpike.java

To test while developing:

    ./gradlew :core:test --tests 'spacemod.trajectory.*'
    ./gradlew :core:test --tests 'spacemod.events.*'
    ./gradlew :core:check          # fast core tests and the game-code boundary check
    ./gradlew :core:slowTest       # tagged slow tests, including the cost report
    ./gradlew build                # also compiles and tests the mod, which must be unaffected

Expect `BUILD SUCCESSFUL`. A test run prints one line per failing test; none must fail. If Gradle cannot write to `~/.gradle` or the default temporary directory in your sandbox, the CORE-03 implementer worked around it by setting `GRADLE_USER_HOME` to a directory under `$TMPDIR` containing copies of `~/.gradle/wrapper/dists` and `~/.gradle/caches/neoformruntime`, `GRADLE_RO_DEP_CACHE=$HOME/.gradle/caches`, adding `-Djava.io.tmpdir=$TMPDIR` to `JAVA_TOOL_OPTIONS`, and passing `--no-daemon --offline`. If `:mod:test` still cannot run, say so in the candidate and rely on the core test of the hop rule.

To see the demonstration:

    ./gradlew :core:test --tests 'spacemod.events.ScheduleDemoTest' -i

Expected shape of the output (instants are reproducible; the six RANGE lines alternate entry and exit):

    t=...  RANGE_ENTRY  [uuid-1, uuid-2]  parameter=2000.0
    t=...  RANGE_EXIT   [uuid-1, uuid-2]  parameter=2000.0
    (six RANGE events in the first day)
    closest approach: t=30000.000 s, d=300.0 m

## Validation and Acceptance

Acceptance is the spec's acceptance criteria, evaluated by an independent suite. Your development evidence is these behaviours, each of which a test must show and which must fail without the corresponding code:

A search over the prototype's S1 day returns exactly the six change-of-side instants that evaluating every 50 ms tick finds, and the instants found by one span, by 24 spans and by 1,000 spans (equal, odd and random widths) are identical. The slow crossing of S9 returns all 63 changes of side that evaluating every microsecond returns, for every split of the span; with the margin removed (a deliberately broken local copy, not committed) the same test fails, which proves the test can see the defect. A pair of stationary points exactly `threshold` apart ends in `WORK_LIMIT` within the limit and neither hangs nor invents an instant. An Earth-orbit craft aimed at the Moon yields the surface-contact instant that evaluating every second finds. Apsides of an orbit of eccentricity 0.5 are within 10 µs of a high-precision reference; a circular orbit and an `e = 5 × 10⁻⁴` orbit yield none. A schedule with two craft in the S1 orbits, a 2 km watch and a clock advanced a day in one call delivers, in order, the same events as the same schedule advanced 1,000 times, and in neither case does the clock ever stand ahead of an event that `upcoming()` still lists. After `replace` of one craft, the other craft's trajectory is not called again except as part of the changed craft's own pairs. A step of a year with a deliberately tiny work limit delivers `SEARCH_LIMIT` events and still never moves the clock past an incomplete search.

## Idempotence and Recovery

All steps are additive and can be repeated. The tests create no files outside `build/` and `$TMPDIR`. The slow cost test is tagged and excluded from `:core:test`. If a milestone's tests fail late, revert to the previous milestone's commit (`git log --oneline` shows them) rather than editing history; the launcher forbids rewriting commits already merged. If the schedule milestone proves too large, commit what works with the `Progress` list updated honestly (done and remaining), and say so in the candidate message instead of weakening a requirement.

## Artifacts and Notes

The planning-time output of the CORE-04 prototype is in Surprises & Discoveries above. The slow-crossing numbers in S9 are the key evidence for the margin: the same crossing with margin 0 returned no event and with margin 1e-7 m returned all 63. Keep the measured second differences of M1 and the cost report of M6 in this section, with the machine used.

## Interfaces and Dependencies

No new library. Production code in `core/src/main/java/spacemod/trajectory/` (`Trajectory`, `Segment`, `Bound`, `TrajectoryResult`, `KeplerCoast`, `PoweredTrajectory`, `BodyTrajectories`) and `core/src/main/java/spacemod/events/` (`EventKind`, `SubjectState`, `Event`, `EventId`, `Subject`, `EventSearch`, `EventSchedule`, plus package-private helpers). The exact public signatures are the Public API block of the task spec, which must exist as written; everything else is yours to design. `core` may use only the JDK and existing `core` classes. Tests in `core/src/test/java/spacemod/trajectory/` and `core/src/test/java/spacemod/events/`, using JUnit 5 as the other core tests do. Documentation in `docs/event-detection.md` and a one-line pointer in `docs/architecture.md` §8.

Existing classes this node calls and must not change: `spacemod.orbit.KeplerPropagator` and its result types, `spacemod.flight.FlightPath` and its types, `spacemod.bodies.BodyCatalog`, `spacemod.frames.BodyFrames` and `BodyTree`, `spacemod.time.UniverseClock` and `UniverseTime`.

---

Revision note (2026-12-21, planner): first version, written with the first version of the task spec, after re-running the CORE-04 prototype and checking the `core` and `mod` sources it relies on.
