# CORE-17 acceptance suite — freeze record

Suite revision: acceptance/CORE-17/v2
Contract revision: caaac3238a5d1b4230dd616819a9efb0e29a0dde

- Node: CORE-17. Spec: `docs/tasks/CORE-17-repair-server-suites.md`. Contract documents:
  `PERSIST-01-persistent-universe-state.md`, `CORE-14-long-duration-coasting.md` (R4, R7, R8 and
  the acceptance criteria), `REGION-04-local-region-manager.md` (R1 to R12, "Supersedes"), and
  through it `REGION-03-local-regions.md`. Verification level V1.
- Commit `375cacfd11b7ccfe91ba02109eb2db4aa8dba5cb`, tagged `acceptance/CORE-17/v1`, `acceptance/PERSIST-01/v5`
  and `acceptance/CORE-14/v9`.
- Frozen 2026-12-29 by the verification agent (session verify-CORE-17), before the changed suites
  were run against anything. They had only been compiled.

The current revision is commit `359c7a600f0424ad7f2bc5c563dc6430b1a574de`, tagged `acceptance/CORE-17/v2` and
`acceptance/PERSIST-01/v6`; CORE-14 stays at `acceptance/CORE-14/v9`. The PERSIST-01 manifest hash at
it is `5246895d1feabcf8baa4d3f9d846484b468e39994a708519e714963d429afe39`. See the change log.

## Manifests

At v1:

| Manifest | Suite | SHA-256 | Change |
| --- | --- | --- | --- |
| `acceptance/PERSIST-01.MANIFEST.sha256` | PERSIST-01 v5 | `850d3877e5077e21c04627c56c4c55915b96631827beba39e4e4e199f9105e92` | 9 hashes; same files |
| `acceptance/CORE-14.MANIFEST.sha256` | CORE-14 v9 | `c384c5ba37b134cd2d2a95763284a4d18fd1e60d110b5792432006be9a1d6296` | 1 hash; same files |

All nine manifests under `acceptance/` verify with `cd acceptance && shasum -a 256 -c <manifest>`.

## Superseded statements

| Key | Old statement | Replaced by (REGION-04) |
| --- | --- | --- |
| S1 | PERSIST-01 R8 "greater than `1`" and R9 `Format`; CORE-14 R7 "`Format` stays `1`", R8 "without conversion", criterion 6 | R10: written as `Format` 2; 1 is read; greater than 2 is later |
| S2 | PERSIST-01 R9 `Dimension` and `Position`; CORE-14 criterion 6 `Position` | R10: a craft on an orbit has neither |
| S3 | PERSIST-01 R6 `position` in `record` | R9: `region` follows `position`; `none` for an orbiting craft in no region |
| S4 | PERSIST-01 R2 bullets 2 and 4, R3 bullet 3, R4 "position (same doubles)", R10 "position", R6 "load no chunk" for `orbit`; FLY-01 R3 | R1, R3, R8: an orbiting craft has an entity and a place only in a region, which needs a player |
| S5 | PERSIST-01 R6, refusal of `seat` for an unloaded orbiting craft | R8 |
| S6 | FLY-01 R2 last bullet: a craft without a state stays in the world | R12 |

## What changed and why

| File | Change | Statement |
| --- | --- | --- |
| `Universe.java` | The checker accepts `Format` 1 and 2. In 2, a craft with `Trajectory` must have neither `Dimension` nor `Position`, and `Structures`, `Players`, `Left`, `Taken` must be lists. `read` (a file the candidate wrote) requires 2; `readAny` is for earlier builds' files and the suite's own | S1, S2 |
| `Rec.java` | `region` after `position`, `none` or a UUID; `position=none` exactly for an orbiting craft in no region | S3 |
| `Game.java` | `orbit` waits up to 100 ticks for the command's effect in Minecraft. `seat` seats into an unloaded orbiting craft by command, within 100 ticks. New helpers check a craft entity against `record` within 1 mm | S4, S5 |
| `DamageTest.java` | The later format is 3, not 2 | S1 |
| `RestartTest.java` | Orbiting craft: no position in `record` or the file when nobody is there; entity within 1 mm of `record` and still, not at the old doubles; two visitors bring the uncrewed ones into the world | S2, S4 |
| `PlayerTest.java` | The same for the craft a player returns to | S4 |
| `UnloadTest.java` | Orbiting craft are loaded by a player and unloaded by their leaving; positions as above. The unloaded `seat` refusal is now made on the craft that does not orbit, and `seat` on the orbiting one is asserted to work | S4, S5 |
| `AccuracyTest.java` | Loaded through a player. A craft without a state has no region, position or entity | S4, S6 |
| `EarlierWorldTest.java` | Migrated orbiting craft have no position and no entity until a player is seated; each then has exactly one | S3, S4 |
| `Core14Test.java` | Written input files omit the two keys for orbiting craft; earlier files read as 1 and the next write checked as 2; orbiting craft loaded through players | S1, S2, S4 |

`ClockLimitTest`, `CommandTest`, `KillTest`, `SelfCheckTest`, `Server`, `Env`, `Coast`, `Nbt`,
`Region`, the harness, the init scripts and the build file are unchanged.

No case is added or removed. No tolerance or time limit that existed grows. Positions of orbiting
craft, which were exact doubles, are now compared within REGION-04 R3's 1 mm.

## What the author read

- The CORE-17, PERSIST-01 and REGION-04 specs; `docs/verification/README.md`; `CLAUDE.md`;
  CORE-17's and BODY-03's roadmap rows; two lines of REGION-03 (region UUID). CORE-14's statements
  as quoted in the CORE-17 spec; the CORE-14 spec itself was not opened.
- The freeze records of CORE-12 and PERSIST-01 (the latter in part); BODY-03 R002.
- `acceptance/`: the build file, part of the CORE-01 README, the PERSIST-01 suite, the CORE-14
  README, init script, build script and server cases, the manifests.
- The candidate's commit message and the names of the files in which it differs from `main`.
- The output of both tasks with the suites as on `main`, run on the candidate.

After the v1 freeze the author also opened the CORE-14 spec (Requirements through Supersedes) and
searched the VEH-02 spec for what it says about seating and dimensions.

Not read: any ExecPlan, implementation source, development test or node worktree.

## Change log

- v1: first frozen revision (PERSIST-01 v5, CORE-14 v9).
- v2 (2026-12-29, PERSIST-01 v6): four errors of v1, found by running it (R001). Each is checked
  against the contract, not against what the candidate does.
  1. `Game.seatUnloaded` seated players who were still in the overworld. VEH-02 R2 refuses that, and
     it stays in force. They are now put into the dimension first, far from every craft.
  2. `Game.region` required `craft record` to succeed. The build of `main` at `1970011`, which
     `EarlierWorldTest` runs, has no such command.
  3. `RestartTest.statesAtAnyTimeAndAnchorsThatStay` wrote clock values older than the saved states
     of players who had left while floating (REGION-04 R5, R10), so its own input file was invalid.
     Those players now leave the dimension before disconnecting.
  4. `UnloadTest.commandsOnUnloadedCraftLoadNothing` asserted that `orbit <craft> clear` loads nothing.
     REGION-04 supersedes "load no chunk" for `orbit` where a transfer needs chunks, and R8 requires
     the cleared craft to have no block inside its hull, which needs those at its destination. `clear`
     now comes after the unchanged check of every other command; after it, nothing may be loaded at
     the other craft's old places.
