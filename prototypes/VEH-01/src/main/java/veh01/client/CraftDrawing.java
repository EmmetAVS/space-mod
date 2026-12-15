package veh01.client;

import java.util.HashMap;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Quaternionf;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import veh01.CraftEntity;
import veh01.CraftPose;

/** Draws every craft the client knows of, solid layers after entities and glass after the world's. */
final class CraftDrawing {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<CraftEntity, CraftMesh> MESHES = new HashMap<>();
    /** Frame counter value at which each craft was last drawn. */
    private static final Map<CraftEntity, Long> DRAWN = new HashMap<>();
    private static long frame;

    private CraftDrawing() {}

    static boolean drawnThisFrame(CraftEntity craft) {
        return DRAWN.getOrDefault(craft, -1L) == frame;
    }

    static void endFrame() {
        frame++;
    }

    static void forget(CraftEntity craft) {
        CraftMesh mesh = MESHES.remove(craft);
        if (mesh != null) {
            mesh.close();
        }
        DRAWN.remove(craft);
    }

    static void forgetAll() {
        MESHES.values().forEach(CraftMesh::close);
        MESHES.clear();
        DRAWN.clear();
    }

    static void render(RenderLevelStageEvent event) {
        boolean translucent;
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            translucent = false;
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            translucent = true;
        } else {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 camera = event.getCamera().getPosition();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof CraftEntity craft) || craft.blocks() == null
                    || !event.getFrustum().isVisible(craft.getBoundingBoxForCulling().inflate(2))) {
                continue;
            }
            CraftMesh mesh = MESHES.computeIfAbsent(craft, c -> {
                CraftMesh built = new CraftMesh(c.blocks(), level);
                LOG.info("VEH01_METRIC mesh_build_ms={} craft={} blocks={}",
                        built.buildNanos / 1e6, c.number(), c.blocks().count());
                return built;
            });
            CraftPose pose = craft.pose(partialTick);
            Matrix4f modelView = new Matrix4f(event.getModelViewMatrix())
                    .translate((float) (pose.position().x() - camera.x), (float) (pose.position().y() - camera.y),
                            (float) (pose.position().z() - camera.z))
                    .rotate(new Quaternionf(pose.rotation()))
                    .translate((float) -pose.ref().x(), (float) -pose.ref().y(), (float) -pose.ref().z());
            mesh.draw(modelView, event.getProjectionMatrix(), translucent);
            DRAWN.put(craft, frame);
        }
    }
}
