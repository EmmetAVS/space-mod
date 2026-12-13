# Project vision

Status: initial product direction. This document defines what the project is trying to achieve, not a commitment to implement every feature in the first release.

## Purpose

Build an original, standalone Minecraft space simulation mod in which players can progress from terrestrial industry to a spacefaring civilization. Spaceflight should involve engineering spacecraft, planning trajectories, managing resources and establishing infrastructure rather than selecting a destination from a menu.

Minecraft supplies the construction, exploration and survival experience. The mod supplies a coherent astronomical and physical environment in which that experience can extend beyond Earth.

## Design principles

### Physics-driven gameplay

- Spacecraft are constructed from blocks. Their mass, propulsion, fuel, attitude and other physical properties should follow from their construction.
- Orbit, interception, rendezvous and interplanetary transfer should depend on position, velocity, gravity and time. Pointing a ship at a destination should not substitute for trajectory planning.
- Launch windows, delta-v, thrust, staging, landing and eventually reentry, thermal management, power and life support should create meaningful engineering trade-offs.
- Progression should primarily emerge from engineering capability and resources, not arbitrary planet-access or rocket-tier restrictions.
- Realism should remain playable through understandable instrumentation, planning tools, automation and time acceleration. Assistance may simplify planning without silently discarding the underlying orbital mechanics.

### A scientifically grounded universe

- Long-term ambition: reproduce the observable astronomical universe as faithfully as feasible, at real scale where practical.
- Use real astronomical observations and physical properties when reliable data exists: planetary and lunar positions, orbital parameters, stellar catalogs and planetary terrain datasets.
- Clearly distinguish observed data, modeled approximations and procedurally generated content. An exact replica of the entire universe is impossible; unknown regions should be plausible, deterministic approximations rather than presented as observations.
- Generate detailed terrain and other expensive representations only where needed. Preserve the relationship between local block-scale environments and astronomical distances.
- Begin with the Earth–Moon system, expand to the solar system, then consider stellar and interstellar environments. Do not require a galaxy simulation for the first playable release.

### A continuous, persistent universe

The universe should feel like a continuous, persistent physical environment rather than a collection of disconnected dimensions. These are long-term requirements, not requirements for the initial milestone.

- Planets, moons, asteroids, spacecraft and stations have continuously evolving astronomical positions.
- Players can observe other objects moving relative to them, rendezvous with spacecraft, dock and interact physically.
- Players can control spacecraft manually or through programmable flight computers. The mod provides these computers itself; CC: Tweaked is an optional integration.
- Celestial rendering reflects the underlying simulation rather than independently scripted animations.
- Minecraft terrain can remain stationary in its local reference frame while its corresponding celestial body moves astronomically.
- Aim for seamless spatial continuity wherever technically feasible, with dimension transitions only where necessary.

### Standalone and interoperable

The mod must be playable without installing another gameplay mod. It should also fit naturally into an existing industrial modpack. Players should be able to extend their existing factories, energy systems, resource networks and computers into space rather than rebuild an entirely separate technological progression.

Prioritize interoperability with widely used industrial and automation mods, including Create, Mekanism, Applied Energistics 2, CC: Tweaked and Immersive Engineering, where their supported versions and APIs permit it.

Support three progressively harder levels of compatibility:

1. Coexistence: mods can run together without known critical conflicts.
2. Interoperability: machinery and components exchange supported resources and information through shared interfaces.
3. Deep integration: third-party machinery functions aboard moving ships, space stations and in extraterrestrial environments where feasible.

Use established interoperability standards and shared resource tags first. Add specialized optional integrations where shared standards are insufficient. Unknown blocks should have sensible, data-driven fallback physical properties. Do not claim universal compatibility or imply that every third-party block is safe aboard a moving spacecraft without testing.

### Original, maintainable implementation

Study existing space mods, moving-block systems, simulation engines and their documented limitations. Develop an original implementation rather than copying or making another gameplay mod the foundation of the project. Respect third-party licenses, attribution and dataset terms. General-purpose libraries and standard platform APIs may be used where they reduce unnecessary work.

Favor long-lived, widely adopted Minecraft modding targets. Keep scientific logic and game-independent rules separate from version-sensitive game integration so future ports are practical. Compatibility and portability are design goals, not guarantees that every game version or mod loader will be supported.

## Intended player experience

| Milestone | Player capabilities |
| --- | --- |
| Early spaceflight | Manufacture propellant and spacecraft components, launch satellites, reach stable orbit. |
| Orbital infrastructure | Plan burns, rendezvous, dock, construct stations, operate reusable craft. |
| Lunar operations | Transfer to the Moon, land, establish infrastructure and return or sustain operations. |
| Solar-system industry | Extract resources, manufacture propellant off Earth, establish colonies and automate logistics. |
| Interstellar exploration | Investigate physically motivated advanced propulsion, long-duration voyages and settlement of other systems. |

These are product milestones, not prescribed technology trees. The ordering may evolve as implementation and playtesting reveal what works.

## Initial scope and success criteria

The first engineering deliverable is a headless, independently testable orbital simulation core. This is not yet a playable mod. A useful early gameplay milestone is an original block-built spacecraft that can launch, establish orbit, plan a lunar transfer, land and return, with a manageable time-acceleration experience.

Before expanding content substantially, demonstrate that the core is physically coherent within documented approximations, that the spacecraft representation can support ordinary block behavior and selected third-party machinery, and that a minimal platform port is feasible. These are risk-reduction milestones, not prerequisites for writing the first simulation code.

A successful early release should be fun to use, understandable without expert aerospace knowledge, verifiable against independent expectations and sufficiently maintainable to extend without replacing its foundations.

## Non-goals for the first release

- Exhaustive modeling of every celestial body or astrophysical process.
- Full general relativity, fluid dynamics or structural finite-element simulation.
- Universal support for every Minecraft version, mod loader and third-party mod.
- Complete interstellar progression or a fully developed industrial economy.
- Mandatory dependence on Create, a moving-block gameplay mod or another space mod.

See [architecture.md](architecture.md) for system boundaries, implementation hypotheses and the order in which technical risks should be retired. Task-specific specifications live in `docs/tasks/`.
