# PERSIST-01 acceptance suite — freeze record

Suite revision: acceptance/PERSIST-01/v3
Contract revision: 1970011384a034209d911d3b8276ee9fa7194dbc

- Node: PERSIST-01 (persistent universe state). Spec: `docs/tasks/PERSIST-01-persistent-universe-state.md`,
  with the contract documents it lists. Verification level V1.
- Tag `acceptance/PERSIST-01/v3` on commit `ae5b9febbaf5e8955787cb825759640d49516073`.
- Sources: `acceptance/persist01/` (23 files). The shared `acceptance/build.gradle.kts` is unchanged;
  the suite adds its tasks by init script.
- Manifest: `acceptance/PERSIST-01.MANIFEST.sha256`, SHA-256 of the manifest file
  `4411a44043c27043f41e71985ee15d7419278b7ee36a9f1357ebc6ef951910eb`.
- Frozen 2026-12-23 by the verification agent (session verify-PERSIST-01), for the contract after
  CR-1. The only candidate then, C1, predates that contract.
- **Restore only this suite's files** into the evaluation worktree:
  `git restore --source=acceptance/PERSIST-01/v3 -- acceptance/persist01 acceptance/PERSIST-01.MANIFEST.sha256`.
  Restoring all of `acceptance/` would bring back the CORE-06 and CORE-01 suites from before
  CORE-12, because `verify/PERSIST-01` has not merged `main` (the verifier session is denied writes
  to `docs/tasks/` and `docs/roadmap.md`, so the merge could not be made).

How to run it, and how it observes the mod: `acceptance/persist01/README.md`.

## Changes from v2, and why

The contract changed: CR-1 was approved (`1970011`), so v2 no longer covers it, and its own file
checker accepted files that are now invalid. R001 (C1, contract `2f80b0f`, suite v2) does not count
for the new contract.

- File format (R9): `Clock` from 0 to 2^53, `Time` from 0 to `Clock` + 50,000, and the optional
  `InfiniteFuel` byte. Damaged files and unreadable old clock values outside these, and files just
  inside them that must load as written.
- The clock stops at 2^53 (R9, superseding PLAT-03 R4), also when continued from an old clock file.
- `record` prints `infinite_fuel` (R6), so every case that reads a record now requires it.
- `set` on unloaded craft, its refusals and permission (R6, CTRL-02 R1 to R3).
- Infinite fuel across restart, unload and reload, a copied entity and migration (R2, R4, R10).
- Earlier worlds (R10): the earlier build is now `main` at `1970011`, which has CTRL-02. Infinite
  fuel on, and orbit times negative, just past and far past `Clock` + 50,000, and inside the limit.
- The restore instruction in the suite's README, as above.

(v2 changed only the harness from v1: the mock player reports its position after a teleport.)

## Coverage

| Spec | Acceptance item | Cases |
| --- | --- | --- |
| R1 records and identity | 3 | `UnloadTest`: copied (also with different fuel and infinite fuel), retired, discarded, dimension change, summoned; record and entity counts after unload and reload. `CommandTest`: prefixes |
| R2 craft entity | 3 | `UnloadTest`: one entity within 20 ticks, still on reappearing, record's orbit, fuel and infinite fuel, no chunk loads. `RestartTest`: a burn in progress is not continued; infinite fuel works after a restart |
| R3 unloaded craft | 1, 3 | `RestartTest.statesAcrossHopBoundaries` (bit for bit with `HopCoast`, `Clock − Time` bound), `UnloadTest.unloadedCraftKeepCoasting` |
| R4 saving and restarting | 1, 2 | `RestartTest`: five craft field by field, infinite fuel on and off, autosave. `KillTest`: 24 kills around a write |
| R5 players | 4 | `PlayerTest`: return to loaded, unloaded and moved craft; edited player data; crash; seat taken by command and by click; several absent; no free seat; destroyed while absent; ten ways of ceasing or not ceasing to be aboard; moves |
| R6 commands | 3 | `CommandTest`, `UnloadTest.commandsOnUnloadedCraftLoadNothing`, `UnloadTest.setCommandsOnUnloadedCraft`, `Rec` (names and order on every `record`) |
| R7 accuracy lost | 5 | `AccuracyTest`: unguaranteed hop, unguaranteed burn, guaranteed burn, unavailable state. `EarlierWorldTest`: a replaced orbit time starts lost |
| R8 damaged data | 6 | `DamageTest`: 68 kinds of invalid file with fallback; both invalid; no other copy; later format; unreadable or out-of-range old clock; none of the files; previous copy kept |
| R9 file format | 6 | `Universe.check` on every universe file the suite reads; `DamageTest`: valid file as written, unlisted keys, values just inside the ranges. `ClockLimitTest`: the clock stops |
| R10 earlier worlds | 7 | `EarlierWorldTest`: world written by the build at `1970011`, opened by the candidate; killed at seven later moments; orbit times outside and inside the limits. `ClockLimitTest`: old clock values at and near 2^53 |
| R11 boundaries | — | dedicated server without client classes (every case); `build`, `runGameTestServer`, `runServer -PsmokeStop` on the candidate |

