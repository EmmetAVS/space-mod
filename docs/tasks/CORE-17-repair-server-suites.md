# CORE-17: Repair the server suites left stale by REGION-04

Roadmap node: **CORE-17** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V1

## Contract documents

- `docs/tasks/PERSIST-01-persistent-universe-state.md`
- `docs/tasks/CORE-14-long-duration-coasting.md`: R4, R7, R8 and the acceptance criteria.
- `docs/tasks/REGION-04-local-region-manager.md`: R1 to R12 and "Supersedes".

## Objective

`persist01Test` (PERSIST-01's suite) and `core14ServerTest` (the server cases of CORE-14's suite) fail on `main`. REGION-04 replaced statements that they assert and did not update them. BODY-03's verification report R002 (`docs/verification/BODY-03/R002.md` on `verify/BODY-03`) found, on `main` at `6892af13f6dc`:

| Task | Cases | Run | Passed | Failed | Not run |
| --- | --- | --- | --- | --- | --- |
| `core14ServerTest` | 3 | 3 | 0 | 3 | 0 |
| `persist01Test` | 240 | 126 | 72 | 54, and 1 class setup | 114 |

This node brings both up to date without weakening them. It changes no product code, development test or build file, and nothing under `acceptance/` but what these two tasks need.

## Who does what

The verification agent of CORE-17 makes the suite changes, because implementation agents cannot read or edit `acceptance/`. This specification authorizes that agent to change the files of the PERSIST-01 suite, and the files of the CORE-14 suite that `core14ServerTest` uses, as described here, and nothing else in any suite.

The implementation agent changes no code. Its candidate is an empty commit whose message reports the result of `./gradlew build` in the node worktree.

## Requirements

### R1. What may change

A part of a suite changes only if it depends on a statement that is no longer in force:

- a statement listed under "Supersedes" in REGION-04's spec, replaced by the requirement of REGION-04 that takes its place; or
- a CORE-14 statement listed under "Supersedes" below.

Chiefly: the universe file is `Format` 2 (REGION-04 R10), `record` prints `region` after `position` (R9), and where an orbiting craft is (R1, R3, R9, R10): it has a craft entity and a Minecraft position only while it is in a region.

Such a part may be an assertion, or a step that the case needs to reach what it asserts: how it brings a craft or player into the world, what it waits for, or the input file it writes. Harness and file-checker code shared by the cases may change for the same reason and no other.

### R2. Nothing is loosened

- No case is added, removed, skipped, disabled, filtered out, merged or split. `persist01Test` executes 240 cases and `core14ServerTest` 3, with none skipped.
- No tolerance or time limit grows, and no check is dropped. Where a statement is replaced, the case asserts what replaces it, at least as tightly as the replacing requirement states it. Where the old assertion still holds for some craft, file or player (a craft that is not orbiting, a `Format` 1 file), it stays for those.
- A case keeps its subject. A case about an orbiting or unloaded craft still tests one.
- A case that damages a universe file keeps testing that damage. If REGION-04 makes its input valid or gives it another meaning (for example a later `Format` of `2`), the input is remade so that the case still tests the same refusal. Only if REGION-04 leaves no such input does the case assert the new outcome instead.
- No build or test-selection setting changes.

### R3. Failures with another cause

With the changes of R1 made, a case that still fails is investigated. If the cause is neither the suite's own error nor a superseded statement, it is reported with its cause and reproduction steps against public behaviour. It is not excepted, and the case is not changed to pass. The verdict is then `fail`, and the requester decides what happens next. This applies in particular to the 114 cases that have not run since REGION-04.

This node's implementation agent does not repair such a cause.

### R4. Frozen revisions and records

One commit on `verify/CORE-17` contains the suite changes. It is tagged with the next unused version of each suite it changes (expected `acceptance/PERSIST-01/v5` and `acceptance/CORE-14/v9`, because BODY-03's unmerged branch holds CORE-14 v8) and `acceptance/CORE-17/v1`. In it, the manifests of the changed suites are updated, listing the same files as before, and every manifest under `acceptance/` verifies.

The freeze record is `docs/verification/CORE-17/suite.md`, with `Suite revision: acceptance/CORE-17/v1`. It states the tags, the manifest hashes and what its author read. For each changed file it states what changed and which superseded statement required it. No file under `docs/verification/PERSIST-01/` or `docs/verification/CORE-14/` changes.

A correction after the freeze follows the verification policy (§2 item 6), within R1 and R2.

## Acceptance criteria

The final report of CORE-17's verification agent shows all of the following on the candidate, which contains `main`.

1. **Before.** With the suites as on `main`, both tasks are run and each failing case is listed with its failure.
2. **After.** With `acceptance/CORE-17/v1` restored, `persist01Test` and `core14ServerTest` pass by their documented commands (the suites' READMEs, with their earlier-build scripts): 240 and 3 cases executed, 0 failed, 0 errored, 0 skipped.
3. **Each changed case is accounted for.** The report maps each case that failed or did not run before to its result, and each changed assertion to the superseded statement.
4. **The new assertions can fail.** For each of `Format`, `region` and the place of a craft, at least one changed assertion is shown to fail when its expectation is made wrong, or when run against a build without REGION-04 (for example `main` at `470d164`). Temporary changes are not committed.
5. **R2.** A review of `git diff` over `acceptance/` shows only changes that R1, R2 and R4 allow, and every manifest verifies.
6. `./gradlew build` passes. The verification agent's checkout has no `core` or `mod` development tests, so for those the evidence is the candidate message's `./gradlew build` in the node worktree; the report says which part each run covered.

## Out of scope

- Product code, development tests and build files.
- New cases for REGION-04's behaviour. REGION-04's own suite covers it.
- Other suites and other tasks of the CORE-14 suite, and the assertions BODY-03 supersedes.
- Merging this node's CORE-14 change with BODY-03's. BODY-03's verification agent does that after this node is `done`.

## Supersedes

REGION-04 changed these without listing them.

- `docs/tasks/CORE-14-long-duration-coasting.md`: R7, "`Format` stays `1`", as replaced by REGION-04 R10
- `docs/tasks/CORE-14-long-duration-coasting.md`: R8, first bullet, "without conversion", for a `Format` 1 file, which REGION-04 R10 reads and next writes as `Format` 2
- `docs/tasks/CORE-14-long-duration-coasting.md`: acceptance criteria, item 6, "every saved number unchanged", for `Format` and for the `Position` of an orbiting craft

What stays of CORE-14 R8: position, velocity, `Time` and "accuracy lost" of each saved trajectory are kept bit for bit.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-29 | First version. | — |
