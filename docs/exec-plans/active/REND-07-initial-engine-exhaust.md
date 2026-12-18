# REND-07: Add synchronized main-exhaust and directional thruster effects

This ExecPlan implements roadmap node **REND-07** ([roadmap](../../roadmap.md)). It is a living document governed by [PLANS.md](../../../PLANS.md). The approved [REND-07 task spec](../../tasks/REND-07-initial-engine-exhaust.md) is the contract. Read this plan from top to bottom; it contains the repository context and implementation sequence needed to restart the work.

## Purpose / Big Picture

After this change, the placeholder spacecraft looks as though it is burning without changing where it moves or how it flies. If the synchronized engine state says the main engine is actually firing, exhaust streams from the rear and turns with the spacecraft. Holding pitch, yaw or roll makes visible thruster effects match the direction of the server's attitude command, and passengers and outside observers use the same synchronized state.

The user-visible proof is a running craft: idle and cutoff have no exhaust, enabled idle and zero throttle have no exhaust, a real burn has exhaust, and steering shows recognizable directional effects while the hull turns. Dedicated-server validation proves no client rendering API is needed on the server.

## Progress

- [x] (2026-12-17) Recover repository state and the CTRL-01 synchronized telemetry contract.
- [x] (2026-12-17) Draft the REND-07 task spec and this implementation ExecPlan.
- [x] (2026-12-18) Add a Minecraft-independent effect-state and emitter-mapping module with unit tests.
- [x] (2026-12-18) Integrate the mapping into the existing client craft drawing/particle path.
- [x] (2026-12-18) Add unit coverage for synchronized state and pose transformation.
- [x] (2026-12-18) Run build and server smoke validation, add candidate evidence and stop for requester review.
- [x] (2026-12-18) C10: replaced the shell-mesh plume with a ray-marched one, corrected the jet mapping, added off-screen preview sheets and an in-game capture run.
- [ ] Requester runs the capture and the CTRL-01 style visual check in game.

## Surprises & Discoveries

- Observation: CTRL-01 already publishes `FlightTelemetry` inside the existing synchronized `ORBIT` entity data and exposes fuel, throttle, engine enabled, actual thrusting and craft-local applied steering.
  Evidence: `mod/src/main/java/spacemod/craft/FlightTelemetry.java` and `CraftEntity.publishOrbit` in `CraftEntity.java` use the nested `Flight` compound tag.
- Observation: The craft renderer is a custom entity mesh drawn from `CraftDrawing` at the `AFTER_ENTITIES` and `AFTER_TRANSLUCENT_BLOCKS` stages, with the entity's interpolated pose.
  Evidence: `mod/src/main/java/spacemod/client/craft/CraftDrawing.java` draws `CraftMesh` for the same interpolated `CraftPose` used by the craft.
- Observation: The placeholder is 7 × 5 × 13 blocks, with low-corner origin and local `+z` at the nose; its centre is `(3.5, 2.5, 6.5)`.
  Evidence: `mod/src/main/java/spacemod/craft/CraftDesign.java`.
- Observation: No existing particle helper is present for the craft.
  Evidence: A repository search found no `ParticleTypes`, `addParticle`, or craft particle implementation under `mod/src/main/java`.
- Observation: Up to C9, yaw and roll used the same two jets, pitch jets sat amidships rather than at nose and tail (contrary to R4), the pitch jet pushed the wrong way, the bell of a craft that had never fired glowed red, and the "solid" hardware was drawn additively.
  Evidence: `CraftEffects.from` and `CraftDrawing.emitEffects` at commit c666155.
- Observation: The sandbox blocks the macOS window server (`glfwInit` hangs), so the game cannot be run by the implementing agent. An off-screen CGL context on Apple's software renderer works.
- Observation: That software renderer dropped proxy-box triangles with vertices behind the camera, so plumes vanished at close range in the preview.

## Decision Log

- Decision: Derive every effect's active state from `FlightTelemetry.thrusting` or `FlightTelemetry.appliedSteering`; never from key mapping or fuel alone.
  Rationale: The contract makes the server-observed state authoritative and prevents passenger/camera/key intent from changing a visible effect.
  Date/Author: 2026-12-17 / planner.
- Decision: Place the mapping in a client-independent module under `mod/src/main/java/spacemod/craft/` or `core/src/main/java` so unit tests do not need a Minecraft client.
  Rationale: This lets the state-to-emitter mapping be tested headlessly and makes it usable without loading client rendering classes.
  Date/Author: 2026-12-17 / planner.
