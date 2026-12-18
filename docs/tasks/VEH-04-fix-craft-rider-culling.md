# VEH-04: Fix craft rider culling

Roadmap node: **VEH-04** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They restate the roadmap's "Done when" for VEH-04 and do not loosen it.

## Contract documents

None.

## Objective

At high speed, a seated player's own model flickers in the third-person front view. The craft's hull, the first-person view and the side views are fine. The likely cause, from reading the code and not yet verified, is that the client culls the rider with the rider's current-tick bounds while the rider is drawn between the previous and current positions. VEH-03 fixed the same defect for the craft's hull. This node fixes it for the rider, after confirming the cause.

## Terms

- **Rider:** a living entity seated in a `CraftEntity` (its passengers, as `CraftEntity.positionRider` places them).
- **Drawn position:** where the rider's model is drawn in a frame, interpolated between the rider's previous and current positions for that frame's partial tick.
- **Culling:** the client skips drawing an entity whose bounds are outside the camera frustum. The bounds are the entity's `getBoundingBoxForCulling()` in the Minecraft version this mod builds against.

## Requirements

### R1. Cause confirmed before the fix

- Before any change to culling code, the implementer shows, with logged or measured evidence at high speed, that the rider's model is skipped by the frustum test on the frames where it flickers, and that the skipped frames are those where the drawn position lies outside the current-tick bounds. If the evidence shows a different cause, the implementer stops and records it in the ExecPlan instead of applying this fix.
- The evidence is recorded in the ExecPlan and in the candidate's commit message.

### R2. Riders are not culled away from their drawn position

- A seated rider's model is drawn in each frame, whether or not its current-tick bounds are inside the frustum, while the rider remains seated in a craft.
- This applies to every rider of a craft, not only the local player, since the same culling applies to every rider.
- Culling of other entities, the craft's hull and effects (VEH-03), the rider's drawn position, its interpolation, its physics and its seating are unchanged.

### R3. Development test

- A development test covers the culling logic that changes: whatever decides which riders are exempt from frustum culling. It may be a GameTest in `mod/src/main/java/spacemod/gametest/` or a unit test in `mod/src/test/java/`, at the implementer's choice. It fails on the code before the fix and passes after it.

### R4. Seated third-person view at high speed

- With a seated player in the front and the back third-person view, the craft moving at about 300 m/s, the player's own model does not flicker. This is checked by hand on a client, not by the test.
- The check is reported with what was run (speed, how the craft was moved, the views checked, and what was seen), for the requester to review.

## Out of scope

- The frustum bounds of the craft's hull (VEH-03).
- Any change to vanilla rider positioning, rider interpolation or the rider's drawn position. If the cause is found to lie there, the implementer stops and reports (R1).
- Mixins or other bytecode changes to Minecraft classes. The fix must use the public API of the Minecraft version the mod builds against.
- The 40 m/s limit in `CraftCommands`. The manual check may raise it locally, as VEH-03's ExecPlan does, and it is not committed.

## Acceptance

1. R1 evidence is recorded in the ExecPlan and in the candidate's commit message.
2. `./gradlew build` passes, and `./gradlew :mod:runGameTestServer` passes with the new development test included.
3. The R4 check is reported as described above.
