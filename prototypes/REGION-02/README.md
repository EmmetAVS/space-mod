# REGION-02 prototype: regions that merge and split as craft meet and part

Evidence for roadmap node REGION-02, not product code. The requirements are in
`docs/tasks/REGION-02-region-convergence.md`; the design and decisions in
`docs/exec-plans/`; the report in `docs/decisions/`.

A standalone build that compiles the product's current `core` and `mod` sources with the prototype's own.
Nothing in the root build includes it.

## Replaced product files

| File | Why |
| --- | --- |
| `spacemod/craft/CraftEntity.java` | hooks the prototype needs inside the entity: a positioner called within the craft's own tick, so that riders are placed right after it; the client's shift of everything a frame is drawn from; and a listener for seat changes, since the game saves no seats. Changes are marked `REGION-02`. |

The copy is of the file at commit `27f6608`.

## What is where

`src/main/java/region02/`

- `math/`: the merge and split decisions, the scenarios' orbits and a simulator of both, with no Minecraft.
- `Registry`, `Region`, `RegionManager`: regions and their members, seats and floating players, in a file
  of the prototype's own written atomically.
- `Transfer`, `HaltPoint`, `Recovery`: one sequence of named steps for every transfer, where it can be
  stopped, and what the next start does about it.
- `Occupants`: records seats and floating players, and puts returning players back.
- `restart/`: the server's side of the restart cases.
- `session/`, `client/`: the two-player session.
- `gametest/`, and `src/test/`: tests.

## Commands

From the repository root:

    ./gradlew -p prototypes/REGION-02 build runGameTestServer          # tests, with the product's GameTests
    ./gradlew -p prototypes/REGION-02 scenarioTable                    # results/scenarios.md
    ./gradlew -p prototypes/REGION-02 writeServerLaunch
    python3 prototypes/REGION-02/tools/restarts.py                     # results/restarts.md, about 20 minutes
    python3 -m unittest discover -s prototypes/REGION-02/tools
    prototypes/REGION-02/tools/session.sh --headless                   # every session step, no windows
    prototypes/REGION-02/tools/session.sh                              # the session (TEST-SESSION.md)

As an operator on a server running the prototype: `/region02 scenario <name>`, `regions`,
`orbit <craft> earth circular <km>`, `kick <craft> vx vy vz`, `sit <craft>`, `procedure distant|near`,
`mitigation on|off`, `projected on|off`, `thresholds mergeH mergeV splitH splitV`, `log start|stop`.
