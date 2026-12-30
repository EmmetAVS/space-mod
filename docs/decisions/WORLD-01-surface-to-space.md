# WORLD-01: Crossing between a surface dimension and space

Roadmap node: **WORLD-01** ([the roadmap](../roadmap.md)). Requirements: [the task spec](../tasks/WORLD-01-surface-to-space.md), contract revision `61e84961b11cdaa80eb2fc67478b7b61996182ef`. Design and history: the [ExecPlan](../exec-plans/active/WORLD-01-surface-to-space.md). Prototype: [`prototypes/WORLD-01/`](../../prototypes/WORLD-01/README.md), on the product at commit `0e4869d`.

What this report proposes binds nothing until a spec says so.

## Answers

**Can two players in two craft cross both ways at up to 250 m/s? Yes.** They did in the requester's sessions, side by side, one after the other, at a slant and both in one craft, over the Sahara site and up only over Cape Canaveral.

**How long is the visible cut, and how is it hidden?** With the recommended way, `hold` with lean buffers, 37 to 99 ms at render distance 10, and the longest time without a new frame is 16 to 54 ms. The last picture of the old world stays until the new one is right, then fades over 0.2 s. No wrong frame was visible in 58 recorded crossings, except one frame under a held picture at 95 %. The exception is **each client's first crossing**: 263 to 1,120 ms, most of it the first drawing of space's sky. Loading that sky beforehand should remove it; this was not built.

**What do observers see?** Craft that cross together never lose each other for longer than the cut. If one crosses 3 s before the other, each is missing from the other's view for those 3 s. Somebody on the ground sees the craft shrink to a point and lose it at 3 km; it returns at 2.5 km.

**Is anyone lost or doubled? No,** in every scenario, and in all 18 cases of disconnecting, stopping, killing and refusal.

**What is the view at 3 km?** On the surface, plain sky: Minecraft's fog hides the ground. In space, as the product draws it, a flat beige and orange planet. The change is obvious unless space first shows the surface's sky and lets it fade with height, as the prototype does.

**Which heights and speeds work?** 3 km up and 2.5 km down at up to 250 m/s vertically. Along the ground, terrain keeps up at 100 m/s where it is new and at 200 m/s where it is finished, not at the 150 m/s RMAP-5 assumed for both.

## Recommendation for the crossing

### Step by step

1. **5 s ahead,** estimated from velocity and acceleration: ask for the chunks at the destination, 3 around each craft. The craft flies on where it is. Ask again every tick, because the place moves.
2. **2 s ahead:** tell the riders' clients. They start keeping each finished frame.
3. **When the limit is reached and every arrival chunk is ready:** cross, for all linked craft, in one tick. If they are not ready, fly on.
4. **In that tick:** open one bundle for each rider's connection; replace the craft record's whole place (side, position, velocity, attitude, orbit, region) in one assignment; make the new entity; move each rider and seat them in their old seat; discard the old entity; send the clock; send the chunks around the rider, nearest first; close the bundle.
5. **On the client:** show the kept picture until its player sits in the right craft under the right sky, at most 2 s; then fade it out over 0.2 s. Open no screen, and keep the view the mouse last gave.

The single assignment is what makes a crash harmless: no save can hold half a crossing.

### What the prototype had to change in Minecraft

| Problem | Change |
| --- | --- |
| The stall is the *deleting* of the old world's graphics buffers, one by one, nearly all of them empty: 8 s going down at render distance 32 | Make a buffer's graphics objects when it is first filled (`LeanBuffers`) |
| NeoForge makes the server wait for the terrain under everything that moves, 5 to 15 s at a time over new terrain | Exempt flown craft and their riders |
| Where a chunk runs no entities, Minecraft takes the craft away from its own riders | Keep it known to them (`keepKnown`) |
| Light above y 2047 is looked up at a place deep underground, so riders and the player's arm turn black from 1,985 m up. `BlockPos.asLong` has 12 bits for the height | Look it up just above the build limit |
| Players are drawn only within some 80 blocks, and only once the cube around them is built, so riders were missing after a crossing | Draw riders whenever their craft is drawn |
| A seated player's chunks move only when their client sends something, and one busy with a new world does not. A craft was lost in space this way | Move their chunks every tick |
| A server stopped while terrain is being made can fail to end | Try each chunk once a pass |

