# Draw rotating Earth and Moon from the astronomical clock

Roadmap node: **BODY-02**. The [task spec](../../tasks/BODY-02-celestial-body-rotation.md) defines the contract; [the roadmap](../../roadmap.md) records the node's status. Maintain this ExecPlan under [PLANS.md](../../../PLANS.md), including the four living sections below.

## Purpose / Big Picture

From an orbiting craft, a player can return to the same point in an Earth orbit and see the planet's surface shifted eastward by the spin that took place in between. The Moon makes one turn per orbit, keeping its familiar face toward Earth with an apparent wobble caused by its eccentric, inclined orbit. The sky uses the rotation at the time it draws the craft's position. A player can read the surface coordinates directly below the viewer in `/spacemodsky report` and compare them with the visible features.

## Progress

- [x] (2026-12-15) Recovered both committed planning drafts; confirmed BODY-01, CORE-03 and FLY-01 are done on `main` and BODY-02 has no published spec or verification report.
- [x] (2026-12-15) Checked the catalog, CORE-03 frame code, sky/shader path, display clock, game test harness and earlier contracts. Recomputed the proposed lunar model independently and checked the bounds against the repository's executable Java catalog and frame code.
- [x] (2026-12-15) Reconciled the spec and active ExecPlan; removed the duplicate draft with erroneous Rust implementation and acceptance claims. Recorded the blocked baseline Gradle attempt below.
- [x] (2026-12-15) Requester approved the contract at `7b1a8ec1aa83d13a5bba53a0370a0c498ba773c2`.
- [x] (2026-12-15) M1: catalog data and CORE-03 orientation API; 482 core development tests passed via JDK 21 and JUnit Console 6.1.3 with the Gradle test task's tag exclusions.
- [x] (2026-12-15) M2: scene and renderer use the supplied basis; report includes `under`. All 54 Minecraft-free sky tests passed via JDK 21 and JUnit Console 6.1.3.
- [x] (2026-12-15) M3: add the two-clock-reading craft scene check, and extend the save/reload and wire-data GameTests to check equal-time orientations.
- [x] (2026-12-15) Gradle completed both `build` tasks, including the core boundary check and all 482 core and 95 mod unit tests.
- [x] (2026-12-15) M3: all 36 required GameTests passed (including `body02Sky`), the dedicated server loaded the space dimension and stopped cleanly, and candidate C1 records the automated evidence.
- [ ] Requester review: check the rendered Earth and Moon, reload, and compare live clients using the task spec's review steps.

## Surprises & Discoveries

- The existing `BodyFixedFrame` already normalizes the basis, computes `Math.fma(rate, t / 1e6, angleAtZero)`, and uses `StrictMath` trigonometry. Its `toInertial` serves both position and velocity. A second spin formula in `BodyRotation` would bypass the very frame the roadmap requires.
- `BodyCatalog.state(MOON, t)` gives Earth's origin **to** the Moon, in the Earth-centered frame with astronomical axes. Its negation points **from** the Moon to Earth. An independent JavaScript calculation solved Kepler's equation from the checked-in elements and sampled three periods; a separate Java probe then sampled the real catalog with `BodyFixedFrame.toFixed`. They agree to six decimal places on the extrema below. This checks the proposed model and the direction, before any BODY-02 feature exists.
- `SkyScene.viewer()` and `SkyBody.centre()` are already in astronomical axes. Use their difference directly for the report; converting it from native axes would rotate it a second time. Conversely the map matrix consumes body-fixed coordinates and has **native** output, since the shader adds it to the native center direction and uses its normal for lighting.
- `SkyState.drawn()` calls `craft.astroState(t)` at `DisplayClock.at(...)` and passes that result to `CraftSky.scene`. The clock can lag on a client as FLY-01 allows. A single absolute time must give the same axes; matching real-world frames across clients or before and after a game reopens is not an equal-time test.
- The prior draft compared `under` longitude one hour apart on a moving craft as if the viewer had stayed fixed. The Earth orbit check instead compares after a full craft orbit: 5544.865949 s, or 110897.319 ticks, for a 23.166861° turn. The surface cap visible from that orbit has angular radius 19.79° **at the planet's center**; a shift of 23.17° moves the old center outside that cap, but the two caps still overlap. For the Moon check, a circular craft orbit in the ecliptic cannot put Earth at pitch −90°. The corrected review uses Earth's yaw and checks approximate opposition instead.
- The initial implementer runs of `./gradlew :core:test` and a `--no-daemon` retry reproduced the directory error below. JDK 21 reported that the worktree root existed but was not writable. Compiling and running tests separately with class output in the approved temporary directory covered the core and sky code but did not validate the Gradle build.
- The resumed OpenCode session includes the harness fix from `d472fc6`. The wrapper now configures the projects and runs the core tests in the assigned worktree without a Gradle workaround.

