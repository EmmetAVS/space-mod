package spacemod.motion;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.LongFunction;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.flight.Burn;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.orbit.PropagationResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/**
 * CORE-11 R3 over every row of its table, sampled. S1 is the second difference of position over
 * three neighbouring microseconds; S2 is the excess of the departure from {@code p(s) + v(s) τ}
 * over {@code A τ² / 2}. Both are read in units of {@code ε × distance} and must not exceed K.
 */
@SuppressWarnings("deprecation") // the former 30-day hops
class SmoothnessTest {
    private static final double EPS = 0x1p-53;
    private static final double K = 2048;
    private static final long HOP = HopCoast.HOP_MICROS;
    private static final long DAY = 86_400_000_000L;
    private static final double MU_EARTH = 3.98600435507e14;
    private static final double MU_MOON = 4.902800118e12;
    private static final double MU_SUN = 1.3271244e20;
    /** μ and mean radius. */
    private static final double[][] BODIES = {
        {MU_EARTH, 6_371_008.8}, {MU_MOON, 1_737_400}, {MU_SUN, 695_700_000}};
    private static final long[] DELTAS =
            {1, 2, 3, 5, 10, 30, 100, 300, 1000, 3000, 10_000, 100_000, 1_000_000, 10_000_000,
                600_000_000L, 40_000_000_000L};

    /** A sample of one path: the state, and the largest thrust acceleration up to it. */
    private record Point(StateVector state, double thrust, boolean guaranteed) {}

    /** The worst readings of one family of cases. */
    private static final class Worst {
        double s1;
        double s2;
        long samples;
        String s1At = "";
        String s2At = "";
    }

    private final Map<String, Worst> families = new LinkedHashMap<>();
    private final Random random = new Random(20261221);

    private Worst worst(String family) {
        return families.computeIfAbsent(family, f -> new Worst());
    }

    private void report() {
        List<String> over = new ArrayList<>();
        families.forEach((name, w) -> {
            String line = String.format("%-28s n=%8d S1=%7.1f S2=%7.1f", name, w.samples, w.s1, w.s2);
            System.out.println(line);
            if (w.s1 > K || w.s2 > K) {
                over.add(line + " S1 at " + w.s1At + " S2 at " + w.s2At);
            }
            assertTrue(w.samples > 0, name + " sampled nothing");
        });
        assertTrue(over.isEmpty(), () -> String.join("\n", over));
    }

    /**
     * Reads S1 at {@code t}, and S2 between {@code t} and an instant of the closed range
     * {@code [first, last]} on the same interval.
     */
    private void sample(String family, LongFunction<Point> path, double mu, double radius, long t,
            long first, long last, String what) {
        Point before = path.apply(t - 1);
        Point here = path.apply(t);
        Point after = path.apply(t + 1);
        if (before == null || here == null || after == null) {
            return;
        }
        Vector3 p = here.state().position();
        double d = p.norm();
        if (!(d >= radius / 2 && before.state().position().norm() >= radius / 2
                && after.state().position().norm() >= radius / 2)) {
            return;
        }
        Worst w = worst(family);
        w.samples++;
        double s1 = after.state().position().minus(p)
                .minus(p.minus(before.state().position())).norm() / (EPS * d);
        if (s1 > w.s1) {
            w.s1 = s1;
            w.s1At = what + " t=" + t;
        }
        long delta = DELTAS[random.nextInt(DELTAS.length)];
        long u = random.nextBoolean() ? t + delta : t - delta;
        if (u < first || u > last || t < first || t > last) {
            return;
        }
        Point other = path.apply(u);
        if (other == null || other.state().position().norm() < radius / 2) {
            return;
        }
        double far = Math.max(d, other.state().position().norm());
        double near = Math.min(d, other.state().position().norm());
        // The closest approach between the two instants, from the two-body motion through s = t.
        if (ExactPropagation.propagate(here.state(), mu, u - t)
                instanceof PropagationResult.Success span) {
            near = Math.min(near, span.diagnostics().minimumDistanceInSpan());
        }
        if (near < radius / 2) {
            return;
        }
        double tau = (u - t) / 1e6;
        double acceleration = mu / (near * near) + Math.max(here.thrust(), other.thrust());
        double excess = other.state().position().minus(p).minus(here.state().velocity().scale(tau))
                .norm() - acceleration * tau * tau / 2;
        double s2 = excess / (EPS * far);
        if (s2 > w.s2) {
            w.s2 = s2;
            w.s2At = what + " s=" + t + " t=" + u;
        }
    }

