package spacemod.frames;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.frames.Exact.Q;
import spacemod.frames.Exact.V;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;

/** Seeded sweeps of every row of the two accuracy tables in the CORE-03 spec (R9). */
class AccuracySweepTest {

    private static final int CASES = 1500;
    private static final double EPS = 0x1p-53;
    private static final double FLOOR = 1e-12;

    private final Random random = new Random(20261215);

    private Vector3 direction() {
        while (true) {
            Vector3 v = new Vector3(random.nextGaussian(), random.nextGaussian(),
                    random.nextGaussian());
            double n = v.norm();
            if (n > 1e-3) {
                return v.scale(1 / n);
            }
        }
    }

    private Vector3 vector(double minExponent, double maxExponent) {
        return direction().scale(Math.pow(10,
                minExponent + (maxExponent - minExponent) * random.nextDouble()));
    }

    // Slightly under the limits, so that sums of two stay inside the supported range.
    private Vector3 position() {
        return vector(-6, 15.6);
    }

    private Vector3 velocity() {
        return vector(-6, 8.6);
    }

    /** A vector that is either unrelated to {@code base} or close to it, to exercise cancellation. */
    private Vector3 nearOrFar(Vector3 base, Vector3 far, double maxOffsetExponent) {
        return random.nextBoolean() ? far : base.plus(vector(-6, maxOffsetExponent));
    }

    private Vector3 angularVelocity() {
        return random.nextInt(10) == 0 ? Vector3.ZERO : vector(-11.99, 0.99);
    }

    private long instant() {
        long magnitude = (long) Math.pow(10, 16 * random.nextDouble());
        return random.nextBoolean() ? magnitude : -magnitude;
    }

    private double[] quaternion() {
        double[] c = new double[4];
        double squares = 0;
        for (int i = 0; i < 4; i++) {
            c[i] = random.nextGaussian();
            squares += c[i] * c[i];
        }
        double scale = (1 + 1.8e-6 * (random.nextDouble() - 0.5)) / Math.sqrt(squares);
        for (int i = 0; i < 4; i++) {
            c[i] *= scale;
        }
        return c;
    }

    private static Rotation rotation(double[] c) {
        return new Rotation(c[0], c[1], c[2], c[3]);
    }

    private static Q exact(double[] c) {
        return Q.normalised(c[0], c[1], c[2], c[3]);
    }

    private static AstroState astro(Vector3 r, Vector3 v) {
        return new AstroState("b", 77, new StateVector(r, v));
    }

    private static double len(Vector3 v) {
        return V.of(v).length();
    }

    private static void check(String what, V exact, Vector3 actual, double bound) {
        double error = exact.minus(V.of(actual)).length();
        assertTrue(error <= bound + FLOOR,
                () -> what + ": error " + error + " exceeds " + bound + " + floor");
    }

    private static void checkAngle(String what, Q exact, Rotation actual, double bound) {
        double error = exact.angleTo(actual);
        assertTrue(error <= bound, () -> what + ": angle " + error + " exceeds " + bound);
    }

    @Test
    void apply() {
        for (int n = 0; n < CASES; n++) {
            double[] c = quaternion();
            Vector3 v = position();
            check("apply", exact(c).apply(V.of(v)), rotation(c).apply(v), 32 * EPS * len(v));
        }
    }

    @Test
    void rotationAlgebra() {
        double h = Math.sqrt(0.5);
        Q m = Q.normalised(h, -h, 0, 0);
        for (int n = 0; n < CASES; n++) {
            double[] a = quaternion();
            double[] b = quaternion();
            checkAngle("inverse", exact(a).conjugate(), rotation(a).inverse(), 64 * EPS);
            checkAngle("after", exact(a).times(exact(b)), rotation(a).after(rotation(b)), 64 * EPS);
            checkAngle("toNative", m.times(exact(a)), NativeAxes.toNative(rotation(a)), 64 * EPS);
            checkAngle("toAstro", m.conjugate().times(exact(a)), NativeAxes.toAstro(rotation(a)),
                    64 * EPS);
        }
    }

