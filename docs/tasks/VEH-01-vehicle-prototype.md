# VEH-01: Vehicle prototype

Roadmap node: **VEH-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `research`.

Verification level: review

Requirements in this document are binding. They tighten the roadmap's "Done when" for VEH-01 ("report in `docs/decisions/` answering: can players ride, look out and switch camera smoothly in multiplayer; what representation the flight configuration should use; what it costs (measured). Prototype code may seed VEH-02") and do not loosen it.

## Contract documents

None.

## Objective

Find out, with a working prototype, how a full-size craft made of Minecraft blocks should be represented while it flies ([architecture §6 and §14](../architecture.md#6-spacecraft-representation-and-operational-states)), before VEH-02, ASSY-01, REGION-01 and REND-05 build on the answer. The deliverable is evidence and a report. The prototype is not product code.

## Terms

- **Craft:** the movable vehicle made from captured blocks.
- **Seat:** a place on the craft where one player rides.
- **Cockpit view:** the first-person view from a seat.
- **Exterior camera:** a third-person view of the craft by a player who stays seated.

## Platform

As set by [PLAT-02](PLAT-02-mod-skeleton.md): Minecraft 1.21.1, NeoForge 21.1.268, Java 21, the repository Gradle wrapper.

## Requirements

### R1. Study first

Before the representation is chosen, the contraptions of Create and one aircraft mod, Immersive Aircraft, are studied from their source code, covering: how the vehicle is represented and synchronized, how riders are positioned, how cameras work and how it is drawn. The report records what was learned and the source revisions read. No code or asset is copied from Immersive Aircraft (GPL-3.0) or from Create's assets (all rights reserved). Any use of Create's MIT-licensed code is stated, with attribution.

### R2. Isolation

The prototype is kept apart from the product: `core/` and `mod/` are not changed, `./gradlew build` behaves as before, nothing of the prototype is in the product's jar, and it needs no third-party gameplay mod.

### R3. Craft

- A craft is made from blocks placed in a world and captured as they are (block states).
- It keeps their geometry, has glass windows that the riders can see through, and has one pilot seat and at least three passenger seats.
- The prototype attempts sizes of 200, 2,000, 10,000 and 50,000 placed blocks (air not counted).

Block-entity data, inventories and returning a craft to blocks are not required (ASSY-01).

### R4. Debug motion

Debug commands move a craft with a chosen linear velocity, and rotate it about any axis, so that yaw, pitch and roll are all exercised. The server decides every craft's motion; no client controls it.

### R5. Riding, windows and cameras in multiplayer

With a dedicated server and two real clients:

- both players sit in one craft, and in two separate craft;
- each looks around in the cockpit view and sees the world, the other player and the other craft through the windows;
- each switches to an exterior camera and back while staying seated;
- each leaves a seat and takes a seat again (a command is enough).

These are tried while still, moving and rotating, with no added network delay and with an added delay of 100 ms each way with 30 ms of variation. The requester carries out this session from written instructions the candidate provides.

### R6. Measurements

For each size in R3, the report gives:

| Measurement | Meaning |
| --- | --- |
| Server tick time | Extra time per tick caused by one moving craft with riders. |
| Spawn data | Bytes needed to send the craft to a client, before and after compression. |
| Moving traffic | Bytes per second to one client while the craft moves and rotates. |
| Client frame time | Typical and worst-1% frame time with the craft in view, against the same scene without it. |
| Model build | Time the client stalls when the craft first appears. |
| Saved size | Size of the craft in the saved world. |

It names the hardware, the game settings and how each figure was obtained. Smoothness is reported both as the requester's observation for each R5 scenario and as recorded positions per frame: how far a rider's view shifts relative to its own craft, and how evenly the other craft moves. "Smooth" means no visible jitter, jump or lag between a rider and the craft.

### R7. Report

The report is `docs/decisions/VEH-01-flight-representation.md`. It:

- answers, with evidence, whether players can ride, look out and switch camera smoothly in multiplayer, and under which conditions they cannot;
- recommends a representation for the flight configuration and a way of synchronizing its motion, and names the alternatives rejected and why;
- states what it costs (R6);
- lists limits and defects found, what was not tested, and what VEH-02 may reuse from the prototype and what it must rewrite.

`docs/architecture.md` §6 and §14 are updated to match the recommendation.

## Acceptance criteria

The level is `review`: the requester reviews the report and the candidate's summary.

- R1 to R4 are shown by the report and the candidate's evidence, with the commands run and their results. Automated tests cover capture, spawning, seating and the motion calculations.
- The R5 session has been run and its results are in the report. A scenario that was not run is listed as not tested, and the question it bears on is not answered "yes".
- A size or feature that fails is a valid finding when the report says where and how it broke. The node needs evidence, not success.

## Out of scope

- Walking inside a flying craft, and collision between a craft and blocks, players or other craft.
- Running machinery, block-entity data, inventories, assembly and disassembly (ASSY-01).
- The space dimension (SPACE-01), regions (REGION-01) and drawing craft beyond ordinary entity tracking (REND-05). Their limits are noted when seen.
- Flight physics, the orbital core, pilot controls and saved-world compatibility.
- More than two real players.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-14 | First version. | Planning. The requester chose a hands-on test session, three-axis rotation and 50,000 blocks as the largest size. |
