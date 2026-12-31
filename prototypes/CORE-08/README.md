# CORE-08 planning prototype

Evidence for the CORE-08 task spec and ExecPlan. Nothing here is product code or part of the Gradle build.

`BurnFit.java` turns an instantaneous change of velocity into one finite burn. `Lambert.java` solves Lambert's problem (Izzo's method). `Search.java` finds the cheapest rendezvous for each part of a range of departures. The other classes measure them.

Run from the repository root with JDK 21:

    prototypes/CORE-08/run.sh <probe> [arguments]

| Probe | Arguments used | What it shows |
| --- | --- | --- |
| `Burns` | `300 1900 wide` (also seeds 2900, 3900) | How far a fitted burn ends from the intended path, by the angle it covers |
| `Chains` | `3000`, `3000 sun` | A tiny burn up to 40 orbits after a large one |
| `LambertCheck` | `100000` | Two textbook examples; the miss at arrival over eight families of transfers |
| `Windows` | `36` | The search on 13 representative rendezvous, against a grid 3 to 8 times finer |
| `RandomWindows` | `400@70000 0.75 3 36 6` | The same on random requests: count@first case, largest eccentricity, how much finer, steps per orbit, threads. `JAVA_TOOL_OPTIONS=-Delongated=true` makes the craft's orbit very elongated |
| `Turns` | | What more turns save, from every starting position in the same and in another orbit |
| `Limit` | `0.75 34 34 340 36` | Time of a search at the limit of the specified range |
| `Rendezvous` | | Search, both burns, flight: distance from the target at the end and 90 minutes later |
| `Reference` | | Closed forms and Lambert values quoted in the spec |

Each takes at most about a minute. Seeds are fixed, so results repeat. System properties `seeds`, `apart`, `noprune`, `noclamp` (search) and `nosettle` (burn fit) change details for comparison.

## Results (2026-12-26, Apple M5 Pro)

**Burns.** Over random orbits about the Earth, the Moon and the Sun, speeds of 0.2 to 2.5 times circular, changes from 0.01 m/s to 1.5 times the circular speed and at most 1.6 times the exhaust velocity:

| Angle covered by the burn | Found | Worst position | Worst velocity | Most extra Δv |
| --- | --- | --- | --- | --- |
| up to 0.5 rad | all 15,226 | 6 mm | 7e-6 m/s | 1.4 % |
| 0.5 to 0.7 rad | all 1,797 | 3 mm | 4e-6 m/s | 8 % |
| 0.7 to 1 rad | 98 % | 13 cm | 7e-4 m/s | 12 % |

About 55 path evaluations and 2 to 5 ms each. The burn always contained the node's instant.

**Leftovers.** A burn starts on a whole microsecond, which leaves up to half a microsecond times Δv in position. Left alone it changes the period and grows: 27 cm within 20 orbits, and 9 % of tiny second burns could then not be fitted. Choosing the final velocity for the right period (`settle`) leaves 3 mm within 40 orbits of the Earth and 0.7 m, the rounding of `double`, about the Sun. A first version of that step assumed the response to the throttle and left 579 km about the Sun.

**Lambert.** Worst miss 2.3e-9 of the distance, usually below 1e-10, up to 49 turns. About 0.3 µs each. For zero turns and directions within about 0.01° of each other the iteration sometimes finds no root although there is one; the product needs a bracketed fallback.

**Search.** 5,300 parts of random requests, 1,300 of them for very elongated orbits: at worst 1.6 % dearer than the finer grid, two over 0.1 %, and the best of a request never measurably dearer. Typical searches take 0.05 to 0.2 s; one of 34 by 34 periods in 340 parts takes 39 s.

**Turns.** Dearest starting position in the same 400 km orbit, by the longest flight allowed:

| Periods | 1.2 | 2.2 | 4.2 | 8.2 | 16.6 (a day) | 34 (two days) |
| --- | --- | --- | --- | --- | --- | --- |
| Δv (m/s) | 12,745 | 2,455 | 1,041 | 428 | 151 | 74 |

**Flown.** Seven of eight Earth and Moon rendezvous, and a Mars-like one about the Sun, end within 1 mm of the target. The eighth has an engine far too weak (a first burn of about two hours) and is refused.
