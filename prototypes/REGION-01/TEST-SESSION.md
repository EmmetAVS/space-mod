# REGION-01 test session (spec R5)

About 40 minutes, two game windows on one machine. The session runs by itself: it seats you, moves
you, sets up each situation, records, and goes on after each step's time.

## Before

A Java 21 JDK and Python 3, and ports 25565, 25566 and 25567 free. The script accepts the
Minecraft EULA (https://aka.ms/MinecraftEULA) for its own throw-away server, as this project's other
development servers do.

## Start

From the repository worktree's root:

    prototypes/REGION-01/tools/session.sh

It builds, starts a fresh server, the delay proxy and two clients (PlayerA and PlayerB), which join by
themselves. The first step starts five seconds after both are in.

One thing by hand, once: put the two windows side by side so that you can see both (press Cmd+Tab to
free the mouse, then drag). The window manager places them, so the script cannot.

## During

A panel at the top right of each window says which step this is, what to watch, the time left, and how
far away the other craft is. Keys work in whichever window has the focus, and either window's counts:

| Key | What it does |
| --- | --- |
| M | "I noticed something": marks the moment. Use it freely; nothing to type. |
| K | pause, and resume |
| J | repeat this step |
| N | skip to the next step |
| 1–5 | rate the step, when the panel asks (1 broken … 5 perfect); optional, 8 s |
| C (hold) | zoom in four times |

Looking around with the mouse is welcome; nothing else is needed. Keep both windows visible (they keep
running without the focus). The session speeds time up in some steps; that is intended.

What to look for, everywhere: the other craft or player jumping, stuttering, blinking out, or ending up
somewhere else; being thrown out of a seat; the view shaking.

## After

The panel says the session is complete, both games close, the server stops, and the recordings are
analysed. Tell me it is done: everything is in `prototypes/REGION-01/run/session-<date-time>/`
(`analysis.md` is the summary). If you noticed something you want to describe, say it in your own
words; the step number and the second are enough to find it.

## If something goes wrong

Ctrl+C in the terminal stops everything. To go on from step N:

    prototypes/REGION-01/tools/session.sh --step N

The client parts of this prototype have been compiled but never run in a game window (the machine that
built them cannot open one). If a game fails to start or the panel never appears, stop there: the logs
in the session directory (`runClient.log`, `runClient2.log`, `server-console.log`) say why.
