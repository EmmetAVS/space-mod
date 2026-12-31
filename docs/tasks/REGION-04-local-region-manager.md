# REGION-04: Local-region manager

> **Superseded in part by [REGION-05](REGION-05-floating-player-positions.md), in force once that node is `done`:** R4, first bullet, "A floating player's and a thing's state changes by at most 1 cm and 1 cm/s", for a floating player: the state is the one at the player's time (R3), and at a structure's first block REGION-05 R6 applies; R5, first bullet, "A floating player in a region has the state that their Minecraft position and movement correspond to", as far as the time goes: it is the player's time, not the clock (REGION-05 R1); R5, "Keeping pace", "One limit: if server ticks are up to 300 ms late just before a transfer that changes the velocity of the region's origin by at most 1.33 m/s, the player may be up to 0.2 m off"; CR-1, part (b), the offset of a floating player after late server ticks; R7, first bullet, "No craft, player or thing moves in Minecraft because of it by more than 1 mm": it holds for craft and things as REGION-05 R6 states, and for floating players R6 gives 1 cm; R9, `time` in what `region player` prints, for a floating player: the player's time (REGION-05 R1).

Roadmap node: **REGION-04** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V1

Requirements in this document are binding. They tighten the roadmap's "Done when" for REGION-04 and do not loosen it. Where this spec and a contract document differ, this spec governs; the statements it replaces are listed under "Supersedes".

## Contract documents

- `docs/decisions/REGION-03-local-regions.md`: §1 to §7 and §10.
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §3, §5, §6 and §8.
- `docs/tasks/PERSIST-01-persistent-universe-state.md`
- `docs/tasks/FLY-01-craft-in-orbit.md`
- `docs/tasks/VEH-02-placeholder-spacecraft.md`: R2, R3 and R7.
- `docs/tasks/CTRL-01-basic-flight-controls.md`
- `docs/tasks/SPACE-01-initial-space-dimension.md`
- `docs/tasks/SPACE-02-weightlessness.md`
- `docs/decisions/RMAP-5-planetary-missions.md`: §8, the row for REGION-04. §1 and §2 are background.

## Objective

Today an orbiting craft stays at one Minecraft position, so two craft side by side in Minecraft can be on opposite sides of the Earth. After this node, craft that meet in orbit are side by side in Minecraft, at their true distance and speed, and craft that part are not. The moves this needs go unnoticed and change nothing about a craft, its riders, a floating player or a dropped item. Blocks placed in orbit stay in orbit, and others can come to them. A server stopped or killed at any moment, a transfer included, comes back with everything there once.

## Terms

- **Craft**, **record**, **craft entity**, **loaded**, **trajectory**, **aboard**, **absent**, **universe file**: as in PERSIST-01.
- **State:** a position (m) and velocity (m/s) about a central body at a universe time.
- **Region:** a patch of `spacemod:space` standing for a moving patch of real space. It has an **anchor** `A` (a Minecraft position) and an **origin** `O` (a coasting trajectory). A state `(r, v)` corresponds to the Minecraft position `A + M (r − r_O)` and velocity `M (v − v_O)`, both states at the same instant and about the same body (CORE-02 §6).
- **Cell:** the space dimension divided into squares 100,000 blocks wide, one centred on x 0, z 0, at all heights. The centre cell is the **parking area**.
- **Floating player:** a connected player in the space dimension who is not in a craft seat, whether or not they ride something else.
- **Structure:** all the blocks in one region, taken as one object in orbit. Its **box** is the smallest block-aligned box that holds them.
- **At a structure:** within 5 m of the box around the structure's blocks in some one chunk. That covers standing on it, being inside it and holding on to it (a player reaches 4.5 m), and not the empty space between its far parts.
- **Thing:** any entity in the space dimension other than a craft or a player, with whatever rides it.
- **Member:** a craft, floating player, structure or left group (R6) that is in a region.
- **Transfer:** any change of the region, anchor or origin by which a Minecraft position is computed.
- **`v`:** the server's view distance in chunks at the time.

## Requirements

### R1. Where regions exist

