# Minimal navigation instruments for the placeholder craft (roadmap node UI-02)


This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node UI-02 in `docs/roadmap.md`. The binding requirements are in the task spec `docs/tasks/UI-02-navigation-instruments.md` as approved on `main`, together with the contract document it lists. Where this plan and the approved spec differ, the spec wins. This plan restates the first version of that spec; at the start of implementation, record the contract revision here (the output of `git log -1 --format=%H main -- docs/tasks/UI-02-navigation-instruments.md docs/decisions/CORE-02-coordinate-time-identity.md`) and name it in every candidate message.

Contract revision: `6d1a533d38227436e60d4275b4e891c77afad146`.


## Purpose / Big Picture


Today the only way to read a craft's orbit is `/spacemod craft orbit <id> info`, which prints a paragraph into chat once. A player flying the craft has no continuous instrument panel. After this work, a player seated in a craft in the space dimension sees a small panel in the top-left corner of the screen with the craft's central body, altitude, speed, apoapsis, periapsis, orbital period, a fuel row and the craft's astronomical position. The numbers are computed from exactly the same core orbit and world clock as the sky, and they update as the craft coasts: with the game frozen after `/spacemod craft orbit <id> earth circular 400`, the panel reads `Earth`, `ALT 400.0 km`, `SPEED 7,672.6 m/s`, `Ap 400.0 km`, `Pe 400.0 km`, `PERIOD 1h 32m 25s`, `FUEL not modelled` and `POS 6,771.0 / 0.0 / 0.0 km`.

The panel is also the visible answer to "the instruments are separate from Minecraft coordinates". Nothing on it is a block position. Its position line is the craft's astronomical position in its central body's frame, which for that orbit is 6,771 km from the Earth's centre while the craft itself stays at the Minecraft position it was spawned at.

The fuel row is present from the start but reads `not modelled`, because the placeholder craft has no propellant model until CTRL-01 adds one. The row and its formatting are built now so that CTRL-01 fills in one value instead of redesigning the panel; inventing a fuel number in this node would show the player something false and would conflict with CTRL-01's model.


## Progress


- [x] (2026-12-15) Planning: recovered the repository state (FLY-01 is done and accepted; UI-02 is `not-started`; this branch has no earlier UI-02 artifacts), read FLY-01's spec and completed ExecPlan, the relevant mod and core sources, `CORE-02`, `PLANS.md` and the verification policy, and checked the NeoForge 21.1.268 GUI-layer API and Minecraft 1.21.1 HUD classes against the compiled jars in the Gradle cache.
- [x] (2026-12-15) Planning: wrote the task spec and this plan on the node branch.
- [x] (2026-12-15) Recovered the approved contract from `main`; FLY-01 is done and UI-02 is in progress.
- [x] (2026-12-15) M1: wrote Minecraft-free readings, panel text and development tests in `spacemod.instruments`.
- [x] (2026-12-15) M1 supplemental validation: ran all 107 mod unit tests with Java 21 and JUnit 6.1.3, with no Minecraft classes on the classpath.
- [x] (2026-12-15) M2: added the per-tick panel and HUD layer using the sky's display clock; compiled against the cached NeoForge 21.1.268 artifacts.
- [x] (2026-12-15) M3: wrote the synced-orbit game tests and compiled all main Java sources, including the game tests.
- [x] (2026-12-15) Recovered Gradle configuration after merging the launcher fix in `d472fc6`; the wrapper now reaches compilation and test tasks.
- [x] (2026-12-15) Reviewed the HUD and development tests against the approved contract. The branch leaves the contract, simulation core, commands and network messages unchanged.
- [x] (2026-12-15) The Gradle build passed: 477 core and 107 mod unit tests, no failures, errors or skips. A standalone `./gradlew build` also exited 0.
- [x] (2026-12-15) Required validation: all 38 game tests passed and the dedicated server reached startup, loaded the space dimension and stopped cleanly.
- [x] (2026-12-15) M4: submit `UI-02: candidate C1` with passing development evidence and the requester's check instructions.
- [x] (2026-12-16) Recorded the requester's screenshots and passing two-client check on C1.
- [x] (2026-12-16) Scoped a flaky `list` assertion to its own craft and reran all required Gradle checks for C2.
- [x] (2026-12-16) Built and validated C3's instrument card: emphasized altitude and speed, separated the body-centered position, and added the compact status and narrow-view layouts.
- [x] (2026-12-16) Recorded the requester's positive single-player review of the revised card.
- [ ] Requester decision on the collapsible card requirement below.


## Surprises & Discoveries


- Observation: Gradle 9.9.4 rejects this worktree at configuration, before compiling or testing.
  Evidence: `./gradlew :mod:test` and `./gradlew --no-daemon :mod:test` both report `Configuring project ':' without an existing directory is not allowed` with the current worktree path. The directory exists; `test -w "$PWD"` returns 1 in the session despite source edits working.

- Observation: the original Seatbelt profile denied `file-write*` on the worktree root itself (`tools/harness/backends.py`, `seatbelt_profile`). All three required commands initially hit the same configuration error. The launcher fix in `d472fc6`, now merged, allows the specific write-access check Gradle needs and supplies a session-local JVM temporary directory. Git commits succeeded in the original session, though automatic maintenance reported `Unable to create '/Users/aarush/dev/space-mod/.git/packed-refs.lock': Operation not permitted`.