## Decision Log

- Decision (2026-12-15, planner): expose the basis from `BodyFixedFrame` in `spacemod.frames`; keep rotation definitions in the catalog. Rationale: the same equations produce the gameplay frame and its map basis, while the renderer receives only three vectors. Keep the existing `Body` constructor and orbit methods unchanged; a small private catalog mapping can associate the frames with the three IDs.
- Decision (2026-12-15, planner): derive lunar phase from mean longitude plus π and use the body's own parent-relative mean motion. Rationale: a phase based on the true direction at the epoch would bias the wobble; a rate based on the real-world lunar period would drift against the catalog orbit.
- Decision (2026-12-15, planner): share a body-fixed mesh and write its native orientation through the existing shader uniform. Rationale: the current per-body baked mesh can only be turned about native up by `MapTurn`. Three supplied axes allow a tilted Earth and arbitrary test orientations with no spin calculation on the render side. Test the transform actually used and review the renderer's dependencies; a source-token blacklist is unnecessary and would not prove separation.
- Decision (2026-12-15, planner): keep the small `under` diagnostic from the first draft. Rationale: a requester can distinguish changes in the rotating surface from changes in where the craft is looking or whether the surface is lit.
- Decision (2026-12-15, implementer): use the same `axes` evaluation in both frame transforms, keeping the existing position and velocity arithmetic. Validate finite input for `BodyAxes` like other frame records, and check the frame's generated values before constructing the record to preserve its arithmetic-error convention.
- Decision (2026-12-15, implementer): presets supply their own fixed bases; the craft scene supplies the catalog basis at `AstroState.t()`. The draw and report paths use the same basis from the scene, converting to native axes only for drawing.
- Decision (2026-12-15, implementer): keep the save and wire checks in the existing fixtures that read world data from disk and round-trip the craft's synced data. Give the two-time scene check its own batch; it uses the live server clock without modifying it or relying on other batches' timings.

## Outcomes & Retrospective

The craft sky evaluates the catalog's body-fixed basis at the craft state's time, and the same orientation feeds the surface map and `under` diagnostic. Preset scenes retain the original map placement. The build completed with 577 passing unit tests and all 36 required GameTests passed. The GameTests cover the saved clock, the data a client receives, and both maps at two live server clock readings. The dedicated server loaded the space dimension and stopped cleanly. Actual client rendering and live two-client comparison remain for requester review.

## Context and Orientation

Run from the root of the assigned `node/BODY-02-celestial-body-rotation` worktree with Java 21 and the repository's Gradle wrapper. `core` is plain Java and independent of Minecraft; `mod` is the NeoForge project for Minecraft 1.21.1. Development JUnit tests are in each project's `src/test/java`; NeoForge game tests are server-side classes in the mod's `src/main/java/spacemod/gametest`.

