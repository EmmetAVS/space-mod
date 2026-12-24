# REND-05: Seeing craft beyond the interaction region, and the hand-over

Roadmap node: **REND-05** ([the roadmap](../roadmap.md)). Requirements: [the task spec](../tasks/REND-05-distant-spacecraft-rendering.md), contract revision `f343c47`. Design and history: the [ExecPlan](../exec-plans/active/REND-05-distant-spacecraft-rendering.md). Prototype: [`prototypes/REND-05/`](../../prototypes/REND-05/README.md).

## Answers

**Is a passing craft visible at its correct relative position? Yes**, for a seated viewer, when every craft is drawn from its state (`single` below). Against truth computed from the server's records, the draw log shows 0.000 m for coasting craft in every seated step, at passing speeds from 5 m/s to 15 km/s, and at most 0.34 m (0.17 pixel) for a craft under thrust about 1.4 km away. The picture check, which reads the finished frame, found the craft within 0.62 pixel of its true place in passes at 300 m/s. The faster passes were measured from the draw log only, and the requester did not say whether they saw them.

**Does the hand-over ever show two copies or none? No**, under either policy, in what was tested: 0 missing and 0 double craft-frames in 367,620 craft-frames and 72 hand-overs of the session; one copy in all 12,038 checked pictures; and 0 in the simulation's 10,747 hand-overs per policy. Conditions: one client, one craft design, a local connection (with 100 ms added each way in four steps), and the picture check in four steps only.

"Without a jump" holds for `single` alone.

## Recommendation: draw every craft once, from its state (`single`)

| | `switch` (entity when there is one) | `single` |
| --- | --- | --- |
| Step at a hand-over | 0.1 to 0.8 m at low speed, 1 to 5 m at 50 m/s, 12 to 32 m at 300 m/s | 0.000 m at all 36 |
| Error while the entity is drawn | about 0.1 s of the craft's motion | none measured |
| Picture check, worst offset | 174 pixels | 0.62 pixel |
| Missing or double frames | 0 | 0 |

The product draws an entity about 100 ms behind the time the rest of the frame shows (predicted at planning, confirmed here), so changing between the entity and the state moves the craft by that much of its motion. In `single` nothing changes at a hand-over: the entity only adds interaction, and the client puts it where the craft is drawn.

The recommendation rests on the measurements. The requester rated two steps only (both 5 of 5), marked no hop under `switch`, and wrote "looks great" about a `switch` pass at 300 m/s, so the session does not show that a viewer notices the difference.

**Not tested:** clicking or boarding an entity that `single` has moved. REND-06 must test it before adopting the policy.

### What the server sends

- **What:** per craft, its ID, orbit anchor, the record's time, rotation, spin, throttle, whether it thrusts and steering; when it ends, the time and whether it was destroyed. A floating viewer also gets their region's frame.
- **To whom:** every player in the space dimension, for craft within 100 km, dropped beyond 110 km.
- **How often:** once, then only on a change. Under thrust, again when coasting from the last record would be more than a quarter of a pixel off at the craft's distance (at least 2 cm).

### How the client draws it

- Evaluate the history of records at the display time, so a change shows when it happened.
- Seated viewer: place other craft relative to their own craft as drawn, `M (r − r_own)`. Floating viewer: relative to the region frame.
- Beyond half the far-plane distance, move the drawing towards the eye and shrink it by the same factor. The picture is unchanged and depth order is kept.
- Blend the hull into a 2-pixel point between 4 and 2 pixels of hull length. The point dims to 60 % with distance and no further.
- Do not draw a craft whose line of sight passes through the body.

## What this means for REGION-03

- A pass needs no shared region to be seen. Without a merge, `single` and `switch` both had no error at 50 and 300 m/s; `single` also at 3 and 15 km/s. A region is needed for contact, boarding, clicking and walking between craft, which this node did not study.
- Seeing no longer constrains the merge and split distances with `single`: hand-overs had no step at 143 to 181 m, on either side of merges and splits.
- A **floating** player is the exception, and needs attention there:
  - After a merge, creative flight's braking removes the velocity the player was given, and their craft drifts away from them.
  - The product takes a floating player's sky from a craft within 128 m (FLY-01). In `pass-50-floating` there was none for about 6 s in each policy's step, and the sky changed to the default scene, with the Earth below, then back. The requester saw this and marked it. The region frame could supply the sky instead.
  - At a split, both craft were drawn up to 2.3 m off for 5 frames (about 40 ms) in the `single` step. The client used the new region frame on receipt, a tick before the player began to move in it. The player's own position is in present time while craft are drawn 127 ms behind, so the two need to be put on one timeline; a change to when the frame is used would not by itself do that.

## A craft close by in Minecraft but in another region (REGION-02 §6.2)

`single` draws it at its true relative position and moves the client's entity there. The server still has the entity at the other place, so interaction with it would be wrong or refused; this was not tried. `switch` would draw it where the entity stands, up to 123 m off. The simulation covers this case for drawing; the session is not known to have produced it.

## Session

