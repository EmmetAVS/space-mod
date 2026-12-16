# CORE-03: Frames and time library

Roadmap node: **CORE-03** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V1

Requirements in this document are binding. They tighten the roadmap's "Done when" for CORE-03 ("Transforms verified against independent values, including moving and rotating frames and round trips at astronomical distances") and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`: §1 (units), §2 (the two time conversions under "Universe time"), §3 (conversion between body-centred frames), §4 (body-fixed frames), §5 (the rotation `M`), §6 (local-region mapping) and §7 (ship-local frame and attitude). It defines what each transform means; this spec defines the API, the accuracy and the error behaviour. Its §8, and its rules about clock ownership, anchoring and authority, place no requirement on this node.

## Objective

Provide, in the headless `core` project, the one implementation of CORE-02's frame and time conversions, so that FLY-01, CORE-07, REGION-04 and later nodes convert positions, velocities, attitudes and instants by calling it instead of re-deriving the formulas. No Minecraft classes, no mod wiring, no gameplay.

## Terms

- **Exact value** of an operation: the result of the stated formula in real arithmetic, applied to the exact values of the `double` and `long` inputs. Rotations and spin axes are normalised in real arithmetic first (R3, R5).
- **Error** of a vector result: the Euclidean norm of (returned − exact value). **Error** of a rotation result: the angle in radians of the rotation taking the exact rotation to the returned one (`q` and `−q` are the same rotation).
- `ε = 2⁻⁵³` (half the spacing of doubles just above 1). `|x|` is the Euclidean norm of a vector and the absolute value of a number.
- **Floor:** `10⁻¹²`, in the unit of the result (m, blocks, m/s, blocks/s). It is added to every vector bound below, so that no bound requires resolving less than a picometre.

## Public API

Java 21, in `core`, no dependencies beyond the JDK and existing `core` classes. These existing types are used unchanged: `spacemod.orbit.Vector3` (`record Vector3(double x, double y, double z)`), `spacemod.orbit.StateVector` (`record StateVector(Vector3 position, Vector3 velocity)`) and `spacemod.bodies.BodyCatalog`.

The signatures below must exist and be public. Additional members and non-public types are the implementer's choice.

```java
package spacemod.time;

public final class UniverseTime {                                    // static methods only
    public static double secondsBetween(long from, long to);
    public static long plusSeconds(long instant, double seconds);
}
```

```java
package spacemod.frames;

// States, one type per frame. Position and velocity; units in R1.
public record AstroState(String body, long t, StateVector state)     // body-centred inertial, at universe time t
public record FixedState(Vector3 position, Vector3 velocity)         // body-fixed
public record NativeState(Vector3 position, Vector3 velocity)        // native axes of the space dimension
public record ShipState(Vector3 position, Vector3 velocity)          // ship-local

public record Rotation(double w, double x, double y, double z) {
    public static final Rotation IDENTITY;
    public Vector3 apply(Vector3 v);
    public Rotation inverse();
    public Rotation after(Rotation first);
    public Rotation advanced(Vector3 angularVelocity, long from, long to);
}

public final class NativeAxes {                                      // static methods only
    public static Vector3 toNative(Vector3 astro);
    public static Vector3 toAstro(Vector3 nativeVector);
    public static Rotation toNative(Rotation attitude);
    public static Rotation toAstro(Rotation orientation);
}

public interface BodyTree {
    String parentOf(String body);                    // null for a root
    StateVector stateInParent(String body, long t);  // called only for bodies that have a parent
    static BodyTree of(BodyCatalog catalog);
}

public final class BodyFrames {                                      // static methods only
    public static AstroState convert(BodyTree tree, AstroState state, String toBody);
}

public final class BodyFixedFrame {
    public BodyFixedFrame(String body, Vector3 spinAxis, Vector3 referenceDirection,
                          double angularRate, double angleAtZero);
    public FixedState toFixed(AstroState state);
    public AstroState toInertial(FixedState state, long t);
}

public record ShipFrame(AstroState craft, Rotation attitude,
                        Vector3 angularVelocity, Vector3 referencePoint) {
    public AstroState toAstro(ShipState point);
    public ShipState toShip(AstroState point);
    public ShipFrame withReferencePoint(Vector3 newReferencePoint);
}

public record RegionFrame(Vector3 anchor, AstroState origin) {
    public NativeState toNative(AstroState state);
    public AstroState toAstro(NativeState state);
    public NativeState toRegion(RegionFrame target, NativeState state);
    public NativeState toNative(ShipFrame ship, ShipState point);
    public ShipState toShip(ShipFrame ship, NativeState state);
}
```

## Requirements

### R1. Units and purity

