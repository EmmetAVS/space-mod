# REGION-05: One time for a floating player's position

Roadmap node: **REGION-05** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `impl`.

Verification level: V1

Requirements in this document are binding. They tighten the roadmap's "Done when" for REGION-05 and do not loosen it. Where this spec and a contract document differ, this spec governs; the statements it replaces are listed under "Supersedes".

## Contract documents

- `docs/tasks/REGION-04-local-region-manager.md`
- `docs/tasks/REND-06-distant-fast-craft-rendering.md`: "Terms", and the tolerance of R2 only.
- `docs/decisions/CORE-02-coordinate-time-identity.md`: §2, §3, §6.
- `docs/tasks/FLY-01-craft-in-orbit.md`: R5 and R6.
- `docs/tasks/PERSIST-01-persistent-universe-state.md`

## Objective

A floating player's client draws them, and everything computed from the universe time, a little behind the server's clock. The server takes the same position to stand for its own, later, time. So when a merge, a split or a recentring changes the velocity of the region's origin, the player is moved for the wrong time and their surroundings step: by 0.4 m at 2.67 m/s. After this node both take the position to stand for one time, and nothing steps.

## Terms

- **Floating player**, **region**, **transfer**, **state**, **keeping pace**, **thing**, **structure**: as in REGION-04.
- **Clock:** the server's universe time.
- **Player's time:** the universe time that a floating player's Minecraft position stands for: the time at which their client draws it.
- **Report:** the message of R1 by which a client gives its player's time. A player **reports** from their first report until they disconnect.
- **Server's estimate:** the latest clock value that the server has sent to clients, less 100 ms, while the clock runs; the clock while it stands; never before 0. For a transfer made in the server's tick, after the clock has advanced and before it is sent, that is the clock less 150 ms; between ticks it is the clock less 100 ms. It is the time a client has when a message sent now reaches it, whatever the delay.
- **Tested link:** each direction delays by 0 to 150 ms, varying by up to 40 ms either way, in order; server ticks are up to 300 ms late.
- **Tested speeds:** every craft and player moves at most 50 m/s in their region, before and after a transfer, and a transfer changes the velocity of the region's origin by at most 50 m/s.

## Requirements

### R1. The player's time

- A client in `spacemod:space` that has the clock sends after each of its ticks, behind that tick's movement messages, the message `spacemod:time`: one `VarLong`, the time in universe microseconds that its player's position, or that of a vehicle it drives, stands for. It is public as `spacemod.region.TimeMessage(long micros)`, a serverbound custom payload.
- The server takes a player's position and time together, when the report arrives. A time later than the clock counts as the clock; one more than 2 s before it, as 2 s before it; none is before 0. A report that arrives while the server waits for the client to confirm a teleport is ignored.
- A floating player's **state** is the one that their position and movement correspond to at their time.
- The time is the clock for a player who does not report, and for a position that the server computes itself (a player who rides something that they do not drive).
- Where the server uses a floating player's state beside other things at one instant (REGION-04 R2, the mean of a recentring, saved places), it carries the state from the player's time to that instant by coasting. Where it compares a floating player's position with a craft's or structure's (inside a hull, at a structure, the nearest to keep pace with), it takes the craft at the player's time.
- `/spacemod region player` prints for a floating player, as `time`, the player's time, and the `position` and `state` of that time.

### R2. Where the server puts a floating player

Whenever the server moves a floating player, or makes a player float (a transfer, getting up, returning, a command), it computes their new position for the server's estimate if they report, and for the clock if not. For a player who reports, it then keeps the state that it moved, exactly, and reads nothing from the position until the first report after the client has confirmed.

A return does not wait for a report. The message that tells a returning player's client where it has been put also gives the universe time that the place is of, as `time()` of `spacemod.region.ShiftMessage` (payload `spacemod:shift`). The client keeps pace from that time: its player goes as far as the craft beside them goes in the region from then to the player's own time, and until they have, that time is what it reports. The server refuses or takes back none of that movement.

### R3. Merge, split, recentring, join and leave

