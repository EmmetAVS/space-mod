# Taking a built structure out of the world as a craft and putting it back

Report of roadmap node ASSY-01. Requirements: [the task spec](../tasks/ASSY-01-custom-assembly-prototype.md)
(R1 to R13), revision `3ebcb06fca3b7c5a03795b7d95860076b8e3e545`. Evidence: the prototype in
`prototypes/ASSY-01/` and its `results/`.

## Answer

Yes, with one procedure: a structure can be assembled, held, unloaded, restarted and disassembled without
duplicating, losing or overwriting anything, for vanilla blocks, for the prototype's standard-interface
machine and for the tested setups of Create, Mekanism, Applied Energistics 2 and Immersive Engineering,
including when the server process ends between any two steps.

It holds under these conditions:

- Blocks are taken out and put back without their own removal and placing behaviour (two mixins in
  `LevelChunk.setBlockState`), as a chunk unloads and loads.
- A craft has its own files, and the chunks an operation changes are written at once, not at the next save.
- What a mod keeps outside its blocks is written with those chunks: the game's saved data, after copying a
  live Mekanism multi-block's content into it.
- Turned blocks need handling for two mods: Create's tanks and vaults, and blocks without a rotation of their
  own (Immersive Engineering's multi-blocks).
- A wire that leaves the structure is cut: its coil drops, and it is not reconnected.
- Laid on its side, some blocks cannot exist and become items (R12); some are not as built after being stood up.
- The machine loses no power. Power loss was not tested.
- Minecraft 1.21.1, NeoForge 21.1.268, and the mod versions below. Nothing is claimed for others.
- Things outside the structure behave as vanilla makes them behave; see "Outside the structure".

**One hazard is outside that answer and is not solved.** An Immersive Engineering multi-block laid on its
side keeps its blocks and contents, but cannot face the way it now lies. Breaking a part of it then puts its
original blocks back beside the structure, over whatever is there (6 blocks outside, in the fermenter's case).
ASSY-02 has to decide this; see the recommendations.

A held craft is also solid to players (R13): they stand and walk on it and in it, are carried when it moves,
and are held back from falling while their game does not yet have it. The requester walked on one in a game
and found it working; their session also showed the server pulling them back while the craft turned. That was
fixed, and in a later run of the walking step in a game the server rejected no movement. See "Walking on a held
craft".

What was not tested is listed at the end.

## The procedure

An operation runs within one server tick on the server thread. A craft's files are each written whole
(temporary file, forced to disk, renamed). Every operation has a random ID, its **stamp**, which is saved
inside each chunk it has changed: one write holds a chunk's blocks and its stamps, so they cannot disagree.

### Assembly

| Step | Does | Written | Why here |
| --- | --- | --- | --- |
| CHECK | Refusals: empty, over 50,000 blocks or 256 along an axis, not fully loaded, unbreakable, part of a two-part or multi-block object. Closes open containers. Captures blocks, block entity data, pending ticks, block events and what a mod keeps outside blocks. Every block entity is loaded once from its captured data. | nothing | Everything that can refuse does so before anything is written. |
| SAVE | Saves all players; writes the structure's chunks and the saved data | players, chunks, saved data | An unstamped chunk on disk is now exactly the state before. Recovery relies on it. |
| RECORD | Writes the contents file, then the state file with `ASSEMBLING`, the stamp and the chunks | craft files | **The commit point.** Without the state file, nothing happened. |
| CHANGE | Takes the blocks out; stamps the chunks | memory | |
| STORE | Writes the chunks and saved data and waits | chunks, saved data | From here the blocks are gone on disk. |
| DROP | Only for cut wires: makes each coil item and writes those entities | entities | Each item carries the stamp and a number, so recovery makes only missing ones. |
| CLOSE | State becomes `HELD`; stamps removed in memory | state file | |

Then the blocks around are told, as when a player removes blocks.

### Disassembly

| Step | Does | Written | Why here |
| --- | --- | --- | --- |
| CHECK | Finishes an assembly that could not write its chunks. Chooses upright or lying, finds the place, refuses if anything is in the way. Trial-loads the block entities as turned. | nothing | |
| SAVE | Writes the chunks to be changed and the saved data | chunks, saved data | As above. |
| RECORD | Writes the placing file (turned contents, plants to clear, items to drop), then the state with `PLACING` | craft files | **The commit point.** The turned contents are recorded, so recovery does not decide the place again. |
| CHANGE | Clears plants, puts the blocks in, then their block entities, ticks, events and the mod's extras; stamps | memory | |
| STORE | Writes the chunks | chunks | |
| DROP | Makes and writes the items (plants' flowers, blocks that cannot lie) | entities | |
| CLOSE | Deletes the state file, then the others | files | Once the state file is gone the rest is only left over. |

### Recovery

At server start, before the first tick, for each craft with a state file:

- `HELD`: the craft is in the list again. Its entity is made from the record when its chunk is there; it is
  never saved in a chunk.
- `ASSEMBLING` or `PLACING`: the operation is completed forwards. In each recorded chunk **without** the stamp
  the change is made again; stamped chunks already have it. Then STORE, DROP and CLOSE as above. A block that
  is not what the record expects is left alone and reported.
- A record that cannot be read is reported, its files are kept, its number is not reused, and nothing else is
  changed. Files without a state file are deleted.

Recovery can itself be interrupted anywhere and run again, since every step of it can be repeated.

A record that cannot be written refuses the operation. A chunk that cannot be written after the commit
point leaves the record open; recovery or the next disassembly finishes it.

## Restart results

`tools/restarts.py` (`results/restarts.md`): **42 of 42 cases pass**, each with real dedicated servers in turn on
one world and a structure across four chunks. They cover both operations halted after every step, with one, two
and three of the four chunks stored; recovery itself halted after its change and after its store; a craft laid
down; a working setup of each of the four mods for both operations; a cut wire's coil; held and just
disassembled craft restarted orderly and abruptly; a player's item moved just before assembly; and water poured
into a Mekanism multi-block tank after the game's last save. In every case the structure is wholly blocks or
wholly a craft, identical and counted equal, and nothing else differs.

The baseline, the same stops with the craft kept only in the game's saved data: of 12, the two that stop before
anything changes are intact. A stop with no chunk written **loses** the structure or the craft. A stop with the
saved data and one to three of four chunks written, the order the game itself writes in, **duplicates** part of
it (assembly) or **loses and duplicates** (disassembly).

Two things the cases show that are not faults: a chunk may keep a finished operation's stamp on disk, which
nothing reads; and a pending tick that had run can come back after a restart, as in any vanilla world, because
running it does not mark the chunk to be saved.

## What was compared, and why the others fail

| Way | Result |
| --- | --- |
| `setBlock(air)` with any flags | Each block's `onRemove` drops its inventory: every item is duplicated against the captured data. |
| Block entities removed first, then `setBlock` | A piston head still destroys its base and drops it. |
| Silent removal (mixin skips `onRemove` and `onPlace`) with `Level.removeBlockEntity` | Neighbouring comparators update, which spreads to blocks that then break: 1,804 items from a vanilla sweep. |
| Placing with `setBlock` flags 2, 3 or 16 | Adds pending ticks and detaches tripwire. |
| Loading data into a block entity already in the world | AE2 changes 2,538 of its states, Immersive Engineering 65, Create 48. |
| Block entity filled first and then added, without `onChunkUnloaded` before removal | 953 Create states differ. |
| **As a chunk unloads and loads** (chosen) | No difference in vanilla or the four mods that a real reload does not also show. |
| Ordinary world save for the craft, nothing written at once | Loses or duplicates the structure after abrupt stops; see the baseline above. |
| Chunks written at once, but not what mods keep beside them | A Mekanism tank loses what it took in since the last save. |

Other projects (Create contraptions, Valkyrien Skies with Eureka, Sable with Create Aeronautics) were read in
`prototypes/ASSY-01/planning/other-mods.md`. None checks for blocks in the way; only Create can put a
structure back on its side.

## Existing mods

Versions, fixed by SHA-256 in `tools/fetch_mods.py`: Create 6.0.10, Mekanism 10.7.20.86, Applied Energistics 2
19.2.20 (with GuideME 21.1.22), Immersive Engineering 12.4.2-194. Each was tested alone and all four together.
**The control** is the same thing unloaded and loaded by the game where it stands.

Block sweeps (up to 200 states of every block, taken out and put back elsewhere): Create 24,129 states,
Mekanism 2,480, AE2 3,882, Immersive Engineering 8,500, all together 39,008; no block left behind, changed or
dropped that the control does not show too.

| Mod | Setup tested | Kept | Went wrong, why, and what was done |
| --- | --- | --- | --- |
| Create | creative motor driving a millstone by a cogwheel; belt carrying iron ingots; fluid tank of 2x3x2 | states, data, contents (32 wheat, ingots, 40,000 mB water); the drive train goes on running | Block entities left behind in the air (a tank's neighbours looked up during removal): cleared after removal. After a turn, a tank lost the fluid it no longer found when a part was broken: handled, see "Upright and lying". |
| Mekanism | energy cube feeding an enrichment chamber by cable; 3x3x3 dynamic tank with water | states, data, contents (energy, 48 raw iron, 20,000 mB water) | The tank's content is in the mod's saved data, not in blocks, and a change since the last tick was not there yet: lost at an abrupt stop. SAVE now copies it and writes the saved data. Cables are tagged `c:relocation_not_supported` but come through; the tag is no reason to refuse. |
| AE2 | powered network: creative energy cell, controller, drive with a storage cell holding 64 diamonds, interface, glass cable, export bus | states, data, contents | Nothing. `ae2:spatial_anchor` (sweep) keeps its chunk loaded by design, so it has no reload control. |
| Immersive Engineering | formed fermenter at work on sugar cane; two connectors on iron blocks joined by a copper wire | states, data, contents, the wire | Wires live in the mod's saved data: read, carried, removed and restored by reflection. A wire that leaves the structure is cut and its coil dropped. Its multi-block parts ignore the game's rotation, so a turned fermenter's parts faced the old way: their facing is now turned directly. |

Nothing is left wrong in the R11 comparisons. Reading a mod's content through its blocks' data alone would
have missed Mekanism's tank entirely: the census of blocks shows no water for it. The tests of that tank ask it
through its valve.

Where a reloaded copy differs from a never-moved one (a tick or so in all four), the moved copy differs in the
same way.

Refused blocks: only **part of a formed multi-block object** (Immersive Engineering's multi-blocks, Mekanism's
bounding blocks such as the digital miner's, Create's large water wheel). This is R2's rule for two-part
blocks, not R11's: the whole object is accepted and was tested (digital miner 18 blocks, large water wheel 9,
fermenter 23). Tanks and other multi-blocks of separate full blocks are not refused; cutting one is the same
as mining part of it. **No block is refused under R11, so there is no failing control to show.**

## Upright and lying

After a quarter turn about the vertical, and four of them in a row, every vanilla state comes back identical.
The four setups put back upright a quarter turn round keep every item and fluid; a part of each multi-block
can be broken with no fluid lost, no more items lost than from a copy that was only moved, and nothing changed
outside the structure. The powered machines go on working (Create's belt is empty by then, having carried its
ingots off its end). Two things made this true and ASSY-02 needs both:

- A Create tank or vault of several blocks has one controller, at the lowest corner, which holds its size and a
  tank's fluid. A turn moves it to another corner. Left there, breaking a part of a 2x3x2 tank holding 80,000 mB
  lost 32,000 mB. The controller's part now passes to the new lowest corner.
- Immersive Engineering's multi-block parts have a facing but do not implement rotation. Left alone, breaking a
  turned fermenter wrote four blocks outside it. Their direction properties are now turned directly.

Laid on its side (placing code, all 26,570 states of blocks that may be assembled, four ways): about 21,500
states are kept, level or turned, about 5,300 to 5,600 drop as their item, and four kinds vanish with no item
because they have none: fire, soul fire, bubble column, piston head. By block: 433 turn exactly, 290 stay
level or take the nearest state, 315 on their one support become items. The full lists are printed by
`LyingTests` (`results/laid-down.txt`).

After lying down and standing up again, 74 blocks are not as built: all stairs, buttons, the lever, the hopper,
the crafter and the grindstone among them. Eleven could not be judged (vines, lichen, cocoa and others that need a
support the test did not give them). The fixture laid down keeps 240 of 249 blocks; the ladder, redstone,
redstone torch, rail, door, tripwire hook, sign and comparator become items.

The four mods' setups laid on their side keep every item and fluid, and no block of them becomes an item:

| Setup | Turn exactly | Take the nearest state they can have |
| --- | --- | --- |
| Mekanism | cable, dynamic tank and valve, enrichment chamber | energy cube |
| Create | creative motor, fluid tank | belt, cogwheel, millstone |
| AE2 | cable with export bus, controller, energy cell, drive, interface | none |
| Immersive Engineering | connectors, fermenter (by its block states only) | none |

Their working is not claimed lying. A Create tank or vault of several blocks has no shape on its side: it is
parted into single blocks that share the fluid, which Create joins into what shapes it can (the 2x3x2 tank
became a 2x2x2 and two columns of two, holding the 80,000 mB between them). A part of such a column then holds
more than the other has room for, as in any tank. Mekanism's tank formed again with its water. The Immersive
Engineering multi-block is the hazard described under "Answer".

Assembled again and stood up, the Mekanism, AE2 and Immersive Engineering setups are as built. The Create
setup differs in 12 states: its parted tank was joined into other shapes, so it stands up with other windows
and divisions.

## Outside the structure

Blocks outside are told as when a player removes the block next to them. In the test: a wall torch, ladder
and rails that had their support in the structure break and drop; water beside it flows into the space; an item
frame breaks and drops the frame and its item; an armour stand, a chest minecart and a pig that stood on it
fall; a player standing on it is not moved by the server and falls as their client would. Entities are not part
of a structure: ASSY-02 has to decide whether an item frame or painting on a hull goes with it.

## The craft as clients see it

One entity, which carries the block states and their collision shapes once, when a client starts to see it,
and after that only its position and attitude, in a message of the prototype's own; the client blends them
over three ticks, except for a craft it rides, which it moves at once. Of block entity data it sends only what
signs, banners, heads and pots show, and where in its machine a part of an Immersive Engineering multi-block
is; container contents are never sent (tested). Blocks that the game draws through their
block entity are drawn by the game's own renderers for vanilla blocks: chests, signs, beds, heads, banners,
shulker boxes (upright whichever way they face) and pots. Models are asked for their model data as the game's
chunk builder asks them. Not drawn: liquids, what other mods draw through their block entity renderers, and
whatever a model takes from block entity data that is not sent. ASSY-02 needs, for those, a per-mod decision
about which data may be sent, and a level of the craft's own for renderers that look at their neighbours.

A held craft is solid to players only. Everything else passes through it, and it cannot be pointed at,
used or broken.

## Walking on a held craft

### How it was built

- **Shapes.** At assembly the server asks each block, where it still stands, for its collision shape, with its
  real neighbours and block entity. The boxes are kept in the craft's record and sent to clients with the
  block states. A client therefore needs no data it is not sent, and both sides hold the same boxes to the
  bit.
- **Attitude.** At one of the 24 right-angle turns the boxes are the blocks' own. At any other attitude the
  space around the craft's centre is cut into cubes of 1/8 block, and a cube is solid if its middle is inside
  a box; the farthest wrongly solid or open point found was 0.098 of a block (R13 allows 1/8). The cubes are
  anchored to the centre, so a craft that moves without turning keeps the same surface.
- **Collision.** One mixin adds the craft's boxes to what the game finds when a player moves
  (`Level.getEntityCollisions`), on both sides. The game's own movement, stepping up, jumping and sneaking
  then work unchanged. A second mixin lets the server's flying check see the craft under a player.
- **Carrying.** When a craft moves, the server moves those aboard at once and remembers by how much. Their
  movement packets, still measured from the old place, have that added until their game says it has moved
  too. A rider's game moves the craft and the player in one step.
- **Turning, and every other change.** A player's movement is worked out against the craft as their game has
  it, a moment behind the server. The game says which message about a craft it has applied; until then the
  server's check of that player's movement leaves that craft out, and on hearing it moves the player out of
  anything they ended up inside. The check counts them as standing on something meanwhile.
- **Waiting.** A player whose game does not yet have the craft under them (at assembly, on joining, after
  being moved far) is held still until it does, and the server keeps the craft's chunk ticking meanwhile.
- **Never inside a block.** After a craft moves, turns or is put back, a player left inside a block is moved
  to the nearest free place, preferring up over down.

No third-party physics library or mod is used.

### Blocks whose shape differs from the world's

| Blocks | In a held craft | Why |
| --- | --- | --- |
| scaffolding, powder snow | a full block | What they are solid for depends on who touches them; R13 lets the craft be solid, not open. |
| bamboo, pointed dripstone | the same shape, up to a quarter block to one side | The game offsets them by their position. The craft offsets them by their place in the craft, as it draws them. |
| a block whose shape cannot be asked (none seen) | a full block, with a warning in the log | |

Every vanilla state, asked by a standing, sneaking, falling and leather-booted player above it, is at least as
solid in a craft as in the world; only the two blocks of the first row are more so. Mods' blocks whose shape
depends on who touches them are covered only for an ordinary entity and one above; no mod block was tried.

### What was seen, without a window

The tests run the server's real movement check against a client that receives the server's bytes, has its own
copy of each craft, moves with the game's physics and answers after 0 to 4 ticks. Its players walk on and in a
level craft, on decks leaning 20 and 45 degrees and on a craft on its side; stand without sliding; are carried
in steps up to 1,600 blocks, walking, jumping and during a flight; are never left inside a block by turns,
moves and putting back; join on a craft; stand on one for longer than the server lets anyone float, with
flying not allowed (a control with nothing under the player is thrown out); and stay on one over a restart.

### Steeper than 45 degrees

A surface is a staircase of cubes, so nothing ever slides: a player stands still at 50, 60, 70 and 80 degrees.
The game steps up onto anything up to 0.6 of a block, so **steep slopes can be walked up**: at 70 degrees the
test's player climbed; at 80 it could not. ASSY-02 has to decide whether that is wanted.

### Where it goes wrong

- The voxel surface at odd attitudes is rough: a walking view bobs slightly on a slope, and a fence or pane
  turned a few degrees is a jagged wall. Its look and feel have not been seen in a game.
- A carried player's own game moves them when the craft's message arrives, the latency later than the server
  did. Between the two, the server adds the difference to their movement; a client that never answers is put
  where the server has it after 100 ticks.
- A player is aboard if craft blocks are within 1.5 blocks under their feet or around them. One who jumps
  higher than that over a moving craft is not carried.
- The game sends an entity only within a player's view distance of its own position, which left a player at the
  end of a long craft with nothing to stand on. A craft is now sent to whoever is near any part of it, and its
  chunk is kept ticking for them. Its drawing, though, is one entity at its centre: past the view distance a
  player may stand on a craft that their game does not draw. ASSY-02 should send a large craft in parts, or by
  other means than an entity.
- A floor that turns into a standing player pushes them out in steps of a quarter block. In the requester's
  words the walking step "all seems to work" and "looks good"; a smooth ride on a turning deck would need
  collision in the craft's own frame (below).
- While a game has not caught up with a craft, the server does not check its player against it: a changed
  client could walk through a craft while it turns or moves, and for up to 100 ticks by never answering.
- Movement the server rejects is still logged and corrected by the game. None was seen since the fix, in the
  tests, the rehearsal or the requester's run of the walking step.
- Other players see a rider move with the usual smoothing, the craft with its own, so the two can part by a
  little while it moves. Not measured.

### What ASSY-02 needs

- To keep these: shapes captured at assembly and sent; exact boxes at right angles; the server moving riders
  first and allowing for their packets; holding a player whose game lacks the craft; freeing a player after
  any change.
- To replace the cubes if the surface at odd attitudes is not good enough: collision in the craft's own frame
  (turning the player's movement into it) gives a smooth surface and climbing that follows the deck, at the
  cost of changing how the game moves an entity, where this prototype only adds boxes.
- To decide: what "down" is aboard a tilted craft, whether steep faces can be climbed, and collision for
  anything but players, pointing and using, and crafts against the world and each other.
- A broad phase for large or many crafts: each lookup asks every craft of the dimension whether it is near.

## The requester's session

Three sessions, all on an Apple M5 Pro; the third ran the last three steps only.

**First, before R13:** 2026-12-24, at commit `e5acfef`. All 11 steps ran, with 18 of 18 automatic checks and no
failure. Seen to be right: the chest's contents after putting back, the furnace still smelting, belts and
wheels running, flowers dropped as items, the refusals, the craft after the restart. Ratings given: assembly
with a chest open 1 (no fault was named), the held craft 4, afterwards 4, after the restart 5; the other steps
were not rated. What was wrong:

- **A machine flickered, "cycling through different orientations"** (screenshots). It was the fermenter: an
  Immersive Engineering multi-block is one model of which each block draws the piece its block entity names,
  and the craft drawing gave the models no model data, so each of its 19 blocks drew the whole machine. Fixed;
  a test on the mod's own method fails without the fix. Only the fermenter is tested.
- **Movement was steppy.** The client moved the craft in jumps of one tick. Fixed (tested without a window).
- **Some blocks might be higher than they should be.** The session built the fermenter and the Mekanism tank
  one block above the deck. They now stand on it; what is put back is compared with what was taken, and
  matched.
- **The fallen tower's chest could not be found.** It was shut inside the hollow tower. There is now a hole
  in the wall that ends up on top of it.
- **No collision with the held craft.** The requester asked for it in this node; CR-1 added it as R13.

**Second, with walking:** 2026-12-24, at commit `94a05db`. All 12 steps ran, with 21 of 21 automatic checks
and no failure. Seen to be right: the chest, the furnace, belts and wheels, the refusals, the fallen tower,
walking on and in the craft, the craft and the player after the restart. Ratings given at the end of a step:
moving 5 (4, then corrected in a note), afterwards 5, the occupied place 5, the fallen craft 5, walking 5;
the other steps were not rated. What was wrong:

- **A block was invisible** ("one block is still like completely invisible"). It was the prototype's own test
  machine, which had no model and did not say it was drawn. Its contents were right throughout. Fixed.
- **The server pulled the player back**, 10 times, each while a craft turned. The requester did not report
  it; the log did. This broke R13. Fixed: see "Turning" above. The tests and the rehearsal had missed it:
  their player stood still while a craft turned, or it turned at once. A test with a delayed client now fails
  without the fix (2 and 6 pull-backs), and so does the rehearsal (11 complaints).
- The log also had 38 "moved too quickly" lines from the session's own teleports, which the game measures
  from where the player was a tick before. The session now tells the game where it put them.

Also said, outside this node: a fallen craft should fall with physics, not be set down a block lower.

**Third, after the fixes:** 2026-12-25, at commit `abb7ac2`, from step 10: walking, the restart and afterwards.
10 of 10 automatic checks, no failure, and no movement rejected while the craft leaned, was turned on its side,
turned back and flew. Walking and afterwards were each rated 5; the note on walking was "looks good". The log
records one fall from the craft, while it leaned 20 degrees; asked, the requester said they had walked off.
Asked about the test machine, they believed they had seen it as a block and that nothing was missing. An
attempt just before this run was closed during the walking step with nothing marked.

The server log of each session has four "POI data mismatch" errors. In the third they come while the session
builds its structure, at the fermenter, whose cauldrons are a point of interest, before that structure had
been assembled.

## Measurements

`tools/measure.py` (`results/measurements.md`, commit `355bea2`): a dedicated server with a 3 GB heap on an
Apple M5 Pro with 24 GB, flat world, simulated players, one block in 50 a chest with all slots full. `quiet`
is one player at view distance 6; `busy` is two players at view distance 10 with a block changed in every
loaded chunk around them just before each operation. The machine was nearly idle: its 5-minute load average was
below 4 when this run began and 2 when the timings ended, on 15 cores. Median of five runs after two warm-ups, in ms, with
the slowest of the five in brackets:

| Blocks | World | Assembly | Disassembly | Target | Met |
| --- | --- | --- | --- | --- | --- |
| 2,000 | quiet | 48 (50) | 48 (56) | ≤ 100 | yes |
| 10,000 | quiet | 75 (80) | 70 (74) | none | |
| 50,000 | quiet | 179 (193) | 167 (168) | ≤ 500 | yes |
| 2,000 | busy | 51 (53) | 50 (65) | none | |
| 50,000 | busy | 179 (197) | 177 (183) | none | |

**An earlier run missed the target.** At commit `9fb3442`, which differs from this one only outside assembly and
disassembly, one run on a busy machine (`results/measurements-loaded.md`) gave 833 and 656 ms in the quiet
world at 50,000 blocks against 500, with 74 and 73 ms at 2,000. Every step was slow alike, and the other runs of
the work, this one included, gave 167 to 221 ms, so other work on the machine is the likely cause; it was not
observed. The target is met with a margin of more than twice on a quiet machine, but not on one busy enough.

At 2,000 blocks most of the time is waiting for the disk (SAVE, RECORD, STORE), which is why it varies. At
50,000 the largest step is RECORD, followed by CHECK and SAVE in assembly and by STORE and CHANGE in disassembly.

| Blocks | Record on disk | Sent to a client once | Server tick, held / none (median ms, quiet) |
| --- | --- | --- | --- |
| 2,000 | 8 KB | 8 KB | 0.57 / 0.53 |
| 10,000 | 35 KB | 40 KB | 0.51 / 0.50 |
| 50,000 | 168 KB | 200 KB | 0.45 / 0.45 |

A held craft costs no tick time that can be told from noise: nothing of it is ticked. The record now holds
the collision shapes too, and clients are sent them. The test chests' contents are regular and compress
well, so a record of varied contents would be larger.

A player walking for 600 ticks (R8's row for R13; median, and 95th percentile in brackets):

| Blocks | Walking | Server tick with the movement, ms | Client's own move, µs |
| --- | --- | --- | --- |
| 2,000 | no craft | 1.12 (1.3) | 7 (33) |
| 2,000 | on a level craft | 1.10 (1.3) | 5 (7) |
| 2,000 | inside it, level | 1.07 (1.3) | 4 (6) |
| 2,000 | on it at 20° | 1.07 (1.3) | 5 (12) |
| 2,000 | inside it at 20° | 1.06 (1.3) | 5 (11) |
| 50,000 | no craft | 1.07 (1.3) | 6 (33) |
| 50,000 | on a level craft | 0.75 (1.1) | 4 (6) |
| 50,000 | inside it, level | 1.05 (1.3) | 4 (6) |
| 50,000 | on it at 20° | 1.08 (1.3) | 5 (11) |
| 50,000 | inside it at 20° | 1.04 (1.2) | 5 (11) |

The craft adds nothing to the server's tick that can be told from the noise, and the client's collision takes
a few microseconds a tick at either size. The walker without a craft was measured first at each size, while the
code was still warming, which is the likely reason for its higher client figures. The client figure is from a
client without a window in the server's process.

## Abrupt stop and things outside

Players and blocks are in different files. An item moved from a player's inventory into a chest of the
structure shortly before assembly is in the craft, but the player's file may still hold it: with players saved
in SAVE (the procedure) it exists once after an abrupt stop, without that it exists twice. Both were run.
The reverse move, out of the structure into an inventory, is covered by the same save. What remains as in
vanilla, at any abrupt stop: whatever changed outside the structure since the last save is lost, whether or
not an operation ran; SAVE writes only players and the structure's chunks, so an item moved between a player
and a container **outside** the structure can be duplicated or lost by the players being saved and that
container not. Preventing it would mean saving every changed chunk at each operation; the cost of a full save
was 40 to 67 ms in an almost empty world and grows with the world.

## Recommendations for ASSY-02

- **Choosing:** every block connected (faces, edges, corners) to a chosen block, within a box the player sets.
  Without the box, a hull on natural ground takes the ground with it (1,398 blocks for a hull of 75), and even
  on a platform it takes the platform (244). Show what is chosen before assembling.
- **Refusals:** those of the CHECK step. Refuse nothing by tag. Keep the multi-block rules in one place per mod.
- **Turning:** every mod that keeps orientation or positions of its own needs a test that breaks a part after a
  turn; comparing states and contents did not find either fault. For a multi-block that cannot lie (Immersive
  Engineering's), either take it apart into its component blocks as it is laid, or refuse to lay a craft that
  holds one. Both change R12's rule, so ASSY-02 has to decide it.
- **Content outside blocks:** ask each mod where it keeps what it holds, and test by asking the block, not by
  reading its data.
- **Size limit:** 50,000 blocks, which assembles and disassembles well inside 500 ms on a machine with
  little else to do (one run on a busy one did not; see Measurements). An operation is a single
  server tick, so even a small one is felt as a hitch of a tick or two.
- **Storage:** keep a craft's contents in a file of its own beside PERSIST-01's craft records, written once at
  assembly, not inside the record that is rewritten as the craft flies; the state file here (phase, stamp,
  chunks, pose) is what the craft record should carry. The stamp must stay in the chunk, and the chunk writes
  must happen at once: PERSIST-01's save-with-the-world is not enough (the baseline).
- **Data with positions or times:** the trial spawner's and vault's world times and the beehive's and end
  gateway's positions mean something else after time or distance. Contents are moved with positions that point
  into the structure; positions that point outside are left.
- **Players:** save players in SAVE (it costs little and prevents duplication).

## Defects, failed cases, not tested, reuse

Defects found and fixed during the work are in the ExecPlan's "Surprises & Discoveries"; the ones that would
have lost or duplicated items were: a two-part block laid on its side becoming two items, a waterlogged block
taking its water with its item, captured campfire data that went on changing, and block entities left behind in the air: a Create tank told of
its unloading looked its neighbours up and so made their block entities anew, which stayed. A later assembly of
a stone block placed there was refused. The session's rehearsal found it; the restart cases and the mod tests
had not looked. Assembly now clears them once all blocks are out, and the mod tests check that none is left.
While building R13, found by the tests and fixed (none lost anything): a player held for a craft sends no
movement, which is when the game decides what to show them, so a craft whose chunk was late was never shown
and they stayed held; and a craft carried far was given a chunk too weakly loaded to keep its entity.

Also found late, and fixed: a turned Create tank losing fluid; a turned Immersive Engineering multi-block
writing outside itself; a Mekanism tank's latest content lost at an abrupt stop. The last three passed every
comparison of states and contents made at the time of the move.

One more defect lost nothing: the force flag of disassembly was the wrong way round in the command, the
session and the measurement, so "upright" laid a craft down.

No restart case fails, and no R11 comparison fails. No open failure is known besides the laid multi-block above.

Not tested: the client's hooks for
riding (`client/Riding.java`), which no automatic test runs; whether points of interest (job sites, beds) are
recorded correctly after blocks are taken out and put back; real latency; mods' blocks as ground;
two players on one craft seen by each other; power loss and a failing disk (only process death and injected write failures); other mods and
versions; a dimension other than the overworld for restarts; real players holding containers through a network;
two players operating at once; chunk unloading during an operation (operations are within one tick);
performance on other machines; the client drawing after the fixes that followed the requester's session, and
of mods' cables and other parts shaped by block entity data that is not sent; multi-blocks other than the
setups' and Create's vault (Mekanism's boiler and turbine, say) broken after a turn; a laid craft's machines at work.

ASSY-02 and DEPLOY-01 may reuse the procedure and its order, `Mover`'s way of taking out and putting back, the
mixins, the census as a test tool and the restart cases. They must rewrite the storage (to go with PERSIST-01's
records), the commands, the choosing interface, the drawing (with VEH-01's), and the per-mod code into
integrations (INT-02 to INT-05). Nothing of the prototype is product code.
