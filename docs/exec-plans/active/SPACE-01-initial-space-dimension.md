# Add the shared space dimension and a debug command to enter and leave it

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node SPACE-01 (`docs/roadmap.md`). The binding requirements are in `docs/tasks/SPACE-01-initial-space-dimension.md`, cited here as R1 to R10. That file wins over this one. The implementer never edits it; a requirement that proves wrong or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and dependent work stops.

Contract revision: `a3c083a5466c8fd5b63f89316ec6f638df6b97f5` (the approval commit on `main`).

## Purpose / Big Picture

After this work the mod has one shared dimension, `spacemod:space`, that is empty: no blocks, no sun or stars in the sky, no weather. A player with operator permission can type `/spacemod space enter` to go there and `/spacemod space leave` to come back. In the space dimension the player is weightless, so they do not fall. The dimension is loaded on every start, and a player who is there when the server stops is there again after a restart. Later nodes (VEH-02, REND-04, REGION-01) place craft, celestial bodies and regions in this dimension.

## Progress

- [x] (2026-12-14) Planning: task spec and this ExecPlan drafted.
- [x] Requester: approve (contract revision `a3c083a`).
- [x] (2026-12-14) Milestones 1 to 5: dimension data, black sky, commands, weightlessness, weather reset and game tests; committed as `84f1e1a` (one commit, not one per milestone).
- [x] (2026-12-14) Validation from a clean build and negative controls.
- [x] (2026-12-14) Candidate C1; its commit message holds the evidence.
- [ ] Requester: client and restart checks (R3, R8, R5 to R7 in a window).
- [ ] Requester: accept.

## Surprises & Discoveries

- Observation: the GameTest server never loads datapack dimensions. `GameTestServer.create` calls `bake` on the flat world preset with an empty dimension registry.
  Evidence: the first game test run reported "space dimension is not loaded" in every space test, while `runServer` saves `spacemod:space`.

- Observation: a level takes the overworld's saved rain and thunder flags when it is constructed (`Level.prepareWeather`), and `advanceWeatherCycle` does nothing without skylight, so a server that starts in rain leaves the space dimension raining.
  Evidence: with the reset disabled, `weather rain`, `stop`, restart, then `execute in spacemod:space if predicate {condition:"minecraft:weather_check",raining:true}` printed SPACE-RAINING; with it enabled the same commands printed SPACE-DRY.

- Observation: NeoForge 21.1.268 posts `LevelEvent.Load` with a null level for datapack dimensions, because `MinecraftServer.createLevels` looks up `levels.get(...)` with a `LevelStem` key.
  Evidence: MinecraftServer.java line 425 in the NeoForge sources jar.

- Observation: the GameTest world persisted between runs, so saved all-air chunks hid a terrain change.
  Evidence: a stone layer added to the dimension file passed `spaceIsAllAir` until the world was deleted first; after that it failed with "blocks in chunk [-16, -16]".

- Observation: the vanilla flying kick does not apply to a player with zero gravity, so no mod code is needed for it.
  Evidence: `ServerGamePacketListenerImpl.getMaximumFlyingTicks` returns `Integer.MAX_VALUE` below 1e-5.

- Observation: vanilla keeps no spawn chunks and no forced chunks in the space dimension.
  Evidence: `spaceKeepsNoChunks` passes with no release code, and fails when the spawn chunk is forced.

## Decision Log

- Decision: the dimension is defined by data (a dimension JSON and a dimension-type JSON under `mod/src/main/resources/data/spacemod/`), not by Java registration code.
  Rationale: Minecraft loads datapack dimensions with the server on every start, which is what R1 and R8 need, and it keeps the dimension in one place where a later port (PLAT-05) can copy it.
  Date/Author: 2026-12-14, planning agent.

- Decision: the terrain comes from the built-in `minecraft:flat` generator with no layers, in the `minecraft:the_void` biome, with no features, lakes or structures.
  Rationale: this generator writes only air, so no block exists anywhere (R2) and no mod code runs per chunk. The generator's exact settings are checked in Milestone 1 against the game's own loader; if the flat generator refuses an empty layer list, the fallback is a `minecraft:noise` generator with an empty noise settings set, and this entry is updated.
  Date/Author: 2026-12-14, planning agent.

- Decision: no spawn chunks and no forced chunks in the space dimension, by not adding any mod code that forces chunks. Vanilla's spawn-chunk handling for the overworld is not changed.
  Rationale: R4. The planning agent does not yet know whether vanilla keeps spawn chunks for non-overworld levels in 1.21.1; Milestone 1 measures it with a game test on the forced-chunk set. If vanilla does keep them, the mod clears them for the space level only and the evidence says so.
  Date/Author: 2026-12-14, planning agent.

