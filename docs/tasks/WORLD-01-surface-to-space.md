# WORLD-01: Crossing between a surface dimension and space

Roadmap node: **WORLD-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `research`.

Verification level: review

Requirements in this document are binding. They tighten the roadmap's "Done when" for WORLD-01 and do not loosen it.

## Contract documents

- `docs/decisions/CORE-02-coordinate-time-identity.md`

Only its §1 to §6 and §8 bear on this node, which does not change them. §1 of the [RMAP-5 record](../decisions/RMAP-5-planetary-missions.md) is what this node tests, so it is not binding here.

## Objective

RMAP-5 decided that a craft leaves the surface dimension at about 3 km and goes on in the space dimension, and comes back the same way. Nobody has seen it in the game. Changing dimension makes Minecraft throw away the client's world and show a loading screen, and terrain may not load as fast as a craft flies.

Find out, with a working prototype, what players see when a craft crosses, how to hide it, whether anyone is lost or doubled, and at which heights and speeds it works. The deliverable is evidence and a report for WORLD-04, WORLD-05 and CRAFT-05. The prototype is not product code.

## Terms

- **Craft:** the placeholder craft ([VEH-02](VEH-02-placeholder-spacecraft.md)). **Region:** as in CORE-02 §6.
- **Surface:** the Overworld with ordinary terrain. Heights are above sea level (y 63).
- **Crossing:** the change from surface to space (**up**) or back (**down**).
- **Linked craft:** craft that cross together, in one tick.
- **Cut:** for a rider, the time between the last frame that shows the old world from their seat and the first that shows the new world from their seat, with their own craft around them and the sky of its true position.
- **Stall:** the longest time between two frames shown during a crossing.
- **Speed along the ground:** the horizontal part of the velocity relative to the ground.

## Requirements

### R1. Isolation

- The prototype lives in `prototypes/WORLD-01/` as a build of its own that the root build does not include. `core/`, `mod/` and the other prototypes are not changed.
- It is built on the product's sources at one fixed commit, named in its README, so that work landing on `main` does not change the evidence. Replaced product files are listed there with the reason.
- The space dimension has blocks from y −384 to 639, as [REGION-04](REGION-04-local-region-manager.md) R3 requires of the product. Its height affects the cut.

### R2. Flight on both sides

- On the surface a craft follows a scripted velocity of up to 250 m/s in any direction. Its Minecraft position, velocity and attitude are its true state.
- In space it coasts on the product's orbit code about the Earth, and its position follows from its state through a region.
- A craft is on exactly one side at every tick boundary.

### R3. The crossing

- **Up:** at 3 km, or above 400 m when faster along the ground than 150 m/s. **Down:** below 2.5 km when slower along the ground than 150 m/s. These are RMAP-5's values. They can be set by command, and the report proposes final ones.
- One fixed site on Earth, at 20.9° north, stands for the surface dimension's origin. Blocks east and south of it are metres along the surface.
- Kept: craft ID, fuel, seats, riders, height, velocity relative to the ground, attitude relative to the vertical, and the distances between linked craft. The ground's rotation is added or removed.
- Chunks at the destination are asked for beforehand. The craft flies on where it is until they are ready; the server never waits for them.
- A craft that crosses up near one already in space joins its region.

### R4. Hiding the cut

At least three ways are built and compared:

- `vanilla`: Minecraft's own loading screen;
- `clear`: no loading screen drawn, so that the new world shows as soon as it can;
- `hold`: the last picture of the old world stays until the new one can be shown as "Cut" defines it, then gives way to it.

If `hold` misses its target in R8, the report says what takes the time, and what else could shorten it.

### R5. Scenarios

Each is started by one command and can be repeated.

| Name | What happens |
| --- | --- |
| `up` | Two linked craft 30 m apart, one player in each, rise vertically and cross, at 50 and at 250 m/s |
| `down` | The same two arrive from space and cross at 50 and at 250 m/s, then brake and hover above the ground |
| `loop` | They cross up at 200 m/s, coast over the top and cross down again |
| `slanted` | They cross at 250 m/s, of which 150 along the ground, up and down |
| `early` | They fly level at 450 m, get faster and cross because of the 150 m/s rule |
| `apart` | One crosses 3 s before the other, up and down |
| `ground` | One player stands on the ground and watches the other leave and return |
| `together` | Both players in one craft, up and down |

