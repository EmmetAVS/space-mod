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
- Update the node's status in the same change as the work: `planning`
  when writing its task spec or ExecPlan, `in-progress` when
  implementation starts, `blocked` (with the reason) when waiting on
  something else, `done` once accepted. Link its artifacts and refresh
  the "Ready and active" list.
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
2. The requester approves both and explicitly hands the ExecPlan to
   an implementation agent.
3. Independent acceptance tests are written by the requester or by an
   agent that has not seen the ExecPlan, never by the planning or
   implementation agent.
4. The implementation agent owns and updates the ExecPlan as it works.
   It never edits the task spec or the acceptance tests.
5. If the task spec cannot be met, the implementation agent records the
   evidence, marks the node `blocked` and asks the requester.

## Version control

Follow "Version control" in the roadmap. In short:

- Commit roadmap status changes (claiming a node, `blocked`, `done`)
  straight to `main` as small commits touching only `docs/roadmap.md`.
  Do not start a node whose claim you could not commit.
- Do node work on branch `node/<ID>-<slug>` in its own git worktree,
  never directly on `main` and never in another agent's working tree.
- Commit at every checkpoint: drafts of the task spec and ExecPlan,
  each ExecPlan milestone, and whenever you stop work. Start messages
  with the node ID.
- A node is `done` only once its branch is accepted and merged.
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

If documentation appears stale or out of date relative to the source code, tests, or task, mention that explicitly.