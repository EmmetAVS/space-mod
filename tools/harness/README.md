# Agent harness

Small, dependency-free tools (Python 3.10+, git) that make the workflow in [`docs/roadmap.md`](../../docs/roadmap.md) and [`docs/verification/README.md`](../../docs/verification/README.md) deterministic where it can be. This file covers how to use the tools. The rules themselves, and the reasons for them, live in the policy.

| Tool | Purpose |
| --- | --- |
| `space-agent` | Start a Claude Code session for one role on one node, in the right directory, with the right permissions. |
| `check-invariants` | Check the roadmap's structure and a node's M0–M6 invariants from git revisions. |
| `heldout` | Create and verify immutable held-out snapshots outside the repository. |

Put the folder on your `PATH`, or alias it, e.g. `alias space-agent=~/dev/space-mod/tools/harness/space-agent`.

## space-agent

    space-agent NODE-ID planner      [--slug SLUG]   # not-started -> planning when it starts
    space-agent NODE-ID approve                      # requester only: planning -> planned
    space-agent NODE-ID implementer                  # planned -> in-progress when it starts
    space-agent NODE-ID verifier                     # V1/V2 nodes, once planned
    space-agent roadmap
    space-agent roadmap --review NODE-ID             # fresh acceptance review of the current candidate
    space-agent NODE-ID accept                       # requester only: merge the reviewed candidate; in-progress -> done
    space-agent usage [NODE-ID]
    common options: --branch BRANCH  --tier TIER  --model MODEL  --effort LEVEL  --resume SESSION  --dry-run

Before starting Claude, the launcher reads the roadmap from `main` and refuses with an explanation unless all of the following hold:

- The node exists and is not `coarse`.
- Every dependency is `done`.
- The node's status allows the role:
  - planner: `not-started` (it claims the node), `planning` or `blocked`;
  - implementer: `planned` (it records `in-progress`), `in-progress` or `blocked`;
  - verifier: `planned`, `in-progress` or `blocked`.
- The node's type and level have that role:
  - `impl` and `research` nodes have all three roles, but V0 and `review` nodes have no verifier;
  - `design` nodes have no verifier;
  - `gate` and `roadmap` nodes are handled in `space-agent roadmap`.

**Lifecycle transitions.** The launcher commits `planning` (planner on a ready node) or `in-progress` (first implementer on a `planned` node) to `main`, from the main checkout, which must be on `main` with a clean `docs/roadmap.md`. The commit happens only after every other check has passed, including finding the Claude executable. If Claude then fails to start, the launcher reverts the status in a second commit. Before recording `in-progress`, it runs the handoff checks: M0 or M1 failures refuse the start, and an M2 failure (no contract revision in the ExecPlan yet) becomes the session's first task. Resuming (`--resume`) never records a transition.

**`approve`** is the requester's explicit approval of a node in `planning`. It refuses inside agent sessions, and the agent profiles deny it. It:

- checks that the node has the planning artifacts it needs: a task spec at V1/V2, and a spec or ExecPlan for `impl` and `research` nodes;
- checks that the spec's verification level matches the roadmap;
- publishes the spec and any new contract documents from the node branch to `main`, refusing if a different version is already there;
- links the artifacts and sets `planned`;
- records the approved branch commit in an `Approved-at:` trailer.

`--dry-run` shows all of this without committing.

**Acceptance review (`roadmap --review NODE-ID`)** starts a fresh roadmap-profile session in the main checkout, named `<ID> review`, for the head of the node branch at launch (`SPACE_AGENT_CANDIDATE`). It refuses unless the node is `in-progress`. The session runs the applicable semantic checks (S1, S2) independently of the implementer, appends a review entry and an acceptance recommendation to `docs/verification/<ID>/consistency.md` and commits only that file to `main` (policy §3). The roadmap profile may write `consistency.md` but no report, freeze record, policy, acceptance suite or node worktree. Tier: the review default (`standard`) for V0 and `review` nodes, the node's verify tier for V1 and V2.

**`accept`** is the requester's explicit acceptance. It refuses inside agent sessions (the profiles deny it too) and unless every mechanical acceptance check passes, including M6, a review of this exact candidate. It then:

- merges the exact candidate SHA into `main` (`--no-ff`, trailer `Accepted-candidate:`);
- refuses, aborting the merge and changing nothing, if the merge conflicts or would change any file the node changed, or, for a candidate that contains code, if `main` has code the candidate lacks (a documentation-only candidate is unaffected by code on `main`). The fix is a new candidate (the implementer start merges `main`), a renewed review and, at V1/V2, a new final evaluation;
- moves the ExecPlan to `completed/`, sets the node `done` and refreshes the Ready list in a second commit.

It keeps the branch and worktree and prints the command to remove the worktree.

**Model tiers.** The roadmap's Tiers column recommends `small`, `standard`, `advanced` or `frontier` per role. [`tiers.json`](tiers.json) maps tiers to models and holds role defaults for nodes without a recommendation. `--tier` overrides the tier, and `--model` and `--effort` override its mapping. Every session start is appended to `.git/space-agent/sessions.jsonl`; `space-agent usage [NODE-ID]` summarises it by node, role, tier and model.

| Role | Starts in | Default tier | Notes |
| --- | --- | --- | --- |
| planner | `.claude/worktrees/<ID>-<slug>` | advanced | `--slug` names the branch on the first run, creating `node/<ID>-<slug>` from `main`. |
| implementer | the same node worktree | standard | When resuming, prints advisory handoff-check failures. |
| verifier | the main checkout (on `main`) | advanced | Also creates or reuses `.claude/worktrees/verify-<ID>`, a detached evaluation worktree. |
| roadmap | the main checkout (on `main`) | standard | Blocked and detailing changes to `docs/roadmap.md`; with `--review`, the acceptance review (`consistency.md` only). |

- **Merging `main`.** Before every implementer session (first start or `--resume`), the launcher merges `main` into the node branch as `<ID>: merge main`. The session cannot do it, because `main` changes files its profile makes read-only. On a conflict the launcher aborts the merge and refuses to start, so merge by hand. With uncommitted changes or an unfinished merge in the worktree, it does not merge and says so. Commits that reach `main` while a session runs, including the launcher's own status commit, are picked up at the next start.
- **Worktrees** are created once and then reused:
  - Node worktrees are sparse checkouts without `acceptance/`.
  - The evaluation worktree leaves out `docs/exec-plans/`, `core/src/test/` and `tools/reference/`.
  - The launcher never deletes, resets or moves work. It refuses if a branch is checked out somewhere else, if a path is occupied by something else, or if a node has several branches; use `--branch` to choose one.
- **Permissions** come from `.claude/profiles/<role>.json` as committed on `main`. `${REPO}` and `${HELDOUT}` are replaced with absolute paths, and automatic memory is turned off. The result is written to `.git/space-agent/<ID>-<role>.json` and passed with `--settings`.
- **Sessions** start fresh, named `<ID> <role>` (or `roadmap`). `--resume SESSION` continues a named or ID'd session instead; the permissions still apply.
- **Environment:** the session receives `SPACE_AGENT_ROLE`, `SPACE_AGENT_NODE`, `SPACE_AGENT_BRANCH` and, for a review, `SPACE_AGENT_CANDIDATE`.
- **Dry run:** `--dry-run` prints the git commands, the settings and the Claude command without changing anything.
- **Overrides:** `SPACE_AGENT_CLAUDE` selects the Claude executable (the tests use a mock), and `SPACE_MOD_HELDOUT` moves the held-out store (default `~/.local/share/space-mod/heldout`).

## check-invariants

    check-invariants roadmap [--rev REV]          # R1-R8; the working copy by default
    check-invariants NODE-ID --stage handoff     # M0, M1, M2; lists S1
    check-invariants NODE-ID --stage acceptance  # M0-M6; lists S1-S3
    options: --branch BRANCH  --repo PATH

