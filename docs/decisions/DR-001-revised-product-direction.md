# DR-001: Revised product direction (2026-12-14)

Not tied to one roadmap node. It records the requester's revised direction, which reshaped [vision.md](../vision.md), [architecture.md](../architecture.md) and the [roadmap](../roadmap.md). This record keeps three lists apart: decisions the requester has made, architecture hypotheses still to be tested, and gameplay questions deliberately left open. Later records may supersede individual items; they link back here.

## Context

The first roadmap (2026-12-13) assumed that high physical fidelity and deep moving-block compatibility had to be settled before gameplay. It placed a headless simulation, a spacecraft-representation study across three architectures, and many design nodes before anything ran in Minecraft. The requester judged that this overestimated the fidelity needed and underestimated the value of playable results early.

## Decisions (requester)

**Product**

1. The project is a Minecraft mod that makes realistic spaceflight possible. It is not a space simulator embedded in Minecraft. Minecraft keeps construction, interaction, blocks, inventories, machinery and local environments. The mod provides a persistent, physically coherent astronomical universe.
2. Space is a playable environment. Players build full-size craft from blocks, walk inside, sit in seats, fly to orbit, look out of real windows (or use an exterior camera while remaining aboard) and meet other players' craft at physically meaningful relative positions.
3. **Selective realism.** The following stay realistic:
   - orbital mechanics;
   - astronomical distances and scales;
   - celestial motion;
   - positions, velocities and frames;
   - thrust, mass and fuel;
   - trajectory planning;
   - persistent craft;
   - physically meaningful launch, insertion, transfer and descent.

   The following are simplified:
   - structure;
   - collision response;
   - attitude dynamics where appropriate;
   - atmosphere and heat;
   - surface geography;
   - industry;
   - docking contact;
   - local gravity.

   Do not pursue aerospace-grade precision without a specific justification. CORE-01's approved contract stays binding until revised by change request.
4. **Three operational configurations.**
   - *Surface deployed:* ordinary blocks, everything works.
   - *Flight:* an assembled, movable representation that keeps the block geometry and the necessary block-entity data. Players stay seated, and only flight-critical systems work. Ordinary machinery is suspended, and arbitrary third-party block entities do not tick while the craft manoeuvres.
   - *Orbital deployed:* a restored, working block environment, allowed only in a genuinely safe orbit while coasting with clearance. Manoeuvring requires reassembly.
   - *Stations:* treated as persistently deployed structures.
   - *Leaving a safe orbit:* a deployed structure that leaves one stops its machinery and its trajectory is resolved, by reassembly or by a simpler emergency or destruction outcome. This edge case does not justify general moving-block simulation.
5. **Design and failure.** Mass, thrust, propellant, efficiency, controls and collision bounds follow from construction. Missions can fail. Crashed craft are not restored upright. Assembly and deployment never duplicate, lose or overwrite blocks or inventories.
6. **Coordinates.**
   - Astronomical, body-fixed, local-region, ship-local and native Minecraft coordinates are explicitly distinct.
   - Minecraft coordinates keep their usual meaning, and astronomical navigation is shown separately.
   - The native world does not span the solar system.
   - There are no dimensions per craft, player, station or encounter; a few extra dimensions for planetary surfaces are acceptable.
7. **Sparse universe.** Craft, satellites and stations exist as compact persistent astronomical state whether or not they are loaded. Minecraft environments are allocated only for actual gameplay, and empty space has no chunks. Ordinary Minecraft entity tracking and chunk loading are preferred over replacements.
8. **Visibility, interaction and collision** are separate responsibilities.
   - Craft are visible at their true relative positions even outside the viewer's interaction region.
   - Close, slow craft share an ordinary interaction region.
   - High-speed impacts are computed by the simulation over time intervals and resolved by destruction.
   - Slow contacts use simple local rules.
   - No event is resolved twice, and no craft passes through another or a planet during warp.
9. **Time warp is core gameplay.** There is one shared predictor for navigation, planning, autopilot, warp, collisions, rendezvous and region preparation, using the same physics as actual flight. Coasting warp comes first, then warp to events, then planned powered-flight warp that really executes the burns. Landing, proximity operations, EVA and manual flight stay outside high-speed warp at first.
10. **Multiplayer warp** follows the sleeping model:
    - a single authoritative clock;
    - one proposal at a time, which every online player must accept;
    - players who join during an approved warp are subject to it;
    - offline players do not vote;
    - anyone may request a stop;
    - actions that break predictability are restricted or end the warp;
    - there are no per-player timelines.

    Astronomical time is separate from Minecraft ticking and, where practical, from the day/night cycle. Machinery, crops and mobs are not accelerated.
11. **Persistence.** Craft persist independently of players and are not invulnerable while their owner is offline.
    - Manual flight stops taking input on disconnect, and the trajectory continues.
    - An authorized flight plan continues.
    - Reconnection restores the player's association with the craft; if the craft was destroyed, death and respawn rules apply.
    - Unloaded craft keep propagating. Stations keep moving, and their machinery follows normal chunk-ticking rules.
    - A restart preserves time, identities, states and region ownership.
    - Astronomical time does not advance while the server is stopped, unless a later decision changes this.
