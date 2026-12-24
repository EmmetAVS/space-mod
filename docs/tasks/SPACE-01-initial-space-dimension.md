# SPACE-01: Space dimension and debug entry

> **Superseded in part by [REGION-04](REGION-04-local-region-manager.md), in force once that node is `done`:** R4, "No mod code forces, pre-generates or keeps chunks in the space dimension"; R8, "The mod stores no extra world data for this; vanilla player data is enough".

Roadmap node: **SPACE-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for SPACE-01 ("players enter and leave the dimension by command; no chunks are generated beyond those players occupy; it survives restart") and do not loosen it.

## Contract documents

None.

## Objective

Give the mod one shared, empty dimension in which later nodes place spacecraft, regions and celestial rendering ([architecture §3 and §5](../architecture.md), [DR-001](../decisions/DR-001-revised-product-direction.md)). The dimension has no terrain, no vanilla sky and no weather. A debug command moves players in and out of it. The dimension contains no gameplay beyond that.

## Platform

As set by [PLAT-02](PLAT-02-mod-skeleton.md): Minecraft 1.21.1, NeoForge 21.1.268, Java 21, the repository Gradle wrapper, mod ID `spacemod`. The mod declares no required dependency other than Minecraft and NeoForge.

## Requirements

### R1. Dimension identity and loading

The mod registers one dimension, `spacemod:space`, through its own data (dimension and dimension-type JSON under `mod/src/main/resources/data/spacemod/`). The server loads it on every start, with or without players in it. There is exactly one space dimension; no per-player or per-craft dimension is created.

### R2. No terrain

Every block position in the space dimension reads as air, in every chunk the server generates there. The mod places no blocks, structures or features there. The dimension has no surface.

### R3. No vanilla sky, no weather

- The space dimension has no sun, moon, vanilla stars, vanilla clouds or vanilla sky dome in the client. The sky is plain black. Star and body rendering is REND-04's work and is not part of this node.
- No rain, snow or thunder occurs in the space dimension.

### R4. Chunk loading

The space dimension has no spawn chunks and no forced chunks. Chunks there exist only because a player's normal view or ticket needs them. No mod code forces, pre-generates or keeps chunks in the space dimension. The overworld's behaviour is unchanged.

### R5. Enter command

`/spacemod space enter <targets>` moves each target player into `spacemod:space` at the fixed entry point (x 0.5, y 64.0, z 0.5). It requires permission level 2 (or the server console). It reports how many players were moved. A target already in the space dimension is moved to the entry point again.

### R6. Leave command

`/spacemod space leave <targets>` moves each target player that is in `spacemod:space` to the overworld's shared spawn position (`ServerLevel.getSharedSpawnPos()` of the overworld). It requires permission level 2 (or the server console). Targets not in the space dimension are left where they are, and the command reports how many were moved; it does not fail.

### R7. Weightlessness

While a player is in the space dimension, gravity does not pull that player (the player's gravity attribute is zero). When the player leaves the space dimension, the modifier is removed and the normal gravity applies. The modifier is applied on arrival in the space dimension and when a player logs in there. It is never left on a player who is outside the space dimension, including after a restart.

This is a decision of this node ([ExecPlan decision log](../exec-plans/active/SPACE-01-initial-space-dimension.md)): without it a player falls to the bottom of a dimension that has no floor.

### R8. Persistence

A player who is in the space dimension when the server stops is in it again after the server starts, and the space dimension is the same (no terrain, no sky, no weather). The mod stores no extra world data for this; vanilla player data is enough.

### R9. Standalone and boundary

R1 to R8 need no third-party gameplay mod. `core` is not changed, and `./gradlew :core:check` and `./gradlew build` keep passing the boundary check of PLAT-02.

### R10. Scope of the debug command

The command is a debug tool. It is not a player-facing progression mechanism, and it does not change craft, vehicle or region state.

## Acceptance criteria

The level is V0: the candidate's development tests and evidence, plus the requester's review. There is no independent suite.

- R1, R2, R4, R5, R6 and R7 are covered by game tests in the mod's main source set, run by `./gradlew :mod:runGameTestServer`, which must exit 0 and report at least one completed test with none failing.
- `./gradlew :core:check` and `./gradlew build` pass on the candidate.
- `./gradlew :mod:runServer -PsmokeStop` starts and stops with exit code 0, and its log shows the space dimension loaded.
- The candidate's evidence states the commands run and their results, and states for R3 (sky and weather) and R8 (restart) what was checked and how. Those two are checked by the requester (below) because agent sessions cannot open a window or keep a player session across a restart.
- The requester checks in a development client (`./gradlew :mod:runClient`), before accepting:
  - the sky in `spacemod:space` is plain black, with no sun, moon, stars or clouds;
  - `/spacemod space enter` and `/spacemod space leave` move the player, and leaving returns to the overworld;
  - in the space dimension the player does not fall;
  - no rain or thunder appears in the space dimension;
  - after the server is stopped while the player is in the space dimension and restarted, the player is still there, with no terrain.
- Workarounds needed only because of a restricted agent environment are listed in the candidate's evidence, and none is committed as part of the build.

## Out of scope

- Celestial bodies, stars or any sky drawing (REND-04).
- Spacecraft, seats, cockpit views and craft movement (VEH-01, VEH-02).
- Regions, origin recentring, chunk allocation per region (REGION-*).
- Players entering space by any means other than the debug command (no portals, no progression).
- Any other dimension, including planetary surfaces.
- Renaming the mod ID, and anything in `core`.

## Known limitations accepted by this spec

- The entry point is fixed. Nothing is saved per player except what vanilla saves.
- Weightlessness is a placeholder for a dimension with no floor. It is not a physical model of orbit.
- Mobs cannot spawn here in practice because no block surface exists; this is not separately enforced or tested.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-14 | First version. | Planning. Decisions on weightlessness, leave destination and command names are recorded in the ExecPlan for the requester to confirm at approval. |
