# Prototype seeing craft beyond the interaction region, with an unnoticeable hand-over

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node REND-05 (`docs/roadmap.md`), a `research` node at verification level `review`. The binding requirements are in `docs/tasks/REND-05-distant-spacecraft-rendering.md`, cited here as R1 to R8. That file, with its contract document `docs/decisions/CORE-02-coordinate-time-identity.md`, wins over this one. The implementer never edits either; a requirement that proves wrong, ambiguous or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and the work that depends on it stops until the requester decides.

Contract revision: `f343c47` ("roadmap: approve REND-05 (planned)", the last commit on `main` that changed the task spec or CORE-02, recorded at the first implementer start). Name it in every candidate message.


## Purpose / Big Picture

In the mod, a spacecraft is a Minecraft entity: an object the server sends to a player's game (the "client") only while it is near. With the usual settings another craft pops into existence about 150 m away. Craft in orbit meet from kilometres away and often pass at hundreds or thousands of metres per second, so today a player would see nothing until the last moment, or nothing at all.

After this work a developer can run one script, sit in a craft, and watch others approach from 20 km as a point of light, grow into a hull, pass by at up to 15 km/s, or slow down beside them and become the ordinary craft one can click and board. At no frame are there two of a craft, or none. A report, `docs/decisions/REND-05-distant-craft-rendering.md`, says with measured numbers how accurate this is and which method REND-06 should build into the product.


## Progress

- [x] (2026-12-23) Planning: task spec and this ExecPlan drafted; CORE-02, the reports of VEH-01, REGION-01 and REGION-02, the product's drawing, clock and craft code, and the relevant Minecraft 1.21.1 sources read.
- [x] (2026-12-23) Planning: hand-over model written and run (`prototypes/REND-05/planning/handover_model.py`); its steady lag agrees with REGION-01's measurement.
- [x] (2026-12-23) Planning: REGION-02's prototype sources shown to compile against today's product once its `CraftEntity.java` copy is brought up to date.
- [x] (2026-12-23) Contract revision recorded: `f343c47`.
- [x] (2026-12-23) Milestone 1: prototype build with the product's and REGION-02's sources; all 98 GameTests of both pass in it. (Root build checked again before the candidate.)
- [x] (2026-12-23) Milestone 2: `rend05.view` (history, send rule, placement, choice, patch counting, scenario orbits) with tests; hand-over simulation passes for both policies with over 10,600 hand-overs each, and its three broken clients fail.
- [x] (2026-12-23) Milestone 3: `rend05.server.StateTable`, messages and server log; 8 GameTests (coasting, turn and burn, no entity, clock order, range, destruction, frame at merge, split and recentring); 106 GameTests pass in the prototype's build.
- [x] (2026-12-23) Milestone 4: the client layer (`rend05.client`, the copies of `CraftDrawing` and `ClientSetup`, `FramePlan`). It compiles and the server GameTests run without loading client classes. No client has been run yet: nothing about what it draws is verified.
- [x] (2026-12-23) Milestone 5: scenario player, session of 27 steps (at most 24 minutes), launch script, delay proxy, analysis with 9 tests, `TEST-SESSION.md`. Headless rehearsal at `c23f5c9`: 27 of 27 steps done with the expected merges and splits and closest distances. 107 GameTests, the unit tests and the root `./gradlew build` pass.
- [x] (2026-12-23) `main` with PERSIST-01 merged by the launcher and the prototype ported (`cff47d7`). 123 GameTests (two new: a saved craft with no entity, a discarded entity), unit tests, 9 analysis tests and the root `./gradlew build` pass. Headless rehearsal: 27 of 27 steps, with the same distances, merges, splits, record counts and traffic as at `c23f5c9`.
- [x] (2026-12-23) Requester's session (R6): all 27 steps, at `ae763dd`.
- [x] (2026-12-23) Analysis (two faults of it fixed, with tests), nozzle depth fix, report.
- [x] (2026-12-23) Requester's second look at the engine (`session.sh --step 3`, at `2d841fb`): looked good. Candidate C1.


## Surprises & Discoveries

