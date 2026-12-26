# PERSIST-01 acceptance suite

Freeze record and coverage: `docs/verification/PERSIST-01/suite.md`.

## Running

On a detached candidate with this suite's files restored. Restore only these two paths: the
candidate carries the current copies of other nodes' suites.

```sh
git restore --source=acceptance/PERSIST-01/v<n> -- acceptance/persist01 acceptance/PERSIST-01.MANIFEST.sha256
(cd acceptance && shasum -a 256 -c PERSIST-01.MANIFEST.sha256)
EARLIER=$(sh acceptance/persist01/build-earlier.sh | tail -1)
./gradlew -I acceptance/persist01/persist01.init.gradle :acceptance:persist01Test -Ppersist01.earlierJar="$EARLIER"
./gradlew build
./gradlew :mod:runGameTestServer
./gradlew :mod:runServer -PsmokeStop
```

A full run takes several minutes and starts many dedicated servers, one at a time, on ephemeral
localhost ports. Each server's game directory and console logs stay under
`acceptance/build/persist01/runs/<case>`. `--tests 'p01.<Class>'` runs part of the suite; only a
full run is a result.

## How it observes the mod

- The candidate's `mod.jar` is installed in `mods/` of an otherwise development-mapped dedicated
  server, started directly with the launch arguments of `:mod:runServer`.
- `harness/` is a second, test-only mod. Its console command `p01` runs commands with their output
  captured, connects mock players, and lists craft entities. A mock player is a real
  `ServerPlayer` on an embedded connection: `PlayerList.placeNewPlayer` loads its saved data, the
  server's connection list ticks it, and closing the connection disconnects it through the server's
  ordinary path. The login and configuration network phases are skipped.
- Seat clicks and pilot input are given to `SeatRequest.handle` and `PilotInput.handle`, the
  server-side validation of the messages a client sends. The harness also uses
  `CraftEntity.craftId`, `seatOf`, `occupant`, `pose` and `flightTelemetry`. If a candidate
  changes these signatures the harness is corrected and the suite re-frozen; that is not a failure
  of the candidate.
- Everything else is observed through commands, the universe file (read by the suite's own NBT
  code, `test/p01/Nbt.java`), the log and process exit.
- Expected orbital states come from `core`'s `Coast`, which R3 as replaced by CORE-14 names, with `BodyCatalog`'s
  gravitational parameters.

## Not covered

- A client: what is drawn, and client-side drift. The server's view of the player and the velocity
  packets sent to them are checked. The requester checks of the spec remain.
- A single-player world with damaged data (R8, "does not open").
- R10's unreadable fuel value: CTRL-01 states a rule only for a missing field and for zero.
- The infinite fuel of a craft newly created by `/summon`: the spec does not say what it starts with.
- A burn with the clock stopped at 2^62.
- A missing `DataVersion` in the universe file, and a gzip stream missing only its trailer: R9 does
  not clearly make either invalid.