The catalog in `core/src/main/java/spacemod/bodies/BodyCatalog.java` lists Sun, Earth and Moon in parent order. It uses `OrbitalElements.toState(...)` to make orbit anchors and propagates from `EPOCH_UT = 0`. A body's gravitational parameter `μ` describes the strength of its gravity; the Moon's mean motion is `sqrt(μ_earth / a³)`, where `a` is its semimajor axis (half the long diameter of the orbital ellipse). In `core/src/main/java/spacemod/frames/BodyFixedFrame.java`, a fixed spin axis `k`, perpendicular reference `i0`, signed rate `ω` and starting angle `θ0` define the basis at `t`: `i = i0 cos θ + (k × i0) sin θ`, `j = k × i`, `θ = θ0 + ω (t / 10⁶)`. The three vectors point to the prime meridian, 90° east, and the north pole. Universe time is integer microseconds, and normal game ticks advance it by 50 000 µs.

The server's clock is `mod/src/main/java/spacemod/clock/WorldClock.java`; `ClockSync.java` sends clock readings. `mod/src/main/java/spacemod/sky/DisplayClock.java` follows those readings and interpolates the time for drawing. `mod/src/main/java/spacemod/client/SkyState.java` selects either a manual scene, a time-dependent scene from an orbiting craft, or the default scene. In `mod/src/main/java/spacemod/sky/CraftSky.java`, `scene(catalog, craft)` places centers relative to the craft's central body; it currently looks up Earth solely to aim the Moon's map. `SkyScene.java` holds the preset Earth and Moon bases, viewer, Sun and body-view calculations. `SkyBody.java` currently carries the map's pole and prime meridian, or nulls for an unmapped body.

`mod/src/main/java/spacemod/client/SkyRenderer.java` currently builds one `SphereMesh` per body ID using baked preset axes and uses `mod/src/main/java/spacemod/sky/MapTurn.java` to turn the baked mesh at draw time. The vertex shader `mod/src/main/resources/assets/spacemod/shaders/core/celestial.vsh` multiplies by the `Orient` uniform, then adds the resulting surface vector scaled by radius/distance to `CentreDir`. `Orient` must send the result into native Minecraft axes `(X, Z, −Y)`. `mod/src/main/java/spacemod/client/SkyCommands.java`, `report(SkyScene)`, prints body-view data from the same scene-selection path.

## Plan of Work

### M1. Expose the CORE-03 basis and fill the catalog

Add `BodyAxes.java` next to `BodyFixedFrame.java`; its components are the three `Vector3` basis directions, in astronomical coordinates. The value represents a right-handed orthonormal basis. Add `BodyFixedFrame.axes(long t)` using the frame's existing normalized pole, `angle`, and `xAxis`. Reuse the existing basis evaluation within the position/velocity transforms where practical; keep their current arithmetic (including velocity terms), validation and error behavior. Keep the existing CORE-03 development tests passing. The new access must obey the frame's non-finite result convention (arithmetic error).

In `BodyCatalog.java`, move the existing Earth `μ` and Moon orbital elements into named constants so they can be reused for both rotation and the unchanged orbital anchors. Define the three rotations from the table in the task spec; store immutable `BodyFixedFrame` values indexed by catalog ID, with source comments beside the axis and rate declarations. The Earth starts at `i = (1, 0, 0)` and pole `(0, sin ε, cos ε)`. The Moon starts along `L = Ω + ω_orbit + M₀ + π`, using the actual `OrbitalElements` record accessors (`ascendingNode`, `argumentOfPeriapsis`, `meanAnomaly`). The Sun uses its rounded Carrington period. `axes(id, t)` follows the catalog's existing unknown-ID behavior and delegates to the corresponding frame. Leave `Body.java` and the orbit validation, epoch and propagation paths alone.

In `core/src/test/java/spacemod/bodies/BodyRotationTest.java` (new), check the initial bases and orthonormality, Earth tilt and positive quarter/full turns, lunar rate and full turn and a Sun phase check. Compare catalog axes at negative and positive instants including the range endpoints with a closed-form reference using the stated constants and a separately reduced phase. Measure small angular errors with `atan2(|u × v|, u · v)` or vector distance for unit vectors, rather than `acos(u · v)`, which loses resolution near equality. In `core/src/test/java/spacemod/frames/BodyFixedFrameTest.java`, exercise the new basis on a tilted frame with a nonzero initial angle and check its relationship to `toInertial` on the three coordinate unit vectors. This tests API consistency; it is not an independent calculation since both use CORE-03.

