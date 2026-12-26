# Compute every coast from its saved state, at any universe time

Roadmap node: CORE-14 (status in `docs/roadmap.md`). Task spec: `docs/tasks/CORE-14-long-duration-coasting.md`, which is binding where this plan differs; R1 to R11 below refer to it. This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

Contract revision: 18a48d4433ba67c3eec8b71ff2a36ec8dcf4671b (candidate C4, with CR-2; C3 used 53a399bada33d27155789690d25900f2cb45613d, C1 and C2 b0e576f60479182987c8bcacd7d463f9ed475d17). Before each candidate, read it again with `git log -1 --format=%H main -- <the spec and the contract documents it lists>` and record it here and in the candidate's message.

## Purpose / Big Picture

A craft that coasts (moves without its engine) is stored as one saved state, also called its anchor: the body it orbits, an instant, a position and a velocity. Today, 30 days after that instant, the game replaces the saved state with a computed one, and again every 30 days. Each replacement rounds, and the errors add up to about 40 m in 1,000 years for a low Earth orbit, and to kilometres for some orbits about the Sun. The clock also stops at 285 years. Time warp, which comes later, would reach both quickly.

After this change the saved state stays as it is until a burn or a command changes the orbit. The position at any instant is computed directly from it, to about a centimetre for ordinary orbits, even 146,000 years later. The clock runs for that long.

You can see it in the game. Place a craft with `/spacemod craft orbit <id> earth circular 400`, run `/spacemod craft record <id>`, and note `anchor_time` and `anchor_state`. However long the server runs, and however often it restarts, those two lines stay the same while `state` moves. Without the game, a new test computes a low orbit 146,000 years ahead and compares it with a high-precision reference.

## Progress

- [x] (2026-12-24) Planning: drift reproduced, method prototyped and measured (`prototypes/CORE-14/`), task spec and this plan drafted.
- [x] (2026-12-24) Milestone 1: `Coast` in `core`, with reference tests.
- [x] (2026-12-24) Milestone 2: `KeplerCoast`, `Apsides` and `FlightPath` use it.
- [x] (2026-12-24) Milestone 3: the mod uses it; no more hops; clock limit 2^62.
- [x] (2026-12-24) Milestone 4: cost, documentation, slow tests, full build, 82 game tests, dedicated-server checks, candidate C1.
- [x] (2026-12-25) Independent verification of C1: report R001, fail, defects D1 to D4.
- [x] (2026-12-25) D1 to D4 fixed, each with a regression test that fails on C1; candidate C2.
- [x] (2026-12-25) Independent verification of C2: report R002, incomplete. No defect; P9 and the development tests are left to the requester, and CR-1 was open.
- [x] (2026-12-25) CR-1 approved by the requester and written into the task spec.
- [x] (2026-12-25) Milestone 5: CR-1 in `FlightPath`; candidate C3.
- [x] (2026-12-25) CR-2: cause reviewed on `main` (`docs/decisions/CORE-14-cause-review.md`), which recommends it; written into the task spec at the requester's instruction.
- [x] (2026-12-25) Milestone 6: a test of R6 on dives, `docs/powered-flight.md`, candidate C4. No production code changed.
- [ ] Independent verification of C4.

## Surprises & Discoveries

In this section "u" is 2^-53, the relative rounding error of one `double` operation.

- Observation: the error of 30-day hops grows faster than time, and the roadmap's planning evidence is reproduced in size.
  Evidence: worst of 200 random low Earth orbits after 1, 10, 100 and 1,000 years: 0.7 mm, 3.2 cm, 1.06 m, 41.9 m. One call from the saved state: 0.13 mm, 1.5 mm, 1.6 cm, 16.5 cm, growing in proportion to time. An orbit of 0.05 × 5 au about the Sun is 10.2 km off after 1,000 years of hops and 59.5 m off with one call.

- Observation: with the period in double-double arithmetic the error does not grow at all, and very elongated orbits need no looser limit.
  Evidence: at random times up to 2^63 µs, with periapsis from half a body radius, the prototype is at most 19 u of the distance from the reference, for eccentricities from 0 to 10. For low Earth orbits this is a few nanometres. Against the spec's limit the worst was 0.104 at random and 0.142 in a targeted search.

