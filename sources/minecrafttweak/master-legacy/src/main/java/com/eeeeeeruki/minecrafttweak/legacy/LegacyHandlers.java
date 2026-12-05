package com.eeeeeeruki.minecrafttweak.legacy;

import com.eeeeeeruki.minecrafttweak.feature.client.DiceBotFeature;
import com.eeeeeeruki.minecrafttweak.feature.tweaks.CustomCooldownFeature;
import com.eeeeeeruki.minecrafttweak.feature.tweaks.XpPickupFeature;
import com.eeeeeeruki.minecrafttweak.feature.world.CustomSpawnFeature;
import com.eeeeeeruki.minecrafttweak.server.ChatImageServer;
import com.eeeeeeruki.minecrafttweak.server.DiceBot;
import com.eeeeeeruki.minecrafttweak.server.LongChatServer;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.entity.ai.EntityAIAttackMelee;
import net.minecraft.entity.ai.EntityAIAttackRanged;
import net.minecraft.entity.ai.EntityAIAttackRangedBow;
import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.entity.ai.EntityAITasks;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.util.CooldownTracker;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingSpawnEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 1.12.2 には mixin がないので、新しい版で mixin がやっていることを、Forge のイベントとリフレクションで代わりにやる。
 * <ul>
 *   <li>アイテムの待ち時間: 付いたばかりの待ち時間を見つけて、倍率をかけた長さで付け直す（サーバーから相手にも伝わる）</li>
 *   <li>武器の待ち時間: プレイヤーの「振ってからの時間」の進み方を倍率で変える</li>
 *   <li>モブの攻撃の間: 近接・弓・遠くからの攻撃の残り時間が戻った瞬間に、倍率をかける</li>
 *   <li>わく数の上限: モブの種類の上限の値を書きかえる。近くでわく数は CheckSpawn で決める</li>
 *   <li>経験値オーブ: 拾ったあとの待ち時間を縮める</li>
 * </ul>
 */
public final class LegacyHandlers {
    private static final Field COOLDOWNS = Reflect.field(CooldownTracker.class, "field_185147_a", "cooldowns");
    private static final Field TRACKER_TICKS = Reflect.field(CooldownTracker.class, "field_185148_b", "ticks");
    private static Field cooldownCreate;
    private static Field cooldownExpire;
    private static final Field SWING = Reflect.field(EntityLivingBase.class, "field_184617_aD", "ticksSinceLastSwing");
    private static final Field MELEE_TICK = Reflect.field(EntityAIAttackMelee.class, "field_75439_d", "attackTick");
    private static final Field RANGED_TIME = Reflect.field(EntityAIAttackRanged.class, "field_75320_d", "rangedAttackTime");
    private static final Field BOW_TIME = Reflect.field(EntityAIAttackRangedBow.class, "field_188503_e", "attackTime");
    private static final Field CREATURE_MAX = Reflect.field(EnumCreatureType.class, "field_75606_e", "maxNumberOfCreature");

    /** もう倍率をかけた待ち時間（同じものに2回かけないため）。 */
    private static final Map<Object, Boolean> SEEN_COOLDOWNS = new WeakHashMap<>();
    /** プレイヤーごとの {本当の「振ってからの時間」, 最後に入れた値}。 */
    private static final Map<EntityPlayer, double[]> SWINGS = new WeakHashMap<>();
    /** モブの攻撃の AI ごとの、前の tick の残り時間。 */
    private static final Map<EntityAIBase, Integer> LAST_AI = new WeakHashMap<>();
    private static final Map<EnumCreatureType, Integer> ORIGINAL_CAPS = new EnumMap<>(EnumCreatureType.class);

    private LegacyHandlers() {
    }

    public static void registerCommon() {
        MinecraftForge.EVENT_BUS.register(new LegacyHandlers.Common());
    }

    public static final class Common {
        @SubscribeEvent
        public void onPlayerTick(TickEvent.PlayerTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            EntityPlayer player = event.player;
            weapon(player);
            if (player.world.isRemote) {
                return;
            }
            xp(player);
            if (player instanceof EntityPlayerMP) {
                items(player);
            }
        }

        @SubscribeEvent
        public void onLivingUpdate(LivingEvent.LivingUpdateEvent event) {
            if (event.getEntityLiving() instanceof EntityLiving && !event.getEntityLiving().world.isRemote) {
                mobs((EntityLiving) event.getEntityLiving());
            }
        }

        @SubscribeEvent
        public void onWorldTick(TickEvent.WorldTickEvent event) {
            if (event.phase == TickEvent.Phase.START && !event.world.isRemote) {
                caps();
            }
        }

        @SubscribeEvent(priority = EventPriority.LOW)
        public void onCheckSpawn(LivingSpawnEvent.CheckSpawn event) {
            if (event.isSpawner() || event.getResult() == Event.Result.DENY) {
                return;
            }
            if (!(event.getEntityLiving() instanceof EntityLiving)) {
                return;
            }
            if (!CustomSpawnFeature.onNaturalSpawn(event.getWorld(), (EntityLiving) event.getEntityLiving())) {
                event.setResult(Event.Result.DENY);
            }
        }

        @SubscribeEvent
        public void onServerChat(ServerChatEvent event) {
            if (DiceBotFeature.INSTANCE != null && event.getPlayer() != null) {
                DiceBot.onChat(event.getPlayer(), event.getMessage());
            }
        }

