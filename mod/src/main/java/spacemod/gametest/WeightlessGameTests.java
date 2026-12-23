package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;
import static spacemod.gametest.TestSupport.join;
import static spacemod.gametest.TestSupport.newProfile;
import static spacemod.gametest.TestSupport.remove;
import static spacemod.gametest.TestSupport.space;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.space.SpaceConfig;

/**
 * Game tests for SPACE-02; requirement numbers refer to its task spec. They share a batch, apart
 * from the other tests, because they force chunks of space. Each uses its own area.
 */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WeightlessGameTests {
    private static final String BATCH = "weightless";

    // R1, R3 and R8's "nothing stored": every kind drifts for 100 ticks without changing.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void driftKeepsVelocity(GameTestHelper helper) {
        Area area = new Area(helper, 1);
        List<EntityType<?>> types = List.of(
                EntityType.ITEM, EntityType.EXPERIENCE_ORB, EntityType.PIG, EntityType.CHICKEN,
                EntityType.PARROT, EntityType.BLAZE, EntityType.BAT, EntityType.SQUID,
                EntityType.BEE, EntityType.PHANTOM, EntityType.GHAST, EntityType.ARMOR_STAND,
                EntityType.ARROW, EntityType.TRIDENT, EntityType.SNOWBALL, EntityType.EGG,
                EntityType.ENDER_PEARL, EntityType.POTION, EntityType.EXPERIENCE_BOTTLE,
                EntityType.LLAMA_SPIT, EntityType.TNT, EntityType.FALLING_BLOCK,
                EntityType.BOAT, EntityType.MINECART);
        Vec3[] speeds = {
            Vec3.ZERO, new Vec3(0.02, -0.02, 0.02), new Vec3(0.4, -0.1, 0.0),
            new Vec3(-0.1, 0.4, -0.4)
        };
        List<Entity> entities = new ArrayList<>();
        List<Vec3> velocities = new ArrayList<>();
        area.at(20, () -> {
            for (int s = 0; s < speeds.length; s++) {
                for (int i = 0; i < types.size(); i++) {
                    // Far enough apart that nothing meets: each speed has its own layer.
                    Entity entity = area.spawn(types.get(i),
                            new Vec3(i % 6 * 9 - 24, 40 + s * 60 + i / 6 * 9, 0), speeds[s]);
                    entities.add(entity);
                    velocities.add(speeds[s]);
                }
            }
        });
        area.at(120, () -> {
            for (int i = 0; i < entities.size(); i++) {
                Entity entity = entities.get(i);
                String name = EntityType.getKey(entity.getType()).getPath() + " " + velocities.get(i);
                check(helper, !entity.isRemoved(), name + " is gone");
                check(helper, entity.tickCount > 90 || entity.getType() == EntityType.FALLING_BLOCK,
                        name + " did not tick: " + entity.tickCount);
                Vec3 change = entity.getDeltaMovement().subtract(velocities.get(i));
                check(helper, Math.abs(change.x) < 0.001 && Math.abs(change.y) < 0.001
                        && Math.abs(change.z) < 0.001, name + " now " + entity.getDeltaMovement());
                check(helper, entity.getGravity() == 0.0, name + " has gravity");
                // Vanilla's flying move control sets the flag on some mobs by itself.
                check(helper, entity instanceof Mob
                        || !entity.saveWithoutId(new CompoundTag()).getBoolean("NoGravity"),
                        name + " saves NoGravity");
            }
            area.done();
        });
    }

    // R1 and R3 for the bobber, which falls and slows by its own code.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void bobberDrifts(GameTestHelper helper) {
        Area area = new Area(helper, 2);
        ServerPlayer player = area.player(new Vec3(0, 64, 0), 0.0F);
        player.getInventory().setItem(player.getInventory().selected,
                new ItemStack(Items.FISHING_ROD));
        Vec3 velocity = new Vec3(0.2, 0.05, 0.1);
        FishingHook[] hook = new FishingHook[1];
        area.at(10, () -> {
            hook[0] = new FishingHook(player, area.level, 0, 0);
            hook[0].setPos(area.origin.add(0, 70, 4));
            hook[0].setDeltaMovement(velocity);
            area.level.addFreshEntity(hook[0]);
        });
        area.at(40, () -> {
            check(helper, !hook[0].isRemoved() && hook[0].tickCount > 20, "bobber did not fly");
            check(helper, hook[0].getDeltaMovement().distanceTo(velocity) < 0.001,
                    "bobber now " + hook[0].getDeltaMovement());
            area.done();
        });
    }

    // R2: including after a neighbour changes, with block entities left in place.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void blocksStayPut(GameTestHelper helper) {
        Area area = new Area(helper, 3);
        List<BlockState> states = List.of(
                Blocks.SAND.defaultBlockState(), Blocks.RED_SAND.defaultBlockState(),
                Blocks.GRAVEL.defaultBlockState(), Blocks.WHITE_CONCRETE_POWDER.defaultBlockState(),
                Blocks.ANVIL.defaultBlockState(), Blocks.SUSPICIOUS_SAND.defaultBlockState(),
                Blocks.SUSPICIOUS_GRAVEL.defaultBlockState(), Blocks.DRAGON_EGG.defaultBlockState(),
                Blocks.POINTED_DRIPSTONE.defaultBlockState()
                        .setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.DOWN),
                Blocks.SCAFFOLDING.defaultBlockState());
        List<BlockPos> places = new ArrayList<>();
        List<Object> data = new ArrayList<>();
        area.at(10, () -> {
            for (int i = 0; i < states.size(); i++) {
                BlockPos pos = BlockPos.containing(area.origin).offset(i * 3 - 15, 64, 0);
                places.add(pos);
                // Scaffolding starts supported; losing the support is what destroys it.
                if (states.get(i).is(Blocks.SCAFFOLDING)) {
                    area.level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                }
                area.level.setBlockAndUpdate(pos, states.get(i));
                data.add(area.level.getBlockEntity(pos));
            }
        });
        area.at(20, () -> {
            for (BlockPos pos : places) {
                for (BlockPos neighbour : List.of(pos.above(), pos.below(), pos.south())) {
                    area.level.setBlockAndUpdate(neighbour, Blocks.STONE.defaultBlockState());
                    area.level.removeBlock(neighbour, false);
                }
            }
        });
        area.at(60, () -> {
            for (int i = 0; i < states.size(); i++) {
                Block block = states.get(i).getBlock();
                check(helper, area.level.getBlockState(places.get(i)).is(block), block + " moved");
                check(helper, area.level.getBlockEntity(places.get(i)) == data.get(i),
                        block + " lost its data");
            }
            List<Entity> made = area.level.getEntitiesOfClass(
                    Entity.class, new AABB(places.get(0)).inflate(40.0));
            check(helper, made.isEmpty(), "entities appeared: " + made);
            area.done();
        });
    }

    // R4: adrift with AI on, mobs do not move; knockback still moves them, even during AI.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 250)
    public static void mobsCannotPropelThemselves(GameTestHelper helper) {
        Area area = new Area(helper, 4);
        List<EntityType<?>> types = List.of(
                EntityType.PIG, EntityType.BEE, EntityType.PHANTOM, EntityType.VEX,
                EntityType.BAT, EntityType.GHAST, EntityType.BLAZE, EntityType.ALLAY,
                EntityType.PARROT, EntityType.ZOMBIE);
        List<Mob> mobs = new ArrayList<>();
        List<Vec3> starts = new ArrayList<>();
        Mob[] pushed = new Mob[1];
        area.at(10, () -> {
            for (int i = 0; i < types.size(); i++) {
                Vec3 at = new Vec3(i % 5 * 10 - 20, 64 + i / 5 * 10, 0);
                Mob mob = (Mob) area.spawn(types.get(i), at, Vec3.ZERO);
                mob.getNavigation().moveTo(mob.getX() + 8, mob.getY(), mob.getZ(), 1.0);
                mobs.add(mob);
                starts.add(mob.position());
            }
        });
        area.at(150, () -> {
            for (int i = 0; i < mobs.size(); i++) {
                Mob mob = mobs.get(i);
                check(helper, mob.tickCount > 100, mob + " did not tick");
                check(helper, mob.position().distanceTo(starts.get(i)) < 1.0e-6,
                        mob + " moved from " + starts.get(i));
                mob.moveRelative(1.0F, new Vec3(0, 0, 1));
                check(helper, mob.getDeltaMovement().lengthSqr() == 0.0, mob + " can push off");
            }
            pushed[0] = (Mob) area.spawn(EntityType.PIG, new Vec3(0, 100, 10), Vec3.ZERO);
            Mob pig = pushed[0];
            pig.goalSelector.addGoal(0, new Goal() {
                private boolean done;

                @Override
                public boolean canUse() {
                    return !done;
                }

                @Override
                public void start() {
                    done = true;
                    pig.knockback(0.2, -1.0, 0.0);
                    pig.setDeltaMovement(pig.getDeltaMovement().add(0.0, 0.0, 0.3));
                }
            });
        });
        area.at(180, () -> {
            Vec3 velocity = pushed[0].getDeltaMovement();
            check(helper, velocity.x > 0.1 && Math.abs(velocity.z) < 1.0e-6,
                    "knockback in an AI step gave " + velocity);
            area.done();
        });
    }

    // R5: a fireball still accelerates, and a boat adrift cannot be paddled.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void propulsionAndPaddles(GameTestHelper helper) {
        Area area = new Area(helper, 5);
        ServerPlayer player = area.player(new Vec3(0, 64, 0), 0.0F);
        LargeFireball[] fireball = new LargeFireball[1];
        area.at(10, () -> {
            fireball[0] = (LargeFireball) area.spawn(
                    EntityType.FIREBALL, new Vec3(-10, 80, 0), new Vec3(0.1, 0, 0));
            Boat boat = (Boat) area.spawn(EntityType.BOAT, new Vec3(0, 64, 5), Vec3.ZERO);
            check(helper, player.startRiding(boat, true), "could not board");
            float yaw = boat.getYRot();
            try {
                Method control = Boat.class.getDeclaredMethod("controlBoat");
                control.setAccessible(true);
                boat.tick();
                boat.setInput(true, false, true, false);
                control.invoke(boat);
            } catch (ReflectiveOperationException broken) {
                throw new IllegalStateException(broken);
            }
            check(helper, boat.getDeltaMovement().lengthSqr() == 0.0 && boat.getYRot() == yaw,
                    "paddled to " + boat.getDeltaMovement() + " turned " + (boat.getYRot() - yaw));
            player.stopRiding();
        });
        area.at(30, () -> {
            check(helper, fireball[0].getDeltaMovement().x > 0.5,
                    "fireball at " + fireball[0].getDeltaMovement());
            area.done();
        });
    }

    // R5: an attracted orb is collected, even one that starts moving sideways.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
    public static void orbsAreCollected(GameTestHelper helper) {
        Area area = new Area(helper, 6);
        ServerPlayer player = area.player(new Vec3(0, 64, 0), 0.0F);
        List<Entity> orbs = new ArrayList<>();
        area.at(20, () -> {
            // Across, away and slowly, from nearly 6 blocks on different sides.
            orbs.add(area.spawn(EntityType.EXPERIENCE_ORB,
                    new Vec3(5.9, 64.5, 0), new Vec3(0, 0, 0.4)));
            orbs.add(area.spawn(EntityType.EXPERIENCE_ORB,
                    new Vec3(0, 64.5, 5.9), new Vec3(0, 0, 0.4)));
            orbs.add(area.spawn(EntityType.EXPERIENCE_ORB,
                    new Vec3(-5.9, 64.5, 0), new Vec3(0, 0, 0.02)));
        });
        for (int tick = 21; tick < 220; tick++) {
            area.at(tick, player::doTick);
        }
        area.at(220, () -> {
            check(helper, orbs.stream().allMatch(Entity::isRemoved), "orbs left: "
                    + orbs.stream().filter(o -> !o.isRemoved()).map(Entity::position).toList());
            area.done();
        });
    }

    // R6: the drop key and dragging out throw level with the view; a second player catches.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void thrownItemsReachAPlayer(GameTestHelper helper) {
        Area area = new Area(helper, 7);
        ServerPlayer thrower = area.player(new Vec3(0, 64, 0), -90.0F); // looking along +x
        ServerPlayer catcher = area.player(new Vec3(8, 64, 0), 90.0F);
        List<ItemEntity> thrown = new ArrayList<>();
        area.at(10, () -> {
            thrower.getInventory().setItem(thrower.getInventory().selected,
                    new ItemStack(Items.DIAMOND));
            check(helper, thrower.drop(false), "drop key did nothing");
            thrown.addAll(area.items(thrower.position()));
            check(helper, thrown.size() == 1, "thrown: " + thrown);
            checkThrow(helper, thrown.get(0), thrower);
        });
        for (int tick = 11; tick <= 70; tick++) {
            area.at(tick, () -> {
                thrower.doTick();
                catcher.doTick();
            });
        }
        area.at(70, () -> {
            check(helper, thrown.get(0).isRemoved()
                    && catcher.getInventory().countItem(Items.DIAMOND) == 1, "not received");

            thrower.setXRot(-30.0F);
            ItemEntity item = thrower.drop(new ItemStack(Items.EMERALD), true);
            checkThrow(helper, item, thrower);
            item.playerTouch(catcher);
            check(helper, !item.isRemoved(), "caught at once");
            for (int i = 0; i < 9; i++) {
                item.tick();
            }
            item.playerTouch(catcher);
            check(helper, !item.isRemoved(), "caught before 10 ticks");
            item.tick();
            item.playerTouch(thrower);
            check(helper, !item.isRemoved(), "thrower took it back early");
            item.setNeverPickUp();
            item.playerTouch(catcher);
            check(helper, !item.isRemoved(), "never-pickup ignored");
            item.setPickUpDelay(30);
            item.playerTouch(catcher);
            check(helper, item.isRemoved(), "not caught after 10 ticks");
            area.done();
        });
    }

    private static void checkThrow(GameTestHelper helper, ItemEntity item, ServerPlayer thrower) {
        Vec3 wanted = thrower.getLookAngle().scale(0.3);
        Vec3 velocity = item.getDeltaMovement();
        check(helper, velocity.distanceTo(wanted) < 0.01, "thrown at " + velocity);
    }

    // R7: whatever is released drifts slowly; dispensers and set velocities keep theirs.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void releasedThingsDriftSlowly(GameTestHelper helper) {
        Area area = new Area(helper, 8);
        ServerPlayer player = area.player(new Vec3(20, 64, 0), 0.0F);
        area.at(10, () -> {
            BlockPos ore = BlockPos.containing(area.origin).offset(-20, 64, 0);
            area.level.setBlockAndUpdate(ore, Blocks.DIAMOND_ORE.defaultBlockState());
            Block.popResource(area.level, ore, new ItemStack(Items.DIAMOND));
            Blocks.DIAMOND_ORE.popExperience(area.level, ore, 20);
            checkSlow(helper, area, ore, "broken block");

            BlockPos chest = ore.offset(10, 0, 0);
            area.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            ((ChestBlockEntity) area.level.getBlockEntity(chest))
                    .setItem(0, new ItemStack(Items.STICK, 64));
            area.level.destroyBlock(chest, true);
            checkSlow(helper, area, chest, "broken chest");

            Mob cow = (Mob) area.spawn(EntityType.COW, new Vec3(0, 64, 0), Vec3.ZERO);
            cow.kill();
            checkSlow(helper, area, cow.blockPosition(), "mob loot");

            player.getInventory().add(new ItemStack(Items.APPLE, 5));
            player.getInventory().add(new ItemStack(Items.BREAD, 5));
            player.kill();
            checkSlow(helper, area, player.blockPosition(), "death drops");

            BlockPos at = ore.offset(0, 20, 0);
            area.level.setBlockAndUpdate(at, Blocks.DISPENSER.defaultBlockState());
            DefaultDispenseItemBehavior.spawnItem(area.level, new ItemStack(Items.FLINT), 6,
                    Direction.EAST, Vec3.atCenterOf(at.east()));
            ItemEntity ejected = area.items(Vec3.atCenterOf(at.east())).get(0);
            check(helper, ejected.getDeltaMovement().x > 0.1,
                    "dispensed at " + ejected.getDeltaMovement());
            area.done();
        });
    }

    private static void checkSlow(GameTestHelper helper, Area area, BlockPos at, String what) {
        AABB box = new AABB(at).inflate(3.0);
        List<Entity> released = area.level.getEntitiesOfClass(Entity.class, box,
                entity -> entity instanceof ItemEntity || entity instanceof ExperienceOrb);
        check(helper, !released.isEmpty(), what + " released nothing");
        for (Entity entity : released) {
            check(helper, entity.getDeltaMovement().length() <= 0.02,
                    what + " moves at " + entity.getDeltaMovement());
            entity.discard();
        }
    }

    // R8 and R9: a reloaded entity keeps its velocity; outside space it falls again.
    @GameTest(template = "empty", batch = BATCH)
    public static void savedEntitiesStayWeightlessOnlyInSpace(GameTestHelper helper) {
        ServerLevel space = space(helper);
        Vec3 velocity = new Vec3(0.3, 0.1, -0.2);
        for (EntityType<?> type : List.of(EntityType.ITEM, EntityType.PIG, EntityType.TNT,
                EntityType.ARROW, EntityType.MINECART)) {
            Entity first = type.create(space);
            if (first instanceof ItemEntity item) {
                item.setItem(new ItemStack(Items.STICK));
            }
            first.setDeltaMovement(velocity);
            CompoundTag saved = first.saveWithoutId(new CompoundTag());
            check(helper, !saved.getBoolean("NoGravity"), type + " saves NoGravity");

            Entity again = type.create(space);
            again.load(saved);
            check(helper, again.getDeltaMovement().equals(velocity), type + " lost velocity");
            check(helper, again.getGravity() == 0.0, type + " falls after loading in space");

            Entity outside = type.create(helper.getLevel());
            outside.load(saved);
            check(helper, outside.getGravity() > 0.0, type + " floats outside space");
        }
        check(helper, new PrimedTnt(helper.getLevel(), 0, 0, 0, null).getGravity() > 0.0,
                "TNT floats in the overworld");
        helper.succeed();
    }

    // R10. All in one tick, so no other test sees the changed list.
    @GameTest(template = "empty", batch = BATCH)
    public static void listedTypesAreLeftAlone(GameTestHelper helper) {
        ServerLevel space = space(helper);
        List<? extends String> before = SpaceConfig.LEAVE_ALONE.get();
        try {
            for (String entry : List.of("minecraft:pig", "minecraft:*")) {
                SpaceConfig.LEAVE_ALONE.set(List.of(entry, "nomod:nothing", "not an id"));
                Entity pig = EntityType.PIG.create(space);
                check(helper, pig.getGravity() > 0.0, entry + ": listed pig floats");
                pig.setDeltaMovement(0.2, 0.0, 0.0);
                pig.tick();
                check(helper, pig.getDeltaMovement().x < 0.19 && pig.getDeltaMovement().y < 0.0,
                        entry + ": listed pig moves at " + pig.getDeltaMovement());

                ItemEntity item = new ItemEntity(space, 0, 64, 0, new ItemStack(Items.STICK));
                boolean all = entry.endsWith("*");
                check(helper, item.getGravity() > 0.0 == all, entry + ": item gravity");
                check(helper, item.getDeltaMovement().y == 0.2 == all, entry + ": item release");
            }
            SpaceConfig.LEAVE_ALONE.set(List.of("othermod:*"));
            check(helper, EntityType.PIG.create(space).getGravity() == 0.0, "unlisted pig falls");
        } finally {
            SpaceConfig.LEAVE_ALONE.set(before);
        }
        helper.succeed();
    }

    // R9: control for the rules above.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void overworldStillFalls(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos sand = helper.absolutePos(new BlockPos(0, 12, 0));
        // In the sand's own column: the test's chunk is certain to be ticking.
        ItemEntity item = new ItemEntity(level, sand.getX() + 0.5, sand.getY() + 3, sand.getZ() + 0.5,
                new ItemStack(Items.STICK), 0.0, 0.0, 0.0);
        level.addFreshEntity(item);
        level.setBlockAndUpdate(sand, Blocks.SAND.defaultBlockState());
        helper.succeedWhen(() -> {
            check(helper, !level.getBlockState(sand).is(Blocks.SAND), "sand did not fall");
            check(helper, item.getY() < sand.getY() + 2.5, "item did not fall: " + item.getY());
        });
    }

    /** A patch of space with its chunks forced for the length of one test. */
    private static final class Area {
        private static final int RADIUS = 4;

        private final GameTestHelper helper;
        private final List<ServerPlayer> players = new ArrayList<>();
        final ServerLevel level;
        final Vec3 origin;
        private final ChunkPos centre;

        Area(GameTestHelper helper, int index) {
            this.helper = helper;
            level = space(helper);
            origin = new Vec3(index * 2000 + 0.5, 0.0, 0.5);
            centre = new ChunkPos(BlockPos.containing(origin));
            force(true);
        }

        private void force(boolean forced) {
            for (int x = -RADIUS; x <= RADIUS; x++) {
                for (int z = -RADIUS; z <= RADIUS; z++) {
                    level.setChunkForced(centre.x + x, centre.z + z, forced);
                }
            }
        }

        /** Runs a step, releasing the area if it fails. */
        void at(int tick, Runnable step) {
            helper.runAtTickTime(tick, () -> {
                try {
                    step.run();
                } catch (RuntimeException failure) {
                    release();
                    throw failure;
                }
            });
        }

        ServerPlayer player(Vec3 offset, float yaw) {
            ServerPlayer player = join(helper, newProfile());
            player.setGameMode(GameType.SURVIVAL);
            Vec3 at = origin.add(offset);
            player.teleportTo(level, at.x, at.y, at.z, yaw, 0.0F);
            // No client confirms the dimension change, and until then nothing can hurt them.
            player.hasChangedDimension();
            players.add(player);
            return player;
        }

        Entity spawn(EntityType<?> type, Vec3 offset, Vec3 velocity) {
            Entity entity = type.create(level);
            entity.setPos(origin.add(offset));
            if (entity instanceof ItemEntity item) {
                item.setItem(new ItemStack(Items.STICK));
            } else if (entity instanceof PrimedTnt tnt) {
                tnt.setFuse(1000);
            } else if (entity instanceof Mob mob) {
                mob.setPersistenceRequired();
            }
            entity.setDeltaMovement(velocity);
            check(helper, level.addFreshEntity(entity), "could not add " + entity);
            return entity;
        }

        List<ItemEntity> items(Vec3 near) {
            return level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(near, 6, 6, 6));
        }

        private void release() {
            players.forEach(player -> remove(helper, player));
            players.clear();
            level.getEntitiesOfClass(Entity.class,
                            AABB.ofSize(origin.add(0, 160, 0), 140, 600, 140),
                            entity -> !(entity instanceof ServerPlayer))
                    .forEach(Entity::discard);
            force(false);
        }

        void done() {
            release();
            helper.succeed();
        }
    }

    private WeightlessGameTests() {}
}
