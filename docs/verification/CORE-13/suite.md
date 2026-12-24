# CORE-13 acceptance suite — freeze record

Suite revision: acceptance/CORE-13/v3
Contract revision: a324d3fcf2c795dbfd17f6bfdf5dc2d124355b36

- Node: CORE-13. Spec: `docs/tasks/CORE-13-propagator-audit-fixes.md`. Contract documents:
  `docs/tasks/001-orbital-simulator.md`, `docs/tasks/CORE-11-exact-time-propagation.md`,
  `docs/tasks/BODY-01-body-catalog.md`. Verification level V1.
- Commit `331b0c1b278b4149ac9901625d16143bfd1187ab`, tagged `acceptance/CORE-13/v3`. CORE-11's suite stays
  at `acceptance/CORE-11/v3` (commit `00f012bc4915f7ebd238e0b733afb99069deb2ef`).
- Frozen 2026-12-24 by the verification agent (session verify-CORE-13), after CR-3. Candidate C4
  (`dbbf86e`) was committed while v3 was being validated; it was neither read nor run before the freeze.

## Manifests

SHA-256 of each manifest file at the tagged commit; verify with
`cd acceptance && shasum -a 256 -c <manifest>`.

| Manifest | SHA-256 | Files | Change |
| --- | --- | --- | --- |
| `CORE-13.MANIFEST.sha256` | `8ace7c2a3c4aa75035b4c687ceacea9e4bb9f5bc6ce7645003fe4e67c3fa731f` | 24 | was `963516b8db00fc5cc437e634f8b559082432b063e969459db28b81fe5143a28d` in v2 and `a921e003f9ab1b960611dc63f9efa836e18edc448a77253158d25de182f60343` in v1 |
| `CORE-11.MANIFEST.sha256` (CORE-11 v3) | `0b2c5274bceb480e66ddbad12b173d042e0737fd99d596cf76182772ada13ab4` | 23 | was `81e9c7c22de38461096ede60a0810761359ed2f6e0ba4ee66ff1b5fbfa505c11` in v2 and `26b99c82e6469a6db40dff31f9f400acb043ae6c2277e789ba6b2c6309a6c1e7` in v1 |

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
| R2 search from bad cases for worse ones | `SearchTest`: eight families, 60 climbers each; "catalog" is every ellipse about a catalog body |
| R2 `accuracyGuaranteed` as before; inputs that must still succeed; other settings | `KeepTest.flagsAndSuccesses` |
| R3 bit equality in every field, eccentricity at most 0.59; failures | `KeepTest.ellipsesAboutCatalogBodies` (half the draws at 0.59 or within 0.1 below it, half ending near a periapsis), `failuresAboutCatalogBodies` |
| R3 the Earth's and the Moon's states at every instant | `KeepTest.catalogStates`, against `BodyCatalog` at `f8611f6` |
| CORE-11 R5.5 as replaced | `KeepTest.hopCoastsAtWholeHops` |
| CORE-11 R3 | `SmoothTest`: CR-2's two cases; fast motion and starts below `R / 2`; apoapsis to periapsis; all ellipses, inbound ones that travel for days among them; the ellipses R3 keeps; hop coasts. Each family is sampled, scanned where agreement with the earlier propagator starts or stops, and searched from its 100 least smooth instants. CORE-11's suite for burns, bodies and the rest |
| R4 guard cases against each listed change | `developer-checks.sh`, run by the requester; the verifier writes the patches and judges the results |
| R4 final fields: static ones, and `KeplerPropagator`'s own | `FinalFieldsTest` |
| R4, nothing that outlives a call can be changed so that a result changes | `LongLivedStateTest`: writes everything writable that is reachable from the package's static fields or a `KeplerPropagator`, and compares about 3,300 spans and their exact-time propagation |
| R4 and R6 documentation | reading `docs/orbit-engine.md` at evaluation, against the source for names and values |
| R5 | `developer-checks.sh` (engine benchmark); `core11Performance` (stand-in, ratio only) |
| R5 `envelope.csv` unchanged | its blob in the candidate is still `3ae3344fcf54d51aa7cfa3520f6046c3a7d76bc5` |
| Criterion 6 | `:acceptance:test` with `-Pacceptance.heldout=<snapshot 1734079c16a53b99>` at the final evaluation |
| Criterion 7 | `./gradlew build`; `developer-checks.sh` for the development tests; CORE-11's suite v3 |

