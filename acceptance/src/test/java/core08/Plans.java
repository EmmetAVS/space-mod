package core08;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import spacemod.flight.Burn;
import spacemod.flight.FlightState;
import spacemod.flight.Propulsion;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.ManoeuvreNode;
import spacemod.plan.ManoeuvrePlan;
import spacemod.plan.ManoeuvrePlanner;
import spacemod.plan.PlanFailure;
import spacemod.plan.PlanResult;
import spacemod.plan.PlannedBurn;
import spacemod.trajectory.PoweredTrajectory;
import spacemod.trajectory.TrajectoryResult;

/** Whether a {@code Success} meets R2 and R3, and R4's further promises where they apply. */
final class Plans {
    static final ManoeuvrePlanner PLANNER = new ManoeuvrePlanner(T.CATALOG);

    /** The largest values seen, as fractions of their limits. */
    static final class Margins {
        final T.Worst position = new T.Worst("position / limit");
        final T.Worst velocity = new T.Worst("velocity / limit");
        final T.Worst extra = new T.Worst("propellant beyond the rocket equation, as a part of delta-v");
        final T.Worst away = new T.Worst("burn away from its node, us");
        final T.Worst slow = new T.Worst("slowest plan per node, s");
        /** Plans with tiny nodes: with a burn for each of them, or as planned without them. */
        final AtomicInteger kept = new AtomicInteger();
        final AtomicInteger left = new AtomicInteger();
        /** Burns after which R4 does not promise accuracyGuaranteed, and those of them that have it all the same. */
        final AtomicInteger beyond = new AtomicInteger();
        final AtomicInteger beyondFlagged = new AtomicInteger();
        /** Flags that are false after a tiny burn deeper than CORE-06 allows any burn: counted, not judged. */
        final AtomicInteger deep = new AtomicInteger();
        /** Burns that miss by more than a thousandth of a limit, and those of them that claim to miss by nothing. */
        final AtomicInteger missed = new AtomicInteger();
        final AtomicInteger copied = new AtomicInteger();

        @Override
        public String toString() {
            return String.join("\n", position.toString(), velocity.toString(), extra.toString(), away.toString(),
                slow.toString(), "intended equal to predicted: " + copied + " of " + missed + " burns that miss",
                "plans with tiny nodes: " + kept + " with a burn for each, " + left + " as without them",
                "burns faster than 99 km/s or farther than 9.9e11 m: " + beyond + ", flagged accurate " + beyondFlagged,
                "flags false after a tiny burn below 630 s of period scale: " + deep)
                + "\n";
        }
    }

    private Plans() {}

    static TrajectoryResult.Success state(PoweredTrajectory path, long t) {
        return path.at(t) instanceof TrajectoryResult.Success s ? s : null;
    }

    static double positionLimit(Orbit.State s) {
        return 0.1 + 4e-12 * s.distance().value();
    }

    static double velocityLimit(Orbit.State s) {
        return 2e-5 + 4e-12 * Orbit.norm(s.v()).value();
    }

    /** Plans and checks; failures go to {@code bad}. {@code must} if R4 requires a success. */
    static ManoeuvrePlan plan(Craft craft, List<ManoeuvreNode> nodes, boolean must, T.Failures bad, Margins margins) {
        Ideal ideal = new Ideal(craft, nodes);
        long began = System.nanoTime();
        PlanResult result;
        try {
            result = PLANNER.plan(craft, nodes);
        } catch (RuntimeException e) {
            bad.add("R11: plan threw " + e + ": " + Range.describe(craft, nodes));
            return null;
        }
        double seconds = (System.nanoTime() - began) / 1e9 / Math.max(1, nodes.size());
        margins.slow.add(seconds, () -> Range.describe(craft, nodes));
        bad.require(result.body().equals(craft.body()), () -> "R1: body " + result.body());
        if (nodes.stream().anyMatch(Ideal::tiny)) {
            Ideal every = Ideal.every(craft, nodes);
            if (result instanceof PlanResult.Success s && s.plan().burns().size() == every.nodes.size()) {
                margins.kept.incrementAndGet();
                check(craft, nodes, every, s.plan(), must, bad, margins);
                return s.plan();
            }
            // R2: otherwise the result is that of planning without the nodes below 0.001 m/s.
            margins.left.incrementAndGet();
            String differs = differsWithout(craft, nodes, result);
            bad.require(differs == null, () -> "R2: neither a burn for every node nor the result without the tiny ones, "
                + differs + ": " + Range.describe(craft, nodes));
        }
        if (result instanceof PlanResult.Failure f) {
            bad.require(!must, () -> "R4: must succeed, got " + f + ": " + Range.describe(craft, nodes));
            String wrong = wrongReason(craft, nodes, ideal, f);
            bad.require(wrong == null, () -> "R5: " + wrong + ", got " + f + ": " + Range.describe(craft, nodes));
            return null;
        }
        ManoeuvrePlan plan = ((PlanResult.Success) result).plan();
        check(craft, nodes, ideal, plan, must, bad, margins);
        return plan;
    }

