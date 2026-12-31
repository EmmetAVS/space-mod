# Architecture and engineering direction

Status: revised 2026-12-14 for the product direction in [vision.md](vision.md) and [DR-001](decisions/DR-001-revised-product-direction.md); superseded assumptions are listed in §13. This document separates firm constraints (§1), working hypotheses that prototypes must test, and open decisions (§14), and records future compatibility directions (§15) without claiming that deferred capabilities are implemented. Update it when evidence changes a decision; keep task acceptance criteria in `docs/tasks/` and decisions in `docs/decisions/`.

## 1. Binding constraints

- The scientific core compiles and is testable without Minecraft, NeoForge or any third-party gameplay mod.
- The released mod has a complete standalone gameplay path. Optional integrations must not prevent startup or core functionality when absent.
- Version-specific game code stays out of the core and is not duplicated across shared simulation logic.
- Prefer public APIs, standard capabilities and shared tags over another mod's internals.
- Authoritative state, physical units, coordinate frames and approximations are explicit. Correctness of the physics that gameplay depends on is verified in proportion to its risk (§12).
- Real-world data, modelled data, generated content and assumptions stay distinct, with provenance and licences.
- The server is authoritative for astronomical state, craft and regions; clients render and send inputs.
- No expensive abstraction, dependency or compatibility claim without a concrete need and evidence. Modularity means avoiding needless coupling, not building future abstractions in advance.

## 2. Platform direction

| Area | Working choice | Status |
| --- | --- | --- |
| Game target | Minecraft 1.21.1 / NeoForge | Confirmed by [PLAT-01](decisions/PLAT-01-platform-target.md). |
| Core language | Java 21 | Baseline; the JDK of the game target, confirmed by [PLAT-01](decisions/PLAT-01-platform-target.md). |
| Build | Gradle wrapper, multi-project when needed; ModDevGradle for the mod | Confirmed by [PLAT-01](decisions/PLAT-01-platform-target.md) (wrapper 9.9.4, ModDevGradle 2.0.150). PLAT-02 creates the minimum: `core` plus one mod project, with the boundary enforced by the build. |
| Second version, other loaders | Deferred | Not a prerequisite for initial gameplay (PLAT-05 is in coarse phase 7). Port candidate: Minecraft 26.3 ([PLAT-01](decisions/PLAT-01-platform-target.md)). |

## 3. Responsibilities and boundaries

These are conceptual responsibilities, not a required module or package layout. Create modules only when a boundary becomes useful.

| Responsibility | Lives in | Notes |
| --- | --- | --- |
| Persistent universe state and stable object identities | core (model), mod (storage) | Craft, satellites and stations exist as compact records whether or not they are loaded (§9). Identity rules: [CORE-02](decisions/CORE-02-coordinate-time-identity.md) §8. |
| Physical propagation | core | Coasting propagation (CORE-01; over any elapsed time, CORE-14), powered flight (CORE-06). |
| Reference frames and time | core | §5. |
| Trajectory prediction and event detection | core | One mechanism for every consumer (§8). |
| Spacecraft geometry, resources and control | core (physics), mod (blocks) | Properties follow from construction (§6). |
| Local-region management | mod, with frame maths in core | §5. Hypothesis to be validated first. |
| Minecraft entities, players, blocks, persistence | mod | Ordinary Minecraft mechanisms preferred over replacements. |
| Rendering and navigation display | mod (client) | Drawn from authoritative state (§7). |

```mermaid
flowchart TD
    G[Minecraft gameplay, rendering, input] --> P[Mod: entities, regions, blocks, persistence, sync]
    I[Optional integrations] --> P
    P --> C[Core: universe state, frames, propagation, prediction, events]
```

The dependency direction points towards the core. The core never imports game types or relies on a tick loop. Docking, satellites, EVA and new planets should compose these responsibilities (identities, transforms, geometry, physical state, regions) rather than add parallel mechanisms.

## 4. Scientific simulation

