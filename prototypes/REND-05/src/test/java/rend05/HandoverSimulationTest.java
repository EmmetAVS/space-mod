package rend05;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import rend05.view.Chooser;
import rend05.view.ClientTable;
import rend05.view.Coast;
import rend05.view.CraftHistory;
import rend05.view.CraftRecord;
import rend05.view.FrameGate;
import rend05.view.Placement;
import rend05.view.Scenarios;
import rend05.view.TrackTable;
import rend05.view.ViewFrame;
import region02.math.Lvlh;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.orbit.Vector3;
import spacemod.sky.DisplayClock;

/**
 * Hand-over in a simulation of the client, which feeds the prototype's own send rule, history, choice and
 * placement code (spec R5). The server ticks, the game's tracker sends entity messages (entering below
 * 144 m, leaving beyond 160 m, positions of the tick before), the table sends states, and the clock goes
 * last. Messages are delayed, kept in order, and split between frames; frames take 4 to 100 ms with
 * stalls; the viewer's region frame jumps as at merges, splits and recentrings; craft are destroyed and
 * made.
 */
class HandoverSimulationTest {
    private static final long TICK = 50_000;
    private static final UUID VIEWER = new UUID(7, 7);
    private static final UUID OWN = new UUID(1, 0);
    private static final int OTHERS = 8;

    /** Faults put into the client, to show that the checks can fail. */
    private enum Fault { NONE, IGNORES_END, DROPS_HISTORY_WHEN_ENTITY_APPEARS, FRAME_APPLIED_AT_ONCE, FRAME_SENT_AFTER_THE_JUMP }

    private static final class Result {
        long frames;
        long handOvers;
        long checked;
        long missing;
        long extra;
        long longestMissing;
        double worstStep;
        double worstError;
        double worstErrorElsewhere;
        final List<Double> steps = new ArrayList<>();

        String describe() {
            steps.sort(null);
            double median = steps.isEmpty() ? 0 : steps.get(steps.size() / 2);
            return String.format(Locale.ROOT,
                    "%d hand-overs in %d frames; %d craft-frames: %d missing (longest run %d), %d extra; "
                            + "step median %.4f m, worst %.4f m; worst position error %.4f m",
                    handOvers, frames, checked, missing, longestMissing, extra, median, worstStep, worstError);
        }
    }

    /** A craft as the server has it. */
    private static final class Craft {
        final UUID id;
        AstroState anchor;
        final long created;
        long destroyed = Long.MAX_VALUE;
        double speed;
        double bound;
        double direction;
        /** The offset from its true place of an entity that stands in another region. */
        Vec ghost = Vec.ZERO;
        boolean tracked;
        /** Every orbit it has had, by the time it took it: what the truth at an earlier time comes from. */
        final TreeMap<Long, AstroState> anchors = new TreeMap<>();

        Craft(UUID id, AstroState anchor, long created) {
            this.id = id;
            this.created = created;
            orbit(created, anchor);
        }

        void orbit(long t, AstroState newAnchor) {
            anchor = newAnchor;
            anchors.put(t, newAnchor);
        }

        AstroState at(long t) {
            Map.Entry<Long, AstroState> then = anchors.floorEntry(t);
            return Coast.at(then == null ? anchors.firstEntry().getValue() : then.getValue(), t).orElseThrow();
        }
    }

    /** The product's blending of an entity towards what it last received. */
    private static final class Blend {
        Vec previous;
        Vec current;
        Vec target;
        int steps;

        Blend(Vec first) {
            previous = first;
            current = first;
            target = first;
        }

        void receive(Vec at) {
            target = at;
            steps = 3;
        }

        void tick() {
            previous = current;
            if (steps > 0) {
                current = current.add(target.sub(current).scale(1.0 / steps--));
            }
        }

        void shift(Vec by) {
            previous = previous.add(by);
            current = current.add(by);
            target = target.add(by);
        }

        Vec pose(double partial) {
            return previous.add(current.sub(previous).scale(partial));
        }
    }

    private record Frame(Vec anchor, AstroState origin, Vec player) {}

    private sealed interface Message {}

    private record EntityAt(UUID id, Vec at, Vec first) implements Message {}

    private record EntityGone(UUID id) implements Message {}

    private record States(TrackTable.Update update) implements Message {}

    private record Clock(long t) implements Message {}

    /** The coordinated jump: the craft entities and the player move. */
    private record Shift(Vec by, Vec player) implements Message {}

    /** The frame that goes with a jump, in a message of its own, which another frame may read. */
    private record NewFrame(FrameGate.Frame frame) implements Message {}

