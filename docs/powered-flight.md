# Powered flight (`core`)

Roadmap node: CORE-06 (status in `docs/roadmap.md`). Requirements are in `docs/tasks/CORE-06-initial-powered-flight.md`, which is authoritative; this page describes the implementation and how to use it.

## Purpose

`spacemod.flight.FlightPath` answers where a craft is, how fast it is moving and how much propellant it has left at any universe time, given a starting state about one body and a list of burns. The same call serves actual flight (ask every tick) and prediction (ask once, far ahead), and the two answers are equal to the bit.

## Usage

    var engine = new Propulsion(5_000, 200_000, 3_400);  // dry kg, max thrust N, exhaust velocity m/s
    var orbit = new StateVector(new Vector3(6_771_000, 0, 0), new Vector3(0, 7_672.6, 0));
    var now = new FlightState(0, orbit, 15_000);          // universe time µs, state, propellant kg
    var burn = new Burn(0, 200_000_000, 1.0, new Vector3(0, 1, 0), Vector3.ZERO);  // 200 s, full throttle
    var path = new FlightPath(3.98600435507e14, engine, now, List.of(burn));
    switch (path.at(200_000_000)) {
        case FlightResult.Success ok -> {
            // The burn has ended, so this is a boundary: re-anchor here and drop the history.
            path = new FlightPath(3.98600435507e14, engine, ok.state(), List.of());
        }
        case FlightResult.Failure f -> System.err.println(f.reason() + ": " + f.message());
    }

A burn covers `[start, end)`. A burn whose end is not known yet (the pilot is holding the throttle) has `end = Long.MAX_VALUE`; when the pilot lets go at `T`, the same burn with `end = T` gives the states already shown up to `T`, bit for bit. A change of throttle, direction or turn rate is a new burn starting where the previous one ends.

## Saving and resuming

This is the rule that is easy to get wrong, for FLY-01, CTRL-01 and PERSIST-01: **to get the same bits after a restart, save the state at a boundary (the anchor's time, or a burn's start or end) together with the burns that follow it.** Do not save a state from the middle of a burn or a coast and resume from that. The result would be close, but not identical to what was predicted, because every interval is computed from the state at its own start.

## Method

The path is cut at every burn's start and end, and each interval is computed from the rounded doubles returned for its starting boundary. A tank that runs dry inside a burn cuts it once more: from `T = propellantExhaustedAt()` on, the rest of the interval is an ordinary coast from the state `at(T)` returns (CORE-14 CR-1). So a path re-anchored at `T` continues bit for bit, as at a boundary.

- **Coasting** about a body is `Coast` from the state at the boundary, whatever the duration (see "Coasting for any length of time" in `orbit-engine.md`). The path prepares each coast once, on first use. Without gravity (`mu = 0`) it is `r + v t`. Burns, coasts and the coast after the tank runs dry are all evaluated at the exact number of microseconds, not at its nearest `double` of seconds.
- **Propellant** during a burn is linear in time and computed in closed form. `propellantExhaustedAt()` searches that same function, so it agrees with `at` to the microsecond and never integrates.
- **Thrust** is integrated with classical fourth-order Runge-Kutta. Each step is sized from the state at its own start: at most 1/1024 of the orbital time scale, 1/256 of the time to cross the distance to the body at the current speed, the time for thrust alone to carry the craft 1/256 of that distance, 1/64 rad of thrust rotation, and 1/512 of the time the mass would take to reach zero. State and elapsed time use compensated summation.
- **Running dry** part-way through a burn stops the integration at that instant; the rest of the interval is a coast. `at(T)` is the integrated state carried the last fraction of a microsecond to `T`.

The step grid never depends on the time asked for or on when the burn ends. A query is one partial step from the last grid point before it. That is what makes tick-by-tick flight, a one-shot prediction and a burn cut short later agree exactly. A path keeps its place in the grid, so asking in increasing time order is cheap; asking about an earlier time in the same burn rebuilds the grid up to it.

## Supported range

`Success.accuracyGuaranteed()` is true while every interval so far stays inside the range in R7 of the task spec. In short, for a burn: no gravity or `mu` from 1e9 to 2e20 m³/s²; orbital time scale at least 100 s; distance up to 1e12 m; speed up to 100 km/s; dry mass 1 kg to 1e9 kg with a mass ratio up to 100; exhaust velocity 100 m/s to 100 km/s; thrust acceleration up to 200 m/s²; at most 6 hours per interval; turn rate up to 10 rad/s and 1000 rad in total. A coast about a body may last up to the clock limit, and its guarantee depends only on the state it starts from (CORE-14); without gravity it may last 30 days. If the tank runs dry inside a burn, the burn's limits, the 6 hours among them, apply up to `T` only, and the coast after it has the limits of a coast. A burn command that outlasts its fuel therefore keeps the guarantee, however long it lasts.

Inside that range a burn interval is accurate to about a centimetre and 10 µm/s, measured from its start; R6 has the exact limits. That holds after the tank runs dry too, for 6 hours from the start of the interval. Beyond that the coast is accurate as measured from the state at `T` (R2 of CORE-14). Neither limit applies to a coast deep inside the body, where the time scale √(r³/μ) is under 100 s: there the rounding of the state at `T` alone can be magnified beyond them (R2 and CR-2 in the CORE-14 task spec). The flag stays true there, because it describes the state the coast starts from. Outside the range, `at` still returns a finite answer without the guarantee, or a `Failure`.

## Limitations

- One central body, one engine, no atmosphere, no surface and no impact detection. A path continues through the ground.
- One burn interval is limited to 5 million integration steps, roughly seven weeks of continuous thrust in low Earth orbit, after which `at` returns `WORK_LIMIT`. Re-anchor by ending the burn and starting another.
- A coast that has no computable state, such as falling straight down or sitting at rest relative to the body, is `COAST_FAILED`. A craft at rest can still ignite if the burn starts at the anchor's time.
- Propellant is rounded to a double at every boundary. With a mass flow many orders of magnitude smaller than that of earlier burns, this can move the exhaustion time by far more than a microsecond relative to exact arithmetic over the whole path (see CR-1 in the ExecPlan).
- `at` is thread-safe but serialised per path.
