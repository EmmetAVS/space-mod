package session;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import java.util.List;
import java.util.TreeMap;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;

/**
 * Counts and bytes, before compression, by kind of message. A handler beside the encoder sees the message and
 * another, on its other side, the bytes that it became; the same beside the decoder.
 */
final class Traffic {
    private static final List<Column> COLUMNS = List.of(new Column("player", ""), new Column("direction", ""),
            new Column("message", ""), new Column("count", ""), new Column("bytes", "bytes"));

    private static final class Sum {
        int count;
        long bytes;
    }

    private static final TreeMap<String, Sum> SUMS = new TreeMap<>();

    static void watch(ServerPlayer player) {
        ChannelPipeline pipeline = player.connection.getConnection().channel().pipeline();
        if (pipeline.get("encoder") == null || pipeline.get("decoder") == null
                || pipeline.get("session-out-bytes") != null) {
            return;
        }
        String name = player.getScoreboardName();
        String[] out = {"other"};
        long[] in = {0};
        pipeline.addBefore("encoder", "session-out-bytes", new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                if (message instanceof ByteBuf bytes) {
                    add(name + ",to_client," + out[0], bytes.readableBytes());
                }
                super.write(context, message, promise);
            }
        });
        pipeline.addAfter("encoder", "session-out-kind", new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                out[0] = kind(message);
                super.write(context, message, promise);
            }
        });
        pipeline.addBefore("decoder", "session-in-bytes", new ChannelInboundHandlerAdapter() {
            @Override
            public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
                in[0] = message instanceof ByteBuf bytes ? bytes.readableBytes() : 0;
                super.channelRead(context, message);
            }
        });
        pipeline.addAfter("decoder", "session-in-kind", new ChannelInboundHandlerAdapter() {
            @Override
            public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
                add(name + ",to_server," + kind(message), in[0]);
                super.channelRead(context, message);
            }
        });
    }

    private static String kind(Object message) {
        return switch (message) {
            case ClientboundCustomPayloadPacket own -> own.payload().type().id().toString();
            case ServerboundCustomPayloadPacket own -> own.payload().type().id().toString();
            case Packet<?> packet -> packet.type().id().getPath();
            default -> "other";
        };
    }

    private static synchronized void add(String key, long bytes) {
        Sum sum = SUMS.computeIfAbsent(key, k -> new Sum());
        sum.count++;
        sum.bytes += bytes;
    }

    /** Once a second. */
    static synchronized void write() {
        Out.Table table = Out.table("server.messages", COLUMNS);
        SUMS.forEach((key, sum) -> {
            String[] parts = key.split(",", 3);
            table.write(parts[0], parts[1], parts[2], sum.count, sum.bytes);
        });
        SUMS.clear();
    }

    private Traffic() {}
}
