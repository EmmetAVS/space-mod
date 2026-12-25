package assy01;

import com.mojang.serialization.Codec;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Prototype code for roadmap node ASSY-01: evidence for a report, not part of the product. */
@Mod(Assy01.MOD_ID)
public final class Assy01 {
    public static final String MOD_ID = "assy01";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);

    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    public static final Supplier<EntityType<CraftEntity>> CRAFT = ENTITIES.register("craft",
            () -> EntityType.Builder.<CraftEntity>of(CraftEntity::new, MobCategory.MISC).noSave().noSummon()
                    .sized(1, 1).clientTrackingRange(16).updateInterval(1).build("craft"));

    public static final Supplier<Block> MACHINE =
            BLOCKS.register("machine", () -> new TestMachine(BlockBehaviour.Properties.of()));
    public static final Supplier<BlockEntityType<TestMachine.Entity>> MACHINE_ENTITY = BLOCK_ENTITIES.register("machine",
            () -> BlockEntityType.Builder.of(TestMachine.Entity::new, MACHINE.get()).build(null));
    /** The operations whose effect on this chunk's blocks the chunk already contains. */
    public static final Supplier<AttachmentType<List<String>>> STAMPS = ATTACHMENTS.register("stamps",
            () -> AttachmentType.<List<String>>builder(() -> List.of()).serialize(Codec.STRING.listOf()).build());

    public Assy01(IEventBus modBus) {
        BLOCKS.register(modBus);
        ENTITIES.register(modBus);
        Server.register();
        BLOCK_ENTITIES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener((RegisterCapabilitiesEvent event) -> {
            event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MACHINE_ENTITY.get(), (e, side) -> e.items);
            event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, MACHINE_ENTITY.get(), (e, side) -> e.fluid);
            event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, MACHINE_ENTITY.get(), (e, side) -> e.energy);
        });
    }
}
