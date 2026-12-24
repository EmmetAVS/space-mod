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
- A wire that leaves the structure is cut: its coil drops, and it is not reconnected.
- Laid on its side, some blocks cannot exist and become items (R12); some are not as built after being stood up.
- The machine loses no power. Power loss was not tested.
- Minecraft 1.21.1, NeoForge 21.1.268, and the mod versions below. Nothing is claimed for others.
- Things outside the structure behave as vanilla makes them behave; see "Outside the structure".

What was not tested is listed at the end.

## The procedure

An operation runs within one server tick on the server thread. A craft's files are each written whole
(temporary file, forced to disk, renamed). Every operation has a random ID, its **stamp**, which is saved
inside each chunk it has changed: one write holds a chunk's blocks and its stamps, so they cannot disagree.

### Assembly

| Step | Does | Written | Why here |
| --- | --- | --- | --- |
| CHECK | Refusals: empty, over 50,000 blocks or 256 along an axis, not fully loaded, unbreakable, part of a two-part or multi-block object. Closes open containers. Captures blocks, block entity data, pending ticks, block events and what a mod keeps outside blocks. Every block entity is loaded once from its captured data. | nothing | Everything that can refuse does so before anything is written. |
| SAVE | Saves all players; writes the structure's chunks | players, chunks | An unstamped chunk on disk is now exactly the state before. Recovery relies on it. |
| RECORD | Writes the contents file, then the state file with `ASSEMBLING`, the stamp and the chunks | craft files | **The commit point.** Without the state file, nothing happened. |
| CHANGE | Takes the blocks out; stamps the chunks | memory | |
| STORE | Writes the chunks and waits | chunks | From here the blocks are gone on disk. |
| DROP | Only for cut wires: makes each coil item and writes those entities | entities | Each item carries the stamp and a number, so recovery makes only missing ones. |
| CLOSE | State becomes `HELD`; stamps removed in memory | state file | |

Then the blocks around are told, as when a player removes blocks.

### Disassembly

| Step | Does | Written | Why here |
| --- | --- | --- | --- |
| CHECK | Finishes an assembly that could not write its chunks. Chooses upright or lying, finds the place, refuses if anything is in the way. Trial-loads the block entities as turned. | nothing | |
| SAVE | Writes the chunks to be changed | chunks | As above. |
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

`tools/restarts.py` (`results/restarts.md`): **40 of 40 cases pass**, each with real dedicated servers in turn on
one world and a structure across four chunks. They cover both operations halted after every step, with one, two
and three of the four chunks stored; recovery itself halted after its change and after its store; a craft laid
down; a working setup of each of the four mods for both operations; a cut wire's coil; held and just
disassembled craft restarted orderly and abruptly; and a player's item moved just before assembly. In every
case the structure is wholly blocks or wholly a craft, identical and counted equal, and nothing else differs.

The baseline, the same stops with the craft kept only in the game's saved data: of 12, the two that stop before
anything changes are intact; an assembly stopped after its change **loses** the structure in every case, as does
a disassembly stopped before chunks are written; a disassembly with one to three chunks written **loses part
and duplicates part** of it.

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

| Mod | Setup tested | Kept | Goes wrong, and why |
| --- | --- | --- | --- |
| Create | water wheels, shaft, press, belt with items, depot, fluid tank of several blocks, redstone link | states, data, contents (32 wheat, 40,000 water, belt items), the drive train goes on running | Nothing. A kinetic network is saved under a block position, which is moved along. Links load others of their frequency, as in normal play. |
| Mekanism | energy cube feeding an enrichment chamber by cable, formed dynamic tank with water, side settings | states, data, contents (energy 987,080, 48 raw iron, 20,000 water) | Nothing. Cables and pipes are tagged `c:relocation_not_supported` but come through; the tag is not a reason to refuse. |
| AE2 | powered network, drive with a cell holding items, spatial anchor in the sweep | states, data, contents (64 diamonds) | Nothing. `ae2:spatial_anchor` keeps its chunk loaded by design, so it cannot be given a reload control. |
| Immersive Engineering | formed fermenter at work, connectors with wires | states, data, contents (64 sugar cane), wires with both ends on the structure | Wires live in the mod's own saved data, not in blocks. The prototype reads them through reflection, carries, removes and restores them. A wire that leaves the structure is cut and its coil dropped. |

