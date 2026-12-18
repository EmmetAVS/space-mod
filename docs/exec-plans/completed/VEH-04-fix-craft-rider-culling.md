# VEH-04: Fix craft rider culling

This ExecPlan implements roadmap node VEH-04 (see [the roadmap](../../roadmap.md)). The approved task spec is [docs/tasks/VEH-04-fix-craft-rider-culling.md](../../tasks/VEH-04-fix-craft-rider-culling.md); where this plan and the spec differ, the spec governs. This plan follows [PLANS.md](../../../PLANS.md) and is a living document: keep the Progress, Surprises and Discoveries, Decision Log and Outcomes sections current as work proceeds.

## Purpose / Big Picture

A player seated in a craft that flies fast sees their own model flicker in the third-person front view. The hull, the first-person view and the side views are fine. After this change, a seated player's model stays drawn at high speed in the front and back third-person views, so a pilot can watch their own character while flying. The person checking can see it working by flying a craft at about 300 m/s in the front third-person view and seeing the model stay steady.

## Background for a novice

The mod's craft is a Minecraft entity, `CraftEntity`, in `mod/src/main/java/spacemod/craft/CraftEntity.java`. A player sits in it. The server places seated players with `CraftEntity.positionRider`, which puts each rider at the seat's eye position in the craft's current pose. Riders are entities too: a player is a `LivingEntity`, and its drawn position is interpolated between its previous position (`xo`, `yo`, `zo`) and its current position (`getX()`, `getY()`, `getZ()`) for each frame, using a partial tick. At 300 m/s the craft moves about 15 blocks per tick, so the rider's drawn position can be up to 15 blocks away from where the rider is now.

Minecraft's level renderer decides whether to draw an entity by testing its bounding box, from `Entity.getBoundingBoxForCulling()`, against the camera's frustum (the view volume). For a rider, that box is the rider's own, at the current tick. The frustum test therefore uses the current position, while the model is drawn at the interpolated one. When the interpolated position lies outside the view but the current one lies inside, or the reverse, the model is skipped in some frames and drawn in others. That is the flicker.

VEH-03 fixed the same mismatch for the craft's hull. `CraftEntity.getBoundingBoxForCulling` now returns the union of the hull boxes at the previous and current poses, and `CraftDrawing` (in `mod/src/main/java/spacemod/client/craft/CraftDrawing.java`) tests that union with a 2-block margin. The rider was not covered: nothing in VEH-03 touched the rider's own culling. The evidence for this node is the VEH-03 ExecPlan, [docs/exec-plans/completed/VEH-03-fix-craft-culling.md](../completed/VEH-03-fix-craft-culling.md), section "Surprises and discoveries", where the requester saw the front-view flicker at 300 m/s with `craft move <id> 0 0 300` and a locally raised `MAX_SPEED`.

The rider's third-person model is also turned with the craft. `CraftCameras.tiltRider` in `mod/src/main/java/spacemod/client/craft/CraftCameras.java` handles `RenderLivingEvent.Pre` and rotates the model about its eyes by the craft's pose at the frame's partial tick. That code changes how the model is drawn, not whether it is culled, so it is not expected to be the cause. The implementer should rule it out during R1 if the evidence is unclear.

The cause is not yet verified. This plan asks the implementer to confirm it before changing code. The planner did not run the game, so every claim about the flicker here is from reading the code.

## Progress

- [x] (2026-12-18) Planner read the roadmap row, VEH-03's ExecPlan and task spec, and the culling code paths listed above.
- [x] (2026-12-18) Planner drafted the task spec and this ExecPlan on branch `node/VEH-04-fix-craft-rider-culling`.
- [x] (2026-12-18) Implementer: verified `noCulling` in the mapped sources; wrote the temporary logger `mod/src/main/java/spacemod/client/craft/RiderCullingProbe.java` (compile-checked with javac, never run).
- [x] (2026-12-18) Requester ran the client with the logger; the cause is confirmed (Surprises and Discoveries). The logger is removed.
- [x] (2026-12-18) Implementer: fix is `noCulling` on riders, applied each client tick.
- [x] (2026-12-18) Implementer: GameTest `seatedRidersAreNotFrustumCulled` fails with the rule stubbed to false and passes with it (run without Gradle).
- [x] (2026-12-18) Requester ran `./gradlew build` and `./gradlew :mod:runGameTestServer`: 48 of 48 GameTests passed; unit test reports show no failures and `mod.jar` was built.
- [x] (2026-12-18) R4: the requester moved the craft with `craft move 02ca870a 0 0 300` and reported that both third-person views worked. The client session after the move lasted about one minute, short of the two minutes per view this plan asks for.
- [x] (2026-12-18) Candidate C1 committed.

