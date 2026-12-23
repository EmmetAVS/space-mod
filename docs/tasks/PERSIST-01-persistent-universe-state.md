# PERSIST-01: Persistent universe state

Roadmap node: **PERSIST-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V1

Requirements in this document are binding. They tighten the roadmap's "Done when" for PERSIST-01 and do not loosen it. Where this spec and a contract document differ, this spec governs; the statements it replaces are listed under "Supersedes".

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`: §2 (universe time and the clock), §3 (body-centred states and the 30-day anchor grid), §8 (identity).
- `docs/decisions/CORE-04-trajectory-events-prediction.md`: §3, "Record changes" and the rule that a record keeps "accuracy lost".
- `docs/tasks/PLAT-03-astronomical-clock.md`: R3 to R5.
- `docs/tasks/VEH-02-placeholder-spacecraft.md`: the craft, its seats and commands.
- `docs/tasks/FLY-01-craft-in-orbit.md`: R1 (orbit commands), R2 (coasting), R4 (identity and saving).
- `docs/tasks/CTRL-01-basic-flight-controls.md`: R1 (pilot authority) and R3 (fuel and burns).
- `docs/tasks/CORE-11-exact-time-propagation.md`: `HopCoast` (R1 and R5).

## Objective

Today a craft is a Minecraft entity and everything about it is saved in that entity: it cannot be found while its chunk is unloaded, it is only as safe as the entity, the clock is saved separately from it, and logging out empties the seat. After this node each craft has a record that is saved together with the clock and does not depend on the entity or on any player. An operator can find and command a craft that is not loaded; a player who disconnects, or whose server restarts, comes back in their seat wherever the craft has got to; and damaged saved data stops the server instead of being silently replaced.

## Terms

- **Craft:** a VEH-02 craft.
- **Record:** the saved description of one craft: identity, representation, dimension, position, attitude, fuel, trajectory and seat holders.
- **Craft entity:** the Minecraft entity that stands for a record in a world. A craft is **loaded** while its craft entity is in the world.
- **Trajectory:** how an orbiting craft moves astronomically: a model, a central body and an anchor (a state at a universe time). A craft that is not orbiting has none.
- **Seat holder:** the player recorded as occupying a seat, connected or not. A holder who is not connected is **absent**.
- **Universe file:** `<world>/data/spacemod_universe.dat` (R9).
- **Old clock file:** `<world>/data/spacemod_clock.dat`, written by earlier builds.
- **Destroyed:** ceased to exist, as R1 allows.

## Requirements

### R1. Records and identity

- Every craft has exactly one record from the moment it is created until it is destroyed. `/spacemod craft spawn` creates one. So does any other way a craft entity with a craft ID unknown to the world enters `spacemod:space`, such as `/summon`. Records exist only for `spacemod:space`: a new craft entity that would enter another dimension does not stay in the world.
- A craft is destroyed only by `/spacemod craft remove` or by `/kill` applied to its craft entity. Its ID is then retired: no saved, copied or summoned entity carrying that ID brings it back.
- Any other disappearance of the craft entity (its chunk unloading, the server stopping, another mod discarding it) leaves the record unchanged.

### R2. The craft entity

- A record has at most one craft entity at any moment. A second entity carrying the same ID does not stay in the world and changes nothing.
- When the chunk containing a record's position is loaded far enough to run entities, the record has its craft entity within 20 server ticks, with the record's ID, position, attitude, orbit, fuel and seat holders.
- A craft does not change dimension. An attempt to move a craft entity to another dimension leaves the craft, with the same record, where it was.
- The mod does not load a chunk because of a craft that is not loaded, except to seat a returning player (R5). Spawning loads the chunk it spawns into, as before.
- VEH-02's debug velocity and spin and CTRL-01's pilot controls are not part of the record. A craft entity that has just appeared is still, with the engine off, throttle zero and steering neutral.

### R3. Unloaded craft

- An orbiting craft's state at universe time `t` follows FLY-01 R2 whether or not it is loaded, whether its holders are connected or absent, and across any number of saves and restarts. It is bit for bit what `HopCoast.stateAt` gives, with the catalog's gravitational parameter, for the anchor last set by a placement command or committed by a burn.
- In every universe file written after the server has run 20 ticks, `Clock − Time` of each trajectory is at most `HopCoast.HOP_MICROS + 1,000,000` µs, for unloaded craft too, unless `core` cannot compute the next hop.
- A craft with absent holders is treated no differently from any other craft: it is listed, it has a state, its craft entity appears when its chunk is loaded, other players can see it and use its other seats, and it can be placed, cleared and destroyed.

### R4. Saving and restarting

- The universe file holds the clock and every record. It is written whenever Minecraft saves the world, and its clock and records are always from the same moment. After the server process is killed, the world loads with the clock and records of one completed write: never a clock from one and records from another.
- After a normal stop and start the same craft exist, each once, with the same ID, position (same doubles), attitude (each of the craft's axes within 10⁻¹² of its direction before), fuel (same double), trajectory (same model, body, anchor and accuracy) and seat holders, and the clock has the value it had when the world was last saved.

### R5. Players

- A player **takes** a seat by any way VEH-02 allows. The player holds it until one of these, and nothing else: the player gets up while connected (sneaking, or anything else that dismounts a connected player while the craft entity stays in the world), is unseated or released by command, moves to another seat, dies, changes dimension, is teleported away, or the craft is destroyed. Disconnecting, the server stopping or crashing, and the craft entity disappearing without destroying the craft do not end it. When a craft entity that disappeared returns, its connected holders are seated in it again.
- A seat has at most one holder, and a player holds at most one seat in the whole world.
- A held seat is occupied: every other player's attempt to take it, by clicking or by command, is refused as VEH-02 R3 says, whether the holder is connected or absent.
- A holder who joins the server again is, within 100 server ticks of joining, seated in that seat of that craft, in the craft's dimension, wherever the craft now is and whether or not it was loaded, with zero velocity. From then on getting up behaves as VEH-02 and CTRL-01 describe.
- A player whose seat ended while they were absent (the craft destroyed, or the seat released) joins not seated, at their saved position and dimension, alive, unharmed and with zero velocity.
- A player who held no seat when they disconnected joins not seated, as vanilla places them.

### R6. Commands

Permission and refusal rules are VEH-02's: permission level 2 or the server console, and a refused command changes nothing and says why. `<craft>` is any prefix of a craft ID that matches exactly one record, loaded or not.

| Command | Behaviour |
| --- | --- |
| `/spacemod craft list` | One line for every record. Each line begins with the first 8 characters of the ID. The line of a craft that is not loaded contains the word `unloaded`, and no other line does. |
| `/spacemod craft record <craft>` | New. Prints the record (below). Changes nothing and loads no chunk. |
| `/spacemod craft release <craft> <seat>` | New. Ends the hold on that seat, unseating the holder if connected. Refused if the seat is not held. |
| `/spacemod craft remove <craft>`, `orbit <craft> ...` | Work the same on a craft that is not loaded as on one that is, and load no chunk. |
| `/spacemod craft move`, `spin`, `stop`, `seat` | Refused for a craft that is not loaded, saying so. |

`record` prints one `name=value` line for each of the following, in this order. Numbers are printed so that parsing them gives back the same `double` or `long`; several numbers on one line are separated by single spaces.

| Name | Value |
| --- | --- |
| `id` | the full craft ID |
| `representation` | `spacemod:placeholder` |
| `dimension` | `spacemod:space` |
| `loaded` | `true` or `false` |
| `position` | x, y, z |
| `rotation` | x, y, z, w |
| `fuel_kg` | the fuel |
| `seat0` to `seat3` | the holder's UUID, or `free` |
| `time` | the clock, µs |
| `trajectory` | `spacemod:kepler-coast`, or `none` |

When `trajectory` is not `none`, these follow:

| Name | Value |
| --- | --- |
| `body` | `spacemod:sun`, `spacemod:earth` or `spacemod:moon` |
| `anchor_time` | µs |
| `anchor_state` | x, y, z, vx, vy, vz (m, m/s) |
| `accuracy_lost` | `true` or `false` |
| `state` | the state at `time` as six numbers, or `unavailable` followed by a space and the reason |
| `state_guaranteed` | `false` if `accuracy_lost` is true, the state is unavailable, or `HopCoast.stateAt` for the anchor at `time` reports accuracy not guaranteed; otherwise `true` |

### R7. Accuracy lost

- A placement command (`orbit ... circular` or `state`) starts a new trajectory with "accuracy lost" false.
- "Accuracy lost" becomes true when anything that moves the stored anchor, a 30-day hop or a burn (including the coast up to the start of the burn), reports accuracy not guaranteed.
- Once true it stays true through every later hop, burn, unload, save and restart, until the trajectory is replaced by a placement command or cleared.

### R8. Unreadable saved data

If the universe file exists and is not a valid universe file (R9), the server does not run: it logs an error that names the file, runs no game tick, and leaves the file byte for byte as it was. A single-player world in this state does not open. The same holds for the old clock file when there is no universe file and the old clock file exists but does not hold a readable non-negative clock value.

The mod never skips, repairs or drops an unreadable record and carries on, and never replaces an unreadable clock with zero.

A world with neither file starts with a clock of zero and no records.

### R9. The universe file

The universe file is a gzip-compressed NBT file in Minecraft's saved-data layout: a root compound with the game's `DataVersion` and a compound `data`. `data` holds:

| Key | Type | Meaning |
| --- | --- | --- |
| `Format` | int | `1` |
| `Clock` | long | universe time, µs, at least 0 |
| `Craft` | list of compounds | the records |
| `Retired` | list of UUIDs | IDs of destroyed craft |

Each record holds:

| Key | Type | Meaning |
| --- | --- | --- |
| `Id` | UUID | the craft ID |
| `Representation` | string | `spacemod:placeholder` |
| `Dimension` | string | `spacemod:space` |
| `Position` | list of 3 doubles | finite |
| `Rotation` | list of 4 doubles | x, y, z, w; finite, of length 1 within 10⁻⁶ |
| `Fuel` | double | from 0 to 200 |
| `Seats` | compound | keys `"0"` to `"3"`, each a holder's UUID; a free seat has no key |
| `Trajectory` | compound, absent if not orbiting | below |

A trajectory holds `Version` (int, `1`: the version of this trajectory record), `Model` (string, `spacemod:kepler-coast`), `Body` (string, a catalog body ID), `Time` (long, µs), `X`, `Y`, `Z`, `VX`, `VY`, `VZ` (finite doubles, m and m/s) and `AccuracyLost` (byte, 0 or 1).

UUIDs are written as Minecraft writes them in NBT (an int array of four). A file is valid when it is readable, has every key above with that type and in that range, names only the values listed for `Format`, `Representation`, `Dimension`, `Version`, `Model` and `Body`, has no craft ID twice or both in `Craft` and in `Retired`, and names no player in more than one seat. Keys not listed here are ignored and need not be kept.

### R10. Worlds saved by earlier builds

- With no universe file and a readable old clock file, the clock continues from its value. Once the universe file has been written, the old clock file is renamed to `spacemod_clock.dat.migrated`.
- A craft saved by an earlier build in a `spacemod:space` chunk gets its record when that chunk first loads, with the same ID, position, attitude, fuel (by CTRL-01's rules for a missing or unreadable value) and orbit, "accuracy lost" false and all seats free. Until then it is not listed.
- That craft is not lost or duplicated if the server process is killed at any later moment.

### R11. Boundaries

- No third-party gameplay mod is needed. A dedicated server starts and runs without client classes.
- Requirements of the contract documents not changed here still hold, including the clock's advance and freeze rules, CTRL-01's "never continue a burn from a save" and FLY-01's sky.
- No new public Java API is part of this contract: the behaviour is observed through commands, the universe file and the game.

## Acceptance criteria

The level is V1: a passing final report from an independent suite, authored from this contract. The suite covers at least:

1. **Restart (R3, R4):** a world with several craft (orbiting about each body, not orbiting, different fuel, attitudes, held seats) across a real stop and start of a server, compared field by field, with states checked against `HopCoast` for times before, at and after hop boundaries.
2. **Killed process (R4):** clock and records after a kill are those of one completed save.
3. **Unload and reload (R1, R2, R3, R6):** repeated chunk unloading and loading, commands on unloaded craft, copied or summoned entities with a known or retired ID, a discarded entity, an attempted dimension change, and a count of craft entities and records after each.
4. **Disconnect and reconnect (R5):** reconnection into a seat of a loaded craft and of an unloaded one, held-seat refusals, release and destruction while absent, two players, and every way of ending a hold.
5. **Accuracy lost (R7):** set by an unguaranteed hop and by an unguaranteed burn, kept through re-anchoring, burns, unload and restart, and reset by a placement.
6. **Unreadable data (R8, R9):** each way a file can be invalid, checking that the server does not run and the file is unchanged.
7. **Earlier worlds (R10):** a world written by the build on `main` at approval, then opened by the candidate.

Also on the candidate: `./gradlew build`, `./gradlew :mod:runGameTestServer` (exit 0, no failing test) and `./gradlew :mod:runServer -PsmokeStop` (exit 0) pass. The GameTest server has the `spacemod:space` level, as before.

The candidate's message states the commands run and their results, what was not checked (an agent session cannot open a game window), and the exact commands for the checks below.

Requester checks before accepting, with a dedicated server and two clients (players A and B) in creative with cheats:

1. A spawns a craft in `spacemod:space`, puts it in `earth circular 400`, sits in the pilot seat and B in a passenger seat.
2. The server is stopped and started while both are seated. Both rejoin into the same seats, see the Earth where the orbit puts it, and do not drift. Getting up, neither slides away.
3. A disconnects while seated. B stays aboard, cannot take A's seat, and the Earth keeps moving. A reconnects and is in the pilot seat, with the engine off.
4. Both disconnect; after a minute the console's `/spacemod craft list` shows the craft `unloaded` and `record` shows a state that has moved. Both rejoin into their seats.
5. B disconnects while seated; A removes the craft. B rejoins alive, not seated, and does not drift.

## Out of scope

- Collisions, impacts and what destroying a craft does to the players aboard it, connected or absent (IMPACT-01). Here `remove` and `/kill` are operator tools and harm nobody.
- Registering craft with CORE-07's event schedule and switching them to its trajectory types (IMPACT-01).
- Satellites as their own kind of object, their release and payloads (SAT-01). An uncrewed craft is persisted like any other.
- Moving craft between regions or dimensions (REGION-04, WORLD-01) and drawing unloaded or distant craft (REND-05, REND-06).
- Time warp (TIME-02) and judging which craft may warp.
- Saving debug motion, pilot controls or a burn in progress.
- Backups, repair tools and recovery of a damaged file.

## Known limitations accepted by this spec

- An absent player keeps their seat indefinitely, including the pilot seat; only an operator's `release` or `remove` frees it.
- One unreadable record stops the whole server until an operator restores or edits the file.
- A craft that an operator had teleported out of `spacemod:space` in an earlier build gets no record and is left as it was.
- A craft saved by an earlier build is unknown until its chunk is loaded once. Accuracy that an earlier build lost cannot be known, so such craft start with "accuracy lost" false.
- A world from an earlier build whose old clock file has been deleted starts at zero: nothing but the craft in unvisited chunks records that the clock had run.
- After a crash, chunks and player data may be newer than the universe file; craft and the clock go back together to the last write.
- Going back to an earlier build loses the craft: it does not read the universe file.

## Supersedes

- `docs/tasks/VEH-02-placeholder-spacecraft.md`: R2, "`<craft>` is any prefix of the ID that matches exactly one loaded craft" and the `list` row "Lists the loaded craft"
- `docs/tasks/VEH-02-placeholder-spacecraft.md`: R7, first bullet, as it applies to logging out
- `docs/tasks/VEH-02-placeholder-spacecraft.md`: R7, second bullet (a player who logs in again is not seated)
- `docs/tasks/VEH-02-placeholder-spacecraft.md`: R7, third bullet (all seats free after a restart)
- `docs/tasks/VEH-02-placeholder-spacecraft.md`: requester checks 8 and 9 (not seated after reconnecting or restarting)
- `docs/tasks/FLY-01-craft-in-orbit.md`: R1, "`<craft>` is a unique ID prefix of a loaded craft"
- `docs/tasks/FLY-01-craft-in-orbit.md`: R4, "The orbit is saved with the craft"

## Replaced statements

**VEH-02 R2 and FLY-01 R1:** `<craft>` named a loaded craft, and `list` showed loaded craft. Now R6.

**VEH-02 R7, first bullet:** "A player who logs out [...] while seated is no longer seated, and the seat is free." Logging out now keeps the seat (R5). The rest of the bullet stands.

**VEH-02 R7, second bullet:** "A player who logs in again is not seated, and no craft appears, disappears or is duplicated because of it." Now R5; no craft is added, lost or duplicated by it.

**VEH-02 R7, third bullet, and requester checks 8 and 9:** craft return "stopped, with all seats free". Craft still return stopped; seats keep their holders (R4, R5).

**FLY-01 R4:** "The orbit is saved with the craft." It is saved in the craft's record (R4, R9). The rest of R4 stands.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-23 | First version. | Planning. The roadmap leaves open whether an absent player keeps their seat and what to do with unreadable data; this spec proposes a held seat and refusing to run, for the requester to confirm at approval. |
