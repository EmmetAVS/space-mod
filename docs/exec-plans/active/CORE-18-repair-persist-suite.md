# Repair the persistence suite's failing case far from the Sun

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node CORE-18 (`docs/roadmap.md`). The binding requirements are in `docs/tasks/CORE-18-repair-persist-suite.md`; where this plan and that spec differ, the spec governs. The contract revision is the `main` commit that publishes the spec, found with:

    git log -1 --format=%H main -- docs/tasks/CORE-18-repair-persist-suite.md \
        docs/tasks/PERSIST-01-persistent-universe-state.md \
        docs/tasks/CORE-14-long-duration-coasting.md \
        docs/tasks/REGION-04-local-region-manager.md

## Purpose / Big Picture

The independent tests of saving and loading spacecraft, run as the Gradle task `persist01Test`, have one case that fails some or most of the time on `main`. While it does, the run of every accepted test suite that each important node needs before acceptance cannot pass; node CORE-08 is waiting on exactly this. After this node the case checks what the requirements say, and the task passes reliably.

## Progress

- [x] (2026-12-31) Planning: cause established with the session `sessions/CORE-18/`; spec and this plan drafted.
- [x] (2026-12-31) Requester approves (`space-agent CORE-18 approve`).
- [x] (2026-12-31) Implementation session: merged `main` at `b64fa7128c`; the branch differs from it only under `docs/` and `sessions/CORE-18/`; the session gave the expected pattern; the build passed; candidate C1 committed.
- [ ] Verification session: change the case, freeze, evaluate and report (the verifier works from the spec only and does not read this plan).
- [ ] Requester accepts (`space-agent CORE-18 accept`).

## Surprises & Discoveries

- Observation: the mod puts the craft entity exactly, not only within 1 mm, at the position of the current clock value. What differs is that position from one tick to the next.
  Evidence: the run kept in `sessions/CORE-18/results/`: on 241 ticks, entity against `craft record` at the same clock value 0.000000 mm; against the record of the tick before, over 1 mm on 225 ticks, up to 7.972 mm.
- Observation: whether the jitter shows depends on the orbit's numbers, not only on the distance. A craft on a coordinate axis at 3×10¹² m showed none in 241 ticks; one at the same distance off the axes showed it on most ticks.
  Evidence: the same run, steps 1 and 2.
- Observation: the movement of a lone craft against its own region grows in proportion to its distance from the Sun: 0.36 mm a tick at 1.5×10¹¹ m, 7.97 mm at 3×10¹² m, 31.8 mm at 1.2×10¹³ m. It is a weakness of the mod, though no requirement forbids it. Whether it can be seen on a screen has not been tried.
  Evidence: the same run, steps 4, 2 and 5.
- Observation: `/spacemod craft orbit` cannot place a craft 3×10¹² m from the Sun, because it refuses an orbit that reaches beyond 10¹² m. The session calls `RegionManager.placeInOrbit`, which the command calls after its checks.
  Evidence: `mod/src/main/java/spacemod/coast/Placement.java`, `MAX_APOAPSIS`.
- Observation: `craft seat` refuses a player who is not in the space dimension, so the session moves the player 2,000 blocks away within it, rather than out of it, before orbiting the craft.
  Evidence: first run of the session, `Refused: PlayerA is not in the craft's dimension`.
- Observation: in the implementation session's sandbox `./gradlew build` found no Java runtime. The project wrapper works there with `JAVA_HOME` set to JDK 21 and `GRADLE_USER_HOME` set to the copy of the Gradle home that the session tool makes, so the unpacked Gradle binary of "Concrete Steps" is not needed once a session has run.
  Evidence: `BUILD SUCCESSFUL`, 16 of 16 tasks executed, with `GRADLE_USER_HOME=$PWD/sessions/work/gradle-home` and `-Djava.io.tmpdir=$TMPDIR`.

## Decision Log

