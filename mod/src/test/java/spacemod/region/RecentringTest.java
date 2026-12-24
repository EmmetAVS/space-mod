package spacemod.region;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import spacemod.orbit.Vector3;

class RecentringTest {
    @Test
    void theDefaultsAreTheSpecs() {
        assertEquals(new Recentring(40, 64, 32), Recentring.DEFAULT);
    }

    @Test
    void dueBeyondEitherDistance() {
        Recentring rule = Recentring.DEFAULT;
        assertFalse(rule.due(new Vector3(64, 32, 0), 1000));
        assertTrue(rule.due(new Vector3(46, 0, 46), 1000));
        assertFalse(rule.due(new Vector3(45, 0, 45), 1000));
        assertTrue(rule.due(new Vector3(0, -32.01, 0), 1000));
        assertTrue(rule.due(new Vector3(-64.01, 0, 0), 1000));
    }

    @Test
    void neverSoonerThanTheInterval() {
        Vector3 far = new Vector3(500, 0, 0);
        assertFalse(Recentring.DEFAULT.due(far, 39));
        assertTrue(Recentring.DEFAULT.due(far, 40));
        assertTrue(Recentring.DEFAULT.withTicks(5).due(far, 5));
        assertFalse(Recentring.DEFAULT.withTicks(200).due(far, 199));
        assertThrows(IllegalArgumentException.class, () -> Recentring.DEFAULT.withTicks(0));
    }
}
