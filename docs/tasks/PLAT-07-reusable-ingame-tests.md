# PLAT-07: Reusable in-game test sessions

Roadmap node: **PLAT-07** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for PLAT-07 and do not loosen it.

## Contract documents

None. The steps that R10 carries over are those of `prototypes/REGION-04/session/` on `main` and of `prototypes/REND-06/session/` on the branch `node/REND-06-distant-fast-craft-rendering` at `23ff317`. `prototypes/PLAT-07/FEATURES.md` shows which earlier session used which feature; it adds no requirement.

## Objective

A node's in-game checks become a short script that an agent can write from a guide. One command plays it, with the requester in game windows or with nobody and no window, and leaves a recording from which an agent can find out what happened at the moment the requester says "something jumped". The tool knows nothing of this mod, so that another mod can use it.

## Terms

- **Tool:** everything in `tools/session/`. **Project side:** everything in `sessions/`, which holds what belongs to this mod: a configuration, an **add-on** and the sessions.
- **Session:** a named list of **steps** in `sessions/<name>/`. A step has a title, a text saying what to watch, a duration, and code that sets it up, acts during it and checks it.
- **Run:** one execution of a session. Its **recording** is the one directory it leaves.
- **Windowed / headless:** with real clients, or with none, where the server plays the players itself (**simulated players**). **Unattended:** windowed, with nobody at the computer.
- **Mark:** the requester's key press for "I noticed something". **Note:** text they type.
- **Channel:** one table of a recording, such as the players in every tick.
- **Product:** the mod under test, here the sources of `core` and `mod`.

## Requirements

### R1. Running

- `tools/session/session run <name>` builds, starts a dedicated server and the session's clients, which join by themselves, plays the steps, writes the summary, and stops everything it started. This also holds after Ctrl-C, a failed build, a crash and a closed window.
- A session has one to four players. Each is a client with a window or a simulated player beside them.
- `--step N` and `--last M` choose the steps. A step that goes on from the one before it is started together with that one.
- `--delay MS` and `--jitter MS` delay the clients' connections each way, and a step can change both while it runs.
- A step can stop the server normally or kill it, at a moment of its own or at a point inside the product that a system property selects. The launcher starts it again on the same world, the clients join again without a click, and the session goes on with the next step, which has the values that the step before it kept.
- `--headless` opens no window and needs nobody. `--rate R` sets the ticks per second, and `--jobs N` shares the steps out among several servers and gives one summary.
- `--product REF` runs the product as it is at another commit. What that product lacks is left out of the recording and named in the summary; it does not stop the run.
- A session can start from a new flat world, from a world that its own code makes once and that is kept and copied for later runs, or, with `--world RUN`, from the world an earlier run left.
- A session can name other mods to install, by a local file or an address with a SHA-256. They are downloaded once.
- The command exits with 0 only if every chosen step ran to its end or was skipped by the requester, every check passed, and no program ended unexpectedly. It exits with 1 if not, and with 2 if the session could not start. A headless or unattended run that makes no progress for two minutes is ended and exits with 1.
- Two runs at the same time do not disturb each other. A windowed run keeps the computer awake and warns on battery.

### R2. Writing a session

- A session directory holds only its steps, their setup, checks and own recorded values, and a small file with its title, players, game options, mods and world. It holds no launcher, simulated player, panel, key handling, recorder or analysis code.
- A step can: use the mod's commands and classes; wait until its setup is ready, with time standing still until it begins; show a changing text; record a named check with its detail; end early; change delay, view distance and frame limit; take pictures; mark a moment itself; make a player leave and come back; and keep values for the step after a restart.
- A step can be written as a sequence: say something, wait, act, wait until the player has done something. Such a wait has a limit and says what happens if the player does not: go on, act in their place, or fail.
- A step can run time faster through its quiet stretches, also in windows.
- A step can be repeated in variants. A **blind** group of variants shows none of their names until all are rated, and then says which was which.
- Counting blocks, items and container contents in a box, before and after, is ready-made.
- A step that fails in setup or while it runs is recorded as an error, and the session goes on with the next step.

### R3. Acting for a person

- A session says what a player does where a person would act: look, press or hold a key, use or attack a block or thing, drop, sneak, move to a place. The same script works for a simulated player and, with `--unattended`, in a real client. What a simulated player cannot do is recorded as not done, never as passed.
- A session or the add-on can replace the simulated player by its own class.

### R4. Playing

