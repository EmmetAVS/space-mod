# BODY-01: Gameplay body catalog (ExecPlan)

Roadmap node: **BODY-01** in [the roadmap](../../roadmap.md). The binding requirements are in [the task spec](../../tasks/BODY-01-body-catalog.md); this plan does not restate them and where the two differ the spec governs. Verification level: V0.

This document follows [PLANS.md](../../../PLANS.md). It is maintained by the implementation agent after approval.

## Purpose

Give the core a headless catalog of the Sun, Earth and Moon with documented constants, and an on-rails motion model (Keplerian, evaluated at universe time) that later nodes (FLY-01, REND-04 replacement, CORE-05) can call. Players see nothing new in this node.

## Progress

- [x] Read PLANS.md, the verification policy, the roadmap, CORE-02 and the CORE-01 engine API.
- [x] Looked up the Sun's nominal constants (IAU 2015 B3) and the JPL astrodynamic parameters page (Earth and Moon `μ`).
- [x] Drafted the task spec (`docs/tasks/BODY-01-body-catalog.md`).
- [x] Drafted this ExecPlan.
- [ ] Requester approves (`space-agent BODY-01 approve`); not done by the planner.
- [ ] Implementation: catalog, motion, tests (M1–M3 below).

## Provenance

| Constant | Value | Source | Status |
| --- | --- | --- | --- |
| Sun `μ` | 1.3271244 × 10²⁰ m³/s² | IAU 2015 Resolution B3 nominal solar mass parameter | Confirmed by search against the resolution's summary (Mamajek et al., arXiv:1510.07674; Prša et al. 2016, arXiv:1605.09788). The table entry itself was not opened. |
| Sun `R` | 695 700 000 m | IAU 2015 B3 nominal solar radius (6.957 × 10⁸ m) | Confirmed by the same search. |
| Earth `μ` | 3.98600435507 × 10¹⁴ m³/s² | JPL Astrodynamic Parameters (DE440), 398600.435507 km³/s² | Taken from the JPL page as found. The planner's first recollection (398600.435436) differed in the last digits; the JPL value is used. |
| Moon `μ` | 4.902800118 × 10¹² m³/s² | JPL Astrodynamic Parameters (DE440), 4902.800118 km³/s² | Same source; the planner's first recollection (4902.800066) differed and is not used. |
| Earth `R` | 6 371 008.8 m | IUGG mean radius | **Not verified in this session.** Confirm from the IUGG/IAU source before implementation. Differs from REND-04's placeholder 6 371 000 m; reconciling it is left to a later node. |
| Atmosphere limit (Earth) | 100 km | Kármán line (FAI convention) | Conventional definition, not a measured property. |
| Moon `R` | 1 737 400 m | IAU mean radius | **Not verified in this session.** Confirm from the IAU 2015 or NASA lunar fact sheet. |
| Earth orbit elements | `a` = 1 AU (149 597 870 700 m, IAU 2012 exact), `e` = 0.0167086, longitude of perihelion 102.9372°, mean longitude 100.46435° at J2000 | Standish, "Keplerian elements for approximate positions of the major planets" (JPL SSD) | **Not verified in this session**; values recalled and must be checked against the JPL table before implementation. |
| Moon orbit elements | `a` = 384 400 km, `e` = 0.0549, `i` = 5.145°, `Ω` = 125.08°, `ω` = 318.15°, `M₀` = 135.27° | Mean lunar elements (JPL SSD / Meeus-style mean elements) | **Not verified in this session.** Check before implementation. |

**The requester must approve values that are not verified above.** A value the implementer cannot confirm against its cited source must not be silently changed; it is recorded as an open question (below) and the spec is revised first.

## Decisions

- **D1. Reference frame for the Earth's orbit.** CORE-02 says ecliptic J2000 axes. The Earth's orbit is taken as lying in the ecliptic plane (`i = 0`, `Ω = 0`), a standard simplification. The Earth's real inclination to the ecliptic (about 0.00005°) is ignored; the spec states the model.
- **D2. Propagation.** Use `KeplerPropagator` (CORE-01) from an anchor state derived from the elements. The alternative (solving Kepler's equation directly in BODY-01) would duplicate solver logic that CORE-01 already validates. The anchor is built once per catalog instance and never written back (CORE-02 §3).
- **D3. Earth–Moon `μ`.** The Moon orbits Earth with `μ` = GM_Earth only (the spec's R6 says parent `μ`). With this choice the model's sidereal period is about 27.4 days, against an observed sidereal period of 27.32 days; the difference comes from the perturbations the model ignores and is accepted, not corrected. The implementer records the computed period in the Decision Log and the test uses the same formula.
- **D4. Element epoch.** `EPOCH_UT = 0` µs, a placeholder. CORE-02 §2 says universe time has no calendar; mapping it to J2000 is PLAT-03's and DATA-01's job. A single constant keeps that change small.
- **D5. Scope.** No ephemeris import (DATA-02 is superseded by this node and DATA-01). No mod integration. No change to REND-04's placeholder positions.

## Milestones

Each milestone ends with a commit `BODY-01: <summary>` on `node/BODY-01-body-catalog`.

- **M1. Constants and anchors.** Add the catalog types and the constants with provenance strings; derive anchor states from the elements (`a`, `e`, `i`, `Ω`, `ω`, `M₀`) and check them in a unit test against the closed-form `r = a(1 − e²)/(1 + e cos ν)`. Tests: R7.1 and the anchor part of R7.2–R7.3.
- **M2. Motion.** Evaluate body states at universe time `t` through `KeplerPropagator`; implement the parent/child frame composition (R3). Tests: R7.2–R7.6.
- **M3. Validation and report.** Confirm that `core` still has no game imports (PLAT-02 check), run the full `core` test suite and the mod build, record the Moon's and Earth's computed periods in the Decision Log, and list any unverified constant still open. Commit `BODY-01: candidate C1` with the commands and results in the message.

## Validation

- Commands: the Gradle wrapper's `core` test task and the boundary check, as used by PLAT-02 (the implementer confirms the exact task names from the repository).
- Acceptance is by requester review (V0). No independent verification suite at this level.

## Open questions

1. Earth and Moon radius values and orbital elements listed as unverified above.
2. REND-04's placeholder Earth radius (6 371 000 m) differs from R2's 6 371 008.8 m. Pick one in a later node; this node does not change REND-04.
3. The element epoch: confirm `EPOCH_UT = 0` is acceptable until PLAT-03 maps universe time to a calendar.

## Outcomes

To be completed at acceptance: the tiers used, candidates, requester interventions.
