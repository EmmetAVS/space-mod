# CORE-08 acceptance suite — freeze record

Suite revision: acceptance/CORE-08/v2
Contract revision: 53acc16a3e88622236fa33da3efa37d7872a82f3

- Node: CORE-08 (manoeuvre planning). Spec: `docs/tasks/CORE-08-manoeuvre-planning.md`, with the contract documents it
  lists. Verification level V1.
- Tag `acceptance/CORE-08/v2` on commit `c9dfc8e28bd893e6d7d0677de1c03d1d1525109c`. v1 was frozen before the first
  evaluation, on commit `147c53dfddce77aa34affbb8e6b5d96b228b5d0a`; see "Versions".
- Sources: `acceptance/src/test/java/core08/` and `acceptance/core08/`. No existing file is changed; the tasks beyond
  the build are wired by an init script.
- Manifest: `acceptance/CORE-08.MANIFEST.sha256`, SHA-256 of the manifest file
  `8a2bf6437bfb3a3177d30b84c1fb6d00d110466f86b33bba8762e438e235ab9a`.
- v1 frozen 2026-12-26 by the verification agent (session verify-CORE-08), before any evaluation. Candidate C1 (`8aca365`)
  had been committed shortly before the tag. It had not been built or run, and neither its diff nor its message
  had been read; its subject line was seen while looking for candidates.

How to run it: `acceptance/core08/README.md`. Restore all of `acceptance/` from the tag.

## Versions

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
| R2 | 1, 2 | `Plans.check` on every `Success`; `PlanTest` for empty lists, tiny nodes and node axes |
| R3 | 1, 2 | `Plans.check` against `Ideal` (exact); one burn in 20 integrated by `Hp` (40 digits) |
| R4 | 1, 2 | `PlanTest`, `FailureTest.nearTheLimits` |
| R5 | 3 | `FailureTest` |
| R6 | 4 | `LambertTest`: L1 to L6, and eight families of random problems |
| R7 | 5 | `HohmannTest` |
| R8 | 6 | `RendezvousTest`: W1 to W3, random requests, unusual targets, lowest distances, requests outside the range |
| R9 | 7 | `ArrivalTest` |
| R10 | 8 | `CostTest` (`core08Performance`) |
| R11 | 8 | `ErrorsTest`; wild but legal numbers in `FailureTest`, `HohmannTest` and `CostTest` |
| R12 | — | read by hand at evaluation |

## Case counts

| Class | Cases | What the random ones cover in `core08Test` |
| --- | --- | --- |
| `ApiTest` | 6 | |
| `PlanTest` | 11 | 4,000 single burns and 1,000 plans of two to five nodes about each of three bodies |
| `FailureTest` | 7 | 300 burns far too long, 3,000 near the limits of R5, 2,000 with wild numbers |
| `LambertTest` | 10 | 4,000 problems in each family, about 146,000 arcs in all |
| `HohmannTest` | 4 | 6,000 transfers |
| `RendezvousTest` | 8 | 300 requests, 1,691 parts |
| `ArrivalTest` | 4 | 200 requests, of which about 137 can be flown inside R4 |
| `PurityTest` | 2 | |
| `ErrorsTest` | 136 | |
| `ReferenceTest` | 4 | the suite's own references |
| `CostTest` | 5 | 1,000 plans in range, 480 of any kind, 6 of the largest searches, 60 other requests |

192 cases in `core08Test` and 5 in `core08Performance`. The build runs the 192 with a tenth of the samples.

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
  up to 0.98e12 m, 0.98e5 m/s and a time scale of 101.05 s on the burn's own path, which may pass inside both coasts by about
  `|Δv| T / 8`; R4's 630 s are 100.27 s.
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

No candidate was used. The suite was tried on `main` at `0e4869d` with a planner written by the verifier
(`acceptance/core08/standin/`), which shares the suite's Lambert solver and search.

- **Right planner**, through Gradle in the evaluation worktree: all 192 cases of `core08Test` and all 5 of `core08Performance`
  pass, and so do CORE-06's and CORE-14's cases of the build beside them. So every case of the official run can be met.
  Its largest errors are 0.41 (single burns) and 0.62 (several burns) of R3's limits; its transfers cost up to 4.0 % + 1 m/s
  (parts) and 0.5 % + 1 m/s (`best`) more than the cheapest known.
- **Wrong planners**, with a tenth of the samples. All 18 are rejected; failed cases: `aim-from-actual` 7, `accuracy-lost` 17,
  `predicted-is-intended` 16, `failure-index` 6, `no-turning` 12, `start-at-node` 16, `impulsive` 14, `loose` at least 2 (stopped after
  400 s, because it integrates burns that are far too long), `hohmann-floor` 3, `lambert-short` 8, `lambert-order` 7,
  `lambert-one` 7, `lambert-loose` 9, `no-offset` 6, `through-the-body` 4, `coarse` 3, `no-turns` 5. The eighteenth,
  `intended-is-predicted`, passed at first; the check against copies was added for it. The other
  17 were not run again after that.
- **Without a planner** the suite does not compile, so a tree without this node cannot pass.

What the validation cannot show: an error shared by the suite's solver and the stand-in. For that the references are
checked separately, as above, and against the spec's own numbers (L1 to L6, H1, H2, W1 to W3).

### Rare misses

With other seeds and twice the samples the right planner returned `NO_BURN_FOUND` for about one plan of several burns in ten
thousand that must succeed. They are plans in which a burn is followed by a coast of up to 40 periods and then a tiny one,
where 1e-9 m/s matters. The cases looked into could be met by a better search. A failure of that kind with another
seed should be shown to be possible to meet before it is reported; with the frozen seed all are.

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
- Not read: `prototypes/CORE-08/`, any ExecPlan or development test, the node's worktree, C1's sources.
