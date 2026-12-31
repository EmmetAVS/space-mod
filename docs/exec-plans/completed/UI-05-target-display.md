# Navigation computer and target display (roadmap node UI-05)

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node UI-05 in `docs/roadmap.md`. The binding requirements are in `docs/tasks/UI-05-target-display.md` as approved on `main`; where this plan and that spec differ, the spec wins. At the start of implementation, record the contract revision here (`git log -1 --format=%H main -- docs/tasks/UI-05-target-display.md docs/decisions/CORE-02-coordinate-time-identity.md`) and name it in every candidate message.

## Purpose / Big Picture

A pilot presses `]` to open a navigation computer: a screen listing the other spacecraft and the players floating in space, each with distance and closing speed. They click one. A small panel in the top-right corner then names it and gives its distance and closing speed, and a marker over the world shows which way it is, with a pointer at the screen's edge when it is out of view. This works beside the target and thousands of kilometres from it, where Minecraft loads and draws nothing. A button on the screen clears it. A target that stops existing is reported in chat and cleared.

## Progress

- [x] (2026-12-31) Planning: read UI-02's spec and plan, the region, craft, universe and clock code, the session tool's guide; wrote the task spec and this plan.
- [x] (2026-12-31) Planning: the requester asked for a navigation computer screen instead of stepping through targets with keys; revised both.
- [x] (2026-12-31) M1: distance, closing speed, text and marker placement, with unit tests.
- [x] (2026-12-31) M2: server-side selection and messages, with game tests.
- [x] (2026-12-31) M3: key binding, computer screen, panel and marker on the client (builds; not yet seen in a window).
- [x] (2026-12-31) M4: session `sessions/UI-05`, full validation, candidate C1.
- [x] (2026-12-31) Requester played `tools/session/session run UI-05` in windows (run `UI-05-20261231-144627`, candidate C1): all checks passed; feedback below.

Contract revision implemented: `76fd1cfed21199274b4fb7401967f6126595f795`.

## Surprises & Discoveries

- Observation: the client cannot work this out alone. It only has craft entities it tracks, within the server's view distance, and it has no astronomical state for other floating players at all.
  Evidence: `CraftEntity` publishes its orbit as synced entity data, which reaches only tracking clients; `RegionMessage` tells a floating player only their own region.
- Observation: an orbiting craft has a state at any distance with nothing loaded, from its saved record alone.
  Evidence: `universe.craft(id)` gives a `CraftRecord` whose `orbit().stateAt(t)` needs no entity or region.
- Observation: a floating player has a state only while in a region.
  Evidence: `RegionManager.floatingState(player)` returns null otherwise.
- Observation: `floatingState` has no gap during a region transfer or merge, so the planned one-second grace period is not needed.
  Evidence: a transfer replaces the floater's region in the same tick; `TargetGameTests.aFloatingPlayerStaysTheTargetAcrossRegions` moves a floating target 100 km away and back.
- Observation: a seat or death takes effect before the region manager's next tick, so `Contacts` checks the vehicle, the record of who is aboard and `isAlive` itself.
  Evidence: `RegionManager.dropGone` only runs in the tick.
- Observation: a game-test player who has been teleported between dimensions cannot be hurt until `hasChangedDimension()` is called, and `craft seat` on a craft that is not loaded seats the player some ticks later.
  Evidence: both made the first versions of the game tests fail.
- Observation: in a sandbox `./gradlew` needs `GRADLE_USER_HOME` on a writable copy of `~/.gradle`, and `-Djava.io.tmpdir` for `StarCatalogTest`; `tools/session/session` does the first itself.

## Decision Log

- Decision: the server computes the separation position and velocity each tick and sends them to the pilot. The client only extrapolates and draws.
  Rationale: one path for craft and players, loaded or not; the values are the authoritative ones by construction and a game test can check what is sent. A message of under 100 bytes per tick per pilot with a target is negligible. UI-02 chose client computation because the client already had its inputs; here it does not.
  Date/Author: 2026-12-31, planning agent.
- Decision: choose from a list on a navigation computer screen, not by stepping through targets with a key.
  Rationale: the requester expects the survival system to be a piece of equipment that the player consults; a list also scales to many contacts and can later host UI-03's map. Until craft are built from parts (CRAFT-02 to CRAFT-04) every craft has the computer.
  Date/Author: 2026-12-31, requester.