- Observation: the product draws another craft's entity about 100 ms behind the universe time that the rest of the frame shows. In one server tick at time T, the entity tracker sends positions before entities move (`ServerLevel.tick` runs the chunk source, and so `ChunkMap.tick`, before the entity list), so it sends the position of T − 50 ms. The product then sends the clock as T + 50 ms at the end of the tick (`ClockTicks`). The client blends entities over three ticks, while `DisplayClock` aims 100 ms behind the newest clock value.
  Evidence: `handover_model.py` gives a steady offset of 88 to 100 ms of the craft's motion. REGION-01 measured 80 to 105 ms against the same clock. Extract (metres; negative means the entity is drawn behind):

        speed m/s  jitter ms   first frame  steady  last frame   steady as time   worst
                2          0         -0.01   -0.20       -0.20          -100 ms    0.20
               50          0         -0.17   -5.00       -5.00          -100 ms    5.00
              300          0         -1.00  -29.59      -30.00           -99 ms   30.00

- Observation: so the `switch` policy cannot meet R7 above about 1 m/s. The craft is nearly in place when its entity appears, slides back by a tenth of a second of its motion within a few ticks, and jumps forward by as much when the entity goes. This is a prediction to be confirmed in the session, not a result.
- Observation: a craft drawn through `CraftMesh` is never fogged. The game's `rendertype_solid` vertex shader computes fog from the vertex position before the model-view matrix, which for `CraftMesh` is inside the craft (at most 13 blocks). Riders are drawn by the game and do fade at the render distance.
- Observation: the projection's far plane is four times the effective render distance in blocks (`GameRenderer.getDepthFar`), and the effective render distance is the smaller of the client's and the server's. With 10 chunks that is 640 m; with 2 chunks, 128 m. The frustum object handed to drawing code includes that far plane, so it also culls anything beyond it.
- Observation: messages are applied, and client ticks run, before a frame is drawn, never during one (`Minecraft.runTick`: `runAllTasks`, ticks, then render). A choice made once at the start of a frame therefore holds for the whole frame. Messages from one server tick can still be split between two frames.
- Observation: `git merge-file` of the product's current `CraftEntity.java`, the version at commit `27f6608` and REGION-02's copy has no conflicts. The product, core and REGION-02 sources with that merged file compile together (1,415 classes, no errors, `javac` against NeoForge 21.1.268). It has not been run.

- Observation: an agent's sandbox cannot open the game window, as expected: `runClient` stops after the early-window line with "Connection Invalid error for service com.apple.hiservices-xpcservice". A temporary data-generation run (client side, no window) constructs the mod and registers the client classes without error. Nothing about drawing, the panel, the recorder or the picture check is verified.
- Observation: when two groups of a split have the same seats and members, REGION-02 keeps the one with the smallest craft ID, which is random. A test that expected a particular side to move failed about one run in two until a third craft fixed the choice.
- Observation: `main` gained PERSIST-01 during implementation. The implementer's role may not write `docs/verification/`, so `git merge main` fails part-way ("cannot create directory at 'docs/verification/PERSIST-01': Operation not permitted"). The two files it had written were restored. The launcher merges `main` when a session starts. A three-way `git merge-file` of `CraftEntity.java` with `main`'s gives one conflict hunk.
- Observation: PERSIST-01 makes an entity only the representation of a saved craft record. The product now discards the entity of a craft it keeps (one that has moved into a chunk that is not loaded), and brings back a craft whose entity is merely discarded. The prototype's clean-up, destroy action and tests all used `discard()`, and its table took every discard for a destruction. It compiled unchanged apart from the craft file, so only reading the new code showed this.
- Observation: the session found no missing or double craft under either policy and no step under `single`; `switch` steps by about 0.1 s of motion, as predicted. The requester did not notice those steps.
- Observation: the product's engine throat disc, 3 cm behind the hull, z-fights with it from about 150 m, which only drawing at a distance shows.
- Observation: a floating player is left behind by their craft after a merge (creative flight brakes), so no craft is within the 128 m that gives their sky and the default scene shows. A new region frame also reaches them before their own movement does, 5 frames at a split, 2.3 m.

