# RMAP-5 planning studies

Arithmetic behind [the RMAP-5 record](../../docs/decisions/RMAP-5-planetary-missions.md). No Minecraft, no product changes. Run from the repository root: `prototypes/RMAP-5/run.sh <study>`.

| Study | Question |
| --- | --- |
| `Transfer` | Do patched conics work as a CORE-04 trajectory with the product's search and schedule? What does the Moon's gravity parameter change? |
| `Ascent` | How fast and how far downrange is a launch at each height, and how long does it take? |
| `Entry` | Which returns from the Moon land, skip or break up? How fast is a lunar descent at each height? |
| `Budget` | How heavy is a craft that does the whole mission, by engine and number of stages? |

Limits: `Ascent` and `Entry` are planar, with constant drag area; ascent steering is a simple gravity turn, not optimal, and orbit insertion is instantaneous. `Transfer` starts in the Moon's orbital plane.