Where a reloaded copy differs from a never-moved one (a tick or so in all four), the moved copy differs in the
same way.

Refused blocks: only **part of a formed multi-block object** (Immersive Engineering's multi-blocks, Mekanism's
bounding blocks such as the digital miner's, Create's large water wheel). This is R2's rule for two-part
blocks, not R11's: the whole object is accepted and was tested (digital miner 18 blocks, large water wheel 9,
fermenter 23). Tanks and other multi-blocks of separate full blocks are not refused; cutting one is the same
as mining part of it. **No block is refused under R11, so there is no failing control to show.**

## Upright and lying

After a quarter turn about the vertical, and four of them in a row, every vanilla state comes back identical.

Laid on its side (placing code, all 26,570 states of blocks that may be assembled, four ways): about 21,500
states are kept, level or turned, about 5,300 to 5,600 drop as their item, and four kinds vanish with no item
because they have none: fire, soul fire, bubble column, piston head. By block: 433 turn exactly, 290 stay
level or take the nearest state, 315 on their one support become items. The full lists are printed by
`LyingTests` (`results/laid-down.txt`).

After lying down and standing up again, 74 blocks are not as built: all stairs, buttons, the lever, the hopper,
the crafter and the grindstone among them. Eleven could not be judged (vines, lichen, cocoa and others that need a
support the test did not give them). The fixture laid down keeps 240 of 249 blocks; the ladder, redstone,
redstone torch, rail, door, tripwire hook, sign and comparator become items.

The four mods' setups laid on their side keep every item and fluid. Their machines' working is not claimed
lying: many mod blocks have no sideways form.

## Outside the structure

Blocks outside are told as when a player removes the block next to them. In the test: a wall torch, ladder
and rails that had their support in the structure break and drop; water beside it flows into the space; an item
frame breaks and drops the frame and its item; an armour stand, a chest minecart and a pig that stood on it
fall; a player standing on it is not moved by the server and falls as their client would. Entities are not part
of a structure: ASSY-02 has to decide whether an item frame or painting on a hull goes with it.

## The craft as clients see it

One entity, which carries the block states once, when a client starts to see it, and after that only its
position and attitude. Of block entity data it sends only what signs, banners, heads and pots show, and only
for vanilla blocks; container contents are never sent (tested). Blocks that the game draws through their
block entity are drawn by the game's own renderers for vanilla blocks: chests, signs, beds, heads, banners,
shulker boxes (upright whichever way they face) and pots. Not drawn: liquids, and whatever other mods draw
through their block entities or model data. ASSY-02 needs, for those, a per-mod decision about which data may
be sent, and a level of the craft's own for renderers that look at their neighbours.

No one has looked at it yet: the drawing is exercised by the requester's session and by nothing else.

## Measurements

MEASUREMENTS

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
- **Size limit:** 50,000 blocks, with the figures above; see "Measurements" for what does not meet the targets.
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
taking its water with its item, and captured campfire data that went on changing, and block entities left behind in the air: a Create tank told of
its unloading looked its neighbours up and so made their block entities anew, which stayed. A later assembly of
a stone block placed there was refused. The session's rehearsal found it; the restart cases and the mod tests
had not looked. Assembly now clears them once all blocks are out, and the mod tests check that none is left.

No restart case fails, and no R11 comparison fails.

Not tested: power loss and a failing disk (only process death and injected write failures); other mods and
versions; a dimension other than the overworld for restarts; real players holding containers through a network;
two players operating at once; chunk unloading during an operation (operations are within one tick);
performance on other machines; the client drawing except by the requester.

ASSY-02 and DEPLOY-01 may reuse the procedure and its order, `Mover`'s way of taking out and putting back, the
mixins, the census as a test tool and the restart cases. They must rewrite the storage (to go with PERSIST-01's
records), the commands, the choosing interface, the drawing (with VEH-01's), and the per-mod code into
integrations (INT-02 to INT-05). Nothing of the prototype is product code.
