# REND-07: Engine exhaust and directional thruster effects

Roadmap node: **REND-07** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

## Contract documents

- `docs/tasks/CTRL-01-basic-flight-controls.md`: R2–R4 define the craft orientation, synchronized flight readings and the powered/thrusting state used here.
- `docs/tasks/VEH-02-placeholder-spacecraft.md`: R1 and R4 define the placeholder craft and craft-local axes used for effect placement and client views.
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §3 and §5 define craft-local, native and astronomical vector conventions. Only the axis and frame conventions bear on this node.

## Objective

Give the placeholder spacecraft visible, synchronized propulsion effects. Its main engine produces a visible exhaust plume behind the craft only while the server reports that it is actually thrusting. Small directional effects respond to the same server-owned steering command that turns the craft. A pilot and passenger see the same effects as an outside observer, and a dedicated server never needs to load the rendering implementation.

## Terms

- **Main exhaust:** a client-rendered effect emitted from the rear of the placeholder craft while `FlightTelemetry.thrusting` is true.
- **Directional thruster effects:** short-lived or continuous client-rendered effects associated with the six directional attitude commands (pitch up/down, yaw left/right, roll left/right). They describe the direction of commanded rotation, not a separate authority or physics force.
- **Applied steering:** the synchronized `FlightTelemetry.appliedSteering` craft-local angular velocity already published by CTRL-01.
- **Rear direction:** the craft-local `−z` direction, opposite the nose direction `+z`.

## Requirements

### R1. Scope and non-interference

The rendering node applies only to the placeholder craft, in all levels in which its client entity exists. It must not change orbit integration, fuel, persistence, collision, seat occupancy, network authority or any public physics API.

Rendering reads only synchronized craft state and Minecraft client interpolation. It must not infer thrust from a key, orbital change, fuel value, camera, player seat or local player identity. It must not add, consume or regenerate fuel and must not send a control payload.

### R2. Main-engine exhaust state

While and only while the synchronized `FlightTelemetry.thrusting()` is true, draw main-engine exhaust.

- Exhaust is off when `engineEnabled` is false.
- Exhaust is off at zero throttle.
- Exhaust is off when synchronized fuel is zero.
- Exhaust is off if a late or newly joining client has no usable synchronized `FlightTelemetry` yet.
- Exhaust stops at engine cut, powered-step refusal, timeout, loss of pilot, orbit replacement or clearing, and fuel exhaustion.
- Exhaust appears as a plume behind the craft, following the craft's synchronized and partially interpolated pose. It follows the craft in yaw, pitch and roll rather than remaining on a fixed screen or world axis.

The synchronized state controls visibility. A transient network or frame delay may leave an effect visually decaying for at most a normal one-frame fade or particle lifetime; it must not be started solely by a stale/unknown state. Once a packet says thrusting is false, a live effect must stop or fade; it must not continue indefinitely.

### R3. Rear emission point and direction

The aft attachment frame is craft-local. It is based on the placeholder model's rear hull and centre line, not on a hard-coded distant world location.

For the specification default, the exhaust origin is:

- `x = CraftDesign.CENTRE.x()`;
- `y = 2.5 blocks`;
- `z = -0.5 blocks` relative to the craft design's low corner.

The baseline exhaust direction is craft-local `−z`. The effect shall use the synchronized craft pose to transform the origin and direction into rendered world coordinates, and shall follow entity interpolation. The origin and direction may be implemented as particles or a mesh attachment, but the implementation must have a single testable mapping function for the native pose and may not bake rotation in a client-only assumption.

The nose remains local `+z`. A yaw, pitch or roll of the craft changes the rendered plume origin and direction by the same pose used to draw the hull and rider seats.

### R4. Directional thruster effects

Directional effects follow the sign and axis of the synchronized `appliedSteering`.

- A nonzero pitch component emits/effects from the nose and tail in opposite directions according to the sign.
- A nonzero yaw component emits/effects from the left and right sides in opposite directions according to the sign.
- A nonzero roll component emits/effects from the roll side(s) opposite the sign as appropriate to the craft geometry.

The implementer must publish a small, Minecraft-independent mapping from the six steering directions to effect emitters. The mapping may be by emitter name and craft-local origin/direction. It must not introduce a second steering authority or convert only `thrusting` to an effect category.

