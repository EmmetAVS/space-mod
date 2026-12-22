# CORE-11 acceptance suite — freeze record

Suite revision: acceptance/CORE-11/v1
Contract revision: 3bdc9c9d4997e2802423ac4cbd85bf376615b78d

- Node: CORE-11 (exact-time propagation). Spec: `docs/tasks/CORE-11-exact-time-propagation.md`.
  Contract documents: `docs/tasks/001-orbital-simulator.md`,
  `docs/decisions/CORE-02-coordinate-time-identity.md` (§1, §2, §3),
  `docs/tasks/CORE-03-frames-and-time.md`, `docs/tasks/CORE-06-initial-powered-flight.md`,
  `docs/tasks/BODY-01-body-catalog.md`, `docs/tasks/FLY-01-craft-in-orbit.md` (R2).
  Verification level V1.
- Tag `acceptance/CORE-11/v1` on commit `607b9cd806ec2caf8fd2235382eb04a90e37724d`.
- Sources: `acceptance/core11/`. No shared build file changes: the tasks are added by the init
  script `acceptance/core11/core11.init.gradle`.
- Manifest: `acceptance/CORE-11.MANIFEST.sha256` (23 files), SHA-256 of the manifest file
  `26b99c82e6469a6db40dff31f9f400acb043ae6c2277e789ba6b2c6309a6c1e7`.
- Frozen 2026-12-22 by the verification agent (session verify-CORE-11). Candidate C1 existed on
  the node branch at that time; only its subject line, short SHA and date had been seen. No
  candidate had been checked out, built, run or read.

## Running

See `acceptance/core11/README.md`.

## Case counts

| Set | Count |
| --- | --- |
| `core11Test` JUnit tests | 56: `ApiTest` 5, `ExactPropagationTest` 5, `HopCoastTest` 7, `PropagatorTest` 5, `SelfCheckTest` 4, `SmoothBetweenTest` 2, `SmoothBodiesTest` 2, `SmoothCoastTest` 12, `SmoothFlightTest` 4, `SmoothHopTest` 5, `UsersTest` 5 |
| `core11ModTest` JUnit tests | 4 |
| `core11Performance` | 1 gate over 2 JMH benchmarks |
| Coast cases by family | low 26, eccentric 20, near-parabolic 29, hyperbolic 20, lunar 40, heliocentric 36, far returns 129, steep 72, plus the three reference cases |
| Hop cases by family | Earth 33, far 101, arrival 24, lunar and heliocentric 26 |
| Body instants sampled | Earth 320,137; Moon 326,140 |
| Propagator comparisons against the earlier propagator | random 200,000; invalid, radial and diagnostic 62,040; coasts 31,310; near the 0.3 threshold 12,210; near-radial 9,648 |

## Coverage

| Contract | Tests |
| --- | --- |
| R1 API, signatures, dependencies, null arguments, existing types | `ApiTest`; `:core:check` |
| R1 determinism and thread safety | `ExactPropagationTest`, `HopCoastTest` `deterministicAndThreadSafe` |
| R2.1 bit equality at exact durations | `ExactPropagationTest.exactDurationsAreTheEarlierCall` |
| R2.2 `elapsedTime`, outcome and diagnostics | `ExactPropagationTest.otherDurationsReportElapsedTimeAndCoreOneOutcome` |
| R2.3 accuracy over the exact duration; beyond 2^53 µs reported | `ExactPropagationTest.accuracyOverTheExactDuration`, `reportBeyondTwoToTheFiftyThree` |
| R3 `propagate` row | `SmoothCoastTest` (all families, far returns, steep falls, late in the hop) |
| R3 reference cases A, B, C | `SmoothCoastTest.specReference*` |
| R3 `HopCoast` row, hop boundaries, periapsis at a boundary, long chains | `SmoothHopTest` |
| R3 `FlightPath` row: fixed, turning, dry tank, random paths, interval boundaries | `SmoothFlightTest` |
| R3 `BodyCatalog` row, `EPOCH_UT` to `Long.MAX_VALUE` | `SmoothBodiesTest` |
| R3 between bodies | `SmoothBetweenTest` |
| R4 bit identity at ≥ 0.3 `\|r₀\|`, unchanged failures, no new failures, accuracy of near ends | `PropagatorTest` |
| R5.1 loop, flag, failures, overflow | `HopCoastTest` |
| R5.2, R5.3 bit equalities, `COAST_FAILED` | `UsersTest` |
| R5.4 the mod, FLY-01 R2 | `CoastingOrbitTest` |
| R5.5 whole hops and whole seconds unchanged | `HopCoastTest.wholeHopsAreUnchanged`, `UsersTest.bodiesAtExactDurationsAreUnchanged` |
| CORE-06 R5 equalities | `UsersTest.coreSixEqualities` |
| R6 | `core11Performance` (stand-in, see below); `:acceptance:performanceTest --tests 'core06.*'` (R8) |
| R7 | `ApiTest.documentationStatesTheBaseline` (text), and reading both documents |
| Criterion 3, CORE-01 | `:acceptance:test`; at the final evaluation also held-out `1734079c16a53b99` |
| Criterion 6 | `:core:check`, `:acceptance:test`, `:mod:runGameTestServer`; see "Not covered" |

The measured ratios per family, which R3 requires the report to state, are written to
`acceptance/build/reports/core11/ratios-*.txt`.

## Assertions of superseded statements

**CORE-06 suite (`core06.*`).** It is run unchanged. An assertion that a coast of `FlightPath`
with `μ > 0` equals a direct `KeplerPropagator` call bit for bit is superseded by R5.2 where
`(t − b) / 10⁶` is not exactly representable as a `double`. Only such failures are accepted: those
with messages `R4 position` or `R4 velocity at` (never `R4 velocity, mu = 0`), from
`CoastTest.assertIsCore01` and `MultiIntervalTest.checkInterval`, and only after checking the
duration in the message. `core03.*` has no exception.

