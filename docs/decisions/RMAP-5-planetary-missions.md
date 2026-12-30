# RMAP-5: Planetary missions

Roadmap node **RMAP-5** in [the roadmap](../roadmap.md). Approved by the requester on 2026-12-23, with three choices of theirs: stage separation (§6), DEMO-6 after DEMO-4 and DEMO-5 (§7), and launches at normal speed (§9). The roadmap's rows win over §7 where they differ.

Goal, DEMO-6: build a craft, launch from Earth, orbit, fly to the Moon, land, set up a working structure, and return, with real ways to fail.

**Evidence.** *Study*: [`prototypes/RMAP-5/`](../../prototypes/RMAP-5/README.md), arithmetic, the transfer part on the real `core`. *Code*: this repository, or Minecraft 1.21.1 with NeoForge 21.1.268, read and not run. No part of this has been tried in the game; **[open]** marks what WORLD-01 must show.

## 1. Surface and space

Where they differ, the later [launch site and landing decision](WORLD-01-launch-site-and-landing.md) supersedes this section.

**Decision.** A craft is in one of two representations, never both:

| | In a surface dimension | In space |
| --- | --- | --- |
| Where | Overworld, or a new lunar dimension | A region of the space dimension (REGION-03) |
| True state | Minecraft position, velocity, attitude | Position and velocity about a body |
| Forces | Constant gravity of that body, thrust, drag | `core`: gravity, thrust, drag below 100 km |
| Ground | Real blocks | None: reaching the body's radius is an impact |
| Time warp | Unaffected; it has no trajectory | Stops at the atmosphere |

**The handover is low, about 3 km, and is not the edge of space.** Three heights that earlier documents blur stay separate: the handover (a change of representation), the top of the atmosphere (100 km, where drag ends) and orbit (a property of the path, never of a height).

| Height | Speed along the ground in a launch | Downrange |
| --- | --- | --- |
| 3 km | 17 to 194 m/s (1 to 10 blocks a tick) | 0.1 to 1.4 km |
| 10 km | 126 to 458 m/s | 2 to 7 km |
| 100 km | 1,870 to 2,810 m/s (93 to 140 blocks a tick) | 120 to 270 km |

(Study `Ascent`, five Earth launches.) Terrain cannot load at the speeds of the last row. At 3 km a 13 m craft is a quarter of a degree wide, so people on the ground lose little when it goes.

**Up:** at 3 km, or earlier if the craft is above 400 m and faster along the ground than 150 m/s. **Down:** below 2.5 km, once speed along the ground is under 150 m/s. The gap stops flip-flopping. A craft that never slows down enough reaches the surface as an impact. WORLD-01 may change these numbers.

**What is kept.** Height, velocity, attitude, ID, fuel, contents, occupants and seats. Velocity gains or loses the ground's rotation. Leaving out the Coriolis and centrifugal terms near the ground is an error below 0.1 m/s².

**Where a launch is on the globe.** Each surface dimension has one site direction on its body, and blocks east and south of its origin are metres along the surface from there. Some such rule is necessary: with a single launch point, two craft launched 5 km apart would appear inside each other. It changes CORE-02 §4's "surfaces are not mapped"; WORLD-04's spec makes that change. Earth's site is at 20.9° north, the angle between the Moon's orbit and the equator in our model (study), so once a day a launch due east enters the Moon's plane. The Overworld's sun keeps its own time, so day may turn to night at the handover.

**Landing place.** The player picks it before the handover: a point in the surface dimension, by default the last launch place. The craft arrives above it with its true height and motion. Where it came down on the globe is not kept. Craft with the same target keep their distances to each other.

**Together.** Craft linked by REGION-03 §2 hand over together. The procedure is REGION-03 §3's, with another dimension as the destination: load chunks first, then move in one tick.

**The visible cut [open].** Changing dimension makes the client build a new world and show a loading screen (code: `handleRespawn`). Above the build height it does not wait for terrain, and NeoForge lets a mod replace the screen. How long the cut is, and whether riders stay seated, is WORLD-01's main question.

