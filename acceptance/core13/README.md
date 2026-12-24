# CORE-13 acceptance suite

Freeze record, coverage and validation: `docs/verification/CORE-13/suite.md`. Implementation and
planning agents must not read this directory or `acceptance/src/test/**/core13/`.

| Part | Where | Runs with |
| --- | --- | --- |
| 110-digit cases: R1 with its time limit, R2; final fields and long-lived state (R4) | `acceptance/src/test/java/core13`, data in `acceptance/src/test/resources/core13` | `./gradlew :acceptance:test`, and so `./gradlew build` |
| Earlier propagator, searches, smoothness | `acceptance/core13/src` | `core13Test`, below |
| Development tests, guard changes, envelope benchmark | `developer-checks.sh` | the requester, below |

## Running

On a detached candidate with this suite restored:

```sh
(cd acceptance && for m in *MANIFEST.sha256; do shasum -a 256 -c $m; done)
./gradlew build --continue
./gradlew -I acceptance/core13/core13.init.gradle :acceptance:core13Test --continue
./gradlew -I acceptance/core11/core11.init.gradle :acceptance:core11Test :acceptance:core11ModTest --continue
./gradlew -I acceptance/core11/core11.init.gradle :acceptance:core11Performance   # alone
./gradlew :acceptance:performanceTest --continue
./gradlew :mod:runGameTestServer
```

Options of `core13Test`: `-Pcore13.seed=<n>` (default 13), `-Pcore13.effort=<x>` (multiplies the
samples), `-Pcore13.engine=earlier|ideal` (suite validation only: the searches and the smoothness
paths read the earlier propagator, or the rounded reference, which has no hop coasts).

A result over a limit is confirmed at 110 digits from the lines the search writes:

```sh
python3 acceptance/core13/reference/generate.py --confirm acceptance/build/reports/core13/confirm-corner.txt
```

`python3 acceptance/core13/reference/generate.py` writes both CSV files again (about 6 s). It
imports CORE-01's `acceptance/reference/generate_fixtures.py`.

## What the requester runs

The verifier's session may not read the development tests, so criterion 4, the development tests of
criterion 7 and the envelope benchmark need a run outside it. The verifier writes the patches after
reading where the candidate keeps its thresholds:

```sh
acceptance/core13/developer-checks.sh <directory of patches>
```

The verifier then judges the JUnit results it leaves in `acceptance/build/reports/core13/developer/`:
a change counts as detected only if a guard case fails, not merely a bit fingerprint.
