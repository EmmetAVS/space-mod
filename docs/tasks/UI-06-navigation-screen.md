# UI-06: Navigation computer screen and tracking of several targets

Roadmap node: **UI-06** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V0

Requirements in this document are binding. They tighten the roadmap's "Done when" for UI-06 and do not loosen it, with one reading that the requester approves with this spec: "every marker carries a name label" is met by a channel number and colour on every marker, a list on the same screen that names each number, and the name itself on the primary target's marker and on the marker the pilot looks at (R7).

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`

Only its §1 (units), §2 (universe time), §3 (astronomical frames) and §5 (native Minecraft coordinates are not astronomical coordinates) bear on this node.

## Supersedes

In the orbit panel's full size, the statements of UI-02, CTRL-01 and CTRL-02 listed here hold as before.

- `docs/tasks/UI-05-target-display.md`: R1, second bullet (what a contact row shows)
- `docs/tasks/UI-05-target-display.md`: R1, fourth bullet (a click chooses the one target; clear)
- `docs/tasks/UI-05-target-display.md`: R1, last bullet (each pilot has one target)
- `docs/tasks/UI-05-target-display.md`: R2
- `docs/tasks/UI-05-target-display.md`: R4
- `docs/tasks/UI-02-navigation-instruments.md`: R1, third and fourth bullets, in the panel's compact and minimised sizes (the craft's ID; no key binding)
- `docs/tasks/UI-02-navigation-instruments.md`: R2, in the panel's compact and minimised sizes
- `docs/tasks/CTRL-01-basic-flight-controls.md`: R4, second paragraph, first two sentences, in the panel's compact and minimised sizes
- `docs/tasks/CTRL-02-creative-fuel-commands.md`: R5, in the panel's compact and minimised sizes

## Objective

A pilot tracks several craft and players at once, tells them apart at a glance, and sees where each is, how far and how fast it is closing. The navigation computer looks and reads like a spacecraft instrument with a radar, and the in-flight displays can be made small when the pilot wants the view.

## Terms

UI-05's **pilot**, **orbiting craft**, **floating player**, **separation**, **distance** and **closing speed** keep their meaning. In addition:

- **Contact:** anything UI-05 R1 lists: every orbiting craft but the pilot's own, and every floating player.
- **Tracked:** a contact the pilot has marked. Each tracked contact has a **channel**, a number from 1 to 8 with a colour.
- **Primary:** the one tracked contact the pilot is flying against.
- **Selected:** the contact whose details the computer shows. Selecting changes nothing else.
- **Computer:** the navigation computer screen.
- **Orbit panel:** UI-02's panel, top left. **Tracking panel:** the list of tracked contacts, top right.
- **Name:** `Craft` and its 8-character ID, or the player's name. The in-flight displays leave out the word `Craft`.

## Requirements

### R1. Tracking

- A pilot can track up to 8 contacts at once, and untrack each of them alone or all at once.
- A contact that becomes tracked takes the lowest free channel. It keeps that channel, whatever happens to the others, until it stops being tracked.
- With 8 tracked, marking another changes nothing, and the computer shows that all 8 are in use.
- While anything is tracked, exactly one tracked contact is the primary. The first one marked is. The pilot can make any contact the primary; an untracked one becomes tracked first, if a channel is free. When the primary stops being tracked, the tracked contact with the lowest channel becomes primary.
- The server holds what each pilot tracks and refuses what UI-05 does not let them target. It is kept while the pilot is connected, alive and in space (standing up and sitting down again shows it again) and is not saved across a restart of the server.

### R2. A tracked contact that is gone

"Gone" is as in UI-05 R4. Within 1 s of a tracked contact being gone it stops being tracked, whether or not the pilot is in their seat, and it is not restored if the thing returns. The tracking panel, in every size, then shows its channel number and name marked LOST for 5 s and removes the line. The 5 s count only while the panel is visible, so a loss while the pilot is out of the seat, has the HUD hidden or has the computer open is shown afterwards. A line not yet shown is dropped when the pilot disconnects, dies or leaves space. The panel stays up for this when nothing else is tracked. No chat message is sent. Standing up, a transfer between regions and a region being moved are not being gone.

### R3. The computer: contacts and choosing

- It opens and closes as UI-05 R1 says (the same key, default `]`, and Escape; only for a pilot of an orbiting craft; it does not pause; it closes itself when the player may no longer have it open).
- It shows the pilot's craft's name, the list of contacts, a radar (R5), the selected contact's details (R4), how many of the 8 channels are in use and how many contacts there are, and **sort**, **clear all** and **close** buttons.
- Each row shows whether the contact is tracked (its channel number in its colour, or an empty box), its name, its distance and its closing speed. With no contacts it says so.
- Clicking a row selects that contact. Clicking the box or number marks or unmarks it. The details offer **mark** or **unmark**, and **primary**.
- The list's order is UI-05's: nearest first on opening, unchanged until **sort**, new contacts at the end. A longer list scrolls. A name too long for its column is cut short visibly; the details show it whole.
- While open, its contacts and values follow the server within 0.5 s.
- It has a place for a second view, labelled for the map (UI-03), shown as unavailable.

### R4. The selected contact's details

Name, distance, closing speed, **relative speed** (the size of the velocity of the contact relative to the pilot's craft), and its direction relative to the craft: **bearing** (the angle from the nose in the craft's nose–right plane, 0° to 180°, left or right), **elevation** (the angle above or below that plane, 0° to 90°, up or down) and **off nose** (the angle between the nose and the contact, 0° to 180°). Above 85° of elevation the bearing is not shown. Beside them a small aim indicator shows which way to turn for the **primary**: its centre is dead ahead, its inner ring 90° off the nose, its edge behind.

Relative speed is within 0.01 m/s of the server's states; angles are within 0.1° of those worked out from the separation and the craft's attitude as the client draws it. No value is prediction: nothing about the future is shown.

### R5. The radar

- It shows the contacts around the pilot's craft in the craft's own frame: the craft's nose is at the far side, its right on the right, and the display turns with the craft's attitude (pitch, yaw and roll). The viewpoint is above and behind the craft.
- A round plane stands for the craft's nose–right plane, with the half ahead told from the half behind, and the pilot's craft at its centre shown with its nose and top.
- A contact is drawn in its true direction from the craft, farther from the centre the farther it is. A line from the plane shows how far it is above (solid) or below (broken) the plane.
- Tracked contacts carry their channel number and colour. The primary is also bracketed, joined to the centre, and shows its elevation. A selected contact that is not primary is marked differently from the primary. Untracked contacts are small symbols on the plane that point up or down by whether they are above or below it.
- Contacts drawn at nearly the same place stay findable: tracked ones keep all their numbers, and clicking there again selects the next one. Clicking a symbol selects that contact.
- Ranges: **all**, **1 km**, **10 km** and **100 km** as buttons; the mouse wheel over the radar also steps through 100 m, 300 m, 3 km and 30 km. **All** spaces distances logarithmically out to 100,000 km; the others are linear. The range and its scale are written on the radar, and distance rings are labelled. A contact beyond the range is drawn hollow at the edge in its direction.

### R6. Distances and speeds

Wherever the computer, the tracking panel and the markers show them:

- distance: whole metres below 10 km (`347 m`, `5,200 m`), one decimal from 10 km to below 100 km (`41.0 km`), whole kilometres from 100 km (`7,130 km`);
- closing speed: one decimal, `+` closing, `-` receding, `0.0` without a sign;
- units are shown, and no value is shown as `-0.0`.

The radar's ring and range labels are not bound by this.

### R7. In flight

Shown to the pilot only, in the pilot seat of an orbiting craft, while something is tracked (the tracking panel also while it has a LOST line, R2); not with the HUD hidden (F1) or the debug screen open (F3). Markers and edge pointers are also not drawn while any screen is open, chat included. Both first and third person.

- **Markers.** Each tracked contact has a hollow diamond at its direction from the camera, in its channel's colour, visible through the craft's own hull. The primary's is larger and bracketed.
- **Labels.** Each marker has a label with its channel number and distance. The primary's also has its name and closing speed. Another's also has its name while the crosshair is on or within 16 GUI pixels of its marker. Markers close together share one label with a line for each, the primary first.
- **Edge pointers.** A contact outside the view or behind has, instead, a pointer at the screen's edge that points the way to turn to within 22.5°, with its channel number and distance beside it (the primary also its name).
- **Layout.** At window sizes of 378×270 GUI pixels and larger, with 8 tracked, no label or pointer covers another, a marker, a panel or the hotbar. Where a smaller screen leaves no room, the primary's is placed first. A label stays on the same side of its marker while that place stays free.
- **Tracking panel.** Top right: the number in use of 8, and a row per tracked contact with its number, name and distance, the primary's row set apart and also showing closing speed. LOST lines (R2) are told apart from the rows of tracked contacts and are not counted in the number in use. It does not cover the orbit panel.
- Untracked contacts are not drawn over the world.

UI-05 R3 (agreement with the authoritative state, delay, and markers on what is drawn) holds for every tracked contact.

### R8. Sizes of the in-flight panels

- One key binding, **instrument size** (default `[`), listed under the mod's category and rebindable, steps the in-flight panels through **compact**, **minimised** and **full**, and back to compact. It works while the player sits in a craft in space with no screen open, in any seat. Markers, labels and edge pointers are not affected.
- It starts compact, and the client remembers the choice after a restart of the game.
- **Orbit panel, compact:** the body and orbit title; altitude, speed, apoapsis, periapsis, period, fuel remaining (`infinite` while infinite fuel is on) and, for the pilot, the throttle and engine state. Values and precision as UI-02 and CTRL-01 define them.
- **Orbit panel, minimised:** altitude and speed on one line, and for the pilot a second line with throttle and engine state only while the engine is on.
- **Orbit panel, full:** UI-02's panel with everything it shows now.
- Where there is no orbit or state, every size says so as UI-02 R4 requires.
- **Tracking panel:** compact and full are the same (R7); minimised is one line with the primary's number, distance and closing speed, with any LOST lines (R2) beside it.
- Compact and minimised panels do not cover the crosshair at window sizes of 320×240 GUI pixels and larger.

### R9. Appearance and themes

- The computer is a flat, pixel-drawn instrument in the manner of the mockups in `docs/exec-plans/active/UI-06-mockups/`: dark ground, thin borders, small corner marks, one restrained accent, no gradients or glows. The mockups show the intent; where they and this spec differ, this spec holds.
- The whole computer is visible and usable at every window size and GUI scale. Where the window is at least 427×240 pixels it is drawn at a whole-number multiple of its own 427×240 grid, so that lines and text are sharp.
- The computer, the tracking panel, the orbit panel and the markers take every colour from one theme, a data file that a resource pack can replace. A client setting names the theme in use, so that more can be added without changing code. A missing or unreadable theme falls back to the default one, with one line in the log and no crash.
- Colour is never the only thing that tells channels apart: the number goes with it.
- The default theme, which is the colour scheme the roadmap asks the requester to approve:

| Use | Colour |
| --- | --- |
| Screen ground | `#080F19` |
| Panels | `#111E2D` |
| Selected row | `#203B50` |
| Accent (title, active button, primary's row) | `#8DE4ED` |
| Text | `#E2EAF0` |
| Secondary text | `#91A5B8` |
| Borders | `#22344A` |
| Radar rings and far edge | `#365671` |
| Radar near edge | `#83BED3` |
| Channels 1 to 8 | `#E5AD6A`, `#6CC9DF`, `#C06F95`, `#7CB09E`, `#DDD58E`, `#A394DA`, `#C0604D`, `#D3D9DF` |

### R10. Boundaries

- The displays change nothing in the world: no orbit, state, clock or saved world data. `core` is not changed.
- No prediction (closest approach, time to reach, future path), planning or automatic control: UI-03 and ORB-01. No beacons, detection rules, sharing between players or computer block: ORB-01.
- No map: UI-03. No radar during flight.
- No third-party mod is needed. A dedicated server starts without client classes.
- What UI-02, UI-05, FLY-01, CTRL-01, CTRL-02 and REGION-04 require still holds, except as listed under Supersedes.

## Acceptance criteria

V0: the candidate's development tests and evidence, plus the requester's check. There is no independent suite. No step is expected to take the machine over an hour.

On the candidate:

- `./gradlew build` passes, with unit tests of: channel and primary rules (R1); the formats of R6 at their boundaries; bearing, elevation and off nose for known attitudes; where the radar puts contacts for each range, above, below, behind and beyond range; label and pointer layout for 8 tracked contacts at 378×270 and 427×240 with nothing overlapping, and steady as the view sweeps (R7); the panel sizes and what each shows (R8); how long a LOST line stays, counting only while the panel is visible (R2); the default theme's file against R9's table, and the fallback.
- `./gradlew :mod:runGameTestServer` passes, with game tests for: marking several, unmarking, the ninth, the primary passing on; what a client may not mark; values for several tracked contacts against the authoritative states (UI-05 R3), near, beyond loaded chunks, about another body and floating; each way of being gone that a test server can produce, each telling the pilot's client once and sending no chat message (R2); the set kept across standing up.
- `./gradlew :mod:runServer -PsmokeStop` exits 0.
- A session `sessions/UI-06` runs headless with exit 0. In it the session tool's own panel does not cover the displays.

Requester check, with two players in windows (`tools/session/session run UI-06`, about 15 minutes). Player A pilots, player B is nearby, and the session puts more craft about:

1. A presses `]`. The screen looks like the mockups. A marks several contacts, unmarks each, tries a ninth, changes the primary, uses the ranges and the wheel, and reads the details.
2. A turns the craft and opens the computer again: the radar has turned with it.
3. In flight, with several tracked near and far: every marker can be told apart, labels are readable against stars and against Earth and do not jump or pile up, edge pointers lead to their contacts, and the tracking panel agrees.
4. `[` steps through the three sizes; nothing important is covered in compact or minimised.
5. F1, F3, chat and the computer hide the markers; B leaving removes only B, with one LOST line on the tracking panel that goes after a few seconds, and no chat message.
6. Then, outside the session (`./gradlew :mod:runClient`): the size chosen with `[` is still chosen after closing and reopening the game.

## Known limitations accepted by this spec

- Names of markers other than the primary are read from the tracking panel, or by looking at the marker. In the minimised size only looking at the marker gives them.
- Eight colours cannot all be far apart, especially with colour-blindness: the closest two channels are told apart by number.
- The **all** range squeezes far distances together; it shows direction well and distance roughly. Beyond 100,000 km is drawn at the edge.
- In a window under 427×240 pixels the computer is shrunk and its text is not sharp. Below 378×270 GUI pixels labels may overlap.
- What is tracked is lost when the server restarts.
- UI-05's limitations on who can be found and on markers showing through planets stand.

## Change requests

### CR-1: a lost contact is shown on the HUD instead of in chat

- Requirement: R2
- Cause: R2 required a chat message, carried over from UI-05 R4. It worked as specified in candidate C1, but the requester, trying it in the game, found chat a poor way to be told and asked for a note on the HUD that goes away after a few seconds.
- Where the cause is: this spec's R2 (node UI-06), and `docs/tasks/UI-05-target-display.md` R4, which this spec already supersedes.
- Fix at the source: this is the fix. The server tells the client which contact was lost in place of sending chat, the tracking panel draws it, and the game tests and `sessions/UI-06` check that in place of the chat line.
- Inherited by: none

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-31 | First version. | Planning, with the design settled with the requester on mockups. |
| 2026-12-31 | CR-1: R2 shows a lost contact on the tracking panel in place of a chat message; R7, R8 and the acceptance criteria follow. | The requester found the chat message a poor way to be told after trying candidate C1. |
