# CORE-03 acceptance suite — freeze record

Suite revision: acceptance/CORE-03/v1
Contract revision: 99bf3eca424b129bc1cb2c0f0e6825b4c78a21e4

- Node: CORE-03 (frames and time library). Spec: `docs/tasks/CORE-03-frames-and-time.md`. Verification
  level V1. Contract documents: `docs/decisions/CORE-02-coordinate-time-identity.md` (§1–§7 as the spec
  scopes them).
- Tag `acceptance/CORE-03/v1` on commit `34594e07745e53f50cba15f4ed00299fb7de2406` (`verify/CORE-03`).
- Suite sources: `acceptance/src/test/java/core03/`. Manifest: `acceptance/CORE-03.MANIFEST.sha256`,
  SHA-256 of the manifest file `5a44555e40af38513e0d224f662eb44e2ce916fa9b3dbc1b6fe9a429f5ff7b34`.
  Verify with `cd acceptance && shasum -a 256 -c CORE-03.MANIFEST.sha256`. CORE-01's suite, its manifest
  and the shared build script are unchanged.
- v1 frozen 2026-12-15 by the verification agent (session verify-CORE-03), before any evaluation.
- Run, on a tree that contains the implementation: `./gradlew :acceptance:test --tests 'core03.*'`
  (under a minute).

## Method

Expected values are the contract's formulas evaluated in `BigDecimal` at 110 significant digits
(`Exact`, `Ref`), including π, sine and cosine, with rotations and spin axes normalised in that
arithmetic. A `Rotation` argument's exact value is that of its stored components divided by their norm;
the constructor's own normalisation is checked separately against R3's `1e-15`. Each vector check uses
the R9 bound plus the `1e-12` floor and each rotation check the R9 angle bound, with no extra slack.
Inputs are seeded.

## Case counts

2 976 JUnit test cases, many of them aggregates over seeded inputs.

| Group | JUnit cases | Seeded inputs |
| --- | --- | --- |
| `WorkedExamplesTest` | 13 | the examples themselves |
| `AccuracyTest` | 17 | 4 000 per row: every row of both R9 tables except `convert`; each of the four operations in the `64ε` row separately |
| `BodyFramesTest` | 12 | 6 000 conversions on random trees (`convert` row), 2 000 sibling conversions at 1 au, 2 000 same-body |
| `AstronomicalDistanceTest` | 2 | 4 000 per direction |
| `RoundTripTest` | 6 | 5 000 per row of the round-trip table |
| `TimeTest` | 13 | 500 000 differences, 300 000 `plusSeconds`, 1 000 000 inverse pairs, 20 002 exact halves |
| `ErrorsTest` | 2 906 | plus 20 000 constructor normalisations and 200 000 inputs outside the supported range |
| `ApiAndPurityTest` | 7 | 20 000 bit-for-bit records, 100 000 `M` / `Mᵀ` vectors, 1 500 input sets repeated and shared across 8 threads |

## Coverage

| Contract | Tests |
| --- | --- |
| Public API | `ApiAndPurityTest.signatures` |
| R1 immutability, thread safety, determinism | `ApiAndPurityTest` (final fields, repeated calls through JIT compilation, shared across threads) |
| R2 time; acceptance criterion 5 | `TimeTest` |
| R3 rotations | `AccuracyTest.rotation*`; `ErrorsTest.rotationConstructor`, `rotationStoresTheNormalisedQuaternion`, `identityAndSigns`, `advancedOverflowingDifference` |
| R4 native axes | `ApiAndPurityTest.nativeAxesVectorsAreExact`; `AccuracyTest.nativeAxes*` |
| R4 body-centred frames, `BodyTree.of` | `BodyFramesTest` (siblings, up, down, other branches, large states above the common ancestor, cycles, chain length, no common ancestor, propagated exceptions, catalog) |
| R5 body-fixed frames | `AccuracyTest.bodyFixed*` (non-axis-aligned, retrograde and zero rates, negative times, inputs not exactly unit or perpendicular); `ErrorsTest.bodyFixedConstructor`, `mismatches` |
| R6 ship-local frames | `AccuracyTest.ship*`; `ErrorsTest.mismatches` |
| R7 local-region frames | `AccuracyTest.region*`; `ErrorsTest.mismatches` |
| R8 nulls | `ErrorsTest.nulls` |
| R8 non-finite inputs | `ErrorsTest.nonFiniteInputs` |
| R8 non-finite results | `ErrorsTest.nonFiniteResults` (exact result beyond `Double.MAX_VALUE` → `ArithmeticException`), `noOperationReturnsANonFiniteNumber` |
| R9 bounds | `AccuracyTest`, `BodyFramesTest.accuracyOnRandomTrees` |
| R9 state records hold their values | `ApiAndPurityTest.stateRecordsHoldTheirValues` |
| AC1 worked examples | `WorkedExamplesTest` |
| AC2 independent values | `AccuracyTest`, `BodyFramesTest` |
| AC3 astronomical distances | `AstronomicalDistanceTest`; `BodyFramesTest.siblingsFarFromTheRoot` |
| AC4 round trips | `RoundTripTest` |
| AC5 time | `TimeTest` |
| AC6 errors | `ErrorsTest`, `BodyFramesTest`, `TimeTest` |

