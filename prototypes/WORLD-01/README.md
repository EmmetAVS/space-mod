# WORLD-01 prototype: crossing between a surface dimension and space

Takes the placeholder craft and its riders from the Overworld to the space dimension at 3 km and back, and hides what
Minecraft shows meanwhile. Not product code. The requirements are in
[the task spec](../../docs/tasks/WORLD-01-surface-to-space.md); the design and its history are in the
[ExecPlan](../../docs/exec-plans/active/WORLD-01-surface-to-space.md).

It is built on the product's sources at commit `0e4869da7e01d3db5f4f7ee8ba65e14d46767587`, which the build takes from
Git (`gradle.properties`), so that work landing on `main` does not change what was measured.

## What is where

| Path | Holds |
| --- | --- |
| `src/main/java/world01/math/` | Logic without Minecraft classes: the mapping between a place on the ground and an orbit, the rule for crossing, the scenarios and their pilots, when the held picture ends. |
| `src/main/java/world01/server/` | `Flight` moves the craft, `Crossing` makes one crossing, `Bundles` sends it as one, `Regions` places craft in space, `Waits` keeps the server from waiting for terrain. |
| `src/main/java/world01/client/` | The three ways of showing a crossing, the surface's sky in space near the ground (`SurfaceSky`), riders drawn whenever their craft is (`Riders`), graphics buffers made only when used (`LeanBuffers`), the frame recorder, the panel and keys, the pictures at 3 km. |
| `src/main/java/world01/session/` | The session's steps and runner. |
| `src/main/java/world01/check/`, `FakeClient` | What the tools start on real servers with simulated players. |
| `src/main/java/world01/mixin/` | Changes to Minecraft; each says why. |
| `src/main/java/spacemod/` | Replaced product files, see below, and `Place`, `CrossingAccess` and `PlaceGameTests`, which are new. |
| `tools/` | Everything that is run, see below. `delayproxy.py` is REGION-02's. |
| `results/` | What the tools found: restarts, terrain, the analyses of the sessions. |
| `planning/` | The planner's spike. |

## Replaced product files

Changes are marked `WORLD-01`.

| File | Why |
| --- | --- |
| `spacemod/universe/CraftRecord.java` | Holds one `Place` (side, position, velocity, attitude, orbit, region) instead of single fields, so that a crossing is one assignment and no save can hold half of it; and the link between craft that cross together. |
| `spacemod/universe/UniverseFile.java` | Writes and reads both sides. |
| `spacemod/client/craft/CraftDrawing.java` | Draws a craft beyond the render distance nearer and as much smaller, so that it is seen from the ground as a point that grows. |
| `spacemod/craft/CraftPresence.java` | Shows a craft in the dimension of its side. |
| `spacemod/craft/CraftEntity.java` | On the surface it is moved by `Flight`, ticks where terrain is not ready, stays known to its riders there, is not saved with a chunk, and can hand its riders over without releasing their seats. |
| `data/spacemod/dimension_type/space.json` | Blocks from y −384 to 639, as REGION-04 will have it. |
| `assets/spacemod/shaders/core/celestial_earth.fsh` | The clouds, a shell without thickness 8 km up, fade out near the viewer's own height, or they would jump from above to below in one frame. |
| `META-INF/neoforge.mods.toml` | Names the prototype's mixins. |

## Commands

From the repository's root. In an agent's sandbox, set the Gradle home as the ExecPlan's Concrete Steps say and add
`--offline`. The tools start servers themselves, side by side, from what `writeServerLaunch` writes.

    ./gradlew -p prototypes/WORLD-01 test writeServerLaunch
    ./gradlew -p prototypes/WORLD-01 runAudit            # applies the client's mixins, without a window
    python3 prototypes/WORLD-01/tools/gametests.py       # the product's GameTests and the prototype's, in parallel
    python3 prototypes/WORLD-01/tools/scenarios.py       # every scenario, checked every tick
    python3 prototypes/WORLD-01/tools/restarts.py        # riders who leave, servers that stop or are killed
    python3 prototypes/WORLD-01/tools/terrain.py base    # how fast terrain keeps up; alone on the machine, half an hour
    python3 -m unittest discover -s prototypes/WORLD-01/tools
    python3 prototypes/WORLD-01/tools/clouds.py          # the picture around the drawn clouds, 8 km up; needs clang++
    prototypes/WORLD-01/tools/session.sh --headless      # every step of the session, no window
    prototypes/WORLD-01/tools/session.sh                 # the session: see TEST-SESSION.md
    python3 prototypes/WORLD-01/tools/analyze.py <session directory>

`gametests.py` runs a test that failed once more by itself, and says so: some of the product's tests are sensitive to
a busy machine.

In a running game, operators have:

    /world01 scenario up|down|loop|slanted-up|slanted-down|early|apart-up|apart-down|ground|together|climb|orbit|orbit-together [speed]
    /world01 way vanilla|clear|hold
    /world01 lean true|false
    /world01 limits <up, m> <early up, m> <along the ground, m/s> <down, m>

A scenario destroys the world's craft, places its own near x 0, z 0, and seats the first two players.
