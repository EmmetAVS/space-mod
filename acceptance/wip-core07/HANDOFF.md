# CORE-07 verifier handoff (paused 2026-12-21)

For the next verifier session. Delete this whole `acceptance/wip-core07/` directory before freezing.
Implementers never read `acceptance/`, so this and the scratch code stay out of their view.

## Where things stand

- Suite: `acceptance/src/test/java/core07/`, committed as WIP. **Not frozen**: no tag, no
  `suite.md`, no manifest, no evaluation, no report.
- Contract: CR-1 is approved and on `main` (`40e0bc3`). It changes R3.4 (error floor, "ceiling
  case") and qualifies R5, R6 and acceptance items 5 to 10. The user had called it "R4.3" and said
  they would say when it was added; it is in, and the suite has been edited for it (ProviderTest,
  new CeilingTest). The task spec in this worktree already shows it, or will after the launcher
  merges `main`.
- Candidate: C1 `345f6af` on `node/CORE-07-event-detection`. It was built before CR-1, so check for
  a newer one: `git log --grep='^CORE-07: candidate' node/CORE-07-event-detection`. Its message and
  diff have not been read.

## Remaining steps

1. Run the whole suite against the scratch implementation until it is clean. The last complete run
   was before the CR-1 edits (403 tests, 27 failures, mostly scratch bugs and setup errors since
   addressed). CeilingTest and the new ProviderTest checks have **never run**.
2. Known open items:
   - Scratch bug: `EventSchedule.advance` steps `t += horizonMicros`, so `theHorizon` (horizon 1 us)
     never ends. Use `Math.max(horizonMicros, 600_000_000L)`. The test itself looked right.
   - Fixed in this commit: a ScheduleTest case used e = 0.001, on the apsides cut-off.
   - Re-check after rerun: the KeplerReferenceTest near-parabolic "no crossing" setup,
     ExtremumTest `theWindowEndsAreCandidates` (expected 29999999, got 2000000: check the test's
     arithmetic), SplitShiftTest "crossing orbits" and "moon range" setups with no crossing, and
     SlowCrossingTest `marginCoversBothSubjectsNoise` setup (only 1 change). These are probably
     suite setup bugs, not scratch bugs.
3. Freeze: tag `acceptance/CORE-07/v1`, `acceptance/CORE-07.MANIFEST.sha256`,
   `docs/verification/CORE-07/suite.md` (format as CORE-06's). Contract revision:
   `git log -1 --format=%H main -- <task spec and contract documents>`.
4. Evaluate the newest candidate in `eval-CORE-07`, then write `R001.md`. Check that R12's cost
   figures are in the candidate message.

## For suite.md: what the author read

Task spec, its contract documents, CLAUDE.md, the verification policy, CORE-06 `suite.md`,
`acceptance/README.md` (part), Gradle build files, own CORE-06 suite helpers, file names under
`core/src/main`, public signatures via `javap`, `prototypes/CORE-04/README.md` (not the spike
code), commit subjects on the node branch. Not read: ExecPlan, candidate message or diff,
development tests, trajectory or event sources.

## Running it without Gradle's locked home

`scratch/` is a throwaway implementation of the public API, `runner/Run.java` a JUnit launcher with
a hang watchdog (`-Dlimit=<seconds>`), `probe/` a tool that measures which spans are in the ceiling
case. With `S` a scratch directory and `W` this worktree:

```sh
J=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home/bin
CP=$(find $HOME/.gradle/caches/modules-2 -name '*.jar' | grep -E 'junit-(jupiter|platform)|opentest4j|apiguardian|jspecify' | grep -vE 'sources|javadoc' | tr '\n' ':')
$J/javac -d $S/scratchcls $(find $W/core/src/main/java $W/acceptance/wip-core07/scratch -name '*.java')
$J/javac -Xlint:all -Xlint:-processing -Werror -d $S/suitecls -cp "$S/scratchcls:$CP" $W/acceptance/src/test/java/core07/*.java
$J/javac -d $S/runner -cp "$CP" $W/acceptance/wip-core07/runner/Run.java
$J/java -cp "$S/runner:$S/suitecls:$S/scratchcls:$CP" Run core07   # several minutes; run in background
```

For the real evaluation use Gradle from the eval worktree with `GRADLE_USER_HOME=$S/gh`,
`GRADLE_RO_DEP_CACHE=$HOME/.gradle/caches`, running
`$HOME/.gradle/wrapper/dists/gradle-9.9.4-bin/*/gradle-9.9.4/bin/gradle --offline --no-daemon`
(the wrapper cannot lock `~/.gradle` in the sandbox).

## One thing the user was told

A `sed` command printing part of ScheduleStateTest and spec R10 was denied, reason unknown. Both
files were then opened with the Read tool, and the user was told.