The requester ran all 27 steps on 2026-12-23 at commit `ae763dd`. Apple M5 Pro, 24 GB, macOS (Darwin 25.6.0), window 3024×1898, render distance 10, V-sync off, at most 120 frames a second, server and client on one machine through the delay proxy. The session starts at a 70° field of view; the requester later set 110° and used the zoom key, and viewed steps 1 to 5 mostly in third person. Position errors in metres do not depend on this; the pixel limits below are for 1080 pixels high at 70°.

### Figures against the targets (spec R7)

"Draw log" is what the client issued per frame; truth is computed by `tools/analyze.py` from the server's per-tick log.

| Quantity | Measured (`single`, recommended) | Target met |
| --- | --- | --- |
| Drawn against true relative position, m or pixels | 0.000 m coasting; 0.34 m (0.17 px) under thrust; 2.3 m for 5 frames floating | Yes, except those 5 frames. `switch`: no, up to 32 m |
| Copies of each expected craft | exactly 1 in every frame; longest run of 0 or 2: none | Yes, both policies |
| Step at a hand-over, and within 0.5 s | 0.000 m | Yes. `switch`: no, 0.1 to 32 m |
| Picture check: copies; offset | 1; at most 0.62 px | Yes. `switch`: offset no, up to 174 px |
| Rider camera against the seat's eye point | 0.0000 m | Yes |
| Display time behind the server's clock, no added delay | median 125 to 127 ms, most 167 ms | Yes (with delay: median 250, most 290 ms) |
| State traffic per craft | coasting: about 190 bytes once, then 0; thrusting within 2 km: about 0.55 kB/s; a craft kicked back and forth (`edge`): about 60 B/s | measured |
| Frame interval, with and without `crowd` | median 9.2, p99 10.0 ms in both; craft drawing p99 0.19 ms with 21 craft, at most 0.08 ms with one. The frame cap hides small differences | measured |
| Server time | table: median 13, p99 80 µs a tick; per viewer 2 to 14 µs median | measured |

Step 14 drew one craft in 84 frames beyond the 100 km within which it was expected; it is dropped only beyond 110 km. A craft destroyed while drawn from its state (step 16) was drawn in 2,647 frames before its end and none after.

### What the requester reported

| Report | Finding |
| --- | --- |
| "splotches/flashes of white" in the other craft's engine, "in all of these" | The throat disc of the engine bell is 3 cm behind the rear of the hull, which the depth buffer cannot tell apart from about 150 m. A fault of the product's geometry that only shows at a distance. The prototype now draws the nozzles with a depth offset. The requester looked again at `2d841fb` and reported that everything looked good. |
| A white ring where the engine cone meets its flat end, "in all engines", "a problem for a while" | A fault of the product at any distance, not changed here. In `NozzleGeometry.bellLining` the throat disc has radius 0.95 × the throat's (about 0.40 m), but sits 3 cm down the cone, where the lining's radius is about 0.44 m. The hull can be seen through that gap at an angle. Widening the disc to about 0.45 m should close it (from reading the geometry; not tried). |
| In third person the watched craft left the view; the view jittered | The session's automatic view aims from the seat, not from the third-person camera. A fault of the session tool; the jitter was not examined. |
| "hard to see when it leaves" | The point is 2 device pixels, which is one logical pixel on this display. REND-06 should size it by the display's scale. |
| The view of the Earth changed and changed back; a flicker | The floating player's sky, and perhaps the split's 5 frames, both above. |
| "looks so good", "clear", "looks good" (burn, picture steps) | – |

## Evidence without a window (spec R5)

From the repository's root. All were run again for candidate C1, on the code of `2d841fb`. `core/`, `mod/` and the other prototypes are unchanged, and the prototype is a build of its own, so none of it is in the product's jar.

| Command | Result |
| --- | --- |
| `./gradlew -p prototypes/REND-05 test runGameTestServer` | 23 unit tests pass; all 123 GameTests pass, the product's and REGION-02's among them |
| `python3 -m unittest discover -s prototypes/REND-05/tools` | 11 pass |
| `prototypes/REND-05/tools/session.sh --headless` | 27 of 27 steps done |
| `./gradlew build` | passes |

The hand-over simulation runs the prototype's own history, choice and placement code with random delay, grouping, frame times, speeds, merges, splits and destruction: 10,747 hand-overs per policy, 401,552 craft-frames each, none missing or double, no step under `single`. Clients broken on purpose (ends ignored, history dropped, frame used too early) are caught.

The analysis was corrected twice after the session, each with a test: it could not read the recorder's decimal patch centres; and its picture check counted frames before the viewer was seated, and called a craft smaller than a pixel off screen. The figures above are from the corrected analysis of the unchanged recordings.

## Not tested

- Hiding behind a body, depth order between craft, and render distances other than 10 chunks: unit tests only.
- Points at 20 km confirmed by eye; brightness against the day side.
- Interaction with an entity that `single` has moved.
- A real network, more than one client, shader packs, craft about different bodies, time warp, riders seen beyond entity range.

## For REND-06

- **Reuse:** the game-free logic in `rend05.view` (history, placement, choice, send rule) with its tests and the hand-over simulation.
- **Rewrite:** the server table (read PERSIST-01's records and the region registry directly), the messages, the drawing's place in the product's `CraftDrawing`, and the floating viewer's frame and sky.
- **Fix in the product:** the engine's throat gap and its depth tie with the hull, and the 100 ms by which entities lag, or else draw from state as above.