        @SubscribeEvent
        public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
            ChatImageServer.onLogout(event.player.getUniqueID());
            LongChatServer.onLogout(event.player.getUniqueID());
            SWINGS.remove(event.player);
        }
    }

    // ---------------------------------------------------------------- 経験値オーブ

    private static void xp(EntityPlayer player) {
        XpPickupFeature f = XpPickupFeature.INSTANCE;
        if (f == null || !f.isEnabled()) {
            return;
        }
        int max = f.delay.get();
        if (player.xpCooldown > max) {
            player.xpCooldown = max;
        }
    }

    // ---------------------------------------------------------------- アイテムの待ち時間

    @SuppressWarnings("unchecked")
    private static void items(EntityPlayer player) {
        double m = CustomCooldownFeature.itemMultiplier();
        if (m == 1.0 || COOLDOWNS == null) {
            return;
        }
        CooldownTracker tracker = player.getCooldownTracker();
        Map<Item, Object> map = (Map<Item, Object>) Reflect.get(COOLDOWNS, tracker);
        if (map == null || map.isEmpty()) {
            return;
        }
        int now = Reflect.getInt(TRACKER_TICKS, tracker, 0);
        List<Object[]> todo = null; // 直すものがあるときだけ作る（メモリの方針）
        for (Map.Entry<Item, Object> e : map.entrySet()) {
            Object cd = e.getValue();
            if (cd == null || SEEN_COOLDOWNS.containsKey(cd)) {
                continue;
            }
            SEEN_COOLDOWNS.put(cd, Boolean.TRUE);
            if (cooldownCreate == null) {
                cooldownCreate = Reflect.field(cd.getClass(), "field_185137_a", "createTicks");
                cooldownExpire = Reflect.field(cd.getClass(), "field_185138_b", "expireTicks");
            }
            int create = Reflect.getInt(cooldownCreate, cd, -1);
            int expire = Reflect.getInt(cooldownExpire, cd, -1);
            if (create < 0 || expire <= create) {
                continue;
            }
            int duration = expire - create;
            int scaled = CustomCooldownFeature.scale(duration, m);
            if (scaled != duration) {
                if (todo == null) {
                    todo = new ArrayList<>();
                }
                todo.add(new Object[]{e.getKey(), scaled - Math.max(0, now - create)});
            }
        }
        if (todo == null) {
            return;
        }
        for (Object[] t : todo) {
            Item item = (Item) t[0];
            int remaining = (Integer) t[1];
            if (remaining <= 0) {
                tracker.removeCooldown(item);
            } else {
                tracker.setCooldown(item, remaining);
                Object fresh = map.get(item);
                if (fresh != null) {
                    SEEN_COOLDOWNS.put(fresh, Boolean.TRUE);
                }
            }
        }
    }

    // ---------------------------------------------------------------- 武器の待ち時間

    private static void weapon(EntityPlayer player) {
        double m = CustomCooldownFeature.weaponMultiplier();
        if (m != 1.0 && player.world.isRemote && !Net.serverHasMod) {
            m = 1.0;
        }
        if (m == 1.0 || SWING == null) {
            SWINGS.remove(player);
            return;
        }
        int cur = Reflect.getInt(SWING, player, 0);
        double[] state = SWINGS.get(player);
        double real;
        if (state == null || cur != (int) state[1] + 1) {
            real = cur; // 振った・はじめて
        } else {
            real = state[0] + (m <= 0.0 ? 1000.0 : 1.0 / m);
        }
        real = Math.min(real, 100000.0);
        int set = (int) Math.floor(real);
        Reflect.setInt(SWING, player, set);
        if (state == null) {
            state = new double[2];
            SWINGS.put(player, state);
        }
        // 毎 tick 新しく作らずに使い回す（メモリの方針）
        state[0] = real;
        state[1] = set;
    }

    // ---------------------------------------------------------------- モブの攻撃の間

    private static void mobs(EntityLiving mob) {
        double m = CustomCooldownFeature.mobMultiplier();
        if (m == 1.0) {
            return;
        }
        EntityAITasks tasks = mob.tasks;
        if (tasks == null) {
            return;
        }
        for (EntityAITasks.EntityAITaskEntry entry : tasks.taskEntries) {
            EntityAIBase ai = entry.action;
            Field f;
            if (ai instanceof EntityAIAttackMelee) {
                f = MELEE_TICK;
            } else if (ai instanceof EntityAIAttackRanged) {
                f = RANGED_TIME;
            } else if (ai instanceof EntityAIAttackRangedBow) {
                f = BOW_TIME;
            } else {
                continue;
            }
            if (f == null) {
                continue;
            }
            int cur = Reflect.getInt(f, ai, 0);
            Integer last = LAST_AI.get(ai);
            if (last != null && cur > last && cur > 0) {
                // 攻撃して残り時間が戻った瞬間。倍率をかける（0 にすると次の攻撃が来なくなる種類があるので、最低 1）
                int scaled = Math.max(1, CustomCooldownFeature.scale(cur, m));
                Reflect.setInt(f, ai, scaled);
                cur = scaled;
            }
            LAST_AI.put(ai, cur);
        }
    }

    // ---------------------------------------------------------------- わく数の上限

    private static void caps() {
        if (CREATURE_MAX == null) {
            return;
        }
        for (EnumCreatureType type : EnumCreatureType.values()) {
            Integer original = ORIGINAL_CAPS.get(type);
            if (original == null) {
                original = Reflect.getInt(CREATURE_MAX, type, type.getMaxNumberOfCreature());
                ORIGINAL_CAPS.put(type, original);
            }
            int want = CustomSpawnFeature.scaleCap(original, type);
            if (type.getMaxNumberOfCreature() != want) {
                Reflect.setInt(CREATURE_MAX, type, want);
            }
        }
    }
}