    /** The nodes without those that the second attempt leaves out, or that never get a burn. */
    static List<ManoeuvreNode> counted(List<ManoeuvreNode> nodes) {
        return nodes.stream().filter(Ideal::counts).toList();
    }

    /** Null if {@code result} is what planning only the counted nodes gives, else how it differs. */
    private static String differsWithout(Craft craft, List<ManoeuvreNode> nodes, PlanResult result) {
        List<ManoeuvreNode> counted = counted(nodes);
        PlanResult without = PLANNER.plan(craft, counted);
        if (without instanceof PlanResult.Failure w) {
            return result instanceof PlanResult.Failure f && f.reason() == w.reason()
                && nodes.get(f.node()).equals(counted.get(w.node())) ? null : result + " against " + w;
        }
        return same(result, without) ? null : describeResult(result) + " against " + describeResult(without);
    }

    private static String describeResult(PlanResult r) {
        return r instanceof PlanResult.Success s ? "burns " + s.plan().burns() : r.toString();
    }

    /** The path whose nodes the plan's burns are for. */
    static Ideal idealOf(Craft craft, List<ManoeuvreNode> nodes, ManoeuvrePlan plan) {
        Ideal every = Ideal.every(craft, nodes);
        return plan.burns().size() == every.nodes.size() ? every : new Ideal(craft, nodes);
    }

