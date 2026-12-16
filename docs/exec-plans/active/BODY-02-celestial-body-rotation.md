# BODY-02: Celestial body rotation (ExecPlan)

Roadmap node: **BODY-02** in [the roadmap](../../roadmap.md). The binding requirements are in [the task spec](../../tasks/BODY-02-celestial-body-rotation.md); this plan does not restate them and where the two differ the spec governs. Verification level: V0.

This document follows [PLANS.md](../../../PLANS.md). It is a living document: the `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` sections must be kept up to date by the implementation agent, and a note at the bottom records each revision.

## Purpose

After this node the Earth and the Moon turn, and a player in a craft sees the surface of each body in the right place: continents sliding past once per sidereal day over the Earth, and the Moon keeping the same face towards the Earth through its orbit. Nothing about the turning is stored, sent or integrated; it is computed from the body's catalog data and the authoritative universe clock, so a server, a client, a restarted world and a `/tick sprint` jump agree at the same instant.

The work has two halves. The headless `core` project gains, for each body, a spin axis, a reference direction, an angular rate and a starting angle, plus one function that turns a universe time into the body's three body-fixed axes. The mod's sky stops turning maps by ad-hoc angles: every scene carries each body's orientation, and the renderer draws the surface map in it without knowing anything about rotation rates.

## Progress

- [x] (2026-12-15) Read the roadmap, PLANS.md, the verification policy, CORE-02 §2/§4/§5, CORE-03's `Rotation` and `BodyFixedFrame`, BODY-01's catalog, REND-04 and FLY-01.
- [x] (2026-12-15) Read the current code: `SkyBody`, `SkyScene`, `CraftSky`, `MapTurn`, `SphereMesh`, `SkyRenderer`, `celestial.vsh`, `SkyCommands`, `SkyState`, the sky unit tests, the game-test harness and the build scripts.
- [x] (2026-12-15) Measured the Moon's optical libration for the proposed data with a throwaway script (numbers in `Surprises & Discoveries`).
- [x] (2026-12-15) Drafted the task spec (`docs/tasks/BODY-02-celestial-body-rotation.md`).
- [x] (2026-12-15) Drafted this ExecPlan.
- [ ] Requester approves (`space-agent BODY-02 approve`).
- [ ] M1: core rotation data, `BodyAxes`, `BodyRotation` and their tests.
- [ ] M2: the sky scene, the renderer and the `under` report item; `MapTurn` removed; mod tests updated.
- [ ] M3: game tests, full build, smoke run and the candidate message.
- [ ] Verification (V0: none independent) and requester acceptance.

## Surprises & Discoveries

