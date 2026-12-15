# Independent acceptance suite — Task 001 (roadmap node CORE-01)

This suite decides whether the headless orbital engine meets the contract in
[`docs/tasks/001-orbital-simulator.md`](../docs/tasks/001-orbital-simulator.md) at
**contract revision `b8754eddff35c9e1721250a4cdd5c6d5419f2cbf`**. The freeze record is
[`docs/verification/CORE-01/suite.md`](../docs/verification/CORE-01/suite.md). The node's
status lives in [`docs/roadmap.md`](../docs/roadmap.md).

The suite was written by a verification agent that saw only:

- the task spec (both the earlier revision `64797ae` and the current one);
- `docs/orbit-engine.md` as published on the node branch, read once for suite v0 (it is not
  a contract document, and the suite now follows the spec alone);
- the public signatures of the API classes, from `javap -public`;
- commit subjects and bodies on the node branch.

It did not see the ExecPlan, the engine sources, the development tests, the decision records
or the engine's reference tooling. All expected values come from the independent generator in
`reference/`. Per `CLAUDE.md`, implementation and planning agents must not read or modify
anything in this directory.

## Running

Run on a tree that contains the engine: in the verifier's evaluation worktree, check out the
candidate and restore this directory from the suite tag (policy §6.5). `settings.gradle.kts`
includes the module automatically when `acceptance/build.gradle.kts` exists.

    ./gradlew :acceptance:test                                  # disclosed suite (about 1-2 minutes)
    ./gradlew :acceptance:test -Pacceptance.heldout=DIR         # plus the V2 held-out set (final evaluation)
    ./gradlew :acceptance:performanceTest                       # timing + accuracy on the same workload
    acceptance/evaluate-mutants.sh                              # evaluates the suite itself (about 45 minutes)
    python3 acceptance/reference/generate_fixtures.py           # regenerates fixtures (about 30 s, stdlib only)
    python3 acceptance/reference/generate_fixtures.py --heldout DIR SEED   # generates a held-out set

Before every evaluation, check the suite against `MANIFEST.sha256`
(`cd acceptance && shasum -a 256 -c MANIFEST.sha256`) and the held-out snapshot with
`tools/harness/heldout verify CORE-01 <id>`. Without `-Pacceptance.heldout` the held-out tests
are skipped, which counts as "not run", never as a pass.

- JUnit results go to `acceptance/build/test-results/test/` and
  `acceptance/build/reports/tests/test/index.html`.
- Measurement reports go to `acceptance/build/reports/acceptance/`:
  - `reference-margins.txt`: per group, the worst cases with error, algorithmic budget and 8κ
    listed separately, plus every pass that uses more than half of 8κ (contract requirement);
  - `heldout-margins.txt`: the same for the held-out set;
  - `chained-steps.txt`: error growth over chained steps, up to 30 days;
  - `convergence.txt`, `iteration-limit.txt`, `diagnostic-mode.txt`;
  - `long-duration.txt`: errors at ±1 year;
  - `metamorphic.txt`, `engine-references.txt`, `performance.txt`.
- The CLI cases (Gradle tasks `cli-*`) write their output and exit codes to `acceptance/build/cli/`.

On a tree without the engine, the module disables itself with a warning. It refuses to run
when an `:acceptance` task is requested explicitly, so a missing engine cannot "pass".

Requirements: JDK 21 through the Gradle toolchain. Python ≥ 3.8 is needed only to
regenerate fixtures. The generator is deterministic for a given seed and its output is
committed.

## Coverage

Section names refer to the contract.

