# PLAT-07: One tool for in-game test sessions

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It must be maintained in accordance with `PLANS.md` in the repository root.

Roadmap node: **PLAT-07** (`docs/roadmap.md`). The binding contract is `docs/tasks/PLAT-07-reusable-ingame-tests.md` as approved on `main`; where this plan differs from it, the spec wins. This plan restates its version of 2026-12-30.


## Purpose / Big Picture


Much of this mod can only be judged in the running game: does a craft jump when two regions merge, does the exhaust follow a turning ship. Seven nodes have each written their own program for that: start a server and two games, seat the players, say on screen what to watch, take their notes, record what happened. An eighth, REGION-05, is planned to write one more. Each copy was debugged again on the requester's time, and most recorded too little. In REND-06's last session the requester wrote "my position kind of just jumped for a second there ... it may have been when the regions merged", and nothing recorded could say what moved, or when.

After this work a node writes only its steps. `tools/session/session run REND-06` does the rest and leaves one directory. An agent reads its short summary, asks for "everything around note 2", and sees the merge, its time and what jumped. The same session runs without windows in a few minutes, so an agent can find the session's own mistakes before the requester sits down to it.


## Progress


- [x] (2026-12-30) Read the sessions of REGION-04 and REND-06 in full, and the launchers, recorders or guides of REND-05, WORLD-01, ASSY-01 and REGION-02 in part; prototype of the uncertain parts (`prototypes/PLAT-07/`); spec and plan drafted.
- [ ] Milestone 1: a session runs without windows, restarts included.
- [ ] Milestone 2: the recording, its summary and its query.
- [ ] Milestone 3: the windows. **Gate:** the requester's three-minute run of the example session.
- [ ] Milestone 4: REGION-04's and REND-06's sessions on the tool.
- [ ] Milestone 5: the faults, the guide, candidate.


## Surprises & Discoveries


- Observation: the game starts without Gradle from a file that a Gradle task writes, server and client alike. Starting and stopping through Gradle was what made the shell scripts of the earlier sessions fragile.
  Evidence: `prototypes/PLAT-07/probe.py`; a server with two simulated players and 1,200 ticks took 20 s in all.
- Observation: on macOS Python's `time.monotonic_ns()` and Java's `System.nanoTime()` read the same clock, so one number given to every program makes one timeline.
  Evidence: 0.1 to 0.6 ms apart in six runs, compared through a wall clock with a resolution of 1 ms.
- Observation: the tool compiled against today's product also runs with an older one. Java looks a class up only when code that uses it runs, so what is missing can be caught where it is used. REGION-04's session needed a second set of sources for this.
  Evidence: with `eb3a20c`, from before regions existed, the regions channel ended with a caught `NoClassDefFoundError` and everything else was recorded. `CraftSetup` waits for the players' regions and needs the same care.
- Observation: recording is cheap. Clock, craft, players and regions in every tick cost 34 µs a tick.
  Evidence: `prototypes/PLAT-07/README.md`, which also has sizes and query times.
- Observation: an agent's sandbox refuses the game's window. The client gets as far as its early loading window and hangs there without an error.
  Evidence: the log of `probe.py --client 45` ends with "Connection Invalid error for service com.apple.hiservices-xpcservice".
- Observation: faults of earlier sessions that this tool must not repeat are listed under Context and Orientation, "What the earlier sessions learned".
  Evidence: the scripts and code of REGION-04's, REND-05's and WORLD-01's sessions, and REND-06's ExecPlan.


## Decision Log


- Decision: steps are Java classes compiled with the tool, not a script language or data files.
  Rationale: every existing session needs the mod's classes in its steps (craft entities, regions, inventories). A language of our own would need an extension for each.
  Date/Author: 2026-12-30 / planner.
- Decision: the tool is a second mod in its own Gradle build in `tools/session/`, which compiles the product's sources unchanged, as REGION-04's session did.
  Rationale: the product and the root build stay untouched, and nothing can slip into the mod jar.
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
- Decision: no support yet for other mods, prepared worlds or a third player.
  Rationale: no session on this tool needs them. A session's `session.json` is where they would go.
  Date/Author: 2026-12-30 / planner.


