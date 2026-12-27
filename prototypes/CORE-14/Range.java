package spacemod.orbit;

import java.util.Comparator;
import java.util.SplittableRandom;
import java.util.stream.LongStream;

/** Error over the proposed limit, over CORE-01's whole supported range and any elapsed time. */
final class Range {
    record Hit(double ratio, String what, boolean refused) {}

    public static void main(String[] args) {
        long n = Long.parseLong(args[0]);
        double muLow = Double.parseDouble(args[1]);
        double muHigh = Double.parseDouble(args[2]);
        double rLow = Double.parseDouble(args[3]);
        double rHigh = Double.parseDouble(args[4]);
        // "month": at most 30 days, any distance. "scale": any time, sqrt(r^3/mu) at least 100 s at both ends.
        String mode = args.length > 5 ? args[5] : "";
        Hit[] hits = LongStream.range(0, n).parallel().mapToObj(i -> {
            SplittableRandom g = new SplittableRandom(i * 101 + 7);
            double mu = Orbits.logUniform(g, muLow, muHigh);
            double e = Sweep.ecc(g, g.nextInt(7));
            double nu = (2 * g.nextDouble() - 1) * (e < 1 ? Math.PI : Math.acos(-1 / e)) * 0.99999;
            double r0 = Orbits.logUniform(g, rLow, rHigh);
            double rp = r0 * (1 + e * Math.cos(nu)) / (1 + e);
            StateVector s = Orbits.conic(g, mu, rp, e, nu);
            if (mode.equals("radial")) {
                // Straight up or down, or at rest, up to twice the escape speed.
                Vector3 up = g.nextBoolean() ? Orbits.unit(g) : new Vector3(0, 1, 0);
                double w = g.nextInt(4) == 0 ? 0 : (2 * g.nextDouble() - 1) * 2 * Math.sqrt(2 * mu / r0);
                double side = g.nextInt(3) == 0 ? Orbits.logUniform(g, 1e-20, 1e-3) * Math.sqrt(mu / r0) : 0;
                s = new StateVector(up.scale(r0), up.scale(w).plus(Orbits.unit(g).scale(side)));
                rp = 0;
            }
            long t = switch (g.nextInt(3)) {
                case 0 -> g.nextLong(Long.MAX_VALUE);
                case 1 -> (long) Orbits.logUniform(g, 1, mode.equals("radial") ? 1e10 : 9e18);
                default -> Long.MAX_VALUE - g.nextLong(1000);
            };
            LongCoast coast = new LongCoast(s, mu);
            if (mode.equals("month")) {
                t = 1 + t % 2_592_000_000_000L;
            }
            if (rp > 0 && g.nextBoolean()) {
                // Close to a periapsis passage.
                double k = coast.period == null ? 0 : Math.rint(t / 1e6 / coast.period.hi());
                double near = Math.sqrt(rp * rp * rp / mu) * Orbits.logUniform(g, 1e-3, 1e3) * (g.nextBoolean() ? 1 : -1);
                DD x = DD.of(near).minus(coast.start);
                if (coast.period != null) {
                    x = x.plus(coast.period.times(DD.of(k)));
                }
                double us = x.hi() * 1e6;
                if (us >= 1 && us < (mode.equals("month") ? 2.592e12 : 9.2e18)) {
                    t = (long) us;
                }
            }
            if ((mode.equals("scale") || mode.equals("radial")) && r0 * Math.sqrt(r0 / mu) < 100) {
                return new Hit(-1, "", false);
            }
            StateVector out = coast.at(t);
            if ((mode.equals("scale") || mode.equals("radial")) && out != null) {
                double d = out.position().norm();
                if (d * Math.sqrt(d / mu) < 100) {
                    return new Hit(-1, "", false);
                }
            }
            if (out == null) {
                return new Hit(0, "", true);
            }
            Ref ref = new Ref(s, mu).at(t);
            double pr = ref.positionError(out.position()) / (0.01 + 1e-14 * Math.max(r0, ref.distance()));
            double vr = ref.velocityError(out.velocity()) / (1e-5 + 1e-14 * Math.max(s.velocity().norm(), ref.speed()));
            double w = Math.max(pr, vr);
            return new Hit(Double.isFinite(w) ? w : Double.POSITIVE_INFINITY, String.format("pos %.3g vel %.3g mu=%.3g r0=%.3g e-1=%.3g rp=%.3g t=%.3g s", pr, vr, mu, r0, e - 1, rp, t / 1e6), false);
        }).toArray(Hit[]::new);
        System.out.printf("%s n=%d refused=%d over=%d%n", mode, java.util.Arrays.stream(hits).filter(h -> h.ratio() >= 0).count(), java.util.Arrays.stream(hits).filter(Hit::refused).count(),
                java.util.Arrays.stream(hits).filter(h -> h.ratio() > 1).count());
        java.util.Arrays.stream(hits).sorted(Comparator.comparingDouble(Hit::ratio).reversed()).limit(4)
                .forEach(h -> System.out.println("  " + h.what()));
    }
}
