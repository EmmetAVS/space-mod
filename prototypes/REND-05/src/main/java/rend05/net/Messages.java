package rend05.net;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rend05.view.CraftRecord;
import rend05.view.FrameGate;
import rend05.view.TrackTable;
import spacemod.SpaceMod;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** The prototype's messages to clients. */
public final class Messages {
    /** Records of craft that changed, and craft that ended or left the drawing range. */
    public record States(TrackTable.Update update) implements CustomPacketPayload {
        public static final Type<States> TYPE = payloadType("states");
        public static final StreamCodec<FriendlyByteBuf, States> CODEC = StreamCodec.of((buffer, p) -> {
            buffer.writeCollection(p.update.records(), (b, entry) -> {
                FriendlyByteBuf out = (FriendlyByteBuf) b;
                out.writeBoolean(entry.fresh());
                writeRecord(out, entry.record());
            });
            buffer.writeCollection(p.update.ends(), (b, end) -> {
                b.writeLong(end.id().getMostSignificantBits());
                b.writeLong(end.id().getLeastSignificantBits());
                b.writeLong(end.t());
                b.writeBoolean(end.destroyed());
            });
        }, buffer -> {
            int records = buffer.readVarInt();
            List<TrackTable.Entry> entries = new ArrayList<>();
            for (int i = 0; i < records; i++) {
                boolean fresh = buffer.readBoolean();
                entries.add(new TrackTable.Entry(readRecord(buffer), fresh));
            }
            int count = buffer.readVarInt();
            List<TrackTable.End> ends = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                ends.add(new TrackTable.End(buffer.readUUID(), buffer.readLong(), buffer.readBoolean()));
            }
            return new States(new TrackTable.Update(entries, ends));
        });

