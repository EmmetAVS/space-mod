package proto;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongFunction;
import spacemod.orbit.*;

/** The search against a finer grid on random pairs of orbits: how much dearer it can be. */
final class RandomWindows {
    public static void main(String[] args) throws Exception {
        // A number of random cases from a first case on (n@first), or a list of cases.
        boolean list = args[0].contains(",");
        String[] head = args[0].split("@");
        int[] ids = list ? Arrays.stream(args[0].split(",")).mapToInt(Integer::parseInt).toArray()
                : java.util.stream.IntStream.range(0, Integer.parseInt(head[0])).map(i -> i + (head.length > 1 ? Integer.parseInt(head[1]) : 0)).toArray();
        double perTurn = Double.parseDouble(args[3]);
        int threads = Integer.parseInt(args[4]);
        double emax = Double.parseDouble(args[1]), fine = Double.parseDouble(args[2]);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<List<double[]>>> all = new ArrayList<>();
        for (int id : ids) {
            all.add(pool.submit(() -> {
                Random q = new Random(77 + id);
                double floor = 6.4710088e6;
                double[] e = Boolean.getBoolean("elongated") ? new double[] {emax * (1 - 0.3 * q.nextDouble()), emax * q.nextDouble()}
                        : new double[] {emax * q.nextDouble() * q.nextDouble(), emax * q.nextDouble() * q.nextDouble()};
                double inc = q.nextInt(3) == 0 ? 0 : 20 * Math.pow(q.nextDouble(), 3);
                double base = 6.6e6 * Math.pow(6, q.nextDouble());
                double[] p = {base, q.nextInt(3) == 0 ? base * (1 + 0.02 * q.nextDouble()) : 6.6e6 * Math.pow(6, q.nextDouble())};
                double[] a = {p[0] / (1 - e[0]), p[1] / (1 - e[1])};
                double w = 360 * q.nextDouble();
                LongFunction<StateVector> chaser = Windows.orbit(Windows.E, a[0], e[0], 30, 40, w, 360 * q.nextDouble());
                LongFunction<StateVector> target = Windows.orbit(Windows.E, a[1], e[1], 30 + inc, 40, 360 * q.nextDouble(), 360 * q.nextDouble());
                double period = 2 * Math.PI * Math.sqrt(Math.pow(Math.max(a[0], a[1]), 3) / Windows.E) * 1e6;
                double small = 2 * Math.PI * Math.sqrt(Math.pow(Math.min(a[0], a[1]), 3) / Windows.E) * 1e6;
                int rev = q.nextInt(4);
                long range = (long) Math.min(3 * period, 12 * small), flight = (long) Math.min(1.5 * period + rev * small, 8 * small);
                Search s = new Search(Windows.E, floor, chaser, target, 0, range, flight, rev);
                long t0 = System.nanoTime();
                Search.Found[] f = s.slices(5, perTurn, true);
                NANOS.add(System.nanoTime() - t0);
                Search.Found[] g = s.slices(5, 24 * fine, false);
                List<double[]> r = new ArrayList<>();
                for (int i = 0; i < 5; i++) if (g[i] != null)
                    r.add(new double[] {f[i] == null ? 1e9 : f[i].cost(), g[i].cost(), id, i, inc, e[0], e[1], rev});
                return r;
            }));
        }
        List<double[]> rows = new ArrayList<>();
        for (Future<List<double[]>> f : all) rows.addAll(f.get());
        pool.shutdown();
        rows.sort(Comparator.comparingDouble(r -> -(r[0] - r[1]) / r[1]));
        System.out.printf("%.0f ms a search; ", NANOS.sum() / 1e6 / ids.length);
        System.out.printf("%d parts; dearer than the grid by over 0.1 %%: %d, 0.5 %%: %d, 1 %%: %d, 2 %%: %d%n", rows.size(),
                over(rows, 0.001), over(rows, 0.005), over(rows, 0.01), over(rows, 0.02));
        Map<Double, double[]> best = new TreeMap<>();
        for (double[] r : rows) best.merge(r[2], new double[] {r[0], r[1]}, (x, y) -> new double[] {Math.min(x[0], y[0]), Math.min(x[1], y[1])});
        System.out.printf("  best of a request: at most %.4f %% dearer than the grid's%n",
                best.values().stream().mapToDouble(b -> 100 * (b[0] / b[1] - 1)).max().orElse(0));
        for (double[] r : rows.subList(0, Math.min(8, rows.size())))
            System.out.printf("  %.2f against %.2f m/s, case %.0f part %.0f, planes %.2f deg, e %.2f %.2f, rev %.0f%n", r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[7]);
    }

    static final java.util.concurrent.atomic.LongAdder NANOS = new java.util.concurrent.atomic.LongAdder();

    static long over(List<double[]> rows, double x) {
        return rows.stream().filter(r -> r[0] > r[1] * (1 + x)).count();
    }
}
