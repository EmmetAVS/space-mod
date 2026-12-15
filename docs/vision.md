# Project vision

Status: revised product direction (2026-12-14), superseding the initial vision of 2026-12-13. The established decisions behind this revision, with the questions still open, are in [DR-001](decisions/DR-001-revised-product-direction.md). This document says what the project is trying to achieve. It is not a commitment to build every feature in the first release.

## Purpose

Build an original, standalone Minecraft mod that makes realistic spaceflight possible. It is a mod for Minecraft, not a space simulator built inside it.

Minecraft remains responsible for construction, ordinary player interaction, blocks, inventories, machinery and local environments. The mod provides a persistent, physically coherent astronomical universe in which those things can exist. Space is a real, playable environment, not a cutscene, an animation between places or a destination menu.

## The core experience

- Build a full-size spacecraft from Minecraft blocks, walk around inside it and sit in a pilot or passenger seat.
- Launch, fly and reach a physically meaningful orbit.
- Look out of the cockpit windows at planets, moons, stars and other players' spacecraft. Switch to an exterior camera while still physically aboard.
- Plan trajectories, manoeuvres and transfers, and use time acceleration instead of waiting through long journeys.
- In a safe orbit, turn the spacecraft back into a working block environment: leave the seat, build and run machinery.
- Build stations, launch satellites, visit other craft, and eventually establish infrastructure beyond Earth.

For example, two players can launch separately, manoeuvre into similar orbits, approach each other and see each other's craft through their windows at physically meaningful relative positions. That experience comes before niche simulation fidelity.

## Design principles

### Selective realism

Realism goes where it creates gameplay:

- orbital mechanics;
- astronomical distances and scales;
- celestial motion;
- positions, velocities and reference frames;
- thrust, mass, fuel and trajectory planning;
- persistent spacecraft and satellites;
- physically meaningful launch, orbital insertion, transfer and descent.

The following are simplified:

- structural mechanics;
- collision response;
- attitude dynamics (where appropriate);
- atmosphere and heat;
- planetary surface geography;
- industrial progression;
- docking contact;
- local gravity.

Precision should be what reliable gameplay needs, not aerospace-grade, unless a specific need justifies more.

### Spacecraft are real block structures, and design matters

A spacecraft exists independently, at full size, built from ordinary blocks. Players never become the rocket or a rocket model. A craft has three operational configurations:

- **Surface deployed:** ordinary blocks. Machinery, inventories and construction all work.
- **Flight:** the craft is assembled into a movable form that keeps its block geometry and the block data it needs. Players stay seated. Propulsion, tanks, controls and navigation work; ordinary machinery is suspended.
- **Orbital deployed:** in a genuinely safe orbit, the craft becomes a working block environment again. Manoeuvring requires reassembly. Stations are structures that stay deployed.

Mass, thrust, propellant, engine efficiency, controls and collision bounds follow from what was built. Missions can fail: too little fuel or thrust, a wrong trajectory, unsuitable materials or a poor landing can strand or destroy a craft rather than being prevented. Assembly and deployment never duplicate, lose or overwrite blocks or inventories.

### Spacecraft look like vehicles

A player-built craft should look like one cohesive vehicle, not a collection of individually textured cubes: hull surfaces run continuously across blocks, glass joins into large unobstructed cockpit and observation windows, and engines, tanks, controls and heat shields have their own models. Exhaust and thrusters show what the craft is actually doing, interiors are lit, and entering an atmosphere is something to see. Advanced Rocketry and Create are inspirations; the visual identity and assets are original and stay within Minecraft's block-based aesthetic.

Appearance never restricts construction: there are no predefined vehicle models. Early craft are deliberately placeholders, and visual polish does not hold up the playable demonstrations.

### A sparse, persistent, shared universe

