# CORE-01 — Orbital propagation method for the headless core

Roadmap node: CORE-01 (status in `docs/roadmap.md`). Decided 2026-12-13. Context: Task 001 (`docs/tasks/001-orbital-simulator.md`); full reasoning and evidence in ExecPlan 001 (`docs/exec-plans/active/001-orbital-simulator.md`, decisions D1–D24).

## Problem

The core needs to advance a spacecraft's state about one point-mass body for any duration up to at least 30 days, for circular, elliptic, parabolic and hyperbolic paths, including eccentricities arbitrarily close to 1. It must be deterministic, fast enough for many craft per game tick, and verifiably accurate.

## Candidates

- Fixed-step numerical integration: classical fourth-order Runge–Kutta (RK4) and velocity Verlet (symplectic, second order).
- Higher-order or adaptive integrators (for example IAS15-style). Not prototyped: they still have rounding error that grows with time (Brouwer's law) and cost that grows with duration.
- Analytical two-body propagation in classical elements (separate Kepler equations for ellipses, hyperbolas and parabolas). Singular or ill-conditioned near e = 1, at e = 0 and at zero inclination.
- Analytical propagation in universal variables: one Kepler equation for every conic, solved for the universal anomaly χ, then the Lagrange f and g coefficients.

## Evidence

Measured in this repository (`./gradlew :core:comparisonTest`, Apple M5 Pro, JDK 21; position error against the analytical result):

| Case | Method | Steps per orbit | Position error | Force evaluations |
| --- | --- | --- | --- | --- |
| circular, 1 period | RK4 | 10,000 | 2.5e-7 m | 40,000 |
| circular, 100 periods | RK4 | 10,000 | 9.0e-5 m | 4,000,000 (43–51 ms) |
| circular, 100 periods | Verlet | 100,000 | 5.8 m | 10,000,001 (147 ms) |
| e = 0.5, 100 periods | RK4 | 100,000 | 1.3e-3 m | 40,000,000 (240 ms) |
| e = 0.97, 1 period | RK4 | 100,000 | 228 m | 400,000 |
| e = 0.97, 1 period | Verlet | 100,000 | 1.7e7 m | 100,001 |

One analytical call costs about a microsecond regardless of duration (see `docs/orbit-engine.md`, Performance) and meets 1 cm at 100 periods. RK4's error rises again past about 1e4 steps per orbit as rounding accumulates, and both integrators collapse near e = 1 unless the equations are regularised.

## Decision

Use the universal-variable Kepler formulation with a bracketed Laguerre–Conway solver, `StrictMath` transcendental functions and no step-by-step integration (`core/src/main/java/spacemod/orbit/KeplerPropagator.java`). Several numerically careful evaluation choices keep its error close to the conditioning of the problem on every fixture of the supported range. They are recorded in the ExecPlan as D2, D4, D18, D20, D21, D23, D24, D31 and D34. (The earlier wording claimed this everywhere in the envelope; the requirements audit, finding C4, showed near-radial flybys inside the range that did not meet the drift limits. D31 and D34 fixed them, and the claim is now limited to what the fixtures verify.)

## Consequences

- Cost is independent of duration; time warp of inactive craft is one call per craft.
- No truncation error; the remaining error is rounding, bounded relative to the problem's own sensitivity to its inputs (verified by the κ allowance, ExecPlan D16).
- Only the pure two-body problem is handled. Thrust, drag, non-spherical gravity and N-body effects will need numerical integration later. This propagator then serves as the exact "drift" step of splitting integrators such as Wisdom–Holman and of Encke's method, so it remains reusable.
- Purely radial trajectories and spans that pass within 1e-6·|r₀| of the centre are rejected explicitly.