    private record Arriving(double at, Message message) {}

    private static final class Run {
        final Random random;
        final Chooser.Policy policy;
        final boolean floating;
        final Fault fault;
        final Result result;

        // Server.
        final TrackTable table = new TrackTable();
        final Map<UUID, Craft> craft = new LinkedHashMap<>();
        /** The destroyed ones too: they are expected until the display reaches their end. */
        final Map<UUID, Craft> everyCraft = new LinkedHashMap<>();
        Frame frame;
        long made = 1;
        final double delay;
        final double jitter;
        final ArrayDeque<Arriving> wire = new ArrayDeque<>();
        double lastArrival;

        // Client.
        final ClientTable client = new ClientTable();
        final Map<UUID, Blend> entities = new HashMap<>();
        final DisplayClock clock = new DisplayClock();
        Long latest;
        final FrameGate gate = new FrameGate();
        /** Moved by the teleport that arrives with the shift, whatever happens to the frame. */
        Vec clientPlayer;
        int sequence;
        boolean heard;

        // Checking.
        private record Seen(Vec error, boolean entity) {}

        final Map<UUID, Seen> seen = new HashMap<>();
        final Map<UUID, Vec> beforeHandOver = new HashMap<>();
        final Map<UUID, Double> handOverAt = new HashMap<>();
        final Map<UUID, Long> missingRun = new HashMap<>();

        Run(long seed, Chooser.Policy policy, boolean floating, Fault fault, Result result) {
            this.random = new Random(seed);
            this.policy = policy;
            this.floating = floating;
            this.fault = fault;
            this.result = result;
            delay = new double[] {0, 0.05, 0.1, 0.2}[random.nextInt(4)];
            jitter = random.nextBoolean() ? 0 : 0.03;
            frame = new Frame(new Vec(100_000, 128, 0), Scenarios.reference(0), new Vec(100_004, 130, 3));
            clientPlayer = frame.player();
            gate.receive(new FrameGate.Frame(0, frame.anchor(), frame.origin(), frame.player(), Vec.ZERO));
            craft.put(OWN, new Craft(OWN, Scenarios.reference(0), 0));
            everyCraft.put(OWN, craft.get(OWN));
            for (int i = 0; i < OTHERS; i++) {
                add(0);
            }
        }

        private void add(long t) {
            UUID id = new UUID(2, made++);
            AstroState reference = Coast.at(Scenarios.reference(0), t).orElseThrow();
            double speed = Math.pow(10, 0.7 + random.nextDouble() * 2.3);
            if (random.nextInt(12) == 0) {
                speed = 15_000;
            }
            double bound = speed > 10_000 ? 2_000 : 190 + random.nextDouble() * 150;
            double direction = random.nextBoolean() ? 1 : -1;
            Vector3 offset = new Vector3(20 + random.nextDouble() * 100, -direction * bound * random.nextDouble(),
                    random.nextDouble() * 20);
            Craft c = new Craft(id, Lvlh.state(reference, offset, new Vector3(0, direction * speed, 0)), t);
            c.speed = speed;
            c.bound = bound;
            c.direction = direction;
            craft.put(id, c);
            everyCraft.put(id, c);
        }

        private Vec position(Frame in, AstroState state) {
            return Placement.nativePosition(new ViewFrame(in.anchor(), Coast.at(in.origin(), state.t()).orElseThrow()),
                    state);
        }

        private AstroState state(Craft c, long t) {
            return c.at(t);
        }

