package r04;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * What a client is told, tick by tick, while the game runs. The other classes freeze the game around a
 * transfer, so nothing moves while they look.
 */
class SeenTest {

    /** R4: a transfer changes the place of a thing by at most 1 cm. */
    private static final double KEPT = 0.01;

    /** One tick of one entity: where it is at the tick's end, and what the client had been told by then. */
    private record Row(long tick, double[] pos, boolean known, boolean sent, double[] told) {}

    private static Map<Integer, List<Row>> watched(Game g, String player) {
        Map<Integer, List<Row>> out = new LinkedHashMap<>();
        for (JsonElement element : g.s.request("watched", player).getAsJsonArray("rows")) {
            JsonObject o = element.getAsJsonObject();
            out.computeIfAbsent(o.get("entity").getAsInt(), id -> new ArrayList<>()).add(new Row(
                    o.get("tick").getAsLong(), Game.doubles(o.get("pos")), o.get("known").getAsBoolean(),
                    o.get("sent").getAsBoolean(), Game.doubles(o.get("told"))));
        }
        return out;
    }

    /** How far transfers have moved everything by the end of each tick, from a thing that moves evenly. */
    private static Map<Long, double[]> shifts(List<Row> ruler) {
        Map<Long, double[]> out = new LinkedHashMap<>();
        double[] sum = new double[3];
        for (int i = 0; i < ruler.size(); i++) {
            if (i >= 2) {
                double[] step = Space.sub(ruler.get(i).pos(), ruler.get(i - 1).pos());
                if (Space.norm(step) > 5) {
                    // A transfer comes after the tick's movement, which was that of the tick before.
                    sum = Space.add(sum, Space.sub(step, Space.sub(ruler.get(i - 1).pos(), ruler.get(i - 2).pos())));
                }
            }
            out.put(ruler.get(i).tick(), sum);
        }
        return out;
    }

    /**
     * Each place told to the client, less the place where the entity was {@code lag} ticks before, both as
     * if no transfer had moved anything. The client learns of a transfer by the mod's own payload, which the
     * suite does not read; a place told in full afterwards contains the transfer, a step does not.
     */
    private static Map<Long, double[]> errors(List<Row> rows, Map<Long, double[]> shifts, int lag) {
        Map<Long, double[]> out = new LinkedHashMap<>();
        double[] base = new double[3];
        for (int i = lag; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (!row.sent() || !row.known()) {
                continue;
            }
            Row then = rows.get(i - lag);
            double[] error = Space.sub(row.told(), Space.sub(then.pos(), shifts.get(then.tick())));
            // Told in full in the tick of a transfer, a place contains it already.
            for (double[] shift : List.of(shifts.get(then.tick()), shifts.get(row.tick()))) {
                if (Space.distance(error, shift) < Space.distance(error, base) - 5) {
                    base = shift;
                }
            }
            out.put(row.tick(), Space.sub(error, base));
        }
        return out;
    }

    private static double worst(Map<Long, double[]> errors, long from, long to) {
        return errors.entrySet().stream().filter(e -> e.getKey() >= from && e.getKey() < to)
                .mapToDouble(e -> Space.norm(e.getValue())).max().orElse(Double.NaN);
    }

    /**
     * R4, "nothing changes but the place" and "it is not seen": what moves goes on evenly for the clients
     * that a transfer moves. All that Minecraft tells them of an entity's way has to add up to the way it
     * went, also across a recentring.
     */
    @Test
    void whatMovesGoesOnEvenlyThroughTransfers() {
        try (Server s = Server.start(Env.freshDir("seen-motion"), Server.options().view(10))) {
            Game g = new Game(s);
            // A tick is 377 m of orbit: the clock stands still until everything is in place.
            g.freeze();
            String a = g.launch("A", Space.base());
            String c = g.unmanned(Space.offset(g.craft(a).numbers("state", 6), new double[] {-25, 12, 30},
                    new double[] {1.6, 0.4, -1.2}));
            g.awaitSameRegion(a, c, 200);
            g.await("the other craft's entity", 100, () -> g.entitiesOf(c).size() == 1);
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] + 12, at[1], at[2]);
            String motion = "Motion:[0.07d,0.02d,-0.05d],Tags:[\"";
            Map<String, String> kinds = new LinkedHashMap<>();
            kinds.put("item", "item {Item:{id:\"minecraft:diamond\",count:1},PickupDelay:32767,Age:-32768,");
            kinds.put("cart", "minecart {");
            kinds.put("boat", "boat {");
            kinds.put("stand", "armor_stand {");
            double x = at[0] - 14;
            for (Map.Entry<String, String> kind : kinds.entrySet()) {
                s.ok("execute in spacemod:space run summon minecraft:" + kind.getValue().replaceFirst(" ", " "
                        + Game.num(x) + " " + Game.num(at[1] - 9) + " " + Game.num(at[2] - 12) + " ") + motion
                        + kind.getKey() + "\"]}");
                x += 4;
            }
            g.summonItem("ruler", new double[] {at[0], at[1] + 12, at[2] - 12});
            s.ok("tick unfreeze");
            s.ticks(30);

