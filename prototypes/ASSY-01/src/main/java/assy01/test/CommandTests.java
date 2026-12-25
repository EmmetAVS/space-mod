package assy01.test;

import assy01.Assy01;
import assy01.Crafts;
import assy01.HeldCraft;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The debug commands (R2, R12), as typed: above all which of "upright" and "lying" does which. */
@GameTestHolder(Assy01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CommandTests {
    @GameTest(template = "empty", batch = "commands", timeoutTicks = 400)
    public static void commands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = Plots.plot(level, 61).offset(24, 0, 24);
        helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            for (BlockPos pos : BlockPos.betweenClosed(at.offset(-8, -1, -8), at.offset(12, -1, 8))) {
                level.setBlock(pos, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            for (int y = 0; y < 3; y++) {
                level.setBlock(at.above(y), Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            String box = "assy01 assemble box " + place(at.offset(-2, 0, -2)) + " " + place(at.offset(2, 3, 2));
            Crafts crafts = Crafts.of(level.getServer());

            int id = taken(level, box);
            Check.that(iron(level, at).isEmpty(), "assemble box left " + iron(level, at));
            run(level, at, "assy01 tilt " + id + " 90 z");
            run(level, at, "assy01 disassemble " + id + " upright");
            Check.that(iron(level, at).equals(List.of(at, at.above(), at.above(2))),
                    "told to stand a tilted craft: " + iron(level, at));

            id = taken(level, box);
            run(level, at, "assy01 disassemble " + id + " lying");
            List<BlockPos> lying = iron(level, at);
            Check.that(lying.size() == 3 && lying.stream().allMatch(p -> p.getY() == at.getY()),
                    "told to lay an upright craft: " + lying);

            id = taken(level, "assy01 assemble connected " + place(lying.getFirst()) + " " + place(at.offset(-3, 0, -3))
                    + " " + place(at.offset(3, 3, 3)));
            HeldCraft held = crafts.get(id);
            double x = held.center.x;
            run(level, at, "assy01 move " + id + " 6 0 0");
            Check.that(held.center.x == x + 6, "move: " + held.center.x + " from " + x);
            run(level, at, "assy01 list");
            run(level, at, "assy01 census");
            run(level, at, "assy01 disassemble " + id);
            Check.that(crafts.get(id) == null && iron(level, at).isEmpty() && iron(level, at.offset(6, 0, 0)).size() == 3,
                    "disassembled where it was moved: " + iron(level, at.offset(6, 0, 0)));

            run(level, at.offset(0, 0, 20), "assy01 fixture");
            Check.that(!level.getBlockState(at.offset(2, 1, 22)).isAir(), "fixture built nothing");
        }).thenSucceed();
    }

    private static String place(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static void run(ServerLevel level, BlockPos from, String command) {
        level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack()
                .withLevel(level).withPosition(Vec3.atBottomCenterOf(from)), command);
    }

    /** Runs an assembling command and returns the craft it made. */
    private static int taken(ServerLevel level, String command) {
        Crafts crafts = Crafts.of(level.getServer());
        List<Integer> before = crafts.all().stream().map(c -> c.id).toList();
        run(level, BlockPos.ZERO, command);
        return crafts.all().stream().map(c -> c.id).filter(id -> !before.contains(id)).findFirst()
                .orElseThrow(() -> new IllegalStateException("no craft from: " + command));
    }

    private static List<BlockPos> iron(ServerLevel level, BlockPos around) {
        return BlockPos.betweenClosedStream(around.offset(-3, 0, -3), around.offset(3, 3, 3))
                .filter(pos -> level.getBlockState(pos).is(Blocks.IRON_BLOCK)).map(BlockPos::immutable).toList();
    }

    private CommandTests() {}
}
