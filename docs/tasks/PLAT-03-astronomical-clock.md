# PLAT-03: Core in the mod and the astronomical clock

> **Superseded in part by [CORE-14](CORE-14-long-duration-coasting.md), in force once that node is `done`:** R4, for a clock that has reached its limit, as replaced by PERSIST-01.

> **Superseded in part by [PERSIST-01](PERSIST-01-persistent-universe-state.md), in force once that node is `done`:** R4, "The clock advances by exactly `50000` microseconds in each server tick in which game elements run", for a clock that has reached 2^53.

Roadmap node: **PLAT-03** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for PLAT-03 ("The clock advances with server ticks, is independent of the day/night cycle, and survives save and restart (game test)") and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`, §2 "Time and the authoritative clock". It defines the clock's unit, step, ownership and freeze behaviour, and this document refers to it for those rules.

## Objective

Make the mod use the `core` project, and give the world one authoritative astronomical clock. Later nodes (FLY-01, TIME-02, PERSIST-01) read the clock on the server to position craft and warp time. This node adds no gameplay, no client synchronisation and no warp.

## Requirements

### R1. Core embedded in the mod

The `mod` project depends on the `core` project, and the built mod jar carries the `core` classes, so that installing the mod alone is enough. The mod does not depend on any other mod. The mod still starts in a development client and a dedicated server, and PLAT-02's R4 to R6 still hold.

### R2. Clock type in core

`core` gains a Minecraft-free type in the package `spacemod.time` that holds universe time as a signed 64-bit count of microseconds (CORE-02 §2):

- it starts at `0`;
- it advances only by a positive step, and a step that would overflow is refused with an exception and leaves the value unchanged;
- one normal game tick is exactly `50000` microseconds, available as a constant;
- its value can be read and reconstructed from a `long`, so the mod can save and load it.

The type is the authority for the value. Any other class that needs the value reads it from this type.

### R3. One clock per world save

Each world save has exactly one clock, owned by the server. It lives with the overworld's saved data, is written to the world's data folder when the world is saved, and is loaded when the world loads. A new world starts at `0`. It is not stored per dimension.

### R4. Advancement rules

The clock advances by exactly `50000` microseconds in each server tick in which game elements run, which is the rule of CORE-02 §2 at normal rate. Specifically:

- a normal tick advances it once;
- `/tick freeze` stops it: no advance while frozen;
- `/tick step <n>` advances it once per stepped tick;
- `/time set`, `doDaylightCycle` and the day/night cycle do not change it, in either direction;
- stopping the server stops it.

Warp rates other than normal are out of scope. The clock must not be advanced by any path other than the server tick.

### R5. Persistence

The value is saved with the world and read back from the saved file when the world loads. It never decreases during a run. If a crash restores an older save, the clock goes back with the world (CORE-02 §2), and this is accepted.

### R6. Observability

The command `/spacemod clock` reports the current value in microseconds and in seconds (the `universe time`), and needs the same permission level as `/spacemod space` (`Commands.LEVEL_GAMEMASTERS`). The command only reads the clock. No command sets it.

### R7. Server authority

The clock is never sent to clients and is not used by any client code in this node. Clients may later receive it through other nodes' messages.

### R8. Core independence

The `core` classes added by this node import no game package. The existing boundary check (`./gradlew :core:check`) still passes.

## Acceptance criteria

The level is V0: the candidate's development tests and evidence, plus the requester's review. There is no independent suite.

- **Core unit tests** (`./gradlew :core:test`) cover R2: start at zero, advance by one tick, refuse a non-positive step, refuse overflow without change, and round-trip through the `long` value.
- **Boundary**: `./gradlew :core:check` passes; the evidence shows it failing when a game import is temporarily added to the new class, then passing again once removed (PLAT-02 R3 behaviour).
- **Embedding**: `./gradlew :mod:build` produces a jar containing `spacemod/time/UniverseClock.class` (the exact class name is the implementer's choice, within the `spacemod.time` package, and is recorded in the candidate), and `./gradlew :mod:runServer` starts and stops cleanly with exit code 0.
- **Game tests** (`./gradlew :mod:runGameTestServer`, which must exit 0 and report at least one completed test, as PLAT-02 R6 requires) cover:
  - the clock advances by `50000` microseconds per game tick, measured over a stated number of ticks;
  - changing day time (`/time set`) and turning off `doDaylightCycle` does not change the advance rate;
  - saving the world writes the clock to disk, and reading that file back into a fresh instance gives the same value (this is the game-test form of "survives save and restart", see "Interpretation" below).
- **Freeze and step** (R4): the implementer tries to cover `/tick freeze` and `/tick step` with a game test. If the game-test harness cannot run while the game is frozen, the candidate says so and gives the manual check in the requester's hands instead (run `./gradlew :mod:runServer`, `/tick freeze`, wait, `/spacemod clock`, then `/tick unfreeze`, and check the value did not change; then `/tick step 20` and check it rose by `1000000`). Such a fallback is listed as a limitation, not a pass.
- **Restart**: the requester checks it by hand with `./gradlew :mod:runServer`: note the value from `/spacemod clock`, stop with `stop`, start again, and check the value is at least as large and continues to rise. The candidate gives this exact procedure. An implementer that cannot run an interactive server says so and does not claim this check.
- Every development test passes on the candidate, and the candidate's commit message gives the commands and their results (roadmap "Done when" and the policy's evidence rule for V0).

### Interpretation

"Survives save and restart (game test)" is read as: a game test can prove the saved data is what a restart would read, by saving the world and reloading the saved file into a fresh object in the same run. A game test cannot stop and start the server, so the real restart is covered by the manual check above. The requester may reject this reading when approving the spec.

## Out of scope

- Client synchronisation of the clock, and any display in the HUD or sky (FLY-01, UI-02, REND-04's later work).
- Time warp, changing the step per tick, or any rate other than normal (TIME-02).
- Epoch conversions, calendar, the J2000 epoch offset, and frames (CORE-03).
- Craft, bodies, orbits or any astronomical state (FLY-01, BODY-01).
- Per-dimension clocks or any change to Minecraft's own day time.
- Renaming the mod ID or changing dependencies on other mods.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-15 | First version. | Planning. |
