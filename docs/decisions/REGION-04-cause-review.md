# REGION-04: Cause review of the second change request (2026-12-25)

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
