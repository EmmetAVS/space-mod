# CORE-08 acceptance suite — freeze record

Suite revision: acceptance/CORE-08/v5
Contract revision: 42a5fa64eb6125ad65d27f5a6d6bcde1073724ae

- Node: CORE-08 (manoeuvre planning). Spec: `docs/tasks/CORE-08-manoeuvre-planning.md`, with the contract documents it
  lists. Verification level V1.
- Tag `acceptance/CORE-08/v5` on commit `da0b5034af431a410fef0857f46ff5c90d495451`. Earlier versions: v4 on
  `436125613281efa87675090e2effd3c6f200f651`, v1 on `147c53dfddce77aa34affbb8e6b5d96b228b5d0a`,
  v2 on `c9dfc8e28bd893e6d7d0677de1c03d1d1525109c`, v3 on `a27eede1b5aca62c6816f329e2261050985cdc20`; see "Versions".
- Sources: `acceptance/src/test/java/core08/` and `acceptance/core08/`. No existing file is changed; the tasks beyond
  the build are wired by an init script.
- Manifest: `acceptance/CORE-08.MANIFEST.sha256`, SHA-256 of the manifest file `5b2ee0b183bcb488877f682eeb565fd0638016709016f6fe9706144f021b8379`.
- v5 frozen 2026-12-30, after v4's first run against C8 (`b257c3cb0276`); see "Versions".
- v4 frozen 2026-12-30 by the verification agent (session verify-CORE-08). No candidate had been evaluated against this
  contract revision. C5 to C8 existed; of C8 (`b257c3cb0276`, committed 01:30, while v4 was being validated) only the hash
  and subject had been read, and nothing of C5 to C8 had been built or run.
- v3 was frozen 2026-12-27, before any evaluation against its contract revision. v1 was frozen 2026-12-26 before any
  evaluation; candidate C1 (`8aca365`) had been committed shortly before that tag.

How to run it: `acceptance/core08/README.md`. Restore all of `acceptance/` from the tag.

`suites.json` gained `before` on 2026-12-31, after the harness began choosing steps by the files a node changes: a later
node runs both steps before acceptance if it changes `spacemod/plan`, `ExactState` or `PreciseState`. Nothing under
`acceptance/` changed, so v5 stands.

## Versions

**v5 (2026-12-30)** corrects an error of the suite's own in v4 (policy §2, item 6). `chainsOnVeryElongatedPaths` ended by
requiring, as a check that it is not vacuous, that a tenth of the chains about each body have an arrival sensitivity above
50 m. About the Moon the generator puts only 2 of 100 there. The count is made from the drawn cases before any plan is
looked at, so no planner changes it: the v4 validation with the stand-in reported the same 2 of 100. It was not seen then
because the stand-in failed an earlier assertion of the same case. The share is now required about the Sun and the Earth,
which acceptance item 2 names; about the Moon only the share of chains longer than ten years is. Success, R2 and R3 are
checked as in v4, about all three bodies.

**v4 (2026-12-30)** follows the approved requirement change CR-4 (contract revision `42a5fa6`) and closes the gap that
report R004 found in v3.

- **R4, arrival sensitivity (CR-4).** `Range` now computes each node's arrival sensitivity, both coasts exact, and a case
  is in R4's table only if every node is at most 100 m.
- **Chains on very elongated paths** (acceptance item 2): two to eight nodes about the Sun, the Earth and the Moon, up to
  39 periods and 400 years apart, many with turns chosen to bring the sensitivity close under 100 m. Success is required.
  Chains above 100 m may fail, but a `Success` must meet R2 and R3. The inputs of findings F7 to F9 are cases.
- **The exemption for rounding is removed.** v3 accepted `NO_BURN_FOUND`, and skipped R4's other promises, where rounding
  the state after a burn to `double` alone cost more than a tenth of R3's limits. Every case in R4's table must now succeed.
- **R10** also times the elongated chains, inside the table and above it.

**v3 (2026-12-27)** followed the approved requirement change (contract revision `c6421e66`, CR-1 and CR-3).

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
| R4 | 1, 2 | `PlanTest` (the `FastOrFar` cases for beyond CORE-06's range, `chainsOnVeryElongatedPaths`, `chainsBeyondTheSensitivityLimit`, `reportedLongChains`), `FailureTest.nearTheLimits` |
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
| `PlanTest` | 28 | about each of three bodies, 4,000 single burns, 1,000 plans of two to five nodes and 1,000 with tiny nodes among them; 2,000 tiny nodes alone; 3,500 single burns and 900 plans of several beyond CORE-06's range; 4,000 elongated chains about the Sun, 1,000 each about the Earth and the Moon, 600 above the sensitivity limit |
| `FailureTest` | 9 | 300 burns far too long, 3,000 near the limits of R5, 1,000 failures with tiny nodes, 2,000 with wild numbers |
| `LambertTest` | 10 | 4,000 problems in each family, about 146,000 arcs in all |
| `HohmannTest` | 4 | 6,000 transfers |
| `RendezvousTest` | 8 | 300 requests, 1,691 parts |
| `ArrivalTest` | 5 | 200 requests; 608 Hohmann transfers with a node below 0.001 m/s |
| `PurityTest` | 2 | |
| `ErrorsTest` | 136 | |
| `ReferenceTest` | 4 | the suite's own references |
| `CostTest` | 6 | 1,000 plans in range and 300 elongated chains, 600 with tiny nodes or beyond CORE-06's range, 480 of any kind and 100 chains above the sensitivity limit, 6 of the largest searches, 60 other requests |

212 cases in `core08Test` and 6 in `core08Performance`. The build runs the 212 with a tenth of the samples.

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

**v4.** No candidate was used. Run on `42a5fa6` in the evaluation worktree with the verifier's stand-in planner, at a tenth
of the samples.

- **Right planner, `PlanTest`:** 25 of 28 cases pass, the several-burn and tiny-node cases without the rounding exemption
  and `reportedLongChains` among them. The other 3, `chainsOnVeryElongatedPaths`, fail: the stand-in returns
  `NO_BURN_FOUND` for 44 of 400 chains about the Sun, 26 of 100 about the Earth and 11 of 100 about the Moon. Its
  `Success` results pass every check.
- **So the suite has not been shown satisfiable on every elongated chain.** The stand-in is too weak to find these burns.
  Each `Success` is checked against the exact references, so a case that a candidate meets is proven possible. A case a
  candidate fails is to be checked for being inside R4's table before it is reported.
- **The measure of arrival sensitivity** agrees with the values of the cause review's independent 50-digit propagator for
  F8 (175 m) and F9 (677 m).
- **Wrong planner `no-look-ahead`** (each burn fitted to its own end only) is rejected: it fails 364 of 400, 97 of 100
  and 97 of 100 elongated chains, `reportedLongChains` (on F7) and `severalBurnsUpToFortyOrbitsApart` about all three
  bodies.
- **Not re-run:** the other classes, which v4 does not change.

The rest of this section is of earlier versions.

**v3.** No candidate was used. The suite was tried on `main` at `eb3a20c` with a planner written by the verifier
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
- For v4, the spec's diff to `42a5fa6`, the cause review that CR-4 cites (`docs/decisions/CORE-08-cause-review.md`), report
  R004 and the subjects of the candidates' commits. No source or message
  of C5 to C8.
- Not read: `prototypes/CORE-08/`, any ExecPlan or development test, the node's worktree, any candidate's sources.
