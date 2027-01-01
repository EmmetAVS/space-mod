# UI-06: Navigation computer screen and tracking of several targets

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log` and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained as `PLANS.md` at the repository root requires. It implements roadmap node **UI-06** (`docs/roadmap.md`). The binding requirements are in `docs/tasks/UI-06-navigation-screen.md`, referred to here as "the spec"; where this plan and the spec differ, the spec holds. Verification level V0: development tests, a game session and the requester's check.

## Purpose / Big Picture

Today a pilot presses `]`, gets a plain list of other craft and floating players, picks one, and sees a card and one marker. After this change the same key opens a spacecraft instrument: a radar around the pilot's own craft beside the contact list, on which up to eight contacts can be tracked at once, each with its own number and colour, one of them the primary. In flight every tracked contact has a marker with its number and distance, a small list sits top right, and one key (`[`) shrinks the panels when the pilot wants the view. To see it working, run `tools/session/session run UI-06` with two players.

## Progress

- [x] (2026-12-31) Planning: design settled with the requester on mockups; spec and this plan written.
- [x] (2026-12-31) Milestone 1: pure logic in `spacemod/instruments` with unit tests.
- [x] (2026-12-31) Milestone 2: the server tracks several contacts; game tests.
- [x] (2026-12-31) Milestone 3: theme file and the computer screen. Not yet seen in a window.
- [x] (2026-12-31) Milestone 4: tracking panel, markers, labels, edge pointers, panel sizes. Not yet seen in a window.
- [x] (2026-12-31) Milestone 5: session `sessions/UI-06`, evidence, candidate commit.
- [x] (2026-12-31) Milestone 6: CR-1, the lost contact on the tracking panel; candidate C2. The line has not been seen in a window.
- [ ] Requester check in the game.

## Surprises & Discoveries

- Observation: UI-02's orbit panel covers the crosshair in the window the session tool opens. This is why the compact size is the default.
  Evidence: the window is 1512×1078 pixels at GUI scale 4, which is 378×270 GUI pixels, crosshair at (189, 135). The panel is 200×164 at (8, 8), so it reaches x = 208. A screenshot of a UI-05 run shows its right edge at pixel 831 against a centre of 756. In the default 854×480 window (427×240 GUI, centre x 213) it just misses.

- Observation: the computer cannot be used while steering. `client/craft/PilotKeys.java` steers only while no screen is open, so the computer is read while not turning and the in-flight displays are what the pilot turns by.

- Observation: Minecraft guarantees only 320×240 GUI pixels. The computer is laid out on 427×240, which does not fit the 378×270 of the session window at its GUI scale, so it draws at its own whole-number scale (3 there).

- Observation: the session tool draws its own panel at the top right, over where the tracking panel goes, and it can only be hidden together with the whole HUD (F1). UI-05 saw this. Milestone 5 moves it.
  Evidence: `tools/session/src/main/java/session/client/SessionClient.java`, `render`, translates to `graphics.guiWidth()` and draws leftwards from there.

- Observation: in a sandbox `./gradlew` needs `GRADLE_USER_HOME` on a writable copy of `~/.gradle`, and `-Djava.io.tmpdir` for `StarCatalogTest`; `tools/session/session` does the first itself.

- Observation: eight markers on one spot make a shared label about 106 pixels tall, which does not fit beside the full-size orbit panel at 378×270.
  Evidence: `MarkerLayoutTest` failed on the clustered scene until a label with no room was split into smaller ones.

- Observation: eight pointers that all lead one way leave no room for every label right beside its pointer.
  Evidence: the same test; labels now stack inwards when the places beside a pointer are taken.

- Observation: a headless session passes with its contacts in the wrong places. `CraftSetup.pair` moves its craft along astronomical Z, and a first draft of `Ui06` gave the other craft velocity along Y, which put them hundreds of kilometres off with every check still passing. Step 1 now checks where the contacts are.

- Observation: in a sandbox Gradle also needs `-Djava.net.preferIPv4Stack=true` to reach its own daemon, and `JAVA_HOME`.

## Decision Log

The first group was decided by the requester during planning, on mockups, and is in the spec. The rest are planning decisions the implementer may revise, recording why.

- Decision: one radar with a tilted round plane, height stems, numbered colour channels, a contact list and a details panel; no display modes, no projections to choose from.
  Rationale: requester chose it over six radar variants, a bearing scope, a range tape and a channel board, asking for a simple instrument rather than an over-engineered one.
  Date/Author: 2026-12-31, requester.

- Decision: compact orbit panel by default, with minimised and full sizes on one key.
  Rationale: requester asked for the displays to be minimisable; full keeps every UI-02 value, including the body-centred position.
  Date/Author: 2026-12-31, requester (minimisable, compact) and planner (three sizes, one key, default `[` beside the computer's `]`, which vanilla Minecraft does not bind).

- Decision: distances in whole kilometres from 100 km.
  Rationale: requester asked for consistent distances without needless decimals; this replaces UI-05's 0.1 km above 100 km.
  Date/Author: 2026-12-31, requester.

- Decision: markers other than the primary show number and distance; the name appears when looked at.
  Rationale: requester's direction for keeping eight markers readable. The roadmap row says every marker carries a name label; the spec states how it reads that.
  Date/Author: 2026-12-31, requester.

- Decision: the map and any picture of the surrounding planet belong to UI-03, and UI-06 only leaves the tab.
  Rationale: requester agreed the map deals with that kind of view.
  Date/Author: 2026-12-31, requester.

- Decision: one theme is one file of named colours, chosen by a client setting; no theme button on screen.
  Rationale: requester wants all instrument colours in one store that is easy to change and add to. A resource pack can replace the file without code.
  Date/Author: 2026-12-31, planner.

- Decision: the server holds the tracked set, as it holds UI-05's single target, and sends the values of all tracked contacts in one message each tick.
  Rationale: only the server has states for what is far; eight contacts are under 1 KB a tick. The contact list message stays as it is.
  Date/Author: 2026-12-31, planner.

- Decision: geometry, formats, tracking rules and label layout are plain Java in `spacemod/instruments`, and the client classes only draw what they return.
  Rationale: nothing can see the client in a headless run, so what can be wrong should be testable without a window.
  Date/Author: 2026-12-31, planner.

- Decision: evidence is one run of each check; no repeats.
  Rationale: nothing here fails intermittently; the unit tests show the geometry and layout directly.
  Date/Author: 2026-12-31, planner.

- Decision: UI-06 R4's tolerances apply to the values the displays are worked out from; the screen writes relative speed to 0.1 m/s and angles to whole degrees, as the mockups do.
  Rationale: UI-05 R3, which R7 carries over, bounds what the displays are computed from and holds shown numbers to the shown precision. The requester may ask for more digits.
  Date/Author: 2026-12-31, implementer.

- Decision: a label group with no room is split in halves; a pointer's label may be stacked up to five rows inwards.
  Rationale: R7 forbids covering from 378×270 up, and grouping is not something the spec requires to survive that.
  Date/Author: 2026-12-31, implementer.

- Decision: a click on the radar goes on to the next contact at that place, in channel order; clicking a channel number selects that contact.
  Rationale: an order that depended on what is selected would only ever swap between two.
  Date/Author: 2026-12-31, implementer.

- Decision: the computer extrapolates its values to the drawn frame as the markers do.
  Rationale: one set of numbers everywhere, and angles against the attitude as drawn (R4).
  Date/Author: 2026-12-31, implementer.

- Decision: CR-1 needs the same evidence as before, one run of each check; the LOST line's timing is unit tested and its look is the requester's step 5.
  Rationale: a headless run draws nothing.
  Date/Author: 2026-12-31, planner.

- Decision: CR-1's LOST line counts while no screen but chat is open; it has a message of its own (`ContactLost`), and `Targets.onLost` is what tests observe. In the minimised size the lines are stacked under the primary's.
  Rationale: other screens cover or blur the panel, so a line is never used up unseen; eight lines side by side would not fit a small window.
  Date/Author: 2026-12-31, implementer.

## Change requests

CR-1 (approved): a lost contact is shown on the HUD instead of in chat. Raised 2026-12-31 after the requester tried candidate C1; the requester decided the same day to take it. Its record and wording are in the spec (R2, "Change requests"). It is in force once `space-agent UI-06 approve` publishes the spec; Milestone 6 builds it.

## Outcomes & Retrospective

Built as planned; the screens and in-flight displays have not been seen in a window, which is the requester's check. `sessions/UI-05` uses UI-05's messages and no longer compiles against the mod; it stays as that node's record.

Not built, and worth a roadmap session: the requester would like the map to draw whatever the craft is near (planet, star, asteroid) with craft marked over it, as satellite trackers do (UI-03); and later to pick colours or names for particular craft and players, as waypoint mods allow (no node has it; ORB-01 is the nearest); and, also later, to rename a craft, or at least the name others see for it (no node has it either). The roadmap's UI-06 row says every marker carries a name label, which the spec reads as described there; a roadmap session may reword the row.

## Context and Orientation

The repository has two Gradle projects. `core/` is plain Java with the orbit mathematics and is not touched. `mod/` is the NeoForge 21.1 mod for Minecraft 1.21.1. Paths below are under `mod/src/main/java/spacemod/` unless they start with another top folder.

A "craft" is a spacecraft entity (`craft/CraftEntity.java`); its pilot sits in seat 0. `CraftEntity.pose(partialTick)` returns `craft/math/CraftPose`: its centre and a rotation (`craft/math/Quat`) from craft-local directions to Minecraft world directions. Confirm which local axes are nose, up and right from `craft/CraftDesign.java` and the pilot camera before writing the radar's geometry, and test it with a known attitude. "Native axes" are Minecraft's x, y, z in the space dimension; the server converts astronomical separations to them (`frames/NativeAxes`), so a separation can be rotated by the craft's rotation (conjugated) to get craft-relative components.

UI-05 built what this changes. `target/Contacts.java` answers what a player can know about (`of`, `find`); keep it. `target/Targets.java` holds one `Target` per pilot in `SELECTED`, checks requests, sends `TargetUpdate` every tick and `ContactList` every 5 ticks while the screen is open, and reports a lost target with the chat message "Target lost: <name> is no longer available". `target/ComputerRequest.java` is the client's message (OPEN, CLOSE, SELECT, CLEAR). `target/TargetUpdate.Content` carries the name, the universe time, and separation and relative velocity in native axes. `client/craft/ComputerKey.java` opens `client/NavigationComputerScreen.java`, a vanilla list with three buttons. `client/TargetHud.java` draws the target card and the marker: it keeps the projection matrix from `RenderLevelStageEvent`, extrapolates the separation to the drawn frame's time, and puts the marker on the drawn entity when there is one (keep this logic, per contact). `client/NavigationHud.java` draws UI-02's orbit panel, including the throttle line from `craft/FlightTelemetry`; `cardRight()` tells TargetHud where it ends. `instruments/` holds the testable text and geometry: `TargetText`, `TargetReadout`, `ScreenMarker`, `NavigationPanel`, `NavigationText`. Tests are in `mod/src/test/java/spacemod/instruments/` and game tests in `gametest/TargetGameTests.java`. Language keys are in `mod/src/main/resources/assets/spacemod/lang/en_us.json`. `SpaceMod.java` registers the server config.

The reference pictures are in `docs/exec-plans/active/UI-06-mockups/`: the computer with 7 and 24 contacts and when docking, and in-flight views (compact in orbit, at a crowded station and over a bright planet; minimised; full). The three scripts in its `source/` folder are the mockups' drawing code: `base.js` (colours, distance and closing formats, pixel shapes), `computer.js` and `hud.js`. They are reference only, never built or run, and give every coordinate, in GUI pixels, that this plan does not repeat. They are not production code: they fake contacts, and their fonts are 6 pixels a character where Minecraft's is proportional and at most about that.

## Plan of Work

### Milestone 1: logic that needs no game

In `instruments/`, add with tests, each test failing before its class exists:

A tracked set: up to eight entries, each an ID with a channel 0 to 7 (shown 1 to 8), and a primary. Operations: mark (lowest free channel; refused when full; first becomes primary), unmark (primary passes to the lowest channel left), make primary (marks first if needed), clear. This is spec R1.

Formats: change `TargetText.distance` to the spec's R6 (`< 10,000 m` whole metres; below 100,000 m one decimal in km; else whole km), and add closing as a signed number (`+1.8`, `-0.8`, `0.0`) with units added by the caller. Test the boundaries, including values that round across them.

Craft-relative direction: from a separation, a relative velocity and the craft's rotation, give bearing and side, elevation and up or down, off-nose angle and relative speed. Test with the craft level, yawed, pitched and rolled, and straight above (bearing not shown).

Radar projection: given the craft-relative direction `(right, up, ahead)` as a unit vector, a distance and a range, give the screen position of the contact, of its foot on the plane, and whether it is beyond range. The mockup's numbers: centre (102, 128), radius R = 85, view tilted with tau = 47°, so a point `(x, y, z)` in radius units goes to `(cx + x R, cy − (y cos tau + z sin tau) R)`. A contact is at its direction times `r`, where `r = zone + (1 − zone) × clamp(raw, 0, 1)`, `zone = 0.34` keeps the middle clear for the craft symbol, and `raw` is `distance / range` for a fixed range or `(log10(distance in m) − 1) / 7` for all (10 m to 100,000 km). Beyond range (`raw > 1`) it is drawn hollow. Rings are at half the range for a fixed range and at 100 m, 10 km and 1,000 km for all, labelled down to the lower left at bearing 210°. The wheel steps through 100 m, 300 m, 1, 3, 10, 30, 100 km and all.

Label layout: given the screen size, the rectangles to keep clear (panels, hotbar and the status bars above it, crosshair, markers), the markers and pointers with their label sizes, and the previous placements, return where each label and pointer goes. `hud.js` gives a working approach: markers within 22 pixels of each other share a label, primary first; candidate places are right, left, below and above the group, then the four diagonals, then the same pushed farther out; a thin leader line joins a label that had to go far; edge pointers start where the direction leaves a rectangle 10 pixels inside the screen and slide along the edge until clear of panels and at least 30 pixels apart. Add what the mockup lacks: try the previous place first, so labels do not hop. Test the mockup's three scenes (their coordinates are in `HUDS` in `hud.js`) at 378×270 and 427×240 for no overlaps, and sweep all markers a few pixels at a time, asserting that a label keeps its side while that place is free.

Panel size: an enum COMPACT, MINIMISED, FULL with `next()` in the order compact, minimised, full; and the text of the orbit panel for each size, extending `NavigationText` or beside it.

Theme: a record of named colours with a factory from a map of strings (`#RRGGBB` or `#AARRGGBB`) that falls back to the built-in default as a whole when anything is missing or unreadable. The default's values are the spec's R9 table, plus the ones the spec leaves to the design: radar grid spokes `#1C2E43`, plane ahead `#0F1D2D`, plane behind `#0A1421`, untracked symbols `#6D8094`, own craft `#C3CFD9`, label backing `#9E080F19`, marker edge `#05080C`, orbit panel ground `#D6111E2D`, tracking panel ground `#B8111E2D`.

### Milestone 2: the server tracks several

`target/Targets.java` holds a tracked set per pilot in place of one `Target`, with each entry's player flag and name. `ComputerRequest.Action` becomes OPEN, CLOSE, MARK, UNMARK, PRIMARY, CLEAR. `TargetUpdate` carries a list of (channel, content) and the primary's channel, sent every tick while anything is tracked and once empty when that stops. Lost contacts are handled one by one (with chat in C1; Milestone 6 replaces the chat). Keep the per-tick cost flat: `Contacts.find` per tracked entry, not `Contacts.of`. A client's request names only an ID; the server looks it up in `Contacts.of` as UI-05 does. The client's selection is its own and is not sent. Rewrite `gametest/TargetGameTests.java` for this, covering the cases the spec's acceptance lists, and keep its checks of values against authoritative states for each tracked contact.

### Milestone 3: theme and computer screen

Add `assets/spacemod/instrument_themes/default.json` and a client class that loads the theme the setting names through the resource manager, reloading with resources. Add a client config (`ModConfig.Type.CLIENT`, registered in `SpaceMod.java`; its class must not refer to client classes) with `theme` (default `spacemod:default`) and `instrumentSize` (default compact).

Rewrite `NavigationComputerScreen` to draw the instrument itself, following `computer.js`: header with title, craft name, TRACK and an unavailable "MAP offline"; range buttons; radar on the left (x 8 to 198); contact list on the right (x 202 to 420, ten rows of 12, columns box or number, CONTACT, DISTANCE with its unit after, CLOSE m/s, and a scrollbar); details panel below the list (y 159 to 216) with MARK or UNMARK, PRIMARY, DIST, CLOSE, REL, BRG, ELEV, OFF NOSE and the aim indicator; footer with "N of 8 tracked · M contacts", SORT, CLEAR ALL, CLOSE. Put the radar's drawing in its own client class. Draw the 427×240 layout at scale `s = floor(min(windowWidth/427, windowHeight/240))` in window pixels (a fraction if the window is smaller), centred, by scaling the pose by `s / guiScale` and converting mouse coordinates back. Keep UI-05's behaviour for order, sort, appearing and leaving contacts, closing and the key. Selection starts at the primary, or the nearest. A filled polygon or line has no vanilla helper: draw them as rows of one-pixel fills, as the mockup does.

### Milestone 4: in flight

Replace `TargetHud`'s card with the tracking panel (128 wide, top right; heading "TRACKING n/8"; a row per contact of number, short name cut to fit, distance; the primary's row lit with a second line "closing +1.8 m/s"), markers for every tracked contact (primary: hollow diamond of radius 6 with brackets at 11; others radius 3; dark edge under both), and labels and pointers from the layout of Milestone 1. A pointer is a pixel triangle turned to the nearest of eight directions. Give `NavigationHud` the three sizes: compact is about 118×89 with rows Alt, Speed, Ap, Pe, Period, Fuel, Throttle; minimised is one line, with the throttle line while the engine is on; full is today's card in theme colours. Add the key `key.spacemod.instrument_size` (default `[`, category `key.categories.spacemod`) with its language entry; it acts while the player sits in a craft in space with no screen open and saves the setting. Replace every colour constant in `NavigationHud`, `TargetHud` and the screen by the theme.

