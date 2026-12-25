# PERSIST-01: Persistent universe state

> **Superseded in part by [CORE-14](CORE-14-long-duration-coasting.md), in force once that node is `done`:** R3, first bullet (`HopCoast.stateAt`) and second bullet (`Clock − Time`); R6, `state_guaranteed`; R7, second and third bullets, where they mention hops; R8, R9 and R10, the limit of 2^53; acceptance criteria, items 1 and 5, where they mention hops.

> **Superseded in part by [REGION-04](REGION-04-local-region-manager.md), in force once that node is `done`:** R2, second bullet, and R3, third bullet, "its craft entity appears when its chunk is loaded", for orbiting craft (the position is the one in its region); R2, fourth bullet, and R6, "load no chunk" for `orbit`, where a transfer or a returning player needs the chunks; R4, "position (same doubles)", for orbiting craft; R5, the last two bullets, for a craft that was orbiting and for a player who was floating in a region; R6, the refusal of `seat` for an orbiting craft that is not loaded, and `position` in `record`; R8, "greater than `1`", and R9, `Format`, `Dimension` and `Position`; R10, second bullet, "position", for a craft that was orbiting.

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
- `docs/tasks/CTRL-02-creative-fuel-commands.md`: R1 (the `set` commands), R3 (infinite fuel) and R4 (persistence and sync).

## Objective

Today a craft is a Minecraft entity and everything about it is saved in that entity: it cannot be found while its chunk is unloaded, it is only as safe as the entity, the clock is saved separately from it, and logging out empties the seat. After this node each craft has a record that is saved together with the clock and does not depend on the entity or on any player. An operator can find and command a craft that is not loaded; a player who disconnects, or whose server restarts, comes back aboard wherever the craft has got to, without having blocked a seat for anyone else meanwhile; and damaged saved data falls back to the previous copy, or stops the server, instead of being silently replaced.

## Terms

- **Craft:** a VEH-02 craft.
- **Record:** the saved description of one craft: identity, representation, dimension, position, attitude, fuel, infinite fuel, trajectory and who is aboard.
- **Craft entity:** the Minecraft entity that stands for a record in a world. A craft is **loaded** while its craft entity is in the world.
- **Trajectory:** how an orbiting craft moves astronomically: a model, a central body and an anchor (a state at a universe time). A craft that is not orbiting has none.
- **Aboard:** a player is aboard a craft, with a seat number, from sitting in it until R5 ends that. A player who is aboard but not connected is **absent**.
- **Universe file:** `<world>/data/spacemod_universe.dat` (R9). Its **previous copy** is `spacemod_universe.dat_old` beside it (R8).
- **Old clock file:** `<world>/data/spacemod_clock.dat`, written by earlier builds.
- **Destroyed:** ceased to exist, as R1 allows.

## Requirements

### R1. Records and identity

- Every craft has exactly one record from the moment it is created until it is destroyed. `/spacemod craft spawn` creates one. So does any other way a craft entity with a craft ID unknown to the world enters `spacemod:space`, such as `/summon`. Records exist only for `spacemod:space`: a new craft entity that would enter another dimension does not stay in the world.
- A craft is destroyed only by `/spacemod craft remove` or by `/kill` applied to its craft entity. Its ID is then retired: no saved, copied or summoned entity carrying that ID brings it back.
- Any other disappearance of the craft entity (its chunk unloading, the server stopping, another mod discarding it) leaves the record unchanged.

### R2. The craft entity

- A record has at most one craft entity at any moment. A second entity carrying the same ID does not stay in the world and changes nothing.
- When the chunk containing a record's position is loaded far enough to run entities, the record has its craft entity within 20 server ticks, with the record's ID, position, attitude, orbit, fuel and infinite fuel, and with the connected players aboard it in their seats.
- A craft does not change dimension. An attempt to move a craft entity to another dimension leaves the craft, with the same record, where it was.
- The mod does not load a chunk because of a craft that is not loaded, except to seat a returning player (R5). Spawning loads the chunk it spawns into, as before.
- VEH-02's debug velocity and spin and CTRL-01's pilot controls are not part of the record. A craft entity that has just appeared is still, with the engine off, throttle zero and steering neutral.

