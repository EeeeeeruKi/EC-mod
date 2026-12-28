package com.eeeeeeruki.minecrafttweak.paper;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.entity.SpawnCategory;

import java.util.Random;

/**
 * カスタムスポーン（mod 版の CustomSpawnFeature と同じ考え方）。
 * - multiplier: 湧く数の上限（モブキャップ）に倍率をかける（hostile_only なら敵対 mob だけ）
 * - near_player_multiplier: プレイヤーの近く（near_player_radius ブロック）で自然に湧いた敵対 mob を、倍率に合わせて減らしたり足したりする
 */
final class Spawns implements Listener {
    private static final String F = "custom_spawn";
    private final TweakPlugin plugin;
    private final Random random = new Random();
    private boolean adding;

    Spawns(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    void apply() {
        for (World w : Bukkit.getWorlds()) {
            apply(w);
        }
    }

    private void apply(World w) {
        boolean on = plugin.settings.on(F);
        double m = plugin.settings.number(F, "multiplier", 1.0, 0.0, 50.9);
        boolean hostileOnly = plugin.settings.bool(F, "hostile_only", false);
        for (SpawnCategory c : SpawnCategory.values()) {
            if (c == SpawnCategory.MISC) {
                continue;
            }
            int base = Bukkit.getSpawnLimit(c);
            if (base < 0) {
                continue;
            }
            boolean target = on && (!hostileOnly || c == SpawnCategory.MONSTER);
            w.setSpawnLimit(c, target ? (int) Math.round(base * m) : base);
        }
    }

    void restore() {
        for (World w : Bukkit.getWorlds()) {
            for (SpawnCategory c : SpawnCategory.values()) {
                if (c != SpawnCategory.MISC && Bukkit.getSpawnLimit(c) >= 0) {
                    w.setSpawnLimit(c, Bukkit.getSpawnLimit(c));
                }
            }
        }
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        apply(event.getWorld());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (adding || !plugin.settings.on(F) || event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL
                || !(event.getEntity() instanceof Enemy)) {
            return;
        }
        double m = plugin.settings.number(F, "near_player_multiplier", 1.0, 0.0, 50.9);
        if (m == 1.0) {
            return;
        }
        int radius = plugin.settings.integer(F, "near_player_radius", 32, 8, 128);
        Location loc = event.getLocation();
        boolean near = false;
        for (Player p : loc.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(loc) <= (double) radius * radius) {
                near = true;
                break;
            }
        }
        if (!near) {
            return;
        }
        if (m < 1.0) {
            if (random.nextDouble() >= m) {
                event.setCancelled(true);
            }
            return;
        }
        int extra = (int) Math.floor(m) - 1 + (random.nextDouble() < m - Math.floor(m) ? 1 : 0);
        EntityType type = event.getEntityType();
        Bukkit.getScheduler().runTask(plugin, () -> {
            adding = true;
            try {
                for (int i = 0; i < extra; i++) {
                    Entity e = loc.getWorld().spawnEntity(loc, type, CreatureSpawnEvent.SpawnReason.NATURAL);
                    if (e == null) {
                        break;
                    }
                }
            } finally {
                adding = false;
            }
        });
    }
}