- Observation: working from periapsis (the point nearest the body) removes the cancellations that CORE-11 and CORE-13 had to repair.
  Evidence: the second difference that CORE-11 limits to 2,048 u reads at most 52 u, in a targeted search as well as at random. CORE-13's ExecPlan reports up to about 2,000 for some hyperbolas in the present engine.

- Observation: an exactly radial or resting start divides by zero in the obvious formulas.
  Evidence: the first prototype gave NaN. It now takes the first two universal functions from the radial velocity when the eccentricity is 0.5 or more. CORE-01 refuses exactly radial starts, and `Coast` keeps that, but almost radial ones need the same care.

- Observation: `(long) (double) micros` saturates near `Long.MAX_VALUE`, so the first prototype lost the last microseconds of the time there. Splitting the `long` into its high and low 32 bits is exact.

- Observation: the limits fail only where gravity is absurdly strong.
  Evidence: with μ = 6e19 and a start 38 m from the centre, the velocity was off by 0.02 m/s after 292,000 years. The last digits of a double-double period, times an acceleration of 4e16 m/s², explain it. Requiring a time scale √(r³/μ) of 100 s, as CORE-06 does for burns, excludes this with a wide margin and nothing outside a real body.

- Observation: event searches do not need hops to stay cheap.
  Evidence: with one segment for each coast, a year above the atmosphere takes 6 evaluations instead of 30, and a year with 1,721 crossings 419,543 instead of 409,005. The same number of crossings is found in every case tried.

- Observation: a circular orbit placed by command drifts from the ideal circle, because its speed is a rounded `double`. By estimate this reaches about 10 m in 146,000 years. Beyond 30 days, tests must therefore compare with the exact motion of the saved doubles, never with a formula for the circle.

- Observation: the solver's bracket needed a strict upper bound for tiny spans, and beyond about 10^30 revolutions even double-double cannot count periods.
  Evidence: `CoastTest.scalingDoesNotMatter` failed to converge in both cases. The first is fixed (χ is at most the time over the periapsis distance); the second is now `NUMERICAL_FAILURE`, far outside the supported coast.

- Observation: the spec's R8 table depends on which orbits are sampled; the planner's sample (`Misc`) leaves out those reaching beyond 10^12 m, which the spec does not say.
  Evidence: with the planner's sample, 100,000 orbits of each kind changed by at most 1.2 mm (e below 0.72) and 2.2 mm (to 0.99), both about the Sun, inside the table. In a sample that reaches 1.4 × 10^14 m the largest was 17.9 mm, where the binding limit, the sum of CORE-01's and R2's, is metres. Within that limit the worst was 0.11.

- Observation: double-double was not enough for the time from periapsis of a fast, nearly radial start (R001 D1).
  Evidence: with k = |r₀|·|v₀|²/μ, the Newton step `u1·U0 − u0·U1` subtracts two terms of about k², so its error is 10^-32·k² of the distance: over the limit from k = 10^8, and nonsense from 10^16. My test cases had k up to 8. On open orbits the step is now `(u1 − U1)/U0`, which subtracts nothing large. The new family `FAST_RADIAL` (k from 10 to 10^30) reads at most 0.10 of the limit and 30 of 2,048.

- Observation: "supported" says nothing about speed, so |v₀|² may overflow in a supported coast.
  Evidence: R001 D3 showed the flag; behind it, every state but the anchor was refused, for supported eccentricities too. `CoastTest.anySpeedIsSupported` goes to 10^290 m/s.

- Observation: a `long` of microseconds above 2^53 must be split into seconds and remainder by one rule (R001 D2).
  Evidence: `FlightPath` rounded it to a `double` before dividing, but took the remainder from `MicrosecondPropagation`, which does not. Coasts without gravity after exhaustion had the same error.

- Observation: a periapsis inside the near-radial limit can round to the last microsecond that still has a state, and was then reported as an apsis.
  Evidence: found by `CoastUsersTest.boundsAndApsidesOfFastNearlyRadialCoasts`; not in R001.

