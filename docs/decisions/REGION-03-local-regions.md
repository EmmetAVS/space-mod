# REGION-03: Local regions, and which collision path owns which contact

> **Superseded in part by [REGION-04](../tasks/REGION-04-local-region-manager.md), in force once that node is `done`:** §1, that a region exists while it has contents, and its two kinds of region; §3, "Contents are the exception" (contents are saved in the universe file instead of being moved between chunk files); §5, that a region with contents is saved and keeps its UUID (a structure has the lasting ID); §6, "Disconnecting, restart" for players inside a craft or beside a structure, "Keeping pace" (how a player is braked) and "Left behind, they stay in their chunk"; §7, that a new structure moves with the player who placed its first block.

Roadmap node **REGION-03** in [the roadmap](../roadmap.md). Requirements: [task spec](../tasks/REGION-03-local-regions.md) (R1 to R11), contract revision `a34bebe`. Design history: [ExecPlan](../exec-plans/active/REGION-03-local-regions.md).

Craft that meet in space must share a patch of Minecraft, and craft that part must not. This record settles when, how and with what consequences, so that REGION-04, REND-06, IMPACT-01, DEPLOY-01 and TIME-03 can be specified from it. No product code changes here.

**Evidence and its conditions.**

| Name | Source | Obtained with |
| --- | --- | --- |
| R01, R02 | [REGION-01](REGION-01-shared-moving-region.md), [REGION-02](REGION-02-region-convergence.md) | Two players and a dedicated server on one machine, view distance 10, creative mode. R02's restart cases ran before PERSIST-01. |
| R05 | [REND-05](REND-05-distant-craft-rendering.md) | One client, the same machine, render distance 10. |
| Study A to H | [`prototypes/REGION-03/`](../../prototypes/REGION-03/README.md) | Arithmetic on the real orbit code, without Minecraft. Re-run for this record: identical except for the timings in H. |
| Code | Minecraft 1.21.1 with NeoForge 21.1.268, and this repository | Read, not run. |

What no prototype has shown is marked **[open]** and listed in §9.

**Terms.** A native position is `n = A + M (r − r_O)`: anchor `A`, origin `O(t)`, fixed axes `M` ([CORE-02](CORE-02-coordinate-time-identity.md) §6). `v` is the server's view distance in chunks. An **occupant** is a craft with those aboard, a floating (unseated) player, a structure, or the other things left in a region taken together. A **structure** is blocks in the space dimension with an orbit. A **transfer** is any change of the region, anchor or origin by which a native position is computed. The **universe file** is PERSIST-01's, holding the clock and all records.

## 1. Where regions exist

**Decision.**

- A region exists while at least one connected player is in it, or while it has **contents**: blocks, or entities other than craft and players. With blocks it is an **anchored region** (§7); otherwise it is a **flight region**.
- A player who comes to be in orbit without a region (by logging in, by getting an orbit, by leaving another region) joins an existing one if §2 allows, and otherwise gets a new one.
- When the last connected player leaves a region without contents, it is reclaimed in the same tick. One with contents stays: saved, unloaded, keeping its slot.
- **Craft with no player near** have no region, no entity and no loaded chunks. Their records keep propagating (PERSIST-01 R3). Such a craft joins a region when it comes near one by §2, and leaves it again without getting one of its own. A member has an entity only while its chunk is loaded; farther out it has just its computed position, so joining needs no chunks.
- **Slots** are REGION-02's grid: 100,000 blocks apart, y 128, the free one nearest the centre first, never the centre cell. A slot is free if it has no region and nothing is found in its chunks when they load, so a stray player or old blocks are never swallowed.

**What has no region.** The centre cell is the **parking area**, where coordinates are plain Minecraft and the sky is REND-04's default. It holds SPACE-01's entry point.

- A craft that is not orbiting has no astronomical position and stays there. Only commands put anything there: flying into space (WORLD-04) always gives an orbit.
- A command that gives, replaces or clears a craft's orbit takes the floating players within 128 blocks along, at the same offset and at rest relative to it. Otherwise the craft would vanish in front of whoever typed the command. Clearing an orbit takes the craft to a free place in the parking area.
- A craft spawned inside a region gets the orbit of the spot where it appears.
- A player elsewhere in the dimension, near no region's occupants (after `/tp`, or from a world of an earlier build), is in plain Minecraft too: nothing moves them. One teleported to within the merge distance of an occupant belongs to that region.

