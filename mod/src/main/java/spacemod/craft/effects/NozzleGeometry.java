package spacemod.craft.effects;

import java.util.ArrayList;
import java.util.List;
import spacemod.craft.CraftDesign;
import spacemod.craft.math.Vec;

/**
 * The solid engine bell and attitude nozzles, as quads relative to the craft's centre. Each vertex
 * carries a fixed shade so the round shapes read as solid without world lighting.
 */
public final class NozzleGeometry {
    public record Vertex(Vec position, double shade) {}

    public static final double BELL_EXIT_RADIUS = 0.9;
    public static final double BELL_THROAT_RADIUS = 0.42;
    public static final double JET_EXIT_RADIUS = 0.17;

    /** How far down the bell from the hull's rear face the flat disc closing the throat sits. */
    private static final double THROAT_DISC_OFFSET = 0.03;

    private static final int BELL_SEGMENTS = 32;
    private static final int BELL_RINGS = 6;
    private static final int JET_SEGMENTS = 12;
    private static final Vec KEY_LIGHT = new Vec(0.40, 0.85, -0.35);

    /**
     * Outsides of the bell and of every jet nozzle: opaque, for an un-tinted draw. Quads, four
     * vertices each.
     */
    public static List<Vertex> hardware() {
        List<Vertex> quads = new ArrayList<>();
        Vec exit = centred(CraftEffects.MAIN_EXHAUST.origin());
        Vec axis = CraftEffects.MAIN_EXHAUST.direction();
        Vec mount = exit.sub(axis.scale(-CraftEffects.MAIN_EXHAUST.origin().z()));
        bellSurface(quads, mount, exit, axis, 1.0, false);
        for (CraftEffects.EffectEmitter jet : CraftEffects.allJets()) {
            Vec tip = centred(jet.origin());
            Vec base = tip.sub(jet.direction().scale(CraftEffects.JET_STANDOFF));
            tube(quads, base, tip, jet.direction(), JET_EXIT_RADIUS * 0.8, JET_EXIT_RADIUS * 1.15,
                    JET_SEGMENTS, 1.0, false);
            disc(quads, tip.sub(jet.direction().scale(0.02)), jet.direction(), JET_EXIT_RADIUS,
                    JET_SEGMENTS, 0.25);
        }
        return quads;
    }

    /** The inside of the bell, white shaded, for the caller to tint with its temperature. */
    public static List<Vertex> bellLining() {
        List<Vertex> quads = new ArrayList<>();
        Vec exit = centred(CraftEffects.MAIN_EXHAUST.origin());
        Vec axis = CraftEffects.MAIN_EXHAUST.direction();
        Vec mount = exit.sub(axis.scale(-CraftEffects.MAIN_EXHAUST.origin().z()));
        bellSurface(quads, mount, exit, axis, 0.95, true);
        // The bell has already widened at the disc's position; the rim has to reach the lining there.
        double radius = bellRadius(THROAT_DISC_OFFSET / exit.sub(mount).length()) * 0.95;
        disc(quads, mount.add(axis.scale(THROAT_DISC_OFFSET)), axis, radius, BELL_SEGMENTS, 1.0);
        return quads;
    }

    private static void bellSurface(List<Vertex> quads, Vec mount, Vec exit, Vec axis, double scale,
                                    boolean lining) {
        double depth = exit.sub(mount).length();
        for (int ring = 0; ring < BELL_RINGS; ring++) {
            double t0 = ring / (double) BELL_RINGS;
            double t1 = (ring + 1) / (double) BELL_RINGS;
            tube(quads, mount.add(axis.scale(depth * t0)), mount.add(axis.scale(depth * t1)), axis,
                    bellRadius(t0) * scale, bellRadius(t1) * scale, BELL_SEGMENTS,
                    lining ? 0.45 + 0.55 * (1 - t0) : 1.0, lining);
        }
    }

    private static double bellRadius(double t) {
        return BELL_THROAT_RADIUS + (BELL_EXIT_RADIUS - BELL_THROAT_RADIUS) * Math.sin(Math.PI / 2 * t);
    }

    private static void tube(List<Vertex> quads, Vec from, Vec to, Vec axis, double r0, double r1,
                             int segments, double brightness, boolean flat) {
        for (int i = 0; i < segments; i++) {
            Vec a = radial(axis, 2 * Math.PI * i / segments);
            Vec b = radial(axis, 2 * Math.PI * (i + 1) / segments);
            double sa = brightness * (flat ? 1 : shade(a));
            double sb = brightness * (flat ? 1 : shade(b));
            quads.add(new Vertex(from.add(a.scale(r0)), sa));
            quads.add(new Vertex(from.add(b.scale(r0)), sb));
            quads.add(new Vertex(to.add(b.scale(r1)), sb));
            quads.add(new Vertex(to.add(a.scale(r1)), sa));
        }
    }

    private static void disc(List<Vertex> quads, Vec centre, Vec axis, double radius, int segments,
                             double shade) {
        for (int i = 0; i < segments; i++) {
            Vec a = radial(axis, 2 * Math.PI * i / segments);
            Vec b = radial(axis, 2 * Math.PI * (i + 1) / segments);
            quads.add(new Vertex(centre, shade));
            quads.add(new Vertex(centre.add(a.scale(radius)), shade));
            quads.add(new Vertex(centre.add(b.scale(radius)), shade));
            quads.add(new Vertex(centre, shade));
        }
    }

    /** A unit vector at {@code angle} around a craft axis. */
    private static Vec radial(Vec axis, double angle) {
        double c = Math.cos(angle);
        double s = Math.sin(angle);
        if (Math.abs(axis.x()) > 0.5) {
            return new Vec(0, c, s);
        }
        return Math.abs(axis.y()) > 0.5 ? new Vec(c, 0, s) : new Vec(c, s, 0);
    }

    private static double shade(Vec normal) {
        double facing = normal.x() * KEY_LIGHT.x() + normal.y() * KEY_LIGHT.y() + normal.z() * KEY_LIGHT.z();
        return 0.55 + 0.45 * Math.max(0, facing);
    }

    private static Vec centred(Vec designPoint) {
        return designPoint.sub(CraftDesign.CENTRE);
    }

    private NozzleGeometry() {}
}
