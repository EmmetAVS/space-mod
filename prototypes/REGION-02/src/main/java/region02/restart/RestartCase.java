package region02.restart;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import region02.Chunks;
import region02.Region;
import region02.RegionManager;
import region02.math.Lvlh;
import region02.math.RegionMath;
import region02.math.Scenarios;
import region02.math.Thresholds;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;

/**
 * The set-up of one interrupted-transfer case: two craft, a player seated in each and one floating
 * beside the second, arranged so that one transfer of the wanted kind falls due as soon as
 * {@link #release} puts the thresholds back.
 *
 * @param procedure {@code near} or {@code distant}
 * @param kind {@code merge}, {@code split} or {@code hop} (a stage of a near merge)
 */
public record RestartCase(String procedure, String kind, List<CraftEntity> craft, List<UUID> players) {
    /** Thresholds under which nothing is due: a merge needs 1 m, a split 1000 m. */
    private static final Thresholds APART = new Thresholds(1, 1, 1000, 800, false, 0);
    /** Under these the second craft of a split case joins the first one's region. */
    private static final Thresholds TOGETHER = new Thresholds(400, 128, 1000, 800, false, 0);
    public static final List<String> PLAYERS = List.of("r2seatA", "r2seatB", "r2float");

    /** How far a staged merge's regions start apart: two jumps and a bit. */
    public static final double STAGED = 300;

    /** Creates the craft and their regions; the craft are ticking some ticks later. */
    public static RestartCase build(RegionManager manager, String procedure, String kind) {
        return build(manager, procedure, kind, STAGED);
    }

    /**
     * As above; {@code mismatch} is how far a near merge's absorbed region lies from where it belongs
     * (a {@code hop} case only), 300 for the restart cases and about 370 for three jumps.
     */
    public static RestartCase build(RegionManager manager, String procedure, String kind, double mismatch) {
        manager.procedure(procedure);
        boolean split = kind.equals("split");
        manager.thresholds(split ? TOGETHER : APART);
        ServerLevel space = manager.server().getLevel(SpaceDimension.KEY);
        AstroState reference = Scenarios.reference(manager.now());
        AstroState a = Lvlh.state(reference, Vector3.ZERO, Vector3.ZERO);
        // Truth: B is 100 m behind A for a merge, 330 m behind for a split.
        AstroState b = Lvlh.state(reference, new Vector3(0, split ? -330 : -100, 0), Vector3.ZERO);
        List<CraftEntity> craft = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            BlockPos at = new BlockPos(8 * i, 128, 0);
            Chunks.ready(space, List.of(net.minecraft.world.phys.Vec3.atCenterOf(at)));
            CraftEntity made = CraftEntity.create(space,
                    new CraftPose(new Vec(at.getX() + 0.5, at.getY(), 0.5), Quat.IDENTITY));
            if (!space.addFreshEntity(made)) {
                throw new IllegalStateException("a craft could not be added");
            }
            craft.add(made);
        }
        Region first = manager.allocate(craft.get(0), a, null);
        if (split) {
            manager.orbit(craft.get(1), b);
        } else if (procedure.equals("distant")) {
            manager.allocate(craft.get(1), b, null);
        } else {
            // A region of B's own, near A's: the mismatch is what a split and a drift would have left,
            // within one jump for a merge, and more than two jumps for a staged one.
            Vector3 truth = RegionMath.nativePosition(first.anchor(), a, b);
            manager.allocate(craft.get(1), b, truth.plus(new Vector3(kind.equals("hop") ? mismatch : 100, 0, 0)));
        }
        return new RestartCase(procedure, kind, craft,
                PLAYERS.stream().map(name -> FakePlayers.profile(name).getId()).toList());
    }

    /** Seats the first two players and floats a third, if there is one, beside the second craft. */
    public void seat(RegionManager manager, List<ServerPlayer> joined) {
        ServerLevel space = manager.server().getLevel(SpaceDimension.KEY);
        for (int i = 0; i < 2; i++) {
            ServerPlayer player = joined.get(i);
            CraftEntity c = craft.get(i);
            space.getChunk(c.chunkPosition().x, c.chunkPosition().z);
            player.teleportTo(space, c.getX(), c.getY() + 3, c.getZ(), 0, 0);
            player.hasChangedDimension();
            String refusal = c.board(player, 0);
            if (refusal != null) {
                throw new IllegalStateException(refusal);
            }
        }
        if (joined.size() < 3) {
            return;
        }
        CraftEntity beside = craft.get(1);
        ServerPlayer floating = joined.get(2);
        ChunkPos chunk = beside.chunkPosition();
        space.getChunk(chunk.x, chunk.z);
        floating.getAbilities().flying = true;
        floating.teleportTo(space, beside.getX() + 6, beside.getY() + 1, beside.getZ() + 3, 0, 0);
        floating.hasChangedDimension();
    }

    /** Puts the thresholds back: the transfer is made at the start of the next tick. */
    public void release(RegionManager manager) {
        manager.thresholds(Thresholds.DEFAULT);
    }
}
