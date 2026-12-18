# REGION-02: Regions that converge, merge and split, and transfers that survive a restart

Roadmap node: **REGION-02** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `research`.

Verification level: review

Requirements in this document are binding. They tighten the roadmap's "Done when" for REGION-02 ("report with the transfer procedure that preserved identity, position, velocity and occupants, and the cases that failed") and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`

Only its §1 (units at the Minecraft boundary), §2 (universe time), §5 (the rotation `M` and the native frame), §6 (the local-region mapping and its authority rules), §8 (identity) and §9 (hypotheses H6 and H7) bear on this node. This node tests H6 and H7; it does not change CORE-02.

## Objective

[REGION-01](REGION-01-initial-similar-orbit-system.md) showed that two craft on nearly identical orbits can share one region of the space dimension whose origin coasts with them, and that the origin can be replaced invisibly by a coordinated jump of up to 128 blocks ([report](../decisions/REGION-01-shared-moving-region.md)). It never moved a craft from one region to another. Craft that are launched or placed separately start in separate regions, far apart in Minecraft; when they meet in space they must end up in one region, and when they part they must be separated again.

Find out, with a working prototype in Minecraft, how separately allocated regions can merge as their craft converge and split again as they part, without flapping back and forth near the threshold (**hysteresis**); what happens when several craft approach at once; and whether a transfer that is interrupted by a server restart recovers. The deliverable is evidence and a report: the transfer procedure that preserved identity, position, velocity and occupants, and the cases that failed. REGION-03 decides the architecture from it, and REGION-04 and PERSIST-01 build on it. The prototype is not product code.

## Terms

- **Craft:** the placeholder spacecraft of [VEH-02](VEH-02-placeholder-spacecraft.md), with an orbit as [FLY-01](FLY-01-craft-in-orbit.md) defines it and the flight controls of [CTRL-01](CTRL-01-basic-flight-controls.md). Its identity is its craft ID (FLY-01 R4, CORE-02 §8).
- **Region:** CORE-02 §6's local-region frame (a native anchor `A` in `spacemod:space` and an origin state `O(t)`), plus, in this node, an identity of its own and a set of members. A craft at astronomical state `(r, v)` belongs at native position `n = A + M (r − r_O)` with native velocity `u = M (v − v_O)`.
- **Member:** a craft the prototype has placed in a region. Its astronomical state is the truth; its native position is derived from it.
- **Occupants:** the players seated in a craft (riders, with their seat numbers) and the **floating players** the prototype counts as being in a region without a seat.
- **Anchor slot:** a native place where a region's anchor may be put. A slot may be used again after its region is reclaimed.
- **Separation** of two craft: their relative position `M (r_B − r_A)` at the same `t`, split into its horizontal length (native x and z) and its vertical part (native y). The separation of two regions is the smallest separation between a member of one and a member of the other.
- **Transfer:** moving a member, with its occupants, from one region to another, or moving a floating player from one region to another. A **merge** transfers every member of one region into another and reclaims the emptied one. A **split** transfers some members of a region into a new region.
- **Survivor:** the region that keeps its identity, anchor and origin through a merge, or the larger part of a split.
- **Restart:** the dedicated server stops and is started again on the same world. An **orderly stop** is the server's own stop (it saves everything); an **abrupt stop** ends the server process at once, after a chosen part of the state has reached the disk.
- **Interrupted transfer:** a transfer during which a restart happens, between any two of its steps.
- **Mapping error:** for a member at universe time `t`, the distance between its actual native position and `A + M (r − r_O)` in its current region, all at `t`.

## Platform

Minecraft 1.21.1, NeoForge 21.1.268, Java 21, the repository's Gradle wrapper ([PLAT-01](../decisions/PLAT-01-platform-target.md), [PLAT-02](PLAT-02-mod-skeleton.md)).

## Requirements

### R1. Isolation

