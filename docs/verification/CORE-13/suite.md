# CORE-13 acceptance suite — freeze record

Suite revision: acceptance/CORE-13/v1
Contract revision: 0127eac2d59c0ea609c70aee5c47da6fb684a4ee

- Node: CORE-13. Spec: `docs/tasks/CORE-13-propagator-audit-fixes.md`. Contract documents:
  `docs/tasks/001-orbital-simulator.md`, `docs/tasks/CORE-11-exact-time-propagation.md`,
  `docs/tasks/BODY-01-body-catalog.md`. Verification level V1.
- Commit `6b5755a9c2e1a7a26878020bcc18f40c2cbc2b8d`, tagged `acceptance/CORE-13/v1` and
  `acceptance/CORE-11/v2`.
- Frozen 2026-12-23 by the verification agent (session verify-CORE-13). No candidate existed.

## Manifests

SHA-256 of each manifest file at the tagged commit; verify with
`cd acceptance && shasum -a 256 -c <manifest>`.

| Manifest | SHA-256 | Files | Change |
| --- | --- | --- | --- |
| `CORE-13.MANIFEST.sha256` | `a921e003f9ab1b960611dc63f9efa836e18edc448a77253158d25de182f60343` | 23 | new |
| `CORE-11.MANIFEST.sha256` (CORE-11 v2) | `81e9c7c22de38461096ede60a0810761359ed2f6e0ba4ee66ff1b5fbfa505c11` | 23 | was `26b99c82e6469a6db40dff31f9f400acb043ae6c2277e789ba6b2c6309a6c1e7` |

The manifests of CORE-01, CORE-03, CORE-06, CORE-07 and PERSIST-01 are unchanged and verify.

## Running

See `acceptance/core13/README.md`.

## Coverage

| Contract | Checked by |
| --- | --- |
| R1 cases A to C; boundary spans at every fraction; precedence; failure diagnostics | `RuleTest`, on spans classified at 110 digits and again at 150 |
| R1 at more spans, searched in double-double arithmetic | `RuleSearchTest.randomSpansAtTheBoundary` |
| R1 time limit | `RuleTest.oneCallTakesAtMostHalfASecond`; `RuleSearchTest.slowestCalls`, which also changes the slowest inputs to find slower ones |
| R2 cases D to G; samples over the range, in the corner `μ ≥ 1e18`, `\|r₀\| ≤ 1 km`, and in the regions R2 names | `AccuracyTest`, against 110-digit states |
| R2 search from bad cases for worse ones | `SearchTest`: seven families, 60 climbers each |
| R2 `accuracyGuaranteed` as before; inputs that must still succeed; other settings | `KeepTest.flagsAndSuccesses` |
| R3 bit equality in every field; failures | `KeepTest.ellipsesAboutCatalogBodies`, `failuresAboutCatalogBodies` |
| CORE-11 R5.5 as replaced | `KeepTest.hopCoastsAtWholeHops` |
| CORE-11 R3 | `SmoothTest`, on the paths that may change, with dense scans where agreement with the earlier propagator starts or stops; CORE-11's suite for the rest |
| R4 guard cases against each listed change | `developer-checks.sh`, run by the requester; the verifier writes the patches and judges the results |
| R4 final fields | `FinalFieldsTest` |
| R4 and R6 documentation | reading `docs/orbit-engine.md` at evaluation, against the source for names and values |
| R5 | `developer-checks.sh` (engine benchmark); `core11Performance` (stand-in, ratio only) |
| R5 `envelope.csv` unchanged | its blob in the candidate is still `3ae3344fcf54d51aa7cfa3520f6046c3a7d76bc5` |
| Criterion 6 | `:acceptance:test` with `-Pacceptance.heldout=<snapshot 1734079c16a53b99>` at the final evaluation |
| Criterion 7 | `./gradlew build`; `developer-checks.sh` for the development tests; CORE-11's suite v2 |

## Case counts

