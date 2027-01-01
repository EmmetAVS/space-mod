# CTRL-02: Creative fuel commands

> **Superseded in part by [UI-06](UI-06-navigation-screen.md), in force once that node is `done`:** R5, in the panel's compact and minimised sizes.

> **Superseded in part by [PERSIST-01](PERSIST-01-persistent-universe-state.md), in force once that node is `done`:** R1, "a prefix of a loaded craft's ID".

Roadmap node: **CTRL-02** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

## Contract documents

- `docs/tasks/CTRL-01-basic-flight-controls.md`: R1 (controls and authority), R3 (propulsion, tank and persistence) and R4 (shared readings) define the tank, the burn and the sync that this node extends. The placeholder tank is 200 kg; the engine uses CORE-06 through `PoweredStep`.
- `docs/tasks/UI-02-navigation-instruments.md`: defines the fuel row and its formatter that this node changes.
- `docs/tasks/CORE-06-initial-powered-flight.md`: R1–R4 define the powered-flight model. This node does not change CORE-06.

## Objective

An operator with permission level 2 can set a loaded craft's propellant amount, fill its tank in one step, and switch an infinite-fuel mode on or off. With infinite fuel on, the craft burns as usual but its tank does not drain, so its mass and acceleration stay the same while the engine runs. The commands add no thrust, exhaust velocity or dry-mass setting: those come from the build later (CRAFT-02 and CRAFT-03).

## Requirements

### R1. Commands and authority

The commands sit under `/spacemod craft set <craft> …` and have three forms:

| Command | Effect |
| --- | --- |
| `/spacemod craft set <craft> fuel <kg>` | Sets the tank to `<kg>` kilograms. |
| `/spacemod craft set <craft> fuel full` | Sets the tank to its capacity, 200 kg. |
| `/spacemod craft set <craft> infinite-fuel on` / `off` | Switches infinite fuel on or off. |

`<craft>` is selected the same way as the other craft commands: a prefix of a loaded craft's ID, through the existing `CraftCommands.find` path. The command needs permission level 2 and is refused with the same message as the other craft commands, `craft commands need permission level 2`, and unknown or ambiguous craft are refused with the existing messages. Refused commands change nothing. Each command reports success in the same style as the other craft commands and names the craft by its short ID.

`<kg>` must be a finite number from 0 to the tank capacity inclusive. Any other amount, including negative, infinite, not-a-number, and above capacity, is refused with a message that names the allowed range, `the fuel must be a finite number from 0 to 200 kg`. The client sends only the command; the server applies it.

### R2. Setting the amount

Setting the amount changes only the tank. It does not change the craft's orbit, position, velocity, attitude, pilot, seats or throttle. A set amount takes effect at the next committed craft interval; it never retroactively alters an interval already committed.

Setting an amount of zero while the engine is on switches the engine off, because an empty tank cannot keep the engine lit (CTRL-01 R1). Setting a nonzero amount never switches the engine on. Setting `fuel full` behaves like `fuel 200`.

### R3. Infinite fuel

Infinite fuel is a flag stored with the craft, off by default. Switching it on with an empty tank fills the tank to capacity, 200 kg. Switching it on with a nonzero tank keeps the amount. Switching it off keeps the current amount, which then drains normally under CTRL-01 R3.

While infinite fuel is on, a burn still goes through CORE-06 with the same thrust, exhaust velocity and throttle, and the same steering, but the tank amount is not reduced by the propellant consumed. Each burn uses the tank amount as its propellant basis, so the craft's mass during the burn and its acceleration are the same at every tick, and the engine never cuts off for lack of propellant. Setting the flag does not change the engine's on/off state, the throttle or the orbit. Switching the flag on fills an empty tank as described above; it does not otherwise refill. An amount of zero set while the flag is on leaves the tank empty and the engine off, and the engine cannot be lit until a nonzero amount is set, as with any empty tank under CTRL-01 R1.

