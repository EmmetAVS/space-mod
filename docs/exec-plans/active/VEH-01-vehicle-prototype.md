# Prototype a full-size block vehicle that seated players can ride and look out of

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node VEH-01 (`docs/roadmap.md`), a `research` node. The binding requirements are in `docs/tasks/VEH-01-vehicle-prototype.md`, cited here as R1 to R7. That file wins over this one. The implementer never edits it; a requirement that proves wrong or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and dependent work stops.

Contract revision: `5039a82183bc8572784288c7923e8a5acfbdac6d` (`git log -1 --format=%H main -- docs/tasks/VEH-01-vehicle-prototype.md`, 2026-12-14).

## Purpose / Big Picture

The mod's players will one day sit in spacecraft they built from blocks, look out of the windows while flying, and switch to a camera outside without leaving their seat. Nobody yet knows whether Minecraft can show that smoothly to two players at once, or how such a craft should be represented. After this work a developer can start a server and two game windows, build a hull of up to 50,000 blocks, turn it into a craft with one command, seat both players, and make it fly and tumble. A report, `docs/decisions/VEH-01-flight-representation.md`, says whether it was smooth, which representation to use and what it costs, with numbers. The code is a prototype: it lives in `prototypes/VEH-01/` and is not part of the product.

## Progress

- [x] (2026-12-14) Planning: task spec and this ExecPlan drafted; Create, Immersive Aircraft and the game's entity, camera and tracking code studied.
- [x] (2026-12-14) Contract revision recorded.
- [x] (2026-12-14) Milestone 1: study written into the report draft (claims re-checked against the sources at the recorded commits); standalone build runs GameTests.
- [x] (2026-12-14) Milestone 2, server side: capture, spawn data, saving, seats, translation, commands; 9 GameTests pass (a deliberately broken pose calculation makes the worked-example test fail).
- [x] (2026-12-15) Milestone 2/3, client side: first run in the requester's session. Mesh building, drawing, cockpit and exterior cameras, tilted models and the recorder all worked on the first run; no crash.
- [x] (2026-12-14) Milestone 4 (headless part): all four sizes capture, encode, save and decode (GameTests); display-entity comparison and headless measurements logged and in the report draft section 2. Drawing the sizes is untested until the session.
- [x] (2026-12-14) Milestone 5: recorder, delay proxy, analysis script (8 Python tests), `TEST-SESSION.md`. Committed; stopped for the requester.
- [x] (2026-12-15) Requester: test session (R5). Eight core runs and the 10,000 and 50,000-block sizes done; 2,000 blocks partly; display comparison at 2,000 done. Not run: 200 blocks live, frame-time views at 200 and 2,000.
- [x] (2026-12-15) Milestone 6: analysis run, report written, `docs/architecture.md` §6 and §14 updated, exterior camera centred on the craft, delay proxy and analysis fixes, 13 GameTests and 10 Python tests pass.
- [ ] Merge `main` (needs the launcher; the agent sandbox cannot write `docs/tasks/`), rerun the root build, then candidate C1.

## Surprises & Discoveries

Found during planning by reading Minecraft 1.21.1 with NeoForge 21.1.268 sources. None has been run yet.

A large entity is culled by the size of its physics box. `Entity.shouldRenderAtSqrDistance` uses `getBoundingBox().getSize() * 64 * viewScale`, so a craft with a small box disappears at about 64 blocks unless that method is overridden. Making the box large instead is worse: `Entity.baseTick` scans every block in the box for fluids, about 375,000 lookups a tick for the largest craft.

Vanilla finds entities by the 16-block section holding their position and only widens a search by 2 blocks (`EntitySectionStorage.forEachAccessibleNonEmptySection`), so right-clicking a distant part of a large craft will miss it. NeoForge offers `Level.increaseMaxEntityRadius`.

A client receives an entity only while the horizontal distance to the entity's position is within both its tracking range and the player's view distance (`ChunkMap.TrackedEntity.updatePlayer`). A long craft appears and vanishes according to its centre.

The server already moves a passenger's chunk loading with them: for a passenger, `ServerGamePacketListenerImpl.handleMovePlayer` keeps only the look angles and calls `getChunkSource().move(player)`.

- Observation: `LevelRenderer.renderLevel` skips an entity unless the chunk section holding its position is compiled (`isSectionCompiled`), however much of it is in view.
  Evidence: `LevelRenderer.java` line 1005 in the sources jar. A craft whose centre section is out of the viewer's frustum would vanish.

