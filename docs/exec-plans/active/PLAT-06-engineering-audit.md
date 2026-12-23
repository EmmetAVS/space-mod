# Audit the finished mod nodes, the propagator's thresholds and CORE-01's reports

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node PLAT-06 (`docs/roadmap.md`), a `research` node at verification level `review`. There is no task spec: the roadmap's "Done when" is the requirement, and this plan restates it under Validation and Acceptance. The requester reviews the report.


## Purpose / Big Picture

The first audit, `docs/decisions/DR-003-engineering-audit.md`, searched the project for requirements loosened to fit an implementation, special cases that describe a defect, constants fitted to samples, duplicated logic, and decisions that later work would build on without good reason. It found twelve things, three of which had to be fixed at once. It also listed what it had not looked at. This node looks at the parts of that list which agents may read.

Afterwards the requester has one report, `docs/decisions/PLAT-06-engineering-audit.md`, and can decide from it alone, for each finding, whether to fix it now, put it in a named roadmap node, or leave it. The report also says what was checked and found sound, and what nobody has yet reviewed. To see it working, open the report and run any probe it cites with the command beside it.

This node changes no product code, no spec and no roadmap row. It proposes; the requester decides.


## Progress

- [x] (2026-12-23) Planning: scope fixed, mod code and `KeplerPropagator` read once, toolchain and probe method proven, first leads recorded.
- [x] (2026-12-23) Milestone 1: baseline `8069775` (the `main` commit merged in at the implementer's start; all line references are to it; `core/` and `mod/` are the same as at `faf83e6`). Tests green: 580 core, 125 mod, 48 game tests, 0 failures.
- [x] (2026-12-23) Milestone 2: thirteen mod specs checked against their code; coverage table is appendix B of the report.
- [x] (2026-12-23) Milestone 3: every threshold classified (appendix A). Probes over millions of states, scored against the 80-digit reference.
- [x] (2026-12-23) Milestone 4: R001 to R004 followed up (appendix C).
- [x] (2026-12-23) Milestone 5: findings confirmed, report written, final tests green (580 core, 125 mod, 48 game tests, 0 failures), candidate C1.
- [x] (2026-12-23) Candidate C4: `main` at `e3b351f` merged, tests run again (580 core, 125 mod, 55 game tests, 0 failures), report's opening brought up to date.


## Surprises & Discoveries

These come from planning, on `main` at `faf83e6`. They are starting points for the implementer, who confirms them before reporting them.

- Observation: a saved orbit with an extreme but well-formed time throws, or takes over a second to evaluate. `HopCoast.reanchor` calls `Math.subtractExact`, and nothing in `CoastingOrbit` or `CraftEntity.tick` catches `ArithmeticException`. FLY-01 R2 says the server keeps running when core cannot produce a state. PERSIST-01's approved spec (R9) accepts any `long` as a trajectory's `Time`, so such a file is "valid" there too. Only a damaged or edited save can hold such a value. The probe calls `CoastingOrbit`; the entity's tick has been read, not run.
  Evidence:

      oldAnchor t=-9223372036854775808: throws java.lang.ArithmeticException: long overflow
      oldAnchor t=-9000000000000000000: At in 1324.0 ms

- Observation: UI-02 R2 asks for apoapsis within 1 m and period within 0.01 s with no range. FLY-01 allows an apoapsis up to 1e12 m, where neighbouring values of the speed move the answer far more than that. `Placement.TOLERANCE` (1 mm) has no meaning there either.
  Evidence:

      apoapsis ra=1e+10 m: spread over 7 neighbouring speeds 0.0299 m, period 0.000500 s
      apoapsis ra=1e+12 m: spread over 7 neighbouring speeds 299 m, period 49.9 s

- Observation: committing a burn as one step per tick loses nothing that matters. 599 steps against one 29.95 s burn differ by less than 1e-8 m and 2e-10 m/s, with and without a 45 degree per second turn. Sound.

- Observation: calls near the near-radial distance rule are cheap for a craft falling towards the Earth: at most 0.52 ms in two runs. The 24 ms in report R003 concerns hyperbolas about a Sun-mass body.

- Observation: the propagator's restart threshold of 64 is not finely tuned on the committed fixtures. At 8 the worst error is about the same; with that trigger off, 7 of 360 deep flybys fail. The success checks also have more room than their comment claims: the largest anomaly-consistency ratio is 2.6e-3, where 1 fails.
  Evidence, worst error divided by its limit on `near_radial_flyby.csv`: 0.077 as shipped, 0.056 at 8, 0.569 with 7 failures when off.

- Observation: CORE-01's speed baseline does not reproduce. `docs/exec-plans/completed/CORE-11-exact-time-propagation.md` (Outcomes) records about 470 ns for the engine both before and after its change, against a baseline of 345.9 ns and a regression limit of 518.8 ns.

- Observation: in an agent's sandbox `:mod:test` fails one test, `StarCatalogTest.mapsAreAtLeast2048By1024AndNoticeIsBundled`, with "Can't create cache file!", because Java's default temporary directory is not writable. With `java.io.tmpdir` set as in Concrete Steps all tests pass. It is not a product fault.

- Observation (implementation): the near-radial rule returns `Success` for spans it must refuse when the minimum-distance fraction is close to 1, after about 12 s. The classifier refuses a bracket at `αΔ² ≥ 9.8`, short of π². Found by reading the constant, confirmed by `FractionNearOne` and cured in a copy by raising it to π².

- Observation (implementation): inside the supported range, near-radial hyperbolas with e just over 1 about bodies of μ ≥ about 5e15, starting under 1 km out, can exceed the accuracy targets (worst 1.70 times, the same at 160 digits), with every success check passing. The committed fixtures do not sample this corner densely.

- Observation (implementation): large differences between the two sides of a switch, up to 1e12 times the limit without the conditioning allowance, are nearly all ill-conditioning. Comparing variants with each other is not enough; score each against the reference.

- Observation (implementation): PERSIST-01's candidate C1 does not carry CTRL-02's infinite-fuel flag (its message says so). CTRL-02 was integrated during this audit.

- Observation (implementation): `pip` in the sandbox fails certificate checks through the system trust store; `--use-deprecated=legacy-certs` verifies with pip's own bundle instead. Used once to install the pinned mpmath 1.4.1 into a temporary environment.

## Decision Log

- Decision: no task spec.
  Rationale: the roadmap requires one for a `research` node only if it needs its own pass criteria. "Done when" already gives the report's form and content, and nothing is tested independently.
  Date/Author: 2026-12-23, planner.
- Decision: "done mod nodes" means the thirteen `impl` nodes that shipped code in `mod/`: PLAT-02, PLAT-03, SPACE-01, VEH-02, VEH-03, VEH-04, REND-04, REND-07, REND-10, BODY-02, UI-02, CTRL-01 and FLY-01.
  Rationale: VEH-01, REGION-01 and REGION-02 produced prototypes and reports, and DR-003 lists prototype code separately, outside this node. CTRL-02 and PERSIST-01 are in progress. Shaders, asset scripts and the harness are also separate items of DR-003's list. The report names all of these as unreviewed.
  Date/Author: 2026-12-23, planner.
- Decision: `docs/verification/*/suite.md` files stay unread.
  Rationale: DR-003 excluded them by rule together with the suites. CORE-01's reports R001 to R004 are in scope by the roadmap row and hold only disclosed cases.
  Date/Author: 2026-12-23, planner.
- Decision: audit one fixed commit.
  Rationale: CTRL-02 and PERSIST-01 are changing the same files. Line references need a fixed base, and their unfinished branches are not this node's business.
  Date/Author: 2026-12-23, planner.
- Decision: thresholds are studied on a generated copy of `KeplerPropagator`, never by editing `core`.
  Rationale: the copy cannot leak into the product, and `core` stays bit for bit what CORE-01 and CORE-11 accepted.
  Date/Author: 2026-12-23, planner.
- Decision: a finding is reported only with evidence of a consequence. Style and matters of taste are left out.
  Rationale: DR-003 was useful because it was short. Every weak finding costs the requester a decision.
  Date/Author: 2026-12-23, planner.
- Decision: the coverage and threshold tables live only in the report, as appendices.
  Rationale: two copies of a long table would drift. The report is committed, so an interrupted session still resumes from it.
  Date/Author: 2026-12-23, implementer.


## Outcomes & Retrospective

Nine findings: one to fix now (PERSIST-01, before its acceptance), five to schedule (a new node on CORE-01's propagator for two of them, PERSIST-01, DEPLOY-01, REND-08), two to leave, and one that needs the requester to measure speed again. All thirteen specs, every threshold and every item in CORE-01's reports have a row in the report's appendices. No product code, spec or roadmap row changed.

Planning and implementation both ran at the advanced tier, with no requester intervention before candidate C1. C2 corrects finding 4's recommendation, which the implementer found wrong while explaining it to the requester: checking a proposed remedy against the data belongs before the candidate. C3 records what `main` had taken up by then. C4 exists because `main` moved again before acceptance.

The mod specs gave little that was new: most leads had already been answered by a spec sentence or a later node. The two correctness findings in `core` came from the thresholds, one from asking why a constant was 9.8 and one from scoring random states against the reference rather than against another variant of the engine. A later audit of numerical code should start there. Checking `main` again before submitting mattered: CTRL-02 landed during the work and produced finding 1.


## Context and Orientation

The repository is a Minecraft 1.21.1 mod for the NeoForge loader. It has two Gradle projects. `core/` is plain Java with no Minecraft classes: orbits, time, frames, powered flight and event search. `mod/` is the game side. A "node" is one unit of work in `docs/roadmap.md`. Each has a spec in `docs/tasks/`, which is binding, and a finished plan in `docs/exec-plans/completed/`, whose Decision Log and Surprises sections explain its choices.

A "GameTest" is an automated test that runs inside a real, headless Minecraft server; they are in `mod/src/main/java/spacemod/gametest/`. Unit tests are in `mod/src/test` and `core/src/test`.

The mod's product code is about 5,700 lines without the GameTests in `mod/src/main/java/spacemod/`: `clock` (universe time, an integer number of microseconds saved with the world), `coast` (a craft's orbit as an "anchor", meaning a state at one time from which others are computed), `craft` (the craft entity, its commands, seats, flight controls and saving), `instruments` (the navigation panel's numbers), `sky` (what the sky shows, without Minecraft classes), `space` (the dimension) and `client` (drawing and input).

`core/src/main/java/spacemod/orbit/KeplerPropagator.java` computes where an orbiting object is after a given time, in one step. It solves Kepler's equation by iteration, then forms the state. A "threshold" here is a number at which it switches method, stops, or rejects its own result. The decisions behind them are D1 to D36 in `docs/exec-plans/completed/001-orbital-simulator.md`; the engine's documentation is `docs/orbit-engine.md`; its contract is `docs/tasks/001-orbital-simulator.md`. "Near-radial" means falling almost straight at the centre, the hardest case. "ulp" is the gap between neighbouring `double` values.

CORE-01's verification reports are `docs/verification/CORE-01/R001.md` to `R004.md`. R001 found five defects, D1 to D5 (not the plan's decisions of the same names). R002 to R004 evaluate later candidates, and R004 passed.

Never open `acceptance/`, `docs/verification/*/suite.md`, any `verify-*` or `eval-*` worktree, or the held-out store. Do not edit `docs/tasks/`, `docs/roadmap.md`, `core/` or `mod/`.


## Plan of Work


### Milestone 1: fixed baseline

Record in Progress the commit the audit is based on: the `main` commit most recently merged into this branch when the implementer first starts. All line references in the report are to that commit. Run the tests as in Concrete Steps. A failing test is itself a finding. At the end, the baseline is written down and the tests are green, or the failures are explained.


### Milestone 2: mod specs against mod code

Go through the thirteen specs in the order of what later work builds on: FLY-01, CTRL-01, PLAT-03, VEH-02, UI-02, BODY-02, SPACE-01, PLAT-02, REND-04, REND-10, REND-07, VEH-03, VEH-04. For each numbered requirement answer two questions. Does the code do this, including at the edges the sentence covers? And is the requirement itself right: does it state a result, does it have a range where it can hold, and does anything later depend on it? Then read the code the node added for what no requirement mentions: numbers without an origin, the same fact stored twice, exceptions that can escape, silent fallbacks, state that survives when it should not, and trust in data from a client or a save.

Where a later spec replaced a statement, judge the replacement; the notice under the spec's title says which. Before reporting something that CTRL-02 or PERSIST-01 will change, read their specs in `docs/tasks/`. If the approved spec already settles it, say so in one line and do not count it as a finding.

Keep a coverage table in this plan, one row per spec: requirements checked, how (read, existing test, probe), and result. It becomes the evidence for "found sound". A requirement that needs a game window or a second player cannot be checked by an agent: mark it so and list it as unreviewed, never as sound.

The coverage table is Appendix B of the report, `docs/decisions/PLAT-06-engineering-audit.md`, not a table in this plan.

Besides the observations above, these leads came from one reading of the code. Each is a question, not yet a finding.

- When core cannot place the craft, `client/SkyState.drawn` shows REND-04's default scene, a low Earth orbit. FLY-01 allows this. Should a player ever be shown a place they are not?
- `sky/SkyScene` repeats the radii in `core`'s `BodyCatalog`, and the ecliptic tilt is written out in `SkyScene`, `StarCatalog` and `BodyCatalog`. `DisplayClock.TICK_MICROS` repeats `UniverseClock.NORMAL_TICK_MICROS`, and `SkyVector.toNative` repeats `NativeAxes`. Which can drift apart with a visible effect?
- `CraftEntity.tickFlight` accepts only intervals of exactly one normal tick, and the pilot's 0.5 s input timeout counts universe time. What must TIME-02 (time warp) change, and does its roadmap row say so?
- The tank and engine figures are constants in `PoweredStep`, and `FlightTelemetry.CAPACITY_KG` exposes one of them to clients. Is that the right seam for CRAFT-02 and CRAFT-03?
- `CraftEntity.publishOrbit` sends the whole orbit and flight record to every watching client on each tick of a burn. Measure its size and say whether it matters.
- `RiderCulling` and `CraftDrawing.THERMAL` use weak maps keyed by entity. Minecraft compares entities by their network number, which is reused after reconnecting. Can a new entity inherit an old one's entry, and would anyone see it?
- `CraftAssociation.RANGE` (128 blocks) and the craft's tracking range (32 chunks) are fixed, while servers change their view distance. DR-003's finding 9 is the same kind of thing for regions.


### Milestone 3: the propagator's thresholds

Fill one table with a row per threshold and these columns: value; what it decides; where the value came from; what happens just either side of it; what happens if it is halved or doubled; verdict. The verdict is one of: derived (follows from an argument, which is given), safe by measurement (either side of the switch gives an acceptable answer, so the exact value does not matter), or fitted (the result depends on the value, and the evidence is a sample).

The thresholds are: the Laguerre order `N` = 5; the iteration's convergence and bisection tests and `SolverSettings.DEFAULT` (64 iterations, 2^-51, 1e-6); the 4 ulp limit for a first-order correction; the factor 4 for switching to the hyperbolic anomaly form, with its 2 ulp stop and four refinement steps; `LAGRANGE_GUARD` = 1e-6; `INCREMENT_FORM_LIMIT` = 0.5; `RESTART_RATIO` = 0.25; `restartCancellation` = 64; `TIMING_SENSITIVITY` = 1e-6 with its factor of 8 ulp; `CHECK_FACTOR` = 16; `ANOMALY_MARGIN` = 1024 and the factors of 4 in the Kepler residual check; `RANGE_MARGIN` = 1e-12 and the operating range; the scaling window 2^±480; the `asinh` switch at 2^28; and the constants the propagator relies on elsewhere, namely the series switch and term count in `StumpffFunctions` and the filter widths, digit counts and seeds in `NearRadialClassifier`. For the classifier check the constants, not each line of its interval arithmetic, and say so under unreviewed.

`prototypes/PLAT-06/run.sh spacemod.orbit.Thresholds -DNAME=value` runs the committed development fixtures against a copy of the propagator with changed values and prints the worst error against its limit and the largest success-check ratios. The fixtures contain few cases at the seams, so add a probe for them. For each switch, generate states that land just either side of it, compute both with the switch forced one way and the other, and compare the difference with the contract's accuracy limit (`AccuracyLimits` in `core/src/test/java/spacemod/orbit/`). Where the two disagree by more than a tenth of the limit, find out which is right with an independent high-precision answer from `tools/reference/`, or `BigDecimal` if its Python environment is not available.

Answer these in particular. `ANOMALY_MARGIN`'s comment claims at least 16 times the largest ratio measured: does that hold since CORE-11 moved `RESTART_RATIO` from 0.001 to 0.25, and how large a wrong answer passes the checks unnoticed? A check that is too tight makes a craft lose its position; one that is too loose detects nothing. CORE-11 forbids changed bits for spans ending at 0.3 of the starting distance or more: which thresholds can still be changed without breaking that? And should `restartCancellation`, `recordChecks` and `faultInjection` be writable static fields in a class documented as immutable and thread-safe? The first is not used by any test.


### Milestone 4: CORE-01's reports

Read R001 to R004 in full, the lists of cases in R001's appendix only as far as needed. For each of defects D1 to D5 record: the cause, whether the fix (decision D36 in the plan) removed the cause or only the reported cases, the development test that guards it (`VerificationR001Test` and others), and whether neighbouring inputs not in the report also pass, by a small probe. For each observation that violated no requirement, and each suite defect the reports describe, record what became of it: done, still open and harmless, or a finding.

Two are known to need an answer. R004 reports that 30 days of chained 1/20 s steps miss the single-call target, by 3.0 m for a circle and 23 m at eccentricity 0.5: does anything in the product chain steps like that? And the speed baseline in P9 no longer reproduces, as noted above. An agent cannot tell whether the machine is idle, so propose what the requester should do rather than setting a new number.


### Milestone 5: confirm, report, submit

Try to refute every candidate finding once: look for the test, decision or spec sentence that already answers it. Label what survives "confirmed" (shown by a probe or by code that allows no other reading) or "read" (taken from a document or not run), as DR-003 does. Drop what has no consequence anyone would notice.

Give each finding an action. "Fix now" is for something wrong in ordinary play, a broken requirement of a done node, or something an in-progress or ready node is about to build on; name the node that should own the fix, or propose a new one. "Schedule" names the existing roadmap row that should gain a criterion and gives its proposed wording. "Leave" says what would change that.

Write `docs/decisions/PLAT-06-engineering-audit.md` in DR-003's form: an opening paragraph with the audited commit; a table of number, finding and action, most serious first; one paragraph per finding with evidence, *Better*, *Now* and *Later* cost; "Checked and found sound"; "Not reviewed". Add the threshold table and the per-spec coverage table as appendices. Keep the findings themselves to about DR-003's length. Following `docs/decisions/README.md`, add one line under DR-003's title that links to the new report and change nothing else there.

If `main` has moved, check that every finding still holds on it and note any that no longer does. Remove probes the report does not cite, and list the others with their commands in the report. Commit `PLAT-06: candidate C1`.


## Concrete Steps

Work in this branch's worktree root. In an agent's sandbox, set this once per shell:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export GRADLE_USER_HOME="$TMPDIR/gradle-home" GRADLE_RO_DEP_CACHE="$HOME/.gradle/caches"
    export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true -Djava.io.tmpdir=$TMPDIR"
    mkdir -p "$GRADLE_USER_HOME/wrapper"
    ln -sfn "$HOME/.gradle/wrapper/dists" "$GRADLE_USER_HOME/wrapper/dists"

Run all tests in one Gradle call, so that its projects run side by side without two builds writing to `core/build`:

    ./gradlew --offline --no-daemon --parallel --continue :core:test :mod:test :mod:runGameTestServer

Expect `BUILD SUCCESSFUL` and `All 48 required tests passed`. In planning the core tests took 44 s and the mod's two tasks 18 s.

Run the probes. They need the classes the previous command compiled, and may run at the same time as each other:

    prototypes/PLAT-06/run.sh Probe
    prototypes/PLAT-06/run.sh spacemod.orbit.Thresholds
    prototypes/PLAT-06/run.sh spacemod.orbit.Thresholds -DrestartCancellation=8

The second ends with a line like this (1 would be a failed check):

    largest check ratios (1 fails): energy 4.96e-03, momentum 7.30e-04, radius 2.33e-03, radial velocity 2.56e-03, Kepler residual 1.86e-03

Commit after each milestone with a message starting `PLAT-06:`, staging only this plan, the report, DR-003's link and `prototypes/PLAT-06/`.


## Validation and Acceptance

The roadmap's "Done when" is met when the report exists in DR-003's form and all of these hold:

- Every finding has evidence that a reader can check (a file and line at the audited commit, a quoted sentence, or a probe with its command and output), a better alternative, a cost now and a cost later, and one of the three actions with an owner.
- All thirteen specs have a coverage row, and every requirement in them is accounted for as sound, a finding, or unreviewed.
- Every threshold named in Milestone 3 has a row with a verdict.
- D1 to D5 and every observation in R001 to R004 have an outcome.
- "Not reviewed" names at least the acceptance suites, the held-out cases and `suite.md` files; prototype code, shaders, asset scripts and the harness; the rest of `NearRadialClassifier`; and everything that needs a game window.
- `git diff --stat <audited commit> -- core mod docs/tasks docs/roadmap.md docs/verification` shows no change made by this node.
- The tests above pass.

The candidate's message gives the audited commit, the commands and results, the findings by action, and the limitations. Nothing in it claims a check that was not made.


## Idempotence and Recovery

Everything here only reads the product. Tests and probes can be repeated freely; `run.sh` works in a temporary directory that it removes. If `KeplerPropagator` changes on `main`, the script stops with the pattern it could not find: update that pattern. An interrupted session resumes from Progress and the coverage table.

If the work proves too large, finish milestones in order and report the rest as unreviewed. If something found makes play or saved worlds unsafe now, tell the requester at once instead of waiting for the candidate.


## Artifacts and Notes

`prototypes/PLAT-06/` holds throwaway evidence, not product code, outside the Gradle build. The report's Reproducing section lists each probe and what it is evidence for. `run.sh` compiles a probe against a copy of `KeplerPropagator` with assignable thresholds and of `NearRadialClassifier` with a tunable bound.


## Interfaces and Dependencies

Only what is in the repository is used: the JDK, the Gradle wrapper, the development fixtures in `core/src/test/resources/reference/` and, if needed, the reference generator in `tools/reference/`. No interface is added or changed.
