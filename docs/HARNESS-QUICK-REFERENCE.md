# Space Mod — Harness Quick Reference

## 1. Mental model

One Git repository, one development worktree per node, separate agent sessions (Claude Code by default, or OpenCode) for planning and execution. V1/V2 nodes also have a verifier worktree and an evaluation worktree.

**My job:** choose nodes, approve requirements, review results, accept completed work. Agents handle implementation, tests, commits and reports. The launcher handles worktree creation, model selection, permissions, status changes and normal integration.

## 2. Setup (once)

In `~/.zshrc`:

```sh
alias sa="$HOME/dev/space-mod/tools/harness/space-agent"
```

Run `source ~/.zshrc` in the current terminal. `type sa` should identify the alias, not macOS's built-in `sa` command. Run commands from the main repository checkout (`~/dev/space-mod`). Without the alias, use `tools/harness/space-agent`.

## 3. Normal workflow

Check `docs/roadmap.md` → **Ready and active** to find eligible nodes. Dependencies must be done.

```sh
sa NODE planner       # Creates/reuses the node worktree; drafts plan
# Review the plan and requirements; ask planner to revise if needed
sa NODE approve       # Publishes approved requirements to main
sa NODE implementer   # Executes in the same worktree, fresh session
# Review completed deliverable and evidence
sa NODE accept        # Checks, integrates, marks done, unlocks dependencies
```

For **V1/V2 only**, also start this in a separate terminal after approval:

```sh
sa NODE verifier
```

Verifier and implementer may work in parallel. Implementer commits candidates; verifier independently writes tests, evaluates candidates and commits reports. Resume the relevant agent as needed until final verification passes. No intermediate candidate approval or manual report transfer is required. Agents do not automatically wake each other.

### Which workflow does a node use?

| Type / level | Deliverable / evidence | Verifier? |
|---|---|---|
| Research / review | Research report or prototype evidence (PLAT-01) | No |
| Design / review | Architecture or decision record (CORE-02) | No |
| Implementation / V0 | Code, development tests (PLAT-02, SPACE-01) | No |
| Implementation / V1 | Code, independent acceptance tests (CORE-03) | Yes |
| Implementation / V2 | V1 plus held-out cases (CORE-01) | Yes |
| Gate | Demonstrate integrated functionality (DEMO-1); record result via `sa roadmap` | No separate session |
| Roadmap | Detail or revise future nodes via `sa roadmap` (RMAP nodes) | No |

`implementer` means executor for research/design too. The node prefix is a subsystem name, not a verification level. Use the roadmap's Type and Level columns.

## 4. Commands I may need

| Command | Purpose |
|---|---|
| `sa NODE planner` | Start planning or revise a proposed requirement change |
| `sa NODE approve` | Approve plan / revised requirements (human only) |
| `sa NODE implementer` | Start execution |
| `sa NODE verifier` | Start independent verification (V1/V2 only) |
| `sa NODE accept` | Accept and integrate (human only) |
| `sa NODE accept --dry-run` | Preview acceptance, no changes |
| `sa NODE implementer --resume "NODE implementer"` | Resume a session by name; works for other roles too |
| `sa NODE verifier --dry-run` | Preview launch settings and worktree operations |
| `sa NODE implementer --tier advanced` | Override automatic model tier if justified |
| `sa NODE implementer --model deepseek` | Run on another model; see below |
| `sa models` | List model aliases, backends and availability |
| `sa models github-copilot` | List your Copilot account's selectable model IDs and variants |
| `sa roadmap` | Roadmap maintenance, gates, dependency changes |
| `sa usage` | Inspect session/tier launch history |
| `sa usage NODE` | Also tokens by model (lead vs scout), candidates and verifier verdicts |
| `tools/harness/check-invariants NODE` | Diagnose acceptance checks without integrating |
| `tools/harness/full-run main` | Run every suite on `main`; start it when you stop for the day after accepting nodes. A failure blocks acceptance until it is repaired |
| `tools/harness/check-invariants roadmap` | Validate roadmap structure and ready list |