- Decision: Reuse the existing entity synchronized tag and add no rendering packet or server particle class.
  Rationale: CTRL-01 already gives all required state to late trackers and passengers, and REND-07 does not need a second authority channel.
  Date/Author: 2026-12-17 / planner.
- Decision: Use vanilla Minecraft smoke particles or small emissive quads in the client renderer, with no third-party rendering dependency.
  Rationale: It keeps the dedicated server boundary and the placeholder scope simple while still giving recognisable effects.
  Date/Author: 2026-12-17 / planner.
- Decision: Implement a shared `EmitterPose` mapping that consumes the craft's native low-corner pose and transforms local origins/directions with the same `Quat.apply` convention as the hull.
  Rationale: Main exhaust and directional effects must follow the same yaw/pitch/roll as the mesh instead of using separate fixed world vectors.
  Date/Author: 2026-12-17 / planner.
- Decision: Integrate the gas along the view ray in a fragment shader (`shaders/core/craft_plume.fsh`) instead of drawing shaded shells. It is drawn as a screen rectangle that writes the depth of the volume's entry point, and it clips rays at the hull box.
  Rationale: Shells showed facets and edges and changed look with the view angle. A screen rectangle needs no clipping and no inside/outside case. Screen blending stops it clipping to white over a sunlit planet.
  Date/Author: 2026-12-18 / implementer.
- Decision: Each rotation command fires a couple: pitch at nose and tail on top and bottom, yaw at nose and tail on the sides, roll amidships near the side edges of top and bottom. All twelve nozzles are always visible as solid hardware.
  Rationale: R4, and the jets shown are the ones that would make the commanded turn. This supersedes the earlier single-emitter mapping.
  Date/Author: 2026-12-18 / implementer.
- Decision: Shapes (`Plume`), nozzle geometry and shader are shared by the mod and `:mod:effectPreview`; the preview's hull and backdrop are stand-ins. `EffectCapture` photographs the real renderer in game, substituting flight readings on the client, and is inert without `-Dspacemod.capture`.
  Rationale: The requester asked for a repeatable visual workflow; the preview runs where no window can open, the capture checks integration with the game.
  Date/Author: 2026-12-18 / implementer.
- Visual testing workflow: run `./gradlew :mod:effectPreview` (sheets in `mod/build/effect-preview/`: throttle, angles, distance, jets, combined; `-Psheet=<name>` for one; a few minutes for all), inspect, change, repeat. Then `./gradlew :mod:runEffectCapture` from a desktop session (screenshots in `mod/run/capture/screenshots/`).

## Outcomes & Retrospective

Implemented a Minecraft-independent `CraftEffects` mapping plus client particle emission in `CraftDrawing`. Exhaust derives only from synchronized `FlightTelemetry.thrusting`; directional emitters derive only from `appliedSteering` axis signs. Emission uses the partial-tick `CraftPose` and the existing low-corner convention. No server control, physics, persistence or network payload was added.

Validated:
- focused `CraftEffectsTest`: pass
- `./gradlew build`: pass
- `./gradlew :mod:runGameTestServer`: 46/46 GameTests passed
- `./gradlew :mod:runServer -PsmokeStop`: pass, with `spacemod:space` loaded and clean shutdown

Requester visual review in client(s) remains pending. No game window was opened in this validation session.
C10 (2026-12-18): preview sheets show a soft expanding plume with a bright core that holds up from all sheet viewpoints and from 12 to 200 blocks. The requester then ran the in-game capture: it completed, and the screenshots inspected (burn and turn, behind, 12 blocks) show the shader, blending and hull occlusion working; the passenger view out of a side window shows no effect in frame, so effects seen through glass remain unchecked. The requester judged the effects good and the placeholder nozzle models weak but out of scope (engine models belong to REND-08). Frame cost of the ray march on a real GPU is unmeasured (64 samples per covered pixel for the engine, 24 per jet). The later `REND-07-effect-design-polish.md` describes an earlier particle-replacement design and is superseded by these decisions.

## Context and Orientation

The repository is a Gradle multi-module mod. `core/src/main/java/spacemod/` contains Minecraft-free simulation code. `mod/src/main/java/spacemod/craft/CraftEntity.java` owns each placeholder craft entity, synchronized pose and orbit state. `mod/src/main/java/spacemod/craft/FlightTelemetry.java` is the synchronized read-only record containing fuel, throttle, engine-enabled status, actual thrusting and craft-local steering. `mod/src/main/java/spacemod/client/craft/CraftDrawing.java` performs custom rendering for all known craft entities. `mod/src/main/java/spacemod/craft/CraftDesign.java` gives the craft-local dimensions and seat/axis conventions.