| Set | Count |
| --- | --- |
| `rule.csv` | 9,143: 3 from the spec, 8,810 in the range (4,669 must fail), 330 outside it (167 must fail) |
| `accuracy.csv` | 2,404: 4 from the spec, range 700, corner 500, flyby 500, revolutions 300, barely bound 400 |
| `core13` tests in `:acceptance:test` | 8 |
| `core13Test` | 17: `SelfCheckTest` 3, `SearchTest` 7, `RuleSearchTest` 2, `KeepTest` 4, `SmoothTest` 1 |
| Random boundary spans | 178,491 of 600,000 draws |
| Search | about 390,000 samples and 715,000 changes in each family |
| Results bound to be bit-identical | 2,394,450, and 286,250 whole hops |
| Earlier successes compared for flags | 919,009 |

## Changes to CORE-11's suite

Criterion 7 asks that assertions of superseded statements become assertions of R3. Three files
changed; every other file keeps its hash.

| File | Change |
| --- | --- |
| `PropagatorTest.java` | R4, first and fourth bullets: bits must be equal where R3 keeps them, no longer wherever a span ends at `0.3 \|r₀\|` or more. Every other supported result is held to CORE-01's limits. |
| `PropagatorTest.java` | R4, third bullet: a success may become `UNSUPPORTED_MIN_DISTANCE` if the span meets the near-radial rule. R3, second bullet: earlier numerical failures about a catalog body keep their reason. |
| `HopCoastTest.java` | R5.5: whole hops are compared while each hop is an ellipse that R3 keeps. |
| `C.java` | `keptByCore13`, the condition used by both. |
| `PropagatorTest.java`, `HopCoastTest.java` | Four minimum sample counts, which only guard against an empty test, follow the narrower claim: 50,000 → 20,000, 2,000 → 500, 1,000 → 0, 800 → 600. |

CORE-11's suite compares with the propagator from before CORE-11 (`3bdc9c9`), which differs from
CORE-13's earlier propagator (`f8611f6`) where a span ends near the body. `keptByCore13` therefore
also asks for an end at `0.3 |r₀|` or more. `KeepTest` checks the closer ends against `f8611f6`.

The second bullet of R4 still stands, so its assertion is unchanged. No superseded assertion was
identified in the other accepted suites; that rests on a text search, not on reading them all.

## Interpretations

- Outside the supported range a span that meets the rule must still fail with
  `UNSUPPORTED_MIN_DISTANCE`. One that does not meet it may give a numerical failure, but not that one.
- Accuracy is required of every success in the supported range, whether or not it is flagged.
- A call counts as slow if the shortest of up to four runs is over 0.5 s. A call still running after
  2 s is abandoned and fails.
- R4's "no field can be reassigned" is applied to every class of package `spacemod.orbit`.
- `maxIterations` below 64 may turn a success into a failure (CORE-01 allows it), so that is not
  held against R2.
- An end within a millionth of `R / 2` is not compared bit for bit.

## Suite validation

Everything below ran on `main` at `67b227d`, whose engine is the earlier propagator.

- **References.** The double-double reference is within 2.1e-10 of a limit on every one of the
  110-digit cases, and its rule margins agree with theirs. Rows were recomputed at 150 digits.
- **Limits.** The suite reproduces the spec's 3.54, 2.05, 4.28 and 3.35 for cases D to G.
- **The defects are seen.** `main` fails `RuleTest`, `RuleSearchTest`, `AccuracyTest.specCases`,
  `FinalFieldsTest`, `KeepTest.flagsAndSuccesses` (45 results over a limit) and `SearchTest`.
- **The search earns its place.** In runs at a quarter of the final effort, sampling reached 2.0
  times the limit and the search 4.4 (corner), 5.1 (flybys), 7.0 (from cases D to G) and 34 (barely
  bound). The barely bound result was confirmed at 110 digits: a velocity error of 9.5e8 m/s against
  a limit of 2.8e7.
- **The requirement is reachable.** The rounded reference in place of the engine passes every search
  at full effort, at no more than 0.02 of a limit, with no span misclassified.
- **R2 and R3 do not conflict where sampled.** 718,213 of the results R3 keeps were checked and meet
  the limits. The search among them reached 0.40 of a limit.
- **Broken engines.** Four changes to `main`'s engine were each detected: a position one ulp off on
  ellipses, a jump of 3e-13 in fast motion, a flag withheld, a failure reason changed for negative
  durations. The last was missed at first, and the test was corrected.
