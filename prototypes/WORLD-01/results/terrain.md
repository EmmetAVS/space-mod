# How far terrain keeps up (spec R8)

Written by `tools/terrain.py`. One craft, one simulated rider, 10 s of level flight after the whole view had
been sent and nothing was left to do; one server at a time, on mains power. Median of the runs,
with the range in brackets. *New* terrain has never been made; *made* terrain was finished before, is on disk and not loaded.

- *not running*: share of ticks in which the craft's own chunk ran no entities. Without a remedy, Minecraft
  then takes the craft away from its riders' clients.
- *not sent*: share of ticks in which the rider did not have the chunk they were in.
- *ahead*: metres of terrain the rider had ahead of the craft at the end of the 10 s.
- *craft lost*: share of ticks in which the rider's client had no craft.
- *stood waiting*: how long in all the whole server stood still for a chunk during those 200 ticks.

## View 10 (3 runs)

| m/s | terrain | not running, % | not sent, % | ahead, m | craft lost, % | server stood waiting, s | longest tick, ms |
|---|---|---|---|---|---|---|---|
| 25 | new | 0 | 0 | 178 (178–179) | 0 | 0.3 | 280 (245–332) |
| 50 | new | 0 | 0 | 172 (154–173) | 0 | 0.0 | 18 (16–20) |
| 100 | new | 0 | 0 | 50 (49–73) | 0 | 0.1 (0.1–0.3) | 136 (71–167) |
| 150 | new | 41 (12–67) | 23 (0–44) | 1 (1–11) | 0 | 0.0 | 20 (17–22) |
| 200 | new | 83 (82–86) | 82 (74–86) | 0 | 0 | 0.0 | 49 (18–50) |
| 250 | new | 89 (89–90) | 88 | 0 | 0 | 0.0 | 17 (14–20) |
| 25 | made | 0 | 0 | 183 | 0 | 0.0 | 12 (12–16) |
| 50 | made | 0 | 0 | 180 | 0 | 0.0 | 17 (16–18) |
| 100 | made | 0 | 0 | 174 (174–175) | 0 | 0.0 | 21 (21–22) |
| 150 | made | 0 | 0 | 161 (154–165) | 0 | 0.0 | 20 (20–21) |
| 200 | made | 0 | 0 | 65 (64–66) | 0 | 0.1 | 84 (75–87) |
| 250 | made | 25 (24–27) | 23 (22–23) | 0 | 0 | 0.0 | 16 (14–18) |

Arriving straight down at 2.5 km over new terrain, then braking to hover 100 m above it:

| m/s | arrival chunks ready after asking, s | flown on past the limit, s | whole view there after the crossing, s | height above ground then, m | crossing, server ms |
|---|---|---|---|---|---|
| 50 | 0.70 (0.70–0.75) | 0.00 | 6.3 (6.1–7.7) | 1967 (1804–1995) | 4.3 (3.4–8.1) |
| 100 | 0.85 (0.75–1.05) | 0.00 | 6.5 (6.3–8.2) | 1626 (1314–1651) | 2.0 (1.6–2.0) |
| 150 | 0.90 (0.90–0.95) | 0.00 | 6.9 (6.7–8.8) | 1227 (917–1270) | 1.7 (1.5–1.9) |
| 200 | 0.90 (0.80–0.90) | 0.00 | 6.5 (6.3–8.6) | 1156 (843–1189) | 1.7 (1.6–1.8) |
| 250 | 1.15 (1.10–1.20) | 0.00 | 6.0 (5.9–7.8) | 1169 (883–1195) | 1.6 (1.5–1.7) |

## View 5 (3 runs)

| m/s | terrain | not running, % | not sent, % | ahead, m | craft lost, % | server stood waiting, s | longest tick, ms |
|---|---|---|---|---|---|---|---|
| 50 | new | 0 | 0 | 95 (92–96) | 0 | 0.0 | 14 (13–20) |
| 100 | new | 0 (0–28) | 0 (0–5) | 44 (20–57) | 0 | 0.0 | 18 (15–26) |
| 250 | new | 94 (94–95) | 93 (93–94) | 0 | 0 | 0.0 | 52 (51–53) |
| 50 | made | 0 | 0 | 100 | 0 | 0.0 | 14 (13–17) |
| 100 | made | 0 | 0 | 97 (96–97) | 0 | 0.0 | 16 (16–17) |
| 250 | made | 26 (26–32) | 24 (23–26) | 0 | 0 | 0.0 | 14 (13–23) |

