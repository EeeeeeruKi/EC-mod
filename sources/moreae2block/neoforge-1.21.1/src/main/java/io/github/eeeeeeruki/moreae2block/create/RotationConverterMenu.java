package io.github.eeeeeeruki.moreae2block.create;

import io.github.eeeeeeruki.moreae2block.menu.SyncedMenu;
import io.github.eeeeeeruki.moreae2block.menu.VoidSlot;
import io.github.eeeeeeruki.moreae2block.util.MatterAcceptor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public class RotationConverterMenu extends SyncedMenu {
    public static final int BUTTON_REVERSE = 0;
    /** ボタン番号1〜4の回転数の増減 */
    public static final int[] RPM_STEPS = {-16, -1, 1, 16};

    private final RotationConverterBlockEntity be;

    public static RotationConverterMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        return new RotationConverterMenu(id, inventory, null);
    }

    public RotationConverterMenu(int id, Inventory inventory, RotationConverterBlockEntity be) {
        super(CreateCompat.ROTATION_CONVERTER_MENU.get(), id, be, 4);
        this.be = be;
        addSlot(new VoidSlot(17, 35, count -> be != null ? be.acceptableItems(count) : count, count -> {
            if (be != null) {
                be.accept(count * MatterAcceptor.UNIT);
            }
        }));
        addPlayerSlots(inventory, 94);
        syncValues();
    }

    @Override
    protected int serverValue(int index) {
        return switch (index) {
            case 0 -> be.milliPerSecond();
            case 1 -> be.stressOutput();
            case 2 -> be.rpm();
            default -> be.reversed() ? 1 : 0;
        };
    }

    public int milliPerSecond() {
        return value(0);
    }

    public int stress() {
        return value(1);
    }

    public int rpm() {
        return value(2);
    }

    public boolean reversed() {
        return value(3) != 0;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (be == null || button < 0 || button > RPM_STEPS.length) {
            return false;
        }
        if (button == BUTTON_REVERSE) {
            be.toggleReversed();
        } else {
            be.changeRpm(RPM_STEPS[button - 1]);
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return quickMove(player, index, 1, 0);
    }
}
