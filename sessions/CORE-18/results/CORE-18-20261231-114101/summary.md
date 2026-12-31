# CORE-18: where a seated craft is, tick by tick, far from the Sun: NOT ALL WELL

Run CORE-18-20261231-114101, 2026-12-31 11:41:01, 68 s, headless. Commit ffe49d6253 with 1 uncommitted changes.
Options: step 1, jobs 1.

## What went wrong

- step 2 3e12 m from the Sun, no axis, t 47.87: record a tick old: within 1 mm (225 of 241 over; worst 7.972 mm)

## Steps

| Step | t | Outcome | Checks | Ratings | Marks | Jumps drawn |
| --- | --- | --- | --- | --- | --- | --- |
| 1 3e12 m from the Sun, along an axis | 17.1 to 29.2 | done | 4 ok | - | 0 | 0 |
| 2 3e12 m from the Sun, no axis | 35.8 to 47.9 | done | 3 ok, 1 FAILED | - | 0 | 0 |
| 3 control: 1e10 m from the Sun | 54.5 to 66.6 | done | 4 ok | - | 0 | 0 |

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

## Events

- step 1, t 17.27: core18 time 8100000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.32: core18 time 8150000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.35: core18 time 8200000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.37: core18 time 8250000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.42: core18 time 8300000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.47: core18 time 8350000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.52: core18 time 8400000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.57: core18 time 8450000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.62: core18 time 8500000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.67: core18 time 8550000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.72: core18 time 8600000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- step 1, t 17.77: core18 time 8650000: entity-record 0.000000 mm, entity-numbers 0.000000 mm, entity-record_a_tick_ago 0.000 mm
- ... and 105 more: `session query CORE-18-20261231-114101 events --where kind=core18 --limit 0`

Server ticks: 99 % within 29.3 ms in the slowest step (1); 50 ms is the limit.

More: `session query CORE-18-20261231-114101` lists the channels; `session query CORE-18-20261231-114101 --around "mark 1"` shows everything near a moment.