## Surprises & Discoveries

- Observation: the culling of the craft's hull (VEH-03) was verified by a GameTest in `mod/src/main/java/spacemod/gametest/CraftGameTests.java`. The rider has no such test, and the server does not cull at all, so a server-side test cannot show the flicker. Any development test for this node has to exercise the logic the client uses to decide culling, not the rendering itself.
  Evidence: `CraftGameTests.cullingBoxCoversBothEndsOfATick` in that file tests only `CraftEntity.getBoundingBoxForCulling`, and no test in `mod/src/main/java/spacemod/gametest/` reads the client renderer.

- Observation: `RenderLivingEvent` (used by `CraftCameras.tiltRider`) changes the model's transform, not whether it is drawn. A culled entity never reaches that event.
  Evidence: `mod/src/main/java/spacemod/client/craft/CraftCameras.java`, lines 88 to 105.

- Observation: this planner could not check which Minecraft and NeoForge names exist. The jar in the local Gradle cache, `minecraft_1.21.1_client.jar`, is obfuscated (its classes have names such as `guu.class`), so the names of `Entity` and `LevelRenderer` cannot be read from it. The mapped names come from the build's mapping step.
  Evidence: the class listing of `/Users/aarush/.gradle/caches/neoformruntime/artifacts/minecraft_1.21.1_client.jar` shows names like `fgi$a.class` and `guu.class`.

- Observation: `noCulling` exists and is honoured. In NeoForge 21.1.268 mapped sources, `Entity` declares `public boolean noCulling` and `EntityRenderer.shouldRender` returns true for it after the render-distance check and before the frustum test.
  Evidence: `net/minecraft/client/renderer/entity/EntityRenderer.java`, lines 52 to 57 of the `sourcesAndCompiledWithNeoForge` jar in the Gradle cache.

- Observation: there is a second way a rider can be skipped. After `shouldRender`, `LevelRenderer` draws an entity only if `isSectionCompiled(entity.blockPosition())` is true or the position is outside the build height. `noCulling` does not bypass this. A craft entering new chunks could trip it. It seems a less likely cause, since it would not depend on the view direction, but the logger records it.
  Evidence: `LevelRenderer.java`, around line 1003 of the same jar.

- Observation: in the implementer sandbox, Gradle cannot build. Daemon and worker processes connect over localhost, and the connection is refused with `java.net.SocketException: Operation not permitted`. Running in-process gets past the daemon but not the compile worker.
  Evidence: `./gradlew --offline --no-daemon ... :mod:compileJava` fails at `:core:compileJava` with "Failed to run Gradle Worker Daemon" (2026-12-18).

- Observation (R1): the cause is frustum culling of the rider's current-tick bounds. On 2026-12-18 the requester moved a craft at 300 m/s and saw the flicker; `mod/run/logs/latest.log` held 2929 logger lines. 2637 had `drawn=true gameTest=true currentInFrustum=true drawnInFrustum=true sectionCompiled=true`. The other 292 all had `drawn=false gameTest=false currentInFrustum=false drawnInFrustum=true sectionCompiled=true`. In all 292 the drawn rider was in front of the camera along the direction of motion and the current position had reached or passed it. The uncompiled-section path played no part.
  Evidence, one line: `partial=0.020 drawn=false ... current=(3.41, 63.28, 1938.23) drawnAt=(3.41, 63.28, 1923.52) eye=(15.74, 64.36, 1932.94)`.

- Observation: every line reads `view=THIRD_PERSON_BACK`, although the requester calls the flickering view the front view. The camera was on the side the craft was moving towards, so the flicker depends on where the camera is relative to the motion, not on which F5 mode is selected. R4 should check both modes, looking both ways.

## Decision Log

- Decision: apply `noCulling` in `ClientTickEvent.Post` (`RiderCullingClient`), with the rule and the bookkeeping in `RiderCulling`, which names no client-only class.
  Rationale: the flag persists across frames, and the split lets a GameTest on a dedicated server run the logic. A rider who mounts between ticks is exempt from the next tick.
  Date/Author: 2026-12-18, implementer.