        /** One server tick at universe time t, its messages leaving at t. */
        void serverTick(long t) {
            List<Message> out = new ArrayList<>();
            // Before the level: the region's transfers.
            if (random.nextInt(60) == 0) {
                Vec by = random.nextInt(4) == 0
                        ? new Vec(100_000, 0, random.nextInt(3) * 100_000 - 100_000)
                        : new Vec(random.nextDouble() * 60 - 30, random.nextDouble() * 20 - 10,
                                random.nextDouble() * 60 - 30);
                frame = new Frame(frame.anchor().add(by), frame.origin(), frame.player().add(by));
                NewFrame next = new NewFrame(new FrameGate.Frame(++sequence, frame.anchor(), frame.origin(),
                        frame.player(), by));
                Shift jump = new Shift(by, frame.player());
                // The server sends the frame from inside the transfer, ahead of the jump.
                out.add(fault == Fault.FRAME_SENT_AFTER_THE_JUMP ? jump : next);
                out.add(fault == Fault.FRAME_SENT_AFTER_THE_JUMP ? next : jump);
                for (Craft c : craft.values()) {
                    if (c.id.equals(OWN) || random.nextInt(8) > 0) {
                        c.ghost = Vec.ZERO;
                    } else {
                        // Left in a region of its own, close by in Minecraft but not where it really is.
                        c.ghost = new Vec(random.nextDouble() * 200 - 100, 0, random.nextDouble() * 200 - 100);
                    }
                }
            }
            // Kicks and destruction.
            for (Craft c : List.copyOf(craft.values())) {
                if (c.id.equals(OWN)) {
                    continue;
                }
                AstroState reference = Coast.at(Scenarios.reference(0), t).orElseThrow();
                double along = Lvlh.of(reference, state(c, t)).offset().y();
                if (along * c.direction > c.bound) {
                    c.direction = -c.direction;
                    c.orbit(t, Scenarios.kicked(state(c, t), 0, new Vector3(0, c.direction * c.speed, 0)));
                }
                if (random.nextInt(1500) == 0) {
                    c.destroyed = t;
                    craft.remove(c.id);
                    table.remove(c.id, t, true);
                    if (c.tracked) {
                        out.add(new EntityGone(c.id));
                    }
                    add(t);
                }
            }
            // The entity tracker, which looks before the entities move.
            AstroState own = state(craft.get(OWN), t);
            for (Craft c : craft.values()) {
                long sentFrom = Math.max(c.created, t - TICK);
                Vec at = position(frame, state(c, sentFrom)).add(c.ghost);
                Vec viewer = floating ? frame.player() : position(frame, state(craft.get(OWN), sentFrom));
                double across = Math.hypot(at.x() - viewer.x(), at.z() - viewer.z());
                boolean wanted = c.id.equals(OWN) || (c.tracked ? across <= 160 : across < 144);
                // A chunk the client does not have yet: the game drops the entity for a tick.
                if (!c.id.equals(OWN) && random.nextInt(400) == 0) {
                    wanted = false;
                }
                if (wanted) {
                    Vec first = position(frame, state(c, Math.max(c.created, t - 2 * TICK))).add(c.ghost);
                    out.add(new EntityAt(c.id, at, c.tracked ? null : first));
                } else if (c.tracked) {
                    out.add(new EntityGone(c.id));
                }
                c.tracked = wanted;
            }
            // After the level: the table's messages, then the clock.
            for (Craft c : craft.values()) {
                table.observe(new CraftRecord(c.id, c.anchor, t, Quat.IDENTITY, Vec.ZERO, 0, false, Vec.ZERO));
            }
            AstroState viewer = floating
                    ? Coast.at(frame.origin(), t).orElseThrow()
                    : own;
            TrackTable.Update update = table.updateFor(VIEWER, viewer, t);
            if (!update.isEmpty()) {
                out.add(new States(update));
            }
            out.add(new Clock(t + TICK));
            send(t / 1e6, out);
        }

        private void send(double now, List<Message> out) {
            double arrival = now + delay + (random.nextDouble() * 2 - 1) * jitter;
            // Sometimes the tick's messages are read by two different frames.
            int split = random.nextInt(4) == 0 ? random.nextInt(out.size()) : out.size();
            // And often between the two messages of a jump, the case that matters most.
            for (int i = 1; i < out.size(); i++) {
                Message a = out.get(i - 1);
                Message b = out.get(i);
                if ((a instanceof NewFrame && b instanceof Shift || a instanceof Shift && b instanceof NewFrame)
                        && random.nextBoolean()) {
                    split = i;
                }
            }
            for (int i = 0; i < out.size(); i++) {
                double at = i < split ? arrival : arrival + 0.001 + random.nextDouble() * 0.03;
                lastArrival = Math.max(lastArrival, at);
                wire.add(new Arriving(lastArrival, out.get(i)));
            }
        }

        private void receive(Message message, double now) {
            if (message instanceof EntityAt m) {
                Blend blend = entities.get(m.id());
                if (blend == null) {
                    blend = new Blend(m.first() == null ? m.at() : m.first());
                    entities.put(m.id(), blend);
                    handedOver(m.id(), now);
                    if (fault == Fault.DROPS_HISTORY_WHEN_ENTITY_APPEARS) {
                        client.histories().remove(m.id());
                    }
                }
                blend.receive(m.at());
            } else if (message instanceof EntityGone m) {
                if (entities.remove(m.id()) != null) {
                    handedOver(m.id(), now);
                }
            } else if (message instanceof States m) {
                TrackTable.Update update = m.update();
                if (fault == Fault.IGNORES_END) {
                    update = new TrackTable.Update(update.records(), List.of());
                }
                client.apply(update);
                heard = true;
            } else if (message instanceof Clock m) {
                latest = m.t();
            } else if (message instanceof Shift m) {
                entities.values().forEach(e -> e.shift(m.by()));
                clientPlayer = m.player();
            } else if (message instanceof NewFrame m) {
                if (fault == Fault.FRAME_APPLIED_AT_ONCE) {
                    // No gate: claim not to have moved anything, so it is used as soon as it is read.
                    gate.receive(new FrameGate.Frame(m.frame().sequence(), m.frame().anchor(), m.frame().origin(),
                            m.frame().movedTo(), Vec.ZERO));
                } else {
                    gate.receive(m.frame());
                }
            }
        }