**Why.** REGION-02 gave every craft a region and saved them all. [DR-001](DR-001-revised-product-direction.md) decision 7 wants no Minecraft environment where nobody plays, and since PERSIST-01 craft exist without one. Four live regions at slots worked (R02, `swarm`), and freed slots were reused (R02 §9). Reusing near slots limits chunk files on disk.

## 2. When things share a region

The **gap** between two occupants is the distance between their centres less both bounding radii, in any direction (a player's radius counts as 1 m). For a structure, or things left in a region, it is measured to the box around them.

    merge distance = max(16 v + 32, 96) m          split distance = merge distance + 128 m

**Decision.**

- Two regions merge, or a craft joins one, when some gap between them is at most the merge distance and coasting on from the present states keeps it there for the next 20 s.
- Occupants whose gap is at most the split distance are linked. A region whose occupants fall into unlinked groups splits. A group with neither a connected player nor contents gets no region.

| View distance | Tracked to (m) | Merge (m) | Split (m) | Head-on pass merges below (m/s) | Slow contact covered to (m/s) |
| --- | --- | --- | --- | --- | --- |
| 2 | 32 | 96 | 224 | 11.2 | 4.8 |
| 4 | 64 | 96 | 224 | 11.2 | 4.8 |
| 10 | 160 | 192 | 320 | 20.8 | 9.6 |
| 16 | 256 | 288 | 416 | 30.4 | 14.4 |
| 32 | 512 | 544 | 672 | 56.0 | 27.2 |

(Study A, for the placeholder craft. The last column is the merge distance over 20 s; §8 uses it.)

| Criterion | How it counts |
| --- | --- |
| Separation, size | The gap. Minecraft tracks an entity for a player within `16 v` blocks horizontally, ignoring height (`ChunkMap.TrackedEntity.updatePlayer`), where `v` is the smaller of the server's setting and the client's. So a craft at about your height that is near enough to be tracked is already in your region if it is staying. One far above or below can be tracked and still be outside. The 32 m are a margin for motion and for riders away from their craft's centre. |
| Projected motion | The 20 s. A fast pass causes no transfer: in `flyby` it saved a merge and a split (R02 §3; study C). |
| Acceleration | No rule of its own. The prediction starts from the present state every tick, so a braking craft joins once it is slow enough. In the worst case studied, braking at 20 m/s² at the last moment, that is 0.15 s before contact (study E). So late, it arrives beside a player, where the chunks are already loaded; and if it were later still, §8 would not depend on it. |
| Capacity | No limit. A refused craft would be one that nobody can touch, which is worse than a busy region. Most tried: four craft, 384 m **[open]**. |

**Constant distance.** With one distance for all directions, a pair whose gap is constant never changes region, at any inclination. REGION-02's separate horizontal and vertical limits do not have this property: on a polar orbit, pairs 224 to 230 m apart changed region up to 8 times in two orbits (study B).

**Changing the view distance.** It is read at every decision. In single-player it follows the video setting while the game runs (`IntegratedServer.tickServer`). Raising it may merge regions and lowering it may split one: ordinary transfers. The rule holds at 2, 10 and 32 (study A, C, D); that the jump itself is invisible has been seen only at 10 **[open]**.

**Cost.** Checking 1,000 craft against ten regions directly takes 0.31 to 0.35 ms a tick (study H, three runs). No spatial index is needed.

**A limit on craft size.** Clicking or boarding needs the entity tracked, and Minecraft measures to its centre. A craft whose radius exceeds about `16 v − 8` blocks cannot be boarded from its ends.

## 3. Moving between regions

**Decision.** There is one procedure for merging, splitting, recentring, joining and leaving. A jump may have any length.

| Step | What a player could see | Why it is not seen |
| --- | --- | --- |
| 1. Load the chunks where players and entities will arrive, in the background, over as many ticks as it takes | Nothing moves yet | The change is put off and decided anew each tick. The prototype waited on the server thread instead, for up to 2 s (`Chunks.ready`), so putting off is **[open]**. |
| *Then, in one tick, before the level ticks:* | | |
| 2. Tell each affected client the jump | Without it: jerks of several metres (R01 §4) | Each client shifts everything in one frame. No mark in any coordinated jump up to 128 blocks (R01 §4). |
| 3. Move craft, riders and floating players | A lost seat or changed state | States bit-identical and seats unchanged in every transfer (R02 §5). |
| 4. Bring every affected player's view up to date and send the chunks around each arrival | Without it: the rider's own craft disappears (R02 §6.1) | No removal in any distant transfer that sent chunks ahead, 99,700 to 200,400 blocks (R02 §2, §6.1). |
| 5. Only then let the tracker look | Otherwise: a rider missing for 0.01 s (R02 §6.4) | Fixed by this order, and confirmed in a rerun. |
| 6. Change the membership, in memory | Nothing | It draws nothing. |

- **Other players** see an arriving or departing craft without a step if every craft is drawn from its state (`single`: 0.000 m at 36 hand-overs, R05). One fault is known: a *floating* viewer saw craft up to 2.3 m off for 5 frames at a split. REND-06 must put the player and the craft on one timeline.
- **The server thread never waits.** One slow disk read would otherwise freeze every player. Nearly every transfer can be foreseen, a merge by the approach and a recentring by the drift, and putting one off is harmless because no collision depends on a region (§8). The longest transfer measured took 54.5 ms, loading included (R02 §5).
- **Private code.** Steps 4 and 5 need two parts of Minecraft that are not public (`ChunkMap.updateChunkTracking`, the player's chunk sender). The product opens them with NeoForge's access transformer, which the mod already uses, and keeps them in one class.
- **Order in a tick.** After the clock has advanced and its events have been delivered: splits, merges and joins, reclaiming, allocation, recentring. Regions are taken in order of ID.

**A restart or a killed server.** Which craft is in which region is held in memory only. Whatever step was interrupted, the universe file holds the clock and states of one completed save and no membership, so there is no half-finished transfer to recover. Regions are made again by §1 as players return. REGION-02's journal existed because its registry, the craft in chunk files and the clock could reach the disk in different orders; since PERSIST-01 a craft is not written to chunk files (`CraftEntity.saveAsPassenger`) and the rest is one file.

**Contents are the exception**, because Minecraft saves them in chunk files at its own time. Both ends are loaded first. A region whose contents are moving stays saved until the chunks at both ends are written, the destination first, so that a kill can leave a thing twice, with the same entity ID, but never lose it. REGION-04 must remove the second copy **[open]**. Blocks are never moved.

## 4. Origin and mapping

**Decision.**

- The origin is a coasting trajectory that belongs to no craft; an anchored region's is the structure's own. The mapping uses only its position and velocity at the same instant as the occupants, so any trajectory under [CORE-04](CORE-04-trajectory-events-prediction.md)'s contract will do. Only coasts have been tried.
- **Axes stay fixed.** Riding, floating and watching drew no complaint about them (R01 §3), and none is recorded for flying away and back (R02, `depart`, step 19). Nothing needed rotating axes, so they are excluded.
- **Different central bodies.** An occupant about another body is converted first through the nearest common parent (CORE-02 §3), so craft on either side of a change of body can share a region. REGION-02's code treated them as infinitely far apart.
- **Recentring.** A flight region is recentred when the mean of its occupants is more than 64 blocks horizontally or 32 vertically from the anchor, at most every 2 s; the new origin has their mean position and velocity. At 20 m/s² that is a jump about every 2.6 s, and native speed stays below 51 m/s (study G). This does not depend on the view distance. An anchored region is never recentred.
- **No state.** A craft, player or origin whose state cannot be computed has no native position. That is possible only deep inside a body or beyond CORE-01's range. REGION-04's spec says what is done with it; nothing left behind may be deleted for it.

**Height.** Minecraft hurts players, and deletes other entities, 64 blocks below the world (`Entity.checkBelowWorld`; seen in R01 §6). Mixins switch this off in the space dimension, so height does not limit where craft and players go **[open]**. It limits only blocks. The dimension becomes 1,024 blocks tall, y −384 to 639, centred on the anchors, instead of 384.

## 5. Identity

**Decision.**

- A region has a random UUID, never used again. One without contents is not saved, and its UUID ends with it. One with contents is saved, and keeps its UUID, anchor, origin and slot across restarts.
- In a merge or a split the region is kept by the anchored side; else the one with most connected players, then most craft, then the oldest, then the smallest ID (in a split: the group with the smallest craft or player ID). Two anchored regions never merge.
- **No transfer changes a craft's ID, astronomical state, seats or riders.** This held bit for bit in every transfer and 140 of 140 restart cases (R02 §4, §5).

This narrows REGION-02's result: it needed saved IDs for its own registry and journal, which are gone. Without them, nothing refers to a flight region after a restart. DR-001 decision 11 asks a restart to preserve region ownership: who shares a region follows from the saved states, so the same craft share one again.

## 6. Players and other things

- **Seated players** go with their craft.
- **Floating players** are positioned by Minecraft, and their astronomical state is computed from the region.
  - *Sky:* drawn from where they are, not from a craft or the region's centre. FLY-01's rule (the sky of a craft within 128 blocks) lost the Earth for about 6 s (R05), and would show the same planet from both ends of a long station.
  - *Disconnecting, restart:* the universe file records the state of every player who is in a region and not aboard. On return they are put where that state has coasted to, as in R02 §4, and get a region by §1.
  - *Keeping pace:* creative flight brakes a player to rest relative to the region, so after a merge their craft drifts away from them (R05). Instead, braking acts towards the velocity of the nearest craft or structure within 32 m, else towards the region's rest **[open]**.
- **Dropped items and mobs** go with the nearest occupant's group in a transfer. Left behind, they stay in their chunk and the saved region coasts on with them, so whoever comes near finds them, as on Earth **[open]**.
- **Blocks** can be placed in any region: §7.

## 7. Building in space, and meeting what others have built

What you build stays where you built it, on its orbit, and anyone may come across it. All of this section rests on CORE-02's H8, and none of it has been tried with blocks **[open]**.

**Building.** The first block placed in a flight region makes it anchored, in the same tick. The anchor becomes the block's position, and the origin the matching point in space, moving with the player who placed it or the craft they keep pace with. No Minecraft position changes; REGION-02's in-place split rested on the same identity. From then on its blocks never move. All blocks in one region are one structure: a saved record with an ID, a coasting trajectory, and the box and bounding radius of its blocks. Deploying a craft (DEPLOY-02) makes the same thing. When the last block goes, the structure ends and the region is a flight region again.

**Someone's course leads there.** A structure is an object with a trajectory, exactly like a craft, whether it is one block, a building site or a station, and whether or not its builder is there.

| The visitor | What happens |
| --- | --- |
| is far away | The structure is drawn at its true place, from its record and a stored picture of its blocks (REND-13). |
| is on course | Prediction finds the approach, and warp stops for it, as for a craft. |
| arrives slowly | They join its region by §2, at 192 m at view distance 10. The visitor is moved; builders and blocks are not. From there the blocks are ordinary blocks. |
| passes fast | Nothing is transferred. |
| hits it | §8 decides by speed, loaded or not. If the blocks are not loaded the record is marked, and the blocks change before anyone can see them. |

Building on changes the box, which is a change of record, so predictions follow. A structure on an unsafe path falls and meets the planet like anything else. Deploying a craft still needs a safe orbit (DR-001 decision 4); placing single blocks is not refused.

**Two structures near each other** that were founded apart are on different orbits, and Minecraft's blocks cannot move past each other. Each keeps its region. A craft or floating player belongs to the nearer one, and changes, by the ordinary transfer, when the other is nearer by 16 m. Each is therefore solid when you are at it, while the other is drawn in its true place. **This is where Minecraft makes seamless behaviour impossible:** nobody can touch both at once, and two visitors side by side midway may belong to different ones, so neither can board the other until one moves. Joining structures needs docking or reassembly (ORB-03). Anything built from within a structure's region belongs to it, so ordinary building never leads here.

**Large structures.** The planet's direction changes by 1° over about 7 km for the ground 400 km below, 1.7 km for the Moon from 100 km up, and 260 m from 15 km up; for the direction to the Earth's centre it is 118 km. A structure may reach 40,000 blocks horizontally from its anchor, which leaves 20,000 between neighbouring slots. Its far end is beyond the chunks a player has loaded, and is seen only through the stored picture.

**Height.** People approach from any side, above and below included. Blocks stop at the dimension's height, as on Earth: 512 blocks above and below y 128. What the mod itself begins (a deployment, an item) starts at y 128, by recentring first if needed; what a command begins starts where the command puts it.

**The first block.** Minecraft places a block only against another block (`Minecraft.startUseItem`), so a structure starts from a deployed craft or a command. Starting one in empty space by hand needs an item that no roadmap node has.

## 8. Which collision path owns which contact

**Decision.** One detector finds every contact between things that have a trajectory: CORE-07's schedule, whether or not anything is loaded, at any warp rate. IMPACT-01 confirms each candidate on the hulls. The speed at the confirmed instant then picks the owner.

| Contact | Owner | Result |
| --- | --- | --- |
| Craft or structure with craft or structure, faster than the slow limit | Impact path | Destruction |
| The same, at or below the slow limit | Slow-contact rule | Stop; later damage or docking. Changes the velocities in the records. |
| Craft or structure with a body | Impact path, at any speed until landing exists | Destruction |
| Player, item or mob with anything | Minecraft alone | They have no trajectory and make no event. A body is not a thing in the space dimension, so nothing happens there until SYS-04 or landing gives it a meaning. |
| Anything in the parking area | Minecraft alone | No trajectories there. |

**The speed** is that of the two reference points, without the hulls' turning. Spin is not in the record, and a craft that is not loaded does not turn (PERSIST-01 R2), so including it would make the owner depend on loading.

**The slow limit** is IMPACT-01's to choose, one value everywhere, up to **4.8 m/s**; 3 m/s is proposed. 4.8 is the least merge distance over 20 s. Up to it, two craft that have coasted for the last 20 s and touch have been in one region all that time, at every view distance, if a connected player is with either (study D: 20,000 random contacts, no exception). So those present see an ordinary local contact.

**Regions never decide.** Who shares one depends on who is online and on a server setting. If that picked the owner, the same collision would end differently with nobody watching, against CORE-04 §3. So two empty craft that bump with nobody online get the slow-contact rule, on their records. A check of "do they overlap now?" once a tick is not enough either: at 20 m/s² across 320 m a craft reaches 113 m/s, 5.7 blocks a tick, more than its hull's height of 5.

**Exactly once.** There is one detector. The owner is a function of the event alone. Resolving it changes the records, which discards the predictions that involved them (CORE-04 W4).

**Bounds on IMPACT-01:**

1. *Confirm over the whole time inside the bounding spheres, and again after every record change.* CORE-07 reports only the entry: it gives no exit, and `replace` gives no notice for a pair already inside.
2. *After a slow contact, keep checking* over each interval until the spheres separate, and hand over to destruction if they touch again above the limit.
3. *Do not leave a pair resting in contact.* It would not be predictable (CORE-04 §6), so two empty craft anywhere would stop warp for the whole server. The rule must end the contact, for example with a least parting speed, or give the pair one trajectory.
4. *Confirm structures on their blocks*, against craft and bodies alike. The sphere around a station kilometres long is mostly empty and reaches the ground far too early.
5. *Damage to blocks that are not loaded* is recorded once and applied once, when they load.

## 9. Hypotheses

| | Verdict | Evidence |
| --- | --- | --- |
| CORE-02 H1, axes do not rotate | Confirmed. Nobody has yet flown a meeting by hand; DEMO-3 will. | R01 §3; R02 step 19 |
| H2, coasting origin | Confirmed | R01 §3, §5; R02 |
| H3, recentring by one server-side shift | Replaced by the coordinated jump with chunks sent ahead (§3) | R01 §4; R02 §6 |
| H4, server positions blended by the client look smooth | Replaced by drawing from states. Holds only to about 1 m/s. | R01 §2; R05 |
| H5, many regions in one dimension; 4,064 blocks is enough | Confirmed for several regions. Height replaced by §4. | R01 §3; R02 §3 |
| H6, transfers preserve identity and state | Confirmed | R02 §9 |
| H7, a region has its own UUID | Narrowed: saved only with contents (§5) | R02 §9; PERSIST-01 |
| H8, an anchored region's origin is the station's state | Open, and now relied on by §7 | DEPLOY-01 |
| CORE-04 HD, distance thresholds are enough | Confirmed: a merge is the first `RANGE_ENTRY` whose exit is at least 20 s later | Study F: 200 passes agree to the tick |
| Architecture §5: shared dimension, moving origin, region lifecycle | Confirmed, with regions only as in §1 | as H5, H2; R02 |
| Architecture §5: anchored regions | Open, as H8 | |
| Architecture §5: any reference trajectory | Confirmed for coasts; for others it follows from the mapping, untried | R01, R02 |

**Still to be shown.** A fallback may cost comfort or speed, never a player's blocks or items.

| Claim | Tested by | Refuted by | Then |
| --- | --- | --- | --- |
| Jumps with chunks sent ahead are invisible at other view distances | REGION-04, at 2, 5 and 32 | A craft removed from its rider's client | Send more chunks ahead |
| Putting a transfer off until its chunks are ready is not noticed | REGION-04, with slowed chunk loading | A player who sees a craft jump or cannot use one beside them | Load earlier, from a longer prediction |
| With damage below the world off, players and craft behave normally at any height | REGION-04 | A client or lighting fault, a lost entity | Recentre at a smaller vertical distance, and split a region that grows too tall |
| Braking towards the nearest craft or structure keeps a floating player beside it | REGION-04 | A player who drifts from their craft without touching a key | Hold their offset from it while they give no input |
| Items and mobs survive a jump, and contents survive a server killed while they move | REGION-04 | One lost or doubled | Never move contents: such a region stays put, as if it had blocks |
| 1,024 blocks of height cost clients little | REGION-04: frame time and memory at render distances 12 and 32 | A clear loss of either | Less height now, raised later |
| No capacity limit is needed | REGION-04, with at least eight craft | A tick or transfer over its time budget | A limit that merges the nearest first |
| The first block anchors a region unnoticed, and visitors join it as in §7 | REGION-04 with command-placed blocks; then DEPLOY-01 | A visible jump or a block out of place | Recentre onto the block with the ordinary transfer first |
| `single` allows clicking and boarding | REND-06 | A click that misses the craft as drawn | R05's `switch`; transfers are then unseen only for craft apart horizontally |
| H8 and the rest of §7 | DEPLOY-01 | CORE-02 H8's own refutations | A structure stays where it is, saved and reachable, and only what failed is withheld until redesigned |

## 10. Departures, constants and rejected alternatives

**Where this departs from REGION-02's recommendations (its §7).**

| REGION-02 | Here | Why |
| --- | --- | --- |
| 1. A saved registry of every region, and a journal | Only regions with contents are saved; no journal | PERSIST-01 (§3) |
| 2. Merge at 192 and 128 m, split at 320 and 224 m | One gap, from the view distance | The fixed numbers follow from view distance 10 ([DR-003](DR-003-engineering-audit.md), finding 9); a turning pair changes region (§2). At 10 its scenarios merge and split as before, except `flyby`, as intended (study C). |
| 3. The region with most seated players survives | Anchored first, then most *connected* players | Blocks cannot move; floating players count too |
| 5. No staged merge at long range | No staged merge and no in-place split at all | An in-place split saves about 11 ms, but puts two regions side by side in Minecraft, where craft appear next to each other that are not. R05 could not make interaction right there. |
| 7. Keep each region's extent below what has been tried | No limit on extent | The mapping is exact at any distance; what is untested is listed in §9 |

Adopted: the coasting origin and automatic recentring of 1, the 20 s of 4, and 6 (chunks sent ahead, views first).

**Constants.** Only the dimension's height and the slots are saved with a world. Everything else can be changed later without harm to saves.

| Constant | Origin | If changed later |
| --- | --- | --- |
| `16 v` | Derived: Minecraft's tracking | – |
| 4.8 m/s bound | Derived: 96 m / 20 s | Follows those two |
| 32 m margin; 96 m floor | Chosen. The floor gives time to act at low view distances and sets the 4.8 m/s | Merge distance; the floor also IMPACT-01's limit |
| 128 m between merging and splitting | From R02, where it worked | How often regions change |
| 20 s | From R02 | Which passes merge; the slow limit's bound |
| 64 and 32 blocks, 2 s | From R01 and R02 | Number of jumps, native speed |
| 100,000-block grid | From R02 | New slots only; bounds a structure's reach |
| 40,000 blocks of reach | Chosen, from the grid | Can grow only as far as the grid allows |
| 1,024 blocks of height | Chosen: 40,000 render sections at render distance 12, against 15,000 at 384 blocks and 158,750 at 4,064 (`ViewArea`) | Can be raised: saved sections carry their height (`ChunkSerializer`). Lowering would cut off blocks. |
| 3 m/s | Proposed to IMPACT-01 | How contacts end |
| 128 blocks taken along by an orbit command | From FLY-01's association | Convenience |
| 32 m for braking; 16 m between structures | Chosen | Feel; how often a visitor changes region |

**Rejected.**

- *Refusing blocks outside stations; deleting what players leave behind:* protect the region manager at the players' expense.
- *Moving blocks with a recentring:* rewrites every block and disturbs block entities at each jump.
- *A region for every craft; saving flight regions with a journal (R02):* §1, §3.
- *Waiting for chunks on the server thread (R02):* one slow read freezes everyone.
- *In-place splits, staged merges, separate vertical limits, thresholds fixed for view distance 10, merging without the 20 s:* above. A staged merge also hid the other craft for 0.5 s (R02 §6.2).
- *A limit on members:* makes a nearby craft untouchable.
- *An origin that follows a member (R01):* carries floating players along when it thrusts, and ends with the craft.
- *Drifting back instead of jumping (R01):* leaves floating players behind.
- *Rotating axes, or a constant rotation for each region (R01 §6):* nothing needed them; every conversion and the sky would change.
- *A 4,064-block-tall dimension:* ten times the render sections, for height few would use.
- *Membership deciding who resolves a contact, or an overlap test once a tick:* §8.

## 11. What later nodes must do

- **REGION-04** builds §1 to §6, and of §7 the anchoring by a first block and the structure's record. It tests the rows that §9 gives it, and kills the server at each step of a transfer, contents included. It adds floating players, saved regions and structures to the universe file, which needs a new `Format`. It should build on `RegionFrame`, `Trajectory` and `EventSearch` in `core`, and the order of `Transfer` in `prototypes/REGION-02`. Its spec also says what becomes of something without a state (§4), and of a floating player whose path met a body while they were away. It must supersede:
  - FLY-01 R1 (giving or clearing an orbit does not move the craft), R3 (each craft its own region), R4 (the same Minecraft position after a reload) and R5 (the sky's association);
  - PERSIST-01 R2 (an entity whenever the chunk at the record's position is loaded), R4 (the same position), R5 (where a player who was not aboard, or whose craft was destroyed, joins), R6 (`position` in `record`) and R9 (`Position`, `Format`), for whatever is orbiting;
  - SPACE-01 R4 (no mod code keeps chunks loaded) and R8 (vanilla player data is enough).
- **REND-06** draws every craft from its state, places floating viewers and craft on one timeline, takes a floating player's sky from their own position, and may rely on regions never being neighbours in Minecraft.
- **REND-13** draws structures beyond the loaded chunks, the far end of one's own included, from the record REGION-04 keeps. DEPLOY-01 or REGION-04 must therefore store the picture of the blocks when they change.
- **IMPACT-01** builds §8 within its five bounds, for structures too.
- **DEPLOY-01** tests §7: a visitor arriving while someone builds, two structures near each other, and H8.
- **TIME-03** predicts merges as `RANGE_ENTRY` with an exit at least 20 s later, at the merge distance and with a lead of its own. A `Watch` applies one distance between *centres* to every pair, so it needs either the largest radii added or `EventSearch.crossings` for the pairs that matter. A change of view distance changes the prediction.
- **ASSY-02** respects §2's limit on craft size.
- **SYS-04** owns spacewalks. It may replace §6's braking, and says what a player in space meeting a body means.

## 12. Worked cases

At view distance 10 unless stated.

| Question | Answer |
| --- | --- |
| An empty craft drifts past a player's at 1 m/s? At 50? | At 1 m/s it joins the player's region at a gap of 192 m, gets its entity when its chunk is loaded (about 160 m), can be boarded, and leaves at 320 m. At 50 m/s it is drawn passing, and nothing in Minecraft changes. |
| How far apart do craft come to share a region at view distance 5? | 112 m between hulls. |
| The server is killed while two regions merge? | The disk holds the last completed save: clock and states, no regions. Returning players get regions afresh. |
| Two empty craft bump at 1 m/s with nobody online? | The slow-contact rule changes both records, exactly as with someone aboard. |
| A player floats beside a craft and logs out for an hour? | They return where their own orbit has taken them in that hour, as has the craft. If the two are still close they share a region; if not, the player gets one alone. |
| A player builds a platform and logs out; a week later someone's course passes 100 m from it? | They see it from afar. If they stop there they join its region and it is made of ordinary blocks. If they hit it, the speed decides: slow contact, or destruction. |
