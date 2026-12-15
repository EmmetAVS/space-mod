# VEH-01: Flight representation of a block-built craft

Roadmap node **VEH-01** in [the roadmap](../roadmap.md). Task spec: [`docs/tasks/VEH-01-vehicle-prototype.md`](../tasks/VEH-01-vehicle-prototype.md). Prototype code: `prototypes/VEH-01/`. Session recordings and logs: `prototypes/VEH-01/run/` (not committed; it holds about 300 MB of frame recordings).

## 0. Summary and recommendation

**Can players ride, look out and switch camera smoothly in multiplayer?** Yes, under the conditions tested, which were narrow: two players on one machine, a dedicated server, a craft of 2,000 blocks (and, for a rider's own view, 10,000 and 50,000), a link with no delay and with 100 ms each way plus 30 ms jitter, Fancy graphics, no shader pack, roughly 400 frames a second. The requester judged all eight core scenarios smooth (section 3), and the recorded numbers agree for continuous motion: a rider's cockpit camera never left the seat by more than 1.3 mm while the craft moved at 40 m/s or turned about any axis. It is **not** answered, and must not be read as "yes", for more than two players, a real network, packet loss, lower frame rates, shader packs, other graphics settings or other hardware. Section 5 lists what was not tested.

**Where it is not smooth.** When a craft's pose is set abruptly, riders' cameras and the craft disagree for about one tick (up to 5 m for a 100° jump); this happened when the demo restored the craft at its end, and it is cosmetic for continuous flight (section 4). Under 100 ms each way with jitter, another player's craft deviates from steady motion by 0.5–0.7 m (rms) at 40 m/s with either sync method; the requester did not notice it.

**Recommendation.**

1. **Representation:** one craft entity that holds the captured block states, sends them once as spawn data in a compact encoding (4 bytes a block), and is drawn by the mod's own code from level render stages. Seats are numbered and synced apart from the passenger list. The server alone decides motion.
2. **Synchronization: S1**, the game's own position packets plus a synced rotation quaternion, blended by the client over three ticks. It was the most even at no delay (0.02 m against 0.30 m for S2) and under delay (0.48 m against 0.72 m) and, as built, S2 does not reduce traffic.
3. **Rejected:** S2 (a synced motion description evaluated by each client); one block-display entity per block; rewriting world blocks each step; sub-levels (drawn hidden chunks). Reasons in section 4.

The costs are small enough not to constrain the choice: a 50,000-block craft is 200 KB to send once (96 KB deflated), builds its mesh on the client in 35–80 ms, adds no server tick time that could be separated from noise (section 2), and changed the client's frame time by about 0.1 ms.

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

## 2. Costs (R6)

**Machine and settings.** Apple M5 Pro, 15 cores, 24 GiB, macOS 26.6.2, Temurin 21, Minecraft 1.21.1 with NeoForge 21.1.268. The dedicated server, the delay proxy and both game windows ran on this one machine, so the link is the loopback and the clients share the GPU. Clients: 960×540 windows side by side, VSync off, frame rate unlimited, render distance 16 (PlayerB changed theirs to 24 during the 50,000-block spin; the server caps view distance at 16 and no recording has a frame gap over 100 ms, so no effect was found), Fancy graphics, no shader pack, vanilla resources. Server: flat world, view distance 16, simulation distance 12, creative, offline mode. The craft are generated hulls (an iron shell with a glass band and four seats; five block states), whose mesh and compression are better than those of a detailed hand-built craft.

**How each figure was obtained.** *Headless*: GameTests on a server with no clients (`CraftMetrics.java`; values in `prototypes/VEH-01/metrics-headless.txt`, one run). *Live*: the server prints `VEH01_METRIC perf` (mean and worst tick time over 600 ticks, 30 s, with a craft spinning at 10°/s and two riders; one run per label, not repeated); the game window logs `VEH01_METRIC mesh_build_ms` when a craft first appears (time on the render thread to build the mesh and upload it, not including the GPU's own work); frame times come from the frame recorder (`/veh01rec`, time between frames) read by `tools/analyze.py`; traffic is the byte count per second the delay proxy saw towards each client. "n/m" means not measured.

| R6 measurement | 200 | 2,000 | 10,000 | 50,000 |
| --- | --- | --- | --- | --- |
| Server tick, mean / worst of 600 (ms), one spinning craft, 2 riders | n/m | 1.53 / 8.4 | 1.74 / 18.7 | 2.00 / 14.7 |
| Same with no craft (baseline) | 1.81 / 4.8 | | | |
| Spawn data, compact (bytes), headless | 847 | 8,047 | 40,047 | 200,049 |
| Same, deflated | 351 | 3,272 | 17,835 | 95,538 |
| Create-style plain NBT (reconstruction), deflated | 675 | 4,348 | 19,521 | 94,561 |
| Moving traffic to a rider (bytes/s), craft turning 10°/s, both players seated | n/m | 3,000 | 4,400 | 10,900–12,100 |
| Moving traffic to an observer of a moving craft (bytes/s), measured at 2,000 blocks only | n/m | 540–800 | n/m | n/m |
| Client frame time, mean / p99 / worst-1 % mean (ms), craft in view | n/m | n/m | 2.49 / 5.47 / 7.11 | 2.36 / 5.35 / 6.07 |
| Same view, no craft | n/m | n/m | 2.42 / 5.18 / 6.48 | 2.24 / 5.91 / 7.72 |
| Model build on first appearance (ms) | n/m | usually 2–3; 23–34 on the first builds of a session | 18.5, 38.9 | 34.7, 50.6, 79.5 |
| Saved size of the craft, deflated (bytes), headless | 689 | 3,731 | 18,418 | 96,063 |

Notes on the table.

- **Server tick.** The idle server with two players takes about 1.8 ms; a spinning craft of any size is within the noise of that (2,000 blocks came out below the baseline). No per-craft cost can be quoted from these runs beyond "too small to separate". One 30 s window per label; no repeat.
- **Spawn data.** The compact encoding is 4 bytes a block, so 50,000 blocks is 19 % of the 1,048,576-byte custom-packet limit. Create-style NBT of the same craft is 1.35 MB, over that limit; Create sends nothing for a structure over it, so it would be invisible there. The 50,000-block craft appeared in the requester's window in a quarter to half a second with no visible stall. Live bytes at the wire for the spawn were not separated from other traffic.
- **Traffic.** An observer of a moving craft receives about 0.5–0.8 KB/s while it turns and 0.2–0.8 KB/s while it translates, which matches the 30 bytes a tick measured headless. A rider's connection carries 20–25 KB/s while the craft translates at 40 m/s, 3 KB/s while it yaws or pitches at 2,000 blocks, and 0.5 KB/s while it rolls. The translation figure is most likely chunk data for the terrain passed over (an observer in the same phases receives under 1 KB/s); this was not separated by packet type. Rider traffic while turning grows with size (3 to 11 KB/s). Roll turns the craft about the line of the seats, so the seat barely moves and costs almost nothing, while yaw and pitch swing the seat round an arc: the traffic seems to follow how far the rider's seat moves, not the craft's own synchronization. That reading fits these numbers but was not tested directly.
- **Frame time.** Craft view and no-craft view are 30 s recordings from one spot (the viewing points in `TEST-SESSION.md`), PlayerA only, with the other window running. The craft costs about 0.1 ms a frame at these sizes; the p99 and worst-1 % values differ in both directions between the two, which is noise. Frame times of 2–2.5 ms are about 400 frames a second; nothing was tested on a slower machine or at 60 frames a second.
- **Model build.** For the 50,000-block hull this is a single stall of 35–80 ms, 2 to 5 frames at 60 fps. The hull is a generated shell, so most of its blocks have no visible faces; a craft with a detailed interior would cost more. Not tested.
- **Saved size.** The headless figure is the entity as saved. In the live world the entity region files grew by 97 KB from the 10,000-block save to the 50,000-block save (258,881 to 356,211 bytes in total), close to the 78 KB the headless figures predict; region files are padded to 4 KiB and hold other entities, so the headless figures are the ones to use. The 2,000-block save and the 200-block live runs were not measured.

## 3. The multiplayer session (R5)

Eight scenarios, each a 60 s automatic demo (`veh01 demo`: 10 s each still, forward at 40 m/s, back, yaw, pitch, roll at 10°/s about the craft's own axes, then restore). Two players: in "one craft" both ride craft 1 (seats 0 and 1); in "two craft" PlayerA rides stationary craft 1 and PlayerB rides craft 2, which is the one that moves. Both recorded every frame. All 20 demo recordings that exist (the 16 of the eight runs and four seated runs at 10,000 and 50,000 blocks) have the player seated for 100 % of the demo; players spent part of each run in the exterior views (F5).

| Run | Craft | Sync | Delay each way | Requester's impression |
| --- | --- | --- | --- | --- |
| 1 | one | S1 | none (direct to the server, no proxy data) | Everything seemed to move right, relatively smooth; did not notice whether the other craft moved. |
| 2 | one | S2 | none | Looks great, smooth. |
| 3 | two | S1 | none | Really smooth. |
| 4 | two | S2 | none | Really smooth, no problems (run twice, see section 5). |
| 5 | one | S1 | 100 ms, 30 ms jitter | Worked great. |
| 6 | one | S2 | 100 ms, 30 ms jitter | Worked great. |
| 7 | two | S1 | 100 ms, 30 ms jitter | Worked great. |
| 8 | two | S2 | 100 ms, 30 ms jitter | Recorded by accident when run 4 was repeated with the delay proxy running; no impression given. |

Also observed: the hull, glass windows with the world behind them, the other rider seated with a name tag, and the exterior view all appeared correctly in the first window run; the 50,000-block craft appeared in a quarter to half a second; windows looked right at 2,000, 10,000 and 50,000 blocks.

**Recorded: the rider's view against the craft.** During translation and turning, the cockpit camera's distance from the seat eye point was at most 0.35 mm at 2,000 blocks (about 160,000 frames, both sync methods, with and without delay), 0.28 mm at 10,000 and 1.3 mm at 50,000. Both methods are indistinguishable here, because a rider is positioned from the same pose as the craft.

**Recorded: another player's craft (PlayerA watching craft 2).** Departure from constant velocity (position, in metres) and constant turning rate (degrees) over 10 s phases, after a 0.5 s settle; the craft moved at 40 m/s and turned at 10°/s.

| Run | Sync, delay | Translation rms / max (m) | Turn rms / max, yaw (deg) | pitch (deg) | roll (deg) |
| --- | --- | --- | --- | --- | --- |
| 3 | S1, none | 0.022 / 0.126 | 0.005 / 0.036 | 0.004 / 0.029 | 0.114 / 1.47 |
| 4 | S2, none | 0.302 / 1.32 | 0.101 / 0.380 | 0.109 / 0.377 | 0.108 / 0.386 |
| 7 | S1, 100 ± 30 ms | 0.477 / 1.25 | 0.126 / 0.304 | 0.132 / 0.322 | 0.133 / 0.336 |
| 8 | S2, 100 ± 30 ms | 0.719 / 1.34 | 0.239 / 0.445 | 0.259 / 0.544 | 0.288 / 0.725 |

At 40 m/s, 0.3 m is 7.5 ms of motion and 0.7 m is 18 ms. This is one observer, one session. The requester judged all four smooth and had not been watching the other craft closely in run 1, so these differences are measured but not shown to be visible. The one roll outlier in run 3 (1.47°) is a single frame range and was not investigated.

## 4. Alternatives and why

- **S1 (chosen): position packets plus a synced rotation, client blends over three ticks.** Most even in every pair above; traffic to an observer is about 30 bytes a tick whatever the craft's size. Under jitter the blend leaves about 0.5 m of unevenness at 40 m/s; a longer blend or a small playback buffer could reduce it at a cost in latency (not tested).
- **S2: a synced motion description evaluated by each client's own tick count.** The description is what the core's timeline suggests (CORE-02 §2), so it was worth testing. It was less even than S1 at no delay and under delay, and as built it saved nothing: the server still sends the game's position packets for the craft (the client ignores them), and the measured traffic is about the same for S1 and S2 runs (about 20 KB/s to a rider while translating, 3 KB/s while turning, under 1 KB/s to an observer). Saving traffic would need the server to stop sending those packets, which was not tried. A possible cause of S2's unevenness is the client nudging its tick count towards the server's by up to 0.1 tick a tick; this was not tested.
- **One block-display entity per block.** Built and measured at 2,000 blocks. Spawn is 154 KB (50 KB deflated) against 8 KB for the craft entity. While turning it needs 70,000 bytes a tick headless, and the live proxy saw 1.53 MB/s to each client. Mean server tick was 3.39 ms against 1.81 ms for no craft (the craft entity: within noise of the baseline). Mean frame time was 5.37 ms (p99 10.2, worst 1 % 13.2, max 37.7), about 3 ms above the no-craft recordings (2.2–2.4 ms), which were taken at other viewing points, so this is indicative. The requester saw it appear as quickly as the craft entity but judged it noticeably worse turning, jittery between blocks, and the one screenshot shows a ragged outline. Only 2,000 blocks and one run.
- **Rewriting world blocks each step.** Not built. It cannot move smoothly (positions are whole blocks) or tilt, and the cost per step grows with the craft. Rejected by argument.
- **Sub-levels** (the blocks stay real blocks in hidden chunks that are drawn moved and turned, as Sable and Valkyrien Skies do). Not built. It needs deep changes to the game, and its benefit, working machinery and walking inside a moving craft, is not wanted in flight (DR-001, decision 4). Rejected by argument, not by evidence from this prototype.

**Pose resets.** The cockpit camera left the seat by more than 1 cm in 10–50 frames per recording, in the one or two ticks after the craft's pose was set abruptly: when the demo restores the craft after 100° of turning (up to 5.3 m). One recording also has a 21 m gap about 23 s after its demo ended, at a moment when the seat changed (a dismount or re-board; not identified). Continuous motion never did this. Any later feature that sets a craft's pose in one step (docking, teleporting, a respawn) will show it unless riders are moved in the same tick.

## 5. Limits, defects and what was not tested

**Defects found and fixed after the session.**

- The exterior (F5) camera orbited the rider's eyes, so the craft was off-centre in the view and swung round while turning. The requester suggested centring on the craft body. After the session the camera was changed to orbit the craft's centre (`CameraHandlers.centreExterior`), with a GameTest of the geometry. The requester then tried it in a singleplayer world, a short run: F5 looked good, including while the craft spun. It has not been seen in multiplayer.
- Looking straight up or down while seated made the cockpit view shake (reported by the requester in the first runs and again in singleplayer). The camera angles are rebuilt from the craft's rotation and the player's look with an Euler decomposition, which is a gimbal lock at pitch exactly 90°: at pitch 90 a yaw of 0.2° came out as 90.1° and 0.3° as 0.22°. Fixed by reading yaw from the camera's side axis and setting roll to 0 there (`CraftPose.cameraAngles`); a GameTest sweeps yaw at ±90° for three craft rotations and fails against the old code. **Not yet seen in a window.**
- The delay proxy listened on IPv4 only, so `localhost:25566` was refused (the game tried `::1`); run 1 therefore went straight to the server. Fixed; test added.
- `analyze.py` counted the server's debug and archived logs as well as the log, so traffic and tick lines appeared more than once. Fixed; test added. Frames outside the camera's view were also reported as "not drawn", which is not a defect; the wording was corrected.

**Session notes.** Run 1 had no proxy data. A second recording of run 4 was started while the proxy was running with delay, so it became run 8 and overwrote the first run 4's PlayerA file; run 4 was then repeated at no delay and PlayerB's first run 4 recording was lost to a repeated start command. The server was restarted at about 12:28 (its earlier log is in `server/logs/*.log.gz`, which the analysis reads). PlayerB changed render distance during the 50,000-block spin.

**Known limits of the prototype.** Translucent faces are not sorted against each other; fog uses local coordinates; lighting is a stand-in with full sky light, so interiors are lit as if outdoors; only Fancy graphics was used and no shader pack; picking and collision against the craft's blocks do not exist (clicks pass through); the exterior camera is not clipped by terrain; a craft appears and disappears with its centre in the tracking range, so a long craft pops in and out as a whole.

**Not tested.**

- More than two players, a real network, packet loss, a frame rate near 60, other hardware, other graphics settings, shader packs.
- 200 blocks live, and 2,000 blocks for tick time only; client frame time with and without the craft at 200 and 2,000; the live saved size at 200 and 2,000; model build at 200.
- The display comparison at 200 blocks.
- The exterior camera after centring in multiplayer (seen once, in singleplayer), and the straight-down fix in any window.
- Whether the 0.3–0.7 m unevenness of another player's craft is visible to anyone, and what causes S2's.
- The cause of the traffic figures for riders (section 2).

## 6. What VEH-02 may reuse and must rewrite

**May reuse** (design and tested logic, after review; everything is under `prototypes/VEH-01/` and was written for a prototype):

- The compact spawn encoding in `CraftBlocks` (palette of block-state ids, one packed int a block, sorted seats, bounds).
- The pose convention in `CraftPose` (world point = P + q(p − pRef), pRef the centre of the block bounds, +z forward) and the camera composition: the rider's look is craft-relative and is combined with the craft's rotation.
- Seat handling in `CraftEntity`: seat numbers synced apart from the passenger list, capacity checked in `board`, dismount above the craft and on logout.
- The drawing approach in `CraftMesh`/`CraftDrawing`: one mesh per craft and layer, drawn from level render stages because the game skips an entity whose chunk section is not compiled; and `CameraHandlers` for the cockpit view, exterior view and tilted rider models.
- The tools: `tools/delayproxy.py`, `tools/analyze.py`, the frame recorder and `TEST-SESSION.md` for the next test.

**Must rewrite.** The prototype lives outside `core/` and `mod/` on purpose and none of it ships.

- Motion (`CraftMotion`) belongs in the Minecraft-free core with a unit-tested evaluation; the prototype's is Minecraft-side. The debug commands, the generated hulls and the demo are test tooling.
- Block-entity data and inventories (not required here), real lighting, translucent sorting, shader-pack behaviour, picking and collision against the blocks, terrain clipping for the exterior camera, tracking range for long craft, and server-side handling when riders or chunks unload.
- Setting a craft's pose in one step needs riders moved in the same tick (section 4).
- Whether S1's blend needs a playback buffer for real networks, and a repeat of the tick-time and frame-time runs on more than one machine.
