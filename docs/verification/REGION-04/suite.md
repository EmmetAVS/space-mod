# REGION-04 acceptance suite — freeze record

Suite revision: acceptance/REGION-04/v7
Contract revision: b0e576f60479182987c8bcacd7d463f9ed475d17

- Node: REGION-04 (local-region manager). Spec: `docs/tasks/REGION-04-local-region-manager.md`,
  with the contract documents it lists. Verification level V1.
- Tag `acceptance/REGION-04/v7` on commit `3fba4a9fbc70fb63e5038ef541eed5845d20ebc1`.
  v6 is tag `acceptance/REGION-04/v6` on `93dc33825003d15785dac07d026761c77d696012`.
  v5 is tag `acceptance/REGION-04/v5` on `402b56cf044c19d68986e48f25233182fe56b7ac`.
  v4 is tag `acceptance/REGION-04/v4` on `004eed4fad9bd7ede5d567105e89f078cef4ad11`.
  v3 is tag `acceptance/REGION-04/v3` on `e47c8a97d14eadb0d5f95113e95bcb8005c245cc`.
  v2 is tag `acceptance/REGION-04/v2` on `470ae94b22202410b347e77cf63a3af86ea037ef`.
  v1 is tag `acceptance/REGION-04/v1` on `1db4a692fb848bf1772aaa9a6f1d1714bd5eed01`.
- Sources: `acceptance/region04/` (28 files). The shared `acceptance/build.gradle.kts` is unchanged;
  the suite adds its tasks by init script.
- Manifest: `acceptance/REGION-04.MANIFEST.sha256`, SHA-256 of the manifest file
  `1084906f0b374fc929c8e170ecb7690f38b44e29eee7aee7e27dcf7e2913e16e`.
- v1 was frozen by the verification agent (session verify-REGION-04) before any candidate existed;
  v2 to v5 after earlier versions had run on candidate C1, v6 after v5 had passed C5, and
  v7 after v6 had failed two cases on C7 (below).

How to run it, and how it observes the mod: `acceptance/region04/README.md`.

## Contract revision

The suite was written from `07acada5c678b8cdfa0a07256f04f420ddab2e1d`, and "the contract revision" below
and in its sources means that one. It is also the build that the suite uses as the earlier one.

The approval of CORE-14 (`b0e576f`) changed three of the spec's contract documents: CORE-02's record,
FLY-01 and PERSIST-01 each gained a note that CORE-14 supersedes parts of them "once that node is
`done`". It is not done, so nothing that REGION-04 has to meet has changed, and neither has its own spec.
The suite needed no change for it.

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

## Coverage

Numbers are the spec's acceptance criteria. 207 cases.

| Criterion | Requirements | Classes (cases) |
| --- | --- | --- |
| 1 preservation | R4, R5 | `PreservationTest` (5): merge and split at view distances 2, 5, 10, 32, recentring |
| 2 rule | R1, R2 | `RuleTest` (17) |
| 3 kills | R6, R7, R11, R13 | `KillTest` (29): every kind and step of `haltAt`, and kills between saves |
| 4 players | R5, R8 (`seat`) | `PlayerTest` (10) |
| 5 structures | R7 | `StructureTest` (6) |
| 6 waiting | R4, R13 (`holdChunks`) | `WaitingTest` (4) |
| 7 file | R6, R10 | `FileTest` (57), `Format1Test` (2), `ThingsTest` (6), `UnloadedTest` (4) |
| 8 no state, height | R12, R3 | `NoStateTest` (3), `RecentreTest` (1) |
| 9 interval | R3, R13 (`recentreTicks`) | `RecentreTest` (4) |
| performance | R4 | `PerformanceTest` (1) |
| commands | R8, R9 | `CommandTest` (6) |
| the suite itself | | `SelfCheckTest` (52), no server |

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