    private static Point point(PropagationResult result) {
        return result instanceof PropagationResult.Success s
                ? new Point(s.state(), 0, s.diagnostics().accuracyGuaranteed()) : null;
    }

    private static LongFunction<Point> exact(StateVector from, double mu) {
        return t -> {
            Point point = point(ExactPropagation.propagate(from, mu, t));
            return point != null && point.guaranteed() ? point : null;
        };
    }

    private static LongFunction<Point> hops(StateVector from, double mu) {
        AstroState anchor = new AstroState("body", 0, from);
        return t -> HopCoast.stateAt(anchor, mu, t) instanceof CoastResult.Success s
                && s.accuracyGuaranteed() ? new Point(s.state().state(), 0, true) : null;
    }

    // ---- states ----

    private double logUniform(double low, double high) {
        return low * Math.pow(high / low, random.nextDouble());
    }

    private Vector3 unit() {
        Vector3 v = new Vector3(random.nextGaussian(), random.nextGaussian(),
                random.nextGaussian());
        return v.scale(1 / v.norm());
    }

    private StateVector conic(double mu, double periapsis, double e, double nu) {
        Vector3 x = unit();
        Vector3 other = unit();
        Vector3 y = other.minus(x.scale(x.dot(other)));
        y = y.scale(1 / y.norm());
        double semiLatus = periapsis * (1 + e);
        double r = semiLatus / (1 + e * Math.cos(nu));
        double speed = Math.sqrt(mu / semiLatus);
        return new StateVector(x.scale(r * Math.cos(nu)).plus(y.scale(r * Math.sin(nu))),
                x.scale(-speed * Math.sin(nu)).plus(y.scale(speed * (e + Math.cos(nu)))));
    }

    private double eccentricity(int kind) {
        return switch (kind) {
            case 0 -> random.nextBoolean() ? 0 : logUniform(1e-9, 0.05);
            case 1 -> 0.05 + 0.94 * random.nextDouble();
            case 2 -> random.nextInt(5) == 0 ? 1
                    : 1 + (random.nextBoolean() ? 1 : -1) * logUniform(1e-14, 1e-2);
            default -> 1.01 + 8.9 * random.nextDouble();
        };
    }

    private static final String[] KINDS =
            {"low", "eccentric", "near-parabolic", "hyperbolic"};
    private static final String[] NAMES = {"Earth", "Moon", "Sun"};

    private long instant(int i) {
        return switch (i % 4) {
            case 0 -> 2 + (long) (random.nextDouble() * (HOP - 4));
            case 1 -> HOP - 2 - (long) (random.nextDouble() * DAY);
            case 2 -> 2 + (long) logUniform(1, DAY);
            default -> 2 + (long) (random.nextDouble() * DAY / 4);
        };
    }

    // ---- sweeps ----

    private void coasts(int orbits, int instants) {
        for (int b = 0; b < 3; b++) {
            double mu = BODIES[b][0];
            double radius = BODIES[b][1];
            for (int kind = 0; kind < 4; kind++) {
                String family = NAMES[b] + " " + KINDS[kind];
                for (int k = 0; k < orbits; k++) {
                    double e = eccentricity(kind);
                    double periapsis = radius * logUniform(0.5, b == 2 ? 2000 : 30);
                    double limit = e < 1 ? Math.PI : 0.9 * Math.acos(-1 / e);
                    double nu = (2 * random.nextDouble() - 1) * limit;
                    StateVector start = conic(mu, periapsis, e, nu);
                    LongFunction<Point> path = exact(start, mu);
                    for (int i = 0; i < instants; i++) {
                        sample(family, path, mu, radius, instant(i), 0, HOP,
                                "e=" + e + " nu=" + nu + " rp=" + periapsis);
                    }
                }
            }
        }
    }

    /** The first instant of the hop at which {@code past} holds, taken as monotone up to it. */
    private static long first(LongFunction<Point> path, java.util.function.Predicate<Point> past) {
        long low = 0;
        long high = HOP;
        while (high - low > 1) {
            long middle = (low + high) / 2;
            Point point = path.apply(middle);
            if (point == null) {
                return -1;
            }
            if (past.test(point)) {
                high = middle;
            } else {
                low = middle;
            }
        }
        return high;
    }