## Outcomes & Retrospective


(2026-12-30) Planning only. What an agent can run was tried in the prototype. The part in the game's windows was not and cannot be here, so Milestone 3 ends with a short run by the requester before anything is built on it.


## Context and Orientation


The repository holds a Minecraft mod for NeoForge 1.21.1 (a mod loader). `core/` is orbital mathematics without Minecraft. `mod/` is the mod, called the product here. Minecraft runs as a server, which decides what happens in steps of 1/20 s called ticks, and one client per player, which draws. "Dimension" is Minecraft's word for a separate world; the mod's space is `spacemod:space`.

The parts of the mod a session meets: a craft is `mod/src/main/java/spacemod/craft/CraftEntity.java`, an entity (a thing in the world) with a pose and four seats. Its lasting record is `universe/CraftRecord.java`, found through `universe/Universe.java`, with its orbit (`coast/CoastingOrbit.java`: `stateAt(micros)` gives position and velocity around a body in metres). `clock/WorldClock.java` is the universe time in microseconds. A region (`region/Region.java`, `region/RegionManager.java`) is a patch of the space dimension in which craft and players near each other are kept; regions merge, split and are recentred, and everything in them is then put elsewhere, which nobody should notice. The commands `/spacemod craft spawn|seat|unseat|orbit|spin|stop|set|remove|list|record`, `/spacemod region list` and `/spacemod structure list` drive and report all this.

**What to build from.** `prototypes/REGION-04/session/` is the best of the seven and the starting point: `Session.java` (the phases of a step, the kill and the return), `Messages.java` (messages between server and clients), `FakeClient.java` (a player that the server plays itself through an in-memory connection), `client/SessionClient.java` (panel, keys, windows side by side, joining again), `client/FrameRecorder.java`, and `analyze.py` (things drawn off their course, things that appeared or vanished, frame rates). `prototypes/REGION-02/tools/delayproxy.py` is the delay proxy, with a control port. `prototypes/ASSY-01/tools/session.py` starts the server without Gradle and restarts it. `prototypes/PLAT-07/build.gradle.kts` has the build with a second product and the task `writeLaunch`. Copy and generalise; do not edit any of them.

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


**Milestone 1: a session runs without windows.** Create `tools/session/`:

    session                 the command (Python, executable, standard library only)
    launcher.py             building, starting, watching, restarting, stopping
    recording.py            reading a recording: query, summary, compare      (Milestone 2)
    delayproxy.py           the proxy                                         (Milestone 3)
    build.gradle.kts, settings.gradle.kts, gradle.properties
    src/main/java/session/...            what sessions use, on the server
    src/main/java/session/client/...     panel, keys, frame recorder          (Milestone 3)
    sessions/<name>/session.json, src/   one directory per session
    tests/                  Python tests
    README.md               the guide                                         (Milestone 5)
    runs/, build/, work/    ignored by git

The build takes `-Psession=<name>`, adds `sessions/<name>/src` to the tool's own sources, compiles against this worktree's product and runs with the one in `-Pproduct`, as the prototype does. Its build directory depends on both names, so that two runs do not disturb each other. Builds are done one at a time under a file lock. The Gradle environment is `run_environment` and `java_home` of `tools/harness/full_run.py`: import them, so that the tool works in a sandbox where `~/.gradle` cannot be written.

The launcher makes the run's directory, gives every program the timeline's zero as `-Dsession.base=<time.monotonic_ns()>`, asks the system for free ports, starts each program in its own process group and watches them. It learns what the server wants from `events.jsonl`: before the server ends on purpose it writes an event `restart` (`kill` or `stop`); any other end before the event `session-end` is a failure. All programs are stopped in one `finally`, also on SIGINT and SIGTERM: first SIGTERM to the group, after 10 s SIGKILL.

