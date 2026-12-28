# CORE-08 acceptance suite — freeze record

Suite revision: acceptance/CORE-08/v3
Contract revision: c6421e66c74fcfd2d2b654425d308590196caf9c

- Node: CORE-08 (manoeuvre planning). Spec: `docs/tasks/CORE-08-manoeuvre-planning.md`, with the contract documents it
  lists. Verification level V1.
- Tag `acceptance/CORE-08/v3` on commit `a27eede1b5aca62c6816f329e2261050985cdc20`. Earlier versions: v1 on `147c53dfddce77aa34affbb8e6b5d96b228b5d0a`,
  v2 on `c9dfc8e28bd893e6d7d0677de1c03d1d1525109c`; see "Versions".
- Sources: `acceptance/src/test/java/core08/` and `acceptance/core08/`. No existing file is changed; the tasks beyond
  the build are wired by an init script.
- Manifest: `acceptance/CORE-08.MANIFEST.sha256`, SHA-256 of the manifest file `51678d1e23e0af1be1dccc939e730e697bb5778360cc230b5ec88589acf3bfc7`.
- v3 frozen 2026-12-27 by the verification agent (session verify-CORE-08), before any evaluation against this contract
  revision. No candidate of it existed: the latest was C2.
- v1 was frozen 2026-12-26 before any evaluation. Candidate C1 (`8aca365`) had been committed shortly before that tag. It
  had not been built or run, and neither its diff nor its message had been read.

How to run it: `acceptance/core08/README.md`. Restore all of `acceptance/` from the tag.

## Versions

**v3 (2026-12-27)** follows the approved requirement change (contract revision `c6421e66`, CR-1 and CR-3).

- **R2, small nodes (CR-3).** v2 required that nodes below 0.001 m/s get no burn. Now a plan with nodes of 1e-9 to 0.001
  m/s must have a burn for every node from 1e-9 m/s, or else be bit for bit the plan, or the failure, of the list without
  the nodes below 0.001 m/s. New cases: tiny nodes among others, alone, with failures, at the boundaries, and Hohmann
  transfers with a node below 0.001 m/s, flown against R9. A transfer is now compared at its arrival if a node was left out.
- **R4, the accuracy flag (CR-1).** The flag is not required where the intended path goes faster than 99 km/s or farther
  than 9.9e11 m. v2 also left success untested there, which the contract did not call for: success and R3 are now required,
  with new single and several burns close to the Sun and far out.
