# PLAT-07: Reusable in-game test sessions

Roadmap node: **PLAT-07** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for PLAT-07 and do not loosen it.

## Contract documents

None. The session steps that R7 carries over are those of `prototypes/REGION-04/session/` on `main` and of `prototypes/REND-06/session/` on the branch `node/REND-06-distant-fast-craft-rendering` at `23ff317`.

## Objective

A node's in-game checks become a short script. One command plays it, with the requester in one or two game windows or with nobody and no window, and leaves a recording from which an agent can find out what happened at the moment the requester says "something jumped".

## Terms

- **Session:** a named list of **steps** in `tools/session/sessions/<name>/`. A step has a title, a text saying what to watch, a duration, and code that sets it up, acts during it and checks it.
- **Run:** one execution of a session. Its **recording** is the one directory it leaves.
- **Windowed / headless:** with real clients, or with no client, where the server plays the players itself (**simulated players**).
- **Mark:** the requester's key press for "I noticed something". **Note:** text they type.
- **Channel:** one table of a recording, such as the craft in every tick.
- **Product:** the sources of `core` and `mod`.

## Requirements

### R1. Running

- `tools/session/session run <name>` builds, starts a dedicated server with a new world and the session's one or two clients, which join by themselves, plays the steps, writes the summary, and stops everything it started. This also holds after Ctrl-C, a failed build, a crash and a closed window.
- `--step N` and `--last M` choose the steps. A step that goes on from the one before it is started together with that one.
- `--delay MS` and `--jitter MS` delay the clients' connections each way, and a step can change both while it runs.
- A step can stop the server normally or kill it. The launcher starts it again on the same world, the clients join again without a click, and the session goes on with the next step, which has the values that the step before it kept.
- `--headless` opens no window and needs nobody. A session says what its simulated players do where a person would act. `--rate R` sets the ticks per second.
- `--product REF` runs the product as it is at another commit. What that product lacks is left out of the recording and named in the summary; it does not stop the run.
- The command exits with 0 only if every chosen step ran to its end or was skipped by the requester, every check passed, and no program ended unexpectedly. It exits with 1 if not, and with 2 if the session could not start. A headless run that makes no progress for two minutes is ended and exits with 1.
- Two runs at the same time do not disturb each other.

### R2. Writing a session

- A session directory holds only its steps, their setup, checks and own recorded values, and a small file with its title, its players and optional game options. It holds no launcher, simulated player, panel, key handling, recorder or analysis code.
- A step can use the mod's commands and classes, wait until its setup is ready, end early, show a changing text, record a named check with its detail, change delay, view distance and frame limit, take screenshots, mark a moment itself, and keep values for the step after a restart.
- The most common setup is ready-made: a new craft for each player, each on a given orbit, with the players in their seats and time standing still until the step begins.
- A step that fails in setup or while it runs is recorded as an error, and the session goes on with the next step.

### R3. Playing

- Each window shows the step's number and title, what to watch, the time left, the player's name and the keys.
- Keys in either window pause and go on, repeat the step, skip it, mark a moment, and rate the step from 1 to 5 when asked. The step ends without a rating if none is given in 8 s.
- Notes are typed in the game's chat. A note is recorded with the time at which the chat was opened as well as the time it was sent, as the requester notices first and types afterwards.
- Windows open side by side, without first-run screens, and do not pause when they lose the focus.

### R4. Recording

- A run leaves one directory `tools/session/runs/<name>-<date>-<time>/`, which git ignores. It holds the summary, a description of the run, the events, the channels, the screenshots and all logs.
- **Format.** Channels are CSV with a header. Events are one JSON object per line. Every row and event has `t`, `step` and `attempt`. `t` is in seconds on one timeline, shared by the launcher, the server and the clients to within 5 ms on one machine. The description names the commit, uncommitted changes, the product and any patch to it, the machine and the options, and gives every channel's columns with their units.
- **Server channels, ready-made:** the clock (tick, universe time, tick duration), craft (orbital state, place in Minecraft, attitude, engine, riders, region), regions, players, and entities that the session chooses. Changes of regions (a new one, an ended one, a moved anchor, a craft or player that changes region) are events, without the session asking.
- **Client channels, ready-made:** frames (frame time, camera, memory, what the player rides), and where each craft, player, item and chosen entity was drawn in the frame, relative to the viewer's own craft or else the viewer. Screenshots are taken when a step asks and at every mark.
- **Network, ready-made:** bytes a second each way for each client, with the delay in force.
- A session chooses its channels and how often each is written, and adds its own values on the server and in the client.
- What was recorded up to one second before a crash or a kill is readable.