- Decision: compare two policies, `switch` and `single`, and expect to recommend `single` (every craft drawn once from its state; the entity only adds interaction).
  Rationale: with `single` there is one drawing per craft ID, so two copies or none cannot arise from the order in which messages arrive, and there is no step because nothing changes at the hand-over. `switch` is the obvious method and is almost free to build, and it gives the evidence for rejecting it. A cross-fade between the two drawings was not chosen: they are metres apart at speed, so it would show two craft.
  Date/Author: 2026-12-23, planner.
- Decision: build on REGION-02's prototype sources, compiled in place, instead of a simpler stand-in for regions.
  Rationale: real merges, splits and recentrings are where a hand-over is most likely to break, and passes between separate regions are the case REGION-03 needs. They exist, tested. Compiling in place avoids copying about 3,000 lines.
  Date/Author: 2026-12-23, planner.
- Decision: send every client the state of all craft in drawing range, including those whose entity it has.
  Rationale: the client then never depends on an entity message and a state message arriving together. Coasting craft cost nothing after the first message.
  Date/Author: 2026-12-23, planner.
- Decision: keep a short history of states per craft and pick by display time.
  Rationale: the display runs about 100 ms behind the newest state. Evaluating the newest anchor at an earlier time would show a kick before it happened (R2).
  Date/Author: 2026-12-23, planner.
- Decision: draw far craft closer and smaller by the same factor, instead of with a projection of their own.
  Rationale: shrinking about the eye leaves the picture unchanged, keeps everything in the game's one depth range, and needs no change to the game's matrices.
  Date/Author: 2026-12-23, planner.
- Decision: one real client in the session, with the view turned to the passing craft automatically where a step asks for it.
  Rationale: what is tested is what one viewer sees; a second window doubles the effort and adds little. At 300 m/s and 100 m the craft crosses the view at 172 degrees a second, which nobody can follow by hand.
  Date/Author: 2026-12-23, planner.
- Decision: check the finished picture as well as the log.
  Rationale: a log of draw calls says "drawn once" even if the craft was culled, hidden or behind the far plane. Nobody but the requester can see the window.
  Date/Author: 2026-12-23, planner.
- Decision: `switch` draws from the history whenever there is no entity, also after an end has been announced (the plan said never again).
  Rationale: a history draws nothing from its end on, so a destroyed craft cannot come back; the plan's rule would only have left it undrawn for the display's 100 ms lag.
  Date/Author: 2026-12-23, implementer.
- Decision: a seated viewer's reference is their own craft as the product draws it (its interpolated entity), with other craft placed at `M (r - r_own)` from it, in both policies. Only a floating viewer needs the region frame.
  Rationale: relative position is then exact whatever the region does, merges and splits need no frame message for a seated viewer, and the rider camera is the product's own, untouched.
  Date/Author: 2026-12-23, implementer.
- Decision: a change of engine, steering or orbit is sent with the state one tick before it.
  Rationale: the client draws a curve towards a thrusting record; without the earlier point a burn would be spread back over everything since the last message.
  Date/Author: 2026-12-23, implementer.
- Decision: a floating viewer's new frame is sent from inside the transfer, ahead of the shift and teleport, with where the player was moved to; the client uses it once the player is there (`rend05.view.FrameGate`). This needs a modified copy of REGION-02's `Transfer.java` with one added call.
  Rationale: the plan's two options do not work. A vanilla bundle cannot hold the teleport, and wrapping the tick in bundle delimiters would nest with the entity tracker's own bundles. A frame read before or after the teleport puts every craft wrong by the shift, up to 141 km, which the simulation shows.
  Date/Author: 2026-12-23, implementer.
- Decision: a change made in the tick at time `s` takes effect for display times after `s`, not from `s` on.
  Rationale: tick `s`'s records leave with the clock value `s + 50 ms`, so a display clamped at `s` cannot know them. The simulation found one missing and one extra craft-frame at exactly that boundary.
  Date/Author: 2026-12-23, implementer.

- Decision: the session is 27 steps. Each comparison is two steps in a row, "drawing 1" and "drawing 2", in alternating order, with the answer shown afterwards. The scenarios R4 does not ask to compare run once, under `single` with projected motion on. Picture steps are not rated.
  Rationale: a rating is worth more when the viewer does not know the method. Both policies everywhere would pass R6's 30 minutes.
  Date/Author: 2026-12-23, implementer.
