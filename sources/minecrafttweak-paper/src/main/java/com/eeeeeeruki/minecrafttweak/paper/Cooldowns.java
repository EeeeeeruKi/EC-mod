package com.eeeeeeruki.minecrafttweak.paper;

import io.papermc.paper.event.player.PlayerItemCooldownEvent;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlotGroup;

/**
 * カスタムクールダウン（mod 版の CustomCooldownFeature のうち、Paper でできるところ）。
 * - item: アイテムのクールダウン（エンダーパール・盾など）に倍率をかける
 * - weapon: 攻撃の溜め（攻撃速度から決まる時間）に倍率をかける（攻撃速度を 1/倍率 にする）
 * - mob: Paper 版では使えない
 */
final class Cooldowns implements Listener {
    private static final String F = "custom_cooldown";
    private final TweakPlugin plugin;
    private final NamespacedKey key;

    Cooldowns(TweakPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "weapon_cooldown");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemCooldown(PlayerItemCooldownEvent event) {
        if (!plugin.settings.on(F)) {
            return;
        }
        double m = plugin.settings.number(F, "item", 1.0, 0.0, 50.9);
        if (m == 1.0) {
            return;
        }
        int ticks = (int) Math.round(event.getCooldown() * m);
        if (ticks <= 0) {
            event.setCancelled(true);
        } else {
            event.setCooldown(ticks);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> apply(event.getPlayer()));
    }

    void applyAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            apply(p);
        }
    }

    void clearAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            clear(p);
        }
    }

    private void clear(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.ATTACK_SPEED);
        if (a != null) {
            a.removeModifier(key);
        }
    }

    /** 攻撃速度に「1/倍率」をかける（攻撃の溜めの時間が倍率倍になる）。 */
    void apply(Player p) {
        clear(p);
        if (!plugin.settings.on(F)) {
            return;
        }
        double m = plugin.settings.number(F, "weapon", 1.0, 0.0, 50.9);
        if (m == 1.0) {
            return;
        }
        AttributeInstance a = p.getAttribute(Attribute.ATTACK_SPEED);
        if (a == null) {
            return;
        }
        double amount = m <= 0.0 ? 1000.0 : 1.0 / m - 1.0;
        a.addModifier(new AttributeModifier(key, amount, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }
}
