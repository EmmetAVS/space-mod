package core07;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.atomic.AtomicLong;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.trajectory.Bound;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * Trajectories written by the suite from the contract's R2 alone. All analytic ones are about Earth
 * with mu = 0, so their whole acceleration is {@code otherAcceleration}.
 */
final class Paths {
    private static final double EPS = K.EPS;

    private Paths() {}

    /** Motion as a function of seconds since the anchor. */
    abstract static class Analytic implements Trajectory {
        final long t0;
        final String body;

        Analytic(long t0, String body) {
            this.t0 = t0;
            this.body = body;
        }

        abstract double[] state(long t);

        abstract Bound boundOver(double from, double to);

        final double tau(long t) {
            return (t - t0) / 1e6;
        }

        @Override
        public final long start() {
            return t0;
        }

        @Override
        public final Segment segment(long t) {
            if (t < t0) {
                throw new IllegalArgumentException("before start");
            }
            return new Segment(t0, Long.MAX_VALUE, body, 0.0, "suite:analytic", true, Segment.Cause.ANCHOR);
        }

        @Override
        public final TrajectoryResult at(long t) {
            double[] s = state(t);
            return new TrajectoryResult.Success(
                new AstroState(body, t, K.sv(s[0], s[1], s[2], s[3], s[4], s[5])), OptionalDouble.empty(), true);
        }

        @Override
        public final Optional<Bound> bound(long from, long to) {
            return Optional.of(boundOver(tau(from), tau(to)));
        }
    }

    /** p = p0 + v tau. */
    static class Linear extends Analytic {
        final double[] p0;
        final double[] vel;

        Linear(long t0, String body, double[] p0, double[] vel) {
            super(t0, body);
            this.p0 = p0.clone();
            this.vel = vel.clone();
        }

        @Override
        double[] state(long t) {
            double s = tau(t);
            return new double[] {p0[0] + vel[0] * s, p0[1] + vel[1] * s, p0[2] + vel[2] * s,
                vel[0], vel[1], vel[2]};
        }

        double error(double a, double b) {
            double span = Math.max(Math.abs(a), Math.abs(b));
            return 32 * EPS * (norm(p0) + norm(vel) * span + 1);
        }

        double noise() {
            return 0;
        }

        @Override
        Bound boundOver(double a, double b) {
            double vv = dot(vel, vel);
            double closest = vv == 0 ? a : Math.min(b, Math.max(a, -dot(p0, vel) / vv));
            double min = at(closest);
            double max = Math.max(at(a), at(b));
            double err = error(a, b);
            return new Bound(Math.max(0, min * (1 - 1e-9) - err), max * (1 + 1e-9) + err, 0, err);
        }

        private double at(double s) {
            return Math.sqrt(sq(p0[0] + vel[0] * s) + sq(p0[1] + vel[1] * s) + sq(p0[2] + vel[2] * s));
        }
    }

    static Linear linear(long t0, double x, double y, double z, double vx, double vy, double vz) {
        return new Linear(t0, K.EARTH, new double[] {x, y, z}, new double[] {vx, vy, vz});
    }

    static Linear still(double x, double y, double z) {
        return linear(0, x, y, z, 0, 0, 0);
    }

    /**
     * Uniform motion plus deterministic noise of amplitude {@code amp} along x. The declared error
     * covers the noise: B2 sees at most two noise terms.
     */
    static final class Noisy extends Linear {
        final double amp;
        private final long seed;

        Noisy(long t0, double[] p0, double[] vel, double amp) {
            this(t0, p0, vel, amp, 0);
        }

        /** Two trajectories with different seeds jitter independently. */
        Noisy(long t0, double[] p0, double[] vel, double amp, long seed) {
            super(t0, K.EARTH, p0, vel);
            this.amp = amp;
            this.seed = seed;
        }

        static double hash(long t) {
            long z = t * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            z ^= z >>> 31;
            return (z >>> 11) * 0x1p-52 - 1.0;
        }

        @Override
        double[] state(long t) {
            double[] s = super.state(t);
            s[0] += amp * hash(t + seed);
            return s;
        }

        @Override
        double noise() {
            return amp;
        }

        @Override
        double error(double a, double b) {
            return 4 * amp + super.error(a, b);
        }

        @Override
        Bound boundOver(double a, double b) {
            Bound c = super.boundOver(a, b);
            return new Bound(Math.max(0, c.minDistance() - amp), c.maxDistance() + amp, 0, c.error());
        }
    }

    /** p = (c + a cos(w tau + phase), y + b sin(w tau + phase), 0). Circle, oscillator and shuttle. */
    static final class Harmonic extends Analytic {
        final double cx;
        final double cy;
        final double a;
        final double b;
        final double w;
        final double phase;

        Harmonic(double cx, double cy, double a, double b, double w, double phase) {
            super(0, K.EARTH);
            this.cx = cx;
            this.cy = cy;
            this.a = a;
            this.b = b;
            this.w = w;
            this.phase = phase;
        }