Directional effects are shown only while `appliedSteering` is nonzero, and stop or fade on neutral steering. If the steering value arrives stale or delayed, the effect follows the synchronized state rather than mouse or keyboard intent. Opposite commands on one axis cancel to a zero steering vector as CTRL-01 requires. The pilot and onlookers see the same mapping, timing and pose up to ordinary packet/interpolation delay.

### R5. Appearance

At least one main-engine exhaust effect and one visible directional thruster effect for each steering axis shall be implemented. The visual language may use particles or a small emissive renderer, but must remain recognisable and restrained.

- Main exhaust shall differ clearly in color or shape from directional effects.
- Exhaust and thruster effects shall remain within the player's normal Minecraft view and shall not replace the craft mesh or simulate a second hull.
- The effect shall not depend on a shader mod, texture pack or mandatory third-party mod.

The exact particle count, lifetime and texture are internal decisions, but the implementation shall avoid clearly excessive allocation or a per-frame rebuild of the craft mesh.

### R6. Shared view and synchronization

Every player sees effects from the same synchronized `FlightTelemetry` and craft pose. The pilot's view and camera look-around do not change the effect's local-to-world mapping. A passenger and outside observer see the same active/idle state and emitter directions. The state used for effects is not derived from a player's camera or hidden in local-only key state.

A late tracker receives the current state and can begin a visible effect immediately if the current telemetry says thrusting or steering is active. The effect is not delayed until a burn begins or a second synchronization update is synthesized.

### R7. Dedicated server boundary

The dedicated server shall start and run with no client rendering class loaded. Server code shall not require Minecraft client particle APIs, client render events or client-only classes.

The implementation shall add no server-side particle spawn or network payload whose purpose is rendering. It may use the existing synchronized entity data; if a small rendering-only hint is added, it shall be synchronized and remain class-independent on the server.

### R8. Development tests

Development tests shall verify state-to-effect mapping and pose transformation without opening a game window.

At minimum:

- Main exhaust is active exactly when `thrusting=true`; it is not active for `thrusting=false`, even if the craft is enabled or throttle is nonzero.
- Fuel zero, engine off, and zero throttle never independently imply an active main exhaust unless the combined authoritative state says `thrusting=true` (and a code test shall ensure the implementation derives main state solely from `FlightTelemetry.thrusting`).
- For each of the six pilot steering signs, the mapping returns the expected craft-local emitter origin and direction.
- Opposite inputs cancel to `Vec.ZERO`, represented with no directional emitters.
- At least two craft rotations and a translated native pose place main and directional emitters at the expected world-space origin/direction using one shared pose mapping.
- `FlightTelemetry` remains backward-compatible with old orbit-only synchronized tags and a cleared orbit remains effect-free.
- The existing CTRL-01, VEH-02 and FLY-01 regression coverage remains passing.

## Acceptance criteria

The level is V0: development tests and candidate evidence plus the requester review. Run:

- `./gradlew build`
- `./gradlew :mod:runGameTestServer`
- `./gradlew :mod:runServer -PsmokeStop`

All shall pass.

Requester visual check in `./gradlew :mod:runClient`, preferably repeated as a second client riding as passenger:

1. Spawn and orbit the placeholder craft. At the initial idle state, no main exhaust or directional effect is visible.
2. Set throttle above zero but leave the engine off: no exhaust appears.
3. Toggle the engine on while fuel remains: exhaust appears while actual thrust is firing and disappears when the engine is toggled off or fuel is exhausted.
4. While the engine is enabled, hold pitch/yaw/roll in turn and observe distinct directional thrusters; releasing the steering key makes them stop or fade while the craft stops turning.
5. Turn and burn together. The hull, main plume and directional effects rotate together and no fixed-screen/world-axis exhaust remains.
6. Repeat from a passenger seat and as an outside observer. The active state and emitter directions match ordinary network/interpolation delay.

## Out of scope

- Realistic fluid dynamics, exhaust temperature, exhaust length tied to orbital thrust, heat damage or thermal simulation.
- `SYS-03` heating and atmospheric entry effects; `REND-09` owns reentry visuals.
- New engine placement, new craft designs or block-derived engines. `REND-08` owns actual hull and engine polish.
- Rigid-body dynamics, thrust-vector control or a second propulsion model.
- Persistence of particle effects, client-only effect authority or server-side particle networking.
- Third-party visual mod compatibility.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-17 | First version. | Define REND-07's client-only effect contract and tighten the roadmap Done when criterion. |