- There is a region where a connected player is, if that player is aboard an orbiting craft or floating with a state (R5), and nowhere else. Nothing about a region itself is saved.
- Each region has its own cell, never the parking area, and at most one structure. A region that begins, or is recentred, without a structure is anchored within 1 block of the centre of its cell at y 128. A new one takes a free cell of the ring nearest to the parking area that has one. A cell is free if it has no region, structure or parked craft and no block or entity is found in the chunk of its centre.
- When the last connected player leaves a region, the region ends within 20 ticks. Its cell is then free again, unless a structure is there: a structure keeps its cell.
- A craft, player, structure or left group is in at most one region. An orbiting craft in no region has no craft entity and no Minecraft position.
- A craft that is not orbiting has no region. It stays where it is and behaves as VEH-02 and PERSIST-01 say.
- A player in the space dimension who has no state is in plain Minecraft and is not moved, with one exception in R5. A player teleported in Minecraft to within the merge distance of a craft that is in a region, or of a structure, becomes a member of its region, which begins if the structure had none. A floating player with a state keeps it wherever they move within their cell, and loses it when they leave the cell or the dimension by teleporting.

### R2. Who shares a region

The **gap** between two members is the distance between their centres less both bounding radii, in any direction. A player's radius is 1 m. For a structure or a left group the distance is measured to its box.

    merge distance = max(16 v + 32, 96) m          split distance = merge distance + 128 m

- Two regions merge, and a craft or left group in no region joins one, when some gap between them is at most the merge distance and coasting on from the present states keeps that gap within the merge distance for the next 20 s.
- Members whose gap is at most the split distance are linked; left groups and things link nothing. A region whose members fall into unlinked groups splits, and a group without a connected player and without a structure leaves its region without getting another.
- **Who stays:** the side with the structure; else the one with more connected players; else with more craft; else the older region, or in a split the group with the smallest craft or player ID as text.
- Two regions with structures never merge. A craft or floating player linked to both belongs to the nearer structure, and changes when the other is nearer by 16 m.
- Members about different bodies are compared after conversion to one body (CORE-02 §3).
- Each change happens within 100 ticks of its condition coming true, if the condition lasts and the destination's chunks load in time (R4). A change of `v` takes effect in the same way.

A test should not depend on cases within 1 m of a distance or 1 s of the 20 s.

### R3. Places in a region

- A loaded craft in a region is at the position that its state corresponds to, within 1 mm, at a clock value no more than one tick old. Its attitude does not change because of the region.
- A craft in a region has its craft entity within 20 ticks of the chunk at that position running entities. In all else PERSIST-01 R2 holds.
- **Recentring.** When the mean position of the craft and floating players of a region without a structure is more than 64 blocks horizontally or 32 blocks vertically from its anchor, the origin is replaced by the mean of their states, at most once in the **recentring interval**: 2 s, unless R13's switch sets another. The interval is a value of the region and not a constant of the procedure, so that a later node can shorten it for a craft entering an atmosphere. A region with a structure is never recentred.
- The space dimension has blocks from y −384 to y 639.
- In the space dimension height harms nobody and removes nothing: players, craft and things below or above the blocks' limits stay as they are anywhere else in it.

### R4. Transfers

- **Nothing changes but the place.** A transfer leaves a craft's ID, trajectory and state (bit for bit), attitude, fuel, engine and controls, seats and riders as they were. A floating player's and a thing's state changes by at most 1 cm and 1 cm/s. A thing whose type keeps it on the block grid (in Minecraft a shulker that rides nothing, an item frame, painting or leash knot), with whatever rides it, is an exception when a transfer takes it from one region into another that was already there or that has a structure: a shulker may be moved by up to half a block along each axis, the others by up to a block. A shulker that rides nothing is also given no velocity, so at any transfer its velocity, and that of whatever rides it, changes by as much as that of the region's origin. A boat that a player drives is an exception too: it, with whoever rides it, may go back by what it moved while the driver's packets were under way. A thing whose movement Minecraft itself brakes or steers (one on the ground or in fluid, one of a type on SPACE-02's list of entities to leave alone, the Ender Dragon or the Wither) keeps its velocity no better than Minecraft does. Whoever rides something still rides it.
- **It is not seen.** For the players it moves, no craft, rider, other floating player or thing that they had in view and that stays in view is removed from their client, and nobody loses their seat. This holds for a jump of any length and at view distances 2, 5, 10 and 32.
- **The server thread does not wait for chunks.** A transfer is put off until the chunks where players and entities arrive are loaded and run entities, and is decided anew each tick. Until then everything stays usable where it is.
- With eight craft and eight players in one region at view distance 10, no server tick is longer than 100 ms because of a transfer, on the requester's machine (Apple M5 Pro).
- Transfers also work while the game is frozen.
- **The destination names its dimension.** The transfer procedure takes the destination's dimension as an input, together with the place in it, and uses it for every chunk and entity it handles there. Here that is always `spacemod:space`, the only dimension a craft can be in (PERSIST-01 R1, R2). A destination in another dimension is refused before anything has changed. WORLD-04 adds what a change of dimension needs.

