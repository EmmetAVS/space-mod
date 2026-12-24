# REND-12: Main engine bell drawing faults

Roadmap node: **REND-12** ([the roadmap](../roadmap.md)). Verification level: **V0** (routine). Development tests plus a requester check by eye; no independent acceptance suite. Background: [REND-05 report](../decisions/REND-05-distant-craft-rendering.md), section "Answers" and the table of observations, which records both faults.

## Scope

The solid engine bell of the craft, as drawn by `mod/src/main/java/spacemod/craft/effects/NozzleGeometry.java` and by the renderer that draws it, `mod/src/main/java/spacemod/client/craft/CraftEffectRenderer.java`. Nothing else changes: not the exhaust plume, not the attitude jets, not the bell's outside shape or colours, not the craft's geometry, not any network or physics code.

## Requirements

**R1. The throat disc meets the lining.** Looking into and around the engine bell at close range and at an angle, no hull is visible through it. The flat throat disc that closes the bore must have a rim that lies on the lining's inner surface at the disc's own position along the exhaust axis, so no gap or white ring appears where the cone meets the disc.

**R2. No flashing from far away.** From 150 m or farther, seen with zoom, the engine must not flash: the hull's rear face must not show through the throat disc, nor alternate with it, as the depth buffer resolves the two surfaces that lie 3 cm apart.

**R3. A development test covers R1.** A development test in the `mod` module must fail on the current code and pass after the change. It must check, from the geometry `NozzleGeometry.bellLining()` produces, that the throat disc's rim radius equals the lining's radius at the disc's axial position, within 1 mm, and that the disc lies within the lining's first ring. The test must derive the lining's radius from the lining's own vertices, not from the constants it is meant to check.

**R4. Nothing else changes.** Existing tests in `mod/src/test/java/spacemod/craft/CraftEffectsTest.java` pass unchanged, including `nozzleGeometryIsWholeQuads`, which requires every group of quads to be whole.

## Verification

Development tests: `./gradlew :mod:test` passes, including the R3 test. Requester check by eye on the running game: R1 at close range and at an angle, and R2 from 150 m or farther with zoom. Both checks are the roadmap's "Done when". The candidate commit records the commands run and their results.

## Background the implementer needs

The bell's lining and the outside bell are both built by `NozzleGeometry.bellSurface`. The throat disc is drawn at 3 cm along the exhaust axis from the mount, which sits on the hull's rear face. Its radius is `BELL_THROAT_RADIUS × 0.95`, about 0.40 m, while the lining at that plane is about 0.44 m. The REND-05 prototype, `prototypes/REND-05/src/main/java/spacemod/client/craft/CraftDrawing.java`, lines 156–166, already draws the nozzles with `polygonOffset(-1, -4)`, which fixes R2 in the prototype.
