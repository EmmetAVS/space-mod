# Background for DEPLOY-01: how craft and stations physically exist

Written 2026-12-31 by the roadmap session, from a review the requester asked for. It is input for DEPLOY-01's planner, **not a decision record**: nothing here is approved except what [the roadmap](../roadmap.md) states and what "The requester's direction" lists. Where it differs from the roadmap or an approved spec, those win.

## The requester's direction

- The aim is close to unrestricted, emergent play within physics, Minecraft and computing limits: craft and stations of any shape, people walking, building and running modded machinery aboard a craft under thrust, spacewalks between moving craft, stations joined from separately launched parts, craft abandoned and recovered, unattended logistics. Not all of it is needed at first; each step should be playable.
- "I am considerably less willing to permanently restrict gameplay because an initial implementation is easier." A first-version limit is acceptable if there is an affordable way to remove it. State which limits are permanent.
- Working aboard during powered flight is a goal. This reverses [DR-001](DR-001-revised-product-direction.md) decision 4 in direction; DR-001 and the vision stay as written until the requester approves the record DEPLOY-01 proposes.
- Sable may become a dependency only if it is needed. That it is complex, and has defects the project cannot control, must be weighed.
- Challenge assumptions, the requester's included. Label evidence as implemented, demonstrated, documented intent or inferred.

## Conclusions of the review

1. **Keep the regions.** Separately launched groups meeting, sharing a space and parting is the hardest part to replace, and REGION-04 already does it.
2. **Drop the split between craft and stations.** One kind of object ("construction") with one lasting ID. An architect agent asked without being shown our design reached the same answer, and the same rule for joining: blocks join losslessly only at quarter turns and whole-block offsets; any other angle needs a port.
3. **Two candidates are left** for the physical form, both on top of regions, orbits and saved records.

| | Ship-frame region (tried first) | Sable bodies inside our regions (fallback) |
| --- | --- | --- |
| Idea | The construction is ordinary blocks at rest in its own region, whose frame follows its thrust and turning. A visitor in contact range uses the present craft entity. Docking places the visitor's blocks into the host's grid | Every construction is a Sable sub-level: blocks in a far plot, shown at a pose with rigid-body physics |
| For | Standalone; vanilla blocks, loading by chunk, suits factories; blocks never leave their grid, so the open question of attitude against the grid (architecture §14) goes away | Contact, joints and splitting exist; spacewalks beside an accelerating craft come naturally |
| Against | Contact between constructions is limited; a visitor's machinery pauses in contact range; changing craft can roll the view; thrust and rotation must be applied to people and things floating nearby | See "Sable" below |
| Unproven | Whether it feels right, above all when turning or stepping outside | Whether our reference machines, region hand-over and a 100,000-block station work |

The requester accepted ship-frame as the default. On freedom alone the review leaned towards Sable; standing alone, large factories and control over defects decided for ship-frame.

An earlier recommendation, that undocked craft never touch each other, was **withdrawn**: it may be a first-version limit, not a permanent one.

## Ideas worth trying in the prototype

- When the host accelerates, subtract its velocity change from everything loose in its region. PlanetShine does this for entities, players and ships (`OrbitHostSpace.OnGameTick`, `ShipHostSpace.onPhysTick`). Turning needs an equivalent, which PlanetShine was not seen to have for floating things.
- Someone drifting beyond a set distance gets their own coasting region, as REGION-04's floating players do today.
- A region whose origin is its construction needs no recentring. Recentring stays for regions without one.
- ASSY-01's lossless transfer is the likely base for docking. It is lossless at upright quarter turns; laying blocks on their side is not.
- Watch the save format: today a structure's record holds a coasting orbit and no attitude, spin, mass or thrust (`universe/StructureRecord.java`), and `RegionFrame` uses fixed axes. At review time `RegionFrame` was used by 8 non-test files of `mod` and `CoastingOrbit` by 19. `ShipFrame` and `ShipState` in `core` already carry attitude and angular velocity.

