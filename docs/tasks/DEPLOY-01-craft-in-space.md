# DEPLOY-01: How player-built craft and stations exist in space

Roadmap node: **DEPLOY-01** in [the roadmap](../roadmap.md), which holds this node's status, dependencies and artifacts. Node type: `research`.

Verification level: review

Requirements in this document are binding. They tighten the roadmap's "Done when" for DEPLOY-01 and do not loosen it.

## Contract documents

None. The [background review](../decisions/DEPLOY-01-background-review.md) is input and not binding.

## Objective

Find out, with a working prototype, whether people can work aboard a craft while it flies, and whether craft launched separately can meet, touch, join and part, when a craft is ordinary blocks in a region of its own that follows its thrust and turning. The deliverable is evidence, a report and a proposed decision record. ASSY-02, DEPLOY-02 and what follows them are specified from it. The prototype is not product code.

It tests a change to [DR-001](../decisions/DR-001-revised-product-direction.md) decision 4, on the requester's direction. DR-001 stays in force until the requester approves the record that R13 proposes.

## Terms

- **Construction:** a craft or a station: blocks with one lasting ID, a state (position and velocity about a body), an attitude and a turning rate. There is one kind.
- **Region:** the patch of the prototype's space dimension that belongs to one construction. Its blocks never move in Minecraft while the construction flies. The region's axes and origin are the construction's.
- **Aboard:** where a construction carries people and loose things along, as its settings say (R3). **Outside:** everywhere else in a region.
- **Settings:** *gravity aboard*, on or off, and *thrust felt*, on or off. **Usual settings:** gravity on, thrust not felt.
- **Loose thing:** any entity but a player: a dropped item, a mob, a minecart.
- **Rig:** a furnace fed by hoppers, a hopper chain into a chest, and one standard-interface machine (ASSY-01's: items, fluid and energy through NeoForge's standard capabilities), all at work.
- **Joining:** making two constructions' blocks one connected structure in one region. **Parting:** the reverse.
- **Census:** a count of all blocks by state, all items by kind and data wherever they are, all fluid and energy, and all constructions by ID, made by code that shares nothing with the code that moves them.
- **Kill:** the server process ends at once and saves nothing more.
- **Usual delay:** 50 ms each way, varying by 20 ms either way. **Long delay:** 150 ms, varying by 40 ms.
- **Working target:** a figure whose miss is a finding for the report, not a failure of the step.

## Requirements

### R1. Isolation

- The prototype lives in `prototypes/DEPLOY-01/`, outside the root build. `core/`, `mod/`, `sessions/`, `tools/` and the other prototypes are not changed; a fault found in `tools/session` is fixed there only if the prototype cannot do without it, and the candidate's message says so.
- It is built on the product's sources at one fixed commit of `main`, named in its README with every product file it replaces and why.
- It starts without any third-party mod. Checks in the running game are sessions for `tools/session`.

### R2. The moving region

- A construction's state follows `core`'s coasting and powered flight. Mass and centre of mass follow from its blocks, at one density; fuel is unlimited. It turns about its centre of mass.
- While it coasts, burns or turns, no block of it changes its Minecraft position, and no block, block entity or entity aboard is touched by the flight.
- Clients draw the sky, and later other constructions, from the construction's state and attitude at the time they draw.
- A player at a helm block flies it: throttle, engine and turning about three axes, as CTRL-01's keys. Leaving the helm or the game stops the engine and the turning.
- Placing and breaking blocks aboard works as anywhere and changes mass and centre of mass without a jump.

### R3. Aboard

- Two settings of the world, *gravity aboard* and *thrust felt*, can each be switched on and off by a command, also in flight. A switch loses nothing and moves nobody at once.

| Gravity aboard | Thrust felt | People and loose things aboard |
| --- | --- | --- |
| on | no (usual settings) | walk, jump, fall, build and lie as in the Overworld, towards the construction's own floor, whatever the construction does |
| on | yes | the same, and burns and turns push them as they would in a real craft; who stands is held by their feet up to a stated push, and slides beyond it |
| off | no | float, and are carried along by the construction |
| off | yes | float as outside (R4): in a burn the craft comes to meet them, and they can stand and walk on a floor that pushes them |

