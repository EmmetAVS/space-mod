# REND-10: Realistic celestial lighting and Earth atmosphere

Roadmap node: **REND-10** in [the roadmap](../roadmap.md).

Verification level: V0

## Contract documents

- `docs/tasks/REND-04-initial-celestial-rendering.md`: R1, R3, R4, R6–R9 govern the existing sky, except that this spec adds transparent layers, glare and exposure.
- `docs/tasks/FLY-01-craft-in-orbit.md`: R5 and R6 govern the existing scene selection, craft viewpoint and commands, as amended by BODY-02.
- `docs/tasks/BODY-02-celestial-body-rotation.md`: R4 governs supplied orientations, map placement and reporting; its old lighting and appearance are extended by this spec.

## Objective

From a craft in `spacemod:space`, see Earth as a sunlit world with ocean glint, a thin scattering atmosphere and rotating clouds. The same sky can show the bright Sun, stars and the dark sides of bodies. Glare is light around the Sun, separate from its opaque disc.

## Requirements

### R1. Illumination and darkness

Use the Sun and body positions from the scene being drawn, in the same astronomical frame and at the same displayed instant as the scene. In presets and manual views, use those scenes' supplied positions and orientations. Lighting does not follow the camera aim, body spin, Minecraft day/night or a fixed direction in texture space. Approximating sunlight as parallel rays from the direction of the Sun's center as seen from each body is acceptable.

The terminator (the boundary between direct sunlight and night) follows the Sun direction. Changing the viewpoint changes the visible phase, from a lit face through a crescent to a dark face. Earth's oceans have a view-dependent specular highlight (glint), localized near the reflected Sun direction, which does not appear on land or on unlit water. Earth and Moon receive zero artificial ambient fill; their solid night sides emit and reflect no light in this model. Scattered light and lit clouds along the line of sight may still be visible in front of dark ground. The Sun is emissive. A scene with no supplied Sun position creates no sunlight; a supplied Sun that is outside the picture still lights the scene.

### R2. Earth atmosphere and clouds

Scatter sunlight in a thin atmosphere around Earth. From low orbit the illuminated limb (apparent edge) has a blue haze, including above the solid silhouette. Long paths through the atmosphere near the terminator give warmer light than short paths on the sunlit side. The result depends on the Sun and viewing directions, with extinction (loss of light along a path) and Earth blocking light where appropriate. A uniformly bright halo or a painted gradient fixed to the map does not meet this requirement.

Clouds form a distinct, partially transparent layer above Earth's surface. Their pattern turns with Earth's supplied body-fixed orientation and is lit from the same Sun direction; it does not drift relative to the surface or glow on Earth's shadowed side. Looking through clear areas still shows the ground, and in low orbit a cloud near the limb lies above it. Where the viewer is within the atmospheric or cloud height range, rendering remains stable and the scene stays valid.

The cloud pattern may be original and synthetic. Record the author/source, terms and derivation for every added asset, including any water mask, in the bundled `assets/spacemod/sky/NOTICE.md`. Check in the source or instructions and generator needed to reproduce derived assets, with checksums for external inputs. Build and game runtime require no data downloads.

### R3. Exposure and glare

Within one view, distinguish a sunlit Earth from the brighter Sun, retain legible surface/cloud detail on the lit side, and see catalogued stars away from strong glare. Exposure and brightness compression apply to the space sky only and must not lift the black level of the unlit solid surfaces. Fixed exposure is acceptable. Reveal a soft glare near the visible Sun, attenuate it smoothly as less of the solar disc is visible during a partial occultation, and remove solar glare entirely when Earth covers the whole Sun. The Sun leaving the view must not leave a persistent screen-wide glow. Scattering in Earth's atmosphere may remain visible during occultation.

### R4. Geometry and scope

The solid Earth, Moon and Sun keep their REND-04 R3 directions, angular sizes and tolerances over its stated viewer range. The angular radius is `asin(radius / center distance)`. Atmosphere, clouds and glare have separate visual extents and never enlarge the opaque discs or their occultation masks. Night surfaces still hide objects behind them. Preserve prior sky visibility rules and draw foreground blocks, entities and the hand over the sky.