The contract uses `craft-local +z` as the nose and `craft-local -z` as the rear. A native vector is local low-corner-space rather than astronomical-space. The existing `Quat.apply(Vec)` method rotates a local vector. `CraftPose` stores the native centre and `Quat` rotation. `CraftDrawing` uses the craft centre and low-corner origin to position the mesh.

An "emitter" is a testable pair of a craft-local point and direction. It must become a world-space point/direction by translating from the craft's local low-corner design frame to native world coordinates, then rotating and translating through the pose. Main exhaust means only the synchronized `thrusting` field is true. Idle, disabled, out-of-fuel and unknown telemetry are not exhaust.

## Plan of Work

### Milestone 1: Recover and characterize the existing state

Read `CraftEntity`, `FlightTelemetry`, `CraftDrawing`, `CraftMesh`, `CraftDesign` and the existing craft unit tests. Confirm the exact entity data packet and interpolation fields. Confirm that no existing class loads client APIs at server initialization. Record no production changes in this milestone.

Create unit fixtures or test helpers that can read `FlightTelemetry.fromOrbitTag` and feed a mapping. Do not edit the task spec or acceptance sources.

### Milestone 2: Add the effect-state and emitter mapping

Add a small module with classes or records under `mod/src/main/java/spacemod/craft/effects/` or an existing suitable package. It shall expose functions similar to:

    public record EffectEmitter(Vec origin, Vec direction) {}

    public record CraftEffectState(boolean mainExhaust, List<EffectEmitter> directional) {}

    public static CraftEffectState from(FlightTelemetry telemetry)

    public static EffectEmitter transform(EffectEmitter emitter, CraftPose pose)

If these names already conflict with repository conventions, use names consistent with nearby code, but preserve the externally described behavior. The module must not import `net.minecraft`, NeoForge or client rendering packages.

Define the main emitter in the craft-local design frame:

- origin `(CraftDesign.CENTRE.x(), 2.5, -0.5)`;
- direction `(0, 0, -1)`.

Define directional emitters in opposite pairs for pitch, yaw and roll. Internal positions may use the hull's approximate side/top/bottom boundaries and are not contract values. The mapping shall use the sign of `appliedSteering.pitch/x`, `yaw/y` and `roll/z`, and shall emit no directional effect for a zero vector or for each zero component.

Implement local-to-world transformation with the same low-corner convention used by `CraftDrawing`:

1. origin = local emitter origin;
2. direction = pose.rotation().apply(local direction).normalized();
3. world origin = pose.position() + pose.rotation().apply(origin - CraftDesign.CENTRE);

Do not treat the `z` axis as astronomical `−y` in this mapping; REND-07 consumes the existing native craft pose only.

### Milestone 3: Add client rendering

In `mod/src/main/java/spacemod/client/craft/CraftDrawing.java`, or a focused new client-only class registered from it, read `craft.flightTelemetry()` every render frame. Transform the testable emitter list using `craft.pose(partialTick)` and a partial-tick-native pose.

Use vanilla particles or a minimal emissive overlay attached to the craft. For particles, add them from the client level only and restrict emission to the active state. Store no server authority or physics state on the client. A particle lifetime or fade may soften cutoff, but unknown/false state means no new emission.

For each rendering frame and active emitter, apply ordinary interpolation delay and camera-independent world coordinates. Do not emit a particle with a fixed world frame or from the player's camera. Do not rebuild `CraftMesh` or alter mesh buffers for effect state. Keep code behind `@EventBusSubscriber(value=Dist.CLIENT)` or an equivalent client-only package entry point.

Main exhaust and directional effects shall have distinguishable appearance. Use internal names and rates that maintain readable performance; no exact effect count is contractually binding.

### Milestone 4: Add tests and server boundary checks

Add unit tests for:

- `thrusting=true` with different enabled/fuel/throttle combinations returns a main emitter; direct derivation proves it is governed by the synchronized thrusting field.
- `thrusting=false` never returns main exhaust.
- pitch, yaw and roll positive and negative mapping to the six expected signs.
- combined opposite steering yields the zero vector and no directional emitter.
- at least two poses transform origin and direction correctly, including a native translation far from zero.
- orbit-tag round trips, including old orbit-only tags and cleared orbits.

