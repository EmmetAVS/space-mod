import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;
import region02.math.Decisions;
import region02.math.Lvlh;
import region02.math.Scenarios;
import region02.math.DecisionSimulator;
import region02.math.Thresholds;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.coast.Placement;
import spacemod.events.EventSearch;
import spacemod.events.Subject;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.KeplerCoast;

/** Evidence for REGION-03's interaction rule; see README.md. Not product code. */
public final class RegionRuleStudy {
    static final double T = 20;                 // s a pair must be predicted to stay within merge range
    static final double RADIUS = Math.sqrt(7 * 7 + 5 * 5 + 13 * 13) / 2;   // the placeholder craft
    static final int[] VIEWS = {2, 4, 10, 16, 32};

    static double merge(int view) {
        return Math.max(16 * view + 32, 96);
    }

    static double split(int view) {
        return merge(view) + 128;
    }

    static AstroState at(CoastingOrbit orbit, long t) {
        return ((CoastingOrbit.At) orbit.stateAt(t)).state();
    }

    static double gap(AstroState a, AstroState b, double radii) {
        return b.state().position().minus(a.state().position()).norm() - radii;
    }

    static boolean stays(CoastingOrbit a, CoastingOrbit b, double limit, double radii, long t) {
        for (int s = 1; s <= T; s++) {
            long u = t + s * 1_000_000L;
            if (gap(at(a, u), at(b, u), radii) > limit) {
                return false;
            }
        }
        return true;
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT);
        rule();
        turningPairs();
        scenarios();
        slowContact();
        braking();
        events();
        recentring();
        cost();
    }

    static void rule() {
        System.out.println("A. The rule, by the server's view distance (gap between bounding spheres, m)");
        for (int v : VIEWS) {
            System.out.printf("  view %2d: tracked to %3d, merge %3.0f, split %3.0f, "
                    + "head-on pass merges below %4.1f m/s, slow contact covered to %4.1f m/s%n",
                    v, 16 * v, merge(v), split(v), 2 * (merge(v) + 2 * RADIUS) / T, merge(v) / T);
        }
    }

    /** Two craft on one circular orbit, a constant distance apart: only the direction between them turns. */
    static void turningPairs() {
        System.out.println("B. A pair a constant distance apart along one 400 km orbit, two orbits, "
                + "distances 150 to 400 m in steps of 1 m");
        Body earth = Bodies.CATALOG.body(BodyCatalog.EARTH);
        for (double inclination : new double[] {0, 23.4, 52, 75, 90}) {
            AstroState a = new AstroState(earth.id(), 0,
                    Placement.circular(earth, Scenarios.ALTITUDE, inclination));
            double period = 2 * Math.PI / Lvlh.rate(a);
            CoastingOrbit first = new CoastingOrbit(a, Bodies.CATALOG);
            int[][] out = IntStream.rangeClosed(150, 400).parallel().mapToObj(d -> {
                // The same orbit, d metres ahead: the state the first craft has d / v later.
                long later = Math.round(d / a.state().velocity().norm() * 1e6);
                AstroState ahead = new AstroState(earth.id(), 0, at(first, later).state());
                CoastingOrbit second = new CoastingOrbit(ahead, Bodies.CATALOG);
                boolean box = false;
                boolean sphere = false;
                int boxChanges = 0;
                int sphereChanges = 0;
                for (long s = 0; s <= 2 * period; s++) {
                    AstroState p = at(first, s * 1_000_000);
                    AstroState q = at(second, s * 1_000_000);
                    Decisions.Separation sep = Decisions.separation(p, q);
                    boolean nextBox = box ? sep.within(320, 224) : sep.within(192, 128);
                    boolean nextSphere = gap(p, q, 0) <= (sphere ? 320 : 192);
                    boxChanges += nextBox != box && s > 0 ? 1 : 0;
                    sphereChanges += nextSphere != sphere && s > 0 ? 1 : 0;
                    box = nextBox;
                    sphere = nextSphere;
                }
                return new int[] {d, boxChanges, sphereChanges};
            }).toArray(int[][]::new);
            int least = 0;
            int most = 0;
            int worst = 0;
            int sphere = 0;
            for (int[] row : out) {
                if (row[1] > 1) {
                    least = least == 0 ? row[0] : least;
                    most = row[0];
                    worst = Math.max(worst, row[1]);
                }
                sphere = Math.max(sphere, row[2]);
            }
            System.out.printf("  inclination %4.1f: separate horizontal/vertical limits: %s; one distance: "
                    + "at most %d changes%n", inclination, worst == 0 ? "no pair changes more than once"
                    : "pairs " + least + " to " + most + " m apart change region up to " + worst + " times", sphere);
        }
    }

    /** REGION-02's scenarios with the new rule. */
    static void scenarios() {
        System.out.println("C. REGION-02's scenarios: M merge, S split. First column: REGION-02's limits "
                + "(criterion off); then the new rule (criterion on) by view distance");
        for (Scenarios.Scenario scenario : Scenarios.all()) {
            StringBuilder line = new StringBuilder(String.format("  %-16s", scenario.name()));
            line.append(String.format("%-8s", DecisionSimulator.run(scenario, Thresholds.DEFAULT, 0).pattern()));
            for (int v : VIEWS) {
                line.append(String.format(" %2d:%-7s", v, play(scenario, v)));
            }
            System.out.println(line.toString().stripTrailing());
        }
    }

    private static String play(Scenarios.Scenario scenario, int view) {
        List<CoastingOrbit> craft = new ArrayList<>();
        Scenarios.states(scenario, Scenarios.reference(0))
                .forEach(s -> craft.add(new CoastingOrbit(s, Bodies.CATALOG)));
        int n = craft.size();
        int[] region = IntStream.range(0, n).toArray();
        StringBuilder out = new StringBuilder();
        if (scenario.name().startsWith("depart")) {
            return "-";                          // thrust: section E covers it
        }
        for (long tick = 0; tick <= Math.round(scenario.seconds() * 20); tick++) {
            long t = tick * 50_000;
            for (Scenarios.Action action : scenario.actions()) {
                if (Math.round(action.at() * 20) == tick && action instanceof Scenarios.Kick kick) {
                    craft.set(kick.craft(), new CoastingOrbit(DecisionSimulator.kicked(
                            at(craft.get(kick.craft()), t), 0, kick.velocity()), Bodies.CATALOG));
                }
            }
            // Split: groups linked within the split distance.
            int[] next = new int[n];
            for (int i = 0; i < n; i++) {
                next[i] = i;
            }
            for (boolean changed = true; changed;) {
                changed = false;
                for (int i = 0; i < n; i++) {
                    for (int j = 0; j < n; j++) {
                        if (region[i] == region[j] && next[j] > next[i]
                                && gap(at(craft.get(i), t), at(craft.get(j), t), 2 * RADIUS) <= split(view)) {
                            next[j] = next[i];
                            changed = true;
                        }
                    }
                }
            }
            long before = IntStream.of(region).distinct().count();
            long after = IntStream.of(next).distinct().count();
            out.append("S".repeat((int) (after - before)));
            region = next;
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    if (region[i] != region[j]
                            && gap(at(craft.get(i), t), at(craft.get(j), t), 2 * RADIUS) <= merge(view)
                            && stays(craft.get(i), craft.get(j), merge(view), 2 * RADIUS, t)) {
                        int from = Math.max(region[i], region[j]);
                        int to = Math.min(region[i], region[j]);
                        for (int k = 0; k < n; k++) {
                            region[k] = region[k] == from ? to : region[k];
                        }
                        out.append('M');
                    }
                }
            }
        }
        return out.length() == 0 ? "none" : out.toString();
    }

    /** Coasting pairs that touch slowly: how long before contact are they in one region? */
    static void slowContact() {
        System.out.println("D. Coasting pairs that touch at up to merge/20 s, 4,000 random contacts for each view "
                + "distance: seconds spent in one region before contact");
        for (int v : VIEWS) {
            double limit = merge(v);
            double[] lead = IntStream.range(0, 4000).parallel().mapToDouble(i -> {
                Random random = new Random(1000L * v + i);
                AstroState a = new AstroState(BodyCatalog.EARTH, 0, Placement.circular(
                        Bodies.CATALOG.body(BodyCatalog.EARTH), Scenarios.ALTITUDE, random.nextDouble() * 180));
                Vector3 side = direction(random);
                Vector3 way = direction(random);
                way = way.dot(side) > 0 ? way.scale(-1) : way;          // closing
                double u = limit / T * Math.max(0.02, random.nextDouble());
                AstroState b = new AstroState(a.body(), 0, new StateVector(
                        a.state().position().plus(side.scale(2 * RADIUS)), a.state().velocity().plus(way.scale(u))));
                CoastingOrbit p = new CoastingOrbit(a, Bodies.CATALOG);
                CoastingOrbit q = new CoastingOrbit(b, Bodies.CATALOG);
                // Backwards from contact; merged since the earliest second that qualifies without a split after it.
                double since = stays(p, q, limit, 2 * RADIUS, 0) ? 0 : -1;
                for (int s = 1; s <= 600; s++) {
                    double g = gap(at(p, -s * 1_000_000L), at(q, -s * 1_000_000L), 2 * RADIUS);
                    if (g > split(v)) {
                        break;
                    }
                    if (g <= limit && stays(p, q, limit, 2 * RADIUS, -s * 1_000_000L)) {
                        since = s;
                    }
                }
                return since;
            }).toArray();
            double least = Double.POSITIVE_INFINITY;
            int never = 0;
            for (double x : lead) {
                never += x < 0 ? 1 : 0;
                least = x >= 0 ? Math.min(least, x) : least;
            }
            System.out.printf("  view %2d, contact up to %4.1f m/s: never in one region %d, shortest %2.0f s "
                    + "(600 s is the most looked at)%n", v, limit / T, never, least);
        }
    }

    private static Vector3 direction(Random random) {
        Vector3 v = new Vector3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
        return v.scale(1 / v.norm());
    }

    /** A pilot who arrives fast and brakes at the last moment at full thrust, along a straight line. */
    static void braking() {
        System.out.println("E. Arriving at speed and braking at 20 m/s2 to touch at 3 m/s: seconds in one region "
                + "before contact (straight line)");
        for (int v : VIEWS) {
            StringBuilder line = new StringBuilder(String.format("  view %2d:", v));
            for (double arrive : new double[] {5, 10, 20, 50, 100}) {
                double lead = 0;
                for (double before = 0; before < 200; before += 0.05) {
                    double speed = Math.min(arrive, 3 + 20 * before);
                    double brake = (arrive - 3) / 20;
                    double g = before <= brake ? 3 * before + 10 * before * before
                            : 3 * brake + 10 * brake * brake + arrive * (before - brake);
                    // Coasting on from here, through the other craft and out of merge range.
                    double stay = (g + 4 * RADIUS + merge(v)) / speed;
                    if (g > merge(v)) {
                        break;
                    }
                    if (stay >= T) {
                        lead = before;
                    }
                }
                line.append(String.format("  from %3.0f m/s %5.2f s", arrive, lead));
            }
            System.out.println(line);
        }
    }

    /** The rule expressed as CORE-07 range events: merge at the entry whose exit is at least T later. */
    static void events() {
        System.out.println("F. The merge instant from CORE-07's range crossings and from checking every tick");
        EventSearch search = new EventSearch(Bodies.CATALOG);
        AstroState reference = Scenarios.reference(0);
        Random random = new Random(5);
        int agree = 0;
        int merges = 0;
        int runs = 200;
        double limit = merge(10) + 2 * RADIUS;
        for (int i = 0; i < runs; i++) {
            Vector3 from = direction(random).scale(400 + 200 * random.nextDouble());
            Vector3 aim = direction(random).scale(200 * random.nextDouble());
            double speed = 2 + 38 * random.nextDouble();
            Vector3 way = aim.minus(from);
            AstroState b = Lvlh.state(reference, from, way.scale(speed / way.norm()));
            CoastingOrbit p = new CoastingOrbit(reference, Bodies.CATALOG);
            CoastingOrbit q = new CoastingOrbit(b, Bodies.CATALOG);
            long end = 600_000_000L;
            List<Long> crossings = search.crossings(
                    Subject.object(new UUID(0, 1), new KeplerCoast(Bodies.CATALOG, reference, false)),
                    Subject.object(new UUID(0, 2), new KeplerCoast(Bodies.CATALOG, b, false)),
                    limit, 0, end + 30_000_000L).instants();
            long predicted = -1;
            for (int k = 0; k < crossings.size() && predicted < 0; k += 2) {
                long out = k + 1 < crossings.size() ? crossings.get(k + 1) : Long.MAX_VALUE;
                if (out - crossings.get(k) >= (long) (T * 1e6)) {
                    predicted = crossings.get(k);
                }
            }
            long ticked = -1;
            for (long t = 0; t <= end && ticked < 0; t += 50_000) {
                if (gap(at(p, t), at(q, t), 0) <= limit && stays(p, q, limit, 0, t)) {
                    ticked = t;
                }
            }
            merges += ticked >= 0 ? 1 : 0;
            // The first tick at or after the entry; a pair that stays T to within one tick may differ.
            agree += predicted < 0 && ticked < 0 || predicted > 0 && ticked >= predicted
                    && ticked - predicted < 50_000 ? 1 : 0;
        }
        System.out.printf("  %d random passes, %d merge, %d agree to the tick%n", runs, merges, agree);
    }

    /** One craft under steady thrust, straight line, the region recentred past 64 blocks, 2 s apart at least. */
    static void recentring() {
        System.out.println("G. One craft thrusting for 60 s, recentred past 64 blocks and at most every 2 s");
        for (double a : new double[] {1, 5, 20, 40, 60}) {
            double x = 0;
            double u = 0;
            double last = -10;
            int jumps = 0;
            double longest = 0;
            double fastest = 0;
            for (int tick = 1; tick <= 1200; tick++) {
                x += u * 0.05 + a * 0.00125;
                u += a * 0.05;
                fastest = Math.max(fastest, u);
                if (x > 64 && tick * 0.05 - last >= 2) {
                    jumps++;
                    longest = Math.max(longest, x);
                    last = tick * 0.05;
                    x = 0;
                    u = 0;
                }
            }
            System.out.printf("  %2.0f m/s2: %2d jumps, longest %3.0f blocks, fastest native motion %3.0f m/s%n",
                    a, jumps, longest, fastest);
        }
    }

    /** Every craft's state and its distance to ten regions of one craft, each tick, one thread. */
    static void cost() {
        System.out.println("H. Cost of checking every craft against ten regions directly, each tick, one thread");
        Random random = new Random(3);
        Body earth = Bodies.CATALOG.body(BodyCatalog.EARTH);
        for (int n : new int[] {50, 200, 1000}) {
            List<CoastingOrbit> craft = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                craft.add(new CoastingOrbit(new AstroState(earth.id(), 0, Placement.circular(earth,
                        300_000 + 1_700_000 * random.nextDouble(), 180 * random.nextDouble())), Bodies.CATALOG));
            }
            double best = Double.POSITIVE_INFINITY;
            int near = 0;
            for (int round = 0; round < 5; round++) {
                long start = System.nanoTime();
                for (int tick = 0; tick < 100; tick++) {
                    long t = 1_000_000_000L + tick * 50_000L;
                    List<AstroState> now = new ArrayList<>(n);
                    craft.forEach(c -> now.add(at(c, t)));
                    for (int r = 0; r < 10; r++) {
                        for (AstroState s : now) {
                            near += gap(now.get(r), s, 0) < 200 ? 1 : 0;
                        }
                    }
                }
                best = Math.min(best, (System.nanoTime() - start) / 1e6 / 100);
            }
            System.out.printf("  %4d craft: %.3f ms a tick%s%n", n, best, near < 0 ? "!" : "");
        }
    }
}
