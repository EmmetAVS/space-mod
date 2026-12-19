package region02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import region02.math.Decisions;
import region02.math.Lvlh;
import region02.math.RegionMath;
import region02.math.Scenarios;
import region02.math.Slots;
import region02.math.Thresholds;
import spacemod.coast.Bodies;
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;
import spacemod.orbit.Vector3;

class DecisionsTest {
    private static final Thresholds LIMITS = Thresholds.DEFAULT;

    /** A still member at a native-like offset: east (x), up (y), south (z) metres. */
    private static Decisions.Member member(int n, double x, double y, double z, int seated) {
        AstroState state = Lvlh.state(Scenarios.reference(0), new Vector3(x, -z, y), Vector3.ZERO);
        return new Decisions.Member(new UUID(0, n), state, new CoastingOrbit(state, Bodies.CATALOG), seated);
    }

    private static Decisions.RegionView region(int n, long created, Decisions.Member... members) {
        return new Decisions.RegionView(new UUID(9, n), created, List.of(members));
    }

    @Test
    void mergeNeedsBothLimitsAndSplitEither() {
        assertEquals(1, Decisions.merges(List.of(region(1, 0, member(1, 0, 0, 0, 0)),
                region(2, 0, member(2, 191, 127, 0, 0))), LIMITS, 0).size());
        assertEquals(0, Decisions.merges(List.of(region(1, 0, member(1, 0, 0, 0, 0)),
                region(2, 0, member(2, 193, 0, 0, 0))), LIMITS, 0).size());
        assertEquals(0, Decisions.merges(List.of(region(1, 0, member(1, 0, 0, 0, 0)),
                region(2, 0, member(2, 0, 129, 0, 0))), LIMITS, 0).size());
        for (Decisions.Member far : List.of(member(2, 0, 0, 321, 0), member(2, 0, 225, 0, 0))) {
            assertEquals(1, Decisions.splits(List.of(region(1, 0, member(1, 0, 0, 0, 0), far)), LIMITS).size());
        }
        assertEquals(0, Decisions.splits(List.of(region(1, 0, member(1, 0, 0, 0, 0),
                member(2, 319, 0, 0, 0))), LIMITS).size());
    }

    @Test
    void theGapBetweenTheThresholdsChangesNothing() {
        for (double apart = 195; apart <= 315; apart += 10) {
            Decisions.Member a = member(1, 0, 0, 0, 0);
            Decisions.Member b = member(2, apart, 0, 0, 0);
            assertTrue(Decisions.merges(List.of(region(1, 0, a), region(2, 0, b)), LIMITS, 0).isEmpty());
            assertTrue(Decisions.splits(List.of(region(1, 0, a, b)), LIMITS).isEmpty());
        }
    }

    @Test
    void membersLinkedThroughOthersStayTogether() {
        assertTrue(Decisions.splits(List.of(region(1, 0, member(1, -200, 0, 0, 0), member(2, 0, 0, 0, 0),
                member(3, 200, 0, 0, 0))), LIMITS).isEmpty());
    }

    @Test
    void survivorHasMostSeatedThenMostMembersThenIsOldestThenSmallestId() {
        Decisions.Member a = member(1, 0, 0, 0, 0);
        Decisions.Member b = member(2, 50, 0, 0, 0);
        Decisions.Member c = member(3, 60, 0, 0, 0);
        Decisions.Member seated = member(4, 70, 0, 0, 1);
        assertEquals(new UUID(9, 2), survivor(region(1, 0, a, b), region(2, 5, seated)));
        assertEquals(new UUID(9, 2), survivor(region(1, 0, a), region(2, 5, b, c)));
        assertEquals(new UUID(9, 2), survivor(region(1, 7, a), region(2, 5, b)));
        assertEquals(new UUID(9, 1), survivor(region(1, 5, a), region(2, 5, b)));
    }

    private static UUID survivor(Decisions.RegionView... regions) {
        return Decisions.merges(List.of(regions), LIMITS, 0).get(0).survivor();
    }

    @Test
    void theGroupWithMostSeatedKeepsASplitRegion() {
        Decisions.Split split = Decisions.splits(List.of(region(1, 0, member(1, 0, 0, 0, 0),
                member(2, 10, 0, 0, 0), member(3, 500, 0, 0, 1))), LIMITS).get(0);
        assertEquals(List.of(new UUID(0, 1), new UUID(0, 2)), split.members());
    }

    @Test
    void theOrderOfTheInputDoesNotMatter() {
        List<Decisions.RegionView> regions = new ArrayList<>(List.of(region(1, 0, member(1, 0, 0, 0, 0)),
                region(2, 0, member(2, 50, 0, 0, 0)), region(3, 0, member(3, 1000, 0, 0, 0)),
                region(4, 0, member(4, 1050, 0, 0, 0))));
        List<Decisions.Merge> first = Decisions.merges(regions, LIMITS, 0);
        assertEquals(2, first.size());
        for (int i = 0; i < 10; i++) {
            Collections.shuffle(regions);
            assertEquals(first, Decisions.merges(regions, LIMITS, 0));
        }
    }

    @Test
    void splitThresholdsMustBeTheLarger() {
        assertThrows(IllegalArgumentException.class, () -> new Thresholds(200, 100, 200, 224, false, 20));
        assertThrows(IllegalArgumentException.class, () -> new Thresholds(192, 128, 320, 100, false, 20));
    }

    @Test
    void anInPlaceOriginLeavesPositionsWhereTheyAre() {
        AstroState origin = Scenarios.reference(0);
        AstroState object = Lvlh.state(origin, new Vector3(3, 400, -20), new Vector3(0, 2, 0));
        Vector3 anchor = new Vector3(100_000.5, 128, 0.5);
        Vector3 before = RegionMath.nativePosition(anchor, origin, object);
        Vector3 moved = new Vector3(before.x(), 128, before.z());
        AstroState next = RegionMath.inPlace(origin, anchor, moved, object);
        assertTrue(RegionMath.nativePosition(moved, next, object).minus(before).norm() < 1e-6);
        assertNotEquals(origin.state().velocity(), next.state().velocity());
        assertTrue(RegionMath.mismatch(anchor, origin, moved, next).norm() < 1e-6);
    }

    @Test
    void theMismatchMovesAnObjectFromOneRegionToTheOther() {
        AstroState p = Scenarios.reference(0);
        AstroState q = Lvlh.state(p, new Vector3(10, -250, 4), Vector3.ZERO);
        AstroState object = Lvlh.state(p, new Vector3(3, 100, -20), Vector3.ZERO);
        Vector3 a = new Vector3(100_000.5, 128, 0.5);
        Vector3 b = new Vector3(100_300.5, 128, 40.5);
        Vector3 expected = RegionMath.nativePosition(b, q, object);
        Vector3 got = RegionMath.nativePosition(a, p, object).plus(RegionMath.mismatch(a, p, b, q));
        assertTrue(got.minus(expected).norm() < 1e-6);
    }

    @Test
    void slotsAreFarApartAndReusedWhenFree() {
        List<Vector3> taken = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Vector3 slot = Slots.free(taken);
            for (Vector3 other : taken) {
                assertTrue(Math.hypot(slot.x() - other.x(), slot.z() - other.z()) >= Slots.SPACING - 1);
            }
            assertTrue(Math.hypot(slot.x(), slot.z()) >= Slots.SPACING - 1);
            taken.add(slot);
        }
        Vector3 freed = taken.remove(3);
        assertEquals(freed, Slots.free(taken));
    }
}
