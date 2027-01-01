package spacemod.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import spacemod.instruments.Theme;

/** Drawing in whole pixels, as the instruments are made. Text is placed by the top of a line of 10. */
record Pixels(GuiGraphics graphics, Font font, Theme theme) {
    int argb(Theme.Colour colour) {
        return theme.argb(colour);
    }

    void box(int x, int y, int w, int h, int colour) {
        if (w > 0 && h > 0) {
            graphics.fill(x, y, x + w, y + h, colour);
        }
    }

    void frame(int x, int y, int w, int h, int colour) {
        box(x, y, w, 1, colour);
        box(x, y + h - 1, w, 1, colour);
        box(x, y + 1, 1, h - 2, colour);
        box(x + w - 1, y + 1, 1, h - 2, colour);
    }

    void text(String text, double x, int y, int colour) {
        graphics.drawString(font, text, (int) Math.round(x), y + 1, colour, false);
    }

    void shadowed(String text, int x, int y, int colour) {
        graphics.drawString(font, text, x, y + 1, colour, true);
    }

    void right(String text, int x, int y, int colour) {
        text(text, x - font.width(text), y, colour);
    }

    void middle(String text, double x, int y, int colour) {
        text(text, x - font.width(text) / 2.0, y, colour);
    }

    /** Cut short, visibly, to a width. */
    String cut(String text, int width) {
        return font.width(text) <= width ? text
                : font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }

    /** Points as {x, y}, drawn as runs. */
    void dots(List<double[]> points, int colour) {
        Map<Integer, TreeSet<Integer>> rows = new TreeMap<>();
        for (double[] p : points) {
            rows.computeIfAbsent((int) Math.round(p[1]), y -> new TreeSet<>()).add((int) Math.round(p[0]));
        }
        rows.forEach((y, xs) -> {
            int from = xs.first();
            int last = from;
            for (int x : xs) {
                if (x > last + 1) {
                    box(from, y, last - from + 1, 1, colour);
                    from = x;
                }
                last = x;
            }
            box(from, y, last - from + 1, 1, colour);
        });
    }

    void line(double x1, double y1, double x2, double y2, int colour, int on, int off) {
        int n = Math.max(1, (int) Math.ceil(Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1))));
        List<double[]> points = new ArrayList<>();
        for (int i = 0; i <= n; i++) {
            if (i % (on + off) < on) {
                points.add(new double[] {x1 + (x2 - x1) * i / n, y1 + (y2 - y1) * i / n});
            }
        }
        dots(points, colour);
    }

    void polygon(List<double[]> corners, int colour) {
        double low = corners.stream().mapToDouble(p -> p[1]).min().orElse(0);
        double high = corners.stream().mapToDouble(p -> p[1]).max().orElse(0);
        double[] crossings = new double[corners.size()];
        for (int y = (int) Math.floor(low); y <= Math.ceil(high); y++) {
            int count = 0;
            for (int i = 0; i < corners.size(); i++) {
                double[] a = corners.get(i);
                double[] b = corners.get((i + 1) % corners.size());
                if ((a[1] <= y + 0.5) != (b[1] <= y + 0.5)) {
                    crossings[count++] = a[0] + (b[0] - a[0]) * (y + 0.5 - a[1]) / (b[1] - a[1]);
                }
            }
            Arrays.sort(crossings, 0, count);
            for (int i = 0; i + 1 < count; i += 2) {
                int from = (int) Math.round(crossings[i]);
                box(from, y, (int) Math.round(crossings[i + 1]) - from + 1, 1, colour);
            }
        }
    }

    void diamond(double cx, double cy, int r, int colour, boolean hollow) {
        int x = (int) Math.round(cx);
        int y = (int) Math.round(cy);
        for (int i = -r; i <= r; i++) {
            int w = r - Math.abs(i);
            if (hollow && w > 0) {
                box(x - w, y + i, 1, 1, colour);
                box(x + w, y + i, 1, 1, colour);
            } else {
                box(x - w, y + i, 2 * w + 1, 1, colour);
            }
        }
    }

    void brackets(double cx, double cy, int r, int colour) {
        int x = (int) Math.round(cx);
        int y = (int) Math.round(cy);
        for (int i = -1; i <= 1; i += 2) {
            for (int j = -1; j <= 1; j += 2) {
                box(i < 0 ? x - r : x + r - 2, y + j * r, 3, 1, colour);
                box(x + i * r, j < 0 ? y - r : y + r - 2, 1, 3, colour);
            }
        }
    }

    /** A channel's number on its colour, 9 pixels square. */
    void chip(int x, int y, int channel) {
        box(x, y, 9, 9, theme.channel(channel));
        middle(Integer.toString(channel + 1), x + 5, y, argb(Theme.Colour.GROUND));
    }
}
