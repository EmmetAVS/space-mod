# CORE-11 verifier handoff

Temporary note. Delete it in the commit that adds R003, so that it does not reach `main`.

## State

- Suite frozen: tag `acceptance/CORE-11/v1` (`607b9cd`), record in `suite.md`.
- R001: candidate C1 `fail` (R7). R002: candidate C2 `2cb9107`, final evaluation, `incomplete`.
- R002 passed everything the verifier can run, including the held-out set. **Nothing needs rerunning
  while C2 is the latest candidate and the contract revision is `3bdc9c9`.**

## Next action: R003, after the requester's results

Waiting for the requester to run, on `2cb910722818760f406b4954d850da3adf2d54a9` with no uncommitted
change, the two commands under "Needed for a `pass`" in R002 (development tests; engine `envelope`
benchmark, at most 518.8 ns). The requester was given them on 2026-12-22.

- **Engine benchmark: received, meets the limit.** Run by the requester in the node worktree:
  `PropagatorBenchmark.envelope -f 5 -wi 5 -i 10 -prof gc -bm avgt -tu ns`, JMH 1.37, JDK 21.0.13.1:
  **445.376 ± 0.947 ns/op** (99.9%, 50 samples; min 443.217, max 453.612), 1482.875 B/op.
  `./gradlew :core:jmhJar` before it: `BUILD SUCCESSFUL`, 1 task executed, 7 up to date.
- **Development tests: the requester reported "build succeeded"** on 2026-12-22, in reply to the
  request to run `./gradlew build :core:slowTest --rerun-tasks`. No output was sent. The node branch
  head was then `2cb9107`.
- **Not yet confirmed:** that the node worktree was on `2cb9107` with `git status --short` empty.
  Asked; R003 is `pass` once the requester confirms it.

Then write `R003.md` as R002 plus those results, marked as run by the requester, with their output
and the commit they ran on:

- both pass: `Verdict: pass`, `Final evaluation: yes`;
- either fails: `Verdict: fail`, with the failing test or the measured mean;
- either missing, or run on another commit or with changes: `Verdict: incomplete`.

Check with `tools/harness/check-invariants CORE-11`; M3 should pass after a `pass`. Acceptance is the
requester's command, never the verifier's.

The requester remarked that an earlier 457 ns reading came from a busy machine. That was the suite's
stand-in workload, not the engine's benchmark; the same code has read 424 to 483 ns on it.

## If a newer candidate appears

`git log --grep='^CORE-11: candidate' node/CORE-11-exact-time-propogation`, then evaluate it afresh
with the commands in R002, in `.claude/worktrees/eval-CORE-11`:

```sh
git checkout --detach <candidate>
git restore --source=acceptance/CORE-11/v1 -- acceptance
```

That worktree now holds C2 with the restored suite. Those untracked suite files do not block a
checkout and need no cleanup.

## Running in the sandbox

`~/.gradle` is not writable, so use a copy in `$TMPDIR` (it may have been cleared):

```sh
export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
export GRADLE_USER_HOME=$TMPDIR/gradle-home
# if missing: cp -cR ~/.gradle/wrapper ~/.gradle/caches $GRADLE_USER_HOME/ and delete *.lock, *.lck there
./gradlew --offline --no-daemon ...
```

The held-out snapshot is `~/.local/share/space-mod/heldout/CORE-01/1734079c16a53b99`. The CORE-01
suite with it takes about 17 minutes, so run it in the background.