- Decision: `pass-50` is nearest at 25 s of 45 s (first written as 40 of 70).
  Rationale: it runs eight times in the session, and 1.25 km of approach is enough to see it grow from a few pixels.
  Date/Author: 2026-12-23, implementer.
- Decision: `/rend05 scenario` runs the session's runner with a single step, so one code path places, seats and cleans up for both.
  Date/Author: 2026-12-23, implementer.
- Decision: the table counts a craft as destroyed only when the universe has retired its ID, and reads a saved craft with no entity from the product's record. The prototype's own records remain for the `unloaded` and `crowd` craft, which are not saved.
  Rationale: PERSIST-01 now provides the records the table stood in for, and R2 requires drawing without a loaded entity. The scenario craft stay as they were so that they cannot be given an entity by the product in the middle of a measurement.
  Date/Author: 2026-12-23, implementer.
- Decision: the prototype's craft file overrides `setPos` to keep the saved record where the entity is.
  Rationale: a region places a craft away from its motion's pose, also between the craft's ticks. A record left at the pose would make the product restore the craft, or return a rider, to the wrong place.
  Date/Author: 2026-12-23, implementer.


## Outcomes & Retrospective

Both parts of "Done when" hold for a seated viewer under `single`; see the report, `docs/decisions/REND-05-distant-craft-rendering.md`, for the figures, the floating-player exceptions and what was not tested.


## Context and Orientation

The repository holds `core/` (Java without Minecraft: orbits, frames, time) and `mod/` (the NeoForge mod, package `spacemod`). Prototypes live in `prototypes/<node>/`, each a separate Gradle build that the root build ignores. You work in the worktree the launcher gave you, on branch `node/REND-05-distant-spacecraft-rendering`. Do not change `core/`, `mod/` or another prototype, and do not read `acceptance/`.

Terms and conventions:

- Universe time `t` is a signed 64-bit count of microseconds. The server owns the clock (`spacemod.clock.WorldClock`) and moves it by 50,000 at the end of each tick, a tick being one server step of 1/20 s. `ClockSync` then sends the new value to players in the space dimension.
- An astronomical state (`spacemod.frames.AstroState`) is a body name, a time, and a position `r` and velocity `v` in metres from that body's centre. A coasting craft is described completely by one such state, its anchor; `spacemod.coast.CoastingOrbit.stateAt(t)` gives the state at any other time.
- Minecraft's axes are "native". `M (X, Y, Z) = (X, Z, −Y)` turns astronomical vectors into native ones (`spacemod.frames.NativeAxes`). One block is one metre.
- A region is a patch of the space dimension with an anchor `A` (a native position) and an origin `O(t)` (a coasting state). A member craft belongs at `A + M (r − r_O)`. Two regions may be 100,000 blocks apart in Minecraft while their craft are 50 m apart in space. `prototypes/REGION-02/src/main/java/region02/RegionManager.java` keeps regions, and merges, splits and recentres them. `orbit(craft, state)` and `allocate(craft, state, null)` place a craft, `kick` changes its velocity, `thresholds(...)` sets the rules. `Thresholds.DEFAULT` merges at 192 m and splits at 320 m, and `withProjected(true)` stops brief passes from merging.
- The entity tracker is the part of the server that decides which clients have an entity (`ChunkMap.TrackedEntity.updatePlayer`). It gives a craft to a player within the view distance horizontally, 160 blocks at 10 chunks, if that player has the craft's chunk. In practice that is 144 to 160 m, whatever the height difference.

The product's drawing code, all under `mod/src/main/java/spacemod/`:

- `craft/CraftEntity.java`: `pose(partialTick)` gives the position and rotation to draw between two ticks; `clientTick` blends towards received positions; `orbit()` and `flightTelemetry()` are synced to clients.
- `client/craft/CraftDrawing.java`: for each craft entity, draws `CraftMesh` in the level render stages `AFTER_ENTITIES` (solid) and `AFTER_TRANSLUCENT_BLOCKS` (glass), then nozzles and exhaust.
- `client/craft/CraftCameras.java`: puts a rider's camera at the seat, from `pose(partialTick)`.
- `sky/DisplayClock.java`: the time a client draws at. It aims 100 ms behind the newest clock value received and never passes it.