    static void check(Craft craft, List<ManoeuvreNode> nodes, Ideal ideal, ManoeuvrePlan plan, boolean inRange,
                      T.Failures bad, Margins margins) {
        String text = Range.describe(craft, nodes) + "\n    burns " + plan.burns();
        bad.require(plan.craft().equals(craft) && plan.body().equals(craft.body()), () -> "R2: craft: " + text);
        List<PlannedBurn> burns = plan.burns();
        if (burns.size() != ideal.nodes.size()) {
            bad.add("R2: " + burns.size() + " burns for " + ideal.nodes.size() + " nodes: " + text);
            return;
        }
        List<Burn> list = new ArrayList<>();
        burns.forEach(b -> list.add(b.burn()));
        sameTrajectory(craft, list, plan.trajectory(), bad, text);
        Propulsion e = craft.propulsion();
        long free = craft.state().time();
        boolean deep = false;           // whether a tiny burn so far lies where CORE-06 allows no burn
        for (int k = 0; k < burns.size(); k++) {
            PlannedBurn b = burns.get(k);
            String at = "burn " + k + " of " + text;
            ManoeuvreNode node = ideal.nodes.get(k);
            bad.require(b.node().equals(node), () -> "R2: node: " + at);
            long end = b.burn().end();
            long earliest = free;
            bad.require(b.burn().start() >= earliest, () -> "R2: starts before " + earliest + ": " + at);
            free = end;
            TrajectoryResult.Success s0 = state(plan.trajectory(), b.burn().start());
            TrajectoryResult.Success s1 = state(plan.trajectory(), end);
            if (s0 == null || s1 == null) {
                bad.add("R2: no state at the ends of " + at);
                return;
            }
            bad.require(b.predicted().equals(s1.state()) && T.same(b.predicted().state(), s1.state().state()),
                () -> "R2: predicted is not the trajectory's state: " + at);
            double p0 = s0.propellant().getAsDouble();
            double p1 = s1.propellant().getAsDouble();
            bad.require(T.same(b.propellantLeft(), p1) && b.propellantUsed() == p0 - p1,
                () -> "R2: propellant left " + p1 + ", used " + (p0 - p1) + ": " + at);

            StateVector got = s1.state().state();
            Orbit.State exact = intended(ideal, k, end, got);
            if (exact == null) {
                bad.add("R2: the intended path has no state at the end of " + at);
                return;
            }
            bad.require(b.intended().body().equals(craft.body()) && b.intended().t() == end,
                () -> "R2: intended: " + at);
            double lr = positionLimit(exact);
            double lv = velocityLimit(exact);
            double ir = Transfers.apart(exact.r(), b.intended().state().position());
            double iv = Transfers.apart(exact.v(), b.intended().state().velocity());
            bad.require(ir <= lr && iv <= lv, () -> "R2: intended is " + ir + " m and " + iv
                + " m/s from the intended path: " + at);
            double dr = Transfers.apart(exact.r(), got.position());
            double dv = Transfers.apart(exact.v(), got.velocity());
            if (dr > 1e-3 * lr || dv > 1e-3 * lv) {
                margins.missed.incrementAndGet();
                if (T.same(b.intended().state(), got)) {
                    margins.copied.incrementAndGet();
                }
            }
            margins.position.add(dr / lr, () -> at);
            margins.velocity.add(dv / lv, () -> at);
            bad.require(dr <= lr && dv <= lv, () -> "R3: " + dr + " m (limit " + lr + ") and " + dv + " m/s (limit "
                + lv + ") from the intended path: " + at);
            if (!inRange) {
                continue;
            }
            double size = Ideal.size(node.deltaV());
            double mass = e.dryMass() + p0;
            double most = Range.burnt(mass, 1.03 * size + 1e-4, e.exhaustVelocity());
            bad.require(p0 - p1 <= most + 1e-15 * mass, () -> "R4: uses " + (p0 - p1) + " kg, limit " + most + ": " + at);
            double spent = -e.exhaustVelocity() * Math.log1p(-(p0 - p1) / mass);
            if (size > 0.1) {
                margins.extra.add(spent / size - 1, () -> at);
            }
            long away = Math.max(b.burn().start() - node.time(), node.time() - end);
            margins.away.add(away, () -> at);
            bad.require(away <= 1000, () -> "R4: " + away + " us from its node: " + at);
            if (!Ideal.counts(node)) {
                double mu = T.mu(craft.body());
                deep |= Range.periodScale(Math.min(s0.state().state().position().norm(), got.position().norm()), mu)
                    < Range.LEAST_SCALE;
            }
            if (deep) {
                if (!s1.accuracyGuaranteed()) {
                    margins.deep.incrementAndGet();
                }
            } else if (ideal.beyond(k, end)) {
                margins.beyond.incrementAndGet();
                if (s1.accuracyGuaranteed()) {
                    margins.beyondFlagged.incrementAndGet();
                }
            } else {
                bad.require(s1.accuracyGuaranteed(), () -> "R4: accuracy not guaranteed: " + at);
            }
        }
    }

    /**
     * The intended path at the end of burn {@code k}. R4 lets a burn end up to 1 ms before its node, where the
     * intended path has not changed yet and R3 could not be met; the coast after the node, followed backward, is
     * accepted there too.
     */
    static Orbit.State intended(Ideal ideal, int k, long t, StateVector got) {
        long node = ideal.nodes.get(k).time();
        if (t >= node) {
            return ideal.state(k + 1, t);
        }
        Orbit.State before = ideal.state(k, t);
        Orbit.State back = ideal.arcs.get(k + 1).after(Ideal.elapsed(node, t));
        return before == null || Transfers.apart(back.v(), got.velocity()) < Transfers.apart(before.v(), got.velocity())
            ? back : before;
    }

