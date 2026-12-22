# CORE-11 verifier handoff (paused 2026-12-21, suite NOT frozen)

This note is under `acceptance/`, not `docs/verification/`, so that the implementer cannot read it.

## State

- The suite in `acceptance/core11/` is a committed draft. There is **no tag, no `suite.md`, no
  manifest and no report**.
- Candidate **C1 (`1761c50`) now exists** on the node branch. It appeared while the suite was being
  written and was noticed only at handoff; its message and diff have not been read. Freeze the suite
  before looking at it beyond that.
- Contract revision: `git log -1 --format=%H main -- <spec and contract documents>`; record it at freeze.
- **The evaluation worktree is NOT clean.** The command that would have removed the leftovers was
  denied, so they are still in `eval-CORE-11`, all untracked or build output:
  `core/src/main/java/spacemod/motion/` (the throwaway implementation, see below),
  `acceptance/core11/` (a copy of the draft suite), and `core/build`, `acceptance/build`, `mod/build`
  (they contain the throwaway classes). **Remove all of them before evaluating any candidate**: an
  untracked `spacemod/motion` would block the candidate's checkout or be compiled into it.

## Running

`~/.gradle` and `core/` of the verify worktree are not writable, so build in `eval-CORE-11`:

```sh
export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
export GRADLE_USER_HOME=$TMPDIR/gradle-home
# once: cp -cR ~/.gradle/wrapper ~/.gradle/caches $GRADLE_USER_HOME/ ; delete *.lock and *.lck there
# before freeze, copy acceptance/core11 from the verify worktree into eval/acceptance/
./gradlew --offline --no-daemon -I acceptance/core11/core11.init.gradle :acceptance:core11Test --continue -i
```

Other tasks: `core11ModTest`, `core11Performance` (both written, **never run**).
`-Pcore11.ideal=true` runs the coast, hop and body tests on the rounded reference (never run;
`SelfCheckTest.exactPathsMeetBothStatements` did pass: S1 2.0, S2 1.8).

## Validation so far

Validated against a throwaway `spacemod.motion` written from the spec: `propagate` = KeplerPropagator
at `micros / 1e6` plus the first-order remainder in position and velocity; `HopCoast` = R5.1's loop;
`FlightPath`, `BodyCatalog`, the mod and the propagator unchanged. Recreate it in eval (untracked) and
delete it afterwards.

Confirmed:
- S1 on the earlier propagator reproduces the spec's "On main" 5025, 45586, 4775.
- With the wrapper, reference cases read 4788, 45475, 26 (DR-002 "remainder only").
- The reference agrees with CORE-01's fixtures to 6e-19 (the `chained` group is excluded: those rows
  are solved for the sum of the steps, not the printed `dt`).
- R2.1, R2.2, R5.1, R5.5, CORE-06 R5 equalities, determinism and API tests pass on the wrapper.
- Expected failures on the wrapper: smoothness from far out (needs R4), bodies, R5.2, R5.3, R7 docs,
  and flight families with coasts or multi-day burns.

## Open items, in order

1. **`PropagatorTest.invalidRadialAndDiagnosticSettings` did not finish** in the last run (over
   10 minutes; stopped). It had failed with `NumberFormatException` in `C.elements` on non-finite
   input; after adding a finiteness guard it goes further and apparently loops or is very slow,
   probably in `C.move` / `Ref` or a `BigDecimal` operation on extreme magnitudes (not confirmed).
2. After that guard fix, `SmoothFlightTest` and `SmoothBetweenTest` have **not been rerun**. The scan
   windows are now clamped to their interval. Before that, the fixed and turning burn families showed
   violations that the samples inspected placed in the preceding day-29 coast; check that only
   multi-day burns (`low-thrust-*`) still violate on the wrapper. `flight-random-burn` passed (44.7).
3. `relativeDistancesOfPoweredCraft` passed (138.2). `relativeDistances` fails on the wrapper,
   presumably through the unchanged body paths; confirm with `-Pcore11.ideal=true`.
4. Run `core11ModTest`, `core11Performance`, and check `:mod:runGameTestServer` works in the sandbox.
5. No mutants run yet (policy §5 is proportionate; consider: no remainder, position-only remainder,
   wrong sign, `>=` in the hop loop, flag always true).
6. Write `docs/verification/CORE-11/suite.md`, `acceptance/CORE-11.MANIFEST.sha256`, commit, tag
   `acceptance/CORE-11/v1`, then look for candidates.

## For the freeze record

**CORE-06 assertions superseded** (run `core06.*` unchanged and accept only these failures): coast
position/velocity bit equality with `KeplerPropagator` when `μ > 0`, i.e. failure messages starting
`R4 position` or `R4 velocity at` (not `R4 velocity, mu = 0`), in `CoastTest.assertIsCore01` callers
and `MultiIntervalTest.checkInterval`. `RangeFlagTest.coastsFollowCore01` uses whole seconds and
should still pass.

**CORE-01 suite v2:** no bit-fixing assertions identified; none to be excepted. Held-out
`1734079c16a53b99` at final evaluation only. Do not edit `acceptance/build.gradle.kts` (manifested).

Also run `core03.*` and CORE-06 `performanceTest` (R8).

**Interpretations:** S2's `m` is the periapsis when the pair can straddle it, else the nearer end;
for short powered pairs a lower bound from the end speeds. R2.3 checks position and velocity only.
R2 beyond `2^53` µs is reported, not asserted. R7 is a text check plus reading by hand.
"Earlier propagator" is built from git at `3bdc9c9` into package `core11.earlier`, unread.

## Finding: existing CORE-01 limit violation on main

`KeplerPropagator` at `413602d`, inside the supported range, exceeds CORE-01's velocity limit by 1.9 %
(7.19e-5 m/s against 7.05e-5), checked independently at 70 digits:
`mu=4.855485418516936E15`, `r=(-205701.4295842653, -19020.214859373962, -154584.8034658845)`,
`v=(154321.29224506073, 20512.044880631558, 115705.27377180841)`, `dt=0.8881040801066669`.
The span ends at about 0.001 `|r0|`, so R4 allows the candidate to change it, and R4 requires CORE-01's
contract to be met. `nearRadialSpans` asserts it. CORE-01's own suite and held-out set did not catch it.

## Questions for the requester (decide before the final report)

1. Criterion 6 says all other `core` and `mod` tests pass, but the verifier's sparse checkouts have no
   development tests. Should the candidate message count as that evidence, or will the requester run them?
2. R6's B was measured on the engine's `envelope` workload, whose data is under `core/src/test`.
   The suite measures its own 2000-case envelope. Is that acceptable, or will the requester run the
   engine's benchmark on the candidate?

Without an answer to these, criterion 6 and possibly R6 are "not run", so the verdict is `incomplete`.
