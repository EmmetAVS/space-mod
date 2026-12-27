# Plan manoeuvres and transfers about one central body

Roadmap node: CORE-08 (status in `docs/roadmap.md`). Task spec: `docs/tasks/CORE-08-manoeuvre-planning.md`, which is binding where this plan differs; R1 to R12 below refer to it. This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

Contract revision: set by the requester's approval. Before each candidate, read it with `git log -1 --format=%H main -- <the spec and the contract documents it lists>` and record it here and in the candidate's message.

## Purpose / Big Picture

Today `core` can say where a craft will be if it fires its engine in a given way. Nothing can say how to fire it to get somewhere. After this change, code can ask: "at this instant I want to go 50 m/s faster: when do I start the engine, which way do I point it, and where will I be?", "how do I raise my orbit to 420 km?", and "when is it cheap to leave for that other craft, and which two burns take me there?". The map view (UI-03), planned burns under time warp (TIME-04) and lunar transfers (CORE-15) build on it.

The result can be seen in tests. A craft in a 400 km orbit asks for a rendezvous with one 20 km higher and 10° ahead. It gets a departure costing 11.3 m/s and two burns of about a third of a second. Flown through the same `FlightPath` that flies real craft, it ends less than a millimetre from the target, moving with it.

## Progress

- [x] (2026-12-26) Planning: method prototyped and measured (`prototypes/CORE-08/`), task spec and this plan drafted.
- [ ] Milestone 1: nodes, burns and plans.
- [ ] Milestone 2: Lambert's problem and the Hohmann transfer.
- [ ] Milestone 3: rendezvous and departure windows.
- [ ] Milestone 4: search to arrival, cost, documentation, full build, candidate C1.
- [ ] Independent verification.

## Surprises & Discoveries

- Observation (planning): one burn can put the craft on exactly the path of an instantaneous manoeuvre. Position and velocity at the end are six conditions, and a `Burn` has six useful unknowns: start, throttle, two for direction, two for turn rate.
  Evidence: all of about 25,000 random burns covering up to 0.5 rad were found, ending within 7 mm and 6e-6 m/s of the path.
- Observation (planning): a burn starts on a whole microsecond, so it leaves up to `|Δv| × 0.5 µs` in position. That changes the period slightly and grows with every orbit.
  Evidence: 27 cm within 20 orbits. 135 of 1,500 tiny second burns could then not be found. With the final velocity chosen for the right period the worst was 4 mm, and none in range failed.
- Observation (planning): the cost of a rendezvous has many narrow local minima, and the lowest often lies against the lowest permitted distance, where neighbouring grid points are forbidden.
  Evidence: with 14 starting points for each part, 10 of 2,000 parts were over 1 % dearer than a finer grid; with 40 spread out, 3 of 750 were 0.1 % to 12 % dearer; with 120, 1 of 5,000 was over 0.1 % (0.32 %).
- Observation (planning): Izzo's iteration misses the root for zero turns when the two directions almost coincide (`1 − λ` below about `1e-5`), although there always is one.
  Evidence: `prototypes/CORE-08/run.sh Reference`; 4 of 100,000 transfers with angles of 0.01° to 5°.

## Decision Log

- Decision: a burn aims at the intended path itself, not at a change from the craft's actual state.
  Rationale: each burn then removes what the one before left over, so errors do not add up and no correction burns are needed. The usual simple rule, a burn centred on the node in a fixed direction, misses by kilometres for long burns.
  Date/Author: 2026-12-26, planner.
- Decision: the direction turns at a constant rate, using `Burn.angularVelocity` as it is. No new steering law in CORE-06.
  Rationale: it provides exactly the two missing unknowns.
  Date/Author: 2026-12-26, planner.
- Decision: the throttle is slightly below 1 (between 0.998 and 1).
  Rationale: burns last whole microseconds. The throttle takes up the rest, and leaves the solver room on both sides.
  Date/Author: 2026-12-26, planner.
- Decision: Newton's method on `FlightPath`, with derivatives by finite differences.
  Rationale: the plan is found with the function that flies it, so prediction and flight cannot differ. It costs about 50 path evaluations, 2 to 5 ms. Closed-form guidance formulas would be faster and less accurate.
  Date/Author: 2026-12-26, planner.
- Decision: rendezvous allows several whole turns.
  Rationale: two players in the same orbit at different places is the commonest case in the game. At 400 km, catching up in one lap costs 72 m/s from 5° behind the target and 1,026 m/s from 90° ahead of it; over 7 and 11 laps it costs 10 and 114 m/s. The placeholder craft has about 550.
  Date/Author: 2026-12-26, planner.
