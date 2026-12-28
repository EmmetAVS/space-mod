# BODY-03: Orbital gravity parameters

Roadmap node: **BODY-03** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`. Background: [DR-003](../decisions/DR-003-engineering-audit.md) finding 7 and the [RMAP-5 record](../decisions/RMAP-5-planetary-missions.md) §4, which decided the change.

Verification level: V1

Requirements in this document are binding. Where this spec and a contract document differ, this spec governs; the statements it replaces are listed under "Supersedes".

## Contract documents

- `docs/tasks/BODY-01-body-catalog.md`: the bodies, their constants, orbital elements and epoch.
- `docs/tasks/BODY-02-celestial-body-rotation.md`: the bodies' rotation.
- `docs/tasks/CORE-07-event-detection.md`: `BodyTrajectories` (R2, R3.3, R3.4) and the event searches (R4 to R6).
- `docs/tasks/CORE-11-exact-time-propagation.md`: `ExactPropagation` (R2), smoothness (R3) and `BodyCatalog`'s motion (R5.3).
- `docs/tasks/CORE-13-propagator-audit-fixes.md`: R3.
- `docs/tasks/CORE-14-long-duration-coasting.md`: R9.

## Objective

The catalog moves each body about its parent using the parent's gravity parameter alone. Two bodies that attract each other move relative to each other according to the sum of both. For the Moon the difference is 1.2 %: its period is 27.452 days instead of 27.285 (the observed value is 27.32), and an object at a Lagrange point of the Earth and the Moon would not stay there. This node uses the sum everywhere a body's motion about its parent is computed. It changes no gameplay rule, format or constant.

## Terms

- **Gravity parameter `μ`:** `Body.mu()`, in m³/s², as BODY-01 R2 lists it.
- **Orbit parameter** of a body with a parent: the parameter of its orbit about that parent (R1).
- **Rails:** the trajectory `BodyTrajectories.of(catalog, body)`, a body's motion about its parent.

## Requirements

### R1. One rule

The orbit parameter of a body with a parent is the `double` sum of the parent's `μ` and the body's own. `BodyCatalog` in `core` gives it:

```java
public double orbitMu(String id);
```

It throws `IllegalArgumentException` for an unknown id and for the root, which has no orbit, and `NullPointerException` for null.

| Body | Orbit parameter (m³/s²) | Period `2π√(a³/μ)` | Before |
| --- | --- | --- | --- |
| Moon | 4.03503235625 × 10¹⁴ | 2,357,389.941 s (27.2846 days) | 2,371,843.623 s (27.4519 days) |
| Earth | 1.327128386004355 × 10²⁰ (to `double`) | 31,558,148.6 s (365.25635 days) | 31,558,196.0 s |

`Body.mu()` and every constant of BODY-01 R2 are unchanged.

### R2. Motion

- `BodyCatalog.state(id, EPOCH_UT)` is the state that has BODY-01 R4's elements about a centre with the parameter `orbitMu(id)`. The tolerances of BODY-01 R7 apply.
- For every instant `t`, `state(id, t)` is bit-identical to `ExactPropagation.propagate(state(id, EPOCH_UT), orbitMu(id), t − EPOCH_UT)`.
- The Sun's state stays zero. Positions relative to an ancestor follow from these states as before.

### R3. The Moon's rotation

The Moon's spin rate is `√(orbitMu(moon) / a³)`, `a` its semimajor axis, so it turns once per orbit. Its pole and starting direction are unchanged, as are the Earth's and the Sun's rotation. BODY-02 R2's accuracy and R3's Moon statements (full turn within `10⁻⁹` rad, and the near-side bounds over three orbits) hold with the new period.

### R4. Body trajectories

For rails, `segment(t).mu()` is `orbitMu(body)`; `segment(t).body()` is still the parent. `at(t)` is still `catalog.state`. CORE-07's B1, B2, B3 and R3.4 hold for every `bound` with that `mu`. `centreOf` is unchanged.

### R5. Event searches

CORE-07 R5 (no change of side is omitted) and R6 hold for every search in which a body's motion takes part: between a craft about the Earth and the Moon, between craft about different bodies, and with rails as a subject. Wherever a search bounds the acceleration of a body about its parent, the bound is at least that of the motion in R2.

### R6. Smoothness

CORE-11 R3's S1 and S2, with `K = 2048`, hold for `BodyCatalog.state` of the Earth and of the Moon at every instant from `EPOCH_UT` to `Long.MAX_VALUE`, `μ` in S2 being the orbit parameter.

### R7. What stays the same

- Motion *about* a body still uses that body's `μ`: coasts, powered flight, manoeuvre planning, apsides, placement commands and instruments give bit-identical results for the same inputs.
- `KeplerPropagator`, `ExactPropagation` and `HopCoast` are unchanged.
- Saved data is unchanged, and no format changes.

**Effect on existing worlds.** The Moon, and very slightly the Earth, are at different places at the same universe time than before. The Moon's difference grows from zero at `EPOCH_UT` by about 540 km per day of universe time, so in an old world it may be anywhere on its orbit. Craft orbiting a body move with it. No migration keeps the old positions.

### R8. Documentation

No document under `docs/` other than specs, decision records, verification records and ExecPlans, and no source comment, states the old behaviour. This includes `docs/architecture.md`, `docs/orbit-engine.md` and the accuracy note on `BodyCatalog`. Figures there that depend on the orbit parameter are measured again or removed.

### R9. Accepted suites

Accepted suites assert the earlier behaviour. BODY-03's verification agent changes them, because implementation agents cannot read or edit `acceptance/`. This spec authorizes it to change, in any accepted suite, only assertions and reference values that depend on a statement listed under "Supersedes", so that they assert this spec instead. CORE-07, CORE-11, CORE-13 and CORE-14 are the suites to check first.

- A comparison of `BodyCatalog`'s states with those of an earlier build becomes a comparison with R2. It is not deleted.
- No case is skipped, deleted, excluded, filtered out, retagged or given a wider tolerance, and no build or test-selection setting changes. Executed and skipped counts per suite are the same before and after.
- One commit on `verify/BODY-03` holds the changes and BODY-03's own suite. It is tagged `acceptance/BODY-03/v1` and, for each changed suite, with that suite's next version. Changed manifests are updated, and every manifest under `acceptance/` verifies.
- `docs/verification/BODY-03/suite.md` lists each changed file and tag, what changed and why. No file under another node's `docs/verification/` folder changes.

## Acceptance criteria

The level is V1: a passing final report from an independent suite, authored from this contract. The suite covers at least:

1. **R1 and R2:** the values and errors of R1; the elements at the epoch and positions at instants from seconds to centuries against an independent high-precision calculation of two-body motion with the orbit parameter, within BODY-01 R7's tolerances near the epoch and a tolerance the verifier derives beyond it; bit equality with R2's function, including instants up to `Long.MAX_VALUE`.
2. **R3:** the spin rate, a full turn, and the near-side bounds against the catalog's positions.
3. **R4:** the segment parameter; B1, B2, the floor and the ceiling on `error` by dense and random sampling of rails.
4. **R5:** crossings and extrema against brute-force evaluation at every microsecond near each reported instant and at coarse steps elsewhere, chosen so that no crossing can hide between samples. At least: a craft about the Earth reaching the Moon's surface; a range crossing between a lunar craft and an Earth craft; rails of the Moon against an Earth craft; and thresholds that the distance only just reaches.
5. **R6:** S1 and S2 by dense and random sampling.
6. **R7:** bit equality of coasts and powered flight about the Earth and the Moon with the build on `main` at approval.
7. **R9 and everything else:** `./gradlew build` and `./gradlew :mod:runGameTestServer` pass with the suites in place, and each changed suite passes by its own documented commands.

CORE-01's held-out set is not rerun: the propagator does not change.

## Out of scope

- The barycentre of the Earth and the Moon, perturbations, libration points as gameplay, other bodies (DATA-01, SOL-01, SOL-06).
- Changing elements or constants.
- Patched conics and hand-offs (CORE-05).

## Supersedes

- `docs/tasks/BODY-01-body-catalog.md`: R7, item 4 ("The tests use the parent's `μ` only, as the model does")
- `docs/tasks/BODY-02-celestial-body-rotation.md`: R1, the Moon row's rate and the sentence deriving it from the values "used for propagation"
- `docs/tasks/BODY-02-celestial-body-rotation.md`: R3, the Moon's period "about 2 371 843.623 s"
- `docs/tasks/CORE-07-event-detection.md`: R2, "Segments", the meaning of `mu`, for body trajectories
- `docs/tasks/CORE-11-exact-time-propagation.md`: R5.3, "with the parent's `μ`"
- `docs/tasks/CORE-11-exact-time-propagation.md`: R3, "Where S1 and S2 hold", the catalog `μ` for the `BodyCatalog.state` row
- `docs/tasks/CORE-13-propagator-audit-fixes.md`: R3, `BodyCatalog`'s states bit-identical to those before CORE-13
- `docs/tasks/CORE-14-long-duration-coasting.md`: R9, first sentence, for `BodyCatalog`

## Replaced statements

**BODY-01 R7, item 4:**

> **Periodicity:** after one period `T = 2π√(a³/μ_parent)` the Moon's and Earth's positions return to within relative 1e-6 of `a`. The tests use the parent's `μ` only, as the model does.

The period is `2π√(a³/μ)` with `μ` the orbit parameter; the rest stands.

**BODY-02 R1:**

> `√(μ_earth / a_moon³)` rad/s, from the same BODY-01 Earth gravitational parameter and Moon semimajor axis used for propagation.

> Derive the Moon's rate and starting direction from the catalog values

The rate is R3's. It is still derived from catalog values.

**BODY-02 R3:**

> The Moon turns prograde once per catalog orbital period (about 2 371 843.623 s), with the same full-turn tolerance.

The period is about 2,357,389.941 s.

**CORE-07 R2, "Segments":**

> `body` is a `BodyCatalog` id and `mu` the body's gravitational parameter in m³/s² (0 for no gravity).

For rails, `mu` is the orbit parameter of the body that moves (R4). For every other trajectory the statement stands.

**CORE-11 R5.3:**

> `state(id, t)` of a body with a parent is bit-identical to `ExactPropagation.propagate` of the body's state at `EPOCH_UT`, with the parent's `μ`, over `t − EPOCH_UT`.

Replaced by R2.

**CORE-11 R3:**

> The central body is the Sun, the Earth or the Moon with its catalog `μ`.

For the `BodyCatalog.state` row, `μ` is the orbit parameter (R6).

**CORE-13 R3:**

> At every instant, not only within 30 days, `BodyCatalog`'s states of the Earth and the Moon are bit-identical to those before this node.

Replaced by R2.

**CORE-14 R9:**

> This node does not change what `KeplerPropagator`, `ExactPropagation`, `HopCoast` or `BodyCatalog` compute.

It no longer fixes what `BodyCatalog` computes.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-27 | First version. Also supersedes statements of CORE-13 and CORE-14, which the roadmap row does not name. | Their accepted suites compare the catalog's states with earlier builds. |
