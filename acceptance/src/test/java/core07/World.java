package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongToDoubleFunction;
import spacemod.events.Event;
import spacemod.events.EventKind;
import spacemod.events.EventSchedule;
import spacemod.events.Subject;
import spacemod.events.SubjectState;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.time.UniverseClock;
import spacemod.trajectory.Trajectory;

/**
 * What a schedule ought to predict, worked out without the schedule or the search: crossings by
 * bisecting monotone pieces of the distance, apsides from the conic, structural events as declared.
 */
final class World {
    private static final long STEP = 5 * K.S;

    /** An apsis-bearing anchor, or null for a trajectory that is not a coast. */
    record Conic(long anchor, StateVector state, String body) {}

    record Structural(EventKind kind, long instant) {}

    record Obj(UUID id, Trajectory t, double radius, long committed, long end, Conic conic,
               List<Structural> structural) {
        static Obj coast(long n, String body, long anchor, StateVector state, double radius) {
            return new Obj(K.uuid(n), K.coast(body, anchor, state), radius, Long.MAX_VALUE, Long.MAX_VALUE,
                new Conic(anchor, state, body), List.of());
        }

        static Obj plain(long n, Trajectory t, double radius, List<Structural> structural) {
            return new Obj(K.uuid(n), t, radius, Long.MAX_VALUE, Long.MAX_VALUE, null, structural);
        }

        Obj committed(long until) {
            return new Obj(id, t, radius, until, Math.min(end, until), conic, structural);
        }

        String name() {
            return id.toString();
        }

        EventSchedule.Registration registration() {
            return new EventSchedule.Registration(t, radius, committed);
        }
    }

    record Key(EventKind kind, List<String> subjects, double parameter, boolean initial) {}

    final Map<UUID, Obj> objects = new LinkedHashMap<>();
    final Set<EventSchedule.Watch> watches = new HashSet<>();
    private final Map<String, List<Ref.Point>> pieces = new HashMap<>();
    private final Map<String, AstroState> states = new HashMap<>();

    void put(Obj o) {
        objects.put(o.id(), o);
        pieces.keySet().removeIf(k -> k.contains(o.name()));
        states.keySet().removeIf(k -> k.startsWith(o.name()));
    }

    void addAll(EventSchedule schedule) {
        objects.values().forEach(o -> schedule.add(o.id(), o.registration()));
        watches.forEach(schedule::watch);
    }

    private AstroState state(String id, Trajectory t, long at) {
        return states.computeIfAbsent(id + "@" + at, k -> K.ok(t, at).state());
    }

    private double distance(String a, Trajectory ta, String b, Trajectory tb, long t) {
        return Ref.distance(state(a, ta, t), state(b, tb, t));
    }

    private void crossings(Map<Key, List<Long>> out, Obj a, Obj b, String body, double threshold,
                           EventKind entry, EventKind exit, long from, long to) {
        String otherId = b != null ? b.name() : body;
        Trajectory other = b != null ? b.t() : K.centre(body).trajectory();
        long end = Math.min(to, Math.min(a.end(), b != null ? b.end() : Long.MAX_VALUE));
        if (end <= from) {
            return;
        }
        LongToDoubleFunction d = t -> distance(a.name(), a.t(), otherId, other, t);
        List<Ref.Point> points = pieces.computeIfAbsent(a.name() + "|" + otherId + "|" + from + "|" + end,
            k -> Ref.breakpoints(d, from, end, STEP));
        for (Ref.Point p : points) {
            assertTrue(Math.abs(p.d() - threshold) > 1e-4 || p.d() == 0,
                "suite setup: grazing " + a.name() + " " + otherId + " " + threshold);
        }
        for (long t : Ref.pieces(d, threshold, points)) {
            EventKind kind = d.applyAsDouble(t) <= threshold ? entry : exit;
            if (kind != null) {
                out.computeIfAbsent(new Key(kind, List.of(a.name(), otherId), threshold, false),
                    k -> new ArrayList<>()).add(t);
            }
        }
    }

