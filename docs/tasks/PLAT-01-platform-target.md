# PLAT-01 — Revalidate the platform target

Roadmap node: **PLAT-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `research`.

Requirements in this document are **binding** unless they are marked **provisional**. This specification tightens the roadmap's "Done when" for PLAT-01 ("decision record confirms or changes the target with evidence"). It does not loosen it.

## Objective

Before any game-facing code is written, confirm or replace the working platform direction in [architecture.md §2](../architecture.md#2-initial-platform-direction), using evidence gathered on a recorded date:

| Area | Current working choice |
| --- | --- |
| Primary game target | Minecraft 1.21.1 / NeoForge |
| Toolchain | Java 21, Gradle wrapper (the repository uses Gradle 9.9.4), ModDevGradle |
| Secondary port candidate | Minecraft 26.1.2 / NeoForge (assumed by PLAT-05) |

The aim, as stated in architecture §2 and vision "Standalone and interoperable", is broad practical compatibility with mature industrial modpacks and low recurring porting cost, not support for every game version.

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
- Standard resource interfaces: for 1.21.1 these are `IItemHandler`, `IFluidHandler` and `IEnergyStorage`. State whether they exist on each candidate, or what replaces them, and summarise any change in meaning that affects how resource exchange is translated at the platform boundary (architecture §7).

**Representative mods**

The representative mods are Create, Mekanism, Applied Energistics 2, Immersive Engineering and CC: Tweaked. For each mod on each candidate, record:

- whether a NeoForge build exists;
- its version and channel (release, beta or alpha);
- its release date;
- the source (project page, repository or Maven coordinates).

Also record broad signals of how widely each candidate version is used: for example, modpack counts or download share on Modrinth and CurseForge. Give the source and date for each figure, and treat them as indicators, not exact measures.

**Non-binding context for MOVE-01**

Note which existing moving-block projects have releases on the shortlisted versions. This is research input for MOVE-01 only. It does not make any of them a dependency, and it does not affect the decision rules.

## Provenance

- Every factual claim names its source (URL or artifact coordinates) and the date it was accessed.
- The record keeps observed facts, inferences and assumptions clearly apart.
- Do not claim support for any version or integration that has not been tested (architecture §1 and §9). A release existing is evidence that it is available, not that it is compatible.

## Decision rules

1. The **primary target** is the candidate where the most of the five representative mods have stable (release-channel) NeoForge builds and the toolchain smoke test passes.
2. Break ties, or near-ties, on how long the ecosystem is expected to last on that version and on the expected porting cost. State the reasoning.
3. If no candidate covers all five mods with stable builds, state the gap for each mod and justify the trade-off chosen. Beta builds may count toward coverage only if the record says so explicitly and explains why.
4. Also name a **secondary port candidate** for PLAT-05. It may differ from 26.1.2. Choose it so the port experiment exposes real version differences (architecture §8), and explain the choice.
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

The decision record must list the edits the decision implies. The PLAT-01 implementer makes them as follows:

- Update `docs/architecture.md` §2 (target, JDK, build tooling, secondary candidate and their status) and §7 (the names of the standard resource interfaces on the chosen target) to match the decision.
- If the secondary candidate is not 26.1.2, or the evidence changes any dependency, propose the roadmap change: the PLAT-05 title and any edge or node change. Make it as its own change to `docs/roadmap.md`, with a changelog entry, as roadmap rule 6 requires.

## Acceptance criteria

The requester reviews the work. There are no code acceptance tests. The node is accepted when:

- `docs/decisions/PLAT-01-platform-target.md` exists and covers every required evidence item for each shortlisted candidate, or explains why an item is missing;
- every excluded candidate has a reason;
- every factual claim names a dated source;
- the primary target and secondary port candidate are named, and the decision rules were visibly applied;
- the smoke-prototype results can be reproduced by someone else from the recorded commands and versions;
- `docs/architecture.md` matches the decision, and any roadmap change is proposed or made as described above.

## Out of scope

- The production module layout, build skeleton and boundary enforcement (PLAT-02).
- Any mod code that is merged (PLAT-03).
- Running the representative mods together, or any game tests (PLAT-04).
- Moving-block evaluation (MOVE-01 onward).
- Other loaders and versions older than 1.21.1.

## Open questions for planning

- Whether to prefer a newer version with thinner mod coverage today but a longer expected lifetime over a mature version that is closer to the end of its life. Decision rule 2 governs this, but planning should propose how to weigh it.
- How far beta mod builds may count toward coverage (decision rule 3).
