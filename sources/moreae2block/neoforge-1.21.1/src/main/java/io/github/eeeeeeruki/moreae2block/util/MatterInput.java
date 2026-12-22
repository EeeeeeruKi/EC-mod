package io.github.eeeeeeruki.moreae2block.util;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/** {@link MatterAcceptor} をアイテム・液体・MEネットワークの搬入口として見せる。中身は常に空。 */
public final class MatterInput {
    private final MatterAcceptor target;
    private final Items items = new Items();
    private final Fluids fluids = new Fluids();
    private final Me me = new Me();

    public MatterInput(MatterAcceptor target) {
        this.target = target;
    }

    public IItemHandler items() {
        return items;
    }

    public IFluidHandler fluids() {
        return fluids;
    }

    public MEStorage me() {
        return me;
    }

    private final class Items implements IItemHandler {
        @Override
        public int getSlots() {
            return 1;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty()) {
                return ItemStack.EMPTY;
            }
            int accepted = target.acceptableItems(stack.getCount());
            if (accepted <= 0) {
                return stack;
            }
            if (!simulate) {
                target.accept(accepted * MatterAcceptor.UNIT);
            }
            return accepted >= stack.getCount()
                    ? ItemStack.EMPTY
                    : stack.copyWithCount(stack.getCount() - accepted);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return true;
        }
    }

    private final class Fluids implements IFluidHandler {
        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return FluidStack.EMPTY;
        }

        @Override
        public int getTankCapacity(int tank) {
            return 1_000_000;
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return true;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            if (resource.isEmpty()) {
                return 0;
            }
            int accepted = (int) target.acceptable(resource.getAmount());
            if (accepted > 0 && action.execute()) {
                target.accept(accepted);
            }
            return Math.max(0, accepted);
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return FluidStack.EMPTY;
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            return FluidStack.EMPTY;
        }
    }

    private final class Me implements MEStorage {
        @Override
        public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
            MEStorage.checkPreconditions(what, amount, mode, source);
            // アイテムは1、液体は1000。ほかのMODのキーも「1単位 = アイテム1個分」として扱う
            long perUnit = Math.max(1, what.getAmountPerUnit());
            long limited = Math.min(amount, MatterAcceptor.MAX_MILLI / MatterAcceptor.UNIT);
            long requested = toMilli(limited, perUnit);
            if (requested <= 0) {
                return 0;
            }
            long milli = target.acceptable(requested);
            long accepted = milli >= requested ? limited : milli * perUnit / MatterAcceptor.UNIT;
            if (accepted <= 0) {
                return 0;
            }
            if (mode == Actionable.MODULATE) {
                target.accept(toMilli(accepted, perUnit));
            }
            return accepted;
        }

        private static long toMilli(long amount, long perUnit) {
            return amount * MatterAcceptor.UNIT / perUnit;
        }

        @Override
        public Component getDescription() {
            return target.matterName();
        }
    }
}
