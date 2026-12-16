package core03;

import static core03.Exact.d;

import core03.Exact.PV;
import core03.Exact.Q;
import core03.Exact.V;
import java.math.BigDecimal;
import spacemod.orbit.Vector3;

/** The contract's formulas (task spec R3 to R7, CORE-02 sections 3 to 7) in exact arithmetic. */
final class Ref {
    private Ref() {}

    static Q advanced(Q q, V omega, long from, long to) {
        BigDecimal rate = omega.norm();
        if (rate.signum() == 0) {
            return q;
        }
        BigDecimal dt = BigDecimal.valueOf(to).subtract(BigDecimal.valueOf(from));
        BigDecimal half = Exact.div(Exact.mul(rate, dt), BigDecimal.valueOf(2_000_000L));
        BigDecimal[] sc = Exact.sinCos(half);
        V axis = omega.unit();
        return new Q(sc[1], Exact.mul(sc[0], axis.x()), Exact.mul(sc[0], axis.y()), Exact.mul(sc[0], axis.z()))
                .mul(q);
    }

    static final class Fixed {
        final V k;
        final V i0;
        final BigDecimal omega;
        final BigDecimal theta0;

        Fixed(Vector3 spinAxis, Vector3 referenceDirection, double rate, double angleAtZero) {
            k = V.of(spinAxis).unit();
            V ref = V.of(referenceDirection);
            i0 = ref.minus(k.scale(ref.dot(k))).unit();
            omega = d(rate);
            theta0 = d(angleAtZero);
        }

        V[] axes(long t) {
            BigDecimal theta = Exact.add(theta0,
                    Exact.div(Exact.mul(omega, BigDecimal.valueOf(t)), Exact.MILLION));
            BigDecimal[] sc = Exact.sinCos(theta);
            V i = i0.scale(sc[1]).plus(k.cross(i0).scale(sc[0]));
            return new V[] {i, k.cross(i), k};
        }

        PV toFixed(V r, V v, long t) {
            V[] a = axes(t);
            V w = v.minus(k.cross(r).scale(omega));
            return new PV(new V(a[0].dot(r), a[1].dot(r), a[2].dot(r)),
                    new V(a[0].dot(w), a[1].dot(w), a[2].dot(w)));
        }

        PV toInertial(V rf, V vf, long t) {
            V[] a = axes(t);
            V r = a[0].scale(rf.x()).plus(a[1].scale(rf.y())).plus(a[2].scale(rf.z()));
            V v = a[0].scale(vf.x()).plus(a[1].scale(vf.y())).plus(a[2].scale(vf.z()))
                    .plus(k.cross(r).scale(omega));
            return new PV(r, v);
        }
    }

    static PV shipToAstro(V rc, V vc, Q q, V omega, V pref, V p, V pdot) {
        V off = q.rotate(p.minus(pref));
        return new PV(rc.plus(off), vc.plus(omega.cross(off)).plus(q.rotate(pdot)));
    }

    static PV astroToShip(V rc, V vc, Q q, V omega, V pref, V r, V v) {
        V rel = r.minus(rc);
        return new PV(pref.plus(q.conj().rotate(rel)), q.conj().rotate(v.minus(vc).minus(omega.cross(rel))));
    }

    static PV astroToNative(V anchor, V ro, V vo, V r, V v) {
        return new PV(anchor.plus(r.minus(ro).m()), v.minus(vo).m());
    }

    static PV nativeToAstro(V anchor, V ro, V vo, V n, V u) {
        return new PV(ro.plus(n.minus(anchor).mt()), vo.plus(u.mt()));
    }

    static PV nativeToRegion(V anchor, V ro, V vo, V anchor2, V ro2, V vo2, V n, V u) {
        return new PV(anchor2.plus(n.minus(anchor)).plus(ro.minus(ro2).m()), u.plus(vo.minus(vo2).m()));
    }
}
