package spacemod.region;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.LongFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import spacemod.bodies.Body;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.coast.Placement;
import spacemod.frames.AstroState;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.region.RegionRule.Side;

class RegionRuleTest {
    private static final Body EARTH = Bodies.CATALOG.body(BodyCatalog.EARTH);
    private static final long T = 5_000_000_000L;
    private static final long SECOND = 1_000_000;
    private static final Vector3 X = new Vector3(1, 0, 0);

    @ParameterizedTest
    @CsvSource({"2, 96, 224", "3, 96, 224", "4, 96, 224", "5, 112, 240", "10, 192, 320", "16, 288, 416",
        "32, 544, 672"})
    void distancesFollowTheViewDistance(int view, double merge, double split) {
        assertEquals(merge, RegionRule.mergeDistance(view));
        assertEquals(split, RegionRule.splitDistance(view));
    }

    @Test
    void theGapIsLessBothRadii() {
        Member craft = craft(1, orbit(0));
        assertEquals(500 - 2 * Math.sqrt(243) / 2, craft.gap(craft(2, beside(orbit(0), 500, 0)), T), 1e-6);
        assertEquals(500 - Math.sqrt(243) / 2 - 1,
                craft.gap(Member.player(id(3), coast(beside(orbit(0), 500, 0))), T), 1e-6);
    }

