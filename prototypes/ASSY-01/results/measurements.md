# Measurements (spec R8)

Written by tools/measure.py. A dedicated server with a 3 GB heap, flat world, simulated players (no
network or client). `quiet`: view distance 6, one player. `busy`: view distance 10, two players and,
just before each operation, a block changed in every loaded chunk around them. One block in 50 is a
chest with all 27 slots full. Each figure is the median of five runs after two warm-up runs, in ms;
`max` is the slowest total of the five. A step's time runs from the previous step's end to its own.
Tick times: 600 ticks each, three stretches of 200 held and none turn about. The chests' contents
are regular and compress well, so a record of varied contents would be larger.

Machine: Apple M5 Pro, 24 GB, Darwin 25.6.0; commit 9fb3442.

| world | blocks | operation | CHECK | SAVE | RECORD | CHANGE | STORE | DROP | CLOSE | after | total | max | target | met |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| quiet | 2000 | assemble | 3.2 | 23.9 | 16.7 | 1.6 | 17.4 | — | 6.8 | 2.5 | 79.0 | 112.8 | ≤ 100 | yes |
| quiet | 2000 | disassemble | 2.3 | 9.6 | 16.7 | 1.7 | 12.6 | — | 10.6 | 1.0 | 55.7 | 88.5 | ≤ 100 | yes |
| quiet | 10000 | assemble | 10.9 | 16.3 | 25.4 | 3.5 | 15.9 | — | 8.1 | 4.8 | 93.1 | 150.7 | — | — |
| quiet | 10000 | disassemble | 6.8 | 22.7 | 36.5 | 6.3 | 26.1 | — | 11.6 | 3.4 | 125.6 | 153.8 | — | — |
| quiet | 50000 | assemble | 43.8 | 46.6 | 59.6 | 15.9 | 20.9 | — | 7.7 | 22.4 | 221.1 | 457.5 | ≤ 500 | yes |
| quiet | 50000 | disassemble | 23.2 | 22.3 | 56.3 | 30.2 | 41.0 | — | 11.6 | 20.1 | 206.0 | 218.6 | ≤ 500 | yes |
| busy | 2000 | assemble | 2.6 | 12.3 | 16.7 | 1.0 | 7.3 | — | 6.7 | 1.9 | 49.0 | 53.5 | — | — |
| busy | 2000 | disassemble | 2.3 | 9.2 | 16.6 | 1.5 | 9.4 | — | 8.9 | 0.8 | 49.8 | 58.4 | — | — |
| busy | 50000 | assemble | 61.0 | 53.7 | 74.2 | 29.1 | 32.3 | — | 7.7 | 29.9 | 420.0 | 743.4 | — | — |
| busy | 50000 | disassemble | 36.8 | 18.4 | 205.6 | 78.7 | 106.9 | — | 11.9 | 58.0 | 528.8 | 2322.3 | — | — |

## Sizes

| world | blocks | record on disk, bytes | sent to a client, bytes | chunk holders on the server |
|---|---|---|---|---|
| quiet | 2000 | 8354 | 8094 | 1521 |
| quiet | 10000 | 35353 | 40094 | 1521 |
| quiet | 50000 | 168281 | 200095 | 1609 |
| busy | 2000 | 8353 | 8094 | 2256 |
| busy | 50000 | 168283 | 200095 | 2256 |

## Server time per tick over 600 ticks, craft held against none, ms

| world | blocks | held: median | mean | p95 | none: median | mean | p95 |
|---|---|---|---|---|---|---|---|
| quiet | 2000 | 0.751 | 0.747 | 1.116 | 0.695 | 0.726 | 1.021 |
| quiet | 10000 | 0.614 | 0.631 | 0.958 | 0.739 | 1.407 | 6.131 |
| quiet | 50000 | 0.485 | 0.538 | 0.766 | 0.607 | 1.646 | 7.290 |
| busy | 2000 | 1.693 | 1.592 | 2.221 | 1.707 | 2.478 | 5.925 |
| busy | 50000 | 2.019 | 4.515 | 15.982 | 2.211 | 6.758 | 21.817 |

## A player walking on and in a held craft (R13), against none

Quiet world, 600 ticks each, the player walking to and fro. `none`: on the ground, no craft near. `on`: on
the craft's top; `in`: in a passage 3 wide and high through it; `leaning`: at 20 degrees, where the craft is
solid in cubes of 1/8 block. Server: the whole tick with the server's handling of the player's movement, ms.
Client: the player's own move against the craft, in microseconds, run by a client without a window in the
server's process: it is the collision's cost, not a game's frame.

| blocks | walking | server ms: median | mean | p95 | client us: median | mean | p95 |
|---|---|---|---|---|---|---|---|
| 2000 | none | 1.054 | 1.079 | 1.436 | 7.1 | 14.3 | 37.2 |
| 2000 | on level | 1.137 | 2.549 | 11.792 | 5.5 | 10.3 | 38.9 |
| 2000 | in level | 1.119 | 1.196 | 1.450 | 4.5 | 5.0 | 7.1 |
| 2000 | on leaning | 1.124 | 1.168 | 1.476 | 5.3 | 7.7 | 17.5 |
| 2000 | in leaning | 1.092 | 1.140 | 1.454 | 4.9 | 6.7 | 12.8 |
| 50000 | none | 1.352 | 2.365 | 7.252 | 8.0 | 19.0 | 73.9 |
| 50000 | on level | 1.044 | 2.839 | 10.049 | 6.4 | 12.2 | 49.9 |
| 50000 | in level | 1.052 | 1.453 | 2.570 | 4.1 | 5.5 | 14.5 |
| 50000 | on leaning | 1.464 | 2.624 | 12.236 | 7.7 | 14.7 | 49.9 |
| 50000 | in leaning | 1.245 | 1.278 | 1.725 | 6.1 | 7.8 | 15.8 |
