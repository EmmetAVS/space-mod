# CORE-07 acceptance suite — freeze record

Suite revision: acceptance/CORE-07/v1
Contract revision: 40e0bc30146500b46b70d17fa4cbd73872d9a36c

- Node: CORE-07 (event detection and schedule). Spec: `docs/tasks/CORE-07-event-detection.md`,
  including approved CR-1, with the contract documents it lists. Verification level V1.
- Tag `acceptance/CORE-07/v1` on commit `5310f0d0958c37704656434c032dafe626b856bb`.
- Sources: `acceptance/src/test/java/core07/` (23 files). The shared `acceptance/build.gradle.kts`
  is unchanged.
- Manifest: `acceptance/CORE-07.MANIFEST.sha256`, SHA-256 of the manifest file
  `427843940be9f3d77da9f4291766dc2bd614d6786d4d485915fa511a95499b41`.
- Frozen 2026-12-21 by the verification agent (session verify-CORE-07), before any candidate was
  built or run and before any candidate's message or diff was read.

## One requirement is not asserted in full: CR-2 (proposed)

R2 B2, as CR-1 left it, cannot be met on some very short intervals (evidence and wording in the
report that raises it). `ProviderTest.boundsHoldAndErrorsCoverTheJitter` excuses a pair of states
only when all of these hold: the interval is under 1,000 µs; the departure exceeds what the largest
`error` R3.4 permits would allow; and the second differences within ±500 µs of the interval
account for it. It prints how many pairs it excused. A decision on CR-2 needs a new suite version.

## Interpretations

- The ceiling case (R3.4) is detected and `W` measured from `at` alone. Outside it, results are
  compared exactly.
- A suite-written trajectory has an honest `error`, so it is never in the ceiling case.
- `PREDICTION_END` at a failure instant has no state at that instant; the suite does not assert the
  event's `states` for failures, only for `committedUntil`.
- Not tested: whether re-adding a removed watch may repeat a delivered initial notice.

## Running

On the candidate with this suite restored:

```sh
(cd acceptance && shasum -a 256 -c CORE-07.MANIFEST.sha256)
./gradlew :core:check
./gradlew :acceptance:test --tests 'core07.*'
```

## Validation

The suite was run against a throwaway implementation of the public API written by the verifier in
its scratch space, to find errors in the tests themselves. The frozen sources pass against it. That
code is not a reference and is not part of the suite (an earlier WIP commit, `df31c6f`, holds a copy
made to survive a session break). No mutation run was done; the contrast cases of acceptance item 12
are the known-bad implementations.

## Case counts

| Class | Cases |
| --- | --- |
| `AcrossBodiesTest` | 6 |
| `ApiTest` | 7 |
| `ApsidesTest` | 22 |
| `CeilingTest` | 5 |
| `ClosedFormTest` | 55 |
| `ContrastTest` | 4 |
| `ErrorsTest` | 121 |
| `ExtremumTest` | 9 |
| `FailureLimitTest` | 26 |
| `KeplerReferenceTest` | 17 |
| `PoweredCrossingTest` | 5 |
| `ProviderTest` | 78 |
| `ScheduleStateTest` | 22 |
| `ScheduleTest` | 8 |
| `SlowCrossingTest` | 15 |
| `SplitShiftTest` | 14 |
| **Total** | **414** |

## Coverage

| Contract | Tests |
| --- | --- |
| R1 public API, records, threads, dependencies | `ApiTest`; `ProviderTest`; `:core:check` |
| R2 segments, states, B1, B2, P1 to P4; R3.4 error floor and ceiling | `ProviderTest` |
| R3.1 bit identity, hops, accuracy; R3.2 powered; R3.3 bodies and centres | `ProviderTest`, `ErrorsTest` |
| R3.4 ceiling case: crossings, extrema, schedule | `CeilingTest`, `ProviderTest` |
| R4 distance | every reference built on `Ref.distance`; `AcrossBodiesTest` |
| R5.1 to R5.3 crossings and failure | `ClosedFormTest`, `KeplerReferenceTest`, `SlowCrossingTest`, `PoweredCrossingTest`, `FailureLimitTest` |
| R5.4 work limit; R5.6 cost | `FailureLimitTest` |
| R5.5 independence | `SplitShiftTest` |
| R5.7 different bodies | `AcrossBodiesTest` |
| R6 extrema | `ExtremumTest`, `ClosedFormTest`, `CeilingTest` |
| R7 apsides | `ApsidesTest` |
| R8 events, identity, order | `ApiTest`, `ScheduleTest`, `ScheduleStateTest` |
| R9 predictability | `ScheduleStateTest` |
| R10 schedule | `ScheduleTest`, `ScheduleStateTest`, `CeilingTest` |
| R11 errors | `ErrorsTest` |
| R12 cost reporting | not a test; checked in the candidate message by the report |
| Acceptance items 1 to 12 | 1 `ClosedFormTest`; 2 `KeplerReferenceTest`; 3 `ApsidesTest`; 4 `PoweredCrossingTest`; 5 `Ref.verify` in items 1, 2, 4, 6 and `SlowCrossingTest`; 6 `SplitShiftTest`; 7 `AcrossBodiesTest`; 8 `FailureLimitTest`; 9 `ProviderTest`; 10 `ScheduleTest`, `ScheduleStateTest`; 11 `ErrorsTest`; 12 `ContrastTest` |

## What the author read

The task spec, its contract documents, CLAUDE.md, the verification policy, CORE-06's `suite.md`,
`acceptance/README.md` (in part), the Gradle build files, its own CORE-06 suite helpers, file names
under `core/src/main`, public signatures of core classes (`javap`), `prototypes/CORE-04/README.md`
(not the spike code), and commit subject lines on the node branch. Not read: the ExecPlan, any
candidate's message or diff, development tests, or the node's trajectory and event sources.
