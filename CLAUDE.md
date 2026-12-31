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
  proceed. The launcher records `planning` and `in-progress`; only the
  requester's `space-agent <ID> approve` sets `planned` (and publishes
  the spec), and only the requester's `space-agent <ID> accept`
  integrates a node and sets `done`. Never treat an artifact or an
  agent's statement as approval or acceptance, and never run `approve`
  or `accept` yourself. Roadmap sessions run
  `tools/harness/check-invariants roadmap` before committing a roadmap
  edit and commit promptly.
- Each detailed node states a verification level and recommended model
  tiers (plan / exec / verify). Apply verification in proportion to
  risk; do not copy CORE-01's rigour to other nodes. If your session's
  tier proves insufficient, say so and recommend escalation.
- Do not put status lines in task specs, design documents or decision
  records; name the node ID and point to the roadmap instead.
- Keep the node tables and the Mermaid graph in sync and acyclic.
- Keep nodes few and coherent: widen an unstarted node that overlaps, or
  that players would see as the same feature, instead of adding one
  (rule 8 in the roadmap).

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

1. A planning agent drafts the task spec (if needed) and the ExecPlan,
   may prototype, writes no production code, commits and stops.
2. The requester approves with `space-agent <ID> approve`.
3. The implementation agent owns the ExecPlan, makes internal design
   decisions on its own, runs the development tests and commits
   `<ID>: candidate C<n>` whose message states the contract revision,
   the test commands and results, significant decisions and
   limitations. That message is the acceptance evidence for routine
   work. It never reads acceptance suites or edits the task spec.
4. For V1 and V2 nodes, a verification agent authors an independent
   acceptance suite from the contract on its own branch, evaluates
   candidates and commits reports there; the implementer reads them.
5. The requester accepts with `space-agent <ID> accept`.
6. If an approved, externally observable requirement proves incorrect,
   ambiguous, infeasible or unnecessarily restrictive, record
   `CR-<n> (proposed)` with evidence and stop the dependent work; never
   diverge silently. Internal decisions need no CR.

## Version control

Follow "Version control" in the roadmap. In short:

- Work only in the worktree the launcher gave you, on its branch:
  `node/<ID>-<slug>` (planner, implementer) or `verify/<ID>`
  (verifier). Never work in the main checkout or another agent's
  worktree; only the launcher's short commands change `main`.
- Commit at every checkpoint: drafts of the task spec and ExecPlan,
  each ExecPlan milestone, and whenever you stop work. Start messages
  with the node ID.
- The launcher merges `main` into your branch when your session starts.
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

- Start every session with `tools/harness/space-agent <ID>
  planner|implementer|verifier` or `space-agent roadmap`
  (`tools/harness/README.md`). It checks eligibility, creates or reuses
  the worktrees, applies the role's permissions and starts Claude in
  the right directory. Do not create worktrees or sessions by hand.
- The planning and implementation agents use the node's worktree in
  turn, never two at once. The verifier has its own worktrees and may
  run alongside the implementer.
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
- Candidates and verification reports name the contract revision they
  are based on.
- Implementation and planning agents never read or modify acceptance
  suites. The implementer reads reports with `git log verify/<ID> --
  docs/verification/<ID>/` and `git show verify/<ID>:<path>` (the
  launcher shows the latest at start), fixes the underlying defect,
  adds a development regression test and commits the next candidate.
- Verification agents work from the current contract only, never open
  node worktrees, ExecPlans or development tests, freeze the suite
  before evaluating, evaluate in their evaluation worktree, and commit
  reports on `verify/<ID>` without waiting for anyone.
- Only the requester approves requirement changes and accepts work.
  Skipped, incomplete or errored verification is never a pass.

## Build and verification

- Use the project's Gradle wrapper.
- Run relevant tests before reporting a task as complete.
- Report failing tests and unresolved limitations explicitly.
- Do not modify independent acceptance tests.
- Checks in the running game: write a session in `sessions/` for
  `tools/session/` (its README is the guide) with only your steps and
  values. Do not write a launcher, simulated players, an overlay or a
  recorder of your own. Run it with `--headless` before asking the
  requester to play it, and start the analysis from the run's
  `summary.md`. Acceptance suites do not use this tool.

## Documentation

Consult these documents when relevant to the task:

- `docs/vision.md`: Product goals and long-term direction.
- `docs/architecture.md`: System boundaries and design decisions.
- `docs/roadmap.md`: Milestone dependency graph and node status.
- `docs/tasks/`: Task-specific specifications.
- `docs/decisions/`: Design documents, decision records and research reports.
- `docs/verification/`: Requirement change control and verification policy, and per-node verification records.

If documentation appears stale or out of date relative to the source code, tests, or task, mention that explicitly.