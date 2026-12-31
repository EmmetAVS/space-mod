# PLAT-07: One tool for in-game test sessions

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It must be maintained in accordance with `PLANS.md` in the repository root.

Roadmap node: **PLAT-07** (`docs/roadmap.md`). The binding contract is `docs/tasks/PLAT-07-reusable-ingame-tests.md` as approved on `main`; where this plan differs from it, the spec wins. This plan restates its version of 2026-12-30 after the requester's review.


## Purpose / Big Picture


Much of this mod can only be judged in the running game: does a craft jump when two regions merge, does the exhaust follow a turning ship. Seven nodes have each written their own program for that: start a server and two games, seat the players, say on screen what to watch, take their notes, record what happened. An eighth, REGION-05, is planned to write one more. Each copy was debugged again on the requester's time, and most recorded too little. In REND-06's last session the requester wrote "my position kind of just jumped for a second there ... it may have been when the regions merged", and nothing recorded could say what moved, or when.

After this work a node writes only its steps. `tools/session/session run REND-06` does the rest and leaves one directory. An agent reads its short summary, asks for "everything around note 2", and sees the merge, its time and what jumped. The same session runs without windows in a few minutes, so an agent can find the session's own mistakes before the requester sits down to it. The windows fit themselves to the screen. The tool knows nothing of this mod: another mod uses it with a configuration of its own.


## Progress


- [x] (2026-12-30) Read the sessions of REGION-04 and REND-06 in full, and the launchers, recorders or guides of REND-05, WORLD-01, ASSY-01 and REGION-02 in part; prototype of the uncertain parts (`prototypes/PLAT-07/`); spec and plan drafted.
- [x] (2026-12-30) Requester's review: every feature of the earlier sessions collected in `prototypes/PLAT-07/FEATURES.md`; windows that fit, use by agents and separation from the mod added; the separation tried in the prototype.
- [x] (2026-12-30) Milestone 1: a session runs without windows, on this mod (`sessions/example`) and on a tiny other one (`tools/session/tests/other-mod`). Much of Milestone 2 (recorder, summary, query) was written with it.
- [x] (2026-12-30) Milestone 2: the recording, its analysis, and the commands for agents. `send`, `--stay`, `--world`, `--profile` and `keep` tried on real runs.
- [x] (2026-12-30) Milestone 3: the windows. **Gate passed:** the requester played `tour` (run `tour-20261230-185223`): everything well, all ratings 5. Two mends since then have not been seen in a window: the "chat messages can't be verified" popup is suppressed, and an open chat is no longer in pictures from set places.
- [x] (2026-12-30) Milestone 4: `sessions/features`, 20 steps, exits 0 without windows on three servers.
- [x] (2026-12-30) Milestone 5: REGION-04's session (568 lines of Java) and REND-06's (220) run without windows, all checks well; REGION-04's step 9 also on `f995435^1`, and `compare`.
- [x] (2026-12-30) Milestone 6: four server and two client faults, three random runs named from the recording, both guides, `CLAUDE.md`, a session written by an agent new to the tool, candidate C1.
- [x] (2026-12-30) The requester's checks, all played; what they showed is mended in C2. Left: acceptance.


**To go on from here** (2026-12-30): C2 is committed; its message has the evidence and limitations. Only the requester's acceptance is left.


## Surprises & Discoveries


- Observation: the game starts without Gradle from a file that a Gradle task writes, server and client alike. Starting and stopping through Gradle was what made the shell scripts of the earlier sessions fragile.
  Evidence: `prototypes/PLAT-07/probe.py`; a server with two simulated players and 1,200 ticks took 20 s in all.
- Observation: on macOS Python's `time.monotonic_ns()` and Java's `System.nanoTime()` read the same clock, so one number given to every program makes one timeline.
  Evidence: 0.1 to 0.6 ms apart in six runs, compared through a wall clock with a resolution of 1 ms.
- Observation: the tool compiled against today's product also runs with an older one. Java looks a class up only when code that uses it runs, so what is missing can be caught where it is used. REGION-04's session needed a second set of sources for this.
  Evidence: with `eb3a20c`, from before regions existed, the regions channel ended with a caught `NoClassDefFoundError` and everything else was recorded. `CraftSetup` waits for the players' regions and needs the same care.
- Observation: recording is cheap. Clock, craft, players and regions in every tick cost 34 µs a tick.
  Evidence: `prototypes/PLAT-07/README.md`, which also has sizes and query times.
- Observation: a tool compiled without the mod can run a session that uses the mod. The two are separate mods in the game, and the tool finds the session's class by its name.
  Evidence: `prototypes/PLAT-07/src/tool/` has no word of `spacemod`; the server logged "PLAT-07 split: universe time 0", which the session read from the mod.
- Observation: the first plan had left out about a dozen things that earlier sessions did, among them faster time, blind comparison, the arrow to the thing to watch, prepared worlds and other mods. REGION-04's session, on which it was based, had needed none of them.
  Evidence: `prototypes/PLAT-07/FEATURES.md`.
- Observation: an agent's sandbox refuses the game's window. The client gets as far as its early loading window and hangs there without an error.
  Evidence: the log of `probe.py --client 45` ends with "Connection Invalid error for service com.apple.hiservices-xpcservice".