    private static void one(Map<Key, List<Long>> out, EventKind kind, List<String> subjects, long t) {
        out.computeIfAbsent(new Key(kind, subjects, 0, false), k -> new ArrayList<>()).add(t);
    }

    private List<Obj> sorted() {
        return objects.values().stream().sorted((x, y) -> x.name().compareTo(y.name())).toList();
    }

    /** Every event in (from, to], for records unchanged over the span. */
    Map<Key, List<Long>> expected(long from, long to) {
        Map<Key, List<Long>> out = new HashMap<>();
        List<Obj> list = sorted();
        for (int i = 0; i < list.size(); i++) {
            Obj a = list.get(i);
            long end = Math.min(to, a.end());
            crossings(out, a, null, K.EARTH, K.R_EARTH + a.radius(), EventKind.SURFACE_CONTACT, null, from, to);
            crossings(out, a, null, K.EARTH, K.ATMOSPHERE, EventKind.ATMOSPHERE_ENTRY,
                EventKind.ATMOSPHERE_EXIT, from, to);
            for (EventSchedule.Watch w : watches) {
                if (w.body() != null) {
                    crossings(out, a, null, w.body(), w.distance(), EventKind.RANGE_ENTRY,
                        EventKind.RANGE_EXIT, from, to);
                }
            }
            for (int j = i + 1; j < list.size(); j++) {
                Obj b = list.get(j);
                crossings(out, a, b, null, a.radius() + b.radius(), EventKind.IMPACT_CANDIDATE, null, from, to);
                for (EventSchedule.Watch w : watches) {
                    if (w.body() == null) {
                        crossings(out, a, b, null, w.distance(), EventKind.RANGE_ENTRY, EventKind.RANGE_EXIT,
                            from, to);
                    }
                }
            }
            if (a.conic() != null) {
                Conic c = a.conic();
                Kep k = new Kep(c.state(), K.CATALOG.body(c.body()).mu());
                assertTrue(k.eccentricity() >= 1e-3, "suite setup: e");
                double f = (from - c.anchor()) / 1e6;
                double t = (end - c.anchor()) / 1e6;
                for (double x : k.periapsides(f, t)) {
                    long at = Math.round(c.anchor() + x);
                    if (at > from && at <= end) {
                        one(out, EventKind.PERIAPSIS, List.of(a.name(), c.body()), at);
                    }
                }
                for (double x : k.apoapsides(f, t)) {
                    long at = Math.round(c.anchor() + x);
                    if (at > from && at <= end) {
                        one(out, EventKind.APOAPSIS, List.of(a.name(), c.body()), at);
                    }
                }
            }
            for (Structural s : a.structural()) {
                if (s.instant() > from && s.instant() <= end) {
                    one(out, s.kind(), List.of(a.name()), s.instant());
                }
            }
            if (a.end() > from && a.end() <= to) {
                one(out, EventKind.PREDICTION_END, List.of(a.name()), a.end());
            }
        }
        return out;
    }

    /** The notices for conditions that already hold at {@code now}. */
    Map<Key, List<Long>> initial(long now) {
        Map<Key, List<Long>> out = new HashMap<>();
        List<Obj> list = sorted();
        for (int i = 0; i < list.size(); i++) {
            Obj a = list.get(i);
            hold(out, a, K.EARTH, K.centre(K.EARTH).trajectory(), K.R_EARTH + a.radius(),
                EventKind.SURFACE_CONTACT, now);
            hold(out, a, K.EARTH, K.centre(K.EARTH).trajectory(), K.ATMOSPHERE, EventKind.ATMOSPHERE_ENTRY, now);
            for (EventSchedule.Watch w : watches) {
                if (w.body() != null) {
                    hold(out, a, w.body(), K.centre(w.body()).trajectory(), w.distance(), EventKind.RANGE_ENTRY,
                        now);
                }
            }
            for (int j = i + 1; j < list.size(); j++) {
                Obj b = list.get(j);
                hold(out, a, b.name(), b.t(), a.radius() + b.radius(), EventKind.IMPACT_CANDIDATE, now);
                for (EventSchedule.Watch w : watches) {
                    if (w.body() == null) {
                        hold(out, a, b.name(), b.t(), w.distance(), EventKind.RANGE_ENTRY, now);
                    }
                }
            }
        }
        return out;
    }