The region axes never turn, so a craft's native rotation is the same in every region and can be sent as it is.

What earlier nodes measured and this one relies on: positions computed from states are exact to well under a millimetre at these distances (REGION-01). A coordinated jump (`region02.net.Payloads.Shift`) moves a whole region on the client in one frame. After a staged merge or an in-place split, a craft of another region can be close by in Minecraft at a place that is not its true relative position, up to 123 m off in REGION-02's run (REGION-02 report, 6.2). That entity must not be drawn where it stands.


## Plan of Work

### The server's side

A class `rend05.server.StateTable` holds one record per craft: ID, orbit anchor, native rotation, spin, throttle, whether it thrusts, and steering. It is refreshed from loaded entities each tick. A record with no entity simply coasts, and this is how `unloaded` and most of `crowd` are made. This table stands in for the persistent records PERSIST-01 will provide.

At the end of each tick, after REGION-02's manager has placed its members (`ServerTickEvent.Post`, priority HIGH) and before the clock moves on (priority LOWEST), it sends each player in space the records that changed, in one message, for craft within the drawing range (start with 100 km, and 110 km to drop one, so that the edge does not flicker). "Changed" means a new anchor other than by the regular whole-hop advance, a turn, or an engine change. Because the clock value is sent after it on the same connection, and the display never passes the newest clock value, a client always knows every change up to the time it is showing. A craft manoeuvring far away need not be sent every tick: send when the error of coasting from the last sent state, `a τ² / 2`, would exceed a quarter of a pixel at its distance. A destroyed craft is announced with the time of its end.

The viewer's frame is sent too: the region's anchor and origin state. A frame change must take effect in the same frame as the `Shift` that moves the player, so extend `Shift` with the new frame in modified copies of `Payloads.java`, `Transfer.java` and `ClientShift.java`, or put both messages in one vanilla bundle packet (`ClientboundBundlePacket`, applied as a unit). Which players receive a frame message without a shift (joining, boarding, floating from one region to another) follows from `RegionManager.regionOf` and `regionAt`.

### The client's side, without Minecraft

These classes in `rend05.view` name no game class, so that tests and the simulation run exactly the code that the game runs.

`CraftHistory` keeps the records of one craft: every one after the display time, and the newest at or before it, however old, since a coasting craft may have sent nothing for hours. For display time `t` it takes the newest record at or before `t` and coasts from it. If the craft manoeuvres and the next record is there, it uses the curve `r0 + v0 h + c h²` through the next position instead, which is exact for constant acceleration. Rotation is a slerp between records. Before the first record's time, and from the end time on, there is no craft.

`Placement` computes where to draw. For a seated viewer, the native position is the viewer's own drawn craft plus `M (r − r_own)`, both states at `t`. For a floating viewer it is `A + M (r − r_O)`. Subtract the two astronomical positions as doubles first; only the camera-relative result becomes a float. It then computes the depth scaling. With `F` the far distance, `near = F / 2` and `limit = F − 32`, a craft at distance `d ≤ near` is drawn as it is. Beyond, the whole camera-relative transform is multiplied by `s = d' / d`, where `d' = limit − (limit − near) · near / d`. This grows steadily with `d`, so farther craft stay behind nearer ones. Check the smallest render distance (2 chunks, F = 128). Test visibility against the frustum with the scaled position, because the frustum ends at the far plane.

It also decides the appearance. The 13 m hull is 5 pixels long at 2 km and 2 at 5 km (1080 pixels, 70 degrees). Below about 4 pixels blend to a point: a small camera-facing square about 2 pixels wide, fully a point below about 2 pixels. Brightness falls slowly with distance and never below what is plainly visible at 20 km. Tune it in the session. Use the real window height and field of view, including the zoom key.

Finally it hides a craft when the straight line from the viewer to it passes through a body's sphere. From 400 km above the Earth this cannot happen nearer than about 2,300 km, far beyond the drawing range. Between two craft 1 km above the Moon it happens from about 118 km, and with one of them at the surface from 59 km, so test it with numbers there.

