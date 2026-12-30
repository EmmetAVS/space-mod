package world01.server;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;

/**
 * Collects what a player is sent during a crossing into one bundle, which a client handles in one go. Otherwise it
 * could draw a frame between the new world and the craft in it. Server thread only.
 */
public final class Bundles {
    /** @param packets how many; @param outside those sent on their own, ahead of the rest */
    public record Sent(int packets, int outside, boolean bundled) {}

    private static final int LIMIT = 4096;

    private static final class Open {
        final List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
        int outside;
    }

    private static final Map<ServerCommonPacketListenerImpl, Open> OPEN = new IdentityHashMap<>();

    static void open(ServerCommonPacketListenerImpl connection) {
        OPEN.put(connection, new Open());
    }

    /** Called for every packet sent to anyone. @return whether it was kept */
    @SuppressWarnings("unchecked")
    public static boolean take(ServerCommonPacketListenerImpl connection, Packet<?> packet,
            PacketSendListener listener) {
        if (OPEN.isEmpty() || !connection.getMainThreadEventLoop().isSameThread()) {
            return false;
        }
        Open open = OPEN.get(connection);
        if (open == null) {
            return false;
        }
        if (listener != null || packet.isTerminal()) {
            open.outside++;
            return false;
        }
        if (packet instanceof BundlePacket<?> bundle) {
            bundle.subPackets().forEach(p -> open.packets.add((Packet<? super ClientGamePacketListener>) p));
        } else {
            open.packets.add((Packet<? super ClientGamePacketListener>) packet);
        }
        return true;
    }

    static Sent close(ServerCommonPacketListenerImpl connection) {
        Open open = OPEN.remove(connection);
        boolean bundled = open.packets.size() <= LIMIT;
        if (bundled) {
            connection.send(new ClientboundBundlePacket(open.packets));
        } else {
            open.packets.forEach(connection::send);
        }
        return new Sent(open.packets.size(), open.outside, bundled);
    }

    private Bundles() {}
}
