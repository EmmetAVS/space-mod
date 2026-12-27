package spacemod.plan;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import spacemod.orbit.Vector3;

/**
 * Lambert's problem: the coasts that go from one position to another in a given time.
 *
 * <p>The method is Izzo's (D. Izzo, "Revisiting Lambert's problem", 2015). With {@code c} the chord
 * and {@code s = (|from| + |to| + c)/2}, the triangle is described by {@code λ = ±√(1 − c/s)} and
 * the coast by one unknown {@code x}: below 1 an ellipse, 1 a parabola, above 1 a hyperbola. The
 * travel time as a function of {@code x} is solved by Householder's iteration from Izzo's first
 * guesses, kept inside a bracket, and the velocities follow in closed form. Quantities that the
 * textbook forms obtain by subtraction of nearly equal numbers, near 0°, 180° and 360°, are formed
 * here from the directions instead.
 */
public final class Lambert {
    /**
     * @param departureVelocity velocity at the first position, m/s
     * @param arrivalVelocity velocity at the second position, m/s
     */
    public record Arc(Vector3 departureVelocity, Vector3 arrivalVelocity) {
        public Arc {
            Objects.requireNonNull(departureVelocity, "departureVelocity");
            Objects.requireNonNull(arrivalVelocity, "arrivalVelocity");
        }
    }

    /** Directions closer to opposite than this, in radians, do not fix a plane. */
    private static final double OPPOSITE = 1e-9;
    /** A root is accepted if its travel time differs from the one asked for by this part of it. */
    private static final double TIME_TOLERANCE = 1e-9;

    private Lambert() {}

