# Draw the Sun, Earth, Moon and stars in the space dimension

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node REND-04 (`docs/roadmap.md`). The binding requirements are in `docs/tasks/REND-04-initial-celestial-rendering.md`, cited here as R1 to R8. That file wins over this one. The implementer never edits it; a requirement that proves wrong or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and dependent work stops.

Contract revision: not yet set. The implementer records it here at start with `git log -1 --format=%H main -- docs/tasks/REND-04-initial-celestial-rendering.md docs/decisions/CORE-02-coordinate-time-identity.md`.

## Purpose / Big Picture

Today the space dimension is plain black. After this work a player there sees the Earth below, with a day side, a night side and surface features, the Sun and Moon as small discs at their true size, and a field of stars. The sky is drawn as seen from a fixed astronomical position (400 km above the Earth by default). A debug command moves that position and reports where each body should appear, so a person can check the picture against numbers. Later, FLY-01 replaces the fixed position with a craft's real orbit, and the same code then shows the Earth moving past the windows.

## Progress

- [x] (2026-12-14) Planning: task spec and this ExecPlan drafted.
- [ ] Requester: approve.
- [ ] Milestone 1: scene calculations and unit tests.
- [ ] Milestone 2: generated geometry (body mesh, surface patterns, stars) and unit tests.
- [ ] Milestone 3: client rendering (shader, buffers, sky hook).
- [ ] Milestone 4: debug command.
- [ ] Milestone 5: validation and candidate C1.
- [ ] Requester: client checks and accept.

## Surprises & Discoveries

- Observation: Minecraft 1.21.1 puts view bobbing (which includes a sideways and vertical shift) and the nausea distortion into the projection matrix, while the model-view matrix passed to the sky holds only the camera rotation. Geometry placed a finite distance from the camera in the sky pass therefore wobbles when the player walks.
  Evidence: `GameRenderer.renderLevel` does `matrix4f.mul(posestack.last().pose())` with the `bobHurt`/`bobView` pose stack and then builds `matrix4f1` from the camera rotation alone.

- Observation: when a dimension's `renderSky` returns true, vanilla skips its own checks that hide the sky under blindness, darkness, lava and powder snow.
  Evidence: `LevelRenderer.renderSky` returns before the `getFluidInCamera` and `doesMobEffectBlockSky` tests.

## Decision Log

- Decision: every sky vertex is sent to the graphics card as a direction from the viewer (a point at infinity, written with fourth coordinate `w = 0`), by a small custom shader. No astronomical distance or position reaches the card.
  Rationale: R3. The subtraction of positions happens in `double` on the Java side, and only unit vectors and the ratio `R/d` (at most 1) are passed on, so single precision is ample. With `w = 0` the translation in the projection matrix (view bobbing) has no effect, and there is no near or far distance to clip against. The alternative, scaled spheres at a fixed distance drawn with vanilla shaders, wobbles with view bobbing and clips close to a surface.
  Date/Author: 2026-12-14, planning agent.

- Decision: a body is drawn as a whole sphere whose vertices are unit normals `n`; the shader computes the direction `c + ρ n`, where `c` is the unit direction to the centre and `ρ = R/d`. Back faces are culled and bodies are drawn farthest first with the depth test off.
  Rationale: this is the real sphere scaled by `1/d` about the viewer, so its outline is exact at every distance, from 1 km altitude to astronomical range, with one static mesh and no level-of-detail switching. Sorting disjoint spheres by `d² − R²` (squared distance to the horizon points) gives the right overlap order without a depth buffer.
  Date/Author: 2026-12-14, planning agent.

- Decision: the mesh is a cube-sphere (each face of a cube divided into a grid and pushed out to the unit sphere), about 96 cells along each edge, with one colour per vertex from deterministic 3D noise.
  Rationale: it has no poles or texture seam, needs no image file, and its features stay fixed to the astronomical axes (R5). The outline error at 96 cells is far inside R3's 0.5 %. The count may be raised if the Earth looks too coarse from `leo`; record the value used.
  Date/Author: 2026-12-14, planning agent.

- Decision: the scene calculations and generators are plain Java in a package `spacemod.sky` with no Minecraft imports, tested with JUnit in the `mod` project. `core` is not used.
  Rationale: the rendering calculations can then be tested without a game. Embedding `core` in the mod is PLAT-03's work, so this node does not depend on `core`'s vector type; it defines a minimal record of its own. CORE-03 later owns general frame transforms; this node implements only the fixed rotation `M`.
  Date/Author: 2026-12-14, planning agent.

- Decision: the stars are generated, not taken from a star catalogue.
  Rationale: no data or licence to manage (architecture §1 keeps real and generated data distinct), and a celestial data pipeline is DATA-01's work. Proposed; the requester confirms at approval.
  Date/Author: 2026-12-14, planning agent.

