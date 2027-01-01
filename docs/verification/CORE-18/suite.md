# CORE-18 acceptance suite — freeze record

Suite revision: acceptance/CORE-18/v1
Contract revision: 041eba8b56fef5eba0fc419f4424882575632738

- Node: CORE-18. Spec: `docs/tasks/CORE-18-repair-persist-suite.md`. Contract documents:
  `PERSIST-01-persistent-universe-state.md`, `CORE-14-long-duration-coasting.md` (what it supersedes
  of PERSIST-01) and `REGION-04-local-region-manager.md` (R3 and "Supersedes"). Verification level V1.
- Tags: `acceptance/CORE-18/v1` and `acceptance/PERSIST-01/v7`, on the one commit that holds this
  record.
- Manifest `acceptance/PERSIST-01.MANIFEST.sha256`, SHA-256 of the manifest file
  `1f9f765bfef40fdd7561007019167d5ceb2a778759d381900775475f7024b26d`. It lists the same 23 files as
  at v6. All manifests under `acceptance/` verify with `cd acceptance && shasum -a 256 -c <manifest>`.
- CORE-18 has no suite of its own and no new step (`suites.json`): the step is `persist01Test` in
  `tools/harness/suites.json`, 240 cases.
- Frozen 2026-12-31 by the verification agent (session verify-CORE-18), before CORE-18 had a
  candidate. The changed suite had only been compiled, on `main` at `4bcaebe`.

Run it as `acceptance/persist01/README.md` says, with the two earlier-build jars that
`tools/harness/suites.json` gives for `persist01Test`.

## What changed and why

All paths are under `acceptance/`. The case is
`p01.AccuracyTest.anUnguaranteedBurnSetsItAndItStays`.

| File | Change |
| --- | --- |
| `persist01/test/p01/AccuracyTest.java` | In that case only, `joinAndSeat` is replaced by `join` and `seatUnloadedPlacedWithinOneTick`: the same seating of a craft that is not loaded, with R1's comparison |
| `persist01/test/p01/Game.java` | New `seatUnloadedPlacedWithinOneTick`. The steps before the comparison move into `seatByCommand`, which it shares with `seatUnloaded`; `seatUnloaded` does what it did. The parsing in `clock` moves into `clockIn` |
| `persist01/test/p01/Server.java` | New `trace`: reads of one craft at consecutive server ticks |
| `persist01/harness/src/p01h/Harness.java` | New console request `trace`: at each of the next ticks, `craft record`, `clock` and the craft entities' positions, all inside one tick. Existing requests are unchanged |
| `PERSIST-01.MANIFEST.sha256` | Four hashes |

What the case requires now (CORE-18 R1): of 21 readings at consecutive server ticks, 20 ticks from
first to last, at least one has exactly one craft entity of the craft within 1 mm of the `position`
of the record read in the same tick, or of the record read one tick earlier. A record counts only
with a position other than `none` and a `time` equal to the clock value named: that of
`spacemod clock` in the entity's tick, or that less 50,000.

Differences from the old comparison, besides the clock allowance:

- The case no longer goes through `seat`'s other branch, for a craft that already has an entity. An
  orbiting craft with no player has none (REGION-04 R1), and the failure shows the branch for an
  unloaded craft was the one taken.
- It waits out all the readings before it goes on, so the burn can start up to 20 ticks later than
  it would have.

Unchanged: the 1 mm, the 20 ticks, every other assertion of the case, every other case, the case
count, the init script, the build scripts.

## What the author read

- The CORE-18 spec and roadmap row. Of its contract documents: REGION-04 R1 to R7 and
  "Supersedes"; CORE-14 "Supersedes" (the PERSIST-01 lines); PERSIST-01 as found by searching for
  R2 and "20 ticks". Also PLAT-03's lines on the clock, `CLAUDE.md`, `docs/verification/README.md`,
  `tools/harness/README.md`, `suites.json` and parts of `full_run.py`.
- The PERSIST-01 freeze record, R003 and the suite's sources; the CORE-17 freeze record; a BODY-03
  `suites.json`.
- Subject lines of the node branch's commits, seen while looking for candidates (one says the growth
  of the movement with distance was recorded). No case was written from them.

Not read: any ExecPlan, implementation source, development test, node worktree, or anything under
`sessions/`.

## Change log

- v1: first frozen revision (PERSIST-01 v7).