    /**
     * The velocities at both ends of each coast that goes from {@code from} to {@code to} in exactly
     * {@code micros} microseconds, turning anticlockwise about {@code normal}, with
     * {@code revolutions} whole turns before the last part. With no whole turn there is one; with
     * one or more there are two, or none if the time is too short, in increasing order of departure
     * speed.
     *
     * @param mu gravitational parameter, m³/s²
     * @throws IllegalArgumentException if a number is not finite, {@code mu <= 0},
     *     {@code micros <= 0}, {@code revolutions < 0}, or a position or {@code normal} is zero
     */
    public static List<Arc> solve(double mu, Vector3 from, Vector3 to, long micros, Vector3 normal,
            int revolutions) {
        require(from, "from");
        require(to, "to");
        require(normal, "normal");
        if (!(mu > 0 && mu < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("mu must be finite and > 0: " + mu);
        }
        if (micros <= 0) {
            throw new IllegalArgumentException("micros must be > 0: " + micros);
        }
        if (revolutions < 0) {
            throw new IllegalArgumentException("revolutions must be >= 0: " + revolutions);
        }
        Geometry geometry = Geometry.of(mu, from, to, normal);
        List<Arc> arcs = new ArrayList<>(2);
        if (geometry != null) {
            double seconds = micros / 1e6;
            for (int branch = 0; branch < (revolutions == 0 ? 1 : 2); branch++) {
                Arc arc = geometry.arc(seconds, revolutions, branch);
                if (arc != null) {
                    arcs.add(arc);
                }
            }
            if (arcs.size() == 2 && arcs.get(0).departureVelocity().norm()
                    > arcs.get(1).departureVelocity().norm()) {
                arcs.add(arcs.remove(0));
            }
        }
        return List.copyOf(arcs);
    }

    private static void require(Vector3 v, String name) {
        Objects.requireNonNull(v, name);
        if (!v.isFinite() || v.x() == 0 && v.y() == 0 && v.z() == 0) {
            throw new IllegalArgumentException(name + " must be finite and not zero: " + v);
        }
    }

    /**
     * One pair of positions, ready to be solved for any time. {@code i1} and {@code i2} are the
     * directions of the positions, {@code h} the direction of the coast's angular momentum and
     * {@code gap = c/s = 1 − λ²}.
     */
    record Geometry(double mu, double r1, double r2, double chord, double s, double lambda,
            double gap, double rho, double sigma, Vector3 i1, Vector3 i2, Vector3 h) {

        /** Null if the positions and {@code normal} fix no plane, or coincide. */
        static Geometry of(double mu, Vector3 from, Vector3 to, Vector3 normal) {
            double a = from.norm();
            double b = to.norm();
            Vector3 i1 = NodeAxes.unit(from);
            Vector3 i2 = NodeAxes.unit(to);
            double c = to.minus(from).norm();
            // The cross product of the positions themselves, not of their rounded directions.
            Vector3 across = from.scale(1 / a).cross(to.scale(1 / b));
            double sum = i1.plus(i2).norm();
            double difference = i1.minus(i2).norm();
            double sine = across.norm();
            Vector3 h;
            boolean longWay;
            if (sine < OPPOSITE) {
                Vector3 n = NodeAxes.unit(normal);
                h = NodeAxes.unit(n.minus(i1.scale(n.dot(i1))));
                // 0 or 360 degrees is treated as the end of a full turn.
                longWay = i1.dot(i2) > 0;
            } else {
                longWay = across.dot(NodeAxes.unit(normal)) < 0;
                h = NodeAxes.unit(across.scale(longWay ? -1 : 1));
            }
            double s = (a + b + c) / 2;
            if (h == null || !(c > 0 && s > 0 && s < Double.POSITIVE_INFINITY)) {
                return null;
            }
            double root = Math.sqrt(a) * Math.sqrt(b);
            double lambda = Math.min(1, root * sum / (2 * s));
            if (longWay) {
                lambda = -lambda;
            }
            // a − b as (a² − b²)/(a + b), from the difference of the positions: subtracting the
            // rounded distances would lose most of it where the positions are close, and with it
            // the radial velocity.
            double rho = Math.max(-1, Math.min(1,
                    from.minus(to).scale(1 / c).dot(from.plus(to).scale(1 / (a + b)))));
            // σ² = 1 − ρ², and c² = (a − b)² + ab |i1 − i2|²: each form where it subtracts
            // nothing nearly equal.
            double sigma = Math.abs(rho) < 0.7 ? Math.sqrt((1 - rho) * (1 + rho))
                    : Math.min(1, root * difference / c);
            return new Geometry(mu, a, b, c, s, lambda, Math.min(1, c / s), rho, sigma, i1, i2, h);
        }

        /**
         * The arc with {@code n} whole turns, or null if there is none. With one turn or more there
         * are two branches: 0 has the smaller {@code x}, 1 the larger.
         */
        Arc arc(double seconds, int n, int branch) {
            double t = Math.sqrt(2 * mu / s) / s * seconds;
            if (!(t > 0 && t < Double.POSITIVE_INFINITY)) {
                return null;
            }
            double x = n == 0 ? single(t) : multiple(t, n, branch);
            if (Double.isNaN(x)) {
                return null;
            }
            double y = y(x);
            double g = Math.sqrt(mu * s / 2);
            // λy − x, y + λx and λy + x, without subtracting nearly equal numbers:
            // (λy)² − x² = gap (λ² − x² (1 + λ²)) and y² − (λx)² = gap.
            double product = lambda * x;
            double squares = gap * (lambda * lambda - x * x * (1 + lambda * lambda));
            double less = product > 0 ? squares / (lambda * y + x) : lambda * y - x;
            double sum = product < 0 ? squares / (lambda * y - x) : lambda * y + x;
            double more = product < 0 ? gap / (y - product) : y + product;
            double vr1 = g * (less - rho * sum) / r1;
            double vr2 = -g * (less + rho * sum) / r2;
            double vt = g * sigma * more;
            Vector3 v1 = i1.scale(vr1).plus(h.cross(i1).scale(vt / r1));
            Vector3 v2 = i2.scale(vr2).plus(h.cross(i2).scale(vt / r2));
            return v1.isFinite() && v2.isFinite() ? new Arc(v1, v2) : null;
        }

        private double y(double x) {
            // y² = 1 − λ² (1 − x²) = (1 − λ²) + λ²x².
            return Math.sqrt(gap + lambda * lambda * x * x);
        }

        /** The time at {@code x = 0}, without whole turns. */
        private double middle() {
            return Math.atan2(Math.sqrt(gap), lambda) + lambda * Math.sqrt(gap);
        }

        /** No whole turn: the time falls steadily from infinity at −1 towards 0. */
        private double single(double t) {
            double t0 = middle();
            double t1 = 2.0 / 3 * (1 - lambda * lambda * lambda);
            double guess;
            if (t >= t0) {
                guess = Math.pow(t0 / t, 2.0 / 3) - 1;
            } else if (t < t1) {
                double l5 = Math.pow(lambda, 5);
                guess = 2.5 * (t1 * (t1 - t)) / (t * (1 - l5)) + 1;
            } else {
                guess = Math.pow(t0 / t, Math.log(2) / Math.log(t0 / t1)) - 1;
            }
            double high = 1;
            while (time(high, 0) > t && high < 1e300) {
                high = 2 * high + 1;
            }
            return root(t, 0, guess, -1, high, false);
        }

        private double multiple(double t, int n, int branch) {
            double turns = n * Math.PI;
            if (t < turns) {
                return Double.NaN;
            }
            double atZero = middle() + turns;
            double lowest = 0;
            if (t < atZero) {
                lowest = shortest(n);
                if (t < time(lowest, n)) {
                    return Double.NaN;
                }
            }
            if (branch == 0) {
                double p = Math.pow((turns + Math.PI) / (8 * t), 2.0 / 3);
                return root(t, n, (p - 1) / (p + 1), -1, lowest, false);
            }
            double p = Math.pow(8 * t / turns, 2.0 / 3);
            return root(t, n, (p - 1) / (p + 1), lowest, 1, true);
        }

        /** The {@code x} of the shortest time with {@code n} whole turns. */
        private double shortest(int n) {
            double low = -1;
            double high = 1;
            double x = 0;
            for (int i = 0; i < 100; i++) {
                double[] d = derivatives(x, time(x, n));
                if (d[0] > 0) {
                    high = x;
                } else {
                    low = x;
                }
                // Halley's method on the derivative, or bisection where it would leave the bracket.
                double next = x - d[0] * d[1] / (d[1] * d[1] - d[0] * d[2] / 2);
                if (!(next > low && next < high)) {
                    next = (low + high) / 2;
                }
                if (Math.abs(next - x) < 1e-14) {
                    return next;
                }
                x = next;
            }
            return x;
        }

        /**
         * Where the time is {@code t}, inside a bracket on which it only rises or only falls, by
         * Householder's iteration with bisection where a step would leave it.
         */
        private double root(double t, int n, double guess, double low, double high, boolean rises) {
            double x = guess > low && guess < high ? guess : (low + high) / 2;
            for (int i = 0; i < 100; i++) {
                double value = time(x, n);
                double f = value - t;
                if (f == 0) {
                    break;
                }
                if (f > 0 == rises) {
                    high = x;
                } else {
                    low = x;
                }
                double[] d = derivatives(x, value);
                double next = x - f * (d[0] * d[0] - f * d[1] / 2)
                        / (d[0] * (d[0] * d[0] - f * d[1]) + d[2] * f * f / 6);
                if (!(next > low && next < high)) {
                    next = (low + high) / 2;
                }
                boolean done = Math.abs(next - x) <= 1e-15 * Math.max(1e-3, Math.abs(next));
                x = next;
                if (done) {
                    break;
                }
            }
            return Math.abs(time(x, n) - t) <= TIME_TOLERANCE * t ? x : Double.NaN;
        }

        /** The non-dimensional travel time. */
        private double time(double x, int n) {
            double u = (1 - x) * (1 + x);
            double y = y(x);
            // y − λx, without subtracting nearly equal numbers.
            double eta = lambda * x > 0 ? gap / (y + lambda * x) : y - lambda * x;
            if (n == 0 && Math.abs(x - 1) < 0.2) {
                // Near a parabola the closed form divides zero by zero: Battin's series.
                double oneLess = lambda > 0 ? gap / (1 + lambda) : 1 - lambda;
                double s1 = (oneLess - x * eta) / 2;
                double q = 1;
                double term = 1;
                for (int j = 0; j < 200; j++) {
                    term *= (3 + j) * (1.0 + j) / ((2.5 + j) * (j + 1)) * s1;
                    double previous = q;
                    q += term;
                    if (q == previous) {
                        break;
                    }
                }
                q *= 4.0 / 3;
                return (eta * eta * eta * q + 4 * lambda * eta) / 2;
            }
            double root = Math.sqrt(Math.abs(u));
            double psi;
            if (x <= 1) {
                psi = Math.atan2(eta * root, x * y + lambda * u);
            } else {
                double z = eta * root;
                psi = Math.log(z + Math.hypot(z, 1));
            }
            // x − λy.
            double rest = lambda * x > 0
                    ? (x * x * (1 + lambda * lambda) - lambda * lambda) * gap / (x + lambda * y)
                    : x - lambda * y;
            return ((psi + n * Math.PI) / root - rest) / u;
        }

        /** The first three derivatives of the time with respect to {@code x}, given the time. */
        private double[] derivatives(double x, double t) {
            double u = (1 - x) * (1 + x);
            double l2 = lambda * lambda;
            double l3 = l2 * lambda;
            double y = y(x);
            double y3 = y * y * y;
            double a = (3 * t * x - 2 + 2 * l3 * x / y) / u;
            double b = (3 * t + 5 * x * a + 2 * gap * l3 / y3) / u;
            double c = (7 * x * b + 8 * a - 6 * gap * l2 * l3 * x / (y3 * y * y)) / u;
            return new double[] {a, b, c};
        }
    }
}
