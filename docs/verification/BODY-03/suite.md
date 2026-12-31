# BODY-03 acceptance suite freeze

Suite revision: acceptance/BODY-03/v3
Contract revision: caaac3238a5d1b4230dd616819a9efb0e29a0dde

Frozen before the first evaluation. How to run it: `acceptance/body03/README.md`. Manifest:
`acceptance/BODY-03.MANIFEST.sha256`.

## v3: after CORE-17, for the next candidate

No test, reference value or manifest of BODY-03's own differs from v2, and BODY-03 changes no
further assertion. What differs:

- `acceptance/` now holds what `main` accepted since v2: REGION-04's suite and CORE-17's updates of
  PERSIST-01's suite and CORE-14's server cases. CORE-14's suite therefore has both CORE-17's
  change and BODY-03's (`EarlierTest`), which neither `CORE-14/v8` nor `CORE-14/v9` holds; this
  commit is also tagged `acceptance/CORE-14/v10`. The other suites' tags are unchanged.
- `suites.json` lists `body03Test` for `full-run`. The 20 cases under `src/test/java/body03` run in
  the registry's `acceptance` step.
- The contract revision is `caaac32`. Its one change to a contract document since `5a9f2dc` is a
  note in CORE-14 that CORE-17 supersedes statements about the universe file's `Format` and an
  orbiting craft's `Position`. No statement BODY-03 relies on or supersedes changed. `body03Test`
  still compares with `core` at `5a9f2dc`, the build at approval (criterion 6).

BODY-03 CR-1 (report R002) was rejected: criterion 7 stands, and CORE-17, now `done`, repairs the
suites it named. The frozen files were not run again before this freeze.

## v2: correction to the R7 comparison

v1 failed `UnchangedTest.coasts` on candidate c6be7ad because of a fault in the suite. It compared
whole `apsides` events. An event carries the states of both subjects, and for a reference body that
is the body's own state about its parent, which R2 requires to differ from the build at approval.
R7 fixes apsides computed about a body. v2 compares each event's kind, instant, subjects,
parameter, value, initial flag and the object's state, all bit for bit. Only `Now.java` and
`Was.java` under `acceptance/body03/src/body03/` and their manifest lines differ from v1. The other
suites' tags are unchanged.

## Coverage

| Acceptance criterion | Cases |
| --- | --- |
| 1: R1, R2 | `MotionTest`: values, errors, constants and periods; elements at the epoch; 644 states against a 60-digit decimal reference; bit equality with `ExactPropagation` to the ends of `long`; Sun zero and ancestor sums |
| 2: R3 | `RotationTest`: axes to 1e-9 rad up to 10^15 µs, full turn, near-side bounds over three orbits (also 10 and 100 years on) |
| 3: R4 | `RailsTest`: segments, states, B1, B2, floor and ceiling on `error`; measured acceleration against the segment's parameter (B3) |
| 4: R5 | `SearchTest`: craft reaching the Moon (centre and rails), lunar against Earth craft, rails against an Earth craft, heliocentric craft against the Moon, lunar perigee and apogee, perihelion, 40 years on; just reached and just missed thresholds; extrema |
| 5: R6 | `RailsTest.positionsAreSmooth` |
| 6: R7 | `UnchangedTest` (`body03Test`): `Coast`, `KeplerCoast`, `HopCoast`, `ExactPropagation`, `KeplerPropagator`, apsides, `FlightPath`, constants, Sun and Earth axes against `core` at `5a9f2dc` |
| 7: R8, R9 and the rest | the amended suites, `./gradlew build`, the game tests, and a reading of documents and source comments at evaluation |

Case counts: 20 under `src/test/java/body03`, 3 in `body03Test`.

Tolerances of the verifier's own:

- Reference positions: relative `1e-9 + 32 ε n t` (BODY-01 R7 at the anchor, then phase drift from an
  anchor semimajor axis off by up to about 20 ε); velocity twice that.
- Just-reached depths: 0.01 m upwards about the Earth or Moon. About the Sun, 100 m or more (1e5 m
  at perihelion), because CORE-07 R5's margin there is of metres and a shallower miss may rightly
  end in `WORK_LIMIT`.

## Changes to accepted suites (R9)

One commit holds these and BODY-03's own suite. Executed and skipped counts are unchanged: no case
was added, removed, skipped or retagged.

| File | Tag | Change | Superseded statement |
| --- | --- | --- | --- |
| `src/test/java/core07/ProviderTest.java` | `acceptance/CORE-07/v4` | a rails segment's `mu` is `orbitMu(body)` | CORE-07 R2, "Segments" |
| `core11/src/core11/UsersTest.java` | `acceptance/CORE-11/v5` | both body cases propagate with `orbitMu` | CORE-11 R5.3 |
| `core11/src/core11/SmoothBodiesTest.java` | `acceptance/CORE-11/v5` | S2's `μ`, periapsides and reference orbit use `orbitMu`; the distance floor stays the parent's | CORE-11 R3 |
| `core13/src/core13/KeepTest.java` | `acceptance/CORE-13/v4` | `catalogStates` compares with R2 instead of the earlier catalog; sampled periods use `orbitMu` | CORE-13 R3, last paragraph |
| `core14/src/core14/EarlierTest.java` | `acceptance/CORE-14/v8` | `theCatalogComputesWhatItDid` compares states with R2, the Moon's axes with BODY-03 R3 (1e-9 rad up to 10^15 µs, plus four ulps of the angle beyond, where BODY-02 states no accuracy), and the Moon about the Sun with the sum of the two states; Earth and Sun axes and the body list still compare with the earlier build | CORE-14 R9, first sentence; BODY-02 R1 |

The manifests of those four suites are updated; all manifests under `acceptance/` verify.

## Validation on `main`

Before freezing, on `5a9f2dc`'s sources (`b2243ff`), in the evaluation worktree:

- A temporary copy that read the parent's `μ` for `orbitMu` (and a parent-`μ` reference file, and
  the old period): the new tests and the amended cases passed. Exceptions, all expected: the R1
  value test failed and the R1 error test was removed from the copy, as `main` has no `orbitMu`.
  Reference states were within 0.013 of the limit, which confirms the reading of BODY-01 R4's
  elements, the Earth's mean longitude included.
- A copy that expected the summed `μ` from the old motion: six cases failed (reference positions,
  elements, bit equality, rails parameter, both spin cases). `SearchTest` passes either way, as it
  compares searches with the states they search.
- `body03Test` passed.

No candidate was run or read before the freeze.

## What the author read

The BODY-03 spec and its contract documents (BODY-01, BODY-02, CORE-07, CORE-11, and the cited
parts of CORE-13 and CORE-14), the verification policy, accepted suites and their records, public
signatures from `javap` on `main`'s build, and the candidate's commit subject. No ExecPlan,
development test or engine source.