- Observation: FLY-01 already sends the client everything the panel needs, so UI-02 needs no network message.
  Evidence: `mod/src/main/java/spacemod/craft/CraftEntity.java` publishes the orbit anchor as the synced `ORBIT` compound tag in `setOrbit`, and `mod/src/main/java/spacemod/clock/ClockSync.java` sends the world clock every server tick to players in the space dimension. The client's `onSyncedDataUpdated` rebuilds a `CoastingOrbit` from that tag, and `SkyState.onTick` advances it with `DisplayClock`.

- Observation: NeoForge 21.1.268 has a GUI-layer API that fits this exactly, and its event is on the mod bus.
  Evidence: `net.neoforged.neoforge.client.event.RegisterGuiLayersEvent` (an `IModBusEvent`) has `registerAbove(ResourceLocation other, ResourceLocation id, LayeredDraw.Layer layer)`; `LayeredDraw.Layer` is the functional interface `render(GuiGraphics, DeltaTracker)`; `net.neoforged.neoforge.client.gui.VanillaGuiLayers.HOTBAR` is the layer to anchor to. Checked with `javap` against `neoforge-21.1.268-sources.jar` and the compiled NeoForge-Minecraft jar in the Gradle cache.

- Observation: F1 ("hide GUI") does not automatically hide a mod-registered layer.
  Evidence: in `net.minecraft.client.gui.Gui`'s bytecode the `!options.hideGui` condition (`lambda$new$9`) wraps only the vanilla inner `LayeredDraw` when it is copied into `GuiLayerManager.add(GuiLayerManager, BooleanSupplier)`; layers added later with `registerAbove`/`registerBelow` are plain `NamedLayer`s and `GuiLayerManager.renderInner` calls them without that condition. The panel must test `Minecraft.getInstance().options.hideGui` itself. The debug-screen overlap is testable with `Minecraft.getInstance().getDebugOverlay().showDebugScreen()`, which exists in 1.21.1.

- Observation: the display clock converges onto the server's clock after a freeze, so a frozen game gives an exact comparison between the panel and `info`.
  Evidence: `DisplayClock.tick` clamps its target to the newest received value and never draws past it; with a constant `latest` it advances by at most 45 ms per client tick until it reaches `latest` (traced from the code: 100 ms behind → 55 ms → 14.5 ms → `latest`), and `DisplayClockTest.aFreezeStopsItWithinHalfASecondAtTheClocksValue` already requires it to be within the clock's value within 0.5 s. The panel therefore shows the server's own instant about three client ticks after `/tick freeze`, and the requester can compare it with `info` without a timing allowance.

- Observation: `/tick sprint` works while the game is frozen and leaves it frozen afterwards, so a frozen sprint lands on an exact universe time.
  Evidence: `ServerTickRateManager.requestGameToSprint` stores `previousIsFrozen = isFrozen()` and calls `setFrozen(false)`, and `finishTickSprint` calls `setFrozen(previousIsFrozen)`. The clock at the end of `/tick sprint 27724` is therefore the placement time plus exactly 27,724 ticks (1,386.2 s). The Earth 400 km orbit's period is 5,544.865949 s, so a quarter is 1,386.216 s and the position is 0.12 km short of exactly 90°: X about −0.1 km, Y about 6,771.0 km. A second sprint gives X about −6,771.0 km and Y about +0.25 km. The spec's checks allow 0.5 km for this.

- Observation: the panel's formulas already exist and are public, so the panel and `info` cannot drift.
  Evidence: `mod/src/main/java/spacemod/coast/Placement.java` has `public static Shape shape(double mu, StateVector state)` returning `closed`, `periapsis`, `apoapsis` and `periodSeconds`; `OrbitCommands.info` uses exactly it. `BodyCatalog` has `radius()`, `mu()` and `body(id)`; `CoastingOrbit.stateAt` returns the state at any `t` without moving its anchor.

- Observation: the numbers for the requester's checks, computed from the catalog (`core/src/main/java/spacemod/bodies/BodyCatalog.java`).
  Evidence: Earth `mu = 3.98600435507e14`, `R = 6,371,008.8 m`; a 400 km circular orbit has `r = 6,771,008.8 m`, speed `7,672.593602 m/s` and period `5544.865949 s`. The Earth periapsis 500 km / apoapsis 20,000 km state `(6871008.8, 0, 0; 0, 9593.858620, 0)` has `a = 16,621,008.8 m`, `e = 0.586606993`, period `21325.393475 s`; at its periapsis, altitude is 500 km and speed 9,593.858620 m/s. Moon `mu = 4.902800118e12`, `R = 1,737,400 m`; 100 km circular: `r = 1,837,400 m`, speed `1,633.504134 m/s`, period `7067.459728 s`.

- Observation: a game test can reproduce exactly what a client is given, without a client.
  Evidence: `spacemod.craft.OrbitTag.decode(craft.orbitTag())` turns the synced tag back into a `CoastingOrbit`, the same bytes the client receives; FLY-01's `OrbitGameTests` already uses this pattern for "what a client is given". `CraftGameTests.Scene` is package-private in `spacemod.gametest` and provides chunks, mock players and command helpers for a new test class in the same package.

- Observation: a craft with nobody aboard does not tick while the game is frozen, but the panel does not depend on the craft ticking.
  Evidence: FLY-01's ExecPlan records that `TickRateManager.isEntityFrozen` exempts only players and entities carrying players, which is why the anchor is published when it changes rather than from `tick()`. The panel evaluates the orbit itself on the client; the entity's ticking only matters for advancing the anchor, and that is not needed to answer `stateAt(t)`.