- Who floats aboard moves by the same means as outside: gentle thrust, and holding on to any block within reach. These stand in for whatever players are later given to move about with.
- Machines and blocks work the same under all four. All of this stands in for the mechanism or setting that DR-001 decision 13 leaves for later.
- Whether a place is aboard follows from the blocks near it by one rule, the same on server and client. It covers rooms, open doors, and standing on a deck; it does not cover floating beside or below a hull. The report states the rule that was found good.

### R4. Outside

- Outside, nothing pulls. A player and a loose thing keep their own motion through space while the construction burns and turns: they are left behind by a burn and not carried round by a turn, and the stars do not turn for a player who does not turn.
- A player outside can move with gentle thrust in any direction and come to rest relative to the construction, and can hold on to a block within reach, which carries them along. This stands in for SPACE-03 and SPACE-04 and sets nothing for them.
- Going out and coming back in is continuous: position and speed do not jump, and the view changes only by turning upright, visibly and within 1 s, when a player at an odd angle comes to stand on a floor.

### R5. Step 1, working aboard: scenes

A dedicated server, two real clients, usual delay and usual settings unless stated. The craft has about 2,000 blocks: a bridge with windows and a helm, a workshop with the rig, a passage, an airlock with a door, and a deck on its roof. An identical rig, started in the same tick, stands on the ground in the Overworld of the same server.

| Scene | What happens |
| --- | --- |
| `coast` | One player at the helm, engine off; the other walks through the craft, builds, works the rig |
| `burn` | The same at 2 and at 10 m/s² |
| `turn` | The same, turning at 10 and at 30°/s, about each axis, and turning while burning |
| `outside` | The other player leaves by the airlock while the craft coasts, during a burn, and during a turn, each time comes back in, and once is left behind by at least 50 m first |
| `deck` | Walking and building on the roof during a burn and a turn |
| `settings` | For each of the other three rows of R3's table: a coast, a burn at 2 and at 10 m/s² along the craft, one at 10 m/s² towards its roof, and a turn at 10°/s, with a player who moves about, an item adrift in the passage and the rig at work; then a switch of each setting during a burn |
| `long delay` | `turn` and `outside` once at the long delay |
| `killed` | The server is killed during a burn that turns, with the rig at work, an item on the floor, an item adrift outside, one player aboard and one outside; it starts again and both rejoin. Once more, by simulated players only, with gravity off and thrust felt |

The two players change places at least once, so that the requester has flown, walked and been outside.

### R6. Step 1: what fails it

Step 1 fails if any of these holds. A defect that is found and fixed is not a failure; the scene is played again.

1. **Lost or doubled:** a census differs across a scene by anything but what the players did, or, after a kill, anything that was there at the last completed save and not touched since is missing or there twice. What was touched since then is judged against the same kill on the ground.
2. **Machinery differs:** at the end of any tick of any scene, the saved data of a block entity of the rig differs from that of its twin on the ground, apart from its position.
3. **Walking differs:** with the usual settings, the same scripted keys (walk, sprint, stop, jump, climb stairs and a ladder) give a path aboard, in `burn` and `turn`, that differs from the path on the ground by more than 1 cm in any client tick, counted from the first that moved; or the server refuses or takes back a movement that it accepts on the ground.
4. **Disorienting:** the requester, asked after every scene whether it was disorienting, still says yes for one that is needed for working aboard, after one redesign. They may say that a remaining complaint is acceptable.

In `settings`, 1 and 2 hold as everywhere. Being thrown about by a burn is what *thrust felt* is for, so whether it is pleasant is a finding for the report and does not fail the step.

### R7. Meeting

- Two constructions that come near each other are each seen from the other, with the people and dropped items at them, at their true relative place and attitude. The machinery of both goes on until the tick in which they join.
- They do not pass through each other or stop inside each other, at any relative attitude, at closing speeds up to 3 m/s. Touching stops the closing motion and conserves their total momentum. Neither is damaged. Contact turning a construction is not required.
- **Both are solid and usable for everyone near them, at any angle to each other and while they move.** A player, a mob or an item is stopped by the blocks of either and of both at once, is pushed by one that moves against it, and passes through neither. The whole body is solid, a floating player's legs included; where there is no room for them they fold. This holds for somebody outside between two hulls, and for somebody aboard one who leans out of it, stands on the other or meets a part of the other that reaches in.
- A player can do to a block, a person or a thing of either whatever Minecraft lets them do within reach: aim, place, mine, open, use, hit, pick up, hold on. Placing, mining and using look and respond as on one's own craft and as in any Minecraft world: the change is there at once, and is taken back only if the server refuses it. What they aim at is what they see. A chest or machine that they opened stays open for as long as it is within reach.
- Nothing on the screen or in what they can do tells a player which region they are in.
- Somebody held between two hulls that close in stops them, unharmed. This stands in for whatever IMPACT-01 decides.
- What Minecraft does from block to block (light, water, redstone, hoppers, pipes) need not cross between two constructions that are not joined.
- Impacts, contact with bodies, and more than two constructions in contact are out of scope.

