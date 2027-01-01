package spacemod.instruments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import spacemod.instruments.MarkerLayout.Item;
import spacemod.instruments.MarkerLayout.Rect;

class MarkerLayoutTest {
    private static final int[][] SIZES = {{378, 270}, {427, 240}};

    /** On screen at x, y; or off it in the direction {@code degrees}. */
    private record Mark(double x, double y, double degrees) {
        static Mark at(double x, double y) {
            return new Mark(x, y, Double.NaN);
        }

        static Mark off(double degrees) {
            return new Mark(0, 0, degrees);
        }
    }

    // The three scenes of the mockups (hud.js).
    private static final List<List<Mark>> SCENES = List.of(
            List.of(Mark.at(225, 120), Mark.at(265, 175), Mark.at(318, 140), Mark.at(222, 199), Mark.off(-38),
                    Mark.off(158)),
            List.of(Mark.at(236, 160), Mark.at(248, 158), Mark.at(256, 129), Mark.at(270, 154), Mark.at(287, 174),
                    Mark.at(325, 165), Mark.off(205), Mark.off(18)),
            List.of(Mark.at(250, 162), Mark.at(320, 140), Mark.at(224, 214), Mark.at(308, 214), Mark.off(190),
                    Mark.off(62)),
            // Eight all off screen one way, and eight on one spot.
            List.of(Mark.off(0), Mark.off(0), Mark.off(1), Mark.off(2), Mark.off(-1), Mark.off(-2), Mark.off(0),
                    Mark.off(3)),
            List.of(Mark.at(190, 136), Mark.at(190, 136), Mark.at(191, 136), Mark.at(192, 137), Mark.at(189, 135),
                    Mark.at(190, 138), Mark.at(188, 136), Mark.at(190, 136)));

    /** The widest and tallest the panels get, the hotbar with its bars, and the crosshair. */
    private static List<Rect> solid(int width, int height) {
        return List.of(new Rect(8, 8, 208, 183), new Rect(width - 136, 8, width - 8, 124),
                new Rect(width / 2.0 - 91, height - 40, width / 2.0 + 91, height),
                Rect.around(width / 2.0, height / 2.0, 6));
    }

    private static List<Rect> compactSolid(int width, int height) {
        List<Rect> solid = new ArrayList<>(solid(width, height));
        solid.set(0, new Rect(8, 8, 126, 97));
        return solid;
    }

    private static List<Item> items(List<Mark> marks, int width, int height, double dx, double dy) {
        List<Item> items = new ArrayList<>();
        for (int channel = 0; channel < marks.size(); channel++) {
            Mark mark = marks.get(channel);
            boolean primary = channel == 0;
            ScreenMarker at;
            if (Double.isNaN(mark.degrees())) {
                at = new ScreenMarker(mark.x() + dx, mark.y() + dy, true, 0);
            } else {
                at = new ScreenMarker(0, 0, false, Math.toRadians(mark.degrees() + dx));
            }
            items.add(new Item(channel, primary, at, primary ? 120 : 58, primary ? 22 : 12));
        }
        return items;
    }

    private static void clear(MarkerLayout.Result result, List<Item> items, int width, int height, List<Rect> solid,
            String where) {
        List<Rect> all = new ArrayList<>(solid);
        items.stream().filter(i -> i.at().onScreen())
                .forEach(i -> all.add(Rect.around(i.at().x(), i.at().y(), MarkerLayout.reach(i.primary()))));
        List<Rect> placed = new ArrayList<>(result.labels().stream().map(MarkerLayout.Label::box).toList());
        result.pointers().forEach(p -> placed.add(Rect.around(p.x(), p.y(), 7)));
        for (int i = 0; i < placed.size(); i++) {
            Rect rect = placed.get(i);
            assertTrue(rect.x0() >= 0 && rect.y0() >= 0 && rect.x1() <= width && rect.y1() <= height,
                    where + " off screen " + rect);
            assertTrue(all.stream().noneMatch(rect::overlaps), where + " covers " + rect);
            for (int j = i + 1; j < placed.size(); j++) {
                assertTrue(!rect.overlaps(placed.get(j)), where + " " + rect + " on " + placed.get(j));
            }
        }
        List<Integer> named = result.labels().stream().flatMap(l -> l.channels().stream()).sorted().toList();
        assertEquals(items.stream().map(Item::channel).toList(), named, where + ": a line for each");
        assertEquals(items.stream().filter(i -> !i.at().onScreen()).count(), result.pointers().size());
    }