## Points the suite deliberately leaves open

Where the contract admits more than one reading, the suite accepts all of them:

- R4's 64-body limit: a chain of 64 bodies must work and chains of 66 or more must be rejected; a chain
  of exactly 65 is not tested, since that depends on whether the starting body is counted.
- R4: converting a body to itself on a cyclic or over-long chain is not tested (two clauses apply).
- R4: the sign of a zero produced by `M` or `Mᵀ` is not constrained.
- R8: far outside the supported range, where an intermediate value can overflow although the exact
  result is finite, a finite result, `ArithmeticException` and `IllegalArgumentException` are all
  accepted. A returned NaN or infinity never is.

## What the author read

- `docs/tasks/CORE-03-frames-and-time.md` and `docs/decisions/CORE-02-coordinate-time-identity.md` at the
  contract revision.
- `CLAUDE.md`, `docs/verification/README.md`, the CORE-03 rows of `docs/roadmap.md`, matching lines of
  `tools/harness/README.md`.
- The first part of `docs/tasks/BODY-01-body-catalog.md` (what `BodyCatalog.state` means).
- Public signatures, via `javap -public` on a build of `main` at `f08a403` (which has no CORE-03 code), of
  `Vector3`, `StateVector`, `BodyCatalog`, `Body` and `OrbitalElements`.
- CORE-01's suite layout, build scripts and freeze record, for conventions.
- From `node/CORE-03-frames-and-times`: only the SHA, date and subject line of candidate C1, to learn that
  it exists. Not its message, diff or files.

Not read: the ExecPlan, implementation sources, development tests, reference tooling, the node worktree.

## Suite validation

Before the freeze the suite was run against a throwaway implementation of the API written by the author
from the contract, in plain `double` arithmetic, outside the repository.

- **Feasibility and reference cross-check.** All 2 976 cases pass. The worst error/tolerance ratio over
  all R9 rows was 0.34 (`Rotation.advanced`), so the bounds are attainable without special techniques and
  the decimal reference agrees with an independent evaluation of the formulas.
- **Known-bad variants.** Eleven single-defect variants of that implementation, all detected:

  | Variant | Failing cases | Detected by (among others) |
  | --- | --- | --- |
  | ship → native through a rounded astronomical state | 3 | `regionToNativeFromShip`, `shipToNativeAt1au` |
  | native → ship through a rounded astronomical state | 3 | `regionToShip`, `nativeToShipAt1au` |
  | `after` composed in the opposite order | 4 | `rotationAfter`, `rotationAdvanced` |
  | `toFixed` without the `ω (k × r)` term | 4 | `bodyFixedToFixed`, `inertialFixedInertial` |
  | `Math.rint` in place of `Math.round` | 3 | `halvesOfAMicrosecondRoundTowardsPositiveInfinity` |
  | `plusSeconds` saturating | 3 | `productOutsideTheLongRange` |
  | `convert` through the root | 3 | `siblingsFarFromTheRoot`, `accuracyOnRandomTrees` |
  | reference direction not projected off the spin axis | 2 | `bodyFixedToFixed`, `bodyFixedToInertial` |
  | instants converted to seconds before subtracting | 1 | `rotationAdvanced` |
  | non-finite result reported as `IllegalArgumentException` | 29 | `nonFiniteResults` |
  | region frame ignoring `t` in mismatch checks | 12 | `mismatches` |
