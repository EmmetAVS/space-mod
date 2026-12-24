# REGION-03: Local-region architecture decision

Roadmap node: **REGION-03** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `design`.

Verification level: review

Requirements in this document are binding. They tighten the roadmap's "Done when" for REGION-03 and do not loosen it. They say what the decision record must settle, not which design it chooses. The design is proposed in the node's ExecPlan, which the requester reviews together with this spec.

## Contract documents

None.

## Objective

Craft that meet in space must share a patch of Minecraft, and craft that part must not. [REGION-01](../decisions/REGION-01-shared-moving-region.md), [REGION-02](../decisions/REGION-02-region-convergence.md) and [REND-05](../decisions/REND-05-distant-craft-rendering.md) tried this in prototypes and left recommendations that partly disagree, because each was made before the next one's results and before PERSIST-01 gave craft saved records. This node makes the decisions in `docs/decisions/REGION-03-local-regions.md`, so that REGION-04, REND-06, IMPACT-01, DEPLOY-01 and TIME-03 can be specified against one record.

## Terms

- **Region:** the correspondence of CORE-02 §6 between a native anchor in `spacemod:space` and an astronomical origin `O(t)`. A **flight region** follows craft in flight; an **anchored region** holds blocks, which never move in it.
- **Structure:** blocks standing in the space dimension with an orbit: a deployed station, a building site or a single block.
- **Transfer:** a change of the region, anchor or origin by which something's native position is computed.
- **View distance:** the server's, in chunks: 2 to 32, and changeable while the server runs.

## Requirements

### R1. Allocation

The record states when a region comes to exist, for whom, where its anchor is put, and when it is reclaimed. It covers craft with nobody near them, craft that are not orbiting, and players in the space dimension who belong to no region.

### R2. Interaction criteria

The record states when two things come to share a region and when they stop. It gives a rule for each of separation, size, projected motion, acceleration and capacity, or says why that one needs no rule. Every distance threshold is a formula in the server's view distance, or is shown not to depend on it. The rule is shown to work at view distances 2, 10 and 32, and the record says what happens when the view distance changes during play. A pair whose distance stays constant never changes region merely because the direction between them turns.

### R3. Transfers

The record states one procedure, or says why more are needed, for merging, splitting, recentring, joining and leaving. It never makes the server thread wait for chunks. For each step it says what a player could see and which prototype result shows it is not seen. It states what a restart or a killed server process during a transfer leaves behind, given PERSIST-01's saved records.

### R4. Origin and mapping

The reference origin can be any trajectory under CORE-04's contract, evaluated at the same instant as the occupants. The mapping uses its position and velocity. The record says how occupants about different central bodies are treated. Rotating axes are excluded unless prototype evidence requires them, and the record cites that evidence either way.

### R5. Identity

The record states what identifies a region, which regions are saved, which region survives a merge and which group keeps it in a split, and in what order changes due in the same tick are made. It confirms that craft identity and astronomical state are never changed by a transfer.

### R6. Players and other things in a region

The record covers seated players, unseated players (including where they are after a transfer, a disconnection and a restart, and where their sky comes from), other entities, and placed blocks.

Players can build in space as they do on Earth: a block can be placed wherever a region is, and stays in orbit where it was built, across departures and restarts. The record says what another player experiences whose course leads to a structure, finished or being built, with or without its builder present: seeing it from afar, arriving, passing and hitting it. It says what happens where two structures come close to each other, and what the dimension's height limits. It allows structures several kilometres wide, along which a player sees the planet from where they stand. Nothing a player builds or leaves behind is deleted for the region manager's convenience. Where Minecraft makes the seamless behaviour impossible, the record says so.

### R7. Which collision path owns which event

The record assigns every kind of contact among craft, deployed stations, bodies, players and other entities to exactly one path. The assignment does not depend on whether a chunk is loaded, who is online, the view distance or the warp rate. The record says how the paths together resolve each event exactly once, and what bounds it places on IMPACT-01's choices.

### R8. Hypotheses

The record says, for each local-region hypothesis of `docs/architecture.md` §5 and for CORE-02's H1 to H8 and CORE-04's HD, whether it is confirmed, replaced or still open, with the evidence. Whatever the decision relies on that no prototype has shown is marked as a hypothesis, with the node that tests it, an observation that would refute it, and what to do then. No such fallback may lose a player's blocks or items.

### R9. Evidence and alternatives

Each decision cites the prototype result, study or source code behind it, and the conditions under which that was obtained. Where the record departs from a prototype's recommendation it says so and why. Rejected alternatives are listed with reasons. Each constant says whether it is derived, measured or chosen, and what would be affected by changing it later. `prototypes/REGION-03/` can be re-run from the repository and its stated results repeat.

### R10. Consequences

The record lists, for each of REGION-04, REND-06, IMPACT-01, DEPLOY-01, TIME-03, SYS-04 and ASSY-02, what it must do or test because of these decisions, and which statements of accepted specs REGION-04's spec will have to supersede. It does not edit the roadmap; if a roadmap row should change, the candidate's message says so.

### R11. Documents

The record is consistent with DR-001 and with the approved contracts of CORE-02, CORE-04, CORE-07 and PERSIST-01, except for what "Supersedes" lists here and what R10 leaves to REGION-04. It is at most about 300 lines. `docs/architecture.md` is brought into line with it: §5 (hypotheses replaced by decisions), §7 (local interaction and collision), §9 (what a restart preserves of regions) and §14 (the open decision removed).

## Acceptance criteria

The level is `review`: the requester reviews the record and the candidate's summary. There is no independent suite. R1 to R11 are the checklist, and the candidate's message says where the record meets each.

## Out of scope

- Production code in `core` or `mod`. The study under `prototypes/REGION-03/` is allowed as evidence.
- The region manager, its saved format and its tests (REGION-04); drawing (REND-06).
- What a collision does, and how a candidate is confirmed (IMPACT-01).
- Whether anchored regions work, and station attitude (DEPLOY-01); docking (ORB-03); suits and spacewalks (SYS-04).

## Supersedes

- `docs/decisions/CORE-02-coordinate-time-identity.md`: §8, "Regions have an identity only if H7 holds"
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §9, hypotheses H1 to H7, each confirmed or replaced in REGION-03's decision record

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-23 | First version. | Planning. |
| 2026-12-23 | Before approval: building in space and meeting structures (terms, R6); no lost property (R6, R8); no waiting on the server thread (R3); the origin of each constant (R9). | Requester's review of the first draft. |
| 2026-12-23 | Before approval: structures several kilometres wide, with the view from the player's own place (R6). | Requester's question on the second draft. |
