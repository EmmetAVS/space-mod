# Prototype taking a built structure out of the world as a craft and putting it back, losslessly

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node ASSY-01 (`docs/roadmap.md`), a `research` node at verification level `review`. The binding requirements are in `docs/tasks/ASSY-01-custom-assembly-prototype.md`, cited here as R1 to R13. That file wins over this one. The implementer never edits it; a requirement that proves wrong, ambiguous or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and the work that depends on it stops until the requester decides.

Contract revision: `git log -1 --format=%H main -- docs/tasks/ASSY-01-custom-assembly-prototype.md`. Name it in every candidate message. Candidates C1 and C2 were built on `824249119787d8fc92212c89b58cd11032261855`, which has no R13; C3 and later are built on `3ebcb06fca3b7c5a03795b7d95860076b8e3e545`, which has R13.


## Purpose / Big Picture

Players of this mod will build a spacecraft from ordinary Minecraft blocks, with chests, furnaces and machines from other mods inside, and then fly it. Minecraft cannot move blocks smoothly, so for flight the blocks must leave the world and become one moving object, and must come back as blocks after landing or in orbit. If that goes wrong even rarely, players lose a base's worth of items or learn to duplicate them.

After this work, an operator on a test server can build a structure, type a command, see it turn into a craft, move it, and turn it back into blocks somewhere else, with every chest, furnace and half-pressed button as it was, whether from Minecraft or from Create, Mekanism, Applied Energistics 2 or Immersive Engineering. A craft that has fallen over goes back lying flat on its side. A script can kill the server at each step of either operation, start it again, and show that the structure exists exactly once. The result is a report telling the product feature (roadmap node ASSY-02) which procedure to use and why the obvious ones fail. The code is a prototype and does not ship.


## Progress

- [x] (2026-12-23, planning) Read VEH-01, PERSIST-01 and REGION-02, the game's block, save and tick code; wrote and ran a planning spike; committed it with its results.
- [x] (planning) Task spec and this plan drafted.
- [x] (2026-12-23, planning) Requester's review: existing mods, two ways of putting back, plants, scripted session. Second round of the spike with four real mods and a count of blocks that can lie sideways.
- [x] (2026-12-23, planning) Second review: how other mods do it (`prototypes/ASSY-01/planning/other-mods.md`); chunk loading as the standard, with a first control run; no automatic clearing.
- [x] (2026-12-23) Milestone 1: `Mover`, `Contents`, `Relocate`, `census/Census`; six GameTests pass: 26,570 vanilla states left 0 changed 0 dropped 0, 38 of 44 vanilla block entity types (the other 6 are unbreakable).
- [x] (2026-12-23) Milestone 2: `Choice`, `Checks`, `Operation`, `Around`; refusals leave the world unchanged; open chest with a held stack, a hopper outside and attached entities balance in the census.
- [x] (2026-12-23) `CraftStore`, `Recovery`, `CraftEntity`, `Fit`, `Turn`, `Turning` written ahead of Milestones 4 and 5 (not yet tested there).
- [x] (2026-12-23) Milestone 3: existing mods. Block sweeps against a real reload, the four R11 setups in three copies, Immersive Engineering's wires, and refusal of part of a mod's multi-block object pass, each mod alone and all four together (`tools/mods.py`). The per-mod table goes into the report.
- [x] (2026-12-23) Milestone 4: upright and lying. All vanilla states laid each way by the placing code, every block placed or an item; refusals at boulders report exactly those blocks; plants give way; fixture and mod setups laid down keep their items and fluids. 17 vanilla tests pass.
- [x] (2026-12-23) Milestone 5: the held craft, its files, unload and reload, write failures at every write, and recovery after each step of both operations (assembly, upright and lying disassembly, recovery cut off in its turn, a cut wire). 22 vanilla and 9 Immersive Engineering tests pass. The all-four-together mod run is to be repeated; the prototype README still describes the planning spike.
- [x] (2026-12-23) Milestone 6: restart harness (`restart/Harness`, `tools/restarts.py`): 42 of 42 cases pass with real servers; the baseline loses or duplicates as expected (`results/restarts.md`). 
- [x] (2026-12-23) Milestone 7: drawing (`CraftLook`, `client/`), `/assy01` commands, the session (`session/`, `tools/session.py`, `TEST-SESSION.md`), rehearsed headless with all 11 steps and 18 of 18 checks. The drawing and the panel have not been seen: no window was opened.
- [x] (2026-12-24) Milestone 8: measurements (`results/measurements.md`), report and candidate C1.
- [x] (2026-12-24) The requester's session, at C1. Its findings on drawing, movement and layout fixed for candidate C2; see the report. Collision with a held craft was not in the spec: CR-1, since approved.
- [ ] The fixed drawing seen by the requester (`session.py --step 4`).
- [x] (2026-12-24, planning) CR-1 written into the spec as R13, and Milestone 9 planned. Read the game's movement and movement-check code; nothing built or run.
- [x] (2026-12-24) The requester approved CR-1; `main` has R13 (`3ebcb06`).
- [x] (2026-12-24) Milestone 9: a held craft is solid to players (R13), with GameTests, the session's walking step, the R8 row and the report. The short look in a window was not possible; no person has walked on a craft yet.
- [x] (2026-12-24) Candidate C3. The requester's session with walking is still to come.
- [x] (2026-12-24) The requester's session at C3: an invisible block, and pull-backs while a craft turned (R13). Both fixed.
- [x] (2026-12-25) Candidate C4, with the timings and restart cases rerun on a quiet machine. The two fixes had not been tried in a game window.
- [x] (2026-12-25) The requester ran steps 10 to 12 at C4: 10 of 10 checks, no movement rejected. Recorded in the report; candidate C5, with no change to the code.


## Surprises & Discoveries

All from planning. The full account is `prototypes/ASSY-01/planning/spike-results.md`.

- Observation: removing blocks the ordinary way spills every inventory, and removing the block entities first is still not enough.
  Evidence: with block entities removed first, the fixture still dropped one piston: `PistonHeadBlock.onRemove` destroys its base with drops. The base had been captured too, so that is a duplicate.
- Observation: skipping the blocks' own `onRemove` and `onPlace` keeps every vanilla state.
  Evidence: all 26,682 non-air states of all registered blocks, taken out and put back: none left, none changed, no drops.
- Observation: two innocent-looking calls start block updates that break neighbours. `BlockEntity.setChanged()` tells neighbouring comparators, and NeoForge makes `Level.removeBlockEntity` do so too. Both must be avoided.
  Evidence: 3,607 item entities dropped in the sweep with both, 1,804 with the second only, none with neither.
- Observation: existing mods react to being moved unless it looks to them like a chunk unloading and loading.
  Evidence: with data loaded into block entities already in the world, 2,538 AE2 blocks changed; filled first and then added, none. Create's redstone link updated its neighbours on removal and 956 items dropped; with `onChunkUnloaded` called first, none. Mekanism never differed.
