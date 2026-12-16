package core06;

import static core06.C.EARTH;
import static core06.C.NONE;
import static core06.C.S;
import static core06.C.a;
import static core06.C.burn;
import static core06.C.spec;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import spacemod.flight.FlightPath;
import spacemod.flight.FlightResult;

/** Acceptance criterion 3: each clause of R5, bit for bit. */
class FlightAndPredictionTest {
    private static void assertAgree(FlightResult expected, FlightResult actual, boolean thrusting, boolean flag,
                                    String what) {
        if (expected instanceof FlightResult.Failure f) {
            if (!(actual instanceof FlightResult.Failure g)) {
                throw new AssertionError(what + ": expected failure " + f.reason() + ", got " + actual);
            }
            assertEquals(f.reason(), g.reason(), what);
            return;
        }
        FlightResult.Success e = (FlightResult.Success) expected;
        if (!(actual instanceof FlightResult.Success s)) {
            throw new AssertionError(what + ": expected " + expected + ", got " + actual);
        }
        assertEquals(e.state().time(), s.state().time(), what);
        C.assertSameState(e.state(), s.state(), what);
        if (thrusting) {
            assertEquals(e.thrusting(), s.thrusting(), what + " thrusting");
        }
        if (flag) {
            assertEquals(e.accuracyGuaranteed(), s.accuracyGuaranteed(), what + " accuracyGuaranteed");
        }
    }

    private static List<Paths.Named> paths() {
        List<Paths.Named> out = new ArrayList<>(Paths.all());
        // A path whose second coast cannot be evaluated, so that failures are compared too.
        out.add(new Paths.Named("failing", spec(EARTH, 1000, 30_000, 3000, 0, a(7e6, 0, 0), a(0, 0, 0), 1000,
            burn(0L, 8000 * S, 1, a(-1, 0, 0), NONE), burn(9000 * S, 9100 * S, 1, a(0, 1, 0), NONE)), 10_000 * S));
        return out;
    }

    private static Map<Long, FlightResult> freshAnswers(Paths.Named n, List<Long> times) {
        Map<Long, FlightResult> out = new HashMap<>();
        for (long t : times) {
            out.put(t, n.spec().path().at(t));
        }
        return out;
    }

    @TestFactory
    Stream<DynamicTest> queryHistoryDoesNotMatter() {
        List<DynamicTest> out = new ArrayList<>();
        for (Paths.Named n : paths()) {
            out.add(DynamicTest.dynamicTest("R5.1 " + n.id() + " increasing, decreasing, shuffled", () -> {
                List<Long> times = Paths.times(n);
                Map<Long, FlightResult> expected = freshAnswers(n, times);
                FlightPath up = n.spec().path();
                for (long t : times) {
                    assertAgree(expected.get(t), up.at(t), true, true, "increasing, t=" + t);
                }
                List<Long> order = new ArrayList<>(times);
                Collections.reverse(order);
                FlightPath down = n.spec().path();
                for (long t : order) {
                    assertAgree(expected.get(t), down.at(t), true, true, "decreasing, t=" + t);
                }
                Collections.shuffle(order, new Random(7));
                FlightPath mixed = n.spec().path();
                for (long t : order) {
                    mixed.propellantExhaustedAt();
                    assertAgree(expected.get(t), mixed.at(t), true, true, "shuffled, t=" + t);
                    assertAgree(expected.get(t), mixed.at(t), true, true, "repeated, t=" + t);
                    assertAgree(expected.get(t), up.at(t), true, true, "used instance, t=" + t);
                }
            }));
            out.add(DynamicTest.dynamicTest("R5.1 " + n.id() + " concurrent threads", () -> {
                List<Long> times = Paths.times(n);
                Map<Long, FlightResult> expected = freshAnswers(n, times);
                FlightPath shared = n.spec().path();
                int threads = 8;
                CyclicBarrier barrier = new CyclicBarrier(threads);
                ExecutorService pool = Executors.newFixedThreadPool(threads);
                try {
                    List<Callable<Void>> jobs = new ArrayList<>();
                    for (int k = 0; k < threads; k++) {
                        int seed = k;
                        jobs.add(() -> {
                            List<Long> order = new ArrayList<>(times);
                            Collections.shuffle(order, new Random(seed));
                            barrier.await();
                            for (long t : order) {
                                assertAgree(expected.get(t), shared.at(t), true, true, "thread " + seed + ", t=" + t);
                            }
                            return null;
                        });
                    }
                    for (Future<Void> f : pool.invokeAll(jobs)) {
                        f.get();
                    }
                } finally {
                    pool.shutdownNow();
                }
            }));
        }
        return out.stream();
    }