    @Test
    void advanced() {
        for (int n = 0; n < CASES; n++) {
            double[] c = quaternion();
            Vector3 omega = angularVelocity();
            long from = instant();
            long to = random.nextBoolean() ? instant()
                    : from + (long) (Math.pow(10, 9 * random.nextDouble())
                            * (random.nextBoolean() ? 1 : -1));
            Q expected = exact(c);
            double phi = 0;
            if (!omega.equals(Vector3.ZERO)) {
                V w = V.of(omega);
                BigDecimal angle = w.norm().multiply(Exact.seconds(to - from), Exact.MC);
                phi = Math.abs(angle.doubleValue());
                BigDecimal[] half =
                        Exact.cosSin(angle.divide(BigDecimal.valueOf(2), Exact.MC));
                expected = new Q(half[0], w.unit().scale(half[1])).times(expected);
            }
            checkAngle("advanced", expected, rotation(c).advanced(omega, from, to),
                    (64 + 8 * phi) * EPS);
        }
    }

    @Test
    void convertBetweenBodies() {
        for (int n = 0; n < CASES; n++) {
            Map<String, String> parents = new HashMap<>();
            Map<String, StateVector> states = new HashMap<>();
            parents.put("common", "root");
            int up = random.nextInt(5);
            int down = up == 0 ? 1 + random.nextInt(4) : random.nextInt(5);
            V r;
            V v;
            Vector3 r0 = vector(-6, 15);
            Vector3 v0 = vector(-6, 8);
            r = V.of(r0);
            v = V.of(v0);
            double sumR = len(r0);
            double sumV = len(v0);
            Vector3 sharedR = vector(3, 14.9);
            for (int side = 0; side < 2; side++) {
                String parent = "common";
                for (int d = 0; d < (side == 0 ? up : down); d++) {
                    String id = (side == 0 ? "a" : "b") + d;
                    parents.put(id, parent);
                    StateVector s = new StateVector(
                            nearOrFar(sharedR, vector(-6, 14.9), 3), vector(-6, 8));
                    states.put(id, s);
                    r = side == 0 ? r.plus(V.of(s.position())) : r.minus(V.of(s.position()));
                    v = side == 0 ? v.plus(V.of(s.velocity())) : v.minus(V.of(s.velocity()));
                    sumR += len(s.position());
                    sumV += len(s.velocity());
                    parent = id;
                }
            }
            BodyTree tree = new BodyTree() {
                @Override
                public String parentOf(String body) {
                    return parents.get(body);
                }

                @Override
                public StateVector stateInParent(String body, long t) {
                    StateVector s = states.get(body);
                    if (s == null) {
                        throw new AssertionError("state of " + body + " is not needed");
                    }
                    return s;
                }
            };
            String from = up == 0 ? "common" : "a" + (up - 1);
            String to = down == 0 ? "common" : "b" + (down - 1);
            AstroState result = BodyFrames.convert(tree,
                    new AstroState(from, 77, new StateVector(r0, v0)), to);
            int m = up + down;
            check("convert position", r, result.state().position(), (m + 4) * EPS * sumR);
            check("convert velocity", v, result.state().velocity(), (m + 4) * EPS * sumV);
        }
    }

    @Test
    void bodyFixedBothDirections() {
        for (int n = 0; n < CASES; n++) {
            Vector3 axis = direction();
            Vector3 perpendicular = axis.cross(direction());
            Vector3 reference = perpendicular.scale(1 / perpendicular.norm())
                    .plus(axis.scale(9e-7 * (random.nextDouble() - 0.5)));
            axis = axis.scale(1 + 9e-7 * (random.nextDouble() - 0.5));
            double rate = random.nextInt(10) == 0 ? 0
                    : (random.nextBoolean() ? 1 : -1) * Math.pow(10, -9 + 10 * random.nextDouble());
            double theta0 = 20 * random.nextDouble() - 10;
            long t = instant();
            BodyFixedFrame frame = new BodyFixedFrame("b", axis, reference, rate, theta0);

            V k = V.of(axis).unit();
            V ref = V.of(reference);
            V i0 = ref.minus(k.scale(ref.dot(k))).unit();
            BigDecimal[] cs = Exact.cosSin(Exact.of(theta0)
                    .add(Exact.of(rate).multiply(Exact.seconds(t)), Exact.MC));
            V i = i0.scale(cs[0]).plus(k.cross(i0).scale(cs[1]));
            V j = k.cross(i);
            double bigTheta = Math.abs(theta0) + Math.abs(rate) * Math.abs(t / 1e6);
            double factor = (64 + 8 * bigTheta) * EPS;

            Vector3 r = position();
            Vector3 v = velocity();
            double velocityBound = factor * (len(v) + Math.abs(rate) * len(r));
            FixedState fixed = frame.toFixed(new AstroState("b", t, new StateVector(r, v)));
            V er = V.of(r);
            V w = V.of(v).minus(k.cross(er).scale(Exact.of(rate)));
            check("toFixed position", new V(i.dot(er), j.dot(er), k.dot(er)), fixed.position(),
                    factor * len(r));
            check("toFixed velocity", new V(i.dot(w), j.dot(w), k.dot(w)), fixed.velocity(),
                    velocityBound);

            AstroState inertial = frame.toInertial(new FixedState(r, v), t);
            V position = i.scale(Exact.of(r.x())).plus(j.scale(Exact.of(r.y())))
                    .plus(k.scale(Exact.of(r.z())));
            V velocity = i.scale(Exact.of(v.x())).plus(j.scale(Exact.of(v.y())))
                    .plus(k.scale(Exact.of(v.z())))
                    .plus(k.cross(position).scale(Exact.of(rate)));
            check("toInertial position", position, inertial.state().position(), factor * len(r));
            check("toInertial velocity", velocity, inertial.state().velocity(), velocityBound);
        }
    }