- The prototype lives in `prototypes/REGION-02/` as a build of its own that the root build does not include. `core/` and `mod/` are not changed, `./gradlew build` at the repository root behaves as before, and nothing of the prototype is in the product's jar.
- The prototype compiles the product's current `core` and `mod` sources into its own build and may replace individual product source files by modified copies. Each replaced file is listed in its README with the reason, and the product's own GameTests still pass in the prototype's build.
- It may copy code and tools from `prototypes/REGION-01/`; it does not change that directory.
- No third-party gameplay mod is needed.

### R2. Regions with identity

- A craft placed in orbit by a prototype command, and not within merging distance (R3) of an existing region, gets a region of its own at a free anchor slot.
- Every region has a random version 4 UUID, assigned when it is created and never given to another region, including after the region is reclaimed and its slot reused (CORE-02 H7). Region IDs and anchor slots survive restarts.
- At every tick boundary every member craft belongs to exactly one region.
- In every server tick in which the world clock advances, the server sets each member's native position from its astronomical state at the clock's current time, in the member's current region, as in REGION-01. Nothing derives a craft's astronomical state from its native position.
- A region's origin is a coasting reference trajectory (REGION-01's recommendation), and recentring is the coordinated jump, applied automatically as REGION-01 recommends. Region axes do not turn (CORE-02 H1).
- A region left with no members is reclaimed: removed from the registry, its chunk loading released, its slot freed.
- A debug command gives a member an instantaneous change of velocity (a "kick"), as in REGION-01.

### R3. Merging and splitting with hysteresis

- Two regions merge when their separation comes within the **merge thresholds** (a horizontal and a vertical distance). A group of members splits from the rest of its region when it is separated from every other member by more than the **split thresholds**. Each split threshold is larger than the corresponding merge threshold; the difference is the hysteresis.
- Groups for splitting are formed by linking members whose separation is within the split thresholds, directly or through other members.
- The thresholds are configurable. Their starting values, and the reasons for them from REGION-01's measured limits (160 blocks of entity tracking, 128-block coordinated jumps, the height of the space dimension), are stated in the ExecPlan and in the report.
- An optional **projected-motion criterion** can be switched on: two regions merge only if their members' coasting orbits keep them within the merge thresholds for at least a configurable time. It is compared on and off in `flyby` (R5).
- The prototype states its **survivor rule** (which region keeps its identity in a merge, and which group keeps it in a split) and its rule for which region a floating player belongs to. Emptied regions are reclaimed and their IDs retired; regions created by a split get new IDs.
- Merges and splits are decided at tick boundaries. When several are due in the same tick they are resolved in one deterministic order, and no craft is in two regions, or in none, at any tick boundary.
- A pair whose separation crosses the merge thresholds back and forth while staying inside the split thresholds produces exactly one merge and no split.

### R4. Transfer procedures

- At least two procedures are built and compared:
  - **distant transfer:** regions are allocated at anchor slots at least 100,000 blocks apart horizontally; a transfer moves the craft and its riders, in one tick, to `n = A_dest + M (r − r_O,dest)`, after loading the destination chunks;
  - **near transfer:** at least one procedure designed so that no player's native position changes by more than REGION-01's invisible limit (a coordinated jump of 128 blocks) in a transfer, for example by giving a region created by a split an anchor and origin that leave every native position where it is, and keeping regions that may merge again close enough in Minecraft. The ExecPlan proposes one; the report states the rule built, the cases it covers and those in which it must fall back to a distant transfer.
- Floating players in a region are transferred with it, by the rule stated under R3. A floating player's change of native velocity at a transfer is `M (v_O,old − v_O,new)`, applied where their motion is computed, as in REGION-01.
- A transfer never changes a craft's astronomical state, its identity, its seats or its riders.
- If a procedure is visible to players (R8), at least one way of avoiding or reducing it is tried and reported.

### R5. Scenarios

Each scenario is set up by one prototype command and is repeatable. Orbits are about the Earth, about 400 km up; the values below are the intent, and the exact values used are stated in the report. Separations are relative to the thresholds in force.

