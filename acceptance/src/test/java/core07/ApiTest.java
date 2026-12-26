package core07;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import spacemod.events.Event;
import spacemod.events.EventId;
import spacemod.events.EventKind;
import spacemod.events.EventSchedule;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.events.SubjectState;
import spacemod.frames.AstroState;
import spacemod.trajectory.BodyTrajectories;
import spacemod.trajectory.Bound;
import spacemod.trajectory.KeplerCoast;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/** The public API, event identity and order, immutability, threads and dependencies (R1, R8). */
@Timeout(600)
final class ApiTest {
    private static String signature(Method m) {
        StringBuilder out = new StringBuilder(m.getGenericReturnType().getTypeName()).append(' ')
            .append(m.getName()).append('(');
        for (int i = 0; i < m.getParameterCount(); i++) {
            out.append(i > 0 ? "," : "").append(m.getGenericParameterTypes()[i].getTypeName());
        }
        return simple(out.append(')').toString());
    }

    private static String simple(String s) {
        return s.replaceAll("(?:[a-z][a-z0-9]*\\.)+", "").replace('$', '.');
    }

    private static void hasMethod(Class<?> type, boolean isStatic, String expected) {
        List<String> have = new ArrayList<>();
        for (Method m : type.getMethods()) {
            String s = signature(m);
            have.add(s);
            if (s.equals(expected) && Modifier.isStatic(m.getModifiers()) == isStatic) {
                return;
            }
        }
        throw new AssertionError(type.getName() + " lacks " + expected + "; has " + have);
    }

    private static void record(Class<?> type, String... components) {
        assertTrue(type.isRecord() && Modifier.isPublic(type.getModifiers()), type + " is not a public record");
        assertEquals(List.of(components), Stream.of(type.getRecordComponents())
            .map(c -> simple(c.getGenericType().getTypeName()) + " " + c.getName()).toList(), type.getName());
    }

    private static void constructor(Class<?> type, Class<?>... parameters) throws NoSuchMethodException {
        Constructor<?> c = type.getConstructor(parameters);
        assertNotNull(c);
    }

    @Test
    @SuppressWarnings("deprecation")     // HOP_MICROS
    void trajectoryTypes() throws ReflectiveOperationException {
        assertTrue(Trajectory.class.isInterface());
        hasMethod(Trajectory.class, false, "long start()");
        hasMethod(Trajectory.class, false, "Segment segment(long)");
        hasMethod(Trajectory.class, false, "TrajectoryResult at(long)");
        hasMethod(Trajectory.class, false, "Optional<Bound> bound(long,long)");
        record(Segment.class, "long start", "long end", "String body", "double mu", "String model",
            "boolean warpEligible", "Segment.Cause cause");
        assertEquals(List.of("ANCHOR", "REANCHOR", "BURN_START", "BURN_END", "PROPELLANT_EXHAUSTED",
            "MODEL_CHANGE"), Stream.of(Segment.Cause.values()).map(Enum::name).toList());
        record(Bound.class, "double minDistance", "double maxDistance", "double otherAcceleration",
            "double error");
        assertTrue(TrajectoryResult.class.isSealed());
        record(TrajectoryResult.Success.class, "AstroState state", "OptionalDouble propellant",
            "boolean accuracyGuaranteed");
        record(TrajectoryResult.Failure.class, "String reason");
        for (Class<?> c : List.of(KeplerCoast.class, PoweredTrajectory.class)) {
            assertTrue(Modifier.isFinal(c.getModifiers()) && Trajectory.class.isAssignableFrom(c), c.getName());
        }
        assertTrue(Modifier.isFinal(BodyTrajectories.class.getModifiers()));
        assertEquals(0, BodyTrajectories.class.getConstructors().length, "static methods only");
        assertEquals(2_592_000_000_000L, KeplerCoast.HOP_MICROS);
        assertEquals("spacemod:kepler-coast", KeplerCoast.MODEL);
        assertEquals("spacemod:powered-flight", PoweredTrajectory.MODEL);
        assertEquals("spacemod:body-rails", BodyTrajectories.RAILS_MODEL);
        assertEquals("spacemod:body-centre", BodyTrajectories.CENTRE_MODEL);
        constructor(KeplerCoast.class, spacemod.bodies.BodyCatalog.class, AstroState.class, boolean.class);
        constructor(PoweredTrajectory.class, spacemod.bodies.BodyCatalog.class, String.class,
            spacemod.flight.Propulsion.class, spacemod.flight.FlightState.class, List.class, boolean.class);
        hasMethod(KeplerCoast.class, false, "AstroState anchor()");
        hasMethod(BodyTrajectories.class, true, "Trajectory of(BodyCatalog,String)");
        hasMethod(BodyTrajectories.class, true, "Trajectory centreOf(BodyCatalog,String)");
    }

