# Repair the failing acceptance suites on main

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node CORE-12 (`docs/roadmap.md`). The binding requirements are in `docs/tasks/CORE-12-repair-failing-acceptance.md`; where this plan differs from that file, that file governs. The contract revision this plan restates is the first published version of that spec, dated 2026-12-23.

## Purpose / Big Picture

Today a developer on `main` who runs `./gradlew build` or `./gradlew :acceptance:performanceTest` sees failures, so a new real failure is easy to miss. After this node both commands pass.

The failures are in the "acceptance suites": tests under `acceptance/` written by an independent verification agent and frozen with a git tag (a permanent label on one commit) and a manifest (a file listing the SHA-256 hash of every suite file). The implementation agent, who carries out this plan, must never read or edit `acceptance/`. The suite repair is therefore done by CORE-12's verification agent from the spec alone, and the implementer's part is small: confirm that the rest of the build passes and submit an empty commit.

## Progress

- [x] (2026-12-23) Spec and ExecPlan drafted; baseline build without `acceptance/` run by the planner.
- [ ] Requester approves with `space-agent CORE-12 approve`.
- [x] (2026-12-23) Implementer: ran `./gradlew --offline --no-daemon --rerun-tasks build` in the node worktree: BUILD SUCCESSFUL. core 580 tests, 0 failures, 0 skipped; mod 125 tests, 0 failures, 0 skipped. Committed as `CORE-12: candidate C1`.
- [ ] Verifier (separate session): repair and freeze the suites, evaluate the candidate, commit the final report.
- [ ] Requester accepts with `space-agent CORE-12 accept`.

## Surprises & Discoveries

- Observation: on `main` at `b4a6f99`, `./gradlew build` passes in a node worktree, which has no `acceptance/` directory.
  Evidence: `BUILD SUCCESSFUL` on 2026-12-23. `settings.gradle.kts` includes the `acceptance` module only when `acceptance/build.gradle.kts` exists.
- Observation: inside the agent sandbox, `:mod:test` fails in `StarCatalogTest.mapsAreAtLeast2048By1024AndNoticeIsBundled` with `javax.imageio.IIOException` caused by `FileSystemException`, unless Java's temporary directory is moved to a writable place. This is the sandbox, not a defect in the code.
  Evidence: 125 tests, 1 failed; the same build passed with `-Djava.io.tmpdir=$TMPDIR`.

## Decision Log

- Decision: list the CORE-11, CORE-06 and CORE-01 specs as contract documents of CORE-12.
  Rationale: they define what the repaired assertions expect, and the verifier works from the contract only.
  Date/Author: 2026-12-23, planner.
- Decision: the verifier's instructions are all in the spec, not here.
  Rationale: the verifier cannot read ExecPlans.
  Date/Author: 2026-12-23, planner.
- Decision: R2 removes only the reference-mix comparison, not any other timing assertion in the same test.
  Rationale: it is the narrowest change the roadmap's "Done when" allows.
  Date/Author: 2026-12-23, planner.
- Decision: require a one-microsecond perturbation check of the new coasting assertions, not a mutant of the product code.
  Rationale: it shows the assertions are not vacuous without the verifier reading or editing implementation sources.
  Date/Author: 2026-12-23, planner.

## Outcomes & Retrospective

Candidate C1: the node worktree build passes with no code change. The acceptance suites are not in this worktree, so `:acceptance:performanceTest` and the CORE-06 and CORE-01 repairs are the verifier's part and are not yet evidenced.

## Context and Orientation

The repository is a Gradle build (Gradle is the Java build tool; `./gradlew` is its checked-in launcher) with modules `core` (simulation code with no Minecraft dependency), `mod` (the Minecraft mod) and, only where its directory exists, `acceptance`. Your worktree is a "sparse checkout", meaning git deliberately leaves `acceptance/` off disk. Do not try to obtain it through `git show` or any other route.