        private void handedOver(UUID id, double now) {
            if (id.equals(OWN)) {
                return;
            }
            result.handOvers++;
            Run.Seen last = seen.get(id);
            if (last != null) {
                beforeHandOver.put(id, last.error());
                handOverAt.put(id, now);
            }
        }

        private void draw(double now, double partial) {
            if (!heard || latest == null || !clock.isRunning()) {
                return;
            }
            long d = clock.at((float) partial);
            Blend ownEntity = entities.get(OWN);
            CraftHistory ownHistory = client.histories().get(OWN);
            if (ownEntity == null || ownHistory == null || ownHistory.at(d).isEmpty()) {
                return;
            }
            Vec viewerDrawn;
            ViewFrame reference;
            if (floating) {
                viewerDrawn = clientPlayer;
                FrameGate.Frame in = gate.at(clientPlayer);
                reference = new ViewFrame(in.anchor(), Coast.at(in.origin(), d).orElseThrow());
            } else {
                viewerDrawn = ownEntity.pose(partial);
                reference = new ViewFrame(viewerDrawn, ownHistory.at(d).orElseThrow().state());
            }
            Map<UUID, Integer> copies = new HashMap<>();
            Map<UUID, Chooser.Item> items = new HashMap<>();
            for (Chooser.Item item : Chooser.choose(policy, entities.keySet(), client.histories(), d)) {
                copies.merge(item.id(), 1, Integer::sum);
                items.put(item.id(), item);
            }
            // The truth, from the server's own states.
            AstroState viewerTruth = floating ? Coast.at(frame.origin(), d).orElseThrow()
                    : state(craft.get(OWN), d);
            Vec playerOffset = floating ? frame.player().sub(frame.anchor()) : Vec.ZERO;
            result.frames++;
            for (Craft c : everyCraft.values()) {
                // A change in the tick at time s shows once the display has passed s (see CraftHistory).
                if (c.id.equals(OWN) || (c.created > 0 && c.created >= d) || d > c.destroyed) {
                    continue;
                }
                result.checked++;
                int count = copies.getOrDefault(c.id, 0);
                if (count != 1) {
                    if (fault == Fault.NONE) {
                        System.out.println("copies " + count + " of " + c.id + " at d=" + d + " created " + c.created
                                + " destroyed " + c.destroyed + " entity " + entities.containsKey(c.id)
                                + " history " + client.histories().containsKey(c.id) + " latest " + latest);
                    }
                    result.missing += count == 0 ? 1 : 0;
                    result.extra += count > 1 ? count - 1 : 0;
                    long run = missingRun.merge(c.id, 1L, Long::sum);
                    result.longestMissing = Math.max(result.longestMissing, run);
                    seen.remove(c.id);
                    continue;
                }
                missingRun.remove(c.id);
                Chooser.Item item = items.get(c.id);
                boolean entity = item.source() == Chooser.Source.ENTITY;
                Vec drawn = (entity ? entities.get(c.id).pose(partial)
                        : Placement.nativePosition(reference, item.shown().state())).sub(viewerDrawn);
                Vec truth = Placement.nativePosition(new ViewFrame(Vec.ZERO, viewerTruth), state(c, d))
                        .sub(playerOffset);
                Vec error = drawn.sub(truth);
                // An entity of another region is wrong by where it stands; counted on its own.
                if (entity && !c.ghost.equals(Vec.ZERO)) {
                    result.worstErrorElsewhere = Math.max(result.worstErrorElsewhere, error.length());
                } else {
                    result.worstError = Math.max(result.worstError, error.length());
                }
                Double since = handOverAt.get(c.id);
                if (since != null && now - since <= 0.5) {
                    double step = error.sub(beforeHandOver.get(c.id)).length();
                    if (c.ghost.equals(Vec.ZERO)) {
                        result.worstStep = Math.max(result.worstStep, step);
                    }
                    if (now == since) {
                        result.steps.add(step);
                    }
                }
                seen.put(c.id, new Seen(error, entity));
            }
            // What should no longer be there.
            for (Craft c : everyCraft.values()) {
                if (d > c.destroyed && copies.containsKey(c.id)) {
                    result.extra++;
                    if (fault == Fault.NONE) {
                        System.out.println("extra " + c.id + " at d=" + d + " destroyed " + c.destroyed + " entity "
                                + entities.containsKey(c.id) + " " + items.get(c.id).source());
                    }
                }
            }
        }