**Rejected.**
- *Fly in the surface dimension to 100 km:* the table.
- *Terrain inside the space dimension:* the player's base is in the Overworld.
- *True state in space all the way to the ground:* flat blocks and a round body disagree by 8 m at 10 km on Earth and 29 m on the Moon.
- *Landing by menu:* removes the landing.

## 2. Failure

| Phase | Rule | Fails when |
| --- | --- | --- |
| Fuel | CORE-06 and CRAFT-03 | The tank is empty: the craft coasts on |
| Launch | Reaching space is not orbit | Too little speed: it falls back |
| Entry | Drag from height and speed; a load limit of about 12 g | Too steep: destroyed. Too shallow: it leaves the air again |
| Descent | Must be slow by the handover | Still fast at the surface: destroyed |
| Terrain | The hull's blocks swept along the tick's motion | Any contact beyond the touchdown limits |
| Touchdown | Vertical and sideways speed, and tilt | Gentle and upright: landed. Gentle but tilted: on its side, intact, and must be rebuilt (ASSY-01 handles that pose). Hard: destroyed |

The entry rule alone gives a real corridor. Returning from the Moon at 2,000 kg/m², a periapsis of 40 km lands at 8 g, 30 km at 14 g, 10 km at 22 g, and 50 km skips out. Heat and shields stay in SYS-03. Drag ignores attitude until then.

An uncontrolled craft always arrives too fast (over 100 m/s in the cases studied), so the outcome does not depend on whether anyone is online, as REGION-03 §8 requires. While a craft is airborne in a surface dimension its chunks stay loaded, so logging out cannot freeze it in the air. Players cannot leave their seats inside an atmosphere.

**Machinery** stays suspended in flight, with contents kept by ASSY-02. **The structure on the Moon** needs no new mechanism: the craft turns back into blocks, everything works, and the player reassembles only the part that flies home. DEPLOY-02 is for orbit.

## 3. Earth to Moon

**Decision.** Patched conics, as CORE-04 §8 describes: Kepler arcs joined at a body's sphere of influence (66,183 km for the Moon), leaving at 1.01 times the entering radius. The rule is the same for every body and its parent, so Earth to Sun works too.

A prototype on the product's `EventSearch` and `EventSchedule`, unchanged, flew from a 400 km orbit to a 100 km pass of the Moon and out again. Hand-off steps were at most 6 µm. The search agreed with sampling every second for 20 days. Building the path took 1.6 ms.

**Gaps it found, for CORE-05:**
1. `EventSearch.apsides` refuses anything but a `KeplerCoast`, so such a craft has no periapsis events and warp cannot stop at one.
2. `predictableUntil` walks segments up to 31 years ahead, so hand-offs must be cheap to find or the path must end at a horizon.

**Later models.** A restricted three-body or interplanetary model is another provider of the same three queries, with its own segments. Nothing is built for it now. Two things keep the door open: consumers take a `Trajectory`, never a `KeplerCoast` or elements, and the Moon moves at the right rate (§4).

## 4. DR-003 finding 7: the Moon's gravity parameter

**Decision.** A body's orbit about its parent uses the sum of both gravity parameters.

| | Earth's alone (now) | Sum |
| --- | --- | --- |
| Moon's period (observed 27.32 days) | 27.452 | 27.285 |
| Left-over pull at the L4 point | 3.3·10⁻⁵ m/s², about 120 km after a day | none |

Players would not notice either. The sum is chosen because Lagrange points do not exist without it, and because every reference case of CORE-05 and lunar planning would otherwise be redone. The merit DR-003 saw in the present value, that an object at the Moon's distance keeps pace with it, does not matter: at the edge of its sphere the Moon's own pull is 30 times larger.

**Cost: more than DR-003's "one constant".** `BodyCatalog` (orbit and the Moon's spin), `BodyTrajectories`, and the acceleration bound in `EventSearch`, which takes the parent's parameter and would be 1.2 % too small. Accepted suites may hold the old values. The Moon jumps in existing worlds; craft orbiting it move with it.

## 5. DR-003 finding 8: instruments, and CORE-08

