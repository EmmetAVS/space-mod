# REGION-04 acceptance suite — freeze record

Suite revision: acceptance/REGION-04/v1
Contract revision: 07acada5c678b8cdfa0a07256f04f420ddab2e1d

- Node: REGION-04 (local-region manager). Spec: `docs/tasks/REGION-04-local-region-manager.md`,
  with the contract documents it lists. Verification level V1.
- Tag `acceptance/REGION-04/v1` on commit `1db4a692fb848bf1772aaa9a6f1d1714bd5eed01`.
- Sources: `acceptance/region04/` (27 files). The shared `acceptance/build.gradle.kts` is unchanged;
  the suite adds its tasks by init script.
- Manifest: `acceptance/REGION-04.MANIFEST.sha256`, SHA-256 of the manifest file
  `0477d54c8cd6cb6937f763c403a8e756978ccf75ab5546fc160ef15217916111`.
- Frozen by the verification agent (session verify-REGION-04) before any candidate existed.

How to run it, and how it observes the mod: `acceptance/region04/README.md`.

## Coverage

Numbers are the spec's acceptance criteria. 200 cases.

| Criterion | Requirements | Classes (cases) |
| --- | --- | --- |
| 1 preservation | R4, R5 | `PreservationTest` (5): merge and split at view distances 2, 5, 10, 32, recentring |
| 2 rule | R1, R2 | `RuleTest` (17) |
| 3 kills | R6, R7, R11, R13 | `KillTest` (28): every kind and step of `haltAt`, and kills between saves |
| 4 players | R5, R8 (`seat`) | `PlayerTest` (9) |
| 5 structures | R7 | `StructureTest` (6) |
| 6 waiting | R4, R13 (`holdChunks`) | `WaitingTest` (4) |
| 7 file | R6, R10 | `FileTest` (57), `Format1Test` (2), `ThingsTest` (6) |
| 8 no state, height | R12, R3 | `NoStateTest` (3), `RecentreTest` (1) |
| 9 interval | R3, R13 (`recentreTicks`) | `RecentreTest` (4) |
| performance | R4 | `PerformanceTest` (1) |
| commands | R8, R9 | `CommandTest` (6) |
| the suite itself | | `SelfCheckTest` (51), no server |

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
classes the suite calls; subjects of commits on `main`. No ExecPlan, development test or
implementation source.