**CORE-01 suite v2.** No assertion is excepted. No bit-fixing assertion was identified.

## Interpretations

- S2's `m`, the smallest distance from `s` to `t`, is the periapsis distance when the pair can
  straddle periapsis, otherwise the nearer end. For short powered pairs it is a lower bound from
  the end speeds.
- R4's accuracy is checked on every supported result ending closer than 0.3 `|r₀|` that reports
  `accuracyGuaranteed`, changed or not, so the sample does not depend on the candidate. R4's "meets
  all of it" includes the accuracy targets.
- R2.3 names position and velocity limits, so drifts are not checked there. They are checked for R4.
- The earlier propagator is built at test time from git at `3bdc9c9` into package
  `core11.earlier`, without being read.

## R6: what the suite can and cannot decide

The 518.8 ns limit was set on the engine's `envelope` workload. Its data is under `core/src/test`,
which the verifier may not read, and the benchmark jar built from the evaluation worktree does not
contain it. The suite runs its own 2000-case workload, on which the earlier propagator measured
457 ns on the reference machine (B was 345.9 ns on the engine's workload). The stand-in gate is:
mean at most 2.5 µs, and candidate / earlier at most 1.5 (the ratio of 518.8 to 345.9) in the same
run. It does **not** decide the 518.8 ns limit.

## Suite validation

- **Reference.** `Ref` is an independent universal-variable solution in double-double arithmetic.
  It agrees with CORE-01's 80-digit fixtures on 794 cases to 5.9e-19. The `chained` group is
  excluded: those rows are solved for the sum of the steps, not the printed duration.
- **The defect is seen.** On the earlier propagator, S1 reproduces the spec's "On main" values
  5025, 45586 and 4775.
- **The requirement is reachable.** With `-Pcore11.ideal=true`, the rounded reference in place of
  the engine measures at most 5.1 `ε |p|` on the coast, hop, body and relative-distance tests,
  against K = 2048. The powered-flight tests have no ideal mode.
- **Stand-in run.** A throwaway `spacemod.motion` written from the spec (the remainder added to
  `KeplerPropagator`'s result to first order, R5.1's loop; `KeplerPropagator`, `FlightPath`,
  `BodyCatalog` and the mod unchanged) gave 31 passed and 25 failed. Each failure belongs to
  something it does not implement (R4, R5.2, R5.3, R7, smoothness that needs them), except
  `PropagatorTest.nearRadialSpans` (see below). The expected two of four mod tests failed.
- **Mutants of the stand-in**, all detected: remainder dropped; remainder with the wrong sign
  (seen by smoothness only, being below CORE-01's accuracy limits); hop loop with `>=`;
  `accuracyGuaranteed` always true; overflow allowed to wrap.
- **Accepted suites on the stand-in tree.** `:acceptance:test` passed, `:core:check` passed and all
  48 game tests passed.

## Already present on `main` at `413602d`

- **A CORE-01 velocity limit is exceeded** by 1.9 % on one input (7.19e-5 m/s against 7.05e-5,
  confirmed separately at 70 digits):
  `mu=4.855485418516936E15`, `r=(-205701.4295842653, -19020.214859373962, -154584.8034658845)`,
  `v=(154321.29224506073, 20512.044880631558, 115705.27377180841)`, `dt=0.8881040801066669`.
  The span ends near 0.001 `|r₀|`, so R4 allows the result to change, and R4 requires CORE-01's
  contract to be met. `PropagatorTest.nearRadialSpans` asserts it.
- `:acceptance:performanceTest` fails in CORE-01's `PerformanceMeasurementTest`, which averages
  slow boundary cases against a ceiling that applies to the `envelope` workload. CORE-01's R003 and
  R004 record this suite defect. It is not counted against a candidate.
- Outside the supported range, some finite inputs with several magnitudes of 1e150 or more take
  about 30 s in the near-radial rule before returning a `Failure`. CORE-01 states no time bound
  there. The suite uses such magnitudes one at a time.

## Not covered

- **Criterion 6, development tests.** The verifier's sparse checkouts contain no `core` or `mod`
  development tests (`:core:test` reports `NO-SOURCE`). Unless the requester runs them or decides
  that the candidate's reported results are the evidence, this part is not run and the verdict is
  `incomplete`.
- **R6, the 518.8 ns limit.** It needs the requester to run the engine's benchmark on the candidate
  (`./gradlew :core:jmhJar`, then the jar with `-prof gc`); otherwise it is not run.

## What the author read

- `CLAUDE.md`, the CORE-11 row of `docs/roadmap.md`, `docs/verification/README.md`,
  `tools/harness/README.md`.
- The spec and the contract documents above.
- `docs/decisions/DR-002-exact-time-propagation.md`, finding 10 of
  `docs/decisions/DR-003-engineering-audit.md`, and parts of `docs/orbit-engine.md` on `main`.
- The CORE-01 and CORE-06 freeze records, parts of their reports, and parts of their accepted
  suites and build file in `acceptance/`.
- Public signatures through `javap -public` on build output of `main`, engine line numbers in
  stack traces, `core/build.gradle.kts`, and the workload lines of
  `core/src/jmh/java/spacemod/orbit/bench/PropagatorBenchmark.java` on `main` (a search for how
  the benchmark loads its data).
- Commit subjects on `node/CORE-11-exact-time-propogation`.

Not read: the ExecPlan, implementation sources other than the benchmark lines named above,
development tests, reference tooling, the node worktree, and any candidate's message or diff.
