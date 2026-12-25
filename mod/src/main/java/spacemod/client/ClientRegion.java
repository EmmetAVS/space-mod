package spacemod.client;

import java.util.Optional;
import java.util.function.LongFunction;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import spacemod.SpaceMod;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftDesign;
import spacemod.craft.CraftEntity;
import spacemod.craft.OrbitTag;
import spacemod.frames.AstroState;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.Vector3;
import spacemod.region.Coordinates;
import spacemod.region.Member;
import spacemod.region.Pace;
import spacemod.region.RegionMessage;

/** The region the local player floats in, and keeping pace with what they float beside (REGION-04 R5). */
@EventBusSubscriber(modid = SpaceMod.MOD_ID, value = Dist.CLIENT)
public final class ClientRegion {
    /** Within this of a hull or a structure's box, a player keeps pace with it. */
    private static final double RANGE = 32;

    private static final Pace PACE = new Pace();
    private static Vector3 anchor;
    /** Null while the player is in no region. */
    private static CoastingOrbit origin;
    private static Optional<RegionMessage.Corners> structure = Optional.empty();
    private static boolean seated;
    private static boolean pacing;

    @SubscribeEvent
    static void onSetup(FMLClientSetupEvent event) {
        RegionMessage.onReceived = message -> become(message.content());
    }

    /** What the player's region stands for from now on, or empty if they are in none. */
    static void become(Optional<RegionMessage.Content> region) {
        RegionMessage.Content content = region.orElse(null);
        origin = content == null ? null : OrbitTag.decode(content.origin());
        anchor = content == null ? null : Coordinates.vector(content.anchor());
        structure = content == null ? Optional.empty() : content.structure();
    }

    // A new player starts in no region, and the server does not say so.
    @SubscribeEvent
    static void onRespawn(ClientPlayerNetworkEvent.Clone event) {
        reset();
    }

    static void reset() {
        origin = null;
        anchor = null;
        structure = Optional.empty();
        seated = false;
        pacing = false;
        PACE.reset();
    }

    private static RegionFrame frame(long t) {
        return origin != null && origin.stateAt(t) instanceof CoastingOrbit.At at
                ? new RegionFrame(anchor, at.state()) : null;
    }

    /** Keeps {@link #state} from repeating whole hops of an old anchor. Display copy only. */
    static void advanceTo(long t) {
        if (origin != null) {
            origin.advanceTo(t);
        }
    }

    /** The state that a position in the player's region stands for, or null. */
    static AstroState state(Vec3 position, long t) {
        RegionFrame frame = frame(t);
        return frame == null ? null : frame.toAstro(new NativeState(Coordinates.vector(position), Vector3.ZERO));
    }

    /** Before anything changes the player's velocity in a tick: leaves them their own part of it. */
    public static void beginStep(LocalPlayer player) {
        boolean gotUp = seated && !player.isPassenger();
        seated = player.getVehicle() instanceof CraftEntity;
        if (origin == null || player.isPassenger() || !SkyState.hasTime()) {
            pacing = false;
            PACE.reset();
            return;
        }
        pacing = true;
        player.setDeltaMovement(Coordinates.vec3(PACE.begin(Coordinates.vector(player.getDeltaMovement()),
                paced(player), SkyState.nextTime(), gotUp)));
    }

    /** What a transfer that makes everything {@code faster} (blocks per tick) adds to the player's velocity. */
    static Vec3 change(Vec3 faster) {
        return Coordinates.vec3(PACE.change(Coordinates.vector(faster)));
    }

    /** What the player moves by, given their own movement. */
    public static Vec3 withPace(Vec3 own) {
        return pacing ? own.add(Coordinates.vec3(PACE.step())) : own;
    }

    /** After everything that brakes the player. */
    public static void endStep(LocalPlayer player) {
        if (pacing) {
            pacing = false;
            player.setDeltaMovement(player.getDeltaMovement().add(Coordinates.vec3(PACE.step())));
        }
    }

    /** Where the thing to keep pace with is at a time: a craft, else what is at rest in the region. */
    private static LongFunction<Vector3> paced(LocalPlayer player) {
        double nearest = Math.min(RANGE, structure.map(box -> distance(box, player.position()))
                .orElse(Double.POSITIVE_INFINITY));
        boolean atStructure = structure.isPresent() && nearest < RANGE;
        CraftEntity beside = null;
        for (Entity entity : ((ClientLevel) player.level()).entitiesForRendering()) {
            if (entity instanceof CraftEntity craft && !craft.isRemoved() && craft.orbit().isPresent()) {
                double distance = CraftDesign.distance(craft.pose().toLocal(Coordinates.vec(player.position())));
                if (distance < nearest || distance == nearest && !atStructure && beside == null) {
                    nearest = distance;
                    beside = craft;
                }
            }
        }
        CraftEntity craft = beside;
        return t -> {
            RegionFrame frame = craft == null ? null : frame(t);
            AstroState state = frame == null ? null : craft.astroState(t).orElse(null);
            return state == null ? null
                    : frame.toNative(Member.in(frame.origin().body(), state)).position();
        };
    }

    private static double distance(RegionMessage.Corners box, Vec3 at) {
        BlockPos min = box.min();
        BlockPos max = box.max();
        double x = Math.max(0, Math.max(min.getX() - at.x, at.x - max.getX() - 1));
        double y = Math.max(0, Math.max(min.getY() - at.y, at.y - max.getY() - 1));
        double z = Math.max(0, Math.max(min.getZ() - at.z, at.z - max.getZ() - 1));
        return Math.sqrt(x * x + y * y + z * z);
    }

    private ClientRegion() {}
}
