package spacemod.instruments;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Where the in-flight labels and edge pointers go (UI-06 R7), in GUI pixels. Holds the last frame's
 * choices, so that a label stays on its side of its marker while that place is free.
 */
public final class MarkerLayout {
    /** Markers this near each other share a label; once they do, until they are farther than the second. */
    private static final double SHARE = 22;
    private static final double PART = 26;
    private static final int EDGE = 10;
    private static final int APART = 30;
    private static final int SIDES = 8;
    private static final int[] FARTHER = {0, 8, 18, 30, 44};
    private static final int SCAN = 3;
    private static final int STACKED = 6;

    public record Rect(double x0, double y0, double x1, double y1) {
        public boolean overlaps(Rect o) {
            return x0 < o.x1 && x1 > o.x0 && y0 < o.y1 && y1 > o.y0;
        }

        public static Rect around(double x, double y, double reach) {
            return new Rect(x - reach, y - reach, x + reach + 1, y + reach + 1);
        }
    }

    /**
     * @param at where the marker or the pointer would go
     * @param width of this contact's lines
     * @param height of this contact's lines
     */
    public record Item(int channel, boolean primary, ScreenMarker at, int width, int height) {}

    /**
     * @param channels whose lines it holds, top first
     * @param leader from here to the box, or null if the box is near enough to need no line
     */
    public record Label(List<Integer> channels, Rect box, double[] leader) {}

    public record Pointer(int channel, double x, double y, double angle) {}

    public record Result(List<Label> labels, List<Pointer> pointers) {}

    /** A side of the group, or -1 with an offset from its centre. */
    private record Memory(int side, double dx, double dy) {}

    private final Map<Integer, Memory> labels = new HashMap<>();
    private final Map<Integer, Integer> groups = new HashMap<>();
    /** For pointers: which way along the edge they slid, and on which side their label went. */
    private final Map<Integer, Integer> slid = new HashMap<>();
    private final Map<Integer, Integer> beside = new HashMap<>();

    public static int reach(boolean primary) {
        return primary ? 12 : 5;
    }

    /** @param solid what nothing may cover: panels, hotbar, crosshair */
    public Result place(int width, int height, List<Rect> solid, List<Item> items) {
        List<Rect> taken = new ArrayList<>(solid);
        List<Item> shown = new ArrayList<>();
        List<Item> off = new ArrayList<>();
        for (Item item : items) {
            if (item.at().onScreen()) {
                shown.add(item);
                taken.add(Rect.around(item.at().x(), item.at().y(), reach(item.primary())));
            } else {
                off.add(item);
            }
        }
        Comparator<Item> order = Comparator.<Item, Boolean>comparing(item -> !item.primary())
                .thenComparingInt(Item::channel);
        shown.sort(order);
        off.sort(order);
        List<List<Item>> grouped = group(shown);

        List<Label> placed = new ArrayList<>();
        List<Pointer> pointers = new ArrayList<>();
        // The primary's first, wherever it is; then pointers, which can go fewer places.
        if (!grouped.isEmpty() && grouped.getFirst().getFirst().primary()) {
            share(width, height, taken, grouped.removeFirst(), placed);
        }
        for (Item item : off) {
            pointer(width, height, solid, taken, item, pointers, placed);
        }
        for (List<Item> group : grouped) {
            share(width, height, taken, group, placed);
        }
        return new Result(placed, pointers);
    }

    private List<List<Item>> group(List<Item> shown) {
        List<List<Item>> result = new ArrayList<>();
        for (Item item : shown) {
            List<Item> joined = new ArrayList<>(List.of(item));
            List<List<Item>> near = result.stream().filter(group -> group.stream().anyMatch(other -> {
                Integer mine = groups.get(item.channel());
                boolean together = mine != null && mine.equals(groups.get(other.channel()));
                return Math.hypot(other.at().x() - item.at().x(), other.at().y() - item.at().y())
                        < (together ? PART : SHARE);
            })).toList();
            near.forEach(joined::addAll);
            result.removeAll(near);
            joined.sort(Comparator.<Item, Boolean>comparing(i -> !i.primary()).thenComparingInt(Item::channel));
            result.add(joined);
        }
        result.sort(Comparator.<List<Item>, Boolean>comparing(g -> !g.getFirst().primary())
                .thenComparingInt(g -> g.getFirst().channel()));
        groups.clear();
        result.forEach(g -> g.forEach(item -> groups.put(item.channel(), g.getFirst().channel())));
        return result;
    }

