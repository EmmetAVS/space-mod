# CORE-07 acceptance suite — freeze record

Suite revision: acceptance/CORE-07/v2
Contract revision: 0c4d6108d6f6d4868fdad50b1e8bf44e5ccde293

- Node: CORE-07 (event detection and schedule). Spec: `docs/tasks/CORE-07-event-detection.md`,
  including approved CR-3 (which reverses CR-1), with the contract documents it lists, now including
  CORE-11. Verification level V1.
- Tag `acceptance/CORE-07/v2` on commit `98350be2d12cac621d4444f741ee8066cdd75fb0`.
- Sources: `acceptance/src/test/java/core07/` (24 files). The shared `acceptance/build.gradle.kts`
  is unchanged.
- Manifest: `acceptance/CORE-07.MANIFEST.sha256`, SHA-256 of the manifest file
  `72ee0c1c7307893b44918575adeb6ffdc0111b038914bf8293fefbe944624581`.
- Frozen 2026-12-22 by the verification agent (session verify-CORE-07), before candidate C4 was
  built or run and before its message or diff was read.

## Changes from v1, and why

The requester approved CR-3 as contract revision `0c4d610`. v1 tests the superseded contract.

- Removed the ceiling case: `CeilingTest`, and in `ProviderTest` the allowance for jitter and the
  CR-2 excusal. CR-2 was rejected.
- `ProviderTest`: `KeplerCoast` follows `HopCoast` (R3.1), also to 2^20 hops; the floor on `error` is
  the second difference itself; B2 and the floor are required exactly in the smooth range, which each
  sample finds from `at`; B1 and the ceiling also outside it; bounds on powered intervals spanning
  many burns, and on nearly circular orbits (acceptance item 9).
- New `LateHopTest`: exact lists, extrema and schedule deliveries where v1 allowed for jitter, and
  CORE-11's reference cases.
- New `DeepPathTest`: acceptance item 13, R5 and R6 outside the smooth range, R10.10.
- `ScheduleTest`: the open-ended burn of one object now ends at 3,600 s. Open, its burn interval
  passes CORE-06 R7's six hours after 24,600 s, which puts it outside the smooth range, where v2 may
  not require the exact events that test compares. Open-ended burns remain in `PoweredCrossingTest`
  and `LateHopTest`. No result of any candidate led to this change.

## Interpretations

- A trajectory written by the suite has an honest `error` and is always in the smooth range.
- `KeplerCoast.accuracyGuaranteed` equals `HopCoast`'s when the record's accuracy is not lost. R3.1
  says "only if"; R2 ("as in CORE-01 and CORE-06") is read as giving the other direction.
- The bit equality of `mod`'s `CoastingOrbit` with `HopCoast` is CORE-11's and is not retested.
- On paths through a body a search may end with `WORK_LIMIT`, after `Z`; only the first path,
  over a day against the Earth, is required to end `COMPLETE` (acceptance item 13).
- `PREDICTION_END` at a failure instant has no state at that instant; the suite does not assert the
  event's `states` for failures, only for `committedUntil`.
- Not tested: whether re-adding a removed watch may repeat a delivered initial notice.

## Running

On the candidate with this suite restored (remove files of an earlier suite revision first):

```sh
(cd acceptance && shasum -a 256 -c CORE-07.MANIFEST.sha256)
./gradlew :core:check
./gradlew :acceptance:test --tests 'core07.*'
```

## Validation

The suite was run against a throwaway implementation of the public API written by the verifier, to
find errors in the tests themselves. The frozen sources pass against it. That code is not a
reference and is not part of the suite (commit `65860edc1518ab369ef5a64b24e74d6e0f8c6b56` holds a copy). The run found one error
in a new test and one defect in the throwaway code (its `maxDistance` on nearly circular orbits, which
acceptance item 9 exists to catch). A second run, instrumented to report reference states outside
the smooth range, led to the changes to `ScheduleTest` and to the sampling of `ProviderTest` above.
No mutation run was done; the contrast cases of acceptance item 12 are the known-bad
implementations. The new tests of items 9 and 13 have no known-bad implementation of their own.

