# Fix the propagator's near-radial rule and accuracy, and guard them with tests

Roadmap node: CORE-13 (status in `docs/roadmap.md`). Task spec: `docs/tasks/CORE-13-propagator-audit-fixes.md`, which is binding where this plan differs. This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

## Purpose / Big Picture

`core` contains a propagator: a function that says where an object will be some seconds from now, when a single heavy body pulls on it. Everything that moves in the mod depends on it. An audit found that it is wrong in two situations the contract covers, and that a third weakness could become a defect without any test noticing.

After this change the propagator refuses every span it must refuse, and quickly; it meets its accuracy targets everywhere it promises them; and a test fails if someone later loosens one of the numbers that the accuracy rests on. The Earth, the Moon and craft on orbits of eccentricity up to 0.59 that stay at least half a radius out do not move by a single bit.

You can see it from the command line. This asks for half an orbit about the Earth, starting 20,000 km out at the highest point, and says that coming closer than 0.99999 of the starting distance is not allowed:

    ./gradlew -q :core:run --args="--mu 3.98600435507e14 --r 20000000,0,0 --v 0,3156.7,0 --dt 7600 --min-distance-fraction 0.99999"

Today it prints a success after about 11 seconds. After the change it prints a failure with `UNSUPPORTED_MIN_DISTANCE` at once.

## Progress

- [x] (2026-12-23) Planning: defects reproduced, causes found, prototype built and measured (`prototypes/CORE-13/`), task spec and this plan drafted.
- [x] (2026-12-23) Milestone 1: bits that must not change recorded from the engine at `f8611f6` (`UnchangedSpansTest`, two hashes: ellipses, and the reasons of failures).
- [x] (2026-12-23) Milestone 2: near-radial rule. 1,000 fixture rows including exact parabolas; 14,000 further spans, none wrong, slowest call 88 ms.
- [x] (2026-12-23) Milestone 3: accuracy, with three changes to the prototype (Decision Log).
- [x] (2026-12-23) Milestone 4: 38 guard cases; every degradation fails `ThresholdGuardTest` (Artifacts and Notes).
- [x] (2026-12-23) Milestone 5: documentation, final probes, full build, candidate C1.
- [x] (2026-12-24) R5 measured on the final C2 engine with JMH (`envelope`, average time, 3 forks of 5 warm-up and 10 measured iterations), old and new engine in turn, nearly idle (load 2 to 6 of 15 cores): new 499, 471, 471 ns; old 466, 465, 465 ns (one old run with error 22 ns discarded). The limit is 518.8 ns. Under load 5 to 9 an earlier C2 build read 521 to 544 ns and the old engine 507 to 519 ns, so the margin is only there on an idle machine.
- [x] (2026-12-23) Planner: CR-2 written into the spec at the requester's instruction.
- [x] (2026-12-23) Planner: CR-2 narrowed after the requester objected to moving bodies without need.
- [x] (2026-12-23) CR-2 approved: cause review on `main` (`docs/decisions/CORE-13-cause-review.md`), then `space-agent CORE-13 approve` (`90899fd`). It is part of the spec.
- [x] (2026-12-23) Milestone 6: CR-2 applied, the sub-ulp correction added for restarted hyperbolic legs, new reference rows and smoothness cases, evidence rerun.
- [x] (2026-12-24) Two smoothness defects found by targeted searches and fixed: hyperbolas restart below 0.35 of their start, and the two loss terms are compared one by one. 43 guard cases; every degradation still fails `ThresholdGuardTest`. Candidate C2.
- [x] (2026-12-24) Report R001 on C2: failed. CORE-11 R3 was still broken on falls toward the Sun (14,255), and three spans no longer succeeded with `maxIterations = 3`. Both fixed for C3, with regression cases. It also failed `final` fields on the solver's working objects and proposed CR-3 and CR-4.
- [x] (2026-12-24) C3 evidence: clean build (`core` 650, `mod` 130) and slow tests (8) pass; the nine guard degradations still fail; accuracy search with 1,200 climbers in each population at most 0.553; R5 on a quiet machine (load 3 to 4) 479, 480, 483 ns against 464, 465, 465 ns for `f8611f6`, limit 518.8. Candidate C3.
- [x] (2026-12-24) Report R002 on C3: failed on one point, R4's sentence about fields read literally. It proposed CR-3 and withdrew CR-4. Not run: the held-out set, and the development tests, guard changes and engine benchmark that the requester runs.
- [x] (2026-12-24) Planner: the requester approved CR-3; written into the spec.
- [x] (2026-12-24) Planner: at the requester's instruction, CR-3 revised to the stronger wording in the cause review; C3 checked against it (Surprises & Discoveries). Awaiting approval of the revision. Once published, the next session marks CR-3 (approved).
- [x] (2026-12-24) CR-3 published with `space-agent CORE-13 approve` (`a324d3f`).
- [x] (2026-12-24) Candidate C4 on the revised contract: C3's source meets the new wording; `ImmutableStateTest` added.
- [x] (2026-12-24) Report R003 on C4: failed on one point. The three private static tables are still writable, which R4 forbids; reading them as safe because nothing hands them out was wrong. It also asks for the stand-in benchmark to be repeated on the next candidate (C4 runs were on a slow machine).
- [x] (2026-12-24) The three tables made unwritable for C5 (Decision Log); result bits unchanged.
- [x] (2026-12-24) C5 evidence: clean build (`core` 652, `mod` 130) and slow tests (8) pass; R5 envelope with C4 and C5 jars in turn (load 2.6 to 3.2 of 15 cores): C5 510, 515, 511 ns, C4 506, 512, 515 ns, limit 518.8. The same C3 source read 479 to 483 ns earlier in the day, so the absolute figure depends on the machine's state and the margin is now 4 to 9 ns.
- [ ] Final evaluation of C5.

## Surprises & Discoveries