- **The windows place and size themselves** when they open, to the usable area of the display they are on (without menu bar and Dock). One window fills it, two stand side by side at half the width each, three or four form a grid. No window covers another. Nobody drags or resizes anything. A window that the requester moves afterwards stays where they put it.
- There are no first-run screens, and a game does not pause when it loses the focus.
- Each window shows the step's number and title, what to watch, the time left, the time of the recording, the player's name and the keys. A step's text can name a control, and the key bound to it is shown.
- Keys in any window pause and go on, repeat the step, skip it, mark a moment, zoom, and rate the step from 1 to 5 when asked. A step can ask no rating, or ask its own question and wait longer; otherwise it ends without a rating after 8 s.
- A step can point something out: an arrow at the edge of the screen when it is out of view, its distance, and sparks at a block or place. It can turn the view to follow a thing.
- Notes are typed in the game's chat. A note is recorded with the time at which the chat was opened as well as the time it was sent.
- The players are operators, so that they can use commands by hand. A command does what the keys do, and goes to a step by its number.

### R5. Recording

- A run leaves one directory `sessions/runs/<name>-<date>-<time>/`, which git ignores. It holds the summary, a description of the run, the events, the channels, the pictures and all logs.
- **Format.** Channels are CSV with a header. Events are one JSON object per line. Every row and event has `t`, `step` and `attempt`. `t` is in seconds on one timeline, shared by the launcher, the server and the clients to within 5 ms on one machine. The description names the commit, uncommitted changes, the product and any patch to it, the machine and the options, and gives every channel's columns with their units.
- **On the server, ready-made:** ticks and their duration, players, entities that the session chooses, and movement that the server refused.
- **On the client, ready-made:** frames (frame time, camera, memory, what the player rides); where each player, item and chosen entity was drawn in the frame, relative to what the viewer rides or else the viewer; keys and mouse; and as events, entities that appear or go, seat changes, changes of dimension, opened screens, disconnects, and sounds played.
- **Network, ready-made:** bytes a second each way for each client with the delay in force and, if asked for, counts and bytes by kind of message.
- **From this mod's add-on:** the universe clock; craft (orbital state, place in Minecraft, attitude, engine, riders, region), on the server and as drawn; regions; and as events every change of regions (a new one, an ended one, a moved anchor, a craft or player that changes region), without the session asking.
- **Pictures** are taken when a step asks, also from set places and directions and without the panel, and at every mark. A session can ask for the pictures of the last seconds before a mark.
- A session chooses its channels and how often each is written, and adds its own values on the server and in the client. Such a value can be the time a piece of code took, or something read from the finished picture.
- `--profile` adds a Java Flight Recorder file for each program.
- What was recorded up to one second before a crash or a kill is readable.

### R6. Analysis

- **Summary.** `summary.md` is at most 200 lines and comes from the recording alone. It gives: whether the run is complete; failed checks and errors first; each step with its outcome, checks, ratings and marks; each mark with the events within 3 s of it, and each note with those from 10 s before its chat was opened until it was sent; things drawn more than 0.5 m off their course; things that appeared or vanished; frame times with the slowest 1 %; errors and warnings in the logs. A shortened list says how many entries it leaves out and how to get them.
- **Query.** `session query <run>` lists the channels with columns, units and row counts. With a channel it prints chosen columns for a step, a time range or the time around a mark, note or event, filtered by a column's value, thinned or as statistics. It prints at most 200 rows unless told otherwise and says how many there were.
- `session query <run> --around <mark or note>` without a channel prints the events near that moment and the nearest state of everything recorded.
- `session lag <run>` compares where two things were drawn relative to each other with where the server had them, and gives the delay that fits best and the largest error left.
- `session compare <run> <run>` sets the checks, ratings, frame times, memory and tick times of the steps of two runs beside each other.
- `session keep <run>` copies the summary, the description and the events to `sessions/<name>/results/`, to be committed as evidence.

### R7. Use by agents

- Every command works without a terminal, a question or a window, and in an agent's sandbox, except that windows need the requester. `run` prints at most 30 lines, the last of which name the result, the summary and, if something failed, the command that shows more. `--json` gives the results of `run`, `query`, `lag` and `compare` in a form for programs.
- `session new <name>` writes a small session that already runs. `session check <name>` compiles a session and reports its mistakes, with file and line, without starting the game.
- A mistake in a session, such as an unknown player, a refused command or a missing class, is reported with the step, the line of the session's code and what the game answered.
- `session send <run> <command>` runs a server command in a run that is going on and prints its answer. It can also press the session's keys. `run --stay` keeps the server up after the last step until told to stop.

### R8. Separation

- The tool holds no name, class or path of this mod. It reads `sessions/project.json`, which names the mod, its source and resource directories, its Gradle settings and the add-on.
- The add-on holds what is particular to this mod: its channels and events, how its things are named and where they are drawn, and its ready-made setups. The most common is a new craft for each player, on a given orbit, with the players in their seats. It uses only what every session can use.
- A test compiles the tool without this mod, and runs a session on a tiny other mod that has its own configuration, nothing of this repository but the Gradle wrapper, and no add-on.
- The part inside the game is for NeoForge on Minecraft 1.21.1. The launcher, the format and the analysis depend on neither.