The server side is one class, `Runner`, with the phases of REGION-04's `Session` (set up, settle, run, rate, restart, done), and `Stage`, which is all that a step sees. Move the setup of two craft out of it into the ready-made `CraftSetup`. Kept values and the next step's number go into a properties file in the run's directory before a restart. Simulated players are REGION-04's `FakeClient`; their client-side work (keeping pace beside a moving craft) does not exist, and a step can ask `stage.simulated()`. The option `--press step:attempt:tick:key` presses the session's keys in a headless run.

Write `sessions/example/`: four steps of a few seconds, which are also the guide's example. Two craft approach; the server is stopped and goes on; a block is placed, the server is killed after a save and the block and a kept value are checked; a step with a note and a screenshot. Proof: the first three commands of Concrete Steps.

**Milestone 2: the recording.** On the server a `Recorder` writes the channels chosen by the session. The ready-made ones are `server.clock`, `server.craft`, `server.regions`, `server.players` and `server.entities`. Each runs inside a `try` that catches `LinkageError`, notes the channel as missing in this product and drops it. Compare each tick's regions, anchors and members with the last tick's and write the differences as events. Writers are flushed every second, at each step's end and before an intended kill.

`run.json` is the description: commit, changes, product, patch hash, machine, options, steps, and for each channel its columns with units. The server and client write their channels' part of it as they open them (one small JSON file each, merged by the launcher). Every program also writes its wall clock beside its monotonic one at its start; the launcher warns in the summary if they disagree by more than 20 ms.

`recording.py` has the query, the summary and the comparison. Take "off its course" (the median of the last 8 velocities foretells the next place, more than 0.5 m away is a jump), "appeared or vanished" and the frame rates from REGION-04's `analyze.py`. When every thing in a frame jumps by the same amount, say that the viewer jumped, not each thing. A note comes later than what it is about: REND-06's requester typed four about one jump over 20 s. So a note is listed with the events from 10 s before its chat was opened until it was sent, a mark with those within 3 s. Proof: unit tests on small recordings written by the tests, and a headless run of the example whose summary and queries are read and found right.

**Milestone 3: the windows.** Bring over the panel, keys, windows side by side and joining again. Add screenshots (`Screenshot.takeScreenshot` on the render thread, written by another thread), the time at which the chat was opened (`ScreenEvent.Opening` with a `ChatScreen`), and the frame recorder with its two channels `<player>.frames` and `<player>.drawn`. A mark by one player is sent to the server, which tells both clients to take a picture. The client's own values come from the class that `session.json` names under `client`; it is loaded only on a client. Write how long recording took into each row of `frames`. Bring over the proxy, with random ports and its log as the channel `network`.

Without a window, check what can be: run a `data` run of the build (NeoForge's data generation, which loads the mod with its client classes and opens no window; WORLD-01's `audit` run did this) and see that the tool's client classes load and register. Then commit and stop: ask the requester to run `tools/session/session run example` (about three minutes) and to press each key, mark, type a note and watch the games come back after the kill. Go on when the recording shows all of it. If something fails, fix it and ask for this short run again; do not move on to the long sessions with an unproven client.

**Milestone 4: the two sessions.** `sessions/REGION-04/` holds the ten steps of `prototypes/REGION-04/session/.../Steps.java`, their checks, and the values that only they need. `regionsSeen()` becomes a question to the tool's region events, if both sessions can use it, or else a value of the session. The baseline part goes: it is `run REGION-04 --step 9 --product f995435^1` followed by `compare`. `sessions/REND-06/` holds the six steps, `watch` texts and orbits of `Session.java` on `node/REND-06-distant-fast-craft-rendering` (read it with `git show`), with the 25 s halt of step 3 as a use of `Stage`. Its own value, once a frame in the client: for each craft REND-06 draws from its state, where it is drawn, whether it is hidden, and its apparent length in pixels. That branch keeps the list in the package-private `ClientCraftViews.plan()`. Read it by reflection, as `main` does not have the class, and let the value be missing there. Add a comment that REND-06 can replace the reflection once it is merged.

Proof: both run headless and exit 0, REND-06's with `--product node/REND-06-distant-fast-craft-rendering`; REGION-04's also with `--product f995435^1 --step 9`.

