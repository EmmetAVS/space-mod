package p01;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/** Checks the suite's own constructions; none of these starts a server or reads the candidate. */
class SelfCheckTest {

    @Test
    void theWorldsTheSuiteWritesAreValid() throws Exception {
        Universe.check(DamageTest.universe(5_000_000, true));
        Universe.check(DamageTest.universe(5_000_000, false));
        for (DamageTest.Limit limit : DamageTest.limits()) {
            Universe.check(DamageTest.atLimit(limit));
        }
        // The furthest coast a case asks for has a state.
        Coast.stateAt(Coast.state("spacemod:earth", 0, Coast.circular(Coast.mu("spacemod:earth"), 6_771_000)),
                Universe.MAX_CLOCK);
        byte[] bytes = Nbt.bytes(DamageTest.universe(5_000_000, true));
        assertArrayEquals(bytes, Nbt.bytes(Nbt.parse(bytes)), "NBT round trip");
    }

    /** Each damaged file is one that the suite's own reading of R9 rejects. */
    @TestFactory
    Stream<DynamicTest> everyDamagedFileIsInvalid() {
        return DamageTest.invalid().entrySet().stream().map(e -> DynamicTest.dynamicTest(e.getKey(),
                () -> assertThrows(Throwable.class, () -> Universe.check(Nbt.parse(e.getValue())))));
    }
}
