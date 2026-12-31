package session.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import session.Messages;
import session.Out;

/** Does in this client what a step asks of a player's {@link session.Hands}, one thing after another. */
final class Doer {
    /** Ticks between looking at something and clicking on it, so that the game has found out what is looked at. */
    private static final int AIM = 3;

    private static final ArrayDeque<Messages.Do> QUEUE = new ArrayDeque<>();
    private static final Map<KeyMapping, Integer> HELD = new HashMap<>();
    private static Messages.Do goal;
    private static int aiming;

    static void add(Messages.Do what) {
        QUEUE.add(what);
    }

    static void clear() {
        QUEUE.clear();
        goal = null;
        aiming = 0;
        HELD.keySet().forEach(key -> down(key, false));
        HELD.clear();
    }

    static void tick(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return;
        }
        HELD.replaceAll((key, left) -> left - 1);
        HELD.entrySet().removeIf(entry -> {
            if (entry.getValue() == 0) {
                down(entry.getKey(), false);
                return true;
            }
            return false;
        });
        while (!QUEUE.isEmpty() && step(minecraft, player, QUEUE.peek())) {
            QUEUE.poll();
        }
        if (goal != null) {
            move(minecraft, player);
        }
    }

    /** Returns true when it is done. */
    private static boolean step(Minecraft minecraft, LocalPlayer player, Messages.Do what) {
        switch (what.what()) {
            case "look" -> turn(player, what.yaw(), what.pitch());
            case "look-at" -> {
                Vec3 at = place(minecraft, what);
                if (at != null) {
                    look(player, at);
                }
            }
            case "key" -> press(minecraft, what.name(), what.ticks());
            case "sneak" -> hold(minecraft.options.keyShift, what.name().equals("on"));
            case "drop" -> player.drop(what.name().equals("all"));
            case "move" -> goal = what;
            case "use", "attack" -> {
                Vec3 at = place(minecraft, what);
                if (at == null) {
                    notDone("there is nothing to " + what.what());
                    return true;
                }
                look(player, at);
                if (++aiming <= AIM) {
                    return false;
                }
                aiming = 0;
                boolean right = switch (minecraft.hitResult) {
                    case BlockHitResult hit when what.block() != null -> hit.getBlockPos().equals(block(what));
                    case EntityHitResult hit when what.block() == null -> hit.getEntity().getId() == what.entity();
                    case null, default -> false;
                };
                if (!right) {
                    notDone(what.what() + ": something else is in the way, or it is out of reach");
                    return true;
                }
                KeyMapping key = what.what().equals("use") ? minecraft.options.keyUse : minecraft.options.keyAttack;
                KeyMapping.click(key.getKey());
            }
            default -> notDone(what.what());
        }
        return true;
    }

    private static BlockPos block(Messages.Do what) {
        return new BlockPos(what.block()[0], what.block()[1], what.block()[2]);
    }

    private static Vec3 place(Minecraft minecraft, Messages.Do what) {
        if (what.block() != null) {
            Vec3 side = Vec3.atLowerCornerOf(Direction.from3DDataValue(what.side()).getNormal());
            return Vec3.atCenterOf(block(what)).add(side.scale(what.what().equals("use") ? 0.499 : 0));
        }
        if (what.place() != null) {
            return new Vec3(what.place()[0], what.place()[1], what.place()[2]);
        }
        Entity entity = minecraft.level.getEntity(what.entity());
        return entity == null ? null : entity.getBoundingBox().getCenter();
    }

    static void look(LocalPlayer player, Vec3 at) {
        Vec3 way = at.subtract(player.getEyePosition(1));
        if (way.lengthSqr() > 1e-9) {
            Vec3 look = FrameRecorder.addOn().look(player, way.normalize(), 1);
            turn(player, (float) Math.toDegrees(Math.atan2(-look.x, look.z)),
                    (float) Math.toDegrees(-Math.asin(Math.clamp(look.y, -1, 1))));
        }
    }

    static void turn(LocalPlayer player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
        player.setYHeadRot(yaw);
    }

    private static void press(Minecraft minecraft, String name, int ticks) {
        for (KeyMapping mapping : minecraft.options.keyMappings) {
            if (mapping.getName().equals(name)) {
                if (mapping.isUnbound()) {
                    notDone(name + " is bound to no key");
                    return;
                }
                down(mapping, true);
                HELD.put(mapping, Math.max(1, ticks));
                return;
            }
        }
        notDone("there is no key " + name);
    }

    private static void hold(KeyMapping mapping, boolean on) {
        down(mapping, on);
        if (on) {
            HELD.put(mapping, Integer.MAX_VALUE);
        } else {
            HELD.remove(mapping);
        }
    }

    /** The way a real key press goes, so that a mod that listens to the keyboard itself hears it too. */
    private static void down(KeyMapping mapping, boolean on) {
        Minecraft minecraft = Minecraft.getInstance();
        InputConstants.Key key = mapping.getKey();
        if (key.getType() == InputConstants.Type.KEYSYM) {
            minecraft.keyboardHandler.keyPress(minecraft.getWindow().getWindow(), key.getValue(),
                    GLFW.glfwGetKeyScancode(key.getValue()), on ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, 0);
        } else {
            KeyMapping.set(key, on);
            if (on) {
                KeyMapping.click(key);
            }
        }
    }

    private static void move(Minecraft minecraft, LocalPlayer player) {
        Vec3 at = goal.place() != null ? place(minecraft, goal) : feet(minecraft);
        var options = minecraft.options;
        if (at == null) {
            notDone("what to go to is not there");
        }
        Vec3 way = at == null ? Vec3.ZERO : at.subtract(player.position());
        boolean flying = player.getAbilities().flying;
        double level = Math.hypot(way.x, way.z);
        boolean there = level < 0.7 && (!flying || Math.abs(way.y) < 0.7);
        if (!there && level > 0.7) {
            turn(player, (float) Math.toDegrees(Math.atan2(-way.x, way.z)), player.getXRot());
        }
        KeyMapping.set(options.keyUp.getKey(), !there && level > 0.7);
        KeyMapping.set(options.keyJump.getKey(), !there && (flying ? way.y > 0.7 : player.horizontalCollision));
        KeyMapping.set(options.keyShift.getKey(), !there && flying && way.y < -0.7);
        if (there) {
            goal = null;
        }
    }

    private static Vec3 feet(Minecraft minecraft) {
        Entity entity = minecraft.level.getEntity(goal.entity());
        return entity == null ? null : entity.position();
    }

    private static void notDone(String what) {
        Out.event("not-done", "who", FrameRecorder.PLAYER, "text", what);
    }

    private Doer() {}
}
