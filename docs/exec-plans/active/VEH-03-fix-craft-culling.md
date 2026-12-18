# VEH-03: Fix craft culling

This ExecPlan implements roadmap node VEH-03 (see [the roadmap](../../roadmap.md)). The approved task spec is [docs/tasks/VEH-03-fix-craft-culling.md](../../tasks/VEH-03-fix-craft-culling.md); where this plan and the spec differ, the spec governs. This plan is a living document: keep the Progress, Decision Log and Surprises sections current as work proceeds.

## Purpose

Today, a seated player who flies fast sees their own craft flicker in first person. The cause is in `CraftEntity.getBoundingBoxForCulling` in `mod/src/main/java/spacemod/craft/CraftEntity.java`. It builds the culling box only from the craft's current pose. The client draws each frame at a point between the previous tick's pose and the current one, using `CraftEntity.pose(partialTick)`. At 300 m/s, a craft moves about 15 blocks per tick. Some frames are drawn well away from the current box, and the frustum test in `mod/src/main/java/spacemod/client/craft/CraftDrawing.java` (lines 60 and 92) then culls the craft around its own rider. After this change, the craft is drawn whenever any part of it can be on screen during the tick. The result a person can see: flying at high speed in first person, the hull no longer blinks out.

## Background for a novice

Minecraft entities keep two positions. `getX()`, `getY()`, `getZ()` are the current tick's position. The public fields `xo`, `yo`, `zo` (the prototype reads them directly) hold the position at the start of the tick, which is the previous tick's position. The implementer confirms that they hold the previous tick's position for craft on both client and server, and records the result in Surprises if not. Vanilla's `Entity.getPosition(partialTick)` linearly interpolates between the two. `CraftEntity` keeps its own `previousRotation` field, set at the start of `CraftEntity.tick()` and when spawn data arrives, and `CraftEntity.pose(partialTick)` slerps between `previousRotation` and `rotation`. So the drawn craft is always inside the hull swept between the previous pose and the current pose. A "pose" here is a position plus a rotation, held as a `CraftPose` (position `Vec`, rotation `Quat`). `CraftPose.toWorld(Vec)` maps a point in craft coordinates to the world. `CraftDesign.WIDTH`, `HEIGHT` and `LENGTH` give the hull's size in craft coordinates; the existing method already maps its eight corners through the pose, and the fix reuses that loop.

The GameTests are headless tests run by a Gradle task on a test server. The task is `./gradlew :mod:runGameTestServer`. Existing craft tests live in `mod/src/main/java/spacemod/gametest/CraftGameTests.java`, with `@GameTest(template = "empty", timeoutTicks = 20000)`, and they use `check(helper, condition, message)` from `TestSupport`. `CraftEntities.CRAFT.get().create(level)` makes a craft entity without spawning it.

## Prior evidence

The prototype in `prototypes/REGION-01/` (tree of the REGION-01 work, not product code) already contains a working fix. Its `getBoundingBoxForCulling` ends with `return box.minmax(box.move(xo - getX(), yo - getY(), zo - getZ()));`, which is the current box plus a copy moved to the previous position. Its GameTest `cullingBoxCoversBothEndsOfATick` in `prototypes/REGION-01/src/main/java/region01/gametest/RegionGameTests.java` moves a craft 15 blocks and checks the box covers both ends. The REGION-01 report, [decisions/REGION-01-shared-moving-region.md](../../decisions/REGION-01-shared-moving-region.md) section 7, defect 1, records that the flicker was gone after this fix. That fix moves the box by position only, using the current rotation for both ends. The product fix below uses the previous rotation for the previous end, which is more exact.

## Plan of work

First write the regression test. In `mod/src/main/java/spacemod/gametest/CraftGameTests.java`, add a static method `cullingBoxCoversBothEndsOfATick(GameTestHelper helper)` annotated `@GameTest(template = "empty", timeoutTicks = 20000)`, following the file's existing style for the end of a test. It creates a craft with `CraftEntities.CRAFT.get().create(helper.getLevel())`, places it at a known position with `setPos`, calls `setOldPosAndRot()` so the previous position matches, records the box, then moves the craft 15 blocks along the x axis with `setPos` and records the box again. It then checks that the box after the move reaches the old box's minimum x and maximum x (each within a tolerance of 1e-6) and that its maximum x is at least the old maximum x plus 15, so the box spans both ends of the move. Run `./gradlew :mod:runGameTestServer` and confirm this one test fails before the fix. Record the failure message in the Surprises section or Progress notes.

Then fix `getBoundingBoxForCulling`. Refactor the existing corner loop into a private helper, `hullBox(CraftPose pose)`, that returns the corner box for a pose and is unchanged in behaviour. Then `getBoundingBoxForCulling` returns `hullBox(pose()).minmax(hullBox(previousPose()))`, where `previousPose()` is a new private method returning `new CraftPose(new Vec(xo, yo, zo), previousRotation)`. Keep the comment short and state the reason: frames are drawn between the previous and current poses, so culling must cover both. Do not change `pose(float)`, `CraftDrawing`, the entity's own bounding box or any physics. Confirm that `previousRotation` on the server still holds the rotation from the start of the tick; `tick()` assigns it before the motion update, which is the behaviour the fix depends on.