    private void hold(Map<Key, List<Long>> out, Obj a, String other, Trajectory t, double threshold,
                      EventKind kind, long now) {
        if (distance(a.name(), a.t(), other, t, now) <= threshold) {
            out.computeIfAbsent(new Key(kind, List.of(a.name(), other), threshold, true), k -> new ArrayList<>())
                .add(now);
        }
    }

    static Map<Key, List<Long>> byKey(List<Event> events) {
        Map<Key, List<Long>> out = new HashMap<>();
        for (Event e : events) {
            out.computeIfAbsent(new Key(e.kind(), e.subjects(), e.parameter(), e.initial()),
                k -> new ArrayList<>()).add(e.instant());
        }
        out.values().forEach(v -> v.sort(Long::compare));
        return out;
    }

    /** Instants are exact, except apsides, which have 10 us. */
    static void assertMatches(Map<Key, List<Long>> expected, List<Event> events) {
        Map<Key, List<Long>> got = byKey(events);
        expected.values().forEach(v -> v.sort(Long::compare));
        List<String> problems = new ArrayList<>();
        Set<Key> keys = new HashSet<>(expected.keySet());
        keys.addAll(got.keySet());
        for (Key key : keys) {
            List<Long> e = expected.getOrDefault(key, List.of());
            List<Long> g = got.getOrDefault(key, List.of());
            long tolerance = key.kind() == EventKind.PERIAPSIS || key.kind() == EventKind.APOAPSIS ? 10 : 0;
            boolean same = e.size() == g.size();
            for (int i = 0; same && i < e.size(); i++) {
                same = Math.abs(e.get(i) - g.get(i)) <= tolerance;
            }
            if (!same) {
                problems.add(key + " expected " + e + " got " + g);
            }
        }
        assertEquals(List.of(), problems.stream().limit(12).toList(), problems.size() + " differences");
    }

    /** Every field of one delivered or predicted event against R8. */
    void assertFields(Event e, Map<String, Long> revisions) {
        assertEquals(e.subjects().size(), e.states().size(), e.toString());
        List<Trajectory> trajectories = new ArrayList<>();
        for (int i = 0; i < e.subjects().size(); i++) {
            String id = e.subjects().get(i);
            SubjectState s = e.states().get(i);
            Obj o = objects.values().stream().filter(x -> x.name().equals(id)).findFirst().orElse(null);
            if (o != null) {
                var at = K.ok(o.t(), e.instant());
                assertEquals(at.state(), s.state(), "state in " + e);
                assertEquals(at.accuracyGuaranteed(), s.accuracyGuaranteed(), "accuracy in " + e);
                assertEquals(revisions.getOrDefault(id, 0L), s.revision(), "revision in " + e);
                trajectories.add(o.t());
            } else {
                assertEquals(ApsidesTest.bodyState(id, e.instant()), s.state(), "body state in " + e);
                assertTrue(s.accuracyGuaranteed());
                assertEquals(0, s.revision());
                trajectories.add(K.centre(id).trajectory());
            }
        }
        assertEquals(e.states().stream().map(SubjectState::revision).toList(), e.id().revisions());
        assertEquals(e.kind(), e.id().kind());
        assertEquals(e.subjects(), e.id().subjects());
        assertEquals(e.parameter(), e.id().parameter());
        assertEquals(e.instant(), e.id().instant());
        if (e.subjects().size() == 1) {
            assertEquals(0.0, e.value(), e.toString());
            assertEquals(0.0, e.parameter(), e.toString());
        } else if (e.kind() == EventKind.PERIAPSIS || e.kind() == EventKind.APOAPSIS) {
            double r = e.states().get(0).state().state().position().norm();
            assertEquals(r, e.value(), r * 1e-8, e.toString());
            assertEquals(0.0, e.parameter(), e.toString());
        } else {
            double d = Ref.distance(new Subject(e.subjects().get(0), trajectories.get(0), 0),
                new Subject(e.subjects().get(1), trajectories.get(1), 0), e.instant());
            assertEquals(d, e.value(), "value is d in " + e);
        }
    }