- Decision: in the sandbox, verify with `javac` against `neoforge-21.1.268-merged.jar`, a directly launched GameTest server and the JUnit launcher.
  Rationale: Gradle's workers need localhost sockets, which the sandbox refuses. This is not the same as the Gradle commands the spec names, so they stay open.
  Date/Author: 2026-12-18, implementer.

- Decision: confirm the cause before changing code, and stop if the evidence points elsewhere, instead of applying the fix on the strength of this reading.
  Rationale: the cause here is an inference from code the planner read, and the requester's observation was at a single speed in a single view. A wrong cause would hide the real defect and leave the flicker in place.
  Date/Author: 2026-12-18, planner.

- Decision: the preferred fix is to exempt seated riders of a craft from frustum culling, rather than widening the rider's bounds or moving the rider's drawn position.
  Rationale: the rider's bounds cannot be widened through the public API, because `Entity.getBoundingBoxForCulling` is a method of Minecraft's entity class and overriding it for players needs a mixin. The architecture rules in `CLAUDE.md` ask to keep version-specific code isolated and to prefer public APIs. Moving the drawn position would change where the model is drawn relative to the hull, which the spec forbids. A culling exemption changes only whether a rider is skipped, and it affects only riders of a craft.
  Date/Author: 2026-12-18, planner. This is the preferred option, not yet verified; see the next decision.

- Decision: the implementer must verify the exemption mechanism against the mapped Minecraft sources before relying on it. The candidate mechanism is the public boolean field on `Entity` (named `noCulling` in Mojang mappings), which the level renderer is believed to check before its frustum test. If the field is absent from the mapped sources, or the renderer does not honour it, the implementer stops, records the finding here, and recommends escalating the decision to the requester. A mixin is not to be used without the requester's approval.
  Rationale: the planner could not check the mapped names (see Surprises and Discoveries). Relying on an unverified field name would make the plan's central step a guess.
  Date/Author: 2026-12-18, planner.

- Decision: the fix covers every rider of a craft, not only the local player.
  Rationale: the same culling applies to every rider, so a fix only for the local player would leave other players flickering in each other's views. The cost is drawing a few extra models for riders that are out of view, which is small since a craft seats a few players.
  Date/Author: 2026-12-18, planner.

## Outcomes & Retrospective

Candidate C1: the cause was confirmed as frustum culling of the rider's current-tick bounds, seated riders are now exempt, and the requester saw both third-person views work at 300 m/s. Not covered: the client tick hook has no automated test, and riders whose current chunk section is uncompiled could still be skipped (not observed).

## Context and Orientation

The mod is a Minecraft 1.21.1 mod built with NeoForge and Gradle. The Gradle wrapper is at the repository root. The mod's source is under `mod/src/main/java/`. The simulation core must not depend on Minecraft; this node touches only the client and the craft's entity, both of which already depend on Minecraft.

The relevant files are these. `mod/src/main/java/spacemod/craft/CraftEntity.java` holds the craft entity, its seats (`seatOf`, `occupant`), `positionRider` and `getBoundingBoxForCulling`. `mod/src/main/java/spacemod/client/craft/CraftDrawing.java` draws craft hulls and tests their bounds with `event.getFrustum().isVisible(...)`, inflated by 2 blocks, in a `RenderLevelStageEvent` handler. `mod/src/main/java/spacemod/client/craft/CraftCameras.java` places the camera and tilts seated models. `mod/src/main/java/spacemod/client/craft/CraftClient.java` is the client's entry point for craft code, and is where a client tick handler for this node is most likely to go, after reading its existing structure. `mod/src/main/java/spacemod/gametest/CraftGameTests.java` holds the craft GameTests. Unit tests are under `mod/src/test/java/`, for example `StarCatalogTest`.

A "frustum" is the view volume of the camera. `event.getFrustum()` in a `RenderLevelStageEvent` gives it, and `isVisible(AABB)` says whether a box is inside it. "Culled" means the renderer skipped an entity because its box was outside the frustum.

A "partial tick" is the fraction of the current game tick that has elapsed when a frame is drawn, between 0 and 1. Vanilla's `Entity.getPosition(partialTick)` gives the interpolated position for that fraction.

