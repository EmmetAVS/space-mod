package core08;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import spacemod.flight.Propulsion;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.plan.Craft;
import spacemod.plan.ManoeuvreNode;

/** Random plans over R4's range. {@link Range} has the last word on whether one is inside. */
final class Draw {
    record Case(Craft craft, List<ManoeuvreNode> nodes, Ideal ideal) {
        @Override
        public String toString() {
            return Range.describe(craft, nodes);
        }
    }

    /** The distance at which the period scale is 630 s. */
    static double lowest(double mu) {
        double s = Range.LEAST_SCALE / (2 * Math.PI);
        return Math.cbrt(mu * s * s);
    }

    private Draw() {}

    /** The velocity of a craft at {@code up * r}, at {@code f} times the circular speed. */
    private static Vector3 velocity(Random g, Vector3 up, double circular) {
        return switch (g.nextInt(6)) {
            case 0 -> T.randomAcross(g, up).scale(circular);                                    // circular
            case 1 -> T.randomAcross(g, up).scale(circular * T.spread(g, 0.2005, 2.495));       // at an apsis
            case 2 -> T.turn(T.randomAcross(g, up), T.randomAcross(g, up), 0.3 * g.nextGaussian())
                .scale(circular * (0.7 + 0.6 * g.nextDouble()));                                // ordinary orbits
            default -> T.randomUnit(g).scale(circular * T.spread(g, 0.2005, 2.495));
        };
    }

    /** A velocity after a node: any direction and speed, or a change of any size in a chosen direction. */
    private static Vector3 change(Random g, Vector3 up, Vector3 v, double circular, double least, double most) {
        Vector3 to = switch (g.nextInt(3)) {
            case 0 -> velocity(g, up, circular).minus(v);
            case 1 -> {
                Vector3 p = T.unit(v);
                Vector3 n = T.unit(up.cross(v));
                Vector3 one = switch (g.nextInt(3)) {
                    case 0 -> p;
                    case 1 -> n;
                    default -> p.cross(n);
                };
                yield one.scale((g.nextBoolean() ? 1 : -1) * T.spread(g, least, most));
            }
            default -> T.randomUnit(g).scale(T.spread(g, least, most));
        };
        return to;
    }

    static StateVector coast(String body, long t0, StateVector s, long t) {
        return Coast.of(new AstroState(body, t0, s), T.mu(body)).at(t) instanceof CoastResult.Success x
            ? x.state().state() : null;
    }

    /** One node inside R4's range, or null if this draw is not. */
    static Case one(Random g, String body) {
        double mu = T.mu(body);
        double low = lowest(mu) * 1.004;
        double r = switch (g.nextInt(4)) {
            case 0 -> T.spread(g, low, 0.979e12);
            case 1 -> T.spread(g, low, 3 * low);
            default -> T.log(g, low, 1000 * low);
        };
        if (body.equals(T.SUN)) {
            r = T.log(g, 1.4e10, 0.979e12);
        }
        return at(g, body, r, false);
    }

    /**
     * One node inside R4's range but faster than 99 km/s (about the Sun, close in) or farther than 9.9e11 m,
     * where R4 still requires a success; or null.
     */
    static Case beyond(Random g, String body, boolean fast) {
        double mu = T.mu(body);
        double r = fast ? T.spread(g, lowest(mu) * 1.004, 1.3e10) : T.spread(g, 1.0e12, 1.4e13);
        Case c = at(g, body, r, true);
        return c != null && c.ideal().beyond(0, c.nodes().get(0).time()) ? c : null;
    }

