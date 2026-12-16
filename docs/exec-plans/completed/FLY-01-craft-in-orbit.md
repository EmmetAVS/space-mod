# Put the placeholder craft in orbit and draw the sky from it (roadmap node FLY-01)


This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node FLY-01 in `docs/roadmap.md`. The binding requirements are in the task spec `docs/tasks/FLY-01-craft-in-orbit.md` as approved on `main`, together with the contract document it lists. Where this plan and the approved spec differ, the spec wins. This plan restates the first version of that spec; at the start of implementation, record the contract revision here (the output of `git log -1 --format=%H main -- docs/tasks/FLY-01-craft-in-orbit.md docs/decisions/CORE-02-coordinate-time-identity.md`) and name it in every candidate message.

Contract revision: 6ee9ff73c4a8e0d27eba25a21e3b39d624c8d07c.


## Purpose / Big Picture


Today a player can sit in a placeholder spacecraft in the space dimension and see a sky with the Sun, Earth and Moon drawn from a fixed, made-up position. Separately, the repository has a verified orbit propagator, a catalog of the three bodies and a saved world clock, none of which the game uses for anything.

After this work an operator types `/spacemod craft orbit <id> earth circular 400`, and the craft is in a 400 km orbit. The players in it see the Earth fill 140 degrees of the sky out of the right-hand windows. Over the next 23 minutes (or a few seconds, with `/tick sprint 27724`) the Earth swings round to the front windows, then to the left, then behind, once per 92-minute orbit. Freezing the game stops it. Saving, quitting and reopening the world keeps it.

The craft itself never moves in Minecraft. That is the central idea and the thing most likely to be misunderstood: its Minecraft position stands for a point that is moving at 7.7 km/s, and only the sky shows the motion.


## Progress


- [x] (2026-12-15) Planning: read the upstream specs and code, probed the core for the propagation assumptions, checked the Minecraft APIs the plan relies on, drafted the task spec and this plan.
- [x] (2026-12-15) Planning: revised the task spec and this plan for the requester's clarifications on the first draft (sky association, periapsis above the atmosphere boundary, body rotation left to its own node).
- [x] (2026-12-15) Requester approval (`space-agent FLY-01 approve`, published as 6ee9ff7).
- [x] (2026-12-15) Record the contract revision at the top of this plan.
- [x] (2026-12-15) M1: `CoastingOrbit` and orbit validation (`Placement`), Minecraft-free, with unit tests.
- [x] (2026-12-15) M2: orbiting craft on the server: entity state, saving, commands, flight region, game tests (35 game tests pass).
- [x] (2026-12-15) M3: clock sent to clients, client display time, sky scene from a craft, source selection, renderer and `/spacemodsky` changes, unit tests.
- [x] (2026-12-15) M4: full validation run, plan updated, candidate C1 committed with evidence and the requester's check instructions.


## Surprises & Discoveries


These were found while planning, before any production code existed.

- Observation: CORE-01 carries a craft orbit in 30-day hops with far more accuracy than this node needs.
  Evidence: a throwaway program compiled against `core/src/main/java`, propagating a 400 km circular Earth orbit in hops of 30 days plus one final call, compared with `(a cos wt, a sin wt, 0)`: error below 0.001 mm after 31 days, 0.24 mm after 365 days, 8.6 mm after 3650 days (122 calls, 2.5 ms). Every call reported `accuracyGuaranteed`.

- Observation: hopping on a fixed grid makes the answer independent of when the anchor was advanced, bit for bit.
  Evidence: same program. For 400 random pairs (target time up to 400 days, an earlier moment at which the anchor was advanced to the grid and then reused), the state at the target time was equal as doubles to the state computed directly from the original anchor. 0 of 400 differed. This is why R2's bit-for-bit requirement costs nothing, provided the anchor only ever advances by whole hops.

