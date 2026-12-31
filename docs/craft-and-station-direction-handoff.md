# Handoff: the new direction for craft and stations, and the path to Rescue

A note for the next `space-agent roadmap` session, last updated 2026-12-31 after `b1bd7df`. [The roadmap](roadmap.md) is the only record of status and wins where this differs. Keep this current: rewrite it, rather than append, whenever a discussion settles something the roadmap does not show.

## Read first

1. The roadmap: rows DEPLOY-01, ASSY-02, DEPLOY-02, UI-05 and DEMO-7, and its newest changelog entry.
2. [Background for DEPLOY-01](decisions/DEPLOY-01-background-review.md): the reasoning, evidence and rejected options. Do not redo that review.

## Decided by the requester on 2026-12-31

- DEPLOY-01 tests working aboard and meeting; ASSY-02 waits for it; Rescue (DEMO-7) is added.
- Sable only if needed, weighing that it is outside the project's control.
- The proposal that only players doing something time-critical can hold back warp was met with a tentative yes, and may wait. DR-001 decision 10 (everyone agrees) stands until TIME-02 is planned; raise it then.

## Suggested order

The roadmap says what may start, not what is best to start. The order given to the requester:

1. CORE-18: verify, accept. It holds up CORE-08. (The requester had the CORE-18 and REGION-05 verifiers running when this was written; their reports appear on `verify/<ID>`.)
2. CORE-08: verify again (its `handoff.md` on `verify/CORE-08` says how), accept.
3. REGION-05: verify, accept. If CORE-08 is nearly through, that goes first: REGION-05 changes `mod`, which might make CORE-08's candidate stale (a caution, not checked).
4. REND-06: when REGION-05 is `done`, the requester will ask for it to be unblocked. Set it back to `in-progress`.
5. DEPLOY-01, then IMPACT-01: the two with the most waiting on them. Suggested to the requester: ask DEPLOY-01's planner to stop after step 1 as well (the roadmap requires a stop only after step 2), and IMPACT-01's to keep slow contact simple, since DEPLOY-01 may change how craft touch.
6. SPACE-04 and UI-05 in the gaps, then DEMO-3 and DEMO-7.

Not worth planning in detail before DEPLOY-01's result: ASSY-02, CRAFT-02 to CRAFT-04, DEPLOY-02, REND-13 and what follows them. Independent of it: UI-03, TIME-02, CORE-05, CORE-09, CRAFT-05, WORLD-02.

## Open, not yet raised as roadmap changes

- Verification time. The requester found hours of waiting per node unacceptable and wants to spend the time coding. Settled on 2026-12-31: before acceptance a node runs its own suites and those its change can affect (`before` in `suites.json`); `accept` builds and tests the combination when `main` has moved, instead of sending the node back; the requester runs `full-run main` at the end of a day, and a failure there blocks acceptance until repaired. The accepted cost is that a fault elsewhere can be on `main` for a day. The requester applied the matching policy wording (`17334e7`). Neither `full-run main` nor the combined build has yet run for real.
- After CORE-08 landed, CORE-18's candidate could not be built with `main`'s newer suites, so `full-run` now tests a candidate combined with `main` when `main` has changed code. An exemption for CORE-18 was offered by its verifier; the advice was to use the repaired tool instead. The policy wording was given to the requester as a third patch ("the full run tests the two combined"); check that it was applied.
- Tests that ran twice: CORE-08's suite was in the general steps and in steps of its own, about 35 minutes per complete run. `full-run` now refuses that for new suites and notes it for older ones, so the first `full-run main` may name older doubles; remove them with `exclude` in `suites.json`. Listing tests this way was tried with real Gradle on a small project, not yet on the real suites.
- CORE-18's spec asks for five whole runs of `persist01Test` (about 37 minutes each) for one changed assertion. It was left alone, because changing it would have cost a new approval, candidate and evaluation. Planners must now justify repeats and state long machine time.
- Server suites are still slow: a node that changes regions and `CraftEntity` needs `region04Test` (27 minutes) and `persist01Test` (37), one after the other. Next step if it hurts: measure on an idle machine whether `persist01Test` can run several classes at once, as `region04Test` does, or both steps beside each other. Suggested but not decided: independent verification (V1) for fewer nodes, mainly those that could damage saves.
- Merges under the roadmap's rule 8: IND-03 went into IND-04. SPACE-04 and SPACE-06 stay separate (requester, 2026-12-31): SPACE-06 covers nearly everything that can be thrown, shot or dropped, while DEMO-7 and SPACE-03 need only SPACE-04. CRAFT-02, CRAFT-03 and CRAFT-04 (what blocks make a craft do) are to be judged after DEPLOY-01.
- After DEPLOY-01: a decision record for the requester to approve, then the vision, architecture (§5, §14) and DR-001 decision 4 to match, then ASSY-02 and DEPLOY-02 revised.
- No node executes a flight plan on an unloaded craft at normal speed; only TIME-04 does, under warp. Autonomous logistics needs one. For RMAP-1.
- Suggested, not agreed: a Moon milestone with the placeholder craft before the one with a player's own craft (WORLD-05 would be split); light playtests with two or three new players; a short addition to PLANS.md's Decision Log for choices that are costly to reverse (strongest alternative, what would disprove the choice, cost of undoing it).

## Working with the requester

- They want plain language, a recommendation rather than a survey, disagreement where it is warranted, and to be told clearly what they need to do next.
- They decide on scope. Say so when an edit goes beyond what was asked: UI-05, the move of the "first block" discussion to DEPLOY-02 and DEPLOY-01's `frontier` planning tier were additions reported to them.
- Several past faults were found only by playing (REGION-01, REGION-04, ASSY-01, WORLD-01), so expect sittings with them.
- Uncommitted changes to `.claude/settings.json`, `tools/harness/models.json` and `tools/harness/tests/test_opencode_auth.py`, and the untracked `.codex/` and `.vscode/`, are not this session's. Leave them.
