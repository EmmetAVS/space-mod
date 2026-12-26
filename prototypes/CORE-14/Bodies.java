package spacemod.orbit;

import spacemod.bodies.BodyCatalog;

/** How far the catalog's bodies, which stay as they are, end up from exact two-body motion. */
final class Bodies {
    public static void main(String[] args) {
        BodyCatalog c = new BodyCatalog();
        for (String id : new String[] {BodyCatalog.EARTH, BodyCatalog.MOON}) {
            double mu = c.body(c.body(id).parentId()).mu();
            StateVector s = c.state(id, 0);
            for (double years : new double[] {1, 285, 1000, 100_000, 146_000}) {
                double worst = 0;
                for (int i = 0; i < 40; i++) {
                    long t = (long) (years * Orbits.YEAR) - i * Orbits.YEAR / 40;
                    worst = Math.max(worst, new Ref(s, mu).at(t).positionError(c.state(id, t).position()));
                }
                System.out.printf("%s after %.0f years: %.3g m%n", id, years, worst);
            }
        }
    }
}
