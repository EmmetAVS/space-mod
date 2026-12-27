package proto;

/** Time of one search at the limit of the range: 32 periods of departures, flights of 12, 10 turns. */
final class Limit {
    public static void main(String[] args) {
        double a = 1.8e7, e = Double.parseDouble(args[0]);
        double p = 2 * Math.PI * Math.sqrt(a * a * a / Windows.E) * 1e6;
        Search s = new Search(Windows.E, 5e6, Windows.orbit(Windows.E, a, e, 20, 0, 0, 0), Windows.orbit(Windows.E, a * 1.2, e, 25, 10, 60, 100),
                0, (long) (32 * p), (long) (12 * p), 10);
        long t0 = System.nanoTime();
        s.slices(100, 36, true);
        System.out.printf("e %.1f: %.1f s, %,d solves%n", e, (System.nanoTime() - t0) / 1e9, s.solves);
    }
}