    @Test
    void eventTypes() throws ReflectiveOperationException {
        record(SubjectState.class, "AstroState state", "boolean accuracyGuaranteed", "long revision");
        record(Event.class, "EventKind kind", "long instant", "List<String> subjects", "double parameter",
            "double value", "List<SubjectState> states", "boolean initial");
        record(EventId.class, "EventKind kind", "List<String> subjects", "double parameter",
            "List<Long> revisions", "long instant");
        record(Subject.class, "String id", "Trajectory trajectory", "long revision");
        hasMethod(Event.class, false, "EventId id()");
        hasMethod(Subject.class, true, "Subject object(UUID,Trajectory)");
        hasMethod(Subject.class, true, "Subject body(BodyCatalog,String)");
        record(EventSearch.Limits.class, "long maxEvaluations");
        record(EventSearch.Crossings.class, "boolean insideAtStart", "List<Long> instants",
            "long completeThrough", "EventSearch.End end", "long evaluations");
        record(EventSearch.Extremum.class, "Optional<Event> event", "double effectiveTolerance",
            "long completeThrough", "EventSearch.End end", "long evaluations");
        assertEquals(List.of("COMPLETE", "FAILURE", "WORK_LIMIT"),
            Stream.of(EventSearch.End.values()).map(Enum::name).toList());
        constructor(EventSearch.class, spacemod.bodies.BodyCatalog.class);
        constructor(EventSearch.class, spacemod.bodies.BodyCatalog.class, EventSearch.Limits.class);
        hasMethod(EventSearch.class, false, "EventSearch.Crossings crossings(Subject,Subject,double,long,long)");
        hasMethod(EventSearch.class, false,
            "EventSearch.Extremum extremum(Subject,Subject,boolean,long,long,double)");
        hasMethod(EventSearch.class, false, "List<Event> apsides(Subject,long,long)");
        record(EventSchedule.Settings.class, "long horizonMicros", "EventSearch.Limits limits");
        record(EventSchedule.Registration.class, "Trajectory trajectory", "double boundingRadius",
            "long committedUntil");
        record(EventSchedule.Watch.class, "String body", "double distance");
        record(EventSchedule.Delivery.class, "long reached", "List<Event> events");
        constructor(EventSchedule.class, spacemod.bodies.BodyCatalog.class, spacemod.time.UniverseClock.class,
            EventSchedule.Settings.class);
        assertEquals(Long.MAX_VALUE,
            new EventSchedule.Registration(Paths.still(1, 0, 0), 1).committedUntil());
        for (String m : new String[] {"long now()", "void add(UUID,EventSchedule.Registration)",
            "void replace(UUID,EventSchedule.Registration)", "void remove(UUID)", "void watch(EventSchedule.Watch)",
            "void unwatch(EventSchedule.Watch)", "EventSchedule.Delivery advance(long)", "List<Event> upcoming()",
            "long predictedThrough()", "boolean isCurrent(Event)", "Trajectory trajectory(UUID)",
            "long revision(UUID)", "long predictableUntil(UUID)"}) {
            hasMethod(EventSchedule.class, false, m);
        }
    }

    private static Event event(EventKind kind, long instant, List<String> subjects, double parameter) {
        return new Event(kind, instant, subjects, parameter, 0, List.of(), false);
    }

    @Test
    void order() {
        List<Event> sorted = List.of(
            event(EventKind.SEARCH_LIMIT, 1, List.of("z"), 9),
            event(EventKind.SEGMENT_CHANGE, 2, List.of("z"), 0),
            event(EventKind.BURN_START, 2, List.of("a"), 0),
            event(EventKind.RANGE_ENTRY, 2, List.of("a", "b"), 5),
            event(EventKind.RANGE_ENTRY, 2, List.of("a", "b"), 7),
            event(EventKind.RANGE_ENTRY, 2, List.of("a", "c"), 1),
            event(EventKind.RANGE_ENTRY, 2, List.of("b", "a"), 0),
            event(EventKind.RANGE_EXIT, 2, List.of("a", "b"), 0),
            event(EventKind.PERIAPSIS, 3, List.of("a", "b"), 0));
        for (int i = 0; i < sorted.size(); i++) {
            for (int j = 0; j < sorted.size(); j++) {
                assertEquals(Integer.signum(Integer.compare(i, j)),
                    Integer.signum(Event.ORDER.compare(sorted.get(i), sorted.get(j))), i + " against " + j);
            }
        }
    }

    @Test
    void identity() {
        AstroState s = new AstroState(K.EARTH, 5, K.sv(1, 0, 0, 0, 0, 0));
        Event a = new Event(EventKind.RANGE_ENTRY, 5, List.of("a", "b"), 2, 1.5,
            List.of(new SubjectState(s, true, 3), new SubjectState(s, false, 4)), false);
        assertEquals(new EventId(EventKind.RANGE_ENTRY, List.of("a", "b"), 2, List.of(3L, 4L), 5), a.id());
        Event sameEvent = new Event(EventKind.RANGE_ENTRY, 5, List.of("a", "b"), 2, 1.25,
            List.of(new SubjectState(s, false, 3), new SubjectState(s, true, 4)), true);
        assertEquals(a.id(), sameEvent.id());
        assertEquals(K.uuid(7).toString(), Subject.object(K.uuid(7), Paths.still(1, 0, 0)).id());
        assertEquals(0, Subject.object(K.uuid(7), Paths.still(1, 0, 0)).revision());
    }

