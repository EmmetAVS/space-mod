package spacemod.events;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.time.UniverseClock;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * The per-world schedule of predicted events (CORE-07 R10). It holds the events of every object
 * and pair over a lookahead horizon, discards an object's predictions when its record changes,
 * delivers events in time order and moves the world clock itself, so that the clock cannot pass an
 * event nobody has received (CORE-04 W1 to W4).
 *
 * <p>The predictions are held as <em>feeds</em>, one per searched quantity: an object's structural
 * events, its apsides, its prediction end, and each (object, body), (object, object) and watch
 * threshold. A feed knows its events through an instant and is extended on demand; a record change
 * drops the feeds that involve the object and nothing else. Not thread-safe.
 *
 * <p>The clock is moved only by {@link #advance}. If it is moved by anything else, every call
 * throws {@link IllegalStateException} and changes nothing.
 */
public final class EventSchedule {

    public record Settings(long horizonMicros, EventSearch.Limits limits) {
        public Settings {
            Objects.requireNonNull(limits, "limits");
            if (horizonMicros <= 0) {
                throw new IllegalArgumentException(
                        "horizonMicros must be positive: " + horizonMicros);
            }
        }

        /** A horizon of one day and the default work limit. */
        public static Settings defaults() {
            return new Settings(86_400_000_000L, EventSearch.Limits.defaults());
        }
    }

    /**
     * An object's record.
     *
     * @param trajectory the motion from its start on
     * @param boundingRadius radius of a sphere that bounds the object, m
     * @param committedUntil the instant to which the record is committed; the prediction ends there
     */
    public record Registration(Trajectory trajectory, double boundingRadius, long committedUntil) {
        public Registration {
            Objects.requireNonNull(trajectory, "trajectory");
            if (!(boundingRadius >= 0.0 && boundingRadius < Double.POSITIVE_INFINITY)) {
                throw new IllegalArgumentException(
                        "boundingRadius must be finite and >= 0: " + boundingRadius);
            }
        }

        public Registration(Trajectory trajectory, double boundingRadius) {
            this(trajectory, boundingRadius, Long.MAX_VALUE);
        }
    }

    /** A consumer's range of interest: every pair of objects ({@code body == null}) or object and body. */
    public record Watch(String body, double distance) {
        public Watch {
            if (!(distance >= 0.0 && distance < Double.POSITIVE_INFINITY)) {
                throw new IllegalArgumentException(
                        "distance must be finite and >= 0: " + distance);
            }
        }
    }

    /** The clock reading after an advance and the events at exactly that instant, in order. */
    public record Delivery(long reached, List<Event> events) {
        public Delivery {
            events = List.copyOf(events);
        }
    }

    private static final long UNKNOWN = Long.MIN_VALUE;
    private static final long LOOK_AHEAD = 1_000_000_000_000_000L;

    private final BodyCatalog catalog;
    private final UniverseClock clock;
    private final Settings settings;
    private final EventSearch search;

    /** The clock reading after the last call; anything else means the clock was moved elsewhere. */
    private long knownNow;
    private final Map<String, ObjectRecord> objects = new TreeMap<>();
    private final Set<Watch> watches = new LinkedHashSet<>();
    private final Set<Feed> feeds = new LinkedHashSet<>();
    private final TreeSet<Event> pending = new TreeSet<>(Event.ORDER);
    private final Map<Event, Feed> owner = new IdentityHashMap<>();
    private final Map<String, Subject> bodySubjects = new HashMap<>();

    public EventSchedule(BodyCatalog catalog, UniverseClock clock, Settings settings) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.search = new EventSearch(catalog, settings.limits());
        this.knownNow = clock.micros();
        for (Body body : catalog.bodies()) {
            bodySubjects.put(body.id(), Subject.body(catalog, body.id()));
        }
    }

    // ---- queries ----

    /** The clock's reading. */
    public long now() {
        checkClock();
        return clock.micros();
    }

    /** Every known undelivered event, in {@link Event#ORDER}. */
    public List<Event> upcoming() {
        checkClock();
        return new ArrayList<>(pending);
    }

    /**
     * The instant through which every undelivered event is known, apart from those beyond an
     * object's prediction end and beyond an undelivered {@code SEARCH_LIMIT} of a pair.
     */
    public long predictedThrough() {
        checkClock();
        long through = Long.MAX_VALUE;
        for (Feed feed : feeds) {
            if (!feed.finished && !feed.blocked) {
                through = Math.min(through, feed.through);
            }
        }
        return through == Long.MAX_VALUE ? plus(clock.micros(), settings.horizonMicros())
                : through;
    }

    /** Whether the revisions in the event's id are the objects' current revisions. */
    public boolean isCurrent(Event event) {
        checkClock();
        Objects.requireNonNull(event, "event");
        List<Long> revisions = event.id().revisions();
        for (int i = 0; i < event.subjects().size(); i++) {
            String id = event.subjects().get(i);
            ObjectRecord record = objects.get(id);
            if (record == null) {
                if (!isBody(id)) {
                    return false;
                }
                continue;
            }
            if (i >= revisions.size() || revisions.get(i) != record.revision) {
                return false;
            }
        }
        return true;
    }

    private boolean isBody(String id) {
        return bodySubjects.containsKey(id);
    }

    /** @throws IllegalArgumentException if the object is not registered */
    public Trajectory trajectory(UUID id) {
        checkClock();
        return record(id).registration.trajectory();
    }

    /** @throws IllegalArgumentException if the object is not registered */
    public long revision(UUID id) {
        checkClock();
        return record(id).revision;
    }

    /**
     * The least of: the committed instant; the first instant at which the object's states fail or
     * lose their accuracy guarantee; the first instant at or after now at which a segment that is
     * not warp eligible is in force. Looks ahead at most 10¹⁵ µs (R9).
     */
    public long predictableUntil(UUID id) {
        checkClock();
        ObjectRecord o = record(id);
        long now = clock.micros();
        Trajectory tr = o.registration.trajectory();
        long limit = Math.min(o.registration.committedUntil(), plus(now, LOOK_AHEAD));
        long end = limit;
        // The first segment at or after now that is not warp eligible.
        long t = now;
        while (t < end) {
            Segment segment = tr.segment(t);
            if (!segment.warpEligible()) {
                end = t;
                break;
            }
            if (segment.end() == Long.MAX_VALUE) {
                break;
            }
            t = segment.end();
        }
        // The first instant at which the state is missing or unguaranteed (P4: from then on).
        if (!guaranteed(tr, end)) {
            long good = tr.start() - 1;
            long bad = end;
            while (bad - good > 1) {
                long mid = good + ((bad - good) >>> 1);
                if (guaranteed(tr, mid)) {
                    good = mid;
                } else {
                    bad = mid;
                }
            }
            end = bad;
        }
        if (end == plus(now, LOOK_AHEAD) && o.registration.committedUntil() > end) {
            return Long.MAX_VALUE;
        }
        return end;
    }

    private static boolean guaranteed(Trajectory tr, long t) {
        return tr.at(t) instanceof TrajectoryResult.Success s && s.accuracyGuaranteed();
    }

    // ---- changes ----

    /**
     * Registers an object whose record governs from now on.
     *
     * @throws IllegalArgumentException if the id is registered, the trajectory starts after now, or
     *     {@code committedUntil} is before now
     */
    public void add(UUID id, Registration registration) {
        checkClock();
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(registration, "registration");
        String key = key(id);
        if (objects.containsKey(key)) {
            throw new IllegalArgumentException("object already registered: " + id);
        }
        checkRegistration(registration);
        ObjectRecord record = new ObjectRecord(id, key, registration, 0);
        objects.put(key, record);
        createFeeds(record, null);
        ensureHorizon();
    }

    /**
     * Replaces an object's record from now on: its revision increases by one, its undelivered events
     * are discarded and its predictions are made again from the new record.
     *
     * @throws IllegalArgumentException if the object is not registered
     */
    public void replace(UUID id, Registration registration) {
        checkClock();
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(registration, "registration");
        ObjectRecord old = record(id);
        checkRegistration(registration);
        Set<String> notices = discardFeedsOf(old.key);
        ObjectRecord record = new ObjectRecord(id, old.key, registration, old.revision + 1);
        objects.put(old.key, record);
        createFeeds(record, notices);
        ensureHorizon();
    }

    /**
     * Retires an object and discards its undelivered events.
     *
     * @throws IllegalArgumentException if the object is not registered
     */
    public void remove(UUID id) {
        checkClock();
        Objects.requireNonNull(id, "id");
        ObjectRecord old = record(id);
        discardFeedsOf(old.key);
        objects.remove(old.key);
        ensureHorizon();
    }

    /** Predicts range events for every pair of objects, or every object and one body. Idempotent. */
    public void watch(Watch watch) {
        checkClock();
        Objects.requireNonNull(watch, "watch");
        if (watch.body() != null && !isBody(watch.body())) {
            throw new IllegalArgumentException("unknown body: " + watch.body());
        }
        if (!watches.add(watch)) {
            return;
        }
        List<ObjectRecord> all = new ArrayList<>(objects.values());
        for (int i = 0; i < all.size(); i++) {
            if (watch.body() != null) {
                addFeed(rangeFeed(all.get(i), bodySubjects.get(watch.body()), watch, true));
            } else {
                for (int j = i + 1; j < all.size(); j++) {
                    addFeed(rangeFeed(all.get(i), all.get(j).subject(), watch, true));
                }
            }
        }
        ensureHorizon();
    }

    /** Stops predicting a watch's events and discards its undelivered ones. Idempotent. */
    public void unwatch(Watch watch) {
        checkClock();
        Objects.requireNonNull(watch, "watch");
        if (!watches.remove(watch)) {
            return;
        }
        for (Feed feed : new ArrayList<>(feeds)) {
            if (feed instanceof CrossFeed c && watch.equals(c.watch)) {
                discard(feed);
            }
        }
        ensureHorizon();
    }

    // ---- the clock ----

    /**
     * Moves the clock to the earliest undelivered event in {@code (now, target]}, or to
     * {@code target} if there is none, and returns the events at that instant. Events pending at
     * now (initial notices, events of a change made at now) are delivered first, without moving the
     * clock. Each event is delivered once, and the clock never passes one.
     *
     * @throws IllegalArgumentException if {@code target} is before now
     * @throws IllegalStateException if the clock was moved by anything else
     */
    public Delivery advance(long target) {
        checkClock();
        long now = clock.micros();
        if (target < now) {
            throw new IllegalArgumentException("target " + target + " is before now " + now);
        }
        long reached = now;
        if (pendingAt(now).isEmpty() && target > now) {
            reached = nextInstant(now, target);
        }
        List<Event> events = pendingAt(reached);
        if (reached > now) {
            clock.advance(reached - now);
        }
        for (Event event : events) {
            pending.remove(event);
            Feed feed = owner.remove(event);
            if (feed != null) {
                feed.queued.remove(event);
                if (event.kind() == EventKind.SEARCH_LIMIT) {
                    feed.blocked = false;
                }
            }
        }
        knownNow = clock.micros();
        ensureHorizon();
        return new Delivery(reached, events);
    }

    private List<Event> pendingAt(long instant) {
        List<Event> at = new ArrayList<>();
        for (Event event : pending) {
            if (event.instant() != instant) {
                break;
            }
            at.add(event);
        }
        return at;
    }

    /** The instant of the earliest event in {@code (now, target]}, or {@code target}. */
    private long nextInstant(long now, long target) {
        while (true) {
            long known = Long.MAX_VALUE;
            for (Feed feed : feeds) {
                if (!feed.finished) {
                    known = Math.min(known, feed.through);
                }
            }
            long limit = Math.min(target, known);
            if (!pending.isEmpty() && pending.first().instant() <= limit) {
                return pending.first().instant();
            }
            if (known >= target) {
                return target;
            }
            long span = Math.max(settings.horizonMicros(), known - now);
            long goal = Math.min(target, plus(known, span));
            extendAll(goal, 0);
        }
    }

    private void checkClock() {
        if (clock.micros() != knownNow) {
            throw new IllegalStateException("the clock was moved by something other than advance:"
                    + " it reads " + clock.micros() + ", the schedule left it at " + knownNow);
        }
    }

    // ---- horizon ----

    private void ensureHorizon() {
        long now = clock.micros();
        long horizon = settings.horizonMicros();
        extendAll(plus(now, horizon), Math.max(1, horizon / 8));
    }

    /** Extends every feed that knows less than {@code goal} to {@code goal} plus {@code extra}. */
    private void extendAll(long goal, long extra) {
        long through = plus(goal, extra);
        for (Feed feed : new ArrayList<>(feeds)) {
            if (!feed.finished && !feed.blocked && feed.through < goal && feeds.contains(feed)) {
                feed.extend(through);
            }
        }
    }

    private static long plus(long a, long b) {
        long sum = a + b;
        return ((a ^ sum) & (b ^ sum)) < 0 ? Long.MAX_VALUE : sum;
    }

    // ---- records ----

    private static String key(UUID id) {
        return id.toString().toLowerCase(java.util.Locale.ROOT);
    }

    private ObjectRecord record(UUID id) {
        Objects.requireNonNull(id, "id");
        ObjectRecord record = objects.get(key(id));
        if (record == null) {
            throw new IllegalArgumentException("object not registered: " + id);
        }
        return record;
    }

    private void checkRegistration(Registration registration) {
        long now = clock.micros();
        if (registration.trajectory().start() > now) {
            throw new IllegalArgumentException("the trajectory starts at "
                    + registration.trajectory().start() + ", after now = " + now);
        }
        if (registration.committedUntil() < now) {
            throw new IllegalArgumentException("committedUntil " + registration.committedUntil()
                    + " is before now = " + now);
        }
    }

    private final class ObjectRecord {
        final UUID id;
        final String key;
        final Registration registration;
        final long revision;
        /** The prediction ends here; {@link #UNKNOWN} until found. */
        long predictionEnd = UNKNOWN;
        /** Every instant up to here is known to have a state. */
        long checkedThrough;
        EndFeed endFeed;

        ObjectRecord(UUID id, String key, Registration registration, long revision) {
            this.id = id;
            this.key = key;
            this.registration = registration;
            this.revision = revision;
            this.checkedThrough = registration.trajectory().start() - 1;
        }

        Subject subject() {
            return new Subject(key, registration.trajectory(), revision);
        }
    }

    // ---- feeds ----

    private abstract class Feed {
        /** Events are known through this instant. */
        long through;
        /** Nothing more will be found: a prediction ended or a state failed. */
        boolean finished;
        /** A {@code SEARCH_LIMIT} for this feed is undelivered. */
        boolean blocked;
        final Set<Event> queued = Collections.newSetFromMap(new IdentityHashMap<>());

        abstract boolean involves(String key);

        /** Finds events through {@code target}, or as far as the feed can go. */
        abstract void extend(long target);

        void queue(Event event) {
            pending.add(event);
            owner.put(event, this);
            queued.add(event);
        }
    }

    private void addFeed(Feed feed) {
        feeds.add(feed);
    }

    private void discard(Feed feed) {
        feeds.remove(feed);
        for (Event event : new ArrayList<>(feed.queued)) {
            pending.remove(event);
            owner.remove(event);
        }
        feed.queued.clear();
    }

    /**
     * Drops every feed involving an object and its undelivered events.
     *
     * @return the keys of the initial notices that were undelivered
     */
    private Set<String> discardFeedsOf(String key) {
        Set<String> notices = new HashSet<>();
        for (Feed feed : new ArrayList<>(feeds)) {
            if (feed.involves(key)) {
                if (feed instanceof CrossFeed c) {
                    for (Event event : feed.queued) {
                        if (event.initial()) {
                            notices.add(c.noticeKey());
                        }
                    }
                }
                discard(feed);
            }
        }
        return notices;
    }

    /** The first instant the object can be searched to: the end of its prediction, if known. */
    private long searchLimit(ObjectRecord o, long target) {
        if (o.predictionEnd == UNKNOWN) {
            Trajectory tr = o.registration.trajectory();
            long committed = o.registration.committedUntil();
            long limit = Math.min(target, committed);
            if (limit > o.checkedThrough) {
                if (tr.at(limit) instanceof TrajectoryResult.Success) {
                    o.checkedThrough = limit;
                    if (committed != Long.MAX_VALUE && limit == committed) {
                        endPrediction(o, committed, true);
                    }
                } else {
                    long good = o.checkedThrough;
                    long bad = limit;
                    while (bad - good > 1) {
                        long mid = good + ((bad - good) >>> 1);
                        if (tr.at(mid) instanceof TrajectoryResult.Success) {
                            good = mid;
                        } else {
                            bad = mid;
                        }
                    }
                    endPrediction(o, bad, false);
                }
            }
        }
        return o.predictionEnd == UNKNOWN ? target : Math.min(target, o.predictionEnd);
    }

    private void endPrediction(ObjectRecord o, long end, boolean committed) {
        o.predictionEnd = end;
        long now = clock.micros();
        Subject subject = o.subject();
        Trajectory tr = subject.trajectory();
        // At a failure there is no state at the end; report the last one there is.
        long at = committed ? end : end - 1;
        List<SubjectState> states = at >= tr.start()
                ? search.stateOf(subject, at).map(List::of).orElse(List.of()) : List.of();
        Event event = new Event(EventKind.PREDICTION_END, Math.max(end, now),
                List.of(o.key), 0.0, 0.0, states, false);
        o.endFeed.queue(event);
    }

    private final class EndFeed extends Feed {
        final ObjectRecord object;

        EndFeed(ObjectRecord object) {
            this.object = object;
            this.through = object.checkedThrough;
        }

        @Override
        boolean involves(String key) {
            return object.key.equals(key);
        }

        @Override
        void extend(long target) {
            searchLimit(object, target);
            if (object.predictionEnd != UNKNOWN) {
                finished = true;
            }
            through = Math.max(through, object.checkedThrough);
        }
    }

    private final class StructureFeed extends Feed {
        final ObjectRecord object;

        StructureFeed(ObjectRecord object, long now) {
            this.object = object;
            this.through = now - 1;
        }

        @Override
        boolean involves(String key) {
            return object.key.equals(key);
        }

        @Override
        void extend(long target) {
            long limit = searchLimit(object, target);
            Subject subject = object.subject();
            Trajectory tr = subject.trajectory();
            long next = Math.max(through + 1, tr.start());
            while (next <= limit) {
                Segment segment = tr.segment(next);
                EventKind kind = kindOf(segment.cause());
                if (kind != null && segment.start() == next && next > through) {
                    search.stateOf(subject, next).ifPresent(state -> queue(
                            search.singleEvent(kind, subject, segment.start(), 0.0, state)));
                }
                if (segment.end() == Long.MAX_VALUE || segment.end() > limit) {
                    break;
                }
                next = segment.end();
            }
            through = Math.max(through, limit);
            finished = object.predictionEnd != UNKNOWN && through >= object.predictionEnd;
        }

        @SuppressWarnings("deprecation") // another provider may still use REANCHOR
        private EventKind kindOf(Segment.Cause cause) {
            return switch (cause) {
                case BURN_START -> EventKind.BURN_START;
                case BURN_END -> EventKind.BURN_END;
                case PROPELLANT_EXHAUSTED -> EventKind.PROPELLANT_EXHAUSTED;
                case MODEL_CHANGE -> EventKind.SEGMENT_CHANGE;
                case ANCHOR, REANCHOR -> null;
            };
        }
    }

    private final class ApsisFeed extends Feed {
        final ObjectRecord object;

        ApsisFeed(ObjectRecord object, long now) {
            this.object = object;
            this.through = now;
        }

        @Override
        boolean involves(String key) {
            return object.key.equals(key);
        }

        @Override
        void extend(long target) {
            long limit = searchLimit(object, target);
            if (limit > through) {
                for (Event event : search.apsides(object.subject(), through, limit)) {
                    queue(event);
                }
                through = limit;
            }
            finished = object.predictionEnd != UNKNOWN && through >= object.predictionEnd;
        }
    }

    /** What a threshold search is for. */
    private enum Group { ATMOSPHERE, SURFACE, RANGE, IMPACT }

    private final class CrossFeed extends Feed {
        final Group group;
        final ObjectRecord first;
        /** The other object, or null if the other subject is a body. */
        final ObjectRecord second;
        final Subject a;
        final Subject b;
        final double threshold;
        final Watch watch;
        final boolean notice;
        boolean fresh = true;

        CrossFeed(Group group, ObjectRecord first, ObjectRecord second, Subject a, Subject b,
                double threshold, Watch watch, boolean notice, long now) {
            this.group = group;
            this.first = first;
            this.second = second;
            this.a = a;
            this.b = b;
            this.threshold = threshold;
            this.watch = watch;
            this.notice = notice;
            this.through = now;
        }

        @Override
        boolean involves(String key) {
            return a.id().equals(key) || b.id().equals(key);
        }

        String noticeKey() {
            return group + "|" + a.id() + "|" + b.id() + "|"
                    + (group == Group.RANGE ? Double.toString(threshold) : "");
        }

        @Override
        void extend(long target) {
            long cap = searchLimit(first, target);
            if (second != null) {
                cap = Math.min(cap, searchLimit(second, target));
            }
            boolean ended = cap < target;
            if (through >= cap && !fresh) {
                finished = ended;
                return;
            }
            long to = Math.max(through, cap);
            EventSearch.Crossings found = search.crossings(a, b, threshold, through, to);
            if (fresh && notice && found.insideAtStart() && entry() != null) {
                OptionalDouble d = search.distanceAt(a, b, through);
                search.event(entry(), a, b, through, threshold, d.orElse(0.0), true)
                        .ifPresent(this::queue);
            }
            fresh = false;
            for (long t : found.instants()) {
                // Entry or exit is read from the side at the instant, not by alternating: after the
                // smooth range a change may be missing from the list (R10.10).
                double d = search.distanceAt(a, b, t).orElse(Double.NaN);
                EventKind kind = d <= threshold ? entry() : exit();
                if (kind != null && !Double.isNaN(d)) {
                    search.event(kind, a, b, t, threshold, d, false).ifPresent(this::queue);
                }
            }
            through = found.completeThrough();
            switch (found.end()) {
                case FAILURE -> finished = true;
                case WORK_LIMIT -> {
                    blocked = true;
                    double d = search.distanceAt(a, b, through).orElse(0.0);
                    search.event(EventKind.SEARCH_LIMIT, a, b, through, threshold, d, false)
                            .ifPresent(this::queue);
                }
                case COMPLETE -> finished = ended && through >= cap;
            }
        }

        private EventKind entry() {
            return switch (group) {
                case ATMOSPHERE -> EventKind.ATMOSPHERE_ENTRY;
                case SURFACE -> EventKind.SURFACE_CONTACT;
                case RANGE -> EventKind.RANGE_ENTRY;
                case IMPACT -> EventKind.IMPACT_CANDIDATE;
            };
        }

        private EventKind exit() {
            return switch (group) {
                case ATMOSPHERE -> EventKind.ATMOSPHERE_EXIT;
                case RANGE -> EventKind.RANGE_EXIT;
                case SURFACE, IMPACT -> null;
            };
        }
    }

    // ---- creating feeds ----

    /**
     * Makes the feeds of an object that is new or has a new record. {@code notices} holds the
     * notice keys to remake after a replace; null means every notice (a new object).
     */
    private void createFeeds(ObjectRecord o, Set<String> notices) {
        long now = clock.micros();
        o.endFeed = new EndFeed(o);
        addFeed(o.endFeed);
        addFeed(new StructureFeed(o, now));
        if (o.registration.trajectory() instanceof KeplerCoast) {
            addFeed(new ApsisFeed(o, now));
        }
        double radius = o.registration.boundingRadius();
        Subject self = o.subject();
        for (Body body : catalog.bodies()) {
            Subject centre = bodySubjects.get(body.id());
            if (body.atmosphereLimit() != null) {
                addFeed(crossFeed(Group.ATMOSPHERE, o, null, self, centre,
                        body.radius() + body.atmosphereLimit(), null, notices, now));
            }
            addFeed(crossFeed(Group.SURFACE, o, null, self, centre, body.radius() + radius, null,
                    notices, now));
        }
        for (ObjectRecord other : objects.values()) {
            if (other == o) {
                continue;
            }
            Subject theirs = other.subject();
            double sum = radius + other.registration.boundingRadius();
            addFeed(ordered(Group.IMPACT, o, other, sum, null, notices, now));
            for (Watch watch : watches) {
                if (watch.body() == null) {
                    addFeed(ordered(Group.RANGE, o, other, watch.distance(), watch, notices, now));
                }
            }
        }
        for (Watch watch : watches) {
            if (watch.body() != null) {
                addFeed(crossFeed(Group.RANGE, o, null, self, bodySubjects.get(watch.body()),
                        watch.distance(), watch, notices, now));
            }
        }
    }

    private CrossFeed rangeFeed(ObjectRecord o, Subject other, Watch watch, boolean notice) {
        long now = clock.micros();
        if (other.id().length() > 0 && objects.containsKey(other.id())) {
            return ordered(Group.RANGE, o, objects.get(other.id()), watch.distance(), watch,
                    notice ? null : Set.of(), now);
        }
        return crossFeed(Group.RANGE, o, null, o.subject(), other, watch.distance(), watch,
                notice ? null : Set.of(), now);
    }

    /** A feed for two objects, the one with the lesser id first. */
    private CrossFeed ordered(Group group, ObjectRecord x, ObjectRecord y, double threshold,
            Watch watch, Set<String> notices, long now) {
        ObjectRecord first = x.key.compareTo(y.key) <= 0 ? x : y;
        ObjectRecord second = first == x ? y : x;
        return crossFeed(group, first, second, first.subject(), second.subject(), threshold, watch,
                notices, now);
    }

    private CrossFeed crossFeed(Group group, ObjectRecord first, ObjectRecord second, Subject a,
            Subject b, double threshold, Watch watch, Set<String> notices, long now) {
        CrossFeed feed = new CrossFeed(group, first, second, a, b, threshold, watch, true, now);
        boolean wanted = notices == null || notices.contains(feed.noticeKey());
        return wanted ? feed : new CrossFeed(group, first, second, a, b, threshold, watch, false,
                now);
    }
}
