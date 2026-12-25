# Taking a built structure out of the world as a craft and putting it back

Report of roadmap node ASSY-01. Requirements: [the task spec](../tasks/ASSY-01-custom-assembly-prototype.md)
(R1 to R12), revision `824249119787d8fc92212c89b58cd11032261855`. Evidence: the prototype in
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

One entity, which carries the block states once, when a client starts to see it, and after that only its
position and attitude, which the client blends over three ticks. Of block entity data it sends only what
signs, banners, heads and pots show, and where in its machine a part of an Immersive Engineering multi-block
is; container contents are never sent (tested). Blocks that the game draws through their
block entity are drawn by the game's own renderers for vanilla blocks: chests, signs, beds, heads, banners,
shulker boxes (upright whichever way they face) and pots. Models are asked for their model data as the game's
chunk builder asks them. Not drawn: liquids, what other mods draw through their block entity renderers, and
whatever a model takes from block entity data that is not sent. ASSY-02 needs, for those, a per-mod decision
about which data may be sent, and a level of the craft's own for renderers that look at their neighbours.

A held craft has no collision: players and other things pass through it, and it cannot be pointed at. No
requirement here asks for it, and no roadmap node names collision between a player and a craft's blocks
(ASSY-02 names collision bounds). The requester noticed its absence; see below.

## The requester's session

2026-12-24, at commit `e5acfef`, on an Apple M5 Pro. All 11 steps ran, with 18 of 18 automatic checks and no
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
- **No collision with the held craft.** The requester asked for it in this node; it is a change of
  requirements, proposed as CR-1 in the ExecPlan. Not built.

The drawing as fixed has not been seen: the implementing agent's sandbox cannot open a game window.

## Measurements

`tools/measure.py` (`results/measurements.md`, commit `d0f629e`): a dedicated server with a 3 GB heap on an
Apple M5 Pro with 24 GB, flat world, simulated players, one block in 50 a chest with all slots full. `quiet`
is one player at view distance 6; `busy` is two players at view distance 10 with a block changed in every
loaded chunk around them just before each operation. Median of five runs after two warm-ups, in ms, with the
slowest of the five in brackets:

| Blocks | World | Assembly | Disassembly | Target | Met |
| --- | --- | --- | --- | --- | --- |
| 2,000 | quiet | 82 (110) | 90 (118) | ≤ 100 | yes at the median; some single runs exceed it |
| 10,000 | quiet | 105 (122) | 89 (136) | none | |
| 50,000 | quiet | 173 (199) | 170 (179) | ≤ 500 | yes |
| 2,000 | busy | 48 (51) | 51 (81) | none | |
| 50,000 | busy | 162 (180) | 166 (184) | none | |

At 2,000 blocks most of the time is waiting for the disk (SAVE, RECORD, STORE), which is why it varies and
why the quiet world, measured first, came out slower than the busy one. At 50,000 the largest steps are
RECORD (about 54 ms), CHECK (19 to 31) and CHANGE (14 to 23). A second run on a machine under heavy other
load (`results/measurements-loaded.md`) still met both targets at the median; its slowest assembly at
2,000 was 98 ms and at 50,000 (busy) 438 ms.

| Blocks | Record on disk | Sent to a client once | Server tick, held / none (median ms, quiet) |
| --- | --- | --- | --- |
| 2,000 | 8 KB | 8 KB | 0.72 / 0.76 |
| 10,000 | 35 KB | 40 KB | 0.60 / 0.64 |
| 50,000 | 167 KB | 200 KB | 0.34 / 0.53 |

A held craft costs no tick time that can be told from noise: nothing of it is ticked. The test chests'
contents are regular and compress well, so a record of varied contents would be larger.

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
- **Size limit:** 50,000 blocks, which assembles and disassembles well inside 500 ms. An operation is a single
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
Also found late, and fixed: a turned Create tank losing fluid; a turned Immersive Engineering multi-block
writing outside itself; a Mekanism tank's latest content lost at an abrupt stop. The last three passed every
comparison of states and contents made at the time of the move.

One more defect lost nothing: the force flag of disassembly was the wrong way round in the command, the
session and the measurement, so "upright" laid a craft down.

No restart case fails, and no R11 comparison fails. No open failure is known besides the laid multi-block above.

Not tested: power loss and a failing disk (only process death and injected write failures); other mods and
versions; a dimension other than the overworld for restarts; real players holding containers through a network;
two players operating at once; chunk unloading during an operation (operations are within one tick);
performance on other machines; the client drawing after the fixes that followed the requester's session, and
of mods' cables and other parts shaped by block entity data that is not sent; multi-blocks other than the
setups' and Create's vault (Mekanism's boiler and turbine, say) broken after a turn; a laid craft's machines at work.

ASSY-02 and DEPLOY-01 may reuse the procedure and its order, `Mover`'s way of taking out and putting back, the
mixins, the census as a test tool and the restart cases. They must rewrite the storage (to go with PERSIST-01's
records), the commands, the choosing interface, the drawing (with VEH-01's), and the per-mod code into
integrations (INT-02 to INT-05). Nothing of the prototype is product code.
