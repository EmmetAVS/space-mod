# REGION-04: build the local-region manager


This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node REGION-04 (`docs/roadmap.md` holds its status). The binding requirements are in `docs/tasks/REGION-04-local-region-manager.md`, called "the spec" here; R1 to R13 are its requirements. If this plan and the spec differ, the spec wins. If a requirement proves wrong, propose a requirement change with evidence, as CLAUDE.md describes, and stop the work that depends on it.


## Purpose / Big Picture


Today a craft in orbit stays at one Minecraft position whatever its orbit does. Two craft standing side by side in Minecraft can be on opposite sides of the Earth, and two that meet in orbit do not meet in Minecraft. After this work, craft that meet are side by side at their true distance and speed, a player can get up from one and board the other, and craft that part go their own ways. Nobody sees the moves behind this. A block placed in orbit stays in orbit and others can fly to it. A server killed at any moment comes back with every craft, player, item and block there once.

To see it: start a dedicated server with two clients, put two craft in the same orbit 150 m apart and closing at 2 m/s, and watch them meet. `/spacemod region list` shows two regions become one.


## Progress


- [x] (2026-12-23) Read the governing decision, contracts, product code and Minecraft's saving code.
- [x] (2026-12-23) Prototypes in `prototypes/REGION-04/`: kills, costs, keeping pace, drift beside a station.
- [x] (2026-12-23) Task spec drafted.
- [x] (2026-12-23) This plan drafted.
- [x] (2026-12-23) Merged `main` with RMAP-5 and took in its three criteria for this node.
- [x] (2026-12-23) Milestone 1: the rule and the mapping, without Minecraft (`2a7a381`).
- [x] (2026-12-23) Milestones 2 to 6, the server's side in one step (`7895567`): file, regions, transfers, commands, floating players' places, things, structures. The tests of earlier nodes that rested on superseded behaviour were adapted; the commit names them.
- [x] (2026-12-23) Milestone 4, the client's side: keeping pace and the sky (`2def899`).
- [x] (2026-12-24) Game tests of regions with simulated clients, and the harness that kills real servers, `tools/region/restarts.py` (`4e52237`).
- [x] (2026-12-24) Milestone 7: every kill case, waiting, view distances, load, write cost, a world of the earlier build, review.
- [x] (2026-12-24) Candidate C1.
- [x] (2026-12-24) The verifier found a server that never finishes stopping, before its report on C1. Cause found, fixed in `ChunkMapMixin`, with a game test and `stop+<ticks>` cases in `tools/region/restarts.py`; for candidate C2.
- [x] (2026-12-24) Candidate C2.
- [x] (2026-12-24) Report R001 on C1: F1 is that hang, and F2, a returning player who gets no region, has the same cause. Cases `again+<ticks>` added; candidate C3, whose product code is C2's.
- [x] (2026-12-24) Report R002 on C3: F1 and F2 are gone; F3, two game tests that sometimes fail. Both causes found, in the tests. Candidate C4: 30 game test runs in a row passed; the product code is C3's.
- [x] (2026-12-24) Report R004: C5 passes, 203 of 203. Then `main` with CORE-13 was merged (`45d78b5`); every check passed on it unchanged.
- [x] (2026-12-24) The requester's checks as a session that runs itself, `prototypes/REGION-04/session/`. In its step 4 a floating player moved 0.37 m from their place at a recentring, against R5's 0.1 m. Cause found and fixed, with a regression test; for candidate C6. Going through combinations of cases found more faults, in the mod and in its tests: a boat listed twice, late server ticks, waits that hid failures, and things made where no chunk is loaded.
- [x] (2026-12-25) `main` with CORE-14's approval merged (`ae7b146`, documents only); contract revision `b0e576f`. Then regression tests for things made in unloaded chunks, on the verifier's request. Every check run on the final code; candidate C6.
- [x] (2026-12-25) C6 was not evaluated, as ASSY-01 had been accepted; C7 (`1a0c520`) is C6 with `main` merged. Report R005: every check passed; F5, a shulker moved by a transfer, became CR-1, approved (`a830d6b`).
- [x] (2026-12-25) `main` with CORE-14 merged (`98ac4a4`). Anchors no longer move, and the clock limit is 2^62 µs. Tests added for CR-1's two limits and for the clock limit.
- [x] (2026-12-25) Every check of C7 run on `ddd15d4`, all passing: `build --rerun-tasks` (core 691, mod 153 tests), `:mod:runServer -PsmokeStop`, `tools/region/restarts.py` 60 of 60, `tools/persist/restart-check.sh restart` and `far`, `:mod:runGameTestServer` 8 of 8 runs of 111 tests, and the headless session, all steps and 4 and 6 alone. Gradle ran with `--offline` and `GRADLE_USER_HOME=.gradle-home`.
- [x] (2026-12-25) Stopped at CR-2, then only proposed, the second change request on R4. The cause review is on `main` (`0c77770`, `docs/decisions/REGION-04-cause-review.md`).
- [x] (2026-12-25) CR-2 narrowed to the review's wording, extended to R6 after reading the code, and written into the spec.
- [x] (2026-12-25) The requester approved the revised spec; the contract revision is `55282d5`.
- [x] (2026-12-25) Milestone 8 (`bcd3002`): a coasting mob keeps its small velocity, with regression tests for it and for the shulker's exceptions. Every check run on it; candidate C8.
- [x] (2026-12-26) Report R006 on C8: fail, F6, an item frame that hangs on nothing moved 0.88 m by a recentring; it proposed CR-3. The cause review was extended on `main`.
- [x] (2026-12-26) CR-3 written into the spec, with milestone 9 here.
- [x] (2026-12-26) The requester approved the revised spec; the contract revision is `9fc8689`.
- [x] (2026-12-26) Milestone 9 (`79153f0`): whole-block shifts at recentrings and splits, block-attached entities moved by their block on server and client, the slow-mob mixin made optional, regression tests. Then the same anchor for a transfer by command (`8d155cf`). Every check run on that; candidate C9.
- [x] (2026-12-26) Report R007 on C9: fail, F7 only, a recentred region anchored 1.48 blocks from its cell's centre (R1 allows 1). Fixed by measuring milestone 9's half block from the true centre, `Cell.centre()`, with the unit test tightened and a distance check in the block-grid game test; candidate C10.
- [x] (2026-12-26) Report R008 on C10: pass, final. The requester's session on C10, all ten steps, and `main` for comparison. It showed two faults in what clients are told (the three observations below that name this session), which the requester wanted mended at their cause.
- [x] (2026-12-26) Both mended with regression tests that fail on C10 (`9995401`); the test session builds against `main` again, ends by itself and allows for items thrown by hand (`4347c15`). For candidate C11.
- [x] (2026-12-27) Every check run on that code, all passing; candidate C11.
- [x] (2026-12-27) Report R009 on C11 (suite v16): fail. Both faults of C10 mended; F8, a structure begun from the console moves things by one tick, which C8 to C11 listed as a limitation. Mended with two game tests, of which the one within a tick fails on C11's code by 0.0800 m.
- [x] (2026-12-27) Every check run on that code, all passing; candidate C12.
- [ ] The verifier's report on C12, and steps 1, 3 and 6 of the session.


## Surprises & Discoveries


- Observation: moving an entity between two places that Minecraft saves in chunk files can lose it for good.
  Evidence: `prototypes/REGION-04`, case `chunks`: an item, a cow and the chicken riding it moved from one cell to another, the source unloaded, the server was killed 13 s later; after the restart there were none at either end. The source chunk had been written without them and the destination not at all.

- Observation: keeping such things out of the chunk files and in the universe file never lost or doubled one.
  Evidence: cases `held`, `held-saved`, `held-both-unload`, `held-both-unload-saved`: exactly one of each after every kill, at the place of the last completed write.

- Observation: taking a thing out of the chunk files is safe only if the universe file is written first.
  Evidence: case `adopt-chunk-first`: a chunk was unloaded, and so written, after its things had been taken over and before the universe file was written; after a kill all three were gone. In `adopt`, with the file written first, there was one of each. In `adopt-stale` the chunk still held old copies, which were refused by UUID, riders included.

- Observation: holding everything in one file is cheap.
  Evidence: case `costs-things`: with 10,000 things that are not loaded, 0.6 to 0.7 ms on the server thread and 57 to 88 ms on the writing thread for each write. The things were much alike, so a real file is larger than the 321 kB seen.

