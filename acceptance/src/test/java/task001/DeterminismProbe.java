package task001;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.SplittableRandom;
import spacemod.orbit.PropagationResult;

/** Fingerprint of every output field over a fixed workload; also runnable in a fresh JVM. */
public final class DeterminismProbe {
    private DeterminismProbe() {}

    record Input(spacemod.orbit.StateVector s, double mu, double dt) {}

    static List<Input> workload() {
        List<Input> in = new java.util.ArrayList<>();
        for (Fixture f : Fixture.all()) {
            in.add(new Input(f.initial(), f.mu(), f.dt()));
        }
        SplittableRandom rnd = new SplittableRandom(99);
        for (int i = 0; i < 1000; i++) {
            Orbits.Sample o = Orbits.random(rnd);
            in.add(new Input(o.state(), o.mu(), o.dt()));
        }
        return in;
    }

    /**
     * Every field of the result, recursively through records (Success, Failure, Diagnostics,
     * Invariants, SolverSettings, StateVector, Vector3), doubles as raw bits: the contract
     * requires bit-identical results "excluding nothing".
     */
    static byte[] bits(PropagationResult r) {
        StringBuilder b = new StringBuilder();
        write(b, r);
        return b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void write(StringBuilder b, Object o) {
        if (o == null) {
            b.append("null");
        } else if (o instanceof Double d) {
            b.append(Long.toHexString(Double.doubleToRawLongBits(d)));
        } else if (o instanceof Record rec) {
            b.append(rec.getClass().getSimpleName()).append('(');
            for (java.lang.reflect.RecordComponent c : rec.getClass().getRecordComponents()) {
                b.append(c.getName()).append('=');
                try {
                    write(b, c.getAccessor().invoke(rec));
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
                b.append(';');
            }
            b.append(')');
        } else {
            b.append(o.getClass().getSimpleName()).append(':').append(o);
        }
    }

    static String fingerprint(List<PropagationResult> results) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (PropagationResult r : results) {
                md.update(bits(r));
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<PropagationResult> runAll(Engine e, List<Input> in) {
        return in.stream().map(i -> e.propagate(i.s(), i.mu(), i.dt())).toList();
    }

    public static void main(String[] args) {
        System.out.println(fingerprint(runAll(Engines.standard(), workload())));
    }
}
