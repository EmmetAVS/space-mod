package spacemod.orbit;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Exact near-radial classification (ExecPlan D30; task spec, near-radial rule and decision P3).
 *
 * <p>Decides, from the represented double inputs alone and before any Kepler solve, whether the
 * exact trajectory comes closer to the centre than {@code c = f·|r₀|} at some time in the closed
 * span {@code [min(0, Δt), max(0, Δt)]}. There is no tolerance band. Every comparison is
 * certified: first with double interval arithmetic (each correctly rounded operation widened
 * outward by one ulp), and only when that cannot decide, with {@link BigDecimal} interval
 * arithmetic with directed rounding at increasing precision, in the manner of Shewchuk's adaptive
 * predicates.
 *
 * <ol>
 *   <li>The orbit has a point inside {@code c} if and only if {@code r_p < c}. The radius obeys
 *       {@code q(r) = αr² − 2r + p ≥ 0} on the orbit, whose smallest positive root is
 *       {@code r_p}, so {@code r_p < c ⟺ q(c) < 0}. Multiplied by μ, with {@code s = |r₀|}:
 *       {@code A = H² − f²S²V²} and {@code r_p < c ⟺ A < 0 ∨ A² < 4f²(1−f)²μ²S²}, a sign of
 *       polynomials in the exact inputs ({@code H² = |r₀×v₀|²}, {@code S² = |r₀|²},
 *       {@code V² = |v₀|²}).
 *   <li>If so, the span is inside if and only if it meets the open window
 *       {@code (t_k − τ_c, t_k + τ_c)} around some periapsis passage {@code t_k = t_p + kP}, where
 *       {@code τ_c} is the time from periapsis to radius {@code c}. The universal anomalies of the
 *       nearest periapsis and of radius {@code c} are enclosed by certified sign changes, and the
 *       times by the monotonicity of {@code t(χ)}.
 * </ol>
 *
 * <p>An exact tie ({@code |r(Δt)| = c} exactly) is a transcendental coincidence that no finite
 * precision settles; if 3200 digits do not decide, the result is
 * {@link Result#OUTSIDE_UNDECIDED}, which callers treat as outside ("equality succeeds").
 */
final class NearRadialClassifier {

    /** Classification of a span. */
    enum Result {
        /** The span comes closer than {@code c} to the centre. */
        INSIDE,
        /** It does not. */
        OUTSIDE,
        /** No finite precision up to the cap decided; treated as outside. */
        OUTSIDE_UNDECIDED,
        /** A radius or anomaly of the window decision exceeds the double range. */
        UNREPRESENTABLE
    }

    /** Precisions (decimal digits) tried after the double filter. */
    private static final List<Integer> PRECISIONS = List.of(50, 100, 200, 400, 800, 1600, 3200);

    /** How often the {@link BigDecimal} fallback ran, by stage; for tests and diagnostics. */
    static final AtomicLong EXACT_STAGE1 = new AtomicLong();
    static final AtomicLong BIG_STAGE2 = new AtomicLong();
    static final AtomicLong STAGE2 = new AtomicLong();

    private NearRadialClassifier() {
    }

    static Result classify(Vector3 r, Vector3 v, double mu, double f, double dt) {
        if (!periapsisInside(r, v, mu, f)) {
            return Result.OUTSIDE;
        }
        STAGE2.incrementAndGet();
        double lo = Math.min(0.0, dt);
        double hi = Math.max(0.0, dt);
        int conic = exactAlphaSign(r, v, mu);
        int radialSign = KeplerPropagator.exactDot(r, v).signum();
        Decision d = window(new DoubleCtx(), r, v, mu, f, lo, hi, conic, radialSign);
        if (d != Decision.UNKNOWN) {
            return d == Decision.TRUE ? Result.INSIDE : Result.OUTSIDE;
        }
        BIG_STAGE2.incrementAndGet();
        for (int digits : PRECISIONS) {
            try {
                d = window(new BigCtx(digits), r, v, mu, f, lo, hi, conic, radialSign);
            } catch (Unrepresentable e) {
                return Result.UNREPRESENTABLE;
            }
            if (d != Decision.UNKNOWN) {
                return d == Decision.TRUE ? Result.INSIDE : Result.OUTSIDE;
            }
        }
        return Result.OUTSIDE_UNDECIDED;
    }

    // ---------------------------------------------------------------- stage 1: r_p < c ?

    /** True if and only if r_p < f·|r₀| exactly for the represented inputs. */
    static boolean periapsisInside(Vector3 r, Vector3 v, double mu, double f) {
        DIv s2 = dot(r, r);
        DIv v2 = dot(v, v);
        DIv hx = DIv.prod(r.y(), v.z()).sub(DIv.prod(r.z(), v.y()));
        DIv hy = DIv.prod(r.z(), v.x()).sub(DIv.prod(r.x(), v.z()));
        DIv hz = DIv.prod(r.x(), v.y()).sub(DIv.prod(r.y(), v.x()));
        DIv h2 = hx.sqr().add(hy.sqr()).add(hz.sqr());
        DIv ff = DIv.point(f).sqr();
        DIv a = h2.sub(ff.mulIv(s2).mulIv(v2));
        DIv om = DIv.point(1.0).sub(DIv.point(f));
        DIv b = DIv.point(4.0).mulIv(ff).mulIv(om.sqr()).mulIv(DIv.point(mu).sqr()).mulIv(s2);
        if (a.finite() && b.finite()) {
            if (a.hi < 0.0) {
                return true;
            }
            DIv a2 = a.sqr();
            if (a2.hi < b.lo) {
                return true;
            }
            if (a.lo >= 0.0 && a2.lo >= b.hi) {
                return false;
            }
        }
        EXACT_STAGE1.incrementAndGet();
        return periapsisInsideExact(r, v, mu, f);
    }

    private static boolean periapsisInsideExact(Vector3 r, Vector3 v, double mu, double f) {
        BigDecimal s2 = KeplerPropagator.exactDot(r, r);
        BigDecimal v2 = KeplerPropagator.exactDot(v, v);
        BigDecimal rx = new BigDecimal(r.x());
        BigDecimal ry = new BigDecimal(r.y());
        BigDecimal rz = new BigDecimal(r.z());
        BigDecimal vx = new BigDecimal(v.x());
        BigDecimal vy = new BigDecimal(v.y());
        BigDecimal vz = new BigDecimal(v.z());
        BigDecimal hx = ry.multiply(vz).subtract(rz.multiply(vy));
        BigDecimal hy = rz.multiply(vx).subtract(rx.multiply(vz));
        BigDecimal hz = rx.multiply(vy).subtract(ry.multiply(vx));
        BigDecimal h2 = hx.multiply(hx).add(hy.multiply(hy)).add(hz.multiply(hz));
        BigDecimal bf = new BigDecimal(f);
        BigDecimal ff = bf.multiply(bf);
        BigDecimal a = h2.subtract(ff.multiply(s2).multiply(v2));
        if (a.signum() < 0) {
            return true;
        }
        BigDecimal om = BigDecimal.ONE.subtract(bf);
        BigDecimal m = new BigDecimal(mu);
        BigDecimal b = BigDecimal.valueOf(4).multiply(ff).multiply(om).multiply(om).multiply(m)
                .multiply(m).multiply(s2);
        return a.multiply(a).compareTo(b) < 0;
    }

    /** Exact sign of α = 2/|r₀| − |v₀|²/μ, from 4μ² versus |r₀|²·|v₀|⁴. */
    private static int exactAlphaSign(Vector3 r, Vector3 v, double mu) {
        BigDecimal s2 = KeplerPropagator.exactDot(r, r);
        BigDecimal v2 = KeplerPropagator.exactDot(v, v);
        BigDecimal m = new BigDecimal(mu);
        return m.multiply(m).multiply(BigDecimal.valueOf(4))
                .compareTo(s2.multiply(v2).multiply(v2));
    }

    private static DIv dot(Vector3 a, Vector3 b) {
        return DIv.prod(a.x(), b.x()).add(DIv.prod(a.y(), b.y())).add(DIv.prod(a.z(), b.z()));
    }

    // ---------------------------------------------------------------- stage 2: time windows

    private enum Decision { TRUE, FALSE, UNKNOWN }

    /**
     * Whether the span [lo, hi] meets an open window around a periapsis passage, decided in the
     * arithmetic of {@code k}. Returns UNKNOWN when this precision cannot decide.
     */
    private static Decision window(Ctx k, Vector3 rv, Vector3 vv, double mu, double f, double lo,
            double hi, int conic, int radialSign) {
        Num rx = k.of(rv.x());
        Num ry = k.of(rv.y());
        Num rz = k.of(rv.z());
        Num vx = k.of(vv.x());
        Num vy = k.of(vv.y());
        Num vz = k.of(vv.z());
        Num muN = k.of(mu);
        Num s2 = rx.mul(rx).add(ry.mul(ry)).add(rz.mul(rz));
        Num v2 = vx.mul(vx).add(vy.mul(vy)).add(vz.mul(vz));
        Num rvDot = rx.mul(vx).add(ry.mul(vy)).add(rz.mul(vz));
        Num hx = ry.mul(vz).sub(rz.mul(vy));
        Num hy = rz.mul(vx).sub(rx.mul(vz));
        Num hz = rx.mul(vy).sub(ry.mul(vx));
        Num h2 = hx.mul(hx).add(hy.mul(hy)).add(hz.mul(hz));
        Num s = s2.sqrt();
        Num sqrtMu = muN.sqrt();
        Num one = k.of(1.0);
        Num two = k.of(2.0);
        Num alpha = two.div(s).sub(v2.div(muN));
        if (conic == 0) {
            alpha = k.of(0.0);
        }
        Num p = h2.div(muN);
        Num ecc = one.sub(alpha.mul(p)).sqrt();
        Num rp = p.div(one.add(ecc));
        Num c = k.of(f).mul(s);
        Num sigma0 = rvDot.div(sqrtMu);
        Num oneMinusAlphaR0 = one.sub(alpha.mul(s));
        if (!alpha.bounded() || !ecc.bounded() || !rp.bounded() || !sigma0.bounded()) {
            return Decision.UNKNOWN;
        }

        // τ_c is measured from the nearer apse, like the start in nearestPassage, so its anomaly
        // stays within about a quarter period. Measured from periapsis, a c just inside apoapsis
        // lies so close to half a period that no bracket around it can be certified.
        Num tau;
        if (conic > 0 && one.sub(alpha.mul(c)).negative() && alpha.positive()) {
            Num ra = one.add(ecc).div(alpha);
            // Radius c lies at ±δ from apoapsis, the root of c + e·U2(δ) = r_a.
            Num fromApo = timeToRadius(k, alpha, c, ecc, ra, ra, ra.sub(c), true);
            tau = fromApo == null ? null : k.twoPi().div(alpha.mul(alpha.sqrt()))
                    .div(two).sub(fromApo).div(sqrtMu);
        } else {
            // Radius c lies at ±δ from periapsis, the root of r_p + e·U2(δ) = c.
            Num fromPeri = timeToRadius(k, alpha, rp, ecc, c, rp, c.sub(rp), true);
            tau = fromPeri == null ? null : fromPeri.div(sqrtMu);
        }
        if (tau == null) {
            return Decision.UNKNOWN;
        }
        Num loN = k.of(lo);
        Num hiN = k.of(hi);

        Passage passage = nearestPassage(k, alpha, s, ecc, rp, oneMinusAlphaR0, sqrtMu, conic,
                radialSign);
        if (passage == null) {
            return Decision.UNKNOWN;
        }
        Num tP = passage.time();
        Num period = passage.period();
        if (!tP.bounded() || !tau.bounded()) {
            return Decision.UNKNOWN;
        }

        if (conic <= 0) {
            return meets(tP, tau, loN, hiN);
        }
        // Ellipse: passages repeat with the period P = 2π/(√μ·α^{3/2}).
        if (!alpha.positive()) {
            // Near-parabolic ellipse whose α enclosure reaches 0: the period is only bounded
            // below, by P ≥ 2π/(√μ·α_max^{3/2}). If even that keeps the neighbouring passages'
            // windows off the span, only the nearest passage matters.
            Num aMax = alpha.upperPoint();
            if (!aMax.positive()) {
                return Decision.UNKNOWN;
            }
            Num pMin = k.twoPi().div(sqrtMu.mul(aMax).mul(aMax.sqrt())).lowerPoint();
            Num nextStart = tP.add(pMin).sub(tau);
            Num prevEnd = tP.sub(pMin).add(tau);
            if (nextStart.sub(hiN).positive() && loN.sub(prevEnd).positive()) {
                return meets(tP, tau, loN, hiN);
            }
            return Decision.UNKNOWN;
        }
        if (period == null) {
            period = k.twoPi().div(sqrtMu.mul(alpha).mul(alpha.sqrt()));
        }
        if (hiN.sub(loN).sub(period).positive()) {
            return Decision.TRUE; // a span longer than a period contains a passage
        }
        if (!hiN.sub(loN).sub(period).negative()) {
            return Decision.UNKNOWN;
        }
        double pD = period.approx();
        double tpD = tP.approx();
        double tauD = tau.approx();
        long kMin = (long) Math.floor((lo - tpD - tauD) / pD) - 1;
        long kMax = (long) Math.ceil((hi - tpD + tauD) / pD) + 1;
        if (kMax - kMin > 8) {
            return Decision.UNKNOWN;
        }
        // Windows move monotonically with k, so certifying that the first candidate's window
        // ends at or before lo and the last one's starts at or after hi covers all passages.
        Num first = tP.add(period.mul(k.of((double) kMin))).add(tau);
        Num last = tP.add(period.mul(k.of((double) kMax))).sub(tau);
        if (first.sub(loN).positiveOrUnknown() || hiN.sub(last).positiveOrUnknown()) {
            return Decision.UNKNOWN;
        }
        boolean unknown = false;
        for (long j = kMin + 1; j < kMax; j++) {
            Num tk = tP.add(period.mul(k.of((double) j)));
            Decision dj = meets(tk, tau, loN, hiN);
            if (dj == Decision.TRUE) {
                return Decision.TRUE;
            }
            if (dj == Decision.UNKNOWN) {
                unknown = true;
            }
        }
        return unknown ? Decision.UNKNOWN : Decision.FALSE;
    }

    /** Time of a periapsis passage from the start, and the period if it was needed for it. */
    private record Passage(Num time, Num period) {
    }

    /** The periapsis passage nearest the start, or null if this arithmetic cannot enclose it. */
    private static Passage nearestPassage(Ctx k, Num alpha, Num s, Num ecc, Num rp,
            Num oneMinusAlphaR0, Num sqrtMu, int conic, int radialSign) {
        Num one = k.of(1.0);
        // The start, measured from the nearer apse so that its anomaly stays within a quarter
        // period, where the radius equation is well conditioned:
        //   inner half (|r₀| ≤ a, or not an ellipse): Δ₀ from periapsis, r_p + e·U2(Δ₀) = |r₀|;
        //   outer half of an ellipse (1 − α|r₀| < 0): Δ₀ from apoapsis, |r₀| + e·U2(Δ₀) = r_a.
        // The side follows the exact sign of r₀·v₀ (outbound: after periapsis, before apoapsis).
        boolean fromApoapsis = conic > 0 && oneMinusAlphaR0.negative();
        Num tP;
        Num period = null;
        if (fromApoapsis) {
            if (!alpha.positive()) {
                return null;
            }
            Num ra = one.add(ecc).div(alpha);
            Num fromApo = timeToRadius(k, alpha, s, ecc, ra, ra, ra.sub(s), true);
            if (fromApo == null) {
                return null;
            }
            fromApo = fromApo.div(sqrtMu);
            period = k.twoPi().div(sqrtMu.mul(alpha).mul(alpha.sqrt()));
            // Apoapsis is fromApo after the start when outbound, before it when inbound; a
            // periapsis passage is half a period before apoapsis.
            Num tA = radialSign > 0 ? fromApo : fromApo.neg();
            tP = tA.sub(period.div(k.of(2.0)));
        } else {
            if (radialSign == 0) {
                return null; // σ₀ = 0 off apoapsis is periapsis, excluded by r_p < c
            }
            Num fromPeri = timeToRadius(k, alpha, rp, ecc, s, rp, s.sub(rp), false);
            if (fromPeri == null) {
                return null;
            }
            fromPeri = fromPeri.div(sqrtMu);
            tP = radialSign > 0 ? fromPeri.neg() : fromPeri;
        }
        return new Passage(tP, period);
    }

    // ---------------------------------------------------------------- time from periapsis

    /** Digits for {@link #timeAfterPeriapsis}: the enclosure is then far below one ulp. */
    private static final int PASSAGE_DIGITS = 40;

    /**
     * The time from the periapsis passage nearest the end of the span to that end, rounded to
     * double only after the subtraction, or NaN if it cannot be computed. A span ending very
     * close to a deep periapsis needs it: t_p formed in double differs from the duration by a
     * few of its own ulps, which there moves the velocity by more than the accuracy target.
     */
    static double timeAfterPeriapsis(Vector3 r, Vector3 v, double mu, double duration) {
        try {
            Ctx k = new BigCtx(PASSAGE_DIGITS);
            Num rx = k.of(r.x());
            Num ry = k.of(r.y());
            Num rz = k.of(r.z());
            Num vx = k.of(v.x());
            Num vy = k.of(v.y());
            Num vz = k.of(v.z());
            Num muN = k.of(mu);
            Num s = rx.sqr().add(ry.sqr()).add(rz.sqr()).sqrt();
            Num v2 = vx.sqr().add(vy.sqr()).add(vz.sqr());
            Num hx = ry.mul(vz).sub(rz.mul(vy));
            Num hy = rz.mul(vx).sub(rx.mul(vz));
            Num hz = rx.mul(vy).sub(ry.mul(vx));
            Num h2 = hx.sqr().add(hy.sqr()).add(hz.sqr());
            int conic = exactAlphaSign(r, v, mu);
            Num one = k.of(1.0);
            Num alpha = conic == 0 ? k.of(0.0) : k.of(2.0).div(s).sub(v2.div(muN));
            Num p = h2.div(muN);
            Num ecc = one.sub(alpha.mul(p)).sqrt();
            Num rp = p.div(one.add(ecc));
            Num sqrtMu = muN.sqrt();
            Passage passage = nearestPassage(k, alpha, s, ecc, rp, one.sub(alpha.mul(s)), sqrtMu,
                    conic, KeplerPropagator.exactDot(r, v).signum());
            if (passage == null) {
                return Double.NaN;
            }
            Num tau = k.of(duration).sub(passage.time());
            if (conic > 0) {
                Num period = passage.period() != null ? passage.period()
                        : k.twoPi().div(sqrtMu.mul(alpha).mul(alpha.sqrt()));
                double turns = Math.rint(tau.approx() / period.approx());
                tau = tau.sub(period.mul(k.of(turns)));
            }
            return tau.approx();
        } catch (Unbounded | Unrepresentable | ArithmeticException e) {
            return Double.NaN;
        }
    }

    /** Closed-form double estimate of the anomaly Δ ≥ 0 from periapsis with e·U2(Δ) = gap. */
    private static double anomalySeed(double alpha, double ecc, double gap) {
        double u2 = gap / ecc;
        if (alpha > 0.0) {
            double sa = Math.sqrt(alpha);
            return 2.0 / sa * StrictMath.asin(Math.min(1.0, Math.sqrt(alpha * u2 / 2.0)));
        }
        if (alpha < 0.0) {
            double sa = Math.sqrt(-alpha);
            return 2.0 / sa * KeplerPropagator.asinh(Math.sqrt(-alpha * u2 / 2.0));
        }
        return Math.sqrt(2.0 * u2);
    }

    /**
     * Certified enclosure [lo, hi] of the root Δ > 0 of base + e·U2(Δ) − radius, which is
     * increasing in Δ (slope e·U1 > 0 up to half a period): Newton steps from the seed, then a
     * bracket whose end values have certified opposite signs. With {@code zeroBelow}, Δ = 0 is an
     * admissible lower end, because base ≤ radius is known exactly: r_p < c from stage 1, or
     * |r₀| ≤ r_a. The widening loop is bounded, so a refused bracket costs little.
     */
    private static Num[] bracketRadius(Ctx k, Num alpha, Num rp, Num ecc, Num radius, double seed,
            boolean zeroBelow) {
        Num x = k.of(seed);
        for (int i = 0; i < k.newtonSteps(); i++) {
            if (!(x.approx() > 0.0)) {
                break;
            }
            Num[] u = universal(k, alpha, x);
            Num g = rp.add(ecc.mul(u[2])).sub(radius);
            Num dg = ecc.mul(u[1]);
            if (!dg.positive()) {
                break;
            }
            x = x.sub(g.div(dg)).mid();
        }
        double scale = Math.max(Math.abs(x.approx()),
                Math.max(Math.sqrt(radius.magnitude() * 0x1p-50), Double.MIN_NORMAL));
        Num h = k.relStep(scale);
        for (int i = 0; i < 4 * k.digits() + 40; i++) {
            Num a = x.sub(h).lowerPoint();
            Num b = x.add(h).upperPoint();
            boolean aOk;
            if (!(a.approx() > 0.0)) {
                if (!zeroBelow) {
                    return null;
                }
                a = k.of(0.0);
                aOk = true;
            } else {
                Num[] ua = universal(k, alpha, a);
                aOk = rp.add(ecc.mul(ua[2])).sub(radius).negative();
            }
            // For ellipses U2 increases only up to half a period (αΔ² = π²); a bracket that might
            // reach beyond it could hold a second root, so it is refused.
            Num zb = alpha.mul(b.sqr());
            if (!zb.negative() && zb.magnitude() >= 9.8) {
                return null;
            }
            Num[] ub = universal(k, alpha, b);
            Num gb = rp.add(ecc.mul(ub[2])).sub(radius);
            if (aOk && gb.positive()) {
                return new Num[] {a, b};
            }
            if (!gb.bounded()) {
                return null;
            }
            h = h.add(h);
        }
        return null;
    }

    /** TRUE if (t − τ, t + τ) certainly meets [lo, hi], FALSE if certainly not. */
    private static Decision meets(Num t, Num tau, Num lo, Num hi) {
        Num start = t.sub(tau);
        Num end = t.add(tau);
        Decision a = hi.sub(start).positive() ? Decision.TRUE
                : !hi.sub(start).positiveOrUnknown() ? Decision.FALSE : Decision.UNKNOWN;
        Decision b = end.sub(lo).positive() ? Decision.TRUE
                : !end.sub(lo).positiveOrUnknown() ? Decision.FALSE : Decision.UNKNOWN;
        if (a == Decision.FALSE || b == Decision.FALSE) {
            return Decision.FALSE;
        }
        return a == Decision.TRUE && b == Decision.TRUE ? Decision.TRUE : Decision.UNKNOWN;
    }

    /**
     * √μ times the time from an apse at distance {@code apse} to the anomaly Δ > 0 where
     * base + e·U2(Δ) = radius, or null if this arithmetic cannot enclose it. {@code gap} is
     * radius − base in the arithmetic of {@code k}: as a difference of doubles it would vanish
     * next to the apse, and the seed with it. Measured from an apse (σ = 0) the time
     * apse·U1 + U3 adds terms of one sign and increases with the anomaly.
     */
    private static Num timeToRadius(Ctx k, Num alpha, Num base, Num ecc, Num radius, Num apse,
            Num gap, boolean zeroBelow) {
        double seed = anomalySeed(alpha.approx(), ecc.approx(), Math.max(gap.approx(), 0.0));
        Num[] d = Double.isFinite(seed)
                ? bracketRadius(k, alpha, base, ecc, radius, seed, zeroBelow) : null;
        return d == null ? null : timeFromApse(k, alpha, apse, d[0]).lowerPoint()
                .hull(timeFromApse(k, alpha, apse, d[1]).upperPoint());
    }

    private static Num timeFromApse(Ctx k, Num alpha, Num rp, Num delta) {
        Num[] u = universal(k, alpha, delta);
        return rp.mul(u[1]).add(u[3]);
    }

    /** U0..U3 at χ: U0 = 1 − z·c2, U1 = χ(1 − z·c3), U2 = χ²c2, U3 = χ³c3, z = αχ². */
    private static Num[] universal(Ctx k, Num alpha, Num chi) {
        Num chi2 = chi.sqr();
        Num z = alpha.mul(chi2);
        Num[] cs = stumpff23(k, z);
        Num one = k.of(1.0);
        Num u0 = one.sub(z.mul(cs[0]));
        Num u1 = chi.mul(one.sub(z.mul(cs[1])));
        Num u2 = chi2.mul(cs[0]);
        Num u3 = chi2.mul(chi).mul(cs[1]);
        return new Num[] {u0, u1, u2, u3};
    }

    /**
     * Enclosures of c2(z) = Σ(−z)ʲ/(2j+2)! and c3(z) = Σ(−z)ʲ/(2j+3)!. Once the term ratio is at
     * most 1/2 the tail after term j is bounded by |term j|, which is added as an interval.
     */
    private static Num[] stumpff23(Ctx k, Num z) {
        double zMax = z.magnitude();
        if (!Double.isFinite(zMax)) {
            return new Num[] {k.entire(), k.entire()};
        }
        Num negZ = z.neg();
        Num t2 = k.of(0.5);
        Num t3 = k.of(1.0).div(k.of(6.0));
        Num c2 = t2;
        Num c3 = t3;
        double logTerm = 0.0;
        double stop = -(k.digits() + 6);
        double lz = zMax > 0.0 ? Math.log10(zMax) : -400.0;
        for (int j = 0; j < 200_000; j++) {
            double d2 = (2.0 * j + 3.0) * (2.0 * j + 4.0);
            double d3 = (2.0 * j + 4.0) * (2.0 * j + 5.0);
            t2 = t2.mul(negZ).div(k.of(d2));
            t3 = t3.mul(negZ).div(k.of(d3));
            c2 = c2.add(t2);
            c3 = c3.add(t3);
            logTerm += lz - Math.log10(d3);
            if (zMax / d2 <= 0.5 && (logTerm < stop || zMax == 0.0)) {
                return new Num[] {c2.add(t2.symmetric()), c3.add(t3.symmetric())};
            }
        }
        return new Num[] {k.entire(), k.entire()};
    }

    // ---------------------------------------------------------------- arithmetic

    /** An enclosure of a real number. */
    interface Num {
        Num add(Num o);

        Num sub(Num o);

        Num mul(Num o);

        Num div(Num o);

        Num sqrt();

        Num sqr();

        Num neg();

        /** The hull of both enclosures. */
        Num hull(Num o);

        /** A point near the middle, for Newton steps (not an enclosure of anything). */
        Num mid();

        Num lowerPoint();

        Num upperPoint();

        /** [−m, m] with m the largest magnitude in this enclosure. */
        Num symmetric();

        boolean positive();

        boolean negative();

        /** False only when certainly ≤ 0. */
        boolean positiveOrUnknown();

        boolean bounded();

        double approx();

        /** Largest magnitude, as a double (rounded up; may be infinite). */
        double magnitude();
    }

    /** Factory for one arithmetic. */
    interface Ctx {
        Num of(double x);

        Num entire();

        Num twoPi();

        /** A point step of about this relative size times x. */
        Num relStep(double x);

        int digits();

        int newtonSteps();
    }

    /** Double intervals, widened outward by one ulp per correctly rounded operation. */
    static final class DIv implements Num {
        final double lo;
        final double hi;

        DIv(double lo, double hi) {
            if (Double.isNaN(lo) || Double.isNaN(hi)) {
                this.lo = Double.NEGATIVE_INFINITY;
                this.hi = Double.POSITIVE_INFINITY;
            } else {
                this.lo = lo;
                this.hi = hi;
            }
        }

        static DIv point(double x) {
            return new DIv(x, x);
        }

        static DIv prod(double a, double b) {
            double p = a * b;
            if (p == 0.0 && (a == 0.0 || b == 0.0)) {
                return point(0.0);
            }
            return new DIv(Math.nextDown(p), Math.nextUp(p));
        }

        boolean finite() {
            return Double.isFinite(lo) && Double.isFinite(hi);
        }

        @Override
        public DIv add(Num o) {
            DIv b = (DIv) o;
            return new DIv(Math.nextDown(lo + b.lo), Math.nextUp(hi + b.hi));
        }

        @Override
        public DIv sub(Num o) {
            DIv b = (DIv) o;
            return new DIv(Math.nextDown(lo - b.hi), Math.nextUp(hi - b.lo));
        }

        DIv mulIv(DIv b) {
            return mul(b);
        }

        @Override
        public DIv mul(Num o) {
            DIv b = (DIv) o;
            if (lo == hi && b.lo == b.hi && (lo == 0.0 || b.lo == 0.0)) {
                return point(0.0);
            }
            double p1 = lo * b.lo;
            double p2 = lo * b.hi;
            double p3 = hi * b.lo;
            double p4 = hi * b.hi;
            double mn = Math.min(Math.min(p1, p2), Math.min(p3, p4));
            double mx = Math.max(Math.max(p1, p2), Math.max(p3, p4));
            return new DIv(Math.nextDown(mn), Math.nextUp(mx));
        }

        @Override
        public DIv div(Num o) {
            DIv b = (DIv) o;
            if (b.lo <= 0.0 && b.hi >= 0.0) {
                return new DIv(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
            }
            double p1 = lo / b.lo;
            double p2 = lo / b.hi;
            double p3 = hi / b.lo;
            double p4 = hi / b.hi;
            double mn = Math.min(Math.min(p1, p2), Math.min(p3, p4));
            double mx = Math.max(Math.max(p1, p2), Math.max(p3, p4));
            return new DIv(Math.nextDown(mn), Math.nextUp(mx));
        }

        @Override
        public DIv sqrt() {
            if (hi < 0.0) {
                return new DIv(Double.NaN, Double.NaN);
            }
            double l = lo <= 0.0 ? 0.0 : Math.max(0.0, Math.nextDown(Math.sqrt(lo)));
            return new DIv(l, Math.nextUp(Math.sqrt(hi)));
        }

        @Override
        public DIv sqr() {
            if (lo >= 0.0) {
                return new DIv(Math.nextDown(lo * lo), Math.nextUp(hi * hi));
            }
            if (hi <= 0.0) {
                return new DIv(Math.nextDown(hi * hi), Math.nextUp(lo * lo));
            }
            double m = Math.max(-lo, hi);
            return new DIv(0.0, Math.nextUp(m * m));
        }

        @Override
        public DIv neg() {
            return new DIv(-hi, -lo);
        }

        @Override
        public DIv hull(Num o) {
            DIv b = (DIv) o;
            return new DIv(Math.min(lo, b.lo), Math.max(hi, b.hi));
        }

        @Override
        public DIv mid() {
            return point(lo == hi ? lo : 0.5 * lo + 0.5 * hi);
        }

        @Override
        public DIv lowerPoint() {
            return point(lo);
        }

        @Override
        public DIv upperPoint() {
            return point(hi);
        }

        @Override
        public DIv symmetric() {
            double m = Math.max(Math.abs(lo), Math.abs(hi));
            return new DIv(-m, m);
        }

        @Override
        public boolean positive() {
            return lo > 0.0;
        }

        @Override
        public boolean negative() {
            return hi < 0.0;
        }

        @Override
        public boolean positiveOrUnknown() {
            return hi > 0.0;
        }

        @Override
        public boolean bounded() {
            return finite();
        }

        @Override
        public double approx() {
            return lo == hi ? lo : 0.5 * lo + 0.5 * hi;
        }

        @Override
        public double magnitude() {
            return Math.max(Math.abs(lo), Math.abs(hi));
        }
    }

    static final class DoubleCtx implements Ctx {
        @Override
        public Num of(double x) {
            return DIv.point(x);
        }

        @Override
        public Num entire() {
            return new DIv(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
        }

        @Override
        public Num twoPi() {
            // Math.PI is the double just below π.
            return new DIv(2.0 * Math.PI, 2.0 * Math.nextUp(Math.PI));
        }

        @Override
        public Num relStep(double x) {
            return DIv.point(x * 0x1p-44);
        }

        @Override
        public int digits() {
            return 17;
        }

        @Override
        public int newtonSteps() {
            return 3;
        }
    }

    /** BigDecimal intervals: lower bounds rounded toward −∞, upper bounds toward +∞. */
    static final class BIv implements Num {
        final BigDecimal lo;
        final BigDecimal hi;
        final BigCtx k;

        BIv(BigDecimal lo, BigDecimal hi, BigCtx k) {
            this.lo = lo;
            this.hi = hi;
            this.k = k;
        }

        private BIv make(BigDecimal l, BigDecimal h) {
            return new BIv(l.round(k.down), h.round(k.up), k);
        }

        @Override
        public BIv add(Num o) {
            BIv b = (BIv) o;
            return new BIv(lo.add(b.lo, k.down), hi.add(b.hi, k.up), k);
        }

        @Override
        public BIv sub(Num o) {
            BIv b = (BIv) o;
            return new BIv(lo.subtract(b.hi, k.down), hi.subtract(b.lo, k.up), k);
        }

        @Override
        public BIv mul(Num o) {
            BIv b = (BIv) o;
            BigDecimal p1 = lo.multiply(b.lo);
            BigDecimal p2 = lo.multiply(b.hi);
            BigDecimal p3 = hi.multiply(b.lo);
            BigDecimal p4 = hi.multiply(b.hi);
            return make(p1.min(p2).min(p3.min(p4)), p1.max(p2).max(p3.max(p4)));
        }

        @Override
        public BIv div(Num o) {
            BIv b = (BIv) o;
            if (b.lo.signum() <= 0 && b.hi.signum() >= 0) {
                throw new Unbounded();
            }
            BigDecimal[] q = {lo.divide(b.lo, k.down), lo.divide(b.hi, k.down),
                hi.divide(b.lo, k.down), hi.divide(b.hi, k.down)};
            BigDecimal[] r = {lo.divide(b.lo, k.up), lo.divide(b.hi, k.up),
                hi.divide(b.lo, k.up), hi.divide(b.hi, k.up)};
            return new BIv(q[0].min(q[1]).min(q[2].min(q[3])),
                    r[0].max(r[1]).max(r[2].max(r[3])), k);
        }

        @Override
        public BIv sqrt() {
            if (hi.signum() < 0) {
                throw new Unbounded();
            }
            BigDecimal l = lo.signum() <= 0 ? BigDecimal.ZERO : sqrtDown(lo);
            return new BIv(l, sqrtUp(hi), k);
        }

        private BigDecimal sqrtDown(BigDecimal x) {
            BigDecimal s = x.sqrt(k.wide).round(k.down);
            while (s.multiply(s).compareTo(x) > 0) {
                s = s.subtract(s.ulp());
            }
            return s;
        }

        private BigDecimal sqrtUp(BigDecimal x) {
            BigDecimal s = x.sqrt(k.wide).round(k.up);
            while (s.multiply(s).compareTo(x) < 0) {
                s = s.add(s.ulp());
            }
            return s;
        }

        @Override
        public BIv sqr() {
            if (lo.signum() >= 0) {
                return make(lo.multiply(lo), hi.multiply(hi));
            }
            if (hi.signum() <= 0) {
                return make(hi.multiply(hi), lo.multiply(lo));
            }
            BigDecimal m = lo.negate().max(hi);
            return make(BigDecimal.ZERO, m.multiply(m));
        }

        @Override
        public BIv neg() {
            return new BIv(hi.negate(), lo.negate(), k);
        }

        @Override
        public BIv hull(Num o) {
            BIv b = (BIv) o;
            return new BIv(lo.min(b.lo), hi.max(b.hi), k);
        }

        @Override
        public BIv mid() {
            BigDecimal m = lo.add(hi).divide(BigDecimal.valueOf(2), k.near);
            return new BIv(m, m, k);
        }

        @Override
        public BIv lowerPoint() {
            return new BIv(lo, lo, k);
        }

        @Override
        public BIv upperPoint() {
            return new BIv(hi, hi, k);
        }

        @Override
        public BIv symmetric() {
            BigDecimal m = lo.abs().max(hi.abs());
            return new BIv(m.negate(), m, k);
        }

        @Override
        public boolean positive() {
            return lo.signum() > 0;
        }

        @Override
        public boolean negative() {
            return hi.signum() < 0;
        }

        @Override
        public boolean positiveOrUnknown() {
            return hi.signum() > 0;
        }

        @Override
        public boolean bounded() {
            return true;
        }

        @Override
        public double approx() {
            return lo.add(hi).doubleValue() * 0.5;
        }

        @Override
        public double magnitude() {
            double m = Math.max(Math.abs(lo.doubleValue()), Math.abs(hi.doubleValue()));
            return Math.nextUp(m);
        }
    }

    /** Thrown when a BigDecimal enclosure would be unbounded; the precision is undecided. */
    private static final class Unbounded extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Unbounded() {
            super(null, null, false, false);
        }
    }

    /** Thrown when a radius or anomaly in the window decision exceeds the double range. */
    private static final class Unrepresentable extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Unrepresentable() {
            super(null, null, false, false);
        }
    }

    static final class BigCtx implements Ctx {
        final int digits;
        final MathContext down;
        final MathContext up;
        final MathContext near;
        final MathContext wide;
        private BIv twoPi;

        BigCtx(int digits) {
            this.digits = digits;
            this.down = new MathContext(digits, RoundingMode.FLOOR);
            this.up = new MathContext(digits, RoundingMode.CEILING);
            this.near = new MathContext(digits, RoundingMode.HALF_EVEN);
            this.wide = new MathContext(digits + 4, RoundingMode.HALF_EVEN);
        }

        @Override
        public Num of(double x) {
            BigDecimal b = new BigDecimal(x);
            return new BIv(b.round(down), b.round(up), this);
        }

        @Override
        public Num entire() {
            throw new Unbounded();
        }

        /** 2π = 32·atan(1/5) − 8·atan(1/239) (Machin), with alternating-series tail bounds. */
        @Override
        public Num twoPi() {
            if (twoPi == null) {
                twoPi = (BIv) atanInv(5).mul(of(32.0)).sub(atanInv(239).mul(of(8.0)));
            }
            return twoPi;
        }

        private Num atanInv(int n) {
            Num x = of(1.0).div(of(n));
            Num x2 = x.sqr();
            Num power = x;
            Num sum = x;
            for (int j = 1; j < 100_000; j++) {
                power = power.mul(x2);
                Num term = power.div(of(2.0 * j + 1.0));
                sum = (j % 2 == 1) ? sum.sub(term) : sum.add(term);
                if (((BIv) term).hi.compareTo(BigDecimal.ONE.movePointLeft(digits + 6)) < 0) {
                    return sum.add(term.symmetric());
                }
            }
            throw new Unbounded();
        }

        @Override
        public Num relStep(double x) {
            if (!Double.isFinite(x)) {
                throw new Unrepresentable();
            }
            BigDecimal s = new BigDecimal(x).multiply(BigDecimal.ONE.movePointLeft(digits - 8))
                    .round(near);
            return new BIv(s, s, this);
        }

        @Override
        public int digits() {
            return digits;
        }

        @Override
        public int newtonSteps() {
            return 4 + 32 - Integer.numberOfLeadingZeros(digits);
        }
    }

    /** Runs a BigDecimal-precision window decision, mapping unbounded enclosures to UNKNOWN. */
    private static Decision window(BigCtx k, Vector3 r, Vector3 v, double mu, double f,
            double lo, double hi, int conic, int radialSign) {
        try {
            return window((Ctx) k, r, v, mu, f, lo, hi, conic, radialSign);
        } catch (Unbounded | ArithmeticException e) {
            return Decision.UNKNOWN;
        }
    }
}