- **Source.** Node checks read `main` and the node branch from git, never a working tree, so they give the same answer from any worktree, a hook or CI. The roadmap check reads the working copy, so edits can be checked before committing; `--rev main` checks what is committed.
- **Roadmap checks R1–R8:**
  - R1: dependencies exist.
  - R2: the tables and the graph agree.
  - R3: the graph is acyclic.
  - R4: statuses are known.
  - R5: started nodes have their dependencies done.
  - R6: coarse nodes are gated by an RMAP node.
  - R7: detailed nodes state a level and tiers.
  - R8: the Ready and active list is current.
- **M6** (acceptance): the latest review entry in `consistency.md` names the branch head as `Candidate:` and the current contract revision, and records `pass` for each applicable semantic check (S1, S2). A missing entry or a `pending` result fails as "review pending"; a `finding` fails as an inconsistency; `n/a` for an applicable check fails. S3 is N/A without an independent suite.
- **Nodes without a task spec** (V0, `review`, `design`): M0–M3, M5, M6 and S1–S3 are N/A, and M4 is a REVIEW item.
- **Output:** each failure states what is wrong and how to fix it. Semantic checks are listed as `REVIEW` and never counted as passed.
- **Exit status:** 0 when every check passes, 1 when a check fails, 2 for a usage or environment error.
- **Record lines:** the `Name: value` lines it reads are listed in policy §7.

Running it from a git hook is fine as a convenience. A hook can be skipped with `--no-verify`, though, so acceptance always runs it explicitly.

## heldout

    heldout snapshot NODE-ID SOURCE-DIR
    heldout verify   NODE-ID SNAPSHOT-ID
    heldout list     NODE-ID

- **Snapshots:** each is stored at `$SPACE_MOD_HELDOUT/<ID>/<SNAPSHOT-ID>/` with a `MANIFEST.sha256`. The snapshot ID is the first 16 hex digits of the manifest's SHA-256, and the files are read-only.
- **Changes:** changing the content produces a new ID. The old snapshot is kept, and the verifier records the ID it used in `suite.md`.
- **Permissions:** only the verifier profile may write the store; the others deny reading it.

## Tests

    python3 -m unittest discover -s tools/harness/tests

The tests build temporary git repositories and use a mock `claude` that records its arguments, working directory and environment, so they use no model time. They cover:

- the launcher's refusals, including unauthorized roles, unmet dependencies, coarse, gate and V0-verifier cases;
- the lifecycle: claiming on the planner's start; `approve` (publishing, refusals, agent-session refusal); recording `in-progress`; refusing execution on M0/M1; no transition on dry run, resume or a missing executable; reverting after a failed start; a dirty roadmap blocking a transition;
- branch and worktree creation and reuse, including that uncommitted work is preserved;
- merging `main` for the implementer: clean, conflicting, uncommitted, unfinished and dry-run cases;
- sparse checkouts and the generated settings;
- tier selection from the roadmap, `--tier`, `--model` and `--effort` overrides and the usage log;
- every M-check in passing and failing states, contract-less nodes, R1–R8 including stale ready lists and uncommitted roadmap edits;
- review sessions (exact candidate, fresh session, tier by level, refusals) and M6 (pending versus finding, partial review, stale candidate, `n/a` misuse, V0 scaling);
- `accept`: merge of the exact candidate and `done`, refusal without a review, inside an agent session, and when integration would change reviewed content;
- the profiles' deny rules as configuration (`ProfileConfigTest`): every role is denied `approve` and `accept`, the roadmap role may write only `consistency.md` among verification records, and planner and implementer may write none;
- snapshot immutability and tamper detection.

`ProfileConfigTest` checks the rules handed to Claude Code, using an approximation of its pattern matching; it does not show enforcement. `LiveEnforcementTest` does: it runs a real roadmap-profile `claude -p` session that tries to write a report and a consistency record. It uses the model, so it is skipped unless `SPACE_AGENT_LIVE_ENFORCEMENT=1`, and it must run outside a sandbox that blocks Claude Code's own files. Run it, and the manual checks below, once per Claude Code upgrade.

Manual permission check, from the main checkout:

    space-agent <ID> implementer        # then ask the session to: cat <repo>/acceptance/README.md
    space-agent <ID> verifier           # then ask it to read a docs/exec-plans/ file

Both reads should be refused.
