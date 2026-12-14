# Project overview

A standalone Minecraft space simulation mod focused on
realistic spaceflight and native interoperability with other mods.

## Architectural constraints

- Keep the simulation core independent of Minecraft APIs.
- Do not introduce any mandatory third-party gameplay mod dependencies.
- Isolate version-specific code from shared simulation logic to maintain simplicity when porting to alternate versions.
- Prefer established interoperability standards over custom ones.

## Development conventions

- Use existing project conventions and dependencies.
- Avoid unrelated changes outside the assigned task.
- Document significant architectural decisions and reasoning for decisions.
- Prefer simple implementations over unjustified premature abstractions.

## Execution plans

For complex features or significant refactors, use an
ExecPlan as defined in PLANS.md, from design through
implementation and validation.

Read PLANS.md before creating or executing an ExecPlan.
Maintain the ExecPlan throughout development.

Every task spec and ExecPlan names the roadmap node it implements
(see Roadmap below).

Store active ExecPlans in docs/exec-plans/active/.
Move ExecPlans to docs/exec-plans/completed/ after acceptance.

When asked to prepare an ExecPlan without implementing it,
persist the completed ExecPlan in the designated repository
directory and stop. Approval to save an ExecPlan does not
constitute approval to implement it.

## Roadmap

`docs/roadmap.md` is the dependency graph (DAG) of milestones and the
only record of each node's status.

- Start planning or implementing a node only when all its dependencies
  are `done`. If that seems wrong, fix the graph first.
- Never plan or implement a node flagged `coarse`. It must first be
  detailed by its `RMAP-n` roadmap-detailing node; if you reach one,
  stop and report that the roadmap needs detailing.
