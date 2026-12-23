package region02.math;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import spacemod.coast.CoastingOrbit;
import spacemod.frames.AstroState;
import spacemod.frames.NativeAxes;
import spacemod.orbit.Vector3;

/**
 * Which regions split and merge at a tick boundary (spec R3), with no Minecraft in it. Splits are
 * decided first; the caller applies them and then asks for merges, so a region that has just split
 * is already two regions, further apart than any merge threshold, when merges are decided.
 */
public final class Decisions {
    public record Member(UUID craft, AstroState state, CoastingOrbit orbit, int seatedPlayers) {}

    public record RegionView(UUID id, long createdT, List<Member> members) {}

    /** These members leave {@code region} together for a new region. */
    public record Split(UUID region, List<UUID> members) {}

    /** Every member of {@code absorbed} joins {@code survivor}. */
    public record Merge(UUID survivor, UUID absorbed) {}

    public record Separation(double horizontal, double vertical) {
        /** Neither part exceeds the given limits. */
        public boolean within(double h, double v) {
            return horizontal <= h && vertical <= v;
        }
    }

    public static Separation separation(AstroState a, AstroState b) {
        if (!a.body().equals(b.body())) {
            return new Separation(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
        }
        Vector3 d = NativeAxes.toNative(b.state().position().minus(a.state().position()));
        return new Separation(Math.hypot(d.x(), d.z()), Math.abs(d.y()));
    }

    /** The smallest distance between a member of one and of the other, for reports. */
    public static double distance(RegionView a, RegionView b) {
        double least = Double.POSITIVE_INFINITY;
        for (Member m : a.members) {
            for (Member n : b.members) {
                Separation s = separation(m.state, n.state);
                least = Math.min(least, Math.hypot(s.horizontal, s.vertical));
            }
        }
        return least;
    }

    public static boolean withinMerge(RegionView a, RegionView b, Thresholds limits, long t) {
        for (Member m : a.members) {
            for (Member n : b.members) {
                if (separation(m.state, n.state).within(limits.mergeHorizontal(), limits.mergeVertical())
                        && (!limits.projected() || stays(m, n, limits, t))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Linked for splitting: within the split thresholds. */
    public static boolean linked(Member a, Member b, Thresholds limits) {
        return separation(a.state, b.state).within(limits.splitHorizontal(), limits.splitVertical());
    }

    // Sampled every second: over minutes a relative orbit does not leave and re-enter within one.
    private static boolean stays(Member a, Member b, Thresholds limits, long t) {
        for (long s = 1; s <= Math.ceil(limits.minSeconds()); s++) {
            long at = t + (long) (Math.min(s, limits.minSeconds()) * 1e6);
            if (!(a.orbit.stateAt(at) instanceof CoastingOrbit.At p)
                    || !(b.orbit.stateAt(at) instanceof CoastingOrbit.At q)
                    || !separation(p.state(), q.state())
                            .within(limits.mergeHorizontal(), limits.mergeVertical())) {
                return false;
            }
        }
        return true;
    }

    /** Groups of linked members; every group but the one that keeps the region splits off. */
    public static List<Split> splits(Collection<RegionView> regions, Thresholds limits) {
        List<Split> out = new ArrayList<>();
        for (RegionView region : sorted(regions)) {
            List<List<Member>> groups = components(region.members, (a, b) -> linked(a, b, limits));
            if (groups.size() < 2) {
                continue;
            }
            groups.sort(Comparator.<List<Member>>comparingInt(g -> -seated(g))
                    .thenComparingInt(g -> -g.size())
                    .thenComparing(Decisions::smallestId));
            for (List<Member> leaving : groups.subList(1, groups.size())) {
                out.add(new Split(region.id, leaving.stream().map(Member::craft)
                        .sorted(Comparator.comparing(UUID::toString)).toList()));
            }
        }
        return out;
    }

    /** Regions linked by being within the merge thresholds all merge into one survivor. */
    public static List<Merge> merges(Collection<RegionView> regions, Thresholds limits, long t) {
        List<RegionView> ordered = sorted(regions).stream().filter(r -> !r.members.isEmpty()).toList();
        List<Merge> out = new ArrayList<>();
        for (List<RegionView> group : components(ordered, (a, b) -> withinMerge(a, b, limits, t))) {
            if (group.size() < 2) {
                continue;
            }
            RegionView survivor = group.stream().min(survivorOrder()).orElseThrow();
            group.stream().filter(r -> r != survivor)
                    .forEach(r -> out.add(new Merge(survivor.id, r.id)));
        }
        return out;
    }

    /** Most seated players, then most members, then the oldest, then the smallest ID as text. */
    public static Comparator<RegionView> survivorOrder() {
        return Comparator.<RegionView>comparingInt(r -> -seated(r.members))
                .thenComparingInt(r -> -r.members.size())
                .thenComparingLong(RegionView::createdT)
                .thenComparing(r -> r.id.toString());
    }

    private static List<RegionView> sorted(Collection<RegionView> regions) {
        return regions.stream().sorted(Comparator.comparing((RegionView r) -> r.id.toString())).toList();
    }

    private static int seated(List<Member> members) {
        return members.stream().mapToInt(Member::seatedPlayers).sum();
    }

    private static String smallestId(List<Member> group) {
        return group.stream().map(m -> m.craft.toString()).min(Comparator.naturalOrder()).orElse("");
    }

    private interface Link<T> {
        boolean test(T a, T b);
    }

    private static <T> List<List<T>> components(List<T> items, Link<T> link) {
        List<List<T>> groups = new ArrayList<>();
        List<T> left = new ArrayList<>(items);
        while (!left.isEmpty()) {
            List<T> group = new ArrayList<>();
            group.add(left.remove(0));
            for (int i = 0; i < group.size(); i++) {
                T from = group.get(i);
                for (int j = left.size() - 1; j >= 0; j--) {
                    if (link.test(from, left.get(j))) {
                        group.add(left.remove(j));
                    }
                }
            }
            groups.add(group);
        }
        return groups;
    }

    private Decisions() {}
}
