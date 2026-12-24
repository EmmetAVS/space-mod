# REND-12: Fix the throat ring and the far-off flashing of the main engine bell

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is governed by `PLANS.md` at the repository root. The binding requirements are in the task spec `docs/tasks/REND-12-main-engine-bell-drawing.md`, which this plan restates but does not change. The roadmap node is REND-12 in `docs/roadmap.md`, verification level V0, tiers small (plan) / standard (exec).

## Purpose / Big Picture

The engine bell is the rear nozzle of a spacecraft, drawn as a cone with a flat disc that closes its throat (the narrow end). Two faults are visible in the game. First, where the cone meets that flat disc there is a white ring: the disc is smaller than the cone at that position, so the hull can be seen through the gap at an angle. Second, when another craft is seen from far away (about 150 m or more), the throat flashes: the disc and the hull's rear face sit only 3 cm apart, and the depth buffer, which stores how far each drawn pixel is from the camera, cannot tell which is in front at that distance, so the two alternate pixel by pixel.

After this change a player looking into the engine from close range sees a closed, solid bell, and a player watching a craft from 150 m or more sees a steady engine with no flashing. The success check is by eye in the game, plus a development test that proves the disc's rim lies on the lining.

## Progress

- [x] (2026-12-23) Read `PLANS.md`, `docs/verification/README.md` section 5, the REND-12 roadmap row, `NozzleGeometry.java`, `CraftEffectRenderer.drawNozzles`, the REND-05 report and its prototype's depth offset.
- [x] (2026-12-23) Worked out the geometry from the code (see Surprises & Discoveries) and drafted the task spec and this ExecPlan.
- [x] (2026-12-23) Requester approved the spec and plan.
- [x] (2026-12-23) Milestone 1: `throatDiscRimLiesOnTheLining` in `CraftEffectsTest` fails on the old code: rim 0.399, lining 0.4415.
- [x] (2026-12-23) Milestone 2: fix the throat disc radius and position in `NozzleGeometry.bellLining()`; the R3 test passes.
- [x] (2026-12-23) Milestone 3: productise the depth offset in `CraftEffectRenderer.drawNozzles`.
- [x] (2026-12-23) Milestone 4: run `./gradlew :mod:test` and `./gradlew build`; write the candidate commit `REND-12: candidate C1` with the commands and results.
- [ ] Requester check by eye in the game (R1 at close range and at an angle; R2 at 150 m or more with zoom). Recorded in the roadmap, not by the implementer.

## Surprises & Discoveries

- Observation: the bell is 0.5 m long, not about 1.1 m. `CraftEffects.MAIN_EXHAUST` has origin `(3.5, 2.5, -0.5)` and the craft is 13 units long, so the exit sits at craft-local z = −7.0 and the mount, which is the hull's rear face, at z = −6.5. The throat disc is at z = −6.53.
  Evidence: `mod/src/main/java/spacemod/craft/effects/CraftEffects.java` line 24–25; `mod/src/main/java/spacemod/craft/CraftDesign.java` lines 16–19 (`LENGTH = 13`, `CENTRE.z = 6.5`); `NozzleGeometry.bellSurface` takes `depth = exit.sub(mount).length() = 0.5`.

- Observation: the lining's radius at the disc is about 0.442 m, not the about 0.44 m in the roadmap, because the lining is also scaled by 0.95. The roadmap figure is close enough to confirm the diagnosis.
  Evidence: `bellRadius(t) = 0.42 + 0.48 sin(π t / 2)`, with `t = 0.03 / 0.5 = 0.06`, gives 0.46517; × 0.95 gives 0.44191. The disc radius is `0.42 × 0.95 = 0.399`. The gap at the disc plane is 0.043 m.

- Observation: the roadmap's suggested 0.45 m would close the gap but would overhang the lining by about 8 mm. The outer bell at that plane has radius 0.465 m, so the overhang would stay hidden between the lining and the outer hardware, but the radius would be arbitrary.
  Evidence: the arithmetic above.

- Observation: the nozzles are drawn in two passes, `hardware` (grey outside) then `lining` (white inside, tinted by heat), both through `GameRenderer.getPositionColorShader()`, with depth test on and no polygon offset. The REND-05 prototype's `CraftDrawing` sets `polygonOffset(-1, -4)` around its nozzle loop.
  Evidence: `mod/src/main/java/spacemod/client/craft/CraftEffectRenderer.java` lines 46–66; `prototypes/REND-05/src/main/java/spacemod/client/craft/CraftDrawing.java` lines 156–166.