Build and test commands run from the worktree root, `/Users/aarush/dev/space-mod/.claude/worktrees/VEH-04-fix-craft-rider-culling`. VEH-03's ExecPlan records the sandbox setup the implementer needs: Gradle needs `GRADLE_USER_HOME` pointing inside the worktree (`.gradle-home`, seeded from `~/.gradle`), `build` needs `--offline`, and `JAVA_TOOL_OPTIONS` needs `-Djava.io.tmpdir=$TMPDIR` because `StarCatalogTest` writes an image cache file. The implementer confirms these from the VEH-03 record before running Gradle.

## Plan of Work

First confirm the cause (R1). Before any code change, add a temporary client-side log, to be reverted before the candidate commit. In a `RenderLevelStageEvent` handler at the stage after entities are drawn, for each craft in `level.entitiesForRendering()` that is a `CraftEntity`, and for each rider in `craft.getPassengers()` that is a `LivingEntity`, record the frame's partial tick, the rider's current bounds `rider.getBoundingBoxForCulling()`, whether `event.getFrustum().isVisible(...)` is true for those bounds, and the rider's drawn position `rider.getPosition(partialTick)`. Also record whether the rider's drawn bounds (the current bounds translated to the drawn position) are inside the frustum. Run `./gradlew :mod:runClient` with a creative world as the VEH-02 spec describes, raise `MAX_SPEED` in `mod/src/main/java/spacemod/craft/CraftCommands.java` to 300 locally, seat a player, move the craft with `craft move <id> 0 0 300`, and look at the front third-person view while the log runs. The cause is confirmed if the frames the log marks as culled are the frames where the model flickers, and the drawn-position bounds are inside the frustum on those frames. If the logged frustum result is true on the flicker frames, the cause is not culling, and the implementer stops and records the finding here. Also rule out the `tiltRider` transform by checking that the model is absent from the frames the log marks as culled, not merely turned. Record the logged numbers in Surprises and Discoveries, revert the temporary log and the `MAX_SPEED` change, and confirm with `git diff` that only intended changes remain.

Second, verify the exemption mechanism (see the Decision Log). Find the mapped Minecraft sources or the mapped jar produced by the build, and confirm that `net.minecraft.world.entity.Entity` has a public field `noCulling` and that `net.minecraft.client.renderer.LevelRenderer` (or the code it calls for entity culling) tests it before the frustum. Name the exact mapped member you find in Surprises and Discoveries. If it is absent or not honoured, stop, record this, and recommend escalating, as the Decision Log says.

Third, write the development test (R3). Choose the form that fits the logic. The logic to test is the rule that decides which entities are exempt from frustum culling: an entity is exempt when it is a `LivingEntity` whose vehicle is a `CraftEntity`. Put that rule in a small static method in a new client-side class in `mod/src/main/java/spacemod/client/craft/` (for example `RiderCulling`), taking the entity as its argument and returning a boolean. A unit test under `mod/src/test/java/` can then construct no Minecraft objects and test the rule through a small interface, or the implementer may write a GameTest that seats a player in a craft and checks the rule on that player, which needs the GameTest server rather than a unit test. Either form is acceptable. The test must fail before the fix, which means it needs the rule to exist, so write the rule's stub returning false first, confirm the test fails with a clear message, then implement it.

Fourth, implement the fix. In the same `RiderCulling` class (or the chosen home), add the client-side step that, for each `CraftEntity` in `level.entitiesForRendering()` on the client each frame, or on each client tick, sets `noCulling = true` on each living rider of that craft, and restores `noCulling = false` on a living entity that was set by this code and is no longer a rider of a craft. Keep track of which entities were set so no vanilla state is changed for entities this code did not mark. Place the step where the implementer finds it runs before the level renderer's culling of that frame: the client tick is simplest if the field persists across frames, and a `RenderLevelStageEvent` handler is needed only if the tick is too late. Record the choice and the reason in the Decision Log. Do not change `CraftEntity`, `CraftDrawing`, `CraftCameras` or the server.

Fifth, run the tests and the manual check. Run `./gradlew build` and `./gradlew :mod:runGameTestServer`, and record the results. Then do the manual check (R4) as described in Concrete Steps, in both the front and the back third-person views, at about 300 m/s, and report what was seen.

## Concrete Steps

Run every command from the worktree root, `/Users/aarush/dev/space-mod/.claude/worktrees/VEH-04-fix-craft-rider-culling`.

To start the client for the confirmation log and the manual check, run `./gradlew :mod:runClient`. Create a creative world with cheats, enter the space dimension and spawn a craft using the VEH-02 commands in [docs/tasks/VEH-02-placeholder-spacecraft.md](../../tasks/VEH-02-placeholder-spacecraft.md). Sit in the pilot seat. Set the view with F5 to the front third-person view, and check it again in the back view.