### R5. Floating players

- A floating player in a region has the state that their Minecraft position and movement correspond to. A player who gets up from an orbiting craft is floating in its region.
- **Keeping pace.** Where Minecraft brakes a player's movement (creative and spectator flight, and until SPACE-04 all others), it brakes them to rest relative to the nearest craft whose hull is within 32 m or structure whose box is within 32 m, else relative to the region. A player beside a coasting craft who presses nothing stays within 0.1 m of their place beside it for 60 s, at any speed of the craft in the region up to 50 m/s, however slow, and through any transfer. One limit: if server ticks are up to 300 ms late just before a transfer that changes the velocity of the region's origin by at most 1.33 m/s, the player may be up to 0.2 m off.
- **Leaving and coming back.** The universe file records the place of every floating player who is in a region, and of those who disconnected while in one:
  - inside a craft's hull: their place in that craft;
  - at their region's structure: their place at that structure;
  - otherwise: their state, which coasts on.

  A player who joins again is within 100 ticks at that place, wherever the craft, structure or state has got to, at rest relative to the craft or structure or with the coasted state, and in a region by R1 and R2. If the craft or structure no longer exists, they coast on from their place at the moment it ended. This holds across restarts, and whatever position Minecraft's own player data holds, provided that data has them in the space dimension; if it has not, the record is dropped.
- A player whose orbiting craft is destroyed while they are absent joins floating at the craft's position when it was destroyed, coasted on.
- A player who joins in the space dimension outside the parking area, with no recorded place and not within the merge distance of a structure, is put at the entry point (SPACE-01 R5).
- **Sky.** The sky of a floating player with a state is drawn from their own position, everything else about it as in FLY-01 R5. A seated player's is their craft's. Any other player's is the default. `/spacemodsky report` names the source `craft` with its ID for a seated player and `floating` for a floating one.

### R6. Things

- **Where they are saved.** Everything that is a thing in `spacemod:space`, in a region or not, is saved in the universe file and in no chunk file. The one exception is a vehicle that Minecraft saves with the player riding it.
- A thing in a region without a structure, or in a region with one but not at it, moves in a transfer with the nearest craft or floating player.
- **Things left behind.** When a thing's surroundings unload, it becomes part of a **left group**: a trajectory of its own, or a place in a craft or at a structure by the same rule as for a player (R5), with the things in it at fixed places relative to each other. In the parking area, and in a cell without a region, its place is its Minecraft position. A thing left within 64 m of an existing group and moving at no more than 1 m/s relative to it may join that group. While left, a thing keeps its place in the group; when it is in the world again it has the velocity relative to the group that it had when it was left. A shulker that rides nothing, with whatever rides it, is an exception for the reason in R4: when it is in the world again it may be up to half a block from its place along each axis, and its velocity is that of its region's origin. So is any other thing whose type keeps it on the block grid: when it is in the world again it may be up to a block from its place along each axis.
- A left group with a trajectory or beside a craft or structure joins a region by R2; one at a Minecraft position never does. A thing in a left group is in the world again, as it was, within 20 ticks of the entities of its chunk being loaded.
- Whatever a thing holds or carries is kept as Minecraft keeps it when a chunk unloads and loads.
- **Exactly once.** While a thing is in the space dimension, no transfer, unloading, reloading, stop or kill loses or doubles it. After a kill, a thing that was in the world from the last completed write of the universe file until the kill exists exactly once.
- A thing whose entity type no longer exists stays in the universe file.
- A thing that an earlier build saved in a chunk of the space dimension is taken into the universe file when that chunk loads. It then exists exactly once too, whenever the server is killed.

### R7. Structures

- The first block that appears in a region without a structure, by whatever means, starts a structure in the same tick. The structure gets a new random UUID. The centre of the block becomes the region's anchor, and the origin becomes the state of that point, with the velocity of the nearest craft whose hull is within 32 m, else that of the region's origin. From then on it is on an orbit of its own and nothing ties it to that craft. No craft, player or thing moves in Minecraft because of it by more than 1 mm.
- From then on the structure's trajectory is the region's origin and coasts like a craft's (PERSIST-01 R3), whether or not anyone is there. Its blocks are never moved.
- Every block placed in the structure's cell while the region is there belongs to it, and the box follows within 20 ticks as blocks come and go.
- When the last block goes, the structure ends. The region goes on without one while a connected player is in it, and nothing in it is lost.
- A player or craft that comes to a structure by R2 is moved into its region; the blocks and those already there are not moved.
- A block that is in a chunk file belongs to a structure in the universe file, whenever the server is killed. After a kill the box is right again, at the latest, for each chunk once it has been loaded.
- Blocks in the parking area, or in a cell without a region, are plain Minecraft and no structure.

