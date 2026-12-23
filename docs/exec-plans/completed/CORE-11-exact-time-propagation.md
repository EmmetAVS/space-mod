# Make computed positions smooth at every microsecond

Roadmap node: CORE-11 (status in `docs/roadmap.md`). Task spec: `docs/tasks/CORE-11-exact-time-propagation.md`, which is binding where this plan differs. This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

## Purpose / Big Picture

The simulation keeps time as an integer number of microseconds. Asked where a craft or a planet is at neighbouring microseconds, it should answer with points along a smooth path. Today it sometimes does not: the points scatter. The scatter is tiny (micrometres to centimetres) but it is larger than what the next node, CORE-07 (finding events such as impacts and closest approaches), can allow, so CORE-07 is blocked and had begun to describe the scatter with exceptions.

After this change the scatter is below one stated constant everywhere a craft or body can be. You can see it by running the prototype: `prototypes/CORE-11/run.sh Cases` prints three cases that read 4,775 to 45,586 today and 8 to 26 with the change, in units where CORE-07's limit is 4,096.

## Progress

- [x] (2026-12-21) Planning: prototype built and measured (`prototypes/CORE-11/`), task spec and this plan drafted.
- [x] (2026-12-21) Planning: requester decided to fix the propagator's own loss at its source, inside this node.
- [x] (2026-12-21) Before approval: DR-002 and CORE-11's "Done when" amended on `main` (`c898ff4`); spec checked against them; held-out rerun added.
- [x] (2026-12-21) Milestone 1: unchanged results' bits recorded from the old engine (`UnchangedSpansTest`), then `RESTART_RATIO` = 0.25.
- [x] (2026-12-21) Milestone 2: split-time propagation and `ExactPropagation`.
- [x] (2026-12-21) Milestone 3: `BodyCatalog`, `FlightPath` and `BurnIntegrator` use it.
- [x] (2026-12-21) Milestone 4: `HopCoast`; the mod's `CoastingOrbit` delegates to it.
- [x] (2026-12-21) Milestone 5: smoothness sweeps, benchmark, documentation, candidate C1.
- [x] (2026-12-22) Candidate C2: verification report R001 failed C1 on R7 only (a leftover "not yet set" sentence in `docs/orbit-engine.md`); removed it and added `DocumentationTest`.

## Surprises & Discoveries

All "readings" below are in units of `2^-53 × distance from the central body`. The "second difference" reading is `|p(t+1) − 2p(t) + p(t−1)|` over three neighbouring microseconds; the true path contributes about 0.01 to it, so the rest is noise. CORE-07 allows at most 4,096.

- Observation: there are two separate losses, and fixing either alone leaves cases over the limit. The first, described by DR-002, is that `(t1 − t0) / 1e6` cannot hold every microsecond. The second is inside `KeplerPropagator`: when a span starts far out and ends close to the body, the sums `r = f·r₀ + g·v₀` cancel and the solved time is coarse.
  Evidence, a return from lunar distance to a perigee 200 km up (spec case A): as on `main` 5,025; remainder only 4,788; restart trigger only 871; both 6.

- Observation: the second loss is large for ordinary orbits and DR-002's probes missed it, because they sampled random instants on day 29 and not the approach to periapsis from a far anchor.
  Evidence: the worst found on `main` was about 78,000 for a hyperbola with periapsis 1 to 1.5 body radii anchored 100 to 1,000 periapsis distances out; an elliptic orbit about Earth with periapsis 1.0 to 1.5 radii anchored 10 to 100 periapsis distances out read 6,922.

- Observation: the engine already has the cure. It restarts the computation from periapsis, where nothing cancels, but only when the span ends at less than 1/1000 of its starting distance (`RESTART_RATIO`) or passes a periapsis with cancellation above 64. An approach that has not yet reached periapsis matched neither.
  Evidence with the trigger at 1/4: lunar return at most 61 at every instant; worst over 7.8 million samples at least half a radius out, including near-radial falls, 1,025 for the second difference and 510 for CORE-07's bound; ten-times-larger orbit sweep 1,062; dense scan of 4,558 points where the restart begins, worst 139.

