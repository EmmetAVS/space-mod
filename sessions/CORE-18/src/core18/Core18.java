package core18;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import session.Rating;
import session.Session;
import session.Setup;
import session.Stage;
import session.Step;
import spacemod.coast.Bodies;
import spacemod.craft.CraftEntity;
import spacemod.frames.AstroState;
import spacemod.frames.RegionFrame;
import spacemod.orbit.StateVector;
import spacemod.orbit.Vector3;
import spacemod.region.RegionManager;
import spacemod.universe.CraftRecord;
import spacemod.universe.Universe;
import spacetest.Space;

/**
 * CORE-18's cause: each tick, the craft entity against what `craft record` and `region record` print, at the same
 * clock value (REGION-04 R3) and at the clock value one tick earlier (what the failing case compares).
 */
public final class Core18 extends Session {
    private static final String SUN = "spacemod:sun";
    private static final double MU_SUN = 1.32712440018e20;

    @Override
    public List<Step> steps() {
        double far = 3e12;
        double speed = Math.sqrt(MU_SUN / far);
        double near = 1e10;
        return List.of(
                new At("3e12 m from the Sun, along an axis",
                        new StateVector(new Vector3(far, 0, 0), new Vector3(0, speed, 0))),
                new At("3e12 m from the Sun, no axis", tilted(far)),
                new At("control: 1e10 m from the Sun",
                        new StateVector(new Vector3(near, 0, 0), new Vector3(0, Math.sqrt(MU_SUN / near), 0))),
                new At("1.5e11 m from the Sun (the Earth's distance), no axis", tilted(1.496e11)),
                new At("1.2e13 m from the Sun, no axis", tilted(1.2e13)));
    }

    /** A circular orbit of about this radius, on no coordinate axis. */
    private static StateVector tilted(double radius) {
        double speed = Math.sqrt(MU_SUN / radius);
        double k = radius / 3e12;
        return new StateVector(new Vector3(2.1e12 * k, 1.9e12 * k, 0.95e12 * k),
                new Vector3(-speed * 0.67, speed * 0.74, 0));
    }

    private static final class At extends Step {
        private final StateVector state;
        private String id;
        private int seatedAt = -1;
        private double[] before;
        private int samples;
        private double same;
        private double previous;
        private double apart;
        private int overSame;
        private int overPrevious;

        At(String title, StateVector state) {
            super(title, 12, "Nothing to see: numbers only.");
            this.state = state;
        }

        @Override
        public Rating rating() {
            return Rating.NONE;
        }

        @Override
        protected Setup setup() {
            return (s, t) -> {
                if (t == 0) {
                    s.player("PlayerA").stopRiding();
                    s.command("gamemode creative @a");
                    for (CraftRecord craft : List.copyOf(Universe.of(s.server()).crafts())) {
                        s.command("spacemod craft remove " + craft.id().toString().substring(0, 8));
                    }
                    Space.put(s, "PlayerA", new Vec3(0.5, 101, 0.5), 0);
                } else if (t == 40) {
                    String said = s.command("execute in " + Space.ID + " run spacemod craft spawn 8.5 100 8.5 0");
                    id = said.substring(said.lastIndexOf(' ') + 1);
                } else if (t == 60) {
                    // Away, so that nobody is taken along and the craft goes into the record only.
                    Space.put(s, "PlayerA", new Vec3(2000.5, 101, 0.5), 0);
                } else if (t == 100) {
                    CraftRecord record = record(s);
                    RegionManager.of(s.server()).placeInOrbit(record,
                            new AstroState(SUN, Universe.of(s.server()).micros(), state));
                } else if (t == 120) {
                    s.check("unloaded before seating", Space.craft(s, id) == null, "entity " + Space.craft(s, id));
                    s.command("spacemod craft seat PlayerA " + id + " 0");
                    seatedAt = t;
                }
                return seatedAt >= 0 && t > seatedAt;
            };
        }

        @Override
        protected void tick(Stage s, int t) {
            CraftEntity entity = Space.craft(s, id);
            Map<String, String> craft = lines(s.command("spacemod craft record " + id));
            if (entity == null || craft.get("position").equals("none")) {
                before = null;
                return;
            }
            Map<String, String> region = lines(s.command("spacemod region record " + craft.get("region")));
            double[] now = numbers(craft.get("position"));
            double[] at = {entity.getX(), entity.getY(), entity.getZ()};
            double[] anchor = numbers(region.get("anchor"));
            double[] o = numbers(region.get("origin"));
            double[] c = numbers(craft.get("state"));
            long time = Long.parseLong(craft.get("time"));
            var own = new RegionFrame(new Vector3(anchor[0], anchor[1], anchor[2]), astro(time, o))
                    .toNative(astro(time, c)).position();
            double fromNumbers = mm(at, new double[] {own.x(), own.y(), own.z()});
            double one = mm(at, now);
            apart = Math.max(apart, fromNumbers);
            same = Math.max(same, one);
            samples++;
            if (one > 1 || fromNumbers > 1) {
                overSame++;
            }
            if (before != null) {
                double two = mm(at, before);
                previous = Math.max(previous, two);
                if (two > 1) {
                    overPrevious++;
                }
                if (t < 40) {
                    s.event("core18", String.format(Locale.ROOT,
                            "time %d: entity-record %.6f mm, entity-numbers %.6f mm, entity-record_a_tick_ago %.3f mm",
                            time, one, fromNumbers, two));
                }
            }
            before = now;
        }

        @Override
        protected void end(Stage s) {
            s.check("samples", samples > 100, samples + " ticks with a craft entity");
            s.check("same clock value: within 1 mm", overSame == 0, String.format(Locale.ROOT,
                    "%d of %d over; worst %.6f mm (record), %.6f mm (recomputed from state and origin)",
                    overSame, samples, same, apart));
            s.check("record a tick old: within 1 mm", overPrevious == 0, String.format(Locale.ROOT,
                    "%d of %d over; worst %.3f mm", overPrevious, samples, previous));
        }

        private CraftRecord record(Stage s) {
            for (CraftRecord craft : Universe.of(s.server()).crafts()) {
                if (craft.id().toString().startsWith(id)) {
                    return craft;
                }
            }
            throw new IllegalStateException("no craft " + id);
        }

        private static AstroState astro(long time, double[] n) {
            return new AstroState(SUN, time,
                    new StateVector(new Vector3(n[0], n[1], n[2]), new Vector3(n[3], n[4], n[5])));
        }

        private static double mm(double[] a, double[] b) {
            return 1000 * Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1])
                    + (a[2] - b[2]) * (a[2] - b[2]));
        }

        private static Map<String, String> lines(String answer) {
            Map<String, String> map = new HashMap<>();
            for (String line : answer.split("\n")) {
                int equals = line.indexOf('=');
                if (equals > 0) {
                    map.put(line.substring(0, equals), line.substring(equals + 1));
                }
            }
            return map;
        }

        private static double[] numbers(String text) {
            return java.util.Arrays.stream(text.split("[ ,]+")).mapToDouble(Double::parseDouble).toArray();
        }
    }
}