- Observation: the FLY-01 `orbitCommandsAndRefusals` development test sometimes saw another test's orbit in `list`, which includes all loaded craft.
  Evidence: the 2026-12-16 rerun failed with `list shows an orbit` after confirming its own craft's orbit was empty. Both assertions now inspect the line for that craft's short ID. The build, all 38 GameTests and the dedicated-server smoke run passed afterward.


## Decision Log


- Decision: the panel's fuel row reads `not modelled` until CTRL-01, instead of this node inventing a fuel amount.
  Rationale: FLY-01's craft has no propellant model, and the roadmap gives mass, thrust and fuel to CTRL-01. A made-up number would be false in the game and would have to be removed or reconciled. M1 writes and unit-tests the text formatter with optional fuel data, so CTRL-01 only has to supply the value at the call site.
  Date/Author: 2026-12-15, planning agent.

- Decision: the panel is computed on the client from the synced orbit anchor and the client display clock; no new packet and no server readout is added.
  Rationale: every input is already on the client (FLY-01 R5), the core is in the mod jar on both sides, and a readout is display only. A server-side readout would either need a new per-player packet every tick or would be staler than what the client can compute. This also keeps the server free of any new per-tick work and preserves FLY-01's rule that clients may display from authoritative state but never change it.
  Date/Author: 2026-12-15, planning agent.

- Decision: keep the single `DisplayClock` in its existing owner, `SkyState`, and pass the end-of-tick display time directly to `NavigationHud` from that same tick handler.
  Rationale: an extra tick subscriber could read the clock before it advances. Passing the sample directly fixes the order without a new clock wrapper; the HUD cannot advance the clock and only uses the player's actual vehicle, independent of the sky's craft selection. The same space-exit/logout path clears both.
  Date/Author: 2026-12-15, implementation agent.

- Decision: show the panel to every seated player, pilot or passenger, rather than only to seat 0.
  Rationale: instruments are a property of the craft, not of a seat, and the roadmap's "piloted craft" is satisfied by showing it to the pilot. FLY-01 R5 already makes seating the sky association, and DEMO-2 puts a passenger in the same craft who should see the same numbers. CTRL-01 later gives the pilot controls; the panel needs no distinction.
  Date/Author: 2026-12-15, planning agent.

- Decision: a fixed top-left text panel, hidden by F1 and while the vanilla debug screen is open, with no key binding or configuration.
  Rationale: minimal and conventional; the top-left corner is free in ordinary play and the hotbar, chat and crosshair stay clear. NeoForge mod layers are not covered by vanilla's F1 condition (see Surprises), so the panel checks both conditions itself. A key binding, layout options and translations are not needed for DEMO-2 and would enlarge the node.
  Date/Author: 2026-12-15, planning agent.

- Decision: a piloted craft that is not orbiting shows a short "not in orbit" notice instead of hiding the panel; a craft whose state fails shows "no orbit state".
  Rationale: after `clear` or during debug movement the player needs to know why there are no numbers, and silently hiding could be mistaken for a bug. The two states are distinguished because one is expected and the other is the core's failure path from FLY-01 R2.
  Date/Author: 2026-12-15, planning agent.

- Decision: the panel reuses `Placement.shape` for periapsis, apoapsis and period and leaves the `info` command unchanged.
  Rationale: `info` is FLY-01's accepted command and its output is part of that contract; changing it is outside this node. Reusing the same public computation makes the panel and `info` agree by construction, and the requester can compare them directly.
  Date/Author: 2026-12-15, planning agent.

- Decision: the astronomical position is shown as three labelled components in the central body's frame in kilometres, and no latitude or longitude is shown.
  Rationale: CORE-02 §3 defines body-centred inertial frames and §4 explicitly defines no latitude or longitude; a subpoint would need BODY-02's rotation model. Components are the honest astronomical position and are visibly unlike Minecraft `x/y/z` because they are labelled with the body and are metres-scale values converted to kilometres.
  Date/Author: 2026-12-15, planning agent.

- Decision: the panel's lines are computed once per client tick and cached; the layer only draws them.
  Rationale: the numbers change at most once per tick of the world clock, and a Kepler solve per frame (60 to 120 times a second) is wasted work. A one-tick-old display is within the display clock's existing lag and is invisible.
  Date/Author: 2026-12-15, planning agent.

- Decision: labels and units are hard-coded English, like the debug commands, not a translation file.
  Rationale: the project has no language file yet and the debug commands use literals (`Component.literal`). Adding one is a separate, broader decision; the spec lists configuration and translations as out of scope.
  Date/Author: 2026-12-15, planning agent.

- Decision: the panel's text formatting is Minecraft-free and unit-tested separately from drawing, and the drawing code is a thin layer.
  Rationale: an agent session cannot open a game window, so the only part of the panel that can be verified automatically is the numbers and their text; separating them makes the visible output testable, and leaves only the drawing and registration to the requester's review.
  Date/Author: 2026-12-15, planning agent.

- Decision: `NavigationPanel` is the one Minecraft-free function that turns a craft's orbit and a time into the lines to draw, and both the HUD and the game tests call it.
  Rationale: R4's distinction between "not orbiting" and "no state" lives in one place instead of being duplicated in client code that no test can reach; the game test then exercises the same path as the client for every state, so a difference between what the client would draw and what the test checks is a compile error rather than a gap.
  Date/Author: 2026-12-15, planning agent.

