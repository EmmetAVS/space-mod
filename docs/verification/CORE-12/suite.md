# CORE-12 acceptance suite — freeze record

Suite revision: acceptance/CORE-12/v1
Contract revision: 919e11adf550e95b29e44ee7f975cc420aca51bf

- Node: CORE-12. Spec: `docs/tasks/CORE-12-repair-failing-acceptance.md`. Contract documents:
  `docs/tasks/CORE-11-exact-time-propagation.md`,
  `docs/tasks/CORE-06-initial-powered-flight.md`, `docs/tasks/001-orbital-simulator.md`.
  Verification level V1.
- Commit `b5e06462b4ae5331c507ba4dbcd88421d5be07c1`, tagged `acceptance/CORE-12/v1`,
  `acceptance/CORE-06/v2` and `acceptance/CORE-01/v3`.
- Frozen 2026-12-23 by the verification agent (session verify-CORE-12), before the candidate was
  checked out, built or run.

## Manifests

SHA-256 of each manifest file at the tagged commit.

| Manifest | Suite | SHA-256 | Files | Change |
| --- | --- | --- | --- | --- |
| `acceptance/CORE-06.MANIFEST.sha256` | CORE-06 v2 | `2e0d5cf240f78f420047b7977a63a5eaaa95a3a0d0e79c462c0a933b3e512703` | 15 | was `2f0e3ae117cf6b8ad276ee334e6338c6a451cf400a3e04536efd697231ea7f71` |
| `acceptance/MANIFEST.sha256` | CORE-01 v3 | `58499ea0d789cb7a647576f1d48a46fbc9c091ebc29ff512a98b48329297e979` | 30 | was `3ce71dbd33bcd45dba64b3158c38409c4622de4b03b67c8864814d23ba2dd504` |
| `acceptance/CORE-03.MANIFEST.sha256` | CORE-03 | `5a44555e40af38513e0d224f662eb44e2ce916fa9b3dbc1b6fe9a429f5ff7b34` | 12 | unchanged |
| `acceptance/CORE-07.MANIFEST.sha256` | CORE-07 | `72ee0c1c7307893b44918575adeb6ffdc0111b038914bf8293fefbe944624581` | 24 | unchanged |
| `acceptance/CORE-11.MANIFEST.sha256` | CORE-11 | `26b99c82e6469a6db40dff31f9f400acb043ae6c2277e789ba6b2c6309a6c1e7` | 23 | unchanged |

All five verify with `cd acceptance && shasum -a 256 -c <manifest>`.

## What changed and why

| File | Change | Why |
| --- | --- | --- |
| `acceptance/src/test/java/core06/CoastTest.java` | `assertIsCore01` takes its expected coast, and the expected failure reason, from `ExactPropagation.propagate(at(b).state.state, μ, t − b)` | R1: CORE-11 R5.2 replaced CORE-06 R4's first bullet |
| `acceptance/src/test/java/core06/MultiIntervalTest.java` | `checkInterval` does the same for coasts with `μ > 0` | R1 |
| `acceptance/src/test/java/task001/PerformanceMeasurementTest.java` | Removed the `mean <= 2500` ns assertion, the local `mean` it used and the unused `assertTrue` import; corrected the class comment | R2 |
| `acceptance/CORE-06.MANIFEST.sha256`, `acceptance/MANIFEST.sha256` | New hashes for the three files above; same file lists | R4 |

Comparisons remain bit for bit. No case, tag, tolerance, build file or test-selection setting
changed. CORE-01's contract ceiling and its manual JMH check are unchanged.

## R2 evidence

Gathered on `main` at `6e6a024fe5d211c819510904cdf7606d77e14e19`, before the test was changed.

1. **The failure is the comparison.** On the unchanged suite, `:acceptance:performanceTest` ran
   15 tests with 1 failure: `PerformanceMeasurementTest.measure`, at its only assertion, with
   `mean 242506.2888681592 ns per propagation exceeds the documented 2.5 us ceiling`. With only
   that comparison removed, the task passed (15 of 15) and reported a mean of 242,752.1 ns on
   the reference mix and 287.1 ns for the chained step.
2. **The ceiling is for another workload.** `docs/tasks/001-orbital-simulator.md`,
   "Performance", sets 2.5 µs for the 2000-case envelope workload only. This test cycles 804
   reference cases, which is not that workload.
3. **The freeze record gives no limit.** `docs/verification/CORE-01/suite.md`, "Coverage":
   "`PerformanceMeasurementTest` (reported, no pass limit; binding JMH check manual, A10)".
   `acceptance/README.md`, A10, says the same.

All three hold. The mean is consistent with CORE-01 R003 (235 µs) and R004 (350 µs).

## Case counts

Unchanged by this revision: CORE-06 has 1062 `test` cases and 14 `performanceTest` cases, and
CORE-01 has 5,778 `test` cases (2 skip without `-Pacceptance.heldout`) and 1 `performanceTest`
case.

## Validation before the freeze

- The changed sources compile under the suite's `-Xlint:all -Werror`.
- The R1 assertions were not run before the freeze. The sensitivity check (acceptance criterion
  3) is made at evaluation and recorded in the report.
- While preparing the freeze, the verifier's own `git checkout -- acceptance`, run in the wrong
  worktree, discarded the uncommitted R1 edit. It was reapplied from the same script, and the
  diff and manifests were checked before the commit.

## What the author read

- The CORE-12 spec and CORE-06, CORE-11 and CORE-01 contract sections at `919e11a`.
- `CLAUDE.md`, `docs/verification/README.md`, CORE-12's row of `docs/roadmap.md`.
- Freeze records of CORE-01, CORE-06 and CORE-11 (the last only in part); performance passages
  of CORE-01 R003 and R004.
- `acceptance/`: the build file, A10 and the coverage line of the README, `CoastTest`,
  `MultiIntervalTest`, `PerformanceMeasurementTest`, manifest entries.
- The candidate's commit message, and the names of the files that differ between it and `main`
  (the roadmap and the CORE-12 ExecPlan; the ExecPlan's content was not read).
- Commit subjects on `main` for `core/src/main/java/spacemod/orbit` (no sources).

Not read: the ExecPlan, implementation sources, development tests, node worktrees.

## Change log

- v1: first frozen revision (CORE-06 v2 and CORE-01 v3).