    /** R2: exactly these burns from the craft's state, accuracyLost false, then a coast. */
    private static void sameTrajectory(Craft craft, List<Burn> burns, PoweredTrajectory got, T.Failures bad,
                                       String text) {
        PoweredTrajectory own;
        try {
            own = new PoweredTrajectory(T.CATALOG, craft.body(), craft.propulsion(), craft.state(), burns, false);
        } catch (IllegalArgumentException e) {
            bad.add("R2: burns that no trajectory accepts, " + e + ": " + text);
            return;
        }
        FlightState a = craft.state();
        List<Long> times = new ArrayList<>(List.of(a.time(), a.time() + 1));
        for (Burn b : burns) {
            times.addAll(List.of(b.start(), b.start() + (b.end() - b.start()) / 2, b.end(), b.end() + T.HOUR));
        }
        times.add(times.get(times.size() - 1) + 3000 * T.DAY);
        bad.require(got.start() == own.start(), () -> "R2: trajectory starts at " + got.start() + ": " + text);
        for (long t : times) {
            boolean same = got.segment(t).equals(own.segment(t)) && equal(got.at(t), own.at(t));
            bad.require(same, () -> "R2: at " + t + " the trajectory is not that of its burns: " + got.at(t) + ", "
                + own.at(t) + ": " + text);
        }
    }

    static boolean equal(TrajectoryResult a, TrajectoryResult b) {
        if (a instanceof TrajectoryResult.Success x && b instanceof TrajectoryResult.Success y) {
            return x.equals(y) && T.same(x.state().state(), y.state().state());
        }
        return a.equals(b);
    }

    /**
     * Null if a failure's node and reason are ones that R5 allows. What the node had left to burn, and when the
     * burn before it ended, come from planning the nodes before it, which must succeed.
     */
    static String wrongReason(Craft craft, List<ManoeuvreNode> nodes, Ideal ideal, PlanResult.Failure f) {
        int k = ideal.index.indexOf(f.node());
        if (k < 0) {
            return "node " + f.node() + " is not one that can fail";
        }
        if (ideal.stateless >= 0 && k > ideal.stateless) {
            return "node " + ideal.index.get(ideal.stateless) + " has no state and is earlier";
        }
        if (k == ideal.stateless) {
            return f.reason() == PlanFailure.NO_STATE ? null : "NO_STATE is due";
        }
        if (f.reason() == PlanFailure.NO_STATE) {
            // Rounded to doubles, a path this close to the radius has position and velocity parallel.
            Orbit.State s = ideal.before.get(k);
            double sine = Orbit.norm(Orbit.cross(s.r(), s.v())).div(s.distance().mul(Orbit.norm(s.v()))).value();
            return sine < 1e-14 ? null : "there is a state and axes";
        }
        Propulsion e = craft.propulsion();
        double left = craft.state().propellant();
        long free = craft.state().time();
        if (k > 0) {
            if (!(PLANNER.plan(craft, counted(nodes.subList(0, f.node()))) instanceof PlanResult.Success before)) {
                return "the nodes before it fail when planned alone";
            }
            PlannedBurn last = before.plan().burns().get(k - 1);
            left = last.propellantLeft();
            free = last.burn().end();
        }
        double slack = k == 0 ? 1e-9 : 1e-4;            // the burn before may differ a little without this node
        double dv = Ideal.size(ideal.nodes.get(k).deltaV());
        double need = Range.burnt(e.dryMass() + left, dv, e.exhaustVelocity());
        double full = Range.seconds(e, e.dryMass() + left, dv);
        double time = Ideal.elapsed(free, ideal.nodes.get(k).time()).value();
        boolean short1 = need > left * (1 + slack);
        boolean near1 = need >= 0.9 * left * (1 - slack);
        double late = k == 0 ? 1e-6 + 1e-9 * full : 2e-3 + 1e-2 * full;
        boolean short2 = time < full / 2 - late;
        boolean near2 = time <= full + late;
        return switch (f.reason()) {
            case INSUFFICIENT_PROPELLANT -> near1 ? null : "enough propellant: " + left + " kg for " + need;
            case NO_TIME -> short1 ? "INSUFFICIENT_PROPELLANT is due" : near2 ? null
                : "enough time: " + time + " s for " + full;
            default -> short1 ? "INSUFFICIENT_PROPELLANT is due" : short2 ? "NO_TIME is due" : null;
        };
    }

