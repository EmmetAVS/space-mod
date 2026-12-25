package assy01.client;

import assy01.CraftEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;

/** Draws every craft the client knows of, solid layers after entities and glass after the world's. */
final class CraftDrawing {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<CraftEntity, CraftMesh> MESHES = new HashMap<>();

    static void forget(CraftEntity craft) {
        CraftMesh mesh = MESHES.remove(craft);
        if (mesh != null) {
            mesh.close();
        }
    }

    static void forgetAll() {
        MESHES.values().forEach(CraftMesh::close);
        MESHES.clear();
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
            if (!(entity instanceof CraftEntity craft) || craft.look().cells().isEmpty()
                    || !event.getFrustum().isVisible(craft.getBoundingBoxForCulling())) {
                continue;
            }
            CraftMesh mesh = MESHES.computeIfAbsent(craft, c -> {
                CraftMesh built = new CraftMesh(c.look(), level);
                LOG.info("ASSY01_METRIC mesh_build_ms={} craft={} blocks={}", built.buildNanos / 1e6, c.craft(),
                        c.look().cells().size());
                return built;
            });
            Vec3 at = craft.getPosition(partialTick).subtract(camera);
            Vector3f middle = craft.look().middle();
            Matrix4f place = new Matrix4f().translate((float) at.x, (float) at.y, (float) at.z)
                    .rotate(craft.drawnAttitude(partialTick)).translate(-middle.x, -middle.y, -middle.z);
            mesh.draw(new Matrix4f(event.getModelViewMatrix()).mul(place), event.getProjectionMatrix(), translucent);
            if (!translucent) {
                entities(mesh, place, partialTick);
            }
        }
    }

    /** The blocks the game draws through their block entity, drawn by the game's own renderers. */
    private static void entities(CraftMesh mesh, Matrix4f place, float partialTick) {
        var dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        // The event's pose stack is the camera's alone; the model-view matrix is applied by the game.
        PoseStack pose = new PoseStack();
        pose.mulPose(place);
        for (BlockEntity entity : mesh.entities) {
            BlockPos local = CraftMesh.local(entity);
            BlockEntityRenderer<BlockEntity> renderer = dispatcher.getRenderer(entity);
            pose.pushPose();
            pose.translate(local.getX(), local.getY(), local.getZ());
            renderer.render(entity, partialTick, pose, buffers, LightTexture.FULL_SKY, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        buffers.endBatch();
    }

    private CraftDrawing() {}
}
