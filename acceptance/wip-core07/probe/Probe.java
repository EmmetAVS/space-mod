package core07;
import java.util.*;
import spacemod.trajectory.*;
public class Probe {
    static void go(String name, Trajectory t, long from, long to) {
        double worst = 0, abs = 0; long where = 0; Random r = new Random(1);
        for (int i = 0; i < 6000; i++) {
            long c = i < 4000 ? from + 1 + (long) ((to - from - 6) * (i / 4000.0)) : from + 1 + (long) (r.nextDouble() * (to - from - 6));
            var a = t.at(c - 1); var b = t.at(c);
            if (!(b instanceof TrajectoryResult.Success)) break;
            for (int k = 0; k < 4; k++) {
                var x = t.at(c + k - 1); var y = t.at(c + k); var z = t.at(c + k + 1);
                if (!(z instanceof TrajectoryResult.Success)) break;
                var p = ((TrajectoryResult.Success) y).state().state().position();
                double j = ((TrajectoryResult.Success) z).state().state().position().minus(p)
                    .minus(p.minus(((TrajectoryResult.Success) x).state().state().position())).norm();
                double ratio = j / (0x1p-41 * p.norm());
                if (ratio > worst) { worst = ratio; where = c; abs = j; }
            }
        }
        System.out.printf("%s [%d,%d] ratio=%.3f J=%.3g at %d%n", name, from, to, worst, abs, where);
    }
    public static void main(String[] args) {
        for (var f : (Iterable<PoweredCrossingTest.Flight>) PoweredCrossingTest.flights()::iterator) go(f.name(), f.trajectory(), 0, f.to());
        var w = ScheduleTest.world();
        for (var o : w.objects.values()) go("sched " + o.name(), o.t(), ScheduleTest.NOW, Math.min(ScheduleTest.END, o.committed()));
        for (var p : (Iterable<SplitShiftTest.Pair>) SplitShiftTest.pairs()::iterator) {
            for (var s : List.of(p.a(), p.b())) if (s.trajectory() instanceof KeplerCoast) go("split " + p.name(), s.trajectory(), p.from(), p.to());
        }
        var hop = K.coast(K.EARTH, 5, K.elements(K.MU_EARTH, 1.2e7, 0.3, 1.0, 0.5, 0.2, 0.3));
        for (int k = 1; k <= 3; k++) go("hopstart " + k, hop, 5 + k * K.HOP - 20000, 5 + k * K.HOP + 20000);
        go("moonBound", AcrossBodiesTest.moonBound().trajectory(), K.DAY, 4 * K.DAY);
        var low = K.coast(K.EARTH, 0, ScheduleTest.low());
        go("low year", low, 0, 365 * K.DAY);
        go("low first 12d", low, 0, 12 * K.DAY);
        go("moon rails 2y", BodyTrajectories.of(K.CATALOG, K.MOON), 0, 730 * K.DAY);
        go("earth rails 2y", BodyTrajectories.of(K.CATALOG, K.EARTH), 0, 730 * K.DAY);
        go("sched falling", FailureLimitTest.falling(), 0, K.DAY);
    }
}