For the lunar test, sample 36 001 evenly spaced instants including both endpoints in `[0, 3T]`, rounded to microseconds. Get `p = -catalog.state(MOON, t).position()` (using `Vector3.scale(-1)`) and the components `(x,y,z) = (i·p, j·p, k·p)`. Longitude is `atan2(y,x)`, latitude `atan2(z,hypot(x,y))`, and angular distance from the near-side center `atan2(hypot(y,z),x)`. Check the bounds and both signs. Compare the axes at the same exact microsecond from fresh catalogs and following two clock histories (many small advances and one large advance); compare the doubles directly. Accumulating a separate rotation through `Rotation.advanced` would test a different model.

### M2. Pass the basis from scene to draw code

Replace `SkyBody`'s two orientation fields with a nullable `BodyAxes orientation` and keep `hasMap()` based on whether there is an orientation. Keep the current preset Earth and Moon axes in `SkyScene` (Moon `i = +Y`, `j = −X`, `k = +Z`); no clock access in presets. In `CraftSky.scene`, for Earth and Moon, set the orientation from `catalog.axes(body.id(), craft.t())`. Drop the separate Earth lookup used to aim the Moon. The Sun carries no basis. Leave viewer selection, Sun position, clipping, and time sourcing where they are.

Change `SphereMesh.build` to take only tessellation counts, with the default still 180 by 360 cells. Each vertex now holds the unit body-fixed vector `(cos φ cos λ, cos φ sin λ, sin φ)` at latitude `φ`, east longitude `λ`. Keep the existing texture coordinates `u = 0.5 + λ/2π`, `v = 0.5 − φ/π`, duplicated seam and winding. Add `mod/src/main/java/spacemod/sky/SkyOrientation.java` with a small `shaderMatrix(BodyAxes)` helper returning the column-major floats of `[M i, M j, M k]`. Use CORE-03's `NativeAxes.toNative(Vector3)` for each column. This helper is the production transform the tests exercise; it needs no Minecraft API.

In `SkyRenderer`, create one shared sphere buffer lazily on the render thread. Set `Orient` using `new Matrix3f().set(...)` as the current draw code does, with the new helper's columns or an identity for the uniform-colored Sun. Keep all other uniforms and texture selection. Remove `bakedOrientation`, `MapTurn.java` and `MapTurnTest.java` once the new path is in place. In `celestial.vsh`, adjust the attribute and uniform comments for body-fixed input and native output; the multiplication and lighting equations already fit. Leave `SkyTexture` alone.

Put the `under` geometry in `SkyScene`: with `p = viewer − centre`, compute the same body-fixed components and latitude/longitude as in M1. With a viewer exactly at a pole any longitude is equivalent; no precision claim applies there. In `SkyCommands.report`, append the formatted values only for mapped bodies, using `Locale.ROOT` and the existing `clean` convention for negative zero. Retain the original direction, diameter and distance fields.

Update `CraftSkyTest`, `SkySceneTest` and `SphereMeshTest` under `mod/src/test/java/spacemod/sky`: keep the existing placement, lighting, UV, winding, closure and outline coverage relevant to each changed test. Replace the old Moon-facing assertion with the scene-time orientation check and test that the presets still use their old axes. For a renderer test, give an Earth `SkyBody` a basis `(i,j,k) = (+Y,+Z,+X)`; no phase of the catalog Earth can put its pole along `+X`. Read the production matrix as the shader does (column-major), apply it to actual mesh vertices at the equatorial map center, 90° east, and north pole, and compare to the independently written native vectors `−Z`, `+Y`, `+X` respectively (within `10⁻⁶` rad). The three distinct directions catch a transposed or omitted transform. Test `under` at a known latitude/longitude for a nontrivial basis, and at a fixed nonpolar Earth viewer for two phases (shortest signed longitude difference equals minus the spin increment).