    /**
     * Falls toward a body from 2 to 1000 periapsis distances out, steep ones included: round the
     * periapsis, round where the propagator's restart begins and round 0.3 of the start.
     */
    private void falls(int orbits, int instants) {
        for (int b = 0; b < 3; b++) {
            double mu = BODIES[b][0];
            double radius = BODIES[b][1];
            for (int k = 0; k < orbits; k++) {
                boolean steep = k % 2 == 0;
                int kind = random.nextInt(4);
                double e = kind == 0 ? 0.6 + 0.39 * random.nextDouble() : eccentricity(kind);
                double periapsis = radius * (steep ? logUniform(1e-3, 0.5) : logUniform(0.5, 10));
                double far = periapsis * logUniform(2, 1000);
                double cos = (periapsis * (1 + e) / far - 1) / e;
                if (!(Math.abs(cos) <= 1) || far > 1.5e13) {
                    continue;
                }
                double nu = (k % 8 == 7 ? 1 : -1) * Math.acos(cos);
                StateVector start = conic(mu, periapsis, e, nu);
                LongFunction<Point> path = exact(start, mu);
                String family = NAMES[b] + (steep ? " steep fall" : " fall and return");
                String what = "e=" + e + " nu=" + nu + " rp=" + periapsis;
                double startDistance = start.position().norm();
                long periapsisAt = first(path, p -> p.state().position()
                        .dot(p.state().velocity()) > 0);
                double scale = Math.sqrt(periapsis * periapsis * periapsis / mu) * 1e6;
                for (double fraction : new double[] {0.5, 0.3, 0.25}) {
                    long reached = first(path,
                            p -> p.state().position().norm() < fraction * startDistance);
                    for (int i = 0; reached > 0 && i < instants; i++) {
                        long off = i % 2 == 0 ? i / 2 - instants / 4
                                : (long) (logUniform(1, 1e9) * (i % 4 == 1 ? 1 : -1));
                        long t = reached + off;
                        if (t > 2 && t < HOP - 2) {
                            sample(family, path, mu, radius, t, 0, HOP, what);
                        }
                    }
                }
                for (int i = 0; i < 4 * instants; i++) {
                    long off = (long) (logUniform(1e-3, 1e3) * scale) * (i % 2 == 0 ? 1 : -1);
                    long t = i % 4 < 3 && periapsisAt > 0 ? periapsisAt + off : instant(i);
                    if (t > 2 && t < HOP - 2) {
                        sample(family, path, mu, radius, t, 0, HOP, what);
                    }
                }
            }
        }
    }

    /** Hop boundaries, on the path and off it, and half-period multiples. */
    private void switches(int orbits, int window) {
        for (int b = 0; b < 3; b++) {
            double mu = BODIES[b][0];
            double radius = BODIES[b][1];
            for (int k = 0; k < orbits; k++) {
                double e = k % 3 == 0 ? eccentricity(2) : 0.9 * random.nextDouble();
                double periapsis = radius * logUniform(1, 5);
                StateVector start = conic(mu, periapsis, e, 2 * random.nextDouble() - 1);
                LongFunction<Point> path = hops(start, mu);
                for (int hop = 1; hop <= 3; hop++) {
                    long boundary = hop * HOP;
                    for (long t = boundary - window; t <= boundary + window; t++) {
                        // S2 holds within one closed hop only.
                        boolean next = t > boundary;
                        sample(NAMES[b] + " hop boundaries", path, mu, radius, t,
                                next ? boundary : boundary - HOP, next ? boundary + HOP : boundary,
                                "e=" + e + " rp=" + periapsis);
                    }
                    for (int i = 0; i < 4 * window; i++) {
                        long t = boundary - HOP + instant(i);
                        sample(NAMES[b] + " later hops", path, mu, radius, t, boundary - HOP,
                                boundary, "e=" + e + " rp=" + periapsis);
                    }
                }
                double a = periapsis / (1 - e);
                if (e < 1) {
                    double half = Math.PI * Math.sqrt(a * a * a / mu) * 1e6;
                    for (int m = 1; m * half < HOP && m < 4000; m += 1 + m / 2) {
                        for (long t = (long) (m * half) - window / 4;
                                t <= (long) (m * half) + window / 4; t++) {
                            sample(NAMES[b] + " half periods", exact(start, mu), mu, radius, t, 0,
                                    HOP, "e=" + e + " rp=" + periapsis + " m=" + m);
                        }
                    }
                }
            }
        }
    }

