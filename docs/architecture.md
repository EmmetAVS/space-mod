# Architecture and engineering direction

Status: initial architecture proposal. No implementation or compatibility claims are made by this document. Firm constraints are separated from candidate designs and deferred decisions. Update this document when implementation or evidence changes a decision; keep detailed task acceptance criteria in `docs/tasks/`.

## 1. Binding constraints

- The scientific simulation core must compile and be testable without Minecraft, NeoForge or any third-party gameplay mod.
- The released mod must have a complete standalone gameplay path. Optional integrations must not prevent startup or core functionality when absent.
- Version-specific game code must not leak into the scientific core or be duplicated across otherwise shared simulation implementations.
- Prefer public APIs, standard capabilities and shared tags over direct access to another mod's internals.
- Authoritative scientific state, physical units, coordinate frames and approximations must be explicit. Numerical correctness and reproducibility must be independently verifiable.
- Treat real-world data, generated data, and assumptions as distinct; preserve relevant provenance and license information.
- Do not choose expensive abstractions, add dependencies, or claim supported versions/integrations without a concrete need and evidence.

## 2. Initial platform direction

| Area | Proposed choice | Status |
| --- | --- | --- |
| Primary game target | Minecraft 1.21.1 / NeoForge | Working target from initial ecosystem review; revalidate before game integration. |
| Core language | Java 21 | Initial baseline. Newer game adapters may use a newer JDK. |
| Build | Gradle wrapper, multi-project layout when needed; ModDevGradle for NeoForge integration | Proposed; first task establishes only necessary build infrastructure. |
| Secondary port candidate | Minecraft 26.1.2 / NeoForge | Candidate from initial planning, not a supported target. Revalidate ecosystem, APIs and toolchain before port. |
| Other loaders / legacy versions | Deferred | Evaluate demand and maintenance cost; do not design speculative universal adapters. |

The objective is broad practical compatibility with mature industrial modpacks and low recurring porting cost, not a release for every game version. At the first actual platform integration, confirm current releases for NeoForge and representative tech mods. Validate a minimal second-version port early enough to reveal architectural problems, but do not maintain two incomplete implementations from day one.

## 3. System boundaries

The following is a conceptual dependency map, not a required package or Gradle module layout.

```mermaid
flowchart TD
    G[Minecraft gameplay and client/server integration] --> P[Game/platform adapters]
    I[Optional third-party integrations] --> P
    I --> A[Public extension contracts when needed]
    P --> C[Game-independent simulation and domain logic]
    A --> C
    P --> S[Game persistence and resource mapping]
    C --> D[Scientific models and data contracts]
```

The dependency direction is toward the core. The core must not call Minecraft or mod-specific APIs, import game vector/position types, or rely on a game client, tick loop or game world to run. Adapters translate game inputs and resources into the core's representations, then translate results back into gameplay effects and rendering data.

Begin with a simple `core` Java project. Introduce additional modules only when their boundaries become useful. A future layout might contain `core/`, `platform/`, `integrations/`, `api/` and `docs/`; this is illustrative, not a requirement to create empty modules now. Prefer compile-time dependency isolation over instructions alone.

### Core responsibilities

- Represent celestial bodies, spacecraft state, reference frames, physical time and quantities independently of Minecraft.
- Compute gravity, orbital propagation, maneuver predictions and eventually spacecraft translational and rotational dynamics.
- Provide deterministic inputs and observable outputs suitable for headless tests and command-line scenarios.
- Model physical systems (propulsion, fuel, thermal, power, etc.) as they become needed, using explicit assumptions and units.
- Define interfaces for data and state where necessary; avoid implementing a full generic simulation framework ahead of working use cases.

### Minecraft-facing responsibilities

- Integrate worlds/chunks, blocks and block entities, registries, game lifecycle, events, resource transfers and serialization.
- Map block assemblies to physical spacecraft properties and apply simulation results to movement and interaction.
- Handle presentation, input, UI, client rendering, networking and multiplayer synchronization.
- Expose optional interoperability without coupling the core to specific mods.

## 4. Scientific simulation

### First increment

Implement and verify a headless two-body simulator before requiring any Minecraft libraries. The initial task specification should establish initial conditions, units, physical assumptions, output telemetry and independently derived acceptance criteria. A fixed central body with a negligible-mass spacecraft is a useful initial model; it is not a full mutual two-body or N-body model. State the distinction explicitly in the task specification.

Both analytical propagation (for example, Keplerian or universal-variable formulations) and numerical integration (for example, classical RK4 or velocity Verlet) are allowed. Select the method from evidence: measured accuracy, performance, robustness across the required trajectory types and suitability for later needs. Record the candidates, evidence and choice during task planning, along with any numerical control parameters and validation tolerances. Task 001 chose analytical universal-variable propagation; see [decision 0001](decisions/CORE-01-orbital-propagation-method.md). Do not design arbitrary spacecraft, atmospheric flight, world transitions or interstellar travel into this increment.