    /** One label for the group, or several if one that long has no room. */
    private void share(int width, int height, List<Rect> taken, List<Item> group, List<Label> placed) {
        Label label = label(width, height, taken, group);
        if (label != null) {
            placed.add(label);
        } else {
            int half = (group.size() + 1) / 2;
            share(width, height, taken, group.subList(0, half), placed);
            share(width, height, taken, group.subList(half, group.size()), placed);
        }
    }

    /** Null if there is no room and the group can be split. */
    private Label label(int width, int height, List<Rect> taken, List<Item> group) {
        int w = group.stream().mapToInt(Item::width).max().orElseThrow();
        int h = group.stream().mapToInt(Item::height).sum();
        double x0 = group.stream().mapToDouble(i -> i.at().x()).min().orElseThrow();
        double x1 = group.stream().mapToDouble(i -> i.at().x()).max().orElseThrow();
        double y0 = group.stream().mapToDouble(i -> i.at().y()).min().orElseThrow();
        double y1 = group.stream().mapToDouble(i -> i.at().y()).max().orElseThrow();
        double mx = (x0 + x1) / 2;
        double my = (y0 + y1) / 2;
        int pad = group.getFirst().primary() ? 14 : 7;
        Predicate<Rect> free = r -> r.x0() >= 1 && r.y0() >= 1 && r.x1() <= width - 1 && r.y1() <= height - 1
                && taken.stream().noneMatch(r::overlaps);

        java.util.function.BiFunction<Integer, Integer, Rect> spot = (side, more) -> {
            double left = x0 - pad - w - more;
            double right = x1 + pad + more;
            double below = y1 + 2 + more;
            double above = y0 - h - 2 - more;
            double[][] sides = {{right, my - h / 2.0}, {left, my - h / 2.0}, {mx - w / 2.0, y1 + pad + more},
                {mx - w / 2.0, y0 - pad - h - more}, {right, below}, {left, below}, {right, above}, {left, above}};
            return at(sides[side][0], sides[side][1], w, h);
        };

        int lead = group.getFirst().channel();
        Memory before = labels.get(lead);
        Rect box = null;
        Memory memory = null;
        if (before != null && before.side() >= 0) {
            for (int more : FARTHER) {
                Rect candidate = spot.apply(before.side(), more);
                if (free.test(candidate)) {
                    box = candidate;
                    memory = before;
                    break;
                }
            }
        } else if (before != null) {
            Rect candidate = at(mx + before.dx(), my + before.dy(), w, h);
            if (free.test(candidate)) {
                box = candidate;
                memory = before;
            }
        }
        for (int more = 0; box == null && more < FARTHER.length; more++) {
            for (int side = 0; box == null && side < SIDES; side++) {
                Rect candidate = spot.apply(side, FARTHER[more]);
                if (free.test(candidate)) {
                    box = candidate;
                    memory = new Memory(side, 0, 0);
                }
            }
        }
        if (box == null) {
            // Anywhere free, as near as may be.
            double best = Double.MAX_VALUE;
            for (int y = 2; y + h < height; y += SCAN) {
                for (int x = 2; x + w < width; x += SCAN) {
                    double far = Math.hypot(x + w / 2.0 - mx, y + h / 2.0 - my);
                    if (far < best && free.test(at(x, y, w, h))) {
                        best = far;
                        box = at(x, y, w, h);
                        memory = new Memory(-1, x - mx, y - my);
                    }
                }
            }
        }
        if (box == null) {
            if (group.size() > 1) {
                return null;
            }
            // No room: on the screen at least.
            box = at(Math.clamp(x1 + pad, 0, Math.max(0, width - w)),
                    Math.clamp(my - h / 2.0, 0, Math.max(0, height - h)), w, h);
            memory = new Memory(0, 0, 0);
        }
        labels.put(lead, memory);
        taken.add(box);
        double lx = box.x0() > mx ? box.x0() : box.x1();
        double ly = Math.clamp(my, box.y0(), box.y1());
        double[] leader = Math.hypot(lx - mx, ly - my) > pad + (x1 - x0) / 2 + 5
                ? new double[] {mx, my, lx, ly} : null;
        return new Label(group.stream().map(Item::channel).toList(), box, leader);
    }

    private static Rect at(double x, double y, int w, int h) {
        double left = Math.round(x);
        double top = Math.round(y);
        return new Rect(left, top, left + w, top + h);
    }

