package proto;

import java.util.*;
import java.util.stream.*;

/**
 * Low orbit, target at every phase: the dearest phase's cheapest rendezvous within a flight time, the
 * turns it uses, and the time of a search with no cap on turns.
 */
final class Turns {
    public static void main(String[] args) {
        double a = 6.771e6, p = 2 * Math.PI * Math.sqrt(a * a * a / Windows.E) * 1e6;
        double[] flights = {1.2, 2.2, 4.2, 8.2, 16.6, 34};
        for (double ecc : new double[] {0, 0.02}) for (double f : flights) {
            double[][] r = IntStream.range(0, 8).parallel().mapToObj(i -> {
                Search s = new Search(Windows.E, 6.4710088e6, Windows.orbit(Windows.E, a, 0, 51.6, 0, 0, 0),
                        Windows.orbit(Windows.E, a + (ecc > 0 ? 3e5 : 0), ecc, 51.6, 0, 40, 45 * i - 180 + 0.01), 0, (long) (2 * p), (long) (f * p), Integer.MAX_VALUE);
                long t0 = System.nanoTime();
                Search.Found b = s.slices(1, 36, true)[0];
                return new double[] {b.cost(), b.revolutions(), (System.nanoTime() - t0) / 1e6};
            }).toArray(double[][]::new);
            double[] w = Arrays.stream(r).max(Comparator.comparingDouble(x -> x[0])).orElseThrow();
            System.out.printf("%s, flights up to %4.1f periods: dearest phase %7.1f m/s (%2.0f turns), median %7.1f; at most %.0f ms%n", ecc == 0 ? "same orbit" : "other orbit", f, w[0], w[1],
                    Arrays.stream(r).mapToDouble(x -> x[0]).sorted().skip(4).findFirst().orElse(0), Arrays.stream(r).mapToDouble(x -> x[2]).max().orElse(0));
        }
    }
}