"Share of the limit" below means the error divided by the contract's accuracy limit, so more than 1 is a violation. "u" is 2^-53, the relative rounding error of one `double` operation.

- Observation: finding 4 is wider than the audit says.
  Evidence: one million random spans in each of 12 populations gave 3,702 over the limit, the worst 3.54, with start distances up to 625 km and μ down to 2.0e15. The audit had seen 1.70. Ellipses also fail, on velocity: 4.28 on spec case F, 3.35 on case G. The 80-digit reference confirms all four spec cases.

- Observation: there are three separate losses. The sums that form the end state cancel, by factors of 4 to 64 that lie below the engine's restart trigger. The universal anomaly χ is one `double`, which is too coarse for very fast motion. The rounding of an ellipse's period is multiplied by the number of revolutions, or by a large factor when the orbit is barely bound.

- Observation: lowering the restart trigger does not cure the first loss.
  Evidence: at 4 instead of 64, 3 of the 3,702 spans were still over, because Kepler's equation itself cancels too.

- Observation: raising the audit's 9.8 bound to π² does not cure finding 2. Answers were right, but some calls took seconds: the bracket's starting guess, a `double`, is clipped at half a period.
  Evidence: measuring from the nearer apse instead gives the right answer on 14,500 of 14,500 spans, with 1 − f from 2^-53 to 0.5 in 12,000 of them, in at most 26 ms.

- Observation: random sampling misses the worst inputs. A search that starts from bad cases and keeps small changes that make them worse is needed.
  Evidence: with the prototype's constant `PHASE_LOSS` at 1e6, 6.5 million random spans were all below half the limit, yet 6 of 1,200 searches passed it, the worst reaching 4.95. At 1e4, 3,600 such searches reached at most 0.52, and the last search over all 14 populations at most 0.59.

- Observation: the loss check must run after the restart from periapsis. Run before it, it changed about 2 % of ordinary results about the Earth and the Moon.

- Observation: the loop that refines the hyperbolic form no longer matters.
  Evidence: with its stop at 2, 4 or 16 ulp, or replaced by a single correction, the sweeps show no difference.

- Observation: with the loss check in place, doubling the hyperbolic-form threshold or the restart trigger no longer takes any sampled result over the limit. Tests against the limit therefore cannot guard them. Measured in roundings of the end distance or speed, the loss is plain. (Switching the hyperbolic form off altogether still can: 1.75 on one guard case. So the form is needed, not only for smoothness.)
  Evidence: on the chosen guard cases the shipped engine loses at most about 5 u beyond the allowance 8κ. Doubling the hyperbolic-form threshold loses at least 340 u, doubling the restart trigger at least 220 u, and each check added here, switched off, at least 73 u.

- Observation: ellipses keep their bits.
  Evidence: 4.67 million elliptic spans about the Sun, Earth and Moon hash the same as `main`, and a further 17.5 million show no change when the new checks are switched on and off.

- Observation: with the prototype applied, 578 of 580 `core` tests pass. The two failures are the bit fingerprints of `DeterminismTest` and `UnchangedSpansTest`. `SmoothnessTest` reads at most 255, where 2048 is allowed.

- Observation: the cost is close to its limit.
  Evidence: alternating runs of the benchmark on the same machine read 464 to 475 ns for `main` and 496 to 503 ns for the prototype. The limit is 518.8 ns. Earlier the same day both engines read about 1.5 times as much, so compare only runs taken in turn.

- Observation (implementation): random sampling also misses the ellipses that come closest to changing their bits. A search for the largest loss estimate over ellipses about the Sun, the Earth and the Moon reached 0.97 of the trigger with the prototype's `LATE_LOSS` of 8, on orbits that plunge past the Sun from about 1e11 m in 30 days, and was still rising. Past 1 such an orbit changes its bits, which spec R3 forbids.
  Evidence: the estimate has a smooth part, at most 0.43 there, and a part proportional to the Kepler residual, which is rounding luck. With `LATE_LOSS` at 4 the same search (84 million tries) reaches 0.65, and the two parts' separate maxima add up to 0.84. The accuracy searches do not change (0.56).

- Observation (implementation): three terms of the prototype's loss estimate never decide anything: the cancellation of the two Lagrange sums, and the velocity error from χ's miss.
  Evidence: searches with each switched off reach the same maxima. On 14 populations of 300,000 spans, where only those terms fire the error is at most 0.27 of the limit. The sums can cancel more than Kepler's equation (3 times on hyperbolas), but the restart keeps them below 64, and 64 roundings are 0.7 of the relative target.

- Observation (implementation): the planned guard cases did not notice when only the velocity half of the loss estimate was switched off. A search found spans that lose 290 to 730 roundings then; four are now guard cases.

- Observation (implementation): the engine did two pieces of work for nothing. The solver evaluated Kepler's equation twice at its first iterate, and the anomaly form's condition number was computed even when the universal form's was below 4, although no condition number is below 1. Removing both changes no bit and pays for the double-double finish.

- Observation (implementation): the full run of `generate_reference.py` leaves every other fixture byte-identical. Its `odefun` self-check, which reads none of the new rows, had not finished after 25 minutes in this session and was stopped; with the argument `threshold_guards` it writes only the guard file, in about a second.

- Observation (implementation): the earlier propagator, and so this one, breaks CORE-11 R3 for ellipses that start near apoapsis and end near periapsis. See CR-2 below.

- Observation (implementation): hyperbolas come close to CORE-11 R3's constant of 2048, in the old and the new engine alike. Over searches of the three bodies the worst were 1972 for `t ≥ 0` and once 2055 for a negative duration (Moon, ending at 0.259 of the starting distance), just above the restart at a quarter. The spec puts that restart out of scope. Other ellipses stay at or below 492.

