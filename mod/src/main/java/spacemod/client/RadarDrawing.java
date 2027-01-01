package spacemod.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import spacemod.instruments.MarkerLayout;
import spacemod.instruments.RadarGeometry;
import spacemod.instruments.RadarGeometry.Blip;
import spacemod.instruments.RadarGeometry.Point;
import spacemod.instruments.RelativeDirection;
import spacemod.instruments.Theme.Colour;

/** The computer's radar (UI-06 R5), drawn on its grid from where {@link RadarGeometry} puts things. */
final class RadarDrawing {
    private static final double SHIP = 0.10;
    /** A click this near a symbol is on it. */
    private static final double HIT = 5;

    /** @param channel -1 if untracked */
    record Contact(UUID id, RelativeDirection direction, int channel, boolean primary, boolean selected) {}

    private record Placed(Contact contact, Blip blip) {
        /** Marked or selected ones stand at their own height; the others lie on the plane. */
        boolean stands() {
            return contact.channel() >= 0 || contact.selected();
        }

        Point symbol() {
            return stands() ? blip.at() : blip.foot();
        }
    }

    /** What was drawn last, for clicks. */
    private final List<Placed> placed = new ArrayList<>();
    private final List<MarkerLayout.Rect> numbers = new ArrayList<>();
    private final List<UUID> numbered = new ArrayList<>();
    /** Where ring values and words were written, which numbers keep off. */
    private final List<MarkerLayout.Rect> words = new ArrayList<>();

    /** The contact to select for a click, or null. */
    UUID at(double x, double y, UUID selected) {
        MarkerLayout.Rect click = new MarkerLayout.Rect(x, y, x + 0.01, y + 0.01);
        for (int i = 0; i < numbers.size(); i++) {
            if (numbers.get(i).overlaps(click)) {
                return numbered.get(i);
            }
        }
        // In an order that a selection does not change, so that clicking again goes on to the next.
        List<UUID> here = placed.stream()
                .filter(p -> Math.hypot(p.symbol().x() - x, p.symbol().y() - y) <= HIT)
                .sorted(Comparator.<Placed>comparingInt(p -> p.contact().channel() < 0 ? 8 : p.contact().channel())
                        .thenComparing(p -> p.contact().id()))
                .map(p -> p.contact().id()).toList();
        return here.isEmpty() ? null : RadarGeometry.next(here, selected);
    }

    void draw(Pixels g, List<Contact> contacts, double range) {
        placed.clear();
        numbers.clear();
        numbered.clear();
        words.clear();
        g.polygon(circle(1, 2), g.argb(Colour.BEHIND));
        List<double[]> ahead = new ArrayList<>();
        for (int a = -90; a <= 90; a += 3) {
            ahead.add(point(Math.sin(Math.toRadians(a)), 0, Math.cos(Math.toRadians(a))));
        }
        g.polygon(ahead, g.argb(Colour.AHEAD));
        for (int a = 0; a < 360; a += 90) {
            double s = Math.sin(Math.toRadians(a));
            double c = Math.cos(Math.toRadians(a));
            double[] p = point(s * RadarGeometry.CLEAR, 0, c * RadarGeometry.CLEAR);
            double[] q = point(s, 0, c);
            g.line(p[0], p[1], q[0], q[1], g.argb(Colour.GRID), 1, 0);
        }
        for (double ring : RadarGeometry.rings(range)) {
            List<double[]> dashed = new ArrayList<>();
            double r = RadarGeometry.radius(ring, range);
            for (int a = 0; a < 360; a++) {
                if (a % 6 < 4) {
                    dashed.add(point(r * Math.sin(Math.toRadians(a)), 0, r * Math.cos(Math.toRadians(a))));
                }
            }
            g.dots(dashed, g.argb(Colour.RING));
        }
        List<double[]> far = new ArrayList<>();
        List<double[]> near = new ArrayList<>();
        for (int a = 0; a < 360; a++) {
            Point p = RadarGeometry.project(Math.sin(Math.toRadians(a)), 0, Math.cos(Math.toRadians(a)));
            (p.depth() > 0 ? far : near).add(new double[] {p.x(), p.y()});
            if (a > 135 && a < 225) {
                near.add(new double[] {p.x(), p.y() + 1});
            }
        }
        g.dots(far, g.argb(Colour.RING));
        g.dots(near, g.argb(Colour.NEAR_EDGE));
        labels(g, range);

        for (Contact contact : contacts) {
            placed.add(new Placed(contact, RadarGeometry.place(contact.direction(), range)));
        }
        placed.stream().filter(p -> !p.stands()).forEach(p -> wedge(g, p));
        placed.stream().filter(p -> p.stands() && !p.blip().above()).forEach(p -> stem(g, p));
        craft(g);
        placed.stream().filter(p -> p.stands() && p.blip().above()).forEach(p -> stem(g, p));
        symbols(g);
    }