### M3. Exercise the clock, craft and scene together

Add `mod/src/main/java/spacemod/gametest/SkyGameTests.java` using `@GameTestHolder`, `@PrefixGameTestTemplate(false)` and `@GameTest(template = "empty", batch = "body02Sky")`, following `OrbitGameTests.java` and the named batches in `ClockGameTests.java`. Follow `CraftGameTests.Scene` for a separate numbered fixture, spawning and placing a craft in `earth circular 400`. Read `WorldClock.of(server(helper)).micros()` at placement and again after `thenIdle(40)`, as in `OrbitGameTests.orbitPlacedByCircular`; do not freeze the shared clock or fabricate the second reading. At each actual time call `craft.astroState(t).orElseThrow()` and `CraftSky.scene(Bodies.CATALOG, state)`. Assert the time and both map bases; check the signed angle between each body's two prime meridians against `ω Δt`, about its pole. At both times check the lunar near-side bounds using Earth center minus Moon center in that common scene frame; the line from Moon to craft is a different quantity. Close the fixture and succeed.

Extend `ClockGameTests.savedWithTheWorld` to compare axes at the same `micros` from the live clock and the independent on-disk reload already performed by `saveAndReadBack`. Extend `OrbitGameTests.clientDataReproducesTheState`, which already encodes/decodes the synced orbit tag, to compare scene orientations from the original and decoded states at a common time (use a clock reading passed through `ClockSync.CODEC` for the clock input). These tests reconstruct what the client uses; they don't exercise actual remote delivery or shader upload. Keep `DisplayClockTest`'s existing freeze and jump coverage. Requester review covers the live clients and draws.

## Concrete Steps

After approval, run from the assigned worktree root:

    ./gradlew :core:test
    ./gradlew :mod:test
    ./gradlew build
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop

Run the first command after M1, the second after M2, and the last three on the finished implementation. The tests should report `BUILD SUCCESSFUL`; see `core/build/test-results/test/` and `mod/build/test-results/test/`. `build` runs `checkCoreBoundary` and the existing suites as well as the new cases. Check `mod/run/gametest/logs/latest.log` for the `body02Sky` batch and a nonzero `GAME TESTS COMPLETE` count with all required tests passing. The smoke server should start and stop itself through the existing `smokeStop` property.

Commit each completed milestone with a `BODY-02:` subject and update this plan's progress as work proceeds. Submit `BODY-02: candidate C1` with the approved contract revision (`git log -1 --format=%H main --` followed by the task spec and the five paths listed under its Contract documents), exact commands and results, significant decisions, and any outstanding checks.

## Validation and Acceptance

The level is V0: the implementation's development tests and game tests are evidence, followed by requester review. The candidate results and earlier planning probe are recorded separately below. The task spec's **Requester review** gives the commands and expected outcomes: unchanged `two-radii`, a before/after Earth view separated by a whole craft orbit, a roughly 30° lunar disk seen from the Earth-facing side, and review after reload and on two clients. The south/north and east/west placements should agree with the report on an illuminated surface. If landmarks go the wrong way, check the matrix's column ordering and `M`; if the whole lunar map shows the far side, check the sign of Earth minus Moon and the added π. Treat a failed or skipped command as outstanding evidence.

## Idempotence and Recovery

This change has no save migration. Re-running the build and tests is safe; the game-test task clears its own scratch world and log. Commit source and documentation only. The plan intentionally keeps `SkyState`, `ClockSync`, `WorldClock` and craft persistence off the feature's production edit path. If local build configuration reports a sandbox or permission failure, record the command and error rather than interpreting an incomplete run as a pass.

## Artifacts and Notes