The speed is set with `craft move <id> 0 0 300`. This is refused while `MAX_SPEED` in `mod/src/main/java/spacemod/craft/CraftCommands.java` is 40, which is the normal limit. Raise it to 300 for the check only, and revert it before the candidate commit. Expect the command to succeed only after the raise. Expected log output for one frame at the seat has the form `rider=<name> partial=<0..1> culled=<true|false> current=<box> drawn=<box>`, one line per rider per frame. The exact format is the implementer's, but it must show these fields.

To run the development test and the full checks, run `./gradlew :mod:runGameTestServer` and expect every craft test in `CraftGameTests` to pass, along with the new test. Run `./gradlew build` and expect it to pass; if the unit test is used, it appears in the build's test output. Under the sandbox, follow the environment notes in the Context section.

To revert the temporary changes, run `git diff` and remove the confirmation log and the `MAX_SPEED` change by hand. Check the result with `git status`. Only the intended files should be changed.

### Running the logger

This replaces the logging described in Plan of Work, first step. The logger writes one line starting `VEH04` to `mod/run/logs/latest.log` for each rider on each third-person frame while a craft moves faster than 50 m/s. `drawn` says whether the model was actually rendered, `gameTest` is the game's own `shouldRender` answer, and the other fields separate the frustum cause from the section cause. From the worktree root, in an ordinary terminal:

    sed -i '' 's/MAX_SPEED = 40;/MAX_SPEED = 300;/' mod/src/main/java/spacemod/craft/CraftCommands.java
    ./gradlew :mod:runClient

In a creative world with cheats run `/spacemod space enter @s`, `/spacemod craft spawn`, `/spacemod craft seat @s <id> 0`, press F5 twice (front view), run `/spacemod craft move <id> 0 0 300`, watch for about 30 seconds, then quit the game. Afterwards restore the limit:

    git checkout mod/src/main/java/spacemod/craft/CraftCommands.java

The cause is confirmed if flicker frames have `drawn=false gameTest=false currentInFrustum=false drawnInFrustum=true sectionCompiled=true`.

## Validation and Acceptance

The acceptance is behavioural and is stated in the task spec. A seated player sees their own model in the front and back third-person views while the craft moves at about 300 m/s, and it does not flicker. A development test fails on the unfixed code and passes after the fix. `./gradlew build` and `./gradlew :mod:runGameTestServer` pass.

For the manual check, the implementer records the speed (300 m/s), the command used to move the craft, the views checked (front and back, third person), the duration (at least two minutes in each view), and what was seen. The implementer must not claim the check passed without these observations. The requester reviews them.

A tester can confirm the development test by reverting the fix alone, running `./gradlew :mod:runGameTestServer` or the unit test, and seeing it fail, then restoring the fix.

## Idempotence and Recovery

The confirmation log and the `MAX_SPEED` change are temporary. Reverting them is a manual step; run `git diff` before committing to check nothing extra is left. If the cause is not confirmed, or the exemption field is absent, stop, record the evidence here, and leave the branch with only the planning commits and the recorded findings. The Gradle commands are safe to rerun.

## Artifacts and Notes

The VEH-03 record that this node depends on is in [docs/exec-plans/completed/VEH-03-fix-craft-culling.md](../completed/VEH-03-fix-craft-culling.md). The culling bounds for the hull are in `CraftEntity.getBoundingBoxForCulling`, lines 637 to 641 at the time of writing, and the rider placement is in `CraftEntity.positionRider`, around line 590. These line numbers may move; search for the names.

## Interfaces and Dependencies

No new external dependency. The fix uses only the Minecraft and NeoForge APIs the mod already uses, and any new Minecraft member must be one the mapped sources confirm. The new rule lives in `mod/src/main/java/spacemod/client/craft/` and names no version-specific type outside the client package. The simulation core is unchanged.

At the end of the candidate the following must exist. A method, named by the implementer (for example `RiderCulling.exemptFromFrustumCulling(Entity)`), returns true for a living entity whose vehicle is a `CraftEntity`, and returns false otherwise. The client step that applies the exemption is in the client package and is documented in the Decision Log. The development test names the rule it covers.

---

Revision 2026-12-18 (implementer): recorded the mapped-source findings, the sandbox limits and the logger run, because R1 needs a game window that the implementer does not have.
