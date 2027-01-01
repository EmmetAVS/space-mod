# CORE-18: where a seated craft is, tick by tick, far from the Sun: NOT ALL WELL

Run CORE-18-20261231-114518, 2026-12-31 11:45:18, 106 s, headless. Commit 8b82f493e3 with 1 uncommitted changes.
Options: step 1, jobs 1.

## What went wrong

- step 2 3e12 m from the Sun, no axis, t 48.44: record a tick old: within 1 mm (225 of 241 over; worst 7.972 mm)
- step 5 1.2e13 m from the Sun, no axis, t 104.54: record a tick old: within 1 mm (236 of 241 over; worst 31.810 mm)

## Steps

| Step | t | Outcome | Checks | Ratings | Marks | Jumps drawn |
| --- | --- | --- | --- | --- | --- | --- |
| 1 3e12 m from the Sun, along an axis | 17.7 to 29.7 | done | 4 ok | - | 0 | 0 |
| 2 3e12 m from the Sun, no axis | 36.4 to 48.4 | done | 3 ok, 1 FAILED | - | 0 | 0 |
| 3 control: 1e10 m from the Sun | 55.1 to 67.1 | done | 4 ok | - | 0 | 0 |
| 4 1.5e11 m from the Sun (the Earth's distance), no axis | 73.8 to 85.8 | done | 4 ok | - | 0 | 0 |
| 5 1.2e13 m from the Sun, no axis | 92.5 to 104.5 | done | 3 ok, 1 FAILED | - | 0 | 0 |

- step 1: ok: unloaded before seating (entity null)
- step 1: ok: samples (241 ticks with a craft entity)
- step 1: ok: same clock value: within 1 mm (0 of 241 over; worst 0.000000 mm (record), 0.000000 mm (recomputed from state and origin))
- step 1: ok: record a tick old: within 1 mm (0 of 241 over; worst 0.000 mm)
- step 2: ok: unloaded before seating (entity null)
- step 2: ok: samples (241 ticks with a craft entity)
- step 2: ok: same clock value: within 1 mm (0 of 241 over; worst 0.000000 mm (record), 0.000000 mm (recomputed from state and origin))
- step 2: FAILED: record a tick old: within 1 mm (225 of 241 over; worst 7.972 mm)
- step 3: ok: unloaded before seating (entity null)
- step 3: ok: samples (241 ticks with a craft entity)
- step 3: ok: same clock value: within 1 mm (0 of 241 over; worst 0.000000 mm (record), 0.000000 mm (recomputed from state and origin))
- step 3: ok: record a tick old: within 1 mm (0 of 241 over; worst 0.004 mm)
- step 4: ok: unloaded before seating (entity null)
- step 4: ok: samples (241 ticks with a craft entity)
- step 4: ok: same clock value: within 1 mm (0 of 241 over; worst 0.000000 mm (record), 0.000000 mm (recomputed from state and origin))
- step 4: ok: record a tick old: within 1 mm (0 of 241 over; worst 0.358 mm)
- step 5: ok: unloaded before seating (entity null)
- step 5: ok: samples (241 ticks with a craft entity)
- step 5: ok: same clock value: within 1 mm (0 of 241 over; worst 0.000000 mm (record), 0.000000 mm (recomputed from state and origin))
- step 5: FAILED: record a tick old: within 1 mm (236 of 241 over; worst 31.810 mm)

## Events

- step 1, t 17.84: core18 time 8100000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.89: core18 time 8150000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.90: core18 time 8200000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.94: core18 time 8250000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.99: core18 time 8300000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 18.04: core18 time 8350000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 18.09: core18 time 8400000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 18.14: core18 time 8450000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 18.19: core18 time 8500000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 18.24: core18 time 8550000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 18.29: core18 time 8600000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 18.34: core18 time 8650000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- ... and 183 more: `session query CORE-18-20261231-114518 events --where kind=core18 --limit 0`

Server ticks: 99 % within 36.3 ms in the slowest step (1); 50 ms is the limit.

More: `session query CORE-18-20261231-114518` lists the channels; `session query CORE-18-20261231-114518 --around "mark 1"` shows everything near a moment.
