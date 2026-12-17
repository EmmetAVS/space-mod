# Fly the placeholder spacecraft from its pilot seat

This ExecPlan implements roadmap node **CTRL-01** ([roadmap](../../roadmap.md)). Maintain this living document under [PLANS.md](../../../PLANS.md), updating Progress, Surprises & Discoveries, Decision Log and Outcomes & Retrospective at each checkpoint. The approved [CTRL-01 task spec](../../tasks/CTRL-01-basic-flight-controls.md) is the contract; this plan describes one way to deliver it.

## Purpose / Big Picture

A seated pilot can finally change the spacecraft's orbit. In a 400 km Earth orbit, burn nose-first along the direction of travel and watch apoapsis (the orbit's highest point) increase. Point the other way and burn to lower periapsis (the lowest point). The fuel reading drops while firing; when it reaches zero the craft coasts on its new orbit. A passenger stays seated through burns and turns and sees the same orbit and sky.

## Progress

- [x] (2026-12-17 01:52Z) Recovered the branch and confirmed FLY-01 and CORE-06 are done on `main`. Found no prior CTRL-01 contract, plan or verification report.
- [x] (2026-12-17 01:52Z) Traced the clock, craft pose, orbit, save and client display paths, and drafted the task spec and this plan.
- [ ] Requester approves the contract through the launcher.
- [ ] Implement and test a server-owned powered step and persisted fuel.
- [ ] Connect authorized pilot input, commanded turns and synchronized display.
- [ ] Run V0 validation and submit a candidate with results and requester reproduction steps.

## Surprises & Discoveries

- `ClockTicks.afterTick` advances the universe clock after entities finish ticking, and only on normal ticks. `CraftEntity.tick` already reads that clock; counting entity calls or using wall time for propulsion would give a different answer during freeze, lag or a gap in ticking.
- `OrbitCommands.info`, `CraftEntity.flightRegion`, `SkyState` and `NavigationPanel` all already read a `CoastingOrbit`, the core-backed state from a known position and velocity at a known time. `NavigationHud.update` currently passes `Optional.empty()` explicitly for fuel. No second client-side flight model is needed.
- `FlightResult.Success.thrusting()` is false at the end of a closed burn, because `Burn` covers `[start, end)`. This does not mean the step ran without thrust. Compute the displayed active status after a committed step from the successful applied burn, remaining fuel and eligible controls.

## Decision Log

- Decision: Use one CORE-06 burn per eligible tick, then store its endpoint as the new coast anchor (the state and time from which the core computes a coast). Rationale: controls can change every tick, burn history stays bounded, and an unloaded craft has a complete state from which to coast. CORE-06 R6 includes chained one-tick burns; the 50 ms re-anchoring is only for powered intervals. Preserve FLY-01's existing 30-day re-anchoring grid during any unpowered stretch. Date/Author: 2026-12-17 / planner.
- Decision: Continue sending orbit anchors, add flight readings to the same synchronized tag, and keep only committed fuel and orbit in the save. Rationale: fuel and its orbit reach observers together; coasting estimates can be rendered smoothly between updates without authorizing a client to simulate thrust or resuming a latched engine after load. Date/Author: 2026-12-17 / planner.
- Decision: Use separate, rebindable pilot keys and fixed-rate rotation about a craft-relative axis plus a single main engine. Rationale: this keeps free-look and dismount working and gives enough control to demonstrate prograde and retrograde burns without a targeting system. The placeholder constants give 30 s at full throttle and a change large enough to see on the instruments after a short burn. Date/Author: 2026-12-17 / planner.

## Outcomes & Retrospective

The planning draft describes the full path from keyboard input to the core's powered motion and the passenger's display. No implementation tests or in-game checks ran during planning. At candidate time, record the results and any limitations in this section.

## Context and Orientation

`core/src/main/java/spacemod/flight/` is the Minecraft-free powered-flight implementation (CORE-06). `FlightState` holds a `StateVector` (position and velocity), time in integer microseconds, and propellant in kg. `Propulsion` holds dry mass, maximum thrust and effective exhaust velocity. `FlightPath.at` advances that state with the supplied burns; it applies gravity, reduces mass and handles exhaustion within a step. Each path needs the central body's gravitational parameter `mu`, available from `Bodies.CATALOG` in `mod/src/main/java/spacemod/coast/Bodies.java`. `core/src/main/java/spacemod/frames/NativeAxes.java` converts vectors between Minecraft and astronomical axes.