- **CORE-11 v2.** All 56 `core11Test` tests and `core11ModTest` pass on `main`.
- **`developer-checks.sh`.** Dry run without development tests, and its checkout change on a toy
  repository. It has not been run in full.

Not run before the freeze: the accepted CORE-01, CORE-03, CORE-06 and CORE-07 tests, whose files are
unchanged, and any performance measurement.

## For the evaluation

- On `main`, calls near the boundary were still running after 50 s with 12 at once. The spec says 11 s.
- **Needed from the requester:** `developer-checks.sh`. The verifier's session may not read the
  development tests, which also hold the benchmark's data. Without that run, criterion 4, the
  development tests of criterion 7 and R5's limits are not run, and the verdict is `incomplete`.
- The held-out snapshot verified on 2026-12-23 and this session can reach it. Its cases were not read.

## What the author read

- The spec; CORE-01's and CORE-11's specs; the constants of BODY-01.
- `CLAUDE.md`, `docs/verification/README.md`, the harness's held-out tool in part, and lines of
  `docs/orbit-engine.md` on `main` that mention the benchmark.
- Freeze records of CORE-01, CORE-11 and CORE-12; CORE-11's R003 and CORE-12's R001.
- `acceptance/`: CORE-01's generator and parts of its tests, and much of CORE-11's suite.
- Public signatures through `javap`, and on `main` the names of the engine's classes and non-final
  fields, the method signatures of `KeplerPropagator` and `MicrosecondPropagation` with a few
  condition lines that a search printed, and two lines of `ExactPropagation`.
- `core/build.gradle.kts`.

Not read: the ExecPlan, other implementation sources, development tests, reference tooling, the
node worktree.

## Change log

- v1: first frozen revision, with CORE-11 v2.

## Draft of v2, not frozen

CR-2 is approved: the contract revision is now `90899fd3742cb5fdc5532f9b207322b8d88ba125`, and v1
does not match it. The commit that adds this section holds the updated suite. It has no tag yet and
must not be used for an evaluation.

| Changed | For |
| --- | --- |
| `KeepTest`: bit equality only for ellipses of eccentricity at most 0.59, many of them close to it; new `catalogStates`, the Earth and the Moon over the whole clock | R3 |
| `SmoothTest`: CR-2's two cases; families from apoapsis to periapsis, all ellipses, kept ellipses and hop coasts; a search from the least smooth instants | CORE-11 R3, criterion 3 |
| `SearchTest`: new family "catalog", every ellipse about a catalog body | R2 where bits may now change |
| `SelfCheckTest`: the second differences CR-2 states, 20,751 and 10,324 | reference check |
| `core13.init.gradle`: takes all of `core` at `f8611f6`, for the earlier `BodyCatalog` | R3 |
| CORE-11's `C.java`: `keptByCore13` asks for eccentricity at most 0.59 | R3 |
| CORE-11's `PropagatorTest`, `HopCoastTest`: minimum counts of kept spans now 8,000 (random), 0 (threshold and near-radial, which only use eccentricities from 0.99), 1,000 (coasts), 200 (hops) | narrower claim |

Measured on `main`, at a tenth of the full effort:

- `SmoothTest` fails as CR-2 predicts: 20,751 on its cases, up to 29,135 from apoapsis to periapsis
  and 20,645 on hop coasts, where 2,048 is allowed. Ellipses that R3 keeps reach 154, so R3 no longer
  contradicts CORE-11 R3 in these samples. The rounded reference stays below 4.
- Altered engines: one ulp for eccentricities from 0.58 to 0.59 is detected; one ulp above 0.59 is
  accepted by `KeepTest` and by CORE-11's `PropagatorTest` and `HopCoastTest`; one ulp on spans over
  3e6 s is detected by `catalogStates`.

Left before the freeze:

1. Read the full-effort runs on `main` (`KeepTest`, `SelfCheckTest`, `SmoothTest`), on the rounded
   reference (`SearchTest`, `SmoothTest`; its hop coast family has no reference and fails for lack
   of samples) and of CORE-11's suite with its new minimum counts. They were started, not read.
2. Tag `acceptance/CORE-13/v2` and `acceptance/CORE-11/v3`, and turn this section into the record of v2.

Candidate C1 (`d14c142`) predates CR-2 and has not been evaluated.