    /** {@code gentle}: changes that are small beside a high circular speed, as the engine's limits require. */
    private static Case at(Random g, String body, double r, boolean gentle) {
        double mu = T.mu(body);
        double circular = Math.sqrt(mu / r);
        double scale = Orbit.timeScale(r, mu);
        Vector3 up = g.nextInt(4) == 0 ? T.v(1, 0, 0) : T.randomUnit(g);
        Vector3 v = velocity(g, up, circular);
        if (!(up.cross(v).norm() > 0)) {
            return null;
        }
        Vector3 dv = gentle && g.nextInt(4) != 0 ? T.randomUnit(g).scale(T.spread(g, 0.0101, Math.min(4.9 * circular, 1.5e5)))
            : change(g, up, v, circular, 0.0101, 4.9 * circular);
        double size = dv.norm();
        if (!(size >= 0.01 && size <= 1.599 * 0.98e5)) {
            return null;
        }
        double ve = T.spread(g, Math.max(101.01, size / 1.599), 0.98e5);
        double x = size / ve;
        double burnt = -Math.expm1(-x);
        // Full-throttle times that the burn angle, the time and the acceleration allow.
        double least = ve * burnt / (150 * 0.999 * Math.exp(-1.03 * x - 1e-4 / ve) * 0.99);
        double most = Math.min(Math.min(0.4995 * scale, 17_990), ve * burnt / 1.001e-3);
        if (!(least < most)) {
            return null;
        }
        double seconds = T.spread(g, least, most);
        double acceleration = ve * burnt / seconds;
        double part = T.spread(g, 1.1001 * burnt, 0.98989);         // propellant / mass
        if (!(1.1001 * burnt < 0.98989)) {
            return null;
        }
        double dry = T.spread(g, 1.0101, Math.min(0.989e9, 0.989e9 * (1 - part) / part));
        double mass = dry / (1 - part);
        Propulsion engine = new Propulsion(dry, acceleration * mass, ve);
        double wait = seconds + 1.001 + switch (g.nextInt(4)) {
            case 0 -> 0;
            case 1 -> T.log(g, 1, 6e9);                             // up to two centuries: nothing limits the first coast
            default -> 2 * Math.PI * scale * 3 * g.nextDouble();
        };
        long t0 = g.nextInt(3) == 0 ? 0 : (long) T.log(g, 1, 1e16);
        if (!(wait < 4e12)) {
            return null;                                        // far out, a period can pass what a long holds
        }
        long node = t0 + (long) Math.ceil(wait * 1e6);
        StateVector there = new StateVector(up.scale(r), v);
        StateVector from = coast(body, node, there, t0);
        if (from == null) {
            return null;
        }
        StateVector now = coast(body, t0, from, node);
        if (now == null || !(now.position().cross(now.velocity()).norm() > 0)) {
            return null;
        }
        ManoeuvreNode n = ManoeuvreNode.between(node, now, now.velocity().plus(dv));
        return whole(new Craft(body, engine, T.flight(t0, from, part * mass)), List.of(n));
    }

    private static Case whole(Craft craft, List<ManoeuvreNode> nodes) {
        return whole(craft, nodes, Range.MOST_SENSITIVITY);
    }

    private static Case whole(Craft craft, List<ManoeuvreNode> nodes, double sensitivity) {
        Ideal ideal = new Ideal(craft, nodes);
        return Range.outside(craft, ideal, sensitivity) == null ? new Case(craft, List.copyOf(nodes), ideal) : null;
    }

    static final double YEAR = 365.25 * 86400;

    /**
     * Two to {@code count} nodes on a very elongated closed path, each near a periapsis, up to 39 periods and in
     * all up to 400 years apart. No node's arrival sensitivity is above {@code most} and, if {@code least} is
     * positive, one is above it. Turns are often chosen to bring the sensitivity close under {@code most}. Null
     * if this draw makes no such chain.
     */
    static Case elongated(Random g, String body, int count, double least, double most) {
        double mu = T.mu(body);
        double q = body.equals(T.SUN) ? g.nextBoolean() ? T.log(g, 4e8, 5e9) : T.log(g, 5e9, 3e11)
            : body.equals(T.EARTH) ? T.log(g, 6.6e6, 3e7) : T.log(g, 1.8e6, 1e7);
        // 1 - e. About the Earth and the Moon only very elongated paths come near the limit on sensitivity.
        double open = body.equals(T.SUN) ? T.log(g, 3e-4, g.nextBoolean() ? 1e-2 : 0.2) : T.log(g, 1e-4, 1e-2);
        double scale = Orbit.timeScale(q, mu);
        double period = 2 * Math.PI * Orbit.timeScale(q / open, mu);
        Vector3 up = T.randomUnit(g);
        StateVector low = new StateVector(up.scale(q), T.randomAcross(g, up).scale(Math.sqrt(mu * (2 - open) / q)));
        double ve = T.log(g, 5000, 30000);
        double part = 0.5 + 0.45 * g.nextDouble();
        double mass = T.log(g, 1200, 1e5);
        Propulsion engine = new Propulsion(mass * (1 - part), mass * T.log(g, 0.5, 30), ve);
        long passage = (long) 2e11 + (long) (1e12 * g.nextDouble());
        long t0 = passage - (long) (1e6 * T.log(g, 100, Math.min(1e5, period / 4)));
        StateVector from = coast(body, passage, low, t0);
        if (from == null) {
            return null;
        }
        Craft craft = new Craft(body, engine, T.flight(t0, from, mass * part));
        List<ManoeuvreNode> nodes = new ArrayList<>();
        Case good = null;
        long t = t0;
        for (int k = 0, tries = 0; k < count && tries < 3 * count + 6; tries++) {
            Orbit o = good == null ? new Orbit(from, mu) : good.ideal().arcs.get(k);
            if (o.period == null) {
                break;
            }
            double turn = o.period.value();
            double pass = o.periapsis(0).value();
            double jitter = scale * g.nextGaussian() * (g.nextInt(8) == 0 ? 20 : 2);
            int turns = 0;
            if (k > 0) {
                int room = (int) Math.min(39, (400 * YEAR - (t - t0) / 1e6) / turn);
                if (room < 1) {
                    break;
                }
                double one = Range.sensitivity(o, Big.of(pass + turn));
                double aim = switch (g.nextInt(4)) {
                    case 0, 1 -> most * (0.5 + 0.5 * g.nextDouble());
                    case 2 -> T.log(g, 1e-3 * most, most);
                    default -> Double.NaN;
                };
                turns = Double.isNaN(aim) ? g.nextBoolean() ? 30 + g.nextInt(10) : 1 + g.nextInt(39)
                    : (int) Math.max(1, Math.min(room, aim / one));
                turns = Math.min(turns, room);
            }
            double wait = pass + turns * turn + jitter;
            if (!(wait > 0 && wait < 2e10)) {
                continue;
            }
            long next = t + (long) (wait * 1e6);
            StateVector before = Transfers.doubles(o.after(Ideal.elapsed(t, next)));
            Vector3 dv = g.nextBoolean()
                ? T.unit(before.velocity()).scale((g.nextBoolean() ? 1 : -1) * T.log(g, 0.0101,
                    Math.max(0.02, Math.min(100, 0.3 * before.velocity().norm() * open))))
                : T.randomUnit(g).scale(T.log(g, 0.0101, 30));
            List<ManoeuvreNode> longer = new ArrayList<>(nodes);
            longer.add(ManoeuvreNode.between(next, before, before.velocity().plus(dv)));
            Case c = whole(craft, longer, most);
            if (c != null) {
                good = c;
                nodes = longer;
                t = next;
                k++;
            }
        }
        return good == null || good.nodes.size() < 2 || least > 0 && !(Range.mostSensitive(good.ideal()) > least)
            ? null : good;
    }

