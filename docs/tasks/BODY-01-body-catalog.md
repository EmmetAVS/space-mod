# BODY-01: Gameplay body catalog

> **Superseded in part by [BODY-03](BODY-03-orbital-gravity-parameters.md), in force once that node is `done`:** R7, item 4 ("The tests use the parent's `μ` only, as the model does").

> **Superseded in part by [CORE-11](CORE-11-exact-time-propagation.md), in force once that node is `done`:** "Contract documents", the `docs/orbit-engine.md` line (`KeplerPropagator` as the only propagation method); R6, first bullet (one `KeplerPropagator` call over a `double` duration).

Roadmap node: **BODY-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for BODY-01 ("Constants cite their sources; the Moon follows a Keplerian orbit about Earth and Earth about the Sun; tests check positions against the stated model") and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`: §1 (units), §2 (universe time `t`, microseconds), §3 (astronomical axes and parent/child frames), §4 only as far as body-fixed axes are not used here.
- `docs/orbit-engine.md` and the CORE-01 contract it describes: `KeplerPropagator` is the only propagation method used.

## Objective

Provide, in the headless `core` project, a catalog of three bodies (Sun, Earth, Moon) with documented gravitational parameters, radii and atmosphere limits, and an on-rails model of their motion: the Earth about the Sun and the Moon about the Earth, each a Keplerian orbit evaluated at universe time `t`. No Minecraft classes, no mod wiring, no rendering changes in this node.

## Terms

- **Body:** one catalog entry, with an identifier, a parent (the Sun has none), a gravitational parameter `μ` in m³/s², a mean radius `R` in m, and an optional atmosphere limit in m above `R`.
- **Anchor:** the state (position, velocity, epoch) of a body relative to its parent at the element epoch, derived from the orbital elements in this spec.
- **Element epoch:** the universe time `t` at which the orbital elements below are taken to apply. Defined by requirement R5.

## Requirements

### R1. Where it lives

The catalog and the motion model are in `core` (package `spacemod.bodies`, or a name the ExecPlan chooses within `core`), depend only on `core`'s own orbit package and the JDK, and import no Minecraft or NeoForge class. The build check from PLAT-02 must still pass.

### R2. Constants and provenance

The catalog contains exactly these constants (SI units, exact values as written):

| Body | Parent | `μ` (m³/s²) | Mean radius `R` (m) | Atmosphere limit (m above `R`) |
| --- | --- | --- | --- | --- |
| `sun` | none | 1.3271244 × 10²⁰ | 695 700 000 | none |
| `earth` | `sun` | 3.98600435507 × 10¹⁴ | 6 371 008.8 | 100 000 |
| `moon` | `earth` | 4.902800118 × 10¹² | 1 737 400 | none |

Each constant carries a provenance string in the code (source, table or equation, and the epoch or edition), and the same string appears in the ExecPlan's Provenance table:

- Sun `μ` and `R`: IAU 2015 Resolution B3 nominal conversion constants (nominal solar mass parameter `GM` and nominal solar radius), <https://www.iau.org/common/Uploaded%20files/IAUGA2015-Resolution-B3-recommended-nominal-conversion.pdf>.
- Earth and Moon `μ`: JPL Astrodynamic Parameters (DE440-derived values, Park et al. 2021), <https://ssd.jpl.nasa.gov/astro_par.html>. The Earth value is 398600.435507 km³/s² and the Moon value is 4902.800118 km³/s².
- Earth `R`: IUGG mean radius (6371.0088 km). Atmosphere limit: the Kármán line, 100 km, a conventional definition (FAI).
- Moon `R`: IAU mean radius (1737.4 km).

Each value must be confirmed against its cited source before implementation. The ExecPlan's Provenance table records which values are confirmed and which are not.

### R3. Bodies and frames

- The Sun is the root. Its position and velocity are the zero vector in its own frame.
- The Earth's state is given relative to the Sun, and the Moon's state is given relative to the Earth, in the astronomical frames of CORE-02 §3 (ecliptic J2000 axes, body-centred, inertial).
- Converting between a body's frame and any ancestor's frame uses CORE-02 §3 (`r_parent = r + r_b`, `v_parent = v + v_b`).

### R4. Orbital elements

Each body's orbit is given by these mean Keplerian elements, at the element epoch:

| Orbit | `a` (m) | `e` | `i` | `Ω` | `ω` | `M₀` at epoch |
| --- | --- | --- | --- | --- | --- | --- |
| Earth about the Sun | 149 597 870 700 | 0.0167086 | 0 | 0 | 102.9372° | 100.46435° (mean longitude; see ExecPlan D1) |
| Moon about the Earth | 384 400 000 | 0.0549 | 5.145° | 125.08° | 318.15° | 135.27° |

The element values are mean J2000 values from the sources recorded in the ExecPlan; they are approximations and are not a claim about the actual bodies' positions. The Moon's period and the Earth's are not required to match observed values, only the stated model (R6).

### R5. Time

The element epoch is the universe time `EPOCH_UT`, a constant in `core` set to `0` in microseconds for this node. Its real meaning (J2000 offset) is provisional and belongs to PLAT-03 and DATA-01; the value must be a single named constant so that a later change is one line.

### R6. Motion

- Each body's state at universe time `t` is computed directly from its anchor by one `KeplerPropagator` call over `(t − EPOCH_UT)`, converted with CORE-02's rule to seconds as a `double` (subtract the integers first). Anchors are derived from the elements once per catalog instance.
- The motion is on-rails: no tick-by-tick integration, no perturbations. Earth and Moon do not perturb each other or the Sun.
- Positions are a pure function of `t`. Calling them in any order, or at the same `t` twice, gives identical results.

### R7. Tests

Development tests in `core` (JUnit, run through the Gradle wrapper) must check:

1. **Constants:** each `μ`, `R` and atmosphere limit equals the value in R2 exactly, and each has a non-empty provenance string.
2. **Earth orbit:** at `t = EPOCH_UT`, the Earth's distance from the Sun equals `a(1 − e²)/(1 + e cos ν)` for the true anomaly `ν` computed from the element epoch, within relative 1e-9; the perihelion and aphelion distances equal `a(1 ∓ e)` within relative 1e-6.
3. **Moon orbit:** the same checks for the Moon about the Earth, with `a` and `e` from R4.
4. **Periodicity:** after one period `T = 2π√(a³/μ_parent)` the Moon's and Earth's positions return to within relative 1e-6 of `a`. The tests use the parent's `μ` only, as the model does.
5. **Frames:** the Moon's position relative to the Sun equals the Earth's position relative to the Sun plus the Moon's position relative to the Earth, within 1 m, at several `t`.
6. **Determinism:** the same `t` in different call orders gives bit-identical results.

These tests check the stated model, not observed ephemerides. Agreement with JPL ephemerides is out of scope and is the subject of DATA-01.

### R8. Out of scope

- Real ephemerides or observed positions (DATA-01, SOL-01).
- Gameplay wiring: commands, the server clock, the space dimension, rendering. REND-04 keeps its placeholder scene; reconciling its Earth radius (6 371 000 m) with R2 is a later decision, not part of this node.
- Perturbations, the Earth–Moon barycentre, Moon libration, planetary bodies other than the Sun, Earth and Moon.

## Done when

- The catalog, motion model and tests described above are in `core`, pass with the Gradle wrapper, and the mod build still passes its boundary check.
- Each constant's provenance is recorded in code and in the ExecPlan.
- The ExecPlan lists any constant whose cited value could not be confirmed, with the reason.
