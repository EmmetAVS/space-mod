# REGION-04 acceptance suite — freeze record

Suite revision: acceptance/REGION-04/v18
Contract revision: 9fc8689675ed8b4921fb44ef2168299cc4c445e5

- Node: REGION-04 (local-region manager). Spec: `docs/tasks/REGION-04-local-region-manager.md`,
  with the contract documents it lists. Verification level V1.
- Tag `acceptance/REGION-04/v18` on commit `85caeb854f86e7b039574a70e9c3b3db02d10318`.
  v17 is tag `acceptance/REGION-04/v17` on `3af78d18320d2e8858cf47c17c1466b99c08e6e6`.
  v16 is tag `acceptance/REGION-04/v16` on `a697247b50aa359cfa28eacbd01e2f01547b243d`.
  v15 is tag `acceptance/REGION-04/v15` on `c43e3ee28a53dff11d2c2e8a38758947b18bd154`. **It is void**: it was
  frozen with v14's manifest by mistake. v16 is the same with the manifest put right. Nothing was evaluated with v15.
  v14 is tag `acceptance/REGION-04/v14` on `aa5bec327a91a0560b399320258852f2e2c74c4d`.
  v13 is tag `acceptance/REGION-04/v13` on `081533c6854709ee046bca0befedbe2ecd704708`.
  v12 is tag `acceptance/REGION-04/v12` on `9affca7d746c4d16d8e4c09f30f01d37609be713`.
  v11 is tag `acceptance/REGION-04/v11` on `0f0821c9ae3b555a8b3f0332d1beaab80a7e06b3`.
  v10 is tag `acceptance/REGION-04/v10` on `baded7451f54a4f1bc07e01fe5af5d798c5938a8`.
  v9 is tag `acceptance/REGION-04/v9` on `ea5a99b5b712fe4aef12e8a6101338b7de817aa3`.
  v8 is tag `acceptance/REGION-04/v8` on `7af6caa93acf62898d59d9ba22658545ddfe8a4a`.
  v7 is tag `acceptance/REGION-04/v7` on `3fba4a9fbc70fb63e5038ef541eed5845d20ebc1`.
  v6 is tag `acceptance/REGION-04/v6` on `93dc33825003d15785dac07d026761c77d696012`.
  v5 is tag `acceptance/REGION-04/v5` on `402b56cf044c19d68986e48f25233182fe56b7ac`.
  v4 is tag `acceptance/REGION-04/v4` on `004eed4fad9bd7ede5d567105e89f078cef4ad11`.
  v3 is tag `acceptance/REGION-04/v3` on `e47c8a97d14eadb0d5f95113e95bcb8005c245cc`.
  v2 is tag `acceptance/REGION-04/v2` on `470ae94b22202410b347e77cf63a3af86ea037ef`.
  v1 is tag `acceptance/REGION-04/v1` on `1db4a692fb848bf1772aaa9a6f1d1714bd5eed01`.
- Sources: `acceptance/region04/` (31 files). The shared `acceptance/build.gradle.kts` is unchanged;
  the suite adds its tasks by init script.
- Manifest: `acceptance/REGION-04.MANIFEST.sha256`, SHA-256 of the manifest file
  `3410053220da19d442d37e65acd5e68ae6b214510f6eea4f55cdcb083501dea9`.
- v1 was frozen by the verification agent (session verify-REGION-04) before any candidate existed;
  v2 to v5 after earlier versions had run on candidate C1, v6 after v5 had passed C5,
  v7 after v6 had failed two cases on C7, and v8 and v9 for the contract revisions of 2026-12-25,
  each before any candidate for it existed, v10 after v9 had failed two cases on C8 (below),
  v11 for the contract revision of 2026-12-26, before any candidate for it existed, v12 after C9 had passed
  v11 with a fault that v11 does not cover, v13 after C10 had passed v12 and the requester's own session had
  found two faults that v12 does not cover, before C11 existed, v14 after
  v13 had failed one case on C11, v16 after C11 had passed v14, and v17 after C11 had failed
  v16 and C12 had been committed, before anything was run on C12, and v18 after v17 had
  failed one case on C12 by a fault of the suite (below).

How to run it, and how it observes the mod: `acceptance/region04/README.md`.

## Contract revision

The suite was written from `07acada5c678b8cdfa0a07256f04f420ddab2e1d`, and "the contract revision" below
and in its sources means that one. It is also the build that the suite uses as the earlier one.

