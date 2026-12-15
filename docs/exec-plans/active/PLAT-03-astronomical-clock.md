# PLAT-03: Core in the mod and the astronomical clock

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds.

This plan follows PLANS.md at the repository root and must be maintained in accordance with it. The roadmap node is PLAT-03 in docs/roadmap.md, which alone records the node's status. The binding requirements are in docs/tasks/PLAT-03-astronomical-clock.md, and where this plan and that spec disagree, the spec wins. The clock's rules come from docs/decisions/CORE-02-coordinate-time-identity.md section 2, which is also binding.

## Purpose / Big Picture

After this change, the Space Mod jar contains the simulation core, and a Minecraft world has one astronomical clock. The clock is a number of microseconds since the world was created. It rises by 50,000 for each server tick in which the game's elements run, so it keeps the same pace as the game, but it is not Minecraft's day time. Changing the time of day with `/time set`, or turning off the day/night cycle, does not change it. Saving the world saves the clock with it.

A player with gamemaster permission can see it: running `/spacemod clock` in game prints the value in microseconds and in seconds. After this node, later work (the craft's orbit, time warp) can ask the server for the clock.

Nothing is visible to ordinary players yet. The proof is the command, the game tests, and a manual check on a dedicated server described in Validation and Acceptance.

## Progress

- [x] (2026-12-15) Read PLANS.md, the roadmap, the verification policy, CORE-02, PLAT-02's spec and completed ExecPlan, and the mod's entry point and build files.
- [x] (2026-12-15) Merged main into the node branch, fast-forward, to pick up the launcher's `planning` status record (roadmap commit 040f269).
- [x] (2026-12-15) Drafted the task spec docs/tasks/PLAT-03-astronomical-clock.md (V0).
- [x] (2026-12-15) Drafted this ExecPlan.
- [x] (2026-12-15) Requester approved the spec (main commit 6f079a1).
- [x] (2026-12-15) M1: `UniverseClock` and 7 unit tests; boundary check shown failing with a game import and passing without it.
- [x] (2026-12-15) M2: core embedded with jar-in-jar; dedicated server starts and exits 0.
- [x] (2026-12-15) M3: `WorldClock` saved with the world, advanced from `ServerTickEvent.Post`; game tests pass.
- [x] (2026-12-15) M4: `/spacemod clock`; freeze and step covered by a game test; freeze, step and a real restart also run on a dedicated server; candidate C1 committed.
- [ ] Requester accepts with `space-agent PLAT-03 accept`. (Not an agent step.)

## Surprises & Discoveries

- Observation: the roadmap on this branch was one roadmap commit behind main when planning began, so the node looked `not-started` here. Main already recorded `planning`.
  Evidence: `git log --oneline HEAD..main` listed `cf68516 roadmap: PLAT-03 planning` and `040f269 roadmap: BODY-01 planning`. The branch was fast-forwarded to 040f269.

- Observation: nothing in the mod uses `SavedData`, a server-tick event or the `core` project yet. The mod's `mod/build.gradle.kts` depends on no project. Only `core/build.gradle.kts` applies `gradle/core-boundary.gradle.kts`, which checks that `core` does not depend on `:mod`. The reverse direction, `mod` depending on `core`, is allowed.
  Evidence: `grep -rn "SavedData\|ServerTickEvent" mod/src core/src` finds nothing.

- Observation (a hazard to verify in M3): the tick order inside Minecraft decides which value of `runsNormally()` a hook sees. CORE-02 §2 says the flag is refreshed by `tickRateManager.tick()`, which runs after `ServerTickEvent.Pre`. The flag may also be decremented by `tick()` when a stepped tick runs. If so, reading `runsNormally()` after `tick()` could report false for a tick that did run.
  Evidence: none yet. M3 must read the 1.21.1 `MinecraftServer.tickServer` and `TickRateManager` code from the ModDevGradle cache, and record the result here.

- Observation: the hazard above resolves in favour of `ServerTickEvent.Post`. In 1.21.1 `MinecraftServer.tickServer` runs `fireServerTickPre`, `tickRateManager.tick()`, `tickChildren`, the autosave check, then `fireServerTickPost`. `TickRateManager.tick()` sets `runGameElements = !isFrozen || frozenTicksToRun > 0` and only then decrements `frozenTicksToRun`, so `runsNormally()` is true for the whole of the last stepped tick.
  Evidence: neoforge-21.1.268-sources.jar; confirmed by `freezeStopsItAndStepAdvancesIt` and by a dedicated server run.
- Observation: the autosave runs before `ServerTickEvent.Post`, so an autosave holds the value that the tick's level and entity work saw, without that tick's advance. A shutdown save includes the last advance.
- Observation: the GameTest ticker runs only while `runsNormally()` is true, but server tick events keep firing while frozen. A game test can therefore cover freeze and step by driving them from a `ServerTickEvent.Pre` listener.
- Observation: the 1.21.1 `SavedData` API is `save(CompoundTag, HolderLookup.Provider)`, `setDirty()` and `SavedData.Factory(constructor, deserializer)`. Writes go through NeoForge's IO worker, so a test must call `IOUtilities.waitUntilIOWorkerComplete()` before reading the file.
- Observation: `DimensionDataStorage.readSavedData` catches any load error, logs it and returns null, after which `computeIfAbsent` creates a new instance. An unreadable clock file therefore restarts the clock at zero.

## Decision Log

- Decision: The mod's classes are in `spacemod.clock`, not `spacemod.time` as this plan first suggested.
  Rationale: the embedded core jar is loaded as its own Java module, and two modules cannot contain the same package. The spec only places the core type in `spacemod.time`.
  Date/Author: 2026-12-15, implementer.

- Decision: Confirmed `ServerTickEvent.Post`, at `EventPriority.LOWEST`.
  Rationale: see the tick order in Surprises. LOWEST keeps other Post listeners of default priority on the value the rest of the tick saw.
  Date/Author: 2026-12-15, implementer.

- Decision: The mod embeds `core` as a jar-in-jar dependency (NeoForge's `jarJar` mechanism, configured by ModDevGradle 2.0.150), and does not shade or copy the classes.
  Rationale: the spec requires the built mod jar to contain the core classes (R1), and NeoForge's jar-in-jar keeps `core` as a separate, testable jar while the mod loads it. Shading would merge Gradle outputs by hand and is the fallback only if jar-in-jar does not work with this ModDevGradle version. `core` remains a plain Java library with no game code (R8).
  Date/Author: 2026-12-15, planner.

- Decision: The core type is `spacemod.time.UniverseClock` in `core/src/main/java/spacemod/time/`, which holds a `long` count of microseconds, starts at `0`, advances only by a positive step, refuses overflow, and offers the constant `50000` for one normal tick.
  Rationale: CORE-02 §2 fixes the unit (signed 64-bit microseconds) and the normal step. A plain value type keeps the rules in `core`, where they can be tested without Minecraft, and the mod only decides when to advance. The name is a suggestion; the implementer may choose a name within `spacemod.time` and must record it in the candidate. CORE-03 will later add epoch and clock conversions to the same package.
  Date/Author: 2026-12-15, planner.

- Decision: The mod keeps the clock as a `SavedData` attached to the overworld's data storage (`ServerLevel.getDataStorage()` on the overworld), in a file named after the mod (`spacemod_clock`) in the world's data folder. The class is `spacemod.time.WorldClock` in `mod/src/main/java/spacemod/time/`.
  Rationale: `SavedData` is how Minecraft already stores per-world data, so the clock is saved when the world is saved, and there is one per world rather than one per dimension (CORE-02 §2). The overworld is always loaded before any tick runs, and vanilla saves its data first. A static field caching the clock is not used, so that a new server never sees the old world's value. The name is the implementer's choice; the attached storage must stay the overworld's.
  Date/Author: 2026-12-15, planner.

- Decision: The clock advances in one server-tick event, chosen in M3 after checking the tick order (see Surprises). The default is `ServerTickEvent.Post` on `NeoForge.EVENT_BUS`. The rule to test is R4 of the spec: advance once per tick in which game elements run, and not otherwise.
  Rationale: CORE-02 §2 says the advance happens in ticks where game elements run, and that readers in a tick see one value. Advancing after the game's work in the tick keeps every reader in the tick on the same value. The event choice is an internal decision and is recorded here, not in the spec.
  Date/Author: 2026-12-15, planner. To be confirmed in M3.

- Decision: The command is `/spacemod clock`, read-only, registered beside `/spacemod space` with the same `LEVEL_GAMEMASTERS` permission, in `mod/src/main/java/spacemod/time/ClockCommands.java`.
  Rationale: a visible value is the only way a player or the requester can see that the clock works before any other node uses it. It follows `SpaceCommands`. No set command, because the clock must never decrease (R5).
  Date/Author: 2026-12-15, planner.

- Decision: No client synchronisation in this node.
  Rationale: the spec's R7 keeps the clock authoritative on the server. Clients get astronomical state only from FLY-01 and later nodes. Adding a packet now would design a protocol that no node yet needs.
  Date/Author: 2026-12-15, planner.

- Decision: "Survives save and restart (game test)" is covered by a game test that saves the world and reads the saved file into a fresh object, plus a manual restart check run by the requester.
  Rationale: a game test cannot stop and start the server. The spec records this reading so the requester can reject it when approving.
  Date/Author: 2026-12-15, planner.

## Outcomes & Retrospective

All four milestones are done and submitted as candidate C1 (the commit with that subject carries the full evidence). Jar-in-jar worked with ModDevGradle 2.0.150, with `additionalRuntimeClasspath` for the development runs; no shading was needed. The freeze and step check did not need its manual fallback.

Not checked by the implementer: the development client starting (no display in the sandbox), and the built jar running on a production (non-development) NeoForge install. For PERSIST-01: an unreadable clock file silently restarts the clock at zero (see Surprises).

## Context and Orientation

The repository is a Gradle multi-project. Its root is the worktree `/Users/aarush/dev/space-mod/.claude/worktrees/PLAT-03-astronomical-clock`, and all commands in this plan run from there. The wrapper is `./gradlew` and it uses Java 21 and Gradle 9.9.4, as set in the repository.

The `core` project (`core/`) is Minecraft-free Java. It holds the two-body propagator in the package `spacemod.orbit`, under `core/src/main/java/spacemod/orbit/`. Its build script `core/build.gradle.kts` applies `gradle/core-boundary.gradle.kts`, which fails the build if `core` uses a package beginning with `net.minecraft`, `net.neoforged` or `com.mojang`, or depends on the `:mod` project. Its tests use JUnit 5 and live in `core/src/test/java/`.

The `mod` project (`mod/`) is the NeoForge mod. Its build script is `mod/build.gradle.kts`. It currently depends on nothing except JUnit, and it has no `project(":core")` dependency yet. Its mod entry point is `mod/src/main/java/spacemod/SpaceMod.java`, which registers `CraftEntities` on the mod event bus and logs "Space Mod loaded". Its mod metadata is `mod/src/main/resources/META-INF/neoforge.mods.toml`, with the mod ID `spacemod` taken from `gradle.properties`.

Existing debug commands are registered with `@EventBusSubscriber` on `RegisterCommandsEvent`. `mod/src/main/java/spacemod/space/SpaceCommands.java` is the model: it builds `/spacemod space enter|leave <players>` with `Commands.LEVEL_GAMEMASTERS`.

Existing game tests live in `mod/src/main/java/spacemod/gametest/`. They use `@GameTestHolder(SpaceMod.MOD_ID)`, `@PrefixGameTestTemplate(false)` and `@GameTest(template = "empty")`, and they run on the GameTest server. `./gradlew :mod:runGameTestServer` deletes its own world and log before each run, and fails unless its log reports at least one completed test. `TestSupport.java` is a helper for these tests.

A tick, in this plan, means one pass of the Minecraft server loop. A game tick is 1/20 of a second of game time at normal rate. A universe tick is 50,000 microseconds, the amount the clock advances in a normal game tick. "Game elements run" means the server's `TickRateManager.runsNormally()` is true for that tick. It is false when the game is frozen with `/tick freeze`, and it is true for ticks run by `/tick step`.

The overworld is the dimension `minecraft:overworld`, obtained with `server.overworld()`. Its `getDataStorage()` returns the `DimensionDataStorage` where `SavedData` objects are kept and written to the world's `data` folder when the world saves.

## Plan of Work

M1 adds the core type. Create `core/src/main/java/spacemod/time/UniverseClock.java`. It is a final class with a private `long` field, a constant `NORMAL_TICK_MICROS = 50_000L`, a no-argument constructor that starts at zero, a static factory `ofMicros(long)` for restoring a saved value (a negative value is refused with `IllegalArgumentException`, because the clock never goes below zero), `micros()`, and `advance(long stepMicros)`. `advance` requires a positive step, throws `IllegalArgumentException` for zero or negative steps, and uses `Math.addExact` so an overflow throws `ArithmeticException` and leaves the value unchanged. Add `core/src/test/java/spacemod/time/UniverseClockTest.java` with JUnit 5 tests for: starting at zero, one normal tick giving exactly 50,000, a sequence of advances summing exactly, refusing zero and negative steps, refusing overflow with the value unchanged, and the factory round trip. Do not import any game package. Run `./gradlew :core:test` and `./gradlew :core:check`, and record both results.

M2 embeds core in the mod. In `mod/build.gradle.kts`, add `implementation(project(":core"))` and a `jarJar(project(":core"))` dependency, using the jar-in-jar mechanism ModDevGradle 2.0.150 provides; check its exact syntax against the plugin's documentation in the Gradle cache before writing it, because the name and the version-range requirement differ between releases. If jar-in-jar needs a version range in the mod metadata, add it in `neoforge.mods.toml` through the existing `${...}` expansion (`mod_version` is 0.1.0). Do not add any dependency on another mod. Then run `./gradlew :mod:build`, and confirm the mod jar under `mod/build/libs/` (or the jar-in-jar output that ModDevGradle lists) contains `spacemod/time/UniverseClock.class`, and that `./gradlew :mod:runServer` still starts with the log line "Space Mod loaded" and stops cleanly with exit code 0 (the server is stopped by typing `stop` in the run; the smoke property `-PsmokeStop` stops it by itself). If jar-in-jar cannot work with this plugin version, use shading as the fallback described in the Decision Log, and record the change there.

M3 adds the world clock and the tick. Create `mod/src/main/java/spacemod/time/WorldClock.java`, a subclass of `SavedData` that holds one `UniverseClock`. It needs a `Codec` that saves the microsecond count as a single `long` field, and the `SavedData.Factory` (in NeoForge 1.21.1 this is the pair of a constructor and a loader, given to `DimensionDataStorage.computeIfAbsent`). The class also needs a static accessor such as `WorldClock.of(MinecraftServer server)` that returns the instance from `server.overworld().getDataStorage()`, creating it at zero for a new world. Mark the data dirty whenever the value changes, so the next world save writes it. Before writing the tick handler, read the 1.21.1 sources (`MinecraftServer.tickServer`, `TickRateManager.tick` and `runsNormally`) from the ModDevGradle or Minecraft cache, and record in Surprises & Discoveries exactly when `runsNormally()` is refreshed relative to the NeoForge tick events, and whether `tick()` decrements the stepped-tick counter before or after the event. Then add a handler, in `mod/src/main/java/spacemod/time/ClockTicks.java`, registered on `NeoForge.EVENT_BUS`, that advances the clock by `UniverseClock.NORMAL_TICK_MICROS` only when the game's elements ran that tick, using the event the source reading supports. Record the event and the reason in the Decision Log. Write the game tests in `mod/src/main/java/spacemod/gametest/ClockGameTests.java`, following `SmokeGameTests` and `SpaceGameTests`. They cover: the advance per tick over a stated number of ticks (for example 40 ticks, expect exactly 2,000,000 microseconds more); day time changed with `/time set` and `doDaylightCycle` turned off, with no change in the advance rate; and saving the world with `server.overworld().getDataStorage().save()` (or the method the 1.21.1 API offers), then reading the saved `spacemod_clock` file with `NbtIo` and the codec, expecting the same value. Run `./gradlew :mod:runGameTestServer` and check the exit code is 0 and the log reports at least one completed test.

M4 adds the command and the manual checks. Create `mod/src/main/java/spacemod/time/ClockCommands.java` with `/spacemod clock`, following `SpaceCommands`. It reads `WorldClock.of(server)` and prints the microseconds and seconds, for example "Universe time: 2000000 µs (2.000000 s)". It requires `Commands.LEVEL_GAMEMASTERS`. Then, for the freeze check, try a game test for `/tick freeze` and `/tick step`; if the GameTest harness cannot run while frozen, leave it out and record why. Then run the manual checks in the Validation section and record their results. Commit the candidate as `PLAT-03: candidate C1`, with a message that gives the contract revision (the latest commit on main touching the spec or CORE-02, found with `git log -1 --format=%H main -- docs/tasks/PLAT-03-astronomical-clock.md docs/decisions/CORE-02-coordinate-time-identity.md`), the commands run, their results, the tick event chosen, the jar-in-jar result, and any limitation.

## Concrete Steps

All commands run from `/Users/aarush/dev/space-mod/.claude/worktrees/PLAT-03-astronomical-clock`.

To run the core tests and boundary check (M1):

    ./gradlew :core:test
    ./gradlew :core:check

Expected: both finish with `BUILD SUCCESSFUL`. The new `UniverseClockTest` reports all its tests passing. To prove the boundary, add the line `import net.minecraft.core.BlockPos;` to `UniverseClock.java`, run `./gradlew :core:check`, expect `BUILD FAILED` and a message beginning "Core boundary violated" that names the file, then remove the line and run it again, expecting success.

To check the embedding (M2):

    ./gradlew :mod:build
    unzip -l mod/build/libs/*.jar | grep UniverseClock
    ./gradlew :mod:runServer

Expected: the build succeeds; the listing shows `spacemod/time/UniverseClock.class` in the mod jar or in its jar-in-jar entry; the server log contains "Space Mod loaded", and the run ends after `stop` with exit code 0. If the class appears only nested in a jar-in-jar entry, the listing will show that nested jar instead; open it to confirm the class. Record which one it was.

To run the game tests (M3):

    ./gradlew :mod:runGameTestServer

Expected: exit code 0, and the log under `mod/run/gametest/logs/latest.log` (the run directory named in `mod/build.gradle.kts`) contains a line matching "GAME TESTS COMPLETE" with a count of at least one.

To check the command and the restart (M4), start a dedicated server with `./gradlew :mod:runServer` and run these in the server console or as an operator in a client:

    /spacemod clock
    /tick freeze
    /spacemod clock
    /tick unfreeze
    /tick step 20
    /spacemod clock
    stop

Expected: the first and second readings are equal while frozen; after `/tick step 20` the value has risen by exactly 1,000,000 microseconds. Then start the server again with `./gradlew :mod:runServer`, run `/spacemod clock`, and expect a value at least as large as the last reading before `stop`, which rises as the game runs. Record the four numbers in Artifacts and Notes.

## Validation and Acceptance

Acceptance is behaviour a person can check, plus the development tests.

After `./gradlew :core:test`, every test in `UniverseClockTest` passes. That is the proof that the clock's rules hold without Minecraft. After `./gradlew :core:check`, the check passes; with a deliberate `net.minecraft` import in `core`, it fails and names the file.

After `./gradlew :mod:build`, the mod jar contains the core clock class (see Concrete Steps). After `./gradlew :mod:runServer`, a dedicated server starts with the mod loaded and stops with exit code 0.

After `./gradlew :mod:runGameTestServer` exits 0, the game tests have shown: the clock rises by exactly 2,000,000 microseconds over 40 game ticks; changing the day time and the daylight cycle does not change that rise; and the saved world file holds the same value as the live clock.

The manual checks that the requester does are the freeze and step numbers and the restart procedure in Concrete Steps. The freeze check passes if the value does not change while frozen and rises by 1,000,000 after twenty stepped ticks. The restart check passes if the value after the restart is at least the value before the stop, and rises from there.

If a freeze check cannot be done by a game test, its manual result is the evidence, and the candidate says so.

## Idempotence and Recovery

The Gradle tasks can be run again without harm. `:mod:runGameTestServer` deletes its own world and log before it runs, so repeat runs start clean. `:mod:runServer` keeps its world in `mod/run/`. To start a new test world for a manual check, delete `mod/run/world` only; do not delete anything else. The core tests need no cleanup.

If the jar-in-jar setup breaks the mod build, remove the `jarJar` line, add the shading fallback, and record it in the Decision Log. The core class and its tests do not depend on the mod build, so M1 stays valid.

## Artifacts and Notes

On the C1 code, 2026-12-15: `clean build` passed (core 344 and mod 49 unit tests, none skipped or failing); `:mod:runServer -PsmokeStop` exited 0; `:mod:runGameTestServer` reported "All 27 required tests passed". The mod jar contains `META-INF/jarjar/space-mod.core-0.1.0.jar`, which contains `spacemod/time/UniverseClock.class`.

Dedicated server readings (`:mod:runServer`, console input, new world):

    frozen                     178500000 µs
    still frozen, 10 s later   178500000 µs
    after /tick step 20        179500000 µs
    before stop (then ~3 s)    185500000 µs
    after restart, ~171 s up   359700000 µs
    8 s later                  367700000 µs

## Interfaces and Dependencies

The core project gains `spacemod.time.UniverseClock` in `core/src/main/java/spacemod/time/UniverseClock.java`. Its public surface must be:

    public final class UniverseClock {
        public static final long NORMAL_TICK_MICROS = 50_000L;
        public UniverseClock();                       // starts at 0
        public static UniverseClock ofMicros(long micros);
        public long micros();
        public void advance(long stepMicros);         // throws on step <= 0, or on overflow with no change
    }

The mod gains `spacemod.clock.WorldClock`, a subclass of `net.minecraft.world.level.saveddata.SavedData` that holds one `UniverseClock`, and a static accessor `WorldClock.of(net.minecraft.server.MinecraftServer)` that returns the instance attached to the overworld. It also gains `spacemod.clock.ClockTicks`, the tick handler, and `spacemod.clock.ClockCommands`, the `/spacemod clock` command. The exact method names of the `SavedData` API in NeoForge 21.1.268 (the factory, the codec hook, and the dirty flag) must be confirmed from the sources in M3 and recorded in Surprises & Discoveries; this plan does not guess them.

The dependencies are NeoForge 21.1.268 on Minecraft 1.21.1, with ModDevGradle 2.0.150 (versions as in gradle/libs.versions.toml). The mod must not depend on any other mod. The core project uses only JUnit, as now.