- **Precision.** Selective realism (vision): orbital motion, scales, frames, thrust, mass, fuel and planning are physical. Precision is what reliable gameplay needs; a specific need justifies more. CORE-01's contract (restricted two-body, its tolerances and its method choice) stays binding until changed by change request.
- **Units.** SI units internally and double precision for local calculations. Never represent block-scale detail in one global double-precision position across astronomical distances (§5). Units and conversions at the Minecraft boundary: [CORE-02](decisions/CORE-02-coordinate-time-identity.md) §1.
- **Coasting and powered flight.** Coasting craft propagate analytically (CORE-01; [method decision](decisions/CORE-01-orbital-propagation-method.md)). Every state of a coast is computed directly from its saved state by `Coast` (CORE-14), so its error does not grow with elapsed time, and only a burn, a command, or a change of central body or model replaces the saved state. The universe clock runs to 2^62 µs, about 146,000 years. Powered flight (CORE-06) integrates thrust and mass flow; actual flight and prediction use the same model, so a planned burn does what the plan showed.
- **Several physics models, without replacing the efficient one.** Keep CORE-01's analytical two-body propagator as the fast path wherever its assumptions suffice. Consumers should depend on trajectory predictions (state at a requested instant, support/validity and predictability), not on Keplerian elements being available for every path. CORE-04 defines this boundary and CORE-07 the interval event searches. Patched conics can compose two-body arcs while preserving position and velocity at a transition instant (CORE-05). A restricted three-body model is a candidate for Lagrange-point gameplay; numerical multi-body propagation is considered only when gameplay evidence warrants its cost. This is a compatibility direction, not a requirement for a general propagator framework now.
- **Bodies.** Bodies start with documented constants and simple on-rails motion (BODY-01). A body's orbit uses the sum of its own and its parent's gravity parameters; motion about a body uses that body's alone (BODY-03, [RMAP-5](decisions/RMAP-5-planetary-missions.md) §4). Patched conics for Earth–Moon travel come with planetary missions (CORE-05); higher fidelity only where gameplay justifies it (SOL-06).
- **Body rotation.** A body's orientation is a pure function of universe time and catalog data (spin axis, constant rate, reference direction, angle at epoch) in the body-fixed frames of [CORE-02](decisions/CORE-02-coordinate-time-identity.md) §4 (BODY-02). It is not integrated, saved or synchronized separately, so server, clients, restarts and time warp agree as long as they agree on the clock and the data. Synchronous rotation is a constant rate equal to the mean orbital rate; the resulting optical libration on an eccentric orbit is intended. Celestial rendering consumes a body's orientation at a given universe time and does not evaluate the constant-rate formula, so another rotational model can be added without rewriting rendering. There is no precession, no coupling back into orbital propagation, and Minecraft terrain does not rotate.
- **Attitude.** Attitude starts as commanded rotation, without rigid-body dynamics (CTRL-01).
- **Atmosphere and heat.** Atmosphere, drag and heat are simplified and arrive with planetary missions.

## 5. Coordinates, sparse universe and local regions

**Frames.** Keep these explicitly distinct, transforming positions *and* velocities ([CORE-02](decisions/CORE-02-coordinate-time-identity.md) defines their axes, origins and conversions; CORE-03 implements the transforms):

| Frame | Used for |
| --- | --- |
| Astronomical inertial | Authoritative positions and velocities of bodies, craft, satellites, stations. |
| Body-fixed | Surfaces and ascent/descent, where needed. |
| Local region | A Minecraft interaction environment whose origin may move with its occupants. |
| Ship-local | Block positions within an assembled craft. |
| Native Minecraft | Storage, construction, commands, machinery; keeps its ordinary meaning. |

CORE-02's current Sun-rooted body tree is the convention for the initial Sun–Earth–Moon model, not a limit on the eventual astronomical universe. When multiple stellar systems are needed, extend frame relationships to connect separately moving system-local origins through explicit relative position and velocity transforms. Do not obtain local precision by subtracting parsec-scale global doubles: retain nearby states in their local frame and transform through system origins at the common epoch. Craft in deep space, far from any star, likewise need a moving local origin, so that nearby craft and small burns stay precise. This extension belongs to STAR-01 and the data nodes; it does not change CORE-02's approved contract or require multiple systems now.