Candidate validation ran on macOS arm64 with Temurin 21.0.13.1 and Gradle 9.9.4. The smoke server used the project's previously approved `eula=true` in the ignored `mod/run/eula.txt`.

    ./gradlew build :mod:runGameTestServer :mod:runServer -PsmokeStop
    Core unit tests: 482 passed; mod unit tests: 95 passed; no failures or skips.
    GameTest: body02Sky batch ran; 36 GAME TESTS COMPLETE; all 36 required tests passed.
    Dedicated smoke: Space dimension spacemod:space loaded; Stopping server.
    BUILD SUCCESSFUL

Planning probe: compiled `core/src/main/java` with JDK 21 into the planner's approved temp directory, then used `jshell` and the existing `BodyCatalog.state` and `BodyFixedFrame.toFixed`. For each of the 36 001 samples above, it used the catalog's μ and a, a pole of +Z, and a reference direction 38.5° east of +X. The independent Kepler calculation used `a = 384400000 m`, `e = 0.0549`, `i = 5.145°`, `Ω = 125.08°`, `ω_orbit = 318.15°`, `M₀ = 135.27°`, and `μ_earth = 3.98600435507 × 10¹⁴ m³/s²`.

    Moon period: 2371843.623348489 s
    Lunar sub-Earth longitude: -6.408874° to +6.179849°
    Lunar sub-Earth latitude:  -5.145000° to +5.145000°
    Maximum angle from the Moon's prime meridian axis: 7.633405°
    5000 km lunar craft orbit: 49624.514713 s (992490.294 ticks)

Provenance checked during planning: the Earth pole is the existing REND-04 convention; ERFA's `eraEra00` implements the cited Earth-angle coefficient (one turn per day plus `0.00273781191135448` turns per day). SunPy lists the Carrington sidereal rate of 14.1844°/day, consistent with the rounded 25.38-day period used here. The Moon's axis and phase are model choices, with catalog inputs as above. The planning values do not claim real-world phases or an exact physical solar or lunar pole.

The planning baseline `./gradlew :core:test` exited 1 in Gradle project configuration: `Configuring project ':' without an existing directory is not allowed. The configured projectDirectory '/Users/aarush/dev/space-mod/.claude/worktrees/BODY-02-celestial-body-rotation' does not exist, can't be written to or is not a directory.` The worktree is readable and present; the planning sandbox's permissions are role-specific. No Gradle tests ran in that attempt.

## Interfaces and Dependencies

The only new core interface needed by callers is the orientation value and its two entry points:

    // spacemod.frames (Vector3 is spacemod.orbit.Vector3)
    public record BodyAxes(Vector3 primeMeridian, Vector3 east, Vector3 pole) {}
    public BodyAxes axes(long t);             // BodyFixedFrame

    // spacemod.bodies.BodyCatalog
    public BodyAxes axes(String id, long t);

The mod passes the basis in `SkyBody.orientation()` to `SkyOrientation.shaderMatrix(BodyAxes)`; `SphereMesh.build()` and `SphereMesh.build(int latCells, int lonCells)` provide body-fixed vertices. Put the report geometry behind a Minecraft-free `SkyScene` method returning the two angles. No new dependency, module, network message, save field or service is needed.

Revision note (2026-12-15, planner): replaced the interrupted drafts with one active plan. Used the real frame implementation, independently checked the lunar model, corrected the frame and viewer assumptions, narrowed the test claims to what each check can actually establish, and removed the out-of-tree Rust draft and its unsupported verification claims.

Revision note (2026-12-15, implementer): recorded the approved revision, completed and validated catalog rotation, and documented the Gradle configuration blocker.

Revision note (2026-12-15, implementer): recorded scene, renderer and report implementation and headless sky results. The `:mod:test` wrapper command encountered the same configuration error as `:core:test`; standalone sky tests use the approved temporary directory for class files and ImageIO's test cache.

Revision note (2026-12-15, implementer): recorded the GameTest coverage and the resumed wrapper run after the harness fix.

Revision note (2026-12-15, implementer): recorded the completed wrapper build, GameTests and dedicated-server smoke for candidate C1, and identified the remaining requester review.