`Chooser` returns the list of things to draw in a frame, given the policy, the craft IDs of the entities the client has, and the histories. It returns at most one item per craft ID. In `single`, any craft with a history is drawn from it; an entity without a history (a craft not in orbit) is drawn as the product does. In `switch`, a craft with an entity is drawn as the product does and any other from its history, and once a craft's end has been announced it is never drawn from its history again. Otherwise it would come back for a tenth of a second after its entity goes.

### The client's side, in the game

Replace `CraftDrawing.java` by a copy that asks `Chooser` for its list once per frame, and draws hulls, nozzles and exhaust from that. Draw calls report to the recorder: craft ID, source, camera-relative position before scaling, scale, and the blend between hull and point.

In `single`, `CraftEntity.pose(partialTick)` must return the state's pose, so that cameras, culling and seats agree with the picture. Add a client-side hook beside REGION-02's server-side one: in `clientTick`, if a client positioner is set and has an answer, take the position and rotation for the display time at the end of this tick and skip the blending. The game then interpolates between two exact positions, which is off by `a h² / 8` for relative acceleration `a` and tick `h`: micrometres for craft coasting near each other, 6 mm at the engine's 20 m/s². The display clock must be ticked before entities are, so keep one of the prototype's own, ticked in `ClientTickEvent.Pre`. The product's sky clock ticks afterwards with the same input and gives the same values in the frame. Hulls are drawn from the state at the frame's own display time, so an entity the client is not ticking is still drawn correctly.

The recorder starts from `region02.client.RegionRecorder` without its camera diagnostics. Per frame it writes wall time, display time, newest clock value, camera position and rotation, the seat's eye point, each entity the client has, and each draw. The picture check (R6) runs only in steps that ask for it. It tints other craft magenta through the shader colour, leaves the viewer's own hull undrawn, turns the view to the craft, reads the frame back after `AFTER_LEVEL`, and writes the number of separate magenta patches (joining gaps of up to 3 pixels, for the windows), their centres, and where the truth projects. It keeps a few of the images.

### Scenarios and session

`rend05.Scenarios` writes R4's orbits relative to a circular equatorial reference 400 km up, using `region02.math.Lvlh`. Passes aim with a short numerical correction on the real orbits, because the linearised formula in `region02.math.Scenarios.aimed` is only good for slow, short approaches. For `pass-15000` the other craft is on the opposite orbit. For each scenario a table states the closest distance, the speed there and the expected hand-overs, computed by a test from the orbits.

The session follows REGION-02's: `tools/session.sh` starts a server, the delay proxy and one client; a runner on the server walks through the steps; REGION-02's `SessionHud`, message types and key bindings are reused. Order the steps so that the two policies follow each other for the same scenario, without telling the requester which is which until the end of the pair. Ask for a rating after each. Show an arrow at the screen's edge towards the passing craft. `tools/analyze.py` computes the truth itself from the server's per-tick log of states and writes `analysis.md` with every R7 figure.


## Milestones

### Milestone 1: the build

At the end, `prototypes/REND-05/` builds the product, REGION-02's prototype and an empty `rend05` package together, and the GameTests of both pass. Copy REGION-02's `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties` and `.gitignore`; remove what serves the restart cases and the second client. Add REGION-02's `src/main/java` and `src/main/resources` through the same `Sync` task as the product's sources, leaving out the replaced files. Make the `CraftEntity.java` copy with the merge under Concrete Steps, and mark further changes `REND-05`. If a GameTest of REGION-02 fails, find out whether the product's changes since then caused it, and record it; do not edit REGION-02.

### Milestone 2: placement, choice and the simulation

At the end, `./gradlew -p prototypes/REND-05 test` shows that the drawing logic is right for simulated clients. Placement tests compare with values from an independent calculation: a small direct integration in the test, or `BigDecimal` arithmetic on the anchors, not the code under test. They cover position at 50 m to 100 km, rotation, the projected size and direction before and after depth scaling (equal to a hundredth of a pixel), depth order, hiding by the Earth and the Moon, a kick shown at its own time, and a burn.