Since CORE-11 removed the jitter, the slow crossings between two coasts late in a hop change side
once. Repeated changes of side are exercised by `SlowCrossingTest` and by
`LateHopTest.slowCrossingsNearAnApsis`, which asserts that there are several.

## Case counts

| Class | Cases |
| --- | --- |
| `AcrossBodiesTest` | 6 |
| `ApiTest` | 7 |
| `ApsidesTest` | 22 |
| `ClosedFormTest` | 55 |
| `ContrastTest` | 4 |
| `DeepPathTest` | 13 |
| `ErrorsTest` | 121 |
| `ExtremumTest` | 9 |
| `FailureLimitTest` | 26 |
| `KeplerReferenceTest` | 17 |
| `LateHopTest` | 11 |
| `PoweredCrossingTest` | 5 |
| `ProviderTest` | 120 |
| `ScheduleStateTest` | 22 |
| `ScheduleTest` | 8 |
| `SlowCrossingTest` | 15 |
| `SplitShiftTest` | 14 |
| **Total** | **475** |

## Coverage

| Contract | Tests |
| --- | --- |
| R1 public API, records, threads, dependencies | `ApiTest`; `ProviderTest`; `:core:check` |
| R2 segments, states, B1, B2, P1 to P4; R3.4 floor and ceiling | `ProviderTest` |
| R3.1 `HopCoast`, accuracy, far instants; R3.2 powered; R3.3 bodies and centres | `ProviderTest`, `ErrorsTest` |
| R3.4 smooth range and outside it | `ProviderTest`, `DeepPathTest`, `LateHopTest` |
| R4 distance | every reference built on `Ref.distance`; `AcrossBodiesTest` |
| R5.1 to R5.3 crossings and failure | `ClosedFormTest`, `KeplerReferenceTest`, `SlowCrossingTest`, `LateHopTest`, `PoweredCrossingTest`, `FailureLimitTest` |
| R5.4 work limit; R5.6 cost | `FailureLimitTest` |
| R5.5 independence | `SplitShiftTest`, `LateHopTest` |
| R5.7 different bodies | `AcrossBodiesTest` |
| R5 outside the smooth range | `DeepPathTest` |
| R6 extrema | `ExtremumTest`, `ClosedFormTest`, `LateHopTest`, `DeepPathTest` |
| R7 apsides | `ApsidesTest` |
| R8 events, identity, order | `ApiTest`, `ScheduleTest`, `ScheduleStateTest` |
| R9 predictability | `ScheduleStateTest`, `DeepPathTest` |
| R10 schedule | `ScheduleTest`, `ScheduleStateTest`, `LateHopTest`; R10.10 `DeepPathTest` |
| R11 errors | `ErrorsTest` |
| R12 cost reporting | not a test; checked in the candidate message by the report |
| Acceptance items 1 to 13 | 1 `ClosedFormTest`; 2 `KeplerReferenceTest`; 3 `ApsidesTest`; 4 `PoweredCrossingTest`; 5 `Ref.verify` in items 1, 2, 4, 6, `SlowCrossingTest`, `LateHopTest`; 6 `SplitShiftTest`; 7 `AcrossBodiesTest`; 8 `FailureLimitTest`; 9 `ProviderTest`; 10 `ScheduleTest`, `ScheduleStateTest`; 11 `ErrorsTest`; 12 `ContrastTest`; 13 `DeepPathTest` |

## What the author read

For v1: the task spec, its contract documents, CLAUDE.md, the verification policy, CORE-06's
`suite.md`, `acceptance/README.md` (in part), the Gradle build files, its own CORE-06 suite helpers,
file names under `core/src/main`, public signatures of core classes (`javap`),
`prototypes/CORE-04/README.md` (not the spike code), and commit subject lines on the node branch; then
its own v1 report and handoff note, which record C2's candidate message. For v2 also: the current
spec and its diff since v1's revision, the CORE-11 spec, and commit subject lines and dates on `main`
and the node branch. Not read: the ExecPlan, any candidate's diff, C3's or C4's message, development
tests, or the node's trajectory and event sources.
