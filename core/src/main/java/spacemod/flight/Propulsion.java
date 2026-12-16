package spacemod.flight;

/**
 * One effective engine and the mass it pushes besides its propellant.
 *
 * @param dryMass mass without propellant, kg
 * @param maxThrust thrust at full throttle, N
 * @param exhaustVelocity effective exhaust velocity, m/s; the mass flow at throttle {@code k} is
 *     {@code k * maxThrust / exhaustVelocity}
 */
public record Propulsion(double dryMass, double maxThrust, double exhaustVelocity) {
    public Propulsion {
        requirePositive(dryMass, "dryMass");
        requirePositive(maxThrust, "maxThrust");
        requirePositive(exhaustVelocity, "exhaustVelocity");
    }

    private static void requirePositive(double value, String name) {
        if (!(value > 0.0 && value < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException(name + " must be finite and > 0: " + value);
        }
    }
}
