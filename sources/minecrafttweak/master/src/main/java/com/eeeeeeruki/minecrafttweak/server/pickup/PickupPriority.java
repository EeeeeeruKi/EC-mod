//#file-if PICKPRIO
package com.eeeeeeruki.minecrafttweak.server.pickup;

import com.eeeeeeruki.minecrafttweak.feature.world.PickupPriorityFeature;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * アイテムごとの「先に拾う人」。サーバーのスレッドだけで使う。
 * ブロックを壊している間・死んでいる処理の間は、その人を積んでおき、その間に出たアイテムに付ける。
 */
public final class PickupPriority {
    private static final Map<ItemEntity, UUID> OWNERS = new WeakHashMap<>();
    /** 今の処理をしている人（いない時は null を積んで、数を合わせる）。 */
    private static final List<UUID> ACTORS = new ArrayList<>();

    private PickupPriority() {
    }

    public static void push(UUID actor) {
        ACTORS.add(actor);
    }

    public static void pop() {
        if (!ACTORS.isEmpty()) {
            ACTORS.remove(ACTORS.size() - 1);
        }
    }

    public static void spawned(ItemEntity item) {
        if (!PickupPriorityFeature.on()) {
            return;
        }
        UUID owner = ACTORS.isEmpty() ? null : ACTORS.get(ACTORS.size() - 1);
        if (owner == null) {
            Entity thrower = item.getOwner(); // 投げて落とした人
            if (thrower instanceof Player) {
                owner = thrower.getUUID();
            }
        }
        if (owner != null) {
            OWNERS.put(item, owner);
        }
    }

    /** この人が拾うのを止めるか（優先の人も今触れていて、持てる時だけ）。 */
    public static boolean blocked(ItemEntity item, Player player) {
        if (!PickupPriorityFeature.on() || !(item.level() instanceof ServerLevel)) {
            return false;
        }
        UUID owner = OWNERS.get(item);
        if (owner == null || owner.equals(player.getUUID())) {
            return false;
        }
        ServerPlayer first = ((ServerLevel) item.level()).getServer().getPlayerList().getPlayer(owner);
        if (first == null || first.level() != item.level() || !first.isAlive() || first.isSpectator()
                || !first.getBoundingBox().inflate(1.0, 0.5, 1.0).intersects(item.getBoundingBox())) {
            return false;
        }
        ItemStack stack = item.getItem();
        Inventory inventory = first.getInventory();
        return inventory.getFreeSlot() >= 0 || inventory.getSlotWithRemainingSpace(stack) >= 0;
    }
}
