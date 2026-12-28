package spacemod.region;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import spacemod.region.Member.Kind;

/** Who shares a region (REGION-04 R2). Plain arithmetic on {@link Member}s, without Minecraft. */
public final class RegionRule {
    /** How long coasting on must keep two members within the merge distance. */
    public static final int LOOK_AHEAD_SECONDS = 20;
    /** How much nearer another structure must be for a member to change to it. */
    public static final double NEARER_BY = 16;
    private static final long SECOND = 1_000_000;

    /** What decides which side of a merge or split keeps its region. */
    public record Side(boolean structure, int connected, int craft, long age, UUID least) {}

    /** The best side first; {@code age} is smaller for the older region and equal in a split. */
    public static final Comparator<Side> STAYS = Comparator
            .comparing(Side::structure, Comparator.reverseOrder())
            .thenComparing(Side::connected, Comparator.reverseOrder())
            .thenComparing(Side::craft, Comparator.reverseOrder())
            .thenComparing(Side::age)
            .thenComparing(side -> side.least().toString());

    /** @param viewDistance the server's, in chunks */
    public static double mergeDistance(int viewDistance) {
        return Math.max(16 * viewDistance + 32, 96);
    }

    /** @param viewDistance the server's, in chunks */
    public static double splitDistance(int viewDistance) {
        return mergeDistance(viewDistance) + 128;
    }

    /**
     * Whether the gap is within the merge distance at {@code t} and stays there while both coast for
     * the next 20 s. Looked at once a second: two things under the pull of different bodies turn
     * towards or away from each other by less than 2 m/s², so between two looks the distance leaves
     * the line between them by less than 0.25 m.
     */
    public static boolean staysWithin(Member a, Member b, double mergeDistance, long t) {
        // The far end first: it rules out nearly every pair that is passing.
        if (!(a.gap(b, t) <= mergeDistance)
                || !(a.gap(b, t + LOOK_AHEAD_SECONDS * SECOND) <= mergeDistance)) {
            return false;
        }
        for (int s = 1; s < LOOK_AHEAD_SECONDS; s++) {
            if (!(a.gap(b, t + s * SECOND) <= mergeDistance)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The members fallen into groups in which each is linked to the next. Left groups link nothing
     * and are in none; neither is a member without a state.
     */
    public static List<List<Member>> linkedGroups(Collection<Member> members, double splitDistance, long t) {
        List<Member> rest = new ArrayList<>();
        for (Member member : members) {
            if (member.kind() != Kind.LEFT && member.at(t) != null) {
                rest.add(member);
            }
        }
        List<List<Member>> groups = new ArrayList<>();
        while (!rest.isEmpty()) {
            List<Member> group = new ArrayList<>();
            ArrayDeque<Member> open = new ArrayDeque<>();
            open.add(rest.removeLast());
            while (!open.isEmpty()) {
                Member member = open.remove();
                group.add(member);
                rest.removeIf(other -> {
                    boolean linked = member.gap(other, t) <= splitDistance;
                    if (linked) {
                        open.add(other);
                    }
                    return linked;
                });
            }
            groups.add(group);
        }
        return groups;
    }

    /** @param age smaller for an older region; the same for every group of a split */
    public static Side side(Collection<Member> group, long age, UUID least) {
        boolean structure = false;
        int connected = 0;
        int craft = 0;
        for (Member member : group) {
            structure |= member.kind() == Kind.STRUCTURE;
            connected += member.connected();
            craft += member.kind() == Kind.CRAFT ? 1 : 0;
        }
        return new Side(structure, connected, craft, age, least);
    }

    /** The smallest craft or player ID as text; if there is neither, the smallest of any. */
    public static UUID least(Collection<Member> group) {
        Comparator<Member> mobile = Comparator.comparing(
                member -> member.kind() != Kind.CRAFT && member.kind() != Kind.PLAYER);
        return group.stream()
                .min(mobile.thenComparing(member -> member.id().toString()))
                .orElseThrow().id();
    }

    /** Whether a member at {@code own} from its structure changes to one at {@code other} from it. */
    public static boolean changesStructure(double own, double other, double splitDistance) {
        return other <= splitDistance && own - other >= NEARER_BY;
    }

    private RegionRule() {}
}