### Milestone 5: session and candidate

Add to the session tool a `session.json` key that puts its panel in another corner (`"panelCorner": "bottom-right"`; default unchanged), in `tools/session/src/main/java/session/client/SessionClient.java` (`render`), passed from `tools/session/launcher.py` with the other client settings, and document it in the table of `tools/session/README.md`. This is the smallest change that lets UI-06 be seen during its own check. Write `sessions/UI-06/` (`session.json` with PlayerA and PlayerB and that key; `src/ui06/Ui06.java`), following `sessions/UI-05` and `sessions/README.md`: B's craft near and closing, enough further craft by command for nine or more contacts at ranges from metres to another body, steps matching the spec's requester check 1 to 5, each with checks the headless run can make through the server (marking, primary, loss). `sessions/UI-05` is a record of UI-05 and uses the old messages; leave it unless something builds it.

### Milestone 6: a lost contact on the tracking panel (CR-1)

In `target/Targets.tick`, replace the chat message with a message to the pilot's client carrying the lost contact's channel, player flag, ID and server name, taken before `unmark`. It is a message of its own or a field of `TargetUpdate`; it must reach the client also when nothing is left tracked and when the pilot is not in their seat. Game tests log players in without the channel, so `send` skips them: give the tests something to observe (for example, what `tick` reported lost, before sending) and assert in the two places that compare chat in `gametest/TargetGameTests.java` that each loss is reported once and that no chat arrives.