### What the player sees should change with height, not with the dimension

- Up to 3 km the space dimension shows the surface's sky exactly as Minecraft last drew it; from there it gives way to space, until 12 km. The orbit panel appears halfway, at 7.5 km.
- The drawn clouds are a shell without thickness at 8 km. Passing it changed the picture over the Sahara by 32 to 72 % of full brightness in one frame, computed from the shader itself. They now fade out near the viewer's own height. The requester had marked the jump, and rated the same flight 5 of 5 after the change ("still super smooth").

## Measurements

### Cut and stall

Milliseconds, both clients, all sessions. A normal frame takes 9.

| Way | Render distance | Going | Crossings | Cut | Stall | Wrong frames seen |
| --- | --- | --- | --- | --- | --- | --- |
| `hold`, lean | 10 | up | 20 | 37–99 | 16–54 | 1 frame, see below |
| | 10 | up, a client's first | 6 | 263–1,120 | 225–947 | none |
| | 10 | down | 4 | 39–54 | 18–22 | none |
| | 32 | up | 2 | 163, 200 | 131, 171 | none |
| | 32 | down | 2 | 71, 91 | 53, 71 | none |
| `hold` | 10 | up | 23 | 90–437 | 61–371 | none |
| | 10 | down | 21 | 278–761 | 258–730 | none |
| | 32 | up | 4 | 300–1,326 | 266–1,275 | none |
| | 32 | down | 2 | 7,985, 8,086 | 7,963, 8,051 | none |
| `clear` | 10 | up | 4 | 144–525 (3) | 129–451 (3) | no world, wrong sky |
| | 10 | down | 4 | 301–418 | 291–406 | no world |
| | 32 | up, down | 4 | 368, 371; 8,163, 8,261 | 335, 360; 8,153, 8,251 | no world, wrong sky |
| `vanilla` | 10 | up | 2 | 201, 216 | 112, 135 | no world, loading screen |
| | 10 | down | 4 | 474–569 | 441–535 | no world, loading screen |

- **The target** (100 ms each, `hold`, render distance 10) is met with lean buffers, also with 100 ± 30 ms of delay each way, except at a client's first crossing. Without them it is missed.
- **First crossings.** Drawing space's sky for the first time took 184 and 191 ms in the third session, 256 and 257 in the fourth, 846 and 830 in the fifth. In the fifth the Earth's shader was new to the machine, which may explain the rest; that was not checked. One first crossing was never complete, because the step was repeated as the picture became right, 1,120 ms after the crossing; it is counted with that figure.
- **Two crossings up at render distance 32 are left out of the lean rows** (cut 1,142 and 1,206). The Overworld they left had been made before lean was switched on, so they show the old cost.
- **The one wrong frame:** a client with delay did not yet know its seat, under the held picture at 95 %. The client now waits for the seat, and it did not come back; nor was the delay flown again.
- At render distance 32, `hold` waited its full 2 s and gave up in the crossings that took 8 s.

The requester flew the three ways at 50 m/s without being told which was which. They gave no numbers, and called `hold` "definitely smoother", the others "pretty good" or "not bad". They noticed the stall only at render distance 32. Their only rating is the 5 above.

### What is kept

Computed by `tools/analyze.py` from the server's log with its own arithmetic, over 58 crossings: at most 7.5 × 10⁻⁶ mm, 2.4 × 10⁻¹⁰ mm/s and 3.5 × 10⁻¹⁴ degrees off (allowed: 1 mm, 1 mm/s, 0.001°). IDs, fuel and seats were equal every time.

### Server time of the crossing tick

