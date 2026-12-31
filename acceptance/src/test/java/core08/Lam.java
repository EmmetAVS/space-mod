package core08;

import spacemod.orbit.Vector3;

/**
 * The suite's own solver of Lambert's problem, in doubles, with Lancaster and Blanchard's variable
 * {@code x}: {@code x < 1} for an ellipse, 1 for a parabola, more for a hyperbola. {@link #all} brackets every
 * root by bisection and is meant to be right; {@link #fast} iterates from Izzo's first guesses and is meant for
 * searching millions of transfers. {@code ReferenceTest} checks both by exact propagation.
 */
final class Lam {
    private static final double PI = Math.PI;

    /** What depends on the two positions alone. */
    static final class Pair {
        final double r1;
        final double r2;
        final Vector3 u1;
        final Vector3 u2;
        final Vector3 plane;        // the transfer turns anticlockwise about it
        final Vector3 across1;
        final Vector3 across2;
        final double sine;          // of the angle flown, without whole turns
        final double cosine;
        final double s;
        final double lambda;
        final double rest;          // 1 - lambda^2, without cancellation
        final double gamma;
        final double rho;
        final double sigma;
        final double unit;          // T = unit * seconds

        Pair(double mu, Vector3 from, Vector3 to, Vector3 normal) {
            r1 = from.norm();
            r2 = to.norm();
            u1 = from.scale(1 / r1);
            u2 = to.scale(1 / r2);
            Vector3 n = u1.cross(u2);
            double size = n.norm();
            cosine = u1.dot(u2);
            if (size < 1e-9 && cosine < 0) {
                Vector3 k = normal.scale(1 / normal.norm());
                n = k.minus(u1.scale(k.dot(u1)));
                plane = n.scale(1 / n.norm());
                sine = 0;
            } else {
                boolean backward = n.dot(normal) < 0;
                plane = n.scale((backward ? -1 : 1) / size);
                sine = backward ? -size : size;
            }
            across1 = plane.cross(u1);
            across2 = plane.cross(u2);
            double c = from.minus(to).norm();
            s = (r1 + r2 + c) / 2;
            double angle = Math.atan2(sine, cosine);
            double half = (angle < 0 ? angle + 2 * PI : angle) / 2;
            lambda = Math.sqrt(r1 * r2) * Math.cos(half) / s;
            rest = c / s;
            gamma = Math.sqrt(mu * s / 2);
            rho = (r1 - r2) / c;
            sigma = 2 * Math.sqrt(r1 * r2) * Math.abs(Math.sin(half)) / c;
            unit = Math.sqrt(2 * mu / s) / s;
        }

        double angle() {
            double a = Math.atan2(sine, cosine);
            return a < 0 ? a + 2 * PI : a;
        }

        private double y(double x) {
            return Math.sqrt(rest + lambda * lambda * x * x);
        }

        /** The scaled time of flight, less whole turns. */
        double time(double x) {
            double y = y(x);
            double e = (1 - x) * (1 + x);
            if (Math.abs(e) < 0.02) {
                double eta = lambda > 0 ? rest / (y + lambda * x) : y - lambda * x;
                double s1 = (1 - lambda - x * eta) / 2;
                return (eta * eta * eta * series(s1) + 4 * lambda * eta) / 2;
            }
            double root = Math.sqrt(Math.abs(e));
            double f = root * (lambda > 0 && x > 0 ? rest / (y + lambda * x) : y - lambda * x);
            double g = x * y + lambda * e;
            double d = e > 0 ? Math.atan2(f, g) : Math.log(f + g);
            return (x - lambda * y - d / root) / -e;
        }

        /** 4/3 F(3, 1; 5/2; z). */
        private static double series(double z) {
            double term = 4.0 / 3;
            double sum = term;
            for (int j = 0; j < 200; j++) {
                term *= (3 + j) * z / (2.5 + j);
                sum += term;
                if (Math.abs(term) < 1e-17 * Math.abs(sum)) {
                    break;
                }
            }
            return sum;
        }

        double time(double x, int turns) {
            double e = (1 - x) * (1 + x);
            return time(x) + (turns == 0 ? 0 : turns * PI / (e * Math.sqrt(e)));
        }

        double slope(double x, double t) {
            return (3 * t * x - 2 + 2 * lambda * lambda * lambda * x / y(x)) / ((1 - x) * (1 + x));
        }

