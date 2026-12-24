#!/usr/bin/env python3
"""How far a player who touches nothing drifts from a craft that moves at u in their region.

Replays, along one axis, what a flying player's client does each tick (LivingEntity.aiStep and
Player.travel, 1.21.1): components below 0.003 blocks/tick become 0, the player moves, then drag.
'towards' brakes towards the craft's velocity after vanilla's drag, as REGION-03 section 6 says.
'relative' keeps the player's own velocity relative to the craft and adds the craft's when moving.
"""
DEAD = 0.003
DRAG = {"horizontal": 0.91, "vertical": 0.6}


def drift(rule, u, drag, seconds=60, v0=0.0):
    """Drift (m) after `seconds`; u and v0 in m/s, the player starting at v0 (region's rest: 0)."""
    u /= 20
    v = v0 / 20 - (u if rule == "relative" else 0)
    x = 0.0
    for _ in range(seconds * 20):
        if abs(v) < DEAD:
            v = 0.0
        x += v + (u if rule == "relative" else 0)
        v *= drag
        if rule == "towards":
            v += u * (1 - drag)
    return x - u * seconds * 20


print("drift from the craft after 60 s without input, m (player starts at the craft's velocity)")
print(f"{'craft, m/s':>12} {'axis':>11} {'vanilla':>9} {'towards':>9} {'relative':>9}")
for u in (0.01, 0.03, 0.05, 0.1, 0.5, 2, 20, 50):
    for axis, drag in DRAG.items():
        print(f"{u:12} {axis:>11} " + " ".join(f"{drift(r, u, drag, v0=u):9.3f}"
              for r in ("vanilla", "towards", "relative")))
