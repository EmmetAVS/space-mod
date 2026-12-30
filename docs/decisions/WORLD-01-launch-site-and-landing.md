# WORLD-01: Launch site and landing rule

Roadmap node **WORLD-01** in [the roadmap](../roadmap.md). Decided by the requester on 2026-12-29, after accepting WORLD-01. It supersedes [RMAP-5 §1](RMAP-5-planetary-missions.md#1-surface-and-space) where the two differ; the rest of that section is unchanged here.

## Context

RMAP-5 §1 gave each surface dimension one site on its body, at 20.9° north for the Earth with the longitude left open, and had the player pick the landing place without keeping where the craft came down on the globe. A craft could then enter over the Pacific and land at a base in Mexico. The [WORLD-01 report](WORLD-01-surface-to-space.md#proposed-launch-site-and-landing-rule) proposes both points below from the requester's questions. **Neither was tested in the game.**

## Decision

**Launch site.** One fixed place for each world. The Earth's is by default on the coast of Yucatán, 20.9° north and about 90.4° west. The coast gives something to recognise.

**Landing.** Every place in a surface dimension has one place on the globe, on the way down as on the way up, so that the same coordinates show the same view landing as taking off. A craft that comes down near the home site arrives over the point its player picked; far from it, at the coordinates that lie under it.

## Left open

- How near "near" is: 100 km is the report's first value (WORLD-05).
- How the player is shown where a descent will end (WORLD-05).
- The Moon's site (WORLD-02).
- The height and speed limits of the crossing. The report proposes replacing RMAP-5's single 150 m/s; WORLD-04's spec sets the values.

## Rejected

*RMAP-5's rule, where the place on the globe is not kept:* the landing point would have no relation to the flight that led to it.

## Consequences

The player must aim the descent, and a bad miss ends far from home.
