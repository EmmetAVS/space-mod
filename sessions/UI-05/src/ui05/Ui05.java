package ui05;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import session.Act;
import session.Session;
import session.Setup;
import session.Stage;
import session.Step;
import spacemod.craft.CraftEntity;
import spacemod.instruments.TargetReadout;
import spacemod.region.RegionManager;
import spacemod.target.ComputerRequest;
import spacemod.target.TargetUpdate;
import spacemod.target.Targets;
import spacetest.CraftSetup;
import spacetest.Space;

/** The five checks that UI-05's spec asks of the requester. PlayerA pilots; PlayerB is the target. */
public final class Ui05 extends Session {
    private static final String A = "PlayerA";
    private static final String B = "PlayerB";

    @Override
    public List<Step> steps() {
        return List.of(near(), far(), floating(), leaves(), hiding());
    }

    // Check 1.
    private static Step near() {
        double[] first = new double[1];
        return Step.sequence("A near target",
                "PlayerB's craft is 40 m ahead and closing at 2 m/s. The marker must sit on it and the distance "
                        + "fall. The top-left panel is as before.",
                Act.run(s -> s.freeze(true)),
                Act.say("PlayerA: press ], click PlayerB's craft, close the screen."),
                Act.until("PlayerA has PlayerB's craft as target", 90, s -> isTarget(s, A, craftId(s, B)))
                        .person(s -> choose(s, A, craftId(s, B)))
                        .otherwise(s -> choose(s, A, craftId(s, B))),
                Act.run(s -> {
                    TargetReadout now = readout(s, A);
                    first[0] = now.distance();
                    s.check("40 m ahead", Math.abs(now.distance() - 40) < 0.5, text(now));
                    s.check("closing at 2 m/s", Math.abs(now.closingSpeed() - 2) < 0.05, text(now));
                    s.freeze(false);
                    s.picture("near");
                }),
                Act.pause(10),
                Act.run(s -> {
                    TargetReadout now = readout(s, A);
                    s.check("the distance fell", now.distance() < first[0] - 15, text(now));
                    drawn(s, "the marker on the target");
                }))
                .setup(CraftSetup.pair(0, 40, -2));
    }

    // Check 2.
    private static Step far() {
        return Step.sequence("Far beyond what is drawn",
                "PlayerB's craft goes 5 km away, then to a distant orbit. The panel keeps giving distance and closing "
                        + "speed, and the marker, or the pointer at the screen's edge, leads the view to it.",
                Act.say("PlayerA: press ] and choose PlayerB's craft. PlayerB: the same, PlayerA's."),
                Act.until("PlayerA has PlayerB's craft as target", 40, s -> isTarget(s, A, craftId(s, B)))
                        .person(s -> choose(s, A, craftId(s, B)))
                        .otherwise(s -> choose(s, A, craftId(s, B))),
                Act.run(s -> beside(s, craftId(s, B), craftId(s, A), 5000)),
                Act.pause(2),
                Act.until("PlayerB has PlayerA's craft as target", 40, s -> isTarget(s, B, craftId(s, A)))
                        .person(s -> choose(s, B, craftId(s, A)))
                        .otherGoOn(),
                Act.say("Look around until the marker is in view."),
                Act.pause(15),
                Act.run(s -> {
                    TargetReadout now = readout(s, A);
                    s.check("5 km away", Math.abs(now.distance() - 5000) < 100, text(now));
                    content(s, B).ifPresentOrElse(back -> s.check("PlayerB sees PlayerA the other way",
                            back.separation().plus(content(s, A).orElseThrow().separation()).norm() < 1,
                            back.separation() + ""), () -> s.notDone("PlayerB's side", "PlayerB chose nothing"));
                    s.picture("5 km");
                    s.command("spacemod craft orbit " + craftId(s, B) + " earth circular 20000");
                }),
                Act.say("PlayerB's craft is now on a distant orbit. Follow the marker."),
                Act.pause(20),
                Act.run(s -> {
                    TargetReadout now = readout(s, A);
                    s.check("beyond 1000 km", now.distance() > 1_000_000, text(now));
                    s.picture("distant");
                    drawn(s, "the edge pointer and the far marker");
                }))
                .setup(CraftSetup.pair(0, 40, 0));
    }

    // Check 3.
    private static Step floating() {
        return Step.sequence("A floating player",
                "PlayerB gets up 300 m away. PlayerB is in PlayerA's list by name. Later PlayerA's craft goes far "
                        + "away and the display still leads back.",
                Act.run(s -> beside(s, craftId(s, B), craftId(s, A), 300)),
                Act.pause(3),
                Act.say("PlayerB: sneak to get up."),
                Act.until("PlayerB floats", 30, s -> !(s.player(B).getVehicle() instanceof CraftEntity))
                        .person(s -> s.command("spacemod craft unseat " + B))
                        .otherwise(s -> s.command("spacemod craft unseat " + B)),
                Act.pause(2),
                Act.say("PlayerA: press ], click PlayerB, close the screen."),
                Act.until("PlayerA has PlayerB as target", 60, s -> isTarget(s, A, s.player(B).getUUID()))
                        .person(s -> choose(s, A, s.player(B).getUUID()))
                        .otherwise(s -> choose(s, A, s.player(B).getUUID())),
                Act.pause(5),
                Act.run(s -> {
                    TargetReadout now = readout(s, A);
                    s.check("about 300 m", now.distance() > 200 && now.distance() < 400, text(now));
                    s.picture("floating near");
                    double[] at = Space.state(s, CraftSetup.id(s, A));
                    Space.orbit(s, CraftSetup.id(s, A), at[0] + 100_000, at[1], at[2], at[3], at[4], at[5]);
                }),
                Act.say("PlayerA's craft is now 100 km from PlayerB."),
                Act.pause(12),
                Act.run(s -> {
                    TargetReadout now = readout(s, A);
                    s.check("about 100 km", Math.abs(now.distance() - 100_000) < 3000, text(now));
                    s.picture("floating far");
                }))
                .setup(CraftSetup.pair(0, 40, 0));
    }

