package world01.server;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.universe.CraftRecord;
import spacemod.universe.Place;
import world01.math.SpaceState;

/** Where in the space dimension craft are drawn. No recentring: craft that coast stay near their region's origin. */
final class Regions {
    private static final int GRID = 100_000;
    private static final double HEIGHT = 128;
    /** REGION-03's distance for sharing a region. */
    static final double JOIN = 192;

    static AstroState at(CoastingOrbit orbit, long t) {
        if (orbit.stateAt(t) instanceof CoastingOrbit.At at) {
            return at.state();
        }
        throw new IllegalStateException("no state at " + t + " from " + orbit.anchor());
    }

    static RegionFrame frame(Place.Region region, long t) {
        return new RegionFrame(Convert.vector(region.anchor()), at(region.origin(), t));
    }

    /** The region of a craft in space within reach of one of {@code arriving}, or null. */
    static Place.Region near(Collection<CraftRecord> all, List<SpaceState> arriving, long t) {
        for (CraftRecord craft : all) {
            if (craft.place().region() == null) {
                continue;
            }
            Vector3 there = at(craft.orbit(), t).state().position();
            for (SpaceState state : arriving) {
                if (state.state().state().position().minus(there).norm() <= JOIN) {
                    return craft.place().region();
                }
            }
        }
        return null;
    }

    /** A place of the grid that no region has, with the group's mean state as the region's origin. */
    static Place.Region create(Vec anchor, List<SpaceState> arriving) {
        Vector3 r = arriving.getFirst().state().state().position();
        Vector3 v = arriving.getFirst().state().state().velocity();
        Vector3 dr = Vector3.ZERO;
        Vector3 dv = Vector3.ZERO;
        for (SpaceState s : arriving) {
            dr = dr.plus(s.state().state().position().minus(r));
            dv = dv.plus(s.state().state().velocity().minus(v));
        }
        double share = 1.0 / arriving.size();
        AstroState first = arriving.getFirst().state();
        return new Place.Region(anchor, new CoastingOrbit(new AstroState(first.body(), first.t(),
                new StateVector(r.plus(dr.scale(share)), v.plus(dv.scale(share)))), Bodies.CATALOG));
    }

    static Vec freeAnchor(Collection<CraftRecord> all, Collection<Vec> promised) {
        Set<Vec> used = new HashSet<>(promised);
        for (CraftRecord craft : all) {
            if (craft.place().region() != null) {
                used.add(craft.place().region().anchor());
            }
        }
        for (int i = 1; ; i++) {
            Vec anchor = new Vec(i * GRID + 0.5, HEIGHT, 0.5);
            if (!used.contains(anchor)) {
                return anchor;
            }
        }
    }

    private Regions() {}
}