The simulation plays server ticks, the tracker's rule (enter and leave between 144 and 160 m, with the packet order described under Surprises), message delay of 0 to 200 ms with jitter, messages of one tick split between frames, frame times from 4 to 100 ms and occasional stalls of a second, merges and splits that change the viewer's frame, and destruction. It feeds `CraftHistory`, `Placement` and `Chooser`. In every frame of at least 10,000 hand-overs per policy it counts the drawings of each expected craft and records the step. Expect a count of exactly 1 for both policies, steps under 1 cm for `single`, and about 0.1 s of motion for `switch`. Prove that it can fail: with a rule that ignores the end announcement, or one that drops a craft's history when its entity appears, it must report copies other than 1.

### Milestone 3: the server

At the end, GameTests show what clients are sent. Cover a coasting craft (one message, then none), a turn and a burn, a craft without an entity, the order state message then clock, entry and exit at the drawing range, destruction, and the frame message at a merge, a split and a recentring. In each case decode the messages and rebuild the craft's native position from them. It must equal the server's own to 1 mm.

### Milestone 4: the client

At the end, everything compiles and the dedicated server starts without loading client classes. An agent's sandbox cannot open a game window, so do not claim that anything looks right. Keep this layer thin: whatever can move into `rend05.view`, move there and test. Unit-test the patch counting on made-up images: one craft, two, none, and one divided by window gaps.

### Milestone 5: scenarios, session and analysis

At the end, the requester can run the session. `session.sh --headless` runs every step with a simulated player and checks the expected merges, splits and closest distances. `tools/test_tools.py` tests the analysis on invented recordings with known faults: a missing frame, a double, a 1 m step, a late kick. Write `TEST-SESSION.md`: how to start, the keys, what to look for, how long it takes, and what to do if something fails. Commit, and stop. Tell the requester the exact command.

### Milestone 6: report

Read the session's `analysis.md`, the marks and the notes. Explain every frame with a count other than 1 and every missed target, or list it as unexplained. Fix faults of the prototype and ask for only the affected steps again. Write the report (R8), then commit `REND-05: candidate C1` with the contract revision, commands, results, decisions and limitations.


## Concrete Steps

Run everything from the worktree's root. In an agent's sandbox `java` on the path is a stub and `~/.gradle` cannot be written, so use the worktree's git-ignored Gradle home, offline:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export GRADLE_USER_HOME="$PWD/.gradle-home" GRADLE_RO_DEP_CACHE="$HOME/.gradle/caches"
    export JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Djava.io.tmpdir=$TMPDIR -Djna.tmpdir=$TMPDIR"
    ./gradlew --offline --no-daemon -p prototypes/REND-05 test runGameTestServer

The craft file, Milestone 1:

    F=mod/src/main/java/spacemod/craft/CraftEntity.java
    P=prototypes/REND-05/src/main/java/spacemod/craft
    mkdir -p $P
    git show 27f6608:$F > $TMPDIR/base.java
    git merge-file -p $F $TMPDIR/base.java prototypes/REGION-02/src/main/java/spacemod/craft/CraftEntity.java > $P/CraftEntity.java

Expect no conflict markers. This made the file at Milestone 1; do not run it again, because the file has since gained further changes and PERSIST-01's port, which it would lose. Then:

    python3 -I prototypes/REND-05/planning/handover_model.py      # the table quoted under Surprises
    prototypes/REND-05/tools/session.sh --headless                # all steps, no window
    python3 -m unittest discover -s prototypes/REND-05/tools
    ./gradlew --offline --no-daemon build
    git diff --stat main -- core mod prototypes/REGION-01 prototypes/REGION-02 prototypes/VEH-01    # empty

The requester's session, in a normal terminal:

    JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home prototypes/REND-05/tools/session.sh

Minecraft's decompiled sources are in `mod/build/moddev/artifacts/neoforge-21.1.268-sources.jar` after a build.


## Validation and Acceptance

The node is accepted on the report and the candidate's summary. Before the candidate, all commands under Concrete Steps succeed. The simulation reports 10,000 or more hand-overs per policy, with the copies counted in every frame, and its deliberately broken variants fail. The session has run. For each scenario, the analysis states the error against truth, the copies per frame, the step at each hand-over, the picture check and the traffic.

