package core13;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/**
 * R4 as CR-3 has it: nothing that outlives a call can be changed in a way that changes a
 * propagation result.
 *
 * <p>In a copy of the engine loaded for this test alone, everything reachable from the static
 * fields of package spacemod.orbit and from a KeplerPropagator is visited. Whatever can be written
 * without reassigning a final field (an array's elements, a field that is not final, the contents
 * of an atomic, a collection or a map) is written, a set of spans is propagated again, and the old
 * value is put back. A result that differs is a violation. What was written without any result
 * changing is listed in build/reports/core13/long-lived.txt for the evaluation to judge.
 */
class LongLivedStateTest {
    private static final long LIMIT_SECONDS = 30;

    /** Something that can be written: each run of {@code writes} changes it, {@code restore} undoes that. */
    private record Slot(String root, String path, List<Runnable> writes, Runnable restore) {}

    private final Map<Object, Boolean> seen = new IdentityHashMap<>();
    private final List<Slot> slots = new ArrayList<>();
    private final List<String> unknown = new ArrayList<>();

    @Test
    void nothingThatOutlivesACallChangesAResult() throws Exception {
        List<String> violations = new ArrayList<>();
        List<String> harmless = new ArrayList<>();
        try (var loader = new URLClassLoader(new URL[] {FinalFieldsTest.engine().toUri().toURL()},
                ClassLoader.getPlatformClassLoader())) {
            var engine = new Engine(loader);
            List<String> want;
            try {
                want = results(engine);
            } catch (TimeoutException e) {
                throw new AssertionError("the unchanged engine needs over " + LIMIT_SECONDS + " s for these spans", e);
            }
            assertEquals(want, results(engine), "results differ between two runs without any change");
            assertTrue(want.stream().filter(s -> s.startsWith("Success")).count() > 1000
                && want.stream().filter(s -> s.startsWith("Failure")).count() > 100, "suite defect: few results");

            for (String name : FinalFieldsTest.classNames()) {
                Class<?> type = Class.forName("spacemod.orbit." + name, true, loader);
                for (Field f : type.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) && !f.isSynthetic()) {
                        f.setAccessible(true);
                        String root = name + "." + f.getName();
                        if (!Modifier.isFinal(f.getModifiers())) {
                            field(root, root, f, null);
                        }
                        visit(root, root, f.get(null));
                    }
                }
            }
            visit("a KeplerPropagator", "KeplerPropagator", engine.propagator);