- The universe is three-dimensional and astronomically scaled. Minecraft's native coordinates keep their ordinary meaning for building, commands and machinery; astronomical navigation is shown separately.
- Spacecraft, satellites and stations keep existing and moving whether or not anyone is near them, and whether or not their owners are online. A disconnected player's craft can still be met, or destroyed.
- Minecraft environments are created only where gameplay happens. Empty space needs no chunks.
- Objects are visible where they really are. Objects close enough and slow enough relative to each other share an ordinary Minecraft environment in which players can interact.
- Time warp is part of the game: players should not wait an hour to reach orbit or months to reach another planet. In multiplayer, everyone online agrees to warp, as with sleeping. Warp moves the astronomical universe, not crops, mobs or machinery.

### Planets

Planetary surfaces remain ordinary Minecraft terrain. Reaching space requires a real ascent: crossing a physical threshold is not reaching orbit, and an elytra is not a spacecraft. Arriving at a planet requires a physically valid descent, after which the player chooses where to land and must actually land. The project does not require spherical planets or an exact mapping between orbital position and Minecraft geography.

### Standalone and interoperable

The mod must be playable without any other gameplay mod, and it should fit naturally into existing industrial modpacks. Players should be able to extend their factories, energy systems, resource networks and computers into space.

- Use standard item, fluid and energy interfaces and shared resource tags first. Add specialised optional integrations (for example Create, Mekanism, Applied Energistics 2, CC: Tweaked, Immersive Engineering) where real use cases justify them.
- Deep compatibility focuses on deployed structures and stations, and on safely preserving machinery through assembly, flight and deployment. Arbitrary third-party machinery does not run aboard a manoeuvring craft.
- Unknown blocks get sensible, data-driven fallback properties. Never claim compatibility that has not been tested.

### Original, maintainable implementation

Study existing mods, simulation engines and their documented limitations, and respect their licences. Build an original implementation; general-purpose libraries and standard platform APIs are welcome. Keep the scientific core independent of Minecraft so that game integration stays replaceable. Favour long-lived modding targets; portability is a goal, not a promise.

## Milestones

| Milestone | Player capabilities |
| --- | --- |
| Playable space | Sit in full-size craft in space, look out of the windows, see other players' craft and the sky. |
| Orbital flight | Burn to change orbit, read instruments, run out of fuel. |
| Encounters | Meet other players' craft in orbit; see fast craft pass; collide. |
| Custom craft and stations | Build your own craft, fly it with its real properties, deploy it in a safe orbit and work inside. |
| Navigation and warp | Plan transfers and rendezvous; warp together to events. |
| First lunar mission | Launch, transfer, land on the Moon, deploy and return. |
| Expansion | Docking, satellites, stations, survival systems, industry, integrations, further planets, eventually other star systems. |

The first playable release aims at the first lunar mission. The expansion milestones are long-term ambitions, not commitments. The [roadmap](roadmap.md) turns the milestones into demonstrations and work.

## Long-term ambitions

- Grow from the Earth–Moon system to the solar system and, much later, stellar and interstellar environments.
- Use real astronomical data where it is reliable, keeping observed, modelled and generated content clearly apart.
- Provide programmable flight computers of the mod's own, with CC: Tweaked as an optional integration.
- Make resource extraction, off-world manufacturing and logistics part of play.

## Non-goals for the first release

- Aerospace-grade precision, N-body dynamics, structural, fluid or thermal simulation, and general rigid-body contact simulation.
- Spherical planets or accurate global geography.
- Free movement inside a craft during active flight, and arbitrary third-party machinery running aboard a manoeuvring craft.
- Independent player timelines, or advancing astronomical time while the server is stopped.
- Universal support for every Minecraft version, mod loader or third-party mod, or a second supported version.
- Mandatory dependence on Create, another moving-block mod or another space mod.

## Superseded

The initial vision (2026-12-13) made a headless orbital simulation the first deliverable and required moving-block compatibility with third-party machinery aboard flying craft before gameplay. Both are superseded. CORE-01's headless propagator remains in use as the orbital core, and its approved contract is unchanged.
