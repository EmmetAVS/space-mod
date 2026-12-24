# REGION-04 planning prototypes

Evidence for [REGION-04's ExecPlan](../../docs/exec-plans/active/REGION-04-local-region-manager.md). Not product code, and nothing in the root build includes it.

## 1. What a killed server leaves (`Probe`, `Held`, `EntityStorageMixin`)

A standalone build of the product with one mixin added. Each case is a real dedicated server that saves everything, does one thing, runs for 13 s and ends its process with `Runtime.halt`; then a second server on the same world counts what is there. Slot A is at x 100,000 and slot B at x −100,000.

    ./gradlew -p prototypes/REGION-04 writeServerLaunch
    python3 prototypes/REGION-04/tools/probe.py --jobs 7 block chunks chunks-both-unload held held-saved held-both-unload held-both-unload-saved
    python3 prototypes/REGION-04/tools/probe.py --jobs 4 adopt adopt-stale adopt-unwritten adopt-chunk-first
    python3 prototypes/REGION-04/tools/probe.py --jobs 1 costs costs-things        # alone: they measure time

About a minute, then 25 s. Results, 2026-12-23, Apple M5 Pro, Temurin 21:

| Case | What happened after the last save | After the restart |
| --- | --- | --- |
| `block` | A block was placed at A | The block is in the chunk file. The universe file is 13 s older and knows nothing of it. |
| `chunks` | An item and a cow with a chicken on it moved from A to B, saved by Minecraft in chunks. A unloaded, B stayed loaded | **All three are gone**: A was written without them, B not at all |
| `chunks-both-unload` | The same, and B unloaded too | Once each, at B |
| `held` | The same move, with the things kept out of the chunk files and in one file of our own | Once each, at A: the place of the last save |
| `held-saved` | The same, with our file written after the move | Once each, at B |
| `held-both-unload`, `held-both-unload-saved` | The same two, and B unloaded | Once each, at A; once each, at B |
| `adopt` | Things that Minecraft had saved in A's chunk were taken over and moved to B; A unloaded, and our file was written just before A's chunk was | Once each, at B |
| `adopt-stale` | The same, but A stayed loaded, so its chunk file kept the old copies | Once each, at B; the copies at A were refused |
| `adopt-unwritten` | The same, and our file was not written either | Once each, at A |
| `adopt-chunk-first` | As `adopt`, without writing our file first | **All three are gone** |

`costs-things`: writing 10,000 things that are not loaded takes 0.6 to 0.7 ms on the server thread and 57 to 88 ms of writing (1,000: under 0.4 ms and 9 to 19 ms). They were much alike, so they compressed unusually well.

`costs`: `Universe.flush` (write the file now, on the server thread) with 1,000 craft: 12 to 36 ms over two runs, mostly 12 to 17. A place never loaded before runs entities 1 to 17 ticks (52 to 816 ms) after being asked for, without the server thread waiting.

## 2. Keeping pace (`keep_pace.py`)

Replays what a flying player's client does each tick. Drift from a craft after 60 s without touching a key, by the craft's speed in the region:

| m/s | Minecraft as it is | Braking towards the craft's velocity (REGION-03 §6) | Own velocity kept relative to the craft |
| --- | --- | --- | --- |
| 0.01 | 0.6 m | 0.6 m | 0 |
| 0.05 | 3.0 m | 3.0 m | 0 |
| 0.1 | 6.0 m | 0 | 0 |
| 2 | 119 m | 0 | 0 |

`LivingEntity.aiStep` sets every velocity component below 0.003 blocks a tick (0.06 m/s) to zero, before the player moves.

## 3. Left beside a station (`study/LeftBeside.java`)

Something at rest beside a station in a 400 km orbit, left to coast on its own orbit: distance from its place.

    ./gradlew :core:classes
    java -cp core/build/classes/java/main prototypes/REGION-04/study/LeftBeside.java

| At rest | 10 min | 1 h | 8 h | 24 h |
| --- | --- | --- | --- | --- |
| 2 m up | 1 m | 30 m | 190 m | 590 m |
| 5 m up | 2 m | 75 m | 475 m | 1,476 m |
| 5 m ahead | 1 m | 8 m | 3 m | 9 m |
| 10 m up | 5 m | 150 m | 951 m | 2,952 m |
| 10 m ahead or sideways | 2 m | 16 m | 7 m | 19 m |
| 32 m up | 15 m | 480 m | 3,043 m | 9,447 m |
| 32 m ahead | 7 m | 51 m | 21 m | 60 m |
| 100 m up | 47 m | 1,500 m | 9,510 m | 29,521 m |
