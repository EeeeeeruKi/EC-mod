package io.github.eeeeeeruki.moreae2block.menu;

import java.util.function.IntConsumer;
import java.util.function.IntUnaryOperator;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 入れた物がその場で消えるスロット。中身は常に空に見える。 */
public class VoidSlot extends Slot {
    private final IntUnaryOperator acceptable;
    private final IntConsumer consume;

    /**
     * @param acceptable 入れたい個数 → 受け取れる個数
     * @param consume    実際に入った個数を受け取る処理（クライアントでは何もしない）
     */
    public VoidSlot(int x, int y, IntUnaryOperator acceptable, IntConsumer consume) {
        super(new SimpleContainer(1), 0, x, y);
        this.acceptable = acceptable;
        this.consume = consume;
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        return !stack.isEmpty() && acceptable.applyAsInt(1) > 0;
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        return Math.max(0, acceptable.applyAsInt(stack.getMaxStackSize()));
    }

    @Override
    public void set(ItemStack stack) {
        if (!stack.isEmpty()) {
            consume.accept(stack.getCount());
        }
    }

    @Override
    public ItemStack getItem() {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean hasItem() {
        return false;
    }

    @Override
    public ItemStack remove(int amount) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean mayPickup(Player player) {
        return false;
    }
}