## Case counts

| Set | Count |
| --- | --- |
| `rule.csv` | 9,143: 3 from the spec, 8,810 in the range (4,669 must fail), 330 outside it (167 must fail) |
| `accuracy.csv` | 2,404: 4 from the spec, range 700, corner 500, flyby 500, revolutions 300, barely bound 400 |
| `core13` tests in `:acceptance:test` | 8 |
| `core13Test` | 25: `SelfCheckTest` 4, `SearchTest` 8, `RuleSearchTest` 2, `KeepTest` 5, `SmoothTest` 6 |
| Random boundary spans | 178,491 of 600,000 draws |
| Search | about 390,000 samples and 715,000 changes in each family |
| Results bound to be bit-identical | 1,833,824, 262,196 whole hops and 6,000,000 catalog states |
| Smoothness | about 2,700,000 second differences and 970,000 departures |
| Earlier successes compared for flags | 919,009 |

## Changes to CORE-11's suite

Criterion 7 asks that assertions of superseded statements become assertions of R3. Three files
changed; every other file keeps its hash.

| File | Change |
| --- | --- |
| `PropagatorTest.java` | R4, first and fourth bullets: bits must be equal where R3 keeps them, no longer wherever a span ends at `0.3 \|r₀\|` or more. Every other supported result is held to CORE-01's limits. |
| `PropagatorTest.java` | R4, third bullet: a success may become `UNSUPPORTED_MIN_DISTANCE` if the span meets the near-radial rule. R3, second bullet: earlier numerical failures about a catalog body keep their reason. |
| `HopCoastTest.java` | R5.5: whole hops are compared while each hop is a span that R3 keeps. |
| `C.java` | `keptByCore13`, the condition used by both. Since CR-2 it asks for eccentricity at most 0.59. |
| `PropagatorTest.java`, `HopCoastTest.java` | Minimum counts of kept spans, which only guard against an empty test, follow the narrower claim (v1, v2, v3): random 50,000, 20,000, 8,000; threshold 2,000, 500, 0; near-radial 500, 500, 0; coasts 5,000, 5,000, 1,000; invalid 1,000, 0, 0; hops 800, 600, 200. |

The threshold and near-radial families use only eccentricities from 0.99, so R3 keeps none of them;
they still check accuracy, on 12,208 and 7,860 spans.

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
- R4's "the propagator's classes" are those of package `spacemod.orbit`, nested ones included. Fields
  and tables that the compiler generates are left out.
- R4's "can be changed" means that code with access to the object could write it, whether or not any
  code does. CR-3 says this of a tuning value in a `static final` array, "would pass and still be
  writable", so an array whose elements affect a result fails even if it is private.
- State that outlives a call and was written without any result changing (a counter, say) does not
  fail the test. It is listed in `long-lived.txt`, and the evaluation judges it from the source.
- `maxIterations` below 64 may turn a success into a failure (CORE-01 allows it), so that is not
  held against R2.
- An end within a millionth of `R / 2`, or an eccentricity within 1e-15 of 0.59, is not compared bit
  for bit.
- "Each hop meets R2" is checked as CORE-11 R5.1 (a hop is `ExactPropagation.propagate`, in CORE-11's
  suite) and R2 on the spans themselves, not on hop coasts again.

## Suite validation

Everything below ran on `main`, whose engine is the earlier propagator. The items marked v1 are from
the first freeze and concern files or families that v2 did not change.

- **References (v1).** The double-double reference is within 2.1e-10 of a limit on every one of the
  110-digit cases, and its rule margins agree with theirs. Rows were recomputed at 150 digits.
- **Limits (v1).** The suite reproduces the spec's 3.54, 2.05, 4.28 and 3.35 for cases D to G.
- **The defects are seen.** `main` fails `RuleTest`, `RuleSearchTest`, `AccuracyTest.specCases`,
  `FinalFieldsTest`, `KeepTest.flagsAndSuccesses` (45 results over a limit) and `SearchTest`.