| Contract section | Requirement | Where |
| --- | --- | --- |
| Verification › Analytical reference cases | Published tables (circular ¼, 1, 100 periods; elliptical t₁, ½, 1, 100 periods; hyperbolic; parabolic), negative durations by mirror symmetry, t/−t round trip, 3-D rotations | `SpecReferenceTablesTest` (contract targets with κ = 0); fixtures `spec`, `spec3d` with κ |
| Verification › Eccentricity near 1 | 0.97, 1 ± 1e-3, 1 ± 1e-6, exactly 1; from, before and through periapsis; 600 s to 30 d; planar and 3-D | fixtures `near1` (160), `parabola` (20) |
| Accuracy targets | Position, velocity (with clamp(N,1,100), 1e-14·R/V, 8κ), energy drift over μ/min(\|r₀\|,\|r_f\|) with the F1 rounding term, angular-momentum drift; every allowance from the reference only | `Accuracy`, applied to all 804 successful reference cases |
| Accuracy targets › notes | Error, algorithmic budget and 8κ reported separately; passes using > ½·8κ flagged | `reference-margins.txt` |
| Accuracy targets | ±30 days required; ±1 year measured and reported | fixtures `long30`; `LongDurationTest` |
| Supported operating range | 320 seeded cases over μ 1e-2..2e20, \|r₀\| 10 m..1.5e13 m, e 0..10, \|Δt\| ≤ 30 d; near-radial spans of every conic type | fixtures `envelope`, `nrfuzz` (240), `boundary` (93) |
| Near-radial rule | Exact classification at 80 digits (P3), arbitrarily close to the limit (within 1e-12 relative), down to 1e-17·\|r₀\|; spans before, at, through periapsis and backwards; ellipses, near-parabolic orbits, hyperbolas up to e = 10; inbound from far out; configured fraction 1e-5, 1e-3, 0.5 | `NearRadialTest`; accuracy of successes in `ReferenceFixtureTest` |
| Failure precedence 1 | NaN/±∞ in each input, μ ≤ 0, zero position → INVALID_INPUT with the input named; finite inputs never INVALID_INPUT (P5) | `InvalidInputTest` |
| Failure precedence 2 | r × v exactly zero → UNSUPPORTED_RADIAL, also with zero duration (P8); parallel only to within rounding, or with an underflowing cross product → not radial (P4); INVALID_INPUT before radial | `NearRadialTest.purelyRadial`, `parallelOnlyToWithinRoundingIsNotRadial`; fuzz |
| Failure precedence 3 | Zero duration returns the input and ±0.0 bit for bit, drifts 0 | `ZeroAndTinyDurationTest`; fuzz |
| Failure precedence 4 | UNSUPPORTED_MIN_DISTANCE beats numerical reasons, also with maxIterations 1, 2, 4 and in diagnostic mode | `NearRadialTest`, `SolverSettingsTest` |
| Failure precedence 5 | Inside the range only success or UNSUPPORTED_MIN_DISTANCE | fixtures; `InvalidInputTest` fuzz and near-radial crossing fuzz |
| Programming interface | DEFAULT values; invalid settings and fraction < 1e-6 throw IllegalArgumentException; nulls throw NullPointerException; invalid values never throw | `SolverSettingsTest.defaultsAndValidation`, `nullsAreProgrammingErrors` |
| Programming interface › guarantees (P6) | Tighter tolerances keep full guarantees; any maxIterations: success meets targets else SOLVER_NOT_CONVERGED; diagnostic mode: validity holds, accuracyGuaranteed false | `SolverSettingsTest` |
| Diagnostics on Success | Algorithm, settings used, counters ≥ 0, conic, invariants of input and output, drifts as defined, minimumDistanceInSpan ≥ f\|r₀\| (and equal to the exact minimum, A3), accuracyGuaranteed | `Checks.diagnostics` on every reference case |
| Diagnostics on Failure | finalInvariants null, drifts and minimum distance NaN, INVALID_INPUT without conic and initial, accuracyGuaranteed false | `Checks.failureDiagnostics` on every failure checked |
| Result validity (P7) | Finite, elapsed bit-identical, minimum distance, energy and h drift within the k = 16 runtime thresholds, for every success inside or outside the range | `Checks.validity`: fixtures, 30 000-input fuzz, 20 000 near-radial crossings, overflowing magnitudes, long durations, diagnostic mode |
| Determinism | Every field bit-identical: repeated calls, fresh instances, 8 threads on one instance, a separate JVM | `DeterminismTest` |
| Repeated small steps | 1/20 s steps for circular, e = 0.5 and e = 1.5 cases; 1 s, 1 min, 1 h, 1 day against single-call targets; 30 days reported | `ChainedStepTest` |
| Solver convergence | Tolerances {1e-2, 1e-4, 1e-8, 1e-12, default}: error does not increase; default meets targets | `SolverSettingsTest.convergenceAsToleranceTightens` |
| Programming interface › command line | One JSON line, all fields, Double.toString numbers, null for non-finite, values equal to the API's; exit codes 0, 2, 64 | `CliTest` with build tasks `cli-*` |
| Functional requirements | No Minecraft or mod types in the engine; headless build through the wrapper | `HeadlessIsolationTest`; the suite itself |
| Performance | Reproducible measurement with accuracy on the same workload | `PerformanceMeasurementTest` (tag `performance`); see A10 |
| Conservation checks; exact physical relations | Scaling, time reversal, composition, isometries on 400 random orbits each | `MetamorphicPropertyTest` |

Not testable here, and checked by hand at evaluation: whether the algorithm choice, targets and
limitations are documented; the contract's JMH procedure on the reference machine (A10).

## Sources of expected values