            Map<String, Integer> ids = new LinkedHashMap<>();
            ids.put("ruler", g.thing("ruler").entityId());
            kinds.keySet().forEach(tag -> ids.put(tag, g.thing(tag).entityId()));
            ids.put("craft", g.entity(c).entityId());
            PreservationTest.views(g, Map.of("A", List.copyOf(ids.values())));
            List<Object> ask = new ArrayList<>(List.of("A"));
            ask.addAll(ids.values());
            s.request("watch", ask.toArray());
            s.ticks(70);
            // F goes far away and comes back, and the region is recentred each time.
            for (int round = 0; round < 4; round++) {
                double[] craft = g.entity(a).pos();
                g.tp("F", craft[0] + (round % 2 == 0 ? 280 : 12), craft[1], craft[2]);
                g.await("recentred", 150, () -> Space.distance(g.entity(a).pos(), craft) > 20);
                s.ticks(50);
            }
            Map<Integer, List<Row>> rows = watched(g, "A");
            Map<Long, double[]> shifts = shifts(rows.get(ids.get("ruler")));
            long first = shifts.entrySet().stream().filter(e -> Space.norm(e.getValue()) > 0)
                    .mapToLong(Map.Entry::getKey).min().orElseThrow();
            long end = shifts.keySet().stream().mapToLong(t -> t).max().orElseThrow() + 1;
            assertTrue(shifts.values().stream().distinct().count() >= 5, "four transfers were seen");

            List<String> wrong = new ArrayList<>();
            ids.forEach((tag, id) -> {
                // Minecraft tells a place as it was at the end of the tick before; learned here, not assumed.
                int lag = 1;
                for (int l : new int[] {0, 2}) {
                    if (worst(errors(rows.get(id), shifts, l), 0, first)
                            < worst(errors(rows.get(id), shifts, lag), 0, first) - 0.001) {
                        lag = l;
                    }
                }
                Map<Long, double[]> errors = errors(rows.get(id), shifts, lag);
                double before = worst(errors, 0, first);
                double after = worst(errors, first, end);
                double step = Space.distance(rows.get(id).get(1).pos(), rows.get(id).get(0).pos());
                System.out.printf("MEASURED told of %s: %.4f m off before, %.4f m after the transfers; lag %d, step %.4f m%n",
                        tag, before, after, lag, step);
                assertTrue(before <= KEPT, "the harness follows " + tag + " before any transfer: " + before);
                if (!(after <= KEPT)) {
                    wrong.add(tag + " by " + after + " m");
                }
            });
            assertEquals(List.of(), wrong, "the way told to the client is not the way it went, after a transfer");
        }
    }

    /**
     * VEH-02 R7, "other riders are drawn in their seats": whoever sits in a craft is in view when the craft
     * is, and not without it, as two craft in one region meet and part along x or z.
     */
    @ParameterizedTest
    @CsvSource({"1, 0", "0, 1"})
    void ridersComeIntoViewAndGoWithTheirCraft(int alongX, int alongZ) {
        try (Server s = Server.start(Env.freshDir("seen-riders-" + alongX), Server.options().view(2))) {
            Game g = new Game(s);
            // A tick is 377 m of orbit: the clock stands still until everything is in place.
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] from = {-75 * alongX + 14 * alongZ, 0, -75 * alongZ + 14 * alongX};
            String c = g.launch("D", Space.offset(g.craft(a).numbers("state", 6), from,
                    new double[] {4 * alongX, 0, 4 * alongZ}));
            double[] beside = g.entity(c).pos();
            g.arrive("E", beside[0], beside[1] + 4, beside[2]);
            g.seat("E", c, 3);
            g.awaitSameRegion(a, c, 200);
            g.await("E seated", 100, () -> c.equals(g.player("E").craft()));
            int craftA = g.entity(a).entityId();
            int craftC = g.entity(c).entityId();
            int pilotA = g.player("A").entityId();
            int pilotC = g.player("D").entityId();
            int passenger = g.player("E").entityId();
            s.request("watch", "A", craftC, pilotC, passenger);
            s.request("watch", "D", craftA, pilotA);
            s.ok("tick unfreeze");
            g.await("they have met and parted", 900, () -> {
                double[] d = Space.sub(g.entity(c).pos(), g.entity(a).pos());
                return d[0] * alongX + d[2] * alongZ > 60;
            });
            assertNotEquals("none", g.regionOf(a));
            g.assertSameRegion(a, c);
            Map<Integer, List<Row>> seenByA = watched(g, "A");
            Map<Integer, List<Row>> seenByD = watched(g, "D");
            assertTogether("A", seenByA.get(craftC), seenByA.get(pilotC));
            assertTogether("A", seenByA.get(craftC), seenByA.get(passenger));
            assertTogether("D", seenByD.get(craftA), seenByD.get(pilotA));
        }
    }

    private static void assertTogether(String client, List<Row> craft, List<Row> rider) {
        Map<Long, Boolean> known = new LinkedHashMap<>();
        craft.forEach(r -> known.put(r.tick(), r.known()));
        assertTrue(!craft.get(0).known() && !craft.get(craft.size() - 1).known()
                && craft.stream().anyMatch(Row::known), client + "'s client saw the craft come and go");
        int apart = 0;
        int longest = 0;
        for (Row r : rider) {
            apart = known.containsKey(r.tick()) && known.get(r.tick()) != r.known() ? apart + 1 : 0;
            longest = Math.max(longest, apart);
        }
        System.out.printf("MEASURED %s's client had one of craft and rider for %d ticks%n", client, longest);
        assertTrue(longest <= 2, client + "'s client had a rider without their craft, or a craft without its rider, for "
                + longest + " ticks");
    }
}
