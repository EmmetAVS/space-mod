# Agent harness

Small, dependency-free tools (Python 3.10+, git) that make the workflow in [`docs/roadmap.md`](../../docs/roadmap.md) and [`docs/verification/README.md`](../../docs/verification/README.md) deterministic where it can be. This file covers how to use the tools. The rules themselves, and the reasons for them, live in the policy.

| Tool | Purpose |
| --- | --- |
| `space-agent` | Start sessions for a role on a node in the right worktree and permissions, and carry out the requester's `approve` and `accept`. |
| `check-invariants` | Check the roadmap's structure, or whether a node may be accepted (M0–M4), from git revisions. |
| `full-run` | Run every accepted acceptance suite against a candidate, for the verifier's final evaluation. |
| `heldout` | Create and verify immutable held-out snapshots outside the repository. |

Put the folder on your `PATH`, or alias it, e.g. `alias space-agent=~/dev/space-mod/tools/harness/space-agent`.

## space-agent

    space-agent NODE-ID planner      [--slug SLUG]   # not-started -> planning; later also revises the spec
    space-agent NODE-ID approve                      # requester only: publish the spec -> planned
    space-agent NODE-ID implementer                  # planned -> in-progress when it first starts
    space-agent NODE-ID verifier [--candidate SHA]   # V1/V2 nodes; exact SHA override on OpenCode
    space-agent NODE-ID accept                       # requester only: integrate the candidate -> done
    space-agent roadmap
    space-agent usage [NODE-ID]
    space-agent models [PROVIDER]                    # aliases, or a provider's models and variants
    common options: --branch BRANCH  --tier TIER  --model MODEL  --backend BACKEND  --effort LEVEL  --resume SESSION  --dry-run
                    --worker auto|MODEL|none  --personal

**Everyday use.** For a node: `planner`, review the plan, `approve`, `implementer` (and `verifier` at V1/V2), review the result, `accept`. Start or resume sessions as needed. The launcher and the agents handle branches, merges, reports and records.

**Eligibility.** Before starting a session the launcher reads the roadmap on `main` and refuses, with an explanation, unless:

- the node exists and is not coarse;
- its dependencies are `done`;
- its status allows the role: planner from `not-started`, `planning`, `in-progress` or `blocked`; implementer and verifier from `planned`, `in-progress` or `blocked`;
- its type has the role: there is no verifier for V0 or `review` nodes, and `gate` and `roadmap` nodes are handled in `space-agent roadmap`.

**Worktrees.** Each long-running session has its own worktree, created once and then reused. The launcher never deletes, resets, moves or overwrites work.

| Role | Works in | Branch | Contents |
| --- | --- | --- | --- |
| planner, then implementer | `.claude/worktrees/<ID>-<slug>` | `node/<ID>-<slug>` (the planner names the slug) | everything except `acceptance/` |
| verifier | `.claude/worktrees/verify-<ID>` | `verify/<ID>`, from `main` | everything except `docs/exec-plans/`, `core/src/test/`, `tools/reference/` |
| verifier (evaluation) | `.claude/worktrees/eval-<ID>` | detached at the candidate | the same, plus the tagged suite restored for the run |
| roadmap (Claude Code) | the main checkout | `main` | Existing workflow and conversation history |
| roadmap (OpenCode) | `.claude/worktrees/roadmap` | `roadmap/maintenance` | No `acceptance/`; sandboxed planning-document edits |

Verifier branches live outside `node/`, so they are never mistaken for a node's development branch.

**At each start** of a planner, implementer or verifier the launcher merges `main` into the session's branch (node or `verify/`), because the sandboxed session cannot. If the worktree has uncommitted changes, or the merge conflicts, it merges nothing and says so. The implementer is also shown any contract problem and the latest verification report, and is told if the ExecPlan still calls a change request `(proposed)` that the spec on `main` records as decided.

**Changes to `main`** are made only by these short commands:

- the `planning` and `in-progress` transitions, recorded once every check has passed and reverted if the session fails to start;
- `approve`;
- `accept`.
- OpenCode roadmap publication, after the agent exits: validate the draft's changed paths, Git history, contracts and roadmap invariants, then integrate under the same lock. A conflict or protected change leaves the draft on `roadmap/maintenance`.

Each builds its commits without touching any working tree, then fast-forwards `main` in the main checkout under a lock (`.git/space-agent/main.lock`). If uncommitted files there would be overwritten, git refuses and nothing changes; nothing is ever stashed or discarded.

**`approve`** is the requester's approval. It refuses inside agent sessions, and the agent profiles deny it.

- For a node in `planning`, it:
  - checks that the spec's level matches the roadmap;
  - publishes the spec and any new contract documents from the node branch to `main` (refusing if `main` already holds a different version);
  - links the artifacts;
  - sets `planned`.
