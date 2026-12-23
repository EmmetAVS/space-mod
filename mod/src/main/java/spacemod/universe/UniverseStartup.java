package spacemod.universe;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;
import spacemod.SpaceMod;
import spacemod.time.UniverseClock;

/**
 * Checks the saved universe before any level or saved data exists (PERSIST-01 R8 and R10), so that
 * damage either falls back to the previous copy or stops the server with both files untouched.
 * Without this, Minecraft would log an unreadable file and write a fresh one over it.
 */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class UniverseStartup {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String OLD_CLOCK = "spacemod_clock.dat";

    @SubscribeEvent
    static void beforeStart(ServerAboutToStartEvent event) {
        prepare(event.getServer().getWorldPath(LevelResource.ROOT).resolve("data"));
    }

    /**
     * Leaves {@code data} holding either a valid universe file or nothing to read.
     *
     * @throws IllegalStateException if the server must not run; the files are then unchanged
     */
    public static void prepare(Path data) {
        Path file = data.resolve(Universe.NAME + ".dat");
        Path previous = UniverseFile.previous(file);
        Path oldClock = data.resolve(OLD_CLOCK);
        try {
            String damage = null;
            if (Files.exists(file)) {
                try {
                    UniverseFile.read(file);
                    retire(oldClock);
                    return;
                } catch (UniverseFile.Invalid invalid) {
                    if (invalid.laterFormat) {
                        throw refuse(file + ": " + invalid.getMessage(), invalid);
                    }
                    damage = invalid.getMessage();
                }
            }
            if (Files.exists(previous)) {
                long clock;
                try {
                    clock = UniverseFile.read(previous).micros();
                } catch (UniverseFile.Invalid invalid) {
                    throw refuse("Neither " + file + " (" + (damage == null ? "missing" : damage) + ") nor "
                            + previous + " (" + invalid.getMessage() + ") can be used", invalid);
                }
                LOG.warn("{} is {}; loading {} instead, with the clock at {} µs",
                        file, damage == null ? "missing" : "not valid (" + damage + ")", previous, clock);
                if (damage != null) {
                    Files.move(file, corrupted(file));
                }
                UniverseFile.copy(previous, file);
                retire(oldClock);
            } else if (damage != null) {
                throw refuse(file + " (" + damage + ") cannot be used and there is no " + previous, null);
            } else if (Files.exists(oldClock)) {
                Universe migrated = new Universe(UniverseClock.ofMicros(readOldClock(oldClock)));
                UniverseFile.replace(file, UniverseFile.root(migrated));
                retire(oldClock);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not prepare the universe file in " + data, failure);
        }
    }

    private static IllegalStateException refuse(String reason, Throwable cause) {
        LOG.error("Not starting, and changing nothing: {}", reason);
        return new IllegalStateException(reason, cause);
    }

    private static long readOldClock(Path oldClock) {
        try {
            CompoundTag data = UniverseFile.readNbt(oldClock).getCompound("data");
            long micros = data.getLong("micros");
            if (data.getTagType("micros") == Tag.TAG_LONG && micros >= 0 && micros <= Universe.MAX_CLOCK_MICROS) {
                return micros;
            }
        } catch (IOException | RuntimeException unreadable) {
            throw refuse(oldClock + " holds no readable clock value: " + unreadable, unreadable);
        }
        throw refuse(oldClock + " holds no readable clock value from 0 to " + Universe.MAX_CLOCK_MICROS, null);
    }

    private static void retire(Path oldClock) throws IOException {
        if (Files.exists(oldClock)) {
            Files.move(oldClock, oldClock.resolveSibling(OLD_CLOCK + ".migrated"), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Path corrupted(Path file) {
        String stem = file.getFileName() + "_corrupted_"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss"));
        Path to = file.resolveSibling(stem);
        for (int n = 1; Files.exists(to); n++) {
            to = file.resolveSibling(stem + "_" + n);
        }
        return to;
    }

    private UniverseStartup() {}
}
