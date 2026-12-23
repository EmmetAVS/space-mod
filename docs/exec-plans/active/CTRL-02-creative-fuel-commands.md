# CTRL-02: Creative fuel commands

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds.

This document follows `PLANS.md` at the repository root and must be maintained in accordance with it. It implements roadmap node CTRL-02 (see `docs/roadmap.md`). The binding requirements are in the approved task spec `docs/tasks/CTRL-02-creative-fuel-commands.md`, which is authoritative over this plan. Where this plan and the spec disagree, the spec wins and this plan must be corrected.

## Purpose / Big Picture

After this change, an operator with permission level 2 can change a loaded craft's propellant from the chat. `/spacemod craft set <craft> fuel <kg>` sets the tank to an amount from 0 to 200 kg, `fuel full` fills it, and `infinite-fuel on` or `off` switches a mode in which burns do not drain the tank. With infinite fuel on, a long burn leaves the tank at the same amount and the craft keeps the same mass and acceleration, while the navigation panel's fuel row says `infinite fuel`. The setting survives save and reload and is shown to every connected client. A tester can see this by spawning a craft in orbit, burning past the 30 seconds a full tank allows, watching the fuel row fall, switching infinite fuel on, burning again, and seeing the row hold.

## Progress

- [x] (2026-12-23) Planning: read the roadmap row, `PLANS.md`, `CLAUDE.md`, the verification policy headings and section 5, and the CTRL-01 and UI-02 specs and code paths.
- [x] (2026-12-23) Planning: drafted the task spec `docs/tasks/CTRL-02-creative-fuel-commands.md` and this ExecPlan.
- [x] (2026-12-23) Requester approved the spec (`roadmap: approve CTRL-02 (planned)` on `main`).
- [x] (2026-12-23) Milestones 1 to 3 implemented together: commands, tank setters, infinite-fuel burn basis, persistence, synchronized flag, fuel-row marker, and tests in `FuelCommandGameTests` and `NavigationTextTest`.
- [x] (2026-12-23) `build`, `:mod:runGameTestServer` (55 of 55) and `:mod:runServer -PsmokeStop` passed; candidate C1 committed.
- [x] (2026-12-23) Requester check in a creative world (`:mod:runClient`, spec "Acceptance criteria"): the requester reported that it worked, on 056a30f.
- [x] (2026-12-23) Merged `main` (roadmap only), reran the validation commands and committed candidate C2.
- [ ] Acceptance.

## Surprises & Discoveries

- Observation: there is no `set` literal under `craft` yet. The only craft-wide subcommand groups are `spawn`, `list`, `remove`, `seat`, `unseat`, `move`, `spin`, `orbit` and `stop`, all registered in `CraftCommands.register`. `set` is new and does not collide with them.
  Evidence: `mod/src/main/java/spacemod/craft/CraftCommands.java` method `register`.

- Observation: the tank amount is `CraftEntity.fuelKg`, initialised to `PoweredStep.TANK_KG` (200). The burn path in `CraftEntity.burn` writes `fuelKg = state.propellant()` after CORE-06 returns and sets `engineEnabled = false` when the tank reaches zero. Any infinite-fuel mode must skip both writes, or it would drain the tank.
  Evidence: `mod/src/main/java/spacemod/craft/CraftEntity.java` around the `burn` method.

- Observation: CORE-06 cuts a burn when propellant is exhausted within the step, and `PoweredStep.advance` passes the tank amount as the propellant. A tank amount smaller than one tick's full-throttle propellant would cut the burn inside the tick. One tick is 50 ms of universe time (`TICK_MICROS`), and at full throttle the engine burns 20,000 N / 3,000 m/s = 6.67 kg/s, about 0.33 kg per tick. This is why the task spec carries a requester decision on the basis for small amounts.
  Evidence: `mod/src/main/java/spacemod/craft/PoweredStep.java` (`ENGINE = new Propulsion(1000, 20_000, 3000)`), and the constants in `CraftEntity`.

- Observation: the navigation fuel text is produced by `NavigationText.fuelText` from a `Fuel(kilograms, capacityKilograms)` record. Its unit test constructs `new Fuel(1240, 2000)`, so adding a component must keep the two-argument constructor.
  Evidence: `mod/src/test/java/spacemod/instruments/NavigationTextTest.java`.

