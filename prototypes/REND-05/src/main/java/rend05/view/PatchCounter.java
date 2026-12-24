package rend05.view;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** How many separate things of the marking colour are in a picture, and where. */
public final class PatchCounter {
    /** Pixels this many apart still belong together: windows divide a hull. */
    private static final int REACH = 4;

    public record Patch(double x, double y, int pixels, int left, int top, int right, int bottom) {}

    public interface Mask {
        boolean marked(int x, int y);
    }

    /** Magenta, at any brightness that shows: red and blue alike, little green. */
    public static boolean magenta(int red, int green, int blue) {
        int low = Math.min(red, blue);
        return low >= 40 && green * 2 <= low && Math.abs(red - blue) * 2 <= Math.max(red, blue);
    }

    public static List<Patch> find(int width, int height, Mask mask) {
        int[] parent = new int[width * height];
        java.util.Arrays.fill(parent, -1);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!mask.marked(x, y)) {
                    continue;
                }
                int here = y * width + x;
                parent[here] = here;
                for (int j = Math.max(0, y - REACH); j <= y; j++) {
                    int last = j == y ? x - 1 : Math.min(width - 1, x + REACH);
                    for (int i = Math.max(0, x - REACH); i <= last; i++) {
                        int other = j * width + i;
                        if (parent[other] >= 0) {
                            parent[root(parent, other)] = root(parent, here);
                        }
                    }
                }
            }
        }
        Map<Integer, double[]> sums = new LinkedHashMap<>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int here = y * width + x;
                if (parent[here] < 0) {
                    continue;
                }
                double[] s = sums.computeIfAbsent(root(parent, here),
                        unused -> new double[] {0, 0, 0, width, height, -1, -1});
                s[0] += x + 0.5;
                s[1] += y + 0.5;
                s[2]++;
                s[3] = Math.min(s[3], x);
                s[4] = Math.min(s[4], y);
                s[5] = Math.max(s[5], x);
                s[6] = Math.max(s[6], y);
            }
        }
        List<Patch> out = new ArrayList<>();
        sums.values().forEach(s -> out.add(new Patch(s[0] / s[2], s[1] / s[2], (int) s[2], (int) s[3], (int) s[4],
                (int) s[5], (int) s[6])));
        return out;
    }

    private static int root(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    private PatchCounter() {}
}
