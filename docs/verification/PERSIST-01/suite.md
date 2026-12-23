# PERSIST-01 acceptance suite — freeze record

Suite revision: acceptance/PERSIST-01/v2
Contract revision: 2f80b0f878cc277f7d2a18718397c0dfc4c35943

- Node: PERSIST-01 (persistent universe state). Spec: `docs/tasks/PERSIST-01-persistent-universe-state.md`,
  with the contract documents it lists. Verification level V1.
- Tag `acceptance/PERSIST-01/v2` on commit `f94f9372dba1a922fac225cb47f6daebe6e16b93`.
- Sources: `acceptance/persist01/` (22 files). The shared `acceptance/build.gradle.kts` is unchanged;
  the suite adds its tasks by init script.
- Manifest: `acceptance/PERSIST-01.MANIFEST.sha256`, SHA-256 of the manifest file
  `b3e175e137bb7788d69cb3e1eb60baefc8cceb1c7ccc19133c03d403e6fe8b07`.
- Frozen 2026-12-23 by the verification agent (session verify-PERSIST-01). v1 was frozen before
  candidate C1 was built or run and before its message or diff was read. v2 was frozen after the v1
  run of C1, and after reading C1's message and its list of changed files.

How to run it, and how it observes the mod: `acceptance/persist01/README.md`.

## Changes from v1, and why

The mock player now reports its position after acknowledging a teleport, as a client does. Without
that the player's chunk loading stayed at the old place. In the v1 run of C1 this made the two cases
that teleport a player away and then wait for a craft's chunk to unload time out. A check with no
universe-state requirement in it showed the same on the build at `2f80b0f`: the chunk stayed loaded
600 ticks after the player had gone, and unloaded once the harness was corrected. Only
`harness/src/p01h/Harness.java` changed; no case or assertion changed.

## Coverage

| Spec | Acceptance item | Cases |
| --- | --- | --- |
| R1 records and identity | 3 | `UnloadTest`: copied, retired, discarded, dimension change, summoned; record and entity counts after unload and reload. `CommandTest`: prefixes |
| R2 craft entity | 3 | `UnloadTest`: one entity within 20 ticks, still on reappearing, record's orbit and fuel, no chunk loads. `RestartTest`: a burn in progress is not continued |
| R3 unloaded craft | 1, 3 | `RestartTest.statesAcrossHopBoundaries` (bit for bit with `HopCoast`, `Clock − Time` bound), `UnloadTest.unloadedCraftKeepCoasting` |
| R4 saving and restarting | 1, 2 | `RestartTest`: five craft field by field, autosave. `KillTest`: 24 kills around a write |
| R5 players | 4 | `PlayerTest`: return to loaded, unloaded and moved craft; edited player data; crash; seat taken by command and by click; several absent; no free seat; destroyed while absent; ten ways of ceasing or not ceasing to be aboard; moves |
| R6 commands | 3 | `CommandTest`, `UnloadTest.commandsOnUnloadedCraftLoadNothing`, `Rec` (names and order on every `record`) |
| R7 accuracy lost | 5 | `AccuracyTest`: unguaranteed hop, unguaranteed burn, guaranteed burn, unavailable state |
| R8 damaged data | 6 | `DamageTest`: 57 kinds of invalid file with fallback; both invalid; no other copy; later format; unreadable old clock; none of the files; previous copy kept |
| R9 file format | 6 | `Universe.check` on every universe file the suite reads; `DamageTest`: valid file as written, unlisted keys |
| R10 earlier worlds | 7 | `EarlierWorldTest`: world written by the build at `2f80b0f`, opened by the candidate; killed at seven later moments |
| R11 boundaries | — | dedicated server without client classes (every case); `build`, `runGameTestServer`, `runServer -PsmokeStop` on the candidate |

## Case counts

196 cases.

| Class | Cases |
| --- | --- |
| `DamageTest` | 88 |
| `SelfCheckTest` (the suite's own constructions; no server) | 58 |
| `PlayerTest` | 22 |
| `UnloadTest` | 10 |
| `EarlierWorldTest` | 8 |
| `AccuracyTest` | 4 |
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
- The harness reaches seat clicks and pilot input through `SeatRequest.handle`,
  `PilotInput.handle` and public `CraftEntity` methods. These are not contract; a candidate that
  changes them gets a corrected suite, not a failure.

## Validation

No implementation of PERSIST-01 was written by the verifier, and the suite has not been run
against a conforming one.

- Negative control: run against the build at `2f80b0f` (`main` at approval, without PERSIST-01)
  as the candidate. The server cases that ran failed for want of the new behaviour, and the harness
  errors that this run exposed were fixed before the freeze. The `DamageTest` cases could not run:
  their setup needs a build that writes a universe file.
- `SelfCheckTest` checks that the universe files the suite writes are valid, and each damaged one
  invalid, by the suite's own reading of R9.

Consequently the passing paths are unproven. A failure at first evaluation is checked against the
contract for a suite error before it is reported against the candidate.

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

No implementation source, ExecPlan or development test was read. While preparing the earlier build
the author's first version of `build-earlier.sh` extracted `core`'s development tests along with its
sources; they were not opened. The script now excludes them. The sandbox does not let the verifier
delete the copy left under `acceptance/build/persist01/earlier/` in the evaluation worktree (build
output, ignored by Git).