        /** Where the time of flight with whole turns is least. */
        double leastAt(int turns) {
            double lo = -1 + 1e-15;
            double hi = 1 - 1e-15;
            for (int i = 0; i < 200 && hi - lo > 1e-16; i++) {
                double mid = (lo + hi) / 2;
                if (slope(mid, time(mid, turns)) < 0) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            return (lo + hi) / 2;
        }

        double shortest(int turns) {
            return time(leastAt(turns), turns) / unit;
        }

        double radial1(double x) {
            double y = y(x);
            return gamma * ((lambda * y - x) - rho * (lambda * y + x)) / r1;
        }

        double radial2(double x) {
            double y = y(x);
            return -gamma * ((lambda * y - x) + rho * (lambda * y + x)) / r2;
        }

        /** The momentum r x v, in size. */
        double momentum(double x) {
            return gamma * sigma * (y(x) + lambda * x);
        }

        Vector3 velocity1(double x) {
            return u1.scale(radial1(x)).plus(across1.scale(momentum(x) / r1));
        }

        Vector3 velocity2(double x) {
            return u2.scale(radial2(x)).plus(across2.scale(momentum(x) / r2));
        }

        private double bisect(double lo, double hi, double goal, int turns, boolean falling) {
            for (int i = 0; i < 200; i++) {
                double mid = (lo + hi) / 2;
                if (mid <= lo || mid >= hi) {
                    break;
                }
                if (time(mid, turns) > goal == falling) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            return (lo + hi) / 2;
        }

        /** Every {@code x} that takes {@code seconds}: one, or two or none with whole turns. */
        double[] all(double seconds, int turns) {
            double goal = seconds * unit;
            if (turns == 0) {
                double hi = 1;
                while (time(hi) > goal) {
                    hi *= 2;
                    if (hi > 1e150) {
                        return new double[0];
                    }
                }
                return new double[] {bisect(-1 + 1e-16, hi, goal, 0, true)};
            }
            double low = leastAt(turns);
            if (time(low, turns) > goal) {
                return new double[0];
            }
            return new double[] {bisect(-1 + 1e-16, low, goal, turns, true), bisect(low, 1 - 1e-16, goal, turns, false)};
        }

        /** As {@link #all} for one branch: 0 without whole turns, else 0 for the slow side and 1; NaN if none. */
        double fast(double seconds, int turns, int branch) {
            double goal = seconds * unit;
            double x;
            if (turns == 0) {
                double t0 = Math.acos(Math.max(-1, Math.min(1, lambda))) + lambda * Math.sqrt(rest);
                double l3 = lambda * lambda * lambda;
                double t1 = 2.0 / 3 * (1 - l3);
                if (goal >= t0) {
                    x = Math.cbrt(t0 / goal * (t0 / goal)) - 1;
                } else if (goal < t1) {
                    x = 2.5 * t1 * (t1 - goal) / (goal * (1 - l3 * lambda * lambda)) + 1;
                } else {
                    x = Math.exp(Math.log(2) * Math.log(goal / t0) / Math.log(t1 / t0)) - 1;
                }
            } else {
                double a = branch == 0 ? (turns + 1) * PI / (8 * goal) : 8 * goal / (turns * PI);
                a = Math.cbrt(a * a);
                x = (a - 1) / (a + 1);
            }
            for (int i = 0; i < 25; i++) {
                double t = time(x, turns);
                double e = (1 - x) * (1 + x);
                double y = y(x);
                double l3 = lambda * lambda * lambda;
                double d1 = (3 * t * x - 2 + 2 * l3 * x / y) / e;
                double d2 = (3 * t + 5 * x * d1 + 2 * rest * l3 / (y * y * y)) / e;
                double d3 = (7 * x * d2 + 8 * d1 - 6 * rest * l3 * lambda * lambda * x / (y * y * y * y * y)) / e;
                if (Math.abs(e) < 1e-3) {       // the derivatives cancel near a parabola
                    double h = 1e-4;
                    d1 = (time(x + h, turns) - time(x - h, turns)) / (2 * h);
                    d2 = 0;
                    d3 = 0;
                }
                double f = t - goal;
                double step = f * (d1 * d1 - f * d2 / 2) / (d1 * (d1 * d1 - f * d2) + d3 * f * f / 6);
                double next = x - step;
                if (!(next > -1) || turns > 0 && !(next < 1)) {
                    next = next > -1 ? (x + 1) / 2 : (x - 1) / 2;
                }
                if (!(Math.abs(next - x) > 1e-12 * Math.max(1, Math.abs(x)))) {
                    return Double.isNaN(next) ? Double.NaN : next;
                }
                x = next;
            }
            return Double.NaN;
        }

        /** Semi-major axis is {@code s / 2 / (1 - x^2)}; eccentricity and periapsis from the momentum. */
        double periapsis(double mu, double x) {
            double h = momentum(x);
            double p = h * h / mu;
            double alpha = 2 * (1 - x) * (1 + x) / s;
            return p / (1 + Math.sqrt(Math.max(0, 1 - p * alpha)));
        }

        double period(double mu, double x) {
            double a = s / 2 / ((1 - x) * (1 + x));
            return 2 * PI * a * Math.sqrt(a / mu);
        }

        /** The least distance flown. */
        double least(double mu, double x, int turns) {
            double r = radial1(x);
            double q = radial2(x);
            // Without a whole turn the path passes periapsis if it goes from falling to rising, or
            // turns by more than half a turn while both are on the same side.
            boolean passes = turns > 0 || r < 0 && q > 0 || angle() > PI && !(r > 0 && q < 0);
            return passes ? periapsis(mu, x) : Math.min(r1, r2);
        }
    }

    private Lam() {}
}
