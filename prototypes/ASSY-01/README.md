# ASSY-01 prototype: a built structure into a craft and back

Evidence for roadmap node ASSY-01, not product code. The requirements are in
`docs/tasks/ASSY-01-custom-assembly-prototype.md`, the design in `docs/exec-plans/`.
A standalone build: nothing in the root build includes it, and it compiles no product source.

So far this holds only the planning spike (`src/main/java/assy01/spike/`), whose results are in
`planning/spike-results.md`. The ExecPlan says what becomes of each file.

From the repository root:

    ./gradlew -p prototypes/ASSY-01 runGameTestServer     # lines starting ASSY01 in the output
    ./gradlew -p prototypes/ASSY-01 writeServerLaunch
    prototypes/ASSY-01/spike.sh                           # three servers ended abruptly, then read again
    python3 prototypes/ASSY-01/tools/fetch_mods.py        # downloads four existing mods into build/mods
    ./gradlew -p prototypes/ASSY-01 writeGameTestServerLaunch
    python3 prototypes/ASSY-01/tools/mods.py              # one server per mod, side by side, under a minute

The mods are test inputs only. They are not committed or redistributed, and the prototype runs without them.

In a sandbox that cannot write to `~/.gradle` or to Java's default temporary directory, see the
ExecPlan's "Concrete Steps".