The two defects, for orientation only. First, roadmap node CORE-11 changed how a craft that is coasting (flying with no engine thrust) is computed: it now uses `spacemod.motion.ExactPropagation`, which accounts for the whole duration in microseconds. CORE-06's frozen suite still expects the older calculation, so 37 of its cases fail. Second, CORE-01's `PerformanceMeasurementTest` applies a 2.5 µs time limit to a set of cases the limit was never written for. Neither is a defect in product code. Evidence is in `docs/verification/CORE-11/R001.md` to `R003.md` and `docs/verification/CORE-01/R004.md`.

A "candidate" is a commit on your branch whose subject is `CORE-12: candidate C<n>` and whose message is your evidence. The verifier's reports appear on branch `verify/CORE-12`.

## Plan of Work

There is one milestone. You change no file except this plan.

Run the build. If it passes, fill in `Progress`, `Surprises & Discoveries` and `Outcomes & Retrospective`, commit this plan, then create the empty candidate commit. The candidate must be the last commit on the branch, so make plan edits before it. If the build fails, do not edit code or tests: record the failing test, its output and your understanding of the cause here, commit, and report to the requester. A code change would be outside this node.

At a later start, the launcher shows any verification report. A failing report about the suites is the verifier's to fix, not yours. You only submit a new candidate (`C2`, and so on) if the branch needs to take in newer changes from `main` or a corrected spec; rerun the build first.

## Concrete Steps

Run everything from the node worktree root, the directory containing `settings.gradle.kts`.

    ./gradlew build

Expected last lines:

    BUILD SUCCESSFUL in <time>

In the agent sandbox, Java is not on the default path, the normal Gradle home is read-only and the default temporary directory is not writable. Use:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export GRADLE_USER_HOME="$TMPDIR/gh" GRADLE_RO_DEP_CACHE="$HOME/.gradle/caches"
    export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true -Djava.io.tmpdir=$TMPDIR"
    mkdir -p "$GRADLE_USER_HOME/wrapper"
    cp -R "$HOME/.gradle/wrapper/dists" "$GRADLE_USER_HOME/wrapper/"
    ./gradlew --offline --no-daemon --rerun-tasks build

`--rerun-tasks` makes the tests really run instead of reusing earlier results. Each shell call starts fresh, so repeat the `export` lines in the same call as the build.

Then find the contract revision, commit the plan and submit the candidate:

    git log -1 --format=%H main -- docs/tasks/CORE-12-repair-failing-acceptance.md docs/tasks/CORE-11-exact-time-propagation.md docs/tasks/CORE-06-initial-powered-flight.md docs/tasks/001-orbital-simulator.md
    git add docs/exec-plans/active/CORE-12-repair-failing-acceptance.md
    git commit -m "CORE-12: record the build result"
    git commit --allow-empty

The empty commit's message has the subject `CORE-12: candidate C1` and states the contract revision printed above, the exact command and its result, that no code changed, and the limitation that `acceptance/` is absent from this worktree so the acceptance tests and `performanceTest` were not run by you. End it with the attribution line your session asks for.

## Validation and Acceptance

Your part is accepted when `./gradlew build` succeeds in the node worktree and the candidate commit is the branch head. The node as a whole is accepted when the verifier's final report shows that with the repaired suites (tag `acceptance/CORE-12/v1`) both `./gradlew build` and `./gradlew :acceptance:performanceTest` pass, with the same numbers of executed and skipped tests as before. The requester may repeat both commands on `main` after accepting, where both halves are present together.

## Idempotence and Recovery

The build can be rerun any number of times. If the candidate message is wrong, submit a new candidate with the next number; do not rewrite commits another branch has seen. If `main` gains another node's acceptance suite before the verifier freezes, the verifier's next start merges it; any new failure from it is reported, not repaired here.

## Artifacts and Notes

The planner's baseline run (2026-12-23) is described under `Surprises & Discoveries`.

## Interfaces and Dependencies

No new interfaces or dependencies. The function the repaired assertions call already exists: `spacemod.motion.ExactPropagation.propagate(StateVector state, double mu, long micros)` in `core`, returning `PropagationResult`.

Revision note: 2026-12-23, first version.