Add or extend `mod/src/main/java/spacemod/gametest/FlightControlsGameTests.java` only for behavior already allowed by the V0 contract. Exercise late sync and no effect state in headless code where practical. Do not alter physics or independent acceptance suites.

Add a server smoke guard in code or test if practical: assert client-only rendering package names are absent from the server bootstrap and that no server tick or network handler imports a particle/render class. Existing `runServer -PsmokeStop` is the final check.

### Milestone 5: Validate and submit a candidate

From the assigned worktree root, run serially:

    ./gradlew build
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop

Expected: each Gradle task exits successfully, no GameTest failure, and the smoke server reports that `spacemod:space` loads and then stops cleanly. Record the exact counts and outputs in the candidate commit message.

Interactive commands for the requester:

    ./gradlew :mod:runClient
    ./gradlew :mod:runClient2

For a local two-player server, use the dedicated server command documented by existing acceptance evidence and the same `/spacemod craft spawn`, `/spacemod craft orbit`, seat and control procedures as `CTRL-01`. State any visual result as pending if no game window is available.

## Concrete Steps

Start from `/Users/aarush/dev/space-mod/.claude/worktrees/REND-07-initial-engine-exhaust`.

Before implementation, get the contract revision:

    git log -1 --format=%H main -- docs/tasks/REND-07-initial-engine-exhaust.md docs/tasks/CTRL-01-basic-flight-controls.md docs/tasks/VEH-02-placeholder-spacecraft.md docs/decisions/CORE-02-coordinate-time-identity.md

Add the implementation and tests. Run focused tests early, then the full commands. Commit only planned contract and plan artifacts before implementation. Candidate commits use `<ID>: candidate C<n>` and the candidate message states the contract revision, test commands and results, significant decisions and limitations.

A development test should fail before the mapping exists and pass after it is added. The existing build should remain successful after client integration.

## Validation and Acceptance

Automated acceptance for REND-07 is V0. Unit tests prove the state-to-emitter mapping and local/world transformation. Build and GameTests prove compilation and server behavior. Smoke server startup proves the dedicated-server boundary. The requester visual review is the final human check for correct plume and thruster appearance.

The implementation is acceptable only if:

- main exhaust is emitted only for a synchronized thrusting state;
- exhaust follows pose and stops or fades immediately after the state becomes false;
- directional emitters correspond to the applied steering axis and sign;
- a passenger and outside observer see the same state through normal entity synchronization;
- no physics, persistence or collision behavior changes;
- dedicated server startup loads no client rendering class.

## Idempotence and Recovery

All commands are safe to repeat. GameTest invocations should be run serially because they remove the prior test world/log. A failed visual check can be rerun by spawning a fresh craft and assigning it a fresh orbit; orbit placement is not to refuel it. If a particle implementation leaks or appears too often, disable emission in the client only and rerun unit tests. If the effect mapping transform is wrong, fix the shared mapping and rerun unit tests before touching the particle renderer.

## Artifacts and Notes

The contract is `docs/tasks/REND-07-initial-engine-exhaust.md`. The implementation plan is this file. The existing shared state is `mod/src/main/java/spacemod/craft/FlightTelemetry.java` and the craft entity synchronization is `mod/src/main/java/spacemod/craft/CraftEntity.java`. The existing custom craft render entry point is `mod/src/main/java/spacemod/client/craft/CraftDrawing.java`. The placeholder geometry is `mod/src/main/java/spacemod/craft/CraftDesign.java`.

## Interfaces and Dependencies

The implementation shall use the existing `FlightTelemetry` record and `CraftEntity.flightTelemetry()`; it shall not create a replacement telemetry class. It may introduce a Minecraft-independent effect package, but its public or package-visible names should be easy to test and clearly separated from client rendering.

The minimum end-state interfaces are:

- a mapping `FlightTelemetry -> main-exhaust/directional-emitter state`;
- an emitter mapping for all six signs of `appliedSteering`;
- a pose transform from craft-local emitter origin/direction to native world origin/direction;
- client rendering that consumes `flightTelemetry()` and `pose(partialTick)` only;
- no server-side particle or client-rendering dependency.

No new external dependency is allowed. Use the existing Minecraft, NeoForge and Java APIs already in the module.

## Planning Revision Note

Dated 2026-12-17: initial planning draft added after recovering the completed CTRL-01 implementation and locating the existing synchronized telemetry and custom craft renderer.
