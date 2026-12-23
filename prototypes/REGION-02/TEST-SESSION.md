# REGION-02 test session (spec R7)

About an hour, two game windows on one machine. The session runs by itself: it sets up each situation,
brings you to your craft, seats you, records, and goes on after each step's time. Nothing is typed.

## Before

A Java 21 JDK and Python 3, and ports 25565, 25566 and 25567 free. The script accepts the
Minecraft EULA (https://aka.ms/MinecraftEULA) for its own throw-away server, as this project's other
development servers do.

## Start

From the repository worktree's root:

    prototypes/REGION-02/tools/session.sh

It builds, starts a fresh server, the delay proxy and two clients (PlayerA and PlayerB), which join by
themselves. The first step starts a few seconds after both are in.

One thing by hand, once: put the two windows side by side so that you can see both (press Cmd+Tab to
free the mouse, then drag).

## During

A panel at the top right of each window says which step this is, what to watch and the time left.
Keys work in whichever window has the focus, and either window's counts:

| Key | What it does |
| --- | --- |
| M | "I noticed something": marks the moment. Use it freely. |
| K | pause, and resume (time stops for the whole world) |
| J | repeat this step |
| N | skip to the next step |
| 1–5 | rate the step, when the panel asks (1 broken … 5 perfect); optional, 8 s |
| C (hold) | zoom in four times |

**Notes: type them in the chat.** Press T, type what you saw ("B's craft blinked when it merged"),
Enter. It is recorded with the step and the time into it, and the game answers "(noted at step N)".
Either window will do. The game's other keys do nothing while the chat is open. The step goes on while
you type, so for a long note press K first (pause) and again after. Chat is not available during the two
restart steps' disconnect; note it after you are back.

Time is sped up through the long coasts and, in the drift-apart-and-back steps, through the stretches where the
other craft is out of view; that is intended. In those steps the other craft leaves your view after about 15 s (the
game shows no craft beyond roughly 150 m; the merge is at 192 m, the split at 320 m), so the merge and split
are not seen as a craft: watch your own view, and mark any jump at them.

What to look for, everywhere: a craft or player jumping, stuttering, blinking out or ending up somewhere
else; being thrown out of a seat; your view shaking or flashing.

### The step you fly

In "Fly away and back yourself", player B is the pilot (click into B's window). The panel says which way
to go and when the craft split and merged. Press **I** to start the engine, **=** and **-** for the
throttle, and the **left and right arrows** to turn (the session sets these; they are normally on a
number pad). If nothing has split after three minutes, the script flies the step instead.

### The two restart steps

The server stops (or is killed) in the middle of a merge, on purpose. Both games show a disconnect
screen, then rejoin by themselves within about a minute. Do not click anything. Then check that you are
in the same seat, beside the same craft, moving as before, and rate it.

## After

The panel says the session is complete, both games close, the server stops, and the recordings are
analysed. Say that it is done: everything is in `prototypes/REGION-02/run/session-<date-time>/`
(`analysis.md` is the summary). Notes you typed in the chat are already in `analysis.md` (section "Notes typed in chat"); anything
else, say in your own words; the step number and roughly when are enough to find it.

## The control run (`--baseline`)

`prototypes/REGION-02/tools/session.sh --baseline --step 5` runs the same session, with the same
seating and the same two clients, but with the region code that moves things switched off: nothing
merges, splits, recentres or repositions a craft, and no one is seated again. The panel's
instructions about merges and splits then do not apply; only look at the view from your seat (turn
with the mouse, in third and first person) and type what you see in the chat. It is a control for the
camera problem, not a test of the prototype. It turned out not to be a clean control: it also drops
the sending of chunks to a craft's new place, so from the second sitting on the craft is where the
client has no chunks. Do not use it to say that the region code is or is not at fault.

## If something goes wrong

Ctrl+C in the terminal stops everything. To go on from step N:

    prototypes/REGION-02/tools/session.sh --step N

The client parts of this prototype have been compiled but never run in a game window (the machine that
built them cannot open one). If a game fails to start, or the panel never appears, or a game does not
rejoin after a restart, stop there: the logs in the session directory (`runClient.log`,
`runClient2.log`, `server-console.log`) say why.