- Observation: 48 of 24,129 Create blocks and one of 8,517 Immersive Engineering blocks come back with different data, and every one of them does so too when the game merely loads its data again where it stands.
  Evidence: `ASSY01 mod create control: reload alone changes 48, of the 48 changed by the move 48 are among them`. The first version of R2 would have refused them for this.
- Observation: Mekanism tags its cables and pipes `c:relocation_not_supported`, and Immersive Engineering its connectors, though R11 requires them to work.
  Evidence: `data/c/tags/block/relocation_not_supported.json` in both jars.
- Observation: no comparable mod checks for blocks in the way, and only Create can put a structure back on its side. A Eureka ship on its side could not be turned back at all.
  Evidence: `prototypes/ASSY-01/planning/other-mods.md`.
- Observation: most vanilla blocks have no sideways form. Of 1,044, 417 turn exactly in every state, 46 cannot face up or down, and 581 have a state whose shape cannot be had sideways.
- Observation: a list saved with the chunk (a NeoForge chunk attachment) always agrees with that chunk's blocks after the process is killed, because both are in one write.
  Evidence: killed with both, one or none of two changed chunks on disk. Each chunk was either changed and stamped or unchanged and unstamped. With one on disk, half of the structure was gone, so a record is needed.
- Observation: writing only the touched chunks and waiting for the disk is cheap: 25 to 41 ms before and 7 to 8 ms after for 50,000 blocks.
- Observation: (implementation) what `saveWithId` returns is not a copy. A campfire hands out its own timer array, so "captured" data kept counting. `Mover.capture` deep-copies.
  Evidence: `differs from one never moved: CookingTimes [I;114,...] expected, [I;74,...] found`, the difference being exactly the 40 ticks of one copy running on.
- Observation: (implementation) a released chunk is not yet unloaded: asked for again it is revived from memory, so a "reload" control must wait for `ChunkEvent.Unload`.
- Observation: (implementation) Create's redstone links load every other link of their frequency, so a second copy of the sweep kept the control's chunks loaded until the moved copy was removed; `ae2:spatial_anchor` keeps its chunk loaded by design and is left out of the control.
- Observation: (implementation) Create saves a kinetic network's ID, which is a block position, and its animated values write a one-time `Force` mark that the next save drops. `Relocate` moves the ID; comparisons ignore the mark.
- Observation: (implementation) block sweeps against a real reload: Create 24,129 states 0 faults, Mekanism 2,480, AE2 3,882, Immersive Engineering 8,500, all four together 39,008, each 0 faults.
- Observation: (implementation) the R11 setups after a move differ in nothing from the reloaded copy, what each block reports holding included; no mod needed handling of its own for block data beyond the Create network ID. A reloaded copy differs from a never-moved one by a tick or so in AE2, Create, Mekanism and Immersive Engineering, so "moved equals reloaded" is the comparison that means something.
- Observation: (implementation) Immersive Engineering's wires were the one thing not in blocks, as expected. Its classes that implement `WireType` are not open to other modules; call through the public abstract class.
- Observation: (implementation) Mekanism keeps a new machine's side settings on the item: placing its blocks with `setBlock` alone gives machines that accept nothing. A test server has no profile cache, so `setPlacedBy` with a stand-in player fails in Mekanism; the setups place with no placer.
- Observation: (implementation) an item's waiting time never runs out for a `FakePlayer`, which silently stopped Create's belt connector at its second click.
- Observation: (implementation) a two-part block laid on its side looked for its other half in the wrong place, so both halves dropped: one door became two items. Halves are now paired as built (`Fit.halves`); a test with strangers beside each half covers it.
- Observation: (implementation) a waterlogged block that drops would take its water; it now leaves the water, as breaking it does. Blocks with no item of their own (kelp stalk, attached stem) drop what picking them gives; fire, bubble columns and piston heads vanish with none.
- Observation: (implementation) laid down, 315 vanilla blocks on their one support become items, 290 stay level and 433 turn exactly; 74 are not as built after lying down and standing up again (stairs, buttons, levers, hoppers and others). Four quarter turns give back every state.
- Observation: (implementation) where a held craft is gets written at each world save, so after an abrupt stop it is where it was at the last one, as an ordinary entity would be.
- Observation: (implementation) comparing states, data and censuses at the time of a move does not find what a turned multi-block does later. Breaking a part did: a Create tank turned a quarter lost 32,000 of 80,000 mB (controller no longer at the lowest corner; `mods/Vessels` hands its part over, and parts the multi-block when it is laid), and an Immersive Engineering fermenter wrote four blocks outside itself (its parts ignore `BlockState.rotate`; `Turning` now turns their properties). Each test was run without its fix and failed.
- Observation: (implementation) a Mekanism multi-block's content is in `mekanism_dynamictank.dat`, not in its blocks, so the census of blocks saw none of it, and the live content reaches that file's map only at the end of a tick the master ticked in. A restart case that fills the tank after the last save lost the 1,000 mB until SAVE copied it (`mods/Caches`) and wrote the saved data.
- Observation: (implementation) an Immersive Engineering multi-block laid on its side cannot face as it lies; breaking a part writes 6 blocks outside the structure. Not solved: every way to solve it changes what R12 says a laid block is. Reported as a hazard with a recommendation.
- Observation: (implementation) the force flag of disassembly means "stand it", and the command, the session's fallen craft and the measurement had it the other way round. The measurement's failure showed it; the session had been logging "lying" for a tower it stood up. Fixed; `CommandTests` types the commands, and the session checks which way the tower came down.
- Observation: (implementation) a block told of its unloading may look a neighbour up after that neighbour's block entity is gone, which makes a new one; with `onRemove` skipped it stays behind in the air. Create's fluid tank does this. Found by the session's rehearsal, when a later assembly was refused; `Mover.remove` now clears a second time once all blocks are air, and `SetupTests` checks that nothing is left.
- Observation: (implementation) a pending tick that has run does not by itself mark its chunk to be saved, so a restart can bring back a tick that had already run. This is the game's way, with or without this mod; the restart harness writes every chunk afresh before its operation so that it compares like with like.
- Observation: (requester's session) a model may be one machine cut into pieces chosen by model data (Immersive Engineering's split models): drawn with no model data, every block draws the whole. A drawing that asks models for quads must ask for their model data first, and a craft must be sent what that needs.
- Observation: (implementation) a finished operation's stamp stays on disk after an abrupt stop if the chunk was not saved again after CLOSE. It is inert, since stamps are random and only read for operations that have a record.
- Observation: (implementation) a connected choice takes the ground or platform a hull stands on (hull of 75 blocks: 1,398 on natural ground, 244 on a platform, 93 docked corner to corner, 75 with a box that starts above the platform).
- Observation: (implementation) the GameTest server runs ticks faster than entities load; a test plot must wait for them, or a count misses dropped items now and then.
- Observation: (implementation) the only saved world times in vanilla block entities are the trial spawner's `cooldown_ends_at` and `next_mob_spawns_at` and the vault's `state_updating_resumes_at`; saved positions are the beehive's `flower_pos`, its bees' positions and the end gateway's `exit_portal`.
- Observation: blocks in a loaded chunk that does not tick stand still. A test that compares progress must force its chunks to tick, or it reports differences that are not there. This misled the spike twice.
- Observation: `prototypes/REGION-02` no longer compiles, because it replaces the product's `CraftEntity.java` with an older copy. This prototype therefore uses no product source.
- Observation: an access transformer of the prototype's own makes the build tool rebuild Minecraft, which fails without network in the planning sandbox. Mixins and mixin invokers need no rebuild.
- Observation: with all four mods in one test server, the sweeps took nearly two minutes and one mod's leftovers fell into the next one's test. One server per mod, side by side, takes about 36 seconds.


