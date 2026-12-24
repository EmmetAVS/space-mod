# Measurements (spec R8)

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
| quiet | 2000 | assemble | 3.0 | 31.0 | 18.5 | 1.7 | 18.0 | — | 11.8 | 1.5 | 82.1 | 109.8 | ≤ 100 | yes |
| quiet | 2000 | disassemble | 2.8 | 22.3 | 23.7 | 2.0 | 21.3 | — | 11.7 | 1.0 | 89.8 | 117.7 | ≤ 100 | yes |
| quiet | 10000 | assemble | 10.9 | 27.1 | 30.7 | 4.8 | 18.5 | — | 7.7 | 5.0 | 105.4 | 122.0 | — | — |
| quiet | 10000 | disassemble | 7.9 | 14.8 | 24.6 | 6.1 | 22.3 | — | 10.7 | 4.1 | 89.2 | 136.0 | — | — |
| quiet | 50000 | assemble | 30.8 | 40.7 | 51.8 | 14.2 | 10.3 | — | 6.9 | 9.2 | 173.1 | 198.8 | ≤ 500 | yes |
| quiet | 50000 | disassemble | 19.4 | 13.3 | 54.8 | 23.4 | 27.1 | — | 10.7 | 16.4 | 170.4 | 179.0 | ≤ 500 | yes |
| busy | 2000 | assemble | 2.3 | 12.5 | 15.7 | 1.1 | 7.3 | — | 6.8 | 1.2 | 47.5 | 50.7 | — | — |
| busy | 2000 | disassemble | 2.2 | 10.1 | 14.9 | 1.5 | 8.4 | — | 8.9 | 0.9 | 51.2 | 81.4 | — | — |
| busy | 50000 | assemble | 32.2 | 30.2 | 53.7 | 16.5 | 10.8 | — | 6.8 | 10.2 | 161.7 | 179.6 | — | — |
| busy | 50000 | disassemble | 19.7 | 14.9 | 53.8 | 25.5 | 27.1 | — | 9.9 | 15.3 | 165.7 | 184.2 | — | — |

## Sizes

| world | blocks | record on disk, bytes | sent to a client, bytes | chunk holders on the server |
|---|---|---|---|---|
| quiet | 2000 | 8197 | 8019 | 1521 |
| quiet | 10000 | 34980 | 40019 | 1521 |
| quiet | 50000 | 167139 | 200020 | 1637 |
| busy | 2000 | 8197 | 8019 | 2302 |
| busy | 50000 | 167139 | 200020 | 2302 |

## Server time per tick over 600 ticks, craft held against none, ms

| world | blocks | held: median | mean | p95 | none: median | mean | p95 |
|---|---|---|---|---|---|---|---|
| quiet | 2000 | 0.724 | 0.876 | 1.764 | 0.756 | 0.892 | 1.463 |
| quiet | 10000 | 0.603 | 0.695 | 1.146 | 0.644 | 0.647 | 1.115 |
| quiet | 50000 | 0.337 | 0.405 | 0.791 | 0.533 | 0.657 | 1.063 |
| busy | 2000 | 0.936 | 0.986 | 1.202 | 0.929 | 0.942 | 1.078 |
| busy | 50000 | 0.794 | 0.878 | 1.302 | 1.018 | 1.089 | 1.378 |