- Observation: close to the centre the limit cannot be met, so the claim starts at half a body radius.
  Evidence: at 0.01 radius (64 km from the Earth's centre) even circular orbits read about 13,000, and at 0.001 radius millions.

- Observation: the burn integrator also needs the remainder. Within CORE-06's 6-hour range it passes either way, but long low-thrust burns do not.
  Evidence: 9,000 samples of burns from 6 hours to 30 days: worst 4,078 without the remainder, 2.0 with it.

- Observation: a coast after the tank runs dry has a duration that is not a whole number of microseconds (the exhaustion instant is a `double`), so the two-part duration must be carried through that subtraction.

- Observation: the change of trigger moves results very little where the game is, and more for extreme orbits.
  Evidence (`run.sh Diff`, `run.sh Diff2`): about Earth and Moon within 1,000,000 km, about 1 % of spans change, by at most 8.4 µm (1.7 µm at a whole hop). With periapsis at least half a radius anywhere in CORE-01's range the worst move is 3 mm, at 250 million km from the Sun, inside CORE-01's limit of about 12 mm there. Deeply ill-conditioned orbits (periapsis of millionths of a radius, hundreds of millions of revolutions) move by up to 0.3 m, where CORE-01's conditioning allowance is larger still. No span newly failed in 1.5 million.

- Observation: everything else passed on the prototype: bodies from the epoch to `Long.MAX_VALUE` µs (at most 50), hop boundaries (108), burns within 6 hours with fixed and turning thrust (70), the tank running dry (42), the microseconds round burn starts and ends (34), relative positions between a lunar and an Earth craft (39).

- Observation: with the full prototype, 481 of 482 `core` tests pass. The failure is `DeterminismTest`'s fingerprint. `CoastingTest` and `FlightPredictionTest` still pass only because the correction rounds away at their short durations; they assert the superseded rule and must be rewritten anyway.

## Decision Log

- Decision: change `KeplerPropagator`'s restart trigger (`RESTART_RATIO` from 1e-3 to 0.25) in this node, although DR-002 first decided the propagator would not change (it has since been amended).
  Rationale: it is the source of the second loss; a wrapper cannot reach it cleanly. The alternative of narrowing the claim leaves a lunar return over CORE-07's limit and keeps an exception in CORE-07.
  Date/Author: 2026-12-21, requester, on the planner's recommendation.

- Decision: not a wrapper that restarts from periapsis itself.
  Rationale: the two routes differ by up to about 2,600 units, so switching between them by time makes a jump; choosing the route per anchor breaks bit-identical hop states; and it duplicates the propagator's periapsis code.
  Date/Author: 2026-12-21, planner.

- Decision: CORE-01's held-out set is rerun, by CORE-11's verification agent.
  Rationale: this node changes the one component verified with held-out cases. That agent already evaluates the candidate. It must run on Claude Code, because the OpenCode backend limits a verifier to its own node's snapshots (`tools/harness/backends.py`).
  Date/Author: 2026-12-21, requester (the rerun); planner (who runs it).

- Decision: 1/4 rather than 1/8.
  Rationale: on the same sweep the worst reading at 1/8 was 1,423 and the jump where the restart begins 598; at 1/4 they were 991 and 139. The cost difference is about 1.5 % on the envelope cases. The implementer may tune it; the spec only fixes that results ending at 0.3 of the starting distance or more are unchanged.
  Date/Author: 2026-12-21, planner.

- Decision: the stated constant K is 2,048.
  Rationale: twice the worst sampled reading (1,062) and half of CORE-07's cap. It comes from samples, not a proof; the ranges sampled are those listed under Surprises. The roadmap session found at most 1,014 in about 20 million further samples with other seeds and steeper falls (DR-002's amendment).
  Date/Author: 2026-12-21, planner.

- Decision: the claim is made per instant (distance at least half a radius), not per orbit (periapsis height).
  Rationale: CORE-07 must find surface contact on falling trajectories, whose periapsis is deep inside the body. The sweep confirms no periapsis condition is needed.
  Date/Author: 2026-12-21, planner.

- Decision: package `spacemod.motion`.
  Rationale: `spacemod.coast` already belongs to the mod, and the mod cannot share a package name with the embedded `core` jar.
  Date/Author: 2026-12-21, planner.

