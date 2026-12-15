# VEH-01 test session

This is the multiplayer test the task spec calls R5, written so that you need nothing else. It takes about an hour. You will run a dedicated server and two game windows (PlayerA and PlayerB) on one machine, ride a craft built from blocks, and write down what you see. Everything you produce stays under `prototypes/VEH-01/run/`, where the next session reads it. Nothing here touches the product.

The client code has never been run in a window (the agent that wrote it cannot open one). Expect that something may be wrong; **a crash, a missing hull or a black screen is a finding: write down exactly what happened and which step, then carry on or stop.** Do not fix anything. Pressing Shift in a seat lifts you out, as in any vehicle; seat yourself again with `veh01 board` and note it.

## What you are judging

For each run, whether a rider's view stays steady against the craft (no shake, jump or lag), whether the other craft and the other player move evenly, whether windows show what is behind them, and whether F5 shows the whole craft. The game also records numbers; your impression is the other half of the evidence.

## 0. One-time setup

Open a terminal and go to the worktree. Every terminal below starts the same way:

    cd /Users/aarush/dev/space-mod/.claude/worktrees/VEH-01-initial-vehicles
    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home

Build once (the first build downloads Minecraft and takes several minutes):

    ./gradlew -p prototypes/VEH-01 build

Prepare the server folder. The second command accepts the Minecraft EULA (https://aka.ms/MinecraftEULA) for this test server; skip it if you do not agree.

    mkdir -p prototypes/VEH-01/run/server prototypes/VEH-01/run/clientA prototypes/VEH-01/run/clientB
    cp prototypes/VEH-01/server-template/server.properties prototypes/VEH-01/run/server/
    echo "eula=true" > prototypes/VEH-01/run/server/eula.txt
    cp prototypes/VEH-01/client-options.txt prototypes/VEH-01/run/clientA/options.txt
    cp prototypes/VEH-01/client-options.txt prototypes/VEH-01/run/clientB/options.txt

The options give each window 960x540, VSync off, unlimited frame rate, render distance 16, Fancy graphics, and no pause when a window loses focus. If a game shows different settings, set them by hand (Options, Video Settings) and note it. Put the two windows side by side so that neither is hidden: a covered window is slowed down by the system and spoils the frame times.

## 1. Start (five terminals)

Terminal 1, the server (type its commands in this terminal):

    ./gradlew -p prototypes/VEH-01 runServer --console=plain

Wait for `Done`. Then type: `op PlayerA` and `op PlayerB`.

Terminal 2, the proxy with no delay (both clients connect through it; it counts the bytes they receive):

    python3 prototypes/VEH-01/tools/delayproxy.py --listen 25566 --target 25565 --delay-ms 0 --log prototypes/VEH-01/run/proxy.csv

Terminal 3: `./gradlew -p prototypes/VEH-01 runClientA`. Terminal 4: `./gradlew -p prototypes/VEH-01 runClientB`. In each window: Multiplayer, Direct Connection, `localhost:25566`. Terminal 5 is for your notes.

Both players should be standing near the spawn. Then in the **server terminal**:

    execute positioned 0 40 0 run veh01 spawn 2000
    execute positioned 0 40 60 run veh01 spawn 2000
    veh01 list

This makes craft 1 and craft 2, each 2,000 blocks, one 100 blocks above the ground and the other 60 blocks in front of it. (Wait until each command answers: the second may take a few seconds.) If a command says "No craft" or the craft is missing later, write it down.

## 2. The eight core runs (2,000 blocks)

Each run is one pass of a 60-second automatic sequence, `veh01 demo`, in ten-second phases: still; 40 m/s along +x; 40 m/s back; yaw 10 degrees per second; pitch; roll; then the craft is put back as it was. During a run both players do the same things, one phase at a time:

| Seconds | Phase | What each player does |
| --- | --- | --- |
| 0-10 | still | In the cockpit view (F5 until the hand is back), look all the way around through every window. Find the other player's model and the other craft. |
| 10-30 | moving | Look forward, to each side and behind. Watch the other craft and the other player. |
| 30-40 | yaw | Press F5 once to see the craft from outside, F5 again for the front view, F5 again to return. Repeat. |
| 40-50 | pitch | In the cockpit view, look around. |
| 50-60 | roll | PlayerA types `/veh01 leave PlayerA`, then `/veh01 board PlayerA <craft> <seat>` (for run 1 `board PlayerA 1 0`; B's seat is 1). PlayerB watches. |

How to run each one. The runs share a pattern; the table gives the arrangement:

| Run | Arrangement | Sync | Proxy delay |
| --- | --- | --- | --- |
| 1 | both in craft 1; `demo 1` | s1 | none |
| 2 | both in craft 1; `demo 1` | s2 | none |
| 3 | A in craft 1, B in craft 2; `demo 2` | s1 | none |
| 4 | A in craft 1, B in craft 2; `demo 2` | s2 | none |
| 5-8 | the same four, again | | 100 ms each way, 30 ms variation |

Steps for a run, with the labels `one-s1-d0` (one craft, s1, delay 0), `one-s2-d0`, `two-s1-d0`, `two-s2-d0`, then `...-d100`:

1. Server terminal: `veh01 sync all s1` (or `s2`), and seat the players: `veh01 board PlayerA 1 0` and `veh01 board PlayerB 1 1` (one craft), or `veh01 board PlayerB 2 0` (two craft).
2. In both game windows: `/veh01rec start <label>`.
3. Server terminal: `veh01 demo 1` (or `demo 2`). Follow the table. When the server prints the `end` phase (or after 65 seconds), in both windows: `/veh01rec stop`.
4. Write your impression in section 6 for each player: smooth, or what you saw (shake, jump, lag, the hull flickering or missing, the other craft stuttering, glass looking wrong, the other player's model misplaced), and in which phase.

To seat both players in one craft after run 3 or 4, `veh01 board PlayerB 1 1` (this moves B). To go back to two craft, `veh01 board PlayerB 2 0`.

Runs 5 to 8: stop the proxy (Ctrl+C in terminal 2) and start it with the delay:

    python3 prototypes/VEH-01/tools/delayproxy.py --listen 25566 --target 25565 --delay-ms 100 --jitter-ms 30 --log prototypes/VEH-01/run/proxy.csv

Both clients are disconnected by this; reconnect to `localhost:25566` and seat the players again (a rider is seated off when they leave). Then repeat runs 1 to 4 with labels ending `-d100`. Note that menus and commands also take 200 ms to answer now.

## 3. The other sizes (200, 10,000 and 50,000 blocks)

Pick the sync method (s1 or s2) that looked better in the runs above; call it `<sync>`. Return to the no-delay proxy (restart it as in section 1 and reconnect). For each size `<n>` in 200, 10000, 50000 (and also 2000 for the frame-time comparison):

1. Server: `veh01 remove all`, then `execute positioned 0 40 0 run veh01 spawn <n>`. Write down how long it took and whether anything went wrong (a long stall, an error, a missing hull). The 50,000-block craft may stall the server for seconds; that is a finding.
2. Server: `veh01 sync all <sync>`, `veh01 board PlayerA 1 0`, `veh01 board PlayerB 1 1`.
3. Both windows: `/veh01rec start size<n>-seated`, server: `veh01 demo 1`, stop both recordings after 65 seconds. Look through the windows and with F5: is the whole craft there? Does anything flicker? Write it down.
4. Server: `save-all flush`, then in terminal 5 note the size of the saved craft: `ls -l prototypes/VEH-01/run/server/world/entities/`.
5. Server: `veh01 move 1 spin 0 1 0 10`, then `veh01 perf spin-<n>`, and wait 30 seconds for the answer in the server terminal. Then `veh01 move 1 stop`.
6. The same view with and without the craft, for frame time. PlayerA leaves the craft (`veh01 leave PlayerA`), flies (double-tap space) and moves to the viewing point for the size:

   | Size | PlayerA types |
   | --- | --- |
   | 200 | `/tp @s -15 43 7 -90 0` |
   | 2000 | `/tp @s -45 46 22 -90 0` |
   | 10000 | `/tp @s -80 53 32 -90 0` |
   | 50000 | `/tp @s -120 65 77 -90 0` |

   PlayerB stays put looking at the sky. Server: `veh01 move 1 spin 0 1 0 10`. PlayerA: `/veh01rec start size<n>-craft`, wait 30 seconds, `/veh01rec stop`. Server: `veh01 remove all`. PlayerA, without moving: `/veh01rec start size<n>-nocraft`, wait 30 seconds, `/veh01rec stop`.
7. Once only, after the last size: `veh01 perf baseline-nocraft` (no craft, both players standing in the world), wait 30 seconds.

## 4. The block-display comparison

For 200 and then 2,000 blocks (`<n>`): server `execute positioned 0 40 0 run veh01 displays <n>`, then `veh01 displays spin 10`. PlayerA at the viewing point for that size, as above: `/veh01rec start display<n>`, `veh01 perf display<n>` on the server, wait 30 seconds, `/veh01rec stop`. Then `veh01 displays remove`. Write down what you see: do the blocks turn together, do they tear apart, how is the frame rate.

## 5. Finish and send back

In the server terminal: `stop`. Close the game windows and the proxy (Ctrl+C). Run the analysis (it only reads files):

    python3 prototypes/VEH-01/tools/analyze.py prototypes/VEH-01/run

Everything the next session needs is already in `prototypes/VEH-01/run/`: `clientA/veh01-logs` and `clientB/veh01-logs` (one file per recording), `clientA/logs/latest.log` and `clientB/logs/latest.log` (model build times), `server/logs/latest.log` (the phase times and tick times), `server/world/entities` (saved size), and `proxy.csv`. Do not delete the folder. Keep each log from being overwritten: if you restart a client or the server during the session, copy its `logs/latest.log` aside first (for example to `latest-before-restart.log` in the same folder).

Then send, in the conversation: the ticked list and your impressions below, and tell the agent the session is done.

## 6. Your notes

Copy this list into a file (for example `prototypes/VEH-01/run/notes.md`) and fill it in. For each line: tick when done, and write what you saw.

    Setup
    [ ] build ok   [ ] both windows joined   [ ] craft 1 and craft 2 appeared   (notes)
    Core runs (2,000 blocks). For each, PlayerA: ___  PlayerB: ___ (smooth / what, in which phase)
    [ ] 1 one-s1-d0
    [ ] 2 one-s2-d0
    [ ] 3 two-s1-d0
    [ ] 4 two-s2-d0
    [ ] 5 one-s1-d100
    [ ] 6 one-s2-d100
    [ ] 7 two-s1-d100
    [ ] 8 two-s2-d100
    In every run: did the window glass show the world behind it? the other player? the other craft?
    Did F5 and back work while seated? Did leaving and taking a seat work?
    Which sync method looked better, and when:
    Sizes (what happened, how long the spawn took, anything missing or flickering)
    [ ] 200   [ ] 10000   [ ] 50000   saved size noted?   perf lines noted?
    [ ] frame-time views with and without the craft, for 200, 2000, 10000, 50000
    [ ] display comparison, 200 and 2000
    Anything else (crashes, wrong colours, hull in the wrong place, head clipping, name tags, sounds):

If something stops you (a crash, a command that does nothing, a window that cannot join), write down the step and what you saw and stop; a partial session is still evidence, and the report will say what was not tested.
