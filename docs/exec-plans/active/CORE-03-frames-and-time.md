# CORE-03: Frames and time library (ExecPlan)


This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with [PLANS.md](../../../PLANS.md).

Roadmap node: **CORE-03** in [the roadmap](../../roadmap.md), verification level V1. The binding requirements, including the whole public API, every tolerance and all error behaviour, are in [the task spec](../../tasks/CORE-03-frames-and-time.md). Where this plan and the spec differ, the spec governs. This plan was written before the spec was approved; the implementer records the contract revision with `git log -1 --format=%H main -- docs/tasks/CORE-03-frames-and-time.md docs/decisions/CORE-02-coordinate-time-identity.md` and names it in each candidate.


## Purpose / Big Picture


A spacecraft in this mod has several simultaneous answers to "where am I?": a position relative to Earth's centre, a position relative to the Sun, a block coordinate in the Minecraft space dimension, and, for one of its seats, a position inside the craft. Mixing them up, or converting between them carelessly, produces bugs that are silent: a craft appears a few hundred metres off, a velocity is missing the rotation term, seats jitter once the craft is far from the Sun. After this work there is one tested library in `core` that does all of these conversions, and later nodes (FLY-01 first) call it.

Nothing changes in the game. You see it working by running `./gradlew :core:test` from the repository root: new tests in `spacemod.frames` and `spacemod.time` reproduce the worked examples from the conventions document and show, for example, that a seat in a craft 150 million kilometres from the Sun converts to Minecraft coordinates and back with an error below a nanometre.


## Progress


- [x] (2026-12-15) Planning: read the contract inputs and existing `core` code; prototyped the formulas in scratch code to size the tolerances; drafted the task spec and this plan.
- [x] (2026-12-15) Requester approved the spec and plan; contract revision `99bf3eca424b129bc1cb2c0f0e6825b4c78a21e4`.
- [x] (2026-12-15) M1: time conversions, `Rotation`, `NativeAxes`, the four state records, with tests.
- [x] (2026-12-15) M2: `BodyTree`, `BodyFrames`, `BodyFixedFrame`, with tests.
- [x] (2026-12-15) M3: `ShipFrame` and `RegionFrame`, including the direct ship/native and region/region paths, with tests.
- [x] (2026-12-15) M4: error-bound sweeps against a high-precision reference, round-trip tests, full build; submitted as `candidate C1`.
- [ ] Independent evaluation on `verify/CORE-03` and requester acceptance.


## Surprises & Discoveries


- Observation: the natural double implementation of CORE-02's formulas is accurate enough; no compensated or extended-precision arithmetic is needed in production code. Evidence, from a throwaway Java prototype compared with a 70-digit Python `decimal` reference during planning, 4,000 random cases per row over the spec's ranges, largest observed error divided by the spec's bound (without the floor):

      toFixed      position 0.256   velocity 0.256
      toInertial   position 0.281   velocity 0.281
      ship toAstro position 0.179   velocity 0.204
      ship toShip  position 0.258   velocity 0.239
      ship->native position 0.203   velocity 0.206
      native->ship position 0.248   velocity 0.239
      toRegion     position 0.110   velocity 0.104
      advanced     angle    0.288

- Observation: the order of operations is what matters. Computing ship-to-native as "ship to astronomical, then astronomical to native", with the craft 1 au from the Sun, is mathematically identical and fails the spec's bound by a factor of 426,000 (worst error 1.5e-5 m) in position and 73,000 in velocity. The cause is that doubles near 1.5e11 are 3.05e-5 apart, so the intermediate value has already lost the block-scale detail. This is the one trap in the node.

- Observation: the spec's round-trip tolerances were checked the same way, one million cases each. Worst observed: ship-native-ship 2.1e-12 m and 1.9e-12 m/s; native-astro-native 6.9e-10 at 7e6 m and 1.6e-5 at 1 au; ship-astro-ship at 1 au 1.6e-5 m and 1.5e-5 m/s; inertial-fixed-inertial 3.9e-8 m and 2.8e-11 m/s; Earth-Sun-Earth 1.6e-5 m and 4.1e-12 m/s. The time inverse property had no failures in 50 million random cases.

- Observation: CORE-02's four worked examples were recomputed by hand from its formulas during planning and are correct as written.

