# CTRL-01: Basic flight controls

> **Superseded in part by [UI-06](UI-06-navigation-screen.md), in force once that node is `done`:** R4, second paragraph, first two sentences, in the panel's compact and minimised sizes.

> **Superseded in part by [REGION-04](REGION-04-local-region-manager.md), in force once that node is `done`:** Attitude, "The Minecraft centre stays fixed", and the game test of it, as far as a craft's motion in its region goes; turning alone still does not move the centre.

Roadmap node: **CTRL-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

## Contract documents

- `docs/tasks/CORE-06-initial-powered-flight.md`: R1–R4 define the powered-flight API and model used here.
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §2, §5, §6 and §7 define universe time and the coordinate and attitude conventions used here.

## Objective

A player in the pilot seat of the orbiting placeholder spacecraft can point it, set throttle and fire the main engine. A burn along the direction of travel raises the far side of the orbit; a burn against it lowers the far side. The pilot and passengers stay aboard and see the craft's changing view of Earth and navigation readings. When the tank runs dry, the craft keeps coasting on the orbit the last burn left it on.

## Requirements

### R1. Pilot controls and authority

Controls work in `spacemod:space` on the loaded, orbiting placeholder craft. Only a living, non-spectator player actually riding the craft and assigned to seat 0 (the pilot seat) can control it. Passengers, nearby players, and players riding another craft cannot steer, change throttle or fire its engine. The server checks this when accepting input and again before applying it. The client sends control intent; it does not supply a pose, orbital state, time, thrust or fuel.

Use these rebindable controls in the Minecraft Controls menu under Space Mod:

| Default | Action |
| --- | --- |
| Numpad 8 / 2 | Hold to pitch nose up / down |
| Numpad 4 / 6 | Hold to yaw nose left / right |
| Numpad 7 / 9 | Hold to roll left side down / right side down |
| `=` / `-` | Increase / decrease throttle by 25 percentage points per press, clamped to 0–100% |
| `I` | Toggle the main engine once per press |

The controls do not replace the existing seat, camera, free-look or dismount controls. They do not act through chat or another screen; opening a screen releases steering, and the latched engine may continue while the pilot remains aboard and the connection is healthy. If valid control messages stop arriving for 0.5 s of advancing universe time, steering goes neutral and the engine switches off; a new press is required to turn it on again. Normal freeze pauses the simulation and this timeout. Engine off and zero throttle are distinct: switching off keeps the throttle setting; an engine enabled at zero throttle remains idle. An empty tank cannot be ignited.

Leaving the pilot seat, swapping pilots, clearing or replacing the orbit, or loading the craft from a save resets the engine to off, throttle to zero and pilot steering to neutral without refilling. Disconnect, death and changing dimension also revoke control. The next pilot starts with neutral controls; an empty pilot seat never keeps firing the engine. Losing or transferring control does not reseat passengers or move the craft's native centre.

### R2. Attitude and thrust direction

Attitude is the craft's orientation. Steering directly commands a rotation relative to the craft, with no torque, inertia or steering fuel use. The craft turns at 45° per universe second for one axis, and at the same total rate around the combined axis when multiple axes are commanded. Opposite inputs on one axis cancel. Releasing steering stops the commanded turn, and looking around does not steer. The Minecraft centre stays fixed; craft rendering, cameras and rider positions use the same server-owned orientation through the existing pose and seat system.

Thrust accelerates the craft nose-first (craft-local `+z`). Convert the nose direction and angular velocity from native Minecraft axes to astronomical axes with `Mᵀ(x,y,z) = (x,−z,y)`. Turning during a burn turns the direction of thrust over the same step. Existing operator `spin` and `stop` still control debug motion; a nonzero pilot turn replaces and cancels a debug spin. With no pilot turn, any running debug spin still turns the hull and therefore the thrust direction. No change to the region's axes or native translational motion is implied by steering or burning.

### R3. Propulsion, time and persistence

The placeholder has a dry mass of **1,000 kg**, a full tank of **200 kg**, one engine rated at **20,000 N** maximum thrust, and an effective exhaust velocity of **3,000 m/s**. It starts full when spawned or when loading an older save that has no fuel field. A valid saved quantity of zero is an empty tank. Only thrust consumes fuel; there is no refuelling in this node.

On each eligible advancing craft tick, the server integrates the interval since the immediately preceding normal craft tick (50,000 µs of universe time) with CORE-06 using the central body's catalog gravity. It commits position, velocity and remaining fuel from the same successful end state. The throttle scales thrust and propellant flow. CORE-06 cuts the thrust at exhaustion even inside an interval; the tank reaches zero, the engine switches off and the craft coasts without a velocity jump. At full throttle a full tank provides about 30 s of burn time. With the engine off, at zero throttle, or without fuel, use FLY-01 coasting. The start and end of each burn are continuous in position and velocity; the thrust is never applied as an instantaneous velocity kick.

