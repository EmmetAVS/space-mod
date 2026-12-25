# ASSY-01: Assembling a built structure into a craft and back

Roadmap node: **ASSY-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `research`.

Verification level: review

Requirements in this document are binding. They tighten the roadmap's "Done when" for ASSY-01 ("report: no duplication, loss or overwriting of existing blocks across assembly, disassembly, unload and restart, for vanilla blocks and one standard-interface machine") and do not loosen it.

## Contract documents

None.

## Objective

Find out, with a working prototype in Minecraft, how a structure that players built can be taken out of the world, held as a flying craft with its machinery suspended, and put back as blocks, without duplicating, losing or overwriting anything, even when the server stops at the worst moment. The deliverable is evidence and a report. ASSY-02 builds the product feature from it, and DEPLOY-01 uses the same procedure in the space dimension. The prototype is not product code.

[VEH-01](../decisions/VEH-01-flight-representation.md) settled how a craft is represented and drawn in flight, and left block-entity data and inventories to this node.

## Terms

- **Structure:** the set of block positions chosen for assembly.
- **Block entity:** the object the game attaches to some blocks to hold data (a chest's items, a furnace's progress).
- **Pending tick:** an update the game has scheduled for a block or fluid a number of ticks ahead, such as a pressed button's release.
- **Contents:** everything R3 requires to be kept about a structure.
- **Assembly:** taking the structure's blocks out of the world and holding their contents as a craft. **Disassembly:** the reverse.
- **Held craft:** a craft between assembly and disassembly.
- **Standard-interface machine:** a block with a block entity that works over time and offers items, fluid and energy only through NeoForge's standard capabilities.
- **Abrupt stop:** the server process ends at once and saves nothing more. **Orderly stop:** the server's own stop.
- **Census:** a count of all blocks by state, all items by kind and data (including those inside other items), and all fluid and energy, over the affected chunks, dropped items, held craft and players' inventories.

## Platform

Minecraft 1.21.1, NeoForge 21.1.268, Java 21, the repository's Gradle wrapper ([PLAT-01](../decisions/PLAT-01-platform-target.md), [PLAT-02](PLAT-02-mod-skeleton.md)).

## Requirements

### R1. Isolation

- The prototype lives in `prototypes/ASSY-01/` as a build of its own that the root build does not include. `core/` and `mod/` are not changed, and nothing of the prototype is in the product's jar.
- It builds and runs without any third-party gameplay mod. The mods of R11 are downloaded for the compatibility runs only, at fixed versions checked by checksum. They are not committed, redistributed or copied from.

### R2. Assembly and disassembly

- Debug commands assemble a structure, move the held craft, and disassemble it at its present place, in any dimension.
- A structure is chosen in two ways: every non-air block in a box; and every block connected to a given block, within a box. A choice above the size limit is refused, never cut short.
- Each operation completes or changes nothing. A refusal says why.
- Assembly is refused at least when the structure is empty or too large, is not fully loaded, contains a block that cannot be broken by hand, or contains only part of a multi-block object (door, bed, tall plant, double chest, extended piston). Any other block is refused only under the rule in R11. A block is not refused because it is in the common tag `c:relocation_not_supported`: mods put ordinary cables and connectors there.
- Disassembly puts the craft back in one of the two ways of R12. Grass and similar plants never stand in its way: ferns, small and tall flowers, vines and thin snow at the positions it needs are removed, as when a player builds over them, and flowers drop as items. It is refused when any position it needs holds anything else, or is outside the world's height or border. The refusal says how many blocks are in the way and marks them in the world. Nothing but these plants is ever broken to make room. Blocks at positions where the craft has none are not touched. A refused disassembly leaves the craft as it was, and it can be tried again elsewhere.
- Seats and passengers, and putting a craft back at any other angle than R12's, are out of scope (ASSY-02, DEPLOY-01).

### R3. What is kept

After an assembly and a disassembly upright and facing as it was built, at the same place or another, relative to the structure:

- every block state is identical;
- every block entity's saved data is identical, apart from its own position, positions inside the structure that were moved along with it, and differences that the R11 control shows as well;
- every pending tick is present with the same type, priority, remaining delay and order.

This is shown for:

