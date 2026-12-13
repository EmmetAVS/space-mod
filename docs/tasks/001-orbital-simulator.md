# Task 001 — Headless orbital simulator

Status: specification. No implementation or ExecPlan exists yet.

Requirements in this document are **binding** unless they are marked **provisional**. Provisional values are starting targets for research and planning. See [Provisional numerical targets](#provisional-numerical-targets).

## Objective

Build a bounded, independently testable orbital simulation engine, separate from any Minecraft-related code. The engine should be reusable beyond this project for any restricted two-body problem within its documented range.

## Functional requirements

- Model Newtonian restricted two-body orbital mechanics in three dimensions.
- Given an initial state, a central gravitational parameter and a propagation duration, return the resulting physical state and diagnostic information.
- Support circular, elliptical and hyperbolic trajectories.
- Support parabolic trajectories if the selected method handles them robustly. If it does not, report them as unsupported and document why.
- Support negative propagation durations, returning the state that precedes the initial state by that duration.
- Apply the same accuracy targets to eccentricities near 1 as to other supported orbits. There is no excluded band around 1; only support for the exactly parabolic case is conditional.
- For near-radial trajectories, fail explicitly as unsupported only if the requested time span, including its endpoints, brings the object closer to the centre than a minimum fraction of its initial distance `|r₀|` (provisionally `1e-6`). A closer periapsis outside the requested span is not a reason to fail.
- Maximize performance subject to justified, measurable accuracy requirements. Unbounded precision is not a goal.
- Be deterministic: identical inputs, build and runtime environment produce identical physical results. Timing measurements are exempt.
- Report invalid or unsupported inputs explicitly. Never return a silently invalid state.
- Compile, run and be tested headlessly, without Minecraft, NeoForge or any third-party gameplay mod. No Minecraft or mod types appear in the engine.
- Include only the build infrastructure this task needs, using a Gradle wrapper.

The choice of propagation algorithm is deliberately left to subsequent research and planning. Analytical and numerical methods are both allowed, and the selection is based on evidence. The plan must record the candidates considered, the choice and the evidence for it.

## Physical assumptions

- There is one central body, treated as a point mass (equivalently, spherically symmetric) and fixed at the origin of an inertial frame.
- The orbiting object has negligible mass and does not affect the central body. This is not a mutual two-body or N-body model.
- The only force is Newtonian gravity: acceleration `a = -μ r / |r|³`, where `μ` is the central gravitational parameter.
- The central body has no radius in this model. Surface impact is not detected.

## Inputs and outputs

All quantities use SI units. Vectors are three-dimensional Cartesian vectors in the central body's inertial frame.

| Input | Unit |
| --- | --- |
| Initial position | m |
| Initial velocity | m/s |
| Central gravitational parameter `μ` | m³/s² |
| Propagation duration (positive, zero or negative) | s |

The output contains:

- The final position (m) and velocity (m/s), and the elapsed simulated time (s), which has the same sign as the requested duration.
- Diagnostics sufficient for someone to verify the result without reading the engine's internals: a success or failure status, the algorithm and settings used, the work performed (such as steps or iterations), and specific orbital energy and specific angular momentum at the initial and final states.

The exact diagnostic fields, the programming interface and any command-line format are for planning to define.

## Verification

Expected values must come from analytical results or another independent source, not only from comparing the engine's own implementations.

### Analytical reference cases

All cases use `μ = 3.986004418e14 m³/s²`.

**Circular orbit.** Initial position `(7 000 000, 0, 0)`, initial velocity `(0, 7546.053290107542, 0)`. The period is `5828.516637686015 s`. Check at a quarter period, a full period and 100 periods.

**Elliptical orbit.** Eccentricity 0.5, semi-major axis 14 000 000 m. Initial position (periapsis) `(7 000 000, 0, 0)`, initial velocity `(0, 9241.990066306838, 0)`. The period is `16485.534555065587 s`.

| Time (s) | Position (m) | Velocity (m/s) |
| --- | --- | --- |
| `2809.5064817909283` | `(-7 000 000, 12124355.65298214, 0)` | `(-5335.865452630101, 0, 0)` |
| `8242.767277532794` (half period) | `(-21 000 000, 0, 0)` | `(0, -3080.6633554356126, 0)` |

Check also at a full period and 100 periods, where the state returns to the initial state.

**Hyperbolic trajectory.** Eccentricity 1.5, periapsis distance 7 000 000 m. Initial position (periapsis) `(7 000 000, 0, 0)`, initial velocity `(0, 11931.35787087359, 0)`.

| Time (s) | Position (m) | Velocity (m/s) |
| --- | --- | --- |
| `2001.4044884238851` | `(-603128.887413412, 18394808.293585036, 0)` | `(-4769.979847385357, 7002.4166458265445, 0)` |

**Parabolic trajectory** (applies if parabolic trajectories are supported). Initial position (periapsis) `(7 000 000, 0, 0)`, initial velocity `(0, 10671.730905260201, 0)`.

| Time (s) | Position (m) | Velocity (m/s) |
| --- | --- | --- |
| `1749.1695426339586` | `(0, 14 000 000, 0)` | `(-5335.865452630101, 5335.865452630101, 0)` |

**Negative durations.** Each case above starts at periapsis, so the state at time `-t` mirrors the state at `t`: position `(x, y, 0)` becomes `(x, -y, 0)` and velocity `(vx, vy, 0)` becomes `(-vx, vy, 0)`. Check this for each case. Also check that propagating by `t` and then by `-t` returns the initial state; this supplements the reference cases and does not replace them.

**Three dimensions.** Repeat the circular, elliptical and hyperbolic cases (and the parabolic case if supported) with the initial state rotated out of the reference plane, so that all three components are non-zero. The expected result is the planar result under the same rotation.

**Eccentricity near 1.** Test eccentricities 0.97, `1 ± 1e-3` and `1 ± 1e-6`, plus exactly 1 if parabolic trajectories are supported. Expected values must be computed independently in high precision.

### Conservation checks

Specific orbital energy `v²/2 - μ/|r|` and specific angular momentum `r × v` must stay within the accuracy targets. Measure energy drift as the change in specific orbital energy divided by `μ/|r₀|`, for every orbit. Dividing by the energy itself would fail near eccentricity 1, where the energy is close to zero. Conservation alone does not show that a result is correct, because an error in position along the orbit can leave both unchanged. It supplements the reference cases and does not replace them.

### Other tests

- Zero duration returns the initial state.
- Invalid inputs produce explicit failures: non-finite values, `μ ≤ 0` and zero initial position.
- Purely radial initial states (`r × v = 0`, including zero velocity) produce an explicit unsupported failure.
- A near-radial trajectory succeeds when the requested span stays outside the minimum distance, and fails explicitly when the span goes inside it.
- Repeated small steps: advance in steps of 1/20 s, feeding each result into the next call, and compare with a single call covering the same total time and with the expected state. Report how the difference grows with the number of steps. Planning sets the duration and the limit. The step size is an assumption about how a game would call the engine.
- If the selected method has an applicable numerical control parameter (such as a timestep, error tolerance or iteration limit), test convergence: show how the error behaves as the parameter is tightened.

### Performance measurements

Include reproducible performance measurements. Record the hardware, operating system, JDK and JVM settings, workload, warm-up procedure and the command to rerun them. Report performance together with the accuracy achieved on the same workload.

No throughput or latency threshold is set yet. Planning should propose one after measuring a baseline.

## Provisional numerical targets

These values are provisional. Research and planning must confirm or revise them, with recorded reasoning, before they are used for acceptance. An agreed target must not be loosened merely to make a failing implementation pass.

The requirements that accuracy targets are explicit, justified and measurable are binding.

| Measure, for the reference cases | After 1 period | After 100 periods |
| --- | --- | --- |
| Position error (Euclidean) | ≤ 0.01 m | ≤ 1 m |
| Velocity error (Euclidean) | ≤ 1e-5 m/s | ≤ 1e-3 m/s |
| Energy drift, divided by `μ/\|r₀\|` | ≤ 1e-10 | ≤ 1e-10 |
| Relative angular momentum drift (vector) | ≤ 1e-10 | ≤ 1e-10 |

The rationale is that errors should stay at or below the scale of one Minecraft block (1 m) over many orbits, using double-precision arithmetic. Checks at less than one period use the one-period limits, as do the hyperbolic and parabolic reference times. The same limits apply to negative durations of the same magnitude.

Accuracy is required for durations up to ±30 days. Beyond 100 periods, and for orbits without a period, the 100-period limits apply up to that duration. Also measure and report the error at ±1 year. This measurement has no pass limit, and durations longer than 30 days are not rejected for their length.

The minimum distance of `1e-6 × |r₀|` is an estimate of where rounding begins to threaten the energy target. Planning must test it at that boundary.

## Acceptance criteria

- The engine builds and its tests run headlessly through the Gradle wrapper.
- All required analytical reference cases and conservation checks meet the agreed accuracy targets.
- Invalid inputs fail explicitly.
- Performance measurements can be reproduced from documented instructions.
- The algorithm choice, accuracy targets and known limitations (including the supported range of orbits and durations) are documented.
- Independent acceptance tests pass. They are maintained separately and must not be modified by the implementer.

## Out of scope

- Minecraft-related code.
- Spacecraft-specific designs.
- Propulsion.
- Collisions and collision detection (deferred).
- Purely radial trajectories (deferred).
- Rendering.
- Multiplayer.
- General N-body simulation.

## Open questions for planning

- What ranges of `μ`, distance and eccentricity must the accuracy targets cover? A provisional starting point is `μ` from that of a small asteroid to that of the Sun, distances up to 100 astronomical units (about 1.5 × 10¹³ m) and eccentricity up to 10. At the far end, adjacent double-precision numbers are about 0.002 m apart, so the position target may need to scale with distance.
