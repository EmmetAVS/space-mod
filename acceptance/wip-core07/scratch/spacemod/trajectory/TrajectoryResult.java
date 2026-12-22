package spacemod.trajectory;
import java.util.OptionalDouble;
import spacemod.frames.AstroState;
public sealed interface TrajectoryResult {
    record Success(AstroState state, OptionalDouble propellant, boolean accuracyGuaranteed) implements TrajectoryResult {}
    record Failure(String reason) implements TrajectoryResult {}
}
