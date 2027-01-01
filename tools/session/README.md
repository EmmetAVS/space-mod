# In-game test sessions

A **session** is a list of steps that are played in the running game: the tool builds the mod, starts a throw-away
server and one to four players, plays the steps, records the game's state and writes a summary. You write only the
steps. The tool knows nothing of the mod under test; [sessions/README.md](../../sessions/README.md) covers what is
particular to this one.

## Recipes

Run these at the root of the repository. `S=tools/session/session`.

| I want to | |
| --- | --- |
| begin a session | `$S new NODE-07`, then edit `sessions/NODE-07/src/.../Checks.java` and `session.json` |
| find mistakes without starting the game | `$S check NODE-07` (`--client` also loads the client classes) |
| try it without a window | `$S run NODE-07 --headless` |
| try it faster | `$S run NODE-07 --headless --rate 100 --jobs 2` |
| try steps 3 to 5 | `--step 3 --last 5` |
| let the requester play it | `$S run NODE-07` (needs a screen; an agent's sandbox has none) |
| have windows play it alone | `$S run NODE-07 --unattended` |
| see what went wrong | read `summary.md` of the run, then `$S query last problems` |
| see what was near a mark | `$S query last --around "mark 1"` |
| see a value | `$S query last server.players --step 2 --where name=PlayerA --every 20 --columns t,x,y,z` |
| get its extremes | `$S query last PlayerA.frames --columns ms --step 2 --stats` |
| compare with an older mod | run again with `--product <commit>`, then `$S compare <run> <run>` |
| try a changed mod without changing the sources | `--patch FILE.patch` |
| keep a run as evidence | `$S keep <run>`, then commit `sessions/<name>/results/` |

`last` is the newest run; anywhere else give its name. The exit status of `run` is 0 if every step ran (or was skipped
by the requester), every check passed and nothing ended unexpectedly (a `notDone` does not count as a failure); 1 if not; 2 if the session could not start.

Run a session headless until it exits 0 before you ask anyone to play it. Tell them which windows to expect, how long
it takes and what to look for. Without windows **nothing of the client is exercised**: no drawing, no keys, no delay.
Do not claim that something looks right from a headless run.

## Writing

`sessions/NODE-07/` holds `session.json` and `src/`, and nothing else: no launcher, simulated player, overlay or recorder.

```json
{
  "title": "What the panel and the summary call it",
  "session": "node07.Checks",
  "players": ["PlayerA", "PlayerB"]
}
```

| Key | Default | |
| --- | --- | --- |
| `session` | | the class that extends `session.Session`, with a constructor without arguments |
| `client` | none | a class that implements `session.client.ClientSession`, for values that only a client has |
| `players` | PlayerA, PlayerB | one to four names |
| `simulated` | none | those of them that the server plays also when there are windows |
| `world` | `"flat"` | `"flat"` is new for each run. `"kept"` is made once by `Session.makeWorld` and copied for each run; `--new-world` makes it again |
| `mods` | none | others to install: `{"file": "x.jar"}`, `{"directory": "x"}` with a mod's files, or `{"url": "...", "sha256": "..."}` |
| `viewDistance`, `renderDistance` | 8, 12 | chunks, of the server and the clients |
| `panelCorner` | `"top-right"` | `"bottom-right"` puts the session's panel there, for a mod that draws at the top right |
| `options` | none | lines of the clients' `options.txt` |
| `server` | none | lines of `server.properties`, for example `{"spawn-animals": "true"}`: without it no animal stays in the world |

The smallest whole session is what `session new` writes. [sessions/example](../../sessions/example/src/example/Example.java)
has four steps with a setup, a restart, a note and a value of its own; `sessions/features` uses everything that needs no
window, and `sessions/tour` everything that does.

### A step

```java
private static final class Arrive extends Step {
    Arrive() {
        super("The cart arrives", 20, "The cart comes from the left. It must not jerk.");
    }

    @Override
    protected Setup setup() {                      // called every tick until it returns true
        return (s, t) -> {
            if (t == 0) {
                s.put("PlayerA", "minecraft:overworld", new Vec3(0.5, -60, 0.5), 0);
                s.command("summon minecraft:minecart 10 -60 5");
            }
            return t > 20;
        };
    }

    @Override
    protected void act(Stage s, int t) {           // only when nobody is there: what a person would do
        if (t == 40) {
            s.hands("PlayerA").look(0, 30);
        }
    }

    @Override
    protected void end(Stage s) {
        double x = s.player("PlayerA").getX();
        s.check("PlayerA stayed", Math.abs(x - 0.5) < 1, "x is " + x);
    }
}
```

The flat world's surface is at y = -60: a player stands there, on grass blocks at y = -61.

All of these have the form `protected void prepare(Stage s)`; `tick` and `act` also get `int t`.

The order for each attempt: a **new object** of the step (so fields start afresh) → `prepare` (delay, view distance;
both are back at the run's own for the next step) → `setup` each tick, with time running → time stands still until all
players are there and their chunks have arrived → `begin` → time runs: `tick(s, t)` and, with nobody there, `act(s, t)`
for t = 0, 1, 2 … → `end`, for the checks → the rating. 20 ticks are a second.

| Override | |
| --- | --- |
| `continues()` | true: the step goes on where the last one stopped. It has no fresh start, and is played together with that one |
| `ticksLeft(t)` | ends the step sooner or later than its seconds, for example when both players have done something |
| `rating()` | `Rating.NONE`, or `new Rating("your question", seconds)`; else 1 to 5, and on after 8 s |

A setup that is not ready after 60 s gives the step up. An exception anywhere in a step is recorded with your line as an
error, and the session goes on with the next step.

### What a step can call (`Stage`)

| | |
| --- | --- |
| `server()`, `level("minecraft:overworld")`, `player("PlayerA")`, `players()` | the game itself; everything runs on the server's thread |
| `simulated(player)`, `nobodyThere()`, `headless()` | how the run is played |
| `now()` | seconds on the run's timeline |
| `command("...")` | runs a server command and returns its answer; an exception if it is refused |
| `tryCommand("...")` | the same for a command that may fail. `clear` and `kill` fail when there is nothing to do |
| `hands(player)` | acts as the player, below |
| `put(player, level, place, yaw)` | puts a player somewhere, flying, out of any seat |
| `freeze(true)` | stops the world's time; the step's ticks go on. It ends with the setup or step |
| `fast(ticks)` | lets the next ticks pass as fast as the server can |
| `delay(ms, jitter)` | of the clients' connections, each way, until the step ends |
| `view(chunks, uncapped)`, `view(server, render, uncapped)` | view distances until the step ends; `uncapped` lifts the limit on the frame rate |
| `leave(player, ticks)` | sends a player away, who comes back by themselves |
| `text("...")` | shown under what to watch. In every text `{sneak}`, `{use}`, `{session.mark}` become the keys bound to `key.sneak` … |
| `point(player, target)` | an arrow, the distance and sparks; null ends it |
| `follow(player, target)` | turns the view to it and keeps it there; null ends it |
| `check("what", isSo, "detail")` | one that is not so fails the run. Put the number into the detail |
| `notDone("what", "why")` | could not be tried here; no failure, and never written as passed |
| `event("kind", "text")`, `mark("why")` | on the timeline |
| `label(thing, "PlayerB's cart")` | shown beside the thing's name |
| `picture("label")` | of every window, as it is |
| `pictures("label", List.of(new View("east", place, yaw, pitch)))` | without the panel, from set places; a null place is the player's eyes |
| `count(level, box)` | blocks, items and what containers hold; `.with(player)` adds an inventory, `after.since(before)` lists the differences |
| `finish()` | ends the step after this tick, with its checks |
| `keep("key", "value")`, `kept("key")` | for later steps, also over a restart |
| `restart(Restart.STOP)`, `restart(Restart.KILL)` | ends the step, its checks first, and the server: as `stop` does, or with nothing saved. The next step should `continues()`. Without `s.command("save-all flush")` a moment before, a `KILL` loses what was done since the last save, and a check that it survived rightly fails |
| `restart(how, Map.of("property", "value"))` | with system properties for the next start only |
| `expectDeath()` | the mod itself will end the server within this step |

`Target.entity(e)`, `Target.place(vec)` and `Target.block(pos)` make targets.

### Acting as a player (`Hands`)

`look(yaw, pitch)`, `look(target)`, `key("key.jump", ticks)`, `use(block, side)`, `use(entity)`, `attack(block)`,
`attack(entity)`, `drop(all)`, `sneak(on)`, `slot(0..8)`, `move(target)`. The same script plays a simulated player in a
headless run and presses the game's own keys in an unattended one. `move` is called once: it follows an entity until it is
reached. A simulated player flies at 0.4 blocks a tick in a straight line, does not collide, and does not know keys other than those that the mod's add-on or your `Session.simulate` teaches it; what it
cannot do is recorded as `not-done`. Allow a few ticks between two actions. After `sneak(true)`, let go
a few ticks later. A dropped item can be picked up only after 2 s.

### A step as a sequence

```java
Step.sequence("Take the lamp", "PlayerA takes the lamp from the chest.",
        Act.say("Open the chest."),
        Act.until("the lamp is taken", 60, s -> s.player("PlayerA").getInventory().countItem(Items.LANTERN) > 0)
                .person(s -> s.command("give PlayerA minecraft:lantern")),   // when nobody is there
        Act.pause(2),
        Act.run(s -> s.picture("lamp"))).setup(...).rating(Rating.NONE)
```

If a wait's time is over, its check fails; with `.otherGoOn()` it is `not done`, and `.otherwise(s -> ...)` does it in
the player's place and waits 5 s more.

### Frame time

A step for each setting, a `view` in `prepare`, and the numbers from the recording:

```java
@Override
protected void prepare(Stage s) {
    s.view(24, true);        // server and clients: chunks that the server does not send are not drawn
}
```

then `$S query <run> PlayerA.frames --columns ms --step 6 --stats`, or `compare` with another run. A step runs on the server and
cannot read a client's values, so it cannot check them. Without windows there are no frames: write
`if (s.headless()) s.notDone("frame time", "no window")`.

### Variants

`Step.variants(false, new Speed(1), new Speed(5))` returns the steps of one group. With `true` it is a blind group:
played in an order chosen by lot as "variant A", "variant B" …, and only when all are rated is it said which was which.
Do not give a variant away in its `watch` text.

### What is recorded

Without a word from you everything ready-made is written in every tick and frame. In `Session.record(Recording r)`:

```java
r.entities(5, "minecraft:pig")      // items always; also these types, or "*"; every 5 ticks; also as drawn
 .channel("ticks", 20)              // any server channel, less often; 0 turns it off
 .drawn(4).frames(2).input(false)   // in the clients, every so many frames
 .messages(true)                    // counts and bytes by kind of message
 .picturesBeforeMarks(3, 5)         // of the last 3 s, 5 a second, at a mark
 .value("lamps", 10, List.of("name", "light", "age s"), (s, row) -> row.write("lamp-1", 15, 2.5));
```

`value` is your own channel `server.lamps`; a column is a name, and its unit after a space. `row.write` may be called for
any number of rows; null writes nothing. An error in it stops that channel and fails the run.

In a client, the class named under `client` adds channels `<player>.<name>`:

```java
public final class Drawn implements ClientSession {
    @Override
    public void values(ClientValues v) {
        v.value("lamps", 1, List.of("thing", "x blocks", "y blocks", "z blocks"), (partial, row) -> ...);
        v.picture("middle", 60, List.of("red"), (picture, row) -> ...);   // reads the finished picture
    }
}
```

A channel with the columns `thing`, `x`, `y`, `z` is also searched for jumps and for things that vanish.
`ClientValues.viewpoint()` and `drawn(entity, partial)` are what the channel `drawn` uses, and
`ClientValues.time("name", code)` adds how long a piece of code took to `<player>.timings`.

## Running

`$S run --help` lists the options. Besides those above:

- `--delay MS --jitter MS`: a slower connection for the clients, each way.
- `--press 3:1:40:mark,4:1:20:note=text`: presses the session's keys by itself, at step:attempt:tick. `"press"` in
  `session.json` does it for headless runs.
- `--world RUN`: begins in the world an earlier run left. `--stay`: leaves the server up afterwards.
- `$S send <run> <command>` runs a server command in a run that goes on and prints the answer; `$S send --key <run> mark`
  presses a key; `$S send <run> stop` ends it.
- `--profile`: a Java Flight Recorder file for each program.

A headless or unattended run without progress for two minutes is ended. Ctrl-C stops everything and still writes the
summary. Two runs at once do not disturb each other. The first run builds for some minutes; later ones take seconds.

**For the player.** The windows place themselves; there is nothing to click. The panel shows the step, what to watch, the
time left and the keys: K pause and go on, J repeat, N skip, M mark ("I noticed something"), C zoom, 1 to 5 the rating
when asked, T for a note in the chat. All can be bound otherwise. `/session goto 4`, `/session repeat` and so on do the
same as the keys. The recording's time `t` runs on during a pause, on purpose: everything is on one timeline.

## Analysing

Start with `sessions/runs/<run>/summary.md` (under 200 lines): what went wrong; the steps with their checks, ratings and
marks; every mark and note with what happened around it; things drawn off their course or missing; frame times; errors in
the logs. It is worked out from the recording alone; `$S summary <run>` does it again.

Then ask for values instead of reading files, which have hundreds of thousands of rows:

```
$S query <run>                                    the channels with columns, units and rows
$S query <run> events --step 3                    what happened
$S query <run> jumps --step 3                     off their course (also: vanished, problems, checks, notes, marks, logs)
$S query <run> server.players --from 41 --to 43   a time range
$S query <run> PlayerB.drawn --around "note 1" --within 5 --where thing=PlayerA
$S lag <run> PlayerA PlayerB                      how long after the server a window drew one seen from the other
```

At most 200 rows are printed, and how many there were; `--limit`, `--every` and `--stats` help. `--json` is for programs.

How to look for the cause of something:

1. Find the moment: a mark, a note (the time its chat was **opened** is nearer to what was seen than the time it was sent),
   a jump or an event.
2. `--around` it: which events were just before? What was the nearest state of everything?
3. Compare the server's channel and the window's for the same thing and time. Right on the server and wrong in the window:
   it is the drawing or the network. Wrong in both: the simulation.
4. Look at the same thing over the whole step and in other steps: does it happen at every such event, or once?
5. Something that is conserved (a speed, a count, an amount) is worth comparing before and after each event, **also when
   the summary lists nothing**: a fault may be too small for its limits.

## The recording

`sessions/runs/<name>-<date>-<time>/`, ignored by git:

| | |
| --- | --- |
| `summary.md` | |
| `run.json` | commit, uncommitted changes, product, patch, machine, options, result, and the columns and units of every channel |
| `events.jsonl` | one JSON object a line: `t`, `step`, `attempt`, `kind`, `by` and what belongs to the kind |
| `server.*.csv`, `<player>.*.csv` | the channels, with a header; `t,step,attempt` first |
| `pictures/`, `logs/` | |
| `share-1/`, `share-2/` … | with `--jobs`, each server's part; `query` and `summary` read them as one |

`t` is in seconds since the run began, the same for the launcher, the server and the clients. Everything written up to a
second before a crash is there.

| Channel | |
| --- | --- |
| `server.ticks` | tick, game time, how long the tick took, frozen, sprinting |
| `server.players`, `server.entities` | place, look, seat; place and speed |
| `<player>.frames` | frame time, game time, camera, memory, seat, dimension, and how long the recording took |
| `<player>.drawn` | where each player, item and thing was drawn, relative to `from`: what the viewer rides, or the viewer |
| `<player>.input` | keys and mouse |
| `network`, `server.messages` | bytes a second each way and the delay; by kind of message, if asked for |

Events are, among others: `pickup`, `step-begin`, `step-end`, `check`, `not-done`, `error`, `mark`, `note`, `rating`, `join`,
`disconnect`, `entity` (appears, goes), `seat`, `restart`, `picture`, `sound`, `screen`, `log`, and what the add-on writes.

What is drawn is what the game handed to its drawing, not the finished picture. If a renderer puts something elsewhere, give
it a value of its own, and take pictures.

## Using the tool for another mod

Put a `sessions/project.json` beside the mod, or name one with `--project FILE` before the command:

```json
{
  "mod": "tinymod",
  "gradlew": "gradlew",
  "versions": {"moddev": "2.0.150", "neoforge": "21.1.268"},
  "sources": ["src/main/java"],
  "resources": ["src/main/resources"]
}
```

Paths are relative to `root` (default `..`, from that file). `versions` can name a Gradle `catalog` and its entries;
`values` are what the mod's build puts into its `neoforge.mods.toml`, as an object or as names from the `properties` file;
`accessTransformers` lists files. `addon` names `sources`, a `server` class (`session.AddOn`: channels, events, names of
the mod's things, a simulated player that knows its keys) and a `client` class (`session.client.ClientAddOn`: where its
things are drawn, what a view is relative to). `tests/other-mod` is a whole small one without an add-on.

The part in the game is for NeoForge on Minecraft 1.21.1; `launcher.py`, `recording.py` and the format depend on neither.

## Changing the tool

`python3 -m unittest discover -s tools/session/tests` (about two minutes; `test_game.py` starts the game). If a session
needs something that every session could use, add it here or to the add-on, not to the session. Acceptance suites never
use this tool.
