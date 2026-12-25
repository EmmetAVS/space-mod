package assy01.test;

import assy01.Assy01;
import assy01.CraftEntity;
import assy01.Crafts;
import assy01.Faults;
import assy01.Fit;
import assy01.HeldCraft;
import assy01.Mover;
import assy01.Operation;
import assy01.Recovery;
import assy01.Relocate;
import assy01.census.Census;
import assy01.modtest.Steps;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Milestone 5: the held craft, its files and recovery, inside one running server. An operation is cut off
 * after a step by throwing there, and recovery runs on what that left. (Real stops of the process, with
 * what had and had not reached the disk, are the restart cases.)
 */
@GameTestHolder(Assy01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RecoveryTests {
    /** Thrown to cut an operation off. An Error, so that nothing on the way catches it. */
    private static final class Halt extends Error {}

    private static void haltAfter(String operation, Operation.Step step) {
        Faults.halt = (in, after, chunks) -> {
            if (in.equals(operation) && after == step) {
                Faults.halt = null;
                throw new Halt();
            }
        };
    }

    private static boolean cutOff(Runnable work) {
        try {
            work.run();
            return false;
        } catch (Halt e) {
            return true;
        } finally {
            Faults.reset();
        }
    }

    private static List<Entity> craftEntities(ServerLevel level) {
        List<Entity> out = new ArrayList<>();
        level.getAllEntities().forEach(entity -> {
            if (entity instanceof CraftEntity) {
                out.add(entity);
            }
        });
        return out;
    }

    /** As after a restart: what was only in memory is gone, the records stay. */
    private static Recovery.Report restart(ServerLevel level) {
        craftEntities(level).forEach(Entity::discard);
        return Recovery.run(level.getServer());
    }

    /** The fixture, which lies across four chunks, on ground that is not part of it. */
    private static final class Site {
        final ServerLevel level;
        final BlockPos corner;
        final BoundingBox box;
        final List<ChunkPos> chunks;
        final Crafts crafts;

        Site(ServerLevel level, int plot) {
            this.level = level;
            BlockPos at = Plots.plot(level, plot);
            this.corner = at.offset(9, 0, 9);
            this.chunks = Plots.chunks(at);
            this.crafts = Crafts.of(level.getServer());
            this.box = BoundingBox.fromCorners(corner, corner.offset(Fixture.SIZE - 1, 3, Fixture.SIZE - 1));
        }

        /** A fresh fixture where nothing is. */
        void build() {
            for (BlockPos pos : BlockPos.betweenClosed(corner.offset(-20, -12, -20), corner.offset(34, 30, 34))) {
                if (!level.getBlockState(pos).isAir()) {
                    level.removeBlockEntity(pos);
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
            for (BlockPos pos : BlockPos.betweenClosed(corner.offset(-20, -1, -20), corner.offset(34, -1, 34))) {
                level.setBlock(pos, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            Fixture.build(level, corner);
            // The fixture's torch outside the structure, which rightly falls when its support goes.
            level.setBlock(corner.offset(-1, 0, 6), Blocks.AIR.defaultBlockState(),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            discardItems();
        }

        void discardItems() {
            items().forEach(Entity::discard);
        }

        List<ItemEntity> items() {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(corner).inflate(64));
        }

        List<BlockPos> blocks() {
            return Plots.positions(box).stream().filter(pos -> !level.getBlockState(pos).isAir()).toList();
        }

        List<String> describe() {
            return Plots.describe(Relocate.move(Mover.capture(level, corner, blocks()), level.dimension(), BlockPos.ZERO));
        }

        Census census() {
            return new Census().chunks(level, chunks).entities(level, chunks);
        }

        int assemble() {
            Operation.Result result = Operation.assemble(level, blocks());
            Check.that(result.done(), result.message());
            return result.craft();
        }

        /** The craft is held exactly once: no blocks of it, one record that says so, nothing unfinished. */
        void held(int id, String when) {
            Check.that(blocks().isEmpty(), when + ": blocks of a held craft are in the world");
            Check.that(crafts.get(id) != null, when + ": no craft " + id);
            Check.that(records(id).equals(List.of("craft" + id + ".contents", "craft" + id + ".state")),
                    when + ": records " + records(id));
            Check.that(phase(id).equals(Operation.HELD), when + ": phase " + phase(id));
        }

        /** The structure is blocks exactly once, as it was, with no craft and no record left. */
        void standing(int id, List<String> before, Census census, String when) {
            Check.that(id == 0 || crafts.get(id) == null, when + ": craft " + id + " is still held");
            Check.that(id == 0 || records(id).isEmpty(), when + ": records " + records(id));
            Check.none(Plots.differences(before, describe()), when + ": not as before");
            Check.same(census, census(), when);
        }

        List<String> records(int id) {
            return crafts.store.names().stream().filter(name -> name.startsWith("craft" + id + ".")).toList();
        }

        String phase(int id) {
            try {
                return crafts.store.read("craft" + id + ".state").getString("phase");
            } catch (IOException e) {
                return e.toString();
            }
        }

        /** Puts a held craft back upright where it came from. */
        void putBack(int id) {
            Operation.Result result = Operation.disassemble(crafts, id, true);
            Check.that(result.done(), result.message());
        }

        /** The number the next craft will get. */
        int nextId() {
            int id = assemble();
            putBack(id);
            return id + 1;
        }
    }

    @GameTest(template = "empty", batch = "recoverassembly", timeoutTicks = 600)
    public static void assemblyCutOff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Site site = new Site(level, 52);
        helper.runAtTickTime(Plots.READY, () -> {
            site.build();
            for (Operation.Step step : new Operation.Step[] {Operation.Step.CHECK, Operation.Step.SAVE,
                    Operation.Step.RECORD, Operation.Step.CHANGE, Operation.Step.STORE, Operation.Step.CLOSE}) {
                String when = "assembly cut off after " + step;
                List<String> before = site.describe();
                Census census = site.census();
                int id = site.nextId();
                haltAfter("assemble", step);
                Check.that(cutOff(() -> Operation.assemble(level, site.blocks())), when + ": not reached");
                Recovery.Report report = restart(level);
                Check.that(report.conflicts().isEmpty() && report.unreadable().isEmpty(), when + ": " + report);
                Check.that(site.chunks.stream().filter(c -> site.level.getChunk(c.x, c.z).getData(Assy01.STAMPS).size() > 0)
                        .findAny().isEmpty(), when + ": a chunk keeps a stamp");
                if (step == Operation.Step.CHECK || step == Operation.Step.SAVE) {
                    site.standing(id, before, census, when);
                } else {
                    site.held(id, when);
                    restart(level);
                    site.held(id, when + ", recovered twice");
                    site.putBack(id);
                    site.standing(id, before, census, when);
                }
                Check.that(site.items().isEmpty(), when + ": items lie about");
                Check.LOG.info("ASSY01 recovery, {}: ok", when);
            }
            // Recovery cut off in its turn.
            for (Operation.Step again : new Operation.Step[] {Operation.Step.CHANGE, Operation.Step.STORE}) {
                String when = "assembly, then recovery cut off after " + again;
                List<String> before = site.describe();
                Census census = site.census();
                int id = site.nextId();
                haltAfter("assemble", Operation.Step.RECORD);
                Check.that(cutOff(() -> Operation.assemble(level, site.blocks())), when + ": not reached");
                haltAfter("recover assemble", again);
                Check.that(cutOff(() -> restart(level)), when + ": recovery not reached");
                restart(level);
                site.held(id, when);
                site.putBack(id);
                site.standing(id, before, census, when);
                Check.LOG.info("ASSY01 recovery, {}: ok", when);
            }
            helper.succeed();
        });
    }

    /** Upright back where it was, and laid on its side with things to drop: each cut off after each step. */
    @GameTest(template = "empty", batch = "recoverdisassembly", timeoutTicks = 1200)
    public static void disassemblyCutOff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Site site = new Site(level, 53);
        helper.runAtTickTime(Plots.READY, () -> {
            for (boolean lying : new boolean[] {false, true}) {
                for (Operation.Step step : Operation.Step.values()) {
                    // Nothing drops upright where there are no flowers, so that step does not come.
                    if (!lying && step == Operation.Step.DROP) {
                        continue;
                    }
                    cutDisassembly(site, lying, step, null);
                }
                cutDisassembly(site, lying, Operation.Step.RECORD, Operation.Step.CHANGE);
                cutDisassembly(site, lying, Operation.Step.RECORD, Operation.Step.STORE);
            }
            helper.succeed();
        });
    }

    private static void cutDisassembly(Site site, boolean lying, Operation.Step step, Operation.Step again) {
        String when = (lying ? "lying " : "upright ") + "disassembly cut off after " + step
                + (again == null ? "" : ", then recovery after " + again);
        site.build();
        List<String> before = site.describe();
        Census census = site.census();
        int id = site.assemble();
        HeldCraft craft = site.crafts.get(id);
        if (lying) {
            site.crafts.tilt(craft, 90, 0, 0, 1);
            site.crafts.move(craft, 0, 12, 0);
        }
        // As a world save does: after a stop, a craft is where it was last saved.
        site.crafts.savePoses();
        // What an uninterrupted disassembly would make of it.
        Fit.Plan plan = Fit.plan(site.level, craft.contents, craft.center, craft.attitude, null);
        Check.that(plan.inTheWay().isEmpty() && lying != plan.drops().isEmpty(), when + ": plan " + plan.drops().size());
        haltAfter("disassemble", step);
        Check.that(cutOff(() -> Operation.disassemble(site.crafts, id, null)), when + ": not reached");
        if (again != null) {
            haltAfter("recover disassemble", again);
            Check.that(cutOff(() -> restart(site.level)), when + ": recovery not reached");
        }
        Recovery.Report report = restart(site.level);
        Check.that(report.conflicts().isEmpty() && report.unreadable().isEmpty(), when + ": " + report);
        restart(site.level);
        if (step == Operation.Step.CHECK || step == Operation.Step.SAVE) {
            site.held(id, when);
            Operation.Result result = Operation.disassemble(site.crafts, id, null);
            Check.that(result.done(), when + ": " + result.message());
        }
        Check.that(site.crafts.get(id) == null && site.records(id).isEmpty(), when + ": " + site.records(id));
        List<BlockPos> planned = plan.placing().cells().stream()
                .map(cell -> plan.placing().origin().offset(cell.local())).toList();
        Check.none(Plots.differences(Plots.describe(plan.placing()).stream().filter(l -> !l.contains(" tick ")).toList(),
                Plots.describe(Mover.capture(site.level, plan.placing().origin(), planned)).stream()
                        .filter(l -> !l.contains(" tick ")).toList()), when + ": not as planned");
        List<String> dropped = site.items().stream().map(e -> e.getItem().toString()).sorted().toList();
        List<String> expected = plan.drops().stream().map(d -> d.stack().toString()).sorted().toList();
        Check.that(dropped.equals(expected), when + ": dropped " + dropped + ", not " + expected);
        if (!lying) {
            Check.none(Plots.differences(before, site.describe()), when + ": not as before");
            Check.same(census, site.census(), when);
        }
        Check.LOG.info("ASSY01 recovery, {}: ok", when);
    }

    /** A record that cannot be written, or chunks that cannot, at each point where that matters. */
    @GameTest(template = "empty", batch = "writefailures", timeoutTicks = 600)
    public static void writeFailures(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Site site = new Site(level, 54);
        helper.runAtTickTime(Plots.READY, () -> {
            site.build();
            List<String> before = site.describe();
            Census census = site.census();
            for (String file : new String[] {".contents", ".state"}) {
                int id = site.nextId();
                Faults.failWrite = file;
                Operation.Result result = Operation.assemble(level, site.blocks());
                Faults.reset();
                Check.that(!result.done(), "assembled although " + file + " cannot be written");
                site.standing(id, before, census, "assembly refused, " + file);
                Check.LOG.info("ASSY01 write failure, assembly, {}: {}", file, result.message());
            }
            int id = site.nextId();
            Faults.failStore = Operation.Step.SAVE;
            Operation.Result result = Operation.assemble(level, site.blocks());
            Faults.reset();
            Check.that(!result.done(), "assembled although the chunks cannot be written");
            site.standing(id, before, census, "assembly refused, SAVE");

            // After the record there is no way back: it stays open, and is finished later.
            for (boolean byRestart : new boolean[] {false, true}) {
                Faults.failStore = Operation.Step.STORE;
                id = site.assemble();
                Faults.reset();
                Check.that(site.blocks().isEmpty() && site.phase(id).equals(Operation.ASSEMBLING),
                        "not left open: " + site.phase(id));
                if (byRestart) {
                    restart(level);
                    site.held(id, "open assembly recovered");
                } else {
                    Faults.failStore = Operation.Step.STORE;
                    Operation.Result refused = Operation.disassemble(site.crafts, id, true);
                    Faults.reset();
                    Check.that(!refused.done() && site.blocks().isEmpty(), "placed before its assembly was finished");
                }
                site.putBack(id);
                site.standing(id, before, census, "open assembly, then put back");
            }

            id = site.assemble();
            for (String file : new String[] {".placing", ".state"}) {
                Faults.failWrite = file;
                result = Operation.disassemble(site.crafts, id, true);
                Faults.reset();
                Check.that(!result.done(), "put back although " + file + " cannot be written");
                site.held(id, "disassembly refused, " + file);
                restart(level);
                site.held(id, "disassembly refused, " + file + ", after a restart");
                Check.LOG.info("ASSY01 write failure, disassembly, {}: {}", file, result.message());
            }
            Faults.failStore = Operation.Step.SAVE;
            result = Operation.disassemble(site.crafts, id, true);
            Faults.reset();
            Check.that(!result.done(), "put back although the chunks cannot be written");
            site.held(id, "disassembly refused, SAVE");
            Faults.failStore = Operation.Step.STORE;
            site.putBack(id);
            Faults.reset();
            Check.that(site.phase(id).equals(Operation.PLACING), "record not left open: " + site.phase(id));
            restart(level);
            site.standing(id, before, census, "open disassembly recovered");

            id = site.assemble();
            site.crafts.tilt(site.crafts.get(id), 90, 0, 0, 1);
            site.crafts.move(site.crafts.get(id), 0, 12, 0);
            Faults.failStore = Operation.Step.DROP;
            result = Operation.disassemble(site.crafts, id, null);
            Faults.reset();
            Check.that(result.done() && site.phase(id).equals(Operation.PLACING), "record not left open");
            int items = site.items().size();
            Check.that(items > 0, "nothing dropped");
            restart(level);
            Check.that(site.records(id).isEmpty() && site.items().size() == items,
                    "after recovery " + site.records(id) + ", items " + site.items().size() + " for " + items);
            helper.succeed();
        });
    }

    /** Records that cannot be read, or whose place is taken: reported, kept, and nothing overwritten. */
    @GameTest(template = "empty", batch = "badrecords", timeoutTicks = 600)
    public static void unreadableAndConflicting(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Site site = new Site(level, 55);
        helper.runAtTickTime(Plots.READY, () -> {
            site.build();
            int id = site.assemble();
            try {
                var file = site.crafts.store.file("craft" + id + ".contents");
                byte[] whole = Files.readAllBytes(file);
                Files.write(file, java.util.Arrays.copyOf(whole, whole.length / 2));
                Recovery.Report report = restart(level);
                Check.that(report.unreadable().size() == 1 && site.crafts.get(id) == null
                        && Files.exists(file) && Files.size(file) == whole.length / 2 && site.blocks().isEmpty(),
                        "unreadable: " + report);
                // Its number is not given to another craft, which would overwrite the files.
                site.build();
                int next = site.assemble();
                Check.that(next > id, "number " + next + " after " + id);
                site.putBack(next);
                Files.write(file, whole);
                restart(level);
                Check.that(site.crafts.get(id) != null, "not taken up once readable again");
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            // Cut off after the record, and before recovery something else is where it would go.
            site.build();
            id = site.assemble();
            int held = id;
            haltAfter("disassemble", Operation.Step.RECORD);
            Check.that(cutOff(() -> Operation.disassemble(site.crafts, held, true)), "not reached");
            BlockPos taken = site.corner.offset(3, 0, 3);
            level.setBlock(taken, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            Recovery.Report report = restart(level);
            Check.that(report.conflicts().size() == 1 && level.getBlockState(taken).is(Blocks.GOLD_BLOCK),
                    "conflict: " + report);
            Check.LOG.info("ASSY01 recovery, conflict: {}", report.conflicts());
            helper.succeed();
        });
    }

    /** The craft entity and the source chunks, unloaded and loaded again while the craft is held. */
    @GameTest(template = "empty", batch = "heldunload", timeoutTicks = 3000)
    public static void heldCraftUnloaded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Site site = new Site(level, 56);
        BlockPos away = Plots.plot(level, 57);
        List<ChunkPos> everywhere = new ArrayList<>(site.chunks);
        everywhere.addAll(Plots.chunks(away));
        int[] id = new int[1];
        List<String> before = new ArrayList<>();
        Entity[] first = new Entity[1];
        new Steps().after(Plots.READY, () -> {
            site.build();
            before.add(String.valueOf(site.blocks().size()));
            id[0] = site.assemble();
            site.crafts.move(site.crafts.get(id[0]), away.getX() - site.corner.getX(), 0, away.getZ() - site.corner.getZ());
        }).after(5, () -> {
            first[0] = only(level, id[0]);
            Steps.release(level, everywhere);
        }).when(() -> Steps.gone(level, everywhere), () -> {
            Check.that(site.records(id[0]).size() == 2, "records " + site.records(id[0]));
            Steps.restore(level, everywhere);
        }).after(5, () -> {
            Entity now = only(level, id[0]);
            Check.that(now != first[0], "the entity was never unloaded");
            site.held(id[0], "after unloading");
            site.crafts.move(site.crafts.get(id[0]), site.corner.getX() - away.getX(), 0, site.corner.getZ() - away.getZ());
            site.putBack(id[0]);
            // Ticks run on for a few ticks of game time; compare what does not move.
            Check.that(site.blocks().size() == Integer.parseInt(before.getFirst()),
                    "blocks after unloading: " + site.blocks().size());
            Check.that(craftEntities(level).stream().noneMatch(e -> ((CraftEntity) e).craft() == id[0]),
                    "an entity is left");
        }).run(helper);
    }

    private static Entity only(ServerLevel level, int id) {
        List<Entity> found = craftEntities(level).stream().filter(e -> ((CraftEntity) e).craft() == id).toList();
        Check.that(found.size() == 1, "entities of craft " + id + ": " + found.size());
        return found.getFirst();
    }
}
