package com.eeeeeeruki.minecrafttweak.paper;

import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;

/**
 * 倒れたモブの当たり判定をなくすのと、スケルトンの矢を拾えるようにするの（mod 版の mixin/dying・mixin/arrow の代わり）。
 * 近くからの攻撃の通りぬけは、twEEk を入れているプレイヤーの画面が、この設定に合わせてやる。
 */
final class MobTweaks implements Listener {
    private final TweakPlugin plugin;

    MobTweaks(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean ghost(Entity entity) {
        return entity instanceof Mob mob && mob.getHealth() <= 0.0 && plugin.settings.on("dying_mob_no_hitbox");
    }

    /** 押し合わないようにする。 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity entity = e.getEntity();
        if (entity instanceof Mob && plugin.settings.on("dying_mob_no_hitbox")) {
            entity.setCollidable(false);
        }
    }

    /** 畑・亀の卵・感圧板・トリップワイヤー。モブがブロックを壊す動き（EntityChangeBlockEvent）は止めない。 */
    @EventHandler(ignoreCancelled = true)
    public void onInteract(EntityInteractEvent e) {
        if (ghost(e.getEntity())) {
            e.setCancelled(true);
        }
    }

    /** 矢などは通りぬける。 */
    @EventHandler(ignoreCancelled = true)
    public void onHit(ProjectileHitEvent e) {
        if (e.getHitEntity() != null && ghost(e.getHitEntity())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(ProjectileLaunchEvent e) {
        if (e.getEntity() instanceof AbstractArrow arrow && arrow.getShooter() instanceof AbstractSkeleton
                && arrow.getPickupStatus() == AbstractArrow.PickupStatus.DISALLOWED && plugin.settings.on("skeleton_arrow_pickup")
                && !(plugin.settings.bool("skeleton_arrow_pickup", "ban_effect_arrows", false)
                && effectArrow(((org.bukkit.entity.Entity) arrow.getShooter()).getType().name()))) {
            arrow.setPickupStatus(AbstractArrow.PickupStatus.ALLOWED);
        }
    }

    /** 効能付きの矢を撃つモブ（EntityType の名前）。 */
    private static boolean effectArrow(String shooter) {
        return shooter.equals("STRAY") || shooter.equals("BOGGED") || shooter.equals("PARCHED");
    }
}
