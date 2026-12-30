# REGION-04 test session

The six checks of the [task spec](../../../docs/tasks/REGION-04-local-region-manager.md) ("Requester checks before accepting") as a session that runs itself: about 12 minutes in two game windows, then about 4 minutes in which the frame rate of `main` from before REGION-04 is measured for comparison. The product runs unchanged; the session is a second mod beside it.

## Start

From the worktree's root:

    prototypes/REGION-04/session/session.sh

It needs a Java 21 JDK, Python 3 and port 25570, and accepts the [Minecraft EULA](https://aka.ms/MinecraftEULA) for its own throw-away server. It builds, starts a server and two clients, which join and place themselves side by side (PlayerA left, PlayerB right). The first step starts by itself. Click into a window to use it, and press Esc or Cmd+Tab to free the mouse.

## During

The panel at the top right of each window says what to watch and the time left. These keys work in either window:

| Key | What it does |
| --- | --- |
| M | "I noticed something": marks the moment |
| K | pause, and go on |
| J | repeat this step |
| N | skip to the next step |
| 1 to 5 | rate the step when the panel asks (1 broken, 5 perfect), 8 s |
| C (hold) | zoom |
| T | type what you saw as a chat message; it is kept with the step and the time |

| Step | Spec check | By hand |
| --- | --- | --- |
| 1 Approach | 1 | |
| 2 Board each other's craft | 1 | in each window: get up (Shift), fly over, right-click a seat |
| 3 Fly away and back | 2 | |
| 4 Float beside a moving craft | 3 | in B's window: press nothing |
| 5 Throw an item | 4 | |
| 6 Throw during a jump | 4 | |
| 7 Build, leave, kill the server | 5 | in A's window: place three blocks |
| 8 Back after the kill | 5 | in B's window: get up, fly to the platform, walk on it |
| 9, 10 Frame rate at 12 and 32 chunks | 6 | leave the computer alone |

The server is killed on purpose at the end of step 7. Both games show a disconnect screen and join again by themselves within a minute; do not click.

After step 10 the games close and two new ones open for the comparison, which has only steps 9 and 10. Leave the computer alone until they close too.

## After

`run/session-<date>-<time>-<port>/analysis.md` has, for each step, the server's own checks, the ratings, marks and notes, every craft, player or item that a window drew off its course, everything that came into view or went, and the frame rates and memory of both builds.

What only a person can judge: whether it feels smooth, whether the Earth stays where it is, and whether the frame rates are acceptable.

## Parts of it

- `--step N --last M`: only those steps. Step 8 starts with step 7, as it needs the kill.
- `--no-baseline`, `--baseline-only`: without, or only, the comparison.
- `--headless`: no windows. The server plays both players, as a check of the session itself. `RATE=60` runs it at three times the speed, and `KEYS=step:attempt:tick:action` presses keys.

Ctrl+C stops everything. If a game does not start, `runClient.log`, `runClient2.log` and `server.log` in the session's directory say why.