### R8. Commands that change orbits and seats

- `/spacemod craft orbit <craft> <body> ...` moves the craft into a region if a connected player is aboard or is taken along. The floating players within 128 blocks of the craft's centre are taken along, at the same offset and at rest relative to it. A craft with nobody goes into the record only.
- `/spacemod craft orbit <craft> clear` puts the craft, its riders and the same floating players in the parking area, with the craft's centre at y 64, its hull at least 16 m from every other parked craft and the entry point, and no block inside its hull.
- Both take effect in the record at once and in Minecraft within 100 ticks. Attitude and a running spin are kept.
- `/spacemod craft spawn` inside a region gives the new craft the state of the place where it appears, at rest relative to the region.
- `/spacemod craft seat <player> <craft> <seat>` also works for an orbiting craft that is not loaded: the player is aboard at once and seated within 100 ticks, as a returning player is.
- `/tp` and the like do not move an orbiting craft or a structure.

### R9. Commands that report

Permission and refusal rules are PERSIST-01's. These commands change nothing and load no chunk. Numbers and lines are printed as `/spacemod craft record` prints them; several IDs are separated by single spaces and `none` stands for an empty list.

`/spacemod craft record` changes: `position` is the position its state corresponds to in its region at `time`, or `none` for an orbiting craft in no region. A line `region` follows it, with the region's ID or `none`.

| Command | Prints |
| --- | --- |
| `/spacemod region list` | One line for each region, beginning with the first 8 characters of its ID |
| `/spacemod region record <region>` | `id`; `anchor` (x, y, z); `time`; `body`; `origin` (six numbers, at `time`); `merge_distance`; `split_distance`; `craft` (IDs); `players` (IDs of connected players aboard or floating); `structure` (ID or `none`) |
| `/spacemod region player <player>` | For a connected player: `player` (ID); `region` (ID or `none`); `time`; `position`; `body` and `state` (six numbers, at `time`) if they have a state |
| `/spacemod structure list` | One line for each structure, loaded or not, beginning with the first 8 characters of its ID |
| `/spacemod structure record <structure>` | `id`; `region` (ID or `none`); `anchor`; `box` (least x, y, z and greatest x, y, z of its blocks); `time`; `trajectory`, `body`, `anchor_time`, `anchor_state`, `accuracy_lost`, `state`, `state_guaranteed` as for a craft |

`<region>` and `<structure>` are prefixes that match exactly one ID.

### R10. The universe file, `Format` 2

PERSIST-01 R4, R8 and R9 hold with these changes. `Format` is `2`. A valid file with `Format` `1` is read as before, with the lists below empty and the `Position` of each orbiting craft ignored; the next write is `Format` 2. A `Format` greater than `2` was written by a later build. The file may also be written at other times than Minecraft's saves, and is always from one moment.

**Where a craft is.** A craft's record says one of two things, and never both:

- it is in a dimension: `Dimension` (string) and `Position` (list of 3 finite doubles), both present, and no `Trajectory`;
- it is in space, on an orbit: `Trajectory`, and neither `Dimension` nor `Position`.

This node writes no `Dimension` but `spacemod:space`, for craft in the parking area. In a `Format` 2 file, a `Dimension` that is a well-formed dimension ID (`namespace:path`) other than `spacemod:space` was written by a later build, and is treated as a later `Format` is: the server does not run and changes neither file, whatever the previous copy holds. A later node can thus let craft be in more dimensions without a new `Format`. Any other value is invalid. In a `Format` 1 file PERSIST-01's rules for `Dimension` stay.

`data` also holds:

| Key | Type | Meaning |
| --- | --- | --- |
| `Structures` | list of compounds | `Id` (UUID), `Trajectory` (compound), `Anchor` (list of 3 doubles), `Blocks` |
| `Players` | list of compounds | `Player` (UUID) and a place |
| `Left` | list of compounds | a place without `Offset`, and `Things` |
| `Taken` | list of UUIDs | things that were taken over from a chunk file which may still hold a copy. A copy loaded from a chunk does not stay in the world; nor does one of a thing in `Left` |