- Observation (implementation): results whose bits change are rare enough that `UnchangedSpansTest` can miss them. A first form of the cure for CR-2 changed 99 of 1.14 million sampled ellipses and passed that test. `Bits` noticed it.

- Observation (C2): searches larger than those for C1 found restarted hyperbolic legs far closer to the limit: 0.63 of it with 90 climbers, 0.82 with 1,200, 0.93 with 4,000, and 0.958 climbing from those cases. C1 has the same code. None was over.
  Evidence: the error was all along the track, 50 to 80 ulp of the duration. The restarted leg's solve ended because its bracket had shrunk to two adjacent doubles, and that exit skipped the sub-ulp correction (D20) of the other exit. At a hyperbolic anomaly of 41, 1 ulp of χ moves the time by about 80 roundings, and the allowance there is about 100. The loss check did not see it, because it runs only when there was no restart. With the correction the same cases use at most 0.16.

- Observation (C2): CORE-11 R3 was broken on `main` for a hyperbola too, at `t ≥ 0`, and C1 and the first form of C2 had the same number. This replaces the earlier note that 1,972 was the worst forward in time.
  Evidence: a targeted search (climbing S1 over shape and instant) found 2,232 about the Moon, `rp = 0.524 R`, `e = 1.0082`, ending at 0.284 of the start with the Lagrange sums cancelling by 21: above the quarter where the restart began and below the 64 of `RESTART_CANCELLATION`. The engine at `f8611f6` reads the same 2,232. With hyperbolas restarting below 0.3, 0.35 and 0.45 of the start, three seeds read at most 1,583, 1,623 and 1,504.

- Observation (C2): the loss check itself could break CORE-11 R3, a defect CORE-13 introduced (C1 has it). The check added the cancellation term and the Kepler-residual term and compared the sum with the target. The residual is rounding noise, so a cancellation just under the target made the double-double finish switch on and off between neighbouring microseconds, and S1 then shows twice the error of the `double` path.
  Evidence: a Sun hyperbola (`rp = 0.535 R`, `e = 1.0065`, 0.456 of the start, cancellation 18.5) had terms 0.875 and 0.07 to 0.38 on three neighbouring microseconds and read 1,951, where `f8611f6` reads 1,383. None over 2048 was found. Comparing the terms one by one removes the noise from the decision: the cancellation changes smoothly, and in this regime the residual term is about 0.4 of the cancellation term, so it cannot reach the target alone before the other has.

- Observation (C3): CORE-11 R3 was broken by the 40-digit timing setting in, which C2 had from `main`. The exact time comes from the unrounded orbit. The double legs use `alpha` and the period rounded to doubles and are off by up to a millimetre, within accuracy but 14,000 to 34,000 of the 2,048 that smoothness allows. Random instants never hit it; a search that bisects to each change of code path does.
  Evidence: timing exactly at every distance, the first fix tried, read up to 15,354 where the restart sets in, on spans where C2 reads 76 to 231. Raising `TIMING_SENSITIVITY` to 5e-6, the second, cost accuracy: spans read 0.79 of the velocity limit that C2 reads at 0.005. With the pull condition, a search over about 2.7 million readings at every change of code path reads at most 994.

- Observation (C3): without the second solve, the precise finish diverges on spans of very many revolutions, because its Newton steps have no bracket.

- Observation (CR-3): C3 meets the stronger wording without a source change.
  Evidence: a reflection scan of the compiled `core` found no non-`final` static field, and the three fields of `KeplerPropagator` are `final`. Of what outlives a call, the arrays `PRECISIONS`, `INVERSE_FACTORIAL` and `SERIES` are private, written only during class initialisation and never handed out. The counters `EXACT_STAGE1`, `BIG_STAGE2` and `STAGE2` can be changed, but nothing in `core`'s main sources reads them. The check listener is `null` from both public constructors and is given a new array that the checks do not read. This reads "can be changed" as ordinary access: reflection can write into the private arrays.

## Change requests

### CR-3 (approved): R4's sentence about fields

Proposed by the verifier in report R002 and approved by the requester on 2026-12-24, then revised at their instruction to the stronger wording in `docs/decisions/CORE-13-cause-review.md`. The revision was published with `space-agent CORE-13 approve` (`a324d3f`, 2026-12-24). The task spec carries the record and the wording and governs.

### CR-2 (approved): keep earlier bits only where a correction has no reason to change them

