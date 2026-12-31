package core08;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** What all tests share: the bodies, seeds, vectors in doubles, and the bookkeeping of failures. */
final class T {
    static final BodyCatalog CATALOG = new BodyCatalog();
    static final String EARTH = BodyCatalog.EARTH;
    static final String MOON = BodyCatalog.MOON;
    static final String SUN = BodyCatalog.SUN;
    static final String[] BODIES = {EARTH, MOON, SUN};
    static final long S = 1_000_000L;
    static final long HOUR = 3600 * S;
    static final long DAY = 24 * HOUR;

    /** The engines of the spec. */
    static final Propulsion SMALL = new Propulsion(1000, 20000, 3000);
    static final double SMALL_PROPELLANT = 200;
    static final Propulsion LARGE = new Propulsion(5000, 200000, 3400);
    static final double LARGE_PROPELLANT = 15000;

    private T() {}

    static double mu(String body) {
        return CATALOG.body(body).mu();
    }

    static double radius(String body) {
        return CATALOG.body(body).radius();
    }

    static Random rng(String name, long i) {
        long seed = Long.getLong("core08.seed", 8);
        return new Random(seed * 1_000_003 + name.hashCode() * 31L + i * 7_919L);
    }

    /** {@code n} at full effort; the build runs a tenth of the samples. */
    static int count(int n) {
        return (int) Math.max(1, Math.ceil(n * Double.parseDouble(System.getProperty("core08.effort", "0.1"))));
    }

    static void parallel(int n, IntConsumer body) {
        IntStream.range(0, n).parallel().forEach(body);
    }

    static double log(Random g, double lo, double hi) {
        return Math.min(hi, Math.max(lo, lo * Math.exp(g.nextDouble() * Math.log(hi / lo))));
    }

    /** Evenly in the logarithm, but one time in three within a thousandth of a limit. */
    static double spread(Random g, double lo, double hi) {
        if (!(lo < hi)) {
            return lo;
        }
        return switch (g.nextInt(6)) {
            case 0 -> Math.min(hi, lo * (1 + 1e-3 * g.nextDouble()));
            case 1 -> Math.max(lo, hi * (1 - 1e-3 * g.nextDouble()));
            default -> log(g, lo, hi);
        };
    }

    // Vectors

    static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    static StateVector state(double x, double y, double z, double vx, double vy, double vz) {
        return new StateVector(v(x, y, z), v(vx, vy, vz));
    }

    static Vector3 unit(Vector3 a) {
        return a.scale(1 / a.norm());
    }

    static Vector3 randomUnit(Random g) {
        while (true) {
            Vector3 a = v(g.nextGaussian(), g.nextGaussian(), g.nextGaussian());
            if (a.norm() > 1e-3) {
                return unit(a);
            }
        }
    }

    /** A random unit vector perpendicular to {@code a}. */
    static Vector3 randomAcross(Random g, Vector3 a) {
        return unit(unit(a).cross(randomUnit(g)));
    }

    /** {@code a} turned about the unit vector {@code k}. */
    static Vector3 turn(Vector3 a, Vector3 k, double angle) {
        double c = Math.cos(angle);
        return a.scale(c).plus(k.cross(a).scale(Math.sin(angle))).plus(k.scale(k.dot(a) * (1 - c)));
    }

    static double distance(Vector3 a, Vector3 b) {
        return a.minus(b).norm();
    }

    static AstroState astro(String body, long t, StateVector s) {
        return new AstroState(body, t, s);
    }

    static FlightState flight(long t, StateVector s, double propellant) {
        return new FlightState(t, s, propellant);
    }

    static boolean same(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }

    static boolean same(Vector3 a, Vector3 b) {
        return same(a.x(), b.x()) && same(a.y(), b.y()) && same(a.z(), b.z());
    }

    static boolean same(StateVector a, StateVector b) {
        return same(a.position(), b.position()) && same(a.velocity(), b.velocity());
    }

    /** Collects failures; the message shows the first few. */
    static final class Failures {
        private final List<String> first = new ArrayList<>();
        private long count;

        synchronized void add(String message) {
            if (count++ < 12) {
                first.add(message);
            }
        }

        void require(boolean ok, java.util.function.Supplier<String> message) {
            if (!ok) {
                add(message.get());
            }
        }

        synchronized long count() {
            return count;
        }

        synchronized void check(String what) {
            if (count > 0) {
                fail(what + ": " + count + " failures, the first:\n  " + String.join("\n  ", first));
            }
        }
    }

    /** The largest value seen of some quantity, and where. */
    static final class Worst {
        private final String name;
        private double most = Double.NEGATIVE_INFINITY;
        private String where = "";
        private long count;

        Worst(String name) {
            this.name = name;
        }

        synchronized void add(double value, java.util.function.Supplier<String> at) {
            count++;
            if (value > most || Double.isNaN(value)) {
                most = value;
                where = at.get();
            }
        }

        synchronized double most() {
            return most;
        }

        @Override
        public synchronized String toString() {
            return name + ": " + most + " in " + count + (count == 0 ? "" : ", at " + where);
        }
    }

    static void report(String name, String text) {
        try {
            Path dir = Path.of(System.getProperty("core08.reportDir",
                System.getProperty("acceptance.reportDir", "build/reports") + "/core08"));
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(name), text.endsWith("\n") ? text : text + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
