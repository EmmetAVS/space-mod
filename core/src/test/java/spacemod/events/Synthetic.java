package spacemod.events;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.atomic.AtomicLong;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.Bound;
import spacemod.trajectory.Segment;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/**
 * Trajectories written by the tests, not by core: closed-form motion with honest bounds, and
 * wrappers that count calls, hide bounds, loosen them or fail from an instant.
 */
@SuppressWarnings("deprecation") // the former 30-day hops
final class Synthetic {
    static final double EPS = 0x1p-53;

    private Synthetic() {}

    /** How a motion answers {@code bound}. */
    enum Mode { TIGHT, EMPTY, LOOSE }

    /** A state as a function of seconds since the start. */
    interface Law {
        double[] at(double seconds);

        /** The least and greatest distance from the origin over {@code [t1, t2]} seconds. */
        double[] range(double t1, double t2);

        /** A bound on the acceleration. */
        double accel();

        /** The largest distance the law reaches, used for the error. */
        double reach(double t1, double t2);
    }

    static Law linear(Vector3 p, Vector3 v) {
        return new Law() {
            public double[] at(double s) {
                return new double[] {p.x() + v.x() * s, p.y() + v.y() * s, p.z() + v.z() * s,
                        v.x(), v.y(), v.z()};
            }

            public double[] range(double t1, double t2) {
                double vv = v.dot(v);
                double tau = vv == 0 ? t1 : Math.max(t1, Math.min(t2, -p.dot(v) / vv));
                double min = p.plus(v.scale(tau)).norm();
                double max = Math.max(p.plus(v.scale(t1)).norm(), p.plus(v.scale(t2)).norm());
                return new double[] {min, max};
            }

            public double accel() {
                return 0.0;
            }

            public double reach(double t1, double t2) {
                return range(t1, t2)[1];
            }
        };
    }

    /** Uniform circular motion in the xy plane: acceleration {@code ω² R}. */
    static Law circular(double radius, double omega, double phase) {
        return new Law() {
            public double[] at(double s) {
                double a = omega * s + phase;
                return new double[] {radius * Math.cos(a), radius * Math.sin(a), 0.0,
                        -radius * omega * Math.sin(a), radius * omega * Math.cos(a), 0.0};
            }

            public double[] range(double t1, double t2) {
                return new double[] {radius, radius};
            }

            public double accel() {
                return omega * omega * radius;
            }

            public double reach(double t1, double t2) {
                return radius;
            }
        };
    }

    /** A harmonic oscillator along x: acceleration {@code ω² A}. */
    static Law oscillator(double amplitude, double omega, double offsetY) {
        return new Law() {
            public double[] at(double s) {
                double a = omega * s;
                return new double[] {amplitude * Math.cos(a), offsetY, 0.0,
                        -amplitude * omega * Math.sin(a), 0.0, 0.0};
            }

            public double[] range(double t1, double t2) {
                return new double[] {Math.abs(offsetY), Math.hypot(amplitude, offsetY)};
            }

            public double accel() {
                return omega * omega * amplitude;
            }

            public double reach(double t1, double t2) {
                return Math.hypot(amplitude, offsetY);
            }
        };
    }

    /** A trajectory from a law, about {@code body} with no gravity. */
    static final class Motion implements Trajectory {
        final String body;
        final long start;
        final Law law;
        final Mode mode;
        final long failFrom;
        final long[] splits;
        final double errorUlps;
        final AtomicLong atCalls = new AtomicLong();
        final AtomicLong boundCalls = new AtomicLong();

        Motion(String body, long start, Law law, Mode mode, long failFrom, long[] splits,
                double errorUlps) {
            this.body = body;
            this.start = start;
            this.law = law;
            this.mode = mode;
            this.failFrom = failFrom;
            this.splits = splits;
            this.errorUlps = errorUlps;
        }

        Motion mode(Mode m) {
            return new Motion(body, start, law, m, failFrom, splits, errorUlps);
        }

        Motion failingFrom(long t) {
            return new Motion(body, start, law, mode, t, splits, errorUlps);
        }

        Motion splitAt(long... at) {
            return new Motion(body, start, law, mode, failFrom, at, errorUlps);
        }

        Motion shifted(long micros) {
            return new Motion(body, start - micros, law, mode, failFrom, splits, errorUlps);
        }

        double seconds(long t) {
            return (t - start) / 1e6;
        }

        public long start() {
            return start;
        }

        public Segment segment(long t) {
            if (t < start) {
                throw new IllegalArgumentException("before start");
            }
            long s = start;
            long e = Long.MAX_VALUE;
            Segment.Cause cause = Segment.Cause.ANCHOR;
            for (long split : splits) {
                if (split <= t) {
                    s = split;
                    cause = Segment.Cause.REANCHOR;
                } else {
                    e = Math.min(e, split);
                }
            }
            return new Segment(s, e, body, 0.0, "test:motion", true, cause);
        }

        public TrajectoryResult at(long t) {
            atCalls.incrementAndGet();
            if (t < start) {
                throw new IllegalArgumentException("before start");
            }
            if (t >= failFrom) {
                return new TrajectoryResult.Failure("test failure");
            }
            double[] s = law.at(seconds(t));
            return new TrajectoryResult.Success(new AstroState(body, t,
                    new StateVector(new Vector3(s[0], s[1], s[2]), new Vector3(s[3], s[4], s[5]))),
                    OptionalDouble.empty(), true);
        }

        public Optional<Bound> bound(long from, long to) {
            boundCalls.incrementAndGet();
            if (from < start || from > to || to > segment(from).end()) {
                throw new IllegalArgumentException("bad bound arguments");
            }
            if (mode == Mode.EMPTY) {
                return Optional.empty();
            }
            double t1 = seconds(from);
            double t2 = seconds(to);
            double[] r = law.range(t1, t2);
            double reach = law.reach(t1, t2);
            double error = errorUlps * EPS * Math.max(reach, 1.0);
            double min = r[0] * (1 - 1e-9);
            double max = r[1] * (1 + 1e-9) + 1e-9;
            double accel = law.accel();
            if (mode == Mode.LOOSE) {
                min = min / 2;
                max = max * 2 + 100;
                accel = accel * 3 + 1e-3;
                error = error * 4;
            }
            return Optional.of(new Bound(min, max, accel, error));
        }

        long calls() {
            return atCalls.get() + boundCalls.get();
        }
    }

    static Motion motion(Law law) {
        return new Motion(BodyCatalog.EARTH, 0, law, Mode.TIGHT, Long.MAX_VALUE, new long[0], 16.0);
    }

    static Motion motion(Law law, long start) {
        return new Motion(BodyCatalog.EARTH, start, law, Mode.TIGHT, Long.MAX_VALUE, new long[0],
                16.0);
    }

    /** Wraps a trajectory and counts the calls made to it. */
    static final class Counting implements Trajectory {
        final Trajectory inner;
        final AtomicLong calls = new AtomicLong();

        Counting(Trajectory inner) {
            this.inner = inner;
        }

        public long start() {
            return inner.start();
        }

        public Segment segment(long t) {
            return inner.segment(t);
        }

        public TrajectoryResult at(long t) {
            calls.incrementAndGet();
            return inner.at(t);
        }

        public Optional<Bound> bound(long from, long to) {
            calls.incrementAndGet();
            return inner.bound(from, to);
        }
    }

    static List<Long> list(long... values) {
        List<Long> out = new ArrayList<>();
        for (long v : values) {
            out.add(v);
        }
        return out;
    }
}
