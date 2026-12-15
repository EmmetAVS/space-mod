# Build the placeholder spacecraft (VEH-02)

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node **VEH-02** (`docs/roadmap.md`), verification level V0. The binding authority is the approved task spec `docs/tasks/VEH-02-placeholder-spacecraft.md` on `main`. This plan says how to build it and may not change what it requires; if a requirement proves wrong or infeasible, record `CR-<n> (proposed)` here with evidence and stop the dependent work. At the start of implementation, record the contract revision here, obtained with `git log -1 --format=%H main -- docs/tasks/VEH-02-placeholder-spacecraft.md`.

## Purpose / Big Picture

Today a player can be sent to an empty dimension with a sky (`/spacemod space enter @s`) and there is nothing else there. After this work, an operator types `/spacemod craft spawn` and a spacecraft appears: a 7 by 5 by 13 cabin with windows and four seats. A player right-clicks a seat and sits in it, looks out of the windows, presses F5 to see the craft from outside, and sneaks to get up. An operator types `/spacemod craft spin <id> roll 10` and the craft rolls with everyone in it. A second player in a second craft sees all of this through their own windows. The requester sees it working by running a dedicated server and two clients and walking the ten checks in the task spec.

## Progress

- [x] (2026-12-15) Planning: task spec and this ExecPlan drafted. No code written or prototyped.
- [x] (2026-12-15) Implementation started against contract revision `d3a0d4806218a4261ca183197d9b32977364ad95`.
- [x] (2026-12-15) M1: design description, pose maths, motion maths, seat ray maths, with unit tests.
- [x] (2026-12-15) M2: craft entity, commands, server-side seating and movement, with game tests (21 game tests pass, five consecutive runs). The server-side lifecycle handling and tests planned for M4 landed here, because the entity had to be written around them.
- [x] (2026-12-15) M3: client drawing, lighting, cockpit view, exterior camera, right-click seating. Compiled and the server side tested; none of it has been seen in a game window.
- [x] (2026-12-15) M4: lifecycle and persistence cases, two-client run configuration (`runClient`, `runClient2`), restart checked on a real dedicated server, candidate C1.
- [ ] Requester: the ten two-client checks of the task spec.

## Surprises & Discoveries

- Observation: the prototype this work draws on was only ever looked at in a daylit overworld, and the space dimension is dark.
  Evidence: `mod/src/main/resources/data/spacemod/dimension_type/space.json` has `"ambient_light": 0.0`, `"has_skylight": false` and `"fixed_time": 18000`. The prototype's mesh is lit with sky light 15 and block light 0 (`prototypes/VEH-01/src/main/java/veh01/client/CraftMesh.java`, class `View`), and player models take their light from the world. Ported unchanged, craft and riders would likely be near black. This is reasoned from the files; it has not been run.

- Observation: the plan's suspected fix for the one-player-vehicle trap is the right one and is sufficient.
  Evidence: in 1.21.1 `PlayerList.remove`, `ServerPlayer.addAdditionalSaveData` and `Entity.shouldBeSaved` all branch on `Entity.hasExactlyOnePlayerPassenger()`, which is public and overridable. `CraftEntity` returns false; the game test `logoutAsTheOnlyRider` asserts the craft is saved with its chunk, is not in the player's data, and survives the logout.

