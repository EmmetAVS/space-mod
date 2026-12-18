# Prototype two craft on nearly identical orbits sharing one moving region

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node REGION-01 (`docs/roadmap.md`), a `research` node at verification level `review`. The binding requirements are in `docs/tasks/REGION-01-initial-similar-orbit-system.md`, cited here as R1 to R8. That file, with its contract document `docs/decisions/CORE-02-coordinate-time-identity.md`, wins over this one. The implementer never edits either; a requirement that proves wrong, ambiguous or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and the work that depends on it stops until the requester decides.

Contract revision: `6508f0afeb4884cbedd976ec56546005e70c1a64` (recorded at the first implementer start, 2026-12-18; the last commit on `main` to change the task spec or CORE-02). Name it in every candidate message.


## Purpose / Big Picture

Today every orbiting spacecraft in the mod is its own little world: its Minecraft position never changes, and the stars and the Earth are drawn around it from its orbit. Two craft flying in formation 50 m apart at 7.7 km/s would each see the other wherever it happens to stand in Minecraft, not where it really is. Phase 3 of the roadmap (DEMO-3) needs craft that meet to share one ordinary patch of the space dimension, a "region", whose origin travels with them through space so that only their relative motion appears in Minecraft. Nobody has yet tried this in the game.

After this work a developer can start a dedicated server and two game windows, spawn two placeholder craft, and put them with one command on nearly identical orbits about the Earth in one shared region. The players in them see each other at their true relative positions, drifting slowly as orbital mechanics says they should, while the Earth slides past the windows. The region's origin can be replaced ("recentred") in several ways while the players watch. A report, `docs/decisions/REGION-01-shared-moving-region.md`, says with measured numbers how accurately Minecraft positions match the true relative positions, whether recentring can be made invisible, whether players see each other move correctly, and where the approach breaks down (how big a region can be, how fast things may move in it, and how precise it stays). The code is a prototype in `prototypes/REGION-01/`; it is evidence, not product.


## Progress

- [x] (2026-12-18) Planning: task spec and this ExecPlan drafted; CORE-02, FLY-01, VEH-01's report and prototype, the product's craft, orbit and frame code, and the relevant Minecraft 1.21.1 sources read.
- [x] (2026-12-18) Contract revision recorded (implementer, first start).
- [x] (2026-12-18) Milestone 1: prototype build that compiles the product with one replaced file; the product's 46 GameTests pass in it; the root build is unchanged.
- [x] (2026-12-18) Milestone 2: independent relative-motion reference and the headless precision study.
- [x] (2026-12-18) Milestone 3: one shared region in the game (mapping, both origin rules, scenarios, kick, second region), with GameTests.
- [x] (2026-12-18) Milestone 4: recentring (jump, drift, coordinated jump; automatic trigger; players), with GameTests.
- [x] (2026-12-18) Milestone 5: headless limits (dimension height, below and above the build height, tall-dimension chunk cost, vertical excursion table, tracking and entity-ticking rules).
- [x] (2026-12-18) Milestone 6: telemetry, client frame recorder, analysis tools with tests, session automation (launch script, session runner, on-screen prompts and keys, proxy control), `TEST-SESSION.md`; the full step list run headless; dedicated-server smoke run. Commit and stop for the requester's session.
- [x] (2026-12-18) Requester: multiplayer session (R5), all 28 steps, from commit ca051cb. Recordings in `prototypes/REGION-01/run/session-20261218-135852/` (not committed); its `analysis.md` is kept as `prototypes/REGION-01/results/session-20261218-analysis.md`.
- [x] (2026-12-18) After the session: fixed the culling box in the prototype's craft file, added a held-C zoom (asked for by the requester), 64 GameTests pass.
- [x] (2026-12-18) Requester: second check of step 9 and steps 19 to 23 (`run/session-20261218-144559/`): the flicker is gone; steps 19 and 20 still jerk; in step 22 the Earth moves from beside player B to beneath them.
- [x] (2026-12-18) Milestone 7: analysis, report `docs/decisions/REGION-01-shared-moving-region.md`, candidate C1.


## Surprises & Discoveries

From the R5 session (2026-12-18). The requester's words are summarised by step; "measured" is from the recordings. Mapping error was 0 to rounding on all 357,790 server rows, so everything seen is in how clients draw.

- Requester: a slight ripple on a slowly moving craft (step 5 and generally). Measured: no vertical wobble; along the motion, 8 mm rms / 22 mm at most at 1 m/s on one client, under 1 mm on the other; 4–9 cm rms at 10 m/s, up to 0.4 m. Inference: the slow ripple is mostly edge aliasing (8 mm is well under a pixel at 50 m); the along-track unevenness comes from the client blending towards received positions instead of computing them.
- Requester: at step 8 (and similar) the other craft vanishes suddenly. Measured: last drawn about 150 m away; the server view distance is 10 chunks (160 blocks). Expected behaviour of entity tracking.
- Requester: step 9, strong flicker in first person only, on the kicked client. Measured: camera motion smooth, camera on the seat's eye point, own craft known to the client throughout. Inference, confirmed on the second check, where the flicker was gone: `getBoundingBoxForCulling` used only the current tick's pose while the frame is drawn up to 15 m behind it, so `CraftDrawing` culled the hull around its rider. The same code is in the product (`mod/`), which this node does not change.
- Requester: steps 15–18, flicker, jerks, players without craft, the Earth looking different. Measured: every 256 and 1,024 block jump, plain or coordinated, made each client remove the craft and re-add them (repeatedly on the way back), with no craft drawn for about 1 s; seated players showed as unseated. Without a craft the sky falls back to the default scene, hence the Earth. 16 and 64 block coordinated jumps: no removals, relative positions within 2 mm, no marks.
- Requester: steps 19 and 20, entities jerk side to side and settle. Measured: plain jumps leave craft, riders and camera up to 3.5 m out of step for a few frames (13 m after one 64 block jump). Marks in steps 15, 23 and 28 follow plain jumps of 64 or 65 blocks.
- Requester: step 22, the floating player loses sight of every craft and the Earth. Measured: the floating player moved about 1 m and stopped while the craft drifted away at 8 m/s; at about 160 m they left view. Cause: the velocity change given to a floating player is damped away by creative flight's own drag. Drift recentring therefore does not work for floating players as built. Mock players run no client physics, so no GameTest could show it.
- Requester: steps 23 and 28, one flicker of the screen and craft. Both marks follow a plain jump (the automatic one; the 64 block ones under 100 ms delay).
- Second check: in step 22 the Earth moves beneath the floating player about 48 s in, as the drifting craft pass 128 blocks and the product's sky falls back to its default scene.
- Analysis: the "up to 10 m/s" filter left the 10 m/s kick itself out, because the kick adds to the orbital drift. Its residual is 0.2 m, not the 0.1 m first shown.
- Coordinated jumps of 128 blocks ran in the drift steps without removals or marks.

Found during planning by reading the repository and the decompiled Minecraft 1.21.1 / NeoForge 21.1.268 sources (from the Gradle cache, `~/.gradle/caches/neoformruntime/intermediate_results/sourcesAndCompiledWithNeoForge_*_output.jar`). None has been run yet; each is a prediction for the prototype to confirm or refute.

