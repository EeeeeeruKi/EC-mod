package io.github.eeeeeeruki.moreae2block.block;

import java.util.EnumMap;
import java.util.Map;

import appeng.api.implementations.items.IStorageComponent;
import io.github.eeeeeeruki.moreae2block.MabConfig;
import io.github.eeeeeeruki.moreae2block.MoreAe2Block;
import io.github.eeeeeeruki.moreae2block.menu.FeCondenserMenu;
import io.github.eeeeeeruki.moreae2block.util.MatterAcceptor;
import io.github.eeeeeeruki.moreae2block.util.MatterInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.ItemStackHandler;

/** 入れた物質をFEに変えて貯める。容量はストレージコンポーネントで決まる。 */
public class FeCondenserBlockEntity extends BlockEntity implements MatterAcceptor, MenuProvider {
    private final MatterInput input = new MatterInput(this);
    private final Energy energyStorage = new Energy();
    private final Map<Direction, BlockCapabilityCache<IEnergyStorage, Direction>> neighbours =
            new EnumMap<>(Direction.class);

    private final ItemStackHandler component = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return componentBytes(stack) > 0;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        protected void onContentsChanged(int slot) {
            changed();
        }
    };

    /** FEの1000倍で持つ（液体を少しずつ入れても端数が消えないように） */
    private long milliEnergy;
    private boolean voidOverflow;
    private boolean autoOutput = true;
    private int lastSignal = -1;

    public FeCondenserBlockEntity(BlockPos pos, BlockState state) {
        super(MoreAe2Block.FE_CONDENSER_BE.get(), pos, state);
    }

    public static int componentBytes(ItemStack stack) {
        return stack.getItem() instanceof IStorageComponent c && c.isStorageComponent(stack) ? c.getBytes(stack) : 0;
    }

    // ---- 物質 → FE ----

    @Override
    public long acceptable(long requested) {
        long limited = Math.min(requested, MAX_MILLI);
        if (limited <= 0 || voidOverflow) {
            return Math.max(0, limited);
        }
        long space = milliCapacity() - milliEnergy;
        return space <= 0 ? 0 : Math.min(limited, space / MabConfig.FE_PER_ITEM.get());
    }

    @Override
    public void accept(long milli) {
        long capacity = milliCapacity();
        if (milliEnergy < capacity) {
            milliEnergy = Math.min(capacity, milliEnergy + milli * MabConfig.FE_PER_ITEM.get());
            changed();
        }
    }

    @Override
    public Component matterName() {
        return getBlockState().getBlock().getName();
    }

    // ---- 状態 ----

    public MatterInput input() {
        return input;
    }

    public IEnergyStorage energyStorage() {
        return energyStorage;
    }

    public ItemStackHandler component() {
        return component;
    }

    public int energy() {
        return (int) Math.min(Integer.MAX_VALUE, milliEnergy / UNIT);
    }

    public int capacity() {
        long fe = (long) componentBytes(component.getStackInSlot(0)) * MabConfig.FE_PER_COMPONENT_BYTE.get();
        return (int) Math.min(Integer.MAX_VALUE, fe);
    }

    private long milliCapacity() {
        return capacity() * UNIT;
    }

    public boolean voidOverflow() {
        return voidOverflow;
    }

    public boolean autoOutput() {
        return autoOutput;
    }

    public void toggleVoidOverflow() {
        voidOverflow = !voidOverflow;
        changed();
    }

    public void toggleAutoOutput() {
        autoOutput = !autoOutput;
        changed();
    }

    public int redstoneSignal() {
        int capacity = capacity();
        int energy = energy();
        if (energy <= 0) {
            return 0;
        }
        return capacity <= 0 ? 15 : 1 + (int) Math.min(14, 14L * energy / capacity);
    }

    /** 毎tick変わる値なので、隣への更新は信号の強さが変わった時だけにする。 */
    private void changed() {
        if (level != null) {
            level.blockEntityChanged(worldPosition);
        }
    }

    // ---- 送り出し ----

    public void serverTick() {
        if (autoOutput && milliEnergy >= UNIT) {
            for (Direction side : Direction.values()) {
                if (milliEnergy < UNIT) {
                    break;
                }
                IEnergyStorage target = neighbour(side);
                if (target != null && target.canReceive()) {
                    int offer = Math.min(energy(), MabConfig.MAX_OUTPUT_PER_SIDE.get());
                    // 送り先が受け取り中にこちらから引き出しても増えないように、先に減らして余りを戻す
                    milliEnergy -= offer * UNIT;
                    int sent = Mth.clamp(target.receiveEnergy(offer, false), 0, offer);
                    milliEnergy += (offer - sent) * UNIT;
                    if (sent > 0) {
                        changed();
                    }
                }
            }
        }
        int signal = redstoneSignal();
        if (signal != lastSignal) {
            lastSignal = signal;
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
    }

    private IEnergyStorage neighbour(Direction side) {
        return neighbours.computeIfAbsent(side, d -> BlockCapabilityCache.create(
                Capabilities.EnergyStorage.BLOCK, (ServerLevel) level, worldPosition.relative(d), d.getOpposite()))
                .getCapability();
    }

    private final class Energy implements IEnergyStorage {
        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            return 0;
        }

        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            int taken = Math.min(Math.min(toExtract, energy()), MabConfig.MAX_OUTPUT_PER_SIDE.get());
            if (taken <= 0) {
                return 0;
            }
            if (!simulate) {
                milliEnergy -= taken * UNIT;
                changed();
            }
            return taken;
        }

        @Override
        public int getEnergyStored() {
            return energy();
        }

        @Override
        public int getMaxEnergyStored() {
            return Math.max(capacity(), energy());
        }

        @Override
        public boolean canExtract() {
            return true;
        }

        @Override
        public boolean canReceive() {
            return false;
        }
    }

    // ---- 保存・GUI ----

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("MilliEnergy", milliEnergy);
        tag.putBoolean("VoidOverflow", voidOverflow);
        tag.putBoolean("AutoOutput", autoOutput);
        tag.put("Component", component.serializeNBT(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        milliEnergy = Math.max(0, tag.getLong("MilliEnergy"));
        voidOverflow = tag.getBoolean("VoidOverflow");
        autoOutput = !tag.contains("AutoOutput") || tag.getBoolean("AutoOutput");
        component.deserializeNBT(registries, tag.getCompound("Component"));
    }

    public void dropContents() {
        ItemStack stack = component.getStackInSlot(0);
        if (level != null && !stack.isEmpty()) {
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
            component.setStackInSlot(0, ItemStack.EMPTY);
        }
    }

    @Override
    public Component getDisplayName() {
        return matterName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new FeCondenserMenu(id, inventory, this);
    }
}