- Observation: CORE-06 cannot hold the mass constant while consuming nothing. Its mass is dry mass plus propellant (`core/src/main/java/spacemod/flight/FlightPath.java`, `MassFlow` built from `Propulsion`), and `Propulsion` requires a positive exhaust velocity, so the only zero-flow case is throttle zero. Infinite fuel therefore has to control the propellant basis passed in, as decided below.
  Evidence: `core/src/main/java/spacemod/flight/Propulsion.java` (`requirePositive` on all three fields) and `FlightPath.java` lines near 207 and 223 (`dry + propellant`).

- Observation: the CORE-06 reference used by the existing flight tests is `FlightControlsGameTests.coreStep`, which builds `new FlightPath(mu, new Propulsion(1000, 20_000, 3000), …)`. The new tests should reuse that construction, and the spawn and orbit setup used by `OrbitGameTests`, which issues `spawn` and `orbit` commands through `s.ok(s.operator(), …)`.
  Evidence: `mod/src/main/java/spacemod/gametest/FlightControlsGameTests.java` line 428 and `OrbitGameTests.java` lines 53 to 64.

- Observation: synchronized flight readings are a `FlightTelemetry` record written into the orbit tag under the `Flight` key, and `CraftEntity.publishOrbit` only resets the entity data when the readings change. A new flag must be added to that record so that changes reach clients, and `publishOrbit` must run after each setter.
  Evidence: `mod/src/main/java/spacemod/craft/FlightTelemetry.java`, `CraftEntity.publishOrbit`.

- Observation: besides `publishOrbit`, two client-side places construct the changed records: `NavigationHud` builds `Fuel` from the readings, and `EffectCapture` builds a `FlightTelemetry`. The first must pass the flag or the panel would never show it; no GameTest covers the HUD itself, so only the requester's client check does.
  Evidence: `mod/src/main/java/spacemod/client/NavigationHud.java`, method `update`.

- Observation: a command cannot carry NaN, because Brigadier's number reader accepts only digits, signs and points. The non-finite cases tested are positive and negative infinity (a 400-digit number); the range check `!(kg >= 0 && kg <= capacity)` also refuses NaN.

- Observation: pilot input lapses after 500 ms, so a test that burns longer must keep sending input. The first run of `fuelInfiniteSwitchedOffDrainsToCutoff` failed for this reason with 0.667 kg left and the engine off.

- Observation: in the agent sandbox Gradle needs the workaround in `docs/exec-plans/completed/PLAT-02-mod-skeleton.md` (explicit `JAVA_HOME`, a worktree-local `.gradle-home`, proxy settings, pre-seeded Minecraft files, and `-x downloadAssets`).

## Decision Log

- Decision: the command grammar is `craft set <craft> fuel <kg>`, `craft set <craft> fuel full`, and `craft set <craft> infinite-fuel on|off`, built with Brigadier literals and arguments in `CraftCommands.register`, with `full` as a literal sibling of the `<kg>` argument. Each command body runs through `CraftCommands.execute` and selects the craft with `CraftCommands.find`.
  Rationale: the spec requires the same craft selection, permission check and refusal messages as the other craft commands. Reusing `execute` and `find` gives that for free and keeps one refusal path. The `full` literal and the numeric argument coexist in Brigadier because literals are matched first.
  Date/Author: 2026-12-23 / planner.

- Decision: the amount argument uses the existing `CraftCommands.number()` double argument, and the body refuses non-finite or out-of-range values with `the fuel must be a finite number from 0 to 200 kg`, using `CraftEntity`'s capacity constant `FlightTelemetry.CAPACITY_KG` (equal to `PoweredStep.TANK_KG`).
  Rationale: the number argument accepts infinities so that the command's own message is shown, as the other craft commands do. The spec fixes the range at 0 to capacity.
  Date/Author: 2026-12-23 / planner.

- Decision: setting an amount of zero while the engine is on switches the engine off, and setting any amount never switches it on. This is implemented in the setter by clearing `engineEnabled` and `thrusting` when the new amount is zero.
  Rationale: CTRL-01 R1 says an empty tank cannot be ignited, and the existing burn path already turns the engine off at zero. Leaving it on with an empty tank would break that invariant.
  Date/Author: 2026-12-23 / planner.