- Observation: documentation gap. CORE-02's "Consequences" section says BODY-01 supplies the body-fixed constants (spin axis, rate, reference direction, angle at t = 0). BODY-01's approved spec did not include them and `core/src/main/java/spacemod/bodies/BodyCatalog.java` has none. This does not block CORE-03, whose `BodyFixedFrame` takes them as constructor arguments, but no node is currently recorded as owning Earth's or the Moon's spin values. Raised to the requester at planning hand-off; not fixed here, since it is outside this node.


- Observation: the planned implementation met every bound without adjustment. The development sweeps (1,500 seeded cases per row of both R9 tables, against a 110-digit `BigDecimal` reference in `core/src/test/java/spacemod/frames/Exact.java`) and all six round trips passed on their first run, in a few seconds.

- Observation: in the implementer sandbox `~/.gradle` and the default Java temp directory are not writable. The commands below ran unmodified apart from `--no-daemon --offline` and this environment: `GRADLE_USER_HOME` set to a directory under `$TMPDIR` (with copies of `~/.gradle/wrapper/dists` and `~/.gradle/caches/neoformruntime`), `GRADLE_RO_DEP_CACHE=$HOME/.gradle/caches`, and `-Djava.io.tmpdir=$TMPDIR` appended to `JAVA_TOOL_OPTIONS` (without it one existing mod test cannot create an ImageIO temp file).


## Decision Log


- Decision: one record type per frame for states (`AstroState`, `FixedState`, `NativeState`, `ShipState`), with `AstroState` carrying its body id and instant. Rationale: the likely bugs are passing a value from the wrong frame and combining states from different ticks (385 m per tick at orbital speed). Distinct types make the first a compile error and the carried body and `t` make the second an exception. A generic frame graph with automatic path finding was rejected as abstraction no consumer needs. Date/Author: 2026-12-15, planner.

- Decision: mismatched body or time is rejected, never converted implicitly. Rationale: converting to another body needs a `BodyTree` and re-timing needs propagation; both should be visible at the call site. Date/Author: 2026-12-15, planner.

- Decision: `BodyFrames` works against a two-method `BodyTree` interface and not directly against `BodyCatalog`. Rationale: the catalog is a single chain (Sun, Earth, Moon), so nearest-common-ancestor conversion between siblings could not otherwise be tested, and an independent suite needs to supply its own body states. `BodyCatalog` itself is not modified; its existing ancestor-conversion methods stay as they are. Date/Author: 2026-12-15, planner.

- Decision: accuracy is specified as per-operation bounds proportional to the magnitudes that legitimately enter the result. Rationale: a single absolute tolerance is either unachievable at 1 au or too loose to notice the routing trap above at block scale. The constants were chosen with about 3.5 times headroom over the prototype, so ordinary implementation choices pass and the structural mistake does not. Date/Author: 2026-12-15, planner.

- Decision: new frame code goes in a new package `spacemod.frames`; time conversions join the existing `spacemod.time`; `UniverseClock` is untouched; vectors reuse `spacemod.orbit.Vector3` and `StateVector`. Rationale: existing conventions, no second vector type in `core`. The mod's own `SkyVector` and `Quat` are left alone; switching them is for the nodes that wire this library in. Date/Author: 2026-12-15, planner.


- Decision: trigonometry uses `StrictMath.sin` and `StrictMath.cos`. Rationale: R1 requires bit-identical results for the same call on the same runtime, and `Math.sin`/`Math.cos` are permitted to differ between implementations, including JIT intrinsics. Performance is out of scope. Date/Author: 2026-12-15, implementer.

- Decision: the "within 1e-6" acceptance checks for quaternions, spin axes and reference directions are decided in doubles, falling back to exact `BigDecimal` arithmetic only within 1e-12 of the limit. Rationale: the spec states the limits in real arithmetic, and this makes the accept/reject boundary exact at negligible cost. Date/Author: 2026-12-15, implementer.

- Decision: `Rotation.advanced` scales the angular velocity by a power of two (exact) before taking its norm. Rationale: a plain norm underflows to zero for subnormal rates (giving NaN axes) and overflows for huge ones even when the time difference is zero. Date/Author: 2026-12-15, implementer.

- Decision: `BodyFrames.convert` returns the input before consulting the tree when `toBody` equals the state's body. Rationale: R4 states that case unconditionally, and no conversion is needed. Otherwise both parent chains are walked and length-checked before any `stateInParent` call. Date/Author: 2026-12-15, implementer.


## Outcomes & Retrospective