    @Test
    void theGapToAStructureIsToItsBoxInMinecraftsAxes() {
        // 100 m long in x, from 20 below to 30 above the anchor; native y is astronomical z.
        Member station = Member.structure(id(9), coast(orbit(0)), new Vector3(-10, -20, -5), new Vector3(90, 30, 5));
        AstroState above = shifted(orbit(0), new Vector3(40, 0, 130), Vector3.ZERO);
        Member player = Member.player(id(1), coast(above));
        assertEquals(100 - 1, station.gap(player, T), 1e-6);
        assertEquals(100 - 1, player.gap(station, T), 1e-6);
        // Astronomical +y is native -z.
        Member side = Member.player(id(2), coast(shifted(orbit(0), new Vector3(0, 25, 0), Vector3.ZERO)));
        assertEquals(20 - 1, station.gap(side, T), 1e-6);
        assertEquals(-1, station.gap(Member.player(id(3), coast(orbit(0))), T), 1e-6);
        // Box to box, for a left group.
        Member things = Member.left(id(4), coast(shifted(orbit(0), new Vector3(200, 0, 0), Vector3.ZERO)),
                new Vector3(-30, 0, 0), new Vector3(0, 0, 0));
        assertEquals(80, station.gap(things, T), 1e-6);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 5, 10, 32})
    void slowOnesMergeAtTheMergeDistanceAndFastOnesPass(int view) {
        double merge = RegionRule.mergeDistance(view);
        double radii = 2 * Member.CRAFT_RADIUS;
        Member own = craft(1, orbit(0));
        assertTrue(RegionRule.staysWithin(own, craft(2, beside(orbit(0), merge + radii - 1, -0.5)), merge, T));
        assertFalse(RegionRule.staysWithin(own, craft(2, beside(orbit(0), merge + radii + 1, -0.5)), merge, T));
        // Receding: out again within the 20 s.
        assertFalse(RegionRule.staysWithin(own, craft(2, beside(orbit(0), merge + radii - 1, 0.5)), merge, T));
        // Head on, through and out on the other side: twice the range in 20 s is the limit.
        double limit = 2 * (merge + radii - 1) / 20;
        assertTrue(RegionRule.staysWithin(own,
                craft(2, beside(orbit(0), merge + radii - 1, -0.95 * limit)), merge, T));
        assertFalse(RegionRule.staysWithin(own,
                craft(2, beside(orbit(0), merge + radii - 1, -1.1 * limit)), merge, T));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, 23.4, 52, 90})
    void aPairAtConstantDistanceNeverChanges(double inclination) {
        AstroState first = orbit(inclination);
        CoastingOrbit orbit = new CoastingOrbit(first, Bodies.CATALOG);
        double merge = RegionRule.mergeDistance(10);
        double split = RegionRule.splitDistance(10);
        long period = Math.round(2e6 * Math.PI * first.state().position().norm() / first.state().velocity().norm());
        for (double metres : new double[] {180, 205, 209, 230, 300, 333, 338, 400}) {
            long later = Math.round(metres / first.state().velocity().norm() * 1e6);
            AstroState ahead = new AstroState(first.body(), T, at(orbit, T + later).state());
            Member a = craft(1, first);
            Member b = craft(2, ahead);
            boolean merges = RegionRule.staysWithin(a, b, merge, T);
            boolean linked = a.gap(b, T) <= split;
            assertEquals(metres < 192 + 2 * Member.CRAFT_RADIUS, merges);
            assertEquals(metres < 320 + 2 * Member.CRAFT_RADIUS, linked);
            for (long t = T; t <= T + 2 * period; t += 20 * SECOND) {
                assertEquals(merges, RegionRule.staysWithin(a, b, merge, t), metres + " m at " + t);
                assertEquals(linked, a.gap(b, t) <= split, metres + " m at " + t);
            }
        }
    }

    @Test
    void aboutDifferentBodiesTheyAreComparedInOne() {
        // One place near the Moon, once about the Moon and once about the Earth.
        Body moon = Bodies.CATALOG.body(BodyCatalog.MOON);
        AstroState aboutMoon = new AstroState(moon.id(), T, Placement.circular(moon, 30_000_000, 0));
        AstroState aboutEarth = Member.in(EARTH.id(), shifted(aboutMoon, new Vector3(100, 0, 0), Vector3.ZERO));
        Member a = craft(1, aboutMoon);
        Member b = craft(2, aboutEarth);
        assertEquals(100 - 2 * Member.CRAFT_RADIUS, a.gap(b, T), 1e-6);
        assertEquals(a.gap(b, T), b.gap(a, T), 1e-6);
        assertTrue(RegionRule.staysWithin(a, b, RegionRule.mergeDistance(10), T));
        assertEquals(1, RegionRule.linkedGroups(List.of(a, b), 320, T).size());
    }

    /** CORE-14: the clock runs to 2^62, and the 20 s are looked for beyond it. */
    @Test
    void theRuleWorksAtTheClockLimit() {
        long limit = 1L << 62;
        AstroState first = new AstroState(EARTH.id(), limit, Placement.circular(EARTH, 400_000, 52));
        Member a = craft(1, first);
        Member still = craft(2, beside(first, 100, 0));
        Member leaving = craft(3, beside(first, 150, 10));
        assertEquals(100 - 2 * Member.CRAFT_RADIUS, a.gap(still, limit), 1e-3);
        assertTrue(RegionRule.staysWithin(a, still, RegionRule.mergeDistance(10), limit));
        assertFalse(RegionRule.staysWithin(a, leaving, RegionRule.mergeDistance(10), limit));
    }

    @Test
    void whatHasNoStateIsNearNothing() {
        Member lost = Member.craft(id(1), t -> null, 1);
        Member craft = craft(2, orbit(0));
        assertTrue(Double.isNaN(lost.gap(craft, T)));
        assertFalse(RegionRule.staysWithin(lost, craft, 192, T));
        assertEquals(List.of(List.of(craft)), RegionRule.linkedGroups(List.of(lost, craft), 320, T));
    }

    @Test
    void groupsAreLinkedThroughTheirMembersButNotThroughLeftThings() {
        List<Member> members = new ArrayList<>();
        // Four in a chain, a gap, a left group in the gap, and two more.
        for (int i : new int[] {0, 1, 2, 3, 6, 7}) {
            members.add(craft(i + 1, beside(orbit(0), 330 * i, 0)));
        }
        for (int i : new int[] {4, 5}) {
            members.add(Member.left(id(i + 1), coast(beside(orbit(0), 330 * i, 0)), Vector3.ZERO, Vector3.ZERO));
        }
        for (int turn = 0; turn < members.size(); turn++) {
            Collections.rotate(members, 1);
            List<List<Member>> groups = RegionRule.linkedGroups(members, 320, T);
            assertEquals(List.of(2, 4), groups.stream().map(List::size).sorted().toList());
        }
    }

    @Test
    void whoStays() {
        UUID low = id(1);
        UUID high = id(2);
        Side plain = new Side(false, 1, 1, 5, high);
        assertStays(new Side(true, 0, 0, 9, high), new Side(false, 7, 7, 1, low));
        assertStays(new Side(false, 2, 0, 9, high), new Side(false, 1, 7, 1, low));
        assertStays(new Side(false, 1, 2, 9, high), new Side(false, 1, 1, 1, low));
        assertStays(new Side(false, 1, 1, 4, high), new Side(false, 1, 1, 5, low));
        assertStays(new Side(false, 1, 1, 5, low), plain);
        // As text, not as Java compares UUIDs (by signed halves).
        assertStays(new Side(false, 1, 1, 5, new UUID(1, 0)), new Side(false, 1, 1, 5, new UUID(-1, 0)));
    }

    @Test
    void aSideCountsAndNamesItsMembers() {
        Member station = Member.structure(id(1), coast(orbit(0)), Vector3.ZERO, Vector3.ZERO);
        Member craft = Member.craft(id(5), coast(orbit(0)), 2);
        Member player = Member.player(id(3), coast(orbit(0)));
        List<Member> group = List.of(station, craft, player);
        assertEquals(id(3), RegionRule.least(group), "a structure's ID does not count");
        assertEquals(new Side(true, 3, 1, 7, id(3)), RegionRule.side(group, 7, id(3)));
    }

    @Test
    void theOtherStructureMustBeNearerBySixteenMetres() {
        assertFalse(RegionRule.changesStructure(100, 84.1, 320));
        assertTrue(RegionRule.changesStructure(100, 84, 320));
        assertFalse(RegionRule.changesStructure(400, 321, 320));
    }

    private static void assertStays(Side stays, Side goes) {
        assertTrue(RegionRule.STAYS.compare(stays, goes) < 0);
        assertTrue(RegionRule.STAYS.compare(goes, stays) > 0);
    }

    private static UUID id(int n) {
        return new UUID(0, n);
    }

    private static Member craft(int id, AstroState state) {
        return Member.craft(id(id), coast(state), 0);
    }

    private static LongFunction<AstroState> coast(AstroState state) {
        CoastingOrbit orbit = new CoastingOrbit(state, Bodies.CATALOG);
        return t -> at(orbit, t);
    }

    private static AstroState at(CoastingOrbit orbit, long t) {
        return ((CoastingOrbit.At) orbit.stateAt(t)).state();
    }

    private static AstroState orbit(double inclination) {
        return new AstroState(EARTH.id(), T, Placement.circular(EARTH, 400_000, inclination));
    }

    /** {@code metres} away along the X axis, moving away at {@code speed}. */
    private static AstroState beside(AstroState state, double metres, double speed) {
        return shifted(state, X.scale(metres), X.scale(speed));
    }

    private static AstroState shifted(AstroState state, Vector3 position, Vector3 velocity) {
        return new AstroState(state.body(), state.t(), new StateVector(
                state.state().position().plus(position), state.state().velocity().plus(velocity)));
    }
}