        @Override
        public Type<States> type() {
            return TYPE;
        }
    }

    /** A floating player's region frame; no anchor if they are in no region. */
    public record Frame(FrameGate.Frame frame) implements CustomPacketPayload {
        public static final Type<Frame> TYPE = payloadType("frame");
        public static final StreamCodec<FriendlyByteBuf, Frame> CODEC = StreamCodec.of((buffer, p) -> {
            FrameGate.Frame f = p.frame;
            buffer.writeVarInt(f.sequence());
            buffer.writeBoolean(f.anchor() != null);
            if (f.anchor() != null) {
                writeVec(buffer, f.anchor());
                writeState(buffer, f.origin());
            }
            writeVec(buffer, f.movedTo());
            writeVec(buffer, f.shift());
        }, buffer -> {
            int sequence = buffer.readVarInt();
            boolean present = buffer.readBoolean();
            Vec anchor = present ? readVec(buffer) : null;
            AstroState origin = present ? readState(buffer) : null;
            return new Frame(new FrameGate.Frame(sequence, anchor, origin, readVec(buffer), readVec(buffer)));
        });

        @Override
        public Type<Frame> type() {
            return TYPE;
        }
    }

    /**
     * How the session wants the client to draw: the hand-over policy, and for its own purposes a craft to
     * watch.
     *
     * @param picture check the finished picture for the watched craft, tinting the others
     * @param autoLook turn the view towards the watched craft
     * @param arrow show where the watched craft is
     */
    public record Control(int policy, boolean picture, boolean autoLook, boolean arrow, Optional<UUID> watch)
            implements CustomPacketPayload {
        public static final Type<Control> TYPE = payloadType("control");
        public static final StreamCodec<FriendlyByteBuf, Control> CODEC = StreamCodec.of((buffer, p) -> {
            buffer.writeVarInt(p.policy);
            buffer.writeBoolean(p.picture);
            buffer.writeBoolean(p.autoLook);
            buffer.writeBoolean(p.arrow);
            buffer.writeOptional(p.watch, (b, id) -> ((FriendlyByteBuf) b).writeUUID(id));
        }, buffer -> new Control(buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(),
                buffer.readBoolean(), buffer.readOptional(b -> ((FriendlyByteBuf) b).readUUID())));

        @Override
        public Type<Control> type() {
            return TYPE;
        }
    }

    // Set by the client classes, so that registering here loads none of them on a server.
    public static volatile Consumer<States> onStates = p -> {};
    public static volatile Consumer<Frame> onFrame = p -> {};
    public static volatile Consumer<Control> onControl = p -> {};

    private static void writeVec(FriendlyByteBuf buffer, Vec v) {
        buffer.writeDouble(v.x());
        buffer.writeDouble(v.y());
        buffer.writeDouble(v.z());
    }

    private static Vec readVec(FriendlyByteBuf buffer) {
        return new Vec(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    private static void writeState(FriendlyByteBuf buffer, AstroState state) {
        buffer.writeUtf(state.body());
        buffer.writeLong(state.t());
        Vector3 r = state.state().position();
        Vector3 v = state.state().velocity();
        for (double value : new double[] {r.x(), r.y(), r.z(), v.x(), v.y(), v.z()}) {
            buffer.writeDouble(value);
        }
    }

    private static AstroState readState(FriendlyByteBuf buffer) {
        String body = buffer.readUtf();
        long t = buffer.readLong();
        return new AstroState(body, t, new StateVector(
                new Vector3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
                new Vector3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble())));
    }

    private static void writeRecord(FriendlyByteBuf buffer, CraftRecord record) {
        buffer.writeUUID(record.id());
        writeState(buffer, record.anchor());
        buffer.writeLong(record.t());
        Quat q = record.rotation();
        buffer.writeDouble(q.x());
        buffer.writeDouble(q.y());
        buffer.writeDouble(q.z());
        buffer.writeDouble(q.w());
        writeVec(buffer, record.spin());
        buffer.writeDouble(record.throttle());
        buffer.writeBoolean(record.thrusting());
        writeVec(buffer, record.steering());
    }

    private static CraftRecord readRecord(FriendlyByteBuf buffer) {
        UUID id = buffer.readUUID();
        AstroState anchor = readState(buffer);
        long t = buffer.readLong();
        Quat rotation = new Quat(buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
        return new CraftRecord(id, anchor, t, rotation, readVec(buffer), buffer.readDouble(), buffer.readBoolean(),
                readVec(buffer));
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("rend05", path));
    }

    /** Sends to a player whose client has the channel; game tests' players have none. */
    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection.hasChannel(payload.type())) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    /** A message as it goes into the packet, without the packet's own few bytes. */
    @SuppressWarnings("unchecked")
    public static <T extends CustomPacketPayload> byte[] encode(StreamCodec<FriendlyByteBuf, T> codec, T payload) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        codec.encode(buffer, payload);
        byte[] out = new byte[buffer.readableBytes()];
        buffer.readBytes(out);
        buffer.release();
        return out;
    }

    public static int size(CustomPacketPayload payload) {
        if (payload instanceof States states) {
            return encode(States.CODEC, states).length;
        }
        if (payload instanceof Frame frame) {
            return encode(Frame.CODEC, frame).length;
        }
        return payload instanceof Control control ? encode(Control.CODEC, control).length : 0;
    }

    @EventBusSubscriber(modid = SpaceMod.MOD_ID)
    static final class Registration {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            var registrar = event.registrar("1");
            registrar.playToClient(States.TYPE, adapt(States.CODEC), (p, context) -> onStates.accept(p));
            registrar.playToClient(Frame.TYPE, adapt(Frame.CODEC), (p, context) -> onFrame.accept(p));
            registrar.playToClient(Control.TYPE, adapt(Control.CODEC), (p, context) -> onControl.accept(p));
        }

        private static <T> StreamCodec<RegistryFriendlyByteBuf, T> adapt(StreamCodec<FriendlyByteBuf, T> codec) {
            return StreamCodec.of((buffer, value) -> codec.encode(buffer, value), codec::decode);
        }

        private Registration() {}
    }

    private Messages() {}
}
