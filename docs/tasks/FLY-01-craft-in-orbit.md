# FLY-01: Craft in orbit

> **Superseded in part by [CORE-14](CORE-14-long-duration-coasting.md), in force once that node is `done`:** R2, first bullet, "re-anchored as CORE-02 §3 requires"; R2, second bullet, second sentence.

> **Superseded in part by [REGION-04](REGION-04-local-region-manager.md), in force once that node is `done`:** R1, "Placing a craft in orbit does not move or turn it in Minecraft, does not disturb its riders", as far as moving goes, and that clearing an orbit does not move the craft; R2, last bullet, that a craft without a computable state stays in the world; R3, that each orbiting craft has its own flight region with its own state as the origin, and that it does not move in Minecraft; what R3 says of `move`, `spin`, `stop` and the axes stays; R4, "Minecraft position" among what an orbiting craft has again after a reload; R5, the associated craft and items 2 and 3 of the sky's source; R6, the sources that `report` names; the automated check and requester checks 6, 7 and 9 that rest on these or on R3.

> **Superseded in part by [PERSIST-01](PERSIST-01-persistent-universe-state.md), in force once that node is `done`:** R1, "`<craft>` is a unique ID prefix of a loaded craft"; R4, "The orbit is saved with the craft".

Roadmap node: **FLY-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for FLY-01 ("a debug command places a craft in a given orbit; occupants see Earth move consistently with the orbit; targeted tests check the state handed between core and game") and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`

Only its §1 (units and view angles), §2 (universe time), §3 (astronomical frames and coasting states), §5 (the rotation `M`), §6 (the local-region mapping) and §7 (attitude) bear on this node.

## Objective

Connect four things that exist separately today: the placeholder craft ([VEH-02](VEH-02-placeholder-spacecraft.md)), the world clock ([PLAT-03](PLAT-03-astronomical-clock.md)), the orbital core with its bodies and frames ([BODY-01](BODY-01-body-catalog.md), [CORE-03](CORE-03-frames-and-time.md)) and the sky ([REND-04](REND-04-initial-celestial-rendering.md)). After this node, an operator puts a craft into orbit by command, the craft coasts on that orbit as the clock runs, and the players in it see the Earth go past their windows. Nothing changes an orbit except the command: engines come with CTRL-01.

## Terms

- **Orbiting craft:** a craft that has been given an orbit by R1 and not cleared since. A craft that is not orbiting behaves as VEH-02 specifies.
- **Orbit:** a central body (Sun, Earth or Moon) and unpowered two-body motion about it, as computed by `core`.
- **Astronomical state:** a craft's position (m) and velocity (m/s) in its central body's frame (CORE-02 §3) at a universe time `t`.
- **Centre:** the craft's centre, as VEH-02 defines it. The astronomical state is the state of this point.
- **Flight region:** the correspondence between Minecraft positions around an orbiting craft and astronomical positions (R3).
- **Catalog:** BODY-01's bodies, with their constants and their positions at `t`.
- **Atmosphere boundary:** the catalog's atmosphere limit above a body's mean radius (100 km for the Earth). A body with no atmosphere limit is airless, and its boundary is its surface (the mean radius).

## Requirements

### R1. Commands

The commands extend VEH-02's `/spacemod craft` and follow its rules: permission level 2 (or the server console), `<craft>` is a unique ID prefix of a loaded craft, and a refused command changes nothing and says why. `<body>` is `earth`, `moon` or `sun`.

| Command | Effect |
| --- | --- |
| `/spacemod craft orbit <craft> <body> circular <altitude-km> [<inclination-deg>]` | At the current universe time, the craft's astronomical state about `<body>` becomes position `(R + h, 0, 0)` and velocity `√(μ / (R + h)) · (0, cos i, sin i)`, where `R` and `μ` are the catalog's radius and gravitational parameter, `h` is the altitude and `i` the inclination to the ecliptic (0 if omitted, accepted from 0 to 180). |
| `/spacemod craft orbit <craft> <body> state <x> <y> <z> <vx> <vy> <vz>` | At the current universe time, the craft's astronomical state about `<body>` becomes exactly that position in m and velocity in m/s. |
| `/spacemod craft orbit <craft> clear` | The craft stops being an orbiting craft. Refused if it is not one. |
| `/spacemod craft orbit <craft> info` | Reports the central body, the universe time, the position (m) and velocity (m/s) at that time, the altitude above the body's mean radius (km), the periapsis and apoapsis altitudes (km) and the period (s). Refused if the craft is not orbiting. Changes nothing. |

Both placing commands work on a craft that is already orbiting and replace its orbit. They are refused unless:

- every number is finite;
- the orbit is closed (an ellipse, including a circle);
- the periapsis of the whole orbit, wherever on it the craft is placed, is at least 1 km above the body's atmosphere boundary, or above its surface if the body is airless (for the Earth, a periapsis altitude of at least 101 km; for the Moon, at least 1 km);
- its apoapsis is at most 10¹² m from the body's centre.

These limits are rules of FLY-01's placement commands only. They are not rules of `core`, of coasting (R2) or of how later nodes may change an orbit.

Placing a craft in orbit does not move or turn it in Minecraft, does not disturb its riders and leaves a running spin running. A debug velocity set with `move` becomes zero.

`/spacemod craft list` shows, for each orbiting craft, that it is orbiting and about which body.

### R2. Coasting

- From the moment it is placed, an orbiting craft's astronomical state at any later universe time `t` is the two-body motion of the placed state about its central body, computed by `core`'s propagator and re-anchored as CORE-02 §3 requires. It depends on universe time only: not on wall-clock time, the tick rate or lag.
- For a circular orbit placed by command, the position is within 1 m and the velocity within 0.001 m/s of the closed-form circular motion for the first 30 days of universe time. A craft keeps coasting beyond 30 days; no accuracy beyond CORE-01's is promised there.
- While the world's clock has only moved forwards, the state at a given `t` is the same, bit for bit on the same build and runtime, however often or seldom it was asked for in between, whether or not the craft was loaded, and whether or not the world was saved and reloaded.
- If `core` cannot produce a state, the craft stays in the world, `info` says why, the sky treats the craft as not orbiting, and the server keeps running.

### R3. The flight region

Each orbiting craft has a flight region. At universe time `t` it is CORE-02 §6's mapping with anchor `A` = the craft's centre in Minecraft coordinates and origin `O(t)` = the craft's astronomical state at `t`. So:

- the craft's centre corresponds to the craft's astronomical position and velocity, at every `t`;
- a point at Minecraft position `n` moving at `u` blocks/s corresponds to `r + Mᵀ (n − A)` and `v + Mᵀ u`, where `(r, v)` is the craft's astronomical state at `t`;
- the region's axes do not turn (CORE-02 H1), so the Earth moves past the craft's windows over an orbit.

The region moves with the craft astronomically. The craft does not move in Minecraft because of its orbit: its centre stays where it was. `/spacemod craft move` is refused for an orbiting craft. `spin` and `stop` work as in VEH-02 and do not affect the orbit.

### R4. Identity and saving

- An orbiting craft keeps its VEH-02 craft ID. Placing, replacing and clearing an orbit never change it.
- The orbit is saved with the craft. After the craft unloads and reloads, or the server stops and starts, the craft is there once, with the same ID, Minecraft position, rotation and orbit, and R2 holds for it. Time the server was stopped does not move it, because the clock did not run; time it was unloaded on a running server does.

### R5. The sky follows the craft

This replaces REND-04's fixed viewer position whenever there is an orbiting craft to see the sky from. In `spacemod:space`, each client keeps at most one **associated craft** for its player:

- sitting in a craft makes it the associated craft, whether or not it is orbiting;
- getting up keeps the association with the craft the player got up from;
- a player who is not seated and has no associated craft becomes associated with the nearest orbiting craft whose centre is within 128 blocks (at equal distances, the one with the lowest craft ID);
- while the association lasts, no other craft takes it over, however near it is or whatever its orbit, unless the player sits in that craft;
- the association ends when the player is not seated and the craft's centre is more than 128 blocks away, when the craft is removed or no longer loaded for that client, or when the player leaves the space dimension or the world. Clearing the craft's orbit does not end it.

The sky's source is then, in this order:

1. a viewer position chosen with `/spacemodsky` (R6);
2. otherwise, the associated craft, if it is orbiting;
3. otherwise, REND-04's default scene, unchanged. In particular, a player associated with a craft that is not orbiting does not get the sky of another craft nearby.

The association is a temporary way of choosing the craft, for display only and not saved. The REGION nodes are expected to replace it with the player's flight region; the rest of R5 depends only on which craft, if any, is the source.

With a craft as the source, the sky is drawn from that craft's astronomical position, with the Sun, Earth and Moon at their catalog positions and with their catalog radii, all at the same universe time. REND-04's requirements for direction, size, occlusion, lighting, stars and hiding (its R3 to R6 and R8) apply to this scene, with two changes:

- a body whose surface is less than 1 km from the viewer, or which contains the viewer, is not drawn;
- the Moon's map is turned about ecliptic north so that its 0° longitude faces the Earth at all times, within 1°. The Earth's map keeps REND-04's fixed orientation.

Whether a player is the pilot or a passenger makes no difference, and neither does the camera view. A player who sits down, joins or comes into range later gets the craft's sky without anything having to change first. Players in craft on different orbits each see their own craft's sky.

The sky's universe time follows the server's clock:

- at the normal tick rate on a local server, it is within 0.25 s of the server's clock and advances smoothly between ticks, without visible steps, and does not run backwards while the clock runs forwards;
- while the game is frozen it stands still, within 0.5 s of the freeze taking effect;
- after `/tick sprint` or any other jump of the clock, it matches the server's clock again within 1 s.

The client's computation is for display. Nothing a client computes or sends changes a craft's orbit, its astronomical state or the clock.

### R6. Sky debug command

REND-04's `/spacemodsky` changes as follows:

- `viewer leo`, `two-radii`, `moon` and `at <x> <y> <z>` behave as before and take precedence over craft;
- `viewer auto` is new and returns to automatic selection (R5, items 2 and 3). It is the setting a client starts with and returns to when the player leaves the world;
- `report` first prints the source of the sky being drawn (`craft` with its 8-character ID, `default`, or `manual`), then REND-04's line for each body drawn, computed for the scene being drawn at that moment.

### R7. Boundaries

- `core` is not changed.
- No third-party gameplay mod is needed. A dedicated server starts and runs without client classes.
- Craft that are not orbiting, other dimensions, and the VEH-02, PLAT-03 and SPACE-01 requirements not changed above behave as their specs require. The clock is still advanced only as PLAT-03 specifies; this node sends its value to clients, which PLAT-03 R7 left to later nodes.

## Acceptance criteria

The level is V0: the candidate's development tests and evidence, plus the requester's review. There is no independent suite.

Automated, on the candidate:

- `./gradlew build` passes, including unit tests of: coasting against closed-form circular motion and against re-anchoring at different moments (R2); the sky scene for a craft about the Earth and about the Moon, against values written out independently of the code under test (R5); the Moon's orientation; the choice of sky source, including getting up next to a nearer craft, a craft that is not orbiting and each way an association ends; and the client's display time under steady ticks, a freeze and a jump.
- `./gradlew :mod:runGameTestServer` exits 0 with no failing test, and includes game tests of the state handed between core and game:
  - placing by `circular` and by `state`, and the astronomical state read back from the craft at the placement time and after the clock has advanced (R1, R2);
  - the flight region mapping the craft's centre and points offset along each Minecraft axis (R3);
  - that the craft's Minecraft position does not change while it orbits, with a seated player, and that `spin` leaves the orbit alone (R3);
  - saving and reloading an orbiting craft, with the same ID and bit-identical state at a later `t` (R4);
  - what a client is given for an orbiting craft being enough to reproduce the server's astronomical state at the same `t` (R5);
  - each refusal in R1, including an orbit that is high where the craft is placed but has its periapsis inside the Earth's atmosphere; `move` on an orbiting craft, `clear`, and the permission level.
- `./gradlew :mod:runServer -PsmokeStop` exits 0.

The candidate's message states the commands run and their results, what was not checked (an agent session cannot open a game window), and the exact commands for the requester to start the checks below.

Requester checks before accepting, in a creative world with cheats (`./gradlew :mod:runClient`). `<id>` is the ID the spawn command prints.

1. `/spacemod space enter @s`, `/spacemod craft spawn 0 64 20 0`, sit in the pilot seat. The sky is REND-04's, and `/spacemodsky report` says `default`.
2. `/tick freeze`, then `/spacemod craft orbit <id> earth circular 400`. `/spacemodsky report` says `craft <id>` and gives the Earth at yaw 90.0, pitch 0.0, 140.4° across. The Earth is out of the right-hand windows.
3. `/tick sprint 27724` (a quarter of the orbit) and wait for the sprint to report that it finished. The Earth is now ahead, out of the front windows: `report` gives yaw 0.0 ± 1.0, pitch 0.0.
4. `/tick sprint 27724` again. The Earth is out of the left-hand windows: `report` gives yaw −90.0 ± 1.0.
5. `/tick unfreeze` and watch a window for half a minute. The Earth's surface slides past smoothly while the cabin stays still. `/tick freeze` stops it and `/tick unfreeze` resumes it.
6. Get up. The sky is still the craft's. `/tp @s 0 64 1000`: the sky is the default one. Come back to the craft: the craft's sky returns.
7. `/spacemod craft spawn 60 64 20 0`, and put the new craft `<id2>` in `moon circular 100`. Sit in `<id>` and get up. Fly until `<id2>` is clearly the nearer craft: `report` still says `craft <id>`. Sit in `<id2>`: `report` says `craft <id2>`. Get up and fly back to `<id>`: `report` still says `craft <id2>`.
8. Save and quit, and open the world again. `/spacemod craft orbit <id> info` shows the Earth orbit with a period of 5544.9 s, and sitting in `<id>` shows its sky.
9. `/spacemod craft orbit <id> earth circular 90` is refused (inside the atmosphere) and the orbit is unchanged. `/spacemod craft move <id> 5 0 0` is refused. After `/spacemod craft orbit <id> clear`, the sky is the default one, although `<id2>` is nearby and orbiting, and the same `move` works.
10. With a dedicated server and two clients (players A and B) and two craft: put one in `earth circular 400` and the other in `moon circular 100`, and seat A in the first and B in the second. A sees the Earth filling a large part of the sky and B sees the Moon doing so. B takes a passenger seat in A's craft and sees what A sees.

## Out of scope

- Changing an orbit by flying: throttle, burns, attitude control and fuel (CTRL-01).
- Craft records independent of the craft entity, listing or finding craft that are not loaded, and keeping the clock and craft consistent after a crash (PERSIST-01).
- Several craft sharing one flight region, craft seen at their true relative positions, and moving craft between regions (REGION-01 to REGION-04, REND-05, REND-06).
- Instruments and any HUD (UI-02). `info` is a debug command.
- Impacts, atmosphere and drag, events such as apoapsis, and a change of central body (IMPACT-01, CORE-07, CORE-09, CORE-05).
- Time warp (TIME-02). `/tick sprint` advances the clock because it advances the game.
- Open (parabolic or hyperbolic) orbits, and placing a craft in an orbit that fails R1's periapsis limit.
- The rotation of the Earth or any other body. It is wanted, as a separate Phase 2 roadmap node; R5's turning of the Moon's map towards the Earth is all this node does.
- Sunlight on craft, shadows and eclipse darkening.
- Compatibility with shader mods.

## Known limitations accepted by this spec

- Every orbiting craft is its own flight region. Two craft a few blocks apart in Minecraft can be on unrelated orbits; they still see each other as neighbours, and each still gets its own sky. REGION-01 to REGION-04 replace this.
- A player who is not seated sees the sky of their associated craft up to 128 blocks from that craft's centre, not corrected for where they stand. Changing source changes the sky in one step. The association is not remembered across leaving the world.
- R1's periapsis limit concerns the central body only. An orbit may pass through another body or its atmosphere; nothing happens to the craft.
- The orbit is saved with the craft entity, so it is only as safe as the entity, and after a crash the craft and the clock may come back from different moments. PERSIST-01 owns both.
- The Earth does not turn under the craft, so the ground track does not shift from orbit to orbit.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-15 | First version. | Planning. |
| 2026-12-15 | Sky source follows an explicit association with a craft (R5); periapsis must clear the atmosphere boundary by 1 km (R1); body rotation recorded as wanted in a separate node. Requester checks extended to cover both. | Requester's clarifications on the first draft, before approval. |
