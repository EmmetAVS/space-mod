# Fly the placeholder spacecraft from its pilot seat

This ExecPlan implements roadmap node **CTRL-01** ([roadmap](../../roadmap.md)). Maintain this living document under [PLANS.md](../../../PLANS.md), updating Progress, Surprises & Discoveries, Decision Log and Outcomes & Retrospective at each checkpoint. The approved [CTRL-01 task spec](../../tasks/CTRL-01-basic-flight-controls.md) is the contract; this plan describes one way to deliver it.

## Purpose / Big Picture

A seated pilot can finally change the spacecraft's orbit. In a 400 km Earth orbit, burn nose-first along the direction of travel and watch apoapsis (the orbit's highest point) increase. Point the other way and burn to lower periapsis (the lowest point). The fuel reading drops while firing; when it reaches zero the craft coasts on its new orbit. A passenger stays seated through burns and turns and sees the same orbit and sky.

## Progress

- [x] (2026-12-17 01:52Z) Recovered the branch and confirmed FLY-01 and CORE-06 are done on `main`. Found no prior CTRL-01 contract, plan or verification report.
- [x] (2026-12-17 01:52Z) Traced the clock, craft pose, orbit, save and client display paths, and drafted the task spec and this plan.
- [x] Requester approved the contract through the launcher (commit `be53ce4`; contract revision `be53ce48674461b91c9cc9f316db0612f775d2c6`).
- [x] (2026-12-17 02:07Z) First implementation session: read the contract, this plan and the relevant craft, orbit, core flight, HUD and GameTest code. Stopped at the requester's instruction before writing any code. No production code, tests or resources have been changed, and no builds or tests have been run.
- [x] (2026-12-17) Added the CORE-06 step adapter and persisted fuel (missing = full, zero = empty, malformed = empty and logged), plus the direct core comparison and save compatibility tests.
- [x] (2026-12-17) Milestone 2: added `craft/PilotInput.java`, server authority and timeout checks, powered ticks and commanded turns, and rebindable `client/craft/PilotKeys.java` with localization. Added the authority, rider, turn, and timeout GameTests.
- [x] (2026-12-17) Milestone 3: added synchronized `FlightTelemetry`, HUD fuel and pilot status, and tests for orbit changes, cutoff, exhaustion, freeze, missed ticks, late tracking, save/load, and orbit replacement and clearing.
- [x] (2026-12-17) First combined validation of milestones 1–3: `./gradlew build :mod:runGameTestServer :mod:runServer -PsmokeStop` passed (482 core unit tests, 115 mod unit tests, 45 GameTests, clean smoke stop). A prior milestone invocation overlapped the start of the combined run, which removed its GameTest world/log after 40 test assertions passed. The combined run completed without that interference.
- [x] (2026-12-17) Follow-up review: handle CORE-06 rejecting a finite legacy anchor, add a focused regression, and sample pilot status together with the HUD's fuel and orbit.
- [x] (2026-12-17) Final V0 validation: ran `./gradlew build`, `./gradlew :mod:runGameTestServer`, and `./gradlew :mod:runServer -PsmokeStop` serially; all passed. Submit as `CTRL-01: candidate C1`. Interactive one- and two-client requester checks remain pending.

## Surprises & Discoveries

