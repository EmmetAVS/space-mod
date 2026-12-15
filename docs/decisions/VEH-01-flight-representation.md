# VEH-01: Flight representation of a block-built craft

Roadmap node **VEH-01** in [the roadmap](../roadmap.md). Task spec: [`docs/tasks/VEH-01-vehicle-prototype.md`](../tasks/VEH-01-vehicle-prototype.md). Prototype code: `prototypes/VEH-01/`.

**Draft.** Only the study (R1) is written. The findings, costs and recommendation depend on the measurements and the multiplayer test session.

## 1. What other mods do

Both were read from source before the representation was chosen. Nothing was copied from either: no code and no asset. The prototype uses no code from Create, so no attribution is owed.

| | Create (contraptions) | Immersive Aircraft |
| --- | --- | --- |
| Source read | `Creators-of-Create/Create`, branch `mc1.21.1/dev`, commit `00685161e16db89abd16457a7fbbae28094186b1` | `Luke100000/ImmersiveAircraft`, branch `1.21.1`, commit `7690eb782e8ca3d652a628c8ef74018722f64b0e` |
| Licence | Code MIT, assets all rights reserved | GPL-3.0 |

### Create

- **Representation and sync.** A moving structure is one entity (`AbstractContraptionEntity`) holding a map from local block position to block state and block-entity data. The whole map is sent once, as NBT (the game's tagged binary data), in the entity's extra spawn data. `ContraptionSyncLimiting` sends nothing when that would exceed 1,048,576 minus 20,000 bytes, the custom-packet limit, and the structure is then invisible. The oriented variant is registered with a tracking range of 5 chunks and an update every 3 ticks.
- **Riders.** Seats are a map from player UUID to seat number, synced by its own packet. `positionRider` places each rider by transforming the seat block's position.
- **Cameras.** `ContraptionPlayerPassengerRotation` adds the vehicle's change of yaw to the player's yaw every frame, and changes pitch only for trains. There is no roll.
- **Drawing.** `ContraptionEntityRenderer` turns block models into triangles once per render layer against a stand-in world and caches the result.

### Immersive Aircraft

- **Representation and sync.** Vehicles are fixed models, not built from blocks. `VehicleEntity` is driven by the pilot's client; other clients blend towards received positions over 10 ticks.
- **Riders.** `positionRider` places riders through the vehicle's full rotation and also turns their yaw.
- **Cameras.** `CameraMixin` injects into `Camera.setup`: it moves the camera by the seat offset rotated with the vehicle, applies pitch and roll by rotating the camera, and in third person backs further away by the vehicle's zoom.
- **Interaction.** A second mixin widens the box used to check clicks on large vehicles.

### What this prototype takes from the study

One entity holding the blocks and sending them once (Create). Explicit seat numbers synced apart from the passenger list (Create). A camera that applies the vehicle's whole rotation, including roll (the idea in Immersive Aircraft, extended: here the player's look is stored relative to the craft). Unlike both, motion is decided by the server alone.