**Instruments belong to FLY-02,** the node that makes craft change body in the game, so there is never a version that shows wrong numbers. They describe the current arc: apoapsis is shown only if the craft reaches it before a hand-off. Below that they show the next hand-off and the closest approach there. Landing instruments (height above ground, speeds, tilt) belong to CRAFT-05.

**CORE-08 can start now,** on two conditions written into its row:
1. It plans about one central body: rendezvous, Hohmann, Lambert. The Moon as a target moves to a new node, CORE-15. A plan that aims at the Moon while ignoring its gravity would be thrown away.
2. Targets are read as a `Trajectory`, and every result names its central body.

Without the first condition it would also build reference cases on the old lunar orbit.

## 6. What the roadmap is missing: stages

The superseded table says staging went into CORE-06 and CRAFT-03. Neither mentions it. The mission needs about 17.9 km/s; the placeholder craft has 0.5.

| Exhaust velocity | Start mass to bring 10 t home: 1 stage | 3 stages | 5 stages |
| --- | --- | --- | --- |
| 3,000 m/s (placeholder) | impossible | 13,300 t | 7,500 t |
| 4,400 m/s (best chemical) | impossible | 965 t | 830 t |
| 9,000 m/s (nuclear, but with launch thrust: fictional) | 110 t | 85 t | 84 t |

(Study `Budget`; tanks and engines 5 % of each stage.) About 1,000 t is some 1,000 blocks of propellant, a large but buildable rocket.

**Decision (requester: prioritise realism):** realistic engines, and stage separation as a node, CRAFT-08. A decoupler block splits the craft's record in two; no world block is touched. **Rejected:** no stages, and engines tuned to 9,000 m/s. It saves a V1 node, but rocket design loses its point. Docking and refuelling also work, but belong to phase 7.

## 7. Nodes

All V1 nodes have an independent suite. "Now" means as soon as RMAP-5 is done.

| ID | Node | Type, level | Depends on | Tiers | Can start |
| --- | --- | --- | --- | --- | --- |
| BODY-03 | Orbits use the sum of gravity parameters | impl, V1 | BODY-02, CORE-07, CORE-11 | standard / standard / standard | Now |
| CORE-05 | Patched-conic trajectories | impl, V1 | CORE-07, BODY-03 | advanced / advanced / advanced | After BODY-03 |
| CORE-09 | Atmosphere and drag | impl, V1 | CORE-06, CORE-05, BODY-02 | advanced / advanced / advanced | After CORE-05 |
| CORE-15 | Lunar transfer planning | impl, V1 | CORE-05, CORE-08 | advanced / advanced / advanced | Before DEMO-5 |
| WORLD-01 | Prototype: surface to space and back | research, review | FLY-01, REGION-02 | advanced / advanced / — | Now |
| WORLD-02 | Lunar surface dimension | impl, V0 | SPACE-02, REND-10 | standard / standard / — | Now |
| CRAFT-05 | Flight near the ground and touchdown | impl, V1 | REGION-04, CTRL-01, CORE-09 | advanced / advanced / advanced | Before DEMO-4 |
| WORLD-04 | Ascent to space | impl, V1 | WORLD-01, CRAFT-05, IMPACT-01 | advanced / advanced / advanced | Before DEMO-4 |
| FLY-02 | Craft change central body; instruments | impl, V1 | CORE-05, IMPACT-01, UI-02 | advanced / standard / advanced | Before DEMO-4 |
| CRAFT-08 | Stage separation | impl, V1 | ASSY-02, CRAFT-02, CRAFT-03, IMPACT-01 | advanced / advanced / advanced | After ASSY-02 |
| WORLD-05 | Entry, descent and landing | impl, V1 | WORLD-04, WORLD-02, ASSY-02 | advanced / advanced / advanced | After ASSY-02 |
| UI-04 | Lunar transfers in the map view | impl, V0 | UI-03, CORE-15, FLY-02 | standard / standard / — | After UI-03 |
| REND-09 | Entry effects (gates nothing) | impl, V0 | WORLD-05, REND-07 | standard / standard / — | After WORLD-05 |
| DEMO-6 | First lunar mission | gate | WORLD-05, FLY-02, UI-04, CRAFT-08, DEMO-4, DEMO-5 | — | |

**Done when:**