Four things have changed since, the first two in v8, the third in v9 and the fourth in v11:

- `a830d6b` approved **CR-1**: R4 has exceptions for a shulker that rides nothing and for a boat that a
  player drives, and R5's keeping pace has a limit when server ticks are late.
- **CORE-14 is `done`** (`470d164`). The notes that `b0e576f` put into CORE-02's record, FLY-01 and
  PERSIST-01 are therefore in force: coasts are `Coast`'s and not `HopCoast`'s, time alone never replaces a
  saved orbit, and the clock runs to 2^62 µs. REGION-04's spec reaches these through its contract documents:
  R7 (a structure "coasts like a craft's (PERSIST-01 R3)"), R5, R6 and R10 (`Trajectory`, `Clock`).
  A candidate has to contain CORE-14, and v8 and v9 do not compile on one that does not.
- `55282d5` approved **CR-2**, after the review in `docs/decisions/REGION-04-cause-review.md`: in R4 a lone
  shulker's velocity changes as its region's origin's does, "with whatever rides it"; in R6 a left one comes
  back within half a block of its place along each axis, with the origin's velocity. A slow mob gets no
  exception.
- `9fc8689` approved **CR-3**, after the same review was extended: what its type keeps on the block grid (a lone
  shulker, an item frame, painting or leash knot) may be displaced only by a transfer into a region that was
  already there or that has a structure, and when it comes back after being left. At a recentring, and at a split
  into a region without a structure, it keeps its place within 1 cm. A velocity that Minecraft itself brakes or
  steers gets an exception.

## Changes in v2

The first run of v1 on C1 (`e696a1c`) failed 13 of 199 cases. Four failed because the machine slept
during the run (`pmset -g log`), which is not a fault of the suite. The other nine led to the
corrections below (policy §2 item 6). Each rests on the contract or on a check that does not use the
candidate; the control build is the one the suite makes from the contract revision, before REGION-04.

| Fault in v1 | Evidence | Correction |
| --- | --- | --- |
| Mock players sent no position while standing still, so one was never sent a stationary craft whose chunk reached it after its last teleport (4 `PreservationTest` cases). | Control build: a mock player 10 m from a parked craft was told of no entity with the v1 harness and of the craft with the v2 harness. | The harness reports a still player's position every 20 ticks, as a client does. |
| `CommandTest` waited for every chunk to unload with the game frozen. | Control build: 625 chunks stayed loaded 400 frozen ticks after the last player left, and none 400 unfrozen ticks later. | The case unfreezes before it waits. |
| `KillTest` merge and join placed the added craft from the state the first craft had before a restart. A tick runs before the clock stops, about 377 m of orbit (3 cases). | Arithmetic: 7546 m/s for 0.05 s; the merge distance there is 96 m. | The added craft is placed from the present states. |
| `membersAboutDifferentBodiesShareARegion` asked a craft about the Sun to join one in low Earth orbit. It does not feel the Earth's gravity, so it does not stay within the merge distance for 20 s (R2). | Arithmetic: 8.1 m/s² for 20 s is about 1.6 km. | The same case 100,000 km out, where the drift is 8 m. |

The README also says to keep the machine awake during a run.

## Changes in v3

v2 failed 7 of 200 cases on C1. Five were faults of the suite:

| Fault in v2 | Evidence | Correction |
| --- | --- | --- |
| `Space.convert` gave `fromAncestorFrame` its two bodies in the wrong order (`membersAboutDifferentBodiesShareARegion`). | The exception comes from `core`, which the candidate does not change. | The order; a self-check converts a state there and back. |
| `PreservationTest` measured a rider summoned with the game frozen, which was still at its vehicle's feet (4 cases). | Control build: the rider was at the vehicle's height while frozen and 0.8687 m above it after a tick. | Two ticks run before the states are taken. |

The other two failed now and then, so each got a case that repeats its sequence 20 times. **Both were
added after seeing C1 fail that way.** They ask only for what the contract already says:

- `KillTest.aStopFinishesAfterPlayersCameAndWent`: R11, a stop finishes. The control build finished 80
  of 80 such stops.
- `PlayerTest.joiningAgainWorksEveryTime`: R5, whoever joins again is at their place within 100 ticks.

## Changes in v4

