# CORE-08 acceptance suite

Freeze record, coverage and validation: `docs/verification/CORE-08/suite.md`.

| Where | What | Run by |
| --- | --- | --- |
| `../src/test/java/core08/` | everything, with a tenth of the samples | `./gradlew build` |
| the same | with every case the spec asks for | `core08Test` |
| the same, `CostTest` | R10 | `core08Performance` |
| `standin/` | the verifier's own `spacemod.plan`, only to validate the suite | never on a candidate |

The references are in the suite: `Orbit` and `Big` (exact two-body motion, 384 bits), `Ideal` (the intended path
of R3), `Hp` (burns, 40 digits), `Lam` (Lambert's problem) and `Search` (rendezvous). `Range` decides whether a
case is in R4's table, arrival sensitivity included, and `Transfers` and `Plans` hold the checks.

## Running

In the evaluation worktree, on a detached candidate with `acceptance` restored from the suite tag:

```sh
(cd acceptance && shasum -a 256 -c CORE-08.MANIFEST.sha256)
./gradlew build
./gradlew -I acceptance/core08/core08.init.gradle :acceptance:core08Test
# Alone, with nothing else running:
./gradlew -I acceptance/core08/core08.init.gradle :acceptance:core08Performance
```

Options: `-Pcore08.seed=<n>` (default 8), `-Pcore08.effort=<x>` sets the amount of sampling (0.1 in the build, 1 in
the two tasks). An official evaluation uses the defaults. Other seeds are for searching; see "Rare misses" in the
freeze record before reporting one of their failures.

Reports go to `acceptance/build/reports/core08/`: the largest error of each kind as a fraction of its limit, how
much dearer transfers are than the cheapest known, and the measured costs.

## Validating the suite

`-Pcore08.standin=right`, on a tree without `spacemod.plan` only, compiles the verifier's own planner into the suite.
Other values make it wrong on purpose:

| Mode | Defect |
| --- | --- |
| `aim-from-actual` | each burn is a change from the actual path, so errors add up |
| `impulsive`, `start-at-node`, `no-turning` | burns without correction, late, or in a fixed direction |
| `loose` | `Success` outside R3 |
| `accuracy-lost`, `intended-is-predicted`, `predicted-is-intended`, `failure-index` | wrong fields |
| `hohmann-floor` | the second node is rounded down |
| `lambert-short`, `lambert-one`, `lambert-order`, `lambert-loose` | always the short way, one solution of two, the wrong order, six digits |
| `no-offset`, `through-the-body`, `coarse`, `no-turns` | the offset or the lowest distance ignored, a coarse search, no whole turns |
| `no-look-ahead` | each burn is fitted to its own end only, not to the arrival at the next node |
| `old-threshold` | nodes below 0.001 m/s are always left out, as before R2 was changed |
| `one-attempt`, `first-failure`, `keeps-some` | no second attempt, the first attempt's failure returned, a second attempt that keeps some tiny nodes |