- Observation: the space dimension is only 384 blocks tall today, not the 4,064 CORE-02 H5 allows.
  Evidence: `mod/src/main/resources/data/spacemod/dimension_type/space.json` has `"min_y": -64, "height": 384`, so y runs from −64 to 319. Relative motion along ecliptic north is native "up", so an out-of-plane separation of more than about 190 m from a region centred at y 128 leaves the build height.

- Observation: below y −128 (the minimum build height minus 64) the game treats an entity as fallen out of the world.
  Evidence: `Entity.checkBelowWorld` calls `onBelowWorld` when `getY() < getMinBuildHeight() - 64`; the default discards the entity and living entities take void damage instead. The product's craft skips `super.tick()` so it never runs this check, but a seated player is a living entity that still does.

- Observation: a client is sent an entity only if it is within the horizontal distance `min(tracking range, view distance × 16)` and the chunk holding the entity has already been sent to that client. Height plays no part.
  Evidence: `ChunkMap.TrackedEntity.updatePlayer` and `ChunkMap.isChunkTracked` (which also requires `!chunkSender.isPending(...)`). The craft entity's tracking range is 32 chunks (`mod/src/main/java/spacemod/craft/CraftEntities.java`), so the server's view distance (10 chunks, 160 blocks, by default) is the usual limit.

- Observation (prediction): a recentring jump larger than the distance to the edge of a player's already-sent chunks will make the server stop tracking the craft that player rides until the new chunks arrive. The client would then remove the craft, and with it the player's seat, for a moment.
  Evidence: the same `isChunkTracked` test; when a player moves, `ChunkMap.move` re-checks every tracked entity against the player's new, still pending, chunks.

- Observation: entity position updates are deltas in units of 1/4096 block; a change of more than about 8 blocks in one update, or 400 updates without a full one, sends a full teleport packet instead.
  Evidence: `ServerEntity.sendChanges` (the ±32767 range check and `teleportDelay > 400`).

- Observation: the client blends every received craft position over three ticks, whatever packet brought it, including teleports.
  Evidence: `ClientPacketListener.handleTeleportEntity` calls `entity.lerpTo(..., 3)`, and the product's `CraftEntity.lerpTo` always uses `LERP_STEPS = 3`. A seated player's camera follows its own craft's blended position, so a jump that moves everything at once may look still to a seated player, but a floating player's own position is not blended and would see the craft slide in over 150 ms.

- Observation: within one level tick the server sends entity updates (`getChunkSource().tick(...)`, which runs `ChunkMap.tick()`) before it ticks the entities. Positions set while entities tick therefore reach clients in the next tick, all in the same batch.
  Evidence: `ServerLevel.tick` and `ServerChunkCache.tick`.

- Observation: in the product, an orbiting craft's Minecraft position comes only from its debug motion (`CraftMotion`), evaluated in `CraftEntity.tick()`; its orbit never moves it. Its flight region (`CraftEntity.flightRegion`) uses the craft's current Minecraft position as anchor and its own state as origin, so each craft is its own region.
  Evidence: `mod/src/main/java/spacemod/craft/CraftEntity.java`, `tick()` and `flightRegion(long)`.

- Observation: players in the space dimension are weightless (`SpaceEnvironment` removes gravity), but the game still slows any free-floating entity every tick (air drag), so a floating player does not keep a velocity given to them. In a region they drift back to rest in Minecraft coordinates, which means at rest relative to the region's origin.
  Evidence: `mod/src/main/java/spacemod/space/SpaceEnvironment.java`; in `LivingEntity.travel` a player off the ground keeps 0.91 of its horizontal and 0.98 of its vertical velocity each tick, whatever the gravity, so a given velocity halves in under 8 ticks horizontally.

- Observation (implementation): a member whose chunk does not tick entities is no longer ticked, so the hook in its own tick never runs; left alone it stays where it stopped. R2 requires every member to be positioned in every tick the clock advances.
  Evidence: `LimitGameTests.memberLeavingTickingChunksIsStillPositioned`; before the region manager positioned such members itself, a craft kicked at 100 m/s froze 115 blocks from the anchor.

- Observation: a craft moved into a chunk that was never loaded is not listed by the level (`Level.getEntity`, so no command can name it), though the object remains and can be moved back, after which it ticks again.
  Evidence: the same test: `visible_to_the_level=false`, then `ticked_since=40` after an origin change.

- Observation: a newly spawned craft is not ticked until its chunk has finished loading, and a level with no players and no forced chunks stops ticking entities altogether after 300 ticks.
  Evidence: `ServerLevel.tick` (`emptyTime`); GameTests that ran alone in a batch saw no entity ticks until the test reset the level's empty time each tick.

- Observation: while the game is frozen, a ridden craft still ticks but the product returns from `tick()` before the positioner, one tick's motion behind the clock. The replaced file now positions it there too; an empty craft does not tick while frozen and stays one tick behind until the game runs.
  Evidence: a mapping error of 3 mm in the `frozenTimeMovesNothing` test before the change.

- Observation: a 4,064-block-tall space dimension costs, per empty chunk, a 5,465-byte chunk packet (106 bytes compressed) against 1,085 (81), about 1.1 KB saved against 0.46 KB, and about 1.0 s against 0.6 to 0.7 s to make 1,000 chunks.
  Evidence: `LimitGameTests.chunkCost` with and without `-Ptall`.

- Observation: above y 319 and below y −64 a craft and its seated rider behave as inside the build height; below y −128 a seated creative player takes void damage and dies while the craft stays.
  Evidence: `LimitGameTests` height tests (the test player's own tick is run by hand, and its change of dimension acknowledged, or it cannot be hurt).


- Observation: a craft moved by a long jump into an unloaded chunk can be saved away with it (`UNLOADED_TO_CHUNK`); the region then holds a dead object and positions nothing. A rider's chunk loading only follows the move once their client has answered.
  Evidence: a GameTest jumping 1,024 blocks and back found the first craft removed after 3 ticks. The region manager now loads each destination before moving (see the Decision Log).

- Observation: choosing floating players by their distance from the anchor left a player behind on the way back from a jump longer than the region's radius.
  Evidence: the whole-session GameTest logged `floating=0` for the last −1,024 jump of the floating step; `floatingPlayerComesBackFromALongJump` now covers it.

- Observation: a recentring to the members' mean state also takes their mean velocity, so one kick leads to one automatic recentring, after which the region moves with the craft.
  Evidence: the whole-session GameTest's events. The automatic steps therefore kick twice.

## Decision Log

- Decision: the analysis counts up to 10.5 m/s as "up to 10 m/s", reports each kick from the frames at its speed, and leaves sped-up frames out of the recentring residuals too.
  Rationale: see Surprises; a delay in universe time means nothing while time is sped up.
  Date/Author: 2026-12-18, implementation agent.

- Decision: after the session, cull a craft over both its previous and current tick's places (prototype's craft file), with a GameTest, and ask the requester to re-check steps 9, 19 and 23. The zoom (hold C) is test-session convenience only, in the prototype.
  Rationale: the culling explanation is cheap to fix and cannot be checked without a window; Milestone 7 allows a short second session.
  Date/Author: 2026-12-18, implementation agent.


- Decision: write a task spec although the roadmap makes it optional for research nodes.
  Rationale: the scenarios, working targets, the hands-on session and what the report must answer should be the requester's to approve, as for VEH-01.
  Date/Author: 2026-12-18, planning agent.

