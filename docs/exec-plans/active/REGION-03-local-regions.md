# Record how craft come to share a patch of Minecraft, and who resolves their collisions

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` must be kept up to date as work proceeds. It follows `PLANS.md` at the repository root.

Roadmap node: REGION-03 in `docs/roadmap.md` (type `design`, level `review`). The roadmap holds the node's status. The binding requirements are in `docs/tasks/REGION-03-local-regions.md` (the task spec, R1 to R11). Once approved, the copy on `main` is authoritative and this plan yields to it. The implementer edits neither the task spec nor the roadmap.

The implementer records the contract revision here, from `git log -1 --format=%H main -- docs/tasks/REGION-03-local-regions.md`:

Contract revision: (not yet approved)


## Purpose / Big Picture

Two players who fly to the same place in orbit should be able to meet: see each other's craft where it really is, come alongside, get out, click a seat in the other craft. Orbits are millions of metres across and move at kilometres a second, so Minecraft coordinates cannot follow them. The answer is a *region*: a patch of the space dimension that stands for the surroundings of one moving point in space. Craft in the same region are near each other in Minecraft exactly as they are in space.

Three prototypes have tried parts of this. After this work a reader can open `docs/decisions/REGION-03-local-regions.md` and learn when a region exists, when two craft come to share one and when they part, how they are moved without anyone noticing, what is saved, and which part of the mod decides what happens when two things touch. REGION-04 (the region manager), REND-06 (drawing), IMPACT-01 (collisions), DEPLOY-01 (stations) and TIME-03 (warp to an encounter) are then specified against that record. No product code changes here.


## Progress

- [x] (2026-12-23) Planning: read the three prototype reports, REGION-02's decision, transfer and recovery code, PERSIST-01's spec and code, CORE-02, CORE-04, CORE-07, DR-001, DR-003 and Minecraft's tracking code. Wrote and ran the study in `prototypes/REGION-03/`. Drafted the task spec and this plan.
- [ ] Requester approval (`space-agent REGION-03 approve`).
- [ ] Milestone 1: contract revision recorded; study re-run; facts this plan relies on checked.
- [ ] Milestone 2: decision record written.
- [ ] Milestone 3: `docs/architecture.md` updated.
- [ ] Milestone 4: walkthrough against the dependent nodes; candidate C1 committed.


## Surprises & Discoveries

- Observation: REGION-02's separate horizontal and vertical thresholds let a pair change region although its distance never changes. It can merge up to √(192² + 128²) = 230.8 m apart, but splits from 224 m if the separation is vertical, and an inclined orbit turns a separation upright and flat again every quarter turn.
  Evidence: study part B: on a polar orbit, pairs 224 to 230 m apart change region up to 8 times in two orbits. It needs an inclination above about 76°, so the band is narrow. With one distance there are no changes at any inclination.

- Observation: a coasting pair meets "within range, and predicted to stay for 20 s" at exactly one moment: a CORE-07 range entry whose exit is at least 20 s later. So the criterion needs no new kind of event (CORE-04's hypothesis HD).
  Evidence: study part F: 200 random passes, 86 merges, 200 agree to the tick with checking every tick.

- Observation: since PERSIST-01, a craft entity is made from its record and is not written to chunk files, and all records and the clock reach the disk together in one file. REGION-02's journal existed because its registry, the craft in chunk files and the clock could reach the disk in different orders.
  Evidence: `CraftEntity.saveAsPassenger` returns false for a managed craft; `docs/tasks/PERSIST-01-persistent-universe-state.md` R2, R4. REGION-02's 140 restart cases ran on code from before that.

- Observation: Minecraft tracks an entity for a player within 16 × (view distance) blocks *horizontally*, ignoring height, where the view distance is the smaller of the server's and the one the client asks for. In single-player the server's value follows the video setting while the game runs.
  Evidence: `ChunkMap.TrackedEntity.updatePlayer`, `ChunkMap.getPlayerViewDistance`, `IntegratedServer.tickServer` (1.21.1). REGION-02 §6.2 gives 144 blocks at view distance 10; the code's limit is 160.

- Observation: anyone below y −128 in the space dimension is hurt until dead, creative or not, and other entities are deleted. The craft entity is exempt because it does not run that code.
  Evidence: `Entity.checkBelowWorld`, `LivingEntity.onBelowWorld`; the comment in `CraftEntity.tick`; REGION-01 §6.

- Observation: a craft at the placeholder's full thrust (about 20 m/s²) that crosses a region of 320 m reaches 113 m/s, or 5.7 blocks a tick, more than the hull's 5-block height. A check of "do they overlap now?" once a tick can miss such a collision although both craft are in one region.
  Evidence: √(2 × 20 × 320) = 113; `CraftDesign` is 7 × 5 × 13 blocks.


## Decision Log

The proposed design is under "Plan of Work". This log says why the main choices were made.

- Decision: regions exist only where connected players are; flight regions are not saved.
  Rationale: REGION-02 gave every craft a region and saved them all. The architecture wants no Minecraft environment where nobody plays, and records now exist without regions. A region's content follows from the craft's states, so it can be rebuilt. Not saving it removes the journal, the recovery code and every inconsistent state they guarded against.
  Date/Author: 2026-12-23, planner.

- Decision: one transfer procedure (a jump of any length with the destination's chunks sent ahead); no near splits and no staged merges.
  Rationale: REGION-02 found the staged merge visible (its §6.2) and advised against it at range. Its near split saves about 11 ms of server time, but leaves two regions side by side in Minecraft, so craft of different regions appear next to each other where they are not. REND-05 could not make interaction right in that case. With every region 100,000 blocks from the next, the case cannot arise.
  Date/Author: 2026-12-23, planner.

- Decision: one distance between hulls instead of a horizontal and a vertical distance between centres.
  Rationale: see the first two discoveries; and the size of a craft then counts without a rule of its own.
  Date/Author: 2026-12-23, planner.

- Decision: the speed at contact, not membership of a region, decides which collision path owns a contact, and both paths act on the saved records.
  Rationale: who shares a region depends on who is online and on a server setting. If that decided the outcome, the same collision would end differently with nobody watching, or during warp, against CORE-04 §3.
  Date/Author: 2026-12-23, planner.

- Decision: no in-game prototype in this node. What no prototype has shown is marked as a hypothesis, mostly for REGION-04 to test.
  Rationale: each such point is cheap to test in REGION-04's own game tests and has a fallback that leaves the rest standing.
  Date/Author: 2026-12-23, planner.


## Outcomes & Retrospective

(To be written at completion: what the record settled, tiers used, candidates, requester interventions.)


## Context and Orientation

This repository is a Minecraft 1.21.1 / NeoForge mod about realistic spaceflight. `core/` is plain Java: orbits, frames and events, with no Minecraft. `mod/` is the game part. `prototypes/` holds experiments that are not in the product. `docs/decisions/` holds decision records.

**Positions.** A craft's truth is its astronomical state: position and velocity about a central body at a universe time (microseconds). In the space dimension (`spacemod:space`) its Minecraft position is `n = A + M (r − r_O)`, where `A` is the region's *anchor* (a Minecraft position), `r_O` the position of the region's *origin* `O(t)`, and `M` a fixed change of axes that puts ecliptic north upwards (CORE-02 §5 and §6; `core/src/main/java/spacemod/frames/RegionFrame.java`). Changing `A` or `O` changes only Minecraft positions.

**Words used below.** To *recentre* is to give a region a new origin so that its craft return near the anchor. To *merge* is to put everything in one region into another; to *split* is the reverse. A *transfer* is any of these. A *slot* is a place where an anchor may be put. The *view distance* `v` is the server's setting, in chunks of 16 blocks. *Chunks sent ahead* means that, in the tick of a jump, the player is sent the chunks at the destination before Minecraft next asks what the player can see; without that the client loses its own craft. An *entity* is Minecraft's object for a craft or player. A *record* is a craft's saved description (`mod/src/main/java/spacemod/universe/CraftRecord.java`), all kept in one file with the clock.

**What the prototypes found.**

- REGION-01 (`docs/decisions/REGION-01-shared-moving-region.md`): two craft share a region with fixed axes and a coasting origin; positions are exact on the server; a jump is invisible if each client shifts everything in the same frame ("coordinated jump").
- REGION-02 (`docs/decisions/REGION-02-region-convergence.md`): regions merge and split without changing any state. Jumps of about 100,000 to 200,000 blocks removed nothing from any client's view when chunks were sent ahead, at view distance 10. Its thresholds were 192 and 128 m to merge, 320 and 224 m to split. A criterion that craft must be predicted to stay near for 20 s avoids two useless transfers when a craft flies past.
- REND-05 (`docs/decisions/REND-05-distant-craft-rendering.md`): if every craft is drawn from its state (policy `single`), nothing moves on screen when an entity appears or disappears, so seeing no longer limits when to merge.

**What the product does today.** Each orbiting craft is its own region whose anchor is wherever the craft stands in Minecraft (FLY-01 R3). Two craft side by side in Minecraft may be on unrelated orbits. Records persist without entities, and players return to their craft (PERSIST-01). `core` finds events such as two craft coming within a distance (`core/src/main/java/spacemod/events/`), but nothing in the mod uses that yet (IMPACT-01 will).


## Plan of Work

Write `docs/decisions/REGION-03-local-regions.md` with the decisions D1 to D10 below, their evidence and rejected alternatives, then bring `docs/architecture.md` into line. The implementer may improve wording and fix errors found while checking, and records any change of substance in the Decision Log. A change to D1, D3, D6 or D8 that alters what players or later nodes get goes back to the requester.


### D1. Where regions exist (R1)

A flight region exists exactly while at least one connected player is in it, aboard a craft or floating. A player who comes to be in orbit without a region (by logging in aboard, by getting an orbit, or by leaving another region) joins an existing region if D2 allows, and otherwise gets a new one at a free slot. When the last connected player leaves, the region is reclaimed in the same tick.

Craft with no player near have no region, no entity and no loaded chunks; their records keep propagating. Such a craft joins a region when it comes near one by D2 and leaves it again without getting one of its own.

Slots are REGION-02's grid: 100,000 blocks apart, y 128, the free one nearest the centre first, never the centre cell itself. Reusing near slots limits the chunk files on disk.

A craft that is not orbiting has no astronomical position. It and players around it stay in the centre cell, the *parking area*, where coordinates are plain Minecraft. When a parked craft is given an orbit, players within 128 blocks go with it, keeping their offset, at rest relative to it. Without this rule the craft would vanish from in front of the person who typed the command.


### D2. When things share a region (R2)

An *occupant* is a craft with those aboard, or a floating player. The *gap* between two occupants is the distance between their centres less both bounding radii (a player's counts as 1 m), in any direction. With `v` the server's current view distance:

- merge distance `= max(16 v + 32, 96)` metres; split distance `= merge distance + 128`.
- Two regions merge, or a craft joins, when some gap between them is at most the merge distance and coasting on from the present states keeps it there for the next 20 s.
- Occupants whose gap is at most the split distance are linked. A region whose occupants fall into unlinked groups splits. A group without a connected player gets no region.

How each criterion counts:

- *Separation* and *size* are the gap. `16 v` is the farthest that Minecraft tracks an entity horizontally, so a craft at about your height that is near enough to be tracked is already in your region if it is staying. (One far above or below you can be within 16 v horizontally and still outside.) The 32 m are a margin for motion and for riders away from their craft's centre. The floor of 96 m keeps time to act at very low view distances and sets the contact bound in D8. At `v` = 10 this gives REGION-02's tested 192 and 320 m.
- *Projected motion* is the 20 s. A head-on pass above 20.8 m/s at `v` = 10 causes no transfer.
- *Acceleration* needs no rule of its own: the prediction starts from the present state every tick, so a braking pilot's craft joins as soon as it is slow enough. In the worst case studied, braking from 100 m/s at the last moment, that is 0.15 s before contact.
- *Capacity* is not limited. Refusing a nearby craft would make it untouchable, which is worse than a busy region. Four craft and 384 m are the most tried.

The view distance is read at every decision. Lowering it may split a region at once; that is an ordinary split. Checking every craft against ten regions directly costs about 0.3 to 0.5 ms a tick for 1,000 craft, so no spatial index is needed.

One limit follows for craft size: to click or board a craft its entity must be tracked, and Minecraft measures to its centre. A craft whose radius is more than about `16 v − 8` blocks cannot be boarded from its ends. ASSY-02 must respect this.


### D3. Moving between regions (R3)

There is one procedure, for every change. In one tick, before the level ticks: load the destination chunks; tell each affected client the jump; move craft, riders and floating players; bring every affected player's view up to date and send the chunks around each arrival; only then let the tracker look; then change the membership. This is REGION-02 §2 without its JOURNAL and COMMIT writes. Loading may hold the server for up to 2 s in the prototype's code; the longest whole transfer measured was 54.5 ms. A jump may have any length. REGION-01's limit of 128 blocks held because it did not send chunks ahead.

Membership of flight regions is held in memory only. If the server stops or is killed at any step, the universe file holds the craft's states and the clock of one moment and nothing about flight regions, so there is no half-finished transfer to recover. As players return, regions are made again by D1.

Every region change is decided at one point in the tick, after the clock has advanced and its events have been delivered: splits, then merges and joins, then reclaiming, then allocation, then recentring; regions in order of ID.


### D4. Origin and recentring (R4)

The origin is a coasting trajectory, not tied to a craft; for an anchored region it is the station's own. Anything meeting CORE-04's trajectory contract will do. All states are taken at the same instant. An occupant about another body is converted first through the nearest common parent (CORE-02 §3), so craft on either side of a change of central body can share a region; REGION-02's code treated them as infinitely far apart. A craft whose state cannot be computed (possible only deep inside a body, after an impact D8 should already have resolved, or beyond CORE-01's range) has no place in a region; REGION-04's spec says what is done with it. Axes stay fixed: no prototype, piloted flight included, needed them to turn.

A flight region is recentred when the mean of its occupants is more than 64 blocks horizontally or 32 vertically from the anchor, at most every 2 s. The new origin has their mean position and velocity. These numbers do not depend on the view distance: they keep Minecraft motion slow (a craft at 20 m/s² peaks at 51 m/s with a jump about every 2.6 s). An anchored region is never recentred.

Mixins disable Minecraft's damage and deletion below the world in the space dimension, so height does not limit a flight region. The dimension stays 384 blocks tall, which limits only blocks.


### D5. Identity and survivors (R5)

A region has a random UUID, never used again. A flight region's ends with it and is not saved. An anchored region is saved with its station and keeps its UUID, anchor and slot across restarts. This narrows CORE-02's H7: REGION-02 needed saved IDs only for its own registry and journal.

In a merge or split the region is kept by the anchored one, else the one with most connected players, then most craft, then the oldest, then the smallest ID. Two anchored regions never merge, since blocks do not move. A craft between two stations stays in the region it is in until it splits from it. No transfer changes a craft's ID, state, seats or riders.


### D6. Players, other entities and blocks (R6)

- *Seated players* go with their craft.
- *Floating players* are positioned by Minecraft; their astronomical state is computed from the region. Their sky comes from it too, replacing FLY-01's nearest craft within 128 blocks. At each save the universe file records the state of every player who is in a region and not aboard. On return they are put where that state has coasted to, as REGION-02 did, and get a region by D1.
- *Braking.* After a merge a floating player should keep pace with their own craft, but creative flight brakes them to rest relative to the region, and the craft drifts away (REND-05). Proposed: braking acts towards the velocity of the nearest craft within 32 m, else towards the region's rest. Not tried.
- *Other entities* (dropped items, mobs) belong to the nearest occupant's group, are shifted with it, and are deleted when the region is reclaimed. Not tried.
- *Blocks* cannot be placed in a flight region: a recentring would leave them behind, and the slot's next user would find them. They can in the parking area and in anchored regions.


### D7. Anchored regions

A deployed station's region is saved, keeps its slot, and has the station's trajectory as its origin. Its blocks never move, and visiting craft join it by D2. Chunks tick by Minecraft's ordinary rules. This remains a hypothesis (CORE-02 H8) for DEPLOY-01.


### D8. Which collision path owns which contact (R7)

One detector finds every contact between things that have a trajectory: CORE-07's schedule, whether or not anything is loaded, at any warp rate. It delivers a candidate once; IMPACT-01 confirms it on the hulls over the whole interval, not at tick ends. The relative speed of the two craft at the confirmed instant then picks the owner:

- *Craft or station against craft or station, faster than the slow limit:* the impact path. Destruction.
- *The same at or below the slow limit:* the slow-contact rule (stop, later damage or docking). It changes the velocities in the records. It needs no region, so two empty craft with nobody near get the same result.
- *Craft or station against a body:* the impact path always, until landing exists.
- *A player, item or mob against anything:* Minecraft alone. They have no trajectory and make no event.

The *slow limit* is IMPACT-01's to choose, up to 4.8 m/s (the least merge distance over 20 s); 3 m/s is proposed. Up to that bound, two craft that have coasted for the last 20 s and touch have been in one region for all of it, if a connected player is with either, at every view distance (study part D). If one has just been braking the time is shorter (D2), but they still share a region before they touch. So those present see an ordinary local contact.

Exactly once: there is one detector, the owner is a function of the event alone, and resolving it changes the records, which discards the predictions that involved them (CORE-04 W4). After a slow contact the bounding spheres still overlap, so CORE-07 reports no new entry; the slow-contact rule keeps checking the hulls, over each interval, until the spheres separate, and hands over to destruction if they touch again above the limit. Such a pair is not predictable, so warp ends (CORE-04 §6).


### D9. Hypotheses (R8)

Settled by the prototypes: CORE-02 H1 confirmed (fixed axes); H2 confirmed (coasting origin); H3 replaced by the coordinated jump with chunks sent ahead; H4 replaced by drawing from states (REND-05); H5 confirmed for several regions in one dimension, with D4's rule instead of a taller dimension; H6 confirmed; H7 narrowed by D5; H8 open. CORE-04 HD confirmed (study part F).

Still to be shown, each with a fallback:

- Jumps with chunks sent ahead are invisible at other view distances (REGION-04, at 2, 5 and 32). Refuted by a craft removed from its rider's client. Fallback: send more chunks ahead.
- With damage below the world disabled, players and craft behave normally at any height (REGION-04). Refuted by a client or lighting fault, or a lost entity. Fallback: a taller dimension, at the chunk cost REGION-01 measured.
- Braking towards the nearest craft keeps a floating player beside it through a merge (REGION-04). Fallback: accept the drift and document it.
- Dropped items and mobs survive a coordinated jump (REGION-04). Fallback: delete them at the jump.
- No capacity limit is needed (REGION-04, with at least eight craft). Refuted by a transfer or tick over its time budget. Fallback: a limit that merges the nearest first.
- `single` allows clicking and boarding (REND-06). Fallback `switch`: merges and splits stay out of sight only for craft apart horizontally, since tracking ignores height.
- Anchored regions work as in D7 (DEPLOY-01).


### D10. Consequences (R10)

- *REGION-04* builds D1 to D6. Its spec must supersede FLY-01 R3 (each craft its own region) and the association in R5, and the parts of PERSIST-01 that tie an orbiting craft to a Minecraft position: R2 (an entity whenever the chunk at the record's position is loaded), R4 (the same position after a restart) and R9 (`Position`). It adds floating players and anchored regions to the universe file, which needs a new `Format`. Its "restarts during a transfer recover" is met by D3 and still needs tests that kill the server at each step.
- *REND-06* may rely on regions never being neighbours in Minecraft.
- *IMPACT-01* builds D8.
- *TIME-03* watches CORE-07's range entry at the merge distance, plus a lead of its own.
- *DEPLOY-01* tests D7 and what two nearby stations need. *ASSY-02* takes the size limit of D2. *SYS-04* owns spacewalks and may replace D6's rule for floating players.


### Rejected alternatives to record

A region for every craft, and saving flight regions with a journal (REGION-02). Near splits and staged merges. Separate horizontal and vertical thresholds. Thresholds fixed at the values for view distance 10. Merging without the 20 s criterion. A limit on members. An origin that follows a member (REGION-01), including for a lone craft under long thrust: it would save the jumps, but carries floating players along. Drifting instead of jumping (REGION-01). Rotating axes, or a constant rotation for each region (REGION-01 §6). A 4,064-block-tall dimension. Membership deciding who resolves a contact, or a local overlap test once a tick, which can miss (see Surprises).


## Concrete Steps

Work in the node's worktree root, on branch `node/REGION-03-region-interaction-collision`.

**Milestone 1, evidence.** At the end, every fact the record will cite has been checked by the implementer. Record the contract revision above. Run:

    prototypes/REGION-03/run.sh

Expect the output in `prototypes/REGION-03/README.md`, in about 15 seconds; only the timings in part H may differ. Check each statement under "Surprises & Discoveries" and each prototype result quoted in D1 to D10 against the file it names. The Minecraft classes are in the archive `~/.gradle/caches/neoformruntime/intermediate_results/applyNeoforgePatches_*_output.zip`; extract only the files needed into a temporary directory, and do not commit them. If a fact is wrong, correct the design here first and log it.

**Milestone 2, the record.** Write `docs/decisions/REGION-03-local-regions.md`, at most about 300 lines: context; the decisions in the order above; a table of thresholds at view distances 2, 4, 10, 16 and 32 from study part A; a table of contacts and owners; hypotheses with test, refutation and fallback; rejected alternatives; consequences by node; where it departs from REGION-02's recommendations and why. Cite evidence with its conditions (view distance 10, two players, one machine). Put no status line in it.

**Milestone 3, the architecture.** In `docs/architecture.md`: replace the "Local regions (hypothesis...)" part of §5 by the decisions in brief with a link, keeping the anchored-region entry as a hypothesis; in §7 say that contact speed decides the collision path and that merging uses the gap and the 20 s prediction; in §9 say that anchored regions are preserved by a restart and flight regions rebuilt; in §14 remove the entry on regions. Change nothing else.

**Milestone 4, walkthrough and candidate.** Read the roadmap rows of REGION-04, REND-06, IMPACT-01, DEPLOY-01, DEPLOY-02, TIME-03 and ORB-03, and check that each could be specified from the record without having to choose a rule it should have given. Fix what is missing. Then run:

    tools/harness/check-invariants REGION-03
    git diff --stat main -- core mod acceptance docs/roadmap.md

The second command must print nothing. Commit `REGION-03: candidate C1`, whose message names the contract revision, says where the record meets R1 to R11, gives the commands and results, lists the open hypotheses, and passes on any suggested roadmap change.


## Validation and Acceptance

The requester reads the record. It succeeds if these questions can be answered from it alone: What happens in Minecraft when an empty craft drifts past a player's at 1 m/s, and at 50 m/s? What is on disk if the server is killed while two regions merge? On a server with view distance 5, how far apart are two craft when they come to share a region (112 m between hulls)? Two empty craft bump at 1 m/s with nobody online: what happens, and does it differ from the same bump with someone aboard? A player floats beside a craft and logs out for an hour: where are they when they return?

There is no product behaviour to test. `./gradlew build` is not affected, since nothing under `core/` or `mod/` changes.


## Idempotence and Recovery

Every step edits documents or runs a study that writes only to a temporary directory, so all can be repeated. Commit after each milestone; to resume, read `Progress` and continue from the first unchecked entry.


## Artifacts and Notes

The thresholds, from study part A:

    view  2: tracked to  32, merge  96, split 224, head-on pass merges below 11.2 m/s, slow contact covered to  4.8 m/s
    view 10: tracked to 160, merge 192, split 320, head-on pass merges below 20.8 m/s, slow contact covered to  9.6 m/s
    view 32: tracked to 512, merge 544, split 672, head-on pass merges below 56.0 m/s, slow contact covered to 27.2 m/s

REGION-02's scenarios merge and split under the new rule at view distance 10 as they did in the prototype, except `flyby`, which now causes nothing, as intended (part C).


## Interfaces and Dependencies

No code interface is fixed here. The record names the existing types REGION-04 should build on: `spacemod.frames.RegionFrame` (the mapping), `spacemod.trajectory.Trajectory` (what an origin is), `spacemod.events.EventSchedule` (ranges and contacts), and the transfer order in `prototypes/REGION-02/src/main/java/region02/Transfer.java`. The study needs only Java 21.


Revision note (2026-12-23): first version, from planning.