This is client-side rendering only. Preserve existing positions, orientations, clock, orbits, networking, persistence, commands, foreground lighting, terrain and other dimensions. No mandatory dependencies. A dedicated server must not load client rendering classes. No gameplay effects, atmospheric drag, entry effects, surface-level skies, city lights, mutual shadow simulation on remote body surfaces, cloud weather simulation, or shader-mod compatibility are required.

## Acceptance

1. `./gradlew build` and `./gradlew :mod:runGameTestServer` pass. Development tests exercise the draw inputs and geometry with a Sun on different axes, a phase change with viewer position, a nighttime normal and a missing Sun, and a deliberately supplied non-catalog orientation shared by surface and cloud sampling. Check that a glint can occur on sunlit water but not on land, at night or without a Sun. Compare solid angular sizes against `asin(R/d)` at 400 km above Earth, twice Earth's radius and approximately lunar distance, and exercise the REND-04 near and far limits. Cover clear, partially covered and fully occulted Sun, including a body behind the Sun that does not suppress glare. Exercise a view originating inside Earth's atmospheric and cloud shells. A headless test of the draw inputs does not establish shader output.
2. `./gradlew :mod:runServer -PsmokeStop` passes. Inspect JVM class-load evidence for the actual dedicated server process and confirm that the mod's client rendering classes and Minecraft's client renderer classes were not loaded.
3. Measure frame cost on a graphics-capable client for both a close limb view and a distant Earth view against the pre-change renderer, using the same hardware, resolution, FOV, view and settings. Record the baseline revision, sampling method, frame times (median and 95th percentile), and settings. This is a measurement requirement, with no fixed frame-time budget.
4. The requester reviews the sky in game using the scenes below. The candidate records automated and client checks actually performed, the frame-cost evidence, and any outstanding checks.

### In-game review

Run `./gradlew :mod:runClient`, create a creative world with cheats, then `/spacemod space enter @s`. Manual command coordinates below are in kilometres. Use `/spacemodsky report` for each body's center and size; yaw and pitch can be set with `/tp @s ~ ~ ~ <yaw> <pitch>` when unseated.

| Scene | What to check |
| --- | --- |
| `/spacemodsky viewer at 6771 0 0` | At about 400 km on the day side, inspect Earth's ground, oceans and illuminated clouds. Pan across the illuminated limb. Glint should be local to water when its reflection geometry permits; a cloud edge should remain distinct from the ground. |
| `/spacemodsky viewer leo` then `/spacemodsky viewer two-radii` | At the default low-orbit terminator, compare the sunlit limb, warmer twilight and dark ground. At twice Earth's radius the reported disc is 60° across; at vertical FOV 90, looking straight down, its opaque height is about 58% of the window, separate from haze. |
| `/spacemodsky viewer at -6771 0 0` | Earth presents its night side and completely hides the Sun. No solar disc or glare peeks through; stars behind Earth remain hidden. Looking away shows stars against space. |
| `/spacemodsky viewer at -200000 300000 10000` | From far away Earth presents a crescent. At wide FOV and with aim between Earth and Sun, compare the crescent, the physical solar disc, its soft glare and stars outside the glare. Pan past the Sun and away. |
| `/spacemodsky viewer at -384400 6371 0` | The Sun is partly behind Earth's limb. Compare to `viewer at -384400 0 0` (total cover) and `viewer at -384400 12000 0` (clear Sun). Distinguish glare from atmospheric scattering. |

For the rotating view, return to `/spacemodsky viewer auto`, run `/spacemod craft spawn 0 64 20 0`, sit in the craft, and run `/spacemod craft orbit <id> earth circular 400` using the printed craft ID. Verify that `report` says `craft <id>`. Use `/tick freeze` and compare snapshots separated by roughly an orbit via `/tick sprint 110897`, as in BODY-02. Use the report to compare the same orbital viewpoint after the client clock settles. In lit areas the cloud features turn with the surface; the terminator still follows the Sun. Restore normal ticking with `/tick unfreeze`.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-16 | Initial V0 contract. | Define the rendering behavior and evidence for REND-10. |
