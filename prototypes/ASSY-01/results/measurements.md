# Measurements (spec R8)

Written by tools/measure.py. A dedicated server with a 3 GB heap, flat world, simulated players (no
network or client). `quiet`: view distance 6, one player. `busy`: view distance 10, two players and,
just before each operation, a block changed in every loaded chunk around them. One block in 50 is a
chest with all 27 slots full. Each figure is the median of five runs after two warm-up runs, in ms;
`max` is the slowest total of the five. A step's time runs from the previous step's end to its own.
Tick times: 600 ticks each, three stretches of 200 held and none turn about. The chests' contents
are regular and compress well, so a record of varied contents would be larger.

Machine: Apple M5 Pro, 24 GB, Darwin 25.6.0; commit 355bea2.

| world | blocks | operation | CHECK | SAVE | RECORD | CHANGE | STORE | DROP | CLOSE | after | total | max | target | met |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| quiet | 2000 | assemble | 2.7 | 11.4 | 15.8 | 1.2 | 7.2 | — | 6.8 | 2.0 | 48.1 | 49.5 | ≤ 100 | yes |
| quiet | 2000 | disassemble | 2.1 | 9.2 | 16.6 | 1.6 | 8.7 | — | 9.6 | 0.8 | 47.5 | 55.7 | ≤ 100 | yes |
| quiet | 10000 | assemble | 9.9 | 14.4 | 24.6 | 3.1 | 8.4 | — | 6.7 | 3.9 | 75.4 | 79.7 | — | — |
| quiet | 10000 | disassemble | 7.2 | 9.3 | 23.7 | 5.2 | 11.0 | — | 9.6 | 3.4 | 69.8 | 74.0 | — | — |
| quiet | 50000 | assemble | 37.7 | 31.6 | 56.4 | 14.2 | 10.5 | — | 6.8 | 21.3 | 179.2 | 193.4 | ≤ 500 | yes |
| quiet | 50000 | disassemble | 20.5 | 11.3 | 52.3 | 24.8 | 27.1 | — | 9.0 | 17.4 | 167.0 | 167.6 | ≤ 500 | yes |
| busy | 2000 | assemble | 2.8 | 12.3 | 17.6 | 1.1 | 8.1 | — | 6.8 | 2.1 | 50.9 | 52.8 | — | — |
| busy | 2000 | disassemble | 2.2 | 9.2 | 17.8 | 1.6 | 8.8 | — | 9.6 | 1.1 | 50.4 | 64.9 | — | — |
| busy | 50000 | assemble | 39.5 | 30.5 | 54.6 | 15.5 | 11.0 | — | 6.8 | 15.9 | 179.3 | 197.1 | — | — |
| busy | 50000 | disassemble | 20.5 | 11.2 | 51.8 | 24.5 | 32.3 | — | 9.8 | 17.2 | 176.5 | 182.8 | — | — |

## Sizes

| world | blocks | record on disk, bytes | sent to a client, bytes | chunk holders on the server |
|---|---|---|---|---|
| quiet | 2000 | 8354 | 8094 | 1521 |
| quiet | 10000 | 35353 | 40094 | 1521 |
| quiet | 50000 | 168282 | 200095 | 1609 |
| busy | 2000 | 8354 | 8094 | 2302 |
| busy | 50000 | 168281 | 200095 | 2302 |

## Server time per tick over 600 ticks, craft held against none, ms

| world | blocks | held: median | mean | p95 | none: median | mean | p95 |
|---|---|---|---|---|---|---|---|
| quiet | 2000 | 0.570 | 0.582 | 0.714 | 0.525 | 0.549 | 0.711 |
| quiet | 10000 | 0.514 | 0.529 | 0.630 | 0.501 | 0.523 | 0.632 |
| quiet | 50000 | 0.447 | 0.476 | 0.629 | 0.451 | 0.531 | 0.669 |
| busy | 2000 | 0.842 | 0.912 | 1.099 | 0.818 | 0.830 | 0.969 |
| busy | 50000 | 0.627 | 0.696 | 0.991 | 0.835 | 0.889 | 1.006 |

## A player walking on and in a held craft (R13), against none

Quiet world, 600 ticks each, the player walking to and fro. `none`: on the ground, no craft near. `on`: on
the craft's top; `in`: in a passage 3 wide and high through it; `leaning`: at 20 degrees, where the craft is
solid in cubes of 1/8 block. Server: the whole tick with the server's handling of the player's movement, ms.
Client: the player's own move against the craft, in microseconds, run by a client without a window in the
server's process: it is the collision's cost, not a game's frame.

| blocks | walking | server ms: median | mean | p95 | client us: median | mean | p95 |
|---|---|---|---|---|---|---|---|
| 2000 | none | 1.115 | 1.135 | 1.329 | 6.5 | 9.8 | 33.0 |
| 2000 | on level | 1.097 | 1.113 | 1.296 | 5.1 | 5.4 | 7.4 |
| 2000 | in level | 1.069 | 1.089 | 1.270 | 4.2 | 4.5 | 5.8 |
| 2000 | on leaning | 1.072 | 1.088 | 1.274 | 5.0 | 6.8 | 12.1 |
| 2000 | in leaning | 1.062 | 1.086 | 1.285 | 4.8 | 6.3 | 11.3 |
| 50000 | none | 1.072 | 1.091 | 1.288 | 5.6 | 8.8 | 32.8 |
| 50000 | on level | 0.745 | 0.795 | 1.081 | 4.4 | 4.6 | 6.2 |
| 50000 | in level | 1.053 | 1.118 | 1.251 | 3.8 | 4.1 | 5.7 |
| 50000 | on leaning | 1.076 | 1.093 | 1.280 | 4.6 | 5.9 | 10.8 |
| 50000 | in leaning | 1.039 | 1.050 | 1.218 | 4.7 | 5.8 | 10.7 |