- Decision: infinite fuel is a boolean stored on `CraftEntity` beside `fuelKg`, default false, saved under the NBT key `CraftInfiniteFuel`, and read with a default of false when absent. Switching it on with an empty tank sets the tank to `PoweredStep.TANK_KG`.
  Rationale: the spec makes the flag a persisted craft property that loads off in old saves. A separate key keeps the existing `CraftFuel` key and its validation (`readFuel`) unchanged.
  Date/Author: 2026-12-23 / planner.

- Decision: in infinite-fuel mode, `CraftEntity.burn` still calls `PoweredStep.advance` with the tank amount as the propellant basis, but it does not write `state.propellant()` back to `fuelKg` and does not clear the engine on a zero result. The basis is `max(fuelKg, TICK_PROPELLANT_KG)` where `TICK_PROPELLANT_KG` is the full-throttle propellant of one tick (about 0.333 kg), so that CORE-06 never cuts a whole tick on a tiny amount. The stored amount never changes.
  Rationale: the spec requires burns to go through CORE-06, the tank not to drain, and the mass and acceleration to stay constant. CORE-06 does not expose a zero-flow mode and this node must not change it. Using the stored amount as the basis makes the mass the same as the tank reading at every tick. The `max` raises the basis only for amounts below one tick's consumption (spec R3 states this rule and the alternatives rejected). CORE-06 has no zero-flow mode, so this is the smallest deviation available without changing a finished node.
  Date/Author: 2026-12-23 / planner.

- Decision: `PoweredStep` gets one new constant, `TICK_PROPELLANT_KG`, derived from its existing `ENGINE` values and the 50 ms tick, rather than a second copy of the engine numbers.
  Rationale: keeps the engine's numbers in one place. The constant is package-private and documented as one tick at full throttle.
  Date/Author: 2026-12-23 / planner.

- Decision: the flag is carried in `FlightTelemetry` as a new record component `infiniteFuel`, written with the other readings and read back by `fromOrbitTag` with a default of false. `FlightTelemetry` stays the only record of the synchronized readings.
  Rationale: the spec requires every client to see the flag, and the navigation panel already reads `FlightTelemetry` through `CraftEntity.flightTelemetry()`. Adding a record component is the smallest change, and the implementer must update the construction sites (`CraftEntity.publishOrbit` and any test that calls the canonical constructor).
  Date/Author: 2026-12-23 / planner.

- Decision: `Fuel` gets a third record component `boolean infinite`, with the existing two-argument constructor kept as a delegating constructor that passes false. `NavigationText.fuelText` appends `, infinite fuel` when the flag is set, and leaves the existing text unchanged otherwise.
  Rationale: the spec asks that the instruments show infinite fuel. Keeping the two-argument constructor avoids editing the existing formatter test. The panel takes the flag from the same telemetry as the amount, so server and client show the same text.
  Date/Author: 2026-12-23 / planner.

- Decision: setting fuel or the flag does not reset pilot input, engine latch or throttle, and it does not touch the orbit. The setters only change the tank or the flag, call `publishOrbit`, and leave the orbit anchor unchanged.
  Rationale: the spec says the settings change no orbit by themselves and that the pilot's controls are reset only by the rules in CTRL-01 R1. `publishOrbit` compares the anchor, so an unchanged anchor is not resent as a new orbit.
  Date/Author: 2026-12-23 / planner.

- Decision: no tests are added for thrust, exhaust velocity or dry mass. They are not settable here (spec scope).
  Rationale: the roadmap says they are derived from the build by CRAFT-02 and CRAFT-03.
  Date/Author: 2026-12-23 / planner.

- Decision: the two tank setters are package-private rather than public as first planned, because only `CraftCommands`, in the same package, calls them and the tests go through the commands. `setFuelKg` also turns -0.0 into 0.0 so the fuel row never reads "-0".
  Date/Author: 2026-12-23 / implementer.

## Outcomes & Retrospective

Candidate C1 implements the spec's R1 to R5 as far as development tests show. Model tier: standard. The planned design held without change. The requester ran the creative-world client check and reported that it worked. Candidate C2 is the same code with `main` merged.

## Context and Orientation

The mod is a NeoForge Minecraft mod. Its simulation core is in the `core` Gradle module and has no Minecraft dependency. The mod itself is the `mod` module, in `mod/src/main/java/spacemod/`. Everything below is in `mod/` unless a path says otherwise. Run all commands from the repository root.