- Observation: with `Entity.startRiding(vehicle, true)` the vehicle's `canAddPassenger` is not consulted, so seat capacity has to be checked in `CraftEntity.board`.

- Observation: when a lone rider disconnects, `PlayerList.remove` saves the vehicle into the player's data and removes it from the world; `Veh01` dismounts riders on logout to avoid this.

- Observation: the agent sandbox's connection is slow (about 200 KB/s) and cuts long downloads; the Gradle wrapper's 10 s read timeout fails on its own distribution, and `seed.py` restarts every file. Resumable `curl -C -` downloads (Gradle zip, Minecraft jars) with the pinned checksums worked. Nothing of this is committed.

Found in the test session (requester's run 1, 2026-12-15, two windows, 2,000-block craft, s1, no delay):

- Observation: the first live run drew correctly. Both hulls, the glass windows with sky and ground behind them, the other rider seated with a name tag, and the F5 exterior view all appeared; the requester found the views steady and smooth. Recordings `one-s1-d0-PlayerA.csv` and `one-s1-d0-PlayerB.csv` and all seven server demo phases exist. Not yet analysed.
  Evidence: screenshots in `prototypes/VEH-01/run/client{A,B}/screenshots/`, requester's report.

- Observation: the test proxy listens on `127.0.0.1` only, and Minecraft resolves `localhost` to `::1`, so `localhost:25566` was refused (`Connection refused ... localhost/[0:0:0:0:0:0:0:1]:25566` in the client log). Run 1 therefore went directly to port 25565 and `proxy.csv` holds only its header, so run 1 has no traffic data. Workaround for the session: connect to `127.0.0.1:25566`. Fixed afterwards: the proxy listens on both address families, with a test (2026-12-15).

- Requester feedback (after the session, not changed during it, so all runs use one build): the F5 exterior camera should centre on the craft body rather than on the rider's seat, which suits a rocket. Cockpit view stays on the seat. Done afterwards (not yet seen in a window): orbit about the craft's centre (`CameraHandlers`, with `CalculateDetachedCameraDistanceEvent` already sized from the craft), add a test of the camera target, and record the decision.

- Observation: the first fix for the proxy's IPv4-only listening (one `start_server` call for both loopback addresses) gave each address its own port when the listen port was 0, so an older test failed about one run in three after the merge of `main`. The proxy now binds IPv4 first and reuses its port for `::1`; the IPv6 test checks both addresses on one port and passed 30 runs in a row, and fails against an IPv4-only proxy (2026-12-15).

- Observation: looking straight up or down while seated made the cockpit view shake (requester, first runs and singleplayer). `getEulerAnglesYXZ` is ill-conditioned at pitch exactly 90 degrees, the value the game clamps to: yaw and roll come out as the angles of a vanishing pair, so a 0.1 degree change of the look moved yaw by tens of degrees. Reproduced with the same maths in a small program (yaw 0.2 gave 90.1, yaw 0.3 gave 0.22), fixed in `CraftPose.cameraAngles` (roll 0, yaw from the camera's x axis within 1e-6 rad of the pole), and covered by a GameTest that fails against the old code (2026-12-15). The earlier "camera angles recompose" test used random angles and never hit the pole.

## Decision Log

- Decision: the task has a written spec although the roadmap makes it optional for research.
  Rationale: the sizes, scenarios and required report contents should be the requester's, not the implementer's.
  Date/Author: 2026-12-14, planning agent.

- Decision: the requester runs the visual multiplayer test by hand; the prototype rotates about all three axes; the largest craft is 50,000 blocks.
  Rationale: agent sessions cannot open a window; spacecraft change attitude; the requester wants the limit explored.
  Date/Author: 2026-12-14, requester.

- Decision: the prototype is a standalone Gradle build in `prototypes/VEH-01/` with mod ID `veh01`.
  Rationale: nothing in `mod/` or `core/` changes, so throwaway code never ships, the PLAT-02 boundary is untouched and there is no conflict with SPACE-01, which edits `mod/` at the same time.
  Date/Author: 2026-12-14, planning agent.

- Decision: build the single-entity representation; compare block-display entities with a time-boxed spike; reject rewriting world blocks and sub-levels by argument.
  Rationale: rewriting blocks each step cannot move smoothly or tilt. A sub-level (the craft's blocks stay real blocks in hidden chunks that are drawn moved and turned, as Sable and Valkyrien Skies do) needs deep changes to the game, and its advantage, walking and running machinery while moving, is not wanted in flight (`docs/decisions/DR-001-revised-product-direction.md`, decision 4).
  Date/Author: 2026-12-14, planning agent.

- Decision: compare two ways of synchronizing motion, position packets (S1) and a motion description evaluated by each client (S2).
  Rationale: orbits and burns are computed from time (`docs/decisions/CORE-02-coordinate-time-identity.md` §2), so the product could send trajectories instead of positions; which looks better under network delay should be measured now.
  Date/Author: 2026-12-14, planning agent.

- Decision: all craft are drawn from `RenderLevelStageEvent` (solid layers after entities, translucent after translucent blocks), not from the entity renderer, which draws nothing.
  Rationale: the `isSectionCompiled` check above; stage drawing also removes the sorting problem between solid and translucent layers. Culling uses the craft's own bounding box against the frustum.
  Date/Author: 2026-12-14, implementer.

- Decision: the demo's pitch and roll phases turn about the craft's own axes (its rotation at that moment), yaw about the craft's up axis.
  Rationale: after the yaw phase a world-axis pitch would be a roll of the craft. The recorder names a phase by the craft's own axis.
  Date/Author: 2026-12-14, implementer.

- Decision: the delay proxy varies each delay by plus or minus the jitter (uniform), never reordering.
  Rationale: the task spec says 100 ms each way with 30 ms of variation, the convention of network emulators; the plan's wording ("plus a random part") would give a mean of 115 ms.
  Date/Author: 2026-12-14, implementer.

- Decision: the display-entity comparison keeps all displays at the centre and turns them with transformations; no riding and no linear motion. It needs an access transformer for four private `Display` setters, in the prototype only.
  Rationale: an armor stand takes one passenger; the comparison only needs spawn traffic, tick time and frame time.
  Date/Author: 2026-12-14, implementer.

- Decision: while seated, a player's stored yaw and pitch mean a direction relative to the craft.
  Rationale: the camera is then the craft's rotation combined with the look angles, which handles roll. Create instead adds the vehicle's yaw change to the player's yaw each frame, which cannot express roll. The cost, that the server's idea of where the player looks is wrong while the craft is turned, is a finding for the report.
  Date/Author: 2026-12-14, planning agent.

- Decision: recommend S1 (position packets plus a synced rotation, client blend over three ticks) and the single craft entity; reject S2, block displays, block rewriting and sub-levels.
  Rationale: see the report, sections 0 and 4. S1 was the most even for another player's craft (0.02 m rms against 0.30 m with no delay; 0.48 against 0.72 m with 100 ms and 30 ms jitter) and S2, as built, saves no traffic because the server still sends position packets. The requester judged all core runs smooth, so the choice rests on the recorded numbers and simplicity.
  Date/Author: 2026-12-15, implementer.

- Decision: after the session, move the exterior camera's centre from the rider's eyes to the craft's centre, using the first event after `Camera.setup` (`ViewportEvent.ComputeFov`), an access transformer for `Camera.setPosition`, and no clipping against terrain.
  Rationale: the requester asked for it (a rocket should be viewed about its body). The cockpit view stays on the seat. `Camera.setup` fires `ComputeCameraAngles` before it places the camera and nothing else runs before the frustum is built, so this is the earliest hook. The requester saw it in a singleplayer world (F5 looked good, also while spinning); not in multiplayer.
  Date/Author: 2026-12-15, implementer.

- Decision: the analysis counts a rider's camera as having jumped when it is more than 1 cm from the seat, and reports those frames apart from steady-motion statistics.
  Rationale: the first analysis showed maxima of 5 to 21 m in the "still" kind; they were one or two ticks after the demo restored the craft's pose, not continuous motion, and hid that continuous motion stays within 1.3 mm.
  Date/Author: 2026-12-15, implementer.

## Outcomes & Retrospective

Stopped after milestone 5, as the plan says, before the requester's test session. Done and checked by automation: the standalone build, the craft entity, commands, 11 GameTests (including a worked example from this plan, and a mutant that breaks the pose calculation and makes the example fail), the Python tools, and the root `./gradlew build` (exit 0). Not done: everything that needs a window. The client code (mesh, drawing, cameras, tilted models, recorder) compiles against the real game classes and was reviewed against the game's sources, but has not run once. The first thing the session may find is a plain crash there. Open: the merge of `main` into this branch (see Artifacts and Notes). Remaining work: the session (R5), analysis, the report's findings and recommendation, the architecture update (R7), candidate C1.

After the session (2026-12-15). The prototype ran on the first try: the hull, glass, seated players, cockpit and exterior views and the recorder all worked, and the requester found every core scenario smooth, with no delay and with 100 ms each way and 30 ms jitter. The recorded numbers agree for continuous motion (a rider's camera stays within 1.3 mm of the seat). The report answers R5 for two players on one machine and lists what is untested. What the session taught that the plan did not expect: the exterior camera orbited the eyes, not the craft; the test proxy refused `localhost`; the first analysis double counted log lines and mixed pose resets into steady motion; S2 as built has no traffic advantage; rider traffic follows how far the seat moves. Mistakes in running the session (a repeated recording command, a proxy left at 100 ms) cost one run's recordings, and the demo and the recorder should name their output uniquely and refuse to overwrite. The requester also suggested driving the server side of a session from a script, which would have saved effort; a client-side auto-record would be needed to complete it. For VEH-02: see the report, section 6.

## Context and Orientation

All paths are relative to the repository root, which is the node's Git worktree (a separate working copy on the branch `node/VEH-01-initial-vehicles`).

The repository holds two Gradle projects. `core/` is a plain Java library for orbital mechanics. `mod/` is a NeoForge mod that only loads and runs one test. NeoForge is the mod loader. ModDevGradle is its Gradle plugin, which downloads Minecraft and adds tasks that launch a client, a dedicated server, or a GameTest server. A GameTest is Minecraft's automated test: the server places a saved block structure and runs a Java method against it. `mod/build.gradle.kts` shows the run setup to copy, including a check that fails the GameTest task when no test ran, needed because the GameTest server exits 0 with no tests. `mod/src/main/java/spacemod/gametest/SmokeGameTests.java` shows the test annotations, and `mod/src/main/resources/data/spacemod/structure/empty.nbt` is an empty structure to copy. Versions are named in `gradle/libs.versions.toml` (NeoForge 21.1.268, ModDevGradle 2.0.150).

Words used below. An entity is anything in the world that is not a block, such as a boat or a player. A passenger is an entity riding another. The server is authoritative: it decides, clients draw. A tick is one step of the game, 20 per second; a frame is one drawing on screen, and a client blends between the previous and current tick positions using the fraction of a tick elapsed, called the partial tick. A quaternion is four numbers describing a rotation. A vertex buffer is geometry stored on the graphics card and drawn again without being rebuilt. A mixin is code injected into a game class; use one only where NeoForge offers no event.

### What was learned from other mods

Create (branch `mc1.21.1/dev`, commit `00685161e16db89abd16457a7fbbae28094186b1`; code MIT, assets all rights reserved), under `src/main/java/com/simibubi/create/content/contraptions/`. A moving structure is one entity, `AbstractContraptionEntity`, holding a map from local block position to block state and block-entity data. The whole map is sent once, as NBT (Minecraft's tagged binary data format), in the entity's extra spawn data. `data/ContraptionSyncLimiting` sends nothing when that exceeds 1,048,576 minus 20,000 bytes, the custom packet limit, and the structure is then invisible. Seats are a map from player UUID to seat number, synced by its own packet; `positionRider` places each rider by transforming the seat block's position. `actors/seat/ContraptionPlayerPassengerRotation` adds the vehicle's change of yaw to the player's yaw every frame, and changes pitch only for trains; there is no roll. `render/ContraptionEntityRenderer` tessellates (turns block models into triangles) once per render layer against a stand-in world, caches the result and lights each vertex from the real world. The oriented contraption entity is registered with tracking range 5 chunks and an update every 3 ticks.

Immersive Aircraft (branch `1.21.1`, commit `7690eb782e8ca3d652a628c8ef74018722f64b0e`; GPL-3.0, so read it and copy nothing), under `common/src/main/java/immersive_aircraft/`. Vehicles are fixed models, not built from blocks. `entity/VehicleEntity` is driven by the pilot's client; other clients blend towards received positions over 10 ticks. `positionRider` places riders through the vehicle's full rotation and also turns their yaw. `mixin/client/CameraMixin` injects into `Camera.setup`: it moves the camera by the seat offset rotated with the vehicle, applies pitch and roll by rotating the camera, and in third person backs further away by the vehicle's zoom. `mixin/ServerGamePacketListenerImplMixin` widens the box used to check clicks on large vehicles.

### Facts about the game that the design relies on

`Entity.positionRider(Entity, Entity.MoveFunction)` is protected and can be overridden; the default subtracts the rider's attachment point from the vehicle's seat point. `Entity.getBoundingBox()` is final; `makeBoundingBox()` is the overridable part. `getBoundingBoxForCulling()` is used to skip drawing what is off screen. `Camera.setup` fires `ViewportEvent.ComputeCameraAngles` (yaw, pitch and roll can be set) before positioning the camera at the viewing entity's interpolated position plus eye height, then for third person moves back by a distance adjustable with `CalculateDetachedCameraDistanceEvent`; that distance is shortened only by world blocks, never by entities. The camera's rotation is `rotationYXZ(PI - yaw, -pitch, -roll)` in radians. Position packets are relative steps of up to 8 blocks and fall back to a teleport; `ServerEntity.sendChanges` sends entity yaw and pitch as single bytes (1.4 degree steps) and no roll. `EntityDataSerializers` offers `QUATERNION`, `COMPOUND_TAG` and `INT` for per-entity synced values. An extra spawn payload is written by implementing `net.neoforged.neoforge.entity.IEntityWithComplexSpawn`. A custom payload is limited to 1,048,576 bytes unless the sender splits it; NeoForge has a `GenericPacketSplitter`, and whether it applies to spawn data is to be tested only if a craft exceeds the limit.

To check any of this, the game's sources are in a jar that ModDevGradle produces, named like `sourcesAndCompiledWithNeoForge_*_output.jar`, under the Gradle user home in `caches/neoformruntime/intermediate_results/`; read one file with `unzip -p <jar> net/minecraft/client/Camera.java`.

## Plan of Work

### Standalone build (milestone 1)

Create `prototypes/VEH-01/` with `settings.gradle.kts` (a first block `pluginManagement` with `gradlePluginPortal()` and `maven("https://maven.neoforged.net/releases")`, the foojay resolver plugin as in the root settings file, a version catalog `libs` read from `../../gradle/libs.versions.toml`, project name `veh01-prototype`), `gradle.properties` (`mod_id=veh01`, `mod_name=VEH-01 Vehicle Prototype`, `mod_version=0.0.1`), `build.gradle.kts` modelled on `mod/build.gradle.kts`, `src/main/resources/META-INF/neoforge.mods.toml`, `.gitignore` containing `run/`, and Java package `veh01`. Define run configurations `clientA` and `clientB` (game directories `run/clientA`, `run/clientB`, program arguments `--username PlayerA` and `--username PlayerB`), `server` (`run/server`, `--nogui`, `standardInput = System.in` on its task so typed commands arrive) and `gameTestServer` (`run/gametest`, with the no-test check). Add a `package-info.java` or readme line saying this is prototype code.

Start the report `docs/decisions/VEH-01-flight-representation.md` with the study above in its own words, so that R1 is recorded before the representation is built.

### Craft, seats and translation (milestone 2)

In `src/main/java/veh01/`, keep the game-independent arithmetic in one class, `CraftPose`: a craft has a position `P` (its reference point, the centre of the captured blocks' bounds), a rotation `q` from craft axes to world axes, and a reference point `pRef` in local block coordinates. A local point `p` is at `P + q(p - pRef)`, the convention of CORE-02 §7.

`CraftBlocks` holds the captured blocks: local position (each coordinate fits in 8 bits for every planned size) and an index into a palette, the list of distinct block states. Encode it compactly for spawn data and saving: the palette as block state IDs (`Block.getId`), then one packed position and palette index per block.

`CraftEntity extends Entity implements IEntityWithComplexSpawn`. Keep the physics box small (`EntityType.Builder.sized(1, 1)`), override `getBoundingBoxForCulling()` to return the box around the rotated craft, override `shouldRenderAtSqrDistance` to use that box, and override `tick()` without calling `super.tick()`, so vanilla fluid and block scans never run. Register with `clientTrackingRange(32)` and `updateInterval(1)`. `getControllingPassenger()` returns null. `canAddPassenger` allows up to the number of seats. Seat assignments are a synced `CompoundTag` from seat number to passenger UUID; never use the order of the passenger list. Override `positionRider` so that the rider's eye is at the seat's eye point: feet = pose(seat eye) minus (0, rider eye height, 0). A seat block at local `(x, y, z)` has its eye point at `(x+0.5, y+1.5, z+0.5)`. Override `getDismountLocationForPassenger` to return a point just outside the craft; testers are in creative mode and can fly, because a craft has no collision.

Commands under `/veh01`, permission level 2. Each craft gets a small number at capture, and `<craft>` below is that number or `all`: `build <200|2000|10000|50000>` places a hull at the caller's position; `capture <from> <to>` turns the non-air blocks in that box into a craft and removes them (flag 2, no neighbour updates); `board <player> <craft> <seat>`; `leave <player>`; `move <craft> linear <vx> <vy> <vz>` (metres, that is blocks, per second); `move <craft> spin <ax> <ay> <az> <degreesPerSecond>`; `move <craft> orient <yaw> <pitch> <roll>`; `move <craft> stop`; `sync <craft> <s1|s2>`; `remove <craft>`. In milestone 5, add `demo <craft>`, which runs a fixed sequence of ten-second phases: still, 40 m/s along x, 40 m/s back, then yaw, pitch and roll at 10 degrees per second, and finally restores the starting rotation.

The hull generator produces exactly the requested number of blocks. It makes a hollow box of iron blocks with glass bands at eye level on all four sides and large glass at the front, four stair-block seats in a clear cockpit at the front end, then fills interior floor layers from the bottom, outside the cockpit, until the count is reached. Width × height × length: 5×5×10, 11×11×40, 25×25×60 and 50×50×150. Seat blocks are recognised at capture as stairs placed on a gold block, so that hand-built craft work too.

The client renderer builds the geometry once: a stand-in `BlockAndTintGetter` over `CraftBlocks` (full sky light, one biome tint), `BlockRenderDispatcher.renderBatched` with side checking so hidden faces are dropped, one `VertexBuffer` per chunk render layer, rebuilt only when the craft changes and closed when it is removed. Time the build and log it. Draw with `RenderType.setupRenderState`, `drawWithShader` and `clearRenderState`, with the chunk offset uniform zero.

### Rotation, cameras and sync (milestone 3)

Server motion is a description: start position, start rotation, linear velocity, spin axis and rate, and `n`, the ticks since it started. Position is `p0 + v n/20`; rotation is the spin turned by `ω n/20` applied after `q0`. A move command re-anchors the description from the current pose. It is computed from `n`, never accumulated.

S1: the server sets the entity position each tick and syncs `q` as entity data; the client blends position over 3 ticks by overriding `lerpTo`, and blends rotation the same way. S2: the server syncs the description and `n` (again every 20 ticks); the client advances its own `n` each tick, nudges it towards the server's by at most a tenth of a tick per tick, snaps if more than 10 ticks out, sets the position from the formula and ignores position packets. In both, the client keeps the previous and current tick pose and the renderer blends between them by the partial tick. This matters: the camera blends between the rider's previous and current tick positions, so a renderer that evaluated the formula at a different instant would put the hull one tick away from the camera, 2 metres at 40 m/s.

Camera: in a `ViewportEvent.ComputeCameraAngles` handler, while the viewing player sits in a craft, combine the craft's blended rotation with the player's look (read as craft-relative) and set yaw, pitch and roll from the combined rotation using the convention above (decompose with JOML's `getEulerAnglesYXZ`, then yaw = 180 minus the y angle in degrees, pitch = minus x, roll = minus z). Position needs no event, because the rider's feet are placed to put the eye on the seat. The exterior camera is vanilla F5 with `CalculateDetachedCameraDistanceEvent` returning about 1.5 times the craft's longest side. If orbiting the seat proves poor for large craft, add a client key that centres the orbit on the craft with a mixin after `Camera.setup`, and report both. Rotate other players' models with the craft in `RenderLivingEvent.Pre` and `Post`, about the eye point.

Translucent glass drawn during entity rendering hides water and clouds behind it. First try drawing the solid layers in the entity renderer and the translucent layer in `RenderLevelStageEvent.AfterStage` `AFTER_TRANSLUCENT_BLOCKS`; record what still sorts wrongly, including glass of one craft seen through another.

### Sizes, comparison and headless numbers (milestone 4)

Make all four sizes capture, spawn and draw. If a size exceeds the packet limit or fails, record the size and symptom before attempting any fix; a fix is optional and time-boxed to half a day.

Display-entity spike, at most half a day: a command that creates one block-display entity per block riding a root entity, for 200 and 2,000 blocks, turned by setting each display's transformation. It is only compared on spawn traffic, server tick time and frame time.

Measure without a window in GameTests or a server run, and log as `VEH01_METRIC name=value` lines: encoded spawn bytes and their deflate-compressed size for the compact encoding and for a plain NBT structure list (what Create sends), saved entity size, and nanoseconds spent in the craft's tick and in positioning four riders.

### Recording and the test session (milestone 5)

Client command `/veh01rec start <label>` and `stop` writes `veh01-logs/<label>-<player>.csv` in the client's game directory, one row per frame (from `RenderFrameEvent`): time in nanoseconds, partial tick, camera position expressed in the local coordinates of the player's own craft, the drawn position and rotation of every craft, and the sync mode. Server command `/veh01 perf <label>` logs mean tick time over 30 seconds with its label.

The two scripts and the files below live under `prototypes/VEH-01/`, not the repository's own `tools/`. `tools/delayproxy.py` (Python 3 standard library only) forwards TCP from port 25566 to 25565, holds each direction's data for `--delay-ms` plus a random part of `--jitter-ms` without reordering, and writes bytes per second per connection to a CSV; with zero delay it is the traffic meter. `tools/analyze.py` reads the logs and prints, per recording, frame time mean and 99th percentile, the largest and root-mean-square shift of the seat camera relative to its own craft, and for other craft the largest and root-mean-square departure from a straight-line, constant-speed fit. Give it `unittest` tests with made-up data.

`server-template/` holds `server.properties` (`online-mode=false`, `level-type=minecraft\:flat`, `allow-flight=true`, `gamemode=creative`, `view-distance=16`, `simulation-distance=12`, `server-port=25565`); the instructions copy it to `run/server/` and have the requester accept the EULA there.

`TEST-SESSION.md` is written for someone who has read nothing else: the worktree directory to run in (`/Users/aarush/dev/space-mod/.claude/worktrees/VEH-01-initial-vehicles`), the exact commands for five terminals (server, proxy, client A, client B, and one for notes), both clients connecting through the proxy at `localhost:25566`, VSync off and frame limit unlimited, and a numbered list with a box to tick and a line for impressions per step. Keep it to about 45 minutes. The core is eight recordings of one `demo` run each, at 2,000 blocks: both players in one craft, or in two craft with only the second one moving; S1 or S2; no delay, or the proxy restarted with `--delay-ms 100 --jitter-ms 30`. During these, the players look through the windows in the cockpit view, use the exterior camera, and leave and take their seats again. Then, for each other size, one recording with whichever sync method looked better and one of the same view without any craft for comparison. Then the display-entity comparison. Say what to send back: the `veh01-logs` folders, the proxy CSV, the server log and the ticked list. Everything stays under `prototypes/VEH-01/run/`, where the next implementer session can read it.

Commit, tell the requester exactly which file to follow, and stop. Do not answer the smoothness question without the session.

### Analysis and report (milestone 6)

Run the analysis, write the report to R7 with a table of R6's measurements per size, state for each R5 scenario what the requester saw and what the logs show, and list what was not tested (more than two players, any machine other than the requester's, shader packs). Update `docs/architecture.md` §6 (the flight row and its hypothesis) and §14. Do not edit `docs/roadmap.md`. Commit `VEH-01: candidate C1` with the contract revision, commands, results, decisions and limitations in the message.

## Concrete Steps

All commands run from the repository root. On the requester's own machine:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    ./gradlew -p prototypes/VEH-01 build
    ./gradlew -p prototypes/VEH-01 runGameTestServer
    ./gradlew -p prototypes/VEH-01 runServer
    ./gradlew -p prototypes/VEH-01 runClientA
    ./gradlew -p prototypes/VEH-01 runClientB
    python3 prototypes/VEH-01/tools/delayproxy.py --listen 25566 --target 25565 --delay-ms 0 --log prototypes/VEH-01/run/proxy.csv
    python3 -m unittest discover -s prototypes/VEH-01/tools
    python3 prototypes/VEH-01/tools/analyze.py prototypes/VEH-01/run

An agent sandbox needs workarounds, none of them committed. Set `GRADLE_USER_HOME="$PWD/.gradle-home"` (Git ignores it), because `~/.gradle` is read-only. Java does not pick up the network proxy, and Minecraft's own files cannot be downloaded by ModDevGradle through it: the appendix of `docs/decisions/PLAT-01-platform-target.md` gives two scripts, `gw.sh` and `seed.py`, that solve both; save them in the scratchpad, outside the repository, and use `bash "$SCRIPTS/gw.sh" -p prototypes/VEH-01 <task>`. Gradle's daemon log records the proxy password, which `gw.sh` deletes. If a download host is refused, state the host and ask; do not work around the sandbox.

Also confirm the product build is unchanged:

    ./gradlew build
    git diff main -- core mod settings.gradle.kts gradle

The second command prints nothing.

## Validation and Acceptance

Automated, and required to pass before the candidate: the prototype's `build`; `runGameTestServer`, which must report completed tests and no failure; the Python tests; the root `./gradlew build`.

GameTests to write, using armor stands as riders: capturing a generated 200-block hull gives 200 blocks with unchanged states and leaves air behind; encoding then decoding spawn data gives the same blocks; a fifth rider is refused and seat numbers survive a rider leaving; motion after 40 ticks matches the formula and does not depend on how it was reached; and this worked example. A craft at `P = (0, 100, 0)` with `pRef = (2.5, 2.5, 5)` turned 90 degrees about world +y maps a local offset `(x, y, z)` to `(z, y, -x)`. The seat eye point `(2.5, 1.5, 8.5)` has offset `(0, -1, 3.5)`, so the eye is at `(3.5, 99, 0)` and a rider with eye height 1.62 has feet at `(3.5, 97.38, 0)`.

By hand, in the requester's session: a rider's view does not shake against the hull, the other craft moves evenly, windows show what is behind them, and F5 shows the whole craft. Whether these hold is the result of the research; a failure is reported, not hidden.

## Idempotence and Recovery

Builds, tests and analysis can be rerun freely. `build` and `capture` change only the prototype's own test world under `prototypes/VEH-01/run/`, which can be deleted to start over. A craft that cannot be removed by command can be removed with `/kill @e[type=veh01:craft]`. If a large craft makes a client crash on joining, delete `run/server/world` and record the crash and size. Stop only server, client and proxy processes you started.

## Artifacts and Notes

Headless measurements: `prototypes/VEH-01/metrics-headless.txt` and the report draft, section 2.

Blocked in this session: `git merge main` fails in the agent sandbox because it cannot write `docs/tasks/REND-04-initial-celestial-rendering.md` (error: `unable to create file docs/tasks/REND-04-initial-celestial-rendering.md: Operation not permitted`). The failed merge made no commit and I removed the nine files it had half-written (all byte-identical to `main`, none mine). `main` has gained SPACE-01 changes under `mod/`, so the candidate needs the next launcher start (`space-agent VEH-01 implementer`, which merges `main`) before check M2 can pass. Nothing in this branch changes `core/`, `mod/`, `settings.gradle.kts` or `gradle/` relative to the merge base `5039a82`.

For the test session: follow `prototypes/VEH-01/TEST-SESSION.md`.

## Interfaces and Dependencies

No dependency beyond NeoForge 21.1.268 (which includes JOML for vectors and quaternions) and the Python standard library. At the end of milestone 3 these exist in `prototypes/VEH-01/src/main/java/veh01/`: `CraftPose` (pose arithmetic, no entity types), `CraftBlocks` (palette, encode, decode), `CraftMotion` (the description and its evaluation at tick `n`), `CraftEntity`, `CraftCommands`, `HullGenerator`, `gametest/CraftGameTests`, and under `client/`: `CraftRenderer`, `CraftMesh`, `CameraHandlers`, and in milestone 5 `FrameRecorder`.

---

Revision note (2026-12-14, implementer): progress, discoveries, decisions, outcomes and artifacts updated through milestone 5; the plan of work is unchanged.

Revision note (2026-12-14): first version, written by the planning agent from the roadmap, the requester's three choices and a source study.

Revision note (2026-12-15, implementer): progress, decisions and outcomes updated after the requester's test session and the analysis; the plan of work is unchanged.
