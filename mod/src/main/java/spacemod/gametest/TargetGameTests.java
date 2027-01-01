package spacemod.gametest;

import static spacemod.gametest.TestSupport.check;
import static spacemod.gametest.TestSupport.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import spacemod.SpaceMod;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFrames;
import spacemod.frames.BodyTree;
import spacemod.frames.NativeAxes;
import spacemod.gametest.CraftGameTests.Scene;
import spacemod.instruments.TargetReadout;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.region.RegionManager;
import spacemod.target.ComputerRequest;
import spacemod.target.ContactLost;
import spacemod.target.TargetUpdate;
import spacemod.target.Targets;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;

/** Game tests for UI-05 and UI-06; requirement numbers refer to UI-06's task spec unless said. */
@GameTestHolder(SpaceMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TargetGameTests {
    private static final double EARTH_MU = 3.98600435507e14;
    private static final double EARTH_RADIUS = 6_371_008.8;

    // R1, R3: who sees what, and the values for craft near, far and about another body.
    @GameTest(template = "empty", batch = "target_craft", timeoutTicks = 20000)
    public static void theComputerListsCraftWithTheirTrueSeparations(GameTestHelper helper) {
        Scene s = new Scene(helper, 801);
        Ships ships = new Ships(s);
        s.start()
                .thenExecute(s.step(() -> {
                    for (int dz : new int[] {0, 20, 40, 60, 80}) {
                        s.ok(s.operator(), "spawn " + s.coords(0, 0, dz));
                    }
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    CraftEntity own = s.craftAt(0);
                    CraftEntity near = s.craftAt(20);
                    CraftEntity far = s.craftAt(40);
                    CraftEntity moon = s.craftAt(60);
                    CraftEntity parked = s.craftAt(80);
                    ServerPlayer pilot = s.player;
                    ServerPlayer passenger = s.another();
                    ServerPlayer other = s.another();
                    ships.seat(pilot, own.craftId(), 0);
                    ships.seat(passenger, own.craftId(), 1);
                    ships.seat(other, far.craftId(), 0);
                    check(helper, !ships.ask(pilot, own, ComputerRequest.Action.OPEN, null),
                            "opened on a craft that is not orbiting");

                    ships.orbit(own.craftId(), Vector3.ZERO, Vector3.ZERO);
                    // Astronomical (X, Y, Z) is native (X, Z, -Y): 15 up in x and 40 along +z, coming at 2 m/s.
                    ships.orbit(near.craftId(), new Vector3(15, -40, 0), new Vector3(0, 2, 0));
                    ships.orbit(far.craftId(), new Vector3(0, 0, 100_000), new Vector3(0, 0, -30));
                    s.ok(s.operator(), "orbit " + moon.craftId() + " moon state 1837400 0 0 0 1633 0");

                    List<TargetUpdate.Content> list = Targets.list(server(helper), ships.regions, pilot);
                    Set<UUID> expected = ships.universe.crafts().stream()
                            .filter(craft -> craft.orbit() != null && !craft.id().equals(own.craftId()))
                            .map(CraftRecord::id).collect(Collectors.toSet());
                    check(helper, expected.equals(list.stream().filter(c -> !c.player()).map(TargetUpdate.Content::id)
                            .collect(Collectors.toSet())), "the craft listed are " + list);
                    check(helper, list.stream().noneMatch(c -> c.id().equals(parked.craftId())), "a parked craft");

                    ships.matches(entry(helper, list, near.craftId()), new Vector3(15, 0, 40),
                            new Vector3(0, 0, -2));
                    ships.matches(entry(helper, list, far.craftId()), new Vector3(0, 100_000, 0),
                            new Vector3(0, -30, 0));
                    TargetReadout closing = readout(entry(helper, list, near.craftId()));
                    near(helper, closing.distance(), Math.sqrt(15 * 15 + 40 * 40), 0.1, "distance");
                    near(helper, closing.closingSpeed(), 80 / Math.sqrt(15 * 15 + 40 * 40), 0.01, "closing speed");
                    near(helper, readout(entry(helper, list, far.craftId())).closingSpeed(), 30, 0.01, "far closing");
                    ships.agrees(own.craftId(), entry(helper, list, moon.craftId()),
                            ships.state(moon.craftId()));
                    check(helper, entry(helper, list, near.craftId()).name()
                            .equals("Craft " + near.shortId()), "name");

                    check(helper, Targets.list(server(helper), ships.regions, passenger).isEmpty(),
                            "a passenger was listed contacts");
                    check(helper, !ships.ask(passenger, own, ComputerRequest.Action.OPEN, null)
                            && !ships.ask(passenger, own, ComputerRequest.Action.MARK, near.craftId()),
                            "a passenger chose");
                    check(helper, !ships.ask(pilot, far, ComputerRequest.Action.MARK, near.craftId()),
                            "chose from a craft that is not theirs");
                    check(helper, ships.ask(pilot, own, ComputerRequest.Action.OPEN, null), "open refused");
                    for (UUID wrong : List.of(own.craftId(), parked.craftId(), UUID.randomUUID(),
                            pilot.getUUID(), passenger.getUUID())) {
                        check(helper, !ships.ask(pilot, own, ComputerRequest.Action.MARK, wrong)
                                && !ships.ask(pilot, own, ComputerRequest.Action.PRIMARY, wrong),
                                "chose what is no contact: " + wrong);
                    }
                    check(helper, Targets.tracked(pilot).isEmpty(), "something is tracked");
                    check(helper, ships.ask(pilot, own, ComputerRequest.Action.MARK, near.craftId()), "refused");
                    check(helper, ships.ask(other, far, ComputerRequest.Action.MARK, own.craftId()), "refused");
                    check(helper, ships.content(pilot).orElseThrow().equals(entry(helper, list, near.craftId())),
                            "the panel and the list differ");
                    check(helper, ships.content(other).orElseThrow().id().equals(own.craftId()),
                            "each pilot has their own target");
                    // Several at once, each on its own channel with its own values.
                    for (CraftEntity also : List.of(far, moon)) {
                        check(helper, ships.ask(pilot, own, ComputerRequest.Action.MARK, also.craftId()), "refused");
                    }
                    TargetUpdate update = ships.update(pilot);
                    check(helper, update.primary() == 0 && update.tracked().size() == 3, "tracked " + update);
                    for (TargetUpdate.Tracked tracked : update.tracked()) {
                        check(helper, tracked.content().equals(entry(helper, list, tracked.content().id())),
                                "channel " + tracked.channel() + " differs from the list");
                    }
                }))
                .thenIdle(40)
                .thenExecute(s.step(() -> {
                    ServerPlayer pilot = s.player;
                    UUID own = ((CraftEntity) pilot.getVehicle()).craftId();
                    List<TargetUpdate.Tracked> tracked = ships.update(pilot).tracked();
                    check(helper, tracked.size() == 3, "tracked " + tracked);
                    tracked.forEach(t -> ships.agrees(own, t.content(), ships.state(t.content().id())));
                    for (TargetUpdate.Content contact : Targets.list(server(helper), ships.regions, pilot)) {
                        if (!contact.player()) {
                            ships.agrees(own, contact, ships.state(contact.id()));
                        }
                    }
                    check(helper, ships.ask(pilot, (CraftEntity) pilot.getVehicle(), ComputerRequest.Action.CLEAR,
                            null) && Targets.tracked(pilot).isEmpty() && ships.content(pilot).isEmpty(), "clear");
                    s.close();
                }))
                .thenSucceed();
    }

    // R1: ten craft for eight channels; unmarking, the primary passing on and one of several gone.
    @GameTest(template = "empty", batch = "target_channels", timeoutTicks = 20000)
    public static void eightContactsAreTrackedAndThePrimaryPassesOn(GameTestHelper helper) {
        Scene s = new Scene(helper, 804);
        Ships ships = new Ships(s);
        UUID[] craft = new UUID[10];
        s.start()
                .thenExecute(s.step(() -> {
                    for (int i = 0; i < craft.length; i++) {
                        s.ok(s.operator(), "spawn " + s.coords(15 * (i % 2), 0, 20 * (i / 2)));
                    }
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    // Two rows of them: a single one would reach out of the scene.
                    List<CraftEntity> spawned = s.craft();
                    check(helper, spawned.size() == craft.length, "spawned " + spawned.size());
                    for (int i = 0; i < craft.length; i++) {
                        craft[i] = spawned.get(i).craftId();
                    }
                    ships.seat(s.player, craft[0], 0);
                    ships.orbit(craft[0], Vector3.ZERO, Vector3.ZERO);
                    for (int i = 1; i < craft.length; i++) {
                        ships.orbit(craft[i], new Vector3(0, -60 * i, 0), Vector3.ZERO);
                    }
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    for (int i = 1; i <= 8; i++) {
                        ships.choose(craft[i]);
                    }
                    check(helper, !ships.act(ComputerRequest.Action.MARK, craft[9]), "a ninth was marked");
                    check(helper, !ships.act(ComputerRequest.Action.PRIMARY, craft[9]), "a ninth was made primary");
                    check(helper, ships.channels().equals(List.of(0, 1, 2, 3, 4, 5, 6, 7)), "" + ships.channels());
                    ships.isPrimary(craft[1]);
                    check(helper, ships.act(ComputerRequest.Action.PRIMARY, craft[5]), "primary refused");
                    ships.isPrimary(craft[5]);
                    ships.act(ComputerRequest.Action.UNMARK, craft[2]);
                    ships.isPrimary(craft[5]);
                    check(helper, ships.channels().equals(List.of(0, 2, 3, 4, 5, 6, 7)), "" + ships.channels());
                    ships.act(ComputerRequest.Action.UNMARK, craft[5]);
                    ships.isPrimary(craft[1]);
                    // The lowest free channel.
                    check(helper, ships.act(ComputerRequest.Action.PRIMARY, craft[9]), "primary refused");
                    check(helper, Targets.tracked(s.player).get(1).id().equals(craft[9]), "not on channel 2");
                    ships.isPrimary(craft[9]);
                    TargetUpdate update = ships.update(s.player);
                    check(helper, update.primary() == 1 && update.tracked().size() == 7, "" + update);
                    losses(s.player);
                    s.ok(s.operator(), "remove " + craft[9]);
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    // One gone: told of that one alone, with the channel it had, which is free again.
                    List<ContactLost> lost = LOST.remove(s.player.getUUID());
                    check(helper, List.of(new ContactLost(1, "Craft " + brief(craft[9]))).equals(lost),
                            "told " + lost);
                    check(helper, !chatted(s.player), "told in chat");
                    check(helper, ships.channels().equals(List.of(0, 2, 3, 5, 6, 7)), "" + ships.channels());
                    ships.isPrimary(craft[1]);
                    check(helper, ships.act(ComputerRequest.Action.CLEAR, null)
                            && Targets.tracked(s.player).isEmpty() && ships.update(s.player).primary() == -1, "clear");
                    s.close();
                }))
                .thenSucceed();
    }

    // R1, R3, R4: a floating player near and far; moving between regions is not being gone.
    @GameTest(template = "empty", batch = "target_floating", timeoutTicks = 20000)
    public static void aFloatingPlayerStaysTheTargetAcrossRegions(GameTestHelper helper) {
        Scene s = new Scene(helper, 802);
        Ships ships = new Ships(s);
        ServerPlayer[] floating = new ServerPlayer[1];
        UUID[] craft = new UUID[2];
        s.start()
                .thenExecute(s.step(() -> {
                    s.ok(s.operator(), "spawn " + s.coords(0, 0, 0));
                    s.ok(s.operator(), "spawn " + s.coords(0, 0, 40));
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    craft[0] = s.craftAt(0).craftId();
                    craft[1] = s.craftAt(40).craftId();
                    floating[0] = s.another();
                    TestClient.of(floating[0]);
                    ships.seat(s.player, craft[0], 0);
                    ships.seat(floating[0], craft[1], 0);
                    ships.orbit(craft[0], Vector3.ZERO, Vector3.ZERO);
                    ships.orbit(craft[1], new Vector3(0, -60, 0), Vector3.ZERO);
                }))
                .thenIdle(10)
                .thenExecute(s.step(() -> s.say("craft unseat " + floating[0].getScoreboardName())))
                .thenWaitUntil(() -> ships.floatsWith(floating[0], craft[1]))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    CraftEntity own = (CraftEntity) s.player.getVehicle();
                    check(helper, ships.ask(s.player, own, ComputerRequest.Action.MARK, floating[0].getUUID()),
                            "could not choose the floating player");
                    TargetUpdate.Content near = ships.content(s.player).orElseThrow();
                    check(helper, near.player() && near.name().equals(floating[0].getScoreboardName()), "name");
                    ships.agrees(craft[0], near, ships.regions.floatingState(floating[0]));
                    // A craft beside it: each keeps its own values.
                    check(helper, ships.ask(s.player, own, ComputerRequest.Action.MARK, craft[1]), "refused");
                    ships.update(s.player).tracked().forEach(t -> ships.agrees(craft[0], t.content(),
                            t.content().player() ? ships.regions.floatingState(floating[0]) : ships.state(craft[1])));
                    check(helper, ships.update(s.player).tracked().size() == 2, "not both");
                    check(helper, near.separation().norm() < 200, "not near: " + near.separation().norm());
                    ships.beside(craft[1], craft[0], new Vector3(0, 0, 100_000), Vector3.ZERO);
                }))
                .thenWaitUntil(() -> {
                    ships.floatsWith(floating[0], craft[1]);
                    check(helper, !Targets.tracked(s.player).isEmpty(), "lost on the way");
                    check(helper, ships.content(s.player).orElseThrow().separation().norm() > 99_000, "not there yet");
                })
                .thenIdle(20)
                .thenExecute(s.step(() -> {
                    TargetUpdate.Content far = ships.content(s.player).orElseThrow();
                    ships.agrees(craft[0], far, ships.regions.floatingState(floating[0]));
                    near(helper, far.separation().norm(), 100_000, 500, "distance");
                    ships.beside(craft[1], craft[0], new Vector3(0, -60, 0), Vector3.ZERO);
                }))
                .thenWaitUntil(() -> {
                    ships.floatsWith(floating[0], craft[1]);
                    check(helper, !Targets.tracked(s.player).isEmpty(), "lost on the way back");
                    check(helper, ships.content(s.player).orElseThrow().separation().norm() < 300, "not back yet");
                })
                .thenIdle(20)
                .thenExecute(s.step(() -> {
                    ships.agrees(craft[0], ships.content(s.player).orElseThrow(),
                            ships.regions.floatingState(floating[0]));
                    check(helper, losses(s.player).isEmpty() && !chatted(s.player), "told of a loss");
                    s.close();
                }))
                .thenSucceed();
    }

    // R1, R4: every way of being gone, and what keeps or silently drops a selection.
    @GameTest(template = "empty", batch = "target_gone", timeoutTicks = 20000)
    public static void aTargetThatIsGoneIsReportedOnceAndCleared(GameTestHelper helper) {
        Scene s = new Scene(helper, 803);
        Ships ships = new Ships(s);
        ServerPlayer[] floating = new ServerPlayer[2];
        UUID[] craft = new UUID[5];
        var sequence = s.start()
                .thenExecute(s.step(() -> {
                    for (int i = 0; i < craft.length; i++) {
                        s.ok(s.operator(), "spawn " + s.coords(0, 0, 20 * i));
                    }
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    for (int i = 0; i < craft.length; i++) {
                        craft[i] = s.craftAt(20 * i).craftId();
                    }
                    ships.seat(s.player, craft[0], 0);
                    ships.orbit(craft[0], Vector3.ZERO, Vector3.ZERO);
                    for (int i = 1; i < craft.length; i++) {
                        ships.orbit(craft[i], new Vector3(0, -60 * i, 0), Vector3.ZERO);
                    }
                    for (int i = 0; i < floating.length; i++) {
                        floating[i] = s.another();
                        ships.seat(floating[i], craft[1], i);
                    }
                }))
                .thenIdle(10)
                .thenExecute(s.step(() -> {
                    for (ServerPlayer player : floating) {
                        s.say("craft unseat " + player.getScoreboardName());
                    }
                }))
                .thenIdle(10);

        // Craft: removed, no longer orbiting, and the one the pilot sits in.
        sequence = sequence.thenExecute(s.step(() -> ships.only(craft[2])))
                .thenExecute(s.step(() -> s.ok(s.operator(), "remove " + craft[2])))
                .thenIdle(2)
                .thenExecute(s.step(() -> ships.lost("Craft " + brief(craft[2]))))
                .thenExecute(s.step(() -> ships.only(craft[3])))
                .thenExecute(s.step(() -> ships.regions.clearOrbit(ships.universe.craft(craft[3]).orElseThrow())))
                .thenIdle(2)
                .thenExecute(s.step(() -> ships.lost("Craft " + brief(craft[3]))))
                .thenExecute(s.step(() -> ships.only(craft[4])))
                .thenExecute(s.step(() -> ships.seat(s.player, craft[4], 1)))
                .thenWaitUntil(() -> ships.sits(s.player, craft[4]))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    ships.lost("Craft " + brief(craft[4]));
                    ships.seat(s.player, craft[0], 0);
                }))
                .thenWaitUntil(() -> ships.sits(s.player, craft[0]));

        // Standing up keeps the target and hides it; a loss is told all the same.
        sequence = sequence.thenExecute(s.step(() -> {
                    ships.only(craft[1]);
                    s.say("craft unseat " + s.player.getScoreboardName());
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    check(helper, !Targets.tracked(s.player).isEmpty() && ships.content(s.player).isEmpty(),
                            "standing up: " + Targets.tracked(s.player));
                    ships.seat(s.player, craft[0], 0);
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    check(helper, ships.content(s.player).orElseThrow().id().equals(craft[1]), "not shown again");
                    check(helper, losses(s.player).isEmpty() && !chatted(s.player), "told of a loss");
                    ships.only(floating[0].getUUID());
                    s.say("craft unseat " + s.player.getScoreboardName());
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> floating[0].setGameMode(GameType.SPECTATOR)))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    ships.lost(floating[0].getScoreboardName());
                    floating[0].setGameMode(GameType.CREATIVE);
                    ships.seat(s.player, craft[0], 0);
                }))
                .thenIdle(5);

        // A floating player: takes a seat, leaves the flight region, leaves space, leaves the server, dies.
        sequence = sequence.thenExecute(s.step(() -> ships.only(floating[0].getUUID())))
                .thenExecute(s.step(() -> ships.seat(floating[0], craft[1], 0)))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    ships.lost(floating[0].getScoreboardName());
                    s.say("craft unseat " + floating[0].getScoreboardName());
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> ships.only(floating[0].getUUID())))
                .thenExecute(s.step(() -> floating[0].teleportTo(s.level, floating[0].getX() + 100_000, 64,
                        floating[0].getZ(), 0, 0)))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    ships.lost(floating[0].getScoreboardName());
                    ships.beside(floating[0], craft[1]);
                }))
                .thenWaitUntil(() -> ships.floatsWith(floating[0], craft[1]))
                .thenExecute(s.step(() -> ships.only(floating[0].getUUID())))
                .thenExecute(s.step(() -> floating[0].teleportTo(server(helper).getLevel(Level.OVERWORLD),
                        s.x, 100, s.z, 0, 0)))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    ships.lost(floating[0].getScoreboardName());
                    ships.beside(floating[0], craft[1]);
                }))
                .thenWaitUntil(() -> ships.floatsWith(floating[0], craft[1]))
                .thenExecute(s.step(() -> ships.only(floating[0].getUUID())))
                .thenExecute(s.step(() -> floating[0].kill()))
                .thenIdle(2)
                .thenExecute(s.step(() -> ships.lost(floating[0].getScoreboardName())))
                .thenExecute(s.step(() -> ships.only(floating[1].getUUID())))
                .thenExecute(s.step(() -> s.leave(floating[1])))
                .thenIdle(2)
                .thenExecute(s.step(() -> ships.lost(floating[1].getScoreboardName())));

        // The pilot: leaving space or dying drops the target without a word.
        sequence.thenExecute(s.step(() -> ships.only(craft[1])))
                .thenExecute(s.step(() -> s.player.teleportTo(server(helper).getLevel(Level.OVERWORLD),
                        s.x, 100, s.z, 0, 0)))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    check(helper, Targets.tracked(s.player).isEmpty(), "kept outside space");
                    s.player.teleportTo(s.level, s.x, 64, s.z, 0, 0);
                    s.player.hasChangedDimension();
                }))
                .thenIdle(5)
                .thenExecute(s.step(() -> ships.seat(s.player, craft[0], 0)))
                .thenIdle(5)
                .thenExecute(s.step(() -> {
                    ships.only(craft[1]);
                    s.player.kill();
                    check(helper, !s.player.isAlive(), "the pilot did not die");
                }))
                .thenIdle(2)
                .thenExecute(s.step(() -> {
                    check(helper, Targets.tracked(s.player).isEmpty(), "kept by the dead");
                    check(helper, losses(s.player).isEmpty() && !chatted(s.player), "told of a loss");
                    s.close();
                }))
                .thenSucceed();
    }

    /** A scene's craft on orbits, and what its players do at the computer. */
    private static final class Ships {
        final Scene s;
        final Universe universe;
        final RegionManager regions;

        Ships(Scene s) {
            this.s = s;
            this.universe = Universe.of(server(s.helper));
            this.regions = RegionManager.of(server(s.helper));
        }

        /** Beside the scene's circular orbit by these, in astronomical axes. */
        void orbit(UUID craft, Vector3 offset, Vector3 velocity) {
            double r = EARTH_RADIUS + s.altitude * 1000.0;
            s.ok(s.operator(), "orbit " + craft + " earth state " + (r + offset.x()) + " " + offset.y() + " "
                    + offset.z() + " " + velocity.x() + " " + (Math.sqrt(EARTH_MU / r) + velocity.y()) + " "
                    + velocity.z());
        }

        /** Puts a craft beside another as it is now, moving with it but for {@code velocity}. */
        void beside(UUID craft, UUID other, Vector3 offset, Vector3 velocity) {
            StateVector at = state(other).state();
            Vector3 p = at.position().plus(offset);
            Vector3 v = at.velocity().plus(velocity);
            s.ok(s.operator(), "orbit " + craft + " earth state " + p.x() + " " + p.y() + " " + p.z() + " " + v.x()
                    + " " + v.y() + " " + v.z());
        }

        void seat(ServerPlayer player, UUID craft, int seat) {
            s.say("craft seat " + player.getScoreboardName() + " " + craft + " " + seat);
        }

        /** A craft that is not in the world takes a while to be sat in. */
        void sits(ServerPlayer player, UUID craft) {
            TestClient.runChunkTasks(s.level, 10, () -> false);
            check(s.helper, player.getVehicle() instanceof CraftEntity in && in.craftId().equals(craft), "not seated");
        }

        AstroState state(UUID craft) {
            CoastingOrbit orbit = universe.craft(craft).orElseThrow().orbit();
            return ((CoastingOrbit.At) orbit.stateAt(universe.micros())).state();
        }

        boolean ask(ServerPlayer player, CraftEntity craft, ComputerRequest.Action action, UUID target) {
            return new ComputerRequest(craft.getId(), action, Optional.ofNullable(target)).handle(player);
        }

        TargetUpdate update(ServerPlayer pilot) {
            return Targets.update(server(s.helper), regions, pilot);
        }

        /** Of the primary. */
        Optional<TargetUpdate.Content> content(ServerPlayer pilot) {
            TargetUpdate update = update(pilot);
            return update.tracked().stream().filter(t -> t.channel() == update.primary())
                    .map(TargetUpdate.Tracked::content).findFirst();
        }

        /** What the first player asks from the craft they sit in. */
        boolean act(ComputerRequest.Action action, UUID target) {
            return s.player.getVehicle() instanceof CraftEntity craft && ask(s.player, craft, action, target);
        }

        List<Integer> channels() {
            return List.copyOf(Targets.tracked(s.player).keySet());
        }

        void isPrimary(UUID id) {
            check(s.helper, Targets.primary(s.player).map(Targets.Target::id).equals(Optional.of(id)),
                    "the primary is " + Targets.primary(s.player) + ", not " + id);
        }

        void choose(UUID target) {
            check(s.helper, act(ComputerRequest.Action.MARK, target),
                    "after loss " + losses + ": could not mark " + target + ", seated " + s.player.getVehicle());
        }

        /** As the one thing tracked. */
        void only(UUID target) {
            act(ComputerRequest.Action.CLEAR, null);
            choose(target);
        }

        /** The first player's target was lost since the last look: told once, and cleared. */
        private int losses;

        void lost(String name) {
            losses++;
            check(s.helper, Targets.tracked(s.player).isEmpty() && content(s.player).isEmpty(),
                    "loss " + losses + ": " + name + " is still tracked, seated " + s.player.getVehicle() + " tracked " + Targets.tracked(s.player));
            List<String> told = losses(s.player);
            check(s.helper, told.equals(List.of(name)), "about " + name + " the pilot was told " + told);
            check(s.helper, !chatted(s.player), "told in chat of " + name);
        }

        /** Puts a player back into the space dimension where a craft is. */
        void beside(ServerPlayer player, UUID craft) {
            var at = regions.position(universe.craft(craft).orElseThrow());
            player.teleportTo(s.level, at.x() + 12, at.y(), at.z(), 0, 0);
            // As a client's answer would; until then nothing can hurt the player.
            player.hasChangedDimension();
        }

        void floatsWith(ServerPlayer player, UUID craft) {
            TestClient.runChunkTasks(s.level, 10, () -> false);
            var record = universe.craft(craft).orElse(null);
            check(s.helper, record != null && regions.floatingState(player) != null && regions.regionOf(player) != null
                    && regions.regionOf(player) == regions.regionOf(record), "not floating with the craft");
        }

        /** Against values written down, in Minecraft's axes. */
        void matches(TargetUpdate.Content content, Vector3 separation, Vector3 velocity) {
            near(s.helper, content.separation().minus(separation).norm(), 0, 0.1, "separation " + content);
            near(s.helper, content.relativeVelocity().minus(velocity).norm(), 0, 0.01, "velocity " + content);
        }

        /** Against the two authoritative states (R3). */
        void agrees(UUID own, TargetUpdate.Content content, AstroState target) {
            AstroState mine = state(own);
            AstroState there = target.body().equals(mine.body()) ? target
                    : BodyFrames.convert(BodyTree.of(Bodies.CATALOG), target, mine.body());
            StateVector a = mine.state();
            StateVector b = there.state();
            Vector3 apart = NativeAxes.toNative(b.position().minus(a.position()));
            Vector3 moving = NativeAxes.toNative(b.velocity().minus(a.velocity()));
            check(s.helper, content.t() == universe.micros(), "of another time");
            TargetReadout shown = readout(content);
            TargetReadout truth = TargetReadout.of(apart, moving);
            near(s.helper, shown.distance(), truth.distance(), 0.1, "distance to " + content.name());
            near(s.helper, shown.closingSpeed(), truth.closingSpeed(), 0.01, "closing " + content.name());
            double cosine = content.separation().dot(apart) / shown.distance() / truth.distance();
            near(s.helper, Math.toDegrees(Math.acos(Math.min(1, cosine))), 0, 0.01, "direction " + content.name());
        }
    }

    /** What each pilot has been told is gone. */
    private static final Map<UUID, List<ContactLost>> LOST = new ConcurrentHashMap<>();

    static {
        Targets.onLost = (pilot, lost) -> LOST.computeIfAbsent(pilot, id -> new ArrayList<>()).add(lost);
    }

    /** The names the player's client has been told are gone since the last call. */
    private static List<String> losses(ServerPlayer player) {
        List<ContactLost> lost = LOST.remove(player.getUUID());
        return lost == null ? List.of() : lost.stream().map(ContactLost::name).toList();
    }

    /** Whether any chat about a target or a loss has reached the player. */
    private static boolean chatted(ServerPlayer player) {
        var channel = TestSupport.CHANNELS.get(player.getUUID());
        channel.runPendingTasks();
        boolean any = false;
        for (Object message; (message = channel.readOutbound()) != null;) {
            any |= message instanceof ClientboundSystemChatPacket chat
                    && (chat.content().getString().startsWith("Target")
                            || chat.content().getString().contains("no longer available"));
        }
        return any;
    }

    private static TargetUpdate.Content entry(GameTestHelper helper, List<TargetUpdate.Content> list, UUID id) {
        Optional<TargetUpdate.Content> found = list.stream().filter(c -> c.id().equals(id)).findFirst();
        check(helper, found.isPresent(), "not listed: " + id);
        return found.orElseThrow();
    }

    private static TargetReadout readout(TargetUpdate.Content content) {
        return TargetReadout.of(content.separation(), content.relativeVelocity());
    }

    private static String brief(UUID id) {
        return id.toString().substring(0, 8);
    }

    private static void near(GameTestHelper helper, double actual, double expected, double tolerance, String label) {
        check(helper, Math.abs(actual - expected) <= tolerance, label + ": " + actual + ", expected " + expected);
    }
}
