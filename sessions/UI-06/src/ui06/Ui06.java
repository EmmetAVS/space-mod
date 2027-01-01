package ui06;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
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
import spacemod.universe.Universe;
import spacetest.CraftSetup;
import spacetest.Space;

/** The five checks in the game that UI-06's spec asks of the requester. PlayerA pilots; PlayerB is near. */
public final class Ui06 extends Session {
    private static final String A = "PlayerA";
    private static final String B = "PlayerB";
    private static final double RADIUS = 6_771_008.8;
    private static final double SPEED = 7672.6;
    /** The craft put about besides PlayerB's: nine contacts in all, from metres to another body. */
    private static final String[] ABOUT = {
        state(15, -30, 8), state(-10, 60, -25), state(0, 300, 40), state(40, -100, 920), state(0, -5200, 0),
        state(3000, 41_000, 0), "earth circular 20000", "moon state 1837400 0 0 0 1633 0"};

    @Override
    public List<Step> steps() {
        return List.of(computer(), turned(), flight(), sizes(), hiding());
    }

    /** Beside PlayerA's craft and moving with it, which is along Z. */
    private static String state(double up, double ahead, double side) {
        return String.format(Locale.ROOT, "earth state %s %s %s 0 0 %s", RADIUS + up, ahead, side, SPEED);
    }

    /** PlayerB's craft 40 m ahead and closing, and more craft about. */
    private static Setup crowd(double closing) {
        Setup pair = CraftSetup.pair(0, 40, closing);
        boolean[] made = new boolean[1];
        return (s, t) -> {
            if (!pair.ready(s, t)) {
                return false;
            }
            if (!made[0]) {
                made[0] = true;
                s.freeze(true);
                Vec3 at = CraftSetup.craft(s, A).position();
                for (int i = 0; i < ABOUT.length; i++) {
                    String said = s.command(String.format(Locale.ROOT,
                            "execute in %s run spacemod craft spawn %s %s %s 0", Space.ID,
                            at.x + (i % 2 == 0 ? 12 : -12), at.y + 12 + 7 * (i / 2), at.z));
                    String id = said.substring(said.lastIndexOf(' ') + 1);
                    s.keep("about." + i, id);
                    s.command("spacemod craft orbit " + id + " " + ABOUT[i]);
                }
            }
            return true;
        };
    }

    // Check 1.
    private static Step computer() {
        return Step.sequence("The computer",
                "The screen looks like the mockups. PlayerB's craft is 40 m ahead and closing at 2 m/s, with more "
                        + "craft from metres away to the Moon.",
                Act.say("PlayerA: press ]. Mark several contacts, then unmark each of them."),
                Act.pause(30),
                Act.say("Mark eight, then try a ninth: nothing changes, and the screen says all are in use."),
                Act.until("PlayerA tracks eight", 60, s -> tracked(s) == 8)
                        .person(s -> markEight(s)).otherwise(s -> markEight(s)),
                Act.run(s -> {
                    s.check("a ninth is refused", !ask(s, ComputerRequest.Action.MARK, untracked(s)),
                            "" + Targets.tracked(s.player(A)));
                    values(s);
                    spread(s);
                }),
                Act.say("Make another contact the primary. Try the range buttons and the wheel over the radar, and "
                        + "read the details. Close the screen when done."),
                Act.until("the primary changed", 60, s -> !isPrimary(s, craftId(s, B)))
                        .person(s -> ask(s, ComputerRequest.Action.PRIMARY, about(s, 0)))
                        .otherwise(s -> ask(s, ComputerRequest.Action.PRIMARY, about(s, 0))),
                Act.pause(30),
                Act.run(s -> {
                    s.picture("computer");
                    drawn(s, "the computer");
                }))
                .setup(crowd(-2));
    }

    // Check 2.
    private static Step turned() {
        return Step.sequence("The radar turns with the craft",
                "Turned a quarter, what the radar showed ahead is to one side. Roll and pitch turn it too.",
                Act.say("PlayerA: note where contacts are on the radar, close, turn the craft with the keypad "
                        + "(8, 2, 4, 6, 7, 9), and press ] again."),
                Act.pause(60),
                Act.run(s -> drawn(s, "the radar turning with the craft")))
                .setup(crowd(0));
    }

    // Check 3.
    private static Step flight() {
        return Step.sequence("In flight",
                "Every marker can be told apart; labels are readable against stars and Earth and neither jump nor "
                        + "pile up; edge pointers lead to their contacts; the panel at the top right agrees.",
                Act.run(s -> {
                    clear(s);
                    markEight(s);
                    values(s);
                    s.freeze(false);
                }),
                Act.say("PlayerA: close any screen and look about, slowly and fast. Look at a marker to see its name."),
                Act.pause(60),
                Act.run(s -> {
                    values(s);
                    s.picture("in flight");
                    drawn(s, "the markers, labels, pointers and tracking panel");
                }))
                .setup(crowd(-0.5));
    }

    // Check 4.
    private static Step sizes() {
        return Step.sequence("Panel sizes",
                "[ steps through compact, minimised and full. Compact and minimised cover nothing that matters.",
                Act.run(s -> {
                    clear(s);
                    markEight(s);
                }),
                Act.say("PlayerA: press [ a few times. Start the engine (I) in the minimised size to see its line."),
                Act.pause(40),
                Act.run(s -> drawn(s, "the three sizes")))
                .setup(crowd(0));
    }

