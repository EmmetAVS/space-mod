package core08;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.plan.Craft;
import spacemod.plan.DepartureWindows;
import spacemod.plan.Lambert;
import spacemod.plan.ManoeuvreNode;
import spacemod.plan.ManoeuvrePlan;
import spacemod.plan.ManoeuvrePlanner;
import spacemod.plan.PlanResult;
import spacemod.plan.PlannedBurn;
import spacemod.plan.Transfer;
import spacemod.plan.TransferPlanner;

/** Acceptance criterion 8: R1. Records compare doubles by their bits, so equal results are equal bit for bit. */
class PurityTest {
    @Test
    void sameAnswerFromAnyInstanceThreadAndOrder() throws Exception {
        List<Callable<Object>> jobs = new ArrayList<>();
        ManoeuvrePlanner shared = new ManoeuvrePlanner(T.CATALOG);
        TransferPlanner transfers = new TransferPlanner(T.CATALOG);
        for (int i = 0; i < T.count(100); i++) {
            Random g = T.rng("pure", i);
            String body = T.BODIES[i % 3];
            Draw.Case c = i % 2 == 0 ? Draw.one(g, body) : Draw.several(g, body, 3);
            if (c == null) {
                continue;
            }
            jobs.add(() -> shared.plan(c.craft(), c.nodes()));
            jobs.add(() -> new ManoeuvrePlanner(new BodyCatalog()).plan(c.craft(), c.nodes()));
        }
        for (int i = 0; i < 12; i++) {
            Random g = T.rng("pure meeting", i);
            Meet.Request r = Meet.random(g, i, 4);
            jobs.add(() -> transfers.rendezvous(r.craft(), r.target(), r.q()));
            jobs.add(() -> new TransferPlanner(new BodyCatalog()).rendezvous(r.craft(), new Bare(r.target()), r.q()));
        }
        for (int i = 0; i < 100; i++) {
            LambertTest.Problem q = LambertTest.draw(T.rng("pure lambert", i), LambertTest.Family.ANY);
            if (q != null) {
                int turns = i % 4;
                Callable<Object> job = () -> Lambert.solve(q.mu(), q.from(), q.to(), q.micros(), q.normal(), turns);
                jobs.add(job);
                jobs.add(job);
            }
        }
        Craft low = HohmannTest.circular(7e6, 100, T.SMALL);
        jobs.add(() -> transfers.hohmann(low, 9999, 9e6));
        jobs.add(() -> new TransferPlanner(new BodyCatalog()).hohmann(low, 9999, 9e6));

        List<Object> first = new ArrayList<>();
        for (Callable<Object> job : jobs) {
            first.add(job.call());
        }
        for (int i = 0; i < jobs.size(); i += 2) {
            same(first.get(i), first.get(i + 1), "another instance");
        }
        List<Integer> order = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            for (int i = 0; i < jobs.size(); i++) {
                order.add(i);
            }
        }
        Collections.shuffle(order, new Random(3));
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Object>> again = new ArrayList<>();
            for (int i : order) {
                again.add(pool.submit(jobs.get(i)));
            }
            for (int k = 0; k < order.size(); k++) {
                same(first.get(order.get(k)), again.get(k).get(), "another thread");
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static void same(Object a, Object b, String where) {
        boolean same = a instanceof PlanResult p ? Plans.same(p, (PlanResult) b) : a.equals(b);
        assertTrue(same, () -> where + " gave " + b + "\n    instead of " + a);
    }

    @Test
    void recordsCopyTheirLists() {
        Craft craft = HohmannTest.circular(7e6, 200, T.SMALL);
        List<ManoeuvreNode> nodes = new ArrayList<>(List.of(Plans.node(T.HOUR, 10, 0, 0)));
        PlanResult result = Plans.PLANNER.plan(craft, nodes);
        nodes.set(0, Plans.node(2 * T.HOUR, 500, 0, 0));
        ManoeuvrePlan plan = ((PlanResult.Success) result).plan();
        assertEquals(T.HOUR, plan.burns().get(0).node().time());

        List<PlannedBurn> burns = new ArrayList<>(plan.burns());
        ManoeuvrePlan own = new ManoeuvrePlan(craft, burns, plan.trajectory());
        burns.clear();
        assertEquals(1, own.burns().size());
        List<ManoeuvreNode> two = new ArrayList<>(List.of(Plans.node(1, 1, 0, 0), Plans.node(2, 1, 0, 0)));
        Transfer transfer = new Transfer(T.EARTH, 1, 2, 0, two, 2);
        two.clear();
        assertEquals(2, transfer.nodes().size());
        List<DepartureWindows.Part> parts = new ArrayList<>(List.of(new DepartureWindows.Part(1, 2, Optional.of(transfer))));
        DepartureWindows windows = new DepartureWindows(T.EARTH, parts);
        parts.clear();
        assertEquals(1, windows.parts().size());
    }
}
