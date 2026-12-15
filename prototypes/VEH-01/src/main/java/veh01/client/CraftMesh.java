package veh01.client;

import java.util.LinkedHashMap;
import java.util.Map;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import veh01.CraftBlocks;

/** A craft's geometry, built once: one vertex buffer per chunk render layer. */
final class CraftMesh implements AutoCloseable {
    private final Map<RenderType, VertexBuffer> buffers = new LinkedHashMap<>();
    final long buildNanos;

    CraftMesh(CraftBlocks blocks, ClientLevel level) {
        long began = System.nanoTime();
        View view = new View(blocks, level);
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        RandomSource random = RandomSource.create();
        Map<RenderType, ByteBufferBuilder> memory = new LinkedHashMap<>();
        Map<RenderType, BufferBuilder> builders = new LinkedHashMap<>();
        PoseStack pose = new PoseStack();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < blocks.count(); i++) {
            int packed = blocks.packed(i);
            BlockState state = blocks.paletteState(CraftBlocks.index(packed));
            if (state.getRenderShape() != RenderShape.MODEL) {
                continue;
            }
            pos.set(CraftBlocks.x(packed), CraftBlocks.y(packed), CraftBlocks.z(packed));
            BakedModel model = dispatcher.getBlockModel(state);
            long seed = state.getSeed(pos);
            random.setSeed(seed);
            for (RenderType type : model.getRenderTypes(state, random, ModelData.EMPTY)) {
                BufferBuilder builder = builders.computeIfAbsent(type, t -> new BufferBuilder(
                        memory.computeIfAbsent(t, unused -> new ByteBufferBuilder(t.bufferSize())),
                        VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK));
                pose.pushPose();
                pose.translate(pos.getX(), pos.getY(), pos.getZ());
                random.setSeed(seed);
                dispatcher.renderBatched(state, pos, view, pose, builder, true, random, ModelData.EMPTY, type);
                pose.popPose();
            }
        }
        builders.forEach((type, builder) -> {
            MeshData data = builder.build();
            if (data != null) {
                VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind();
                buffer.upload(data);
                buffers.put(type, buffer);
            }
        });
        VertexBuffer.unbind();
        memory.values().forEach(ByteBufferBuilder::close);
        buildNanos = System.nanoTime() - began;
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
        private final CraftBlocks blocks;
        private final ClientLevel level;
        private final Biome biome;

        View(CraftBlocks blocks, ClientLevel level) {
            this.blocks = blocks;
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
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return blocks.state(pos.getX(), pos.getY(), pos.getZ());
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight() {
            return CraftBlocks.MAX_SPAN;
        }

        @Override
        public int getMinBuildHeight() {
            return 0;
        }
    }
}
