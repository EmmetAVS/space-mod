# Target display for the pilot (roadmap node UI-05)

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node UI-05 in `docs/roadmap.md`. The binding requirements are in `docs/tasks/UI-05-target-display.md` as approved on `main`; where this plan and that spec differ, the spec wins. At the start of implementation, record the contract revision here (`git log -1 --format=%H main -- docs/tasks/UI-05-target-display.md docs/decisions/CORE-02-coordinate-time-identity.md`) and name it in every candidate message.

## Purpose / Big Picture

A pilot presses `]` and chooses another spacecraft, or a player floating in space. A small panel in the top-right corner then names it and gives its distance and closing speed, and a marker over the world shows which way it is, with a pointer at the screen's edge when it is out of view. This works beside the target and thousands of kilometres from it, where Minecraft loads and draws nothing. `\` clears it. A target that stops existing is reported in chat and cleared.

## Progress

- [x] (2026-12-31) Planning: read UI-02's spec and plan, the region, craft, universe and clock code, the session tool's guide; wrote the task spec and this plan.
- [ ] M1: distance, closing speed, text and marker placement, with unit tests.
- [ ] M2: server-side selection and messages, with game tests.
- [ ] M3: key bindings, panel and marker on the client.
- [ ] M4: session `sessions/UI-05`, full validation, candidate.

## Surprises & Discoveries

- Observation: the client cannot work this out alone. It only has craft entities it tracks, within the server's view distance, and it has no astronomical state for other floating players at all.
  Evidence: `CraftEntity` publishes its orbit as synced entity data, which reaches only tracking clients; `RegionMessage` tells a floating player only their own region.
- Observation: an orbiting craft has a state at any distance with nothing loaded, from its saved record alone.
  Evidence: `universe.craft(id)` gives a `CraftRecord` whose `orbit().stateAt(t)` needs no entity or region.
- Observation: a floating player has a state only while in a region.
  Evidence: `RegionManager.floatingState(player)` returns null otherwise.

## Decision Log

- Decision: the server computes the separation position and velocity each tick and sends them to the pilot. The client only extrapolates and draws.
  Rationale: one path for craft and players, loaded or not; the values are the authoritative ones by construction and a game test can check what is sent. A message of under 100 bytes per tick per pilot with a target is negligible. UI-02 chose client computation because the client already had its inputs; here it does not.
  Date/Author: 2026-12-31, planning agent.
- Decision: choose by stepping through targets with a key, not by a list screen, a command or aiming.
  Rationale: smallest thing that works from the seat for far targets, which cannot be aimed at. The first press takes the nearest; later presses follow a fixed order (craft before players, then by UUID as text, wrapping) starting after the current one, so that targets changing places in distance cannot make the cycle skip one.
  Date/Author: 2026-12-31, planning agent.