- every non-air state of every registered vanilla block that R2 does not refuse;
- every vanilla block entity type, and every vanilla container with items in it, including items with data (names, damage, contents of their own);
- one standard-interface machine written for the prototype, part-way through its work, holding items, fluid and energy. It lets the basic tests and the restart cases run without other mods;
- the existing mods of R11.

Absolute positions inside a block entity's data are found by search. One that points into the structure is moved with it. Other data that means something else afterwards, such as a world time or a position outside the structure, is listed in the report with its effect.

### R4. Machinery is suspended

While a craft is held, none of its blocks or block entities ticks. After disassembly, machinery goes on from where it stopped: a structure held for some time and then watched for a number of ticks ends in the same state as an identical one that was never assembled and was watched for the same number of ticks. The comparison includes a furnace, a campfire, a hopper passing items, a redstone circuit with pending ticks, and the R3 machine.

### R5. Nothing duplicated, lost or overwritten

- For every operation the census is equal before and after. The census is computed by code that shares nothing with the assembly code.
- No operation drops an item from the structure, apart from the blocks that R12 turns into items, or runs a block's own removal or placing behaviour in a way that changes the census.
- A player who has a container of the structure open, or an item on the cursor, neither gains nor loses an item. The same holds for a hopper outside the structure that is connected to it.
- Blocks outside the structure are not changed by the operation itself, apart from the plants of R2. Those that depended on it then behave as when a player removes their support. The report says what happens to them, to fluids around the structure, and to entities attached to it or standing in it (item frames, paintings, armour stands, minecarts, mobs, players).

### R6. Unload and restart

- A held craft survives the unloading and reloading of the chunk it is in and of the chunks it came from: it is present exactly once, with the same contents.
- Each operation is interrupted at every step boundary it has, by an abrupt stop, and additionally with only some of the changed chunks on disk, for a structure that lies in at least four chunks. Recovery is itself interrupted at least once for each operation.
- A held craft, and a structure just disassembled, are also restarted with no operation in progress, by an orderly and by an abrupt stop.
- After each restart, before a player can act, the **recovery invariant** holds:
  - the structure exists exactly once: either wholly as blocks or wholly as a held craft, never both, neither or part of each;
  - its contents are identical to those before the operation, by R3 and by census;
  - no other block of the affected chunks differs from what it was just before the operation, apart from the plants of R2;
  - every item that the operation drops by R2 or R12 exists exactly once;
  - no unfinished operation remains.
- The cases include, for each operation, a craft put back lying on its side, and a working machine from each mod of R11.
- Every case runs automatically against real dedicated servers. All must pass.
- If the craft's record cannot be written, the operation is refused and nothing changes. If a record cannot be read at start, this is reported, the file is kept, and nothing else is changed.
- For comparison, the same abrupt stops are run with the craft saved only by the game's ordinary world save, and the report says which of them duplicate or lose the structure.
- The report states what an abrupt stop still does to things outside the structure, in particular to items a player moved between their inventory and the structure shortly before, and what it costs to prevent it.

### R7. Flight representation

- A held craft is one entity that appears to clients as its blocks, drawn as in VEH-01, and can be moved by command.
- Clients are never sent the contents of its containers.
- Blocks that the game draws through their block entity (chests, signs, beds, heads and others) are drawn if practical. The report says which are and which are not, and what ASSY-02 needs for the rest.

### R8. Measurements and working targets

The report states each figure as measured, with the hardware, settings and method, and whether the working target was met. A missed target is a finding, not a failure of the node.

| Quantity | Sizes | Working target |
| --- | --- | --- |
| Server time of an assembly and of a disassembly, by step, including every write | 2,000, 10,000 and 50,000 blocks, one block in 50 a full container | ≤ 100 ms at 2,000; ≤ 500 ms at 50,000 |
| The same in a world with a view distance of 10 around two players and recent changes in many chunks | 2,000 and 50,000 | Measured |
| Size of a craft's record on disk and of what a client is sent | as above | Measured |
| Server time per tick of a held craft against none | 50,000 | Measured |
| Client and server time per tick for a player walking on and in a held craft (R13), against none | 2,000 and 50,000 | Measured |

### R9. Session