All four milestones are implemented as planned, with no change requests and no deviations from the planned structure. One limitation: finiteness of results is checked on the values computed in doubles, so far outside the supported range (magnitudes near `Double.MAX_VALUE`, or a rotation angle that overflows) an intermediate overflow raises `ArithmeticException` even if the exact result would be representable. R8 is met and R9 promises nothing there.


## Context and Orientation


The repository is a Gradle multi-project build. `core/` is plain Java 21 with JUnit 5 tests and no Minecraft code; a task `checkCoreBoundary` fails compilation if anything in it names a `net.minecraft`, `net.neoforged` or `com.mojang` class. `mod/` is the NeoForge mod and is not touched by this node. `core` compiles with `-Xlint:all -Werror`, so any compiler warning fails the build.

Existing code you will use: `core/src/main/java/spacemod/orbit/Vector3.java` is an immutable double vector with `plus`, `minus`, `scale`, `dot`, `norm`, `cross` (the cross product is already computed with fused multiply-add) and `isFinite`. `core/src/main/java/spacemod/orbit/StateVector.java` is a position and velocity pair; it rejects null but allows non-finite components, so the new types must check finiteness themselves. `core/src/main/java/spacemod/bodies/BodyCatalog.java` holds Sun, Earth and Moon; `body(id).parentId()` gives a parent id (null for the Sun) and `state(id, t)` gives a body's state in its parent's frame. `core/src/main/java/spacemod/time/UniverseClock.java` is the saved clock and needs no change.

Terms. *Universe time* `t` is a `long` count of microseconds. A *body-centred inertial frame* has its origin at a body's centre and fixed axes (ecliptic, +Z north). A *body-fixed frame* has the same origin and axes that turn with the body. A *region frame* maps a patch of the Minecraft space dimension onto the surroundings of a moving astronomical point: the *origin* is that point's state at `t`, and the *anchor* `A` is the block coordinate that stands for it. A *ship-local frame* is fixed to an assembled craft; its *reference point* `p_ref` is the ship-local position whose astronomical state is stored. *Attitude* is the rotation from ship-local to astronomical axes, as a unit quaternion (a four-number representation of a rotation, `w, x, y, z`, Hamilton convention). `M` is the fixed rotation from astronomical axes to Minecraft's axes, `M(X, Y, Z) = (X, Z, -Y)`; as a quaternion it is `(w, x, y, z) = (sqrt(1/2), -sqrt(1/2), 0, 0)`. *1 au* is the Earth-Sun distance, about 1.496e11 m.

The formulas are all in `docs/decisions/CORE-02-coordinate-time-identity.md` and restated per method in the task spec, R2 to R7.


## Plan of Work


All production files are new, under `core/src/main/java/spacemod/frames/` except `core/src/main/java/spacemod/time/UniverseTime.java`. Tests go in the matching packages under `core/src/test/java/`. Write the public types exactly as the spec's "Public API" section lists them. Put shared argument checks (finite vector, finite result) in one package-private helper class.

Milestone 1, the primitives. At the end, time conversions and rotations work by themselves. `UniverseTime` is two short static methods; note that `Math.round` saturates and `Math.round(NaN)` is 0, so check finiteness and the range of `1e6 * seconds` before calling it, and add with `Math.addExact`. `Rotation` normalises in its compact constructor after checking the norm. Implement `apply` as `v + w s + u × s` with `u = (x, y, z)` and `s = 2 (u × v)`, which is what the prototype measured. `after` is the Hamilton product `this * first`. `advanced` builds `d = (cos(φ/2), Ω/|Ω| sin(φ/2))` with `φ = |Ω| (Math.subtractExact(to, from) / 1e6)`, returns this rotation unchanged when `Ω` is exactly zero, and otherwise returns `d.after(this)`. `NativeAxes` permutes and negates components for vectors and composes with the constant quaternion for rotations. Tests: exact time cases and overflow, rotations of basis vectors by quarter turns (which pin handedness and composition order), and input rejection.

Milestone 2, frames attached to bodies. At the end, states convert between any two bodies and into rotating frames. `BodyFrames.convert` collects the parent chain of each body (failing beyond 64 entries), finds the first body common to both, adds `stateInParent` for each body from the source up to but excluding the common ancestor and subtracts it for each body from the destination up to but excluding it. It must not go on to the root and back. `BodyFixedFrame` normalises the axis, orthogonalises the reference direction once in its constructor, and per call computes `θ = θ0 + ω (t / 1e6)` and the axes `i`, `j`, `k` as in CORE-02 §4. Tests: the CORE-02 body-fixed example; a point at rest on a rotating body has inertial velocity `ω k × r`; a synthetic tree with two siblings under a parent 1.5e11 m from the root, checked against the difference of their parent-relative states; `BodyTree.of` against `BodyCatalog.stateRelativeTo`.