- Decision: the cause is the case, not the mod.
  Rationale: REGION-04 R3 allows the position of a clock value up to one tick old, and the entity is at the position of the current one, bit for bit. The case accepts only the older of the two.
  Date/Author: 2026-12-31, planning agent.
- Decision: the spec asks the case to accept either clock value, not only the current one.
  Rationale: comparing with the current value alone would also pass today and be stricter than the old case, but it would require more of the mod than R3 does, which is the fault being repaired. The requester approves this knowingly: the case accepts one more position than before.
  Date/Author: 2026-12-31, planning agent.
- Decision: the millimetre movement itself is not changed in this node.
  Rationale: the case has to change whether or not the movement is removed, because it compares two clock values and a craft that moves against its region, as most may, is then elsewhere. Besides, no requirement forbids the movement, the node only allows a product change if R3 is exceeded, and a change under `mod` would force a new candidate of CORE-08. The spec lists it as out of scope so that the requester can see it.
  Date/Author: 2026-12-31, planning agent.
- Decision: the evidence is a session in `sessions/CORE-18/`, committed with its results.
  Rationale: it shows the cause through the mod's own commands, without reading `acceptance/`, and can be re-run if `main` changes.
  Date/Author: 2026-12-31, planning agent.

## Outcomes & Retrospective

Planning found the cause. Candidate C1 (2026-12-31) repeats the evidence on current code and changes no product code, as the spec requires: all five "same clock value" checks passed at 0.000000 mm, and "record a tick old" failed only in steps 2 and 5 (225 and 236 of 241 ticks). `./gradlew build` passed with 695 `core` and 154 `mod` tests. The case itself is still unrepaired until the verification session changes it.

## Context and Orientation

The repository holds a Minecraft mod: `core/` is simulation code without Minecraft, `mod/` is the mod. `acceptance/` holds independent test suites written by verification agents; it is absent from this node's worktree, and the planning and implementation agents must not read it, through `git` either. A suite is "frozen" by a tag and a manifest of file hashes, so that its content can be checked later.

Space in the game is a dimension called `spacemod:space`. A craft in orbit has a "state": position and velocity about a body such as the Sun, in metres, at a time of the mod's own clock, which advances 50,000 µs each server tick. A "region" is a patch of the space dimension that follows a moving point of real space, its "origin". A craft's place in Minecraft is the region's fixed "anchor" block position plus the difference between the craft's state and the origin's state. The code is `place` at the end of `mod/src/main/java/spacemod/region/RegionManager.java`, using `core/src/main/java/spacemod/frames/RegionFrame.java`. `RegionManager.tick` runs after the clock advances and puts every craft entity at that place; `spacemod craft record` (in `mod/src/main/java/spacemod/craft/CraftCommands.java`) prints the same computation at the clock value it prints as `time`.

The origin of a region made for one craft is that craft's state at the moment the region is made (`RegionManager.mean`). It is a second trajectory, computed forward from a different starting time than the craft's own, so the two are rounded differently. A `double`, the computer's ordinary decimal number, can near 3×10¹² tell apart only values 2⁻¹¹ (0.00049) apart. The difference of the two states therefore moves by a few such steps from tick to tick.

A "session" is a scripted run of the real game server with simulated players; `tools/session/README.md` is its guide. `sessions/CORE-18/src/core18/Core18.java` is this node's.

The verification agent does the repair on its own branch `verify/CORE-18`. Acceptance merges both into `main`.

## Plan of Work

There is one milestone for the implementation agent, the candidate. Confirm that the branch differs from `main` only under `docs/` and `sessions/`. Because other nodes may have changed how craft are placed since planning (REGION-05 changes regions), re-run the session and confirm the same pattern: the checks named "same clock value" pass in all five steps, and "record a tick old" fails in steps 2 and 5. Those failures are expected; it is the comparison the old case makes. If a "same clock value" check fails instead, the mod now breaks R3: stop, record it here, and tell the requester that the spec's "Cause" no longer holds. Then run the build and commit an empty candidate that reports it. There is no product code to write and no development test to add, because the mod behaves as required.

