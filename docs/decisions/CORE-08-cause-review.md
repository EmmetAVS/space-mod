# CORE-08: Cause review of the second change request on R4 (2026-12-29)

Roadmap node: **CORE-08**, in [the roadmap](../roadmap.md). [Verification policy §2](../verification/README.md#2-authority-and-requirement-changes) requires this review before a second change request on the same requirement can go ahead. CR-1 is in the [task spec](../tasks/CORE-08-manoeuvre-planning.md#change-requests). CR-4 is proposed in the ExecPlan on the node branch, read here at candidate C6 (`ed0e04c`). This record recommends; the requester decides.

## What the two requests change

The requirement changed twice is R4, the range in which a plan must succeed. (CR-3 changed R2.)

| | Change |
| --- | --- |
| CR-1 (approved) | R4 no longer promises `accuracyGuaranteed` faster than 99 km/s or beyond 9.9e11 m from the body. |
| CR-4 (proposed) | R4 gains a condition: arrival sensitivity at most 100 m for each node after the first. It is how far the intended position at the node moves if the speed just after the previous node is multiplied by `1 + 2⁻⁵³`, about one step of a `double`. |

## Cause

**R4 promised success over ranges that were not checked against the limits of the contracts CORE-08 builds on.** CR-1 met the limit of CORE-06 R7's flag; CR-4 meets the resolution of CORE-06's state.

- A coast after a burn starts from a state held in `double`s (CORE-06 R4, `FlightState`), and CORE-06 R5.3 requires a path re-anchored from those doubles to agree bit for bit.
- On a very elongated path, one step of that state moves the arrival at the next periapsis by about `6 · 2⁻⁵³ · v · P · a / r_p`, which grows about as the period `P` to the power 5/3. A burn of milliseconds at the next node cannot move the craft, so the burn before it must round to a state that arrives within R3's 0.1 m. Which way it rounds can only be tried.
- R4 counts a coast in periods (at most 40), and a period has no bound. The spec gives "the ranges sampled" as the basis. The samples did not reach long, very elongated paths.

Not every failure came from this. R004's F7 to F9 and earlier failures were defects of CORE-08's own fitter, fixed within R4 as approved. An earlier CR-2 and the first form of CR-4 (a limit of 100 years per coast) rested on incomplete diagnoses.

## Checked

An independent 50-digit propagator in Python, on the doubles of the inputs. No JDK was available to this session, so the candidate was not run.

| Case | Longest coast | Arrival sensitivity | Under CR-4's 100 m |
| --- | --- | --- | --- |
| ExecPlan's example (`NO_BURN_FOUND`) | 10,000 years | 7,100 km | outside |
| R004 F7 (R3) | 32 years, 39 periods | at most 37 m | inside |
| R004 F8 (propellant) | 43 years | 175 m | **outside** |
| R004 F9 (`NO_BURN_FOUND`) | 91 years | 677 m | **outside** |

- The mechanism and its size agree with the ExecPlan.
- The candidate messages report F8 and F9 as fixed. **CR-4 would no longer require that.** A later candidate could break them again and still pass.
- Not reproduced: C6's sweeps (no failure below 100 m in 83,699 plans; 10 of 1,220 chains fail between 100 m and 1 km) and the search that ends 89 m off after 2,000,000 tries. The programs were not committed, and R004 evaluated C4, not C5 or C6.

## The fix at the source

- **Carry more than a `double` from a burn into the coast after it.** This changes CORE-06 R4 and R5.3, `FlightState`, the saved form (PERSIST-01) and CORE-14, all `done`, and the burn integration would have to be as fine. It is the only change that removes the limit.
- **Search harder.** It buys a little: each try is one draw of the rounding, the spread grows without bound, and R10 limits the tries. It might move the threshold towards 1 km, if the undiagnosed chain failures there are diagnosed.
- **Exempt what the state cannot resolve (CR-4).** It changes no code. R2 and R3 still hold outside the range, so a plan is accurate or is refused.

## Recommendation

**Approve CR-4 as proposed, at 100 m.** R4 as approved cannot be met with the present state. Arrival sensitivity follows the cause, which a limit in years or periods does not, and the verifier can compute it from the contract. 100 m is the level below which no failure was seen. Ordinary flights are far inside it: about 0.09 m to Neptune and 3 m once round an orbit like Halley's comet. The cost is that decades-long dives close to the Sun, F8 and F9 among them, are no longer required to succeed.

- **Rejected: a threshold of 1 km**, which would keep F8 and F9 required. C6 does not meet it, and the failures between 100 m and 1 km are not diagnosed.
- **Rejected: fix the state now.** It reopens four accepted contracts for flights that no roadmap node plans.
- **Rejected: a limit on the length of a coast.** C4 failed at 10 years on one path while ordinary paths far longer are unaffected.
- **Rejected: relax R3.** A `Success` must remain accurate.

When writing CR-4 into the spec, state in its `## Change requests` entry that F8 and F9 fall outside the new range.

## Consequences

- CORE-08 needs the new contract revision, a new candidate and verification of it. C6 is already stale, since `main` has since changed a contract document (CORE-14's spec).
- The verifier's next suite should require success up to 100 m, include long elongated chains, and drop the near-limit rounding exemption that R004 found too lenient.
- No detailed node plans coasts beyond the limit. CORE-15 is far inside it.
- STAR-01's design, which decides how deep-space positions are stored, should revisit the `double` state and this exemption. So should any work that makes the state types a public interface for other mods, or needs exact arrival beyond the limit.
