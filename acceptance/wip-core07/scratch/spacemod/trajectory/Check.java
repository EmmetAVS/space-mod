package spacemod.trajectory;
final class Check {
    static void at(long t, long start) { if (t < start) throw new IllegalArgumentException("before start"); }
}
