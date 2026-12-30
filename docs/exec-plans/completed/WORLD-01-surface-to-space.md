# Prototype a craft that crosses between the Overworld and space with its riders

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node WORLD-01 (`docs/roadmap.md`), a `research` node at verification level `review`. The binding requirements are in `docs/tasks/WORLD-01-surface-to-space.md`, cited here as R1 to R9. That file, with its contract document `docs/decisions/CORE-02-coordinate-time-identity.md`, wins over this one. The implementer edits neither. A requirement that proves wrong or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and the work that depends on it stops until the requester decides.

Contract revision: `61e84961b11cdaa80eb2fc67478b7b61996182ef`, by `git log -1 --format=%H main -- docs/tasks/WORLD-01-surface-to-space.md docs/decisions/CORE-02-coordinate-time-identity.md`. Name it in every candidate message.


## Purpose / Big Picture

In this mod a player will launch from the Overworld, reach orbit and land again. The Overworld and space are two Minecraft dimensions, so at some height the craft and everyone in it must be moved from one to the other. The plan of record says: at about 3 km. Minecraft was not made for this. Its client throws its whole world away, stops drawing, and shows a loading screen.

After this work the requester can start one script, sit in a craft next to a second player's, rise at up to 250 m/s, go from the blue sky to the black one, coast over the top and come back down above the terrain. They will have seen the crossing done three ways and rated each. A report, `docs/decisions/WORLD-01-surface-to-space.md`, says how long the cut is, how to hide it, what others see, whether anyone can be lost, and which heights and speeds work. The code in `prototypes/WORLD-01/` is evidence, not product.


## Progress

