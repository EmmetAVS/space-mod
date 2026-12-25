# CORE-14 planning prototype

Evidence for the CORE-14 task spec and ExecPlan. Nothing here is product code or part of the Gradle build.

`LongCoast.java` is the method: the orbit through a saved state is worked out once in double-double arithmetic (about 31 digits) relative to its periapsis; each query removes whole periods in double-double and solves the rest in `double`. `DD.java` is the engine's own double-double number, lifted out of `PreciseLeg`. `Ref.java` is the reference: classical anomaly differences in 100-digit decimal arithmetic, sharing no formula or code with either.

Run from the repository root with JDK 21; `THREADS` limits the worker threads:

    prototypes/CORE-14/run.sh <probe> [arguments]

| Probe | Arguments used | What it shows |
| --- | --- | --- |
| `Reproduce` | `1,100,1000`, `5,10,285` | Error after some years: 30-day hops, one call, the prototype |
| `Sweep` | `12000`, `12000 1e-4` | Error by family of orbits at any time up to 2^63 µs; the second goes deep inside the body |
| `Range` | `60000 1e-2 2e20 10 1.5e13 scale` | Error over the proposed limit across the supported range |
| `Range` | `40000 4e12 1.4e20 8e5 1.5e13 radial` | The same for straight falls and climbs, at rest included |
| `Climb` | `smooth 1200 6000`, `error 150 1000` | The worst a targeted search can reach |
| `Smooth` | `60000` | CORE-11's S1 and S2 by family |
| `NearRadial` | `6000` | Where the near-radial failure sets in |
| `Misc` | | Change to existing saves, apsis times, rough cost |
| `Bodies` | | Drift of the catalog's Earth and Moon |
| `search` | `old`, `new` | Event searches with the classes on `main`, and with one segment for each coast (`search/`) |

Each takes well under two minutes.

## Results (2026-12-24)

Worst position error in metres over 200 random orbits:

| Orbit | Hops, 100 y | Hops, 1,000 y | One call, 1,000 y | Prototype, 1,000 y |
| --- | --- | --- | --- | --- |
| Earth 400 km | 1.06 | 41.9 | 0.165 | 6e-9 |
| Earth 400 × 35,786 km | 1.03 | 40.0 | 0.393 | 2e-8 |
| Geostationary | 0.52 | 15.3 | 0.085 | 5e-8 |
| Earth 400 × 400,000 km | 2.70 | 94.5 | 1.26 | 1.5e-7 |
| Moon 100 km | 0.11 | 1.96 | 0.036 | 3e-9 |
| Sun 1 au | 4.57 | 124 | 0.75 | 1.6e-4 |
| Sun 0.05 × 5 au | 26.6 | 10,200 | 59.5 | 2.9e-4 |

The roadmap's figures of 2026-12-23 (67, 110, 18, 3 and 700 m for hops; 0.18, 0.28, 0.09, 0.03 and 0.83 m for one call) come from other random orbits. One call agrees closely. Hops agree in size, except that the Sun's 700 m was not reached; the worst of 200 depends on the draw.

- **Any time up to 2^63 µs**, periapsis from half a body radius: at most 19 u of the distance (u = 2^-53) in every family of eccentricity, from 0 to 10. Largest absolute errors: 3 µm for ordinary Earth orbits, 2.3 mm for ordinary solar orbits, 1.7 m for barely bound solar orbits far beyond 10^14 m, 4.3 km for escapes at about 6 × 10^18 m.
- **Fraction of the proposed limit:** 0.104 at worst over the supported range, 0.099 for radial paths, 0.142 in the targeted search.
- **Smoothness:** 52 of the 2,048 allowed, in the targeted search and in random sampling.
- **Where the limit fails:** with μ/r² above about 10^10 m/s², reached only within metres to kilometres of a point mass, the last digits of a double-double period matter. Hence the time scale of 100 s in the spec.
- **Near-radial failure:** within 23 µs of the exact instant. **Apsides:** within 0.5 µs at up to 146,000 years.
- **Cost** (a timing loop, not JMH): a query 170 to 225 ns, preparing an orbit 1.1 to 1.3 µs, `ExactPropagation` 460 to 570 ns.
- **Event searches** find the same events. Checksums differ after months by the drift that hops add. A year above the atmosphere costs 6 evaluations instead of 30; a year of 1,721 crossings 419,543 instead of 409,005.
