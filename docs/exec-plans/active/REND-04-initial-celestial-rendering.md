# Draw the Sun, Earth, Moon and stars in the space dimension

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node REND-04 (`docs/roadmap.md`). The binding requirements are in `docs/tasks/REND-04-initial-celestial-rendering.md`, cited here as R1 to R9. That file wins over this one. The implementer never edits it; a requirement that proves wrong or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and dependent work stops.

Contract revision: `e9675d979b852d5a172f70c82f0e955492ee1119` (`git log -1 --format=%H main -- docs/tasks/REND-04-initial-celestial-rendering.md docs/decisions/CORE-02-coordinate-time-identity.md`).

## Purpose / Big Picture

Today the space dimension is plain black. After this work a player there sees the Earth below, with a day side, a night side and its real continents and oceans, the Sun and Moon as small discs at their true size, and the real stars and constellations. The sky is drawn as seen from a fixed astronomical position (400 km above the Earth by default). A debug command moves that position and reports where each body should appear, so a person can check the picture against numbers. Later, FLY-01 replaces the fixed position with a craft's real orbit, and the same code then shows the Earth moving past the windows.

## Progress

- [x] (2026-12-14) Planning: task spec and this ExecPlan drafted.
- [x] (2026-12-14) Planning: revised for real data (requester); sources downloaded to scratch and checked.
- [x] (2026-12-14) Requester: approve.
- [x] (2026-12-14) Milestone 1: scene calculations and unit tests (`spacemod.sky.SkyVector/SkyBody/SkyScene`, `SkySceneTest`; breaking M's sign fails 5 tests).
- [x] (2026-12-14) Milestone 2: data files (`tools/sky/prepare_sky_data.py`, stars/maps/notice), `SphereMesh`, `StarCatalog` and tests (8 920 stars; mesh closed; reference points; maps >= 2048x1024). The script was run twice with identical output.
- [x] (2026-12-14) Milestone 3: client rendering (`celestial` and `celestial_star` shaders, `SkyRenderer`, `SkyTexture`, `SkyState`, `StarField`, `StarColour`, `SpaceSkyEffects.renderSky`). Compiles; not seen in a window.
- [x] (2026-12-14) Milestone 4: `/spacemodsky` client command (`SkyCommands`).
- [x] (2026-12-14) Milestone 5: validation and candidate C1 (`./gradlew build`, GameTest server and server smoke pass; the picture was not seen).
- [ ] Requester: client checks and accept.

## Surprises & Discoveries

- Observation: Minecraft 1.21.1 puts view bobbing (which includes a sideways and vertical shift) and the nausea distortion into the projection matrix, while the model-view matrix passed to the sky holds only the camera rotation. Geometry placed a finite distance from the camera in the sky pass therefore wobbles when the player walks.
  Evidence: `GameRenderer.renderLevel` does `matrix4f.mul(posestack.last().pose())` with the `bobHurt`/`bobView` pose stack and then builds `matrix4f1` from the camera rotation alone.

- Observation: when a dimension's `renderSky` returns true, vanilla skips its own checks that hide the sky under blindness, darkness, lava and powder snow.
  Evidence: `LevelRenderer.renderSky` returns before the `getFluidInCamera` and `doesMobEffectBlockSky` tests.

- Observation: the NASA image host `eoimages.gsfc.nasa.gov` refused the agent sandbox's proxy (502), while `assets.science.nasa.gov`, `svs.gsfc.nasa.gov` and `codeberg.org` work.
  Evidence: `curl: (56) CONNECT tunnel failed, response 502`; the other three returned 200.

- Observation: HYG v4.4 has 8 920 stars of magnitude 6.5 or brighter besides the Sun, 40 of them without a colour index. Its Sirius position converts to ecliptic longitude 104.082°, latitude −39.605°, matching published values.
  Evidence: a one-off Python check on the downloaded `hyg_v44.csv.gz` during planning.

## Decision Log

- Decision: a viewer exactly 1 km up is accepted despite floating-point rounding (altitude compared with a 1 micrometre tolerance); the angular radius is computed as `atan2(R, sqrt((d-R)(d+R)))`.
  Rationale: R7 says "less than 1 km" is rejected, and rounding in a square root would otherwise reject a viewer placed exactly on the limit; the atan2 form stays accurate near the surface where `asin` is ill-conditioned.
  Date/Author: 2026-12-14, implementer.

- Environment note: the sandbox's Gradle wrapper download stalled (10 s timeout); the distribution was fetched with curl into the wrapper dist directory and its SHA-256 matches `gradle-wrapper.properties`.

- Decision: every sky vertex is sent to the graphics card as a direction from the viewer (a point at infinity, written with fourth coordinate `w = 0`), by a small custom shader. No astronomical distance or position reaches the card.
  Rationale: R3. The subtraction of positions happens in `double` on the Java side, and only unit vectors and the ratio `R/d` (at most 1) are passed on, so single precision is ample. With `w = 0` the translation in the projection matrix (view bobbing) has no effect, and there is no near or far distance to clip against. The alternative, scaled spheres at a fixed distance drawn with vanilla shaders, wobbles with view bobbing and clips close to a surface.
  Date/Author: 2026-12-14, planning agent.

- Decision: a body is drawn as a whole sphere whose vertices are unit normals `n`; the shader computes the direction `c + ρ n`, where `c` is the unit direction to the centre and `ρ = R/d`. Back faces are culled and bodies are drawn farthest first with the depth test off.
  Rationale: this is the real sphere scaled by `1/d` about the viewer, so its outline is exact at every distance, from 1 km altitude to astronomical range, with one static mesh and no level-of-detail switching. Sorting disjoint spheres by `d² − R²` (squared distance to the horizon points) gives the right overlap order without a depth buffer.
  Date/Author: 2026-12-14, planning agent.

- Decision: the mesh is a latitude–longitude sphere in the body's own axes, 1° cells or finer, with a map coordinate per vertex; the duplicated column at ±180° keeps the map seamless. The Sun is the same mesh with a plain texture.
  Rationale: an equirectangular map can then be sampled by ordinary texture coordinates, with no seam or derivative trouble in the shader. The outline error of 1° cells is far inside R3's 0.5 %. This replaces the first draft's cube-sphere with vertex colours, which was too coarse for real coastlines.
  Date/Author: 2026-12-14, planning agent.

- Decision: the scene calculations, mesh and data parsing are plain Java in a package `spacemod.sky` with no Minecraft imports, tested with JUnit in the `mod` project. `core` is not used.
  Rationale: the rendering calculations can then be tested without a game. Embedding `core` in the mod is PLAT-03's work, so this node does not depend on `core`'s vector type; it defines a minimal record of its own. CORE-03 later owns general frame transforms; this node implements only the fixed rotation `M`.
  Date/Author: 2026-12-14, planning agent.

- Decision: use a real star catalogue and real Earth and Moon maps.
  Rationale: the requester's decision on the first draft, which proposed generated stars and invented surfaces.
  Date/Author: 2026-12-14, requester.

- Decision: the star catalogue is HYG v4.4.
  Rationale: it is the only candidate found with a clear open licence that allows commercial redistribution (CC BY-SA 4.0). The Yale Bright Star Catalogue states no licence, and the NASA archive that mirrors it says it cannot clear commercial use. ESA's Hipparcos catalogue is CC BY-NC. HYG itself is partly derived from Hipparcos, which is noted in the spec's limitations. Proposed; the requester confirms at approval.
  Date/Author: 2026-12-14, planning agent.

- Decision: the maps are NASA's Blue Marble: Next Generation (August, topography and bathymetry) and CGI Moon Kit colour map.
  Rationale: real, cloudless, global equirectangular maps that NASA allows to be reused with credit, including as texture maps; both are centred on 0° longitude. August has little northern sea ice and snow, so coastlines are clear.
  Date/Author: 2026-12-14, planning agent.

- Decision: commit the derived files (a star CSV of roughly 300 KB and two PNG maps of a few megabytes each), not the sources, plus the script that derives them.
  Rationale: builds stay offline and reproducible (R9), and the 13.6 MB HYG download and the 5400 × 2700 Earth image stay out of the repository. Minecraft's image loader reads PNG, not JPEG.
  Date/Author: 2026-12-14, planning agent.

- Decision: the debug command is a client command with its own root, `/spacemodsky`.
  Rationale: the sky is drawn on the client and the server holds no astronomical state until PLAT-03 and FLY-01, so no network message is needed. NeoForge runs client commands before server ones, so sharing the server's `/spacemod` root would invite clashes.
  Date/Author: 2026-12-14, planning agent. The requester confirms at approval.

- Decision: the sky source is a single value object (`SkyScene`) that the renderer reads each frame.
  Rationale: FLY-01 only has to supply a different scene. No interface or registry is added for it now.
  Date/Author: 2026-12-14, planning agent.

- Decision: the shaders set `gl_Position.z = 0.001` instead of 0.
  Rationale: with z = 0 the near clip plane falls at w = 0, so a triangle crossing it is clipped to a vertex at infinity. With a small positive constant the clip falls at w = 0.001, which is 89.99 degrees off the view axis and never visible; every visible point still has depth inside the clip volume. Depth test and depth writes are off, so the value is otherwise unused.
  Date/Author: 2026-12-14, implementer.

- Decision: stars are quads of directions with a radial fade in the fragment shader and additive blending (`POSITION_TEX_COLOR`), not hard-edged squares; size and peak brightness are monotone in magnitude (`StarField`).
  Rationale: R6 only requires that a smaller magnitude looks no fainter; round soft points look like stars, and monotone formulas are unit-testable.
  Date/Author: 2026-12-14, implementer.

- Decision: the sky is hidden also when vanilla's `isFoggy` argument is true (boss fog or foggy-at), as vanilla's own `renderSky` does.
  Date/Author: 2026-12-14, implementer.

## Outcomes & Retrospective

Candidate C1 delivers R1 to R9 as code and data. Unit tests (`./gradlew :mod:test`, 27 tests) cover the scene numbers, the mesh, the stars and the data files; `./gradlew build`, `:mod:runGameTestServer` (8 tests) and `:mod:runServer -PsmokeStop` pass. `runClient` could not be run in the agent sandbox (no window, no game assets), so the shaders, the face winding of the mesh (counter-clockwise from outside, tested numerically but not seen with culling on), the look of the stars and the requester checks 1 to 7 are unverified in a game. If a body shows its inside or nothing, the first suspects are the winding and the `w = 0` projection.

## Context and Orientation

All paths are relative to the repository root, which for this work is the node's Git worktree on branch `node/REND-04-initial-celestial-rendering`. Never work in the main checkout.

The build has two Gradle projects: `core`, a pure-Java orbital library, and `mod`, the NeoForge 21.1.268 mod for Minecraft 1.21.1 (Java 21). `mod/build.gradle.kts` uses the ModDevGradle plugin and defines `runClient`, `runServer` (`-PsmokeStop` makes it stop itself) and `runGameTestServer`. `mod` has no unit tests yet; `gradle/libs.versions.toml` already names JUnit for `core`.

In the mod, `spacemod.SpaceMod` is the entry point and `spacemod.space.SpaceDimension.KEY` identifies the dimension `spacemod:space`. `spacemod/client/SpaceSkyEffects.java` is a client-only subclass of `DimensionSpecialEffects` (the object Minecraft asks how a dimension's sky looks), registered for that dimension through `RegisterDimensionSpecialEffectsEvent`. It currently only makes the sky black. NeoForge adds to that class a method `renderSky(level, ticks, partialTick, modelViewMatrix, camera, projectionMatrix, isFoggy, setupFog)`; returning true replaces vanilla's sky drawing. Client-only classes carry `@EventBusSubscriber(value = Dist.CLIENT)` so a dedicated server never loads them.

Terms. A shader is a small program run by the graphics card: the vertex shader places each corner of the geometry, the fragment shader colours each pixel. A uniform is a value set from Java and read by a shader. A vertex buffer (`com.mojang.blaze3d.vertex.VertexBuffer`) holds geometry on the card so it is uploaded once. The projection matrix maps camera-relative points to the screen. A point written with `w = 0` is a direction, infinitely far away. The limb is the visible edge of a body. A preset is a named viewer position.

The astronomical frame has +Z at ecliptic north and +X toward the J2000 vernal equinox, in metres. In the space dimension it maps to Minecraft axes by `M (X, Y, Z) = (X, Z, −Y)`: native +x east, +y up, +z south. Minecraft's view direction for yaw and pitch in degrees is `(−sin yaw · cos pitch, −sin pitch, cos yaw · cos pitch)`, so for a unit direction `(x, y, z)` the report uses `pitch = −asin(y)` and `yaw = atan2(−x, z)`. These definitions come from `docs/decisions/CORE-02-coordinate-time-identity.md`.

A body's own axes are `k` (spin axis, north), `i0` (toward 0° latitude and longitude) and `j = k × i0` (toward 90° east); the point at latitude φ and east longitude λ is in the direction `cos φ cos λ i0 + cos φ sin λ j + sin φ k`. An equirectangular map is a rectangle whose horizontal position is longitude and vertical position latitude; both NASA maps have 0° longitude in the middle and north at the top, so the map coordinates are `u = 0.5 + λ/360°`, `v = 0.5 − φ/180°`. Apparent magnitude measures a star's brightness, smaller being brighter; the B−V colour index is about 0 for white-blue stars and 1.5 or more for red ones. Mipmaps are pre-shrunk copies of a texture used when it is drawn small, which prevents shimmering.

## Plan of Work

### Milestone 1: scene calculations

Add `mod/src/main/java/spacemod/sky/` with no Minecraft or NeoForge imports. `SkyVector` is a record of three doubles with the few operations needed and `toNative()` applying `M`. `SkyBody` is (id string, centre, radius, and for Earth and Moon the `k` and `i0` of R2). `SkyScene` is (bodies, viewer position), with the default bodies and presets of R2 as constants, commented as placeholders that BODY-01 and FLY-01 replace; a validating method that rejects viewers as in R7; and `view()`, returning for each body the native unit direction, `ρ = R/d`, angular diameter, distance, yaw and pitch, the unit direction from the body to the Sun (native), ordered farthest first by `d² − R²`.

In `mod/build.gradle.kts`, add `repositories { mavenCentral() }` if JUnit does not resolve without it, `testImplementation(platform(libs.junit.bom))`, `testImplementation(libs.junit.jupiter)`, `testRuntimeOnly(libs.junit.platform.launcher)` and `tasks.test { useJUnitPlatform() }`. These tests must not load Minecraft classes, so no Minecraft test dependency is added. Write `mod/src/test/java/spacemod/sky/SkySceneTest.java` covering the spec's first automated criterion. Take the expected numbers from the spec's requester checks and from hand calculation or `java.math.BigDecimal`, not from the code under test. At the end `./gradlew :mod:test` passes, and breaking `M`'s sign makes it fail.

### Milestone 2: data and geometry

Write `tools/sky/prepare_sky_data.py`, with `tools/sky/requirements.txt` pinning Pillow (the pattern of `tools/reference/`). It takes a download directory, fetches any missing source, checks each SHA-256 and writes the shipped files. The sources, with the hashes observed during planning, are:

    https://codeberg.org/astronexus/hyg/media/branch/main/data/hyg/CURRENT/hyg_v44.csv.gz
      00b349893b9a53106dd488d8371e8d2fa586043e500bb3cdb8bff3931682197d
    https://assets.science.nasa.gov/content/dam/science/esd/eo/images/bmng/bmng-topography-bathymetry/august/world.topo.bathy.200408.3x5400x2700.jpg
      f76d7b94445e8975a755c849ddaa93ed07b7e01118fb0b7e6bc5546a68c18d5c
    https://svs.gsfc.nasa.gov/vis/a000000/a004700/a004720/lroc_color_2k.jpg
      f7130a1822681fa7512d7dcfd40db8c10b9ba4f06777910348698260ed7a2170

The HYG URL follows the project's main branch, so a later release may change the file; the hash check then fails, and the URL should be pinned to the matching commit. The script writes `mod/src/main/resources/assets/spacemod/sky/stars.csv` (columns HYG id, right ascension in degrees, declination in degrees, magnitude, colour index or empty; rows with `proper` equal to `Sol` dropped; magnitude 6.5 or brighter; HYG gives right ascension in hours, so multiply by 15), `textures/sky/earth.png` (2048 × 1024, downscaled with a Lanczos filter) and `textures/sky/moon.png` (2048 × 1024, format conversion only) under the same assets directory, and `sky/NOTICE.md` there with the content R9 requires (credit lines "NASA Earth Observatory" and "NASA's Scientific Visualization Studio"; for the stars, HYG by the astronexus project, CC BY-SA 4.0, https://creativecommons.org/licenses/by-sa/4.0/, filtered and reduced to five columns).

In `spacemod.sky` add `SphereMesh`, producing latitude–longitude quads of unit normals with map coordinates and consistent outward winding, oriented by a body's `k` and `i0`; and `StarCatalog`, parsing the CSV into astronomical unit directions (equatorial to these axes: `X = x`, `Y = y cos ε + z sin ε`, `Z = −y sin ε + z cos ε`), magnitude and colour. Test the second automated criterion. The mesh is closed if every edge is shared by exactly two faces after merging coincident vertices (the pole cells are triangles or degenerate quads); the outline error is bounded by the smallest distance from the centre to any face's plane. Expected ecliptic longitude and latitude of the named stars: Sirius 104.08°, −39.61°; Polaris 88.57°, 66.10°; Vega 285.32°, 61.73°; Betelgeuse 88.75°, −16.03°.

### Milestone 3: rendering

Add shader files `mod/src/main/resources/assets/spacemod/shaders/core/celestial.json`, `.vsh` and `.fsh`, following the form of vanilla's `position_tex` shader (vertex format position and map coordinate, sampler `Sampler0`, uniforms `ModelViewMat`, `ProjMat`, `ColorModulator`), and a second set `celestial_star` following `position_color` for the stars. Give the body shader uniforms `CentreDir` (vec3), `RadiusRatio` (float), `SunDir` (vec3) and `Unlit` (float). The vertex shader computes `dir = CentreDir + RadiusRatio * Position`, sets `gl_Position = ProjMat * ModelViewMat * vec4(dir, 0.0)` and then `gl_Position.z = 0.0` (mid-depth, so nothing is clipped by depth; points behind the camera have negative `w` and are still clipped). The map colour is multiplied by `mix(ambient + (1 − ambient) · max(dot(Position, SunDir), 0), 1.0, Unlit)` with a small ambient such as 0.03, computed per pixel from the interpolated normal. The star shader places each vertex at `vec4(Position, 0.0)` the same way, each star a tiny quad of unit directions whose size and brightness grow as magnitude falls; map B−V to a colour with a small table.

Add `spacemod/client/SkyRenderer.java`, which registers the shader through `RegisterShadersEvent` (mod event bus), builds the vertex buffers (Earth, Moon, Sun, stars) lazily on the render thread, converting astronomical directions to native ones before upload, loads the maps with mipmaps (vanilla's plain texture loader makes none, so upload them through a texture class of its own using `MipmapGenerator` or equivalent) and linear filtering, and draws stars first and then the bodies in `SkyScene.view()` order, with depth test and depth writes off and face culling on, restoring the render state afterwards. In `SpaceSkyEffects`, override `renderSky` to return true after calling the renderer, and draw nothing when `isFoggy`, when `camera.getFluidInCamera()` is lava or powder snow, or when the camera's entity has blindness or darkness (R8). Rebuild nothing per frame.

If the `w = 0` approach cannot be made to work in the game, record the evidence here and use instead spheres of radius `D·R/d` at `D·c` with `D = 50`, drawn with a projection matrix that omits the bobbing translation; R3 is unchanged either way.

### Milestone 4: command

Add `spacemod/client/SkyCommands.java`, listening for `RegisterClientCommandsEvent`, with the tree of R7 and `requires(source -> source.hasPermission(2))`. It holds the current `SkyScene` for the renderer and resets it on `ClientPlayerNetworkEvent.LoggingOut`. Argument validation is `SkyScene`'s, so it is already unit-tested.

### Milestone 5: validation

Run everything under Validation, fix what fails, update this plan and commit the candidate.

## Concrete Steps

At the start, bring in the approved spec, record the contract revision at the top of this file and commit:

    git merge main

From the worktree root on an unrestricted machine, with a Java 21 `JAVA_HOME`:

    ./gradlew build
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop

In an agent sandbox the plain commands fail (proxy, Gradle home, asset download). Use the wrapper script, seeding script, host list and `-x downloadAssets` placeholder given under "Concrete Steps" in `docs/exec-plans/completed/PLAT-02-mod-skeleton.md`. Never commit those workarounds, and delete the daemon logs as described there.

Each milestone ends with its tests passing, a `Progress` update and a commit starting `REND-04:`.

## Validation and Acceptance

`python3 tools/sky/prepare_sky_data.py <download dir>` run twice leaves `git status` clean. `./gradlew build` succeeds and runs the new `spacemod.sky` tests along with `core`'s. The game tests and server smoke run succeed, and the server log has no error about a client class. Temporarily break `M` and confirm a test fails; restore it.

Try `./gradlew :mod:runClient` once. If the sandbox refuses to open a window, say so in the candidate and do not claim anything about the picture; in that case check the shader sources carefully against the vanilla `position_color` files in the Minecraft client resources jar under `mod/build/moddev/artifacts/`, because a shader error appears only when a client loads resources. The requester's seven client checks are listed in the task spec under "Acceptance criteria"; repeat them in the candidate message with the commands to type.

Commit the candidate with `git commit --allow-empty` and subject `REND-04: candidate C1`, stating the contract revision, each command and its result, decisions that differ from this plan, and what was not checked.

## Idempotence and Recovery

All steps can be repeated; the data script overwrites its outputs deterministically. Put its downloads in `$TMPDIR` or another directory outside the repository. The node adds no saved data. Build output and `mod/run/` are ignored by Git. Stage files by name.

## Artifacts and Notes

Expected `/spacemodsky report` values for `leo`, computed independently from the R2 numbers: Sun yaw −90.000, pitch 0.003, diameter 0.533°; Earth pitch 90.000 (yaw is meaningless straight down), diameter 140.415°; Moon yaw 0.000, pitch 1.009, diameter 0.518°. For `moon`: Earth yaw 180.000, pitch 0.000, diameter 1.908°.

## Interfaces and Dependencies

At the end these exist: in `spacemod.sky`, `SkyVector`, `SkyBody`, `SkyScene` (with `view()` and the preset constants), `SphereMesh`, `StarCatalog`; in `spacemod.client`, `SkyRenderer`, `SkyCommands` and the extended `SpaceSkyEffects`; the shaders `spacemod:celestial` and `spacemod:celestial_star`; the assets and notice under `assets/spacemod/`, and `tools/sky/`. FLY-01 will use `SkyScene` to supply real positions. No new library in the mod beyond JUnit for tests, which the repository already uses; the data script needs Pillow, only when data is regenerated.

Revision note (2026-12-14, planning agent): first version.

Revision note (2026-12-14, planning agent): the requester asked for a real star catalogue and real surface data. Added the data sources, script, body orientations and textured mesh; removed the generated stars and surface patterns.
