#!/usr/bin/env python3
"""Planning model for REND-05: how far apart the game's drawing of a craft entity and a drawing computed
from its state are, as the entity enters and leaves the client's view. Run: python3 -I handover_model.py

One craft passes along a line at constant speed. Two drawings of it are followed frame by frame:

  state  x(display time), the display time being the product's DisplayClock
  entity what the product draws: spawned at the last position sent, then blended in 3 steps towards
         each position received (CraftEntity.lerpTo, clientTick)

Server order in one tick at universe time T, read from Minecraft 1.21.1 (ServerLevel.tick runs the chunk
source, hence ChunkMap.tick, before entities) and the product (ClockTicks, at the end of the tick):
the tracker sends the position of T - 50 ms, a client that starts tracking is told that of T - 100 ms
first, entities move to T, the clock advances and T + 50 ms is sent.
"""
import math
import random

TICK, LAG, SNAP, RANGE = 50_000, 100_000, 500_000, 150.0


def display_tick(clock, latest):  # spacemod.sky.DisplayClock.tick
    if clock is None or latest < clock[1] or latest - clock[1] > SNAP:
        return latest, latest
    steady = clock[1] + TICK
    return clock[1], max(clock[1], min(steady + int((latest - LAG - steady) / 10), latest))


def offsets(speed, jitter_ms, seed):
    """Entity minus state, metres along the motion, for every frame in which the entity exists."""
    rnd = random.Random(seed)
    ticks = 400 if speed >= 20 else 4000
    middle = ticks * TICK / 2

    def x(us):
        return speed * (us - middle) / 1e6

    arrival, last = [], 0.0
    for k in range(ticks):
        last = max(last, k * 50 + 5 + rnd.uniform(0, jitter_ms))
        arrival.append(last)
    phase, clock, entity, latest, k, out = rnd.uniform(0, 50), None, None, None, 0, []
    for c in range(ticks):
        while k < ticks and arrival[k] <= c * 50 + phase:
            t = k * TICK
            if abs(x(t - TICK)) > RANGE:
                entity = None
            else:
                if entity is None:
                    entity = [x(t - 2 * TICK)] * 2 + [0.0, 0]  # previous, current, target, steps
                entity[2], entity[3] = x(t - TICK), 3
            latest = t + TICK
            k += 1
        if latest is None:
            continue
        if entity:
            entity[0] = entity[1]
            if entity[3]:
                entity[1] += (entity[2] - entity[1]) / entity[3]
                entity[3] -= 1
        clock = display_tick(clock, latest)
        for partial in (0.1, 0.35, 0.6, 0.85):
            if entity:
                out.append(entity[0] + (entity[1] - entity[0]) * partial
                           - x(clock[0] + (clock[1] - clock[0]) * partial))
    return out


def median(values):
    return sorted(values)[len(values) // 2]


print("entity minus state, metres (negative: the entity is drawn behind), 200 runs each")
print("speed m/s  jitter ms   first frame  steady  last frame   steady as time   worst")
for jitter in (0, 60):
    for speed in (2, 50, 300):
        runs = [r for r in (offsets(speed, jitter, seed) for seed in range(200)) if r]
        steady = median([median(r[len(r) // 3: 2 * len(r) // 3 + 1]) for r in runs])
        print(f"{speed:9} {jitter:10} {median([r[0] for r in runs]):13.2f} {steady:7.2f} "
              f"{median([r[-1] for r in runs]):11.2f} {steady / speed * 1000:13.0f} ms "
              f"{max(abs(v) for r in runs for v in r):7.2f}")

focal = 540 / math.tan(math.radians(35))
print("\n1080 pixels high, 70 degrees: size of the 13 m hull, and distance worth 0.25 pixel")
for d in (150, 500, 1000, 2000, 5000, 10_000, 20_000):
    print(f"{d:7} m {13 / d * focal:7.2f} px {0.25 * d / focal:7.3f} m")
print("\nspeed, miss: time within 5 km, time within 150 m, peak turning rate, motion per frame at 60/s")
for speed, miss in ((50, 50), (300, 100), (3000, 500), (15000, 1000)):
    near = 2 * math.sqrt(max(0, RANGE ** 2 - miss ** 2)) / speed
    print(f"{speed:6} m/s {miss:5} m {2 * math.sqrt(5000 ** 2 - miss ** 2) / speed:8.2f} s {near:6.2f} s "
          f"{math.degrees(speed / miss):6.0f} deg/s {speed / 60:6.1f} m")
