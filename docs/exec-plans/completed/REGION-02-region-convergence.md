# Prototype regions that merge and split as craft meet and part, with transfers that survive a restart

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node REGION-02 (`docs/roadmap.md`), a `research` node at verification level `review`. The binding requirements are in `docs/tasks/REGION-02-region-convergence.md`, cited here as R1 to R9. That file, with its contract document `docs/decisions/CORE-02-coordinate-time-identity.md`, wins over this one. The implementer never edits either; a requirement that proves wrong, ambiguous or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and the work that depends on it stops until the requester decides.

Contract revision: `0d7dcddbce191cc2908fd291909fa9e39eb6c5bf`, the last commit on `main` that changed the task spec or CORE-02 at the first implementer start. Name it in every candidate message.


## Purpose / Big Picture

Spacecraft in this mod are simulated in astronomical space, but players can only see and touch each other inside Minecraft. The previous node, REGION-01, showed that two craft flying in formation can share one patch of the mod's space dimension, a *region*, whose origin travels with them through space, so that only their relative motion appears in Minecraft. It set up both craft in the same region by command. In real play craft are launched separately, each gets a region of its own somewhere in the dimension, and the regions are far apart in Minecraft even when the craft are about to meet in space. Nothing yet brings them together, or separates them again when they part.

After this work a developer can start a dedicated server and two game windows and watch two craft, each in its own region 100,000 blocks apart in Minecraft, approach each other in orbit; when they come close the prototype merges the two regions into one, so the players see each other at their true relative positions; when the craft drift apart again it splits them, but not back and forth while they hover near the threshold. Four craft can converge at once. If the server is stopped in the middle of moving a craft between regions, even by killing its process, it comes back with every craft present exactly once, in exactly one region, at the right place, with its players in their seats. A report, `docs/decisions/REGION-02-region-convergence.md`, states the transfer procedure that preserved identity, position, velocity and occupants, and every case that failed. The code is a prototype in `prototypes/REGION-02/`; it is evidence, not product.


## Progress

