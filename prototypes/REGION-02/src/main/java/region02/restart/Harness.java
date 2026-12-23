package region02.restart;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.ChunkEntities;
import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import region02.HaltPoint;
import region02.RegionManager;
import region02.Registry;
import region02.Transfer;
import spacemod.craft.CraftEntity;
import spacemod.space.SpaceDimension;

/**
 * The server's side of tools/restarts.py. With {@code region02.case=procedure:kind:step:mode} it
 * sets the case up, runs the transfer and stops as the mode says. With {@code region02.verify} it
 * checks, on the next start, what recovery made of it. {@code region02.caseOut} is the result file.
 */
@EventBusSubscriber(modid = spacemod.SpaceMod.MOD_ID)
public final class Harness {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String CASE = System.getProperty("region02.case");
    private static final boolean VERIFY = Boolean.getBoolean("region02.verify");
    private static final TicketType<ChunkPos> TICKET =
            TicketType.create("region02_harness", java.util.Comparator.comparingLong(ChunkPos::toLong), 100);
    private static final int BUILD_AT = 20;
    private static final int SEAT_AT = 60;
    private static final int RELEASE_AT = 160;

    private static final List<FakePlayers.Joined> players = new ArrayList<>();
    private static RestartCase setUp;
    private static Registry expected;
    private static int ticks;
    private static int settled;
    private static boolean stopRequested;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void starting(ServerStartingEvent event) {
        ticks = 0;
        if (VERIFY) {
            // Read before recovery changes anything.
            expected = Registry.load(RegionManager.file(event.getServer())).expected();
            RegionManager.of(event.getServer()).hold(true);
        }
    }

    // After the manager has placed what did not tick, and before the clock advances (LOWEST).
    @SubscribeEvent(priority = EventPriority.LOW)
    static void tick(ServerTickEvent.Post event) {
        if (CASE == null && !VERIFY) {
            return;
        }
        MinecraftServer server = event.getServer();
        ticks++;
        players.forEach(FakePlayers::answer);
        try {
            if (VERIFY) {
                verify(server);
            } else {
                run(server);
            }
        } catch (RuntimeException e) {
            LOG.error("REGION-02 restart case failed", e);
            write("error=" + e);
            server.halt(false);
        }
    }

    private static void run(MinecraftServer server) {
        RegionManager manager = RegionManager.of(server);
        String[] parts = CASE.split(":");
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        space.resetEmptyTime();
        if (ticks == BUILD_AT) {
            setUp = RestartCase.build(manager, parts[0], parts[1]);
        } else if (ticks == SEAT_AT) {
            for (String name : RestartCase.PLAYERS) {
                players.add(FakePlayers.join(server, FakePlayers.profile(name)));
            }
            setUp.seat(manager, players.stream().map(FakePlayers.Joined::player).toList());
        } else if (ticks == RELEASE_AT) {
            String mode = parts[3];
            if (!mode.equals("orderly")) {
                // "Nothing saved since the set-up": the game's data as it is now, all of it on disk.
                server.saveEverything(true, true, true);
            }
            if (parts[2].equals("NONE")) {
                stopRequested = true;
            } else {
                manager.haltAt(HaltPoint.parse(CASE, (point, transfer) -> stop(server, mode, transfer)));
            }
            setUp.release(manager);
        } else if (stopRequested && ticks == RELEASE_AT + 3) {
            manager.freeze();
            stop(server, parts[3], null);
        } else if (ticks > RELEASE_AT + 100) {
            write("error=the halt point was never reached: " + manager.describe().replace('\n', ' '));
            server.halt(false);
        }
    }

