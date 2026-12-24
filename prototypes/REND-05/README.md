# REND-05 prototype: craft beyond the interaction region

Draws a craft from its authoritative state when the client has no entity for it, or instead of its entity, and
hands over between the two. Not product code. The requirements are in
[the task spec](../../docs/tasks/REND-05-distant-spacecraft-rendering.md); the design and its history are in the
[ExecPlan](../../docs/exec-plans/active/REND-05-distant-spacecraft-rendering.md).

## What is where

| Path | Holds |
| --- | --- |
| `src/main/java/rend05/view/` | The logic, with no Minecraft classes: a client's history of each craft, placement, the choice between entity and state, the server's send rule, the scenarios' orbits. |
| `src/main/java/rend05/server/`, `net/` | The server's table of craft, its messages and its log. |
| `src/main/java/rend05/client/` | What the client holds and draws from, the panel and keys, the recorder and picture check. |
| `src/main/java/rend05/session/` | The session's steps and runner, and the scenario player. |
| `src/test/java/rend05/` | Placement, patch counting, scenario and session tests, and the hand-over simulation. |
| `src/main/java/rend05/gametest/` | GameTests of what clients are sent. |
| `tools/` | The session's launch script, delay proxy and analysis. |
| `planning/` | The planner's model of the hand-over. |

## Replaced files

The build compiles `core/`, the product and REGION-02's prototype in place, with these files left out and
replaced (changes are marked `REND-05`):

| Replaced | By | Why |
| --- | --- | --- |
| `spacemod/craft/CraftEntity.java` (product and REGION-02) | a three-way merge of both | REGION-02's copy predates the product's current file, including PERSIST-01's saved craft records. Adds `scriptControls`, so that a scenario turns and burns a craft with nobody aboard; `clientPlace`, with which the `single` policy puts an entity where it is drawn; and a `setPos` that keeps the saved record where a region puts the craft. |
| `spacemod/client/craft/CraftDrawing.java` (product) | a copy | Draws what the frame's plan says instead of each entity. |
| `region02/client/ClientSetup.java` | a copy | Connects this prototype's messages and panel. |
| `region02/client/SessionHud.java` | `rend05/client/SessionHud.java` | This session's panel and keys. |
| `region02/Transfer.java` | a copy with one added call | A floating player's new region frame has to leave ahead of the shift and teleport. |

## Commands

From the repository's root. In an agent's sandbox, set the Gradle home as the ExecPlan's Concrete Steps say and
add `--offline`.

    ./gradlew -p prototypes/REND-05 test runGameTestServer
    python3 -m unittest discover -s prototypes/REND-05/tools
    prototypes/REND-05/tools/session.sh --headless     # every step with a simulated viewer, no window
    prototypes/REND-05/tools/session.sh                # the session: see TEST-SESSION.md
    python3 -I prototypes/REND-05/tools/analyze.py <session directory>

`GRADLE_FLAGS` is passed to the script's Gradle calls.

In a running game, operators have:

    /rend05 scenario slow|edge|pass-50|pass-300|pass-3000|pass-15000|burn|crowd|unloaded
    /rend05 policy switch|single
    /rend05 projected on|off
    /rend05 session start [step] | pause | repeat | skip | mark

A scenario destroys the world's craft, saved ones included, removes the regions, places its own and seats the player who asked.
Policy (`single` at first) and projected motion (on at first) apply to the next scenario.