- Observation (planner, 2026-12-25): with CR-1, CORE-06 R6 cannot be met after exhaustion, because it measures from ignition. Settled by CR-1's new arc at `T`.
  Evidence: C2 against an exact burn (Taylor series, 70 digits) and an exact coast (100 digits). For the game's engine in low Earth orbit (dry after 30 s) the error measured from ignition is 7 µm at 6 h, 8 mm after a year, 0.84 m after 100 years and 1.2 km at the clock limit; R6 allows 1 m. With an exact burn whose final state is only rounded to `double` it is still 1.1 m, and 8.9 m for a retrograde burn. The Moon, geostationary distance and the Sun give the same picture (C2: 180 to 950 m at the clock limit; rounding alone: 1.4 to 41 m). Without gravity, turning burns exceed R6's 1 cm by up to 9.7 times after 30 days (60 cases); at 6 h the worst uses 0.034 of it.

- Observation (planner, 2026-12-25): R5's "measured from the state at exhaustion" cannot be checked from outside, because that state lies between two microseconds and is internal. R5 now names the state at `T`.
  Evidence: measured from the state that `at(propellantExhaustedAt())` returns, C2's coast after a burn of 3,599.28 s is off by 1.6 cm after 100 years and 1.6 m after 10,000; R2 allows 1 cm.

- Observation (2026-12-25): with CR-1, a coast after running dry that dives deep into the body is now guaranteed, where C2 judged the whole path and refused it. It is what the spec says, since a coast is judged by its starting state, but it brings CR-2 with it.
  Evidence: 6,000 random paths on C2 and C3. All 24,203 results up to `T` are bit-identical; after `T` and within 6 h of ignition the states differ by at most 0.3% of R6's position limit; every changed flag went from false to true, 1,475 past 6 h and 12 within it, those 12 on such dives.

- Observation (2026-12-25): the dives of Milestone 6 meet R6 from ignition with a wide margin wherever it applies.
  Evidence: `DryTankDiveTest`, 60 dives about the Earth and the Moon, all passing below a time scale of 100 s, compared at the crossings of that limit and between: at most 0.002 of the position limit and 0.013 of the velocity limit. The test fails on C2's code (no guarantee) and with the burn's steps 16 times longer (6 to 77 times the limits).

## Change requests

### CR-2 (approved): R6 after the tank runs dry, deep inside the body

The binding text and record are in the task spec, published on `main` at 18a48d4. This is the proposal as the implementer made it.

