# Record the trajectory prediction and event architecture

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` must be kept up to date as work proceeds. It follows `PLANS.md` at the repository root.

Roadmap node: CORE-04 in `docs/roadmap.md` (type `design`, level `review`). The roadmap holds the node's status. The binding requirements are in `docs/tasks/CORE-04-trajectory-events-prediction.md` (the task spec, requirements R1 to R10). Once approved, the copy on `main` is authoritative and this plan yields to it. The implementer does not edit the task spec or the roadmap.

The implementer records the contract revision here, from `git log -1 --format=%H main -- docs/tasks/CORE-04-trajectory-events-prediction.md`:

Contract revision: `c74fe1a2e99ae76f68e37a7fc73b6effff1beaf4`


## Purpose / Big Picture

Soon several parts of the mod will ask the same questions about the future. The navigation display asks when the craft reaches its highest point. The manoeuvre planner asks where a target will be in forty minutes. Time warp asks how far it may jump the clock without skipping a collision. The collision code asks whether two craft pass through each other during a tick. The region code asks when two craft come close enough to share a patch of the world. If each answers these questions with its own arithmetic, they disagree, and warp can carry a craft straight through another one. If they all assume an orbit is a fixed ellipse, the planned Earth–Moon transfers and any later physics break them.

After this work a reader can open `docs/decisions/CORE-04-trajectory-events-prediction.md` and learn the following:

- what a trajectory supplies to its consumers;
- which properties every physics model must have so that warp gives the same result as normal time;
- which events exist and how they are found over an interval of any length without skipping one;
- when a craft counts as predictable;
- which roadmap node builds each part.

The node's main deliverable is that record. A small prototype under `prototypes/CORE-04/` supplies the evidence. No product code changes.


## Progress

- [x] (2026-12-20) Planning: read the roadmap rows for CORE-04 and its consumers, DR-001, architecture §4, §8, §14 and §15, CORE-02's record, CORE-01's engine documentation, CORE-06's spec and documentation, and the mod's coasting, piloting and navigation code. Wrote and ran `prototypes/CORE-04/EventSearchSpike.java` and a timing probe of powered flight (results under Surprises). Drafted the task spec and this plan.
- [x] (2026-12-20) Requester approval (`space-agent CORE-04 approve`; the task spec is on `main`).
- [x] (2026-12-20) Requester asked a roadmap session to assign the event schedule's owner (recommendation changed from TIME-02 to CORE-07; Decision Log).
- [x] (2026-12-20) Milestone 1: contract revision recorded; the spike's S1 to S4 lines reproduced exactly; the mod observations confirmed; the roadmap on `main` gives the schedule to CORE-07.
- [x] (2026-12-20) Milestone 2: prototype extended (S5 to S12) and its results written to `prototypes/CORE-04/README.md`.
- [x] (2026-12-20) Milestone 3: decision record written (`docs/decisions/CORE-04-trajectory-events-prediction.md`, 210 lines).
- [x] (2026-12-20) Milestone 4: `docs/architecture.md` linked from §8, §14 and §15; consumer walkthrough against the roadmap rows of CORE-05, CORE-07, CORE-08, TIME-02 to TIME-04, IMPACT-01, REGION-03, UI-03 and DEPLOY-02 done; candidate C1 committed.
- [ ] Requester review and acceptance.


## Surprises & Discoveries

- Observation: sampling at a fixed step misses real events, even at one second. Two circular low Earth orbits (400 km equatorial and 400.3 km at 51.6°) pass within 2 km of each other four times in a day for about 0.45 s each, besides the planned near-miss at 30,000 s. Sampling once a second found 2 of the 6 crossings; the interval search found all 6. Sampling once per game tick (0.05 s) also found 6.
  Evidence: `EventSearchSpike` scenario S1, first run (1 s sampling) and second run (tick sampling): search times 27227.253756, 27227.706924, 29999.703926, 30000.296075, 32772.293077 and 32772.746245 s.

- Observation: three numbers per interval are enough for a guaranteed search. The numbers are the nearest and farthest distance from the central body and a bound on acceleration other than that body's point-mass gravity, plus the body's μ. A top-speed bound is not needed. The search takes the state at the interval's midpoint and the acceleration bound A, and encloses the relative position by the segment `p + ṗτ` (|τ| ≤ h), widened by `A h²/2`. This second-order enclosure is what makes it efficient. A first-order version with only a speed bound and a loose farthest distance, the conic's apoapsis, exhausted a budget of two million provider calls on an atmosphere crossing that the second-order version finds in 6,719.
  Evidence: S3 "atmosphere top", second run "over budget", third run "31 events, 6719 calls, 2.2 ms, tick sampling 31, agree".

- Observation: for two craft about the same body, a gravity-gradient ("tidal") bound on their relative acceleration cuts the work tenfold. Point-mass gravity changes by at most `2μ/r³` per metre, so two nearby craft accelerate almost equally. The bound needs only μ and the nearest distance, which the contract already exposes.
  Evidence: S2 (co-orbiting pair 2.05 km apart, 0.3 m/s radial difference, 2 km range, one day): 36,414 calls with the tidal bound and 356,114 without; 31 crossings either way, matching tick sampling.

- Observation: apsides found as roots of `r·v` are ill-posed for near-circular paths, and expensive even when well posed. At e = 0.038 the root search agreed with tick sampling but needed 279,793 calls a day. At e = 1e-6 and e = 0 it exceeded two million calls. There `r·v` stays within rounding of zero, and no first-order bound can rule an interval out. Closest approach as a root of `Δr·Δv` has the same defect for craft moving together. As a minimum over a window, found by branch and bound on the same enclosure, it took 156 calls for a 20 s window and 1,388 for a 6,000 s window.
  Evidence: S3 "apsides", S4, and the "closest approach" lines of the third run.

- Observation: the time of a minimum is poorly defined, while its value is not. Two runs found the S2 closest approach at 2772.595523 s and at 2772.949218 s, both at 990.962 m with a 1 mm tolerance on distance. Threshold crossings, by contrast, have a well-defined first microsecond.
  Evidence: S2 closest approach, second and third runs.

- Observation: computing an interval's half-width as `(b − a)/2` with an integer midpoint `m = a + (b − a)/2` understates the distance from `m` to `b` by half a microsecond when `b − a` is odd. In the spike this ruled out the leaf containing a real crossing (29999.703926 s), which was missed.
  Evidence: debugging trace of S1: the excluded leaf `[29999703925, 29999703926]` with distance 2000.004 m at its left end and −0.002 m below the threshold at its right end. Fixed by using `h = max(m − a, b − m)`. CORE-07's cases should include crossings at odd microsecond offsets.

- Observation: CORE-06 powered flight is cheap enough for searches without changes. Asking a `FlightPath` about an earlier time inside a burn rebuilds its integration grid from the burn's start. In the probe, a one-hour burn (1,000 kg dry, 2 kN, 500 kg propellant, low Earth orbit) is integrated from scratch in about 0.4 ms. Forty bisection queries, each moving backwards, took about 0.5 ms; 64 increasing queries took 1.0 to 1.5 ms once warmed up.
  Evidence: the timing probe (not committed; it is reproduced in Milestone 2).

- Observation: the mod's coasting craft do not use `KeplerPropagator` directly but `mod/src/main/java/spacemod/coast/CoastingOrbit.java`. It moves its anchor only by whole 30-day hops, so states are bit-identical however often they are asked for. A core predictor that called `KeplerPropagator` from a different anchor would give slightly different bits from what the craft actually flies.
  Evidence: `CoastingOrbit.HOP_MICROS` and its class comment.

- Observation: the navigation readout (UI-02) computes periapsis, apoapsis and period from the conic through the current state (`Placement.shape`), not from predicted events. That is correct for a coasting two-body path and becomes wrong once paths are patched or powered.
  Evidence: `mod/src/main/java/spacemod/instruments/NavigationReadout.java`.

- Observation: manual piloting commits one burn per tick, after the tick's clock value is known. The craft then re-anchors its coast at the end of that burn, and the engine turns itself off if no input arrives for 0.5 s.
  Evidence: `CraftEntity.tickFlight` and `burn`, `INPUT_TIMEOUT_MICROS = 500_000`. A manually piloted craft is therefore only ever determined up to the current tick.

- Observation (implementation): an exclusion test without a margin above the provider's rounding jitter can miss a slow crossing altogether. Two craft 1 cm apart in altitude drift across 2 km at 17 µm/s; the computed distance jitters by about 7 nm and changes sides 63 times in 194 µs. The planned search, with no margin, reported none of them, because each one-microsecond enclosure was narrower than the jitter. With a 1e-7 m margin it reported exactly the 63 that evaluating every microsecond finds, for all ten ways of splitting the span.
  Evidence: `EventSearchSpike` S9.

- Observation (implementation): the jitter grows with distance from the central body (second difference of `|r|`: 5.6e-9 m at 400 km after ten minutes, 1.9e-8 m after 30 days, 5.4e-7 m at lunar distance). A fixed margin in metres is therefore wrong.
  Evidence: S9 jitter lines.

- Observation (implementation): subdividing on cells aligned to universe time, so that the cells do not depend on the span asked about, does not help. Without a margin it also reported none of the 63; with one, it adds nothing. It was removed from the prototype.
  Evidence: an intermediate run of S9, "aligned, margin 0.0 m: 0 events".

- Observation (implementation): the planning claim that a first-order bound exhausted two million calls was not reproduced. A speed-only bound completes the S3 atmosphere case in 247,624 calls against 6,719, 37 times the work.
  Evidence: S11.

- Observation (implementation): CORE-06 R5.3 lets `accuracyGuaranteed` differ after re-anchoring (`FlightPath` restarts it at true), and it promises bit-identity only at burn boundaries, not at propellant exhaustion. Re-anchoring is therefore not free of consequences for warp.
  Evidence: `docs/tasks/CORE-06-initial-powered-flight.md` R5.3; `FlightPath` constructor.

- Observation (implementation): `CraftEntity.tickFlight` commits a burn over the tick that has just elapsed. A new input therefore changes states before the current clock value, so an event inside that tick is not final until the tick's inputs are committed.
  Evidence: `CraftEntity.tickFlight` and `burn`.

- Observation (implementation): `BodyCatalog` reports no accuracy guarantee and CORE-01 gives none beyond 30 days from the epoch, so requiring the guarantee of every trajectory would end all warp past day 30 wherever a body is involved.
  Evidence: `BodyCatalog` class comment.

The spike's timings are from one run on the planning machine, single-threaded, with core compiled by `javac` (the Gradle wrapper could not take its lock inside the planning sandbox). They show orders of magnitude, not benchmarks.


## Decision Log

These are the architecture decisions this plan proposes. The requester may change any of them at approval. The implementer writes them into the record and may refine wording and examples, but a change of substance needs a new entry here with its reason.

- Decision: the contract is "state at an instant, plus segments, plus conservative interval bounds". Consumers never receive Keplerian elements.
  Rationale: this is the boundary architecture §4 and §15 and the roadmap ask for. Elements do not exist for powered or numerical paths and change at every patched-conic hand-off. States at instants are what every consumer ultimately needs (positions to draw, compare and map into regions).
  Date/Author: 2026-12-20, planning agent.

- Decision: the bound over an interval has three numbers in the segment's central-body frame: the nearest and farthest distance from that body's centre, and the largest acceleration other than its point-mass gravity. Each segment also states the body and its μ.
  Rationale: the spike shows that these, with the state at the interval's midpoint, give a second-order enclosure that finds every crossing efficiently. The nearest distance gives the gravity bound `μ/r²` and the tidal bound `2μ/r³`; the two distances give a cheap broad-phase test over long spans. Every current and foreseen provider can produce them. A speed bound is not needed. Richer enclosures (boxes, Taylor models, interval arithmetic) would be heavier and are not needed now.
  Date/Author: 2026-12-20, planning agent.

- Decision: every provider must have four determinism properties, generalised from CORE-06 R5:
  - P1, history independence: answers depend only on the record and the arguments.
  - P2, future independence: an input that takes effect at T changes nothing before T.
  - P3, continuation: re-anchoring at a boundary is bit-identical afterwards and is not a record change.
  - P4, permanent failure: once `at(t)` fails, it fails at every later instant.
  Rationale: with P1 to P3, any clock advance reaches the same state as ticking through it. With P4, "predictable until the first failure" is well defined. CORE-06 already proves P1 to P3 for powered flight and `CoastingOrbit` provides them for coasts.
  Date/Author: 2026-12-20, planning agent.

- Decision: a threshold crossing is reported at its canonical instant: the first integer microsecond at which the new side of the threshold holds, as evaluated by the provider. Searches narrow to one microsecond.
  Rationale: the result then depends only on the trajectories, not on how the searched span was split, so warp and normal time resolve an impact at the same instant and state. Bisection to a microsecond costs about 40 evaluations per event (S1 found 6 crossings in 7,058 calls over a day).
  Date/Author: 2026-12-20, planning agent.

- Decision: extremum events (closest approach, nearest and farthest distance from a body) are minima or maxima over a window that the consumer gives. Their value is located to a distance tolerance, and their instant is any instant at which that value is attained within the tolerance. They are informational only and never change state.
  Rationale: the instant of a minimum is ill-conditioned (Surprises, S2), and a root of `Δr·Δv` is ill-posed for co-moving craft. Branch and bound on the same enclosure is robust and cheap.
  Date/Author: 2026-12-20, planning agent.

- Decision: periapsis and apoapsis are model-specific events, defined only on segments whose provider is a conic (the Kepler coast). The provider locates them analytically and confirms the microsecond by the sign of `r·v` from its own states. Other providers offer windowed nearest and farthest distance instead.
  Rationale: the generic root search is ill-posed near circular orbits and costs about 280,000 calls a day even when well posed (S3, S4). Architecture §8 already says "apsides are model-specific where they exist".
  Date/Author: 2026-12-20, planning agent.

- Decision: "no event is skipped" means the following. Every crossing in which the provider's value goes at least ε beyond the threshold on both sides is reported, at its canonical instant, for an interval of any length. Crossings that stay within ε of the threshold ("grazing") may or may not be reported. CORE-07 chooses ε from the providers' accuracy and the bounds' inflation.
  Rationale: a computed bound is only conservative up to rounding and the provider's own error. Promising more than that would be untestable.
  Date/Author: 2026-12-20, planning agent.

- Decision: an object is predictable over an interval when all of these hold:
  - its committed record determines its states there without further input;
  - nothing outside the core (Minecraft movement, contact, attachment) can move it;
  - every segment there comes from a provider marked warp-eligible;
  - evaluation succeeds with the accuracy guarantee over the whole interval.
  Initially only the Kepler coast and bodies on rails are warp-eligible. TIME-04 makes committed powered plans eligible.
  Rationale: requiring the accuracy guarantee keeps the no-skip promise honest, because bounds are only validated inside a provider's supported range. For coasting it costs nothing in current gameplay: coasting hops are at most 30 days, and Earth–Moon paths are well inside CORE-01's range (up to 100 AU, eccentricity up to 10). Two consequences follow. Coasts beyond 100 AU cannot be warped. For TIME-04, a planned burn interval outside CORE-06's range (longer than 6 hours, or thrust acceleration above 200 m/s²) cannot be warped through. TIME-04 must split such burns or keep them out of warp. A later node may relax the rule for a provider that can prove its bounds outside its range. Marking eligibility per provider follows architecture §8: "adding a model does not make it warp-eligible automatically".
  Date/Author: 2026-12-20, planning agent.

- Decision: predictions and events are derived data. They are never saved and are recomputed from records after loading. Each object carries an in-memory revision, incremented on every record change other than a continuation (P3). An event is valid only while the revisions it was computed from are current. Only the changed object's searches are redone.
  Rationale: nothing stale survives a restart. Unrelated launches do not disturb warp (TIME-03's "Done when"). An impact that destroyed a craft changed its record, so it is not found again.
  Date/Author: 2026-12-20, planning agent.

- Decision: every advance of the clock, normal or warped, obeys four invariants:
  - W1: searches cover the advance before it happens for predictable objects, and subscribed events are delivered in time order.
  - W2: an unpredictable object's interval is searched as soon as it is committed, and warp requires every object with a trajectory to be predictable over the advance.
  - W3: states after an advance come from records at the new instant, never by integrating across it.
  - W4: revision-based invalidation as in the previous decision.
  Consent, rates and stop policy stay with TIME-02 to TIME-04.
  Rationale: these are the conditions under which DR-001's "no craft passes through another or a planet during warp" and "no event is resolved twice" follow from the provider properties.
  Date/Author: 2026-12-20, planning agent.

- Decision on ownership:
  - CORE-07 builds the contract types, the Kepler coast provider with the same 30-day hop grid as `CoastingOrbit`, adapters for `FlightPath` and `BodyCatalog`, and the stateless searches.
  - The shared per-world event schedule (horizon cache, revisions, ordered delivery, W1 to W4) had no explicit owner in the roadmap at planning time. The requester has asked a roadmap session to assign it; the planner recommended CORE-07. The record names whichever owner the roadmap shows at Milestone 1. If there is still none, it names the gap and the recommendation.
  - The mod's switch from `CoastingOrbit` to the core provider happens in the first mod node that consumes events.
  Rationale: CORE-07's "Done when" covered searches, not a stateful schedule, and the planner may not edit the roadmap (task spec R7). The recommendation was first TIME-02 and changed to CORE-07 (2026-12-20). Both TIME-02 and IMPACT-01 already depend on CORE-07, so no dependency edge is added. The schedule is pure `core` logic that CORE-07's independent suite can test headlessly. And there is then exactly one owner of "one predictor", instead of a "whichever is planned first" rule.
  Date/Author: 2026-12-20, planning agent.

- Decision (supersedes the "no event is skipped" decision above): searches must keep a margin, in every exclusion test, larger than anything by which the provider's computed value can differ from a smooth path obeying the bound (rounding jitter, a numerical provider's step error). The guarantee is then exact: a search reports every integer microsecond at which the computed value is on a different side of the threshold from the microsecond before, so its answer cannot depend on how the span was split. A slow crossing may be reported as a burst of alternating events. CORE-07 chooses the margin, scaled with distance from the central body, and bounds the work for a subject that stays within the margin.
  Rationale: S9. The planned wording allowed grazing events to be missed, but the failure found is a missed crossing that is not grazing at all. An exact statement about computed values is also testable against brute force.
  Date/Author: 2026-12-20, implementation agent.

- Decision: a search also says on which side each subject starts, and subscribers are told of conditions that already hold.
  Rationale: a launch, a load or a debug placement can put a craft already inside a range, where no crossing will ever be reported.
  Date/Author: 2026-12-20, implementation agent.

- Decision: the schedule delivers events only up to an instant before which no record change can still take effect, and after a change searches only later instants. This replaces "events are invalidated by revision" as the whole answer to "resolved once".
  Rationale: the mod commits a tick's burn after the clock reaches the tick's end, so an event inside the tick can still be undone; and a recomputed event after a revision bump has a new identity, so identity alone does not prevent a second delivery.
  Date/Author: 2026-12-20, implementation agent.

- Decision: P3 (continuation) applies only at the instants a provider names as re-anchoring points (burn boundaries for CORE-06, whole 30-day hops for the Kepler coast), and a record keeps "accuracy lost" across a continuation.
  Rationale: CORE-06 R5.3; a continuation must not make an inaccurate path warp-eligible.
  Date/Author: 2026-12-20, implementation agent.

- Decision: bodies on rails are exempt from the accuracy condition of predictability.
  Rationale: the catalog's computed position is by definition where a body is in this simulation; see Surprises.
  Date/Author: 2026-12-20, implementation agent.

- Decision: atmosphere entry and surface contact are defined against any catalog body, by the distance between the object and that body's centre, not only against the central body.
  Rationale: before CORE-05 a craft about Earth does not feel the Moon but can still fly through it (S6), and DR-001 decision 8 says nothing passes through a planet.
  Date/Author: 2026-12-20, implementation agent.

- Decision (refines the apsides decision above): an apsis instant is analytic and correct to a stated tolerance, not a canonical microsecond, and CORE-07 chooses an eccentricity below which none is reported.
  Rationale: confirming the microsecond by the sign of `r·v` is the same ill-posed test the decision exists to avoid. Apsides are informational, so nothing depends on their last microsecond.
  Date/Author: 2026-12-20, implementation agent.

- Decision: the schedule belongs to CORE-07, as the roadmap on `main` now says.
  Rationale: resolves the gap recorded at planning.
  Date/Author: 2026-12-20, implementation agent.

- Decision: no framework, registry, plugin interface or library. In particular, Orekit is not adopted. A later provider joins by implementing the three trajectory methods with P1 to P4. Its node decides its warp eligibility and tests it.
  Rationale: CLAUDE.md and architecture §1 forbid unjustified abstraction and dependencies. Orekit's own time scales and frames would sit beside CORE-02's integer microseconds and ecliptic frames, for no gain the spike did not already show.
  Date/Author: 2026-12-20, planning agent.


## Outcomes & Retrospective

(2026-12-20, implementation) The record is written and the prototype backs it. The planned design held, with one serious correction: the search as planned, without an exclusion margin, silently missed slow crossings (Surprises; S9). Fixing that also gave a stronger and testable guarantee than the planned one. The other changes are refinements recorded in the Decision Log. Where the Plan of Work below differs from the record, the record is current. Not done here, by design: tolerances, the margin's value, the work cap and the API (CORE-07). Lesson: compare a search with brute force at its finest resolution in a slow case, not only at tick resolution in fast ones.


## Context and Orientation

The repository holds a Minecraft mod for Minecraft 1.21.1 with the NeoForge mod loader. `core/` is a plain Java 21 library with no game code (a build check enforces that); `mod/` is the mod. `docs/roadmap.md` is the dependency graph of work items ("nodes") and the only record of their status. `docs/decisions/` holds design records. `prototypes/` holds throwaway evidence code that is not part of the product.

Terms used throughout:

- **Universe time** is a signed 64-bit count of microseconds (µs) since the world was created, owned by one server clock that advances 50,000 µs per game tick at normal rate (CORE-02 §2, `docs/decisions/CORE-02-coordinate-time-identity.md`).
- **Body-centred state** (`spacemod.frames.AstroState`) is a central body name (such as `spacemod:earth`), a universe time and a position and velocity in metres and m/s, relative to that body's centre, in fixed ecliptic axes (CORE-02 §3).
- **Time warp** means advancing that clock by much more than one tick at a time.
- **Coasting** means moving under gravity alone.

The physics that exists:

1. `core/src/main/java/spacemod/orbit/KeplerPropagator.java` (CORE-01). Given a position and velocity about one point-mass body, μ and a duration in seconds, it returns the later state, or a `Failure` with a reason. Its `Diagnostics` include `minimumDistanceInSpan`, the smallest distance from the body over the span (the periapsis distance if a periapsis passage falls inside, otherwise the nearer endpoint), and `accuracyGuaranteed`. The guarantee holds only inside a supported range: durations up to 30 days, distances up to 1.5e13 m, eccentricity up to 10. `docs/orbit-engine.md` describes it. Its approved contract is `docs/tasks/001-orbital-simulator.md`. Its output is bit-identical for identical inputs.
2. `core/src/main/java/spacemod/flight/FlightPath.java` (CORE-06). Given μ, an engine (`Propulsion`), a starting `FlightState` (time, state, propellant) and a list of `Burn`s (each a half-open time interval with throttle, direction and turn rate), `at(t)` returns the state and propellant at any later instant, or a `Failure`. `propellantExhaustedAt()` returns the instant propellant runs out. Coasts are one `KeplerPropagator` call from the last boundary, and burns are integrated on a fixed grid. Its contract (`docs/tasks/CORE-06-initial-powered-flight.md`, R5) guarantees three properties bit for bit:
   - the answer at `t` does not depend on earlier queries;
   - burns starting at `T` do not change answers before `T`;
   - re-anchoring at a burn boundary continues identically.
   `docs/powered-flight.md` describes it.
3. `core/src/main/java/spacemod/bodies/BodyCatalog.java` (BODY-01) gives the Sun, Earth and Moon. Each `Body` has μ, a mean radius and an optional `atmosphereLimit` in metres above the radius. `state(id, t)` gives a body's state relative to its parent by one `KeplerPropagator` call from a fixed epoch ("on rails").
4. `mod/src/main/java/spacemod/coast/CoastingOrbit.java` (FLY-01) holds a coasting craft's anchor and answers `stateAt(t)`. It moves the anchor only in whole hops of exactly 30 days, so the state at a time is the same bit for bit whenever and however often it is asked.
5. `mod/src/main/java/spacemod/craft/CraftEntity.java` (CTRL-01) commits, while the pilot thrusts, one burn per tick through `PoweredStep`, then re-anchors the coast at the burn's end. The engine switches off after 0.5 s without input.
6. `mod/src/main/java/spacemod/instruments/NavigationReadout.java` (UI-02) shows periapsis, apoapsis and period from the conic through the current state.

The consumers the record must serve, with the roadmap nodes that will build them:

- navigation displays: UI-02 (done) and UI-03, the map view;
- manoeuvre planning: CORE-08;
- autopilot: executing committed plans, TIME-04;
- warp: TIME-02 coasting warp, TIME-03 warp to events and region preparation, TIME-04 powered warp;
- collisions: IMPACT-01;
- rendezvous: ORB-01, later;
- region preparation: TIME-03, REGION-03 and REGION-04.

CORE-07 implements event detection against this record. Its "Done when" says: "Event searches operate on supported state-at-time trajectories and interval bounds, not on a universal assumption of Keplerian elements; model-specific event definitions may be used where needed. Events are located within stated tolerances; no event is skipped however large the step; reference cases from independent calculations."

The product decisions that constrain this work are DR-001 (`docs/decisions/DR-001-revised-product-direction.md`):

- decision 8: no event is resolved twice, and nothing passes through a craft or planet during warp;
- decision 9: one shared predictor for navigation, planning, autopilot, warp, collisions, rendezvous and region preparation, using the same physics as actual flight;
- decision 10: multiplayer warp follows the sleeping model, and actions that break predictability are restricted or end the warp.

DR-001's hypothesis table also names CORE-04 among the testers of "interval-based event detection over coarse bounds catches every relevant impact and encounter at any warp rate without unreasonable false positives". Architecture §4, §8 and §15 (`docs/architecture.md`) set the compatibility direction: consumers ask for states and events rather than orbital elements; the analytical Kepler path stays the fast path; warp is limited to what a provider can safely predict; and no general propagator framework is built now.


## Plan of Work

The single deliverable is `docs/decisions/CORE-04-trajectory-events-prediction.md`, about 300 lines at most, with no status line. It begins with the node ID and a pointer to the roadmap and task spec, as `docs/decisions/README.md` requires. Then come short pointers in `docs/architecture.md`, and the prototype under `prototypes/CORE-04/`. Write the record in the sections below, in this order. Mark every statement a later node must confirm as a hypothesis, with its tester and refutation (task spec R9).

### 1. Context

A short paragraph: what CORE-04 decides, for whom, and what it builds on. It builds on CORE-01, CORE-02 and CORE-06 and changes none of their requirements (task spec R10).

### 2. The trajectory contract (task spec R1)

A **trajectory** is an object's motion as a function of universe time, from its record's anchor instant onwards. It is divided into **segments**. A segment is a span `[start, end)` over which one provider computes states about one central body. `end` is `Long.MAX_VALUE` while no later change is known. Segment boundaries are:

- burn starts and ends;
- changes of central body;
- changes of model;
- a provider's internal re-anchoring instants, such as the Kepler coast's 30-day hops.

A trajectory answers three questions:

- `at(t)`: the state at an integer instant `t ≥ start`. A success has the `AstroState`, the propellant where the provider models it, and whether accuracy is guaranteed. Otherwise it is a failure with a reason.
- `segment(t)`: the segment containing `t`. It gives `start`, `end`, the central body's name and μ, a model name (such as `spacemod:kepler-coast` or `spacemod:powered`), and whether the model is warp-eligible.
- `bound(from, to)`: for a closed interval inside one segment, conservative values valid for the provider's own output at every instant in the interval:
  - `minDistance` and `maxDistance` from the central body's centre;
  - `otherAcceleration`, an upper bound on acceleration other than the central body's point-mass gravity (0 for a coast).

  It may also fail, which the search treats like an evaluation failure.

The record gives these as an illustrative Java sketch and says CORE-07's task spec fixes the final names:

    public interface Trajectory {
        long start();
        Segment segment(long t);
        TrajectoryResult at(long t);
        Bound bound(long from, long to);
    }
    record Segment(long start, long end, String body, double mu, String model, boolean warpEligible) {}
    record Bound(double minDistance, double maxDistance, double otherAcceleration) {}
    sealed interface TrajectoryResult {
        record Success(AstroState state, OptionalDouble propellant, boolean accuracyGuaranteed) implements TrajectoryResult {}
        record Failure(String reason, String message) implements TrajectoryResult {}
    }

The state is continuous across boundaries: position and velocity are the same on both sides. That already holds for burn boundaries, and CORE-05 must keep it at hand-offs. A bound "conservative for the provider's own output" means the simulation's states, not physical truth. The record says that the contract deliberately contains no orbital elements, period, apsides or conic type, and that a provider may still compute them internally.

### 3. Determinism (task spec R2)

State P1 to P4 from the Decision Log, each with one sentence of why. Then show the warp argument in a few lines:

1. Advancing from `t0` to `t1` in one step evaluates `at(t1)` from the same record as ticking through would.
2. By P1 the answer does not depend on the intermediate queries.
3. By P3, re-anchoring at boundaries on the way changes nothing.
4. So the states agree bit for bit.
5. Events agree because crossings are reported at canonical instants (§5).

Say which record changes are continuations (re-anchoring at a boundary or a hop) and which are not: a new burn, a changed plan, a debug placement, a collision outcome, a docking.

### 4. Current providers (task spec R3)

One paragraph each.

- **Kepler coast.** States come from `KeplerPropagator` with the same 30-day hop grid as `CoastingOrbit`, so that predicted and flown bits agree. That grid lives in the mod today; this is a gap, which CORE-07 closes in core, with the mod switching in its first event-consuming node. Bound:
  - `minDistance` from `minimumDistanceInSpan` of one call over the interval;
  - `maxDistance` as the larger endpoint distance, or the apoapsis distance `a(1 + e)` if the interval may contain an apoapsis passage (simplest: whenever the orbit is closed);
  - `otherAcceleration` zero;
  - both distances widened by a small relative margin (the spike uses 1e-9).

  Periapsis and apoapsis are located analytically. P4 holds for CORE-01's near-radial and radial failures by their definitions. That `SOLVER_NOT_CONVERGED` and `NUMERICAL_FAILURE` are also permanent in time is hypothesis HA below.
- **Powered flight.** An adapter over `FlightPath` that names the central body. Burn starts, burn ends and propellant exhaustion are boundaries. `otherAcceleration` is `throttle × maxThrust / (dryMass + propellant at the interval's end)`. The distances can be derived from the integrator's step samples widened by the motion within a step, or from the enclosure itself. P1 to P3 are CORE-06 R5. Note that `BurnIntegrator`'s minimum and maximum are taken at grid points only, so they need widening; CORE-07 decides how. Powered segments are not warp-eligible until TIME-04.
- **Bodies on rails.** `BodyCatalog.state` relative to the parent is a Kepler coast from a fixed epoch, in one call at any `t`. It is deterministic (P1 to P4) but carries no accuracy guarantee beyond 30 days from the epoch. Consequently bodies are always predictable as obstacles, and their bounds use the conserved conic.

### 5. Events and their detection (task spec R4, R5)

A table of event kinds, each with subjects, condition, parameters, general or model-specific, and how it is located:

- `PERIAPSIS`, `APOAPSIS`: an object and its central body; the sign of `r·v` changes (− to +, + to −); conic segments only; analytic, confirmed to the canonical microsecond.
- `NEAREST`, `FARTHEST`: an object and a body; the extremum of `|r|` over a consumer's window; general; value to a distance tolerance.
- `ATMOSPHERE_ENTRY`, `ATMOSPHERE_EXIT`: `|r|` crosses `radius + atmosphereLimit` of the catalog body; general; canonical microsecond.
- `SURFACE_CONTACT`: `|r|` falls to the body's radius plus the object's bounding radius; general; canonical microsecond. Surfaces are not mapped (DR-001 decision 12), so this is the mean radius.
- `RANGE_ENTRY`, `RANGE_EXIT`: the distance between two subjects crosses a consumer's range `D`; general. Two objects give encounters (region preparation, with `D` from REGION-03). An object and a body trajectory give spheres of influence (CORE-05, `D` = the sphere's radius).
- `CLOSEST_APPROACH`: two objects; the minimum distance over a consumer's window, reported only if at most `D`; general; value to tolerance.
- `IMPACT_CANDIDATE`: `RANGE_ENTRY` with `D` = the sum of the two objects' bounding radii; general; canonical microsecond. Confirmation and destruction are IMPACT-01's.
- `BURN_START`, `BURN_END`, `PROPELLANT_EXHAUSTED`, `SEGMENT_CHANGE`: one object; read from the record (`FlightPath.propellantExhaustedAt` for exhaustion); exact.
- `PREDICTION_END`: one object; the first failing instant, or the end of committed control (§6); canonical microsecond.