The two ticks that v3 added to `PreservationTest` let its craft coast about 750 m, and the case then
placed its linking craft from the state before them, out of reach of a merge (4 cases). They are now
placed from the present state. The evidence is the arithmetic: 7546 m/s for 0.1 s. No other file of the
suite but the manifest changes.

## Changes in v5

`PreservationTest` compared the velocity that Minecraft stores for a rider (4 cases). The spec counts a
rider as part of the thing it rides, and on the control build a chicken's stored velocity was 0 while
that of the pig under it was 0.01 blocks per tick. A rider's velocity is now its vehicle's; its
position, and that it still rides, are checked as before. Only this file and the manifest change.

## Changes in v6

v5 created things only with `/summon`, or from saved files, where chunks were loaded or loading. The
implementer reported that C5, which v5 had passed (R004), did not move or save a thing created where no
chunk was loaded, and asked for the coverage to be checked. It was missing. R6 asks for it: "Everything
that is a thing in `spacemod:space`, in a region or not, is saved in the universe file", and R4 and R6
that a transfer neither loses it nor changes its state. `UnloadedTest` adds 4 cases, written before C6
was committed:

- a player teleports and throws an item in the same tick, six times, with a recentring each time;
- items 200 and 700 blocks from anyone while the region is moved twice, then visited;
- items 400 blocks from anyone and in the parking area: saved at once, after a transfer, when the region
  has ended, and there once after a kill and after a stop.

Each case fails if the place was loaded after all. **Check on C5**, with the final cases: the second and
third fail (3 of 4 cases), with items missing from the universe file, and one 5 m off, which is the sum of
the two moves of the region. As a control, the same cases with the places loaded first pass on C5, 4 of 4.
The throwing case passes on C5 either way: there the chunk came in time.

Trials before the freeze had faults of the cases themselves, which the control showed: the region's record
read after a transfer, a throw beyond the split distance, and a round begun within the recentring interval.

## Changes in v7

v6 failed 2 of 207 cases on C7 (`1a0c520`). Both cases asked for something the contract does not:

| Fault in v6 | Ground in the contract | Correction |
| --- | --- | --- |
| `RuleTest.inAnEvenSplitTheSmallestIdStays` compared the IDs of the players in the craft's seats as well as those of the craft. | R2: a region's *members* fall into groups, and "the group with the smallest craft or player ID as text" stays. Terms: a member is "a craft, floating player, structure or left group", and a floating player is one "not in a craft seat". A seated player is no member, so their ID does not count. | It compares the craft IDs. |
| `StructureTest.twoStructuresNearEachOther...` waited until B's region was the structure's, which also held while both were in none, and went on too early. | R2: such a change happens "within 100 ticks". The case has to wait for a region. | The wait asks for one region that is not `none`. The same is asked in 7 like waits of `StructureTest`, `PlayerTest`, `ThingsTest` and `WaitingTest`, which makes them stricter. |

Both faults were in v1 to v6. They showed only now and then: the first needs both craft IDs, which are
random, to be greater than player A's (`b76d4ad3...`), about 1 run in 12, and fails in half of those;
the second needs the structure's region to end before B is placed beside it.

**The first correction was made after seeing the candidate fail.** Its ground is the spec's definition of
a member. Someone may still read "player ID" as any player's: which of two equal regions keeps its ID
changes nothing that a player sees, and the report on C7 names it for the requester.

No case was added or removed.

## Changes in v8

v8 follows the contract revision `a830d6b` and CORE-14 (above). 20 cases more, none removed.

| Change | Ground |
| --- | --- |
| `KindsTest`, 2 cases: 13 kinds of things, among them a shulker that rides nothing and one that rides a minecart, through three recentrings, a merge and a split. 1 cm and 1 cm/s for all but the first shulker, which may move half a block (and 1 cm) along each axis and whose velocity v8 measured but did not judge. The merging regions move at 0.71 m/s relative to each other, so that the transfer changes every thing's Minecraft velocity. | R4, first bullet, with CR-1. R005 measured this outside the suite, which had no case for it. |
| `KindsTest`, 4 cases: a boat with a driver and a pig in it, still and moving, with packets that take 0 and 3 ticks each way, while the region is recentred. It goes back by no more than was under way, by nothing if it was still, and never sideways or forwards. | R4, first bullet, with CR-1. |
| `CoastTest`, 3 cases: a craft, a structure, an absent player and a left group whose orbits were saved 400 days and 1,000 years ago, and with the clock at its limit. Saved orbits are kept bit for bit, states are `Coast`'s, and who comes back is where the orbit leads. | CORE-14 R4, R5 and R7. |
| `FileTest`, 5 kinds of invalid file: a clock below 0 or above 2^62, and a trajectory of a structure, player or left group later than the clock by more than 50,000 µs. Every file the mod writes is checked for the same. | PERSIST-01 R9 with CORE-14 R7. |
| Expected states come from `Coast`. | CORE-14 R5. |
| The harness counts experience orbs among what a client was told of. Minecraft announces them with a packet of their own. | Found while writing `KindsTest`; no earlier case used an orb. |
| `SelfCheckTest`, 6 cases for the above. | |

