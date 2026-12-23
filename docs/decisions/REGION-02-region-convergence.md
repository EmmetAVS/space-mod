# REGION-02: Regions that converge, merge and split, and transfers that survive a restart

Roadmap node **REGION-02** in [the roadmap](../roadmap.md). Task spec: [`docs/tasks/REGION-02-region-convergence.md`](../tasks/REGION-02-region-convergence.md) (R1–R9 below). Contract revision: `0d7dcddbce191cc2908fd291909fa9e39eb6c5bf`. Prototype: `prototypes/REGION-02/` (README, `TEST-SESSION.md`, `results/scenarios.md`, `results/restarts.md`). Recordings and analyses of the two-player sessions: `prototypes/REGION-02/run/session-*/analysis.md` (not committed; named below). ExecPlan: `docs/exec-plans/active/REGION-02-region-convergence.md`.

## 0. Summary

**Can separately allocated regions converge, merge and split again, with hysteresis, with several craft approaching at once, and can an interrupted transfer recover?** Yes, on the evidence below, with the visibility findings in section 6 as the exceptions.

- **Preservation.** In every transfer measured (GameTests, headless session, and the sessions of a person at the keyboard, 23 steps) the craft's astronomical state, identity, seats and riders were identical before and after, every craft was in exactly one region at every tick boundary, and the server's mapping error was 0 (target 1 mm). Floating players kept their astronomical position and velocity within the working target.
- **Recovery.** 140 of 140 restart cases passed (two procedures, merge and split, every step boundary, orderly and abrupt stops, several orders in which the records and the game's chunk files reach the disk), and both real restarts in the session recovered with the two players seated again.
- **Hysteresis and several craft.** `oscillate`: one merge, no split. `oscillate-wide`: three merges and three splits. `swarm`: three merges, two of them in one tick, largest extent 273 m. `chain`: two merges then two splits, largest extent 384 m.
- **Where it falls short of the working targets (findings, not failures of the node).** A distant transfer without the chunks-sent-ahead mitigation removes the rider's own craft from their view (step 3). A staged near merge makes the other craft leave the stationary player's view for about 0.5 s at its last jump. A craft entering view appears late by about 0.116 s of its own closing motion. Section 6.
- **A fault was found and fixed during this node that was not a region defect**: the session's placement of players, and a craft moved far by a bare `setPos` after being added, left a client unable to tick its own craft (section 8). Both are fixed; the product has a hazard of the same kind (section 9).

**Recommendation for REGION-03**: section 7.

Hardware and settings: Apple M5 Pro, 24 GiB, macOS, Temurin 21, Minecraft 1.21.1, NeoForge 21.1.268. Server, both game windows and a delay proxy on one machine, loopback link. Dedicated server, view distance 10, simulation distance 10, creative mode, offline mode. The requester ran both windows; the notes quoted below are theirs.

## 1. What was built

A standalone build that compiles the product's `core` and `mod` sources and replaces one file (`CraftEntity.java`; README lists the hooks). It adds:

- **Registry** (`Registry`, `Region`, `RegionManager`): regions with a random UUID, an anchor slot, a coasting reference origin, members, seats, floating players and the journal, kept in one file, `<world>/region02/registry.dat`, written at every step of a transfer by a temporary file, forced to disk and renamed over the old one. It does not use `SavedData` (written by a background worker, and only on autosave or stop).
- **Decisions** (`math/`, no Minecraft): merge and split rules, groups, survivor rule, the optional projected-motion criterion, anchor slots on a 100,000-block grid, and a simulator that runs scenarios through them with the product's coasting orbits.
- **One `Transfer`** for every change of where things are (merge, split, one stage of a near merge, recentring), and `Recovery`.
- **Scenarios** (`approach`, `oscillate`, `oscillate-wide`, `swarm`, `chain`, `flyby` off and on, `depart`, `depart-scripted`, plus `rejoin` and `rejoin-through`, which exercise the near merge), a session runner of 23 steps, recorders in both clients, and `tools/analyze.py`.
- **Tests**: 80 GameTests (the product's 48 and 32 of the prototype's), 22 Java unit tests, 15 tool tests, 140 restart cases.

## 2. The transfer procedure (R4, R9)

A native position is a function of membership and astronomical state: `n = A + M (r − r_O)`. A transfer therefore changes membership and frame only; no step changes an astronomical state. Because of that, any transfer can be finished by computing it again, which is how recovery works.

Steps, all within one server tick, before the level ticks (`Transfer.run`):

| Step | What happens | What is on disk afterwards |
| --- | --- | --- |
| JOURNAL | The intention is written: kind, source, destination, destination frame, member craft, and for each floating player the astronomical state they had. | Registry with the journal entry. Membership still the old one. |
| LOAD | The destination chunks of every moving craft and floater are loaded until they tick entities (`Chunks.ready`, at most 2 s; `load-timeout` is logged and the transfer goes on). | Unchanged. |
| NOTIFY | Each affected player's client is sent a `Shift` payload (the jump, the velocity change, the craft and players it applies to) before anything moves. | Unchanged. |
| MOVE | Craft are placed at their new native positions with their riders; floating players are teleported relative to their own motion and given the velocity change; then, for every affected player, the view is brought up to date and the chunks around each arrival sent (`sendAhead`), and only then is each player moved in the tracker (`ChunkMap.move`). | Chunk data as the game writes it. |
| COMMIT | Membership, frames and floating players change in one atomic write; the journal entry is removed. | Registry with the new membership. |
| RELEASE | The source's tickets lapse by themselves; an emptied region is retired (its ID is never reused, its slot is). | Registry. |

Two procedures differ only in the frame handed to `Transfer`:

- **Distant**: the destination is an anchor slot at least 100,000 blocks from any other region's, or the survivor's frame. A craft moves 99,700 to 200,400 blocks (measured).
- **Near**: a split gives the leaving group a new region whose origin and anchor leave every native position where it is (no player moves). A merge shifts the absorbed region by the mismatch between the two frames: directly if the mismatch is at most 128 blocks (REGION-01's invisible limit), staged in hops of at most 128 blocks at least 2 s apart up to 1,024 blocks, distant beyond that or if a hop would land in a third region. A split is made in place only if the two groups are at least 192 m apart horizontally, otherwise it is distant. Two regions born far apart are 100,000 blocks apart natively, so the **first** merge of a pair is always a distant fallback; the near procedure pays off for the merges that follow a near split.
- **Recentring** is the coordinated jump of REGION-01, automatic when the members' mean is more than 64 blocks horizontally or 32 vertically from the anchor, at most 128 blocks, no sooner than 2 s after the last jump of the region.

**Mitigation, "chunks sent ahead".** A client keeps an entity only while the server holds the chunk under it as sent. A jump makes every chunk at the destination unsent, so unmitigated the tracker removes the craft from the rider's own view. The transfer therefore (a) tells each moved player their new view centre and sends the chunks around each arriving craft within the transfer's tick, and (b) sends at once a chunk that the game queues again for a viewer when it is on or near a member (`RegionManager.onWatch`), because the game re-queues a chunk every time it is promoted to ticking and treats everything on it as out of view until it has gone. A jump of at most 128 blocks always does (a); a longer one only when the mitigation is on, so that the session can compare (step 3 runs it off).

**Ordering inside MOVE (found late, section 6.4).** The tracker looks at one player's entities against every other player's view. All views must be brought up to date before any player is moved in the tracker, or a player moved first is judged against the stale views of the others. This is now two loops in `Transfer.run` and in `Transfer.relocate`.

Floating players belong to the region of the nearest member within 128 blocks, otherwise to the region whose anchor is nearest within 512 blocks horizontally, otherwise to none. They are transferred with the region that they belong to (all of them at a merge or recentring, only those near the leaving group at a split). A floating player's velocity change at a transfer is `M (v_O,old − v_O,new)`, applied to their own motion.

## 3. Merge and split criteria, thresholds and rules (R3)

Starting values, kept as the recommendation (section 7): merge when horizontal separation is at most 192 m and vertical at most 128 m; split when a group is separated from every other member by more than 320 m horizontally or 224 m vertically (groups are formed by linking members within the split thresholds, directly or through others). Hysteresis 128 m horizontally and 96 m vertically. The projected-motion criterion (two regions merge only if their orbits keep them within the merge thresholds for at least 20 s) is off by default.

Survivor rule (merge): the region with the most seated players, then the one with more members, then the older, then the smaller ID as text. (Split): the group with the most seated players keeps the region, then the larger group, then the group with the smallest craft ID as text. Regions emptied by a merge are retired; regions created by a split get new IDs. Everything is decided at tick boundaries in one deterministic order. Craft are never in two regions or none (checked every tick in GameTests and in the sessions: 0 violations).

Results (`results/scenarios.md`, the decision simulator; the sessions agree with it in every step: `got` equals `expected`, except the piloted `depart` step, which has no expectation):

| Scenario | Merges / splits | Largest extent | Note |
| --- | --- | --- | --- |
| `approach` (2 m/s, miss 33 m) | 1 / 1 | 320 m | merge at 203 s, split at 448 s |
| `oscillate` (crosses the merge threshold, never the split) | 1 / 0 | 230 m | one merge, no split, as R3 requires |
| `oscillate-wide` (crosses both each time) | 3 / 3 | 320 m | |
| `swarm` (four craft, 2 m/s) | 3 / 0 | 273 m | two merges fall due in the same tick (57.70 s), third 0.1 s later |
| `chain` (A–B and B–C merge, A–C beyond split) | 2 / 2 | 384 m | region extends 384 m, more than the 320 m split threshold, and stays whole because the members are linked through B |
| `flyby` (50 m/s, miss 50 m), projected off | 1 / 1 | 320 m | merge at 8.3 s, split at 18.35 s |
| `flyby`, projected on | 0 / 0 | – | the 7.4 s inside 192 m is less than 20 s |
| `depart-scripted` | 2 / 1 | 320 m | the craft start together (merge at 0 s), split at 34.8 s, merge again at 84.2 s |

What the projected-motion criterion changed in `flyby`: with it off the passing craft cause a distant merge and, 10 s later, a split (two transfers of 15 ms and 20 ms server time with their visibility cost); with it on, nothing happens. It was not run on `approach` in the game; that it still merges a 2 m/s approach is arithmetic from the thresholds (about 190 s inside 192 m), checked in the decision simulator.

## 4. Recovery (R6)

The recovery invariant held in all 140 cases of `results/restarts.md` (real dedicated-server restarts; two seated and one floating simulated player) and in both real restarts of the session (steps 22 orderly, 23 abrupt: both players seated again in the same seats, craft drawn within 2 mm of the server). Parts checked per case: every craft once in one region, states as persisted, mapping within 1 mm, region IDs/anchors/origins, seats, floating players within 1 cm, no extra craft.

**The procedure.** The registry file is the authority for membership, region identity and frames, and for seats; the craft entity remains the authority for its astronomical state. After a restart `Recovery`:

1. Rolls every journalled transfer **forward** to its end (a transfer is never rolled back: its destination and craft are in the entry, every position is computed from them, and doing it again is harmless).
2. Finds each member craft; if its chunk never reached the disk, makes it again from the registry's snapshot with the same entity UUID; if two copies exist, keeps the one whose orbit anchor has the later epoch.
3. Applies the registry's orbit to an entity older than the record, puts each craft where its state maps, and places floating players and seated players again as they rejoin (the product saves no seats).

Which step was interrupted decides what recovery does: stopped at JOURNAL, LOAD, NOTIFY or MOVE the journal is rolled forward (1 transfer); stopped after COMMIT or RELEASE nothing is rolled forward; with only the source chunk on disk (`source-only`, after MOVE, COMMIT or RELEASE) the craft is made again (12 cases). Not shown by any case: recovery's own removal of a duplicate. In the `destination-only` cases the disk holds two copies of a craft, but the game refuses the second as it loads (12 of 15 cases), so recovery never had a copy to remove.

**What PERSIST-01 and REGION-04 must persist**: region ID, anchor, origin (a coasting reference: epoch and state), members, seat records (updated when seats change and on logout, because an orderly stop removes players before it saves anything), floating players' last astronomical state, the journal, each member's orbit anchor, and retired IDs. Writing must be atomic per step (temporary file, force, rename). The product's `SavedData` could hold the same records, but then the step at which a record reaches the disk is no longer under control, which R6's cases depend on; PERSIST-01 decides.

## 5. Measurements against the working targets (R8)

From the person-run sessions `run/session-20261222-194301` (steps 5–10), `-200212` (11–23), `-203417` (1–4), `-205621` (8–11) and the GameTests. Each figure is a median unless stated.

| Quantity | Target | Result |
| --- | --- | --- |
| Mapping error (server) | ≤ 1 mm | 0 in every step of the four sessions, except one row of 5.7 mm in step 11 of `-200212`: the first tick of a craft the manager had just created, logged before the craft's own correction. The error was a logging mistake (`Ticking.ticked`), and a rerun of step 11 shows 0. The end-of-tick invariant never failed. |
| Transfer preservation | states bit-identical; identity, seats, riders unchanged; floating ≤ 1 cm, 1 cm/s | `states identical`, `seats same`, mapping 0 in every transfer of every session; floating dr and dv 0 in the session transfers. |
| Membership | exactly one region | 0 violations in every session and GameTest. |
| Hysteresis | as intended | section 3. |
| Transfer cost, server | measured | near hop (64–128 blocks) n=10: 12.0 ms, max 13.5; merge distant n=14: 15.2 ms, max 54.5; merge near n=8: 9.1 ms; recentring n=51: 10.3 ms, max 28.1; split distant n=5: 20.4 ms; split near n=14: 9.3 ms (0 blocks). |
| Transfer cost, bytes/s to both clients, before / during / after | measured | distant merge 1,602 / 34,442 / 27,016; near hop 2,226 / 20,612 / 27,696; recentring 5,686 / 22,880 / 3,580; near split 3,972 / 2,354 / 2,051. |
| What each client draws | residual ≤ 0.1 m; camera ≤ 1 cm | Seated clients: median 0.01–0.04 m rms from the server, camera 0.0000 m from the seat eye, in every step (after the fix of section 8). Misses in section 6. |
| Seated players' ticks | – | 20 a second in every sitting (B 21), 0 seconds under 10, except one 1 s stall at a sprint's start. |
| Recovery | all | 140 of 140, and two of two real restarts. |
| Hardware | – | stated above. |

## 6. Cases that failed, and defects found

**6.1 An unmitigated distant transfer removes the rider's own craft** (step 3, `run/session-20261222-203417`). The rider's client lost its own craft and did not get it back (note of the person in the seat: "saw a weird flash on screen"). The mitigation (section 2) avoids it: with chunks sent ahead no removal packet was sent in the GameTests, and none of the mitigated distant transfers in the sessions removed anything. This is what REGION-01 predicted for any jump above 128 blocks.

**6.2 A staged near merge makes the other craft leave the stationary player's view at its last jump** (step 8, six of six sessions of `rejoin-through`; `-205621`). The player who does not move loses sight of the other craft for about 0.5 s. The server's own record at the last hop says the craft's chunk was in view, ticking and not removed; the client's removal reason was a server packet. During a staged merge the absorbed region's craft is drawn displaced by the remaining mismatch (up to 123 blocks in this run), so it appears closer than it is; the last hop puts it at its true place, 141 blocks from the other craft, at the game's tracking range (144 blocks horizontally for a viewer with view distance 10). It re-enters at 138 blocks 0.45 s later. This is inherent to a staged merge between regions further apart than the view range, not an ordering fault. GameTests (`stagedMergeRemovesNothing`) show that nothing is removed within view; they cannot show a range crossing. Not fixed.

**6.3 A craft entering view appears late** (`flyby` step 17, player A 5.8 m at the distant merge; `depart-piloted` step 19, player B 19–22 m at the near hop). Each equals closing speed times 0.116 s (50 m/s: 5.8 m; 164 m/s: 19 m): the entity is drawn where the server last sent it when it enters view, then catches up. It is a constant offset of vanilla's tracker and interpolation, not a region defect, and shows only with fast closing. Not fixed; REND-05/REND-06 own it.

**6.4 A rider was removed from a floating player's view for 0.01 s at a recentring** (step 11 with one player seated and one floating; recordings `-205621` and `run/session-20261223-030542`). The server's record at the instant: the watcher's view of the rider's chunk was out (`chunk_in_view=false`), though they were 129 m apart. Cause (from `ChunkMap.move` and `TrackedEntity.updatePlayer`): `Transfer.run` moved the rider, updated that player's view and called `move`, which asks every other player whether the moved player's entity is still in their view; the floating player's own view was updated only in the next iteration, so it was judged against the position before the 89-block jump, 129 + 89 blocks away, out of range, and the rider was removed and added again as soon as the floating player's turn came. Fixed by bringing every affected player's view up to date before any is moved in the tracker (`Transfer.updateView`, two loops in `Transfer.run` and `Transfer.relocate`), with the GameTest `recentringKeepsAFloatingPlayersViewOfARider`, which fails on the earlier code (two removals) and passes now. Confirmed in a rerun of step 11 by the requester (`run/session-20261223-032600`): the 89-block recentring removed and added nothing, mapping error 0.

**6.5 The logging mistake behind the 5.7 mm row** (section 5), fixed with a unit test.

**6.6 Things that the session showed and that are not defects of the regions**: a craft is seen only to about 144–150 m (view distance 10), so at the merge distance (192 m) and the split distance (320 m) two craft are out of each other's view, and a merge or split between far-apart craft cannot be seen at all. The session sprints through the quiet stretches (steps 6–9, 21) for this reason.

**6.7 Not examined**: the server's `moved too quickly` warnings for the players (34, 66, 32 and 36 in four sessions; values near 100,000 are the distance of a placement of the session, not matched one by one to transfers; none appears in the analysis as a fault), and `Received passengers for unknown entity` in the client logs (1–11 per window per session: a seat packet that reaches a client before its craft).

## 7. Recommendations

**For REGION-03.**

1. Use a registry with identity and journalled transfers as built here; use the coasting reference origin and coordinated recentring of REGION-01 (automatic past 64 m horizontally, 32 m vertically).
2. Merge at 192 m horizontally and 128 m vertically, split at 320 m and 224 m (128/96 m of hysteresis). The craft are out of each other's view at both distances, so transfers are not seen (the exceptions are 6.1 to 6.3). The thresholds stay in range of the product's vertical limits: the mean of a merged region is kept near y 128 by recentring.
3. Use the survivor rule of section 3: the region with the most seated players survives, so that as few players as possible are moved.
4. Turn the projected-motion criterion on (20 s): it removes the flyby merge and split; it costs a merge that comes late for craft that pass within 192 m for less than 20 s.
5. Do not use a staged merge for regions whose true separation is more than the view range: the staged craft is drawn displaced, and the last hop drops it out of view for about 0.5 s (6.2). Either fall back to a distant transfer for those (it does the same to the stationary player but at a moment that is out of view anyway), or accept the blink.
6. Always send the chunks ahead of any transfer of a craft with a rider, and bring every affected player's view up to date before the tracker looks (section 2).
7. Keep each region's extent below what the physics allows to keep craft in tolerance: tried up to 384 m (chain) and four craft (swarm).

**What REGION-03, REGION-04, PERSIST-01 and REND-05/REND-06 may reuse and must rewrite.**

| May reuse | Must rewrite or replace |
| --- | --- |
| `math/` (decisions, groups, survivor rule, slots, simulator) | `session/`, `client/`, `tools/` (prototype only) |
| `Transfer`'s six steps and the ordering of MOVE | The reflective call to `ChunkMap.updateChunkTracking` and the accesses to `chunkSender` (use an access transformer or a supported API) |
| `Chunks.ready`, `sendAhead`, `relocate`, `onWatch` | `RegionManager.onWatch`'s rule of "near a member" (a product needs its own definition of a viewer's craft) |
| `Registry`'s atomic write and the journal; `Recovery`'s rules | The prototype's replacement of `CraftEntity.java` (the positioner hook, the seat listener) belongs in the product's own craft class |
| `Payloads.Shift` and the client's shift of everything a frame is drawn from (REND-05/REND-06 decide where it lives) | The commands (`/region02 ...`) |
| The recorder and analysis as a method | |

## 8. A fault that was not the regions' (for CORE-07 and the product)

Early sessions showed a camera that would not turn sideways and a shaking pilot view. The cause was not merging, splitting, recentring or the product's camera. Two faults of the session's setup:

1. `SessionRunner.place()` teleported a player a long way and seated them without sending chunks. A seated player's chunk tracking moves only when their client sends a movement packet, and `LocalPlayer.tick` sends none (and does not tick) until the client has the chunk under the player: a deadlock. Fixed by readying and sending the chunks around the craft after each teleport (`Transfer.sendChunksTo`).
2. A craft moved 100,000 blocks with `setPos` after it was added: a tracker tells a client that starts to track an entity where the entity was last *sent*, a rider's client ignores later corrections for a craft it controls, and the craft was then not ticked on that client, so neither was its rider. Fixed by putting a craft in its region before it is added (`ScenarioRun`) and moving one that is already in the level with the transfer's own procedure (`Transfer.relocate`).

The mechanism was shown from recordings: in the faulty sittings the client did not tick the player (`p_tick` flat), the craft was not in the client's ticking list and was drawn at its spawn point, 100,000 blocks from the server's. After the fixes every seated sitting of the later sessions ticked at 20 a second. **Product note** (not tested in the product): a rider whose client has no chunks under its craft cannot be ticked and cannot get them; the product's seating command places a player near where their view already is, so this was not met there, but `orbit` and `allocate` are how a craft enters a region and a craft already in the level that is orbited while a client is nearby has the hazard of 2.

## 9. CORE-02 hypotheses

**H6** (moving a craft and its occupants between regions, including across a restart, preserves identity and astronomical state exactly): **supported**, under the conditions tested. In every transfer the astronomical state was bit-identical and identity, seats and riders unchanged; across 140 restart cases and 2 real restarts nothing was duplicated, lost or jumped. Two qualifications: seats are preserved by the registry's records, not by Minecraft (it saves none and unseats everybody at an orderly stop); and what a client *sees* of a transfer is not exact (section 6). No case falsified it. The one case in which recovery would have had to remove a duplicate was not reachable (section 4).

**H7** (a region has a UUID of its own, never reused, though its anchor slot may be): **supported**. IDs survived every restart case and both real restarts with the same anchor and origin, retired IDs were not reused (checked by the invariant), and a freed slot was used again with a new ID in the GameTests. Regions turned out to need identity across restarts: the registry's records and the journal refer to them.

## 10. What happens with `/tp`, floating players and several craft (R5)

- `/tp` of a member craft: the manager puts it back by the end of the tick, its rider still seated. `/tp` of a seated player far away: vanilla unseats them, they belong to no region and the seat record is dropped.
- A floating player teleported belongs to the region where they are put. One moved between two regions 330 m apart changes membership once.
- Several craft: section 3. In `swarm` and `chain` all merges and splits fell due in one deterministic order with no craft in two regions; both were run in the session (steps 14 to 16), where `got` equals `expected`.

## 11. Not tested

More than four craft or more than two players; any region extent above 384 m; vertical separations beyond what the scenarios reach; a real remote client or a different view distance; `/tp` and the product's seating command with real clients (only GameTests); the projected criterion on `approach` in the game; recovery's duplicate removal; anything about what a pilot sees beyond what the person at the keyboard reported (their notes in the sessions are "fine" for steps 5–10, the flash in step 3, and "I see the craft again" in step 8).

## 12. How to repeat

From the repository root (see `prototypes/REGION-02/README.md`). In the author's sandbox Gradle runs through a wrapper script (`/tmp/claude-501/gw.sh`, which sets `JAVA_HOME`, a worktree-local `GRADLE_USER_HOME` and `--offline --no-daemon`).

    ./gradlew -p prototypes/REGION-02 test runGameTestServer
    python3 prototypes/REGION-02/tools/restarts.py --jobs 3
    python3 -m unittest discover -s prototypes/REGION-02/tools
    prototypes/REGION-02/tools/session.sh                   # the session, TEST-SESSION.md
    python3 -I prototypes/REGION-02/tools/analyze.py <session dir>