- Decision: the surface patterns are invented, not real continents or lunar maria.
  Rationale: the vision does not require geographic mapping, and real maps bring data provenance and body rotation with them. Proposed; the requester confirms at approval.
  Date/Author: 2026-12-14, planning agent.

- Decision: the debug command is a client command with its own root, `/spacemodsky`.
  Rationale: the sky is drawn on the client and the server holds no astronomical state until PLAT-03 and FLY-01, so no network message is needed. NeoForge runs client commands before server ones, so sharing the server's `/spacemod` root would invite clashes.
  Date/Author: 2026-12-14, planning agent. The requester confirms at approval.

- Decision: the sky source is a single value object (`SkyScene`) that the renderer reads each frame.
  Rationale: FLY-01 only has to supply a different scene. No interface or registry is added for it now.
  Date/Author: 2026-12-14, planning agent.

## Outcomes & Retrospective

Nothing implemented yet. The main risk is that the shader and the drawing can only be seen in a game window, which an agent session probably cannot open; unit tests cover the numbers and the meshes, not the picture.

## Context and Orientation

All paths are relative to the repository root, which for this work is the node's Git worktree on branch `node/REND-04-initial-celestial-rendering`. Never work in the main checkout.

The build has two Gradle projects: `core`, a pure-Java orbital library, and `mod`, the NeoForge 21.1.268 mod for Minecraft 1.21.1 (Java 21). `mod/build.gradle.kts` uses the ModDevGradle plugin and defines `runClient`, `runServer` (`-PsmokeStop` makes it stop itself) and `runGameTestServer`. `mod` has no unit tests yet; `gradle/libs.versions.toml` already names JUnit for `core`.

