package assy01.test;

import assy01.Assy01;
import assy01.Contents;
import assy01.CraftEntity;
import assy01.CraftLook;
import assy01.Mover;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What a client is sent of a held craft (R7). */
@GameTestHolder(Assy01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LookTests {
    private static final String SECRET = "assy01-secret";

    @GameTest(template = "empty", batch = "look", timeoutTicks = 200)
    public static void noContentsSent(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = Plots.plot(level, 60);
        helper.startSequence().thenIdle(Plots.READY).thenExecute(() -> {
            var box = Fixture.build(level, at);
            // In every kind of holder the fixture has: a chest, the campfire, the decorated pot, a shulker box.
            for (BlockPos holder : new BlockPos[] {at.offset(0, 1, 0), at.offset(4, 1, 2), at.offset(8, 1, 2)}) {
                ItemStack item = new ItemStack(Items.PAPER);
                item.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(SECRET));
                ((Container) level.getBlockEntity(holder)).setItem(0, item);
            }
            Contents contents = Mover.capture(level, at, Plots.positions(box).stream()
                    .filter(pos -> !level.getBlockState(pos).isAir()).toList());
            Check.that(contents.save().toString().contains(SECRET), "the items are in the craft");
            CraftLook look = CraftLook.of(contents);
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            look.write(buffer);
            int size = buffer.readableBytes();
            String bytes = buffer.toString(StandardCharsets.ISO_8859_1);
            Check.that(!bytes.contains(SECRET) && !bytes.contains("minecraft:paper") && !bytes.contains("diamond"),
                    "container contents would be sent");
            Check.that(bytes.contains("hull 1"), "the sign's text is not sent");
            CraftLook read = CraftLook.read(buffer);
            Check.that(read.equals(look), "what is read differs from what was written");
            Check.LOG.info("ASSY01 look: {} blocks, {} bytes", look.cells().size(), size);
        }).thenSucceed();
    }

    /** A move that is received is made over the next ticks, not all at once. */
    @GameTest(template = "empty", batch = "look", timeoutTicks = 200)
    public static void movesSmoothly(GameTestHelper helper) {
        CraftEntity craft = new CraftEntity(Assy01.CRAFT.get(), helper.getLevel());
        craft.setPos(0, 0, 0);
        // The game's own position message says nothing: the craft's does.
        craft.lerpTo(30, 60, 90, 0, 0, 3);
        craft.smooth();
        Check.that(craft.position().equals(Vec3.ZERO), "moved by the game's message to " + craft.position());
        craft.receive(new Vec3(3, 6, 9), new org.joml.Quaternionf(), false);
        for (int tick = 1; tick <= 4; tick++) {
            craft.smooth();
            int part = Math.min(tick, 3);
            Check.that(craft.position().distanceTo(new Vec3(part, 2 * part, 3 * part)) < 1e-9,
                    "after " + tick + " ticks at " + craft.position());
        }
        craft.receive(new Vec3(13, 6, 9), new org.joml.Quaternionf(), true);
        Check.that(craft.position().equals(new Vec3(13, 6, 9)), "a rider's craft is at " + craft.position());
        helper.succeed();
    }

    private LookTests() {}
}