- Decision: the split and correction are a public class in `spacemod.orbit` (`MicrosecondPropagation`), and `spacemod.motion.ExactPropagation` delegates to it; Milestone 2 had put them in `motion`.
  Rationale: CORE-06 R1 and BODY-01 limit `spacemod.flight` and `spacemod.bodies` to `spacemod.orbit` and the JDK, and CORE-11 supersedes neither.
  Date/Author: 2026-12-21, implementer.

- Decision: `DeterminismTest.FINGERPRINT` replaced.
  Rationale: the intended trigger change alters 2 of the 2,000 envelope results, by at most 26 µm.
  Date/Author: 2026-12-21, implementer.

## Outcomes & Retrospective

Planning: the roadmap's claim "CORE-01's code unchanged" did not survive measurement. Sampling random instants had hidden a whole family of failures; targeted sampling near periapsis from far anchors found it. Implementation and verification should both sample that family deliberately.

Implementation (2026-12-21): every milestone went as planned. Compared with the engine on `main` over 3,000,000 random spans, 4,729 results changed, none that ends at 0.3 of its starting distance or more, and no guaranteed success became a failure; the largest move of a guaranteed result was 0.19 m, about the Sun with a periapsis far inside it. The smoothness sweep's worst readings were 725 for the second difference and 341 for the bound, against 2,048. The `envelope` benchmark costs 0.6 % more than on the old trigger, but both read about 470 ns here against the baseline of 345.9 ns, leaving little room under the 518.8 ns limit; that gap is not from this node's change.

## Before approval

Done. A roadmap session amended CORE-11's "Done when" in `docs/roadmap.md` and added an amendment to `docs/decisions/DR-002-exact-time-propagation.md` on `main` (commit `c898ff4`). Both now allow the propagator change with the 0.3 limit on changed results and claim smoothness at distances of at least half a body radius, and the task spec was checked against them. The requester also decided that CORE-01's held-out set is rerun; spec acceptance criterion 3 says who runs it. Nothing further is needed before `space-agent CORE-11 approve`.

## Context and Orientation

The repository has two Gradle projects. `core` is plain Java 21 with no game code; `mod` is the Minecraft (NeoForge) mod and embeds `core`. A "state" is a position and velocity (`spacemod.orbit.StateVector`). "Universe time" is a `long` count of microseconds since the world was created. A "span" is the duration one propagation covers. "Periapsis" is the point of an orbit closest to the body; an "anchor" is a stored state at a known instant from which others are computed. A "hop" is 30 days: an orbiting craft's anchor only ever moves forward by whole hops, so that states are the same bit for bit however often they were asked for.

`core/src/main/java/spacemod/orbit/KeplerPropagator.java` (node CORE-01, the most strictly verified component) computes the state after a duration given in seconds as a `double`, about one body at the origin. It returns `PropagationResult.Success(state, elapsedTime, diagnostics)` or `Failure`. It first solves for the end state with the f and g coefficients ("first leg"); then, if `rfNorm < RESTART_RATIO * r0` or the sums cancel by more than `restartCancellation` while passing periapsis, it recomputes from periapsis ("second leg") and keeps that result if it succeeds. `RESTART_RATIO` is a private constant near the top of the file, now `1e-3`.

`core/src/main/java/spacemod/bodies/BodyCatalog.java`, method `state(id, t)`, propagates each body from its state at time 0 with `(t − EPOCH_UT) / 1e6`. Its class comment says accuracy is promised only for 30 days; reword it to say the states are smooth at every representable time and claim no agreement with real bodies.

`core/src/main/java/spacemod/flight/FlightPath.java` computes powered flight. It cuts time at every burn start and end ("boundaries"). `evaluate(i, time)` computes `elapsed` as a double, coasts with `coast(...)` (which calls `KeplerPropagator`, or moves in a straight line when `mu == 0`), or runs `BurnIntegrator.at(powered)`; if the tank ran dry part-way, it coasts from the sample for `elapsed − powered`. `core/src/main/java/spacemod/flight/BurnIntegrator.java` steps a numerical integration on a fixed grid and answers a query with one partial step, `step((seconds - time) - timeLow)`.