            // One violation per field is enough, and it keeps abandoned calls few.
            Map<String, String> first = new TreeMap<>();
            Map<String, Integer> quiet = new TreeMap<>();
            for (Slot slot : slots) {
                if (first.containsKey(slot.root)) {
                    continue;
                }
                String change = change(slot, engine, want);
                if (change == null) {
                    quiet.merge(slot.root, 1, Integer::sum);
                } else {
                    first.put(slot.root, change);
                }
            }
            first.forEach((root, change) -> violations.add(change));
            quiet.forEach((root, n) -> harmless.add(root + ": " + n + " places written, no result changed"
                + (first.containsKey(root) ? " (others did)" : "")));
            assertEquals(want, results(engine), "suite defect: the old values were not put back");
        }
        Path report = Path.of("build/reports/core13/long-lived.txt");
        Files.createDirectories(report.getParent());
        List<String> lines = new ArrayList<>(List.of("changes a result:"));
        lines.addAll(violations);
        lines.add("changed no result, to be judged:");
        lines.addAll(harmless);
        lines.add("not understood by the suite:");
        lines.addAll(unknown);
        Files.write(report, lines);
        assertTrue(violations.isEmpty(), "outlives a call, can be written and changes results: " + violations);
        assertTrue(unknown.isEmpty(), "outlives a call and may be writable, to be judged by hand: " + unknown);
    }

    /** Every result, in a pool of its own: a call that never ends must not hold the one other tests share. */
    private static List<String> results(Engine engine) throws Exception {
        var pool = new ForkJoinPool();
        try {
            return pool.submit(engine::results).get(LIMIT_SECONDS, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    /** What happened when the slot was written, or null if no result changed. */
    private static String change(Slot slot, Engine engine, List<String> want) throws Exception {
        for (int i = 0; i < slot.writes.size(); i++) {
            slot.writes.get(i).run();
            try {
                List<String> got = results(engine);
                for (int k = 0; k < want.size(); k++) {
                    if (!want.get(k).equals(got.get(k))) {
                        return slot.path + " (write " + (i + 1) + ", span " + k + ")";
                    }
                }
            } catch (TimeoutException e) {
                return slot.path + " (write " + (i + 1) + ": still running after " + LIMIT_SECONDS + " s)";
            } finally {
                slot.restore.run();
            }
        }
        return null;
    }

    private void visit(String root, String path, Object o) throws IllegalAccessException {
        if (o == null || o instanceof String || o instanceof Boolean || o instanceof Character || o instanceof Byte
                || o instanceof Short || o instanceof Integer || o instanceof Long || o instanceof Float
                || o instanceof Double || o instanceof BigDecimal || o instanceof BigInteger
                || o instanceof MathContext || o instanceof Class || seen.put(o, true) != null) {
            return;
        }
        Class<?> type = o.getClass();
        if (type.isArray()) {
            for (int i = 0; i < Array.getLength(o); i++) {
                int at = i;
                Object old = Array.get(o, i);
                List<Runnable> writes = new ArrayList<>();
                for (Object value : others(type.getComponentType(), old)) {
                    writes.add(() -> Array.set(o, at, value));
                }
                slots.add(new Slot(root, path + "[" + i + "]", writes, () -> Array.set(o, at, old)));
                visit(root, path + "[" + i + "]", old);
            }
        } else if (o instanceof AtomicLong a) {
            long old = a.get();
            slots.add(new Slot(root, path, List.of(() -> a.set(old + 1), () -> a.set(-old - 1),
                () -> a.set(Long.MAX_VALUE)), () -> a.set(old)));
        } else if (o instanceof AtomicInteger a) {
            int old = a.get();
            slots.add(new Slot(root, path, List.of(() -> a.set(old + 1), () -> a.set(-old - 1),
                () -> a.set(Integer.MAX_VALUE)), () -> a.set(old)));
        } else if (o instanceof AtomicBoolean a) {
            boolean old = a.get();
            slots.add(new Slot(root, path, List.of(() -> a.set(!old)), () -> a.set(old)));
        } else if (o instanceof Collection<?> c) {
            for (Object x : c) {
                visit(root, path + "{}", x);
            }
            collection(root, path, c);
        } else if (o instanceof Map<?, ?> m) {
            for (var e : m.entrySet()) {
                visit(root, path + "{key}", e.getKey());
                visit(root, path + "{" + e.getKey() + "}", e.getValue());
            }
            map(root, path, m);
        } else if (type.getName().startsWith("spacemod.")) {
            for (Class<?> t = type; t != null && t.getName().startsWith("spacemod."); t = t.getSuperclass()) {
                for (Field f : t.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) {
                        continue;
                    }
                    f.setAccessible(true);
                    if (!Modifier.isFinal(f.getModifiers())) {
                        field(root, path + "." + f.getName(), f, o);
                    }
                    visit(root, path + "." + f.getName(), f.get(o));
                }
            }
        } else if (!(o instanceof Enum)) {
            unknown.add(path + " (" + type.getName() + ")");
        }
    }

    private void field(String root, String path, Field f, Object owner) throws IllegalAccessException {
        Object old = f.get(owner);
        List<Runnable> writes = new ArrayList<>();
        for (Object value : others(f.getType(), old)) {
            writes.add(() -> set(f, owner, value));
        }
        slots.add(new Slot(root, path, writes, () -> set(f, owner, old)));
    }

    private static void set(Field f, Object owner, Object value) {
        try {
            f.set(owner, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private void collection(String root, String path, Collection<?> c) {
        List<Object> old = new ArrayList<>(c);
        if (clears(c::clear)) {
            ((Collection<Object>) c).addAll(old);
            slots.add(new Slot(root, path, List.of(c::clear), () -> ((Collection<Object>) c).addAll(old)));
        }
    }

    @SuppressWarnings("unchecked")
    private void map(String root, String path, Map<?, ?> m) {
        Map<Object, Object> old = new IdentityHashMap<>(m);
        if (clears(m::clear)) {
            ((Map<Object, Object>) m).putAll(old);
            slots.add(new Slot(root, path, List.of(m::clear), () -> ((Map<Object, Object>) m).putAll(old)));
        }
    }

    private static boolean clears(Runnable clear) {
        try {
            clear.run();
            return true;
        } catch (UnsupportedOperationException e) {
            return false;
        }
    }

    /** Values to write in place of {@code old}: a slight change first, then gross ones. */
    private static List<Object> others(Class<?> type, Object old) {
        if (type == double.class) {
            double x = (Double) old;
            return List.of(x * 1.001, 2 * x + 1, -x, 0.0);
        } else if (type == float.class) {
            float x = (Float) old;
            return List.of(x * 1.001f, 2 * x + 1, -x, 0f);
        } else if (type == int.class) {
            int x = (Integer) old;
            return List.of(x + 1, 2 * x + 1, -x, 0);
        } else if (type == long.class) {
            long x = (Long) old;
            return List.of(x + 1, 2 * x + 1, -x, 0L);
        } else if (type == short.class) {
            return List.of((short) ((Short) old + 1), (short) 0);
        } else if (type == byte.class) {
            return List.of((byte) ((Byte) old + 1), (byte) 0);
        } else if (type == char.class) {
            return List.of((char) ((Character) old + 1), (char) 0);
        } else if (type == boolean.class) {
            return List.of(!(Boolean) old);
        }
        return old == null ? List.of() : Arrays.asList((Object) null);
    }

    /** The engine of one class loader, called through its public interface. */
    private static final class Engine {
        private record Call(Object propagator, Object state, double mu, double dt) {}

        final Object propagator;
        private final Method propagate;
        private final Method exact;
        private final List<Call> calls = new ArrayList<>();

        Engine(ClassLoader loader) throws Exception {
            Class<?> settings = Class.forName("spacemod.orbit.SolverSettings", true, loader);
            Class<?> kepler = Class.forName("spacemod.orbit.KeplerPropagator", true, loader);
            Class<?> state = Class.forName("spacemod.orbit.StateVector", true, loader);
            Constructor<?> vector = Class.forName("spacemod.orbit.Vector3", true, loader)
                .getConstructor(double.class, double.class, double.class);
            propagate = kepler.getMethod("propagate", state, double.class, double.class);
            exact = Class.forName("spacemod.motion.ExactPropagation", true, loader)
                .getMethod("propagate", state, double.class, long.class);
            propagator = kepler.getConstructor().newInstance();
            List<Cases.Case> cases = new ArrayList<>(Cases.load("accuracy.csv"));
            List<Cases.Case> rule = Cases.load("rule.csv");
            for (int i = 0; i < rule.size(); i += 10) {
                cases.add(rule.get(i));
            }
            for (Cases.Case c : cases) {
                Object from = state.getConstructor(vector.getDeclaringClass(), vector.getDeclaringClass())
                    .newInstance(vector.newInstance(c.r0()[0], c.r0()[1], c.r0()[2]),
                        vector.newInstance(c.v0()[0], c.v0()[1], c.v0()[2]));
                Object with = c.fraction() == 1e-6 ? propagator
                    : kepler.getConstructor(settings).newInstance(settings
                        .getConstructor(int.class, double.class, double.class).newInstance(64, 0x1p-51, c.fraction()));
                calls.add(new Call(with, from, c.mu(), c.dt()));
            }
        }

        /** Every result in full; an exception counts as a result. */
        List<String> results() {
            return calls.parallelStream().map(c -> call(propagate, c.propagator, c.state, c.mu, c.dt)
                + call(exact, null, c.state, c.mu, Math.round(c.dt * 1e6))).toList();
        }

        private static String call(Method method, Object on, Object... with) {
            try {
                return method.invoke(on, with).toString();
            } catch (InvocationTargetException e) {
                return "threw " + e.getCause().getClass().getName();
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
