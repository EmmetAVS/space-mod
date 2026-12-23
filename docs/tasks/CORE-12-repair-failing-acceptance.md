# CORE-12: Repair the failing acceptance suites

Roadmap node: **CORE-12** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V1

## Contract documents

- `docs/tasks/CORE-11-exact-time-propagation.md`: R2 (`ExactPropagation`), R5.2 (coasting of a `FlightPath`) and "Supersedes".
- `docs/tasks/CORE-06-initial-powered-flight.md`: `FlightPath` and the statements CORE-11 leaves in force.
- `docs/tasks/001-orbital-simulator.md`: "Performance" (the only CORE-01 timing ceiling).

## Objective

`./gradlew build` and `./gradlew :acceptance:performanceTest` fail on `main` because two frozen acceptance suites are wrong. CORE-06's suite still asserts coasting statements that CORE-11 replaced. CORE-01's performance test fails for a reason CORE-01's reports attribute to the suite itself. This node repairs both suites without weakening them. It changes no product code, test or contract outside `acceptance/`.

## Who does what

The verification agent of CORE-12 makes both suite changes, because implementation agents cannot read or edit `acceptance/`. This node's specification authorizes that agent to change the suite files of CORE-06 and CORE-01 as described here, and nothing else in any suite.

The implementation agent changes no code. Its candidate is an empty commit whose message reports the result of `./gradlew build` in the node worktree.

## Requirements

### R1. CORE-06's coasting assertions

In CORE-06's suite, `CoastTest.assertIsCore01` and `MultiIntervalTest.checkInterval` compare a coast with `μ > 0` against CORE-11 R5.2 instead of CORE-06 R4's first bullet. For a coast interval starting at boundary `b` and an instant `t > b` in it, the expected position and velocity are bit for bit those of `ExactPropagation.propagate(at(b).state.state, μ, t − b)`, with `t − b` subtracted as integers. Where an assertion covers a failing coast, the expected `COAST_FAILED` message names the reason that call returns.

Comparisons stay bit for bit. Coasts with `μ = 0`, burn intervals and every other assertion are unchanged.

### R2. CORE-01's performance test

The cause is confirmed before the test is changed. It is confirmed only if all of these hold on the unchanged suite and current `main`:

1. The failure of `PerformanceMeasurementTest` is its comparison of the mean time per call on the reference mix against 2.5 µs, and the test passes with that comparison removed.
2. The contract sets 2.5 µs only for the 2000-case envelope workload, which this test does not run.
3. CORE-01's freeze record says this measurement has no pass limit.

If so, that comparison is removed. The measurement still runs and still reports every figure it reported before. No other assertion of the test changes. The contract's ceiling and its manual JMH check are unchanged.

If any of the three does not hold, the test is not changed. The verification agent reports what it found and stops.

### R3. Nothing else is loosened

No test is skipped, deleted, excluded, filtered out, retagged or given a wider tolerance, and no build or test-selection setting changes. The one exception is the limit R2 removes. The number of executed cases of each suite is the same before and after. The two tests that skip without `-Pacceptance.heldout` keep doing so.

Any failure of `./gradlew build` or `./gradlew :acceptance:performanceTest` other than the ones R1 and R2 describe is investigated and reported with its cause. It is not excepted, and it is not repaired in another suite under this node.

### R4. Frozen revisions and records

One commit on `verify/CORE-12` contains both suite changes. It is tagged `acceptance/CORE-06/v2`, `acceptance/CORE-01/v3` and `acceptance/CORE-12/v1`. In it, `acceptance/CORE-06.MANIFEST.sha256` and `acceptance/MANIFEST.sha256` (CORE-01) are updated, listing the same files as before, and every manifest under `acceptance/` verifies.

The freeze record is `docs/verification/CORE-12/suite.md`, with `Suite revision: acceptance/CORE-12/v1`. It states the tags, the manifest hashes, each changed file, what changed and why, the R2 evidence, and what its author read. No file under `docs/verification/CORE-01/` or `docs/verification/CORE-06/` changes.

## Acceptance criteria

The final report of CORE-12's verification agent shows all of the following on the candidate.

1. **Before.** With the suites as on `main`, the CORE-06 coasting failures and the CORE-01 performance failure are reproduced, with counts, and each failure falls under R1 or R2.
2. **After.** With `acceptance/CORE-12/v1` restored, `./gradlew build` and `./gradlew :acceptance:performanceTest` pass.
3. **The new assertions can fail.** With a temporary, uncommitted change that moves the duration R1's expected call uses by one microsecond, both `assertIsCore01` and `checkInterval` fail. The change is then removed.
4. **R3.** Executed and skipped counts per suite before and after, and a review of `git diff` over `acceptance/` showing only the changes of R1, R2 and R4.

The verification agent's checkout has no `core` or `mod` development tests. For those, the evidence is the candidate message's `./gradlew build` in the node worktree, which has no `acceptance/`. The two runs together cover `./gradlew build`; the report says which part each one covered.

CORE-01's held-out set is not rerun: no accuracy case, held-out case or engine code changes.

## Out of scope

- Product code, development tests, build files and contract documents.
- Setting CORE-01's baseline B, or running its JMH benchmark.
- Other suites, and coasting assertions that pass today.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-23 | First version. | — |