- Observation: how many ticks a chunk takes to start ticking entities is not bounded on the game test server, which runs ticks without pausing while chunks load on other threads.
  Evidence: with a fixed 40-tick wait, 7 of 13 new tests failed; with a player alone and a wait-until, all 13 timed out at 400 ticks. The tests now hold their chunks with a region ticket (not `setChunkForced`, because SPACE-01's `spaceKeepsNoChunks` asserts the level has no forced chunks) and wait until the chunks tick entities.

## Decision Log

- Decision: one entity per craft, drawn by the mod's own code from level render stages; seats numbered and synced separately from the passenger list; rotation sent as synced entity data next to vanilla position packets, both blended by the client over three ticks.
  Rationale: this is what the VEH-01 prototype measured and recommended (`docs/decisions/VEH-01-flight-representation.md`, sections 0 and 4). The alternative sync it tried was less smooth and saved no traffic.
  Date/Author: 2026-12-15, planning agent.

- Decision: send a design ID, not blocks. No palette encoding.
  Rationale: the design is fixed and both sides have the same code. The prototype's compact block encoding exists for captured, player-built craft and belongs to ASSY-02.
  Date/Author: 2026-12-15, planning agent.

- Decision: pose, motion and ray maths live in a new Minecraft-free package `spacemod.craft.math` inside `mod/`, with their own small vector and quaternion records. Not in `core`.
  Rationale: the VEH-01 report says motion belongs in the Minecraft-free core, but the mod does not embed `core` until PLAT-03, which is not a dependency of this node. REND-04 solved the same problem with `mod/src/main/java/spacemod/sky/`, unit-tested by the mod's ordinary `test` task without loading game classes. This motion is debug movement that FLY-01 replaces with core-driven state, so moving it later costs little. JOML may be used at the Minecraft boundary (entity and renderer classes), where the game provides it.
  Date/Author: 2026-12-15, planning agent.

- Decision: right-click seating is a client-side ray test against seat boxes followed by a custom packet (craft entity ID, seat number) that the server validates.
  Rationale: vanilla entity picking uses one axis-aligned box. A box big enough to contain a rotated 13-block craft would contain the player standing in the cabin and swallow every click. The craft keeps a small box and is not pickable.
  Date/Author: 2026-12-15, planning agent.

- Decision: debug movement is by command only.
  Rationale: the roadmap gives pilot controls to CTRL-01. Recorded in the spec (R5) for the requester to confirm at approval.
  Date/Author: 2026-12-15, planning agent.

- Decision: permission is checked when a craft command runs, not with Brigadier's `requires`.
  Rationale: the spec requires a refused command to say why. `requires` hides the command, so the player would be told it is unknown. The cost is that players without permission see the command names in completion.
  Date/Author: 2026-12-15, implementation agent.

- Decision: "teleported away" is detected from NeoForge's `EntityTeleportEvent` family, plus vanilla's own `stopRiding` in `ServerPlayer.teleportTo(level, ...)`, not by comparing the rider's position with the seat.
  Rationale: the server applies the position of an earlier teleport again when the client acknowledges it, so on a moving craft a position comparison would unseat players who had only just sat down.
  Date/Author: 2026-12-15, implementation agent.

- Decision: mounting a craft is refused unless the craft itself is assigning a seat (`EntityMountEvent`).
  Rationale: otherwise `/ride` or another mod's forced mount would add a passenger with no seat, or a non-player.
  Date/Author: 2026-12-15, implementation agent.

- Decision: in the cockpit view the camera is placed at the craft pose's seat eye point every frame, rather than left on the player's interpolated position as in the prototype.
  Rationale: the player's position is interpolated linearly between ticks and the craft's rotation spherically. R4 asks for the interior to stay still on screen.
  Date/Author: 2026-12-15, implementation agent.

- Decision: camera roll is computed as the residual after the chosen yaw and pitch, replacing the prototype's special case within 1e-6 rad of vertical.
  Rationale: the three angles then compose to the intended rotation however ill-conditioned yaw is, including near but not at vertical. Unit tests check reconstruction over a grid and continuity through both poles.
  Date/Author: 2026-12-15, implementation agent.

## Outcomes & Retrospective

Built in one session at the standard tier, as planned, with no change requests and no requester interventions before candidate C1. The server side is covered by 14 new game tests and the maths by unit tests; restart persistence was also checked by hand on a dedicated server. Nothing drawn or clicked has been seen in a game window, so R4, the client half of R3 and R6's smoothness rest on the requester's ten checks. The candidate message lists the limitations.

## Context and Orientation

The repository is a Gradle multi-project build (Java 21, Minecraft 1.21.1, NeoForge 21.1.268, ModDevGradle). `core/` is an orbital-mechanics library with no game classes; this node does not touch it. `mod/` is the NeoForge mod, ID `spacemod`. Run everything from the repository root with `./gradlew`.

What already exists in `mod/src/main/java/spacemod/`:

`SpaceMod.java` is the mod entry point. It takes no constructor arguments yet; registering an entity type needs the mod event bus, so it will take an `IEventBus`.

`space/SpaceDimension.java` holds the key of the empty dimension `spacemod:space` and the enter and leave logic. `space/SpaceCommands.java` registers `/spacemod space enter|leave`; the permission requirement is on the `space` child, not on the `spacemod` root, so a second registration of `literal("spacemod").then(literal("craft")...)` merges cleanly. `space/SpaceEnvironment.java` makes players weightless in space with a transient attribute modifier.

`sky/` is a Minecraft-free package of sky calculations with unit tests in `mod/src/test/java/spacemod/sky/`, and `client/` draws that sky. Client classes are marked `Dist.CLIENT` and must never be loaded by a dedicated server.

`gametest/` holds game tests. A game test is a test that runs inside a real headless Minecraft server, started by `./gradlew :mod:runGameTestServer`; tests live in the main source set. That server does not load datapack dimensions by itself, so `gametest/SpaceTestLevel.java` adds `spacemod:space` to it. `gametest/SpaceGameTests.java` shows how to log a mock player in and out (`join` and `remove`, using an embedded Netty channel), run a command at a permission level, and assert. The Gradle task deletes the test world before each run and fails if no test completed.

A proof of concept for almost all of the risky parts exists under `prototypes/VEH-01/src/main/java/veh01/`. It is a separate build and does not ship. Read it and rewrite what is needed into `mod/`; do not add it as a source directory. The useful files are `CraftPose.java` (pose and camera angles), `CraftEntity.java` (seats, client blending, rotation sync), `Veh01.java` (entity registration, unseating on logout), `client/CameraHandlers.java` (cockpit view, exterior camera, tilted riders), `client/CraftMesh.java` and `client/CraftDrawing.java` (building and drawing a mesh of block models), `client/Veh01Client.java` (which events to listen to), and its `accesstransformer.cfg` (an access transformer is a NeoForge file that makes a private game method public; the exterior camera needs `Camera.setPosition(DDD)` public). Its report is `docs/decisions/VEH-01-flight-representation.md`.

Terms used below. The craft's centre is the middle of the design's bounding box, `(3.5, 2.5, 6.5)` in craft-local block coordinates. Craft-local coordinates have their origin at the low corner of the bounding box, +y up and +z towards the nose; with that handedness +x is the craft's left. A pose is a position P of the centre plus a unit quaternion q (a four-number representation of a rotation) taking craft-local directions to world directions, so a local point p is at P + q(p - centre). The level render stage is a NeoForge client event fired at fixed points while the world is drawn, where a mod may draw its own geometry.

## Plan of Work

### Milestone 1: the design and its maths

At the end of this milestone there is no visible change in game, but everything that can be tested without Minecraft exists and is tested.

In `mod/src/main/java/spacemod/craft/math/` write the Minecraft-free parts: a vector record, a quaternion record, `CraftPose` (local to world and back), `CraftMotion`, `CameraAngles` and `SeatRay`.

`CraftMotion` is immutable: start position, start rotation, world velocity in m/s, a craft-local spin axis and a rate in rad/s. Pose at n ticks is computed from n and never accumulated: position is start + v n/20, rotation is startRotation multiplied on the right by the rotation of rate n/20 about the local axis. Changing velocity or spin first re-anchors at the current n, which is what makes changes continuous. The signs required by the spec come out as: nose right is a negative right-handed turn about local +y, nose down is a positive turn about local +x, right side down is a positive turn about local +z. Unit tests must assert these by where the nose, roof and right side end up, not by re-stating the formula. A Minecraft yaw of Y degrees for a level craft is a turn of -Y about world +y (yaw 0 faces +z, yaw 90 faces -x).

`CameraAngles` ports `CraftPose.cameraAngles` from the prototype: compose the craft rotation with the rider's craft-relative look, `rotationYXZ(PI - yaw, -pitch, 0)`, and decompose back into Minecraft camera yaw, pitch and roll. Keep its special case at pitch plus or minus 90, where yaw and roll are not separable: set roll to 0 and read yaw from where the camera's side axis points. Without it the view shook in VEH-01. Test by sweeping yaw in 0.1 degree steps at pitch 90 and -90 under several craft rotations and asserting that the reconstructed camera rotation changes by a comparably small angle each step.

`SeatRay` takes a world-space ray, a pose and the design, transforms the ray into craft-local coordinates, intersects it with each seat's box and returns the nearest seat index and distance, or nothing. Test misses, hits from inside the cabin, hits on a yawed and rolled craft, and the nearest of two seats on one ray.

The design itself is a class `spacemod/craft/CraftDesign.java` listing, for each local position, a symbolic block kind, plus the four seat positions. Keep it free of game classes (map kinds to vanilla `BlockState`s in the client) so it can be unit tested. A suitable layout: size 7 wide (x 0..6), 5 tall (y 0..4), 13 long (z 0..12); floor at y 0 and roof at y 4 of iron blocks; walls of iron blocks on x 0, x 6 and z 0; glass on both side walls at y 2 and 3 for z 3..11; glass across the front wall z 12 at y 2 and 3; seats drawn as stairs facing forward, the pilot at (3, 1, 10) and passengers at (2, 1, 7), (4, 1, 7) and (3, 1, 4). A seat's eye point is its block position plus (0.5, 1.5, 0.5), which puts it at y 2.5, level with the windows. Adjust freely within the spec's R1.

Run `./gradlew :mod:test` and expect the new tests to pass alongside the existing sky tests.

### Milestone 2: the entity, commands and server behaviour

At the end of this milestone a craft exists on the server, can be spawned, listed, sat in, moved and removed by command, and game tests prove it. It is invisible on a client until milestone 3.

Add `spacemod/craft/CraftEntities.java` (a `DeferredRegister` for the entity type `spacemod:craft`, category `MISC`, size 1 by 1, client tracking range 32, update interval 1, fire immune) and register it from `SpaceMod`. Add `spacemod/craft/CraftEntity.java`. It holds the craft ID (`UUID.randomUUID()` at spawn, saved in NBT, included in spawn data), a `CraftMotion` on the server, a synced quaternion and a synced seat map from seat number to player UUID. On each server tick it sets its position and rotation from the motion. On the client it blends position (override `lerpTo`) and rotation towards the last received values over three ticks, as the prototype does. Spawn data carries the craft ID and the current rotation, so a late client starts correctly. It saves position and rotation and deliberately does not save velocity, spin or seats, which gives "stopped, seats free" after a restart. It never returns a controlling passenger, so no client can drive it.

Put seating in one server-side method that both the command and, later, the packet call, returning either success or a reason for refusal. Port the prototype's approach: remember the requested seat in a field, call `startRiding(this, true)` (forced, or vanilla's cooldown after dismounting blocks an immediate re-seat), and assign the seat in `addPassenger`; clear it in `removePassenger`. Override `positionRider` to put the rider so their eyes are at the seat's eye point under the current pose, and `getDismountLocationForPassenger` to leave them inside the cabin next to the seat they had. A separate method applies the extra checks for player-initiated requests (not a spectator, within 6 blocks of the seat).