- Requirement: task spec, "Replaced statements", CORE-06 R6: after `T`, R6 measured from the start `b` of the interval "applies after it only while `t − b` is at most 6 h".
- Problem: the flag is true at every instant of a supported coast (R3), and R6 applies wherever the flag is true. R2 exempts instants where the time scale at `|r|` is under 100 s; this clause does not. There R6 cannot be met.
- Cause: the coast has to start from the doubles of `at(T)` (R5), and near the centre a rounding of them is magnified. So is the burn integrator's error at `T`, which R6, measured from ignition, includes.
- Evidence, a case to repeat: Earth (μ = 3.98600435507e14); state (7e6, 0, 0), (0, √(μ/7e6), 0); dry mass 1,000 kg, propellant 10,764 kg, thrust 117,640 N, v_e 3,000 m/s; one burn `[0, 6 h)` towards (0, −1, 0). `T` = 274,498,470. At `t` = 1,062,042,860 the craft is 6.6 km from the centre (time scale 0.027 s), the flag is true, and the velocity differs by 1.7e-4 m/s from that of an integrator with 8 times finer steps; R6 allows 1.03e-5 m/s.
- Evidence, the extent: 1,500 retrograde burns that leave 0.2% to 30% of the circular speed. At time scales of 100 s or more the worst used 0.03 of R6's position limit and 0.06 of its velocity limit, dives included. Below, velocity reached 0.84 of the limit at 30 to 100 s, 2.4 at 10 to 30 s, 24 at 1 to 10 s and 1.4e7 under 1 s. Against C2, which coasted from the unrounded state at exhaustion, the rounding at `T` alone reaches 2.25e4 times the velocity limit under 1 s.
- Proposed: add to that clause "and at instants where the time scale at `|r|` is at least 100 s", the condition of R2. It changes no code. All the instants concerned are inside the body (R2: within 0.25 radii of the Earth's centre).
- Alternative, not recommended: refuse the guarantee to such coasts. That makes a coast's flag depend on more than its saved state, against R3, and differ between `FlightPath` and `Coast`, against R5.
- Where the cause is: task spec, "Replaced statements", CORE-06 R6, as CR-1 wrote it. Before CR-1, CORE-06 R7 judged the whole coast and so withheld the guarantee from these paths.
- Inherited by: none.
- Second change request on the same requirement as CR-1 (`docs/verification/README.md` §2, "Second exception"): the node stops until a roadmap session has reviewed the cause in a record in `docs/decisions/` on `main`, and the entry in the task spec names it (`Cause review:`).

## Decision Log

- Decision: CR-2 (approved). After `T`, CORE-06 R6 applies only where the time scale at `|r|` is at least 100 s. R6's table limits, which CR-1 brought in after `T`, stay.
  Rationale: the requester's decision, on the recommendation of the cause review. The spec says "when `μ > 0`", because there is no time scale without gravity. STAR-01 inherits the exemption if it adds very dense bodies.
  Date/Author: 2026-12-25, requester; recorded by the planner.

- Decision: CR-1 (approved). When the tank runs dry inside a burn interval, CORE-06 R7's conditions on that interval, including its length, apply up to exhaustion only. The rest of the interval is a coast interval that starts at `T = propellantExhaustedAt()` from the state `at(T)` returns, with 30 days when `μ = 0`; CORE-06 R6 applies after `T` only up to 6 h from ignition. This settles the decision below to leave the guarantee as in C1.
  Rationale: the requester's decision on the verifier's proposal in R001 and on the planner's addition. A tank that runs dry ends a burn just as a command does, so it starts a new arc; making R6 hold from ignition instead would need precision that the game loses at each commit. The record is in the task spec, "Change requests".
  Date/Author: 2026-12-25, requester; recorded by the planner.

- Decision: a coast with k above about 10^24 is calculated as the straight line r₀ + v₀·t.
  Rationale: gravity then changes less than 10^-17 of anything, so the line is the exact motion to far below a rounding, and |v₀|² is not needed. The choice depends on the anchor only, so no jump can appear along a coast.
  Date/Author: 2026-12-25, implementer.

- Decision: leave the guarantee after exhaustion as in C1 (false once the burn interval is longer than 6 h) until the requester decides the verifier's CR-1 (proposed, in R001).
  Rationale: R5 and CORE-06 R7 read differently, only the requester may change the contract, and the suite accepts either.
  Date/Author: 2026-12-25, implementer.

- Decision: `HopCoast`, `HOP_MICROS` and `REANCHOR` carry `@Deprecated`. This replaces the next decision.
  Rationale: R001 D4. The verifier compiled the accepted suites with the annotations in place and found that they still compile.
  Date/Author: 2026-12-25, implementer.

- Decision (replaced): `HopCoast`, `HOP_MICROS` and `REANCHOR` are deprecated in prose, without `@Deprecated` or `@deprecated`.
  Rationale: `docs/verification/CORE-12/suite.md` says that suite compiles with `-Xlint:all -Werror`; either tag would turn its uses into errors. This is inferred from that record, not from the suite.
  Date/Author: 2026-12-24, implementer.

- Decision: `PreparedCoast` in `spacemod.orbit` is public but documented as internal; `Coast` is a thin wrapper.
  Rationale: `spacemod.flight` may depend only on `spacemod.orbit`, and flight, events and trajectories must share one function.
  Date/Author: 2026-12-24, implementer.

- Decision: lengths and times are scaled by exact powers of two, and `StrictMath.cbrt` replaces the prototype's `Math.cbrt`.
  Rationale: no extreme input overflows on the way, and results do not depend on the platform's intrinsics.
  Date/Author: 2026-12-24, implementer.

- Decision: no 1 µs margin when deciding whether an interval holds a periapsis passage for `bound`.
  Rationale: with a tiny periapsis distance the margin would loosen `minDistance` beyond R6's 10^-8.
  Date/Author: 2026-12-24, implementer.

- Decision: a craft of an earlier build whose orbit time is later than the clock still starts with "accuracy lost" true.
  Rationale: PERSIST-01 R7 and R10 require it, and CORE-14 replaces only what they say about hops and the 2^53 limit.
  Date/Author: 2026-12-24, implementer.


- Decision: compute from a prepared orbit relative to periapsis (`prototypes/CORE-14/LongCoast.java`), not by removing whole periods and then calling `KeplerPropagator`.
  Rationale: the second keeps the old engine's jumps between code paths, loses its high-precision finish when the remaining time exceeds 30 days (long periods and escapes), and would need another one. The first is one path for every conic, more accurate, and about three times as fast for a query. The second was considered but not prototyped.
  Date/Author: 2026-12-24, planner.

- Decision: leave `KeplerPropagator`, `ExactPropagation` and `BodyCatalog` as they are.
  Rationale: the propagator is within a few nanoseconds of its speed limit and has a held-out verification set. The Earth and the Moon are by definition where the catalog puts them, so their 82 m and 0.6 m after 146,000 years do not affect craft, and moving them needs a reason.
  Date/Author: 2026-12-24, planner.

- Decision: `FlightPath` uses the same function for its coasts.
  Rationale: a planned coast of years must be guaranteed, and it must equal the flown coast bit for bit.
  Date/Author: 2026-12-24, planner.

- Decision: the guarantee depends on the saved state only.
  Rationale: the evidence shows no dependence on time, and property P4 of CORE-07 (a lost guarantee never returns) then holds by construction.
  Date/Author: 2026-12-24, planner.

- Decision: keep `HopCoast`, `KeplerCoast.HOP_MICROS` and `Segment.Cause.REANCHOR`, deprecated and unused.
  Rationale: `./gradlew build` compiles the accepted suites in `acceptance/`, which the implementer may not edit. Their `suite.md` records say that they use `HopCoast`, so removing it would stop them compiling. `CoastingOrbit.advanceTo` is removed even so: a method that must do nothing invites misuse.
  Date/Author: 2026-12-24, planner.

- Decision: the clock limit is 2^62 µs and the file `Format` stays 1.
  Rationale: 2^62 leaves room to add durations without overflow. The layout does not change, and an older build refuses a larger clock.
  Date/Author: 2026-12-24, planner.

- Decision: `at(T)` is computed once for each interval and reused; `PreparedCoast.passesPeriapsisWithin`, which only the old check of the coast after exhaustion used, is removed. That check is gone: the coast of under a microsecond to `T` cannot leave the range that the burn has just been checked for.
  Rationale: one coast function, and no second set of range rules for it.
  Date/Author: 2026-12-25, implementer.

## Outcomes & Retrospective

Candidate C4 (2026-12-25) is C3's production code on the contract with CR-2, with `DryTankDiveTest` added and `docs/powered-flight.md` corrected.
`build` (691 core and 127 mod tests), `:core:check :core:slowTest` (13), the 82 game tests, the server smoke run and `restart-check.sh restart` and `far` pass. P9 and the JMH cost figures were not measured again, because the machine was busy (load average about 7) and no production code changed since C3; C2's figures below stand.

Candidate C3 (2026-12-25) implements CR-1 in `FlightPath`. Four new tests in `CoastUsersTest` fail on C2.
`build` (689 core and 127 mod tests), `:core:check :core:slowTest`, the 82 game tests, the server smoke run and `restart-check.sh restart` and `far` pass. P9 and the JMH cost figures were not measured again: no propagator or coast calculation changed. The figures below for C2 stand.

Candidate C2 (2026-12-25) corrects the defects R001 found in C1. The figures below still hold; the random cases are now 200,000, with the fast, nearly radial family added. In hindsight the test families followed the spec's list by name and not the edges of the supported coast: "near-radial" was sampled only up to twice the escape speed.

Measured for C2 on a quiet machine (load average about 2): P9's `envelope` 473.6 ± 0.5 ns (limit 518.8), which closes the open point about P9 below; `at` 128 ns within 30 days and 148 ns at 100,000 years; `of` 1.15 µs.

Candidate C1 (2026-12-24) implements R1 to R11.

- Accuracy: the worst of 180,000 random cases and a targeted search used 0.19 of R2's limit, at any time up to the clock limit. S1 and S2 stay below 52 of 2,048 units.
- Saved states: on a dedicated server, 100 craft with `Time` 0 and the clock at 2^62 µs start, tick in 0.6 ms on average, stop at the limit and restart with every saved number unchanged (`tools/persist/restart-check.sh far`).
- Cost: `at` about 0.2 µs, `of` about 1.5 µs, 100,000 years away 1.08 to 1.16 times the cost within 30 days.

Open: P9 could not be measured, because other work kept the machine's load average near 16. There main's own propagator classes read 670 to 1,250 ns, with this branch's no different within the noise. `KeplerPropagator` and `PreciseLeg` differ from main only in the visibility of some members, so no change is expected. A P9 figure needs a quiet machine. CORE-06 R8's ceilings hold (`CostTest`). The accepted suites were not run, because this worktree does not contain them. No world written by main's build was opened; the file's layout and writer are unchanged.

## Context and Orientation

The repository has a headless library, `core/`, which knows nothing about Minecraft, and the mod, `mod/`, which uses it. Universe time is a `long` number of microseconds. `μ` is a body's gravitational strength. A two-body orbit is an ellipse, a parabola or a hyperbola; its eccentricity `e` is 0 for a circle, below 1 for an ellipse, 1 for a parabola and more for a hyperbola. Periapsis is its nearest point to the body, apoapsis its farthest; both are called apsides. Double-double arithmetic represents a number as the sum of two `double` values and gives about 31 digits.

In `core/src/main/java/spacemod/`:

`orbit/KeplerPropagator.java` moves a state by a number of seconds. `orbit/PreciseLeg.java` holds a private double-double record `DD` and a double-double `stumpff`; the Stumpff functions c0 to c3 generalise sine and cosine to all three kinds of orbit. `orbit/StumpffFunctions.java` is the `double` version. `orbit/MicrosecondPropagation.java`, public as `motion/ExactPropagation.java`, moves a state by whole microseconds. `motion/HopCoast.java` is the 30-day rule. `motion/CoastResult.java` is a success (state and `accuracyGuaranteed`) or a failure (reason and message).

`flight/FlightPath.java` gives the state of a craft with burns. Its private methods `coast` and `evaluate` call `MicrosecondPropagation`. The coast after the tank runs dry starts between microseconds, so its duration is passed as two `double` values, the second holding what the first rounds off. Package `spacemod.flight` may depend only on `spacemod.orbit` and the JDK.

`trajectory/KeplerCoast.java` presents a coast to the event search: `at`, `segment`, and `bound` (the least and greatest distance over an interval). `events/Apsides.java` lists its apsides, taking one conic for each 30-day segment and a period in `double`.

In `mod/src/main/java/spacemod/`: `coast/CoastingOrbit.java` holds a craft's anchor; `advanceTo` hops it. `universe/Universe.java` has `MAX_CLOCK_MICROS` (2^53) and `advanceAnchors`, which `clock/ClockTicks.java` calls every tick. `client/SkyState.java` line 103 hops the client's copy. `universe/UniverseFile.java` and `universe/UniverseStartup.java` check saved times. `craft/CraftCommands.java` prints `record`. `craft/CraftEntity.java` also refers to the hop rule.

## Plan of Work

### Milestone 1: the coast function

Make `DD` and `stumpff` in `PreciseLeg` package-private and change nothing else there. Add a final class `PreparedCoast` in `spacemod.orbit`, from the prototype's `LongCoast`. It must be public so that `spacemod.motion` and `spacemod.flight` can use it; document it as internal.

Construction works out, in double-double from the exact doubles of the state: α = 2/|r₀| − |v₀|²/μ, the angular momentum, the eccentricity, the periapsis distance, the unit vectors towards periapsis and a quarter turn ahead of it, the time from periapsis to the start, and the period. The constants used by queries are then rounded to `double`; the two times stay double-double. A query forms the time since periapsis in double-double, removes the nearest whole number of periods, rounds once, and solves Kepler's equation from periapsis with a bracketed iteration and a final correction smaller than one rounding.

Differences from the prototype: exactly radial states are refused by CORE-01's exact test, which the engine already has; call that rather than write another, and widen its visibility only. Give failures with CORE-01's reasons and order. Take the anchor's and the target's instants separately, so that their difference cannot overflow: form each in double-double and subtract. Offer a second query taking a duration as two `double` values, for `FlightPath`. Limit the iteration and return `NUMERICAL_FAILURE` when it does not end or a result is not finite. Remove the prototype's step counters.

Add `spacemod.motion.Coast` as R1 gives it, and tests: a table of cases made with at least 40 digits by the prototype's `Ref` or by `tools/reference/generate_reference.py`, over every family in the spec's acceptance criterion 1; S1 and S2; the flag at each limit; failures; `Long.MIN_VALUE` and `Long.MAX_VALUE`; threads. At the end `Coast` is complete and nothing uses it yet.

### Milestone 2: trajectories, events and flight

Rewrite `KeplerCoast` over one `PreparedCoast`: one segment, no hop list, no lock. `bound` takes the least distance from the two ends, or the periapsis distance if a passage lies in the interval or within a microsecond of it, and the greatest from the apoapsis or the farther end; widen both by 1e-9 as now. `prototypes/CORE-14/search/KeplerCoast.java` shows it.

In `Apsides`, take the conic once from the anchor. Compute each instant from the double-double period and periapsis time, as `apsis` in the prototype does, and keep the present rules for `e < 10⁻³`, parabolas and hyperbolas, and the 1e-9 tolerance of the distance. Leave out apsides at instants without a state. `EventSearch` and `EventSchedule` should need no change; check the look-ahead in `EventSchedule` (`LOOK_AHEAD`, 10^15 µs) with a coast that has one endless segment.

In `FlightPath`, use `PreparedCoast` for both coasts when `μ > 0`. Keep one prepared coast for each interval, made on first use, as `integrators` does for burns. After exhaustion the least distance and top speed still feed CORE-06 R7's table: take the least distance from the prepared coast. Check how `PoweredTrajectory` bounds a coast interval and that it stays true for long ones.

Update the development tests that assert hops: `ProvidersTest`, `ExtremumApsidesTest`, `CrossingsTest`, `SmoothnessTest`. `HopCoastTest` stays.

### Milestone 3: the mod

`CoastingOrbit` holds a `Coast` for its anchor and loses `advanceTo` and `HOP_MICROS`; keep `unsigned`, because saved data turns −0.0 into 0.0 and the saved anchor must be the one in use. Remove `Universe.advanceAnchors`, its call in `ClockTicks`, and the call in `SkyState`. Set `MAX_CLOCK_MICROS` to `1L << 62`. Check every sum with the clock for overflow, chiefly `Clock + 50,000`. In `CraftCommands`, `state_guaranteed` follows the new flag. Update `CoastingOrbitTest`, `KeplerCoastEquivalenceTest`, and the game tests `PersistGameTests` and `OrbitGameTests`.

Add tests: a saved world with `Clock` 2^62 and `Time` 0 loads and ticks; a file from before this change loads with the same numbers; the anchor is unchanged after ticks and a save.

### Milestone 4: evidence and candidate

Measure cost with JMH beside `PropagatorBenchmark`: preparing, and queries within 30 days and at 100,000 years. Run CORE-01's `envelope` benchmark as well, to show that P9 has not moved. Update the four documents of R11 and `motion/package-info.java`. Run a targeted search like the prototype's `Climb` against the real class. Then commit `CORE-14: candidate C1`.

### Milestone 5: the guarantee after the tank runs dry (CR-1)

In `FlightPath`, treat the rest of a burn interval after the tank runs dry as a coast interval that starts at `T = propellantExhaustedAt()` from the state `at(T)` returns, bit for bit:

- Find `T` for the interval with the search that `propellantExhaustedAt()` uses, so that the two cannot differ. Evaluate the interval at `T` once, as now (thrust to the exact instant of exhaustion, then the coast of less than a microsecond to `T`), and keep that state.
- For `t > T`, use the code of an ordinary coast interval from that state: one `PreparedCoast` when `μ > 0`, `straight` with its 30 days when `μ = 0`. The separate path for the coast after exhaustion, with its own checks of distance, speed and time scale, goes away for `t > T`.
- The flag for `t > T` is that of the interval at `T`, with CORE-06 R7's length and turn measured to `T`, and that of the coast.

Development tests:

- For `t > T`, `at(t)` equals `Coast.of` of the state at `T`, and a new path anchored at `T`, bit for bit. Include exhaustion between microseconds, `T` equal to the end of the burn, and queries in any order.
- These fail on C2: a tank that is dry after a minute of a burn command lasting years keeps the flag; without gravity it keeps it for 30 days from `T` and no longer.
- A burn that thrusts for more than 6 h still loses the flag at once.
- CORE-06 R6, measured from ignition, still holds up to 6 h, and S1 holds across `T`.

Update "Supported range" and the accuracy paragraph below it in `docs/powered-flight.md`, and the parts of `docs/orbit-engine.md` that describe the coast after exhaustion, if any. Then commit `CORE-14: candidate C3`.

### Milestone 6: the contract with CR-2

CR-2 changes no production code. What it needs:

- A development test of CORE-06 R6 on dives, unless one exists: retrograde burns that run dry and then fall towards the centre, measured from ignition against finer integration, within 6 h and at time scales of 100 s or more. Every state there keeps the guarantee and R6's table limits. `CoastUsersTest.theCoastAfterThePropellantRunsOutIsAccurate` is not enough: it stays in low orbit and measures from just after `T`, not from ignition.
- In `docs/powered-flight.md`, the accuracy paragraph below "Supported range" cites CR-2 in this ExecPlan. Point it to the task spec.
- Record the new contract revision at the top of this plan, run the commands under "Before the candidate", and commit `CORE-14: candidate C4`.

## Concrete Steps

Work in the node's worktree, from its root. If `java` is not found, set `JAVA_HOME` to a JDK 21, for example `/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home`.

To see the drift and the new method's error (a few seconds):

    prototypes/CORE-14/run.sh Reproduce 1,100,1000

Expected for the first orbit after 1,000 years (hops, one call, prototype, in metres):

    Earth 400 km                  41.9 |     0.165 |  6.17e-09

After each milestone:

    ./gradlew :core:check
    ./gradlew :mod:test

Before the candidate:

    ./gradlew build --continue
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop
    ./gradlew :core:jmh
    tools/persist/restart-check.sh restart
    tools/persist/restart-check.sh far

`./gradlew build` also runs the accepted suites under `acceptance/`. Tests there that assert 30-day hops or the 2^53 limit will fail, or may not compile if they call `advanceTo`, until this node's verifier changes them (spec, acceptance criterion 8). Do not read or edit them. State in the candidate's message which tasks failed and why.

## Validation and Acceptance

The node is accepted through an independent suite (level V1). For development, success is:

A test propagates low, elongated, lunar and solar orbits to 1, 1,000, 100,000 and 146,000 years and finds every error within R2's limits, with no rise from the first time to the last. The same test fails with `HopCoast` in place of `Coast`.

In a dedicated server, a craft is placed in orbit and its `record` noted. After a restart, and with the universe file's `Clock` moved 100 years ahead on a copy of the world, `anchor_time` and `anchor_state` are as noted, `state_guaranteed` is `true`, and the server's tick time is ordinary.

## Idempotence and Recovery

Every step can be repeated. The probes compile into a temporary directory and leave the tree alone. Test saved worlds on copies only. A world saved by the new build opens in the old one while its clock is at most 2^53; the old build then starts hopping again.

If a targeted search finds an error above the limit, do not loosen a test: find the term that loses precision. If a requirement proves wrong, record `CR-<n> (proposed)` here with evidence and stop the dependent work.

## Artifacts and Notes

`prototypes/CORE-14/README.md` holds the measurements and says how to repeat each. `Climb` prints the parameters of the worst case it finds, which can seed the implementer's own search.

## Interfaces and Dependencies

No new dependency. In `core/src/main/java/spacemod/motion/Coast.java`:

    public final class Coast {
        public static Coast of(AstroState anchor, double mu);
        public AstroState anchor();
        public CoastResult at(long t);
    }

`core/src/main/java/spacemod/orbit/PreparedCoast.java` is internal to `core` and shaped by the implementer. It needs: construction from a `StateVector` and `μ`; the state at one `long` instant given another, and after a duration of two `double` values; whether the coast is supported; the periapsis and apoapsis distances; whether a periapsis passage lies in an interval; and the instant of the k-th apsis.

Later nodes that build on this: TIME-02 (warp uses these coasts and the clock limit), CORE-05 (each change of central body starts a new saved state) and BODY-03 (may move the Moon).

---

Revision 2026-12-24 (planning): first version.

Revision 2026-12-25 (planning): CR-1 approved and written into the task spec, with a new arc when the tank runs dry; Milestone 5 added for it.

Revision 2026-12-25 (planning): CR-2 written into the task spec after its cause review; Milestone 6 added for it.

Revision 2026-12-25 (implementation): Milestone 6 done; contract revision, evidence and outcome of candidate C4 recorded.
