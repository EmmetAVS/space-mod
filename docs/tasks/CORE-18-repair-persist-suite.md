# CORE-18: Repair the case of PERSIST-01's suite that fails on `main`

Roadmap node: **CORE-18** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V1

## Contract documents

- `docs/tasks/PERSIST-01-persistent-universe-state.md`
- `docs/tasks/CORE-14-long-duration-coasting.md`: what it supersedes of PERSIST-01.
- `docs/tasks/REGION-04-local-region-manager.md`: R3 and "Supersedes".

## Objective

`p01.AccuracyTest.anUnguaranteedBurnSetsItAndItStays`, a case of `persist01Test`, fails on `main` with `not within 20 ticks: craft <id> in its region` (CORE-08 report R007 on `verify/CORE-08`, "The failed step"). This node makes it assert what REGION-04 requires, so that it passes whenever the mod meets that.

## Cause

Established in planning, before any change. **The case asks for more than REGION-04 R3 does; the mod does not break R3.**

R3 says that a loaded craft in a region is at the position that its state corresponds to, within 1 mm, at a clock value no more than one tick old. The case reads `position` from `spacemod craft record`, reads the craft entity one server tick later, and requires the two within 1 mm. That admits only the clock value of the earlier tick.

The position that a craft's state corresponds to is computed from the craft's state and its region's origin. The two are separate trajectories, and 3×10¹² m from the Sun neighbouring `double` values are 0.49 mm apart, so their rounding differs from tick to tick and the computed position moves by several millimetres. The entity follows it at every tick.

Measured on `main` at `ffe49d6253`, on 241 consecutive ticks of a craft 3×10¹² m from the Sun, not on a coordinate axis, with a player seated by command while it was not loaded (`sessions/CORE-18/`; its kept results are beside it):

| The entity, read at clock value c, compared with | Over 1 mm | Largest distance |
| --- | --- | --- |
| `position` of `craft record` at c | 0 of 241 | 0.000000 mm |
| the position recomputed from `craft record`'s `state` and `region record`'s `anchor` and `origin` at c | 0 of 241 | 0.000000 mm |
| `position` of `craft record` one tick before c, as the case does | 225 of 241 | 7.972 mm |

The case's failing distances, 1.2 to 7.8 mm, are of that size. At every distance tried, the entity was at the position of the current clock value to 0.000000 mm. What grows with the distance from the Sun is the movement from one tick to the next (largest seen, craft off the coordinate axes):

| Distance from the Sun | Movement in one tick |
| --- | --- |
| 10¹⁰ m | 0.004 mm |
| 1.5×10¹¹ m (the Earth's) | 0.36 mm |
| 3×10¹² m | 7.97 mm |
| 1.2×10¹³ m | 31.8 mm |

## Who does what

As in CORE-17. The verification agent of CORE-18 makes the suite change, because implementation agents cannot read or edit `acceptance/`. This specification authorizes that agent to change the files of the PERSIST-01 suite as described here, and nothing else in any suite.

The implementation agent changes no product code, development test or build file. Its candidate is an empty commit whose message reports the result of `./gradlew build` in the node worktree.

## Requirements

### R1. What the case asserts

Where the case now waits for the craft entity to be within 1 mm of the position that `craft record` gave one server tick before, it requires instead, at some server tick within the same 20:

- the craft entity is in the world, and, read at clock value c, is within 1 mm of the `position` that `spacemod craft record` gives at c, or of the one it gives at c less one tick (50,000 µs);
- each `position` used is a position, not `none`, and the `time` printed with it is the clock value named.

This is REGION-04 R3, with PERSIST-01 R2's 20 ticks. The 1 mm and the 20 ticks do not change.

### R2. Nothing else is loosened

- No other assertion of this case and no other case changes in what it asserts. If the comparison is in code that other cases share, they keep the behaviour they have.
- No case is added, removed, skipped, disabled, filtered out, merged or split. `persist01Test` executes 240 cases with none skipped.
- The case keeps its subject: an orbiting craft 3×10¹² m from the Sun, seated by command while not loaded, and what it checks afterwards.
- No build or test-selection setting changes, and no earlier-build script.

### R3. Other failures

If the changed case still fails, or another case fails in a run that criterion 2 counts, the cause is investigated and reported with reproduction steps against public behaviour. It is not excepted, and no case is changed to pass it. The verdict is then `fail`, and the requester decides what happens next.

If the evidence shows that the mod does break a requirement, the "Cause" above is wrong. The fix then needs a revision of this specification: it is made under `mod` with a regression test, the report and the candidate say so plainly, and CORE-08 then needs a new candidate. With the cause as found, CORE-08's candidate is not affected.

### R4. Frozen revisions and records

One commit on `verify/CORE-18` contains the suite change. It is tagged with the next unused version of the PERSIST-01 suite and with `acceptance/CORE-18/v1`. In it, the suite's manifest is updated, listing the same files as before, and every manifest under `acceptance/` verifies.

The freeze record is `docs/verification/CORE-18/suite.md`, with `Suite revision: acceptance/CORE-18/v1`. It states the tags, the manifest hashes, what its author read, and for each changed file what changed. No file under `docs/verification/PERSIST-01/` changes.

A correction after the freeze follows the verification policy (§2 item 6), within R1 and R2.

## Acceptance criteria

The final report of CORE-18's verification agent shows all of the following on the candidate, which contains `main` and differs from it only under `docs/` and `sessions/`. The report names the `main` commit.

1. **Before.** With the suites as on `main`, the class `p01.AccuracyTest` or the whole step is run until the case fails, and the failure is listed.
2. **After.** With `acceptance/CORE-18/v1` restored, by the suite's documented commands with its earlier-build scripts:
   - the whole step `persist01Test` passes five runs in a row: 240 cases executed, 0 failed, 0 errored, 0 skipped in each;
   - the class `p01.AccuracyTest` passes five runs in a row.

   Every run made with the frozen suite is listed, whatever its result. A run of the case alone is not evidence: it passed alone 3 of 3 while failing in the class and the step.
3. **The cause is confirmed independently.** At the point R1 describes, the distances from the entity to both positions are recorded, and at least one sample is over 1 mm from the earlier one and within 1 mm of the other. Temporary logging is not committed.
4. **The new assertion can fail.** With its expectation made wrong, for example by 2 mm added to both positions, the case fails. The change is not committed.
5. **R2.** A review of `git diff` over `acceptance/` shows only changes that R1 and R4 allow, and every manifest verifies.
6. `./gradlew build` passes. The verification agent's checkout has no `core` or `mod` development tests, so for those the evidence is the candidate message's `./gradlew build` in the node worktree; the report says which part each run covered.

## Out of scope

- Product code, development tests and build files.
- That a craft far from the Sun moves from tick to tick against its region, by the amounts under "Cause". R3 allows it only because it measures against the same rounded state. This node does not make it acceptable: preventing it takes a new requirement and a change under `mod` or `core`, for a node of its own.
- Other cases and other suites.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-31 | First version. | — |