- **R5.** Nodes far out on open paths must not fail with `NO_STATE` (from report R002's finding F5).
- **R10.** Plans that need both of R2's attempts, and plans beyond CORE-06's range.

**v2 (2026-12-26)** corrects v1 after the first run of C1. The author had by then read C1's message, and no source,
test or other document of the candidate. No tolerance, range or sampled case changes; two checks do, each from the contract:

- `RendezvousTest` failed a planner that asks a target for a state before its start. R8 lets a planner read a target only
  through `segment` and `at`, so a refused call is the only way to learn that it has not started. The check is gone.
- `Plans.check` failed any burn whose `intended` equals `predicted` bit for bit while both miss the exact path. The
  contract gives `intended` no accuracy, and a planner that works in `double` can hit its own path to the last bit: on
  C1 the differences spread evenly from 0 over 1 to 4 to 100 units in the last place. Now a planner is rejected only if
  most of its single burns about the Earth or the Moon that miss do this.

On v2 the right planner passes `PlanTest`, `FailureTest` and the two changed rendezvous cases with every sample, and
`intended-is-predicted` fails 2 of them (all 1,356 and 1,040 burns that miss). The rest of "Validation" is of v1.

## Coverage

| Spec | Criterion | Cases |
| --- | --- | --- |
| API | — | `ApiTest` |
| R1 purity, threads, copies, central body | 8 | `PurityTest`; the body is checked on every result |
| R1 nothing else changes | — | the build's other suites, and the diff of `core` at evaluation |
| R2 | 1, 2 | `Plans.check` on every `Success`; `Plans.plan` for the two attempts; `PlanTest` for empty lists, tiny nodes and node axes |
| R3 | 1, 2 | `Plans.check` against `Ideal` (exact); one burn in 20 integrated by `Hp` (40 digits) |
| R4 | 1, 2 | `PlanTest` (the `FastOrFar` cases for beyond CORE-06's range), `FailureTest.nearTheLimits` |
| R5 | 3 | `FailureTest` |
| R6 | 4 | `LambertTest`: L1 to L6, and eight families of random problems |
| R7 | 5 | `HohmannTest` |
| R8 | 6 | `RendezvousTest`: W1 to W3, random requests, unusual targets, lowest distances, requests outside the range |
| R9 | 7 | `ArrivalTest`, `hohmannWithTinyNodes` among it |
| R10 | 8 | `CostTest` (`core08Performance`) |
| R11 | 8 | `ErrorsTest`; wild but legal numbers in `FailureTest`, `HohmannTest` and `CostTest` |
| R12 | — | read by hand at evaluation |

## Case counts

| Class | Cases | What the random ones cover in `core08Test` |
| --- | --- | --- |
| `ApiTest` | 6 | |
| `PlanTest` | 22 | about each of three bodies, 4,000 single burns, 1,000 plans of two to five nodes and 1,000 with tiny nodes among them; 2,000 tiny nodes alone; 3,500 single burns and 900 plans of several beyond CORE-06's range |
| `FailureTest` | 9 | 300 burns far too long, 3,000 near the limits of R5, 1,000 failures with tiny nodes, 2,000 with wild numbers |
| `LambertTest` | 10 | 4,000 problems in each family, about 146,000 arcs in all |
| `HohmannTest` | 4 | 6,000 transfers |
| `RendezvousTest` | 8 | 300 requests, 1,691 parts |
| `ArrivalTest` | 5 | 200 requests; 608 Hohmann transfers with a node below 0.001 m/s |
| `PurityTest` | 2 | |
| `ErrorsTest` | 136 | |
| `ReferenceTest` | 4 | the suite's own references |
| `CostTest` | 6 | 1,000 plans in range, 600 with tiny nodes or beyond CORE-06's range, 480 of any kind, 6 of the largest searches, 60 other requests |

206 cases in `core08Test` and 6 in `core08Performance`. The build runs the 206 with a tenth of the samples.

## References

- **Motion:** exact two-body motion in 384-bit arithmetic, checked against CORE-14's `Coast`, which has its own accepted
  suite.
- **Burns:** a Taylor integrator with 40 digits, checked against CORE-06's cases C and D.
- **Lambert:** a solver by bracketing, checked against a second iteration, by exact propagation of its arcs, and, for the
  shortest time with whole turns, against universal variables.
- **Cheapest transfers:** a grid of 1/72 of the shorter period, three times as fine as the spec's measure, refined from the 12
  best numbers of turns. Each transfer it finds is proved by the same exact check as the candidate's, so it can miss
  a cheap one but not invent one.

## Interpretations

- **Near-limit rounding in R4.** Over 40 periods after a burn that almost escapes, rounding the state after the burn to
  `double` can alone cost far more than R3 allows at the next burn: 15 to 127 times the limit was seen about the Sun. R4
  still says such a plan must succeed. Where that effect, computed exactly, is above a tenth of a limit, the suite accepts
  `NO_BURN_FOUND` too; a `Success` must always meet R3. With the frozen seed that is 3 of 3,000 plans. This is more
  lenient than the text; the report may propose a CR.
- **Edges of R4.** It promises `accuracyGuaranteed`, which CORE-06 R7 only settles with a margin of 1 %. The suite demands success
  from a time scale of 101.05 s on the burn's own path, which may pass inside both coasts by about `|Δv| T / 8`; R4's 630 s are
  100.27 s. There is no upper bound on distance or speed: R4's table has none.
- **The flag after a tiny burn below R4's period scale.** R4's table is about nodes from 0.001 m/s. A tiny burn may lie where the
  period scale is below 630 s, which is inside the body for all three; CORE-06 R7 then requires the flag to be false for it and for
  every later burn. Read literally, R4 requires it true, which a planner can only meet by giving up that burn although R2 says to
  keep it if a `Success` is found. The suite counts these flags and does not judge them. This is more lenient than the text; the
  report may propose a CR. With the stand-in 26 plans of 3,000 had such a flag.
- **R4's other promises** (propellant, timing) are applied to tiny burns as to any other.
- **R2's two attempts.** The contract does not say how hard a planner must look for a tiny burn, so none is required where leaving
  it out is otherwise allowed. R9 requires it in effect for Hohmann transfers. `kept` and `left` in the reports count both outcomes.
- **A burn that ends up to 1 ms before its node** (allowed by R4) ends where the intended path has not changed yet. The coast
  after the node, followed backward, is accepted there as well.
- **`intended`** has no stated accuracy. It must be within R3's limits of the exact path, and must not be a mere
  copy of `predicted` (see "Versions").
- **`NO_STATE`** is also accepted where position and velocity are within 1e-14 rad of parallel: in `double` they are parallel.
- **Lambert planes** of positions 1.1e-9 to 1e-7 rad from opposite are held to 1e-2 rad only, and cases 0.9 to 1.1e-9 rad
  from opposite are left out, because the rounding of the positions decides them.
- **Coasts within 1e-6 of the limit of CORE-14's supported range** are not judged.
- **R10:** a call over its limit is timed again up to four times and the fastest counts, so pauses of the machine do not.
- **A hang** has no time limit in `core08Test`; it is reported from `core08Performance`, which has.

## Validation

No candidate was used. The suite was tried on `main` at `eb3a20c` with a planner written by the verifier
(`acceptance/core08/standin/`), which shares the suite's Lambert solver and search.

- **Right planner.** Through Gradle in the evaluation worktree, at full effort: all 206 cases of `core08Test` pass, over two runs. The
  first ran every class; `PlanTest`, which failed in it through the stand-in's turn rate, was run again after that was
  corrected, at a tenth of the samples. Of `core08Performance`, only the new case was run again, at a tenth of its
  samples; the others are unchanged and passed on v1.
- **Wrong planners for what v3 adds**, with a tenth of the samples, on `PlanTest`, `ArrivalTest` and `FailureTest`: `old-threshold`, `one-attempt`, `first-failure`,
  `keeps-some` and `accuracy-lost`. All are rejected.
- **Suite errors found and corrected before freezing:** the generator put nodes at `Long.MAX_VALUE` far from a body. The
  stand-in turned tiny burns faster than CORE-06 R7 allows, which the suite rightly rejected.
- The other wrong planners were run on v1 and are unchanged: all 18 rejected.

**Rare misses** (measured on v1): with other seeds and twice the samples the right planner returned `NO_BURN_FOUND` for about one
plan of several burns in ten thousand that must succeed. A failure of that kind with another seed should be shown to be possible to
meet before it is reported; with the frozen seed all are.

A failure at the first evaluation is checked against the contract for a suite error before it is reported against the
candidate.

## Not covered

- Transfers cheaper than any the reference grid finds.
- The Moon as a target, and anything else the spec puts out of scope.

## What the author read

- The spec and its contract documents: CORE-06, CORE-07 (R2, R3.2), CORE-14, CORE-02 §1 to §3; `docs/verification/README.md`; the
  roadmap row of CORE-08.
- The suites of CORE-06 and CORE-14, their build files and freeze record, from which `Big`, `Orbit` and `Hp` are adapted.
- Existing sources of `core` on `main`, among them `PoweredTrajectory`, `Burn`, `Trajectory` and `BodyCatalog`.
- For v1, the subject line of C1. For v2, also its message.
- For v3, also reports R001 and R002 (the verifier's own), C2's message and the change history and change requests of the spec. No
  source of C1 or C2, and no ExecPlan.
- Not read: `prototypes/CORE-08/`, any ExecPlan or development test, the node's worktree, C1's sources.