Add `spacemod/craft/CraftCommands.java` with the commands of the spec's R2 and R5, following the style of `space/SpaceCommands.java`. Resolve `<craft>` by ID prefix over the loaded `CraftEntity`s of all levels and offer the loaded IDs as suggestions.

Add `spacemod/gametest/CraftGameTests.java`. Move the helpers it shares with `SpaceGameTests` (join, remove, space level lookup, running a command) into a package-private helper class rather than copying them. Entities only tick in loaded, entity-ticking chunks, so movement tests should put a joined mock player in space next to the craft and assert with `succeedWhen` or `runAfterDelay` and a generous timeout. Game tests share one server, so each test spawns its craft at its own far-apart position and removes its craft and players in all outcomes.

Run `./gradlew :mod:runGameTestServer` and expect `BUILD SUCCESSFUL` and a log line reporting all tests complete.

### Milestone 3: seeing it and sitting in it

At the end of this milestone the craft is usable from a game window.

In `mod/src/main/java/spacemod/client/craft/` add: a no-op entity renderer (the craft is not drawn through the entity renderer, because the game skips entities whose chunk section is not compiled); a mesh built once per client session from `CraftDesign` and vanilla block models, following `CraftMesh`; drawing of every known craft at `AFTER_ENTITIES` for solid layers and `AFTER_TRANSLUCENT_BLOCKS` for glass, following `CraftDrawing`; and camera handlers following `CameraHandlers`: camera angles from `ViewportEvent.ComputeCameraAngles`, distance from `CalculateDetachedCameraDistanceEvent` (1.5 times the longest side worked in the prototype), re-centring the detached camera on the craft in `ViewportEvent.ComputeFov`, and rider tilt in `RenderLivingEvent.Pre` and `Post`. Add `mod/src/main/resources/META-INF/accesstransformer.cfg` with the one `Camera.setPosition` line; ModDevGradle picks up that path by default, verify that it does.