Astronomical and body-fixed states are in m and m/s, ship-local states in m and m/s relative to the craft, native states in blocks and blocks per second (not per tick). Instants are universe time in integer microseconds, angular rates in rad/s, angles in radians.

Every type is immutable and safe to use from several threads. Every operation is a pure function of its arguments (and, for `BodyFrames.convert`, of what the tree returns): it modifies nothing and reads no clock, and the same call on the same build and runtime returns bit-identical results.

### R2. Time

- `secondsBetween(from, to)` returns exactly the double `Math.subtractExact(to, from) / 1e6`. A difference that overflows a `long` throws `ArithmeticException`.
- `plusSeconds(instant, seconds)` returns exactly `instant + Math.round(1e6 * seconds)` (CORE-02 §2, including `Math.round`'s treatment of halves). A non-finite `seconds` throws `IllegalArgumentException`. If `1e6 * seconds` is outside `[−2⁶³, 2⁶³)`, or the sum overflows a `long`, it throws `ArithmeticException`; it never saturates or wraps.
- Both accept negative instants.
- They are inverses over a game's lifetime: `plusSeconds(t0, secondsBetween(t0, t1)) == t1` whenever `|t1 − t0| ≤ 10¹⁵` µs (about 31 years).

Seconds since any epoch, and the instant a number of seconds after it, are these two calls with the epoch as `from` or `instant`. No calendar or J2000 offset is defined.

### R3. Rotations

- `Rotation(w, x, y, z)` accepts finite components whose Euclidean norm is within `10⁻⁶` of 1 and throws `IllegalArgumentException` otherwise. It denotes the rotation of the quaternion divided by its norm (Hamilton convention, CORE-02 §7); the stored components are that normalised quaternion, each within `10⁻¹⁵`. `IDENTITY` is `(1, 0, 0, 0)`.
- `apply(v)` is `q v q*`.
- `inverse()` is the opposite rotation. `a.after(b)` is the rotation that applies `b` first and then `a`.
- `advanced(Ω, from, to)` is `d` after this rotation, where `d` turns by `|Ω| (to − from) / 10⁶` radians about `Ω / |Ω|`, and `d` is the identity if `Ω = 0` (CORE-02 §7). `to < from` turns backwards. A difference that overflows a `long` throws `ArithmeticException`.

### R4. Native axes and body-centred frames

- `NativeAxes.toNative(Vector3)` is `M` and `NativeAxes.toAstro(Vector3)` is `Mᵀ` of CORE-02 §5. Both are exact: each output component equals an input component or its negation.
- `NativeAxes.toNative(Rotation q)` is `M` after `q` (the native orientation of a craft with attitude `q`). `NativeAxes.toAstro(Rotation o)` is `Mᵀ` after `o`.
- `BodyFrames.convert(tree, state, toBody)` converts position and velocity from `state.body()`'s frame to `toBody`'s frame at `state.t()`, through their nearest common ancestor (CORE-02 §3), and returns a state with body `toBody` and the same `t`. If `toBody` equals `state.body()`, the result equals `state`. It works for any tree: up, down, and between bodies on different branches.
- `convert` throws `IllegalArgumentException` if the two bodies have no common ancestor or a parent chain is longer than 64 bodies (which includes cycles). An exception thrown by the tree (for example for an unknown body) propagates.
- `BodyTree.of(catalog)` is the tree of that `BodyCatalog`: its parents and its states. For an unknown body its methods throw `IllegalArgumentException`.

### R5. Body-fixed frames

- The constructor requires a spin axis and a reference direction each of norm within `10⁻⁶` of 1, with `|spinAxis · referenceDirection| ≤ 10⁻⁶`, and a finite rate and angle; otherwise it throws `IllegalArgumentException`. The frame is CORE-02 §4's with `k = spinAxis / |spinAxis|`, `i0` the unit vector along `referenceDirection − (referenceDirection · k) k`, `ω = angularRate` and `θ0 = angleAtZero`. A negative or zero rate is valid.
- `toFixed(state)` and `toInertial(state, t)` are the two directions of §4, including the `ω (k × r)` velocity term, at `state.t()` and at `t` respectively. `toFixed` requires `state.body()` to equal the frame's body; `toInertial` returns a state with that body and time `t`.

### R6. Ship-local frames

For `ShipFrame(craft, q, Ω, p_ref)`, where `craft` is the state `(r_c, v_c)` of the reference point and `Ω` is in astronomical axes:

- `toAstro(ShipState(p, ṗ))` returns `(r_c + q(p − p_ref),  v_c + Ω × q(p − p_ref) + q(ṗ))` with the craft's body and `t`.
- `toShip(AstroState(r, v))` returns `(p_ref + q⁻¹(r − r_c),  q⁻¹(v − v_c − Ω × (r − r_c)))`. The point must have the craft's body and `t`.
- `withReferencePoint(p')` returns a frame with the same body, `t`, attitude and angular velocity, reference point `p'`, and craft state `(r_c + q(p' − p_ref),  v_c + Ω × q(p' − p_ref))`, so that no point of the craft moves (CORE-02 §7).

### R7. Local-region frames

For `RegionFrame(A, origin)`, where `origin` is `O(t)`, the state `(r_O, v_O)` about `origin.body()` at `origin.t()`:

- `toNative(AstroState(r, v))` returns `(A + M (r − r_O),  M (v − v_O))`.
- `toAstro(NativeState(n, u))` returns `(r_O + Mᵀ (n − A),  v_O + Mᵀ u)` with the origin's body and `t`.
- `toRegion(target, NativeState(n, u))` gives the same object's native state in another region, with target anchor `A'` and origin `(r_O', v_O')`: `(A' + (n − A) + M (r_O − r_O'),  u + M (v_O − v_O'))`. Recentring one region is the case of equal anchors.
- `toNative(ship, ShipState)` is R6's `toAstro` followed by `toNative`, and `toShip(ship, NativeState)` is `toAstro` followed by R6's `toShip`, **as exact values**. They are held to the local accuracy of R9, which computing them through a rounded astronomical state does not meet far from the central body.
- A state, craft or target origin whose body or `t` differs from this region's origin is rejected with `IllegalArgumentException`. Nothing is converted or re-timed implicitly.

### R8. Errors

- A null argument, record component that is an object, or component of a `StateVector` argument throws `NullPointerException`.
- A NaN or infinite input number, including a component of any vector argument or record component, throws `IllegalArgumentException`. For records this happens at construction.
- A body or time mismatch stated in R5 to R7 throws `IllegalArgumentException`.
- If a component of a result would not be finite, the operation throws `ArithmeticException`. No operation returns a NaN or infinite number.
- Exception messages are not specified.

### R9. Accuracy

The bounds hold whenever all inputs are in the **supported range**: positions, anchors and reference points of norm ≤ `10¹⁶` m; velocities of norm ≤ `10⁹` m/s; `angularVelocity` zero or of norm in `[10⁻¹², 10]` rad/s; `|angularRate| ≤ 10` rad/s; `|angleAtZero| ≤ 10`; instants of magnitude ≤ `10¹⁶` µs. Outside it, R8 still holds and no accuracy is promised.

The error of each result is at most the bound below plus the floor (rotation bounds have no floor).

| Operation | Position bound | Velocity bound |
| --- | --- | --- |
| `Rotation.apply(v)` | `32ε |v|` | n/a |
| `BodyFrames.convert`, with `b₁…b_m` the states in parent added or subtracted below the common ancestor, `m ≤ 8` | `(m + 4) ε (|r| + Σ|r_bᵢ|)` | `(m + 4) ε (|v| + Σ|v_bᵢ|)` |
| `toFixed`, with `Θ = |θ0| + |ω| |t| / 10⁶` | `(64 + 8Θ) ε |r|` | `(64 + 8Θ) ε (|v| + |ω| |r|)` |
| `toInertial`, with `(r, v)` the fixed input and the same `Θ` | `(64 + 8Θ) ε |r|` | `(64 + 8Θ) ε (|v| + |ω| |r|)` |
| `ShipFrame.toAstro` | `32ε (|r_c| + |p − p_ref|)` | `32ε (|v_c| + |Ω| |p − p_ref| + |ṗ|)` |
| `ShipFrame.withReferencePoint` (craft state) | `32ε (|r_c| + |p' − p_ref|)` | `32ε (|v_c| + |Ω| |p' − p_ref|)` |
| `ShipFrame.toShip` | `32ε (|p_ref| + |r − r_c|)` | `32ε (|v − v_c| + |Ω| |r − r_c|)` |
| `RegionFrame.toNative(AstroState)` | `8ε (|A| + |r − r_O|)` | `8ε |v − v_O|` |
| `RegionFrame.toAstro` | `8ε (|r_O| + |n − A|)` | `8ε (|v_O| + |u|)` |
| `RegionFrame.toRegion` | `16ε (|A'| + |n − A| + |r_O − r_O'|)` | `16ε (|u| + |v_O − v_O'|)` |
| `RegionFrame.toNative(ship, point)` | `32ε (|A| + |r_c − r_O| + |p − p_ref|)` | `32ε (|v_c − v_O| + |Ω| |p − p_ref| + |ṗ|)` |
| `RegionFrame.toShip(ship, state)`, with `L = |n − A| + |r_c − r_O|` | `32ε (|p_ref| + L)` | `32ε (|u| + |v_c − v_O| + |Ω| L)` |

| Operation | Angle bound (rad) |
| --- | --- |
| `Rotation.inverse`, `Rotation.after`, both `NativeAxes` rotation methods | `64ε` |
| `Rotation.advanced`, with `Φ = |Ω| |to − from| / 10⁶` | `(64 + 8Φ) ε` |

`AstroState`, `FixedState`, `NativeState` and `ShipState` hold the values they were constructed with, bit for bit.

For orientation, not as extra requirements: the bounds put a block of a craft within about a nanometre of its exact place in a region even when the craft is 1 au from the Sun, and put a point on Earth's surface within about 1.5 mm of its exact body-fixed position after 100 years of rotation.

## Acceptance criteria

The level is V1: a passing final report from an independent suite written from this spec and its contract document. The suite must include at least:

1. **Worked examples.** Every numeric example under "Worked examples" in CORE-02 (region including recentring, ship-local including its native result, body-fixed, time), within `10⁻⁶` m or blocks and `10⁻⁹` m/s or blocks/s, and exactly for time.
2. **Independent values.** For each row of both R9 tables, at least 1,000 seeded cases spread over orders of magnitude within the supported range, compared with exact values computed independently of `core` in arithmetic precise enough to resolve the bound. Coverage must include non-axis-aligned rotations and spin axes, retrograde and zero rates, negative time differences, and body trees with siblings.
3. **Astronomical distances.** Among those cases: ship-to-native and native-to-ship with the region origin about `1.5 × 10¹¹` m from the central body and the craft within 1 km of it; and a conversion between two sibling bodies whose common parent is about `1.5 × 10¹¹` m from the root.
4. **Round trips**, each through the public API, returning to the starting state within:

   | Round trip | Setting | Position | Velocity |
   | --- | --- | --- | --- |
   | ship → native → ship | `\|r_O\| = 1.496e11` m, craft within 1 km of the origin, `\|A\| ≤ 2e4`, point within 100 m of `p_ref`, `\|Ω\| ≤ 1`, `\|v_c − v_O\| ≤ 10` m/s, `\|ṗ\| ≤ 10` m/s | `1e-9` m | `1e-9` m/s |
   | native → astro → native | `\|r_O\| = 7e6` m, `\|v_O\| ≤ 3.1e4` m/s, `\|A\| ≤ 2e4`, `\|n − A\| ≤ 1000`, `\|u\| ≤ 100` | `2e-8` blocks | `1e-9` blocks/s |
   | native → astro → native | same, with `\|r_O\| = 1.496e11` m | `1e-4` blocks | `1e-9` blocks/s |
   | ship → astro → ship | `\|r_c\| = 1.496e11` m, `\|v_c\| ≤ 3.1e4` m/s, point within 100 m, `\|Ω\| ≤ 1`, `\|ṗ\| ≤ 10` m/s | `1e-4` m | `2e-4` m/s |
   | inertial → fixed → inertial | `\|r\| = 6.4e6` m, `\|v\| ≤ 1e4` m/s, Earth-like rate, `t` up to 100 years | `1e-6` m | `1e-8` m/s |
   | Earth frame → Sun frame → Earth frame, through `BodyTree.of(new BodyCatalog())` | `\|r\| = 7e6` m, `\|v\| ≤ 1e4` m/s | `1e-4` m | `1e-9` m/s |

5. **Time.** R2 in full, including overflow, non-finite input, halves of a microsecond and the inverse property over its stated range.
6. **Errors.** Each rule of R8 and each rejection stated in R2 to R7.

Mutation testing is not required.

## Out of scope

- Propagating or re-anchoring states, stored-state formats and persistence (CORE-01 callers, FLY-01, PERSIST-01). Callers evaluate `O(t)`, craft states and attitudes at the right `t` and pass them in.
- Values of any body's spin axis, rate or reference direction. `BodyFixedFrame` takes them as parameters and `BodyCatalog` is not changed.
- A J2000 or calendar offset for universe time (DATA-01).
- Region allocation, choosing origins or anchors, and testing hypotheses H1–H8 (REGION-01 to REGION-04). R7 implements CORE-02 §6 as it stands, including H1's non-rotating axes.
- Per-tick velocities, degrees, yaw and pitch, the 78 m/s packet clamp, and any use from the mod, including replacing `spacemod.sky.SkyVector` or `spacemod.craft.math.Quat`.
- Latitude, longitude and surface mapping (WORLD-01). Interpolation for rendering.
- Performance targets.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-15 | First version. | Planning. |
