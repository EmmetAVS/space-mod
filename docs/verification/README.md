# Requirements change control and verification policy

This is the canonical policy for how requirements are fixed, changed and verified. [`docs/roadmap.md`](../roadmap.md), `CLAUDE.md` and other documents refer here instead of restating it. Each node's verification records live next to this file in `docs/verification/<ID>/`.

In short:

- The approved task spec is the authority.
- Implementation agents make internal design decisions on their own and propose requirement changes with evidence; they never silently diverge from the spec.
- An independent verification agent tests against the current approved spec and reports failures directly to the implementation agent.
- Only the requester changes requirements or accepts a node.

## 1. Roles and terms

| Term | Meaning |
| --- | --- |
| Requester | The project owner. Approves task specs and requirement changes, and gives final acceptance. Nobody else does these things. |
| Planning agent | Drafts the task spec and the ExecPlan ([roadmap workflow](../roadmap.md#workflow-per-node)). |
| Implementation agent | The generator. Owns the ExecPlan and the implementation, submits candidates and fixes reported defects. |
| Verification agent | The evaluator. Designs, validates, freezes and runs the acceptance suite, and writes verification reports. Works only from the contract. |
| Contract | The externally observable requirements: behaviour, the public API (signatures, diagnostics, CLI), numerical tolerances, supported operating ranges, acceptance metric definitions and the verification level (§5). It is the requester-approved task spec plus any documents that spec lists under "Contract documents". It never lives only in an ExecPlan. Documentation written by the implementer is not contract; it must conform to it. |
| Contract revision | The latest `main` commit that touches the task spec or a listed contract document: `git log -1 --format=%H main -- <spec> <contract documents>`. Every ExecPlan, freeze record and report names the contract revision it is based on. |
| Internal design decision | Any decision that leaves the contract satisfied: algorithms, structure, internal tolerances, test strategy. |
| Change request (CR) | A proposed change to the contract, with evidence (§2). |
| Acceptance suite | Acceptance test sources, reference data and trusted verification tooling, committed under `acceptance/` and frozen by tag `acceptance/<ID>/v<n>`. |
| Held-out set | Additional undisclosed cases for V2 nodes, kept outside the repository as immutable, content-addressed snapshots (`tools/harness/heldout`). |
| Disclosed or held-out case | A case is disclosed once its inputs and expected outputs appear in a report. A held-out case has never been disclosed and runs only at final evaluation (level V2). |
| Candidate | One commit on the node branch submitted for verification, identified by its full SHA. |
| Development tests | Tests the implementation agent writes, including regression tests for disclosed defects. They are not acceptance evidence. |

## 2. Authority and requirement changes

1. **Authority.** The approved task spec and its contract documents, at the current contract revision, override the ExecPlan, implementer documentation and the implementation. Where they disagree, the other artifact is wrong until a change request says otherwise.
2. **Internal decisions are autonomous.** The implementation agent makes and changes internal design decisions without approval and records them in the ExecPlan's Decision Log.
3. **Contract changes go through a change request**, whoever finds the need: planner, implementer, verifier or requester. A change request is a short Decision Log entry headed `CR-<n> (proposed)`, or a `suite.md` entry if the verification agent raised it. It states:
   - the affected spec section;
   - the problem: incorrect, ambiguous, infeasible or unnecessarily restrictive;
   - the evidence;
   - the proposed wording;
   - the affected artifacts: spec sections, contract documents, ExecPlan milestones, the acceptance suite and dependent roadmap nodes.

   Work that depends on the change stops and the node is marked `blocked` with `CR-<n>` as the reason. Independent work may continue.
4. **Decision.** The requester approves, amends or rejects the CR. An approved change is written into the task spec text on `main`, together with a row in the spec's "Change history" table (CR, date, sections, summary, decision). That commit is the new contract revision. A decision recorded anywhere else, including a requester decision noted in an ExecPlan, has no force until it is in the spec.
5. **Propagation before resuming.** Affected work resumes only once every affected artifact names the new contract revision:
   - the ExecPlan restates the change and records the revision;
   - the verification agent freezes a new suite version against it;
   - affected contract and user documents are updated;
   - specs of dependent nodes are checked.

   Unaffected work need not wait.
6. **During planning.** Every externally observable decision made while planning, including the requester's own, goes into the task spec draft before approval, not only into the ExecPlan. After approval, contract changes follow this section.
7. **Frozen suites.** A frozen suite changes only through an approved contract change or a CR justified without reference to the candidate's behaviour (for example, a test contradicting the contract, or a reference value shown wrong by an independent check). A suite is never loosened to make a candidate pass. Replacing held-out cases follows the same rule.

## 3. Consistency checks

Inconsistencies among the spec, the ExecPlan, documentation, the suite and the implementation are recorded in `docs/verification/<ID>/consistency.md` on `main`. Each entry gives the date, the stage, the revisions checked, each finding with its status (`open`, `closed`, or `CR-<n>`), and how it was closed. A finding is closed by fixing the wrong artifact; if the spec itself is wrong, by an approved CR.

`tools/harness/check-invariants <ID> --stage handoff|acceptance` runs the M-checks from git revisions alone and lists the S-checks for review; it never reports an S-check as passed. Checks are required at two points:

- **Before implementation handoff**, as part of the requester's approval (roadmap step 2). Checks M0, M1, M2 and S1.
- **Before final acceptance** (roadmap step 6). All checks below. Acceptance requires every finding to be closed.

| Check | Kind | How |
| --- | --- | --- |
| M0. The approved spec is on `main` and states its verification level | Mechanical | The roadmap's Artifacts link resolves on `main`; the spec has a `Verification level:` line. |
| M1. The node branch has not edited the spec or contract documents | Mechanical | `git diff main...<branch> -- <spec> <contract documents>` is empty. |
| M2. The ExecPlan names the current contract revision | Mechanical | The revision recorded in the ExecPlan equals the `git log -1` value (§1). |
| M3. The frozen suite and the final report name the current contract revision | Mechanical | Compare `suite.md` and the report with the `git log -1` value. |
| M4. The final report covers the revision to be merged | Mechanical | The latest final report says `pass`, its candidate equals the branch head, and every commit on `main` that the candidate lacks touches only `docs/` (records, roadmap status). |
| M5. No change request is still open | Mechanical | No `CR-<n> (proposed)` in the Decision Log, and no `open` entry in `consistency.md`. |
| M6. An acceptance review of exactly this candidate is recorded | Mechanical | The latest review entry in `consistency.md` names the branch head as `Candidate:` and the current contract revision, and records `pass` for S1 and S2. |
| S1. The ExecPlan's restatement of the requirements matches the spec, and no Decision Log entry changes externally observable behaviour without a CR | Semantic | At handoff, the requester when approving. At acceptance, the review session below. |
| S2. Implementer documentation and deliverables (API docs, decision records, reports) conform to the contract, including the spec's acceptance criteria | Semantic | The review session below. |
| S3. The suite tests the contract, all of it and only it | Semantic | Covered by the verification agent's own validation and the freeze record's coverage table; the requester spot-checks. Not applicable without an independent suite. |

The verification agent never performs S1 or S2, because they require reading the ExecPlan. The implementation agent never performs them either, and never writes `docs/verification/`: its own checks are evidence for the review, not the review.

**Acceptance review.** Once the implementer has submitted its candidate, the requester starts a fresh review session with `space-agent roadmap --review <ID>`. It uses the roadmap profile, independent of the implementer's sessions, and is bound to the branch head at launch. It reads the candidate through git and the approved contract on `main`, never the acceptance suite, and may write only `consistency.md` among the records. It appends one entry and commits it to `main`:

```
## <date>, acceptance review

Candidate: <full SHA>
Contract revision: <full SHA>
Reviewer: <session, tier>

S1: pass | finding | pending — <one-line basis>
S2: pass | finding | pending — <one-line basis>
S3: n/a (no independent suite) | verifier (freeze record)

### Findings
1. <what, where, which requirement>. Status: open

### Recommendation
<accept or not; significant decisions; evidence; limitations>
```

`pending` means the check was not completed and is never a finding; `finding` means an inconsistency was found. Neither passes M6, and an applicable check cannot be recorded as `n/a`. A finding is closed by a new candidate (or an approved CR) and a renewed review; the old entry stays as written except for its findings' `Status:` lines. The review is proportionate: for V0 and `review`-level nodes it checks each acceptance criterion and samples the evidence at the `standard` tier; V1 and V2 reviews use the node's verify tier. Nodes without a task spec need no review record (S1–S3 are not applicable); the requester judges their "Done when".

## 4. Authorship, integrity and confidentiality

These are three separate properties, enforced by different means. A git worktree provides none of them.

| Property | Meaning | How it is achieved | Strength |
| --- | --- | --- | --- |
| Independent authorship | The suite is designed only from the contract, without access to implementation internals, development tests or the ExecPlan. | The verification agent never opens the node worktree or branch, reads only the contract and the public documentation it lists, and is launched with the verifier profile (§8). | Procedural, backed by permission rules. Cannot be proven afterwards, so the freeze record states what the author read. |
| Test integrity | The evaluated suite is exactly the frozen version, and only the verification side can change it. | The suite is committed to `main` and frozen by tag before the first evaluation. Held-out snapshots are content-addressed and read-only. Every run checks `MANIFEST.sha256` (and, at V2, `heldout verify`) and records the revisions. The verification agent runs the suite in its own evaluation worktree against the candidate SHA, never in the implementer's worktree. | Strong: checkable afterwards from tags, hashes and revisions. |
| Test confidentiality | Planning and implementation agents do not see suite sources or held-out cases. | Node worktrees are sparse checkouts without `acceptance/`, so the suite is never on disk where they work, and their profiles deny reading it and the held-out store. Held-out cases are never committed. | Best effort. The suite is in the shared git object store, readable with `git show` from any worktree; all agents run as the same OS user; permission and sandbox rules are not a security boundary. It prevents accidental exposure, not a determined agent. |

## 5. Verification levels

Effort scales with the consequences of a defect, not with how rigorous earlier nodes were. The roadmap recommends a level for each node (its Level column); the planning agent proposes the level in the task spec, and the requester decides it when approving. Spec and roadmap must agree (M0). CORE-01's scientific rigour is not a template: derive each node's criteria from observable gameplay, reliability and justified physical requirements.

| Level | Use for | Independent suite | Held-out cases | Evidence for acceptance |
| --- | --- | --- | --- | --- |
| V0 Routine | Ordinary gameplay features, placeholders, content, tooling: defects are visible in play and caught early by dependants. A task spec is optional. | No | No | Development tests (game tests where the behaviour is in-game) pass on the revision to be merged, plus the roadmap's "Done when" and requester review. |
| V1 Independent | Physics and numerical behaviour that gameplay relies on, coordinate transformations, persistence, region transitions, assembly and deployment, time warp: anything that can duplicate, lose or silently corrupt state. | Yes | No | A passing final report (§7). |
| V2 Independent with held-out | Foundational components where defects are silent and spread to many dependants and a suite could be over-fitted. Currently only CORE-01. | Yes | Yes | A passing final report including the held-out set. |

`design` and `research` nodes are verified by requester review of their decision record or report (Level `review` in the roadmap); a research node may have a task spec with its own pass criteria. `roadmap` and `gate` nodes are verified as described in the roadmap.

## 6. Verification workflow for V1 and V2 nodes

This expands steps 3 to 6 of the [roadmap workflow](../roadmap.md#workflow-per-node).

1. **Contract approved.** The requester approves with `space-agent <ID> approve`, which publishes the approved spec and new contract documents to `main` and sets the node `planned` (handoff consistency check, §3). No test design starts before this commit. The verification agent sends questions about the contract to the requester, never to the implementer, and never resolves them by reading the implementation.
2. **Suite design and validation.** The verification agent designs the suite from the current contract revision. Expected values come from independent references. It tests only behaviour the contract states. It validates the suite against known-good and known-bad implementations, such as mutants. This may run while implementation proceeds.
3. **Freeze.** Before the first evaluation, the verification agent commits the suite under `acceptance/` on `main`, tags that commit `acceptance/<ID>/v<n>`, and commits `docs/verification/<ID>/suite.md`. At V2 it also creates a held-out snapshot with `tools/harness/heldout snapshot <ID> <dir>`. The freeze record gives:
   - the suite tag, commit and manifest hash, and at V2 the held-out snapshot ID and manifest hash;
   - the contract revision;
   - a coverage table mapping spec sections to case groups;
   - the counts of disclosed-eligible and held-out cases;
   - what the suite's author read.
4. **Candidate.** The implementation agent runs its development tests, then commits `<ID>: candidate C<n>` on the node branch. An empty commit is fine. Its body lists the reports addressed, the contract revision and the development test result.
5. **Evaluation.** The verification agent finds candidates with `git log --grep='^<ID>: candidate' node/<ID>-<slug>`, reading only commit messages. In its evaluation worktree `.claude/worktrees/verify-<ID>` (created by the launcher) it runs `git checkout --detach <candidate>` and `git restore --source=acceptance/<ID>/v<n> -- acceptance`, verifies the manifest (and at V2 the snapshot), runs the suite, and commits report `docs/verification/<ID>/R<nnn>.md` to `main` (§7), without waiting for approval. If the suite's contract revision is not current, it reports `incomplete` and freezes a new version first.
6. **Correction.** The implementation agent reads new records from any worktree with `git log main -- docs/verification/<ID>/` and `git show main:<path>`. It fixes the underlying cause, not the individual input, adds a development regression test for each disclosed failure, and submits the next candidate. Steps 4 to 6 repeat without the requester. A failure the implementer believes contradicts the contract becomes a CR (§2).
7. **Final evaluation.** The verification agent runs it once the latest candidate passes the disclosed suite, contains current `main`, and is the revision proposed for merging. At V2 it includes the held-out set. A failing held-out case is disclosed in the report and stops being held out.
8. **Acceptance.** The requester accepts on the final report for the exact candidate SHA and the acceptance review of that SHA (§3), with `space-agent <ID> accept`. The command refuses unless every mechanical check passes, then merges exactly that SHA into `main`, moves the ExecPlan to `completed/` and sets the node `done`. It refuses, changing nothing, if integration would alter what was reviewed or verified: a file the node changed, or, for a candidate with code, code on `main` that the candidate was never tested with. Any later commit, including a merge of `main`, needs a new final evaluation and a renewed review.

## 7. Verification reports

Reports live at `docs/verification/<ID>/R<nnn>.md` on `main`, numbered in order, and are never rewritten. A later report supersedes an earlier one. Each report contains:

- **Identity:** report ID, node ID, date, verdict, and whether this is a final evaluation.
- **Revisions:** candidate (full SHA) and the `main` commit it contains; suite tag, commit and manifest hash; contract revision.
- **Environment:** OS and architecture, JDK vendor and version, Gradle version, JVM arguments, hardware for performance checks, and the exact commands run.
- **Counts:** executed, passed, failed, errored, skipped and not run; held-out cases run (count only).
- **For each failure:**
  - the violated requirement (spec section) and the case ID;
  - exact inputs in a round-trippable form;
  - expected and observed outputs;
  - the tolerance and metric definition;
  - the measured error;
  - self-contained reproduction instructions against the public API that do not depend on suite sources.
- **Disclosure:** the case IDs this report discloses.

The tools read these `Name: value` lines, so write them exactly:

| File | Lines |
| --- | --- |
| Task spec | `Verification level: V0\|V1\|V2`; a `## Contract documents` list of backticked paths (may be empty) |
| ExecPlan | `Contract revision: <sha>`; change requests as `CR-<n> (proposed)` until decided |
| `suite.md` | `Suite revision: acceptance/<ID>/v<n>`; `Contract revision: <sha>` |
| `R<nnn>.md` | `Verdict:`; `Final evaluation: yes\|no`; `Candidate: <sha>`; `Contract revision: <sha>` |
| `consistency.md` | `Status: open` or `Status: closed` for each finding |

The verdict is `pass` only if every required check ran on the stated revisions and passed. Otherwise it is `fail` (a requirement violated), `incomplete` (checks skipped or not run, a stale contract revision, or missing revision or environment details) or `error` (the verification itself failed). `incomplete` and `error` never count as success. Reports never include suite source code or undisclosed passing cases.

## 8. Access and enforcement

| | Spec and contract documents | ExecPlan | Implementation sources | Development tests | Acceptance suite | Records in `docs/verification/` |
| --- | --- | --- | --- | --- | --- | --- |
| Planning agent | Drafts before approval | Writes | Reads | Reads | No access | Reads |
| Implementation agent | Reads | Writes | Writes | Writes | No access | Reads |
| Verification agent | Reads | No access | Builds and runs only; reads public signatures (e.g. `javap -public`) and the public documentation the contract lists | No access | Writes | Writes reports and freeze records |
| Review session (roadmap profile) | Reads | Reads | Reads (through git) | Reads | No access | Writes `consistency.md` only |
| Requester | All | All | All | All | All | All |

**Threat model.** The isolation below guards against accidental context leakage and interference between agents, not against an agent deliberately evading it. No containers, separate OS users or virtual machines are used.

Sessions are started with `tools/harness/space-agent` ([usage](../../tools/harness/README.md)). The launcher applies the role's profile and starts Claude in the right directory. Starting `claude` directly bypasses all of the per-role isolation below.

| Mechanism | Enforces | Limits |
| --- | --- | --- |
| Launcher authorization and lifecycle | A session starts only for an existing, non-coarse node whose dependencies are done, whose status allows the role, and whose type (and level, for the verifier) has that role, on its single node branch. The launcher records `planning` and `in-progress` only after every check passed and reverts them if Claude fails to start. Execution of a `planned` node is refused while M0 or M1 fails. | Reads `main`; it cannot know whether another session is already working in the same worktree. |
| Requester approval and acceptance (`space-agent <ID> approve`, `accept`) | Only explicit requester commands set `planned` and `done`; they refuse inside agent sessions (`SPACE_AGENT_ROLE` set) and agent profiles deny them. `approve` never overwrites a contract already on `main`; `accept` merges only a candidate that passes every mechanical check, and only if integration leaves the reviewed and verified content unchanged. | Anyone at the terminal can run them; they record the decision, they do not prove who made it. |
| Role profiles (`.claude/profiles/<role>.json` on `main`, applied by the launcher with absolute paths filled in) | Read and edit denies per role. Claude Code also applies `Read` and `Edit` deny rules inside the sandbox, so sandboxed shell reads of those paths fail too. | Not applied to sessions started without the launcher. Reading committed files through git objects (`git show`) is not covered. Denying the verifier `core/src/main` would stop Gradle from building the candidate, so that restriction remains an instruction. |
| Sparse checkouts | Node worktrees contain no `acceptance/`; the verifier's evaluation worktree contains no ExecPlans, development tests or reference generator. | Files are absent from disk, not unreachable: git history still has them. |
| Git revisions and `check-invariants` | M0–M5 and the roadmap's structural rules, computed from commits, reproducible by anyone. | Must be run. Local git hooks can be skipped (`--no-verify`), so a hook is a convenience, never the acceptance boundary: the requester (or CI, if added) runs the acceptance-stage check. |
| Manifest hashes and content-addressed snapshots | Integrity of the frozen suite and held-out set. | Only if checked before every evaluation. |
| Review (requester at handoff, review session at acceptance) | S1–S3, and whether a decision is internal or needs a change request. M6 checks that a result is recorded for the exact candidate. | The judgement itself is not mechanical. |
| Instructions in this policy and `CLAUDE.md` | Everything else. | Followed most of the time, not always. |

**Codex.** Codex has no equivalent of these profiles here (`.codex/config.toml` sets only `workspace-write`). Do not use Codex for the planner, implementer or verifier role, or for any session that must not read the acceptance suite, until equivalent restrictions are configured and validated.

Remaining gaps: no automatic triggering (the requester starts sessions; agents read records from `main` when they start); confidentiality is best effort, as above.

## 9. Rationale and sources

Each row separates what the source documents directly from how this repository adapts it.

| Decision | Documented practice | Adaptation here |
| --- | --- | --- |
| A controlled requirements baseline with change requests | NASA [SWE-053](https://swehb.nasa.gov/spaces/SWEHBVD/pages/102695435/SWE-053%2B-%2BManage%2BRequirements%2BChanges): "The project manager shall track and manage changes to the software requirements". Changes follow a process describing how a change "is submitted, evaluated, decided upon, and incorporated into the requirements baseline". For small projects: "Require a brief RFC from team members if a change to software requirements is needed" and "Avoid complex requirement management systems that may be excessive for small projects." | The baseline is the spec at its contract revision, the RFC is a Decision Log entry, and the requester stands in for a change control board. No new tooling. |
| Propagate approved changes before work continues | SWE-053: impact covers "requirements specification, design, code, test, user manuals"; plans must be "updated to reflect approved requirements changes"; "changed requirements and all related changed work products are verified and validated". | Every affected artifact names the new contract revision before affected work resumes (§2.5). Unaffected work continues. |
| Find inconsistencies and track them to closure | NASA [SWE-054](https://swehb.nasa.gov/spaces/7150/pages/16449656/SWE-054%2B-%2BCorrective%2BAction%2Bfor%2BInconsistencies): "The project shall identify, initiate corrective actions, and track until closure inconsistencies among requirements, project plans, and software products"; "conduct periodic reviews of requirements against project plans and software products"; this should be "a standard part of the change control process". | Two fixed checkpoints (handoff and acceptance) instead of periodic reviews, recorded in `consistency.md`. SWE-054 gives no small-project tailoring; this scaling is our own. |
| Mechanical checks where possible, instructions for the rest | Anthropic, [steering Claude Code](https://claude.com/resources/articles/steering-claude-code-skills-hooks-rules-subagents-and-more): "the enforcement methods are hooks and permissions"; with an instruction in CLAUDE.md, "the model can fail to follow a prompted rule". OpenAI, [harness engineering](https://openai.com/index/harness-engineering/): constraints "enforced mechanically via custom linters". | The M-checks are defined as exact git commands so they can later run in a hook or script. Until then they are instructions, and §8 says so. |
| Separate the evaluator from the generator | Anthropic, [harness design](https://www.anthropic.com/research/harness-design-long-running-apps): "agents reliably skew positive when grading their own work"; separating worker from judge "proves to be a strong lever". | The evaluator also authors the suite, from the contract only. |
| Agree on "done" before building | Anthropic: generator and evaluator "negotiated a sprint contract … before any code was written". OpenAI, [signal vs noise](https://openai.com/index/separating-signal-from-noise-coding-evaluations/): broken tasks include "overly strict tests" that "enforce specific implementation details not specified in the prompt" and "underspecified prompts" that "omit requirements that hidden tests enforce". | The contract is approved by the requester, not negotiated between agents. It lives outside the ExecPlan and is all the suite may test. |
| Hand off through files in the repository | Anthropic: "Communication was handled via files". OpenAI: "anything it can't access in-context while running effectively doesn't exist". | Records are committed to `main` under `docs/verification/<ID>/` and are readable from every worktree with `git show`. |
| Actionable, reproducible reports | Anthropic: findings "specific enough to act on without extra investigation". OpenAI: error messages that "inject remediation instructions into agent context". [OSS-Fuzz](https://google.github.io/oss-fuzz/advanced-topics/reproducing/): every issue has a reproducer; "Before attempting to fix the bug, you should be able to reliably reproduce it." | The report fields in §7. Revision pinning comes from the GitHub row; the OSS-Fuzz page does not require it. |
| Validation suite versus regression tests | [Orekit guidelines](https://test.orekit.org/site-orekit-latest/guidelines.html): validation tests use values from "available published references"; once trusted they "become non-regression tests". OpenAI, [realtime eval guide](https://developers.openai.com/cookbook/examples/realtime_eval_guide): a "regression suite: hard cases you already fixed". | The acceptance suite validates against independent references. Disclosed failures become development regression tests, which are never acceptance evidence. |
| Held-out cases for high-risk work | Realtime eval guide: a "holdout set … stays untouched that you run occasionally to detect benchmark overfitting". | Held-out cases run only at V2 final evaluation, and a disclosed case leaves the set. |
| Independence, scaled to the project | [NASA IV&V](https://www.nasa.gov/ivv-overview/): independence has technical, managerial and financial parameters; IV&V "independently selects the segments of the software and system to analyze and test" and is "adapted to the characteristics of the project". | Technical and managerial independence through roles and access; financial independence does not apply. The V0–V2 levels are our own, informed by Anthropic's note that a full harness is "worth the cost when the task sits beyond what the current model does reliably solo". |
| Evidence bound to a revision | [GitHub protected branches](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-protected-branches/about-protected-branches): with strict checks the branch "must be up to date with the base branch before merging"; approvals can be dismissed as stale after new commits. | Reports name exact revisions, final evaluation requires current `main`, and later commits invalidate the verdict. GitHub counts a "skipped" required check as satisfied; this policy does not. |
| Worktrees do not provide confidentiality | [git-worktree](https://git-scm.com/docs/git-worktree): a linked worktree shares "everything except per-worktree files such as `HEAD`, `index`"; "all refs starting with `refs/` are shared". The page claims no access isolation. Claude Code [permissions](https://code.claude.com/docs/en/permissions): `./path` is relative to the working directory; [sandboxing](https://code.claude.com/docs/en/sandboxing) "isn't a security boundary". | The suite is versioned in this repository, as the requester decided, so confidentiality rests on sparse checkouts and deny rules and is best effort (§4). Per-worktree sparse checkout is our own measure; git stores its settings per worktree, which this harness's tests confirm. |
| One deterministic workspace per unit of work, preserved across runs | OpenAI [Symphony](https://github.com/openai/symphony) (SPEC): "Create deterministic per-issue workspaces and preserve them across runs"; work is dispatched only when "all are true" of its eligibility rules; "Restart recovery is tracker-driven and filesystem-driven (without a durable orchestrator DB)". Its non-goals include a "General-purpose workflow engine or distributed job scheduler". OpenAI [harness engineering](https://openai.com/index/harness-engineering/): the app was made "bootable per git worktree". | `space-agent` is a launcher, not an orchestrator: the roadmap on `main` plays the tracker's role, the worktree path is derived from the node ID and slug, and eligibility is the roadmap's dependency and status rules. No scheduler, daemon or database. |
| Hooks are a convenience, not the acceptance boundary | [githooks](https://git-scm.com/docs/githooks): pre-commit, pre-merge-commit and commit-msg "can be bypassed with the `--no-verify` option"; hooks live in `$GIT_DIR/hooks` or `core.hooksPath`. | `check-invariants` reads only git revisions and exits non-zero on violations, so it can later run from a hook or CI. Final acceptance always runs it explicitly. |
| Immutable held-out cases outside the repository | Realtime eval guide: a holdout set "stays untouched". | Snapshots named by the hash of their manifest and made read-only. This is the requester's choice over a second repository. |