- Observation: the Moon's mean longitude at the element epoch is `Ω + ω + M₀` = 125.08° + 318.15° + 135.27° = 578.5°, i.e. 218.5°, so the Earth's mean direction from the Moon at the epoch is 38.5° (`+180°`). Using 38.5° as the Moon's reference direction keeps the sub-Earth point centred on the near side.

  Evidence, measured over three orbits at 200 000 samples with a throwaway Python script (the catalog's elements, the mean motion from `μ_earth / a³`):

      sub-Earth longitude   −6.409° … +6.180°
      sub-Earth latitude    −5.145° … +5.145°
      angle from (0°, 0°)   at most 7.634°
      orbital period        2 371 843.623 s = 27.4519 d

  Using the epoch *true* direction instead of the mean one gives an asymmetric swing of about ±10.7° and a bias, which the spec's 6.5°/5.2° bound rejects.

- Observation: the Earth's rotation rate has two published spellings that differ in the fourth decimal of a second. `7.2921150 × 10⁻⁵ rad/s` (eight digits, the value many references quote) gives a turn in 86 164.1006 s. The IAU 2000 Earth rotation angle rate, `1.00273781191135448` turns per 86 400 s = `7.2921151467 × 10⁻⁵ rad/s`, gives 86 164.0989 s. The spec pins the second; the first is 2 parts in 10⁶ off, which is 0.03° after a day and would show up in the requester's one-hour check.

- Observation: at 400 km above the Earth the visible cap is only ±19.8° of longitude wide (the disc is 140° across, but it is the *surface* that is foreshortened). One orbit of the craft is 5544.866 s, during which the Earth turns 23.167°, so the whole visible cap is replaced. A diagnostic that printed the *sky direction* of the map centre would swing by about 70° there, because of perspective, and would be useless for reading a rotation; hence the `under` latitude/longitude in the spec.

- Observation: the 400 km circular orbit's period is 110 897.3 ticks, so `/tick sprint 110897` leaves the craft 0.016 s (about 120 m) short of a full orbit — 0.001° of direction, which cannot disturb the check.

- Observation: a craft's own orbit is much faster than the Moon's rotation (a 100 km lunar orbit lasts about 2 h; the Moon turns 0.55° an hour). No practical in-game sprint shows the Moon's libration, so the spec puts the 6.5°/5.2° bound on the tests and asks the requester to confirm the near side only.

## Decision Log

- Decision: put the orientation type and the evaluation in `spacemod.bodies` (`BodyAxes`, `BodyRotation`, `BodyCatalog.axes`), as the spec's R1/R3 require, and carry `BodyAxes` in the mod's `SkyBody`.

  Rationale: the catalog is the only place that knows a body's data, and the scene must carry a value, not a model. The renderer then depends on a plain three-vector orientation.

  Date/Author: 2026-12-15, planner.

- Decision: the sphere mesh becomes body-fixed and identical for every body; the shader's `Orient` matrix is built from the orientation's three axes.

  Rationale: today the mesh is built with each body's fixed axes (REND-04's placeholders) and `MapTurn` turns it about native +y, which cannot express a tilted Earth turning. With the mesh in body-fixed components `p` and `Orient`'s columns equal to `i`, `j`, `k` converted by `SkyVector.toNative()` (CORE-02 §5's `M`), the shader computes `M (i p₁ + j p₂ + k p₃)` exactly as R6 requires. At `t = 0` the default scene's Earth and Moon produce the same picture as today, because their orientation constants are REND-04's.

  Date/Author: 2026-12-15, planner.

- Decision: keep the preset scene's orientations as literals in `SkyScene`, and give only the craft scene (and any future time-dependent scene) catalog orientations.

  Rationale: REND-04's accepted `two-radii` view and its Moon placeholder must not change with the clock, and the preset has no universe time. The literals are REND-04 R2's values written once; their equality with the catalog at `t = 0` (Earth) is a test.

  Date/Author: 2026-12-15, planner.

- Decision: implement the R6 source check as a JUnit test that scans the three renderer files, rather than a Gradle task.

  Rationale: `./gradlew build` runs the test, the scan can be fed a planted snippet in the same test (proving it rejects one), and it needs no new Gradle script. The core boundary check is a Gradle task because it must also inspect dependencies; this one inspects text only.

  Date/Author: 2026-12-15, planner.

- Decision: compute the `under` diagnostic in `SkyScene` (Minecraft-free, unit-testable) and only format it in `SkyCommands`.

  Rationale: the mod's JUnit tests load no Minecraft classes, so anything worth testing must live in `spacemod.sky`. The command tree stays a thin printer.

  Date/Author: 2026-12-15, planner.

- Decision: the Sun gets rotation data even though nothing draws it.

  Rationale: R2 requires every body to answer R3, and a special case in the catalog would be worse than an unobservable constant with a provenance note saying so.

  Date/Author: 2026-12-15, planner.

## Outcomes & Retrospective

Not started. The planning session produced the task spec and this plan; no production code was written. After the candidate is submitted this section records what was achieved, what the requester's checks showed, and what remains (for example a later node replacing the constant-rate model with precession or physical libration, or WORLD-01 giving surfaces a frame).

## Context and Orientation

