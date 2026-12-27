# CORE-02: Coordinate, time and identity conventions

> **Superseded in part by [CORE-14](../tasks/CORE-14-long-duration-coasting.md), in force once that node is `done`:** §3, "Coasting states"; §3, "What CORE-01's range means over time", first and second bullets, for coasting craft.

> **Superseded in part by [REGION-03](../tasks/REGION-03-local-regions.md), in force once that node is `done`:** §8, "Regions have an identity only if H7 holds"; §9, hypotheses H1 to H7, each confirmed or replaced in REGION-03's decision record.

> **Superseded in part by [CORE-11](../tasks/CORE-11-exact-time-propagation.md), in force once that node is `done`:** §2, the bullet on a duration for CORE-01.

Roadmap node CORE-02 (status in [the roadmap](../roadmap.md)); requirements in [its task spec](../tasks/CORE-02-coordinate-time-identity.md).

## Context

Later nodes pass positions, velocities, times and object references between the orbit code, the renderer, local regions and the saved world. This record fixes what those values mean. It builds on [CORE-01's contract](../tasks/001-orbital-simulator.md) (two-body motion about one fixed body, SI units, accuracy up to 30 days), [DR-001](DR-001-revised-product-direction.md) and [architecture.md](../architecture.md), and changes none of CORE-01's requirements.

Every convention is a **Decision**, binding on later nodes, or rests on a **hypothesis** (H1–H8, §9) that a prototype may overturn. Sections are decisions except where an H number appears. Minecraft class names refer to 1.21.1 with NeoForge 21.1.268.

## 1. Units

SI in `core` and in saved data: metres, m/s, seconds, kilograms, newtons, radians, rad/s, and m³/s² for the gravitational parameter μ. Attitude is a dimensionless unit quaternion and an axis is a unit vector. Universe time (§2) is integer microseconds. Engine exhaust velocity is in m/s; a specific impulse quoted in seconds is multiplied by 9.80665 m/s².

At the Minecraft boundary:

- 1 block = 1 m.
- A velocity in blocks per tick × 20 = m/s, and m/s ÷ 20 = blocks per tick. This is per universe time, whatever the wall-clock tick rate.
- Yaw and pitch are degrees; convert to radians. The view direction in native axes is `(−sin yaw · cos pitch, −sin pitch, cos yaw · cos pitch)` (`Entity.calculateViewVector`).
- The vanilla entity-velocity packet clamps each component to ±3.9 blocks per tick, 78 m/s (`ClientboundSetEntityMotionPacket`). Faster native motion needs positions or another message.

## 2. Time and the authoritative clock

**Universe time** `t` is a signed 64-bit count of microseconds since the universe was first created in that world save (`t = 0`). It is a uniform timescale with no calendar and no leap seconds. Real ephemeris data (DATA-01) would be tied to it by a constant offset.

- A duration for CORE-01 is `(t1 − t0) / 1e6` as a `double`: subtract the integers first.
- A time computed in seconds after `t0` becomes the instant `t0 + Math.round(1e6 · s)`.
- One executed game tick at normal rate is exactly 50,000 µs.

**One clock** exists per world save, not per dimension. The server owns it and saves it with the world. It advances once in each server tick in which game elements run (`server.tickRateManager().runsNormally()` is true), by 50,000 µs, or by the step TIME-02 defines while warping.

| Situation | Clock | Why |
| --- | --- | --- |
| Paused single-player game | stops | No server tick runs (`IntegratedServer.tickServer` calls `tickPaused()` instead). |
| `/tick freeze` | stops | Ticks and tick events still happen (`MinecraftServer.tickServer`), but `runsNormally()` is false. |
| `/tick step` | advances per stepped tick | `runsNormally()` is true for those ticks. |
| `/tick rate`, `/tick sprint`, lag | keeps pace with the game | Only its speed against wall time changes. |
| Server stopped | stops | |
| Dedicated server, nobody online | advances | Ticks continue; 1.21.1's `net.minecraft.server` sources have no pause-when-empty setting. |
| `/time`, sleeping, `doDaylightCycle` | unaffected | They change only day time (`TimeCommand`, `ServerLevel.tick`, `ServerLevel.tickTime`). |

The clock is its own counter, not derived from Minecraft's game time or day time, so warp can advance it without accelerating Minecraft (DR-001 decision 10). It never decreases while a world is running. If a crash restores an older save, the clock goes back with the world; PERSIST-01 must therefore save the clock and the astronomical records as one consistent set.

**Reading it.** `t` changes at one point in a tick, outside level and entity ticking, so every reader in a tick sees the same value. PLAT-03 chooses the hook, noting that `runsNormally()` is refreshed by `tickRateManager.tick()`, which runs *after* `ServerTickEvent.Pre`. Any comparison between objects uses states evaluated at the same `t`: at 7.7 km/s, one tick of mismatch is 385 m. Clients are sent the time and rate and may interpolate for display only.

While frozen, Minecraft still ticks players and entities carrying players (`TickRateManager.isEntityFrozen`). So anything positioned from astronomical state is computed from `t`, never integrated tick by tick.

## 3. Astronomical frames

**Axes.** All astronomical frames share right-handed axes with the orientation usually called ecliptic J2000: +Z is ecliptic north (normal to Earth's orbital plane), +X points to the J2000 vernal equinox, and +Y = Z × X.

**Origins.** Each body has a body-centred inertial frame with those axes and its origin at the body's centre. The root is the Sun. A body's motion is given relative to its parent (Moon to Earth, Earth to Sun). These frames are treated as inertial for two-body motion, ignoring third bodies, as CORE-01 assumes.

**Conversion** at one instant `t`, with `(r_b, v_b)` the body's state in its parent's frame:

    body frame → parent frame:   r_parent = r + r_b      v_parent = v + v_b
    parent frame → body frame:   r = r_parent − r_b      v = v_parent − v_b

Between two bodies, go through their nearest common ancestor. A **stored state** is (central body, position, velocity, epoch `t`). Two objects about the same body are compared by subtracting in that frame, without first converting both to the Sun's frame (which would lose precision).

**Coasting states.** A coasting object is stored as an anchor state. Its state at `t` is computed from the anchor in one CORE-01 call, never by stepping tick by tick, and is not written back as the new anchor each tick. A new anchor is taken when the trajectory changes (a burn, a change of central body) and before `|t − epoch|` exceeds 30 days.

**What CORE-01's range means over time:**

- Accuracy is promised only for `|Δt|` ≤ 30 days (2,592,000 s), and only for μ, distance and eccentricity inside its supported range. Outside, a result may still succeed, with `accuracyGuaranteed` false.
- Re-anchoring chains calls. Each is within tolerance for its own inputs, but CORE-01 promises nothing about the error accumulated over months of anchors. A node that needs long-term accuracy states and tests its own tolerance.
- Planets on rails run for years, so BODY-01 must say how its motion stays accurate or what tolerance it claims beyond 30 days.
- CORE-01 can return a failure instead of a state (for example `UNSUPPORTED_RADIAL` for an object at rest relative to the body). Consumers must handle it.

## 4. Body-fixed frames

Origin at the body's centre, rotating with the body, right-handed. The body catalog supplies a unit spin axis `k`, a constant rate `ω` (rad/s, positive by the right-hand rule about `k`), a unit reference direction `i0` perpendicular to `k`, and the angle `θ0` at `t = 0`. There is no precession. With `τ = t / 1e6` seconds and `θ = θ0 + ω τ`, the axes in astronomical components are:

    i = cos θ · i0 + sin θ · (k × i0)        j = k × i        k

For a body-centred inertial state `(r, v)`:

    r_fixed = (i·r, j·r, k·r)
    w       = v − ω (k × r)
    v_fixed = (i·w, j·w, k·w)

Inverse, with `r_fixed = (x, y, z)` and `v_fixed = (a, b, c)`:

    r = x i + y j + z k
    v = a i + b j + c k + ω (k × r)

No latitude or longitude is defined; surfaces are not mapped onto this frame (DR-001 decision 12).

## 5. Native Minecraft frame

A dimension plus `(x, y, z)` in blocks: origin at the dimension's `(0, 0, 0)`, +x east, +y up, +z south, right-handed. Coordinates keep their ordinary meaning and are **not** astronomical coordinates. A dimension is wide and not tall: about ±30,000,000 horizontally (`Level.MAX_LEVEL_SIZE`; the world border stops at 29,999,984) but only y −2032 to 2031 (`DimensionType.MIN_Y`, `MAX_Y`).

In the space dimension, astronomical directions map to native directions by one fixed rotation `M` (determinant +1, nothing mirrored):

    M (X, Y, Z) = (X, Z, −Y)          native x = X, y = Z, z = −Y
    Mᵀ (x, y, z) = (x, −z, y)

Ecliptic north is "up". The sky renderer (REND-04) uses `M`. That `M` stays constant inside a moving region is H1. Positions convert to astronomical values only through a local region (§6). How surface dimensions relate to astronomical space is WORLD-01's.

## 6. Local-region frame

A local region is a patch of the space dimension standing for the surroundings of a point moving through astronomical space. **Description (rests on H2 and H5):** a region is described by a native anchor point `A`, which is the frame's native origin, and an origin state `O(t)` = (central body, position `r_O`, velocity `v_O = dr_O/dt`), the astronomical point `A` stands for. The frame's axes are the native axes.

**Mapping (rests on H1: the axes do not rotate).** For an object at `(r, v)` about the same central body as `O` (convert first if not), at the same `t`:

    native position   n = A + M (r − r_O)
    native velocity   u = M (v − v_O)          blocks per second; u / 20 per tick
    and back          r = r_O + Mᵀ (n − A)
                      v = v_O + Mᵀ u

**Decisions about authority:**

- For craft in flight the astronomical state is the truth and the native position is derived from it.
- Conversion back to astronomical values happens only on the server, from server-owned native positions. Persisted state is never taken from client or rendering coordinates. Vanilla lets the controlling passenger's client set a vehicle's position (`ServerGamePacketListenerImpl.handleMoveVehicle`), so a craft entity must not be client-controlled.
- Changing a region's origin, or moving an object to another region, changes native coordinates and never changes any object's astronomical state. Prototypes must honour this.

## 7. Ship-local frame and attitude

Blocks of an assembled craft have integer coordinates `(i, j, k)` relative to an anchor block; block `(i, j, k)` spans `i` to `i+1` and so on, and its centre adds 0.5. The origin is the anchor block's minimum corner, and the axes are the native axes at the moment of assembly (right-handed). ASSY-02 chooses the anchor block, which is fixed while the craft stays assembled.

The craft's astronomical state `(r_c, v_c)` belongs to a **reference point** `p_ref` in this frame, set to the centre of mass at assembly and not moved as fuel burns. If an operation changes `p_ref`, the new state is computed with the point formulas below, so that no block moves.

**Attitude** is a unit quaternion `q` (Hamilton convention) rotating ship-local vectors into astronomical axes: `q(a)` means `q a q*`. Stored components are named `w, x, y, z`; JOML's `Quaterniond(x, y, z, w)` follows the same convention (checked by running JOML 1.10.5). Angular velocity `Ω` is in rad/s in astronomical axes. While it is constant, `q(t) = d q(t0)`, where `d` turns by `|Ω| (t − t0) / 1e6` radians about `Ω / |Ω|` (and `d = 1` if `Ω = 0`).

A point at ship-local position `p`, moving at `ṗ` relative to the craft:

    r = r_c + q(p − p_ref)
    v = v_c + Ω × q(p − p_ref) + q(ṗ)
    and back   p = p_ref + q⁻¹(r − r_c)
               ṗ = q⁻¹(v − v_c − Ω × (r − r_c))

To reach native coordinates, compose with §6 (rests on H1); the craft's orientation there is `M` after `q`. A craft assembled in the space dimension therefore starts with the rotation `Mᵀ`, which is `(w, x, y, z) = (√½, √½, 0, 0)`, not the identity (rests on H1). WORLD-01 sets the initial attitude of a craft assembled on a surface.

## 8. Identity

**Craft, satellites and stations** have a random version 4 UUID (`java.util.UUID.randomUUID`), written as 36 lower-case characters in text.

- The server assigns it when the object's record is created.
- It survives unloading, restarts, owner disconnection, region transfers and changes between flight and deployed forms. Docked craft each keep their own.
- It is never reused; a destroyed object's ID is retired.
- It is never derived from a Minecraft entity, block position, name or region. An entity or block structure *carries* the ID as a representation of the record, and at most one interactive representation exists at a time.
- Whether reassembling or splitting a structure yields the same object is decided by the node that defines the operation, but an ID is never given to a different object.

**Players** are identified by their Minecraft account UUID. An offline-mode server derives it from the player name (`UUIDUtil.createOfflinePlayerUUID`), so there a renamed player is a new player.

**Bodies** have namespaced names: `spacemod:sun`, `spacemod:earth`, `spacemod:moon`, using Minecraft's resource-location characters (`ResourceLocation`); `core` holds them as strings. `spacemod` is a temporary mod ID, and no save compatibility is promised across a rename.

**Regions** have an identity only if H7 holds.

## 9. Hypotheses

| | Hypothesis | Tested by | Refuted if |
| --- | --- | --- | --- |
| H1 | Region axes do not rotate: §6 holds, there are no Coriolis terms, the stars stand still and the planet moves past the windows. | REGION-01 | Players cannot fly or meet comfortably this way. |
| H2 | `O(t)` is a coasting reference trajectory computed by the core, anchored like any coasting state and not tied to one craft. | REGION-01 | Craft drift out of usable space too fast, or following one occupant's state proves simpler and as accurate. |
| H3 | The origin can be replaced ("recentred") unnoticed, by shifting every native position by `−M Δr_O` and velocity by `−M Δv_O` in one tick (`Δ` = new minus old at the same `t`). | REGION-01 | Visible jumps, lost riders or disconnects. |
| H4 | Positions set by the server once per tick, with client interpolation, look smooth at the relative speeds a region allows. | REGION-01 | Visible jitter. |
| H5 | One shared dimension can host many moving-origin regions of ordinary chunks, at anchors far apart horizontally, and at most 4064 blocks of height is enough for a region much wider than tall. | REGION-01 | Craft in a region cannot interact normally, relative motion along ecliptic north leaves it in ordinary play, or regions interfere. |
| H6 | Moving a craft and its occupants between regions, including across a restart, preserves identity and astronomical state exactly. | REGION-02 | Any duplicate, loss or jump. |
| H7 | A region has a UUID of its own that is never reused, although its anchor slot may be. | REGION-02 | Regions turn out not to need identity across restarts. |
| H8 | An anchored region's `O(t)` is the station's own state and its blocks never move, so (under H1) its attitude is fixed relative to the stars. | DEPLOY-01 | Visitors cannot be shown correctly without moving the blocks, or a station must be able to rotate. |

## Worked examples

Each follows from the numbers here.

**Region** (Earth-centred). `r_O = (7000000, 0, 0)`, `v_O = (0, 7546.053290107542, 0)`, `A = (10000, 128, 0)`, a craft at `r_c = (7000100, 50, 20)` with `v_c = (0, 7548.053290107542, −1)`. Then `n = (10100, 148, −50)` and `u = (0, −1, −2)` blocks/s, which is `(0, −0.05, −0.1)` per tick. Recentring with `Δr_O = (0, 100, 0)`, `Δv_O = 0` shifts `n` by `(0, 0, +100)`.

**Ship-local**, on that craft, with `q = (√½, √½, 0, 0)`, `p_ref = (0.5, 0.5, 0.5)`, `p = (0.5, 0.5, 2.5)`, `ṗ = 0`, `Ω = (0, 0, 0.1)`: `q(p − p_ref) = (0, −2, 0)`, so `r = (7000100, 48, 20)` and `v = (0.2, 7548.053290107542, −1)`. In the region, `n = (10100, 148, −48)` and `u = (0.2, −1, −2)`: ship-local +z is native +z.

**Body-fixed**, with example values that are not catalog constants: `k = (0, 0, 1)`, `i0 = (1, 0, 0)`, `ω = 7.2921150e-5`, `θ0 = π/2`, `t = 0`. For `r = (7000000, 0, 0)`, `v = (0, 7546.053290107542, 0)`: `r_fixed = (0, −7000000, 0)` and `v_fixed = (7035.605240107542, 0, 0)`, to rounding.

**Time**: the first executed tick gives `t = 50000`; 30 days is `t = 2592000000000`.

## Rejected alternatives

- **Time as `double` seconds** drifts as 0.05 is added repeatedly; **whole ticks** cannot express an event between ticks; **64-bit nanoseconds** end after about 292 years. Microseconds cover about 292,000 years and place an event to 3 cm at 30 km/s.
- **A wall clock** would let orbits run ahead of lagging blocks and players, and jump after stalls.
- **Earth-equatorial axes** only simplify Earth's rotation; ecliptic axes keep planetary motion near a region's horizontal plane, where Minecraft has room.
- **One Sun-centred origin for stored states** gives CORE-01 the wrong input, loses precision, and ties states to one star system.
- **A reference point following the current centre of mass** would shift every block's position as tanks drain.
- **Sequential IDs** need a central counter; **entity UUIDs** tie identity to a representation that comes and goes.
- **Region axes rotating with the orbit** would add Coriolis and centrifugal effects to every local interaction. This is H1's alternative if H1 fails.

## Consequences and open questions

CORE-03 implements §3, §4, §6 and §7 and the time conversions of §2. CORE-04 and CORE-07 work in integer instants and anchored body-centred states, and refer to objects by §8. CORE-06 integrates the state of `p_ref` in the central body's frame, with a craft-fixed thrust direction `d` pointing along `q(d)`. BODY-01 supplies §3 body states, including each body's state at `t = 0`, and §4 constants. REND-04 draws a body in direction `M (r_body − r_viewer)`, both in a common frame at one `t`. REND-05 places a distant craft the same way, turns it by `M` after `q`, and tags the proxy with the object's ID. REGION-01 tests H1–H5.

Left open, with the owning node:

- **Deployment attitude.** Deployed blocks align with the native grid, so without a per-region rotation a station's attitude can only be `Mᵀ`, or `Mᵀ` turned by quarter-turns about native up if the blocks are rotated when placed. Whether deployment requires that attitude, snaps to it, or gives the anchored region its own constant rotation: DEPLOY-01.
- **Long-duration body motion:** BODY-01.
- **Warp steps, and warp while frozen:** TIME-02.
- **Predictability rules and event-time tolerance:** CORE-04.
- **Which ship-local direction is "forward" and where engines point:** CTRL-01 for the placeholder craft, then CRAFT-03 and CRAFT-04.
- **Where a viewer is astronomically when not aboard a craft in a region:** FLY-01 (REND-04 uses fixed positions until then).
- **Surfaces, their attitude at assembly and the transition to space:** WORLD-01.