- **The search earns its place (v1).** In runs at a quarter of the final effort, sampling reached 2.0
  times the limit and the search 4.4 (corner), 5.1 (flybys), 7.0 (from cases D to G) and 34 (barely
  bound). The barely bound result was confirmed at 110 digits: a velocity error of 9.5e8 m/s against
  a limit of 2.8e7.
- **CORE-11 R3 fails as CR-2 says.** `SelfCheckTest` reproduces its 20,751 and 10,324, where 2,048 is
  allowed. `SmoothTest` finds 41,611 from apoapsis to periapsis and 41,612 on hop coasts.
- **The requirement is reachable.** The rounded reference in place of the engine passes every search
  at no more than 0.02 of a limit, and its second differences stay below 4 of the 2,048. It has no
  hop coasts, so that family fails there for lack of samples. In v1 it misclassified no span.
- **R3 does not contradict R2 or CORE-11 R3 where sampled.** 548,064 of the results R3 keeps were
  checked and meet CORE-01's limits; their second differences reach 187 of 2,048 after the search.
- **The bound at 0.59 is tested from both sides.** One ulp on eccentricities from 0.58 to 0.59 is
  detected; one ulp above 0.59 passes `KeepTest` and CORE-11's `PropagatorTest` and `HopCoastTest`;
  one ulp on spans over 3e6 s is detected by `catalogStates`.
- **Broken engines (v1).** Four changes to `main`'s engine were each detected: a position one ulp off on
  ellipses, a jump of 3e-13 in fast motion, a flag withheld, a failure reason changed for negative
  durations. The last was missed at first, and the test was corrected.
- **CORE-11 v3.** All 56 `core11Test` and 4 `core11ModTest` tests pass on `main`, none skipped.
- **`developer-checks.sh`.** Dry run without development tests, and its checkout change on a toy
  repository. It has not been run in full.

- **R4's new sentence (v3).** With C3's engine, `FinalFieldsTest` passes and `LongLivedStateTest`
  fails for three tables: `StumpffFunctions.SERIES`, `PreciseLeg.INVERSE_FACTORIAL` and
  `NearRadialClassifier.PRECISIONS`. With those tables made unmodifiable lists both tests pass, so the
  requirement can be met. A field changed inside an object held by a `static final` field, a
  modifiable list and a static field that is not final were each detected. `main` fails both tests; its
  calls near the boundary run past the second test's limit of 30 s.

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
- `docs/decisions/CORE-13-cause-review.md`, in part. It describes C1's behaviour on CR-2's cases and
  the correction in words.
- Freeze records of CORE-01, CORE-11 and CORE-12; CORE-11's R003 and CORE-12's R001.
- `acceptance/`: CORE-01's generator and parts of its tests, and much of CORE-11's suite.
- Public signatures through `javap`, and on `main` the names of the engine's classes and non-final
  fields, the method signatures of `KeplerPropagator` and `MicrosecondPropagation` with a few
  condition lines that a search printed, and two lines of `ExactPropagation`.
- `core/build.gradle.kts`.
- For the reports on C2 and C3 and for v3: parts of the engine's sources in those candidates, among
  them the declarations of their constants and tables.

Not read: the ExecPlan, C4, development tests, reference tooling, the
node worktree.

## Change log

- v1: first frozen revision, with CORE-11 v2, for contract `0127eac`. Never used for an evaluation.
- v2: CR-2 (contract `90899fd`), with CORE-11 v3. Bit equality narrowed to eccentricity 0.59; the
  catalog states, CR-2's cases and the wider smoothness families and search added; the accuracy
  family "catalog" added. The files in `acceptance/src/test` are unchanged.
  While v2 was being written, two of the new smoothness families paired a start state with the wrong
  body's `μ`. That was corrected before the freeze.
- v3: CR-3 (contract `a324d3f`). `FinalFieldsTest` narrowed to static fields and `KeplerPropagator`'s
  own; `LongLivedStateTest` added. Nothing else changed but a line of the README, so v2's validation
  stands. R001 and R002 used v2.