Replace `NODE` with the actual ID. Default model tiers are selected from the roadmap. Launch a fresh session after permission or major instruction changes, rather than resuming an old conversation.

### Choosing a model

| I want | Command |
|---|---|
| The roadmap's default (Claude) | `sa NODE implementer` |
| A specific Claude model | `sa NODE implementer --model opus` |
| A free hosted model (OpenCode) | `sa NODE implementer --model deepseek` or `--model mimo` |
| GPT on my ChatGPT subscription (OpenCode) | `sa NODE implementer --model gpt`, optionally `--effort low`/`medium`/`high`/`xhigh`/`max` |
| Copilot on my GitHub subscription (OpenCode) | `sa NODE implementer --model copilot-auto` if Auto is offered, or a fixed model from `sa models github-copilot` |
| My local model (OpenCode) | `sa NODE implementer --model local-qwen` |
| Any other OpenCode model | `sa NODE implementer --backend opencode --model provider/model` |

- **First time:** OpenCode is locked until the live enforcement test passes on this Mac. Command: `tools/harness/README.md` → Models and backends.
- **Local model:** bind it in `~/.config/space-mod/models.local.json`, e.g. `{"aliases": {"local-qwen": "ollama/qwen2.5:14b"}}`. LM Studio needs a `baseURL` too; example in the README.
- **Local context:** set `"models": {"<provider/model>": {"context": 32768, "output": 8192}}` in the same file, with `context` equal to the length the model is loaded with. Code Mode is off for local models unless that entry says `"codeMode": true`.
- **Copilot setup:** run `opencode auth login github-copilot`. To lend the native long-lived device credential to a sandboxed session, explicitly set `providers.github-copilot.allowCopilotLogin` to `true` in `~/.config/space-mod/models.local.json`. Cleanup removes the local copy, but the agent can read it while running. `copilot-auto` explicitly asks Copilot to choose a serving model. GitHub reports subscription quota and charges.
- **Other hosted logins:** use the existing OpenCode login. The short-lived OAuth and explicit hosted API-key rules are unchanged. See [the harness README](../tools/harness/README.md#models-and-backends).
- **Switching:** commit, end the session, rerun with another `--model`. The fresh session recovers from Git and the role's files. Roadmap sessions share work through published `main` commits.
- **Resuming:** OpenCode matches the exact model, variant and role workspace, e.g. `--model deepseek --resume last`. Claude Code resumes by its native name or ID.
- **Roles:** model flags work for planners, implementers, eligible verifiers and roadmap. OpenCode uses the macOS sandbox; it does not filter network access.
- **Exact verification:** OpenCode pins the latest candidate when starting `sa NODE verifier`, or accepts `--candidate FULL_SHA` for an earlier submitted candidate. Restart after a checkpoint to load a newer candidate.

### Context and delegation

| I want | Command |
|---|---|
| A normal node session | `sa NODE implementer` |
| My own Claude skills, plugins, MCP servers and settings in the session | `sa NODE implementer --personal` |
| Let the agent hand investigation to a cheaper model (experimental) | `sa NODE implementer --worker auto` |
| Same, choosing the model | `sa NODE implementer --worker sonnet` |

- **Claude node sessions are lean by default:** my personal skills, plugins, MCP servers and user settings are not loaded (deny and ask rules from my settings still apply). `--personal` loads them. The roadmap session is unaffected.
- **Scout** is optional investigation on the lead's provider: Haiku under Claude by default, Luna under `gpt`. Choose `--worker MODEL` or configure `"workers"` in `models.local.json`. Verifier, roadmap and Copilot scouts have no shell. A Copilot account with only Auto cannot delegate; routing and scout use are separate choices.
- **First time:** `--worker` on Claude is locked until its live test passes: `SPACE_AGENT_LIVE_DELEGATION=1 python3 -m unittest discover -s tools/harness/tests -p 'test_delegation.py' -k LiveClaude -v` in a normal terminal. On OpenCode it is covered by the existing live enforcement test.
- **Did it help?** `sa usage NODE`. To count a cheaper model as cheaper, put e.g. `{"haiku": 0.33, "luna": 0.2}` (my own ratios) in `~/.config/space-mod/usage-weights.json`.

## 5. Where work lives

| Workspace | Git branch | Purpose |
|---|---|---|
| Main checkout | `main` | Approved contracts, accepted code, roadmap |
| `.claude/worktrees/NODE-slug/` | `node/NODE-slug` | Planner then implementer; never both at once |
| `.claude/worktrees/verify-NODE/` | `verify/NODE` | Independent suite and reports |
| `.claude/worktrees/eval-NODE/` | Detached at candidate | Run frozen suite against exact candidate |
| `.claude/worktrees/roadmap/` | `roadmap/maintenance` | OpenCode roadmap edits and validated publication |

The launcher normally merges `main` into the role branch on startup. Short launcher updates to `main` are serialized. Claude Code roadmap sessions still work on `main` and should commit promptly. OpenCode roadmap sessions commit on the draft branch; the launcher publishes valid changes on exit and preserves the draft if publication conflicts. Only one roadmap session can run at a time.

**Candidate:** a normal commit named `NODE: candidate C1` (then C2, etc.) with evidence in the message. **Report:** `docs/verification/NODE/R001.md` on the verifier branch. **Frozen suite:** tagged `acceptance/NODE/v1`, etc. Final verification must match the candidate, approved contract and frozen suite. These are agent-managed artifacts.

## 6. Permissions — why, not how

- **Planner:** reads project context, writes proposed spec and plan. Does not implement production code.
- **Implementer:** reads approved requirements, writes implementation and development tests; cannot change the contract or inspect independent test cases.
- **Verifier:** reads approved contract, writes independent tests and reports, builds/runs candidate; avoids ExecPlans and development tests so it does not inherit the implementer's assumptions.
- **Me:** approve requirements and accept completed nodes. Agents cannot make these decisions.

Sparse checkouts, role instructions and Claude Code permission/sandbox rules reduce accidental leakage and interference. This is **not** a hard security boundary: Git objects and the OS user are shared. Live permission behavior needs actual testing; mocked harness tests alone do not prove it.

## 7. What to review / when to intervene

- **Approve:** Does the spec define the right behavior and success criteria? Is the plan sensible?
- **Accept:** Does the delivered result meet the goal? Review test evidence, major decisions and limitations; for V1/V2 require a final passing report. `accept` checks contract integrity, candidate freshness, required verification and open findings automatically.
- **Requirement change:** Agent raises a proposed change with evidence. Decide whether to approve it. If approved, planner updates the spec and I run `sa NODE approve` again. Internal design choices do not need approval.
- **Interrupted work:** Stop the old session at a safe checkpoint; resume or relaunch through `sa`. Never run two agents in the same worktree simultaneously.
- **Blocked launch/accept:** Read the specific error. If it is a permission bug or merge conflict, preserve work and have it investigated; never blindly stash, reset, overwrite or weaken permissions. Relevant changes on `main` may require a renewed candidate and tests.

## 8. Source of truth

| File | What to look for |
|---|---|
| `docs/roadmap.md` | Ready nodes, dependencies, status, type, level, tiers |
| `docs/tasks/` | What must be built (approved spec) |
| `docs/exec-plans/` | How it is being built, decisions and progress |
| `docs/decisions/` | Research and architectural decisions |
| `docs/verification/README.md` | Verification and requirement-change policy |
| `tools/harness/README.md` | Full command reference and troubleshooting |
| `CLAUDE.md` | Shared project instructions for agents |
| `.claude/profiles/` | Permission implementation (normally no need to edit) |

**Remember:** plan → approve → execute (+ verify if V1/V2) → accept. Only two routine human approval decisions. Everything else is either agent work or an exceptional blocker.