Milestone 3, craft and regions. At the end, a seat position converts to block coordinates and back. `ShipFrame` follows spec R6 directly. `RegionFrame` follows R7, and here the grouping of terms is the design. Always subtract the two large, nearly equal astronomical quantities first and only then add small ones:

    ship -> native   off = q(p - p_ref)
                     n   = A + M( (r_c - r_O) + off )
                     u   = M( (v_c - v_O) + Ω × off + q(ṗ) )
    native -> ship   dr  = Mᵀ(n - A) - (r_c - r_O)          (this is r - r_c)
                     p   = p_ref + q⁻¹(dr)
                     ṗ   = q⁻¹( Mᵀu - (v_c - v_O) - Ω × dr )
    region -> region n'  = A' + ( (n - A) + M(r_O - r_O') )
                     u'  = u + M(v_O - v_O')

Never compute `r_c + off` or `r_O + Mᵀ(n - A)` as an intermediate on these three paths. Tests: the CORE-02 region, recentring and ship examples; a craft at 1.496e11 m round-tripping a seat through native coordinates within 1e-9 m (this test fails if the grouping is wrong, and is worth writing first); body and time mismatches.

Milestone 4, evidence. At the end, the development tests show the spec's R9 bounds hold broadly and a candidate is submitted. Add one seeded sweep test per R9 row (about a thousand cases each is plenty and runs in seconds) comparing against the same formula evaluated with `java.math.BigDecimal` at 60 or more digits. `BigDecimal` has `sqrt(MathContext)` but no sine or cosine; for the fixed-frame and `advanced` rows write a small test-only helper (compute pi by a Machin formula, reduce the angle modulo 2 pi, sum the Taylor series). Add the six round trips from the spec's acceptance criteria. Keep the whole `:core:test` run short; anything slow gets the existing `slow` tag.


## Concrete Steps


Work in the node worktree, from its root. After each milestone:

    ./gradlew :core:test --tests 'spacemod.frames.*' --tests 'spacemod.time.*'

Expect `BUILD SUCCESSFUL`. Before the candidate:

    ./gradlew :core:check
    ./gradlew build

`:core:check` runs all fast core tests and the game-code boundary check; `build` also compiles and tests the mod, which should be unaffected. Commit at the end of each milestone with a message such as `CORE-03: time conversions and rotations (M1)`. The final commit is `CORE-03: candidate C1` (an empty commit is fine), and its message states the contract revision, these commands with their results, significant decisions and any limitations.


## Validation and Acceptance


The implementer's evidence is that `./gradlew :core:check` and `./gradlew build` pass on the candidate, including the sweep tests for every R9 row and the six round trips. To see the headline behaviour in isolation, run the M3 test that round-trips a seat at 1 au; it passes with the grouping above and fails, by about four orders of magnitude, if the conversion is rewritten as `toNative(ship.toAstro(point))`.

Acceptance additionally needs a passing final report from the independent suite on `verify/CORE-03`, which a separate agent writes from the spec alone. Do not look for that suite. Read its reports with `git log verify/CORE-03 -- docs/verification/CORE-03/`.


## Idempotence and Recovery


Every step adds files or re-runs tests and can be repeated freely. No data, saved worlds or existing public behaviour are touched. If a bound in the spec cannot be met, first check the grouping of terms against Milestone 3; if the bound itself looks wrong, record `CR-<n> (proposed)` here with the failing inputs, expected and observed values, and stop the work that depends on it. Do not widen a tolerance in code or tests.


## Artifacts and Notes


The planning prototype was throwaway scratch code and is not in the repository. Its findings are the numbers under Surprises & Discoveries; nothing needs to be recovered from it.


## Interfaces and Dependencies


No new dependencies. The public signatures are normative in the task spec's "Public API" section and are not repeated here, so that there is one copy. Internal structure beyond them is the implementer's choice.


---

Revision note (2026-12-15, planner): first version, written with the task spec.

Revision note (2026-12-15, implementer): recorded completion of M1-M4, implementation decisions, the sandbox build environment and the known out-of-range limitation, for candidate C1.
