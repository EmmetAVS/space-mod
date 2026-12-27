package core08;

import java.util.List;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.ManoeuvreNode;
import spacemod.plan.RendezvousRequest;
import spacemod.plan.Transfer;
import spacemod.trajectory.Trajectory;
import spacemod.trajectory.TrajectoryResult;

/** Items 1 to 5 of R8 for one transfer, in exact arithmetic. */
final class Transfers {
    private Transfers() {}

    /** Where a rendezvous aims: the point of R8, about the state that the target's {@code at} returns. */
    record Aim(Orbit.State state, double targetDistance) {}

    static Aim aim(Trajectory target, String body, long t, Vector3 offset) {
        if (t < target.start() || !target.segment(t).body().equals(body)
            || !(target.at(t) instanceof TrajectoryResult.Success s)) {
            return null;
        }
        Orbit.State x = Ideal.state(s.state().state());
        Big[] r = x.r();
        if (!offset.equals(Vector3.ZERO)) {
            Big[][] axes = Ideal.axes(x);
            if (axes == null) {
                return null;
            }
            r = Orbit.plus(r, Ideal.turned(axes, offset));
        }
        return new Aim(new Orbit.State(r, x.v()), x.distance().value());
    }

    /** The largest arrival error as a fraction of its limit. */
    static double check(Craft craft, Trajectory target, RendezvousRequest q, long from, long to, Transfer x,
                        T.Failures bad, String where) {
        String text = where + "\n    transfer " + x;
        bad.require(x.body().equals(craft.body()), () -> "R8: body " + text);
        bad.require(x.departure() >= from && x.departure() <= to,
            () -> "R8.1: departs outside its part [" + from + ", " + to + "]: " + text);
        bad.require(x.arrival() > x.departure() && x.arrival() - x.departure() <= q.longestFlight(),
            () -> "R8.1: flies for " + (x.arrival() - x.departure()) + " us: " + text);
        List<ManoeuvreNode> nodes = x.nodes();
        if (nodes.size() != 2 || nodes.get(0).time() != x.departure() || nodes.get(1).time() != x.arrival()) {
            bad.add("R8.4: nodes: " + text);
            return Double.NaN;
        }
        double sum = nodes.get(0).deltaV().norm() + nodes.get(1).deltaV().norm();
        bad.require(Math.abs(x.totalDeltaV() - sum) <= 1e-12 * sum, () -> "R8.5: the nodes' sizes add up to " + sum
            + ": " + text);
        Aim aim = aim(target, craft.body(), x.arrival(), q.offset());
        if (aim == null) {
            bad.add("R8: the target has no state about the craft's body at the arrival: " + text);
            return Double.NaN;
        }
        double mu = T.mu(craft.body());
        Orbit coast = new Orbit(craft.state().state(), mu);
        Orbit.State before = coast.after(Ideal.elapsed(craft.state().time(), x.departure()));
        Orbit.State left = new Orbit.State(before.r(),
            Orbit.plus(before.v(), Ideal.turned(Ideal.axes(before), nodes.get(0).deltaV())));
        Orbit leg = new Orbit(left, mu);
        Big flight = Ideal.elapsed(x.departure(), x.arrival());
        Orbit.State met = leg.after(flight);
        Orbit.State there = new Orbit.State(met.r(),
            Orbit.plus(met.v(), Ideal.turned(Ideal.axes(met), nodes.get(1).deltaV())));
        double dr = apart(there.r(), aim.state.r());
        double dv = apart(there.v(), aim.state.v());
        double lr = 0.1 + 1e-8 * aim.targetDistance;
        bad.require(dr <= lr && dv <= 1e-4, () -> "R8.4: arrives " + dr + " m (limit " + lr + ") and " + dv
            + " m/s from the point: " + text);
        int turns = leg.period == null ? 0 : (int) Math.min(Integer.MAX_VALUE, flight.div(leg.period).near());
        bad.require(turns == x.revolutions(), () -> "R8.2: makes " + turns + " whole turns: " + text);
        bad.require(Orbit.dot(leg.h, coast.h).signum() > 0, () -> "R8.2: flies against the craft's motion: " + text);
        double least = Ideal.least(leg, Big.ZERO, flight);
        bad.require(least >= q.lowestDistance() * (1 - 1e-9), () -> "R8.3: comes to " + least + " m of the centre: "
            + text);
        return Math.max(dr / lr, dv / 1e-4);
    }

    static double apart(Big[] a, Big[] b) {
        return Orbit.norm(Orbit.minus(a, b)).value();
    }

    static double apart(Big[] a, Vector3 b) {
        return apart(a, Ideal.big(b));
    }

    static Big[] vector(java.math.BigDecimal[] a) {
        return new Big[] {Big.of(a[0]), Big.of(a[1]), Big.of(a[2])};
    }

    static StateVector doubles(Orbit.State s) {
        double[] x = s.doubles();
        return T.state(x[0], x[1], x[2], x[3], x[4], x[5]);
    }
}