The craft is a `CraftEntity` (`mod/src/main/java/spacemod/craft/CraftEntity.java`), a server entity that flies an orbit. Its propellant is `fuelKg`, a double in kilograms, initialised to `PoweredStep.TANK_KG` (200 kg). The tank capacity is `FlightTelemetry.CAPACITY_KG`, which is set to the same 200. The engine is `engineEnabled`, the throttle is `throttle` from 0 to 1, and `thrusting` says whether the last step fired. The pilot's input enters through `acceptPilotInput`, and `tickFlight` runs each craft interval. `tickFlight` calls `burn` only when the engine is enabled and throttle is above zero.

`burn` finds the orbit's state at the start of the interval, then calls `PoweredStep.advance`, a thin adapter in `mod/src/main/java/spacemod/craft/PoweredStep.java` that calls the CORE-06 `FlightPath` class in the `core` module. It passes the tank amount as the initial propellant. CORE-06 returns either a success with a new state, whose propellant is the amount left, or a failure. On success the current code stores the new orbit and sets `fuelKg` to the propellant left. CORE-06 cuts thrust when the propellant runs out inside the step. A craft interval is 50 ms of universe time, the constant `TICK_MICROS` in `CraftEntity`.

Commands are in `mod/src/main/java/spacemod/craft/CraftCommands.java`. Its `register` method builds the `/spacemod craft …` tree. `execute` checks permission level 2 (`Commands.LEVEL_GAMEMASTERS`) and turns a `Refused` exception into a `Refused: …` failure message. `find` selects a loaded craft by an ID prefix, with the existing messages for no match and for several matches. `OrbitCommands` in the same package adds the `craft orbit` subtree and is a model for how a subtree is attached.

Synchronized readings are a `FlightTelemetry` record in `mod/src/main/java/spacemod/craft/FlightTelemetry.java`. `CraftEntity.publishOrbit` writes it into the orbit tag, which the entity data carries to every client. The client reads it back through `CraftEntity.flightTelemetry()`.

The navigation panel is in `mod/src/main/java/spacemod/instruments/`. `Fuel` is a record of the kilograms and capacity. `NavigationText.fuelText` formats it as `200 / 200 kg (100%)`. `NavigationPanel` and `NavigationReadout` build the rest of the panel. The panel's server-side game test reads the fuel row through `NavigationGameTests`, which builds a `Fuel` from the craft's telemetry around line 173.

Persistence is in `CraftEntity.addAdditionalSaveData` and `readAdditionalSaveData`. The fuel key is `CraftFuel`, and `readFuel` returns the saved value when it is between 0 and capacity, otherwise it logs a warning and treats the tank as empty. A missing key gives a full tank. The new flag uses its own key and a default of false.

GameTests are Minecraft game tests in `mod/src/main/java/spacemod/gametest/`. Existing ones to follow are `FlightControlsGameTests.java`, which covers pilot input and burns, `CraftGameTests.java`, which covers the permission and argument refusals (`permissionAndArgumentRefusals`), and `NavigationGameTests.java`. The helpers are in `TestSupport.java` and `SpaceTestLevel.java`. Read them before writing new tests so the new class uses the same setup and check helpers.

Vocabulary. A GameTest is a test that runs inside a Minecraft test world under `./gradlew :mod:runGameTestServer`. The "tank" is the propellant amount, not the engine. "Infinite fuel" is a mode in which burns use the tank amount as their propellant basis but never write the consumed propellant back, so the amount and therefore the mass do not change. "Propellant basis" is the number passed to CORE-06 as the starting propellant. A "tick" is one craft interval of 50 ms.

## Plan of Work

Milestone 1 adds the commands and the tank setter. In `CraftCommands.register`, add a `set` literal next to the existing `spin` and `orbit` branches. Under it, attach `craftArgument()` with two children: a `fuel` literal with a `full` literal child and a `kg` argument child built from `number()`, and an `infinite-fuel` literal with `on` and `off` children. Each leaf calls `execute` with a static method in `CraftCommands`. Implement `setFuel(context, Double)` and `setInfiniteFuel(context, boolean)` as private static methods in `CraftCommands` in the same style as `stop` and `spin`: call `find`, validate, call one setter on the craft, return the report string. Validation for `fuel` rejects non-finite values and values outside `[0, FlightTelemetry.CAPACITY_KG]` with the message in the spec. The `full` case passes the capacity. The `infinite-fuel` case passes a boolean and never refuses.