    /**
     * Ellipses from apoapsis, or close to it on either side, sampled round the periapsis half a
     * period away, in both directions of time (CORE-13 CR-2). The end has to be timed from the
     * passage next to it: from the one next to the start, a whole period earlier, the rounding of
     * the time alternates from one microsecond to the next.
     */
    private void arrivals(int orbits) {
        for (int b = 0; b < 3; b++) {
            double mu = BODIES[b][0];
            double radius = BODIES[b][1];
            for (int k = 0; k < orbits; k++) {
                double periapsis = radius * logUniform(0.5, 3);
                double apoapsis = radius * logUniform(20, 80);
                double a = (periapsis + apoapsis) / 2;
                double e = (apoapsis - periapsis) / (apoapsis + periapsis);
                double half = Math.PI * Math.sqrt(a * a * a / mu) * 1e6;
                if (half + 20 > HOP) {
                    continue;
                }
                double off = k % 3 == 0 ? 0 : (k % 3 == 1 ? 1 : -1) * logUniform(1e-9, 0.1);
                StateVector start = conic(mu, periapsis, e, Math.PI + off);
                long sign = k % 2 == 0 ? 1 : -1;
                for (long t = (long) half - 20; t <= (long) half + 20; t++) {
                    sample(NAMES[b] + " from apoapsis", exact(start, mu), mu, radius, sign * t,
                            -HOP, HOP, "e=" + e + " rp=" + periapsis + " off=" + off);
                }
            }
        }
    }

    // ---- powered flight ----

    private void flights(int paths, int instants) {
        for (int k = 0; k < paths; k++) {
            int b = k % 2;
            double mu = BODIES[b][0];
            double radius = BODIES[b][1];
            double r = radius * logUniform(1.05, 6);
            StateVector start = conic(mu, r, 0.3 * random.nextDouble(), random.nextDouble());
            boolean runsDry = k % 3 == 0;
            boolean turning = k % 2 == 0 || k % 5 == 0;
            double dry = 5000;
            double propellant = runsDry ? logUniform(10, 1000) : 15_000;
            Propulsion engine = new Propulsion(dry, logUniform(100, 200_000), 3400);
            long anchor = (long) (random.nextDouble() * DAY);
            long ignition = anchor + (long) logUniform(1e6, 29.0 * DAY);
            long length = (long) logUniform(1e6, 21_000e6);
            long cutoff = ignition + length;
            long again = cutoff + (long) logUniform(1e6, 2.0 * DAY);
            double throttle = 0.2 + 0.8 * random.nextDouble();
            Vector3 direction = unit();
            Vector3 omega = turning ? unit().scale(logUniform(1e-5, 0.04)) : Vector3.ZERO;
            FlightPath path = new FlightPath(mu, engine,
                    new FlightState(anchor, start, propellant),
                    List.of(new Burn(ignition, cutoff, throttle, direction, omega),
                            new Burn(again, again + 500_000_000, 1.0, direction, omega)));
            LongFunction<Point> points = t -> {
                if (!(path.at(t) instanceof FlightResult.Success s) || !s.accuracyGuaranteed()) {
                    return null;
                }
                // The second burn is at full throttle.
                double thrust = t > ignition ? (t > again ? 1.0 : throttle) * engine.maxThrust()
                        / (dry + s.state().propellant()) : 0;
                return new Point(s.state().state(), thrust, true);
            };
            long emptyAt = path.propellantExhaustedAt().orElse(-1);
            long[] boundaries =
                    {anchor, ignition, cutoff, again, again + 500_000_000, again + 29 * DAY};
            for (int interval = 0; interval + 1 < boundaries.length; interval++) {
                long from = boundaries[interval];
                long to = boundaries[interval + 1];
                boolean burn = interval % 2 == 1;
                String family = runsDry && burn ? "tank running dry"
                        : burn ? turning ? "turning thrust" : "fixed thrust"
                        : "coast around burns";
                String what = "path " + k + " interval " + interval;
                for (int i = 0; i < instants; i++) {
                    long t = switch (i % 4) {
                        case 0 -> from + 2 + (long) (random.nextDouble() * (to - from - 4));
                        case 1 -> from + 1 + i / 4;
                        case 2 -> to - 1 - i / 4;
                        default -> emptyAt > from + 2 && emptyAt < to - 2
                                ? emptyAt - instants / 8 + i / 4
                                : to - 2 - (long) logUniform(1, (to - from) / 2.0);
                    };
                    // S1 also holds across boundaries, but S2 only within the interval.
                    if (t > anchor) {
                        sample(family, points, mu, radius, t, from, to, what);
                    }
                }
            }
        }
    }