### R8. Joining and parting

- Each construction has a docking port block. When two ports face each other within stated limits of distance, angle and speed, the constructions are drawn together, turned to the nearest quarter turn about their common vertical and to whole blocks, and joined. Any other approach does not join them and says why.
- Joining puts the blocks of one into the region of the other as ASSY-01 R3 requires: every block state, block entity, pending tick and position inside data is kept. It overwrites nothing, and is refused, with the reason, if a block is in the way.
- Afterwards they are ordinary neighbouring blocks: people walk through, vanilla hoppers pass items across the seam, and a pipe through the seam, half of it built on each side, passes items and fluid through the standard capabilities, also for a pipe that remembers its neighbour's capability.
- The joined construction flies as one, with the joint mass, momentum and centre of mass. Both IDs are kept: the guest's is not in use elsewhere while joined and is its own again after parting.
- Parting at the ports takes with the guest everything connected to its side, including what was built on while joined, and leaves each on a path of its own with a small stated speed apart and total momentum conserved. If the sides are also connected elsewhere, parting is refused and the place shown.
- The people and loose things aboard go with the construction they are on, where they stand.

### R9. Step 2, meeting: scenes

As R5, with real clients and usual delay.

| Scene | What happens |
| --- | --- |
| `approach` | Two craft of about 2,000 blocks, launched separately (each begun by itself on an orbit of its own, at least 2 km apart), one flown by hand to the other, a player walking aboard each |
| `touch` | They touch gently, off the ports and at an odd angle, and drift apart |
| `visit` | A player crosses from one to the other through space while they coast side by side at different angles |
| `between` | A player between two hulls less than 1 m apart, at an odd angle and slowly turning against each other: pushes off each, holds on to one and works on the other, places and mines a block on each, opens a chest on each and moves items from one to the other, and lets an item bounce between them; then the hulls close in on the player |
| `gangway` | A player aboard one opens a chest and presses a button on the other through the open airlock, and walks out on to the other's deck, which stands at 20° to theirs |
| `dock` | They join at a quarter turn. Items and fluid pass through the joined pipe; both walk through; the joined craft burns and turns with the rigs of both at work |
| `part` | They part, and each flies off by itself |
| `stations` | `touch`, `dock` and `part` with two structures of about 5,000 blocks that were built apart in space, each from a first block of its own set by command, have no engine and are brought together by command |
| `station` | One craft docks with and leaves a station of 100,000 blocks |

### R10. Step 2: what fails it

1. A census of both constructions, the people and the things around them differs across a scene by anything but what the players did.
2. The constructions pass through each other, join misaligned, or join outside the stated limits.
3. Items or fluid do not pass the joined pipe, or go on passing after parting.
4. After parting, the two do not each follow the orbit that `core` gives for their state at parting, to 1 cm after 10 minutes.
5. A player or thing passes through a hull or is left inside a block, or cannot do in `between` or `gangway` what R7 says.
6. A kill leaves anything but R11's result.
7. The requester says that meeting, being between two craft, docking or parting is disorienting or unusable, and still does after one redesign.

### R11. Kills in step 2

- The server is killed while approaching, in contact, while being drawn together, after every step of joining and of parting that writes to disk or changes blocks, with only some of the changed chunks written (at least one case each for joining and parting, with the change across at least four chunks), while joined, and just after parting. Recovery is itself killed once for each operation.
- After the next start, before a player can act, every block, item, fluid and construction exists exactly once; each construction is either wholly joined or wholly apart; no operation is unfinished; and players return to where they were, on the construction they were on.
- Each case runs automatically on real dedicated servers with simulated players, once: the kill is at a fixed point in the code, so repeating it shows nothing new. One kill while joining is also in the requester's session, with real clients.

### R12. Measurements

Stated with the machine, the settings and the method. All limits are working targets.