        /** Runs for {@code seconds} of simulated time. */
        void run(double seconds) {
            double now = 0;
            long serverTick = 0;
            double nextClientTick = 0.013;
            while (now < seconds) {
                double dt = 0.004 + random.nextDouble() * random.nextDouble() * 0.096;
                if (random.nextInt(2000) == 0) {
                    dt = 1;
                }
                now += dt;
                while (serverTick * 0.05 <= now) {
                    serverTick(serverTick * TICK);
                    serverTick++;
                }
                while (!wire.isEmpty() && wire.peek().at() <= now) {
                    receive(wire.poll().message(), now);
                }
                // The game runs the ticks that are due before the frame, at most ten.
                for (int i = 0; i < 10 && nextClientTick <= now; i++) {
                    entities.values().forEach(Blend::tick);
                    if (latest != null) {
                        clock.tick(latest);
                        client.prune(clock.at(0));
                    }
                    nextClientTick += 0.05;
                }
                while (nextClientTick <= now) {
                    nextClientTick += 0.05;
                }
                draw(now, Math.clamp((now - (nextClientTick - 0.05)) / 0.05, 0, 1));
            }
        }
    }

    private static Result simulate(Chooser.Policy policy, Fault fault, long handOvers, boolean floatingOnly) {
        Result result = new Result();
        for (int seed = 0; result.handOvers < handOvers; seed++) {
            boolean floating = floatingOnly || seed % 3 == 2;
            new Run(1000 + seed, policy, floating, fault, result).run(120);
        }
        return result;
    }

    @Test
    void singleDrawsEveryCraftOnceWithNoStep() {
        Result result = simulate(Chooser.Policy.SINGLE, Fault.NONE, 10_000, false);
        System.out.println("single: " + result.describe());
        assertTrue(result.handOvers >= 10_000);
        assertEquals(0, result.missing);
        assertEquals(0, result.extra);
        assertTrue(result.worstStep < 0.01, "step " + result.worstStep);
        assertTrue(result.worstError < 0.01, "error " + result.worstError);
    }

    @Test
    void switchDrawsEveryCraftOnceButSteps() {
        Result result = simulate(Chooser.Policy.SWITCH, Fault.NONE, 10_000, false);
        System.out.println("switch: " + result.describe() + String.format(Locale.ROOT,
                "; an entity of another region drawn up to %.0f m off", result.worstErrorElsewhere));
        assertTrue(result.handOvers >= 10_000);
        assertEquals(0, result.missing);
        assertEquals(0, result.extra);
        // The entity is behind the display time: a finding, asserted so that it is seen to be there.
        assertTrue(result.worstStep > 1, "step " + result.worstStep);
    }

    @Test
    void aClientThatIgnoresEndsDrawsDestroyedCraft() {
        for (Chooser.Policy policy : Chooser.Policy.values()) {
            Result result = simulate(policy, Fault.IGNORES_END, 500, false);
            System.out.println("broken, ends ignored, " + policy + ": " + result.describe());
            assertTrue(result.extra > 0);
        }
    }

    @Test
    void aClientThatForgetsTheHistoryLosesCraft() {
        for (Chooser.Policy policy : Chooser.Policy.values()) {
            Result result = simulate(policy, Fault.DROPS_HISTORY_WHEN_ENTITY_APPEARS, 500, false);
            System.out.println("broken, history dropped, " + policy + ": " + result.describe());
            assertTrue(result.missing > 0);
        }
    }

    @Test
    void aFrameUsedBeforeThePlayerHasMovedIsSeen() {
        Result result = simulate(Chooser.Policy.SINGLE, Fault.FRAME_APPLIED_AT_ONCE, 2_000, true);
        System.out.println("broken, frame used as soon as read: " + result.describe());
        assertTrue(result.worstError > 1);
        Result after = simulate(Chooser.Policy.SINGLE, Fault.FRAME_SENT_AFTER_THE_JUMP, 2_000, true);
        System.out.println("broken, frame sent after the jump: " + after.describe());
        assertTrue(after.worstError > 1000);
    }
}