**The 50 ms target was missed in 5 of 58 crossings,** all in the first session: 53, 62, 79, 97 and 180 ms. The cause was not found. In the four later sessions the most was 23 ms. Server and both clients shared one computer. With eight test servers running at once one scenario's crossing took 259 ms, and 10 ms when run alone, so a busy computer is a possible cause.

### Keys, mouse, screens, sounds

- With `hold`, a held W was lost for 0 s, the view followed the mouse, and an open chat stayed open.
- Sounds were not recorded or listened for. By reading the code, Minecraft stops all of them whenever the client's world changes, whichever way the cut is hidden. The prototype's craft makes none.

### Terrain at speed

View distance 10, median of three runs, with the prototype's changes. *Not running*: share of ticks in which the craft's own chunk ran no entities. *Ahead*: terrain in front of the craft after 10 s.

| m/s along the ground | New: not running | New: ahead | Finished: not running | Finished: ahead |
| --- | --- | --- | --- | --- |
| 25 | 0 % | 178 m | 0 % | 183 m |
| 50 | 0 % | 172 m | 0 % | 180 m |
| 100 | 0 % | 50 m | 0 % | 174 m |
| 150 | 41 % (12–67) | 1 m | 0 % | 161 m |
| 200 | 83 % | 0 | 0 % | 65 m |
| 250 | 89 % | 0 | 25 % | 0 |

- View distances 5 and 20 give the same picture at 50, 100 and 250 m/s, except one run of three at view 5 over new terrain, which fell behind at 100 m/s.
- In Minecraft as it is, a rider at 150 m/s over new terrain has no craft in 65 % of ticks, and at 250 the server stands still for 9 s of a 10 s flight. With the changes nobody lost their craft at any speed.
- Asking for chunks 5 s ahead along the path keeps terrain in front of the rider, but the craft's own chunk is ready no sooner over new terrain.
- **Coming down onto new terrain** at 50 to 250 m/s, the arrival chunks were ready 0.7 to 1.2 s after asking, so no crossing was late. The whole view was there 6 to 7 s after the crossing, with 1.2 to 2.0 km left above the ground (medians), long before the ground is in view.

All figures: [`terrain.md`](../../prototypes/WORLD-01/results/terrain.md).

### Who sees what

| Watcher | The crossing craft |
| --- | --- |
| In a craft that crosses in the same tick | Missing only while the new world is built; the held picture shows it meanwhile |
| In a craft that crosses 3 s later or earlier | Missing for 3.0 to 3.5 s, up and down |
| On the ground | Known to the client up to 3,005 m and again from 2,498 m. As Minecraft draws it, it is gone at 160 m, by fog, or at 640 m at most. The prototype draws it nearer and as much smaller, so that it shrinks to a point ("the transition to become smaller looks nice"). Only within 160 blocks horizontally |

Riders went missing for moments, or turned black, in the first two sessions; both causes are in the table of changes. In the last three no frame showed a craft without its rider.

### Disconnects, stops, kills, refusal

18 of 18 pass, up and down: orderly stop and kill just before and just after the crossing; kill with only the craft records, or only the player data, written since; a rider who disconnects before or in the tick; another mod refusing a rider. A refused rider stays behind and the craft goes on. See [`restarts.md`](../../prototypes/WORLD-01/results/restarts.md). The server was not killed at every single step of the crossing; that is WORLD-04's.

**Cases that failed,** and were mended: riders black or missing, and the craft lost in space (above); a craft that jumped by 0.4 m at the start of the flight to orbit, a fault of the script. One is not mended: **Minecraft's terrain generator can stop for good.** One of its threads died of a race in the light engine, with no class of the prototype involved, and no chunk was finished after that. A craft waiting for its arrival chunks would then wait for ever.

## The view at 3 km

The same craft, held still, render distance 10, at noon. The craft is left out of four of the five views, since it would hide them.

