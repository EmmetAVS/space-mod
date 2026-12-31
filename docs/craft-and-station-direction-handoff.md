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

- Verification time: CORE-18's spec asks for five whole runs of `persist01Test` (about 37 minutes each) for one changed assertion, and its full run would have repeated every suite on unchanged code. The requester wanted the cause fixed, not an exemption. Since then the full run reuses passes with the same inputs, and planners must justify repeats and state long machine time. The requester applied the matching policy wording (`d11784c`). The reuse has not yet been through a real full run: CORE-18's will be the first, so check which steps it reused.
- REGION-05's full run is best started after CORE-18 is accepted: until then it contains the case that CORE-18 repairs.
- Not tried: running `persist01Test` with several classes at once, as `region04Test` does. It needs measuring on an idle machine, for a verifier to do.
- After DEPLOY-01: a decision record for the requester to approve, then the vision, architecture (§5, §14) and DR-001 decision 4 to match, then ASSY-02 and DEPLOY-02 revised.
- No node executes a flight plan on an unloaded craft at normal speed; only TIME-04 does, under warp. Autonomous logistics needs one. For RMAP-1.
- Suggested, not agreed: a Moon milestone with the placeholder craft before the one with a player's own craft (WORLD-05 would be split); light playtests with two or three new players; a short addition to PLANS.md's Decision Log for choices that are costly to reverse (strongest alternative, what would disprove the choice, cost of undoing it).

## Working with the requester

- They want plain language, a recommendation rather than a survey, disagreement where it is warranted, and to be told clearly what they need to do next.
- They decide on scope. Say so when an edit goes beyond what was asked: UI-05, the move of the "first block" discussion to DEPLOY-02 and DEPLOY-01's `frontier` planning tier were additions reported to them.
- Several past faults were found only by playing (REGION-01, REGION-04, ASSY-01, WORLD-01), so expect sittings with them.
- Uncommitted changes to `.claude/settings.json`, `tools/harness/models.json` and `tools/harness/tests/test_opencode_auth.py`, and the untracked `.codex/` and `.vscode/`, are not this session's. Leave them.
