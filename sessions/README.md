# Sessions of this mod

Checks in the running game, one directory for each node that has some. Read
[tools/session/README.md](../tools/session/README.md) first; it says how to write, run and analyse one. This page is about
what `addon/` adds for the space mod.

| | |
| --- | --- |
| `example/` | four short steps to copy from |
| `REGION-04/`, `REND-06/` | whole sessions; REND-06 also has a value of its own in the client |
| `features/`, `tour/` | everything the tool does without and with windows |
| `faults/` | patches that break the mod in one way each, to see whether a recording shows it. Do not read them before you have analysed a run with one |
| `addon/` | what every session of this mod can use |
| `project.json` | what the tool must know of the mod |

## Starting with craft

```java
@Override
protected Setup setup() {
    // PlayerB's craft 15 m farther from the Earth and 40 m ahead of PlayerA's, coming closer at 2 m/s.
    return CraftSetup.pair(15, 40, -2);
}
```

`pair(up, ahead, speed)` is in metres and m/s between the craft's centres, and a negative speed closes. Or `CraftSetup.perPlayer().orbit("PlayerA", "earth circular 400").orbit("PlayerB", "earth state x y z vx vy vz").yaw("PlayerA",
180)`: a new craft for each player, on the orbit that `/spacemod craft orbit` takes (m and m/s, astronomical axes), with the
player in the pilot's seat. Time stands still until the step begins. Everything of earlier steps is removed first.

Closing speeds act along -Z of the game: a craft `ahead` metres away with speed `v` is `ahead + v * seconds` away later. Two
craft that begin more than about 128 m apart begin in regions of their own; the regions merge when they come nearer.
In orbit, relative motion is straight only for a minute or two.

| | |
| --- | --- |
| `CraftSetup.id(s, "PlayerA")` | the ID of the craft made for a player, also after a restart |
| `CraftSetup.craft(s, "PlayerA")` | its entity, or null if its chunk is not loaded |
| `Space.apart(s, idA, idB)` | metres between two craft |
| `Space.state(s, id)`, `Space.orbit(s, id, x, y, z, vx, vy, vz)` | reads and sets a state about the Earth: `double[] {x, y, z, vx, vy, vz}` in m and m/s, and the same six numbers |
| `Space.isIn(s, "PlayerA", id)` | whether a player sits in a craft |
| `Space.put(s, "PlayerA", place, yaw)` | puts a player beside it, floating |
| `Space.anchor(player)`, `Space.inRegion(player)` | of the player's region |
| `Space.exists(s, id)`, `Space.ID` | the craft exists; the dimension's name |
| `SpaceAddOn.regionCounts()` | how many regions there were during the step, in order: `[2, 1]` is a merge |

To stop PlayerB's craft beside PlayerA's, give it its own place and A's velocity:

```java
double[] p = Space.state(s, idB), v = Space.state(s, idA);
Space.orbit(s, idB, p[0], p[1], p[2], v[3], v[4], v[5]);
```

A player gets up with `s.hands("PlayerA").sneak(true)`, or at once with `s.command("spacemod craft unseat PlayerA")` and sits down with
`s.command("spacemod craft seat PlayerA " + id + " 1")` (seats 0 to 3). A simulated player knows the craft's keys, such as
`s.hands("PlayerA").key("key.spacemod.engine", 1)`. One that floats does not keep pace with a region by itself: that is
the client's work, so check it in windows only (`s.simulated(player)`, `s.notDone(...)`).

Places in the game are far from the origin and change when a region is moved, also within a step. Take them from the craft's
entity, `CraftSetup.craft(s, "PlayerA").position()`, not from numbers, and write blocks with
`s.command("execute in " + Space.ID + " run setblock x y z ...")`. Over a restart, `keep` a
place relative to the craft and add it to the craft's position again. Players float in creative mode and pick up items that
come near. Nothing slows a thrown item down: it flies on at 0.3 blocks a tick.

## What it records

| Channel | |
| --- | --- |
| `server.clock` | the universe's clock in microseconds |
| `server.craft` | for each craft: state about its body (`ox` … `vz`, m and m/s), place in Minecraft, attitude, engine, throttle, fuel, riders, region |
| `server.regions` | for each region: anchor, craft, players, structure |
| `<player>.craft` | the same craft as the window has them: place in Minecraft, attitude, engine |

Events: `region` (new, ended, merged, split off, with who went along; or a new anchor, and whether its members were
moved with it) and `orbit` (a craft's orbit changed although
its engine did not burn, by a command or by a fault). In the summary, teleports "on the server" are places in Minecraft: a
region whose members are moved takes everything in it along, and that is no fault if nothing shows in the windows.

Two states in `server.craft` differ by the motion between them. To see whether something was lost at an event, compare what
is conserved: `fuel`, `riders`, the velocity relative to another craft, an item's or a player's place relative to a craft in
the same tick.

## Comparing with another version of the mod

`--product <commit or branch>` takes `core` and `mod` from there. What that version lacks is named in the summary, and those
channels are left out. `run REND-06` needs `--product node/REND-06-distant-fast-craft-rendering` until that node is on `main`.