![The view at 3 km: the Overworld, the space dimension with the surface's sky, and the space dimension as the product draws it](../../prototypes/WORLD-01/results/view-at-3-km.jpg)

- **Overworld to space as the product draws it (first and third rows):** blue becomes beige above and orange below, and the sun disappears behind the drawn clouds. The planet is one flat colour, because the Earth's map has one pixel for 20 km. Below 1 km the product draws no Earth at all, so an early crossing at 450 m leads into black.
- **Overworld to space with the surface's sky (first and second rows):** the same colours, sun and horizon. The difference a player can notice is a stop of a few frames.
- The ground is seen from 3 km on neither side. On the surface it appears only within the render distance.

## RMAP-5 §1, statement by statement

| Statement | Result |
| --- | --- |
| A craft is in one of two representations, never both | **Confirmed.** Holds at every tick, and after every stop and kill |
| The handover is at about 3 km, not the edge of space | **Confirmed.** It can be hidden there. No other height was compared |
| Terrain cannot load at the speeds higher up | **Confirmed,** and it starts lower: new terrain falls behind between 100 and 150 m/s |
| At 3 km people on the ground lose little | **Confirmed,** more than claimed: Minecraft stops drawing the craft at 160 to 640 m |
| Up at 3 km; down below 2.5 km | **Confirmed.** Crossing below 1,985 m would avoid the fault with light, but the mend is small |
| Up earlier, above 400 m, if faster than 150 m/s along the ground; down only below 150 m/s | **Replace** by the speeds below. The rule works, but one speed for both ways has no margin: a craft at 150 m/s changes sides with every rounding |
| The gap stops flip-flopping | **Confirmed** for height, **not** for speed |
| A craft that never slows down reaches the surface as an impact | **Open.** Not built |
| Height, velocity, attitude, ID, fuel, occupants and seats are kept | **Confirmed.** Contents: open, the placeholder craft has none |
| Leaving out Coriolis and centrifugal terms near the ground is an error below 0.1 m/s² | **Open.** Flight on the surface was scripted |
| One site for each surface dimension; blocks are metres from there | **Confirmed.** It keeps craft side by side |
| Earth's site is at 20.9° north | **Confirmed** as workable. The longitude was left open: see below |
| Day may turn to night at the handover | **Open.** Sessions ran at local noon |
| Landing: the player picks the place; where it came down on the globe is not kept | **Replace** the second half: see below |
| Craft with the same target keep their distances | **Confirmed** |
| Linked craft hand over together, chunks first, then in one tick | **Confirmed** |
| The visible cut [open] | **Answered** above. Riders stay seated |

### Proposed limits

| | Proposed | Why |
| --- | --- | --- |
| Up, by height | 3 km | As before |
| Up, by speed | Above 400 m and faster along the ground than 100 m/s over new terrain, 200 over finished | What terrain keeps up with on the test computer |
| Down | Below 2.5 km and clearly slower along the ground than the limit for up, for example 80 m/s over new terrain and 160 over finished | Gives speed the gap that height has. The two values are a suggestion and were not flown |
| Above the limits | The craft stays known to its riders, and nothing waits for chunks | Then too much speed costs terrain, not the craft |

These speeds are one fast computer's. If one number is wanted, take 100. RMAP-5's five launches move at 17 to 194 m/s along the ground at 3 km, so 100 would send some of them across before 3 km. Space should then show the surface's sky and an Earth below 1 km too.

### Proposed launch site and landing rule

Both come from the requester's questions, and neither was tested.

- **Launch site:** one fixed place for each world, by default the coast of Yucatán, 20.9° north and about 90.4° west. The latitude is RMAP-5's; the coast gives something to recognise. The requester agreed to it.
- **Landing:** every place in a surface dimension has one place on the globe, on the way down as on the way up. A craft that comes down near the home site arrives over the point its player picked; far from it, at the coordinates that lie under it. The requester wants the same coordinates to show the same view landing as taking off. As it stands, RMAP-5 lets a craft enter over the Pacific and land at a base in Mexico. The cost: the player must aim, and a bad miss ends far from home. A first value for "near": 100 km.

## Statements in other documents that should change

- **RMAP-5 §1:** as in the table.
- **`docs/architecture.md` §10:** "where the craft came down on the globe is not kept", if the landing rule is accepted; "WORLD-01 tests it" is done. §14: "How visible the change between surface and space is" is answered.
- **CORE-02 §4:** "surfaces are not mapped onto this frame" is no longer true once WORLD-04 maps them, as the roadmap already says.

## For the nodes that follow

**WORLD-04** can reuse the order of the crossing, the arithmetic (`Mapping`, `Site`), the bundle, `Hold`, `LeanBuffers`, the surface's sky (`Veil`, `SurfaceSky`), the fading clouds, and the check that recomputes what is kept. It must decide:

- the limits, and how the server knows whether terrain is finished;
- when to load space's sky before the first crossing;
- how long to wait for arrival chunks that never come, and what happens then;
- the launch site, and whether the Overworld's time of day follows the globe. Somebody who comes from a long orbit must be sent the time, or they see an old sky;
- the sky of other bodies. The requester asked that the Moon must not look like the Overworld. The prototype draws the surface's sky for the Earth alone; it should come from the surface dimension of the body (also **WORLD-02**).

**WORLD-05** can reuse the way down and the rule for several craft with one target (`Landing`). It must decide the landing rule and what "near" is, show the player where a descent will end, and handle craft that arrive too fast.

**CRAFT-05** can reuse flight that does not wait for terrain (`EntityMixin`, `ServerPlayerMixin`, `ServerChunkCacheMixin`), `keepKnown`, the riders' chunk moves and the light above y 2047. It must decide what a craft meets where its terrain is not there yet. It and **CORE-09** must not rely on a packed `BlockPos` above y 2047.

**REND-14** (sharper maps): the requester saw the map's pixels, from 166 km up in one note, and asked for more detail, "specifically when you are lower". Its "Done when" speaks of low orbit; the climb from about 8 to 100 km needs it more.

**No node yet:** craft seen from the ground beyond Minecraft's range. REND-06 covers space alone.

## Not tested

- Engines, gravity, drag and contact with the ground. All flight was scripted.
- Player-built craft, more than two players, a real network, any other computer or graphics card.
- Any body but the Earth, Yucatán, landing far from the site, crossing by night.
- Coming down over Cape Canaveral. The second site was flown up only.
- Lean buffers at render distance 32 with delay, and `clear` and `vanilla` with delay.
- Preloading space's sky.
- In flight to a 20,000 km orbit the requester noted no shaking or jumping of the Earth; the recorder does not measure it. Single frames of 40 to 125 ms after the crossings are not explained.

## Conditions and commands

Apple M5 Pro (15 cores), 24 GB, macOS 26.6, on mains power; Minecraft 1.21.1, NeoForge 21.1.268, Java 21. Server, delay proxy and both clients on one computer. Render distance 10 unless stated. The space dimension has 1,024 blocks of height. World seed 1.

| Figures | Command, from the repository's root | Results |
| --- | --- | --- |
| Cut, stall, what is kept, observers, keys, pictures | `prototypes/WORLD-01/tools/session.sh [--step N]`, then `tools/analyze.py` | `results/session-20261229-134808.md` (steps 1–15), `-194225` (15–22, 26), `-201609` (23–26), `-210026` (27–30), `-230328` (27 again) |
| Scenarios with simulated players | `tools/scenarios.py --jobs 8` | 18 of 18 as they must be; one of them has to fail, and does |
| Disconnects, stops, kills, refusal | `tools/restarts.py` | `results/restarts.md` |
| Terrain | `tools/terrain.py base` and the other sets | `results/terrain.md`; 2026-12-28, not repeated since |
| The clouds' jump | `tools/clouds.py` | printed |

Step numbers changed after the first session. Between sessions the prototype was mended, so a figure belongs to its session's code. Every scenario of the spec and every step of its session has run. The session was spread over five sittings instead of one of at most 40 minutes.
