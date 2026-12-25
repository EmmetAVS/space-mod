# CORE-14 acceptance suite — freeze record

Suite revision: acceptance/CORE-14/v7
Contract revision: 18a48d4433ba67c3eec8b71ff2a36ec8dcf4671b

- Node: CORE-14 (long-duration coasting accuracy). Spec:
  `docs/tasks/CORE-14-long-duration-coasting.md`, with the contract documents it lists.
  Verification level V1.
- Tag `acceptance/CORE-14/v7` on commit `f109e6e3c90123cc6ed26c0d79d4e0102dfc201e`. v1 was frozen before the first evaluation, on
  commit `3564ee05beedee0f49af65130dc005c2e591518b`; see "Versions".
- Sources: `acceptance/src/test/java/core14/`, `acceptance/src/test/resources/core14/`,
  `acceptance/core14/`, and the changed assertions of four accepted suites (below). The shared
  `acceptance/build.gradle.kts` is unchanged; the rest is wired by an init script.
- Manifest: `acceptance/CORE-14.MANIFEST.sha256`, SHA-256 of the manifest file `2347e2e7ed3a38fe33e2b2553d844e51839c5da784b2ec8a0d0f3fe3eafdaca2`.
- v1 frozen 2026-12-25 by the verification agent (session verify-CORE-14). Candidate C1 (`814ac80`) had
  been committed by then. It had not been built or run, and neither its diff nor its message had
  been read.
- v5 frozen 2026-12-25. Candidate C3 (`24a5a56`) had been committed by then. It had not been built or
  run, and neither its diff nor its message had been read; the subject lines of it and of the commit
  before it were seen just after the tag.
- v6 frozen 2026-12-25, after C3's message (which proposes CR-2) had been read and while C3's v5 run had
  only started its first task. That run was stopped and nothing from it is used.
- v7 frozen 2026-12-25, after CR-2 was approved. No candidate contained the new contract revision then. A v6
  run of C3 had been stopped in its first task; nothing from it is used.

How to run it: `acceptance/core14/README.md`. Restore all of `acceptance/` from the tag.

## Versions

**v7 (2026-12-25)** follows CR-2, approved at contract revision `18a48d4`: after `T`, CORE-06 R6 applies only at
instants where the time scale at `|r|` is at least 100 s. The table's limits stay.

- `AfterExhaustionTest`'s second case required R6 inside 100 s. It now dives to 500 km, 50 km, 6.6 km, 1 km and
  200 m and requires R6 wherever the time scale is at least 100 s again: on the way in, on the way out, at the
  edge of 100 s and over later revolutions up to 6 h. At the passes themselves it requires the flag only.
- No other test changes.
- Validation, on `main` at `18a48d4` with `standin=quick` and `users=true`: all 1,064 cases of CORE-06 v4 with
  this file run, and only the dependency check fails, as before.

**v6 (2026-12-25)** corrects v5 and CORE-06's suite, which both allowed wider limits after exhaustion than the
contract does. The spec's "Supersedes" lists "R6, the limits for `t` after an exhaustion inside the interval", and
the statement that replaces them names none, so R6's table applies after `T`, up to 6 h after the start of the
interval. v5's interpretation to the contrary, and its sentence that CORE-06 v3's limits stay, were wrong. C3's
message, with its CR-2, is what led the author to read the passage again; the reason is the spec's text.

- CORE-06 v4: `C.assertWithinR6` has one set of limits.
- New `core06/AfterExhaustionTest` (2 cases), in CORE-14's manifest and in that package for CORE-06's reference:
  R6 after `T` where the time scale is at least 100 s, and on dives to 500 km, 50 km and 6.6 km from the
  Earth's centre, where it is shorter. Inputs are found by the reference alone.
- Validation, on `main` at `53a399b` with `standin=quick` and `users=true`: CORE-06 v4 and the first case pass
  (1,064 tests run, with the dependency check failing as before). The dive case fails there at 6.6 km
  (1.68 × 10⁻⁵ m/s against 1.02 × 10⁻⁵): that stand-in integrates burns as `main` does.
- That 6.6 km case can be met: the exact state at `T`, rounded to `double` and coasted exactly, is off by at
  most 6.4 × 10⁻⁷ m/s there (20 neighbouring burns). Deeper it cannot: the same floor is 2.8 × 10⁻⁵ m/s at 1 km
  and 5.6 × 10⁻⁴ m/s at 200 m, against limits of 1.1 and 1.2 × 10⁻⁵. No case goes that deep.

