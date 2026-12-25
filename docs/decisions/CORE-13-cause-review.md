# CORE-13: Cause review of the second change request (2026-12-23)

Roadmap node: **CORE-13**, in [the roadmap](../roadmap.md). [Verification policy §2](../verification/README.md#2-authority-and-requirement-changes) requires this review before a second change request on the same requirement can go ahead. CR-1 is in the [task spec](../tasks/CORE-13-propagator-audit-fixes.md#change-requests). CR-2 is in the spec and ExecPlan on the node branch, reviewed here at `ec28932`. This record recommends; the requester decides.

## What the two requests change

| | Requirement | Change |
| --- | --- | --- |
| CR-1 | CORE-11 R4 (bits of results ending at 0.3 of the starting distance or more) and R5.5 (the same for hop coasts) | Keep earlier bits only for ellipses about the Sun, Earth and Moon that stay at least half a radius out, up to 30 days, and for the Earth's and Moon's states. |
| CR-2 | CORE-13 R3, first bullet, and its replacement of CORE-11 R5.5 | Narrow that to eccentricity at most 0.59. The catalog's Earth and Moon and the failure reasons stay as they are. |

The requirement changed twice is CORE-11 R5.5: earlier results must not move.

## Cause

**Both requests have one cause: a contract fixed the output of an earlier build, bit for bit, on inputs where that output had not been shown to be correct.** CORE-11 froze results ending at 0.3 of the starting distance or more, and some of them miss CORE-01's accuracy limit (CR-1). CORE-13 kept the freeze for every catalog ellipse, and some of them break CORE-11's smoothness bound (CR-2). The policy now allows bit equality only between callers of one shared function ("What specs state"). Both freezes compare with an earlier version, which is not that.

**The defect behind CR-2** is in `KeplerPropagator.propagate` (CORE-01, changed by CORE-11). After restarting from periapsis it times the end of the span from the passage nearest the *start*. For a start near apoapsis that can be the passage a whole period before the end, and the rounding of the time then alternates between neighbouring microseconds.

**Why it was not caught.** CORE-11's constant of 2048 came from samples, and it was accepted on a measured worst of 1,635. CR-2's evidence is that those samples did not start at apoapsis. CORE-11 R3 is therefore not met on `main`, although CORE-11 is done.

## Checked independently

`core` built from `main` (`1b042cd`), from candidate C1 (`d14c142`), and from C1 with CR-2's lines added, in scratch copies. The measure is CORE-11 R3 S1, whose limit is 2048.

| Check | `main` and C1 | With the correction |
| --- | --- | --- |
| Spec's Earth case, at the stated instant | 20,751 | 1 |
| Spec's Sun case, worst within 1,000 µs of the stated instant (2 at the instant itself) | 10,324 | 2 |

The ExecPlan samples only periapses between half a radius and one radius, which are inside the body. To see whether the fault matters in play, 20,000 ellipses per body and row started at apoapsis, 20 to 80 radii out, and were measured within 20 µs of periapsis. Orbits whose half period exceeds 30 days were skipped. Each cell is the number over the limit and the worst reading, on `main` (C1 is identical).

| Periapsis, in body radii | Earth | Sun | Moon |
| --- | --- | --- | --- |
| 0.5 to 1.0 | 5,481; 20,758 | 10,672; 10,319 | 7,341; 16,166 |
| 1.0 to 1.5 | 3,720; 7,317 | 11,825; 5,549 | 7,247; 5,698 |
| 1.5 to 3.0 | 2,157; 3,970 | 367; 3,011 | 2,271; 3,092 |
| 3.0 to 10.0 | 0; 1,390 | 0; 1,052 | 0; 1,083 |

With the correction, no orbit in any cell was over the limit, and the worst was 197.

So **the fault reaches orbits that never touch the body**, such as very elongated orbits that pass within one or two radii of the surface. CORE-07 relies on the constant 2048 and caps its `error` at 4096, and several of these readings exceed both. It may then miss or misreport an event on such a path. That is an inference; no event search was run.

Not checked here: the unchanged bits CR-2 claims for the Earth, the Moon and ellipses up to 0.59, the accuracy sweeps, and cost. The bound of 0.59 does follow for the first restart trigger, since `(1 − e)/(1 + e)` is 0.258 there, above 0.25. The second trigger's figures (23 and 29 against 64) are the ExecPlan's.

## Recommendation

**Approve CR-2.** It fixes the fault where it is, in the propagator, and releases only the bits the correction has to move. No later node inherits a looser limit or a special case.

- **Rejected: keep the bits and record an exception to CORE-11 R3.** It would leave CORE-07 and every later event consumer with a fault that a few lines remove.
- **Rejected: a new node, or reopening CORE-11.** CORE-13 already changes this function and reruns CORE-01's suite and held-out set.

## Consequences

- CORE-13 needs candidate C2 and verification of it against the revised R3. The suite frozen before CR-2 has to be checked against the new contract.
- CORE-14 inherits what is still frozen. If it changes those bits, its spec must replace CORE-13 R3's first bullet under `## Supersedes`. That is an ordinary replacement, and new specs should not copy the freeze forward.
- Smoothness rests on samples. The ExecPlan reports hyperbolas reading up to 1,972 forward in time, 96 % of the limit. This is not a violation, but any later change to the propagator should search from bad cases as well as sample at random.

## CR-3

CR-3 changes CORE-13 R4, in its last paragraph, about fields. It is not a second change to the requirement CR-1 changed: that was CORE-11 R4, a different requirement with the same number. CR-3 is in the spec on the node branch, read here at `be967c6`.

**Cause: R4's sentence about fields generalised audit finding 5 too broadly.** The finding concerns `restartCancellation`, a writable static in a class documented as immutable. The sentence said that no field of the propagator's classes can be reassigned, which read literally also covers the solver's working objects. Those live within one call and cannot be observed. CR-3 narrows the sentence to static fields and the fields of `KeplerPropagator`, so no code is at fault.

### Stronger wording the requester asked for (2026-12-24)

`final` stops a field being reassigned, not its contents changing, so a tuning value held in a `static final` array would pass CR-3's sentence and still be writable. The requester asked for this to be closed. Proposed text for the last paragraph of CORE-13 R4, which keeps CR-3's rule and adds the property it is meant to protect:

> No static field of the propagator's classes, and no field of `KeplerPropagator` itself, can be reassigned: `restartCancellation`, or whatever replaces it, is `final`. Nothing that outlives a call can be changed in a way that changes a propagation result. Objects that live only within one call may have fields that change.

This has no effect until it is in the task spec, through the CORE-13 planner, and the requester approves it.
