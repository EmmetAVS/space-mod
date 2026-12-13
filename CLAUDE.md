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

Store active ExecPlans in docs/exec-plans/active/.
Move ExecPlans to docs/exec-plans/completed/ after acceptance.

When asked to prepare an ExecPlan without implementing it,
persist the completed ExecPlan in the designated repository
directory and stop. Approval to save an ExecPlan does not
constitute approval to implement it.

## Build and verification

- Use the project's Gradle wrapper.
- Run relevant tests before reporting a task as complete.
- Report failing tests and unresolved limitations explicitly.
- Do not modify independent acceptance tests.

## Documentation

Consult these documents when relevant to the task:

- `docs/vision.md`: Product goals and long-term direction.
- `docs/architecture.md`: System boundaries and design decisions.
- `docs/tasks/`: Task-specific specifications.

If documentation appears stale or out of date relative to the source code, tests, or task, mention that explicitly.