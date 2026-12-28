package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import spacemod.motion.CoastResult;

/** The suite's own constructions, checked without a server. */
class SelfCheckTest {

    @Test
    void theValidSampleIsValid() {
        Universe.check(FileTest.universe(3955, 222_333_444_000_000L));
    }

    @TestFactory
    Stream<DynamicTest> everyDamagedSampleIsInvalid() {
        return FileTest.invalid().entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey(), () -> {
            Nbt.Compound root = FileTest.universe(3955, 222_333_444_000_000L);
            e.getValue().accept(root);
            assertThrows(Throwable.class, () -> Universe.check(root));
        }));
    }

    private static boolean has(double[] path, long seconds) {
        return Space.coast(Space.EARTH, 1_000_000, path, 1_000_000 + seconds * 1_000_000)
                instanceof CoastResult.Success;
    }

    @Test
    void statesConvertBothWays() {
        long t = 50_000;
        double[] far = {1e8, 0, 0, 0, 1996, 0};
        double[] back = Space.convert(Space.convert(far, Space.EARTH, Space.SUN, t), Space.SUN, Space.EARTH, t);
        assertArrayEquals(Space.pos(far), Space.pos(back), 1e-3);
        assertArrayEquals(Space.vel(far), Space.vel(back), 1e-6);
    }

    @Test
    void theLongCoastsHaveAccurateStates() {
        for (double[] path : new double[][] {CoastTest.CRAFT, CoastTest.DECK, CoastTest.ADRIFT}) {
            for (long t : new long[] {400 * CoastTest.DAY, 365_250 * CoastTest.DAY, Universe.CLOCK_LIMIT}) {
                assertTrue(Space.coast(Space.EARTH, CoastTest.SAVED, path, t) instanceof CoastResult.Success s
                        && s.accuracyGuaranteed(), "at " + t);
            }
        }
    }

    @Test
    void theStatelessPathsHaveNoState() {
        assertTrue(!has(NoStateTest.RADIAL, 1) && !has(NoStateTest.RADIAL, 100), "radial, after its anchor time");
        assertTrue(has(NoStateTest.PLUNGE, 0) && has(NoStateTest.PLUNGE, 100), "the plunge starts with a state");
        assertTrue(!has(NoStateTest.PLUNGE, 1000), "no state after the 1000 s the case advances");
        for (int t = 0; t <= 2000; t += 50) {
            assertTrue(has(NoStateTest.THROUGH, t), "through a body: still a state at " + t);
        }
    }
}