The requester carries out a session of at most about 30 minutes in one game window. It is scripted from end to end, like those of REGION-02 and REND-05:

- one command builds everything, starts the server and the game, with the R11 mods, and joins;
- the script performs every step, including building the structure, moving the craft and stopping and restarting the server, after which the game rejoins by itself. The requester types no command and builds nothing, and breaks only a few marked blocks;
- a panel on the screen says what is happening, what to look at and, where the requester must act (open a chest, look through an inventory), exactly what to do. Keys mark "I noticed something", rate, take a note, pause, repeat and skip;
- it ends by itself, collects its logs and writes its own analysis. A step can be repeated later by its number;
- the candidate has rehearsed every step without a window, and the instructions fit on one page and say what to do if something is wrong.

It shows: a structure with filled chests and running vanilla and modded machines, assembled, seen as a craft, moved, and put back upright; the inventories afterwards; grass on the landing place; a refusal at an occupied place; an assembly with a chest open; a fallen craft propped up by blocks, which the requester breaks where the script marks them, and which is then put back lying on its side; and a restart while the craft is held. The requester also walks on and inside a held craft, level and tilted, and stands on it while it moves.

### R10. Report

The report is `docs/decisions/ASSY-01-assembly-procedure.md`. It:

- answers the "Done when" and says under which conditions the answer was obtained;
- states the procedure step by step for both operations and for recovery, with what is written when and why that order is needed;
- gives, for each mod of R11, its version, what was tested, what was kept, what goes wrong and why, the result of the R11 control for every block refused, and claims nothing for other versions or mods;
- compares the ways of taking out and putting back blocks that were tried, and why the others fail;
- recommends for ASSY-02 how a structure should be chosen, which blocks to refuse, the size limit, and how the craft's contents should be stored next to the product's craft records (PERSIST-01);
- lists the defects found, the cases that failed, what was not tested, and what ASSY-02 and DEPLOY-01 may reuse and must rewrite.

`docs/architecture.md` is not changed by this node.

### R11. Existing mods

The mods are those the roadmap plans to integrate with: **Create**, **Mekanism**, **Applied Energistics 2** and **Immersive Engineering**, in their releases for Minecraft 1.21.1 and NeoForge. The versions are fixed in the ExecPlan and stated in the report. This tests that assembly keeps their blocks; it is not an integration (INT-02 to INT-05).

- Every block of each mod, in up to 200 of its states, is taken out and put back, and compared by R3.
- At least one working setup of each mod, with contents and part-way through its work, is assembled, held, put back somewhere else and compared by R3, R4 and the census with an identical one that never moved. Together the setups cover at least:
  - Mekanism: a powered machine processing items, fed by a cable, and a formed multi-block tank holding fluid;
  - Create: a running drive train with a machine and a belt carrying items, and a fluid tank of several blocks;
  - Applied Energistics 2: a powered network with a drive whose storage cells hold items;
  - Immersive Engineering: a formed multi-block machine at work, and connectors joined by wires.
- Nothing may be duplicated or lost by any of them. An item or connection that a mod stores outside its blocks counts as part of the setup. A connection to something outside the structure ends, and its item, if it has one, is not lost.
- **The standard is the game's own saving and loading.** A block that keeps its contents and goes on working after its chunk is unloaded and loaded must also do so after assembly and disassembly. For every block and setup there is therefore a control: the same thing unloaded and loaded by the game where it stands, without the prototype.
- A difference that the control shows too is not a fault of assembly. It is listed.
- Whatever the control keeps and assembly does not is a defect of the prototype. It is to be fixed, if need be with handling for that one mod. It may not be answered by refusing the block, or by calling it unsafe or unsupported.
- A block may be refused only when its control fails as well, and the report shows that result. If a defect withstands every attempt to fix it, the candidate names it as an open failure, with its cause and what was tried. Only the requester can then accept it, through a requirement change.
- The mods are tested one at a time, and all four together at least once.

### R12. Upright or lying on its side

A held craft can be tilted by command to any angle, and may stay that way for as long as the player likes, with its contents safe. To be turned back into blocks it must fit in the world in one of two ways, chosen from its tilt; a command can also force either:

