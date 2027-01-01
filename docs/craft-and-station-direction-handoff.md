# Handoff: the new direction for craft and stations, and the path to Rescue

A note for the next `space-agent roadmap` session, last updated 2026-12-31 after `b854d5c` (18:07). [The roadmap](roadmap.md) is the only record of status and wins where this differs. Keep this current: rewrite it, rather than append, whenever a discussion settles something the roadmap does not show.

## Read first

1. The roadmap: rows DEPLOY-01, ASSY-02, DEPLOY-02, UI-05 and DEMO-7, and its newest changelog entry.
2. [Background for DEPLOY-01](decisions/DEPLOY-01-background-review.md): the reasoning, evidence and rejected options. Do not redo that review.

## Decided by the requester on 2026-12-31

- DEPLOY-01 tests working aboard and meeting; ASSY-02 waits for it; Rescue (DEMO-7) is added.
- Sable only if needed, weighing that it is outside the project's control.
- The proposal that only players doing something time-critical can hold back warp was met with a tentative yes, and may wait. DR-001 decision 10 (everyone agrees) stands until TIME-02 is planned; raise it then.

## Suggested order

The roadmap says what may start, not what is best to start. The order given to the requester:

CORE-08, UI-05, CORE-18 and UI-06 are accepted. Next:

1. DEPLOY-01, while the requester is at the computer. Step 1 passes headless (`714a080`); it waits for them to run `walk1` and `step1` with windows and then to play it. Their verdict decides whether the approach works, so nothing heavy should run beside it.
2. REGION-05. Its latest report is `R002` on `verify/REGION-05`: C3 **fails** (R7). A returning player whose client never reports its time is back after about 2.35 s instead of 0.35 s; 1 s is allowed. The server waits 40 ticks for the first report, so that a client that does report returns to the right place. Nothing else failed, but 23 of 31 cases, REGION-04's suite and the build have not run on C3. Open decision, the requester's:
   - Recommended to them: relax R7 to allow that wait (say, back within 3 s of joining). Every normal client of the mod reports, and the wait protects R4. The implementer records it as `CR-<n> (proposed)`, the requester approves it, and the verifier adapts the case.
   - Or shorten the wait in the code, which risks R4 for a client that reports late.
   Either way a candidate C4 is needed: merging `main` conflicts in `client/SkyState.java`. Both sides only added a method there (`lastTime()` and UI-05's `timeAt(float)`); keep both. It is the node's own code, so its implementer merges, not a roadmap session.
3. REND-06: when REGION-05 is `done`, the requester will ask for it to be unblocked. Set it back to `in-progress`. It conflicts with `main` in the same file.
4. `tools/harness/full-run main`, overnight on an idle machine.
5. IMPACT-01, which DEMO-3 and so Rescue wait for. Ask its planner to keep slow contact simple, since DEPLOY-01 may change how craft touch.
6. SPACE-04 and UI-03 in the gaps, then DEMO-3 and DEMO-7. UI-03 puts its map inside UI-06's screen.

Look at `verify/<ID>` as well as `node/<ID>-…` before saying where a node stands. On 2026-12-31 this session told the requester that C3 was ready to be verified, an hour after R002 had failed it.

Not worth planning in detail before DEPLOY-01's result: ASSY-02, CRAFT-02 to CRAFT-04, DEPLOY-02, REND-13 and what follows them. Independent of it: TIME-02, CORE-05, CORE-09, CRAFT-05, WORLD-02.

## Open, not yet raised as roadmap changes

- Verification time. The requester found hours of waiting per node unacceptable and wants to spend the time coding. Settled on 2026-12-31: before acceptance a node runs its own suites and those its change can affect (`before` in `suites.json`); `accept` builds and tests the combination when `main` has moved, instead of sending the node back; the requester runs `full-run main` at the end of a day, and a failure there blocks acceptance until repaired. The accepted cost is that a fault elsewhere can be on `main` for a day. The requester applied the matching policy wording (`17334e7`). The combined build has run for real once, for CORE-18, in 66 s. `full-run main` has not.
- After CORE-08 landed, CORE-18's candidate could not be built with `main`'s newer suites, so `full-run` now tests a candidate combined with `main` when `main` has changed code. It worked on CORE-18, in 39 minutes for two steps, so no exemption was needed. The requester applied the matching policy wording (`db50686`).
- Tests that ran twice: CORE-08's suite was in the general steps and in steps of its own, about 35 minutes per complete run. `full-run` now refuses that for new suites and notes it for older ones, so the first `full-run main` may name older doubles; remove them with `exclude` in `suites.json`. Listing tests this way was tried with real Gradle on a small project, not yet on the real suites.
- CORE-18's spec asked for five whole runs of `persist01Test` (about 37 minutes each) for one changed assertion. Planners must now justify repeats and state long machine time.
- Server suites are still slow: a node that changes regions and `CraftEntity` needs `region04Test` (27 minutes) and `persist01Test` (37), one after the other. Next step if it hurts: measure on an idle machine whether `persist01Test` can run several classes at once, as `region04Test` does, or both steps beside each other. Suggested but not decided: independent verification (V1) for fewer nodes, mainly those that could damage saves.
- UI-06 and UI-03 were kept apart (rule 8): the screen was useful without the map, and the map with its planner is large. "Beacons" in the requester's words for UI-06 meant marked targets; in ORB-01 they are devices that players share.
- Merges under the roadmap's rule 8: IND-03 went into IND-04. SPACE-04 and SPACE-06 stay separate (requester, 2026-12-31): SPACE-06 covers nearly everything that can be thrown, shot or dropped, while DEMO-7 and SPACE-03 need only SPACE-04. CRAFT-02, CRAFT-03 and CRAFT-04 (what blocks make a craft do) are to be judged after DEPLOY-01.
- After DEPLOY-01: a decision record for the requester to approve, then the vision, architecture (§5, §14) and DR-001 decision 4 to match, then ASSY-02 and DEPLOY-02 revised.
- No node executes a flight plan on an unloaded craft at normal speed; only TIME-04 does, under warp. Autonomous logistics needs one. For RMAP-1.
- Suggested, not agreed: a Moon milestone with the placeholder craft before the one with a player's own craft (WORLD-05 would be split); light playtests with two or three new players; a short addition to PLANS.md's Decision Log for choices that are costly to reverse (strongest alternative, what would disprove the choice, cost of undoing it).

## Working with the requester

- They want plain language, a recommendation rather than a survey, disagreement where it is warranted, and to be told clearly what they need to do next.
- They decide on scope. Say so when an edit goes beyond what was asked: UI-05, the move of the "first block" discussion to DEPLOY-02 and DEPLOY-01's `frontier` planning tier were additions reported to them.
- Several past faults were found only by playing (REGION-01, REGION-04, ASSY-01, WORLD-01), so expect sittings with them.
- Uncommitted changes to `.claude/settings.json`, `tools/harness/models.json` and `tools/harness/tests/test_opencode_auth.py`, and the untracked `.codex/` and `.vscode/`, are not this session's. Leave them.