    @Test
    void shipToAstroAndReferencePoint() {
        for (int n = 0; n < CASES; n++) {
            double[] c = quaternion();
            Q q = exact(c);
            Vector3 rc = position();
            Vector3 vc = velocity();
            Vector3 omega = angularVelocity();
            Vector3 ref = position();
            Vector3 p = nearOrFar(ref, position(), 3);
            Vector3 pDot = velocity();
            ShipFrame ship = new ShipFrame(astro(rc, vc), rotation(c), omega, ref);
            V d = V.of(p).minus(V.of(ref));
            V off = q.apply(d);
            V spin = V.of(omega).cross(off);
            double wd = len(omega) * d.length();

            AstroState point = ship.toAstro(new ShipState(p, pDot));
            check("ship toAstro position", V.of(rc).plus(off), point.state().position(),
                    32 * EPS * (len(rc) + d.length()));
            check("ship toAstro velocity", V.of(vc).plus(spin).plus(q.apply(V.of(pDot))),
                    point.state().velocity(), 32 * EPS * (len(vc) + wd + len(pDot)));

            ShipFrame moved = ship.withReferencePoint(p);
            check("withReferencePoint position", V.of(rc).plus(off),
                    moved.craft().state().position(), 32 * EPS * (len(rc) + d.length()));
            check("withReferencePoint velocity", V.of(vc).plus(spin),
                    moved.craft().state().velocity(), 32 * EPS * (len(vc) + wd));
        }
    }

    @Test
    void astroToShip() {
        for (int n = 0; n < CASES; n++) {
            double[] c = quaternion();
            Q inverse = exact(c).conjugate();
            Vector3 rc = position();
            Vector3 vc = velocity();
            Vector3 omega = angularVelocity();
            Vector3 ref = position();
            Vector3 r = nearOrFar(rc, position(), 3);
            Vector3 v = nearOrFar(vc, velocity(), 2);
            ShipState result = new ShipFrame(astro(rc, vc), rotation(c), omega, ref)
                    .toShip(astro(r, v));
            V dr = V.of(r).minus(V.of(rc));
            V dv = V.of(v).minus(V.of(vc));
            check("ship toShip position", V.of(ref).plus(inverse.apply(dr)), result.position(),
                    32 * EPS * (len(ref) + dr.length()));
            check("ship toShip velocity", inverse.apply(dv.minus(V.of(omega).cross(dr))),
                    result.velocity(), 32 * EPS * (dv.length() + len(omega) * dr.length()));
        }
    }

    @Test
    void regionToNative() {
        for (int n = 0; n < CASES; n++) {
            Vector3 anchor = position();
            Vector3 rO = position();
            Vector3 vO = velocity();
            Vector3 r = nearOrFar(rO, position(), 3);
            Vector3 v = nearOrFar(vO, velocity(), 2);
            NativeState result = new RegionFrame(anchor, astro(rO, vO)).toNative(astro(r, v));
            V dr = V.of(r).minus(V.of(rO));
            V dv = V.of(v).minus(V.of(vO));
            check("region toNative position", V.of(anchor).plus(dr.m()), result.position(),
                    8 * EPS * (len(anchor) + dr.length()));
            check("region toNative velocity", dv.m(), result.velocity(), 8 * EPS * dv.length());
        }
    }

    @Test
    void regionToAstro() {
        for (int n = 0; n < CASES; n++) {
            Vector3 anchor = position();
            Vector3 rO = position();
            Vector3 vO = velocity();
            Vector3 x = nearOrFar(anchor, position(), 3);
            Vector3 u = velocity();
            AstroState result = new RegionFrame(anchor, astro(rO, vO))
                    .toAstro(new NativeState(x, u));
            V d = V.of(x).minus(V.of(anchor));
            check("region toAstro position", V.of(rO).plus(d.mt()), result.state().position(),
                    8 * EPS * (len(rO) + d.length()));
            check("region toAstro velocity", V.of(vO).plus(V.of(u).mt()), result.state().velocity(),
                    8 * EPS * (len(vO) + len(u)));
        }
    }