| Quantity | Working target |
| --- | --- |
| Path of a player and of an item adrift outside, against `core`'s coast from the moment of letting go, over 30 s of burning and turning, at both delays | within 0.1 m |
| Evenness of the turning sky: turning between successive client ticks in a steady turn, against the commanded rate, at the usual delay | within 5 % |
| Place at which a construction within 200 m is drawn, against its state at the drawn time | within 0.1 m and 0.5° |
| Server tick with the 100,000-block station loaded and two players at view distance 10, against the same without it: median, 95th percentile and longest | 95th percentile at most 25 ms |
| The tick that joins or parts a craft of 2,000 blocks, with the 100,000-block station | at most 250 ms |
| How far a player or item is inside a block of either hull in `between`, by the server's and by the player's own reckoning | at most 1 cm |
| Client ticks from a click to the placed or mined block on the screen, on the other hull against one's own, at the long delay | the same |
| How long a client shows a gap, a double or a wrong place at joining, parting and changing region | none seen by the requester; frames counted |
| Client frame time aboard while turning, and near the station, against standing still in an empty region | measured |
| Bytes per second for each client of a construction in flight | measured |

One run of each is enough: a window of 60 s holds 1,200 ticks.

### R13. Report

`docs/decisions/DEPLOY-01-craft-in-space.md` answers first, in one paragraph each, whether step 1 and step 2 hold. Then:

- what was built, what was seen (implemented, demonstrated, read or inferred, each marked), the requester's answers, what was redesigned and why, and what was not tried;
- **every limit on players that remains**, each with who meets it, whether it is permanent, and what removing it would take. At least: odd angles, upright docking only, several constructions at one place, what does not cross between two that are not joined, people and machines when nobody is near, size and height, thrust that nobody feels, and both settings of R3 and what is still unlike real weightlessness and thrust, and the change between flying in space and flying near ground, where a craft moves through terrain;
- what follows for ASSY-02, DEPLOY-02, SPACE-04, REND-13, IMPACT-01, TIME-02 and the save format, REGION-04's regions included.

`docs/decisions/DR-004-craft-and-stations.md`, headed as a proposal, is the decision record for the requester to approve. It names each statement it would replace in DR-001, the vision, the architecture, CORE-02, REGION-03 and the task specs in force. Those documents are not changed by this node.

If neither the present design nor step 3 works, the record says that the present plan stands.

### R14. Stops

- **After step 1** the session writes down the findings, commits and stops. The requester decides whether to go on, redesign or go to step 3.
- **After step 2** likewise, with the report and the proposed record.
- Step 3 is not begun without the requester's word. No candidate is submitted before the last step that they asked for.

### R15. Step 3, Sable, only if needed

If step 1 or 2 fails, or leaves a limit that the requester does not accept, the same scenes are run with constructions as Sable sub-levels inside our regions, judged by R6 and R10 unchanged. Before any code, the ExecPlan is extended with the design and shown to the requester.

- Sable is downloaded at a fixed version checked by checksum, for the prototype only. Nothing of it is committed or copied.
- The report weighs what it costs to depend on it: defects met and defects reported, the licence (PolyForm Shield; what its owner answers, if the requester asks them), supported Minecraft versions, other mods that work or fail with it, keeping its files and ours in agreement after a kill, and what leaving it later would take for players' saves.

## Acceptance criteria

The level is `review`: the requester reads the report and the proposed record. The candidate's message gives:

1. the result of each scene of R5 and R9 and of each kill of R5 and R11, with the kept session results it comes from;
2. R12's table;
3. the requester's answers, in their words;
4. what was not tried.

**Time.** One complete pass of the automatic checks is estimated at 30 to 45 minutes of machine time for both steps together, under the hour that would need separate approval. The estimate comes from ASSY-01's restarts (20 s a pair) and has not been measured. The requester's part is estimated at two sittings of about 40 minutes, each after a run of about 10 minutes in which the windows play by themselves, and one more sitting for each redesign. An agent cannot open windows, so the requester starts these runs.

## Out of scope

Assembly from the ground and launch, fuel and engine blocks (ASSY-02, CRAFT-02 to CRAFT-04); time warp; damage and impacts (IMPACT-01); ports at other angles; the item that begins a structure (DEPLOY-02); drawing constructions beyond 2 km (REND-13); suits and air; other mods' machinery aboard.
