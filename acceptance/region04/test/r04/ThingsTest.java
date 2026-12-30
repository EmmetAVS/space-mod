package r04;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static r04.Game.apart;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import r04.Nbt.Compound;

/** Things (R6). */
class ThingsTest {

    private static Compound leftWith(Compound root, String tag) {
        return Universe.list(root, "Left").stream().filter(l -> l.list("Things").stream()
                .anyMatch(t -> String.valueOf(((Compound) t).compound("Entity").get("Tags")).contains(tag)))
                .findFirst().orElse(null);
    }

    private static void assertOnce(Compound root, List<String> tags) {
        tags.forEach(t -> assertEquals(1, Universe.countTag(root, t), t + " in the universe file"));
    }

    private static void awaitThings(Game g, List<String> tags) {
        g.await("the things are in the world again: " + tags, 200,
                () -> tags.stream().allMatch(t -> g.tagged(t).size() == 1));
    }

    @Test
    void savedInTheUniverseFileAndInNoChunkFile() {
        Path dir = Env.freshDir("things-files");
        List<String> tags = List.of("here", "pig", "pigc", "parked", "held");
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.summonItem("here", new double[] {at[0] + 6, at[1] + 2, at[2] + 9});
            g.summonRidden("pig", new double[] {at[0] - 8, at[1], at[2]});
            s.ok("execute in spacemod:space run summon minecraft:chest_minecart " + Game.num(at[0] + 9) + " "
                    + Game.num(at[1]) + " " + Game.num(at[2]) + " {Tags:[\"held\"],Items:[{Slot:3b,id:\"minecraft:emerald\",count:17}]}");
            // And one in the parking area, where nothing is in a region.
            g.forceload(200, 200);
            s.ticks(20);
            g.summonItem("parked", new double[] {200.5, 70, 200.5});
            s.ticks(20);
            Compound root = g.save();
            assertOnce(root, tags);
            assertEquals(List.of(), ChunkFiles.entities(dir), "no thing in a chunk file");
            g.leave("A");
            g.unforceAll();
            s.ticks(400);
            assertOnce(g.save(), tags);
            assertEquals(List.of(), ChunkFiles.entities(dir), "no thing in a chunk file");
            s.stop();
        }
        assertOnce(Universe.read(dir), tags);
        assertEquals(List.of(), ChunkFiles.entities(dir), "no thing in a chunk file after the stop");
    }

    @Test
    void leftInTheOpenTheyCoastAndComeBackOnce() {
        Path dir = Env.freshDir("things-open");
        List<String> tags = List.of("item", "pig", "pigc", "held");
        double[] player;
        double[] item;
        double[] pig;
        long left;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            // Far enough from the craft to be in the open.
            g.arrive("F", at[0] + 60, at[1], at[2]);
            g.await("F joins", 100, () -> g.regionOfPlayer("F").equals(g.regionOf(a)));
            g.summonItem("item", new double[] {at[0] + 62, at[1] + 1, at[2]});
            g.summonRidden("pig", new double[] {at[0] + 66, at[1], at[2]});
            s.ok("execute in spacemod:space run summon minecraft:chest_minecart " + Game.num(at[0] + 60) + " "
                    + Game.num(at[1]) + " " + Game.num(at[2] + 5) + " {Tags:[\"held\"],Items:[{Slot:3b,id:\"minecraft:emerald\",count:17}]}");
            s.ticks(20);
            String region = g.regionOf(a);
            player = g.stateOfPlayer("F", Space.EARTH);
            item = g.stateOfThing("item", region);
            pig = g.stateOfThing("pig", region);
            left = g.clock();
            g.leave("F");
            g.leave("A");
            s.ticks(400);
            assertEquals(List.of(), g.things(), "unloaded");
            Compound root = g.save();
            assertOnce(root, tags);
            assertTrue(leftWith(root, "item").containsKey("Trajectory"), "a trajectory of its own");
            g.advance(3000);
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            long now = g.clock();
            g.join("F");
            awaitThings(g, tags);
            s.ticks(40);
            String region = g.regionOfPlayer("F");
            // The group coasts from when it was left; its things keep their places in it.
            double[] itemNow = Space.at(Space.EARTH, left, item, now);
            double[] pigNow = Space.at(Space.EARTH, left, pig, now);
            double[] got = g.stateOfThing("item", region);
            assertTrue(Space.distance(Space.pos(itemNow), Space.pos(got)) < 30, "coasted with the group");
            // One group keeps them fixed; in two groups they would have coasted less than 1 m apart.
            assertArrayEquals(Space.sub(Space.pos(pig), Space.pos(item)),
                    Space.sub(Space.pos(g.stateOfThing("pig", region)), Space.pos(got)), 1.5,
                    "places relative to each other");
            assertArrayEquals(Space.vel(itemNow), Space.vel(got), 0.02);
            assertTrue(Space.distance(Space.pos(pigNow), Space.pos(g.stateOfThing("pig", region))) < 30);
            assertTrue(Space.distance(Space.pos(player), Space.pos(item)) < 10);
            assertEquals(g.thing("pig").uuid(), g.thing("pigc").vehicle(), "still ridden");
            assertTrue(s.run("data get entity @e[tag=held,limit=1] Items").text().contains("minecraft:emerald")
                    || s.run("execute in spacemod:space run data get entity @e[tag=held,limit=1] Items").text()
                            .contains("minecraft:emerald"), "the cart still holds its load");
            for (String tag : tags) {
                assertEquals(1, g.tagged(tag).size(), tag);
            }
            assertOnce(g.save(), tags);
        }
    }

    /** Where the file says a left group is now. */
    private static double[] stateOf(Compound group, long now) {
        Compound t = group.compound("Trajectory");
        double[] saved = new double[6];
        String[] keys = {"X", "Y", "Z", "VX", "VY", "VZ"};
        for (int i = 0; i < 6; i++) {
            saved[i] = (Double) t.get(keys[i]);
        }
        return Space.at((String) t.get("Body"), (Long) t.get("Time"), saved, now);
    }

    /** Where the file says a thing of a left group is now, as a Minecraft position in a region. */
    private static double[] placeOf(Compound group, String tag, Out region, long now) {
        double[] point = Space.toNative(region, stateOf(group, now), (String) group.compound("Trajectory").get("Body"));
        for (Object o : group.list("Things")) {
            Compound thing = (Compound) o;
            if (String.valueOf(thing.compound("Entity").get("Tags")).contains(tag)) {
                double[] offset = thing.list("Offset").stream().mapToDouble(d -> (Double) d).toArray();
                return Space.add(Space.pos(point), offset);
            }
        }
        throw new AssertionError(tag + " is not in " + group);
    }

    /**
     * R6 with CR-2 and CR-3: a lone shulker is up to half a block from its place along each axis and at rest in
     * its region, and an item frame up to a block from its place, with the velocity that it had in its group.
     */
    @Test
    void whatIsOnTheBlockGridComesBackOnIt() {
        Path dir = Env.freshDir("things-shulker");
        List<String> tags = List.of("stand", "grid", "perched", "frame");
        Compound root;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.arrive("F", at[0] + 60, at[1], at[2]);
            g.await("F joins", 100, () -> g.regionOfPlayer("F").equals(g.regionOf(a)));
            s.ok("execute in spacemod:space run summon minecraft:armor_stand " + Game.num(at[0] + 62) + " "
                    + Game.num(at[1]) + " " + Game.num(at[2] + 6) + " {Tags:[\"stand\"]}");
            s.ok("execute in spacemod:space run summon minecraft:shulker " + Game.num(at[0] + 66) + " "
                    + Game.num(at[1]) + " " + Game.num(at[2] + 6) + " {Tags:[\"grid\"],NoAI:1b,PersistenceRequired:1b,"
                    + "Passengers:[{id:\"minecraft:chicken\",Tags:[\"perched\"],PersistenceRequired:1b}]}");
            s.ok("execute in spacemod:space run summon minecraft:item_frame " + Game.num(at[0] + 58) + " "
                    + Game.num(at[1]) + " " + Game.num(at[2] + 6) + " {Tags:[\"frame\"],Fixed:1b,Facing:3b}");
            g.advance(2);
            s.ticks(20);
            assertEquals(g.thing("grid").uuid(), g.thing("perched").vehicle());
            g.leave("F");
            g.leave("A");
            s.ticks(400);
            assertEquals(List.of(), g.things(), "unloaded");
            root = g.save();
            assertOnce(root, tags);
            g.advance(3000);
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            long now = g.clock();
            g.join("F");
            awaitThings(g, tags);
            s.ticks(40);
            assertEquals(now, g.clock(), "the clock stands still");
            Out region = g.region(g.regionOfPlayer("F"));
            // A control: a thing that is not a shulker is at its place.
            assertArrayEquals(placeOf(leftWith(root, "stand"), "stand", region, now), g.thing("stand").pos(), 0.05,
                    "the stand's place in its group");
            double[] place = placeOf(leftWith(root, "grid"), "grid", region, now);
            double[] got = g.thing("grid").pos();
            System.out.printf("MEASURED left shulker %s off its place%n",
                    java.util.Arrays.toString(Space.sub(got, place)));
            assertArrayEquals(place, got, 0.55, "half a block from its place");
            assertEquals(g.thing("grid").uuid(), g.thing("perched").vehicle(), "still ridden");
            double[] framePlace = placeOf(leftWith(root, "frame"), "frame", region, now);
            double[] frame = g.thing("frame").pos();
            System.out.printf("MEASURED left item frame %s off its place%n",
                    java.util.Arrays.toString(Space.sub(frame, framePlace)));
            assertArrayEquals(framePlace, frame, 1.05, "a block from its place");
            // Both were at rest in the region where they were left, so they move as their groups do.
            for (String tag : List.of("stand", "frame")) {
                assertArrayEquals(Space.vel(stateOf(leftWith(root, tag), now)),
                        Space.vel(g.stateOfThing(tag, g.regionOfPlayer("F"))), 0.02, "velocity of " + tag);
            }
            g.advance(40);
            assertArrayEquals(got, g.thing("grid").pos(), 1e-3, "it moves with its region");
            assertArrayEquals(new double[3], g.thing("grid").velocity(), 1e-6);
            assertOnce(g.save(), tags);
        }
    }

    @Test
    void leftBesideACraftOrStructureTheyKeepTheirPlaceThere() {
        Path dir = Env.freshDir("things-with");
        double[] cabin;
        double[] deck;
        String craft;
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            craft = g.launch("A", Space.base());
            g.getUp("A");
            double[] at = g.entity(craft).pos();
            double[] inside = g.player("A").pos();
            cabin = Space.sub(inside, at);
            g.summonItem("cabin", inside);
            int x = (Math.floorDiv((int) at[0], 16) + 2) * 16 + 2;
            int y = (int) Math.floor(at[1]);
            int z = Math.floorDiv((int) at[2], 16) * 16 + 2;
            s.ok("execute in spacemod:space run fill " + x + " " + y + " " + z + " " + (x + 5) + " " + y + " "
                    + (z + 3) + " minecraft:stone");
            s.ticks(20);
            g.summonItem("deck", new double[] {x + 2.5, y + 2, z + 2.5});
            s.ticks(20);
            deck = g.thing("deck").pos();
            g.leave("A");
            s.ticks(400);
            Compound root = g.save();
            assertOnce(root, List.of("cabin", "deck"));
            assertEquals(Game.uuid(craft), Nbt.uuid(leftWith(root, "cabin").get("With")), "in the craft's hull");
            Compound structure = Universe.list(root, "Structures").get(0);
            assertEquals(Nbt.uuid(structure.get("Id")), Nbt.uuid(leftWith(root, "deck").get("With")),
                    "at the structure");
            // The craft moves away with its cabin.
            g.orbit(craft, Space.offset(Space.base(), 0, 0, 200_000));
            g.advance(600);
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.freeze();
            g.join("A");
            awaitThings(g, List.of("cabin"));
            g.await("in the craft", 40, () -> g.entitiesOf(craft).size() == 1);
            s.ticks(20);
            assertArrayEquals(cabin, Space.sub(g.thing("cabin").pos(), g.entity(craft).pos()), 0.05);
            assertArrayEquals(new double[3], g.thing("cabin").velocity(), 1e-3);
            g.orbit(craft, g.structure(g.structures().get(0)).numbers("state", 6));
            awaitThings(g, List.of("deck"));
            s.ticks(20);
            assertArrayEquals(deck, g.thing("deck").pos(), 0.05, "where it was at the structure");
            assertOnce(g.save(), List.of("cabin", "deck"));
        }
    }

    @Test
    void inTheParkingAreaTheirPlaceIsWhereTheyAre() {
        Path dir = Env.freshDir("things-parking");
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.forceload(200, 200);
            s.ticks(20);
            g.summonItem("parked", new double[] {200.5, 70, 200.5});
            g.unforceAll();
            s.ticks(400);
            assertEquals(List.of(), g.things());
            Compound left = leftWith(g.save(), "parked");
            assertTrue(left.containsKey("Position"), "a Minecraft position: " + left);
            s.stop();
        }
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.forceload(200, 200);
            awaitThings(g, List.of("parked"));
            s.ticks(40);
            assertArrayEquals(new double[] {200.5, 70, 200.5}, g.thing("parked").pos(), 0.05);
            // Twice over, and still once.
            g.unforceAll();
            s.ticks(400);
            g.forceload(200, 200);
            awaitThings(g, List.of("parked"));
            s.ticks(40);
            assertOnce(g.save(), List.of("parked"));
        }
    }

    @Test
    void aThingOfAGoneTypeStaysInTheFile() {
        Path dir = Env.freshDir("things-unknown");
        try (Server s = Server.start(dir)) {
            s.ticks(30);
            s.stop();
        }
        Compound root = Universe.read(dir);
        Universe.dataOf(root).put("Left", Nbt.compounds(Universe.leftAt(200.5, 70, 200.5,
                Universe.thing("othermod:gone", "gone"), Universe.thing("minecraft:armor_stand", "stand"))));
        Nbt.write(Universe.file(dir), root);
        try (Server s = Server.start(dir)) {
            Game g = new Game(s);
            g.forceload(200, 200);
            awaitThings(g, List.of("stand"));
            s.ticks(100);
            assertOnce(g.save(), List.of("gone", "stand"));
            g.unforceAll();
            s.ticks(400);
            assertOnce(g.save(), List.of("gone", "stand"));
            s.stop();
        }
        assertOnce(Universe.read(dir), List.of("gone", "stand"));
    }

    @Test
    void awayFromAStructureTheyMoveWithTheVisitorAndAtItTheyStay() {
        try (Server s = Server.start(Env.freshDir("things-nearest"), Server.options().view(2))) {
            Game g = new Game(s);
            g.freeze();
            String a = g.launch("A", Space.base());
            double[] at = g.entity(a).pos();
            g.block((int) Math.floor(at[0]) + 15, (int) Math.floor(at[1]), (int) Math.floor(at[2]),
                    "minecraft:stone");
            String structure = g.structures().get(0);
            // 300 m away: separate at view distance 2, one region at 32.
            String b = g.launch("B", Space.offset(g.structure(structure).numbers("state", 6), apart(300), 0, 0));
            g.assertDifferentRegions(a, b);
            g.viewDistance(32);
            g.await("B visits", 300, () -> Game.shared(g.regionOf(b), g.structure(structure).get("region")));
            s.ticks(100);
            String region = g.regionOf(a);
            double[] atB = g.entity(b).pos();
            g.summonItem("loose", new double[] {atB[0], atB[1] + 2, atB[2] + 9});
            double[] box = g.structure(structure).numbers("anchor", 3);
            g.summonItem("deck", new double[] {box[0], box[1] + 2, box[2]});
            s.ticks(20);
            double[] loose = g.stateOfThing("loose", region);
            double[] deck = g.thing("deck").pos();
            g.viewDistance(2);
            g.await("B leaves", 300, () -> !g.regionOf(b).equals(region));
            s.ticks(60);
            assertEquals(region, g.structure(structure).get("region"), "the structure's side stays");
            assertArrayEquals(Space.pos(loose), Space.pos(g.stateOfThing("loose", g.regionOf(b))), 0.01,
                    "moved with the craft beside it");
            assertArrayEquals(deck, g.thing("deck").pos(), 1e-3, "what is at the structure stays");
            assertOnce(g.save(), List.of("loose", "deck"));
        }
    }
}
