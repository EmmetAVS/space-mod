# WORLD-01 planning spike

What the planner tried before writing the ExecPlan. A dedicated server without windows, simulated players, and a
block display in place of the craft. It says nothing about what a client draws or how long it takes to.

    ./gradlew -p prototypes/WORLD-01/planning/spike runServer -Pspike=handover     # about 1 minute
    ./gradlew -p prototypes/WORLD-01/planning/spike runServer -Pspike=terrain      # under 2 minutes, nothing else running

Results are the log lines with `SPIKE`. Runs of 2026-12-27 on the requester's machine (Apple M5 Pro, 24 GiB):

## `handover`: what the rider is sent, and in which tick

| Case | Same tick | Later |
| --- | --- | --- |
| Up, nothing extra | New world, position, 25 chunks | Never sent their own craft in the 130 ticks watched |
| Down, nothing extra | New world, position, 25 chunks | Craft and seat one tick later, because the spike updates the player's place in the chunk tracker every tick on the ground |
| Up and down, chunks sent ahead | New world, position, 49 chunks, craft, seat | Nothing removed or added again |

The work took the server 2 ms. A watcher near the craft is sent its removal or arrival in that same tick, riders included.

## `terrain`: does the ground keep up? (view distance 10, seed 1, height 1,000)

| Along the ground | Ticks in which the craft's own chunk did not run entities |
| --- | --- |
| 100 m/s, new terrain | 86 of 120 (the view was loaded to 7 chunks at the start, not 10) |
| 250 m/s, new terrain, a strip of chunks asked for 4 s ahead | 109 of 120, with one tick of 5.4 s |
| 250 m/s, the same track again | 81 of 120 |

Minecraft takes an entity away from every client while its chunk is in that state, so a rider would lose their craft.

Arriving from space above terrain never generated: the arrival chunks were ready after 1.1 to 1.9 s, and the whole
view after a further 5 to 8 s (six arrivals over two runs).

**Limits.** One run of each speed. An earlier version of the spike did not wait for the surroundings to load before
each speed; its figures along the ground (50 m/s: 59 of 160 ticks) are not used, its arrivals are. Measure again
before quoting any of this in the report.
