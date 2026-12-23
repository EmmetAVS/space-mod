# PERSIST-01: craft records saved with the clock, independent of entities and players

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

Roadmap node: **PERSIST-01** in `docs/roadmap.md`. The binding requirements are in the task spec `docs/tasks/PERSIST-01-persistent-universe-state.md` (R1 to R11 below refer to it). The implementer must not edit that file or read anything under `acceptance/`. This plan restates the spec as approved; the spec governs. Before each candidate, check the contract revision with `git log -1 --format=%H main -- docs/tasks/PERSIST-01-persistent-universe-state.md` plus the contract documents it lists, and update it here if it has moved.

Contract revision: 1970011384a034209d911d3b8276ee9fa7194dbc, which includes CR-1; C2 must name it. Candidate C1 was based on 2f80b0f878cc277f7d2a18718397c0dfc4c35943.

## Purpose / Big Picture

The mod has a placeholder spacecraft that players sit in and that can be put on an orbit around the Earth, Moon or Sun. Today all of a craft's data lives in its Minecraft entity. It cannot be found while its chunk is unloaded, the world clock is saved in a different file from it, and a player who disconnects loses their seat.

After this change every craft has a saved record next to the clock. An operator can list and command craft that are nowhere near any player. A player who disconnects, or whose server restarts, rejoins aboard wherever the craft has got to, and their seat is not blocked for others meanwhile. A damaged save falls back to the previous copy, or stops the server, instead of silently restarting time at zero. To see it: spawn a craft in space, orbit it, sit in it, restart the server, rejoin, and run `/spacemod craft record <id>`.

## Progress

