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
- [x] Requester approved (`e8862a0`).
- [x] (2026-12-15) Confirmed the R2 constants against sources; recorded which R4 elements could not be confirmed.
- [x] (2026-12-15) M1 and M2: `core/src/main/java/spacemod/bodies/` and `core/src/test/java/spacemod/bodies/BodyCatalogTest.java` (17 tests).
- [x] (2026-12-15) M3: `:core:check` and the full `build` (core, boundary check, mod) pass. Submitted as candidate C1.
- [ ] Requester accepts.

## Provenance

The second column is the provenance string exactly as it appears in `core/src/main/java/spacemod/bodies/BodyCatalog.java`. Sources were read on 2026-12-15.

| Constant | Provenance string | Confirmation |
| --- | --- | --- |
| Sun `μ` = 1.3271244 × 10²⁰ m³/s² | IAU 2015 Resolution B3, Solar Conversion Constants: nominal solar mass parameter | Confirmed in the resolution PDF cited by the spec, p. 2 table: 1.327 124 4 × 10²⁰ m³ s⁻². |
| Sun `R` = 695 700 000 m | IAU 2015 Resolution B3, Solar Conversion Constants: nominal solar radius | Confirmed in the same table: 6.957 × 10⁸ m. |
| Earth `μ` = 3.98600435507 × 10¹⁴ m³/s² | JPL Astrodynamic Parameters, table Planetary Masses (DE440, Park et al. 2021), Earth, 398600.435507 km^3/s^2 | Confirmed at <https://ssd.jpl.nasa.gov/astro_par.html>. |
| Moon `μ` = 4.902800118 × 10¹² m³/s² | JPL Astrodynamic Parameters, table Planetary Masses (DE440, Park et al. 2021), Moon, 4902.800118 km^3/s^2 | Confirmed on the same page. |
| Earth `R` = 6 371 008.8 m | IUGG mean radius R1 (Moritz, GRS 1980), 6371.0088 km | Confirmed against a secondary source only (Wikipedia "Earth radius", citing Moritz: 6 371 008.7714 m, which rounds to the spec value). Moritz's paper was not opened. |
| Earth atmosphere limit = 100 000 m | Karman line, 100 km: conventional definition (FAI) | Confirmed against a secondary source only (Wikipedia "Karman line"). The FAI's own pages were not opened. A convention, not a measurement. |
| Moon `R` = 1 737 400 m | IAU mean radius (Archinal et al. 2018, WGCCRE 2015), 1737.4 km | Confirmed at <https://ssd.jpl.nasa.gov/sats/phys_par/>, which cites Archinal et al. 2018 for it. |
| Earth orbit elements | BODY-01 spec R4: a is 1 au (IAU 2012 Resolution B2), L as NASA NSSDC Earth Fact Sheet (J2000); e and longitude of perihelion not confirmed against any source | `a` confirmed (the au definition is restated in the IAU 2015 B3 PDF, note 4). Mean longitude 100.46435° matches <https://nssdc.gsfc.nasa.gov/planetary/factsheet/earthfact.html>. **Not confirmed:** `e` = 0.0167086 (NSSDC 0.01671022; Standish Table 1 0.01671123) and longitude of perihelion 102.9372° (NSSDC 102.94719°; Standish 102.93768193°). The draft's attribution to Standish does not hold. |
| Moon orbit elements | BODY-01 spec R4, mixed: a, Omega, omega, M as JPL SSD satellite mean elements (DE405/LE405, ecliptic, 2000-01-01.5 TDB); e, i as NASA NSSDC Moon Fact Sheet | `a`, `Ω`, `ω`, `M₀` match <https://ssd.jpl.nasa.gov/sats/elem/>. `e` = 0.0549 and `i` = 5.145° match <https://nssdc.gsfc.nasa.gov/planetary/factsheet/moonfact.html>; JPL's table has 0.0554 and 5.16°. **No single source gives all six.** |

No value was changed from the approved spec.

## Decisions