- [x] (2026-12-27) Planning: sources read, spike of the server's half run (`prototypes/WORLD-01/planning/`), task spec and this plan written.
- [x] (2026-12-27) Contract revision recorded: `61e84961b11cdaa80eb2fc67478b7b61996182ef`.
- [x] (2026-12-27) Milestone 1: the build, on pinned product sources. The product's GameTests pass in it.
- [x] (2026-12-27) Milestone 2: the arithmetic of the crossing.
- [x] (2026-12-27) Milestone 3: the crossing on the server, with simulated players. `tools/scenarios.py`: 15 of 15 as they must be, one of which has to fail. `tools/gametests.py`: 84 tests, none failed.
- [x] (2026-12-27) Milestone 4: disconnects, stops and kills. `tools/restarts.py`: 18 of 18, and 4 of 4 servers stopped in flight over new terrain ended.
- [x] (2026-12-28) Milestone 5: how fast terrain keeps up. `results/terrain.md`, three runs on mains power.
- [x] (2026-12-29) Milestone 6: the client: three ways of hiding the cut, and the recorder. Drawn in the requester's session.
- [x] (2026-12-29) Milestone 7: the session. (2026-12-29: first session, steps 1 to 15 flown by the requester; second, 15 to 22 and 26. The surface's sky in space, riders always drawn and craft seen from afar have been seen and liked. Third, 23 to 26: every step of the spec has now run. Steps 27 to 30, to a high orbit, were asked for afterwards and rest on nothing in the spec. Fourth, 27 to 30: all four flown to 20,000 km and their checks passed.)
- [x] (2026-12-29) The sharp change at about 8 km on the way up (fourth session): the clouds fade near the viewer's own height, in the prototype's copy of the Earth shader. `tools/clouds.py`: the jump over the Sahara was 32 to 72 % of full brightness in one frame and is gone.
- [x] (2026-12-29) Fifth session: the requester flew step 27 again: "still super smooth", rated 5 of 5, and "worked great".
- [x] (2026-12-29) Milestone 8: analysis, report `docs/decisions/WORLD-01-surface-to-space.md`, candidate C1.


## Surprises & Discoveries

Items marked *spike* were run; items marked *code* were read in Minecraft 1.21.1 with NeoForge 21.1.268 or in this repository, and still have to be seen.

- Observation (*spike*): sending the destination's chunks to the rider in the tick of the crossing makes the whole crossing arrive in one tick. Without it, a rider going up was never sent their own craft.
  Evidence: `ahead up: RESPAWN spacemod:space, ..., position, load start, chunks 49, add 433 (vehicle), passengers of 433: 1`, all in tick 300; nothing removed afterwards.

- Observation (*spike*): terrain does not keep up with RMAP-5's 150 m/s along the ground. At 100 m/s over new terrain the craft's own chunk ran no entities in 86 of 120 ticks; at 250 m/s over terrain generated moments before, in 81 of 120. In that state Minecraft takes the entity away from every client, so a rider would lose their craft.
  Evidence: `prototypes/WORLD-01/planning/README.md`. One run each, so indicative only.

- Observation (*spike*): above terrain never generated, arrival chunks were ready after 1.1 to 1.9 s and the full view 5 to 8 s after that. At 250 m/s it takes 10 s from 2.5 km to the ground.

- Observation (*code*): the cut has a part no loading screen explains. `ClientPacketListener.handleRespawn` builds the new world on the game thread. `Minecraft.setLevel` draws one frame without any world (`runTick(false)`), then `LevelRenderer.allChanged` creates one object per 16-block cube in view. That number grows with the square of the render distance and with the dimension's height. At render distance 10 it is 441 × 24 for the Overworld and 441 × 64 for a space dimension of 1,024 blocks. Nothing is drawn meanwhile.

- Observation (*code*): the loading screen itself closes one or two client ticks later, because outside the build height `LevelLoadStatusManager` does not wait for terrain. Opening any screen also releases all held keys and the mouse (`Minecraft.setScreen`), and on macOS keys that are still held do not come back by themselves (`MouseHandler.grabMouse`). `Minecraft.updateScreenAndTick` stops all sounds.

- Observation (*code*): the first frames in space would show the wrong sky. `SkyState` draws a default scene, 400 km up, until the client has the world clock and has ticked once with the craft; the clock is sent only to players already in space, at the end of a server tick (`ClockSync`), and is forgotten by every client tick outside space.

- Observation (*code*): on the surface nobody sees the ground from 3 km. Minecraft's fog hides everything farther than the render distance in blocks, up and down included (`FogRenderer.setupFog`, a cylinder), so at render distance 10 the ground fades out at 160 blocks. The product draws the Earth in space from a map texture, and not at all below 1 km (`SkyScene.MIN_ALTITUDE`). So the view at 3 km goes from plain sky colour to a planet.

- Observation (*code*): somebody on the ground loses the craft long before 3 km. The far plane is four times the render distance, 640 blocks at 10 (`GameRenderer.getDepthFar`), and entities are sent only within 160 blocks horizontally, at any height (`ChunkMap.TrackedEntity.updatePlayer`).

- Observation (*run*): NeoForge makes the server wait for terrain under everything that moves. Its `Entity.setPosRaw` calls `level.getChunk` for the chunk an entity enters, and loads or makes it on the spot. A rider's own tick does the same (fluids at the eyes, room to stand up), also for a chunk that is merely being made. Over new terrain at 250 m/s single waits took 5 to 15 s, for everybody on the server. This breaks R3's "the server never waits", so the prototype exempts flown craft and their riders (`EntityMixin`, `ServerPlayerMixin`, `ServerChunkCacheMixin`) and records every wait (`Waits`); the scenario checks count one as a problem.
  Evidence: `WORLD-01 the server waited 10036 ms for chunk 188 187: Level.getChunk Level.getChunkForCollisions BlockCollisions.getChunk ... Player.updatePlayerPose`. The spike's terrain figures above were taken with these waits in them, so they are replaced by Milestone 5's.

- Observation (*run*): Minecraft has such waits of its own. A trial spawner or vault at the edge of the loaded terrain waits for the chunk beside it (`Level.updateNeighbourForOutputSignal`), 40 to 390 ms each time. A fast craft meets many of them. They are reported apart.

- Observation (*run*): a server that is stopped while terrain is being made can fail to end. `ChunkMap.processUnloads` runs its queue until it is empty, and a chunk still being made puts itself back in. This happened in about 1 of 20 stops, before the craft were saved. `ChunkMapUnloadMixin` tries each chunk once a pass; the GameTest `unloadingendswhileachunkisstillbeingmade` fails without it.
  Evidence: thread dump of a server stuck in "Saving worlds". Eight orderly stops in flight (four with the change, four without) all ended, so the hang was not reproduced on demand; the GameTest shows the mechanism, not the original case.

- Observation (*run*): RMAP-5's rule has no margin at 150 m/s along the ground. A craft at that speed above 400 m changes sides with every rounding. The slanted scenarios fly at 149.5 for this reason.

- Observation (*run*): somebody on the ground loses the craft at the crossing (3,005 m at 200 m/s) and has it back at 2,499 m, as far as the server's messages go. Whether they can see it that far up is for the session.

- Observation (*run*): the tide changes the distance of two coasting craft 30 m apart by 1 to 2 mm in seconds, so distances can be compared to 1 mm only in the tick of the crossing.

- Observation (*run*): a rider's client that is busy with its new world sends nothing, and Minecraft moves a seated player's chunk tickets only when it does. Without `ServerChunkCache.move` every tick on both sides, a craft was lost in space after `apart-up`.

- Observation (*run*): the client's mixins can be applied without a window. NeoForge's data generation run loads the client's classes; `runAudit` makes Mixin apply everything there and fails if something does not fit. Nothing is drawn, so this says nothing about pictures.

- Observation (*run*): the rehearsal found that the "view at 3 km" step crossed before anybody was seated: its second craft stood exactly at 3,000 m, and crossings were still on in the tick that set the scenario up. Both corrected.

- Observation (*run*): 26 crossings compared with `analyze.py`'s own arithmetic differ by at most 2 nm; velocities and attitudes by less than rounding shows.

- Observation (*run*): the first full terrain measurement was thrown away. The laptop was on battery for most of it, down to 1 %, and hibernated for half a minute in the third run. That run showed one tick of 13.6 s without any wait for a chunk, and its terrain took about twice as long as the second run's. `terrain.py` now measures only on mains power with at least 30 % charge, checks again after each server and keeps the machine awake; `session.sh` also refuses to start on battery.
  Evidence: `pmset -g log`: `22:49:52 Entering Sleep state due to 'Low Power Sleep' ... (Charge:1%)`.

- Observation (*run*, cause *code*): Minecraft's terrain can stop for good. In the third run of the repeated measurement a worker thread died with `MissingPaletteEntryException: Missing Palette entry for index 7` in `BlockLightEngine.checkNode`, while the craft stood still before a flight. From then on no new chunk was finished, and the server could not stop. `ChunkPyramid` lets a chunk be lit while its neighbours may still get features from theirs; `LinearPalette` adds an entry without any memory barrier, and the light engine reads it without a lock. No class of the prototype is involved. The race was not reproduced on demand. `servers.py` recognises it and `terrain.py` repeats those flights, saying so.
  Consequence for WORLD-04: "wait until the arrival's chunks are there" needs an end, because they may never come.

- Observation (*run*): flying over a track once does not make its terrain. In the first two measurements the flights over "made" terrain repeated the track of a flight before them. After two such flights at 250 m/s only 13 of 156 chunks 8 chunks beside the line were finished; at 100 m/s all were. So those rows measured the making of terrain again, and made the remedy look worse than Minecraft as it is (38 % of ticks not running against 0 %), because unchanged Minecraft stands still over new terrain and so finishes more of it. `terrain.py` now has that terrain made completely beforehand (`run/terrain-made`); only these flights were measured again. The flights over new terrain came first on each server and are not affected.
  Evidence: `Status` in the region files of the last server.

- Observation (*run*): how far terrain keeps up on this machine, view distance 10. New terrain keeps up at 100 m/s (50 m ahead) and not at 150: the craft's own chunk ran nothing in 41 % (12–67) of ticks. Finished terrain keeps up at 200 m/s (65 m ahead) and not at 250 (25 %). View distances 5 and 20, measured at 50, 100 and 250 m/s, give the same picture, but for one run of three at view 5 over new terrain, which fell behind at 100 m/s (28 %). Without the remedy a rider at 150 m/s over new terrain has no craft in 65 % (55–74) of ticks, and at 250 the server stands still for 8 to 11 s in all. With it no rider lost the craft at any speed, and the only waits left are Minecraft's own blocks'. Asking for chunks 5 s ahead keeps terrain in front of the rider but makes the craft's own chunk no readier over new terrain. Coming down at 50 to 250 m/s the arrival's chunks were ready 0.7 to 1.2 s after asking, so no crossing was late, and the whole view 6 to 9 s after it.

- Observation (*session*): the requester liked all three ways, `hold` best ("definitely smoother", "the fading in is very nice"). No ratings by number were given. With `hold` no crossing had a wrong frame, but the 100 ms target is missed: up, cut 125 to 222 ms and stall 92 to 146; down, cut 417 to 761 and stall 390 to 730, nearly all of it in `LevelRenderer.allChanged`. Client A also stood still for 1.3 s just before the session's first crossing; cause unknown.
  Evidence: `analysis.md` of `session-20261229-134808`.

- Observation (*session*, cause *code*): for a moment after a crossing the other player was missing while the craft was there. In no such frame was the player missing from the client's world, so they were there and not drawn. Minecraft draws an entity only once the 16-block cube around it has been built (`LevelRenderer.isSectionCompiled`), unless it is outside the build height; the craft is drawn by the product's own code, which does not ask. After a crossing up no cube is built yet. This explains crossings up. It does not explain the requester's notes that it also happens going down and shortly before a crossing: at 2.5 km the Overworld's check does not apply. The frame recorder now notes for each other player whether they were drawn and how far from their seat.
  Consequence: the product has the same gap wherever a rider arrives in a new world (VEH-04 covers only the frustum).

- Observation (*session*): in space at 3 km the upper half is a flat beige and the lower a flat orange. The site is in the Sahara and the Earth's map has one point for 20 km; the clouds are a shell at 8 km, seen from below. Below 1 km (`early` crosses at 450 m) the product draws no Earth at all, only black space.

- Observation (*session*): the watcher on the ground had the craft in their client from 0 to 3,005 m and again from 2,498 m down; it was only not drawn, because of fog (160 m) and the far plane (640 m).

- Observation (*session*): the first analysis called every crossing "never right": it took the outside camera, 19.5 m from the craft, for a craft in the wrong place. Corrected, with a test. It also looked into the setting up of the next step, and the check of a step did not allow for craft that come down again while the panel waits for a rating.

- Observation (*session*, cause *code*, GameTest): riders and the player's own arm turn black above y 2048 on the surface, that is from 1,985 m up to the crossing, and again from 2.5 km down to there. `BlockPos.asLong` keeps 12 bits of the height, and Minecraft's light is stored by that number, so a question about y 2048 is answered for a place deep under the ground. The recording agrees to the second: in `together` black from 1.8 to 11.95 s and from 36.6 s. This is also what the first session's notes of riders "disappearing" shortly before a crossing and after one down were; in the second no frame lacked a rider.
  Evidence: screenshot of 19:50:28, 3 s before the crossing; `theskyisbrightattheheightofthecrossing`: light 15 at y 2047, 0 at 2048.
  Consequence for WORLD-04, CORE-09 and CRAFT-05: nothing above y 2047 in a surface dimension may rely on a packed `BlockPos`. A crossing below 1,985 m would avoid it.

- Observation (*session*): the stall is the deleting of the old world's graphics buffers, not the making of the new one's as the *code* observation above supposed. Making 270,400 cubes' buffers for space at render distance 32 took 250 to 280 ms when the Overworld left had been made lean. Deleting them took 7.9 to 8.2 s on the way down, deleting the Overworld's 101,400 took 1.1 to 1.2 s on the way up. From a lean space down: 35 and 53 ms, cut 71 and 91, stall 53 and 71, at render distance 32. At 10 the old way gives 48 to 107 ms up and 242 to 251 down in this session. The steps that would show lean at 10 were skipped, so whether `hold` meets 100 ms there is likely and not measured. `loop-rd32-lean` going up left a world that was not lean, so its 1.1 s says nothing about lean.
  Evidence: `results/session-20261229-194225.md`, steps 20 to 22.

- Observation (*session*): with `hold` at render distance 10, cut 90 to 117 ms and stall 61 to 102 going up, 278 to 294 and 258 to 272 down, except each client's first crossing: 317 and 437 ms. In those the extra 200 ms lie in the first frame that draws space. `SkyRenderer.mapTexture` loads the planet's maps at that moment (*code*), so that is the likely cause; the recorder now times the sky.

- Observation (*session*): the requester noticed the stall at render distance 32 as a mouse that does not move, "not a big problem", and at 8 s as macOS's waiting cursor. At 10 they noted no stall.

- Observation (*session*): keys: with W held the game lost it for 0 s at the crossing in the step meant for it. The other figures for keys come from chats that were being typed. The chat was open in every frame across the crossing down.

- Observation (*session*): the pictures of step 26 in space show a craft that is tumbling. The step put the craft back at 3 km each tick with its attitude of the tick before, which is the one in space, as if it were the one over the ground. Crossings are not affected (kept to 3e-14 degrees). Corrected, and the step's check now compares the attitudes. What can be used of them: where they show the same part of the sky, the surface's sky in space has exactly the colours of the surface; and without it the change at 3 km is from blue to beige and orange.

- Observation (*session*): the analysis took a crossing after the session's end, of craft that were let go, for one of step 26. Corrected, with a test.

- Observation (*session*): with lean buffers `hold` meets its target. At render distance 10, all but each client's first crossing: cut 37 to 72 ms, stall 16 to 36, up and down, also with 100 ms of delay. At 32, up only: cut 163 and 200, stall 131 and 171; down was 71 and 91 in the session before. The requester: "transitions good great work", "smooth again".

- Observation (*session*): each client's first crossing: cut 270 and 263 ms, stall 225 and 233, of which drawing space's sky for the first time took 184 and 191. The cause supposed before is confirmed; WORLD-04 should have the sky's maps loaded before the first crossing.

- Observation (*session*): with delay one client drew one frame, under the held picture at 95 %, in which it did not yet know its seat: the seats come after the entity. `ready` now waits for the seat too.

- Observation (*session*): the pictures at 3 km are upright, and riders are lit on both sides. The craft is left out of four of the five on purpose, since it would hide the view; the requester wondered about it.

- Observation (*session*): the four flights to a 20,000 km orbit, both craft and both riders in one, from the Sahara and from Cape Canaveral, ran to the end and passed their checks. Kept at the six crossings: within 7.5e-6 mm and 3.5e-14 degrees. No wrong frame, no frame without a rider. All but each client's first crossing: cut 39 to 99 ms, stall 20 to 53. First crossings: cut 358 and 369, stall 307 and 315, of which space's sky took 256 and 257, more than in the session before. Steps 27 and 30 were flown twice; nothing was rated. The game stood paused for 82 minutes in step 28, 133 s into the flight, and went on without a fault.
  Evidence: `results/session-20261229-210026.md`.

- Observation (*session*, cause *code* and computed): over the Sahara the requester saw "kind of a sharp transition", "at the point where the gui with earth orbit comes up", and marked it in step 28 at 19.9 s, 8.6 km up. It is not the crossing, which was 9 s earlier at 3.1 km, and no long frame lies there. Two things happen just before the mark: the orbit's panel appears at 7.5 km (18.5 s), and the craft passes the drawn clouds at 8.0 km (19.1 s). The product's shader (`celestial_earth.fsh`, `CLOUD_HEIGHT`) draws them as a shell without thickness, so in one frame they go from above the viewer to below and cover the ground. By then the veil lets 58 % of space through. The cause is the clouds: around the Sahara site the cloud map's opacity is 0.85 on average, at the Cape 0.00, and at the Cape, with the same panel at the same height, the requester wrote "this fading in looks fucking amazing wow".
  Evidence: the requester said again that the Cape's fading "wasn't a problem". `tools/clouds.py` compiles the shader's own text for the processor and draws the Earth 3.5 m below the clouds and 3.5 m above them: the mean change of the picture is 32, 54 and 72 % of full brightness looking 60° down, level and 60° up over the Sahara, 0.00 at the Cape, and 30, 40 and 42 at the proposed site on Yucatán. This is without the veil, which leaves 58 % of it, and without the product's exposure.
  Consequence: a launch from Yucatán would have shown it too.

- Observation (*session*): the requester would like a more detailed Earth, "specifically when you are lower", "since i can see the pixels" (step 29, noted from 166 km up onwards). The ground's map is 2048 × 1024, about 20 km a pixel at the equator; the clouds' is 4096 × 2048. REND-14 (sharper maps, not started) covers this, but its "Done when" speaks of low orbit and not of the climb from 8 to 100 km, where one pixel fills much more of the view.

- Observation (*session*): the requester noted no jumping, flickering or shaking of the Earth on the way to the high orbit, which they had been asked to watch for. The recorder does not measure it. Single frames of 40 to 125 ms occur after the crossings, the longest on both clients at once, 82 s into step 28; not explained, and not noted by the requester.


- Observation (*session*): with the fading clouds the change at 8 km is gone. Crossings after the first: cut 74 and 81 ms, stall 48 and 54. The first ones were the longest so far: cut 1,102 ms for one client and right after 1,120 for the other, whose step was repeated at that moment, so the analysis calls it never right. Drawing space's sky took 846 and 830 ms of it, against 184 to 257 before. The Earth's shader was new to the machine, which may be the reason; not checked. It makes loading the sky beforehand the more important.
  Evidence: `results/session-20261229-230328.md`.

- Observation (*run*): the analysis stopped at a recording whose last line was cut off by Ctrl+C. It now leaves such a line out, with a test. The page of the second session was older than the rule that ignores crossings after a session's end; it is written anew, with one crossing less.

- Observation (*session*): the server's crossing tick took more than 50 ms in 5 of 58 crossings, all in the first session, at most 180. This had not been noticed when that session was gone through. Cause not found; at most 23 ms since.


## Decision Log

- Decision: build on the product's sources at commit `0e4869d`, taken from Git by the build.
  Rationale: REGION-04 is being implemented and will change craft, records and regions on `main`. REND-05 had to be ported in mid-flight for such a reason. WORLD-01 does not depend on REGION-04.
  Date/Author: 2026-12-27, planner.

- Decision: do not build on REGION-02's or REND-05's prototype; copy single classes with a note of where they came from.
  Rationale: their region machinery (merging, journal, recentring) answers other questions. Here one or two regions, made at a crossing and dropped after it, are enough.
  Date/Author: 2026-12-27, planner.

- Decision: do not use Minecraft's own way of taking a vehicle to another dimension (`Entity.changeDimension` with passengers). Make a new entity for the same craft record, move each rider, seat them again.
  Rationale: the product already treats the entity as a disposable picture of a record (PERSIST-01), seats need the product's `board`, and the spike shows this order works.
  Date/Author: 2026-12-27, planner.

- Decision: on the surface the server moves the craft from its own tick, not from the entity's.
  Rationale: an entity stops ticking when its chunk is not ready, which is what happens at speed. The craft's truth must not depend on it.
  Date/Author: 2026-12-27, planner.

- Decision: linked craft are mapped as one rigid group around their mean position.
  Rationale: mapping each separately would stretch 100 m to 100.05 m at 3 km, because the Earth is round and blocks are not.
  Date/Author: 2026-12-27, planner.

- Decision: give the space dimension 1,024 blocks of height in every measurement.
  Rationale: REGION-04's approved spec sets it, and the code says the stall grows with it. Going down enters a 384-block dimension, so both sizes are measured anyway.
  Date/Author: 2026-12-27, planner.

- Decision: keep a craft's whole situation in one object, `spacemod.universe.Place`, which a crossing replaces in one assignment.
  Rationale: no save and no other reader can then see half a crossing. All 18 cases of R6 rest on this.
  Date/Author: 2026-12-27, implementer.

- Decision: check scenarios on real dedicated servers at normal speed, started side by side by `tools/scenarios.py`, and not in GameTests.
  Rationale: the GameTest server runs as fast as it can, so chunks would come late by its own clock and prove nothing about flight.
  Date/Author: 2026-12-27, implementer.

- Decision: as the remedy R8 asks for, keep the craft's entity known to its riders where its chunk runs no entities (`world01.keepKnown`), and measure asking for chunks on the line ahead (`world01.strip`) beside it.
  Rationale: the first costs nothing and does not depend on how fast terrain is made. The craft is moved by `Flight` in any case.
  Date/Author: 2026-12-27, implementer.

- Decision: `hold` draws the kept picture as a blended quad after everything else, and keeps the view and mouse of the old player across the change.
  Rationale: Minecraft's shader for copying screens cannot fade. The server's look is older than the mouse's.
  Date/Author: 2026-12-27, implementer.

- Decision: `lean`, off by default, makes the graphics buffers of a new world only when a cube is first filled.
  Rationale: a candidate for shortening the stall. Two steps of the session compare it.
  Date/Author: 2026-12-27, implementer.

- Decision: the session compares the three ways both up and down (six rated steps) and starts at local noon.
  Rationale: the two worlds differ in height and content, so the cut may too. By night nothing of the Earth would be seen from 3 km.
  Date/Author: 2026-12-27, implementer.

- Decision: the report will propose 100 m/s along the ground over terrain that has never been made and 200 m/s over finished terrain as the speeds terrain keeps up with, instead of RMAP-5's 150 m/s for both. Above them the craft must be kept known to its riders, and nothing may wait for its chunks.
  Rationale: the figures above, from one machine, so they are its limits and not everybody's.
  Date/Author: 2026-12-28, implementer.

- Decision: near the ground the space dimension shows the Overworld's sky, as Minecraft last drew it there, and gives way to space between 3 and 12 km (`Veil`, `SurfaceSky`). The orbit's panel waits until half of it is gone.
  Rationale: requested after the session: the picture should change with height, not where the dimension changes. Both crossings lie below 3 km; 12 km is above the drawn clouds. Its colours are those last seen, so somebody who comes from a long orbit has an old time of day: WORLD-04 must send the time. Stars and sunrise are not drawn. The pictures at 3 km are taken without and with it.
  Date/Author: 2026-12-29, implementer.

- Decision: riders are drawn whenever their craft is, within 0.8 of the render distance (`Riders`); and a crossing sends the chunks around the rider from the middle outwards.
  Rationale: the cause above, and players are otherwise drawn only to 80 blocks.
  Date/Author: 2026-12-29, implementer.

- Decision: a craft beyond 0.8 of the render distance is drawn nearer and as much smaller (`Far`, `CraftDrawing`), so that from the ground it shrinks to a point and grows again.
  Rationale: requested after the session. The spec puts craft beyond Minecraft's range out of scope, so nothing depends on it and it is not a finding of this node; it is a few lines, because the client already knows the craft up to 3 km. It works only within the 160 blocks horizontally in which entities are sent. REND-06 covers space alone ("Craft in other dimensions" is out of its scope), so the report must name a node for the surface.
  Date/Author: 2026-12-29, implementer.

- Decision: light for entities above the build height is looked up just above it (`HighLight`, `EntityRendererMixin`).
  Rationale: that is what Minecraft itself gives between the build height and y 2047. Only the lookup for drawing is changed, not the light engine.
  Date/Author: 2026-12-29, implementer.

- Decision: `lean` is on from the start of the client and in steps 23 to 26; steps 1 to 20 and 22 stay as they were flown.
  Rationale: what counts is how the world that is left was made. Deciding at the announcement of a crossing is too late for the first one.
  Date/Author: 2026-12-29, implementer.

- Decision: the surface's sky stays the Overworld's only, and the report asks WORLD-02 and WORLD-04 to take it from the body's own surface dimension.
  Rationale: the requester asked that the Moon must not show the Overworld's sky. It does not: the veil is drawn for the Earth alone. This prototype has no other surface to show.
  Date/Author: 2026-12-29, implementer.

- Decision: steps 27 to 30: from the crossing on to a circular orbit at 20,000 km, with two craft and with both riders in one, from the Sahara and from Cape Canaveral (`Ascent`, `Site.Spot`).
  Rationale: asked for by the requester, to see the whole way from two places. The spec's R3 names one site, and everything it asks for was measured there; the second is used by these steps alone. The way up is scripted, 500 km/s at the fastest; no engine could fly it. It uses the crossing and the product's orbit and sky as they are. The first version started from the planned 550 m/s and not from the craft's 542.5, a jump of 0.4 m that `scenarios.py` found.
  Date/Author: 2026-12-29, implementer.

- Decision: the report will propose to WORLD-04 one fixed site per world, by default on the Yucatán coast at 20.9° north, about 90.4° west, instead of the prototype's 0° east in the Sahara.
  Rationale: RMAP-5 §1 fixes the latitude, for launches into the Moon's plane, and says nothing of the longitude, so it is free. The requester was shown Yucatán, the Sahara and a setting at world creation, with Yucatán recommended, and answered "sure we can do that". It binds nothing until WORLD-04's spec says it. Not seen drawn from there. The report must also say that the place on the globe is kept on the way up and not on the way down (RMAP-5 §1, "Landing place").
  Date/Author: 2026-12-29, implementer.

- Decision: the report will propose to replace RMAP-5 §1's "Landing place" ("Where it came down on the globe is not kept"). Every place in a surface dimension has one place on the globe, on the way down as on the way up. Coming down near the home site, a craft arrives over the point its player picked; coming down far from it, at the coordinates that lie under it.
  Rationale: the requester's wish: landing at given Minecraft coordinates must show the same as taking off from them, while the same view may lead to different landing points. The rule as it stands lets a craft enter over the Pacific and land at a base that launches from the home site. Half the Earth's circumference, 20,000 km, is inside Minecraft's world border of 30,000 km.
  What it costs: a player must aim, so WORLD-05 has to show where a descent will end, and a bad miss ends far from home. What counts as near is WORLD-05's to decide; a pixel of the Earth's map is 20 km. The implementer suggests about 100 km as a first value. The prototype follows RMAP-5's rule; in its scenarios craft come down over the site they left, so nothing seen in the sessions contradicts the new one, and nothing tested it away from the site.
  Also open for WORLD-04: RMAP-5 lets the Overworld's sun keep its own time, so a launch by day may come out over the Earth's night side, and a landing the reverse.
  Date/Author: 2026-12-29, implementer.

- Decision: the drawn clouds fade out near the viewer's own height, over 8 km above and below (`celestial_earth.fsh`, `CLOUD_FADE`), and `Veil` stays as it was. The prototype replaces one more product file for it.
  Rationale: the shell has no thickness, so it must be unseen at the moment it changes sides. The first plan, to open the veil only at 8.5 km, would have hidden the jump and also changed the fade at the Cape, which the requester praised and asked nothing of. With this one the pictures at the Cape are the same looking up and down at every height tried, and differ only by faint clouds along the horizon; from 400 km they are the same everywhere. WORLD-04 should do this in the product's shader. It was not run on a graphics card here: the sandbox gives no OpenGL context (CGL error 10017), so the requester's step 27 is the first time it is drawn by one.
  Date/Author: 2026-12-29, implementer.

- Decision: no better Earth map in this node. The report will ask that REND-14 also cover the view on the climb and the descent, from the top of the veil to low orbit, and name a finer map around the home site as one option.
  Rationale: maps are product assets with licences, download size and graphics memory to weigh, which is REND-14's task. One fixed home site makes a local map possible. The node's questions do not depend on it.
  Date/Author: 2026-12-29, implementer.

- Decision: a step `climb`, 550 m/s to 18 km, after `ground`.
  Rationale: no other scenario gets above 6.2 km, where the change to space can be seen. It is faster than R2 asks for and used for nothing else.
  Date/Author: 2026-12-29, implementer.


## Outcomes & Retrospective

All of the roadmap's "Done when" is answered in the report. The crossing can be hidden at 3 km: 37 to 99 ms at render distance 10, except each client's first. Nobody was lost or doubled. RMAP-5 §1 holds but for its speed along the ground, the missing gap in that speed, and, by the requester's wish, the landing rule.

Missed: the 100 ms target at a client's first crossing, and the server's 50 ms in 5 crossings of the first session. Not built: loading space's sky beforehand.

What took longest was what no test without a window could show: black riders, missing riders, the deleting of buffers, the clouds. Each was found by the requester's eye or the frame recorder and then explained from the code. The session was spread over five sittings instead of one of 40 minutes.

Tiers: planned and implemented at advanced. Candidates: 1. The requester's interventions: five sittings, and the wishes for the surface's sky, craft seen from afar, flights to a high orbit from two places, the launch site and the landing rule.


## Context and Orientation

The repository holds a Minecraft mod in two parts. `core/` is plain Java and does the orbital mechanics. `mod/` is the NeoForge mod. Prototypes live in `prototypes/<node>/`, each a Gradle build of its own that compiles the product's sources with some files replaced; `prototypes/REND-05/build.gradle.kts` is the closest example.

A *craft* is a `CraftRecord` (ID, position, attitude, fuel, orbit, who is aboard), kept in `Universe`, which is saved as one file, `<world>/data/spacemod_universe.dat`. A `CraftEntity` stands for a record in the world and is not saved. `CraftPresence.tick` creates missing entities and brings connected players aboard back to their seats, also from another dimension. All of these allow craft only in the dimension `spacemod:space`: `CraftPresence.onJoin` refuses the entity elsewhere, `CraftEntity` refuses to change dimension, and `UniverseFile` accepts only that dimension's name. `CraftEvents.onTravel` ends a player's being aboard when they change dimension, unless the move runs inside `CraftEvents.moving(player, ...)`.

A *region* is a patch of the space dimension standing for a moving patch of real space. It has an anchor `A` (a Minecraft position) and an origin (a coasting state). A craft with state `(r, v)` is drawn at `A + M (r − r_origin)`, where `M` is a fixed rotation (`spacemod.frames.RegionFrame`, `NativeAxes`). Minecraft's axes are x east, y up, z south.

On the server a player is told of an entity only once the chunk under it has been sent to them, and chunks are normally queued over several ticks. *Sending ahead* means updating the player's view (`ChunkMap.updateChunkTracking`, private, so called by reflection), sending the chunks around the arrival at once, and only then calling `ServerChunkCache.move(player)`, which makes the tracker look. `prototypes/WORLD-01/planning/spike/src/main/java/world01spike/Spike.java` does it across dimensions in 40 lines.

A *ticket* asks the server to load chunks. A chunk *runs entities* when it and its neighbours two chunks around are fully loaded.

An agent's sandbox cannot open a game window. Everything about frames, pictures and feel comes from the requester's session. Never claim that something looks right before that.


## Plan of Work

### The crossing's arithmetic

`world01.math` uses `core` and no Minecraft class. `Site` holds the fixed point of the Earth, 20.9° north and 0° east, that stands for x 0, z 0. A horizontal place `(x, z)` is reached by going `√(x² + z²)` metres along the great circle in that direction; east, up and south there are the site's own directions carried along the way. Height is y − 63 above the Earth's radius (`BodyCatalog.body(EARTH).radius()`). Directions fixed to the Earth become astronomical ones through `BodyCatalog.axes(EARTH, t)`. The ground's own velocity is `ω k × r`, with `k` the pole; take `ω` from the same rotation, and check it against two evaluations of `axes`.

`Mapping.up(group, t)` turns surface positions, velocities and attitudes into astronomical states and space attitudes; `Mapping.down(group, t, target)` is its inverse, with a landing place in blocks. The group's mean goes through `Site`; every craft keeps its offset and velocity difference in the local east, up and south axes. A craft's attitude is turned by the rotation from those axes to the space dimension's, so its angle to the vertical is unchanged.

`Rule.next(side, height, velocity)` decides on a crossing by R3's numbers. Linked craft cross when the first of them is due.

### The crossing on the server

`Crossing` works on a linked group and has these steps.

1. *Ask.* When the present motion reaches a limit within 5 s, put tickets at the destination and renew them each tick.
2. *Wait.* Fly on until every arrival chunk runs entities, has its entities loaded and can be sent. Never call anything that loads a chunk on the spot.
3. *Cross*, in one tick, before the levels tick, at one universe time. For each rider's connection, hold back flushing. Compute all new states. Change each record from one side to the other in one assignment. Add the new entity for each record in the destination, then for each rider, inside `CraftEvents.moving`: `teleportTo(level, ...)`, then `board` into the same seat with the same look. Discard the old entity without destroying the record. Send each rider the world clock. Update every rider's view, send chunks 3 around each arrival, then let the tracker look. Resume flushing.
4. *After.* On the surface, move the craft and call `ServerChunkCache.move` for each rider every tick, since a client that is still busy sends nothing and its chunk tickets would stay behind.

All packets of step 3 for one player go out in one bundle (`ClientboundBundlePacket`, at most 4,096 packets), which the client handles in one go; otherwise a frame could fall between the new world and the craft. Collect them with a mixin on `ServerCommonPacketListenerImpl.send` that is active only during step 3. If a packet cannot go in a bundle, send without one and record it.

If the event for changing dimension is refused for a rider, that rider stays behind as an ordinary unseated player and the craft goes on. Test it and report it.

Replace these product files with marked copies: `CraftEntity` (the surface side, look kept when boarding), `CraftPresence` (either dimension), `CraftRecord` and `UniverseFile` (which side; on the surface dimension, position and velocity; in space the orbit). Put helper code that needs package access in the package `spacemod.craft` of the prototype's sources.

Regions: a group going up gets a free place on the 100,000-block grid at y 128, with the group's mean state as origin, or the region of any craft already in space within 192 m. There is no recentring; coasting craft do not leave the origin.

### Hiding the cut

`CrossingScreen` applies one of three ways, chosen by the server. `vanilla` does nothing. `clear` registers a loading screen that draws nothing, with `RegisterDimensionTransitionScreenEvent`, for both directions. `hold` cancels `ScreenEvent.Opening` for the loading screen, so that keys and mouse stay as they are. From a notice the server sends 2 s ahead, it copies each finished frame to a texture. From the new world's first message until the end condition it draws that texture over the frame in `RenderFrameEvent.Post`, including the frame without a world, and then fades it out within 0.2 s. The end condition is: the player rides their craft, a client tick has passed, and going up, `SkyState.drawn().source()` names the craft. After 2 s it gives up and shows what there is.

If the stall is over its target, find its largest part first. Candidates to try, in this order: a smaller render distance during the crossing, restored in steps; keeping the old `ViewArea`. Building the new world ahead of time is described in the report, not built.

### Recording

For each frame the client writes the time, the dimension, the open screen, the way in use and whether the held picture was drawn, whether the player rides their craft, the craft's place relative to the camera, the sky's source, every other craft and player it has, and which keys are down. Around `handleRespawn`, `setLevel` and `allChanged` it writes start and end times, through mixins. `tools/analyze.py` computes cut, stall and wrong frames from this, and what is kept (R3) from the server's log with its own arithmetic.


## Milestones

### Milestone 1: the build

At the end `prototypes/WORLD-01/` builds the product at the pinned commit with an empty `world01` package, and the product's GameTests that do not contradict R2 pass in it. Take `settings.gradle.kts`, `gradle.properties` and the client, server and GameTest runs from `prototypes/REND-05/` and `prototypes/REGION-02/`. A task runs `git archive 0e4869d core/src/main mod/src/main` into `build/product/` and the source sets use that. Give the space dimension type `min_y` −384 and `height` 1024. A GameTest that asserts craft exist only in space is left out and named in the README. (None had to be.)

### Milestone 2: the arithmetic

At the end `./gradlew -p prototypes/WORLD-01 test` shows the mapping right. Compare with an independent calculation in the test (`BigDecimal` or a different formula), not with the code itself. Cover: up then down gives the start back to 1 µm; a craft at rest on the ground moves at the ground's speed, about 434 m/s at the site; height, climb rate, speed along the ground, tilt and distances are kept at offsets up to 100 km; the rule at its edges, including a craft hovering between 2.5 and 3 km, which never crosses twice.

### Milestone 3: the crossing on the server

At the end GameTests and a headless run show every scenario of R5 with simulated players: each rider's messages in one tick and one bundle, in the order new world, position, clock, chunks, craft, seat; no removal of the own craft afterwards; what is kept (R3) equal; an observer's removal and arrival messages; the server's time. Start from the spike's `FakeClient`. Prove that the checks can fail: without sending ahead the test must report a rider without a craft.

### Milestone 4: disconnects, stops and kills

At the end `tools/restarts.py` runs the cases of R6 and writes `results/restarts.md`. Copy the method of `prototypes/REGION-02/tools/restarts.py` and its `Harness`: one server sets the case up and ends, a second on the same world checks. Cases: up and down, times orderly stop before and after, kill before and after, and kill with only the universe file or only the player data written; two disconnect cases each way; one refused rider each way. That is 18. Servers may run three at a time, since nothing here is timed.

### Milestone 5: how fast terrain keeps up

At the end `results/terrain.md` holds R8's two terrain tables. Each measurement has a new server and world with a fixed seed, waits until the whole view is loaded and the backlog is gone, and flies 10 s. Run them one after another with nothing else running, because terrain generation uses all cores and the figures are times. Three runs of each case; give the median and the range. To keep it short, measure view distance 10 at every speed and 5 and 20 only at 50, 100 and 250 m/s.

Then try remedies for a craft whose own chunk falls behind, cheapest first: a strip of tickets ahead of the craft over existing terrain, and keeping the craft's entity known to its riders although its chunk is not ready. If none works at 150 m/s, propose the highest speed that does, for the rule in R3. Whatever remains, `early` and `slanted` in the session fly over terrain that the session's set-up has generated, and the report says so.

### Milestone 6: the client

At the end everything compiles, a dedicated server starts without loading client classes, and the end condition of `hold`, the fade and the analysis are tested without a window. Keep decisions in classes that name no Minecraft class. Test the analysis on invented recordings with known faults: a frame without a craft, a default sky, a loading screen, a stall of 300 ms.

### Milestone 7: the session

At the end `tools/session.sh --headless` runs every step with simulated players and all checks hold. Copy the runner, panel, keys, delay proxy and script from `prototypes/REGION-02/`. The world is ordinary terrain, seed 1, generated along the tracks beforehand.

Order the steps so that the most important come first: the three ways on `up` at 50 m/s, in an order the panel does not reveal; `up` and `down` at 250 m/s with `hold`; `loop`; `slanted`; `early`; `apart`; `ground`, once for each player; `together`; the held key; render distance 32 (set on server and client by the runner); the delay; the view at 3 km, where the clock is frozen and the client takes its pictures by itself. Aim for 30 minutes.

Write `TEST-SESSION.md`. Commit, and stop. Give the requester the exact command.

### Milestone 8: report

Read `analysis.md`, the marks and the notes. Explain every wrong frame or list it as unexplained. Fix faults of the prototype and ask for only the affected steps again. Write the report (R9), then commit `WORLD-01: candidate C1` with the contract revision, commands, results, decisions and limitations.

The sharp change at 8 km is mended (decision "the drawn clouds fade out"). Fly the affected step again with `session.sh --step 27`.

Besides what R9 asks for, the findings and the requester's wishes call for these points in the report. Reasons and figures are in the two sections above.

For WORLD-04:

- Hiding the cut: `hold` with buffers made only when used; the sky's maps loaded before the first crossing; the cut and stall at render distances 10 and 32.
- What the player sees changes with height and not where the dimension changes. The surface's sky must come from the body being left or approached, so that the Moon or a planet looks like itself (also WORLD-02), and the time of day must be sent to somebody who comes from a long orbit.
- The clouds' shell at 8 km: fade it near the viewer's height, in the product's shader.
- One fixed site per world, by default Yucatán, 20.9° north and about 90.4° west.
- The Overworld's sun keeps its own time, so day and night may disagree at the crossing: to be decided.
- Speeds along the ground: 100 m/s over new terrain and 200 over finished, instead of RMAP-5's 150 for both. A wait for arrival chunks needs an end.
- Nothing above y 2047 may rely on a packed `BlockPos` (also CORE-09 and CRAFT-05).

For WORLD-05:

- The same surface coordinates show the same place on the globe, landing as taking off. It has to show where a descent will end and to decide what counts as near the home site.

For others: REND-14, the Earth's detail during the climb and descent; a node still to be named, craft seen from the ground beyond Minecraft's range.

Not tested, to be said plainly: launching from or landing on Yucatán, landing away from the site, a body other than the Earth, and whatever else the sessions did not run.


## Concrete Steps

Run everything from the worktree's root. In an agent's sandbox `~/.gradle` cannot be written and `java` on the path may be a stub. Planning filled the git-ignored `.gradle-home/`; if it is missing, create it with `mkdir -p .gradle-home && cp -cR ~/.gradle/caches ~/.gradle/wrapper .gradle-home/`. Then:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export GRADLE_USER_HOME="$PWD/.gradle-home"
    export JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Djava.io.tmpdir=$TMPDIR -Djna.tmpdir=$TMPDIR"
    ./gradlew --offline --no-daemon -p prototypes/WORLD-01 test runGameTestServer

An access transformer of the prototype's own makes the build tool rebuild Minecraft, which needs the network; use mixins or reflection instead.

    python3 prototypes/WORLD-01/tools/restarts.py --jobs 3
    python3 prototypes/WORLD-01/tools/terrain.py
    python3 -m unittest discover -s prototypes/WORLD-01/tools
    python3 prototypes/WORLD-01/tools/clouds.py
    prototypes/WORLD-01/tools/session.sh --headless
    ./gradlew --offline --no-daemon build
    git diff --stat main -- core mod prototypes ':!prototypes/WORLD-01'    # empty

The requester's session, in a normal terminal:

    JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home prototypes/WORLD-01/tools/session.sh

Minecraft's sources are in `prototypes/WORLD-01/build/moddev/artifacts/neoforge-21.1.268-sources.jar` after a build.


## Validation and Acceptance

The node is accepted on the report and the candidate's summary. Before the candidate, all commands above succeed and the session has run.

What a person should see with `hold`: the craft rises through a blue sky, the picture stands still for a moment, and the same cabin is there again under a black sky with the Earth below; the other craft is where it was. Nobody stands up, no text appears, a held key still works. On the way down the sky turns blue and terrain appears out of the fog before the craft stops above it.


## Idempotence and Recovery

Every command can be repeated. Tests and sessions use new worlds under `prototypes/WORLD-01/run/`, which Git ignores. If a session breaks off, `session.sh --step N` goes on from step N. To go back entirely, delete `prototypes/WORLD-01/`; nothing depends on it.


## Artifacts and Notes

From the spike, a crossing with chunks sent ahead as the rider hears it, all in one tick:

    t430 rider: [RESPAWN minecraft:overworld, remove [433], position 3001 2500 1, load start,
                 position 3001 2499 1, chunks 49, add 450 (vehicle), passengers of 450: 1, ...]

Numbers for the scenarios, with gravity at 9.8 m/s² and no air. To cross down at 250 m/s at 2.5 km, start at 5 km falling at 116 m/s; that gives 14 s before the crossing. To stop from there at y 170, about 100 m above the ground, brake at 13.1 m/s² for 19 s. `loop` at 200 m/s peaks at 5.0 km and is back at 2.5 km after 43 s, at 223 m/s.

Risks, most likely first. The stall may be far above 100 ms at render distance 32 or in the tall dimension; then the report says so and names the part that costs most. Holding the last frame while the craft moves at 250 m/s may itself be noticed; near 3 km nothing but the other craft gives a sense of speed, so compare `up` with `slanted`. Two clients on one machine share its processor and graphics, so frame times are worse than for one; run the render-distance step a second time with one window minimised if its figures look odd.

Escalate the tier if `hold` still shows wrong frames after two corrected sessions.


## Interfaces and Dependencies

No new libraries. In `prototypes/WORLD-01/src/main/java/world01/`:

    package world01.math;   // no Minecraft classes

    /** One craft in a surface dimension: metres, metres per second, Minecraft's axes. */
    public record SurfaceState(Vector3 position, Vector3 velocity, Quat rotation) {}
    /** One craft in space; the rotation is in the space dimension's axes. */
    public record SpaceState(AstroState state, Quat rotation) {}

    public final class Mapping {
        static List<SpaceState> up(List<SurfaceState> group, long t);
        static List<SurfaceState> down(List<SpaceState> group, long t, double targetX, double targetZ);
    }

    public final class Rule {
        enum Side { SURFACE, SPACE }
        record Limits(double upHeight, double earlyHeight, double alongLimit, double downHeight) {}
        static Side next(Side now, double height, double alongGround, Limits limits);
    }

`world01.server.Crossing` runs one group's steps; `Flight.before` and `Flight.after` are where the restart cases end a server. `world01.server.Flight` moves craft on both sides, on the surface from a scripted velocity. `world01.client.CrossingScreen` and `world01.client.Recorder` are as described above. Operators have `/world01 scenario <name> [speed]`, `/world01 way vanilla|clear|hold` and `/world01 limits <up> <early> <along> <down>`. Names may change; record why.


Revision note (2026-12-27): first version, written at planning.

Revision note (2026-12-27): Milestones 1 to 4 done; findings and decisions of the implementation added; names in Interfaces brought up to date.

Revision note (2026-12-29): results of the first session, steps 1 to 15, and the changes made on the requester's feedback.

Revision note (2026-12-29): results of the fourth session (steps 27 to 30, to a high orbit) and the requester's notes on it; the change at 8 km as open work; the list of points the report must cover, from the sessions and from the requester's questions on launch site, consistency and other bodies.

Revision note (2026-12-29): the change at 8 km traced to the clouds by computation and mended in the shader instead of by a higher veil, after the requester's word that the Cape's fade is fine as it is.
