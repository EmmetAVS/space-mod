# Roadmap

Status: revised 2026-12-14 around playable vertical slices (see the [changelog](#changelog) and [DR-001](decisions/DR-001-revised-product-direction.md)). This is the dependency graph of work from the current foundation to the long-term vision in [vision.md](vision.md). Phases 0–6 are detailed. Phase 7 (expansion) is deliberately **coarse** and must be detailed by its `RMAP` nodes before work starts.

| Document | Answers |
| --- | --- |
| [vision.md](vision.md) | What the mod is for and what players should be able to do. |
| [architecture.md](architecture.md) | System boundaries, constraints, hypotheses and open decisions. |
| [decisions/DR-001](decisions/DR-001-revised-product-direction.md) | Established product decisions, open architecture hypotheses and deferred gameplay questions. |
| **roadmap.md** (this file) | Which units of work exist, what each depends on, its status, verification level and model tiers. |
| [craft-and-station-direction-handoff.md](craft-and-station-direction-handoff.md) | Handoff on the change of direction for craft and stations (DEPLOY-01, ASSY-02, Rescue): what the next roadmap session should know that this file does not show. No authority, and not a record of status. |
| `docs/tasks/` | The requirements and acceptance criteria of one node, where it needs them (see [Artifacts by node type](#artifacts-by-node-type)). |
| `docs/decisions/` | Design documents, decision records and research reports. |
| [`docs/verification/`](verification/README.md) | Requirements change control and verification policy (canonical), and each node's verification records. |
| `docs/exec-plans/` | How one node is being carried out (see [PLANS.md](../PLANS.md)). |

## Phases and demonstrations

Each phase ends in a `DEMO` gate: something a player can see working in Minecraft. A phase is a grouping, not a barrier. A node depends only on what it actually needs, so later-phase nodes start as soon as their own dependencies are done, and minimal versions of cross-cutting systems arrive with the first demonstration that needs them.

| Phase | Demonstration | What it proves |
| --- | --- | --- |
| 0 Foundation | (CORE-01 accepted, mod skeleton running) | The orbital core is verified and the mod runs in Minecraft. |
| 1 Basic playable space | DEMO-1 | Players sit in full-size craft in a void space dimension, look out of the windows and see each other and the sky. |
| 2 Orbital gameplay | DEMO-2 | The core drives a craft's orbit; burns change it; instruments agree. |
| 3 Independent encounters | DEMO-3 | Separate craft meet in a shared local region at physically meaningful relative positions; impacts; persistence. **Highest-priority architecture experiment.** |
| 3 Independent encounters | DEMO-7 | A stranded player is found, reached with limited fuel and brought home: the first complete mission, with placeholder craft. |
| 4 Custom craft and deployment | DEMO-4 | Player-built craft fly with properties from their blocks and deploy into working block environments in safe orbits. |
| 5 Navigation and time warp | DEMO-5 | Planning, consented multiplayer warp, warp to events, prepared encounters. |
| 6 Planetary missions | DEMO-6 | Launch, transfer, land on the Moon, deploy and return. |
| 7 Expansion (coarse) | GATE-5 to GATE-8 | Docking, satellites, stations, survival systems, industry, integrations, more planets, interstellar. Long-term ambition, not a release commitment. |

Spacecraft visual polish (REND-07 to REND-09, and audio in REND-11) is scheduled alongside the features it decorates but deliberately sits outside the demonstrations: no `DEMO` gate, and no dependency of one, waits for it. The same holds for realistic celestial lighting and atmospheric rendering (REND-10).

Prototype nodes (`research`) answer one technical question each, with placeholder geometry, predetermined trajectories, creative mode and debug commands where those suffice. Their findings feed the `impl` nodes that follow.

## How to read and use this roadmap

### Node types

| Type | Shape in graph | Meaning |
| --- | --- | --- |
| `design` | hexagon | A design or decision record in `docs/decisions/`. Used only where several nodes need a shared decision that a prototype cannot settle more cheaply. |
| `research` | parallelogram | A prototype or investigation whose output is evidence and a report. Prototype code may seed the following `impl` node but is not accepted as product code by this node. |
| `impl` | rectangle | Implementation with tests. |
| `gate` | stadium | A demonstration or checkpoint. No work of its own: done when its dependencies are done and the demonstration passes. |
| `roadmap` | double-bordered box | A roadmap-detailing node (`RMAP-n`): revisit this file for a coarse phase using evidence from completed work, and replace or refine its coarse nodes. |

**Coarse nodes** (`Coarse` = yes, dashed outline) have not been planned in detail; their scope, split, dependencies, level and tiers are provisional. Every coarse node depends on its phase's `RMAP` node, so the graph prevents work on it before the roadmap is revisited.

### Statuses and lifecycle

| Status | Meaning | Who records it |
| --- | --- | --- |
| `not-started` | No work yet. | — |
| `planning` | Planning and requirements clarification under way. | The launcher, when the planner session starts on a ready node. |
| `planned` | The planning artifacts the node needs are final and the requester has approved them. | The requester, with `space-agent <ID> approve`. |
| `in-progress` | Execution has begun (implementation, research or design work). | The launcher, when the first implementer session starts on a `planned` node. |
| `blocked` | Work cannot proceed. State the reason, and the status it resumes at, in the Status cell. | Any agent or the requester, as a roadmap commit. |
| `done` | Accepted and merged. | The requester, at acceptance. |

A node is **ready** when it is `not-started`, not coarse, and every dependency is `done`. Readiness is derived; the [Ready and active](#ready-and-active) list is generated from the tables.

- **Approval is explicit.** Only the requester's `approve` command moves a node to `planned`; an artifact existing, or an agent saying so, never counts as approval. `approve` publishes the approved task spec and any new contract documents to `main` (where the spec is authoritative), links the artifacts, and records the approved branch commit in the commit message. Agent sessions cannot run it.
- **Transitions are recorded only for sessions that start.** The launcher records `planning` or `in-progress` after every other check has passed (dependencies, status, branch, worktree, handoff checks, the Claude executable). If Claude then fails to start, it reverts the status in a second commit.
- **Interrupted sessions** leave the status unchanged. Resume with `space-agent <ID> <role> --resume "<ID> <role>"` (or a fresh session); the worktree, branch and ExecPlan carry the state.
- **Blocked nodes.** Planner and implementer sessions may still run on a `blocked` node, to gather evidence or prepare a change request; the launcher does not change the status. The exception is a node waiting for an unfinished dependency: the launcher refuses every session and `approve` until that dependency is `done`. The requester unblocks it with a roadmap commit back to the status it resumes at.
- **Reopening or revising an approved plan** is a requester roadmap change back to `planning`.

This roadmap is the **only** place node status is recorded. Task specs, design documents and decision records name their node ID and point here. ExecPlans keep their milestone-level Progress section, as PLANS.md requires.

### Verification levels and model tiers

Every detailed node states a verification **Level** and recommended capability **Tiers**. Both are recommendations of the roadmap; the approved task spec fixes the level for nodes that have one (check M0 compares them).

| Level | Use for |
| --- | --- |
| `V2` | Foundational numerical behaviour where defects are silent and spread (CORE-01). |
| `V1` | Physics and frames, persistence, region transitions, assembly and deployment, warp and anything that can duplicate, lose or silently corrupt state: an independent suite from the task spec. |
| `V0` | Ordinary gameplay features, placeholders, tooling: development tests (game tests where behaviour is in-game) plus requester review. |
| `review` | `design` and `research` nodes: requester review of the report or decision. |

The [verification policy](verification/README.md#5-verification-levels) defines the levels. CORE-01's unusually strict scientific requirements are not a template: each node's criteria come from observable gameplay, reliability and justified physical requirements.

Tiers name the capability recommended for each role as `plan / exec / verify` (`—` = role not used):

| Tier | For | Current mapping ([tools/harness/tiers.json](../tools/harness/tiers.json)) |
| --- | --- | --- |
| `small` | Routine, well-specified, low-risk work. | Haiku |
| `standard` | Ordinary implementation of a clear plan. | Sonnet, medium effort |
| `advanced` | Complex engineering, debugging, independent test design. | Sonnet, high effort |
| `frontier` | Hard architecture, numerical or ambiguous reasoning with costly mistakes. | Opus, high effort |

Tiers are set by uncertainty, complexity, the consequence of mistakes and how well verification will catch them: a well-specified node with a strong independent suite can be executed at a lower tier than it was planned at. Deterministic checks (tests, invariant checks) are tooling, not model work. The launcher uses the node's tier; `--tier`, `--model` and `--effort` override it. Coarse nodes say `provisional`.

**Escalate** one tier, recording why in the ExecPlan's Decision Log, when a session repeats the same failed approach, two consecutive candidates fail on the same defect, or the requester has to intervene twice on the same problem. Do not start every node at the highest tier. At acceptance, the ExecPlan's Outcomes section records the tiers used (`space-agent usage <ID>` lists sessions), the number of candidates and requester interventions; this is the only tracking.

**Concurrency.** Usage limits are shared: run at most two or three sessions at once, and prefer finishing a node over opening another.

### Artifacts by node type

Each layer has one job. The roadmap holds identity, dependencies, status, level and tiers. A task spec holds requirements and acceptance criteria approved by the requester, which the implementer may not change and against which independent acceptance tests are written. An ExecPlan holds the implementer's design, decisions and progress, names the task spec as the binding authority and records the contract revision it restates ([policy §2](verification/README.md#2-authority-and-requirement-changes)). ExecPlans live on the node branch until acceptance.

| Node type | Task spec in `docs/tasks/` | ExecPlan | Output |
| --- | --- | --- | --- |
| `impl` at V1 or V2 | Required | Required | Code and tests |
| `impl` at V0 | Optional: "Done when" may be enough | Required if the work is complex | Code and tests |
| `design` | Not needed | Optional | Decision record in `docs/decisions/` |
| `research` | Only if it needs its own pass criteria | Required for prototypes | Report in `docs/decisions/` |
| `roadmap`, `gate` | Not needed | Not needed | Edits to this file / demonstration recorded in the Artifacts column |

Rules for task specs: written just in time, when the node becomes ready; drafted by the planning agent and approved by the requester; never written or edited by the implementation agent; may tighten "Done when", never loosen it; state the verification level and contain the complete contract (policy).

### Workflow per node

The requester makes two decisions per node: approving the plan and accepting the result. Everything between is done by agents and the launcher ([policy](verification/README.md)).

| Step | Who | Does | Status |
| --- | --- | --- | --- |
| 1. Plan | Planning agent (`space-agent <ID> planner`) | Researches, may prototype, drafts the task spec (if needed) and the ExecPlan on the node branch, then stops. No production code. | `planning` (recorded on start) |
| 2. Approve | Requester (`space-agent <ID> approve`) | Reviews the plan; approving publishes the spec to `main`. | `planned` |
| 3. Execute | Implementation agent (`space-agent <ID> implementer`) | Implements or carries out the research or design, runs the development tests and commits `<ID>: candidate C<n>` with its evidence (tests, significant decisions, limitations). Never reads acceptance suites or edits the task spec. | `in-progress` (recorded on first start) |
| 3′. Verify (V1, V2 only) | Verification agent (`space-agent <ID> verifier`), alongside step 3 | Authors and freezes the acceptance suite from the contract on its own branch, evaluates candidates and commits reports there. The implementer reads them at its next start. | — |
| 4. Accept | Requester (`space-agent <ID> accept`) | Reviews the candidate's evidence (and the final report at V1/V2); accepting integrates it, moves the ExecPlan to `completed/` and refreshes the ready list. | `done` |

A requirement that must change is raised as `CR-<n> (proposed)`, with evidence, and blocks acceptance until the requester decides ([policy §2](verification/README.md#2-authority-and-requirement-changes)). `roadmap` and `gate` nodes are handled in roadmap sessions (`space-agent roadmap`).

### Version control

- **Only short launcher commands change `main`**: status transitions, `approve` and `accept`. They are serialized by a lock and fast-forward `main` in the main checkout, so they never overwrite anyone's uncommitted files. Roadmap sessions also commit roadmap edits there, and should commit promptly.
- **Every long-running session has its own worktree**, created and reused by the launcher ([tools/harness/README.md](../tools/harness/README.md)):
  - node branch `node/<ID>-<slug>`, in `.claude/worktrees/<ID>-<slug>`, used by the planner and then the implementer (no `acceptance/`);
  - verifier branch `verify/<ID>`, in `.claude/worktrees/verify-<ID>`, holding the suite, freeze records and reports;
  - `.claude/worktrees/eval-<ID>`, a detached checkout for evaluating candidates.
- **Candidates and reports travel as commits on their branches**, and reach `main` together when the node is accepted. Held-out cases stay outside the repository.
- **The launcher merges `main` into a session's branch when the session starts**, so work picks up contract changes and other nodes' integrations without the requester.
- **Commit at every checkpoint**, with messages starting with the node ID (`CORE-03: frame transforms (M2)`).
- **Commit only your own changes**; never secrets, build output, virtual environments or `.claude/settings.local.json`.

### Naming

New task specs, ExecPlans, design documents and decision records start with their node ID, e.g. `docs/tasks/CORE-03-frames-and-time.md`, `docs/decisions/REGION-03-local-regions.md`. Task 001 predates this convention and belongs to CORE-01. Decisions not tied to a node use `DR-NNN-slug.md`.

### Rules

1. A node may leave `not-started` only when **every** dependency is `done`. If work genuinely needs to begin earlier, the graph is wrong: correct the edge or split the node first, in its own change, and record why in the changelog.
2. A `coarse` node never leaves `not-started`. An agent that reaches one stops and reports that its `RMAP` node must be done first.
3. Keep statuses current: through the launcher and `approve` where they apply, otherwise in the same change as the work. Link artifacts in the Artifacts column.
4. If a `done` node is reopened, set it back to `in-progress` and mark dependants that are in progress as `blocked`.
5. The tables are canonical. The Mermaid graph mirrors them exactly and both stay acyclic. `A --> B` means "B depends on A". Run `tools/harness/check-invariants roadmap` after every edit.
6. New nodes get new IDs; IDs are never reused. Superseded nodes move to the [superseded table](#superseded-nodes) with their replacement. Record every change in the changelog.
7. Prefer a focused prototype to a standalone design node when it can settle the same question.
8. Keep nodes few and coherent. Before adding a node, look for an unstarted one that overlaps with the work, or that players would see as the same feature, and widen that one. Being used together is reason enough; shared code is not needed. Keep a part separate only if another node needs it earlier, it waits for something the rest does not, its risk calls for a different verification level, or the whole would be too large to plan and accept at once. A node that has started is not widened. Whoever notices that two unstarted nodes overlap proposes a merge to the requester; the merged node keeps one ID and the other moves to the superseded table (rule 6).

### Long-term orbital and stellar compatibility

These are architectural compatibility requirements, not additions to the current demonstrations or authorization to implement deferred physics early. Keep the analytical two-body path fast and unchanged where it is sufficient. Do not introduce a universal N-body engine, mandatory dependencies, or speculative abstraction layers to satisfy these notes. The owning nodes below address the requirements when their existing roadmap dependencies make them ready; no new critical-path dependencies are implied.

| Capability | Owner and compatibility boundary |
| --- | --- |
| Multiple physics models behind prediction and event consumers | CORE-04 defines a trajectory-oriented prediction contract using state at an instant and model validity/predictability, not an assumption that every path has Keplerian elements. CORE-07 detects events over supported trajectories. CORE-08 consumes those predictions while implementing only its planned basic transfers and departure windows. Keep the current analytical Kepler path as the efficient option. |
| Earth–Moon transfers and model transitions | CORE-05 owns the playable patched-conic (or equivalent) Earth–Moon baseline, including departure, insertion and flyby cases appropriate to the lunar mission. A change of central-body/model must preserve physical position and velocity at the transition epoch. This is not a commitment to multi-body integration. |
| General local-region reference motion | REGION-01 to REGION-03 test and decide how a region follows a supported reference trajectory; the mapping must use its position and velocity at the same instant, rather than require a coasting Kepler orbit. Translating origins is the initial need. Rotating frames and their non-inertial effects remain deferred unless a demonstrated gameplay case needs them; DEPLOY-01 tests one, working aboard a craft that thrusts and turns. REGION-04 implements the resulting decision. |
| Safe deployed stations and Lagrange-point gameplay | DEPLOY-02 owns the initial conservative safe-coasting-orbit rule. It must not make that rule the only possible future definition of a safe deployed trajectory: later station gameplay may admit stable or actively maintained trajectories. RMAP-1 / ORB-04 own station gameplay and deployment evolution; SOL-06 investigates restricted-three-body dynamics as the first candidate for Lagrange-point orbits and station-keeping. Full N-body remains a separate, evidence-driven option. |
| Moving stellar systems and their data | DATA-01 / SOL-01 own extensible celestial data and solar-system ephemerides; their data boundary should not assume every system is rooted at the Sun. STAR-01 owns the interstellar frame and environment design, including stellar positions and velocities at departure and arrival, initially permitting constant-velocity system motion and multiple-star associations. RMAP-3 and RMAP-4 detail those later scopes. |

## Graph

```mermaid
flowchart TD
    classDef done fill:#c8e6c9,stroke:#2e7d32,color:#000
    classDef inprogress fill:#fff3c4,stroke:#f9a825,color:#000
    classDef planning fill:#e3f2fd,stroke:#1565c0,color:#000
    classDef blocked fill:#ffcdd2,stroke:#c62828,color:#000
    classDef coarse stroke-dasharray: 5 5,color:#555

    subgraph P0_G["Phase 0 Foundation"]
        CORE_01["CORE-01 Two-body propagator"]
        PLAT_01[/"PLAT-01 Revalidate platform target"/]
        PLAT_02["PLAT-02 Mod skeleton & build boundaries"]
        CORE_02{{"CORE-02 Coordinate, time & identity conventions"}}
    end

    subgraph P1_G["Phase 1 Basic playable space"]
        SPACE_01["SPACE-01 Space dimension"]
        SPACE_02["SPACE-02 Weightlessness"]
        SPACE_03["SPACE-03 Spacesuit movement"]
        SPACE_04["SPACE-04 Unsuited movement"]
        SPACE_05["SPACE-05 Recovering a death in space"]
        SPACE_06["SPACE-06 Source velocity"]
        VEH_01[/"VEH-01 Vehicle prototype"/]
        VEH_02["VEH-02 Placeholder spacecraft"]
        REND_04["REND-04 Basic celestial rendering"]
        DEMO_1(["DEMO-1 Basic playable space"])
    end

    subgraph P2_G["Phase 2 Orbital gameplay"]
        PLAT_03["PLAT-03 Core in the mod & astronomical clock"]
        CORE_03["CORE-03 Frames & time library"]
        BODY_01["BODY-01 Gameplay body catalog"]
        BODY_02["BODY-02 Celestial body rotation"]
        CORE_06["CORE-06 Powered flight"]
        FLY_01["FLY-01 Craft in orbit"]
        CTRL_01["CTRL-01 Basic flight controls"]
        UI_02["UI-02 Minimal navigation instruments"]
        REND_07["REND-07 Exhaust & thruster effects"]
        REND_10["REND-10 Celestial lighting & atmosphere rendering"]
        REND_11["REND-11 Spacecraft audio"]
        CTRL_02["CTRL-02 Creative fuel commands"]
        REND_12["REND-12 Main engine bell artifacts"]
        REND_14["REND-14 Sharper Earth & Moon maps"]
        DEMO_2(["DEMO-2 Orbital gameplay"])
    end

    subgraph P3_G["Phase 3 Encounters"]
        REGION_01[/"REGION-01 Shared moving frame prototype"/]
        VEH_03["VEH-03 Craft culling fix"]
        VEH_04["VEH-04 Craft rider culling fix"]
        REGION_02[/"REGION-02 Region convergence prototype"/]
        REND_05[/"REND-05 Out-of-region rendering prototype"/]
        REGION_03{{"REGION-03 Local-region decision"}}
        PERSIST_01["PERSIST-01 Persistent universe state"]
        REGION_04["REGION-04 Local-region manager"]
        REGION_05["REGION-05 One time for floating players"]
        REGION_06["REGION-06 Precise places far from a body"]
        REND_06["REND-06 Distant & fast craft rendering"]
        CORE_04{{"CORE-04 Prediction & event architecture"}}
        CORE_11["CORE-11 Exact-time propagation"]
        CORE_12["CORE-12 Acceptance suite repair"]
        CORE_13["CORE-13 Propagator audit fixes"]
        CORE_17["CORE-17 Server suite repair"]
        CORE_18["CORE-18 Persistence suite failing case"]
        CORE_07["CORE-07 Event detection"]
        PLAT_06[/"PLAT-06 Engineering audit, part 2"/]
        PLAT_07["PLAT-07 Reusable in-game test sessions"]
        IMPACT_01["IMPACT-01 Simplified impacts"]
        DEMO_3(["DEMO-3 Independent encounters"])
        UI_05["UI-05 Target display"]
        DEMO_7(["DEMO-7 Rescue"])
    end

    subgraph P4_G["Phase 4 Custom craft & deployment"]
        ASSY_01[/"ASSY-01 Assembly prototype"/]
        ASSY_02["ASSY-02 Block assembly"]
        CRAFT_02["CRAFT-02 Properties from construction"]
        CRAFT_03["CRAFT-03 Engines, tanks & propellant"]
        CRAFT_04["CRAFT-04 Control blocks"]
        DEPLOY_01[/"DEPLOY-01 Craft & station form prototype"/]
        DEPLOY_02["DEPLOY-02 Orbital deployment"]
        REND_08["REND-08 Spacecraft visual polish"]
        REND_13["REND-13 Distant structure rendering"]
        DEMO_4(["DEMO-4 Custom craft & deployment"])
    end

    subgraph P5_G["Phase 5 Navigation & warp"]
        CORE_14["CORE-14 Long-duration coasting accuracy"]
        TIME_02["TIME-02 Coasting time warp"]
        TIME_03["TIME-03 Warp to event"]
        CORE_08["CORE-08 Manoeuvre planning"]
        UI_06["UI-06 Navigation computer screen"]
        UI_03["UI-03 Map view & planner UI"]
        TIME_04["TIME-04 Planned powered warp"]
        DEMO_5(["DEMO-5 Navigation & warp"])
    end

    subgraph P6_G["Phase 6 Planetary missions"]
        RMAP_5[["RMAP-5 Detail planetary missions"]]
        BODY_03["BODY-03 Orbital gravity parameters"]
        CORE_05["CORE-05 Patched-conic trajectories"]
        CORE_09["CORE-09 Atmosphere & drag"]
        CORE_15["CORE-15 Lunar transfer planning"]
        WORLD_01[/"WORLD-01 Surface/space prototype"/]
        WORLD_02["WORLD-02 Lunar surface"]
        CRAFT_05["CRAFT-05 Near-ground flight & touchdown"]
        WORLD_04["WORLD-04 Ascent to space"]
        FLY_02["FLY-02 Changing central body"]
        CRAFT_08["CRAFT-08 Stage separation"]
        WORLD_05["WORLD-05 Entry, descent & landing"]
        WORLD_06["WORLD-06 Crossing without a craft"]
        REND_15["REND-15 Craft seen from the ground"]
        UI_04["UI-04 Lunar transfers in the map"]
        REND_09["REND-09 Atmospheric entry effects"]
        DEMO_6(["DEMO-6 First lunar mission"])
    end

    subgraph P7a_G["Phase 7 Orbital infrastructure (coarse)"]
        RMAP_1[["RMAP-1 Detail orbital infrastructure"]]
        ORB_01["ORB-01 Navigation computer"]
        ORB_03["ORB-03 Docking"]
        ORB_04["ORB-04 Station building"]
        SAT_01["SAT-01 Satellites"]
        SYS_01{{"SYS-01 Survival systems design"}}
        SYS_02["SYS-02 Power"]
        SYS_03["SYS-03 Heat, materials & reentry"]
        SYS_04["SYS-04 Life support & EVA"]
        GATE_5(["GATE-5 Orbital infrastructure"])
    end

    subgraph P7b_G["Phase 7 Industry & interop (coarse)"]
        RMAP_2[["RMAP-2 Detail industry & interop"]]
        CRAFT_07["CRAFT-07 Recipes & progression"]
        IND_01{{"IND-01 Resource & interop semantics"}}
        IND_02["IND-02 Standalone machinery"]
        IND_04["IND-04 Flight computer"]
        PLAT_04["PLAT-04 Optional-mod test matrix"]
        INT_01["INT-01 CC: Tweaked"]
        INT_02["INT-02 Create"]
        INT_03["INT-03 Mekanism"]
        INT_04["INT-04 AE2"]
        INT_05["INT-05 Immersive Engineering"]
        INT_06[/"INT-06 Machinery in deployed structures"/]
        API_01{{"API-01 Public extension contracts"}}
        PLAT_05[/"PLAT-05 Second-version port"/]
        GATE_6(["GATE-6 Industry & integration"])
    end

    subgraph P7c_G["Phase 7 Solar system (coarse)"]
        RMAP_3[["RMAP-3 Detail solar system"]]
        CORE_16["CORE-16 Wider powered-flight range"]
        DATA_01{{"DATA-01 Celestial data pipeline"}}
        SOL_01["SOL-01 Solar-system bodies"]
        SOL_02{{"SOL-02 Further planet surfaces"}}
        SOL_03["SOL-03 Terrain generation"]
        SOL_04["SOL-04 Off-Earth extraction & ISRU"]
        SOL_05["SOL-05 Colonies & logistics"]
        SOL_06[/"SOL-06 Higher-fidelity dynamics"/]
        GATE_7(["GATE-7 Solar-system industry"])
    end

    subgraph P7d_G["Phase 7 Interstellar (placeholder)"]
        RMAP_4[["RMAP-4 Detail interstellar"]]
        STAR_01{{"STAR-01 Interstellar environment"}}
        STAR_02["STAR-02 Advanced propulsion"]
        STAR_03["STAR-03 Settling other systems"]
        GATE_8(["GATE-8 Interstellar exploration"])
    end

    PLAT_01 --> PLAT_02
    PLAT_02 --> SPACE_01
    PLAT_02 --> VEH_01
    VEH_01 --> VEH_02
    SPACE_01 --> VEH_02
    SPACE_01 --> REND_04
    CORE_02 --> REND_04
    VEH_02 --> DEMO_1
    REND_04 --> DEMO_1
    PLAT_02 --> PLAT_03
    CORE_01 --> PLAT_03
    CORE_02 --> CORE_03
    CORE_01 --> BODY_01
    CORE_02 --> BODY_01
    CORE_01 --> CORE_06
    CORE_02 --> CORE_06
    CORE_06 --> CORE_16
    CORE_08 --> CORE_16
    CORE_14 --> CORE_16
    CORE_16 --> SOL_01
    REGION_06 --> SOL_01
    PLAT_03 --> FLY_01
    CORE_03 --> FLY_01
    BODY_01 --> FLY_01
    VEH_02 --> FLY_01
    REND_04 --> FLY_01
    BODY_01 --> BODY_02
    CORE_03 --> BODY_02
    FLY_01 --> BODY_02
    BODY_02 --> REND_10
    FLY_01 --> CTRL_01
    CORE_06 --> CTRL_01
    FLY_01 --> UI_02
    CTRL_01 --> REND_07
    REND_07 --> REND_12
    REND_12 --> REND_06
    CTRL_01 --> REND_11
    CTRL_01 --> CTRL_02
    UI_02 --> CTRL_02
    CTRL_01 --> DEMO_2
    UI_02 --> DEMO_2
    VEH_01 --> REGION_01
    SPACE_01 --> REGION_01
    SPACE_01 --> SPACE_02
    SPACE_02 --> SPACE_04
    SPACE_04 --> SPACE_03
    SPACE_03 --> SPACE_05
    SPACE_02 --> SPACE_06
    REGION_04 --> SPACE_06
    SPACE_06 --> SPACE_05
    PERSIST_01 --> SPACE_05
    CORE_02 --> REGION_01
    REGION_01 --> REGION_02
    VEH_02 --> VEH_03
    REGION_01 --> VEH_03
    VEH_03 --> VEH_04
    VEH_01 --> REND_05
    CORE_02 --> REND_05
    REGION_02 --> REGION_03
    REND_05 --> REGION_03
    FLY_01 --> PERSIST_01
    REGION_03 --> REGION_04
    FLY_01 --> REGION_04
    PERSIST_01 --> REGION_04
    CORE_14 --> CORE_17
    REGION_04 --> CORE_17
    CORE_17 --> BODY_03
    PERSIST_01 --> CORE_18
    REGION_04 --> CORE_18
    REGION_03 --> REND_06
    REGION_04 --> REND_06
    REGION_04 --> REGION_05
    REGION_04 --> REGION_06
    REGION_05 --> REND_06
    FLY_01 --> REND_06
    CORE_02 --> CORE_04
    CORE_04 --> CORE_07
    CORE_03 --> CORE_07
    CORE_01 --> CORE_07
    CORE_11 --> CORE_07
    CORE_01 --> CORE_11
    CORE_01 --> CORE_12
    CORE_06 --> CORE_12
    CORE_11 --> CORE_12
    CORE_01 --> CORE_13
    CORE_11 --> CORE_13
    CORE_12 --> CORE_13
    CORE_02 --> CORE_11
    CORE_03 --> CORE_11
    CORE_06 --> CORE_11
    BODY_01 --> CORE_11
    FLY_01 --> CORE_11
    CTRL_01 --> PLAT_06
    UI_02 --> PLAT_06
    REGION_01 --> PLAT_06
    VEH_04 --> PLAT_06
    PLAT_02 --> PLAT_07
    REGION_04 --> PLAT_07
    CORE_07 --> IMPACT_01
    REGION_04 --> IMPACT_01
    REGION_04 --> DEMO_3
    REND_06 --> DEMO_3
    IMPACT_01 --> DEMO_3
    PERSIST_01 --> DEMO_3
    CTRL_01 --> DEMO_3
    UI_02 --> UI_05
    REGION_04 --> UI_05
    DEMO_3 --> DEMO_7
    UI_05 --> DEMO_7
    SPACE_04 --> DEMO_7
    VEH_01 --> ASSY_01
    ASSY_01 --> ASSY_02
    VEH_02 --> ASSY_02
    REGION_04 --> ASSY_02
    DEPLOY_01 --> ASSY_02
    ASSY_02 --> CRAFT_02
    ASSY_02 --> CRAFT_03
    CORE_06 --> CRAFT_03
    ASSY_02 --> CRAFT_04
    CTRL_01 --> CRAFT_04
    ASSY_01 --> DEPLOY_01
    REGION_01 --> DEPLOY_01
    REGION_04 --> DEPLOY_01
    DEPLOY_01 --> DEPLOY_02
    ASSY_02 --> DEPLOY_02
    REGION_04 --> DEPLOY_02
    CORE_07 --> DEPLOY_02
    ASSY_02 --> REND_08
    CRAFT_03 --> REND_08
    CRAFT_04 --> REND_08
    DEPLOY_02 --> REND_08
    REND_07 --> REND_08
    CRAFT_02 --> DEMO_4
    CRAFT_03 --> DEMO_4
    CRAFT_04 --> DEMO_4
    DEPLOY_02 --> DEMO_4
    CORE_07 --> CORE_14
    CORE_11 --> CORE_14
    CORE_13 --> CORE_14
    PERSIST_01 --> CORE_14
    CORE_14 --> TIME_02
    CORE_07 --> TIME_02
    PERSIST_01 --> TIME_02
    PLAT_03 --> TIME_02
    IMPACT_01 --> TIME_02
    TIME_02 --> TIME_03
    REGION_04 --> TIME_03
    CORE_06 --> CORE_08
    CORE_07 --> CORE_08
    CORE_08 --> UI_03
    UI_02 --> UI_03
    UI_05 --> UI_06
    UI_06 --> UI_03
    TIME_03 --> TIME_04
    CORE_08 --> TIME_04
    TIME_03 --> DEMO_5
    UI_03 --> DEMO_5
    DEMO_2 --> RMAP_5
    REGION_03 --> RMAP_5
    RMAP_5 --> BODY_03
    BODY_02 --> BODY_03
    CORE_07 --> BODY_03
    CORE_11 --> BODY_03
    RMAP_5 --> CORE_05
    CORE_07 --> CORE_05
    BODY_03 --> CORE_05
    RMAP_5 --> CORE_09
    CORE_06 --> CORE_09
    CORE_05 --> CORE_09
    BODY_02 --> CORE_09
    RMAP_5 --> CORE_15
    CORE_05 --> CORE_15
    CORE_08 --> CORE_15
    RMAP_5 --> WORLD_01
    FLY_01 --> WORLD_01
    REGION_02 --> WORLD_01
    RMAP_5 --> WORLD_02
    SPACE_02 --> WORLD_02
    REND_10 --> WORLD_02
    RMAP_5 --> CRAFT_05
    REGION_04 --> CRAFT_05
    CTRL_01 --> CRAFT_05
    CORE_09 --> CRAFT_05
    WORLD_01 --> CRAFT_05
    RMAP_5 --> WORLD_04
    WORLD_01 --> WORLD_04
    CRAFT_05 --> WORLD_04
    IMPACT_01 --> WORLD_04
    RMAP_5 --> FLY_02
    CORE_05 --> FLY_02
    IMPACT_01 --> FLY_02
    UI_02 --> FLY_02
    RMAP_5 --> CRAFT_08
    ASSY_02 --> CRAFT_08
    CRAFT_02 --> CRAFT_08
    CRAFT_03 --> CRAFT_08
    IMPACT_01 --> CRAFT_08
    RMAP_5 --> WORLD_05
    WORLD_04 --> WORLD_05
    WORLD_02 --> WORLD_05
    ASSY_02 --> WORLD_05
    WORLD_04 --> WORLD_06
    SPACE_04 --> WORLD_06
    REND_06 --> REND_15
    WORLD_04 --> REND_15
    RMAP_5 --> UI_04
    UI_03 --> UI_04
    CORE_15 --> UI_04
    FLY_02 --> UI_04
    RMAP_5 --> REND_09
    WORLD_05 --> REND_09
    REND_07 --> REND_09
    WORLD_05 --> DEMO_6
    FLY_02 --> DEMO_6
    UI_04 --> DEMO_6
    CRAFT_08 --> DEMO_6
    DEMO_4 --> DEMO_6
    DEMO_5 --> DEMO_6
    DEMO_4 --> RMAP_1
    DEMO_5 --> RMAP_1
    RMAP_1 --> ORB_01
    CORE_08 --> ORB_01
    UI_03 --> ORB_01
    RMAP_1 --> ORB_03
    REGION_04 --> ORB_03
    DEPLOY_02 --> ORB_03
    RMAP_1 --> ORB_04
    DEPLOY_02 --> ORB_04
    RMAP_1 --> SAT_01
    PERSIST_01 --> SAT_01
    ASSY_02 --> SAT_01
    RMAP_1 --> SYS_01
    RMAP_1 --> SYS_02
    SYS_01 --> SYS_02
    RMAP_1 --> SYS_03
    SYS_01 --> SYS_03
    RMAP_1 --> SYS_04
    SYS_01 --> SYS_04
    ORB_01 --> GATE_5
    ORB_03 --> GATE_5
    ORB_04 --> GATE_5
    SAT_01 --> GATE_5
    DEMO_4 --> RMAP_2
    RMAP_2 --> CRAFT_07
    CRAFT_03 --> CRAFT_07
    CRAFT_04 --> CRAFT_07
    RMAP_2 --> IND_01
    RMAP_2 --> IND_02
    IND_01 --> IND_02
    SYS_02 --> IND_02
    RMAP_2 --> IND_04
    CORE_08 --> IND_04
    CRAFT_04 --> IND_04
    RMAP_2 --> PLAT_04
    PLAT_02 --> PLAT_04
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
    DEPLOY_02 --> INT_06
    RMAP_2 --> API_01
    INT_01 --> API_01
    INT_02 --> API_01
    INT_03 --> API_01
    INT_04 --> API_01
    INT_05 --> API_01
    RMAP_2 --> PLAT_05
    PLAT_04 --> PLAT_05
    DEMO_6 --> GATE_6
    IND_02 --> GATE_6
    IND_04 --> GATE_6
    CRAFT_07 --> GATE_6
    INT_01 --> GATE_6
    INT_02 --> GATE_6
    INT_03 --> GATE_6
    INT_04 --> GATE_6
    INT_05 --> GATE_6
    INT_06 --> GATE_6
    SYS_02 --> GATE_6
    SYS_03 --> GATE_6
    SYS_04 --> GATE_6
    DEMO_6 --> RMAP_3
    RMAP_1 --> RMAP_3
    RMAP_2 --> RMAP_3
    RMAP_3 --> DATA_01
    RMAP_3 --> SOL_01
    DATA_01 --> SOL_01
    CORE_05 --> SOL_01
    RMAP_3 --> SOL_02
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
    GATE_7 --> RMAP_4
    RMAP_4 --> STAR_01
    RMAP_4 --> STAR_02
    STAR_01 --> STAR_02
    RMAP_4 --> STAR_03
    STAR_02 --> STAR_03
    STAR_03 --> GATE_8
    REND_06 --> REND_13
    DEPLOY_01 --> REND_13
    REGION_04 --> REND_13
    REND_10 --> REND_14

    class ORB_01,ORB_03,ORB_04,SAT_01,SYS_01,SYS_02,SYS_03,SYS_04,CRAFT_07,IND_01,IND_02,IND_04,PLAT_04,INT_01,INT_02,INT_03,INT_04,INT_05,INT_06,API_01,PLAT_05,DATA_01,SOL_01,SOL_02,SOL_03,SOL_04,SOL_05,SOL_06,STAR_01,STAR_02,STAR_03 coarse
    class CORE_01,PLAT_01,PLAT_02,CORE_02,SPACE_01,SPACE_02,VEH_01,VEH_02,REND_04,DEMO_1,PLAT_03,CORE_03,BODY_01,BODY_02,CORE_06,FLY_01,CTRL_01,CTRL_02,UI_02,REND_07,REND_10,REND_12,DEMO_2,REGION_01,VEH_03,VEH_04,REGION_02,REND_05,REGION_03,PERSIST_01,REGION_04,CORE_04,CORE_11,CORE_12,CORE_13,CORE_17,CORE_07,PLAT_06,PLAT_07,UI_05,ASSY_01,CORE_14,CORE_08,RMAP_5,BODY_03,WORLD_01 done
    class REGION_05,CORE_18,DEPLOY_01 inprogress
    class REND_06,ASSY_02 blocked
    class UI_06 planning
```

## Nodes

Columns: **Type** and **Coarse** as above; **Depends on** lists every direct dependency; **Level** is the recommended verification level; **Tiers** the recommended capability per role; **Done when** is the exit criterion (a task spec may tighten it); **Artifacts** links the task spec, ExecPlan, decision record or report.

### Phase 0: Foundation

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| CORE-01 | Headless restricted two-body propagator | impl | no | — | done | V2 | advanced / advanced / advanced | Task 001 accepted, including the independent acceptance suite. | [task](tasks/001-orbital-simulator.md), [ExecPlan](exec-plans/completed/001-orbital-simulator.md), [engine docs](orbit-engine.md), [decision](decisions/CORE-01-orbital-propagation-method.md) |
| PLAT-01 | Revalidate the platform target (Minecraft 1.21.1 / NeoForge, toolchain, current releases of representative tech mods) | research | no | — | done | review | standard / standard / — | Decision record confirms or changes the target with evidence (its task spec tightens this). | [task](tasks/PLAT-01-platform-target.md), [ExecPlan](exec-plans/completed/PLAT-01-platform-target.md) |
| PLAT-02 | Mod skeleton and build boundaries: Gradle multi-project with `core` and one NeoForge mod project; the build stops `core` from seeing game classes | impl | no | PLAT-01 | done | V0 | standard / standard / — | The mod starts in a development client and a dedicated server; one GameTest runs headlessly from Gradle; a build check fails if `core` imports game classes. | [task](tasks/PLAT-02-mod-skeleton.md), [ExecPlan](exec-plans/completed/PLAT-02-mod-skeleton.md) |
| CORE-02 | Coordinate, time and identity conventions | design | no | — | done | review | advanced / advanced / — | Short decision record naming the frames (astronomical inertial, body-fixed, local-region, ship-local, native Minecraft), units, the authoritative astronomical clock and stable object identities, and marking which parts are hypotheses for REGION-01 and REGION-02 to test. Builds on CORE-01's approved contract; does not change it. | [task](tasks/CORE-02-coordinate-time-identity.md), [ExecPlan](exec-plans/completed/CORE-02-coordinate-time-identity.md) |

### Phase 1: Basic playable space

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| SPACE-01 | Space dimension: one shared void dimension without terrain, weather or vanilla sky; debug command to move players there | impl | no | PLAT-02 | done | V0 | small / standard / — | Players enter and leave the dimension by command; no chunks are generated beyond those players occupy; it survives restart. | [task](tasks/SPACE-01-initial-space-dimension.md), [ExecPlan](exec-plans/completed/SPACE-01-initial-space-dimension.md) |
| SPACE-02 | Weightlessness for everything but players: nothing in `spacemod:space` falls, and weightless things keep their velocity | impl | no | SPACE-01 | done | V0 | standard / standard / — | Nothing in `spacemod:space` falls: items, experience orbs, mobs, projectiles, TNT, vehicles and other mods' ordinary entities have no gravity, and sand, gravel and anvils stay where placed. With nothing acting on them, weightless things keep their velocity (no air drag), and a mob with nothing to push against cannot walk or steer. This includes items from a player's death, and still holds after a save and reload. An item thrown towards another player nearby reaches them and can be picked up. Everything outside `spacemod:space` behaves as normal. Players' own movement is unchanged in this node. GameTests cover these, plus a check by the requester with two players. | [task](tasks/SPACE-02-weightlessness.md), [ExecPlan](exec-plans/completed/SPACE-02-weightlessness.md) |
| SPACE-04 | Unsuited movement: a player in `spacemod:space` who is not flying keeps their velocity and can change it only through contact with the world or something acting on them | impl | no | SPACE-02 | not-started | V0 | advanced / advanced / — | Survival and adventure players, suit or no suit, keep their velocity with no air drag, and cannot walk, steer or stop in mid-air; this is the same in enclosed spaces (any air drag is left to SYS-04). Knockback, explosions, pistons and fluids change their motion; throwing an item gives no recoil. Touching a block does not attach them. Within reach of a block or craft they can grab it, which holds them and lets them move hand over hand, or push off, which launches them where they look; hitting a surface stops only the motion into it. A player leaving a seat has the craft's velocity. Velocity survives a save and reload. Creative flight, spectator mode and movement outside `spacemod:space` are unaffected. A stranded player is rescued with the existing operator command `/spacemod space leave`; no new command (until SYS-04, survival players are assumed to have operator permission). GameTests, plus a check by the requester with two players. |  |
| SPACE-03 | Spacesuit movement: a suit lets a player in space control their motion with thrusters, a stop control and a tether | impl | no | SPACE-04 | not-started | V0 | advanced / standard / — | A suited player moves as SPACE-04 describes and can also control their motion: thrusters accelerate gently and use limited fuel that can be refilled; a hold control stops the player relative to a nearby craft or structure, using fuel; a tether clips to a craft and lets the player pull back without fuel; fuel and tether survive a save and reload; the requester checks it with two players. |  |
| SPACE-05 | Recovering a death in space: a player who dies in `spacemod:space`, for example stranded without propellant, has a realistic way to get their items back | impl | no | SPACE-03, SPACE-06, PERSIST-01 | not-started | V1 | advanced / standard / advanced | The dead player's items, the suit included, stay together with the body, which drifts with the velocity they had and does not despawn; they survive unloading, save and reload without loss or duplication; the player can find out where the body is; it can be reached with the suit or a craft and the items taken back. Behaviour outside `spacemod:space` is unchanged. |  |
| SPACE-06 | Source velocity: things thrown, shot or released in space start with the velocity of what they come from | impl | no | SPACE-02, REGION-04 | not-started | V0 | advanced / standard / — | In `spacemod:space`, a thing that a source throws, shoots or releases starts with the source's velocity plus the velocity it is given today (the throw, the shot or SPACE-02's slow drift), within 1 cm/s in each component. **Source velocity**, as measured where the thing appears: for anyone seated in a craft, the velocity of the craft at their seat, spin and thrust included; for any other player, their own movement as the server knows it (zero when still); for a mob or other entity, its own, or its vehicle's; for a block, none (a structure is at rest in its region). **Covered:** items thrown or dragged out; death drops; mob loot and experience; the drops of broken blocks and of containers, chest boats and chest minecarts included; what players and mobs launch (bows, crossbows, tridents, snowballs, eggs, ender pearls, potions, experience bottles, wind charges, fishing bobbers, firework rockets, llama spit, mobs' fireballs), with the vertical part kept even where the source counts as on the ground. Dispensers and droppers are blocks and do not change. It holds in a region, in the parking area and on a structure, and also in the tick of a transfer and the ticks after it. Another mod's thing launched through Minecraft's standard shooting, throwing or drop methods needs no code. **Not covered:** things made by command, spawn egg or placing by hand; things made from blocks (primed TNT, falling blocks); offspring, split slimes and conversions; other mods' own spawning code; recoil; the steering of things that home (shulker bullets, eyes of ender, a returning trident). Entity types on SPACE-02's leave-alone list, and everything outside space, behave as before. The task spec supersedes what SPACE-02 R6 and R7 say about these speeds, and states what a client sees beyond Minecraft's limit on the velocity it is sent (3.9 blocks/tick, 78 m/s, per component). Arrow hit damage is measured from the arrow's speed relative to what it hits, not from its speed in the region (the requester's decision), so two players moving together hit each other as if at rest. GameTests for each kind of source, plus a check by the requester with two players: a throw and a shot from a moving craft. |  |
| VEH-01 | Prototype: a full-size placeholder vehicle built from blocks, moved by debug command, with several seated players, first-person view through its windows and an exterior camera for a seated player; study Create contraptions and one aircraft mod first | research | no | PLAT-02 | done | review | advanced / advanced / — | Report in `docs/decisions/` answering: can players ride, look out and switch camera smoothly in multiplayer; what representation the flight configuration should use; what it costs (measured). Prototype code may seed VEH-02. | [task](tasks/VEH-01-vehicle-prototype.md), [ExecPlan](exec-plans/completed/VEH-01-vehicle-prototype.md) |
| VEH-02 | Placeholder spacecraft: a fixed-design, full-size craft spawned by command, with pilot and passenger seats, cockpit view, exterior camera and debug movement, synchronized by the server | impl | no | VEH-01, SPACE-01 | done | V0 | standard / standard / — | Two players in two craft see each other through their windows in the space dimension; leaving and re-entering seats works; game tests cover spawning and seating. | [task](tasks/VEH-02-placeholder-spacecraft.md), [ExecPlan](exec-plans/completed/VEH-02-placeholder-spacecraft.md) |
| REND-04 | Basic celestial rendering in the space dimension: Sun, Earth, Moon and star background drawn from astronomical positions relative to the viewer | impl | no | SPACE-01, CORE-02 | done | V0 | standard / standard / — | Bodies appear at the correct direction and angular size for given positions (fixed positions until FLY-01 supplies real ones), without precision artifacts at astronomical distances. | [task](tasks/REND-04-initial-celestial-rendering.md), [ExecPlan](exec-plans/completed/REND-04-initial-celestial-rendering.md) |
| DEMO-1 | Demonstration: basic playable space | gate | no | VEH-02, REND-04 | done | — | — | Two players, each seated in a placeholder craft in the space dimension, see each other's craft through the cockpit windows, switch to the exterior camera and see Earth, Moon and Sun. | Passed on the requester's attestation (2026-12-15), from their successful manual testing during VEH-02 acceptance (accepted [e4af673](exec-plans/completed/VEH-02-placeholder-spacecraft.md): two-client craft, seating, cockpit and exterior camera checks) and their earlier manual testing of REND-04 (accepted e7aa826: [sky checks](tasks/REND-04-initial-celestial-rendering.md)); no separate combined run was required. No recordings or per-check results are stored in the repository. Known limitations: seated-reconnect drift after a server restart (see PERSIST-01); while seated in a turned craft, the vanilla crosshair target points the wrong way (seat clicks unaffected); a craft whose chunk unloads while moving reloads stopped; no Sun glow and aliased body edges. |

### Phase 2: Orbital gameplay

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| PLAT-03 | Core in the mod: the mod embeds `core`; one authoritative astronomical clock advanced from the server tick and saved with the world | impl | no | PLAT-02, CORE-01 | done | V0 | small / standard / — | The clock advances with server ticks, is independent of the day/night cycle, and survives save and restart (game test). | [task](tasks/PLAT-03-astronomical-clock.md), [ExecPlan](exec-plans/completed/PLAT-03-astronomical-clock.md) |
| CORE-03 | Frames and time library: position and velocity transforms between astronomical inertial, body-centred, moving local-region and ship-local frames; clock and epoch conversions | impl | no | CORE-02 | done | V1 | advanced / standard / advanced | Transforms verified against independent values, including moving and rotating frames and round trips at astronomical distances. | [task](tasks/CORE-03-frames-and-time.md), [ExecPlan](exec-plans/completed/CORE-03-frames-and-time.md) |
| BODY-01 | Gameplay body catalog: Sun, Earth and Moon with documented constants (gravitational parameter, radius, atmosphere limit) and simple on-rails motion, with provenance | impl | no | CORE-01, CORE-02 | done | V0 | small / standard / — | Constants cite their sources; the Moon follows a Keplerian orbit about Earth and Earth about the Sun; tests check positions against the stated model. | [task](tasks/BODY-01-body-catalog.md), [ExecPlan](exec-plans/completed/BODY-01-body-catalog.md) |
| BODY-02 | Celestial body rotation: data-driven spin axis, constant rate and initial orientation per body, evaluated in CORE-02 §4's body-fixed frames through CORE-03 as a pure function of the authoritative astronomical clock (no rotation state saved, synchronized or advanced per tick); Earth turns about its tilted axis and the Moon at its mean orbital rate; celestial rendering asks for a body's orientation at a given universe time and draws the surface maps in it, without knowing the rotational model (no rate or angle formula in the renderer). Orbital propagation and Minecraft terrain are unchanged. Not required by DEMO-2 | impl | no | BODY-01, CORE-03, FLY-01 | done | V0 | standard / standard / — | Catalog values cite their sources; tests check Earth's axis, direction and period, and that the Moon completes one turn per orbit with its near side towards Earth apart from the optical libration a constant rate implies (intended, not corrected); rendering tests pass with a supplied orientation that no constant-rate spin produces; orientation depends only on universe time (same after save and restart, on server and client, and whether an instant is reached in small steps or one large jump as under warp); game test plus requester review of the rendered Earth and Moon. | [task](tasks/BODY-02-celestial-body-rotation.md), [ExecPlan](exec-plans/completed/BODY-02-celestial-body-rotation.md) |
| CORE-06 | Powered flight: finite burns with thrust, mass flow and propellant limits; the same model serves actual flight and prediction | impl | no | CORE-01, CORE-02 | done | V1 | advanced / advanced / advanced | Burns agree with the rocket equation and analytic cases within stated tolerances; flight and prediction give the same result for the same inputs. | [task](tasks/CORE-06-initial-powered-flight.md), [ExecPlan](exec-plans/completed/CORE-06-initial-powered-flight.md) |
| FLY-01 | Craft in orbit: persistent craft identity with an astronomical state propagated by the core while coasting; the craft's flight region moves with it; the sky is drawn from the craft's astronomical position | impl | no | PLAT-03, CORE-03, BODY-01, VEH-02, REND-04 | done | V0 | advanced / standard / — | A debug command places a craft in a given orbit; occupants see Earth move consistently with the orbit; targeted tests check the state handed between core and game. | [task](tasks/FLY-01-craft-in-orbit.md), [ExecPlan](exec-plans/completed/FLY-01-craft-in-orbit.md) |
| CTRL-01 | Basic flight controls: throttle, engine on/off and simplified attitude control (commanded rotation, no rigid-body dynamics) from the pilot seat, with fixed placeholder mass, thrust and fuel | impl | no | FLY-01, CORE-06 | done | V0 | standard / standard / — | Burns from the pilot seat change the orbit through CORE-06; fuel runs out; passengers stay seated and see the same motion. | [task](tasks/CTRL-01-basic-flight-controls.md), [ExecPlan](exec-plans/completed/CTRL-01-basic-flight-controls.md) |
| CTRL-02 | Creative fuel commands: operators set a craft's fuel and switch infinite fuel on or off, as `/spacemod craft set <craft> fuel <kg>`, `fuel full` and `infinite-fuel on` or `off` | impl | no | CTRL-01, UI-02 | done | V0 | small / standard / — | Same craft selection, permission level and refusal messages as the other craft commands; amounts outside the tank's 0 to capacity are refused. With infinite fuel on, burns still go through CORE-06 but the tank is not drained, so mass and acceleration stay constant; switching it on with an empty tank fills it; switching it off leaves the current amount, which then drains normally. Both settings work with the engine on or off, change no orbit by themselves, survive save and reload, and reach every client; the instruments show that fuel is infinite. Existing saves load with it off. GameTests cover setting, refusal, a long burn that does not drain, switching off, and reload. Thrust, exhaust velocity and dry mass are not settable here: CRAFT-02 and CRAFT-03 derive them from the build. | [task](tasks/CTRL-02-creative-fuel-commands.md), [ExecPlan](exec-plans/completed/CTRL-02-creative-fuel-commands.md) |
| UI-02 | Minimal navigation instruments: altitude, speed, apoapsis, periapsis, period, fuel and astronomical position, kept separate from Minecraft coordinates | impl | no | FLY-01 | done | V0 | small / standard / — | The HUD values agree with the core's orbit for the piloted craft (game test plus review). | [task](tasks/UI-02-navigation-instruments.md), [ExecPlan](exec-plans/completed/UI-02-navigation-instruments.md) |
| REND-07 | Engine exhaust and directional thruster effects for the placeholder craft, client-side and driven by the synchronized propulsion and attitude state; reads that state and changes nothing in physics, persistence or collision. Not required by DEMO-2 or DEMO-3 | impl | no | CTRL-01 | done | V0 | small / standard / — | Main-engine exhaust appears only while the engine is actually producing thrust (none when off or out of fuel) and follows the craft's attitude; thruster effects match the direction of commanded rotation; a passenger and an outside observer see the same; a dedicated server loads no client rendering classes. Development tests for the state-to-effect mapping plus requester review in game. | [task](tasks/REND-07-initial-engine-exhaust.md), [ExecPlan](exec-plans/completed/REND-07-initial-engine-exhaust.md) |
| REND-10 | Physically realistic celestial lighting and atmospheric rendering, client-side, on top of REND-04's sky and BODY-02's orientations: Earth lit from the actual Sun direction (terminator, surface response such as ocean glint); atmospheric scattering (limb glow, reddening near the terminator); a cloud layer on Earth, lit and turning with it, from appropriately licensed or original assets with provenance; exposure that handles sunlit bodies, stars and darkness in one view; solar glare. Bodies keep their physical angular sizes (glare and bloom do not enlarge the drawn discs) and night sides stay naturally dark, with no artificial ambient fill. Rendering only: orbits, body orientation, persistence and Minecraft terrain are unchanged; drag stays in CORE-09 and entry effects in REND-09. Not required by DEMO-2 | impl | no | BODY-02 | done | V0 | advanced / advanced / — | Development tests for lighting geometry (terminator and phase follow the Sun direction), unchanged angular sizes at stated distances and an unlit night side receiving no fill light; a dedicated server loads no client rendering classes; frame cost measured. Requester visual review in game from low orbit and from far away, covering day side, terminator, night side, clouds, Sun in and out of view and the Sun occulted by Earth. | [task](tasks/REND-10-realistic-celestial-lighting.md), [ExecPlan](exec-plans/completed/REND-10-realistic-celestial-lighting.md) |
| REND-11 | Spacecraft audio for the placeholder craft, client-side and driven by the synchronized propulsion and attitude state: main engine, thrusters and cabin ambience. Physically realistic: vacuum carries no sound, so only people on the craft hear it, through the structure. Reads that state and changes nothing in physics, persistence or collision. Entry and landing sounds are out of scope. Original or appropriately licensed assets with provenance. Not required by any demonstration | impl | no | CTRL-01 | not-started | V0 | small / standard / — | Engine sound plays only while the engine is actually producing thrust (none when off or out of fuel); thruster sounds follow commanded rotation; pilot and passengers hear it, an outside observer in vacuum does not; no sound continues after leaving the craft or disconnecting; a dedicated server loads no client classes. Development tests for the state-to-sound mapping plus requester review in game. |  |
| REND-12 | Fix two drawing faults of the main engine bell: a white ring where the cone meets its flat end, and hull flashing through the throat from far away | impl | no | REND-07 | done | V0 | small / standard / — | At close range and at an angle, looking into and around the engine shows no hull through it; from 150 m or farther, with zoom, the engine does not flash. Requester check by eye, plus a development test that covers the throat disc meeting the lining. Both are in `mod/.../craft/effects/NozzleGeometry.java`. Ring: `bellLining()` gives the throat disc radius 0.95 × `BELL_THROAT_RADIUS` (about 0.40 m) but places it 0.03 m down the bell, where the lining's radius is about 0.44 m; widening to about 0.45 m should close it (checked against the code, not tried in game). Flashing: the disc is 3 cm from the hull's rear face, which the depth buffer cannot separate from about 150 m; REND-05's prototype works round it with a depth offset. Evidence: [REND-05 report](decisions/REND-05-distant-craft-rendering.md). | [task](tasks/REND-12-main-engine-bell-drawing.md), [ExecPlan](exec-plans/completed/REND-12-fix-engine-drawing-faults.md) |
| REND-14 | Sharper Earth and Moon surface maps, with detail that holds up from low orbit and during the climb and descent, replacing today's 2048 × 1024 maps (about 20 km per pixel on Earth, 5 km on the Moon) | impl | no | REND-10 | not-started | V0 | standard / standard / — | From low orbit, Earth and Moon surfaces show clearly finer detail than today's, with no visible seams or coarse blocks (requester check by eye, day side and terminator), and the same during the climb and descent, from about 8 to 100 km, where coarse pixels show most ([WORLD-01 report](decisions/WORLD-01-surface-to-space.md)); body sizes and orientations are unchanged and the ocean glint still follows the coastlines; new sources have recorded licence and provenance; frame cost, graphics memory and mod download size are measured; a dedicated server loads no client rendering classes. |  |
| DEMO-2 | Demonstration: orbital gameplay | gate | no | CTRL-01, UI-02 | done | — | — | A pilot with a passenger raises and lowers a placeholder craft's orbit with burns; the instruments, the view of Earth and the core agree; running out of fuel strands the craft on its current orbit. | Passed on the requester's attestation (2026-12-17) that the demonstration was checked as part of CTRL-01 (accepted [4b42a35](exec-plans/completed/CTRL-01-basic-flight-controls.md)), with UI-02's instruments already done; no separate run was required. No recordings or per-check results are stored in the repository. |

### Phase 3: Independent spacecraft encounters

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| REGION-01 | Prototype: two placeholder craft on predetermined, nearly identical orbits share one region of the space dimension whose origin follows their common motion | research | no | VEH-01, SPACE-01, CORE-02 | done | review | frontier / advanced / — | Report: local positions equal relative astronomical positions within a stated tolerance; recentring is invisible to players; players see each other move correctly; limits found (region size, speed, precision). | [task](tasks/REGION-01-initial-similar-orbit-system.md), [ExecPlan](exec-plans/completed/REGION-01-initial-similar-orbit-system.md) |
| VEH-03 | Fix craft culling: `CraftEntity.getBoundingBoxForCulling` uses only the current tick's pose while frames are drawn between the previous and current ones, so a craft moving many blocks in a tick is culled around its own rider and flickers in first person | impl | no | VEH-02, REGION-01 | done | V0 | small / standard / — | The culling box covers both the previous and current tick's positions; a GameTest checks it for a craft moved several blocks in one tick; a seated player sees no first-person flicker at high speed. Evidence: [REGION-01 report](decisions/REGION-01-shared-moving-region.md) §7, defect 1; the fix and the GameTest `cullingBoxCoversBothEndsOfATick` to carry over are in `prototypes/REGION-01/`. | [task](tasks/VEH-03-fix-craft-culling.md), [ExecPlan](exec-plans/completed/VEH-03-fix-craft-culling.md) |
| VEH-04 | Fix craft rider culling: at high speed a seated player's model flickers in the third-person front view (not from the sides; the hull and first person are fine). Likely cause, from reading the code and not verified: the game culls the rider by their current-tick position but draws them between the previous and current positions (VEH-03's defect on the rider) | impl | no | VEH-03 | done | V0 | small / standard / — | The cause is confirmed before the fix; a seated player's model does not flicker in the third-person front or back view at high speed (checked by hand); a development test covers whatever culling logic changes. Evidence: [VEH-03 ExecPlan](exec-plans/completed/VEH-03-fix-craft-culling.md), "Surprises and discoveries" (seen at 300 m/s with `craft move <id> 0 0 300` and `MAX_SPEED` raised locally). | [task](tasks/VEH-04-fix-craft-rider-culling.md), [ExecPlan](exec-plans/completed/VEH-04-fix-craft-rider-culling.md) |
| REGION-02 | Prototype: separately allocated regions converge and merge, and split again, with hysteresis; several craft approach at once; a transfer interrupted by a restart recovers | research | no | REGION-01 | done | review | frontier / advanced / — | Report with the transfer procedure that preserved identity, position, velocity and occupants, and the cases that failed. | [task](tasks/REGION-02-region-convergence.md), [ExecPlan](exec-plans/completed/REGION-02-region-convergence.md) |
| REND-05 | Prototype: render a craft that is outside the viewer's interaction region from its authoritative state, including a fast flyby, and hand over to the interactive representation | research | no | VEH-01, CORE-02 | done | review | advanced / advanced / — | Report: a passing craft is visible at its correct relative position; the hand-over never shows two copies or none. | [task](tasks/REND-05-distant-spacecraft-rendering.md), [ExecPlan](exec-plans/completed/REND-05-distant-spacecraft-rendering.md) |
| REGION-03 | Local-region architecture decision from the prototypes: allocation, interaction criteria (separation, size, projected motion, acceleration, capacity), merge and split, identity rules, and which collision path owns which event | design | no | REGION-02, REND-05 | done | review | frontier / advanced / — | Decision record with evidence and rejected alternatives; architecture.md §5 hypotheses confirmed or replaced. The reference origin can be any supported trajectory evaluated at a common instant; translating-region mapping uses its position and velocity. Rotating frames and non-inertial effects are not required unless the prototypes show they are needed. Distance thresholds are stated as a rule in terms of the server's view distance, not as constants measured at its default ([DR-003](decisions/DR-003-engineering-audit.md), finding 9). | [task](tasks/REGION-03-local-regions.md), [ExecPlan](exec-plans/completed/REGION-03-local-regions.md) |
| PERSIST-01 | Persistent universe state: craft and satellite records (identity, astronomical state and epoch, representation, occupants) saved independently of Minecraft entities; unloaded craft keep propagating; disconnection and reconnection | impl | no | FLY-01 | done | V1 | advanced / standard / advanced | Restart, unload and disconnection preserve time, identities, states and player association without duplicates or losses; a disconnected player's craft keeps moving and can be hit. The saved trajectory record carries a format version, its trajectory model and "accuracy lost", which survives every re-anchoring ([CORE-04](decisions/CORE-04-trajectory-events-prediction.md) §3); an unreadable clock never silently restarts at zero in a world that has craft ([DR-003](decisions/DR-003-engineering-audit.md), findings 4 and 5). Known issue from VEH-02 acceptance, to resolve here: a player seated in a craft when the server stops drifts a little on reconnecting after the restart (suspected, unverified: they are saved while still seated, so the velocity reset on unseating never runs). Before acceptance, the node's CR-1 (PLAT-06 findings 1 and 3) is written into the approved spec and met: a reload keeps CTRL-02's infinite-fuel flag, and saved times outside the ranges CR-1 states can neither crash nor stall the server. | [task](tasks/PERSIST-01-persistent-universe-state.md), [ExecPlan](exec-plans/completed/PERSIST-01-persistent-universe-state.md) |
| REGION-04 | Local-region manager: allocate, recentre, reassign and reclaim flight regions; move craft and occupants between regions | impl | no | REGION-03, FLY-01, PERSIST-01 | done | V1 | advanced / advanced / advanced | Transfers preserve identity, position, velocity and occupants; restarts during a transfer recover; regions are reclaimed when empty. For later landings ([RMAP-5 record](decisions/RMAP-5-planetary-missions.md) §8): the saved record says where a craft is as a dimension and position, or in space; the transfer procedure takes the destination dimension as an input; the time between recentrings is adjustable. | [task](tasks/REGION-04-local-region-manager.md), [ExecPlan](exec-plans/completed/REGION-04-local-region-manager.md) |
| REGION-05 | One time for a floating player's position: their client and the server read it as their state at the same instant, so that a change of the region origin's velocity does not move them on either side or make their surroundings step | impl | no | REGION-04 | in-progress | V1 | advanced / advanced / advanced | Through a merge, a split and a recentring, at origin velocity changes up to what the spec states and with realistic delay, a floating player keeping pace stays within REGION-04 R5's limits both on their own screen and as the server reads them, and a craft beside them does not step against them beyond REND-06 R2's tolerance. Today the client takes the position to stand for its display time and the server for its own later time, and a transfer's shift is worked out at the server's (`region/Transfer`); the step is the velocity change times the difference (0.40 m at 2.67 m/s in a one-dimensional model, not measured in a client: `prototypes/REND-06/viewer-frame/` and the proposal in REND-06's ExecPlan, both on `node/REND-06-distant-fast-craft-rendering`). **Mechanism not decided.** The proposal there (the client adds the time difference to the server's shift, and the server reads the player's state as of the earlier time) has been modelled only on the client's side. The plan prototypes it, or a better one, with a real client and delay before relying on it, and settles how the server learns each client's time, what other players with a different delay see, and what happens to things that move with the player and in a region with a structure. If the limits cannot be met for all of these at once, it reports that to the requester and does not narrow them itself. REGION-04 statements about a floating player's state that depend on the time it is read at are superseded by name, and the node's verifier updates REGION-04's suite. Whether the same change removes REGION-04 CR-1 (b), late server ticks, is reported. | [task](tasks/REGION-05-floating-player-positions.md), [ExecPlan](exec-plans/active/REGION-05-floating-player-positions.md) |
| REGION-06 | Places within a region stay precise far from a body: craft at rest, alone or side by side, do not shake | impl | no | REGION-04 | not-started | V1 | advanced / advanced / advanced | The task spec states a limit on how far a craft in a region moves between ticks beyond its true motion relative to the region and to the craft beside it, for one craft and for craft side by side, and the distances from the central body over which it holds; an independent suite measures it. Today a lone craft, which should be at rest in its region, moves 0.36 mm a tick at 1.5×10¹¹ m from the Sun, 8 mm at 3×10¹² m and 32 mm at 1.2×10¹³ m, because the craft's state and the region's origin are rounded differently; REGION-04 R3 allows this, since it measures against the same rounded position. Evidence: `sessions/CORE-18/` on `node/CORE-18-repair-persist-suite`. The method is the planner's choice. |  |
| REND-06 | Distant and fast craft rendering from authoritative state, handing over to the interactive representation | impl | no | REGION-03, REGION-04, REGION-05, FLY-01, REND-12 | blocked: waiting for REGION-05; resumes at in-progress | V0 | standard / standard / — | As REND-05's report, in the product; no duplicate or missing craft at hand-over (game test). | [task](tasks/REND-06-distant-fast-craft-rendering.md), [ExecPlan](exec-plans/active/REND-06-distant-fast-craft-rendering.md) |
| CORE-04 | Trajectory prediction and event architecture: one predictor for navigation, planning, autopilot, warp, collisions, rendezvous and region preparation; event types; detection over intervals; when a craft counts as predictable | design | no | CORE-02 | done | review | frontier / advanced / — | Design defines a trajectory-oriented contract based on state at an instant and validity/predictability, not Keplerian elements; explains the current analytical coast and powered-flight paths as providers, event types and detection over intervals, and the predictability rules time warp relies on. It leaves a path for later non-Keplerian providers without requiring their implementation or a heavyweight framework now. | [task](tasks/CORE-04-trajectory-events-prediction.md), [ExecPlan](exec-plans/completed/CORE-04-trajectory-events-prediction.md) |
| CORE-11 | Exact-time propagation: one `core` function that propagates by an integer number of microseconds without losing the remainder, and one `core` implementation of the 30-day hop coast; `BodyCatalog`, `FlightPath` and the mod's `CoastingOrbit` use them | impl | no | CORE-01, CORE-02, CORE-03, CORE-06, BODY-01, FLY-01 | done | V1 | advanced / standard / advanced | Over three neighbouring microseconds the second difference of position, and the excess over CORE-07's B2, stay below a stated constant well under `2^12 ε × distance` in **every** case: low, eccentric, near-parabolic, hyperbolic, lunar and heliocentric coasts up to a full hop; Earth and Moon from the epoch to the limits of universe time that the spec states; coasts after a burn; burns with fixed and turning thrust; the tank running dry part-way; relative distances between objects about different bodies; dense scans across hop, half-period and periapsis-restart switches; falls and returns toward a body from far out. The claim covers instants at least half the central body's mean radius from its centre. The constant and its worst case are reported for CORE-07. Saved anchors are not rewritten, and whole-hop states are bit-identical to before except where a hop ends at less than 0.3 of its starting distance; CORE-06 R5's equalities hold; CORE-01's contract is unchanged and still met, and `KeplerPropagator` changes only results of spans that end at less than 0.3 of their starting distance; the hop rule exists once. The spec quotes and supersedes the statements listed in [DR-002](decisions/DR-002-exact-time-propagation.md); all other core and mod tests pass. If any case fails, stop and report: CORE-07 must not rely on a partial fix. | [task](tasks/CORE-11-exact-time-propagation.md), [ExecPlan](exec-plans/completed/CORE-11-exact-time-propagation.md) |
| CORE-12 | Repair the failing acceptance suites on `main`: CORE-06's coasting assertions, superseded by CORE-11, and CORE-01's performance test | impl | no | CORE-01, CORE-06, CORE-11 | done | V1 | standard / small / standard | `./gradlew build` and `./gradlew :acceptance:performanceTest` pass. **CORE-06:** `CoastTest.assertIsCore01` and `MultiIntervalTest.checkInterval` compare coasts with μ > 0 against `ExactPropagation`, bit for bit; no test is skipped, deleted, excluded or otherwise loosened. **CORE-01:** the cause of the `PerformanceMeasurementTest` failure is confirmed before the test is changed. CORE-01's [R003](verification/CORE-01/R003.md) and [R004](verification/CORE-01/R004.md) attribute it to the suite applying the envelope workload's 2.5 µs ceiling to the reference mix, although its [freeze record](verification/CORE-01/suite.md) gives this measurement no pass limit. If so, the measurement still runs and is reported without that limit, and the contract's ceiling and its manual JMH check are unchanged; if the cause is anything else, stop and report it. Any other failure is investigated and reported, not excepted. The node's verifier makes both changes (implementation agents cannot read or edit `acceptance/`): it freezes the suite as `acceptance/CORE-06/v2`, and `acceptance/CORE-01/v3`, with updated manifests, and tags the same commit `acceptance/CORE-12/v1` for the acceptance checks. Its freeze record, `docs/verification/CORE-12/suite.md`, says what changed and why (`accept` refuses changes under other nodes' `docs/verification/` folders). The implementer changes no code; its candidate is an empty commit. Evidence: CORE-11 [R001](verification/CORE-11/R001.md) to [R003](verification/CORE-11/R003.md) and [freeze record](verification/CORE-11/suite.md) (37 failures, all superseded assertions). | [task](tasks/CORE-12-repair-failing-acceptance.md), [ExecPlan](exec-plans/completed/CORE-12-repair-failing-acceptance.md) |
| CORE-13 | Fix the propagator defects from the PLAT-06 audit (findings 2, 4 and 5): near-radial spans wrongly reported as successes, accuracy targets missed in one corner of the supported range, and solver thresholds no accuracy test guards | impl | no | CORE-01, CORE-11, CORE-12 | done | V1 | advanced / advanced / advanced | **Finding 2:** every span that meets the near-radial rule fails with `UNSUPPORTED_MIN_DISTANCE` for any configured fraction in `[1e-6, 1)`, including near 1 (today `NearRadialClassifier` refuses to bracket an anomaly once `αΔ² ≥ 9.8`, just short of π², and the undecided result is treated as outside). **Finding 4:** the accuracy targets are met across the whole supported range, including very large μ with a very small starting distance (some near-radial hyperbolas there reach 1.7 times the limit). Fix the precision rather than loosen the limit; if that proves infeasible, the planner reports the evidence and proposes a change request. **Finding 5:** reference cases fail if the anomaly-form switch, restart trigger or refinement stop lose accuracy, and `restartCancellation` is final. CORE-11 R4 requires bit-identical results, so these fixes need a change request against it. | [task](tasks/CORE-13-propagator-audit-fixes.md), [ExecPlan](exec-plans/completed/CORE-13-propagator-audit-fixes.md) |
| CORE-17 | Repair the server suites left stale by REGION-04: PERSIST-01's suite and CORE-14's server cases | impl | no | CORE-14, REGION-04 | done | V1 | standard / small / standard | `persist01Test` and `core14ServerTest` pass on `main` by their documented commands. Only assertions that depend on statements REGION-04 supersedes change (universe `Format` 2, `region` in records, where a craft is); nothing is skipped, deleted or otherwise loosened, and executed case counts are unchanged. The cases not run because a class setup failed are run; any failure with another cause is reported, not excepted. As in CORE-12, the node's verifier updates the suites and the implementer changes no code. Evidence: BODY-03 verification report R002 on `verify/BODY-03`. | [task](tasks/CORE-17-repair-server-suites.md), [ExecPlan](exec-plans/completed/CORE-17-repair-server-suites.md) |
| CORE-18 | Repair the case of PERSIST-01's suite that fails on `main`: `p01.AccuracyTest.anUnguaranteedBurnSetsItAndItStays`, a craft 3×10¹² m from the Sun whose loaded entity is not found within 1 mm of the position `spacemod craft record` gives | impl | no | PERSIST-01, REGION-04 | in-progress | V1 | advanced / advanced / advanced | **First, the cause, with evidence, before anything changes:** either the product exceeds REGION-04 R3 (within 1 mm at a clock value no more than one tick old), or the case asks for more than R3 and PERSIST-01 do. **If the suite is wrong:** only what this case needs changes, so that it asserts what REGION-04 and PERSIST-01 require; nothing is skipped, deleted or otherwise loosened, and `persist01Test` stays at 240 cases. **If the product is wrong:** it is fixed under `mod` with a regression test, and the node's report and candidate say so plainly, because CORE-08 then needs a new candidate. **Either way:** on `main`, the whole step `persist01Test` passes five runs in a row and the class `p01.AccuracyTest` five runs in a row; the case passing alone is no evidence, since it passed alone 3 of 3 while failing in the class and the step. As in CORE-17 ([task](tasks/CORE-17-repair-server-suites.md), "Who does what"), the node's verifier makes any suite change; the implementer never reads or edits `acceptance/`. Evidence: CORE-08 verification report R007 on `verify/CORE-08`, "The failed step" (failure `not within 20 ticks: craft <id> in its region`; observed distances 1.2 to 7.8 mm). | [task](tasks/CORE-18-repair-persist-suite.md), [ExecPlan](exec-plans/active/CORE-18-repair-persist-suite.md) |
| CORE-07 | Event detection: apoapsis and periapsis, closest approach, atmosphere and surface entry, and swept-bound impact candidates; and a shared per-world event schedule in `core` that keeps predicted events for all objects and pairs over a lookahead horizon | impl | no | CORE-04, CORE-03, CORE-01, CORE-11 | done | V1 | advanced / advanced / advanced | Event searches operate on supported state-at-time trajectories and interval bounds, not on a universal assumption of Keplerian elements; model-specific event definitions may be used where needed. Events are located within stated tolerances; no event is skipped however large the step, within the smooth range the spec states (at least half a body's radius from its centre, and accuracy guaranteed); reference cases from independent calculations. The schedule invalidates an object's predictions when its trajectory changes, delivers events in time order and never lets the clock, normal or warped, advance past an undelivered event. | [task](tasks/CORE-07-event-detection.md), [ExecPlan](exec-plans/completed/CORE-07-event-detection.md) |
| PLAT-06 | Engineering audit, second part: the requirements and code of the done mod nodes, `KeplerPropagator`'s internal thresholds and CORE-01's reports, which [DR-003](decisions/DR-003-engineering-audit.md) lists as not reviewed | research | no | CTRL-01, UI-02, REGION-01, VEH-04 | done | review | advanced / advanced / — | Report in the form of DR-003: each finding with evidence, the better alternative, cost now and later, and fix now, schedule or leave; what was found sound; what remains unreviewed. Acceptance suites are not read. | [ExecPlan](exec-plans/completed/PLAT-06-engineering-audit.md) |
| PLAT-07 | Reusable in-game test sessions: one shared tool that runs a node's in-game checks as a script and records game state for analysis, replacing the session code each node has copied or rewritten (REGION-01, REGION-02, REND-05, ASSY-01, REGION-04, WORLD-01, REND-06) | impl | no | PLAT-02, REGION-04 | done | V0 | advanced / standard / — | **Running:** one command builds, starts a throw-away server and one or two clients that join by themselves, runs a named session and stops everything it started; it can start at a chosen step, add network delay, stop or kill the server and go on with the same world, and run with no windows and simulated players, so that an agent can check a session before the requester plays it. **Scripting:** a node adds only its own steps (setup by the mod's commands or code, what to watch, duration, automatic checks) and no launcher, player, overlay or recorder code. **Playing:** instructions and time left appear in game; the requester can pause, repeat, skip, rate, mark a moment and type a note. **Recording:** each session chooses what is recorded and how often, from ready-made server state (clock, craft, regions, players, chosen entities) and client state (per-frame drawn positions, frame times, screenshots at a step or a mark), and can add its own values. Everything lands in one directory in a documented text format, stamped with commit, step and time on one timeline, so that a model can line up a mark or note with the state around it. A short summary comes first (checks, marks, notes, errors in the logs), and a query command returns chosen values for a step or time range without reading whole files. **Proof:** REGION-04's session and one rendering session run on the tool with only their own steps and values left, and a deliberately introduced fault is found from the recording alone. The product runs unchanged and none of this ships in the mod jar. A guide covers writing, running and analysing a session, and `CLAUDE.md` tells later nodes to use it. Finished prototypes stay as they are; acceptance suites stay independent and do not use it. | [task](tasks/PLAT-07-reusable-ingame-tests.md), [ExecPlan](exec-plans/completed/PLAT-07-reusable-ingame-tests.md) |
| IMPACT-01 | Simplified impacts: craft–craft and craft–body collisions found over time intervals from coarse bounds and predicted trajectories and resolved by destruction; slow contact uses simple local rules; the speed at the confirmed contact decides which of the two paths owns it, and a shared region is not needed ([REGION-03 record](decisions/REGION-03-local-regions.md) §8); each event resolved once. Connects the mod to CORE-07: every craft uses the core trajectory provider and is registered with the shared event schedule, which gates the clock | impl | no | CORE-07, REGION-04 | not-started | V1 | advanced / standard / advanced | Craft cannot pass through each other or a planet at any warp rate; no unreasonable false impacts in the stated cases; no event is resolved by both paths; every craft with a trajectory is in the schedule, loaded or not, and the clock never advances past an undelivered event. Acts at surface contact, not on later events of the same path. CORE-07 may omit crossings once a path's accuracy is no longer guaranteed (a burn over 6 h, thrust above 200 m/s², eccentricity above 10): the spec states what happens to impacts there, and tests it. Craft are registered as a `Trajectory`, not as a `KeplerCoast`, so that later models need no change here. |  |
| DEMO-3 | Demonstration: independent spacecraft encounters | gate | no | REGION-04, REND-06, IMPACT-01, PERSIST-01, CTRL-01 | not-started | — | — | Two players in separate craft on different orbits approach each other, see each other first as distant objects and then in a shared region at physically meaningful relative positions; a high-speed collision destroys a craft; state survives unload, restart and disconnection. |  |
| UI-05 | Target display: the pilot chooses another craft or a floating player and sees where it is, how far, and how fast the two are closing | impl | no | UI-02, REGION-04 | done | V0 | standard / standard / — | From the pilot seat, a marker shows the target's direction, with distance and closing speed, both near and beyond the loaded chunks; the values agree with the authoritative states (game test); a target that no longer exists is reported and cleared. No planning or prediction: that is UI-03, and ORB-01 owns fuller rendezvous tools. Requester check with two players. | [task](tasks/UI-05-target-display.md), [ExecPlan](exec-plans/completed/UI-05-target-display.md) |
| DEMO-7 | Demonstration: rescue | gate | no | DEMO-3, UI-05, SPACE-04 | not-started | — | — | One player is stranded in orbit, their craft out of fuel. Another, in a placeholder craft on a different orbit and with limited fuel, finds them with the target display, matches their motion, hands them an item, takes them aboard and flies on. Running out of fuel on the way is a real way to fail. After the scene is set up, no operator command is used. |  |

### Phase 4: Custom spacecraft and orbital deployment

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ASSY-01 | Prototype: assemble a player-built block structure into the flight representation and back, preserving block states, block-entity data and inventories, with machinery suspended while assembled | research | no | VEH-01 | done | review | advanced / advanced / — | Report: no duplication, loss or overwriting of existing blocks across assembly, disassembly, unload and restart, for vanilla blocks and one standard-interface machine. | [task](tasks/ASSY-01-custom-assembly-prototype.md), [ExecPlan](exec-plans/completed/ASSY-01-custom-assembly-prototype.md) |
| ASSY-02 | Block assembly and disassembly: player-built craft with seats and passengers; inventories and state preserved; collision bounds from the geometry | impl | no | ASSY-01, VEH-02, REGION-04, DEPLOY-01 | blocked: waiting for DEPLOY-01; resumes at planning | V1 | advanced / advanced / advanced | **The draft of 2026-12-26 is revised from DEPLOY-01's result before approval.** A craft keeps its ID through assembly and disassembly, and both work in the space dimension as well as on a surface. Assembly and disassembly are lossless and refuse to overwrite blocks; interrupted operations recover; passengers stay seated. A craft's blocks are available for terrain collision (CRAFT-05), and its contents can be divided between two craft (CRAFT-08). |  |
| CRAFT-02 | Physical properties from construction: mass and centre of mass from blocks, with data-driven material defaults and fallbacks for unknown blocks | impl | no | ASSY-02 | not-started | V0 | standard / standard / — | A built craft reports mass and centre of mass derived from its blocks; unknown blocks get diagnosed defaults. It also reports a drag area derived from its hull (CORE-09). |  |
| CRAFT-03 | Engines, tanks and propellant: engine and tank blocks set thrust, specific impulse and propellant; propellant moves through standard fluid interfaces | impl | no | ASSY-02, CORE-06 | not-started | V0 | standard / standard / — | A custom craft's burns use its engines, tanks and mass; insufficient fuel or thrust leads to failed missions. Engine and tank figures are realistic: chemical exhaust velocities up to about 4,400 m/s, with staging (CRAFT-08) making the lunar mission possible ([RMAP-5 record](decisions/RMAP-5-planetary-missions.md) §6). |  |
| CRAFT-04 | Control blocks: pilot seat and controls for player-built craft | impl | no | ASSY-02, CTRL-01 | not-started | V0 | small / standard / — | A player-built craft is flown with CTRL-01's controls from its own seat. |  |
| DEPLOY-01 | Prototype: how player-built craft and stations physically exist in space, so that people can work aboard while a craft flies and separately launched craft can meet, touch and join. Craft and stations are one kind of object, with one lasting ID. Tests a change to [DR-001](decisions/DR-001-revised-product-direction.md) decision 4 (seated flight, suspended machinery, deployment only in a safe orbit), on the requester's direction. Throwaway code; the scenes and measurements are kept. Read the [background review](decisions/DEPLOY-01-background-review.md) first | research | no | ASSY-01, REGION-01, REGION-04 | in-progress | review | frontier / advanced / — | Report on these steps, in order, on a dedicated server with real clients and realistic delay. **(1) Working aboard.** The craft is ordinary blocks at rest in its own region, and the region's frame follows the craft's thrust and turning. While one player flies (coast, burn, turn), another walks, builds, runs a vanilla furnace and hopper and one standard-interface machine, and steps outside and back; the server is also killed during a burn. Fails if anything is lost or doubled, if machinery or walking differs from the ground, or if it is still disorienting to the requester after one redesign. **(2) Meeting.** Two craft launched separately approach, touch, dock at a quarter turn with items and fluid passing through a joined pipe, part and leave on their own paths; then the same with two structures built apart. Killing the server at each step leaves every block, item and craft exactly once. Tick time is measured with a 100,000-block station. **The session then stops for the requester's decision.** **(3) Sable, only if needed:** if (1) or (2) fails, or leaves a limit the requester will not accept, the same scenes run with Sable bodies inside our regions. Its report weighs the cost of a dependency the project does not control: defects, licence, supported versions, compatibility with other mods, and leaving it later. If neither works, the present plan stands. The report says which limits on players remain and whether each is permanent, and proposes the decision record that replaces the affected decisions, for the requester to approve. | [task](tasks/DEPLOY-01-craft-in-space.md), [ExecPlan](exec-plans/active/DEPLOY-01-craft-in-space.md) |
| DEPLOY-02 | Orbital deployment and reassembly: initial safe-coasting-orbit check (bound orbit clear of atmosphere and surface with margin, attitude, clearance); deploy into an anchored region, weightless by default; reassemble to manoeuvre; a structure that leaves a safe orbit suspends its machinery and is resolved | impl | no | DEPLOY-01, ASSY-02, REGION-04, CORE-07 | not-started | V1 | advanced / advanced / advanced | Deployment is refused on unsafe orbits; deployed structures keep their blocks and machinery across restarts; leaving a safe orbit is detected and resolved by reassembly or destruction. This initial rule does not preclude later safe-trajectory criteria for stable or actively maintained station orbits; Lagrange-point station-keeping is not implemented here. **Scope and criteria are revised from DEPLOY-01's result before planning;** the safe-orbit rule and the anchored region stay only if that result keeps them. **Before drafting its spec or ExecPlan,** the planner discusses with the requester, in detail, how players start and build structures in space, including an item that starts a structure in empty space (Minecraft only places a block against another block, so today one starts from a deployed craft or a command; [REGION-03 record](decisions/REGION-03-local-regions.md) §7, "The first block"): what the item is, how it is used, how it is obtained and what it places, and whether it belongs in this node or needs its own. The planner asks and waits for the requester's answers; it does not pick defaults. |  |
| REND-08 | Spacecraft visual polish, so that player-built craft read as cohesive vehicles (vision, "Spacecraft look like vehicles"; architecture §7): the mod's own hull and structural blocks with connected textures; connected glass for large, unobstructed cockpit and observation windows; custom models and textures for engines, tanks, structural components, heat shields (appearance only; thermal behaviour stays in SYS-03) and control blocks; interior lighting and optional exterior navigation lights; REND-07's effects emitted from the craft's actual engines. Original assets. Not required by DEMO-4 | impl | no | ASSY-02, CRAFT-03, CRAFT-04, DEPLOY-02, REND-07 | not-started | V0 | advanced / standard / — | One player-built craft looks the same as built, in flight and deployed; connections follow adjacency in ship-local geometry, unaffected by the craft's pose or by world blocks next to it; exhaust comes from its own engines; vanilla and third-party blocks keep their normal appearance where practical; the flight mesh stays cached (no per-block entities, no rebuild for motion alone), with build and frame cost measured on a large craft. Development tests for adjacency and cache invalidation plus requester visual review. The tested emitter placement is the code the renderer draws with. |  |
| REND-13 | Draw structures (blocks in orbit: stations, building sites) that are beyond the loaded chunks, from their saved record and a stored picture of their blocks, handing over to the real blocks. Includes the far end of a structure the player is standing on | impl | no | REND-06, DEPLOY-01, REGION-04 | not-started | V0 | advanced / advanced / — | A structure beyond the loaded chunks is seen at its true place, both from elsewhere and as the far end of the structure the player is on; approaching and leaving it, the hand-over between picture and real blocks leaves no gap and no double (development tests of the hand-over, and requester check by eye). A structure far from anyone is drawn without loading its chunks. Background: D7 and D10 of [REGION-03's decision](decisions/REGION-03-local-regions.md). |  |
| DEMO-4 | Demonstration: custom spacecraft and orbital deployment | gate | no | CRAFT-02, CRAFT-03, CRAFT-04, DEPLOY-02 | not-started | — | — | A player builds a craft from blocks; its mass and engines determine its burns; it deploys in a safe orbit where players walk, build and run machinery; it reassembles and flies on with inventories intact. |  |

### Phase 5: Navigation and time warp

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| CORE-14 | Long-duration coasting accuracy: coasting craft do not drift as universe time grows, so that time warp does not expose accumulated 30-day re-anchoring error | impl | no | CORE-07, CORE-11, CORE-13, PERSIST-01 | done | V1 | frontier / advanced / advanced | A coasting craft's position and velocity stay accurate over centuries of universe time, within tolerances the task spec states and an independent suite tests against high-precision references. For bound orbits the error does not grow with elapsed time: the same tolerance holds at any instant up to the clock limit. A saved state is not periodically re-anchored; it is replaced only when something physically changes the orbit (a burn, a command, a change of central body or model). Proposed target: position under 1 m for ordinary bound orbits about the Sun, Earth and Moon, measured from the exact two-body motion of the saved state; the planner reproduces the planning evidence (see the changelog, 2026-12-23), measures very elongated orbits (eccentricity above about 0.72) and escape paths (which have no period and recede without bound), and proposes honest limits for them. The method is the planner's choice, with evidence. Leading option: calculate from the saved state, removing whole periods from the elapsed time with the period held to more than double precision. One plain call from the saved state, as `BodyCatalog` does, is not enough by itself, because its error still grows with elapsed time. Results stay deterministic and identical whether universe time passes by ticking, warping or reloading. The accuracy guarantee over long spans is extended with evidence: today one call beyond 30 days reports `accuracyGuaranteed` false, which would block warp and lets CORE-07 omit events, and merely ignoring the flag is not enough. Existing saves still load, and the spec says whether and by how much their orbits change (their original state may already have been replaced by 30-day re-anchoring). The saved clock stops at 2^53 µs, about 285 years (PERSIST-01 R9), 25 hours of warp at 100,000x: this node raises it to at least 100,000 years of universe time (2^62 µs, about 146,000 years, is suggested), with the tolerance tested up to the new limit; if that proves infeasible, the planner reports the evidence and the requester decides. Saved data with out-of-range times must still not be able to stall the server. The spec quotes and supersedes the approved statements it changes, checking at least CORE-01 (supported span), CORE-02 §3, CORE-04 (P3 and the Kepler coast), CORE-06 R7, CORE-07 (R3.1, apsides and smooth range), CORE-11 (R3 and R5), FLY-01 R2 and PERSIST-01 (R2, R7, R9). The existing speed limits are still met. Out of scope: drag, uneven gravity, N-body effects and anything interstellar. The guarantee is stated per arc and also holds for arcs that start at a change of central body (CORE-05). | [task](tasks/CORE-14-long-duration-coasting.md), [ExecPlan](exec-plans/completed/CORE-14-long-duration-coasting.md) |
| TIME-02 | Coasting time warp: one authoritative clock; consent modelled on sleeping (one proposal, every online player agrees, joiners are subject to it, offline players do not vote, anyone may request a stop); only predictable craft; Minecraft ticking and the day/night cycle are not accelerated | impl | no | CORE-07, PERSIST-01, PLAT-03, IMPACT-01, CORE-14 | not-started | V1 | advanced / standard / advanced | Warp follows the consent rules; it stops for events and for actions that break predictability; no machinery, crops or mobs are accelerated. |  |
| TIME-03 | Warp to event and predicted encounters: warp to the next manoeuvre, apsis, encounter or closest approach; predicted encounters prepare regions in advance; new launches and changed trajectories invalidate predictions and interrupt warp only when needed | impl | no | TIME-02, REGION-04 | not-started | V1 | advanced / advanced / advanced | Warp ends at the requested event; an encounter during warp finds its region ready; unrelated launches do not stop warp. |  |
| CORE-08 | Manoeuvre planning: manoeuvre nodes, burn timing and predicted results, basic transfers (Hohmann, Lambert for rendezvous) and departure windows | impl | no | CORE-06, CORE-07 | done | V1 | advanced / advanced / advanced | Planned manoeuvres executed with finite burns reach their targets within stated tolerances. It plans about one central body; the Moon as a target, and transfers and departure windows to it, belong to CORE-15, and no reference case uses the Moon's orbit (BODY-03 changes it). Targets are read as a `Trajectory`, and every result names its central body. | [task](tasks/CORE-08-manoeuvre-planning.md), [ExecPlan](exec-plans/completed/CORE-08-manoeuvre-planning.md) |
| UI-06 | Navigation computer screen: a sci-fi style instrument in place of UI-05's plain list, which can mark several targets at once | impl | no | UI-05 | planned | V0 | advanced / standard / — | A pilot marks several targets at the same time and unmarks each of them; every marker carries a name label and a colour, so that they can be told apart, and the values stay those UI-05 defines. The colour scheme is proposed in planning and approved by the requester. The screen looks like a spacecraft instrument, not a plain list, and has room for UI-03's map as a further view. The markers stay hidden while any screen is open, chat included, as in UI-05. Nothing in the simulation changes. Not included, and left to ORB-01: beacons shared between players, detection rules and the computer as a block. Requester check in the game, by eye. | [task](tasks/UI-06-navigation-screen.md), [ExecPlan](exec-plans/active/UI-06-navigation-screen.md) |
| UI-03 | Map view and manoeuvre planner UI | impl | no | CORE-08, UI-02, UI-06 | not-started | V0 | standard / standard / — | A player plans a rendezvous and a transfer in the map view and the plan matches the core's prediction. Each arc is drawn about its own central body. The map is a view inside UI-06's navigation computer screen, in its style, and uses its marked targets, names and colours; it builds no screen or target list of its own. ORB-01 extends the same interface. |  |
| TIME-04 | Planned powered-flight warp: scheduled burns executed under warp, consuming fuel and processing events; warp stops on deviation | impl | no | TIME-03, CORE-08 | not-started | V1 | frontier / advanced / advanced | A planned sequence (coast, burn, coast, correction, insertion) runs under warp with the same result as without warp; fuel depletion or deviation stops warp. |  |
| DEMO-5 | Demonstration: navigation and time warp | gate | no | TIME-03, UI-03 | not-started | — | — | Players plan a rendezvous in the map view, every online player consents to warp, warp ends at the encounter with the region ready, and the craft meet. |  |

### Phase 6: Planetary missions

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| RMAP-5 | Detail the planetary-missions phase | roadmap | no | DEMO-2, REGION-03 | done | — | — | Coarse WORLD, CRAFT-05, CORE-05, CORE-09 and REND-09 nodes replaced or confirmed with detailed dependencies, levels and tiers; the Moon's gravity parameter and the owner of instruments on multi-body paths decided ([DR-003](decisions/DR-003-engineering-audit.md), findings 7 and 8); changelog updated. | [record](decisions/RMAP-5-planetary-missions.md) |
| BODY-03 | Orbital gravity parameters: a body's orbit about its parent uses the sum of both gravity parameters (DR-003, finding 7) | impl | no | RMAP-5, BODY-02, CORE-07, CORE-11, CORE-17 | done | V1 | standard / standard / standard | One rule gives every orbit's parameter, and `BodyCatalog`'s orbits, the Moon's spin, `BodyTrajectories` and the acceleration bound in `EventSearch` all take it. The Moon's period is 27.285 days and it still turns once per orbit. Event bounds hold against dense sampling. The spec quotes and supersedes the statements it changes in BODY-01, BODY-02, CORE-07 and CORE-11; the verifier updates the affected suites, as in CORE-12. | [task](tasks/BODY-03-orbital-gravity-parameters.md), [ExecPlan](exec-plans/completed/BODY-03-orbital-gravity-parameters.md) |
| CORE-05 | Patched-conic trajectories: Kepler arcs joined at spheres of influence, for every body and its parent, as a CORE-04 provider | impl | no | RMAP-5, CORE-07, BODY-03 | not-started | V1 | advanced / advanced / advanced | Position and velocity are continuous at each hand-off within a stated tolerance; the path is the same however it is queried; no hand-off is missed or repeated, grazing passes included; apsis events work on every arc (today `EventSearch.apsides` accepts only a `KeplerCoast`); `predictableUntil` stays cheap; an orbit that cannot leave its body costs no more than today. No three-body model. |  |
| CORE-09 | Simplified atmosphere and drag, for burns and coasts, as a trajectory provider joined to coasts at the top of the atmosphere (100 km) | impl | no | RMAP-5, CORE-06, CORE-05, BODY-02 | not-started | V1 | advanced / advanced / advanced | Density agrees with published standard-atmosphere values; drag in burns and coasts agrees with independent integration from launch to an 11 km/s entry, in air that turns with the body; without an atmosphere results are bit-identical to CORE-06; atmospheric segments are not warp eligible. Depends on CORE-05 for the one mechanism that joins segments of different models. Any Minecraft-side use of its results does not rely on a packed `BlockPos` above y 2047, which holds 12 bits of height ([WORLD-01 report](decisions/WORLD-01-surface-to-space.md)). |  |
| CORE-15 | Lunar transfer planning: departures to the Moon and returns to Earth, over CORE-05's trajectories | impl | no | RMAP-5, CORE-05, CORE-08 | not-started | V1 | advanced / advanced / advanced | From a stated low orbit it finds a departure that passes the Moon at a chosen height, and a return with a chosen entry periapsis; flown with finite burns, both arrive within stated tolerances. |  |
| WORLD-01 | Prototype: placeholder craft pass between a surface dimension and space in both directions, at about 3 km | research | no | RMAP-5, FLY-01, REGION-02 | done | review | advanced / advanced / — | Two players in two placeholder craft cross both ways at up to 250 m/s. The report gives the length of the visible cut and how to hide it, what observers see, any lost riders or duplicates, the view at 3 km, and the height and speed limits that chunk loading allows, confirming or replacing §1 of the [RMAP-5 record](decisions/RMAP-5-planetary-missions.md). | [task](tasks/WORLD-01-surface-to-space.md), [ExecPlan](exec-plans/completed/WORLD-01-surface-to-space.md) |
| WORLD-02 | Lunar surface dimension: terrain, lunar gravity, and the sky of a site on the Moon | impl | no | RMAP-5, SPACE-02, REND-10 | not-started | V0 | standard / standard / — | A player walks and builds under lunar gravity, which also acts on items, mobs and falling blocks; Earth, Sun and stars stand where the site says; relief stays below 200 blocks; other dimensions are unchanged. Near the ground the Moon shows its surface's sky, not the Overworld's, also to a player arriving from space ([WORLD-01 report](decisions/WORLD-01-surface-to-space.md)). No effect of vacuum (SYS-04). |  |
| CRAFT-05 | Flight near the ground and touchdown, with the placeholder craft in a surface dimension: gravity, thrust, drag, terrain collision, landing instruments | impl | no | RMAP-5, REGION-04, CTRL-01, CORE-09, WORLD-01 | not-started | V1 | advanced / advanced / advanced | The craft lifts off, hovers and lands in the Overworld, seen by a second player; the three touchdown outcomes (landed, on its side, destroyed) follow limits on speed and tilt; no hull passes through terrain at any speed reached; a restart or logout in flight neither loses, doubles nor freezes the craft; height above ground, speeds and tilt are shown. Runs the same under `/tick rate` and `/tick sprint`, so that testing can be sped up. The hull is taken as a set of blocks, so that ASSY-02's craft can replace the placeholder. From the [WORLD-01 report](decisions/WORLD-01-surface-to-space.md): flight does not make the server wait for terrain, the spec says what a craft meets where its terrain is not there yet, riders keep their craft and their chunks move with them, and above y 2047 riders and the craft are lit correctly with nothing relying on a packed `BlockPos`. |  |
| WORLD-04 | Ascent to space: the handover from a surface dimension to a region of the space dimension, in the product | impl | no | RMAP-5, WORLD-01, CRAFT-05, IMPACT-01 | not-started | V1 | advanced / advanced / advanced | A craft launches to orbit from the Overworld and from a surface with lunar gravity; height, velocity, ID, fuel and seats are kept at the handover; a craft without enough speed falls back; two launched side by side stay side by side; killing the server at any step leaves one craft; no player leaves a seat inside an atmosphere. Runs the same under `/tick rate` and `/tick sprint`, so that testing can be sped up. The spec supersedes CORE-02 §4's statement that surfaces are not mapped. From the [WORLD-01 report](decisions/WORLD-01-surface-to-space.md): the cut is hidden as it recommends (the last picture held until the new world is right), and space's sky is loaded before a client's first crossing. The spec sets the limits from its proposal: up at 3 km, or above 400 m and faster along the ground than 100 m/s over new terrain and 200 m/s over finished; down below 2.5 km and clearly slower than that (suggested 80 and 160 m/s, not flown); above the limits the craft stays known to its riders and nothing waits for chunks. It says how the server knows that terrain is finished. Waiting for arrival chunks ends, also when they never come, and the spec says what happens then. The drawn clouds fade near the viewer's own height. The Earth's site is by default the coast of Yucatán ([launch site and landing decision](decisions/WORLD-01-launch-site-and-landing.md)). Near the ground each body shows its own surface's sky, not the Overworld's. The spec decides whether day and night match across the crossing, and sends the time to a player who comes from a long orbit. |  |
| FLY-02 | Craft change central body in the game, and instruments across bodies (DR-003, finding 8) | impl | no | RMAP-5, CORE-05, IMPACT-01, UI-02 | not-started | V1 | advanced / standard / advanced | A craft flies to the Moon and back with the clock running and across restarts; regions and the sky show no step at a hand-off. Instruments describe the current arc, show an apoapsis only if the craft reaches it before a hand-off, and show the next hand-off and the closest approach there. |  |
| CRAFT-08 | Stage separation: a decoupler splits an assembled craft in flight into two | impl | no | RMAP-5, ASSY-02, CRAFT-02, CRAFT-03, IMPACT-01 | not-started | V1 | advanced / advanced / advanced | Separation loses and duplicates nothing; both parts continue from the same motion with their own mass and fuel; occupants stay with their part; the spec says which part keeps the ID; a restart at any step recovers; the parts' initial contact is not taken for a collision. |  |
| WORLD-05 | Entry, descent and landing, with player-built craft | impl | no | RMAP-5, WORLD-04, WORLD-02, ASSY-02 | not-started | V1 | advanced / advanced / advanced | Entries land, skip out or break up by a load limit (§2 of the [RMAP-5 record](decisions/RMAP-5-planetary-missions.md)); the player picks the landing place, the same Minecraft coordinates match the same place on the globe landing as taking off ([launch site and landing decision](decisions/WORLD-01-launch-site-and-landing.md); the spec says how near the home site counts as near, first value 100 km), the player is shown where a descent will end ([WORLD-01 report](decisions/WORLD-01-surface-to-space.md)), and a craft still too fast at the surface is destroyed; a player-built craft lands on Earth and on the Moon, becomes blocks, and part of it is reassembled and leaves; nothing is overwritten. Runs the same under `/tick rate` and `/tick sprint`, so that testing can be sped up. |  |
| WORLD-06 | Optional crossing without a craft: a server setting, off by default, lets players reach space without a craft from this mod or an extension of it, for example on an elytra or in creative flight | impl | no | WORLD-04, SPACE-04 | not-started | V1 | advanced / advanced / advanced | The setting is in the server config and an operator can change it in game without a restart. Off: only craft from this mod or an extension cross into space. On: a player on an elytra or in creative flight crosses at the handover height and can get back to the surface, and one without orbital speed or creative flight falls back; creative flight holds them up in space; nobody is lost or doubled, also across a restart. Other mods' vehicles are promised only where tested, and the spec says which. Suffocation and life support are SYS-04's: until then an unsuited player is unharmed. |  |
| REND-15 | Craft seen from the ground beyond Minecraft's range: a craft climbing or descending stays visible to people on the ground, drawn smaller with distance | impl | no | REND-06, WORLD-04 | not-started | V0 | standard / standard / — | Somebody on the ground watching a launch or a descent sees the craft shrink, without jump or double, until it crosses; today Minecraft stops drawing it at 160 to 640 m ([WORLD-01 report](decisions/WORLD-01-surface-to-space.md)). The spec states the range, also sideways; dedicated servers load no client classes; requester review in game. |  |
| UI-04 | Lunar transfers in the map view | impl | no | RMAP-5, UI-03, CORE-15, FLY-02 | not-started | V0 | standard / standard / — | A player plans a flight to the Moon and back in the map, and the flight matches the plan. |  |
| REND-09 | Atmospheric entry and reentry visual effects, client-side, driven by the simulated flight state; heating and damage stay in SYS-03. Not required by DEMO-6 | impl | no | RMAP-5, WORLD-05, REND-07 | not-started | V0 | standard / standard / — | Effects appear only while drag is acting, strengthen with it and follow the direction of the airflow; pilot and observers see the same; a dedicated server loads no client classes; requester review in game. |  |
| DEMO-6 | Demonstration: first lunar mission | gate | no | WORLD-05, FLY-02, UI-04, CRAFT-08, DEMO-4, DEMO-5 | not-started | — | — | Launch from Earth, transfer, land on the Moon, deploy, and return, with failure possible at each step. |  |

### Phase 7: Orbital infrastructure and survival systems (coarse)

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| RMAP-1 | Detail orbital infrastructure and survival systems | roadmap | no | DEMO-4, DEMO-5 | not-started | — | — | Coarse ORB, SAT and SYS nodes replaced or confirmed; changelog updated. |  |
| ORB-01 | Navigation computer: one place to find, choose and follow any destination, with the rendezvous tools (relative motion, target tracking) | impl | yes | RMAP-1, CORE-08, UI-03 | not-started | — | provisional | To be defined by RMAP-1, as one node, because players use it as one thing. Requester's direction: (1) the computer is a block that players place; (2) one interface, grown from UI-06's screen and UI-03's map, chooses any destination: players, craft, stations, bodies, and later asteroids and other star systems. It is arranged in tiers and can be searched; (3) what it knows about is limited: players share beacons with chosen players, possibly with everything carrying a tag, at a small power cost that a setting can turn off; a craft component detects what is visible without a beacon. Until then UI-05 finds everything. Programming it is IND-04. |  |
| ORB-03 | Docking: attachment points, alignment and velocity checks, snapping, persistent attachment keeping craft identities | impl | yes | RMAP-1, REGION-04, DEPLOY-02 | not-started | — | provisional | To be defined by RMAP-1. |  |
| ORB-04 | Station construction and growth | impl | yes | RMAP-1, DEPLOY-02 | not-started | — | provisional | To be defined by RMAP-1. |  |
| SAT-01 | Satellite release and retrieval (uncrewed persistent craft); payload functions later | impl | yes | RMAP-1, PERSIST-01, ASSY-02 | not-started | — | provisional | To be defined by RMAP-1. |  |
| SYS-01 | Survival systems: EVA, life support, artificial gravity, power, heat shields and materials | design | yes | RMAP-1 | not-started | — | provisional | To be defined by RMAP-1. |  |
| SYS-02 | Power | impl | yes | RMAP-1, SYS-01 | not-started | — | provisional | To be defined by RMAP-1. |  |
| SYS-03 | Thermal effects, reentry, heat shields and material suitability | impl | yes | RMAP-1, SYS-01 | not-started | — | provisional | To be defined by RMAP-1. |  |
| SYS-04 | Life support and EVA | impl | yes | RMAP-1, SYS-01 | not-started | — | provisional | To be defined by RMAP-1. Requester's direction: without a suit in vacuum a player blacks out after about 10 to 15 seconds and then dies; sealed, pressurised spaces need no suit. |  |
| GATE-5 | Orbital infrastructure: rendezvous, dock, build stations, deploy satellites | gate | no | ORB-01, ORB-03, ORB-04, SAT-01 | not-started | — | — | Vision milestone "Orbital infrastructure" demonstrated. |  |

### Phase 7: Standalone industry and interoperability (coarse)

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| RMAP-2 | Detail standalone industry and interoperability | roadmap | no | DEMO-4 | not-started | — | — | Coarse IND, INT, API, CRAFT-07, PLAT-04 and PLAT-05 nodes replaced or confirmed; supported versions of target mods rechecked; changelog updated. |  |
| CRAFT-07 | Survival recipes and placeholder progression | impl | yes | RMAP-2, CRAFT-03, CRAFT-04 | not-started | — | provisional | To be defined by RMAP-2. |  |
| IND-01 | Resource and interoperability semantics (units, simulate/commit, tags, capability translation, optional-integration isolation) | design | yes | RMAP-2 | not-started | — | provisional | To be defined by RMAP-2. |  |
| IND-02 | Standalone machinery (propellant production, power, manufacturing, storage) | impl | yes | RMAP-2, IND-01, SYS-02 | not-started | — | provisional | To be defined by RMAP-2. |  |
| IND-04 | Programmable flight computer, its design included | impl | yes | RMAP-2, CORE-08, CRAFT-04 | not-started | — | provisional | To be defined by RMAP-2. |  |
| PLAT-04 | Optional-mod test matrix (game tests with and without representative mods) | impl | yes | RMAP-2, PLAT-02 | not-started | — | provisional | To be defined by RMAP-2. |  |
| INT-01 | CC: Tweaked integration (optional) | impl | yes | RMAP-2, IND-04, IND-01 | not-started | — | provisional | To be defined by RMAP-2. |  |
| INT-02 | Create integration (optional) | impl | yes | RMAP-2, IND-01, PLAT-04 | not-started | — | provisional | To be defined by RMAP-2. |  |
| INT-03 | Mekanism integration (optional) | impl | yes | RMAP-2, IND-01, PLAT-04 | not-started | — | provisional | To be defined by RMAP-2. |  |
| INT-04 | Applied Energistics 2 integration (optional) | impl | yes | RMAP-2, IND-01, PLAT-04 | not-started | — | provisional | To be defined by RMAP-2. |  |
| INT-05 | Immersive Engineering integration (optional) | impl | yes | RMAP-2, IND-01, PLAT-04 | not-started | — | provisional | To be defined by RMAP-2. |  |
| INT-06 | Third-party machinery in deployed structures and across assembly (validation) | research | yes | RMAP-2, INT-02, INT-03, INT-04, INT-05, DEPLOY-02 | not-started | — | provisional | To be defined by RMAP-2. |  |
| API-01 | Public extension contracts derived from real integration cases | design | yes | RMAP-2, INT-01, INT-02, INT-03, INT-04, INT-05 | not-started | — | provisional | To be defined by RMAP-2. Before the state types become a public interface, it decides whether they must carry more than `double` precision ([CORE-08 cause review](decisions/CORE-08-cause-review.md)). |  |
| PLAT-05 | Second-version port experiment | research | yes | RMAP-2, PLAT-04 | not-started | — | provisional | To be defined by RMAP-2. |  |
| GATE-6 | Standalone industry and integration | gate | no | DEMO-6, IND-02, IND-04, CRAFT-07, INT-01, INT-02, INT-03, INT-04, INT-05, INT-06, SYS-02, SYS-03, SYS-04 | not-started | — | — | Complete standalone progression proven; claimed integration levels tested per game version. |  |

### Phase 7: Solar system (coarse)

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| RMAP-3 | Detail the solar-system phase | roadmap | no | DEMO-6, RMAP-1, RMAP-2 | not-started | — | — | Coarse SOL and DATA nodes replaced or confirmed; changelog updated. |  |
| CORE-16 | Wider powered-flight range: powered flight reports `accuracyGuaranteed` for speeds and distances met across the solar system, so that burns there can be planned and warped ([CORE-08 CR-1](tasks/CORE-08-manoeuvre-planning.md#change-requests)) | impl | no | CORE-06, CORE-08, CORE-14 | not-started | V1 | advanced / advanced / advanced | The accuracy guarantee for powered flight holds up to 1.2e6 m/s and 1.5e13 m from the central body (today 100 km/s and 1e12 m, CORE-06 R7), backed by new measurements and independent verification; manoeuvre plans claim it over the same range (CORE-08 R4). The spec quotes and supersedes the approved statements it changes. It also follows up CORE-08's limit on arrival sensitivity (CR-4) ([CORE-08 cause review](decisions/CORE-08-cause-review.md)): with measurements that are committed and repeatable, it diagnoses the plans that fail between 100 m and 1 km, confirms or changes the 100 m limit, including whether F8 and F9 of verification report R004 can be required again, and reports whether a tighter limit would let the high-precision path and the burn search be simplified. |  |
| DATA-01 | Celestial data pipeline: sources, provenance and licences, format, observed / modelled / generated labels | design | yes | RMAP-3 | not-started | — | provisional | To be defined by RMAP-3. |  |
| SOL-01 | Solar-system ephemerides and body catalog | impl | yes | RMAP-3, DATA-01, CORE-05, CORE-16, REGION-06 | not-started | — | provisional | To be defined by RMAP-3. |  |
| SOL-02 | Surfaces for further planets and moons | design | yes | RMAP-3 | not-started | — | provisional | To be defined by RMAP-3. |  |
| SOL-03 | Terrain dataset pipeline and generation | impl | yes | RMAP-3, SOL-02 | not-started | — | provisional | To be defined by RMAP-3. |  |
| SOL-04 | Off-Earth resource extraction and in-situ propellant | impl | yes | RMAP-3, IND-02, SOL-03 | not-started | — | provisional | To be defined by RMAP-3. |  |
| SOL-05 | Colonies and automated logistics | impl | yes | RMAP-3, SOL-04, ORB-04, IND-04 | not-started | — | provisional | To be defined by RMAP-3. |  |
| SOL-06 | Higher-fidelity dynamics (N-body, perturbations), only where gameplay justifies it | research | yes | RMAP-3, SOL-01 | not-started | — | provisional | To be defined by RMAP-3. |  |
| GATE-7 | Solar-system industry | gate | no | GATE-5, GATE-6, SOL-01, SOL-05 | not-started | — | — | Vision milestone "Solar-system industry" demonstrated. |  |

### Phase 7: Interstellar (placeholder)

| ID | Node | Type | Coarse | Depends on | Status | Level | Tiers (plan / exec / verify) | Done when | Artifacts |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| RMAP-4 | Detail the interstellar phase | roadmap | no | GATE-7 | not-started | — | — | Coarse STAR nodes replaced or confirmed; changelog updated. |  |
| STAR-01 | Stellar and interstellar environment | design | yes | RMAP-4 | not-started | — | provisional | To be defined by RMAP-4. Its design must settle: an origin for each star system (architecture §5); a moving origin for craft in deep space, so that nearby craft and small burns stay precise far from any star (a double's step is 8 m at 4 light-years and 128 m at 100); handover between origins at one exact instant, preserving position and velocity, with a stated error; a motion model for fast cruising (leaving 1 au at 10% of light speed gives an eccentricity of about a million; CORE-01 guarantees up to 10); and a deliberate decision on relativity (clocks differ by about 0.5% at 10% of light speed and far more near it, while the game has one shared clock). It also revisits the craft state held in `double`s, which limits how sensitive a coast CORE-08 can plan, and CORE-14's exemption for short time scales ([CORE-08 cause review](decisions/CORE-08-cause-review.md)). |  |
| STAR-02 | Advanced propulsion and long-duration voyages | impl | yes | RMAP-4, STAR-01 | not-started | — | provisional | To be defined by RMAP-4. |  |
| STAR-03 | Settlement of other systems | impl | yes | RMAP-4, STAR-02 | not-started | — | provisional | To be defined by RMAP-4. |  |
| GATE-8 | Interstellar exploration | gate | no | STAR-03 | not-started | — | — | Vision milestone "Interstellar exploration" demonstrated. |  |

## Superseded nodes

These nodes were removed, most of them in the 2026-12-14 revision. They have no status and their IDs are not reused. Their history stays in git.

| Former ID | Former node | Why | Replaced by |
| --- | --- | --- | --- |
| GATE-1 | Headless core accepted | Redundant with CORE-01's own acceptance. | CORE-01 |
| GATE-2 | Platform and spacecraft risks retired | Risks are now retired by prototypes inside each phase. | VEH-01, REGION-01 to REGION-03, ASSY-01, DEPLOY-01 |
| GATE-3 | Early spaceflight: stable orbit | Split into smaller demonstrations. | DEMO-2, DEMO-4 |
| GATE-4 | First lunar mission | Same milestone, new phase structure. | DEMO-6 |
| CORE-10 | Headless scenario runner and telemetry | Tooling is added inside the nodes that need it. | (none) |
| DATA-02 | Earth–Moon ephemeris import | Gameplay needs documented constants and on-rails motion first; data pipelines come with the solar system. | BODY-01, DATA-01 (phase 7) |
| SHIP-01 | Spacecraft domain model design | Properties now come from the built craft and the powered-flight model directly. | CORE-06, CRAFT-02, CRAFT-03 |
| SHIP-02 | Mass properties (with inertia tensor) | Mass and centre of mass suffice while attitude is simplified. | CRAFT-02 |
| SHIP-03 | Propulsion, propellant and staging | Split between the core burn model and the blocks. Staging was left out of both until RMAP-5 found the gap. | CORE-06, CRAFT-03, CRAFT-08 (staging) |
| SHIP-04 | Rigid-body attitude dynamics | Attitude dynamics are simplified for now. | CTRL-01 (commanded rotation) |
| MOVE-01 | Moving-block evaluation protocol | Third-party machinery no longer runs aboard actively flying craft; machinery runs in deployed structures. | VEH-01, ASSY-01, DEPLOY-01 |
| MOVE-02 | Prototype: backing space with projection | As MOVE-01. The question it asked survives in REGION-01 and DEPLOY-01 (anchored regions). | REGION-01, DEPLOY-01 |
| MOVE-03 | Prototype: moving sublevels | As MOVE-01. | REGION-01 |
| MOVE-04 | Baseline: entity-based assembly | Now the main path for flight configuration. | VEH-01, ASSY-01 |
| MOVE-05 | Spacecraft representation decision | Decided by VEH-01's report and REGION-03. | VEH-01, REGION-03 |
| TIME-01 | Time-warp policy design | The requester set the policy (DR-001); details go into the warp nodes' task specs. | TIME-02 to TIME-04 |
| NET-01 | Sync and authority design | Server authority is a constraint (architecture §9); each node synchronizes what it needs. | VEH-02, FLY-01, REGION-04 |
| NET-02 | Craft state sync | As NET-01. | VEH-02, FLY-01 |
| SAVE-01 | Persistence schema design | Merged into one persistence node. | PERSIST-01 |
| SAVE-02 | Core serialization | As SAVE-01. | PERSIST-01 |
| SAVE-03 | World-save integration | As SAVE-01. | PERSIST-01 |
| WORLD-03 | Launch site bound to the rotating Earth frame | Surfaces and space use separate, simplified representations; exact geography is not required. | WORLD-01 |
| CRAFT-01 | Block-to-component mapping design | Folded into the implementation. | CRAFT-02 |
| CRAFT-06 | Piloting | Split into placeholder controls and control blocks. | CTRL-01, CRAFT-04 |
| UI-01 | Instrumentation UX design | Instruments are built directly, minimal first. | UI-02, UI-03 |
| REND-01 | Celestial rendering design | Built directly. | REND-04 |
| REND-02 | Sky rendering | As REND-01. | REND-04 |
| REND-03 | Observing other craft at a distance | Moved forward into the encounter phase. | REND-05, REND-06 |
| ORB-02 | Docking and merge/split design | Docking is a simple attachment relationship, designed when needed. | ORB-03 |
| IND-03 | Programmable flight computer design | One feature; designed as part of building it (rule 8, 2026-12-31). | IND-04 |

## Ready and active

Generated from the tables by the launcher; `check-invariants roadmap` (R8) checks it.

<!-- ready:start -->
- Ready to plan: SPACE-04, SPACE-06, REND-11, REND-14, REGION-06, IMPACT-01, CORE-05, WORLD-02, CORE-16.
- Planning: none.
- Planned (approved, awaiting execution): UI-06.
- In progress: REGION-05, CORE-18, DEPLOY-01.
- Blocked: REND-06, ASSY-02.
- Gates ready to check: none.
<!-- ready:end -->

## Changelog

- 2026-12-13: Initial roadmap.
- 2026-12-13: Added version-control rules (status commits on `main`, branch and worktree per node, checkpoint commits).
- 2026-12-13: Version control: node worktrees live in `.claude/worktrees/<ID>-<slug>`, one per node, shared by the planning and implementation sessions in turn; acceptance tests are written outside the node worktree.
- 2026-12-13: Added workflow per node (planning agent, requester approval, independent acceptance tests, implementation agent, conflict handling).
- 2026-12-13: Renamed node type `spec` to `design` to avoid confusion with task specs. Added artifacts by node type, the task-spec authorship rule, ID-based naming, `docs/decisions/`, and made this file the only record of node status.
- 2026-12-13: Replaced the relay-based acceptance workflow with the generator–evaluator workflow in `docs/verification/README.md`: contract in the approved task spec, frozen suite outside this repository, reports committed to `main` for implementers to read directly, verification levels V0–V2.
- 2026-12-13: Added requirements change control to the policy (spec authority, change requests, propagation, consistency checks). Step 5 "Conflict" became "Change request"; steps 2 and 6 include consistency checks.
- 2026-12-13: Sessions start through `tools/harness/space-agent`; acceptance suites are versioned in this repository with node worktrees excluding them; held-out cases are content-addressed snapshots outside it.
- 2026-12-14: Harness simplified: two requester decisions per node (`approve`, `accept`); the review session, M6 and mandatory consistency records removed; verifiers work on `verify/<ID>` in their own worktree; only short launcher commands change `main`. No nodes changed.
- 2026-12-14: Acceptance step revised: a fresh review session (`space-agent roadmap --review <ID>`) records the semantic checks in `consistency.md`, checked by M6; the requester accepts with `space-agent <ID> accept`, which merges and records `done`. No nodes changed.
- 2026-12-14: Revised around playable vertical slices (phases 0–7, DEMO-1 to DEMO-6) after the product direction changed ([DR-001](decisions/DR-001-revised-product-direction.md)). Retained with revised scope or dependencies: CORE-01, CORE-02 (now only conventions, no dependency), CORE-04 (prediction and events), CORE-05, CORE-06 (no drag), CORE-07, CORE-08, CORE-09, PLAT-01, PLAT-02 (skeleton plus a headless GameTest), PLAT-03 (clock), UI-02, UI-03, CRAFT-02 to CRAFT-05, CRAFT-07, TIME-02 (coasting warp and consent), WORLD-01, WORLD-02, WORLD-04, WORLD-05, ORB-01, ORB-03, ORB-04, SYS-01 to SYS-04, IND, INT, API, SOL, STAR, RMAP-1 to RMAP-4, GATE-5 to GATE-8. Deferred to coarse phase 7: PLAT-04 (optional-mod matrix), PLAT-05 (second-version port), DATA-01. New: SPACE-01, VEH-01, VEH-02, REND-04 to REND-06, BODY-01, FLY-01, CTRL-01, REGION-01 to REGION-04, PERSIST-01, IMPACT-01, ASSY-01, ASSY-02, DEPLOY-01, DEPLOY-02, TIME-03, TIME-04, SAT-01, RMAP-5, DEMO-1 to DEMO-6. Superseded: see the table. Added the `planned` status and launcher-recorded transitions, the Level and Tiers columns, and the generated Ready and active list.
- 2026-12-15: DEMO-1 done, on the requester's attestation from manual testing during VEH-02 acceptance and earlier REND-04 testing; evidence and known limitations recorded in its Artifacts cell. No scope or dependency changes.
- 2026-12-15: Scheduled spacecraft aesthetics. New: REND-07 (exhaust and thruster effects, after CTRL-01), REND-08 (spacecraft visual polish, phase 4) and REND-09 (atmospheric entry effects, phase 6, coarse; added to RMAP-5's scope). Separate nodes, not extra criteria on CTRL-01, the CRAFT nodes or WORLD-05, because those are on the path to DEMO-2, DEMO-4 or DEMO-6 and the demonstrations must not wait for cosmetics. No existing dependency, level or tier changed.
- 2026-12-15: New: BODY-02 (celestial body rotation, phase 2, after BODY-01, CORE-03 and FLY-01). A separate node so that FLY-01's scope does not change and DEMO-2 does not wait for it. V0: rotation is a stateless function of astronomical time over frames already verified at V1 by CORE-03. No existing node, dependency, level or tier changed.
- 2026-12-15: BODY-02 tightened on the requester's decision, before planning: constant-rate rotation stays, including the Moon's optical libration, and celestial rendering consumes a body's orientation at a given universe time instead of the constant-rate formula. No dependency, level or tier changed.
- 2026-12-16: New: REND-10 (physically realistic celestial lighting and atmospheric rendering, phase 2, after BODY-02) on the requester's request. A separate node so that BODY-02's scope does not change and DEMO-2 does not wait for it; no gate depends on it. No existing node, dependency, level or tier changed.
- 2026-12-17: DEMO-2 done, on the requester's attestation that it was checked as part of CTRL-01; evidence recorded in its Artifacts cell. No scope or dependency changes.
- 2026-12-17: Recorded long-term orbital-physics and navigation compatibility in architecture §15 and the roadmap ownership guidance. CORE-04/07 specify trajectory-oriented prediction and event boundaries; CORE-05 requires state continuity at patched-conic transitions; REGION/DEPLOY note future reference-trajectory and station-criteria compatibility; SOL-06 investigates restricted three-body dynamics before broader N-body; DATA-01/STAR-01 leave room for moving and multiple stellar systems. No nodes, dependencies or critical-path features were added; deferred implementations remain deferred.
- 2026-12-18: New: VEH-03 (craft culling fix, phase 3, after VEH-02 and REGION-01) on the requester's request, for defect 1 of REGION-01's report. V0: a rendering bounds fix, covered by a GameTest and requester review. No gate depends on it. No existing node, dependency, level or tier changed.
- 2026-12-18: New: VEH-04 (craft rider culling fix, phase 3, after VEH-03) on the requester's request, for the rider flicker seen during VEH-03's high-speed check. V0: a client rendering fix, covered by a development test and a check by hand. No gate depends on it. No existing node, dependency, level or tier changed.
- 2026-12-18: New: REND-11 (spacecraft audio, phase 2, after CTRL-01) on the requester's request; nothing on the roadmap covered sound. Realistic vacuum acoustics (sound heard only aboard the craft). No gate depends on it. No existing node, dependency, level or tier changed.
- 2026-12-20: Added the shared per-world event schedule to CORE-07's text and "Done when". CORE-04's planning found that no node owned it: CORE-07 covered only stateless searches, while TIME-02 and IMPACT-01 both need the schedule and DR-001 decision 9 requires one shared predictor. CORE-07 stays V1; no dependency edges changed, since both consumers already depend on it.
- 2026-12-21: New: CORE-11 (exact-time propagation, phase 3, V1), and CORE-07 `blocked` until it is done, by [DR-002](decisions/DR-002-exact-time-propagation.md): the loss of part of the microsecond is fixed at its source instead of being described by CORE-07's CR-1 and CR-2. CORE-07's dependency on CORE-11 is recorded in its Status cell, not as an edge, because check R5 rejects a started node, `blocked` included, with an unfinished dependency; add the edge when CORE-11 is done or R5 changes. New: PLAT-06 (second part of the engineering audit, research; gates nothing). From the first part ([DR-003](decisions/DR-003-engineering-audit.md)): PERSIST-01, REGION-03 and RMAP-5 gained criteria. No existing dependency, level or tier changed.
- 2026-12-21: On the requester's decision: CORE-07 depends on CORE-11 as an edge, now that check R5 lets a `blocked` node wait for an unfinished dependency (the launcher then refuses sessions on it). TIME-02 depends on IMPACT-01, which now owns connecting craft to CORE-07's provider and event schedule ([DR-003](decisions/DR-003-engineering-audit.md), finding 6): DR-001 decision 8 forbids passing through craft or planets during warp. Warp therefore also waits for IMPACT-01's dependencies (REGION-04 and what it needs). No level or tier changed.
- 2026-12-21: New: CTRL-02 (creative fuel commands, phase 2, V0, after CTRL-01 and UI-02) on the requester's request: set a craft's fuel, and infinite fuel. No gate depends on it. No existing node, dependency, level or tier changed.
- 2026-12-21: CORE-11's "Done when" now lets it change `KeplerPropagator`, on the requester's decision during its planning: spans that end much closer to the body than they started lose precision inside the propagator ([DR-002](decisions/DR-002-exact-time-propagation.md), Amendment). CORE-01's contract is unchanged. The claim is limited to instants at least half a body radius from the centre. No dependency, level or tier changed.
- 2026-12-22: CORE-07 back to `in-progress`: CORE-11 is accepted. Its planner first replaces CR-1 and CR-2 as listed in [DR-002](decisions/DR-002-exact-time-propagation.md). No scope, dependency, level or tier changed.
- 2026-12-22: CORE-07's and IMPACT-01's "Done when" now state the limit of CORE-07's approved CR-3: crossings may be omitted deep inside a body or once accuracy is no longer guaranteed. IMPACT-01 must say what happens to impacts there. No dependency, level or tier changed.
- 2026-12-23: New: CORE-12 (acceptance suite repair, phase 3, V1, after CORE-01, CORE-06 and CORE-11) on the requester's request. CORE-11 superseded CORE-06's coasting statements and listed the affected assertions, but the suite was not changed, so `./gradlew build` fails on `main`. It also covers CORE-01's failing `PerformanceMeasurementTest`, on the requester's decision; V1 rather than V2 because no accuracy case or held-out case changes. No gate depends on it. No existing node, dependency, level or tier changed.
- 2026-12-23: New: CORE-13 (propagator fixes, phase 3, V1, after CORE-01, CORE-11 and CORE-12) on the requester's request, for findings 2, 4 and 5 of the PLAT-06 audit, which the requester wants fixed even where the game is unaffected today. For finding 4 the requester chose to fix the precision rather than allow a looser limit, as the audit had proposed. From findings 7 and 8, DEPLOY-01 and REND-08 each gained a criterion. No gate depends on CORE-13. No existing dependency, level or tier changed.
- 2026-12-23: PERSIST-01 gained two criteria from findings 1 and 3 of the PLAT-06 audit, on the requester's decision. No dependency, level or tier changed.
- 2026-12-23: New: SPACE-02 (weightless items and experience orbs, phase 1, V0, after SPACE-01) on the requester's request, from finding 7 of the PLAT-06 audit. DEPLOY-01's criterion from that finding now covers only falling blocks, mobs and other entities. No gate depends on SPACE-02. No existing dependency, level or tier changed.
- 2026-12-23: New: SPACE-03 (spacesuit movement, phase 1, V0, after SPACE-02) on the requester's request. SPACE-02 states that players' own movement is unchanged in it. SYS-04 records the requester's direction on unsuited exposure to vacuum, for RMAP-1 to detail. No gate depends on SPACE-03. No existing dependency, level or tier changed.
- 2026-12-23: SPACE-02 widened on the requester's decision, before planning: from items and experience orbs to everything but players in `spacemod:space`, including falling blocks, with velocity kept; exec tier small to standard. DEPLOY-01's weightlessness criterion is removed because SPACE-02 now covers it. No dependency or level changed.
- 2026-12-23: On the requester's decision, weightless movement applies to every player who is not flying, not only suited ones. New: SPACE-04 (unsuited movement, phase 1, V0, after SPACE-02) and SPACE-05 (recovering items after a death in space, phase 1, V1, after SPACE-03 and PERSIST-01). SPACE-03 now depends on SPACE-04 instead of SPACE-02, and its momentum and grabbing criteria moved there. No rescue command is added. Death from vacuum stays in SYS-04. No gate depends on these nodes, and no level or tier of an existing node changed.
- 2026-12-23: New: CORE-14 (long-duration coasting accuracy, phase 5, V1, after CORE-07, CORE-11, CORE-13 and PERSIST-01) on the requester's request; TIME-02 depends on it, because warp exposes the drift. Planning evidence, to be reproduced: worst position error after 1,000 years, 30-day re-anchoring against one calculation from the saved state: Earth 400 km 67 m against 0.18 m; Earth 400 × 35,786 km 110 against 0.28; geostationary 18 against 0.09; Moon 100 km 3 against 0.03; Sun 1 au 700 against 0.83. After 100 years re-anchoring gave 0.25 to 8 m and one calculation under 0.1 m. From an uncommitted probe (200 random orbits per case, the engine on `main`, a 31-digit reference); eccentricities above about 0.72 and hyperbolas were not measured. STAR-01's row gained the interstellar precision questions its design must settle; it stays coarse, and architecture §5 now mentions deep-space origins. CORE-13 is unchanged. No existing level or tier changed.
- 2026-12-23: New: REND-12 (main engine bell artifacts, phase 2, V0, after REND-07) on the requester's request: the white ring at the throat and the flashing from far away seen during REND-05. REND-06 depends on it, so that distant drawing does not ship with the flashing. No existing level or tier changed.
- 2026-12-23: CORE-14 tightened on the requester's decision, before planning: the error of bound orbits must not grow with elapsed time, saved states are not periodically re-anchored, and the saved clock's limit rises to at least 100,000 years. The method stays the planner's choice. No dependency, level or tier changed.
- 2026-12-23: New, both on the requester's request: REND-13 (distant structure rendering, phase 4, V0, after REND-06, DEPLOY-01 and REGION-04, the last because REGION-04 builds the structure record it draws from), which takes up the gap REGION-03's plan (D10) left for the roadmap, since REND-06 covers only craft; and REND-14 (sharper Earth and Moon surface maps, phase 2, V0, after REND-10). No gate depends on either. No existing node, dependency, level or tier changed.
- 2026-12-23: From REGION-03's accepted record, on the requester's request. IMPACT-01's description no longer ties slow contact to a shared region (record §8). DEPLOY-01 now depends on REGION-04, which builds the anchoring it tests. DEPLOY-01, the first node where players build in space by hand (REGION-04 tests anchoring with command-placed blocks), requires its planner to settle with the requester how structures are started, including an item for empty space; no node was added for the item. No level or tier changed.
- 2026-12-23: RMAP-5 done, approved by the requester: phase 6 is detailed from the [RMAP-5 record](decisions/RMAP-5-planetary-missions.md). Detailed: WORLD-01 (now a prototype), WORLD-02, WORLD-04, WORLD-05, CRAFT-05 (no longer needs ASSY-02; uses the placeholder), CORE-05, CORE-09, REND-09. New: BODY-03 (DR-003 finding 7), FLY-02 (finding 8), CORE-15, UI-04, CRAFT-08 (stage separation, which no node owned although the superseded table said so). CORE-08 is limited to one central body and stays ready. DEMO-6 keeps DEMO-4 and DEMO-5 as dependencies on the requester's decision, although it does not need every node behind them. Launches run at normal speed; `/tick` speeds up testing. REGION-04, IMPACT-01, ASSY-02, CRAFT-02, CRAFT-03, CORE-14, CORE-08 and UI-03 gained criteria. No level or tier of a detailed node changed.
- 2026-12-24: New: SPACE-06 (source velocity, phase 1, V0, after SPACE-02 and REGION-04) on the requester's report; SPACE-05 now depends on it, so that a body drifts by the same definition. REGION-04 makes craft move within their region, so SPACE-02's speeds (R6: the player's movement is not added; R7: at most 0.02) are now relative to the region, and what a moving craft's occupants throw or release is left behind. Minecraft adds a shooter's known movement to some shots only (not crossbows, fishing rods, fireworks or mobs' shots), drops its vertical part for a shooter counted as on the ground, gets nothing from a craft, and does not convert it at a transfer. Rejected: leaving it (a craft moving faster than 6 m/s in its region outruns its own thrown item); a patch per item type in SPACE-02 (misses other mods, and the node is done); guessing a source when an entity enters the world (block drops have none, and shots and reloaded things would be counted twice); adding it to REGION-04, whose acceptance must not wait and whose R4 already keeps the state of what is in flight through a transfer. One definition of source velocity, exposed where possible through Minecraft's own known movement, is the intended shape; the planner decides the hooks. V0 rather than V1: REGION-04 verifies transfers, and a wrong starting velocity is seen at once and loses no saved state. REGION-04 and the demonstrations do not wait for it.
- 2026-12-25: REND-06 now depends on REGION-04, on the requester's request after its planning session found that the work needs it: drawing a craft outside the viewer's region, and handing over to its entity, only exists once regions do. REND-06 is `blocked` until REGION-04 is done and resumes at `planning`. No level or tier changed.
- 2026-12-26: ASSY-02 now depends on REGION-04, on the requester's request after its planning session found that its draft is written against REGION-04's contract (universe file `Format` 2, regions, things saved in the universe file) and rewrites craft code that REGION-04 changes. ASSY-02 is `blocked` until REGION-04 is done and resumes at `planning`. No level or tier changed.
- 2026-12-27: New: CORE-16 (wider powered-flight range, phase 7 solar system, V1, after CORE-06, CORE-08 and CORE-14) on the requester's request, for the fix CORE-08 CR-1 deferred. SOL-01 now depends on it, so it is done before solar-system bodies exist; RMAP-3 keeps that ordering if it replaces SOL-01. It waits for CORE-08 because it also lifts the limit CORE-08 R4 states. No existing level or tier changed.
- 2026-12-27: REND-06 and ASSY-02 unblocked on the requester's request, now that REGION-04 is done: both return to `planning`. No dependency, level or tier changed.
- 2026-12-29: New: WORLD-06 (optional crossing without a craft, phase 6, V1, after WORLD-04 and SPACE-04) on the requester's direction: a server setting, off by default, lets players reach space by elytra, creative flight or other means. No gate depends on it; WORLD-01 and WORLD-04 are unchanged.
- 2026-12-29: New: PLAT-07 (reusable in-game test sessions, phase 3, V0, after PLAT-02 and REGION-04) on the requester's request: seven nodes each carry their own copy or rewrite of the scripted server, clients, simulated players, overlay and recorder. No node depends on it, so nothing waits; REND-06 and WORLD-01 finish with the sessions they have.
- 2026-12-29: New: CORE-17 (repair of stale server suites, phase 3, V1, after CORE-14 and REGION-04) on the requester's request. REGION-04 superseded PERSIST-01 statements without updating the suites that assert them, so `persist01Test` and `core14ServerTest` fail on `main` (found by BODY-03's verification, R002). No existing node, dependency, level or tier changed.
- 2026-12-29: BODY-03 now depends on CORE-17 and is blocked until it is done: the requester rejected the exception proposed in BODY-03 CR-1, so its criterion 7 stands. No other node, dependency, level or tier changed.
- 2026-12-29: On the requester's request, the open points of the [CORE-08 cause review](decisions/CORE-08-cause-review.md) are assigned to later nodes: CORE-16 (the 100 m limit, undiagnosed failures, code simplification), STAR-01 (precision of the stored state) and API-01 (precision before the types become public). No node, dependency, level or tier changed.
- 2026-12-29: On the requester's request, the findings of the [WORLD-01 report](decisions/WORLD-01-surface-to-space.md) are carried into WORLD-02, WORLD-04, WORLD-05, CRAFT-05, CORE-09 and REND-14, and the requester adopted its [launch site and landing decision](decisions/WORLD-01-launch-site-and-landing.md). CRAFT-05 now depends on WORLD-01 (done), whose flight changes it reuses. New: REND-15 (craft seen from the ground beyond Minecraft's range, phase 6, V0, after REND-06 and WORLD-04), since REND-06 covers space alone; no gate depends on it. No existing level or tier changed.
- 2026-12-30: BODY-03 unblocked to `in-progress` on the requester's request: CORE-17 is done. No other node, dependency, level or tier changed.
- 2026-12-30: New: REGION-05 (one time for a floating player's position, phase 3, V1, after REGION-04), from the proposal in REND-06's ExecPlan, on the requester's request. REND-06 depends on it and is `blocked`, resuming at `in-progress` with its spec and approval unchanged: its R3 cannot be met for a floating viewer while a transfer reads their position at two times, and its CR-1, which changed only the drawing, was rejected after a prototype showed no effect. Fixed at the source rather than as an exception in REND-06. DEMO-3, which depends on REND-06, waits with it. No existing level or tier changed.
- 2026-12-31: New: CORE-18 (repair of one failing case of PERSIST-01's suite, phase 3, V1, after PERSIST-01 and REGION-04) on the requester's request. The case fails on `main` as well as on CORE-08 candidate C10, so it blocks CORE-08's full run (CORE-08 report R007); whether suite or product is wrong is not yet known, hence advanced tiers. No existing node, dependency, status, level or tier changed, and no full-run exemption was added.
- 2026-12-31: New: REGION-06 (precise places within a region far from a body, phase 3, V1, after REGION-04) on the requester's request, from the evidence of CORE-18's planning. SOL-01 now depends on it, so it is done before solar-system bodies exist; RMAP-3 keeps that ordering if it replaces SOL-01. CORE-08 and CORE-18 do not depend on it. No existing status, level or tier changed.
- 2026-12-31: DEPLOY-01 rescoped on the requester's direction, after a review of how craft and stations physically exist: from deploying into an anchored region to whether people can work aboard a craft under thrust, and whether separately launched craft can meet, touch and join. The regions of REGION-04 are kept. A craft at rest in its own region is tried first; Sable is tried only if needed, because it would be a complex dependency whose defects the project does not control. Plan tier advanced to frontier, since the result is costly to reverse once ASSY-02 has saved player-built craft. ASSY-02 now depends on DEPLOY-01 and is `blocked`, resuming at `planning`: its draft retires a craft's ID on disassembly and refuses the space dimension. The discussion of how structures are started in empty space moves unchanged from DEPLOY-01 to DEPLOY-02, whose scope is revised from the result. ORB-03, ORB-04 and REND-08 already wait for DEPLOY-01 through DEPLOY-02, and REND-13 directly. The vision and DR-001 are unchanged until the requester approves the record DEPLOY-01 proposes. New: UI-05 (target display) and DEMO-7 (rescue), phase 3; no other node depends on them.
- 2026-12-31: ORB-01 widened from rendezvous tools to the whole navigation computer (the block, one interface for every destination, and detection by beacons and sensors) on the requester's request, instead of three new nodes, from UI-05's planning. UI-03 now depends on UI-05 and puts its map in the same interface, so that two are not built. Added rule 8 (few, coherent nodes), also on the requester's request. No status, level or tier changed.
- 2026-12-31: IND-03 merged into IND-04 under rule 8 on the requester's request; IND-04 takes over its dependency on CORE-08. No status, level or tier changed.
- 2026-12-31: New: UI-06 (navigation computer screen with several marked targets, phase 5, V0, after UI-05) on the requester's request, from the UI-05 window check. Not merged with UI-03 (rule 8): it needs no trajectories or planning, is useful in DEMO-7 before the map exists, and the map and planner are a large node already. UI-03 now depends on UI-06 instead of UI-05 and puts its map in that screen, so that it is built once. No status, level or tier of an existing node changed.
