package rend05.gametest;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import region02.Region;
import region02.RegionManager;
import region02.math.Thresholds;
import region02.restart.FakePlayers;
import rend05.net.Messages;
import rend05.server.StateTable;
import rend05.session.ScenarioPlay;
import rend05.view.ClientTable;
import rend05.view.Coast;
import rend05.view.CraftHistory;
import rend05.view.CraftRecord;
import rend05.view.FrameGate;
import rend05.view.Scenarios;
import region02.math.Lvlh;
import spacemod.SpaceMod;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntities;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.orbit.Vector3;
import spacemod.space.SpaceDimension;
import spacemod.universe.Universe;

/**
 * What clients are sent (spec R5): for loaded and unloaded craft, its order against the clock, and at a
 * merge, split, recentring and destruction. Every message is encoded and decoded, and craft positions are
 * rebuilt from what was decoded.
 */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TableGameTests {
    private static final double MILLIMETRE = 0.001;

    /** One test's world, emptied first, with one simulated player and what was sent to them. */
    private static final class World {
        final GameTestHelper helper;
        final MinecraftServer server;
        final ServerLevel space;
        final FakePlayers.Joined joined;
        final ServerPlayer player;
        ClientTable client = new ClientTable();
        final List<CustomPacketPayload> sent = new ArrayList<>();
        final List<FrameGate.Frame> frames = new ArrayList<>();
        final List<String> faults = new ArrayList<>();
        int records;
        int ends;
        /** Where the reference orbit starts: one orbit for the whole test. */
        AstroState start;
        /** Run on every message of records, at the moment it is sent. */
        Runnable onStates = () -> {};

        World(GameTestHelper helper) {
            this.helper = helper;
            this.server = helper.getLevel().getServer();
            this.space = server.getLevel(SpaceDimension.KEY);
            server.getPlayerList().setViewDistance(10);
            RegionManager manager = manager();
            manager.endScenarios();
            manager.clear();
            ScenarioPlay.destroyAllCraft(server);
            manager.thresholds(Thresholds.DEFAULT);
            manager.procedure("near");
            manager.auto(true);
            StateTable.of(server).clear();
            start = Scenarios.reference(StateTable.of(server).now());
            joined = FakePlayers.join(server, FakePlayers.profile("rend05-" + UUID.randomUUID().toString()
                    .substring(0, 6)));
            player = joined.player();
            table().forget(player.getUUID());
            table().sink = this::receive;
        }

        RegionManager manager() {
            return RegionManager.of(server);
        }

        StateTable table() {
            return StateTable.of(server);
        }

        private void receive(ServerPlayer to, CustomPacketPayload payload) {
            if (to != player) {
                return;
            }
            if (payload instanceof Messages.States states) {
                Messages.States decoded = Messages.States.CODEC.decode(
                        new FriendlyByteBuf(Unpooled.wrappedBuffer(Messages.encode(Messages.States.CODEC, states))));
                client.apply(decoded.update());
                records += decoded.update().records().size();
                ends += decoded.update().ends().size();
                sent.add(decoded);
                onStates.run();
            } else if (payload instanceof Messages.Frame frame) {
                Messages.Frame decoded = Messages.Frame.CODEC.decode(
                        new FriendlyByteBuf(Unpooled.wrappedBuffer(Messages.encode(Messages.Frame.CODEC, frame))));
                frames.add(decoded.frame());
                sent.add(decoded);
            }
        }

        CraftEntity craft(int column) {
            space.getChunk(column * 8 >> 4, 0);
            CraftEntity made = CraftEntity.create(space,
                    new CraftPose(new Vec(column * 8 + 0.5, 128, 0.5), Quat.IDENTITY));
            check(space.addFreshEntity(made), "the craft was not added");
            return made;
        }

        /** A state beside the reference orbit of the scenarios, {@code offset} metres from it. */
        AstroState at(double x, double y, double z) {
            return Lvlh.state(Coast.at(start, table().now()).orElseThrow(), new Vector3(x, y, z), Vector3.ZERO);
        }

        void seat(CraftEntity craft) {
            player.teleportTo(space, craft.getX(), craft.getY() + 3, craft.getZ(), 0, 0);
            player.hasChangedDimension();
            String refusal = craft.board(player, 0);
            check(refusal == null, "could not sit: " + refusal);
        }

        void floatBeside(CraftEntity craft, double dx) {
            player.stopRiding();
            player.getAbilities().flying = true;
            player.teleportTo(space, craft.getX() + dx, craft.getY() + 1, craft.getZ(), 0, 0);
            player.hasChangedDimension();
        }

        /** The craft as the client has it at the clock's value, against the server's own state now. */
        double stateError(UUID craft, AstroState truth) {
            CraftHistory history = client.histories().get(craft);
            if (history == null) {
                return Double.POSITIVE_INFINITY;
            }
            return history.at(truth.t())
                    .map(s -> s.state().state().position().minus(truth.state().position()).norm())
                    .orElse(Double.POSITIVE_INFINITY);
        }

        void answer() {
            FakePlayers.answer(joined);
        }

        void check(boolean condition, String message) {
            helper.assertTrue(condition, message);
        }

        void close() {
            table().sink = Messages::send;
            player.stopRiding();
            server.getPlayerList().remove(player);
            manager().clear();
            ScenarioPlay.destroyAllCraft(server);
            table().clear();
        }
    }

    /** At each message, every craft it names is where the server has it, to a millimetre. */
    private static void verifyAgainstEntities(World w, List<CraftEntity> craft) {
        long now = w.table().now();
        for (CraftEntity c : craft) {
            if (c.isRemoved()) {
                continue;
            }
            AstroState truth = c.astroState(now).orElseThrow();
            double error = w.stateError(c.craftId(), truth);
            if (error > MILLIMETRE) {
                w.faults.add("state of " + c.shortId() + " off by " + error + " m");
            }
        }
    }

    /** The server's native position of a member, rebuilt from the client's state of it and of the viewer's. */
    private static double nativeError(World w, CraftEntity viewer, CraftEntity other) {
        long now = w.table().now();
        AstroState own = w.client.histories().get(viewer.craftId()).at(now).orElseThrow().state();
        AstroState theirs = w.client.histories().get(other.craftId()).at(now).orElseThrow().state();
        Vector3 d = NativeAxes.toNative(theirs.state().position().minus(own.state().position()));
        return viewer.position().add(d.x(), d.y(), d.z()).distanceTo(other.position());
    }

    @GameTest(template = "empty", batch = "rend05_coast", timeoutTicks = 400)
    public static void aCoastingCraftIsSentOnce(GameTestHelper helper) {
        World w = new World(helper);
        CraftEntity own = w.craft(0);
        CraftEntity other = w.craft(2);
        w.manager().orbit(own, w.at(0, 0, 0));
        w.manager().orbit(other, w.at(0, 100, 0));
        w.seat(own);
        List<Long> clockAtSend = new ArrayList<>();
        w.onStates = () -> clockAtSend.add(w.table().now());
        int[] afterFirst = new int[1];
        helper.startSequence()
                .thenExecuteFor(10, w::answer)
                .thenExecute(() -> afterFirst[0] = w.records)
                .thenExecuteFor(60, w::answer)
                .thenExecute(() -> {
                    w.check(w.records == afterFirst[0], "coasting craft were sent again: " + w.records + " after "
                            + afterFirst[0]);
                    w.check(w.records == 2, "one record for each craft, not " + w.records);
                    double error = nativeError(w, own, other);
                    w.check(error <= MILLIMETRE, "native position off by " + error + " m");
                    // Sent before the clock moved on: at the value the records are about.
                    w.check(clockAtSend.stream().allMatch(t -> t == ((Messages.States) w.sent.get(0)).update()
                            .records().get(0).record().t()), "sent after the clock advanced: " + clockAtSend);
                    w.check(w.table().now() > clockAtSend.get(0), "the clock did not move on");
                    w.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "rend05_burn", timeoutTicks = 400)
    public static void aTurnAndABurnAreSentAsTheyHappen(GameTestHelper helper) {
        World w = new World(helper);
        CraftEntity own = w.craft(0);
        CraftEntity other = w.craft(2);
        w.manager().orbit(own, w.at(0, 0, 0));
        w.manager().orbit(other, w.at(0, 150, 0));
        w.seat(own);
        w.onStates = () -> verifyAgainstEntities(w, List.of(own, other));
        int[] tick = new int[1];
        int[] atStart = new int[1];
        List<Double> rotationError = new ArrayList<>();
        helper.startSequence()
                .thenExecuteFor(10, w::answer)
                .thenExecute(() -> atStart[0] = w.records)
                .thenExecuteFor(40, () -> {
                    w.answer();
                    int k = tick[0]++;
                    // Turn for 1 s, then burn for 1 s. At 150 m a quarter pixel is 5 cm, which coasting
                    // from the last record passes every third tick of this burn.
                    other.scriptControls(k < 20 ? new Vec(0, Math.PI / 4, 0) : Vec.ZERO, 0.25, k >= 20);
                })
                .thenExecuteAfter(12, () -> {
                    long now = w.table().now();
                    double error = w.stateError(other.craftId(), other.astroState(now).orElseThrow());
                    w.check(error <= MILLIMETRE, "after the burn, off by " + error + " m");
                    double angle = w.client.histories().get(other.craftId()).at(now).orElseThrow().rotation()
                            .angleTo(other.pose().rotation());
                    w.check(angle < 1e-6, "after the turn, rotated wrongly by " + angle);
                    w.check(w.faults.isEmpty(), "" + w.faults);
                    int extra = w.records - atStart[0];
                    w.check(extra >= 8 && extra < 40, "records for 1 s of turning and 1 s of thrust: " + extra);
                    w.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "rend05_unloaded", timeoutTicks = 400)
    public static void aCraftWithNoEntityIsSentFromItsRecord(GameTestHelper helper) {
        World w = new World(helper);
        CraftEntity own = w.craft(0);
        w.manager().orbit(own, w.at(0, 0, 0));
        w.seat(own);
        UUID ghost = UUID.randomUUID();
        AstroState[] state = new AstroState[1];
        helper.startSequence()
                .thenExecuteFor(10, w::answer)
                .thenExecute(() -> {
                    state[0] = w.at(0, 20_000, 0);
                    w.table().put(new CraftRecord(ghost, state[0], w.table().now(), Quat.IDENTITY, Vec.ZERO, 0,
                            false, Vec.ZERO));
                })
                .thenExecuteFor(40, w::answer)
                .thenExecute(() -> {
                    long now = w.table().now();
                    double error = w.stateError(ghost, Coast.at(state[0], now).orElseThrow());
                    w.check(error <= MILLIMETRE, "off by " + error + " m");
                    w.check(w.records == 2, "one record each: " + w.records);
                    w.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "rend05_range", timeoutTicks = 400)
    public static void craftEnterAndLeaveAtTheDrawingRange(GameTestHelper helper) {
        World w = new World(helper);
        CraftEntity own = w.craft(0);
        w.manager().orbit(own, w.at(0, 0, 0));
        w.seat(own);
        UUID far = UUID.randomUUID();
        double[] distance = {105_000};
        Runnable place = () -> w.table().put(new CraftRecord(far, w.at(0, distance[0], 0), w.table().now(),
                Quat.IDENTITY, Vec.ZERO, 0, false, Vec.ZERO));
        helper.startSequence()
                .thenExecuteFor(5, w::answer)
                .thenExecute(place)
                .thenExecuteAfter(3, () -> {
                    w.check(!w.client.histories().containsKey(far), "sent from beyond the range");
                    distance[0] = 99_000;
                    place.run();
                })
                .thenExecuteAfter(3, () -> {
                    w.check(w.client.histories().containsKey(far), "not sent within the range");
                    distance[0] = 105_000;
                    place.run();
                })
                .thenExecuteAfter(3, () -> {
                    w.check(w.ends == 0, "dropped within the margin");
                    distance[0] = 112_000;
                    place.run();
                })
                .thenExecuteAfter(3, () -> {
                    w.check(w.ends == 1 && w.client.histories().get(far).endAnnounced(), "not dropped: " + w.ends);
                    w.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "rend05_destroy", timeoutTicks = 400)
    public static void aDestroyedCraftIsAnnouncedWithItsTime(GameTestHelper helper) {
        World w = new World(helper);
        CraftEntity own = w.craft(0);
        CraftEntity other = w.craft(2);
        w.manager().orbit(own, w.at(0, 0, 0));
        w.manager().orbit(other, w.at(0, 100, 0));
        w.seat(own);
        long[] destroyedAt = new long[1];
        helper.startSequence()
                .thenExecuteFor(10, w::answer)
                .thenExecute(() -> {
                    destroyedAt[0] = w.table().now();
                    other.kill();
                })
                .thenExecuteFor(5, w::answer)
                .thenExecute(() -> {
                    CraftHistory history = w.client.histories().get(other.craftId());
                    w.check(w.ends == 1 && history.endAnnounced(), "no end: " + w.ends);
                    w.check(history.endT() == destroyedAt[0], "end at " + history.endT() + ", not " + destroyedAt[0]);
                    w.check(history.goneAt(destroyedAt[0] + 1), "not gone after it");
                    w.check(history.at(destroyedAt[0]).isPresent(), "missing at the time of its end");
                    w.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "rend05_saved", timeoutTicks = 400)
    public static void aSavedCraftWithNoEntityIsSentFromItsRecord(GameTestHelper helper) {
        World w = new World(helper);
        CraftEntity own = w.craft(0);
        w.manager().orbit(own, w.at(0, 0, 0));
        w.seat(own);
        // Saved far from any loaded chunk, so the product gives it no entity.
        spacemod.universe.CraftRecord saved = new spacemod.universe.CraftRecord(UUID.randomUUID());
        saved.setPose(new Vec(3_000_000.5, 128, 3_000_000.5), Quat.IDENTITY);
        saved.setOrbit(new CoastingOrbit(w.at(0, 500, 0), Bodies.CATALOG));
        Universe.of(w.server).register(saved);
        helper.startSequence()
                .thenExecuteFor(10, w::answer)
                .thenExecute(() -> {
                    long now = w.table().now();
                    w.check(saved.entity() == null, "the craft was given an entity");
                    double error = w.stateError(saved.id(), ((CoastingOrbit.At) saved.orbit().stateAt(now)).state());
                    w.check(error <= MILLIMETRE, "state off by " + error + " m");
                    w.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "rend05_discard", timeoutTicks = 400)
    public static void aDiscardedEntityIsNotADestroyedCraft(GameTestHelper helper) {
        World w = new World(helper);
        CraftEntity own = w.craft(0);
        CraftEntity other = w.craft(2);
        w.manager().orbit(own, w.at(0, 0, 0));
        w.manager().orbit(other, w.at(0, 100, 0));
        w.seat(own);
        helper.startSequence()
                .thenExecuteFor(10, w::answer)
                // As the product does with a craft that has moved into a chunk that is not loaded.
                .thenExecute(other::discard)
                .thenExecuteFor(10, w::answer)
                .thenExecute(() -> {
                    w.check(w.ends == 0, "an end was announced: " + w.ends);
                    w.check(w.table().table().current(other.craftId()).isPresent(), "the craft left the table");
                    w.close();
                })
                .thenSucceed();
    }

    /**
     * The floating player's frame as last sent puts every member where the server has it, and the player
     * where the server has them.
     */
    private static void verifyFrame(World w, String after, CraftEntity... members) {
        FrameGate.Frame frame = w.frames.get(w.frames.size() - 1);
        long now = w.table().now();
        for (CraftEntity member : members) {
            Vec saved = Universe.of(w.server).craft(member.craftId()).orElseThrow().position();
            w.check(new Vec3(saved.x(), saved.y(), saved.z()).distanceTo(member.position()) <= MILLIMETRE,
                    after + ": the saved record of " + member.shortId() + " is not where the craft is");
            Region region = w.manager().regionOf(member.craftId()).orElseThrow();
            if (!w.manager().regionAt(w.player.position()).map(Region::id).equals(java.util.Optional.of(region.id()))) {
                continue;
            }
            AstroState state = member.astroState(now).orElseThrow();
            AstroState origin = Coast.at(frame.origin(), now).orElseThrow();
            Vector3 d = NativeAxes.toNative(state.state().position().minus(origin.state().position()));
            Vec3 rebuilt = new Vec3(frame.anchor().x() + d.x(), frame.anchor().y() + d.y(),
                    frame.anchor().z() + d.z());
            w.check(rebuilt.distanceTo(member.position()) <= MILLIMETRE, after + ": " + member.shortId()
                    + " rebuilt " + rebuilt.distanceTo(member.position()) + " m off");
        }
    }

    /** The frames sent since {@code from} whose player was moved. */
    private static List<FrameGate.Frame> moves(World w, int from) {
        return w.frames.subList(from, w.frames.size()).stream().filter(f -> f.shift().length() > 1e-6).toList();
    }

    @GameTest(template = "empty", batch = "rend05_merge", timeoutTicks = 800)
    public static void aMergeSendsTheNewFrameWithTheMove(GameTestHelper helper) {
        World w = new World(helper);
        CraftEntity first = w.craft(0);
        CraftEntity[] made = new CraftEntity[1];
        w.manager().procedure("distant");
        w.manager().auto(false);
        // Two regions of their own, far apart. The older survives a merge, so the player floats by the newer.
        w.manager().allocate(first, w.at(0, 0, 0), null);
        int[] before = new int[1];
        Vec3[] was = new Vec3[1];
        helper.startSequence()
                .thenExecuteAfter(3, () -> {
                    made[0] = w.craft(2);
                    w.manager().allocate(made[0], w.at(0, 2_000, 0), null);
                })
                .thenExecuteAfter(3, () -> w.floatBeside(made[0], 6))
                .thenExecuteFor(20, w::answer)
                .thenExecute(() -> {
                    before[0] = w.frames.size();
                    was[0] = w.player.position();
                    // Bring it within merging distance.
                    made[0].placeInOrbit(w.at(0, 100, 0));
                })
                .thenExecuteFor(10, w::answer)
                .thenExecute(() -> {
                    w.check(w.manager().regionOf(first.craftId()).map(Region::id)
                            .equals(w.manager().regionOf(made[0].craftId()).map(Region::id)), "did not merge");
                    List<FrameGate.Frame> moved = moves(w, before[0]);
                    w.check(!moved.isEmpty(), "no frame came with a move");
                    FrameGate.Frame frame = moved.get(moved.size() - 1);
                    w.check(w.player.position().distanceTo(was[0]) > 1000, "the player did not move far");
                    w.check(frame.movedTo().sub(new Vec(w.player.getX(), w.player.getY(), w.player.getZ()))
                            .length() < 1, "the frame says the player is at " + frame.movedTo());
                    verifyFrame(w, "merge", first, made[0]);
                    w.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "rend05_split", timeoutTicks = 800)
    public static void aSplitSendsTheNewFrameWithTheMove(GameTestHelper helper) {
        World w = new World(helper);
        CraftEntity first = w.craft(0);
        CraftEntity second = w.craft(2);
        CraftEntity third = w.craft(4);
        w.manager().procedure("distant");
        w.manager().auto(false);
        w.manager().orbit(first, w.at(0, 0, 0));
        // 150 m apart: one region, and the player beside the second is out of the first's reach, so goes with it.
        w.manager().orbit(second, w.at(0, 150, 0));
        // The side with more craft keeps the region, so it is the second that moves, whatever their IDs.
        w.manager().orbit(third, w.at(0, 20, 0));
        int[] before = new int[1];
        helper.startSequence()
                .thenExecuteAfter(3, () -> w.floatBeside(second, 6))
                .thenExecuteFor(20, w::answer)
                .thenExecute(() -> {
                    before[0] = w.frames.size();
                    second.placeInOrbit(w.at(0, 600, 0));
                    // The player goes with it, as one flying along beside it would have.
                    Vec3 there = w.manager().mapped(second.craftId(), w.table().now()).orElseThrow();
                    w.player.teleportTo(w.space, there.x + 6, there.y + 1, there.z, 0, 0);
                    w.player.hasChangedDimension();
                })
                .thenExecuteFor(10, w::answer)
                .thenExecute(() -> {
                    w.check(!w.manager().regionOf(first.craftId()).map(Region::id)
                            .equals(w.manager().regionOf(second.craftId()).map(Region::id)), "did not split");
                    w.check(!moves(w, before[0]).isEmpty(), "no frame came with a move: "
                            + w.frames.subList(before[0], w.frames.size()));
                    verifyFrame(w, "split", first, second);
                    w.close();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "rend05_recentre", timeoutTicks = 800)
    public static void aRecentringSendsTheNewFrameWithTheMove(GameTestHelper helper) {
        World w = new World(helper);
        CraftEntity own = w.craft(0);
        w.manager().orbit(own, w.at(0, 0, 0));
        int[] before = new int[1];
        helper.startSequence()
                .thenExecuteAfter(3, () -> w.floatBeside(own, 6))
                .thenExecuteFor(20, w::answer)
                .thenExecute(() -> {
                    before[0] = w.frames.size();
                    // 90 m from the anchor, beyond the 64 m that recentring allows.
                    own.placeInOrbit(w.at(0, 90, 0));
                })
                .thenExecuteFor(70, w::answer)
                .thenExecute(() -> {
                    w.check(!moves(w, before[0]).isEmpty(), "no recentring was announced: "
                            + w.frames.subList(before[0], w.frames.size()));
                    verifyFrame(w, "recentring", own);
                    w.close();
                })
                .thenSucceed();
    }
}
