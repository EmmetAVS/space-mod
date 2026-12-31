package spacetest;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.world.phys.Vec3;
import session.Setup;
import session.Stage;
import spacemod.craft.CraftEntity;

/**
 * A new craft for each player, each on a given orbit, with the players in the pilots' seats and everything of the
 * step before removed. Time stands still from the moment the craft are on their orbits.
 */
public final class CraftSetup implements Setup {
    private static final Pattern CRAFT = Pattern.compile("(?m)^([0-9a-f]{8})\\b");

    private final Map<String, String> orbits = new LinkedHashMap<>();
    private final Map<String, Float> yaws = new HashMap<>();
    private int seated = -1;

    public static CraftSetup perPlayer() {
        return new CraftSetup();
    }

    /**
     * PlayerA's craft on a circular orbit 400 km up and PlayerB's beside it: {@code up} metres away from the Earth and
     * {@code ahead} metres along the game's -Z, along which it moves at {@code speed} (m/s). A's nose points at it.
     */
    public static CraftSetup pair(double up, double ahead, double speed) {
        return perPlayer().orbit("PlayerA", "earth state 6771008.8 0 0 0 0 7672.6")
                .orbit("PlayerB", String.format(Locale.ROOT, "earth state %s %s 0 0 %s 7672.6", 6771008.8 + up, ahead,
                        speed)).yaw("PlayerA", 180);
    }

    /** As the command {@code /spacemod craft orbit <craft> ...} takes it: {@code earth circular 400}, or a state. */
    public CraftSetup orbit(String player, String orbit) {
        orbits.put(player, orbit);
        return this;
    }

    /** Which way the craft's nose points (degrees, as for a player). Without it, along +Z. */
    public CraftSetup yaw(String player, float yaw) {
        yaws.put(player, yaw);
        return this;
    }

    /** The ID (eight characters) of the craft made for a player, also after a restart. */
    public static String id(Stage s, String player) {
        return s.kept("craft." + player);
    }

    /** The entity of the craft made for a player, or null. */
    public static CraftEntity craft(Stage s, String player) {
        return Space.craft(s, id(s, player));
    }

    @Override
    public boolean ready(Stage s, int t) {
        List<String> players = List.copyOf(orbits.keySet());
        if (t == 0) {
            players.forEach(player -> s.player(player).stopRiding());
        } else if (t == 5) {
            Matcher ids = CRAFT.matcher(s.command("spacemod craft list"));
            while (ids.find()) {
                s.command("spacemod craft remove " + ids.group(1));
            }
            s.command("gamemode creative @a");
            // Near where the craft are made, out of any region.
            for (int i = 0; i < players.size(); i++) {
                Space.put(s, players.get(i), new Vec3(0.5 + 4 * i, 101, 0.5), 0);
            }
            s.tryCommand("execute in " + Space.ID + " run kill @e[type=item]");
        } else if (t == 40) {
            for (int i = 0; i < players.size(); i++) {
                String said = s.command("execute in " + Space.ID + " run spacemod craft spawn " + (8.5 + 15 * i)
                        + " 100 " + (28.5 - 20 * i) + " " + yaws.getOrDefault(players.get(i), 0f));
                String id = said.substring(said.lastIndexOf(' ') + 1);
                s.keep("craft." + players.get(i), id);
                s.label("craft-" + id, players.get(i) + "'s craft");
            }
        } else if (t >= 60 && seated < 0) {
            // A craft can only be sat in once its chunk is loaded.
            if (players.stream().allMatch(player -> craft(s, player) != null)) {
                players.forEach(player -> s.command("spacemod craft seat " + player + " " + id(s, player) + " 0"));
                s.freeze(true);
                orbits.forEach((player, orbit) -> s.command("spacemod craft orbit " + id(s, player) + " " + orbit));
                seated = t;
            }
        }
        return seated >= 0 && t > seated + 5 && players.stream().allMatch(player ->
                Space.isIn(s, player, id(s, player)) && Space.inRegion(s.player(player)));
    }
}
