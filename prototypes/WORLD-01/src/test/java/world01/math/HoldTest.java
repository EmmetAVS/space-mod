package world01.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HoldTest {
    private static final long MS = 1_000_000L;
    private final Hold hold = new Hold();

    @Test
    void holdsFromTheFirstMessageUntilTheNewWorldIsReadyAndThenFades() {
        assertEquals(new Hold.Frame(false, 0), hold.frame(0, true));
        hold.soon();
        assertEquals(new Hold.Frame(true, 0), hold.frame(10 * MS, true));
        hold.begin(20 * MS);
        assertEquals(new Hold.Frame(false, 1), hold.frame(21 * MS, false));
        assertEquals(new Hold.Frame(false, 1), hold.frame(90 * MS, false));
        // The first frame that is right starts the fade, itself still covered.
        assertEquals(new Hold.Frame(false, 1), hold.frame(100 * MS, true));
        assertEquals(0.5f, hold.frame(200 * MS, true).opacity(), 1e-6);
        // A frame that is wrong again does not bring the picture back.
        assertEquals(0.25f, hold.frame(250 * MS, false).opacity(), 1e-6);
        assertEquals(new Hold.Frame(false, 0), hold.frame(300 * MS, true));
        assertEquals(new Hold.Frame(false, 0), hold.frame(310 * MS, false));
        assertFalse(hold.gaveUp());
    }

    @Test
    void givesUpAfterTwoSeconds() {
        hold.soon();
        hold.frame(0, true);
        hold.begin(0);
        assertEquals(1, hold.frame(1999 * MS, false).opacity());
        assertFalse(hold.gaveUp());
        assertEquals(1, hold.frame(2000 * MS, false).opacity());
        assertTrue(hold.gaveUp());
        assertEquals(0, hold.frame(2200 * MS, false).opacity());
    }

    @Test
    void showsNoPictureItDoesNotHave() {
        hold.begin(0);
        assertEquals(new Hold.Frame(false, 0), hold.frame(1, false));
        hold.soon();
        hold.begin(2);
        assertEquals(new Hold.Frame(false, 0), hold.frame(3, false));
        // Nor an old one, from an earlier crossing.
        hold.soon();
        hold.frame(4, true);
        hold.begin(5);
        hold.frame(6, true);
        hold.frame(6 + Hold.FADE, true);
        hold.soon();
        hold.begin(7 + Hold.FADE);
        assertFalse(hold.holding());
    }

    @Test
    void stopsKeepingWhenTheCrossingIsOff() {
        hold.soon();
        hold.off();
        assertEquals(new Hold.Frame(false, 0), hold.frame(1, true));
    }
}
