# CORE-06 acceptance suite — freeze record

Suite revision: acceptance/CORE-06/v1
Contract revision: e7195fb403a9ed9791707de0786493ee0275b8d9

- Node: CORE-06 (powered flight). Spec: `docs/tasks/CORE-06-initial-powered-flight.md`, including
  approved CR-1 and CR-2. Contract documents: `docs/tasks/001-orbital-simulator.md`,
  `docs/decisions/CORE-02-coordinate-time-identity.md` (§1, §2, §3, §7). Verification level V1.
- Tag `acceptance/CORE-06/v1` on commit `056f9e8c15285d5f6a0f6c389771e748b096d02f`.
- Sources: `acceptance/src/test/java/core06/`. The shared `acceptance/build.gradle.kts` is unchanged.
- Manifest: `acceptance/CORE-06.MANIFEST.sha256`, SHA-256 of the manifest file
  `2f0e3ae117cf6b8ad276ee334e6338c6a451cf400a3e04536efd697231ea7f71`.
- Frozen 2026-12-15 by the verification agent (session verify-CORE-06), before any candidate was
  built, run or read.

## Running

On the candidate with this suite restored:

```sh
(cd acceptance && shasum -a 256 -c CORE-06.MANIFEST.sha256)
./gradlew :core:check
./gradlew :acceptance:test --tests 'core06.*'              # everything except R8
./gradlew :acceptance:performanceTest --tests 'core06.*'   # R8; run alone, no other heavy load
```

## Case counts