- Observation: `BELL_THROAT_RADIUS` and `BELL_EXIT_RADIUS` are used only in `NozzleGeometry` and, for the exit radius, in `Plume.java`. Changing the throat disc does not move the plume.
  Evidence: `grep` of `mod/src` and `prototypes`.

- Observation: between ring vertices the lining mesh is straight, not the sine curve, so at the disc it is 0.4415 m while `bellRadius × 0.95` is 0.4419 m. The disc therefore reaches 0.4 mm past the lining: inside R3's 1 mm, and on the side that leaves no gap.
  Evidence: the failing test's expected value, 0.441488.

## Decision Log

- Decision: `THROAT_DISC_OFFSET` is private, not public as planned. The R3 test reads the disc's position from the vertices, so nothing outside `NozzleGeometry` needs it.
  Date/Author: 2026-12-23, implementer.

- Decision: the throat disc takes its radius from the lining at its own position: `bellRadius(DISC_OFFSET / depth) × 0.95`, about 0.442 m, rather than a hard-coded 0.45 m.
  Rationale: the disc then meets the lining exactly by construction, and the R3 test can assert the same relation the code uses. 0.45 would close the gap too but would be a number that only happens to be close. The roadmap says "about 0.45 m", and 0.442 is within that.
  Date/Author: 2026-12-23, planner.

- Decision: the throat disc keeps its 3 cm offset from the mount, and the offset moves into a named constant `THROAT_DISC_OFFSET = 0.03` in `NozzleGeometry`.
  Rationale: the offset is part of the design (the disc closes the bell just inside the hull), and naming it lets the test and the radius share one value. Moving the disc onto the hull face would make it coplanar with the hull and cause the flashing to become worse, so it stays 3 cm off.
  Date/Author: 2026-12-23, planner.

- Decision: fix R2 with a polygon offset of `(-1, -4)` on the two nozzle draws inside `CraftEffectRenderer.drawNozzles`, enabled before the hardware draw and disabled after the lining draw, rather than moving geometry.
  Rationale: the REND-05 prototype already uses these values and the requester reported the result as good. The offset makes the nozzle win the depth tie against the hull at any distance, without changing what is drawn. Putting it inside `drawNozzles` keeps the state change next to the draw it affects, so the plume drawn later is not affected. The offset is set and restored in the same method so no other draw inherits it.
  Date/Author: 2026-12-23, planner.

- Decision: no independent acceptance suite; V0 with a development test and the requester's by-eye check.
  Rationale: the roadmap row sets V0 and the policy makes a task spec optional at V0. The defects are visual and only a person can judge them, so an automated suite would add cost without catching more.
  Date/Author: 2026-12-23, planner.

## Outcomes & Retrospective

Both fixes are in and the development tests and build pass. Nothing has been looked at in the running game; R1 and R2 await the requester's check.

## Context and Orientation

The craft is a box 7 × 5 × 13 units, defined in `mod/src/main/java/spacemod/craft/CraftDesign.java`, with its centre at `CraftDesign.CENTRE`. Craft-local coordinates are about that centre. The main engine's exhaust emitter is `CraftEffects.MAIN_EXHAUST` in `mod/src/main/java/spacemod/craft/effects/CraftEffects.java`. Its direction points out of the rear, `(0, 0, -1)`.

`mod/src/main/java/spacemod/craft/effects/NozzleGeometry.java` builds the nozzles as lists of quads (four vertices each, each vertex with a shade). `hardware()` returns the grey outside of the bell and of each attitude jet. `bellLining()` returns the inside of the bell, which the renderer tints with the engine's heat. Both call `bellSurface`, which splits the bell into six rings, each a tube of quads whose radius follows `bellRadius(t)`. That function rises from `BELL_THROAT_RADIUS` (0.42) at the mount to `BELL_EXIT_RADIUS` (0.9) at the exit, along a quarter sine. `bellLining()` scales every ring by 0.95 and then adds a flat disc, drawn by the helper `disc`, at `mount + axis × 0.03`, with radius `BELL_THROAT_RADIUS × 0.95`. A disc is a fan of triangles from a centre point, here written as four-vertex quads.