In the mod, `spacemod.SpaceMod` is the entry point and `spacemod.space.SpaceDimension.KEY` identifies the dimension `spacemod:space`. `spacemod/client/SpaceSkyEffects.java` is a client-only subclass of `DimensionSpecialEffects` (the object Minecraft asks how a dimension's sky looks), registered for that dimension through `RegisterDimensionSpecialEffectsEvent`. It currently only makes the sky black. NeoForge adds to that class a method `renderSky(level, ticks, partialTick, modelViewMatrix, camera, projectionMatrix, isFoggy, setupFog)`; returning true replaces vanilla's sky drawing. Client-only classes carry `@EventBusSubscriber(value = Dist.CLIENT)` so a dedicated server never loads them.

Terms. A shader is a small program run by the graphics card: the vertex shader places each corner of the geometry, the fragment shader colours each pixel. A uniform is a value set from Java and read by a shader. A vertex buffer (`com.mojang.blaze3d.vertex.VertexBuffer`) holds geometry on the card so it is uploaded once. The projection matrix maps camera-relative points to the screen. A point written with `w = 0` is a direction, infinitely far away. The limb is the visible edge of a body. A preset is a named viewer position.

The astronomical frame has +Z at ecliptic north and +X toward the J2000 vernal equinox, in metres. In the space dimension it maps to Minecraft axes by `M (X, Y, Z) = (X, Z, −Y)`: native +x east, +y up, +z south. Minecraft's view direction for yaw and pitch in degrees is `(−sin yaw · cos pitch, −sin pitch, cos yaw · cos pitch)`, so for a unit direction `(x, y, z)` the report uses `pitch = −asin(y)` and `yaw = atan2(−x, z)`. These definitions come from `docs/decisions/CORE-02-coordinate-time-identity.md`.

## Plan of Work

### Milestone 1: scene calculations

Add `mod/src/main/java/spacemod/sky/` with no Minecraft or NeoForge imports. `SkyVector` is a record of three doubles with the few operations needed and `toNative()` applying `M`. `SkyBody` is (id string, centre, radius). `SkyScene` is (bodies, viewer position), with the default bodies and presets of R2 as constants, commented as placeholders that BODY-01 and FLY-01 replace; a validating method that rejects viewers as in R7; and `view()`, returning for each body the native unit direction, `ρ = R/d`, angular diameter, distance, yaw and pitch, the unit direction from the body to the Sun (native), ordered farthest first by `d² − R²`.

In `mod/build.gradle.kts`, add `repositories { mavenCentral() }` if JUnit does not resolve without it, `testImplementation(platform(libs.junit.bom))`, `testImplementation(libs.junit.jupiter)`, `testRuntimeOnly(libs.junit.platform.launcher)` and `tasks.test { useJUnitPlatform() }`. These tests must not load Minecraft classes, so no Minecraft test dependency is added. Write `mod/src/test/java/spacemod/sky/SkySceneTest.java` covering the spec's first automated criterion. Take the expected numbers from the spec's requester checks and from hand calculation or `java.math.BigDecimal`, not from the code under test. At the end `./gradlew :mod:test` passes, and breaking `M`'s sign makes it fail.

### Milestone 2: geometry

In the same package add `SphereMesh`, producing quads of unit vectors for a cube-sphere with consistent outward winding; `SurfacePattern`, a deterministic noise function from a unit direction (in astronomical axes) to a colour, one palette for the Earth (oceans, land, ice caps) and one for the Moon (highlands and darker patches); and `StarField`, generating at least 1 500 stars from a fixed seed as (astronomical unit direction, angular size about 0.05° to 0.15°, brightness). Uniform directions come from drawing `z` uniformly in [−1, 1] and an azimuth uniformly. Test the second automated criterion. The mesh is closed if every edge is shared by exactly two quads after merging coincident vertices; the outline error is bounded by the smallest distance from the centre to any quad's plane.

### Milestone 3: rendering

Add shader files `mod/src/main/resources/assets/spacemod/shaders/core/celestial.json`, `.vsh` and `.fsh`, following the form of vanilla's `position_color` shader (vertex format position and colour, uniforms `ModelViewMat`, `ProjMat`, `ColorModulator`). Add uniforms `CentreDir` (vec3), `RadiusRatio` (float), `SunDir` (vec3) and `Unlit` (float). The vertex shader computes `dir = CentreDir + RadiusRatio * Position`, sets `gl_Position = ProjMat * ModelViewMat * vec4(dir, 0.0)` and then `gl_Position.z = 0.0` (mid-depth, so nothing is clipped by depth; points behind the camera have negative `w` and are still clipped). The colour is multiplied by `mix(ambient + (1 − ambient) · max(dot(Position, SunDir), 0), 1.0, Unlit)` with a small ambient such as 0.03, computed per pixel from the interpolated normal. Stars use the same shader with `CentreDir` zero, `RadiusRatio` one and `Unlit` one, each star a tiny quad of unit directions.

Add `spacemod/client/SkyRenderer.java`, which registers the shader through `RegisterShadersEvent` (mod event bus), builds the three vertex buffers (Earth mesh, Moon mesh, stars; the Sun is a plain-colour sphere) lazily on the render thread, converting astronomical directions to native ones before upload, and draws stars first and then the bodies in `SkyScene.view()` order, with depth test and depth writes off and face culling on, restoring the render state afterwards. In `SpaceSkyEffects`, override `renderSky` to return true after calling the renderer, and draw nothing when `isFoggy`, when `camera.getFluidInCamera()` is lava or powder snow, or when the camera's entity has blindness or darkness (R8). Rebuild nothing per frame.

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

`./gradlew build` succeeds and runs the new `spacemod.sky` tests along with `core`'s. The game tests and server smoke run succeed, and the server log has no error about a client class. Temporarily break `M` and confirm a test fails; restore it.

Try `./gradlew :mod:runClient` once. If the sandbox refuses to open a window, say so in the candidate and do not claim anything about the picture; in that case check the shader sources carefully against the vanilla `position_color` files in the Minecraft client resources jar under `mod/build/moddev/artifacts/`, because a shader error appears only when a client loads resources. The requester's six client checks are listed in the task spec under "Acceptance criteria"; repeat them in the candidate message with the commands to type.

Commit the candidate with `git commit --allow-empty` and subject `REND-04: candidate C1`, stating the contract revision, each command and its result, decisions that differ from this plan, and what was not checked.

## Idempotence and Recovery

All steps can be repeated. The node adds no saved data. Build output and `mod/run/` are ignored by Git. Stage files by name.

## Artifacts and Notes

Expected `/spacemodsky report` values for `leo`, computed independently from the R2 numbers: Sun yaw −90.000, pitch 0.003, diameter 0.533°; Earth pitch 90.000 (yaw is meaningless straight down), diameter 140.415°; Moon yaw 0.000, pitch 1.009, diameter 0.518°. For `moon`: Earth yaw 180.000, pitch 0.000, diameter 1.908°.

## Interfaces and Dependencies

At the end these exist: in `spacemod.sky`, `SkyVector`, `SkyBody`, `SkyScene` (with `view()` and the preset constants), `SphereMesh`, `SurfacePattern`, `StarField`; in `spacemod.client`, `SkyRenderer`, `SkyCommands` and the extended `SpaceSkyEffects`; the shader `spacemod:celestial`. FLY-01 will use `SkyScene` to supply real positions. No new library beyond JUnit for tests, which the repository already uses.

Revision note (2026-12-14, planning agent): first version.