- A **place** is exactly one of: `Trajectory` (compound); `With` (UUID of a craft or structure in the file) and `Offset` (list of 3 doubles); or, in `Left` only, `Position` (list of 3 doubles), a Minecraft position in the space dimension. An offset is in the craft's own axes from its centre, or in Minecraft's axes from the structure's anchor.
- `Blocks` is a list of at least one compound with `Min` and `Max` (int arrays of 3), each the box of the blocks in one chunk, with no chunk twice.
- `Things` is a list of at least one compound with `Offset` (list of 3 doubles, from the point of the place, in the axes above, or Minecraft's axes for a trajectory or position) and `Entity` (compound, as Minecraft saves the entity, with a string `id`; its velocity is relative to the place, in Minecraft's axes, and its position is not used).
- `Trajectory` is as in PERSIST-01 R9.

Besides PERSIST-01's conditions, a file is invalid if a craft's record has another combination of `Dimension`, `Position` and `Trajectory` than the two above; if a structure has the ID of another structure or of a craft, retired or not; if two structures' anchors are in one cell, or one is in the parking area; if `Min` exceeds `Max` or a box is not within one chunk; if a player is in `Players` twice or also aboard a craft; if a place is not of exactly one kind; or if a number is not finite. What `Entity` holds besides `id` is not checked.

### R11. Stops and kills

- After a stop, or a kill at any moment, the next start gives the craft, structures, players' places and left things of one completed write of the universe file, with R6 and R7 for things and blocks. Which craft share a region follows from their states as players return; it is not restored from anything else.
- No recovery step is needed or offered: a transfer cut off at any point leaves nothing to finish.

### R12. What has no state

When `core` cannot compute a state:

- a craft has no region, craft entity or Minecraft position. Its record stays, and `orbit` can place it again. Connected players aboard it are put at the entry point, alive, unharmed, at rest and no longer aboard; so are absent ones when they join;
- a floating player is put at the entry point in the same way, whether connected or returning;
- a structure and a left group stay in the universe file and their blocks in the chunk files. The members of a structure's region that have a state get another region by R1.

Nothing is deleted for lack of a state. A path that passes through a body has a state, and passing through does nothing here, for connected and absent players alike.

### R13. Boundaries and test switches

- No third-party gameplay mod is needed. `core` is not changed. A dedicated server starts and runs without client classes.
- No mod code keeps chunks loaded except those a transfer or a returning player is waiting for, and for at most 200 ticks after they are used.
- Requirements of the contract documents not changed here still hold.
- Three Java system properties, off by default, exist for tests of the server:
  - `spacemod.region.haltAt=<kind>:<step>` ends the process at once, saving nothing, at the first time a transfer of that kind reaches that step. Kinds: `merge`, `split`, `join`, `leave`, `recentre`, `return`, `command`, and `anchor` for the start and `end` for the end of a structure. Steps: `asked` (chunks asked for; only where chunks are needed), `moving` (some but not all of the work done, where there is more than one thing to do), `done` (all done, in the same tick).
  - `spacemod.region.holdChunks=<ticks>` treats every destination as not loaded until that many ticks after it was asked for.
  - `spacemod.region.recentreTicks=<ticks>`, a whole number from 1 up, replaces the 2 s (40 ticks) of R3 as every region's recentring interval.

## Acceptance criteria

The level is V1: a passing final report from an independent suite, authored from this contract, on a real dedicated server where a restart is involved. It covers at least:

1. **Preservation (R3, R4):** merge, split, join, leave and recentring, with riders, a floating player, an item and a mob with a rider; states bit for bit for craft and within tolerance for the rest; positions recomputed independently from `craft record` and `region record`; no removal packets to moved players, at view distances 2, 5, 10 and 32.
2. **The rule (R1, R2):** merging and splitting distances at several view distances, the 20 s, who stays, constant-distance pairs, different bodies, the end of a region and the reuse of its cell, no region and no loaded chunk without a player.
3. **Kills (R6, R7, R11):** at every kind and step of R13, with contents and blocks, and at other moments between saves; everything exactly once afterwards.
4. **Players (R5):** disconnecting and restarting in a craft's hull, at a structure (inside its box, and just inside and outside the 5 m) and in the open; the companion moved, destroyed or ended meanwhile.
5. **Structures (R7):** first and last block by command, visitors, two structures near each other, the box, a week without anyone.
6. **Waiting (R4, R13):** `holdChunks` with players moving, sitting and disconnecting meanwhile.
7. **The file (R10):** each new way to be invalid; a craft in the parking area and one in orbit, each saved in its own way; a `Dimension` of a later build, with a valid previous copy; a `Format` 1 world written by the build on `main` at approval, with items and a mob with a rider saved in its chunks, killed before, between and after the first writes.
8. **No state (R12)** and height (R3).
9. **Recentring interval (R3, R13):** under steady thrust, recentrings are never closer than the interval, at the default and at a shorter and a longer one.

