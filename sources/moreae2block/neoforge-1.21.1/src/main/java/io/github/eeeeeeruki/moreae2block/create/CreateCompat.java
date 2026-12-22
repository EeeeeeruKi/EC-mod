package io.github.eeeeeeruki.moreae2block.create;

import java.util.function.Supplier;

import appeng.api.AECapabilities;
import io.github.eeeeeeruki.moreae2block.MoreAe2Block;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;

/** Create が入っている時だけ読み込まれる。ほかの場所からは isCreateLoaded() を確かめてから呼ぶ。 */
public final class CreateCompat {
    public static final DeferredBlock<RotationConverterBlock> ROTATION_CONVERTER =
            MoreAe2Block.BLOCKS.register("rotation_converter",
                    () -> new RotationConverterBlock(MoreAe2Block.machineProperties().noOcclusion()));
    public static final Supplier<BlockEntityType<RotationConverterBlockEntity>> ROTATION_CONVERTER_BE =
            MoreAe2Block.BLOCK_ENTITIES.register("rotation_converter", () -> BlockEntityType.Builder
                    .of(RotationConverterBlockEntity::new, ROTATION_CONVERTER.get()).build(null));
    public static final Supplier<MenuType<RotationConverterMenu>> ROTATION_CONVERTER_MENU =
            MoreAe2Block.MENUS.register("rotation_converter",
                    () -> IMenuTypeExtension.create(RotationConverterMenu::client));

    public static void register(IEventBus modBus) {
        MoreAe2Block.ITEMS.registerSimpleBlockItem(ROTATION_CONVERTER);
        modBus.addListener(CreateCompat::registerCapabilities);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        var type = ROTATION_CONVERTER_BE.get();
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, type, (be, side) -> be.input().items());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, type, (be, side) -> be.input().fluids());
        event.registerBlockEntity(AECapabilities.ME_STORAGE, type, (be, side) -> be.input().me());
    }

    private CreateCompat() {
    }
}
