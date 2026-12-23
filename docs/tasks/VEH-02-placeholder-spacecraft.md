# VEH-02: Placeholder spacecraft

> **Superseded in part by [PERSIST-01](PERSIST-01-persistent-universe-state.md), in force once that node is `done`:** R2, "`<craft>` is any prefix of the ID that matches exactly one loaded craft" and the `list` row "Lists the loaded craft"; R7, second bullet (a player who logs in again is not seated); requester checks 8 and 9 (not seated after reconnecting or restarting).

Roadmap node: **VEH-02** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for VEH-02 ("two players in two craft see each other through their windows in the space dimension; leaving and re-entering seats works; game tests cover spawning and seating") and do not loosen it.

## Contract documents

None.

## Objective

Give the space dimension ([SPACE-01](SPACE-01-initial-space-dimension.md)) one kind of spacecraft that players can sit in, look out of and see each other in: a fixed design, spawned and moved by debug command, with all state decided by the server. It is the craft DEMO-1 is demonstrated with and the one FLY-01 later puts into orbit.

## Terms

- **Craft:** one spawned instance of the fixed design.
- **Centre:** the point at the middle of the design's bounding box. A craft's position is the position of its centre, and it turns about its centre.
- **Craft axes:** axes fixed to the craft: forward (towards the nose), up (towards the roof) and right.
- **Seated:** occupying one of a craft's seats.

## Requirements

### R1. The design

- There is one design, the same for every craft, made to look like vanilla blocks. It is full size: 7 to 9 blocks wide, 4 to 6 tall and 11 to 15 long, with an enclosed cabin.
- It has glass windows at the front and on both sides, placed so that a seated player looking forward, left or right can see outside the craft.
- It has four seats a player can recognise as seats: one pilot seat (seat 0) at the front and three passenger seats (seats 1 to 3).
- A craft is not made of blocks in the world. Spawning it places no blocks and removing it leaves none.

### R2. Commands

All commands are debug tools and require permission level 2 (or the server console). A refused command changes nothing and says why.

| Command | Effect |
| --- | --- |
| `/spacemod craft spawn` | Spawns a craft with its centre at the command source's position, level, its nose pointing along the source's yaw. |
| `/spacemod craft spawn <x> <y> <z> [<yaw>]` | Spawns a craft with its centre at that position, level, its nose at `yaw` in Minecraft degrees (0 if omitted). |
| `/spacemod craft list` | Lists the loaded craft: ID, position, velocity, spin and who is in which seat. |
| `/spacemod craft remove <craft>` | Removes the craft. Its riders are unseated. |
| `/spacemod craft seat <player> <craft> <seat>` | Seats the player in seat 0 to 3, from any distance. Refused if the seat is occupied or the player is not in the craft's dimension. |
| `/spacemod craft unseat <player>` | Unseats the player if they are seated in a craft. |
| `/spacemod craft move ...`, `spin ...`, `stop ...` | Debug movement, R5. |

Spawning is refused when the command's dimension is not `spacemod:space`.

Each craft gets a random version 4 UUID when it is spawned. That craft ID is not the Minecraft entity's UUID, stays the same for the life of the craft and is never given to another craft. `spawn` reports the first 8 characters of the ID, `list` shows them, and `<craft>` is any prefix of the ID that matches exactly one loaded craft. A prefix that matches none or several is refused.

### R3. Sitting down and getting up

- A player who right-clicks a free seat that is under the crosshair and within 4.5 blocks sits in it. No command, permission or item is needed. This works however the craft is turned, and while it moves.
- A player seated in a craft who right-clicks another free seat of any craft, under the same conditions, moves to that seat.
- Sneaking (the vanilla dismount key) gets the player up. If the craft is still, the player is then inside the cabin, within reach of the seat they left.
- The player can sit down again at once, in the same or another seat, any number of times.
- A seat holds at most one player. If two players try for the same seat, one gets it and the other stays where they were. A player occupies at most one seat.
- The server decides every seating. It refuses a request for an occupied or non-existent seat, for a craft in another dimension, from a spectator, or from a player farther than 6 blocks from the seat, whatever the client asked for.
- Only players sit in craft seats.

### R4. Views

- **Cockpit view.** While seated in first person, the camera is at the seated player's eye position in the craft and turns with the craft in yaw, pitch and roll: with the mouse still, the craft's interior stays still on screen. The mouse looks around relative to the craft. Looking straight up or down does not make the view shake or flip.
- **Exterior camera.** While seated, the vanilla perspective key (F5) gives third-person views that orbit the craft's centre, far enough out that the whole craft fits in view. Getting up restores vanilla third person.
- **Other riders** are drawn in their seats and tilted with their craft.
- **Other craft** are drawn at their position and rotation, including when seen through the windows of the viewer's own craft.
- **Light.** Craft and seated players are clearly visible in the space dimension without any other light source.
- Players who are not seated in a craft keep vanilla cameras.

### R5. Debug movement

| Command | Effect |
| --- | --- |
| `/spacemod craft move <craft> <vx> <vy> <vz>` | The craft's centre moves at that velocity in m/s (blocks per second) along the dimension's x, y and z axes. A speed over 40 m/s is refused. |
| `/spacemod craft spin <craft> yaw\|pitch\|roll <degrees-per-second>` | The craft turns about that craft axis, through its centre. Positive is nose right for `yaw`, nose down for `pitch`, right side down for `roll`. A rate over 45°/s in either direction, or a value that is not finite, is refused. A new `spin` replaces the previous one and continues from the craft's current rotation. |
| `/spacemod craft stop <craft>` | Velocity and spin become zero. The craft stays where it is, as it is turned. |

