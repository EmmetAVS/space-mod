# Make everything but players weightless in the space dimension

This ExecPlan is a living document. The sections `Progress`, `Surprises & Discoveries`, `Decision Log`, and `Outcomes & Retrospective` must be kept up to date as work proceeds. It is maintained in accordance with `PLANS.md` at the repository root.

It implements roadmap node SPACE-02 (`docs/roadmap.md`). The binding requirements are in `docs/tasks/SPACE-02-weightlessness.md`, cited here as R1 to R10. That file wins over this one. The implementer never edits it; a requirement that proves wrong or infeasible is recorded here as `CR-<n> (proposed)` with evidence, and dependent work stops.

Contract revision: `0d6f9e297240fe34d26ca46a1195d4cdf4b0f729` (`git log -1 --format=%H main -- docs/tasks/SPACE-02-weightlessness.md`).

## Purpose / Big Picture

The mod has a dimension `spacemod:space` with no blocks, sky or weather, reached with `/spacemod space enter <player>`. Today only players are weightless there: a dropped item, a placed sand block or a spawned pig falls out of the world. After this change nothing else falls, moving things keep moving in a straight line, mobs adrift cannot walk or fly, and a player can throw an item to another player or mine a block without losing it.

## Progress

- [x] (2026-12-23) Planning: task spec and this ExecPlan drafted; vanilla motion code read.
- [x] (2026-12-23) Requester approved the spec (`0d6f9e2`).
- [x] (2026-12-23) Milestones 1 to 4: all mixins, throwing and releasing items.
- [x] (2026-12-23) Milestone 5: compatibility list, reload, overworld controls, validation, candidate C1.
- [ ] Requester: two-player check and accept.

## Surprises & Discoveries

Found while planning, by reading Minecraft 1.21.1 with NeoForge 21.1.268 sources. Line numbers are not given; search for the named methods.

- Observation: `Entity.getGravity()` is final and returns `isNoGravity() ? 0 : getDefaultGravity()`. Almost every falling entity goes through it or through `applyGravity()`, which calls it. `FishingHook.tick` is an exception: it adds -0.03 itself.
  Evidence: a search for `getDefaultGravity` over `net/minecraft/world/entity` lists items, orbs, living entities, arrows, throwables, TNT, falling blocks, boats and minecarts.

- Observation: drag is separate from gravity and each class has its own: `ItemEntity.tick`, `ExperienceOrb.tick`, `PrimedTnt.tick`, `FallingBlockEntity.tick` (0.98); `ThrowableProjectile.tick`, `AbstractArrow.tick`, `LlamaSpit.tick` (0.99); `FishingHook.tick` (0.92); `LivingEntity.travel` air branch (0.91 sideways, 0.98 vertical, 0.91 vertical for `FlyingAnimal`); `FlyingMob.travel` (0.91); `AbstractMinecart.comeOffTrack` (`getDragAir`); `Boat.floatBoat` (`invFriction` 0.9 in air).

- Observation: some mobs slow or stop themselves outside `travel`. `Chicken`, `Parrot` and `Blaze` multiply downward velocity by 0.6 in `aiStep`; `Squid.aiStep`, out of water, zeroes sideways velocity every tick. `LivingEntity.aiStep` zeroes components below 0.003.

- Observation: mobs move themselves in two places. `travel` applies the walk input through `moveRelative` (flying speed 0.02 when airborne). Several move controls and goals (phantom, vex, bat, leaps) set velocity directly, all from `Mob.serverAiStep`.

- Observation: a player's throw is `Player.drop` with `0.1` added upward and a random ±0.1 vertical spread, and a 40-tick pickup delay. Without gravity and drag the item would pass over a player 5 blocks away, and would be 12 blocks out before anyone could pick it up.
  Evidence: `Player.drop` and `ItemEntity.playerTouch` in the NeoForge sources. `playerTouch` lets `ItemEntityPickupEvent.Pre` with result true bypass both the delay and the intended-recipient check.

