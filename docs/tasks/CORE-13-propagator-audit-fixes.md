# CORE-13: Propagator audit fixes

> **Superseded in part by [BODY-03](BODY-03-orbital-gravity-parameters.md), in force once that node is `done`:** R3, `BodyCatalog`'s states bit-identical to those before CORE-13.

Roadmap node: **CORE-13** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`. Background: findings 2, 4 and 5 of the [PLAT-06 audit](../decisions/PLAT-06-engineering-audit.md).

Verification level: V1

Requirements in this document are binding. Where this spec and a contract document differ, this spec governs; the statements it replaces are listed under "Supersedes".

## Contract documents

- `docs/tasks/001-orbital-simulator.md`: CORE-01's contract (`KeplerPropagator`, near-radial rule, accuracy targets, supported range, failure reasons, result validity, determinism and P9).
- `docs/tasks/CORE-11-exact-time-propagation.md`: R3 (smoothness), R4 and R5.5 (what stays the same) and R6 (cost).
- `docs/tasks/BODY-01-body-catalog.md`: `μ` and the mean radius `R` of the Sun, the Earth and the Moon.

## Objective

`KeplerPropagator` breaks CORE-01's contract in two ways, and nothing would notice if a third weakness became a defect:

- **Finding 2.** With a minimum-distance fraction close to 1, some spans that pass inside the minimum distance are reported as successes, after about 11 seconds of work.
- **Finding 4.** Some results that report `accuracyGuaranteed` miss the accuracy targets.
- **Finding 5.** Three tuned numbers decide the accuracy of some hyperbolas, and no accuracy test fails when they get worse.

This node fixes all three in `core`. CORE-01's targets, supported range and public API do not change, and no limit is loosened.

## Terms

- **Earlier propagator:** `KeplerPropagator` on `main` at commit `f8611f6`.
- **Limit:** CORE-01's accuracy limit for a position or velocity, with all its allowances.
- **Ellipse:** an orbit whose exact `α = 2/|r₀| − |v₀|²/μ` is positive.
- **Catalog body:** the Sun, the Earth or the Moon with BODY-01's `μ` and mean radius `R`.

## Requirements

### R1. Near-radial rule at every fraction

For every `minimumDistanceFraction` in `[1e-6, 1)`, every span that meets CORE-01's near-radial rule fails with `UNSUPPORTED_MIN_DISTANCE`, and every span that does not meet it is not refused for that reason. This includes fractions up to the largest `double` below 1, every conic type, and both signs of duration.

Inside CORE-01's supported range, and for any such fraction, one call takes at most 0.5 s on the reference machine once the JVM is warm.

### R2. Accuracy over the whole supported range

Every success that reports `accuracyGuaranteed` meets every CORE-01 accuracy target, everywhere in the supported range. The regions that failed before are included:

- hyperbolas that fly past periapsis, or start near it, and end very far out or very fast;
- ellipses that are barely bound, or that complete very many revolutions, so that the rounding of their period matters.

`accuracyGuaranteed` is reported for the same inputs and settings as before. Every input inside the supported range still succeeds unless CORE-01 requires it to fail.

### R3. What stays the same

With the default settings, about a catalog body, for durations up to 30 days:

- For an ellipse of eccentricity at most 0.59 whose span starts and ends at least `R / 2` from the centre, the result is bit-identical to the earlier propagator's in every field.
- Every failure of the earlier propagator is still a failure with the same reason.

Other successful results may differ. They meet R2.

At every instant, not only within 30 days, `BodyCatalog`'s states of the Earth and the Moon are bit-identical to those before this node.

CORE-11 R3 (smoothness, with its constant) continues to hold.

### R4. Accuracy that a test guards

`./gradlew :core:test` includes guard cases: committed reference cases whose expected states and `κ` come from the project's high-precision reference tool, compared with a tolerance no looser than the limit.

Every guard case passes on the candidate. At least one fails after any one of these changes to the propagator:

1. the threshold that selects the better-conditioned hyperbolic form is doubled;
2. the cancellation at which the engine restarts from periapsis is doubled (64 on `main`);
3. any one test that this node adds to decide where higher-precision arithmetic is used is switched off.

The number that decided when to stop refining that hyperbolic form (2 ulp on `main`) is either guarded in the same way or no longer exists.

`docs/orbit-engine.md` lists each of these thresholds with its name in the source, its value, what the value rests on (a derivation, or the range tested) and the change that its guard cases detect.

No static field of the propagator's classes, and no field of `KeplerPropagator` itself, can be reassigned: `restartCancellation`, or whatever replaces it, is `final`. Nothing that outlives a call can be changed in a way that changes a propagation result. Objects that live only within one call may have fields that change.

### R5. Cost

CORE-11 R6 continues to hold: on the reference machine the mean on the `envelope` workload is at most 2.5 µs and at most 518.8 ns, measured as CORE-01's P9 prescribes. `envelope.csv` does not change.

### R6. Documentation

`docs/orbit-engine.md` describes the behaviour of this node. It no longer says that results ending at 0.3 of the starting distance or more keep earlier bits, and it states the evidence for the whole range, including how the regions in R2 were tested.

## Reference cases

Inputs are the doubles nearest the decimals shown. The last row is for information only.

**R1.** Each span fails with `UNSUPPORTED_MIN_DISTANCE`.

| | A: Earth orbit from apoapsis | B: just below 1, far out | C: just below 1, short span |
| --- | --- | --- | --- |
| Fraction | 0.99999 | 0.9999999999997948 | 0.9999999999975931 |
| `μ` | 3.98600435507e14 | 115972.75271660631 | 26830923394.801453 |
| `r₀` x (m) | 20000000 | −2530850989.6088376 | 4398.533324859724 |
| `r₀` y | 0 | −1326300735.900742 | 240.78040676063608 |
| `r₀` z | 0 | −5058168983.225359 | −790.2466404570357 |
| `v₀` x (m/s) | 0 | 0.0008540398183240754 | −2.2428092228983143 |
| `v₀` y | 3156.7 | −0.001968124132617554 | −2334.9762320171494 |
| `v₀` z | 0 | 9.290384768410099e-05 | −723.9279091155514 |
| `Δt` (s) | 7600 | 329.00302854382784 | 7.132021652809838e-05 |
| On `main` | success after 11 s | success after 11 s | success after 11 s |

**R2.** Each result meets the limits.

| | D: flyby, heavy body | E: flyby, lighter body | F: many revolutions | G: barely bound |
| --- | --- | --- | --- | --- |
| `μ` | 1.1424550670246167e20 | 2.0223657421893248e15 | 2.1494115395843633e19 | 3.0986947966894383e9 |
| `r₀` x (m) | 1.747256562542293 | −0.7327846188297944 | −3.5856670462806535 | −6.521812891603538 |
| `r₀` y | −51.26811707910284 | −26.763462283986563 | 10.353111961268079 | 16.385637610194554 |
| `r₀` z | −1.6917845828520015 | −2.3081637947512808 | 10.549010234340079 | −29.779921640716 |
| `v₀` x (m/s) | −1.9802292802475584e8 | −814191.8607138878 | −2.0337567591828352e8 | 4522.709100901147 |
| `v₀` y | 5.9013227617562e9 | −2.9261592944872793e7 | 1.2632933970978348e9 | −5993.815133743732 |
| `v₀` z | 1.961309494825702e8 | −2540541.034907246 | 1.086850344699269e9 | 11076.160585055351 |
| `Δt` (s) | 18561.396207292288 | −722711.371552772 | −701109.7894866697 | −2461272.09747287 |
| Error / limit on `main` | 3.54 (position) | 2.05 (position) | 4.28 (velocity) | 3.35 (velocity) |

## Acceptance criteria

The level is V1: a passing final report from an independent suite, authored from this contract. The suite covers at least:

1. **R1:** cases A to C; and spans classified independently at 80 or more digits, just inside and just outside the boundary, with `1 − f` from 2⁻⁵³ to 0.5 as well as small fractions, for every conic type, both signs of duration, and boundaries close to periapsis and to apoapsis. The time limit is checked on the same spans. As CORE-01 provides, only spans that 80 digits cannot decide are excluded.
2. **R2:** cases D to G; and random and targeted sampling against an independent high-precision reference, over the whole supported range and separately for `μ ≥ 1e18` with `|r₀| ≤ 1 km`. Random sampling alone misses the worst inputs, so the suite also searches from bad cases for worse ones.
3. **R3:** bit equality with the earlier propagator where required, including eccentricities close to 0.59 from apoapsis to periapsis, and the Earth's and the Moon's catalog states at instants over the whole clock; the failures; and CORE-11 R3, including ellipses that start near apoapsis and end near periapsis (the two cases in CR-2 among them) and inbound ellipses that pass periapsis and travel for days.
4. **R4:** the listed changes, each made to the candidate's source in the evaluation worktree, and what `:core:test` then reports. A failure of a bit fingerprint alone does not count.
5. **R5:** as CORE-01 P9 prescribes.
6. **CORE-01's accepted verification, rerun on the candidate,** because this node changes a V2 component:
   - **Suite.** CORE-01's acceptance suite, as on `main` at the final evaluation, passes.
   - **Held-out set.** CORE-01's snapshot `1734079c16a53b99` (360 cases) passes, with no exceptions. CORE-13's verification agent runs it as part of its final evaluation, after `tools/harness/heldout verify CORE-01 1734079c16a53b99`, with the command in `docs/verification/CORE-01/suite.md`, and reports counts and any failing case as verification policy §7 requires. That needs a session that can read CORE-01's snapshot: a Claude Code verifier can. A held-out set that was not run makes the verdict `incomplete`.
7. **Everything else.** `./gradlew build` passes with this node's suite in place. Where an accepted suite on `main` still asserts a statement listed under "Supersedes", CORE-13's verification agent changes that assertion to R3 of this spec, and nothing else in that suite. The freeze record lists each such change, with the updated manifest and a new tag for that suite.

## Supersedes

- `docs/tasks/CORE-11-exact-time-propagation.md`: R4, first bullet (bit-identical results for spans ending at `0.3 |r₀|` or more)
- `docs/tasks/CORE-11-exact-time-propagation.md`: R4, third bullet (no input that succeeded before fails now)
- `docs/tasks/CORE-11-exact-time-propagation.md`: R4, fourth bullet (only results of spans ending closer than `0.3 |r₀|` may differ)
- `docs/tasks/CORE-11-exact-time-propagation.md`: R5.5, second sentence (states of a hop coast at whole hops)

## Replaced statements

**CORE-11 R4, first bullet:**

> For a span that ends at a distance of at least `0.3 |r₀|`, the result, success or failure, is bit-identical to the earlier propagator's in every field. The end distance is that of the earlier success, or of the exact motion when the earlier result is a failure.

Replaced by R3.

**CORE-11 R4, third bullet:**

> No input inside CORE-01's supported range that succeeded before fails now.

It now reads: no input inside CORE-01's supported range that succeeded before fails now, except a span that meets the near-radial rule (R1).

**CORE-11 R4, fourth bullet:**

> Only results of spans that end closer than `0.3 |r₀|` may differ from the earlier propagator's.

Replaced by R3. The second bullet stands.

**CORE-11 R5.5, second sentence:**

> The state a hop coast computes at a whole hop is bit-identical to what the earlier propagator and the earlier hop rule gave, whenever each hop up to it ends at a distance of at least `0.3` times its starting distance.

It now reads: the state a hop coast computes at a whole hop is bit-identical to what `HopCoast` gave before this node, whenever each hop up to it is a span covered by R3's first bullet. Otherwise it may differ, and each hop meets R2. Stored anchors are still not rewritten.

## Change requests

### CR-1: results that CORE-11 fixed bit for bit may change

- Requirement: CORE-11 R4 (first, third and fourth bullets) and CORE-11 R5.5.
- Cause: CORE-11 fixed the earlier results bit for bit, and some of those results are wrong. For finding 2 the classifier cannot enclose a boundary close to apoapsis, because it measures the anomaly from periapsis and half a period is exactly where that measure becomes degenerate; it then treats "undecided" as "outside". For finding 4, double arithmetic loses more than the limit in three places: the sums that form the final state cancel; the universal anomaly, being one double, cannot come close enough to the root for very fast motion; and the rounding of an ellipse's period is multiplied by its revolutions.
- Where the cause is: `NearRadialClassifier` and `KeplerPropagator` in `core`, from CORE-01 (`done`). CORE-11 (`done`) only preserved their results.
- Fix at the source: proposed, and it is this node. A prototype corrects both classes; the only exception to CORE-11 is that wrong or imprecise results change. Loosening the limit, as the audit suggested for finding 4, was rejected by the requester and proved unnecessary. Ellipses about the catalog bodies keep their bits, so bodies and orbiting craft do not move.
- Inherited by: none. No later node has to accept a looser limit or a special case.

### CR-2: keep earlier bits only where a correction has no reason to change them

- Requirement: R3, first bullet, and this spec's replacement for the second sentence of CORE-11 R5.5. Both fixed every ellipse about a catalog body bit for bit to an earlier version.
- Cause: that bullet and R3's last sentence (CORE-11 R3 continues to hold) cannot both be met. The engine at `f8611f6` already breaks CORE-11 R3 for some ellipses that start near apoapsis and end near periapsis. Through `ExactPropagation.propagate`, with `r₀ = (x, 0, 0)` and `v₀ = (0, y, 0)`, the second difference in units of ε·distance, where 2048 is allowed, is 20,751 about the Earth (`x = 4.7104952181961095e8`, `y = 106.63523979016021`, `t = 574549709531` µs) and 10,324 about the Sun (`x = 4.362810256459337e10`, `y = 6973.910425279687`, `t = 889256938529`). The engine times the end of the span from the periapsis passage nearest the start, and the rounding of that time then alternates from one microsecond to the next. The requirement did not allow the correction, because it fixed the bits of these ellipses too, as CORE-11 R4 did before CR-1.
- Where the cause is: `KeplerPropagator.propagate` in `core`, from CORE-01 (`done`), and the bit equality in R3 of this spec, which CR-1 carried over from CORE-11 R4.
- Fix at the source: proposed, in both places. The engine times the end from the passage nearest the end. The spec keeps bit equality for eccentricities up to 0.59 and for the catalog's Earth and Moon, where the correction is never reached: such an orbit cannot end closer than a quarter of its starting distance, and its final sums cancel by less than 64, so the engine does not restart from periapsis. Tried on a copy, the two cases above read 3 and 2; the Earth's and the Moon's states at 1.5 million instants each, and a million ellipses of eccentricity up to 0.6, keep every bit; of a million spans on an Earth transfer orbit of eccentricity 0.73, 155 change, by at most 37 nm; a planning trial on much larger eccentric orbits moved results by at most 0.18 mm. Dropping bit equality for every ellipse was rejected, because it allows movement that nothing needs.
- Inherited by: CORE-14. If it removes whole periods more precisely, it changes bits that R3 still fixes, and its spec has to replace that bullet.
- Cause review: docs/decisions/CORE-13-cause-review.md

### CR-3: R4 protects results from state that outlives a call, not one call's working state

- Requirement: R4, last paragraph.
- Cause: the sentence said that no field of the propagator's classes can be reassigned. Read literally, that also forbids the fields of the solver's working objects, which live only within one call and cannot be observed. It generalised finding 5 too broadly: that finding is about `restartCancellation`, a writable static in a class documented as immutable. Candidate C3 has 43 such instance fields ([verification report R002](../verification/CORE-13/R002.md), which proposed this request). Narrowing it to static fields and `KeplerPropagator`'s fields alone would be too weak: `final` stops a field being reassigned, not its contents changing, so a tuning value in a `static final` array would pass and still be writable. The paragraph therefore also states the property it protects.
- Where the cause is: R4 of this spec (CORE-13). No code is at fault.
- Fix at the source: proposed, and it is this change to the sentence. Making the 43 fields `final` instead would restructure the solver for no observable gain.
- Inherited by: none.
- Cause review: docs/decisions/CORE-13-cause-review.md

## Out of scope

- New accuracy targets, a wider supported range, and any change to CORE-01's public API.
- Accuracy without `accuracyGuaranteed`, beyond CORE-01's result validity.
- Relativity: some inputs in the supported range move faster than light, and the model stays Newtonian.
- CORE-11's restart at a quarter of the starting distance. CORE-11 R3's tests guard it.
- The other findings of the PLAT-06 audit.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-23 | First version, with CR-1 against CORE-11 R4 and R5.5. | Planning. The prototype showed that finding 4 can be fixed in precision, that it reaches further than the audit found, and that the audit's cure for finding 2 is not enough. |
| 2026-12-23 | CR-2. R3 and the replacement for CORE-11 R5.5 keep earlier bits for eccentricities up to 0.59 and for the catalog's Earth and Moon, not for every ellipse. Acceptance criterion 3 follows. | Implementation found that the earlier propagator, whose bits R3 fixed, breaks CORE-11 R3 on some ellipses. |
| 2026-12-24 | CR-3. R4's last paragraph covers static fields and the fields of `KeplerPropagator`, and nothing that outlives a call may be changeable in a way that changes a result; objects that live within one call may change. | Read literally, it forbade the solver's per-call working objects (report R002). Reassignment alone does not protect the contents of a `final` field. |