An **event report** carries:

- the kind;
- the canonical instant (or, for an extremum, an instant within tolerance), in µs;
- the subjects (object UUIDs, CORE-02 §8, or body names);
- the direction;
- the parameter (`D` or window);
- for extrema, the value;
- each subject's `AstroState` at the instant and its accuracy flag;
- each subject's record revision.

Its **identity** is (kind, subjects, parameter, revisions, instant). Two reports with the same identity are the same event, which is how "resolved once" is checked. Classify kinds as state-changing (`IMPACT_CANDIDATE`, `SURFACE_CONTACT`, `PREDICTION_END`, the record kinds of committed plans) or informational (the rest). Extrema are always informational.

**Detection over an interval.** Write the method so that CORE-07 can implement it without choosing semantics:

1. Every searched quantity is the distance of a relative position `p(t)` (an object from a body's centre, or one object from another) compared with a threshold.
2. The span is first split at every segment boundary of either subject.
3. A sub-interval `[a, b]` is discarded when either test rules a crossing out:
   - the broad-phase shell test: the subjects' `[minDistance, maxDistance]` shells cannot come within `D` of each other, or the shell lies wholly on one side of a body threshold;
   - the second-order enclosure: with the integer midpoint `m`, `h = max(m − a, b − m)` in seconds, `p` and `ṗ` from `at(m)`, and an acceleration bound `A`, every `p(t)` lies within `A h²/2` of the segment `p + ṗτ`, `|τ| ≤ h`. The distance therefore lies between the segment's distance from the origin minus `A h²/2` and its larger end distance plus `A h²/2`. If that range lies on one side of the threshold (widened by ε), there is no crossing.
4. Otherwise the interval is split at `m`. At width one microsecond, a sign change between the ends is an event at the right end.
5. `A` is `μ/minDistance² + otherAcceleration` per subject, summed. For two subjects about the same body, it is the smaller of that sum and the tidal bound `2μ D_max / ρ³ + other₁ + other₂`, where `D_max` is the enclosure's upper distance and `ρ = sqrt(minDistance_min² − D_max²/4)` (used only when that is positive).
6. Extrema use the same enclosure in a branch and bound that discards sub-intervals whose lower bound cannot beat the best value found by more than the tolerance.
7. Subjects about different bodies are compared in their nearest common ancestor's frame at the same instant (CORE-02 §3). There the acceleration bounds add and the tidal bound is not used.

State the **guarantee** exactly, as in the Decision Log ("no event is skipped" with the ε exception), and that two crossings within one microsecond count as none. State the **cost**: proportional to the number of crossings times about 40 evaluations, plus the number of sub-intervals the enclosure needs to rule out the rest of the span. The latter grows with how close the subjects stay to the threshold, not with the span's length as such. Quote the spike's table.

**Many objects.** Pairs are all pairs of objects with trajectories, plus objects against bodies. Direct pairwise checks with the shell prefilter come first; a spatial index is added only when measurement shows the need (architecture §5). This is hypothesis HB.

### 6. Predictability and time warp (task spec R6)

Define predictability as in the Decision Log, and give the classification as a short table:

- **Coasting, engine not commanded:** predictable, with no horizon other than the first failure.
- **Seated pilot, engine off:** predictable. An input would be a record change (§3), which TIME-02 restricts or uses to end warp.
- **Manual piloting with the engine commanded:** not predictable beyond the current tick. Each committed tick interval is searched when it is committed.
- **Executing a committed plan of burns:** deterministic and searched. Predictable through the plan once TIME-04 makes powered segments warp-eligible.
- **In contact with or attached to another object:** not predictable, because local rules move it. ORB-03 may later define a combined trajectory.
- **Moved by Minecraft (a player on EVA, a dropped item):** has no trajectory. Kept out of warp by DR-001 decision 9.
- **Unloaded:** the same as loaded, because predictability belongs to the record.
- **Deployed station:** predictable as a coast.
- **Celestial body:** always predictable.
- **Destroyed:** no trajectory.

Then state:

- the role of the accuracy guarantee: required for warp, reported otherwise;
- how a provider becomes warp-eligible: its node marks it and tests warp equivalence;
- W1 to W4;
- invalidation by revision;
- that an event found for an unpredictable object after its instant is delivered at once with its original instant and states;
- what TIME-02 to TIME-04 still decide: consent, rates, which events stop warp, lead times for region preparation, and how warp-to targets are chosen.

### 7. Consumers and ownership (task spec R7)

One short paragraph per consumer:

- **Navigation** (UI-02's conic readout is a valid Kepler-segment display; non-conic segments show events or windowed extremes; UI-03 draws sampled `at` of committed or planned trajectories).
- **Planning** (CORE-08 builds uncommitted trajectories from the same providers, for example a `FlightPath` with planned burns. It reads target states by `at` and uses `RANGE` and `CLOSEST_APPROACH` between plan and target. Uncommitted trajectories never enter the schedule.)
- **Autopilot** (committing a plan makes it the record; executing it is evaluating that trajectory each tick; any deviation is a record change).
- **Warp** (TIME-02/03/04 through §6).
- **Collisions** (IMPACT-01 consumes `IMPACT_CANDIDATE` and `SURFACE_CONTACT` and deduplicates by identity; REGION-03 decides which path owns a contact).
- **Rendezvous** (ORB-01: `CLOSEST_APPROACH`, `RANGE` events and relative states).
- **Region preparation** (TIME-03 and REGION-04: `RANGE_ENTRY` at REGION-03's range plus a lead; a region's origin `O(t)` is itself a trajectory under this contract).

Then a short ownership list:

- CORE-07: contract types, the three providers, searches, event reports.
- The shared schedule: the owner the roadmap names (recommended CORE-07). If the roadmap names none, say so as a gap.
- PERSIST-01: records hold the model name, anchor and plan, never derived predictions.
- The first event-consuming mod node: switching craft from `CoastingOrbit` to the core provider.
- TIME-04: the warp eligibility of plans.
- REGION-03: ranges.
- IMPACT-01: confirmation.
- CORE-05, CORE-09 and SOL-06: their providers.

### 8. Later providers (task spec R8)

A later provider supplies the three methods with P1 to P4. It certifies its bounds inside its supported range, reports accuracy, and is persisted as model name, parameters and anchor. Its node decides and tests warp eligibility.

- **Patched conics (CORE-05)** worked through: Kepler segments, with the hand-off at the canonical instant of `RANGE_EXIT` or `RANGE_ENTRY` against the sphere of influence of the body's trajectory. The new segment is anchored there by the CORE-02 §3 conversion at the same instant, so position and velocity are preserved. The hand-off instant is a pure function of the earlier segment and the body, so P1 and P2 hold.
- **One numerical model** worked through (restricted three-body, SOL-06, or drag, CORE-09):
  - a fixed step grid anchored at the segment start, as CORE-06 does, for P1;
  - integration in a rotating frame, if used, is internal and converted to CORE-02 frames on output;
  - `otherAcceleration` from the force model's maximum over the interval: a third body's `μ₃/d₃²` at its nearest, or drag at the densest altitude the shell allows;
  - not warp-eligible until its node tests it.

End with what is not built now: no registry, no plugin interface, no library.

### 9. Evidence

The spike's results (from `prototypes/CORE-04/README.md` after Milestone 2) in a short table, with the command that reproduces them.

### 10. Hypotheses

As a table with tester and refutation:

- **HA (CORE-07):** the current providers' failures are permanent in time (P4), and their bounds as described are conservative for their own outputs. Refuted by an instant that fails followed by one that succeeds, or by a state outside its interval's bound beyond the stated margin.
- **HB (TIME-02 and IMPACT-01):** direct pairwise searches with the shell prefilter are fast enough for the number of craft a server holds at the warp rates TIME-02 allows. Refuted by a measured schedule cost that limits warp below TIME-02's rates.
- **HC (CORE-07):** the second-order enclosure with the tidal bound finds every non-grazing crossing in independent reference cases, at a cost that does not grow with span length for well-separated objects. Refuted by a missed reference event or such growth.
- **HD (REGION-03):** region preparation needs only distance-threshold events. Refuted if REGION-03's interaction criteria need predicted quantities that no event kind here can express, in which case a kind is added.

Link HC to DR-001's hypothesis row.

### 11. Rejected alternatives

One or two sentences each:

- Keplerian elements as the interface: not defined for powered, patched or numerical paths.
- Sampling at a fixed or warp-sized step: misses short passes (S1) and costs in proportion to the span.
- Sign-change sampling with a maximum check interval, as orbital libraries do: misses pairs of roots inside the interval without bounds.
- Adopting Orekit: a large dependency with its own time and frames.
- Interval arithmetic or Taylor models: heavier than needed.
- A first-order speed bound only: S3.
- A predictor per consumer: DR-001 decision 9.
- Generic roots of `r·v` for apsides and of `Δr·Δv` for closest approach: S4.
- Gating warp on loading.
- Saving predictions.
- Admitting unguaranteed intervals into warp.

### 12. Consequences and open questions

What changes for each listed node, and the open points:

- the schedule's owner;
- the mod's migration off `CoastingOrbit`;
- ε values (CORE-07);
- bounding radii before ASSY-02 (the placeholder craft's size, VEH-02);
- whether the atmosphere events stay informational until CORE-09.


## Concrete Steps

Work in the node worktree `/Users/aarush/dev/space-mod/.claude/worktrees/CORE-04-trajectory-events-prediction` on branch `node/CORE-04-trajectory-events-prediction`. All commands run from that directory.

Compile `core` for the prototype. The Gradle way is `./gradlew :core:classes`, with the classes in `core/build/classes/java/main`. If the wrapper cannot run (it failed inside the planning sandbox while taking a lock under `~/.gradle`), compile with the JDK directly, since `core` has no dependencies:

    javac -d "$TMPDIR/core04/classes" $(find core/src/main/java -name '*.java')
    java -cp "$TMPDIR/core04/classes" prototypes/CORE-04/EventSearchSpike.java

Expected output (timings vary; counts and "agree" must match):

    S1 crossing orbits, 2 km range             6 events      7058 calls  ...  tick sampling   6  agree
    S1 closest approach (20 s window)        t = 30000.000000 s, d = 300.000 m, 156 calls
    S2 co-orbiting, 2 km range, tidal         31 events     36414 calls  ...  tick sampling  31  agree
    S2 co-orbiting, 2 km range, no tidal      31 events    356114 calls  ...  tick sampling  31  agree
    S2 closest approach (6000 s window)      t = 2772.949218 s, d = 990.962 m, 1388 calls
    S3 atmosphere top (100 km)                31 events      6719 calls  ...  tick sampling  31  agree
    S3 surface (not reached)                   0 events         2 calls  ...  tick sampling   0  agree
    S3 apsides as roots of r.v (e = 0.038)    32 events    279793 calls  ...  tick sampling  32  agree
    S4 apsides as roots of r.v (e = 1e-6)    over budget (2000000 provider calls): no result
    S4 apsides as roots of r.v (e = 0)       over budget (2000000 provider calls): no result

A full run takes a few minutes, mostly in tick sampling and the two over-budget cases.

**Milestone 1, ground check.**

1. Record the contract revision at the top of this plan.
2. Read the task spec on `main` and the files named in Context and Orientation.
3. Re-run the spike and compare with the transcript above.
4. Confirm the Surprises entries about `CoastingOrbit`, `NavigationReadout` and `CraftEntity` against the current code, since the launcher merges `main` at session start and those files may have moved.

The milestone is done when nothing in the Decision Log is contradicted. If something is, add a Decision Log entry with the evidence and adjust the plan. Commit as `CORE-04: record contract revision (M1)`.

**Milestone 2, prototype evidence.** Extend `prototypes/CORE-04/EventSearchSpike.java`, or add a second file beside it, with five cases. Keep each case's printed line in the same format.

1. **Powered arc.** A deorbit burn with `FlightPath` (for example 1,000 kg dry, 20 kN, 3,000 m/s exhaust velocity, 200 kg propellant, retrograde from a 200 km circular orbit, long enough that the path reaches the surface). Search `SURFACE_CONTACT` through the burn and the coast after it. Use `otherAcceleration` from thrust and the dry mass, and distances widened by the motion within a step. Compare with tick sampling.
2. **Cross-body pair.** A craft about Earth against the Moon from `BodyCatalog`, in Earth's frame, with range `D` of 66,000 km (roughly the Moon's sphere of influence). Use summed acceleration bounds. Place the craft on a high ellipse whose apoapsis reaches the Moon's distance (about 384,000 km), so the range is entered. Compare with sampling at 1 s, which is adequate at these distances.
3. **Partition independence.** Search S1 over one day as one span, as 24 one-hour spans, and as 1,000 spans of random lengths (fixed seed). The crossing instants must be identical.
4. **Odd offsets.** Shift S1's anchors by 1 µs and 3 µs and check that the same crossings move by exactly that.
5. **Many objects.** Fifty craft on random circular and elliptic orbits between 300 km and 2,000 km altitude (fixed seed); all pairs at a 2 km range over one day, with and without the shell prefilter. Print the total calls and time.

Write `prototypes/CORE-04/README.md`. It holds what the prototype is (evidence, not product), the command to run, the output table, the machine and JDK, and what each case shows. Commit as `CORE-04: prototype evidence (M2)`. If a case disagrees with sampling, first look for a bug like the half-width one in Surprises. If the design itself is at fault, record it under Surprises and the Decision Log and revise the design before writing the record.

**Milestone 3, the record.** Create `docs/decisions/CORE-04-trajectory-events-prediction.md` from Plan of Work, within about 300 lines. Check every numeric example against the prototype output. Commit as `CORE-04: decision record (M3)`.

**Milestone 4, links, walkthrough and candidate.**

1. In `docs/architecture.md`, link the record from §8 and from the CORE-04 entry in §14. Note there that the prediction interface and predictability rules are settled and the open items named in the record remain.
2. Add the record to §15's "Needed now" sentence if it still describes CORE-04 as future work.
3. Read the roadmap "Done when" of CORE-07, TIME-02, TIME-03, TIME-04, CORE-08, IMPACT-01, REGION-03, UI-03, DEPLOY-02 and CORE-05. Use `grep -n '^| <ID> ' docs/roadmap.md` for each; do not read the whole roadmap. For each, check that the record answers what that node needs from CORE-04, or names the open point.
4. Commit the changes. Then make an empty commit with subject `CORE-04: candidate C1`. Its message gives:
   - the contract revision;
   - where each of R1 to R10 is met (section numbers);
   - the prototype command and its result;
   - the checks run;
   - the limitations.


## Validation and Acceptance

Nothing executable changes in `core` or `mod`, so there are no product tests to run. The prototype run in Milestone 2 must print "agree" for every compared case and identical instants for the partition-independence case. Acceptance is the requester's review against R1 to R10.

The record succeeds if a reader with only that file can answer:

- What does a new physics model have to implement to be used by warp and collisions?
- Why does a warped day end in the same state as a day ticked through?
- Two craft pass within 2 km for half a second: why is that found at any warp rate, and at which instant?
- Is a seated pilot with the engine off predictable? With the engine on?
- Who builds the event schedule?

Then run:

- `git diff main --stat`, which must show changes only under `docs/` and `prototypes/CORE-04/`;
- `tools/harness/check-invariants CORE-04`, which must pass once the candidate is committed.


## Idempotence and Recovery

Every step edits documents or the prototype and can be repeated. The prototype writes nothing to the repository. If a requirement in the task spec proves wrong or impossible, raise a numbered change request in this plan, marked as proposed in the form that `docs/verification/README.md` §2 gives (affected section, problem, evidence, proposed wording), then commit and stop. The harness treats such a marker anywhere in this file as an open change request, so do not write the marker for any other purpose. A disagreement with a design choice proposed here is not a change request: decide it, and record why in the Decision Log. If it would change CORE-01's, CORE-02's or CORE-06's approved requirements, stop and report it to the requester.


## Artifacts and Notes

The spike's third run (planning, 2026-12-20; timings from one run):

    S1 crossing orbits, 2 km range             6 events      7058 calls      18.9 ms  tick sampling   6  agree
    S1 closest approach (20 s window)        t = 30000.000000 s, d = 300.000 m, 156 calls
    S2 co-orbiting, 2 km range, tidal         31 events     36414 calls      13.5 ms  tick sampling  31  agree
    S2 co-orbiting, 2 km range, no tidal      31 events    356114 calls      86.8 ms  tick sampling  31  agree
    S2 closest approach (6000 s window)      t = 2772.949218 s, d = 990.962 m, 1388 calls
    S3 atmosphere top (100 km)                31 events      6719 calls       2.2 ms  tick sampling  31  agree
    S3 surface (not reached)                   0 events         2 calls       0.0 ms  tick sampling   0  agree
    S3 apsides as roots of r.v (e = 0.038)    32 events    279793 calls      92.4 ms  tick sampling  32  agree
    S4 apsides as roots of r.v (e = 1e-6)    over budget (2000000 provider calls): no result
    S4 apsides as roots of r.v (e = 0)       over budget (2000000 provider calls): no result

The powered-flight timing probe (planning, not committed): a one-hour burn, 1,000 kg dry, 2 kN, 3,000 m/s, 500 kg propellant, from a 6,771 km circular orbit. Each line is one of three repetitions:

    64 increasing queries 1.0 ms; 40 backward bisection queries 0.5 ms; one query at burn end from scratch 0.4 ms


## Interfaces and Dependencies

No library, product type or signature is added by this node. The Java sketch in Plan of Work §2 is illustrative; CORE-07's task spec fixes the API in `core`. The prototype uses only the public `spacemod.orbit`, `spacemod.flight` and `spacemod.bodies` types and the JDK. CORE-04 depends on CORE-02. CORE-07 depends on CORE-04, and through it TIME-02 to TIME-04, CORE-08, IMPACT-01, DEPLOY-02 and CORE-05 do too.

Revision note (2026-12-20, implementation agent): recorded the contract revision, the milestones' results, the discoveries and the design changes above, so that the plan matches the record.