    @Test
    void nothingCoversAnythingAsTheViewSweeps() {
        for (int[] size : SIZES) {
            for (int scene = 0; scene < SCENES.size(); scene++) {
                for (List<Rect> solid : List.of(solid(size[0], size[1]), compactSolid(size[0], size[1]))) {
                    MarkerLayout layout = new MarkerLayout();
                    for (int step = -20; step <= 20; step++) {
                        List<Item> items = items(SCENES.get(scene), size[0], size[1], 3 * step, step);
                        clear(layout.place(size[0], size[1], solid, items), items, size[0], size[1], solid,
                                size[0] + " scene " + scene + " step " + step);
                    }
                }
            }
        }
    }

    @Test
    void labelsInTheScenesKeepTheirSidesWhileThosePlacesAreFree() {
        for (int[] size : SIZES) {
            for (int scene = 0; scene < SCENES.size(); scene++) {
                List<Rect> solid = compactSolid(size[0], size[1]);
                MarkerLayout layout = new MarkerLayout();
                MarkerLayout.Result before = null;
                for (int step = -20; step <= 20; step++) {
                    List<Item> items = items(SCENES.get(scene), size[0], size[1], 3 * step, step);
                    MarkerLayout.Result now = layout.place(size[0], size[1], solid, items);
                    if (before != null) {
                        kept(before, now, items, solid, size, size[0] + " scene " + scene + " step " + step);
                    }
                    before = now;
                }
            }
        }
    }

    /** For each marker with a label of its own before and now: same side, if the old place is still free. */
    private static void kept(MarkerLayout.Result before, MarkerLayout.Result now, List<Item> items, List<Rect> solid,
            int[] size, String where) {
        for (var label : now.labels()) {
            Item item = items.get(label.channels().getFirst());
            var old = before.labels().stream().filter(l -> l.channels().equals(label.channels())).findFirst();
            if (label.channels().size() != 1 || !item.at().onScreen() || old.isEmpty()) {
                continue;
            }
            // The sweep moves every marker by 3 right and 1 down.
            Rect was = old.get().box();
            Rect moved = new Rect(was.x0() + 3, was.y0() + 1, was.x1() + 3, was.y1() + 1);
            boolean free = moved.x0() >= 1 && moved.y0() >= 1 && moved.x1() <= size[0] - 1
                    && moved.y1() <= size[1] - 1 && solid.stream().noneMatch(moved::overlaps)
                    && items.stream().filter(i -> i.at().onScreen()).noneMatch(i -> moved.overlaps(
                            Rect.around(i.at().x(), i.at().y(), MarkerLayout.reach(i.primary()))))
                    && now.labels().stream().filter(l -> l != label).noneMatch(l -> moved.overlaps(l.box()))
                    && now.pointers().stream().noneMatch(p -> moved.overlaps(Rect.around(p.x(), p.y(), 9)));
            if (free) {
                assertEquals(side(moved, item), side(label.box(), item), where + " channel " + item.channel()
                        + ": " + moved + " became " + label.box());
            }
        }
    }

    private static String side(Rect box, Item item) {
        double x = item.at().x();
        double y = item.at().y();
        return (box.x0() > x ? "right" : box.x1() < x ? "left" : "over") + " "
                + (box.y0() > y ? "below" : box.y1() < y ? "above" : "level");
    }

    @Test
    void eightScatteredContactsAlwaysFit() {
        Random random = new Random(6);
        for (int trial = 0; trial < 400; trial++) {
            int[] size = SIZES[trial % 2];
            List<Mark> marks = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                marks.add(random.nextInt(3) == 0 ? Mark.off(random.nextInt(360))
                        : Mark.at(12 + random.nextInt(size[0] - 24), 12 + random.nextInt(size[1] - 24)));
            }
            List<Rect> solid = solid(size[0], size[1]);
            List<Item> items = items(marks, size[0], size[1], 0, 0);
            clear(new MarkerLayout().place(size[0], size[1], solid, items), items, size[0], size[1], solid,
                    "trial " + trial);
        }
    }

    @Test
    void aLabelKeepsItsSideWhileThatPlaceIsFree() {
        MarkerLayout layout = new MarkerLayout();
        List<Rect> solid = List.of(new Rect(200, 0, 400, 270));
        // Near the block the label must go left; moving away again it stays there.
        for (int x : new int[] {180, 160, 120, 90}) {
            var item = new Item(1, false, new ScreenMarker(x, 100, true, 0), 58, 12);
            Rect box = layout.place(400, 270, solid, List.of(item)).labels().getFirst().box();
            assertTrue(box.x1() <= x, "at " + x + " the label is at " + box);
        }
        var fresh = new Item(1, false, new ScreenMarker(90, 100, true, 0), 58, 12);
        assertTrue(new MarkerLayout().place(400, 270, solid, List.of(fresh)).labels().getFirst().box().x0() > 90);
    }
}