- **D1. Reference frame for the Earth's orbit.** CORE-02 says ecliptic J2000 axes. The Earth's orbit is taken as lying in the ecliptic plane (`i = 0`, `Ω = 0`), a standard simplification. The Earth's real inclination to the ecliptic (about 0.00005°) is ignored; the spec states the model.
- **D2. Propagation.** Use `KeplerPropagator` (CORE-01) from an anchor state derived from the elements. The alternative (solving Kepler's equation directly in BODY-01) would duplicate solver logic that CORE-01 already validates. The anchor is built once per catalog instance and never written back (CORE-02 §3).
- **D3. Earth–Moon `μ`.** The Moon orbits Earth with `μ` = GM_Earth only (the spec's R6 says parent `μ`). With this choice the model's sidereal period is about 27.4 days, against an observed sidereal period of 27.32 days; the difference comes from the perturbations the model ignores and is accepted, not corrected. The implementer records the computed period in the Decision Log and the test uses the same formula.
- **D4. Element epoch.** `EPOCH_UT = 0` µs, a placeholder. CORE-02 §2 says universe time has no calendar; mapping it to J2000 is PLAT-03's and DATA-01's job. A single constant keeps that change small.
- **D5. Scope.** No ephemeris import (DATA-02 is superseded by this node and DATA-01). No mod integration. No change to REND-04's placeholder positions.

## Decision Log

- Decision: implement every R4 value exactly as approved, including the two that could not be confirmed. Rationale: R4 fixes the values and calls them approximations, and the spec's "Done when" provides for listing unconfirmed values. Changing them is the requester's decision. Date/Author: 2026-12-15, implementer.
- Decision: the Earth's mean anomaly at epoch is `100.46435° − 102.9372°`. Rationale: R4 labels 100.46435° as the mean longitude `L`, and `L = Ω + ω + M` with `Ω = 0`. (R4 refers to D1 for this, but D1 covers only the orbital plane.) A test pins all six elements, because the distance checks alone would not catch a wrong orientation. Date/Author: 2026-12-15, implementer.
- Decision: body ids are `spacemod:sun`, `spacemod:earth`, `spacemod:moon`. Rationale: CORE-02 §8. Date/Author: 2026-12-15, implementer.
- Decision: a propagation failure, which these orbits should never produce, throws `IllegalStateException`. Rationale: CORE-02 §3 requires consumers to handle failures; there is no meaningful state to return. Date/Author: 2026-12-15, implementer.
- Decision: no general accuracy tolerance is claimed beyond CORE-01's 30 days. Rationale: CORE-02 §3 asks this node to say what it claims. What is tested is closure on the anchor to within 1e-6 of `a` after ±1, 10, 100 and ±1000 periods. Date/Author: 2026-12-15, implementer.

## Surprises & Discoveries

- Observation: the model periods `2π√(a³/μ_parent)` are 365.256898 d for the Earth and 27.451894 d for the Moon (D3 predicted about 27.4 d).
- Observation: orbits close very tightly far beyond 30 days. Evidence, measured position difference from the epoch state at whole periods rounded to the microsecond:

      earth      1 period    0.0066 m      moon      1 period    0.00048 m
      earth   1000 periods   0.18   m      moon   1000 periods   0.00033 m

- Observation: the draft provenance for both sets of orbital elements was wrong or incomplete; see the Provenance table.

## Milestones

Each milestone ends with a commit `BODY-01: <summary>` on `node/BODY-01-body-catalog`.

- **M1. Constants and anchors.** Add the catalog types and the constants with provenance strings; derive anchor states from the elements (`a`, `e`, `i`, `Ω`, `ω`, `M₀`) and check them in a unit test against the closed-form `r = a(1 − e²)/(1 + e cos ν)`. Tests: R7.1 and the anchor part of R7.2–R7.3.
- **M2. Motion.** Evaluate body states at universe time `t` through `KeplerPropagator`; implement the parent/child frame composition (R3). Tests: R7.2–R7.6.
- **M3. Validation and report.** Confirm that `core` still has no game imports (PLAT-02 check), run the full `core` test suite and the mod build, record the Moon's and Earth's computed periods in the Decision Log, and list any unverified constant still open. Commit `BODY-01: candidate C1` with the commands and results in the message.

## Validation

- Commands: the Gradle wrapper's `core` test task and the boundary check, as used by PLAT-02 (the implementer confirms the exact task names from the repository).
- Acceptance is by requester review (V0). No independent verification suite at this level.

## Open questions

1. For the requester, not blocking: the Earth's `e` and longitude of perihelion in R4 match no source found, and the Moon's elements mix two sources. They are implemented as approved. If published values from one source are preferred, that is a spec revision (for example Standish Table 1 for the Earth and JPL's satellite table for the Moon).
2. REND-04's placeholder Earth radius (6 371 000 m) differs from R2's 6 371 008.8 m. Left to a later node.
3. `EPOCH_UT = 0` is provisional until PLAT-03 and DATA-01 map universe time to a calendar (R5).

## Outcomes & Retrospective

Candidate C1, standard tier, one implementation session, no requester interventions before submission. `core` now provides `spacemod.bodies.BodyCatalog`: constants with provenance, body states at any universe time and frame conversion between a body and its ancestors. Nothing in the mod calls it yet.

Revision note (2026-12-15, implementer): updated progress and provenance after checking the sources, and added the decision log, discoveries and outcome, for candidate C1.