Then run the checks in the Validation section and report results. Finally, the manual check.

## Concrete steps

Work in the worktree `/Users/aarush/dev/space-mod/.claude/worktrees/VEH-03-fix-craft-culling`. Commands run from there.

To run the new test on the unfixed code, run `./gradlew :mod:runGameTestServer`. The output names each GameTest with a pass or fail. Expect `cullingBoxCoversBothEndsOfATick` to fail with a message about a box that misses the old position, and the other craft tests to pass.

After the fix, run `./gradlew :mod:runGameTestServer` again and expect every craft test to pass, including `cullingBoxCoversBothEndsOfATick`. Then run `./gradlew build`, which must pass.

For the manual check, run `./gradlew :mod:runClient`, create a creative world with cheats, enter the space dimension and spawn a craft with the VEH-02 commands (see [VEH-02 task spec](../../tasks/VEH-02-placeholder-spacecraft.md)). Sit in the pilot seat, switch to first person and move the craft at about 300 m/s with the debug motion command. Watch the craft's hull in the cockpit windows and the exterior view for a few minutes, and note whether it flickers. Report only what is seen, with the speed and the way the craft was moved.

## Validation and acceptance

Acceptance in the roadmap: the culling box covers both the previous and current tick's positions (test), a GameTest checks it for a craft moved several blocks in one tick (test), and a seated player sees no first-person flicker at high speed (manual). The first two are automated. The third is reported as a manual observation with the speed, the way the craft was moved, and what was seen; the requester reviews it. Do not claim the manual check passed without that observation.

## Progress

- [x] Write `cullingBoxCoversBothEndsOfATick` and confirm it fails on the unfixed code.
- [x] Add `hullBox(CraftPose)` and build the previous pose in `getBoundingBoxForCulling`.
- [x] Return the union of the current and previous hull boxes.
- [x] `./gradlew :mod:runGameTestServer`: all 47 required tests passed.
- [x] `./gradlew build`: successful (sandbox settings below).
- [x] High-speed first-person check (R3): the requester saw no flicker in first person at 300 m/s.
- [x] Commit the candidate as `VEH-03: candidate C1` with the test commands and results, decisions and limitations in the message.

## Decision Log

- Decision: the culling box is the union of the hull boxes at the previous and current poses, not the prototype's translated copy. Rationale: it uses the previous rotation as well as the previous position, and it matches what `pose(partialTick)` draws. Date: 2026-12-18.
- Decision: intermediate rotations inside a tick are not bounded exactly. Rationale: the box covers both endpoints, and `CraftDrawing` already inflates the box by 2 blocks. The residual error is small for the rotation rates in use. The candidate records it as a limitation, as the task spec says. Date: 2026-12-18.
- Decision: the new GameTest lives in the product's `CraftGameTests`, not in a separate class. Rationale: it is a craft test and follows the file's existing style. Date: 2026-12-18.

## Surprises and discoveries

- Before the fix: `cullingboxcoversbothendsofatick failed ... the box AABB[111.5, 97.5, 93.5] -> [118.5, 102.5, 106.5] misses the old hull AABB[96.5, 97.5, 93.5] -> [103.5, 102.5, 106.5]`.
- `xo`, `yo`, `zo` hold the start-of-tick position on both sides: Minecraft's client and server levels call `setOldPosAndRot()` before ticking an entity, and `getPosition(partialTick)` interpolates from them.
- The manual check as written under Concrete steps cannot be run unchanged: `/spacemod craft move` refuses speeds over 40 m/s (VEH-02 R5), which is 2 blocks a tick and within the 2-block margin. For the check only, raise `MAX_SPEED` in `CraftCommands` to 300 locally and revert it afterwards; do not commit it.
- In the implementer sandbox, Gradle needs `GRADLE_USER_HOME` inside the worktree (`.gradle-home`, seeded from `~/.gradle`), `--offline` for `build`, and `-Djava.io.tmpdir=$TMPDIR` in `JAVA_TOOL_OPTIONS` (`StarCatalogTest` otherwise fails writing an ImageIO cache file).

- Requester's check at 300 m/s (`craft move <id> 0 0 300`, temporary `MAX_SPEED` raise): the hull was fine; the seated player's model flickered in the front view only, not from the sides. In first person there was no flicker (R3 passes). Likely cause, from reading the code but not verified: the game culls the rider with the player's current-tick box, while the model is drawn between the previous and current positions (the same defect as the craft's, on the rider). It is outside this spec (R1 and R3 concern the craft) and is not fixed here.

## Outcomes and retrospective

The craft is culled over both ends of the tick; automated checks and the manual first-person check pass. Open, outside this node: the seated player's model can flicker in the front view at high speed (see Surprises).
