# Repair the server suites left stale by REGION-04

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node CORE-17 (`docs/roadmap.md`). The binding requirements are in `docs/tasks/CORE-17-repair-server-suites.md`; where this plan and that spec differ, the spec governs. The contract revision is the `main` commit that publishes the spec, found with:

    git log -1 --format=%H main -- docs/tasks/CORE-17-repair-server-suites.md \
        docs/tasks/PERSIST-01-persistent-universe-state.md \
        docs/tasks/CORE-14-long-duration-coasting.md \
        docs/tasks/REGION-04-local-region-manager.md

## Purpose / Big Picture

Two sets of independent tests that start a real Minecraft server, `persist01Test` (saving of spacecraft, from node PERSIST-01) and `core14ServerTest` (long-running orbits, from node CORE-14), fail on `main`. The mod is not known to be wrong: node REGION-04 deliberately changed how orbiting craft are placed and saved, and these tests still expect the old behaviour. After this node both pass again, so a failure in them means a real defect, and node BODY-03, which is blocked on them, can finish.

## Progress

- [x] (2026-12-29) Planning: spec and this plan drafted.
- [ ] Requester approves (`space-agent CORE-17 approve`).
- [x] (2026-12-29) Implementation session: confirmed the branch changes no code (only this plan under `docs/`), ran `./gradlew build` successfully, committed `CORE-17: candidate C1`.
- [ ] Verification session: update the suites, freeze, evaluate and report (the verifier works from the spec only and does not read this plan).
- [ ] Requester accepts (`space-agent CORE-17 accept`).

## Surprises & Discoveries

- Observation: CORE-14's spec has its own statement that the universe file's `Format` stays `1` (R7), which REGION-04's "Supersedes" list does not mention, although REGION-04 makes it `2`.
  Evidence: `docs/tasks/CORE-14-long-duration-coasting.md` R7; `docs/tasks/REGION-04-local-region-manager.md` R10 and "Supersedes". The spec of this node supersedes it.
- Observation: some stale cases cannot be repaired by changing an assertion alone. An orbiting craft now has a Minecraft entity only while a connected player is in its "region" (the patch of the space dimension that stands for its surroundings), so a case that loads the craft's chunk and looks for it finds nothing.
  Evidence: REGION-04 R1; BODY-03 report R002, "for example none found (`expected 1, was 0`)".
- Observation: 114 of PERSIST-01's 240 cases have not run since REGION-04, because the setup of their class fails. Their results are unknown, and a product defect could be among them.
  Evidence: BODY-03 report R002, read with `git show verify/BODY-03:docs/verification/BODY-03/R002.md`.
- Observation: in the implementation session, `./gradlew build` could not start in the sandbox. The wrapper cannot write `~/.gradle`, and `:mod:createMinecraftArtifacts` (NeoForm's source transform, JST) writes to the system temp directory, which the sandbox denies. `core` built and tested before the mod step failed.
  Evidence: the first run's log, "Operation not permitted" on `~/.gradle/wrapper/dists/.../gradle-9.9.4-bin.zip.lck` and on `/var/folders/.../T/jst...`.
  Resolution, which changes no project file: JDK 21 from `/Library/Java/JavaVirtualMachines/temurin-21.jdk`, the already-unpacked Gradle 9.9.4 binary from `~/.gradle/wrapper/dists`, `GRADLE_USER_HOME` and `java.io.tmpdir` in the sandbox temp directory, and `GRADLE_RO_DEP_CACHE` pointing at `~/.gradle/caches`.

## Decision Log

- Decision: the spec allows changes to the steps of a case and to shared harness code, not only to assertions, when they depend on a superseded statement.
  Rationale: the roadmap says only dependent assertions change. Read literally, cases whose setup relies on the old placement of craft could never pass. The spec's R1 and R2 state the wider rule and its limits so that the requester approves it knowingly.
  Date/Author: 2026-12-29, planning agent.
- Decision: the three CORE-14 statements are listed under this spec's "Supersedes" instead of being left to the verifier's reading.
  Rationale: a `done` node's statement is replaced only by a new approved spec that quotes it (`docs/verification/README.md` §2).
  Date/Author: 2026-12-29, planning agent.
- Decision: no prototype or suite inspection during planning.
  Rationale: the planner and implementer may not read `acceptance/`. The failure evidence comes from BODY-03's report.
  Date/Author: 2026-12-29, planning agent.

## Outcomes & Retrospective

Nothing to report yet.

## Context and Orientation

The repository holds a Minecraft mod: `core/` is simulation code without Minecraft, `mod/` is the mod. `acceptance/` holds independent test suites written by verification agents; it is absent from this node's worktree, and the planning and implementation agents must not read it, through `git` either. A suite is "frozen" by a tag and a manifest of file hashes, so that its content can be checked later.

A "universe file" is the mod's saved record of the clock and all craft (`<world>/data/spacemod_universe.dat`); its `Format` number names its layout. REGION-04 raised it from 1 to 2 and added "regions", so that craft close together in orbit are close together in Minecraft.

The implementation agent of this node writes nothing but its candidate commit and this plan. The verification agent does the repair on its own branch `verify/CORE-17`. Acceptance merges both into `main`.

## Plan of Work

There is one milestone for the implementation agent, the candidate. Confirm that the branch differs from `main` only under `docs/`. Run the build. Commit an empty candidate that reports it. There is nothing to implement and no development test to add.

Later sessions may find a verification report on `verify/CORE-17`. If it reports a failure caused by the suite, the verifier corrects it; do nothing. If it reports a failure with a cause in the mod (spec R3), do not change code. Record it under `Surprises & Discoveries`, commit, and tell the requester that the node cannot be accepted and that the repair needs a decision, which is either a new roadmap node or a change request.

## Concrete Steps

In the node worktree (`.claude/worktrees/CORE-17-repair-server-suites`):

    git diff --name-only main...HEAD

Expect only paths under `docs/`. Then:

    ./gradlew build

Expect `BUILD SUCCESSFUL`; the worktree has no `acceptance/`, so this runs the development tests of `core` and `mod` only. Note the number of tests and failures from the reports under `core/build/` and `mod/build/`. Then commit, filling in the values:

    git commit --allow-empty -m "CORE-17: candidate C1" -m "Contract revision: <sha>
    ./gradlew build: <result and counts>
    No code change: CORE-17's suites are repaired by its verifier.
    Limitations: the suites themselves were not run or read."

## Validation and Acceptance

The implementer's part is done when the candidate commit exists and its message reports a successful build. The node is done when the verifier's final report shows `persist01Test` executing 240 cases and `core14ServerTest` 3 with no failure or skip on that candidate, and the requester accepts.

## Idempotence and Recovery

Every step can be repeated. If `main` gains code changes before acceptance, the next implementation session merges them at start; run the build again and commit the next candidate number.

## Artifacts and Notes

Results on `main` at `6892af13f6dc`, from BODY-03 report R002: `core14ServerTest` 3 cases, 3 failed; `persist01Test` 240 cases, 126 run, 72 passed, 54 failed, 1 class setup failed, 114 not run.

## Interfaces and Dependencies

No interface changes. The build uses the project's Gradle wrapper and JDK 21.