- Requirement: CORE-13 R3, first bullet (ellipses about a catalog body are bit-identical to the earlier propagator's), and this spec's replacement for the second sentence of CORE-11 R5.5 (the same for hop coasts). The first bullet and R3's last sentence (CORE-11 R3 continues to hold) cannot both be met: the engine at `f8611f6` already breaks CORE-11 R3 on some of those ellipses.
- Evidence: Earth, `r₀ = (4.7104952181961095E8, 0, 0)`, `v₀ = (0, 106.63523979016021, 0)`, `t = 574549709531` µs through `ExactPropagation.propagate`: every distance is above half a radius, `accuracyGuaranteed` is true, and S1 reads 20,751 ε·distance where 2048 is allowed (7 µm). Sun, `r₀ = (4.362810256459337E10, 0, 0)`, `v₀ = (0, 6973.910425279687, 0)`, `t = 889256938529`: 10,324 (0.4 mm). Old and new engine give the same numbers. Of 20,000 orbits per body that start at apoapsis, 20 to 80 radii out, with periapsis between half a radius and one radius, at least 16 to 30 % break the limit within 3 µs of periapsis.
- Cause: two causes, one in the code and one in the contract.
  - Code: the engine times the end of the span from the periapsis passage nearest the start. For a start near apoapsis that can be the passage before it, `tp ≈ −P/2`. Then `dt − tp ≈ P` lies in a higher power of two than `dt`, and its rounding alternates from one microsecond to the next.
  - Contract: R3 fixed the bits of every catalog ellipse to an earlier version, including ones that version gets wrong, so this correction needs a change request. CR-1 had the same origin (CORE-11 R4). Verification policy section 2 already says that bit-for-bit equality is required only between callers of one shared function.
- Where the cause is: `KeplerPropagator.propagate` in `core` (CORE-01, `done`), and R3 of this spec. CORE-11's samples did not start at apoapsis.
- Fix at the source: proposed, in both places. In the code, where the restart computes the time from periapsis, choose the passage nearest the end before subtracting, and leave `tp` itself as it is:

      double nearest = tp;
      if (alpha > 0.0 && Math.abs(dt - tp) > 0.5 * period) {
          nearest += Math.copySign(period, dt - tp);
      }
      double tau = dt - nearest;

  In the contract, keep earlier bits only where this line cannot be reached (the task spec carries the wording and governs).
- Why 0.59: the engine restarts when the end is closer than a quarter of the starting distance, or when the final sums cancel by more than 64. The nearest and farthest distances of an ellipse are in the ratio `(1 − e)/(1 + e)`, which is 0.258 at `e = 0.59`, so the first cannot happen. For `e ≤ 0.6` the position sum cancels by at most 23 and the velocity sum by at most 29, so neither can the second. 0.6 itself puts the ratio exactly on the trigger, where rounding decides.
- Tried on a copy (2026-12-23), comparing `main`, C1 and C1 with the lines above: the two cases read 3 and 2 instead of 20,751 and 10,324. The Earth's and the Moon's catalog states (500,000 instants a minute apart and a million over the whole clock, each) and a million random ellipses with `e ≤ 0.6` about the three bodies hash the same in all three. A million random ellipses with `e` from 0.6 to 0.99 hash the same on `main` and C1, and differently with the correction. Of a million spans on an Earth orbit of 400 by 35,786 km, 155 change, by at most 37 nm. Compare builds on inputs that are identical bit for bit: an orbit rebuilt by propagating with the build under test differs before the comparison starts.
- Also tried, with the lines moving `tp` itself: the wider search over ellipses reads at most 1,566 and the accuracy searches do not change. Among 189,543 spans chosen near apoapsis it moved 7,469, by at most 0.18 mm, and the worst error fell from 0.43 to 0.37 mm.
- Inherited by: CORE-14 (see the task spec).

**Why not drop bit equality altogether.** The first wording of CR-2 did, so that CORE-14 would need no further change request. That reason was wrong: a later node replaces a `done` node's statements in its own spec, under `## Supersedes`. And it allowed movement that nothing needs.

**What later CORE nodes need**, checked against their roadmap rows:

| Node | Needs | After C1 and this change |
| --- | --- | --- |
| CORE-14, long coasting | Durations beyond a double, and periods removed at more than double precision | `PreciseLeg` already takes the duration in two parts and removes periods in double-double. CORE-14 still has to choose its method, remove the 30-day limit and set tolerances for centuries |
| CORE-08, manoeuvre planning | Accurate, smooth coasts through the public functions | No API change |
| CORE-05, Earth–Moon; CORE-09, drag (both coarse) | A change of body or model, and providers that are not Keplerian | CORE-04 puts these behind the trajectory providers, above the propagator. Not designed yet, so nothing is prepared for them here |

No extension point is added now: none of these nodes has a design that would use it.

## Decision Log

- Decision: CR-2 proposes choosing the passage nearest the end, not splitting the subtraction around half a period, which was the first form tried.
  Rationale: both give the same smoothness and accuracy in every search. This one states the cause directly and has no special arithmetic to explain.
  Date/Author: 2026-12-23, implementer, after the requester's review.

- Decision: CR-2 keeps earlier bits for `e ≤ 0.59` and the catalog's Earth and Moon, and the correction changes only the time `tau`.
  Rationale: the requester does not want bodies to move without need. The bound follows from the restart's two triggers, not from samples. Applying the correction only where the jitter breaks the limit would leave the rest unmoved too, but needs a new tuned threshold.
  Date/Author: 2026-12-23, planner, after the requester's review.

- Decision: CR-2 names CORE-11 R5.5 as a requirement it changes, although rewording could avoid the overlap with CR-1 that calls for a cause review.
  Rationale: it does change that replacement again, and both requests come from the same freeze of earlier bits. That is what the review is for.
  Date/Author: 2026-12-23, planner.

- Decision: `LATE_LOSS` = 4, not 8; the loss estimate uses only the cancellation in Kepler's equation and, for position, χ's miss.
  Rationale: the first two observations above. A term that decides nothing cannot be guarded, and spec R4 asks that every test of this kind is.
  Date/Author: 2026-12-23, implementer.

- Decision: `recordChecks`, `LAST_CHECKS` and `faultInjection` became final constructor arguments of a package-private constructor.
  Rationale: spec R4 allows no field of the propagator's classes to be reassigned, and the audit named these with `restartCancellation`. The spec is read as covering state that outlives a call: every static field, and every field of `KeplerPropagator`. The scratch objects that live inside one call (`Leg`, `Kepler`, `StumpffFunctions`, `PreciseLeg`) are still filled in step by step.
  Date/Author: 2026-12-23, implementer.

- Decision: new envelope fingerprint `e10ba59a…` in `DeterminismTest`.
  Rationale: Milestone 3 changes hyperbolas and heavy-body ellipses on purpose. The worst share of the limit on the envelope is 0.10 (it was 0.25). `UnchangedSpansTest` passes unedited.
  Date/Author: 2026-12-23, implementer.

- Decision: finish doubtful spans in double-double arithmetic, instead of loosening the limit or adding more special forms.
  Rationale: a double-double number is an unevaluated sum of two `double`s and carries about 31 digits. One short finish in it removes all three losses at once. The requester ruled out a looser limit. Changing the restart alone, or the period reduction alone, was tried and left cases over the limit.
  Date/Author: 2026-12-23, planner; the limit decided by the requester in the roadmap.

- Decision: decide by an estimate of the loss, compared with the accuracy target, for the end of a span; and by the orbit alone, never the duration, for the period.
  Rationale: the first makes the threshold follow from the target. The second avoids a jump between neighbouring instants of the same orbit, which would harm CORE-11's smoothness.
  Date/Author: 2026-12-23, planner.

- Decision: `PHASE_LOSS` = 1e4.
  Rationale: for a state at least half a radius from the centre of the Sun, the Earth or the Moon the measured quantity is at most about 8,200. It is largest for the densest body, the Earth, on an orbit whose highest point is at half a radius. So no such orbit is affected, and the searches leave a factor of two below the limit.
  Date/Author: 2026-12-23, planner.

- Decision: keep the hyperbolic form and both restarts, and drop only its refinement loop.
  Rationale: they keep ordinary hyperbolas precise far below the limit, which smoothness needs, and the restarted computation has no loss check of its own. The loop's stop is one of the three tuned numbers of finding 5, and a single correction does the same work.
  Date/Author: 2026-12-23, planner.

- Decision: guard cases are compared at 32 u plus 8κ, not at the limit.
  Rationale: see the observation above. 32 lies between the 5 of the shipped engine and the 73 of the mildest degradation.
  Date/Author: 2026-12-23, planner.

- Decision: apply the D20 correction when a restarted hyperbolic leg's bracket closes, and nowhere else.
  Rationale: it removes the cause, costs nothing measurable and needs no new threshold. Finishing such legs in double-double also cured the cases, but would need a tuned condition and a guard for it. A first leg's miss is already caught by `losesTarget`, and first legs include the ellipses whose bits R3 fixes; an elliptic leg has no large anomaly to amplify the miss. The restarted leg is marked by an argument, not by `σ₀ = 0`, which a first leg from an apse also has.
  Date/Author: 2026-12-23, implementer.

- Decision: `UnchangedSpansTest` keeps its old sample for the failures, with the same hash, and takes the bit-identical ellipses from a new sample up to `e = 0.59`.
  Rationale: the old sample has few such ellipses. Both new hashes, and the Earth's and Moon's, were computed by running the test against the engine sources of `f8611f6`.
  Date/Author: 2026-12-23, implementer.

- Decision: hyperbolas restart below 0.35 of their starting distance (`HYPERBOLA_RESTART_RATIO`); ellipses stay at a quarter.
  Rationale: CORE-13 R3 requires CORE-11 R3 to hold, and it did not. No bit that R3 keeps is a hyperbola's, so no change request is needed. The restart is the existing cure for this cancellation. 0.45 gained little over 0.35 and restarts more spans. The task spec lists "CORE-11's restart at a quarter of the starting distance" as out of scope; that is read as not requiring this node to change or guard it, and the requester should know that it was changed for hyperbolas. `DeterminismTest` has a new fingerprint, `2c6dca9e…`; the worst envelope case still uses 0.10 of its limit.
  Date/Author: 2026-12-24, implementer.

- Decision: `losesTarget` compares the cancellation term and the residual term with the target one by one, not their sum.
  Rationale: see the observation above. The room in `LEG_LOSS` and the factor `LATE_LOSS` leave enough margin for both losses together; the accuracy searches were rerun. Replacing the measured residual by a smooth bound would also have worked but changes which spans are finished far more.
  Date/Author: 2026-12-24, implementer.
- Decision: the exact time from periapsis is used only where the pull at the end is above 1,200 m/s² (`TIMING_ACCELERATION`).
  Rationale: see the C3 observation. It puts the one remaining jump inside half a radius of the Sun, Earth and Moon. Above that pull nothing changes. Below it the worst error found is 0.22 of the velocity limit. Switched to 0 it fails only smoothness cases, since less of it only makes answers more accurate; made so large that the exact time is never used, it fails an accuracy reference case.
  Date/Author: 2026-12-24, implementer.

- Decision: a precise span is solved from the plain period reduction, which alone decides success or failure, and then again from the precise duration without the lowered iteration limit.
  Rationale: the first keeps every success and failure as before CORE-13, so R001's third failure goes without needing CR-4. The second is part of the finish, like its Newton steps.
  Date/Author: 2026-12-24, implementer.

- Decision: R001's second failure (fields of per-call working objects) is left as it is.
  Rationale: the verifier proposes CR-3 in its report, and the requester decides it. Making 43 fields `final` means restructuring the solver for nothing a caller can observe. If the requester rejects CR-3, that is the work of the next candidate.
  Date/Author: 2026-12-24, implementer.

- Decision: C4 changes no production source. `ImmutableStateTest` guards what reflection can see of R4's last paragraph.
  Rationale: the revised wording is what C3 was checked against. Every static field and every field of `KeplerPropagator` is `final`; the static arrays (`PRECISIONS`, `INVERSE_FACTORIAL`, `SERIES`) are private and no method hands one out; the three `NearRadialClassifier` counters can be changed but no production code reads them. The test fails when `RESTART_CANCELLATION` loses its `final`.
  Date/Author: 2026-12-24, implementer.

- Decision: the Stumpff series coefficients are compile-time constants passed to an unrolled Horner step; `INVERSE_FACTORIAL` and `PRECISIONS` are `List.of` lists. This replaces C4's reading that a private array nobody hands out is enough.
  Rationale: R4 makes no exception for private arrays (R003). `evaluate` is on the solver's inner path, where a list of boxed `Double` would cost time; the other two tables are used only on the precise paths. The factorials are multiplied in the old order, so every coefficient keeps its bits: compared with the C4 jar, 2 million `double` series arguments, 300,000 double-double ones and 3 million spans gave no difference. `ImmutableStateTest` now checks what each static field holds, and names the three tables on C4's classes. The counters stay: nothing reads them in production, and R003 accepts them. Enums' compiler-made `$VALUES` arrays remain, as in any Java enum.
  Date/Author: 2026-12-24, implementer.

## Outcomes & Retrospective

Candidate C3 (2026-12-24): smoothness had been searched at random instants and by climbing, never at the instants where the engine changes how it computes. Any such change makes a jump as large as the difference between the two computations, so each one has to be bisected to.

Candidate C2, continued (2026-12-24): searching CORE-11 R3 the way accuracy had been searched found two breaks of smoothness that its sampled test had passed, one older than CORE-13 and one made by its loss check. A decision that switches between two computations needs a quantity that changes smoothly, and a bound from samples needs a search that climbs.

Candidate C2 (2026-12-23): CR-2 is in. The wider searches it prompted showed that random sampling and 1,260 short searches had still understated the restarted legs; the margin was 4 % and the cause was one missing correction. Searches of a given size only give a lower bound on the worst case.

Implementation (2026-12-23): the prototype's design held. Targeted searches paid off twice more: they showed that a tuned factor would have let rare orbits about the Sun change their bits, and that one half of a new test was unguarded. Checking a claim before writing it into a comment showed that it was false and replaced it by a derivation.

Planning (2026-12-23): all three findings can be fixed at their source. No limit is loosened, and nothing in the game's elliptical orbits changes. The main risk left is the cost, which has about 4 % of room.

## Context and Orientation

`core` is a plain Java 21 project with no game classes. The files that matter are in `core/src/main/java/spacemod/orbit/`:

- `KeplerPropagator.java`: the propagator. `propagate(state, mu, duration)` returns a `PropagationResult`, which is a `Success` or a `Failure` with a `FailureReason`.
- `NearRadialClassifier.java`: decides, before anything is solved, whether the path comes too close to the centre.
- `MicrosecondPropagation.java`: calls the propagator for integer microseconds. It does not change.

The propagator works as follows. It solves one equation, Kepler's equation in its universal form, for one unknown called χ (the universal anomaly). From χ it forms two pairs of factors, the Lagrange coefficients, that combine the starting position and velocity into the final ones. Those sums can cancel: two large numbers nearly cancel, and their rounding remains. When they cancel by more than 64, or the span ends at less than a quarter of its starting distance, the engine restarts from periapsis, the closest point of the orbit, where nothing cancels. For hyperbolas it can use another form of Kepler's equation, the anomaly form (called D21 in comments), chosen when that form cancels at least 4 times less. For ellipses it first removes whole revolutions.

The classifier must decide whether the span comes closer than c = fraction × starting distance. It computes τ, the time the object needs from periapsis to distance c, in interval arithmetic: every number is a pair of bounds that surely contains the true value. If the bounds are too wide to decide, it repeats with 50 to 3200 digits. The anomaly from periapsis to c approaches half a period when c is just below apoapsis, the farthest point of the orbit. There no bracket can be certified at any precision, all attempts give up, and the result is taken as "outside". That is finding 2.

κ (kappa) is the change in the exact answer when one input moves to the next `double`. The contract allows 8κ on top of its fixed targets.

Tests are in `core/src/test/java/spacemod/orbit/`, and reference data in `core/src/test/resources/reference/*.csv`. `tools/reference/generate_reference.py` writes most of that data with 80-digit arithmetic and an independent formulation. `ReferenceFixtures.java` loads it and `AccuracyLimits.java` applies the contract's limits. `UnchangedSpansTest` and `DeterminismTest` compare hashes of result bits.

`prototypes/CORE-13/` holds this plan's prototype. `core.patch` is the complete change to the three source files. `README.md` there describes the probes. The patch is a working reference: read it before each milestone. You may restructure it, but then rerun the probes of Milestone 5.

## Plan of Work

### Milestone 1: record what must not change

Do this before touching the engine, because the hash must come from the old one. In `UnchangedSpansTest`, change what is hashed from "ends at 0.3 of the start or more" to the statement of spec R3: ellipses about the three bodies whose span starts and ends at least half a radius out. Add inbound ellipses that pass periapsis and travel for days (population `ellout` in `prototypes/CORE-13/Sweep.java`). Keep the counters that prove the test sampled enough. Run it once on the unchanged engine, copy the hash from the failure message, and run it again. Update the class comment: the hash comes from the engine at `f8611f6` and must not be regenerated from a later one. Commit this alone.

At the end the test passes on the old engine, and it must keep passing, unedited, in every later milestone.

### Milestone 2: the near-radial rule

In `NearRadialClassifier`, add the method `timeToRadius` of the patch: the time from an apse (periapsis or apoapsis) to a given radius, as a certified interval. Use it for both the starting point and the distance c. For an ellipse where c is beyond the semi-major axis, measure from apoapsis and subtract from half a period. Form the gaps `r_a − c`, `r_a − |r₀|` and `|r₀| − r_p` in interval arithmetic, not as differences of `double`s, which vanish next to an apse.

Add a fixture `core/src/test/resources/reference/near_radial_fraction.csv` and its generator beside `tools/reference/near_radial_boundary.py`, starting from `prototypes/CORE-13/near_one.py`: about 1,000 spans with 1 − fraction from 2^-53 to 0.5, just inside and just outside, for all conic types and both signs of duration, classified at 80 digits. Add a test beside `NearRadialBoundaryTest` that checks every row, the three spec cases A to C, and that no call takes more than 0.5 s after a warm-up.

At the end the new test passes. On the old engine it fails, with successes that take about 11 seconds each, so run it there on a few rows only. `UnchangedSpansTest`, `NearRadialBoundaryTest` and `NearRadialClassifierTest` still pass.

### Milestone 3: accuracy

Add `core/src/main/java/spacemod/orbit/PreciseLeg.java` from the patch, a package-private class. It takes the starting state, μ, the duration as two `double`s and an approximate χ. It evaluates Kepler's equation in double-double arithmetic, corrects χ, brings the functions to the corrected χ to first order, and forms the final sums. If the first correction is not already tiny it evaluates again, at most 8 times. It also computes the duration minus whole periods.

In `KeplerPropagator`:

1. Make `restartCancellation` a `private static final double RESTART_CANCELLATION`.
2. Replace the refinement loop of the anomaly form by one correction.
3. Before removing whole periods, decide from the orbit alone whether the period's rounding could matter (`PHASE_LOSS`). If so, remove the periods in double-double arithmetic, skip the restart and finish with `PreciseLeg`.
4. After the restart block, if no restart was used, estimate the loss (`losesTarget`): a constant times u times the cancellation times the end distance, plus a constant times the time by which χ misses the root times the end speed; and likewise for velocity. If the estimate exceeds the accuracy target, finish with `PreciseLeg`.

Both decisions apply only when the result would report `accuracyGuaranteed`. The success checks that follow stay as they are and see the new state.

`DeterminismTest` now fails with a new hash. Check with the probe `Bits` (see "Validation and Acceptance") that ellipses and failures kept their bits, then record the new hash and note it in the Decision Log. In the prototype 100 of the 2,000 envelope results changed, and the worst share of the limit fell from 0.253 to 0.096.

At the end all `core` tests pass, including `UnchangedSpansTest` unedited and `SmoothnessTest`.

### Milestone 4: guard cases

Add a function to `tools/reference/generate_reference.py` that writes `core/src/test/resources/reference/threshold_guards.csv` in the common format. Its inputs are the rows of `prototypes/CORE-13/guard_cases.csv` (without repeats) and the spec's cases D to G; its note column names what the row guards. The generator must own the inputs, so copy them into it. Generate only this file, or confirm with `git diff` that every other fixture is unchanged.

Add `ThresholdGuardTest`. For each row the position error must be at most `32·2^-53·|r_ref| + 8·κ_pos`, and the velocity error likewise; where that is more than the contract's limit, the limit applies. It prints the worst loss of each group.

Then prove that the cases guard. Make each of these changes to the source in turn, run `./gradlew :core:test --tests '*ThresholdGuardTest'`, see it fail, and undo the change with Git: 4.0 to 8.0 in the anomaly-form switch; `RESTART_CANCELLATION` to 128; `LEG_LOSS` to 0; `LATE_LOSS` to 0; `PHASE_LOSS` to 1e300. Put the five results in this plan.

If you changed the design in Milestone 3, the cases may no longer guard. The probes `Guard`, `Climb` and `Cases` show how these were chosen; they run on the prototype, so update `core.patch` first.

### Milestone 5: evidence, documentation and candidate

Run the probes in "Validation and Acceptance" with seeds not used here. Run the benchmark in turn with the old engine. Update `docs/orbit-engine.md`: the notes D21, D24 and D31; the double-double finish; the evidence for the whole range; the near-radial section, with the new slowest time; the sentence that results ending at 0.3 of the start keep their bits; the performance table; and a table of thresholds with name, value, basis and the change that is detected (spec R4). `DocumentationTest` reads this page.

Then run `./gradlew build` and commit `CORE-13: candidate C1` as `CLAUDE.md` describes.

### Milestone 6: CR-2, candidate C2

Start this only once the spec on `main` contains CR-2. Earlier bits are then kept only for what R3 names: ellipses of eccentricity at most 0.59 that start and end at least half a radius out, the catalog's Earth and Moon, and the reasons of failures. Where Purpose, Milestone 1, Milestone 3 and "Validation and Acceptance" speak of all ellipses, they describe candidate C1.

In `KeplerPropagator.propagate`, add the lines shown under CR-2 where `tau` is computed. In `SmoothnessTest`, add ellipses that start near apoapsis and end near periapsis, including the two cases in the task spec's CR-2; they must read at most 2048 ε·distance, and they fail without the correction.

In `UnchangedSpansTest`, restrict the sampled ellipses to `e ≤ 0.59`, with many close to that value, and add a hash of the Earth's and the Moon's catalog states. Both new hashes must come from the engine at `f8611f6`, obtained as "Idempotence and Recovery" describes, never from the current one. Keep the hash of failures. For the ellipses no longer compared bit for bit, check accuracy and smoothness.

In the source, correct the reasons given for `RESTART_RATIO`, `LATE_LOSS` and `PHASE_LOSS`: they cite frozen bits of all catalog ellipses. `RESTART_RATIO` is still fixed by R3, because the bound of 0.59 rests on it. The values stay. Update `docs/orbit-engine.md` where it promises earlier bits.

If `DeterminismTest` fails with a new fingerprint, confirm the accuracy on the envelope and record the new one in the Decision Log. Rerun the sweeps and searches of Milestone 5 (`Bits` may now differ for ellipses above 0.59), then `./gradlew build`, and commit `CORE-13: candidate C2`.

## Concrete Steps

Run everything from the repository root of the node's worktree. Read the patch, then apply it as a starting point if you want it:

    patch -d core/src/main/java/spacemod/orbit -p1 < prototypes/CORE-13/core.patch

It changes `KeplerPropagator.java` and `NearRadialClassifier.java` and creates `PreciseLeg.java`. To keep one milestone per commit, apply it by parts.

Tests:

    ./gradlew :core:test
    ./gradlew build

The reference tools need Python with the version of `mpmath` in `tools/reference/requirements.txt`; the comment at the top of `generate_reference.py` shows how to run them.

Benchmark, on an otherwise idle machine, once for a jar built before the change and once for the new one, in turn, at least three times:

    ./gradlew :core:jmhJar
    java -jar core/build/libs/core-<version>-jmh.jar 'PropagatorBenchmark.envelope$' -f 3 -wi 5 -i 10 -prof gc

If JMH cannot create its lock file in a sandbox, add `-Djava.io.tmpdir=<a writable directory>` before `-jar`.

## Validation and Acceptance

The command in "Purpose / Big Picture" prints a failure with `UNSUPPORTED_MIN_DISTANCE` at once.

The probes run against `core/src` when `CORE=1` is set, and against the prototype otherwise. Give `Sweep` and `Climb` a new seed, and leave `Bits` at its own:

    ./gradlew :core:testClasses
    CORE=1 prototypes/CORE-13/run.sh -Dseed=<n> spacemod.orbit.Sweep
    CORE=1 prototypes/CORE-13/run.sh -Dseed=<n> -Dclimbers=90 spacemod.orbit.Climb
    CORE=1 prototypes/CORE-13/run.sh spacemod.orbit.Bits

Expect no numeric failure and nothing over the limit. The prototype's sweeps had nothing above 0.5 and its searches at most 0.6; a search well above that deserves a look at the case even if it is under 1. The `elliptic` and `failure` hashes that `Bits` prints must equal those of `main`:

    general | elliptic 391488 a4989642d51aa140 | failure 7 b87532577a7aaad1
    radial  | elliptic 388577 2e148731c2f5b8e5 | failure 56407 73c08a13d4507e30
    ell     | elliptic 596935 7419d80ec85afc1f | failure 0
    near1   | elliptic 298952 8ce3a2927e6ffb74 | failure 0

`envelope` must average at most 518.8 ns. If it does not, look first at how often `PreciseLeg` runs on that workload (100 of 2,000 spans in the prototype) and at the cost of its series. Do not change `envelope.csv` or raise the loss thresholds to gain speed. If the limit cannot be met, stop and record a change request with the measurements.

Acceptance is a passing final report from the verification agent, who also reruns CORE-01's suite and held-out cases.

## Idempotence and Recovery

Every step can be repeated. The one that cannot be redone later is Milestone 1: its hash must come from the old engine. If it is lost, check out `f8611f6`'s version of `core/src/main/java/spacemod/orbit/` temporarily, compute it again, and restore the current files with Git. Undo deliberate source changes from Milestone 4 with `git checkout -- core/src/main` after committing your own work.

## Artifacts and Notes

The final search of the prototype, 90 searches in each population (error as a share of the limit):

    hyp            0.428      hyp-corner     0.486
    flyout         0.495      flyout-corner  0.594
    away           0.307      away-corner    0.375
    ell            0.442      ell-corner     0.210
    near1          0.433      near1-corner   0.489
    general-corner 0.508      radial-corner  0.398

Final evidence for candidate C1, with seeds not used before. Random spans (`Sweep`, seed 60013, 13.1 million): none above 0.5. Searches (`Climb`, seed 60017, 90 in each population), as a share of the limit:

    hyp            0.507      hyp-corner     0.485
    flyout         0.438      flyout-corner  0.545
    away           0.229      away-corner    0.218
    ell            0.358      ell-corner     0.231
    near1          0.460      near1-corner   0.466
    general        0.514      general-corner 0.468
    radial         0.338      radial-corner  0.392

The same kind of search on the drifts: energy at most 0.36 of its limit, angular momentum at most 0.03. `Bits` prints the ellipse and failure hashes listed above; with seeds 3001 and 3002, the old and the new engine agree on 6.8 million more ellipses and 169,000 failures.

What fails `ThresholdGuardTest`, as the worst multiple of its tolerance:

    ANOMALY_FORM_GAIN 4 -> 8         6.3
    RESTART_CANCELLATION 64 -> 128   4.2
    LEG_LOSS -> 0                    10.0
    LATE_LOSS -> 0                   2.0
    PHASE_LOSS -> 1e300              4.3
    position comparison off          4.9
    velocity comparison off          8.4
    shipped                          0.77

Candidate C2, on the final engine, with seeds not used before. `Sweep` (seed 94013, 13.1 million spans): none above 0.5. `Climb`, worst share of the limit over all populations: 0.502 with 90 climbers (seed 94017), 0.553 with 1,200 (seed 94019), and 0.570 with 4,000 climbers of 20,000 steps on `flyout-corner` (seed 81031, which had reached 0.93 without the correction). Climbing from the cases that had reached 0.93, with moves that also rescale whole orbits, and from extreme flybys (scratch probes, not committed): 0.30. Drifts, 90 searches in each population: energy at most 0.339 of its limit, angular momentum 0.021. CORE-11 R3 S1 for `t >= 0` (scratch probe, 900 climbers of 30,000 steps for each body and family, seeds 101, 303 and 505): hyperbolas at most 1,762 of 2,048, ellipses of `e` 0.6 to 0.999 at most 771. Twelve million more spans with `e <= 0.59` about the three bodies, periapses out to the edge of the range, give the same bits as `f8611f6`, and `Bits` gives the same failure hashes; its ellipse hashes differ from `main` where `e > 0.59`, except `near1`.

With the correction removed, the guard group `restarted root` uses 2.17 of its tolerance (0.36 as shipped); the other degradations fail as listed above.

In the prototype, what each added check prevents, from searches with that check switched off: `LEG_LOSS` 4.9, `PHASE_LOSS` 18.9, `LATE_LOSS` 0.86. The last stays under the limit, but only just, so the check is kept as margin and guarded at 32 u.

## Interfaces and Dependencies

No public type or method changes, and no dependency is added. New, package-private in `spacemod.orbit`:

    final class PreciseLeg {
        static double[] withoutPeriods(Vector3 r, Vector3 v, double mu, double dt, double periods);
        static PreciseLeg solve(Vector3 r, Vector3 v, double mu, double[] dt, double guess);
        Vector3 position;
        Vector3 velocity;
        double chi;
        double radius;
        double sigma;
    }

Arithmetic uses only `+`, `-`, `*`, `/`, `Math.fma` and `Math.sqrt`, which are correctly rounded everywhere, so results stay deterministic.