### Coordinates, time and scale

- Use SI units internally (meters, kilograms, seconds, radians), and explicit frame/epoch conventions. Use double precision for local numerical calculations unless evidence requires a different representation.
- Do not represent block-scale coordinates across galactic distances in a single global double-precision Cartesian position. Investigate hierarchical reference frames and local origins/floating origins. Preserve stable body and spacecraft identifiers separate from render coordinates.
- Distinguish inertial frames, rotating body-fixed frames, ship-local frames and Minecraft-local coordinates when they are introduced. Transform both positions and velocities correctly, including frame rotation where applicable.
- Keep simulation time separate from render frames and Minecraft ticks. At higher time acceleration, propagate orbital state and process relevant events rather than blindly simulating every skipped game tick.
- Time warp must account for maneuver timing, resource consumption, collision or encounter events and multiplayer consistency. The actual policy for players and third-party block ticking is unresolved.

### Orbital and spacecraft models (later)

Beyond the initial increment, evaluate analytical/Keplerian propagation and patched conics for inactive spacecraft and long-distance travel, and numerical integration for active maneuvers and cases where analytical assumptions break down. The method chosen for the first increment does not settle this. More sophisticated N-body dynamics may be justified later. Do not commit to a solver merely because it is more complex.

Derive spacecraft mass, center of mass, inertia, thrust, torque and propellant consumption from assemblies and their components. Add aerodynamic, thermal and structural approximations incrementally. Maintain explicit error budgets and conservation checks where physically applicable; thrust, drag and other nonconservative effects change which invariants hold.

## 5. Celestial data and terrain

Potential authoritative sources include NASA JPL Horizons for solar-system ephemerides, ESA Gaia for stellar catalogs and the NASA Exoplanet Archive for known extrasolar planets. Planetary terrain datasets can inform local world generation. Evaluate data coverage, epoch, units, licensing, download size and reproducibility before incorporating any dataset.

Prefer a reproducible import process and stable identifiers over querying a remote service on every simulation tick or shipping unbounded catalogs. Procedural data should be seeded and versioned where persistence requires it. Clearly distinguish scientific data from generated detail.

Real-scale spherical planets and seamless surface-to-space travel require resolving the tension with Minecraft's local, largely planar chunk and coordinate assumptions. Planet tiles/patches, local projections and transitions are candidate approaches, not settled architecture. Investigate continuity, seams, rotation, terrain persistence, gravity, chunk bounds and interaction before selecting a model. A temporary local-world approximation may support an early mission without claiming seamless 1:1 planetary support.

## 6. Spacecraft representation: major open decision

Deep mod compatibility is unlikely to come from standard resource interfaces alone. Third-party machines often depend on block entities, neighboring blocks, level identity, coordinates, scheduled ticks, chunk loading, lighting and rendering.

Investigate three approaches:

| Approach | Potential benefit | Main risk |
| --- | --- | --- |
| Entity-based assembly | Smaller initial moving-object model | Arbitrary block/entity behavior may require reimplementation or many integrations. |
| Stationary backing block space with transformed projection | Existing world and block ticking may preserve more behavior | Interaction, rendering, cross-space neighbors, chunk ownership and coordinate assumptions. |
| Independent moving sublevels/reference frames | A more explicit model of ship-local worlds and movement | Complex lifecycle, networking, collision, persistence, and version-sensitive game internals. |

Prototype the latter two and use a simpler alternative as a comparison when practical. A candidate must demonstrate real interaction, not just rendering a rotating structure. Test at minimum normal block entity ticking and persistence, item/fluid/energy exchange, interaction from players and automation, and representative Create and other tech-mod machinery (e.g. Mekanism and AE2) when compatible releases exist. Include unload/reload, rotation, movement and server behavior. Compare complexity and porting burden before choosing.

Study existing moving-block projects as research examples and review their compatibility failures. Do not adopt their code or make them mandatory gameplay dependencies. Document the eventual decision and rejected alternatives.

## 7. Interoperability and standalone gameplay

At the platform boundary, use the target NeoForge version's supported item, fluid and energy interfaces. For 1.21.1, these include `IItemHandler`, `IFluidHandler` and `IEnergyStorage`; confirm their semantics in the target API. Later versions may differ. Keep internal resource operations coherent, including conservation, simulate/commit or transactional behavior as needed, and translate at the boundary instead of leaking version-specific interfaces into domain logic.

Use common tags for interchangeable materials and resources. Use data-driven definitions for material properties, fuels, recipes and supported components; select explicit precedence and fallbacks when introducing the schema. Avoid hardcoding arbitrary physical properties of every third-party block. Provide sensible handling and diagnostics for unknown/unsupported blocks.

Standalone machinery should eventually cover the minimum fuel production, power, manufacturing, controls and storage needed to play. It should not require players to use that machinery if another installed mod provides an equivalent capability.

