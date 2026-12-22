package spacemod.trajectory;
import java.util.Optional;
public interface Trajectory { long start(); Segment segment(long t); TrajectoryResult at(long t); Optional<Bound> bound(long from, long to); }
