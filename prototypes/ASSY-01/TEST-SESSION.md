# ASSY-01 test session

About 15 minutes in one game window. You watch, and now and then open a chest or break four blocks.

## Start

In a terminal, in the folder of this branch
(`.claude/worktrees/ASSY-01-custom-assembly-prototype`):

    python3 prototypes/ASSY-01/tools/session.py

It downloads Create, Mekanism, Applied Energistics 2 and Immersive Engineering the first time, builds,
starts a server and the game, and joins. The first run takes several minutes before the window shows the
world. You type no command and build nothing.

## During the session

A panel at the top right says what is happening, what to look at and, when you must act, what to do.
You are in creative mode and flying (double-tap space if you drop; space up, shift down).

| key | |
|---|---|
| M | I noticed something (marks the moment) |
| 1–5 | rate the step: 1 broken, 5 as you would expect |
| T, then type, then Enter | a note on the step |
| K | pause, and again to go on |
| J | repeat the step |
| N | skip the step |

At one step the server stops and starts again. The game loses its connection and joins again by itself;
do nothing. At the end the game closes by itself.

## Afterwards

The terminal prints where the logs and `analysis.md` are (`prototypes/ASSY-01/run/session-…`). Nothing
more is needed from you; the implementing agent reads them there.

## If something is wrong

- **The game closed or froze:** run the command again with `--step N`, `N` being the number at the top of
  the panel when it happened.
- **A step looks stuck:** press N.
- **"Port in use":** another Minecraft server is running; stop it and start again.
- **It does not start at all:** keep the session folder the terminal names; its logs say why.