- Observation: items from broken blocks and mob loot start with 0.2 upward (the `ItemEntity` constructor that takes only a position and stack), experience orbs with up to 0.4 upward, and death drops with up to 0.5 sideways and 0.2 up. Weightless, all of these leave for good. Hence R7.

- Observation: `FallingBlockEntity.fall` removes the block and spawns the entity, and is the single entry point used by `FallingBlock`, `BrushableBlock`, `ScaffoldingBlock` and `PointedDripstoneBlock`. In an empty dimension `FallingBlock.isFree(below)` is true, so placed sand would turn into a hovering entity, not a block.

Found while implementing:

- Observation: unsupported scaffolding does not fall first. `ScaffoldingBlock.tick` destroys it, dropping it as an item, when its stored distance was below 7, so hooking `FallingBlockEntity.fall` is not enough.

- Observation: without gravity, vanilla's pull cannot hold a moving orb. With the planned 0.98 damping, orbs started at 0.4 left the 8-block attraction range.
  Evidence: `orbsarecollected failed ... orbs left` at 52 and 34 blocks from their start.

- Observation: knockback from a shield or thorns happens inside `Mob.serverAiStep`, so restoring the whole velocity after it would undo it.

- Observation: `Entity.onGround` is set only by a move with downward motion, so a weightless thing lying still on a floor, or sliding along it, counts as not on the ground.

- Observation: a player who has just been teleported between dimensions cannot be hurt until the client confirms; game tests call `hasChangedDimension`.

## Decision Log