- Decision: use the approved readings in a framed card with a dedicated altitude and speed row and a separate position section. Give the renderer named, formatted values rather than asking it to split space-padded strings.
  Rationale: the requester found the original equal-weight rows too much like debug output. Separate label and value placement gives the proportional Minecraft font a stable alignment. The narrow layout stacks coordinates to keep them readable, and the status card takes less space when there are no readings. There is still no gauge for unmodelled fuel.
  Date/Author: 2026-12-16, implementation agent.

- CR-1 (proposed) — Optional collapsed navigation card. The requester asked for a dropdown-style arrow that minimizes the HUD to its orbit heading and craft ID. In the approved task spec, R1 prohibits panel input, R2 requires the readings whenever the orbit panel is visible, and the out-of-scope list excludes layout configuration. The working C3/C4 card only supports the full orbital readout and the existing status cards.
  Proposed wording for R1 and R2: “An orbiting craft's panel starts expanded and shows all R2 readings. A chevron in its header toggles the detail rows. Open vanilla chat to free the cursor and click the chevron; only a click on the visible chevron is consumed, and the panel does not capture the mouse, pause the game or add a key binding. When collapsed, the panel shows only the orbit heading, craft ID and chevron. The choice is local to the client, lasts until disconnect, and applies when changing seats or craft. Neither R4 status card is affected.” Amend the out-of-scope list to allow just this layout toggle. Add a requester check to open chat, click the arrow, return to play, switch craft, and expand again to confirm the live details return. The layout change depends on approval of this requirement.
  Date/Author: 2026-12-16, implementation agent.


## Outcomes & Retrospective


Candidate C1 includes the HUD, instrument readings and development tests. The launcher fix enabled all automated checks: 477 core and 107 mod unit tests, 38 GameTests, and a dedicated-server smoke run. The three new GameTests exercise the synced orbit and compare the panel's output with `info` at the same universe time.

On 2026-12-16 the requester reported that both clients saw the same Earth readings while aboard the same craft. After B moved to the Moon craft, B saw Moon readings and A kept the Earth readings. The screenshots show the circular Earth orbit and the quarter-orbit position next to `info`, the eccentric Earth orbit after a sprint, the Moon orbit, and the not-in-orbit notice after clearing. The screenshots do not establish the F1, F3, dismount or dimension-exit checks. The requester asked for a more polished layout. C2 records the review and fixes the test assertion without changing the HUD shown in the screenshots.

C3 implements the layout the requester chose. The initial design and screenshots above describe C1/C2; the new card uses `NavigationPanel.at` to return either `Readings` with a `NavigationText` record or `Status` with the craft ID, title and message. `NavigationHud` positions those values without changing their precision, source or timing. The position heading says `Body-centered position (km)`, and the orbit header names the body. The three original Gradle checks pass on C3, including all 38 GameTests. The requester supplied a cockpit screenshot showing the revised card and the expected 400 km Earth readings, and confirmed that the layout looked good. C4 records that review with the same code as C3; the screenshot covers the regular-width orbit card.


## Context and Orientation


The repository is a Gradle build with two projects. `core/` is plain Java 21 with no Minecraft code (a build check enforces this). `mod/` is a NeoForge mod for Minecraft 1.21.1 that embeds `core` in its jar, so mod code on both the server and the client can call `core` directly. Use the wrapper, `./gradlew`, from the root of this worktree. All paths below are relative to that root.

Some terms. A "tick" is one step of the Minecraft server, normally 1/20 s. "Universe time", written `t`, is the world's astronomical clock: a `long` count of microseconds that advances by 50,000 in each tick in which the game runs. "Native" coordinates are ordinary Minecraft block coordinates (+x east, +y up, +z south). "Astronomical" coordinates are metres in a frame centred on a body, with +Z ecliptic north; astronomical `(X, Y, Z)` is native `(X, Z, −Y)` (CORE-02 §5). A "HUD" or "panel" here is a layer drawn over the game, with no screen or input. "Osculating" means the two-body orbit through one instant's state, not a fitted or averaged orbit. A "game test" is a test that runs inside a real headless Minecraft server. "Synced entity data" is Minecraft's mechanism (`SynchedEntityData`) for copying fields of a server entity to the clients that track it, including clients that start tracking later.

What FLY-01 already provides, all on this branch and unchanged by this node:

- `mod/src/main/java/spacemod/coast/CoastingOrbit.java`: an orbit held as an anchor `(central body, t, position, velocity)`. `stateAt(long t)` returns `At(AstroState)` or `Failed(reason, message)` and never moves the anchor; `advanceTo(long now)` commits whole 30-day hops; `anchor()` exposes the anchor. `HOP_MICROS` is 30 days.
- `mod/src/main/java/spacemod/coast/Placement.java`: `public static Shape shape(double mu, StateVector state)` with `closed()`, `periapsis()`, `apoapsis()` and `periodSeconds()`; this is what `info` reports and what the panel must reuse.
- `mod/src/main/java/spacemod/coast/Bodies.java`: `Bodies.CATALOG`, one immutable `BodyCatalog` on both sides.
- `mod/src/main/java/spacemod/craft/CraftEntity.java`: the spacecraft entity. `orbit()` returns `Optional<CoastingOrbit>` on both sides; the server publishes the anchor through the synced `ORBIT` tag (encoded by `OrbitTag`), the client rebuilds it in `onSyncedDataUpdated`. `shortId()` is the first 8 characters of the craft ID. `astroState(long t)` and `flightRegion(long t)` exist on both sides. The client's `orbit` object is a display copy and may be advanced by display code, as the sky already does for its source.
- `mod/src/main/java/spacemod/craft/OrbitTag.java`: `encode(CoastingOrbit)` and `decode(CompoundTag)`; an empty tag means not orbiting. `craft.orbitTag()` returns a copy of what clients receive.
- `mod/src/main/java/spacemod/clock/ClockSync.java`: a `playToClient` payload `spacemod:clock` carrying one `long`, sent every server tick to players in the space dimension. `ClockSync.received()` is the newest value, or null. It has no client class dependency.
- `mod/src/main/java/spacemod/clock/WorldClock.java`: `WorldClock.of(server).micros()` on the server thread.
- `mod/src/main/java/spacemod/sky/DisplayClock.java`: the client display-time algorithm; `tick(latest)`, `at(partialTick)`, `isRunning()`, `reset()`. Its unit tests are `mod/src/test/java/spacemod/sky/DisplayClockTest.java`.
- `mod/src/main/java/spacemod/client/SkyState.java`: the client's sky source selection and the current owner of the one `DisplayClock`. `onTick` is a `ClientTickEvent.Post` listener; it resets on leaving the space dimension and on logout. `drawn()` uses `CLOCK.at(...)`.
- `mod/src/main/java/spacemod/space/SpaceDimension.java`: `SpaceDimension.KEY` is the space dimension's `ResourceKey<Level>`.
- `mod/src/main/java/spacemod/craft/CraftDesign.java`: seat 0 is the pilot's; seats 0 to 3 exist.
- Tests: Minecraft-free unit tests live under `mod/src/test/java/`; `./gradlew build` runs them, with `core` on their classpath. Game tests live in the main source set under `mod/src/main/java/spacemod/gametest/`, annotated `@GameTestHolder(SpaceMod.MOD_ID)` and `@PrefixGameTestTemplate(false)`, and run with `./gradlew :mod:runGameTestServer`. `CraftGameTests.Scene` (package-private, same package) gives each test its own patch of the space dimension, keeps its chunks ticking, logs mock players in and runs commands; `OrbitGameTests` shows the orbit-specific patterns, including `OrbitTag.decode` and `WorldClock`.

What the NeoForge and Minecraft APIs provide, checked for 1.21.1 / NeoForge 21.1.268 while planning:

- `net.neoforged.neoforge.client.event.RegisterGuiLayersEvent` is a mod-bus event on the client. Use `@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)` and `@SubscribeEvent`; the loader routes the listener to the mod bus by event type. Call `event.registerAbove(VanillaGuiLayers.HOTBAR, id, layer)`.
- `net.minecraft.client.gui.LayeredDraw.Layer` is `void render(GuiGraphics graphics, DeltaTracker deltaTracker)`; a static method reference is enough.
- `net.neoforged.neoforge.client.gui.VanillaGuiLayers.HOTBAR` is `ResourceLocation.withDefaultNamespace("hotbar")`.
- `GuiGraphics` has `fill(int x1, int y1, int x2, int y2, int colour)`, `drawString(Font, String, int x, int y, int colour, boolean shadow)` and `guiWidth()`/`guiHeight()`.
- `Minecraft.getInstance().font`, `.options.hideGui` and `.getDebugOverlay().showDebugScreen()` exist.
- A `ClientTickEvent.Post` listener on the game bus (`@EventBusSubscriber(modid = ..., value = Dist.CLIENT)`) runs once per client tick; `player.getVehicle()` is the client's view of the craft the player is seated in.
- A dedicated server loads no client classes; anything under `spacemod.client` (and anything that imports `Dist.CLIENT`-only classes) must stay out of server code paths.

The launcher sets `GRADLE_USER_HOME` and the JVM temporary directory. It also permits Gradle's write-access check on the worktree root.


## Plan of Work


The work is three implementation milestones and a candidate milestone. Each ends with the relevant tests passing and a commit whose message starts with `UI-02:`.

### Milestone 1: readings and text, with no Minecraft involved


This milestone adds the arithmetic and the exact strings the panel will draw, so that everything except the drawing can be tested in seconds.

Create the package `spacemod.instruments` under `mod/src/main/java/`. It must contain no Minecraft imports, like `spacemod.coast` and `spacemod.sky`.

Add `NavigationReadout`, a record with the central body id, the universe time, altitude in metres, speed in m/s, periapsis altitude in metres, apoapsis altitude in metres, period in seconds and the `Vector3` astronomical position. Add `of(BodyCatalog catalog, AstroState craft)`: look up `Body` by `craft.body()`, take `Placement.shape(body.mu(), craft.state())`, and fill altitude as `|r| − body.radius()`, speed as `|v|`, apsides as the shape's distances minus the radius, period as the shape's `periodSeconds()`, and the position as `r`. Do not duplicate the energy/angular-momentum arithmetic: `Placement.shape` is the same code that `info` uses, and the readout must agree with `info` by construction. An open orbit keeps its finite periapsis and gets infinite apoapsis and period from `Placement`; the text layer prints `open` for those.

Add `Fuel`, a record of `kilograms` and `capacityKilograms`. Nothing in this node creates one; it exists so that the text layer's fuel path is defined and tested, and CTRL-01 can pass one at the call site later.

Add `NavigationLines`, which builds the panel's lines as a `List<String>`:

- `values(String craftId, NavigationReadout readout, Optional<Fuel> fuel)`;
- `notOrbiting(String craftId)`;
- `unavailable(String craftId, String bodyId)`.

The header is `NAV <8-char id>  <Body>`; the body name is the catalog id's suffix with its first letter capitalised (`spacemod:earth` → `Earth`). Each row uses `String.format(Locale.ROOT, "%-6s %12s", label, value)`, with a guaranteed space even for wide values. The rows, in order, are `ALT`, `SPEED`, `Ap`, `Pe`, `PERIOD`, `FUEL`, `POS X`, `POS Y`, `POS Z`. Values are:

- altitude, periapsis, apoapsis and each position component: `String.format(Locale.ROOT, "%,.1f km", metres / 1000.0)`, one decimal place and grouped, with a value that rounds to zero shown as `0.0`, never `-0.0`, and `open` for an apoapsis that the shape reports as not finite (an unbound orbit; its periapsis stays finite);
- speed: `String.format(Locale.ROOT, "%,.1f m/s", speed)`;
- period: `open` when not finite; otherwise round the total seconds and print `1h 32m 25s` below a day and `2d 6h 9m 12s` at or above a day, so that 5544.865949 s becomes `1h 32m 25s`, 7067.459728 s becomes `1h 57m 47s`, and 21325.393475 s becomes `5h 55m 25s`;
- fuel: `not modelled` when the `Optional` is empty; otherwise `1,240 / 2,000 kg (62%)`, using whole kilograms and a whole percentage, and just `1,240 kg` if the capacity is not positive;
- not orbiting: `NAV <id>` and `NOT IN ORBIT`;
- unavailable: `NAV <id>  <Body>` and `NO ORBIT STATE`.

Add `NavigationPanel`, the one place that turns a craft's orbit and a time into the lines the panel draws, still with no Minecraft imports:

    public static List<String> lines(Optional<CoastingOrbit> orbit, String craftId, long t, Optional<Fuel> fuel);

It returns `NavigationLines.notOrbiting(craftId)` when the orbit is empty; on `CoastingOrbit.Failed` it returns `NavigationLines.unavailable(craftId, orbit.orElseThrow().anchor().body())`; on `At` it returns `NavigationLines.values(craftId, NavigationReadout.of(Bodies.CATALOG, at.state()), fuel)`. This is where R4's two empty states are told apart, and it lets both the HUD and the game tests take exactly the same path without a client.

Add unit tests under `mod/src/test/java/spacemod/instruments/`:

- `NavigationReadoutTest`: the 400 km Earth circular state (position `(6,771,008.8, 0, 0)`, altitude 400 km, speed 7672.593602 m/s, periapsis and apoapsis 400 km, period 5544.865949 s), the 100 km Moon circular state, the eccentric Earth periapsis state (altitude 500 km, speed 9593.858620 m/s, periapsis 500 km, apoapsis 20,000 km, period 21325.393475 s), and a hyperbolic state with `e > 1` whose apoapsis and period are infinite and periapsis finite. Write the expected values out in the test from the formulas and catalog numbers, not from `NavigationReadout`, so that a wrong formula fails. Include a test that the reported position is the astronomical position passed in, whatever the entity's Minecraft position would be.
- `NavigationLinesTest`: the exact lines for the 400 km Earth circular case with no fuel; the fuel line with a supplied amount, with a zero capacity and with an empty amount; the period formats above; grouping and one decimal place; no `-0.0`; the not-orbiting and unavailable panels; the body name for each catalog body and a fallback for an unknown id.
- `NavigationPanelTest`: a real `CoastingOrbit` placed on the 400 km circular state gives the values panel; an empty orbit gives the not-orbiting panel; and an orbit built from an exactly radial anchor (position on the x axis, zero velocity, which `Placement.refusal` would refuse but a raw anchor allows) at the anchor's time plus one tick gives the unavailable panel without throwing. The last case is the core's `UNSUPPORTED_RADIAL` path from `KeplerPropagator`, so the assertion is that the panel reports it rather than that the core fails in a particular way.

### Milestone 2: the client panel


`mod/src/main/java/spacemod/client/SkyState.java` calls `NavigationHud.update(player.getVehicle(), CLOCK.at(1.0f))` after updating the sole display clock on each client tick in space with a received clock. It calls `NavigationHud.clear()` when leaving space or logging out. The sky still uses the clock's interpolated value when it draws a frame.

`mod/src/main/java/spacemod/client/NavigationHud.java` caches the seated craft and `NavigationPanel.lines(craft.orbit(), craft.shortId(), t, Optional.empty())`. The empty fuel data is where CTRL-01 will supply propellant. The `Dist.CLIENT` subscriber registers `spacemod:navigation` above `VanillaGuiLayers.HOTBAR`; the loader routes `RegisterGuiLayersEvent` to the mod bus by its `IModBusEvent` type. The layer rechecks the live vehicle and dimension before drawing so a seat change cannot show the previous craft's readings. It also checks F1 and F3. The layer draws the lines in white with a shadow and a translucent black background at a four-pixel inset, with ten pixels between rows.

### Milestone 3: game tests and validation