- Observation: faults of earlier sessions that this tool must not repeat are listed under Context and Orientation, "What the earlier sessions learned".
  Evidence: the scripts and code of REGION-04's, REND-05's and WORLD-01's sessions, and REND-06's ExecPlan.


- Observation: the first headless run of the example failed its check "the craft came closer", and `query --around` showed why without a look at the code: `server.clock` stood still and `server.ticks` said frozen throughout the step. The setup's freeze outlived the setup.
  Evidence: run `example-20261230-181033`; the runner now ends the setup's freeze when the step begins.
- Observation: anything of the game that is started without a working directory of its own leaves `logs/` and `config/` in the repository. The launcher gives every program one.

- Observation: the proxy printed a traceback when a server was killed while its control connection was open. Seen only in the requester's run.
  Evidence: `ConnectionResetError` in the terminal of the tour; both sides now accept it, with a regression test.
- Observation: `fast` did nothing when called in `begin`, because time still stands still there. `features` found it: 55.0 s instead of less than 38. The request now waits until the step runs.
- Observation: with `spawn-animals=false` Minecraft also discards every animal that exists, one tick after it is summoned. The guide says so.
- Observation: a craft pair 110 m apart begins in one region; 150 m begins in two.

- Observation: in REND-06's played run (`REND-06-20261230-205301`) the summary listed 641 jumps, most of them the two fast passes: a frame shown 5 ms early or late is 1.5 m at 300 m/s. A picture's thing may now be up to 20 ms ahead or behind along its way; to the side the limit is as before. The same run gives 84.
- Observation: `REGION-04 --step 7 --last 9 --delay 100` in two windows (`REGION-04-20261230-210647`): all checks well, both games back 8 and 12 s after the kill without a click, 100 ms each way in force throughout, about 510 frames a second at 12 chunks (on battery). Nobody marked or noted anything in either run, so matching marks and notes by a new agent is still untried.

- Observation: the pictures of `tour --unattended` (`tour-20261230-211442`, all well) showed two faults of the tool that nobody had mentioned: the mod's own display covered the left of the panel for a seated player, and a picture from the player's own eyes showed the inside of their head. The panel is now drawn above other displays and narrower in a narrow window, and the player is left out of such a picture. `tour --step 5 --last 5 --unattended` is to show both.

- Observation: a frame in which nothing at all is drawn has no row, and the analysis took no notice of it. In `REND-06-20261230-212531` that hid 29 blinks in PlayerA's window, which the requester had marked. The gap in the frames' numbers now gives them away.
- Observation: with `spawn-animals` on, wild pigs came 100 blocks away, and `features` once took one for its own. The step now looks only near its own place.

## Decision Log


- Decision: steps are Java classes compiled with the tool, not a script language or data files.
  Rationale: every existing session needs the mod's classes in its steps (craft entities, regions, inventories). A language of our own would need an extension for each.
  Date/Author: 2026-12-30 / planner.
- Decision: the tool is a mod of its own in its own Gradle build in `tools/session/`. The add-on and the sessions are a second mod, in `sessions/`. The build compiles the product's sources unchanged, as REGION-04's session did.
  Rationale: the product and the root build stay untouched, nothing can slip into the mod jar, and the tool cannot come to depend on this mod, because it is compiled without it.
  Date/Author: 2026-12-30 / planner, on the requester's request.
- Decision: the separation is a directory, a configuration file and an interface that the add-on implements. No library is published and no other loader or game version is supported.
  Rationale: a copy of `tools/session/` is enough for another mod. More would be work for users who do not exist yet.
  Date/Author: 2026-12-30 / planner.
- Decision: every feature that an earlier session used is included, and those of later nodes that are cheap now or would change the design later. The rest is listed in `FEATURES.md` with the reason.
  Rationale: the requester does not want the tool developed again.
  Date/Author: 2026-12-30 / planner.
- Decision: the launcher is Python, starts the game itself, and uses Gradle only to build.
  Rationale: it gets real exit codes, can stop exactly what it started, and can run several servers at once. The harness is Python already.
  Date/Author: 2026-12-30 / planner.
- Decision: clients always connect through the delay proxy, also with no delay.
  Rationale: a step can then change the delay at any time, traffic is always recorded, and there is one path to test instead of two.
  Date/Author: 2026-12-30 / planner.
- Decision: CSV for channels, JSON lines for events, no database and no compression.
  Rationale: a model or a person can read them with anything. A long session is tens of megabytes, which Python searches in a second.
  Date/Author: 2026-12-30 / planner.
- Decision: the rendering session of the proof is REND-06's, run on REND-06's branch with `--product`.
  Rationale: it is the one rendering session still in use, and its open question ("what jumped?") is what this tool is for. REND-05's belongs to a finished prototype with a renderer of its own. On `main`, craft in other regions are not drawn, so most of the steps would show nothing there.
  Date/Author: 2026-12-30 / planner.
- Decision: region changes are events of the tool, worked out by comparing one tick with the last.
  Rationale: the product logs them only at debug level and may not be changed. They are the first thing to look for near a mark.
  Date/Author: 2026-12-30 / planner.