**Validation.** No candidate for this contract exists, so the cases ran on C7 (`1a0c520`), in the evaluation
copy, with the one call of `Coast` put back to `HopCoast`, which C7 has. These are not results for C7.

- `KindsTest`: 6 of 6 pass. The lone shulker moved by up to 0.65 m in all (within half a block along each
  axis), every other kind by 0.0000 m and 0.0000 m/s. The moving boat went back by 0.06 m of 0.24 m allowed, and by 0.78 m
  of 0.96 m; without a transfer it went exactly where it was steered.
- `CoastTest`: 3 of 3 **fail**, as they should without CORE-14: C7 replaces the saved orbit after 30 days and
  refuses a clock above 2^53. As a control, the same case with orbits saved one day ago passes.
- `FileTest`: 62 of 62 pass.
- The 13 classes besides these and `PerformanceTest`, which was not run again: 155 of 155 cases pass.
- On `main` at `470d164`, with CORE-14 and without REGION-04, the suite as frozen compiles and
  `SelfCheckTest` passes, 58 of 58.
- Not exercised by any run: `CoastTest` beyond its first checks at 1,000 years and at the clock limit.

## Changes in v9

v9 follows the contract revision `55282d5`. 4 cases more, none removed.

| Change | Ground |
| --- | --- |
| `KindsTest`, the two cases of v8 for all kinds: the lone shulker's velocity is now judged. It has to change by what the origin's does, within 1 cm/s. A second lone shulker, with a chicken on it, is added. | R4 with CR-2. |
| `KindsTest.aPlayerOnALoneShulkerMovesWithIt`: the same for a player who rides one, through a recentring that changes the origin's velocity by 0.6 m/s; they still ride, and nothing is removed from a client. | R4 with CR-2, "with whatever rides it". |
| `KindsTest.aSlowMobKeepsItsVelocityAfterATransfer`: seven mobs, one of them with AI, an armour stand, an orb and a minecart are at rest when a recentring changes the origin's velocity by 0.04, -0.03 and 0.05 m/s. 40 ticks later each still moves by that, within 1 cm/s, and is where that takes it. | R4, 1 cm/s, and CR-2: "The small velocity of a mob ... gets no exception: this node is to keep it". |
| `ThingsTest.aLoneShulkerComesBackOnTheBlockGridAtRestInItsRegion`: left with a chicken on it, for 3,000 ticks. | R6 with CR-2. |
| `KindsTest.aFixedItemFrameKeepsItsPlace`: an item frame and a glow item frame that a command made with `Fixed:1b`. | R4, 1 cm. See below. |

**Hanging things.** v8 left these out so that the requester could decide first. The contract has changed since
and still has no exception for them, and neither CR-2 nor the cause review names them, so R4's 1 cm holds for
them as for any thing. The case covers the only ones that last in open space. Paintings, leash knots and other
item frames are not covered: away from a structure Minecraft removes them within seconds for want of a block
behind them, and at a structure a transfer does not move them.

**Validation.** As for v8, on C7 (`1a0c520`) with `Coast` put back to `HopCoast` in the evaluation copy. C7 is
older than CR-2; these are not results for a candidate.

- `ThingsTest`: 7 of 7 pass. `KindsTest`: 7 of 9 pass.
- `aSlowMobKeepsItsVelocityAfterATransfer` **fails**, as it should without the fix that CR-2 asks for: every
  mob and the armour stand stopped, and was 0.14 m from where it should have been after 40 ticks. The orb and
  the minecart, which Minecraft does not stop, kept their velocity, so the case can be passed.
- `aFixedItemFrameKeepsItsPlace` **fails**: moved by 0.88 and 0.82 m. An armour stand beside them did not move.
- Two mistakes of the new cases were corrected before the freeze: a zombie, which a peaceful world removes, and
  the ridden shulker missing from the list of exceptions.
