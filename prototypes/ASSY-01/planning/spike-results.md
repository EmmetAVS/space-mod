# Planning spike results (2026-12-23)

Apple M5 Pro, macOS, Temurin 21, Minecraft 1.21.1, NeoForge 21.1.268, headless. Written by hand from the
`ASSY01` lines of `runGameTestServer` (last three runs, which agreed) and `spike.sh` (two runs, which agreed).

The fixture is a 14 × 14 platform of 248 blocks: chests (single and double), furnace burning, hopper, lectern,
jukebox playing, campfire cooking, bookshelf, pot, brewing stand, shulker box, crafter, barrel, two extended
pistons, door, bed, torch, ladder, pressed button, repeater, wire, lamp, rail, sign, waterlogged stairs,
tripwire, observer, cauldron, sand, TNT, comparator, beehive, head, and a machine of our own with item, fluid
and energy capabilities. A torch that is not part of the structure hangs on its edge.

## Taking the blocks out

| Way | Items dropped | Why |
| --- | --- | --- |
| `Level.setBlock(AIR)`, flags 2, 16, 32 | every inventory, and a piston | each block's `onRemove` |
| Block entities removed first, then `setBlock` with flag 64 too | one piston | `PistonHeadBlock.onRemove` destroys the base with drops |
| Block entities removed through the chunk, then `setBlock` with `onRemove` skipped by a mixin ("silent") | none | |

A dropped item whose block was also captured is a duplicate.

## Putting them back, 40 ticks later, elsewhere

| Way | Differences at once | Differences after 60 ticks from a copy that never moved |
| --- | --- | --- |
| `setBlock`, flag 3 | 4 pending ticks added, a tripwire hook detached | 0 |
| `setBlock`, flags 2 and 16 | 2 pending ticks added, a tripwire hook detached | 0 |
| flags 2 and 16 with `onPlace` skipped ("silent") | none | 0 |

The copy includes the furnace, campfire, jukebox and machine part-way through their work and the button's
pending release, so the time spent out of the world was a pause for all of them.

## Every block state

All 26,682 non-air states of all registered blocks, taken out and put back silently: none left behind, none
changed, nothing dropped. Two hidden sources of updates had to be avoided first. Each makes neighbouring
comparators update, which then spreads to blocks that cannot stand:

- `BlockEntity.setChanged()` after loading data, which also changed blocks. Mark the chunk unsaved instead.
- `Level.removeBlockEntity()`, to which NeoForge adds a neighbour update. Use `LevelChunk.removeBlockEntity`.

With both, 3,607 item entities dropped; with only the second, 1,804; with neither, none.

Blocks that cannot be broken by hand: bedrock, moving_piston, nether_portal, end_portal, end_portal_frame,
end_gateway, the three command blocks, barrier, light, structure_block, jigsaw. NeoForge's tag
`c:relocation_not_supported` is empty in vanilla.

## Existing mods (second round)

Create 6.0.10, Mekanism 10.7.20.86, Applied Energistics 2 19.2.20 (with GuideME 21.1.22) and Immersive
Engineering 12.4.2-194, each alone in a server with the prototype. Up to 200 states of each of its blocks,
empty, side by side, taken out and put back elsewhere. Changed blocks / dropped items:

| | Create | Mekanism | AE2 | Immersive Engineering |
| --- | --- | --- | --- | --- |
| States placed / present before removal | 24,141 / 24,129 | 2,480 / 2,480 | 3,901 / 3,883 | 8,518 / 8,517 |
| Data loaded into the block entity in the world | 48 / 474 | 0 / 0 | 2,538 / 0 | 65 / 0 |
| Block entity filled first, then added, as when a chunk loads | 961 / 953 | 0 / 0 | 0 / 0 | 1 / 0 |
| The same, and `onChunkUnloaded` called before every removal | 48 / 0 | 0 / 0 | 0 / 0 | 1 / 0 |

Why: AE2 and Immersive Engineering update the world while data is loaded into a block entity that is already
in it. Create's redstone link updates its neighbours when removed, but not when its chunk unloads. So: take
blocks out as a chunk unloads, put them back as a chunk loads. With this, vanilla still shows no difference
and the abrupt-stop results are the same.

The 48 in Create (24 redstone links, 12 deployers, 12 brass tunnels) and the one in Immersive Engineering (its
sorter) are not caused by the move. Control: the same data loaded into a new block entity at the same place and
saved again, as when a chunk loads. It changes exactly the same 49 blocks and no others. In the one of each kind
that was looked at, the block writes out empty fields that a never-loaded one leaves out, or, in the sorter, the
same sides in another order.

Some mods tag blocks `c:relocation_not_supported`: Mekanism all its cables and pipes, Immersive Engineering its
connectors, transformers and others, Create its train track. Refusing by that tag would refuse ordinary bases.
Empty, these blocks came through like the rest.

Not explained: the few blocks missing before the first removal. Not tried: anything with
contents, working machines, blocks connected on purpose, the mods together. The time figures below are from
before this change; one run after its first half took about 50 ms to place 50,000 blocks.

## Lying on its side

Of 1,044 vanilla blocks that can be broken by hand, tipped a quarter turn so that up becomes south:

| | Blocks | Examples |
| --- | --- | --- |
| Every state has an exact sideways equivalent | 417 | planks, logs, glass, pistons, dispensers |
| The shape fits but the block cannot face that way | 46 | furnace, bookshelf, trapdoors, glazed terracotta |
| At least one state has no such shape | 581 | stairs, chests, doors, beds, torches, rails, signs |

Judged by outline shape and facing only, by each block's worst state; not by whether it can stay there.

## An open chest

With a player's chest screen open while the chest is taken out: `stillValid` turns false, so vanilla refuses
the player's next click. A click processed without that check still gave the player 64 diamonds that the
captured data also held.

## Abrupt stop

A list saved as a chunk attachment ("stamp") was set in the same tick as the removal, on a structure across
two chunks. The process was then ended with `Runtime.halt`.

| Chunks written before the halt | Chunk 0 after restart | Chunk 1 after restart |
| --- | --- | --- |
| both | 0 blocks, stamped | 0 blocks, stamped |
| only chunk 0 | 0 blocks, stamped | 100 blocks, not stamped |
| none | 148 blocks, not stamped | 100 blocks, not stamped |

The stamp always agreed with the blocks. The middle row is half a craft: without a record it is a loss.

## Time on the server thread (ms), three runs, one block in 50 a full barrel

| Blocks | Capture | Store touched chunks | Encode and compress | Remove | Store again | Place | `saveEverything` |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 2,000 (2–4 chunks) | 0.8–3.2 | 28–37 | 4–5 (5 KB) | 1–2 | 6–9 | 2–3 | 53–67 |
| 10,000 (4–6 chunks) | 4–9 | 11–14 | 11–17 (24 KB) | 4–7 | 7–31 | 6–15 | 31–66 |
| 50,000 (12–18 chunks) | 11–34 | 25–41 | 47–67 (124 KB) | 14–20 | 7–8 | 23–32 | 40–59 |

A nearly empty test world: `saveEverything` will cost more in one with many loaded chunks. Earlier runs, some
with the abrupt-stop servers running alongside, were several times slower (50,000 blocks: capture up to 164,
encode up to 143, remove up to 131). Contents are repetitive, so the compressed sizes are optimistic.

## Not tried

Real players and clients, drawing, unloading, recovery itself, other mods' machines, power loss.
