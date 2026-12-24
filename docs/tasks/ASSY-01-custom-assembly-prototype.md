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
- It needs no third-party gameplay mod.

### R2. Assembly and disassembly

- Debug commands assemble a structure, move the held craft, and disassemble it at its present place, in any dimension.
- A structure is chosen in two ways: every non-air block in a box; and every block connected to a given block, within a box. A choice above the size limit is refused, never cut short.
- Each operation completes or changes nothing. A refusal says why.
- Assembly is refused at least when the structure is empty or too large, is not fully loaded, contains a block that cannot be broken by hand or that is in the common tag `c:relocation_not_supported`, contains only part of a multi-block object (door, bed, tall plant, double chest, extended piston), or contains a block entity whose data cannot be saved and read back unchanged.
- Disassembly is refused when any position it needs holds anything but air, is outside the world's height or border, or would leave the craft off the block grid. Blocks at positions where the craft has none are not touched. A refused disassembly leaves the craft as it was, and it can be tried again elsewhere.
- Turning the craft, seats and passengers are out of scope (DEPLOY-01, ASSY-02).

### R3. What is kept

After an assembly and a disassembly, at the same place or another, relative to the structure:

- every block state is identical;
- every block entity's saved data is identical, apart from its own position;
- every pending tick is present with the same type, priority, remaining delay and order.

This is shown for:

- every non-air state of every registered vanilla block that R2 does not refuse;
- every vanilla block entity type, and every vanilla container with items in it, including items with data (names, damage, contents of their own);
- one standard-interface machine, part-way through its work, holding items, fluid and energy. It is written for the prototype as other mods commonly write one: it drops its items when removed and does not use vanilla's container interface. The report does not claim compatibility with any existing mod from it.

Data that is kept identical but means something else afterwards, such as an absolute position or a world time inside a block entity, is found by search and listed in the report with its effect.

### R4. Machinery is suspended

While a craft is held, none of its blocks or block entities ticks. After disassembly, machinery goes on from where it stopped: a structure held for some time and then watched for a number of ticks ends in the same state as an identical one that was never assembled and was watched for the same number of ticks. The comparison includes a furnace, a campfire, a hopper passing items, a redstone circuit with pending ticks, and the R3 machine.

### R5. Nothing duplicated, lost or overwritten

- For every operation the census is equal before and after. The census is computed by code that shares nothing with the assembly code.
- No operation drops an item from the structure or runs a block's own removal or placing behaviour in a way that changes the census.
- A player who has a container of the structure open, or an item on the cursor, neither gains nor loses an item. The same holds for a hopper outside the structure that is connected to it.
- Blocks outside the structure are not changed by the operation itself. Those that depended on it then behave as when a player removes their support. The report says what happens to them, to fluids around the structure, and to entities attached to it or standing in it (item frames, paintings, armour stands, minecarts, mobs, players).

### R6. Unload and restart

- A held craft survives the unloading and reloading of the chunk it is in and of the chunks it came from: it is present exactly once, with the same contents.
- Each operation is interrupted at every step boundary it has, by an abrupt stop, and additionally with only some of the changed chunks on disk, for a structure that lies in at least four chunks. Recovery is itself interrupted at least once for each operation.
- A held craft, and a structure just disassembled, are also restarted with no operation in progress, by an orderly and by an abrupt stop.
- After each restart, before a player can act, the **recovery invariant** holds:
  - the structure exists exactly once: either wholly as blocks or wholly as a held craft, never both, neither or part of each;
  - its contents are identical to those before the operation, by R3 and by census;
  - no other block of the affected chunks differs from what it was just before the operation;
  - no unfinished operation remains.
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

### R9. Session

The requester carries out a session of at most about 30 minutes from written instructions the candidate provides: build or place a structure with filled chests and running machines, assemble it, see it as a craft, move it, disassemble it elsewhere, look through the inventories, be refused at an occupied place, assemble with a chest open, and stop and restart the server while the craft is held. It needs one game window.

### R10. Report

The report is `docs/decisions/ASSY-01-assembly-procedure.md`. It:

- answers the "Done when" and says under which conditions the answer was obtained;
- states the procedure step by step for both operations and for recovery, with what is written when and why that order is needed;
- compares the ways of taking out and putting back blocks that were tried, and why the others fail;
- recommends for ASSY-02 how a structure should be chosen, which blocks to refuse, the size limit, and how the craft's contents should be stored next to the product's craft records (PERSIST-01);
- lists the defects found, the cases that failed, what was not tested, and what ASSY-02 and DEPLOY-01 may reuse and must rewrite.

`docs/architecture.md` is not changed by this node.

## Acceptance

The requester reviews the report and the candidate's summary against R1 to R10. The candidate's message names the test commands, their results and the number of restart cases passed.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-23 | First version | Planning |
