package spacemod.events;

import java.util.List;
import spacemod.bodies.BodyCatalog;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.trajectory.KeplerCoast;

/** Cost and results of event searches; run with and without the prototype classes beside it. */
final class Search {
    public static void main(String[] args) {
        BodyCatalog cat = CATALOG;
        double mu = 3.98600435507e14;
        double r1 = 6_771_008.8;
        double v1 = Math.sqrt(mu / r1);
        long day = 86_400_000_000L;
        KeplerCoast low = coast(cat, r1, 0, v1);
        KeplerCoast low2 = coast(cat, r1 + 20_000, 0, Math.sqrt(mu / (r1 + 20_000)));
        KeplerCoast tall = coast(cat, r1, 0, 1.31 * v1);
        KeplerCoast dip = coast(cat, 4e8, 0, 200);
        KeplerCoast out = coast(cat, r1, 0, 1.5 * v1);
        EventSearch search = new EventSearch(cat);
        Subject earth = Subject.body(cat, "spacemod:earth");
        for (long days : new long[] {1, 29, 365, 3650}) {
            for (int pass = 0; pass < 4; pass++) {
                boolean show = pass == 3;
                run(show, days + " d  low, 100 km altitude", () -> cross(search, low, earth, 6_471_008.8, days * day));
                run(show, days + " d  tall, 1000 km altitude", () -> cross(search, tall, earth, 7_371_008.8, Math.min(days, 365) * day));
                run(show, days + " d  dip, 100 km altitude", () -> cross(search, dip, earth, 6_471_008.8, days * day));
                run(show, days + " d  escape, 1e9 m", () -> cross(search, out, earth, 1e9, days * day));
                run(show, days + " d  two low craft, 1000 km", () -> {
                    EventSearch.Crossings c = search.crossings(object(low), object(low2), 1e6, 0, Math.min(days, 29) * day);
                    return c.instants().size() + " " + c.end() + " evaluations " + c.evaluations();
                });
                run(show, days + " d  tall, apsides", () -> {
                    List<Event> e = search.apsides(object(tall), 0, days * day);
                    return e.size() + " last " + e.get(e.size() - 1).instant();
                });
            }
        }
    }

    static final BodyCatalog CATALOG = new BodyCatalog();

    static Subject object(KeplerCoast k) {
        return Subject.object(new java.util.UUID(0, k.hashCode()), k);
    }

    static KeplerCoast coast(BodyCatalog cat, double r, double vr, double vt) {
        return new KeplerCoast(cat, new AstroState("spacemod:earth", 0, new StateVector(new Vector3(r, 0, 0), new Vector3(vr, vt * 0.8, vt * 0.6))), false);
    }

    static String cross(EventSearch s, KeplerCoast k, Subject earth, double d, long to) {
        EventSearch.Crossings c = s.crossings(object(k), earth, d, 0, to);
        long sum = 0;
        for (long i : c.instants()) {
            sum += i;
        }
        return c.instants().size() + " " + c.end() + " evaluations " + c.evaluations() + " checksum " + sum;
    }

    static void run(boolean show, String name, java.util.function.Supplier<String> work) {
        long a = System.nanoTime();
        String r = work.get();
        long b = System.nanoTime();
        if (show) {
            System.out.printf("%-34s %9.3f ms  %s%n", name, (b - a) / 1e6, r);
        }
    }
}