- Observation: Minecraft writes blocks to disk long before it writes the universe file.
  Evidence: case `block`: a block placed after the last universe write was on disk after a kill, with nothing in the universe file about it. In `ChunkMap`, chunks are written a few at a time all the while, but entities only at a level save or unload, and the universe file only when the overworld is saved.

- Observation: braking a player towards the velocity of a craft fails at low speed.
  Evidence: `keep_pace.py`: 3.0 m of drift in 60 s beside a craft moving at 0.05 m/s. `LivingEntity.aiStep` zeroes velocity components under 0.003 blocks a tick (0.06 m/s). Holding the player's velocity relative to the craft gave no drift from 0.01 to 50 m/s.

- Observation: a thing left at rest beside a station drifts far on its own orbit.
  Evidence: `study/LeftBeside.java`, 400 km orbit: 10 m above the station, 150 m away after 1 h and 2,952 m after 24 h.

- Observation: the drift matters at any distance worth calling separate.
  Evidence: `study/LeftBeside.java`: 5 m above a station, 75 m after 1 h and 1,476 m after 24 h; 32 m above, 480 m and 9,447 m. Level with it (5 m ahead), at most about 10 m, because the orbits then have nearly the same period.

- Observation: a shorter interval between recentrings helps an atmospheric entry only down to about 1 s.
  Evidence: one craft under steady acceleration, recentred past 64 blocks, stepped by ticks. At 20 m/s² the 2 s never bind (peak 51 m/s). At 12 g the peak is 235 m/s and 241 blocks from the anchor with 2 s, 124 m/s and 68 blocks with 1 s, and the same 124 m/s with half a second or one tick, because reaching 64 blocks then takes about 1 s anyway. With 1 s and chunks that arrive 17 ticks late it is 224 m/s again.

- Observation: the universe file already names a craft's dimension, although `CraftRecord` does not.
  Evidence: `UniverseFile.write(CraftRecord)` always writes `Dimension` as `spacemod:space`, for orbiting craft too, and `readCraft` calls any other value damage. A build that finds a craft of a later build on a surface would thus go back to the previous copy without saying that a newer build wrote it.

- Observation: a craft that enters a chunk which does not run entities misses a tick, and that cuts its engine.
  Evidence: `fuelInfiniteLongBurnDoesNotDrain` stopped early on the game test server, whose ticks run back to back, while chunks load in real time. Minecraft loads chunks around a rider only once the rider is there.

- Observation: Minecraft's shared I/O threads have ended when `ServerStoppedEvent` is sent.
  Evidence: the harness's `old` world was made there, and `join()` on a chunk write never returned.

- Observation: a dedicated server with `spawn-animals=false` removes every animal at its first tick, wherever it came from.
  Evidence: the harness's first runs lost all cows, and what rode them, in every case; without that setting none.

- Observation: a write with 100,000 left things took 22 ms on the server thread, more than this plan allows, because every thing was encoded again at every write. Encoded once, when it is left, it is 6.6 ms.
  Evidence: `tools/region/restarts.py cost`, worst of four writes, things unlike each other. 10,000 things: 1.4 ms and 0.1 s in all, 0.8 MB. 100,000: 6.6 ms and 0.5 s, 7.9 MB. A tick costs no more with them than without. The limits of 10 ms and 2 s hold, so no split of the file is proposed.

- Observation: game tests can pass for the wrong reason here. Minecraft's default client settings ask for a view distance of 2 whatever the server's is, and a rider's client sends a packet every tick, on which Minecraft looks again at what they see.
  Evidence: with simulated clients that did neither, the tests at view distances 5, 10 and 32 all looked at 2. They pass with both put right.

- Observation: on the game test server chunks seem to load slowly, because ticks take about 1 ms there. Craft fly past each other before the chunks are there, and a test then waits for ever.
  Evidence: waits of 200 ticks within one second. On real servers in the harness everything arrives in time, also with chunks held back 60 ticks.

- Observation: costs are small. `Universe.flush` with 1,000 craft took 12 to 36 ms, mostly 12 to 17; a place never loaded before was ready 1 to 17 ticks after being asked for, without the server thread waiting.

- Observation: a server may never finish stopping if chunks that a player has just left are wanted again at once. It is a fault of Minecraft 1.21.1 that the build before this node has too.
  Evidence: `ChunkMap.scheduleUnload` puts its task back into the queue while the chunk is being generated, even if the chunk is no longer to be unloaded. `processUnloads` works through that queue until its time is up, and a stop gives it no limit; the generating waits for the same thread. In a server that hung, all 529 chunks of one generation were held and none was waiting to be unloaded. What wanted them again was the second player's own view, with nothing of this mod on the stack, and it was seen in the overworld as well. With the second player 3 ticks behind the first, `main`'s mod code hung in 3 of 18 stops and C1's in 5 of 18; with 20 ticks neither did in 18. The height of the dimension makes no difference: leftover tasks in 14 of 24 runs with 1,024 blocks and in 14 of 24 with 384. In play the loop only uses up the rest of a tick, and it had passed after 200 ticks.

- Observation: the same fault kept returning players without a region (R001, F2).
  Evidence: in a sprint no tick has time to spare, so the chunks around a player who has left stay in the queue; when the player comes back at once, the tasks left over use up the time in which the chunks they wait for would load. The report's sequence, the player joining 0 or 1 ticks after the sprint: without the fix no region after 100 ticks in 15 of 18 runs, with it in none of 18.

- Observation: a game test could wait 17 minutes for a player to be seated (R002, F3), because another test had destroyed the craft. The mod was not at fault; the test is as old as PERSIST-01, and `main` has it too.
  Evidence: `aPlayerIsBroughtToAnUnloadedCraft` put its craft 3000 blocks east of its own place, which is 952 from the place of scene 407, and `Scene.close` destroys every craft within 1000 blocks as its own. A log of what each scene destroys showed scene 407 taking that very craft, "offset 952.0", while the player was waiting for the chunks around it; from then on the craft had no record, nobody asked for its chunks, and the wait ran into the test's limit of 20,000 ticks at 50 ms each. With the test server put 5 s behind its clock at the join, the craft was lost in 2 of the 11 runs that were not stopped before the end of the wait; the log of who destroyed it was on in one of the two. Being behind makes the time in which it can happen longer: Minecraft then loads no chunks in the test's own waiting, and seating took 55 to 200 ticks instead of 4 to 6. The two unexplained hangs of the game tests while C1 was made may have been this; they left no log to compare.

- Observation: `chunksWantedAgainDoNotHoldUpAStop` could be over before its first chunk was made (R002, F3).
  Evidence: in the failures its 1200 ticks had taken 340 to 505 ms, and the chunk was at one of the first steps of being generated, with nothing in the queue for unloading; where it passed, the chunk had taken 266 to 724 ms.

- Observation: under heavy CPU load, with runs 4 to 5 times slower, two more game tests failed.
  Evidence: `recentringKeepsALongerInterval` in 6 of 12 runs, as its craft passes 1 km/s and chunks ahead of it had 10 ms a tick instead of the 50 of a real server. With 50 ms it passed in 9 of 9, under somewhat less load. `eightCraftMoveWithinATick` in 1 of the 9 runs that reached it: it holds a tick to 100 ms of real time, which takes about 16 on a machine that is not overloaded, and is left as it is.

- Observation: a player who kept pace slid away from the craft after a recentring, 0.37 m by the server's own measure (requester's session, step 4).
  Evidence: Minecraft holds a player's packets against the place they had at the last tick of their connection (`firstGoodX`), and a teleport does not change that. So it refused the first packets from the new place, "PlayerB moved too quickly!" five times at 21:34:26, the moment at which the recording has the slide begin, and each refusal is an absolute teleport, which stops the client. Stopped in a frame in which the craft goes 0.667 m/s, a player falls behind by 0.0333 / 0.09 = 0.370 m before the brake has them beside it again. It happened in every transfer of a floating player, and to the driver of a vehicle in another form. No test could see it: the connections of game test players do not tick. A first explanation, that the server's ticks came late, fitted the recording less well and was wrong for the session.

