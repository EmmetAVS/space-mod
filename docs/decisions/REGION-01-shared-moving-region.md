# REGION-01: Two craft sharing one moving region

Roadmap node **REGION-01** in [the roadmap](../roadmap.md). Task spec: [`docs/tasks/REGION-01-initial-similar-orbit-system.md`](../tasks/REGION-01-initial-similar-orbit-system.md) (R1–R8 below). Prototype: `prototypes/REGION-01/`. Session analyses: `prototypes/REGION-01/results/session-20261218-analysis.md` (all 28 steps) and `session-20261218-recheck-analysis.md` (steps 9 and 19–23 again). Frame recordings and logs: `prototypes/REGION-01/run/` (not committed).

## 0. Summary and recommendation

**Can two craft on nearly identical orbits share one region that moves with them?** Yes, under the conditions tested: two players on one machine, a dedicated server with view distance 10, the loopback link (one step with 100 ± 30 ms added), craft watched and ridden but not flown.

- **Tolerance.** While the clock advances, the server holds every craft within 0.1 mm of its true relative position. What a client draws is within 4.4 cm of that, about 100 ms late, for relative speeds up to 1 m/s while time runs normally, including across a coordinated jump (section 2). It does not hold during a plain or long jump, or at higher speeds. Nothing the players saw was a position error on the server.
- **Do players see each other move correctly?** Yes at the speeds a pair of near-identical orbits produces (up to 1 m/s: within 4.4 cm, about 100 ms behind). At 10 m/s the 0.1 m target is missed (0.2 m, 0.46 m at the instant of a kick); at 40 m/s and above the error is 1–2.7 m and the other craft leaves view within seconds.
- **Can recentring be invisible?** Yes, by one method within one limit: a **coordinated jump**, in which each client shifts everything in the region in one frame, of up to 128 blocks. A plain server-side jump is visible, any jump of 256 or 1,024 blocks removes the craft from view for about a second, and drifting leaves floating players behind.

**Recommendation for REGION-03.**

1. **Origin:** a coasting reference trajectory (H2), not one craft's state.
2. **Recentring:** the coordinated jump, automatic past 64 blocks horizontally or 32 vertically, and never longer than what clients already hold. Longer corrections are not solved.
3. **Rejected:** the plain jump (CORE-02 H3 as written), drift, spaced small plain jumps, following a member.
4. **Before product use:** clients should compute craft positions from orbit and universe time instead of blending towards received ones, and the craft's culling box must cover its motion within a tick (section 7, defect 1).

Machine and settings: Apple M5 Pro, 24 GiB, macOS 26.6.2, Temurin 21, Minecraft 1.21.1, NeoForge 21.1.268. Server, delay proxy and both game windows on one machine. Server: flat world, view distance 10, simulation distance 10, offline mode. Clients: creative, otherwise default settings (render distance 12, VSync on, 120 fps cap, fancy graphics), no shader pack; about 111 frames a second were drawn.

## 1. What was built

A standalone build that compiles the product's `core` and `mod` unchanged except `CraftEntity.java` (a hook that positions a member from its astronomical state inside its own tick, a client-side shift, and the culling fix). A region holds an anchor, an origin rule and member craft. A member's Minecraft position is `A + M (r − r_O)`, computed with the product's `RegionFrame`. A scripted session of 28 steps ran on the dedicated server with both clients recording every frame; the requester watched and pressed M on noticing something.

## 2. Measurements against the working targets (R6)

| Quantity | Measured | Target met? |
| --- | --- | --- |
| Mapping error (server) | 0 to six decimals of a metre on all 357,790 rows of the session; at most 0.092 mm in headless height tests | Yes (≤ 1 mm) |
| Recentring preservation (server) | 94 live recentrings: states bit-identical, pairwise native differences changed by at most 7·10⁻¹² m, seats and riders unchanged on the server | Yes. Clients did lose seats for about 1 s on long jumps (section 4) |
| Relative-position precision, Earth and Moon | error ≤ 0.0003 mm, tick-to-tick departure ≤ 0.00002 mm (`results/precision.md`) | Yes (≤ 1 cm, ≤ 1 mm) |
| Same, about the Sun at 1 au, one day | error ≤ 0.042 mm, departure ≤ 0.069 mm | Measured; within the Earth targets |
| Displayed relative position: delay | 80–105 ms in steady motion (three fits on brief kick transients gave 5–65 ms) | Yes (≤ 250 ms) |
| Displayed relative position: residual, up to 1 m/s | rms ≤ 11 mm, largest 44 mm. Exception: 0.17–0.23 m for a moment when time was sped up or slowed back (`cross`, `tilted`) | Yes in ordinary time |
| Same, 10 m/s | rms 0.01–0.12 m, largest 0.21 m in steady motion and 0.46 m including the kick | **No** (≤ 0.1 m) |
| Rider camera | 0.0000 m in every first-person frame | Yes, with two gaps: it cannot see culling (defect 1), and a seat lost on a long jump has no eye point to compare |
| Recentring visibility | see section 4 | Only the coordinated jump, tried up to 128 blocks |
| Traffic | below | Measured |