- Decision: no sky, weather or mob spawning is turned off by a separate mechanism unless the checks in Milestone 1 and 2 show it is needed. The dimension type sets `has_skylight` to false, `natural` to false, `monster_spawn_light_level` and `monster_spawn_block_light_limit` to zero, and `ambient_light` to zero.
  Rationale: without skylight and with no surface there is no precipitation placement and no spawning surface. Rain is a visual and state flag; if it can still be set, Milestone 1 finds it and the ExecPlan adds the smallest forcing rule.
  Date/Author: 2026-12-14, planning agent.

- Decision: the sky is drawn by a client-only `DimensionSpecialEffects` registered under `spacemod:space` through NeoForge's `RegisterDimensionSpecialEffectsEvent`, with no sky type, no cloud layer and no ground. The dimension type names it in its `effects` field.
  Rationale: the vanilla `minecraft:the_end` effects draw the end sky, and the overworld effects draw the day sky; neither is plain black. This is client code, so it lives in a package that only loads on the client (`spacemod.client`). Stars are REND-04's work and are not drawn here.
  Date/Author: 2026-12-14, planning agent.

- Decision: the command root is `/spacemod`, with subcommands `space enter <targets>` and `space leave <targets>`, both at permission level 2.
  Rationale: the mod ID is temporary (PLAT-02), so the root is the mod ID; a second root would be one more name to rename later. Level 2 is the level of vanilla's own debug commands such as `/teleport`.
  Date/Author: 2026-12-14, planning agent. The requester confirms the command names at approval.

- Decision: the entry point is (0.5, 64.0, 0.5) in the space dimension, and leaving returns to the overworld shared spawn position.
  Rationale: a fixed point is the smallest thing that satisfies R5; the later nodes move players by their own rules. Returning to the shared spawn needs no saved data, so it survives a restart without extra storage (R8). The requester confirms at approval.
  Date/Author: 2026-12-14, planning agent. The requester confirms at approval.

- Decision: players in the space dimension are weightless by setting their gravity attribute modifier (`spacemod:weightless`, operation add of minus the default gravity value), applied on dimension change into space and on login in space, and removed on dimension change out of space. A player logging in outside space has no modifier.
  Rationale: R7. Vanilla saves attribute modifiers with player data, so a modifier left on a player who logs out in space would make them weightless in the overworld after a restart; the login rule removes that case. Using an attribute modifier avoids changing the player's movement code.
  Date/Author: 2026-12-14, planning agent. The requester confirms this decision at approval, because it changes how a player feels in the dimension.

- Decision: no mod code runs per tick in the space dimension except the modifier handling above.
  Rationale: the dimension has no content, so there is nothing to update. Keeps the cost at zero when nobody is there.
  Date/Author: 2026-12-14, planning agent.

- Decision: weather flags inherited from the overworld are cleared once, at `ServerStartingEvent`. There is no per-tick weather code.
  Rationale: replaces the plan's per-tick fallback, since a level without skylight never updates them again. `LevelEvent.Load` is unusable here (see above). The same handler logs "Space dimension spacemod:space loaded" for the smoke run.
  Date/Author: 2026-12-14, implementer.

- Decision: the dimension type also sets `fixed_time` to 18000.
  Rationale: vanilla blends the biome's sky colour into the background, scaled by the time of day. At midnight the scale is zero, so the background is black without a custom biome.
  Date/Author: 2026-12-14, implementer.

- Decision: weightlessness is a transient modifier that multiplies total gravity by zero, set or removed in one `EntityJoinLevelEvent` handler. This replaces the planned saved, additive modifier with separate dimension-change and login handlers.
  Rationale: a transient modifier is never written to player data, so R7 after a restart needs no cleanup; login, teleport, portal and respawn all pass through this event; multiplying gives zero whatever other modifiers exist.
  Date/Author: 2026-12-14, implementer.

- Decision: on the GameTest server only, `spacemod.gametest.SpaceTestLevel` builds the space level from the mod's dimension JSON and adds it to the server. It reads the private `storageSource` field by reflection and refuses to run if the level already exists.
  Rationale: the spec requires game tests run by `runGameTestServer`, which ignores datapack dimensions. The alternatives were a mixin into a synthetic lambda or an access transformer for test-only code. The game tests therefore check the dimension's definition and behaviour; that a real server loads it on every start (R1) is shown by the smoke run.
  Date/Author: 2026-12-14, implementer.

- Decision: `runGameTestServer` deletes its world before each run.
  Rationale: see the persisted-world observation.
  Date/Author: 2026-12-14, implementer.

