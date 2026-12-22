package io.github.eeeeeeruki.moreae2block.menu;

import io.github.eeeeeeruki.moreae2block.MabConfig;
import io.github.eeeeeeruki.moreae2block.MoreAe2Block;
import io.github.eeeeeeruki.moreae2block.block.FeCondenserBlockEntity;
import io.github.eeeeeeruki.moreae2block.util.MatterAcceptor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

public class FeCondenserMenu extends SyncedMenu {
    public static final int BUTTON_VOID_OVERFLOW = 0;
    public static final int BUTTON_AUTO_OUTPUT = 1;

    private static final int SLOT_VOID = 0;
    private static final int SLOT_COMPONENT = 1;

    private final FeCondenserBlockEntity be;

    public static FeCondenserMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        return new FeCondenserMenu(id, inventory, null);
    }

    public FeCondenserMenu(int id, Inventory inventory, FeCondenserBlockEntity be) {
        super(MoreAe2Block.FE_CONDENSER_MENU.get(), id, be, 4);
        this.be = be;

        addSlot(new VoidSlot(26, 35, this::acceptableItems, count -> {
            if (be != null) {
                be.accept(count * MatterAcceptor.UNIT);
            }
        }));
        IItemHandler component = be != null ? be.component() : new ItemStackHandler(1);
        addSlot(new SlotItemHandler(component, 0, 116, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return FeCondenserBlockEntity.componentBytes(stack) > 0;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public int getMaxStackSize(ItemStack stack) {
                return 1;
            }
        });
        addPlayerSlots(inventory, 94);
        syncValues();
    }

    private int acceptableItems(int count) {
        if (be != null) {
            return be.acceptableItems(count);
        }
        if (voidOverflow()) {
            return count;
        }
        // クライアントは同期された値からの見積もり。ずれてもサーバーが直す
        long space = (long) capacity() - energy();
        return (int) Math.max(0, Math.min(count, space / MabConfig.FE_PER_ITEM.get()));
    }

    @Override
    protected int serverValue(int index) {
        return switch (index) {
            case 0 -> be.energy();
            case 1 -> be.capacity();
            case 2 -> be.voidOverflow() ? 1 : 0;
            default -> be.autoOutput() ? 1 : 0;
        };
    }

    public int energy() {
        return value(0);
    }

    public int capacity() {
        return value(1);
    }

    public boolean voidOverflow() {
        return value(2) != 0;
    }

    public boolean autoOutput() {
        return value(3) != 0;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (be == null) {
            return false;
        }
        switch (button) {
            case BUTTON_VOID_OVERFLOW -> be.toggleVoidOverflow();
            case BUTTON_AUTO_OUTPUT -> be.toggleAutoOutput();
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        // コンポーネントは専用スロットを優先し、埋まっている時はうっかり消さないように動かさない
        boolean isComponent = FeCondenserBlockEntity.componentBytes(slots.get(index).getItem()) > 0;
        return quickMove(player, index, 2, isComponent ? SLOT_COMPONENT : SLOT_VOID);
    }
}