- Decision: the region manager positions, at the end of a tick, every loaded member whose own tick did not run (the hook still positions those that tick, so that riders follow in the same tick). This replaces the planning decision that such a member is left alone and only reported.
  Rationale: the spec, which wins over this plan, has the server set each member's native position in every tick in which the clock advances (R2). A member in an unloaded state (removed from the level) still cannot be positioned; that is reported.
  Date/Author: 2026-12-18, implementation agent.

- Decision: a floating player's change of velocity at a recentring is applied by the client, from the same message that carries the coordinated shift; the server's teleport moves them relatively.
  Rationale: a player's motion is computed on their own client, so setting it on the server would replace the client's velocity rather than add to it. A relative teleport makes the client shift its position and previous position and keep its motion.
  Date/Author: 2026-12-18, implementation agent.

- Decision: a change of origin rule (coasting reference to following a member, and back) goes through the same code as a recentring, and floating players are moved with everything else.
  Rationale: it is a replacement of the origin (CORE-02 H3).
  Date/Author: 2026-12-18, implementation agent.

- Decision: before a recentring moves anything, each member's destination chunk is loaded and held by a ticket that expires after 200 ticks, and the chunk loading of riders and floating players is moved with them at once. Floating players are those near the anchor or near any member.
  Rationale: without it a long jump can lose a craft. It does not stop a client from dropping an entity whose chunk it has not yet received; whether a player sees that is for the session to show (R6).
  Date/Author: 2026-12-18, implementation agent.

- Decision: the step list is data with typed actions, carried out through the region manager's own methods rather than command strings. Every step sets up its own craft in a fresh patch of space, so that any step can be repeated, skipped or started from (`session.sh --step N`).
  Rationale: the list can be checked without Minecraft, and no step depends on how the one before it ended.
  Date/Author: 2026-12-18, implementation agent.

- Decision: the analysis matches drawn positions to the server's by universe time, as R6 says, using each client's display clock, and fits the delay from −200 to 500 ms. Frames drawn while universe time ran faster or slower than its ordinary pace are left out of the fit and counted. Events (recentrings, removals, seat changes, traffic) are matched by wall clock, which is common to one machine. Traffic is reported per proxy connection, one per client.
  Rationale: during a sprint a delay in universe time means nothing. The display clock can lead or lag what is drawn, so a negative fitted delay has to be expressible.
  Date/Author: 2026-12-18, implementation agent.

- Decision: in the headless run of the step list only, the session runner loads and holds the chunks around each step's anchor.
  Rationale: a GameTest server ticks far faster than it loads chunks.
  Date/Author: 2026-12-18, implementation agent.

- Decision: the requester runs the two-window session by hand from written instructions; the implementation agent prepares everything else and analyses the recordings.
  Rationale: agent sessions cannot open game windows, and "invisible to players" needs players. VEH-01 worked this way. The requester may change this at approval.
  Date/Author: 2026-12-18, planning agent.

- Decision: the prototype is a standalone Gradle build in `prototypes/REGION-01/` that compiles the product's `core` and `mod` sources unchanged, except `mod/src/main/java/spacemod/craft/CraftEntity.java`, which it replaces by a copy with one small hook. Its jar is the `spacemod` mod plus a prototype package `region01`.
  Rationale: the region question depends on the product's real craft, seats, synchronization, sky and clock, and reusing them unchanged gives evidence about what REGION-04 will actually build on. A copy of the whole vehicle stack, as VEH-01 had, would be stale and large. Changing `mod/` is not allowed (R1). Alternatives considered: steering the product craft each tick through its public debug-velocity method (works without a copy but hides the positioning in a trick that depends on predicting the next tick's time); a Mixin (an injected patch, unfamiliar and fragile for this purpose). A single mod ID avoids a second `@Mod` class: prototype classes register themselves with `@EventBusSubscriber(modid = "spacemod")`.
  Date/Author: 2026-12-18, planning agent.

- Decision: a member craft's Minecraft position is set inside its own tick, through the hook, from its astronomical state at the clock's current time.
  Rationale: the game positions riders right after their vehicle ticks, so riders move in the same tick as their craft, which VEH-01 found necessary to avoid a one-tick camera jump when a pose is set abruptly. The cost is that a craft whose chunk does not tick entities is not repositioned; that is one of R7's limits to report, not to fix.
  Date/Author: 2026-12-18, planning agent.

- Decision: the session is scripted end to end (R5): a launch script, a server-side session runner that performs every step, on-screen step prompts on both clients, keys to pause, repeat, skip, mark "I noticed something" and rate a step, and recordings started and stopped by the server.
  Rationale: the requester asked to watch rather than copy commands between two client chats and a server console. Scripting also makes the steps exactly repeatable and puts precise step boundaries into the recordings, which the analysis needs anyway.
  Date/Author: 2026-12-18, requester; design by the planning agent.

- Decision: build three recentring methods before the session: plain jump (CORE-02 H3 as written), drift (origin velocity only), and coordinated jump (each client shifts everything in the region in one frame when told to).
  Rationale: source reading predicts that the plain jump will be visible to a floating player (blending) and will lose a seated player's craft for a moment when the jump is longer than the distance to the edge of the chunks already sent (see Surprises). Building the most likely remedies before the only session avoids a second session. R3 requires at least jump and drift, and a remedy if a jump is visible. If the coordinated jump costs more than about one working day, drop it, record why, and rely on spaced small jumps as the remedy.
  Date/Author: 2026-12-18, planning agent.

- Decision: recentring is exercised only with the coasting-reference origin. With the follow-a-member origin the followed craft never moves in Minecraft, as in FLY-01; that rule is compared with the coasting reference only in `pair` and `kick` (R4).
  Rationale: keeps the comparison to the question H2 asks (does a reference trajectory beat following one occupant) without doubling every recentring run.
  Date/Author: 2026-12-18, planning agent.

- Decision: kicks are given in native axes (blocks per second along Minecraft x, y, z) and converted to astronomical axes with `Mᵀ`.
  Rationale: the session's instructions can then say "push B towards the east at 10 m/s" and the players see exactly that.
  Date/Author: 2026-12-18, planning agent.

- Decision: the independent relative-motion reference integrates the difference between the two craft directly ("Encke's method"), with the small difference of gravitational accelerations computed without subtracting nearly equal large numbers, and is validated against two closed-form cases.
  Rationale: the question is whether subtracting two independently propagated positions of order 10⁷ to 10¹¹ m gives a relative position good to a millimetre. A reference that also subtracted two large positions could share the same error and could not answer it.
  Date/Author: 2026-12-18, planning agent.

- Decision: players who are floating in a region when its origin changes are given the same change of Minecraft position and velocity as the craft; whatever Minecraft does to them afterwards (drag) is measured and reported, not corrected.
  Rationale: that is what physics asks for; correcting the game's player movement is outside this prototype.
  Date/Author: 2026-12-18, planning agent.

- Decision: working targets in R6 are 1 mm for the server's mapping, 1 cm and 1 mm per tick for the precision of relative positions, 250 ms of delay and 0.1 m of residual for what clients display, and 1 cm for a rider's camera.
  Rationale: 1 mm cannot be seen; CORE-01 promises about 1 cm over one orbit (`docs/tasks/001-orbital-simulator.md`, accuracy targets), so relative positions cannot be promised better than that in general, but per-tick changes must be far smaller or craft would shake; VEH-01 measured 0.02 m rms unevenness at 40 m/s and 0.35 mm rider-camera error with the same synchronization, and a 150 ms blend plus a 100 ms clock lag bound the delay. Targets that are not met are findings.
  Date/Author: 2026-12-18, planning agent.