### R9. Boundaries

- `core`, `mod`, the root build and the finished prototypes are not changed. Nothing of the tool or the project side is in the mod jar.
- The tool needs only what the repository's builds need already: a Java 21 JDK, Python 3.10 or later, and Gradle through the wrapper.
- Acceptance suites do not use the tool. A session is development evidence and never replaces an independent check.

### R10. Proof

- **REGION-04's session** runs on the tool with its ten steps, automatic checks and region values, and nothing else in its directory. The comparison with the product from before REGION-04 is a second run with `--product`, and `compare`.
- **REND-06's session** runs on the tool with its six steps and at least one value of its own per frame. REND-06 is not on `main`, so it is proved on that branch's product with `--product`. The branch and its own session are not changed.
- **Found from the recording alone.** Faults are introduced by patches to a copy of the product (`--patch FILE`; with a directory, one of its patches is picked at random and the recording holds only its SHA-256). There are at least three faults the server's state shows, and at least two that only the drawn picture shows. For a run with a patch picked at random, an agent that uses only the recording, the summary and the query command names what is wrong, with which thing, in which step and at what time. Only then is the hash compared.

### R11. Guide

`tools/session/README.md` covers writing, running and analysing a session, and using the tool for another mod. It has the recording's format, everything a step can call, and one small example that is itself in the repository and runs. `sessions/README.md` covers this mod's add-on. `CLAUDE.md` tells later nodes to use the tool for in-game checks and not to write their own.

## Acceptance criteria

V0: development tests and the requester's checks. The candidate's message records the commands and results.

1. `python3 -m unittest discover -s tools/session/tests` passes. It covers query, summary, lag and comparison on small recordings with known content, the delay proxy, the windows' places for one to four windows on several display sizes, and what the launcher does when a program fails to start, crashes, hangs or is interrupted.
2. The session `features`, run headless, uses everything in R1 to R3 and R5 that needs no window, and exits 0. It covers simulated key presses for pause, repeat, skip, mark, rating and note; a normal stop, a kill at a chosen moment and one at a point inside the product; variants, a blind group, a sequence with a player who does not act, faster time, a prepared world, a second mod, and `--jobs`.
3. A check that fails, a step that throws and a server that dies each give exit status 1 and a summary that says so, and leave no program running.
4. The test on the tiny other mod passes (R8).
5. REGION-04's and REND-06's sessions run headless as R10 says, and all their checks that apply without a person pass. REGION-04's two frame-rate steps also run with `--product` set to the commit before REGION-04 was accepted.
6. Three headless runs, each with a server fault picked at random, are each named correctly from the recording alone (R10).
7. An agent that has not worked on the tool, given only the guides and four checks in plain language, writes a session for them that `check` accepts and that runs headless with exit status 0. What it had to ask or look up elsewhere is added to the guide.
8. `./gradlew build` passes, `git diff main -- core mod settings.gradle.kts` is empty, and the mod jar has no class of the tool.

An agent's sandbox cannot open a game window, so the requester checks before accepting:

1. **The session `tour`**, about 5 minutes in two windows, shows everything of R4 and the pictures of R5 once. It is first played early in the work, before anything is built on it. The windows fit the screen without help.
2. **REND-06's session in two windows**, about 9 minutes, with a picture fault picked at random. They play it, mark and note what they see. A new agent session, given only the recording and the guide, names the fault, and matches each mark and note to what happened there.
3. **REGION-04's steps 7 to 9 in two windows**, about 5 minutes, with 100 ms of delay: the kill, both games joining again by themselves, and the frame rate.
4. **`tour` with `--unattended`**, while nobody touches the computer. An agent reads the recording and the pictures.

## Out of scope

- Moving other finished or running nodes' sessions to the tool, or changing them.
- Recording video or sound, and judging pictures automatically.
- Clients on other computers, more than four players, other mod loaders and other Minecraft versions.
- Publishing the tool outside this repository.

## Known limitations accepted by this spec

- Without windows, nothing of the client is exercised: no drawing, no keys of the game, no network delay. The headless run checks the session and the server.
- A simulated player does not walk or collide as a real client does, unless a session brings a class that does.
- The timeline is shared only between programs on one machine.
- Recording every frame, and above all keeping pictures, takes some of the frame's time. The recording states how much.
- Drawn positions come from what the game hands to its drawing, not from the finished picture. A renderer that draws something elsewhere needs its own value; pictures show the truth.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-30 | First version. | Planning. |
| 2026-12-30 | Windows that fit the screen; use by agents; separation from this mod; every feature an earlier session used, and those that later nodes are likely to need. | The requester's review. |