    private void pointer(int width, int height, List<Rect> solid, List<Rect> taken, Item item,
            List<Pointer> pointers, List<Label> placed) {
        int reach = item.primary() ? 9 : 7;
        double w = width - 2 * EDGE - 1;
        double h = height - 2 * EDGE - 1;
        double round = 2 * (w + h);
        double dx = Math.cos(item.at().angle());
        double dy = Math.sin(item.at().angle());
        double k = Math.min(dx == 0 ? 1e9 : w / 2 / Math.abs(dx), dy == 0 ? 1e9 : h / 2 / Math.abs(dy));
        double x = EDGE + w / 2 + dx * k;
        double y = EDGE + h / 2 + dy * k;
        double start = Math.abs(y - EDGE) < 0.5 ? x - EDGE : Math.abs(x - EDGE - w) < 0.5 ? w + y - EDGE
                : Math.abs(y - EDGE - h) < 0.5 ? w + h + EDGE + w - x : 2 * w + h + EDGE + h - y;
        int first = slid.getOrDefault(item.channel(), 1);
        int side = beside.getOrDefault(item.channel(), -1);
        // Labels right beside their pointers if any place allows it, then stacked farther in.
        for (int in = 0; in < STACKED; in++) {
            for (int d = 0; d <= round / 2; d += SCAN) {
                for (int way : new int[] {first, -first}) {
                    double[] p = onEdge(start + way * d, w, h);
                    Rect own = Rect.around(p[0], p[1], reach);
                    if (taken.stream().anyMatch(own::overlaps) || pointers.stream()
                            .anyMatch(o -> Math.hypot(o.x() - p[0], o.y() - p[1]) < APART)) {
                        continue;
                    }
                    List<Rect> with = new ArrayList<>(taken);
                    with.add(own);
                    for (int i = -1; i < 6; i++) {
                        int which = i < 0 ? side : i;
                        if (which < 0) {
                            continue;
                        }
                        Rect near = labelBeside(which, p, reach, item.width(), item.height());
                        double inwards = (p[1] > height / 2.0 ? -1 : 1) * in * (item.height() + 2);
                        Rect box = at(near.x0(), near.y0() + inwards, item.width(), item.height());
                        if (box.x0() >= 1 && box.y0() >= 1 && box.x1() <= width - 1 && box.y1() <= height - 1
                                && with.stream().noneMatch(box::overlaps)) {
                            slid.put(item.channel(), way);
                            beside.put(item.channel(), which);
                            pointers.add(new Pointer(item.channel(), p[0], p[1], item.at().angle()));
                            placed.add(new Label(List.of(item.channel()), box, null));
                            taken.add(own);
                            taken.add(box);
                            return;
                        }
                    }
                }
            }
        }
        // No room anywhere: where the direction says.
        double[] p = onEdge(start, w, h);
        Rect box = labelBeside(0, p, reach, item.width(), item.height());
        double left = Math.clamp(box.x0(), 0, Math.max(0, width - item.width()));
        double top = Math.clamp(box.y0(), 0, Math.max(0, height - item.height()));
        pointers.add(new Pointer(item.channel(), p[0], p[1], item.at().angle()));
        placed.add(new Label(List.of(item.channel()), at(left, top, item.width(), item.height()), null));
    }

    /** Below, above, left, right, and up to either side. */
    private static Rect labelBeside(int which, double[] p, int reach, int w, int h) {
        double x = p[0];
        double y = p[1];
        double[][] spots = {{x - w / 2.0, y + reach + 2}, {x - w / 2.0, y - reach - 2 - h},
            {x - reach - 3 - w, y - h / 2.0}, {x + reach + 3, y - h / 2.0},
            {x - reach - 3 - w, y - reach - 7 - h}, {x + reach + 3, y - reach - 7 - h}};
        return at(spots[which][0], spots[which][1], w, h);
    }

    private static double[] onEdge(double along, double w, double h) {
        double round = 2 * (w + h);
        double s = (along % round + round) % round;
        double r = EDGE + w;
        double b = EDGE + h;
        if (s < w) {
            return new double[] {EDGE + s, EDGE};
        }
        if (s < w + h) {
            return new double[] {r, EDGE + s - w};
        }
        return s < 2 * w + h ? new double[] {r - (s - w - h), b} : new double[] {EDGE, b - (s - 2 * w - h)};
    }
}
