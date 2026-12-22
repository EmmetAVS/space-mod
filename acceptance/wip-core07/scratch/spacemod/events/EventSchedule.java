package spacemod.events;
import java.util.*;
import spacemod.bodies.BodyCatalog;
import spacemod.time.UniverseClock;
import spacemod.trajectory.*;
public final class EventSchedule {
    public record Settings(long horizonMicros, EventSearch.Limits limits) {
        public Settings { Objects.requireNonNull(limits); if (horizonMicros <= 0) throw new IllegalArgumentException("horizon"); }
        public static Settings defaults() { return new Settings(86_400_000_000L, EventSearch.Limits.defaults()); }
    }
    public record Registration(Trajectory trajectory, double boundingRadius, long committedUntil) {
        public Registration { Objects.requireNonNull(trajectory); if (!(boundingRadius >= 0) || !Double.isFinite(boundingRadius)) throw new IllegalArgumentException("radius"); }
        public Registration(Trajectory trajectory, double boundingRadius) { this(trajectory, boundingRadius, Long.MAX_VALUE); }
    }
    public record Watch(String body, double distance) {}
    public record Delivery(long reached, List<Event> events) {}

    private static final class Obj {
        Registration r; long revision; long end; long checked; Subject subject;
    }
    /** kind of search: a = object, b = object or null, body or null */
    private record Key(String type, UUID a, UUID b, String body, double distance) {}
    private static final class Track { long through; final List<Event> pending = new ArrayList<>(); boolean limited; }

    private final BodyCatalog catalog; private final UniverseClock clock; private final Settings settings;
    private final EventSearch search; private long seen;
    private final Map<UUID, Obj> objects = new TreeMap<>(Comparator.comparing(UUID::toString));
    private final Set<Watch> watches = new LinkedHashSet<>();
    private final Map<Key, Track> tracks = new LinkedHashMap<>();