- `ClockTicks.afterTick` advances the universe clock after entities finish ticking, and only on normal ticks. `CraftEntity.tick` already reads that clock; counting entity calls or using wall time for propulsion would give a different answer during freeze, lag or a gap in ticking.
- `OrbitCommands.info`, `CraftEntity.flightRegion`, `SkyState` and `NavigationPanel` all already read a `CoastingOrbit`, the core-backed state from a known position and velocity at a known time. `NavigationHud.update` currently passes `Optional.empty()` explicitly for fuel. No second client-side flight model is needed.
- `FlightResult.Success.thrusting()` is false at the end of a closed burn, because `Burn` covers `[start, end)`. This does not mean the step ran without thrust. Compute the displayed active status after a committed step from the successful applied burn, remaining fuel and eligible controls.
- Notes for the next implementer, from reading the code on 2026-12-17 (none tried in code yet). `CoastingOrbit` deliberately moves its anchor only by 30-day hops, so committing a powered endpoint most likely means replacing the `CoastingOrbit` instance rather than adding a mutator. The `ORBIT` entity data is encoded in two places in `CraftEntity` (`setOrbit` and `tickOrbit`), so both must include any nested flight readings; `orbitTag()` returns that synced tag, and `OrbitGameTests.anOrbitingCraftStaysPut` compares it for equality across spin and stop, while the save calls `OrbitTag.encode(orbit)` directly.
- The GameTest ticker does not run while the game is frozen. The flight freeze test follows `ClockGameTests.freezeStopsItAndStepAdvancesIt`, which drives from a `ServerTickEvent.Pre` listener in its own batch. Mock players from `TestSupport.join` have no custom payload channel, so the flight tests call the registered payload's `PilotInput.handle` entry point directly.
- Minecraft's `KeyboardHandler` queues mapping clicks for repeated key events as well as physical presses. Rebindable one-shot controls therefore match the original keyboard or mouse press events; held steering still uses the key mappings and a client-tick heartbeat.
- CORE-06 can reject a finite saved state at construction (for example, positive central gravity with zero position). Handle that rejection through the same engine cutoff as a `FlightResult.Failure`. On either failure the burn leaves the anchor and fuel untouched.

## Decision Log

- Decision: Use one CORE-06 burn per eligible tick, then store its endpoint as the new coast anchor (the state and time from which the core computes a coast). Rationale: controls can change every tick, burn history stays bounded, and an unloaded craft has a complete state from which to coast. CORE-06 R6 includes chained one-tick burns; the 50 ms re-anchoring is only for powered intervals. Preserve FLY-01's existing 30-day re-anchoring grid during any unpowered stretch. Date/Author: 2026-12-17 / planner.
- Decision: Continue sending orbit anchors, add flight readings to the same synchronized tag, and keep only committed fuel and orbit in the save. Rationale: fuel and its orbit reach observers together; coasting estimates can be rendered smoothly between updates without authorizing a client to simulate thrust or resuming a latched engine after load. Date/Author: 2026-12-17 / planner.
- Decision: Use separate, rebindable pilot keys and fixed-rate rotation about a craft-relative axis plus a single main engine. Rationale: this keeps free-look and dismount working and gives enough control to demonstrate prograde and retrograde burns without a targeting system. The placeholder constants give 30 s at full throttle and a change large enough to see on the instruments after a short burn. Date/Author: 2026-12-17 / planner.
- Decision: Keep `PoweredStep` and fuel persistence independently testable, and wire the entity's powered tick alongside the pilot authority checks. Rationale: the craft has no default or debug ignition path. Date/Author: 2026-12-17 / implementer.
- Decision: Send physical one-shot presses immediately and use a regular heartbeat for held axes. Rationale: this preserves press order and works with rebinding without treating operating-system repeats as throttle steps or toggles. Date/Author: 2026-12-17 / implementer.

## Outcomes & Retrospective

The pilot-to-orbit path and shared instruments are implemented. The final build passed with 482 core and 115 mod unit tests and no skipped tests. All 46 required GameTests passed, including seven CTRL-01 cases. The dedicated smoke server loaded `spacemod:space` and stopped cleanly. Headless tests exercise the production payload handler and late-tracking packet codec; the interactive key binding, HUD rendering and shared two-client view remain for the requester check below.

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

`mod/src/main/java/spacemod/client/craft/PilotKeys.java` is a client-only subscriber. It registers mappings with NeoForge's `RegisterKeyMappingsEvent`, reads held axes in `ClientTickEvent.Post`, and matches discrete actions on keyboard and mouse press events. The names and category are localized in `mod/src/main/resources/assets/spacemod/lang/en_us.json`. A seated pilot sends a neutral heartbeat with a screen open. Discrete presses are sent only in game, for the craft piloted at the time of the press. The server integrates at most once per advancing tick regardless of how many messages arrive.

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

C1 final transcript excerpts:

    BUILD SUCCESSFUL
    46 GAME TESTS COMPLETE
    All 46 required tests passed :)
    Space dimension spacemod:space loaded
    Stopping server
    BUILD SUCCESSFUL

## Validation and Acceptance