## Case counts

240 cases.

| Class | Cases |
| --- | --- |
| `DamageTest` | 114 |
| `SelfCheckTest` (the suite's own constructions; no server) | 69 |
| `PlayerTest` | 22 |
| `UnloadTest` | 11 |
| `EarlierWorldTest` | 10 |
| `AccuracyTest` | 4 |
| `ClockLimitTest` | 4 |
| `RestartTest` | 4 |
| `CommandTest` | 1 |
| `KillTest` | 1 |

## Interpretations

- A refused command is one that does not run, sends a failure message, or (for a `spacemod craft`
  command other than `list`) returns 0. The spec says only that it changes nothing and says why.
- For a later `Format` the server must not run and must change neither file; no log wording is
  required.
- "The file it replaces is kept as the previous copy": where one save writes more than once, a
  previous copy with the same content as the current file is accepted.
- `KillTest` assumes the universe file is written only when Minecraft saves.
- "The build on `main` at approval" (acceptance item 7) is read as `main` at CR-1's approval,
  since the item asks for infinite fuel on.
- From a clock that is not a whole number of ticks short of 2^53, the clock may stop anywhere in
  the last tick below it. From a whole number of ticks short, it reaches 2^53 exactly.
- FLY-01 does not name the NBT key of an orbit's time, so `EarlierWorldTest` finds the field by its
  value.
- The harness reaches seat clicks and pilot input through `SeatRequest.handle`,
  `PilotInput.handle` and public `CraftEntity` methods. These are not contract; a candidate that
  changes them gets a corrected suite, not a failure.

## Validation

No implementation of PERSIST-01 was written by the verifier.

- v2's cases ran against candidate C1 and all 196 passed (R001), so the harness and the carried-over
  cases have been exercised against an implementation. **The cases and assertions new in v3 have
  not**: no build that implements CR-1 has been run.
- Negative control: the v3 draft against the build at `1970011` (`main`, without PERSIST-01). 127
  cases ran and 57 failed, all for want of the new behaviour except one self-check, which failed
  for a suite error (a sample file with a trajectory time later than its clock), fixed before the
  freeze. The earlier-world setup worked: the `set` commands, and one field per craft holding the
  orbit time. The `DamageTest` server cases could not run (they need a build that writes a universe
  file), and the `ClockLimitTest` cases stopped in their setup for the same reason.
- `SelfCheckTest` then passed all 69 cases: every file the suite writes is valid, and each damaged
  one invalid, by the suite's own reading of R9.

A failure of a new case at first evaluation is checked against the contract for a suite error
before it is reported against the candidate.

## What the author read

- The spec and, of its contract documents: CORE-02 §2, §3, §8; CORE-04 §3 and §4; PLAT-03;
  VEH-02; FLY-01; CTRL-01; CORE-11. Also CORE-06 (burn accuracy range), SPACE-01 (`space enter`
  and `leave`), REGION-02 (to see what had landed on `main`), `docs/verification/README.md`, and
  earlier freeze records and suite build files for conventions.
- Public signatures (`javap`) of `mod` and `core` classes, `mod/build.gradle.kts`, and names of
  `mod` source files.
- Behaviour of the `2f80b0f` build as observed by running it.
- Subject lines of the three newest commits on the node branch, seen while looking for
  candidates: `no negative zeros in saved state; restart check against a dedicated server`,
  `replace an unloaded entity after a failed flush; restore server settings in the check`, and
  `candidate C1`. No case was written from them.
- For v3: the spec's diff from `2f80b0f`, the diff of PLAT-03 and the text of CTRL-02 on `main`,
  FLY-01 R4 and nearby lines, `docs/verification/README.md` §2 to §7, names of files changed on
  `main`, and subject lines of the newest commits on the node branch (one says the ExecPlan records
  CR-1's approval). Behaviour of the `1970011` build as observed by running it.

No implementation source, ExecPlan or development test was read. While preparing the earlier build
the author's first version of `build-earlier.sh` extracted `core`'s development tests along with its
sources; they were not opened. The script now excludes them. The sandbox does not let the verifier
delete the copy left under `acceptance/build/persist01/earlier/` in the evaluation worktree (build
output, ignored by Git).
