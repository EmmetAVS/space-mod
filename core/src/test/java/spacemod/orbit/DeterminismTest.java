package spacemod.orbit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Identical inputs give bit-identical outputs: twice sequentially, on a parallel stream, and
 * against a committed SHA-256 fingerprint of every output bit over the envelope fixture.
 *
 * <p>Any change to {@link #FINGERPRINT} must be a deliberate numerical change recorded in the
 * ExecPlan's Decision Log.
 */
class DeterminismTest {

    static final String FINGERPRINT =
            "e10ba59ac0ebfbebb27f3cc519de4952fbf84c34be7bfcb0b3c08d16bd7610b8";

    private static long[] bits(List<ReferenceFixtures.Case> cases, boolean parallel) {
        KeplerPropagator p = new KeplerPropagator();
        long[] out = new long[cases.size() * 7];
        java.util.stream.IntStream idx = java.util.stream.IntStream.range(0, cases.size());
        (parallel ? idx.parallel() : idx).forEach(i -> {
            ReferenceFixtures.Case c = cases.get(i);
            PropagationResult r = p.propagate(c.initial(), c.mu(), c.dt());
            if (r instanceof PropagationResult.Success ok) {
                Vector3 a = ok.state().position();
                Vector3 b = ok.state().velocity();
                double[] v = {a.x(), a.y(), a.z(), b.x(), b.y(), b.z(),
                    ok.diagnostics().keplerResidualSeconds()};
                for (int k = 0; k < 7; k++) {
                    out[i * 7 + k] = Double.doubleToRawLongBits(v[k]);
                }
            } else {
                out[i * 7] = -1 - ((PropagationResult.Failure) r).reason().ordinal();
            }
        });
        return out;
    }

    @Test
    void repeatedAndParallelRunsAreBitIdentical() throws NoSuchAlgorithmException {
        List<ReferenceFixtures.Case> cases = ReferenceFixtures.load("envelope.csv");
        long[] first = bits(cases, false);
        assertArrayEquals(first, bits(cases, false));
        assertArrayEquals(first, bits(cases, true));
        ByteBuffer buf = ByteBuffer.allocate(first.length * 8);
        for (long l : first) {
            buf.putLong(l);
        }
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(buf.array()));
        System.out.println("envelope fingerprint " + sha);
        assertEquals(FINGERPRINT, sha);
    }
}