    /** A schedule, its clock, and everything delivered so far; checks R10.5 on every step. */
    static final class Run {
        final UniverseClock clock;
        final EventSchedule schedule;
        final long horizon;
        final List<Event> delivered = new ArrayList<>();
        boolean limited;

        Run(long now, EventSchedule.Settings settings) {
            clock = UniverseClock.ofMicros(now);
            schedule = new EventSchedule(K.CATALOG, clock, settings);
            horizon = settings.horizonMicros();
        }

        Run(long now) {
            this(now, EventSchedule.Settings.defaults());
        }

        void checkHorizon() {
            long now = clock.micros();
            assertEquals(now, schedule.now());
            long wanted = horizon > Long.MAX_VALUE - now ? Long.MAX_VALUE : now + horizon;
            if (!limited) {
                assertTrue(schedule.predictedThrough() >= wanted,
                    "predicted through " + schedule.predictedThrough() + " < " + wanted);
            }
            Event previous = null;
            for (Event e : schedule.upcoming()) {
                assertTrue(e.instant() >= now, "upcoming event in the past: " + e);
                assertTrue(previous == null || Event.ORDER.compare(previous, e) < 0,
                    "upcoming out of order: " + previous + " then " + e);
                previous = e;
            }
        }

        EventSchedule.Delivery step(long target) {
            long before = clock.micros();
            List<Event> upcoming = schedule.upcoming();
            long first = upcoming.isEmpty() ? Long.MAX_VALUE : upcoming.get(0).instant();
            EventSchedule.Delivery d = schedule.advance(target);
            assertEquals(d.reached(), clock.micros(), "the clock is at reached");
            assertTrue(d.reached() >= before && d.reached() <= target, "reached " + d.reached());
            assertTrue(d.reached() <= first, "passed an undelivered event at " + first);
            Event previous = null;
            for (Event e : d.events()) {
                assertEquals(d.reached(), e.instant(), "delivered at another instant: " + e);
                assertTrue(previous == null || Event.ORDER.compare(previous, e) < 0, "delivery order");
                previous = e;
                limited |= e.kind() == EventKind.SEARCH_LIMIT;
            }
            if (d.reached() == before && target > before) {
                assertTrue(!d.events().isEmpty(), "no progress");
            }
            delivered.addAll(d.events());
            return d;
        }

        /** Advances until the clock is at {@code target} and returns what this delivered. */
        List<Event> to(long target) {
            int start = delivered.size();
            int steps = 0;
            EventSchedule.Delivery d;
            do {
                d = step(target);
                assertTrue(++steps < 100_000, "too many steps");
            } while (d.reached() < target);
            return new ArrayList<>(delivered.subList(start, delivered.size()));
        }

        void assertNoEventTwice() {
            Set<Object> ids = new HashSet<>();
            Set<String> instances = new HashSet<>();
            for (Event e : delivered) {
                assertTrue(ids.add(e.id()), "delivered twice: " + e);
                if (e.kind() != EventKind.SEARCH_LIMIT) {
                    assertTrue(instances.add(e.kind() + " " + e.subjects() + " " + e.parameter() + " "
                        + e.instant()), "delivered twice: " + e);
                }
            }
        }
    }
}
