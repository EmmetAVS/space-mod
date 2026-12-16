# Powered flight: finite burns in `core`, identical for flight and prediction

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node CORE-06 (`docs/roadmap.md`, which alone records the node's status). The binding requirements are in the task spec `docs/tasks/CORE-06-initial-powered-flight.md` and the two contract documents it lists. Where this plan and the approved spec on `main` differ, the spec wins. The plan was drafted against the first version of the spec, before approval. The implementer records the contract revision here when work starts, obtained with:

    git log -1 --format=%H main -- docs/tasks/CORE-06-initial-powered-flight.md docs/tasks/001-orbital-simulator.md docs/decisions/CORE-02-coordinate-time-identity.md

Contract revision: `e7195fb403a9ed9791707de0786493ee0275b8d9` (recorded 2026-12-15 before candidate C2; the requester published CR-1 and CR-2 in that commit). Candidate C1 was based on the first approved revision, `4b0f179e16b3906a707d7f4f82d89746cd203493`.


## Purpose / Big Picture

Today `core` can say where a coasting craft will be, and nothing can say what happens when it fires its engine. After this change, code can describe a craft (dry mass, thrust, exhaust velocity), give it a starting orbit and propellant and a list of burns, and ask for its position, velocity and remaining propellant at any moment. That is what CTRL-01 will use to fly a craft from the pilot seat, what CORE-08 will use to plan manoeuvres and what TIME-04 will use to run planned burns under time warp.

The property that matters most to a player is that a plan does what it showed: the answer computed ahead of time for a planned burn is bit for bit the answer the server gets when it actually flies the burn tick by tick. It can be seen working by running `./gradlew :core:test`: among the new tests, one raises a low orbit with a 200-second burn and checks the result against a high-precision reference, and another flies the same burn as a tick loop and as a single prediction and asserts that the two results are equal with `==`.


## Progress

- [x] (2026-12-15 23:34Z) Planning: read the roadmap, CORE-02, CORE-01's contract and sources.
- [x] (2026-12-15 23:34Z) Planning: throwaway prototype of the integrator against an independent high-precision reference; results under Surprises & Discoveries.
- [x] (2026-12-15 23:36Z) Planning: task spec and this ExecPlan drafted and committed for approval.
- [ ] Requester approves the spec (`space-agent CORE-06 approve`). Nothing below starts before that.
- [x] (2026-12-15) M1: public types, argument checks, propellant bookkeeping, exhaustion time and coasting (`acc56ff`). The approval this list waited for is commit `4b0f179`.
- [x] (2026-12-15) M2: powered integration, accurate on the spec's reference cases A to F (`acc56ff`, same commit as M1).
- [x] (2026-12-15) M3: whole paths: bit-identity of flight and prediction, exhaustion mid-burn, operating-range flag, work limit, chained case, cost ceilings (`80de63f`).
- [x] (2026-12-15) M4: `docs/powered-flight.md`, full test run, candidate commit `CORE-06: candidate C1`.
- [x] (2026-12-15) Requester decided CR-1 and CR-2: both as proposed (see Change requests).
- [x] (2026-12-15) CR-1 and CR-2 written into the task spec (`9d9aa2e`) and published by the requester as contract revision `e7195fb`.
- [x] (2026-12-15) Both CRs marked approved, new contract revision recorded, validation rerun with no code changes (428 `core` tests, none failed or skipped; `:mod:build` passes), candidate C2 submitted.
- [x] (2026-12-15) C2 passed independent verification (R001 on `verify/CORE-06`, final). `main` then gained CORE-03's code in `core/`, which invalidates that evaluation under M2. Revalidated on the merged tree with no CORE-06 code changes (477 `core` and 49 `mod` tests, none failed or skipped) and submitted as candidate C3, which needs a new final evaluation.


## Surprises & Discoveries

- Observation: CORE-01's propagator fails on a radial state even when asked for zero seconds. A craft at rest relative to Earth is radial. An implementation that "coasts from the anchor to the first burn's start" unconditionally would therefore never let such a craft ignite, even when the burn starts at the anchor time.
  Evidence, from calling `KeplerPropagator` at commit 7796e57 with position (7e6, 0, 0), velocity (0, 0, 0), μ = 3.98600435507e14, duration 0.0:

        Failure[reason=UNSUPPORTED_RADIAL, message=initial state is purely radial (r x v = 0), ...]

- Observation: CORE-01 rejects μ = 0 with `INVALID_INPUT` ("mu must be > 0"). The free-space rocket-equation cases need μ = 0, so free-space coasting must be written here (it is `r + v·dt`).
  Evidence: same probe, μ = 0.0, duration 10.0.

- Observation: classical fourth-order Runge–Kutta (RK4) with a state-dependent step is enough, by a wide margin, for CORE-01-grade tolerances. No higher-order or adaptive-error method is needed.
  Evidence: a scratch Java integrator using the step rule in D3 (without its speed term, which these ten do not need) against 34-digit Python `decimal` RK4 with Richardson extrapolation, whose own error estimates were below 1e-9 m and 4e-11 m/s. "Worst limit used" is the larger of position error over its limit and velocity error over its limit, with the spec's limits.

        case                              steps   time    pos err    vel err    worst limit used
        free space, fixed, 120 s            262   0.4 ms  3.4e-8 m   1.9e-10    0.002 %
        LEO prograde, 200 s                 454   0.1 ms  4.9e-8 m   3.6e-10    0.004 %
        LEO low thrust, 6 h               25062   5.6 ms  3.6e-6 m   4.1e-9     0.04 %
        LEO, thrust turning 0.5 rad/s     32000  12.1 ms  9.8e-8 m   4.7e-10    0.005 %
        lunar braking, 500 s                471   0.1 ms  6.1e-8 m   5.2e-11    0.001 %
        1.65e6 m from Earth, 6 h         208355  24.7 ms  8.2e-6 m   7.8e-8     0.8 %
        mass ratio 100, 1979 s             3241   0.4 ms  2.9e-7 m   1.5e-9     0.015 %
        heliocentric, 6 h                    15   0.1 ms  1.0e-4 m   1.3e-10    0.06 %
        free space, 10 rad/s, 1000 rad    64000  13.3 ms  1.0e-9 m   1.1e-11    0.0001 %
        eccentric Earth orbit, 6 h        13403   2.6 ms  2.9e-6 m   8.7e-10    0.03 %

- Observation: the mass-change term of the step rule needs to be m/(512·ṁ). At m/(64·ṁ) the heliocentric case was off by 0.30 m (187 % of its limit) however small the gravity term's step was, because over 6 h at 1 AU the changing mass is the fastest thing happening.
  Evidence: the same prototype at m/(64·ṁ), η = 1/256: `sun  steps=2  pos err 2.99e-01 m (1.87e+00 of limit)`.

- Observation: a step sized only from the orbital time scale √(r³/μ) silently fails on a fast flyby of a light body, which is inside the spec's operating range. The craft crosses the whole encounter within one step. A second limit proportional to |r|/|v| fixes it and leaves the other cases unchanged. This is why reference case F is in the spec.
  Evidence: case F (μ = 1e9, closest approach 25 km at 90 km/s, 20 s burn), same prototype:

        without |r|/(256|v|):  steps=   1  pos err 2.04e+02 m  vel err 2.04e+01 m/s
        with    |r|/(256|v|):  steps=2190  pos err 1.43e-10 m  vel err 4.55e-12 m/s

- Observation: re-anchoring on rounded doubles at every tick is harmless.
  Evidence: the spec's chained case (600 s burn as 12,000 one-tick burns) on the prototype: position error 2.5e-8 m, velocity error 1.6e-10 m/s, propellant error 1.3e-9 kg, against limits of 0.01 m, 1e-4 m/s and 1e-6 kg.


- Observation: two approved requirements are jointly infeasible for extreme throttle ratios (R5.3 and R6's exhaustion time). Details and evidence are under Change requests, CR-1.
  Evidence: `PropellantTest.exhaustionIsExactRelativeToTheLastBoundary`, and the same case in exact rational arithmetic.

- Observation: the planned step rule had no limit for a craft at rest or nearly so, where the |r|/(256|v|) term is absent or huge. Far from a light body with strong thrust, the orbital time scale alone would allow one step to carry the craft past the body (at 1e7 m from μ = 1e9 it allows about 980 s, and 200 m/s² covers 9.6e7 m in that time). This was found by reading the rule, before any run; D8 closes it.

- Observation: with the constants of D3 plus D8, the hardest in-range cases tried use a small part of the R6 limits, so no constant needed tuning.
  Evidence: a scratch comparison against 28-digit Python `decimal` RK4 with Richardson extrapolation, in three dimensions, with the direction integrated as du/dt = Ω × u. Percentages are of the R6 limit. All rows reported `accuracyGuaranteed` true.

        case                                   position   velocity
        circular, 1.65e6 m from Earth, 6 h     0.28 %     2.6 %
        e = 0.9, periapsis 1.65e6 m, 6 h       5.1 %      5.4 %
        parabolic from periapsis 1.65e6 m, 6 h 1.6 %      0.10 %
        25 km from a mu = 1e9 body, turning    <0.001 %   <0.001 %
        mass ratio 99                          0.006 %    0.013 %
        9.5 rad/s for 100 s                    0.001 %    0.011 %
        lunar, slowly turning, 1400 s          <0.001 %   <0.001 %
        Sun at 1 AU, 6 h                       0.04 %     0.003 %
        mu = 2e20 at 2.6e10 m, 6 h             0.04 %     <0.001 %
        v_e = 100, mass ratio 50               <0.001 %   <0.001 %
        dry after 300 s, then coast to 6 h     0.002 %    <0.001 %
        from rest at 7e6 m, turning            0.002 %    0.10 %

## Decision Log

- Decision: D1. A trajectory is a pure function of (μ, propulsion, anchor, burns, t), evaluated interval by interval between burn boundaries, each interval starting from the doubles returned at its starting boundary.
  Rationale: this one definition gives all three "flight equals prediction" properties of the spec's R5 by construction. The alternative, a mutable simulator stepped by the game tick, makes the answer depend on the tick pattern, so a prediction could only ever match flight approximately, and time warp (TIME-04, "same result as without warp") would inherit the problem.
  Date/Author: 2026-12-15, planner.

- Decision: D2. Integration steps are laid out forwards from the start of the interval, each sized from the state at its own start. The query time and the interval's end never influence a step. The state at elapsed time τ is one extra, partial RK4 step from the last grid node strictly before τ, and that partial step is never fed back into the grid.
  Rationale: if steps were shortened or evened out to land on t or on the burn's end, asking a different question or cutting a burn later would change earlier answers in the last bits, breaking R5.1 and R5.2.
  Date/Author: 2026-12-15, planner.

- Decision: D3. Classical RK4 with step h = min of: √(|r|³/μ)/1024 and |r|/(256·|v|) when μ > 0 (the second only when v ≠ 0); 1/(64·|Ω|) when Ω ≠ 0; and m/(512·ṁ). Compensated (Kahan) summation of the state increments and of elapsed time. Mass is evaluated in closed form, m(τ) = m_b − ṁτ, not integrated; the turning direction is evaluated in closed form with Rodrigues' rotation formula and `StrictMath.sin`/`cos`.
  Rationale: measured above; simplest method that meets the contract with about 100× margin and tens of milliseconds at worst. The constants are internal and may be changed by the implementer with measurements; the spec fixes only the accuracy.
  Date/Author: 2026-12-15, planner.

- Decision: D4. After exhaustion inside a burn interval, coast with `KeplerPropagator` from the exhaustion state (linearly when μ = 0) instead of continuing RK4 with zero thrust.
  Rationale: an open-ended burn that ran dry may be asked about months later. Integrating that would hit any work limit; the analytic coast is O(1).
  Date/Author: 2026-12-15, planner.

- Decision: D5. The work limit is a fixed number of grid steps per interval, counted from the interval's start, with a default around 5 million.
  Rationale: whether a query returns `WORK_LIMIT` must not depend on what happens to be cached (R5.1), and a budget shared across intervals would change when a path is re-anchored (R5.3). About 5 million steps is under a second on the development machine and 20 times the most expensive in-range case measured.
  Date/Author: 2026-12-15, planner.

- Decision: D6. Thrust direction is an initial unit vector plus a constant angular velocity; the core takes no quaternion and offers no prograde hold.
  Rationale: it is exactly what CORE-02 §7 produces for a craft-fixed thrust axis under commanded rotation, which is all CTRL-01 needs. Orbit-relative steering has no consumer until CORE-08 and can be added then. This is externally visible, so it is stated in the spec; recorded here for the reason.
  Date/Author: 2026-12-15, planner.

- Decision: D7. V1 with an ordinary independent suite, no held-out set; development tests check against the spec's reference table and closed forms, with no new Python tooling in the repository.
  Rationale: the roadmap recommends V1. The high-precision reference was needed once to produce six rows of numbers and to choose tolerances; keeping a generator would be maintenance without a consumer, and the verifier writes its own reference anyway.
  Date/Author: 2026-12-15, planner.


- Decision: D8. When μ > 0 the step is additionally at most √(|r|/(128·a)), with a the thrust acceleration at the step's start: the time in which thrust alone carries the craft 1/256 of its distance to the body.
  Rationale: see Surprises & Discoveries; the speed term of D3 does nothing for a craft starting from rest.
  Date/Author: 2026-12-15, implementer.

- Decision: D9. Propellant during a burn is `fma(-rate, seconds, p_b)`, clamped to +0.0, in one class (`MassFlow`) used by `at`, the integrator's mass and `propellantExhaustedAt`. A tank below 2⁻⁵⁰⁰ kg is computed scaled by 2⁶⁰⁰.
  Rationale: one function makes `at(T) == 0` and `at(T − 1) > 0` true by construction, and fma makes it non-increasing in time. The scaling is for accepted inputs whose mass flow underflows a double, where R6's exhaustion time would otherwise be missed entirely.
  Date/Author: 2026-12-15, implementer.

- Decision: D10. `accuracyGuaranteed` compares running extremes (nearest and farthest distance, highest speed over grid nodes up to the query, plus the returned state) with the exact bounds, without the 1 % margin. For a coast after mid-interval exhaustion it uses CORE-01's `minimumDistanceInSpan` and the vis-viva speed there.
  Rationale: R7 requires true with the margin and false beyond it at the end points, so comparing with the bound itself satisfies both. Including interior nodes reports false for a close flyby in the middle of a burn, which R7 would permit to be true but where accuracy is not established.
  Date/Author: 2026-12-15, implementer.

- Decision: D11. A powered state whose position is exactly zero when μ > 0 is a `NUMERICAL_FAILURE`.
  Rationale: gravity is undefined there, and R5.3 requires every successful boundary state to be usable as the anchor of a new path, which the constructor would refuse.
  Date/Author: 2026-12-15, implementer.


## Change requests


### CR-1 (approved): measure the exhaustion time from the last boundary, not from the anchor


Affected: task spec R6, "Exhaustion time", third bullet, which reads: "`T` is within `1 µs + 1e-12 · (T − anchor.time)` of the exact exhaustion instant under R2".

Problem. Read as the exact solution of R2 from the anchor, this cannot hold together with R4 and R5.3 for all accepted inputs. R4 starts each interval from the propellant that `at` returned for its boundary, which is a double, and R5.3 requires a path re-anchored on that double to report bit-identical propellant, and hence the same `T`. The rounding at the boundary is up to half an ulp of the propellant there, and a later burn with a very small mass flow turns it into an arbitrarily large time.

Evidence. Take μ = 0, `Propulsion(1000, 1000, 1000)` (so the mass flow in kg/s equals the throttle), an anchor at time 0 with 15000 kg, and three touching burns: `[0, 1)` at throttle 0.1, `[1, 14999999900)` at throttle 1, and `[14999999900, Long.MAX_VALUE)` at throttle 1e-9. In exact rational arithmetic on these doubles, with `at(1)` rounded to nearest (the best possible):

    exact T from the anchor                 115899999900.000 µs
    exact T from the doubles at(1) returns  115899999138.551 µs
    difference                                        761.449 µs
    R6 tolerance                                        1.116 µs

A path anchored at `at(1)` must, by R6, report a T within 1.116 µs of the second value and, by R5.3, the same T as the original path, which by R6 must be within 1.116 µs of the first. No implementation can do both. `PropellantTest.exhaustionIsExactRelativeToTheLastBoundary` reproduces it through the public API. At ordinary throttles the effect is far below a microsecond.

Proposed wording for the bullet: "`T` is within `1 µs + 1e-12 · (T − anchor.time)` of the exact exhaustion instant under R2 starting from the propellant at `b`, where `b` is the last boundary before `T`." This matches the per-interval reference that the rest of R6 already uses.

Dependent work: only this bullet, for paths with more than one interval before `T`. The implementation does what R4 and R5.3 force, which is what the proposed wording describes, so approval as proposed needs no code change.

Requester decision (2026-12-15, in the implementer session after candidate C1): approved as proposed. The request put to the requester was "Do you approve CR-1 and CR-2 as proposed?", with measuring from the last boundary recommended for this one; the reply was "go with you rrecommendations, but make sure to note them properly." In force since the spec was published in `e7195fb`.


### CR-2 (approved): except unrepresentable free-space coasts from R7's no-failure promise


Affected: task spec R7, "Inside the supported range with the 1 % margin, `at(t)` never returns `WORK_LIMIT` or `NUMERICAL_FAILURE`."

Problem. For a coast interval with μ = 0, R7's only range condition is `t − b ≤ 30 days`; speed and distance are unbounded. Such a coast can be inside the range while its exact position exceeds `Double.MAX_VALUE`, and R1 forbids a `Success` containing an infinity.

Evidence. With μ = 0, an anchor at the origin with velocity (1e306, 0, 0) m/s, no burns and `at(2000000000000)` (23 days), the exact x is 2e312 m. `CoastingTest.unrepresentableFreeSpaceCoastIsANumericalFailure` asserts the `NUMERICAL_FAILURE` the implementation returns.

Proposed wording: append "except a coast with μ = 0 whose position is not representable as a finite double" to that sentence. (Bounding μ = 0 coasts to `|r_b| ≤ 1e12` m and `|v_b| ≤ 1e5` m/s would also do, but would change when the flag is true.)

Dependent work: none beyond that sentence. Approval as proposed needs no code change.

Requester decision (2026-12-15, same exchange as CR-1): approved as proposed, that is, the exception for unrepresentable positions and not the alternative bounds on μ = 0 coasts. In force since the spec was published in `e7195fb`.


### Handoff to the planning session


Completed: the text below was applied in `9d9aa2e` and published in `e7195fb`. It is kept as the record of what was handed over.

The requester has approved CR-1 and CR-2 as proposed. What remains for `space-agent CORE-06 planner` is to apply the following to `docs/tasks/CORE-06-initial-powered-flight.md` on this branch, change nothing else in the contract, commit and stop for the requester to publish it. No decision is left open.

In R6, "Exhaustion time", replace the third bullet

    - `T` is within `1 µs + 1e-12 · (T − anchor.time)` of the exact exhaustion instant under R2;

with

    - `T` is within `1 µs + 1e-12 · (T − anchor.time)` of the exact exhaustion instant under R2 starting from the propellant at `b`, where `b` is the last boundary before `T`;

In R7, replace the sentence

    Inside the supported range with the 1 % margin, `at(t)` never returns `WORK_LIMIT` or `NUMERICAL_FAILURE`.

with

    Inside the supported range with the 1 % margin, `at(t)` never returns `WORK_LIMIT` or `NUMERICAL_FAILURE`, except a coast with μ = 0 whose position is not representable as a finite double.

Append to the spec's "Change history" table (with the date of the edit, if later):

    | 2026-12-15 | CR-1: R6 "Exhaustion time", third bullet, measures the exact exhaustion instant from the propellant at the last boundary before `T`, not from the anchor. Approved by the requester as proposed. | Measured from the anchor it is jointly infeasible with R4 and R5.3, which round propellant to a double at every boundary. Evidence in the ExecPlan, CR-1. |
    | 2026-12-15 | CR-2: R7 excepts a coast with μ = 0 whose position is not representable as a finite double from the promise of no `NUMERICAL_FAILURE`. Approved by the requester as proposed. | Such a coast is inside the range at any speed, and R1 forbids returning an infinity. Evidence in the ExecPlan, CR-2. |

The two CR headings above keep their proposed marker until the spec is published on `main`: `accept` looks for that marker, and removing it earlier would allow C1 to be accepted against the old wording. The next implementer session changes them to approved.


## Outcomes & Retrospective

All four milestones were completed in one implementation session at the advanced tier, with no escalation. The purpose is met: `./gradlew :core:test` shows a 200 s burn matching the high-precision reference and a tick-by-tick flight equal to a one-shot prediction bit for bit. The planned design (D1 to D5) held as written; the only change to the numerics was one extra step-size limit (D8). The work also found two places where the approved text promises more than any implementation can deliver, raised as CR-1 and CR-2. The requester approved both as proposed and published them in `e7195fb`; neither needed a code change. What remains is the independent evaluation and the requester's acceptance.


## Context and Orientation

The repository is a Gradle multi-project with two projects. `core/` is plain Java 21 with no Minecraft code; a build check (`gradle/core-boundary.gradle.kts`, run by every compile and by `:core:check`) fails if it mentions game packages. `mod/` is the NeoForge mod and embeds `core`. This node touches only `core/` and `docs/`. `core` compiles with `-Xlint:all -Werror`, so any compiler warning is a build failure.

The existing code this work builds on is all in `core/src/main/java/spacemod/orbit/`. `Vector3` is an immutable record of three doubles with `plus`, `minus`, `scale`, `dot`, `cross`, `norm`, `isFinite` and a constant `ZERO`. `StateVector` is a record of a position and a velocity (both `Vector3`), in metres and m/s, relative to the central body. `KeplerPropagator` moves a `StateVector` under the gravity of a point mass by a duration in seconds: `propagate(state, mu, seconds)` returns a `PropagationResult`, which is either `PropagationResult.Success` with a `state()` and `diagnostics()`, or `PropagationResult.Failure` with a `reason()` (an enum `FailureReason`) and no state. Its cost does not depend on the duration and its output is bit-identical for identical inputs. `diagnostics().accuracyGuaranteed()` says whether the call was inside its supported range. `docs/orbit-engine.md` describes it in full. It must not be modified by this node.

Terms used below. μ (mu) is the body's gravitational parameter, G times its mass, in m³/s². Universe time is a `long` count of microseconds; to get a duration in seconds, subtract the two integers first and then divide by `1e6`. Propellant is the burnable mass in kg; dry mass is everything else. Exhaust velocity v_e (m/s) sets how much thrust each kg/s of propellant buys: the mass flow is ṁ = throttle·F/v_e, where F is maximum thrust in newtons. The rocket equation is the closed-form result that, without gravity, burning from mass m₀ to m changes speed by v_e·ln(m₀/m). Exhaustion is the instant propellant reaches zero. RK4 is the textbook four-stage Runge–Kutta method for integrating an ordinary differential equation over one step h. "Bit-identical" means equal as raw doubles, not equal within a tolerance. An anchor is a known time, state and propellant from which later states are computed. A boundary is the anchor time or any burn's start or end; an interval is the time between consecutive boundaries (or after the last one).

The physics, for one burn: position r and velocity v obey dr/dt = v and dv/dt = −μr/|r|³ + (throttle·F/m(t))·u(t), with m(t) = dry mass + propellant(t) falling linearly at ṁ, and u(t) the burn's direction rotated by |Ω|·(seconds since the burn started) about Ω. When propellant runs out, thrust stops.


## Plan of Work

All production code goes in the new package directory `core/src/main/java/spacemod/flight/` and all development tests in `core/src/test/java/spacemod/flight/`. The public surface is exactly the spec's R1 and is repeated under Interfaces and Dependencies. Internal structure is the implementer's to change; the shape suggested here is one package-private class per concern.

### Milestone 1: types, propellant and coasting

At the end of this milestone a `FlightPath` with no thrusting integration yet answers every question that does not need integration: argument validation, the anchor itself, propellant at any time, `propellantExhaustedAt()`, coasting before, between and after burns, and `thrusting`.

Write the records `Propulsion`, `FlightState` and `Burn` with compact constructors that enforce the exception table in the spec's R1, the `FlightResult` sealed interface and the `FlightFailure` enum. In `FlightPath`, copy the burn list and build the list of intervals once. Propellant during a burn interval starting at boundary b with propellant p_b is p_b − ṁ·τ, clamped to exactly 0 at and after τ* = p_b/ṁ; compute it in one helper used both by `at` and by `propellantExhaustedAt`, because R6 requires the two to agree to the microsecond (`at(T).propellant == 0` and `at(T−1).propellant > 0`). `propellantExhaustedAt` can walk the intervals to find the one in which propellant reaches zero and then binary-search integer microseconds with that same helper. It never integrates and so never fails.

Coasting for μ > 0 is one `KeplerPropagator` call from the interval's starting state over `(t − b) / 1e6`. Two details are load-bearing. When t equals b, return the starting state without calling the propagator (see the first entry under Surprises & Discoveries). And always propagate from the interval's starting boundary, never from a previous query's answer, or bit-identity with R4 is lost. Map a propagator `Failure` to `FlightResult.Failure(COAST_FAILED, …)` with the CORE-01 reason's `name()` in the message.

Tests: one test per row of the exception table; anchor returned bit for bit including a craft at rest; coasting equal with `==` to a direct `KeplerPropagator` call; μ = 0 coasting; propellant monotone and constant outside burns; exhaustion time for case B (240 s), for an anchor already empty, and for burns too short to exhaust.

### Milestone 2: powered integration

At the end of this milestone a single burn interval integrates correctly and the spec's reference cases A, C, D, E and F pass.

Add a package-private integrator constructed from μ, propulsion, the burn, and the starting state and propellant, with one operation: the state at elapsed seconds τ ≥ 0, or a failure. It holds a cursor: the latest grid node reached (elapsed time, six state components, their compensation terms, step count). To answer τ, if τ is at or before the cursor's time, reset the cursor to the interval start; then advance by whole grid steps of size h(node) (rule D3) while node time + h < τ; then compute one partial RK4 step of size τ − node time and return node state plus increment without storing it. Because the grid depends only on the starting data, resetting or not resetting gives the same bits. Ascending queries, the common case, cost one partial step each plus the grid steps crossed.

The arithmetic that produces a returned value must be the same whether the cursor was reused or rebuilt; in particular apply the compensation term in the partial step in one fixed way. Count grid steps from the interval start and return `WORK_LIMIT` when the count would exceed the limit (D5). Return `NUMERICAL_FAILURE` if the step size is not a positive finite number, if adding it does not advance the time, or if a state component becomes non-finite.

Tests: reference cases A, C, D, E and F from the spec, each within the R6 limits (case D has throttle 0.5); free-space burns at a few mass ratios against the closed forms Δv = v_e·ln(m₀/m) and Δx = v₀τ + v_e·(τ − (m/ṁ)·ln(m₀/m)). Copy the input values and expected values from the spec's table.

### Milestone 3: whole paths

At the end of this milestone `FlightPath` is complete.

Join the pieces: to evaluate at t, find the interval containing t, obtain the state at its starting boundary (the end of the previous interval, computed once and remembered together with any failure), and evaluate within the interval. A time equal to a boundary belongs to the interval that ends there for the purpose of position, velocity and propellant, and to the burn that starts there for `thrusting`. In a burn interval, integrate up to min(τ, τ*); if τ > τ*, coast from the integrator's state at τ* for τ − τ* seconds (D4). Make `at` safe for concurrent callers; `synchronized` is sufficient.

Implement `accuracyGuaranteed` as the conjunction over intervals described in the spec's R7. Input and duration conditions are exact comparisons. The state conditions (distance, orbital time scale, speed, acceleration) can be tracked as running extremes over the grid nodes up to the queried time plus the returned state itself; keep the answer for t independent of nodes beyond t, or R5.2 breaks for this flag.

Tests: case B; a LEO burn that runs dry part-way, against an integration of the same case with a much finer step plus a `KeplerPropagator` coast; each clause of R5 on a path with two burns, a coast between them and an exhaustion in the second (ascending ticks against a single query, shuffled queries, a path with an extra later burn, an open-ended burn against the same burn cut short, re-anchoring at every boundary, two threads); ignition from rest; `COAST_FAILED` from a radial coast and its persistence to later times; flag true well inside the range, false for a 7-hour burn and for `v_e = 50`; a burn aimed at the centre of the body ends in a `Failure` or a finite unguaranteed `Success`; the spec's chained case; the two R8 timings (mark them `@Tag("slow")` only if they would noticeably lengthen `:core:test`, and then run `:core:slowTest` for the candidate).

### Milestone 4: documentation and candidate

Write `docs/powered-flight.md` in the style of `docs/orbit-engine.md` but much shorter: what the package does, a ten-line usage example (build a path, ask for a state, re-anchor when a burn ends), the method, the supported range, and the limitations. In particular tell FLY-01, CTRL-01 and PERSIST-01 the one rule that is easy to get wrong: to get the same bits after a restart, save the state at a boundary together with the burns that follow it; do not save a mid-burn state and resume from that. Link it from the node's artifacts if the launcher has not. Run the full validation below, update this plan, and commit `CORE-06: candidate C1` with the contract revision, commands and results, significant decisions and limitations in the message.


## Concrete Steps

All commands run from the node worktree, `/Users/aarush/dev/space-mod/.claude/worktrees/CORE-06-initial-powered-flight`. On the development machine, in the agent sandbox, `java` is not found on the default path; the JDK is at the location below, so export it first in each shell:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home

While working on a milestone:

    ./gradlew :core:test --tests 'spacemod.flight.*'

Expected: `BUILD SUCCESSFUL`. A compiler warning fails the build because of `-Werror`.

Before committing a milestone:

    ./gradlew :core:check

Expected: `BUILD SUCCESSFUL`, which includes all `core` tests (CORE-01's, BODY-01's and PLAT-03's must be unaffected) and the game-code boundary check.

Before the candidate, additionally:

    ./gradlew :mod:build
    git diff --stat main -- core/src/main/java/spacemod/orbit

Expected: the mod still builds with the enlarged `core`, and the second command prints nothing (CORE-01's code is untouched).

Commit at the end of each milestone with a message like `CORE-06: powered integration of a single burn (M2)`.


## Validation and Acceptance

The work is complete when `./gradlew :core:check` passes and the new tests demonstrate, at minimum: the six reference cases A to F of the task spec within its R6 limits; equality with `==` between a tick-by-tick flight and a one-shot prediction of the same burns; a craft at rest igniting at its anchor time; a burn running dry part-way and coasting on; and the R8 cost ceilings.

A concrete scenario a reviewer can read off the tests: a craft of 20 t (15 t of it propellant) in orbit at (6771000, 0, 0) m moving at (0, 7672.6, 0) m/s fires 200 kN prograde for 200 s about Earth. It must finish at (6598277.179, 1778151.511, 0) m moving at (−1713.120, 10475.075, 0) m/s, to within a centimetre and 10 µm/s. That is reference case C.

Passing development tests is the implementer's evidence only. Acceptance also needs a passing final report from the independent verifier (level V1); the implementer does not read or write its suite, and reads its reports with `git show verify/CORE-06:docs/verification/CORE-06/R<nnn>.md`.

If a requirement in the approved spec turns out to be wrong or infeasible, record `CR-<n> (proposed)` in this plan with evidence and stop the dependent work. Changing D2 to D5 or any other internal choice needs no change request, only a Decision Log entry.


## Idempotence and Recovery

Every step is additive (a new package, new tests, one new document) and every command can be re-run. Nothing touches saved worlds, existing public APIs or the mod's behaviour. If a session is interrupted, the Progress section and the milestone commits say where to resume.


## Artifacts and Notes

The planning prototype and its Python reference were scratch files and are deliberately not in the repository. To re-derive a reference value independently, integrate the equations in Context and Orientation in Python's `decimal` at 34 digits with fixed-step RK4 at N and 2N steps and combine as (16·y₂N − y_N)/15, integrating the direction as du/dt = Ω × u so no trigonometry is needed; the difference |y₂N − y_N|/15 bounds the error. With N from 8,000 to 900,000 depending on the case, each of the prototype's cases took between 1 s and about a minute. On reference case A this reproduces the closed-form rocket equation to all printed digits.


## Interfaces and Dependencies

No new libraries. At the end of Milestone 3 the following exist in `core/src/main/java/spacemod/flight/`, with the semantics of the task spec:

    public record Propulsion(double dryMass, double maxThrust, double exhaustVelocity)

    public record FlightState(long time, StateVector state, double propellant)

    public record Burn(long start, long end, double throttle,
                       Vector3 direction, Vector3 angularVelocity)

    public final class FlightPath {
        public FlightPath(double mu, Propulsion propulsion, FlightState anchor, List<Burn> burns)
        public FlightResult at(long time)
        public OptionalLong propellantExhaustedAt()
    }

    public sealed interface FlightResult {
        record Success(FlightState state, boolean thrusting, boolean accuracyGuaranteed)
            implements FlightResult
        record Failure(FlightFailure reason, String message) implements FlightResult
    }

    public enum FlightFailure { COAST_FAILED, WORK_LIMIT, NUMERICAL_FAILURE }

`StateVector`, `Vector3`, `KeplerPropagator` and `PropagationResult` come from `spacemod.orbit` unchanged.

---

Revision note (2026-12-15): first draft, written by the planning session together with the first version of the task spec.

Revision note (2026-12-15, implementer): recorded the contract revision, progress, implementation discoveries and measurements, decisions D8 to D11, outcomes, and change requests CR-1 and CR-2. The Plan of Work is left as planned; where it differs (D8), the Decision Log holds.

Revision note (2026-12-15, implementer): marked CR-1 and CR-2 approved and recorded contract revision `e7195fb` for candidate C2.