That the transfer procedure takes the destination's dimension and refuses another one (R4) cannot be reached from outside. A development test and the requester's or verifier's reading of the candidate are the evidence for it.

Also on the candidate: `./gradlew build`, `./gradlew :mod:runGameTestServer` (exit 0, no failing test) and `./gradlew :mod:runServer -PsmokeStop` (exit 0) pass. Keeping pace and the sky are computed on the client: development tests of their arithmetic, and the checks below, are the evidence for them.

The candidate's message states the commands run and their results, what was not checked (an agent session cannot open a game window), and the exact commands for the checks below.

Requester checks before accepting, with a dedicated server and two clients (A and B) in creative with cheats:

1. A and B each sit in a craft in the same orbit, 150 m apart and closing at 2 m/s (exact commands in the candidate's message). They see each other approach smoothly to a stop and can board each other's craft. Neither notices the moment they come to share a region.
2. A flies away under power for a minute with B watching from a seat, and comes back. No flash, no lost craft, no jump in either view, the pilot's included.
3. A gets up beside the moving craft and presses nothing for a minute: they stay beside it, and the Earth stays where it was.
4. A throws an item to B while floating; both see it fly straight, also when a jump happens meanwhile.
5. A places a block by command beside their craft, builds on it and disconnects while standing on it. The server is killed and started. A rejoins on it. B flies there and can walk on it.
6. Frame rate and memory at render distances 12 and 32 in the space dimension, compared with the build on `main`, are acceptable.

## Out of scope

- Drawing craft in other regions, or craft in the same region from their states (REND-06); drawing structures from afar and storing the picture of their blocks (REND-13, DEPLOY-01).
- Contacts and collisions between craft, structures and bodies (IMPACT-01), including craft passing through blocks.
- Deploying a craft into blocks, a hand-held way to place a first block, machinery and whether a deployed station works (DEPLOY-01, DEPLOY-02); docking and joining structures (ORB-03).
- Craft in any dimension but `spacemod:space`, crossing between dimensions, surfaces, landing, atmosphere and drag, and choosing a shorter recentring interval for an entry (WORLD-04, WORLD-05, CRAFT-05). What a craft flying in a surface dimension needs saved besides its place, such as its velocity, is theirs to add.
- Predicting encounters and preparing regions ahead (TIME-03); movement of unsuited and suited players (SPACE-04, SPACE-03); keeping a dead player's body (SPACE-05).
- Origins that are not coasts, turning axes, a limit on members.

## Known limitations accepted by this spec

- A player or thing left in the open, 6 m from a station included, drifts away from what was near: from a craft or station 10 m above them, by about 150 m in an hour and 3 km in a day. That is their real motion. While a player is in a region with a structure, someone keeping pace with it does not show this drift, because the region is moved as one. A seat, a craft's cabin or a structure keeps them. An operator can bring a player back with `craft seat`.
- Nobody can touch two structures of different regions at once, and two visitors between them may belong to different ones.
- Until REND-06, other craft in the region are drawn by blending server positions, which is smooth only at low relative speed, and craft in other regions are not drawn.
- A structure's far end beyond the loaded chunks is not seen.
- After a kill, chunks and player data may be newer than the universe file, as PERSIST-01 accepts: an item picked up or dropped since the last write may exist twice or not at all, as in any Minecraft world, and a structure whose last blocks were just removed may be back with them.
- Tools that read entities from the chunk files of the space dimension no longer find any there. All things in the dimension are in one file and in memory; there is no limit on them, as in Minecraft.
- A thing that is moved to another dimension just before a kill may exist twice or not at all.
- Blocks more than 40,000 blocks from the anchor are allowed but not supported.

## Supersedes

- `docs/tasks/FLY-01-craft-in-orbit.md`: R1, "Placing a craft in orbit does not move or turn it in Minecraft, does not disturb its riders", as far as moving goes, and that clearing an orbit does not move the craft
- `docs/tasks/FLY-01-craft-in-orbit.md`: R2, last bullet, that a craft without a computable state stays in the world
- `docs/tasks/FLY-01-craft-in-orbit.md`: R3, that each orbiting craft has its own flight region with its own state as the origin, and that it does not move in Minecraft; what R3 says of `move`, `spin`, `stop` and the axes stays
- `docs/tasks/FLY-01-craft-in-orbit.md`: R4, "Minecraft position" among what an orbiting craft has again after a reload
- `docs/tasks/FLY-01-craft-in-orbit.md`: R5, the associated craft and items 2 and 3 of the sky's source; R6, the sources that `report` names; the automated check and requester checks 6, 7 and 9 that rest on these or on R3
- `docs/tasks/CTRL-01-basic-flight-controls.md`: Attitude, "The Minecraft centre stays fixed", and the game test of it, as far as a craft's motion in its region goes; turning alone still does not move the centre
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R2, second bullet, and R3, third bullet, "its craft entity appears when its chunk is loaded", for orbiting craft (the position is the one in its region)
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R2, fourth bullet, and R6, "load no chunk" for `orbit`, where a transfer or a returning player needs the chunks
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R4, "position (same doubles)", for orbiting craft
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R5, the last two bullets, for a craft that was orbiting and for a player who was floating in a region
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R6, the refusal of `seat` for an orbiting craft that is not loaded, and `position` in `record`
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R8, "greater than `1`", and R9, `Format`, `Dimension` and `Position`
- `docs/tasks/PERSIST-01-persistent-universe-state.md`: R10, second bullet, "position", for a craft that was orbiting
- `docs/tasks/SPACE-01-initial-space-dimension.md`: R4, "No mod code forces, pre-generates or keeps chunks in the space dimension"
- `docs/tasks/SPACE-01-initial-space-dimension.md`: R8, "The mod stores no extra world data for this; vanilla player data is enough"
- `docs/tasks/SPACE-02-weightlessness.md`: R3 and R8, for the change of a thing's Minecraft velocity when the origin it is measured from changes, and the known limitation "one that drifts beyond that stops until a player comes near"
- `docs/decisions/REGION-03-local-regions.md`: §1, that a region exists while it has contents, and its two kinds of region
- `docs/decisions/REGION-03-local-regions.md`: §3, "Contents are the exception" (contents are saved in the universe file instead of being moved between chunk files)
- `docs/decisions/REGION-03-local-regions.md`: §5, that a region with contents is saved and keeps its UUID (a structure has the lasting ID)
- `docs/decisions/REGION-03-local-regions.md`: §6, "Disconnecting, restart" for players inside a craft or beside a structure, "Keeping pace" (how a player is braked) and "Left behind, they stay in their chunk"
- `docs/decisions/REGION-03-local-regions.md`: §7, that a new structure moves with the player who placed its first block

## Change requests

### CR-1: what a transfer does not keep exactly

- Requirement: R4, first bullet, the 1 cm of a floating player's and a thing's state; R5, "Keeping pace", the 0.1 m through any transfer.
- Cause: three limits. (a) Minecraft puts a shulker that rides nothing on the block grid whenever it is moved, and a transfer is seldom a whole number of blocks; report R005 measured 0.38 m. (b) A client whose server ticks came late is less far behind than usual when a transfer moves it, and the difference stays as an offset, in proportion to the change of the origin's velocity: at 1.33 m/s, at most 0.07 m for ticks 200 ms late and about 0.2 m for 300 ms. (c) A vehicle that a player drives is moved by that player's client and has no teleport that the client confirms, so packets sent before the client heard of the transfer are refused. (b) and (c) are stated by candidate C7; the verifier measured neither.
- Where the cause is: (a) Minecraft's `Shulker`, not this mod or an earlier node. (b) Between the client's clock, `mod/src/main/java/spacemod/sky/DisplayClock.java` (FLY-01, `done`), whose steps are shorter when ticks are late, and this node's `Transfer` and `Pace` in `mod/src/main/java/spacemod/region/`. (c) Minecraft's handling of driven vehicles, met by this node's `Transfer`.
- Fix at the source: none proposed. (a) would mean overriding Minecraft's placing of shulkers in the space dimension, also when a chunk or the universe file is loaded; a shulker floating in space comes only from a command or a spawn egg, and nothing is lost. (b) would mean correcting the client for its own lag at a transfer; not tried, and the server's state of the player, which R4 is about, is right. (c) would need the client to confirm each transfer and the server to shift, instead of refuse, the packets sent before; not tried, and the loss is a few hundredths of a metre at the speeds of a merge.
- Inherited by: whatever moves players and things by this procedure later, WORLD-04 among them.

### CR-2: a shulker has no velocity

- Requirement: R4, first bullet, the 1 cm/s of the state of a shulker and of whoever rides it; R6, "While left, a thing keeps its place in the group; when it is in the world again it has the velocity relative to the group that it had when it was left".
- Cause: Minecraft's `Shulker.getDeltaMovement` is always zero and `setDeltaMovement` does nothing, so the velocity of a shulker that rides nothing is always that of its region's origin. In a transfer it changes by as much as that does: 4 to 12 m/s measured at recentrings, with no upper limit. A player who rides it has no velocity of their own either. A left one cannot be given back its velocity relative to the group, and `Shulker.setPos` puts it on the block grid when it is in the world again. CR-1 was written from a measurement of position only (report R005), so it missed the velocity. The rider and the left shulker are from reading the code, not measured.
- Where the cause is: Minecraft's `Shulker`, not this mod or an earlier node.
- Fix at the source: a mixin that keeps a velocity for a shulker in space and lets it off the block grid. Not proposed and not tried: a shulker behaves as part of the block grid, so it moves with its region, and a velocity kept beside it would describe motion it never makes. Reconsider if a later node needs shulkers to float freely. The small velocity of a mob, which Minecraft sets to zero, gets no exception: this node is to keep it (the cause review, item 2).
- Inherited by: whatever moves things by this procedure later, WORLD-04 among them.
- Cause review: docs/decisions/REGION-04-cause-review.md

### CR-3: things that Minecraft fixes to a block

- Requirement: R4, first bullet, the 1 cm of a thing's state, and the 1 cm/s for a thing whose movement Minecraft brakes or steers; R6, "While left, a thing keeps its place in the group".
- Cause: (a) Minecraft's `BlockAttachedEntity.setPos` keeps only the block that a place is in and puts an item frame, painting or leash knot at its spot in that block, as `Shulker.setPos` does with a shulker. Report R006 measured 0.88 m and 0.82 m for two item frames at a recentring. Only a frame made by command with `Fixed:1b` stays in open space; the others are removed within seconds for want of a block, and at a structure a transfer does not move them. Nothing is lost or doubled. A recentring or a split can move everything by a whole number of blocks, which keeps these things in place. A transfer into a region that is already there, or that has a structure, cannot: its anchor is already given. (b) A mob on the ground or in fluid, and one of a type on SPACE-02's list, keep Minecraft's cut-off of velocities below 0.06 m/s. The Wither keeps it too, and its flight, like the Ender Dragon's, changes its velocity by itself. These are from reading, not measured.
- Where the cause is: (a) and (b) are Minecraft's. That (a) happens at recentrings and splits is this node's choice, in `RegionManager`, of the exact centre of the cell as the anchor.
- Fix at the source: proposed for recentrings and splits, by choosing the anchor, which R3 already allows; not tried. Not proposed for other transfers: it would take these things off the block grid, although their place and box are computed from a block and, in open space, they come only from commands. Not proposed for (b): a thing that blocks or fluid slow is slowed anyway, a listed type is to behave as SPACE-02 R10 says, and the two bosses fly by their own rules.
- Inherited by: whatever moves things by this procedure later, WORLD-04 among them.
- Cause review: docs/decisions/REGION-04-cause-review.md

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-26 | CR-3: a thing that Minecraft keeps on the block grid is kept within 1 cm at recentrings and at splits into a region without a structure; the exception, now also for item frames, paintings and leash knots, covers only transfers into a region that was already there or that has a structure. R6 the same for a left one. A velocity that Minecraft itself brakes or steers gets an exception. | Verification report R006, the cause review's extension, and, for slow mobs, candidate C8's stated limitations. |
| 2026-12-25 | CR-2: a shulker's velocity is that of its region's origin, after a transfer and after being left; R6's exception for its place. | The candidate's checks, `docs/decisions/REGION-04-cause-review.md`, and reading for R6. |
| 2026-12-25 | CR-1: exceptions to R4 for a shulker that rides nothing and a boat that a player drives; a limit to R5's keeping pace when server ticks are late. | Verification report R005, and two limits stated by candidate C7. |
| 2026-12-23 | Before approval: only what is at a structure (5 m) keeps its place there, instead of everything within 32 m of its box. | The requester's review: things apart from a structure orbit separately. |
| 2026-12-23 | Before approval: every thing in the space dimension is saved in the universe file, not only those away from structures. | A prototype showed that handing things over between chunk files and the universe file can lose them. |
| 2026-12-23 | Before approval: a craft's record says either a dimension and position or an orbit; transfers take the destination's dimension; the recentring interval is adjustable. | Three criteria that RMAP-5 added to this node's row in the roadmap. |
| 2026-12-23 | First version. | Planning. Departures from REGION-03's record rest on `prototypes/REGION-04/`; the ExecPlan gives the reasons. |
