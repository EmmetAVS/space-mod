package body03;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Random;
import spacemod.bodies.BodyCatalog;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Constants and helpers. */
final class B {
    private B() {}

    static final BodyCatalog CATALOG = new BodyCatalog();
    static final String SUN = BodyCatalog.SUN;
    static final String EARTH = BodyCatalog.EARTH;
    static final String MOON = BodyCatalog.MOON;
    static final double MU_SUN = 1.3271244e20;
    static final double MU_EARTH = 3.98600435507e14;
    static final double MU_MOON = 4.902800118e12;
    static final double EPS = 0x1p-53;
    static final long S = 1_000_000L;
    static final long DAY = 86_400 * S;
    static final long YEAR = 36_525 * DAY / 100;
    static final double A_EARTH = 149_597_870_700.0;
    static final double A_MOON = 384_400_000.0;
    static final double E_EARTH = 0.0167086;
    static final double E_MOON = 0.0549;

    /** The one place the suite reads the orbit parameter from the catalog. */
    static double orbitMu(String id) {
        return CATALOG.orbitMu(id);
    }

    static Random rng(String name) {
        return new Random(Long.getLong("body03.seed", 3L) * 1_000_003L + name.hashCode());
    }

    static long logMicros(Random g, double lo, double hi) {
        return (long) Math.exp(Math.log(lo) + g.nextDouble() * (Math.log(hi) - Math.log(lo)));
    }

    static Vector3 v(double x, double y, double z) {
        return new Vector3(x, y, z);
    }

    static StateVector sv(Vector3 r, Vector3 v) {
        return new StateVector(r, v);
    }

    static BigDecimal dec(double x) {
        return new BigDecimal(x);
    }

    /** |p(t) - p(s) - v(s) tau| without rounding in the differences. */
    static double departure(StateVector s, StateVector t, long micros) {
        BigDecimal tau = BigDecimal.valueOf(micros).movePointLeft(6);
        double[][] c = {
            {s.position().x(), t.position().x(), s.velocity().x()},
            {s.position().y(), t.position().y(), s.velocity().y()},
            {s.position().z(), t.position().z(), s.velocity().z()}};
        BigDecimal sum = BigDecimal.ZERO;
        for (double[] k : c) {
            BigDecimal d = dec(k[1]).subtract(dec(k[0])).subtract(dec(k[2]).multiply(tau));
            sum = sum.add(d.multiply(d));
        }
        return sum.sqrt(MathContext.DECIMAL128).doubleValue();
    }

    /** (p(t+1) - p(t)) - (p(t) - p(t-1)), as CORE-11 R3 evaluates it. */
    static double secondDifference(Vector3 before, Vector3 at, Vector3 after) {
        return after.minus(at).minus(at.minus(before)).norm();
    }
}