- Decision: faults for the proof are patches to a copy of the product, picked at random, of which the recording holds only the hash.
  Rationale: the product stays unchanged, and whoever analyses the run cannot be led by knowing the answer.
  Date/Author: 2026-12-30 / planner.
- Decision: what a person does is asked for through one interface, `Hands`, with one implementation for simulated players and one that acts in a real client.
  Rationale: a session is then written once for headless, unattended and played runs. What only a real client can do is recorded as not done.
  Date/Author: 2026-12-30 / planner.
- Decision: recommend the `advanced` tier for the implementer (`--tier advanced`); the roadmap says `standard`.
  Rationale: the scope has grown much beyond the roadmap's row, and it spans a launcher, networking, client code that the agent cannot run, and an interface that others will write against.
  Date/Author: 2026-12-30 / planner.


- Decision: Every row of one server tick has the same `t`.
  Rationale: positions from several channels can then be set against each other exactly, which `lag` needs.
  Date: 2026-12-30.
- Decision: A blind group's names are left out of the launcher's output too, not only of the panel.
  Rationale: whoever plays also sees the terminal.
  Date: 2026-12-30.
- Decision: The three ways to fail of the spec's criterion 3 are a session on the tiny mod (`broken`), run by `test_game.py`.
  Rationale: they are the tool's behaviour, and `features` must exit 0.
  Date: 2026-12-30.

- Decision: the recording's time runs on during a pause. The requester asked whether it is meant to.
  Rationale: one timeline for launcher, server, clients and logs; a pause is itself recorded. The guide says so.
  Date: 2026-12-30.
- Decision: a mark's surroundings in a run with `--jobs` hold only what its own server did, and a rider's jump is not listed beside that of what they sit in.
  Rationale: both only hid what mattered.
  Date: 2026-12-30.

## Outcomes & Retrospective


(2026-12-30) Planning only. What an agent can run was tried in the prototype. The part in the game's windows was not and cannot be here, so Milestone 3 ends with a run by the requester before anything is built on it.


(2026-12-30) The faults of the proof. Three runs of REGION-04 steps 1 to 8 with `--patch sessions/faults/server`, analysed with `summary.md` and `query` before the hashes were compared. The analyst had written the patches, so knew which faults were possible, though not which was in a run; the requester's check with a client fault and a new agent has no such help.

- `REGION-04-20261230-191647`: "when the region is recentred in step 6 at t 28.045, item-12 lands 0.6 m too far along +X; the craft is exact". Shown by the summary's jumps (70.36 m for the item, 70.00 for the craft) and `query ... server.entities` beside `server.craft` at that time.
- `REGION-04-20261230-191650`: the same with item-10 at t 29.727.
- `REGION-04-20261230-191653`: "after the kill, PlayerA is 0.7 m along +X from where they stood, step 8 from t 48.22; the craft are where they were". Shown by the detail of the check "A is where they left" and `server.players` before and after.

The other two faults were not drawn by lot. In runs where the patch was named, the summary shows the split's lost speed as an `orbit` event of 0.0500 m/s, and `query ... server.craft --columns fuel --stats` shows the 5 kg that a merge takes.

(2026-12-30) Criterion 7. A new agent, started with the requester's consent, wrote `sessions/trial` (six steps for the four checks) from the two guides, the example and the template. It ran headless with exit 0 (`trial-20261230-193105`; again as `trial-20261230-193654` after the mends) and is removed again. It never needed the tool's sources. Added to the guides after its report: types and order of `Space.state` and `orbit`, how to stop a craft (with code), what `pair` measures, signatures, getting up by `sneak`, how thrown items fly, what `move` does, what a kill without `save-all flush` loses, a recipe for frame time, that `notDone` does not change the exit status, places over a restart. Mended in the tool: the summary's headline counts what was not done, `pickup` events, a disconnect is written once, and a `region` event says whether the members moved or only the anchor changed. The last also showed that a recentring which gives the same anchor had written no event; now it does.

Left as it is: a simulated player who chases something with `move` called again and again is listed with many small jumps, and `query --step` takes one step, not a range.

(2026-12-30) The requester's checks on C1. They played REND-06 with a random picture fault (`REND-06-20261230-205301`), and a new agent with only the guides and the recording named it: "a window draws PlayerA's craft 1.5 m too high for 0.50 s, then drops it back, just after the viewer's own frame of reference changes", with window, step and time of 17 cases. `patch_sha256` is that of `shifted-after-move.patch`, which does just that. The requester had no complaint about either played run. Left: `tour --unattended`, and marks and notes matched by a new agent, since nobody marked anything; for that REND-06 step 6 is played once more with one mark and one note.

(2026-12-30) Marks and notes. REND-06 step 6 was played again with a random picture fault (`REND-06-20261230-212531`, 13 marks and 9 notes). A new agent named it from the recording, "the other craft drops out for a single frame, once every 400 rendered frames", which is `missing-frame.patch`, and matched every mark and note to a blink. It put them down to PlayerB's window, because the tool did not show those of PlayerA's while PlayerA floated; it does now (see Surprises). `tour --step 5 --last 5 --unattended` (`tour-20261230-212435`) shows the panel clear of the mod's display and the cabin from the player's own eyes.

