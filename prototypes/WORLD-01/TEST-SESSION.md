# WORLD-01 test session (spec R7)

About half an hour, two game windows on one machine. The session runs by itself: it seats you, flies, and goes on
when a step is over. Nothing is typed except notes.

## Before

A Java 21 JDK and Python 3, and ports 25565, 25566 and 25567 free. The script accepts the Minecraft EULA
(https://aka.ms/MinecraftEULA) for its own throw-away server, as this project's other development servers do.
Connect the computer to mains power (the script refuses to start on battery) and close other heavy programs: how long the picture stands still is measured.

## Start

From the repository worktree's root:

    JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home prototypes/WORLD-01/tools/session.sh

It builds, makes the terrain the session flies over (some minutes, only the first time), and starts a server, a delay
proxy and two clients (PlayerA and PlayerB), which join by themselves. The first step starts a few seconds after both
are in.

One thing by hand, once: put the two windows side by side so that you can see both (press Cmd+Tab to free the mouse,
then drag). Do not cover or minimise a window: macOS slows it down.

## During

A panel at the top right of each window says which step this is, what to watch and the time left. Keys work in the
window that has the focus, and either window counts:

| Key | What it does |
| --- | --- |
| M | "I noticed something": marks the moment. Use it freely. |
| K | pause, and resume |
| J | repeat this step |
| N | skip to the next step |
| 1–5 | rate the crossing when the panel asks (1 unusable … 5 could not be better) |
| T | type a note in the chat ("the sky was black for a moment"), Enter. It is kept with the step and the time |

The first six steps show one crossing in three ways, up and then down. Please rate each of them: the panel says after
the sixth which way was which. In all other steps the rating is optional.

What to look for, at the moment the world changes: a loading screen, a blank or wrong picture, the picture standing
still, your craft or the other player missing, a jump in where you look, the sky or the Earth appearing late.

Two steps ask for something:

- **Watching from the ground** (twice, once in each window): follow the other craft with the mouse and press M when you
  lose it and when it is back.
- **Keys and mouse across the crossing**: going up, hold W and move the mouse in circles until after the crossing.
  Before coming down, press T and leave the chat open.

- **Your own arm and the other player** must stay lit all the way up and down. They used to turn black above 2 km.
- **Up to 18 km** (step 16): the sky should not change at the crossing, 3 km. Between 3 and 12 km space and the planet
  should come through gradually. Does it, and is the change in the right place?

In every step: is the other player ever missing from a craft you can see? The recording now notes that for each frame.

- **All the way to a high orbit** (steps 27 to 30, about three minutes each): the Sahara with two craft, the Sahara
  with both of you in one, then the same two from Cape Canaveral. You end on a circular orbit at 20,000 km. F5 shows
  the craft from outside, K stops the flight so that you can look around, N goes to the next step.
  Over the Sahara, about 19 s after the start (8 km up), the ground used to turn from sand to white in one frame. Now
  clouds should gather slowly below you until about 16 km, and nothing should jump.

In steps 25 and 26 the game looks around and takes pictures by itself. Leave the mouse alone.

Things that are as they are and not faults: the planet is one flat colour from low down (the site is in the Sahara, and
the map has one point for 20 km); the orbit's panel appears only once space is mostly seen; the engine makes no flame or sound, nothing collides, and below 3 km the
ground fades into the sky within the render distance.

## After

The panel says the session is complete, both games close, the server stops, and the recordings are analysed. Say that
it is done, with anything you did not type as a note: everything else is in
`prototypes/WORLD-01/run/session-<date-time>/` (`analysis.md` is the summary, `clientA/pictures/` the pictures).

## If something goes wrong

Ctrl+C in the terminal stops everything. To go on from step N (**27 for the flights to a high orbit**, four steps, about 13 minutes):

    JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home prototypes/WORLD-01/tools/session.sh --step N

What was changed after the last session has been compiled but not yet drawn in a game window, because the agent that
builds it cannot open one. If a game does not start, crashes, or the panel never appears, stop there and say so: the
logs in the session directory (`runClient.log`, `runClient2.log`, `server-console.log`) say why.
