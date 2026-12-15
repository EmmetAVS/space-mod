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

## 2. Measurements made without a window (R6, part)

**Draft, partial.** Taken by the GameTests in `prototypes/VEH-01/src/main/java/veh01/gametest/CraftMetrics.java` (`./gradlew -p prototypes/VEH-01 runGameTestServer`), one run, logged as `VEH01_METRIC` lines (kept in `prototypes/VEH-01/metrics-headless.txt`). Machine: Apple M5 Pro, 15 cores, 24 GiB, macOS 26.6.2, Temurin 21, NeoForge 21.1.268 with Minecraft 1.21.1, a GameTest server (no clients, no network, no other load). Hulls are the generated ones (iron, glass, gold, oak stairs, five distinct block states), which compress far better than a hand-built craft would. The first size also pays for JIT warm-up in the tick figures. "Create-style" is this prototype's reconstruction of what Create sends, a palette and a list of `{Pos: long, State: int}` as plain NBT, not Create's own code.

| Measurement (headless) | 200 | 2,000 | 10,000 | 50,000 |
| --- | --- | --- | --- | --- |
| Spawn data, compact (bytes) | 847 | 8047 | 40047 | 200049 |
| Spawn data, compact, deflated (bytes) | 351 | 3272 | 17835 | 95538 |
| Spawn data as Create-style plain NBT (bytes) | 5679 | 54279 | 270279 | 1350279 |
| Same, deflated (bytes) | 675 | 4348 | 19521 | 94561 |
| Saved entity, NBT (bytes) | 1327 | 8527 | 40527 | 200527 |
| Saved entity, deflated (bytes) | 689 | 3731 | 18418 | 96063 |
| Placing the hull (ms) | 0 | 3 | 36 | 214 |
| Capturing it (ms) | 0 | 7 | 29 | 120 |
| Craft tick (ns, mean of 2,000) | 758 | 273 | 229 | 199 |
| Positioning four riders (ns, mean of 2,000) | 1504 | 1594 | 1445 | 7798 |
| S1 per-tick entity-data packet (bytes) | 21 | 21 | 21 | 21 |
| S1 per-tick move packet (bytes) | 9 | 9 | 9 | 9 |

| Block displays (comparison) | 200 | 2,000 |
| --- | --- | --- |
| Spawn packets (bytes) | 15152 | 154000 |
| Spawn packets, deflated (bytes) | 5049 | 50745 |
| Turning: entity-data bytes per tick | 6876 | 70000 |
| Turning: server time per tick (ns) | 45901 | 211990 |

What these show so far, before any claim about smoothness:

- The compact encoding is 4 bytes a block, so the 50,000-block craft needs 200 KB, 19 % of the 1,048,576-byte custom-packet limit. The Create-style NBT of the same craft is 1.35 MB, over that limit; Create sends nothing for a structure over it (`ContraptionSyncLimiting`), so such a structure is invisible there. (This is a reconstruction of Create's format, so the exact size would differ.)
- Once the spawn data is sent, a moving, turning craft costs about 30 bytes a tick (entity data and move packet, before packet framing and compression), whatever its size. One block-display entity per block costs 154 KB to spawn at 2,000 blocks and 70 KB a tick while turning, about 1.4 MB/s per client.
- Server time for one craft and four riders is microseconds a tick in these figures. This leaves out entity tracking, chunk loading around riders and packet sending, which the session measures with `veh01 perf`.

Not yet measured: server tick time in a live server, bytes per second at a real client, client frame time, model build time. These need the test session (`prototypes/VEH-01/TEST-SESSION.md`).