- [x] (2026-12-18) Planning: task spec and this ExecPlan drafted; REGION-01's spec, ExecPlan, report and prototype, CORE-02, the product's craft, orbit and frame code, and the relevant Minecraft 1.21.1 / NeoForge sources read.
- [x] (2026-12-18) Contract revision recorded (implementer, first start).
- [x] (2026-12-18) Milestone 1: prototype build on the current product, with REGION-01's region code ported; the product's GameTests pass in it; the root build is unchanged.
- [x] (2026-12-18) Milestone 2: region registry with identity, slots, reclamation, occupant records and its own persistence; restart baseline.
- [x] (2026-12-18) Milestone 3: merge and split decisions, scenario orbits and the headless decision simulator.
- [x] (2026-12-18) Milestone 4: distant transfer in the game, with its journal and a first visibility mitigation, with GameTests.
- [x] (2026-12-18) Milestone 5: near transfer, all scenarios in the game, robustness cases, with GameTests.
- [x] (2026-12-18) Milestone 6: recovery from interrupted transfers; real-restart cases with simulated players (Decision Log); 140 of 140 pass in `results/restarts.md`.
- [x] (2026-12-20) Milestone 7: session tooling (recorder, prompts, runner with server restarts, client rejoin, analysis), `TEST-SESSION.md`, headless run of the step list, dedicated-server run. Stopped for the requester's session.
- [x] (2026-12-21) Requester: multiplayer session (R7) run once, `run/session-20261221-202307`; steps 12 to 21 skipped, because of the problems below. Their notes are in the chat-notes table of its `analysis.md`.
- [x] (2026-12-22) Camera fault investigated: cause found, a fault of the session's placement, not of the region code or the product (see "Resume here"). Fix committed (`ad75b00`), not yet confirmed in a game.
- [x] (2026-12-22) Requester reran the session from step 5 (`run/session-20261222-140152`): 4 of 10 seated recordings still frozen; the client drew the own craft at its spawn point. Second cause found (a craft moved far with a bare `setPos` after it was added) and fixed: crafts are put in their region before they are added, and one already in the level is moved by `Transfer.relocate` (`d7faa2b`).
- [x] (2026-12-22) Requester reran steps 5 to 9 on that (`run/session-20261222-192545`): every seated sitting ticked (median 20 a second, 0 seconds under 10 except 1 s of stall at a sprint's start in step 5), the craft in the client's ticking list and chunk ticking, drawn within 0.03 m rms of the server; the camera fault is closed as a fault of the session's setup. Steps 7 to 9 were skipped by the requester before the merge, because the other craft is out of view after about 15 s (the game shows no craft beyond roughly 150 m; the merge is at 192 m and the split at 320 m), so nothing was to be seen; the rejoin steps now sprint through the quiet stretches (clear of the transfers) and say what to expect, and end 8 s sooner.
- [x] (2026-12-22) Requester ran steps 5 to 10 on that (`run/session-20261222-194301`): all six steps done with the expected merges and splits (steps 7 to 9 now reach the merge), every seated sitting ticked (median 20 a second, 0 seconds under 10), mapping error 0, no faults or craft added or removed in any transfer; the requester's notes are all "fine", plus their question whether a new craft appearing beside the floating player in step 10 was meant (it is the other craft coming into range, and they decided it looked right). Step 10 has one mark, from B. The delayed rejoin step (19) got the same sprints.
- [x] (2026-12-22) Requester ran steps 11 to 23 (`run/session-20261222-200212`), steps 1 to 4 (`-203417`) and steps 8 to 11 (`-205621`): every step done, every `got` equals `expected`, both restarts recovered, mapping error 0 except one 5.7 mm row (a logging mistake, `Ticking.ticked`). Findings: the staged-merge blink at the last hop (inherent: the craft's true place is past the 144-block tracking range), the entry transient (closing speed x 0.116 s, vanilla), and a 0.01 s removal of a seated player from a floating player's view at a recentring.
- [x] (2026-12-23) The removal at the recentring reproduced (`run/session-20261223-030542`) with the server's new record (`chunk_in_view=false`): `Transfer.run` moved and tracked the riders before the floating player's view was updated. Fixed by updating every affected player's view before any `ChunkMap.move` (`Transfer.updateView`, also in `relocate`), with the GameTest `recentringKeepsAFloatingPlayersViewOfARider`, which failed on the old code with two removals and passes now. Confirmed by the requester's rerun of step 11 (`run/session-20261223-032600`): nothing removed or added at the 89-block recentring.
- [x] (2026-12-23) Milestone 8: report `docs/decisions/REGION-02-region-convergence.md` written; development tests rerun on the final build (see the candidate's message).
- [ ] Candidate C1 committed; waiting for the requester's acceptance, then this plan moves to `completed/`.


### Resume here (2026-12-22, written at the end of the day; superseded by the Progress list above and the report, kept for the record. Items 3 and 4 of the first finding below are not the whole cause: the second finding adds the stale position of a craft moved after it was added)

State: branch `node/REGION-02-seperate-regions-converge`, last commit `ad75b00`; the working tree is clean apart from `.codex/`, which is not mine (never stage it). No candidate committed yet.

What was found. The camera that would not turn sideways and the shaking in the pilot seat, reported in the requester's first sessions, were caused by the session, not by merging, splitting or the product:

1. The camera of a seated player takes the head yaw, not the body yaw (`LivingEntity.getViewYRot`); pitch takes the body pitch. In a faulty sitting the head yaw stays at 0, which `board` set.
2. The local player and its craft were not ticked on the client (`ptick/s` 0, `craft_in_list` 0, the craft's section `TRACKED`): the player's look was never sent to the server, so the head yaw never followed the mouse.
3. Cause: `SessionRunner.place()` teleports the player a long way and seats it; the client had no chunks under the craft, and the server only moves a seated player's chunks when the client sends its `Rot` packet, which a client with no chunk under the player never does (`LocalPlayer.tick` is guarded by `hasChunkAt`). A deadlock. The first sitting of each client worked because its view started at the origin; so did sittings with the craft in the distant region the client was already looking at.
4. Fix: `place()` calls `Transfer.sendChunksTo` (ready the chunks at the craft, update the tracking, send the chunks around it) after each teleport.
5. The `--baseline` flag (region logic off) is NOT a clean control for repeated sittings: it keeps the distant placement and drops the chunk sending. Its results must not be read as "the region code is excluded". The baseline mode stays in the code and in `TEST-SESSION.md` (check its text still says only what it can show).

Second finding (2026-12-22 afternoon, rerun `session-20261222-140152`, steps 5 to 9 with the chunk sending of `ad75b00`). The fix delivered chunks but did not cure every sitting: 4 of 10 seated recordings were still frozen (`ptick/s` 0, craft not in the ticking list, section `TRACKED`: A steps 6, 8, 9; B steps 6, 7), the rest ran at 20/s. The requester's note: "fixed some cases, maybe not all". In every frozen sitting the client drew its own craft at (0.5, 0.5), where the session spawns it, while the server had it at the region (-99999.5, -99999.5); in the healthy ones the client's craft was at the server's place. So (3) above was incomplete: not only chunks, but the client's idea of where the craft is. Mechanism, from the sources: `RegionManager.join` moves a new craft 100000 blocks with `setPos`; a tracker tells a client that starts to track an entity where it last *sent* it (`ClientboundAddEntityPacket` takes `ServerEntity.getPositionBase`), and `ChunkMap.tick` calls `sendChanges` only for an entity whose section changed or that is in entity-ticking range of a player, so a client paired in between is told the spawn point; the later teleport packet is ignored once the player rides the craft (`isControlledByLocalInstance`), and the craft at the origin is never ticked on that client (its chunks are not ticking), so the player is not ticked either. Whether the client is paired before or after a `sendChanges` is a race, hence "some sittings". Not seen before in REGION-01 because its scenarios spawned crafts where they stayed (not confirmed). Changes made after it, not yet run in a two-window session: (a) `ScenarioRun.start` now creates each craft without adding it, puts it in its region with `orbit` (which only places it, as it is not yet in the level) and only then adds it, so it is added at its destination and no client is told another place (the condition of step 5, which was never stale); (b) `RegionManager.join` places a craft through `Transfer.relocate`, for a craft that is already in the level: with riders their clients get the transfer's own `Shift` payload first and the chunks are sent ahead, as a transfer does; without riders the tracker forgets the craft and tracks it anew (reflective `ChunkMap.removeEntity`/`addEntity`, the one quick-fix element left; it breaks if those methods change). An earlier `Transfer.retrack` (commit 305e4cb, the no-rider case only) was replaced by this. Transfers themselves are unaffected: they tell the clients with the `Shift` payload. Product note (untested): `orbit` and `allocate` are how a craft enters a region, so a craft that is already in the level and has just been orbited while a client is near has the same hazard; `relocate` covers it, and the cleanest order is to orbit a craft before adding it.

Next steps, in order:

1. The requester runs `JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home prototypes/REGION-02/tools/session.sh --step 5` (no `--baseline`), steps 5 to 9, Ctrl+C after step 9. Then run `python3 -I prototypes/REGION-02/tools/analyze.py <session dir>` (Ctrl+C skips the automatic analysis) and check every recording's player tick rate: for each `client-*-step*.csv`, rows with `riding` = 1 and `own` set, the number of changes of `p_tick` per second should be 20 (it was 0 in faulty ones). The helper used was an inline Python snippet; add it to `tools/analyze.py` as a "player ticked" column (and a unit test in `tools/test_tools.py`) so later runs show it.
2. If every sitting ticks: the camera fault is closed as a session fault. Then steps 10 to 21 (`--step 10`): the requester has never run them; expect new findings.
3. If some still do not tick: look at `craft_chunk_ticking`, `craft_section` and the chunk load/unload lines (`REGION-02 chunk load|unload x z`) in `runClient.log`/`runClient2.log` of that session, and at the server's `look` events. If this resists another attempt, stop and recommend escalating the tier (the requester agreed).
4. Milestone 8: the report `docs/decisions/REGION-02-region-convergence.md` (R9): the transfer procedure that preserved identity, position, velocity and occupants, the cases that failed, and these findings: the session fault above and its mechanism; a seated player placed far from where its client looks gets no chunks (not tested in the product; the product's seating command seats near the player's view); the recorded `p_tick`/`craft_in_list` method. Do not claim anything about what a pilot sees beyond what a person reported in a run with the fix. Then re-run the development tests (below) and commit `REGION-02: candidate C1` with contract revision 0d7dcddbce191cc2908fd291909fa9e39eb6c5bf, commands and results, decisions, limitations, and the Gradle workaround.
5. Development tests to rerun before the candidate (last results, commit `c6b5188`): `/tmp/claude-501/gw.sh -p prototypes/REGION-02 test runGameTestServer` (77 pass; the script is the sandbox workaround below and may need recreating), `prototypes/REGION-02/tools/restarts.py --jobs 3` (140 of 140), `python3 -m unittest discover -s prototypes/REGION-02/tools` (12), root `./gradlew build`, and `git diff --stat main -- core mod prototypes/REGION-01` (empty). The `place()` change and the recorder columns are session code; the GameTests do not cover them, so rerun them anyway since `Transfer.sendAhead` became package-visible and `sendChunksTo` was added.

Diagnostics in the code, kept on purpose (recorder columns `p_head`, `p_tick`, `p_chunk`, `craft_tick`, `craft_in_list`, `level_normal`, `craft_passengers`, `craft_chunk_ticking`, `craft_section`; server `look` events every 10 ticks; chat notes typed with T). They are cheap; leave them unless they get in the way.

Requester's feedback to remember: they dislike leaving a fault open; they prefer isolating one variable at a time; "look here pointer" was only an idea for this test, not a general feature.

### Handoff (2026-12-20, waiting for the requester's session)

Read this first. Milestones 1 to 7 are done and committed. No candidate has been committed. The requester has been asked to run the session.

Checks, all on the code of commit `c6b5188`:

- `test runGameTestServer` in the prototype build: all 77 GameTests pass. 30 of 30 earlier runs of `runGameTestServer` with the same fix (plus trace code) also passed.
- `tools/restarts.py --jobs 3`: 140 of 140 cases pass (`results/restarts.md`, unchanged from the committed file).
- `tools/session.sh --headless`: every step's `got` equals `expected` (step 19 is scripted, with no expectation), both restarts have no failed checks, mapping error 0, no load timeouts. It has no clients, so its client columns and "faults: none" say nothing about what a client draws.
- `tools/test_tools.py`: 11 pass. Root `./gradlew build`: successful, all but one task up to date. `git diff main -- core mod prototypes/REGION-01`: empty.

Next steps:

1. The requester runs `prototypes/REGION-02/tools/session.sh` (guide: `prototypes/REGION-02/TEST-SESSION.md`). No client code has run in a real window; it is REGION-01's proven code with small changes. If something fails to start, fix it and ask again.
2. Milestone 8: analyse the session's recordings, write `docs/decisions/REGION-02-region-convergence.md` (R9), commit candidate C1.

When the requester comes back with feedback:

- The command they were given, from this worktree's root: `JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home prototypes/REGION-02/tools/session.sh`, `--step N` to go on from step N.
- Recordings are in `prototypes/REGION-02/run/session-<date-time>/`, which git ignores: they exist only in this worktree. A session with no `runClient.log` is a headless rehearsal (`session-20261220-023159` is the one reported above), not theirs.
- Read `analysis.md`, then `runClient.log`, `runClient2.log` and `server-console.log`. Match what they describe to steps by number and to their M marks (the Marks table).
- Whether they have run it yet is not recorded here: ask, or look for a new session directory.

Running Gradle from an agent session here: `java` on the path is a stub and `~/.gradle` is read-only, so use the worktree's git-ignored `.gradle-home/`, offline, and report this workaround in the candidate message:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export GRADLE_USER_HOME="$PWD/.gradle-home" GRADLE_RO_DEP_CACHE="$HOME/.gradle/caches"
    export JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Djava.io.tmpdir=$TMPDIR -Djna.tmpdir=$TMPDIR"
    ./gradlew --offline --no-daemon -p prototypes/REGION-02 runGameTestServer

`session.sh` takes `GRADLE=<script>` for the same purpose; the script runs `"$PWD/gradlew" --offline --no-daemon "$@"` with the worktree root written into it, under the same environment.

### What the requester's session showed (2026-12-21, `run/session-20261221-202307`)

Notes typed in the game's chat (added for this: `ServerChatEvent`, commit 0ac8a0a) are in `analysis.md`. The earlier session `session-20261221-200145` was abandoned. Steps 1 to 11, 22 and 23 ran; step 8 was repeated; 12 to 21 were skipped (`N`). Step 22 could not be skipped, because keys are ignored while a restart case runs. Server side everything matched: every `got` equals `expected`, mapping error 0, both restarts recovered with no failed check.

What they saw, with what the recordings say:

1. **The view shakes, in third person, nonstop, in one window at a time** (B in steps 5 and 8 second run, A in step 8 first run and step 23 before the restart). In exactly those recordings the camera, placed from the player's own look vector, sweeps 30 to 125 degrees in azimuth during every tick (it follows the partial tick) and snaps back at the next: 100 % of frames change its direction by more than 2 degrees, against 1 to 5 % elsewhere. So the player's look (`yRot`) and its previous-tick value (`yRotO`) that a frame blends differ by that amount on every tick, while the look itself drifts by only a few degrees a tick. Cause not found. The camera code is the product's (`CraftCameras`), unchanged in the prototype; the prototype's teleports of seated players use absolute angles and the relative teleport of floaters was checked (the server converts it, so its angle delta is zero). First person was reported shaking too; the recordings do not show the look, so that is unconfirmed. The recorder now writes `p_yaw, p_yaw_old, p_pitch, p_pitch_old, cam_yaw, cam_pitch, riding, focused` per frame, to settle it on the next run (is it the window with the focus? is `yRotO` stale?).
2. **"I can only move up and down, not left and right"**: A in steps 3 and 10, B in steps 4, 7, 9 and 10; sometimes it clears by itself ("now it's fixed"). Nothing recorded shows the look, so nothing is known beyond the note times. Possibly the same cause as 1.
3. **The other craft is not seen** from step 6 on, and "stopped seeing the other craft very suddenly" (A, step 6). The crafts are hundreds of metres apart and further in these steps; the game stops sending entities beyond their tracking range. Probably the vanilla range (expected, not a transfer fault); the requester asks whether that range could be raised or set by the client, and, for this test only (not a product feature), a pointer to where to look in the distant steps (they say to skip it if it is unnecessary work).
4. Step 2: both craft were seen coming into view and leaving, "a little sudden" (the same range).
5. Step 9: "two crafts side by side" for B while A saw only one; "never saw a craft" for A. Step 10: a craft came into view and a different one went out. Step 11: B saw only a top-down view of the earth, no craft.
6. `Received passengers for unknown entity` appears 3 times in A's client log and 6 in B's (steps 1 to 5, 9, 10, 22): a rider's seat packet arrived before its craft. Not matched in time to the notes above.
7. Server log: `moved too quickly` for both players (floating players, large relative moves). Not yet looked at.

Second run (`run/session-20261222-005507`, steps 5 to 9, with the look recorded; their notes are in its `analysis.md`):

- The player's own look is not the cause of the shaking: in the shaking recordings `yRot` equals `yRotO` and both are steady (for example 24.5 / 23.0 in B's step 8), yet the camera's yaw sweeps about 66 degrees through every tick. So the sweep comes from the craft's rotation as `CraftCameras` composes it (`previousRotation.slerp(rotation, partial)` with the look). The craft's rotation was not recorded; the recorder now writes its quaternion at the start and end of the blended tick.
- It happens only in seat 0, the pilot's: 6 of 6 shaking recordings over both runs are seat 0 (but most seat 0 recordings do not shake). They say it starts the moment they sit down. In B's step 8 recording the yaw hardly changes (3 of 340 two-second windows move it) while they report "only up and down": the shaking state and the look that will not turn go together there.
- The session binds the arrow keys to the craft's pitch and yaw (`tools/session.sh`, options.txt). In seat 0 these steer the craft. Whether an arrow key, a key left held in the chat or a window change is involved is not known; the recorder does not log the steering.
- Not shaking: seat 1 (never in 14 recordings), and any craft not ridden by a pilot.

What the requester's words mean (they confirmed): "movement" in their notes is looking around with the mouse (no keyboard was used to change anything), mostly in third person, also first person; "movement fine" is their check each time they sit down. "Perspective" in A's step 8 note means being tabbed into the window and controlling the game while seated, as against having chat open or looking at the other window. Only A's step 5 "movement looked fine for the crafts" meant the craft's motion on screen and ordinary traversal. So the arrow keys are not involved.

Focus against the shaking, from the `focused` column of the second run: the shaking starts as the pilot sits down (B step 8 first run and B step 5 third run, both focused at that moment). It lasted the whole of step 8 including while the window was unfocused, and stopped by itself after about 4 s in step 5 while still focused. Other recordings where the player sat down with the window focused (A step 5 first run) did not shake. So focus at the moment of sitting is neither necessary nor sufficient.

Third run (`run/session-20261222-011701`, steps 5 to 10, with the craft's rotation recorded; the chat notes are in its `analysis.md`):

- The craft's rotation is the identity, at both ends of every blended tick, in every recording (below 1 degree). So it is not what makes the camera sweep.
- The camera's yaw is wrong in a way that lasts a whole step and is set when the pilot sits down: in A step 7 and B steps 8 and 9 the player's yaw changes with the mouse (for example -8.5, -40.4, -85.8, -77.1) while `camera.getYRot()` stays at 0 (exactly 0.0 in B step 9) or sweeps between 0 and a few tens of degrees within each tick (B step 8, A step 7: linear in the partial tick, 24 or 12 degrees a tick, returning at the next). The pitch follows the player throughout. Everywhere else the camera's yaw equals the player's. Per step it is all or nothing: whole recordings are off or on. This is the requester's "can only look up and down" (steps 4, 7, 8, 9, 10) and the shaking, one fault. It does not depend on how many craft are drawn.
- `CameraAngles.of` with the identity returns the yaw it is given (checked by hand for the recorded values), and the game posts the event inside `Camera.setup` with the player's view yaw, so something other than the product's arithmetic changes the yaw, or the yaw the event is given is not the player's. The camera-angle event is now observed before and after the product's handler: yaw and pitch in and out, whether the camera's entity is the local player, whether its vehicle is the craft the player rides, and the rotation the handler was given. That is what the next run records.
- The prototype changes the product's craft only in position and seat bookkeeping (see the diff in `CraftEntity.java`); nothing there touches rotation or the camera. If the next run shows the fault arises in the product's own camera code, it is a requirement or product problem to report, not something to fix inside REGION-02 (CLAUDE.md: record `CR-<n> (proposed)` or report to the requester).

Baseline run (`run/session-20261222-014535`, `session.sh --baseline --step 5`, headless rehearsal first): with the region code that moves things off (0 transfers in the log) the fault occurred in 12 of 16 sittings, a higher rate than with it on. So it is not caused by merging, splitting, recentring, positioning, re-seating or chunk sending. Chat notes of the requester there: it seems tied to which window has the mouse at the moment of sitting down (the `focused` column does not show a clean relation: both focused and unfocused sittings were faulty and healthy).

Mechanism found (from the recordings and the game's sources, `neoforge-21.1.268-sources.jar`): the camera-angle event is given the wrong yaw before the product's handler touches it (`ev_in_yaw` differs from the player's `yRot`, `ev_is_player` = 1). In the game `LivingEntity.getViewYRot` returns the head yaw (`yHeadRot`/`yHeadRotO`), and `LocalPlayer.getViewYRot` uses it whenever the player is a passenger, whereas the view pitch uses the body pitch. That is why only the yaw is wrong and the pitch follows. In faulty sittings the head yaw stays near 0 (or sweeps between two values every tick) while the body yaw follows the mouse. What holds the head yaw there is not yet shown: candidates are the server's head-rotation packets (the server's own yaw for the player staying at the value `board` gave, 0) and the server ignoring the client's rotation while a teleport is awaited. The recorder now writes `p_head`, `p_head_old`, and the server writes a `look` event every half second (yaw, head yaw, pitch, riding) for each player, to compare.

Server against client (baseline run `session-20261222-015607`, 12 sittings of step 5, all with the `look` events): in the faulty sittings the server's yaw and head yaw of the player stay exactly where `board` put them (0.0), and so does its pitch (0.0), while the client's yaw and pitch change with the mouse (for example yaw -45.5, pitch 26.4 for ten seconds, then -88.7 / 28.8). The client's head yaw equals the server's. In healthy sittings the server's values follow the client's within a few degrees. So the server is not receiving the client's look at all during a faulty sitting, and the client's head yaw (what the camera uses) is held at the server's.

The game sends a rider's look in `LocalPlayer.tick`, as a `Rot` packet each tick, and only inside `if (level().hasChunkAt(getBlockX(), getBlockZ()))`; the same condition guards `super.tick()`, which is what sets the head yaw from the body yaw (`Player.serverAiStep`). Leading hypothesis: during a faulty sitting the client player is not ticked because the chunk it stands in is not loaded on that client. This fits everything seen (stuck head yaw, nothing reaching the server, pitch following only because the mouse sets it directly, the camera taking the stale head yaw) and would be set at the moment of sitting, when the player is moved next to a craft far from where they were and seated after `PLACE_TICKS` without anything having checked that the client has the chunk. A pending teleport would instead make the server send the player back to yaw 0 every second, which is not seen. Not yet shown: the recorder now writes `p_tick` and `p_chunk` (whether the chunk is loaded at the player's block position) for the next run.

Requester's finding and the next data (baseline run `session-20261222-020125`): the requester worked out what triggers the visible fault. The sit-down forces their look to yaw 0 (the server's and the head's); the shaking's amplitude is the difference between that forced look and where they then turn the mouse, which is why it is only the yaw and why it grows the further they turn; it happens in both windows and on repeats (J) and on ordinary step starts after the first. The recordings agree and say more: in every sitting but the first one of each client the local player's tick count does not advance at all (`p_tick` unchanged between frames in 100 % of frames, against the 82 % that 20 ticks a second gives at about 110 frames a second; the first sittings of both clients show 82 %), although the chunk at the player's position is loaded (`p_chunk` = 1 throughout), the mouse changes the body yaw and the server never receives it. So the hypothesis "chunk not loaded" is wrong; the player is a passenger and a passenger is ticked by `ClientLevel.tickEntities` only through its vehicle (`tickNonPassenger`, `tickPassenger`), so it is the craft that is not being ticked on the client after the first sitting, or the player is no longer in its passenger list. Every step makes new craft at the same two places, (0.5, 128, 0.5) and (8.5, 128, 0.5), after `reset()` discards the old ones. The recorder now writes the craft's client tick count, whether the level's ticking list holds it, whether the level runs normally and the craft's passenger count, to say which.

Baseline run `session-20261222-020826` (9 sittings per window, columns for the craft): in every sitting after the first of each client, the craft the player rides is not in the client level's list of ticking entities (`craft_in_list` = 0), its tick count does not advance, and the player's does not either; the level runs normally (`level_normal` = 1) and the craft has its one passenger (`craft_passengers` = 1) and the chunk is loaded. In the first sitting of each client both advance at 20 a second and the craft is in the list. So the client has the craft and the rider, but the craft is not ticked, so neither is its rider: no look is sent, the head yaw is not updated from the body, and the camera takes the stale head yaw. The game puts an entity in that list only while the section it stands in is marked ticking, which `ClientLevel.onChunkLoaded` does when a chunk's data arrives and `unload` undoes. Next recording adds whether the craft's chunk is in the level's ticking set, its section's status, and a log line for each chunk load and unload on the client.

Baseline run `session-20261222-022805` and a correction. In the faulty sittings the craft's chunk is not in the client level's ticking set and its section is `TRACKED`, not `TICKING` (the healthy first sitting: set, `TICKING`); no chunk was unloaded in the client log, and chunk (0, 0) was loaded twice. The craft of the repeated sittings were at x of about -79000 to -99999, the anchor of a distant region, where the baseline's switched-off chunk sending leaves the client with no chunks. So the baseline is not a clean control for repeats: it keeps the distant placement and drops the code that sends and readies chunks for it, and its faults after the first sitting are explained by that. **The earlier statement that the baseline excludes the region code is withdrawn.** What the baseline did show stands: the camera takes the head yaw, the head yaw stays at what `board` set when the player is not ticked, and a rider is ticked only through a ticked craft.

The real-code runs say something else: in `session-20261222-005507` and `-011701` the recordings with the fault (80 % or more of the frames) are those where the craft was near the origin (x from -60 to 43), and the healthy ones those where it was in the distant region (x about -99999 to -100034), with the exceptions of two healthy near-origin recordings (run 2 step 9 client A, run 1 first sittings). That points at the craft near the origin after being moved there (merge, recentring, or a repeat that places it there) and at the client's chunk ticking set for the origin chunks after the client's view had been centred elsewhere. Next: a run of the real code with the columns for the craft's chunk and section (`craft_in_list`, `craft_chunk_ticking`, `craft_section`) and the chunk load/unload log lines, steps 5 to 9.

Real-code run `session-20261222-023217` (steps 5 to 9): the fault is exactly the recordings where the craft is in the ticking-less state: the 5 faulty recordings (`ptick/s` 0, `craft_in_list` 0, chunk not ticking, section `TRACKED`) are the ones where the player's craft was at the origin (x -60 to 26) when the player was seated, and all 6 healthy ones where it was in the distant region (x about -100000), whose chunks that client had. The client log shows the origin chunks loaded only at the start (02:32:33), the far ones from 02:32:42, and none near the origin afterwards: so in a faulty sitting the client was never sent the chunks under the craft it was seated in. Cause, from the game's sources: `place()` teleports the player a long way and boards it; the server moves a player's chunk tracking (`ChunkMap.move`) only when a position or rotation packet from that player arrives (`handleMovePlayer`, for a passenger the `Rot` packet that `LocalPlayer.tick` sends every tick) or at a vehicle move, and `LocalPlayer.tick` does nothing unless the client has the chunk under the player. A player put where its client has no chunk therefore never has the chunks sent: a deadlock. It is the session's placement, not a transfer, and it is the first sitting of each client (view at the origin) that works. `place()` now readies the chunks and sends them ahead of the teleported player (`Transfer.sendChunksTo`), as a transfer does. To check in a run: every sitting should have `ptick/s` 20. (Product note for the report: a rider whose view is far from its craft and is not sent chunks cannot be ticked; the product's seating command places a player near where it is already looking, so this was not met there. Not tested.)

Differences from REGION-01's session, which used the same `board(player, 0)` and did not meet the fault (its notes record a flicker in first person on one client, step 9, which was not explained by the camera): REGION-02's `place()` teleports each player beside the craft with yaw 0 or 90, sets creative mode and flying, and waits `PLACE_TICKS` before `board`; REGION-01 made the craft face each other (`Quat.ofYaw`) and waited 10 ticks. In REGION-02 every craft has the identity rotation.

Open problem, closed in principle (2026-12-22): the plan below (product alone, then escalate) was overtaken by finding the cause in the session itself; see "Resume here". Kept for the record; it is closed when the requester's rerun shows every sitting ticking.

Features asked for, not needed for the node: an entity-range setting; a "where to look" pointer in the session only.

Findings not yet written elsewhere, for the report (R9):

- `/tp` of a member craft: it is back by the end of the tick, its rider still seated. `/tp` of a seated player far away: vanilla unseats them; they belong to no region and the seat record is dropped.
- A floating player teleported belongs to the region where they are put. A floating player moved between two near regions 330 m apart changes membership once.
- A distant transfer without the mitigation makes the server remove the rider's own craft once; with chunks sent ahead, not at all (packet-level test; nothing has been seen by a person).
- Where the near procedure cannot apply (a first merge of regions born far apart), it falls back to a distant transfer, as the Decision Log states.
- In the `destination-only` restart cases the disk holds two copies of a craft; the game refuses the second as it loads (12 of 15 cases), so recovery never had a copy to remove. Recovery's own removal of duplicates is therefore not shown by any case.


## Surprises & Discoveries

Found during planning by reading the repository and the decompiled Minecraft 1.21.1 / NeoForge 21.1.268 sources (in the Gradle cache: `~/.gradle/caches/neoformruntime/intermediate_results/sourcesAndCompiledWithNeoForge_*_output.jar`; unzip single files into `$TMPDIR` to read them). None has been run yet in this node; each is a prediction for the prototype to confirm or refute.

- Observation: a player who logs out while seated is saved where they sit and then unseated; the seat is not saved anywhere.
  Evidence: `PlayerList.remove` calls `save(player)`, then (because the product's `CraftEntity.hasExactlyOnePlayerPassenger()` always returns false) `player.unRide()`. `CraftEntity.addAdditionalSaveData` saves the craft ID, rotation, fuel and orbit, not seats. The NeoForge logged-out event fires first, before `unRide`, so a handler there still sees the seat.

- Observation: on an orderly stop the server saves and removes players before it saves chunks and saved data.
  Evidence: `MinecraftServer.stopServer` runs `playerList.saveAll()`, then `playerList.removeAll()` (which unseats everyone as above), then `saveAllChunks(...)`. Anything that records seats from live riders at chunk-save time would record none; seat records must be kept up to date when seats change and on logout.

- Observation: Minecraft's own saved data (`SavedData`) is written asynchronously, and only on autosave or stop.
  Evidence: `SavedData.save(File, ...)` hands the write to NeoForge's `IOUtilities.withIOWorker`; `MinecraftServer.computeNextAutosaveInterval` gives 300 seconds of ticks (6,000 at 20 ticks a second). So a record kept in `SavedData` may be minutes old, or half written, at an abrupt stop. Chunk and entity data are also written by background IO workers; `server.saveEverything(suppressLog, flush=true, force=true)` waits for them.

- Observation: when two saved entities with the same entity UUID are loaded, the second is refused while the first is present, with a warning.
  Evidence: `PersistentEntitySectionManager.addEntityUuid` logs "UUID of added entity already exists" and does not add the entity. A craft moved across chunks can be on disk twice after an abrupt stop (old chunk saved before the move, new chunk after); whichever chunk loads first wins, and the other copy can appear later if the first is unloaded. The craft ID (`CraftEntity.craftId()`) and the entity UUID are different numbers.

- Observation: a client ignores chunk data outside its current view range.
  Evidence: `ClientChunkCache.replaceWithPacketData` logs "Ignoring chunk since it's not in the view range" when `storage.inRange` fails. Sending a distant destination's chunks before a player has moved there therefore does nothing unless the client's chunk centre is moved first.

- Observation (from REGION-01's report, measured): the server tracks an entity for a player only if the chunk under the entity has been sent to that player, and any jump of 256 or 1,024 blocks, plain or coordinated, made each client remove the craft and add it again, with no craft drawn for about one second and riders shown unseated. A coordinated jump of up to 128 blocks, in which each client shifts everything in the region in one frame, was never noticed. Another craft is visible out to about 160 blocks (the server's view distance of 10 chunks). A distant transfer (R4) is a jump of 100,000 blocks or more, so it is expected to be visible without a mitigation.

- Observation: the product's craft carries everything a transfer needs to preserve, and moves only where it is told.
  Evidence: `mod/src/main/java/spacemod/craft/CraftEntity.java`: `craftId()` (a random UUID, saved as `CraftId`), `orbit()` / `astroState(t)` (a `CoastingOrbit`, saved as `CraftOrbit`; a burn in `tickFlight` replaces it), seats in a synced tag (`occupant(seat)`, `seatOf(entity)`, `board(player, seat)`), and its native position from its debug motion each tick. REGION-01's prototype added a positioner hook so a region sets the position inside the craft's own tick.

- Observation: the product has changed since REGION-01 copied `CraftEntity.java`.
  Evidence: REGION-01's copy says it is from commit `2287940`; since then VEH-03 (`27f6608`) changed its culling box, and VEH-04 changed rider culling elsewhere. This node's copy must start from the file on `main` at its first implementer start, not from REGION-01's copy.

- Observation (implementation): a craft just added to the level is not found by searching the level until its chunk's entities are ticking; the manager keeps the entity it was given.
  Evidence: the first in-game run failed every scenario with "the craft has no place in that region".

- Observation (implementation): a pilot's steering holds until another input replaces it, so a scripted turn has to send "no steering" when it ends.
  Evidence: `depart-scripted` split and never merged; the logged rotation and thrust showed the second turn overshooting.

- Observation (implementation): the product has 48 `@GameTest`s at this revision, not the 56 this plan expected.
  Evidence: `runGameTestServer` in the prototype build before any prototype test was added: "All 48 required tests passed".

- Observation (implementation): the product's craft moved its entity twice a tick, first to its debug-motion pose and then, with REGION-01's hook, to its region place. While the chunk at the first position was not loaded, clients were told to remove and add the craft again every tick. The replaced file now moves it once.
  Evidence: hundreds of removal packets for one craft in GameTests; none after the change. A product region positioner must not move the entity to any other place first.

- Observation (implementation): a chunk fetched within a tick cannot yet hold a visible entity. A craft moved there drops out of tracking until the chunk has been promoted, which needs the chunk source's queued work and work from other threads.
  Evidence: one removal of a mitigated distant transfer, gone once `Chunks.ready` waits until `isPositionEntityTicking`.

- Observation (implementation): the GameTest server's view distance is 2 chunks, and a test player asks for 2. Removal findings made that way do not describe a real client; the tests set both to 10.

- Observation (implementation): a killed server can leave half a line at the end of a telemetry file, and the restarted server appended to it. The log now starts a new line, and the analysis leaves such rows out.
  Evidence: `analyze.py` failed on the first headless session's recording.

- Observation (implementation): a jump of up to 128 blocks can also make the server remove a rider's own craft. Three causes were seen, each in a GameTest trace: (1) the craft's destination chunk was not yet sent, or was marked for sending again after being sent ahead, because the game holds a chunk back until its lighting, on another thread, is done; (2) the manager's end-of-tick placement moved a craft into a chunk that was not loaded; (3) a craft flying at 40 m/s, placed by its own tick, entered a chunk that was not loaded.
  Evidence: `ChunkMap.removeEntity` and `TrackedEntity.updatePlayers` stacks with `pending=true` or `ticking=false`. Fixes: `Chunks.ready` waits until the chunk is sendable (`getChunkToSend`) and drains the queued tasks; `RegionManager` readies every member's position before the level ticks; the member ticket follows the craft's chunk; short jumps send chunks ahead. A fourth cause, found later, is the next entry.

- Observation (implementation): the game queues a chunk to be sent again each time the chunk is promoted to ticking, and until it has gone the entity tracker treats everything on it as out of the player's view. This removed riders' own craft at moments unrelated to any transfer, including from a chunk under the craft 52 ticks after a recentring.
  Evidence: a channel handler in the GameTest printed, at each removal, the chunk under the craft as `ticking=true sendable=true pending=true` (ticks 20473 and 20612 of two runs). `ChunkMap.onChunkReadyToSend` marks the chunk pending for every viewer. Sending such a chunk at the moment it is queued (`RegionManager.onWatch`) ended it: 30 of 30 GameTest runs had no removal; before, removals appeared in 3 of 22 runs.

- Observation (implementation): the other intermittent failure of `recentringRemovesNothing`, "only 2 recentrings", was the test's own timing. A 40 m/s kick takes 32 ticks to pass the 64-block limit and recentring looks every 20 ticks, so kicks 50 ticks apart could reverse the craft before anything looked. Kicks are now 60 ticks apart over 300 ticks.
  Evidence: 4 recentrings in each of 30 runs.

- Observation (implementation): two things make a GameTest unlike a real client here. The GameTest server runs ticks as fast as it can, far faster than chunks load; and a test player sends no movement packets, which for a rider are what move its chunk loading (`handleMovePlayer` calls `ChunkSource.move`). The removal test paces its ticks at 50 ms and `Run.clients()` now does what the packet would.

- Observation (implementation): ModDevGradle's run argument files (`build/moddev/*RunVmArgs.txt`) are rewritten by every Gradle run. Restart servers running beside a headless session picked up its properties, ran the session themselves and wrote into its directory; 137 of 140 cases failed. `writeServerLaunch` now keeps copies. Do not run the two together anyway.

- Observation: the core already converts a native state from one region to another.
  Evidence: `core/src/main/java/spacemod/frames/RegionFrame.java` has `toRegion(RegionFrame target, NativeState state)`, which subtracts the large astronomical quantities first.


## Decision Log

- Decision: write a task spec although the roadmap makes it optional for research nodes.
  Rationale: the scenarios, the restart cases, the working targets, the hands-on session and what the report must answer should be the requester's to approve, as for REGION-01.
  Date/Author: 2026-12-18, planning agent.

- Decision: the prototype is a new standalone build, `prototypes/REGION-02/`, that compiles the product's current `core` and `mod` sources and copies (does not import or modify) what it reuses from `prototypes/REGION-01/`.
  Rationale: REGION-01's prototype is the evidence behind an accepted report and must stay as it was. Its `CraftEntity.java` copy predates VEH-03 and VEH-04. Copying a few classes is cheaper than coupling two prototypes. Alternatives considered: extending REGION-01's build in place (changes accepted evidence); a Mixin on the product craft (REGION-01 rejected this as fragile and unfamiliar).
  Date/Author: 2026-12-18, planning agent.

- Decision: the prototype keeps its own records in one file, `<world>/region02/registry.dat` (compressed NBT), written synchronously at every step of a transfer by writing a temporary file, forcing it to disk and renaming it over the old one in one atomic move. It does not use `SavedData`.
  Rationale: R6 needs to know exactly what had reached the disk at each interruption. `SavedData` is written on a background worker and only every 300 seconds or at stop (Surprises). A file of a few kilobytes written a few times per transfer costs nothing measurable. The technique is not new: vanilla writes each player's file and `level.dat` to a temporary file and swaps it in with `Util.safeReplaceFile`, keeping a `.dat_old` copy (`PlayerDataStorage.save`, `LevelStorageSource`), and journals plus atomic renames are the usual way databases survive crashes. Mods that keep world-wide state mostly use `SavedData`, which is the conventional choice and probably the right one for the product; PERSIST-01 decides. Neither choice removes the real difficulty, which is that the prototype's records and Minecraft's chunk files cannot be written in one atomic step; the journal and recomputing positions from states are what handle that, and they work with either store.
  Date/Author: 2026-12-18, planning agent; precedent added at the requester's question.
  Date/Author: 2026-12-18, planning agent.

- Decision: the registry is the authority for which region each craft is in, for region identities, anchors and origins, and for seats; the craft entity remains the authority for the craft's astronomical state, as in the product today. The registry also stores each member's orbit anchor (the `OrbitTag` the product writes) at each transfer and at each save, to tell a stale saved copy of a craft from the current one.
  Rationale: a transfer changes only membership; a native position is a function of membership and state (`n = A + M (r − r_O)`), so recovery can recompute every position instead of trusting where an entity was saved. Keeping the state on the entity changes the product's behaviour least. If the two copies of a duplicated craft disagree, the one whose orbit anchor has the later epoch is kept; equal anchors mean identical states.
  Date/Author: 2026-12-18, planning agent.

- Decision: starting values for the thresholds are: merge when horizontal separation ≤ 192 m and vertical ≤ 128 m; split when horizontal ≥ 320 m or vertical ≥ 224 m; projected-motion criterion off by default, with a minimum of 20 s inside the merge thresholds when on. All are configurable by command.
  Rationale: craft are drawn only within about 160 blocks horizontally (REGION-01), so merging at 192 m brings players together before either could see the other, and height plays no part in that limit. The split thresholds leave 128 m and 96 m of hysteresis. A merged region with members up to 224 m apart vertically, its mean kept near y 128 by automatic recentring (32 blocks), stays between about y 16 and 240, inside the space dimension's −64 to 319 and well above the void at −128. Two regions that have just split are at least 320 blocks apart horizontally or 224 vertically, beyond tracking. A 50 m/s flyby at 50 m spends about 7.4 s within 192 m (a 371 m chord), so a 20 s minimum excludes it while a 2 m/s approach (about 190 s) still merges. The report recommends final values.
  Date/Author: 2026-12-18, planning agent.

- Decision: survivor rule: in a merge, the region with the most seated players survives, then the one with more members, then the older one, then the smaller ID as text. In a split, the group with the most seated players keeps the region, then the larger group, then the group holding the smallest craft ID as text. Floating players belong to the region of the nearest member within 128 blocks, otherwise to the region whose anchor is nearest within 512 blocks, otherwise to none.
  Rationale: whoever survives sees nothing move; moving fewer players makes a visible transfer less likely to be seen. 128 blocks is the product's sky association range (`mod/src/main/java/spacemod/sky/CraftAssociation.java`), so a floating player's region and sky agree. Ordering by ID text makes every decision deterministic.
  Date/Author: 2026-12-18, planning agent.

- Decision: the near transfer starts as "split in place, merge by the mismatch". A split gives the departing group a new region whose origin is a coasting reference through the group's mean state and whose anchor is `A_old + M (r_O,new − r_O,old)` at the split instant, so no native position changes. A later merge of two such regions shifts the absorbed one by their mismatch (defined in Context), in one coordinated jump if it is at most 128 blocks, otherwise in coordinated jumps of at most 128 blocks spaced at least 2 s apart, otherwise (if a footprint would overlap another region's, or the mismatch exceeds 1,024 blocks) by a distant transfer. The implementer may replace this with a better near procedure and records why.
  Rationale: R4 asks for one procedure that keeps players within REGION-01's invisible limit. Splitting in place moves nobody. Re-merging regions born from one split is the common case in `oscillate`, `chain` and `depart`. REGION-01 never tried repeated coordinated jumps, so staging is itself a finding. A variant worth trying if staging is visible: keep split regions co-registered horizontally (each region's recentring keeps its contents at their true horizontal positions relative to the other), so that only a vertical mismatch remains at the merge.
  Date/Author: 2026-12-18, planning agent.

- Decision: a distant transfer uses REGION-01's coordinated-shift message for the moved players' own clients, and a first mitigation is built before the session; the candidates are listed in Milestone 4 and the implementer picks one by a quick trial.
  Rationale: REGION-01's evidence predicts a one-second loss of the craft at this distance. The session is the only place to judge visibility, so the mitigation must exist before it, as REGION-01 built its coordinated jump before its session.
  Date/Author: 2026-12-18, planning agent.

- Decision: every transfer is a sequence of named steps with a journal entry, and the prototype can stop the server at any step boundary, in either of two ways and with a chosen disk state, from a system property. Real restarts are driven by a script without players; seated players across a restart are covered by GameTests with test players and a simulated restart, and by two session steps with real players.
  Rationale: R6. A dedicated server started by a script has no players, and GameTest players do not survive a real restart, so neither alone covers occupants across a real restart.
  Date/Author: 2026-12-18, planning agent.

- Decision: merge and split decisions live in a Minecraft-free class used both by the game and by a headless decision simulator that steps scenarios through time with the product's coasting orbits.
  Rationale: hysteresis, groups, survivor and ordering can then be tested over hours of simulated orbit in seconds, and the scenarios can be shown to produce the intended merges and splits before anyone watches them.
  Date/Author: 2026-12-18, planning agent.

- Decision: the requester runs the two-window session by hand from written instructions; the implementation agent prepares everything else and analyses the recordings. The session includes one piloted step (`depart`) and two real restarts.
  Rationale: agent sessions cannot open game windows. Flying away and back is the first real test of a split by acceleration, and REGION-01 left flying untried (its H1 verdict). Restarts with real seated players are the case R6 cares most about. The requester agreed to both and asked that neither needs a command: the runner seats and fuels them for the piloted step and guides them on screen; the runner stops the server, `session.sh` restarts it and resumes, and the clients rejoin without a click.
  Date/Author: 2026-12-18, planning agent; requester's request on the first draft.

- Decision: one `Transfer` class runs both procedures; the procedures differ only in the frames `RegionManager` hands it (a slot far away, the split's in-place frame, or a hop of at most 128 blocks). A split under either procedure may also relabel the region that keeps its identity, giving it a new reference in place.
  Rationale: the steps, the journal, the halt points and the measurements are then the same code for every case, so each restart case tests the code every transfer runs.
  Date/Author: 2026-12-18, implementer.

- Decision: near-procedure fallbacks, each logged with its cause. A split is made in place only if the two groups are at least 192 m apart horizontally (beyond what either could draw of the other); otherwise, as when they separate only vertically, it is a distant transfer. A merge is direct up to 128 blocks, staged up to 1,024, and distant beyond that or if a hop would land in a third region. A staged merge that stops being due is abandoned by moving the region to a distant slot.
  Rationale: R4 allows stated fallbacks. Two regions born far apart are about 100,000 blocks apart natively, so their first merge cannot be near: on `approach` the near procedure makes a distant merge and an in-place split.
  Date/Author: 2026-12-18, implementer.

- Decision: a craft placed in orbit within merging distance of a region joins it at once instead of getting a region of its own; two scenarios, `rejoin` and `rejoin-through`, are added to R5's so that the near merge (direct and staged) is exercised from regions born of one split.
  Rationale: R2 ("a craft orbited by command and not within merging distance gets own region"). The decision simulator follows the same rule.
  Date/Author: 2026-12-18, implementer.

- Decision: the mitigation for a distant transfer is "chunks sent ahead": within the transfer's tick, after the craft move, each affected player is given the new view centre and the chunks around every arriving craft before the entity tracker looks again. Candidates (b) and (c) of Milestone 4 were not built.
  Rationale: the implementer cannot run a game window, so the planned quick visual trial is not possible. A packet-level GameTest shows no removal is sent; whether anything is seen is left to the session, which runs one `approach` with the mitigation off to compare.
  Date/Author: 2026-12-18, implementer.

- Decision: after a restart, recovery applies the registry's orbit to a craft entity that is older than it, and makes a member whose chunk never reached the disk again from the registry's snapshot, with the same entity UUID. The journal is always rolled forward.
  Rationale: the game's chunk files and the registry cannot be written atomically together; whichever is newer for a craft is used.
  Date/Author: 2026-12-18, implementer.

- Decision: the restart cases run on real dedicated servers with simulated players (two seated, one floating) joined by the server itself, rather than without players. This replaces "Real restarts are driven by a script without players" above. The session's two restart steps use the same case set-up and the same invariant check.
  Rationale: seats and floating positions are the parts of R6 most likely to fail, and this covers them across every case with a real process restart.
  Date/Author: 2026-12-18, implementer.

- Decision: a floating player's recovery is checked at the moment they are placed (position and velocity against what they left), not ticks later.
  Rationale: from then on their own client moves them, which a simulated player does not; checking later measured 0.44 m of ordinary relative drift that no client was applying.
  Date/Author: 2026-12-18, implementer.

- Decision: in the session, pause freezes the whole world (`/tick freeze`), long coasts are sprinted, and the arrow keys are bound to turn the craft.
  Rationale: pausing only a timer would let the scene move on; the default turning keys are on a number pad.
  Date/Author: 2026-12-18, implementer.


- Decision: every placement of a craft (transfer, orbit command, recovery, scenario set-up) first waits, within the tick, until the destination ticks entities, for at most 2 s (`region02/Chunks.java`); a transfer that runs out of time logs `load-timeout` and goes on.
  Rationale: Surprises. A late craft is better than a half-finished transfer.
  Date/Author: 2026-12-18, implementer.

- Decision: each tick the manager puts back any member that is not where its state maps (for example after `/tp`), and treats a cached member entity removed with a destroying reason as destroyed.
  Rationale: R5's `/tp` case; an untracked discarded entity raises no leave event.
  Date/Author: 2026-12-18, implementer.

- Decision: what a client draws is compared with the server by universe time, with one fitted delay per step and client, between craft of one region only, leaving out frames while time was sped up or stopped.
  Rationale: R8's residual, as REGION-01 R6 defines it. A shift of a whole region cancels, so a transfer counts only for what it changes on screen.
  Date/Author: 2026-12-18, implementer.

- Decision: the headless run of the step list is `session.sh --headless`, on a real dedicated server with simulated players and both real restarts, instead of a GameTest.
  Rationale: it runs the runner, the restarts and the launch script that the requester will run.
  Date/Author: 2026-12-18, implementer.

- Decision: a jump of at most 128 blocks always sends the arriving chunks ahead to the players who move with it; a longer one only when the mitigation is on.
  Rationale: a short jump is meant to be invisible. The session's unmitigated step still shows a bare distant transfer. It costs resent chunks at each recentring, which the session's traffic figures include.
  Date/Author: 2026-12-18, implementer.

- Decision: while the mitigation is on, a chunk that is queued for a player and lies on or within 2 chunks of a member craft is sent at once (`RegionManager.onWatch`, on NeoForge's `ChunkWatchEvent.Watch`), and taken off the game's queue.
  Rationale: Surprises. The cause is the queueing itself, so it is handled where it happens rather than by looking for removals afterwards. The session's unmitigated step still shows bare vanilla behaviour. It costs some chunks sent outside the game's rate limit, which the session's traffic figures include. A product would need the same or another way to keep a rider's craft tracked; REGION-02's report says so.
  Date/Author: 2026-12-20, implementer.

- Decision: remove the reflective `retrack` (`ChunkMap.addEntity/removeEntity`) that was added for riderless craft moved after they were added.
  Rationale: there was no evidence that it was needed; crafts are now put in their region before they are added (`ScenarioRun`), and a craft with riders is moved by `Transfer.relocate` using the transfer's own procedure. Fewer reflective hooks into the game.
  Date/Author: 2026-12-23, implementer.

- Decision: a craft's first tick is logged as the manager left it (`Ticking.ticked`); the 5.7 mm row was a logging artifact, not a position error.
  Rationale: a craft with no tick behind it was treated as ticking, so a pre-correction error was logged; the end-of-tick invariant never failed. Unit test `TickingTest`.
  Date/Author: 2026-12-23, implementer.

- Decision: every affected player's chunk view is brought up to date before any player is moved in the tracker (`Transfer.updateView`; MOVE and `relocate` are two loops).
  Rationale: `ChunkMap.move(p)` asks every other player whether `p`'s entity is still in their view; a player updated later is judged against stale views. Found from the server's `untracked` record (`PlayerEvent.StopTracking`, `RegionManager.onStopTracking`), reproduced by a GameTest.
  Date/Author: 2026-12-23, implementer.

- Decision: the staged-merge blink (a craft's true place past the 144-block tracking range at the last hop) is reported as a finding, not fixed.
  Rationale: avoiding it means changing when a merge is allowed or abandoning staging for regions further apart than the view range, which is REGION-03's decision; the report recommends it.
  Date/Author: 2026-12-23, implementer.

## Outcomes & Retrospective

Built and measured: regions with identity, merge and split with hysteresis, a journalled six-step transfer (distant and near procedures), recovery by rolling the journal forward (140 of 140 cases and two real restarts), and the two-player session with analysis. Everything is in the report. Findings that are not region defects: the session's placement and a bare `setPos` of an added craft left clients unable to tick their craft (found after many sessions; mechanism in the report). Open: the staged-merge blink, the entry transient, (the recentring removal is fixed and confirmed).

What cost time: the camera fault (hypotheses disproved one by one before the cause, the placement, was found); the baseline run that was not a clean control. What helped: recording both clients every frame, the server's own record of why an entity stopped being tracked, and reproducing each client finding in a paced GameTest before changing code.

At acceptance, add the tiers used (`space-agent usage REGION-02`), the number of candidates and the number of requester interventions.


## Context and Orientation

This section explains everything the work relies on. Read it before touching code.

**Repository layout.** `core/` is the simulation library: pure Java 21, no Minecraft classes (the build enforces this). `mod/` is the NeoForge mod for Minecraft 1.21.1 that embeds `core`. `prototypes/REGION-01/` and `prototypes/VEH-01/` are earlier prototypes: standalone Gradle builds that nothing else includes. `docs/` holds the roadmap, task specs, decisions and plans. The Gradle wrapper is `./gradlew` at the root; the version catalog is `gradle/libs.versions.toml` (NeoForge 21.1.268, ModDevGradle, JUnit). Root `gradle.properties` sets `mod_id=spacemod`.

**Frames and the mapping.** CORE-02 (`docs/decisions/CORE-02-coordinate-time-identity.md`) fixes the conventions. Astronomical positions and velocities are SI (metres, m/s) in a frame centred on a body with ecliptic axes, +Z ecliptic north. Universe time `t` is a 64-bit count of microseconds; one normal game tick is exactly 50,000 µs, and time does not advance while the server is stopped. Minecraft ("native") coordinates are blocks, 1 block = 1 m, +y up. A fixed rotation `M` turns astronomical axes into native ones: native x = X, y = Z, z = −Y, so ecliptic north is "up". A region is an anchor `A` (a native point) and an origin state `O(t)` (body, position `r_O`, velocity `v_O`); an object at `(r, v)` about the same body at the same `t` belongs at native position `n = A + M (r − r_O)` with native velocity `u = M (v − v_O)` blocks per second. Moving an object to another region, or changing a region's origin, changes native coordinates and never an astronomical state (CORE-02 §6). CORE-02 §8 says craft have random version 4 UUIDs that survive region transfers and restarts and are never reused. CORE-02 §9 lists the hypotheses this node tests: H6, moving a craft and its occupants between regions, including across a restart, preserves identity and astronomical state exactly (refuted by any duplicate, loss or jump); H7, a region has a UUID of its own that is never reused, although its anchor slot may be.

**The mismatch between two regions.** For regions P and Q at the same `t`, every object's native position in Q minus its native position in P is the same vector for all objects: `m = (A_Q − M r_O,Q) − (A_P − M r_O,P)`. Moving a group from P to Q therefore shifts everything in it by `m`, and changes native velocities by `M (v_O,P − v_O,Q)`. If `m` is small, the transfer is a small coordinated jump; two regions with `m = 0` and equal origin velocities are, natively, one region. Two members in different regions appear natively `m` away from where they truly are relative to each other. In a distant transfer `m` is about 100,000 blocks.

**What REGION-01 found** (`docs/decisions/REGION-01-shared-moving-region.md`). The server holds members within 0.1 mm of their mapped positions. Clients draw them about 100 ms late and within 4.4 cm at relative speeds up to 1 m/s, 0.2 m at 10 m/s. Another craft is drawn out to about 160 blocks; a floating player more than 128 blocks from every craft gets the product's default sky. Recentring is invisible only as a coordinated jump of at most 128 blocks; recommended automatic past 64 blocks horizontally or 32 vertically. Jumps of 256 blocks or more make clients drop and re-add craft for about a second. Loading destination chunks on the server before moving anything prevents losing a craft (one moved into an unloaded chunk can be saved away with it). A member whose chunk does not tick entities must be positioned by the region manager itself. A floating player's velocity change must be applied on their client, and creative flight damps it away.

**Product code this work uses** (all unchanged except the replaced files):

- `core/src/main/java/spacemod/frames/RegionFrame.java`: `RegionFrame(Vector3 anchor, AstroState origin)` with `toNative(AstroState)`, `toAstro(NativeState)` and `toRegion(RegionFrame, NativeState)`. `NativeAxes.toNative` / `toAstro` apply `M` and `Mᵀ`. `AstroState(String body, long t, StateVector state)`; `StateVector(Vector3 position, Vector3 velocity)`.
- `mod/src/main/java/spacemod/coast/CoastingOrbit.java`: unpowered motion about one catalog body; `stateAt(long t)` returns `At(AstroState)` or `Failed`; `advanceTo(now)`. No Minecraft imports, usable in unit tests. `Bodies.CATALOG`; `Placement.circular(body, altitude, inclination)`.
- `mod/src/main/java/spacemod/craft/CraftEntity.java`: the craft. `craftId()`, `orbit()`, `placeInOrbit(AstroState)`, `astroState(t)`; seats (`occupant`, `seatOf`, `board`, `request`; riders are placed at their seat's eye point by `positionRider`); flight controls (`acceptPilotInput`, package-private, used by CTRL-01's GameTests; a burn replaces the orbit inside `tickFlight`); client blending over three ticks (`lerpTo`, `clientTick`); culling over both ends of a tick; saving (`addAdditionalSaveData`, `readAdditionalSaveData`). `hasExactlyOnePlayerPassenger()` returns false, so a craft is always saved in its chunk, never in a player's data.
- `mod/src/main/java/spacemod/craft/OrbitTag.java`: encodes and decodes an orbit's anchor state; usable to store and compare a member's orbit in the registry.
- `mod/src/main/java/spacemod/clock/WorldClock.java`: `WorldClock.of(server).micros()` is universe time.
- `mod/src/main/java/spacemod/sky/CraftAssociation.java`: which craft a player's sky comes from (their seat's craft, otherwise the nearest orbiting craft within 128 blocks).
- `mod/src/main/java/spacemod/gametest/`: 56 product GameTests, `TestSupport` and `SpaceTestLevel` helpers; `FlightControlsGameTests.java` shows how tests drive a burn.

**REGION-01 prototype code to copy and adapt** (from `prototypes/REGION-01/`, never edited there): `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties` (a build that compiles the product's sources with replaced files excluded, and runs `client`, `client2`, `server`, `gameTestServer`); `src/main/java/spacemod/craft/CraftEntity.java` for its marked `REGION-01` changes only (the `NativePositioner` hook and `shiftClientState`), to be re-applied to the current product file; `region01/math/RegionMath.java` (origin change arithmetic, mean state, recentring tests) and `Origin.java`; `region01/net/Payloads.java` and `region01/client/ClientShift.java` (the coordinated shift); `region01/RegionManager.java` for its positioning of members that do not tick, its loading of destinations before a move, and its recentring (rewrite the rest: it is in memory and command driven); `region01/gametest/Scene.java` (GameTest scene setup; `Scene.player` joins a real `ServerPlayer` through the player list over an in-memory connection, so it can log out and in, firing the NeoForge events); `region01/session/` (`SessionRunner`, `SessionSteps`, `ProxyControl`), `region01/client/` (`SessionHud`, `RegionRecorder`, `ClientZoom`), `region01/RegionLog.java`, and `tools/` (`session.sh`, `delayproxy.py`, `analyze.py`, `test_tools.py`); `TEST-SESSION.md` and `README.md` as models.

**Minecraft facts this plan relies on** are listed in Surprises & Discoveries with the source location of each. Re-check any that a result seems to contradict.

**Terms used below.** A *member* is a craft in a region. A *floating player* is an unseated player the prototype counts as in a region. A *transfer* moves a member with its riders, or a floating player, between regions; a *merge* and a *split* are made of transfers (R3). The *survivor* keeps its identity. A *distant transfer* moves between anchor slots at least 100,000 blocks apart; a *near transfer* keeps each move within 128 blocks. A *coordinated jump* is a move that each client also applies to everything it shows of the region in one frame. The *journal* is the registry's record of a transfer in progress. An *orderly stop* is the server's own `/stop`; an *abrupt stop* ends the process at once with `Runtime.getRuntime().halt(…)`. The *recovery invariant* is R6's list. *Footprint* is the set of chunks within 160 blocks of any member of a region.


## Plan of Work

The work proceeds in eight milestones, with the requester's session between the seventh and the eighth. Each ends with something that runs and a commit (`REGION-02: <what> (M<n>)`). The prototype's Java package is `region02`.

### Milestone 1: the prototype build

Create `prototypes/REGION-02/` by copying REGION-01's `build.gradle.kts`, `settings.gradle.kts` and `gradle.properties`, renaming everything `region01` to `region02` (system properties, run directories, the class package). Copy the current `mod/src/main/java/spacemod/craft/CraftEntity.java` to `prototypes/REGION-02/src/main/java/spacemod/craft/CraftEntity.java`, with a header naming the source commit, and re-apply REGION-01's two marked changes (the static `NativePositioner positioner` hook called inside `tick()` and `shiftClientState(Vec3)`), plus one more: a static `SeatListener` called from `setSeat` on the server, so the registry hears of every seat change. Mark every change `REGION-02`. List the replaced file in a README. Copy and rename `RegionMath`, `Origin`, `Payloads` and `ClientShift`, and the GameTest `Scene` helper.

Result: `./gradlew -p prototypes/REGION-02 build runGameTestServer` passes with the product's GameTests; `./gradlew build` at the root is unchanged; `git diff main -- core mod` is empty.

### Milestone 2: regions with identity and their own persistence

Write `region02/Region.java` (ID, anchor, origin, members, creation tick, kind of slot: distant or near), `region02/AnchorSlots.java` (distant slots on a grid at x = 100,000·i, z = 100,000·j, y = 128, skipping slot (0, 0); a slot is free when no region holds it; near anchors are recorded with their footprint), and `region02/Registry.java` (all regions, the retired IDs with the survivor each was merged into, member orbit anchors, seat records, floating-player records and the journal; `load(Path)` and `write()` as decided in the Decision Log). Write `region02/RegionManager.java` as the Minecraft glue: it registers the positioner, positions every member each tick from its state in its region (including members whose chunk does not tick, as REGION-01 did), runs automatic coordinated recentring (64 horizontal, 32 vertical), reclaims empty regions, keeps chunk tickets around each member, and writes the registry on every change. `region02/Occupants.java` keeps seat records from the seat listener and the NeoForge logged-out event (which fires before Minecraft unseats the player), records a floating player's region and astronomical state on logout, and on login reseats players (loading the craft's chunk first) or places floating players by mapping their recorded state, propagated as a coasting orbit to now, into the region recorded, or into its survivor if it was retired. Commands under `/region02`: `orbit <craft> earth circular <km>` (a craft placed in orbit gets its own region), `regions` (list with IDs, slots, members, seats), `kick`, `thresholds ...`, `procedure distant|near`, `log start|stop`.

GameTests: a craft placed in orbit gets a region with a fresh ID at a free slot; reclaiming frees the slot and a new region at the same slot has a new ID; every member is in exactly one region; mapping error ≤ 1 mm per tick; a simulated restart (write the registry, serialize every craft entity with `saveWithoutId`, discard them and the manager, load both back) restores IDs, anchors, origins, members and positions; seated test players (joined as `Scene.player` does) logged out through the player list and joined again are reseated in the same seats. Also a first real restart, by hand: place two craft, `/stop`, start again, `/region02 regions` shows the same.

### Milestone 3: merge and split decisions, scenario orbits, and the decision simulator

Write `region02/math/Decisions.java`, free of Minecraft: given every region's members and their astronomical states at one `t`, the thresholds and the projected-motion setting, return the splits and merges due, in a deterministic order, with survivors chosen by the rule in the Decision Log. Separation is `M (r_B − r_A)` split into horizontal and vertical parts. Splits first: within each region, link members whose separation is within the split thresholds, directly or through others; each linked group other than the survivor's becomes a new region. Then merges: link regions whose separation is within the merge thresholds (and, if the projected-motion criterion is on, are predicted from their members' coasting orbits to stay within them for the minimum time, sampled every second); each linked set merges into its survivor. A region that has just split cannot meet the merge thresholds with its own part, so the two steps cannot undo each other in one tick.

Write `region02/math/Scenarios.java`: each R5 scenario's initial orbits about the Earth at about 400 km, designed with the linearized relative motion about a circular orbit (Clohessy–Wiltshire: for a target at orbital rate `n`, a chaser offset `x` radially, `y` along track and `z` across track moves as `x(t) = 4x₀ − 3x₀ cos nt + (ẋ₀/n) sin nt + (2ẏ₀/n)(1 − cos nt)`, `y(t) = y₀ + 6x₀(sin nt − nt) − ẏ₀(3t − 4 sin nt / n) + (2ẋ₀/n)(cos nt − 1)`, `z(t) = z₀ cos nt + (ż₀/n) sin nt`; for the few minutes of an approach this is nearly straight-line motion), converted to absolute states and then checked by propagating both orbits with `CoastingOrbit` and finding the actual closest approach, its time and distance. `oscillate` may use scripted kicks; `depart` uses a burn (the product's `PoweredStep` through `acceptPilotInput`, called from a helper class in package `spacemod.craft` inside the prototype's own sources).

Write `region02/math/DecisionSimulator.java`: steps a scenario through time in 50 ms ticks without Minecraft, keeping an abstract registry (IDs, origins, members), applying `Decisions` and the origin changes a transfer makes, and returning the list of merges and splits with their times and the largest region extent. JUnit tests: `approach` gives one merge then one split; `oscillate` gives one merge and no split, and its variant a merge and a split each time; `swarm` ends with one region, with two merges in one tick; `chain` merges all three and splits when B leaves; `flyby` merges with the criterion off and not with it on; the survivor and order are the same on every run; IDs are never reused.

### Milestone 4: the distant transfer

Write `region02/Transfer.java`, a transfer as a sequence of steps, each followed by an optional halt point (Milestone 6): `JOURNAL` (write the journal entry: transfer ID, kind, source and destination region IDs, or the full record of a region a split creates; the craft IDs with their orbit anchors; the seats; the floating players; then write the registry), `LOAD` (add tickets for the destination chunks and load them), `NOTIFY` (send the transfer message to every affected player), `MOVE` (set each craft's position from its state in the destination, place its riders, teleport floating players relatively, add their velocity change on their clients, update their chunk tracking), `COMMIT` (move membership, retire or create region IDs, clear the journal entry and write the registry, all in one write), `RELEASE` (drop the source's tickets; reclaim it if empty). Write `region02/DistantTransfer.java`. Record each transfer in the log with states before and after, seats before and after, the floating players' astronomical states before and after, the server time it took, and whether the transfer left every member in exactly one region.

Then try one mitigation of the predicted one-second loss of the craft, and keep the one that works best in a quick trial with two clients run by the implementer (the analysis tools will tell). Candidates, cheapest first: (a) move the moved players' client chunk centre to the destination and send the destination chunks a tick before the move, so that tracking does not lapse; (b) on the moved players' clients, draw a client-only stand-in of each moved craft (and seat the local player's camera on it) from the moment the real one is removed until it is added again; (c) cover the transfer with a short fade on the moved players' screens. Record the choice and its evidence in the Decision Log. If none works within about a day, keep the plain distant transfer for the session and say so.

GameTests: a distant merge and a distant split of two craft with seated test players and a floating test player keep every state bit-identical, keep seats and riders, leave every member in exactly one region at every tick boundary, keep the mapping error ≤ 1 mm in the transfer tick, and change each floating player's astronomical position by ≤ 1 cm and velocity by ≤ 1 cm/s.

### Milestone 5: the near transfer and the scenarios in the game

Write `region02/NearTransfer.java` as decided in the Decision Log: a split in place, and a merge by the mismatch in one or several coordinated jumps, falling back to a distant transfer when a footprint would overlap another region's or the mismatch exceeds 1,024 blocks. It uses the same steps and journal as the distant transfer; the staged merge journals each stage. Make the procedure selectable (`/region02 procedure distant|near`) and the default near. Add `/region02 scenario <name> [procedure]`, which spawns the scenario's craft at fresh places, puts each in orbit in a region of its own, and starts any scripted kicks or burns.

Run every scenario in GameTests through the manager, once with each procedure that applies to it (R5) (with `/tick sprint`-like fast ticking where a scenario needs minutes), and check the merges and splits against the decision simulator's list for the same scenario, plus states, seats, membership and mapping error throughout. Add the robustness cases of R5: vanilla `/tp` of a member craft (the positioner puts it back in the next tick; check), `/tp` of a seated player (unseats them in vanilla; record what happens), `/tp` of a floating player into another region's area and far from any region, and a floating player moved step by step from one near region's area into its neighbour's. Record outcomes; fix what breaks the R6 invariant, and report the rest.

### Milestone 6: interrupted transfers and recovery

Write `region02/Recovery.java`, run once when the space level has loaded: read the registry; for each journal entry decide, by its last completed step, whether to complete the transfer (roll forward) or undo it (roll back) — the starting rule is to roll forward whenever the destination region exists in the registry or the journal, which is always the case after `JOURNAL`, because positions are recomputed from states and so completing is safe to repeat; load the chunks where each craft in the entry could be (its source and destination neighbourhoods); count the craft entities carrying each craft ID; if there are several, keep the one whose orbit anchor has the latest epoch and discard the others; position every member in its region; write the registry. Keep a listener on entities joining the level, so that a stale copy loaded later is also discarded.

Write `region02/HaltPoint.java`: system properties `region02.halt=<procedure>:<kind>:<step>:<mode>` choose where to stop, where `mode` is `orderly` (call `server.halt(false)`; the server saves everything as it stops), `abrupt` (halt the process with nothing saved since the scenario's set-up, which forces one full save with `saveEverything(true, true, true)`), `abrupt-flushed` (force a full save including flushing the IO workers, then halt), or `abrupt-registry-behind` (the same, but the registry write of the current step is skipped, so the game's data is ahead of the prototype's). Write `prototypes/REGION-02/tools/restarts.py`: for every combination of procedure (distant, near), kind (merge, split), step (each step boundary, plus none) and mode, it starts the dedicated server with `-Pregion02Case=...`, which sets up the case and runs the transfer until the halt point after writing a before-snapshot (craft IDs and states, membership, entity census by craft ID); then it starts the server again with `-Pregion02Verify=true`, which runs recovery, waits 40 ticks, writes an after-snapshot and a verdict line for each part of the recovery invariant, and stops; the script writes `results/restarts.md` with one row per case. GameTests cover the same steps with a simulated restart and seated and floating test players, who log out before the simulated stop and join again after it.

Accept the milestone when every case has a row. A failing row is a finding to fix if it is the prototype's fault and cheap, otherwise to report.

### Milestone 7: measurement tools, session instructions, and the stop

Copy and adapt REGION-01's telemetry, client recorder, on-screen prompts and keys, session runner, `session.sh`, delay proxy and `analyze.py`. Additions: the server log records every transfer and its steps; the client recorder records, per frame, every craft it holds (ID, drawn position, its vehicle state) and the local player's seat, and every entity removal and addition; `analyze.py` reports, for each transfer and each client, the residuals and rider camera in the 2 s around it, removals and additions with their durations, seat changes, and traffic; and lists merges and splits per step against those the step intends. The session runner can stop the server at a chosen transfer step (orderly or abrupt) and `session.sh` restarts it on the same world, resuming at the next step; the client, in session mode, rejoins by itself a few seconds after a disconnect, retrying until the server is back, with no click (if the disconnected screen cannot be left without one, the client opens the connection itself from a client tick handler). For `depart`, the runner seats the player in the pilot seat and fills the tank, and the panel shows the distance to the other craft, an arrow towards or away from it, and "split" or "merged" as they happen. The step list covers every bullet of R7 in about an hour; each step sets up its own craft in a fresh place so that any step can be repeated, skipped or started from.

Write `prototypes/REGION-02/TEST-SESSION.md` for the requester, in REGION-01's style: what to install, the one command to start, the keys, what each step shows, what to do in the piloted step (which keys fly the craft, where to go: away from the other craft until the panel says "split", then back until it says "merged"), and what happens at the restarts. Run the whole step list headless in a GameTest (players simulated) and a dedicated-server smoke run with the restart steps. Commit and stop. The candidate is not committed until the session has been run and analysed.

### Milestone 8: analysis, report, candidate

After the requester's session, run `analyze.py` on its directory, keep its `analysis.md` as `prototypes/REGION-02/results/session-<date>-analysis.md`, fix prototype defects that the session exposed if cheap and a short recheck is worth it, and write the report to R9. Commit `REGION-02: candidate C1` with the contract revision, the commands and results, significant decisions and limitations.


## Concrete Steps

All commands run from the worktree root, `/Users/aarush/dev/space-mod/.claude/worktrees/REGION-02-seperate-regions-converge`, with a Java 21 JDK and Python 3.

Build and test the prototype, and check the product is untouched:

    ./gradlew build
    ./gradlew -p prototypes/REGION-02 build runGameTestServer
    python3 -m unittest discover -s prototypes/REGION-02/tools
    git diff main -- core mod prototypes/REGION-01        # expect no output

A successful GameTest run ends with a line like "All N required tests passed" (76 at this candidate: 48 product tests and 28 of the prototype's).

The restart cases (Milestone 6), about half an hour (the script needs the launch description first):

    ./gradlew -p prototypes/REGION-02 writeServerLaunch
    python3 prototypes/REGION-02/tools/restarts.py        # writes prototypes/REGION-02/results/restarts.md

The decision simulator and scenario tables (Milestone 3) run as JUnit tests in `build`; the scenario values are printed by:

    ./gradlew -p prototypes/REGION-02 scenarioTable       # writes prototypes/REGION-02/results/scenarios.md

By hand, on a dedicated server with the prototype (`./gradlew -p prototypes/REGION-02 runServer`) and one client (`runClient`), as an operator in the space dimension:

    /region02 scenario approach
    /region02 regions

Expect two regions with different IDs at slots 100,000 blocks apart; after about three and a half minutes one region holding both craft, and the log line `merge survivor=<id> absorbed=<id> procedure=near|distant states_identical=true seats_same=true`.

The step list without game windows, about ten minutes: `prototypes/REGION-02/tools/session.sh --headless`.

The session (Milestone 7, the requester): `prototypes/REGION-02/tools/session.sh`, then `python3 prototypes/REGION-02/tools/analyze.py <session directory>`.


## Validation and Acceptance

The node is accepted on the report and the candidate's summary (level `review`). Before the candidate, all of the following hold. The root build passes and `core/`, `mod/` and `prototypes/REGION-01/` do not differ from `main`. The prototype's JUnit tests pass, including the decision simulator's expected merges and splits for every R5 scenario. Its GameTests pass, including the product's 48: identity and slot reuse, simulated restarts with seated players, both transfer procedures with states bit-identical and seats kept, every scenario in the game, and the robustness cases (as findings where they do not hold). `results/restarts.md` has a row for every case of R6, each saying which parts of the recovery invariant held. The session has been run, its analysis is in `results/`, and the report answers R9, stating every failure found.


## Idempotence and Recovery

Every build, test and script can be run again. GameTests and `restarts.py` create fresh worlds under `prototypes/REGION-02/run/`, which is not committed (add it to the prototype's `.gitignore`); delete it to start clean. The session writes to a new timestamped directory each time. Nothing here touches the product, the root build or another node's files. If a milestone is interrupted, the Progress list says what is done; rerun its tests before continuing.


## Artifacts and Notes

Expected shape of a transfer log line (Milestone 4), one per transfer:

    transfer id=… kind=merge procedure=distant source=… destination=… craft=2 riders=1 floating=1
      steps=JOURNAL,LOAD,NOTIFY,MOVE,COMMIT,RELEASE server_ms=… states_identical=true seats_same=true
      floating_dr_m=… floating_dv_ms=… exclusive=true

Expected shape of a row of `results/restarts.md` (Milestone 6):

    | near | split | after MOVE | abrupt-flushed | rolled forward | once: yes | states: yes | mapping ≤1 mm: yes | ids: yes | seats: n/a | floating: n/a |


## Interfaces and Dependencies

No new dependencies. Everything is Java 21 on the product's NeoForge setup, plus Python 3 standard library for the tools. The main types in `prototypes/REGION-02/src/main/java/region02/`:

- `math/Decisions`, `math/Scenarios`, `math/DecisionSimulator`: merge and split rules and scenario orbits, free of Minecraft.
- `RegionManager`: the Minecraft side; positions members, decides each tick, hands `Transfer` the frames of either procedure, recentres.
- `Transfer` (`Step`: `JOURNAL`, `LOAD`, `NOTIFY`, `MOVE`, `COMMIT`, `RELEASE`), `Chunks`, `Region`, `Registry`, `Occupants`, `Recovery`.
- `restart/`: `Harness` (halt points and verification, from system properties), `RestartCase`, `Invariant`, `FakePlayers`.
- `session/`, `client/`: the R7 session.

In the replaced `spacemod/craft/CraftEntity.java`: `public static volatile NativePositioner positioner;` (as REGION-01), `public void shiftClientState(Vec3 delta)` (as REGION-01), and `public static volatile SeatListener seatListener;`, called from `setSeat` on the server.