- Not run again: the other classes, whose sources are v8's. v9 as frozen, with `Coast`, was not compiled; the
  file that uses it is v8's, which was.

## Changes in v10

v9 failed 2 of 231 cases on C8 (`7bd25cf`). One was a fault of the suite:

| Fault in v9 | Evidence | Correction |
| --- | --- | --- |
| `KindsTest.aSlowMobKeepsItsVelocityAfterATransfer` wanted mobs made with `NoAI` to have moved 40 ticks after the transfer. Minecraft never moves a mob without AI, whatever its velocity. | Control build, before REGION-04: a pig, cow, villager and bee with `NoAI` and a velocity of 1.2 m/s had not moved after 40 ticks and still had that velocity. A pig, cow, bee, wolf, chicken and villager with AI, and an armour stand, had moved as it says. No contract document asks more. | The mobs have AI. Of one pig without AI only the velocity is asked. |

**The correction was made after seeing the candidate fail.** The case is stricter for mobs with AI, which v9
had only one of. The validation of v9 on C7 did not show the fault, as the case fails there for the velocity,
before it looks at places. No case was added or removed and no other source changed.

## Changes in v11

v11 follows the contract revision `9fc8689`. 231 cases as before: none added or removed, two renamed.

| Change | Ground |
| --- | --- |
| `KindsTest`, the two cases for all kinds: at a recentring and at a split the lone shulkers now have to keep their place within 1 cm, where v10 allowed half a block. At a merge they may still move by half a block, and what hangs on a block by a block. Two `Fixed:1b` item frames are added to both cases, a painting and a leash knot to the merge and split. | R4 with CR-3. |
| `KindsTest.whatHangsKeepsItsPlaceWhenRecentred` (was `aFixedItemFrameKeepsItsPlace`): a painting and a leash knot too, measured before Minecraft removes them. | R4 with CR-3. |
| `KindsTest.aPlayerOnALoneShulkerMovesWithIt`: 1 cm for the place of shulker and player, as it is a recentring. | R4 with CR-3. |
| `ThingsTest.whatIsOnTheBlockGridComesBackOnIt` (was `aLoneShulkerComesBack...`): a `Fixed:1b` item frame is left too. It comes back within a block of its place along each axis, with its velocity in the group. | R6 with CR-3. |
| `PreservationTest.recentring` wanted the anchor unchanged by a recentring. It now asks for an anchor within 1 block of the cell's centre, and for the mean of craft and player to be at it within 2 cm (v10: 1 m from the old one). | R3: "anchored within 1 block of the centre of its cell", and the origin becomes the mean. v10 asked for more than R3 does, and would have failed a candidate that chooses the anchor as CR-3 expects. |

In the merge case a recentring follows the merge at once. It adds nothing on a candidate that meets CR-3, so
the limits are those of the merge alone.

No case asks for the slow velocity of a mob on the ground or in fluid, a listed type, the Ender Dragon or the
Wither. None did before.

**Validation**, on C8 (`7bd25cf`), which is older than CR-3; these are not results for a candidate. The other
classes, whose sources are v10's, were not run again.

- `PreservationTest` 5 of 5, `ThingsTest` 7 of 7 and `SelfCheckTest` 58 of 58 pass. The left frame came back 0.92 m
  from its place along one axis.
- `KindsTest`: 5 of 9 pass. The four that **fail** are those that CR-3 makes stricter: shulkers and hanging
  things moved by 0.47 to 0.88 m at a recentring, and frames by 1.2 m in the merge with the recentring after it.
- Two controls with temporary copies of the cases, which are not in the suite. With every move a whole number of
  blocks, C8 passes the recentring, hanging and merge and split cases, so they can be passed. With the merge's
  limits set to 2 m, C8 reaches the split and fails there, as it should: frames moved by 0.83 m.

## Changes in v12

C9 (`7866e8b`) passed v11, 231 of 231, but reading its change showed that a recentred region can be anchored
1.48 blocks from the centre of its cell (F7 in report R007). v11 did not look at that:

