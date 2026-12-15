# PLAT-01 — Revalidate the platform target

Roadmap node: **PLAT-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `research`.

Verification level: review

Requirements in this document are **binding** unless they are marked **provisional**. This specification tightens the roadmap's "Done when" for PLAT-01 ("decision record confirms or changes the target with evidence"). It does not loosen it.

## Contract documents

None.

## Objective

Before PLAT-02 creates the mod project, confirm or replace the working platform direction in [architecture.md §2](../architecture.md#2-platform-direction), using evidence gathered on a recorded date:

| Area | Current working choice |
| --- | --- |
| Primary game target | Minecraft 1.21.1 / NeoForge |
| Toolchain | Java 21, Gradle wrapper (the repository uses Gradle 9.9.4), ModDevGradle |
| Second version | Deferred; not a prerequisite for initial gameplay (PLAT-05 is in coarse phase 7) |

The aim is broad practical compatibility with mature industrial modpacks on a long-lived modding target with low recurring porting cost (vision, "Standalone and interoperable" and "Original, maintainable implementation"), not support for every game version.

This node also names a candidate for the later second-version port. It is evidence for PLAT-05, not a commitment to support a second version ([DR-001](../decisions/DR-001-revised-product-direction.md)).

The output is a decision record, `docs/decisions/PLAT-01-platform-target.md`. It follows [docs/decisions/README.md](../decisions/README.md): context, options considered, evidence, decision, rejected alternatives and consequences. Supporting material, such as raw survey tables, may go in further files that start with `PLAT-01-`.

## Candidate set

- The candidates are every Minecraft Java Edition version from 1.21.1 onward that has a NeoForge release of any kind on the evidence date. State for each one whether its NeoForge release is stable or beta.
- The record may cut this down to a shortlist before collecting the full evidence below. Each excluded version needs a reason, backed by evidence (for example, "no NeoForge release of the representative mods").
- Other loaders (Fabric, Forge, Quilt) and versions older than 1.21.1 are out of scope.

## Evidence required

Collect the following for each shortlisted candidate. If an item cannot be found, record that and say what was searched.

**Platform and toolchain**

- NeoForge: latest version, release channel (stable or beta), the date of the latest release and how often releases have come recently.
- The JDK version the game and NeoForge need.
- The ModDevGradle version that supports the candidate, the Gradle versions that ModDevGradle version supports, and whether it works with the repository's Gradle 9.9.4 wrapper. If it does not, name the closest Gradle version that does.
- Standard resource interfaces: for 1.21.1 these are `IItemHandler`, `IFluidHandler` and `IEnergyStorage`. State whether they exist on each candidate, or what replaces them, and summarise any change in meaning that affects how resource exchange is translated at the platform boundary (architecture §11).

**Representative mods**

The representative mods are Create, Mekanism, Applied Energistics 2, Immersive Engineering and CC: Tweaked. For each mod on each candidate, record:

- whether a NeoForge build exists;
- its version and channel (release, beta or alpha);
- its release date;
- the source (project page, repository or Maven coordinates).

Also record broad signals of how widely each candidate version is used: for example, modpack counts or download share on Modrinth and CurseForge. Give the source and date for each figure, and treat them as indicators, not exact measures.

**Non-binding context for VEH-01**

Note which existing moving-block and aircraft mods have releases on the shortlisted versions. VEH-01 studies Create contraptions and one aircraft mod as references (architecture §6). This is research input for VEH-01 only. It does not make any of them a dependency, and it does not affect the decision rules.

## Provenance

- Every factual claim names its source (URL or artifact coordinates) and the date it was accessed.
- The record keeps observed facts, inferences and assumptions clearly apart.
- Do not claim support for any version or integration that has not been tested (architecture §1 and §12). A release existing is evidence that it is available, not that it is compatible.

## Decision rules

1. The **primary target** is the candidate where the most of the five representative mods have stable (release-channel) NeoForge builds and the toolchain smoke test passes.
2. Break ties, or near-ties, on how long the ecosystem is expected to last on that version and on the expected porting cost. State the reasoning.
3. If no candidate covers all five mods with stable builds, state the gap for each mod and justify the trade-off chosen. Beta builds may count toward coverage only if the record says so explicitly and explains why.
4. Also name a **secondary port candidate** for PLAT-05. No version is assumed in advance. Choose it so the port experiment exposes real version differences, and explain the choice. Naming it does not schedule the port or claim support for that version.
5. List the options considered and rejected, with the reasons.

## Toolchain smoke prototype

This is a throw-away prototype. It is never merged into `main` or into any production module. It lives outside `core/`, for example in a scratch directory or a separate throw-away branch. PLAT-02 designs the real module layout.

On the chosen primary target, using the repository's Gradle 9.9.4 wrapper (or, if the evidence shows it is incompatible, the closest compatible version, stated as a finding) and the required JDK, a minimal ModDevGradle project must:

1. resolve its dependencies;
2. compile one trivial mod class;
3. start a dedicated development server headlessly until it has fully loaded, then stop it cleanly.

The decision record must contain:

- the exact commands, operating system, JDK, Gradle, ModDevGradle and NeoForge versions used;
- a log excerpt or summary showing that each step worked;
- every workaround needed.

If any step fails, record what failed and how that affects the decision. A failure is a finding, not a reason to drop the requirement.

Running the same smoke test on the secondary candidate is welcome but not required.

Because this node builds a prototype, it needs an ExecPlan (roadmap, "Artifacts by node type").

## Consequences to record and apply

The decision record must list the edits the decision implies. The PLAT-01 implementer handles them as follows:

- Update `docs/architecture.md` §2 (game target, JDK, build tooling, their status, and the secondary port candidate in the "Second version, other loaders" row, which stays deferred) and §11 (the names of the standard resource interfaces on the chosen target) to match the decision.
- If the decision or the evidence changes the roadmap (for example the PLAT-01 title, or a node's scope or dependencies), write the exact edit, with its changelog entry, in the record as a proposal. The requester applies it in a roadmap session.

## Acceptance criteria

The requester reviews the work. There are no code acceptance tests. The node is accepted when:

- `docs/decisions/PLAT-01-platform-target.md` exists and covers every required evidence item for each shortlisted candidate, or explains why an item is missing;
- every excluded candidate has a reason;
- every factual claim names a dated source;
- the primary target and secondary port candidate are named, and the decision rules were visibly applied;
- the smoke-prototype results can be reproduced by someone else from the recorded commands and versions;
- `docs/architecture.md` matches the decision, and any roadmap change is proposed as described above.

## Out of scope

- The production module layout, build skeleton, boundary enforcement and first GameTest (PLAT-02).
- Any mod code that is merged (PLAT-02 onward).
- Running the representative mods together, or any game tests (PLAT-04 and the INT nodes).
- The second-version port itself (PLAT-05).
- Vehicle representation, assembly and deployment (VEH-01, ASSY-01, DEPLOY-01).
- Other loaders and versions older than 1.21.1.

## Open questions for planning

- Whether to prefer a newer version with thinner mod coverage today but a longer expected lifetime over a mature version that is closer to the end of its life. Decision rule 2 governs this, but planning should propose how to weigh it.
- How far beta mod builds may count toward coverage (decision rule 3).