A tank amount smaller than the propellant one tick would consume at full throttle, about 0.33 kg (20,000 N divided by 3,000 m/s, times 0.05 s), cannot cover a whole tick under CORE-06, which would cut the burn inside the tick. The rule is therefore: for a burn under infinite fuel, the propellant basis is the larger of the tank amount and one tick's full-throttle propellant. The stored amount is never changed by the burn. Above that threshold, which covers every amount a player is likely to set, mass equals the tank reading exactly. Below it, the mass used for the burn is at most 0.33 kg above the reading, under 0.03 percent of the craft's mass, and the reading and the stored amount still agree.

This rule was chosen over the alternatives for these reasons. Refusing amounts below the threshold would contradict the roadmap's "Done when", which accepts every amount from 0 to capacity. Changing CORE-06 to support a zero-flow burn would widen a node that is accepted and out of scope, and CORE-06 has no such mode: its mass is always dry mass plus propellant, and its mass flow is throttle times maximum thrust divided by exhaust velocity.

### R4. Persistence and sync

The flag is saved with the craft's other fuel data and read back on load. A save without the flag loads with infinite fuel off. Existing saves load with the tank amount they already have. Reload restores the flag and the tank amount. The engine comes back off and the throttle at zero, as CTRL-01 R1 requires for a load, so a reload never restarts a burn.

The flag reaches every client through the same synchronized flight readings that carry the fuel amount (CTRL-01 R4), so a player who joins later receives it without waiting for the next burn. Every change of the amount or flag republishes those readings.

### R5. Instruments

The navigation panel's fuel row (UI-02) shows the infinite state. With infinite fuel on, the row reads the same figures followed by `, infinite fuel`, for example `200 / 200 kg (100%), infinite fuel`. With it off, the row keeps its current text. The panel reads the flag from the same synchronized readings as the fuel amount, so a client and the server show the same text.

## Acceptance criteria

V0: development tests, the candidate evidence and requester review. Run `./gradlew build`, `./gradlew :mod:runGameTestServer` and `./gradlew :mod:runServer -PsmokeStop`; all must pass.

- GameTests for the setting path: `fuel <kg>` at a valid amount, `fuel full`, and `infinite-fuel on` and `off` change exactly the stated state and nothing else (orbit, pilot, throttle and engine state where R2 and R3 say so).
- GameTests for refusal: a player below permission level 2 is refused with the craft-command message; an unknown craft, an ambiguous craft prefix, a negative amount, an amount above 200, and a non-finite amount are each refused with the stated message and leave the craft unchanged.
- A GameTest with the engine on and infinite fuel on: a long burn at full throttle, longer than the 30 s a full tank gives, leaves the tank amount unchanged and the craft's mass-dependent state consistent with a constant propellant basis (compare against CORE-06 using the same basis for the same interval).
- A GameTest that switches infinite fuel off during or after such a burn: the amount is kept, and subsequent burns drain it normally until the engine cuts off at zero.
- A GameTest that switches infinite fuel on with an empty tank: the tank becomes 200 kg.
- A save-and-reload GameTest: the flag and amount survive reload; a save without the flag loads with it off.
- Existing CTRL-01, UI-02 and FLY-01 GameTests and unit tests still pass. The UI-02 formatter keeps its current output when infinite fuel is off.

Requester check in a creative world with cheats (`./gradlew :mod:runClient`): as operator, run `/spacemod space enter @s`, `/spacemod craft spawn 0 64 20 180` and `/spacemod craft orbit <id> earth circular 400`, board seat 0, press `=` four times and `I`, and burn for 40 s. The panel's fuel row drops. Then run `/spacemod craft set <id> infinite-fuel on` and burn again: the row reads `… kg (…%), infinite fuel` and the amount holds. Run `/spacemod craft set <id> fuel 0` and confirm the engine goes off and `I` cannot re-light it. Run `/spacemod craft set <id> infinite-fuel on` once more, confirm the tank fills to `200 / 200 kg`, and save and reopen the world to confirm the flag and amount persist.

## Out of scope

Thrust, exhaust velocity and dry mass settings (CRAFT-02 and CRAFT-03 derive them from the build), refuelling by players, per-craft limits beyond the 0 to 200 kg range, a separate creative-only permission, client-side commands, and any change to CORE-06, PoweredStep's propulsion constants or the orbit model.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-23 | First version. | Define the operator fuel commands, infinite-fuel behaviour and V0 evidence for CTRL-02. |