For REND-06, from the same analysis and not judged here: while PlayerA floated, their window shifted by about 0.36 m against their own craft at the merge and 0.40 m back at the split. It may be the lag of drawing at speed that REGION-04 describes, and was seen with the fault patch in place.

## Context and Orientation


The repository holds a Minecraft mod for NeoForge 1.21.1 (a mod loader). `core/` is orbital mathematics without Minecraft. `mod/` is the mod, called the product here. Minecraft runs as a server, which decides what happens in steps of 1/20 s called ticks, and one client per player, which draws. "Dimension" is Minecraft's word for a separate world; the mod's space is `spacemod:space`.

The parts of the mod a session meets: a craft is `mod/src/main/java/spacemod/craft/CraftEntity.java`, an entity (a thing in the world) with a pose and four seats. Its lasting record is `universe/CraftRecord.java`, found through `universe/Universe.java`, with its orbit (`coast/CoastingOrbit.java`: `stateAt(micros)` gives position and velocity around a body in metres). `clock/WorldClock.java` is the universe time in microseconds. A region (`region/Region.java`, `region/RegionManager.java`) is a patch of the space dimension in which craft and players near each other are kept; regions merge, split and are recentred, and everything in them is then put elsewhere, which nobody should notice. The commands `/spacemod craft spawn|seat|unseat|orbit|spin|stop|set|remove|list|record`, `/spacemod region list` and `/spacemod structure list` drive and report all this.

**What to build from.** `prototypes/REGION-04/session/` is the best of the seven and the starting point: `Session.java` (the phases of a step, the kill and the return), `Messages.java` (messages between server and clients), `FakeClient.java` (a player that the server plays itself through an in-memory connection), `client/SessionClient.java` (panel, keys, windows side by side, joining again), `client/FrameRecorder.java`, and `analyze.py` (things drawn off their course, things that appeared or vanished, frame rates). `prototypes/REGION-02/tools/delayproxy.py` is the delay proxy, with a control port. `prototypes/ASSY-01/tools/session.py` starts the server without Gradle and restarts it. `prototypes/PLAT-07/build.gradle.kts` has the build with a second product, the tool as a mod of its own, and the task `writeLaunch`. For single features: `prototypes/REND-05/.../client/SessionHud.java` (arrow, view that follows, names of keys), `prototypes/WORLD-01/.../client/Pictures.java` (pictures from set directions) and `tools/headless.py` (a kept world, several servers), `prototypes/ASSY-01/.../session/Session.java` (a step as a sequence), `census/` (counting) and `tools/fetch_mods.py`, `prototypes/REGION-02/tools/analyze.py` (`fit_delay`, for `lag`), and `prototypes/REND-05/tools/session.sh` (operators). Copy and generalise; do not edit any of them.

**What the earlier sessions learned.** Keep each of these:

- `options.txt` needs a line `version:3955`, or the game silently loads none of it. Needed options: `onboardAccessibility:false`, `skipMultiplayerWarning:true`, `tutorialStep:none`, `pauseOnLostFocus:false`, `joinedFirstServer:true`, `enableVsync:false`.
- `server.properties` needs `online-mode=false`, `server-ip=127.0.0.1`, `allow-flight=true`, `gamemode=creative`, `spawn-protection=0`, `max-tick-time=-1`, `level-type=minecraft\:flat`, `generate-structures=false`, `spawn-monsters=false`.
- The files of arguments that Gradle writes for a run are rewritten by the next Gradle run: copy them, as `writeLaunch` does.
- A craft can be sat in only when its chunk is loaded on the server: wait for its entity, up to 30 s.
- Set a step up with time frozen (`server.tickRateManager().setFrozen(true)`) and let it go when the step begins, or craft drift apart before the player can look.
- The session's work in a tick comes after the product's: `ServerTickEvent.Post` with `EventPriority.LOWEST`.
- A simulated player has no channel for the tool's messages: ask `player.connection.hasChannel(type)` before sending. It must also call `player.doTick()`, or it picks nothing up.
- After a kill, a client shows a disconnect or title screen. Wait 100 client ticks there and connect again, also when the first attempt fails.
- A player who faces along a craft's nose looks along native +Z. Astronomical (X, Y, Z) is native (X, Z, −Y), so a craft that should be in view goes to astronomical −Y. REND-06's first session had it behind the viewer.
- A player who is sent away by the server before a kill is saved; one who is connected at the kill is as the last save left them.
- On battery the frame times mean nothing: warn, and keep the Mac awake with `caffeinate -di -w <pid>`.

An agent session cannot open a window and cannot reach the network. Never say that something looks right; only the requester can see it.


## Plan of Work


**Milestone 1: a session runs without windows.** Create the two sides:

    tools/session/                       the tool; the word "spacemod" does not occur in it
        session                          the command (Python, executable, standard library only)
        launcher.py  recording.py  delayproxy.py
        build.gradle.kts  settings.gradle.kts  gradle.properties
        src/main/java/session/...        what sessions use, on the server
        src/main/java/session/client/... panel, keys, windows, frame recorder
        tests/                           Python tests, and other-mod/ with its own project.json
        README.md
    sessions/                            the project side
        project.json                     mod ID, source and resource directories, access transformer, values
                                         for the mod's metadata, version catalog, add-on class
        addon/src/                       this mod's channels, events, names and setups
        example/  features/  tour/  REGION-04/  REND-06/     each: session.json, src/
        faults/                          the patches of the proof
        README.md
        runs/  work/                     ignored by git

