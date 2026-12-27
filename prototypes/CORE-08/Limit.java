package proto;

/** Time of one search at the limit of the range: arguments: eccentricity, periods of departures, periods of flight, parts, steps per orbit. */
final class Limit {
    public static void main(String[] args) {
        double a = 1.8e7, e = Double.parseDouble(args[0]);
        double p = 2 * Math.PI * Math.sqrt(a * a * a / Windows.E) * 1e6;
        Search s = new Search(Windows.E, 5e6, Windows.orbit(Windows.E, a, e, 20, 0, 0, 0), Windows.orbit(Windows.E, a * 1.2, e, 25, 10, 60, 100),
                0, (long) (Double.parseDouble(args[1]) * p), (long) (Double.parseDouble(args[2]) * p), Integer.MAX_VALUE);
        long t0 = System.nanoTime();
        s.slices(Integer.parseInt(args[3]), Double.parseDouble(args[4]), true);
        System.out.printf(args[1] + " by " + args[2] + " periods, " + args[3] + " parts, e %.2f: %.1f s, %,d solves%n", e, (System.nanoTime() - t0) / 1e9, s.solves);
    }
}
