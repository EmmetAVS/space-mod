package core14mod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import core14.ModCases;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;
import spacemod.motion.Coast;
import spacemod.motion.CoastResult;
import spacemod.orbit.StateVector;

/** R5 on the mod's {@code CoastingOrbit}, bit for bit, and that it has no way to move an anchor. */
class ModCoastTest {
    private static final BodyCatalog CATALOG = new BodyCatalog();

    private static long[] bits(StateVector s) {
        return new long[] {Double.doubleToRawLongBits(s.position().x()), Double.doubleToRawLongBits(s.position().y()),
            Double.doubleToRawLongBits(s.position().z()), Double.doubleToRawLongBits(s.velocity().x()),
            Double.doubleToRawLongBits(s.velocity().y()), Double.doubleToRawLongBits(s.velocity().z())};
    }

    private static double[] six(AstroState s) {
        var r = s.state().position();
        var v = s.state().velocity();
        return new double[] {r.x(), r.y(), r.z(), v.x(), v.y(), v.z()};
    }

    private static void same(Coast rule, CoastingOrbit orbit, long t, String where) {
        if (rule.at(t) instanceof CoastResult.Success want) {
            var got = assertInstanceOf(CoastingOrbit.At.class, orbit.stateAt(t), where);
            assertEquals(want.state().body(), got.state().body());
            assertEquals(t, got.state().t());
            assertTrue(Arrays.equals(bits(want.state().state()), bits(got.state().state())), where + ": " + got);
        } else {
            var got = assertInstanceOf(CoastingOrbit.Failed.class, orbit.stateAt(t), where);
            assertEquals(((CoastResult.Failure) rule.at(t)).reason(), got.reason(), where);
        }
    }

    @Test
    void coastingOrbitIsTheCoast() {
        int failures = 0;
        for (int i = 0; i < 6000; i++) {
            Random g = new Random(i);
            AstroState anchor = ModCases.anchor(g, i);
            if (anchor == null) {
                continue;
            }
            var orbit = new CoastingOrbit(anchor, CATALOG);
            // R5: "for its anchor". It has always stored -0.0 as 0.0, as NBT does; == ignores that.
            AstroState kept = orbit.anchor();
            for (int j = 0; j < 6; j++) {
                assertTrue(six(anchor)[j] == six(kept)[j], "the anchor is " + kept + ", not " + anchor);
            }
            assertEquals(List.of(anchor.body(), anchor.t()), List.of(kept.body(), kept.t()));
            Coast rule = Coast.of(kept, CATALOG.body(anchor.body()).mu());
            for (int k = 0; k < 10; k++) {
                long t = k == 0 ? anchor.t() : k == 1 ? anchor.t() + 2_592_000_000_001L
                    : (long) Math.exp(g.nextDouble() * Math.log(0x1p62));
                same(rule, orbit, t, anchor + " at " + t);
                failures += rule.at(t) instanceof CoastResult.Failure ? 1 : 0;
            }
            assertTrue(Arrays.equals(bits(kept.state()), bits(orbit.anchor().state())) && kept.t() == orbit.anchor().t(),
                "a query must not move the anchor");
        }
        assertTrue(failures > 100, "suite defect: failing coasts " + failures);
    }

    @Test
    void theModCannotAdvanceAnAnchor() {
        for (var m : CoastingOrbit.class.getDeclaredMethods()) {
            assertTrue(!m.getName().toLowerCase(java.util.Locale.ROOT).matches("advance.*|.*reanchor.*|.*hop.*"), m.toString());
        }
    }
}