For light, have the mesh's stand-in block view report block light 15 so the hull is full bright, and raise `ambient_light` in `space.json` until seated player models are clearly visible (try 0.6). Check that the existing space game tests still pass.

For right-click seating, listen to `InputEvent.InteractionKeyMappingTriggered` for the use key and the main hand. Build the ray from the player's eye and true world look direction. While seated, the player's stored yaw and pitch are relative to the craft, so the world direction is the craft rotation applied to the look vector; using the raw look would select the wrong seat on a turned craft, and this deserves a unit test. If `SeatRay` finds a seat within 4.5 blocks and no vanilla block or entity hit is nearer, cancel the event and send the packet. Register the packet as a serverbound payload through `RegisterPayloadHandlersEvent`, handle it on the main thread and pass it to the validated server method from milestone 2. Treat the entity ID and seat number as untrusted.

If a window can be opened, look at it: `./gradlew :mod:runClient`, create a creative world with cheats, `/spacemod space enter @s`, `/spacemod craft spawn`, right-click a seat. An agent sandbox normally cannot open a window; then state in the candidate message that nothing here was seen, and lean on unit tests for the maths.

### Milestone 4: lifecycle, restart and the candidate

At the end of this milestone every requirement in R7 has a test and the requester has what they need to run the two-client check.

