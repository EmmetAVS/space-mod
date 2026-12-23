# CORE-11 acceptance suite

Freeze record, coverage and validation: `docs/verification/CORE-11/suite.md`.

## Running

On a detached candidate with this suite restored:

```sh
(cd acceptance && shasum -a 256 -c CORE-11.MANIFEST.sha256)
INIT=acceptance/core11/core11.init.gradle
./gradlew :core:check
./gradlew -I $INIT :acceptance:core11Test --continue
./gradlew -I $INIT :acceptance:core11ModTest
./gradlew -I $INIT :acceptance:core11Performance      # run alone, no other heavy load
./gradlew :acceptance:test --continue                 # CORE-01, CORE-03 and CORE-06 suites
./gradlew :acceptance:performanceTest --continue
./gradlew :mod:runGameTestServer
```

Options: `-Pcore11.seed=<n>` (default 11), `-Pcore11.jmhArgs="<forks> <warm-up> <measured>"` (default
`3 5 10`), `-Pcore11.ideal=true` (suite validation only: coast, hop, body and relative-distance
tests read the rounded reference instead of the engine).

The wiring is an init script so that no shared build file changes. It extracts the earlier
propagator from git at `3bdc9c9` into package `core11.earlier` at build time.

Measured ratios are written to `acceptance/build/reports/core11/`.
