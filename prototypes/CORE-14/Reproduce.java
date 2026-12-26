package spacemod.orbit;

import java.util.SplittableRandom;
import java.util.stream.IntStream;
import spacemod.frames.AstroState;
import spacemod.motion.CoastResult;
import spacemod.motion.ExactPropagation;
import spacemod.motion.HopCoast;

/** The roadmap's planning evidence: hop chain, one call, and the prototype, after some years. */
final class Reproduce {
    record Case(String name, double mu, double rp, double ra) {}

    public static void main(String[] args) {
        int orbits = args.length > 1 ? Integer.parseInt(args[1]) : 200;
        Case[] cases = {
            new Case("Earth 400 km", Orbits.EARTH, Orbits.R_EARTH + 400e3, Orbits.R_EARTH + 400e3),
            new Case("Earth 400 x 35,786 km", Orbits.EARTH, Orbits.R_EARTH + 400e3, Orbits.R_EARTH + 35_786e3),
            new Case("geostationary", Orbits.EARTH, 42_164_000, 42_164_000),
            new Case("Earth 400 x 400,000 km", Orbits.EARTH, Orbits.R_EARTH + 400e3, Orbits.R_EARTH + 4e8),
            new Case("Moon 100 km", Orbits.MOON, Orbits.R_MOON + 1e5, Orbits.R_MOON + 1e5),
            new Case("Sun 1 au", Orbits.SUN, Orbits.AU, Orbits.AU),
            new Case("Sun 0.05 x 5 au", Orbits.SUN, 0.05 * Orbits.AU, 5 * Orbits.AU)};
        for (String y : args[0].split(",")) {
            long years = Long.parseLong(y);
            System.out.printf("after %d years: worst position error, m (hops | one call | prototype), then velocity, m/s%n", years);
            for (Case c : cases) {
                double[][] w = IntStream.range(0, orbits).parallel().mapToObj(i -> {
                    SplittableRandom g = new SplittableRandom(1000 + i);
                    double e = (c.ra - c.rp) / (c.ra + c.rp);
                    StateVector s = Orbits.conic(g, c.mu, c.rp, e, 2 * Math.PI * g.nextDouble());
                    long t = years * Orbits.YEAR - g.nextLong(Orbits.YEAR);
                    Ref ref = new Ref(s, c.mu).at(t);
                    StateVector hop = ((CoastResult.Success) HopCoast.stateAt(new AstroState("b", 0, s), c.mu, t)).state().state();
                    StateVector one = ((PropagationResult.Success) ExactPropagation.propagate(s, c.mu, t)).state();
                    StateVector now = new LongCoast(s, c.mu).at(t);
                    return new double[] {ref.positionError(hop.position()), ref.positionError(one.position()),
                        ref.positionError(now.position()), ref.velocityError(hop.velocity()),
                        ref.velocityError(one.velocity()), ref.velocityError(now.velocity())};
                }).toArray(double[][]::new);
                double[] m = new double[6];
                for (double[] x : w) {
                    for (int i = 0; i < 6; i++) {
                        m[i] = Math.max(m[i], x[i]);
                    }
                }
                System.out.printf("  %-24s %9.3g | %9.3g | %9.3g    %9.3g | %9.3g | %9.3g%n", c.name, m[0], m[1], m[2], m[3], m[4], m[5]);
            }
        }
    }
}