12. **Planets.**
    - Surfaces are ordinary terrain.
    - Space begins at a physical flight threshold, not the build limit; an elytra with fireworks does not reach orbit.
    - Reaching space does not mean orbit, so a suborbital craft falls back.
    - There is no spherical-planet or latitude/longitude mapping requirement.
    - A valid descent trajectory leads to a player-chosen landing region, followed by a real landing that can fail.
    - Identity, cargo and occupants are preserved.
13. **Gravity, docking, satellites.**
    - Weightless by default in orbit and in deployed structures; artificial gravity comes later from a mechanism or a setting.
    - Docking is a later feature: attachment points, alignment and velocity checks, snapping, and a persistent attachment that keeps the craft identities.
    - Satellites are required. They reuse the identity, propagation, persistence and collision of uncrewed craft; payload gameplay comes later.
14. **Modularity** means avoiding needless coupling. It does not mean building future abstractions in advance. Moving-block compatibility with many third-party mods and a second Minecraft version are not prerequisites for initial gameplay.

**Process**

15. The roadmap is organised as playable vertical slices with prototypes for specific questions. Verification is proportional to risk, and model capability tiers are recommended per node and role.

## Architecture hypotheses (to be tested, not decided)

| Hypothesis | Tested by |
| --- | --- |
| The flight configuration can be an entity carrying captured block data, much as Create's contraptions are (Create's code is MIT-licensed; its assets are not), with seated players and an exterior camera. | VEH-01 |
| One shared void dimension can host dynamically allocated local regions built from ordinary chunks. | SPACE-01, REGION-01 |
| A local region whose origin follows its occupants' common astronomical motion lets craft moving fast relative to Earth but slowly relative to each other interact normally. | REGION-01 |
| Separately allocated regions can merge and split with hysteresis while preserving identity, position, velocity and occupants, including across restarts. | REGION-02, REGION-03 |
| A lightweight proxy rendered from authoritative state can show craft outside the interaction region and hand over without duplicates. | REND-05 |
| A deployed station can anchor a persistent region that visiting craft move into, so the station's blocks never move. | DEPLOY-01 |
| A deployed structure can be stored in that anchored region with no special simulation while its orbit is safe. | DEPLOY-01, DEPLOY-02 |
| Interval-based event detection over coarse bounds catches every relevant impact and encounter at any warp rate without unreasonable false positives. | CORE-04, CORE-07, IMPACT-01 |
| Bounded physics acceleration or assisted ascent keeps launches reasonably short. | RMAP-5 (phase 6) |

Background that motivated these hypotheses, not yet verified here (the prototype nodes check what they rely on):
- Kerbal Space Program propagates distant vessels "on rails" and limits time warp under acceleration.
- Space Engineers splits physics into clusters near local origins.
- Orbital libraries detect events by the sign changes of a function sampled at a bounded interval.

## Deferred gameplay questions

- Structural materials, reinforced windows, heat shields, unsuitable exterior materials (such as wool) and data-driven material compatibility. Recorded for SYS-03; not prerequisites.
- The safe-orbit margin, how a deployed structure leaving a safe orbit is resolved, and when a structure is too large to reassemble.
- What happens to players aboard a destroyed craft; what happens on reconnection after destruction.
- Landing-region choice: user interface and limits, and how far an arrival can be from the departure region.
- Whether long launches use bounded physics acceleration, assisted ascent or both.
- Warp consent with idle (AFK) players and very large servers.
- The artificial-gravity mechanism.
- Satellite payload functions (communications, navigation, surveying).
- Survival progression and recipes.

## Proposals made in this revision that need requester approval

These are reversible defaults chosen to keep the roadmap concrete; each can be changed by editing the roadmap or the relevant node's task spec.

1. **Phase demonstrations.** The DEMO-1 to DEMO-6 criteria, as written in the roadmap.
2. **Placeholder flight before player-built craft.** DEMO-2 uses a fixed placeholder craft with fixed mass, thrust and fuel; player-built craft arrive in phase 4.
3. **Attitude control.** Initial attitude control commands a rotation directly, with no rigid-body attitude dynamics (CTRL-01; SHIP-04 superseded).
4. **CORE-02 conventions.** CORE-02 is a short conventions record with no dependency on CORE-01's completion, so it can start now.
5. **Moving-block study dropped.** The three-architecture study (MOVE-01 to MOVE-05) is replaced by VEH-01, REGION-01 and DEPLOY-01, because machinery no longer runs aboard flying craft.
6. **Deferrals to phase 7.** The optional-mod test matrix (PLAT-04), the second-version port (PLAT-05) and the celestial data pipeline (DATA-01) move to coarse phase 7. PLAT-01's approved spec still names a secondary port candidate; that remains useful evidence and is unchanged.
7. **Persistence.** Persistence arrives in phase 3 (PERSIST-01), not phase 2: DEMO-2 does not require save and reload of the craft's orbit beyond the clock.