- [x] (2026-12-23) Research, task spec and this plan drafted.
- [x] (2026-12-23) Revised for the requester's answers on seats and damaged data.
- [x] (2026-12-23) Requester approved the spec (2f80b0f).
- [x] (2026-12-23) Plan reviewed against the code and the decompiled sources; M1 to M3 corrected (see the last revision note).
- [x] (2026-12-23) M1: universe file, strict reading, clock migration.
- [x] (2026-12-23) M2: records own craft data; entity as representation; commands on unloaded craft; accuracy lost. CTRL-02 was not on `main`, so its infinite-fuel flag was left to the merge (next item).
- [x] (2026-12-23) M3: players aboard and reconnection.
- [x] (2026-12-23) M4: restart, kill and old-world checks on a dedicated server; candidate C1.
- [x] (2026-12-23) Verification of C1: pass (R001 on `verify/PERSIST-01`, suite v2, against 2f80b0f). It does not count for the new contract revision.
- [x] (2026-12-23) Requester checks with two clients, on C2: all passed.
- [x] (2026-12-23) Merged `main` with CTRL-02: the infinite-fuel flag is in `CraftRecord`, written as `InfiniteFuel` only when on, and adopted from `CraftInfiniteFuel`; the `set` commands act on loaded craft only, with CTRL-02's refusal messages. Its game tests moved to sites 501–507 (401–407 were PERSIST-01's). `build`, `runGameTestServer` (66 required pass; the 2 optional CR-1 tests fail as before) and `runServer -PsmokeStop` pass. CR-1 is not implemented; `restart-check.sh` was not rerun.
- [x] (2026-12-23) CR-1 written into the task spec (planning session).
- [x] (2026-12-23) Requester approved the revised spec (1970011).
- [x] (2026-12-23) M5: CR-1 implemented and tested; the autosave defect does not exist (see Surprises), and a test now shows that. `build`, 69 game tests, `runServer -PsmokeStop` and `restart-check.sh` (`restart`, `old-make` with `main`'s build, `old-open`) pass.
- [x] (2026-12-23) The requester merged `main` at 8fa9e6d; `build`, game tests and smoke start rerun on it; candidate C2.
- [x] (2026-12-23) C2 passed verification (R002). SPACE-02 reached `main` meanwhile, so it was merged and candidate C3 made.

## Surprises & Discoveries

These come from reading the decompiled 1.21.1 sources with NeoForge 21.1.268 during planning. None was run; verify each with the test named in the milestones. The sources are in a zip named `sourcesWithNeoForge_*_output.zip` under `~/.gradle/caches/neoformruntime/intermediate_results/`; extract single files with `unzip` into a temporary directory.

- Observation: a saved-data file that cannot be read is replaced, not preserved. `DimensionDataStorage.readSavedData` catches every exception and logs it, `get` then caches null, and `computeIfAbsent` constructs a new object, which the next world save writes over the damaged file. This is how a corrupt `spacemod_clock.dat` restarts time at zero today.
  Evidence: `net/minecraft/world/level/storage/DimensionDataStorage.java`, `computeIfAbsent`, `get`, `readSavedData`.
- Observation: removing a craft entity for any reason dismounts its riders. `Entity.setRemoved` calls `getPassengers().forEach(Entity::stopRiding)` even for chunk unload, so `CraftEntity.removePassenger` cannot take a dismount as proof that the player got up.
  Evidence: `net/minecraft/world/entity/Entity.java`, `setRemoved`.
- Observation: overriding `shouldBeSaved()` to false would not work for the representation. `PersistentEntitySectionManager.storeChunkSections` unloads only the entities that pass `shouldBeSaved`, so such an entity would stay in memory, hidden, after its chunk unloads and reappear when it reloads. Overriding `saveAsPassenger` to return false keeps the normal unload and writes nothing.
  Evidence: `PersistentEntitySectionManager.storeChunkSections` and `processChunkUnload`; `EntityStorage.storeEntities` adds an entity only when `save` returns true.
- Observation: during server stop the logout event may not fire for every player. `MinecraftServer.stopServer` saves players while seated, and `PlayerList.removeAll` loops by index over a list that a disconnect can shorten. This is consistent with the unverified report that a seated player drifts after a restart. The design does not depend on logout firing at server stop, and fixes the drift by reseating with zero velocity.
  Evidence: `PlayerList.removeAll`, `ServerCommonPacketListenerImpl.disconnect`.
- Observation: Minecraft itself does not stop at the first damaged file. For `level.dat` it keeps `level.dat_old`, falls back to it, restores it, and shuts down only if both fail. For player data it copies the bad file to `<uuid>_corrupted_<date>.dat` and tries `<uuid>.dat_old`. Mod saved data gets neither: it is logged and replaced, as above. What individual mods do was not checked.
  Evidence: `net/minecraft/server/Main.java` ("Attempting to use fallback"), `LevelStorageSource.restoreLevelDataFromOld`, `PlayerDataStorage.load`.
- Observation: `DedicatedServer.initServer` calls `handleServerAboutToStart` before `loadLevel`, so a check there can refuse to start before any level or saved data exists. The crash path then runs `stopServer`, which may log a second exception because there is no overworld; confirm it writes nothing under `data/`. `GameTestServer.initServer` and `IntegratedServer.initServer` also call it before `loadLevel`, so the check runs on all three kinds of server.
- Observation: `/tp` of a craft to another dimension dismounts its riders before anything can refuse it. `Entity.teleportTo(ServerLevel, ...)` calls `unRide()`, then makes the copy, then removes the original; `Entity.changeDimension` also sends the riders on to the new dimension. Cancelling the copy's join is therefore too late: the riders have already got up from a craft that is not removed.
  Evidence: `net/minecraft/world/entity/Entity.java`, `teleportTo` and `changeDimension`.
- Observation: `CraftEntity.remove` already dismounts riders before `super.remove` for every reason with `shouldDestroy()`, which includes `DISCARDED`. In that case `isRemoved()` is still false in `removePassenger`.
- Observation: an entity that joins at a position in an unloaded chunk is kept, hidden, and is not removed, so `!isRemoved()` alone does not mean that it is in the world. The same holds for one that moves there.
  Evidence: `PersistentEntitySectionManager.addEntityWithoutEvent` and `getEffectiveStatus`.
- Observation: moving an anchor past the start of a burn changes the bits. If a hop boundary lies strictly inside the tick being burnt, re-anchoring to the new clock value first makes the burn's start a backward propagation. A check with `HopCoast` on 200 Earth orbits with anchor times off the 50 ms grid gave 200 different results, by up to 2.3e-8 m. Anchors on the grid are not affected, so today's commands cannot produce it, but a universe file (R9 allows any `Time`) or a later warp can.
- Observation: `HopCoast.stateAt` and `reanchor` throw `ArithmeticException` when `t` minus the anchor's time overflows a `long`. R9 allows such a `Time`, so an uncaught one would crash every tick.
- Observation: `IOUtilities.withIOWorker` chains tasks with `thenRunAsync`, so one task that throws makes every later saved-data write in the process be skipped without a message.
  Evidence: `net/neoforged/neoforge/common/IOUtilities.java`.
- Observation: a teleport within one dimension loads no chunk by itself. `ServerGamePacketListenerImpl.teleport` only sets the position; the player's chunk view and tickets move in `ChunkMap.move`, which runs when the client's next movement packet arrives. REGION-02 (`docs/decisions/REGION-02-region-convergence.md` on `main`, section 8) saw clients deadlock when seated far away without chunks: a client does not tick its player, so sends no movement, until it has the chunk under them. The mock players in the game tests never answer at all.

- Observation (implementation): NBT cannot hold `-0.0`. `DoubleTag.valueOf` returns its `0.0` constant for both, so a craft spawned at yaw 0 came back from a restart with rotation `0.0` where it had `-0.0`, and an anchor could change sign of zero across a save.
  Evidence: the first run of `tools/persist/restart-check.sh restart`: `rotation was '-0.0 -0.0 -0.0 1.0', now '0.0 0.0 0.0 1.0'`.
- Observation (implementation): the sandbox of an agent session has no `pgrep`, and killing `gradlew` lets Gradle stop the server itself, so a kill test through Gradle proves nothing. The script starts the server's own Java command and SIGKILLs that process.
- Observation (implementation): `HopCoast.reanchor` returns only a failure if any of several hops fails, which would leave the anchor where it started although earlier hops can be computed.
- Observation (implementation): `/summon` moves the entity after it has read its data, so before this node a summoned craft jumped to the origin on its first tick. A new record now takes the entity's position when it joins the level.

- Observation (after C1): autosave runs inside `tickServer` before `ServerTickEvent.Post`, so an autosave after a burn writes a craft one tick ahead of the clock. This is a C1 defect against R4 ("clock and records are always from the same moment"): that tick's fuel and thrust are applied again after a restart. Read from source, not reproduced; R001 did not report it. Fix in C2, with a test; it does not depend on CR-1.
- Observation (after C1): `git merge main` fails in an agent session (`unable to create file docs/tasks/CORE-12-repair-failing-acceptance.md: Operation not permitted`). The requester, or the next launcher start, has to merge.

- Observation (M5): the "autosave defect" above was a misreading and is withdrawn. A burn covers the previous clock value up to the current one, so a craft autosaved before `Post` has `Time` equal to `Clock`, never a tick ahead. Part A's check 1(a) in CR-1 below is wrong for the same reason; the approved range `0 … Clock + 50,000` still holds, as a tolerance. No change request is needed.
  Evidence: `CraftEntity.tickFlight` and `burn`; `MinecraftServer.tickServer` 1.21.1; `PersistGameTests.aSaveAfterABurnIsFromOneMoment`.
- Observation (M5): a craft that an earlier build let out of space has no record, so nothing checks its saved time, and its `tick` advanced its anchor: a time near `Long.MIN_VALUE` would stall the server.
- Observation (M5): in game tests, `LockSupport.parkNanos` in a test step does not pace ticks, because chunk workers keep unparking the server thread; and a level with no players and no forced chunks stops ticking entities after 300 ticks. Both made tests fail now and then. With real 50 ms ticks (`managedBlock`), 30 runs in a row passed, and a returning player had been seated after 34 to 55 ticks in ten measured runs.
- Observation (M5): an agent session cannot merge or check out a commit that adds a file under `docs/tasks/`: `error: unable to create file docs/tasks/SPACE-02-weightlessness.md: Operation not permitted`.

- Observation (C3): two orbit game tests create times before the test world's clock began, which makes the universe file invalid while their craft exist; a test that saves and strictly reads the file at that moment crashed the server, about one run in eight after SPACE-02 added tests. They now run in their own batch. No game path gives such a time.

## Decision Log

- Decision: the universe file is written at every world save (`isDirty` is always true); records are plain mutable objects with no change tracking.
  Rationale: a missed `setDirty` would be silent loss, and writing a few records per autosave costs nothing that matters.
  Date/Author: 2026-12-23, implementer.
- Decision: `-0.0` is turned into `0.0` where poses, fuel and anchors are set, not only when saved.
  Rationale: the live value and the one after a restart must be the same double; numerically nothing changes.
  Date/Author: 2026-12-23, implementer.
- Decision: anchors are advanced one hop per `HopCoast.reanchor` call.
  Rationale: a later hop that fails keeps the earlier ones, which the spec's limit on `Clock - Time` allows only up to the next hop that cannot be computed.
  Date/Author: 2026-12-23, implementer.
- Decision: the universe file is read to the end of its gzip stream before parsing.
  Rationale: `NbtIo` stops at the end of the root tag, so the checksum would not be verified and a damaged file could load with wrong numbers.
  Date/Author: 2026-12-23, implementer.
- Decision: CTRL-02's `InfiniteFuel` work (decision below) is deferred until CTRL-02 is on `main`.
  Rationale: it is not there yet. Whichever node is integrated second must move the flag into the record, or infinite fuel is lost when a craft unloads.
  Date/Author: 2026-12-23, implementer.
- Decision: one file, `data/spacemod_universe.dat`, holds the clock and all records.
  Rationale: CORE-02 §2 requires them to be saved as one consistent set. NeoForge writes each saved-data file through a temporary file and an atomic rename, so one file cannot be half new; two files can.
  Date/Author: 2026-12-23, planner.
- Decision: the record is the only holder of a craft's data; the entity reads and writes through it and is never written to chunks.
  Rationale: the alternative, keeping entities in chunks and reconciling them with records on load, needs both reconciliation and re-creation, and every missed write-back is silent loss.
  Date/Author: 2026-12-23, planner.
- Decision: an absent player stays aboard with a remembered seat number but does not block it; a returning player takes their own seat, else the lowest free one, else stands in the cabin and is no longer aboard. No `release` command. Replaces the first draft's indefinitely held seat.
  Rationale: the requester does not want another player refused a seat by someone who is not online.
  Date/Author: 2026-12-23, requester's answer, planner.
- Decision: keep a previous copy of the universe file and fall back to it; stop only when neither copy is valid, or the file is from a later format. Never skip or repair a single record. Replaces the first draft's immediate stop.
  Rationale: the requester accepted stopping only if that is what Minecraft generally does; this is what it does for `level.dat`. Both copies hold clock and records together, so falling back stays consistent (CORE-02 §2 accepts an older save taking the clock back). A later format is not damage, and falling back from it would overwrite a newer world.
  Date/Author: 2026-12-23, requester's answer, planner.
- Decision: destroyed IDs are kept in a retired list.
  Rationale: CORE-02 §8 says an ID is never reused, and entities from earlier builds, structure blocks or `/summon` can carry an old ID.
  Date/Author: 2026-12-23, planner.
- Decision: the consequences of destruction for occupants stay with IMPACT-01.
  Rationale: nothing destroys a craft in play yet, and DR-001 leaves open what happens to players aboard. IMPACT-01's roadmap row does not mention absent players; a roadmap session should decide whether to add it.
  Date/Author: 2026-12-23, planner.
- Decision: no `core` change and no switch to `KeplerCoast` or CORE-07's schedule.
  Rationale: IMPACT-01 owns that wiring (DR-003 finding 6). The record already holds what `KeplerCoast(catalog, anchor, accuracyLost)` needs.
  Date/Author: 2026-12-23, planner.

- Decision: only the universe adds an entity for a known ID; every other join with a known ID is cancelled. Replaces binding whichever entity arrives first.
  Rationale: `/summon` with the ID of an unloaded craft would otherwise leave a hidden entity in an unloaded chunk and make the craft count as loaded (R2, R6). One way in is also simpler.
  Date/Author: 2026-12-23, planner.
- Decision: anchors are advanced to the clock value the entities ticked with, before the clock advances.
  Rationale: keeps a burn's start at or after its anchor, so R3 holds bit for bit. The anchor lags by at most one hop and one tick, inside R3's limit.
  Date/Author: 2026-12-23, planner.
- Decision: CTRL-02's infinite-fuel flag moves into the record and is written as an extra key, `InfiniteFuel` (byte), absent meaning off.
  Rationale: CTRL-02 R4 requires the flag to survive a reload and saves it in the entity, which this node stops writing. R9 ignores unlisted keys, so the contract does not change.
  Date/Author: 2026-12-23, planner.

- Decision: an unmanaged craft (outside `spacemod:space`) no longer advances its orbit.
  Rationale: the spec leaves such a craft as it was, and not advancing it is the simplest way for its unchecked time not to stall the server. It is checked like any other if it is brought back to space.
  Date/Author: 2026-12-23, implementer.
- Decision: R10's limits on orbit times apply to every adopted craft, `/summon` included.
  Rationale: any value outside them would make the universe file invalid and stop the next start.
  Date/Author: 2026-12-23, implementer.

## Change requests

### CR-1 (approved): time ranges in the universe file, and infinite fuel

Raised against contract revision `2f80b0f`; approved and published to `main` in 1970011. The spec's `## Change requests` holds the record and its requirements hold the wording; M5 implements it. What follows is the evidence.

Writing it in added consistency edits that the proposal did not spell out: PLAT-03 R4 is listed under Supersedes (the 2^53 stop contradicts its every-tick advance); R2, R7 and the Terms mention infinite fuel or the R10 import rule; and the acceptance coverage list names the new cases. CTRL-02 R2 is not a listed contract document, as proposed.

#### Part A: time ranges (PLAT-06 finding 3)

- Requirement: R9 (`Clock`, a trajectory's `Time`), R8 (the old clock value), R10.
- Cause: R9 accepts any `long` as a trajectory `Time` and any non-negative `Clock`. `HopCoast` computes one hop per 30 days between them and throws `ArithmeticException` when `t - anchor.t` overflows, both as CORE-11 R5.1 specifies.
- Where the cause is: R9 of this spec (PERSIST-01). `core` behaves as specified.
- Fix at the source: `HopCoast` cannot skip hops, because results must be bit-identical to the hop chain, so no `core` change is proposed. The range is checked where saved data enters.
- Inherited by: TIME-02 (a warped clock must respect the limit).

Measured on C1 with a temporary unit test (Earth orbit, one evaluation each):

| Saved values | C1 behaviour |
| --- | --- |
| `Time` `Long.MIN_VALUE`, clock 1 s | no crash (`stateAt` returns a failure); the first anchor advance takes 1.4 s; the anchor is then written as an ordinary value, so the damage is no longer visible |
| `Time` `-9e18`, clock 1 s | 1.3 s once, the same laundering |
| `Time` `Long.MAX_VALUE`, clock 1 s | accepted; the state is computed backwards |
| `Clock` near `Long.MAX_VALUE`, `Time` 0 | 1.3 s once per craft; `UniverseClock.advance` would then overflow and throw in the server tick (read, not run) |
| `Clock` 2^53 (about 285 years), `Time` 0 | about 1 ms |

The audit's crash and repeated stall are `main`'s code; C1 catches the exception and catches up once.

Checks asked for:

1. A legitimate path can save `Time` later than `Clock`, so `0 … Clock` is too tight. (a) `MinecraftServer.tickServer` autosaves before `ServerTickEvent.Post`, where the clock advances, so a craft that burned in that tick is written with `Time = Clock + 50,000` (read from the 1.21.1 source; not reproduced). (b) Earlier builds save chunks and the clock file separately, so after a crash, or with a deleted clock file (a limitation the spec already accepts), an imported craft can be any amount ahead. No path saves a negative `Time`.
2. Imported craft need their own rule, not rejection: they arrive while the server runs, and C1 writes their `Time` unchecked, so under a range check an imported bad value would make both copies invalid and stop the next start.
3. `Clock` needs an upper bound as well, mainly because of the overflow; the stall is once per craft.
4. Invalidating the whole file is kept. It matches every other bad value (a non-finite `X` already does this), R8 forbids skipping or repairing records, and with the import rule the game cannot write such a value, so it can only come from damage or editing, where the previous copy is normally good. The narrower alternative is to keep the craft and report its state as unavailable without computing hops; it avoids a refused start but adds a second kind of invalid data with its own rules.

#### Part B: CTRL-02's infinite fuel (CTRL-02 accepted after this spec was approved)

- Requirement: R4, R6, R9, R10.
- Cause: CTRL-02 R4 saves the flag with the craft entity, which this node no longer writes, and CTRL-02 R1 selects only loaded craft. This spec names neither. The planning decision (an unlisted key, no contract change) keeps the file valid but leaves the behaviour outside the contract, so it cannot be independently verified.
- Where the cause is: this spec; CTRL-02 is `done` and correct on its own.
- Fix at the source: the wording now in the spec.
- Inherited by: CRAFT-02 and CRAFT-03, which change the tank.

#### Regression tests

`PersistGameTests.timesOutOfRangeAreDamagedData` and `anEarlierBuildsBadTimeIsNotCarriedOver` cover part A. They are `required = false` and fail on C1's code; make them required when implementing. Part B's test needs CTRL-02 merged.

## Outcomes & Retrospective

Candidate C1 implements M1 to M4 and C2 adds M5; their commit messages hold the evidence. Not checked: anything needing a game window, and power loss. At acceptance, record the tiers used, the number of candidates and requester interventions.

## Context and Orientation

The repository has two Gradle projects. `core` is plain Java with the physics and no Minecraft imports; this node does not change it. `mod` is the NeoForge mod for Minecraft 1.21.1. Paths below are under `mod/src/main/java/spacemod/`.

Terms. *Universe time* is a `long` count of microseconds; it is the world's astronomical clock, advances 50,000 µs per running server tick, and is unrelated to day time. An *anchor* is a craft's position and velocity about one body at one universe time (`frames/AstroState` in `core`); the state at any other time is computed from it. A *hop* is 30 days: the anchor is only ever moved forward in whole hops so that results stay bit-identical (`motion/HopCoast` in `core`, which returns each state with an `accuracyGuaranteed` flag). *Accuracy lost* is a permanent flag saying that some step that moved the anchor was not guaranteed. *Saved data* is Minecraft's mechanism (`SavedData`, `DimensionDataStorage`) for a mod's world-level files in `<world>/data/`; a `SavedData` is written on every world save if marked dirty with `setDirty()`. A *representation* is the craft entity standing for a record. A player is *aboard* a craft, with a seat number, from sitting down until they get up, are removed by command, die, leave the dimension or are teleported, or the craft is destroyed; disconnecting does not end it, and an aboard player who is offline is *absent*.

What must be true at the end, in brief (the spec is binding and more exact). Every craft has one record until `/spacemod craft remove` or `/kill` destroys it, and its ID is then retired; any other loss of the entity changes nothing. A record has at most one entity, and has one within 20 ticks of its chunk running entities; craft never change dimension; no chunk is loaded for an unloaded craft except to seat a returning player. Orbit states are bit-identical to `HopCoast.stateAt` whatever was loaded or restarted, and after 20 ticks no written anchor is more than one hop plus one second behind the clock. Clock and records are saved together. A player stays aboard through disconnects, restarts and entity loss. An absent player's seat is free to others. A returning player is brought to the craft within 100 ticks with zero velocity, into their own seat, else the lowest free seat, else standing beside their old seat and no longer aboard. A player is aboard at most one craft. Debug motion and pilot controls are never saved. "Accuracy lost" is set by any unguaranteed hop or burn and cleared only by placing or clearing an orbit. Each overwrite keeps the old file as `spacemod_universe.dat_old`. A missing or invalid universe file with a valid previous copy loads that copy, logs a warning and keeps the bad bytes as `spacemod_universe.dat_corrupted_<date>`; if neither is valid, or the file's `Format` is above 1, or (with neither present) the old clock file is invalid, the server stops and changes nothing. Craft from earlier builds are adopted when their chunk first loads and survive a kill at any later moment. A dedicated server needs no client classes.

The new command `/spacemod craft record <craft>` prints `name=value` lines in this order: `id`, `representation`, `dimension`, `loaded`, `position`, `rotation`, `fuel_kg`, `infinite_fuel`, `seat0`, `seat1`, `seat2`, `seat3` (the connected player aboard in that seat, or `free`), `absent` (`<UUID>:<seat>` entries, or `none`), `time`, `trajectory` (`spacemod:kepler-coast` or `none`) and, when there is a trajectory, `body`, `anchor_time`, `anchor_state`, `accuracy_lost`, `state` (six numbers, or `unavailable` and the reason), `state_guaranteed`. Several numbers on a line are separated by single spaces. It needs permission level 2.

Existing files that matter:

`clock/WorldClock.java` is a `SavedData` named `spacemod_clock` holding the clock; `WorldClock.of(server).micros()` is how everything reads it. `clock/ClockTicks.java` advances it in `ServerTickEvent.Post` at `EventPriority.LOWEST` and then sends it to clients. It must stay after all level ticking.

`craft/CraftEntity.java` holds a craft ID (not the entity's UUID), rotation, fuel, a `coast/CoastingOrbit` (the anchor, or null), seats as synced data from seat number to player UUID, debug motion and pilot controls. `addAdditionalSaveData` writes `CraftId`, `CraftRotation` (x, y, z, w), `CraftFuel` and `CraftOrbit` into the chunk. `tick` advances the anchor, or integrates a burn (`tickFlight`, `burn`). `removePassenger` frees the seat. `hasExactlyOnePlayerPassenger` returns false so vanilla never saves the craft into a player's data; keep that.

`coast/CoastingOrbit.java` wraps `HopCoast`; `advanceTo(now)` discards the accuracy flag today. `craft/OrbitTag.java` encodes the anchor (`Body`, `Time`, `X` … `VZ`) for the chunk save and for clients. `craft/CraftCommands.java` and `craft/OrbitCommands.java` are the `/spacemod craft` commands and find craft only among loaded entities. `craft/CraftEvents.java` unseats on logout, death, dimension travel and teleport, and refuses mounting except through the craft's `board`.

`space/SpaceDimension.java` defines `spacemod:space`. `gametest/` holds development game tests (in-server tests run by Gradle); `gametest/TestSupport.java` logs in mock players through `PlayerList.placeNewPlayer`, and `gametest/SpaceTestLevel.java` adds the space level to the test server.

The universe file (spec R9) is compressed NBT in the saved-data layout. Under `data`: `Format` int 1; `Clock` long from 0 to 2^53; `Craft` list of compounds; `Retired` list of UUIDs. A record has `Id` (UUID), `Representation` `spacemod:placeholder`, `Dimension` `spacemod:space`, `Position` 3 finite doubles, `Rotation` 4 doubles (x, y, z, w, length 1 within 1e-6), `Fuel` 0 to 200, optionally `InfiniteFuel` byte 0 or 1 (absent means off), `Aboard` list of compounds (`Player` UUID, `Seat` int 0–3) with one entry per player aboard, and optionally `Trajectory`: `Version` int 1, `Model` `spacemod:kepler-coast`, `Body`, `Time` long from 0 to `Clock + 50,000`, `X Y Z VX VY VZ`, `AccuracyLost` byte 0 or 1. A file with a missing or mistyped key, an unlisted value, a duplicate ID, an ID both live and retired, or a player listed twice is invalid. Two entries may share a seat number. Unlisted keys are ignored.

## Plan of Work

### M1: the universe file

After this milestone the clock lives in the universe file, a world from `main` keeps its time, and a damaged file falls back to the previous copy or stops the server.

Create package `spacemod.universe` (no `core` package has this name, which matters because two Java modules cannot share one). `UniverseFile` converts between NBT and a `Universe` and is strict: it returns a result or throws an exception naming the key at fault; it never substitutes a default. `Universe extends SavedData`, name `spacemod_universe`, holds a `UniverseClock`, records in a map by craft ID, and the retired set. `Universe.of(server)` uses `get` first and only constructs a new one when the file does not exist; if the file exists and `get` returned null it throws, so `computeIfAbsent` can never overwrite a damaged file.

Add a `ServerAboutToStartEvent` handler that reads the file with `NbtIo` from `server.getWorldPath(LevelResource.ROOT).resolve("data")`, parses it with `UniverseFile`, and applies R8: valid file, continue; `Format` above 1, throw; otherwise, if `spacemod_universe.dat_old` is valid, log a warning with the clock value, rename an existing bad file to `spacemod_universe.dat_corrupted_<date-time>` and copy the previous copy into its place; otherwise, if either file exists, throw with a logged error naming them. With neither, check the old clock file. On the integrated server this means the world fails to open; that is intended.

Previous copy: override `SavedData.save(File, HolderLookup.Provider)` so that, when dirty, it first queues on `IOUtilities.withIOWorker` a copy of the existing file to `.dat_old` (through a temporary file and an atomic move), then calls `super.save`, which queues the write behind it. Because startup has already restored a good main file, the copy is never of a damaged one. The copy task must catch and log every exception, or all later saved-data writes are silently skipped.

Migration: when there is no universe file or previous copy and `spacemod_clock.dat` is valid, create the universe with its clock, write it (`setDirty`, save the overworld data storage, `IOUtilities.waitUntilIOWorkerComplete()`), then rename the old file to `spacemod_clock.dat.migrated`. Also rename it whenever a valid universe file is found at startup beside an old clock file, which is what a kill between the write and the rename leaves.

Turn `clock/WorldClock` into a small view over `Universe` so that callers of `WorldClock.of(server).micros()` do not change. Update `gametest/ClockGameTests.savedWithTheWorld`, which reads the old file by name.

Proof: game tests that round-trip a universe with every field and check that each invalid variant is rejected, that a second save leaves the first as the previous copy, and that the startup check restores it; the manual damaged-file check in Concrete Steps.

### M2: records and representations

After this milestone craft survive with no entity, the commands work on them, and nothing about a craft is written to a chunk.

`CraftRecord` holds the ID, position, rotation, fuel, orbit (`CoastingOrbit` or null) and the players aboard with their seat numbers. Every mutator marks the universe dirty, including when the game is frozen. Give `CoastingOrbit` an `accuracyLost` flag: `advanceTo` sets it when `HopCoast.reanchor` reports not guaranteed; `At` also carries the guarantee of the coast, and a burn commit sets the flag if either the coast to the burn's start or the `FlightResult` was not guaranteed. A placement constructs a new `CoastingOrbit` with the flag false. In `CoastingOrbit`, treat an `ArithmeticException` from `HopCoast` as a failed coast, not a crash.

Server-side `CraftEntity` holds a `CraftRecord` and delegates orbit, fuel and seats to it, writing position and rotation into it whenever they change. A newly constructed entity has an unbound record of its own, filled by `create` or `readAdditionalSaveData`. Binding happens in one place, an `EntityJoinLevelEvent` handler for server-side craft, in this order: an entity that the universe tick (below) is adding for a record passes; any other entity with a retired or known ID is cancelled and changes nothing; an unknown ID in space registers the entity's record; an unknown ID elsewhere is cancelled unless `loadedFromDisk()`, in which case leave the entity alone and unmanaged (R10's teleported craft, which must keep being written to its chunk). This one path covers spawn, `/summon`, old chunk data and duplicates.

Dimension changes must be refused before Minecraft dismounts the riders: in `CraftEntity`, override `teleportTo(ServerLevel, ...)` to return false and `changeDimension` to return null when the craft has a record and the target is another level. Unmanaged craft keep the vanilla behaviour, so one brought back to space gets a record there.

Override `saveAsPassenger` to return false for managed craft. A craft registered from disk must keep being written to its chunk until the universe file containing it is on disk: set a flag, and at the end of that server tick save the overworld data storage, wait for the IO worker, and clear the flag. Keep reading the old entity tags (`CraftId`, `CraftRotation`, `CraftFuel`, `CraftOrbit`) with their current tolerant rules.

Override `remove(reason)`: for `KILLED` on the server, destroy the record (delete and retire). `/spacemod craft remove` destroys the record itself and then discards the entity if there is one. Other reasons leave the record. The existing override dismounts riders before `super.remove` when the reason has `shouldDestroy()`; for a removal that does not destroy the craft, set a flag first so that `removePassenger` keeps their entries (M3).

In `ClockTicks`, before advancing the clock, advance every record's anchor to the current value, which costs a comparison per record except at a hop. The order matters: with the new value, a burn in the next tick could start before its anchor (see Surprises). Then, after advancing the clock and before `ClockSync.send`, call one universe tick that does, in order: for each record without a live entity whose chunk satisfies both `ServerLevel.areEntitiesLoaded(chunk)` and `isPositionEntityTicking(pos)` in the space level, create a bound entity and add it; then M3's seating; then the pending flush. A live entity is one in a map from craft ID that is not removed and that the space level's `getEntity(int)` returns, so a hidden one does not count. A craft moving under debug velocity can carry its entity into an unloaded chunk, where it stays hidden: discard such an entity at the start of the universe tick, keeping the record and who is aboard, so that the craft counts as unloaded and gets a new entity when its chunk loads. Note that an entity ticking while unchanged must not mark anything that changes its published data.

Commands: `craft` prefixes resolve over records. `list` prints a line per record, `unloaded` where there is no entity. Add `record` (the names and order are in spec R6; print numbers with `Double.toString` and `Long.toString`; take `state` from `CoastingOrbit.stateAt(now)`). `orbit` subcommands and `remove` act on records. `move`, `spin`, `stop` and `seat` refuse a craft with no entity, CTRL-02's `set` commands act on records (spec R6; see M5). No command path may call `getChunk` for an unloaded craft.

CTRL-02 (creative fuel commands) is being implemented at the same time and changes `CraftEntity`, `FlightTelemetry` and `CraftCommands`. Before starting M2, check whether it is on `main`. If it is, move its infinite-fuel flag into the record: write `InfiniteFuel` beside `Fuel`, adopt it from the old entity tag `CraftInfiniteFuel`, and move its save test to the universe file. If it lands later, do this after the launcher merges it and before the next candidate.

Proof: game tests for unload and reload (use `execute in spacemod:space run forceload add|remove` and wait; if test chunks cannot be made to unload, say so and rely on the dedicated-server script of M4), duplicate and retired IDs, `/summon` with the ID of an unloaded craft (it must stay `unloaded`), a craft moving into an unloaded chunk, discard versus kill, dimension change with a seated player (who must still be aboard and seated), commands on unloaded craft, accuracy lost across a hop and a burn, a burn whose interval contains a hop boundary for an anchor off the 50 ms grid, and a `Time` that overflows. Existing tests that save a craft with `craft.save(tag)` (`OrbitGameTests.savingAndReloadingAnOrbit`, the flight control save tests) must be rewritten against the universe file, and test helpers that `discard()` craft to clean up must destroy records instead, or records from one test will reappear in another.

### M3: players aboard and reconnection

After this milestone players stay aboard across disconnects and restarts.

The record's `Aboard` entries are the truth. The synced `SEATS` data holds only connected riders, so an absent player's seat looks and behaves free to clients, `board` and `request` without any change to their refusals. Boarding removes any other entry the player has anywhere; it does not touch absent players' entries for the same seat. An entry is removed by: `removePassenger` when the player is still connected, not in a logout, and the craft entity is not going away (neither `isRemoved()` nor M2's flag for a removal that is about to happen); the `unseat` command; death, dimension travel and teleport events (also for a player aboard who is not currently riding); and destruction. It is kept on logout: in `CraftEvents.onLogout`, mark the player as leaving before calling `stopRiding`, rather than relying on `hasDisconnected()`, because tests call `PlayerList.remove` directly.

Seating step of the universe tick: for each entry whose player is connected, alive, not riding that craft, and whose craft has an entity, seat them in their own seat if no connected player rides it, else in the lowest free seat (updating the entry), else move them to `CraftDesign.standing(seat)` for their old seat and remove the entry. On `PlayerLoggedInEvent`, if the player is aboard, zero their velocity and move them to the craft: change dimension if needed, then teleport to the seat's position computed from the record's pose (feet at the seat's eye point less the player's eye height), then call `ServerChunkCache.move(player)` on the space level at once. That call moves the player's chunk view and tickets without waiting for the client, so the chunk loads and M2 creates the entity within a few ticks; seat the player only then. This movement must not itself trigger the release handlers for travel or teleport; guard it. A player who is not aboard is left as vanilla places them.

Velocity: in `positionRider`, on the server, set the passenger's velocity to zero. Every save of a seated player, including the one at server stop that happens before any logout event, then holds zero velocity, so a player whose craft is destroyed while they are absent rejoins at rest without any extra bookkeeping. This is also the likely cause of the reported drift.

Proof: game tests for disconnect and rejoin (loaded and unloaded craft, and a craft many chunks from the player's saved position in the same dimension), another player taking an absent player's seat with seats free and with none, each way of ceasing to be aboard, craft removed while absent, and a discarded entity reseating its connected rider.

### M4: restart, kill and old worlds

Write a development script, `tools/persist/restart-check.sh`, that drives `./gradlew :mod:runServer` through its standard input (already forwarded by `mod/build.gradle.kts`) to spawn and orbit craft, `save-all flush`, `stop`, start again and compare `craft record` output; then repeats with the server process killed. For the old-world check, run the same spawn and orbit on a checkout of `main` first and open that world with the branch; `mod/run/` is the server's directory and is not committed. Then commit `PERSIST-01: candidate C1` with the evidence the spec's "Acceptance criteria" asks for, including the requester's checks with exact commands.

### M5: CR-1 and the autosave defect

The revised spec is on `main` (1970011). After this milestone, out-of-range times cannot stall or crash the server, infinite fuel is part of the contract, and no written craft is ahead of the written clock because of an autosave.

Time ranges (R8, R9, R10): in `universe/UniverseFile`, reject `Clock` outside 0 to 2^53 and a trajectory `Time` outside 0 to `Clock + 50,000`. Apply the same upper limit where the old clock file is read. Stop the clock at 2^53 where it advances, without throwing. Where a craft of an earlier build is adopted, give a negative orbit time no trajectory, and give one later than `clock + 50,000` the same anchor position and velocity at the clock's time with "accuracy lost" true.

Infinite fuel (R4, R6, R9, R10): read `InfiniteFuel` strictly (`tag.getBoolean` accepts a wrong type or value, which R9 now makes invalid). Add the `infinite_fuel` line to `record` after `fuel_kg`. Make the `set` commands in `craft/CraftCommands` act on records, so that they work on an unloaded craft without loading a chunk, keeping CTRL-02's effects (zero fuel puts the engine off; switching infinite fuel on with an empty tank fills it) and its refusal messages.

Autosave defect (see Surprises): reproduce it in a test first, then fix it so that an autosave after a burn writes clock and records from the same moment.

Proof: make `timesOutOfRangeAreDamagedData` and `anEarlierBuildsBadTimeIsNotCarriedOver` required; add game tests for the clock at its limit, a wrong `InfiniteFuel`, `set` and `record` on an unloaded craft, and the autosave case. Run the Concrete Steps commands and `tools/persist/restart-check.sh` again, which was not rerun after the CTRL-02 merge.

## Concrete Steps

From the worktree root:

    ./gradlew build
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop

The first runs unit tests and `core`'s boundary check, the second prints a count of completed game tests and fails if any fails or none ran, the third starts and stops a dedicated server. All must exit 0.

Damaged-file check: run `./gradlew :mod:runServer`, wait for `Done`, type `save-all flush` twice and `stop`, so that `mod/run/world/data/` holds `spacemod_universe.dat` and `spacemod_universe.dat_old`. Overwrite the first with a few bytes of text and start: expect a warning naming both files, `Done`, and a `spacemod_universe.dat_corrupted_*` file. Stop, overwrite both files, note their checksums with `shasum`, and start: expect an error, no `Done` line, and unchanged checksums. Move the files aside afterwards.

The restart, kill, damaged-file and earlier-world checks are scripted (M4). The usage is at the head of the script:

    tools/persist/restart-check.sh restart
    tools/persist/restart-check.sh old-make     # with main checked out; run a copy of the script, with ROOT set
    tools/persist/restart-check.sh old-open     # back on the branch

In an agent session, set `JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home`; give Gradle a writable `GRADLE_USER_HOME` under `$TMPDIR` (copy `~/.gradle/wrapper` and `~/.gradle/caches`, delete lock files, pass `--offline`, and pass `GRADLE_ARGS=--offline` to the script); and add `-Djava.io.tmpdir=$TMPDIR` to `JAVA_TOOL_OPTIONS`, or `StarCatalogTest` cannot read images.

## Validation and Acceptance

The level is V1: an independent verifier writes its own suite from the spec and reports on each candidate; read reports with `git log verify/PERSIST-01 -- docs/verification/PERSIST-01/`. Development tests are not acceptance evidence.

A working result looks like this. After a restart with a seated player, `/spacemod craft record <id>` shows the same `id`, `position`, `fuel_kg`, `anchor_state` as before, `absent` naming the player and seat 0 until they rejoin, `time` no smaller than before, and the rejoining player in the pilot seat. With no player near, `list` shows the craft `unloaded` and `record` shows a `state` that changes as `time` does.

## Idempotence and Recovery

Builds and tests can be repeated; the game test task deletes its world first. The only destructive steps are on development worlds under `mod/run/`; copy a world before the old-world check, since opening it with the branch renames its clock file and an earlier build would then start its clock at zero.

## Artifacts and Notes

None yet.

## Interfaces and Dependencies

No new dependency and no `core` change. At the end these exist in `mod` (signatures are a guide, names may change if recorded here):

    spacemod.universe.Universe extends SavedData
        static Universe of(MinecraftServer)
        long micros(); Optional<CraftRecord> craft(UUID); Collection<CraftRecord> crafts()
        CraftRecord register(CraftRecord); void destroy(UUID); boolean retired(UUID)
    spacemod.universe.CraftRecord
        UUID id(); Vec position(); Quat rotation(); double fuelKg(); CoastingOrbit orbit(); Map<UUID, Integer> aboard()
    spacemod.universe.UniverseFile
        static CompoundTag write(Universe); static Universe read(CompoundTag)   // strict
    spacemod.coast.CoastingOrbit
        CoastingOrbit(AstroState, BodyCatalog, boolean accuracyLost); boolean accuracyLost()
    /spacemod craft record <craft>

Revision 2026-12-23: the requester answered the first draft's open choices. Absent players no longer block seats and `release` is gone (Decision Log, M3); damaged data falls back to a previous copy as Minecraft does for `level.dat` (Decision Log, M1). Destruction harming nobody and the replaced VEH-02 and FLY-01 statements were accepted.

Revision 2026-12-23 (implementation): progress, discoveries, decisions and concrete steps brought up to date with candidate C1.

Revision 2026-12-23 (after approval, spec unchanged): a review against the code and the decompiled sources found cases where M1 to M3 as written would break the spec: riders losing their place when a craft is teleported to another dimension or discarded, `/summon` making an unloaded craft count as loaded, a burn starting before its anchor, an overflow crash, a failed copy stopping all later saves, CTRL-02's flag being lost, and a returning player waiting for chunks that never load (found with REGION-02's report). The milestones, Surprises and Decision Log now cover them.

Revision 2026-12-23 (after CR-1's approval, spec unchanged): contract revision, CR-1's label, progress and M2's note on the `set` commands brought up to date.

Revision 2026-12-23 (planning): CR-1 written into the task spec; M5 added for it and the autosave defect; the proposed wording removed here because the spec now holds it.
