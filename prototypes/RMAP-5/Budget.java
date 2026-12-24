/** Propellant needed for the whole lunar mission with one vehicle, with and without dropping stages. */
public final class Budget {
    public static void main(String[] a) {
        double[] leg = {9300, 3130, 850, 1900, 1900, 850}; String[] n = {"launch", "to the Moon", "lunar orbit", "landing", "ascent", "return"};
        double sum = 0; for (double d : leg) sum += d; System.out.printf("total %.0f m/s (landing on Earth braked by air, plus a final burn)%n", sum);
        System.out.println("placeholder craft: " + Math.round(3000 * Math.log(1200 / 1000.)) + " m/s");
        for (double ve : new double[] {3000, 4400, 9000, 15000})
            for (double e : new double[] {.05, .10}) {
                double single = Math.exp(sum / ve), max = 1 / e;
                // stages: k equal shares of the total
                StringBuilder s = new StringBuilder();
                for (int k = 1; k <= 5; k++) { double r = Math.exp(sum / k / ve), p = (1 / r - e) / (1 - e); s.append(p <= 0 ? "   -   " : String.format(" %6.0f", 10 / Math.pow(p, k))); }
                System.out.printf("exhaust %5.0f m/s, tanks and engines %2.0f%% of a stage: mass ratio %.0f (one stage can reach %.0f); start mass in t for 10 t returned, 1..5 stages:%s%n", ve, e * 100, single, max, s);
            }
    }
}
