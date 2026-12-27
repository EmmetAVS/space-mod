# CORE-08 planning prototype

Evidence for the CORE-08 task spec and ExecPlan. Nothing here is product code or part of the Gradle build.

`BurnFit.java` turns an instantaneous change of velocity into one finite burn. `Lambert.java` solves Lambert's problem (Izzo's method). `Search.java` finds the cheapest rendezvous for each part of a range of departures. The other classes measure them.

Run from the repository root with JDK 21:

    prototypes/CORE-08/run.sh <probe> [arguments]

| Probe | Arguments used | What it shows |
| --- | --- | --- |
| `Burns` | `500 100 wide` (also seeds 200, 300) | How far a fitted burn ends from the intended path, by the angle it covers |
| `Chains` | `1500` | A tiny burn up to 20 orbits after a large one |
| `LambertCheck` | `200000` | Two textbook examples; the miss at arrival over eight families of transfers |
| `Windows` | `36` | The search on 13 representative rendezvous, against a grid 3 to 8 times finer |
| `RandomWindows` | `500@20000 0.7 3 36 6` | The same on random requests: count@first case, largest eccentricity, how much finer, steps per orbit, threads |
| `Limit` | `0.7` | Time of a search at the limit of the specified range |
| `Rendezvous` | | Search, both burns, flight: distance from the target at the end and 90 minutes later |
| `Reference` | | Closed forms and Lambert values quoted in the spec |

Each takes at most about a minute. Seeds are fixed, so results repeat. System properties `seeds`, `apart` (search) and `nosettle` (burn fit) switch details off for comparison.

## Results (2026-12-26, Apple M5 Pro)

**Burns.** Over random orbits about the Earth, the Moon and the Sun, speeds of 0.2 to 2.5 times circular, changes of 0.01 m/s to 1.5 times the circular speed:

| Angle covered by the burn | Found | Worst position | Worst velocity | Most extra Δv |
| --- | --- | --- | --- | --- |
| up to 0.5 rad | all (about 25,000) | 7 mm | 6e-6 m/s | 1.5 % |
| 0.5 to 0.7 rad | all | 17 mm | 2.5e-5 m/s | 6 % |
| 0.7 to 1 rad | 98 % | 14 mm | 1.6e-4 m/s | 13 % |

About 50 path evaluations and 2 to 5 ms each. The burn always contained the node's instant.

**Leftovers.** A burn starts on a whole microsecond, which leaves up to half a microsecond times Δv in position. Left alone it changes the period and grows: up to 27 cm within 20 orbits, and 9 % of tiny second burns could then not be fitted. Choosing the final velocity for the right period (`settle`) keeps it under 4 mm, and every second burn within the spec's range is found.

**Lambert.** Worst miss 2.3e-9 of the distance, usually below 1e-10, up to 20 turns. About 0.3 µs each. For zero turns and directions within about 0.01° of each other the iteration sometimes finds no root although there is one; the product needs a bracketed fallback.

**Search.** 1,000 random requests, 5,000 parts: at worst 0.32 % dearer than the finer grid, and the best of a request never measurably dearer. With 40 starting points for each part instead of 120, 3 of 750 parts were 0.1 % to 12 % dearer. Typical searches take 0.05 to 0.5 s; one at the limit of the range 6.5 s.

**Flown.** Seven of eight Earth and Moon rendezvous, and a Mars-like one about the Sun, end within 1 mm of the target. The eighth has an engine far too weak (a first burn of about two hours) and is refused.
