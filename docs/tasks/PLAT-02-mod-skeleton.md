# PLAT-02: Mod skeleton and build boundaries

Roadmap node: **PLAT-02** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for PLAT-02 ("the mod starts in a development client and a dedicated server; one GameTest runs headlessly from Gradle; a build check fails if `core` imports game classes") and do not loosen it.

## Contract documents

None.

## Objective

Give the project a Minecraft mod that starts, with a build that keeps the simulation core independent of the game ([architecture §1 and §2](../architecture.md#1-binding-constraints)). Later nodes (SPACE-01, VEH-01, PLAT-03) build on it. The mod has no gameplay yet.

## Platform

As decided by [PLAT-01](../decisions/PLAT-01-platform-target.md):

| Area | Version |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268 |
| Java | 21 |
| Gradle | the repository wrapper, 9.9.4 |
| ModDevGradle | 2.0.150 |

## Requirements

### R1. Layout

The build is a Gradle multi-project with the existing `core` project and one NeoForge mod project, `mod`. No other production project is added.

### R2. Mod identity

| Property | Value |
| --- | --- |
| Mod ID | `spacemod` |
| Display name | Space Mod |
| License | All Rights Reserved |

`spacemod` is a **temporary** ID. The requester intends to replace it before any public release. Until then, no compatibility of saved worlds or configuration files is promised across a change of ID. The rename is not part of this node.

### R3. Core boundary

`core` must not use game code. "Game code" means the Java packages `net.minecraft`, `net.neoforged` and `com.mojang`, the artifacts that provide them, and the `mod` project.

- `./gradlew build` and `./gradlew :core:check` fail if any Java source of `core`, in any source set, references a game package, or if `core` declares or resolves a dependency on a game artifact or on `mod`.
- The failure output names the offending source file or dependency.
- A mention in a comment does not count as a reference.
- `./gradlew :core:build` runs no task of `mod` and needs no Minecraft or NeoForge game artifacts.

### R4. Development client

`./gradlew :mod:runClient` reaches the Minecraft title screen, and the mod list shows Space Mod with ID `spacemod`.

### R5. Dedicated server

`./gradlew :mod:runServer` starts a dedicated server that finishes loading with the mod loaded, logs that Space Mod loaded, and can be stopped cleanly with exit code 0.

### R6. GameTest

`./gradlew :mod:runGameTestServer` runs without a window or any interaction and:

- runs at least one GameTest belonging to the mod;
- exits with code 0 when all required tests pass;
- fails when a required test fails;
- fails, or otherwise does not report success, when no test runs.

### R7. Standalone

R4 to R6 need no third-party gameplay mod, and the mod declares no required dependency other than Minecraft and NeoForge.

### R8. Existing build behaviour

The existing tasks of `core` keep working, and the optional inclusion of `acceptance` in `settings.gradle.kts` is unchanged.

## Acceptance criteria

The level is V0: the candidate's development tests and evidence, plus the requester's review. There is no independent suite.

- R1 to R3 and R5 to R8 are shown in the candidate's evidence, with the commands run and their results.
- The evidence shows the R3 check failing on a deliberately added source reference and on a deliberately added dependency, and passing again once each is removed.
- The evidence shows the R6 command failing on a deliberately failing test and when no test runs, and passing once restored.
- R4 is checked by hand by the requester before accepting, because agent sessions cannot open a window. The candidate gives the exact command. An implementer that could not run the client says so and does not claim R4.
- Workarounds needed only because of a restricted agent environment are listed, and none is committed as part of the build.

## Out of scope

- The mod embedding or calling `core`, and the astronomical clock (PLAT-03).
- Dimensions, blocks, items, entities, rendering or any other gameplay content.
- Renaming the mod ID.
- Continuous integration, publishing and release packaging.
- A second Minecraft version or loader (PLAT-05).
- Optional-mod integrations and their test matrix (PLAT-04, INT nodes).

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-14 | First version. | Planning. Mod ID and license chosen by the requester. |