On a tested link at tested speeds, for a floating player who reports and keeps pace with a coasting craft:

- **On their screen**, at every frame for 60 s through any number of these transfers, they stay within 0.1 m of their place beside the craft's state at their time.
- **As the server reads them**, their state stays within 0.1 m of the same place beside the craft's state at the same time.
- A transfer adds no step between them and a craft beside them, beyond REND-06 R2's tolerance of 0.1 m or half a pixel: neither for the craft drawn from its state at the player's time, as REND-06 will draw it, nor for the craft as Minecraft draws it now, in the frame in which the transfer is applied.
- In that frame every other entity that the transfer moves with them moves on their screen by as much as they do, within 0.1 m.
- Their state at their time changes by at most 1 cm and 1 cm/s.
- The server refuses or takes back none of their movement because of a transfer.

There is no larger limit for late server ticks.

### R4. Getting up and returning

On a tested link with server ticks on time, a player who reports and gets up from a craft, or returns to a place beside or in one, is on their screen within 0.1 m plus 0.1 s times the craft's speed in the region of the place that REGION-04 gives them, relative to the craft's state at their time.

For a return, a player who reports includes one whose first report comes after they are placed, up to 2 s of universe time after, whatever their client did not read or run in between. The limit holds from that report. A later first report is promised nothing.

### R5. What other players are sent

- The position that the server sends other players for a floating player who reports and keeps pace with a craft is their position moved by as far as that craft goes in the region from the player's time to the time of the craft positions sent in the same tick.
- So, with a fixed delay, the offset between the two positions sent is the offset that the server reads (R1) within 0.1 m at a steady velocity, and a merge, split or recentring changes it by at most 0.2 m.
- Keeping pace with a structure or the region, the position is sent as it is. The player's own movement relative to what they keep pace with is seen as late as in plain Minecraft, and is not predicted.
- Nothing else about the player changes by this: their position on the server, reach and collisions are as before.

### R6. A structure's first block

The structure's origin is the state of the block's centre, with the velocity of REGION-04 R7, at the server's estimate if a floating player of the region reports, else at the clock.

- No floating player moves against the block, on the server or on their screen: not by more than 1 cm.
- Craft and things keep their states, and so move in Minecraft against the block, by their velocity relative to the region times how far that time is behind the clock.
- Call `u` the speed of the structure's velocity relative to the region it starts in. On a tested link with ticks on time, a floating player's state at their time changes by at most 1 cm plus 0.05 s times `u`, and a craft beside them steps against them by at most 0.1 m plus 0.05 s times `u`. With a fixed delay both allowances for `u` are zero.

### R7. Boundaries

- The saved format, `core`, commands other than `region player`'s times, and what a player in a seat sees and is read as do not change. A dedicated server starts and runs without client classes. No third-party mod is needed.
- With no player who reports, the server behaves as before this node.
- REGION-04 holds in all that "Supersedes" does not list.

## Acceptance criteria

The level is V1: a passing final report from an independent suite, authored from this contract, on a real dedicated server where a restart is involved. It covers at least:

1. **Time and state (R1):** reports early, late, out of bounds, during a teleport and absent; `region player` against states computed with `core`; a disconnect and restart, and the place the player returns to.
2. **Transfers (R2, R3):** merge, split, recentring, join and leave with scripted players that report with delays, keeping pace at up to 50 m/s: the positions the server gives them, their states before and after, what a transfer's messages tell them, and that their following movement is accepted.
3. **Getting up, returning, others, structures (R4, R5, R6).** For a return: `time()` and the place it belongs to, against states computed with `core`; a scripted player that carries on from it and first reports at once or 2 s later, beside a craft that moves at 50 m/s in the region; and, with or without reports, being back as soon as before this node.
4. **Updated suite:** REGION-04's suite, changed only where this spec supersedes, passes. The node's verifier makes the change.