    /** True if the list cannot be changed by the holder, or the change does not reach the record. */
    private static <T> void unchangeable(List<T> list, java.util.function.Supplier<List<T>> again, T extra) {
        List<T> before = new ArrayList<>(list);
        try {
            list.add(extra);
        } catch (UnsupportedOperationException expected) {
            return;
        }
        assertEquals(before, again.get(), "a record's list was changed from outside");
    }

    @Test
    void recordsAreImmutable() {
        List<String> subjects = new ArrayList<>(List.of("a"));
        Event e = event(EventKind.BURN_END, 4, subjects, 0);
        subjects.add("b");
        assertEquals(List.of("a"), e.subjects());
        unchangeable(e.subjects(), e::subjects, "c");
        EventSearch.Crossings c = K.search().crossings(K.object(1, Paths.linear(0, -100, 0, 0, 10, 0, 0)),
            K.centre(K.EARTH), 5, 0, 30 * K.S);
        unchangeable(c.instants(), c::instants, 1L);
        World.Run run = new World.Run(0);
        run.schedule.add(K.uuid(1), new EventSchedule.Registration(Paths.still(K.R_EARTH, 0, 0), 1));
        List<Event> upcoming = run.schedule.upcoming();
        int size = upcoming.size();
        try {
            upcoming.clear();
        } catch (UnsupportedOperationException expected) {
            size = upcoming.size();
        }
        assertEquals(size, run.schedule.upcoming().size(), "upcoming() exposes the schedule's list");
    }

    @Test
    void searchesAndTrajectoriesMayBeShared() {
        EventSearch search = K.search();
        Subject a = K.object(1, K.coast(K.EARTH, 0, ScheduleTest.low()));
        FlightFixture f = new FlightFixture();
        Subject b = K.object(2, f.trajectory());
        Subject earth = K.centre(K.EARTH);
        var one = search.crossings(a, earth, K.ATMOSPHERE, 0, K.DAY / 4);
        var two = search.crossings(a, b, 2e6, 0, K.DAY / 4);
        var three = search.extremum(b, earth, true, 0, K.DAY / 8, 1e-3);
        var four = search.apsides(a, 0, K.DAY);
        java.util.stream.IntStream.range(0, 48).parallel().forEach(i -> {
            switch (i % 4) {
                case 0 -> assertEquals(one, search.crossings(a, earth, K.ATMOSPHERE, 0, K.DAY / 4));
                case 1 -> assertEquals(two, search.crossings(a, b, 2e6, 0, K.DAY / 4));
                case 2 -> assertEquals(three, search.extremum(b, earth, true, 0, K.DAY / 8, 1e-3));
                default -> assertEquals(four, search.apsides(a, 0, K.DAY));
            }
        });
    }

    private static final class FlightFixture {
        Trajectory trajectory() {
            return new PoweredTrajectory(K.CATALOG, K.EARTH, new spacemod.flight.Propulsion(1000, 5000, 3000),
                new spacemod.flight.FlightState(0, K.elements(K.MU_EARTH, 7.5e6, 0.01, 1, 0.3, 0, 0), 400),
                List.of(new spacemod.flight.Burn(100 * K.S, 300 * K.S, 1, K.v(0, 1, 0), K.v(0, 0, 0))), false);
        }
    }

    @Test
    void newPackagesDependOnlyOnTheJdkAndCore() throws IOException, URISyntaxException {
        Path root = Path.of(Event.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        List<byte[]> classes = new ArrayList<>();
        if (Files.isDirectory(root)) {
            for (String pkg : new String[] {"spacemod/events", "spacemod/trajectory"}) {
                try (Stream<Path> files = Files.walk(root.resolve(pkg))) {
                    for (Path p : files.filter(x -> x.toString().endsWith(".class")).toList()) {
                        classes.add(Files.readAllBytes(p));
                    }
                }
            }
        } else {
            try (java.util.jar.JarFile jar = new java.util.jar.JarFile(root.toFile())) {
                for (var entry : jar.stream().filter(x -> x.getName().endsWith(".class")
                    && (x.getName().startsWith("spacemod/events/")
                        || x.getName().startsWith("spacemod/trajectory/"))).toList()) {
                    try (InputStream in = jar.getInputStream(entry)) {
                        classes.add(in.readAllBytes());
                    }
                }
            }
        }
        assertTrue(classes.size() > 5);
        Pattern reference = Pattern.compile("(?<![\\w/])(net|com|org|io)/[a-z][\\w]*/[\\w/$]+");
        for (byte[] bytes : classes) {
            Matcher m = reference.matcher(new String(bytes, StandardCharsets.ISO_8859_1));
            while (m.find()) {
                throw new AssertionError("reference outside the JDK and core: " + m.group());
            }
        }
    }
}
