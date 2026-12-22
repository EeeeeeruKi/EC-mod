package io.github.eeeeeeruki.moreae2block.menu;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.Container;

/** int の値をそのまま同期できるメニュー（標準の ContainerData は16ビットまでなので2つに分けて送る）。 */
public abstract class SyncedMenu extends AbstractContainerMenu {
    /** クライアントでは null */
    private final BlockEntity blockEntity;
    private final int[] clientValues;

    protected SyncedMenu(MenuType<?> type, int id, BlockEntity blockEntity, int valueCount) {
        super(type, id);
        this.blockEntity = blockEntity;
        this.clientValues = new int[valueCount];
    }

    protected abstract int serverValue(int index);

    protected final int value(int index) {
        return blockEntity == null ? clientValues[index] : serverValue(index);
    }

    /** サブクラスのコンストラクタの最後に呼ぶ。 */
    protected final void syncValues() {
        addDataSlots(new ContainerData() {
            @Override
            public int get(int i) {
                int v = value(i / 2);
                return i % 2 == 0 ? v & 0xFFFF : v >>> 16;
            }

            @Override
            public void set(int i, int part) {
                int old = clientValues[i / 2];
                clientValues[i / 2] = i % 2 == 0
                        ? (old & 0xFFFF0000) | (part & 0xFFFF)
                        : (old & 0xFFFF) | (part << 16);
            }

            @Override
            public int getCount() {
                return clientValues.length * 2;
            }
        });
    }

    protected final void addPlayerSlots(Inventory inventory, int top) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, top + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18, top + 58));
        }
    }

    /** machineSlots 番目からがプレイヤーのスロット。 */
    protected final ItemStack quickMove(Player player, int index, int machineSlots, int target) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        boolean moved = index < machineSlots
                ? moveItemStackTo(stack, machineSlots, slots.size(), true)
                : moveItemStackTo(stack, target, target + 1, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        return blockEntity == null || Container.stillValidBlockEntity(blockEntity, player);
    }
}
