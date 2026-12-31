# CORE-08 verifier handoff, 2026-12-31

A note for the next verification session, correct when committed. It is not a report: [R007](R007.md) is the latest
verdict, and the roadmap is the record of node status.

## State

| Item | Value |
| --- | --- |
| Latest candidate | C10, `30a4027440c3f77e16fb56392a2230b2b9e912ac`, also the node branch head |
| Contract revision | `42a5fa64eb6125ad65d27f5a6d6bcde1073724ae` |
| Suite | `acceptance/CORE-08/v5`, frozen; matches the contract on `main`; nothing to update |
| Latest report | R007, `incomplete`: one case of `persist01Test` fails. No CORE-08 requirement found violated |
| `main` | `9b2f588e18cb7273230d7b659f4ae8ae2c667f23` |
| `main:acceptance` tree | `a28489d88cf5382f13999108229c1c0b45fcdc50` |
| `main:tools/harness/suites.json` blob | `7ba0156265916bd6a91be37ab6b597910cc1a274` |

`tools/harness/check-invariants CORE-08`: M0, M1, M2 and M4 pass. M3 fails only because R007 is not a pass.

## Waiting on

A repair of the case by a node of its own, which the verifier recommended over an exemption. The requester asked for the
roadmap prompt below and copied it. When this was written, `main` had no such node, and CORE-08 had no exemption.

## What to do next

Start with `tools/harness/space-agent CORE-08 verifier`. No watcher is running; compare the values above with `main` and
the node branch.

| If | Then |
| --- | --- |
| The repair is accepted and changed only suites | Run `tools/harness/full-run CORE-08` on C10 and report as R008 |
| The repair changed product code under `mod` | C10 is stale; wait for the next candidate |
| The requester exempts CORE-08 in `tools/harness/suites.json` | R008 may pass C10 from the 16 steps that passed, without a new run (R007) |
| A new candidate appears | Check it as usual; `git diff` from C10 shows what changed |
| The contract changes on `main` | Update the suite and freeze it as `v6` before evaluating |

## Left in place

- The evaluation worktree is detached at C10, with the `full-run` suites installed, untracked, under `acceptance/`.
- `.codex/` in the verification worktree is untracked and was not made by the verifier.
- The scratchpad probes and control scripts are temporary. R007 records what they checked.

## Prompt for the roadmap session

Run `tools/harness/space-agent roadmap` and give it:

```text
Add a repair node to docs/roadmap.md for a failing case in PERSIST-01's acceptance suite that
is blocking CORE-08's acceptance. Only add the node; don't plan or implement it.

Evidence: git show verify/CORE-08:docs/verification/CORE-08/R007.md, section "The failed step".

Problem
- p01.AccuracyTest.anUnguaranteedBurnSetsItAndItStays, in persist01Test, fails with
  "not within 20 ticks: craft <id> in its region".
- It failed in all three attempts of the full run on CORE-08 candidate C10. It also fails on
  main (9b2f588) without CORE-08: the whole step 1 run of 1, the class 2 runs of 5. The case
  run alone passed 3 of 3, so running it alone proves nothing about a repair. The step passed
  240/240 in BODY-03's full run on the same product code.
- The case puts a craft 3e12 m from the Sun and requires the loaded entity to be within 1 mm
  of the position "spacemod craft record" reports, reading the record and then the entity one
  server tick later. Observed distances in failing runs were 1.2 to 7.8 mm. Neighbouring
  doubles there are about 0.5 mm apart. The result seems to depend on the server tick at
  which the case gets there, not on load.
- Cause not determined: either the product exceeds REGION-04 R3 (within 1 mm at a clock value
  no more than one tick old), or the case asks for more than R3 does.

What the node's "Done when" should require
- Establish which of the two it is, with evidence, before changing anything.
- If the suite is wrong: change only what this case needs so it asserts what REGION-04 and
  PERSIST-01 actually require. Nothing skipped, deleted or otherwise loosened; the case count
  stays 240.
- If the product is wrong: fix it under mod with a regression test, and say so plainly, because
  CORE-08 would then need a new candidate.
- persist01Test passes on main as a whole step five runs in a row, and the class
  p01.AccuracyTest five runs in a row.

Graph
- Depends on PERSIST-01 and REGION-04.
- Use CORE-17 as the precedent for who may edit acceptance suites
  (docs/tasks/CORE-17-repair-server-suites.md, "Who does what"). Choose tiers for an
  undiagnosed cause rather than copying CORE-17's.
- Don't make CORE-08 depend on the new node, don't change CORE-08's status, and don't add any
  exemption to tools/harness/suites.json.

Run tools/harness/check-invariants roadmap, then commit.
```