Programmable flight computers are a long-term requirement of the standalone mod; CC: Tweaked is an optional integration for programming and automation, not a prerequisite.

| Integration candidate | Potential application |
| --- | --- |
| Create | Fluid processing, manufacturing, mechanical machinery aboard spacecraft. |
| Mekanism | Chemical processing, energy and advanced industrial systems. |
| AE2 | Inventory and storage networks for ships and colonies. |
| CC: Tweaked | Optional programmable telemetry, guidance and automation, alongside standalone flight computers. |
| Immersive Engineering | Industrial power and manufacturing. |

Implement specialized integrations only where common interfaces do not suffice. Isolate third-party classes and conditional loading so missing mods cannot break the standalone mod. Publish stable extension contracts when real integration use cases establish their shape; propulsion, atmosphere, navigation and thermal systems are possible future API domains, not finalized interfaces.

## 8. Persistence, multiplayer and portability

Keep a single authoritative simulation state for active and inactive craft. The server should own authoritative state in multiplayer; clients render and send inputs. Define snapshots, synchronization and prediction/reconciliation only as needed by actual gameplay. Avoid deriving persisted physical state from temporary client or Minecraft rendering coordinates.

Version persistent scientific data and define migrations as schemas evolve. Preserve identifiers, time, reference frames, spacecraft state and generated-world provenance. Test save/reload and migrations across supported releases. Game block inventories and other mod data have their own serialization and version constraints; do not promise that a world can move between arbitrary game versions.

Use one shared codebase and version-specific builds/adapters as justified. Minimize mixins and other dependencies on volatile internals; document unavoidable hooks and cover them with integration tests. Evaluate multi-version build tooling only after encountering concrete duplication or maintenance costs. A minimal forward-port experiment should measure where changes are needed rather than presuppose all Minecraft-facing code is easy to abstract.

## 9. Verification and observability

Build verification incrementally alongside functionality:

- Core unit and numerical tests: analytical circular, elliptical and hyperbolic orbits, conservation where applicable, convergence under changes to numerical control parameters (timestep, tolerance or iteration limit) where the method has them, coordinate transforms, invalid inputs and long-duration drift. Use independent expected values rather than only comparing two implementations.
- Independent acceptance checks: authoritative checks maintained separately from the implementer's writable/access environment where practical. Ordinary development tests remain available to and maintained by implementers. Verify the independent suite itself with known-good and known-bad cases.
- Architecture checks: enforce the game-independent core via build boundaries; introduce additional executable rules if needed.
- Headless diagnostics: expose concise, reproducible scenario inputs and telemetry (time, position, velocity, energy, angular momentum, and later propulsion/resource state). Design diagnostics for actual debugging tasks; no mandatory new protocol or service.
- Platform tests: standalone startup and gameplay, persistence, movement/interaction, resource transfer, optional dependencies absent/present, and selected third-party mod combinations. Use game/server tests where ordinary unit tests cannot verify behavior.
- Performance: measure active and unloaded craft, world/chunk activity, simulation cost, network traffic and time warp behavior before optimizing. Use bounded work and lazy generation where justified.

Release claims must be based on tests of the claimed feature, game version and integration. Document known limitations and distinguish tests not run from passing tests.

## 10. Development sequence and decision gates

1. **Headless orbital core:** reproducible build, initial mathematical model, observable scenarios, ordinary tests and independent acceptance. No game dependencies.
2. **Early platform and spacecraft risk reduction:** minimal NeoForge integration and targeted moving-block prototypes. Validate compatibility with representative real machines, persistence and interactions. Run a minimal second-version port experiment once there is meaningful game-specific code. These can proceed incrementally rather than block the headless core.
3. **First playable mission:** selected spacecraft representation, propulsion and control, stable orbit, maneuver planning, lunar transfer, landing and return. Make limitations of scale, terrain and atmosphere clear.
4. **Standalone industry and integration:** minimum complete gameplay progression, resources, compatible machines and programmable automation; prove standalone functionality and selected integration levels.
5. **Solar-system expansion:** real data, terrain, broader physics and sustainable colonies. Only expand to stellar/interstellar systems after earlier foundations demonstrate scalability and usefulness.

At each gate, update the architecture with evidence and unresolved risks. Keep task-specific designs in their task documents or short decision records; avoid filling this overview with speculative implementation details.

## 11. Open decisions

- Moving-block architecture and how normal third-party block behavior is preserved.
- Planet surface representation and seamless transition strategy.
- Coordinate hierarchy, ephemeris model and propagation/event handling beyond the initial core.
- Time warp policy, especially for multiplayer and arbitrary industrial machinery.
- Physical material defaults, resource units and interoperability semantics beyond standard APIs.
- Realistic versus assisted gameplay settings, initial scope of atmosphere/thermal/structural effects.
- Public API shape, actual supported game versions and port maintenance cost.

Resolve these through small prototypes, measured results and explicit trade-offs. Do not turn them into prerequisites for the first orbital simulation task.
