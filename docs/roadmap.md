# Roadmap

Status: initial roadmap (2026-12-13). This is the dependency graph of work from the headless orbital core to the long-term vision. It turns [vision.md](vision.md) and the sequence in [architecture.md §10](architecture.md#10-development-sequence-and-decision-gates) into nodes with explicit dependencies, so that independent work can run in parallel without skipping prerequisites.

| Document | Answers |
| --- | --- |
| [vision.md](vision.md) | Why and what the player should eventually be able to do. |
| [architecture.md](architecture.md) | System boundaries, constraints and open decisions. |
| **roadmap.md** (this file) | Which units of work exist, what each depends on and what state it is in. |
| `docs/tasks/` | The requirements and acceptance criteria of one node, where the node needs them (see [Artifacts by node type](#artifacts-by-node-type)). |
| `docs/decisions/` | Design documents and decision records produced by `design` nodes and some `research` nodes. |
| [`docs/verification/`](verification/README.md) | The requirements change-control and verification policy (canonical), and each node's verification records. |
| `docs/exec-plans/` | How one node is being implemented (see [PLANS.md](../PLANS.md)). |

Detail is graded: nodes up to the first lunar mission (GATE-4) are fine-grained; later phases are deliberately **coarse** and must be detailed (see `RMAP` nodes) before any work starts on them. Interstellar nodes are placeholders.

## How to read and use this roadmap

### Node types

| Type | Shape in graph | Meaning |
| --- | --- | --- |
| `design` | hexagon | Architectural design or decision, written as a design document or decision record in `docs/decisions/` (possibly backed by small throw-away prototypes). Exists so that the nodes depending on it can proceed **in parallel** against a shared design. |
| `research` | parallelogram | Spike, prototype or experiment whose output is evidence and a written report, not shipped code. |
| `impl` | rectangle | Implementation with tests. |
| `gate` | stadium | Milestone checkpoint. No work of its own: done when all dependencies are done and the gate's demonstration or check passes. |
| `roadmap` | double-bordered box | Roadmap-detailing node (`RMAP-n`). Revisit this roadmap for a coarse phase using the evidence from completed work, and replace or refine its coarse nodes with `design` / `research` / `impl` nodes and confirmed dependencies. |

**Coarse nodes** (`Coarse` = yes in the tables, dashed outline in the graph) have not been planned in detail. Their scope, split and dependencies are provisional. Every coarse node depends on its phase's `RMAP` node, so the graph itself prevents work on it before the roadmap is revisited. When an `RMAP` node is done, each of its coarse nodes has either been replaced by detailed nodes or confirmed and had its flag removed.

### Statuses

| Status | Meaning |
| --- | --- |
| `not-started` | No work yet. |
| `planning` | Task spec (if needed) being written and approved, or ExecPlan being drafted. |
| `in-progress` | Implementation or research under way. |
| `blocked` | Started, but waiting on something else. State the reason in the row. |
| `done` | Accepted (for nodes with an ExecPlan, the plan has moved to `docs/exec-plans/completed/`). |

A node is **ready** when it is `not-started`, not coarse, and every dependency is `done`. Readiness is derived, not stored; the [Ready and active](#ready-and-active) list is a convenience copy.

This roadmap is the **only** place node status is recorded. Task specs, design documents and decision records do not carry a status line; they name their node ID and point here. ExecPlans keep their own milestone-level Progress section as PLANS.md requires, but the node's overall status lives here.

### Artifacts by node type

Each layer has one job. The roadmap holds identity, dependencies and status. A task spec holds requirements and acceptance criteria written by the requester, which the implementer may not change and against which independent acceptance tests are written. An ExecPlan holds the implementer's design, decisions and progress. The ExecPlan restates the requirements it needs (PLANS.md requires it to be self-contained) but names the task spec as the binding authority and records the contract revision it restates ([policy §2](verification/README.md#2-authority-and-requirement-changes)).

| Node type | Task spec in `docs/tasks/` | ExecPlan | Output |
| --- | --- | --- | --- |
| `impl` with independent acceptance tests or binding numerical targets | Required | Required | Code and tests |
| Other `impl` | Optional: the roadmap's "Done when" may be enough | Required if the work is complex (CLAUDE.md) | Code and tests |
| `design` | Not needed | Optional, for large designs or ones needing prototypes | Design document or decision record in `docs/decisions/` |
| `research` | Only if it needs its own pass criteria (e.g. MOVE-02 to MOVE-04 use the MOVE-01 protocol instead) | Required for prototypes | Report in `docs/decisions/` |
| `roadmap` | Not needed | Not needed | Edits to this file and a changelog entry |
| `gate` | Not needed | Not needed | Demonstration or check recorded in the Artifacts column |

Rules for task specs:

- Write a task spec just in time, when its node becomes ready, not ahead of time. Phases further out are expected to change.
- The requester writes or approves the task spec. Normally the planning agent drafts it (see [Workflow per node](#workflow-per-node)). The implementation agent never writes, approves or edits it. The node stays in `planning` until it is approved.
- A node with a task spec may tighten its "Done when"; it may not loosen it.
- The task spec states the node's verification level and contains the complete contract: externally observable requirements, public API, tolerances, operating ranges and metric definitions, plus a "Contract documents" list and a "Change history" table. These may not live only in the ExecPlan ([policy](verification/README.md)).

### Workflow per node

Each node passes through separate roles. The planning agent and the implementation agent are different agents, so the ExecPlan must be complete enough for a fresh agent to carry out (PLANS.md).

| Step | Who | Does | Node status |
| --- | --- | --- | --- |
| 1. Plan | Planning agent | Once the node is ready: researches, may build throw-away prototypes, drafts the task spec (if the node needs one) and the first ExecPlan, then stops. Writes no production code. | `planning` |
| 2. Approve | Requester | After the handoff consistency check ([policy §3](verification/README.md#3-consistency-checks)), approves or revises the task spec and the ExecPlan. The task spec is frozen once approved and committed to `main`. Approving the plan does not start implementation; the requester explicitly hands it to an implementation agent. | `planning` |
| 3. Verify | Verification agent | For V1 and V2 nodes: designs, validates and freezes the acceptance suite from the approved contract, evaluates each candidate, and commits failure reports for the implementation agent to read directly. Never sees the ExecPlan or implementation internals. See the [verification policy](verification/README.md). Runs alongside step 4. | `planning` / `in-progress` |
| 4. Implement | Implementation agent | Owns the ExecPlan from now on. Carries it out and keeps Progress, Surprises & Discoveries and the Decision Log current. Makes internal design decisions autonomously, logging them. Submits candidates, fixes reported defects and adds development regression tests. May not read or change the acceptance suite, and may not change the task spec. | `in-progress` |
| 5. Change request | Any agent → requester | If a requirement proves incorrect, ambiguous, infeasible or unnecessarily restrictive, records a change request with evidence and marks the node `blocked` with it as the reason. Never diverges silently. The requester decides; an approved change is written into the spec and propagated to every affected artifact before the affected work resumes ([policy §2](verification/README.md#2-authority-and-requirement-changes)). | `blocked` |
| 6. Accept | Requester | Accepts on a passing final verification report for the exact revision to be merged (at V0: development tests passing on that revision), the ExecPlan's validation and a final consistency check with no open findings. The ExecPlan moves to `docs/exec-plans/completed/`. | `done` |

Nodes without a task spec skip the task-spec parts of steps 1–3. `roadmap` and `gate` nodes need no ExecPlan.

### Version control

- **Status changes go straight to `main`.** Claiming a node (`planning` or `in-progress`), `blocked`, unblocking and `done` are each a small commit to `main` that touches only this file, made before the work starts or as soon as the status changes. This way every agent sees which nodes are taken. If the commit cannot be made cleanly (for example, another agent claimed the node first), do not start the node.
- **Work happens on a node branch in its own worktree.** Each node gets a branch `node/<ID>-<slug>` (e.g. `node/CORE-02-frames-and-time`) checked out in a git worktree at `.claude/worktrees/<ID>-<slug>` inside the repository, never in a separate folder outside it. Sessions are started with `tools/harness/space-agent <ID> <role>`, which checks the node's status and dependencies, creates or reuses the worktree and applies the role's permissions ([tools/harness/README.md](../tools/harness/README.md)). One node has one worktree for its whole life: the planning agent and the implementation agent work in it in turn, each in its own session, never two at once.
- **Acceptance suites are committed by the verification agent** under `acceptance/` on `main` and frozen by tag; node worktrees exclude `acceptance/`. Held-out cases stay outside the repository. Verification records are committed to `main` under `docs/verification/<ID>/`. See the [verification policy](verification/README.md).
- **Commit at every checkpoint.** The planning agent commits the draft task spec and ExecPlan. The requester's approval is a commit on the branch, or a merge of the approved planning documents into `main`. The implementation agent commits at the end of each ExecPlan milestone and whenever it stops work. Never leave finished work uncommitted.
- **Commit messages start with the node ID**, e.g. `CORE-01: universal-variable propagator (M3)` or `roadmap: claim CORE-02 (planning)`.
- **A node is `done` only after its branch has been accepted and merged into `main`.** Merge `main` into the node branch before the final evaluation; any later commit needs a new final evaluation.
- **Commit only your own changes.** Stage specific files or hunks; never sweep up another agent's uncommitted work.
- **Never commit** secrets, build output, virtual environments or `.claude/settings.local.json`.

### Naming

New task specs, ExecPlans, design documents and decision records start with their node ID, e.g. `docs/tasks/CORE-02-frames-and-time.md`, `docs/exec-plans/active/CORE-02-frames-and-time.md`, `docs/decisions/MOVE-05-spacecraft-representation.md`. A node may produce several documents. The existing Task 001 files predate this convention and keep their names; they belong to CORE-01.

### Rules

1. A node may enter `planning` or `in-progress` only when **every** dependency is `done`. There are no exceptions. If work genuinely needs to begin earlier, the graph is wrong: split the node or correct the edge in this file first, in its own change, and record why in the changelog.
2. A `coarse` node never enters `planning` or `in-progress`. An agent that reaches one stops and reports that its `RMAP` node must be done first.
3. Update a node's status in the same change as the work it describes: `planning` when its task spec or ExecPlan is started, `in-progress` when implementation starts, `blocked` (with reason) while waiting, `done` on acceptance. Link the task spec, ExecPlan or decision record in the Artifacts column.
4. If a `done` node is reopened, set it back to `in-progress` and mark dependants that are in progress as `blocked`.
5. The tables are canonical. The Mermaid graph mirrors them exactly (same nodes, same edges) and both stay acyclic. An edge `A --> B` in the graph means "B depends on A".
6. New nodes get new IDs; IDs are never reused. Record additions, splits and removals in the [changelog](#changelog).
7. When a node exceeds what one task spec can describe, split it into a `design` node followed by parallel `impl` nodes rather than letting one agent design and build everything serially.

## Graph

```mermaid
flowchart TD
    classDef done fill:#c8e6c9,stroke:#2e7d32,color:#000
    classDef inprogress fill:#fff3c4,stroke:#f9a825,color:#000
    classDef planning fill:#e3f2fd,stroke:#1565c0,color:#000
    classDef blocked fill:#ffcdd2,stroke:#c62828,color:#000
    classDef coarse stroke-dasharray: 5 5,color:#555

    subgraph CORE_G["Simulation core"]
        CORE_01["CORE-01 Two-body propagator"]
        CORE_02{{"CORE-02 Frames, time, IDs, scale conventions"}}
        CORE_03["CORE-03 Frames & time library"]
        CORE_04{{"CORE-04 Multi-body propagation & events"}}
        CORE_05["CORE-05 Patched conics / SOI"]
        CORE_06["CORE-06 Powered-flight integrator"]
        CORE_07["CORE-07 Event detection & warp stepping"]
        CORE_08["CORE-08 Maneuver planning"]
        CORE_09["CORE-09 Atmosphere & drag"]
        CORE_10["CORE-10 Scenario runner & telemetry"]
    end

    subgraph DATA_G["Celestial data"]
        DATA_01{{"DATA-01 Data pipeline & provenance"}}
        DATA_02["DATA-02 Earth-Moon data"]
    end

    subgraph SHIP_G["Spacecraft model (core)"]
        SHIP_01{{"SHIP-01 Spacecraft domain model"}}
        SHIP_02["SHIP-02 Mass properties"]
        SHIP_03["SHIP-03 Propulsion & staging"]
        SHIP_04["SHIP-04 Attitude dynamics"]
    end

    subgraph PLAT_G["Platform"]
        PLAT_01[/"PLAT-01 Revalidate platform target"/]
        PLAT_02{{"PLAT-02 Module layout & boundaries"}}
        PLAT_03["PLAT-03 Minimal NeoForge adapter"]
        PLAT_04["PLAT-04 Platform test harness"]
        PLAT_05[/"PLAT-05 Second-version port experiment"/]
    end

    subgraph MOVE_G["Spacecraft representation"]
        MOVE_01{{"MOVE-01 Evaluation protocol"}}
        MOVE_02[/"MOVE-02 Backing space + projection"/]
        MOVE_03[/"MOVE-03 Moving sublevels"/]
        MOVE_04[/"MOVE-04 Entity-based baseline"/]
        MOVE_05{{"MOVE-05 Representation decision"}}
    end

    subgraph SVC_G["Game-side simulation services"]
        TIME_01{{"TIME-01 Time-warp policy"}}
        TIME_02["TIME-02 Time warp in game"]
        NET_01{{"NET-01 Sync & authority"}}
        NET_02["NET-02 State sync"]
        SAVE_01{{"SAVE-01 Persistence schema"}}
        SAVE_02["SAVE-02 Core serialization"]
        SAVE_03["SAVE-03 World-save integration"]
    end

    subgraph WORLD_G["Worlds & surfaces"]
        WORLD_01{{"WORLD-01 First-mission surface model"}}
        WORLD_02["WORLD-02 Lunar surface world"]
        WORLD_03["WORLD-03 Earth launch site frame"]
        WORLD_04["WORLD-04 Ascent transition"]
        WORLD_05["WORLD-05 Descent & landing transition"]
    end

    subgraph CRAFT_G["Block-built craft"]
        CRAFT_01{{"CRAFT-01 Block to component mapping"}}
        CRAFT_02["CRAFT-02 Assembly properties"]
        CRAFT_03["CRAFT-03 Engines, tanks, propellant"]
        CRAFT_04["CRAFT-04 Control hardware"]
        CRAFT_05["CRAFT-05 Ship motion & collision"]
        CRAFT_06["CRAFT-06 Piloting"]
        CRAFT_07["CRAFT-07 Mission recipes"]
    end

    subgraph PRES_G["Presentation"]
        UI_01{{"UI-01 Instrumentation UX"}}
        UI_02["UI-02 Flight HUD"]
        UI_03["UI-03 Map & maneuver UI"]
        REND_01{{"REND-01 Celestial rendering"}}
        REND_02["REND-02 Sky rendering"]
    end

    subgraph GATES_G["Milestones to first lunar mission"]
        GATE_1(["GATE-1 Headless core accepted"])
        GATE_2(["GATE-2 Platform & spacecraft risks retired"])
        GATE_3(["GATE-3 Early spaceflight: stable orbit"])
        GATE_4(["GATE-4 First lunar mission"])
    end

    subgraph ORB_G["Orbital infrastructure (coarse)"]
        RMAP_1[["RMAP-1 Detail orbital & systems phases"]]
        ORB_01["ORB-01 Rendezvous tools"]
        ORB_02{{"ORB-02 Docking & merge/split"}}
        ORB_03["ORB-03 Docking"]
        ORB_04["ORB-04 Stations & inactive craft"]
        REND_03["REND-03 Observing other craft"]
        GATE_5(["GATE-5 Orbital infrastructure"])
    end

    subgraph SYS_G["Spacecraft systems (coarse)"]
        SYS_01{{"SYS-01 Systems models"}}
        SYS_02["SYS-02 Power"]
        SYS_03["SYS-03 Thermal & reentry"]
        SYS_04["SYS-04 Life support"]
    end

    subgraph IND_G["Industry & interoperability (coarse)"]
        RMAP_2[["RMAP-2 Detail industry & interop phase"]]
        IND_01{{"IND-01 Resource & interop semantics"}}
        IND_02["IND-02 Standalone machinery"]
        IND_03{{"IND-03 Flight computer design"}}
        IND_04["IND-04 Flight computer"]
        INT_01["INT-01 CC: Tweaked"]
        INT_02["INT-02 Create"]
        INT_03["INT-03 Mekanism"]
        INT_04["INT-04 AE2"]
        INT_05["INT-05 Immersive Engineering"]
        INT_06[/"INT-06 Deep integration aboard craft"/]
        API_01{{"API-01 Public extension contracts"}}
        GATE_6(["GATE-6 Standalone industry & integration"])
    end

    subgraph SOL_G["Solar system (coarse)"]
        RMAP_3[["RMAP-3 Detail solar-system phase"]]
        SOL_01["SOL-01 Solar-system data"]
        SOL_02{{"SOL-02 Real-scale planet surfaces"}}
        SOL_03["SOL-03 Terrain pipeline"]
        SOL_04["SOL-04 Off-Earth extraction & ISRU"]
        SOL_05["SOL-05 Colonies & logistics"]
        SOL_06[/"SOL-06 Higher-fidelity dynamics"/]
        GATE_7(["GATE-7 Solar-system industry"])
    end

    subgraph STAR_G["Interstellar (placeholder)"]
        RMAP_4[["RMAP-4 Detail interstellar phase"]]
        STAR_01{{"STAR-01 Interstellar environment"}}
        STAR_02["STAR-02 Advanced propulsion"]
        STAR_03["STAR-03 Settlement of other systems"]
        GATE_8(["GATE-8 Interstellar exploration"])
    end

    %% Simulation core
    CORE_01 --> CORE_02
    CORE_02 --> CORE_03
    CORE_01 --> CORE_04
    CORE_02 --> CORE_04
    CORE_03 --> CORE_05
    CORE_04 --> CORE_05
    DATA_02 --> CORE_05
    CORE_03 --> CORE_06
    CORE_04 --> CORE_06
    CORE_03 --> CORE_07
    CORE_04 --> CORE_07
    CORE_05 --> CORE_08
    CORE_06 --> CORE_08
    CORE_03 --> CORE_09
    DATA_01 --> CORE_09
    CORE_05 --> CORE_10
    CORE_06 --> CORE_10
    CORE_07 --> CORE_10

    %% Celestial data
    CORE_02 --> DATA_01
    DATA_01 --> DATA_02

    %% Spacecraft model
    CORE_02 --> SHIP_01
    SHIP_01 --> SHIP_02
    SHIP_01 --> SHIP_03
    SHIP_01 --> SHIP_04
    CORE_03 --> SHIP_04

    %% Platform
    PLAT_01 --> PLAT_02
    PLAT_02 --> PLAT_03
    CORE_01 --> PLAT_03
    PLAT_03 --> PLAT_04
    PLAT_04 --> PLAT_05
    MOVE_05 --> PLAT_05

    %% Spacecraft representation
    PLAT_01 --> MOVE_01
    MOVE_01 --> MOVE_02
    PLAT_04 --> MOVE_02
    MOVE_01 --> MOVE_03
    PLAT_04 --> MOVE_03
    MOVE_01 --> MOVE_04
    PLAT_04 --> MOVE_04
    MOVE_02 --> MOVE_05
    MOVE_03 --> MOVE_05
    MOVE_04 --> MOVE_05

    %% Game-side services
    CORE_04 --> TIME_01
    MOVE_05 --> TIME_01
    PLAT_03 --> TIME_01
    TIME_01 --> TIME_02
    CORE_07 --> TIME_02
    CORE_02 --> NET_01
    MOVE_05 --> NET_01
    NET_01 --> NET_02
    PLAT_03 --> NET_02
    CORE_02 --> SAVE_01
    SHIP_01 --> SAVE_01
    SAVE_01 --> SAVE_02
    SAVE_02 --> SAVE_03
    PLAT_03 --> SAVE_03

    %% Worlds & surfaces
    CORE_02 --> WORLD_01
    PLAT_03 --> WORLD_01
    WORLD_01 --> WORLD_02
    WORLD_01 --> WORLD_03
    CORE_03 --> WORLD_03
    DATA_02 --> WORLD_03
    WORLD_03 --> WORLD_04
    MOVE_05 --> WORLD_04
    CORE_07 --> WORLD_04
    WORLD_02 --> WORLD_05
    WORLD_04 --> WORLD_05
    CORE_09 --> WORLD_05

    %% Block-built craft
    SHIP_01 --> CRAFT_01
    PLAT_03 --> CRAFT_01
    CRAFT_01 --> CRAFT_02
    MOVE_05 --> CRAFT_02
    SHIP_02 --> CRAFT_02
    CRAFT_01 --> CRAFT_03
    SHIP_03 --> CRAFT_03
    CRAFT_01 --> CRAFT_04
    SHIP_04 --> CRAFT_04
    CRAFT_02 --> CRAFT_05
    CORE_06 --> CRAFT_05
    CORE_09 --> CRAFT_05
    MOVE_05 --> CRAFT_05
    CRAFT_03 --> CRAFT_06
    CRAFT_04 --> CRAFT_06
    CRAFT_05 --> CRAFT_06
    NET_02 --> CRAFT_06
    CRAFT_03 --> CRAFT_07
    CRAFT_04 --> CRAFT_07

    %% Presentation
    CORE_04 --> UI_01
    SHIP_01 --> UI_01
    UI_01 --> UI_02
    NET_02 --> UI_02
    CRAFT_02 --> UI_02
    UI_01 --> UI_03
    CORE_08 --> UI_03
    NET_02 --> UI_03
    CORE_02 --> REND_01
    PLAT_03 --> REND_01
    REND_01 --> REND_02
    DATA_02 --> REND_02
    NET_02 --> REND_02

    %% Gates to the first lunar mission
    CORE_01 --> GATE_1
    MOVE_05 --> GATE_2
    PLAT_05 --> GATE_2
    GATE_1 --> GATE_2
    GATE_2 --> GATE_3
    CRAFT_06 --> GATE_3
    CRAFT_07 --> GATE_3
    WORLD_04 --> GATE_3
    TIME_02 --> GATE_3
    SAVE_03 --> GATE_3
    UI_02 --> GATE_3
    REND_02 --> GATE_3
    GATE_3 --> GATE_4
    CORE_08 --> GATE_4
    CORE_05 --> GATE_4
    UI_03 --> GATE_4
    WORLD_05 --> GATE_4

    %% Orbital infrastructure
    GATE_3 --> RMAP_1
    RMAP_1 --> ORB_01
    CORE_08 --> ORB_01
    UI_03 --> ORB_01
    RMAP_1 --> ORB_02
    MOVE_05 --> ORB_02
    NET_01 --> ORB_02
    SAVE_01 --> ORB_02
    RMAP_1 --> ORB_03
    ORB_02 --> ORB_03
    CRAFT_06 --> ORB_03
    RMAP_1 --> ORB_04
    TIME_02 --> ORB_04
    SAVE_03 --> ORB_04
    RMAP_1 --> REND_03
    REND_02 --> REND_03
    NET_02 --> REND_03
    GATE_3 --> GATE_5
    ORB_01 --> GATE_5
    ORB_03 --> GATE_5
    ORB_04 --> GATE_5
    REND_03 --> GATE_5

    %% Spacecraft systems
    RMAP_1 --> SYS_01
    SHIP_01 --> SYS_01
    CORE_09 --> SYS_01
    RMAP_1 --> SYS_02
    SYS_01 --> SYS_02
    CRAFT_01 --> SYS_02
    RMAP_1 --> SYS_03
    SYS_01 --> SYS_03
    CRAFT_01 --> SYS_03
    RMAP_1 --> SYS_04
    SYS_01 --> SYS_04
    CRAFT_01 --> SYS_04

    %% Industry & interoperability
    GATE_3 --> RMAP_2
    RMAP_2 --> IND_01
    PLAT_02 --> IND_01
    CRAFT_01 --> IND_01
    RMAP_2 --> IND_02
    IND_01 --> IND_02
    SYS_02 --> IND_02
    RMAP_2 --> IND_03
    CORE_08 --> IND_03
    CRAFT_01 --> IND_03
    RMAP_2 --> IND_04
    IND_03 --> IND_04
    CRAFT_06 --> IND_04
    RMAP_2 --> INT_01
    IND_04 --> INT_01
    IND_01 --> INT_01
    RMAP_2 --> INT_02
    IND_01 --> INT_02
    PLAT_04 --> INT_02
    RMAP_2 --> INT_03
    IND_01 --> INT_03
    PLAT_04 --> INT_03
    RMAP_2 --> INT_04
    IND_01 --> INT_04
    PLAT_04 --> INT_04
    RMAP_2 --> INT_05
    IND_01 --> INT_05
    PLAT_04 --> INT_05
    RMAP_2 --> INT_06
    INT_02 --> INT_06
    INT_03 --> INT_06
    INT_04 --> INT_06
    INT_05 --> INT_06
    MOVE_05 --> INT_06
    RMAP_2 --> API_01
    INT_01 --> API_01
    INT_02 --> API_01
    INT_03 --> API_01
    INT_04 --> API_01
    INT_05 --> API_01
    GATE_4 --> GATE_6
    IND_02 --> GATE_6
    IND_04 --> GATE_6
    INT_01 --> GATE_6
    INT_02 --> GATE_6
    INT_03 --> GATE_6
    INT_04 --> GATE_6
    INT_05 --> GATE_6
    INT_06 --> GATE_6
    SYS_02 --> GATE_6
    SYS_03 --> GATE_6
    SYS_04 --> GATE_6

    %% Solar system
    GATE_4 --> RMAP_3
    RMAP_1 --> RMAP_3
    RMAP_2 --> RMAP_3
    RMAP_3 --> SOL_01
    DATA_02 --> SOL_01
    CORE_05 --> SOL_01
    RMAP_3 --> SOL_02
    GATE_4 --> SOL_02
    DATA_01 --> SOL_02
    RMAP_3 --> SOL_03
    SOL_02 --> SOL_03
    RMAP_3 --> SOL_04
    IND_02 --> SOL_04
    SOL_03 --> SOL_04
    RMAP_3 --> SOL_05
    SOL_04 --> SOL_05
    ORB_04 --> SOL_05
    IND_04 --> SOL_05
    RMAP_3 --> SOL_06
    SOL_01 --> SOL_06
    GATE_5 --> GATE_7
    GATE_6 --> GATE_7
    SOL_01 --> GATE_7
    SOL_05 --> GATE_7
    SOL_06 --> GATE_7

    %% Interstellar
    GATE_7 --> RMAP_4
    RMAP_4 --> STAR_01
    RMAP_4 --> STAR_02
    STAR_01 --> STAR_02
    RMAP_4 --> STAR_03
    STAR_02 --> STAR_03
    STAR_03 --> GATE_8

    class CORE_01 inprogress
    class ORB_01,ORB_02,ORB_03,ORB_04,REND_03,SYS_01,SYS_02,SYS_03,SYS_04,IND_01,IND_02,IND_03,IND_04,INT_01,INT_02,INT_03,INT_04,INT_05,INT_06,API_01,SOL_01,SOL_02,SOL_03,SOL_04,SOL_05,SOL_06,STAR_01,STAR_02,STAR_03 coarse
```

## Nodes

Columns: **Type** as defined above; **Coarse** marks nodes not yet planned in detail; **Depends on** lists every direct dependency; **Done when** is the node's exit criterion (its task spec may tighten it); **Artifacts** links the task spec, ExecPlan, decision record or report.

### Simulation core

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| CORE-01 | Headless restricted two-body propagator | impl | no | — | in-progress | Task 001 accepted, including the independent acceptance suite. | [task](tasks/001-orbital-simulator.md), [ExecPlan](exec-plans/active/001-orbital-simulator.md), [engine docs](orbit-engine.md), [decision](decisions/CORE-01-orbital-propagation-method.md) |
| CORE-02 | Frames, time scales and epochs, stable identifiers, units, scale and floating-origin conventions | design | no | CORE-01 | not-started | Design defines the frame hierarchy (inertial, body-fixed rotating, ship-local, game-local), time representation, identifiers and how block-scale positions coexist with astronomical distances. Resolves the coordinate part of architecture §11. | |
| CORE-03 | Frames and time library | impl | no | CORE-02 | not-started | Position and velocity transforms (including rotating frames) and time conversions implemented and tested against independent values. | |
| CORE-04 | Multi-body propagation and event architecture | design | no | CORE-01, CORE-02 | not-started | Design decides patched conics / sphere-of-influence handling, on-rails versus powered propagation, event types (SOI change, periapsis, impact, burn start/end) and the core side of time warp, with evidence for method choices. | |
| CORE-05 | Patched-conic / SOI propagation | impl | no | CORE-03, CORE-04, DATA-02 | not-started | Earth–Moon trajectories propagate across SOI boundaries within documented error bounds. | |
| CORE-06 | Powered-flight integrator (thrust, mass flow, drag hook) | impl | no | CORE-03, CORE-04 | not-started | Integrator chosen by measured evidence; verified against analytic burn cases (e.g. rocket equation) and convergence tests. | |
| CORE-07 | Event detection and warp stepping (core) | impl | no | CORE-03, CORE-04 | not-started | Events are located to stated tolerances; large time steps never skip an event. | |
| CORE-08 | Maneuver planning (maneuver nodes, Hohmann/Lambert transfers, windows, burn prediction) | impl | no | CORE-05, CORE-06 | not-started | A planned Earth-orbit-to-Moon transfer, executed with finite burns, reaches the target within stated tolerances. | |
| CORE-09 | Atmosphere and drag approximation (Earth ascent and return) | impl | no | CORE-03, DATA-01 | not-started | Documented atmosphere and drag model with tests; limits stated. | |
| CORE-10 | Headless scenario runner and telemetry for multi-body and powered cases | impl | no | CORE-05, CORE-06, CORE-07 | not-started | Reproducible scenario files produce telemetry usable for debugging and acceptance. | |

### Celestial data

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| DATA-01 | Celestial data pipeline: sources, provenance and licences, format, stable IDs, observed / modeled / generated labelling | design | no | CORE-02 | not-started | Design defines a reproducible import process and on-disk format; dataset terms reviewed. | |
| DATA-02 | Earth–Moon ephemeris and physical properties | impl | no | DATA-01 | not-started | Earth–Moon data imported reproducibly with provenance and verified against the source. | |

### Spacecraft model (core-side)

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| SHIP-01 | Spacecraft domain model: components, mass properties, propulsion, propellant, staging, attitude; data-driven property schema and fallbacks | design | no | CORE-02 | not-started | Design defines game-independent component and assembly representations, units and the data schema used later by CRAFT-01. | |
| SHIP-02 | Mass properties (mass, centre of mass, inertia tensor) | impl | no | SHIP-01 | not-started | Computed properties verified against analytic shapes. | |
| SHIP-03 | Propulsion, propellant consumption and staging | impl | no | SHIP-01 | not-started | Thrust, mass flow and staging verified against the rocket equation and conservation checks. | |
| SHIP-04 | Rigid-body attitude dynamics and control laws | impl | no | SHIP-01, CORE-03 | not-started | Torque-free and controlled rotation verified (energy, angular momentum, stability of controllers). | |

### Platform

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| PLAT-01 | Revalidate platform target (Minecraft 1.21.1 / NeoForge, toolchain, current releases of representative tech mods) | research | no | — | planning | decision record confirms or changes the target with evidence. | [task](tasks/PLAT-01-platform-target.md) (draft on `node/PLAT-01-platform-target`) |
| PLAT-02 | Module layout and compile-time boundary enforcement (core / platform / integrations / api, ModDevGradle) | design | no | PLAT-01 | not-started | Design and build skeleton in which the core cannot see game classes, enforced by the build. | |
| PLAT-03 | Minimal NeoForge adapter | impl | no | PLAT-02, CORE-01 | not-started | Mod loads standalone, embeds the core and advances a simulation clock from the server tick. | |
| PLAT-04 | Platform test harness (GameTest / headless server, optional-mod present/absent matrix) | impl | no | PLAT-03 | not-started | Game tests run headlessly in CI with and without representative optional mods. | |
| PLAT-05 | Second-version port experiment (26.1.2) | research | no | PLAT-04, MOVE-05 | not-started | Report measures where the port needed changes and what it implies for architecture. | |

### Spacecraft representation

See [architecture §6](architecture.md#6-spacecraft-representation-major-open-decision).

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| MOVE-01 | Moving-block evaluation protocol | design | no | PLAT-01 | not-started | Shared scenarios, metrics and pass criteria (block entity ticking, persistence, item/fluid/energy exchange, player and automation interaction, representative Create/Mekanism/AE2 machines, unload/reload, rotation, server behaviour) and a survey of existing projects' known failures. | |
| MOVE-02 | Prototype: stationary backing block space with transformed projection | research | no | MOVE-01, PLAT-04 | not-started | Protocol results reported. | |
| MOVE-03 | Prototype: independent moving sublevels / reference frames | research | no | MOVE-01, PLAT-04 | not-started | Protocol results reported. | |
| MOVE-04 | Baseline: entity-based assembly | research | no | MOVE-01, PLAT-04 | not-started | Protocol results reported for comparison. | |
| MOVE-05 | Spacecraft representation decision | design | no | MOVE-02, MOVE-03, MOVE-04 | not-started | decision record records the choice, the evidence, rejected alternatives and porting burden; architecture.md updated. | |

### Game-side simulation services

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| TIME-01 | Time-warp and scheduling policy (players, block ticking aboard and off craft, chunk loading, multiplayer) | design | no | CORE-04, MOVE-05, PLAT-03 | not-started | Policy resolves the time-warp open decision in architecture §11. | |
| TIME-02 | Time warp in game | impl | no | TIME-01, CORE-07 | not-started | Warp follows the policy; events and burns are never skipped. | |
| NET-01 | Server-authoritative state sync and client prediction | design | no | CORE-02, MOVE-05 | not-started | Design defines snapshots, synchronization and reconciliation needed by gameplay. | |
| NET-02 | Craft and simulation state sync | impl | no | NET-01, PLAT-03 | not-started | Multiplayer test shows consistent craft state across clients. | |
| SAVE-01 | Persistent scientific state schema and migrations | design | no | CORE-02, SHIP-01 | not-started | Versioned schema covering identifiers, time, frames and spacecraft state. | |
| SAVE-02 | Core serialization and migrations | impl | no | SAVE-01 | not-started | Round-trip and migration tests pass headlessly. | |
| SAVE-03 | World-save integration | impl | no | SAVE-02, PLAT-03 | not-started | Save/reload game tests preserve simulation state exactly. | |

### Worlds and surfaces (first-mission scope)

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| WORLD-01 | First-mission surface and transition model | design | no | CORE-02, PLAT-03 | not-started | Research summary of candidate surface models; decision for the first mission (likely a temporary local-world approximation) with its limitations stated explicitly. | |
| WORLD-02 | Lunar surface world (gravity, basic terrain) | impl | no | WORLD-01 | not-started | A playable lunar surface with correct local gravity. | |
| WORLD-03 | Earth launch site bound to the rotating body frame | impl | no | WORLD-01, CORE-03, DATA-02 | not-started | Local terrain stays stationary in its frame while the body moves and rotates astronomically. | |
| WORLD-04 | Ascent transition: surface to space | impl | no | WORLD-03, MOVE-05, CORE-07 | not-started | A craft leaves the launch site and continues as a simulated orbital object without state discontinuity. | |
| WORLD-05 | Descent and landing transition: space to surface (Moon, Earth return) | impl | no | WORLD-02, WORLD-04, CORE-09 | not-started | A craft lands on the Moon and on Earth from orbit without state discontinuity. | |

### Block-built craft

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| CRAFT-01 | Block-to-component mapping: data-driven properties, tags, unknown-block fallbacks and diagnostics | design | no | SHIP-01, PLAT-03 | not-started | Data schema with precedence rules and fallbacks; unknown blocks get sensible properties and diagnostics. | |
| CRAFT-02 | Assembly scan to physical properties | impl | no | CRAFT-01, MOVE-05, SHIP-02 | not-started | A built craft reports mass, centre of mass and inertia derived from its blocks. | |
| CRAFT-03 | Engines, tanks and propellant fluids | impl | no | CRAFT-01, SHIP-03 | not-started | Propulsion blocks exchange propellant through standard fluid interfaces and feed the propulsion model. | |
| CRAFT-04 | Control hardware (control seat, gyroscopes, RCS) | impl | no | CRAFT-01, SHIP-04 | not-started | Control blocks provide torque and input to the attitude model. | |
| CRAFT-05 | Ship motion from simulation and terrain collision | impl | no | CRAFT-02, CORE-06, CORE-09, MOVE-05 | not-started | Simulated motion drives the chosen representation; collisions with terrain behave sensibly. | |
| CRAFT-06 | Piloting (input, throttle, SAS, staging, server authority) | impl | no | CRAFT-03, CRAFT-04, CRAFT-05, NET-02 | not-started | A player can fly a craft in single- and multiplayer. | |
| CRAFT-07 | Minimal mission recipes and placeholder progression | impl | no | CRAFT-03, CRAFT-04 | not-started | Mission components and propellant are obtainable in survival without other mods. | |

### Presentation

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| UI-01 | Instrumentation and assistance UX (HUD, attitude indicator, map view, maneuver editor, assistance levels) | design | no | CORE-04, SHIP-01 | not-started | UX design understandable without expert aerospace knowledge; assistance never silently discards orbital mechanics. | |
| UI-02 | Flight HUD and telemetry | impl | no | UI-01, NET-02, CRAFT-02 | not-started | HUD shows the telemetry required by UI-01. | |
| UI-03 | Map view and maneuver planner UI | impl | no | UI-01, CORE-08, NET-02 | not-started | A player can plan a lunar transfer in the map view. | |
| REND-01 | Celestial rendering from simulation (true positions, floating origin, interpolation) | design | no | CORE-02, PLAT-03 | not-started | Design for rendering bodies from simulated state rather than scripted animations. | |
| REND-02 | Sky and celestial body rendering | impl | no | REND-01, DATA-02, NET-02 | not-started | Earth, Moon and Sun render at simulated positions from the surface and from orbit. | |

### Milestones to the first lunar mission

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| GATE-1 | Headless core accepted | gate | no | CORE-01 | not-started | Architecture §10 step 1 complete. | |
| GATE-2 | Platform and spacecraft risks retired | gate | no | MOVE-05, PLAT-05, GATE-1 | not-started | Spacecraft representation chosen with evidence; port feasibility measured; architecture.md updated. | |
| GATE-3 | Early spaceflight: a block-built craft launches to a stable orbit | gate | no | GATE-2, CRAFT-06, CRAFT-07, WORLD-04, TIME-02, SAVE-03, UI-02, REND-02 | not-started | Survival-mode demonstration without other gameplay mods, persisted across save/reload, with time warp. | |
| GATE-4 | First lunar mission: transfer, land and return | gate | no | GATE-3, CORE-08, CORE-05, UI-03, WORLD-05 | not-started | The early gameplay milestone in vision.md, with known limitations of scale, terrain and atmosphere documented. | |

### Orbital infrastructure (coarse)

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| RMAP-1 | Detail the orbital-infrastructure and spacecraft-systems phases | roadmap | no | GATE-3 | not-started | Coarse ORB, REND-03 and SYS nodes replaced or confirmed with detailed dependencies; changelog updated. | |
| ORB-01 | Rendezvous tools (relative motion, closest approach, target tracking) | impl | yes | RMAP-1, CORE-08, UI-03 | not-started | To be defined by RMAP-1. | |
| ORB-02 | Docking and structure merge/split | design | yes | RMAP-1, MOVE-05, NET-01, SAVE-01 | not-started | To be defined by RMAP-1. | |
| ORB-03 | Docking | impl | yes | RMAP-1, ORB-02, CRAFT-06 | not-started | To be defined by RMAP-1. | |
| ORB-04 | Persistent stations and inactive craft | impl | yes | RMAP-1, TIME-02, SAVE-03 | not-started | To be defined by RMAP-1. | |
| REND-03 | Observing other craft at a distance | impl | yes | RMAP-1, REND-02, NET-02 | not-started | To be defined by RMAP-1. | |
| GATE-5 | Orbital infrastructure: plan burns, rendezvous, dock, build stations, reuse craft | gate | no | GATE-3, ORB-01, ORB-03, ORB-04, REND-03 | not-started | Vision milestone "Orbital infrastructure" demonstrated. | |

### Spacecraft systems (coarse)

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| SYS-01 | Power, thermal and reentry heating, life support models, and realism/assistance settings | design | yes | RMAP-1, SHIP-01, CORE-09 | not-started | To be defined by RMAP-1. | |
| SYS-02 | Power | impl | yes | RMAP-1, SYS-01, CRAFT-01 | not-started | To be defined by RMAP-1. | |
| SYS-03 | Thermal management and reentry heating | impl | yes | RMAP-1, SYS-01, CRAFT-01 | not-started | To be defined by RMAP-1. | |
| SYS-04 | Life support | impl | yes | RMAP-1, SYS-01, CRAFT-01 | not-started | To be defined by RMAP-1. | |

### Standalone industry and interoperability (coarse)

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| RMAP-2 | Detail the standalone-industry and interoperability phase | roadmap | no | GATE-3 | not-started | Coarse IND, INT and API nodes replaced or confirmed with detailed dependencies; supported versions of target mods rechecked; changelog updated. | |
| IND-01 | Resource and interoperability semantics (units, simulate/commit, tags, capability translation, optional-integration isolation) | design | yes | RMAP-2, PLAT-02, CRAFT-01 | not-started | To be defined by RMAP-2. | |
| IND-02 | Standalone machinery (propellant production, power generation, manufacturing, storage) | impl | yes | RMAP-2, IND-01, SYS-02 | not-started | To be defined by RMAP-2. | |
| IND-03 | Programmable flight computer design | design | yes | RMAP-2, CORE-08, CRAFT-01 | not-started | To be defined by RMAP-2. | |
| IND-04 | Programmable flight computer | impl | yes | RMAP-2, IND-03, CRAFT-06 | not-started | To be defined by RMAP-2. | |
| INT-01 | CC: Tweaked integration (optional) | impl | yes | RMAP-2, IND-04, IND-01 | not-started | To be defined by RMAP-2. | |
| INT-02 | Create integration (optional) | impl | yes | RMAP-2, IND-01, PLAT-04 | not-started | To be defined by RMAP-2. | |
| INT-03 | Mekanism integration (optional) | impl | yes | RMAP-2, IND-01, PLAT-04 | not-started | To be defined by RMAP-2. | |
| INT-04 | Applied Energistics 2 integration (optional) | impl | yes | RMAP-2, IND-01, PLAT-04 | not-started | To be defined by RMAP-2. | |
| INT-05 | Immersive Engineering integration (optional) | impl | yes | RMAP-2, IND-01, PLAT-04 | not-started | To be defined by RMAP-2. | |
| INT-06 | Deep integration aboard moving craft (validation) | research | yes | RMAP-2, INT-02, INT-03, INT-04, INT-05, MOVE-05 | not-started | To be defined by RMAP-2. | |
| API-01 | Public extension contracts derived from real integration cases | design | yes | RMAP-2, INT-01, INT-02, INT-03, INT-04, INT-05 | not-started | To be defined by RMAP-2. | |
| GATE-6 | Standalone industry and integration | gate | no | GATE-4, IND-02, IND-04, INT-01, INT-02, INT-03, INT-04, INT-05, INT-06, SYS-02, SYS-03, SYS-04 | not-started | Complete standalone progression proven; claimed integration levels tested per game version. | |

### Solar system (coarse)

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| RMAP-3 | Detail the solar-system phase | roadmap | no | GATE-4, RMAP-1, RMAP-2 | not-started | Coarse SOL nodes replaced or confirmed with detailed dependencies; changelog updated. | |
| SOL-01 | Solar-system ephemerides and body catalog | impl | yes | RMAP-3, DATA-02, CORE-05 | not-started | To be defined by RMAP-3. | |
| SOL-02 | Real-scale planet surface representation and terrain datasets | design | yes | RMAP-3, GATE-4, DATA-01 | not-started | To be defined by RMAP-3. | |
| SOL-03 | Terrain dataset pipeline and generation | impl | yes | RMAP-3, SOL-02 | not-started | To be defined by RMAP-3. | |
| SOL-04 | Off-Earth resource extraction and in-situ propellant | impl | yes | RMAP-3, IND-02, SOL-03 | not-started | To be defined by RMAP-3. | |
| SOL-05 | Colonies and automated logistics | impl | yes | RMAP-3, SOL-04, ORB-04, IND-04 | not-started | To be defined by RMAP-3. | |
| SOL-06 | Higher-fidelity dynamics evaluation (N-body, perturbations) | research | yes | RMAP-3, SOL-01 | not-started | To be defined by RMAP-3. | |
| GATE-7 | Solar-system industry | gate | no | GATE-5, GATE-6, SOL-01, SOL-05, SOL-06 | not-started | Vision milestone "Solar-system industry" demonstrated. | |

### Interstellar (placeholder)

| ID | Node | Type | Coarse | Depends on | Status | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- |
| RMAP-4 | Detail the interstellar phase | roadmap | no | GATE-7 | not-started | Coarse STAR nodes replaced or confirmed; changelog updated. | |
| STAR-01 | Stellar and interstellar environment (catalogs, procedural systems, galactic-scale coordinates) | design | yes | RMAP-4 | not-started | To be defined by RMAP-4. | |
| STAR-02 | Advanced propulsion and long-duration voyages | impl | yes | RMAP-4, STAR-01 | not-started | To be defined by RMAP-4. | |
| STAR-03 | Settlement of other systems | impl | yes | RMAP-4, STAR-02 | not-started | To be defined by RMAP-4. | |
| GATE-8 | Interstellar exploration | gate | no | STAR-03 | not-started | Vision milestone "Interstellar exploration" demonstrated. | |

## Ready and active

Keep this list in sync with the tables.

- In planning: PLAT-01.
- In progress: CORE-01.
- Ready: none.
- Opens when CORE-01 is done: CORE-02, PLAT-03 (once PLAT-02 is also done), GATE-1.

Examples of the parallelism the graph allows: after PLAT-01, PLAT-02 and MOVE-01 run in parallel; MOVE-02, MOVE-03 and MOVE-04 are three parallel prototypes behind the MOVE-01 protocol; after CORE-02, CORE-03, CORE-04, DATA-01, SHIP-01 and SAVE-01 all open; SHIP-02 to SHIP-04 run in parallel behind SHIP-01; CRAFT-02 to CRAFT-04 behind CRAFT-01.

## Changelog

- 2026-12-13: Initial roadmap.
- 2026-12-13: Added version-control rules (status commits on `main`, branch and worktree per node, checkpoint commits).
- 2026-12-13: Version control: node worktrees live in `.claude/worktrees/<ID>-<slug>`, one per node, shared by the planning and implementation sessions in turn; acceptance tests are written outside the node worktree.
- 2026-12-13: Added workflow per node (planning agent, requester approval, independent acceptance tests, implementation agent, conflict handling).
- 2026-12-13: Renamed node type `spec` to `design` to avoid confusion with task specs. Added artifacts by node type, the task-spec authorship rule, ID-based naming, `docs/decisions/`, and made this file the only record of node status.
- 2026-12-13: Replaced the relay-based acceptance workflow with the generator–evaluator workflow in `docs/verification/README.md`: contract in the approved task spec, frozen suite outside this repository, reports committed to `main` for implementers to read directly, verification levels V0–V2.
- 2026-12-13: Added requirements change control to the policy (spec authority, change requests, propagation, consistency checks). Step 5 "Conflict" became "Change request"; steps 2 and 6 include consistency checks.
- 2026-12-13: Sessions start through `tools/harness/space-agent`; acceptance suites are versioned in this repository with node worktrees excluding them; held-out cases are content-addressed snapshots outside it.