The repository is a Minecraft space-simulation mod with two Gradle projects. `core` is a headless Java 21 library with no game imports (a boundary check enforces that) and holds the simulation; `mod` is the NeoForge 1.21.1 mod and holds the game integration. Tests live in `core/src/test/java` and `mod/src/test/java` and run as plain JUnit; game tests live in `mod/src/main/java/spacemod/gametest` and run on a headless dedicated server with `./gradlew :mod:runGameTestServer`.

Terms used below, all from CORE-02:

- **Universe time** `t` is an integer count of microseconds, owned by the server (`spacemod.clock.WorldClock`, `core`'s `UniverseTime`). A tick advances it by 50 000 µs.
- **Astronomical axes** have `+X` towards the vernal equinox, `+Z` ecliptic north; **native axes** are the space dimension's `(x, y, z)` = east, up, south. `M (X, Y, Z) = (X, Z, −Y)` maps the first to the second (`SkyVector.toNative()`).
- **Body-fixed axes** of a body are the unit vectors `i` (pointing at 0° latitude, 0° longitude), `j` (0° latitude, 90° east) and `k` (north pole), in astronomical components. With a spin axis `k`, a reference direction `i0` perpendicular to it, a rate `ω` and an angle `θ0` at `t = 0`, the angle is `θ = θ0 + ω t / 10⁶` and `i = cos θ · i0 + sin θ · (k × i0)`, `j = k × i`.

The files this node touches, and what they do today:

- `core/src/main/java/spacemod/bodies/BodyCatalog.java` holds the three bodies as a static list of `Body` records: `(id, parentId, mu, muProvenance, radius, radiusProvenance, atmosphereLimit, atmosphereProvenance, orbit)`. The Moon's `OrbitalElements` are built inline; the Earth's are built by `earthOrbit()`. `EPOCH_UT = 0`.
- `core/src/main/java/spacemod/bodies/Body.java` is that record.
- `core/src/main/java/spacemod/frames/Rotation.java` is CORE-03's unit-quaternion rotation with `advanced(angularVelocity, from, to)`; `core/src/main/java/spacemod/frames/BodyFixedFrame.java` is CORE-03's constant-rate body frame, built from `(body, k, i0, ω, θ0)`, with `toInertial(FixedState, t)` and `toFixed(AstroState)`. Both are independently verified and stay unchanged; they serve as the reference for the new evaluation.
- `mod/src/main/java/spacemod/sky/SkyBody.java` is `(id, centre, radius, spinAxis, primeMeridian)`, with null axes for the Sun.
- `mod/src/main/java/spacemod/sky/SkyScene.java` holds REND-04's preset bodies (`EARTH`, `SUN`, `MOON`, `DEFAULT_BODIES`), the viewer presets, `viewer`, `withViewer`, the `BodyView` record and `view()`.
- `mod/src/main/java/spacemod/sky/CraftSky.java` builds a scene from a craft: it places each catalog body in the craft's central-body frame and gives the Earth REND-04's axes and the Moon a prime meridian aimed at the Earth.
- `mod/src/main/java/spacemod/sky/MapTurn.java` computes a 3×3 native-axis rotation between two prime meridians about native +y; `SkyRenderer` uses it as the shader's `Orient` matrix. `SphereMesh.build(spinAxis, primeMeridian, latCells, lonCells)` builds one mesh per body with that body's axes already baked in and converted to native axes.
- `mod/src/main/java/spacemod/client/SkyRenderer.java` keeps one `VertexBuffer` per body id, built once from `bakedOrientation(body)` (the preset body), and draws each body with `Orient = MapTurn.between(baked, current)`.
- `mod/src/main/resources/assets/spacemod/shaders/core/celestial.vsh` computes `surface = Orient * Position` and then `dir = CentreDir + RadiusRatio * surface`; `normal = surface` feeds the lighting.
- `mod/src/main/java/spacemod/client/SkyCommands.java` holds `/spacemodsky report`, which prints one line per body: `id: yaw …, pitch …, … deg across, … km`.
- `mod/src/main/java/spacemod/clock/WorldClock.java` exposes `micros()` on the server; the client gets the clock through `ClockSync` and `DisplayClock`, and `SkyState.drawn()` builds the craft's scene each frame.
- `mod/src/main/java/spacemod/gametest/` holds the game tests; `CraftGameTests.Scene` is a helper that spawns craft, seats a fake player and runs commands, and `TestSupport` has `check`, `server`, `run`.

## Provenance

R2 of the spec fixes each body's axis and rate. The table below records where each value comes from and how far it was confirmed. The values were adopted from the following sources; a session that could not open a source says so, and the implementation agent confirms each and replaces "not re-opened" with what it found, as BODY-01 did for its constants.

| Value | Source | Confirmation |
| --- | --- | --- |
| Earth obliquity `ε` = 23.439291111° | The IAU 1976/1980 mean obliquity of the ecliptic, 23° 26′ 21.448″, the value REND-04 R2 already uses | Re-derived from the arcminutes (`26 + 21.448/60` minutes of arc) in this session; the IAU resolution itself was not re-opened. |
| Earth rate 7.2921151467 × 10⁻⁵ rad/s | IAU 2000 Earth rotation angle: `ERA = 2π(0.7790572732640 + 1.00273781191135448 T_u)`; the rate is `2π · 1.00273781191135448 / 86 400` | The arithmetic was checked in this session (86 164.0989 s per turn, 15.0411° an hour). The coefficient is quoted from the IAU 2000 precession-nutation material, **not re-opened**; the 8-digit variant 7.2921150 × 10⁻⁵ agrees to 2 parts in 10⁶. |
| Sun rate 2π / 2 192 832 rad/s | Carrington sidereal rotation period 25.38 d | Standard value, **not re-opened**. It is unobservable here (no surface map), so a later refinement changes nothing a player sees. |
| Sun axis (0, 0, 1) | The Sun's north pole of rotation taken as ecliptic north | The real solar equator is inclined about 7.25° to the ecliptic; this is ignored, and the spec says so. Not observable here. |
| Moon axis (0, 0, 1) and reference direction at `λ̄ = Ω + ω + M₀ + 180°` | This spec's model of synchronous rotation, with `λ̄` computed from BODY-01's Moon elements | Confirmed by computation in this session: `λ̄` = 38.5°, which is the Earth's mean direction from the Moon at the epoch. The Moon's real axis is tilted about 1.5° to the ecliptic and its equator to its orbit; not modelled, as R5 says. |
| Moon rate `√(μ_earth / a³)` | BODY-01 R2's Earth `μ` = 3.98600435507 × 10¹⁴ m³/s² and R4's Moon `a` = 384 400 000 m | Confirmed by computation: 2.6490723 × 10⁻⁶ rad/s, one turn in 27.4519 d. BODY-01's own provenance table covers both constants. |

What could not be confirmed in this session: the IAU 2000 rotation-angle coefficient and the Carrington period were not read from a primary document, and no source was found that states the Moon's model used here (it is this spec's construction). The first is a constant with a stated tolerance in the spec and a test that pins the data; the second is unobservable; the third is a deliberate simplification of R5.