**Sparse universe (decided).**
- Persistent objects are compact astronomical records. Minecraft environments (chunks, entities) are allocated only where gameplay happens; empty space has none.
- The native world never spans the solar system.
- There are no dimensions per craft, player, station or encounter. A small number of dimensions for planetary surfaces is acceptable.

**Local regions (decided by [REGION-03](decisions/REGION-03-local-regions.md)).** [CORE-02](decisions/CORE-02-coordinate-time-identity.md) §6 describes a region and its coordinate mapping. In brief:
- **Shared space dimension.** One void space dimension holds dynamically allocated regions made of ordinary chunks, 100,000 blocks apart.
- **Where regions exist.** Only where a connected player is. Craft with nobody near them, and blocks and things left behind, are records without a region. A craft that is not orbiting stays in a parking area with plain Minecraft coordinates.
- **Moving origin.** A flight region's origin is a coasting trajectory, taken from the common motion of its occupants and not tied to a craft. Two craft moving at 7.7 km/s relative to Earth but 2 m/s relative to each other share an ordinary local environment in which only their relative motion appears. Axes are fixed. Any trajectory supported by the selected physics model can serve, evaluated at the same instant as the occupants; only coasts have been tried. If a future orbit model needs rotating axes, define their orientation and angular velocity explicitly, and add non-inertial interaction effects only if gameplay needs them.
- **Merging and splitting.** Craft share a region when the gap between their hulls is within a distance derived from the server's view distance and coasting keeps it there for 20 s. They part 128 m farther out.
- **Transfers.** Merging, splitting, recentring, joining and leaving are one procedure: a jump of any length in one tick, made once the destination's chunks are loaded, without holding the server thread. It changes no astronomical state or identity.
- **Structures.** Blocks can be placed in any region. The first one anchors it: the blocks never move, and together they are a structure, a record with an orbit like a craft's, which keeps its patch of the dimension. Visitors move into its region. Deploying a craft into blocks, and whether machinery works there, is DEPLOY-01's.
- **Built by REGION-04** ([spec](tasks/REGION-04-local-region-manager.md)): `spacemod.region` in the mod. `RegionManager` decides once a tick, after the clock, who shares a region; `Transfer` makes the jump; `Things` keeps every loose entity of the space dimension in the universe file.

What is still to be shown, and what to do if it fails, is listed in the record's §9. Proximity checks are direct; add spatial indexing only when measured need appears.