Add `mod/src/main/java/spacemod/gametest/NavigationGameTests.java` with the `@GameTestHolder`/`@PrefixGameTestTemplate(false)` annotations, using `CraftGameTests.Scene` with its own scene numbers (201 and up) so it does not share chunks with other tests. Each test follows the pattern of `OrbitGameTests`: `s.start()`, spawn a craft, seat `s.player` in seat 0 with `craft.board(s.player, 0)` (assert it is the vehicle and the seat), place the orbit through `s.ok(s.operator(), "orbit " + id + " ...")`, and then compute the lines from a freshly decoded synced tag exactly as the client does:

    CoastingOrbit client = OrbitTag.decode(craft.orbitTag());
    List<String> lines = NavigationPanel.lines(Optional.ofNullable(client), craft.shortId(), t, Optional.empty());

and, where a number is checked, `NavigationReadout.of(Bodies.CATALOG, ((CoastingOrbit.At) client.stateAt(t)).state())` from the same tag.

Cover:

- `panelValuesForACircularOrbit`: after `earth circular 400`, read `WorldClock.of(server(helper)).micros()`, compare every readout field against the closed-form values written out in the test (the same constants `OrbitGameTests` uses: `MU`, the 400 km radius, the period); assert the readout's position is about 6,771 km from the Earth's centre while the craft's `getX()/getY()/getZ()` are the scene's spawn coordinates, so the two cannot be confused; and assert the panel's lines contain `400.0 km`, `7,672.6 m/s`, `1h 32m 25s` and `not modelled`.
- `panelFollowsAnEccentricOrbit`: place the eccentric periapsis state with `earth state 6871008.8 0 0 0 9593.8586 0`, check periapsis, apoapsis and period against independent formulas, then `thenIdle(200)`, read the new clock and rebuild the readout from the current tag. Assert the altitude has risen and the speed fallen and compare them with the craft's authoritative state at the new time within 1 m and 0.001 m/s.
- `panelStatesWithoutAnOrbit`: a craft that is not orbiting gives `NavigationPanel.lines(Optional.empty(), ...)` equal to `NavigationLines.notOrbiting`, and a craft given an exactly radial anchor directly with `craft.placeInOrbit(new AstroState(body, t, new StateVector(positionOnTheXAxis, Vector3.ZERO)))` (bypassing the command validation, as FLY-01's tests do) gives `NavigationLines.unavailable` at the anchor's time plus one tick through the same call, without throwing.
- For both orbit tests, parse the values that `info` reports and compare them to the panel's rendered text at the same universe time, allowing for both formats' rounding. Compute the speed from `info`'s velocity vector.

Then run the full validation: `./gradlew build`, `./gradlew :mod:runGameTestServer`, and `./gradlew :mod:runServer -PsmokeStop`. The smoke run is the check that the new client classes are not loaded on a dedicated server; a mistake there usually fails at startup with a `NoClassDefFoundError`.

### Milestone 4: the candidate


Re-read the approved spec against the diff, fix anything the spec asks for and the implementation missed, update this plan's living sections, and commit `UI-02: candidate C1` (an empty commit is fine). The message states the contract revision, the commands run and their results, the significant decisions, what could not be checked (anything needing a game window, and the two-client/passenger check), and copies the spec's requester checks with the commands needed to start the client and the server (`./gradlew :mod:runClient`, `./gradlew :mod:runServer`, `./gradlew :mod:runClient2`; the server needs `online-mode=false` in `mod/run/server.properties`).

### Milestone 5: instrument card


Replace the initial presentation with a bordered slate card and a cyan header. Keep `SkyState` as the clock and tick source. `NavigationPanel.at` shares the same evaluation path between GameTests and `NavigationHud`; `NavigationText` formats the values with their original precision. The HUD aligns them using Minecraft's font widths. Compare the regular and narrow layouts and the compact no-orbit card with `./gradlew :mod:runClient`. In a Creative world with cheats, enter space, spawn and seat yourself in a craft, freeze the game, place `earth circular 400`, then run `info` and `clear`. F1 and F3 should still hide the card. Run the full Gradle build and both server tasks before committing the new candidate.


## Concrete Steps


All commands run from the root of this worktree.

While working on M1 and any Minecraft-free part:

    ./gradlew :mod:test

While working on M2 and M3:

    ./gradlew :mod:runGameTestServer

Expect `BUILD SUCCESSFUL` and a log line reporting that the required game tests passed. The task deletes its own world first and fails if no test completed.

Before the candidate:

    ./gradlew build
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop

After the launcher fix, `./gradlew build :mod:runGameTestServer :mod:runServer -PsmokeStop` exited 0 and executed all three checks on Temurin 21.0.13.1 and NeoForge 21.1.268. The first server run downloaded the Minecraft assets. `./gradlew build` also passed on its own.

    Core unit tests: 477 passed; mod unit tests: 107 passed
    All 38 required tests passed :)
    Done (2.352s)! For help, type "help"
    Space dimension spacemod:space loaded
    Stopping server
    BUILD SUCCESSFUL

To try the panel by hand outside the sandbox, from the repository root:

    ./gradlew :mod:runClient

and, for the two-client check, `./gradlew :mod:runServer` in one terminal and `:mod:runClient` and `:mod:runClient2` in two others.


## Validation and Acceptance


The behaviour to demonstrate, in a creative world with cheats and a game window: enter the space dimension, spawn a craft, sit in the pilot seat; the panel is in the top-left corner and says the craft is not in orbit. Freeze the game and run `/spacemod craft orbit <id> earth circular 400`; the panel shows `Earth`, `ALT 400.0 km`, `SPEED 7,672.6 m/s`, `Ap 400.0 km`, `Pe 400.0 km`, `PERIOD 1h 32m 25s`, `FUEL not modelled`, and `POS 6,771.0 / 0.0 / 0.0 km`; `/spacemod craft orbit <id> info` agrees within rounding. `/tick sprint 27724` moves the position readings to about −0.1 / 6,771.0 / 0.0 km while the craft and the player stay still in Minecraft. Unfreezing makes the digits advance; freezing stops them. The eccentric and Moon cases in the spec's check list give the stated periapsis, apoapsis, period, speed and position.

