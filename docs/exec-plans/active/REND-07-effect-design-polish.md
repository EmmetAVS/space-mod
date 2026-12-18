# REND-07: Design and polish engine exhaust and directional thruster effects

This ExecPlan is governed by `PLANS.md` from the repository root. It is a planning-only artifact: it proposes and specifies a visual redesign, does not change production code, and stops before implementation. The approved REND-07 contract remains `docs/tasks/REND-07-initial-engine-exhaust.md`; this plan must not weaken or revise that contract. REND-07 remains the implementation node for placeholder-craft effects. REND-08 owns later player-built craft visual polish and actual engine placement.

## Purpose / Big Picture

After implementation, a player will see a convincing spacecraft propulsion effect rather than a small Minecraft flame/smoke artifact. The main engine should read as a restrained ion or rocket exhaust plume: bright near the nozzle, tapering with depth and travel direction, and clearly different from narrow directional thruster jets. Roll, pitch, and yaw effects should remain readable without looking like generic fire or decorative sparks. The two-player test established that synchronized state works across pilot, passenger, and outside observers; the redesign must keep that behavior and improve only appearance.

The user-visible success criterion is visual: from an idle stop, thrust is invisible; during actual thrust, the rear plume belongs to the craft and follows its yaw, pitch, and roll; while steering, the correct side/axis shows a distinct jet; releasing steering removes or fades that jet; and two players see the same state and direction with ordinary network delay.

## Progress

- [x] (2026-12-18) Confirmed REND-07 implementation and synchronization in the current worktree.
- [x] (2026-12-18) Confirmed the two-player synchronization check worked.
- [x] (2026-12-18) Reviewed the current client particle implementation and its visual weaknesses.
- [x] (2026-12-18) Obtain requester approval to implement this visual polish plan.
- [x] (2026-12-18) Implement the designed visual prototype and visual validation. (client emissive renderer added; automated validation complete; visual review pending)
- [x] (2026-12-18) Retain and pass existing REND-07 mapping tests; no emitter/lifecycle behavior changed.
- [ ] Produce candidate evidence and stop for requester visual review.

## Surprises & Discoveries

- Observation: REND-07 currently uses `ParticleTypes.SMOKE`, `ParticleTypes.FLAME`, and `ParticleTypes.END_ROD` emitted every render frame.
  Evidence: `mod/src/main/java/spacemod/client/craft/CraftDrawing.java`, lines 69–92.
- Observation: Vanilla flame/smoke is the primary reason the exhaust reads as a campfire or generic fire effect. It also adds random spread and velocities that can become visually noisy at a fixed camera scale.
  Evidence: the existing `addParticle` helper injects random spread and `END_ROD` particles are used for directional thrusters.
- Observation: The mapping is already independent of Minecraft and follows the synchronized telemetry and partial-tick craft pose.
  Evidence: `mod/src/main/java/spacemod/craft/effects/CraftEffects.java` and `mod/src/test/java/spacemod/craft/CraftEffectsTest.java`.
- Observation: Two-player synchronization is already confirmed by requester testing.
  Evidence: requester report; no packet or authority change is needed for the visual redesign.
- Observation: REND-08, not REND-07, owns player-built craft hulls, engine models, and actual engine placement.
  Evidence: `docs/roadmap.md`, REND-08 row.

## Decision Log

- Decision: Keep REND-07's synchronized state and emitter mapping unchanged during appearance work.
  Rationale: The two-player test demonstrates the authority and synchronization path works; appearance is the defect being addressed.
  Date/Author: 2026-12-18 / planner.
- Decision: Replace vanilla flame/smoke particles with an original, restrained emissive mesh or particle system rather than combining more vanilla particles.
  Rationale: Vanilla flame particles are recognizable as fire and look poor for a spacecraft. A deliberately shaped, translucent, GPU-efficient effect can distinguish nozzle glow, plume taper, and thruster jets.
  Date/Author: 2026-12-18 / planner.
- Decision: Prefer a small set of camera-facing or nozzle-oriented quads with additive or translucent rendering over a particle explosion.
  Rationale: This creates a continuous, directionally coherent plume with bounded geometry and no per-frame craft-mesh rebuild. It preserves the existing emitter coordinates and can be partially tested headlessly.
  Date/Author: 2026-12-18 / planner.
- Decision: Scope the final visual implementation to a small emissive renderer and optional vanilla smoke-free particle accents.
  Rationale: It needs no texture pack, shader mod, third-party dependency, or server-side payload. REND-08 remains responsible for actual engine placement and custom assets.
  Date/Author: 2026-12-18 / planner.