Velocity and spin are independent: setting one leaves the other running. Changing or stopping either does not jump the craft's position or rotation. Seated players move and turn with the craft and stay seated. There is no other way to move a craft in this node; in particular, seated players' movement keys do not move it.

### R6. Synchronization

- The server alone decides each craft's existence, position, rotation and seat occupancy. No client input moves a craft.
- Every client in range shows the same craft in the same place and attitude (up to interpolation and network delay) and the same players in the same seats.
- A client that joins the server, enters the space dimension or comes into range later shows the craft, its current rotation and its current riders without anything having to change first.
- On a local dedicated server with two clients, continuous movement within R5's limits looks smooth to a rider and to an onlooker, in the requester's judgement.

### R7. Lifecycle

- A player who logs out, dies, changes dimension (including `/spacemod space leave`) or is teleported away while seated is no longer seated, and the seat is free. The craft stays in the world with its other riders undisturbed. This holds when the player was the craft's only rider.
- A player who logs in again is not seated, and no craft appears, disappears or is duplicated because of it.
- Removing a craft unseats its riders. It does not move them out of the dimension or harm them.
- After the server is stopped and started again, each craft that existed is there once, with the same craft ID, position and rotation, stopped, with all seats free. This holds even if players were seated when the server stopped.

### R8. Boundaries

- No third-party gameplay mod is needed. `core` is not changed.
- A dedicated server starts and runs without client classes.
- SPACE-01 and REND-04 behave as their specs require. Raising the space dimension's ambient light to meet R4 is allowed. Other dimensions are unchanged.

## Acceptance criteria

The level is V0: the candidate's development tests and evidence, plus the requester's review. There is no independent suite.

Automated, on the candidate:

- `./gradlew build` passes, including unit tests of: the mapping between craft-local and world positions at several rotations; motion over time for velocity, spin and both together, and continuity when either changes; the cockpit camera angles, including straight up and straight down under a rolled craft; and which seat, if any, a given ray selects.
- `./gradlew :mod:runGameTestServer` exits 0 with no failing test, and includes game tests of:
  - spawning in the space dimension (no blocks placed, distinct craft IDs) and refusal elsewhere (R1, R2);
  - permission level and argument refusals (R2, R5);
  - sitting, getting up, sitting again, changing seats, two players contending for one seat, and the server's refusals of R3;
  - movement and spin with a seated player, and `stop` (R5);
  - logout as the only rider, death, leaving the dimension, removal with riders, and saving and reloading a craft (R7).
- `./gradlew :mod:runServer -PsmokeStop` exits 0.

The candidate's message states the commands run and their results, what was not checked (an agent session cannot open a game window), and the exact commands for the requester to start one dedicated server and two clients with different player names on one machine. Workarounds needed only because of a restricted agent environment are listed and not committed.

Requester checks, with a dedicated server and two clients (players A and B), before accepting:

1. Both enter `spacemod:space`. A spawns two craft about 30 blocks apart, side by side. Both craft are clearly visible to both players.
2. A right-clicks the pilot seat of the first craft and B a seat of the second. Each sees the other's craft through their windows, with the other player seated in it.
3. With the mouse still, A's craft is spun in `yaw`, then `pitch`, then `roll` at 10°/s. A's cockpit stays still on screen and the outside turns. B sees A's craft and A turn smoothly. A also looks straight down and straight up while it rolls, without shaking.
4. A's craft is moved at 10 m/s and stopped. It moves smoothly for both, A stays seated, and there is no jump when it stops.
5. A presses F5 through the views: the third-person views circle the whole craft, also while it spins.
6. A sneaks to get up, sits in a passenger seat, gets up, and sits in the pilot seat again.
7. B right-clicks A's occupied seat and is not seated in it. B takes a free seat in A's craft, and both see each other seated in one craft.
8. B disconnects while seated and reconnects. B is not seated, the seat is free, and both craft are still there once each.
9. The server is restarted with A seated in a craft that is moving. After the restart both craft are there once each, with the same IDs, stopped, and A is not seated.
10. `/spacemod space leave` for A while seated returns A to the overworld with an ordinary camera.

## Out of scope

- Flying the craft from the pilot seat, throttle, engines and fuel (CTRL-01). The pilot seat has no powers in this node.
- Orbits, astronomical state and the sky following the craft (FLY-01).
- Persistent craft records independent of the entity, unloaded craft continuing to move, and reconnecting into a seat (PERSIST-01).
- Other designs, player-built craft, block-entity data and inventories (ASSY-*).
- Collision with the craft or its blocks, damage to it, and impacts (IMPACT-01).
- Craft seen beyond Minecraft's entity range (REND-05, REND-06).
- Setting an existing craft's position or rotation in one step. VEH-01 found that riders' cameras disagree with the craft for a tick when this is done.
- Compatibility with shader mods.

## Known limitations accepted by this spec

- A craft has no collision: players, blocks and other craft pass through it, and a seat can be selected through the craft's walls if it is within reach.
- A craft moves only while the server is ticking it. One with no player near stops moving while unloaded. A craft moved far below or above the dimension's build range exposes riders to whatever vanilla does there.
- Behaviour is checked with two players on one machine. More players, a real network and packet loss are not claimed.
- A craft appears and disappears as a whole when its centre crosses the entity tracking range.
- The craft's lighting is a placeholder, and a brighter ambient light in the space dimension lights other things there too.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-15 | First version. | Planning. The roadmap leaves open how players take a seat and how debug movement is given; this spec proposes right-click seating and movement by command only, for the requester to confirm at approval. |