1. **The contract's own tables**, used verbatim in `SpecReferenceTablesTest`.
2. **`reference/generate_fixtures.py`**, which uses only the Python standard library
   (`decimal`). It works at 80 significant digits on the exact binary64 inputs, so the
   expected value is the exact solution for what the engine actually receives. Its method
   differs from the engine's documented universal-variable method: classical
   eccentric and hyperbolic anomalies with Kepler's equation, a cubic time equation for
   exactly zero energy, and the classical f and g expressions. Its sin, cos, atan, asinh and
   Kepler solvers are written from scratch. It also computes κ (the contract's definition,
   at 60 digits) and the exact minimum distance over the closed span, and classifies every
   near-radial case exactly (cases within 1e-70 relative of the limit are excluded). It checks
   itself on every run and aborts on any disagreement ([`reference/selfcheck.txt`](reference/selfcheck.txt)):
   - every number published in the contract's tables, to ≤ 5.1e-8 m and ≤ 4.5e-11 m/s;
   - an independent **Taylor-series integration of the equations of motion** (order 36,
     50 digits, sharing no formula with the Kepler solution) on 118 cases, including
     boundary near-radial passages, to ≤ 9e-36 relative;
   - energy, angular momentum, the Laplace–Runge–Lenz vector and the Lagrange identity in
     every expected state, to ≤ 4e-59;
   - recomputing every case at 110 digits: states agree to ≤ 8e-64 relative and every
     near-radial classification is unchanged.

   The fixtures carry 25 significant digits.
3. **Exact physical relations** (metamorphic tests): the scaling symmetries of
   r̈ = −μr/|r|³, time reversibility, the flow property and isometry invariance.

Errors and invariants are measured in `BigDecimal` on the exact values of the engine's
binary64 outputs (`Accuracy.java`), so measurement rounding cannot hide or invent a violation.

## Tolerances

The accuracy targets, the result-validity thresholds (k = 16) and the near-radial rule are the
contract's own; the suite adds no allowance to them. Every allowance is computed from the
inputs and the reference, never from the output under test (P2). Tolerances the contract does
not fix, all for checks of consistency rather than accuracy:

| Check | Tolerance | Why |
| --- | --- | --- |
| Reported initial and final invariants vs exact recomputation | 64u of the quantity's scale (v² + μ/r; \|r\|\|v\|) | The engine evaluates them in binary64. |
| Reported drifts vs the contract's definitions from the returned state | 64u·(v₀² + v_f²)·min(\|r₀\|,\|r_f\|)/μ + 2) + 1 % (energy); 64u·(\|r₀\|\|v₀\| + \|r_f\|\|v_f\|)/\|h₀\| + 1 % (h) | Same; the drift of a correct result is itself at rounding level. |
| minimumDistanceInSpan ≥ f·\|r₀\| | 4 ulp below f·\|r₀\| accepted | The reported value is a rounded double of an exact minimum that may equal the limit. |
| minimumDistanceInSpan vs the exact minimum (A3) | 1e-6 relative | Interpretation, not accuracy. |
| Convergence "must not increase" | 1e-14·R + 8κ_pos + 16u·R | The rounding and conditioning part of the target: changes below it are not an increase of the solver error. |
| Published tables, round trip | Twice the single-call target | Two propagations. |
| Tiny durations | \|Δr\| ≤ \|v\|\|Δt\| + \|a\|Δt² + 16u\|r\|, \|Δv\| ≤ \|a\|\|Δt\| + (4μ\|v\|/r³)Δt² + 16u\|v\| | Taylor bounds plus output rounding. |
| Metamorphic relations | Twice the target plus 1e-12 of the orbit's length or speed scale | Two engine outputs compared; restricted to well-conditioned orbits inside the range. |

## Ambiguities and interpretations (decided here, flagged for the requester)

- **A1. `accuracyGuaranteed` is missing from the `Diagnostics` record signature** printed in the
  contract, although the text requires it. The suite reads `accuracyGuaranteed()` reflectively; a
  missing accessor fails the calling tests. This needs a contract correction.
- **A2. "Near the edges of the range"** is undefined. The suite requires `true` only for inputs
  clearly inside (μ in [0.1, 2e19], \|r₀\| in [100 m, 1.5e12 m], e ≤ 9, \|Δt\| ≤ 27 days), and
  `false` only clearly outside (μ < 5e-3 or > 4e20, \|r₀\| < 5 m or > 3e13 m, e > 11,
  \|Δt\| > 31 days), and always `false` on failures and in diagnostic mode.
- **A3. `minimumDistanceInSpan`** is read as the exact minimum of \|r(t)\| over the closed span,
  as the near-radial rule defines d_min, and checked to 1e-6 relative.
- **A4. "The message names the offending input"**: accepted words are position/r0/r₀/r=,
  velocity/v0/v₀/v=, mu/μ/gravitational, duration/dt/Δt/time (case-insensitive).