On the client, keep the lost lines apart from `latest`, which the next update empties. Put their timing in a plain class in `instruments/`, with a unit test written first: a line lasts 100 visible ticks, ticks while the panel is not visible do not count, and several expire independently. Visible means the panel is actually seen: piloting an orbiting craft, HUD shown, no debug screen, the computer not open. Clear them where `TrackingHud.forget` is called and on respawn. `TrackingHud.render` must no longer return early when nothing is tracked but a line is pending; `panelHeight`, `panelWidth` and `drawPanel` take the lines in every size, and the label layout already keeps clear of whatever rectangle the panel has. The name is cut as other in-flight names are (`TargetText.shortName`, then to fit).

In `sessions/UI-06/src/ui06/Ui06.java`, change step 5's text and checks from the chat message to the LOST line, and take the picture while the line is up.

## Concrete Steps

Work in the node's worktree on branch `node/UI-06-navigation-screen`. Commit at each milestone, starting the message with `UI-06:`.

    ./gradlew :mod:test                          # Milestone 1 and after
    ./gradlew :mod:runGameTestServer             # Milestone 2 and after
    ./gradlew build
    ./gradlew :mod:runServer -PsmokeStop
    tools/session/session check UI-06 --client
    tools/session/session run UI-06 --headless   # until exit 0

