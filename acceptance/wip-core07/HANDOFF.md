# CORE-07 verifier handoff (2026-12-21, after R001)

For the next verifier session. Delete `acceptance/wip-core07/` once it is no longer needed, and in
any case before the node is accepted, since `accept` merges this branch into `main`. Implementers
never read `acceptance/`.

## Where things stand

- Suite `acceptance/CORE-07/v1` is frozen (tag on `5310f0d`); `docs/verification/CORE-07/suite.md`
  records it. 414 cases.
- `docs/verification/CORE-07/R001.md` (`9fd11fe`): candidate C2 `c6ac9a9`, contract `40e0bc3`,
  verdict **fail**, not final. 412 pass. F1 (hyperbolic coast, real) and F2 (powered coast,
  negligible) are both R3.4's floor on `error`, for the implementer to fix.
- **CR-2 (proposed)** in R001: R2 B2 cannot be met on very short intervals in the ceiling case. The
  user has been told and has **not decided** yet. If approved, a planner session writes it into the
  spec and the user runs `approve`.

## Next steps

1. **C3 `fc7fdeb` is waiting.** It appeared after R001; only its subject line has been seen. Check for
   anything newer: `git log --grep='^CORE-07: candidate' node/CORE-07-event-detection`.
2. When CR-2 is decided: update `ProviderTest` (the excusal in `checkBound` and `widerJitter`
   implements the proposed wording only where B2 is impossible; replace it with what was approved),
   then freeze v2 with a new manifest, tag and `suite.md` entry giving the reason.
3. Evaluate the newest candidate as R002. It must contain the current contract revision. A candidate
   that only fixes F1 and F2 can be evaluated with v1 while CR-2 is open, but that report cannot be
   final.
4. Mutation testing, when the user asks (see below).

## Mutation testing

The user asked for it, was given an estimate of 30 to 40 minutes, then said **not right now**. Wait
to be asked again.

Plan: about 30 single-bug mutants of the throwaway implementation in `scratch/` (never of candidate
source: reading it would compromise the suite's independence). A full suite run takes about 105 s;
run about five mutants at once. A mutant that survives means a gap: add a test from the contract,
which makes a new suite version, and re-evaluate. It cannot probe mechanisms the scratch code lacks.

Mutant ideas: no search margin; half-width `(b − a)/2`; bound ends off by one; failure not located
to the microsecond; work limit reports past its prefix; acceleration of intermediate bodies left
out; shell exclusion wrong at the threshold; extremum ignores window ends or tolerance; apsides lost
or doubled at hop ends; `insideAtStart` uses `<`; clock passes an event; same-instant order wrong;
`replace` keeps old events or discards unrelated ones; no initial notices, or remade on `replace`;
revision not raised; `isCurrent` ignores revision; `predictableUntil` ignores warp eligibility,
accuracy or `committedUntil`; horizon not maintained; `SEARCH_LIMIT` does not hold the clock;
`PREDICTION_END` missing; missing argument checks; `bound` error too small or above the ceiling.

## Running

The scratch implementation passes v1 in full. With `S` a scratch directory and `W` this worktree:

```sh
export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
J=$JAVA_HOME/bin
CP=$(find $HOME/.gradle/caches/modules-2 -name '*.jar' | grep -E 'junit-(jupiter|platform)|opentest4j|apiguardian|jspecify' | grep -vE 'sources|javadoc' | tr '\n' ':')
mkdir -p $S/scratchcls $S/suitecls $S/runner
$J/javac -d $S/scratchcls $(find $W/core/src/main/java $W/acceptance/wip-core07/scratch -name '*.java')
$J/javac -Xlint:all -Xlint:-processing -Werror -d $S/suitecls -cp "$S/scratchcls:$CP" $W/acceptance/src/test/java/core07/*.java
$J/javac -d $S/runner -cp "$CP" $W/acceptance/wip-core07/runner/Run.java
$J/java -Dlimit=300 -cp "$S/runner:$S/suitecls:$S/scratchcls:$CP" Run core07   # in the background
```

`$W/core/src/main/java` must be a tree without CORE-07 code (this branch's, not the candidate's).

Evaluation, in `.claude/worktrees/eval-CORE-07` (now holding C2 with v1's files untracked under
`acceptance/`; remove those before restoring a suite that drops or renames files):

```sh
git -C $E checkout --detach <candidate>
git -C $E restore --source=acceptance/CORE-07/v<n> -- acceptance
export GRADLE_USER_HOME=$S/gh GRADLE_RO_DEP_CACHE=$HOME/.gradle/caches
G=$(echo $HOME/.gradle/wrapper/dists/gradle-9.9.4-bin/*/gradle-9.9.4/bin/gradle)
$G -p $E --offline --no-daemon --rerun-tasks :core:checkCoreBoundary :core:check
$G -p $E --offline --no-daemon :acceptance:test --rerun --tests 'core07.*'   # about 1 min
```

The wrapper itself cannot lock `~/.gradle` in the sandbox. Counts and printed `CR-2:` lines are in
`$E/acceptance/build/test-results/test/TEST-core07.*.xml`. `:core:test` shows `NO-SOURCE` because the
verifier cannot read development tests.

## Read so far

As listed in `suite.md`, and after the freeze: C2's candidate message. No candidate diff or source.
