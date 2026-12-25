# REGION-03 study: the interaction rule

Evidence for [REGION-03](../../docs/tasks/REGION-03-local-regions.md). It is arithmetic on the real orbit code: no Minecraft, no product code, no tests, not built by Gradle. It uses `core`, the mod's `CoastingOrbit`, REGION-02's scenarios and decisions, and CORE-07's `EventSearch`.

## Run

From anywhere, with Java 21 (`JAVA_HOME`, or Temurin 21 in its usual macOS place):

    prototypes/REGION-03/run.sh

It takes about 15 seconds. Everything except the timings in H repeats exactly.

## The rule studied

`v` is the server's view distance in chunks. The **gap** between two craft is the distance between their centres less both bounding radii. Craft share a region once the gap is at most `merge = max(16 v + 32, 96)` metres and coasting on keeps it there for the next 20 s. They part when it exceeds `split = merge + 128`.

## Output

Apple M5 Pro, Temurin 21, 2026-12-23.

    A. The rule, by the server's view distance (gap between bounding spheres, m)
      view  2: tracked to  32, merge  96, split 224, head-on pass merges below 11.2 m/s, slow contact covered to  4.8 m/s
      view  4: tracked to  64, merge  96, split 224, head-on pass merges below 11.2 m/s, slow contact covered to  4.8 m/s
      view 10: tracked to 160, merge 192, split 320, head-on pass merges below 20.8 m/s, slow contact covered to  9.6 m/s
      view 16: tracked to 256, merge 288, split 416, head-on pass merges below 30.4 m/s, slow contact covered to 14.4 m/s
      view 32: tracked to 512, merge 544, split 672, head-on pass merges below 56.0 m/s, slow contact covered to 27.2 m/s
    B. A pair a constant distance apart along one 400 km orbit, two orbits, distances 150 to 400 m in steps of 1 m
      inclination  0.0: separate horizontal/vertical limits: no pair changes more than once; one distance: at most 0 changes
      inclination 23.4: separate horizontal/vertical limits: no pair changes more than once; one distance: at most 0 changes
      inclination 52.0: separate horizontal/vertical limits: no pair changes more than once; one distance: at most 0 changes
      inclination 75.0: separate horizontal/vertical limits: no pair changes more than once; one distance: at most 0 changes
      inclination 90.0: separate horizontal/vertical limits: pairs 224 to 230 m apart change region up to 8 times; one distance: at most 0 changes
    C. REGION-02's scenarios: M merge, S split. First column: REGION-02's limits (criterion off); then the new rule (criterion on) by view distance
      approach        MS        2:MS       4:MS      10:MS      16:M       32:M
      rejoin          SM        2:MS       4:MS      10:MSM     16:M       32:M
      rejoin-through  SM        2:MS       4:MS      10:MSM     16:MSM     32:M
      oscillate       M         2:none     4:none    10:M       16:M       32:M
      oscillate-wide  MSMSMS    2:none     4:none    10:MSMSMS  16:M       32:M
      swarm           MMM       2:none     4:none    10:MMM     16:MMM     32:MMM
      chain           MMSS      2:none     4:none    10:MMSS    16:MM      32:MM
      flyby           MS        2:none     4:none    10:none    16:none    32:MS
      depart                    2:-        4:-       10:-       16:-       32:-
      depart-scripted SM        2:-        4:-       10:-       16:-       32:-
    D. Coasting pairs that touch at up to merge/20 s, 4,000 random contacts for each view distance: seconds spent in one region before contact
      view  2, contact up to  4.8 m/s: never in one region 0, shortest 20 s (600 s is the most looked at)
      view  4, contact up to  4.8 m/s: never in one region 0, shortest 20 s (600 s is the most looked at)
      view 10, contact up to  9.6 m/s: never in one region 0, shortest 20 s (600 s is the most looked at)
      view 16, contact up to 14.4 m/s: never in one region 0, shortest 20 s (600 s is the most looked at)
      view 32, contact up to 27.2 m/s: never in one region 0, shortest 20 s (600 s is the most looked at)
    E. Arriving at speed and braking at 20 m/s2 to touch at 3 m/s: seconds in one region before contact (straight line)
      view  2:  from   5 m/s 19.20 s  from  10 m/s  9.70 s  from  20 m/s  0.15 s  from  50 m/s  0.15 s  from 100 m/s  0.15 s
      view  4:  from   5 m/s 19.20 s  from  10 m/s  9.70 s  from  20 m/s  0.15 s  from  50 m/s  0.15 s  from 100 m/s  0.15 s
      view 10:  from   5 m/s 38.40 s  from  10 m/s 19.30 s  from  20 m/s  9.95 s  from  50 m/s  0.40 s  from 100 m/s  0.40 s
      view 16:  from   5 m/s 57.60 s  from  10 m/s 28.90 s  from  20 m/s 14.75 s  from  50 m/s  0.65 s  from 100 m/s  0.65 s
      view 32:  from   5 m/s 108.80 s  from  10 m/s 54.50 s  from  20 m/s 27.55 s  from  50 m/s 11.95 s  from 100 m/s  1.30 s
    F. The merge instant from CORE-07's range crossings and from checking every tick
      200 random passes, 86 merge, 200 agree to the tick
    G. One craft thrusting for 60 s, recentred past 64 blocks and at most every 2 s
       1 m/s2:  5 jumps, longest  64 blocks, fastest native motion  11 m/s
       5 m/s2: 11 jumps, longest  65 blocks, fastest native motion  26 m/s
      20 m/s2: 23 jumps, longest  65 blocks, fastest native motion  51 m/s
      40 m/s2: 30 jumps, longest  80 blocks, fastest native motion  80 m/s
      60 m/s2: 30 jumps, longest 120 blocks, fastest native motion 120 m/s
    H. Cost of checking every craft against ten regions directly, each tick, one thread
        50 craft: 0.024 ms a tick
       200 craft: 0.060 ms a tick
      1000 craft: 0.316 ms a tick

## Reading it

- **B.** The craft stay the same distance apart; only the direction between them turns. With REGION-02's separate limits (merge at 192 m horizontally and 128 m vertically, split at 320 and 224), a pair can merge at up to 230.8 m but split from 224 m, so the turning alone changes its region. That needs an orbit inclined by more than about 76°, so the band is narrow. One distance has no such band at any inclination.
- **C.** `10:` should match the first column, except `flyby`, which the 20 s criterion is meant to remove. It does. `rejoin` and `rejoin-through` show an extra first `M` because this study counts craft that start together as a merge. The scenarios keep REGION-02's distances, so at other view distances they start inside, or never reach, the merge distance.
- **D.** Looks backwards from the moment of contact. A pair closing at `u` stays within the merge distance for at least `merge / u` after touching, which is 20 s or more when `u` is at most `merge / 20`.
- **E.** The worst case for the 20 s criterion: it predicts a coast, and this pilot does not coast. The craft still share a region before they touch, but only just.
- **F.** For coasting craft the rule is the first CORE-07 range entry whose exit is at least 20 s later.
- **G.** One-dimensional; the placeholder craft reaches about 20 m/s².

## Limits

The scenarios with thrust (`depart`) are not replayed. Bounding spheres stand for hulls. E and G are straight-line arithmetic without gravity. Nothing here shows what a player sees.