- Observation: the change of a frame's velocity was also added to the client for a whole tick of 50 ms, while what its velocity holds of the old frame is the way of its last step, which `DisplayClock` makes shorter when the server's ticks come late.
  Evidence: found while looking for the slide above. Computed with the client's own classes, ticks that come late by 100, 150, 200 and 300 ms move the player by 0.08, 0.16, 0.59 and 0.94 m at 1.33 m/s. `PaceTest` had assumed even ticks.

- Observation: a boat with two players was moved twice by their clients.
  Evidence: Minecraft saves a vehicle with its player only if it has exactly one, so with two it was found as the players' vehicle and as a thing, and was in the message to the clients twice (three times when a structure began).

- Observation: game tests of regions could pass although they had failed.
  Evidence: a sequence takes a failure in a wait for "not yet", and the steps after it were skipped. Reporting it at the next step showed two mistakes of the tests in `craftMeetAndPart`, a client's velocity read before the message of that tick and a wait that gave chunks no time, and nothing in the mod.

- Observation: a thing that came into being where no chunk was loaded was known to nobody: a transfer left it behind, and a write of the universe file did not have it, against R6.
  Evidence: in 1 of 42 headless runs of the session's step 6 an item thrown 70 ticks after a teleport, on an overloaded computer at three times the speed, was not moved with its region and never arrived. Minecraft takes such an entity in and tells no one, so `Things.hidden`, which learns of things from their leaving, did not get it. `thingsMadeWhereNoChunkIsLoadedAreKept` failed before the mend. After it, no item was lost in 28 finished runs, 26 of them under load, in one of which an item was thrown where no chunk was loaded.

- Observation: no test covered such a thing in the file before its chunk loads, or after its region has ended.
  Evidence: the verifier asked about both (suite v6). C6's code already did it: `Things.live` and `Things.leaveAll` go through `hidden` too. Now `thingsMadeWhereNoChunkIsLoadedOutliveTheirRegion` reads the written file at once, before and after the region's end and in the parking area, and every case of `restarts.py` has such things: made as the region ends, in the last tick before a stop, and just before what is interrupted. With `Things.added` taken out, that test and 6 of 6 cases tried fail.

- Observation: the region of the session's step 6 is centred on either craft.
  Evidence: of two equal regions the older stays (R2), and which is older depends on whose chunks load first. Centred on craft B the same places of the players give a recentring by 71.25 m at once and none later, which looked like a fault in 4 runs. The step now goes by the craft that the region is centred on.

- Observation: in one of eight game test runs `craftMeetAndPart` saw two craft share a region at a gap of 104.2 m instead of 105 to 112.
  Evidence: a merge waits for chunks, which load in real time, and the test gave a tick 10 ms where a real server has 50, so the craft came closer meanwhile. The test's waits now give 50 ms while a transfer waits for chunks (`RegionManager.isWaitingForChunks`, which only tests use). The limits of the test are as they were.

- Observation: `restarts.py` and `restart-check.sh` must not run at the same time.
  Evidence: 10 of 60 restart cases gave no result in a run that overlapped. `restart-check.sh` starts a server with `-PsmokeStop`, which for a moment puts "stop after the start" into the arguments of the run that both use; the servers of those cases stopped as soon as they were up.

- Observation: at a recentring the craft is also drawn about 0.27 m further on at 1.33 m/s, within three ticks, while the server sees nothing move.
  Evidence: the rest of the 0.64 m in the same recording. Craft are drawn by blending server positions, some 0.15 s behind, and the lag in metres changes with the speed in the region. It is the limit the spec accepts until REND-06.


- Observation: a shulker's velocity state changes with its region's origin (CR-2).
  Evidence: `aShulkerMovesAtMostHalfABlockInATransfer` logs, over three recentrings, position changes of at most 0.30 blocks along an axis and velocity changes of 4.0, 12.0 and 8.0 m/s, each the change of the origin's velocity. `Shulker.getDeltaMovement` returns zero and `setDeltaMovement` does nothing; in Minecraft 1.21.1 no other entity class overrides either.

- Observation: a mob's small velocity is lost after a transfer (CR-2, second case).
  Evidence: a temporary variant of the same test with a `NoAI` cow at rest in the region and a recentring that changed the origin's velocity by 0.040 m/s: the cow's velocity state was off by 5e-7 m/s in the tick of the transfer and by 0.040 m/s from the next tick on. `LivingEntity.aiStep` zeroes velocity components under 0.003 blocks a tick (0.06 m/s), and SPACE-02 R3 allows that. The test was not kept.

- Observation: `LivingEntityMixin` keeps a mob's small velocity by changing the constant in `aiStep`.
  Evidence: `aMobKeepsASmallVelocityAfterATransfer`, a change of the origin's velocity of 0.0401 m/s: without the mixin the cow's velocity changed by 0.0401 m/s, against R4's 0.01. The constant 0.003 occurs three times in `aiStep`, in the three comparisons and nowhere else; the mixin requires exactly three.

- Observation: a left shulker gets back neither its velocity nor, in general, its exact place (CR-2).
  Evidence: by reading at first; since milestone 8 `aShulkerMovesAtMostHalfABlockInATransfer` also leaves a shulker in a craft's cabin and finds it within half a block of its place, with its region's origin's velocity. `Things.add` gives a returning thing its velocity with `setDeltaMovement`, which does nothing for a shulker, and places it with `moveTo`, which ends in `Shulker.setPos`, the block grid. A player riding a shulker: `ServerPlayer.getKnownMovement` and `Floater.findVelocity` both take the vehicle's velocity, which is zero.

- Observation: `eightCraftMoveWithinATick` can fail when many servers run at once.
  Evidence: 147 ms, against 100, in one of four game test runs side by side with three sessions; the other three took 56 to 64 ms at the same time. Alone it took 54 and 55 ms. That load was the cause is inferred. Run it alone to judge it.

- Observation: at 300 ms of late ticks keeping pace is just inside R5's limit.
  Evidence: `PaceTest`, a change of the origin's velocity of 1.33 m/s: 0.133 m for 5 ticks late and 0.1998 m for 6, against 0.2 m.

- Observation: an item frame that hangs on nothing is moved by a recentring (CR-3).
  Evidence: report R006, F6: 0.879 m and 0.820 m for an item frame and a glow item frame with `Fixed:1b`, 0.000 m for an armour stand beside them. `BlockAttachedEntity.setPos` keeps only the block of a place.

- Observation: `Cell.anchor()` is the middle of a block, 0.71 blocks from the cell's centre, not the centre. Milestone 9 chose anchors within half a block of it along each axis, so up to 1.5 blocks from the centre.
  Evidence: report R007, F7: 1.483 blocks after a recentring. The unit test and the game test measured from `Cell.anchor()` and along each axis, so both passed.

- Observation: a whole-block shift and a plain `setPos` are not enough for a painting with an even width or height.
  Evidence: by reading Minecraft 1.21.1, not measured. `Painting.calculateBoundingBox` puts such a painting's position half a block off its block's centre along that side, so on a block boundary. `BlockAttachedEntity.setPos` takes the block that the position is in as the painting's block, which may then be the neighbour, and moves the painting by a further block each time. The client's copy does the same in `ClientShift.move`.

- Observation: without the chosen anchor, and without moving block-attached entities by their block, `whatTheBlockGridHoldsKeepsItsPlace` fails.
  Evidence: each taken out once. With the anchor at the cell's centre the fixed item frame, the painting and the lone shulker moved by 0.44 m along x and 0.32 m along z at a recentring. With `setPos` given the shifted position the 2 by 2 painting, and only it, moved by 1.00 m along z.

- Observation: a painting with an even side would also have drifted on the client.
  Evidence: by reading. `Painting.lerpTo` and `moveTo` end in `setPos`, so `ClientShift`'s blend towards the shifted position would have taken the neighbouring block. The server's own packets carry the block's corner (`Painting.trackingPosition`) and are safe. Client code; no test here runs it.

- Observation: without the constant it looks for, the optional mixin lets the server start and warns once.
  Evidence: a run with the constant made 0.0031: the warning of `SlowDrift` in the log, and only `aMobKeepsASmallVelocityAfterATransfer` failed, by 0.0401 m/s.

- Observation: a command that takes a player on a shulker into a new region did not keep their offset from the craft.
  Evidence: `aCommandTakesAShulkerRiderAtTheSameOffset` before its mend: 0.20 m off along y. That path has no source region, so no anchor was chosen for it; found by going through every way into a new region. The anchor is now chosen from the frame that the command takes the players in. Moving to the parking area cannot keep it, as R8 fixes the craft's height there and nothing there has a state.
