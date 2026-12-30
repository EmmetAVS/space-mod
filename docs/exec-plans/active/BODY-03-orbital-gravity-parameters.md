# Move bodies with the sum of both gravity parameters

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node BODY-03 (`docs/roadmap.md`). The binding requirements are in `docs/tasks/BODY-03-orbital-gravity-parameters.md`; where this plan differs from that file, that file governs. This plan restates the first version of that spec, dated 2026-12-27.

## Purpose / Big Picture

The simulation has three bodies: the Sun, the Earth and the Moon. Each has a gravity parameter, written `mu` in the code (the gravitational constant times the body's mass, in m³/s²). The catalog moves the Moon about the Earth, and the Earth about the Sun, along fixed ellipses, and today uses only the parent's `mu`. Two bodies that attract each other actually move relative to one another according to the sum of the two. After this change the Moon circles the Earth in 27.285 days instead of 27.452 (the real value is 27.32), it still keeps one face toward the Earth, and later work on patched conics and Lagrange points starts from the right motion. You can see it by asking the catalog for the Moon's state after 2,357,389.941 seconds and finding it back where it started.

## Progress

- [x] (2026-12-27) Spec and ExecPlan drafted; prototype of the change run against the core tests and reverted.
- [x] (2026-12-27) Requester approved.
- [x] (2026-12-27) Milestone 1: the rule and its four uses in `core`, with development tests.
- [x] (2026-12-27) Milestone 2: event tests, mod tests, game tests, documentation.
- [x] (2026-12-27) Candidate commit `BODY-03: candidate C1`.
- [x] (2026-12-28) Report R001 (C1 incomplete, no defect found). Merged `main` with REGION-04, rechecked R8 on what it added, reran the development tests; candidate C2.
- [x] (2026-12-29) Report R002 (C2 fails only criterion 7: the older server suites were already failing on `main`; CR-1 proposed). The requester rejected CR-1; BODY-03 waited for CORE-17, now `done` and merged.
- [x] (2026-12-29) Development tests rerun on the tree with CORE-17; candidate C3.
- [x] (2026-12-30) Report R003 (C3 incomplete, no defect found: `main` gained WORLD-01). Merged `main`, rechecked R8 on what it added, reran the development tests; candidate C4.

## Surprises & Discoveries

- Observation: changing the four uses breaks only tests that write the old value down. On the planner's prototype, `./gradlew :core:test` ran 691 tests with 9 failures, in `BodyCatalogTest`, `BodyRotationTest`, `SmoothnessTest` and `UnchangedSpansTest`. All tests in `spacemod/events` passed unchanged.
  Evidence: after giving the first three the new value in their own expectations, one failure remained, `UnchangedSpansTest.earthAndMoonStatesAreUnchanged`, which compares a hash of catalog states.
- Observation: the `SmoothnessTest` failure is the test's own. Its sampling of the rails computes the allowed acceleration from the parent's `mu` (near line 464). With `orbitMu` it passes. The first-difference ratio it printed for the Moon was 26.9 against a limit of 2048.
- Observation: `./gradlew :mod:test` could not run in the planner's sandbox: `:mod:createMinecraftArtifacts` failed with `java.net.ConnectException` while fetching Minecraft files. Mod test effects below come from reading the sources.
- Observation: two accepted acceptance suites compare catalog states with earlier builds (public freeze records: `docs/verification/CORE-13/suite.md`, "R3"; `docs/verification/CORE-14/suite.md`, "R9"). The spec therefore supersedes statements of CORE-13 and CORE-14 as well as those the roadmap names.

## Decision Log

- Decision: the one rule is a public method, `BodyCatalog.orbitMu(String id)`.
  Rationale: the rails, the event search and tests all need it, in three packages; a method keeps them from repeating the sum. A new field on the `Body` record would change its constructor for no gain.
  Date/Author: 2026-12-27, planner.
- Decision: the Earth's orbit about the Sun also takes the sum (Sun plus Earth, not including the Moon).
  Rationale: the roadmap says every orbit. It changes the Earth's period by 1.5 parts in a million. Adding the Moon would be a barycentre model, which is out of scope.
  Date/Author: 2026-12-27, planner.
- Decision: the spec states bit equality between `BodyCatalog.state` and `ExactPropagation.propagate` from the state at the epoch.
  Rationale: CORE-11 already required this with the parent's parameter, and both are callers of one shared function.
  Date/Author: 2026-12-27, planner.
- Decision: no migration of existing worlds.
  Rationale: no body state is saved; keeping old positions would need a second model. The RMAP-5 record accepted that the Moon jumps.
  Date/Author: 2026-12-27, planner.

- Decision: CR-1 of report R002 (except the server cases that also fail on `main` from criterion 7) is rejected; the criterion stands.
  Rationale: the suites are repaired by a node of their own, CORE-17. Recorded in the roadmap's change history.
  Date/Author: 2026-12-29, requester.

## Outcomes & Retrospective

Implemented as planned. All development tests, `./gradlew build`, the game tests and the server smoke run pass. Two departures: the test of spec R2's bit equality is in `BodyCatalogTest`, not in place of the removed hash test in `UnchangedSpansTest`; and the 82 m and 0.6 m sentence in `docs/orbit-engine.md` was removed, not measured again (R8 allows either). In the sandbox the Minecraft tasks run offline after copying `~/.gradle/caches/neoformruntime` into the temporary Gradle home.

## Context and Orientation

The repository is a Gradle build (`./gradlew` is its checked-in launcher) with a module `core`, simulation code with no Minecraft dependency, and a module `mod`, the Minecraft mod. An `acceptance` directory holds independent test suites; your worktree does not contain it and you must not obtain it.

`core/src/main/java/spacemod/bodies/BodyCatalog.java` holds the three bodies. Its constructor turns each body's orbital elements (size, shape and orientation of the ellipse, plus where on it the body is at universe time zero) into a position and velocity, the "anchor", with `OrbitalElements.toState(mu)`. `state(id, t)` moves that anchor to time `t`, in microseconds, with `MicrosecondPropagation.propagate(anchor, mu, t)`. Its static method `rotations()` gives the Moon a spin rate of `sqrt(EARTH_MU / a³)`, which equals the orbit's mean motion only if the orbit uses the same parameter.

`core/src/main/java/spacemod/trajectory/BodyTrajectories.java` presents a body's motion about its parent as a "trajectory", the interface the event searches consume. These are called rails. Its `of` method builds a record holding `parentMu`, reported as the `mu` of the trajectory's only segment.

`core/src/main/java/spacemod/events/EventSearch.java` finds when two things cross a distance. To skip long spans safely it needs an upper limit on their acceleration. In the method `bounds`, for each body between a subject and the common ancestor (for example the Moon, when a craft about the Moon is compared with one about the Earth), it adds `catalog.body(catalog.body(y).parentId()).mu() / (min * min)`. With the new motion this would be 1.2 % too small for the Moon, and a search could in principle skip an event. The same method treats two subjects about one body with equal `mu` specially (the `tidal` flag, a tighter limit on their relative acceleration). Rails of the Moon and a craft about the Earth will now have different `mu`, so that shortcut turns itself off for them, which is correct: their accelerations differ by more than a tide.

Everything else that reads `Body.mu()` computes motion about that body (coasts, burns, placement commands, instruments) and must not change.

## Plan of Work

Milestone 1 makes the change in `core`. In `BodyCatalog`, add `public double orbitMu(String id)`, returning `body(parent).mu() + body.mu()` and throwing `IllegalArgumentException` for the root (an unknown or null id already throws from `body`). Use it in the constructor's `toState` call and in `state`. In `rotations()`, which is static and runs without an instance, give the Moon `Math.sqrt((EARTH_MU + MOON_MU) / (a * a * a))`, with `MOON_MU` a new constant used by the Moon's `Body` entry too, and fix the comment above it. Do not write the sum twice with different literals: a test must assert that the Moon's rate equals `sqrt(orbitMu(MOON)/a³)`. In `BodyTrajectories.of`, pass `catalog.orbitMu(b.id())` and rename `parentMu` to `mu`. In `EventSearch.bounds`, use `catalog.orbitMu(y)`. Then search `core/src/main` for any other `parentId()).mu()`; at planning there was none.

Update the development tests that write the old value down. In `BodyCatalogTest`, the expected parameter of each body becomes the sum, and add tests of `orbitMu`'s values and errors. In `BodyRotationTest`, compute `MOON_PERIOD` from the sum. In `SmoothnessTest`, replace `catalog.body(pair[1]).mu()` with `catalog.orbitMu(pair[0])`. In `UnchangedSpansTest.earthAndMoonStatesAreUnchanged`, the recorded hash pins the old states; replace the test with one asserting spec R2's bit equality with `ExactPropagation.propagate(state(id, 0), orbitMu(id), t)` over the same instants, since the CORE-13 statement it guarded is superseded.

Milestone 2 covers events, the mod and documents. In `core/src/test/java/spacemod/events`, add a test with the Moon's rails as a subject against a craft about the Earth, using the existing `Reference.checkAgainstEvaluation`, which compares a search's answer with plain sampling, with a threshold the distance only just reaches. Add a rails case to `ProvidersTest` checking the segment's `mu`, B2 (the position stays within `A τ²/2 + error` of the straight line from any sampled instant) and the floor on `error`. In `mod`, `src/test/java/spacemod/sky/CraftSkyTest.java` computes the Sun from `1.3271244e20` and the Moon from `3.98600435507e14` in `earthFromSun` and `moonFromEarth`; use the sums. `src/main/java/spacemod/gametest/SkyGameTests.java` uses the Moon period `2_371_843.623348489` in `mapsTurnWithTheServerClock`; use `2_357_389.940933382`, and search that file and `mod/src` for other copies.

Update `docs/architecture.md` (the "Bodies" bullet says the sum "is to" be used), `docs/orbit-engine.md` (the statement that catalog states have the bits they had before CORE-13, and the sentence giving 82 m and 0.6 m after 146,000 years, which you measure again against the exact motion or remove), and the class comment of `BodyCatalog`, whose figures for agreement beyond 30 days must be checked with the existing `periodicity` test and corrected if they moved.

## Concrete Steps

Run everything from the worktree root, the directory containing `settings.gradle.kts`. In the agent sandbox:

    export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
    export GRADLE_USER_HOME="$TMPDIR/gh" GRADLE_RO_DEP_CACHE="$HOME/.gradle/caches"
    export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true -Djava.io.tmpdir=$TMPDIR"
    mkdir -p "$GRADLE_USER_HOME/wrapper"
    cp -R "$HOME/.gradle/wrapper/dists" "$GRADLE_USER_HOME/wrapper/"
    ./gradlew --offline --no-daemon :core:check

Expect `BUILD SUCCESSFUL`. Then run `./gradlew --offline --no-daemon :core:slowTest`, which includes the long smoothness sweep, and finally:

    ./gradlew build
    ./gradlew :mod:runGameTestServer
    ./gradlew :mod:runServer -PsmokeStop

The last three need the Minecraft build files. If they fail with a connection error, report the exact command and error; do not claim them as passed.

Commit after each milestone with a message starting `BODY-03:`. Submit with `git commit --allow-empty`, subject `BODY-03: candidate C1`, whose body states the contract revision (`git log -1 --format=%H main -- docs/tasks/BODY-03-orbital-gravity-parameters.md docs/tasks/BODY-01-body-catalog.md docs/tasks/BODY-02-celestial-body-rotation.md docs/tasks/CORE-07-event-detection.md docs/tasks/CORE-11-exact-time-propagation.md docs/tasks/CORE-13-propagator-audit-fixes.md docs/tasks/CORE-14-long-duration-coasting.md`), the commands and results, decisions and limitations.

## Validation and Acceptance

The change is demonstrated by `BodyCatalogTest`: the Moon returns to within one part in a million of its semimajor axis after `2π√(a³/4.03503235625e14)` seconds, 27.2846 days, which fails before the change by about 14,000 km. `BodyRotationTest` shows one turn per orbit and the near side still facing the Earth. The event tests show searches agreeing with plain sampling. The independent verifier later changes the accepted suites that hold old values (spec R9) and evaluates the candidate; that is not your work, and `./gradlew build` in your worktree does not include those suites.

## Idempotence and Recovery

All steps are source edits and test runs and can be repeated. No saved data is rewritten. To undo, revert the commits.

## Artifacts and Notes

Periods computed by the planner:

    moon  mu 3.98600435507e14    2371843.6233 s  27.451894 d
    moon  mu 4.03503235625e14    2357389.9409 s  27.284606 d
    earth mu 1.3271244e20        31558196.02 s   365.256898 d
    earth mu 1.327128386e20      31558148.63 s   365.256350 d

The Moon's difference from the old model grows by about 2.2 degrees per orbit, which is about 540 km per day of universe time.

## Interfaces and Dependencies

No new dependency. At the end of milestone 1 this exists in `spacemod.bodies.BodyCatalog`:

    /** The gravity parameter of id's orbit about its parent: the sum of both, m^3/s^2. */
    public double orbitMu(String id);
