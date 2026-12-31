# Requirements change control and verification policy

This is the canonical policy for how requirements are fixed, changed and verified. [`docs/roadmap.md`](../roadmap.md), `CLAUDE.md` and [`tools/harness/README.md`](../../tools/harness/README.md) refer here instead of restating it.

In short:

- The approved task spec is the authority. Agents make internal decisions on their own and raise requirement changes with evidence; they never silently diverge.
- The requester makes two routine decisions per node: approving the plan (`space-agent <ID> approve`) and accepting the result (`space-agent <ID> accept`). Everything between is done by agents and the launcher.
- Evidence is proportionate: development tests for routine work, an independent acceptance suite for V1, plus held-out cases for V2.

## 1. Roles and terms

| Term | Meaning |
| --- | --- |
| Requester | The project owner. Approves plans and requirement changes, and accepts nodes. Nobody else does these things. |
| Planning agent | Drafts and revises the task spec and the ExecPlan on the node branch. |
| Implementation agent | Owns the ExecPlan and the implementation, submits candidates and fixes reported defects. |
| Verification agent | V1 and V2 only. Designs, validates, freezes and runs the acceptance suite from the contract, and writes reports. |
| Contract | The externally observable requirements: behaviour, the public API, tolerances, operating ranges, acceptance metrics and the verification level (§5). It is the approved task spec on `main` plus the documents it lists under "Contract documents". Implementer documentation is not contract; it must conform to it. |
| Contract revision | The latest `main` commit touching the spec or a contract document: `git log -1 --format=%H main -- <spec> <contract documents>`. |
| Candidate | A commit on the node branch whose subject is `<ID>: candidate C<n>` (an empty commit is fine), submitted for acceptance or evaluation. Its message is the implementer's evidence: contract revision, test commands and results, significant decisions, limitations. |
| Acceptance suite | Acceptance test sources, reference data and verification tooling under `acceptance/`, on the verifier's branch `verify/<ID>`, frozen by tag `acceptance/<ID>/v<n>`. |
| Held-out set | Additional undisclosed cases for V2 nodes, outside the repository as immutable, content-addressed snapshots (`tools/harness/heldout`). |
| Development tests | Tests the implementation agent writes, including regression tests for disclosed defects. |

## 2. Authority and requirement changes

1. **Authority.** The approved spec and contract documents at the current contract revision override the ExecPlan, implementer documentation and the implementation.
2. **Internal decisions are autonomous.** Algorithms, structure, internal tolerances and test strategy are decided without approval and recorded in the ExecPlan's Decision Log. No change request is needed for them.
3. **A requirement change** is needed only when an approved, externally observable requirement is incorrect, ambiguous, infeasible or unnecessarily restrictive. The agent that finds it records `CR-<n> (proposed)` with the affected section, the problem, the evidence and the proposed wording (in the ExecPlan, or in a report if the verifier found it) and stops work that depends on it. While a `(proposed)` CR is open, `accept` refuses the node. The requester may also mark the node `blocked`.
4. **Decision.** The requester decides. If the change is approved, a planning session (`space-agent <ID> planner`) writes it into the spec on the node branch, with a row in the spec's "Change history" table, and the requester runs `space-agent <ID> approve`, which publishes it to `main` as the new contract revision. The CR is then marked `(approved)` or `(rejected)`.
5. **Resuming.** The launcher merges `main` into each session's branch at its start, so the implementer and verifier see the new contract. A candidate counts only if it contains the current contract revision, and a report only if it names it.
6. **Frozen suites.** The verification agent may correct its own suite when a test contradicts the contract, or when an independent check shows a reference value is wrong, never by reference to the candidate's behaviour. It freezes a new version and records the reason in `suite.md`. The final report names the suite version it used, so the requester sees the change at acceptance. Changing what the contract requires is a requirement change (item 3).

**Cause before exception.** A change request records, in the task spec under
`## Change requests`: the requirement, the cause, where the cause is (even in a
`done` node), what fixing it at the source would take and why that is or is not
proposed, and which later nodes inherit the exception. "Existing code requires it"
is not a cause.

**Second exception.** A second change request on the same requirement stops the
node until a roadmap session has reviewed the cause in a record in
`docs/decisions/` on `main`.