**v5 (2026-12-25)** follows the requirement change CR-1, approved at contract revision `53a399b`: after the tank
runs dry inside a burn interval, the rest is a coast interval that starts at `T = propellantExhaustedAt()` from the
state `at(T)` returns, and the burn interval's conditions apply up to exhaustion only.

- New class `DryTankTest` (7 cases), written from the changed spec.
- `UsersTest.coastAfterTheTankRunsDry` is gone. It accepted either flag beyond 6 h, and it compared states after
  exhaustion with the exact motion after fitting a time-scale factor. Both are replaced: the flag is required
  either way, and states are bit for bit those of `Coast` from `at(T)`, with R2 measured from that state.
- The stand-in `FlightPath` follows CR-1, also without gravity, and has two wrong forms (`core14.usersMode`). It also
  had lost the earlier intervals' flag through a burn; fixed.
- No other test, limit, range or accepted suite changes. CORE-06 v3's limits after exhaustion stay: R6 "still
  applies for the 6 h to which the guarantee was limited" (CR-1).

**v4 (2026-12-25)** corrects the reference after the first run of C2. No tolerance, sampled range or expected behaviour
changes. For `k = |r0| |v0|^2 / mu` above about 1.4 × 10^17 the reference returned wrong states: its first
bracket for the root was about `4 sqrt(k)` in hyperbolic angle, the exponent of e to that power overflowed an `int` in `Big`,
and the check of the bracket passed on the overflowed number. The bracket now starts at the refined end, and an exponent
that does not fit is an error instead of a wrong number. The evidence does not use the candidate:

- a separate 400-digit script in Python (another formula, solved by bisection) gives other states than v3 on all 24
  inputs that v3 reported, and the same as v4;
- on 3,999 random near-radial escapes, 127 of them with `k` above 10^17, v4 and that script (at 160 digits) round to the
  same doubles;
- the new case `ReferenceTest.javaReferenceReturnsTheTimeOnNearRadialEscapes`, which recovers the elapsed time from the
  classical anomalies, fails on v3's reference and passes on v4's.

v3's sentence about v2's reference, that "it never returned a wrong state", was therefore wrong for v2 and v3. The exact
stand-in could not show it, because it uses the same reference. By now the author had also read C2's commit message and
its changes to `docs/`. The runs on the exact stand-in were not repeated.

**v3 (2026-12-25)** changes `ModCoastTest.coastingOrbitIsTheCoast` only; every other file is as in v2. The test compared
`CoastingOrbit` with a `Coast` made from the state given to its constructor. R5 says "for its anchor", and
`CoastingOrbit` has stored `-0.0` as `0.0` since before this node (`main` does the same), because NBT does. The test now
uses `CoastingOrbit.anchor()`, and requires that to equal the given state as numbers. The author read
`CoastingOrbit` on `main` and on C1, and C1's changes to `HopCoast` and `Segment`, to settle this and the wording of R9.