    /** Ends the server as the mode says, with the disk in the state the mode names. */
    private static void stop(MinecraftServer server, String mode, Transfer transfer) {
        LOG.info("REGION-02 restart case stopping: {}", mode);
        switch (mode) {
            case "orderly" -> server.halt(false);
            case "abrupt" -> Runtime.getRuntime().halt(17);
            case "abrupt-flushed", "records-behind" -> {
                server.saveEverything(true, true, true);
                Runtime.getRuntime().halt(17);
            }
            case "destination-only", "source-only" -> {
                storeChunks(server.getLevel(SpaceDimension.KEY), mode.equals("destination-only"));
                Runtime.getRuntime().halt(17);
            }
            default -> throw new IllegalArgumentException("unknown mode: " + mode);
        }
    }

    /**
     * Writes the entities of only some of the chunks a craft has been in since the save: those it is in
     * now (the destination's), or those it has left (the source's). The others keep what they had.
     */
    @SuppressWarnings("unchecked")
    private static void storeChunks(ServerLevel space, boolean destination) {
        try {
            Field manager = ServerLevel.class.getDeclaredField("entityManager");
            manager.setAccessible(true);
            Field storage = PersistentEntitySectionManager.class.getDeclaredField("permanentStorage");
            storage.setAccessible(true);
            EntityPersistentStorage<Entity> entities =
                    (EntityPersistentStorage<Entity>) storage.get(manager.get(space));
            List<ChunkPos> current = setUp.craft().stream().filter(c -> !c.isRemoved())
                    .map(CraftEntity::chunkPosition).distinct().toList();
            List<ChunkPos> chosen = destination ? current
                    : RegionManager.of(space.getServer()).registry().craft().values().stream()
                            .flatMap(r -> r.places().stream()).distinct().map(ChunkPos::new)
                            .filter(c -> !current.contains(c)).toList();
            for (ChunkPos chunk : chosen) {
                List<Entity> inChunk = new ArrayList<>(setUp.craft().stream()
                        .filter(c -> !c.isRemoved() && c.chunkPosition().equals(chunk)).toList());
                entities.storeEntities(new ChunkEntities<>(chunk, inChunk));
            }
            entities.flush(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void verify(MinecraftServer server) {
        RegionManager manager = RegionManager.of(server);
        ServerLevel space = server.getLevel(SpaceDimension.KEY);
        space.resetEmptyTime();
        // Anywhere a copy of a craft could be.
        for (ChunkPos chunk : Invariant.places(expected)) {
            space.getChunkSource().addRegionTicket(TICKET, chunk, 1, chunk);
        }
        if (!manager.recovery().done()) {
            if (ticks > 1200) {
                throw new IllegalStateException("recovery did not finish");
            }
            return;
        }
        if (players.isEmpty()) {
            for (String name : RestartCase.PLAYERS) {
                players.add(FakePlayers.join(server, FakePlayers.profile(name)));
            }
            return;
        }
        if (!manager.occupants().settled() && ticks < 1200) {
            return;
        }
        if (++settled == 40) {
            List<ServerPlayer> joined = players.stream().map(FakePlayers.Joined::player).toList();
            Map<String, String> result = Invariant.check(manager, expected, joined);
            StringBuilder out = new StringBuilder();
            result.forEach((part, wrong) -> out.append(part).append('=').append(wrong.replace('\n', ' '))
                    .append('\n'));
            manager.recovery().report().ifPresentOrElse(
                    r -> out.append("rolled_forward=").append(String.join(" | ", r.rolledForward()))
                            .append("\ncopies_removed=").append(r.copiesRemoved()).append("\nremade=")
                            .append(r.remade()).append('\n'),
                    () -> out.append("rolled_forward=\ncopies_removed=0\nremade=0\n"));
            out.append("seated=").append(expected.seats().size()).append("\nfloaters=")
                    .append(expected.floating().size()).append("\nregions=").append(expected.regions().size())
                    .append('\n');
            write(out.toString());
            server.halt(false);
        }
    }

    private static void write(String text) {
        try {
            Path file = Path.of(System.getProperty("region02.caseOut", "region02-case.txt"));
            Files.writeString(file, text);
        } catch (IOException e) {
            LOG.error("Could not write the case's result", e);
        }
    }

    private Harness() {}
}
