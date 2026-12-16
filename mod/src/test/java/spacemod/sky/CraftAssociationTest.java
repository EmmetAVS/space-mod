package spacemod.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import spacemod.sky.CraftAssociation.Seen;

class CraftAssociationTest {
    private static final UUID A = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID B = UUID.fromString("f2222222-2222-4222-8222-222222222222");

    private final CraftAssociation association = new CraftAssociation();

    private UUID after(UUID seatedIn, Seen... loaded) {
        association.update(seatedIn, List.of(loaded));
        return association.source(List.of(loaded));
    }

    private static Seen orbiting(UUID id, double distance) {
        return new Seen(id, distance, true);
    }

    private static Seen still(UUID id, double distance) {
        return new Seen(id, distance, false);
    }

    @Test
    void sittingChoosesTheCraft() {
        assertEquals(B, after(B, orbiting(A, 1), orbiting(B, 2)));
    }

    @Test
    void gettingUpKeepsTheCraftEvenNextToANearerOne() {
        after(A, orbiting(A, 2), orbiting(B, 60));
        assertEquals(A, after(null, orbiting(A, 100), orbiting(B, 1)));
    }

    @Test
    void sittingInAnotherSwitches() {
        after(A, orbiting(A, 2), orbiting(B, 60));
        assertEquals(B, after(B, orbiting(A, 60), orbiting(B, 2)));
        assertEquals(B, after(null, orbiting(A, 2), orbiting(B, 60)));
    }

    @Test
    void aCraftThatIsNotOrbitingGivesTheDefaultSkyBesideOneThatIs() {
        assertNull(after(A, still(A, 2), orbiting(B, 5)));
        assertNull(after(null, still(A, 4), orbiting(B, 3)));
        assertEquals(A, association.associated());
    }

    @Test
    void clearingTheOrbitDoesNotSwitchCraft() {
        after(A, orbiting(A, 2), orbiting(B, 5));
        assertNull(after(null, still(A, 2), orbiting(B, 5)));
        assertEquals(A, association.associated());
        assertEquals(A, after(null, orbiting(A, 2), orbiting(B, 5)));
    }

    @Test
    void endsBeyondTheRange() {
        after(A, orbiting(A, 2));
        assertEquals(A, after(null, orbiting(A, 128)));
        assertNull(after(null, orbiting(A, 128.01)));
        assertNull(association.associated());
    }

    @Test
    void doesNotEndByDistanceWhileSeated() {
        assertEquals(A, after(A, orbiting(A, 500)));
    }

    @Test
    void endsWhenTheCraftIsRemovedOrUnloaded() {
        after(A, orbiting(A, 2));
        assertNull(after(null));
        assertNull(association.associated());
    }

    @Test
    void anotherCraftIsPickedUpOnceTheAssociationHasEnded() {
        after(A, orbiting(A, 2));
        assertEquals(B, after(null, orbiting(A, 300), orbiting(B, 30)));
    }

    @Test
    void endsOnLeavingTheDimensionOrTheWorld() {
        after(A, orbiting(A, 2));
        association.reset();
        assertNull(association.associated());
    }

    @Test
    void acquiresTheNearestOrbitingCraftInRange() {
        assertNull(after(null, still(A, 3), orbiting(B, 129)));
        assertNull(association.associated());
        assertEquals(B, after(null, still(A, 3), orbiting(B, 128)));
    }

    @Test
    void acquiresNearestWhenThereAreSeveral() {
        assertEquals(B, after(null, orbiting(A, 40), orbiting(B, 39)));
    }

    @Test
    void equalDistancesGoToTheLowestId() {
        assertEquals(A, after(null, orbiting(B, 40), orbiting(A, 40)));
        association.reset();
        assertEquals(A, after(null, orbiting(A, 40), orbiting(B, 40)));
    }
}
