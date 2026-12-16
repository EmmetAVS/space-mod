package core03;

import static core03.Exact.EPS;
import static core03.Exact.add;
import static core03.Exact.d;
import static core03.Exact.eps;
import static core03.Exact.mul;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import core03.Exact.PV;
import core03.Exact.Q;
import core03.Exact.V;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import spacemod.frames.AstroState;
import spacemod.frames.BodyFixedFrame;
import spacemod.frames.FixedState;
import spacemod.frames.NativeAxes;
import spacemod.frames.NativeState;
import spacemod.frames.RegionFrame;
import spacemod.frames.Rotation;
import spacemod.frames.ShipFrame;
import spacemod.frames.ShipState;
import spacemod.orbit.Vector3;

/**
 * Acceptance criterion 2: every row of both R9 tables except BodyFrames.convert (see
 * {@link BodyFramesTest}), on seeded inputs across the supported range, against exact values.
 */
class AccuracyTest {
    private static final int N = 4000;
    private static final double ANGLE_BOUND = 64 * 0x1p-53;

    private static BigDecimal norm(Vector3 v) {
        return V.of(v).norm();
    }

    private static BigDecimal normDiff(Vector3 a, Vector3 b) {
        return V.of(a).minus(V.of(b)).norm();
    }

    @Test
    void rotationApply() {
        Tally tally = new Tally("R9.apply");
        Gen g = new Gen(0xC0301L);
        for (int c = 0; c < N; c++) {
            Rotation q = g.rotation();
            Vector3 v = g.pos();
            List<Object> in = List.of(q, v);
            try {
                tally.vector(c, "apply", in, Q.of(q).rotate(V.of(v)), q.apply(v), eps(32, norm(v)));
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    @Test
    void rotationInverse() {
        Tally tally = new Tally("R9.inverse");
        Gen g = new Gen(0xC0302L);
        for (int c = 0; c < N; c++) {
            Rotation q = g.rotation();
            try {
                tally.angle(c, q, Q.of(q).conj(), q.inverse(), ANGLE_BOUND);
            } catch (RuntimeException e) {
                tally.error(c, q, e);
            }
        }
        tally.finish();
    }

    @Test
    void rotationAfter() {
        Tally tally = new Tally("R9.after");
        Gen g = new Gen(0xC0303L);
        for (int c = 0; c < N; c++) {
            Rotation a = g.rotation();
            Rotation b = g.rotation();
            List<Object> in = List.of(a, b);
            try {
                tally.angle(c, in, Q.of(a).mul(Q.of(b)), a.after(b), ANGLE_BOUND);
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    @Test
    void nativeAxesRotationToNative() {
        Tally tally = new Tally("R9.NativeAxes.toNative(Rotation)");
        Gen g = new Gen(0xC0304L);
        Q m = Q.of(1, -1, 0, 0); // a quarter turn about X taking +Y to -Z and +Z to +Y
        for (int c = 0; c < N; c++) {
            Rotation q = g.rotation();
            try {
                tally.angle(c, q, m.mul(Q.of(q)), NativeAxes.toNative(q), ANGLE_BOUND);
            } catch (RuntimeException e) {
                tally.error(c, q, e);
            }
        }
        tally.finish();
    }

    @Test
    void nativeAxesRotationToAstro() {
        Tally tally = new Tally("R9.NativeAxes.toAstro(Rotation)");
        Gen g = new Gen(0xC0305L);
        Q mt = Q.of(1, 1, 0, 0);
        for (int c = 0; c < N; c++) {
            Rotation o = g.rotation();
            try {
                tally.angle(c, o, mt.mul(Q.of(o)), NativeAxes.toAstro(o), ANGLE_BOUND);
            } catch (RuntimeException e) {
                tally.error(c, o, e);
            }
        }
        tally.finish();
    }

    @Test
    void rotationAdvanced() {
        Tally tally = new Tally("R9.advanced");
        Gen g = new Gen(0xC0306L);
        int backwards = 0;
        int zero = 0;
        int offAxis = 0;
        for (int c = 0; c < N; c++) {
            Rotation q = g.rotation();
            Vector3 omega = g.omega();
            long from;
            long to;
            if (c % 2 == 0) {
                from = g.instant();
                to = g.instant();
            } else { // short intervals at large epochs: the integers must be subtracted first
                from = g.instant() / 2;
                long delta = (long) g.logUniform(0, 10);
                to = g.rnd.nextBoolean() ? from + delta : from - delta;
            }
            if (to < from) {
                backwards++;
            }
            if (omega.equals(Vector3.ZERO)) {
                zero++;
            } else if (omega.x() != 0 && omega.y() != 0 && omega.z() != 0) {
                offAxis++;
            }
            List<Object> in = List.of(q, omega, from, to);
            double phi = omega.norm() * Math.abs((double) (to - from)) / 1e6;
            try {
                tally.angle(c, in, Ref.advanced(Q.of(q), V.of(omega), from, to),
                        q.advanced(omega, from, to), (64 + 8 * phi) * 0x1p-53);
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        assertTrue(backwards > 500 && zero > 100 && offAxis > 2000, "generator coverage");
        tally.finish();
    }

    /** A spin axis and reference direction that satisfy R5, not always exactly unit or perpendicular. */
    private static Vector3[] axes(Gen g) {
        if (g.rnd.nextInt(100) < 6) {
            return new Vector3[] {new Vector3(0, 0, 1), new Vector3(1, 0, 0)};
        }
        Vector3 k = g.unit();
        Vector3 other;
        do {
            other = g.unit();
        } while (k.cross(other).norm() < 0.1);
        Vector3 ref = k.cross(other);
        ref = ref.scale(1 / ref.norm());
        if (g.rnd.nextInt(100) < 25) {
            ref = ref.plus(k.scale(g.uniform(-0.8e-6, 0.8e-6)));
        }
        double sk = g.rnd.nextInt(100) < 25 ? 1 + g.uniform(-0.8e-6, 0.8e-6) : 1;
        double sr = g.rnd.nextInt(100) < 25 ? 1 + g.uniform(-0.8e-6, 0.8e-6) : 1;
        return new Vector3[] {k.scale(sk), ref.scale(sr)};
    }

    private static BigDecimal thetaFactor(double theta0, double rate, long t) {
        BigDecimal theta = add(d(theta0).abs(),
                Exact.div(mul(d(rate).abs(), BigDecimal.valueOf(t).abs()), Exact.MILLION));
        return add(d(64), mul(d(8), theta));
    }

    @Test
    void bodyFixedToFixed() {
        Tally tally = new Tally("R9.toFixed");
        Gen g = new Gen(0xC0307L);
        int retrograde = 0;
        int zero = 0;
        int negativeTime = 0;
        for (int c = 0; c < N; c++) {
            Vector3[] ax = axes(g);
            double rate = g.rate();
            double theta0 = g.angle();
            long t = g.instant();
            Vector3 r = g.pos();
            Vector3 v = g.vel();
            retrograde += rate < 0 ? 1 : 0;
            zero += rate == 0 ? 1 : 0;
            negativeTime += t < 0 ? 1 : 0;
            List<Object> in = List.of("k", ax[0], "ref", ax[1], "rate", rate, "theta0", theta0, "t", t, "r", r, "v", v);
            try {
                FixedState out = new BodyFixedFrame(Gen.BODY, ax[0], ax[1], rate, theta0)
                        .toFixed(Gen.astro(Gen.BODY, t, r, v));
                PV exact = new Ref.Fixed(ax[0], ax[1], rate, theta0).toFixed(V.of(r), V.of(v), t);
                BigDecimal f = thetaFactor(theta0, rate, t);
                tally.state(c, in, exact, out.position(), out.velocity(),
                        eps(f, norm(r)), eps(f, add(norm(v), mul(d(rate).abs(), norm(r)))));
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        assertTrue(retrograde > 800 && zero > 200 && negativeTime > 800, "generator coverage");
        tally.finish();
    }

    @Test
    void bodyFixedToInertial() {
        Tally tally = new Tally("R9.toInertial");
        Gen g = new Gen(0xC0308L);
        int retrograde = 0;
        int zero = 0;
        for (int c = 0; c < N; c++) {
            Vector3[] ax = axes(g);
            double rate = g.rate();
            double theta0 = g.angle();
            long t = g.instant();
            Vector3 r = g.pos();
            Vector3 v = g.vel();
            retrograde += rate < 0 ? 1 : 0;
            zero += rate == 0 ? 1 : 0;
            List<Object> in = List.of("k", ax[0], "ref", ax[1], "rate", rate, "theta0", theta0, "t", t, "r", r, "v", v);
            try {
                AstroState out = new BodyFixedFrame(Gen.BODY, ax[0], ax[1], rate, theta0)
                        .toInertial(new FixedState(r, v), t);
                assertEquals(Gen.BODY, out.body());
                assertEquals(t, out.t());
                PV exact = new Ref.Fixed(ax[0], ax[1], rate, theta0).toInertial(V.of(r), V.of(v), t);
                BigDecimal f = thetaFactor(theta0, rate, t);
                tally.state(c, in, exact, out.state().position(), out.state().velocity(),
                        eps(f, norm(r)), eps(f, add(norm(v), mul(d(rate).abs(), norm(r)))));
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        assertTrue(retrograde > 800 && zero > 200, "generator coverage");
        tally.finish();
    }

    private static ShipFrame ship(Gen g, long t) {
        return new ShipFrame(Gen.astro(Gen.BODY, t, g.pos(), g.vel()), g.rotation(), g.omega(), g.pos());
    }

    @Test
    void shipToAstro() {
        Tally tally = new Tally("R9.ShipFrame.toAstro");
        Gen g = new Gen(0xC0309L);
        for (int c = 0; c < N; c++) {
            ShipFrame s = ship(g, g.instant());
            ShipState p = new ShipState(g.posNear(s.referencePoint()), g.vel());
            List<Object> in = List.of(s, p);
            V rc = V.of(s.craft().state().position());
            V vc = V.of(s.craft().state().velocity());
            try {
                AstroState out = s.toAstro(p);
                assertEquals(s.craft().body(), out.body());
                assertEquals(s.craft().t(), out.t());
                PV exact = Ref.shipToAstro(rc, vc, Q.of(s.attitude()), V.of(s.angularVelocity()),
                        V.of(s.referencePoint()), V.of(p.position()), V.of(p.velocity()));
                BigDecimal arm = normDiff(p.position(), s.referencePoint());
                tally.state(c, in, exact, out.state().position(), out.state().velocity(),
                        eps(32, add(rc.norm(), arm)),
                        eps(32, add(add(vc.norm(), mul(norm(s.angularVelocity()), arm)), norm(p.velocity()))));
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    @Test
    void shipWithReferencePoint() {
        Tally tally = new Tally("R9.ShipFrame.withReferencePoint");
        Gen g = new Gen(0xC030AL);
        for (int c = 0; c < N; c++) {
            ShipFrame s = ship(g, g.instant());
            Vector3 moved = g.posNear(s.referencePoint());
            List<Object> in = List.of(s, moved);
            V rc = V.of(s.craft().state().position());
            V vc = V.of(s.craft().state().velocity());
            try {
                ShipFrame out = s.withReferencePoint(moved);
                assertEquals(s.craft().body(), out.craft().body());
                assertEquals(s.craft().t(), out.craft().t());
                assertEquals(s.attitude(), out.attitude());
                assertEquals(s.angularVelocity(), out.angularVelocity());
                assertEquals(moved, out.referencePoint());
                V off = Q.of(s.attitude()).rotate(V.of(moved).minus(V.of(s.referencePoint())));
                PV exact = new PV(rc.plus(off), vc.plus(V.of(s.angularVelocity()).cross(off)));
                BigDecimal arm = normDiff(moved, s.referencePoint());
                tally.state(c, in, exact, out.craft().state().position(), out.craft().state().velocity(),
                        eps(32, add(rc.norm(), arm)),
                        eps(32, add(vc.norm(), mul(norm(s.angularVelocity()), arm))));
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    @Test
    void shipToShip() {
        Tally tally = new Tally("R9.ShipFrame.toShip");
        Gen g = new Gen(0xC030BL);
        for (int c = 0; c < N; c++) {
            ShipFrame s = ship(g, g.instant());
            Vector3 rcD = s.craft().state().position();
            Vector3 vcD = s.craft().state().velocity();
            AstroState point = Gen.astro(Gen.BODY, s.craft().t(), g.posNear(rcD), g.velNear(vcD));
            List<Object> in = List.of(s, point);
            try {
                ShipState out = s.toShip(point);
                V r = V.of(point.state().position());
                V v = V.of(point.state().velocity());
                PV exact = Ref.astroToShip(V.of(rcD), V.of(vcD), Q.of(s.attitude()), V.of(s.angularVelocity()),
                        V.of(s.referencePoint()), r, v);
                BigDecimal arm = r.minus(V.of(rcD)).norm();
                tally.state(c, in, exact, out.position(), out.velocity(),
                        eps(32, add(norm(s.referencePoint()), arm)),
                        eps(32, add(v.minus(V.of(vcD)).norm(), mul(norm(s.angularVelocity()), arm))));
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    private static RegionFrame region(Gen g) {
        return new RegionFrame(g.pos(), Gen.astro(Gen.BODY, g.instant(), g.pos(), g.vel()));
    }

    @Test
    void regionToNative() {
        Tally tally = new Tally("R9.RegionFrame.toNative(AstroState)");
        Gen g = new Gen(0xC030CL);
        for (int c = 0; c < N; c++) {
            RegionFrame f = region(g);
            Vector3 roD = f.origin().state().position();
            Vector3 voD = f.origin().state().velocity();
            AstroState s = Gen.astro(Gen.BODY, f.origin().t(), g.posNear(roD), g.velNear(voD));
            List<Object> in = List.of(f, s);
            try {
                NativeState out = f.toNative(s);
                PV exact = Ref.astroToNative(V.of(f.anchor()), V.of(roD), V.of(voD),
                        V.of(s.state().position()), V.of(s.state().velocity()));
                tally.state(c, in, exact, out.position(), out.velocity(),
                        eps(8, add(norm(f.anchor()), normDiff(s.state().position(), roD))),
                        eps(8, normDiff(s.state().velocity(), voD)));
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    @Test
    void regionToAstro() {
        Tally tally = new Tally("R9.RegionFrame.toAstro");
        Gen g = new Gen(0xC030DL);
        for (int c = 0; c < N; c++) {
            RegionFrame f = region(g);
            NativeState s = new NativeState(g.posNear(f.anchor()), g.vel());
            List<Object> in = List.of(f, s);
            V ro = V.of(f.origin().state().position());
            V vo = V.of(f.origin().state().velocity());
            try {
                AstroState out = f.toAstro(s);
                assertEquals(f.origin().body(), out.body());
                assertEquals(f.origin().t(), out.t());
                PV exact = Ref.nativeToAstro(V.of(f.anchor()), ro, vo, V.of(s.position()), V.of(s.velocity()));
                tally.state(c, in, exact, out.state().position(), out.state().velocity(),
                        eps(8, add(ro.norm(), normDiff(s.position(), f.anchor()))),
                        eps(8, add(vo.norm(), norm(s.velocity()))));
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    @Test
    void regionToRegion() {
        Tally tally = new Tally("R9.RegionFrame.toRegion");
        Gen g = new Gen(0xC030EL);
        for (int c = 0; c < N; c++) {
            RegionFrame f = region(g);
            Vector3 roD = f.origin().state().position();
            Vector3 voD = f.origin().state().velocity();
            Vector3 anchor2 = g.rnd.nextInt(100) < 25 ? f.anchor() : g.pos();
            RegionFrame target = new RegionFrame(anchor2,
                    Gen.astro(Gen.BODY, f.origin().t(), g.posNear(roD), g.velNear(voD)));
            NativeState s = new NativeState(g.posNear(f.anchor()), g.vel());
            List<Object> in = List.of(f, target, s);
            Vector3 ro2 = target.origin().state().position();
            Vector3 vo2 = target.origin().state().velocity();
            try {
                NativeState out = f.toRegion(target, s);
                PV exact = Ref.nativeToRegion(V.of(f.anchor()), V.of(roD), V.of(voD), V.of(anchor2), V.of(ro2),
                        V.of(vo2), V.of(s.position()), V.of(s.velocity()));
                tally.state(c, in, exact, out.position(), out.velocity(),
                        eps(16, add(add(norm(anchor2), normDiff(s.position(), f.anchor())), normDiff(roD, ro2))),
                        eps(16, add(norm(s.velocity()), normDiff(voD, vo2))));
            } catch (RuntimeException e) {
                tally.error(c, in, e);
            }
        }
        tally.finish();
    }

    @Test
    void regionToNativeFromShip() {
        Tally tally = new Tally("R9.RegionFrame.toNative(ship, point)");
        Gen g = new Gen(0xC030FL);
        for (int c = 0; c < N; c++) {
            RegionFrame f = region(g);
            Vector3 roD = f.origin().state().position();
            Vector3 voD = f.origin().state().velocity();
            ShipFrame s = new ShipFrame(Gen.astro(Gen.BODY, f.origin().t(), g.posNear(roD), g.velNear(voD)),
                    g.rotation(), g.omega(), g.pos());
            ShipState p = new ShipState(g.posNear(s.referencePoint()), g.vel());
            checkShipToNative(tally, c, f, s, p);
        }
        tally.finish();
    }

    @Test
    void regionToShip() {
        Tally tally = new Tally("R9.RegionFrame.toShip(ship, state)");
        Gen g = new Gen(0xC0310L);
        for (int c = 0; c < N; c++) {
            RegionFrame f = region(g);
            Vector3 roD = f.origin().state().position();
            Vector3 voD = f.origin().state().velocity();
            ShipFrame s = new ShipFrame(Gen.astro(Gen.BODY, f.origin().t(), g.posNear(roD), g.velNear(voD)),
                    g.rotation(), g.omega(), g.pos());
            NativeState n = new NativeState(g.posNear(f.anchor()), g.vel());
            checkNativeToShip(tally, c, f, s, n);
        }
        tally.finish();
    }

    static void checkShipToNative(Tally tally, int c, RegionFrame f, ShipFrame s, ShipState p) {
        List<Object> in = List.of(f, s, p);
        V anchor = V.of(f.anchor());
        V ro = V.of(f.origin().state().position());
        V vo = V.of(f.origin().state().velocity());
        V rc = V.of(s.craft().state().position());
        V vc = V.of(s.craft().state().velocity());
        try {
            NativeState out = f.toNative(s, p);
            PV astro = Ref.shipToAstro(rc, vc, Q.of(s.attitude()), V.of(s.angularVelocity()),
                    V.of(s.referencePoint()), V.of(p.position()), V.of(p.velocity()));
            PV exact = Ref.astroToNative(anchor, ro, vo, astro.r(), astro.v());
            BigDecimal arm = normDiff(p.position(), s.referencePoint());
            tally.state(c, in, exact, out.position(), out.velocity(),
                    eps(32, add(add(anchor.norm(), rc.minus(ro).norm()), arm)),
                    eps(32, add(add(vc.minus(vo).norm(), mul(norm(s.angularVelocity()), arm)), norm(p.velocity()))));
        } catch (RuntimeException e) {
            tally.error(c, in, e);
        }
    }

    static void checkNativeToShip(Tally tally, int c, RegionFrame f, ShipFrame s, NativeState n) {
        List<Object> in = List.of(f, s, n);
        V anchor = V.of(f.anchor());
        V ro = V.of(f.origin().state().position());
        V vo = V.of(f.origin().state().velocity());
        V rc = V.of(s.craft().state().position());
        V vc = V.of(s.craft().state().velocity());
        try {
            ShipState out = f.toShip(s, n);
            PV astro = Ref.nativeToAstro(anchor, ro, vo, V.of(n.position()), V.of(n.velocity()));
            PV exact = Ref.astroToShip(rc, vc, Q.of(s.attitude()), V.of(s.angularVelocity()),
                    V.of(s.referencePoint()), astro.r(), astro.v());
            BigDecimal l = add(normDiff(n.position(), f.anchor()), rc.minus(ro).norm());
            tally.state(c, in, exact, out.position(), out.velocity(),
                    eps(32, add(norm(s.referencePoint()), l)),
                    eps(32, add(add(norm(n.velocity()), vc.minus(vo).norm()), mul(norm(s.angularVelocity()), l))));
        } catch (RuntimeException e) {
            tally.error(c, in, e);
        }
    }

    @Test
    void epsilonIsTheContracts() {
        assertEquals(0, EPS.compareTo(new BigDecimal(Math.scalb(1.0, -53))));
    }
}