- **A5. Command-line format.** Vectors may print as `[x, y, z]` or `{"x":…,"y":…,"z":…}`; nested
  records as objects keyed by component name; `status` is "success" or "failure", case-insensitive;
  `position` and `velocity` are null on a failure; argument errors are checked only by exit code.
  The cases run `:core:run`'s main class, classpath and JVM arguments through Gradle's
  ExecOperations, which is equivalent to `./gradlew -q :core:run --args=…` without a nested build.
- **A6. Precedence under low iteration limits.** The contract puts UNSUPPORTED_MIN_DISTANCE
  before SOLVER_NOT_CONVERGED unconditionally, so the suite requires it even with
  maxIterations = 1. If that is unintended, it is a change request.
- **A7. Long durations.** Beyond 30 days the input is outside the range: the suite requires that
  it is not rejected for its length (no INVALID_INPUT or UNSUPPORTED_*), and that a success is
  valid with accuracyGuaranteed false; SOLVER_NOT_CONVERGED and NUMERICAL_FAILURE are accepted.
- **A8. The angular-momentum target has no conditioning term.** For near-radial states a
  one-ulp input perturbation changes h by about u·\|r₀\|\|v₀\|/\|h₀\| relative, which can exceed
  1e-10. Only a result that is accurate for the exact inputs meets the target there. The suite
  applies the contract as written.
- **A9. Velocity limits do not scale** with the problem: for μ = 1e-2 m³/s² at 1e13 m the
  orbital speed is below the absolute velocity limit. A spec-level observation only.
- **A10. Performance.** The binding check (JMH, the engine's 2000-case envelope workload, the
  reference machine, 1.5 × B) can only be reproduced by hand from the engine's documentation.
  The suite runs its own independent measurement and reports it with the accuracy on the same
  workload; it has no pass limit.
- **A11. Conic type in diagnostics** is checked only where \|e − 1\| > 1e-6; nearer 1 the
  classification of binary64 inputs is legitimately implementation-defined.
- **A12. The contract links decision records** (`docs/decisions/CORE-01-*.md`) that are not
  on `main`; the suite does not depend on them.

## Suite validation

`evaluate-mutants.sh` runs the suite against the engine as built and against 29 deliberately
wrong engines. A mutant counts as detected only by failures the baseline does not have. The
results at freeze are in `suite.md`.

## Change log

- **v0** (2026-12-13, contract revision `64797ae`, never tagged; kept on branch
  `archive/CORE-01-acceptance`). Built from the earlier spec and `docs/orbit-engine.md`.
- **v1** (contract revision `b8754ed`). Rebuilt from the approved contract alone:
  - energy limit per the contract (μ/min(\|r₀\|,\|r_f\|) and the F1 term), replacing v0's stricter derived bound;
  - exact near-radial classification everywhere, no exclusion band; new groups `boundary` and
    `nrfuzz`; deep passages to 1e-17·\|r₀\|; configured-fraction tests;
  - failure precedence 1–5, P4, P5, P8; failure diagnostics; result validity (P7) on every success;
  - success diagnostics (settings, counters, conic, drifts, accuracyGuaranteed); bit-exact
    elapsed time including −0.0; determinism over every field;
  - SolverSettings validation, guarantees per setting, diagnostic mode, iteration limit;
  - hyperbolic chained steps and the 30-day chained report;
  - command-line tests; the V2 held-out mechanism;
  - mutants rebuilt on the contract's API only, with 10 new mutants and baseline subtraction.

  Corrections made before the freeze, after a first run against the node branch head
  `32192db` (not a candidate) and review of the suite. None changed an expected value or a
  contract tolerance, and none was motivated by a failure that the change removes:
  - `LongDurationTest` required success for 10 and 1000 years, more than the contract (A7);
  - `MetamorphicPropertyTest` and the random orbit sampler could leave the supported range,
    where the contract permits numerical failure; samples now stay inside it;
  - the generator's self-check also verifies the held-out set, and checks the invariants only
    of cases that expect success (failing cases carry no expected state);
  - `evaluate-mutants.sh` credits a mutant only with failures the baseline does not have,
    including changed messages of aggregate tests.
- **v2** (contract revision `b8754ed`, change CR-V1). Fixes a test that contradicted the contract.
  Result validity item 2 and the success diagnostics require only `minimumDistanceInSpan ≥ f·|r₀|`.
  v1 also required the value to be finite, which rejected +Infinity. +Infinity is the correctly
  rounded exact minimum when |r₀| exceeds the largest double. v2 accepts +Infinity and still
  rejects NaN and −Infinity (`Checks.atLeastFractionOfR0`). No expected value, fixture or
  tolerance changed.
