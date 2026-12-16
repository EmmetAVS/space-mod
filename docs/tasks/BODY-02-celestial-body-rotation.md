# BODY-02: Celestial body rotation

Roadmap node: **BODY-02** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for BODY-02 ("Catalog values cite their sources; tests check Earth's axis, direction and period, and that the Moon completes one turn per orbit with its near side towards Earth apart from the optical libration a constant rate implies (intended, not corrected); rendering tests pass with a supplied orientation that no constant-rate spin produces; orientation depends only on universe time (same after save and restart, on server and client, and whether an instant is reached in small steps or one large jump as under warp); game test plus requester review of the rendered Earth and Moon") and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`: §2 (universe time), §4 (body-fixed frames), §5 (the rotation `M` from astronomical to native axes).
- `docs/tasks/BODY-01-body-catalog.md`: R2 (body constants), R4 (orbital elements), R5 (element epoch). The Moon's orbital elements and Earth's gravitational parameter from this catalog set the Moon's rotation rate (R2 below).
- `docs/tasks/CORE-03-frames-and-time.md`: R5 (`BodyFixedFrame`, the frame of CORE-02 §4 with its velocity terms), used as an independent check of the orientation and of the frame the data describes.

## Objective

After this node the Earth and the Moon turn. A player in a craft in Earth orbit sees continents and oceans slide past the windows eastward, once per sidereal day, and a player in lunar orbit sees the Moon keep the same face towards the Earth through an entire orbit. Both follow from data in the body catalog and the authoritative universe clock: nothing is integrated, saved, synchronized or advanced per tick, so a server, a client, a restarted world and a `/tick sprint` jump all agree at the same instant.

The rendering keeps knowing nothing about the rotation model. The sky asks each body for its orientation at the scene's universe time and draws the body's surface map in it; a future rotational model can replace today's constant rate without touching the renderer.

## Terms

- **Body-fixed axes** of a body: CORE-02 §4's frame rotating with the body, given by a unit **spin axis** `k` (the north pole), a unit **reference direction** `i0` perpendicular to `k`, a constant **rate** `ω` in rad/s (positive by the right-hand rule about `k`) and the **angle at the epoch** `θ0`. At universe time `t`, seconds are `τ = t / 10⁶` and `θ = θ0 + ω τ`; the axes in astronomical components are `i = cos θ · i0 + sin θ · (k × i0)`, `j = k × i`, and `k`. The body-fixed x axis points at 0° latitude, 0° longitude; y at 0° latitude, 90° east; z at the north pole.
- **Orientation** of a body: its three body-fixed axes `(i, j, k)` at one universe time, in astronomical components. It is what a renderer needs to place a surface map, and it is a rotation from body-fixed components to astronomical components.
- **Sidereal period**: the time for the body to turn once relative to the stars, `2π / |ω|`.
- **Mean motion** of an orbit: `n = √(μ / a³)`, the average rate of increase of the mean anomaly, in rad/s.
- **Sub-Earth point**: the point of a body's surface where the Earth's centre stands vertically. Its body-fixed latitude and longitude say which part of the map faces the Earth.
- **Optical libration**: the apparent wobble of a body's face measured by an observer at its parent, which appears when a body turns at a constant rate while moving on an orbit that is not a circle in the body's equatorial plane. It is a geometric effect, not a physical oscillation.
- **Universe time**: CORE-02 §2's integer microsecond count `t`.

## Requirements

### R1. Where it lives

The rotation data and the evaluation of an orientation are in the headless `core` project, in package `spacemod.bodies`, and depend only on the JDK and existing `core` classes. `core` imports no Minecraft or NeoForge class and the build's core boundary check still passes. The mod consumes the result; the client renderer only draws with it. No new dependency.

### R2. Rotation data

Every body in the catalog has a rotation. The data, in SI units and radians:

| Body | Spin axis `k` | Reference direction `i0` | Rate `ω` (rad/s) | `θ0` | Source |
| --- | --- | --- | --- | --- | --- |
| `spacemod:sun` | (0, 0, 1) | (1, 0, 0) | 2.8653291 × 10⁻⁶ | 0 | Carrington sidereal rotation period 25.38 d (2 192 832 s), so `ω = 2π / 2 192 832`; the solar equator's 7.25° tilt to the ecliptic is ignored |
| `spacemod:earth` | (0, sin ε, cos ε) | (1, 0, 0) | 7.2921151467 × 10⁻⁵ | 0 | `ε` = 23.439291111° (J2000 mean obliquity), the tilt REND-04 R2 used; rate: the IAU 2000 Earth rotation angle rate, 1.00273781191135448 turns per 86 400 s = 7.2921151467 × 10⁻⁵ rad/s (a turn in 86 164.0989 s) |
| `spacemod:moon` | (0, 0, 1) | (cos λ̄, sin λ̄, 0), with λ̄ = `Ω + ω + M₀ + 180°` from the catalog's Moon elements = 38.5° | `n = √(μ_earth / a_moon³)` = 2.6490723 × 10⁻⁶ | 0 | `k` and the ecliptic-plane reference direction: this spec's model of synchronous rotation (the Moon's real 1.5° tilt, physical libration and the inclination of its equator are not modelled). `n` is the catalog's own mean motion, from BODY-01 R4's `a` and R2's Earth `μ`, so that exactly one turn happens per orbit of the same model |

- Each rate and each axis carries a non-empty provenance string in the code, naming the source or, for the Moon, the formula and the catalog values it uses. The ExecPlan records the provenance table and what could not be confirmed.
- The Moon's reference direction is derived from the catalog's Moon elements when the catalog is built, not typed in as a second copy of the numbers.
- The Sun's rotation is not observable in this node (the Sun has no surface map and is drawn unlit); it exists so that every body answers R3's call without special cases.

### R3. Orientation as a pure function of universe time

- `BodyCatalog.rotation(String id)` returns the body's `BodyRotation`: `spinAxis`, `referenceDirection`, `angularRate`, `angleAtZero`, `axisProvenance`, `rateProvenance`.
- `BodyRotation.axes(long t)` and `BodyCatalog.axes(String id, long t)` return a `BodyAxes(primeMeridian, east, pole)`: CORE-02 §4's `i`, `j`, `k` at universe time `t`, as `spacemod.orbit.Vector3` in astronomical components. Negative `t` is valid.
- The orientation is a pure function of `(id, t)`: it is not advanced, accumulated, cached, saved, synchronized or read from a clock anywhere in `core` or the mod. Calling it in any order, any number of times, at the same `t` gives bit-identical results on the same build and runtime; the answers after a save and restart, on server and client, and after any history of earlier calls, are the same.
- `θ` is not reduced modulo 2π before the trigonometric functions; results must not degrade inside the supported range of R4.
- An unknown body throws `IllegalArgumentException`. Infinite or NaN components throw `IllegalArgumentException`, as CORE-03 R8 requires of vector arguments.
- Accuracy: for `|t| ≤ 10¹⁵` µs (about 31 years) each returned axis is within `10⁻⁹` rad of the exact value of R2's formula in real arithmetic (about 6 mm on the Earth's surface). The unit test checks this against CORE-03's independent implementation: for any body-fixed unit vector `p`, `axes(t)` applied to `p` agrees with `new BodyFixedFrame(id, k, i0, ω, θ0).toInertial(new FixedState(p, ZERO), t).position()` to within `10⁻⁹` m.

### R4. The Earth

- Its spin axis is fixed at R2's `k`, tilted 23.439291111° from ecliptic north, and does not precess.
- At `t = 0` the axes equal REND-04 R2's placeholder orientation, so the requester's accepted `two-radii` view is unchanged: `i = (1, 0, 0)`, `j = (0, cos ε, −sin ε)`, `k = (0, sin ε, cos ε)`.
- It turns eastward (prograde about `k`) at R2's rate: a surface point moves from longitude 0 towards longitude 90° east.
- After one sidereal period, `2π / ω` = 86 164.0989 s, the axes return to the starting ones within `10⁻⁹` rad, at the nearest microsecond.

### R5. The Moon

- Its spin axis is ecliptic north and its rate is the mean motion of the catalog's Moon orbit, so exactly one turn happens per orbit: after one orbital period `T = 2π √(a³ / μ_earth)` = 2 371 843.623 s, the axes return to the starting ones within `10⁻⁹` rad, at the nearest microsecond.
- It turns prograde, in the same sense as its orbital motion.
- Its 0° longitude points at the Earth's mean direction at the element epoch (R2's λ̄), so the familiar near side faces the Earth and the wobble is centred on it: over any three consecutive orbits, sampled at least 100 000 times, the sub-Earth point stays within 6.5° of longitude and 5.2° of latitude of (0°, 0°), reaches both signs in both coordinates, and its total angular distance from the body-fixed 0°-longitude direction never exceeds 8°.
- The libration in R5's third bullet is intended and is not corrected: no physical libration, no precession and no adjustment of the rate to the orbit's true anomaly.

### R6. Rendering consumes an orientation

- Each body of a time-dependent sky scene carries, for a body with a surface map, its orientation at the scene's universe time, obtained from the catalog by `BodyCatalog.axes(id, t)`. A body without a surface map (the Sun) carries none. The preset scene carries REND-04's fixed orientations instead.
- The renderer draws a body's surface in that orientation. With `p = (cos φ cos λ, cos φ sin λ, sin φ)` the body-fixed unit vector of latitude `φ` and east longitude `λ`, the point of the surface appears, from the body's centre, in the direction `M (i p₁ + j p₂ + k p₃)` (CORE-02 §5's `M`), and the centre of the map (0° latitude, 0° longitude) appears there too. The drawn placement is within 0.5° of this, as REND-04 R5 requires, at every time.
- The rendering holds no rotation model. The classes that build and draw the sky's geometry and textures — `mod/src/main/java/spacemod/client/SkyRenderer.java`, `mod/src/main/java/spacemod/client/SkyTexture.java` and `mod/src/main/java/spacemod/sky/SphereMesh.java` — keep no spin axis, rate, period or angle for a body, compute no `θ`, and know nothing of which bodies turn: they apply the orientation supplied with the scene. An automated check in `./gradlew build` enforces this (a source scan, as PLAT-02's core boundary does): those three files may use the orientation type but must not contain `BodyRotation`, `BodyCatalog`, `BodyFixedFrame`, `angularRate`, `spinAxis`, `referenceDirection` or `angleAtZero`.
- The per-meridian turning of a body's mesh (`spacemod.sky.MapTurn`) is removed; the mesh is the same body-fixed sphere for every body, and the per-body rotation is what distinguishes them.
- The time-dependent scene (a craft's sky, FLY-01 R5) takes its orientations at the scene's universe time, and so changes only through `t`. The default preset scene of REND-04 is unchanged and has no time dependence: the Earth in it keeps REND-04's orientation, which equals R2's at `t = 0`, and the Moon keeps REND-04's placeholder orientation.
- `/spacemodsky report` gains, on the line of each drawn body that has a surface map, the body-fixed latitude and longitude of the surface point nearest the viewer (degrees, north and east positive), labelled `under`, computed from the scene's orientation and nothing else. It lets a rotation be read off without a game window: with the viewer fixed in inertial space, the `under` longitude falls by the angle the body has turned.
- REND-04's other requirements (R3 direction and size, R4 occlusion, R5 lighting and surfaces, R6 stars, R7's other items, R8) are unchanged.

### R7. Boundaries

- `core` still contains no game code and passes its boundary check; the mod adds no mandatory third-party dependency.
- Nothing about rotation is saved, sent over the network or kept on the server: there is no save format change and no message, and a dedicated server loads no client rendering classes.
- Orbital propagation, body positions and radii, the astronomical clock, the flight region, Minecraft terrain and lighting are unchanged. The Earth does not turn under the terrain; no day/night or sunlight effect is added.
- No precession, nutation, polar wander, tidal evolution, leap second or physical libration. Universe time is not tied to a real epoch, so the Earth's rotation phase is not the real Earth's (DATA-01, PLAT-03).
- No latitude or longitude in `core`, no surface frame, no gameplay effect of a body's orientation (WORLD-01 owns surfaces). The `under` item of R6 is a display diagnostic in the mod, computed from a scene's orientation; it is not an API and nothing reads it back.

## Changes to earlier requirements

This node implements rotation, which FLY-01 R5 and REND-04 already record as wanted but out of their scope. It therefore replaces, with the roadmap's authority:

- FLY-01 R5's sentence "The Moon's map is turned about ecliptic north so that its 0° longitude faces the Earth at all times, within 1°." The catalog's constant-rate rotation replaces the ad-hoc turning; the near side now faces the Earth only within the optical libration of R5 (up to 8°). Everything else in FLY-01 stands.
- FLY-01 R5's sentence "The Earth's map keeps REND-04's fixed orientation." The Earth's map in a craft's scene now turns with the Earth at R4's rate.
- REND-04 R2's "The bodies do not rotate." The bodies now turn in every time-dependent scene; the preset scene's placeholder orientations stand.
- REND-04 R5's phrase "placed by R2's orientations": for a time-dependent scene, maps are placed by R6's orientation at the scene's time.

`SkyBody`'s fields, `MapTurn` and the shape of the scene are not contract; changing them is this node's business.

## Development tests

Development tests in `core` and `mod` (JUnit, run through the Gradle wrapper) must check:

1. **Data and provenance.** Every rate and axis of R2 is exactly the stated value or formula; every provenance string is non-empty; the Moon's rate equals `√(μ_earth / a³)` computed from the catalog; the axes are orthogonal unit vectors; R2's Earth orientation equals REND-04's written-out values.
2. **Agreement with CORE-03.** For each body, and for `t` spread over ±10¹⁵ µs including negative and zero, R3's axes agree with `BodyFixedFrame.toInertial` to within `10⁻⁹` m on each axis and on random body-fixed unit vectors.
3. **Earth.** The axis is constant and equals R2's; the rate matches the sidereal period; after one sidereal period the axes return within `10⁻⁹` rad; a point on the equator at 0° longitude moves towards the body-fixed 90° east direction (its velocity `ω k × i` has a positive component along `j0`); at `t = 0` the axes equal REND-04's.
4. **Moon.** After one orbital period the axes return within `10⁻⁹` rad; the sub-Earth point stays inside R5's bounds over three orbits, takes both signs in longitude and latitude; the near-side direction at the epoch is within 6.5° of the Earth's direction.
5. **Purity and time-only dependence.** Repeated and reordered calls are bit-identical; a fresh catalog instance (a restart) gives identical values; negative times work; reaching `t` by one jump equals reaching it by composing many `Rotation.advanced` steps from `t0` within `10⁻⁹` rad; nothing in `core` or the mod holds a rotation between calls.
6. **Rendering.** A `SkyBody` given an orientation that the body's constant-rate model never produces is drawn exactly in it: the map centre, the north pole and the point at 90° east land on `M` of the supplied axes within `10⁻⁶` rad, and the rotated mesh covers the expected directions. A craft-based scene's orientations equal `BodyCatalog.axes(id, t)` at the scene's time; two scenes at different times differ by the expected angle; the default preset scene's orientations are unchanged. The `under` item is the latitude and longitude of the body-fixed direction of the line from the body's centre to the viewer, and with the viewer fixed it falls by exactly the angle the axes turn. The source check of R6 rejects a planted reference to the rotation model.
7. **Existing tests** for the sky, the mesh and the scene are updated to the new shape and still pass.

## Acceptance criteria

The level is V0: the candidate's development tests and evidence, plus the requester's review. There is no independent suite.

Automated, on the candidate:

- `./gradlew build` passes, including the tests of "Development tests" and its sibling suites.
- `./gradlew :mod:runGameTestServer` exits 0 with no failing test, and includes game tests that
  - build the sky from an orbiting craft at two server clock times and check that the Earth's and the Moon's orientations are `BodyCatalog.axes` at those times and differ by the angles R4 and R5 predict;
  - check that the Moon's near side faces the Earth at several clock times, using the craft's orbit in the catalog.
- `./gradlew :mod:runServer -PsmokeStop` exits 0.
- The candidate's message states the commands run and their results, what was not checked (an agent session cannot open a game window), and the exact commands for the requester's checks below.

Requester checks in `./gradlew :mod:runClient`, in a creative world with cheats, in `spacemod:space`:

1. **The default scene is unchanged.** With `/spacemodsky viewer two-radii`, FOV 90 and looking straight down, the Earth's disc is about 58 % of the window's height with Hudson Bay near the centre, as REND-04's check 2 found.
2. **The Earth turns at the expected rate.** `/spacemod craft spawn 0 64 20 0`, sit, `/spacemod craft orbit <id> earth circular 400`, `/tick freeze`. `/spacemodsky report` gives the Earth at yaw 90.0, pitch 0.0, with its `under` latitude and longitude. Sprint one orbit with `/tick sprint 110897` (5544.9 s, which is 23.167° of rotation at 15.041° per hour): the craft is back where it started, so the Earth's yaw and pitch are unchanged to within 0.1°, the `under` latitude is back where it was, and the `under` longitude has fallen by about 23.2° (the shortest way round). On screen the whole visible cap of the Earth — all the surface within 20° of the point below the craft — has shifted, so the coastline that was under the crosshair is now past the limb. Two more orbits (`/tick sprint 221794`) take the longitude down by about 46.3° in total.
3. **The Moon keeps one face towards the Earth.** `/spacemod craft spawn 60 64 20 0`, sit, `/spacemod craft orbit <id2> moon circular 5000`, `/tick freeze`. From 5 000 km the Moon is about 30° across and the dark maria of the near side fill the disc. `/spacemodsky report` gives the Moon's `under` latitude and longitude and the Earth's direction. Sprint until the Earth is nearly overhead (`report`'s Earth pitch near −90; from this orbit the Earth's pitch turns about 26° an hour): the Moon's `under` values are then both within 15° of 0, so the point below the craft, and so the features facing the Earth, are the near side's. The Moon turns once per lunar orbit with the optical libration R5 predicts and does not correct, so the near side stays towards the Earth at every clock time; the tests check the 6.5° by 5.2° bound over three orbits, which no practical sprint in game can reach (a quarter of a lunar orbit is 11.86 million ticks).
4. **Nothing rotation-like is saved.** Freeze with a distinctive coastline under the crosshair and note the Earth's `under` values. Save and quit, and reopen the world: the clock is still frozen, the same coastline is under the crosshair and the `under` values are unchanged, so the orientation came from the saved clock and not from anything saved about rotation. `/tick sprint 110897` (one orbit) then takes `under` longitude down by a further 23.2°.
5. **Server and client agree.** With a dedicated server and two clients seated in the same craft, both see the same features under the same view at the same clock time, and their `under` values agree to 0.1°.

## Out of scope

- Rotation of any body other than the Sun, Earth and Moon; more bodies, irregular rotation, precession.
- Physical libration, tidal locking and its evolution, tides, rotation-induced deformation, moment of inertia.
- Tying universe time to a real epoch, or the Earth's real rotation phase (DATA-01, PLAT-03).
- Sunlight on craft or terrain, shadows, day/night darkening, atmosphere, clouds and city lights.
- Latitude and longitude as an API, surface frames, surface maps as gameplay terrain, and any effect of rotation on orbits, physics, persistence or regions (WORLD-01, CORE-04, PERSIST-01). The `under` item of R6 is display only.
- Time warp (TIME-02). `/tick sprint` only advances the clock; orientation already follows any `t`.
- Rendering quality, texture resolution, the star field and shader compatibility (REND-04's own scope).

## Known limitations accepted by this spec

- The rotation data are round numbers tied to no real epoch: at `t = 0` the Earth's 0° meridian points along ecliptic +X, which is REND-04's accepted convention, not Greenwich. The Moon's orbit is BODY-01's model, so its rotation period is 27.4519 d rather than the real 27.32 d.
- The Sun's orientation is inert (no map), and the Moon's axis tilt, physical libration and the inclination of its equator are ignored.
- The preset scene is not time-dependent, so a player moving from it to a craft's scene can see the Moon's map turn in one step, along with the rest of the scene change that FLY-01 already notes.
- The Earth's rotation is visible only through the map: terrain, lighting and gravity in Minecraft are unchanged, so a player standing on a surface does not see the sky turn with the body.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-15 | First version. | Planning. |
