# What the earlier sessions could do, and what later ones may need

Collected on 2026-12-30 from the session code, scripts, analysers and guides of the nodes named, for [PLAT-07's spec](../../docs/tasks/PLAT-07-reusable-ingame-tests.md). The last column is the spec's requirement that covers it.

## Used before

| Feature | Where | Spec |
| --- | --- | --- |
| Build, start server and clients, join by themselves, stop everything | all but VEH-01, which was done by hand | R1 |
| Start at a step; run a range of steps | all; range: REGION-04, WORLD-01 | R1 |
| Windows that place and size themselves | REGION-04 only. REGION-01, REGION-02 and WORLD-01 asked the requester to drag them | R4 |
| Delay and jitter, changed by a step | VEH-01, REGION-01, REGION-02, REND-05, WORLD-01 | R1 |
| Stop or kill the server, go on with the same world, clients rejoin | REGION-02, ASSY-01, REGION-04 | R1 |
| Kill at an exact point inside the mod's own procedure | REGION-02; the product's `spacemod.region.haltAt` | R1 |
| Rehearsal without windows; faster than real time | REGION-01, REGION-02, REND-05, ASSY-01, REGION-04, WORLD-01, REND-06 | R1 |
| Rehearsal shared out among several servers | WORLD-01 | R1 |
| Another build of the product to compare with | REGION-02 (`--baseline`), REGION-04 | R1 |
| A world made once, kept and copied | WORLD-01 | R1 |
| Other mods installed, downloaded by a script | ASSY-01 | R1 |
| Speeding time up through quiet stretches | REGION-01, REGION-02, REND-05 | R2 |
| A step as a sequence: say, wait, wait for the player with a limit, act | ASSY-01 | R2 |
| Script takes over when the player does not act | REGION-02's piloted step | R2 |
| The same step in variants (delay, render distance, way of drawing) | REGION-02, REND-05, WORLD-01 | R2 |
| Blind comparison: variants unnamed until all are rated, then revealed | REND-05, WORLD-01 | R2 |
| Counting blocks, items and contents before and after | ASSY-01 | R2 |
| Checks by the server, restarts included | all from REGION-02 on | R2 |
| Simulated player that answers teleports and carries velocity | REGION-02, REND-05, REGION-04, WORLD-01, REND-06 | R3 |
| Simulated player with the game's own walking and a delay | ASSY-01 | R3 (own class) |
| Panel, time left, pause, repeat, skip, mark, rate, notes in chat | all from REGION-01 on; notes from REGION-02 on | R4 |
| Zoom key | REGION-01, REGION-02, REGION-04 | R4 |
| Arrow to the thing to watch, and its distance | REND-05; distance: REGION-01 | R4 |
| View that follows a thing | REND-05 | R4 |
| White sparks over the block that is meant | ASSY-01 | R4 |
| Names of the bound keys in the text | REND-05, WORLD-01 | R4 |
| Longer time for a rating that matters | ASSY-01 (30 s), WORLD-01 (25 s) | R4 |
| Players are operators, for commands by hand | REND-05 | R4 |
| Pictures by themselves from set directions, without the panel | WORLD-01; from set places: REND-07's effect capture | R5 |
| Reading the finished picture (marked colours, patches) | REND-05 | R5 |
| Server state per tick, drawn places per frame, frame times, memory | REGION-01 to REND-05, REGION-04, WORLD-01 | R5 |
| Entities added and removed on the client, seat changes, disconnects | REGION-01, REGION-02 | R5 |
| Which movement keys are down, for the game and in fact | WORLD-01 | R5 |
| How long named pieces of code took | WORLD-01; drawing: REND-05 | R5 |
| Bytes per client and second; messages of one kind | VEH-01 to WORLD-01; REND-05 | R5 |
| Movement the server refused ("moved wrongly" and the like) | ASSY-01 | R5 |
| Jumps, things that vanish, frame rates, slowest 1 % | REGION-01, REGION-02, REGION-04, WORLD-01 | R6 |
| Drawn place against the server's, with the delay that fits best | REGION-01, REGION-02, REND-05 | R6 |
| Machine, commit and changes noted; mains power; no sleep | REND-05, ASSY-01, WORLD-01 | R1, R5 |
| Results kept in git | REGION-01, WORLD-01 | R6 |

## Not used before, likely to be needed

| Feature | For example for | Spec |
| --- | --- | --- |
| Three or four players, some simulated beside real ones | TIME-02 (every player agrees), DEMO-3 | R1 |
| A player who leaves and comes back during a step | DEMO-3, REGION and PERSIST checks | R2 |
| Pressing keys, looking and clicking in a real client | CTRL, SPACE-03, UI-03 | R3 |
| Windows with nobody at the computer | REND-08, REND-13, REND-14: pictures for an agent to look at | R3 |
| Sounds that a client played | REND-11 | R5 |
| Pictures from the seconds before a mark, as people react late | every rendering node | R5 |
| Traffic by kind of message | REND-13, TIME-03 | R5 |
| A profile of where the time goes | performance questions | R5 |
| Talking to a running session from the terminal | an agent looking into a fault | R7 |
| Another mod as the product | the requester's wish | R8 |

## Left out, and why nothing has to be rebuilt for it

- **Video and sound recording:** the system's own screen recorder does it; `t` is on the panel, so the two can be lined up.
- **Automatic judging of pictures:** an agent looks at the PNG files. A session's own value can read the finished picture.
- **Clients on other computers:** they have no common clock. A recording names its programs, so another could be added.
- **Fabric, or another Minecraft version:** the launcher, format and analysis do not depend on them; the part inside the game would be ported.
