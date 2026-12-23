# REND-05: Seeing craft beyond the interaction region, and the hand-over

Roadmap node: **REND-05** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `research`.

Verification level: review

Requirements in this document are binding. They tighten the roadmap's "Done when" for REND-05 ("report: a passing craft is visible at its correct relative position; the hand-over never shows two copies or none") and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`

Only its §2 (universe time), §5 (native axes), §6 (local-region mapping), §7 (attitude) and §8 (identity) bear on this node, which does not change them.

## Objective

Today a player sees another craft only while the game sends them its entity: out to about 150 blocks with a view distance of 10 chunks ([REGION-01](../decisions/REGION-01-shared-moving-region.md) §6). Beyond that, and in another region at any distance, the craft does not exist for them. Craft that meet in orbit need to be seen from kilometres away, and most fast passes should never become a shared region at all ([REGION-02](../decisions/REGION-02-region-convergence.md) §7, recommendation 4).

Find out, with a working prototype in Minecraft, how to draw such a craft from its authoritative state, at its correct relative position and at any passing speed, and how to hand over between that drawing and the interactive entity without the player seeing two craft, none, or a jump. The deliverable is evidence and a report for REGION-03 and REND-06. The prototype is not product code.

## Terms

- **Craft**, **region**, **member**, **merge**, **split**: as in [REGION-02's spec](REGION-02-region-convergence.md). A craft's identity is its craft ID.
- **Viewer:** the player whose window is considered, seated in a craft or floating in a region.
- **Entity:** the game's own copy of a craft on the viewer's client, which can be clicked and ridden: the interactive representation. The server decides when a client has it.
- **State drawing:** a craft drawn from its astronomical state and attitude, without needing its entity.
- **Hand-over:** the moment the viewer's client gains or loses a craft's entity, for any reason.
- **Display time:** the universe time a frame shows. It runs slightly behind the server's clock.
- **True relative position:** `M (r_craft − r_viewer)`, both evaluated at the same display time.
- **Expected craft:** at a display time, a craft that exists then, is within the drawing range the prototype states, and is not behind a body as seen by the viewer.

## Platform

Minecraft 1.21.1, NeoForge 21.1.268, Java 21, the repository's Gradle wrapper.

## Requirements

### R1. Isolation

- The prototype lives in `prototypes/REND-05/`, as a build of its own that the root build does not include. `core/`, `mod/` and the other prototypes are not changed, `./gradlew build` at the repository root behaves as before, and nothing of the prototype is in the product's jar.
- It compiles the product's current sources and may use REGION-02's prototype sources. It may replace individual files by modified copies, each listed in its README with the reason. The product's own GameTests pass in the prototype's build.

### R2. What is drawn, and from what

- A craft outside the viewer's region, or whose entity the client does not have, is drawn with the product's hull at its true relative position, its attitude and its true apparent size.
- The drawing uses only the craft's identity, astronomical state, attitude and engine state as the server holds them. It works when the server has no loaded entity for the craft.
- Clients evaluate the state at the display time. A change of motion (thrust, a kick, a turn) is shown at the display time at which it happened, not earlier.
- It works at any distance from a few metres (a craft passing close by in another region) to the drawing range, whatever the client's render distance. Nearer things cover farther ones.
- A craft too small to show as a hull stays visible as a point of light, out to at least 20 km. The change between hull and point is not a visible pop.
- A craft behind a body is not drawn.

### R3. Hand-over

- In every frame every expected craft is drawn exactly once, as a hull or as a point (or as the blend between them), through every hand-over. This holds when entity and state messages arrive in different frames.
- Two policies are built and compared:
  - **switch:** the entity is drawn as the product draws it today, and the state drawing is used only while there is no entity;
  - **single:** every craft is drawn once from its state, whether or not its entity exists, and an entity that exists is placed to match what is drawn.
- The viewer's own craft and camera stay together as they do in the product.
- The report recommends one policy, or another found better, with the evidence.

### R4. Scenarios

Set up by one command each and repeatable, about the Earth about 400 km up. Values are the intent; the report states those used.

| Name | Intent |
| --- | --- |
| `slow` | In one region, a craft closes at about 5 m/s from beyond entity range to about 60 m, stops, and leaves again. |
| `edge` | A craft moves back and forth across the edge of entity range several times. |
| `pass-50`, `pass-300` | Passes at about 50 m/s (miss about 50 m) and 300 m/s (miss about 100 m), each with REGION-02's projected-motion criterion off (they merge and split) and on (they do not). |
| `pass-3000`, `pass-15000` | Passes at about 3 km/s (miss about 500 m) and at about 15 km/s, on an opposite orbit (miss about 1 km). |
| `burn` | A craft within 2 km turns and thrusts while watched. |
| `crowd` | 20 craft between 1 and 50 km away while one passes close by. |
| `unloaded` | A pass by a craft with no loaded entity on the server. |

`slow`, `edge`, `pass-50` and `pass-300` are run under both policies. `pass-50` is also run with the viewer floating, and `pass-50` and `edge` with 100 ms added delay each way and 30 ms of variation. A craft destroyed while drawn from its state disappears once and does not return.

### R5. Evidence without a window

Automated tests cover:

- the placement (position, attitude, apparent size, order in depth, hiding behind a body), against values computed independently;
- hand-over in a simulation of the client that feeds the prototype's own decision and placement code with randomised message delay, message grouping, frame times, speeds, merges and splits: at least 10,000 hand-overs, with the R3 count checked in every frame;
- the server's messages: their content for loaded and unloaded craft, their order relative to the clock, and their effect at a merge, split, recentring and destruction.

### R6. Session

The requester carries out a session of at most about 30 minutes in one game window, from written instructions. It is scripted end to end as in REGION-02 R7: one launch script, on-screen prompts, keys to pause, repeat, skip, mark and rate, typed notes, and nothing else to type. It covers every R4 scenario and run. The client records, for every frame, each craft drawn, how, and where.

In at least one hand-over in each direction under each policy, and in one fast pass, the client also checks the finished picture: it finds the craft in the pixels of the frame, and records how many separate copies are there and how far they are from where the true relative position projects.

### R7. Measurements and working targets

The report states each figure as measured and whether it met its target. A missed target is a finding, not a failure of the node; the report then states what does hold. "Truth" is computed by the analysis from the server's recorded states, not by the client's code.

| Quantity | Working target |
| --- | --- |
| Drawn relative position against truth at the display time, every scenario | ≤ 0.1 m, or ≤ 0.25 pixel (1080 pixels high, 70° vertical field of view) if that is larger |
| Copies of each expected craft, every frame | exactly 1; separately, the longest run of frames with 0 and with 2 |
| Step at a hand-over: the change in (drawn − truth) between the last frame before and the first after, and within the next 0.5 s | ≤ 0.1 m |
| Picture check (R6) | one copy; ≤ 2 pixels from its projection |
| Rider camera against the seat's eye point | ≤ 1 cm |
| Display time behind the server's clock | ≤ 250 ms without added delay |
| Bytes per second per distant craft, coasting and manoeuvring; frame time with and without `crowd`; server time | measured |

The report names the hardware and settings, and how each figure was obtained.

### R8. Report

The report is `docs/decisions/REND-05-distant-craft-rendering.md`. It:

- answers the two parts of "Done when", with the conditions under which each answer holds;
- recommends the hand-over policy, what the server sends, to whom, how often and to what distance, and how clients place, scale, order and hide what they draw;
- says what this means for REGION-03: which passes need no shared region, and whether seeing a craft still constrains the merge and split distances;
- says what happens to a craft whose entity is close by in Minecraft but in another region (REGION-02 §6.2);
- lists defects, cases that failed and what was not tested, and what REND-06 may reuse and must rewrite.

`docs/architecture.md` and CORE-02 are not changed by this node.

## Acceptance criteria

The level is `review`: the requester reviews the report and the candidate's summary.

- R1 to R5 are shown by the report and the candidate's evidence, with the commands run and their results. The prototype's tests, the product's GameTests in the prototype's build, and `./gradlew build` at the repository root pass.
- The R6 session has been run and its results are in the report. A step that was not run is listed as not tested, and the question it bears on is not answered "yes".
- A policy or case that fails is a valid finding when the report says where and how.

## Out of scope

- Changing the product, including its entity blending; other craft designs than the placeholder.
- Riders and floating players seen beyond entity range. The report says what appears or disappears with them at a hand-over.
- Shadow, eclipse and realistic brightness of distant craft: the hull is lit as the product lights it.
- Contact, collision and clicking on a craft without an entity (IMPACT-01, REGION-04).
- Persistent records of unloaded craft (PERSIST-01); the prototype keeps its own table in memory.
- Craft about different bodies, time warp beyond `/tick sprint`, shader packs, a real network, and more than one real client.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-23 | First version. | Planning. |