## Outcomes & Retrospective

Nothing yet. At acceptance, record what was learned, the tiers used (`space-agent usage REGION-01`), the number of candidates and the number of requester interventions.

2026-12-18, after Milestone 6 (implementation agent): everything that can be established without players is built and passes. The prototype build's 63 GameTests (the product's 46 among them), 15 JUnit tests and 7 tool tests pass; the root build passes; `core/` and `mod/` do not differ from `main`. The whole step list runs headless with 92 recentrings, none changing a state or a seat, and no mapping error beyond rounding. Not yet known, and only the session can show it: whether anything is visible to a player, the client delay and residual, traffic, and whether the client code runs at all. No candidate is committed until then.

2026-12-18, Milestone 7 (implementation agent): the node's question is answered yes, with the limits in the report. The one recentring method that players did not notice was the one built in case the plain jump failed. Two things were only found by the players: the culling fault (a product fault) and the floating player left behind by drift, neither of which a headless test could show. One session and one short recheck; no change request.

## Context and Orientation

This section explains everything the work relies on. Read it before touching code.

**Repository layout.** `core/` is the simulation library: pure Java 21, no Minecraft classes (the build enforces this). `mod/` is the NeoForge mod for Minecraft 1.21.1 that embeds `core`. `prototypes/VEH-01/` is an earlier prototype: a standalone Gradle build that nothing else includes, with tools this work reuses. `docs/` holds the roadmap, task specs, decisions and plans. The Gradle wrapper is `./gradlew` at the root; the version catalog is `gradle/libs.versions.toml` (NeoForge 21.1.268, ModDevGradle 2.0.150, JUnit). Root `gradle.properties` sets `mod_id=spacemod`, `mod_name=Space Mod`, `mod_version=0.1.0`.

**Frames and the mapping.** CORE-02 (`docs/decisions/CORE-02-coordinate-time-identity.md`) fixes the conventions. Astronomical positions and velocities are SI (metres, m/s) in a frame centred on a body (Sun, Earth or Moon) with ecliptic axes: +Z is ecliptic north. Universe time `t` is a 64-bit count of microseconds; one normal game tick is exactly 50,000 µs. Minecraft ("native") coordinates are blocks, 1 block = 1 m, with +y up. A fixed rotation `M` turns astronomical axes into native ones: native x = X, y = Z, z = −Y, so ecliptic north is "up". A region is an anchor `A` (a native point) and an origin state `O(t)` (body, position `r_O`, velocity `v_O`); an object at `(r, v)` about the same body at the same `t` belongs at native position `n = A + M (r − r_O)` with native velocity `u = M (v − v_O)` blocks per second. The inverse is `r = r_O + Mᵀ (n − A)`, `v = v_O + Mᵀ u`. CORE-02 §9 lists hypotheses this node tests: H1, the region's axes do not rotate (so the stars stand still and the Earth moves past the windows); H2, `O(t)` is a coasting trajectory computed by the core, not tied to one craft; H3, the origin can be replaced unnoticed by shifting every native position by `−M Δr_O` and velocity by `−M Δv_O` in one tick; H4, positions set by the server once per tick and blended by clients look smooth; H5, one shared dimension can host many such regions of ordinary chunks, and at most 4,064 blocks of height is enough.

**What "nearly identical orbits" look like in a region with fixed axes.** Two craft on the same circular orbit, B 50 m behind A, keep a constant 50 m separation along the direction of flight. That direction turns once per orbit (about 92 minutes at 400 km). In a region whose axes do not turn, B therefore circles A once per orbit at 50 m, at about 0.06 m/s. If B's orbit is a little higher (by `Δa` metres), B also falls behind at about `1.5 · n · Δa` m/s, where `n` is the orbital rate (about 1.13·10⁻³ rad/s at 400 km), so 100 m higher gives 0.17 m/s. If B's orbit is tilted by a tiny angle, B moves out of A's orbital plane and back once per orbit; with the orbit in the ecliptic plane, that is straight up and down in Minecraft. These are the motions the scenarios show.

**Product code this work uses** (all unchanged except the one replaced file):

- `core/src/main/java/spacemod/frames/RegionFrame.java`: the region mapping as a record `RegionFrame(Vector3 anchor, AstroState origin)` with `toNative(AstroState)`, `toAstro(NativeState)` and `toRegion(RegionFrame, NativeState)`. It subtracts the large astronomical quantities first, to keep block-scale detail. `NativeAxes.toNative(Vector3)` and `toAstro(Vector3)` apply `M` and `Mᵀ`. `AstroState(String body, long t, StateVector state)` is a state about a body at a time; `StateVector(Vector3 position, Vector3 velocity)`; `Vector3` has `plus`, `minus`, `scale`-style helpers.
- `core/src/main/java/spacemod/orbit/KeplerPropagator.java`: CORE-01's two-body propagator, `propagate(StateVector, double mu, double seconds)` returning `PropagationResult.Success` or `Failure`.
- `mod/src/main/java/spacemod/coast/CoastingOrbit.java`: unpowered motion about one catalog body, held as an anchor state. `stateAt(long t)` returns `At(AstroState)` or `Failed`; `advanceTo(long now)` moves the anchor forward in whole 30-day hops. It has no Minecraft imports and can be used in unit tests. `Bodies.CATALOG` is the body catalog (`BodyCatalog`, with `body(id).mu()` and `.radius()`; ids `spacemod:earth`, `spacemod:moon`, `spacemod:sun`). `Placement.circular(Body, altitudeMetres, inclinationDegrees)` gives the state of a circular orbit at position `(R + h, 0, 0)`.
- `mod/src/main/java/spacemod/craft/CraftEntity.java`: the placeholder craft (VEH-02, FLY-01, CTRL-01). It has a random `craftId()`, an optional orbit (`orbit()`, `placeInOrbit(AstroState)`, `astroState(long t)`), seats and riders (`positionRider` puts each rider at its seat's eye point from the craft's pose), and a debug motion (`CraftMotion`) from which `tick()` sets its Minecraft position each server tick. On clients it blends towards each received position over three ticks (`lerpTo`, `clientTick`). The entity type is registered in `CraftEntities` with tracking range 32 chunks and update interval 1.
- `mod/src/main/java/spacemod/clock/WorldClock.java`: `WorldClock.of(server).micros()` is the universe time; it advances by 50,000 µs in each tick in which the game runs normally and stands still under `/tick freeze`.
- `mod/src/main/java/spacemod/craft/OrbitCommands.java` and `CraftCommands.java`: `/spacemod craft spawn <x> <y> <z> <yaw>`, `/spacemod craft orbit <craft> earth circular <km>`, `/spacemod craft orbit <craft> info`, seat commands. `/spacemod space enter @s` moves a player into `spacemod:space`.
- `mod/src/main/java/spacemod/sky/` and `mod/src/main/java/spacemod/client/`: the sky. A seated player sees the sky from their craft's astronomical state (FLY-01 R5), so recentring cannot change the sky. `DisplayClock` is the client's smoothed universe time, about 100 ms behind the server's.
- `mod/src/main/java/spacemod/gametest/`: about 54 product GameTests, registered with `@GameTestHolder(SpaceMod.MOD_ID)`; `SpaceTestLevel` gives tests access to the space level.
- `mod/build.gradle.kts`: how the product mod is built and run (runs `client`, `client2`, `server` with `-PsmokeStop`, `gameTestServer` that also checks its log reports completed tests). Copy its patterns.