- Decision: everything is detectable now. One function, `Contacts.of(server, regions, observer craft)`, is the only answer to "what can this craft know about", used by the list, by selection and by the lost-target check.
  Rationale: the requester intends beacons that players share to broadcast position, and a craft component that detects what is visible without a beacon. Those rules then replace one function's body. Nothing else is built for them now: no interfaces, permissions or components.
  Date/Author: 2026-12-31, requester and planning agent.
- Decision: the list's order is fixed by the client when it opens and on the sort button.
  Rationale: rows that reorder by live distance move under the pointer.
  Date/Author: 2026-12-31, planning agent.
- Decision: default key `]`.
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

- Decision: record the requester's later direction, and build none of it in UI-05 beyond keeping a target as a kind and an ID, so that other kinds can be added.
  Rationale: the navigation computer is to become a block that players place. One interface is to choose people, craft, planets, asteroids, space stations and the like, as a tiered map (so that other star systems fit) with search. Players are to share beacons with individual players, and perhaps with everything carrying a tag; a beacon's small power cost may be a setting that can be turned off. A craft component is to detect what is visible without a beacon.
  Date/Author: 2026-12-31, requester.

- Decision: the panel is scaled to the room to the right of UI-02's card (`NavigationHud.cardRight()`).
  Rationale: the spec forbids covering that card, and at the smallest GUI width the two do not fit at full size.
  Date/Author: 2026-12-31, implementation agent.
- Decision: a near target that the client does not draw is marked along the separation from the camera, not at the point the separation reaches from the own craft.
  Rationale: R3 requires the marker's direction within 1° of the separation's; the two differ by parallax from the third-person camera.
  Date/Author: 2026-12-31, implementation agent.
- Decision: a drawn entity counts as the target if it is within 32 m plus 0.3 s of relative motion of the separation.
  Rationale: drawn entities trail the server; a fixed 32 m would let go of fast near targets.
  Date/Author: 2026-12-31, implementation agent.

## Outcomes & Retrospective

(2026-12-31) Everything in the spec is implemented, with no change to `core` or to what UI-02 shows. Unit tests, game tests, the dedicated server start and the headless session pass. Nothing that is drawn or pressed had been exercised before the requester's check.

(2026-12-31) The requester played all five steps. Their notes: they like it; they noted that F1, F3 and standing up hid the display and sitting down showed it. Suggestions, none of them a requirement yet: a name label at the marker, "so you can have multiple beacons at once"; colour coding; the display not showing while chat (`t`) is open (R2 asks for the marker to be hidden while any screen is open); and a navigation computer with a richer, science-fiction interface. In that run the session tool's own panel, at the top right, lay over the target panel, so the panel was hard to read there. PlayerB did not choose PlayerA in step 2, so the two sides were compared only by the headless run.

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

- `ComputerRequest(int entityId, Action action, Optional<UUID> target)`, client to server, like `PilotInput`, with actions `OPEN`, `CLOSE`, `SELECT` and `CLEAR`. `handle` accepts only a living, non-spectator player in space who is in seat 0 of that craft entity, whose craft is orbiting (`CLOSE` is always accepted), and `SELECT` only for a current contact.
- `Contacts.of(server, regions, own craft)`: orbiting craft records with a state at `now`, except the observer's, and players in space, other than the observer's pilot, for whom `floatingState` is non-null, alive and not spectators. Each has kind (craft or player), UUID, name and state.
- `ContactList(List<TargetUpdate.Content> contacts)`, server to client, sent every 5 ticks (and at once on `OPEN` and `SELECT`) to a pilot whose screen is open. Forget that it is open when the pilot stops being allowed or logs out.
- `Targets`: a map from pilot UUID to target (kind and UUID), held per server and not saved. A `tick(server, regions)` called from the end of `RegionManager.tick()` (one line, next to `RegionMessage.send`) does the following for each selection: forget it if the pilot is offline; drop it silently if the pilot is dead or out of space; if the target is no longer a contact or is the craft the pilot sits in, remove it and send the chat message `Target lost: <name> is no longer available`; otherwise, if the pilot is in seat 0 of an orbiting craft, work out the separation and send it.
- The separation: own state from the own craft record's orbit at `now`; the contact's from its record's orbit or `floatingState`; convert it with `Member.in(own.body(), state)`; subtract position and velocity; convert both differences with `NativeAxes.toNative`.
- `TargetUpdate(Optional<Content>)`, server to client, `Content(boolean player, UUID id, String name, long t, Vector3 separation, Vector3 relativeVelocity)`. Sent every tick while there is something to show, and once empty when it stops (cleared, lost, got up, craft stops orbiting). Keep the function that builds a pilot's content separate and public, so that game tests can call it without a network channel.