`build.gradle.kts` reads `project.json`. It has these source sets: the tool, compiled without the product; the product of this worktree, for compiling; the product to run, which is the same or the one in `-Pproduct`; and the project side (add-on and one session), compiled against all of it. In the game the tool, the project side and the product are three mods. The launcher finds `project.json` in `sessions/` of the repository it stands in, or where `--project` says. The build directory depends on session and product, and builds are done one at a time under a file lock, so that two runs do not disturb each other. The Gradle environment for a sandbox (a copy of `~/.gradle` where it cannot be written, IPv4, the temporary directory) follows `run_environment` in `tools/harness/full_run.py`; write it again in the launcher, as the tool may not depend on the harness.

The launcher makes the run's directory, gives every program the timeline's zero as `-Dsession.base=<time.monotonic_ns()>`, asks the system for free ports, starts each program in its own process group and watches them. It learns what the server wants from `events.jsonl`: before the server ends on purpose it writes an event `restart` with how, and with the system properties for the next start. A step that lets the product kill the server at a point of its own (`-Dspacemod.region.haltAt=merge:moving`) says so first with a restart that sets the property, and then with `expectDeath()`. Any other end before the event `session-end` is a failure. All programs are stopped in one `finally`, also on SIGINT and SIGTERM: first SIGTERM to the group, after 10 s SIGKILL.

The server side is one class, `Runner`, with the phases of REGION-04's `Session` (set up, settle, run, rate, restart, done), and `Stage`, which is all that a step sees. The setup of craft goes into the add-on as `CraftSetup`. Kept values and the next step's number go into a properties file in the run's directory before a restart. Simulated players are REGION-04's `FakeClient`, written against `Hands` and replaceable by a class of the session's. The option `--press step:attempt:tick:key` presses the session's keys in a headless run.

Write `sessions/example/`: four steps of a few seconds, which are also the guide's example. Two craft approach; the server is stopped and goes on; a block is placed, the server is killed after a save and the block and a kept value are checked; a step with a note and a picture. Write `tests/other-mod/`: a mod with one item, its `project.json` without an add-on, and a session in which a player holds the item. Proof: both run, and `grep -ri spacemod tools/session` finds nothing.

**Milestone 2: the recording, and the commands for agents.** On the server a `Recorder` writes the channels chosen by the session. The tool's are `server.ticks`, `server.players` and `server.entities`; the add-on's are `server.clock`, `server.craft` and `server.regions`. Each runs inside a `try` that catches `LinkageError`, notes the channel as missing in this product and drops it. The add-on compares each tick's regions, anchors and members with the last tick's and writes the differences as events. Writers are flushed every second, at each step's end and before an intended kill. Refused movement comes from the server's log ("moved wrongly", "moved too quickly"), read by a log appender, so that it becomes an event with its time.

`run.json` is the description: commit, changes, product, patch hash, machine, options, steps, and for each channel its columns with units. The server and client write their channels' part of it as they open them (one small JSON file each, merged by the launcher). Every program also writes its wall clock beside its monotonic one at its start; the launcher warns in the summary if they disagree by more than 20 ms.

`recording.py` has the query, the summary, the comparison and the lag. Take "off its course" (the median of the last 8 velocities foretells the next place, more than 0.5 m away is a jump), "appeared or vanished" and the frame rates from REGION-04's `analyze.py`. When every thing in a frame jumps by the same amount, say that the viewer jumped, not each thing. A note comes later than what it is about: REND-06's requester typed four about one jump over 20 s. So a note is listed with the events from 10 s before its chat was opened until it was sent, a mark with those within 3 s.

`session new` copies a template that runs as it is. `session check` runs only the compiler and starts the session's class in a plain JVM far enough to list its steps; if a class needs the game for that, it says so and stops at compiling. Errors of a running step name the step, the first line of the stack trace that is in the session's code, and the answer of a refused command. `session send` talks to the server through a socket on 127.0.0.1 whose port and random key stand in the run's directory; it takes one line, a server command or a key, and gives the answer back. `run --stay` waits after the last step for `session send <run> stop`.

Proof: unit tests on small recordings written by the tests; a headless run of the example whose summary and queries are read and found right; and `session send` during a run with `--stay`.

**Milestone 3: the windows.** Bring over the panel, keys and joining again. On its first tick a client finds the monitor its window is on, by the window's position (`glfwGetWindowMonitor` answers only for full screen), asks GLFW for its usable area, and places itself by its number among the windows (from `-Dsession.window=1/2`). Work the places out in one function without Minecraft that is tested with several displays, among them a notebook's 1512 × 982 and a wide 3440 × 1440: one window takes the whole area, two take half the width each at three quarters of that in height or the whole area if lower, three and four a grid. Take the title bar's height from `glfwGetWindowFrameSize`, not as a constant. Do it once, so that the requester can move a window, and not in full screen.

