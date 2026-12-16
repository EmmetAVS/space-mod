package core03;

import java.util.Random;
import spacemod.frames.AstroState;
import spacemod.frames.Rotation;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Seeded generators of inputs inside the supported range of task spec R9. */
final class Gen {
    static final String BODY = "test:body";

    final Random rnd;

    Gen(long seed) {
        rnd = new Random(seed);
    }

    double uniform(double lo, double hi) {
        return lo + (hi - lo) * rnd.nextDouble();
    }

    double logUniform(double loExp, double hiExp) {
        return Math.pow(10, uniform(loExp, hiExp));
    }

    Vector3 unit() {
        while (true) {
            double x = rnd.nextGaussian();
            double y = rnd.nextGaussian();
            double z = rnd.nextGaussian();
            double n = Math.sqrt(x * x + y * y + z * z);
            if (n > 1e-6) {
                return new Vector3(x / n, y / n, z / n);
            }
        }
    }

    Vector3 axisAligned(double magnitude) {
        double s = rnd.nextBoolean() ? magnitude : -magnitude;
        return switch (rnd.nextInt(3)) {
            case 0 -> new Vector3(s, 0, 0);
            case 1 -> new Vector3(0, s, 0);
            default -> new Vector3(0, 0, s);
        };
    }

    Vector3 ofNorm(double magnitude) {
        return unit().scale(magnitude);
    }

    /** A vector of norm at most {@code r}, direction and size random. */
    Vector3 within(double r) {
        return ofNorm(r * 0.999999 * Math.cbrt(rnd.nextDouble()));
    }

    Vector3 spread(double maxExp) {
        int k = rnd.nextInt(100);
        if (k < 4) {
            return Vector3.ZERO;
        }
        if (k < 12) {
            return ofNorm(logUniform(-9, -3));
        }
        if (k < 20) {
            return axisAligned(logUniform(-3, maxExp));
        }
        return ofNorm(logUniform(-3, maxExp));
    }

    /** Position, anchor or reference point: norm at most 10^15.6. */
    Vector3 pos() {
        return spread(15.6);
    }

    /** Velocity: norm at most 10^8.6. */
    Vector3 vel() {
        return spread(8.6);
    }

    /** Usually unrelated to {@code base}, often very close to it (cancellation), sometimes equal. */
    Vector3 posNear(Vector3 base) {
        int k = rnd.nextInt(100);
        if (k < 40) {
            return pos();
        }
        if (k < 45) {
            return base;
        }
        return base.plus(ofNorm(logUniform(-6, 6)));
    }

    Vector3 velNear(Vector3 base) {
        int k = rnd.nextInt(100);
        if (k < 40) {
            return vel();
        }
        if (k < 45) {
            return base;
        }
        return base.plus(ofNorm(logUniform(-6, 3)));
    }

    long instant() {
        int k = rnd.nextInt(100);
        if (k < 5) {
            return 0;
        }
        if (k < 7) {
            return rnd.nextBoolean() ? 10_000_000_000_000_000L : -10_000_000_000_000_000L;
        }
        long m = (long) logUniform(0, 16);
        return rnd.nextBoolean() ? m : -m;
    }

    Rotation rotation() {
        int k = rnd.nextInt(100);
        double h = Math.sqrt(0.5);
        if (k < 3) {
            return Rotation.IDENTITY;
        }
        if (k < 8) {
            return switch (rnd.nextInt(3)) {
                case 0 -> new Rotation(h, rnd.nextBoolean() ? h : -h, 0, 0);
                case 1 -> new Rotation(h, 0, rnd.nextBoolean() ? h : -h, 0);
                default -> new Rotation(h, 0, 0, rnd.nextBoolean() ? h : -h);
            };
        }
        if (k < 14) {
            double a = logUniform(-12, -3);
            Vector3 ax = unit().scale(Math.sin(a / 2));
            return new Rotation(Math.cos(a / 2), ax.x(), ax.y(), ax.z());
        }
        if (k < 20) {
            double a = Math.PI - (rnd.nextBoolean() ? 0 : logUniform(-12, -3));
            Vector3 ax = unit().scale(Math.sin(a / 2));
            return new Rotation(Math.cos(a / 2), ax.x(), ax.y(), ax.z());
        }
        double[] c = unitQuaternion();
        double s = k < 30 ? 1 + uniform(-0.9e-6, 0.9e-6) : 1;
        return new Rotation(c[0] * s, c[1] * s, c[2] * s, c[3] * s);
    }

    double[] unitQuaternion() {
        while (true) {
            double w = rnd.nextGaussian();
            double x = rnd.nextGaussian();
            double y = rnd.nextGaussian();
            double z = rnd.nextGaussian();
            double n = Math.sqrt(w * w + x * x + y * y + z * z);
            if (n > 1e-6) {
                return new double[] {w / n, x / n, y / n, z / n};
            }
        }
    }

    Vector3 omega() {
        int k = rnd.nextInt(100);
        if (k < 10) {
            return Vector3.ZERO;
        }
        double m = logUniform(-11.99, 0.999);
        return k < 18 ? axisAligned(m) : ofNorm(m);
    }

    double rate() {
        int k = rnd.nextInt(100);
        if (k < 12) {
            return 0;
        }
        if (k < 15) {
            return rnd.nextBoolean() ? 10 : -10;
        }
        double m = logUniform(-12, 0.999);
        return rnd.nextBoolean() ? m : -m;
    }

    double angle() {
        int k = rnd.nextInt(100);
        if (k < 5) {
            return 0;
        }
        if (k < 7) {
            return rnd.nextBoolean() ? 10 : -10;
        }
        return uniform(-10, 10);
    }

    static AstroState astro(String body, long t, Vector3 r, Vector3 v) {
        return new AstroState(body, t, new StateVector(r, v));
    }
}