| Fault in v11 | Ground in the contract | Correction |
| --- | --- | --- |
| The two checks of the anchor, one there since v1, took 1 block along each axis. | R1: "anchored within 1 block of the centre of its cell at y 128". R4 and R6 say "along each axis" where they mean it. | `RuleTest` and `PreservationTest` check the distance, and so does `KindsTest` for the new region of a split. |
| No case recentred a region by a move that gives the worst anchor. | The same. | `RecentreTest.aRecentredRegionIsAnchoredAtTheCentreOfItsCell`: six moves with different fractions of a block. |

**This was found on a candidate, and makes the suite stricter.** The ground is the wording of R1, which has not
changed. 1 case more, none removed.

**Validation** on C9: `RuleTest` 17 of 17, `PreservationTest` 5 of 5 and `KindsTest` 9 of 9 pass. `RecentreTest`
passes 5 of 6: the new case fails, as it should, for two of its six moves, at 1.483 blocks. The other four are
within the limit. The other classes, whose sources are v11's, were not run again.

## Changes in v13

C10 (`745347d`) passed v12, 232 of 232 (R008). The requester's session on it then found two faults, which the
messages of the node branch's commits after C10 name. v12 could not see either: it freezes the game around a
transfer, so nothing moves while it looks, and it asks what a client is told of only at rest. `SeenTest` adds
3 cases, in which the game runs. None is removed.

| Case | Ground |
| --- | --- |
| `whatMovesGoesOnEvenlyThroughTransfers`: an item, minecart, boat, armour stand and a second craft move at about 2 m/s through four recentrings. The way that Minecraft's packets tell a client in the region has to be the way they went, within 1 cm. | R4: a transfer changes nothing but the place, a thing's by at most 1 cm, and "is not seen". |
| `ridersComeIntoViewAndGoWithTheirCraft`, 2 cases: two craft in one region pass each other at 4 m/s, along x and along z, at view distance 2. No client has a craft without its riders, or a rider without their craft, for more than 2 ticks. | VEH-02 R7: "Other riders are drawn in their seats and tilted with their craft". The spec keeps what it does not change (R13). |

The harness now also logs what Minecraft's packets tell a client of an entity's place. It does not read the
mod's payloads; the README says what that leaves open. The 2 ticks are the suite's choice.

**This was found on a candidate, and makes the suite stricter.** The contract has not changed.

**Validation** on C10, which has both faults:

- `SeenTest`: 0 of 3 pass, as it should. Every thing and the craft were told 0.088 and 0.102 m too far in the tick
  of a transfer, which is what each moves in one tick; before the first transfer the error was at most 0.0002 m.
  A client had one of craft and rider for 8 ticks along x and 20 along z.
- `PreservationTest` 5 of 5 and `SelfCheckTest` 58 of 58 pass with the changed harness.
- No build was there on which `SeenTest` should pass. That the error is 0.0002 m before a transfer, and exactly
  one tick's way after it, is the evidence that the first case can be passed.
- Mistakes of the new cases corrected before the freeze: the clock ran while craft were placed, a player was
  seated from another dimension, and a transfer's shift was applied one tick late.

Not covered: the same through a merge or split, and a boat or craft that a player steers.

## Changes in v14

v13 failed 1 of its 3 new cases on C11 (`789d136`); its other cases were not run there. It was a fault of the suite:

| Fault in v13 | Evidence | Correction |
| --- | --- | --- |
| The mock client of `whatMovesGoesOnEvenlyThroughTransfers` ignored the mod's own message of a transfer. C11 says in it from which place Minecraft's next step of each entity counts, and v13 counted from another. Things that Minecraft reports only every few ticks were then off by up to 3.7 m, and the craft, which it reports each tick, by 0.0002 m. | The contract does not say which packet tells a client where a thing is, and v13's README named this as a way to fail without a fault. The mod's client sets Minecraft's decoder to that place (`ClientShift`), so a real one adds up the right way. | The mock client does the same. The place in the message is itself checked, to the same 1 cm. |

**The correction was made after seeing the candidate fail**, and by reading its code, as the message is not
contract. That it does not hide the fault that the case is for was checked on C10, whose message has no such
place: `SeenTest` still fails 3 of 3 there, by the same 0.088 and 0.102 m, and 8 and 20 ticks. On C11 it passes 3
of 3, and every thing is told within 0.0003 m. No case was added or removed.

## Changes in v16

C11 (`789d136`) passed v14, 235 of 235. Its message names a limitation that the contract does not grant: "A
structure begun by a console command, after a tick's movement, offsets things by one tick of the change of
velocity". C8, C9 and C10 name it too; R008 passed C10 and only listed such limitations as not measured. The
suite could not see it: every case that places a first block has the game frozen, and the harness runs its
commands between two ticks.