Traffic, bytes per second to one client (the proxy's count):

| While | Bytes/s |
| --- | --- |
| Two craft nearly at rest in the region | about 1,100 |
| One craft moving at 1 / 10 / 40 / 100 / 300 m/s (mean over 6 s, to the client that receives the most) | 1,250 / 2,900 / 9,000 / 19,000–21,000 / 55,000 |
| Over the 2 s of a jump of 16 / 64 / 128 / 256 / 1,024 blocks | 2,800 / 7,800 / 14,600 / 27,000 / 35,000 |
| Time sped up (`/tick sprint`) | 29,000, up to 109,000 around a recentring |

How obtained: the server writes one row per member per tick with the position the entity actually has; each client writes one row per rendered frame with what it draws. `tools/analyze.py` matches them by universe time, fits one delay per step and client, and leaves out frames drawn while time was sped up. Kick figures use only frames in which the craft moved apart at the kicked speed; at 100 and 300 m/s that is just 1.3 s and 0.2 s of frames. Precision compares two `CoastingOrbit`s with a directly integrated difference (`region01.math.RelativeReference`), validated against two closed forms.

With 100 ± 30 ms added (step 28), relative positions stayed within 14 mm across coordinated jumps. The delay itself could not be fitted there: the motion was too slight.

## 3. CORE-02 hypotheses

| | Verdict | Why |
| --- | --- | --- |
| H1: region axes do not rotate | **Supported for watching, riding and floating; flying not tried** | The mapping is exact with the fixed `M`, and the scenarios drew no remark. The cost is vertical: inclined orbits turn separations upright (section 6). Nobody flew or manoeuvred to meet, which is what would refute it. |
| H2: coasting reference origin | **Supported** | Exact mapping; the slow drift of the pair is absorbed by recentring. Following a member was equally accurate and looked the same in the figures (1 m/s: 0.010/0.001 m rms; 10 m/s: 0.114/0.013). It was not preferred, for a reason argued but not tested: a floating player at rest in Minecraft is then co-moving with that craft, so would be carried along when it thrusts, whereas with a coasting origin rest means coasting. |
| H3: recentring by one server-side shift is unnoticed | **Refuted as written; supported with a client-side shift up to 128 blocks** | Section 4. |
| H4: per-tick positions with client blending look smooth | **Supported up to about 1 m/s, not at the targets above** | Section 2. The requester saw a slight ripple on slowly moving craft, and no stutter remark at 10–100 m/s, where the measured error is large but the craft is soon gone. |
| H5: many regions in one dimension; 4,064 blocks of height is enough | **Partly: two regions and the height shown headless only** | A second region 100,000 blocks away keeps its own mapping and leaves the first alone (GameTest). The shipped 384 blocks are not enough in general; 4,064 was measured for cost but never seen by a player, and more than two regions were never live at once. |

## 4. Recentring

The requester's words are condensed; "no mark" means they pressed nothing and said nothing.

| Method | Measured | Seen |
| --- | --- | --- |
| Plain jump, 16 and 64 blocks | Sometimes exact, sometimes craft, riders and camera up to 3.5 m out of step for a few frames (13 m once at 64). A floating player is teleported at once while craft blend in over three ticks | Jerks, "side to side, then they stabilize" |
| Spaced plain jumps (8 × 16 blocks and back) | Seated: as above from the fifth jump on (why the first four were clean is not known). Floating: the whole shift shows every time | 12 and 13 marks in the two steps on the recheck, nearly one a jump |
| Plain and coordinated jumps, 256 and 1,024 | Each client removes the craft and adds them again (repeatedly on the way back); no craft drawn for about 1 s; riders shown unseated | Flicker, players standing in space, the Earth changing |
| **Coordinated jump, 16 to 128** (seated, floating, automatic, during a sprint, under 100 ms delay, at x = 29,000,000; not every size in every condition) | No removals; relative positions within 3 mm (14 mm under delay; not measurable during a sprint) | **No mark** |
| Drift, seated | Exact while drifting; 0.23–0.25 m for a moment when starting or stopping at 8 m/s; clean at 1–2 m/s | No mark |
| Drift, floating player | The player moved about 1 m and stopped while the craft drifted off at 8 m/s; gone from view at 160 m | "Suddenly stops seeing the Earth or any craft" |

- **Why long jumps fail.** The server only tracks an entity for a player who has the chunk under it. A jump past what has been sent drops the craft until the chunks arrive. Loading the destination on the server first (which the prototype does) prevents losing the craft, not this.
- **Why drift fails for floating players.** Creative flight damps any velocity given to the player each tick. A fix would have the client move the player by the region's drift every tick; it was not attempted.
- **Automatic recentring** takes the members' mean velocity too, so after one kick it happens once and the region then moves with the craft.
- **What the coordinated jump needs.** A client mod that receives the shift before the new positions on the same connection, and shifts everything it shows in the region. The prototype shifts craft and players only; dropped items, mobs, particles and other mods' objects were not tried.
- 128 blocks is inside the 160 a client holds. Nothing between 128 and 256 was tried, and no plain jump of 128. The recommended 64-block threshold keeps a margin.

## 5. The origin rule

Use the coasting reference. It is what the session recentred with, it keeps free-floating objects physically right (argued in H2), and it survives any member leaving. Following a member needs no recentring for that member and is equally accurate, but ties every position to one craft that may manoeuvre, leave or be destroyed. Changing the rule is itself a recentring: in the session it was applied as a plain 25-block jump and was visible in the figures (5.5 m for a moment), so it needs the coordinated shift too.

## 6. Limits (R7)

**Region size.**

- Horizontally, another craft is seen out to about **160 blocks** (last drawn at 145–165 m): the server's view distance of 10 chunks, which is below the craft's tracking range of 32 chunks. Height does not count.
- A player floating more than **128 blocks** from every craft gets the product's default sky: the Earth jumps from beside them to beneath them (seen in step 22). This is FLY-01's craft association, which expects regions to replace it.
- Vertically the space dimension has y −64 to 319. Craft and riders are unaffected above and just below that (tested at y 400 and −100; the `cross` step reached y 340 with no mark). Below y −128 a creative player takes void damage and dies while the craft stays.
- A 4,064-block-tall dimension costs per empty chunk 5,465 bytes on the wire against 1,085 (106 against 81 compressed), about 1.1 KB saved against 0.46 KB, and 1.0–1.4 s against 0.6–0.8 s to make 1,000 chunks (GameTest, two runs each).

**Vertical excursion** over one 400 km orbit (`results/excursion.md`):

| Separation | 0° | 23.4° | 52° | 75° | 90° |
| --- | --- | --- | --- | --- | --- |
| 100 m along the flight | 0 m | 40 m | 79 m | 97 m | 100 m |
| 1 km along the flight | 0 m | 397 m | 788 m | 966 m | 1 km |
| 10 km along the flight | 0 m | 4.0 km | 7.9 km | 9.7 km | 10 km |
| 100 m across the plane | 100 m | 92 m | 62 m | 26 m | 0 m |
| 1 km across the plane | 1 km | 918 m | 616 m | 259 m | 0 m |
| 10 km across the plane | 10 km | 9.2 km | 6.2 km | 2.6 km | 7 m |

**A constant rotation per region** that laid its orbital plane flat would make along-track and radial separations horizontal for any inclination, leaving only cross-track motion vertical. It would replace CORE-02 §5's single `M` with one per region in every conversion (positions, velocities, craft attitude), need the sky renderer to use it, fix deployed stations to it (DEPLOY-01) and require conversion when moving between regions (REGION-02). For separations players can see today (≤ 160 m) the fixed axes and ±190 blocks of room suffice, so it is not recommended yet. It becomes worth it if regions must hold inclined craft hundreds of metres apart.

**Speed.** Accuracy: target met to 1 m/s, missed from 10 m/s (section 2); the error grows with speed because the client follows the arrival of packets, not universe time. Tracking: at 40, 100 and 300 m/s the other craft stays visible for about 4, 1.6 and 0.6 s after the kick. Chunk loading: at 300 m/s the rider's camera advanced steadily, their craft was never removed and the server logged no overload. Rendering: the product's culling fails around a rider somewhere between 100 and 300 m/s (defect 1).

**Precision.** Section 2. At the world border (x = 29,000,000) the mapping and the drawn figures are the same as near the origin (GameTest: separation error 10⁻¹⁰ m; session step 27: identical residuals, no mark).

**Members not ticked or not loaded.** A member whose chunk does not tick entities is no longer ticked; the region manager positions it itself. One moved into a chunk never loaded is not listed by the level, so commands cannot name it, but returns when brought back. A long jump could save a craft away with an unloaded chunk; the prototype now loads destinations first.

**Second region.** No effect on the first was found (GameTest).

## 7. Defects

1. **Product (`mod/`), not fixed there:** `CraftEntity.getBoundingBoxForCulling` uses only the current tick's pose, while frames are drawn between the previous and current ones. A craft moving many blocks in a tick (300 m/s, or a blended jump) is culled around its own rider: heavy first-person flicker. The prototype's copy covers both poses; on the recheck the flicker was gone. Needs a product fix.
2. **Product:** each client blends each craft towards received positions over three ticks. This gives uneven motion along the track (8 mm rms at 1 m/s on one client, about 0.1 m at 10 m/s) and lets craft fall out of step on a plain jump.
3. **Prototype, open:** drift recentring leaves floating players behind.
4. **Prototype, fixed during the node:** a long jump could lose a craft; a floating player could be left behind by a long jump; a member that stopped ticking froze in place; the analysis left the 10 m/s kick itself out of its figures.

The slight ripple on a slow craft: the craft did not wobble vertically at all and was uneven along its track by less than a pixel at 50 m, so most of what was seen is probably Minecraft's edge aliasing. That is an inference; the requester did not report a zoomed comparison.

Not explained: 62 "moved too quickly" warnings in the server log. Those looked at fall on the session's own teleports.

## 8. Session record (R5)

All 28 steps ran (steps 8 and 11 were repeated once), then steps 9 and 19–23 again after the culling fix, with step 9 repeated five times. Nothing was typed. The requester marked at steps 5, 8, 9, 15–20, 22, 23 and 28, and rated two steps: 2 of 5 for plain jumps with a floating player (step 16) and 2 of 5 for coordinated jumps at all four sizes (step 17, whose 256 and 1,024 jumps remove the craft). Their remarks: the ripple (step 5); a craft vanishing suddenly (step 8, expected at 160 m); first-person flicker (step 9; gone on the recheck); flicker, jerks and players without craft (15–18); side-to-side jerks (19, 20; still there on the recheck); losing the Earth and craft, and the Earth moving underneath (22); single flickers (23, 28). Kicks, scenarios, float-and-sit, `far` and follow-a-member otherwise drew no remark.

## 9. Not tested

Flying or manoeuvring a craft, and a followed craft under thrust. More than two players, a real network, packet loss, lower frame rates, shader packs, other settings or hardware. A tall dimension with players. Jumps between 128 and 256 blocks, a plain jump of 128, and repeated coordinated jumps to make a longer correction. Coordinated jumps with anything but craft and players in the region. Saving a region across a restart. The delay figure under added latency. A kick under added latency.

## 10. For later nodes

| Node | Reuse | Rewrite |
| --- | --- | --- |
| REGION-02 | the recentring change arithmetic (`RegionMath`); loading destinations before moving anything | `RegionManager` (in memory, one dimension, no persistence, command driven) |
| REGION-03 | origin rule and method above; `RelativeReference`, `PrecisionStudy` and `Scenarios` as checks; the session harness and analysis | drift; the plain jump |
| REGION-04 | positioning inside the craft's tick; positioning members that do not tick; the shift message and `shiftClientState` | the static positioner hook (make it part of the craft); client blending; the floating player's velocity handling; take the viewer's sky from the region |
| REND-05 | the measured limits: 160 blocks of tracking, 128 of sky association | nothing here draws distant craft |

## 11. How to repeat

From the repository root, with a Java 21 JDK:

    ./gradlew build
    ./gradlew -p prototypes/REGION-01 build runGameTestServer          # add -Ptall for the tall dimension
    ./gradlew -p prototypes/REGION-01 precisionStudy excursionTable
    python3 -m unittest discover -s prototypes/REGION-01/tools
    prototypes/REGION-01/tools/session.sh                              # two windows; --step N to start at N
    python3 prototypes/REGION-01/tools/analyze.py <session directory>