**Weightlessness (SPACE-02).** In the space dimension everything but players is weightless, through mixins (code NeoForge splices into Minecraft's classes) in `spacemod.mixin`, decided from the current dimension each time and never stored on an entity. NeoForge has no events for gravity, drag or falling blocks, and `setNoGravity` would be saved with the entity and follow it out of space. Hooking Minecraft's shared code covers other mods' ordinary entities without their help; a server configuration list exempts types that should not float. Each target is tied to Minecraft 1.21.1 and must be revisited when porting; `defaultRequire` makes a target that stops matching fail at startup.

## 6. Spacecraft representation and operational states

| Configuration | Representation | What works |
| --- | --- | --- |
| Surface deployed | Ordinary blocks in a surface dimension | Everything: walking, building, machinery, fuelling, modification. |
| Flight | An assembled, movable representation that keeps the block geometry and the block-entity data it needs: one craft entity carrying the captured block states, sent once in compact spawn data (about 4 bytes a block, 200 KB for 50,000 blocks) and drawn by mod code from level render stages; seats numbered apart from the passenger list; motion decided by the server and synchronized by the game's position packets plus a synced rotation, blended by the client (recommended by the VEH-01 prototype, [report](decisions/VEH-01-flight-representation.md), tested with two players only; block-entity data comes with ASSY-01) | Seated players with cockpit view and optional exterior camera; propulsion, tanks, controls, navigation. Ordinary machinery is suspended; arbitrary third-party block entities do not tick. |
| Orbital deployed | Ordinary blocks in an anchored region of the space dimension (hypothesis; DEPLOY-01) | Walking, building, machinery. Initially allowed only when coasting in a genuinely safe orbit with suitable attitude and clearance; a bound orbit that meets a planet or atmosphere is not safe. Manoeuvring requires reassembly. Later criteria may admit stable or actively maintained trajectories, without making station-keeping part of initial deployment. |

- **Assembly and disassembly** preserve blocks, block-entity data and inventories, with no duplication, loss or overwriting of existing structures, including across interruptions and restarts (ASSY-02, V1).
- **Leaving a safe orbit.** A deployed structure that leaves its safe orbit stops its ordinary machinery and has its trajectory resolved: reassembly if manageable, otherwise a simpler emergency or destruction outcome. This edge case does not justify general moving-block simulation.
- **Stages.** A decoupler splits an assembled craft in flight into two craft (CRAFT-08). With realistic engines a lunar mission needs it ([RMAP-5](decisions/RMAP-5-planetary-missions.md) §6).
- **Physical properties.** Mass, centre of mass, thrust, propellant and collision bounds are derived from the blocks, using data-driven material defaults and fallbacks for unknown blocks.
- **Implementation references.** Study Create's contraptions (its code is MIT-licensed; its assets are not) and existing aircraft mods as references; do not adopt their code or depend on them.

## 7. Visibility, interaction and collision

Three separate responsibilities:

- **Visibility.** Craft are drawn at their actual relative astronomical positions even outside the viewer's interaction region, with a lightweight representation for distant or fast objects (REND-05, REND-06). Rendered-only and interactive representations refer to the same persistent object; a transition never shows two copies or none.
- **Local interaction.** Objects close and slow enough relative to each other share an ordinary region. The criterion is the gap between their hulls, and a prediction that coasting keeps it small for 20 s ([REGION-03](decisions/REGION-03-local-regions.md) §2). EVA, docking and moving between structures later build on this.
- **Collision.** Two simplified paths. The speed at contact decides between them, never whether the craft share a region or are loaded (REGION-03 §8):
  - *Slow contact:* simple stopping, damage or docking rules, applied to the records.
  - *Astronomical impacts:* predicted over time intervals from coarse bounds and confirmed well enough to avoid unreasonable false impacts, then resolved by destruction or a similarly simple consequence. These need no loaded chunks; an explosion is shown only if someone is watching.

  Nothing passes through craft or planets during warp. Each event is resolved by exactly one path. There is no structural deformation, fragmentation or contact simulation.

### Spacecraft appearance

Constraints for visual polish (REND-07 to REND-09). Techniques are decided by those nodes; nothing here is needed by earlier ones.

- **No vehicle models.** Appearance is derived from the player-built blocks, their states and their arrangement.
- **One appearance across configurations.** A craft looks the same as ordinary blocks, as an assembled flight representation and as a deployed structure. Connected textures and glass use adjacency in spacecraft-local geometry while assembled, so the craft's pose and nearby world blocks do not change them.
- **Cached meshes.** Geometry-dependent appearance is computed when the craft's mesh is built and invalidated by block changes. Motion alone rebuilds nothing, and polish adds no per-block entities. Time-varying effects (exhaust, blinking lights, entry glow) are drawn separately from the static mesh.
- **Other blocks stay themselves.** Connected textures and custom models apply to the mod's own blocks; vanilla and third-party blocks keep their normal appearance where practical.
- **One-way dependency.** Rendering reads synchronized state (geometry, throttle, attitude, flight conditions) and is client-side. Physics, persistence and collision never read meshes, models or effects, and a dedicated server needs none of them. Visual bounds are not collision bounds.

## 8. Trajectory prediction, events and time warp

- **One prediction and event mechanism** (CORE-04 design, CORE-07 implementation) serves navigation displays, manoeuvre planning, autopilot, warp, collision detection, rendezvous and region preparation, using the same physics as actual flight. Consumers ask for trajectory state and events rather than requiring orbital elements. Event searches work over intervals; apsides are model-specific where they exist, while closest approach, encounter, atmosphere and surface entry, impacts, and manoeuvre events are defined from the relevant trajectory and body conditions. No supported event may be skipped by a large step. The trajectory contract, the detection method and the predictability rules are in [CORE-04](decisions/CORE-04-trajectory-events-prediction.md). The implementation, its usage and its limitations are in [event-detection](event-detection.md). Manoeuvre nodes, finite burns, transfers and departure windows about one body are built on it (CORE-08), described in [manoeuvre-planning](manoeuvre-planning.md).
- **Predictability.** A coasting craft is predictable under its selected model. A craft following a validated, previously planned sequence of burns becomes predictable later (TIME-04); the simulation actually executes those burns, consuming fuel and processing events, and never teleports a craft to its planned destination. Warp is limited to intervals the provider can safely predict; adding a model does not make it warp-eligible automatically.
- **Warp stages.** Coasting warp comes first (TIME-02), then warp to events with encounter preparation (TIME-03), then planned powered-flight warp (TIME-04). New launches and changed trajectories invalidate the predictions they affect, and interrupt warp only when intervention is needed or prediction is no longer safe.
- **Outside warp, initially:** landing, proximity operations, EVA and manual flight. Launches run at normal speed, 8 to 9 minutes to orbit in most cases studied ([RMAP-5](decisions/RMAP-5-planetary-missions.md) §9); `/tick` speeds up testing, and acceleration can be added later because `core` runs on universe time.
- **Multiplayer warp** uses the sleeping model and one authoritative clock (DR-001 decision 10). Astronomical time is separate from Minecraft ticks and, where practical, the day/night cycle; Minecraft systems are not accelerated. The authoritative clock is defined in [CORE-02](decisions/CORE-02-coordinate-time-identity.md) §2.

## 9. Persistence and multiplayer

- **Independent records.** Craft, satellites and stations persist independently of players and of Minecraft entities (PERSIST-01). Unloaded craft keep propagating. Stations keep moving; their machinery follows Minecraft's normal chunk-ticking rules. Keep persisted trajectory data versioned and separable from the model implementation, so a saved state can identify its model-specific parameters or state/epoch without assuming every path is a Keplerian element set; the first schema need only support the models in gameplay then.
- **Disconnect and reconnect.** A disconnecting pilot stops giving manual input and the craft continues on its trajectory. An authorized flight plan continues. Reconnection restores the player's association with the craft and their location, or death and respawn if it was destroyed.
- **Restarts.** A restart preserves astronomical time, identities, states, and deployment and region ownership. Regions are not saved: they follow from the states of craft, structures and players as these return. Blocks of the space dimension are in its chunk files, their structure's record and every loose entity in the universe file, which is always from one moment, so a transfer cut off by a crash leaves nothing to repair ([REGION-04](tasks/REGION-04-local-region-manager.md) R6, R7, R11). Astronomical time does not advance while the server is stopped (current default; DR-001). Time, pause and identity rules: [CORE-02](decisions/CORE-02-coordinate-time-identity.md) §2 and §8.
- **Schemas.** Version persistent scientific data and migrate as schemas evolve. Never derive persisted state from client or rendering coordinates.
- **Server authority.** The server owns state. Each feature synchronizes what it needs; there is no separate generic sync framework.

## 10. Planetary surfaces, launch and landing

Decided by [RMAP-5](decisions/RMAP-5-planetary-missions.md), tested with a prototype by [WORLD-01](decisions/WORLD-01-surface-to-space.md), and amended by the [launch site and landing decision](decisions/WORLD-01-launch-site-and-landing.md).

- **Surfaces** are ordinary Minecraft terrain, in a small number of surface dimensions. Near a surface a craft's true state is its Minecraft position and velocity, it uses normal chunks, and nearby players see it.
- **Three separate heights.** The handover between a surface dimension and the space dimension is at about 3 km, because terrain cannot load at the speeds a launch reaches higher up. The atmosphere, and drag, end at 100 km. Orbit is a property of the path, not a height: a craft without enough horizontal speed falls back, and an elytra does not reach orbit. The build limit has no meaning here.
- **Handover.** Height, velocity, attitude, identity, fuel, contents, occupants and seats are kept. Each surface dimension has one site on its body, fixed for each world (the Earth's by default on the coast of Yucatán, 20.9° north, about 90.4° west), and blocks from its origin are metres from the site, so craft launched side by side stay so. The change can be hidden: clients keep the last picture until the new world is right. What the player sees of sky and space changes with height, not with the dimension.
- **Landing.** Every place in a surface dimension has one place on the globe, on the way down as on the way up. A craft that comes down near the home site arrives over the point its player picked; far from it, at the coordinates under it. It must be slow enough by the handover, then actually land: speed and tilt at touchdown decide between landed, lying on its side and destroyed.
- **Failure on entry** follows from drag and a load limit. Heat and shields stay in SYS-03.
- **Working on a surface** needs no deployment mechanism: the landed craft becomes ordinary blocks, and any part of it can be assembled again.

## 11. Interoperability and standalone gameplay

- **Resource interfaces.** At the platform boundary, use the target version's standard item, fluid and energy interfaces (for 1.21.1: `IItemHandler`, `IFluidHandler`, `IEnergyStorage`; confirmed by [PLAT-01](decisions/PLAT-01-platform-target.md), which also records how later versions replace them) and common tags. Translate at the boundary; keep internal resource operations coherent.
- **Data-driven properties.** Material properties, fuels and components are data-driven, with precedence rules and fallbacks for unknown blocks.
- **Deep compatibility** targets deployed structures and stations, and the safe preservation of machinery through assembly and deployment (INT-06), not machinery running aboard manoeuvring craft.
- **Specialised integrations** (Create, Mekanism, AE2, CC: Tweaked, Immersive Engineering) are optional, isolated so a missing mod cannot break startup, and added when real use cases justify them (phase 7).
- **Flight computers.** Programmable flight computers of the mod's own are a long-term requirement; CC: Tweaked is an optional integration.

## 12. Verification and observability

Verification is proportional to risk; the levels and workflow are in [docs/verification/README.md](verification/README.md), and each node's level is in the roadmap.

- **Foundational physics and numerics** (propagation, powered flight, frames, events): independent verification against independent expected values (V1; V2 for CORE-01).
- **Duplication, loss and silent corruption risks** (persistence, region transitions, assembly, deployment, warp): strong targeted tests and an independent suite (V1).
- **Ordinary gameplay features:** development tests (game tests where the behaviour is in-game) and review (V0).
- **Placeholders, recipes and prototypes:** lightweight; prototypes are judged by their reports.
- **Architecture checks.** The core's independence from game classes is enforced by the build (PLAT-02).
- **Diagnostics.** Debug commands and concise telemetry (time, state, events, region assignments) designed for actual debugging.
- **Performance.** Measure before optimising: loaded and unloaded craft, chunk and entity cost of regions, propagation and prediction cost, network traffic.

Release claims rest on tests of the claimed feature, version and integration; tests not run are not passing tests.

## 13. Superseded assumptions

| Earlier assumption (2026-12-13) | Now |
| --- | --- |
| The headless simulation is the first deliverable; gameplay waits for platform and spacecraft risks to be retired. | Get the mod running early; deliver playable vertical slices with prototypes for specific questions (roadmap). |
| Third-party machinery should work aboard moving craft; choose between backing-space projection, moving sublevels and entity assembly by a common protocol. | Machinery is suspended in flight and works in deployed structures; the flight configuration is an assembled representation (VEH-01, ASSY-01) and deployment uses anchored regions (DEPLOY-01). |
| Real-scale spherical planets and seamless surface-to-space continuity are long-term requirements to plan for. | Surfaces and space use separate representations with a simplified transition; exact geography is not required. |
| A time-warp policy and a synchronization design must be written before implementation. | The requester set the warp policy (DR-001); synchronization is a constraint applied per feature. |
| Rigid-body attitude dynamics, inertia tensors, atmosphere and thermal models in the first mission. | Commanded rotation first; atmosphere and heat are simplified and come with planetary missions or later. |
| A minimal second-version port should be validated early. | Deferred; not a prerequisite for initial gameplay. |

## 14. Open decisions

- The assembly procedure (ASSY-01). The flight representation and its synchronization were settled for two players by VEH-01 ([report](decisions/VEH-01-flight-representation.md), §6); what remains open from it is behaviour with more players, a real network and slower frame rates, and how riders are moved when a craft's pose is set in one step (docking, teleporting).
- Event-location tolerances, the search margin and its work limit (CORE-07). The prediction interface, detection method and predictability rules for warp are settled by [CORE-04](decisions/CORE-04-trajectory-events-prediction.md), which lists what else remains open.
- The safe-orbit margin and what happens to deployed structures that leave a safe orbit (DEPLOY-02).
- How a deployed structure's attitude is reconciled with the block grid (DEPLOY-01; [CORE-02](decisions/CORE-02-coordinate-time-identity.md), open questions).
- The exact height and speed limits of the change between surface and space. [WORLD-01](decisions/WORLD-01-surface-to-space.md) showed that the change can be hidden and proposes limits; WORLD-04's spec sets them.
- Gameplay questions listed in DR-001.

Resolve these with small prototypes, measurements and explicit trade-offs.

## 15. Long-term orbital physics and navigation compatibility

The goal remains a playable Minecraft mod with selective realism, not a general-purpose astrophysics simulator. The following capabilities are future directions and compatibility constraints for their owning roadmap nodes; they do not expand current demonstrations or authorize implementation ahead of dependencies.

| Capability | Architectural direction and owner |
| --- | --- |
| Earth–Moon mission | CORE-05 supplies a playable patched-conic or equivalent baseline for departure, lunar arrival/insertion and flyby. At a central-body/model transition, convert at one epoch and preserve the physical position and velocity; do not make a boundary crossing a state reset. |
| Prediction, events and navigation | CORE-04 separates consumers from a particular propagation method with a minimal trajectory-at-time contract and predictability/validity information. CORE-07 searches intervals and uses model-appropriate event definitions. CORE-08 plans against predicted moving target states, while initially implementing only its basic transfers and departure windows. This boundary must not require every trajectory to expose Keplerian elements. |
| Regions and maintained stations | REGION-03 / REGION-04 allow the local origin to follow any supported reference trajectory, with position and velocity evaluated at a common instant. DEPLOY-02 retains a simple safe-coasting-orbit check initially; PERSIST-01 and later RMAP-1 / ORB-04 can evolve station records and deployment criteria to support stable or actively maintained paths. A station-keeping controller or Lagrange station is not required now. |
| Lagrange points and higher fidelity | SOL-06 investigates restricted three-body dynamics first as a potentially sufficient gameplay model for libration/halo orbits and station-keeping. Preserve analytical two-body propagation for arcs where it is sufficient. Consider general N-body or galactic dynamics only after a concrete gameplay need and measured trade-off. |
| Solar-system transfers and celestial data | CORE-08's later extension and SOL-01 use moving planetary ephemerides for transfer windows and influence transitions when those gameplay needs are scheduled. DATA-01 allows position, velocity, epoch, model/provenance and system-membership data to grow beyond the initial Sun–Earth–Moon catalog. |
| Interstellar and multiple-star systems | STAR-01 defines system-local frames and transformations between moving stellar systems, accounting for relative positions and velocities at departure and arrival. Constant-velocity stellar motion is an acceptable first approximation. Keep room for multiple-star membership and ephemerides, but defer binary dynamics and galactic evolution unless gameplay justifies them. |

**Needed now:** no production-physics change. The small architectural action is the consumer-facing trajectory contract of [CORE-04](decisions/CORE-04-trajectory-events-prediction.md), which avoids conic-specific prediction/event APIs; upcoming CORE-05 must preserve state across patched-conic transitions. These reduce the risk of replacing navigation, event, warp and region consumers later.

**Document for upcoming nodes:** CORE-07's interval event semantics; CORE-08's use of moving state predictions; REGION's general reference trajectories; DEPLOY-02's explicitly initial safe-orbit rule; SOL-06's restricted-three-body-first investigation; and the DATA-01 / STAR-01 multi-system frame and data requirements.

**Safely deferred:** implementing general numerical multi-body propagation, halo-orbit control, station-keeping, rotating local regions with non-inertial gameplay effects, binary-star dynamics, and galactic motion. None is needed for the initial Earth–Moon gameplay path, and none should displace the existing analytical two-body engine.
