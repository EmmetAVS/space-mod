package task001;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import spacemod.orbit.FailureReason;

/**
 * V2 held-out cases (docs/verification/README.md section 5), run only at final evaluation:
 * ./gradlew :acceptance:test -Pacceptance.heldout=DIR, DIR being a verified held-out
 * snapshot. Without the property the tests are skipped (reported as not run, which is
 * never a pass). Same checks as ReferenceFixtureTest and NearRadialTest.
 */
class HeldOutTest {

    static final List<Fixture> CASES = Fixture.heldOut();
    static final Map<String, ReferenceFixtureTest.Row> ROWS = new ConcurrentHashMap<>();

    @Test
    void heldOutSetProvided() {
        assumeTrue(CASES != null, "no held-out set given (-Pacceptance.heldout=DIR); held-out cases not run");
    }

    @TestFactory
    Stream<DynamicTest> heldOutCases() {
        assumeTrue(CASES != null, "no held-out set given");
        return CASES.stream().map(f -> DynamicTest.dynamicTest(f.id(), () -> {
            if (f.expectSuccess()) {
                ReferenceFixtureTest.check(f);
                ROWS.put(f.id(), ReferenceFixtureTest.ROWS.get(f.id()));
            } else {
                Checks.failure(Engines.standard().propagate(f.initial(), f.mu(), f.dt()), FailureReason.UNSUPPORTED_MIN_DISTANCE, f.id());
            }
        }));
    }

    @AfterAll
    static void report() {
        if (CASES != null) {
            ReferenceFixtureTest.write(ROWS, "heldout-margins.txt");
        }
    }
}