## View 20 (3 runs)

| m/s | terrain | not running, % | not sent, % | ahead, m | craft lost, % | server stood waiting, s | longest tick, ms |
|---|---|---|---|---|---|---|---|
| 50 | new | 0 | 0 | 245 (186–260) | 0 | 0.0 | 37 (34–37) |
| 100 | new | 0 | 0 | 63 (36–82) | 0 | 0.0 | 25 (24–39) |
| 250 | new | 83 (82–83) | 82 (81–82) | 0 | 0 | 0.0 | 37 (35–40) |
| 50 | made | 0 | 0 | 332 (331–332) | 0 | 0.0 | 19 (17–20) |
| 100 | made | 0 | 0 | 274 (272–290) | 0 | 0.0 | 32 (26–32) |
| 250 | made | 30 (26–30) | 26 (24–27) | 0 | 0 | 0.0 | 27 (25–29) |

## View 10, Minecraft as it is (3 runs)

| m/s | terrain | not running, % | not sent, % | ahead, m | craft lost, % | server stood waiting, s | longest tick, ms |
|---|---|---|---|---|---|---|---|
| 100 | new | 0 | 0 | 50 (40–83) | 0 | 0.0 | 31 (20–34) |
| 150 | new | 64 (48–77) | 27 (16–74) | 6 (0–7) | 65 (55–74) | 0.0 (0.0–3.0) | 51 (41–124) |
| 250 | new | 89 (88–91) | 88 (88–90) | 0 | 88 (88–90) | 8.7 (8.3–10.9) | 213 (167–232) |
| 100 | made | 0 | 0 | 173 (173–174) | 0 | 0.0 | 28 (23–30) |
| 150 | made | 0 | 0 | 145 (145–148) | 0 | 0.0 | 25 (21–29) |
| 250 | made | 27 (26–32) | 24 (24–29) | 0 | 31 (28–35) | 0.7 (0.5–0.7) | 21 (16–45) |

## View 10, craft not kept known (3 runs)

| m/s | terrain | not running, % | not sent, % | ahead, m | craft lost, % | server stood waiting, s | longest tick, ms |
|---|---|---|---|---|---|---|---|
| 100 | new | 0 | 0 | 72 (50–79) | 0 | 0.0 | 34 (31–38) |
| 150 | new | 58 (55–79) | 24 (23–74) | 4 (0–6) | 68 (58–76) | 0.1 (0.0–1.5) | 51 |
| 250 | new | 89 (88–90) | 88 (88–89) | 0 | 89 (88–90) | 8.2 (8.1–9.8) | 135 (106–137) |
| 100 | made | 0 | 0 | 174 | 0 | 0.0 | 27 (23–29) |
| 150 | made | 0 | 0 | 146 (145–147) | 0 | 0.0 | 23 (21–32) |
| 250 | made | 30 (27–32) | 26 (24–28) | 0 | 34 (27–35) | 0.7 (0.5–0.7) | 20 (17–27) |

## View 10, 5 s asked ahead (3 runs)

| m/s | terrain | not running, % | not sent, % | ahead, m | craft lost, % | server stood waiting, s | longest tick, ms |
|---|---|---|---|---|---|---|---|
| 100 | new | 6 (2–14) | 0 | 184 | 0 | 0.0 | 41 (32–51) |
| 150 | new | 60 (55–88) | 34 (34–60) | 184 | 0 | 0.0 | 50 (42–51) |
| 250 | new | 93 | 92 (77–92) | 0 (0–106) | 0 | 0.0 | 37 (32–45) |
| 100 | made | 0 | 0 | 184 | 0 | 0.0 (0.0–0.1) | 74 (57–130) |
| 150 | made | 0 | 0 | 184 | 0 | 0.0 | 36 (25–46) |
| 250 | made | 20 (16–20) | 7 (6–11) | 184 | 0 | 0.0 | 47 (43–51) |
