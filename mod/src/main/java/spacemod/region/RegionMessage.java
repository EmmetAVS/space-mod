package spacemod.region;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import spacemod.SpaceMod;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.OrbitTag;
import spacemod.orbit.Vector3;
import spacemod.universe.StructureRecord;
import spacemod.universe.StructureRecord.Box;

/**
 * Tells a floating player's client what their region stands for, for drawing the sky and keeping
 * pace (REGION-04 R5); empty for a player who is in none. Sent when it changes.
 */
public record RegionMessage(Optional<Content> content) implements CustomPacketPayload {
    /**
     * @param origin as {@link OrbitTag} encodes it
     * @param structure the least and greatest corners of the box around the region's blocks
     */
    public record Content(Vec3 anchor, CompoundTag origin, Optional<Corners> structure) {}

    public record Corners(BlockPos min, BlockPos max) {
        static final StreamCodec<RegistryFriendlyByteBuf, Corners> CODEC = StreamCodec.of(
                (buffer, corners) -> {
                    buffer.writeBlockPos(corners.min);
                    buffer.writeBlockPos(corners.max);
                }, buffer -> new Corners(buffer.readBlockPos(), buffer.readBlockPos()));
    }

    public static final Type<RegionMessage> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SpaceMod.MOD_ID, "region"));
    static final StreamCodec<RegistryFriendlyByteBuf, Content> CONTENT = StreamCodec.of((buffer, content) -> {
        buffer.writeVec3(content.anchor);
        buffer.writeNbt(content.origin);
        ByteBufCodecs.optional(Corners.CODEC).encode(buffer, content.structure);
    }, buffer -> new Content(buffer.readVec3(), buffer.readNbt(), ByteBufCodecs.optional(Corners.CODEC).decode(buffer)));
    static final StreamCodec<RegistryFriendlyByteBuf, RegionMessage> CODEC =
            ByteBufCodecs.optional(CONTENT).map(RegionMessage::new, RegionMessage::content);

    /** Set by the client's own classes, so that registering here loads none of them on a server. */
    public static volatile Consumer<RegionMessage> onReceived = message -> {};

    /** What a region was when its message was made, by identity. */
    private record Key(Region region, Object anchor, Object origin, Box box) {
        static Key of(Region region) {
            return new Key(region, region.anchor(), region.origin(),
                    region.structure() == null ? null : region.structure().box());
        }

        boolean same(Key o) {
            return o != null && region == o.region && anchor == o.anchor && origin == o.origin
                    && java.util.Objects.equals(box, o.box);
        }
    }

    /** What each player's client was last told. */
    private static final Map<ServerPlayer, Key> TOLD = new WeakHashMap<>();

    @Override
    public Type<RegionMessage> type() {
        return TYPE;
    }

    /** Once a tick, after any transfer. */
    static void send(RegionManager manager, ServerLevel space) {
        Map<UUID, Region> floating = new HashMap<>();
        for (Region region : manager.regions()) {
            manager.floatingIn(region).forEach(player -> floating.put(player.getUUID(), region));
        }
        for (ServerPlayer player : space.players()) {
            Region region = floating.get(player.getUUID());
            Key key = region == null ? null : Key.of(region);
            Key told = TOLD.get(player);
            if (key == null ? told == null : key.same(told)) {
                continue;
            }
            // Not every connection has the channel; game tests log players in without one.
            if (player.connection.hasChannel(TYPE)) {
                PacketDistributor.sendToPlayer(player, new RegionMessage(Optional.ofNullable(region)
                        .map(RegionMessage::content)));
            }
            if (key == null) {
                TOLD.remove(player);
            } else {
                TOLD.put(player, key);
            }
        }
    }

    private static Content content(Region region) {
        return content(region.anchor(), region.origin(), region.structure());
    }

    /** @param structure the region's structure, or null */
    static Content content(Vector3 anchor, CoastingOrbit origin, StructureRecord structure) {
        return new Content(Coordinates.vec3(anchor), OrbitTag.encode(origin),
                Optional.ofNullable(structure).map(there -> {
                    Box box = there.box();
                    return new Corners(new BlockPos(box.minX(), box.minY(), box.minZ()),
                            new BlockPos(box.maxX(), box.maxY(), box.maxZ()));
                }));
    }

    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(TYPE, CODEC, (message, context) -> onReceived.accept(message));
        }

        private Registration() {}
    }
}
