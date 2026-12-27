package core08;

import java.util.List;
import spacemod.flight.Propulsion;
import spacemod.plan.Craft;
import spacemod.plan.ManoeuvreNode;

/**
 * The table of R4, from the intended path in exact arithmetic. What depends on the propellant left before a
 * burn, which the planner decides within R4's own limit, must hold for the least and the most there can be.
 */
final class Range {
    /**
     * R4 says 630 s, which is a time scale of 100.27 s. CORE-06 R7 promises the flag from 101 s on, and on the
     * path of the burn, which passes within about {@code |dv| T / 8} of the two coasts.
     */
    static final double LEAST_SCALE = 2 * Math.PI * 101.05;

    private Range() {}

    static double periodScale(double r, double mu) {
        return 2 * Math.PI * Orbit.timeScale(r, mu);
    }

    static double burnt(double mass, double dv, double ve) {
        return -mass * Math.expm1(-dv / ve);
    }

    /** The full-throttle time in seconds. */
    static double seconds(Propulsion e, double mass, double dv) {
        return burnt(mass, dv, e.exhaustVelocity()) * e.exhaustVelocity() / e.maxThrust();
    }

    /** Null if every node is inside the table, else what is not. */
    static String outside(Craft craft, Ideal ideal) {
        Propulsion e = craft.propulsion();
        double mu = T.mu(craft.body());
        double dry = e.dryMass();
        double ve = e.exhaustVelocity();
        double most = craft.state().propellant();
        double least = most;
        if (!(dry >= 1.01 && dry <= 0.99e9 && most <= 0.99e9 && (dry + most) / dry <= 99 && ve >= 101
            && ve <= 0.99e5)) {
            return "engine or masses";
        }
        if (ideal.stateless >= 0) {
            return "no state at node " + ideal.stateless;
        }
        double secondsBefore = 0;
        for (int k = 0; k < ideal.nodes.size(); k++) {
            ManoeuvreNode node = ideal.nodes.get(k);
            String at = " at node " + k;
            Orbit before = ideal.arcs.get(k);
            Orbit after = ideal.arcs.get(k + 1);
            if (before.supported(1e-6) != 1 || after.supported(1e-6) != 1) {
                return "unsupported coast" + at;
            }
            Orbit.State s = ideal.before.get(k);
            double r = s.distance().value();
            double circular = Math.sqrt(mu / r);
            double v1 = Orbit.norm(s.v()).value();
            double v2 = Orbit.norm(ideal.after.get(k).v()).value();
            double dv = Ideal.size(node.deltaV());
            if (!(Math.min(v1, v2) >= 0.2 * circular && Math.max(v1, v2) <= 2.5 * circular)) {
                return "speed" + at;
            }
            if (!(dv >= 0.01 && dv <= 1.6 * ve)) {
                return "change of velocity" + at;
            }
            // CORE-06 R7, which accuracyGuaranteed follows, stops at 1e12 m and 1e5 m/s.
            if (!(r <= 0.98e12 && Math.max(v1, v2) <= 0.98e5)) {
                return "distance or speed" + at;
            }
            double full = seconds(e, dry + most, dv);
            if (!(full / Orbit.timeScale(r, mu) <= 0.5 && full <= 5 * 3600)) {
                return "burn angle or time" + at;
            }
            if (!(least >= 1.1 * burnt(dry + most, dv, ve))) {
                return "propellant" + at;
            }
            if (!(e.maxThrust() / (dry + most) >= 1e-3
                && e.maxThrust() / (dry + least - burnt(dry + least, 1.03 * dv + 1e-4, ve)) <= 150)) {
                return "acceleration" + at;
            }
            long start = k == 0 ? craft.state().time() : ideal.nodes.get(k - 1).time();
            double gap = Ideal.elapsed(start, node.time()).value();
            if (!(gap >= secondsBefore + full + 1)) {
                return "time" + at;
            }
            if (k > 0 && !(gap <= (before.period != null ? 40 * before.period.value()
                : periodScale(ideal.before.get(k - 1).distance().value(), mu)))) {
                return "long coast" + at;
            }
            Big span = Big.of(full);
            Big now = Ideal.elapsed(ideal.starts.get(k), node.time());
            Big from = now.sub(span).max(Big.ZERO);
            double closest = Math.min(Ideal.least(before, from, now), Ideal.least(after, Big.ZERO, span));
            if (!(periodScale(closest - dv * full / 4, mu) >= LEAST_SCALE)) {
                return "period scale" + at;
            }
            Big close = after.tooClose(1);
            if (close != null && close.compareTo(Big.of(2 * full)) < 0) {
                return "too close" + at;
            }
            double use = burnt(dry + most, 1.03 * dv + 1e-4, ve);
            most -= 0.99 * burnt(dry + least, dv, ve);
            least -= use;
            secondsBefore = full;
        }
        return null;
    }

    /**
     * What rounding the state after node {@code k} to doubles alone does to the position and velocity just
     * before the next node, as a fraction of R3's limits there: half a unit in the last place in each
     * component, added in squares.
     */
    static double rounding(Ideal ideal, int k) {
        if (k + 1 >= ideal.nodes.size()) {
            return 0;
        }
        Orbit.State s = ideal.after.get(k);
        Orbit.State met = ideal.before.get(k + 1);
        Big span = Ideal.elapsed(ideal.nodes.get(k).time(), ideal.nodes.get(k + 1).time());
        double mu = ideal.arcs.get(0).mu;
        double r = 0;
        double v = 0;
        for (int i = 0; i < 6; i++) {
            Big[][] x = {s.r().clone(), s.v().clone()};
            Big[] part = x[i / 3];
            part[i % 3] = part[i % 3].add(Big.of(Math.ulp(part[i % 3].value()) / 2));
            Orbit.State there = new Orbit(new Orbit.State(x[0], x[1]), mu).after(span);
            r = Math.hypot(r, Transfers.apart(there.r(), met.r()));
            v = Math.hypot(v, Transfers.apart(there.v(), met.v()));
        }
        return Math.max(r / Plans.positionLimit(met), v / Plans.velocityLimit(met));
    }

    static String describe(Craft craft, List<ManoeuvreNode> nodes) {
        return craft + "\n    nodes " + nodes;
    }
}