### R6. Nobody lost, nobody doubled

After each case below, each craft exists once, on one side, with its riders in their seats once they are connected.

- Every crossing of every scenario.
- A rider disconnects while the crossing waits for chunks, or in the tick of the crossing, and comes back.
- The server is stopped, or killed, just before and just after a crossing, up and down. For kills, also with only the craft records or only the player data written since the crossing.
- Another mod refuses a rider's change of dimension.

These run automatically with simulated players on a real dedicated server. If a case fails, the report says how.

### R7. Session with two players

The requester runs one scripted session with a dedicated server and two real clients: one launch script, prompts on the screen, no commands to type, keys to mark, repeat, skip and rate, as in REGION-02 R7. It takes at most 40 minutes and covers:

- every scenario of R5;
- the three ways of R4 on the same crossing, without saying which is which until all are rated;
- a crossing with a key held and the mouse moving;
- a crossing at render distance 32, and one with 100 ms ± 30 ms of delay each way;
- **the view at 3 km:** the same craft held still on each side, with pictures taken by the client straight down, at the horizon and up, on both sides.

### R8. Measurements and working targets

A missed target is a finding, not a failure of the node; the report then says what does hold.

| Quantity | Working target |
| --- | --- |
| Cut and stall for each way, direction, render distance and delay, and what the time is spent on | With `hold` at render distance 10: at most 100 ms each, and the requester notices at most a hitch |
| Frames with a wrong picture (no craft, wrong place, wrong sky, loading screen) | None with `hold` |
| What is kept (R3), computed independently from the logs | 1 mm, 1 mm/s, 0.001°; IDs, fuel and seats equal |
| What an observer sees of a crossing craft and its riders, from the ground and from another craft, and for how long it is missing | Measured |
| Keys, mouse, sounds and open screens across a crossing | Reported |
| Server time of the crossing tick | At most 50 ms |
| Along the ground: the share of ticks in which the craft's own chunk runs entities, and how far terrain is loaded around it, at 25 to 250 m/s, over new and existing terrain, at view distances 5, 10 and 20 | Measured |
| Coming down onto new terrain: the time until the arrival chunks are ready, and until all terrain in view is loaded, and the height left at 50 to 250 m/s | Loaded before the craft is within view of the ground |

If the craft's own chunk cannot keep up at a speed RMAP-5 allows, at least one remedy is built and measured, or the report proposes a lower limit.

### R9. Report

`docs/decisions/WORLD-01-surface-to-space.md`:

- answers each part of the roadmap's "Done when";
- gives the crossing procedure step by step, and the cases that failed;
- goes through §1 of the RMAP-5 record statement by statement: confirmed, replaced (by what, and why), or still open. It proposes the heights and speeds to use;
- shows the pictures of the view at 3 km, and says what a player notices when one replaces the other;
- lists what WORLD-04, WORLD-05 and CRAFT-05 can reuse, what they must decide, and what was not tested;
- names the hardware, settings and commands behind each figure.

The RMAP-5 record, `docs/architecture.md` and CORE-02 are not edited by this node. The report says which statements in them should change.

## Acceptance criteria

The level is `review`: the requester reviews the report and the candidate's summary.

- The prototype's automated tests and the cases of R6 have run, and the candidate states commands and results. `./gradlew build` at the root passes.
- The session of R7 has run. A step that did not run is listed as not tested, and no question that rests on it is answered.
- The node needs evidence, not success: a crossing that cannot be hidden is a valid result if the report shows why.

## Out of scope

- Engines, gravity, drag, terrain collision and touchdown in a surface dimension (CORE-09, CRAFT-05).
- The product's crossing, choosing a landing place, and killing the server at every single step (WORLD-04, WORLD-05).
- The lunar surface (WORLD-02), other bodies, and drawing the ground from space or craft from the ground beyond Minecraft's range. The report says what is missing.
- Merging, splitting and recentring of regions (REGION-04); unseated players in flight.
- Player-built craft, more than two players, a real network, other machines.

## Change history

| Date | Change | Reason |
| --- | --- | --- |
| 2026-12-27 | First version. | Planning. |