    // Check 5.
    private static Step hiding() {
        UUID[] floating = new UUID[1];
        int[] before = new int[1];
        List<String> told = new java.util.concurrent.CopyOnWriteArrayList<>();
        return Step.sequence("Hidden, and a contact leaves",
                "F1, F3, chat and the computer hide the markers. PlayerB leaving removes only PlayerB: one LOST line "
                        + "on the tracking panel, gone after a few seconds, and nothing in chat about it.",
                Act.run(s -> {
                    clear(s);
                    s.command("spacemod craft unseat " + B);
                    floating[0] = s.player(B).getUUID();
                }),
                Act.pause(3),
                Act.run(s -> {
                    ask(s, ComputerRequest.Action.MARK, floating[0]);
                    ask(s, ComputerRequest.Action.MARK, about(s, 0));
                    ask(s, ComputerRequest.Action.MARK, about(s, 3));
                    before[0] = tracked(s);
                    s.check("PlayerB and two craft are tracked", before[0] == 3, "" + Targets.tracked(s.player(A)));
                }),
                Act.say("PlayerA: press F1, again; F3, again; open the chat; press ]. The markers go and come."),
                Act.pause(30),
                Act.say("PlayerB leaves now. PlayerA: close any screen, watch the markers, the panel and the chat."),
                Act.run(s -> {
                    Targets.onLost = (pilot, lost) -> told.add(lost.name());
                    s.leave(B, 200);
                }),
                Act.pause(2),
                Act.run(s -> {
                    s.check("only PlayerB is gone", tracked(s) == before[0] - 1
                            && Targets.tracked(s.player(A)).values().stream().noneMatch(t -> t.player()),
                            "" + Targets.tracked(s.player(A)));
                    s.check("PlayerA is told once, of PlayerB", told.equals(List.of(B)), "" + told);
                    s.picture("lost");
                    drawn(s, "the LOST line and what is hidden");
                }),
                Act.until("PlayerB is back", 60, s -> s.server().getPlayerList().getPlayerByName(B) != null),
                Act.pause(3),
                Act.run(s -> s.check("PlayerB is not tracked again", tracked(s) == before[0] - 1,
                        "" + Targets.tracked(s.player(A)))))
                .setup(crowd(0));
    }

    private static UUID full(Stage s, String brief) {
        return Universe.of(s.server()).crafts().stream().map(craft -> craft.id())
                .filter(id -> id.toString().startsWith(brief)).findFirst().orElseThrow();
    }

    private static UUID craftId(Stage s, String player) {
        return full(s, CraftSetup.id(s, player));
    }

    private static UUID about(Stage s, int i) {
        return full(s, s.kept("about." + i));
    }

    /** What the player's computer would send; a window's own click does the same. */
    private static boolean ask(Stage s, ComputerRequest.Action action, UUID target) {
        ServerPlayer pilot = s.player(A);
        return pilot.getVehicle() instanceof CraftEntity craft
                && new ComputerRequest(craft.getId(), action, Optional.ofNullable(target)).handle(pilot);
    }

    /** One of the nine contacts that is not among the eight. */
    private static UUID untracked(Stage s) {
        List<UUID> all = new java.util.ArrayList<>(List.of(craftId(s, B)));
        for (int i = 0; i < ABOUT.length; i++) {
            all.add(about(s, i));
        }
        all.removeIf(id -> Targets.tracked(s.player(A)).values().stream().anyMatch(t -> t.id().equals(id)));
        return all.getFirst();
    }

    private static void clear(Stage s) {
        ask(s, ComputerRequest.Action.CLEAR, null);
    }

    private static void markEight(Stage s) {
        ask(s, ComputerRequest.Action.MARK, craftId(s, B));
        for (int i = 0; i < ABOUT.length && tracked(s) < 8; i++) {
            ask(s, ComputerRequest.Action.MARK, about(s, i));
        }
    }

    private static int tracked(Stage s) {
        return Targets.tracked(s.player(A)).size();
    }

    private static boolean isPrimary(Stage s, UUID id) {
        return Targets.primary(s.player(A)).filter(target -> target.id().equals(id)).isPresent();
    }

    /** What the pilot's client is sent has a value for each that is tracked. */
    private static void values(Stage s) {
        TargetUpdate update = Targets.update(s.server(), RegionManager.of(s.server()), s.player(A));
        StringBuilder text = new StringBuilder();
        for (TargetUpdate.Tracked tracked : update.tracked()) {
            TargetReadout readout = TargetReadout.of(tracked.content().separation(),
                    tracked.content().relativeVelocity());
            text.append(String.format(Locale.ROOT, "%d: %.0f m, %.1f m/s; ", tracked.channel() + 1,
                    readout.distance(), readout.closingSpeed()));
        }
        s.check("every tracked contact has values", update.tracked().size() == tracked(s) && tracked(s) > 0,
                text.toString());
    }

    /** The contacts are where the step means them to be: some near, some kilometres off, one very far. */
    private static void spread(Stage s) {
        List<Double> metres = Targets.list(s.server(), RegionManager.of(s.server()), s.player(A)).stream()
                .map(content -> content.separation().norm()).sorted().toList();
        s.check("nine contacts from metres to another body", metres.size() == 9
                && metres.stream().filter(m -> m < 1000).count() >= 4
                && metres.stream().filter(m -> m > 1000 && m < 100_000).count() >= 2
                && metres.getLast() > 1e7, "" + metres);
    }

    private static void drawn(Stage s, String what) {
        if (s.headless()) {
            s.notDone(what, "no window");
        }
    }
}