- **Upright**, when its own up direction is nearer to vertical than to horizontal: as it was built, facing the nearest of the four compass directions.
- **Lying**, when it has fallen over, or is upside down: turned exactly 90° onto its side, along the nearest of the four compass directions.

Its place is the one where its lowest point is level with the lowest point of the tilted craft; if there is only air or plants below, it comes straight down from there until it rests on something.

If blocks are in the way there, for example a rock that props the craft up, disassembly is refused as in R2 and the craft stays as it lies. **Clearing them is the player's task:** the player breaks the marked blocks by hand and tries again. The prototype never breaks them. Once nothing is in the way, the craft is set exactly upright or flat, whatever its angle was.

For a craft lying on its side:

- Every block keeps its place in the turned craft. It takes the matching turned state if the block has one, and otherwise the nearest state it can have there, for example a chest that stays level. Its data and contents are kept.
- A block that cannot exist there in any state, such as a door, a bed or a torch without its wall, drops as its item where it was, as in Create. The item carries the block's data, such as a sign's text or a banner's pattern. Each such item appears exactly once, also after an abrupt stop. Contents never drop: a block with contents stays a block.
- The census is equal before and after, counting a block and its item as the same thing.

The report lists what becomes of each vanilla block and of the R11 setups when laid on its side, and upright after a quarter turn, and what is no longer as built when a craft that lay on its side is assembled again and stood up.

### R13. A held craft is solid to players

- A player cannot pass through the blocks of a held craft, and can stand and walk on them and inside the craft. This holds for a craft at rest at any attitude, for every player, whether they were on or in the structure when it was assembled, came to the craft later, or joined the server there.
- Each block has the collision shape that its state has in the world. When the craft is turned by right angles only, the solid surface is that shape; at any other attitude it is within 1/8 of a block of it. Where a shape depends on who touches the block, or on data that clients are not sent (R7), the craft may be solid where the world would let a player in, never the other way round. The report lists these blocks.
- On a surface no steeper than 45° a player stands without sliding, and can walk up and down it. The report says what steeper surfaces do, beyond holding the player out.
- A craft that is moved without turning, however far, carries the players standing on or in it.
- After a craft moves or turns, or is put back as blocks, no player is left inside a block of the craft or of the world.
- The server accepts the movement of a player on or in a craft, with its settings at their defaults: it neither pulls them back nor counts them as flying.
- Out of scope (ASSY-02): collision of anything but players; pointing at, using, breaking and placing the blocks of a held craft; what blocks do to a player other than hold them out (climbing, bouncing, slipping, harm, fluids); collision of a craft with the world or with another craft.
- The report says how this was built, where it goes wrong, and what ASSY-02 needs for it.

## Acceptance

The requester reviews the report and the candidate's summary against R1 to R13. The candidate's message names the test commands, their results and the number of restart cases passed.

## Change requests

### CR-1: a held craft is solid to players

- Requirement: new R13; also R8 (one measurement), R9 (what the session shows) and Acceptance
- Cause: no requirement asked for collision. At the session on candidate C1 (2026-12-24) the requester found that players pass through a held craft, and asked for collision in this node as "a pretty foundational part to rocket assembly".
- Where the cause is: this specification (ASSY-01). R7 covers only how a held craft appears and moves. VEH-01, which is done, listed collision against a craft's blocks as not built.
- Fix at the source: this change. Players collide with the craft's turned block shapes, on the client that moves them and on the server that checks the move. It is not a small change. Proposed.
- Inherited by: none. ASSY-02 and DEPLOY-01 may reuse what is built. DR-001's rule that players stay seated in flight is unchanged, and nothing here decides whether the product lets players walk on a held craft.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-23 | First version | Planning |
| 2026-12-23 | R11 (existing mods) and R12 (upright or lying) added; plants no longer block disassembly; the session is fully scripted | Requester's review before approval |
| 2026-12-23 | R11: the game's own chunk loading is the standard, and refusing is not a way out; the refusals in R2 that contradicted it removed. R12: the player clears blocks in the way, nothing is broken automatically; blocks that cannot lie sideways drop as items | Requester's second review; study of Create, Valkyrien Skies and Create Aeronautics |
| 2026-12-24 | CR-1: R13 added (a held craft is solid to players); R8, R9 and Acceptance extended | The requester's session at C1 |