If either session needs code that is not a step, a check or a value, the tool lacks something: add it to the tool. `wc -l` of both directories goes into the candidate's message beside the 2,195 lines of REGION-04's.

**Milestone 5: proof, guide, candidate.** `--patch` copies the product to the run's work directory and applies the patch there with `patch -p1`. Write the patches in `tools/session/faults/server/` (at least three, for example: a recentring puts loose items 0.6 m off; a split loses 0.05 m/s of a craft's velocity; a restart loses the last block placed) and `tools/session/faults/client/` (at least two, against REND-06's branch, for example: a craft is drawn one tick late after its region changes; one frame in 400 leaves a craft out). Each must break only what it says. Check first that each patch compiles and that the session's own automatic checks do not name it outright.

Then three headless runs with `--patch tools/session/faults/server`, each analysed with the summary and the query alone before its hash is compared (`shasum -a 256`). Write down for each what was said and which commands showed it. If a fault cannot be found, the recording or the summary lacks something: improve them for every session, not for this fault.

Write `tools/session/README.md`: writing, running, analysing, the format. Keep it under 250 lines. Replace nothing in `CLAUDE.md`; add under "Build and verification":

    - Checks in the running game: write a session for `tools/session/`
      (its README is the guide) with only your steps and values. Do not
      write a launcher, simulated players, an overlay or a recorder of
      your own. Run it with `--headless` before asking the requester to
      play it, and start the analysis from the run's `summary.md`.
      Acceptance suites do not use this tool.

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

From Milestone 2 on:

    python3 -m unittest discover -s tools/session/tests
    tools/session/session query tools/session/runs/<run>
    tools/session/session query tools/session/runs/<run> server.craft --around "mark 1" --within 1 --columns t,id,x,vx
    tools/session/session query tools/session/runs/<run> --around "note 1"

From Milestone 4 on; the first three can run at the same time:

    tools/session/session run REGION-04 --headless --rate 60
    tools/session/session run REND-06 --headless --rate 100 --product node/REND-06-distant-fast-craft-rendering
    tools/session/session run REGION-04 --headless --step 9 --product f995435^1
    tools/session/session compare tools/session/runs/<run> tools/session/runs/<run>

Before the candidate:

    ./gradlew build --offline --no-daemon
    git diff --stat main -- core mod settings.gradle.kts prototypes ':!prototypes/PLAT-07'    # empty
    unzip -l mod/build/libs/*.jar | grep -c 'session/'                                        # 0

The requester's commands, in a normal terminal:

    tools/session/session run REND-06 --product node/REND-06-distant-fast-craft-rendering --patch tools/session/faults/client
    tools/session/session run REGION-04 --step 7 --last 9 --delay 100

A summary begins like this (figures invented):

    # REND-06, 2027-01-04 15:02, 9 min 12 s, complete
    Commit 1a2b3c4, product node/REND-06-... (d7b60b2) with a patch (sha256 8f0c...)
    FAILED step 6: PlayerA stayed beside the craft (1.9 m off)

    ## Marks and notes
    - note 1, step 6, t 431.20 (chat opened 426.85), PlayerA: "my position kind of just jumped"
      - t 421.65 region 3f9a: merged into 77c1 (craft B, 1 player)
      - t 421.68 PlayerA's window: everything jumped by 1.93 m, so the viewer did


## Validation and Acceptance


The spec's "Acceptance criteria" are the definition. In short: the Python tests pass; the example, REGION-04 and REND-06 run headless with exit status 0; a failing check, a throwing step and a dying server each give 1 and leave nothing running; three random server faults are named from the recording alone; the build passes and the product is untouched. To test for programs left running, let the tests start a stand-in for the game that writes its process number, and see that it is gone. Then the requester plays REND-06's session with a random picture fault, and an agent that has only the recording and the guide names it.

Write in the candidate's message what no test covered: everything drawn in a window was seen only in the requester's runs.


## Idempotence and Recovery


Every run makes a new directory and a new world and touches nothing else outside `tools/session/work` and `build`, which can be deleted at any time. A run that was broken off is repeated with `--step N`. Runs are kept until someone deletes them; the guide says that they can be. Nothing in the repository depends on them. A patch is applied only to a copy.

The server writes its tick number to a small file every second, also while a step waits or time is frozen. If that number stands still for two minutes in a headless run, or a step takes more than twice its longest time and a minute, the launcher ends the run and keeps the server's thread dump (`SIGQUIT` before `SIGTERM`) in its log.


## Artifacts and Notes


`prototypes/PLAT-07/README.md` has the measurements of planning. A headless minute of game time costs 20 s with its start and stop, so REGION-04's 12 minutes at three times the speed are about 4 to 5 minutes. Run it beside other work, not in front of it.


## Interfaces and Dependencies


Java 21, Python 3.10 or later with its standard library, the Gradle wrapper, ModDevGradle and NeoForge at the versions in `gradle/libs.versions.toml`. No others.

In `tools/session/src/main/java/session/`:

    public abstract class Session {
        public abstract List<Step> steps();
        public void record(Recording r) {}        // channels, how often, own values
    }

    public abstract class Step {
        protected Step(String title, int seconds, String watch);
        protected Setup setup();                  // default: none
        protected boolean continues();            // goes on from the step before
        protected void begin(Stage s);            // time still stands
        protected void tick(Stage s, int t);      // each tick that passes, from 0
        protected void simulate(Stage s, int t);  // headless only: what a person would do
        protected int ticksLeft(int t);           // default: seconds * 20 - t
        protected void end(Stage s);              // the checks
    }

    public interface Setup { boolean ready(Stage s, int t); }    // called each tick until true
    CraftSetup.perPlayer().orbit("PlayerA", "earth circular 400").orbit("PlayerB", "earth state ...").yaw("PlayerA", 180)

    public final class Stage {
        MinecraftServer server();  ServerLevel space();  ServerPlayer player(String name);
        String command(String line);              // throws if the command refuses
        CraftEntity craft(String player);         // the one CraftSetup gave them, or null
        void text(String now);                    // shown below the step's watch text
        void check(String what, boolean fine, String detail);
        void event(String kind, String detail);  void mark(String why);  void screenshot(String label);
        void delay(int ms, int jitter);  void view(int distance, boolean uncapped);  void freeze(boolean on);
        void keep(String key, String value);  String kept(String key);
        void restart(Restart how);                // STOP or KILL; the next step goes on after it
        boolean simulated();
    }

    public final class Recording {
        Recording clock(int everyTicks);  Recording craft(int everyTicks);  Recording regions(int everyTicks);
        Recording players(int everyTicks);  Recording entities(int everyTicks, Predicate<Entity> which);
        Recording frames(int everyFrames);  Recording drawn(int everyFrames);
        Recording value(String channel, int everyTicks, List<Column> columns, BiConsumer<Stage, Row> write);
    }
    public record Column(String name, String unit) {}

By default a session records the clock, craft, regions and players in every tick and the frames and drawn places in every frame. In `session.client`, `ClientValues` has the same `value` method per frame, for the class named under `client` in `session.json`:

    {"title": "Distant and fast craft", "session": "rend06.Rend06", "client": "rend06.Drawn",
     "players": ["PlayerA", "PlayerB"], "options": {"key_key.spacemod.yaw_left": "key.keyboard.left"}}

The recording:

    summary.md  run.json  events.jsonl
    server.clock.csv  server.craft.csv  server.regions.csv  server.players.csv  ...
    PlayerA.frames.csv  PlayerA.drawn.csv  ...  network.csv
    screenshots/<t>-<player>-<step>-<label>.png
    logs/  world and game directories under work/<run>/

An event: `{"t": 431.2, "step": 6, "attempt": 1, "kind": "note", "who": "PlayerA", "text": "...", "opened": 426.85}`. Kinds: `step-begin`, `step-end` (with outcome, checks, ratings), `check`, `mark`, `note`, `rating`, `key`, `region`, `screenshot`, `delay`, `restart`, `error`, `session-end`, and a session's own.

The names and signatures may change during the work; the guide describes what there is in the end.


---

Plan note (2026-12-30): first version.
