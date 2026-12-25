package assy01.client;

import assy01.CraftLook;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.slf4j.Logger;

/**
 * A craft's geometry, after VEH-01's: one vertex buffer per chunk render layer, built once, and stand-in
 * block entities for the blocks whose look depends on theirs. Models are asked as the game's chunk builder
 * asks them, with their model data. Liquids are not drawn.
 */
final class CraftMesh implements AutoCloseable {
    private static final Logger LOG = LogUtils.getLogger();
    /** Stand-ins are placed above the world, where nothing is beside them and the sky lights them. */
    private static final int ABOVE = 1000;

    private final Map<RenderType, VertexBuffer> buffers = new LinkedHashMap<>();
    final List<BlockEntity> entities = new ArrayList<>();
    final long buildNanos;

    CraftMesh(CraftLook look, ClientLevel level) {
        long began = System.nanoTime();
        View view = new View(look, level);
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        RandomSource random = RandomSource.create();
        Map<RenderType, ByteBufferBuilder> memory = new LinkedHashMap<>();
        Map<RenderType, BufferBuilder> builders = new LinkedHashMap<>();
        PoseStack pose = new PoseStack();
        // All before any model is asked: a model may look at its neighbours.
        look.cells().forEach(cell -> standIn(cell, level, view));
        for (CraftLook.Cell cell : look.cells()) {
            BlockState state = cell.state();
            BlockPos pos = cell.local();
            if (state.getRenderShape() != RenderShape.MODEL) {
                continue;
            }
            BakedModel model = dispatcher.getBlockModel(state);
            long seed = state.getSeed(pos);
            ModelData data = modelData(model, view, pos, state);
            random.setSeed(seed);
            for (RenderType type : model.getRenderTypes(state, random, data)) {
                BufferBuilder builder = builders.computeIfAbsent(type, t -> new BufferBuilder(
                        memory.computeIfAbsent(t, unused -> new ByteBufferBuilder(t.bufferSize())),
                        VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK));
                pose.pushPose();
                pose.translate(pos.getX(), pos.getY(), pos.getZ());
                random.setSeed(seed);
                dispatcher.renderBatched(state, pos, view, pose, builder, true, random, data, type);
                pose.popPose();
            }
        }
        builders.forEach((type, builder) -> {
            MeshData mesh = builder.build();
            if (mesh != null) {
                VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind();
                buffer.upload(mesh);
                buffers.put(type, buffer);
            }
        });
        VertexBuffer.unbind();
        memory.values().forEach(ByteBufferBuilder::close);
        buildNanos = System.nanoTime() - began;
    }

    private void standIn(CraftLook.Cell cell, ClientLevel level, View view) {
        BlockEntity entity = CraftLook.standIn(cell, cell.local().above(ABOVE), level.registryAccess());
        if (entity == null) {
            return;
        }
        view.standIns.put(cell.local(), entity);
        // Only vanilla's are drawn by their own renderers: a mod's may expect a block in the world.
        if (BuiltInRegistries.BLOCK.getKey(cell.state().getBlock()).getNamespace().equals("minecraft")
                && Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity) != null) {
            entity.setLevel(level);
            entities.add(entity);
        }
    }

    private static ModelData modelData(BakedModel model, View view, BlockPos pos, BlockState state) {
        try {
            BlockEntity entity = view.getBlockEntity(pos);
            return model.getModelData(view, pos, state, entity == null ? ModelData.EMPTY : entity.getModelData());
        } catch (RuntimeException e) {
            LOG.warn("cannot ask the model of {} what to draw", state, e);
            return ModelData.EMPTY;
        }
    }

    /** Where a stand-in is in the craft. */
    static BlockPos local(BlockEntity entity) {
        return entity.getBlockPos().below(ABOVE);
    }

    /** Draws the layers that are (or are not) translucent with the given model-view matrix. */
    void draw(Matrix4f modelView, Matrix4f projection, boolean translucent) {
        for (Map.Entry<RenderType, VertexBuffer> entry : buffers.entrySet()) {
            RenderType type = entry.getKey();
            if ((type == RenderType.translucent()) != translucent) {
                continue;
            }
            type.setupRenderState();
            ShaderInstance shader = RenderSystem.getShader();
            if (shader != null) {
                if (shader.CHUNK_OFFSET != null) {
                    shader.CHUNK_OFFSET.set(0.0F, 0.0F, 0.0F);
                }
                entry.getValue().bind();
                entry.getValue().drawWithShader(modelView, projection, shader);
                VertexBuffer.unbind();
            }
            type.clearRenderState();
        }
    }

    @Override
    public void close() {
        buffers.values().forEach(VertexBuffer::close);
        buffers.clear();
    }

    /** The craft's blocks as a little world of their own, in full sky light. */
    private static final class View implements BlockAndTintGetter {
        private final Map<BlockPos, BlockState> states = new HashMap<>();
        private final Map<BlockPos, BlockEntity> standIns = new HashMap<>();
        private final ClientLevel level;
        private final Biome biome;

        View(CraftLook look, ClientLevel level) {
            look.cells().forEach(cell -> states.put(cell.local(), cell.state()));
            this.level = level;
            biome = level.registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        }

        @Override
        public float getShade(Direction direction, boolean shade) {
            return level.getShade(direction, shade);
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return level.getLightEngine();
        }

        @Override
        public int getBrightness(LightLayer layer, BlockPos pos) {
            return layer == LightLayer.SKY ? 15 : 0;
        }

        @Override
        public int getRawBrightness(BlockPos pos, int amount) {
            return 15 - amount;
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            return resolver.getColor(biome, pos.getX(), pos.getZ());
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return standIns.get(pos);
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return states.getOrDefault(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight() {
            return 256;
        }

        @Override
        public int getMinBuildHeight() {
            return 0;
        }
    }
}