### R3. Unloaded craft

- An orbiting craft's state at universe time `t` follows FLY-01 R2 whether or not it is loaded, whether the players aboard are connected or absent, and across any number of saves and restarts. It is bit for bit what `HopCoast.stateAt` gives, with the catalog's gravitational parameter, for the anchor last set by a placement command or committed by a burn.
- In every universe file written after the server has run 20 ticks, `Clock − Time` of each trajectory is at most `HopCoast.HOP_MICROS + 1,000,000` µs, for unloaded craft too, unless `core` cannot compute the next hop.
- A craft with absent players aboard is treated no differently from any other craft: it is listed, it has a state, its craft entity appears when its chunk is loaded, other players can see it and use any of its seats, and it can be placed, cleared and destroyed.

### R4. Saving and restarting

- The universe file holds the clock and every record. It is written whenever Minecraft saves the world, and its clock and records are always from the same moment. After the server process is killed, the world loads with the clock and records of one completed write: never a clock from one and records from another.
- After a normal stop and start the same craft exist, each once, with the same ID, position (same doubles), attitude (each of the craft's axes within 10⁻¹² of its direction before), fuel (same double), infinite fuel, trajectory (same model, body, anchor and accuracy) and players aboard with their seat numbers, and the clock has the value it had when the world was last saved.

### R5. Players

- A player is aboard from the moment they sit, by any way VEH-02 allows, until one of these, and nothing else: the player gets up while connected (sneaking, or anything else that dismounts a connected player while the craft entity stays in the world), is unseated by command, dies, changes dimension, is teleported away, or the craft is destroyed. Moving to another seat or craft moves them. Disconnecting, the server stopping or crashing, and the craft entity disappearing without destroying the craft do not end it. When a craft entity that disappeared returns, the connected players aboard are seated in it again.
- A player is aboard at most one craft in the whole world.
- **An absent player does not block their seat.** It is free to everyone else: it is shown as free and can be taken by clicking or by command, as VEH-02 R3 says. Taking it does not end the absent player's being aboard. Several absent players may have the same seat number.
- An absent player who joins the server again is, within 100 server ticks of joining, brought to their craft, in its dimension, wherever it now is and whether or not it was loaded, with zero velocity, and:
  - seated in their own seat if it is free;
  - otherwise seated in the free seat with the lowest number;
  - if no seat is free, placed standing in the cabin beside their old seat, as when getting up, and no longer aboard.

  From then on getting up behaves as VEH-02 and CTRL-01 describe.
- A player whose craft was destroyed while they were absent joins not seated, at their saved position and dimension, alive, unharmed and with zero velocity.
- A player who was not aboard a craft when they disconnected joins not seated, as vanilla places them.

### R6. Commands

Permission and refusal rules are VEH-02's: permission level 2 or the server console, and a refused command changes nothing and says why. `<craft>` is any prefix of a craft ID that matches exactly one record, loaded or not.

| Command | Behaviour |
| --- | --- |
| `/spacemod craft list` | One line for every record. Each line begins with the first 8 characters of the ID. The line of a craft that is not loaded contains the word `unloaded`, and no other line does. |
| `/spacemod craft record <craft>` | New. Prints the record (below). Changes nothing and loads no chunk. |
| `/spacemod craft remove <craft>`, `orbit <craft> ...`, `set <craft> ...` | Work the same on a craft that is not loaded as on one that is, and load no chunk. |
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
| `infinite_fuel` | `true` or `false` |
| `seat0` to `seat3` | the UUID of the connected player aboard in that seat, or `free` |
| `absent` | `<UUID>:<seat>` for each absent player aboard, separated by single spaces, or `none` |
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
- A craft of an earlier build whose orbit time R10 replaces starts with "accuracy lost" true.

### R8. Damaged saved data

The universe file is protected as Minecraft protects `level.dat`.

- Each time the universe file is written over, the file it replaces is kept as the previous copy.
- If the universe file is missing or not a valid universe file (R9) and the previous copy is valid, the world loads from the previous copy: its clock and its records together. The server logs a warning naming both files and the clock value restored. An invalid universe file's bytes are kept beside it under a name beginning `spacemod_universe.dat_corrupted_`.
- If at least one of the two exists and neither is valid, the server does not run: it logs an error naming the files, runs no game tick, and leaves both byte for byte as they were. A single-player world in this state does not open.
- A universe file whose `Format` is an int greater than `1` was written by a later build: the server does not run and changes neither file, whatever the previous copy holds.
- With neither a universe file nor a previous copy, an old clock file that exists but does not hold a readable clock value from 0 to 2^53 stops the server in the same way.

The mod never skips, repairs or drops an unreadable record and carries on, and never replaces an unreadable clock with zero.

A world with none of the three files starts with a clock of zero and no records.

### R9. The universe file

The universe file is a gzip-compressed NBT file in Minecraft's saved-data layout: a root compound with the game's `DataVersion` and a compound `data`. `data` holds:

| Key | Type | Meaning |
| --- | --- | --- |
| `Format` | int | `1` |
| `Clock` | long | universe time, µs, from 0 to 2^53 |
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
| `InfiniteFuel` | byte, optional | 0 or 1; absent means off |
| `Aboard` | list of compounds | one per player aboard, connected or absent: `Player` (UUID) and `Seat` (int, 0 to 3) |
| `Trajectory` | compound, absent if not orbiting | below |

A trajectory holds `Version` (int, `1`: the version of this trajectory record), `Model` (string, `spacemod:kepler-coast`), `Body` (string, a catalog body ID), `Time` (long, µs, from 0 to `Clock` + 50,000), `X`, `Y`, `Z`, `VX`, `VY`, `VZ` (finite doubles, m and m/s) and `AccuracyLost` (byte, 0 or 1).

UUIDs are written as Minecraft writes them in NBT (an int array of four). A file is valid when it is readable, has every key above that is not marked absent or optional, has each key above that is present with that type and in that range, names only the values listed for `Format`, `Representation`, `Dimension`, `Version`, `Model` and `Body`, has no craft ID twice or both in `Craft` and in `Retired`, and names no player more than once in all the `Aboard` lists together. Keys not listed here are ignored and need not be kept.

The clock does not advance beyond 2^53 (9,007,199,254,740,992 µs, about 285 years).

### R10. Worlds saved by earlier builds

- With no universe file, no previous copy and an old clock file holding a readable value from 0 to 2^53, the clock continues from its value. Once the universe file has been written, the old clock file is renamed to `spacemod_clock.dat.migrated`.
- A craft saved by an earlier build in a `spacemod:space` chunk gets its record when that chunk first loads, with the same ID, position, attitude, fuel (by CTRL-01's rules for a missing or unreadable value), infinite fuel (from its `CraftInfiniteFuel`) and orbit, "accuracy lost" false and nobody aboard, except as the next item says. Until then it is not listed.
- A craft of an earlier build whose orbit time is negative gets no trajectory, as for an unreadable orbit. One whose orbit time is later than the clock + 50,000 keeps its orbit's position and velocity, with the time set to the clock and "accuracy lost" true.
- That craft is not lost or duplicated if the server process is killed at any later moment.

### R11. Boundaries

- No third-party gameplay mod is needed. A dedicated server starts and runs without client classes.
- Requirements of the contract documents not changed here still hold, including the clock's advance and freeze rules, CTRL-01's "never continue a burn from a save" and FLY-01's sky.
- No new public Java API is part of this contract: the behaviour is observed through commands, the universe file and the game.

## Acceptance criteria

The level is V1: a passing final report from an independent suite, authored from this contract. The suite covers at least:

1. **Restart (R3, R4):** a world with several craft (orbiting about each body, not orbiting, different fuel, attitudes, infinite fuel on and off, players aboard) across a real stop and start of a server, compared field by field, with states checked against `HopCoast` for times before, at and after hop boundaries.
2. **Killed process (R4):** clock and records after a kill are those of one completed save.
3. **Unload and reload (R1, R2, R3, R6):** repeated chunk unloading and loading, commands on unloaded craft, copied or summoned entities with a known or retired ID, a discarded entity, an attempted dimension change, and a count of craft entities and records after each.
4. **Disconnect and reconnect (R5):** return to a loaded craft and to an unloaded one; another player taking the absent player's seat, with other seats free and with none; destruction while absent; and every way of ceasing to be aboard.
5. **Accuracy lost (R7):** set by an unguaranteed hop and by an unguaranteed burn, kept through re-anchoring, burns, unload and restart, and reset by a placement.
6. **Damaged data (R8, R9):** each way a file can be invalid, including `Clock` and `Time` just inside and outside their ranges, with a valid previous copy, with an invalid one and with none, and a later `Format`.
7. **Earlier worlds (R10):** a world written by the build on `main` at approval, then opened by the candidate, including infinite fuel on and orbit times outside R10's limits.

Also on the candidate: `./gradlew build`, `./gradlew :mod:runGameTestServer` (exit 0, no failing test) and `./gradlew :mod:runServer -PsmokeStop` (exit 0) pass. The GameTest server has the `spacemod:space` level, as before.

The candidate's message states the commands run and their results, what was not checked (an agent session cannot open a game window), and the exact commands for the checks below.

Requester checks before accepting, with a dedicated server and two clients (players A and B) in creative with cheats:

1. A spawns a craft in `spacemod:space`, puts it in `earth circular 400`, sits in the pilot seat and B in a passenger seat.
2. The server is stopped and started while both are seated. Both rejoin into the same seats, see the Earth where the orbit puts it, and do not drift. Getting up, neither slides away.
3. A disconnects while in the pilot seat. B stays aboard and the Earth keeps moving. A reconnects and is in the pilot seat, with the engine off. A disconnects again, B moves to the pilot seat, and A reconnects into another seat.
4. Both disconnect; after a minute the console's `/spacemod craft list` shows the craft `unloaded` and `record` shows both as `absent` and a state that has moved. Both rejoin into their seats.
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

- A player whose seat was taken while they were away returns in another seat, or standing if all four are taken.
- One unreadable record makes the whole file invalid. Falling back to the previous copy loses everything since the write before it: up to one autosave interval of clock and craft.
- Seats exist only on the flying craft. What happens to players aboard, connected or absent, when a craft is turned back into blocks belongs to ASSY-02 and DEPLOY-01.
- A craft that an operator had teleported out of `spacemod:space` in an earlier build gets no record and is left as it was.
- A craft saved by an earlier build is unknown until its chunk is loaded once. Accuracy that an earlier build lost cannot be known, so such craft start with "accuracy lost" false.
- A world from an earlier build whose old clock file has been deleted starts at zero: nothing but the craft in unvisited chunks records that the clock had run.
- After a crash, chunks and player data may be newer than the universe file; craft and the clock go back together to the last write.
- Going back to an earlier build loses the craft: it does not read the universe file.

## Supersedes

- `docs/tasks/VEH-02-placeholder-spacecraft.md`: R2, "`<craft>` is any prefix of the ID that matches exactly one loaded craft" and the `list` row "Lists the loaded craft"
- `docs/tasks/VEH-02-placeholder-spacecraft.md`: R7, second bullet (a player who logs in again is not seated)
- `docs/tasks/VEH-02-placeholder-spacecraft.md`: requester checks 8 and 9 (not seated after reconnecting or restarting)
- `docs/tasks/FLY-01-craft-in-orbit.md`: R1, "`<craft>` is a unique ID prefix of a loaded craft"
- `docs/tasks/FLY-01-craft-in-orbit.md`: R4, "The orbit is saved with the craft"
- `docs/tasks/CTRL-02-creative-fuel-commands.md`: R1, "a prefix of a loaded craft's ID"
- `docs/tasks/PLAT-03-astronomical-clock.md`: R4, "The clock advances by exactly `50000` microseconds in each server tick in which game elements run", for a clock that has reached 2^53

## Replaced statements

**VEH-02 R2 and FLY-01 R1:** `<craft>` named a loaded craft, and `list` showed loaded craft. Now R6.

**VEH-02 R7, second bullet:** "A player who logs in again is not seated, and no craft appears, disappears or is duplicated because of it." Now R5; no craft is added, lost or duplicated by it.

**VEH-02 requester checks 8 and 9:** a player who reconnects, or the server restarts, is "not seated". They return aboard (R5). Seats are still free while their players are away, and craft still return stopped.

**FLY-01 R4:** "The orbit is saved with the craft." It is saved in the craft's record (R4, R9). The rest of R4 stands.

**CTRL-02 R1:** `<craft>` in the `set` commands was "a prefix of a loaded craft's ID". Now R6: any record, loaded or not. The rest of R1 stands.

**PLAT-03 R4:** the clock advances by 50,000 µs in every running server tick. It now does not advance beyond 2^53 (R9). The rest of R4 stands.

## Change requests

### CR-1: time ranges in the universe file, and infinite fuel

- Requirement: R4, R6, R8, R9 and R10. (a) Time ranges, PLAT-06 finding 3: `Clock`, a trajectory's `Time` and the old clock value. (b) Infinite fuel from CTRL-02.
- Cause: (a) R9 accepted any `long` as a trajectory `Time` and any non-negative `Clock`. `HopCoast` computes one hop for each 30 days between them and throws `ArithmeticException` when the difference overflows, both as CORE-11 R5.1 specifies, so a damaged value could stall or crash the server and then be written back as an ordinary one. (b) CTRL-02 R4 saves the flag with the craft entity, which this node no longer writes, and CTRL-02 R1 selects only loaded craft. CTRL-02 was accepted after this spec was approved, and this spec named neither.
- Where the cause is: R9 of this spec (PERSIST-01) for (a), where `core` behaves as specified; this spec for (b), where CTRL-02 is `done` and correct on its own.
- Fix at the source: the wording above. For (a), `HopCoast` cannot skip hops, because results must be bit-identical to the hop chain, so no `core` change is proposed and the range is checked where saved data enters. An out-of-range value makes the whole file invalid, as every other bad value does.
- Inherited by: TIME-02 (a warped clock must respect the limit of 2^53); CRAFT-02 and CRAFT-03 (they change the tank that infinite fuel acts on).

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-23 | First version. | Planning. The roadmap leaves open whether an absent player keeps their seat and what to do with unreadable data; this spec proposes a held seat and refusing to run, for the requester to confirm at approval. |
| 2026-12-23 | Before approval: an absent player no longer blocks their seat, and the `release` command is dropped (R5, R6); damaged data falls back to a previous copy as Minecraft does for `level.dat` (R8). | Requester's answers on the first draft. |
| 2026-12-23 | CR-1: `Clock` from 0 to 2^53, at which the clock stops; trajectory `Time` from 0 to `Clock` + 50,000; earlier craft with other orbit times; infinite fuel kept in the record, set on unloaded craft and printed by `record` (R2, R4, R6 to R10, contract documents, Supersedes). | PLAT-06 findings 1 and 3, and CTRL-02 accepted after approval. The requester approved the wording in the implementer session. |
