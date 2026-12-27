package core08;

import java.util.ArrayList;
import java.util.List;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.ManoeuvreNode;

/**
 * The intended path of the spec: a coast from the craft's state, at each node the velocity changed at once
 * by its change in the node axes of the state just before it, then a coast from there. In 115 digits, from
 * the craft's doubles and each node's doubles taken as exact numbers.
 */
final class Ideal {
    /** Nodes with a smaller change of velocity are treated as absent. */
    static final double LEAST = 0.001;

    /** The nodes that count, and their places in the caller's list. */
    final List<ManoeuvreNode> nodes = new ArrayList<>();
    final List<Integer> index = new ArrayList<>();
    /** One more than the nodes that have a state and axes; {@code arcs.get(k)} leads to node {@code k}. */
    final List<Orbit> arcs = new ArrayList<>();
    final List<Long> starts = new ArrayList<>();
    /** The state just before each node, and just after. */
    final List<Orbit.State> before = new ArrayList<>();
    final List<Orbit.State> after = new ArrayList<>();
    /** The first of {@link #nodes} without a state or axes, or -1. */
    int stateless = -1;

    static double size(Vector3 a) {
        return Orbit.norm(big(a)).value();
    }

    static boolean counts(ManoeuvreNode n) {
        return Orbit.dot(big(n.deltaV()), big(n.deltaV())).compareTo(Big.of(LEAST).sq()) >= 0;
    }

    Ideal(Craft craft, List<ManoeuvreNode> all) {
        double mu = T.mu(craft.body());
        for (int i = 0; i < all.size(); i++) {
            if (counts(all.get(i))) {
                nodes.add(all.get(i));
                index.add(i);
            }
        }
        arcs.add(new Orbit(craft.state().state(), mu));
        starts.add(craft.state().time());
        for (int k = 0; k < nodes.size(); k++) {
            Orbit.State s = state(k, nodes.get(k).time());
            Big[][] axes = s == null ? null : axes(s);
            if (axes == null) {
                stateless = k;
                return;
            }
            before.add(s);
            Orbit.State next = new Orbit.State(s.r(), Orbit.plus(s.v(), turned(axes, nodes.get(k).deltaV())));
            after.add(next);
            arcs.add(new Orbit(next, mu));
            starts.add(nodes.get(k).time());
        }
    }

    static Big[] big(Vector3 a) {
        return new Big[] {Big.of(a.x()), Big.of(a.y()), Big.of(a.z())};
    }

    /** Prograde, normal and radial; null if the state has none. */
    static Big[][] axes(Orbit.State s) {
        Big speed = Orbit.norm(s.v());
        Big[] h = Orbit.cross(s.r(), s.v());
        Big turn = Orbit.norm(h);
        // The state is good to about 110 digits; nothing here is that close to radial without being so.
        if (speed.signum() == 0 || turn.signum() == 0
            || turn.size() < s.distance().size() + speed.size() - 300) {
            return null;
        }
        Big[] p = Orbit.times(s.v(), Big.ONE.div(speed));
        Big[] n = Orbit.times(h, Big.ONE.div(turn));
        return new Big[][] {p, n, Orbit.cross(p, n)};
    }

    /** A triple in node axes, in the axes of the state. */
    static Big[] turned(Big[][] axes, Vector3 triple) {
        Big[] t = big(triple);
        return Orbit.plus(Orbit.plus(Orbit.times(axes[0], t[0]), Orbit.times(axes[1], t[1])),
            Orbit.times(axes[2], t[2]));
    }

    static Orbit.State state(StateVector s) {
        return new Orbit.State(big(s.position()), big(s.velocity()));
    }

    /** The state on arc {@code k} at {@code t}, or null if a coast has none there (CORE-14 R1). */
    Orbit.State state(int k, long t) {
        Orbit arc = arcs.get(k);
        if (t == starts.get(k)) {
            return arc.start();
        }
        if (arc.radial) {
            return null;
        }
        Big close = arc.tooClose(1);
        Big elapsed = elapsed(starts.get(k), t);
        return close != null && elapsed.compareTo(close) >= 0 ? null : arc.after(elapsed);
    }

    static Big elapsed(long from, long to) {
        return Orbit.seconds(java.math.BigInteger.valueOf(to).subtract(java.math.BigInteger.valueOf(from)));
    }

    /** The least distance of arc {@code k} between two instants. */
    double least(int k, long from, long to) {
        return least(arcs.get(k), elapsed(starts.get(k), from), elapsed(starts.get(k), to));
    }

    static double least(Orbit arc, Big from, Big to) {
        double ends = Math.min(arc.after(from).distance().value(), arc.after(to).distance().value());
        Big pass = arc.periapsis(0);
        if (arc.period != null) {
            // The first passage at or after the beginning.
            Big turns = from.sub(pass).div(arc.period);
            Big first = pass.add(arc.period.mul(Big.of(turns.rint())));
            pass = first.compareTo(from) < 0 ? first.add(arc.period) : first;
        }
        return pass.compareTo(from) >= 0 && pass.compareTo(to) <= 0 ? arc.q.value() : ends;
    }
}