| Name | Intent |
| --- | --- |
| `approach` | Two craft, each alone in its own region, close at about 2 m/s from about 600 m, pass at a miss distance of 20 to 50 m and recede: one merge, then one split. |
| `oscillate` | Two craft whose separation crosses the merge thresholds at least three times without reaching the split thresholds (one merge, no split); and a variant that crosses both thresholds each time (a merge and a split each time). By orbital motion, by scripted kicks, or both. |
| `swarm` | Four craft, each in its own region, converge from different directions at 1 to 3 m/s to within the merge thresholds of one point within about one minute; at least two merges fall due in the same tick. |
| `chain` | Three craft A, B and C in separate regions, where A–B and B–C come within the merge thresholds while A–C stays beyond the split thresholds; then B moves away, so that the region splits. |
| `flyby` | B passes A at about 50 m/s with a miss distance of about 50 m, with the projected-motion criterion off and on. |
| `depart` | In a merged region, one craft leaves under thrust (CTRL-01) until it splits off, then returns until it merges again. |

Each scenario that merges or splits is run with each transfer procedure that applies to it. `swarm` and `chain` are also run with players in two of the craft.

In addition, the report states what happens, and whether the R6 invariant still holds, when vanilla `/tp` moves a member craft or a player into another region's area or out of any region, and, where regions are close in Minecraft, when a floating player flies from one region's area into another's.

### R6. Restarts and interrupted transfers

- The prototype persists what it needs across a restart: at least region IDs, anchors, origins, members, the seats and riders of each member, and any transfer in progress. It does not rely on Minecraft saving seated players (the product does not save seats).
- Each transfer procedure, in a merge and in a split, is interrupted at every step boundary it has, with an orderly stop and with an abrupt stop, and with each order in which the prototype's own records and the game's chunk and player data can reach the disk. A restart with no transfer in progress is the baseline.
- After each restart the **recovery invariant** holds:
  - every craft that existed before is present once: exactly one entity carries its craft ID, and it is a member of exactly one region;
  - its astronomical state is identical to the last one persisted for it;
  - within the first tick in which the clock advances, its mapping error is at most 1 mm;
  - every region ID that existed after the last persisted change still exists with the same anchor and origin, or was retired by a merge recorded before the restart; no ID is reused;
  - every player who was seated is seated in the same seat of the same craft once they have rejoined, and every player who was floating is placed in a region at the native position that corresponds to their astronomical position when they left, or the report says why not;
  - no craft or player is duplicated or lost.
- Recovery may complete or roll back an interrupted transfer; the report says which it does, at which step, and why.
- Every case is run automatically. Cases with seated players are covered by tests with simulated players and a simulated restart, and at least once with real players and a real restart in the session (R7).

### R7. Multiplayer session

With a dedicated server and two real clients on one machine, the requester carries out a session from written instructions that the implementation provides, scripted end to end as in REGION-01 R5 (one launch script; a session runner on the server that performs every step; on-screen step prompts; keys to pause, repeat, skip, mark "I noticed something" and rate a step; recordings started and stopped by the server; no commands to type). It covers:

- `approach` with both players seated, by each transfer procedure, with each player in turn in the region that is transferred;
- a merge and a split with one player floating near a craft;
- `oscillate`, `swarm`, `chain` and `flyby`, with both players seated in two of the craft;
- `depart`, in which a player pilots their craft away from the other and back with the product's flight keys; the session runner seats them and fuels the craft, and the on-screen panel says which way to fly and when the split and the merge have happened; if piloting proves impractical, a scripted burn with the player seated;
- a transfer with 100 ms added delay each way and 30 ms of variation (VEH-01's delay proxy);
- a transfer interrupted by an orderly stop, and one interrupted by an abrupt stop, with both players seated; the session runner stops the server, the launch script starts it again on the same world and resumes at the next step, and both clients rejoin by themselves.

Both clients record every frame. The session should take no more than about an hour. If part of this proves impractical, the report says which part and why, and the instructions cover it by hand.

### R8. Measurements and working targets

The report states each figure below as measured, and whether it met its working target. A target that is not met is a finding, not a failure of the node; the report then states what does hold, and under which conditions.

| Quantity | How it is measured | Working target |
| --- | --- | --- |
| Mapping error (server) | Every tick, every member, from the native position the entity actually has after the tick, including the ticks of each transfer. | ≤ 1 mm |
| Transfer preservation (server) | Craft states, identities, seats and riders before and after each transfer; each floating player's astronomical position and velocity, computed from their native ones in the old region just before and in the new region just after. | States bit-identical; identities, seats and riders unchanged; floating players ≤ 1 cm and ≤ 1 cm/s. |
| Membership (server) | Every tick boundary. | Every member craft in exactly one region. |
| Hysteresis | Number of merges and splits in `oscillate` and `approach`. | As each scenario intends (R5). |
| Transfer visibility (client) | Per frame within 2 s of each transfer, for every player in either region: the displayed relative position of every craft against the server's, and the rider camera against the seat's eye point (both as REGION-01 R6 defines them); any craft or player removed from or added to a client's world, and for how long; any seat change or disconnect. Plus the requester's impression. | Residual ≤ 0.1 m and rider camera ≤ 1 cm in every frame; no removal, addition, seat change or disconnect; the requester notices nothing. |
| Transfer cost | Server time per transfer, and bytes per second to each client before, during and after it. | Measured. |
| Recovery | Each R6 case: which parts of the invariant held. | All, in every case. |

The report names the hardware, the game settings (including the server's view and simulation distances) and how each figure was obtained.

### R9. Report

The report is `docs/decisions/REGION-02-region-convergence.md`. It:

- states the transfer procedure that preserved identity, position, velocity and occupants, step by step, with what it persists and when, and lists the cases that failed, where and how;
- states, for CORE-02's H6 and H7, whether the evidence supports them, refutes them or does not decide them, and why;
- recommends merge and split criteria and threshold values, with the hysteresis, the survivor rule and the identity rules, and says what the projected-motion criterion changed in `flyby`;
- states what happened when several craft approached at once (`swarm`, `chain`), including the largest region extent reached;
- states the recovery procedure after a restart, whether it completes or rolls back each step, and what PERSIST-01 and REGION-04 must persist for it;
- states the limits found (transfer distance and visibility, region extent and height, number of regions and members tried, transfer cost);
- lists defects found, what was not tested, and what REGION-03, REGION-04, PERSIST-01 and REND-05/REND-06 may reuse from the prototype and what they must rewrite.

`docs/architecture.md` and CORE-02 are not changed by this node; REGION-03 records the decision.

## Acceptance criteria

The level is `review`: the requester reviews the report and the candidate's summary.

- R1 to R6 are shown by the report and the candidate's evidence, with the commands run and their results. Automated tests in the prototype's build cover region identity and slot reuse, the merge and split decisions with their hysteresis and survivor rule, each transfer procedure (states bit-identical, seats and riders kept, membership exclusive), every R5 scenario's orbit values and expected merges and splits, and every R6 restart case. The prototype's tests, the product's GameTests in the prototype's build, and `./gradlew build` at the repository root pass.
- The R7 session has been run and its results are in the report. A step that was not run is listed as not tested, and the question it bears on is not answered "yes".
- A procedure or case that fails is a valid finding when the report says where and how it broke. The node needs evidence, not success.

## Out of scope

- Drawing craft outside the viewer's tracking range or region (REND-05, REND-06).
- Collision between craft, or between craft and players (IMPACT-01).
- Region axes that rotate, and a constant rotation per region.
- Anchored regions of deployed stations (DEPLOY-01).
- The product's persistence of craft records, unloaded craft and reconnection (PERSIST-01); the prototype persists only its own records. The product's known drift of a seated player who reconnects after a restart is not fixed here.
- Time warp beyond `/tick sprint`, and prediction of encounters ahead of time (TIME-03).
- Bodies other than the Earth.
- More than two players, a real network, and machines other than the requester's.
- Changing the product, `prototypes/REGION-01/`, `docs/architecture.md` or CORE-02.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-18 | First version. | Planning. |
| 2026-12-18 | R7: the piloted step and both restarts need no commands; the clients rejoin without a click. | Requester's request on the first draft, before approval. |
