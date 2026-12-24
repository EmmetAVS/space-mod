# REND-05 test session

About 25 minutes, one game window. Other spacecraft approach and pass yours; you watch, mark anything odd and
rate. It runs by itself.

**The game's drawing code has never run in a window** (the agent's sandbox cannot open one). Only the server
side has been rehearsed. So check the first step before you settle in: see [If something is
wrong](#if-something-is-wrong).

## Start

From the repository's root (this worktree), in a normal terminal:

    JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home prototypes/REND-05/tools/session.sh

It needs ports 25565, 25566 and 25567 free. It builds (a few minutes the first time), starts a server, a delay
proxy and the game, and the game joins by itself. Make the window large before the first step if you like
(a height near 1080 pixels suits the measurements best), then leave its size alone.

## During the session

You sit in a craft, or in a few steps float beside it. **You do not fly or steer anything.** The panel at the
top right says what is happening. An arrow at the screen's edge points to the craft to watch, and in most
steps the view turns to follow it by itself; the mouse does nothing then.

| Key | Does |
| --- | --- |
| M | Mark: you noticed something just now. Press it as often as you like. |
| 1 to 5 | Rate, when the panel asks: 1 broken, 5 nothing wrong. It goes on by itself after 8 s. |
| T | Type a note about the current step, then Enter. |
| K | Pause or go on. |
| J | Repeat this step. |
| N | Skip this step. |

**What to mark:** the other craft jumping or hopping, flickering, showing twice or not at all, shaking, changing
size or brightness suddenly, drawn in front of something it should be behind, or anything else that shows it
is not one solid thing moving smoothly. A note saying what and roughly how far away it was is very useful.

Many scenarios are shown twice in a row as "drawing 1" and "drawing 2". They differ in how the craft is drawn.
The panel says which was which afterwards. Rate each on what you see.

The last steps are picture checks: the other craft is bright magenta, your own hull is not drawn, and the game
may run slowly. Just watch; there is no rating.

## The end

The game closes by itself, the server stops, and the script prints where the recordings are and writes
`analysis.md` there. Tell the implementer that you have finished; you do not need to read or send anything.

## If something is wrong

- **In the first step, no other craft ahead, no panel, or a black or broken picture:** press Ctrl-C in the
  terminal and tell the implementer. Nothing else is needed; the logs are in the session directory it printed.
- **The game closes or crashes part way:** run the same command with `--step N`, where N is the step you were
  on (the number at the top of the panel).
- **"The build failed" or "The server did not start":** tell the implementer; the message names the log.
- **A port is taken:** another Minecraft server or an earlier session is still running. Close it and start again.
