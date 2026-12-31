package spacetest;

import java.util.Map;
import net.minecraft.server.MinecraftServer;
import session.SimulatedPlayer;
import spacemod.craft.CraftEntity;
import spacemod.craft.PilotInput;

/** A simulated player who can fly: what this mod's client sends for the pilot's keys. */
final class SpacePlayer extends SimulatedPlayer {
    private static final Map<String, Integer> STEERING = Map.of(
            "pitch_up", PilotInput.PITCH_UP, "pitch_down", PilotInput.PITCH_DOWN, "yaw_left", PilotInput.YAW_LEFT,
            "yaw_right", PilotInput.YAW_RIGHT, "roll_left", PilotInput.ROLL_LEFT, "roll_right", PilotInput.ROLL_RIGHT);

    private int steering;

    SpacePlayer(MinecraftServer server, String name) {
        super(server, name);
    }

    @Override
    protected void tick() {
        super.tick();
        if (!pilots()) {
            steering = 0;
        } else {
            send(0, false);
        }
    }

    private boolean pilots() {
        return player.getVehicle() instanceof CraftEntity craft && craft.seatOf(player) == 0;
    }

    private void send(int throttle, boolean engine) {
        if (player.getVehicle() instanceof CraftEntity craft) {
            new PilotInput(craft.getId(), steering, throttle, engine).handle(player);
        }
    }

    @Override
    protected boolean press(String key, boolean down) {
        if (!key.startsWith("key.spacemod.")) {
            return super.press(key, down);
        }
        String name = key.substring("key.spacemod.".length());
        if (!pilots()) {
            return false;
        }
        Integer way = STEERING.get(name);
        if (way != null) {
            steering = down ? steering | way : steering & ~way;
            return true;
        }
        int throttle = name.equals("throttle_up") ? 1 : name.equals("throttle_down") ? -1 : 0;
        if (throttle == 0 && !name.equals("engine")) {
            return false;
        }
        if (down) {
            send(throttle, name.equals("engine"));
        }
        return true;
    }
}