    public EventSchedule(BodyCatalog catalog, UniverseClock clock, Settings settings) {
        this.catalog = Objects.requireNonNull(catalog); this.clock = Objects.requireNonNull(clock); this.settings = Objects.requireNonNull(settings);
        search = new EventSearch(catalog, settings.limits()); seen = clock.micros();
    }
    private void check() { if (clock.micros() != seen) throw new IllegalStateException("clock moved"); }
    public long now() { check(); return seen; }
    private long horizonEnd() { return settings.horizonMicros() > Long.MAX_VALUE - seen ? Long.MAX_VALUE : seen + settings.horizonMicros(); }
    private Obj get(UUID id) {
        Objects.requireNonNull(id);
        Obj o = objects.get(id);
        if (o == null) throw new IllegalArgumentException("unknown");
        return o;
    }
    private Obj make(UUID id, Registration r, long revision) {
        if (r.trajectory().start() > seen || r.committedUntil() < seen) throw new IllegalArgumentException("time");
        Obj o = new Obj(); o.r = r; o.revision = revision; o.end = r.committedUntil(); o.checked = seen;
        o.subject = new Subject(id.toString(), r.trajectory(), revision);
        if (r.trajectory().at(seen) instanceof TrajectoryResult.Failure) o.end = seen;
        return o;
    }
    public void add(UUID id, Registration registration) {
        check(); Objects.requireNonNull(id); Objects.requireNonNull(registration);
        if (objects.containsKey(id)) throw new IllegalArgumentException("duplicate");
        Obj o = make(id, registration, 0);
        objects.put(id, o);
        for (Key k : keys()) if (!tracks.containsKey(k)) tracks.put(k, open(k, true));
        ensure(horizonEnd());
    }
    public void replace(UUID id, Registration registration) {
        check(); Obj old = get(id); Objects.requireNonNull(registration);
        Obj o = make(id, registration, old.revision + 1);
        Set<Key> undeliveredInitial = new HashSet<>();
        tracks.forEach((k, t) -> { if (involves(k, id) && t.pending.stream().anyMatch(Event::initial)) undeliveredInitial.add(k); });
        tracks.keySet().removeIf(k -> involves(k, id));
        objects.put(id, o);
        for (Key k : keys()) if (!tracks.containsKey(k)) {
            Track t = open(k, undeliveredInitial.contains(k));
            if (k.type.equals("struct")) {
                Segment s = o.r.trajectory().segment(seen);
                if (s.start() == seen) structural(t, o, s);
            }
            tracks.put(k, t);
        }
        ensure(horizonEnd());
    }
    public void remove(UUID id) {
        check(); get(id);
        tracks.keySet().removeIf(k -> involves(k, id));
        objects.remove(id);
        ensure(horizonEnd());
    }
    private static boolean involves(Key k, UUID id) { return id.equals(k.a) || id.equals(k.b); }
    public void watch(Watch watch) {
        check(); Objects.requireNonNull(watch);
        if (!(watch.distance() >= 0) || !Double.isFinite(watch.distance())) throw new IllegalArgumentException("distance");
        if (watch.body() != null && catalog.bodies().stream().noneMatch(b -> b.id().equals(watch.body()))) throw new IllegalArgumentException("body");
        if (watches.add(watch)) for (Key k : keys()) if (!tracks.containsKey(k)) tracks.put(k, open(k, true));
        ensure(horizonEnd());
    }
    public void unwatch(Watch watch) {
        check(); Objects.requireNonNull(watch);
        watches.remove(watch);
        Set<Key> live = new HashSet<>(keys());
        tracks.keySet().removeIf(k -> !live.contains(k));
        ensure(horizonEnd());
    }
    private List<Key> keys() {
        List<Key> out = new ArrayList<>();
        List<UUID> ids = new ArrayList<>(objects.keySet());
        for (UUID a : ids) out.add(new Key("end", a, null, null, 0));
        for (int i = 0; i < ids.size(); i++) {
            UUID a = ids.get(i); Obj o = objects.get(a);
            out.add(new Key("struct", a, null, null, 0));
            if (o.r.trajectory() instanceof KeplerCoast) out.add(new Key("apsides", a, null, null, 0));
            for (var b : catalog.bodies()) {
                out.add(new Key("surface", a, null, b.id(), b.radius() + o.r.boundingRadius()));
                if (b.atmosphereLimit() != null) out.add(new Key("atmosphere", a, null, b.id(), b.radius() + b.atmosphereLimit()));
            }
            for (Watch w : watches) if (w.body() != null) out.add(new Key("range", a, null, w.body(), w.distance()));
            for (int j = i + 1; j < ids.size(); j++) {
                UUID c = ids.get(j);
                out.add(new Key("impact", a, c, null, o.r.boundingRadius() + objects.get(c).r.boundingRadius()));
                for (Watch w : watches) if (w.body() == null) out.add(new Key("range", a, c, null, w.distance()));
            }
        }
        return out;
    }
    private Subject other(Key k) { return k.b != null ? objects.get(k.b).subject : Subject.body(catalog, k.body); }
    private Track open(Key k, boolean notices) {
        Track t = new Track(); t.through = seen;
        if (notices && (k.type.equals("surface") || k.type.equals("atmosphere") || k.type.equals("impact") || k.type.equals("range"))) {
            Obj a = objects.get(k.a); Subject b = other(k);
            if (a.r.trajectory().at(seen) instanceof TrajectoryResult.Success && b.trajectory().at(seen) instanceof TrajectoryResult.Success
                && search.distance(a.subject, b, seen) <= k.distance) {
                EventKind kind = switch (k.type) { case "surface" -> EventKind.SURFACE_CONTACT; case "atmosphere" -> EventKind.ATMOSPHERE_ENTRY; case "impact" -> EventKind.IMPACT_CANDIDATE; default -> EventKind.RANGE_ENTRY; };
                t.pending.add(search.event(kind, seen, a.subject, b, k.distance, true));
            }
        }
        if (k.type.equals("end")) {
            Obj a = objects.get(k.a);
            if (a.end == seen) t.pending.add(search.event(EventKind.PREDICTION_END, seen, a.subject, null, 0, false));
        }
        return t;
    }
    private void structural(Track t, Obj o, Segment s) {
        EventKind kind = switch (s.cause()) { case BURN_START -> EventKind.BURN_START; case BURN_END -> EventKind.BURN_END;
            case PROPELLANT_EXHAUSTED -> EventKind.PROPELLANT_EXHAUSTED; case MODEL_CHANGE -> EventKind.SEGMENT_CHANGE; default -> null; };
        if (kind != null) t.pending.add(search.event(kind, s.start(), o.subject, null, 0, false));
    }
    private void ensure(long target) {
        for (var e : tracks.entrySet()) {
            Key k = e.getKey(); Track t = e.getValue();
            if (!k.type.equals("end")) continue;
            Obj o = objects.get(k.a);
            if (o.checked >= target || o.end <= o.checked) continue;
            long to = Math.min(target, o.r.committedUntil());
            Trajectory tr = o.r.trajectory();
            if (tr.at(to) instanceof TrajectoryResult.Failure) {
                long lo = o.checked, hi = to;
                while (hi - lo > 1) { long m = lo + (hi - lo) / 2; if (tr.at(m) instanceof TrajectoryResult.Failure) hi = m; else lo = m; }
                o.end = hi;
                t.pending.add(search.event(EventKind.PREDICTION_END, hi, o.subject, null, 0, false));
            } else if (to == o.r.committedUntil() && to > seen && to > o.checked) {
                t.pending.add(search.event(EventKind.PREDICTION_END, to, o.subject, null, 0, false));
            }
            o.checked = to;
        }
        for (var e : tracks.entrySet()) {
            Key k = e.getKey(); Track t = e.getValue();
            if (k.type.equals("end") || t.limited) continue;
            Obj a = objects.get(k.a);
            long end = Math.min(a.end, k.b == null ? Long.MAX_VALUE : objects.get(k.b).end);
            long to = Math.min(target, end);
            if (to <= t.through) continue;
            switch (k.type) {
                case "struct" -> {
                    Trajectory tr = a.r.trajectory();
                    Segment s = tr.segment(t.through);
                    while (s.end() != Long.MAX_VALUE && s.end() <= to) { s = tr.segment(s.end()); structural(t, a, s); }
                    t.through = to;
                }
                case "apsides" -> { t.pending.addAll(search.apsides(a.subject, t.through, to)); t.through = to; }
                default -> {
                    Subject b = other(k);
                    var c = search.crossings(a.subject, b, k.distance, t.through, to);
                    boolean inside = c.insideAtStart();
                    for (long at : c.instants()) {
                        inside = !inside;
                        EventKind kind = switch (k.type) { case "surface" -> inside ? EventKind.SURFACE_CONTACT : null;
                            case "impact" -> inside ? EventKind.IMPACT_CANDIDATE : null;
                            case "atmosphere" -> inside ? EventKind.ATMOSPHERE_ENTRY : EventKind.ATMOSPHERE_EXIT;
                            default -> inside ? EventKind.RANGE_ENTRY : EventKind.RANGE_EXIT; };
                        if (kind != null) t.pending.add(search.event(kind, at, a.subject, b, k.distance, false));
                    }
                    if (c.end() == EventSearch.End.WORK_LIMIT) {
                        t.through = c.completeThrough(); t.limited = true;
                        t.pending.add(search.event(EventKind.SEARCH_LIMIT, c.completeThrough(), a.subject, b, k.distance, false));
                    } else t.through = c.end() == EventSearch.End.FAILURE ? c.completeThrough() : to;
                }
            }
        }
    }
    private Event earliest() {
        Event best = null;
        for (Track t : tracks.values()) for (Event e : t.pending) if (best == null || Event.ORDER.compare(e, best) < 0) best = e;
        return best;
    }
    public Delivery advance(long target) {
        check();
        if (target < seen) throw new IllegalArgumentException("past");
        Event first = earliest();
        if (first == null || first.instant() > seen) {
            long t = seen;
            while (true) {
                long stride = Math.max(settings.horizonMicros(), 600_000_000L);
                t = stride > target - t ? target : t + stride;
                ensure(t);
                first = earliest();
                if (t == target || first != null && first.instant() <= t) break;
            }
        }
        long reached = first == null || first.instant() > target ? target : first.instant();
        List<Event> out = new ArrayList<>();
        for (Track t : tracks.values()) {
            for (Iterator<Event> it = t.pending.iterator(); it.hasNext();) {
                Event e = it.next();
                if (e.instant() == reached) { out.add(e); it.remove(); if (e.kind() == EventKind.SEARCH_LIMIT) t.limited = false; }
            }
        }
        out.sort(Event.ORDER);
        if (reached > seen) clock.advance(reached - seen);
        seen = reached;
        // keep the horizon; a track whose limit was just delivered waits for the next call
        Set<Track> resting = new HashSet<>();
        for (Event e : out) if (e.kind() == EventKind.SEARCH_LIMIT) tracks.values().forEach(t -> { if (t.through == reached && !t.limited) { resting.add(t); t.limited = true; } });
        ensure(horizonEnd());
        resting.forEach(t -> t.limited = false);
        return new Delivery(reached, out);
    }
    public List<Event> upcoming() {
        check();
        List<Event> out = new ArrayList<>();
        for (Track t : tracks.values()) out.addAll(t.pending);
        out.sort(Event.ORDER);
        return out;
    }
    public long predictedThrough() {
        check();
        long best = Long.MAX_VALUE;
        for (var e : tracks.entrySet()) {
            Key k = e.getKey(); Track t = e.getValue();
            if (k.type.equals("end")) continue;
            long end = Math.min(objects.get(k.a).end, k.b == null ? Long.MAX_VALUE : objects.get(k.b).end);
            if (t.through < end) best = Math.min(best, t.through);
        }
        return best == Long.MAX_VALUE ? horizonEnd() : best;
    }
    public boolean isCurrent(Event event) {
        check(); Objects.requireNonNull(event);
        for (int i = 0; i < event.subjects().size(); i++) {
            String id = event.subjects().get(i);
            if (catalog.bodies().stream().anyMatch(b -> b.id().equals(id))) continue;
            Obj o = objects.get(UUID.fromString(id));
            if (o == null || o.revision != event.id().revisions().get(i)) return false;
        }
        return true;
    }
    public Trajectory trajectory(UUID id) { check(); return get(id).r.trajectory(); }
    public long revision(UUID id) { check(); return get(id).revision; }
    public long predictableUntil(UUID id) {
        check(); Obj o = get(id);
        Trajectory t = o.r.trajectory();
        long far = seen + 1_000_000_000_000_000L;
        long out = o.r.committedUntil();
        java.util.function.LongPredicate bad = i -> !(t.at(i) instanceof TrajectoryResult.Success s && s.accuracyGuaranteed());
        if (bad.test(far)) {
            if (bad.test(t.start())) out = Math.min(out, t.start());
            else {
                long lo = t.start(), hi = far;
                while (hi - lo > 1) { long m = lo + (hi - lo) / 2; if (bad.test(m)) hi = m; else lo = m; }
                out = Math.min(out, hi);
            }
        }
        for (long i = seen; i < far;) {
            Segment s = t.segment(i);
            if (!s.warpEligible()) { out = Math.min(out, i); break; }
            if (s.end() == Long.MAX_VALUE) break;
            i = s.end();
        }
        return out > far ? Long.MAX_VALUE : out;
    }
}