### R5. Analysis

- **Summary.** `summary.md` is at most 200 lines and comes from the recording alone. It gives: whether the run is complete; failed checks and errors first; each step with its outcome, checks, ratings and marks; each mark with the events within 3 s of it, and each note with those from 10 s before its chat was opened until it was sent; things drawn more than 0.5 m off their course; craft and players that appeared or vanished; frame times; errors and warnings in the logs. A shortened list says how many entries it leaves out and how to get them.
- **Query.** `tools/session/session query <run>` lists the channels with columns, units and row counts. With a channel it prints chosen columns for a step, a time range or the time around a mark, note or event, filtered by a column's value, thinned or as statistics. It prints at most 200 rows unless told otherwise and says how many there were.
- `query <run> --around <mark or note>` without a channel prints the events near that moment and the nearest state of everything recorded.
- `tools/session/session compare <run> <run>` sets the frame times, memory and tick times of the steps of two runs beside each other.

### R6. Boundaries

- `core`, `mod`, the root build and the finished prototypes are not changed. Nothing of the tool is in the mod jar.
- The tool needs only what the repository's builds need already: a Java 21 JDK, Python 3.10 or later, and Gradle through the wrapper.
- Acceptance suites do not use the tool. A session is development evidence and never replaces an independent check.

### R7. Proof

- **REGION-04's session** runs on the tool with its ten steps, automatic checks and region values, and nothing else in its directory. The comparison with the product from before REGION-04 is a second run with `--product`, and `compare`.
- **REND-06's session** runs on the tool with its six steps and at least one value of its own per frame. REND-06 is not on `main`, so it is proved on that branch's product with `--product`. The branch and its own session are not changed.
- **Found from the recording alone.** Faults are introduced by patches to a copy of the product (`--patch FILE`; with a directory, one of its patches is picked at random and the recording holds only its SHA-256). There are at least three faults the server's state shows, and at least two that only the drawn picture shows. For a run with a patch picked at random, an agent that uses only the recording, the summary and the query command names what is wrong, with which thing, in which step and at what time. Only then is the hash compared.

### R8. Guide

`tools/session/README.md` covers writing, running and analysing a session, with the recording's format and one small example session that is itself in the repository and runs. `CLAUDE.md` tells later nodes to use the tool for in-game checks and not to write their own.

## Acceptance criteria

V0: development tests and the requester's checks. The candidate's message records the commands and results.

1. `python3 -m unittest discover -s tools/session/tests` passes. It covers the query, summary and comparison on small recordings with known content, the delay proxy, and what the launcher does when a program fails to start, crashes, hangs or is interrupted.
2. `tools/session/session run example --headless` exits 0. With simulated key presses the same session shows pause, repeat, skip, mark, rating and note working. It includes a normal stop and a kill of the server, after which the world and the kept values are as before.
3. A check that fails, a step that throws and a server that dies each give exit status 1 and a summary that says so, and leave no program running.
4. REGION-04's and REND-06's sessions run headless as R7 says, and all their checks that apply without a person pass. REGION-04's two frame-rate steps also run with `--product` set to the commit before REGION-04 was accepted.
5. Three headless runs, each with a server fault picked at random, are each named correctly from the recording alone (R7).
6. `./gradlew build` passes, `git diff main -- core mod settings.gradle.kts` is empty, and the mod jar has no class of the tool.

An agent's sandbox cannot open a game window, so the requester checks before accepting:

1. **REND-06's session in two windows**, about 9 minutes, with a picture fault picked at random. They play it, mark and note what they see, and use pause, repeat and skip once each. A new agent session, given only the recording and the guide, names the fault, and matches each mark and note to what happened there.
2. **REGION-04's steps 7 to 9 in two windows**, about 5 minutes, with 100 ms of delay: the kill, both games joining again by themselves, and the frame rate.
3. The panel, keys and guide are clear enough to use without asking.

## Out of scope

- Moving other finished or running nodes' sessions to the tool, or changing them.
- Pressing real keys or moving the mouse in a client, video, and judging pictures automatically.
- Clients on other machines, and more than two players.
- Sessions with other mods installed. Nothing here may prevent adding them later.
- Prepared worlds larger than what a step builds itself.

## Known limitations accepted by this spec

- Without windows, nothing of the client is exercised: no drawing, no keys, no network delay. The headless run checks the session and the server.
- The timeline is shared only between programs on one machine.
- Recording every frame takes some of the frame's time. The recording states how much.
- Drawn positions come from what the game hands to its drawing, not from the finished picture. A renderer that draws something elsewhere needs its own value; screenshots show the picture.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-30 | First version. | Planning. |