Then commit the next candidate (C1 was submitted; with CR-1 it is `UI-06: candidate C2`), with a message stating the contract revision (the commit on `main` that published the spec), each command with its result, significant decisions, what only a window can show, and the command for the requester: `tools/session/session run UI-06`.

## Validation and Acceptance

The automated checks are those under "Acceptance criteria" in the spec; each command above must exit 0, and a failure is reported, not worked around. A headless run exercises nothing of the client: no drawing, keys or config. Do not claim anything looks right from it. The client is covered by the unit tests of the logic it draws from and by the requester's check, whose six steps are in the spec. Before handing over, compare the code against `computer.js` and `hud.js` once for layout, and say in the candidate message that the screens have not been seen.

## Idempotence and Recovery

All steps can be repeated. The change touches no saved world data; the only stored thing is the client's config file, which can be deleted to restore defaults.

## Artifacts and Notes

A design canvas with the interactive mockups, private to the requester, shows the history of the choices: https://claude.ai/artifact/TxcZNfuhkJrkhQ1hsuUvVz (page "Final design"). The implementer does not need it; the folder `UI-06-mockups/` holds what was settled.

The closest pair of channel colours under simulated colour-blindness is channels 3 and 4 as measured in planning (a colour difference of 7, where 8 is a good target); the numbers carry identity, as the spec requires.

## Interfaces and Dependencies

No new dependency. Renaming craft is not part of this node, but the requester wants it eventually, so take the name the computer, panel and markers show for a contact from the one the server sends (`Contacts`, which uses `TargetText.craftName`), and do not build it again on the client from the ID; cutting the leading word `Craft` in flight must then leave any other name alone. In `instruments/` (no Minecraft imports), provide: a tracked set with `mark`, `unmark`, `primary`, `clear`; the distance and closing formats; craft-relative direction; radar projection; label and pointer layout; panel size; theme. In `target/`, `ComputerRequest` and `TargetUpdate` as above, registered under the same registrar version scheme as today. On the client, the screen, a radar drawing class, the in-flight layer, the theme loader and the two key bindings. Names are the implementer's.