| Case | Ground |
| --- | --- |
| `StructureTest.aThingKeepsItsStateWhenAStructureBegins`, 3 cases: the first block is placed beside a craft moving at 1.6 m/s, with the game frozen, by the harness between two ticks, and by a line typed at the server's console. | R4: at a transfer a thing's state changes by at most 1 cm and 1 cm/s. "Transfer" is any change of the anchor or origin (Terms), and the first block changes both, "by whatever means" it appears (R7). |

**This was found on a candidate, and makes the suite stricter.** The contract has not changed. No other case and
nothing in the harness was changed.

**Validation** on C10, whose code for this is the same as C11's: the frozen and the between-ticks case pass, with the
item 0.0000 m off, and the console case fails with 0.0800 m, which is 1.6 m/s for one tick. A first form of the
case had only the first two and so passed; the harness hid the fault from it.

Not covered: a first block that something places while entities move, such as a falling block that lands.

## Changes in v17

Report R009 said of F8 that a floating player is displaced as a thing is, by reading, and measured only the thing.
C12, which mends F8, states that no test runs this for a player. R4 names both.

| Case | Ground |
| --- | --- |
| `StructureTest.aFloatingPlayerKeepsTheirStateWhenAStructureBegins`, 2 cases: the first block typed at the console beside a craft moving at 1.6 m/s, and the same without a block as the control. | R4: at a transfer a floating player's state changes by at most 1 cm. |

A mock player does not go on in space after a transfer, as a client does, so the game is frozen in the very tick in
which the structure begins. For that the harness has a new request, `console`, that hands the server's console two
lines at once. The velocity is printed and not judged: the client applies it.

**Written after reading C12's change and before running anything on C12.** It makes the suite stricter. The contract has
not changed, and no other case was changed.

**Validation** on C11: the control passes with 0.0000 m, and the case fails with 0.0800 m, as the thing does.

## Changes in v18

v17 failed one case of 240 on C12, `PreservationTest.mergeAndSplit` at view distance 32: "position of <craft> in its
region", 318 blocks off along x. The fault is the suite's.

- **Evidence**, the server's log of that run. The suite reads a craft's record and its region's record by two commands,
  each in a tick of its own. The craft's was read in tick 283 and the region's in tick 284. In tick 281 the region's
  anchor was -100000.400 and in tick 284 it was -100000.240, so the region was recentred in between. The 318 blocks are
  that recentring: from the mean of the first two members (122 blocks) to that of all five (440).
- **Why it may happen then.** The last recentring was before tick 227 and the interval is 40 ticks (R3), so another was
  due from about tick 267. It waits for the chunks it needs (R4). The machine's load average was about 40.

| Correction | Ground |
| --- | --- |
| `assertPlaced` and `stateOfThing` read the region before and after, and read all again, at most five times, if its anchor or origin has changed. | "Both states at the same instant" (Terms). |

No tolerance and no case was changed. A craft or thing that is not at its place while its region stays as it is still
fails. **The correction was made after seeing C12 fail**; the whole suite is run again with it.

## Coverage

Numbers are the spec's acceptance criteria. 240 cases.

| Criterion | Requirements | Classes (cases) |
| --- | --- | --- |
| 1 preservation | R4, R5 | `PreservationTest` (5): merge and split at view distances 2, 5, 10, 32, recentring; `KindsTest` (9): kinds of things, a slow mob, a ridden shulker, hanging things, a driven boat |
| what a client is told while things move | R4, VEH-02 R7 | `SeenTest` (3) |
| 2 rule | R1, R2 | `RuleTest` (17) |
| 3 kills | R6, R7, R11, R13 | `KillTest` (29): every kind and step of `haltAt`, and kills between saves |
| 4 players | R5, R8 (`seat`) | `PlayerTest` (10) |
| 5 structures | R7, R4 | `StructureTest` (11) |
| 6 waiting | R4, R13 (`holdChunks`) | `WaitingTest` (4) |
| long coasts | R5, R6, R7, R10, CORE-14 R4, R5, R7 | `CoastTest` (3) |
| 7 file | R6, R10 | `FileTest` (62), `Format1Test` (2), `ThingsTest` (7), `UnloadedTest` (4) |
| 8 no state, height | R12, R3 | `NoStateTest` (3), `RecentreTest` (1) |
| anchor | R1 | `RecentreTest` (1), and checks in `RuleTest`, `PreservationTest` and `KindsTest` |
| 9 interval | R3, R13 (`recentreTicks`) | `RecentreTest` (4) |
| performance | R4 | `PerformanceTest` (1) |
| commands | R8, R9 | `CommandTest` (6) |
| the suite itself | | `SelfCheckTest` (58), no server |