        @Override
        double[] state(long t) {
            double th = w * tau(t) + phase;
            double c = Math.cos(th);
            double s = Math.sin(th);
            return new double[] {cx + a * c, cy + b * s, 0, -a * w * s, b * w * c, 0};
        }

        @Override
        Bound boundOver(double from, double to) {
            double amax = Math.max(Math.abs(a), Math.abs(b));
            double acc = w * w * amax * (1 + 1e-12);
            double scale = Math.hypot(cx, cy) + amax;
            double err = 32 * EPS * scale * (2 + Math.abs(w) * Math.max(Math.abs(from), Math.abs(to))
                + Math.abs(phase)) + 1e-12;
            double min;
            double max;
            if (cx == 0 && cy == 0) {
                min = Math.min(Math.abs(a), Math.abs(b));
                max = amax;
            } else {
                double c = Math.hypot(cx, cy);
                min = Math.max(0, c - amax);
                max = c + amax;
            }
            return new Bound(Math.max(0, min * (1 - 1e-9) - err), max * (1 + 1e-9) + err, acc, err);
        }
    }

    static Harmonic circle(double radius, double w, double phase) {
        return new Harmonic(0, 0, radius, radius, w, phase);
    }

    /** Delegating base class. */
    static class Wrapped implements Trajectory {
        final Trajectory inner;

        Wrapped(Trajectory inner) {
            this.inner = inner;
        }

        @Override
        public long start() {
            return inner.start();
        }

        @Override
        public Segment segment(long t) {
            return inner.segment(t);
        }

        @Override
        public TrajectoryResult at(long t) {
            return inner.at(t);
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            return inner.bound(from, to);
        }
    }

    static final class NoBound extends Wrapped {
        NoBound(Trajectory inner) {
            super(inner);
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            return Optional.empty();
        }
    }

    /** Honest but very loose bounds, for mu = 0 trajectories. */
    static final class Loose extends Wrapped {
        Loose(Trajectory inner) {
            super(inner);
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            return inner.bound(from, to).map(b -> new Bound(0, b.maxDistance() * 10 + 1,
                b.otherAcceleration() * 100 + 0.1, b.error() * 10));
        }
    }

    /** Fails permanently from instant {@code failAt}. */
    static final class Failing extends Wrapped {
        final long failAt;

        Failing(Trajectory inner, long failAt) {
            super(inner);
            this.failAt = failAt;
        }

        @Override
        public TrajectoryResult at(long t) {
            return t >= failAt ? new TrajectoryResult.Failure("suite failure") : inner.at(t);
        }
    }

    static final class Counting extends Wrapped {
        final AtomicLong states = new AtomicLong();
        final AtomicLong bounds = new AtomicLong();

        Counting(Trajectory inner) {
            super(inner);
        }

        long calls() {
            return states.get() + bounds.get();
        }

        void reset() {
            states.set(0);
            bounds.set(0);
        }

        @Override
        public TrajectoryResult at(long t) {
            states.incrementAndGet();
            return inner.at(t);
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            bounds.incrementAndGet();
            return inner.bound(from, to);
        }
    }

    /** Throws from {@code at} and {@code bound} once armed, to make a schedule call fail. */
    static final class Exploding extends Wrapped {
        volatile boolean armed;

        Exploding(Trajectory inner) {
            super(inner);
        }

        @Override
        public TrajectoryResult at(long t) {
            if (armed) {
                throw new UnsupportedOperationException("suite: armed");
            }
            return inner.at(t);
        }

        @Override
        public Optional<Bound> bound(long from, long to) {
            if (armed) {
                throw new UnsupportedOperationException("suite: armed");
            }
            return inner.bound(from, to);
        }
    }

    /** Splits a one-segment trajectory at the given instants, with the given causes. */
    static final class Segmented extends Wrapped {
        private final long[] cuts;
        private final List<Segment.Cause> causes;

        Segmented(Trajectory inner, long[] cuts, List<Segment.Cause> causes) {
            super(inner);
            this.cuts = cuts.clone();
            this.causes = List.copyOf(causes);
        }

        @Override
        public Segment segment(long t) {
            Segment s = inner.segment(t);
            long from = s.start();
            long to = s.end();
            Segment.Cause cause = s.cause();
            for (int i = 0; i < cuts.length; i++) {
                if (cuts[i] <= t) {
                    from = cuts[i];
                    cause = causes.get(i);
                } else {
                    to = cuts[i];
                    break;
                }
            }
            return new Segment(from, to, s.body(), s.mu(), s.model(), s.warpEligible(), cause);
        }
    }

    static StateVector stateVector(double[] s) {
        return K.sv(s[0], s[1], s[2], s[3], s[4], s[5]);
    }

    private static double sq(double x) {
        return x * x;
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static double norm(double[] a) {
        return Math.sqrt(dot(a, a));
    }
}