## Why the other architectures were set aside

- **Fixed astronomical sectors (Orbitalis).** Objects move through the sector at orbital speed. At our real scale that is about 7.7 km/s, 385 blocks per tick. Orbitalis uses a small scaled system; about 12 blocks per tick there is our estimate, not its figure.
- **Shared orbital instances (Cosmonautics).** All objects in one share a velocity, changed by the mass-weighted mean of what they apply, and outward motion is cancelled near the edge. No code was found that joins two instances.
- **Our own moving-block physics engine.** Rejected as too large.
- **Separate dimension per craft.** Touching or seeing another craft needs a stand-in, and joining needs merging levels.

## Sources read

Source reading only; none of it was run. "Not found" means not found by search, not proven absent.

| Project | Revision | Licence | Findings |
| --- | --- | --- | --- |
| NythicalNorm/PlanetShine | `2079322` | Apache-2.0 | Host spaces centred on a ship or player, 16,000 blocks apart. Members can leave and a new host can take over. No code found that joins two host spaces, so no rendezvous of separate launches |
| ProgradeTeam/Create-Cosmonautics | `2d51958` | GPL-3.0 | `SpaceTransitionHandler` claims a new instance for each arriving ship; `SubLevelPhysicsSystemMixin` cancels motion at the edge |
| CertifiedBadIdeas/Orbitalis | `c7728aa` | Apache-2.0 | Sectors as dimensions, optional Sable 2.0.7. Has a test of two ships colliding; no rendezvous test found. Transfers use a journal (PREPARED, COMMITTED, DONE), limited to 25 plot chunks and 64 blocks per axis. Vacuum chunks without content are not saved: useful only if save size is a measured problem |
| NythicalNorm/VoxelSpaceProgram | `f8909e5` | Apache-2.0 | Leaves orbits and ships to PlanetShine |
| ryanhcode/sable | `ddc665e` | PolyForm Shield | See below |

**Sable.** Read in source: a plot is 128 × 128 chunks, 2,048 blocks a side; a construction is saved and unloaded as one unit, together with those it depends on; splitting is automatic; fixed and rotary constraints exist; `teleport` sets a body's pose, so moving between regions may need no block moves. No call was found that merges two bodies. From its repository and issue tracker on 2026-12-31: releases for 1.21.1 only; about 1,090 open issues, among them duplicated items (#1226, #1249, #1532), Mekanism and AE2 faults (#971, #1012, #1253, #1222, #1255) and crashes in native code (#950, #1348). Issues are reports, not confirmed defects. The licence forbids competing products; ask its owner before depending on it. **Not checked:** its physics code in depth, performance with large bodies, crash safety of its files. If it is used, our orbit record and its body files are two stores that must agree; Orbitalis matches them with a token per snapshot.

## Scenarios used to compare

Independent rendezvous; a spacewalk while the craft accelerates; two stations built apart and then joined; a factory with a docking freighter; fleets that part; a pass at high relative speed; a kill during a transfer; a server running for a long time; behaviour nobody planned. In every option, machinery stops while its chunks are unloaded.

## What would change the conclusions

- Working aboard stays disorienting or unreliable after one redesign.
- Contact limits of ship-frame turn out to be permanent and unacceptable to the requester.
- Sable passes the same scenes and is clearly better, with its costs as a dependency weighed.
- If both fail, the present plan (seated flight, deployment in a safe orbit) stands.

Changing after ASSY-02 has shipped is costly, because players' saves depend on it. The outcome to guard against is not a clear failure but a result that mostly works.

## ASSY-02's draft

The draft of 2026-12-26 on its node branch is held. To revise: it retires the craft's ID on disassembly (R4), refuses regions of the space dimension (R2, R4), and has a costly system for blocks that end up on their side (R5), which may no longer be needed. Useful in any case: choosing what to assemble, the lossless transfer, the seat block and crash recovery.
