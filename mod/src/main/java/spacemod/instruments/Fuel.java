package spacemod.instruments;

/** Remaining propellant in kilograms; a nonpositive capacity means no capacity is supplied. */
public record Fuel(double kilograms, double capacityKilograms, boolean infinite) {
    public Fuel(double kilograms, double capacityKilograms) {
        this(kilograms, capacityKilograms, false);
    }
}
