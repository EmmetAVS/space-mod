# Plan manoeuvres and transfers about one central body

Roadmap node: CORE-08 (status in `docs/roadmap.md`). Task spec: `docs/tasks/CORE-08-manoeuvre-planning.md`, which is binding where this plan differs; R1 to R12 below refer to it. This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

Contract revision: set by the requester's approval. Before each candidate, read it with `git log -1 --format=%H main -- <the spec and the contract documents it lists>` and record it here and in the candidate's message.

Contract revision for candidate C1: `53acc16a3e88622236fa33da3efa37d7872a82f3`.

Contract revision for candidate C3: `c6421e66c74fcfd2d2b654425d308590196caf9c`.

Contract revision for candidate C4: `c6421e66c74fcfd2d2b654425d308590196caf9c`.

Contract revision for candidate C5: `c6421e66c74fcfd2d2b654425d308590196caf9c`. `main` has since moved it to `caaac3238a5d1b4230dd616819a9efb0e29a0dde` (only a header of CORE-14 that points to CORE-17); the implementer's sandbox refused the merge, which writes `docs/tasks/` and `docs/verification/`, so the next launch must merge it.

Contract revision for candidate C6: `c6421e66c74fcfd2d2b654425d308590196caf9c`, as for C5. `main` has been merged since; CR-4's approval will set the next revision.

Contract revision for candidate C7: `42a5fa64eb6125ad65d27f5a6d6bcde1073724ae` (CR-4 approved).

Contract revision for candidate C8: `42a5fa64eb6125ad65d27f5a6d6bcde1073724ae`, as for C7.

Contract revision for candidate C9: `42a5fa64eb6125ad65d27f5a6d6bcde1073724ae`, as for C7.

CR-1, CR-3 and CR-4 are approved and in the spec on `main`; CR-2 is withdrawn. Their history is at the end of this file.

## Purpose / Big Picture

Today `core` can say where a craft will be if it fires its engine in a given way. Nothing can say how to fire it to get somewhere. After this change, code can ask: "at this instant I want to go 50 m/s faster: when do I start the engine, which way do I point it, and where will I be?", "how do I raise my orbit to 420 km?", and "when is it cheap to leave for that other craft, and which two burns take me there?". The map view (UI-03), planned burns under time warp (TIME-04) and lunar transfers (CORE-15) build on it.

The result can be seen in tests. A craft in a 400 km orbit asks for a rendezvous with one 20 km higher and 10° ahead. It gets a departure costing 11.3 m/s and two burns of about a third of a second. Flown through the same `FlightPath` that flies real craft, it ends less than a millimetre from the target, moving with it.

## Progress

