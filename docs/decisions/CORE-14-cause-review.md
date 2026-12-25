# CORE-14: Cause review of the second change request (2026-12-25)

Roadmap node: **CORE-14**, in [the roadmap](../roadmap.md). [Verification policy §2](../verification/README.md#2-authority-and-requirement-changes) requires this review before a second change request on the same requirement can go ahead. CR-1 is in the [task spec](../tasks/CORE-14-long-duration-coasting.md#change-requests). CR-2 is proposed in the ExecPlan on the node branch, read here at `72146fd`. This record recommends; the requester decides.

## What the two requests change

The requirement changed twice is CORE-06 R6, as CORE-14 replaces it: the accuracy of a burn interval in which the tank runs dry, after the instant `T` of exhaustion.

| | Change |
| --- | --- |
| CR-1 (approved) | The interval's range conditions stop at `T`, where a new coast starts. R6, measured from the start of the interval, applies after `T` only up to 6 h. |
| CR-2 (proposed) | That last clause also requires a time scale at `\|r\|` of at least 100 s. |

## Cause

**CR-1 applied R6's tighter limits to instants they had not covered, and did not carry over R2's exemption for short time scales.**

- Before CR-1 (contract `b0e576f`), CORE-06 R6 held after `T` with wider limits: `1 m` and `1e-3 m/s`, plus relative terms. CORE-14 did not replace them.
- CR-1 (contract `53a399b`) added "R6, the limits for `t` after an exhaustion inside the interval" to `## Supersedes`, so the table limits (`0.01 m`, `1e-5 m/s`) now apply there. The velocity limit is 100 times tighter.
- CR-1 also made the guarantee flag depend on the coast's starting state alone. The ExecPlan reports 12 dives within 6 h whose flag changed from false to true, so R6 now applies to them.
- CR-1's entry says that nothing promised before is weakened. That is true, but it does not say that something was added. Its change history row does not mention the tighter limits.

The underlying difficulty is older: R6 measures from the start of the burn interval, so it includes every rounding up to `T`, and a close pass by the centre magnifies them.

**Why it was not caught.** CR-1 was written to settle a question about long intervals. Its new limits within 6 h were not sampled on paths that pass near the centre before it was approved.

## Checked

`core` sources at candidate C3 (`24a5a56`), compiled in a scratch directory with Java 21, on the ExecPlan's case.

| | Result |
| --- | --- |
| `T` | 274,498,470, as stated |
| At `t` = 1,062,042,860 | flag true, 6.62 km from the centre, time scale 0.027 s |
| R6 velocity limit there | 1.03e-5 m/s with the table; 1.0e-3 m/s with the wider limits |
| Largest change in velocity at `t` from raising one component of the state at `T` by one ulp | 1.3e-6 m/s, 13 % of the table limit |

So a few units of rounding at `T` are enough to use up the table limit. Not reproduced: the stated 1.7e-4 m/s against a finer integrator, and the sweep of 1,500 burns, whose figures below are the planner's.

## The fix at the source

- **Restore the wider limits after `T`.** By the planner's ratios (24 times the table velocity limit at time scales of 1 to 10 s, 1.4e7 times under 1 s) they would cover most of the region but not all of it. An exemption would still be needed.
- **Make the coast or the burn more precise.** The state handed to the coast at `T` is in `double`s (R5), so no change to the code removes the magnification.
- **Exempt short time scales (CR-2).** R2 already does this for every coast. It changes no code.

## Recommendation

**Approve CR-2.** The requirement cannot be met near the centre, and the exemption matches R2. Where it still applies (100 s or more), the planner's worst case uses 0.06 of the table velocity limit and 0.03 of the position limit, so the tighter limits from CR-1 can stay.

- **Rejected: withhold the flag from such coasts.** It would make the flag depend on more than the saved state (R3) and differ between `FlightPath` and `Coast` (R5).
- **Rejected: keep the requirement and change the code.** See above.

When writing CR-2 into the spec, say in its Change history row that R6's table limits after `T` date from CR-1.

## Consequences

- CORE-14 needs a candidate on the new contract revision and verification of it.
- For the Sun, Earth and Moon the exempt instants are deep inside the body. **This does not hold for very dense bodies.** At one solar mass, a time scale of 100 s is about 110,000 km from the centre, far outside a white dwarf or neutron star. CORE-14 excludes interstellar travel. STAR-01's design must revisit this exemption, and R2's, if it adds such bodies.
- In the game, one burn lasts one tick (50 ms), so neither request changes what a player sees today. Features that pass long burns to `FlightPath` would be the first to meet them.