- Observation: the placement limits in the spec do not run into CORE-01's failure cases.
  Evidence: same program. 40,000 random closed orbits about each of the Sun, Earth and Moon, with periapsis at least 1 km above the surface (looser than the spec's limit for the Earth, so the sample covers it), apoapsis at most 10^12 m, random phase and a random span up to 30 days: 0 failures of 120,000. The failure path (R2, last bullet) still has to exist, but it should be unreachable through the commands.

- Observation: `/tick sprint` works from a frozen game and leaves it frozen afterwards, which makes the requester's quarter-orbit check exact.
  Evidence: 1.21.1 source, `ServerTickRateManager.requestGameToSprint` stores `previousIsFrozen` and calls `setFrozen(false)`; `finishTickSprint` calls `setFrozen(this.previousIsFrozen)`. The first and last iterations can add or drop about one tick, which is 0.003 degrees of orbit.

- Observation: the package name `spacemod.flight` is not available to the mod.
  Evidence: branch `node/CORE-06-initial-powered-flight` adds `core/src/main/java/spacemod/flight/`. Core ships inside the mod as its own jar, and two jars loaded as Java modules cannot share a package (see the comment on `mod/src/main/java/spacemod/clock/WorldClock.java`). The mod's new package is `spacemod.coast`.

- Observation: a craft with nobody aboard does not tick while the game is frozen.
  Evidence: 1.21.1 source, `TickRateManager.isEntityFrozen` exempts only players and entities with player passengers. Anything a client needs to learn about an orbit must therefore be published when the command runs, not from `CraftEntity.tick()`.

Found while implementing:

- Observation: deriving eccentricity as `sqrt(1 - h^2/(mu a))`, as Milestone 1 first suggested, would refuse `earth circular 101`.
  Evidence: for a circle the radicand is rounding noise of order 1e-16, so its square root is of order 1e-8, and `a * 1e-8` is several centimetres of periapsis, far outside the millimetre tolerance. `Placement.shape` takes the eccentricity from the eccentricity vector instead; `PlacementTest` checks 101 km at six inclinations.

- Observation: the whole path works on a real dedicated server, including a stop and start.
  Evidence: `:mod:runServer` driven over its console. `earth circular 400`, then `/tick sprint 27724`, gave position `-257.129 6771008.795 0.000` (the +Y axis, a quarter orbit on). After `stop` and a new process, `list` showed the same craft ID at the same Minecraft position, `orbiting earth`, and `info` showed period 5544.9 s with the state advanced by the few seconds the second server had run.

- Observation: in an agent sandbox the build runs offline from a private copy of `~/.gradle/{wrapper,caches}`, provided `java.io.tmpdir` is writable (one existing texture test uses ImageIO's temp file).
  Evidence: `GRADLE_USER_HOME=<scratch> JAVA_TOOL_OPTIONS=-Djava.io.tmpdir=$TMPDIR ./gradlew --offline --no-daemon build`.


## Decision Log


- Decision: an orbiting craft does not move in Minecraft. Its flight region has anchor = the craft's centre and origin = the craft's own astronomical state.
  Rationale: this is CORE-02 section 6 in its simplest case, and it is what "the craft's flight region moves with it" requires for a single craft. Moving the entity at orbital speed is impossible (chunks, packet limits), and a shared origin that several craft drift within is REGION-01's experiment. When CTRL-01 adds burns, the origin keeps following the craft and nothing here changes.
  Date/Author: 2026-12-15, planning agent.

- Decision: the orbit is stored as one anchor (central body id, universe time in microseconds, position, velocity) and advanced only by whole hops of 30 days, computed as: while `t - anchor.t > HOP`, replace the anchor with its propagation by exactly `HOP`.
  Rationale: CORE-02 section 3 requires a new anchor before 30 days and forbids re-anchoring every tick. Advancing only on the grid `t0 + k * HOP` is what gives R2's bit-for-bit independence from loading and saving. Re-anchoring "at now" whenever convenient would break it.
  Date/Author: 2026-12-15, planning agent.

- Decision: no changes to `core`. The orbit type lives in the mod, in a Minecraft-free package `spacemod.coast`.
  Rationale: everything needed is already public in `core` (`KeplerPropagator`, `BodyCatalog`, `AstroState`, `RegionFrame`, `NativeAxes`, `BodyFrames`). CORE-06 is changing `core` in parallel, and CTRL-01 will decide how coasting and `FlightPath` combine; inventing a core abstraction now would be premature.
  Date/Author: 2026-12-15, planning agent.

- Decision: clients compute the sky themselves from the craft's anchor and a synced clock. The anchor travels as synced entity data on the craft; the clock travels as one small custom packet per server tick to players in `spacemod:space`.
  Rationale: the sky must change every frame, and `core` is already on the client inside the mod jar. Sending a viewer position each tick would need interpolation of an astronomical vector and a second code path for the bodies. One clock packet per player is simpler than a synced `long` on every craft, and it keeps arriving for craft that are not ticking.
  Date/Author: 2026-12-15, planning agent.

- Decision: the sky comes from the player's associated craft. Sitting sets the association, getting up keeps it up to 128 blocks from that craft's centre, and only a player with no association picks up the nearest orbiting craft. The rule lives in one Minecraft-free class.
  Rationale: CORE-02 left "where a viewer is when not aboard" to this node. The first draft used "nearest orbiting craft within 128 blocks" for every unseated player; the requester accepted 128 blocks as temporary but asked for an explicit association with the craft dismounted from, no ambiguous switching between nearby craft, and a mechanism the future region manager can replace. At 400 km altitude, 128 m of offset moves the Earth's limb by about 0.02 degrees, so no per-player transform is needed. The association is client-side and unsaved, which keeps it out of persistence and region management.
  Date/Author: 2026-12-15, requester's clarification, recorded by the planning agent.

- Decision: the placement commands accept only closed orbits whose periapsis is at least 1 km above the central body's atmosphere boundary (its surface if airless). The check lives in the command layer, not in `CoastingOrbit`, `CraftEntity` or `core`.
  Rationale: the requester set the limit and asked that it stay specific to FLY-01. CTRL-01 will burn craft into orbits that fail it, so nothing that evaluates or holds an orbit may enforce it. Open orbits and impacts have owners later (CORE-05, IMPACT-01).
  Date/Author: 2026-12-15, requester's clarification, recorded by the planning agent.

- Decision: no body rotation in this node, beyond turning the Moon's map to face the Earth.
  Rationale: the requester wants Earth rotation, as a small Phase 2 roadmap node of its own. See "Flagged for the roadmap" under Outcomes & Retrospective.
  Date/Author: 2026-12-15, requester's clarification, recorded by the planning agent.

- Decision: `CoastingOrbit.stateAt` never moves the anchor; hops are committed only by `advanceTo`, which the craft calls with the clock's value.
  Rationale: the plan had `stateAt` advance the anchor. `stateAt` and `flightRegion` are public and take any `t`, so one query about the future would then have left the anchor ahead of the clock, and later answers would have been backward propagations that differ in the last bits, breaking R2. Keeping the query pure removes that ordering hazard.
  Date/Author: 2026-12-15, implementation agent.

- Decision: the display clock aims to stay 100 ms behind the newest received value, never draws past it, and snaps on a difference over 500 ms or a value behind it. There is no separate "frozen" state.
  Rationale: never drawing past the newest value makes a freeze stop the sky by itself, at exactly the server's clock, without the overshoot and backward correction that the three-tick rule sketched in Milestone 3 would have had. The lag absorbs a late packet without a visible stall.
  Date/Author: 2026-12-15, implementation agent.

- Decision: the clock payload is sent from `ClockTicks` directly after the advance, rather than from a second listener, and only to connections that negotiated its channel. Its handler stores the value in a plain field of the common class.
  Rationale: two listeners at one priority have no guaranteed order. Game-test players have no channel. A handler that touches no client class needs no dist split.
  Date/Author: 2026-12-15, implementation agent.


## Outcomes & Retrospective


All three milestones are implemented as planned, at the standard tier, in one session without requester interventions and without a change request. `core` is unchanged. Unit tests, game tests, the smoke run and a console-driven restart of a dedicated server pass. Nothing has been seen in a game window: drawing, the shader uniform on a real GPU, packet delivery to a real client and two clients rest on the requester's checks in the task spec. Record their outcome here at acceptance.

Flagged for the roadmap: the requester wants a small Phase 2 node for Earth's rotation. It is not part of this plan and the implementer does not start it; adding it is a roadmap session's work. As the requester described it: use the body-fixed reference frames already defined by CORE-02 (section 4) and implemented by CORE-03 (`spacemod.frames.BodyFixedFrame`); rotation must follow authoritative astronomical time and support future time warp (so it is a function of universe time `t`, not accumulated per tick or taken from Minecraft's day time); eventually account for other bodies, including the Moon's synchronous rotation, which would replace FLY-01's simple turning of the Moon's map.


## Context and Orientation


The repository is a Gradle build with two projects. `core/` is plain Java 21 with no Minecraft code (a build check enforces this). `mod/` is a NeoForge mod for Minecraft 1.21.1 that embeds `core` in its jar, so mod code on both the server and the client can call `core` directly. Use the wrapper, `./gradlew`, from the repository root.

Some terms. A "tick" is one step of the Minecraft server, normally 1/20 s. "Universe time", written `t`, is the world's astronomical clock: a `long` count of microseconds that advances by 50,000 in each tick in which the game runs. "Native" coordinates are ordinary Minecraft block coordinates (+x east, +y up, +z south). "Astronomical" coordinates are metres in a frame centred on a body, with +Z ecliptic north. The two sets of axes are related by the fixed rotation `M`: astronomical `(X, Y, Z)` is native `(X, Z, -Y)`. An "anchor" is a stored position, velocity and time from which a coasting state at any other time is computed. A "game test" is a test that runs inside a real headless Minecraft server. "Synced entity data" is Minecraft's mechanism (`SynchedEntityData`) for copying fields of a server entity to the clients that track it, including clients that start tracking later.

What exists in `core`, all public and all to be used unchanged:

`spacemod.orbit.KeplerPropagator` has `propagate(StateVector initial, double mu, double seconds)`, returning a sealed `PropagationResult`: either `Success` with `state()` or `Failure` with `reason()` and `message()`. `StateVector` is a record of two `Vector3`s, position in m and velocity in m/s. Its accuracy guarantee covers spans up to 30 days.

`spacemod.bodies.BodyCatalog` has ids `SUN`, `EARTH`, `MOON` (strings like `spacemod:earth`), `body(id)` with `mu()`, `radius()` and `parentId()`, and `state(id, t)` giving a body's state in its parent's frame at universe time `t`. The Earth's parent is the Sun and the Moon's is the Earth.

`spacemod.frames` has `AstroState(String body, long t, StateVector state)`; `BodyFrames.convert(BodyTree tree, AstroState state, String toBody)` with `BodyTree.of(catalog)`, which re-expresses a state about another body at the same `t`; `RegionFrame(Vector3 anchor, AstroState origin)` with `toNative(AstroState)` and `toAstro(NativeState)`, which is exactly the flight region of the spec; and `NativeAxes.toNative(Vector3)` for `M`.

`spacemod.time.UniverseTime.secondsBetween(long from, long to)` converts a microsecond difference to seconds the way CORE-02 requires (subtract the integers first).

What exists in `mod/src/main/java/spacemod/`:

`clock/WorldClock.java` holds the saved clock; read it on the server thread with `WorldClock.of(server).micros()`. `clock/ClockTicks.java` advances it in `ServerTickEvent.Post` at priority `LOWEST`, after levels and entities have ticked.

`craft/CraftEntity.java` is the spacecraft: one entity whose position is the craft's centre. It has a random `craftId`, seats, and debug motion in a `craft/math/CraftMotion` record (constant velocity and spin from a starting pose, evaluated from a tick count). It saves `CraftId` and `CraftRotation` in `addAdditionalSaveData` and reads them in `readAdditionalSaveData`. It already uses synced entity data for rotation and seats. `craft/CraftCommands.java` registers `/spacemod craft ...`, with a `Refused` exception for refusals, a permission check inside `execute`, and `find(context)` to resolve an ID prefix; the new subcommands belong here or in a sibling class that reuses those helpers.

`sky/SkyScene.java` (Minecraft-free) is what the sky shows: a list of `SkyBody` (id, centre, radius, and for bodies with a map a spin axis and prime meridian) and a viewer position, all in one astronomical frame. `view()` computes direction, angular size, yaw, pitch and the direction to the Sun for each body, farthest first. Its `rejection` method and presets are for REND-04's manual viewer and stay as they are.

`client/SkyState.java` holds the scene the renderer reads. `client/SpaceSkyEffects.java` calls `SkyRenderer.render(SkyState.scene(), ...)` each frame. `client/SkyRenderer.java` draws the scene; it builds each body's sphere mesh once, with the body's map orientation baked into the vertices (`sky/SphereMesh.java`), and draws with the shader in `mod/src/main/resources/assets/spacemod/shaders/core/celestial.{vsh,fsh,json}`. `client/SkyCommands.java` is the client command `/spacemodsky`.

Tests: Minecraft-free unit tests are under `mod/src/test/java/` (JUnit, run by `./gradlew build`; `core` classes are on their classpath). Game tests are in the main source set under `mod/src/main/java/spacemod/gametest/`. `CraftGameTests.java` has a private `Scene` helper that gives each test its own patch of the space dimension, keeps its chunks ticking, logs mock players in and runs commands; copy that pattern. `TestSupport.java` has the shared helpers. `ClockGameTests.java` shows how to drive a freeze from a tick listener, should a test need one.


## Plan of Work


The work is three milestones plus the candidate. Each milestone ends with tests passing and a commit whose message starts with `FLY-01:`.

### Milestone 1: an orbit that can be evaluated


This milestone adds the arithmetic with no Minecraft involved, so it can be finished and tested in seconds.

Create package `spacemod.coast` under `mod/src/main/java/`. Add `CoastingOrbit`, holding the current anchor as an `AstroState` (central body id, anchor time, state). Its `stateAt(long t)` first advances the anchor while `t - anchor.t() > HOP` (with `HOP = 30L * 86_400 * 1_000_000`) by propagating exactly `UniverseTime.secondsBetween(anchor.t(), anchor.t() + HOP)` seconds, then returns the anchor itself if `t == anchor.t()` or one more propagation to `t` otherwise. It returns either the `AstroState` at `t` or a failure carrying CORE-01's reason and message; it must not throw for a propagation failure, and a failed hop must leave the anchor unchanged. The anchor is exposed for saving and syncing. Do not add any other way for the anchor to move.

Add the placement logic beside it, as a separate class that only the commands call: the circular formula from the spec's R1, and validation of a placed state returning either acceptance or the reason for refusal. `CoastingOrbit` itself accepts any anchor. The lowest allowed periapsis, in metres from the centre, is `body.radius() + 1000`, plus `body.atmosphereLimit()` when that is not null. For validation compute, in the body's frame, specific energy `e = |v|^2/2 - mu/|r|` (closed requires `e < 0`), specific angular momentum `h = |r x v|` (must be non-zero), semi-major axis `a = -mu/(2e)`, eccentricity `sqrt(max(0, 1 - h^2/(mu a)))`, and from those periapsis `a(1 - ecc)` and apoapsis `a(1 + ecc)`. Compute periapsis as `(h^2/mu)/(1 + ecc)` rather than `a(1 - ecc)`, which cancels for eccentric orbits. The same quantities give `info` its periapsis, apoapsis and period `2 pi sqrt(a^3/mu)`. A circular orbit exactly at the limit (`earth circular 101`, `moon circular 1`) must be accepted, so compare with a tolerance of a millimetre.

Unit tests in `mod/src/test/java/spacemod/coast/`: circular motion against `(r cos wt, r sin wt cos i, r sin wt sin i)` for a few inclinations at times from seconds to 30 days, within 1 m and 0.001 m/s; bitwise equality of `stateAt(T)` between a fresh orbit and one that was first asked for some earlier time beyond one hop and then rebuilt from its exposed anchor (this is the save-and-reload case); success at 365 days; each validation refusal, with one accepted orbit just inside each limit, for the Earth and for an airless body, and a refused Earth orbit that is placed at a high apoapsis but has its periapsis at 90 km altitude; and a failing propagation reported as a failure (a purely radial anchor built directly, bypassing validation, produces one).

### Milestone 2: orbiting craft on the server


After this milestone a dedicated server has craft in orbit, commands to make them, and game tests proving what the game hands to and gets from the core. Nothing is visible yet.

In `CraftEntity`, add an optional `CoastingOrbit`. Provide methods to place, clear and query it, `astroState(long t)`, and `flightRegion(long t)` returning `new RegionFrame(new Vector3(getX(), getY(), getZ()), astroState)` when the state is available. Placing sets the debug velocity to zero through the existing `setVelocity` path and leaves the spin alone. Hold the anchor in a new synced `COMPOUND_TAG` data field (empty when not orbiting) with keys for the body id, the anchor time as a long and the six doubles; write it in the place and clear methods themselves so clients learn of it even while the game is frozen, and again when a hop moves the anchor. Put the encoding and decoding in one small class that game tests and the client share. Save the same tag under a key such as `CraftOrbit` in `addAdditionalSaveData`, and restore it in `readAdditionalSaveData`; a missing or unreadable tag means not orbiting (log an unreadable one).

Once a tick on the server, if the craft is orbiting, call `stateAt` with the clock's value so hops happen as time passes. Laziness is fine too: nothing depends on when a hop happens. Log a propagation failure once per craft, not once per tick.

Add the `orbit` subcommands from the spec's R1. Body names are literals `earth`, `moon`, `sun` mapped to catalog ids; because they are literals, `clear` and `info` sit beside them under `<craft>` without ambiguity. Numeric arguments use the existing `number()` argument type so that infinities reach the command's own message. Make `move` refuse an orbiting craft, and add the body to `list`. One `BodyCatalog` instance per side is enough; it is immutable.

Game tests in a new `gametest/OrbitGameTests.java`, covering the list under "Automated" in the spec. For the clock-dependent ones, read `WorldClock` at placement and again after `thenIdle(n)` and compare with the closed form at the clock value actually read, not at an assumed tick count. For "what a client is given", encode the synced tag, decode it into a fresh `CoastingOrbit` and compare `stateAt(t)` with the entity's for equal doubles. Give these tests their own `Scene` numbers or coordinates so they do not share chunks with `CraftGameTests`.

### Milestone 3: the sky


After this milestone the feature is complete and a person with a game window can see it.

Server to client clock. Add a play-to-client custom payload carrying one long, registered like `craft/SeatRequest.java` registers its payload but with `playToClient`. Send it from a `ServerTickEvent.Post` listener that runs after `ClockTicks` (same event, after the advance), to every player whose level is `spacemod:space`, every tick including frozen ones. The handler on the client only stores the value; keep client-only classes out of anything a dedicated server loads.

Display time. Add a Minecraft-free class in `spacemod.sky` that turns received clock values into the time to draw at. A workable algorithm: it keeps `from` and `to`; on each client tick set `from = to` and choose the new `to`. If the latest received value differs from `from` by more than one second, snap both to it (join, sprint, a clock that went back). Else if the received value has not changed for three client ticks, set `to` to it (frozen). Else set `to = from + 50_000 + (latest - (from + 50_000)) / 10`, but not less than `from`. Each frame draws at `from + (to - from) * partialTick`. Unit-test steady ticks, jittered arrival (two values in one tick, none in the next), a freeze, a resume and a jump. If a better rule suggests itself, use it; the requirements are the spec's three bullets.

Scene from a craft. Add a Minecraft-free function in `spacemod.sky` that takes the catalog, the craft's `AstroState` at the display time and returns a `SkyScene` in the central body's frame: for each catalog body, its position is `BodyFrames.convert(tree, new AstroState(id, t, zero), centralBody)`, its radius the catalog's, and the viewer is the craft's position. The Earth keeps REND-04's spin axis and prime meridian; the Moon gets spin axis `(0, 0, 1)` and prime meridian equal to the unit vector along the Moon-to-Earth direction with its Z component removed. Bodies with less than 1 km between their surface and the viewer are left out of the drawn list, but the Sun's position must still be available for lighting the others (today `view()` finds it in the list, so pass it separately or filter after computing `sunDirection`). Unit-test against values written out in the test: a craft at `(6771008.8, 0, 0)` about the Earth sees the Earth at yaw 90, pitch 0, 140.41 degrees across; at `(0, 6771008.8, 0)`, yaw 0; a craft at `(1837400, 0, 0)` about the Moon sees the Moon at yaw 90, 142.02 degrees across; the Moon's prime meridian points at the Earth at several times.

Source selection. Add a Minecraft-free class in `spacemod.sky` that holds the client's associated craft ID and implements the association rules of the spec's R5. Each client tick it is given the craft the player is seated in (if any) and the loaded craft with their IDs, distances from the player and whether they are orbiting, and it updates the association. It is reset on logout and on leaving the space dimension, and it keeps running while a manual override is set. Unit-test: sit then get up with a nearer orbiting craft present (no switch); sit in the second craft (switch); get up from a craft that is not orbiting beside one that is (default sky); clearing the associated craft's orbit (default sky, no switch); ending by distance on both sides of 128 blocks and by the craft disappearing; acquisition with no association, including the equal-distance tie. This class is the only place that knows how a craft is chosen, so that the region manager can replace it. `client/SkyState` asks it for the source and builds the scene from that craft's orbit at the display time, keeping one `CoastingOrbit` per craft entity that is rebuilt whenever the synced tag changes. A craft whose `stateAt` fails counts as not orbiting.

Renderer. `SpaceSkyEffects` asks `SkyState` for the scene at the frame's partial tick. `SkyRenderer` currently bakes each body's orientation into its mesh and caches by body id, which is fine for the Earth and wrong for the Moon once the Moon moves. Add a `mat3` uniform to the celestial shader that is applied to `Position` before it is used for both the direction and the normal, set it to the identity for bodies whose orientation is the baked one, and for the Moon to the rotation about native +y that takes the baked prime meridian to the scene's. Do not rebuild meshes per frame. Check the sign with a unit test of the matrix, because it cannot be seen from a sandbox.

`/spacemodsky`. Add `viewer auto`; make the existing `viewer` forms set a manual override; make `report` print the source line first and then the lines for the scene currently drawn. Logging out returns to `auto`.

### Milestone 4: the candidate


Run everything in "Concrete Steps", re-read the spec against the diff, update this plan's living sections, and commit `FLY-01: candidate C1` (an empty commit is fine). The message states the contract revision, the commands and their results, significant decisions, what could not be checked (anything needing a window, and two clients), and copies the spec's requester checks with any command needed to start the client, the server and the second client (`./gradlew :mod:runServer`, `./gradlew :mod:runClient`, `./gradlew :mod:runClient2`; the server needs `online-mode=false` in `mod/run/server.properties`).


## Concrete Steps


All commands run from the root of this worktree.

While working on M1 and the Minecraft-free parts of M3:

    ./gradlew :mod:test

While working on M2 and the game-facing parts of M3:

    ./gradlew :mod:runGameTestServer

Expect `BUILD SUCCESSFUL` and, in the log, a line reporting that all required tests passed. The task deletes its own world first and fails if no test completed.

Before the candidate:

    ./gradlew build
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop

All three exit 0. The last one starts a dedicated server and stops it by itself; it is the check that no client class is loaded server-side, which the new client packet handler could break. If Gradle cannot write its home directory or reach a repository from an agent sandbox, use a workaround that is not committed and list it in the candidate message.


## Validation and Acceptance


The behaviour to demonstrate, in a creative world with cheats and a game window: enter the space dimension, spawn a craft with `/spacemod craft spawn 0 64 20 0`, sit in the pilot seat, freeze the game, run `/spacemod craft orbit <id> earth circular 400`, and run `/spacemodsky report`. It names the craft as the source and puts the Earth at yaw 90.0, pitch 0.0, 140.4 degrees across. Run `/tick sprint 27724`, wait for it to finish and report again: the Earth is at yaw 0.0 within a degree. Again: yaw -90.0. The craft has not moved in Minecraft throughout. The full list of requester checks is in the task spec under "Acceptance criteria".

The yaw values follow from the axes and are worth understanding when a test disagrees. The craft starts on the astronomical +X axis, so the Earth is towards -X, which is native west, which is Minecraft yaw 90. A quarter orbit later the craft is on +Y, the Earth is towards -Y, which is native +z, south, yaw 0. A sky that goes round the other way means `M` was applied as its inverse.

Without a window, acceptance rests on the unit and game tests of each milestone. State plainly in the candidate that nothing was seen on screen.


## Idempotence and Recovery


Every command above can be re-run. Game tests start from a fresh world each time. `:mod:runClient` and `:mod:runServer` keep their worlds under `mod/run/`; deleting `mod/run/world` resets the server's world and nothing else needs cleaning. The change is additive for existing saves: a craft saved before this node has no orbit tag and loads as not orbiting.


## Artifacts and Notes


Values computed while planning from the catalog's constants, for tests and for checking output:

    Earth, 400 km circular: a = 6771008.8 m, speed 7672.594 m/s, period 5544.866 s,
        quarter orbit 27724 ticks, Earth 140.41 degrees across
        Earth's yaw after 0, 1/4, 1/2, 3/4 of an orbit: 90, 0, -90, 180 (pitch 0)
    Moon, 100 km circular: a = 1837400 m, speed 1633.5 m/s, period 7067.5 s,
        quarter orbit 35337 ticks, Moon 142.02 degrees across


## Interfaces and Dependencies


No new dependencies. At the end of the work the following exist; names inside them may change if the implementer finds better ones, since none is part of the contract.

In `mod/src/main/java/spacemod/coast/`, free of Minecraft imports:

    public final class CoastingOrbit {
        public static final long HOP_MICROS;
        public CoastingOrbit(AstroState anchor);
        public AstroState anchor();
        public Result stateAt(long t);    // Result: a state at t, or CORE-01's failure
    }

plus the circular-state formula and the validation described in Milestone 1.

On `spacemod.craft.CraftEntity`:

    public void placeInOrbit(AstroState state);     // no validation; the commands validate first
    public boolean clearOrbit();
    public Optional<CoastingOrbit> orbit();
    public Optional<RegionFrame> flightRegion(long t);

In `mod/src/main/java/spacemod/sky/`, free of Minecraft imports: the display-time class, the scene-from-craft function and the sky-association class of Milestone 3.

A play-to-client payload `spacemod:clock` carrying one long, with its client handler in `spacemod.client`.


---

Revision note (2026-12-15): first version, written by the planning agent together with the task spec.

Revision note (2026-12-15): revised with the task spec before approval, for the requester's clarifications on the first draft. The sky source now follows an explicit craft association, the placement commands require periapsis 1 km above the atmosphere boundary with the check confined to the command layer, and Earth rotation is flagged for a separate roadmap node.

Revision note (2026-12-15): updated by the implementation agent with the contract revision, progress, discoveries and implementation decisions for candidate C1.