- [x] (2026-12-26) Planning: method prototyped and measured (`prototypes/CORE-08/`), task spec and this plan drafted.
- [x] (2026-12-26) Milestone 1: nodes, burns and plans.
- [x] (2026-12-26) Milestone 2: Lambert's problem and the Hohmann transfer.
- [x] (2026-12-26) Milestone 3: rendezvous and departure windows.
- [x] (2026-12-26) Milestone 4: search to arrival, cost, documentation, full build, candidate C1.
- [x] (2026-12-26) Report R001 on C1: fail (F1 to F4). All four fixed with regression tests; CR-1 to CR-3 reworked at the requester's direction. Candidate C2.
- [x] (2026-12-27) C2 checks: `build` and all core tests including the slow ones pass (763 tests); 320,000 random chains without failure; worst planner processor time 0.33 s a node in 40,000 chains.
- [x] (2026-12-27) CR-1 and CR-3 written into the spec.
- [x] (2026-12-27) CR-3 replaced by the two-attempt rule of R2, which leaves R4 as approved, so no cause review is needed.
- [x] (2026-12-27) `approve` of CR-1 and CR-3.
- [x] (2026-12-27) Report R002 on C2: fail (F5, `NO_STATE` on long escape paths). Fixed in C3, with R2's two attempts.
- [x] (2026-12-28) C3 checks: `build` passes (751 core and 127 mod tests), as do the 21 slow tests; 40,000 random chains with tiny nodes without failure or breach of R3 or R4, worst 0.572 of R3's limits and 0.31 s a node; a tiny node beside one far outside the range, 0.04 s (R10).
- [x] (2026-12-28) Report R003 on C3: fail (F6, R4's propellant rule). Everything else passed.
- [x] (2026-12-29) F6 diagnosed and fixed in C4; R2 is again followed as written. Two older gaps found by the new chain checks are recorded under "Open defects".
- [x] (2026-12-29) Report R004 on C4: fail (F7, R3; F8 and F9, R4). All three fixed in C5, with both older open defects. R4 is still not met on coasts of centuries: CR-4 recorded.
- [x] (2026-12-29) C5 checks: `./gradlew build :core:slowTest --rerun-tasks` passes (758 core, 21 slow and 154 mod tests).
- [x] (2026-12-29) CR-4 reworked at the requester's direction into a limit on arrival sensitivity. Its checks found a defect of the on-time search within R4 as approved; fixed in C6.
- [x] (2026-12-29) C6 checks: `./gradlew build :core:slowTest --rerun-tasks` passes (759 core, 21 slow and 154 mod tests).
- [x] (2026-12-29) Cause review by a roadmap session (`docs/decisions/CORE-08-cause-review.md`): approve CR-4 as proposed. `main` merged.
- [x] (2026-12-29) Planning: CR-4 written into the spec.
- [x] (2026-12-29) `approve` of CR-4.
- [x] (2026-12-29) Milestone 5: tests of the limit on arrival sensitivity (`ArrivalSensitivityTest`). They found three defects of C6 inside R4's new range, all fixed.
- [x] (2026-12-29) C7 checks: `./gradlew build :core:slowTest --rerun-tasks` passes (764 core, 22 slow and 154 mod tests).
- [x] (2026-12-30) `main` merged (WORLD-01: prototypes and documents; nothing in `core` or `mod`). C8 checks on the merged head: `./gradlew --offline build :core:slowTest --rerun-tasks --continue` passes (764 core, 22 slow and 154 mod tests). The search outside its range took 84 s at most (limit 240 s); it took 210 s during C7 under heavier load.
- [x] (2026-12-30) Report R005 on C8: fail (F10, R5's reason for a huge change; F11, R8's limits missing from the page). Both fixed with regression tests. Candidate C9.
- [x] (2026-12-30) C9 checks: `./gradlew --offline build :core:slowTest --rerun-tasks --continue` passes all 769 core and 22 slow tests; one of 154 mod tests failed because the sandbox lets `ImageIO` write no cache file in the system temporary folder, and `:mod:build --rerun-tasks` with `-Djava.io.tmpdir=$TMPDIR` passes all 154. Load about 9 (Apple M5 Pro): search at most 76.6 s in its range and 111.4 s outside it.
- [x] (2026-12-30) Report R006 on C9: incomplete, no requirement found violated. `main` gained BODY-03 during the full run, so C9 could no longer be accepted.
- [x] (2026-12-30) `main` merged (BODY-03, PLAT-07). C10 has no change to CORE-08's code, tests or user page since C9. `./gradlew --offline --no-daemon build :core:slowTest --rerun-tasks --continue` passes (773 core, 22 slow and 154 mod tests). Load 4 at the start (Apple M5 Pro): search at most 72.3 s in its range and 81.7 s outside it.
- [ ] Independent verification of C10, and `accept`.

## Surprises & Discoveries

- Observation (planning): one burn can put the craft on exactly the path of an instantaneous manoeuvre. Position and velocity at the end are six conditions, and a `Burn` has six useful unknowns: start, throttle, two for direction, two for turn rate.
  Evidence: all of 15,226 random burns covering up to 0.5 rad were found, ending within 6 mm and 7e-6 m/s of the path.
- Observation (planning): a burn starts on a whole microsecond, so it leaves up to `|Δv| × 0.5 µs` in position. That changes the period slightly and grows with every orbit.
  Evidence: 27 cm within 20 orbits. 135 of 1,500 tiny second burns could then not be found. With the final velocity chosen for the right period the worst within 40 orbits was 3 mm, and none in range failed.
- Observation (planning): that last correction must use the true response of the velocity. A first version took it as proportional to Δv. The craft gets lighter as it burns, so the response is larger, by `(exp(Δv/v_e) − 1)/(Δv/v_e)`, and above `Δv = 1.26 v_e` the correction diverged.
  Evidence: 579 km after 32 orbits about the Sun; 0.7 m with the measured response. Only a test with long coasts showed it.
- Observation (planning): misses of the search came from its structure, not from too few starting points. One grid ran over the whole request, so a part had no grid point at its edges, and with a slow, distant craft only a few inside. And one step size, the craft's, was used for both instants, so a descent jumped over the passes of a low, fast target.
  Evidence: parts 2 % to 12 % dearer than a finer grid, unchanged by 1,000 starting points, more descent rounds or a penalty for forbidden distances. With one grid for each part and one step size for each path, every known miss disappears at any setting tried, and 5,300 new parts are at most 1.6 % dearer with 40 starting points.
- Observation (planning): a limit on the number of turns is unnecessary. It hid the cheapest rendezvous (16 turns within one day in a low orbit, against a first limit of 10) and saved no time.
  Evidence: 7.3 s with and without it for the same request.
- Observation (planning): Izzo's iteration misses the root for zero turns when the two directions almost coincide (`1 − λ` below about `1e-5`), although there always is one.
  Evidence: `prototypes/CORE-08/run.sh Reference`; 4 of 100,000 transfers with angles of 0.01° to 5°.
- Observation (implementation): correcting the energy (step 5) is not enough over very long coasts. The rounding of the velocity and of the start leaves an along-track error that grows with time.
  Evidence: chains with up to 40 periods between nodes. A final correction of the velocity against the miss at the next node, and then trials of its last bits, brought 20,000 chains within 0.26 of a limit, apart from the cases of CR-2.
- Observation (C2): the planner measured itself against its own rounding. The intended path was rounded to `double` at every node, so it drifted along a chain (R001 F1: 16 of 3,000 plans, up to 12 times the limit). `BurnChainTest` computed its reference the same way and could not see it.
  Evidence: with `PreciseState` (31 digits) and a reference in 50 digits (`HighPrecision`), the report's example and every chain pass.
- Observation (C2): the evidence for CR-2 was wrong. The "3,000 trials" changed the throttle by less than its last bit and gave 1 to 33 distinct end states. Most of those failures were also the fitter's own: it corrected the along-track speed only, then applied the correction without the change of position that comes with it.
  Evidence: corrections solved on the miss at the next node, in all three directions, and then nudges that round differently: no failure in 320,000 chains with no limit on the length of a coast (worst 0.74 of a limit), the longest coasts being tens of thousands of years.
- Observation (C2): R001 F2 was cancellation in `Lambert`: `r1 − r2` from two rounded distances.
  Evidence: the three cases drop from about 1.1 of R6's limit to under 0.005.
- Observation (C2): powered flight is accurate well beyond the range in which it claims to be (CR-1).
- Observation (implementation): a tiny burn needs the period correction too, and a throttle of exactly 1 leaves the correction no room.
  Evidence: failures of the untried second attempt, and of settles stuck at full throttle, in the first sweeps.
- Observation (implementation): the craft's grid steps can be long beside the time in which a low target passes, and a piece of one craft orbit then has too few departures.
  Evidence: 1 of 600 random requests (craft period 20 times the target's) had a part 5.44 % dearer than the grid. With pieces of one orbit of the shorter period and at least 8 departures in each, the excess over the grid is 0.00 % in all 600.
- Observation (implementation): a limit on the number of transfers evaluated does not bound a call far outside the range, because a whole grid is solved before the limit is looked at.
  Evidence: requests of 1,000 hours and of 2⁶² µs ran for more than 500 s. With the grids coarsened to a share of the budget, and fewer solutions tried for flights over 40 periods, they end in 91 s at most (Apple M5 Pro, load about 24).
- Observation (2026-12-27, planner, before `approve`): CR-3 as written (a 1e-9 m/s cut-off) makes plans fail that succeed today, and must not be approved. A tiny burn after others has to remove an error larger than its own Δv, and the fitter sizes it from the node.
  Evidence: chains from `BurnChainTest`'s generator with later nodes in [1e-9, 1e-7) m/s: 4,827 of 20,000 fail (44 in [1e-7, 1e-5)), none with today's 0.001. Sizing such burns from the velocity owed leaves 2,170 and 12. Skipping only the node without a burn still fails 104 of 20,000 mixed chains that succeed today. No single cut-off serves both this and R9, which by estimate needs about 1e-7 m/s or less in high orbits.
  Rule, agreed by the requester on 2026-12-27 and written into the spec: plan with every node of at least 1e-9 m/s; if that gives no `Success`, plan as today (leaving out all under 0.001 m/s). R4 then needs no change. Measured: 1 of 20,000 mixed chains fails (today 38, that one among them); Hohmann transfers with a tiny departure (10,736 flown) or arrival (13,960) are all within R9, where today 5,314 of the former miss it. Throwaway programs, not committed; search, cost and the test suite were not run with the rule.

- Observation (C3): R002 F5 was the first guess of `PreciseState`'s solver, linear in time where the root of a hyperbola grows as its logarithm.
  Evidence: after the fix, 518,400 random states (any eccentricity, to 1e12 m, radial ones included) all have a state where `Coast` has one, the slowest in 22 ms.
- Observation (C3): a tiny burn never kept the next node's time. The response was probed with a change of 1e-7 m/s, more than such a burn has, so the probe had a negative throttle and `keepTime` gave up. The burn then undid what the one before had arranged.
  Evidence: of 20,000 chains with tiny nodes, 402 needed the second attempt and one burn used 1.5 % more than R4 allows; with the probe scaled to the burn, 279 and one at 0.2 %.
- Observation (C3): even so, a tiny burn can cost a later burn too much. It can hardly change its velocity, so over coasts of centuries it cannot restore an arrival it disturbs.
  Evidence: `BurnChainTest.tinyNodesDoNotCostALaterBurnMorePropellantThanAllowed`.

- Observation (C4): why the burn of R003 F6 turned at 39 rad/s. Two faults together. First, Newton's method solved for the intended position exactly. The first burn had left the craft 5.34 mm off, well inside R3, and the second burn lasts 34 ms, so turning is its only hold on position across the thrust, with a leverage of about `Δv T²/12` = 5e-5 m for 1 rad/s. Removing millimetres therefore took tens of radians a second, and the thrust swept 1.35 rad. Second, the burn without a turn, which the fitter also had and which kept R4 (0.971 of the allowance, 5.34 mm off), was passed over: one flag, "as required", bundled R3, settling, the accuracy flag, timing and propellant, and the flag cannot be had behind a path faster than CORE-06 guarantees. So neither burn had it, and the fallback took the turning one for meeting R3 alone.
  Evidence: a copy of the fitter printing each Newton step and both candidates, on F6's inputs. The turn rate grows from 0 to 46 rad/s in the first three steps as the position residual falls from 5 mm.
- Observation (C4): a short burn cannot make up more than the limit of R3 at full throttle, however it is steered. After long coasts on very elongated paths the earlier burn's rounding leaves 0.1 m to some metres, and C3 then failed or broke R4. Spread over longer at less throttle, the same change has the leverage.
  Evidence: 4,000 chains about the Sun and the Earth with eccentricity within 0.04 of 1: C3 132 failing or breaking R4, the shortest coast before one half a year; with the two faults above fixed about 100; with the spread burn 15, the shortest coast 53 years.
- Observation (C4): a very long spread burn pays for gravity acting along it, so half the length can keep R4 where the whole does not (3,042 s used 1.037 of the allowance, 1,521 s 0.981).
- Observation (C4): tests on chains of eccentricity up to 0.3 could not see any of this.

- Observation (C5): R004 F8 and F9 were the search for a burn that is on time at the next node, not a limit of the numbers. It nudged the final velocity by 1e-10 m/s, about one step of a `double`: 20,000 tries on those inputs gave 16 to 224 different end states. At 1e-8 m/s every try differs, and a try costs about 4 µs and 0.07 µs for each integration step. The C2 observation above had the same cause in another place: count the distinct states before concluding that none will do.
  Evidence: one period, then 0.01 m/s, periapsis 3.8e8 m about the Sun, 200 random orientations, C4 then C5: period 10 years 145 then 0 fail; 30 years 185 then 0; 100 years 198 then 0.
- Observation (C5): with that mended, a limit remains. The state after a burn is a `double` state (CORE-06 R4 starts every coast from one), and one step of it moves the arrival at the next periapsis by an amount that grows about as the period to the power 5/3: metres at ten years, thousands of kilometres at ten thousand. A search can only draw roundings, so its chance for each try is about the window over that spread.
  Evidence: the table under CR-4.
- Observation (C5): the intended path multiplies an error by thousands at each node of a very elongated path (R004 F7, and open defect 2 of C4), so no fixed number of digits serves. It is now followed in `BigDecimal`, with a copy of 12 digits fewer that must agree.

- Observation (C6): aiming cannot close a miss when the change it asks for is below what a `double` state shows (4e-11 m/s, one step of the velocity being about 1e-10 m/s near the Sun), and C5's nudges moved only across the direction that moves the arrival. Coasts of 3 to 9 years had no burn found.
  Evidence: three of 12,000 two-node plans (`BurnChainTest.whatAimingCannotTakeAwayTheNudgesDo`); after aiming 12 and 50 m, after 98,000 nudges still 5 to 9 m. With nudges along that direction too, none of the 12,000 ends without a plan below 10 km of sensitivity.
- Observation (C6): a measure in years does not fit the limit of CR-4; what one step of a `double` does is what counts.
  Evidence: the tables under CR-4.
- Observation (C6): elongated chains with nodes anywhere on the orbit fail with `NO_STATE` where a change far out drops the periapsis inside the body: CORE-14 R3 gives no state closer to the centre than a millionth of the starting distance. R5 gives that reason; R4's first row does not name the case.
  Evidence: all 239 failures of 180,000 such chains below 100 m of sensitivity.

- Observation (C7): C6 did not meet R4 below 100 m of sensitivity. A short burn may keep up to 8 cm of inherited position error, which R3 allows but the next coast may not. Near the Sun, 5 cm radially needs 2e-5 m/s to restore the period, as much as R3 allows. Across a periapsis of 1.8e7 m, 8 cm turn the orbit, which is 245 m at a node 5.6e10 m out, where the arrival sensitivity is only 0.6 m. No choice of velocity helps; a longer burn that removes the error does.
  Evidence: 3,094 chains drawn up to the limit (`ArrivalSensitivityTest`, seed 1): C6 24 with a breach, C7 none. The traces of the on-time search end at the velocity limit of R3.
- Observation (C7): a burn spread over 6 h lasted 21,604 s, because `duration` adds 0.02 %, and so was past CORE-06 R7's 21,600 s. Every later burn of the plan then lacked `accuracyGuaranteed`. A turn over 9.9 rad/s does the same.
- Observation (C7): a tiny node that inherited 2.8 m got a burn that started 2.4 h after it. R4's timing rule names no exception.
- Observation (C7): the tests' reference path, in 50 digits, was too coarse for long chains. A coast of 100 m of sensitivity multiplies a relative error by up to 1e11, so nine of them need over 100 digits. It now takes 12 more for each node. The planner already raised its own.

- Observation (C9): R005 F10 was an order of work, not of numbers. The path after a node was built before propellant and time were looked at, and its failure was reported as `NO_STATE`; C6 put the path in `ExactState`, which returns nothing where a velocity has no `double`. The same order hid both reasons behind `NO_BURN_FOUND` where the path before the node could not be followed precisely.
  Evidence: fuzzing the first node's reason against R5 (throwaway program, not committed; about 1.4 million cases in 4 minutes), with one group of inputs extreme at a time: no mismatch for extreme changes or engines. For extreme craft states (1e128 m or more, 1e193 m/s or more, subnormal components) some remain, which turn on whether `r × v` is zero in `double` or in exact arithmetic.
- Observation (C9): R005 F11, an edit of one paragraph of the user page took the next one with it, and nothing read the page. `PlanDocumentationTest` now does. Checking the page against the spec also found conditions of R4 that it had never listed.

## Open defects

None known within the spec. Between 100 m and 1 km of arrival sensitivity, now outside R4's range, a few chains still fail on C6 (see CR-4; CORE-16 follows this up). The defects that C7 fixes may explain some of them; that was not measured. The two that C4 recorded here (a `NO_BURN_FOUND` after 53 years, and a `Success` outside R3 over 300 years) are fixed and are tests now (`BurnChainTest.theOpenDefectsOfC4AreGone`); their inputs are there.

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
- Decision: rendezvous considers every number of whole turns that fits in the flight; there is no limit of its own.
  Rationale: two players in the same orbit at different places is the commonest case in the game. At 400 km, catching up in one lap costs 72 m/s from 5° behind the target and 1,026 m/s from 90° ahead of it; over 7 and 11 laps it costs 10 and 114 m/s. The placeholder craft has about 550.
  Date/Author: 2026-12-26, planner.
- Decision: the search is promised for flights and departures of up to 34 periods.
  Rationale: the standard two-day Soyuz flight to the ISS took 34 orbits; later ones take 4 or 2. In a low orbit 34 leaves the dearest phase at 74 m/s, and each further orbit saves little. The first draft had 10 turns and 12 periods with no basis; the requester asked for one.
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
- Decision: a burn also looks at the time of the next node, and corrects its throttle and direction so that the craft is on time there.
  Rationale: see Surprises. A burn therefore depends very slightly on the node after it; R2 and R3 do not forbid it, and R3's limit on velocity is checked on the result.
  Date/Author: 2026-12-26, implementer.
- Decision: the throttle aimed at is 0.998 to 0.99995, not up to 1.
  Rationale: the corrections after rounding need room above.
  Date/Author: 2026-12-26, implementer.
- Decision: the intended path is held in a new `spacemod.orbit.PreciseState`, not in `Coast`.
  Rationale: a `Coast` starts from doubles. The class reuses the double-double arithmetic of the coasting code and changes nothing that exists (R1).
  Date/Author: 2026-12-26, implementer.
- Decision: the retries are bounded by integration work (a million steps, at most 5,000 burns), not by a fixed count.
  Rationale: a 193 s burn after 65,000 years needed more than 500; a burn of hours must not take minutes (R10).
  Date/Author: 2026-12-26, implementer.
- Decision: the search returns no transfer faster than 1e10 m/s.
  Rationale: R001 F4. Rounding alone would soon exceed R8 item 4.
  Date/Author: 2026-12-26, implementer.
- Decision: a craft at the centre of its body with no node to plan throws `IllegalArgumentException`.
  Rationale: `PoweredTrajectory`, which the plan must hold, requires it (CORE-06 R1); with a node the result is `NO_STATE`.
  Date/Author: 2026-12-26, implementer.
- Decision: where a node of a rendezvous would be under 0.001 m/s, the search moves the arrival by microseconds until both nodes get burns.
  Rationale: R2 gives such a node no burn, and R9 would fail (CR-3).
  Date/Author: 2026-12-26, implementer.
- Decision: rendezvous searches a part in pieces of about one orbit of the shorter period. Far outside the search range it coarsens its grids, and beyond 40 periods of flight or departures tries 100 million transfers instead of 250 million.
  Rationale: see Surprises.
  Date/Author: 2026-12-26, implementer.

- Decision: the second attempt of R2 is also made where the first succeeds but a burn breaks R4's propellant or timing rule, and its result is taken if it succeeds within them. Otherwise the first stands.
  Rationale: R4 binds every `Success` in its range, so such a first attempt is not one; where neither is within the rules (outside R4's range) R2 prefers a burn for every node.
  Date/Author: 2026-12-27, implementer.
  Superseded in C4: every plan that succeeds with a burn for each node is returned, as R2 says.
  Date/Author: 2026-12-29, implementer.
- Decision: a burn keeps time for the next node of at least 0.001 m/s, and only if there is none for the next tiny one.
  Rationale: a tiny node must not displace the ordinary one after it (chain 11710 of the planning sweep). A Hohmann transfer with a tiny arrival still needs the departure to be on time.
  Date/Author: 2026-12-27, implementer.
- Decision: the rendezvous search still moves an arrival until both nodes are at least 0.001 m/s.
  Rationale: R9 then holds whichever attempt succeeds.
  Date/Author: 2026-12-27, implementer.
- Decision: where `Coast` has a state at a node but the precise path cannot be followed, the failure is `NO_BURN_FOUND`, not `NO_STATE`. No such case is known.
  Rationale: R5 reserves `NO_STATE` for a path without a state.
  Date/Author: 2026-12-27, implementer.
- Decision: a burn keeps the position error it inherits, shortened to a quarter of the limit of R3, and turns only for the rest. The inherited error is measured by the coast that flies, at about the burn's end.
  Rationale: turning costs propellant and R3 does not ask for it. A quarter is what `keepTime` already counts as on time, and leaves room for what a later coast adds. A first burn inherits nothing and is unchanged.
  Date/Author: 2026-12-29, implementer.
- Decision: of the burns that meet R3, one that keeps R4's propellant and timing rules comes before one that does not; then the accuracy flag, then the period. These rules apply to every plan, not only inside R4's ranges.
  Rationale: R4 binds; a flag that the earlier path has already lost must not decide.
  Date/Author: 2026-12-29, implementer.
- Decision: where neither usual burn keeps those rules, a third is tried, spread over `full + 1 s + 24 × excess/Δv`, no longer than the room before the node and before the next node's burn, nor 6 h, and if that breaks the rules too, over half as long. It is taken if it keeps the rules, or if it is the only one within R3.
  Rationale: removing an excess `e` by a turn of `a` over `T` moves the craft by about `a T Δv / 12`, so this `T` keeps the turn near half a radian. The burn still contains its node, and R4 leaves at least a second beside the full-throttle times.
  Date/Author: 2026-12-29, implementer.

- Decision: the search for a burn that is on time runs once for each burn, on the one chosen, with up to 100,000 nudges of 1e-8 m/s, and fewer the longer the burn takes to integrate, so that it takes about half a second at most (R10). Outside CORE-06 R7's ranges of engine, mass and time scale it keeps C4's 5,000, because the steps of such a burn cannot be told in advance (one case took 48 s).
  Rationale: see Surprises. A rejected alternative was to run it for every candidate burn, as C4 did, which divides the budget four ways.
  Date/Author: 2026-12-29, implementer.
- Decision: the intended path is followed from node to node in `spacemod.orbit.ExactState` (50 digits, checked against 38, doubling up to 400 while they differ, then `NO_BURN_FOUND`). `PreciseState` (31 digits) still follows it for the length of a burn.
  Rationale: see Surprises. Higher precision only for long legs costs a few milliseconds a node; the burn fit, which asks hundreds of times, stays fast.
  Date/Author: 2026-12-29, implementer.

- Decision: the nudged burns are taken around the best so far, and also along the direction that moves the arrival, by up to twice what is missing.
  Rationale: see Surprises. Damping or probe sizes of the aiming step cannot help, the change being below the state's resolution.
  Date/Author: 2026-12-29, implementer.
- Decision: CR-4 limits arrival sensitivity, not the length of a coast, and at 100 m, not the 1 km first suggested to the requester.
  Rationale: the measure follows the cause. Multi-node chains fail between 100 m and 1 km; none failed below 100 m.
  Date/Author: 2026-12-29, implementer, the requester having chosen this form of CR-4.

- Decision: in CR-4, arrival sensitivity is measured from the previous node of at least 0.001 m/s, not from whatever node comes before, as first proposed.
  Rationale: a tiny node just before a large one would otherwise hide the long coast before both. Its own burn cannot move the craft either, and R4's conditions do not apply to it, so R4 would require a success that R2's second attempt, which leaves the tiny node out, cannot give. This follows from the definition; it was not run.
  Date/Author: 2026-12-29, planner.

- Decision: where neither the usual burn nor 2,000 nudges leave the craft on time at the next node, a spread burn that removes all it inherited is tried, and taken if it is on time or at least ten times closer. If still none is on time, the full search runs on the better one.
  Rationale: see Surprises. Tightening what a burn may keep everywhere was rejected: it would turn short burns for nothing, the fault of R003 F6. Taking any spread burn that came closer was tried, and lost a plan at 3.9 km of sensitivity that C6 found.
  Date/Author: 2026-12-29, implementer.
- Decision: a spread burn is at most 98.5 % of 6 h, turning faster than 9.9 rad/s counts against a burn as excess propellant does, and a burn that starts over 1 ms after its node is no burn for it. R2's second attempt then leaves a tiny node out.
  Rationale: R4's flag and timing rules.
  Date/Author: 2026-12-29, implementer.

## Outcomes & Retrospective

C9 (2026-12-30) fixes R005's F10 and F11. Lesson: R5 fixes which reason wins, so every early return of the planner's own has to come after the reasons R5 lists; and a requirement met by prose needs a test as much as one met by code.

C7 (2026-12-29) takes up CR-4 and fixes three defects inside its range. Lesson: a range has to be tested at its limit by a generator that aims there; the sweeps behind CR-4 sampled mostly far below it, and their programs were not kept.

C4 sweeps, 10,000 chains a group with two to five nodes (throwaway harness, seed 1), C3 then C4, inside R4's ranges only. Burns breaking R4's propellant rule: near F6 127 then 0; eccentricity near 1, 1 then 0; fast about the Sun, mixed, short corrections and tiny-heavy 0 then 0. No plan failed. Largest part of the propellant allowance: 1.074 then 0.992. Largest parts of R3's limits over all groups: position 0.79 then 0.75, velocity 0.51 then 0.44, though some groups rose (mixed: position 0.16 then 0.68). Turn rates over 10 rad/s: 265 burns then none. More tiny nodes are left out (tiny-heavy 227 then 295, mixed 33 then 53), because a burn may now keep up to 2 cm that a later tiny burn has to cope with.

Candidate C1 (2026-12-26): every requirement is implemented and the development tests pass, except where CR-1 to CR-3 say a requirement cannot be met. Tier: advanced. Requester's interventions so far: none. Report R001 failed C1 on R3 over long chains, R6 near a whole turn, and two cases of extreme numbers. C2 fixes all four. The requester rejected CR-1 to CR-3 as written ("you should be able to justify all of these"): on a second look CR-2 was not a real limit, and CR-1 and CR-3 have better remedies than the exceptions first proposed. Lesson: before proposing to weaken a requirement, check that the evidence for infeasibility does what it says. To be completed after verification.

C4 (2026-12-29) fixes R003's F6 and drops the deviation from R2 that C3 had. Lesson: the chain tests used nearly circular orbits, and both F6 and two older gaps live on very elongated ones.

C3 (2026-12-27) fixes R002's F5 and implements CR-3. Lesson: C2 added a second solver for coasts and tested it only where the first test's cases went; a sweep against `Coast` now covers it.

A limitation beyond the spec's: a search is as slow as the target's `at`. A target in a burn of 100 hours, far beyond CORE-06 R7's 6 h, took 99 s; one many times longer could pass R10's 240 s.

C6 (2026-12-29) fixes a defect of C5's on-time search and restates CR-4. Lesson: C5's tests of being on time all had one shape, a single coast that was about a whole period, and one measure, years.

C5 (2026-12-29) fixes R004's F7 to F9 and both open defects of C4, and a `NullPointerException`, present in C4, for a change of 1e261 m/s. R4 is met in every case tried with coasts of up to 100 years, and cannot be met on much longer ones (CR-4). Lesson: C4 put F8 and F9's cause down to precision without counting what the search actually tried.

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
5. Round the start to a whole microsecond and settle with the start and turn rate fixed: leave the position error `δr` that this causes, and correct throttle and direction so that the velocity differs from the intended one by `−(μ/r³)(r·δr)/v² · v`. The craft then has the intended orbital energy, and so the intended period, and the error does not grow. Measure the response of the velocity to throttle and direction by finite differences, and repeat until rounding stops the improvement (at most 10 times). Do not assume the response; see Surprises.
6. If the result misses R3, or nothing was found, try once more without turning, correcting only throttle and direction for the velocity. That is right for burns too short to move the craft. Do not choose between the two by a duration: a threshold of 0.01 s instead of 0.1 s made 46 of 700 tiny burns fail.

Give up, with a failure, when an evaluation has no state, the matrix is singular or the rounds run out. Every loop has a fixed bound, which keeps R10's 30 s.

Tests: `ManoeuvreNodeTest` (axes on a circular orbit, round trip, no axes); `ManoeuvrePlannerTest` (R2's structure, bit-identity of `predicted`, skipped nodes, each failure reason, argument errors); `BurnAccuracyTest` (a fixed-seed sweep over R4's range on three bodies, at least 2,000 burns, every one a success within R3 and within the propellant and timing rules); `BurnChainTest` (tiny burns up to 40 orbits after large ones about the Earth and the Sun, with Δv up to `1.6 v_e`, and five-node plans).

Acceptance: `./gradlew :core:test --tests 'spacemod.plan.*'` passes, and `BurnChainTest` fails if step 5 is removed.

### Milestone 2: Lambert's problem and the Hohmann transfer

`Lambert.solve` follows Izzo's method as in the prototype's `Lambert.java`: with chord `c` and `s = (|from| + |to| + c)/2`, the orbit is described by `λ = ±√(1 − c/s)` and one unknown `x`; the travel time as a function of `x` is solved by Householder's iteration from Izzo's first guesses, and the velocities follow in closed form. Details to keep: Battin's series for the time near `x = 1` (a parabola), without which the formula divides zero by zero; the plane from `normal` when the directions are opposite; for one or more turns, the shortest possible time by Halley's method, and no solution below it.

Two things to add. For zero turns the time falls steadily as `x` grows from −1, so when the iteration fails, find the root between bounds by bisection. When the directions almost coincide, compute `1 − λ²` as `c/s` directly instead of from `λ`, or digits are lost. Return solutions in increasing order of departure speed, and drop any that are not finite.

`TransferPlanner.hohmann` is R7's formulas. Compute the second node from the propagated state at arrival, not from the ideal one, so that rounding of the arrival instant does not matter.

Tests: `LambertTest` with the spec's cases L1 to L6 and fixed-seed sweeps over R6's range, flying each solution with `Coast`; angles down to 0.01°, up to 49 turns and near-parabolic transfers; the count of solutions either side of the shortest time. `HohmannTest` with H1 and H2, inward, outward, equal radius, and from an ellipse.

Acceptance: the new tests pass. L1 agrees with the published example to its printed digits when that example's `μ` is used.

### Milestone 3: rendezvous and departure windows

`TransferPlanner.rendezvous` searches departure and arrival instants. The prototype's `Search.java` shows it. Search each part on its own. For each number of turns, and each of the two solutions with one turn or more:

1. Make a grid of departures over the part, with points on both its edges, and one of arrivals up to its end plus `longestFlight`. Steps are 1/36 of the period scale `2π√(r³/μ)` at the current distance, so that they are finer where motion is faster. For arrivals use the finer of the craft's grid and the target's. Compute the states once for each instant. The point aimed at is the target's state plus the offset. Mark an arrival impossible where the target has no state or names another body.
2. The most turns that fit are the flight time divided by the period of the smallest possible ellipse, from the lowest permitted distance to the farther of the two ends. Skip a number of turns `n` where it cannot pay: the period lies between `flight/(n + 1)` and `flight/n`, which limits the speeds at both ends by the energy equation, and so the cost from below. For each remaining pair in range, the cost is the sum of both changes of velocity, or infinite without a solution or below the lowest distance. The lowest distance of the arc is its periapsis if it passes it, else the nearer end. The arc passes periapsis if it includes a whole turn, or starts inward and ends outward, or starts and ends both inward or both outward with more than half a turn.
3. Order the grid points by cost, counting local minima of the grid at half their cost so that they come first. Take the best 40 as starting points, skipping any within two steps of one already taken for the same number of turns and solution.
4. Improve each with the Nelder–Mead simplex method in departure and arrival, three rounds with steps shrinking by 8. Each instant has a step on the scale of its own path: a low, fast target passes while a distant craft hardly moves. Departures are held inside the part and flights at `longestFlight`, since the best often lies on an edge. Keep the cheapest.
5. Build the transfer at whole microseconds. Take the second node from the propagated state at arrival, and check R8's items 1 to 5 before returning it.

Work through one number of turns at a time, so that only one grid of costs is in memory. Outside the search range, enlarge the grid steps so that at most about 200 million transfers are evaluated; that keeps the 240 s limit.

Tests: `RendezvousTest` with W1 to W3; items 1 to 5 on every transfer of a fixed-seed set; cheapness against a grid three times as fine, on about 30 random requests, half of them elongated, in the ordinary tests and several hundred in a test tagged `slow`; targets that burn, fail, start late or name another body; an offset; a target written in the test that offers no `bound`.

Acceptance: the new tests pass and W1 finds a transfer of about 11.31 m/s.

### Milestone 4: search to arrival, cost, documentation, candidate

`ArrivalTest` takes transfers of the search and of `hohmann` through `plan` and `FlightPath` and checks R9 for all the cases that the spec's acceptance item 7 lists. `PlanCostTest` checks R10, with a request at the limit of the search range.

Write `docs/manoeuvre-planning.md` (R12) and link it from the "One prediction and event mechanism" item of `docs/architecture.md`. Run everything, then commit `CORE-08: candidate C1` with the contract revision, commands, results, significant decisions and limitations in the message.

### Milestone 5: the contract as revised by CR-4

Start when CR-4 is approved. No change of method was planned (the tests then called for one, see Progress): CR-4 only narrows where success is required, and R2 and R3 bind every plan as before. Mark CR-4 `(approved)` here. Add a test (in `ArrivalSensitivityTest`) that computes arrival sensitivity as R4 defines it, in high precision, and requires a `Success` within R3 and R4's propellant and timing rules for elongated chains up to 100 m, some with tiny nodes between large ones. Include one case with a tiny node just before a large one after a coast far beyond the limit, where either a `Success` within R3 or a `Failure` is right. Keep the tests for R004's F8 and F9 while they pass, although the spec no longer requires them. In `docs/manoeuvre-planning.md`, under "Limits", add the limit to R4's list and replace "A change to R4 that states this limit is proposed" by the fact. Then run the commands below and commit `CORE-08: candidate C7` with the new contract revision.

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

    burns up to 0.5 rad   6 mm, 7e-6 m/s        limit 0.1 m, 2e-5 m/s
    extra propellant      1.4 % of delta-v      limit 3 %
    Lambert miss          2.3e-9 of distance    limit 1e-8
    part of a search      1.6 % dearer          limit 5 % + 1 m/s
    search at the limit   39 s                  limit 120 s

The velocity limit and the search time have the least room (3 times). The worst cases are slow points of elongated orbits, where step 5 deliberately leaves a few 1e-6 m/s.

## Interfaces and Dependencies

No new library. The public types and signatures in `spacemod.plan` are those of the spec's "Public API". `BurnFitter` and the search's helpers stay package-private. The package uses `spacemod.orbit`, `spacemod.motion`, `spacemod.flight`, `spacemod.trajectory`, `spacemod.frames` and `spacemod.bodies`, and none of those may come to depend on it.

---

2026-12-26: first version, written at planning.

2026-12-26: implementation. Progress, surprises, decisions and CR-1 to CR-3 added.

2026-12-26: revised after the requester asked for the basis of the limits on turns. The limits are gone or derived, and the review found and removed two structural faults of the search, a diverging correction in the burn fit, a tuned threshold, and ranges that did not fit together. The spec now states where each number comes from.

2026-12-29: CR-4 written into the spec after the cause review. Milestone 5 added.

## Requirement changes

### CR-4 (approved): a limit on how sensitive a coast's arrival may be (R4)

- Requirement: R4, a new row. This is the second change request on R4 (after CR-1), so by the verification policy §2 it needed a cause review, now in `docs/decisions/CORE-08-cause-review.md`. An earlier form of CR-4 (C5), a limit of 100 years on each coast, is replaced by this one before any approval.
- Wording: in the spec, R4's row "Arrival sensitivity" with its definition, and the record under `## Change requests`. It differs from the first proposal only in which node counts as the previous one (Decision Log).
- Cause: the craft's state after a burn is held in `double`, and `2⁻⁵³` is about one step of it. On a very elongated path that step moves the arrival at the next node far (about `v · P · 6 · 2⁻⁵³ · a/r_periapsis`, `P` the period). A burn of milliseconds at the next node cannot move the craft, so the burn before must round to a state that arrives within 0.1 m, and which way a burn rounds can only be tried. R4 counts a coast in periods, and a period has no bound.
- How ordinary flights compare (what one step of a `double` in any component moves the arrival): 34 orbits in low Earth orbit 6e-7 m; to the Moon's distance 8e-6 m; to Mars 6e-4 m; to Neptune or Pluto 0.05 to 0.09 m; once round an orbit like Halley's comet 3 m; once round an orbit diving to 3.8e8 m from the Sun, 99 years, 18 km.
- Evidence (C6, throwaway programs, not committed). Plans that fail by NO_BURN_FOUND or break R4's propellant or timing rule:

    | Arrival sensitivity | two nodes about the Sun, 20,000 | elongated chains of 2 to 8 nodes, Sun and Earth, 180,000 generated |
    | --- | --- | --- |
    | below 100 m | 0 of 5,802 | 0 of 77,897 |
    | 100 m to 1 km | 0 of 2,682 | 10 of 1,220 |
    | 1 to 10 km | 10 of 2,692 | 42 of 502 |
    | 10 to 100 km | 116 of 2,654 | 39 of 204 |
    | above 100 km | 3,256 of 5,091 | 74 of 150 |

  The chains' nodes are whole periods apart. 180,000 more with nodes anywhere on the orbit, almost all below 10 m, had no such failure; their 239 failures are `NO_STATE` for paths through the body. With a tenth of the search's budget, smaller samples of both kinds (one of the two-node ones with the search before its last change of constants) still had no failure below 100 m.
  Corrected in C7: these samples were too tame. Chains drawn at the limit itself, with up to 39 periods between nodes and tiny nodes on the way, did fail on C6 below 100 m, from defects of the fitter and not from the resolution of the state (Surprises, C7). The limit stands; C7 meets it on them.
  The search of C6 is deterministic but its success is measured, not proven.
  One input far outside the proposed limit, within every row of R4 as approved: body `spacemod:sun`, `Propulsion(5000, 200000, 30000)`, state at time 0 `position (-2.940032644239154E8, 8.824683328497083E8, 3.6716715815280765E8)`, `velocity (-475118.41091942147, -186936.48896717626, 68849.2078011729)`, propellant 15000, nodes `(1000000000, (0, 0.5, 0.3))`, `(315576084196682368, (0.01, 0, 0))`, an orbit of 10,000 years. `NO_BURN_FOUND`; with C5's search enlarged to 2,000,000 tries the closest burn was 89 m off.
- Where the cause is: CORE-06 R4 (node `done`): each coast starts from the `double` state at its boundary, and `FlightState` holds a state in `double`. CORE-08 R1 forbids changing what those compute.
- Fix at the source: carry more than a `double` from a burn into the coast after it, in `FlightPath`, `FlightState`, the bit-for-bit rules of CORE-06 R5 and the saved form (PERSIST-01); the burn's integration would have to be as fine. Not proposed now: it changes accepted contracts for flights no roadmap node needs. An old saved state converts to a finer one without loss; what grows with time is the code that uses these types. Reconsider it when:
    1. STAR-01 designs how deep-space positions are stored;
    2. the state types are about to become a public interface for other mods;
    3. a feature needs exact arrival after a coast beyond this limit.
- Inherited by: any node that plans coasts beyond the limit (none on the roadmap).

### History of CR-1 to CR-3

The spec holds the wording and records of CR-1 and CR-3, which the requester approved on 2026-12-27. What follows is the history of how they were proposed.

A roadmap session added the widening of CORE-06 R7 to `docs/roadmap.md` (CORE-16).

### CR-1 (approved): the range in which powered flight claims accuracy (CORE-06 R7, and CORE-08 R4)

Affected: CORE-08 R4, "`accuracyGuaranteed` of `trajectory` is true at the end of the burn", and CORE-06 R7, which this node's contract includes.

Problem: CORE-06 R7 requires the flag to be false faster than 100 km/s or beyond 1e12 m from the body. R4's ranges include both: every circular orbit within 1.3e10 m of the Sun is faster than 100 km/s, and Saturn is beyond 1e12 m. The flag is computed by `FlightPath`, so CORE-08 cannot set it without breaking CORE-06 and R1.

Evidence that the accuracy itself is there: 60 random burns at each of 100 to 700 km/s near the Sun, 700 to 1,200 km/s near the Sun, and 1e12 to 1.5e13 m from it, against RK4 in 30 digits with Richardson extrapolation. Worst, as a part of CORE-06 R6's limits: 0.14, 0.065 and 0.0001 in position; 0.018, 0.010 and 0.001 in velocity. Thrust direction fixed; turning thrust was not measured.

Proposed: widen CORE-06 R7's supported range to a speed of at most 1.2e6 m/s and a distance of at most 1.5e13 m (CORE-14's supported coast). This changes a `done` node's requirement and needs its own verification, so it is the requester's decision whether it is a change to CORE-06 or a new node. CORE-08 R4 can then stand, with "if the path up to there stays within CORE-06 R7's range" added. The measuring program was a throwaway and is not committed; a change to CORE-06 needs its own.

Before this was decided, C2 did not meet R4's promise of `accuracyGuaranteed` in those parts of its range. An interim choice for the requester: add the same condition to R4 now, and widen CORE-06 before the solar-system phase (the first release, Earth and Moon, never leaves CORE-06's range).

### CR-2 (withdrawn): coasts of centuries

C1 proposed limiting coasts to 10 years. The evidence was faulty (see Surprises), and the limit would have excluded ordinary transfers to the outer planets. R4 stands as approved; `BurnChainTest` now tests it with no limit on the coast's length. One reservation: over coasts of centuries, success depends on how the state rounds, so no proof is possible that every plan in range succeeds. A plan that cannot be met still fails with `NO_BURN_FOUND`.

### CR-3 (approved, in a revised form): the smallest node that gets a burn (R2)

Problem: R7 fixes both nodes of a Hohmann transfer, so one can be under 0.001 m/s while the other is not, and leaving it out misses by more than R9 allows.

Evidence: from an ellipse with periapsis 7,000 km and apoapsis 8,000 km, leaving at periapsis for a radius of 8,000,003 m, the first node is 0.00068 m/s: the planned craft ends 7.3 m and 6.6e-3 m/s away (limits 0.38 m and 2e-4 m/s).

Proposed: the two attempts of R2 in the spec. Why not a lower cut-off alone: see Surprises.