In `CraftEntity`, add `void setFuelKg(double kg)`. It stores the value, and if the value is zero it clears `engineEnabled` and `thrusting`, then calls `publishOrbit()`. It does not touch the orbit, the pilot, the throttle or the steering. Add a `void setInfiniteFuel(boolean on)` in the same file. When switching on, if `fuelKg` is zero it sets `fuelKg` to `PoweredStep.TANK_KG`. It stores the flag and calls `publishOrbit()`. Milestone 1 does not yet change `burn`, so the flag has no effect on burns in this milestone; a GameTest may only check the setting, not the burn. Add GameTests in a new class `mod/src/main/java/spacemod/gametest/FuelCommandGameTests.java` that spawn a craft in orbit as `OrbitGameTests` does, run the setting commands through `Commands` or directly through the public setters, and check the refusal messages through the same `refused` helper `CraftGameTests` uses. Register the class the same way the existing game test classes are registered (follow `CraftGameTests`).

Milestone 2 makes infinite fuel real. In `PoweredStep`, add a package-private constant `TICK_PROPELLANT_KG` equal to the engine's maximum thrust divided by its exhaust velocity times the tick length in seconds, that is `20_000 / 3_000.0 * 0.05`, and document it as one tick at full throttle. In `CraftEntity.burn`, when `infiniteFuel` is true, compute the basis as `Math.max(fuelKg, PoweredStep.TICK_PROPELLANT_KG)`, pass that to `PoweredStep.advance` in place of `fuelKg`, and on success update the orbit and keep `thrusting` as now, but do not assign `fuelKg` and do not clear `engineEnabled` on a zero result. When the flag is false, keep the existing code path exactly. Keep the failure branches the same. In `addAdditionalSaveData`, write `CraftInfiniteFuel` as a boolean; in `readAdditionalSaveData`, read it with `tag.getBoolean` and a missing key gives false. In `FlightTelemetry`, add the `infiniteFuel` record component, write it as the boolean `Infinite` under the `Flight` compound, read it with `getBoolean`, and update every construction site. In `CraftEntity.publishOrbit`, pass `infiniteFuel` when building the readings, and make sure the comparison with `publishedFlight` includes it, which the record's equality already does. Add GameTests for: a full-throttle burn longer than 30 seconds with infinite fuel on leaves `fuelKg` at the same value and the orbit advances in the expected direction; switching infinite fuel off during a burn keeps the amount and later burns drain it until the engine cuts off at zero; switching on with an empty tank fills it to 200; and a save-and-reload round trip keeps the flag and amount, while a saved compound without `CraftInfiniteFuel` loads with the flag off. To check mass and acceleration remain constant during the long burn, compare the orbit with a reference computed through `PoweredStep.advance` with the same basis for the same interval, as `FlightControlsGameTests` compares with CORE-06.

Milestone 3 updates the instruments and runs validation. In `Fuel`, add a third component `boolean infinite` and a second constructor `Fuel(double kilograms, double capacityKilograms)` that delegates with false. In `NavigationText.fuelText`, when the flag is set, append `, infinite fuel` to the existing string. Update `NavigationGameTests` (around line 173) to pass the telemetry's flag. Add a unit test to `NavigationTextTest` for the infinite text and keep the existing assertions. Add a GameTest that reads the fuel row for a craft with infinite fuel on and checks the marker, and one with it off checks the unchanged text. Then run the full validation commands in the next section and commit the candidate.

## Concrete Steps

Work in the node worktree, `/Users/aarush/dev/space-mod/.claude/worktrees/CTRL-02-creative-fuel-commands`, on branch `node/CTRL-02-creative-fuel-commands`. Each milestone ends with a commit whose message begins `CTRL-02:` and states the milestone.

Before writing code, read `docs/tasks/CTRL-02-creative-fuel-commands.md`, `docs/tasks/CTRL-01-basic-flight-controls.md` (R1 and R3 especially), and the existing `CraftGameTests.java`, `FlightControlsGameTests.java` and `TestSupport.java`. Also read `mod/src/main/java/spacemod/craft/CraftEntity.java` in full around `acceptPilotInput`, `tickFlight` and `burn`.