R3's limits on the screen are computed on the client, which the suite does not run. Their evidence is development tests of the client's arithmetic with delay, variation and late ticks, and a recorded session with two real clients through a delaying proxy, which checks R3 and R4 by itself at merges, splits and recentrings, at origin velocity changes of about 1, 10 and 50 m/s, and at returns beside a craft that moves at about 10 and 50 m/s in the region, once as the client comes and once with the client held up for 1 s as it joins. The candidate's message names the session's results directory and states what was not measured. The requester runs the session.

Also on the candidate: `./gradlew build`, `./gradlew :mod:runGameTestServer` (exit 0, no failing test) and `./gradlew :mod:runServer -PsmokeStop` (exit 0) pass.

## Known limitations accepted by this spec

- Another player sees a floating player's own movement late, and a player who keeps pace with nothing as Minecraft draws them. With delays that vary, what they see of a keeping-pace player is off by up to the relative speed times the variation.
- A client that reports a false time, within R1's 2 s, shifts its own player's state by its speed in the region times the error.
- Beyond the tested link and speeds, nothing in R3 to R6 is promised.
- Until REND-06, craft are drawn by blending server positions (REGION-04, known limitations).
- REGION-04 CR-1 (a), a shulker, and (c), a driven vehicle, stay. CR-1 (b), late server ticks, is removed by R3.

## Out of scope

- Drawing craft, players or things from their states (REND-06).
- Time warp and changed tick rates.
- Seated players' time, apart from R4's getting up.

## Change requests

### CR-2: a return does not wait, and says what time its place is of

- Requirement: R4 (a return) and R2.
- Cause: a returning player's client has not reported when the server has to place them. The server can only estimate the client's time, and its estimate holds for a client that is reading and running, which one that is still joining need not be. R4 speaks of "a player who reports", which nobody yet does on joining. Candidate C3 waited up to 40 ticks for the first report. That delays a client that never reports (report R002, R7: back after 2.35 s, 1 s allowed), and one that is held up for longer is placed for the clock. Placing at once for the estimate is worse for a held-up client: the error is the craft's speed in the region times the time it was held up (`prototypes/REGION-05/Rejoin.java`, a model).
- Where the cause is: this node's spec (R2, R4) and `mod/src/main/java/spacemod/region/RegionManager.java` of this node, not yet accepted.
- Fix at the source: this is it. The server places at once, as before this node, and says for what time; the client, which alone knows its own time, does the rest. It costs one field in a message and some client code, and takes out the wait.
- Inherited by: none.

## Supersedes

Each replacement goes only as far as a floating player's state depends on the time at which it is read.

- `docs/tasks/REGION-04-local-region-manager.md`: R4, first bullet, "A floating player's and a thing's state changes by at most 1 cm and 1 cm/s", for a floating player: the state is the one at the player's time (R3), and at a structure's first block REGION-05 R6 applies
- `docs/tasks/REGION-04-local-region-manager.md`: R5, first bullet, "A floating player in a region has the state that their Minecraft position and movement correspond to", as far as the time goes: it is the player's time, not the clock (REGION-05 R1)
- `docs/tasks/REGION-04-local-region-manager.md`: R5, "Keeping pace", "One limit: if server ticks are up to 300 ms late just before a transfer that changes the velocity of the region's origin by at most 1.33 m/s, the player may be up to 0.2 m off"
- `docs/tasks/REGION-04-local-region-manager.md`: CR-1, part (b), the offset of a floating player after late server ticks
- `docs/tasks/REGION-04-local-region-manager.md`: R7, first bullet, "No craft, player or thing moves in Minecraft because of it by more than 1 mm": it holds for craft and things as REGION-05 R6 states, and for floating players R6 gives 1 cm
- `docs/tasks/REGION-04-local-region-manager.md`: R9, `time` in what `region player` prints, for a floating player: the player's time (REGION-05 R1)

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-30 | First version. | Planning. The mechanism and the limits rest on `prototypes/REGION-05/`, a model without a Minecraft client. |
| 2027-01-01 | CR-2: a return does not wait for a report; the placement message gives the time of the place and the client keeps pace from it (R2). R4 covers a return whose first report comes up to 2 s later. Criterion 3 and the session check it. | Report R002 and `prototypes/REGION-05/Rejoin.java`. |
