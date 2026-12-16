package core06;

import static core06.C.EARTH;
import static core06.C.MOON;
import static core06.C.NONE;
import static core06.C.S;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** Paths with several burns, coasts and an exhaustion, shared by several test classes. */
final class Paths {
    private Paths() {}

    record Named(String id, C.Spec spec, long horizon) {}

    static List<Named> all() {
        List<Named> out = new ArrayList<>();
        out.add(new Named("earth", spec(EARTH, 5000, 60_000, 3000, 0, a(7e6, 0, 0), a(0, 7546, 0), 4000,
            burn(100 * S, 160 * S, 1, a(0, 1, 0), NONE),
            burn(400 * S + 3, 450 * S + 11, 0.5, a(0.6, 0.8, 0), a(0, 0, 0.02)),
            burn(450 * S + 11, 470 * S, 0.75, a(0, 0, 1), a(0.01, 0.02, 0)),
            burn(900 * S, 1100 * S, 1, a(-1, 0, 0), NONE),
            burn(1500 * S, 1560 * S, 1, a(0, 1, 0), NONE)), 2400 * S));
        out.add(new Named("free", spec(0, 900, 27_000, 2700, 12_345_678L, a(1000, 2000, 3000), a(5, -7, 11), 800,
            burn(12_345_678L, 40 * S, 1, a(0.48, 0.6, 0.64), NONE),
            burn(90 * S, 130 * S, 0.3, a(0, 0.6, 0.8), a(0.2, 0.1, -0.3)),
            burn(130 * S, 200 * S, 1, a(0, -1, 0), NONE),
            burn(300 * S, 340 * S, 1, a(1, 0, 0), NONE)), 600 * S));
        long big = 700_000_000_000_000_001L;
        out.add(new Named("moon-late", spec(MOON, 2500, 15_000, 3100, big, a(0, 2.0e6, 0), a(-1566, 0, 40), 900,
            burn(big + 50 * S + 1, big + 110 * S + 2, 0.9, a(-1, 0, 0), NONE),
            burn(big + 600 * S, big + 700 * S, 1, a(0, 0, 1), a(0, 0.03, 0)),
            burn(big + 1200 * S, Long.MAX_VALUE, 0.6, a(0, 1, 0), NONE)), 1800 * S));
        return out;
    }

    /** Boundaries and their neighbours, the exhaustion time and its neighbours, and a spread of others. */
    static List<Long> times(Named n) {
        TreeSet<Long> out = new TreeSet<>();
        long t0 = n.spec.t0();
        for (long b : n.spec.boundaries()) {
            add(out, t0, b - 1);
            add(out, t0, b);
            add(out, t0, b + 1);
        }
        n.spec.path().propellantExhaustedAt().ifPresent(t -> {
            add(out, t0, t - 1);
            add(out, t0, t);
            add(out, t0, t + 1);
        });
        for (int i = 0; i <= 24; i++) {
            add(out, t0, t0 + n.horizon / 24 * i + 7L * i);
        }
        return new ArrayList<>(out);
    }

    private static void add(TreeSet<Long> out, long t0, long t) {
        if (t >= t0) {
            out.add(t);
        }
    }
}