Also required on a candidate: `./gradlew build`, `./gradlew :mod:runGameTestServer`,
`./gradlew :mod:runServer -PsmokeStop`, and a reading of the candidate for R4 "the destination
names its dimension", which the spec leaves to a development test and a reader.

## Choices the suite makes

- A craft's bounding radius is taken as 7.8 m; distance cases keep at least 6 m from a limit.
- Positions agree within 1 mm for craft (R3) and 1 cm, 1 cm/s for other things (R4). A craft entity
  may show the clock one tick old.
- The recentring interval is measured from the replacement of a region's origin (more than 1 cm from
  the old origin coasted), with 4 ticks of slack.
- `haltAt`: the server must end by itself for `done` of every kind, `asked` of merge, split,
  recentre, return and command, and `moving` of merge, split, recentre and command. Other
  combinations are run and checked for loss and doubling whether or not it ends.
- Two left things a few blocks apart keep their places relative to each other within 1.5 m.
- "What it moved while the driver's packets were under way" (R4) is at most `4n + 4` steps for the suite's
  client, `n` ticks away (README, "How it observes the mod").
- R4's 100 ms limit: a second run decides if the first one exceeds it.

## Validation before freezing

Run against `main` at `915e03c` (no REGION-04), Temurin 21.0.13, Apple M5 Pro, macOS 26.6.2:

- `SelfCheckTest` passed; every other server case failed except the spin case of `CommandTest`, as
  `main` has no regions. The failures that are not a missing `region` line, command or Format 2 were
  read: unloaded `seat`, `/tp` of an orbiting craft, the space dimension's height, and death at
  y −900 are all new requirements.
- To reach more of the suite's own setup code, its check for the `region` line was stubbed in the
  evaluation copy and part of the suite run again. The stub is not in the frozen suite.
- Not exercised by any run, for want of a candidate: whatever follows the first region or structure
  command in a case, the Format 2 checks on a file the mod wrote, and the `haltAt`, `holdChunks` and
  `recentreTicks` switches. A case that fails on a candidate is therefore first checked for a suite
  defect.

## Not covered

See "Not covered" in `acceptance/region04/README.md`. The requester checks of the spec need two
clients and are not part of this suite.

## What the author read

The REGION-04 spec; the REGION-03 decision; the PERSIST-01, FLY-01, VEH-02, CTRL-01, SPACE-01 and
SPACE-02 specs; CORE-02 §3 (in part), §5, §6, §8; the RMAP-5 REGION-04 row;
`docs/verification/README.md`; the `acceptance/` build files and the PERSIST-01 suite and reports;
the Gradle settings and mod build file; names of source files; public signatures (`javap`) of the
classes the suite calls; subjects of commits on `main`. No ExecPlan or development test.

No implementation source before v1 was frozen. Before v2 to v5: of C1, the message of the candidate
commit and, for the reading that R4 asks for, `Transfer.java`, `Destination.java` and the lines of
`RegionChunks.java` and `RegionManager.java` that use them.

Before v8: the present REGION-04 spec, the CORE-14 spec, `core`'s `Coast.java` and `HopCoast.java`, which files
of C7 name `HopCoast`, and the messages of the node branch's commits `98ac4a4` and `ddd15d4`.

Before v17: the message of C12 and its changes to the mod's code since C11.

Before v16: `begin` and `tick` of C11's `RegionManager.java`, `Structures.java`, `ClockTicks.java`, and `goingWith` of
`Things.java`.

Before v14: the changes of C11 to the mod's code since C10, and `ClientShift.java`.

Before v13: the messages of the node branch's commits after C10 up to `264f2bf`, and the names of the files they
change. None of their code.

Before v12: the changes of C9 to the mod's code since C8, for its report.

Before v11: the change of the spec and the extension of `docs/decisions/REGION-04-cause-review.md`.

Before v9: the change of the spec, `docs/decisions/REGION-04-cause-review.md`, and the messages of the node
branch's commits up to `0947846`.
