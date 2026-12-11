package com.eeeeeeruki.minecrafttweak.paper;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerExpCooldownChangeEvent;

/** 経験値オーブを吸い込むときの待ち時間を短くする（mod 版の XpPickupFeature と同じ。バニラは 2 tick）。 */
final class XpPickup implements Listener {
    private final TweakPlugin plugin;

    XpPickup(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onCooldown(PlayerExpCooldownChangeEvent event) {
        if (!plugin.settings.on("xp_pickup") || event.getReason() != PlayerExpCooldownChangeEvent.ChangeReason.PICKUP_ORB) {
            return;
        }
        event.setNewCooldown(plugin.settings.integer("xp_pickup", "delay", 0, 0, 2));
    }
}