Without a window, acceptance rests on the unit and game tests. State plainly in the candidate that the panel has not been seen on screen, and that the requester's checks are the visual evidence. Record their outcome in `Outcomes & Retrospective` when they are done.


## Idempotence and Recovery


Every command above can be re-run. Unit tests and game tests start from fresh state; the game-test task deletes its own world first. `:mod:runClient` and `:mod:runServer` keep their worlds under `mod/run/`; deleting `mod/run/world` resets the server's world and nothing else needs cleaning. The change is additive: there is no saved data, no migration and no new packet; a client that has no clock shows no panel, and one with no orbit shows the not-in-orbit notice. If the panel fails to appear on the requester's first check, the likely causes are the layer registration (a client startup error in the log), the seated-vehicle test, or `ClientClock` not running; no state is at risk because the panel is display-only.


## Artifacts and Notes


Values computed while planning from the catalog's constants, for tests and for checking output:

    Earth, 400 km circular: r = 6,771,008.8 m, speed 7,672.593602 m/s,
        period 5544.865949 s = 1h 32m 25s
        position at placement: 6,771.0 / 0.0 / 0.0 km
        a quarter orbit (27724 ticks = 1,386.2 s) later: X about -0.1 km,
            Y about 6,771.0 km (0.12 km short of exactly 90 degrees)
        two sprints later: X about -6,771.0 km, Y about +0.25 km
    Earth, periapsis 500 km and apoapsis 20,000 km, placed at periapsis:
        state 6,871,008.8 0 0 / 0 9,593.858620 0; period 21,325.393475 s = 5h 55m 25s
        altitude 500.0 km, speed 9,593.9 m/s, position 6,871.0 / 0.0 / 0.0 km
    Moon, 100 km circular: r = 1,837,400 m, speed 1,633.504134 m/s,
        period 7,067.459728 s = 1h 57m 47s
        position at placement: 1,837.4 / 0.0 / 0.0 km

The panel's expected text for the first case, with no fuel model:

    NAV 1a2b3c4d  Earth
    ALT       400.0 km
    SPEED  7,672.6 m/s
    Ap        400.0 km
    Pe        400.0 km
    PERIOD  1h 32m 25s
    FUEL  not modelled
    POS X   6,771.0 km
    POS Y       0.0 km
    POS Z       0.0 km

(The exact column widths are an internal detail; `NavigationLinesTest` fixes them.)


## Interfaces and Dependencies


No new dependencies. The declarations below document the first implementation. In C3, `NavigationReadout` and `Fuel` retain those signatures. `NavigationText` replaces the flattened `NavigationLines`, `NavigationPanel.at` replaces `lines`, and `NavigationTextTest` replaces `NavigationLinesTest`.

In `mod/src/main/java/spacemod/instruments/`, free of Minecraft imports:

    public record NavigationReadout(
            String body, long t, double altitudeMetres, double speedMetresPerSecond,
            double periapsisAltitudeMetres, double apoapsisAltitudeMetres,
            double periodSeconds, Vector3 position) {
        public static NavigationReadout of(BodyCatalog catalog, AstroState craft);
    }

    public record Fuel(double kilograms, double capacityKilograms) {}

    public final class NavigationLines {
        public static List<String> values(String craftId, NavigationReadout readout, Optional<Fuel> fuel);
        public static List<String> notOrbiting(String craftId);
        public static List<String> unavailable(String craftId, String bodyId);
    }

    public final class NavigationPanel {
        public static List<String> lines(
                Optional<CoastingOrbit> orbit, String craftId, long t, Optional<Fuel> fuel);
    }

In `mod/src/main/java/spacemod/client/NavigationHud.java` (`Dist.CLIENT`): `update(Entity vehicle, long displayTime)` and `clear()` are package-private methods called by `SkyState`. The same class registers and draws the NeoForge GUI layer.

Tests: `mod/src/test/java/spacemod/instruments/NavigationReadoutTest.java`, `NavigationLinesTest.java`, `NavigationPanelTest.java`, and `mod/src/main/java/spacemod/gametest/NavigationGameTests.java`.

The existing production file changed is `mod/src/main/java/spacemod/client/SkyState.java`, which passes its current clock sample to the HUD and clears it on space exit and logout. In the development suite, `mod/src/main/java/spacemod/gametest/OrbitGameTests.java` checks `list` for the test's own craft so parallel scenes cannot affect the assertion.


---

Revision note (2026-12-15): first version, written by the planning agent together with the task spec.

Revision note (2026-12-15): recorded the approved contract, the first implementation milestone and the Gradle configuration failure.

Revision note (2026-12-15): updated the design to reflect the single tick handler, recorded the game-test assertions, and documented the successful supplemental checks and blocked Gradle validation.

Revision note (2026-12-15): recorded the launcher fix, passing Gradle build and both server runs, and the remaining requester review for C1.

Revision note (2026-12-16): recorded the requester's visual evidence, passing two-client test, and layout feedback, and isolated an older orbit command test from concurrent craft.

Revision note (2026-12-16): recorded the instrument card design, renderer and text changes, passing automated checks and remaining visual check for C3.
