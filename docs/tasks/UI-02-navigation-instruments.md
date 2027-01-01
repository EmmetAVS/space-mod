# UI-02: Minimal navigation instruments

> **Superseded in part by [UI-06](UI-06-navigation-screen.md), in force once that node is `done`:** R1, third and fourth bullets, in the panel's compact and minimised sizes (the craft's ID; no key binding); R2, in the panel's compact and minimised sizes.

Roadmap node: **UI-02** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for UI-02 ("the HUD values agree with the core's orbit for the piloted craft (game test plus review)") and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`

Only its §1 (units), §2 (universe time), §3 (astronomical frames and coasting states) and §5 (native Minecraft coordinates are not astronomical coordinates) bear on this node.

## Objective

FLY-01 lets an operator place a craft in orbit and read the numbers with the `/spacemod craft orbit <id> info` command, which prints into chat once. This node gives the player who is aboard the numbers continuously: a compact panel, drawn on the normal game HUD, with the craft's altitude, speed, apoapsis, periapsis, orbital period, fuel status and astronomical position, computed from the same core orbit and world clock that drive the sky. After this node a player seated in a craft can watch the readings change as the craft coasts, and see that the instrument panel and the core agree.

The second half of the objective is negative and is a requirement: the panel is not a debug readout of Minecraft coordinates. Its position line is the craft's astronomical position in its central body's frame. Nothing shown on it is the craft's or the player's Minecraft `x`, `y` or `z`.

## Terms

- **Panel** (or HUD): the overlay drawn over the game, with no screen, mouse or input of its own.
- **Piloted craft:** the craft the player is sitting in, in any seat, pilot or passenger.
- **Universe time `t`:** the world's astronomical clock, a count of microseconds, as CORE-02 §2 defines it.
- **Display time:** the universe time the client draws astronomical things at. FLY-01's sky already uses it; it follows the server's clock to within 0.25 s and stands still when the clock does.
- **Astronomical state:** the craft's position (m) and velocity (m/s) in its central body's frame at `t` (CORE-02 §3).
- **Orbit:** the unpowered two-body motion of that state about the craft's central body, as FLY-01's commands place it and the core computes it.
- **Osculating orbit:** the two-body orbit through the craft's state at one instant. Its periapsis, apoapsis and period are the ones the `info` command reports.
- **Altitude:** the distance from the central body's centre to the craft, minus the catalog's mean radius of that body, in km. It is a distance above the mean surface, not the distance above any terrain.

## Requirements

### R1. When the panel is shown

- In `spacemod:space`, while the player is seated in a craft (any seat), the panel is drawn in the top-left corner of the game HUD, with a small margin, in every camera view and at every GUI scale.
- It is not drawn in any other dimension, when the player is not seated, when the vanilla HUD is hidden (F1), or while the vanilla debug screen is shown (F3). It returns when those conditions end.
- It names the craft it belongs to by that craft's 8-character ID, so that two craft in view are not confused.
- It takes no input, has no key binding of its own, does not pause the game and does not move the mouse.
- If the client has not yet received the world clock, the panel is not drawn. It must not show readings computed for an unknown time. If the client has no orbit for the craft, which includes the moment before the orbit data has reached it, the not-in-orbit state of R4 applies rather than nothing at all.

### R2. What the panel shows

For the piloted craft, at the display time, the panel shows each of the following, labelled and with its unit. The value is computed from the craft's astronomical state and its central body's catalog constants. Each "Agreement required" tolerance applies to the value the panel computes, before it is rounded for display (R2.2).

| Reading | Value | Agreement required |
| --- | --- | --- |
| Central body | The orbit's central body, named (`Earth`, `Moon` or `Sun`). | The craft's orbit's body. |
| Altitude | `|r| − R`, km, where `r` is the astronomical position and `R` the body's mean radius. | Within 1 m of the core's value. |
| Speed | `|v|`, m/s. | Within 0.001 m/s. |
| Periapsis | The osculating orbit's periapsis distance minus `R`, km. | Within 1 m. |
| Apoapsis | The osculating orbit's apoapsis distance minus `R`, km. | Within 1 m. |
| Period | `2π √(a³/μ)` for the osculating orbit's semi-major axis `a`, in seconds. | Within 0.01 s. |
| Fuel | `not modelled` while the craft has no propellant model (R2.4). | The exact words. |
| Astronomical position | The three components of `r` in the central body's astronomical frame (CORE-02 §3), in km, each labelled `X`, `Y` or `Z`. | Each within 1 m. |

R2.1. The central body's name is shown with the position and the altitudes, so that the frame and the surface they refer to are unambiguous.

R2.2. Display resolution is at least: altitude and apsides to 0.1 km, speed to 0.1 m/s, period to 1 s, each position component to 0.1 km. Values are rounded for display only; they must not be shown as `-0.0`, and large values are grouped for reading.

R2.3. The panel contains no Minecraft coordinate and no value derived from one. In particular the position is the astronomical state's position, not the craft's or the player's position in the flight region or in native coordinates, and not the player's entity position. The panel never labels a value as a block coordinate.

R2.4. **Fuel.** The fuel row is part of the panel whenever orbit readings are shown. FLY-01's craft has no propellant model; CTRL-01 adds the placeholder craft's mass, thrust and fuel. Until then the row reads exactly `not modelled` and shows no number; it must not show an invented, zero or full value. When a propellant model exists, the same row shows the remaining propellant it provides, and its capacity if the model has one; UI-02's formatter already accepts an amount and a capacity and is tested with them, so filling in the value is all that is needed. The exact words then are for CTRL-01's spec to fix.

R2.5. The panel's readings agree with `/spacemod craft orbit <id> info` at the same universe time, within the display resolution and the display time's lag. With the game frozen long enough for the display time to settle, each displayed number agrees with `info` within the panel's displayed precision.

### R3. Where the numbers come from

- The readings are computed on the client from the orbit data the client already has for the craft (FLY-01 R5 synchronizes the orbit's anchor) and from the client's display time. The core's propagator and the catalog on the client are the same code as the server's.
- No new network message is introduced, and no server computation or round trip happens per tick or per frame for the panel.
- The panel is refreshed at least once per client tick, and it reads the same client display clock as the sky (FLY-01 R5), sampled once per tick. It follows `/tick sprint` and any other clock jump within 1 s and stands still within 0.5 s of a freeze. Since it is drawn from the display clock's latest value and the sky interpolates between frames, the two can differ by less than one tick; neither is a separate clock.
- The panel is display only. Nothing it computes or shows is saved or sent, and nothing on a client changes an orbit, an astronomical state or the clock.

### R4. When there is no orbit to show

- A piloted craft that is not orbiting: the panel still names the craft and says that it is not in orbit, and shows no orbit readings. This is deliberately visible after `/spacemod craft orbit <id> clear` and while a craft is being moved by the debug commands.
- A piloted craft whose orbit exists but whose state the core cannot compute at the display time: the panel names the craft and its central body and says that no orbit state is available, and shows no readings. It must not throw, log per frame, or fall back to another craft's orbit.
- Neither case changes anything; both are recomputed as the clock and the craft change.

### R5. Boundaries

- `core` is not changed.
- No third-party gameplay mod is needed. A dedicated server starts and runs without any client class.
- FLY-01's commands, including `info`, its sky, VEH-02's seating and cameras, PLAT-03's clock and SPACE-01's dimension behave as their specs require; the panel does not change them.
- The panel is not a replacement for `info`: no new values beyond R2, no targeting, no prediction.

## Acceptance criteria

The level is V0: the candidate's development tests and evidence, plus the requester's review. There is no independent suite.

Automated, on the candidate:

- `./gradlew build` passes, including unit tests, with no Minecraft classes loaded, of:
  - the readings for a 400 km circular Earth orbit, a 100 km circular Moon orbit and an eccentric Earth orbit, against values written out independently of the code under test, including the astronomical position;
  - the astronomical position being reported from the astronomical state, independent of any Minecraft position;
  - the panel's text: labels, units, one decimal place, grouping, no `-0.0`, period in hours, minutes and seconds, the exact fuel text when there is no propellant model, fuel text with a supplied amount and capacity, and the not-orbiting and no-state states;
  - the central body's display name and an unknown body's fallback.
- `./gradlew :mod:runGameTestServer` exits 0 with no failing test, and includes game tests in which a mock player is seated in a craft and the readings are taken from the synced orbit data, as a client would:
  - after `earth circular 400`, the readings equal the closed-form circular values at the clock's time, and the astronomical position differs from the craft's Minecraft position;
  - after an eccentric `earth state`, the periapsis, apoapsis and period equal the independently computed osculating values, and after the clock advances, altitude and speed have changed and match the core's state at the new time;
  - a craft that is not orbiting produces the not-orbiting panel, and a directly placed radial orbit (which the commands would refuse) produces the no-state panel rather than an exception;
  - `info` and the readings, at the same universe time, give the same numbers within display rounding.
- `./gradlew :mod:runServer -PsmokeStop` exits 0.

The candidate's message states the commands run and their results, what was not checked (an agent session cannot open a game window), and the exact commands for the requester to start the checks below. The panel itself has not been seen on screen until the requester's reviews are done; record their outcome in the ExecPlan.

Requester checks before accepting, in a creative world with cheats (`./gradlew :mod:runClient`). `<id>` is the ID the spawn command prints. Where a number is given, it is the rounded value the panel should show.

1. `/spacemod space enter @s`, `/spacemod craft spawn 0 64 20 0`, sit in the pilot seat. The panel is in the top-left corner and names `<id>`, and says that the craft is not in orbit. Get up: the panel is gone. Sit again: it is back.
2. `/tick freeze`, then `/spacemod craft orbit <id> earth circular 400`, and wait a second. The panel shows `Earth`, altitude 400.0 km, speed 7,672.6 m/s, periapsis 400.0 km, apoapsis 400.0 km, period 1h 32m 25s, fuel `not modelled`, and position 6,771.0 / 0.0 / 0.0 km. `/spacemod craft orbit <id> info` agrees with each number within the rounding.
3. `/tick sprint 27724` (a quarter orbit) and wait for it to finish. The position's X is within 0.5 km of 0.0 and its Y within 0.5 km of 6,771.0, and the other readings are unchanged. The craft and the player have not moved in Minecraft. `/tick sprint 27724` again: X is within 0.5 km of −6,771.0 and Y within 0.5 km of 0.0.
4. `/tick unfreeze` and watch for a few seconds: the position's digits advance steadily. `/tick freeze`: they stop. `/tick unfreeze`: they resume.
5. `/tick freeze` (the game has been running since check 4), then put the same craft in an eccentric orbit: `/spacemod craft orbit <id> earth state 6871008.8 0 0 0 9593.8586 0`. The panel shows altitude 500.0 km, speed 9,593.9 m/s, periapsis 500.0 km, apoapsis 20,000.0 km and period 5h 55m 25s, and position 6,871.0 / 0.0 / 0.0 km. `/spacemod craft orbit <id> info` agrees. `/tick sprint 2000` and wait: the altitude and speed have changed, and `info` agrees with the new values.
6. While still frozen, `/spacemod craft spawn 60 64 20 0` and put the new craft `<id2>` in `moon circular 100`. Seat yourself in `<id2>` (`/spacemod craft seat @s <id2> 0`). The panel shows `Moon`, altitude 100.0 km, speed 1,633.5 m/s, position 1,837.4 / 0.0 / 0.0 km and period 1h 57m 47s.
7. `/spacemod craft orbit <id2> clear` while seated: the panel says that the craft is not in orbit and shows no readings. `/spacemod craft orbit <id> info` still works and still shows the Earth orbit. `/tick unfreeze` when these checks are done.
8. F1 hides the panel and F1 restores it. F3 shows the vanilla debug screen and the panel is not drawn over it.
9. Stand up in the space dimension, away from every seat: no panel. `/spacemod space leave @s`: no panel in the overworld.
10. Look at the whole panel: it contains no Minecraft `x`, `y` or `z` of the craft or the player. The only coordinates are the labelled `X`, `Y`, `Z` of the astronomical position, and they are not the craft's block position.
11. With a dedicated server and two clients: player A in the pilot seat and player B in a passenger seat of A's craft see the same readings; B seated in a second craft on a Moon orbit sees the Moon and that craft's numbers. Passenger and pilot panels are the same.

## Out of scope

- Fuel consumption, mass, thrust, engines, throttle, and any engine, attitude or tank reading (CTRL-01; CRAFT-02 and CRAFT-03 later). This node only reserves the fuel row.
- A map view, a manoeuvre planner, target or encounter readouts, time to an apsis or an event, alarms, and warp state (UI-03, CORE-07, CORE-08, TIME-02 to TIME-04, ORB-01).
- Configuration: units, layout, size, position, colour themes, key bindings, and translations. Labels are English, like the debug commands.
- Body-fixed latitude and longitude, ground tracks and surface position (BODY-02; CORE-02 defines no latitude or longitude).
- Instruments for any craft the player is not seated in, for other players, or for entities of other mods.
- A high-precision or copyable readout; `info` stays the debug tool.
- Compatibility with HUD or minimap mods beyond not crashing.

## Known limitations accepted by this spec

- The fuel row reads `not modelled` until CTRL-01 supplies a propellant model. A DEMO-2 run needs both nodes.
- While the clock runs, the panel is about 0.1 s behind the server's clock and refreshed 20 times a second; after a freeze it settles onto the server's own value within about three client ticks. Its position's last displayed digit changes every tick at orbital speed. It is an instrument, not a measurement tool.
- The panel appears only while seated, so a player standing next to a craft sees nothing. The sky's craft association (FLY-01 R5) does not extend to the panel.
- The readings depend on the orbit data that has reached the client. In the tick or two before it arrives, the panel shows the not-in-orbit state rather than the previous craft's numbers.
- The position is a body-centred vector, not a place on a map; a latitude and longitude would need BODY-02.
- The panel is a fixed top-left overlay. It may cover part of the view in a narrow window; F1 hides it.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-15 | First version. | Planning. |