- For an `in-progress` or `blocked` node, it approves a requirement change: it publishes the revised spec from the node branch and sets `in-progress`. It first checks the change request's record (below), and refuses if the branch has never held `main`'s version of a document it would publish: the older copy would undo a change on `main`.
- For either, it marks each document the spec lists under `## Supersedes`.

**Change requests.** Each new change request needs a record in the task spec. `approve` refuses if a field is missing or empty:

```markdown
## Change requests

### CR-1: short title

- Requirement: R3.4
- Cause: why the requirement cannot be met, down to the defect or limit itself
- Where the cause is: the file and node, even if that node is `done`
- Fix at the source: what it would take and cost, and why it is or is not proposed
- Inherited by: the later nodes that must live with the exception, or `none`
```

If an earlier change request already changed the same requirement (R3 and R3.4 count as the same), `approve` also needs a review of the cause. A roadmap session writes it as a record in `docs/decisions/` on `main` that names the node and the earlier requests, and the new request adds `- Cause review: docs/decisions/<file>.md`. For specs without records, the earlier requests are read from the Change history table. These checks show that the reasoning is there, not that it is right: read it.

**Superseding a `done` node's contract.** A new node that replaces part of an accepted spec or decision record lists it, one item per statement:

```markdown
## Supersedes

- `docs/tasks/CORE-06-initial-powered-flight.md`: R4, first bullet
```

`approve` adds a line under the title of each listed document on `main` that points to the new spec, and leaves the rest of its text alone. The new statement applies once the new node is `done`. A document whose own node is not `done` is refused: raise a change request on that node.

**`accept`** is the requester's acceptance. It refuses inside agent sessions. It runs the acceptance checks (below) and refuses, changing nothing, if any fails, saying what to run next. Otherwise it:

1. shows the candidate's message (the implementer's evidence);
2. merges the candidate into `main`;
3. at V1/V2, also merges `verify/<ID>`, provided it changes nothing outside `acceptance/` and `docs/verification/<ID>/`;
4. moves the ExecPlan to `completed/`;
5. sets `done` and refreshes the Ready list.

It keeps all branches and worktrees.

**Model tiers.** The roadmap's Tiers column recommends `small`, `standard`, `advanced` or `frontier` per role. [`tiers.json`](tiers.json) maps tiers to models and holds role defaults. `--tier`, `--model` and `--effort` override them. Every start is logged to `.git/space-agent/sessions.jsonl`; `space-agent usage [NODE-ID]` summarises the log (see [Context, delegation and usage](#context-delegation-and-usage)).

