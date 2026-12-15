package veh01.gametest;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.zip.Deflater;

import org.joml.Vector3d;

import com.mojang.logging.LogUtils;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.slf4j.Logger;
import veh01.CraftBlocks;
import veh01.CraftEntity;
import veh01.Veh01;

/**
 * Headless measurements for R6, logged as {@code VEH01_METRIC name=value size=N} lines. They do not
 * assert anything beyond the craft having the requested size; the numbers go to the report.
 */
@GameTestHolder(Veh01.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CraftMetrics {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int[] SIZES = {200, 2000, 10000, 50000};
    private static final int TICKS = 2000;

    private static void metric(String name, int size, Object value) {
        LOG.info("VEH01_METRIC {}={} size={}", name, value, size);
    }

    private static int deflated(byte[] bytes) {
        Deflater deflater = new Deflater();
        deflater.setInput(bytes);
        deflater.finish();
        byte[] out = new byte[8192];
        int total = 0;
        while (!deflater.finished()) {
            total += deflater.deflate(out);
        }
        deflater.end();
        return total;
    }

    private static byte[] bytes(ByteBuf buf) {
        byte[] bytes = new byte[buf.readableBytes()];
        buf.getBytes(buf.readerIndex(), bytes);
        return bytes;
    }

    private static byte[] nbtBytes(CompoundTag tag) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(out));
        return out.toByteArray();
    }

    /** What Create sends: a palette and a list of {Pos: long, State: int}, as plain NBT. */
    private static CompoundTag createStyle(CraftBlocks blocks) {
        CompoundTag tag = new CompoundTag();
        ListTag palette = new ListTag();
        for (int i = 0; i < blocks.paletteSize(); i++) {
            palette.add(NbtUtils.writeBlockState(blocks.paletteState(i)));
        }
        ListTag list = new ListTag();
        for (int i = 0; i < blocks.count(); i++) {
            int p = blocks.packed(i);
            CompoundTag block = new CompoundTag();
            block.putLong("Pos", BlockPos.asLong(CraftBlocks.x(p), CraftBlocks.y(p), CraftBlocks.z(p)));
            block.putInt("State", CraftBlocks.index(p));
            list.add(block);
        }
        tag.put("Palette", palette);
        tag.put("BlockList", list);
        return tag;
    }

    /** The display-entity comparison: what 200 and 2,000 block displays cost to send and to turn. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void measureDisplays(GameTestHelper helper) {
        for (int size : new int[] {200, 2000}) {
            BlockPos origin = helper.absolutePos(new BlockPos(0, 150, 0));
            veh01.DisplayCraft.spawn(helper.getLevel(), origin, size);
            List<net.minecraft.world.entity.Display.BlockDisplay> displays = veh01.DisplayCraft.displays();
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
            for (var display : displays) {
                net.minecraft.network.protocol.game.ClientboundAddEntityPacket.STREAM_CODEC.encode(buffer,
                        new net.minecraft.network.protocol.game.ClientboundAddEntityPacket(display, 0, display.blockPosition()));
                ClientboundSetEntityDataPacket.STREAM_CODEC.encode(buffer,
                        new ClientboundSetEntityDataPacket(display.getId(), display.getEntityData().getNonDefaultValues()));
            }
            byte[] spawn = bytes(buffer);
            metric("display_spawn_bytes", size, spawn.length);
            metric("display_spawn_bytes_deflated", size, deflated(spawn));

            veh01.DisplayCraft.setSpin(10);
            for (var display : displays) {
                display.getEntityData().packDirty();
            }
            veh01.DisplayCraft.turn();
            buffer.clear();
            for (var display : displays) {
                ClientboundSetEntityDataPacket.STREAM_CODEC.encode(buffer,
                        new ClientboundSetEntityDataPacket(display.getId(), display.getEntityData().packDirty()));
            }
            metric("display_turn_bytes_per_tick", size, buffer.readableBytes());
            long nanos = 0;
            for (int i = 0; i < 500; i++) {
                long t0 = System.nanoTime();
                veh01.DisplayCraft.turn();
                nanos += System.nanoTime() - t0;
                displays.forEach(d -> d.getEntityData().packDirty());
            }
            metric("display_turn_ns", size, nanos / 500);
            veh01.DisplayCraft.remove();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void measureAllSizes(GameTestHelper helper) throws IOException {
        for (int size : SIZES) {
            long began = System.nanoTime();
            BlockPos origin = helper.absolutePos(new BlockPos(0, 100, 0));
            BlockPos[] box;
            CraftEntity craft;
            try {
                box = veh01.CraftCommands.build(helper.getLevel(), origin, size);
                metric("build_ms", size, (System.nanoTime() - began) / 1_000_000);
                began = System.nanoTime();
                craft = veh01.CraftCommands.capture(helper.getLevel(), box[0], box[1], size);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                throw new IllegalStateException(e);
            }
            metric("capture_ms", size, (System.nanoTime() - began) / 1_000_000);
            if (craft.blocks().count() != size) {
                helper.fail("Captured " + craft.blocks().count() + " blocks, expected " + size);
            }
            metric("blocks", size, craft.blocks().count());
            metric("palette", size, craft.blocks().paletteSize());
            metric("seats", size, craft.seatCount());

            // Spawn data, as the compact encoding and as Create's plain NBT.
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
            craft.writeSpawnData(buffer);
            byte[] spawn = bytes(buffer);
            metric("spawn_bytes", size, spawn.length);
            metric("spawn_bytes_deflated", size, deflated(spawn));
            byte[] plain = nbtBytes(createStyle(craft.blocks()));
            metric("create_nbt_bytes", size, plain.length);
            metric("create_nbt_bytes_deflated", size, deflated(plain));

            // Saved size: uncompressed NBT, and compressed as a region file would hold it.
            CompoundTag saved = new CompoundTag();
            craft.saveAsPassenger(saved);
            byte[] savedBytes = nbtBytes(saved);
            metric("saved_bytes", size, savedBytes.length);
            metric("saved_bytes_deflated", size, deflated(savedBytes));

            // Per-tick sizes of what vanilla sends for a moving, turning craft (S1), without
            // the packet id and compression framing.
            craft.setVelocity(new Vector3d(2, 0, 0));
            craft.setSpin(new Vector3d(0, 1, 0), 10);
            craft.tick();
            craft.getEntityData().packDirty(); // the first sync of everything is not a per-tick update
            craft.tick();
            RegistryFriendlyByteBuf packet = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
            List<SynchedEntityData.DataValue<?>> dirty = craft.getEntityData().packDirty();
            ClientboundSetEntityDataPacket.STREAM_CODEC.encode(packet,
                    new ClientboundSetEntityDataPacket(craft.getId(), dirty));
            metric("s1_entity_data_packet_bytes", size, packet.readableBytes());
            packet.clear();
            ClientboundMoveEntityPacket.Pos.STREAM_CODEC.encode(packet,
                    new ClientboundMoveEntityPacket.Pos(craft.getId(), (short) 8192, (short) 0, (short) 0, false));
            metric("s1_move_packet_bytes", size, packet.readableBytes());

            // Server cost of one craft with four riders: its tick and positioning the riders.
            List<ArmorStand> riders = new java.util.ArrayList<>();
            for (int seat = 0; seat < 4; seat++) {
                ArmorStand stand = new ArmorStand(EntityType.ARMOR_STAND, helper.getLevel());
                helper.getLevel().addFreshEntity(stand);
                craft.board(stand, seat);
                riders.add(stand);
            }
            for (int i = 0; i < 200; i++) {
                craft.tick();
                riders.forEach(craft::positionRider);
            }
            long tickNanos = 0;
            long riderNanos = 0;
            for (int i = 0; i < TICKS; i++) {
                long t0 = System.nanoTime();
                craft.tick();
                long t1 = System.nanoTime();
                riders.forEach(craft::positionRider);
                long t2 = System.nanoTime();
                tickNanos += t1 - t0;
                riderNanos += t2 - t1;
            }
            metric("craft_tick_ns", size, tickNanos / TICKS);
            metric("position_four_riders_ns", size, riderNanos / TICKS);

            riders.forEach(stand -> stand.discard());
            craft.discard();
        }
        helper.succeed();
    }
}