Add: the zoom; `point` (arrow, distance, sparks) and `follow`; `{throttle_up}` in a text shown as the bound key; the rating's own question and time; operators and the command `/session`; `t` on the panel; the time at which the chat was opened (`ScreenEvent.Opening` with a `ChatScreen`). Pictures are taken with `Screenshot.takeScreenshot` on the render thread and written by another one, on request, at marks in every window, and in rounds of set places and directions with the panel hidden (a camera entity through `Minecraft.setCameraEntity`). For the seconds before a mark, keep the last ones at quarter size in memory, at a few a second, only if the session asks.

The frame recorder has the channels `<player>.frames`, `<player>.drawn` and `<player>.input`, and the client's events: entities that join and leave, `EntityMountEvent`, dimension, screens, `PlaySoundEvent`, disconnects. The tool asks the add-on where a thing is drawn and what a view is relative to; without an add-on it is the entity's own place at the frame's partial tick. Own client values come from the class that `session.json` names under `client`, loaded only on a client. Write how long recording took into each row of `frames`. Bring over the proxy, with random ports and its log as the channel `network`. For traffic by kind of message, put a handler into the connection's pipeline on the server; it is off by default.

Without a window, check what can be: a `data` run of the build (NeoForge's data generation, which loads mods with their client classes and opens no window; WORLD-01's `audit` run did this) shows whether the client classes load and register. Then write `sessions/tour/`, five minutes that show everything of the spec's R4 and the pictures of R5 once, commit, and stop: ask the requester to run `tools/session/session run tour`. Go on when they have seen all of it and the recording shows it. If something fails, fix it and ask for only the steps concerned (`--step`). Do not build the long sessions on an unproven client.

**Milestone 4: the other features that need no window.** Sequences (`Step.sequence`), variants and blind groups, faster time (`requestGameToSprint`, ended before a marked stretch begins), a player who leaves and comes back, `Hands` in a real client and `--unattended`, counting, kept worlds and `--world`, other mods with their SHA-256, `--jobs`, `--profile` (`-XX:StartFlightRecording`), `session keep`. A kept world is known by a hash of the code that makes it and lives in `sessions/work/worlds/`. `--jobs` starts one run for each share, keeps steps together that go on from each other, and joins the recordings: each share is a directory in the run's, and the steps' numbers stay the session's.

Write `sessions/features/`, which uses each of these headless and checks it by itself. For the test with a second mod, install the one from `tests/other-mod/`, so that nothing is downloaded. The network is not reachable in an agent's sandbox; test the download with a server on 127.0.0.1. `--unattended` can only be seen by the requester: it goes with the final checks.

**Milestone 5: the two sessions.** `sessions/REGION-04/` holds the ten steps of `prototypes/REGION-04/session/.../Steps.java`, their checks, and the values that only they need. `regionsSeen()` becomes a question to the add-on's region events. The baseline part goes: it is `run REGION-04 --step 9 --product f995435^1` followed by `compare`. `sessions/REND-06/` holds the six steps, `watch` texts and orbits of `Session.java` on `node/REND-06-distant-fast-craft-rendering` (read it with `git show`), with the 25 s halt of step 3 as a use of `Stage`. Its own value, once a frame in the client: for each craft REND-06 draws from its state, where it is drawn, whether it is hidden, and its apparent length in pixels. That branch keeps the list in the package-private `ClientCraftViews.plan()`. Read it by reflection, as `main` does not have the class, and let the value be missing there. Add a comment that REND-06 can replace the reflection once it is merged.

Proof: both run headless and exit 0, REND-06's with `--product node/REND-06-distant-fast-craft-rendering`; REGION-04's also with `--product f995435^1 --step 9`.

If either session needs code that is not a step, a check or a value, the tool or the add-on lacks something: add it there. `wc -l` of both directories goes into the candidate's message beside the 2,195 lines of REGION-04's.

