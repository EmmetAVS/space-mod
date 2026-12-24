# Measurements (spec R8): second run, on a loaded machine

Kept to show the spread. Other work drove the machine's load average from 3 to about 28 (15 cores) while
this ran. The reported figures are those of `measurements.md`.

Written by tools/measure.py. A dedicated server with a 3 GB heap, flat world, simulated players (no
network or client). `quiet`: view distance 6, one player. `busy`: view distance 10, two players and,
just before each operation, a block changed in every loaded chunk around them. One block in 50 is a
chest with all 27 slots full. Each figure is the median of five runs after two warm-up runs, in ms;
`max` is the slowest total of the five. A step's time runs from the previous step's end to its own.
Tick times: 600 ticks each, three stretches of 200 held and none turn about. The chests' contents
are regular and compress well, so a record of varied contents would be larger.

Machine: Apple M5 Pro, 24 GB, Darwin 25.6.0; commit d0f629e.

| world | blocks | operation | CHECK | SAVE | RECORD | CHANGE | STORE | DROP | CLOSE | after | total | max | target | met |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| quiet | 2000 | assemble | 5.1 | 14.4 | 17.6 | 1.8 | 10.9 | — | 6.7 | 2.8 | 66.4 | 98.3 | ≤ 100 | yes |
| quiet | 2000 | disassemble | 3.5 | 10.0 | 16.5 | 3.2 | 14.9 | — | 9.9 | 1.4 | 64.0 | 74.1 | ≤ 100 | yes |
| quiet | 10000 | assemble | 12.6 | 17.9 | 25.4 | 4.5 | 9.2 | — | 7.5 | 4.4 | 81.6 | 143.3 | — | — |
| quiet | 10000 | disassemble | 7.2 | 28.6 | 22.7 | 7.9 | 13.9 | — | 9.8 | 5.1 | 97.0 | 139.5 | — | — |
| quiet | 50000 | assemble | 49.7 | 36.6 | 63.6 | 21.9 | 12.4 | — | 7.6 | 14.6 | 213.6 | 233.5 | ≤ 500 | yes |
| quiet | 50000 | disassemble | 29.0 | 14.1 | 56.7 | 31.0 | 27.4 | — | 9.7 | 23.6 | 183.9 | 254.1 | ≤ 500 | yes |
| busy | 2000 | assemble | 5.8 | 17.3 | 17.6 | 2.1 | 9.6 | — | 7.5 | 2.7 | 63.2 | 83.3 | — | — |
| busy | 2000 | disassemble | 5.0 | 16.2 | 18.5 | 5.0 | 12.4 | — | 9.7 | 1.8 | 71.2 | 91.8 | — | — |
| busy | 50000 | assemble | 34.1 | 37.3 | 56.8 | 19.5 | 13.7 | — | 7.8 | 20.9 | 215.1 | 438.3 | — | — |
| busy | 50000 | disassemble | 25.6 | 18.7 | 56.7 | 26.3 | 34.8 | — | 9.8 | 17.6 | 182.5 | 348.8 | — | — |

## Sizes

| world | blocks | record on disk, bytes | sent to a client, bytes | chunk holders on the server |
|---|---|---|---|---|
| quiet | 2000 | 8197 | 8019 | 1521 |
| quiet | 10000 | 34980 | 40019 | 1521 |
| quiet | 50000 | 167139 | 200020 | 1609 |
| busy | 2000 | 8197 | 8019 | 2256 |
| busy | 50000 | 167138 | 200020 | 2256 |

## Server time per tick over 600 ticks, craft held against none, ms

| world | blocks | held: median | mean | p95 | none: median | mean | p95 |
|---|---|---|---|---|---|---|---|
| quiet | 2000 | 0.722 | 0.959 | 1.814 | 0.657 | 0.746 | 1.237 |
| quiet | 10000 | 0.929 | 1.057 | 1.777 | 1.120 | 1.671 | 1.608 |
| quiet | 50000 | 1.063 | 1.174 | 1.837 | 1.311 | 2.161 | 3.460 |
| busy | 2000 | 2.166 | 3.284 | 8.726 | 2.074 | 2.538 | 4.360 |
| busy | 50000 | 1.472 | 1.903 | 4.167 | 1.888 | 2.373 | 5.274 |