Use the existing headless tests and `SpaceTestLevel`/mock-player setup under `mod/src/main/java/spacemod/gametest/`. Add `FlightControlsGameTests` for the contract cases. Use the payload handler as the production input entry point; the key bindings still need interactive verification. Compare the committed position, velocity and mass to a direct core call with the same starting state and interval. Use an Earth circular orbit and a separate coasting reference to assert the sign of a tangential burn's change in orbital energy and the resulting apsis. Cover a nonzero angular velocity and its transformed thrust vector, scaled throttle, and cutoff after a tick starting with less fuel than a full tick needs. A low saved-fuel fixture can shorten exhaustion tests without adding a production refuel command. Compare both seats' transformed offsets using the existing seat-position conventions. Check repeated time under freeze, a gap, release, and pilot removal or handoff. Round-trip the published tag as in `OrbitGameTests`, including the burn endpoint and fuel together, and check saving and loading without clearing fuel or restarting the engine.

For the visual acceptance run `./gradlew :mod:runClient` with a creative world and cheats. Enter space and spawn the craft with `/spacemod craft spawn 0 64 20 180`; use `/spacemod craft orbit <id> earth circular 400`. At placement an equatorial Earth orbit moves along astronomical `+Y`, which is native `−z`. A yaw of 180° points the nose that way. Use `/spacemod craft seat @s <id> 0` if selecting the visible pilot seat by hand is inconvenient; on a two-client server use `/spacemod craft seat <passenger> <id> 1` for the other player. Raise throttle, fire briefly, cut, and compare the rise of apoapsis and fall in fuel against orbit `info` and the passenger's readings. Use a separate yaw-0 craft for the short opposing burn; it initially points native `+z`. Finish by exhausting the first tank and reopening the world to verify it remains empty. See the task spec for the complete sequence and player-visible expectations. Report interactive checks as pending if no game window or second client is available.

For the shared-view check, join the same local test server with `./gradlew :mod:runClient` (PlayerA) and `./gradlew :mod:runClient2` (PlayerB); `./gradlew :mod:runServer` starts the dedicated test server if needed. The two client tasks use separate run directories.

## Idempotence and Recovery

Builds and tests can be repeated in the worktree. Run GameTest invocations serially because each removes the previous test world and log. Use a fresh creative test world or a newly spawned craft for each manual burn; orbit placement deliberately does not refill fuel. Do not edit the world save for requester checks. The save extension requires no conversion pass: a missing fuel field means a full legacy tank, and every new save writes the committed quantity. After a missed tick issue fresh input; after unload or shutdown board again first. The stored coast remains the starting point. On a failed step inspect the logged core reason before attempting another burn; the failure itself must not spend fuel or replace the orbit.

## Artifacts and Notes

At full throttle, `20,000 N / 3,000 m/s` is about `6.667 kg/s`; 200 kg therefore lasts 30 s, and a normal full-throttle tick uses about one third of a kilogram before exhaustion. The HUD rounds to whole kilograms, so it need not visibly change every tick. Record actual test output at the milestone or candidate where it is produced.

## Interfaces and Dependencies

Use `FlightPath(double mu, Propulsion propulsion, FlightState anchor, List<Burn> burns)`, `FlightPath.at(long time)`, and `NativeAxes.toAstro(Vector3)` from the existing `core` module. Keep `CraftEntity.orbit()`, `astroState(long)`, `flightRegion(long)` and `OrbitTag.decode(CompoundTag)` intact for existing callers. `PilotInput.handle(ServerPlayer)` should expose the same decision to the network registration and GameTests, for example through a boolean accepted result as in `SeatRequest.handle`. A `CraftEntity.flightTelemetry()` read-only accessor can expose mass, throttle, latch, thrust and steering without requiring a renderer. The internal names and tag layout may change during implementation; the task spec controls the observable behavior. Use existing NeoForge events and entity synchronization, with no additional mod dependency.

Planning revision note: named the existing navigation integration fixture and second client task so the fuel-row and shared-view checks can be reproduced.

Implementation revision note: split the independently testable adapter and save checkpoint from wiring the powered tick to authorized controls.

Implementation revision note: recorded the control, telemetry and development-test checkpoints, including physical key presses and the handling of a refused legacy anchor.