    /** Bit for bit, by content: a trajectory is compared at the ends of its burns. */
    static boolean same(PlanResult a, PlanResult b) {
        if (!(a instanceof PlanResult.Success x) || !(b instanceof PlanResult.Success y)) {
            return a.equals(b);
        }
        ManoeuvrePlan p = x.plan();
        ManoeuvrePlan q = y.plan();
        boolean same = p.craft().equals(q.craft()) && p.burns().equals(q.burns());
        long end = p.craft().state().time();
        for (PlannedBurn burn : p.burns()) {
            end = burn.burn().end();
        }
        for (long t : new long[] {p.craft().state().time() + 1, end, end + T.DAY}) {
            same &= equal(p.trajectory().at(t), q.trajectory().at(t));
        }
        return same;
    }

    /**
     * CORE-06's motion of each burn, integrated here: from the state at its start, which the exact coast must
     * give, to its end, against the trajectory (CORE-06 R6) and against the intended path (R3 and R6).
     */
    static void integrate(Craft craft, List<ManoeuvreNode> nodes, ManoeuvrePlan plan, T.Failures bad, T.Worst worst) {
        Ideal ideal = idealOf(craft, nodes, plan);
        double mu = T.mu(craft.body());
        StateVector from = craft.state().state();
        long since = craft.state().time();
        for (int k = 0; k < plan.burns().size(); k++) {
            Burn b = plan.burns().get(k).burn();
            String at = "burn " + b + " of " + Range.describe(craft, nodes);
            TrajectoryResult.Success s0 = state(plan.trajectory(), b.start());
            TrajectoryResult.Success s1 = state(plan.trajectory(), b.end());
            StateVector start = s0.state().state();
            if (b.start() > since) {
                Orbit coast = new Orbit(from, mu);
                Orbit.State exact = coast.after(Ideal.elapsed(since, b.start()));
                double r = Math.max(coast.r0.value(), exact.distance().value());
                double v = Math.max(coast.v0.value(), Orbit.norm(exact.v()).value());
                bad.require(Transfers.apart(exact.r(), start.position()) <= 0.01 + 1e-14 * r
                    && Transfers.apart(exact.v(), start.velocity()) <= 1e-5 + 1e-14 * v,
                    () -> "R2: the coast before " + at);
            }
            Hp.Solution own = Hp.burn(mu, craft.propulsion(), start, s0.propellant().getAsDouble(), b);
            StateVector end = s1.state().state();
            double r = Math.max(start.position().norm(), end.position().norm());
            double v = Math.max(start.velocity().norm(), end.velocity().norm());
            double lr = 0.01 + 1e-12 * r;
            double lv = 1e-5 + 1e-12 * v;
            double dr = Hp.distance(own.r(), end.position());
            double dv = Hp.distance(own.v(), end.velocity());
            bad.require(dr <= lr && dv <= lv, () -> "R3: integrated, " + dr + " m and " + dv
                + " m/s from the trajectory: " + at);
            Orbit.State meant = intended(ideal, k, b.end(), end);
            double ir = Transfers.apart(meant.r(), Transfers.vector(own.r()));
            double iv = Transfers.apart(meant.v(), Transfers.vector(own.v()));
            worst.add(Math.max(ir / (positionLimit(meant) + lr), iv / (velocityLimit(meant) + lv)), () -> at);
            bad.require(ir <= positionLimit(meant) + lr && iv <= velocityLimit(meant) + lv, () -> "R3: integrated, "
                + ir + " m and " + iv + " m/s from the intended path: " + at);
            from = end;
            since = b.end();
        }
    }

    static ManoeuvreNode node(long t, double x, double y, double z) {
        return new ManoeuvreNode(t, new Vector3(x, y, z));
    }
}