`mod/src/main/java/spacemod/client/craft/CraftEffectRenderer.java` uploads those lists as vertex buffers (the `shaded` helper) and draws them in `drawNozzles`. Depth testing is on for nozzles. The renderer is client-only; the simulation core and the server do not depend on any of this, so the change stays within the mod's rendering and geometry.

The depth buffer stores a finite-precision distance for each pixel. Two surfaces 3 cm apart, seen from 150 m, differ by a depth step far smaller than the precision, so which one wins varies pixel by pixel. OpenGL's polygon offset adds a small amount to a polygon's depth before the test, so a surface with a negative offset wins ties in its favour. It is set with `RenderSystem.enablePolygonOffset()` and `RenderSystem.polygonOffset(factor, units)` and is cleared with `RenderSystem.disablePolygonOffset()`.

The development tests live in `mod/src/test/java/spacemod/craft/`. `CraftEffectsTest.java` already tests the nozzle geometry for whole quads (`nozzleGeometryIsWholeQuads`); it is the natural home for the new test, or a new `NozzleGeometryTest.java` beside it. Either is acceptable; the test is in the `spacemod.craft` package, which is headless and does not start Minecraft.

## Plan of Work

First, add the R3 test. In `mod/src/test/java/spacemod/craft/CraftEffectsTest.java`, or in a new `mod/src/test/java/spacemod/craft/NozzleGeometryTest.java`, write a test that takes `NozzleGeometry.bellLining()`. The throat disc is the last `BELL_SEGMENTS × 4` vertices in the list, since `bellLining` adds it last, but the test should not rely on position alone: it should identify the disc as the quads whose four vertices share one axial coordinate at the mount plus 0.03 m. From the disc, compute the rim radius (distance from the axis of any of its rim vertices). From the lining's own tube vertices, find the ring whose axial span contains the disc plane and interpolate the lining's radius there. Assert the rim radius matches the interpolated radius within 1 mm, and that the disc's axial coordinate lies within the first ring. The test must derive the expected value from the lining's vertices, not from `BELL_THROAT_RADIUS`. Run it before changing `NozzleGeometry`; it must fail, with the rim at about 0.399 m and the lining at about 0.442 m.

Second, fix the disc. In `NozzleGeometry.java`, add `public static final double THROAT_DISC_OFFSET = 0.03;` beside the other constants and use it in `bellLining()` for the disc's position. Replace the disc radius `BELL_THROAT_RADIUS * 0.95` with the lining's radius at the disc's position: `bellRadius(THROAT_DISC_OFFSET / depth) * 0.95`, where `depth` is the bell's length (the same `exit.sub(mount).length()` that `bellSurface` uses). To avoid computing the depth twice, either compute it once in `bellLining` and pass it down, or add a small private helper `bellDepth()` used by both. Keep the change small; do not refactor the rings. Re-run the R3 test; it must pass.

Third, productise the depth offset. In `mod/src/main/java/spacemod/client/craft/CraftEffectRenderer.java`, in `drawNozzles`, call `RenderSystem.enablePolygonOffset()` and `RenderSystem.polygonOffset(-1, -4)` before `draw(hardware, ...)`, and `RenderSystem.polygonOffset(0, 0)` and `RenderSystem.disablePolygonOffset()` after `draw(lining, ...)`, before the `setShaderColor` reset. Add a comment that cites REND-12 and the reason, matching the prototype's wording. The values are those the prototype used. Check that `drawExhaust`, which is called later, does not depend on polygon offset state.

Fourth, check that nothing else changed. `nozzleGeometryIsWholeQuads` and the other tests in `CraftEffectsTest` must pass unchanged. Compare `NozzleGeometry.hardware()` output before and after: it must be identical, since only `bellLining` changed. A short throwaway check, not committed, can print the vertex count and a checksum of the hardware list before and after to show it is unchanged.

Fifth, run the tests and record the candidate, as described below.

## Concrete Steps

Work in the node's worktree, `/Users/aarush/dev/space-mod/.claude/worktrees/REND-12-fix-engine-drawing-faults`, on branch `node/REND-12-fix-engine-drawing-faults`. Run commands from that directory.

Run the new test before the fix to see it fail:

    ./gradlew :mod:test --tests 'spacemod.craft.*'