- Decision: No requirement change or CR is proposed for REND-07.
  Rationale: Appearance remains within R5's permission for particles or a small emissive renderer. The existing two-player and dedicated-server behavior should remain unchanged.
  Date/Author: 2026-12-18 / planner.

## Outcomes & Retrospective

Implementation is complete at the automated-validation stage. The current client implementation replaces vanilla flame/smoke/END_ROD particles with bounded translucent emissive geometry for a tapered rear plume and compact directional jets. It continues to consume only `FlightTelemetry.thrusting`, `appliedSteering`, and the partial-tick craft pose; no server packet or physics behavior has been changed. Build, focused mapping tests, 46/46 GameTests, and dedicated-server smoke validation pass. Full visual review remains pending.

## Context and Orientation

The placeholder spacecraft is a custom entity rendered by `mod/src/main/java/spacemod/client/craft/CraftDrawing.java`. Its hull is assembled into cached Minecraft render buffers by `mod/src/main/java/spacemod/client/craft/CraftMesh.java`. REND-07 uses synchronized `FlightTelemetry` from `mod/src/main/java/spacemod/craft/FlightTelemetry.java` and the craft's partial-tick pose from `mod/src/main/java/spacemod/craft/math/CraftPose.java`.

A “world-space emitter” is a point and direction in the Minecraft world. `CraftEffects.EffectEmitter` stores a named craft-local origin and direction, and `CraftEffects.transform` converts it with the same low-corner and centre convention used to draw the hull. An “emissive renderer” draws translucent or additive geometry that emits visual light but does not alter world lighting. It will be client-only and will not rebuild the hull mesh.

The current particle implementation calls `ClientLevel.addParticle` once or repeatedly for every craft at a render stage. It has no persistent plume shape and is especially vulnerable to looking like vanilla flame. The redesign should separate three concerns:

1. Minecraft-independent emitter state and coordinates already map synchronized telemetry to effects.
2. A client-only effect renderer converts active emitters into visible geometry.
3. A texture or generated vertex shape supplies the visual language without replacing the hull.

## Plan of Work

Milestone 1: Add a low-risk visual prototype behind the existing active-state mapping.

Add a client-only class under `mod/src/main/java/spacemod/client/craft/` for spacecraft effects. It should consume `CraftEffects.EffectState` and transformed emitters, not keys, camera look, fuel, or pilot identity. Reuse the existing `CraftDrawing.render` partial-tick pose. Do not add a new synchronized field or server particle class.

For the main plume, implement two or three coaxial visual layers:

- a short, bright nozzle core at the rear emitter, colored near-white/cyan or pale blue;
- a longer translucent blue or violet tapered plume that narrows toward the rear;
- a faint outer bloom that dissipates gradually and has no Minecraft flame texture.

The default visual target is a clean spacecraft engine plume, not fire: the core should have a compact bright point near the nozzle, the plume should stretch smoothly in `-z`, and it should be obvious that the effect follows the hull. Thrust should remain restrained and visible from normal game distances rather than filling the screen or replacing the craft.

Milestone 2: Replace directional END_ROD noise with compact axis-specific jets.

Draw a short emissive cone or tapered quad at each active directional emitter. The visual treatment should distinguish pitch, yaw, and roll through location and color while sharing a small directional component:

- pitch thrusters use pale cyan upward or downward jets on the top/bottom;
- yaw thrusters use pale blue left/right jets on the sides;
- roll thrusters use a subtle violet or white-blue tangential jet near the roll side.

Keep each jet short and continuous, no more than approximately 0.5–1 block before tapering. Opposite directions and opposite steering components must remain geometrically symmetric. Neutral steering must create no new geometry or particle. Existing mapping tests must continue proving all six signs.

Milestone 3: Build the geometry with bounded, cached resources.

Generate geometry in the client render thread from small transparent/billboard or nozzle-oriented triangles. Do not rebuild `CraftMesh` for effect state. Keep vertex allocations bounded by an effect-frame cache or direct buffer builder, and cap the effect length and count for every craft.

Use existing Minecraft rendering infrastructure and vanilla resource assets; do not require a shader mod or texture pack. If custom textures are needed, add a small original texture in `mod/src/main/resources/assets/spacemod/textures/` and a matching render type. Do not use the vanilla flame or campfire texture.

Milestone 4: Add appearance-independent testing and visual validation.

Retain `CraftEffectsTest` for state and pose mapping. Add a pure headless test that validates:

- main state is true only from thrusting;
- all six steering signs choose the correct directional emitters;
- zero steering adds no emitters;
- transformed world origins and directions are unchanged from the existing mapping;
- effect geometry never mutates the craft mesh or synchronized telemetry.

Client visual validation should use the existing single and two-player setup:

- idle: no plume or jet;
- engine enabled with zero throttle: no plume;
- actual thrust: compact core plus smooth tapered plume;
- pitch/yaw/roll: only the corresponding side emits;
- neutral: jets stop immediately or fade one normal frame;
- yaw/pitch/roll pose: nozzle and plume remain attached to the hull;
- passenger and outside player: equivalent active state and emitter location.

Milestone 5: Candidate and review.

Run `./gradlew build`, `./gradlew :mod:runGameTestServer`, and `./gradlew :mod:runServer -PsmokeStop`. Open `./gradlew :mod:runClient` and preferably `./gradlew :mod:runClient2` from the dedicated local server. Requester visual acceptance is required: the exhaust must look better than vanilla fire/smoke and the directional jets must look like compact thrusters, not flames or sparks.

## Concrete Steps

From `/Users/aarush/dev/space-mod/.claude/worktrees/REND-07-initial-engine-exhaust`, implementation should proceed only after plan approval:

1. Add or modify client-only effect code under `mod/src/main/java/spacemod/client/craft/`.
2. Remove `ParticleTypes.SMOKE`, `ParticleTypes.FLAME`, and `ParticleTypes.END_ROD` emission for REND-07 appearance.
3. Keep `CraftEffects.from(...)` and `CraftEffects.transform(...)` as the shared state and pose interfaces unless tests require an internal signature adjustment.
4. Run `./gradlew :mod:test --tests spacemod.craft.CraftEffectsTest`.
5. Run `./gradlew build`.
6. Run `./gradlew :mod:runGameTestServer`.
7. Run `./gradlew :mod:runServer -PsmokeStop`.
8. Run `./gradlew :mod:runClient` and, for multiplayer confirmation, `./gradlew :mod:runClient2`.

No acceptance test, independent suite, or approved task spec should be edited unless the requester approves a requirement change.

## Validation and Acceptance

Automated acceptance remains the existing REND-07 V0 evidence:

- the focused effect-mapping test passes;
- build passes;
- all existing GameTests pass;
- the dedicated server starts and stops successfully;
- no client-only rendering class is imported by server startup code.

Visual acceptance is stronger than compilation: the main plume must not resemble Minecraft flame, the directional jets must be restrained and recognisable, the attachment points must move with the craft, and passengers/observers must see the same state as before. A screenshot or two-client recording is useful evidence but is not a substitute for requester review.

## Idempotence and Recovery

The planned implementation is additive and can be repeated safely. The old particle implementation can remain during a prototype milestone behind a private client-only flag or equivalent, but the final candidate should remove it to avoid two overlapping visual systems. If a custom mesh is too costly or visually poor, reduce it to a camera-independent set of translucent billboard cones rather than changing physics or state synchronization.

## Artifacts and Notes

Primary implementation files:

- `mod/src/main/java/spacemod/client/craft/CraftDrawing.java`: existing client render entry point.
- `mod/src/main/java/spacemod/client/craft/CraftMesh.java`: reference for cached vertex-buffer rendering.
- `mod/src/main/java/spacemod/craft/effects/CraftEffects.java`: state and emitter mapping.
- `mod/src/test/java/spacemod/craft/CraftEffectsTest.java`: mapping tests.

Potential new files:

- `mod/src/main/java/spacemod/client/craft/CraftEffectRenderer.java`
- `mod/src/main/java/spacemod/client/craft/CraftEffectMesh.java`
- a small custom effect texture under `mod/src/main/resources/assets/spacemod/textures/` if needed.

The exact visual dimensions and colors are implementation details. They must remain restrained, no third-party dependency is allowed, and no server-side rendering hint or particle packet may be added.

## Interfaces and Dependencies

Implementation should continue to depend on:

- `CraftEntity.flightTelemetry()` for synchronized state;
- `CraftEntity.pose(partialTick)` for interpolated pose;
- `CraftEffects.from(boolean, Vec)` for active emitters;
- `CraftEffects.transform(EffectEmitter, CraftPose)` for world-space mapping.

No new external dependency is required. New client code may use existing NeoForge render events, Minecraft `PoseStack`, `VertexConsumer`, `RenderType`, and OpenGL-compatible JOML types already used by `CraftMesh`.

## Planning Revision Note

Dated 2026-12-18: planning-only visual redesign for REND-07; added after the requester confirmed that two-player synchronization worked but requested a better exhaust and directional thruster appearance.