Run the mod's unit tests with `./gradlew :mod:test` from the repository root. Expect them to pass before any change; record the count in `Progress` when you first run it.

Run the game tests with `./gradlew :mod:runGameTestServer` from the repository root. The output lists each test and ends with a summary; expect all tests to pass, and the new `FuelCommandGameTests` cases to appear by name.

Run the full build with `./gradlew build` and the smoke run with `./gradlew :mod:runServer -PsmokeStop`. Both must exit with status 0.

To check the command tree by hand, start the test client with `./gradlew :mod:runClient`, which is the creative-world check in the spec, and run the commands listed there.

## Validation and Acceptance

The change is accepted when the requester's check in the spec passes in a creative world and the three validation commands pass. Concretely, in a creative world with cheats, an operator running `/spacemod craft set <id> fuel 100` sees `Set fuel of craft <id> to 100 kg` or a similar success line, and the navigation fuel row reads `100 / 200 kg (50%)`. Running `/spacemod craft set <id> fuel 250` prints `Refused: the fuel must be a finite number from 0 to 200 kg` and the row does not change. A player below permission level 2 running any `craft set` command sees `Refused: craft commands need permission level 2`. With `infinite-fuel on`, a burn longer than thirty seconds at full throttle leaves the row's amount unchanged and the row reads `…, infinite fuel`; with `infinite-fuel off` the amount drains again. Each of these is covered by a GameTest as listed in Milestones 1 and 2, and the GameTest names must match the cases.

Before implementation, the new GameTests must fail: the `set` command does not exist, so the commands are refused as unknown. After Milestone 1 the setting and refusal tests pass; after Milestone 2 the burn, switching and reload tests pass; after Milestone 3 the instrument tests pass. Report any test that fails rather than working around it.

## Idempotence and Recovery

The steps are repeatable. Re-running `./gradlew build` or the game test task rebuilds the mod and creates no persistent state outside the Gradle build and the test worlds, which the game test server creates fresh. A failed milestone can be retried by reverting its commit with a new commit, never by rewriting history on the node branch. If the infinite-fuel basis change in `CraftEntity.burn` causes any existing `FLY-01`, `CTRL-01` or `UI-02` game test to fail when the flag is off, stop, undo that change, and record the failure in `Surprises & Discoveries`: the flag-off path must match the current code exactly.

## Artifacts and Notes

Expected chat output for the refusal, as a short transcript the reader can compare with:

    > /spacemod craft set a1b2 fuel 250
    Refused: the fuel must be a finite number from 0 to 200 kg
    > /spacemod craft set a1b2 infinite-fuel on
    Craft a1b2 infinite fuel on

The exact success wording is the implementer's choice, as long as it names the craft by its short ID and the setting. Keep the wording consistent with the other craft commands, which use phrases such as `Craft <id> stopped`.

## Interfaces and Dependencies

No new libraries. The work uses the existing Brigadier command builders already imported in `CraftCommands`, NeoForge's entity data and NBT APIs already used by `CraftEntity`, and the `core` module's CORE-06 `FlightPath`, `Burn` and `Propulsion` classes through `PoweredStep`.

At the end of Milestone 1, these must exist: `CraftCommands` gains a private static method for each `set` form, and `CraftEntity` gains package-private `setFuelKg(double kg)` and `setInfiniteFuel(boolean on)`.

At the end of Milestone 2, `PoweredStep` gains `static final double TICK_PROPELLANT_KG`. `CraftEntity` gains a `private boolean infiniteFuel` field, and `FlightTelemetry` gains the record component `boolean infiniteFuel`, read and written under the NBT key `Infinite`. The save key for the flag on the craft is `CraftInfiniteFuel`.

At the end of Milestone 3, `mod/src/main/java/spacemod/instruments/Fuel.java` has the record `Fuel(double kilograms, double capacityKilograms, boolean infinite)` and the two-argument constructor, and `NavigationText.fuelText` appends the marker.

Dependencies: CTRL-01 (done) provides the tank, engine, pilot and reading structures this node extends. UI-02 (done) provides the fuel row and its formatter. CORE-06 (done) provides the burn; this node does not change it.

Revision 2026-12-23 (implementer): recorded progress, discoveries and the setter visibility decision for candidate C1.