Expected before the fix: the R3 test fails with a message that the disc rim radius is about 0.399 and the lining radius about 0.442. The other tests in `spacemod.craft` pass.

After the fix, the same command reports every test in `spacemod.craft` passing, with the R3 test among them.

Then run the full module tests and the build:

    ./gradlew :mod:test
    ./gradlew build

Expected: both finish with `BUILD SUCCESSFUL`. If the build fails for reasons outside `NozzleGeometry` or `CraftEffectRenderer`, record the failure output in the candidate message and do not change unrelated code.

The game check is done by the requester. Do not write it as a passing result in the candidate; say only that the change is ready for the check.

Commit on the node branch, starting each message with the node ID. Commit each milestone. The candidate commit is `REND-12: candidate C1` with a message that states the contract revision (the task spec at `docs/tasks/REND-12-main-engine-bell-drawing.md` as it stands at approval), the exact test commands, their results, the decisions (the four in the Decision Log), and the limitations (no game check has been run by the implementer).

In the implementer sandbox `~/.gradle` is not writable. These ran with `JAVA_HOME` at `/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home`, `GRADLE_USER_HOME="$TMPDIR/gradle-home"` seeded from `~/.gradle` (`wrapper/dists`, `caches/{modules-2,jars-9,neoformruntime}`, lock files removed), `-Djava.io.tmpdir=$TMPDIR` in `JAVA_TOOL_OPTIONS`, and `--no-daemon --offline`.

## Validation and Acceptance

Acceptance is the roadmap's "Done when", in two parts.

Development tests: `./gradlew :mod:test` passes. The R3 test `throat disc rim lies on the lining` (or whatever name the implementer gives it) fails before Milestone 2 and passes after. `nozzleGeometryIsWholeQuads` and the other `CraftEffectsTest` tests pass unchanged.

By eye, by the requester in the game: stand close to the rear of a craft and look into the bell at an angle; no hull is visible through the bell and no white ring shows where the cone meets the flat disc (R1). From 150 m or more, with zoom, the engine does not flash (R2). The requester records this in the roadmap.

## Idempotence and Recovery

Every step can be repeated. The test and the build change nothing outside the worktree. If the R3 test does not fail before the fix, stop: the diagnosis in this plan is wrong, and the plan must be revised before the fix goes in. If the offset in Milestone 3 causes any nozzle to show through the craft's own hull at close range, revert that milestone alone and report it, since the prototype evidence did not cover that case. If the requester's check finds the flashing still present, the plan is not done: the implementer records it and does not change the spec.

## Artifacts and Notes

The arithmetic behind the ring, from the code, for the reader's check:

    depth           = |exit − mount| = 0.5 m        (MAIN_EXHAUST origin z = −0.5, LENGTH = 13)
    t at the disc   = 0.03 / 0.5     = 0.06
    lining radius   = 0.95 × (0.42 + 0.48 · sin(π/2 · 0.06)) = 0.95 × 0.46517 ≈ 0.4419 m
    disc radius now = 0.95 × 0.42 = 0.399 m     (gap ≈ 0.043 m)
    disc radius new = 0.4419 m                  (matches by construction)

The offset from the REND-05 prototype, `CraftDrawing.java`:

    RenderSystem.enablePolygonOffset();
    RenderSystem.polygonOffset(-1, -4);
    // draw the nozzles
    RenderSystem.polygonOffset(0, 0);
    RenderSystem.disablePolygonOffset();

## Interfaces and Dependencies

No new dependencies. The change uses the existing `spacemod.craft.math.Vec`, `NozzleGeometry`, `CraftEffects` and `CraftDesign`, and in the client, `com.mojang.blaze3d.systems.RenderSystem` (already imported by `CraftEffectRenderer`). The simulation core in `core/` is not touched, and the change is entirely in the `mod` module.

After Milestone 2, `NozzleGeometry` has these public constants: `BELL_EXIT_RADIUS` (unchanged), `BELL_THROAT_RADIUS` (unchanged, 0.42), `JET_EXIT_RADIUS` (unchanged) and a new private `THROAT_DISC_OFFSET` (0.03). `bellLining()` keeps its signature.

After Milestone 3, `CraftEffectRenderer.drawNozzles(Matrix4f, Matrix4f, float)` keeps its signature and sets and restores the polygon offset around its two draws.