## Outcomes & Retrospective

(2026-12-14) R1 to R10 are implemented. Eight game tests, the build, the core check and the server smoke run pass in the agent sandbox. The sky in a client (R3), the feel of weightlessness, and a restart with a real player (R8) are unchecked until the requester runs a client. The inherited weather and the null load event would both have failed silently.

## Context and Orientation

All paths are relative to the repository root, which for this work is the node's Git worktree (a separate working copy on branch `node/SPACE-01-initial-space-dimension`). Never work in the main checkout.

The build has two Gradle projects: `core`, the pure-Java orbital library, and `mod`, the NeoForge mod. `mod/build.gradle.kts` defines the run configurations: `runClient`, `runServer` (a headless dedicated server; `-PsmokeStop` makes it stop itself through the `spacemod.smoke.autostop` system property), and `runGameTestServer` (runs the game tests in `mod/run/gametest` and fails unless the log reports at least one completed test). `gradle/libs.versions.toml` names the versions. `gradle/core-boundary.gradle.kts` is the boundary check; do not change it.

`mod/src/main/java/spacemod/SpaceMod.java` is the entry point. It logs "Space Mod loaded" and, when auto-stop is set, halts the server once it has started. `mod/src/main/java/spacemod/gametest/SmokeGameTests.java` holds the existing game test, which uses the template `empty` (`mod/src/main/resources/data/spacemod/structure/empty.nbt`). Game tests run in the overworld test area, so a space test must travel to the space dimension itself.

Terms. A dimension is a separate world with its own registry key; a dimension type is its set of rules (height, sky, ambient light, natural spawning). A datapack is a folder of JSON the game reads on start; `data/<namespace>/dimension/*.json` defines a dimension and `data/<namespace>/dimension_type/*.json` a dimension type. A chunk is a 16 by 16 column of blocks; spawn chunks are chunks the server keeps loaded around the spawn point. A forced chunk is one kept loaded on purpose. A game test (GameTest) is Minecraft's in-game test, run by the game itself. An attribute modifier changes one of a player's numeric properties, such as gravity, and is saved with the player.

NeoForge APIs to use (names to be confirmed in Milestone 1 against the NeoForge 21.1.268 sources, and recorded in `Surprises & Discoveries` if they differ): `RegisterDimensionSpecialEffectsEvent` for the client sky; `RegisterCommandsEvent` for the command; `PlayerEvent.PlayerChangedDimensionEvent` and `PlayerEvent.PlayerLoggedInEvent` for the weightlessness rule; `Attributes.GRAVITY` for gravity. The client event handler class is annotated to load only on the client side.

## Plan of Work

