# CORE-14 acceptance suite

Freeze record, coverage and validation: `docs/verification/CORE-14/suite.md`.

| Where | What | Run by |
| --- | --- | --- |
| `../src/test/java/core14/`, `../src/test/resources/core14/coast.csv` | reference, R1 to R3, R5 and R6 in `core` | `./gradlew build` |
| `src/` | R8 and R9 against `core` at `b0e576f` | `core14Test` |
| `mod/` | R4 and R5 on the mod's `CoastingOrbit` | `core14ModTest` |
| `jmh/` | R10 | `core14Performance` |
| `server/` | R4, R7 and R8 on real servers, with PERSIST-01's harness | `core14ServerTest` |
| `reference/generate.py` | writes `coast.csv` (standard library only) | by hand |
| `standin/` | the verifier's own `Coast` and its users, only to validate the suite | never on a candidate |

## Running

In the evaluation worktree, on a detached candidate with `acceptance` restored from the suite tag:

```sh
(cd acceptance && for m in CORE-14 CORE-06 CORE-07 CORE-11 CORE-13 PERSIST-01; do shasum -a 256 -c $m.MANIFEST.sha256; done)
I14="-I acceptance/core14/core14.init.gradle"
./gradlew build
./gradlew :mod:runGameTestServer
./gradlew $I14 :acceptance:core14Search :acceptance:core14Test :acceptance:core14ModTest --continue
./gradlew -I acceptance/core11/core11.init.gradle $I14 :acceptance:core11Test :acceptance:core11ModTest --continue
./gradlew -I acceptance/core13/core13.init.gradle $I14 :acceptance:core13Test
APPROVED=$(sh acceptance/core14/build-approved.sh | tail -1)
EARLIER=$(sh acceptance/persist01/build-earlier.sh | tail -1)
./gradlew -I acceptance/persist01/persist01.init.gradle $I14 :acceptance:core14ServerTest :acceptance:persist01Test \
    -Pcore14.approvedJar="$APPROVED" -Ppersist01.earlierJar="$EARLIER" --continue
# Alone, with nothing else running:
./gradlew $I14 :acceptance:core14Performance
./gradlew -I acceptance/core11/core11.init.gradle $I14 :acceptance:core11Performance
```

`core14.init.gradle` goes with the older suites because `HopCoast` is deprecated now and the shared
build script makes every warning an error; it turns off that one warning for the suites of CORE-11
and CORE-13, which test `HopCoast` on purpose.

Options: `-Pcore14.seed=<n>` (default 14), `-Pcore14.effort=<x>` sets the amount of sampling (0.1
in the build, 1 in `core14Test`, 5 in `core14Search`), `-Pcore14.jmhArgs="<forks> <warm-up> <measured> <inputs>"` (default
`3 5 10 300000`).

Reports go to `acceptance/build/reports/core14/`: the largest error of each family as a fraction of
the limit, by elapsed time; margins of S1 and S2; search evaluations; and the measured costs.

## Validating the suite

`-Pcore14.standin=<mode>`, on a tree without `spacemod.motion.Coast` only, compiles the verifier's
own `Coast` into the suite. `exact` rounds the 115-digit reference. The others are wrong on purpose:
`hops` (30-day hops), `period` (the period in double precision), `seconds` (elapsed time in double
seconds), `flag30` (the guarantee ends after 30 days), `late`, `wrap` and `rough`; see
`standin/coast/core14/StandInMath.java`. `-Pcore14.users=true` adds a `KeplerCoast`, `Apsides` and
`FlightPath` that use it. `-Pcore14.usersMode=dry6h` or `drycore` makes that `FlightPath` wrong
after the tank runs dry: the 6 h limit on the whole burn interval, or the coast from the unseen
exhaustion state.