`mod/src/main/java/spacemod/craft/CraftEntity.java` owns server pose, seat assignments, rider positions, the orbit and its save data. `CraftDesign.SEATS` defines seat 0 as pilot and the craft nose as local `+z`. `craft/math/Quat.java` (under the same Java package tree) rotates a vector via `apply`; multiplying `rotation.mul(delta)` turns around a craft-local axis. `craft/math/CraftMotion.java` implements debug spin and translation; a positive pitch points the nose down, a positive yaw points it right and a positive roll lowers the right side. `craft/CraftCommands.java` and `craft/OrbitCommands.java` provide operator commands. `craft/OrbitTag.java` writes the orbit anchor to a Minecraft compound tag, a named collection of fields used for saving and network synchronization. Its existing empty tag means no orbit.

`mod/src/main/java/spacemod/clock/WorldClock.java` provides the time all craft share. `clock/ClockTicks.java` advances it by `UniverseClock.NORMAL_TICK_MICROS` (50,000) after a normal server tick. `mod/src/main/java/spacemod/coast/CoastingOrbit.java` uses the core's unpowered propagator when asked for a state at a time and can advance its stored anchor in whole 30-day hops. The flight-region mapping uses the craft's native centre and its astronomical orbit state. `mod/src/main/java/spacemod/client/SkyState.java` already derives the sky from that same orbit and a display clock; `client/NavigationHud.java` samples it for the panel. `mod/src/main/java/spacemod/instruments/Fuel.java`, `NavigationPanel.java` and `NavigationText.java` already implement the model-to-text path for a supplied fuel mass and capacity. The hull, seat offsets and camera interpolation already work from the native pose; leave that path in place.

## Plan of Work

### Milestone 1: Commit a powered interval through the core

In `mod/src/main/java/spacemod/craft/PoweredStep.java`, put the placeholder constants and a small, Minecraft-independent adapter from one craft step to `FlightPath`. It takes a coasting state at the interval start, an end timestamp, fuel, fractional throttle, and the starting direction and angular velocity in astronomical axes. Construct a `FlightState` from the starting state and fuel and one `Burn` from start to end, and evaluate at end. The caller can inspect `FlightResult.Success` or `Failure` directly; do not implement parallel integration or exhaustion arithmetic in the mod. On a successful finite result, commit the returned state and returned fuel together; `accuracyGuaranteed=false` does not by itself mean the core returned no state. Preserve the old state and fuel on a failure and log the reason on shutdown. Do not apply `Placement` restrictions to the result.

In `CraftEntity.tick` and `tickOrbit`, capture the server clock and keep a transient time for the preceding eligible tick. An eligible tick is a normal server tick of a loaded orbital craft in space. When it follows the preceding eligible tick by exactly one normal interval, evaluate any authorized powered interval from that previous time through `now`. Take the orbit's state at the interval start, not at `now`; otherwise the burn would integrate gravity and thrust one interval into the future. Snapshot the current valid controls once for the interval being committed. No newer input changes already committed intervals. Ignore duplicate times while frozen; on the first tick without a predecessor establish the baseline, and after a larger or backwards time gap disarm, clear steering and coast instead of applying a late burn. Reset the baseline whenever orbit placement or clearing invalidates it. Keep `ClockTicks` unchanged. Never use the interval algorithm for a craft without an orbit. When not burning, use existing coast advancement and failure reporting.

Put a fuel field in `CraftEntity`'s save methods next to the existing `CraftOrbit` save. Distinguish a missing fuel key (legacy: full) from a saved zero (empty); a malformed present value should be logged and treated as empty. Keep the existing saved orbit and attitude format. Persist only committed mass; no pilot intent, engine latch, control timeout, or steering belongs in the save. Clearing or replacing the orbit does not set fuel. Verify the adapter and save/load handling before wiring the controls; run `./gradlew :mod:test :mod:runGameTestServer`. The powered adapter must match a direct `FlightPath` call, including an exhaustion within the step, and legacy and empty saves must produce different fuel quantities.

### Milestone 2: Accept pilot input and turn the same pose that thrust follows

