package session.client;

/** Where the windows of a session go. Nothing here needs the game, so that every arrangement can be tested. */
public final class Windows {
    /** A window's place, without its title bar and borders, as GLFW wants it. */
    public record Place(int x, int y, int width, int height) {}

    /**
     * @param count how many windows there are, 1 to 4, and which this is, from 0
     * @param area x, y, width and height of the display without menu bar and Dock
     * @param frame the window's left, top, right and bottom borders
     */
    public static Place place(int count, int which, int[] area, int[] frame) {
        int width = count == 1 ? area[2] : area[2] / 2;
        int height = switch (count) {
            case 1 -> area[3];
            // Not taller than a picture of 4:3, title bar included, so that a wide display shows no columns.
            case 2 -> Math.min(area[3], width * 3 / 4);
            default -> area[3] / 2;
        };
        int x = area[0] + (which % 2) * width;
        int y = area[1] + (which / 2) * height;
        return new Place(x + frame[0], y + frame[1], width - frame[0] - frame[2], height - frame[1] - frame[3]);
    }

    /** For the tests: ten numbers in for each, count, which, area, frame; the place out. */
    public static void main(String[] arguments) {
        for (int i = 0; i + 10 <= arguments.length; i += 10) {
            int[] n = new int[10];
            for (int k = 0; k < 10; k++) {
                n[k] = Integer.parseInt(arguments[i + k]);
            }
            Place p = place(n[0], n[1], new int[] {n[2], n[3], n[4], n[5]}, new int[] {n[6], n[7], n[8], n[9]});
            System.out.println(p.x + " " + p.y + " " + p.width + " " + p.height);
        }
    }

    private Windows() {}
}
