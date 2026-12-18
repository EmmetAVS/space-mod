package region01.gametest;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.zip.Deflater;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import region01.Region;
import region01.RegionManager;
import spacemod.SpaceMod;
import spacemod.clock.WorldClock;
import spacemod.craft.CraftEntity;

/**
 * Spec R7's limits that need no windows. The figures are logged as {@code REGION01-MEASURE} lines;
 * the assertions record what the game was found to do.
 */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LimitGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String BATCH = "region01limits";

    private static void measure(String format, Object... values) {
        LOG.info("REGION01-MEASURE " + String.format(Locale.ROOT, format, values));
    }

    /**
     * A pair with a seated, creative-mode player, anchored at height {@code y}, watched for five
     * seconds. The test player's own tick (which a real connection runs) is run by hand.
     */
    private static void atHeight(GameTestHelper helper, int number, double y, boolean expectHurt) {
        Scene s = new Scene(helper, new Vec3(200_000.5 + 10_000 * number, y, 320_000.5), 8);
        CraftEntity[] c = new CraftEntity[2];
        ServerPlayer[] p = new ServerPlayer[1];
        Region[] r = new Region[1];
        var sequence = s.start().thenExecute(() -> {
            c[0] = s.spawn(0, 0, -25);
            c[1] = s.spawn(0, 0, 25);
            p[0] = s.player(0, 4, 0);
        }).thenWaitUntil(s::craftTicking).thenExecute(() -> {
            r[0] = s.region("height" + number);
            s.command("region01 scenario pair height" + number + " " + c[0].craftId() + " " + c[1].craftId());
            s.check(c[0].board(p[0], 0) == null, "could not sit");
        });
        for (int i = 0; i < 100; i++) {
            sequence = sequence.thenExecuteAfter(1, () -> {
                if (p[0].isAlive()) {
                    p[0].doTick();
                }
            });
        }
        sequence.thenExecute(() -> {
            measure("height y=%.0f craft_removed=%s craft_y=%.3f mapping_error=%.6f player_health=%.1f alive=%s"
                    + " seated=%s", y, c[0].isRemoved(), c[0].getY(), r[0].largestError(), p[0].getHealth(),
                    p[0].isAlive(), p[0].getVehicle() == c[0]);
            s.check(!c[0].isRemoved() && r[0].largestError() <= 0.001, "the craft did not stay mapped");
            s.check(expectHurt == p[0].getHealth() < p[0].getMaxHealth(), "health " + p[0].getHealth());
            s.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void membersAboveTheBuildHeight(GameTestHelper helper) {
        atHeight(helper, 1, 400, false);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void membersBelowTheBuildHeight(GameTestHelper helper) {
        atHeight(helper, 2, -100, false);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void membersInTheVoid(GameTestHelper helper) {
        // Below min build height − 64 = −128 (in the shipped 384-block dimension).
        atHeight(helper, 3, -150, helper.getLevel().getServer().getLevel(spacemod.space.SpaceDimension.KEY)
                .getMinBuildHeight() - 64 > -150);
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 20000)
    public static void farAnchorMapsAsWell(GameTestHelper helper) {
        Scene s = new Scene(helper, new Vec3(29_000_000.5, 128, 0.5), 8);
        CraftEntity[] c = new CraftEntity[2];
        Region[] r = new Region[1];
        s.start().thenExecute(() -> {
            c[0] = s.spawn(0, 0, -25);
            c[1] = s.spawn(0, 0, 25);
        }).thenWaitUntil(s::craftTicking).thenExecute(() -> {
            r[0] = s.region("far");
            s.command("region01 scenario far far " + c[0].craftId() + " " + c[1].craftId());
        }).thenIdle(5).thenExecute(() -> {
            LOG.info("DEBUG far first error {} a {} b {}", r[0].largestError(), c[0].position(), c[1].position());
            r[0].resetError();
        }).thenIdle(100).thenExecute(() -> {
            LOG.info("DEBUG far a {} mapped {}", c[0].position(),
                    s.regions().mapped(r[0], c[0].craftId().toString(), WorldClock.of(s.server).micros()));
            double apart = c[0].position().distanceTo(c[1].position());
            measure("far x=%.1f mapping_error=%.3g separation_error=%.3g", c[0].getX(), r[0].largestError(),
                    apart - 50);
            s.check(r[0].largestError() <= 0.001 && Math.abs(apart - 50) <= 0.001, "far mapping " + apart);
            s.close();
        }).thenSucceed();
    }

    /**
     * A member flung out of the chunks that tick entities no longer ticks; the region still positions
     * it (R2), and it ticks again once an origin change brings it back.
     */
    @GameTest(template = "empty", batch = "region01leaving", timeoutTicks = 20000)
    public static void memberLeavingTickingChunksIsStillPositioned(GameTestHelper helper) {
        Scene s = new Scene(helper, 21);
        CraftEntity[] c = new CraftEntity[2];
        Region[] r = new Region[1];
        int[] ticks = new int[1];
        s.start().thenExecute(() -> {
            c[0] = s.spawn(0, 0, -25);
            c[1] = s.spawn(0, 0, 25);
        }).thenWaitUntil(s::craftTicking).thenExecute(() -> {
            r[0] = s.region("leaving");
            s.command("region01 scenario kick leaving " + c[0].craftId() + " " + c[1].craftId());
            s.command("region01 kick " + c[1].craftId() + " 100 0 0");
        }).thenIdle(200).thenExecute(() -> ticks[0] = c[1].tickCount).thenIdle(100).thenExecute(() -> {
            // A member that does not tick was positioned at the end of the last tick, for that tick's time.
            Vec3 wanted = s.regions().mapped(r[0], c[1].craftId().toString(),
                    WorldClock.of(s.server).micros() - 50_000).orElseThrow();
            boolean ticking = s.level.isPositionEntityTicking(BlockPos.containing(c[1].position()));
            boolean listed = s.level.getEntity(c[1].getUUID()) != null;
            measure("leaving at=%.0f blocks ticked_in_last_5s=%d ticking_chunk=%s error=%.6f m removed=%s"
                    + " visible_to_the_level=%s", c[1].getX() - s.anchor.x, c[1].tickCount - ticks[0], ticking,
                    c[1].position().distanceTo(wanted), c[1].getRemovalReason(), listed);
            s.check(!ticking && c[1].tickCount == ticks[0], "still ticking");
            s.check(c[1].position().distanceTo(wanted) <= 0.001, "not positioned: " + c[1].position());
            ticks[0] = c[1].tickCount;
            // Commands cannot name it: the level does not list a craft in a chunk that was never loaded.
            s.regions().request(r[0], new RegionManager.Follow(c[1].craftId().toString()), "test");
        }).thenIdle(40).thenExecute(() -> {
            double off = c[1].position().distanceTo(s.anchor);
            measure("leaving brought_back distance_from_anchor=%.6f ticked_since=%d removed=%s", off,
                    c[1].tickCount - ticks[0], c[1].getRemovalReason());
            s.check(off <= 0.001 && c[1].tickCount > ticks[0], "not brought back: " + off);
            s.close();
        }).thenSucceed();
    }

    /**
     * The cost of an empty space chunk, run with and without {@code -Ptall}: the packet a client is
     * sent, the time to make 1,000 chunks, and their saved size.
     */
    @GameTest(template = "empty", batch = "region01chunks", timeoutTicks = 20000)
    public static void chunkCost(GameTestHelper helper) throws IOException {
        Scene s = new Scene(helper, 30); // only for the space level
        var level = s.level;
        int startX = 40_000;
        long start = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            level.getChunk(startX + i % 40, 40_000 + i / 40);
        }
        double loadMillis = (System.nanoTime() - start) / 1e6;
        LevelChunk chunk = level.getChunk(startX, 40_000);
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(),
                net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
        ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(buffer,
                new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null));
        byte[] packet = new byte[buffer.readableBytes()];
        buffer.readBytes(packet);
        Deflater deflater = new Deflater();
        deflater.setInput(packet);
        deflater.finish();
        byte[] scratch = new byte[packet.length + 64];
        int compressed = 0;
        while (!deflater.finished()) {
            compressed += deflater.deflate(scratch);
        }
        deflater.end();
        ByteArrayOutputStream saved = new ByteArrayOutputStream();
        NbtIo.writeCompressed(ChunkSerializer.write(level, chunk), new DataOutputStream(saved));
        measure("chunk height=%d sections=%d packet_bytes=%d compressed_bytes=%d saved_bytes=%d"
                + " make_1000_ms=%.0f", level.getHeight(), level.getSectionsCount(), packet.length, compressed,
                saved.size(), loadMillis);
        helper.succeed();
    }
}