## Plan of Work

### M1. Rotation data and orientation in `core`

Add three things to `core/src/main/java/spacemod/bodies/` and wire them into the catalog.

`BodyAxes.java` is a record of three `spacemod.orbit.Vector3` fields in astronomical components:

    public record BodyAxes(Vector3 primeMeridian, Vector3 east, Vector3 pole) {
        public BodyAxes { ... }

        public static BodyAxes of(Vector3 primeMeridian, Vector3 pole) { ... }
    }

The compact constructor rejects null or non-finite components and axes that are not unit and mutually perpendicular to within `1e-6` (the tolerance `spacemod.frames.BodyFixedFrame` uses), naming the offending vector in the message. `of` computes `east = pole × primeMeridian` and normalises nothing else; it exists so callers never write `j` by hand.

`BodyRotation.java` is a record with exactly the components R3 names:

    public record BodyRotation(Vector3 spinAxis, Vector3 referenceDirection, double angularRate,
            double angleAtZero, String axisProvenance, String rateProvenance) {
        public BodyRotation { ... }

        public BodyAxes axes(long t) { ... }
    }

The compact constructor validates finiteness, unit vectors and perpendicularity (as `BodyFixedFrame` does, including removing any component of the reference direction along the axis) and requires both provenance strings to be non-blank. `axes(t)` computes `tau = UniverseTime.secondsBetween(0, t)`, `theta = Math.fma(angularRate, tau, angleAtZero)` (one rounding instead of two), `i = i0 · cos θ + (k × i0) · sin θ` with `StrictMath.cos` and `StrictMath.sin` (bit-identical across JIT runs, as CORE-03's `Rotation` does), `j = k × i`, and returns `new BodyAxes(i, j, k)`. It does not reduce `θ` modulo 2π.

In `Body.java`, add a final component `BodyRotation rotation` and document it. `BodyCatalog` gains:

- a `private static final OrbitalElements MOON_ORBIT` built once (moving the inline constructor out), so the Moon's rotation can use the same numbers;
- a helper `moonRotation(OrbitalElements orbit)` that computes the mean longitude `lambdaBar = ascendingNode + argumentOfPeriapsis + meanAnomaly + Math.PI`, the reference direction `(cos lambdaBar, sin lambdaBar, 0)`, and the rate `Math.sqrt(earthMu / Math.pow(orbit.semiMajorAxis(), 3))`, with provenance strings naming the formula and the two catalog constants;
- the Sun's and Earth's `BodyRotation` constants with their provenance strings;
- `public BodyRotation rotation(String id)` and `public BodyAxes axes(String id, long t)`.

The Earth's rate is `7.2921151467e-5` and its axis is `(0, sin ε, cos ε)` with `ε = Math.toRadians(23.439291111)`; its `i0` is `(1, 0, 0)`. The Sun's axis is `(0, 0, 1)`, its `i0` `(1, 0, 0)`, its rate `2 * Math.PI / 2_192_832`. All `θ0` are zero.

Tests, in a new `core/src/test/java/spacemod/bodies/BodyRotationTest.java` (and additions to `BodyCatalogTest` where a catalog-level fact fits better), are the R3–R5 and development-test items of the spec: exact data and provenance, agreement with `BodyFixedFrame.toInertial` over ±10¹⁵ µs on the three axes and on pseudo-random body-fixed unit vectors, the Earth's axis/period/eastward direction and REND-04's `t = 0` axes, the Moon's period and its sub-Earth point over three orbits (a Newton solve for the true anomaly, or `BodyCatalog.stateRelativeTo("spacemod:moon", "spacemod:earth", t)`, which is independent of the new orientation code), purity and call-order independence, a fresh catalog instance giving the same values, and the one-jump-equals-many-steps comparison built by composing `new Rotation(...).advanced(k · ω, t0, t)` from `BodyAxes` at `t0`.

### M2. The sky scene and the renderer consume an orientation

`SkyBody` becomes `(id, centre, radius, BodyAxes orientation)`, with `orientation == null` for the Sun and `hasMap()` unchanged in meaning. `SkyScene` builds its preset bodies with literal orientations (Earth: `i = (1,0,0)`, `j = (0, cos ε, −sin ε)`, `k = (0, sin ε, cos ε)`; Moon: `i = (0,1,0)`, `j = (−1,0,0)`, `k = (0,0,1)`); it gains a `SkyScene.hasMap(String id)` (Earth and Moon) and a `surfaceBelow(SkyBody)` method returning a small record `SurfaceBelow(double latitudeDegrees, double longitudeDegrees)`, computed as `d = (viewer − centre)/|…|` in astronomical components (`SkyVector.fromNative()`), `latitude = asin(d · k)`, `longitude = atan2(d · j, d · i)` in degrees. `CraftSky.withMap` gives each mapped body `catalog.axes(body.id(), craft.t())` and the Sun null; it no longer computes any prime meridian from the Earth's position.

New `mod/src/main/java/spacemod/sky/SkyOrientation.java` holds the two pieces of geometry that both the renderer and the tests need:

    public static SkyVector direction(BodyAxes axes, SkyVector bodyFixed);
    public static float[] shaderMatrix(BodyAxes axes);

`direction` returns `M (i p₁ + j p₂ + k p₃)` as a native `SkyVector`: add `axes.primeMeridian().times(p.x())`, `axes.east().times(p.y())`, `axes.pole().times(p.z())` as `Vector3`, then convert the sum with `new SkyVector(...).toNative()`. `shaderMatrix` returns the nine floats, column-major, whose three columns are `i`, `j`, `k` converted by `SkyVector.toNative()`, ready for `new Matrix3f().set(...)` and for the `mat3` uniform.

`SphereMesh` becomes the body-fixed sphere with no axes arguments: `build(int latCells, int lonCells)` and `build()` for the default 180 × 360, each vertex `(cos φ cos λ, cos φ sin λ, sin φ, u, v)` with the same `u`, `v` rule and winding as today, and no `toNative()` step. Its class comment says the vertex is in body-fixed components and that the scene's orientation places it.

`SkyRenderer` keeps one static `VertexBuffer` for the body sphere, built lazily from `SphereMesh.build()`; for each body it sets `Orient` to `SkyOrientation.shaderMatrix(body.orientation())` (identity when `hasMap()` is false), keeps `CentreDir`, `RadiusRatio`, `SunDir` and `Unlit` as they are, and drops `bakedOrientation` and the per-id body buffers. `MapTurn` and `MapTurnTest` are deleted. `celestial.vsh` does not change.

`SkyCommands.report` appends `, under <lat>, <lon>` (one decimal place, `Locale.ROOT`) to the line of each body with a map, read from `scene.surfaceBelow(body)`; nothing else about the line changes.

Tests in `mod/src/test/java/spacemod/sky/`: update `CraftSkyTest` (the Moon's old `theMoonsZeroLongitudeFacesTheEarth` becomes a check against `catalog.axes`, the Earth's map orientation now changes with `t`, and the near side is checked through the catalog's states), `SkySceneTest` (new `SkyBody` shape, preset orientations unchanged, `surfaceBelow` against an independently computed latitude/longitude), and `SphereMeshTest` (identity mesh: map centre `(1,0,0)`, north pole `(0,0,1)`, 90° east `(0,1,0)`, the existing closure/area checks kept).

A new `SkyOrientationTest` is the spec's "rendering test with a supplied orientation that no constant-rate spin produces": take axes from an arbitrary unit quaternion (for example `new Rotation(0.5, 0.5, 0.5, 0.5)` applied to the three coordinate axes, converted back to `BodyAxes`, checking that no constant-rate path through the catalog produces them), and check that `direction` puts the map centre, the north pole and the point at 90° east within `1e-6` rad of `M` of the supplied axes, that `shaderMatrix`, read as a linear map acting on body-fixed components, agrees with `direction` on pseudo-random points, and that `surfaceBelow` inverts it. A second case uses the catalog's Earth at two times and checks the `under` longitude falls by exactly the angle the axes turn.

A new `RenderingBoundaryTest` reads `src/main/java/spacemod/client/SkyRenderer.java`, `src/main/java/spacemod/client/SkyTexture.java` and `src/main/java/spacemod/sky/SphereMesh.java` (relative to the `mod` project directory, which is the test working directory) and fails if any contains `BodyRotation`, `BodyCatalog`, `BodyFixedFrame`, `angularRate`, `spinAxis`, `referenceDirection` or `angleAtZero`; it also runs the same scan on a planted string containing `BodyCatalog` and asserts that the scan reports it, so the check is known to bite.

### M3. Game tests, build and evidence

Add `mod/src/main/java/spacemod/gametest/SkyGameTests.java`, following `OrbitGameTests`' use of `CraftGameTests.Scene` and `WorldClock.of(server(helper)).micros()`. One test spawns a craft, seats the operator, places it in a 400 km Earth orbit, then for `t` and `t + 3_600_000_000L` (one hour later) asks the craft for its astronomical state at that `t` (`craft.astroState(t)`), builds `CraftSky.scene(Bodies.CATALOG, state)` and checks that the Earth's and the Moon's orientations equal `Bodies.CATALOG.axes(id, t)` and that the Earth's `under` longitude and the angle between the two Earth orientations are the 15.041° an hour that R4 predicts. A second test, at several clock times, builds the catalog's Moon-to-Earth direction with `Bodies.CATALOG.stateRelativeTo(BodyCatalog.MOON, BodyCatalog.EARTH, t)` and checks that the Moon's `under`/sub-Earth point is on the near side within R5's 6.5°/5.2°.

Then run the whole build, the game-test server and the smoke server, and write the candidate message with the commands, results, decisions and limitations (no game window was opened; the rendering itself is the requester's check).

## Concrete Steps

All commands run from the worktree root, `node/BODY-02-celestial-body-rotation`.

1. M1. Edit the three core files, add the core test, then:

       ./gradlew :core:test

   Expect `BUILD SUCCESSFUL`; the new test class appears in `core/build/test-results/test/`. If the core boundary check has not run, `./gradlew :core:check` also runs `checkCoreBoundary`, which must stay silent.

2. M2. Edit the sky package, the renderer, the command and the mod tests; delete `MapTurn` and `MapTurnTest`; then:

       ./gradlew :mod:test

   Expect `BUILD SUCCESSFUL`. `SkyOrientationTest` and `RenderingBoundaryTest` are the new classes; deleting `MapTurn` without updating its test fails compilation, which is the intended order.

3. M2 evidence. Run `./gradlew build` (core boundary, core tests, mod tests, jar). Expect `BUILD SUCCESSFUL`.

4. M3. Add the game tests, then:

       ./gradlew :mod:runGameTestServer

   Expect exit code 0 and a log line in `mod/run/gametest/logs/latest.log` matching `n GAME TESTS COMPLETE` with `n` at least one more than before this node. The build task fails if the log reports no completed test.

5. M3. Smoke the dedicated server:

       ./gradlew :mod:runServer -PsmokeStop

   Expect exit code 0 and a log that shows the server started and stopped (the mod's autostop property ends it). A dedicated server must not load client rendering classes; the absence of a `NoClassDefFoundError` for `SkyRenderer`/`SkyState` in that log is the evidence.

6. Commit. Each milestone is its own commit whose message starts with `BODY-02:`; the last is `BODY-02: candidate C1` and states the contract revision (the approved spec's commit), the commands and results above, the significant decisions, the limitations, and the requester's check commands.

Environment note, as in earlier nodes: an agent session on this machine may need `--offline --no-daemon`, `JAVA_HOME` set to a JDK 21, `GRADLE_USER_HOME` pointed at the real cache and `-Djava.io.tmpdir` set to a writable directory. That is a session workaround and is reported in the candidate message, not committed.

## Validation and Acceptance

Acceptance is V0: the candidate's development tests and evidence plus the requester's review. There is no independent suite.

Automated, reproducible from the worktree:

- `./gradlew build` passes; the core suite includes the new rotation tests, the mod suite the new orientation and boundary tests.
- `./gradlew :mod:runGameTestServer` exits 0 and its log reports the completed game tests, including the two new sky tests.
- `./gradlew :mod:runServer -PsmokeStop` exits 0.

What a reader should be able to observe beyond compilation, in the requester's client (`./gradlew :mod:runClient`, creative, cheats, `spacemod:space`), is the spec's requester list. In short:

- `/spacemodsky viewer two-radii` still shows REND-04's accepted Earth (Hudson Bay near the centre at 58 % of the window height), because the preset scene's orientations are unchanged.
- A craft in a 400 km Earth orbit, frozen, then `/tick sprint 110897`, leaves the craft's view of the Earth's centre unchanged while the report's `under` longitude falls by 23.2°, and the visible coastline changes.
- A craft 5 000 km above the Moon sees the near side's maria, and with the Earth overhead the Moon's `under` is within 12° of (0°, 0°).
- A frozen world saved and reopened shows the same `under` values, and a further orbit's sprint changes them by another 23.2°.
- Two clients in the same craft agree to 0.1°.

If a value is off by more than its stated tolerance, the first places to look are the `Orient` column convention (a transpose shows the map rotating the wrong way), the sign of the Moon's reference direction (a 180° error puts the far side towards the Earth), and whether the preset scene accidentally took catalog orientations.

## Idempotence and Recovery

Every step is a source edit plus a Gradle run; re-running any command is safe, and Gradle rebuilds what changed. The game-test server deletes its own world and log before each run, so a failed run leaves no state behind; the smoke server writes only under `mod/run/`, which is not committed. Deleting `MapTurn` and its test is the only removal; if the renderer work must be parked mid-way, keep `MapTurn` until the new `Orient` path compiles and its test passes, then delete both in the same commit. No file outside this node's scope needs to be touched, and no generated file is committed.

## Artifacts and Notes

Planning-time measurements, from the throwaway script (the catalog's elements, `μ_earth = 3.98600435507e14`, `a = 384 400 000`, `e = 0.0549`, `i = 5.145°`, `Ω = 125.08°`, `ω = 318.15°`, `M₀ = 135.27°`):

    n = 2.649072327251152e-06 rad/s      T = 2 371 843.623 s = 27.451894 d
    λ̄ = 38.5°
    sub-Earth longitude  −6.409° … +6.180°      latitude  −5.145° … +5.145°
    worst angle from (0°, 0°)  7.634°

    Earth 400 km circular orbit: a = 6 771 008.8 m, T = 5544.8660 s = 110 897.3 ticks
    Earth rotation in T: 23.1669°   per hour: 15.0411°
    sidereal turn: 86 164.0989 s

    lunar craft at 5 000 km: a = 6 737 400 m, T = 49 624.5 s = 992 490 ticks
    Moon's disc from there: 29.89° across

The spec's numbers were checked against these and agree.

## Interfaces and Dependencies

No new library, module or service. The new API in `core`, which the mod and the tests use, is:

    package spacemod.bodies;

    public record BodyAxes(Vector3 primeMeridian, Vector3 east, Vector3 pole) {
        public static BodyAxes of(Vector3 primeMeridian, Vector3 pole);
    }

    public record BodyRotation(Vector3 spinAxis, Vector3 referenceDirection, double angularRate,
            double angleAtZero, String axisProvenance, String rateProvenance) {
        public BodyAxes axes(long t);
    }

    // in BodyCatalog
    public BodyRotation rotation(String id);
    public BodyAxes axes(String id, long t);

    // in Body
    BodyRotation rotation();

The new API in the mod, Minecraft-free except where noted:

    // spacemod.sky.SkyBody
    public record SkyBody(String id, SkyVector centre, double radius, BodyAxes orientation) {
        public boolean hasMap();
    }

    // spacemod.sky.SkyOrientation
    public static SkyVector direction(BodyAxes axes, SkyVector bodyFixed);
    public static float[] shaderMatrix(BodyAxes axes);

    // spacemod.sky.SkyScene
    public static boolean hasMap(String id);
    public record SurfaceBelow(double latitudeDegrees, double longitudeDegrees) {}
    public SurfaceBelow surfaceBelow(SkyBody body);

    // spacemod.sky.SphereMesh
    public static SphereMesh build(int latCells, int lonCells);
    public static SphereMesh build();

`SkyRenderer` (a client class) uses only `SkyBody.orientation()`, `SkyOrientation.shaderMatrix` and `SphereMesh`; it must not see `BodyRotation`, `BodyCatalog`, `BodyFixedFrame` or any rate, as the boundary test enforces. `SkyCommands` uses `SkyScene.surfaceBelow` for the `under` item and keeps its Minecraft imports.

---

Revision note (2026-12-15, planner): first version, written with the task spec. It records the planning measurements, the orientation/mesh/shader convention, the choice of the Moon's mean longitude and of the IAU 2000 Earth rate, the `under` diagnostic and the source-check design, so the implementation can start from this file alone.