**Changing a done contract.** A new node's approved spec may replace statements of
a `done` node by quoting them under `## Supersedes`. They apply once the new node
is `done`.

**What specs state.** Requirements state results and tolerances, not formulas.
Bit-for-bit equality is required only between callers of one shared function. A
constant taken from samples states its derivation or the range tested.

**Evidence in proportion.** A spec asks for evidence that fits what the node changes, and prefers a check that shows
the cause or the behaviour directly to repeated runs. Where a failure comes and goes and only repeats can show it, the
spec repeats the smallest class or step that does and says why that many. If verification will take the machine over an
hour besides the full run, the spec says so, so that the requester approves the time knowingly.

Formats: `tools/harness/README.md`, "Change requests".

When a node's spec supersedes a statement that a done node's accepted suite asserts, the new node's verifier updates that suite, changing only the superseded assertions. It freezes it as acceptance/<old ID>/v<n+1> and records the change in its own suite.md. The new node's final report is pass only if the updated suite passes; no failure is excepted.

## 3. Acceptance evidence

Acceptance is the requester's decision, taken on evidence proportionate to the level (§5). `space-agent <ID> accept` checks the mechanical part and refuses stale, failed or incomplete evidence. It runs the same checks as `tools/harness/check-invariants <ID>`:

| Check | Meaning |
| --- | --- |
| M0 | The approved spec is on `main`, and its level agrees with the roadmap. Not applicable to nodes without a spec. |
| M1 | The node branch has not edited the spec or its contract documents. |
| M2 | The branch head is a candidate. It contains the current contract revision. It merges with `main` without conflict, and `main` has not changed a document that the node changed. If `main` has changed code since (any file outside the administrative paths `docs/`, `.claude/`, `tools/harness/`, `acceptance/`, `CLAUDE.md`, `AGENTS.md` and `PLANS.md`), `accept` builds and tests the combination before it changes `main`; the evaluation is not repeated. |
| M3 | V1/V2 only. The latest final report says `pass` for exactly this candidate, the current contract revision and the frozen suite version named in `suite.md` (an existing tag). The record on its `Full run:` line shows that the node's own suites, those its change can affect and those that fail on `main` passed on this candidate, combined with `main` if `main` had changed code since, or passed earlier with the same inputs (§6, step 6). |
| M4 | No `CR-<n> (proposed)` is open in the ExecPlan or the latest report, and no `Status: open` finding remains in a `consistency.md` record. |

There is no separate review session or consistency record. For routine work, the candidate's message is the evidence: the implementer confirms the deliverable meets the approved requirements, reports the test results and significant decisions, and names limitations. `accept` shows it to the requester. For V1/V2 work, the verifier's final report adds independent behavioural evidence. An extra independent review is used only for high-risk work, suspected inconsistencies or when the requester asks for one; it is then an ordinary session, not a gate.

`consistency.md` records written before this simplification stay where they are. Their open findings still block acceptance until closed.

## 4. Authorship, integrity and confidentiality

| Property | How it is achieved | Strength |
| --- | --- | --- |
| Independent authorship | The verifier works only from the contract, in its own worktree, which contains no ExecPlans, development tests or reference generators, and under a profile that denies reading them and the node worktrees. The freeze record states what its author read. | Procedural, backed by permission rules. |
| Test integrity | The suite is frozen by tag before the first evaluation. Evaluations combine the candidate with the tagged suite in a separate evaluation worktree. Held-out snapshots are content-addressed and read-only, and are checked before every V2 final evaluation. Reports name the candidate, contract and suite revisions. | Strong: checkable afterwards from tags, hashes and revisions. |
| Test confidentiality | Node worktrees are sparse checkouts without `acceptance/`, and the planner and implementer profiles deny reading suites, the verifier's worktrees and the held-out store. | Best effort. All branches share one object store (`git show` reaches everything), all agents run as the same OS user, and permission and sandbox rules are not a security boundary. It prevents accidental exposure, not a determined agent. |

## 5. Verification levels

Effort scales with the consequences of a defect. The roadmap recommends a level per node, the planner states it in the spec, and the requester decides it by approving. Do not copy CORE-01's rigour to other nodes.

