package spacemod.clock;

import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import spacemod.SpaceMod;

/** Read-only command {@code /spacemod clock}. */
@EventBusSubscriber(modid = SpaceMod.MOD_ID)
public final class ClockCommands {
    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(SpaceMod.MOD_ID)
                .then(Commands.literal("clock")
                        .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(context -> {
                            long micros = WorldClock.of(context.getSource().getServer()).micros();
                            String report = describe(micros);
                            context.getSource().sendSuccess(() -> Component.literal(report), false);
                            return 1;
                        })));
    }

    /** Exact: formatted from the integer, never through a {@code double}. */
    public static String describe(long micros) {
        String fraction = Long.toString(1_000_000 + micros % 1_000_000).substring(1);
        return "Universe time: " + micros + " µs (" + micros / 1_000_000 + "." + fraction + " s)";
    }

    private ClockCommands() {}
}
