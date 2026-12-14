# Agent harness

Small, dependency-free tools (Python 3.10+, git) that make the workflow in [`docs/roadmap.md`](../../docs/roadmap.md) and [`docs/verification/README.md`](../../docs/verification/README.md) deterministic where it can be. This file covers how to use the tools. The rules themselves, and the reasons for them, live in the policy.

| Tool | Purpose |
| --- | --- |
| `space-agent` | Start a Claude Code session for one role on one node, in the right directory, with the right permissions. |
| `check-invariants` | Check the roadmap's structure and a node's M0–M5 invariants from git revisions. |
| `heldout` | Create and verify immutable held-out snapshots outside the repository. |

Put the folder on your `PATH`, or alias it, e.g. `alias space-agent=~/dev/space-mod/tools/harness/space-agent`.

## space-agent

    space-agent NODE-ID planner      [--slug SLUG]
    space-agent NODE-ID implementer
    space-agent NODE-ID verifier
    space-agent roadmap
    common options: --branch BRANCH  --model MODEL  --effort LEVEL  --resume SESSION  --dry-run

Before starting Claude, the launcher reads the roadmap from `main` and refuses with an explanation unless all of the following hold:

- The node exists and is not `coarse`.
- Every dependency is `done`.
- The node's status allows the role:
  - planner: `planning` or `blocked`;
  - implementer: `in-progress` or `blocked`;
  - verifier: `in-progress` or `blocked`.
- The node's type has that role:
  - `impl` and `research` nodes have all three roles;
  - `design` nodes have no verifier;
  - `gate` and `roadmap` nodes are handled in `space-agent roadmap`.

| Role | Starts in | Default model / effort | Notes |
| --- | --- | --- | --- |
| planner | `.claude/worktrees/<ID>-<slug>` | sonnet / high | `--slug` names the branch on the first run, creating `node/<ID>-<slug>` from `main`. |
| implementer | the same node worktree | sonnet / medium | Prints advisory handoff-check failures before starting; they are often the implementer's to fix. |
| verifier | the main checkout (on `main`) | sonnet / high | Also creates or reuses `.claude/worktrees/verify-<ID>`, a detached evaluation worktree. |
| roadmap | the main checkout (on `main`) | sonnet / medium | Claims, status changes and detailing of `docs/roadmap.md`. |

- **Worktrees** are created once and then reused:
  - Node worktrees are sparse checkouts without `acceptance/`.
  - The evaluation worktree leaves out `docs/exec-plans/`, `core/src/test/` and `tools/reference/`.
  - The launcher never deletes, resets or moves anything. It refuses if a branch is checked out somewhere else, if a path is occupied by something else, or if a node has several branches; use `--branch` to choose one.
- **Permissions** come from `.claude/profiles/<role>.json` as committed on `main`. `${REPO}` and `${HELDOUT}` are replaced with absolute paths, and automatic memory is turned off. The result is written to `.git/space-agent/<ID>-<role>.json` and passed with `--settings`.
- **Sessions** start fresh, named `<ID> <role>` (or `roadmap`). `--resume SESSION` continues a named or ID'd session instead; the permissions still apply.
- **Environment:** the session receives `SPACE_AGENT_ROLE`, `SPACE_AGENT_NODE` and `SPACE_AGENT_BRANCH`.
- **Dry run:** `--dry-run` prints the git commands, the settings and the Claude command without changing anything.
- **Overrides:** `SPACE_AGENT_CLAUDE` selects the Claude executable (the tests use a mock), and `SPACE_MOD_HELDOUT` moves the held-out store (default `~/.local/share/space-mod/heldout`).

## check-invariants

    check-invariants roadmap
    check-invariants NODE-ID --stage handoff     # M0, M1, M2; lists S1
    check-invariants NODE-ID --stage acceptance  # M0-M5; lists S1-S3
    options: --branch BRANCH  --repo PATH

- **Source:** it reads `main` and the node branch from git, never a working tree, so it gives the same answer from any worktree, a hook or CI.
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

- the launcher's refusals;
- branch and worktree creation and reuse, including that uncommitted work is preserved;
- sparse checkouts;
- the generated settings;
- `--resume` and model and effort overrides;
- `--dry-run`;
- every M-check, in passing and failing states;
- roadmap drift and cycles;
- snapshot immutability and tamper detection.

The tests do not cover whether Claude Code actually enforces the generated deny rules inside a live session. Check that by hand once per Claude Code upgrade (see the commands below).

Manual permission check, from the main checkout:

    space-agent <ID> implementer        # then ask the session to: cat <repo>/acceptance/README.md
    space-agent <ID> verifier           # then ask it to read a docs/exec-plans/ file

Both reads should be refused.