**Milestone 6: proof, guides, candidate.** `--patch` copies the product to the run's work directory and applies the patch there with `patch -p1`. Write the patches in `sessions/faults/server/` (at least three, for example: a recentring puts loose items 0.6 m off; a split loses 0.05 m/s of a craft's velocity; a restart loses the last block placed) and `sessions/faults/client/` (at least two, against REND-06's branch, for example: a craft is drawn one tick late after its region changes; one frame in 400 leaves a craft out). Each must break only what it says. Check first that each patch compiles and that the session's own automatic checks do not name it outright.

Then three headless runs with `--patch sessions/faults/server`, each analysed with the summary and the query alone before its hash is compared (`shasum -a 256`). Write down for each what was said and which commands showed it. If a fault cannot be found, the recording or the summary lacks something: improve them for every session, not for this fault.

Write `tools/session/README.md` (writing, running, analysing, the format, every method of `Stage`, use for another mod) and `sessions/README.md` (the add-on). Put a list of short recipes first: an agent copies more than it reads. Then have an agent that has not seen this work write a session, as the spec's criterion 7 asks. If this session may not start one, ask the requester to start `claude` in this worktree with this text:

    Read tools/session/README.md and sessions/README.md and nothing else of tools/ or prototypes/. Write a
    session "trial" for these checks and run it headless until it exits 0: (1) two craft 100 m apart close at
    1 m/s and stop 20 m apart; (2) a player gets up, throws an item and picks it up again; (3) a block placed
    beside a craft is still there after the server is killed; (4) the frame time at render distance 8 and 24.
    Say what you had to guess or look up elsewhere.

Mend the guide where it had to guess, and remove `sessions/trial`. Add to `CLAUDE.md` under "Build and verification", replacing nothing:

    - Checks in the running game: write a session in `sessions/` for
      `tools/session/` (its README is the guide) with only your steps and
      values. Do not write a launcher, simulated players, an overlay or a
      recorder of your own. Run it with `--headless` before asking the
      requester to play it, and start the analysis from the run's
      `summary.md`. Acceptance suites do not use this tool.

Commit `PLAT-07: candidate C1` with the evidence and the requester's exact commands.


## Concrete Steps


Run everything from the worktree's root. If the launcher has not set them, once per shell:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export GRADLE_USER_HOME="$PWD/.gradle-home"
    export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true -Djava.io.tmpdir=$TMPDIR -Djna.tmpdir=$TMPDIR"

`.gradle-home/` is ignored by git and was filled in planning. If it is missing: `mkdir -p .gradle-home && cp -cR ~/.gradle/caches ~/.gradle/wrapper .gradle-home/`.

After Milestone 1:

    tools/session/session run example --headless ; echo $?                  # 0
    tools/session/session run example --headless --press 1:1:20:mark,1:1:30:pause,1:1:40:repeat,2:1:10:skip
    tools/session/session run example --headless --step 3                   # begins at the step that kills
    grep -ril spacemod tools/session                                        # nothing

From Milestone 2 on:

    python3 -m unittest discover -s tools/session/tests
    tools/session/session query sessions/runs/<run>
    tools/session/session query sessions/runs/<run> server.craft --around "mark 1" --within 1 --columns t,id,x,vx
    tools/session/session query sessions/runs/<run> --around "note 1"
    tools/session/session send sessions/runs/<run> "spacemod craft list"    # during a run with --stay

From Milestone 5 on; the first four can run at the same time:

    tools/session/session run features --headless --jobs 3
    tools/session/session run REGION-04 --headless --rate 60 --jobs 3
    tools/session/session run REND-06 --headless --rate 100 --product node/REND-06-distant-fast-craft-rendering
    tools/session/session run REGION-04 --headless --step 9 --product f995435^1
    tools/session/session compare sessions/runs/<run> sessions/runs/<run>

Before the candidate:

    ./gradlew build --offline --no-daemon
    git diff --stat main -- core mod settings.gradle.kts prototypes ':!prototypes/PLAT-07'    # empty
    unzip -l mod/build/libs/*.jar | grep -c ' session/'                                       # 0

The requester's commands, in a normal terminal:

    tools/session/session run tour
    tools/session/session run REND-06 --product node/REND-06-distant-fast-craft-rendering --patch sessions/faults/client
    tools/session/session run REGION-04 --step 7 --last 9 --delay 100
    tools/session/session run tour --unattended

A summary begins like this (figures invented):

    # REND-06, 2027-01-04 15:02, 9 min 12 s, complete
    Commit 1a2b3c4, product node/REND-06-... (d7b60b2) with a patch (sha256 8f0c...)
    FAILED step 6: PlayerA stayed beside the craft (1.9 m off)

    ## Marks and notes
    - note 1, step 6, t 431.20 (chat opened 426.85), PlayerA: "my position kind of just jumped"
      - t 421.65 region 3f9a: merged into 77c1 (craft B, 1 player)
      - t 421.68 PlayerA's window: everything jumped by 1.93 m, so the viewer did


## Validation and Acceptance


The spec's "Acceptance criteria" are the definition. In short: the Python tests pass; `example`, `features`, REGION-04 and REND-06 run headless with exit status 0, and so does the session on the tiny other mod; a failing check, a throwing step and a dying server each give 1 and leave nothing running; three random server faults are named from the recording alone; an agent new to the tool writes a working session from the guides; the build passes and the product is untouched. To test for programs left running, let the tests start a stand-in for the game that writes its process number, and see that it is gone. Then the requester sees the windows fit and plays REND-06's session with a random picture fault, and an agent that has only the recording and the guide names it.

Write in the candidate's message what no test covered: everything drawn in a window was seen only in the requester's runs.


## Idempotence and Recovery


Every run makes a new directory and a new world and touches nothing else outside `sessions/work` and the tool's `build`, which can be deleted at any time; kept worlds are then made again. A run that was broken off is repeated with `--step N`. Runs are kept until someone deletes them; the guide says that they can be. Nothing in the repository depends on them. A patch is applied only to a copy.

The server writes its tick number to a small file every second, also while a step waits or time is frozen. If that number stands still for two minutes in a headless run, or a step takes more than twice its longest time and a minute, the launcher ends the run and keeps the server's thread dump (`SIGQUIT` before `SIGTERM`) in its log.


## Artifacts and Notes


`prototypes/PLAT-07/README.md` has the measurements of planning. A headless minute of game time costs 20 s with its start and stop, so REGION-04's 12 minutes at three times the speed are about 4 to 5 minutes, and less with `--jobs`. Run it beside other work, not in front of it.


## Interfaces and Dependencies


Java 21, Python 3.10 or later with its standard library, the Gradle wrapper, ModDevGradle and NeoForge at the versions in `gradle/libs.versions.toml`. No others.

In `tools/session/src/main/java/session/`:

    public abstract class Session {
        public abstract List<Step> steps();
        public void record(Recording r) {}        // channels, how often, own values
        public void makeWorld(Stage s) {}         // if session.json asks for a kept world
    }

    public abstract class Step {
        protected Step(String title, int seconds, String watch);
        protected Setup setup();                  // default: none
        protected boolean continues();            // goes on from the step before
        protected void begin(Stage s);            // time still stands
        protected void tick(Stage s, int t);      // each tick that passes, from 0
        protected void act(Stage s, int t);       // headless and unattended: what a person would do
        protected int ticksLeft(int t);           // default: seconds * 20 - t
        protected void end(Stage s);              // the checks
        protected Rating rating();                // OPTIONAL (8 s), NONE, or a question with its time
        static Step sequence(String title, Act... acts);   // say, pause, run, until(condition, seconds, otherwise)
        static List<Step> variants(boolean blind, Step... steps);
    }

    public interface Setup { boolean ready(Stage s, int t); }    // called each tick until true

    public final class Stage {
        MinecraftServer server();  ServerLevel level(String id);  ServerPlayer player(String name);
        String command(String line);              // throws if the command refuses
        Hands hands(String player);               // look, key, use, attack, drop, sneak, move
        void text(String now);                    // shown below the step's watch text; {name} is a bound key
        void point(String player, Target at);  void follow(String player, Target at);
        void check(String what, boolean fine, String detail);
        void event(String kind, String detail);  void mark(String why);
        void picture(String label);  void pictures(String label, List<View> views);
        void delay(int ms, int jitter);  void view(int distance, boolean uncapped);  void freeze(boolean on);
        void fast(int ticks);                     // as fast as the server can
        Count count(String level, BoundingBox box);        // blocks, items, contents; equal, or a list of differences
        void leave(String player, int ticks);     // disconnects them; they come back by themselves
        void keep(String key, String value);  String kept(String key);
        void restart(Restart how, Map<String, String> properties);   // STOP or KILL; the next step goes on after it
        void expectDeath();                       // the product ends the server itself
        boolean simulated(String player);
    }

    public final class Recording {
        Recording ticks(int every);  Recording players(int every);  Recording entities(int every, Predicate<Entity> which);
        Recording frames(int every);  Recording drawn(int every);  Recording input(boolean on);
        Recording messages(boolean on);  Recording picturesBeforeMarks(double seconds, int perSecond);
        Recording channel(String name, int every);         // one of the add-on's
        Recording value(String channel, int everyTicks, List<Column> columns, BiConsumer<Stage, Row> write);
    }
    public record Column(String name, String unit) {}

    public interface AddOn {                      // all optional
        void channels(Recording r);  void events(Stage s);          // called each tick
        String name(Entity e);                    // "craft B", or null for the tool's own name
    }
    public interface ClientAddOn { Vec3 drawn(Entity e, float partialTick);  Entity viewpoint(LocalPlayer p); }

In `sessions/addon/src/`: `SpaceMod implements AddOn`, `SpaceModClient implements ClientAddOn`, and

    CraftSetup.perPlayer().orbit("PlayerA", "earth circular 400").orbit("PlayerB", "earth state ...").yaw("PlayerA", 180)
    CraftSetup.craft(s, "PlayerA")                // their CraftEntity, or null

By default a session records ticks, players and the add-on's channels in every tick, and the frames, drawn places and input in every frame. In `session.client`, `ClientValues` has the same `value` method per frame, for the class named under `client` in `session.json`, a method `time(name, code)`, and one that gets the finished picture every so many frames:

    {"title": "Distant and fast craft", "session": "rend06.Rend06", "client": "rend06.Drawn",
     "players": ["PlayerA", "PlayerB"], "simulated": [], "world": "flat", "mods": [],
     "options": {"key_key.spacemod.yaw_left": "key.keyboard.left"}}

The recording:

    summary.md  run.json  events.jsonl
    server.ticks.csv  server.players.csv  server.clock.csv  server.craft.csv  server.regions.csv  ...
    PlayerA.frames.csv  PlayerA.drawn.csv  PlayerA.input.csv  ...  network.csv
    pictures/<t>-<player>-<step>-<label>.png
    logs/  world and game directories under sessions/work/<run>/

An event: `{"t": 431.2, "step": 6, "attempt": 1, "kind": "note", "who": "PlayerA", "text": "...", "opened": 426.85}`. Kinds: `step-begin`, `step-end` (with outcome, checks, ratings), `check`, `mark`, `note`, `rating`, `key`, `not-done`, `entity`, `seat`, `dimension`, `screen`, `sound`, `refused-movement`, `disconnect`, `picture`, `delay`, `restart`, `error`, `session-end`, the add-on's (`region`), and a session's own.

The names and signatures may change during the work; the guide describes what there is in the end.


---

Plan note (2026-12-30): first version.
Plan note (2026-12-30): after the requester's review: windows that fit the screen, the features of all earlier sessions, commands for agents, and the tool separated from this mod. Milestones, layout and interfaces changed accordingly; the spec was revised with them.