- Observation: (planning, CR-1) movement, stepping up, `noCollision` (poses, the sneaking edge) and the server's check of a player's move all take entity shapes from `getEntityCollisions`, which `Level` does not override. The server's flying check does not: `noBlocksAround` looks only at world blocks, so a player standing on a craft high in the air would be disconnected.
  Evidence: read in `neoforge-21.1.268-sources.jar`: `Entity.collide`, `CollisionGetter.noCollision` and `getCollisions`, `ServerGamePacketListenerImpl.handleMovePlayer`. Not run.


- Observation: (implementation, R13) a player who is held for a craft sends no movement packets, and the game asks who can see an entity only when it changes section or a player moves. A craft whose chunk was still on its way was never shown, and the player stayed held.
  Evidence: the carry tests held their player for good; the server's log showed the chunk `pending true` when the entity arrived.
- Observation: (implementation, R13) a region ticket of distance 1 ticks a chunk's blocks only; the entity of a craft carried far was unloaded again from under its rider.
  Evidence: `removed 246 ... entityTicking false` in mid-test. Distance 2 is what entities need.
- Observation: (implementation, R13) an entity is sent only within a player's view distance of its own position. A craft is up to 256 blocks long.
  Evidence: the test `walksOnTheEndOfALongCraft` (the test server's view is two chunks).
- Observation: (implementation, R13) the server's `handleMovePlayer` sets the vertical difference to zero before it decides whether a client floats, so a long free fall counts as floating, also in vanilla.
- Observation: (implementation, R13) standing on the cubes of a tilted craft never slides, and the game's step-up climbs them up to somewhere between 70 and 80 degrees.
  Evidence: the test `steeperSurfaces`.

- Observation: (implementation) R8's timings depend on what else the machine does. One run of the final code gave 833 ms at 50,000 blocks against a target of 500; the next gave 221.
  Evidence: `results/measurements-loaded.md` and `results/measurements.md`.

- Observation: (implementation) The server's movement check refused players moving while a craft turned: it had the craft's new attitude a moment before their client. Neither the tests nor the rehearsal had a player moving during a slow turn.
  Evidence: 10 pull-backs in `server-1.log` of the requester's session of 2026-12-24; `movesWhileTheCraftTurns` failed with 2 and 6 before the fix.
- Observation: (implementation) `BaseEntityBlock` is `RenderShape.INVISIBLE`; the test machine had neither the override nor a model, and no test looks at a screen.
  Evidence: the requester's note "one block is still like completely invisible"; `client.log`: missing model for `assy01:machine`.

## Decision Log

- Decision: write a task spec although `research` nodes may omit it.
  Rationale: "no duplication, loss or overwriting" needs pass criteria: what counts as kept, which interruptions, and what is out of scope.
  Date/Author: 2026-12-23, planner.
- Decision: a standalone mod, `assy01`, that compiles no product source.
  Rationale: the question is about blocks and saving, not orbits. Prototypes that replace product files stop compiling when the product moves on. The report says how the design fits the product's `Universe` and `CraftRecord`.
  Date/Author: 2026-12-23, planner.
- Decision: take out and put back "silently": through `Level.setBlock`, with a mixin in `LevelChunk.setBlockState` that skips `onRemove` and `onPlace` while an operation runs.
  Rationale: the game still does heightmaps, light, points of interest and client updates. The other ways tried drop items. Writing chunk sections directly would have to repeat all of that. Cost: a mod that cleans up only in `onRemove` is not told; `setRemoved` on its block entity and capability invalidation still run. The report must say so.
  Date/Author: 2026-12-23, planner.
- Decision: journalled operations with stamps, always completed forwards after the commit point.
  Rationale: blocks live in region files and the craft in its own file, and no single write covers both. Writing the record first and stamping each chunk makes every half-finished state recognizable and repairable per chunk. The touched chunks are saved just before the record, so an unstamped chunk on disk is exactly the state before the operation, and repeating the change there is exact.
  Date/Author: 2026-12-23, planner.
- Decision: save the touched chunks at once after the change, rather than waiting for the game's next save.
  Rationale: it costs a few milliseconds and closes the operation, so there is never a craft with an unfinished assembly behind it when the next operation starts.
  Date/Author: 2026-12-23, planner.
- Decision: two files per craft. Contents are written once; a small state file is the commit point.
  Rationale: contents never change while held. The product's universe file is rewritten at every world save, and 50,000 blocks with inventories do not belong in it.
  Date/Author: 2026-12-23, planner.
- Decision: grass and similar plants give way; water and everything else do not.
  Rationale: the requester does not want grass to matter. The plants are the game's `minecraft:replaceable` tag without its fluids, fire, `light` and `structure_void`, plus `minecraft:small_flowers` and `minecraft:tall_flowers`. The first group vanishes when a player builds over it; flowers do not, so they drop as items.
  Date/Author: 2026-12-23, requester (grass), planner (the list).
- Decision: take blocks out as a chunk unloads and put them back as a chunk loads. For each block entity call `onChunkUnloaded`, then `LevelChunk.removeBlockEntity`; to restore, fill it with `BlockEntity.loadStatic` before `LevelChunk.addAndRegisterBlockEntity`.
  Rationale: every mod must already survive that without changing the world. It fixed AE2 and Create without naming either.
  Date/Author: 2026-12-23, planner.
- Decision: two ways of putting back, upright and flat on its side, with any other angle forced to one of them.
  Rationale: the requester's choice, for simplicity. "Upright" may face any of the four compass directions, since a craft seldom lands facing as it was built.
  Date/Author: 2026-12-23, requester (the two ways), planner (compass directions).
- Decision: nothing but plants is broken to make room. Blocks in the way are marked, and the player breaks them.
  Rationale: the requester's decision. It also keeps "no overwriting of existing blocks" free of exceptions, and needs no guess about what is terrain and what a player built.
  Date/Author: 2026-12-23, requester.
- Decision: blocks that cannot exist sideways drop as items where they were.
  Rationale: the requester asked for what other mods do. Create, the only one that handles this case, drops them; none uses a container. A fallen craft stays a craft until a player turns it back, so someone is there to pick them up. Dropped items are saved in another file than the blocks, hence the step DROP in "Plan of Work".
  Date/Author: 2026-12-23, requester (follow other mods), planner (which).
- Decision: the game's own unloading and loading of a chunk is the standard for what must be kept, and refusing needs a control that fails too.
  Rationale: the requester's rule. The first control run supports it: assembly changed nothing that a reload does not change. What a reload does not cover is a change of place and direction; saved positions and directions are therefore ours to correct, not a reason to refuse.
  Date/Author: 2026-12-23, requester.
- Decision: do not refuse by the tag `c:relocation_not_supported`; log the tagged blocks of a structure.
  Rationale: the tag warns block movers in general and covers ordinary cables. The report recommends to ASSY-02 how to treat it for mods nobody has tested.
  Date/Author: 2026-12-23, planner.
- Decision: test with Create, Mekanism, Applied Energistics 2 and Immersive Engineering, and keep our own machine for the basic tests.
  Rationale: the requester wants existing mods tested. These four are the machinery mods the roadmap means to integrate with (INT-02 to INT-05), and they cover drive trains, multi-block machines, networks and wires. They are downloaded for tests only, so the build needs no third-party mod.
  Date/Author: 2026-12-23, requester (existing mods), planner (which).

- Decision: (implementation) `Blocks` is called `Mover`, since the game has a `Blocks` of its own; turned or moved contents are a new `Contents` with another origin (`Relocate`), so that placing has one path.
  Rationale: clarity, and the record can hold exactly what will be placed.
  Date/Author: 2026-12-23, implementer.
- Decision: (implementation) block events waiting for the next tick are captured with the pending ticks; no empty block entity is made while blocks are placed; `store` marks light as not yet correct in what it writes.
  Rationale: a piston's order to move would otherwise be lost; a chunk that loads never has an empty block entity first; light is worked out in its own time and an abrupt stop could keep a stale one.
  Date/Author: 2026-12-23, implementer.
- Decision: (implementation) what a mod keeps outside its blocks travels in `Contents.extras`, taken in `Mover.capture`, removed in `remove`, restored in `place`, and written in `store`; every change can be repeated without effect, so recovery repeats it.
  Rationale: one path for operations, recovery and tests; no second journal.
  Date/Author: 2026-12-23, implementer.
- Decision: (implementation) a wire with both ends on the structure goes with it; one that leaves it is cut at assembly and its coil dropped at the end that was on the structure (step DROP now also in assembly), and it is not reconnected.
  Rationale: the spec says an outside connection ends and the item is not lost. It is what breaking the connector does.
  Date/Author: 2026-12-23, implementer.
- Decision: (implementation) of block entity data a client is sent only the keys that signs, banners, heads and pots are drawn from, and only for vanilla blocks; blocks the game draws through their block entity are drawn by stand-in block entities above the world.
  Rationale: an allowlist cannot leak a container, and a modded block entity's update tag may hold its contents.
  Date/Author: 2026-12-23, implementation agent.

- Decision: (implementation) "part of a multi-block object" covers Immersive Engineering's formed multi-blocks, Mekanism's bounding blocks and Create's large water wheel; tanks and the like made of separate blocks are not refused.
  Rationale: what stayed behind of the former would still drop the whole when broken, a duplicate.
  Date/Author: 2026-12-23, implementer.

- Decision: (planning, CR-1) players collide with the craft through the game's own collision, fed with shapes of the craft's blocks near them; where the craft is turned by other than right angles, each shape is filled with world-aligned boxes of 1/8 block.
  Rationale: stepping up, jumping, sneaking, falling and the server's check then work unchanged, and 1/8 keeps within R13's tolerance. The alternative, an own solver for an upright box against turned boxes, is exact but has to redo all of those. It is the fallback if the boxes prove too slow or walking on them too rough.
  Date/Author: 2026-12-24, planner.
- Decision: (planning, CR-1) added to the wording the requester confirmed: the cases of assembling under a player, joining and putting back; the 45° limit for standing and walking; the 1/8 tolerance and the allowance for shapes a client cannot know; and the list of what blocks do that is out of scope.
  Rationale: without them "cannot pass through" and "walk on" have no pass criteria. The requester decides them by approving.
  Date/Author: 2026-12-24, planner.

- Decision: (implementation, R13) a craft's collision shapes are asked of the world's own blocks at capture, with their block entities and neighbours, kept in the contents file and sent to clients with the block states. Only shapes that depend on who touches are replaced by a full block (scaffolding, powder snow); contexts "nobody" and "standing above" are both asked and joined.
  Rationale: the client then needs no block entity data to stand on a cable or a machine part, and both sides cannot differ. This replaces working the shapes out from the states on each side.
  Date/Author: 2026-12-24, implementer.
- Decision: (implementation, R13) at other than right angles the 1/8 boxes are anchored to the craft's centre, not to the world.
  Rationale: a craft that moves then keeps the same surface relative to what stands on it, and the boxes are worked out once per attitude.
  Date/Author: 2026-12-24, implementer.
- Decision: (implementation, R13) carrying: the server moves its player at once and remembers the distance as owed; the client moves its own when it is told and says so; until then the server adds what is owed to each movement packet. A server teleport cancels what is owed.
  Rationale: exact for any distance, walking or in mid-jump, without the game's teleport dropping the player's own movement while a craft flies.
  Date/Author: 2026-12-24, implementer.

- Decision: (implementation, R13) a craft's entity is sent to whoever is within 16 blocks of anywhere the craft may reach, whatever their view distance (`TrackedEntityMixin`), and its chunk is kept ticking while such a player is there.
  Rationale: without it a player at the end of a long craft has nothing under them on their own side, and is held in place.
  Date/Author: 2026-12-24, implementer.
- Decision: (implementation) The client acknowledges each pose it applies (`Carry.Heard`, sent after its movement for that tick); until then the server's movement check leaves that craft out for that player, then frees them.
  Rationale: exact at any latency, as the game's own teleport confirmation is. A fixed grace period would fail beyond its length; a tolerance in the check cannot cover a turning floor. The cost is that a changed client is not checked against a moving craft, which a prototype can accept.
  Date/Author: 2026-12-24, implementer.

## Outcomes & Retrospective

Written at candidate C1, revised at C2. Implemented at the advanced tier. The requester launched the implementation and, after a usage limit stopped it, asked it to continue, and carried out the session at C1. The session found what no test without a window could: the drawing of one mod's multi-block, unsmoothed movement, and two faults of the scripted scene. It found nothing lost or duplicated.

The procedure meets R6 in every case run, and the block handling planned at the spike held up. What the plan did not foresee lay around it: data a mod keeps outside its blocks, and what a turned multi-block does when it is broken later. Comparing states, data and censuses at the time of a move passed all of those; only acting on the result afterwards (pouring in after the last save, breaking a part) found them. ASSY-02 and the integrations should test that way from the start. One hazard is left open, a multi-block laid on its side (see Surprises).


At candidate C3, with R13: collision cost less in code than expected because the game's own movement needed only more boxes; the work was in the places the game gives nothing, and in who is sent what when. A simulated client that receives the real bytes and runs the real movement check found five defects that shape tests passed over. What it cannot show is how walking feels and whether the client hooks in `client/Riding.java` behave in a window: the requester's session is where that is learned.

## Change requests

### CR-1 (approved): a held craft is solid to players

- Requirement: new, R13, with a step added to R9. No approved requirement asks for collision; R7 covers only how a held craft appears and moves.
- Cause: at the session on C1 (2026-12-24) the requester found that a held craft has no collision, and on the same day asked for it in this node as "a pretty foundational part to rocket assembly". Evidence: the note "also no collision in the entity state" at step 6 of `run/session-20261224-173544/session.tsv`; the report's "The requester's session".
- Where the cause is: the spec (this node). `CraftEntity` sets `noPhysics` and has no collision shape; VEH-01 listed collision against a craft's blocks as not built.
- Fix at the source: this is it. It needs collision of players against a rotated set of block shapes (the game's own entity collision knows only boxes aligned with the world), on both the client that moves the player and the server that checks the move. Not a small change; to be planned.
- Inherited by: none. ASSY-02 and DEPLOY-01 would reuse or rebuild it.

The requester approved it on 2026-12-24 (`3ebcb06`): the spec on `main` has R13, with R8, R9, Acceptance and the record under "Change requests". Milestone 9 builds it.

## Context and Orientation

The repository has a Minecraft-free simulation core (`core/`), the product mod (`mod/`) and throwaway prototypes (`prototypes/<node>/`), each a Gradle build of its own. Minecraft is 1.21.1 with NeoForge 21.1.268, a mod loader, on Java 21. Only `prototypes/ASSY-01/`, this plan and the report are touched by this node.

Words used below. A *block state* is a block with its properties (a furnace facing north, lit). A *block entity* is the object holding a block's further data. *NBT* is the game's tagged data format, used for all saving. A *chunk* is a 16 × 16 column of blocks, saved as one record in a *region file*. A *chunk attachment* is extra data NeoForge saves inside that same record. A *pending tick* is an update scheduled for a block some ticks ahead. A *mixin* changes a game method when it is loaded. A *GameTest* is a test run inside a real headless server. A *capability* is NeoForge's standard way for a block to offer items, fluid or energy to others.

How the game behaves, where it matters here:

`Level.setBlock(pos, state, flags)` changes a block. Flag 1 updates neighbours, 2 tells clients, 16 skips neighbours' shape changes, 32 suppresses their drops, 64 says a piston is moving it. Inside, `LevelChunk.setBlockState` calls the old block's `onRemove`, where containers spill their items, and the new one's `onPlace`. Players' screens on a container check each click with `stillValid`, which fails once the block entity is no longer the one in the world; other mods' screens may lack the check.

The game saves chunks about every five minutes, when they unload and at an orderly stop, and entities, players and global data in other files. After an abrupt stop, each file is as old as its own last write. `ChunkMap.save(chunk)` writes one chunk and returns false on failure; `ChunkMap.flushWorker()` waits until the files hold everything.

The product keeps its craft in one global file (`mod/src/main/java/spacemod/universe/`): the record is the truth, and the entity is made from it whenever its chunk is loaded and is never saved in a chunk (`CraftPresence.java`). This prototype follows the same rule.

What the planning spike left in `prototypes/ASSY-01/src/main/java/assy01/`: `mixin/LevelChunkMixin` and `mixin/ChunkMapInvoker` (keep); `spike/Moves` (capture, remove, place, store: the starting point for `Blocks` below); `spike/Fixture` (the awkward platform, keep and extend); `spike/TestMachine` (keep); `spike/SpikeTests` and `spike/RestartSpike` (replace by the real tests, then delete, with `spike.sh`). `tools/fetch_mods.py` downloads the four mods, and `tools/mods.py` starts one test server per mod (keep both).

Reusable from other prototypes, by copying: `prototypes/VEH-01/src/main/java/veh01/CraftBlocks.java` (4-byte-a-block encoding for clients) and `veh01/client/CraftMesh.java`, `CraftDrawing.java` (drawing); `prototypes/REGION-02/tools/restarts.py` (running many pairs of servers) and `region02/restart/Harness.java` (the server's side); `prototypes/REGION-02/src/main/java/region02/Registry.java` (writing a file by temporary file, force and rename).


## Plan of Work


### The procedure

Both operations run inside one server tick, on the server thread. Each has six steps, and a disassembly that drops items a seventh; a test can stop the process after any of them.

Assembly. CHECK: run every refusal check that needs only positions and states; close every open container screen of players in the level, apart from their own inventory, which returns cursor items to them; capture the contents. If saving a block entity throws an exception, refuse; this has closed screens but changed nothing else. SAVE: save all players and the touched chunks and wait for the disk. RECORD: write the contents file, then the state file with phase `ASSEMBLING`, a new operation ID, the dimension, the origin and the touched chunks. Writing the state file is the commit point: before it, nothing has happened; after it, the operation will be completed. CHANGE: remove the blocks silently and add the operation ID to each touched chunk's stamps. STORE: save the touched chunks and wait. CLOSE: rewrite the state file with phase `HELD`, then drop the stamps in memory. Then spawn the craft entity, and update the blocks around the hole, which now react as they would to a player breaking the structure.

Disassembly is the mirror image. CHECK works out the way of putting back and the resting place (Milestone 4) and requires every target position to be air or a plant; otherwise it returns the positions in the way. The record holds the turned contents, the blocks that become items, and the removed plants, so that recovery repeats exactly the same change. SAVE saves the target chunks. RECORD sets phase `PLACING` with a new operation ID and the target. CHANGE discards the entity, places the blocks silently, loads the block entities, schedules the pending ticks with their remaining delays, and stamps. STORE saves the chunks. CLOSE deletes the state file, then the contents file. Then the blocks around are updated; the craft's own blocks are not.

A disassembly that has items to drop (flowers, and blocks that cannot lie sideways) has one more step, DROP, between STORE and CLOSE. The game saves items lying in the world in other files than blocks, so an abrupt stop could lose or double them. Each dropped item therefore carries the operation's ID in its persistent data; DROP creates the items and stores the entity files of the chunks concerned, waiting for them; and recovery, once those entities are loaded, creates only the items that are not there. Nobody can pick one up in between, because everything up to CLOSE happens in one tick. This has not been tried in planning: try it first in Milestone 5.

Recovery runs when the server has started and before its first tick. For each state file in phase `ASSEMBLING` or `PLACING` it loads the recorded chunks, repeats CHANGE in those without the stamp, and goes on with STORE, DROP if the record lists items, and CLOSE. For DROP it also loads the entities of the chunks concerned and waits for them, so that it sees which items already exist. When repeating an assembly it removes a block only where the world still holds the captured state; when repeating a disassembly it places only where the world holds air or the recorded plant. Any other finding is logged as a conflict and that block is left alone. Doing recovery twice is harmless, because stamped chunks are skipped. A contents file without a state file is from before an assembly's commit point or after a disassembly closed; either way the blocks are in the world, so it is deleted. An unreadable state file is reported and kept.

If SAVE or RECORD fails, the operation is refused and leftovers are deleted. If STORE fails, the record stays open, an error is logged, and recovery finishes the work at the next start.


### Milestone 1: moving blocks, proven independently

At the end the spike's block handling is clean code, and a census that knows nothing of it proves that nothing is gained or lost. Move `Moves` into `assy01.Blocks` with the silent way only, and `Contents` as an immutable record with NBT saving. Write `assy01.census.Census`, which reads the world itself: block counts by state, items by kind and data, fluid and energy, from block entities' saved NBT searched recursively for item entries, from item entities, players and craft files. Give it tests of its own that it notices one missing and one extra item, including inside a shulker box in a chest.

GameTests: the sweep over every state; every vanilla block entity type; every vanilla container filled through its `Container`; the fixture against a copy that never moved, held for 40 ticks and compared after 60, with a hopper passing items added; the test machine; assembly in the overworld and disassembly in the End. Keep one test that shows the ordinary removal failing the census, so that the census is known to see it.

Search the game's block entities for saved positions and world times. Planning found: `BeehiveBlockEntity` (`flower_pos`), `TheEndGatewayBlockEntity` (`exit_portal`), and world times in the trial spawner and vault. List each with its effect after a move.

Acceptance: `runGameTestServer` passes; the sweep's log line reports 0 left, 0 changed, 0 dropped.


### Milestone 2: choosing, refusing, surroundings

At the end every R2 refusal and R5 situation has a test. `assy01.Choice` returns the positions of a box or of the blocks connected (through faces, edges and corners) to a start block within a box, and fails above the limit of 50,000 blocks or 256 blocks along an axis. `assy01.Checks` returns the reasons for refusing. There is no check of block data beyond this: if saving a block entity throws an exception, the operation is refused with the block and the exception, and that is a defect to look into under R11.

Tests compare the world before and after each refusal: they must be equal. Others cover: a chest open with an item on the cursor; a click sent straight to the old menu after assembly; a hopper outside pulling from a chest inside; a torch, ladder and rail outside that depended on the structure; water beside it; an item frame, armour stand, chest minecart, animal and player on or in it. Whatever happens is described in the report; the census must balance.

Try the connected choice on a hull standing on natural ground, on a stone platform, and docked against another structure, and note what it takes along. This is the evidence for the report's advice on choosing.

Acceptance: `runGameTestServer` passes, and each refusal prints its reason.


### Milestone 3: existing mods

At the end the setups of all four mods work after a move, and there is a table for each mod. The versions, by Modrinth version ID, are in `tools/fetch_mods.py`: Create 6.0.10 (`UjX6dr61`), Mekanism 10.7.20.86 (`FySlQ9qE`), Applied Energistics 2 19.2.20 (`7Ac6mXbf`), Immersive Engineering 12.4.2-194 (`uNRARSH2`), and GuideME 21.1.22 (`QeYKsstN`), which AE2 needs. The script checks each file against the checksum Modrinth states; write the checksums into the script as well. The prototype does not compile against the mods: setups are built from block names, or from structure files saved once in a game with the mod.

The rule for this milestone is R11's: what survives the game's own unloading and loading of a chunk must survive assembly. First build the control. For each setup make three equal copies: one stays, one has its chunks really unloaded and loaded by the game, and one is assembled and put back. The spike's control only loads the data into a new block entity; keep it for the sweep. Compare the second and third copies with the first, and the third with the second. A difference between the second and third is a defect to fix. Also explain the few blocks that are gone before the first removal.

Then build the R11 setups. When one fails, find the cause in this order, writing down what was seen:

1. Put it back at the very place it came from. If it fails there, taking out or putting back differs from what the game does when a chunk unloads and loads: compare the calls and their order (`onChunkUnloaded`, `setRemoved`, `clearRemoved`, `onLoad`, the chunk load and unload events, capabilities), and do the same as the game.
2. If it works there but not elsewhere, something saved holds an absolute position or a direction. Find it by searching the saved data for the structure's own coordinates, in every form the game and the mod write them. Correct it: positions inside the structure move with it. A general rule comes first, a rule for one mod's field second.
3. If the data is not in the blocks at all, it is in a list the mod keeps for the world. Move those entries with the structure through the mod's own public methods, called without a compile-time dependency. Immersive Engineering's wires are expected here.

Expect also: multi-block tanks and belts that save the position of their first block (Create's tank notices by itself that it has moved, from `LastKnownPos`), and AE2's network, which is rebuilt when its blocks load. None of this was tried in planning.

Refusing a block is not a way to finish this milestone. It needs a control that fails as well, recorded for the report. A block that still fails after these three steps goes into the candidate's message as an open failure with its cause and what was tried; if it is one of the R11 setups, stop and propose a requirement change, as `docs/verification/README.md` describes. "Risky", "unsupported" or the mod's tag are not causes.

Acceptance: `python3 prototypes/ASSY-01/tools/mods.py` prints for each mod 0 left and 0 dropped, no change that the control does not show as well, and each setup working and equal to its reloaded copy, and does the same for all four mods together.


### Milestone 4: upright and lying

At the end a craft can be put back facing any compass direction, or flat on its side. `assy01.Turn` is one of the 24 right-angled turns of a cube: it turns positions and directions. `assy01.Turning` turns a block state. For a quarter turn about the vertical use the game's own `BlockState.rotate`. For a tip onto the side, turn each property that is a direction, an axis or a set of connected sides; if the block does not allow the result, keep the nearest state it allows (a furnace that would face up faces a compass direction instead; a slab stays level; stairs can often be matched by changing both direction and half, as Create does). Then, with all blocks in place and none updated, ask each block whose state changed `canSurvive`. Those that cannot become items, repeated until nothing changes. Two-part blocks such as doors and beds count as one item. A block with contents never becomes an item; if one cannot survive where it is, put it there all the same and do not update it. The items drop where the blocks were, made with `BlockEntity.saveToItem` where there is a block entity, so that a sign keeps its text and a banner its pattern.

The place, as in R12: turn the craft exactly upright or flat about its centre, and put its lowest point level with the lowest point of the tilted craft. If every position is free but nothing is directly below, move it straight down until something is. If a position is not free, refuse and return all positions in the way; the command marks them with particles for the player who asked, for 30 seconds, and says how many there are. The player breaks them and tries again. There are no physics here: that the craft sinks by itself while its props are being removed is for the later flight nodes, and the report says so.

Tests: the sweep of all vanilla states tipped each way, with the census counting a block and its item as the same; four quarter turns give back every state, or the exceptions are listed; the fixture and each mod's setups, laid down; a craft leaning on a boulder, on a slope and against a house: refused, the reported blocks are exactly those in the way, the world is unchanged, and after a simulated player has broken them it lies flat; upside down; held tilted across a restart; grass, flowers and snow below an upright one. Mods keep directions in their own data, which this cannot turn: a pipe or cable may point the wrong way afterwards, which is listed. Contents must be kept all the same, and Milestone 3's rule on refusing applies here too.

Acceptance: `runGameTestServer` passes, and the counts of blocks kept exactly, kept level and turned into items are printed for the report.


### Milestone 5: the held craft and the stepwise operations

At the end a craft lives in files, survives unloading, and recovery exists. Write `CraftFiles` (reading, atomic writing), `Operation` (the steps above, calling a `HaltPoint` after each), `Recovery`, `HeldCraft` (the state in memory) and `CraftEntity` (built with `noSave()`, so that it is never written into a chunk). Once a tick, for each held craft without a live entity whose chunk is loaded and ticking, make one; this is what `CraftPresence.tick` does in the product. The position is written to the state file at each world save.

GameTests: the entity's chunk unloaded and loaded again, then exactly one entity with the same contents; the source chunks unloaded and loaded while held; a write failure injected at SAVE, RECORD and STORE; recovery called on hand-made states, including twice.

Acceptance: `runGameTestServer` passes.


### Milestone 6: the restart cases

At the end one command runs every R6 case against real servers and writes `results/restarts.md`. Adapt `restarts.py` and `Harness`: the first server builds a structure across at least four chunks, with the fixture, the machine and a few hundred plain blocks, and writes a census and a dump of the affected chunks. It performs the operation and halts at the named step with `Runtime.getRuntime().halt(17)`. The second server recovers, then checks the R6 invariant against that dump and writes one line per part.

Cases: both operations, each halted after each of its steps, including DROP; for CHANGE, also with one, two or three of the four chunks stored before the halt; for each operation, a recovery halted after its own CHANGE and started a third time; held and just disassembled, with an orderly and an abrupt stop. In addition, one interrupted CHANGE of each operation for a craft put back on its side, and for a working machine of each mod. That is about 40 cases. Run six at a time.

Then the baseline: the same halts with `CraftFiles` replaced by the game's ordinary saved data, writing nothing at once. Expect losses and duplicates; if there are none, the harness is not testing what it claims, and that must be resolved first. Last, the players' items: an item moved from a simulated player's inventory into a chest of the structure just before assembly, with an abrupt stop after CLOSE, with and without saving players in SAVE.

Acceptance: the script prints `<n> of <n> cases pass` and exits 0, and the baseline table shows at least one loss and one duplicate, or the report explains why not.


### Milestone 7: drawing, commands and the scripted session

At the end the requester can do it all in a window. Copy VEH-01's encoding and drawing. For blocks drawn by a block entity, the server sends each block entity's `getUpdateTag`, which is what the game itself sends to clients, and the client draws them through the game's own block entity renderers in the craft's pose. A test searches the bytes sent for a marked item placed in a chest and must not find it. If this takes more than a day's work beyond the plain blocks, stop and list what is missing, as R7 allows.

Commands, for operators: `/assy01 fixture`, `/assy01 assemble box <from> <to>`, `/assy01 assemble connected <start> <from> <to>`, `/assy01 move <craft> <dx> <dy> <dz>`, `/assy01 tilt <craft> <degrees> <axis>`, `/assy01 disassemble <craft> [upright|lying]`, `/assy01 list`, `/assy01 census`.

The session must ask as little of the requester as REGION-02's and REND-05's did. Copy and adapt from `prototypes/REND-05/`: `tools/session.sh` (one command that builds, starts the server and the game, and tidies up), `session/SessionRunner.java` and `SessionSteps.java` (the server performs each step), `client/SessionHud.java` (panel and keys: M mark, 1 to 5 rate, T note, K pause, J repeat, N skip), and from `prototypes/REGION-02/` the automatic rejoin after a restart (`client/AutoRejoin.java`). They were written against product classes; take only what does not need them. No delay proxy and no second window are needed. The four mods are loaded in both server and game.

Steps, each set up, performed and checked by the server, with the panel saying what to look at: (1) the picture check, one plain craft, so that a drawing fault is found in the first minute; (2) a hull with filled chests and running vanilla and modded machines is assembled, flies a short way and is put back upright on grass; (3) open the marked chests and machines and look; (4) the craft is refused above a house; (5) open a chest, and it is assembled under the player's hands; (6) the craft falls over against a boulder; it cannot be put back, and the blocks in the way are marked; the requester breaks them, and it is put back lying; walk round it and pick up what dropped; (7) the server stops with the craft held, starts again, and the game rejoins; (8) a last look and overall rating. The server runs the census at every step and shows a green or red line on the panel, so the requester never has to count.

`tools/session.sh --headless` runs all of it with a simulated player, and must pass before the requester is asked. `TEST-SESSION.md` is one page in the form of REND-05's: how to start, the keys, what to mark, what to do if something is wrong, and `--step N` to go on after a fault.

Acceptance: the requester's session. Until it has taken place, say so in the candidate's message; do not report it as done.


### Milestone 8: measurements, report, candidate

Measure R8 with the machine otherwise idle: a GameTest for the step times and sizes, and a dedicated server with two simulated players for the busy world. Write the report with R10's contents, move or delete what is left of the spike, run everything once more, and commit `ASSY-01: candidate C1` with the evidence.


### Milestone 9: a held craft is solid to players (CR-1, R13)

Built on `main`'s R13. At the end the requester can walk about in a held craft, level or tilted, and ride it while it moves.

The geometry is `assy01.Solid`, used by both sides: from a craft's cells and their shapes (`CraftLook`, which both have), its place and attitude, it returns the boxes that touch a given world box, looking only at the cells near it. At right angles they are the blocks' own; otherwise 1/8 cubes anchored to the craft's centre, kept while the attitude stays. `Walls` adds them to collision for players only, through a mixin that gives `Level` its own `getEntityCollisions`; a second mixin makes `ServerGamePacketListenerImpl.noBlocksAround` false for a player with a craft below. The game's own movement does the rest.

Three places where the game gives nothing: carrying (`Aboard`, `Carry`, `Rider`; see the Decision Log), pushing a player out of blocks after a turn, a move, an assembly, a disassembly or a join, and keeping a player still until their game has the craft under them.

It is proven by GameTests (`SolidTests`, `WalkTests`) whose client without a window (`SimClient`) receives the server's bytes, keeps its own copy of each craft, moves with the game's physics and goes through the server's real movement and flying checks; by the session's walking step and its stay on a craft over a restart, rehearsed by the same client; and by R8's walking row in `Measure`. The client hooks in `client/Riding.java` run only in a game window, which the implementer cannot open.

Acceptance: `runGameTestServer`, `mods.py`, `restarts.py` and `session.py --headless` pass, and the requester has walked on the craft.


## Concrete Steps

All commands run from the root of the node's worktree. In a sandbox that may not write to `~/.gradle` or to Java's default temporary directory, first run:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export GRADLE_USER_HOME=$PWD/.gradle-home
    export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true -Djava.io.tmpdir=$TMPDIR -Djna.tmpdir=$TMPDIR"

`.gradle-home/` is ignored by Git. Planning filled the one in this worktree by copying `caches` and `wrapper` from `~/.gradle`; add `--offline` to use it without network.

    ./gradlew -p prototypes/ASSY-01 runGameTestServer

Expected at the end, with the number growing by milestone:

    ========= 7 GAME TESTS COMPLETE IN ... ======================
    BUILD SUCCESSFUL

A run takes under a minute. For the mods (the first command needs network access to `api.modrinth.com` and `cdn.modrinth.com`; planning left the files in this worktree):

    python3 prototypes/ASSY-01/tools/fetch_mods.py
    ./gradlew -p prototypes/ASSY-01 writeGameTestServerLaunch
    python3 prototypes/ASSY-01/tools/mods.py [mod ...]

From Milestone 6:

    ./gradlew -p prototypes/ASSY-01 writeServerLaunch
    python3 prototypes/ASSY-01/tools/restarts.py
    python3 prototypes/ASSY-01/tools/measure.py

At candidate C1: 24 GameTests, 11 tests in each of the five mod sets, 42 restart cases. At candidate C3: 41, 12 in each, 42, and 31 checks in the session rehearsal. From Milestone 7, the session rehearsal (18 checks) and the session itself:

    python3 prototypes/ASSY-01/tools/session.py --headless
    python3 prototypes/ASSY-01/tools/session.py

One pair of servers takes about 20 seconds, so 40 cases six at a time take about three minutes, and longer with mods loaded. The sandbox may refuse to open windows; the session is for the requester's own terminal.


## Validation and Acceptance

The work is acceptable when: every GameTest passes; every restart case passes and the baseline fails as expected; the root build is untouched (`git diff --stat main -- core mod settings.gradle.kts` prints nothing); the mod runs show nothing lost or duplicated; the session has been carried out; and the report answers each point of R10. Every number in the report names the run it came from.


## Idempotence and Recovery

Tests delete and recreate their own worlds under `prototypes/ASSY-01/run/` and `build/`, both ignored by Git. All steps can be repeated. The prototype must never be used on a world anyone wants to keep.


## Artifacts and Notes

From the last planning run:

    ASSY01 sweep states 26682 captured 26682 left 0 differ [] entities 44 drops [0, 0, 0, 0] 0
    ASSY01 SILENT placed differs 0
    ASSY01 SILENT after 60 differs 0
    ASSY01 removal ENTITY_FIRST drops [1 minecraft:piston]
    ASSY01 restart chunk 0 blocks 0 stamps [op1]
    ASSY01 restart chunk 1 blocks 100 stamps []


## Interfaces and Dependencies

No libraries beyond NeoForge. The four mods are present only at run time in the compatibility and restart runs and in the session, from `prototypes/ASSY-01/build/mods/`, which Git ignores. In `prototypes/ASSY-01/src/main/java/assy01/`; names may change during implementation, recording why:

    /** What was taken out: positions relative to the origin, states, block entity data, pending ticks. */
    public record Contents(List<Cell> cells, List<Tick> ticks) {
        CompoundTag save();
        static Contents load(CompoundTag tag, HolderLookup.Provider registries);
    }

    /** (Milestone 9) The boxes of a held craft's blocks that touch a box of the world, for both sides. */
    final class Solid {
        Solid(CraftLook look);
        void boxes(Vec3 center, Quaternionf attitude, AABB box, List<AABB> out);
        boolean encloses(Vec3 center, Quaternionf attitude, Vec3 point);
    }
    // Walls feeds them into collision; Aboard (server) and Rider (client) carry; Carry holds the messages.

    /** Silent changes to the world. Server thread only. */
    public final class Blocks {
        static Contents capture(ServerLevel level, BlockPos origin, Collection<BlockPos> positions);
        static void remove(ServerLevel level, BlockPos origin, Contents contents, Predicate<ChunkPos> in);
        static void place(ServerLevel level, BlockPos origin, Contents contents, Predicate<ChunkPos> in);
        /** Writes these chunks and waits. @return false if any could not be written */
        static boolean store(ServerLevel level, Collection<ChunkPos> chunks);
    }

    public final class Operation {
        enum Step { CHECK, SAVE, RECORD, CHANGE, STORE, DROP, CLOSE }
        static Result assemble(ServerLevel level, Collection<BlockPos> positions);
        static Result disassemble(HeldCraft craft);
    }

    public final class Recovery {
        static Report run(MinecraftServer server);
    }

The predicate in `remove` and `place` limits the change to the chunks recovery has to repeat.


Revision note (2026-12-23): first version, written at planning.
Revision note (2026-12-23): after the requester's review, added existing mods (Milestone 3) and the two ways of putting back (Milestone 4), let plants give way, and scripted the session; later milestones renumbered. A second spike round supports the first two.
Revision note (2026-12-23): after the requester's second review, chunk loading became the standard for keeping blocks and refusing was ruled out as a way out (Milestone 3); the player, not the prototype, clears blocks in the way, and blocks that cannot lie sideways drop as items instead of going into a barrel (Milestone 4, step DROP). Based on `planning/other-mods.md` and a control run.
Revision note (2026-12-23): implementation to candidate C1: progress, discoveries, decisions and outcomes recorded; milestone 8 done except the requester's session.
Revision note (2026-12-24): after the requester's session, candidate C2: drawing uses model data, movement is smoothed, the scene's machines stand on the deck and the tower's chest is visible.
Revision note (2026-12-24): CR-1 written into the spec as R13 at the requester's instruction, and Milestone 9 added for it.
