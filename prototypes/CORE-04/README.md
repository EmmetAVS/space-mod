# CORE-04 prototype: event search over intervals

Evidence for [the CORE-04 decision record](../../docs/decisions/CORE-04-trajectory-events-prediction.md). It is not product code, has no tests of its own and is not built by Gradle. CORE-07 implements event detection from the record and its own task spec, not by copying this file.

`EventSearchSpike.java` finds the instants at which a distance crosses a threshold, using only a trajectory's state at an instant and three conservative numbers per interval (nearest and farthest distance from the central body, and a bound on acceleration other than that body's point-mass gravity). It uses the real `core` providers: CORE-01's propagator, CORE-06's `FlightPath` and BODY-01's catalog.

## Run

From the repository root, with Java 21. `core` has no dependencies, so `javac` is enough:

    javac -d "$TMPDIR/core04/classes" $(find core/src/main/java -name '*.java')
    java -cp "$TMPDIR/core04/classes" prototypes/CORE-04/EventSearchSpike.java

A run takes under a minute. Event counts, call counts, instants and "agree" repeat exactly; timings do not.

"Calls" counts state evaluations and bound propagations together. "Agree" means the search found the same number of crossings as brute-force sampling (every 0.05 s tick, or every second in S6), each within one sampling step.

## Output

One run on an Apple M5 Pro, Temurin 21.0.13, single-threaded. Timings show orders of magnitude; they are not benchmarks.

    S1 crossing orbits, 2 km range             6 events      7058 calls      18.9 ms  tick sampling   6  agree
    S1 closest approach (20 s window)        t = 30000.000000 s, d = 300.000 m, 156 calls
    S2 co-orbiting, 2 km range, tidal         31 events     36414 calls      13.2 ms  tick sampling  31  agree
    S2 co-orbiting, 2 km range, no tidal      31 events    356114 calls      84.8 ms  tick sampling  31  agree
    S2 closest approach (6000 s window)      t = 2772.949218 s, d = 990.962 m, 1388 calls
    S3 atmosphere top (100 km)                31 events      6719 calls       2.2 ms  tick sampling  31  agree
    S3 surface (not reached)                   0 events         2 calls       0.0 ms  tick sampling   0  agree
    S3 apsides as roots of r.v (e = 0.038)    32 events    279793 calls      91.4 ms  tick sampling  32  agree
    S4 apsides as roots of r.v (e = 1e-6)    over budget (2000000 provider calls): no result
    S4 apsides as roots of r.v (e = 0)       over budget (2000000 provider calls): no result
    S5 powered arc, 199.9 km (during burn)     1 events       156 calls       2.0 ms  tick sampling   1  agree
    S5 powered arc, 100 km                     1 events       104 calls       0.1 ms  tick sampling   1  agree
    S5 powered arc, surface contact            1 events       110 calls       0.1 ms  tick sampling   1  agree
        exhaustion at 76.666667 s, inside the burn [10, 400) s
    S6 Earth craft, Moon, 66,000 km range      2 events      1042 calls       1.2 ms  1 s sampling   2  agree
    S6 Earth craft hits the Moon               2 events       994 calls       0.4 ms  1 s sampling   2  agree
    S6 lunar craft, Earth craft, 8,000 km      4 events      3675 calls       1.2 ms  1 s sampling   4  agree
    S7 S1 day in 24 spans                      6 events  identical as one span
    S7 S1 day in 1000 spans                    6 events  identical as one span
    S8 anchors shifted 1 us                    6 events  moved by the shift to within 0 us
    S8 anchors shifted 3 us                    6 events  moved by the shift to within 0 us
    S9 slow crossing near 587 s               63 sign changes over 194 us (every microsecond)
    S9 search with margin 0.0 m              1 answer(s) in 10 splits, 0 to 0 events, NOT the truth, 19450 calls
    S9 search with margin 1.0E-7 m           1 answer(s) in 10 splits, 63 to 63 events, = truth, 299334 calls
    S9 jitter of |r|, 400 km, after 10 min   5.6e-09 m
    S9 jitter of |r|, 400 km, after 30 days  1.9e-08 m
    S9 jitter of |r|, lunar distance, 5 days 5.4e-07 m
    S10 50 craft, with shell test             408 of 1225 pairs searched,   0 events,    490578 calls,   169.3 ms
    S10 50 craft, without shell test         1225 of 1225 pairs searched,   0 events,    993186 calls,   321.9 ms
    S11 S1 sampled once a second               2 events (6 exist)
    S11 first-order (speed) bound, S3         31 events    247624 calls
    S12 powered queries, 750 s of thrust     from scratch 0.01 ms, 40 backward 0.08 ms, 64 forward 0.06 ms

## What each case shows

- **S1.** Two low orbits meet for under half a second at a time. All six crossings are found. S11 shows that sampling once a second finds only two of them.
- **S2.** Two craft flying together. A gravity-gradient ("tidal") bound on their relative acceleration needs about a tenth of the work, with the same answer.
- **S3, S4.** Thresholds on one craft's distance from Earth work well. Apsides found as roots of `r·v` are costly even when well posed, and fail on near-circular and circular orbits.
- **S5.** The same search covers a CORE-06 powered arc, split at burn start, propellant exhaustion and burn end. Its distance bounds come from the state at the interval's midpoint; where that gives no bound, the interval is halved.
- **S6.** Pairs about different bodies, compared in Earth's frame with the accelerations summed. A craft about Earth passes through the Moon, which its own gravity model ignores: the geometry is still found.
- **S7, S8.** Splitting a day into 24 or 1,000 spans changes nothing; shifting the anchors by a microsecond or three shifts every crossing by exactly that.
- **S9.** The important failure. Computed states jitter by a few nanometres, so a crossing at 17 micrometres a second changes sides 63 times. An exclusion test with no margin finds **none** of them: each one-microsecond enclosure is narrower than the jitter. With a margin above the jitter the search returns exactly the 63 sign changes that evaluating every microsecond returns, for every split. The jitter grows with the distance from the central body, so the margin must too.
- **S10.** Fifty craft, every pair, one day. Skipping pairs whose altitude ranges cannot meet halves the time.
- **S11.** The two rejected alternatives, measured: coarse sampling, and a first-order (speed only) bound, which needs 37 times the calls of the second-order one on the S3 atmosphere case (247,624 against 6,719).
- **S12.** The query patterns a search makes on a powered path, including backwards ones that re-integrate, cost well under a millisecond.

## Limits

The search here has no work limit on S1 to S9 beyond the call budget, handles no provider failures, and takes the powered path's thrust bound from the case's known engine. The margin of S9 is used only in S9; the other cases cross their thresholds fast enough that a one-microsecond step dwarfs the jitter. Sampling and the search use the same providers, so agreement says nothing about physical accuracy.