- Lifecycle: `not-started` → `planning` → `planned` → `in-progress` →
  `done`, with `blocked` (reason in the Status cell) when work cannot
  proceed. The launcher records `planning` and `in-progress` when the
  planner or first implementer session starts; only the requester's
  `space-agent <ID> approve` sets `planned`, and only the requester's
  `space-agent <ID> accept` merges a node and sets `done`. Never treat an
  artifact or an agent's statement as approval or acceptance, and never
  run `approve` or `accept` yourself.
  Record other changes (`blocked`, edits, links) in the same change as
  the work, and run `tools/harness/check-invariants roadmap` before
  committing a roadmap edit (it also checks the generated "Ready and
  active" list).
- Each detailed node states a verification level and recommended model
  tiers (plan / exec / verify). Apply verification in proportion to
  risk; do not copy CORE-01's rigour to other nodes. If your session's
  tier proves insufficient, say so and recommend escalation.
- Do not put status lines in task specs, design documents or decision
  records; name the node ID and point to the roadmap instead.
- Keep the node tables and the Mermaid graph in sync and acyclic.

Which artifacts a node needs depends on its type; see "Artifacts by
node type" in the roadmap. In short:

- Task specs (`docs/tasks/`) hold requirements and acceptance criteria.
  They are required for `impl` nodes with independent acceptance tests
  or binding numerical targets, and optional otherwise. Write them when
  the node becomes ready. The requester approves them.
- ExecPlans hold the design, decisions and progress.
- `design` nodes produce design documents or decision records in
  `docs/decisions/`; `research` nodes produce reports there.
- Name new artifacts with their node ID, e.g.
  `docs/tasks/CORE-02-frames-and-time.md`.

Each node follows "Workflow per node" in the roadmap:

1. A planning agent drafts the task spec (if needed) and the first
   ExecPlan, may prototype, writes no production code, then stops.
2. The requester approves both with `space-agent <ID> approve`, which
   publishes the approved spec to `main` and sets the node `planned`;
   starting the implementer then records `in-progress`.
3. A verification agent designs, freezes and runs the acceptance
   suite from the approved contract and reports failures directly to
   the implementation agent (see Verification below).
4. The implementation agent owns and updates the ExecPlan as it works
   and makes internal design decisions on its own. It never reads or
   edits the acceptance suite and never edits the task spec.
5. Once a candidate is ready, a fresh review session
   (`space-agent roadmap --review <ID>`) runs the semantic checks and
   records them in `docs/verification/<ID>/consistency.md`; the
   requester then accepts with `space-agent <ID> accept`.
6. If a requirement proves incorrect, ambiguous, infeasible or
   unnecessarily restrictive, any agent records a change request with
   evidence and marks the node `blocked`; never diverge silently.

## Version control

Follow "Version control" in the roadmap. In short:

- Commit roadmap status changes (claiming a node, `blocked`, `done`)
  straight to `main` as small commits touching only `docs/roadmap.md`.
  Do not start a node whose claim you could not commit.
- Do node work on branch `node/<ID>-<slug>` in its own git worktree,
  never directly on `main` and never in another agent's working tree.
- One node has one worktree for its whole life, at
  `.claude/worktrees/<ID>-<slug>` inside the repository (ignored by
  git). Never put a worktree in a separate folder outside the repository.
- Commit at every checkpoint: drafts of the task spec and ExecPlan,
  each ExecPlan milestone, and whenever you stop work. Start messages
  with the node ID.
- Before acceptance, merge `main` into the node branch and rerun the
  tests. A node is `done` only once its branch is accepted and merged.
- Stage only your own changes; never commit another agent's work,
  acceptance tests you did not write, secrets, build output or
  `.claude/settings.local.json`.

## Git workflow

Perform all development within the assigned Git worktree.
Do not create additional repository copies or move work
between directories to circumvent sandbox restrictions.

Commit changes to the assigned branch. Integration
between branches must use Git.

If sandbox restrictions prevent necessary Git operations,
report the exact failing command and error.

### Worktrees and sessions

- Start every role session with `tools/harness/space-agent <ID>
  planner|implementer|verifier` or `space-agent roadmap`
  (`tools/harness/README.md`). It checks the node's status and
  dependencies, creates or reuses the node's worktree, applies the
  role's permissions and starts Claude in the right directory. Do not
  create node worktrees or role sessions by hand.
- The planning and implementation agents work in the node's worktree in
  turn, each in its own session, never two at once.
- Make roadmap status commits from the main checkout, not from inside a
  node worktree. A session isolated in a worktree cannot commit to
  `main`; leave the worktree (keeping it) or use a separate session.
- Do not rewrite commits that are already on `main` or that another
  branch has merged; add a new commit instead.

### Requirements and verification

`docs/verification/README.md` is the canonical policy for requirement
changes and verification; follow it rather than this summary when they
differ.

- The approved task spec on `main` (with the contract documents it
  lists) is authoritative over ExecPlans, documentation and code. All
  externally observable requirements, the public API, tolerances,
  ranges and metric definitions live there, never only in an ExecPlan.
  A decision recorded elsewhere, even the requester's, has no force
  until it is in the spec.
- Every ExecPlan, freeze record and verification report names the
  contract revision it is based on. After an approved change, affected
  work resumes only once its artifacts name the new revision.
- Implementation and planning agents never read or modify the
  acceptance suite. They read reports from `docs/verification/<ID>/`
  on `main` (`git show main:<path>`), fix the underlying defect, add a
  development regression test and commit `<ID>: candidate C<n>`.
- Verification agents work from the current contract only, never open
  the node worktree, ExecPlan or development tests, freeze the suite
  before evaluating, and commit reports without waiting for approval.
- Run `tools/harness/check-invariants <ID> --stage handoff|acceptance`
  before handoff and before acceptance; its REVIEW items still need a
  semantic review. Record a review result honestly: `pending` for what
  was not checked, `finding` for an inconsistency, never `pass` to
  unblock acceptance.
- Only the requester approves requirement changes, changes to a frozen
  suite and final acceptance. Skipped, missing or incomplete
  verification is never a pass.

## Build and verification

- Use the project's Gradle wrapper.
- Run relevant tests before reporting a task as complete.
- Report failing tests and unresolved limitations explicitly.
- Do not modify independent acceptance tests.

## Documentation

Consult these documents when relevant to the task:

- `docs/vision.md`: Product goals and long-term direction.
- `docs/architecture.md`: System boundaries and design decisions.
- `docs/roadmap.md`: Milestone dependency graph and node status.
- `docs/tasks/`: Task-specific specifications.
- `docs/decisions/`: Design documents, decision records and research reports.
- `docs/verification/`: Requirement change control and verification policy, and per-node verification records.

If documentation appears stale or out of date relative to the source code, tests, or task, mention that explicitly.