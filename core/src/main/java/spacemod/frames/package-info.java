/**
 * Position, velocity and attitude conversions between the frames defined in
 * {@code docs/decisions/CORE-02-coordinate-time-identity.md} (roadmap node CORE-03).
 *
 * <p>Arguments must be finite ({@link IllegalArgumentException} otherwise) and no operation
 * returns a NaN or infinite number ({@link ArithmeticException} instead).
 */
package spacemod.frames;