    @Test
    void regionToRegion() {
        for (int n = 0; n < CASES; n++) {
            Vector3 anchor = position();
            Vector3 targetAnchor = position();
            Vector3 rO = position();
            Vector3 vO = velocity();
            Vector3 rT = nearOrFar(rO, position(), 4);
            Vector3 vT = nearOrFar(vO, velocity(), 2);
            Vector3 x = nearOrFar(anchor, position(), 3);
            Vector3 u = velocity();
            NativeState result = new RegionFrame(anchor, astro(rO, vO)).toRegion(
                    new RegionFrame(targetAnchor, astro(rT, vT)), new NativeState(x, u));
            V d = V.of(x).minus(V.of(anchor));
            V dr = V.of(rO).minus(V.of(rT));
            V dv = V.of(vO).minus(V.of(vT));
            check("toRegion position", V.of(targetAnchor).plus(d).plus(dr.m()), result.position(),
                    16 * EPS * (len(targetAnchor) + d.length() + dr.length()));
            check("toRegion velocity", V.of(u).plus(dv.m()), result.velocity(),
                    16 * EPS * (len(u) + dv.length()));
        }
    }

    @Test
    void shipToNative() {
        for (int n = 0; n < CASES; n++) {
            double[] c = quaternion();
            Q q = exact(c);
            Vector3 anchor = position();
            Vector3 rO = n % 3 == 0 ? direction().scale(1.5e11) : position();
            Vector3 vO = velocity();
            Vector3 rc = n % 3 == 0 ? rO.plus(vector(-3, 3)) : nearOrFar(rO, position(), 3);
            Vector3 vc = nearOrFar(vO, velocity(), 2);
            Vector3 omega = angularVelocity();
            Vector3 ref = position();
            Vector3 p = nearOrFar(ref, position(), 2);
            Vector3 pDot = velocity();
            NativeState result = new RegionFrame(anchor, astro(rO, vO)).toNative(
                    new ShipFrame(astro(rc, vc), rotation(c), omega, ref), new ShipState(p, pDot));
            V d = V.of(p).minus(V.of(ref));
            V off = q.apply(d);
            V dr = V.of(rc).minus(V.of(rO));
            V dv = V.of(vc).minus(V.of(vO));
            check("ship->native position", V.of(anchor).plus(dr.plus(off).m()), result.position(),
                    32 * EPS * (len(anchor) + dr.length() + d.length()));
            check("ship->native velocity",
                    dv.plus(V.of(omega).cross(off)).plus(q.apply(V.of(pDot))).m(), result.velocity(),
                    32 * EPS * (dv.length() + len(omega) * d.length() + len(pDot)));
        }
    }

    @Test
    void nativeToShip() {
        for (int n = 0; n < CASES; n++) {
            double[] c = quaternion();
            Q inverse = exact(c).conjugate();
            Vector3 anchor = position();
            Vector3 rO = n % 3 == 0 ? direction().scale(1.5e11) : position();
            Vector3 vO = velocity();
            Vector3 rc = n % 3 == 0 ? rO.plus(vector(-3, 3)) : nearOrFar(rO, position(), 3);
            Vector3 vc = nearOrFar(vO, velocity(), 2);
            Vector3 omega = angularVelocity();
            Vector3 ref = position();
            Vector3 x = nearOrFar(anchor, position(), 3);
            Vector3 u = velocity();
            ShipState result = new RegionFrame(anchor, astro(rO, vO)).toShip(
                    new ShipFrame(astro(rc, vc), rotation(c), omega, ref), new NativeState(x, u));
            V d = V.of(x).minus(V.of(anchor));
            V craftOffset = V.of(rc).minus(V.of(rO));
            V dr = d.mt().minus(craftOffset);
            V dv = V.of(vc).minus(V.of(vO));
            double l = d.length() + craftOffset.length();
            check("native->ship position", V.of(ref).plus(inverse.apply(dr)), result.position(),
                    32 * EPS * (len(ref) + l));
            check("native->ship velocity",
                    inverse.apply(V.of(u).mt().minus(dv).minus(V.of(omega).cross(dr))),
                    result.velocity(), 32 * EPS * (len(u) + dv.length() + len(omega) * l));
        }
    }
}
