# BODY-02: Celestial body rotation

> **Superseded in part by [BODY-03](BODY-03-orbital-gravity-parameters.md), in force once that node is `done`:** R1, the Moon row's rate and the sentence deriving it from the values "used for propagation"; R3, the Moon's period "about 2 371 843.623 s".

Roadmap node: **BODY-02** in [the roadmap](../roadmap.md).

Verification level: V0

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`: §§2, 4 and 5 define universe time, the body-fixed basis and the astronomical-to-native rotation.
- `docs/tasks/CORE-03-frames-and-time.md`: R5 and R8 govern the existing `BodyFixedFrame`.
- `docs/tasks/BODY-01-body-catalog.md`: R2, R4 and R5 supply the catalog constants, orbital elements and their epoch.
- `docs/tasks/FLY-01-craft-in-orbit.md`: R5 and R6 define the craft sky, its time source and the report.
- `docs/tasks/REND-04-initial-celestial-rendering.md`: R2–R8 define the preset sky and rendering behavior.

## R1. Model and data

The headless Java `core` catalog supplies each body's orientation in astronomical components at a requested universe time `t` (integer microseconds). It uses CORE-03's `BodyFixedFrame`, with a fixed unit north pole `k`, a perpendicular reference direction `i0`, a constant rate `ω` in radians per second and an angle at `t = 0`. The basis consists of `i` (0° latitude and longitude), `j = k × i` (0° latitude, 90° east), and `k`. Positive rate turns by the right-hand rule, from `i0` toward `k × i0`.

All three bodies have zero starting angle. Their catalog values and provenance are:

| Body | `k` | `i0` | Rate and source |
| --- | --- | --- | --- |
| Earth | `(0, sin ε, cos ε)`, `ε = 23.439291111°` (REND-04's mean obliquity) | `(1, 0, 0)` | `2π × 1.00273781191135448 / 86 400` rad/s, the slope of the IAU 2000 Earth Rotation Angle as implemented in [ERFA `eraEra00`](https://github.com/liberfa/erfa/blob/master/src/era00.c). The rotation phase is the REND-04 starting orientation, with no real-world epoch. |
| Moon | `(0, 0, 1)` (ecliptic north; model simplification) | `(cos L, sin L, 0)` with `L = Ω + ω_orbit + M₀ + π`, from catalog ascending node, argument of periapsis and mean anomaly at the element epoch | `√(μ_earth / a_moon³)` rad/s, from the same BODY-01 Earth gravitational parameter and Moon semimajor axis used for propagation. |
| Sun | `(0, 0, 1)` (ecliptic north; model simplification) | `(1, 0, 0)` | `2π / (25.38 × 86 400)` rad/s, the rounded Carrington sidereal period ([SunPy solar constants](https://docs.sunpy.org/en/stable/reference/sun.html), 14.1844°/day). The Sun has no map. |

Keep the axis and rate provenance next to each body's rotation data. Derive the Moon's rate and starting direction from the catalog values; at the current catalog epoch `t = 0`, `L` is 38.5° modulo 360°. This uses a mean orbital direction so the apparent motion of the lunar face is centered near its prime meridian.

## R2. Orientation and time

`spacemod.bodies.BodyCatalog.axes(String id, long t)` returns an immutable `spacemod.frames.BodyAxes(Vector3 primeMeridian, Vector3 east, Vector3 pole)`, with the basis supplied by `BodyFixedFrame.axes(long t)`. Unknown body IDs follow `BodyCatalog.body`'s existing error behavior. Negative instants are valid. For the catalog bodies at `|t| ≤ 10¹⁵` µs, the angular error of each returned axis, relative to CORE-02 §4's formula with the values in R1, is at most `10⁻⁹` rad. The catalog's orbital propagation and all existing frame transforms retain their behavior.

At a given `t`, the catalog returns bit-identical axes on the same build and runtime: with a fresh catalog, after restoring the clock from the world save, on client and server, and after reaching the instant by small steps or a single jump. No rotation state is advanced, stored in the world, replicated, or maintained on either side. The renderer uses the **scene's** time, which for a craft is the time of its displayed astronomical state. FLY-01's existing client clock interpolation can display a slightly earlier instant than the current server clock.

## R3. Earth and Moon behavior

- Earth starts in the REND-04 orientation, with `j = (0, cos ε, −sin ε)`. It turns eastward around the fixed tilted pole in about 86 164.0989 s per turn. A quarter turn takes the starting prime meridian toward the starting east axis. At the nearest microsecond to one full turn the axes return within `10⁻⁹` rad of their starting directions.
- The Moon turns prograde once per catalog orbital period (about 2 371 843.623 s), with the same full-turn tolerance. The direction **from the Moon to Earth**, expressed in the Moon's rotating basis, remains on the near side. Over three orbits from the catalog epoch, samples covering each orbit must stay within 6.5° of zero longitude, 5.2° of zero latitude, and 8° of the prime-meridian axis, with both signs occurring in longitude and latitude. This apparent wobble (optical libration) comes from the eccentric, inclined orbit and constant-rate spin. It is intended.

## R4. Sky and scope

The craft scene gets a mapped body's orientation at the same universe time as its position and supplies the basis to the draw path. A body-fixed surface direction `p = (pₓ, pᵧ, p_z)` appears, measured from the body's center, along `M (i pₓ + j pᵧ + k p_z)`, with `M(X,Y,Z) = (X,Z,−Y)` as in CORE-02. The existing map placement tolerance (REND-04 R5), lighting, size, occlusion, stars and viewer selection still apply. The draw path accepts any valid supplied orientation and is independent of the catalog's spin axis, rate, angle and clock. Presets and manual viewers retain REND-04's fixed orientations. The Sun remains an unlit, unmapped sphere.

`/spacemodsky report` retains its source and body lines. For each drawn mapped body it appends `under <latitude>, <longitude>` in degrees to one decimal place (north/east positive). This is the direction **from the body center to the scene viewer**, projected onto the supplied body axes. It lets the requester compare maps at matching orbital positions without relying on lighting or camera aim.

These requirements supersede only the fixed-Earth and Earth-pointing-Moon map behavior of FLY-01 R5, and REND-04's fixed orientation in craft scenes. The diagnostic extends FLY-01 R6. No changes to the clock, orbital motion, networking, save formats, terrain, or lighting mechanics. No precession, real-world phase, physical libration, or gameplay effects. No mandatory dependency or client class loading on the dedicated server.

## Acceptance

On the candidate, `./gradlew build` passes. Development tests demonstrate the Earth axis and phase, spin direction and period, lunar period and sampled near-side bounds against the actual catalog positions, equal-time results after different time histories, and default preset preservation. Headless rendering tests apply the same transform used by the draw path to map vertices and check the prime meridian, east and north directions with a supplied orientation whose pole the catalog body never has. They also check the scene's requested time and that `under` uses that orientation, including a fixed-viewer longitude comparison.

`./gradlew :mod:runGameTestServer` passes, including a game test building craft scenes at two actual server clock readings and checking both maps' resulting orientations. Check the lunar bounds using the Moon-to-Earth direction in the same scene. Demonstrate equal-time results using saved/reloaded clock data and the data sent to clients; a headless game test need not render frames. `./gradlew :mod:runServer -PsmokeStop` passes. The candidate message reports the commands, results and any checks still outstanding.

### Requester review

Use `./gradlew :mod:runClient`, a creative world with cheats, and `/spacemod space enter @s`. `<id>` is the ID printed by the spawn command. Use the yaw and pitch in `/spacemodsky report` to look at a body's center.

1. `/spacemodsky viewer two-radii`: look straight down at FOV 90. The Earth is about 58% of the window height, with Hudson Bay near the center and the map facing the same way as in REND-04. Then run `/spacemodsky viewer auto`; a manual viewer overrides the craft sky.
2. `/spacemod craft spawn 0 64 20 0`, sit, `/tick freeze`, then `/spacemod craft orbit <id> earth circular 400`. Wait for `report` to say `craft <id>` and show Earth at yaw 90°, pitch 0°. Note Earth's `under` coordinates and visible map features. `/tick sprint 110897` returns to the same orbital position to within 0.1° on the report once the display clock settles. Compare reports: the shortest signed `under` longitude difference is about −23.2° (allow 0.2° for tick rounding and the report), with latitude effectively unchanged. Compare surface features when the disk is illuminated; its center and size should match the prior view.
3. `/tick unfreeze`, spawn a second craft nearby (for example at `60 64 20`), sit in it, freeze, and use `moon circular 5000` for its orbit. The Moon is about 29.9° across. To view the Earth-facing hemisphere, note Earth's reported yaw `Y` immediately after placement. Sprint approximately `992490 × ((−90 − Y) mod 360) / 360` ticks, rounded to a whole tick (use a nonnegative remainder; skip a zero sprint). This is the fraction of a lunar **craft** orbit needed to put the craft toward Earth from its initial +X position. After the sprint, Earth and Moon should be nearly opposite on the sky; the Moon's `under` should be near zero latitude and longitude (within about 23° in each). Look at the Moon to check the placement of the familiar near-side maria where illuminated. Automatic tests check the tighter libration bounds over multiple **Moon** orbits.
4. Save and reopen with a craft in orbit, reselect it if necessary, and confirm the map resumes from the saved clock and orbit. Freeze again for a stable comparison; the game may advance ticks on reopening before you freeze, so an exact equal-time comparison is the automated save/reload check. For a dedicated-server comparison, use `:mod:runServer`, `:mod:runClient` and `:mod:runClient2` with `online-mode=false` on the local test server. With both clients seated in the same craft, freeze and let both clocks settle; both reports should agree to 0.1° and show the same map orientation.

## Change history

| Date | Change |
| --- | --- |
| 2026-12-15 | Initial planning draft; reconciled interrupted drafts with the catalog, frame library, and live sky paths before approval. |