- Decision: default keys `]` and `\`.
  Rationale: unbound in vanilla 1.21.1, by CTRL-01 (keypad, `=`, `-`, `I`) and by the session tool (`K J N M C`).
  Date/Author: 2026-12-31, planning agent.
- Decision: the report of a lost target is a chat system message.
  Rationale: it stays readable if the pilot was looking elsewhere or standing; an action-bar line vanishes in three seconds.
  Date/Author: 2026-12-31, planning agent.
- Decision: a separate top-right card instead of more rows in UI-02's panel.
  Rationale: that panel is already about 175 pixels tall, and its accepted layout stays untouched.
  Date/Author: 2026-12-31, planning agent.
- Decision: V0, no independent suite.
  Rationale: display only; it writes nothing.
  Date/Author: 2026-12-31, planning agent.

## Outcomes & Retrospective

Not yet started.

## Context and Orientation

Paths are from the worktree root. `core/` is plain Java with the orbit mathematics; `mod/` is a NeoForge 21.1 mod for Minecraft 1.21.1. Run everything with `./gradlew`.

**Universe time** is the world's astronomical clock in microseconds (`spacemod.universe.Universe.micros()`). An **astronomical state** (`spacemod.frames.AstroState`) is a central body, a time, and position (m) and velocity (m/s) in that body's frame. **Native** axes are Minecraft's (x east, y up, z south); `spacemod.frames.NativeAxes.toNative` turns an astronomical vector into them. A **flight region** (`spacemod.region.Region`) is a patch of the space dimension standing for a moving patch of real space: a place in it is a native offset from a point that follows an orbit. Regions translate and never rotate, so a direction in native axes is the same direction in the Minecraft world and in space, and it matches the drawn sky.

Under `mod/src/main/java/spacemod/`:

- `universe/Universe.java`, `universe/CraftRecord.java`: `Universe.of(server).crafts()` and `.craft(uuid)`; a record has `id()`, `orbit()` (null if not orbiting). Removed craft have no record.
- `coast/CoastingOrbit.java`: `stateAt(t)` returns `CoastingOrbit.At(state)` or `Failed`.
- `region/Member.java`: `public static AstroState in(String body, AstroState state)` converts a state into another body's frame at the same instant.
- `region/RegionManager.java`: `of(server)`; `tick()` runs once a server tick and ends with `CraftPresence.tick`, `keepLoaded()` and `RegionMessage.send(this, space)`, with `now` the time everything is at; `floatingState(player)` gives a floating player's state or null.
- `craft/CraftEntity.java`: the loaded craft. `craftId()`, `shortId()` (first 8 characters), `seatOf(player)`, `orbit()`, `pose(partialTick)` (drawn centre and rotation). `craft/PilotInput.java` is the model for a client-to-server message: a record registered with `registrar.playToServer`, naming the craft's entity ID, with a public `handle(ServerPlayer)` that checks the sender and that game tests call directly.
- `region/RegionMessage.java` is the model for a server-to-client message that the client receives through a static `Consumer` set by client code, so that a dedicated server loads no client class. Send only if `player.connection.hasChannel(TYPE)`: game-test players have no channel.
- `instruments/`: Minecraft-free text and values of UI-02's panel, unit tested in `mod/src/test/java/spacemod/instruments/`.
- `client/NavigationHud.java`: UI-02's card, registered with `RegisterGuiLayersEvent.registerAbove(VanillaGuiLayers.HOTBAR, ...)`; note its checks for F1 (`options.hideGui`), F3 (`getDebugOverlay().showDebugScreen()`), dimension and vehicle. Its drawing style should be reused.
- `client/SkyState.java`: owns the client's one estimate of universe time; `nextTime()` and `hasTime()` are package-private.
- `client/craft/PilotKeys.java`: how key bindings are declared, registered and read on press.
- `client/craft/CraftCameras.java`: the seat camera, which rolls with the craft. `client/craft/CraftDrawing.java` shows `RenderLevelStageEvent`, which gives the camera, `getModelViewMatrix()` and `getProjectionMatrix()`.
- `gametest/CraftGameTests.java`: the package-private `Scene` class gives a test its own patch of space with logged-in mock players, commands and clean-up; `gametest/RegionGameTests.java` shows floating players and regions.

The in-game session tool is described in `tools/session/README.md` and `sessions/README.md`; `sessions/addon/` has `CraftSetup.pair(up, ahead, speed)`, which seats two players in two craft with a given separation and speed, and `Space.put`, `Space.orbit` and `Space.state`.

## Plan of Work

### M1: values, text and marker placement

In `spacemod.instruments` (no Minecraft imports) add:

- `TargetReadout(double distance, double closingSpeed)` with `of(Vector3 separation, Vector3 relativeVelocity)`: distance is the norm; closing speed is minus the dot product of the two divided by the distance, and 0 at zero distance.
- `TargetText`: distance as `347 m` below 10,000 m and `12.3 km` (grouped, one decimal) from there; closing speed as `closing 2.0 m/s` or `receding 4.0 m/s`, and `0.0 m/s` when it rounds to zero. Use `Locale.ROOT`.
- `ScreenMarker`: given a point in clip coordinates (`x`, `y`, `w`, as a projection matrix yields them), the GUI width and height and a margin, returns the pixel position, whether it is on screen, and for an off-screen or behind target (`w <= 0`) a point on the margin rectangle and the angle of the pointer. A point exactly behind must give a definite edge.

Unit-test each. `./gradlew :mod:test`.

### M2: the server

New package `spacemod.target`, no client imports.

- `TargetSelect(int entityId, boolean clear)`, client to server, like `PilotInput`. `handle` accepts only a living, non-spectator player in space who is in seat 0 of that craft entity, whose craft is orbiting.
- `Targets`: a map from pilot UUID to target (kind craft or player, and UUID), held per server and not saved. Candidates are orbiting craft records with a state at `now`, except the pilot's own, and players in space for whom `floatingState` is non-null, alive and not spectators. A `tick(server, regions)` called from the end of `RegionManager.tick()` (one line, next to `RegionMessage.send`) does the following for each selection: drop it silently if the pilot is offline, dead or out of space (when offline, forget it); if the target is no longer a candidate or is the craft the pilot sits in, remove it and send the chat message `Target lost: <name> is no longer available`; otherwise, if the pilot is in seat 0 of an orbiting craft, work out the separation and send it.
- The separation: own state from the own craft record's orbit at `now`; the target's from its record's orbit or `floatingState`; convert the target with `Member.in(own.body(), target)`; subtract position and velocity; convert both differences with `NativeAxes.toNative`.
- `TargetUpdate(Optional<Content>)`, server to client, `Content(boolean player, UUID id, String name, long t, Vector3 separation, Vector3 relativeVelocity)`. Sent every tick while there is something to show, and once empty when it stops (cleared, lost, got up, craft stops orbiting). Keep the function that builds a pilot's content separate and public, so that game tests can call it without a network channel.

Check that `floatingState` is not null for a tick during a region transfer, a recentring or a seat change; a game test must cover this. If it can be, keep the selection through a gap of up to one second before calling the target gone, which R4 allows, and record it here.

Add `gametest/TargetGameTests.java` using `Scene` with its own scene numbers. Cover the acceptance list in the spec. Set states with `/spacemod craft orbit <id> earth state x y z vx vy vz` (metres, m/s) so that the expected separation is written down in the test, and compare within 0.1 m and 0.01 m/s. Use `/tick freeze` semantics already used by other tests if exact time matters.

### M3: the client

- `client/craft/TargetKeys.java`: bindings `key.spacemod.target_next` (`GLFW_KEY_RIGHT_BRACKET`) and `key.spacemod.target_clear` (`GLFW_KEY_BACKSLASH`) in `key.categories.spacemod`, sending `TargetSelect` on press as `PilotKeys.press` does.
- `client/TargetHud.java`: keeps the newest `TargetUpdate` (cleared on logout and on leaving space). In `RenderLevelStageEvent` at `AFTER_ENTITIES` it copies the model-view and projection matrices and the camera position. Its GUI layer draws the card at the top right and the marker.
- Time: advance the separation by `relativeVelocity * (displayTime - t)` using `SkyState`'s clock, limited to 0.5 s; compute `TargetReadout` from the result. The same numbers go to card and marker.
- Where the marker points: if the client has the target's entity (the craft with that `craftId()`, or `level.getPlayerByUUID`) and the pilot's craft, and the difference of their drawn centres is within 32 m of the server's separation, use the drawn centre of the target's entity (body centre for a player). Otherwise use the own craft's drawn centre plus the separation. Subtract the camera position, then multiply by model-view and projection to get clip coordinates for `ScreenMarker`. For very distant targets, normalise the camera-relative vector to a fixed length (for example 100 blocks) first, so that the far clipping plane and `float` precision play no part.

The check against the drawn position guards against an entity that is near in Minecraft coordinates but belongs to another region.

### M4: session and candidate

Write `sessions/UI-05/` (`session.json`, `src/`) with the five requester steps of the spec. Teach the add-on the two new keys if a headless run needs them, or call `TargetSelect.handle` on the server for simulated players. Steps check on the server what the pilot would be sent; what is only drawn is marked `notDone` in a headless run. For the far craft use `Space.orbit`; for a far floating player, let B get up near A's craft, then give A's craft the distant orbit.

Run `./gradlew build`, `./gradlew :mod:runGameTestServer`, `./gradlew :mod:runServer -PsmokeStop` and `tools/session/session run UI-05 --headless`. Each takes minutes, not hours. Then commit `UI-05: candidate C1` with the contract revision, commands and results, decisions, what only a window can show, and the command for the requester: `tools/session/session run UI-05`.

## Concrete Steps

From the worktree root:

    ./gradlew :mod:test                       # M1
    ./gradlew :mod:runGameTestServer          # M2
    ./gradlew build :mod:runServer -PsmokeStop
    tools/session/session check UI-05
    tools/session/session run UI-05 --headless

Commit after each milestone with a message starting `UI-05:`.

## Validation and Acceptance

As in the spec's "Acceptance criteria". In short: unit and game tests pass, the dedicated server starts, the session passes headless, and the requester sees in two windows that the marker sits on a near target, leads to a far one, and that a departed target is reported once and cleared.

## Idempotence and Recovery

Nothing is saved and no existing data changes; every command can be re-run. Removing the feature is removing the new files and the one call in `RegionManager.tick()`.

## Artifacts and Notes

None yet.

## Interfaces and Dependencies

No new dependencies.

    record TargetReadout(double distance, double closingSpeed)        // spacemod.instruments
    record TargetSelect(int entityId, boolean clear) implements CustomPacketPayload   // spacemod.target
    record TargetUpdate(Optional<TargetUpdate.Content> content) implements CustomPacketPayload
    Targets.tick(MinecraftServer server, RegionManager regions)

---

Revision note (2026-12-31): first version, written with the task spec.
