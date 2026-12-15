package spacemod.client.craft;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import spacemod.craft.CraftDesign;

/**
 * The design's geometry, built from vanilla block models into one vertex buffer per render layer.
 * Every craft is the same, so there is one mesh, drawn once per craft.
 */
final class CraftMesh implements AutoCloseable {
    private final Map<RenderType, VertexBuffer> buffers = new LinkedHashMap<>();

    CraftMesh(ClientLevel level) {
        View view = new View(level);
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        RandomSource random = RandomSource.create();
        Map<RenderType, ByteBufferBuilder> memory = new LinkedHashMap<>();
        Map<RenderType, BufferBuilder> builders = new LinkedHashMap<>();
        PoseStack pose = new PoseStack();
        for (BlockPos pos : BlockPos.betweenClosed(
                0, 0, 0, CraftDesign.WIDTH - 1, CraftDesign.HEIGHT - 1, CraftDesign.LENGTH - 1)) {
            BlockState state = view.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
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

    private static BlockState block(CraftDesign.Kind kind) {
        // A stair's facing is the side its high half is on: the seat back, towards the tail (north, -z).
        return switch (kind) {
            case AIR -> Blocks.AIR.defaultBlockState();
            case HULL -> Blocks.IRON_BLOCK.defaultBlockState();
            case GLASS -> Blocks.GLASS.defaultBlockState();
            case PILOT_SEAT -> Blocks.CRIMSON_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
            case PASSENGER_SEAT -> Blocks.WARPED_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
        };
    }

    /** The design as a little world of its own, fully lit so that the hull shows in space. */
    private record View(ClientLevel level, Biome biome) implements BlockAndTintGetter {
        View(ClientLevel level) {
            this(level, level.registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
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
            return 15;
        }

        @Override
        public int getRawBrightness(BlockPos pos, int amount) {
            return 15;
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
            return block(CraftDesign.at(pos.getX(), pos.getY(), pos.getZ()));
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public int getHeight() {
            return 16;
        }

        @Override
        public int getMinBuildHeight() {
            return 0;
        }
    }
}