What a person should see: a point of light that brightens into a craft, passes, and shrinks away smoothly. In `slow` and `edge`, nothing at all should mark the moment at about 150 m when the craft becomes, or stops being, something that can be clicked. Under `switch` in `pass-50`, expect a visible hop of about 5 m there.


## Idempotence and Recovery

Every command can be repeated. GameTests use a fresh world under `prototypes/REND-05/run/`, which git ignores, and each session writes to a new timestamped directory. If a milestone is interrupted, `Progress` says what is done; rerun its tests before going on. If the session must be broken off, `session.sh --step N` continues from step N. To go back entirely, delete `prototypes/REND-05/`; nothing else depends on it.


## Artifacts and Notes

Sizes and speeds to plan with (from `handover_model.py`; 1080 pixels high, 70 degrees):

      distance    13 m hull    0.25 pixel is
         150 m     66.8 px        0.05 m
        1000 m     10.0 px        0.32 m
        5000 m      2.0 px        1.62 m
       20000 m      0.5 px        6.48 m

      speed, miss            within 5 km   within 150 m   peak turning rate   motion per frame at 60/s
         50 m/s,   50 m        200 s          5.66 s          57 deg/s              0.8 m
        300 m/s,  100 m         33 s          0.75 s         172 deg/s              5.0 m
       3000 m/s,  500 m        3.3 s          never          344 deg/s               50 m
      15000 m/s, 1000 m        0.65 s         never          859 deg/s              250 m

So a craft that passes faster than about 1 km/s is never within entity range long enough to matter. Its hull is visible for a few seconds at most, and most of what a player sees of it is the point.

Risks, most likely first. The frame message and the shift may take effect in different frames, which would show as one frame with every other craft 100,000 m away; the simulation must include it and the recorder would show it. In `single`, placing the viewer's own craft from its state touches the camera; if the rider camera target fails, place only other craft that way and say so. Reading the picture back may slow the client, so it is limited to its own steps. The point may be hard to see against the Earth's day side; that is a finding for the report, with the distance at which it is lost.


## Interfaces and Dependencies

No new libraries. The product's `CoastingOrbit`, `AstroState`, `NativeAxes`, `DisplayClock`, `CraftMesh`, `Quat` and `Vec`, and REGION-02's `RegionManager`, `Lvlh`, `Payloads` and `SessionHud`, are used as they are. In `prototypes/REND-05/src/main/java/rend05/`:

    package rend05.view;   // no Minecraft classes

    /** What the server says about one craft from time t on. */
    public record CraftRecord(UUID id, AstroState anchor, long t, Quat rotation, Vec spin,
            double throttle, boolean thrusting, Vec steering) {}

    public final class CraftHistory {
        void add(CraftRecord record);
        void end(long t);
        Optional<Shown> at(long displayTime);          // state and rotation, or nothing to draw
        record Shown(AstroState state, Quat rotation, CraftRecord record) {}
    }

    /** Where the viewer's native coordinates stand at one display time. */
    public record ViewFrame(Vec nativePoint, AstroState state) {}

    public final class Placement {
        static Vec nativePosition(ViewFrame frame, AstroState craft);
        static double depthScale(double distance, double farPlane);
        static double hullShare(double distance, double pixelsPerRadian);   // 1 hull, 0 point
        static boolean hidden(BodyCatalog bodies, AstroState viewer, AstroState craft);
    }

    public final class Chooser {
        enum Policy { SWITCH, SINGLE }
        enum Source { ENTITY, STATE }
        record Item(UUID id, Source source) {}
        static List<Item> choose(Policy policy, Set<UUID> entities, Map<UUID, CraftHistory> histories,
                long displayTime);
    }

`rend05.server.StateTable` offers `put(CraftRecord)` for a craft without an entity, `remove(UUID, long t)` and `sendChanges()`. The commands are `/rend05 scenario <name>`, `/rend05 policy switch|single` and `/rend05 projected on|off`, for operators. Names may change during implementation; record why.


Revision note (2026-12-23): first version, written at planning.
Revision note (2026-12-23): Milestone 5 done; recorded the merge of `main` that is still to do, and what the sandbox could not run.
Revision note (2026-12-23): ported to PERSIST-01; the session can run.
