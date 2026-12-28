# REGION-04 acceptance suite

Freeze record and coverage: `docs/verification/REGION-04/suite.md`.

## Running

On a detached candidate with this suite's files restored. Restore only these paths: the candidate
carries the current copies of other nodes' suites.

```sh
git restore --source=acceptance/REGION-04/v<n> -- acceptance/region04 acceptance/REGION-04.MANIFEST.sha256
(cd acceptance && shasum -a 256 -c REGION-04.MANIFEST.sha256)
EARLIER=$(sh acceptance/region04/build-earlier.sh | tail -1)
./gradlew -I acceptance/region04/region04.init.gradle :acceptance:region04Test -Pregion04.earlierJar="$EARLIER"
./gradlew build
./gradlew :mod:runGameTestServer
./gradlew :mod:runServer -PsmokeStop
```

In a sandbox that cannot lock `~/.gradle`, run the wrapper's cached Gradle directly with
`--offline --no-watch-fs`, a scratch `GRADLE_USER_HOME` and `GRADLE_RO_DEP_CACHE=~/.gradle/caches`.
`build-earlier.sh` takes the Gradle command in `GRADLE` (one path, so wrap the options in a script).

Keep the machine awake for a run (`caffeinate -is <command>` on macOS): servers time out across
a sleep. In a sandbox that cannot write the system's temporary directory, add
`-Djava.io.tmpdir=<writable directory>` to `JAVA_TOOL_OPTIONS`.

A full run starts many dedicated servers, one at a time, on ephemeral localhost ports. Each
server's game directory and console logs stay under `acceptance/build/region04/runs/<case>`.
`--tests 'r04.<Class>'` runs part of the suite; only a full run is a result.

## How it observes the mod

- The candidate's `mod.jar` is installed in `mods/` of a development-mapped dedicated server.
- `harness/` is a test-only mod. Its console command `r04` runs commands with their output
  captured, connects mock players, lists craft and other entities, changes the view distance and
  times server ticks.
- A mock player is a real `ServerPlayer` on an embedded connection. It asks for a view distance of
  32, so that the server's is the one in force, answers keep-alives, teleports and chunk batches,
  and records which entities it was told of and told to remove. While standing still it reports its
  position every 20 ticks, as a client does. It does **not** run client code:
  it does not react to any payload of the mod. If a candidate's server waits for such a reply, the
  harness is corrected and the suite re-frozen.
- Seat clicks and pilot input go to `SeatRequest.handle` and `PilotInput.handle`. The harness also
  uses `CraftEntity.craftId`, `seatOf`, `occupant`, `pose` and `flightTelemetry`. These are not
  contract.
- `/summon` refuses a place that is not loaded, so the harness itself creates items there, as a
  dispenser or another mod would, and has a player teleport and throw an item in one tick. It reports
  whether the chunk's entities were loaded, and a case fails if they were.
- A mock player can drive a boat (`helm`, `drive`): each tick the client's side moves it a step and reports
  the position, and packets take a chosen number of ticks each way. It learns of a transfer only when the
  server refuses its next packet and answers with Minecraft's vehicle packet. A real client that the mod
  tells sooner loses less. With `n` ticks each way this client loses `4n + 1` steps, and the cases allow
  `4n + 4`.
- `KindsTest` and `ThingsTest` print lines beginning `MEASURED`: how far a transfer moved each kind of
  thing, and how far a left shulker and a left item frame were from their places.
- `SeenTest` lets the game run and has the harness log, each tick, where an entity is and where a mock
  player's client has been told that it is. That is Minecraft's own packets and, where the mod's
  `ShiftMessage` has one, the place `told` from which the mod's client measures Minecraft's next step. That
  message is not contract. An implementation that tells it in another way would fail without a fault: read
  such a failure before reporting it.
- The harness runs its commands between two ticks. `StructureTest` also types a line at the server's console,
  which Minecraft runs within a tick, after entities have moved and before the universe clock does.
  Its `console` request hands the server's console several lines at once, which then run within one tick.
- Everything else is observed through commands, the universe file, the chunk files (both read by
  the suite's own NBT code), the log and process exit.
- Expected states come from `core`'s `Coast` (CORE-14), `BodyCatalog` and CORE-02's mapping, computed in
  `test/r04/Space.java`. The suite therefore compiles only on a candidate that contains CORE-14.
- Most cases run with the game frozen (`/tick freeze`, advanced with `/tick sprint`): universe
  time then stands still while transfers go on, as R4 requires, so positions and states can be
  compared exactly.

## Not covered

- A client beyond what it is told (`SeenTest`): what is drawn, the sky, keeping pace, and the floating player's velocity after a jump
  (the client applies it). That includes R5's limit when server ticks are late (CR-1): the offset it
  speaks of exists on the client only. The requester checks of the spec remain.
- Paintings and leash knots for longer than Minecraft leaves them in open space, about 5 s, and so not when
  left behind (R6). Item frames made with `Fixed:1b`, which last, are covered.
- A slow velocity of what Minecraft itself brakes or steers, for which R4 has an exception (CR-3).
- A left thing's velocity relative to its group, when it is a slow mob's (R6).
- R4 "the destination names its dimension": the spec assigns it to a development test and a
  reading of the candidate.
- A connected floating player who loses their state (R12).
- "Things link nothing" (R2), left things joining a group (R6, "may"), the vehicle a player rides
  (R6), a thing moved to another dimension, structures 40,000 blocks out.
- No block inside the hull of a craft that `orbit clear` parks (R8).