There is no extra powered step while frozen and no retroactive burn across a missing craft tick or a clock discontinuity. Across such a gap the orbit coasts, propulsion and steering reset, and flight can resume with fresh input. If CORE-06 cannot produce a step, keep the last good orbit and fuel, shut off the engine, and report a diagnostic on the server. Apply debug placement validation only to operator placement; burns can change the orbit beyond those placement constraints. Surfaces and the atmosphere do not stop burns or trigger collisions here.

Save the fuel along with the last committed orbit and normal craft data. After unload or clean restart, keep the same craft ID, saved attitude and fuel, with the usual coast to the current universe time. Never continue a burn from the save. Replacing or clearing an orbit with the existing operator commands does not refill the tank; neither does dismounting or changing pilots.

### R4. Shared readings

The sky, navigation panel, flight region and `/spacemod craft orbit <id> info` all read the craft's committed orbit. Clients receive the same timestamped state and fuel; they may display a coast from the latest received orbit anchor between updates, with no client-side thrust integration. Estimates during a burn can lag the server with packet delivery, but produce the authoritative state at the received anchor time. The pilot and passengers use the same state, regardless of which way they look or which camera they use. Late trackers receive the current state without waiting for the next burn.

The UI-02 fuel row shows remaining mass, capacity and percentage with its existing whole-number formatter, e.g. `200 / 200 kg (100%)` when full and `0 / 200 kg (0%)` when empty. The seated pilot also sees the current throttle and whether the engine is off, enabled but idle, firing or out of fuel. Publish server-observed throttle, engine-enabled status, actual thrusting status and applied pilot steering for later rendering, through synchronized craft data accessible without client rendering classes. An empty tank or engine off never reports active thrust. These readings are independent of the player's camera.

## Acceptance criteria

V0: development tests, the candidate evidence and requester review. Run `./gradlew build`, `./gradlew :mod:runGameTestServer` and `./gradlew :mod:runServer -PsmokeStop`; all must pass.

- Game tests send pilot and passenger input through the same validation as the network handler; they cover a nearby or wrong-craft sender, pilot seat transfer or exit, and loss of input. Check that a turn moves the craft pose and both riders' seat positions correctly without changing their assignments or the craft's native centre.
- In an Earth orbit, exercise positive and negative thrust along the starting velocity, throttle scaling, a steering burn, engine cut, and fuel exhaustion within a tick. Compare the game state and fuel to CORE-06 over the same interval, and assert the expected sign of the orbit change relative to a coasting control. After cut or exhaustion, compare later state to a coast from the last powered state. Cover no powered progress during freeze or across a missed tick.
- Exercise sync (including state received by a late tracker, and fuel and engine status before and after cutoff) and save/load (including zero fuel and legacy missing fuel). Verify that orbit replacement and clearing do not restore fuel or restart propulsion. Keep the existing FLY-01 and VEH-02 regression coverage and the UI-02 formatter's no-model case.

Requester check in a creative world with cheats (`./gradlew :mod:runClient`), repeated with a second client riding as passenger for the shared-view check (`./gradlew :mod:runClient2` on the same local test server):

1. Run `/spacemod space enter @s` and `/spacemod craft spawn 0 64 20 180`, then `/spacemod craft orbit <id> earth circular 400`. Board seat 0; have the second player board a passenger seat. The default automatic sky shows Earth, the panel shows a full tank and the pilot sees throttle 0% and the engine off.
2. Promptly after placement, press `=` four times, then `I`. After a few seconds cut the engine with `I`. About a 400 km circular orbit becomes an orbit with higher apoapsis; compare the panel with `/spacemod craft orbit <id> info`. Fuel stops dropping. Have the passenger try the same keys: neither throttle nor attitude responds to the passenger.
3. Hold a turn key, then release it. The cabin turns with both riders still in their seats, then stops turning. Both players see Earth's motion from the same orbit, taking account of their different seats and look directions. To check lowering the orbit from a known heading, use a fresh craft with yaw `0` in a freshly placed Earth circular orbit and burn briefly (about two seconds at full throttle): periapsis drops.
4. Return to the first craft and burn until the fuel row reads `0 / 200 kg (0%)`. The engine stops producing thrust; pressing `I` cannot light it. Get up, save and reopen the world, and board the same craft. The tank is still empty and the craft continues coasting. Keep the two craft far enough apart in Minecraft to distinguish them.

## Out of scope

Automatic alignment to the orbit, manoeuvre planning, rigid-body dynamics, impacts, drag, multiple engines, block-derived mass, refuelling, time warp, and exhaust or thruster rendering. PERSIST-01 owns entity-independent persistence and crash recovery; CTRL-01 extends the current craft save only.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-16 | First version. | Define the playable pilot loop and its V0 evidence. |