- Observation: every transfer told clients of everything that moves one tick too early (requester's session on C10, steps 3 and 6).
  Evidence: a flying item leapt 0.3 m on at the recentring and back at Minecraft's next message, and a craft at 33 m/s about 1.3 m; both are about what they move in a tick. Minecraft's tracker looks before entities move in a tick (`ServerLevel.tick`), and a transfer runs after it (`ServerTickEvent.Post`), where `RegionChunks.show` called `sendChanges`. On C10 `clientsAreToldOfEvenMotionThroughATransfer` finds a craft at 3 m/s told 0.150 m off its course.

- Observation: a rider was shown to a client before their craft (the same session, step 1; the one of 2026-12-24 has it too).
  Evidence: PlayerB hung still for 2 s at 80 m, then slid 4 m into the seat. `ChunkMap.TrackedEntity.updatePlayer` decides for each entity by its own distance, the seat is 4 m from the craft's centre, and nothing is sent of a rider's movement. Craft that move in Minecraft came with this node, and so did the fault. `craftMeetAndPart` now finds it on C10, at 83 m.

- Observation: this node costs a client about 210 MB more at render distance 32 and 50 MB at 12.
  Evidence: the session's steps 9 and 10, both windows: 594 to 602 MB against 389 and 394, 359 to 366 against 310 and 313; a run of only these steps gave the same. It comes with the step to 32 chunks and then stays level. The cause is inferred, not measured: the dimension is 1,024 blocks tall and was 384 (R3), so a client has 270,400 render sections at 32 chunks instead of 101,400, and the difference fits 1.2 KB for each. Frame rates varied from 260 to 520 between runs of the same build, so they show no difference either way.


## Change requests

CR-1 (approved, in the spec): what a transfer does not keep exactly.

### CR-2 (approved): a shulker has no velocity

The record, with the wording, is in the spec under `## Change requests`, approved with `55282d5`. It was first proposed here (`ddd15d4`) with two cases, and the cause review, `docs/decisions/REGION-04-cause-review.md`, split them. The shulker's velocity is accepted as an exception to R4, and, by the check that the review asked for, to R6 as well. A mob's small velocity gets no exception and is fixed in milestone 8. The first proposal also named experience orbs; `ExperienceOrb` has no such cut-off, so they need nothing.


### CR-3 (approved): things that Minecraft fixes to a block

Proposed in report R006 and narrowed by the cause review, `docs/decisions/REGION-04-cause-review.md`, "Extension". The record, with the wording, is in the spec under `## Change requests`, approved with `9fc8689`. Where the spec's wording differs from the review's: the exception also covers a transfer into a structure's region that begins just then, whose anchor is the structure's and so as fixed as that of a region already there; and the shulker's velocity sentence names its riders, as CR-2's did.


## Decision Log


- Decision: the universe file owns every thing in the space dimension, wherever it is; the chunk files there hold blocks only. This replaces REGION-03 §3, "Contents are the exception".
  Rationale: Minecraft's own saving loses things that jump (case `chunks`), and REGION-03's repair, writing both ends in order, needs two forced chunk writes per jump and a filter for duplicates, while a thrusting craft can jump every 2.6 s. One file is one moment, so no journal is needed. The first draft left things at structures and in the parking area to the chunk files. That created a border that things cross in both directions all the time, with a hand-over at each crossing; reviewing it showed two ways to lose or double a thing. With one owner for the whole dimension there is no border inside it.
  Date/Author: 2026-12-23, planner.

- Decision: keep one file for things, after comparing with other mods, and split it only if it is measured to be too slow.
  Rationale: read in their public source on 2026-12-23, not run. Create's trains, the nearest case, do the same: `CarriageContraptionEntity.shouldBeSaved` returns false, and `Carriage` writes the carriage and its non-player passengers into the one saved-data file of all railways. Sable (Create Aeronautics) and Valkyrien Skies keep a ship's blocks in a fixed place and draw them elsewhere; loose entities are left to Minecraft's own saving. That works because their entities do not jump between distant places, which ours do. Sable stores ships in files by location, which scales better, but a thing that passes from one file to another needs the hand-over that this plan has just removed. Valkyrien Skies calls its single file of all ships temporary and very inefficient, so the cost is to be watched: milestone 7 measures a write with 10,000 and 100,000 things. If 100,000 cost more than 10 ms on the server thread, or the write takes longer than 2 s, record it and propose a split by structure as a change request. That is a change of the file's format only; no rule in the spec about things depends on there being one file except R10.
  Date/Author: 2026-12-23, planner.

- Decision: things that earlier builds left in chunks are taken over once, in one direction. The universe file is always written before any entity chunk is written without a thing that the file on disk does not hold yet, and `Taken` names the UUIDs of which a chunk may still have a copy, which is refused when it loads. A UUID leaves `Taken` when that chunk has been written without it.
  Rationale: cases `adopt`, `adopt-stale` and `adopt-unwritten` give exactly one of each thing; `adopt-chunk-first`, the same without the order, loses all three.
  Date/Author: 2026-12-23, planner.

- Decision: a region is never saved; a structure has the lasting ID. A region has at most one structure.
  Rationale: with things in the universe file, blocks are the only reason for a region to outlast its players. REGION-03 §5 saved the region because its contents lived in its chunks.
  Date/Author: 2026-12-23, planner.

- Decision: when a structure begins, the universe file is written at once in the background, and no chunk of the space dimension is written until that has finished.
  Rationale: case `block`. What protects the block is the order, not the moment. The first draft wrote the file on the server thread, which would cost 60 ms or more in a world with 10,000 things. Waiting is needed only if the chunk comes first.
  Date/Author: 2026-12-23, planner.

- Decision: players and things inside a craft's hull or at a structure are saved by their place there, not by an orbit of their own. Everything else gets its own orbit, however near. At a structure means within 5 m of the box of its blocks in some chunk.
  Rationale: `LeftBeside.java`. A builder who logs out on their platform would otherwise return kilometres from it. In the open, their real motion applies.
  The first draft used 32 m from the structure's box. At the requester's review it became 5 m: whoever stands on, is inside or holds a structure moves with it, and whoever floats apart does not. The boxes per chunk keep the empty middle of a large structure from counting. The 32 m of keeping pace stays: it is about controls while playing, not about where something is saved.
  Date/Author: 2026-12-23, planner.

- Decision: keep a floating player's own velocity relative to what they keep pace with, instead of braking towards its velocity.
  Rationale: `keep_pace.py`.
  Date/Author: 2026-12-23, planner.

- Decision: `/spacemod craft seat` works for an orbiting craft that is not loaded.
  Rationale: an orbiting craft without a player has no Minecraft position any more, so without this an operator could never reach one again.
  Date/Author: 2026-12-23, planner.

- Decision: when a state cannot be computed, players go unharmed to the entry point and nothing is deleted.
  Rationale: REGION-03 §4 leaves it to this node and forbids deletion.
  Date/Author: 2026-12-23, planner.

- Decision: a craft's place is either a dimension with a position, or an orbit, in the class and in the file. A dimension this build does not know is refused as a later build's file, not as damage.
  Rationale: RMAP-5 §8 asks for it, and `Format` changes here anyway. Accepting unknown dimensions and carrying the craft along was rejected: it would need rules for commands and players aboard that nothing here can test. Refusing leaves both files as they were. A craft flying in a surface dimension will also need its velocity saved; that is an additional key for WORLD-04 or CRAFT-05, which PERSIST-01 R9 lets readers ignore, so it needs no new `Format` either.
  Date/Author: 2026-12-23, planner.

- Decision: the transfer takes a destination that names its level, and refuses one that is not the members' own.
  Rationale: RMAP-5 §8. What WORLD-04 can reuse is deciding, asking for chunks, waiting, doing it in one tick and changing the record. The steps that make a jump unseen cannot carry over: on a change of dimension Minecraft gives the client a new world and makes a new entity, and `CraftEntity.changeDimension` refuses it for a craft (PERSIST-01 R2). Pretending otherwise with an untested branch would be worse than a refusal.
  Date/Author: 2026-12-23, planner.

- Decision: the recentring interval and its two distances are one value held by each region, with the defaults 2 s, 64 and 32 blocks. Only the interval can be set from outside, by a system property for tests.
  Rationale: RMAP-5 §8 asks for the interval. The evidence above shows that an entry may need the distances too, and keeping the three together costs nothing. No player setting: nobody has a reason to change it before entries exist. REGION-03 §10 lists all three as changeable without harm to saves.
  Date/Author: 2026-12-23, planner.

- Decision: storing a picture of a structure's blocks for REND-13 is left to DEPLOY-01.
  Rationale: REGION-03 §11 allows either node. Nothing here would use or test it.
  Date/Author: 2026-12-23, planner.

- Decision: alternatives rejected. A saved registry with a journal: nothing is left to journal. Never moving contents (REGION-03's fallback): one dropped item would pin a region and stop recentring. Waiting for chunks on the server thread: freezes everyone. An origin that follows a member, or turning axes: rejected by REGION-03, and no new evidence for them.
  Rationale: as stated.
  Date/Author: 2026-12-23, planner.

- Decision: whether a gap stays within the merge distance for 20 s is looked at once a second instead of with `core`'s `EventSearch.crossings`.
  Rationale: `EventSearch` handles distances between centres about one body; boxes and different bodies are needed too. Between two looks the distance leaves the straight line by less than 0.25 m, and the spec excludes tests within 1 m.
  Date/Author: 2026-12-23, implementer.

- Decision: milestones 2 to 6 were built together on the server's side.
  Rationale: `Format` 2 has no craft position in orbit, so nothing works between milestone 2 and the regions; places and things use the same transfer.
  Date/Author: 2026-12-23, implementer.

- Decision: all craft of a file are looked through for a later build's `Dimension` before anything else in it is judged.
  Rationale: R10 has the server refuse such a file whatever else is in it; judging craft one by one would have called a file damaged for an earlier craft and gone back to the previous copy.
  Date/Author: 2026-12-23, implementer.

- Decision: chunks are loaded up to 2 s ahead of a craft with riders.
  Rationale: the first observation above. They are kept no longer than R13 allows.
  Date/Author: 2026-12-23, implementer.

- Decision: a floating player's pace is the difference between the companion's mapped positions at two readings of the display clock, both in the present region frame.
  Rationale: a transfer or a change of companion then changes only what the player is braked towards, never their velocity (`PaceTest`). The server's copy of a floating player's movement follows their real motion, so that knockback and the like start from it.
  Date/Author: 2026-12-23, implementer.

- Decision: chunk files of entities in the space dimension are written only after a started write of the universe file has ended, while things taken over from chunks may still be in them.
  Rationale: a write that has started may not have finished when the chunk is written; a kill between the two lost the thing.
  Date/Author: 2026-12-23, implementer.

- Decision: of two craft ordered into orbit one after the other near the same players, the players go with the first. The second gets its entity again when someone is near it.
  Rationale: R8 takes along whoever is within 128 blocks, and they are gone by the second command.
  Date/Author: 2026-12-23, implementer.

- Decision: left groups of more than 100 things are looked at every tenth tick.
  Rationale: a store of thousands of things at a station would be gone through in every tick, also while nobody is there. R6 allows 20 ticks.
  Date/Author: 2026-12-24, implementer.

- Decision: Minecraft's fault in unloading chunks is fixed here, for every dimension, by ending a task whose chunk is no longer to be unloaded.
  Rationale: R11 rests on stops that finish. Such a task would do nothing when its turn came, so nothing else changes. Waiting before the stop, or limiting the time of `processUnloads`, would leave the lost ticks and the hang of other dimensions.
  Date/Author: 2026-12-24, implementer.

- Decision: game tests that wait for chunks do so at the pace of a real server, and give the chunks that time also when the test server is behind its clock (`TestClient.awaitRealTick`, `Orbiters.slowlyUntil`). A test's second place comes from `Scene.elsewhere`, which no other scene reaches.
  Rationale: a limit in ticks says nothing about time on a server that runs 1200 of them in 0.4 s. No limit was raised; the wait for the seat now ends after the 100 ticks it may take, instead of 20,000, and says whether the craft is gone.
  Date/Author: 2026-12-24, implementer.

- Decision: a transfer tells Minecraft's connection where the player, or the vehicle they drive, is now (`Transfer.move`), and moves each entity once whoever names it.
  Rationale: the cause of the slide in step 4, and of the boat that went twice.
  Limit: a vehicle has no teleport that its client confirms. Packets it sent before it heard of the transfer are refused, and it is put back by what it moved in the meantime, a few hundredths of a metre at the speeds of a merge.
  Date/Author: 2026-12-24, implementer.

- Decision: a client scales the change of a frame's velocity to the length of its last step (`Pace.change`), and a transfer's one message carries the new frame with the velocities (`ShiftMessage.region`).
  Rationale: the first mends the second observation above. The second closes a gap: `RegionMessage` followed the chunks, and a client tick between the two would brake the player towards the old frame, 0.06 m for each tick at 1.33 m/s. `RegionMessage` stays for everything that is no transfer.
  Limit: if the server's ticks come late just before a transfer, the client is less far behind than usual when it is moved, and that stays as an offset: up to 0.07 m at 1.33 m/s for 200 ms, 0.2 m for 300 ms, and in proportion to the change of the frame's velocity. It is not corrected, as the server's idea of the player's state, which R4 is about, is right.
  Date/Author: 2026-12-24, implementer.

- Decision: Minecraft's section manager tells of every entity it has taken in, and one that nobody is shown goes into `Things.hidden`, as one that flew to where no chunk is loaded does (`PersistentEntitySectionManagerMixin`, `Things.added`).
  Rationale: the event for a joining entity comes before it is taken in, and another listener or a second entity with the same ID can still stop it; noting it there could double it. From `hidden` on it is the way that things in unloaded chunks already took: a left group in the next tick, back when the chunks are loaded.
  Date/Author: 2026-12-24, implementer.

- Decision: a left thing that Minecraft takes in without showing it, because its chunk is just going or coming, is taken out again and stays left (`Things.add`).
  Rationale: found by reading, for the case above. It would be in `hidden` and in its left group at once, and so twice in the file until its chunk loads, where the second is dropped. The moment is too short for a test to hit.
  Date/Author: 2026-12-25, implementer.

- Decision: what becomes of awkward company in a transfer was gone through on the requester's request, and is tested together in `awkwardCompanyKeepsItsStateThroughEveryTransfer`: a merge, recentrings, the beginning of a structure and a split, with a boat with two players, a boat with one, a mob on a lead held by a floating player, a flying item, an ender pearl with its owner, a craft with nobody and a player on the death screen.
  Known and left: a shulker that hangs on nothing is put on the block grid by Minecraft wherever it is moved. What Minecraft notes as a fixed place inside an entity (a bee's hive, the target of an eye of ender) is not moved with it. (A structure begun after the movement of a tick also offset things, until report R009; see the decision of 2026-12-27.) A spectator looking through another entity was only gone through by reading.
  Date/Author: 2026-12-24, implementer.

- Decision: CORE-14 is taken over by leaving out every move of an anchor (`Universe.advanceAnchors`, `ClientRegion.advanceTo`, the region origins in `RegionManager.tick`). Nothing replaces them.
  Rationale: a `CoastingOrbit` now computes any instant from its saved state. The clock limit of 2^62 µs needs no change: region code holds times as `long`, and adds at most 20 s to one. It was checked by reading and by unit tests of the rule and of keeping pace at the limit; no server was run with regions at the limit.
  Date/Author: 2026-12-25, implementer.

- Decision: that a thrown item does not get its thrower's velocity stays as it is in this node.
  Rationale: SPACE-02 R6 asks for it ("The player's own movement is not added"), and it is a contract document. Since craft move in their region, an item thrown from a craft at 10 m/s stays behind, and throws just before and after a merge differ by the closing speed. The requester wants it changed. The place for it is a new node, by now SPACE-06 in the roadmap, whose spec supersedes that sentence, and R7's start speed in the same way. Proposed wording: "In space, a thrown, shot or released thing starts with the velocity of what it comes from, and its own on top. For a player that is the velocity of the craft they sit in, else their own as the server knows it; for a block, that of the structure; for a mob, its own. A thing thrown just before a transfer and one thrown just after it have the same state to within 1 cm/s."
  Date/Author: 2026-12-24, implementer.

- Decision: CR-2 asks for an exception for the shulker only, in R4 and R6. A mob's small velocity is kept by a mixin instead.
  Rationale: the cause review's items 1 and 2. R6 is included because the review asked for that note to be checked and, if it held, decided now; it holds by reading Minecraft's `Shulker` and `Things.add`.
  Limit: the mixin leaves Minecraft's cut-off in place for mobs on ground or in fluid and for types on SPACE-02's list of entities to leave alone (empty by default). The review counts this as within SPACE-02 R3; R4 has no words for it, so a transfer that left such a mob with a component under 0.06 m/s would still lose it. No such case was measured.
  Date/Author: 2026-12-25, planner.

- Decision: at a recentring, and for the new region of a split, the anchor is chosen within half a block of the cell's centre along each axis so that everything moves by a whole number of blocks.
  Rationale: the cause review's extension, CR-3. It keeps what Minecraft holds on the block grid in place at the transfers that repeat, needs no mixin and no other requirement changes, and also serves other mods' entities of this kind. It was not tried.
  Date/Author: 2026-12-26, planner.

- Decision: the slow-mob mixin no longer requires its three uses of the constant; if it changes none, the server runs and logs a warning once.
  Rationale: the cause review asks the planner to consider it. Another mod that replaces the constant or `aiStep` would otherwise stop the game at startup, over a loss of less than 0.06 m/s, in a mod meant to run beside others. The game test `aMobKeepsASmallVelocityAfterATransfer` still fails here if the mixin stops applying.
  Date/Author: 2026-12-26, planner.


- Decision: the half block of the chosen anchor, and the 1 block of the displaced check, are measured from `Cell.centre()`, the point (i × 100,000, 128, j × 100,000). `Cell.anchor()` stays the anchor of a region that nothing comes into and the place by which the cell's chunk is asked for.
  Rationale: R1's 1 block is a distance, and half a block along each axis from the centre is at most 0.87. The centre is on a chunk boundary, so a chosen anchor may lie in the chunk beside the centre's; nothing asks for or checks a chunk by a chosen anchor.
  Date/Author: 2026-12-26, implementer.

- Decision: the check that recentring is due from the cell's centre too is made only while the anchor is more than 1 block from it.
  Rationale: that check is for a region whose structure has ended, whose anchor can be anywhere in the cell. An anchor chosen beside the centre would otherwise make it recentre at up to half a block less than R3's distances from the anchor.
  Date/Author: 2026-12-26, implementer.

- Decision: a new region's chunk is asked for and found free at the cell's centre; only then is the anchor chosen, from the source region's frame of that tick.
  Rationale: R1 speaks of the chunk of the centre, and the anchor differs by up to half a block from one tick of waiting to the next.
  Date/Author: 2026-12-26, implementer.

- Decision: the warning of the optional mixin and its two flags are in `spacemod/space/SlowDrift.java`, not in the mixin.
  Rationale: plain static state is simpler there, and the class explains what the warning means.
  Date/Author: 2026-12-26, implementer.

- Decision: a transfer sends no news of movement. It moves the place that Minecraft's tracker last saw (`Told`, `ServerEntityMixin`), `ShiftMessage` carries that place, and the tracker goes on from it in the next tick.
  Rationale: a transfer changes what places are measured from, and clients already move everything by the shift. Sending the place of the tick before would have mended the leap too, but left two sources for one place. Leaving the place that was last sent would have been wrong for a client that starts to see an item, which can be 20 ticks old. Clients without the mod's channel, which only tests have, get Minecraft's own packets for the same place. The message now also goes to players who see something moved without being moved themselves, as what follows would otherwise be relative to a place they do not know.
  Date/Author: 2026-12-26, implementer.

- Decision: whoever is aboard a craft is shown to a client and hidden from it with the craft, by the craft's distance (`TrackedEntityMixin`). Only for craft: other vehicles are Minecraft's, and their riders sit within a block or so.
  Date/Author: 2026-12-26, implementer.


- Decision: a structure begins at the time that places in space are of, which after the space dimension has ticked is one tick ahead of the clock (`RegionManager.timeOfPlaces`, set by `LevelTickEvent.Post`). Everything else that changes a frame runs in `RegionManager.tick`, after the clock has moved.
  Rationale: a block can appear at any moment (console, commands from other dimensions, another mod), and with the clock's time everything near moved by one tick of the change of velocity (R009, F8). Putting the start off to the end of the tick would also serve, but the structure must be there in the same tick (R7), and an autosave within that tick could write the block with no record of the structure. The orbit this stores is up to one tick ahead of the clock, which the file already allows. Left: a first block placed by an entity while the entities of space are being ticked would leave those ticked before it one tick off; in vanilla nothing can, as a region without a structure has no block to place against.
  Date/Author: 2026-12-27, implementer.

- Observation on process: a fault against a requirement was listed as a limitation from C8 on. A candidate's limitations have no force against the contract (R009): what misses a requirement is mended or becomes a change request.

## Outcomes & Retrospective


The purpose is met as far as can be shown without a game window. Craft that meet share a region at their true distance and speed and part again, with riders, floating players and things; blocks placed in orbit stay there; and a server killed at every kind and step of a transfer, and at other moments, came back with everything there once.

How it appears on a screen was looked at in the requester's session, steps 1 to 8. It showed what no test had: a floating player slid 0.37 m at a recentring, as Minecraft refused their movement after every transfer. That is mended and tested in C6. The session on C10 confirmed it and showed two more, a leap of one tick at every transfer and riders without their craft, mended in C11. The second was in the recordings of the first session already, as entries that nobody followed up. Frame rate and memory were measured then as well.

Lessons. Saving every loose entity in one file removed a whole class of faults that the first design had to repair one by one, and cost little. A spike with real kills before the design was worth more than any review of it. Most of the time in milestone 7 went into tests that raced each other or the chunk loader; the next node that tests movement should start from `TestClient` and `Orbiters` and give chunks real time from the beginning. A test client must go through the server's own checks of what clients send, and each part of a mend should be taken out once to see a test fail.


## Context and Orientation


The repository has two Gradle projects. `core` holds orbital mathematics and knows nothing of Minecraft; it is not changed here. `mod` is the NeoForge mod (Minecraft 1.21.1, NeoForge 21.1.268, Java 21), under `mod/src/main/java/spacemod/`, abbreviated `spacemod/` below.

A region is a patch of the dimension `spacemod:space` standing for a moving patch of real space. It has an anchor, a Minecraft position, and an origin, a coasting orbit. Something at astronomical position `r` appears at the anchor plus `r` minus the origin's position, with axes renamed by a fixed rule. `core`'s `spacemod/frames/RegionFrame.java` does this mapping for one instant and `BodyFrames.convert` changes the central body. A cell is a 100,000-block square of the dimension; each region has its own, and the centre cell is the parking area, where coordinates are plain Minecraft. A floating player is one not in a craft seat. A thing is any entity but a craft or player. A transfer is any change of region, anchor or origin.

`spacemod/universe/Universe.java` holds the clock and one `CraftRecord` per craft, and `UniverseFile.java` reads and writes them as `<world>/data/spacemod_universe.dat`. `Universe.flush(server)` writes the file at once. `spacemod/coast/CoastingOrbit.java` is a craft's orbit. `spacemod/craft/CraftEntity.java` is the Minecraft entity of a craft; `CraftPresence.java` creates it when the chunk at the record's position is ready and seats returning players. `CraftEvents.java` decides what ends a player's being aboard. `OrbitCommands.java` and `CraftCommands.java` hold the commands. `spacemod/clock/ClockTicks.java` runs after each server tick: clock, `RegionManager.tick` (which calls `CraftPresence.tick`), then `ClockSync.send`. On the client, `spacemod/client/SkyState.java` picks the craft the sky is drawn from, through `spacemod/sky/CraftAssociation.java`.

`prototypes/REGION-02/src/main/java/region02/` contains a working coordinated jump to take over: `Transfer.java` and `Chunks.java` (server), `client/ClientShift.java` (client), `net/Payloads.java`, `math/Slots.java`, and `restart/FakePlayers.java` for tests with players that answer chunk packets. It waits for chunks on the server thread; the product must not. `prototypes/REGION-04/` shows how to keep entities out of chunk files.

Facts about Minecraft that the design rests on: an entity is tracked for a player by horizontal distance only; a removal packet is sent when the tracker looks at a player whose view has not caught up, so views must be updated before any tracker looks; `EntityStorage.storeEntities` is the one place where entities are written to chunks; `LevelChunk.setBlockState` is the one place where a block changes; `Entity.checkBelowWorld` harms what is 64 blocks below the world; a vehicle with a player on it is saved with the player's data, not the chunk's.


## Plan of Work


Milestone 1 puts the rule into plain Java. Create the package `spacemod/region/` with `Members` (a member's ID, state, bounding radius or box, and whether it is a connected player or structure), `RegionRule` (gap, merge and split distances from the view distance, the 20 s look-ahead, linked groups, who stays, the nearer structure by 16 m) and `Cells` (rings of cells, from `Slots.java`). None of these imports a Minecraft class. For the look-ahead, coast both states and use `EventSearch.crossings`. Add `Recentring`, a record of the interval in ticks and the two distances, with the defaults 40, 64 and 32, and the decision made from it. Unit tests cover the spec's R2 cases, including pairs at constant distance on a polar orbit, which must never change region, and members about different bodies. At the end `./gradlew :mod:test` passes with them and nothing in the game has changed.

Milestone 2 extends the file. Give `CraftRecord` a `Location` in place of its bare position and orbit: a sealed interface with `InDimension` (a dimension ID and a position) and `Orbiting` (a `CoastingOrbit`), so that a craft cannot have both or neither. Write and read it as R10 says. `UniverseFile.Invalid` already carries a flag for a file of a later build; set it for a well-formed `Dimension` other than `spacemod:space` in a `Format` 2 file. Then add `StructureRecord`, `Place` (an orbit, or a craft or structure and an offset) and `LeftGroup` to `spacemod/universe/`, hold them in `Universe`, and write `Format` 2 as R10 lays down. Read `Format` 1 by the present code path, then drop the position of each orbiting craft. A craft of a still older build, saved in a chunk with an orbit, still gets its record when that chunk loads (`CraftPresence.onJoin`); its entity must stay until the file holds it, as now, and only then leave for its region or the record. Keep the strict validation and add each new invalid case to a table-driven test. An entity compound is copied, never interpreted. The game test `universeFileIsReadStrictly` uses 2 as the later format and must use 3.

Milestone 3 makes regions live. `RegionManager.tick` replaces the position part of `CraftPresence.tick`, called at the same point, after the clock. Each tick it computes the states of all members, then does in order: splits, merges and joins, reclaiming, allocation, recentring, taking regions by ID. A transfer is given a `Destination`: a `ServerLevel` and the frame in it. All chunk requests, readiness checks and entity moves use that level; neither `Transfer` nor `RegionChunks` looks up the space dimension itself. If it is not the level the members are in, `Transfer` refuses before asking for a chunk, which a unit or game test shows. Each region holds its own `Recentring`, read at every decision. A decided transfer first asks for its destination's chunks with a ticket and is dropped and decided again next tick until they run entities; this also covers a member that logs out meanwhile. When they are ready, `Transfer` does everything in one tick: send each affected client the shift; move craft, riders and the rest; bring all affected views up to date and send the chunks around each arrival; only then let the tracker look; then change the membership in memory. The private calls (`ChunkMap.updateChunkTracking`, the player's `chunkSender`) are opened in `META-INF/accesstransformer.cfg` and used only in `RegionChunks`. A craft in a region gets its position from its state each tick; only a craft that is not orbiting has a saved position. `ClientShift` moves everything on the client in one frame, including previous-tick positions. Change the orbit, clear, spawn, seat and record commands (R8, R9) and add `RegionCommands`. Set the dimension type to `min_y` -384 and `height` 1024 and add a mixin that cancels `checkBelowWorld` in space, checking minecarts and hanging entities too. Tests that assert the old behaviour (`anOrbitingCraftStaysPut`, `flightRegionMapping`, `savingAndReloadingAnOrbit`, `anUnloadedCraftKeepsItsRecordAndComesBack`) and any in `FlightControlsGameTests` that expect a burning craft to keep its Minecraft position are rewritten to the superseding requirements, each named in the commit message. At the end two craft with riders merge, split and recentre in game tests with bit-identical states and no removal packet to a rider.

Milestone 4 adds floating players. Their state is computed on the server from their position and `ServerPlayer.getKnownMovement()`. Their place is recorded in the universe file at each write and at logout, choosing hull, structure or orbit as R5 says, and `CraftPresence.bring` is generalised to bring a player to a place. A message to each player gives the region's ID, anchor and origin. The client uses it for the sky, replacing `CraftAssociation`, and for keeping pace: a mixin on player movement subtracts the velocity of the nearest craft or structure within 32 m before Minecraft's braking and its cut-off of small values, and adds it back afterwards. The arithmetic goes in a plain class with unit tests repeating `keep_pace.py`. When the paced object changes, the player's total velocity must not jump.

Milestone 5 adds things. A mixin on `EntityStorage.storeEntities`, modelled on the prototype's `EntityStorageMixin`, keeps every thing in the space dimension out of the chunk's list; craft are already not saved there. `Things` holds one entry per thing, with the entity while it is loaded and its saved compound while it is not. At each write it saves the loaded ones, with velocities relative to their place, and only refers to the compounds of the others. When a chunk unloads, its things join left groups; a left group starts with the mean state of its first things and each thing's `Motion` is stored relative to it, so velocities come back as they were while places in the group stand still. A thing returns when the entities of its chunk are loaded (`areEntitiesLoaded`), as Minecraft's own do; the prototype waited for the chunk to run entities, which would hide item frames between the simulation and the view distance. A passenger stack is one entry. A vehicle with one player on it belongs to that player's data, as in Minecraft, and is left out.

Entities loaded from a chunk exist only in worlds of earlier builds. In `EntityJoinLevelEvent`, one whose UUID is in the file or in `Taken` is refused; any other is taken over, all UUIDs of its stack go into `Taken`, and the file is marked as due. The mixin writes a due file before it lets any entity chunk of the dimension be written. A UUID leaves `Taken` when the write of its chunk without it has completed (the future that `EntityStorage` passes to `reportSaveFailureIfPresent`). Start with this take-over and repeat the prototype's four `adopt` cases against the product.

Milestone 6 adds structures. A mixin at the end of `LevelChunk.setBlockState` reports changes in space. The first block in a region without a structure creates the record, re-anchors the region on the block's centre with the origin set so that no position changes, and starts a write of the universe file in the background. A second mixin, where `ChunkMap` writes a chunk of the space dimension, waits for that write if it has not finished. A box is kept per chunk and recomputed when a chunk loads. When the last block goes, the region is an ordinary one again and things near it need nothing done, because the universe file has them already. The record, with its last box, stays in the file until the emptied chunks have been written, and its cell stays taken; commands no longer list it. A server killed before then finds the structure, sees on loading the chunks that no block is left, and ends it. A region that recentres after its structure has ended goes back to the centre of its cell.

Milestone 7 proves the hard parts. Add the system properties of R13 (`recentreTicks` can come with milestone 3). Write a restart harness from `prototypes/REGION-02/.../restart/` that starts a real server, kills it at each kind and step, starts it again and counts everything. Run the jump tests at view distances 2, 5, 10 and 32, the waiting tests with `holdChunks`, and eight craft with eight players against the 100 ms limit. Measure a write of the universe file with 10,000 and 100,000 things that are not loaded (see the Decision Log for what to do if it is slow). Then review the whole change, update `docs/architecture.md` §5 and §9 where they describe the old behaviour, and commit the candidate.

Milestone 8 keeps a mob's small velocity (CR-2). A region stores a thing's velocity as its Minecraft velocity relative to the region's moving origin, so a transfer can leave a mob with a very small one. `LivingEntity.aiStep` (Minecraft 1.21.1) then sets every component under 0.003 blocks a tick, which is 0.06 m/s, to zero, in three comparisons with that constant. In `spacemod/mixin/LivingEntityMixin.java`, change that constant within `aiStep` so that nothing is zeroed when `Weightlessness.coasts` is true for the entity. That method, in `spacemod/space/Weightlessness.java`, is the test the mod's drag mixins use: in space, not a player, not a listed type, on neither ground nor fluid, not the Ender Dragon or the Wither. Check that all three comparisons are changed and no other. In `spacemod/gametest/RegionGameTests.java` add a test with a mob without AI at rest in a region and a recentring that changes the origin's velocity by about 0.04 m/s; some ticks after the transfer the mob's state must be what it was to within 1 cm/s. It must fail without the mixin. Extend `aShulkerMovesAtMostHalfABlockInATransfer` to the spec's new words: the velocity changes by the origin's change, and a shulker left and brought back is within half a block of its place along each axis and has the origin's velocity. Then run the commands under Concrete Steps, the SPACE-02 game tests among them, and commit `REGION-04: candidate C8`. If the mixin cannot do this, that is new evidence for a change request, not a reason to loosen R4.

Milestone 9 keeps what Minecraft holds on the block grid in place (CR-3). Start by marking CR-3 above as approved. A region maps a state to a Minecraft position as its anchor plus the distance from its origin, so a transfer between two frames moves everything by the same vector. That vector is a whole number of blocks if the new anchor is chosen for it. Take any one point, such as the source region's anchor, map it into a frame made of the cell's centre (`Cell.anchor()`) and the new origin, let `d` be where it lands minus where it was, and use the cell's centre plus `round(d) - d` along each axis as the anchor; `round(d) - d` lies within half a block. Do this in `RegionManager.recentre`, where `Region.recentre` then takes the anchor, and in `RegionManager.transfer` when it makes a new region and has a source region (a split), before the region's frame is used. A region without a source region, and a structure's region, keep their anchors as they are. Look for code that takes a region's anchor to be exactly its cell's centre.

Entities of Minecraft's class `BlockAttachedEntity` (item frames, paintings, leash knots) need one more step in `Transfer.move` and in `spacemod/client/ClientShift.java`. Their `setPos` keeps only the block of a place, and a painting with an even side has its position on a block boundary, so do not give `setPos` the shifted position: give it the centre of the block `getPos()` shifted along each axis by the move rounded to whole blocks. On the client keep such an entity out of the `lerpTo` call too, which ends in `setPos`.

In `spacemod/mixin/LivingEntityMixin.java` give `spacemod$keepSlowDrift` `require = 0`, keeping `allow = 3`, have the handler note that it ran, and log one warning if a coasting mob has finished `aiStep` and it never has.

In `spacemod/gametest/RegionGameTests.java` add tests that a fixed item frame, a painting with even sides and a lone shulker keep their places within 1 cm through a recentring (two in a row, so that a drift would add up) and through a split, and that a player riding a shulker does too. The frame's case must fail without the chosen anchor. Test that the same frame taken by a merge into a region already there is within a block along each axis, and that a left one comes back so. Then run the commands under Concrete Steps and commit `REGION-04: candidate C9`. Its message no longer lists the Ender Dragon as losing a slow velocity: `EnderDragon.aiStep` does not call `LivingEntity.aiStep`, so the cut-off never applies to it. If the chosen anchor cannot do this, that is new evidence for a change request, not a reason to loosen R4.

If a milestone shows a design choice above to be unworkable, prefer REGION-03's stated fallback (`docs/decisions/REGION-03-local-regions.md` §9) and log it here.


## Concrete Steps


Run everything from the root of the node's worktree. After each milestone:

    ./gradlew build
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop

Each must exit 0. Before this work the game test run reported 80 tests complete in about 30 s. The prototypes, which are not part of the build, run with:

    ./gradlew -p prototypes/REGION-04 writeServerLaunch
    python3 prototypes/REGION-04/tools/probe.py --jobs 7 block chunks chunks-both-unload held held-saved held-both-unload held-both-unload-saved
    python3 prototypes/REGION-04/tools/probe.py --jobs 4 adopt adopt-stale adopt-unwritten adopt-chunk-first
    python3 prototypes/REGION-04/tools/probe.py costs costs-things --jobs 1
    python3 prototypes/REGION-04/keep_pace.py

Commit at each milestone with a message that starts `REGION-04:`, and the candidate as `REGION-04: candidate C1`.


## Validation and Acceptance


The spec's acceptance criteria apply; an independent verifier writes its own suite from the spec. The development tests must show at least this. Two craft closing at 2 m/s share a region once the gap is within the merge distance, and `craft record` prints the same state doubles before and after. After a kill at every kind and step of R13, with an item, a cow with a rider and blocks present, the restarted server has each exactly once. A player beside a craft moving at 0.05 m/s who presses nothing is within 0.1 m of their place after 60 s. A block placed by `/setblock` just before a kill has a structure after the restart. A world written by the build on `main` opens with every orbit intact. A mob at rest keeps its state to within 1 cm/s some ticks after a recentring that changes the origin's velocity by 0.04 m/s. A fixed item frame keeps its state to within 1 cm through recentrings and a split.

An agent session cannot open a game window. The candidate's message therefore lists the six requester checks of the spec with exact commands, and says that they were not run.


## Idempotence and Recovery


All steps can be repeated. Tests write only below `build/` and `mod/run/`, which Git ignores. A world opened by the new build is written as `Format` 2 and older builds then refuse it, so copy a world before trying it. Milestones 1 and 2 change nothing a player sees; from milestone 3 on, revert whole milestones rather than parts, because the old tests and the new behaviour exclude each other.


## Artifacts and Notes


The kill cases, from `prototypes/REGION-04/README.md` (things found after the restart):

    chunks                    0 at A, 0 at B     lost
    adopt-chunk-first         0 at A, 0 at B     lost: why the file must be written first
    adopt, adopt-stale        1 each at B
    adopt-unwritten           1 each at A        nothing was written after the take-over
    chunks-both-unload        1 each at B
    held                      1 each at A        place of the last write
    held-saved                1 each at B


## Interfaces and Dependencies


No new dependency. At the end these exist in `spacemod/region/`:

    RegionRule.mergeDistance(int viewDistance), splitDistance(int viewDistance)   // metres
    RegionManager.tick(MinecraftServer server)          // once a tick, after the clock
    Region: id(), anchor(), origin(), frame(long micros), structure()
    Region.recentring()                                 // Recentring(ticks, horizontal, vertical), per region
    Destination(ServerLevel level, RegionFrame frame)
    Transfer.run(members, Destination, ...)             // the only code that moves members
    RegionChunks                                        // the only user of Minecraft's private chunk calls

In `spacemod/universe/`, `Location` is `InDimension(dimension, position)` or `Orbiting(orbit)`.

Later nodes use these seams, and nothing more is built for them now. Moving a craft between a surface and space (WORLD-04) starts from `Location`, `Destination` and the waiting in `Transfer`, and adds the change of dimension itself. An entry (WORLD-05) gives its region a shorter `Recentring`. `Transfer` moves members between any two frames, which docking (ORB-03) needs. Starting a structure takes a position and a velocity, so deployment (DEPLOY-02) can call it without a player placing a block. A region reads only the position and velocity of its origin, so an origin that is not a coast, such as a reboosted station, can be added. Collisions (IMPACT-01) must not ask which region something is in.


Revision note, 2026-12-23: first version, written with the spec and the prototypes.

Revision note, 2026-12-23: reviewed against the spec and the specs it supersedes. Settled which copy of a thing wins, what becomes of a structure's record after its last block, vehicles with a player, and craft of older builds; the hand-over between file and chunks is marked as unproven.

Revision note, 2026-12-23: the 32 m within which things and players stayed with a structure became 5 m, after the requester's review.

Revision note, 2026-12-23: took in the three criteria that RMAP-5 added to this node (place of a craft, destination dimension, recentring interval), as room for later nodes only.

Revision note, 2026-12-23: soundness review. The universe file now owns every thing in the dimension; the hand-over at structures is gone, and with it two ways to lose or double a thing. A structure's first write is ordered before its chunk instead of blocking the server thread.

Revision note, 2026-12-23: compared the saving of things with Create, Sable and Valkyrien Skies; added a measurement at 100,000 things.

Revision note, 2026-12-25: CR-2 narrowed as the cause review recommends and extended to R6; milestone 8 added for the mob's small velocity, which gets no exception.

Revision note, 2026-12-25: CR-2 approved; milestone 8 done, with its evidence.

Revision note, 2026-12-26: CR-3 written into the spec from the extended cause review; milestone 9 added, with the anchor choice, the handling of block-attached entities and the optional mixin.

Revision note, 2026-12-26: CR-3 approved; milestone 9 done, with its evidence.


Revision note, 2026-12-26: report R007's F7 fixed; the chosen anchor is measured from the cell's true centre.