Check that `floatingState` is not null for a tick during a region transfer, a recentring or a seat change; a game test must cover this. If it can be, keep the selection through a gap of up to one second before calling the target gone, which R4 allows, and record it here.

Add `gametest/TargetGameTests.java` using `Scene` with its own scene numbers. Cover the acceptance list in the spec. Set states with `/spacemod craft orbit <id> earth state x y z vx vy vz` (metres, m/s) so that the expected separation is written down in the test, and compare within 0.1 m and 0.01 m/s. Use `/tick freeze` semantics already used by other tests if exact time matters.

### M3: the client

- `client/craft/ComputerKey.java`: binding `key.spacemod.navigation_computer` (`GLFW_KEY_RIGHT_BRACKET`) in `key.categories.spacemod`, sending `OPEN` on press as `PilotKeys.press` does.
- `client/NavigationComputerScreen.java`: a `Screen` with `isPauseScreen()` false, a scrolling list (Minecraft's `ObjectSelectionList`), sort and clear buttons, and the current target highlighted. It opens at the key press, fills from `ContactList`, sends `CLOSE` when removed, and closes itself when the player is no longer the pilot of an orbiting craft. It keeps its row order between updates as the spec says. Distances and closing speeds come from `TargetReadout` and `TargetText`, the same as the panel's.
- `client/TargetHud.java`: keeps the newest `TargetUpdate` (cleared on logout and on leaving space). In `RenderLevelStageEvent` at `AFTER_ENTITIES` it copies the model-view and projection matrices and the camera position. Its GUI layer draws the card at the top right and the marker.
- Time: advance the separation by `relativeVelocity * (displayTime - t)` using `SkyState`'s clock, limited to 0.5 s; compute `TargetReadout` from the result. The same numbers go to card and marker.
- Where the marker points: if the client has the target's entity (the craft with that `craftId()`, or `level.getPlayerByUUID`) and the pilot's craft, and the difference of their drawn centres is within 32 m of the server's separation, use the drawn centre of the target's entity (body centre for a player). Otherwise use the own craft's drawn centre plus the separation. Subtract the camera position, then multiply by model-view and projection to get clip coordinates for `ScreenMarker`. For very distant targets, normalise the camera-relative vector to a fixed length (for example 100 blocks) first, so that the far clipping plane and `float` precision play no part.

The check against the drawn position guards against an entity that is near in Minecraft coordinates but belongs to another region.

### M4: session and candidate

Write `sessions/UI-05/` (`session.json`, `src/`) with the five requester steps of the spec. Teach the add-on the new key if a headless run needs them, or call `ComputerRequest.handle` on the server for simulated players. Steps check on the server what the pilot would be sent; what is only drawn is marked `notDone` in a headless run. For the far craft use `Space.orbit`; for a far floating player, let B get up near A's craft, then give A's craft the distant orbit.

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
    record ComputerRequest(int entityId, Action action, Optional<UUID> target) implements CustomPacketPayload   // spacemod.target
    record ContactList(List<TargetUpdate.Content> contacts) implements CustomPacketPayload
    Contacts.of(MinecraftServer server, RegionManager regions, CraftRecord observer)
    record TargetUpdate(Optional<TargetUpdate.Content> content) implements CustomPacketPayload
    Targets.tick(MinecraftServer server, RegionManager regions)

---

Revision note (2026-12-31): first version, written with the task spec.

Revision note (2026-12-31): replaced cycling keys with the navigation computer screen and a single contacts function, at the requester's direction.