| Class | Cases |
| --- | --- |
| `ApiAndArgumentsTest` | 122 |
| `ChainedIntervalsTest` | 1 |
| `CoastTest` | 147 |
| `FlightAndPredictionTest` | 124 |
| `FreeSpaceTest` | 240 |
| `MultiIntervalTest` | 69 |
| `PoweredFlightTest` | 148 |
| `PropellantTest` | 140 |
| `RangeFlagTest` | 62 (2 are preconditions on the suite's own cases) |
| `ReferenceCasesTest` | 7 |
| `ReferenceIntegratorTest` | 2 (checks of the suite's reference; no candidate code) |
| **`test`** | **1062** |
| `CostTest` (tag `performance`, task `performanceTest`) | 14 |
| **Total** | **1076** |

## Coverage

| Contract | Tests |
| --- | --- |
| R1 public API, signatures, dependencies | `ApiAndArgumentsTest.publicApi`, `dependsOnlyOnTheJdkAndTheOrbitPackage`; `:core:check` |
| R1 exception table, accepted edges, list copy, normalised direction | `ApiAndArgumentsTest` |
| R2 model: gravity, mass flow, rotating thrust (both senses, cone, about the thrust axis), exhaustion between microseconds, mid-burn encounters | `PoweredFlightTest`, `FreeSpaceTest`, `ReferenceCasesTest` |
| R3 anchor bit for bit, `thrusting`, propellant monotone and constant without burn time | `PropellantTest` |
| R4 bit-identity with CORE-01, `μ = 0` tolerance, zero-propellant burns, ignition from rest, `COAST_FAILED` and its message, persistence of a failure | `CoastTest`, `MultiIntervalTest` |
| R5.1 query history and concurrency | `FlightAndPredictionTest.queryHistoryDoesNotMatter` |
| R5.2 the future does not matter (cut, later burn added, open-ended) | `FlightAndPredictionTest.theFutureDoesNotMatter` |
| R5.3 re-anchoring at every boundary | `FlightAndPredictionTest.reanchoringAtABoundaryDoesNotMatter` |
| R6 per-interval limits, including from mid-path boundaries and after exhaustion | `PoweredFlightTest`, `FreeSpaceTest`, `MultiIntervalTest` |
| R6 chained intervals | `ChainedIntervalsTest` |
| R6 exhaustion time, all four bullets (third as amended by CR-1) | `PropellantTest`, `ReferenceCasesTest.caseBExhaustionTime` |
| R7 flag: every input and duration bound, state bounds at the start and at the last instant, earlier intervals, coasts, coast from an exhaustion state | `RangeFlagTest`; `true` asserted on every query of `PoweredFlightTest` |
| R7 outside the range: finite result or failure; the CR-2 exception | `RangeFlagTest` |
| R8 432,000-tick ceiling; 13 hostile single-burn calls under 30 s each | `CostTest` |
| Reference cases A to F, against the published values | `ReferenceCasesTest` |

## Method

Expected values for powered flight come from `core06/Hp.java`: a Taylor-series integration of R2
(order 32, 40 significant digits, `BigDecimal`) written for this suite from the contract. It is
evaluated at test time from the exact doubles that `at(b)` returned, as R6 defines the reference.
Free-space fixed-direction burns are compared with the closed form instead. Coasts with `μ > 0`
are compared bit for bit with `KeplerPropagator`, as R4 defines them. Tolerances are the
contract's; the suite adds none.

## Interpretations

None of these needs a contract change. They state where the suite asserts less than it might.

- **I1.** Where R7 says "either" (within 1 % of a bound), the flag is not asserted. Case F has
  `v_e` exactly at its upper bound, so its values are checked against R6 and its flag is not.
- **I2.** Outside the range a `Failure` is accepted wherever `accuracyGuaranteed` would have to be
  false, as R7 allows.
- **I3.** For a coast from an exhaustion state that falls radially into the body, either
  `UNSUPPORTED_RADIAL` or `UNSUPPORTED_MIN_DISTANCE` is accepted in the message: the exhaustion
  state is internal and need not be exactly radial.
- **I4.** `NullPointerException` is required for null arguments of `FlightState`, `Burn` and
  `FlightPath`. The constructors of the two result records are not tested.
- **I5.** "Depending only on the JDK and `spacemod.orbit`" is checked on the class references in
  the compiled `spacemod.flight` classes.

## Suite validation

Run before the freeze, against a scratch implementation of the API written by the verifier
outside the repository and not committed.

- The reference integrator reproduces all published values of cases A to F to their rounding
  (0.51e-6 m, 0.51e-9 m/s) and agrees with the rocket equation to better than 1e-17 m and
  1e-20 m/s on three burns. Both checks are part of the suite (`ReferenceIntegratorTest`).
- All 1062 `test` cases pass against the scratch implementation, so none is unsatisfiable as
  written.
- The scratch implementation re-integrates from the anchor on every call. `CostTest` rejects it
  (107.9 s against the 30 s ceiling), which is the mistake R8 targets.
- 17 known-bad variants of it, each with one defect, run against the 1062 `test` cases. All 17
  were detected:

  | Defect | Failing cases |
  | --- | --- |
  | Burn list not copied | 1 |
  | Direction not normalised | 1 |
  | CORE-01 reason missing from the message | 3 |
  | Coast always reports guaranteed accuracy | 3 |
  | No 30-day limit on a free-space coast | 4 |
  | No duration or turn limits on a burn | 5 |
  | `thrusting` true at a burn's end | 8 |
  | Turning phase measured from the anchor | 18 |
  | Answer depends on earlier queries | 32 |
  | `accuracyGuaranteed` always true | 33 |
  | Step size from the orbital time scale only | 51 |
  | Rotation sense reversed | 68 |
  | Exhaustion rounded up to a whole second | 68 |
  | Times converted to seconds before subtracting | 103 |
  | Exhaustion time off by 3 µs | 125 |
  | No gravity during a burn | 162 |
  | Constant mass during a burn | 408 |

## What the author read

- The contract at `e7195fb`: the task spec and both contract documents.
- `CLAUDE.md`, `docs/verification/README.md`, CORE-06's and neighbouring rows of `docs/roadmap.md`.
- For build layout only: `settings.gradle.kts`, `core/build.gradle.kts`, `gradle/`,
  `acceptance/build.gradle.kts`, `acceptance/README.md`, `docs/verification/CORE-01/suite.md`, the
  file names under `core/src/main`, and the file names changed by tag `acceptance/CORE-03/v1`.
- Commit subjects on `node/CORE-06-initial-powered-flight` and whether each candidate contains the
  contract revision.

Not read before the freeze: the ExecPlan, anything in `spacemod.flight`, the messages or diffs of
candidates C1 and C2, development tests, reference tooling, or any node worktree.

## Change log

- v1: first frozen suite for CORE-06.