Later sessions may find a verification report on `verify/CORE-18`. If it reports a failure caused by the suite, the verifier corrects it; do nothing. If it reports a failure with a cause in the mod (spec R3), do not change code. Record it under `Surprises & Discoveries`, commit, and tell the requester that the spec needs a revision before the mod can be changed.

## Concrete Steps

In the node worktree (`.claude/worktrees/CORE-18-repair-persist-suite`):

    git diff --name-only main...HEAD

Expect only paths under `docs/` and `sessions/CORE-18/`. Then:

    tools/session/session run CORE-18 --headless

It takes a few minutes the first time and about a minute after. It works inside the sandbox. It ends with exit status 1 and two problems:

    FAILED step 2: record a tick old: within 1 mm (225 of 241 over; worst 7.972 mm)
    FAILED step 5: record a tick old: within 1 mm (236 of 241 over; worst 31.810 mm)
    Result: FAILED, 2 problem(s)

The counts and distances may differ a little; the steps that fail may not. `tools/session/session query last checks` lists all checks. Then:

    ./gradlew build

Expect `BUILD SUCCESSFUL`; the worktree has no `acceptance/`, so this runs the development tests of `core` and `mod` only. Inside the sandbox the plain wrapper has failed before, because it cannot write `~/.gradle`. If it does, use JDK 21 at `/Library/Java/JavaVirtualMachines/temurin-21.jdk`, the unpacked Gradle binary under `~/.gradle/wrapper/dists/gradle-9.9.4-bin/*/gradle-9.9.4/bin/gradle`, set `GRADLE_USER_HOME` and `-Djava.io.tmpdir` to directories under `$TMPDIR`, and set `GRADLE_RO_DEP_CACHE` to `~/.gradle/caches`; this changes no project file. Note the number of tests and failures from the reports under `core/build/` and `mod/build/`. Then commit, filling in the values:

    git commit --allow-empty -m "CORE-18: candidate C1" -m "Contract revision: <sha>
    ./gradlew build: <result and counts>
    tools/session/session run CORE-18 --headless: <result>
    No product change: the mod meets REGION-04 R3; CORE-18's verifier changes the case.
    CORE-08's candidate is not affected.
    Limitations: the suite itself was not run or read."

## Validation and Acceptance

The implementer's part is done when the candidate commit exists and its message reports a successful build. The node is done when the verifier's final report shows `persist01Test` passing five runs in a row with 240 cases executed and the class `p01.AccuracyTest` five runs in a row, on that candidate, and the requester accepts. One run of `persist01Test` took about 36 minutes in BODY-03's full run, so the five runs take about three hours.

## Idempotence and Recovery

Every step can be repeated. If `main` gains code changes before acceptance, the next implementation session merges them at start; repeat the steps and commit the next candidate number.

## Artifacts and Notes

Results of the session on `main` at `ffe49d6253`:

    step 1 (3e12 m, on an axis):   same clock value 0 of 241 over; a tick old 0 of 241 over
    step 2 (3e12 m, off the axes): same clock value 0 of 241 over; a tick old 225 of 241 over, worst 7.972 mm
    step 3 (1e10 m, control):      same clock value 0 of 241 over; a tick old 0 of 241 over, worst 0.004 mm
    step 4 (1.5e11 m):             same clock value 0 of 241 over; a tick old 0 of 241 over, worst 0.358 mm
    step 5 (1.2e13 m):             same clock value 0 of 241 over; a tick old 236 of 241 over, worst 31.810 mm

## Interfaces and Dependencies

No interface changes. The session uses the session tool in `tools/session/` and the helpers in `sessions/addon/`. The build uses the project's Gradle wrapper and JDK 21.

Revision 2026-12-31: added distances of 1.5×10¹¹ m and 1.2×10¹³ m to the session, at the requester's question whether the plan holds up in the long term, and recorded that the movement grows with distance.
