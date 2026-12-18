# REGION-01: Two craft sharing one moving region

Roadmap node: **REGION-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `research`.

Verification level: review

Requirements in this document are binding. They tighten the roadmap's "Done when" for REGION-01 ("report: local positions equal relative astronomical positions within a stated tolerance; recentring is invisible to players; players see each other move correctly; limits found (region size, speed, precision)") and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`

Only its §1 (units at the Minecraft boundary), §2 (universe time), §5 (the rotation `M` and the native frame), §6 (the local-region mapping) and §9 (hypotheses H1 to H5) bear on this node. This node tests H1 to H5; it does not change CORE-02.

## Objective

Find out, with a working prototype in Minecraft, whether two spacecraft whose orbits are nearly the same can share one ordinary patch of the space dimension (a **region**) whose origin moves with them through astronomical space, so that the players in them see each other at their true relative positions while both travel at 7.7 km/s about the Earth ([architecture §5](../architecture.md#5-coordinates-sparse-universe-and-local-regions)). The deliverable is evidence and a report that REGION-02, REGION-03, REGION-04 and REND-05 build on. The prototype is not product code.

## Terms

- **Craft:** the placeholder spacecraft of [VEH-02](VEH-02-placeholder-spacecraft.md), with an orbit as [FLY-01](FLY-01-craft-in-orbit.md) defines it.
- **Region:** CORE-02 §6's local-region frame: a native anchor point `A` in `spacemod:space` and an origin state `O(t)` (central body, position `r_O`, velocity `v_O`). A craft at astronomical state `(r, v)` belongs at native position `n = A + M (r − r_O)` with native velocity `u = M (v − v_O)`.
- **Member:** a craft placed in the region by the prototype. Its astronomical state is the truth; its native position is derived from it.
- **Mapping error:** for a member at universe time `t`, the distance between its actual native position and `A + M (r − r_O)`, all at `t`.
- **Relative position:** `r_B − r_A` for craft A and B at the same `t`, in metres, shown in native axes as `M (r_B − r_A)`.
- **Recentring:** replacing a region's origin (and, for some methods, moving everything in it) without changing any object's astronomical state (CORE-02 H3).
- **Displayed relative position:** on a client, in one rendered frame, the drawn position of the other craft minus the drawn position of the viewer's own craft (or minus the camera, for a player who is not seated).

## Platform

Minecraft 1.21.1, NeoForge 21.1.268, Java 21, the repository's Gradle wrapper ([PLAT-01](../decisions/PLAT-01-platform-target.md), [PLAT-02](PLAT-02-mod-skeleton.md)).

## Requirements

### R1. Isolation

- The prototype lives in `prototypes/REGION-01/` as a build of its own that the root build does not include. `core/` and `mod/` are not changed, `./gradlew build` at the repository root behaves as before, and nothing of the prototype is in the product's jar.
- The prototype may compile the product's `core` and `mod` sources into its own build, and may replace individual product source files by modified copies. Each replaced file is listed in its README with the reason, and the product's own GameTests still pass in the prototype's build.
- No third-party gameplay mod is needed.

### R2. One shared region

- One region holds two craft (A and B) placed on nearly identical orbits about the Earth by a prototype command.
- In every server tick in which the world clock advances, the server sets each member's native position from its astronomical state at the clock's current time. Nothing derives a craft's astronomical state from its native position.
- The region's axes do not turn: the native axes and CORE-02's fixed `M` (H1).
- The origin can follow either of two rules, chosen by command:
  - **coasting reference:** `O(t)` is a coasting two-body trajectory computed by `core`, started from the mean of the members' states at the moment it is chosen and not tied to either craft (H2);
  - **follow a member:** `O(t)` is one member's own state at `t`.
- A debug command gives a member an instantaneous change of velocity (a "kick"), so that relative speeds can be raised on purpose.
- Players can sit in the craft, get up and float near them, and sit down again, as VEH-02 and FLY-01 allow. The sky stays as FLY-01 draws it.
- A second region, with one craft, can exist at an anchor at least 100,000 blocks away horizontally from the first.

### R3. Recentring

- Recentring is available by command and automatically, when the members' mean native position has moved further from the anchor than a configurable distance, horizontally or vertically.
- At least these two methods are built and compared:
  - **jump:** CORE-02 H3 as written: in one tick, every member and every player in the region (seated or not) is moved by `−M Δr_O`, and native velocities change by `−M Δv_O`, where `Δ` is the new origin minus the old at the same `t`;
  - **drift:** only the origin's velocity changes at the moment of recentring (`Δr_O = 0`), chosen so that the members move back towards the anchor at a stated native speed over the following seconds; no native position jumps.
- Recentring never changes a craft's astronomical state, its identity (FLY-01 R4), its seats or its riders.
- Jumps are tried at sizes of 16, 64, 256 and 1,024 blocks. If any jump is visible to a player (R6), at least one way of avoiding it is tried and reported, for example smaller jumps spaced in time, or a single coordinated shift that each client applies to everything in the region in the same frame.

### R4. Scenarios

Each scenario is set up by one prototype command and is repeatable. Orbit values below are the intent; the exact values used are stated in the report.

| Name | Intent |
| --- | --- |
| `pair` | Same circular orbit 400 km above the Earth in the ecliptic plane; B trails A by about 50 m. |
| `drift` | Circular orbits a few tens to a few hundred metres apart in radius, so that one craft overtakes the other at well under 1 m/s and passes it at a stated miss distance. |
| `cross` | As `pair`, but B's orbit is tilted so that B moves about 100 m out of the orbital plane and back once per orbit. |
| `tilted` | As `pair`, in an orbit inclined 75° to the ecliptic (the most that an orbit inclined 52° to the Earth's equator can be), so that the separation turns nearly through the vertical once per orbit. |
| `kick` | `pair`, then kicks of 1, 10, 40, 100 and 300 m/s to one craft, one at a time. |
| `far` | `pair` with the region's anchor at least 29,000,000 blocks from the native origin. |

Each scenario is run with the coasting-reference origin; `pair` and `kick` are also run following a member. Without players, the same orbits are also evaluated about the Moon (100 km circular), at geostationary radius about the Earth, on an Earth orbit with eccentricity 0.7 near periapsis, and about the Sun at 1 au, for R6's precision figures.

### R5. Multiplayer session

With a dedicated server and two real clients on one machine, the requester carries out a session from written instructions that the implementation provides. It covers:

- both players seated, one in each craft, in `pair`, `drift`, `cross`, `tilted`, `kick` (at least 1, 10 and 100 m/s) and `far`;
- one player getting up, floating near the other craft and sitting down again;
- each recentring method, with both players seated and with one player floating, including jumps of each size in R3;
- the coasting-reference and follow-a-member origins in `kick`;
- `pair` with recentring once more through an added delay of 100 ms each way with 30 ms of variation (VEH-01's delay proxy);
- `/tick sprint` long enough for `drift` and `cross` to show their relative motion and for automatic recentring to happen.

Both clients record every frame. The requester gives an impression of each step. The session should take no more than about an hour.

The session is driven by the prototype, so that the requester watches rather than types:

- one script starts the dedicated server, the delay proxy and both clients, and the clients join the server without manual connection steps where the game allows it;
- a session runner on the server carries out every step itself: spawning the craft, entering the space dimension, seating, getting up and sitting down again, setting up scenarios, kicks, recentring, `/tick sprint`, changing the proxy's delay, and starting and stopping both clients' recordings and the server's log;
- each client shows the current step's number, what to watch for and how long it lasts, on screen; steps advance on their own timer, and a single key on either client pauses, repeats or skips a step;
- a key on either client marks "I noticed something" in the recordings at that moment, and the analysis lists every mark next to the step it fell in;
- impressions are collected with as little typing as possible, for example a short rating per step on screen or one questionnaire at the end;
- no command has to be copied into a server console or a client chat during the session. A step that cannot be automated is named in the instructions with the reason, and asks for no more than one key or one click.

If part of this proves impractical, the report says which part and why, and the instructions cover it by hand.

### R6. Measurements and working targets

The report states each figure below as measured, and whether it met its working target. A target that is not met is a finding, not a failure of the node; the report then states the tolerance that does hold, and under which conditions.

| Quantity | How it is measured | Working target |
| --- | --- | --- |
| Mapping error (server) | Every tick, every member, from the native position the entity actually has after the tick, including the ticks of each recentring. | ≤ 1 mm |
| Recentring preservation (server) | Astronomical states before and after; change of every pairwise native difference between members; seats and riders. | States bit-identical; differences change ≤ 1 mm; no seat or rider changes. |
| Relative-position precision | Over one orbit (one day at 1 au), at least once per simulated tick in a window of 10 minutes and once per simulated second otherwise: `r_B − r_A` from the product's coasting propagation of each craft, against an independent calculation of the relative motion that does not subtract two large positions. Reported as the largest error and the largest departure from smooth motion between consecutive ticks. | Error ≤ 1 cm and tick-to-tick departure ≤ 1 mm, about the Earth and the Moon. At 1 au: measured and reported. |
| Displayed relative position (client) | Per frame, against the server's relative native position at the same universe time minus a delay fitted per run. Reported as the fitted delay and the residual (rms and largest). | Delay ≤ 250 ms and residual ≤ 0.1 m, at relative speeds up to 10 m/s with no added network delay. |
| Rider camera | Per frame, distance of a seated player's camera from their seat's eye point. | ≤ 1 cm, including during recentring. |
| Recentring visibility (client) | Per frame within 2 s of each recentring: the displayed relative position and rider camera against the two targets above; any craft or player removed from or added to a client's world; any seat change or disconnect. Plus the requester's impression. | Targets met in every frame; no removal, addition, seat change or disconnect; the requester notices nothing. |
| Traffic | Bytes per second to each client before, during and after recentring, and while a craft moves natively at each kick speed. | Measured. |

The report names the hardware, the game settings (including the server's view and simulation distances) and how each figure was obtained.

### R7. Limits

The report finds and states, with evidence from runs, tests or the game's source code:

- **region size:** the horizontal separation at which a player stops seeing the other craft, and what sets it; the vertical room the space dimension gives today (its height is 384 blocks, from y −64 to 319) and what happens to craft and riders above the build height and below it, including the void below y −128; the cost per chunk of a 4,064-block-tall space dimension (CORE-02 H5) against today's, measured; and a table of the largest vertical excursion of a member for separations of 10 m to 10 km and orbits inclined 0°, 23.4°, 52°, 75° and 90° to the ecliptic, with a short assessment of giving each region a constant rotation of its own instead of the shared `M`;
- **speed:** the relative native speed above which the displayed relative position, tracking or chunk loading stop meeting R6 or keep up, and why;
- **precision:** R6's precision figures for every central body and orbit in R4, and whether native coordinates near the world border (`far`) behave like those near the origin;
- what happens to a member whose chunk is loaded but not ticking entities, or not loaded, while the region moves;
- whether the second region (R2) affects the first in any way.

### R8. Report

The report is `docs/decisions/REGION-01-shared-moving-region.md`. It:

- states, for each of CORE-02's H1 to H5, whether the evidence supports it, refutes it or does not decide it, and why;
- states the tolerance within which local positions equal relative astronomical positions (R6), and under which conditions it does not hold;
- answers whether recentring can be invisible to players, by which method, and with which limits; and whether players see each other move correctly;
- recommends an origin rule (coasting reference or following a member) and a recentring method for REGION-03, with the alternatives rejected and why;
- states the limits (R7);
- lists defects found, what was not tested, and what REGION-02, REGION-03, REGION-04 and REND-05 may reuse from the prototype and what they must rewrite.

`docs/architecture.md` and CORE-02 are not changed by this node; REGION-03 records the decision.

## Acceptance criteria

The level is `review`: the requester reviews the report and the candidate's summary.

- R1 to R4 are shown by the report and the candidate's evidence, with the commands run and their results. Automated tests in the prototype's build cover the region mapping, both origin rules, both recentring methods (astronomical states unchanged, riders kept), the scenarios' orbit values, and the independent relative-motion calculation against closed-form cases. The prototype's tests, the product's GameTests in the prototype's build, and `./gradlew build` at the repository root pass.
- The R5 session has been run and its results are in the report. A step that was not run is listed as not tested, and the question it bears on is not answered "yes".
- A scenario or method that fails is a valid finding when the report says where and how it broke. The node needs evidence, not success.

## Out of scope

- Regions converging, merging or splitting; moving craft or players between regions; several craft approaching at once (REGION-02).
- Saving a region across a restart. After a restart the prototype's region is set up again by command.
- Drawing craft outside the viewer's tracking range (REND-05).
- Collision between craft, or between craft and players.
- Region axes that rotate, and a per-region constant rotation, beyond the assessment in R7.
- Piloting. Flying a craft from its pilot seat (CTRL-01) may be tried during the session, but no requirement depends on it.
- More than two players, a real network, and machines other than the requester's.
- Changing the product, `docs/architecture.md` or CORE-02.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-18 | First version. | Planning. |
| 2026-12-18 | R5: the session is scripted end to end; the requester launches it, watches, and uses keys to advance, mark and rate, without typing commands. | Requester's request on the first draft, before approval. |