    // Check 4.
    private static Step leaves() {
        UUID[] left = new UUID[1];
        return Step.sequence("The target leaves",
                "PlayerB leaves the server and returns. PlayerA gets one chat message, and the panel and marker "
                        + "disappear and stay away.",
                Act.say("PlayerA: watch the chat and the panel."),
                Act.run(s -> {
                    s.command("spacemod craft unseat " + B);
                    left[0] = s.player(B).getUUID();
                }),
                Act.pause(2),
                Act.run(s -> choose(s, A, left[0])),
                Act.pause(5),
                Act.run(s -> s.leave(B, 200)),
                Act.pause(1),
                Act.run(s -> {
                    s.check("the target is cleared", Targets.selected(s.player(A)).isEmpty(),
                            "" + Targets.selected(s.player(A)));
                    s.picture("lost");
                    drawn(s, "the message and the display going");
                }),
                Act.until("PlayerB is back", 60, s -> s.server().getPlayerList().getPlayerByName(B) != null),
                Act.pause(5),
                Act.run(s -> s.check("the target is not restored", Targets.selected(s.player(A)).isEmpty(),
                        "" + Targets.selected(s.player(A)))))
                .setup(CraftSetup.pair(0, 40, 0));
    }

    // Check 5.
    private static Step hiding() {
        return Step.sequence("Hidden and shown",
                "F1 and F3 hide the display. Standing up hides it, sitting down again shows it.",
                Act.run(s -> choose(s, A, craftId(s, B))),
                Act.say("PlayerA: press F1, again; F3, again. The target panel and marker go and come with them."),
                Act.pause(20),
                Act.say("PlayerA: sneak to stand up."),
                Act.until("PlayerA stood up", 30, s -> !(s.player(A).getVehicle() instanceof CraftEntity))
                        .person(s -> s.command("spacemod craft unseat " + A))
                        .otherwise(s -> s.command("spacemod craft unseat " + A)),
                Act.pause(3),
                Act.run(s -> {
                    s.check("nothing is shown standing", content(s, A).isEmpty(), "" + content(s, A));
                    s.check("the target is kept", isTarget(s, A, craftId(s, B)), "");
                }),
                Act.say("PlayerA: sit in the pilot's seat again."),
                Act.until("PlayerA sits", 30, s -> Space.isIn(s, A, CraftSetup.id(s, A)))
                        .person(s -> sit(s)).otherwise(s -> sit(s)),
                Act.pause(5),
                Act.run(s -> {
                    s.check("the target is shown again", content(s, A).isPresent(), "");
                    drawn(s, "F1, F3 and the panels");
                }))
                .setup(CraftSetup.pair(0, 40, 0));
    }

    private static void sit(Stage s) {
        s.command("spacemod craft seat " + A + " " + CraftSetup.id(s, A) + " 0");
    }

    /** Puts a craft ahead of another, moving with it. */
    private static void beside(Stage s, UUID craft, UUID other, double ahead) {
        double[] at = Space.state(s, brief(other));
        Space.orbit(s, brief(craft), at[0], at[1] + ahead, at[2], at[3], at[4], at[5]);
    }

    private static UUID craftId(Stage s, String player) {
        String brief = CraftSetup.id(s, player);
        return spacemod.universe.Universe.of(s.server()).crafts().stream().map(craft -> craft.id())
                .filter(id -> brief(id).equals(brief)).findFirst().orElseThrow();
    }

    private static String brief(UUID id) {
        return id.toString().substring(0, 8);
    }

    /** What the player's computer would send; a window's own choice does the same. */
    private static void choose(Stage s, String player, UUID target) {
        ServerPlayer who = s.player(player);
        boolean accepted = who.getVehicle() instanceof CraftEntity craft
                && new ComputerRequest(craft.getId(), ComputerRequest.Action.SELECT, Optional.of(target)).handle(who);
        s.check(player + " could choose", accepted, "");
    }

    private static boolean isTarget(Stage s, String player, UUID target) {
        return Targets.selected(s.player(player)).filter(chosen -> chosen.id().equals(target)).isPresent();
    }

    private static Optional<TargetUpdate.Content> content(Stage s, String player) {
        return Targets.content(s.server(), RegionManager.of(s.server()), s.player(player));
    }

    private static TargetReadout readout(Stage s, String player) {
        TargetUpdate.Content content = content(s, player)
                .orElseThrow(() -> new IllegalStateException(player + " is sent no target"));
        return TargetReadout.of(content.separation(), content.relativeVelocity());
    }

    private static String text(TargetReadout readout) {
        return String.format(Locale.ROOT, "%.2f m, closing %.3f m/s", readout.distance(), readout.closingSpeed());
    }

    private static void drawn(Stage s, String what) {
        if (s.headless()) {
            s.notDone(what, "no window");
        }
    }
}