**Other details.** (Claude Code specifics; for OpenCode see [Models and backends](#models-and-backends).)

- **Permissions** come from `.claude/profiles/<role>.json` on `main`. `${REPO}` and `${HELDOUT}` are filled in, and automatic memory is off.
- **Colors**: the prompt bar is purple for a planner, orange for an implementer, green for a verifier and
  blue for the roadmap session, set by passing `/color` as the initial prompt (resumed sessions too).
- **Sessions** start fresh, named `<ID> <role>`; `--resume SESSION` continues one.
- **Environment:** sessions receive `SPACE_AGENT_ROLE`, `SPACE_AGENT_NODE` and `SPACE_AGENT_BRANCH`.
- **Overrides:** `SPACE_AGENT_CLAUDE` selects the Claude executable (the tests use a mock), `SPACE_MOD_HELDOUT` moves the held-out store, and `SPACE_AGENT_LOCK_TIMEOUT` sets how long to wait for the lock (default 60 s).
- **Verifier scope:** the verifier is denied every other worktree by explicit path (computed at start), plus `<ID>-*` for the node's development worktree, and its evaluation worktree is added as an extra working directory. Worktrees created later are not covered.
- **Migration:** the legacy Claude verifier's first start can move verification work left uncommitted in the main checkout into the verifier worktree and back it up under `.git/space-agent/migrated/`. An OpenCode verifier start leaves any such files in the main checkout alone.

### Models and backends

A session runs on Claude Code or on OpenCode 2.x. Each runtime supports all four roles. The model selects the runtime; eligibility and requester decisions stay the same. Without `--model`, the tier selects the configured default (Claude Code out of the box).

    space-agent UI-02 implementer --model opus                                  # Claude Code
    space-agent UI-02 implementer --model deepseek                              # OpenCode, free hosted model
    space-agent UI-02 implementer --model gpt --effort high                     # OpenCode, your ChatGPT subscription
    space-agent UI-02 implementer --model local-qwen                            # OpenCode, model on this machine
    space-agent UI-02 implementer --backend opencode --model ollama/qwen2.5:14b  # OpenCode, raw provider/model ID
    space-agent CORE-03 verifier --model gpt                                   # OpenCode, where the node is eligible
    space-agent roadmap --model copilot-auto                                   # OpenCode, explicitly select Copilot routing
    space-agent roadmap --model local-qwen                                     # OpenCode, same roadmap workflow

[`models.json`](models.json) defines the built-in aliases. Add personal aliases and default scout choices to `models.local.json`, for example `{"aliases":{"my-gemini":"google/<model-id>"},"workers":{"google":"my-gemini"}}`. Use `space-agent models` for aliases and `space-agent models PROVIDER` for OpenCode's model IDs, tool capability and variants. Pass `--backend opencode` for a raw `provider/model[#variant]`. The launcher checks tool support and the exact variant against OpenCode's catalog. A missing model, worker or variant fails the launch. Only an explicit selection of a native router such as Copilot Auto permits model routing.

**Enable OpenCode (once per machine).** OpenCode sessions are locked until enforcement has been demonstrated here. In a normal terminal, not inside an agent session:

    SPACE_AGENT_LIVE_OPENCODE=1 python3 -m unittest discover -s tools/harness/tests -p 'test_backends.py' -k LiveOpenCode -v

It uses the installed OpenCode, Seatbelt and Gradle against throwaway fixtures and a scripted local model (no model quota; needs a JDK and the Gradle distribution). It includes verifier and roadmap probes, and unlocks only if all checks pass. OpenCode, macOS or harness enforcement changes invalidate the result. Dry runs work while locked.

**Hosted models.** A hosted model from a provider other than `opencode` uses the selected provider's saved OpenCode connection. Short-lived OAuth needs no opt-in; GitHub Copilot and saved API keys have their own opt-ins. `gpt` is `openai/gpt-6.2-sol`, with `--effort low`, `medium`, `high`, `xhigh` or `max`. Other models: `--backend opencode --model provider/model`.

How a session gets the login (`opencode_auth.py`):

- Only the selected provider's active login is read from your OpenCode database. For OAuth, only its short-lived access token and required request metadata are written into the session's own database. The refresh token stays with you. OAuth logins without a short-lived access token are refused.
- When the token is within five minutes of expiring, the launcher has OpenCode refresh it in your database, under OpenCode's own lock. That OpenCode process gets no global config or plugins and an unreachable model endpoint, so it uses no quota. It can leave a failed "token refresh" session in your OpenCode history.
- A small background process passes refreshed OAuth tokens on to the running session and removes the lent credential when the session ends. Cleanup failures are recorded in `config/login-keeper.log` in the session's directory under `~/.local/state/space-mod/opencode/`.

**The agent can read the access token while its session runs**: its shell is in the same sandbox as OpenCode, and network access is not filtered. A misbehaving agent could use your subscription until that token expires. It cannot renew it, and other harness sessions cannot read it.

To check discovery and a real tool call with your login (uses a little quota, in a throwaway repository):

    SPACE_AGENT_LIVE_LOGIN=gpt python3 -m unittest discover -s tools/harness/tests -p 'test_opencode_auth.py' -k LiveLogin -v

**GitHub Copilot (separate, explicit opt-in).** Use `opencode auth login github-copilot` in a terminal and complete GitHub's device sign-in. Then add `{"providers":{"github-copilot":{"allowCopilotLogin":true}}}` to `models.local.json`. GitHub Copilot's native OpenCode login lends the **long-lived GitHub device credential itself**. The role's shell can read it while running; cleaning the isolated database at exit does not invalidate a copied credential. Revoke the authorization in GitHub if necessary. The harness passes only that provider's active credential and its required endpoint metadata; it does not pass `GITHUB_TOKEN`, `COPILOT_GITHUB_TOKEN` or other provider logins. Removing the opt-in stops new launches.

Use `space-agent models github-copilot` to see the account's inventory after native discovery. The launcher keeps Copilot's private loopback server alive from the final inventory check through the session, so the client starts with the validated model. `--model copilot-gpt` needs the fixed `github-copilot/gpt-6.2-sol` model to be enabled on the account. If the account offers only `auto`, select `--model copilot-auto` or explicitly choose a listed routing tier, for example `--backend opencode --model github-copilot/auto#efficiency`. Auto delegates model choice to Copilot. It is unavailable as a scout or with `--worker`. Fixed models support `--effort` only when the matching native variant is offered. Neither the ChatGPT model aliases nor their limits apply to Copilot.

Copilot billing and entitlement are account- and plan-specific. On credit-based plans, use [GitHub's Copilot usage and billing](https://docs.github.com/en/copilot/concepts/billing-and-usage/individuals/billing) for remaining allowance, additional-usage budgets and model charges. Some older annual plans use legacy premium requests. OpenCode tokens and price estimates are useful for comparing runs; GitHub is the source for the subscription balance. Background turns and scouts may contribute to usage; `--worker auto` takes the configured model, whose costs depend on the plan.

The small real tool-call test uses a throwaway worktree and may consume quota. Both flags are required for Copilot:

```sh
SPACE_AGENT_LIVE_COPILOT_LOGIN=1 SPACE_AGENT_LIVE_LOGIN='github-copilot/auto#efficiency' \
  python3 -m unittest discover -s tools/harness/tests -p test_opencode_auth.py -k LiveLogin -v
```

On accounts that offer two fixed Copilot models, pass an exact available lead in `SPACE_AGENT_LIVE_LOGIN` and an available same-provider scout in `SPACE_AGENT_LIVE_LOGIN_SCOUT` to exercise native delegation. Use models you have approved for billing.

**Hosted API keys (explicit opt-in).** Connect the provider in OpenCode first. For Gemini, run `opencode auth login google --method key` and enter your Gemini API key. Then add this provider entry to `~/.config/space-mod/models.local.json` (or the file selected by `SPACE_AGENT_LOCAL_MODELS`):

```json
{"providers": {"google": {"allowApiKey": true}}}
```

Select a model with `--backend opencode --model google/<model-id>`; use `opencode models` to find an ID. The opt-in applies only to the selected provider's saved login and uses OpenCode's built-in provider configuration. It cannot be combined with custom endpoint settings. Keep the key in OpenCode's credential store.

The launcher warns when it lends a key. **API keys can incur charges and remain valid after the session ends.** The agent can read the key while it runs. Removing the session copy does not revoke the original key or any copy the agent made. To stay on Gemini's free tier, use a Gemini project with billing disabled and select a model available on that tier; the harness does not enforce a billing tier.

**Local models.** Machine-specific settings live in `~/.config/space-mod/models.local.json`, outside the repository (`SPACE_AGENT_LOCAL_MODELS` moves it). Ollama is discovered by OpenCode, so binding the alias is enough:

```json
{"aliases": {"local-qwen": "ollama/qwen2.5:14b"}}
```

LM Studio, or any other OpenAI-compatible server, also needs its endpoint:

```json
{
  "aliases": {"local-qwen": "lmstudio/qwen/qwen3-coder-30b"},
  "providers": {
    "lmstudio": {"baseURL": "http://127.0.0.1:1234/v1", "models": ["qwen/qwen3-coder-30b"]}
  }
}
```

If the server wants a key, add `"apiKeyEnv": "MY_SERVER_KEY"`: the *name* of an environment variable. Never put a key in this file.

Per-model settings go under `models`, keyed by the full `provider/model` ID (Ollama included):

```json
{
  "aliases": {"local-qwen": "lmstudio/qwen/qwen3-coder-30b"},
  "providers": {
    "lmstudio": {"baseURL": "http://127.0.0.1:1234/v1", "models": ["qwen/qwen3-coder-30b"]}
  },
  "models": {
    "lmstudio/qwen/qwen3-coder-30b": {"context": 32768, "output": 8192}
  }
}
```

- **`context` and `output`** (tokens, given together). Set `context` to the length the model is *loaded* with in LM Studio or Ollama, not the maximum it supports; the harness does not detect it, and 8192 is too small for an agent session. OpenCode compacts the conversation to stay under it and caps each reply at `output` or less. Change it here whenever you reload the model with a different length.
- **`codeMode`** (default `false`). OpenCode's Code Mode caused runaway tool calls with local Qwen, so local models run without it: the launcher denies `execute`, and also the automation, session, MCP-listing and media tools that OpenCode would otherwise offer directly in its place. (`opencode_worktree_remove` is still offered, because OpenCode gates it on the ordinary `edit` permission; the role's edit denies and the sandbox apply to it.) Set `"codeMode": true` to restore OpenCode's default. These rules are added after the role's restrictions and change none of them. Hosted `opencode/*` models are unaffected.

A model counts as local if it is run through a `local` alias, comes from `ollama`, `lmstudio` or a custom endpoint in this file, or has an entry under `models` without a hosted API-key opt-in.

Check that a model can call tools through the harness before giving it a node. If the run times out, the failure shows what the model and OpenCode printed up to that point:

    SPACE_AGENT_LIVE_LOCAL=local-qwen python3 -m unittest discover -s tools/harness/tests -p 'test_backends.py' -k LiveLocalModel -v

**Switching.** Commit, end the session, and start the role again with another `--model`. Node worktrees and verifier artifacts are reused. Roadmap changes pass between backends through `main`. Recovery comes from the appropriate repository artifacts and commits. An OpenCode resume requires a conversation from that role's workspace on the exact original model/variant: `--model <alias> --resume last` or `--resume ses_...`. Use a fresh session for provider changes; Claude Code still supports its native `--resume <name>`.

**One session per workspace.** The launcher refuses overlapping sessions in a node worktree and overlapping roadmap sessions, including across backends.

**OpenCode verifier.** The launcher keeps the existing `verify/<ID>` authoring worktree and detached evaluation worktree. It pins the newest candidate at startup (or use `--candidate FULL_SHA` to select an earlier submitted commit). The agent can author and freeze the suite, run the frozen suite against that commit in the evaluation worktree, and commit reports. Candidate source and the evaluation `HEAD` are read-only. The verifier checks the suite manifest and, for V2, the node's held-out snapshot before the final evaluation. Restart after committing to pick up a later candidate. A conflicting checkout or outside change is refused; the launcher does not reset prior evaluation work.

**OpenCode roadmap.** Edit `docs/roadmap.md`, `docs/architecture.md`, `docs/vision.md` and `docs/decisions/` in the dedicated draft worktree. Publish by committing and ending the session. The launcher checks invariants and rejects implementation changes, contract changes and unauthorized lifecycle transitions. It integrates compatible changes made on `main` while the session ran. If publication is refused, draft commits remain available in that worktree; return there to resolve the problem. Normal node worktree and acceptance gates remain in force.

**What an OpenCode session is restricted by.** `backends.py` generates both layers from the same `.claude/profiles/<role>.json` on `main`, and refuses the launch if a rule cannot be translated.

- OpenCode permission rules for its own tools. Project-level OpenCode config is disabled, because it can override these rules.
- A macOS Seatbelt profile (`sandbox-exec`) around the whole process, because OpenCode's rules do not constrain its shell. Writes are limited to the worktree (minus `.claude/`, `.opencode/`; the root directory itself passes `access(W_OK)`, which Gradle requires, but cannot be removed, moved or altered), git objects, the node branch's ref, and the session's own state under `~/.local/state/space-mod/`. Credential directories in `$HOME`, your own OpenCode database, other sessions' directories and unix sockets are denied.
- An allowlisted environment and harness-owned OpenCode directories: your shell's tokens, plugins and global agents are not loaded, nor any saved OpenCode login except the one selected as described under Hosted models.

**What it is not.** It is not equivalent to Claude Code's sandbox:

- **Network access is not filtered.** A session can reach any host, including other services on localhost.
- Reads are a denylist. Anything in `$HOME` that neither the role profile nor `backends.py` names is readable.
- `sandbox-exec` is deprecated by Apple, and the live test covers the probes it lists and nothing more.
- Free hosted models receive what the agent reads, under their providers' data terms.
- The verifier and roadmap have narrower write scopes. The verifier can read approved material and its own held-out snapshots. Existing shared Git objects remain outside the confidentiality boundary described in [verification policy §8](../../docs/verification/README.md#8-access-and-enforcement).

### Context, delegation and usage

**Lean node sessions.** Planner, implementer and verifier sessions on Claude Code start with `--setting-sources project,local --strict-mcp-config`: the user's own skills, plugins, MCP servers and user settings are not loaded, since they would be sent with every request. `permissions.deny` and `permissions.ask` from the user's settings are copied into the session's settings, so this cannot loosen a session; nothing else is copied. `--personal` starts the session with the user's configuration as before. The role prompt includes the node's row of the roadmap, so agents need not read `roadmap.md` to find it.

**The scout.** `--worker auto` enables the native `scout` on the lead provider's configured worker (`"workers"` in [`models.json`](models.json) or `models.local.json`). `--worker MODEL` selects a worker directly. The default is off. The lead decides whether to delegate. Hosted and local workers must use the same provider and have native tool support. For verifier, roadmap and Copilot scouts, the configuration also denies the shell and indirect execution paths.

What a session with a scout may do, and what enforces it:

| | Claude Code | OpenCode |
|---|---|---|
| Start any other subagent | `PreToolUse` hook refuses; `Workflow` and `Skill` denied | `subagent` permission rules |
| Run the scout on another model | the hook refuses a `model` argument | alternate models in the discovered catalog are disabled and other providers are denied; the lead's own model remains selectable |
| Scout starts a subagent | no Agent tool | `subagent` denied for the scout |
| Scout edits files | no Edit or Write tool | `edit` denied for the scout |
| Scout writes through the shell | verifier/roadmap scouts have no Bash tool; other roles inherit the role's sandbox | verifier/roadmap and Copilot scouts have no shell or Code Mode; other roles inherit the role's sandbox |
| Scout reads suites or held-out cases | the role's deny rules and Claude's sandbox | the role's deny rules and Seatbelt |

The scout stops after 15 turns (OpenCode: steps). An unavailable worker model is an error returned to the lead; nothing is substituted.

**Unlocking.** On OpenCode, the checks are part of the existing live enforcement test above. On Claude Code, `--worker` is refused until this passes in a normal terminal (real Claude Code and sandbox, fake local API, no model time). A Claude Code upgrade, a macOS upgrade or a change to `delegation.py` locks it again:

```sh
SPACE_AGENT_LIVE_DELEGATION=1 python3 -m unittest discover -s tools/harness/tests -p 'test_delegation.py' -k LiveClaude -v
```

**Usage.** `space-agent usage NODE-ID` adds tokens by backend, model and lead/worker, from Claude Code's node transcripts and the OpenCode session databases in `~/.local/state/space-mod/opencode/`. `space-agent usage roadmap` includes OpenCode roadmap tokens. Deleted transcripts or databases are missing from it. Weighted tokens compare runs; give per-model factors in `~/.config/space-mod/usage-weights.json`, e.g. `{"haiku": 0.33}`. Provider quota, bills and rates are separate.

### Integration repair

When merging `main` into a session's branch conflicts, the launcher changes nothing and says so. If the requester asks, a roadmap session (`space-agent roadmap`) prepares the merge without touching any worktree. The next start of that node's session fast-forwards the branch to it, provided the worktree is clean and the prepared commit is exactly a merge of the branch's current head with a commit of `main`. No branch commit can be lost that way.

```
B=node/<ID>-<slug>                                    # or verify/<ID>
git merge-base --all main $B                          # several bases: a criss-cross merge
git merge-tree --write-tree --name-only main $B       # first line: tree with conflict markers; then the conflicted paths
git log --oneline $(git merge-base main $B)..$B -- <path>   # what the node changed in each path, and why
export GIT_INDEX_FILE=$TMPDIR/integrate.idx
git read-tree <tree from the first line>
# for each conflicted path, once decided:
git update-index --cacheinfo <mode>,$(git rev-parse main:<path>),<path>            # main's version, or
git update-index --cacheinfo <mode>,$(git hash-object -w <merged file>),<path>     # a hand-merged file
c=$(git commit-tree $(git write-tree) -p $B -p main -m "<ID>: merge main (integration repair)" -m "<per path: what each side changed and the resolution>")
git diff main $c --stat; git diff $B $c --stat         # check what the result keeps from each side
git branch integrate/<ID> $c
```

Decide each conflict from what each side changed and why. A path the node never changed on purpose (an older copy of an administrative file, say) takes `main`'s version. Anything else is merged by hand, keeping both sides' intent. If a conflict is in the node's own work, stop and report it: that merge belongs to the node's implementer.

## check-invariants

    check-invariants roadmap [--rev REV]                # R1-R8; the working copy by default
    check-invariants NODE-ID [--stage handoff]          # acceptance checks M0-M4 (handoff: M0, M1)
    options: --branch BRANCH  --repo PATH

- **Roadmap checks R1–R8:**
  - R1: dependencies exist.
  - R2: the tables and the graph agree.
  - R3: the graph is acyclic.
  - R4: statuses are known.
  - R5: started nodes have their dependencies done, except `blocked` ones, which may be waiting for a dependency added or reopened after they started.
  - R6: coarse nodes are gated by an RMAP node.
  - R7: detailed nodes state a level and tiers.
  - R8: the Ready and active list is current.

  Whenever the launcher changes a status it also rebuilds the graph's status colours from the tables (`planned` shares the `planning` colour). A hand edit of a status needs the matching `class` line edited too.
- **Node checks M0–M4**, the full run's record included, are those of [policy §3](../../docs/verification/README.md#3-acceptance-evidence). They read only git revisions: `main`, the node branch, and `verify/<ID>` (or `main` for records committed before verifier branches). `accept` runs them itself; this command shows the same result without changing anything.
- **When `main` has changed code since the candidate** and the two merge without conflict, M2 passes and says so. `accept` then builds and tests the combination (`./gradlew build` in `.claude/worktrees/combined`, without `acceptance/`) before it changes `main`. Nothing else has to be run again. If that fails, the implementer merges `main` and submits a new candidate.
- **Exit status:** 0 when every check passes, 1 when a check fails, 2 for a usage or environment error.

## full-run

    full-run NODE-ID            # before acceptance: the node's own suites and those its change can affect
    full-run main               # every suite, on main's head; the requester starts it when the machine is free
    full-run NODE-ID --check    # only check that every suite is listed and that Gradle knows the tasks
    full-run NODE-ID --fresh    # run every step again, reusing nothing

The first is for the verifier's final evaluation of a V1 or V2 node ([policy §6](../../docs/verification/README.md#6-workflow-for-v1-and-v2-nodes)). Run it in the background from the verifier's worktree; it needs nobody until it ends.

**Which steps a node needs.** It prints them with the reason, and M3 works them out again:

- the suites the node adds or changes; all untimed ones if it changes a file that suites share;
- the steps whose `before` names a product file the node changed; all untimed ones if it changes a build file outside `core` and `mod`. Development tests do not count;
- the steps that fail on `main` (below).

**No test runs twice.** Tests with a step of their own belong in the suite's directory (`acceptance/<suite>/...`). Tests under `acceptance/src/test` run in the general steps (`acceptance`, `performanceTest`) and get no step of their own. After building, the command asks Gradle for each step's tests, without running any, and refuses a new step that shares tests with another. Doubles among accepted suites are only noted; `exclude` in `suites.json` removes them.

**Notes on time.** The command prints a NOTE, and keeps it in the record, when a new step takes over 10 minutes or a step has become more than half as slow again and over 5 minutes slower. The report explains it, and `accept` shows it to the requester.

**Every suite on `main`.** `full-run main` runs what the nodes left out, timed steps included, in `.claude/worktrees/nightly`, and commits its record to the branch `nightly`. Start it when you stop working: it keeps the Mac awake (leave the lid open and the power connected) and repeats nothing that has already passed with the same inputs. A step that fails there is needed for every acceptance until it passes in another `full-run main` or in the full run of an accepted node, so only a node that repairs it gets through. `accept` ends with a line about the last such run. This finds a fault in code that a node was not expected to affect up to a day later than a complete run before each acceptance would.

**What it evaluates.** The candidate or, if `main` has changed product code since, the two merged: suites accepted since need the code they came with, and the merge is what `accept` would add. It is checked out in `.claude/worktrees/eval-<ID>` for the run, and the candidate again afterwards, with `acceptance/` as `accept` will leave it on `main`: `main`'s suites merged with those of `verify/<ID>`. It installs that tree itself, so a suite accepted after the freeze is included. A suite that reaches `main` after the run does not void it. It does not overwrite text under `acceptance/` that is in no commit. It refuses to start if the candidate could not be accepted anyway (M0 to M2), if the suites changed since the frozen tag, or if they conflict with `main`.

**How it runs.**

- First it checks the listing and the tasks with Gradle, builds what the steps share, and builds the earlier-build jars.
- Then the `cpu` and `server` lanes run beside each other, one step at a time in each. Steps in the `alone` lane (timed checks) run last, one by one.
- A failure does not stop the other steps.
- It keeps the Mac awake, and only one full run goes on at a time on the machine; a second waits.
- In a sandbox where `~/.gradle` is read-only it uses a copy. `JAVA_HOME` and `GRADLE_USER_HOME` are respected if set, and `JAVA_TOOL_OPTIONS` is only added to.

**Running it again** after a failure or an interruption repeats only the steps that have not passed on the same candidate, the same suites and the same listing. Logs and state are in `build/full-run/` of the evaluation worktree.

**Earlier passes that still count.** A step is not run again if a full run committed on `main`, `verify/<ID>` or `nightly`, for any node, already ran it with the same inputs and its newest such result is a pass. The inputs are:

- the product: every file of the candidate except those M2 calls administrative, and except `sessions/`, `tools/session/` and `prototypes/`, which no build of the product reads;
- the suites: everything under `acceptance/` except documentation, other suites' checksums, and the directories of other suites. A suite's directory is one that holds a listed step's `init` or `jars` scripts. It counts after all as soon as a file the step can read mentions its name, and so do the three directories above;
- the step's listing, the runner's own Gradle script, the JDK, the processor type and their number.

This rule is stricter than the choice of steps above, because a reused pass is evidence. The suites' test sources share one directory, so a change there counts for every step. A candidate without product or suite changes repeats nothing. Any change of `core` or `mod` repeats every step. When in doubt a file counts, which only costs a run. A newer failure with the same inputs is never passed over for an older pass. The record names the run that each reused result comes from (`reused`), and M3 works the comparison out again instead of believing it.

**The record** is `docs/verification/<ID>/full-run-<candidate>-<n>.json` in the verifier's worktree: for each step every attempt, with case counts, duration, load and time the machine slept. The command prints the table for the report. The verifier commits the record and adds `Full run: <file name>` to the final report. M3 works from the recorded numbers and the steps listed at that time, not from the word `pass`.

**A step passes** if Gradle really ran its task and exited with 0, no case failed, at least `cases` cases ran and at most `skipped` were skipped.

**Listing suites.** The suites accepted before this command are in [`suites.json`](suites.json). Every later node lists its own in `docs/verification/<ID>/suites.json` on `verify/<ID>`, which reaches `main` with `accept`:

```json
{"steps": [
  {"id": "body03Test", "task": ":acceptance:body03Test", "lane": "cpu", "cases": 3,
   "init": ["acceptance/body03/body03.init.gradle"], "covers": ["BODY-03.MANIFEST.sha256"]}
]}
```

| Field | Meaning |
| --- | --- |
| `id`, `task` | A unique name, and the Gradle task |
| `lane` | `cpu`, `server` (starts Minecraft servers) or `alone` (timed) |
| `cases`, `skipped` | Fewest cases that must run (leave out for a task that is not a JUnit task), and most that may be skipped (0) |
| `init` | Init scripts, in the order they need |
| `jars` | Gradle property to the script that builds its jar and prints the path last |
| `only`, `exclude` | Test class or pattern to run, or to leave out |
| `classes` | How many test classes may run at the same time, each class's cases in order |
| `covers` | The manifests in `acceptance/` whose suites this step runs |
| `before` | Paths of product code whose change makes a node need this step before acceptance. Without it, any product change does, or none for lane `alone`. Name what the suite is about, not everything it touches |

The command refuses to run while a manifest or an init script under `acceptance/` belongs to no step, or a suite defines a test task that no step runs. A task that is not a JUnit task (a benchmark) cannot be found this way: list it.

**Not included:** CORE-01's held-out cases, `acceptance/core13/developer-checks.sh`, the development tests and the game tests. They stay with the nodes whose specs ask for them.

## heldout

    heldout snapshot NODE-ID SOURCE-DIR
    heldout verify   NODE-ID SNAPSHOT-ID
    heldout list     NODE-ID

- **Snapshots:** each is stored at `$SPACE_MOD_HELDOUT/<ID>/<SNAPSHOT-ID>/` with a `MANIFEST.sha256`. The snapshot ID is the first 16 hex digits of the manifest's SHA-256, and the files are read-only.
- **Changes:** changing the content produces a new ID. The old snapshot is kept, and the verifier records the ID it used in `suite.md`.
- **Permissions:** only the verifier profile may write the store; the others deny reading it.

## Tests

    python3 -m unittest discover -s tools/harness/tests

This takes over four minutes in one process; test classes can run in parallel. The tests build temporary git repositories and use mock `claude`, `opencode` and `sandbox-exec` executables that record their arguments, working directory and environment. Agents' work is simulated by commits in the worktrees the launcher creates. No model time is used. The tests cover:

- **Workflows (`WorkflowTest`):**
  - an ordinary node from plan to acceptance, unlocking its dependant;
  - a research node;
  - a V1 node whose implementer and verifier iterate through commits on their own branches until a final pass is accepted;
  - a node accepted while another node's verifier has uncommitted work, which is left untouched;
  - two nodes finishing together, where the second is refused until the launcher merges the first's code and the candidate is renewed;
  - an unrelated administrative change that does not invalidate an evaluation, and a build change that does;
  - a requirement change from `CR-1 (proposed)` to approval;
  - serialization of changes to `main`;
  - migration of verifier work left in the main checkout;
  - records committed to `main` by the old workflow;
  - refusal of requester commands inside agent sessions.
- **The launcher:**
  - refusals;
  - lifecycle transitions and their reversal after a failed start;
  - worktree creation and reuse that preserves uncommitted work;
  - merging `main` (clean, conflicting, uncommitted, unfinished and dry-run cases);
  - tiers, overrides and the usage log.
- **Backends (`test_backends.py`):** model resolution, generated OpenCode config and sandbox profiles, refused roles, failed preflights, switching, one session per worktree, and that no key is written or logged.
- **Hosted logins (`test_opencode_auth.py`):** per-provider API-key authorization, which credential is lent, OAuth refresh, concurrent refreshes, cleanup, and that credential values stay out of logs and generated configuration.
- **Checks:** M0, M1 and R1–R8.
- **Full run (`test_full_run.py`, with a stand-in for Gradle):** which steps a node needs, tests in two steps, notes on time, runs on `main` and what a failure there blocks, lanes, resuming, which earlier passes are reused and which are not, stopping, what counts as not run, unlisted suites, refusals, and what `accept` refuses.
- **Held-out snapshots:** immutability and tamper detection.

`ProfileConfigTest` checks the deny rules handed to Claude Code, using an approximation of its pattern matching. It shows the configuration is as intended, **not** that Claude Code enforces it.

`LiveEnforcementTest` checks enforcement: a real implementer-profile `claude -p` session tries to write a report and read a suite. It uses the model, so it runs only with `SPACE_AGENT_LIVE_ENFORCEMENT=1`, outside any sandbox that blocks Claude Code's own files. Run it once per Claude Code upgrade. `LiveOpenCodeTest` and `LiveLocalModelTest` are the OpenCode equivalents, described under [Models and backends](#models-and-backends).