**v2 (2026-12-25)** corrects v1 after the first run of C1. The author had by then read C1's commit message and its changes
to `docs/`, and its diff of `KeplerPropagator` and `PreciseLeg` (to decide on CORE-01's held-out set), and no other source
of the candidate. The changes follow from the contract, not from what C1 does:

- `UsersTest.coastAfterTheTankRunsDry` required the guarantee throughout a burn interval of 1,000 years. The contract is
  ambiguous there: R5 says the coast after exhaustion inside a burn interval meets R3, but "Other intervals keep their
  limits" keeps CORE-06 R7's 6 h for a burn interval. v2 requires the guarantee within the 6 h and accepts either value
  beyond. R2 is still required throughout. The ambiguity is raised as CR-1 in the reports.
- `TrajectoryTest`: the apsides of a path that comes too close required no periapsis after the exact instant of the
  failure. R1 lets the failure start up to 1 ms late, so a periapsis due within that 1 ms is now accepted if the coast
  has a state there. No other apsis is affected.
- `Paths.draw`, near-radial family: `|r0| / q` goes to 10^18 instead of 10^9. v1 tested the instant of the failure on such
  paths, but not R2, a gap in the cover of criterion 1.
- The reference: 384 bits instead of 256, and a checked bracket for its root, which the longer range needs; before,
  it stopped with an error on some of the new paths. It never returned a wrong state. On random coasts with
  `|r0| / q` from 10^8 to 10^18, its passage instants and distances agree with a separate 150-digit closed form in Python
  to the rounding of a `double`.

All 102 cases pass on the exact engine again (0.02 of the samples). The wrong engines under "Validation" were run on v1 and
not repeated. The other four suites are as tagged with v1.

## Coverage

| Spec | Criterion | Cases |
| --- | --- | --- |
| R1 API, own instant, failures and precedence, exact elapsed time, determinism | 2 | `CoastTest`, `ReferenceTest` |
| R2 accuracy | 1 | `AccuracyTest`: seven families about each of the Sun, the Earth, the Moon and other `μ`; random instants, passages, half periods, the marked years and the clock limit; then a search from the 24 worst. `ReferenceTest`: 384 cases of the second reference. Reports by elapsed time in `build/reports/core14/accuracy-*.txt` |
| R3 flag | 2 | `CoastTest.theFlagAtEachBound`, and every state of the other tests |
| R3 S1 and S2, K = 2048 | 3 | `SmoothnessTest` |
| R4 | 4, 6 | `UsersTest.oneStepManyStepsAnyOrderAndThreads`; `ModCoastTest`; `Core14Test.savedStatesStayAThousandYearsOut` |
| R5 | 4 | `UsersTest` (`KeplerCoast`, `FlightPath` before, between and after burns, changes of body); `DryTankTest` (`FlightPath` after exhaustion); `ModCoastTest` (the mod's `CoastingOrbit`) |
| CR-1: CORE-06 R4, R6 and R7 and CORE-11 R3 as replaced | 4 | `DryTankTest`: the new arc and the arcs after it, with and without gravity; failures; the flag before and after 6 h, at the turn-angle bound, for an unsupported state at `T`, along a coast that leaves the burn's distance and time-scale bounds, after an earlier interval outside the range; CORE-06 R5.1 to R5.3 across `T` |
| R6 | 5 | `TrajectoryTest` |
| R7 | 6 | `Core14Test.aHundredCraftAnAgeFromTheClock`; PERSIST-01's `ClockLimitTest`, `DamageTest` and `AccuracyTest` as changed below |
| R8 | 6 | `EarlierTest.existingOrbitsHardlyMove`; `Core14Test.aWorldOfTheApprovedBuild` |
| R9 | 7 | `EarlierTest` (`KeplerPropagator`, `ExactPropagation`, `HopCoast` and `BodyCatalog` bit for bit against `b0e576f`); `ShippedClassesTest`; CORE-13's suite |
| R10 | 7 | `core14Performance`; CORE-11's `core11Performance` for P9; CORE-06's `CostTest` for its R8 |
| R11 | — | read by hand at evaluation |
| Everything else | 8 | `./gradlew build`, `:mod:runGameTestServer`, and the suites of CORE-06, 07, 11, 13 and PERSIST-01 |

## Case counts

| Part | Cases |
| --- | --- |
| `AccuracyTest` | 28 |
| `SmoothnessTest` | 18 |
| `TrajectoryTest` | 26 |
| `UsersTest` | 13 |
| `DryTankTest` | 7 |
| `core06/AfterExhaustionTest` (in CORE-06's test tree) | 2 |
| `CoastTest` | 13 |
| `ReferenceTest` (384 fixtures) | 4 |
| `EarlierTest`, `ShippedClassesTest` (`core14Test`) | 7 |
| `ModCoastTest` (`core14ModTest`) | 2 |
| `Core14Test` (`core14ServerTest`) | 3 |
| `core14Performance` | 4 averages, 1 ratio, 1 search for a slow call |

A case is a JUnit test; most cover thousands of coasts. The build runs the first seven rows with a tenth of the samples
(`core14.effort` 0.1); `core14Search` runs them with 5.

## Changes to accepted suites

Only assertions of statements that the spec lists under "Supersedes", each to CORE-14's text.

**CORE-06**, tag `acceptance/CORE-06/v4`, manifest `c33ccf7f8da956c90c238a36be066358896b4faf63bfef20edd9bf7e7a852525`

- `CoastTest.assertIsCore01` and `MultiIntervalTest.checkInterval`: a coast interval is that of `Coast` with the state at
  the boundary as its anchor, instead of `ExactPropagation` (R5).
- `C.assertWithinR6` (v4): after exhaustion, R6's table limits and not `1 m` and `1e-3 m/s` (R6, superseded).
- `RangeFlagTest.coastsFollowCore01`: the expected flags follow R3 and are written out; a circular coast of 40 days is
  guaranteed now.

**CORE-07**, tag `acceptance/CORE-07/v3`, manifest `24d26dc4bddb3d9544cb3b513a4bdd76f129723c930b5af97721403dbe7c94c1`

- `ProviderTest`: the rule is `Coast` instead of `HopCoast` (R5); one segment to `Long.MAX_VALUE` (R6); no failure allowed
  beyond 2²⁰ hops (R1, R6); a coast that recedes beyond 1.5 × 10¹³ m stays guaranteed and in the smooth range (R3).
  Removed: re-anchoring at a hop is bit-identical.
- `ApsidesTest`: expected apsides come from the one conic of the anchor, and the exception near hop boundaries is gone (R6).
- `ScheduleStateTest.predictableUntil`: the receding coast is predictable without end (R3).
- `ErrorsTest`: removed "coast bound past its segment", which no `long` can be.
- `LateHopTest.slowCrossingsNearAnApsis`: a check of the suite's own setup required more than two changes of side. They
  came from the jitter of the superseded coasts; a smoother coast has fewer. It requires one.
- `ApiTest`, `ScheduleTest`, `SplitShiftTest`: only `@SuppressWarnings("deprecation")`.

**CORE-11**, tag `acceptance/CORE-11/v4`, manifest `bd33be1ffaf0ec3bdc197bb256b84de2541d0ecd4d2b77e0bca4618c08a18ba0`

- `UsersTest`: coast intervals of `FlightPath` and their failures follow `Coast` (R5).
- `CoastingOrbitTest`: `stateAt` follows `Coast`; the parts on `advanceTo`, which is removed, are gone; the class refers
  to `Coast` and not to `HopCoast` (R5).

**PERSIST-01**, tag `acceptance/PERSIST-01/v4`, manifest `709d15b17973865a44f79235ed3478adb810a8c352cd8d274f2a7462a9a93a32`

- `Universe.MAX_CLOCK` is 2^62 (R7), which moves the limits of `DamageTest`, `ClockLimitTest` and the file checker.
- `Coast.assertCoasting`: states from `Coast`, and the saved anchor is the one last set, bit for bit (R4, R5).
- `RestartTest`: every stored anchor is unchanged, instead of `Clock − Time` within one hop (R4).
- `AccuracyTest`: time passing never sets "accuracy lost"; a saved true value stays (R7).
- `README.md`: the two mentions of `HopCoast` and 2^53.

CORE-13's suite has no superseded assertion and is unchanged. `HopCoast`, `KeplerCoast.HOP_MICROS` and
`Segment.Cause.REANCHOR` are deprecated now and the shared build script makes warnings errors, so
the core07 tests that name them suppress that warning, and `core14.init.gradle` switches it off for the
suites of CORE-11 and CORE-13, which must be compiled with it applied.

## Interpretations

- Beyond the clock limit (elapsed times up to the difference of any two `long` values) R2 sets no figures.
  The suite only requires the right instant there, to a relative 10⁻⁶.
- At `T` itself the flag of a path whose state there is unsupported may be either: the coast from it has not
  begun.
- CORE-06 R6 after `T`, up to 6 h from the start of the interval, has the table's limits where the time scale at
  `|r|` is at least 100 s (CR-2); the wider ones are superseded.
- Without gravity the 30 days run from `T` for the coast after exhaustion, and from the burn's end for the arc
  after it. CORE-06 R7's margin of 1 % leaves 29.7 to 30 days open.
- CORE-07 R5.6 (at most 64 evaluations for each segment where nothing is near the threshold) is applied to two
  subjects about one centre. A coast against a body on rails about another centre is only reported.
- Grazing passages, within a few micrometres of a threshold or of the eccentricity threshold, are left out,
  because which side they are on is decided by rounding.
- R10's "no single call takes more than 1 ms because of its inputs": each call is timed, slow ones again up to
  20 times, and the fastest counts, so that pauses of the machine do not.
- R8's "every saved number unchanged" is applied bit for bit to everything except a craft's attitude, for which
  PERSIST-01 R4's 10⁻¹² applies.
- "Loading and ticks take no longer" (R7) is measured on servers against the same 100 craft saved at the clock
  itself, with an allowance for a busy machine.
- The held-out set of CORE-01 is rerun only if `KeplerPropagator` or a class it uses changed beyond the
  visibility of members; decided from the diff at evaluation.

## Validation

No candidate was used. The suite was tried on `main` at `b651ef2` with engines written by the verifier
(`acceptance/core14/standin/`).

- **References.** The 115-digit reference in Java and an independent 110-digit generator in Python, checked at 150 digits,
  agree on 384 cases to a relative 2.3 × 10⁻⁵⁸.
- **Exact engine** (the rounded reference, with a `KeplerCoast`, `Apsides` and `FlightPath` that use it): all 102 cases in
  `core` pass, at 0.02 of the samples because it is slow. Its largest error is under 0.01 of the limits, so
  the limits leave room for a real engine.
- **Wrong engines**, all rejected (failed cases): 30-day hops (at least 30, run stopped early), the period in double precision (29), elapsed
  time in double seconds (43), the guarantee ending after 30 days (31), the minimum-distance instant 2 ms late (8), elapsed
  time that wraps around (1), and 4096 ε of noise on every third microsecond (51).
- **`main` itself**, without `Coast`: 32 of 38 cases on trajectories and flights failed before the run was stopped, because
  hopping over centuries is slow. On servers, `main` moves saved anchors, refuses a clock at 2^62 and fails each server case where
  CORE-14 differs from it; it passes the step in which nothing differs.
- **Changed suites.** CORE-06 and CORE-07 pass in full (1,529 cases) on an engine that removes whole periods exactly and
  calls CORE-01's propagator for the rest, except CORE-06's check that `spacemod.flight` depends on nothing else,
  which the verifier's `FlightPath` breaks. CORE-11's `UsersTest` passes on it. The changed tests of PERSIST-01 and
  `CoastingOrbitTest` compile but have only run against `main`, which fails them; no mod with CORE-14 has been run.
- **Performance gate**: runs, and fails the slow engine.

A failure at the first evaluation is checked against the contract for a suite error before it is reported against
the candidate.

For v5 the new and changed tests were tried again, on `main` at `53a399b` in the evaluation worktree. With
the updated stand-ins, `DryTankTest` and `UsersTest` pass with seeds 14 and 99. `usersMode=dry6h` (the 6 h limit
on the whole interval) fails 4 of `DryTankTest`'s 7 cases and `usersMode=drycore` (the coast from the unseen state
at exhaustion, and that core's flags) all 7. CORE-06 and CORE-07 pass on the new stand-in `FlightPath`, 1,529
cases, except CORE-06's check of package dependencies, as before. CORE-11 was not run again.

## Not covered

- Clients, and what is drawn.
- The spec's figures under "Limitations", which are estimates and not requirements.

## What the author read

- For v5, in a new session: the spec and CORE-06 at `53a399b`, the diff of that commit, the verification policy,
  report R002 (not R001 again), this record, the CORE-14, CORE-06, CORE-07 and CORE-11 suite sources named
  here, and the subject lines of the node branch. No implementation source, development test or ExecPlan.
  C3's message and diff were not read before the freeze.
- The spec; CORE-02 §3; CORE-04 §3 and §4; CORE-01's failure reasons and ranges; CORE-06, CORE-07, CORE-11,
  CORE-13, FLY-01, PERSIST-01 and PLAT-03 where the spec refers to them; `docs/verification/README.md`; the
  roadmap row of CORE-14; earlier suites, their freeze records and their build files.
- Public signatures (`javap`) of `core` and `mod` classes on `main`, and `core`'s public sources only through
  the build (`core14.init.gradle` extracts `b0e576f` from Git unread).
- Subject lines of commits on the node branch, seen while looking for candidates. No case was written from them.
- Not read: `prototypes/CORE-14/`, which exists on `main`; any ExecPlan, development test or implementation
  source; the node's worktree; C1's diff or message. This describes v1; "Versions" says what was read later.