    private static double[] point(double right, double up, double ahead) {
        Point p = RadarGeometry.project(right, up, ahead);
        return new double[] {p.x(), p.y()};
    }

    private static List<double[]> circle(double r, int step) {
        List<double[]> points = new ArrayList<>();
        for (int a = 0; a < 360; a += step) {
            points.add(point(r * Math.sin(Math.toRadians(a)), 0, r * Math.cos(Math.toRadians(a))));
        }
        return points;
    }

    /** Ring values down the lower left, each on its own ring; the ends of the craft's axes; the scale. */
    private void labels(Pixels g, double range) {
        int secondary = g.argb(Colour.SECONDARY);
        for (double ring : RadarGeometry.rings(range)) {
            double r = RadarGeometry.radius(ring, range);
            double[] p = point(-0.5 * r, 0, -0.866 * r);
            String text = RadarGeometry.length(ring);
            int x = (int) Math.round(p[0]);
            int y = (int) Math.round(p[1]) - 4;
            int width = g.font().width(text);
            g.box(x - width / 2 - 1, y + 1, width + 2, 8, g.argb(Colour.BEHIND));
            g.middle(text, x, y, secondary);
            words.add(new MarkerLayout.Rect(x - width / 2.0, y, x + width / 2.0, y + 9));
        }
        word(g, point(0, 0, 1), 0, -12, "NOSE");
        word(g, point(0, 0, -1), 0, 4, "AFT");
        word(g, point(-1, 0, 0), -6, -5, "L");
        word(g, point(1, 0, 0), 6, -5, "R");
        g.text(RadarGeometry.scale(range), 10, 207, secondary);
    }

    private void word(Pixels g, double[] at, int dx, int dy, String word) {
        double x = Math.round(at[0]) + dx;
        int y = (int) Math.round(at[1]) + dy;
        g.middle(word, x, y, g.argb(Colour.SECONDARY));
        words.add(new MarkerLayout.Rect(x - g.font().width(word) / 2.0, y, x + g.font().width(word) / 2.0, y + 9));
    }

    private static void craft(Pixels g) {
        g.polygon(List.of(point(0, 0, SHIP * 1.35), point(SHIP * 0.85, 0, -SHIP * 0.75), point(0, 0, -SHIP * 0.3),
                point(-SHIP * 0.85, 0, -SHIP * 0.75)), g.argb(Colour.OWN_CRAFT));
        double[] foot = point(0, 0, -SHIP * 0.1);
        double[] top = point(0, SHIP * 0.9, -SHIP * 0.65);
        g.polygon(List.of(foot, top, point(0, 0, -SHIP * 0.65)), g.argb(Colour.SECONDARY));
        g.line(foot[0], foot[1], top[0], top[1], g.argb(Colour.NEAR_EDGE), 1, 0);
    }

    private static int colour(Pixels g, Contact contact) {
        return contact.channel() >= 0 ? g.theme().channel(contact.channel()) : g.argb(Colour.TEXT);
    }

    /** An untracked contact: a wedge on the plane, pointing up or down; hollow beyond the range. */
    private static void wedge(Pixels g, Placed p) {
        int x = (int) Math.round(p.blip().foot().x());
        int y = (int) Math.round(p.blip().foot().y());
        for (int i = 0; i < 3; i++) {
            int row = p.blip().above() ? y - 1 + i : y + 1 - i;
            if (p.blip().beyond() && i > 0 && i < 2) {
                g.box(x - i, row, 1, 1, g.argb(Colour.UNTRACKED));
                g.box(x + i, row, 1, 1, g.argb(Colour.UNTRACKED));
            } else {
                g.box(x - i, row, 2 * i + 1, 1, g.argb(Colour.UNTRACKED));
            }
        }
    }

