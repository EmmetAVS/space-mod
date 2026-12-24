# Measurements (spec R8)

Written by tools/measure.py. A dedicated server with a 3 GB heap, flat world, simulated players (no
network or client). `quiet`: view distance 6, one player. `busy`: view distance 10, two players and,
just before each operation, a block changed in every loaded chunk around them. One block in 50 is a
chest with all 27 slots full. Each figure is the median of five runs after two warm-up runs, in ms;
`max` is the slowest total of the five. A step's time runs from the previous step's end to its own.

Machine: Apple M5 Pro, 24 GB, Darwin 25.6.0; commit ac71a93.

| world | blocks | operation | CHECK | SAVE | RECORD | CHANGE | STORE | DROP | CLOSE | after | total | max | target | met |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| quiet | 2000 | assemble | 2.5 | 9.4 | 17.1 | 1.2 | 4.6 | — | 7.0 | 1.4 | 44.0 | 49.3 | ≤ 100 | yes |
| quiet | 2000 | disassemble | 2.8 | 5.3 | 16.7 | 1.9 | 6.2 | — | 9.1 | 1.2 | 44.4 | 48.1 | ≤ 100 | yes |
| quiet | 10000 | assemble | 10.3 | 13.8 | 22.8 | 4.3 | 5.0 | — | 7.9 | 4.0 | 69.6 | 85.4 | — | — |
| quiet | 10000 | disassemble | 7.2 | 5.0 | 22.9 | 5.9 | 10.4 | — | 9.0 | 3.9 | 65.6 | 74.7 | — | — |
| quiet | 50000 | assemble | 35.4 | 28.3 | 54.7 | 15.4 | 7.6 | — | 7.9 | 9.2 | 159.8 | 170.9 | ≤ 500 | yes |
| quiet | 50000 | disassemble | 21.4 | 7.8 | 54.2 | 28.1 | 25.0 | — | 9.2 | 15.9 | 166.1 | 172.3 | ≤ 500 | yes |
| busy | 2000 | assemble | 2.3 | 8.3 | 17.7 | 1.1 | 3.8 | — | 7.1 | 1.1 | 41.1 | 44.2 | — | — |
| busy | 2000 | disassemble | 2.1 | 5.0 | 17.0 | 1.4 | 5.4 | — | 9.2 | 0.7 | 42.0 | 42.7 | — | — |
| busy | 50000 | assemble | 32.3 | 25.3 | 53.0 | 15.3 | 6.3 | — | 6.1 | 10.0 | 147.2 | 157.5 | — | — |
| busy | 50000 | disassemble | 20.6 | 7.0 | 52.1 | 25.2 | 23.7 | — | 9.2 | 15.8 | 159.3 | 177.5 | — | — |

## Sizes

| world | blocks | record on disk, bytes | sent to a client, bytes | chunks loaded |
|---|---|---|---|---|
| quiet | 2000 | 8197 | 8019 | 1521 |
| quiet | 10000 | 34980 | 40019 | 1521 |
| quiet | 50000 | 167138 | 200020 | 1609 |
| busy | 2000 | 8196 | 8019 | 2302 |
| busy | 50000 | 167138 | 200020 | 2302 |

## Server time per tick over 600 ticks, craft held against none, ms

| world | blocks | held: median | mean | p95 | none: median | mean | p95 |
|---|---|---|---|---|---|---|---|
| quiet | 2000 | 0.829 | 0.858 | 1.151 | 0.623 | 0.674 | 1.010 |
| quiet | 10000 | 0.837 | 0.861 | 1.137 | 0.680 | 0.725 | 1.018 |
| quiet | 50000 | 0.619 | 0.659 | 0.961 | 0.501 | 0.597 | 0.858 |
| busy | 2000 | 0.892 | 0.916 | 1.112 | 0.794 | 0.800 | 1.031 |
| busy | 50000 | 0.995 | 1.030 | 1.302 | 1.033 | 1.101 | 1.588 |
