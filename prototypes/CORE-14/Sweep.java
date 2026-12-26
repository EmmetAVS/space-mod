package spacemod.orbit;

import java.util.SplittableRandom;
import java.util.stream.LongStream;

/** Accuracy of the prototype by family of orbits, for any elapsed time a long can hold. */
final class Sweep {
    static final double U = 0x1p-53;
    static final String[] NAMES = {"circular, e < 1e-3", "e < 0.72", "0.72 to 0.99", "0.99 to 1 - 1e-12",
        "1 +- 1e-9 .. 1e-16", "hyperbola 1 + 1e-9 .. 1.01", "hyperbola 1.01 .. 10"};

    static double ecc(SplittableRandom g, int kind) {
        return switch (kind) {
            case 0 -> g.nextInt(8) == 0 ? 0 : Orbits.logUniform(g, 1e-17, 1e-3);
            case 1 -> 0.72 * g.nextDouble();
            case 2 -> 0.72 + 0.27 * g.nextDouble();
            case 3 -> 1 - Orbits.logUniform(g, 1e-12, 1e-2);
            case 4 -> g.nextInt(8) == 0 ? 1 : 1 + (g.nextBoolean() ? 1 : -1) * Orbits.logUniform(g, 1e-16, 1e-9);
            case 5 -> 1 + Orbits.logUniform(g, 1e-9, 1e-2);
            default -> 1.01 + 8.98 * g.nextDouble();
        };
    }

    public static void main(String[] args) {
        long n = Long.parseLong(args[0]);
        // Lowest periapsis, in radii. 0.5 is the edge of CORE-07's smooth range.
        double lowest = args.length > 1 ? Double.parseDouble(args[1]) : 0.5;
        String[] body = {"Earth", "Moon", "Sun"};
        double[] mu = {Orbits.EARTH, Orbits.MOON, Orbits.SUN};
        double[] radius = {Orbits.R_EARTH, Orbits.R_MOON, Orbits.R_SUN};
        System.out.println("worst: position m, over u|r|, over u max(|r0|,|r|) | velocity m/s, over u|v|, over u max | nulls");
        for (int b = 0; b < 3; b++) {
            for (int kind = 0; kind < NAMES.length; kind++) {
                final int bb = b;
                final int k = kind;
                double[] w = LongStream.range(0, n).parallel().mapToObj(i -> {
                    SplittableRandom g = new SplittableRandom(i * 977 + k * 31 + bb);
                    double e = ecc(g, k);
                    double rp = radius[bb] * Orbits.logUniform(g, lowest, bb == 2 ? 2000 : 200);
                    double nu;
                    double max = e < 1 ? Math.PI : Math.acos(-1 / e);
                    nu = (2 * g.nextDouble() - 1) * max * (g.nextBoolean() ? 1 : 0.999999);
                    StateVector s = Orbits.conic(g, mu[bb], rp, e, nu);
                    double r0 = s.position().norm();
                    if (!(r0 < 1.5e13) || !s.velocity().isFinite()) {
                        return new double[8];
                    }
                    long t = switch (g.nextInt(4)) {
                        case 0 -> g.nextLong(Long.MAX_VALUE);
                        case 1 -> (1L << 62) - g.nextLong(1_000_000_000L);
                        case 2 -> (long) Orbits.logUniform(g, 1, 1e18);
                        default -> -g.nextLong(100_000);
                    };
                    LongCoast coast = new LongCoast(s, mu[bb]);
                    if (coast.period != null && g.nextBoolean()) {
                        // Near a periapsis passage, where timing matters most.
                        double p = coast.period.hi();
                        double kk = Math.rint(t / 1e6 / p);
                        double near = Orbits.logUniform(g, 1e-6, 1e-1) * (g.nextBoolean() ? 1 : -1);
                        DD at = coast.period.times(DD.of(kk)).minus(coast.start).plus(DD.of(near * p));
                        double us = at.hi() * 1e6;
                        if (Math.abs(us) < 9e18) {
                            t = (long) us;
                        }
                    }
                    StateVector out = coast.at(t);
                    if (out == null) {
                        return new double[] {0, 0, 0, 0, 0, 0, 1, 0};
                    }
                    Ref ref = new Ref(s, mu[bb]).at(t);
                    double pe = ref.positionError(out.position());
                    double ve = ref.velocityError(out.velocity());
                    double d = ref.distance();
                    double sp = ref.speed();
                    return new double[] {pe, pe / (U * d), pe / (U * Math.max(d, r0)), ve, ve / (U * sp),
                        ve / (U * Math.max(sp, s.velocity().norm())), 0, 1};
                }).reduce(new double[8], (x, y) -> {
                    double[] z = new double[8];
                    for (int i = 0; i < 8; i++) {
                        z[i] = i < 6 ? Math.max(x[i], y[i]) : x[i] + y[i];
                    }
                    return z;
                });
                System.out.printf("%-6s %-27s %9.3g %7.3g %7.3g | %9.3g %7.3g %7.3g | %.0f of %.0f%n", body[b], NAMES[kind],
                        w[0], w[1], w[2], w[3], w[4], w[5], w[6], w[6] + w[7]);
            }
        }
    }
}