- Decision: change behaviour with mixins (code that the NeoForge loader splices into Minecraft's own classes at startup), gated on the entity's or block's dimension. This is the mod's first use of them.
  Rationale: gravity is a final method and drag is a constant inside each tick method; NeoForge 21.1 has no event for either or for falling blocks. Alternatives were rejected: `setNoGravity(true)` is saved into the entity, so it would follow it out of space and overwrite flags set by commands or other mods (R8); restoring velocity after each tick from an event would undo bounces and pushes. NeoForge ships Mixin, so there is no new dependency. The cost is that each target is tied to 1.21.1, which matters for a port (PLAT-05).
  Date/Author: 2026-12-23, planning agent.

- Decision: nothing is stored; every rule is `level.dimension() == SpaceDimension.KEY` evaluated when it is used.
  Rationale: R8 and R9 follow without cleanup code.
  Date/Author: 2026-12-23, planning agent.

- Decision: the rules run on client and server alike.
  Rationale: the client predicts item, projectile and ridden-vehicle motion; one side alone would cause rubber-banding. A client level carries the same dimension key.
  Date/Author: 2026-12-23, planning agent.

- Decision: R6 and R7 change the velocity items start with, not just their gravity.
  Rationale: the roadmap requires that a thrown item reach another player; the vanilla lift and pickup delay make that false. Slow release is a tightening proposed by the planner so that mining and death remain recoverable; the requester confirms it at approval.
  Date/Author: 2026-12-23, planning agent.

- Decision: other mods are supported by hooking Minecraft's shared code, with a server configuration list as the only escape hatch. No entity tag and no API for other mods.
  Rationale: the requester wants other mods not to have to consider this one. A list the server owner edits fixes a mod that should not be weightless without its author doing anything.
  Date/Author: 2026-12-23, requester direction, recorded by the planning agent.

- Decision: an orb following a player in space, within vanilla's 8 blocks, has its velocity moved a fifth of the way towards 0.15 blocks per tick at the player each tick, instead of 0.98 damping.
  Rationale: replaces the plan's damping, which failed R5's 10-second bound. Steering cannot orbit, and an orb leaving at 0.4 overshoots by under 2 blocks.
  Date/Author: 2026-12-23, implementer.

- Decision: the Ender Dragon and the Wither have no gravity (R1) but keep their drag and propulsion (R5).
  Rationale: the Wither flies through the ordinary living-entity movement, so removing its drag would change its flight.
  Date/Author: 2026-12-23, implementer.

- Decision: mob propulsion is stopped in two places: `Entity.moveRelative` does nothing for an adrift mob, and `Mob.serverAiStep` restores the velocity it started with plus any knockback received during it.
  Rationale: hooking `moveRelative` itself, not each `travel`, also covers other mods' movement code.
  Date/Author: 2026-12-23, implementer.

## Outcomes & Retrospective

(2026-12-23) Candidate C1 implements R1 to R10. `./gradlew :core:check build` and `:mod:runServer -PsmokeStop` pass, and `:mod:runGameTestServer` passes all 66 tests (11 new in `gametest/WeightlessGameTests.java`). Each behaviour mixin was removed in turn and some test failed; `ScaffoldingBlockMixin` needed a better test first. What remains is the requester's two-player check. Not covered by a test: the client side (screen jitter), a returning Loyalty trident, and the Wither and Ender Dragon.

## Context and Orientation

All paths are relative to the repository root, which is this node's Git worktree on branch `node/SPACE-02-weightlessness`. `core` is a pure Java library this node does not touch. `mod` is the NeoForge mod. `mod/src/main/java/spacemod/space/SpaceDimension.java` defines `KEY` for `spacemod:space`. `mod/src/main/java/spacemod/space/SpaceEnvironment.java` gives players a transient (never saved) attribute modifier that zeroes their gravity in space; leave it as it is.

Game tests (Minecraft's in-game tests) live in `mod/src/main/java/spacemod/gametest/`, run with `./gradlew :mod:runGameTestServer`, and use the template `empty` in the overworld test area. The GameTest server does not load datapack dimensions, so `SpaceTestLevel` there adds the space level. `TestSupport` has `space(helper)`, `check`, `join(helper, profile)` (logs in a real server player) and `remove`. `SpaceGameTests.spaceKeepsNoChunks` asserts that space has no forced chunks.

A tick is one game step (1/20 s). A velocity is an entity's `getDeltaMovement()`, in blocks per tick.

## Plan of Work

Milestone 1: gravity and blocks. Add `mod/src/main/resources/spacemod.mixins.json` (package `spacemod.mixin`, compatibility level Java 21, `defaultRequire` 1 so a target that stops matching fails at startup instead of silently doing nothing) and declare it with a `[[mixins]]` entry in `mod/src/main/resources/META-INF/neoforge.mods.toml`. Add `spacemod/space/Weightlessness.java` with `boolean applies(Entity)` (in space and not a `Player`) and the drag helper used below. Add a mixin on `Entity.getGravity` returning 0 when it applies, one on `FishingHook.tick` for its own -0.03, and one at the head of `FallingBlockEntity.fall` that, in space, returns a new entity without removing the block or adding it to the level (callers only configure the returned object). Check that unsupported scaffolding is then neither destroyed nor rescheduled forever, and that pointed dripstone keeps every segment.

Add `gametest/WeightlessGameTests.java`. Entities are created with `EntityType.create(space)` and `addFreshEntity`, not with the helper's overworld-relative spawn. They only tick in loaded, simulated chunks, so the test forces the chunks it uses and releases them on every exit path. Give these tests their own `batch` so they never run while `spaceKeepsNoChunks` does; batches run one after another. Keep each test's entities in a separate area and discard them at the end.

Milestone 2: drag. In each method listed in the drag observation, replace the factor with 1 when `Weightlessness.applies` (mixins that modify that one argument or constant, not whole-method overwrites). Do the same for the 0.6 in chicken, parrot and blaze and for the squid's out-of-water branch. A thing resting against a block keeps the block's friction. Do not touch `AbstractHurtingProjectile` or the firework rocket (R5).

Milestone 3: self-propulsion. For a free mob (not on the ground, not in a fluid) give `moveRelative` nothing to work with, in `LivingEntity.travel` and `FlyingMob.travel`, and wrap `Mob.serverAiStep` so velocity after it equals velocity before. Exempt `EnderDragon` and `WitherBoss`. Skip `Boat.controlBoat`'s thrust and turning while the boat is free in space. Experience orbs attracted to a player now accelerate with nothing to damp them and can orbit forever: while an orb has a player to follow, damp its velocity (restoring the vanilla 0.98 then is enough to try first) and prove R5's 10-second bound with a test that starts the orb moving sideways.

Milestone 4: items. For throws, listen to NeoForge's `ItemTossEvent`, which fires before the item enters the level, and in space set its velocity to the player's look vector times 0.3; confirm that order in the source. For pickup, listen to `ItemEntityPickupEvent.Pre` and set the result true when the item is in space, has a thrower, the toucher is someone else, the item is at least 10 ticks old and it has no other intended recipient; check that the never-pickup delay 32767 is still honoured. For R7, set a random velocity of length at most 0.02 in space in: the `ItemEntity` constructor without a velocity, `Containers.dropItemStack`, the random-spread branch of the death drop (`Player.drop`, and `LivingEntity.drop` if that is where 21.1.268 has it), and the `ExperienceOrb` constructor. Code that sets a velocity afterwards, such as dispensers and commands, then keeps its own.

Milestone 5: compatibility list, reload and controls. For R10, register a NeoForge configuration of type `SERVER` (built into NeoForge, and sent to clients on joining, which matters because clients predict motion) with one string list. Make `Weightlessness.applies` return false for a listed entity type, so every rule that asks it honours the list; check that the item and orb rules of Milestone 4 ask it too. `applies` runs every tick for every entity, so keep the parsed list cached and rebuild it when the configuration loads or reloads. Test by setting the value in the game test and restoring it afterwards. Test R8 by saving entities with `saveWithoutId`, loading them into new ones and checking gravity, drag and velocity, and by checking that saved data carries no `NoGravity`. Move one entity to the overworld and check it falls. Add the overworld controls for R9. Add a short paragraph to `docs/architecture.md` recording the mixin decision. Run the validation and commit the candidate.

## Concrete Steps

From the repository root: run `./gradlew :core:check` and `./gradlew build` before any change and record the result. After each milestone run `./gradlew :mod:runGameTestServer` (expect exit 0 and a log line reporting all tests passed) and commit with a subject starting `SPACE-02:`. After Milestone 1 also run `./gradlew :mod:runServer -PsmokeStop` to see that the mixins apply on a dedicated server. In an agent sandbox, Gradle runs as described under "Concrete Steps" in `docs/exec-plans/completed/PLAT-02-mod-skeleton.md`.

## Validation and Acceptance

Run `./gradlew build`, `./gradlew :mod:runGameTestServer` and `./gradlew :mod:runServer -PsmokeStop`; all exit 0. For each rule, show once that its test fails with the mixin removed from `spacemod.mixins.json`, then restore it, and record this in the candidate message.

The requester's check: start `./gradlew :mod:runServer` (with `online-mode=false`), join with `:mod:runClient` and `:mod:runClient2`, enter space with both, and follow the list in the task spec's acceptance criteria. Include the exact commands in the candidate message.

## Idempotence and Recovery

All steps are additive and can be repeated. `runGameTestServer` deletes its own world first. If a mixin fails to apply, the game stops at startup naming the mixin and target; removing its line from `spacemod.mixins.json` restores a running build while it is fixed.

## Artifacts and Notes

Evidence goes into candidate commit messages.

## Interfaces and Dependencies

No new library. New names: `spacemod.space.Weightlessness.applies(Entity)`, package `spacemod.mixin`, `spacemod.mixins.json`. SPACE-03 will change player movement and can rely on `applies` excluding players.

Revision note (2026-12-23, planning agent): first version.
