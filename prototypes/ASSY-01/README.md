# ASSY-01 prototype: a built structure into a craft and back

Evidence for roadmap node ASSY-01, not product code. The requirements are in
`docs/tasks/ASSY-01-custom-assembly-prototype.md`, the design in `docs/exec-plans/`, and what was found in
`docs/decisions/ASSY-01-assembly-procedure.md`. A standalone build: nothing in the root build includes it,
and it compiles no product source.

## Running it

From the repository root:

    ./gradlew -p prototypes/ASSY-01 runGameTestServer        # the vanilla tests, without other mods
    python3 prototypes/ASSY-01/tools/fetch_mods.py           # Create, Mekanism, AE2, Immersive Engineering
    ./gradlew -p prototypes/ASSY-01 writeGameTestServerLaunch
    python3 prototypes/ASSY-01/tools/mods.py                 # one server per mod and one with all four
    ./gradlew -p prototypes/ASSY-01 writeServerLaunch
    python3 prototypes/ASSY-01/tools/restarts.py             # stops and restarts real servers
    python3 prototypes/ASSY-01/tools/measure.py              # timings and sizes
    python3 prototypes/ASSY-01/tools/session.py              # the requester's session (TEST-SESSION.md)
    python3 prototypes/ASSY-01/tools/session.py --headless   # the same, without a window

The mods are test inputs only. They are not committed or redistributed, and the prototype runs without them.
`results/` holds what the last runs wrote. In a sandbox that cannot write to `~/.gradle` or to Java's
default temporary directory, see the ExecPlan's "Concrete Steps".

## In a world, by command

`/assy01 fixture`, `/assy01 assemble box <from> <to>`, `/assy01 assemble connected <start> <from> <to>`,
`/assy01 move <craft> <dx> <dy> <dz>`, `/assy01 tilt <craft> <degrees> x|y|z`,
`/assy01 disassemble <craft> [upright|lying]`, `/assy01 list`, `/assy01 census`.

## Where things are

In `src/main/java/assy01/`: `Mover` (blocks out and in), `Operation` (the two operations), `Recovery`,
`CraftStore` (records), `Checks` and `Choice` (what may be taken), `Fit` and `Turn` (where a craft goes),
`mods/` (what another mod keeps outside its blocks, and what a turn does to its multi-blocks), `census/` (the independent count), `Solid`, `Walls`,
`Aboard`, `Carry` and `Rider` (a held craft solid to players, and carrying them), `client/` (drawing, riding
and the session's panel), `session/`, `restart/` and `measure/` (the harnesses), `test/` and `modtest/`
(GameTests). `planning/` holds what the planning stage found.