- **BODY-03:** one rule gives every orbit's parameter and all four uses above take it; the Moon's period is 27.285 days and it still turns once per orbit; event bounds hold against dense sampling; affected suites are updated by the verifier.
- **CORE-05:** position and velocity are continuous at each hand-off within a stated tolerance; the path is the same however it is queried; no hand-off is missed or repeated, including grazing passes; apsis events work on every arc; an orbit that cannot leave its body costs no more than today.
- **CORE-09:** density against published standard-atmosphere values; drag in burns and coasts agrees with independent integration, from launch to an 11 km/s entry; without an atmosphere results are bit-identical to CORE-06; warp stops at the atmosphere.
- **CORE-15:** from a stated low orbit it finds a departure that passes the Moon at a chosen height, and a return with a chosen entry periapsis; flown with finite burns, both arrive within stated tolerances.
- **WORLD-01:** two players in two placeholder craft cross both ways at up to 250 m/s; the report gives the length of the cut, what observers see, lost riders or duplicates, the view at 3 km, and the height and speed limits that chunk loading allows.
- **WORLD-02:** a player walks and builds under lunar gravity, which also acts on items, mobs and falling blocks; Earth, Sun and stars stand where the site says; relief stays below 200 blocks; other dimensions are unchanged.
- **CRAFT-05:** the placeholder lifts off, hovers and lands in the Overworld, seen by a second player; the three touchdown outcomes follow the limits at any attitude; no hull passes through terrain at any speed reached; a restart or logout in flight neither loses, doubles nor freezes the craft.
- **WORLD-04:** a craft launches to orbit from the Overworld and from the Moon; height, velocity, ID, fuel and seats are kept at the handover; one without enough speed falls back; two launched side by side stay side by side; killing the server at any step leaves one craft.
- **FLY-02:** a craft flies to the Moon and back with the clock running and across restarts; regions and the sky show no step at a hand-off; instruments follow §5.
- **CRAFT-08:** separation loses and duplicates nothing; both parts move on from the same state with their own mass and fuel; occupants stay with their part; a restart at any step recovers.
- **WORLD-05:** entries land, skip or break up as §2 says; the player picks the landing place; a player-built craft lands on Earth and Moon, becomes blocks, and part of it is reassembled and leaves; nothing is overwritten.
- **UI-04:** a player plans a flight to the Moon and back in the map, and the flight matches the plan.

**DEMO-6 stays after DEMO-4 and DEMO-5** (requester), although it does not use orbital deployment: work will be done in order anyway, and earlier phases may still change what this one rests on. The other nodes depend only on what they need.

## 8. Notes for nodes already planned or under way

| Node | Why it matters now |
| --- | --- |
| **REGION-04** (planning) | Its new save format should say where a craft is as dimension plus position, or "in space": today's record has a position with no dimension. The transfer procedure should take the destination dimension as an input. The 2 s between recentrings must be adjustable: at 12 g a craft gains 235 m/s in that time. |
| **CORE-14** | State the guarantee per arc, and for arcs that start at a hand-off, about the Moon too. |
| **IMPACT-01** | Register craft as `Trajectory`. "Contact with a body destroys" stays true: landings leave space before contact. |
| **ASSY-02** | Give the hull's blocks to terrain collision, and allow a craft's contents to be split. |
| **CRAFT-02, CRAFT-03** | Derive a drag area. Choose engine and tank figures from §6's table. |
| **UI-03** | Draw each arc about its own body. |

## 9. Deferred

- Faster-than-normal launches: orbit takes 8 to 9 minutes in most cases studied, and an entry from the Moon 3 to 5. That does not need the "bounded physics acceleration" DR-001 left open. `core` runs on universe time, so it can be added. For testing, `/tick rate 100` runs the game, clock and burns at five times normal speed if the machine keeps up, and `/tick sprint` as fast as it can: each executed tick is the same 50 ms step (code: `ClockTicks`). CRAFT-05, WORLD-04 and WORLD-05 must keep this true.
- Heat, shields, lift, parachutes, wind, aircraft, landing legs.
- Three-body dynamics, precision landing by geography, vacuum on the lunar surface (SYS-04).