- Decision: departure windows are the cheapest transfer in each equal part of a time range.
  Rationale: it is what a map view draws, it works for any pair of orbits, and it can be tested against a grid. A list of local minima was considered and rejected: when several departures cost the same, rounding would decide the list.
  Date/Author: 2026-12-26, planner.
- Decision: a rendezvous takes an offset from the target.
  Rationale: meeting another craft at distance zero is a collision once IMPACT-01 exists.
  Date/Author: 2026-12-26, planner.
- Decision: the search uses instantaneous manoeuvres; burns are fitted only when the caller plans one of its transfers.
  Rationale: fitting every candidate would cost thousands of times more. Within the promised range, burns use at most about 1.5 % more than the search says.
  Date/Author: 2026-12-26, planner.

## Outcomes & Retrospective

To be written at completion. Record the tiers used, the number of candidates and the requester's interventions.

## Context and Orientation

The repository has two Gradle projects. `core` is plain Java 21 without Minecraft classes; `mod` is the game mod and is not touched here. All new code goes in `core/src/main/java/spacemod/plan/` and its tests in `core/src/test/java/spacemod/plan/`. The compiler runs with `-Xlint:all -Werror`, so a warning fails the build.

Terms. `μ` is a body's gravitational parameter: its pull at distance `r` is `μ/r²`. To *coast* is to move under gravity alone. *Δv* is a change of velocity. A *node* is an instant and a Δv, treated as if the change were instantaneous. The *intended path* is the motion if all nodes really were instantaneous. *Prograde* is the direction of motion; *normal* is perpendicular to the orbit. *Periapsis* is the lowest point of an orbit. *Lambert's problem* asks for the orbit between two given points in a given time. A *Hohmann transfer* is the half-ellipse between two circular orbits. The *rocket equation* says that a mass `m` needs propellant `m (1 − exp(−Δv/v_e))` for a Δv, `v_e` being the exhaust velocity.

Existing classes used, all under `core/src/main/java/spacemod/`:

- `orbit/Vector3.java`, `orbit/StateVector.java`: a vector; a position and velocity.
- `motion/Coast.java`: `Coast.of(anchor, mu).at(t)` is the state of a coast at any instant, before or after its anchor. It returns `CoastResult.Success` (with `accuracyGuaranteed`) or `Failure`, and never throws. It costs up to 1 µs.
- `flight/FlightPath.java`: `new FlightPath(mu, propulsion, anchor, burns).at(t)` is the state of a craft that burns. `flight/Burn.java` is one burn: start and end in whole microseconds, throttle in (0, 1], a unit direction and an angular velocity at which the direction turns. `flight/Propulsion.java` is dry mass, thrust and exhaust velocity.
- `trajectory/Trajectory.java`: any object's motion. `at(t)` gives a state naming its central body, or a failure. `trajectory/PoweredTrajectory.java` wraps a `FlightPath` as one.
- `bodies/BodyCatalog.java`: the Sun, the Earth and the Moon with `μ` and radius.
- `orbit/PreparedCoast.java` is internal to `core`; it gives the eccentricity and periapsis distance of a coast.

The prototype in `prototypes/CORE-08/` is a working version of every algorithm below, with its results in `README.md` there. It is not product code: rewrite it with the repository's care for names, comments and errors, and keep its numerical details, each of which is there for a measured reason.

## Plan of Work

### Milestone 1: nodes, burns and plans

At the end of this milestone a list of nodes becomes a list of burns and a predicted trajectory. Write the records `Craft`, `ManoeuvreNode`, `PlannedBurn`, `ManoeuvrePlan`, the enum `PlanFailure`, the sealed interface `PlanResult`, the package-private class `BurnFitter` and the class `ManoeuvrePlanner`.

`ManoeuvreNode` holds Δv in node axes. `inertial(before)` returns `P x + N y + R z` with `P = v/|v|`, `N = (r × v)/|r × v|`, `R = P × N`. `between(time, before, after)` takes dot products of `after − v` with the same axes.

`ManoeuvrePlanner.plan` keeps two states as it walks the nodes. One is the intended arc, a `Coast`, which starts at the craft's state. The other is the actual `FlightState` at the end of the last burn, taken from a `FlightPath`. For each node, take the intended state just before it, add the Δv, and make the next intended arc from the result. Skip nodes below 0.001 m/s. Check R5's first three reasons in order, then call the fitter with the actual state, the new intended arc and the inertial Δv. Finally build one `PoweredTrajectory` from the craft's state with all burns, and take every `predicted` state and propellant from it, so that they are bit-identical with it. Check R3's limits there and return `NO_BURN_FOUND` if one is not met. Never return a `Success` that has not been checked.

`BurnFitter` finds the burn, as `BurnFit.java` in the prototype does:

1. Axes: `u = Δv/|Δv|` and two unit vectors `e1`, `e2` perpendicular to it. The unknowns are the start, the throttle, the direction `u + α e1 + β e2` (normalised) and the turn rate `ω₁ e1 + ω₂ e2`.
2. First guess. The full-throttle time is `T = (m₀ − m₁)/ṁ`, with `m₁ = m₀ exp(−Δv/v_e)`. From rest in empty space the burn would cover `D = v_e (T − (m₁/ṁ) ln(m₀/m₁))`. Start `T − D/Δv` before the node, so that the craft ends where an instantaneous change would have put it. The duration is `T × 1.0002` rounded up, plus 1 µs.
3. Newton's method. The six residuals are position and velocity at the end of the burn less those of the intended arc at that instant. Divide the position residuals by the duration, so that all have the same size, and scale the unknowns likewise. Take derivatives by finite differences: `duration/1000` (at least 1 µs) for the start, `1e-4` for the others in scaled units. Limit each step to 0.5 in scaled units (0.3 for the start). Stop when a step no longer halves the residual, and keep the best point.
4. The throttle may pass 1 while solving. `Burn` refuses that, so solve with an engine of 1.5 times the thrust and divide the throttle by 1.5. If the result is above 1 or below 0.998, change the duration in proportion and solve again, at most 8 times.
5. Round the start to a whole microsecond and settle: leave the position error `δr` that this causes, and correct throttle and direction so that the velocity differs from the intended one by `−(μ/r³)(r·δr)/v² · v`. The craft then has the intended orbital energy, and so the intended period, and the error does not grow. Six rounds of direct correction suffice.
6. For burns shorter than 0.1 s, use a fixed duration without turning, and correct only throttle and direction for the velocity. Such burns are too short to move the craft.

Give up, with a failure, when an evaluation has no state, the matrix is singular or the rounds run out. Every loop has a fixed bound, which keeps R10's 30 s.

Tests: `ManoeuvreNodeTest` (axes on a circular orbit, round trip, no axes); `ManoeuvrePlannerTest` (R2's structure, bit-identity of `predicted`, skipped nodes, each failure reason, argument errors); `BurnAccuracyTest` (a fixed-seed sweep over R4's range on three bodies, at least 2,000 burns, every one a success within R3 and within the propellant and timing rules); `BurnChainTest` (tiny burns up to 20 orbits after large ones, and five-node plans).

Acceptance: `./gradlew :core:test --tests 'spacemod.plan.*'` passes, and `BurnChainTest` fails if step 5 is removed.

### Milestone 2: Lambert's problem and the Hohmann transfer

`Lambert.solve` follows Izzo's method as in the prototype's `Lambert.java`: with chord `c` and `s = (|from| + |to| + c)/2`, the orbit is described by `λ = ±√(1 − c/s)` and one unknown `x`; the travel time as a function of `x` is solved by Householder's iteration from Izzo's first guesses, and the velocities follow in closed form. Details to keep: Battin's series for the time near `x = 1` (a parabola), without which the formula divides zero by zero; the plane from `normal` when the directions are opposite; for one or more turns, the shortest possible time by Halley's method, and no solution below it.

Two things to add. For zero turns the time falls steadily as `x` grows from −1, so when the iteration fails, find the root between bounds by bisection. When the directions almost coincide, compute `1 − λ²` as `c/s` directly instead of from `λ`, or digits are lost. Return solutions in increasing order of departure speed, and drop any that are not finite.

`TransferPlanner.hohmann` is R7's formulas. Compute the second node from the propagated state at arrival, not from the ideal one, so that rounding of the arrival instant does not matter.

Tests: `LambertTest` with the spec's cases L1 to L6 and fixed-seed sweeps over R6's range, flying each solution with `Coast`; angles down to 0.01°, 20 turns and near-parabolic transfers; the count of solutions either side of the shortest time. `HohmannTest` with H1 and H2, inward, outward, equal radius, and from an ellipse.

Acceptance: the new tests pass. L1 agrees with the published example to its printed digits when that example's `μ` is used.

### Milestone 3: rendezvous and departure windows

`TransferPlanner.rendezvous` searches departure and arrival instants. The prototype's `Search.java` shows it. For each number of turns, and each of the two solutions with one turn or more:

1. Make a grid of departures over the request, and one of arrivals up to `latest + longestFlight`. Steps are 1/36 of the period scale `2π√(r³/μ)` at the current distance, so that they are finer where motion is faster. For arrivals use the finer of the craft's grid and the target's. Compute the states once for each instant. The point aimed at is the target's state plus the offset. Mark an arrival impossible where the target has no state or names another body.
2. For each pair in range, the cost is the sum of both changes of velocity, or infinite without a solution or below the lowest distance. The lowest distance of the arc is its periapsis if it passes it, else the nearer end. The arc passes periapsis if it includes a whole turn, or starts inward and ends outward, or starts and ends both inward or both outward with more than half a turn.
3. For each part, order the grid points by cost, counting local minima of the grid at half their cost so that they come first. Take the best 120 as starting points, skipping any within two steps of one already taken for the same number of turns and solution.
4. Improve each with the Nelder–Mead simplex method in departure and arrival, three rounds with steps shrinking by 8, departures held inside the part. Keep the cheapest for the part.
5. Build the transfer at whole microseconds. Take the second node from the propagated state at arrival, and check R8's items 1 to 5 before returning it.

Do not keep costs for all numbers of turns at once, as the prototype does: at the limit of the range that is about 1 GB. Work through one number of turns at a time and keep only the best few hundred points for each part. Outside the search range, enlarge the grid steps so that at most about 50 million pairs are evaluated; that keeps the 60 s limit.

Tests: `RendezvousTest` with W1 to W3; items 1 to 5 on every transfer of a fixed-seed set; cheapness against a grid three times as fine, on about 30 random requests in the ordinary tests and several hundred in a test tagged `slow`; targets that burn, fail, start late or name another body; an offset; a target written in the test that offers no `bound`.

Acceptance: the new tests pass and W1 finds a transfer of about 11.31 m/s.

### Milestone 4: search to arrival, cost, documentation, candidate

`ArrivalTest` takes transfers of the search and of `hohmann` through `plan` and `FlightPath` and checks R9 for all the cases that the spec's acceptance item 7 lists. `PlanCostTest` checks R10, with a request at the limit of the search range.

Write `docs/manoeuvre-planning.md` (R12) and link it from the "One prediction and event mechanism" item of `docs/architecture.md`. Run everything, then commit `CORE-08: candidate C1` with the contract revision, commands, results, significant decisions and limitations in the message.

## Concrete Steps

All commands run in the node's worktree, `.claude/worktrees/CORE-08-manoeuvre-planning`. Gradle finds JDK 21 itself or through `JAVA_HOME`; on the development machine that is `/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home`.

    ./gradlew :core:test --tests 'spacemod.plan.*'     # while working
    ./gradlew :core:check                              # after each milestone
    ./gradlew :core:slowTest                           # Milestones 3 and 4
    ./gradlew build                                    # before the candidate

To see the methods at work before writing anything:

    prototypes/CORE-08/run.sh Rendezvous
    prototypes/CORE-08/run.sh Windows 36

The first prints one line for each trip, such as:

    LEO 400->420: 11.3 m/s (5.7 + 5.7), flown 11.3; burns 0.34 s, 0.34 s; at the end and 90 min later: 9.94e-07 m 4.37e-12 m/s; ...

Keep ordinary tests short: the whole `spacemod.plan` package should add well under a minute. Sweeps can use parallel streams, since everything under test is thread-safe.

## Validation and Acceptance

The work is complete when `./gradlew build` passes with the new tests, and the candidate's message reports: the worst position and velocity of the burn sweep against R3's limits; the worst miss of the Lambert sweep; the greatest excess cost in the random search test; distance from the target at the end of W1, W2 and W3; and R10's times with the machine named. Acceptance then needs a passing final report from the independent verifier (level V1).

If a requirement of the spec proves wrong or impossible, record `CR-<n> (proposed)` in this file with the evidence, and stop the work that depends on it.

## Idempotence and Recovery

All changes are new files, apart from one link in `docs/architecture.md`, so every step can be repeated and any milestone undone by reverting its commit. Commit after each milestone with a message starting `CORE-08:`.

## Artifacts and Notes

Margins measured by the prototype, for comparison with the product:

    burns up to 0.5 rad   7 mm, 6e-6 m/s        limit 0.1 m, 2e-5 m/s
    extra propellant      1.5 % of delta-v      limit 3 %
    Lambert miss          2.3e-9 of distance    limit 1e-8
    part of a search      0.32 % dearer         limit 5 % + 1 m/s
    search at the limit   6.5 s                 limit 30 s

The velocity limit has the least room (3.5 times). The worst cases are slow points of elongated orbits, where step 5 deliberately leaves a few 1e-6 m/s.

## Interfaces and Dependencies

No new library. The public types and signatures in `spacemod.plan` are those of the spec's "Public API". `BurnFitter` and the search's helpers stay package-private. The package uses `spacemod.orbit`, `spacemod.motion`, `spacemod.flight`, `spacemod.trajectory`, `spacemod.frames` and `spacemod.bodies`, and none of those may come to depend on it.

---

2026-12-26: first version, written at planning.