The known trap is vanilla's handling of a vehicle with exactly one player in it: the game treats such a vehicle as belonging to that player, saving it into the player's data and removing it from the world when they log out, and leaving it out of the chunk's saved entities. VEH-01 hit the logout case and fixed it by unseating the player in `PlayerEvent.PlayerLoggedOutEvent`. That alone may not cover an autosave followed by a crash, or the save that runs at server stop before players are removed. The planner has not read the 1.21.1 sources for this, so write the tests first and read `PlayerList.remove`, `ServerPlayer.addAdditionalSaveData`, `Entity.shouldBeSaved` and `Entity.hasExactlyOnePlayerPassenger` in the decompiled sources. The likely right fix is for `CraftEntity` to report that it never has exactly one player passenger, so it is always saved with its chunk and never with a player. The tests to write: with one player seated, the craft reports that it should be saved and the player's saved data contains no `RootVehicle` tag; after that player is logged out the craft is still in the level once; a craft saved to NBT while moving with a rider and loaded again has the same ID and pose, zero velocity and spin and no occupied seat.

Add the remaining game tests from the spec (death, `/spacemod space leave` while seated, teleport while seated, removal with riders).

Give the requester a way to run two clients on one machine. Add a second client run to `mod/build.gradle.kts` (for example `client2`) with its own game directory under `mod/run/` and the program arguments `--username PlayerB`, and give the first client `--username PlayerA` without breaking `runClient` for ordinary use. The dedicated server in `mod/run/` needs `eula=true` and `online-mode=false` in its local, uncommitted files. Put the exact commands, including joining `localhost`, opping both players from the server console, and the ten checks' commands, in the candidate message. `prototypes/VEH-01/TEST-SESSION.md` shows a procedure that worked.

Run the full set of commands below, update this plan's living sections and `docs/architecture.md` section 6 only if something there became false, and commit `VEH-02: candidate C1`.

## Concrete Steps

From the repository root (the node worktree):

    ./gradlew build
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop

All three must exit 0. `build` runs the `core` tests, the mod's unit tests and the core boundary check. `runGameTestServer` must report at least one completed test and no failures. `runServer -PsmokeStop` starts a dedicated server and stops it by itself; it is the check that no client class is loaded server-side. If Gradle cannot write its home directory or reach a repository from an agent sandbox, use a workaround that is not committed and list it in the candidate message.

Commit at the end of each milestone with a message starting `VEH-02:`, for example `VEH-02: craft entity, commands and seating (M2)`.

## Validation and Acceptance

Acceptance is defined by the task spec's "Acceptance criteria" section. In short: the three commands above pass with the tests the spec lists, and the requester walks the spec's ten two-client checks. The behaviour that matters most, because it is what the roadmap asks for, is check 2: two players, each right-clicked into a seat of a different craft, each seeing the other seated in the other craft through glass. A candidate whose tests pass but whose craft is invisible or black in space has not met the spec.

## Idempotence and Recovery

All build and test commands can be repeated. The game test task deletes its own world first. Manual runs keep their world in `mod/run/`, which is git-ignored; deleting a test world there is safe. Nothing in this work migrates existing data. If a milestone has to be abandoned halfway, commit what compiles and record the state in `Progress`.

## Artifacts and Notes

Numbers from VEH-01 that bound expectations, so that a performance detour is not taken needlessly: a 2,000-block craft of this representation built its mesh in a few milliseconds, sent under 1 KB/s to an onlooker while turning, and was indistinguishable from no craft in server tick time. This design has under 500 blocks. No performance work is planned.

## Interfaces and Dependencies

No new libraries. At the end of the work the following exist, with names free to change if the Decision Log says why:

    spacemod.craft.math.CraftPose      toWorld(Vec), toLocal(Vec)
    spacemod.craft.math.CraftMotion    poseAt(long ticks), withVelocity(...), withSpin(...), stopped(...)
    spacemod.craft.math.CameraAngles   of(Quat craft, float yaw, float pitch) -> yaw, pitch, roll
    spacemod.craft.math.SeatRay        nearest(origin, direction, maxDistance, pose, design) -> seat or none
    spacemod.craft.CraftDesign         size, blocks, seats
    spacemod.craft.CraftEntity         craftId(), board(ServerPlayer, int), seatOf(Entity)
    spacemod.craft.CraftCommands       registers /spacemod craft ...
    spacemod.client.craft.*            drawing, cameras, seat click

---

Revision note, 2026-12-15: first version, written by the planning agent for approval together with the task spec.
