# REGION-04: Cause review of the change requests to R4 (2026-12-25, extended 2026-12-26)

Roadmap node: **REGION-04**, in [the roadmap](../roadmap.md). [Verification policy §2](../verification/README.md#2-authority-and-requirement-changes) requires this review before a second change request on the same requirement can go ahead. CR-1 is in the [task spec](../tasks/REGION-04-local-region-manager.md#change-requests). CR-2 is proposed in the ExecPlan on the node branch, read here at `29b9985`. This record recommends; the requester decides.

## What the two requests change

Both change R4: "A floating player's and a thing's state changes by at most 1 cm and 1 cm/s" through a transfer. CR-1 also adds a limit to R5's keeping pace.

| | Change |
| --- | --- |
| CR-1 (approved) | (a) A shulker that rides nothing may move by up to half a block along each axis. (b) A boat that a player drives may go back by what it moved while the driver's packets were under way. (c) R5: with server ticks up to 300 ms late, a floating player may be up to 0.2 m off. |
| CR-2 (proposed) | (a) A shulker's velocity changes by as much as that of the region's origin (4 to 12 m/s measured). (b) A mob's or experience orb's velocity that Minecraft zeroes because it is small is lost. |

## Cause

A region stores a thing's state as its Minecraft position and velocity relative to a moving origin, and a transfer rewrites both. R4 promises the result for every kind of thing, but some Minecraft behaviour does not keep what it is given:

- **Shulker.** `Shulker.setPos` puts one that rides nothing on the block grid, `getDeltaMovement` is always zero and `setDeltaMovement` does nothing. CR-1 was written from a measurement of position only (report R005), so it missed the velocity.
- **Mob.** `LivingEntity.aiStep` zeroes each velocity component under 0.003 blocks a tick (0.06 m/s), every tick. SPACE-02 R3 permits this zeroing and does not require it.
- **Driven boat.** The driver's client moves it, and there is no teleport for the client to confirm.
- **Late ticks** are a different family: the client's clock (FLY-01) and this node's pacing disagree by the client's lag at the moment of a transfer.

The first three are Minecraft's behaviour, not defects of `Transfer` or of an earlier node. Keeping velocity in Minecraft's own field, instead of in a second copy owned by the mod, is still the right design: other mods read and act on that field, and two copies could disagree.

## Checked

Minecraft 1.21.1 (NeoForge 21.1.268 sources) and the node branch.

- The shulker overrides are as stated above.
- The zeroing is the three `0.003` comparisons in `LivingEntity.aiStep`. It runs for mobs with and without AI.
- `Entity.move` also skips a movement whose squared length is at most 1e-7 (about 6 mm/s). That is within R4's 1 cm/s.
- `ExperienceOrb` has no such cut-off; the mod's `ExperienceOrbMixin` already removes its drag while it coasts.
- Not measured here. The figures above are the candidate's and report R005's. How often a recentring leaves a mob's velocity below the cut-off in play was not measured. The fix proposed below was not tried.

## Decision recommended

**1. Shulker: accept the exception.** A shulker behaves as part of the block grid, so it moves with its region. A velocity kept beside it would describe motion it never makes. Reconsider if a later node needs shulkers to float freely.

**2. Mobs and experience orbs: no exception; fix at the source in REGION-04.** A mixin on `LivingEntity.aiStep` skips the zeroing for a non-player entity that `Weightlessness.coasts`, the test the mod's drag mixins already use. Players, listed entity types, and entities on ground or in fluid keep Minecraft's behaviour. This stays within SPACE-02 R3, so nothing in SPACE-02 is superseded. It needs a regression test (a mob at rest, a recentring that changes the origin's velocity by about 0.04 m/s, checked some ticks later) and the existing SPACE-02 game tests. If the fix proves infeasible, that is new evidence and comes back as a change request.

**3. CR-1's boat and late ticks: keep as approved.** They are accepted trade-offs, not shown to be the best possible: no fix was tried. Each is a small offset once per transfer. Removing the boat's would need the client to confirm each transfer and the server to shift, instead of refuse, the packets sent before. Both grow with the change of the origin's velocity, so a node that makes larger changes must recheck them.

**Proposed wording of CR-2,** in place of CR-1's sentence on the shulker (the boat's sentence stays):

> A shulker that rides nothing is an exception, with whatever rides it: Minecraft keeps it on the block grid and gives it no velocity, so a transfer may move it by up to half a block along each axis, and its velocity changes by as much as that of the region's origin.

The ExecPlan also notes, by reading and without measurement, that R6 cannot give a shulker back its velocity relative to the group it was left with, and that a player riding one has no velocity of their own. The planning session checks this and, if it holds, includes it in CR-2 so that it is decided now.

## Inherited by

Whatever moves things by this procedure later, WORLD-04 among them: the shulker exception, and the recheck in item 3.

## Next steps

A planning session (`space-agent REGION-04 planner`) narrows CR-2 to this wording, adds `Cause review: docs/decisions/REGION-04-cause-review.md` to its record, and adds the mixin to the ExecPlan. The requester approves with `space-agent REGION-04 approve`. The implementer then makes the fix and submits a new candidate.

## Extension: CR-3 and the slow mobs (2026-12-26)

CR-3 is proposed in verification report R006 (`verify/REGION-04` at `6cbf21e`, candidate C8 `7bd25cf`). It is the third request on R4. The sections above stand: item 2's fix is in C8, and R006 found the slow mobs it covers keeping their velocity.

### CR-3: things that Minecraft fixes to a block

**Cause.** `BlockAttachedEntity.setPos` keeps only the block a place is in, and the entity sits at a fixed spot in that block. A transfer is seldom a whole number of blocks. It is the shulker's cause in another class, in Minecraft and not in this mod or an earlier node. R006 measured 0.88 m and 0.82 m for two item frames.

**What it reaches.** Only an item frame made by command with `Fixed:1b` stays in open space. Other frames, paintings and leash knots have no block to hang on and Minecraft removes them within about 5 s. At a structure a transfer does not move them. Nothing is lost or doubled.

**The error would add up** (by reading, not measured). Each transfer snaps the frame again, and along the direction it faces almost every error is backwards: about half a block per transfer on average. With recentrings every 2 s under steady thrust, a fixed frame beside a craft would fall behind by about 0.25 m/s.

**Velocity** is not affected: these classes keep the velocity they are given. CR-1 missed the shulker's by measuring position only, so this was checked.

**Recommended: fix recentrings and splits in REGION-04; accept the exception only for a transfer into a region that is already there.** This replaces the first version of this extension, which recommended accepting the whole exception, and it corrects item 1 above. Both took it as given that a transfer is seldom a whole number of blocks. That is the mod's own choice: `RegionManager.recentre` anchors the new frame at the exact centre of the cell. R3 allows the anchor anywhere within 1 block of it. Choosing it within half a block along each axis, so that everything moves by a whole number of blocks, keeps a frame or a shulker on its spot in its block. A split can anchor its new region the same way.

- It removes the build-up, since recentrings are the transfers that repeat.
- It needs no mixin and changes no other requirement. It was not tried.
- It needs regression tests: a fixed frame and a lone shulker through a recentring and a split, within 1 cm.
- A merge or join goes into an anchor that is already in use, so it still snaps. So does a left thing that returns. Both are occasional.
- A shulker's velocity is not affected by this: CR-2's velocity exception stays.

Taking these entities off the block grid would also cover merges and joins. It is not recommended: their place and box are computed from a block, and only command-made things are affected.

### Slow mobs that keep Minecraft's cut-off

C8 keeps a velocity below 0.06 m/s for mobs that coast. Its message and R006 list four cases left out. None is in the spec's R4, so a later evaluation could fail on any of them.

| Case | Finding (by reading, not measured) | Recommended |
| --- | --- | --- |
| Type on SPACE-02's leave-alone list (empty by default) | SPACE-02 R10: it behaves as without that node, gravity and drag included. | Exception |
| On ground or in fluid | Contact slows it anyway. Blocks and fluid make a structure, which is never recentred and whose things are not moved. A thing that is moved can hardly be in this state unless it stands on an entity. | Exception |
| Wither | The cut-off applies, but so does its own flight, which damps its velocity every tick (SPACE-02 R5). | Exception |
| Ender Dragon | The cut-off never applies: `EnderDragon.aiStep` does not call `LivingEntity.aiStep`. C8's stated limitation is wrong here. Its own flight changes its velocity, as for the Wither. | Exception for its flight only |

No code change is recommended for any of them.

### Other mods (by reading, not tested)

- **Grid-bound entities.** The whole-block shift does not depend on the class, so it also keeps another mod's entity of this kind in place at recentrings and splits. The wording below therefore names the behaviour, not only Minecraft's classes.
- **Remembered places.** A position that an entity stores for itself (a bee's hive, or a mod's linked block) is not moved by a transfer, whole-block or not. C8 lists this as a limitation; CR-3 does not change it.
- **Movement of their own.** A mod's entity that does not use `LivingEntity.aiStep`, or damps itself, keeps or loses slow velocities by its own rules. That is the case of the brakes and steering in the wording below.
- **The slow-mob mixin.** It requires exactly three uses of the constant in `aiStep`. Another mod that replaces that constant or method could therefore stop the game at startup. The planner should consider letting the mixin do nothing, with a warning, in that case: the loss is under 0.06 m/s, and failing to start is worse for a mod meant to run beside others.

### Proposed wording of CR-3

In R4, in place of CR-2's sentence on the shulker:

> A thing whose type keeps it on the block grid (in Minecraft a shulker that rides nothing, an item frame, painting or leash knot), with whatever rides it, is an exception when a transfer takes it into a region that was already there: a shulker may be moved by up to half a block along each axis, the others by up to a block. A shulker is also given no velocity, so at any transfer its velocity changes by as much as that of the region's origin.

In R4, after the boat's sentence, before "Whoever rides something still rides it.":

> A thing whose movement Minecraft itself brakes or steers (one on the ground or in fluid, one of a type on SPACE-02's list of entities to leave alone, the Ender Dragon or the Wither) keeps its velocity no better than Minecraft does.

In R6, after the shulker's sentence:

> So is any other thing whose type keeps it on the block grid: when it is in the world again it may be up to a block from its place along each axis.

### Inherited by

Whatever moves things by this procedure later, WORLD-04 among them.

### Next steps

A planning session writes CR-3 into the spec with `Cause review: docs/decisions/REGION-04-cause-review.md` and adds the anchor choice to the ExecPlan. The requester approves with `space-agent REGION-04 approve`. The implementer then makes the change and submits a new candidate, and the verifier updates its cases and evaluates it.