**VEH-01 prototype tools** to copy and adapt (do not change the originals): `prototypes/VEH-01/tools/delayproxy.py` (a TCP proxy that adds delay and jitter and logs bytes per second each way), `prototypes/VEH-01/tools/analyze.py` and `test_tools.py` (analysis of per-frame recordings, with tests), `prototypes/VEH-01/src/main/java/veh01/client/FrameRecorder.java` (a client command that writes one CSV row per rendered frame), and `prototypes/VEH-01/TEST-SESSION.md` (how a requester session was written). `prototypes/VEH-01/README.md` shows how a standalone prototype build is documented.

**Minecraft facts this plan relies on** are listed in Surprises & Discoveries with the source location of each. Re-check any that a result seems to contradict.

**Terms used below.** A *member* is a craft the prototype has put in a region. A *floating player* is a player in the space dimension near a region who is not seated. *Recentring* replaces the origin without changing any astronomical state. A *jump* recentring moves everything in the region in Minecraft in one tick; a *drift* recentring changes only the origin's velocity; a *coordinated jump* is a jump that each client also applies to everything in its own world in one frame, so nothing needs to be blended. A *kick* is an instantaneous change of a craft's velocity. *Mapping error* and the other measured quantities are defined in the task spec, R6.


## Plan of Work

The work proceeds in seven milestones. Each ends with something that runs and a commit (`REGION-01: <what> (M<n>)`).

### Milestone 1: the prototype build

Create `prototypes/REGION-01/` as a Gradle build of its own, modelled on `prototypes/VEH-01/settings.gradle.kts` and `build.gradle.kts` and on `mod/build.gradle.kts`: `settings.gradle.kts` (plugin repositories, the foojay toolchain plugin, the root version catalog `../../gradle/libs.versions.toml`, `rootProject.name = "region01-prototype"`), `gradle.properties` (`mod_id=spacemod`, `mod_name=Space Mod (REGION-01 prototype)`, `mod_version=0.0.1`, `org.gradle.jvmargs=-Xmx3g`), `.gitignore` containing `run/` and `results/raw/`, and `build.gradle.kts`.