    /** Two to {@code count} nodes inside R4's range, large and tiny, up to 40 orbits apart. */
    static Case several(Random g, String body, int count) {
        double mu = T.mu(body);
        double low = lowest(mu);
        double r = body.equals(T.SUN) ? T.log(g, 2e10, 0.8e12) : T.log(g, 1.05 * low, 100 * low);
        return several(g, body, count, r);
    }

    /** As {@link #several}, but near {@code r}, which may be beyond CORE-06's range. */
    static Case several(Random g, String body, int count, double r) {
        double mu = T.mu(body);
        double circular = Math.sqrt(mu / r);
        Vector3 up = T.randomUnit(g);
        StateVector s = new StateVector(up.scale(r), T.turn(T.randomAcross(g, up), T.randomUnit(g),
            0.3 * g.nextGaussian()).scale(circular * (0.8 + 0.4 * g.nextDouble())));
        double ve = T.log(g, Math.max(1500, circular / 4), Math.min(0.98e5, Math.max(6000, 4 * circular)));
        double part = 0.5 + 0.48 * g.nextDouble();
        double mass = T.log(g, 1200, 1e6);
        double scale = Orbit.timeScale(r, mu);
        double acceleration = T.log(g, Math.max(2e-3, 0.02 * circular / scale), 20);
        Propulsion engine = new Propulsion(mass * (1 - part), mass * acceleration, ve);
        long t0 = (long) (1e12 * g.nextDouble());
        Craft craft = new Craft(body, engine, T.flight(t0, s, mass * part));
        List<ManoeuvreNode> nodes = new ArrayList<>();
        Case good = null;
        long t = t0;
        StateVector now = s;
        for (int k = 0, tries = 0; k < count && tries < 200; tries++) {
            Orbit o = new Orbit(now, mu);
            double period = o.period == null ? Range.periodScale(now.position().norm(), mu) : o.period.value();
            double turns = o.period == null ? 0.9 * g.nextDouble() : switch (g.nextInt(4)) {
                case 0 -> 39.9;
                case 1 -> 30 + 9.9 * g.nextDouble();
                default -> T.log(g, 0.05, 39);
            };
            if (!(turns * period < 4e12)) {
                continue;
            }
            long next = t + (long) (turns * period * 1e6);
            StateVector before = coast(body, t, now, next);
            if (before == null) {
                continue;
            }
            double here = Math.sqrt(mu / before.position().norm());
            Vector3 dv = k % 2 == 0 ? change(g, T.unit(before.position()), before.velocity(), here, 1, 0.6 * here)
                : T.randomUnit(g).scale(T.log(g, 0.0101, 1));
            ManoeuvreNode n = ManoeuvreNode.between(next, before, before.velocity().plus(dv));
            List<ManoeuvreNode> longer = new ArrayList<>(nodes);
            longer.add(n);
            Case c = whole(craft, longer);
            if (c != null) {
                good = c;
                nodes = longer;
                now = new StateVector(before.position(), before.velocity().plus(n.inertial(before)));
                t = next;
                k++;
            }
        }
        return good == null || good.nodes.size() < 2 ? null : good;
    }
}
