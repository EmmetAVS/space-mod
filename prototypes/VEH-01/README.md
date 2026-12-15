# VEH-01 vehicle prototype

Prototype code for roadmap node VEH-01. It is evidence for
[`docs/decisions/VEH-01-flight-representation.md`](../../docs/decisions/VEH-01-flight-representation.md),
not part of the product: a standalone Gradle build that nothing else includes.

From the repository root, with `JAVA_HOME` set to a Java 21 JDK:

    ./gradlew -p prototypes/VEH-01 build
    ./gradlew -p prototypes/VEH-01 runGameTestServer
    python3 -m unittest discover -s prototypes/VEH-01/tools

[`TEST-SESSION.md`](TEST-SESSION.md) is the multiplayer test session.

## Commands (server, operator)

| Command | Effect |
| --- | --- |
| `/veh01 build <200\|2000\|10000\|50000>` | Places a test hull at the caller's position |
| `/veh01 capture <from> <to>` | Turns the blocks in the box into a craft |
| `/veh01 spawn <size>` | Both of the above |
| `/veh01 list` | Crafts, their numbers and riders |
| `/veh01 board <player> <craft> <seat>` | Seat 0 is the pilot's |
| `/veh01 leave <player>` | |
| `/veh01 move <craft> linear <vx> <vy> <vz>` | Metres per second |
| `/veh01 move <craft> spin <ax> <ay> <az> <degreesPerSecond>` | World axis |
| `/veh01 move <craft> orient <yaw> <pitch> <roll>` | Turns at once |
| `/veh01 move <craft> stop` | |
| `/veh01 sync <craft> <s1\|s2>` | Position packets, or a motion description |
| `/veh01 demo <craft>` | Fixed 60-second motion sequence |
| `/veh01 perf <label>` | Mean server tick time over 30 seconds, to the log |
| `/veh01 remove <craft>` | |
| `/veh01 displays <count>`, `displays spin <deg/s>`, `displays remove` | Comparison: one block-display entity per block |

`<craft>` is a number or `all`. The client command `/veh01rec start <label>` and `stop` records a row per frame.

A hand-built craft gets a seat wherever stairs stand on a gold block.