    private static List<C.BurnSpec> truncate(List<C.BurnSpec> burns, long cut) {
        List<C.BurnSpec> out = new ArrayList<>();
        for (C.BurnSpec b : burns) {
            if (b.start() < cut) {
                out.add(b.withEnd(Math.min(b.end(), cut)));
            }
        }
        return out;
    }

    @TestFactory
    Stream<DynamicTest> theFutureDoesNotMatter() {
        List<DynamicTest> out = new ArrayList<>();
        for (Paths.Named n : paths()) {
            C.Spec full = n.spec();
            List<Long> all = Paths.times(n);
            List<Long> cuts = new ArrayList<>();
            for (int i = 1; i < all.size(); i += 3) {
                cuts.add(all.get(i));
            }
            for (C.BurnSpec b : full.burns()) {
                long mid = b.end() == Long.MAX_VALUE ? b.start() + 7 * S + 1 : b.start() + (b.end() - b.start()) / 2 + 1;
                cuts.add(mid);
                cuts.add(b.start());
            }
            for (long cut : cuts) {
                if (cut <= full.t0()) {
                    continue;
                }
                out.add(DynamicTest.dynamicTest("R5.2 " + n.id() + " T=" + cut, () -> {
                    List<C.BurnSpec> cutBurns = truncate(full.burns(), cut);
                    List<C.BurnSpec> laterBurn = new ArrayList<>(cutBurns);
                    laterBurn.add(burn(cut + 3, cut + 9 * S, 1, a(0, 0, -1), a(1, 1, 1)));
                    List<C.BurnSpec> openEnded = new ArrayList<>(cutBurns);
                    int last = openEnded.size() - 1;
                    if (last >= 0 && openEnded.get(last).end() == cut) {
                        openEnded.set(last, openEnded.get(last).withEnd(Long.MAX_VALUE));
                    }
                    List<Long> ts = new ArrayList<>();
                    for (long t : all) {
                        if (t <= cut) {
                            ts.add(t);
                        }
                    }
                    ts.add(cut);
                    if (cut - 1 >= full.t0()) {
                        ts.add(cut - 1);
                    }
                    for (List<C.BurnSpec> variant : List.of(cutBurns, laterBurn, openEnded)) {
                        for (long t : ts) {
                            FlightResult expected = full.path().at(t);
                            FlightResult actual = full.withBurns(variant).path().at(t);
                            assertAgree(expected, actual, t < cut, t < cut,
                                "T=" + cut + " t=" + t + " other burns=" + variant);
                        }
                    }
                }));
            }
        }
        return out.stream();
    }

    @TestFactory
    Stream<DynamicTest> reanchoringAtABoundaryDoesNotMatter() {
        List<DynamicTest> out = new ArrayList<>();
        for (Paths.Named n : paths()) {
            C.Spec full = n.spec();
            for (long b : full.boundaries()) {
                out.add(DynamicTest.dynamicTest("R5.3 " + n.id() + " b=" + b, () -> {
                    FlightPath p = full.path();
                    if (!(p.at(b) instanceof FlightResult.Success s)) {
                        return;
                    }
                    List<spacemod.flight.Burn> rest = new ArrayList<>();
                    for (C.BurnSpec x : full.burns()) {
                        if (x.start() >= b) {
                            rest.add(x.build());
                        }
                    }
                    FlightPath q = new FlightPath(full.mu(), full.propulsion(), s.state(), rest);
                    for (long t : Paths.times(n)) {
                        if (t >= b) {
                            assertAgree(p.at(t), q.at(t), true, false, "re-anchored at " + b + ", t=" + t);
                        }
                    }
                }));
            }
        }
        return out.stream();
    }
}
