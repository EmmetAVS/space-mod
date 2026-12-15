# Record the coordinate, time and identity conventions

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` must be kept up to date as work proceeds. It follows `PLANS.md` at the repository root.

Roadmap node: CORE-02 in `docs/roadmap.md` (type `design`, level `review`). The roadmap holds the node's status. The binding requirements are in `docs/tasks/CORE-02-coordinate-time-identity.md` (the task spec). Once approved, the copy on `main` is authoritative and this plan yields to it. The implementer does not edit the task spec or the roadmap.

The implementer records the contract revision here, from `git log -1 --format=%H main -- docs/tasks/CORE-02-coordinate-time-identity.md`:

Contract revision: f8d7fad48c2a8ffe38d036d3cb2ba4f51cb7c6f9


## Purpose / Big Picture

Several later pieces of the mod will pass positions, velocities, times and object references to each other: the orbit code in `core/`, the sky renderer, the local regions in which players meet, and the saved world. If one of them means "relative to the Sun, in metres, at tick N" and another reads "relative to the Earth, in blocks, one tick later", craft appear hundreds of metres from where they are. After this work a reader can open `docs/decisions/CORE-02-coordinate-time-identity.md` and learn exactly what every such value means, which choices are settled and which are guesses that prototypes must test. No code changes.


## Progress

- [x] (2026-12-14) Planning: read the upstream documents, checked Minecraft 1.21.1 tick, pause and size limits in its source, ran the CORE-01 command line on long durations, drafted the task spec and this plan.
- [x] (2026-12-14) Requester approved (`space-agent CORE-02 approve`, commit f8d7fad).
- [x] (2026-12-14) Milestone 1: contract revision recorded; the Surprises facts re-read in the 1.21.1 sources and the CORE-01 30/31-day boundary re-run on the accepted code. None contradicted.
- [x] (2026-12-14) Milestone 2: decision record written (197 lines); region, ship-local, body-fixed, recentring and time examples checked, with inverses, by a throwaway script.
- [x] (2026-12-14) Milestone 3: `docs/architecture.md` points to the record; walked through the seven consuming nodes; candidate C1 committed.
- [x] (2026-12-14) Reworded the recovery instruction that tripped check M4 and committed candidate C2.


## Surprises & Discoveries

- Observation: NeoForge's server tick events fire even while `/tick freeze` is active, so a clock that counts those events would keep running in a frozen game.
  Evidence: `MinecraftServer.tickServer` calls `EventHooks.fireServerTickPre`, then `tickRateManager.tick()`, and fires the post event unconditionally. `TickRateManager.runsNormally()` is false while frozen (except when stepping), and `ServerLevel.tick` calls `tickTime()` only when it is true.

- Observation: a paused single-player game runs no server tick at all.
  Evidence: `IntegratedServer.tickServer` calls `tickPaused()` in place of `super.tickServer` when paused.

- Observation: Minecraft's native space is very wide and not very tall. A dimension may reach horizontally to about 30,000,000 blocks, but vertically only from -2032 to 2031.
  Evidence: `Level.MAX_LEVEL_SIZE = 30000000`, `WorldBorder.absoluteMaxSize = 29999984`; `DimensionType.Y_SIZE = 4064`, `MAX_Y = 2031`, `MIN_Y = -2032`. This matters to REGION-01 and to whatever height SPACE-01 gives the space dimension.

- Observation: CORE-01 succeeds but stops guaranteeing accuracy beyond 30 days. An orbit the size of Earth's is already past the guarantee after 31 days.
  Evidence: `spacemod.orbit.cli.PropagateCli` with `--mu 1.32712440018e20 --r 149597870700,0,0 --v 0,29784.69,0` prints `"accuracyGuaranteed":true` for `--dt 2592000` (30 days) and `false` for `--dt 2678400` (31 days).

- Observation: `runsNormally()` is refreshed by `tickRateManager.tick()`, which runs after the server tick's pre-event.
  Evidence: the order of calls in `MinecraftServer.tickServer`. PLAT-03 must read the flag after that call (for example in the post-event), or the clock lags a freeze by one tick. The record should say so beside the clock rule.

- Observation (Milestone 1): under `/tick freeze`, players and entities that carry players keep ticking.
  Evidence: `TickRateManager.isEntityFrozen` returns false for a `Player` or an entity with player passengers. A seated craft therefore still ticks while the clock stands still, so its position must be computed from the clock and never integrated per tick.

- Observation (Milestone 1): vanilla limits what native velocity and authority can express.
  Evidence: the `ClientboundSetEntityMotionPacket` constructor clamps each component to 3.9 blocks per tick (78 m/s). `ServerGamePacketListenerImpl.handleMoveVehicle` accepts the vehicle position from the client whose player is its controlling passenger.

- Observation (Milestone 1): a craft deployed with an arbitrary attitude does not line up with the native block grid under one fixed sky rotation.
  Evidence: blocks are axis-aligned, so in an anchored region ship-local axes are native axes and the attitude can only be `M^T`. The record leaves this to DEPLOY-01 instead of choosing.

The Minecraft classes were read from `neoforge-21.1.268-sources.jar`, which a mod build produces under `mod/build/moddev/artifacts/`. Line numbers are not given; search by method name.


## Decision Log

These are the conventions this plan proposes. The requester may change any of them at approval.

- Decision: universe time is a signed 64-bit count of microseconds. One game tick is exactly 50,000.
  Rationale: a `double` of seconds drifts when 0.05 is added repeatedly; whole ticks cannot express an event between ticks; signed 64-bit nanoseconds end after about 292 years, which is tight for the long-term interstellar ambition. Microseconds cover about 292,000 years and place an event to 3 cm at 30 km/s.
  Date/Author: 2026-12-14, planning agent.

- Decision: the clock follows executed game ticks, not wall-clock time.
  Rationale: the blocks and players around a craft move per tick, so under lag both slow together. A wall clock would let orbits run ahead of the game and jump after stalls.
  Date/Author: 2026-12-14, planning agent.

- Decision: astronomical axes follow the ecliptic J2000 orientation (the model's reference plane is Earth's orbital plane), and ecliptic north is "up" in Minecraft.
  Rationale: it is an established frame name (the astronomy toolkit SPICE calls it `ECLIPJ2000`), Earth's on-rails orbit is flat in it, and planets then stay near a region's horizontal plane, where Minecraft has room. The rejected alternative, Earth-equatorial axes, only simplifies Earth's own rotation.
  Date/Author: 2026-12-14, planning agent.

- Decision: stored states are relative to a named central body, not to one global origin.
  Rationale: CORE-01 needs body-centred input; small relative differences keep more precision; adding bodies or other star systems does not move existing origins.
  Date/Author: 2026-12-14, planning agent.

- Decision: a craft's astronomical state belongs to a reference point fixed in its block grid, placed at the centre of mass when assembled, and not moved as fuel burns.
  Rationale: following the current centre of mass would shift every block's position as tanks drain, for no visible gain while attitude is only commanded rotation.
  Date/Author: 2026-12-14, planning agent.

- Decision: craft and other persistent objects use random UUIDs; bodies use namespaced names such as `spacemod:earth`.
  Rationale: both are formats Java and Minecraft already support. Random IDs need no central counter and cannot collide with a retired one. Body names are written by hand in data files and must be readable.
  Date/Author: 2026-12-14, planning agent.

- Decision: the implementer added conventions the plan did not spell out: ship-local velocity and inverse transforms (with a point's own velocity `ṗ`), how `q` evolves under constant `Ω`, parent/child conversion in both directions through the nearest common ancestor, the seconds-to-microseconds rounding rule, and that craft entities must not be client-controlled.
  Rationale: R1 requires that CORE-03 implement the transforms without choosing a convention, and §6 of the record makes the server authoritative.
  Date/Author: 2026-12-14, implementation agent.

- Decision: the region description (anchor and origin state) is marked as resting on H2 and H5, and region identity only on H7; the plan had presented the description, with identity, as decided. The anchored station region became its own hypothesis, H8 (DEPLOY-01).
  Rationale: task spec R5.
  Date/Author: 2026-12-14, implementation agent.

- Decision: "the clock never decreases" is limited to a running world; a crash that restores an older save takes the clock back, so PERSIST-01 must save clock and records together.
  Rationale: the unqualified statement in the plan was false, and records with epochs after the clock are a way to corrupt state silently.
  Date/Author: 2026-12-14, implementation agent.

- Decision: how a deployed structure's attitude meets the block grid is left open, owned by DEPLOY-01.
  Rationale: it is a gameplay and region-design choice that no CORE-02 consumer needs.
  Date/Author: 2026-12-14, implementation agent.


## Outcomes & Retrospective

The record `docs/decisions/CORE-02-coordinate-time-identity.md` settles units, the clock, the five frames and identity, and lists eight hypotheses (H1 to H8) with testers and refutations. Candidate C1 failed check M4 only because this plan quoted the change-request marker literally in its recovery instructions, which the checker matches anywhere in the file; no change request was ever raised. The sentence was reworded and C2 submitted with the record unchanged. The implementer session ran at the roadmap's `advanced` tier with no escalation and no requester intervention. No code changed. The walkthrough found one gap (who sets body states at `t = 0`, now BODY-01) and left the open questions listed at the end of the record.


## Context and Orientation

The repository holds a Minecraft mod for version 1.21.1 with the NeoForge mod loader. `core/` is a plain Java library with no game code; a build check enforces that. `mod/` is the mod, which so far only starts.

The only physics that exists is `spacemod.orbit.KeplerPropagator` in `core/` (CORE-01). Given a position and velocity relative to one central body held fixed at the origin, the body's gravitational parameter μ and a duration in seconds, it returns the later state. All values are SI units in `double`. Its approved specification, `docs/tasks/001-orbital-simulator.md`, guarantees accuracy only for durations up to 30 days either way. This node does not change it.

The product decisions that constrain this work are in `docs/decisions/DR-001-revised-product-direction.md`, and `docs/architecture.md` sections 5, 8 and 9 describe the intended design. In brief: there is one authoritative clock; time does not advance while the server is stopped; craft exist as compact astronomical records whether or not Minecraft has loaded anything; the server is authoritative; Minecraft coordinates keep their ordinary meaning; persisted state is never derived from client or rendering coordinates; and one shared empty "space" dimension is expected to hold local regions.

Terms used here. A frame is an origin plus three perpendicular axes, relative to which a position and velocity are given. Inertial means not rotating or accelerating, as far as the model is concerned. An epoch is the instant at which a state is valid. A central body is the Sun, Earth or Moon that a state is measured from. A local region is a patch of the space dimension that stands for the surroundings of a point moving through astronomical space, so that craft near that point can be ordinary Minecraft objects. Warp means advancing the clock much faster than one tick per 0.05 s.


## Plan of Work

The single output is `docs/decisions/CORE-02-coordinate-time-identity.md`, plus short pointers in `docs/architecture.md`. Write the record from the conventions below, keeping each marked Decision or Hypothesis, keeping it within about 250 lines, and without a status line. It begins with the node ID and states the context, the options rejected (from the Decision Log above) and the consequences, as `docs/decisions/README.md` requires.

### Units (decision)

SI everywhere in `core` and in saved data: metres, seconds, kilograms, radians, newtons, m/s, and m³/s² for μ. At the Minecraft boundary one block is one metre, one game tick is 0.05 s of universe time at normal rate, a Minecraft velocity in blocks per tick is multiplied by 20 to give m/s, and Minecraft's degrees are converted to radians.

### Time and the clock (decision)

Universe time `t` is a signed 64-bit integer number of microseconds since the universe was created in that world save, when `t = 0`. It is a uniform SI timescale with no calendar and no leap seconds; if real ephemeris data is ever imported (DATA-01), it is tied to it by a constant offset. A duration handed to CORE-01 is `(t1 - t0) / 1e6` as a `double`.

There is one clock per world save, not per dimension. The server owns it and saves it with the world. It never decreases. It advances once in each server tick in which game elements run, which is when `server.tickRateManager().runsNormally()` is true, by 50,000 µs, or by whatever TIME-02 defines while warping. So it stops in a paused single-player game, under `/tick freeze` and while the server is stopped; `/tick step` advances it; lag, `/tick rate` and `/tick sprint` change its speed against wall time but not against the game. It is not derived from Minecraft's game time or day time, so `/time`, sleeping and the daylight rule do not touch it. A dedicated server with nobody online keeps advancing it. Clients are sent the time and rate and may interpolate for display only.

Within one tick every reader sees the same `t`, and any comparison between objects uses states evaluated at the same `t`: at 7.7 km/s a one-tick mismatch is 385 m.

### Astronomical frames (decision)

All astronomical frames share one set of right-handed axes: +Z is ecliptic north (normal to Earth's orbital plane), +X is the J2000 vernal equinox direction, and +Y completes the set. Each body has a body-centred inertial frame with these axes and its origin at the body's centre. The model's root origin is the Sun. A body's motion is given relative to its parent (Moon to Earth, Earth to Sun). Converting a state from a body's frame to its parent's adds the body's position and velocity at the same epoch. The frames are treated as inertial for two-body motion, ignoring third bodies, which is CORE-01's assumption.

A stored state is the group (central body, position, velocity, epoch). When two objects share a central body, subtract their positions in that frame; do not first convert both to the Sun's frame and lose precision.

A coasting object is stored as such an anchor state, and its state at time `t` is computed from the anchor in one call, never by stepping tick by tick. A new anchor is taken when something changes the trajectory (a burn, a change of central body) and before `|t - epoch|` exceeds 30 days. State the consequence for BODY-01: planets on rails run for years, so BODY-01 must say how its motion stays accurate or what tolerance it claims beyond CORE-01's 30 days. CORE-02 does not choose that.

### Body-fixed frames (decision)

Origin at the body's centre, rotating with it. The body catalog supplies a constant unit spin axis `k`, a constant rotation rate `ω` in rad/s, a unit reference direction `i0` perpendicular to `k`, and the angle `θ0` at `t = 0`; there is no precession. With `θ = θ0 + ω t` (`t` in seconds), the frame's axes in astronomical coordinates are `i = cos θ i0 + sin θ (k × i0)`, `j = k × i` and `k`. For an inertial state `(r, v)`: `r_fixed = (i·r, j·r, k·r)`, and with `w = v - ω (k × r)`, `v_fixed = (i·w, j·w, k·w)`. The inverse rebuilds `r` and `w` from the same three axes and adds `ω (k × r)` back to `w`. No node needs latitude and longitude yet; surfaces are not mapped onto it (DR-001 decision 12).

### Native Minecraft frame (decision)

A dimension plus Minecraft's `x`, `y`, `z`, with their ordinary meaning. They are not astronomical coordinates. In the space dimension, astronomical directions map to native directions by one fixed rotation `M`: native x = astronomical X, native y = astronomical Z, native z = minus astronomical Y. `M` has determinant +1, so nothing is mirrored. REND-04 uses it to draw the sky. `M` itself is a decision; that it stays constant inside a moving region is hypothesis H1 below, and a region that had to rotate would apply its rotation on top of `M`. How surface dimensions relate to astronomical space is left to WORLD-01.

### Local-region frame (the authority rules are decisions; the description, mapping and behaviour rest on hypotheses)

A region is described by a native anchor point `A` in the space dimension and an origin state `O(t)` = (central body, position `r_O`, velocity `v_O`). That description rests on H2 and H5; whether a region also has an identity is H7. The mapping below assumes non-rotating axes, so the record marks it as resting on H1. For an object with position `r` and velocity `v` about the same central body (convert first if not) at the same `t`:

    native position   n = A + M (r - r_O)
    native velocity   u = M (v - v_O)          in blocks per second
    and back          r = r_O + M^T n'         where n' = n - A
                      v = v_O + M^T u

For craft in flight the astronomical state is the truth and the native position is derived from it. Conversion back to astronomical values happens only on the server, from server-owned native positions. Changing a region's origin, or moving an object to another region, changes native coordinates and never changes any object's astronomical state. That sentence is a decision that the prototypes must honour.

The following are hypotheses, each to be written with its tester and refutation.

H1 (REGION-01): region axes do not rotate, so the mapping above holds, there are no Coriolis terms, the stars stand still and the planet moves past the windows. Refuted if players cannot fly or meet comfortably this way.

H2 (REGION-01): `O(t)` is a coasting reference trajectory computed by the core each tick, not tied to any one craft. Refuted if craft drift out of usable space too fast, or if following one occupant's state proves simpler and as accurate. An anchored station region, where `O` is the station's own state, is DEPLOY-01's test.

H3 (REGION-01): the origin can be replaced ("recentred") without players noticing, by shifting every native position by `-M Δr_O` and velocity by `-M Δv_O` in one tick. Refuted by visible jumps, lost riders or disconnects.

H4 (REGION-01): setting positions from the server once per tick, with client interpolation, looks smooth at the relative speeds a region allows. Refuted by visible jitter.

H5 (REGION-01): many regions fit in one dimension at anchors far apart horizontally, and the height of at most 4064 blocks is enough for a region that is much wider than tall. Refuted if relative motion along ecliptic north leaves the region in ordinary play.

H6 (REGION-02): moving a craft and its occupants between regions, including across a restart, preserves identity and astronomical state exactly. Refuted by any duplicate, loss or jump.

H7 (REGION-02): a region has a UUID of its own that is never reused, although its anchor slot may be. Refuted if regions turn out not to need identity across restarts.

### Ship-local frame and attitude (decision)

Block positions within an assembled craft are integers `(i, j, k)` relative to an anchor block; block `(i, j, k)` occupies `i` to `i+1` and so on, and its centre adds 0.5. The axes are the native axes at the moment of assembly. Which block is the anchor is ASSY-02's choice, fixed while the craft stays assembled. The craft's astronomical state belongs to a reference point `p_ref` in this frame, set to the centre of mass at assembly.

Attitude is a unit quaternion `q` (Hamilton convention) that rotates ship-local vectors into astronomical axes. Name the components `w, x, y, z` wherever stored; Minecraft's math library JOML uses the same convention in the order `x, y, z, w`. A point `p` of the craft is at `r_craft + q(p - p_ref)`, and if the craft turns with angular velocity `Ω` (rad/s, astronomical axes), its velocity is `v_craft + Ω × q(p - p_ref)`. While H1 holds, a craft assembled in the space dimension starts with the rotation `M^T`, which is `(w, x, y, z) = (√½, √½, 0, 0)`, not the identity.

### Identity (decision)

Each persistent object (spacecraft, satellite, station) has a random version 4 UUID, assigned by the server when its record is created, never reused, and never derived from a Minecraft entity, block position, name or region. It survives unloading, restarts, region transfers and changes between flight and deployed forms, and docked craft each keep their own. A destroyed object's ID is retired. A Minecraft entity or block structure carries the ID as a representation of the record, and at most one interactive representation exists at a time. Players are identified by their Minecraft account UUID. Bodies have namespaced names (`spacemod:sun`, `spacemod:earth`, `spacemod:moon`); note that `spacemod` is a temporary mod ID and no save compatibility is promised across a rename (PLAT-02 R2). Whether a craft disassembled on the ground and assembled again keeps its ID is left to ASSY-02, within the rule that an ID is never given to a different object.

### Worked examples the record must include

Region mapping, Earth-centred: `r_O = (7000000, 0, 0)`, `v_O = (0, 7546.053290107542, 0)`, a craft at `r = (7000100, 50, 20)` with `v = (0, 7548.053290107542, -1)`, anchor `A = (10000, 128, 0)`. Then `n = (10100, 148, -50)` and `u = (0, -1, -2)` blocks per second, which is `(0, -0.05, -0.1)` per tick.

Attitude: with the quaternion above, ship-local +z maps to astronomical -Y, which `M` maps back to native +z.

Time: the first tick gives `t = 50000`; 30 days is `2592000000000`.


## Concrete Steps

Work in the node worktree, `.claude/worktrees/CORE-02-initial-coordinate-time-conventions`, on its branch `node/CORE-02-initial-coordinate-time-conventions`.

Milestone 1 checks the ground. Record the contract revision at the top of this plan. Read the task spec on `main` and the documents named in Context. If a mod build's sources jar is present, confirm the Surprises entries by searching the named methods; otherwise cite them as recorded here. The milestone is done when nothing in the Decision Log is contradicted. Commit as `CORE-02: record contract revision (M1)`.

Milestone 2 writes the record. Create `docs/decisions/CORE-02-coordinate-time-identity.md` from Plan of Work. Check the worked examples with a short throwaway script in `$TMPDIR` (never committed) that applies `M` and the quaternion and compares with the stated numbers; also check that converting to a region and back returns the input. Commit as `CORE-02: decision record (M2)`.

Milestone 3 connects it. In `docs/architecture.md`, section 5, link the record and note that the local-region entries remain hypotheses; in section 9 link it for astronomical time and identity. Then, for each of CORE-03, CORE-04, CORE-06, BODY-01, REND-04, REND-05 and REGION-01, read its "Done when" in `docs/roadmap.md` and list the frame, time and identity questions it must answer from the record. Fill any gap, or name the node that owns the open question. Commit the changes, then an empty commit `CORE-02: candidate C1` whose message gives the contract revision, where each of R1 to R8 is met, the checks run and their results, and the limitations.


## Validation and Acceptance

There are no tests to run because nothing executable changes. Acceptance is the requester's review. The record succeeds if a reader who has only that file can answer: where is a craft in native coordinates given its astronomical state and a region; what does the clock do under `/tick freeze`; which statements may REGION-01 overturn; and what identifies a craft after a restart. `git diff main --stat` must show changes only under `docs/`. `tools/harness/check-invariants CORE-02` must pass once the candidate is committed.


## Idempotence and Recovery

All steps edit documents and can be repeated. If a requirement in the task spec proves wrong or impossible, raise a numbered change request here, marked proposed in the form `docs/verification/README.md` section 2 gives, with the section, evidence and proposed wording, commit, and stop. A disagreement with a convention proposed in this plan is not a change request: decide it, and record why in the Decision Log. If it needs CORE-01's contract to change, that is a matter for the requester; stop and report it.


## Artifacts and Notes

    $ java -cp <core classes> spacemod.orbit.cli.PropagateCli --mu 1.32712440018e20 --r 149597870700,0,0 --v 0,29784.69,0 --dt 2678400
    "status":"SUCCESS" ... "accuracyGuaranteed":false


## Interfaces and Dependencies

No libraries, types or signatures are added. CORE-03 chooses the Java types that carry these conventions. CORE-02 depends on no other node; CORE-03, BODY-01, CORE-04, CORE-06, REND-04, REND-05 and REGION-01 depend on it.


Revision note (2026-12-14, implementation agent): recorded the contract revision, progress, Milestone 1 observations, implementation decisions and outcomes, and relabelled the local-region paragraph of Plan of Work to match the record (task spec R5). Where Plan of Work and the record differ in detail, the record is the deliverable.