    /**
     * Burns of 6 hours to 30 days: beyond CORE-06's range for accuracy, so the flag is false, but
     * inside what R3 claims. The thrust is low enough to keep the craft far inside R7's distance
     * and speed limits.
     */
    private void longBurns(int paths, int instants, double nearest) {
        for (int k = 0; k < paths; k++) {
            double r = BODIES[0][1] * logUniform(nearest, 4 * nearest);
            StateVector start = conic(MU_EARTH, r, 0.3 * random.nextDouble(), random.nextDouble());
            Propulsion engine = new Propulsion(5000, logUniform(0.01, 0.5), 30_000);
            long length = (long) logUniform(21_600e6, 30.0 * DAY);
            Vector3 omega = k % 2 == 0 ? Vector3.ZERO
                    : unit().scale(logUniform(1e-7, 999e6 / length));
            FlightPath path = new FlightPath(MU_EARTH, engine,
                    new FlightState(0, start, 5000),
                    List.of(new Burn(0, length, 1.0, unit(), omega)));
            LongFunction<Point> points = t -> path.at(t) instanceof FlightResult.Success s
                    ? new Point(s.state().state(), engine.maxThrust() / 5000, false) : null;
            // Ascending, so that the integration is carried on rather than started again.
            for (int i = 1; i <= instants; i++) {
                long t = length / (instants + 1) * i + (long) (random.nextDouble() * 1e6);
                sample("long burns", points, MU_EARTH, BODIES[0][1], t, 1, length,
                        "long burn " + k);
            }
        }
    }

    // ---- bodies ----

    private final BodyCatalog catalog = new BodyCatalog();

    private long universeTime(int i) {
        return i % 4 == 0 ? Long.MAX_VALUE - 1 - (long) logUniform(1, 1e15)
                : 2 + (long) logUniform(1, 9.2e18);
    }

    private void bodies(int instants) {
        String[][] pairs = {{BodyCatalog.EARTH, BodyCatalog.SUN}, {BodyCatalog.MOON, BodyCatalog.EARTH}};
        for (String[] pair : pairs) {
            double mu = catalog.body(pair[1]).mu();
            LongFunction<Point> path = t -> new Point(catalog.state(pair[0], t), 0, true);
            for (int i = 0; i < instants; i++) {
                sample(pair[0] + " body", path, mu, catalog.body(pair[1]).radius(),
                        universeTime(i), 0, Long.MAX_VALUE, pair[0]);
            }
        }
    }

    /** A craft about the Moon relative to one about the Earth, and to one about the Sun. */
    private void betweenBodies(int crafts, int instants) {
        for (int k = 0; k < crafts; k++) {
            LongFunction<Point> lunar = hops(conic(MU_MOON, 1_737_400 * logUniform(1.02, 10),
                    0.5 * random.nextDouble(), random.nextDouble()), MU_MOON);
            LongFunction<Point> earthly = hops(conic(MU_EARTH, 6_371_008.8 * logUniform(1.02, 60),
                    0.5 * random.nextDouble(), random.nextDouble()), MU_EARTH);
            LongFunction<Point> solar = hops(conic(MU_SUN, 1.5e11 * logUniform(0.3, 3),
                    0.5 * random.nextDouble(), random.nextDouble()), MU_SUN);
            for (int i = 0; i < instants; i++) {
                // From half a microsecond after the anchors to about ten years on.
                long t = 2 + (long) logUniform(1, i % 2 == 0 ? 3.0 * HOP : 3.15e14);
                between(t, lunar, BodyCatalog.MOON, earthly, BodyCatalog.EARTH);
                between(t, lunar, BodyCatalog.MOON, solar, BodyCatalog.SUN);
            }
        }
    }

