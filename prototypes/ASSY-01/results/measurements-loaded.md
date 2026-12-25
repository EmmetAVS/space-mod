# Measurements (spec R8): a run that missed the 50,000-block targets

Kept beside `measurements.md`, whose figures the report gives. It ran commit 9fb3442, right after the mod
tests; the code of assembly and disassembly has not changed since. Every step of the `quiet` world, measured first, is several times
slower than in any other run, and the `busy` world that followed is ordinary, which points to other work on
the machine (load average about 23 on 15 cores shortly afterwards). The cause was not observed.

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
| quiet | 2000 | assemble | 6.4 | 18.5 | 20.9 | 3.9 | 11.4 | — | 7.7 | 4.1 | 73.9 | 80.6 | ≤ 100 | yes |
| quiet | 2000 | disassemble | 5.3 | 12.1 | 19.5 | 4.1 | 12.6 | — | 11.5 | 2.9 | 73.0 | 77.3 | ≤ 100 | yes |
| quiet | 10000 | assemble | 21.7 | 29.4 | 37.4 | 7.1 | 10.3 | — | 8.3 | 7.3 | 126.4 | 142.8 | — | — |
| quiet | 10000 | disassemble | 13.4 | 18.4 | 35.6 | 13.1 | 26.3 | — | 13.6 | 7.7 | 134.1 | 148.0 | — | — |
| quiet | 50000 | assemble | 213.7 | 98.1 | 218.0 | 86.9 | 49.7 | — | 8.1 | 79.8 | 832.5 | 935.3 | ≤ 500 | no |
| quiet | 50000 | disassemble | 82.3 | 16.7 | 145.5 | 134.8 | 105.4 | — | 13.0 | 63.7 | 655.6 | 749.7 | ≤ 500 | no |
| busy | 2000 | assemble | 2.9 | 12.4 | 15.8 | 1.2 | 29.0 | — | 7.4 | 2.3 | 70.9 | 121.5 | — | — |
| busy | 2000 | disassemble | 2.4 | 28.2 | 18.6 | 1.9 | 29.7 | — | 11.9 | 1.3 | 94.2 | 124.9 | — | — |
| busy | 50000 | assemble | 51.9 | 36.0 | 58.7 | 15.9 | 11.7 | — | 7.8 | 20.6 | 204.7 | 285.3 | — | — |
| busy | 50000 | disassemble | 23.6 | 22.2 | 51.7 | 25.9 | 32.6 | — | 10.9 | 17.3 | 174.5 | 250.6 | — | — |

## Sizes

| world | blocks | record on disk, bytes | sent to a client, bytes | chunk holders on the server |
|---|---|---|---|---|
| quiet | 2000 | 8354 | 8094 | 1521 |
| quiet | 10000 | 35353 | 40094 | 1521 |
| quiet | 50000 | 168281 | 200095 | 1580 |
| busy | 2000 | 8354 | 8094 | 2256 |
| busy | 50000 | 168281 | 200095 | 2256 |

## Server time per tick over 600 ticks, craft held against none, ms

| world | blocks | held: median | mean | p95 | none: median | mean | p95 |
|---|---|---|---|---|---|---|---|
| quiet | 2000 | 1.725 | 1.916 | 2.910 | 1.615 | 1.676 | 2.006 |
| quiet | 10000 | 1.613 | 1.702 | 1.930 | 1.517 | 1.589 | 1.877 |
| quiet | 50000 | 1.288 | 1.408 | 1.839 | 1.642 | 1.913 | 2.039 |
| busy | 2000 | 1.249 | 1.403 | 2.285 | 1.214 | 1.304 | 1.838 |
| busy | 50000 | 0.875 | 0.885 | 1.514 | 1.085 | 1.090 | 1.671 |

## A player walking on and in a held craft (R13), against none

Quiet world, 600 ticks each, the player walking to and fro. `none`: on the ground, no craft near. `on`: on
the craft's top; `in`: in a passage 3 wide and high through it; `leaning`: at 20 degrees, where the craft is
solid in cubes of 1/8 block. Server: the whole tick with the server's handling of the player's movement, ms.
Client: the player's own move against the craft, in microseconds, run by a client without a window in the
server's process: it is the collision's cost, not a game's frame.

| blocks | walking | server ms: median | mean | p95 | client us: median | mean | p95 |
|---|---|---|---|---|---|---|---|
| 2000 | none | 3.127 | 3.140 | 4.155 | 21.0 | 32.1 | 89.2 |
| 2000 | on level | 1.377 | 1.465 | 2.282 | 6.9 | 8.2 | 16.9 |
| 2000 | in level | 1.299 | 1.399 | 2.059 | 6.0 | 6.8 | 9.6 |
| 2000 | on leaning | 1.013 | 1.163 | 1.936 | 5.7 | 7.8 | 20.1 |
| 2000 | in leaning | 0.893 | 0.915 | 1.109 | 3.6 | 4.8 | 9.2 |
| 50000 | none | 0.909 | 0.937 | 1.149 | 4.5 | 7.8 | 30.0 |
| 50000 | on level | 0.641 | 0.858 | 1.673 | 3.5 | 4.8 | 9.3 |
| 50000 | in level | 1.475 | 1.665 | 2.305 | 6.0 | 6.7 | 11.7 |
| 50000 | on leaning | 2.182 | 2.185 | 2.910 | 11.2 | 14.9 | 28.6 |
| 50000 | in leaning | 1.378 | 1.390 | 2.016 | 6.6 | 8.7 | 17.8 |