Milestone 1 adds the dimension data. Create `mod/src/main/resources/data/spacemod/dimension_type/space.json` with the dimension-type rules from the Decision Log: no skylight, not natural, no ambient light, height and logical height 384, minimum Y -64, no raids, no beds, no respawn anchors, no ultrawarm, no ceiling, `effects` set to `spacemod:space`. Create `mod/src/main/resources/data/spacemod/dimension/space.json` with type `spacemod:space` and a `minecraft:flat` generator with no layers, the void biome, and no features, lakes or structures. Then start the dedicated server and check that the log shows the dimension loaded (a line naming `spacemod:space`, or the level's creation if the log does not name it). Add a game test that finds the level by its key and asserts that the dimension type reports no skylight. Add a game test that samples block states at the entry point and at a grid of positions 16 to 256 blocks away (for each, the chunk is loaded by the test) and asserts all are air. Add a game test that reads the space level's forced chunks, if the API offers them, and asserts none; if vanilla keeps spawn chunks there, add the smallest mod code that releases them, and record it. Check for rain: a test that sets the space level's weather flags and advances nothing, then asserts they stay unset, is not enough; the Surprises section records whether vanilla would ever raise them, and if so the mod clears the flags on the space level each tick and the test asserts it.

Milestone 2 adds the client sky. Create `mod/src/main/java/spacemod/client/SpaceSkyEffects.java`, a client-only class that registers a `DimensionSpecialEffects` for `spacemod:space` with no ground, no cloud level, no vanilla sky type, the flat light setting the Decision Log gives, and whatever fog settings make the background black. Register it through `RegisterDimensionSpecialEffectsEvent` on the mod bus, from a class loaded only on the client. Verify on the server build that the mod still starts (the client class must not load there). The requester checks the sky visually in Milestone 5.

Milestone 3 adds the commands. Create `mod/src/main/java/spacemod/space/SpaceCommands.java` and register it on `RegisterCommandsEvent`. The tree is `spacemod` (literal) then `space` (literal) then `enter` or `leave` (literal), each with a `players` argument (`EntityArgument.players()`), requiring permission level 2. `enter` teleports each target to the entry point in the space level, with the same yaw and pitch, and reports the count. `leave` teleports each target found in the space level to the overworld's shared spawn position and reports the count. Put the teleport helpers in `spacemod/space/SpaceDimension.java` with the key `spacemod:space`, the entry point constant, and the `enter`/`leave` methods; the game tests call the same helpers.

Milestone 4 adds weightlessness. Create `mod/src/main/java/spacemod/space/SpaceWeightlessness.java`, listening for dimension change and login on the game bus. On a change into the space dimension, and on login in it, add the modifier `spacemod:weightless` to `Attributes.GRAVITY` with the value that makes the total gravity zero, replacing any existing modifier with that identifier. On a change out of it, remove the modifier. On login outside it, remove the modifier if present. The modifier is not added anywhere else.

Milestone 5 adds the game tests and the evidence. Add `mod/src/main/java/spacemod/gametest/SpaceGameTests.java`, annotated like `SmokeGameTests`, with tests for: the dimension being loaded; the dimension type having no skylight; the block sample being all air; the forced-chunk check (if the API exists); entering by helper and leaving by helper moving a mock player (use `helper.makeMockServerPlayerInLevel()` if it can be moved between dimensions; if it cannot, the test drives the helpers with a real `ServerPlayer` from the test server's player list, and the candidate says which); the command tree registering the two subcommands; and gravity being zero in space and the default outside. Then run the validation commands and commit candidate C1 with the evidence in the message.

## Concrete Steps

From the worktree root:

1. `./gradlew :core:check` and `./gradlew build`. Expect success before any change; record the result.
2. Milestone 1: create the two JSON files; run `./gradlew :mod:runServer -PsmokeStop` and read `mod/run/logs/latest.log` for the dimension and for errors; run `./gradlew :mod:runGameTestServer` and read its log for the space tests.
3. Milestone 2: run `./gradlew :mod:runServer -PsmokeStop` again to check that the client-only class does not load on the server.
4. Milestone 3: run `./gradlew :mod:runGameTestServer`; the command-tree test passes.
5. Milestone 4: run `./gradlew :mod:runGameTestServer`; the gravity test passes.
6. Milestone 5: run all of the above plus `./gradlew build`; deliberately break one assertion to see it fail, then restore it; record both results.

## Milestones

Each milestone ends with its validation step passing, a note in `Progress`, and a commit whose subject starts with `SPACE-01:`.

## Validation and Acceptance

Candidate C1 is accepted when the requirements in the task spec's acceptance criteria are shown in its evidence and the requester's client checks pass. The evidence for each automated check shows the command, its result, and the exit code. The evidence lists the decisions in `Decision Log` that the implementer changed, and any `Surprises & Discoveries` that changed the design.

The requester's manual checks, in a development client: the sky is black; enter and leave move the player; the player does not fall in space; no rain appears; a player who is in space when the server stops is in space after a restart.

## Idempotence and Recovery

The JSON files and the Java classes can be re-applied or edited safely; the game tests create no persistent state in the overworld. The build deletes the gametest world (`mod/run/gametest/world`) and log before each run. The dedicated-server run directory (`mod/run`) keeps its world between runs, so a restart check can be repeated; to reset it, delete `mod/run/world` (never the worktree itself).

## Artifacts and Notes

Evidence goes into the commit messages of candidates, not into the repository, unless a log excerpt is needed to explain a decision; in that case the excerpt goes under `docs/decisions/` as a note on this node, not in this file.

## Interfaces and Dependencies

Public names this node introduces, for later nodes to use:

- `spacemod.space.SpaceDimension`: `KEY` (`ResourceKey<Level>` for `spacemod:space`), `ENTRY` (the entry point), `enter(ServerPlayer)`, `leave(ServerPlayer)`.
- Data: `spacemod:space` dimension and `spacemod:space` dimension-type identifiers.
- Command: `/spacemod space enter|leave <players>`.

Dependencies: NeoForge 21.1.268 and Minecraft 1.21.1 APIs listed above. No new library. `core` is not used by this node.

Revision note (2026-12-14, implementer): recorded the contract revision, progress, discoveries and the changed weather, weightlessness and test-level decisions. The Plan of Work above is left as planned; where it differs, the later Decision Log entries hold. In an agent sandbox, Gradle runs through the wrapper described under "Concrete Steps" in `docs/exec-plans/completed/PLAT-02-mod-skeleton.md`; the server jar download can exceed its 300 second limit and can be resumed with `curl -C -`.