    private void between(long t, LongFunction<Point> a, String bodyA, LongFunction<Point> b,
            String bodyB) {
        Vector3[] relative = new Vector3[3];
        double magnitudes = 0;
        for (int i = 0; i < 3; i++) {
            long at = t + i - 1;
            Point first = a.apply(at);
            Point second = b.apply(at);
            if (first == null || second == null) {
                return;
            }
            Vector3 position = first.state().position();
            double sum = position.norm() + second.state().position().norm();
            // Up from the first body to the second, the nearest common ancestor of the two.
            for (String id = bodyA; !id.equals(bodyB); id = catalog.body(id).parentId()) {
                Vector3 step = catalog.state(id, at).position();
                position = position.plus(step);
                sum += step.norm();
            }
            relative[i] = position.minus(second.state().position());
            if (i == 1) {
                magnitudes = sum;
            }
        }
        Worst w = worst("between " + (bodyB.equals(BodyCatalog.EARTH) ? "Moon-Earth" : "Moon-Sun"));
        w.samples++;
        double s1 = relative[2].minus(relative[1]).minus(relative[1].minus(relative[0])).norm()
                / (EPS * magnitudes);
        if (s1 > w.s1) {
            w.s1 = s1;
            w.s1At = "t=" + t;
        }
    }

    private void sweep(int scale) {
        coasts(8 * scale, 40);
        falls(30 * scale, 20);
        switches(2 * scale, 200);
        arrivals(60 * scale);
        flights(6 * scale, 60);
        longBurns(2 * scale, 50, scale > 1 ? 1.1 : 8);
        bodies(2000 * scale);
        betweenBodies(2 * scale, 200);
        report();
    }

    @Test
    void computedPositionsAreSmooth() {
        sweep(1);
    }

    @Test
    @Tag("slow")
    void computedPositionsAreSmoothAtLength() {
        sweep(60);
    }

    /**
     * The task's reference cases, each of which read thousands before CORE-11, and CORE-13 CR-2's
     * two, which read 20,751 and 10,324 before the fix, and a hyperbola falling toward the Moon,
     * which read 2,232 while hyperbolas restarted only below a quarter of their start, and three
     * falls toward the Sun (CORE-13 report R001) that read up to 14,255 while the time from
     * periapsis was exact only above a speed and rounded farther out.
     */
    @Test
    void referenceCasesAreSmooth() {
        double[][] cases = {
            {MU_EARTH, -162686489, -301374050, -164641394, 235.887, 49.847, 27.232,
                372032049091L},
            {MU_MOON, 71734671.44971739, 75089920.9430781, 359834904.08529806,
                -39.404231404005685, -33.63943534407223, -153.28877224439154, 1549993978466L},
            {MU_EARTH, 6771008.8, 0, 0, 0, 6750, 3650, 2505600000000L},
            {MU_EARTH, 4.7104952181961095e8, 0, 0, 0, 106.63523979016021, 0, 574549709531L},
            {MU_SUN, 4.362810256459337e10, 0, 0, 0, 6973.910425279687, 0, 889256938529L},
            {MU_MOON, -2.647923301503151E8, -6.7699454455663E7, -9.026593927421732E7,
                261.5848692618068, 60.09556083464365, 80.12741444619154, 939186987425L},
            {MU_SUN, -5.408103211999449E10, 8.538811289807491E9, 3.910162921216679E10,
                96.8520081189402, 3388.8509282016144, -606.0847714206608, 1690844456050L},
            {MU_SUN, 4.693824971909713E10, -6.085452247790161E10, 3.2052730502735607E10,
                3937.6192463772454, 3291.520308998513, 482.92113971143436, 2345874638157L},
            {MU_SUN, 1.455425142410233E10, 5.515305186543106E10, -5.4628262201393745E10,
                5156.50537106489, 277.77716918811893, 1654.259729630731, 2168686651113L}};
        for (double[] c : cases) {
            StateVector start = new StateVector(new Vector3(c[1], c[2], c[3]),
                    new Vector3(c[4], c[5], c[6]));
            double worst = 0;
            for (long t = (long) c[7] - 1000; t <= (long) c[7] + 1000; t++) {
                Vector3 p = exact(start, c[0]).apply(t).state().position();
                Vector3 before = exact(start, c[0]).apply(t - 1).state().position();
                Vector3 after = exact(start, c[0]).apply(t + 1).state().position();
                worst = Math.max(worst,
                        after.minus(p).minus(p.minus(before)).norm() / (EPS * p.norm()));
            }
            System.out.println("reference case S1=" + worst);
            assertTrue(worst <= K, "S1 = " + worst);
        }
    }
}
