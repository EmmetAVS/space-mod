# VEH-03: Fix craft culling

Roadmap node: **VEH-03** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They restate the roadmap's "Done when" for VEH-03 and do not loosen it.

## Contract documents

None.

## Objective

A craft moved fast enough to travel several blocks in one tick is culled around its own rider, so its hull flickers in first person. Make the culling bounds cover where the craft is drawn over the whole tick, so the craft is drawn whenever any part of it can be on screen.

## Terms

- **Previous pose:** the craft's position and rotation at the end of the previous tick.
- **Current pose:** its position and rotation at the end of this tick.
- **Drawn frame:** a frame rendered between the previous and current poses. The craft is drawn at the interpolation of the two, as `CraftEntity.pose(partialTick)` computes.
- **Culling bounds:** the axis-aligned box `CraftEntity.getBoundingBoxForCulling` returns. The frustum test in `CraftDrawing` uses it.

## Requirements

### R1. Bounds cover both ends of the tick

- `getBoundingBoxForCulling` returns a box that contains the craft's hull at the previous pose and at the current pose.
- The box is the union of the two poses' bounds. It is never smaller than the box that the current pose alone gives.
- The craft's drawing, its interpolation, its physics and its entity bounding box are unchanged.

### R2. Development test

- A GameTest named `cullingBoxCoversBothEndsOfATick` in `mod/src/main/java/spacemod/gametest/CraftGameTests.java` places a craft, sets its previous position to match, then moves it at least 10 blocks along one axis in one tick. It checks that the returned box contains the hull's extent at both the old and new positions.
- The test fails on the code before the fix and passes after it.

### R3. Seated first-person view at high speed

- A seated player, looking forward in first person, sees no flicker of their own craft while it moves at about 300 m/s. This is checked by hand on a client, not by the GameTest.
- The check is reported with what was run (speed, how the craft was moved, and what was seen), for the requester to review.

## Out of scope

- Exact bounds for intermediate rotations inside a tick. The box covers the two endpoints. Any remaining error is small and is within the 2-block margin already added by `CraftDrawing`. The candidate records it as a limitation.
- Changes to the other culling uses, the effect culling margin or the client interpolation.

## Acceptance

1. `./gradlew :mod:runGameTestServer` passes, including `cullingBoxCoversBothEndsOfATick`.
2. `./gradlew build` passes.
3. The R3 check is reported as described above.