Add `mod/src/main/java/spacemod/craft/PilotInput.java` as a serverbound payload on the pattern of `SeatRequest`: a craft entity ID, a steering-button bitmask, a signed throttle step (`-1`, `0`, `1`) and an engine-toggle flag. Reject unknown mask bits, out-of-range steps and unauthorized senders before touching control state. Resolve the craft in the sender's server level and check dimension, orbit, liveness, spectator status, actual vehicle identity and seat 0. Run the handler on the server thread. Keep the active sender's identity, last accepted input time and current settings on the craft, and recheck that pilot before every step. Clear the commands at the seat mutation paths in `board` and `removePassenger` as well, so changing seats and boarding again between two ticks cannot retain controls. On timeout turn off the engine and release held steering; loss of seat ownership clears the throttle too.

Add `mod/src/main/java/spacemod/client/craft/PilotKeys.java` as a client-only subscriber. Register mappings with NeoForge's `RegisterKeyMappingsEvent` on the mod bus and read them in `ClientTickEvent.Post`. Localize names and the category in `mod/src/main/resources/assets/spacemod/lang/en_us.json` (create it if absent). Send held axes and single-press throttle or toggle events only for the local pilot of an orbital craft. Send neutral heartbeat input even with a screen open while that pilot stays aboard, and discard actionable presses made through a screen, when unseated, or while changing crafts. Keep game-client imports confined to the client classes. The server should integrate at most once per advancing tick regardless of how many messages arrive.

Convert the mask to a craft-local vector `(pitchDown − pitchUp, yawLeft − yawRight, rollRight − rollLeft)`. Normalize a nonzero vector and scale it to `Math.toRadians(45)`. Use the old orientation to transform both the local angular velocity and `(0, 0, 1)` to native vectors, then use `NativeAxes.toAstro` on both for the burn. Advance the hull with that same local turn over 0.05 s. When pilot steering replaces debug spin, rebase `CraftMotion` at the new pose with no residual spin; with neutral pilot steering use the active debug spin's local axis and signed rate to form the corresponding angular velocity for a burn. Reuse the existing `ROTATION` publication, interpolation and `positionRider`. Keep the native centre unchanged in orbit. At this checkpoint a GameTest should show a pilot steering and changing orbit, while passenger and wrong-craft inputs change neither. Run `./gradlew :mod:test :mod:runGameTestServer`.

### Milestone 3: Publish and display the committed state

Use `CraftEntity`'s existing synchronized `ORBIT` tag for the anchor and a nested flight-reading tag containing fuel, throttle, engine enabled, actual thrusting and resolved applied pilot steering. `OrbitTag.decode` must still accept the old orbit-only shape and ignore these additional fields; the packet for a cleared orbit is still empty. Keep the disk orbit encoding independent of this transient telemetry. Publish changes after a step, and publish cutoffs, pilot changes and orbit placement or clearing even when there is no new powered interval. Do not mark thrust active until a step succeeds, and clear it on fuel exhaustion, refusal of a powered step, cut or loss of control. Encode a fresh tag when something changes rather than mutating the tag already held by entity data.

Expose a read-only craft telemetry accessor used by `NavigationHud.update`; convert its fuel quantity to the existing `Fuel` record when creating `NavigationPanel`. Draw a compact throttle and engine status for the pilot, using the panel's existing visibility rules. Show `Off`, `Idle`, `Firing` or `Out of fuel`; the last takes precedence when the tank is empty. Passengers still see the fuel row. Preserve `Optional.empty()` in the general formatter for callers with no model, but update the panel fixture in `mod/src/main/java/spacemod/gametest/NavigationGameTests.java` to use fuel decoded by the same reader as the client from the wire tag and expect `200 / 200 kg (100%)`. `SkyState` and the panel should continue evaluating the received anchor at the existing display clock, not attempt to power it locally. No visual exhaust is added. Run the full validation below and commit the candidate when it passes.

## Concrete Steps

From the root of the assigned `node/CTRL-01-basic-flight-controls` worktree, use the Gradle wrapper with JDK 21. After approval, get the contract revision with:

    git log -1 --format=%H main -- docs/tasks/CTRL-01-basic-flight-controls.md docs/tasks/CORE-06-initial-powered-flight.md docs/decisions/CORE-02-coordinate-time-identity.md

At milestone checkpoints run the relevant tests above and commit only the milestone changes, with subjects beginning `CTRL-01:`. Before submitting the candidate run:

    ./gradlew build
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop

Expect `BUILD SUCCESSFUL` for each, zero failed GameTests and a clean server exit. Record the counts actually reported, the contract revision and the commands and results in `CTRL-01: candidate C<n>`. Include design decisions and limitations, including whether the interactive check could run.

## Validation and Acceptance

Use the existing headless tests and `SpaceTestLevel`/mock-player setup under `mod/src/main/java/spacemod/gametest/`. Add `FlightControlsGameTests` for the contract cases. Use the payload handler as the production input entry point; the key bindings still need interactive verification. Compare the committed position, velocity and mass to a direct core call with the same starting state and interval. Use an Earth circular orbit and a separate coasting reference to assert the sign of a tangential burn's change in orbital energy and the resulting apsis. Cover a nonzero angular velocity and its transformed thrust vector, scaled throttle, and cutoff after a tick starting with less fuel than a full tick needs. A low saved-fuel fixture can shorten exhaustion tests without adding a production refuel command. Compare both seats' transformed offsets using the existing seat-position conventions. Check repeated time under freeze, a gap, release, and pilot removal or handoff. Round-trip the published tag as in `OrbitGameTests`, including the burn endpoint and fuel together, and check saving and loading without clearing fuel or restarting the engine.

For the visual acceptance run `./gradlew :mod:runClient` with a creative world and cheats. Enter space and spawn the craft with `/spacemod craft spawn 0 64 20 180`; use `/spacemod craft orbit <id> earth circular 400`. At placement an equatorial Earth orbit moves along astronomical `+Y`, which is native `−z`. A yaw of 180° points the nose that way. Use `/spacemod craft seat @s <id> 0` if selecting the visible pilot seat by hand is inconvenient; on a two-client server use `/spacemod craft seat <passenger> <id> 1` for the other player. Raise throttle, fire briefly, cut, and compare the rise of apoapsis and fall in fuel against orbit `info` and the passenger's readings. Use a separate yaw-0 craft for the short opposing burn; it initially points native `+z`. Finish by exhausting the first tank and reopening the world to verify it remains empty. See the task spec for the complete sequence and player-visible expectations. Report interactive checks as pending if no game window or second client is available.

For the shared-view check, join the same local test server with `./gradlew :mod:runClient` (PlayerA) and `./gradlew :mod:runClient2` (PlayerB); `./gradlew :mod:runServer` starts the dedicated test server if needed. The two client tasks use separate run directories.

## Idempotence and Recovery

Builds and tests can be repeated in the worktree. Use a fresh creative test world or a newly spawned craft for each manual burn; orbit placement deliberately does not refill fuel. Do not edit the world save for requester checks. The save extension requires no conversion pass: a missing fuel field means a full legacy tank, and every new save writes the committed quantity. After a missed tick, unload or shutdown, re-enter the pilot seat and issue fresh input; the stored coast remains the starting point. On a failed step inspect the logged core reason before attempting another burn; the failure itself must not spend fuel or replace the orbit.

## Artifacts and Notes

At full throttle, `20,000 N / 3,000 m/s` is about `6.667 kg/s`; 200 kg therefore lasts 30 s, and a normal full-throttle tick uses about one third of a kilogram before exhaustion. The HUD rounds to whole kilograms, so it need not visibly change every tick. Record actual test output at the milestone or candidate where it is produced.

## Interfaces and Dependencies

Use `FlightPath(double mu, Propulsion propulsion, FlightState anchor, List<Burn> burns)`, `FlightPath.at(long time)`, and `NativeAxes.toAstro(Vector3)` from the existing `core` module. Keep `CraftEntity.orbit()`, `astroState(long)`, `flightRegion(long)` and `OrbitTag.decode(CompoundTag)` intact for existing callers. `PilotInput.handle(ServerPlayer)` should expose the same decision to the network registration and GameTests, for example through a boolean accepted result as in `SeatRequest.handle`. A `CraftEntity.flightTelemetry()` read-only accessor can expose mass, throttle, latch, thrust and steering without requiring a renderer. The internal names and tag layout may change during implementation; the task spec controls the observable behavior. Use existing NeoForge events and entity synchronization, with no additional mod dependency.

Planning revision note: named the existing navigation integration fixture and second client task so the fuel-row and shared-view checks can be reproduced.