The build compiles three sets of sources into one mod jar: the product core (`../../core/src/main/java`), the product mod, and the prototype's own `src/main/java`. Add the product mod's sources through a Gradle `Sync` task that copies `../../mod/src/main/java` into `build/product-src/java` while excluding every file the prototype replaces (initially only `spacemod/craft/CraftEntity.java`), and add that task's output as a source directory; a plain `exclude` on the source set would also exclude the prototype's replacement, which has the same path. Use `../../mod/src/main/resources` as a resource directory (it holds `META-INF/neoforge.mods.toml`, expanded with the three properties as in `mod/build.gradle.kts`, the assets and the space dimension's data) together with the prototype's `src/main/resources`, and apply the product's access transformer, `../../mod/src/main/resources/META-INF/accesstransformer.cfg`. Unit tests in `src/test/java` use JUnit as the product does and must not load Minecraft classes. Define the runs `client` (username PlayerA), `client2` (PlayerB, own game directory), `server` (with `standardInput` forwarded and the same `-PsmokeStop` property as the product), and `gameTestServer` with the product's log check, each with its game directory under `prototypes/REGION-01/run/`.

Copy `mod/src/main/java/spacemod/craft/CraftEntity.java` to `prototypes/REGION-01/src/main/java/spacemod/craft/CraftEntity.java` and add only this: a public static field `positioner` of a new nested interface `NativePositioner` with one method returning the native position (or empty) for a craft at universe time `now`; in `tick()`, on the server, after the orbit and flight have been brought up to `now` and after the debug motion has been evaluated, if `positioner` returns a position, call `setPos` with it instead. Rotation, seats, orbits, flight and saving stay as they are. Add a method `shiftClientState(Vec3 delta)` for the client side that adds `delta` to the position, the previous position (`xo`, `yo`, `zo`, `xOld`, `yOld`, `zOld`) and the blend target, for the coordinated jump in Milestone 4. Keep a comment at the top of the copy naming the product commit it was copied from, so a later reader can diff it (`git diff <commit>:mod/src/main/java/spacemod/craft/CraftEntity.java prototypes/REGION-01/src/main/java/spacemod/craft/CraftEntity.java`). If `main` changes the product file during this work, re-copy it and re-apply the hook.

Write `prototypes/REGION-01/README.md` like VEH-01's: what the prototype is, how to build and run it, the commands, and the replaced files with their reasons.

Result: `./gradlew -p prototypes/REGION-01 build` succeeds; `./gradlew -p prototypes/REGION-01 runGameTestServer` runs the product's GameTests and all pass; `./gradlew build` at the root behaves as before.

### Milestone 2: the independent reference and the precision study

This milestone needs no Minecraft and can be done in parallel with Milestone 3. Put the code in `prototypes/REGION-01/src/main/java/region01/math/` (no Minecraft imports).

`RelativeReference` computes the relative state `δ = (r_B − r_A, v_B − v_A)` of craft B with respect to craft A over time, without subtracting two large positions. It integrates `dδ/dt = (δv, δa)` with a fixed-step fourth-order Runge–Kutta method, step at most 0.05 s about the Earth and the Moon (one tick) and at most 10 s about the Sun, where A's own state `r_A(t)` at each sub-step comes from `KeplerPropagator` and the relative acceleration is

    δa = −(μ / |r_A|³) · (δ + g · (r_A + δ)),   g = (1 + q)^(−3/2) − 1,   q = (2 r_A·δ + δ·δ) / |r_A|²

with `g` computed as `Math.expm1(-1.5 * Math.log1p(q))`, so that it stays accurate when `q` is tiny. Validate it in unit tests against two closed forms, each over one full orbit about the Earth at 400 km, requiring agreement within 10⁻⁶ m: (1) B on A's circular orbit shifted by a phase angle `φ`: in the orbit's own plane `δ(θ) = 2R sin(φ/2) · (−sin(θ + φ/2), cos(θ + φ/2))`; (2) B on a circular orbit of the same radius whose plane is tilted by `Δi` about the line through both craft's starting point: `δ(θ) = R sin θ · (0, −2 sin²(Δi/2), sin Δi)` in axes where both start on the x axis and A moves in the xy plane. Both formulas avoid subtracting nearly equal numbers.

`Scenarios` computes the two craft states for each of R4's scenarios about a body at a universe time, from `Placement.circular` and small exact changes (a phase rotation, a radius change, a plane tilt). Choose and document the exact values: suggested starting points are `pair` with B 50 m behind A; `drift` with B 100 m higher and 300 m ahead, so A overtakes B in about half an hour of game time at about 0.17 m/s and passes 100 m from it (use `/tick sprint` in the session to see it sooner); `cross` with a tilt giving 100 m out of plane; `tilted` as `pair` at 75° to the ecliptic. Unit tests check each scenario's separation and relative speed against the intent.

`PrecisionStudy` is a `main` program run by a Gradle `JavaExec` task `precisionStudy`. For each orbit in R4 (Earth 400 km, Earth geostationary radius 42,164 km, Earth eccentricity 0.7 with periapsis 400 km starting 10 minutes before periapsis, Moon 100 km, Sun 1 au) and separations of 10 m, 100 m, 1 km and 10 km, it propagates both craft with `CoastingOrbit` exactly as the product does, forms `r_B − r_A`, and compares it with `RelativeReference`: once per simulated tick (50 ms) for the first 10 minutes and once per simulated second for the rest of one orbit (one day at 1 au). It reports the largest error, the largest change of the error between consecutive samples (per tick where sampled per tick), and the time taken. Write the table to `prototypes/REGION-01/results/precision.md` (committed; it is small) and keep any raw output under `results/raw/` (ignored).

Result: unit tests pass, including both closed forms; `./gradlew -p prototypes/REGION-01 precisionStudy` prints and writes the table.

### Milestone 3: one shared region in the game

Add the Minecraft side in `prototypes/REGION-01/src/main/java/region01/`.

`Region` holds a name, the anchor `A`, the origin rule (coasting reference: a `CoastingOrbit`; or follow a member: that craft's ID), the member craft IDs, the automatic-recentring settings and a horizontal radius (default 512 blocks) within which floating players count as in the region. `RegionManager` (server only, one instance per server, kept in memory and not saved) holds the regions and implements `CraftEntity.NativePositioner`: for a member craft at `now` it builds a `RegionFrame` from `A` and `O(now)` and returns `A + M (r − r_O)` from the craft's `astroState(now)`; for any other craft it returns empty, so non-members behave exactly as in the product. Install it on server start and clear it on server stop. A coasting-reference origin is created from the mean of the members' positions and velocities at the current `t`, as a `CoastingOrbit` about the members' common body; advance it with `advanceTo(now)` once per tick, as the product does for craft.

Add `RegionCommands` under `/region01`, permission level 2:

    /region01 create <region> <x> <y> <z>                 new region with that anchor
    /region01 add <region> <craft>                        craft ID prefix; must be orbiting the same body
    /region01 scenario <scenario> <region> <craftA> <craftB>
                                                          places both on the scenario's orbits at the
                                                          current time, adds them, coasting origin
    /region01 origin <region> coasting | follow <craft>
    /region01 kick <craft> <vx> <vy> <vz>                 m/s along native x, y, z; changes the orbit
    /region01 info <region>                               anchor, origin, members, their native
                                                          positions, separations and mapping errors
    /region01 remove <region>

A kick replaces the craft's orbit with one whose velocity is changed by `Mᵀ (vx, vy, vz)` at the current time, using the product's `placeInOrbit`. Scenario placement uses `placeInOrbit` too.

GameTests in `region01/gametest/`, registered under the `spacemod` namespace: the mapping error of both members is at most 1 mm after each of several ticks, with the clock advancing and with a seated mock player; the scenario `pair` gives the intended separation; following a member keeps that member at the anchor; a kick moves the kicked craft in Minecraft at the kicked speed and in the kicked direction; a second region 100,000 blocks away with one craft keeps its own mapping and does not change the first region's members.

Result: on a server, `/region01 scenario pair r1 <a> <b>` puts both craft at their true relative positions around the anchor, and they then move as orbital mechanics says.

### Milestone 4: recentring

Add recentring to `RegionManager`, applied at the start of a server tick (in `ServerTickEvent.Pre`, before any level ticks), so that every member and every rider moves in the same tick and all their new positions leave the server in the same batch.

Jump: compute the new origin as the members' mean state now; `Δr_O` and `Δv_O` are new minus old at the same `t`. Replace the origin. Member craft will be repositioned by their own ticks through the positioner; their riders follow. Move each floating player in the region by `−M Δr_O` with a teleport (`ServerPlayer.teleportTo` in the same level, keeping their look) and change their velocity by `−M Δv_O` (`setDeltaMovement` and `hurtMarked = true` so the client is told). A command option limits the jump to a given number of blocks by choosing `Δr_O` along the same direction with that length, so that 16, 64, 256 and 1,024-block jumps can be tried (R3).

Drift: keep `r_O`, and change `v_O` by `Δv = Mᵀ (n_mean − A) · s / |n_mean − A|`, where `n_mean` is the members' mean native position and `s` a native speed (default 1 m/s, settable); the members then move towards the anchor at `s`. When the mean comes within a small distance of the anchor (default 4 blocks), apply a second velocity change that makes the mean native velocity zero. Floating players receive the same velocity changes. No position changes.

Coordinated jump: as jump, but first send each player in the region a custom network payload (`region01:shift`, carrying the native shift) on the same connection, before the tick's entity updates. The client handler shifts its own player (position and previous position) and every craft entity in its level that belongs to the region by the same amount, through `shiftClientState`, so that when the new positions arrive they equal what the client already shows and nothing is blended. Register the payload with NeoForge's payload registration event; check how the product registers its own payloads and copy that pattern.

Automatic recentring: once per second, if the members' mean native position is more than a horizontal distance (default 64 blocks) or a vertical distance (default 32 blocks) from the anchor, recentre with the region's chosen method. `/region01 recentre <region> jump [<blocks>] | drift [<speed>] | coordinated` and `/region01 auto <region> off | jump | drift | coordinated [<horizontal> <vertical>]` drive it.

Every recentring is logged (Milestone 6) with the method, `Δr_O`, `Δv_O`, every member's astronomical state before and after (they must be bit-identical), every pairwise native difference before and after, and every member's riders and seats before and after.

GameTests: for each method, astronomical states are bit-identical across recentring; pairwise native differences change by at most 1 mm; a seated mock player is still in the same seat after the tick and within 1 cm of the seat's eye point; a floating mock player is shifted by the same amount as the craft (jump) or not at all (drift).

Result: on a server, each method can be triggered by command and automatically, and `/region01 info` shows the new origin with members back near the anchor.

### Milestone 5: limits that can be found without players

Answer as much of R7 as possible without windows, by GameTests, small programs and reading the game's source, and put the findings in the report draft (`docs/decisions/REGION-01-shared-moving-region.md`) as they come.

Vertical room: GameTests (or a scripted dedicated-server run) place a member with a seated mock player above y 319 and below y −64 and −128, and record what happens to the craft and the player over a few seconds (stays, takes damage, dies, is removed). Tall dimension: add a Gradle property `-Ptall` that makes the prototype's build replace the space dimension type by one with `"min_y": -2032, "height": 4064, "logical_height": 4064` (the prototype's own copy of `data/spacemod/dimension_type/space.json`, used only when the property is set; never edit the product's). With and without it, measure in a GameTest the size in bytes of the chunk packet a client would receive for an empty space chunk (serialize `ClientboundLevelChunkWithLightPacket` for a loaded chunk, before and after compression at the server's default threshold), the time to load 1,000 empty chunks, and the saved size; use a new world for each. Vertical excursion: a small program computes, for separations of 10 m, 100 m, 1 km and 10 km along the direction of flight and across the orbital plane, and orbits inclined 0°, 23.4°, 52°, 75° and 90° to the ecliptic, the largest vertical native excursion of B from A over one orbit; put the table in the report with a short assessment of giving each region a constant rotation of its own so that its orbital plane is horizontal (what it would fix, and what it would change: CORE-02 §5's single `M`, the sky renderer, deployed stations). Tracking and ticking: from the sources listed in Surprises, state the horizontal limit for seeing another craft and what a member does when its chunk is loaded but does not tick entities, or is not loaded; confirm in the session where possible.

Result: these R7 items have evidence before the session; the session confirms the ones that need players.

### Milestone 6: measurement tools, session instructions, and the stop

Server telemetry: `/region01 log start <label>` and `stop` write `run/<game dir>/region01/server-<label>.csv`, one row per tick per region member (universe time, tick count, origin position and velocity relative to its body, anchor, the member's ID, astronomical position and velocity, native position after the tick, mapping error, riders and seats) and one row per event (recentring with its details, kick, member added or removed). Write astronomical values with full double precision.

Client recorder: copy VEH-01's `FrameRecorder` as `region01/client/RegionRecorder.java` and adapt it: `/region01rec start <label>` and `stop` write one row per rendered frame with wall-clock nanoseconds, the client's display universe time, the partial tick, the camera position, the local player's vehicle and seat, and for every craft entity in the client's level its ID and drawn position (`pose(partialTick)`); plus one row per event: a craft or player added to or removed from the client's world, a seat change, a coordinated shift received, a disconnect. Find how the product's client reaches its `DisplayClock` and read the same value.

Analysis: copy VEH-01's `delayproxy.py` and adapt `analyze.py` into `prototypes/REGION-01/tools/`. The analysis joins each client recording with the server CSV by universe time and computes, per run: the displayed relative position against the server's relative native position at the same universe time minus a delay fitted by searching 0 to 500 ms in 5 ms steps (report the delay and the residual's rms and maximum); the rider camera's distance from its seat's eye point; for every recentring, the same figures within 2 s of it and every add, remove, seat-change or disconnect event in that window; and traffic per second per client from the proxy's log, before, during and after each recentring and during each kick. Write Python unit tests with synthetic recordings: a known delay is recovered, a synthetic one-frame jump inside a recentring window is reported, a removal event is reported.

Session automation (R5: the requester watches, and types no commands). Build these four pieces.

First, a launch script, `prototypes/REGION-01/tools/session.sh`, that prepares a fresh server directory from a template (as VEH-01's `server-template/` did: `server.properties` with `online-mode=false`, view distance 10, simulation distance 10, both player names as operators, a flat world), then starts the dedicated server, the delay proxy (at no delay) and both clients, each in the background with its output in `run/session-<timestamp>/`, and stops them all when the server stops. The clients should join by themselves: Minecraft 1.21.1 accepts `--quickPlayMultiplayer 127.0.0.1:25566` on its command line, so pass it through the run configuration's program arguments (check that ModDevGradle forwards it; if not, add the argument to the `client` and `client2` runs behind a Gradle property such as `-PautoJoin`). If auto-join proves impossible, the script prints one instruction and the requester clicks once per client.

Second, a session runner on the server, `region01/session/SessionRunner.java`, started with `/region01 session start` (the launch script can type it into the server's standard input once both players have joined, or the runner can start on its own when PlayerA and PlayerB are both online). It holds the session as an ordered list of steps in code, `region01/session/SessionSteps.java`, each with a number, a short title, the text to show the players, a duration, and the actions to perform at its start and along the way, expressed as calls to the same Java methods the `/region01` and `/spacemod` commands use (or as command strings run with the server as source, which is simpler and exercises the commands). The actions cover everything a player or operator would otherwise type: moving both players into the space dimension, spawning and placing craft, seating and unseating players, scenarios, kicks, recentring, `/tick sprint`, changing the proxy's delay, and starting and stopping the server log and both clients' recordings. Steps advance on their own when their time is up. The runner writes a row to the server log at every step start and end.

Third, client support, `region01/client/SessionHud.java` and key mappings: a small on-screen panel (drawn with the GUI layer event) showing the step number and title, what to watch for, and the time left; keys, registered as normal key mappings so the requester can rebind them, to pause or resume, repeat the step, skip it, mark "I noticed something" (written to the client's recording and sent to the server log), and rate the step from 1 ("broken") to 5 ("perfect") with the number keys while a rating prompt is shown at the end of each step. Server-to-client and client-to-server messages are small custom payloads (`region01:session_step`, `region01:record`, `region01:session_key`); register them the way the product registers its own. Recordings start and stop when the server tells each client to, with the step number in the file name or in every row.

Fourth, proxy control: extend the copied `delayproxy.py` with a control port on 127.0.0.1 (one line per command, for example `delay 100 30` and `delay 0 0`), so the runner can change the delay without anyone reconnecting. If changing the delay on an open connection turns out to be unreliable, the step that needs delay reconnects both clients itself (disconnect and `--quickPlayMultiplayer` again is not available inside a running game, so in that case the runner asks both players by on-screen prompt to rejoin, the only manual action left, and says so in `TEST-SESSION.md`).

At the end the runner shows a short summary on screen and writes `session-summary.csv` (step, start and end universe time, ratings, marks), which the analysis reads. Unit-test `SessionSteps` without Minecraft (every step has a duration, a text, and only known actions; the steps cover every R5 item), and add a GameTest that runs the whole step list at high speed with two mock players and checks that every action succeeds, so that the session cannot fail halfway for a scripting error.

Session instructions: `prototypes/REGION-01/TEST-SESSION.md`, written for the requester. It explains how to start (one command), what the panel and keys do, what to do if something goes wrong (pause key; how to restart from a given step with `/region01 session start <step>` typed once into the server window), and lists the steps with what each shows, so the requester can read ahead. It states the setup (dedicated server with view distance 10 and simulation distance 10, recorded in the report; two clients through the proxy, with no delay unless a step says otherwise; creative mode; both players record every frame). The steps cover everything R5 lists. Include: a `kick` step in which B's player first gets up, so that B flies away unoccupied, to see what an unoccupied member does beyond the simulation distance; a `cross` step with the anchor high enough that B goes above y 319; the `far` step at an anchor of x 29,000,000; jumps of each size with both players seated and with one floating; and `/tick sprint` steps long enough for `drift` and `cross` to show their motion and for automatic recentring. Keep it to about an hour.

Smoke run: `./gradlew -p prototypes/REGION-01 runServer -PsmokeStop` exits 0. Commit, mark this milestone done in Progress with the remaining step "Requester: multiplayer session", and stop. Tell the requester the exact commands to start the session.

### Milestone 7: analysis, report, candidate

After the requester's session (their recordings are under `prototypes/REGION-01/run/`, which is not committed), run the analysis, record the requester's impressions, and write the report `docs/decisions/REGION-01-shared-moving-region.md` covering every item of R8, in the style of `docs/decisions/VEH-01-flight-representation.md`: a summary with the answers first, then evidence per hypothesis, the tolerance table (R6), recentring, the origin rule, limits (R7), defects found, what was not tested, and what later nodes may reuse or must rewrite. A step not run is "not tested", never "yes". If something must be fixed and re-run, say so and either do a short second session or report the gap. Then commit the candidate.


## Concrete Steps

All commands run from the repository root of the node worktree, `/Users/aarush/dev/space-mod/.claude/worktrees/REGION-01-initial-similar-orbit-system`, with a Java 21 JDK available to the Gradle toolchain.

Before starting:

    git log -1 --format=%H main -- docs/tasks/REGION-01-initial-similar-orbit-system.md docs/decisions/CORE-02-coordinate-time-identity.md

Record the hash in this plan's header.

During the work:

    ./gradlew build                                        # root: must behave as before
    ./gradlew -p prototypes/REGION-01 build                # prototype compile and unit tests
    ./gradlew -p prototypes/REGION-01 runGameTestServer    # product and prototype GameTests
    ./gradlew -p prototypes/REGION-01 precisionStudy       # writes results/precision.md
    ./gradlew -p prototypes/REGION-01 runGameTestServer -Ptall   # tall-dimension measurements
    python3 -m unittest discover -s prototypes/REGION-01/tools
    ./gradlew -p prototypes/REGION-01 runServer -PsmokeStop

A passing GameTest run ends with a log line like `54 GAME TESTS COMPLETE` (plus the prototype's tests) and no `failed` line; the task fails on its own if no test ran. Expect the root build output to be unchanged from before the work.

For the requester's session (written out fully in `TEST-SESSION.md`), the whole start is one command:

    prototypes/REGION-01/tools/session.sh

It starts the server, the proxy and both clients, which join `127.0.0.1:25566` on their own (use `127.0.0.1`, not `localhost`: VEH-01 found the game resolves `localhost` to IPv6), and the session runner begins once both players are online. Underneath, it runs roughly what VEH-01's session did by hand:

    ./gradlew -p prototypes/REGION-01 runServer
    python3 prototypes/REGION-01/tools/delayproxy.py --listen 25566 --target 25565 --control 25567 --log <run dir>/proxy.csv
    ./gradlew -p prototypes/REGION-01 runClient  -PautoJoin
    ./gradlew -p prototypes/REGION-01 runClient2 -PautoJoin

Check the proxy's real options when copying it. Before handing the session over, run the whole step list once in the session GameTest, and once by launching `session.sh` with the clients left out (a `--no-clients` option) to see that the server side runs every step without error.

Commit at each milestone, staging only this node's files:

    git add prototypes/REGION-01 docs/exec-plans/active/REGION-01-initial-similar-orbit-system.md docs/decisions/REGION-01-shared-moving-region.md
    git commit -m "REGION-01: <what> (M<n>)"

The candidate is a commit whose subject is `REGION-01: candidate C1` and whose message states the contract revision, the commands run and their results, the significant decisions, the limitations, and what was not tested.


## Validation and Acceptance

The node is accepted on review of the report and the candidate's message (R8 and the spec's acceptance criteria). Before the candidate:

- `./gradlew build` at the root passes, and `git diff main -- core mod` is empty.
- `./gradlew -p prototypes/REGION-01 build` passes, including the unit tests of the reference (both closed forms within 10⁻⁶ m over one orbit) and of the scenarios.
- `./gradlew -p prototypes/REGION-01 runGameTestServer` passes with every product GameTest and the prototype's tests of mapping, origin rules, kick, second region and each recentring method. Each new test should fail if its subject is broken; check at least the mapping test against a deliberately wrong sign of `M` and the jump test against a jump that forgets the riders.
- The Python tests pass.
- The session's step list passes its unit tests and runs to the end in the session GameTest and in `session.sh --no-clients`, with no command typed by hand.
- `results/precision.md` exists and its figures are in the report.
- The session has been run, and every R5 step is either in the report with its measurements and the requester's impression or listed as not tested.
- The report answers each R8 item, and each R6 figure is stated with whether it met its working target.


## Idempotence and Recovery

Everything here is additive: a new directory, three new documents. Building, testing and running can be repeated; the GameTest task deletes its world first. Session worlds and recordings live under `prototypes/REGION-01/run/`, which is ignored; delete it to start clean, but never before the analysis has been run and the report written, because the recordings cannot be recreated without another session. Regions exist only in server memory; after a restart, set them up again by command. If the replaced `CraftEntity` falls out of step with `main`, re-copy the product file and re-apply the hook; the README lists what the hook adds.


## Artifacts and Notes

The two closed forms for validating the reference, for a circular orbit of radius `R` in the xy plane, angle `θ` of A from the x axis:

    phase offset φ (B ahead of A by φ):    δ = 2R sin(φ/2) · (−sin(θ + φ/2), cos(θ + φ/2), 0)
    plane tilted by Δi about the x axis:    δ = R sin θ · (0, −2 sin²(Δi/2), sin Δi)

CORE-02's worked example of the mapping (Earth-centred): `r_O = (7000000, 0, 0)`, `v_O = (0, 7546.053290107542, 0)`, `A = (10000, 128, 0)`, a craft at `r_c = (7000100, 50, 20)` with `v_c = (0, 7548.053290107542, −1)` maps to `n = (10100, 148, −50)` and `u = (0, −1, −2)` blocks/s. Recentring with `Δr_O = (0, 100, 0)`, `Δv_O = 0` shifts `n` by `(0, 0, +100)`. Use it as a GameTest or unit-test case.

Rough sizes for orientation: at 400 km the orbital period is about 5,545 s (FLY-01's requester check gives 5544.9 s) and the orbital rate about 1.133·10⁻³ rad/s.


## Interfaces and Dependencies

No new libraries. The prototype uses NeoForge 21.1.268 and the product's `core` and `mod` sources, JUnit for unit tests, and Python 3's standard library for the tools.

In `prototypes/REGION-01/src/main/java/spacemod/craft/CraftEntity.java` (the replaced copy), add:

    public interface NativePositioner {
        /** The craft's Minecraft position at universe time now, or empty to leave it to the craft. */
        Optional<Vec3> nativePosition(CraftEntity craft, long now);
    }
    public static volatile NativePositioner positioner;   // null: product behaviour
    public void shiftClientState(Vec3 delta);              // client only: position, previous position, blend target

In `prototypes/REGION-01/src/main/java/region01/math/` (no Minecraft imports):

    public final class RelativeReference {
        /** Relative state of B with respect to A, from A's and B's states at t0, at each requested time. */
        public static List<StateVector> relativeStates(AstroState a0, AstroState b0, double mu, long[] times, double maxStepSeconds);
    }
    public final class Scenarios {
        public record Pair(AstroState a, AstroState b) {}
        public static Pair of(String scenario, BodyCatalog catalog, long t);
    }
    public final class PrecisionStudy { public static void main(String[] args); }

In `prototypes/REGION-01/src/main/java/region01/`: `Region`, `RegionManager implements CraftEntity.NativePositioner`, `RegionCommands`, `RegionLog`, and in `region01/client/`: `RegionRecorder`, the `region01:shift` payload handler. In `region01/gametest/`: the GameTests. Names other than the hook may change if the implementer finds better ones; record changes in the Decision Log.


Revision note (2026-12-18, planning agent): first version.

Revision note (2026-12-18, planning agent): at the requester's request, the session is scripted end to end. Added the session-automation decision, the four pieces in Milestone 6 (launch script, server session runner, client prompts and keys, proxy control) with their tests, the one-command start in Concrete Steps, and the matching Progress and Validation items. Spec R5 changed accordingly.

Revision note (2026-12-18, implementation agent): Milestones 1 to 6 done. Progress, Surprises and the Decision Log record what differs from the plan; the command to restart from a step is `tools/session.sh --step N`, not one typed into the server.
