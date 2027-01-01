# UI-05: Navigation computer and target display

> **Superseded in part by [UI-06](UI-06-navigation-screen.md), in force once that node is `done`:** R1, second bullet (what a contact row shows); R1, fourth bullet (a click chooses the one target; clear); R1, last bullet (each pilot has one target); R2; R4.

Roadmap node: **UI-05** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for UI-05 and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`

Only its §1 (units), §2 (universe time), §3 (astronomical frames) and §5 (native Minecraft coordinates are not astronomical coordinates) bear on this node.

## Objective

A pilot looks up the other craft and floating players on a navigation computer, chooses one, and then sees which way it is, how far it is and how fast the two are closing, whether it is beside them or thousands of kilometres away.

## Terms

- **Pilot:** the player in seat 0 of a craft, which is **their craft** here.
- **Orbiting craft:** a craft that has an orbit, in `spacemod:space`. It has an astronomical state whether or not it is loaded.
- **Floating player:** a connected, living, non-spectator player in `spacemod:space` who is in a flight region and in no craft seat, so that the server has an astronomical state for them (REGION-04).
- **Target:** what the pilot has chosen: one orbiting craft other than their own, or one floating player other than themselves.
- **Separation:** the target's astronomical position minus that of the pilot's craft (its centre), at one instant of universe time, both in the frame of the same body. For a floating player it is the position the server holds for them.
- **Distance:** the length of the separation.
- **Closing speed:** the rate at which the distance is shrinking, from the two astronomical velocities at that instant. It is positive while they approach and negative while they draw apart.

## Requirements

### R1. The navigation computer: choosing

- One key binding, **navigation computer** (default `]`), listed in Minecraft's controls screen under the mod's category and rebindable, opens a screen for the pilot while their craft is orbiting. From anyone else, and at any other time, it does nothing. The key and Escape close the screen. It does not pause the game.
- The screen lists the **contacts**: every orbiting craft but the pilot's own, and every floating player, at any distance and about any central body. Each row has the name (`Craft` and its 8-character ID, or the player's name), the type, the distance and the closing speed. With no contacts it says so.
- The list is ordered nearest first when the screen is opened. The order does not change under the pointer: a **sort** button orders it again, a new contact is added at the end, and one that is gone leaves. A list longer than the screen scrolls.
- Clicking a row makes that contact the target, and the screen shows which one is the target. A **clear** button removes the target.
- While the screen is open, its contacts and values follow the server within 0.5 s.
- The screen closes by itself when the player stops being a pilot who may open it.
- The server decides who receives contacts and what may be targeted; a client cannot choose what this requirement does not allow.
- Each pilot has their own target. It is kept while they are connected, alive and in space: standing up and sitting down again as a pilot shows it again. It is not saved across a restart of the server.

### R2. What the pilot sees

Only the pilot sees the display, only while they sit in the pilot seat of an orbiting craft and have a target. It is not drawn when the HUD is hidden (F1) or the debug screen is open (F3).

- **Panel:** names the target (`Craft` and its 8-character ID, or the player's name), the distance and the closing speed. It does not cover the UI-02 panel, which is unchanged.
- **Marker** (not drawn while a screen is open): drawn over the world at the target's direction from the camera, visible through the craft's own hull, with the distance beside it. When that direction is outside the view or behind the camera, a pointer at the screen's edge shows which way to turn.
- Distance is shown to at least 1 m below 10 km and 0.1 km above; closing speed to at least 0.1 m/s, with a word or sign that tells closing from receding. Units are shown. No value is shown as `-0.0`.
- Both work in first and third person.

### R3. Agreement with the authoritative state

- The separation that the marker, the panel and the contact list are computed from agrees with the server's states of the two at the same universe time: distance within 0.1 m, closing speed within 0.01 m/s, direction within 0.01°.
- While the clock runs, the marker and panel are at most 0.25 s behind the server. With the game frozen and the display settled, the shown numbers are the server's to the shown precision.
- Near the target: when the pilot's client draws the target, the marker is on what it draws. Otherwise the marker's direction is within 1° of the direction of the separation.
- The display works the same whether or not the target is loaded on the server or the pilot's client.

### R4. A target that is gone

The target is **gone** when it is no longer a contact (R1): a craft that was removed or destroyed or has no orbit state; a player who left the server or space, died, became a spectator, took a seat or stopped being in a flight region. It is also gone when the pilot sits in the target craft.

Within 1 s of that, the pilot gets one chat message that names the target and says it is no longer available, and the target is cleared, so the panel and marker disappear. This happens whether or not the pilot is in their seat at the time. It is not repeated, and the target is not restored if the thing returns.

A player who stands up from a craft, transfers between regions or is moved with a region has not gone.

### R5. Boundaries

- The display changes nothing: no orbit, state, clock or saved data.
- No prediction (closest approach, time to reach, future path), planning, velocity markers or automatic control: UI-03 and ORB-01.
- No detection rules (beacons, sensors, range, line of sight), no item or block for the computer, and no programming of it (IND-03, IND-04). The computer is built into every craft for now.
- `core` is not changed. No third-party mod is needed. A dedicated server starts without client classes.
- What UI-02, FLY-01, CTRL-01 and REGION-04 require still holds.

## Acceptance criteria

V0: the candidate's development tests and evidence, plus the requester's check. There is no independent suite. No step is expected to take the machine over an hour.

On the candidate:

- `./gradlew build` passes, with unit tests of distance and closing speed (approaching, receding, sideways, zero separation), of the panel's text, and of where the marker goes for a direction ahead, outside each edge and behind.
- `./gradlew :mod:runGameTestServer` passes, with game tests that compare what the server would send the pilot with values worked out from the authoritative states (R3) for: a craft near by; a craft beyond loaded chunks with nobody there; a craft about another body; a floating player near and far. They also cover: who receives contacts and may choose (R1); the contents of the list with several contacts; and every way of being gone in R4 that a test server can produce, including that a transfer does not count.
- `./gradlew :mod:runServer -PsmokeStop` exits 0.
- A session `sessions/UI-05` runs headless with exit 0.

Requester check, with two players in windows (`tools/session/session run UI-05`, about 10 minutes). Player A pilots; player B is the target:

1. A presses `]`: the list shows B's craft, 40 m ahead and closing at 2.0 m/s. A clicks it and closes the screen: the panel names it, the marker is on it and the distance falls.
2. B's craft is put 5 km away and then on a distant orbit, beyond anything drawn: the panel still gives distance and closing speed, and the marker or edge pointer leads the view toward it (in the 5 km case, B's side agrees where A is relative to it).
3. B gets up and floats: B is in the list by name and can be chosen, near and after A's craft is put far from B.
4. B leaves the server: A is told once, and the display disappears.
5. F1 and F3 hide it; standing up hides it; sitting down again shows it. The UI-02 panel is as before.

## Known limitations accepted by this spec

- Any pilot can find any floating player or orbiting craft at any distance. There is no sensor range, line of sight or permission. The requester intends later rules: players share beacons that broadcast their position, and a craft with a detection component can also find what it can see without a beacon.
- A craft that is not orbiting, and a player who is in no flight region, cannot be chosen.
- The list has no search or filter. A map view belongs to UI-03.
- The marker is shown even when a planet is in the way.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-31 | First version. | Planning. |