`mod/src/main/java/spacemod/coast/CoastingOrbit.java` holds an orbiting craft's anchor. `hopTowards(t)` repeatedly propagates by `HOP_MICROS` while `t − anchor.t > HOP_MICROS`; `stateAt(t)` then propagates the rest; `advanceTo(now)` moves the anchor. A failing hop leaves the anchor where it was.

## Plan of Work

Milestone 1, the propagator. Before changing anything, add a test that fixes today's results where they must not change: in `core/src/test/java/spacemod/orbit/`, propagate a seeded set of a few thousand spans (ellipses, near-parabolas, hyperbolas, about the three bodies) with the unchanged engine, keep only those that succeed with final distance at least `0.3 |r₀|`, and commit a SHA-256 fingerprint of every field of their results, in the style of `DeterminismTest`. Then set `RESTART_RATIO` to `0.25` and update its comment and the D24 text in the neighbouring block comment. The new test must still pass. `DeterminismTest.FINGERPRINT` will fail; replace it with the new value and note in this Decision Log how many envelope cases changed and by how much.

Milestone 2, the new function. Create `core/src/main/java/spacemod/motion/ExactPropagation.java`. Split the integer duration into `hi + lo` seconds: for `|micros| ≤ 2^53`, `hi = micros / 1e6` and `lo = Math.fma(-hi, 1e6, micros) / 1e6` (the fused multiply-add gives the division's exact remainder); beyond that, take `whole = micros / 1_000_000` and `f = (micros % 1_000_000) / 1e6` in `long` arithmetic, `hi = whole + f`, `lo = f − (hi − whole)`. Call `KeplerPropagator` with `hi`. If `lo` is zero or the call failed, return its result untouched (this preserves bits, including negative zeros). Otherwise return the same diagnostics and `elapsedTime` with the state corrected to first order: `r + v·lo` and `v + a·lo`, `a = −μ r / |r|³`, using `Math.fma` per component. The terms left out are of order `lo²`, below a nanometre even at the end of universe time. Also give the class a public method taking `(state, mu, seconds, remainder)`, which `FlightPath` needs after exhaustion.

Milestone 3, the callers. In `BodyCatalog.state`, pass the integer duration to `ExactPropagation`. In `FlightPath`, make `coast(...)` take the two-part duration; for `mu == 0` add `v·lo` with a second `fma`, skipping it when `lo` is zero. For the coast after exhaustion the duration is `exact(t − b) − secondsToEmpty`: subtract `secondsToEmpty` from `hi`, recover the rounding error of that subtraction (the "two-difference" sequence in `prototypes/CORE-11/core.patch`) and add it to `lo`. In `BurnIntegrator`, add `at(seconds, remainder)` and use `step(((seconds - time) - timeLow) + remainder)` for the partial step; pass the remainder only when the engine is still firing at the queried instant. Grid nodes and propellant are untouched, so propellant values keep their bits. Rewrite the bit-equality assertions in `core/src/test/java/spacemod/flight/CoastingTest.java` against `ExactPropagation`, and use it in `FlightPredictionTest.aBurnThatRunsDryCoastsOn`. Include a long-duration instant in each so that the old rule would fail.

Milestone 4, one hop rule. Create `spacemod/motion/HopCoast.java` and `CoastResult.java` as in "Interfaces". `reanchor` is today's `hopTowards` loop, accumulating `accuracyGuaranteed`; `stateAt` calls it and propagates the rest. In `CoastingOrbit`, delete its propagator field, loop and `propagate` method, map `CoastResult` to its existing `At` and `Failed`, and keep `HOP_MICROS` as an alias of `HopCoast.HOP_MICROS`. `advanceTo` moves the anchor only when `reanchor` succeeds with a different instant. Update `OrbitGameTests.orbitPlacedByStateAndReplaced` to compare with `ExactPropagation`.

Milestone 5, evidence. Add `core/src/test/java/spacemod/motion/SmoothnessTest.java` covering every row of the spec's R3 table with seeded samples, the three reference cases, and dense windows at the places listed in acceptance criterion 2. Sample far-anchored approaches to periapsis deliberately (`prototypes/CORE-11/probe/Infall.java` shows how to find the periapsis instant by bisection). Keep the default run to a few seconds and tag large sweeps `slow`. Run the benchmark. Update `docs/orbit-engine.md`: in "Performance", replace the sentences saying B is not set with B = 345.9 ns and limit 518.8 ns, measured by the requester on 2026-12-21 as two runs of `-f 5 -wi 5 -i 10 -prof gc` (`envelope` means 345.857 ± 1.950 and 341.194 ± 0.601 ns, propagator code last changed in `a4b01cd`, machine load and time between runs not recorded); in "Method", change the D24 bullet to the new trigger; add a short section on exact-time propagation. Update the "Coasting" bullet in `docs/powered-flight.md`. Then commit the candidate.

## Concrete Steps

Run everything from the worktree root. To reproduce the planning figures (the script builds in a temporary folder from the planning base commit and changes nothing in the repository):

    prototypes/CORE-11/run.sh Cases
    prototypes/CORE-11/run.sh Fall

After each milestone:

    ./gradlew :core:check
    ./gradlew build

For the game tests and the benchmark:

    ./gradlew :mod:runGameTestServer
    ./gradlew :core:jmhJar
    java -jar core/build/libs/core-jmh.jar -prof gc

Expected: all tests pass, except `DeterminismTest` between setting the new trigger and updating its fingerprint. The benchmark's `envelope` average time should be at most 518.8 ns on an idle reference machine; if the machine is not idle, say so in the candidate message rather than reporting a pass.

Commit after each milestone with a message starting `CORE-11:`. The candidate commit is `CORE-11: candidate C1`, and its message states the contract revision (`git log -1 --format=%H main --` followed by the spec and its contract documents), the commands and results, the worst measured reading per case family, decisions and limitations.

## Validation and Acceptance

The spec's requirements R2 to R7 are the acceptance. In short: the three reference cases read at most 2,048 (they read thousands before the change); every row of the R3 table stays at most 2,048 for both the second difference and CORE-07's bound; results ending at 0.3 of the starting distance or more are bit-identical to the old propagator; `CoastingOrbit` equals `HopCoast` bit for bit; all `core`, `mod` and game tests pass; the benchmark is within the limit. If any case reads above 2,048, stop and report: do not raise the constant and do not exclude the case, since CORE-07 must not rely on a partial fix.

## Idempotence and Recovery

All steps are ordinary source edits and test runs and can be repeated. The one ordering that matters is Milestone 1: the unchanged-results fingerprint must be generated before `RESTART_RATIO` changes. If it was not, check out the old constant temporarily, generate it, and restore. No saved-world format changes.

## Artifacts and Notes

Reference case output from the prototype (`run.sh Cases`), lunar return:

    trigger 0.001 remainder false J=5025
    trigger 0.001 remainder true  J=4788
    trigger 0.250 remainder false J=871
    trigger 0.250 remainder true  J=6

For CORE-07's planner, after this node is done: the constant is 2,048 (worst sampled 1,062); it holds at instants at least half a radius from the body, and DR-002's amendment requires CORE-07's new change request to say what the providers and the search do on paths that go closer (returning "no bound" there is one candidate); use `HopCoast.reanchor` followed by `ExactPropagation.propagate` to obtain both a state and its diagnostics; and DR-002's list of follow-up changes otherwise stands.

## Interfaces and Dependencies

In package `spacemod.motion` of `core` (no new dependencies):

    public final class ExactPropagation {
        public static PropagationResult propagate(StateVector state, double mu, long micros);
        public static PropagationResult propagate(StateVector state, double mu, double seconds, double remainder);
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

The four-argument `propagate` is not part of the contract; its `remainder` is at most about a unit in the last place of `seconds`.

## Revision notes

2026-12-21: first version, written after prototyping. It includes the propagator change the requester chose.

2026-12-21: marked "Before approval" done after the roadmap and DR-002 were amended (`c898ff4`); recorded the requester's decision to rerun CORE-01's held-out set; the spec gained the two "Contract documents" lines under "Supersedes", a tighter R4 and the derivation of K.
