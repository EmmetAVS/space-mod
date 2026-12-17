# Run space-agent roles through Claude Code and OpenCode

This maintenance ExecPlan follows `PLANS.md`. It changes the harness itself and has no roadmap node or node acceptance artifacts.

## Purpose / Big Picture

Keep the `space-agent NODE planner`, `approve`, `implementer`, `verifier`, `accept` and `space-agent roadmap` workflow while allowing the requester to select an exact model independently of the role. The existing worktrees, decisions and evidence stay usable. GitHub Copilot uses OpenCode's native connection and account-specific inventory.

## Progress

- [x] Inspected `main` at `f5da7f7`, confirmed it matches the remote, and created `harness/provider-parity` in a separate maintenance worktree.
- [x] Implemented explicit Copilot consent, isolated credential handling, live inventory checks, exact model and variant validation, and private Copilot sessions.
- [x] Confirmed a real Copilot Auto `efficiency` tool call with the isolated credential; confirmed removal afterward.
- [x] Implemented scoped OpenCode roadmap publication, OpenCode verifier handoff, resume validation, and provider-scoped scout selection.
- [x] Passed the live OpenCode role enforcement checks and the live Claude Code scout checks using isolated state.
- [x] Passed the default harness suite (270 passed, 7 opt-in tests skipped); leave the maintenance branch unmerged for requester review.

## Surprises & Discoveries

OpenCode 2.5.1 stores Copilot device OAuth with the same value in `access` and `refresh`, and `expires: 0`; the normal short-lived token path cannot lend it. The real account briefly listed fixed models from the public startup catalog, then native discovery replaced them with Auto only. A fresh OpenCode process could reject Auto before its credential's model inventory arrived even when discovery had already succeeded in another process.

## Decision Log

The requester approved a provider-specific, disabled-by-default Copilot credential path. The role's shell can read the credential; cleanup removes the local copy and GitHub controls revocation. The client and serving process use the same password-protected private OpenCode server inside the role sandbox, so the validated account inventory is available when the client selects a model.

The OpenCode roadmap uses a separate draft branch so the process has no main-ref write access. The launcher validates each commit's paths and the resulting roadmap, and publishes under the existing short Git lock. Claude Code keeps its existing roadmap location and conversation history.

The verifier's detached evaluation worktree is prepared by the launcher at an exact candidate SHA. The agent can write the frozen suite and build outputs there, while candidate code and checkout metadata stay read-only. It restarts at a committed checkpoint for a newer candidate. Existing acceptance checks remain in `invariants.py`.

## Context and Orientation

`tools/harness/space-agent` owns worktrees, eligibility, Git publication and requester commands. `backends.py` maps committed role profiles to OpenCode tool rules and the macOS sandbox, called Seatbelt. `opencode_auth.py` handles isolated credential storage. `delegation.py` configures one optional native scout, a subagent that investigates for the session's lead. `models.json` and `tiers.json` map user selections to runtime model IDs. `usage.py` reads usage already recorded in runtime state.

## Plan of Work

First, preserve default model selection and allow explicit aliases and native model variants. Use the selected provider's connection only. Next, restrict OpenCode verifier and roadmap process access, then exercise permitted Git actions and prohibited tool actions against throwaway repositories. Finally, run the default suite and real runtime probes and document the release requirements and migration.

## Concrete Steps and Validation

From the maintenance worktree, run:

    python3 -m unittest discover -s tools/harness/tests
    SPACE_AGENT_LIVE_OPENCODE=1 python3 -m unittest discover -s tools/harness/tests -p test_backends.py -k LiveOpenCode -v
    SPACE_AGENT_LIVE_DELEGATION=1 python3 -m unittest discover -s tools/harness/tests -p test_delegation.py -k LiveClaude -v

Pass a temporary `SPACE_AGENT_STATE` to the real enforcement commands during maintenance so they cannot change the unlock state of ongoing user sessions. These tests use fake model responses and native tools; they consume no model quota. The harness README describes the separate small, opt-in real credential test. It must find the account model, complete a tool call and remove its credential copy.

## Idempotence and Recovery

Tests use throwaway repositories. Production checkout or publication failures keep existing drafts and candidate evidence. Existing node and verifier worktrees retain their locations. Resume checks never create a new conversation for an unknown ID. The requester reviews the maintenance branch before integration.

## Interfaces and Dependencies

The existing Python and Git runtime remains sufficient for the launcher. OpenCode requires the operating system's Seatbelt executable and a matching live enforcement result. Native OpenCode device sign-in and Copilot billing stay with their respective runtimes. No network calls to GitHub's inference API are implemented in the harness.

## Outcomes & Retrospective

The real account discovered `github-copilot/auto`, including the `efficiency`, `balance` and `intelligence` routing tiers. The opt-in `efficiency` smoke test completed a write tool call and credential cleanup. No fixed worker was offered to this account.

The macOS/OpenCode 2.5.1 live suite passed 122 checks, including frozen-suite restoration into a detached candidate, packed-tag protection, manifest verification, a real evaluation command, recognized acceptance evidence, held-out isolation, and validated roadmap publication. Claude Code 2.1.351 passed the live scout checks. These runs use simulated inference and do not consume subscription usage.

Revision note: recorded the approved maintenance plan together with the runtime discoveries that affect validation and lifecycle design.
