# PLAT-07 planning prototype

Evidence for [PLAT-07's ExecPlan](../../docs/exec-plans/active/PLAT-07-reusable-ingame-tests.md). Not product code and not part of the root build. `Probe` puts two simulated players into two craft that close at 2 m/s and writes the server's state down in every tick; `probe.py` builds it, starts the game without Gradle and compares clocks.

    . the environment of the ExecPlan's Concrete Steps
    python3 prototypes/PLAT-07/probe.py --rate 100                         # this worktree's product
    python3 prototypes/PLAT-07/probe.py --rate 100 --product f995435^1     # main from before REGION-04
    python3 prototypes/PLAT-07/probe.py --rate 100 --jobs 4                # four servers at once
    python3 prototypes/PLAT-07/probe.py --client 45                        # how far a client gets

Results, 2026-12-30, Apple M5 Pro, Temurin 21, in an agent's sandbox:

| Question | Answer |
| --- | --- |
| Can the launcher start the server without Gradle? | Yes, from a file that a Gradle task writes. 60 s of game time (1,200 ticks at 100 a second), start and stop included, took 20 s. |
| Do Python's `time.monotonic_ns` and Java's `System.nanoTime` read one clock? | Yes on macOS: 0.1 to 0.6 ms apart when compared through the wall clock, which has a resolution of 1 ms itself. |
| Can one build of the tool run with an older product? | Yes. Compiled against the current product and run with `eb3a20c`, which has no regions, the regions channel ended with a `NoClassDefFoundError` that was caught, and the clock, craft and players were recorded. |
| What does recording cost? | Clock, craft, players and regions in every tick: 34 µs a tick alone, 132 to 155 µs with four servers at once. |
| How large are recordings? | 540 kB for those 1,200 ticks. Two things drawn in every frame at 120 frames/s for 10 minutes would be about 10 MB, and picking one second out of that takes Python 0.1 to 0.2 s. |
| Can a client start here? | It is started correctly without Gradle and stops at the window, which the sandbox refuses. Everything that needs a window needs the requester. |
| Can the tool be compiled without the mod and still run its sessions? | Yes. `src/tool` is a mod of its own that is compiled without the product. It finds `plat07.NamedSession`, which is in another mod and uses the product, by its name. |

[FEATURES.md](FEATURES.md) lists what the earlier sessions could do.
