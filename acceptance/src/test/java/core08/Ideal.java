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
    /** R2: a node with a smaller change of velocity never gets a burn. */
    static final double SMALLEST = 1e-9;
    /** R2's second attempt leaves out the nodes below this; R4's table is about the others. */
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

    static boolean atLeast(ManoeuvreNode n, double limit) {
        return Orbit.dot(big(n.deltaV()), big(n.deltaV())).compareTo(Big.of(limit).sq()) >= 0;
    }

    static boolean counts(ManoeuvreNode n) {
        return atLeast(n, LEAST);
    }

    /** Whether a node may get a burn or be left out, as the planner finds. */
    static boolean tiny(ManoeuvreNode n) {
        return atLeast(n, SMALLEST) && !counts(n);
    }

    /** The path of R2's second attempt, without the nodes below 0.001 m/s. */
    Ideal(Craft craft, List<ManoeuvreNode> all) {
        this(craft, all, LEAST);
    }

    /** The path of the first attempt, with every node from 1e-9 m/s. */
    static Ideal every(Craft craft, List<ManoeuvreNode> all) {
        return new Ideal(craft, all, SMALLEST);
    }

    private Ideal(Craft craft, List<ManoeuvreNode> all, double limit) {
        double mu = T.mu(craft.body());
        for (int i = 0; i < all.size(); i++) {
            if (atLeast(all.get(i), limit)) {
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

    /**
     * Whether the intended path, from the craft's state to {@code end}, goes faster than 99 km/s or farther
     * than 9.9e11 m from the body, where R4 no longer promises {@code accuracyGuaranteed}. {@code k} is the node
     * of the burn that ends there.
     */
    boolean beyond(int k, long end) {
        for (int i = 0; i <= k + 1 && i < arcs.size(); i++) {
            long from = starts.get(i);
            long to = i <= k ? Math.min(end, nodes.get(i).time()) : end;
            if (to < from) {
                continue;
            }
            if (beyond(arcs.get(i), elapsed(from, from), elapsed(from, to))) {
                return true;
            }
        }
        return false;
    }

    private static boolean beyond(Orbit arc, Big from, Big to) {
        for (Big t : new Big[] {from, to}) {
            Orbit.State s = t.signum() == 0 ? arc.start() : arc.after(t);
            if (s.distance().value() > FARTHEST || Orbit.norm(s.v()).value() > FASTEST) {
                return true;
            }
        }
        // Between the ends, speed peaks at periapsis and distance at apoapsis.
        if (passes(arc, arc.periapsis(0), from, to) && Orbit.norm(arc.h).div(arc.q).value() > FASTEST) {
            return true;
        }
        return arc.period != null && passes(arc, arc.periapsis(0).add(arc.period.shift(-1)), from, to)
            && Big.TWO.div(arc.alpha).sub(arc.q).value() > FARTHEST;
    }

    /** Whether a passage at {@code pass}, repeated each period of a closed arc, falls between two instants. */
    private static boolean passes(Orbit arc, Big pass, Big from, Big to) {
        if (arc.period != null) {
            Big first = pass.add(arc.period.mul(Big.of(from.sub(pass).div(arc.period).rint())));
            pass = first.compareTo(from) < 0 ? first.add(arc.period) : first;
        }
        return pass.compareTo(from) >= 0 && pass.compareTo(to) <= 0;
    }

    static final double FASTEST = 99e3;
    static final double FARTHEST = 9.9e11;

    /** Whether the coast to node {@code k > 0} is longer than R4's table allows after a node. */
    boolean longCoast(int k, double mu) {
        double gap = elapsed(nodes.get(k - 1).time(), nodes.get(k).time()).value();
        Orbit arc = arcs.get(k);
        return !(gap <= (arc.period != null ? 40 * arc.period.value()
            : Range.periodScale(before.get(k - 1).distance().value(), mu)));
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