| Level | Use for | Evidence for acceptance |
| --- | --- | --- |
| `review` | `design` and `research` nodes | The decision record or report, and the candidate's summary. |
| V0 Routine | Ordinary gameplay features, placeholders, content, tooling. A task spec is optional. | Development tests (game tests where the behaviour is in-game) pass on the candidate, plus the roadmap's "Done when". |
| V1 Independent | Physics and numerical behaviour that gameplay relies on, coordinate transformations, persistence, region transitions, assembly and deployment, time warp: anything that can duplicate, lose or silently corrupt state. | A passing final report from an independent suite. |
| V2 Independent with held-out cases | Foundational components where defects are silent and spread widely. Currently only CORE-01. | A passing final report including the held-out set. |

Suite validation scales the same way. Validate against independent references, and use known-bad implementations (such as mutants) where the consequences of a missed defect justify the cost. Exhaustive mutation analysis is not required for every suite. Where a spec requires specific validation, the spec governs. CORE-01 keeps everything it was approved under: its numerical requirements, mutation validation of its suite and the held-out final evaluation.

## 6. Workflow for V1 and V2 nodes

1. **Approved.** `space-agent <ID> approve` publishes the spec; the node is `planned`. The implementer and the verifier may then start, in either order and in parallel (`space-agent <ID> implementer`, `space-agent <ID> verifier`).
2. **Suite.** The verifier designs and validates the suite from the contract in `.claude/worktrees/verify-<ID>` on branch `verify/<ID>`. Before the first evaluation it commits the suite, tags the commit `acceptance/<ID>/v<n>`, and commits `docs/verification/<ID>/suite.md`, which records:
   - the suite revision;
   - the contract revision;
   - a coverage table;
   - the case counts;
   - at V2, the held-out snapshot ID;
   - what its author read.

   It also lists the Gradle tasks that run the suite in `docs/verification/<ID>/suites.json` ([format](../../tools/harness/README.md#full-run)), so that later full runs include them. `before` names the code whose change makes a later node run them before acceptance.
3. **Candidates.** The implementer commits `<ID>: candidate C<n>` on the node branch whenever it believes the work is complete.
4. **Evaluation.** The verifier finds candidates with `git log --grep='^<ID>: candidate' node/<ID>-<slug>`. In `.claude/worktrees/eval-<ID>` it evaluates the frozen suite against the exact detached candidate and commits `docs/verification/<ID>/R<nnn>.md` on `verify/<ID>`. Claude Code checks out the candidate and restores the tag there. For OpenCode, the launcher pins the candidate at startup and the verifier extracts the tagged suite into the evaluation directory. Restart to evaluate a newer candidate. Until a candidate is ready for its final evaluation, it runs only the suites relevant to the node and to what changed.
5. **Correction.** At each start the launcher shows the implementer the latest report. The implementer reads it with `git show verify/<ID>:docs/verification/<ID>/R<nnn>.md`, fixes the underlying cause, adds a regression test and submits the next candidate. Steps 3 to 5 repeat without the requester.
6. **Final evaluation.** Once a candidate passes, the verifier runs the final evaluation of it (at V2 including the held-out set) and marks the report `Final evaluation: yes`. It includes one full run, `tools/harness/full-run <ID>`: the suites the node adds or changes, the accepted suites its change can affect, and those that fail on `main`, with `acceptance/` as `main` will have it. The tool chooses them ([rules](../../tools/harness/README.md#full-run)). A step is not repeated if a committed full run already passed it with the same inputs: product files, the suite files it can read, command and machine. The verifier commits the record it writes and names it in the report. The full run is for the final evaluation only; implementers do not run it. A candidate need not contain `main` commits that M2 classes as administrative. If `main` has changed code since the candidate, the full run tests the two combined; the rest of the evaluation stays on the candidate. If `main` gains code or suites after the evaluation, the evaluation stands: `accept` builds and tests the combination (M2), and the next complete run covers the rest. If the combination fails or conflicts, the next implementer start merges `main`, and the resulting candidate needs a new final evaluation.

   **Complete runs.** The requester runs every suite on `main`, timed ones included, with `tools/harness/full-run main`, normally at the end of a day in which nodes were accepted. A step that fails there is needed for every acceptance until it passes again, so nothing but its repair is accepted. A fault outside what a node was expected to affect can therefore be on `main` until that run; this is accepted in exchange for a short wait before each acceptance.

   A step that fails may be run again; steps that passed are kept, and the record keeps every attempt. The report explains each failed attempt. A step that fails because an accepted suite is wrong or out of date is not excepted: the suite is updated (§2) or repaired by a node of its own. Only the requester can exempt a node from the full run, by naming it with a reason under `exempt` in `tools/harness/suites.json` on `main`. That is meant for the node that repairs the suites.
7. **Acceptance.** `space-agent <ID> accept` merges the candidate and the verifier's branch (suite and reports) into `main` and sets the node `done`.

## 7. Verification reports

Reports are committed on `verify/<ID>` as `docs/verification/<ID>/R<nnn>.md`, numbered in order and never rewritten. A later report supersedes an earlier one. Reports committed to `main` before verifier branches existed remain valid evidence, and `verify/<ID>` starts from `main`, so it contains them. Each report gives:

- **Identity:** the report ID, the date, the verdict, and whether this is a final evaluation.
- **Revisions:** the candidate's full SHA, the contract revision, the suite tag and its manifest hash.
- **Environment:** OS, JDK, Gradle, JVM arguments, hardware for performance checks, and the exact commands.
- **Counts:** executed, passed, failed, errored, skipped and not run; held-out cases run (count only). A final report includes the full run's table.
- **For each failure:**
  - the violated requirement and the case ID;
  - exact inputs;
  - expected and observed outputs;
  - the tolerance;
  - the measured error;
  - reproduction steps against the public API that do not need the suite's sources.

The tools read these `Name: value` lines:

| File | Lines |
| --- | --- |
| Task spec | `Verification level: V0\|V1\|V2\|review`; a `## Contract documents` list of backticked paths (may be empty) |
| `suite.md` | `Suite revision: acceptance/<ID>/v<n>`; `Contract revision: <sha>` |
| `R<nnn>.md` | `Verdict:`; `Final evaluation: yes\|no`; `Candidate: <sha>`; `Contract revision: <sha>`; `Suite revision: acceptance/<ID>/v<n>`; in a final report, `Full run: full-run-<candidate>-<n>.json` |

The verdict is `pass` only if every required check ran on the stated revisions and passed. Otherwise it is one of:

- `fail`: a requirement was violated;
- `incomplete`: something was skipped or not run, a revision is stale, or details are missing;
- `error`: the verification itself failed.

Only `pass` counts. Reports never include suite sources or undisclosed passing cases.

## 8. Access and enforcement

| | Spec | ExecPlan | Implementation | Development tests | Acceptance suite | Verification records |
| --- | --- | --- | --- | --- | --- | --- |
| Planning agent | Drafts and revises (node branch) | Writes | Reads | Reads | No access | Reads (`git show`) |
| Implementation agent | Reads | Writes | Writes | Writes | No access | Reads (`git show`) |
| Verification agent | Reads | No access | Builds and runs; reads public signatures and the documentation the contract lists | No access | Writes (`verify/<ID>`) | Writes (`verify/<ID>`) |
| Roadmap session | Reads | Reads | — | — | No access | Reads |

**Threat model.** The isolation guards against accidental context leakage and interference between agents, not against an agent deliberately evading it. No containers, separate OS users or virtual machines are used.

| Mechanism | Enforces | Limits |
| --- | --- | --- |
| `space-agent` launcher | A session starts only for an eligible node (exists, not coarse, dependencies done, status and type allow the role) in that role's worktree. It merges `main` into the session's branch first and records `planning` / `in-progress` only once the launch checks have passed. It tracks active launcher sessions by workspace. | Sessions started outside the launcher are not tracked. |
| Separate worktrees | Long-running node sessions use their own worktrees. Short launcher operations serialize updates and fast-forward `main`. OpenCode roadmap edits use a documentation-only draft worktree; the launcher checks the draft before publication. | Claude Code roadmap sessions still edit in the main checkout and should commit promptly. |
| Requester commands (`approve`, `accept`) | Only they set `planned` and `done`, publish contracts and integrate work. They refuse inside agent sessions (`SPACE_AGENT_ROLE` set), and every agent profile denies them. | Anyone at the terminal can run them; they do not prove who did. |
| Role profiles (`.claude/profiles/<role>.json` on `main`) | Read and edit denies per role, applied by the launcher. Claude Code applies its native profile and sandbox, and OpenCode applies translated tool rules and Seatbelt. The OpenCode verifier can write its suite and reports; the launcher pins its detached evaluation worktree before start. | Not applied to sessions started without the launcher. Shared Git history is not made confidential. |
| Sparse checkouts | Node worktrees have no `acceptance/`. The verifier's worktrees have no ExecPlans, development tests or reference generators. | Files are absent from disk, not unreachable. |
| `check-invariants` / `accept` | M0–M4 and the roadmap rules, computed from commits. | Mechanical only; whether the work is good is the requester's judgement. |
| Manifest hashes and snapshots | Integrity of the frozen suite and held-out set. | Only if checked before evaluations. |

**Codex.** Codex has no equivalent of these profiles here. Do not use it for the planner, implementer or verifier role until equivalent restrictions are configured and validated.

## 9. Rationale and sources

Each row separates what the source documents directly from how this repository adapts it.

| Decision | Documented practice | Adaptation here |
| --- | --- | --- |
| A controlled requirements baseline with change requests | NASA [SWE-053](https://swehb.nasa.gov/spaces/SWEHBVD/pages/102695435/SWE-053%2B-%2BManage%2BRequirements%2BChanges): "The project manager shall track and manage changes to the software requirements". Changes follow a process describing how a change "is submitted, evaluated, decided upon, and incorporated into the requirements baseline". For small projects: "Require a brief RFC from team members if a change to software requirements is needed" and "Avoid complex requirement management systems that may be excessive for small projects." | The baseline is the spec at its contract revision, the RFC is a Decision Log entry, and the requester stands in for a change control board. No new tooling. |
| Propagate approved changes before work continues | SWE-053: impact covers "requirements specification, design, code, test, user manuals"; plans must be "updated to reflect approved requirements changes"; "changed requirements and all related changed work products are verified and validated". | Every affected artifact names the new contract revision before affected work resumes (§2.5). Unaffected work continues. |
| Find inconsistencies and track them to closure | NASA [SWE-054](https://swehb.nasa.gov/spaces/7150/pages/16449656/SWE-054%2B-%2BCorrective%2BAction%2Bfor%2BInconsistencies): "The project shall identify, initiate corrective actions, and track until closure inconsistencies among requirements, project plans, and software products". | An inconsistency is either fixed as an internal decision or raised as a CR, which blocks acceptance until decided (§2). Separate review records were tried and dropped as disproportionate (§3); the requester's acceptance review and, at V1/V2, the independent evaluation are the checkpoints. |
| Mechanical checks where possible, instructions for the rest | Anthropic, [steering Claude Code](https://claude.com/resources/articles/steering-claude-code-skills-hooks-rules-subagents-and-more): "the enforcement methods are hooks and permissions"; with an instruction in CLAUDE.md, "the model can fail to follow a prompted rule". OpenAI, [harness engineering](https://openai.com/index/harness-engineering/): constraints "enforced mechanically via custom linters". | The M-checks are defined as exact git commands so they can later run in a hook or script. Until then they are instructions, and §8 says so. |
| Separate the evaluator from the generator | Anthropic, [harness design](https://www.anthropic.com/research/harness-design-long-running-apps): "agents reliably skew positive when grading their own work"; separating worker from judge "proves to be a strong lever". | The evaluator also authors the suite, from the contract only. |
| Agree on "done" before building | Anthropic: generator and evaluator "negotiated a sprint contract … before any code was written". OpenAI, [signal vs noise](https://openai.com/index/separating-signal-from-noise-coding-evaluations/): broken tasks include "overly strict tests" that "enforce specific implementation details not specified in the prompt" and "underspecified prompts" that "omit requirements that hidden tests enforce". | The contract is approved by the requester, not negotiated between agents. It lives outside the ExecPlan and is all the suite may test. |
| Hand off through files in the repository | Anthropic: "Communication was handled via files". OpenAI: "anything it can't access in-context while running effectively doesn't exist". | Candidates are commits on the node branch; reports are commits on `verify/<ID>`. Both are readable from every worktree with `git log` and `git show`, and reach `main` only when the node is accepted. |
| Actionable, reproducible reports | Anthropic: findings "specific enough to act on without extra investigation". OpenAI: error messages that "inject remediation instructions into agent context". [OSS-Fuzz](https://google.github.io/oss-fuzz/advanced-topics/reproducing/): every issue has a reproducer; "Before attempting to fix the bug, you should be able to reliably reproduce it." | The report fields in §7. Revision pinning comes from the GitHub row; the OSS-Fuzz page does not require it. |
| Validation suite versus regression tests | [Orekit guidelines](https://test.orekit.org/site-orekit-latest/guidelines.html): validation tests use values from "available published references"; once trusted they "become non-regression tests". OpenAI, [realtime eval guide](https://developers.openai.com/cookbook/examples/realtime_eval_guide): a "regression suite: hard cases you already fixed". | The acceptance suite validates against independent references. Disclosed failures become development regression tests, which are never acceptance evidence. |
| Held-out cases for high-risk work | Realtime eval guide: a "holdout set … stays untouched that you run occasionally to detect benchmark overfitting". | Held-out cases run only at V2 final evaluation, and a disclosed case leaves the set. |
| Independence, scaled to the project | [NASA IV&V](https://www.nasa.gov/ivv-overview/): independence has technical, managerial and financial parameters; IV&V "independently selects the segments of the software and system to analyze and test" and is "adapted to the characteristics of the project". | Technical and managerial independence through roles and access; financial independence does not apply. The V0–V2 levels are our own, informed by Anthropic's note that a full harness is "worth the cost when the task sits beyond what the current model does reliably solo". |
| Evidence bound to a revision | [GitHub protected branches](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-protected-branches/about-protected-branches): with strict checks the branch "must be up to date with the base branch before merging"; approvals can be dismissed as stale after new commits. | Reports name exact revisions; a final evaluation is invalidated by later candidate commits. Changes on `main` do not invalidate it: like a [merge queue](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/configuring-pull-request-merges/managing-a-merge-queue), `accept` tests the combination instead (§6). GitHub counts a "skipped" required check as satisfied; this policy does not. |
| Worktrees do not provide confidentiality | [git-worktree](https://git-scm.com/docs/git-worktree): a linked worktree shares "everything except per-worktree files such as `HEAD`, `index`"; "all refs starting with `refs/` are shared". The page claims no access isolation. Claude Code [permissions](https://code.claude.com/docs/en/permissions): `./path` is relative to the working directory; [sandboxing](https://code.claude.com/docs/en/sandboxing) "isn't a security boundary". | The suite is versioned in this repository, as the requester decided, so confidentiality rests on sparse checkouts and deny rules and is best effort (§4). Per-worktree sparse checkout is our own measure; git stores its settings per worktree, which this harness's tests confirm. |
| One deterministic workspace per unit of work, preserved across runs | OpenAI [Symphony](https://github.com/openai/symphony) (SPEC): "Create deterministic per-issue workspaces and preserve them across runs"; work is dispatched only when "all are true" of its eligibility rules; "Restart recovery is tracker-driven and filesystem-driven (without a durable orchestrator DB)". Its non-goals include a "General-purpose workflow engine or distributed job scheduler". OpenAI [harness engineering](https://openai.com/index/harness-engineering/): the app was made "bootable per git worktree". | `space-agent` is a launcher, not an orchestrator: the roadmap on `main` plays the tracker's role, the worktree path is derived from the node ID and slug, and eligibility is the roadmap's dependency and status rules. No scheduler, daemon or database. |
| Hooks are a convenience, not the acceptance boundary | [githooks](https://git-scm.com/docs/githooks): pre-commit, pre-merge-commit and commit-msg "can be bypassed with the `--no-verify` option"; hooks live in `$GIT_DIR/hooks` or `core.hooksPath`. | `check-invariants` reads only git revisions and exits non-zero on violations. `space-agent <ID> accept` runs the same checks itself, so acceptance never depends on a hook. |
| Immutable held-out cases outside the repository | Realtime eval guide: a holdout set "stays untouched". | Snapshots named by the hash of their manifest and made read-only. This is the requester's choice over a second repository. |
