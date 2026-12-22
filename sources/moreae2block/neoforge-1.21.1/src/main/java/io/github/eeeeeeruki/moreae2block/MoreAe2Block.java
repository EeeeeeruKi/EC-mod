package io.github.eeeeeeruki.moreae2block;

import java.util.function.Supplier;

import appeng.api.AECapabilities;
import io.github.eeeeeeruki.moreae2block.block.FeCondenserBlock;
import io.github.eeeeeeruki.moreae2block.block.FeCondenserBlockEntity;
import io.github.eeeeeeruki.moreae2block.create.CreateCompat;
import io.github.eeeeeeruki.moreae2block.menu.FeCondenserMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(MoreAe2Block.MOD_ID)
public class MoreAe2Block {
    public static final String MOD_ID = "moreae2block";

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public static final DeferredBlock<FeCondenserBlock> FE_CONDENSER =
            BLOCKS.register("fe_condenser", () -> new FeCondenserBlock(machineProperties()));
    public static final DeferredItem<BlockItem> FE_CONDENSER_ITEM = ITEMS.registerSimpleBlockItem(FE_CONDENSER);
    public static final Supplier<BlockEntityType<FeCondenserBlockEntity>> FE_CONDENSER_BE =
            BLOCK_ENTITIES.register("fe_condenser",
                    () -> BlockEntityType.Builder.of(FeCondenserBlockEntity::new, FE_CONDENSER.get()).build(null));
    public static final Supplier<MenuType<FeCondenserMenu>> FE_CONDENSER_MENU =
            MENUS.register("fe_condenser", () -> IMenuTypeExtension.create(FeCondenserMenu::client));

    public static final Supplier<CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.moreae2block"))
            .icon(() -> FE_CONDENSER_ITEM.get().getDefaultInstance())
            .displayItems((params, output) -> ITEMS.getEntries().forEach(item -> output.accept(item.get())))
            .build());

    public MoreAe2Block(IEventBus modBus, ModContainer container) {
        // Create が無い時は CreateCompat に触らない（クラスも読み込まれない）
        if (isCreateLoaded()) {
            CreateCompat.register(modBus);
        }
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        TABS.register(modBus);
        modBus.addListener(MoreAe2Block::registerCapabilities);
        container.registerConfig(ModConfig.Type.COMMON, MabConfig.SPEC);
    }

    public static boolean isCreateLoaded() {
        return ModList.get().isLoaded("create");
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static BlockBehaviour.Properties machineProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(2.2F, 11.0F)
                .requiresCorrectToolForDrops()
                .sound(SoundType.METAL);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        var type = FE_CONDENSER_BE.get();
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, type, (be, side) -> be.input().items());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, type, (be, side) -> be.input().fluids());
        event.registerBlockEntity(AECapabilities.ME_STORAGE, type, (be, side) -> be.input().me());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, type, (be, side) -> be.energyStorage());
    }
}
