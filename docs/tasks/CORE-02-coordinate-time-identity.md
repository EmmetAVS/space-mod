# CORE-02: Coordinate, time and identity conventions

Roadmap node: **CORE-02** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `design`.

Verification level: review

Requirements in this document are binding. They tighten the roadmap's "Done when" for CORE-02 and do not loosen it. They say what the decision record must settle, not which conventions it chooses; the choices are proposed in the ExecPlan and reviewed by the requester.

## Contract documents

None.

## Objective

Later nodes (CORE-03, CORE-04, CORE-06, BODY-01, REND-04, REND-05, REGION-01) must be able to exchange positions, velocities, times and object references without each inventing its own meaning for them. This node records those meanings in `docs/decisions/CORE-02-coordinate-time-identity.md`.

## Requirements

### R1. Frames

The record defines the astronomical inertial, body-fixed, local-region, ship-local and native Minecraft frames. For each it states the origin, the axes and their handedness, and how position **and velocity** convert to the frame it connects to. It is precise enough that CORE-03 can implement the transforms without choosing a convention.

### R2. Units

It states the units of every quantity the frames and the clock use, and every conversion at the Minecraft boundary.

### R3. Time and the authoritative clock

It states how an astronomical instant is represented, and who owns and advances the one authoritative clock. It states what happens to that clock when the game is paused or frozen, when the tick rate changes, while the server is stopped, and when Minecraft's day time changes (commands, sleeping).

### R4. Identity

It states which objects have stable identities, their format, who assigns them, what they survive, and whether they can be reused.

### R5. Decisions and hypotheses

Every convention is marked as a **decision** or a **hypothesis**. Each hypothesis names the node that tests it (REGION-01 or REGION-02 unless another is named) and an observation that would refute it. Nothing that depends on an untested hypothesis is presented as decided.

### R6. Consistency

The record is consistent with CORE-01's approved contract, [DR-001](../decisions/DR-001-revised-product-direction.md) and [architecture.md](../architecture.md), and changes none of CORE-01's requirements. It states what CORE-01's supported operating range implies for later nodes that hold states over time.

### R7. Evidence

Claims about how Minecraft 1.21.1 / NeoForge behaves name the class or method they were read from, or are marked unverified. Numeric examples can be recomputed from the record alone.

### R8. Size and links

The record is short (about 250 lines at most). `docs/architecture.md` points to it wherever it settles what the architecture left to CORE-02.

## Acceptance criteria

The level is `review`: the requester reviews the record and the candidate's summary. There is no independent suite. R1 to R8 are the checklist, and the candidate's message says where the record meets each.

## Out of scope

- Any code, including transform types (CORE-03) and the clock (PLAT-03).
- Region allocation, merging, splitting and interaction criteria (REGION-01 to REGION-03).
- Body constants and on-rails motion (BODY-01), prediction and events (CORE-04), warp rules (TIME-02 to TIME-04).
- Persistence schemas (PERSIST-01) and the relation between surfaces and space (WORLD-01).

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-14 | First version. | Planning. |