    /** The line from the plane, solid above and broken below, and the ring at its foot. */
    private static void stem(Pixels g, Placed p) {
        int colour = colour(g, p.contact());
        int x = (int) Math.round(p.blip().at().x());
        int top = (int) Math.round(Math.min(p.blip().at().y(), p.blip().foot().y()));
        int height = (int) Math.round(Math.abs(p.blip().at().y() - p.blip().foot().y()));
        if (p.blip().above()) {
            g.box(x, top, 2, height, colour);
        } else {
            for (int i = 0; i < height; i += 4) {
                g.box(x, top + i, 2, Math.min(2, height - i), colour);
            }
        }
        int fx = (int) Math.round(p.blip().foot().x());
        int fy = (int) Math.round(p.blip().foot().y());
        g.box(fx - 1, fy - 2, 3, 1, colour);
        g.box(fx - 1, fy + 2, 3, 1, colour);
        for (int side : new int[] {-1, 1}) {
            g.box(side < 0 ? fx - 3 : fx + 2, fy - 1, 2, 1, colour);
            g.box(fx + 3 * side, fy, 1, 1, colour);
            g.box(side < 0 ? fx - 3 : fx + 2, fy + 1, 2, 1, colour);
        }
    }

    /** The symbols of those that stand, the primary's bracket and line, and the channel numbers. */
    private void symbols(Pixels g) {
        List<Placed> standing = placed.stream().filter(Placed::stands)
                .sorted(Comparator.<Placed, Boolean>comparing(p -> !p.contact().primary())
                        .thenComparing(p -> !p.contact().selected())
                        .thenComparingInt(p -> p.contact().channel()))
                .toList();
        Placed primary = standing.stream().filter(p -> p.contact().primary()).findFirst().orElse(null);
        if (primary != null) {
            g.line(RadarGeometry.CENTRE_X, RadarGeometry.CENTRE_Y, primary.blip().foot().x(),
                    primary.blip().foot().y(), colour(g, primary.contact()), 2, 2);
        }
        List<List<Placed>> clusters = RadarGeometry.cluster(standing, p -> p.blip().at());
        List<MarkerLayout.Rect> taken = new ArrayList<>();
        for (List<Placed> cluster : clusters) {
            Point at = cluster.getFirst().blip().at();
            taken.add(MarkerLayout.Rect.around(at.x(), at.y(), cluster.getFirst().contact().primary() ? 8 : 4));
        }
        taken.addAll(words);
        // The least important first, so that the primary's lie on top.
        for (List<Placed> cluster : clusters.reversed()) {
            Placed host = cluster.getFirst();
            Contact contact = host.contact();
            Point at = host.blip().at();
            g.diamond(at.x(), at.y(), 4, g.argb(Colour.GROUND), false);
            g.diamond(at.x(), at.y(), 3, colour(g, contact), host.blip().beyond());
            if (contact.selected() && !contact.primary()) {
                List<double[]> corners = new ArrayList<>();
                for (int i : new int[] {-6, -5, 5, 6}) {
                    for (int j : new int[] {-6, 6}) {
                        corners.add(new double[] {at.x() + i, at.y() + j});
                        corners.add(new double[] {at.x() + j, at.y() + i});
                    }
                }
                g.dots(corners, g.argb(Colour.TEXT));
            }
            if (contact.primary()) {
                g.brackets(at.x(), at.y(), 7, g.argb(Colour.TEXT));
            }
        }
        for (List<Placed> cluster : clusters.reversed()) {
            List<Placed> tracked = cluster.stream().filter(p -> p.contact().channel() >= 0).toList();
            if (tracked.isEmpty()) {
                continue;
            }
            Contact host = cluster.getFirst().contact();
            Point at = cluster.getFirst().blip().at();
            String tag = host.primary() ? host.direction().signedElevation() : "";
            int chips = tracked.size() * 10 - 1;
            int width = chips + (tag.isEmpty() ? 0 : g.font().width(tag) + 2);
            MarkerLayout.Rect spot = RadarGeometry.numbers(at, width, host.primary() ? 10 : 7, taken);
            taken.add(spot);
            int x = (int) spot.x0();
            int y = (int) spot.y0();
            if (Math.abs(y - at.y() + 5) > 9 || x - at.x() > 12 || spot.x1() - at.x() < -12) {
                g.line(at.x(), at.y(), x + width / 2.0 < at.x() ? spot.x1() : x - 1, y + 4, colour(g, host), 1, 0);
            }
            g.box(x - 1, y - 1, width + 2, 11, g.argb(Colour.GROUND));
            for (int i = 0; i < tracked.size(); i++) {
                g.chip(x + i * 10, y, tracked.get(i).contact().channel());
                numbers.add(new MarkerLayout.Rect(x + i * 10, y, x + i * 10 + 9, y + 9));
                numbered.add(tracked.get(i).contact().id());
            }
            if (!tag.isEmpty()) {
                g.text(tag, x + chips + 2, y, colour(g, host));
            }
        }
    }
}
