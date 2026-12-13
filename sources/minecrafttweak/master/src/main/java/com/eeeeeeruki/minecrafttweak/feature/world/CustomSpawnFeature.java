package com.eeeeeeruki.minecrafttweak.feature.world;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
//#if NEO21
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
//#elif FORGELIKE and not SPAWN_MIXIN
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
//#endif

/**
 * カスタムスポーン。自然に湧く mob の数を変える。
 * - 湧く数の倍率: mob の上限（モブキャップ）に倍率をかける（mixin/spawn）。対象は全部の mob か、敵対 mob だけか選べる。
 * - プレイヤーの近くの敵対 mob の倍率: プレイヤーから決めた距離の中で自然に湧いた敵対 mob を、倍率に合わせて減らしたり（湧かなくする）、
//#if not SPAWN_MIXIN
 *   同じ種類をその場に足したりする（ここで、FinalizeSpawnEvent）。
//#else
 *   同じ種類をその場に足したりする（ここで。Fabric では NaturalSpawnerMixin から呼ぶ）。
//#endif
 */
public class CustomSpawnFeature extends Feature {
    public static CustomSpawnFeature INSTANCE;
    public ModConfigSpec.BooleanValue hostileOnly;
    public ModConfigSpec.DoubleValue multiplier;
    public ModConfigSpec.DoubleValue nearMultiplier;
    public ModConfigSpec.IntValue nearRadius;

    /** 自分で足した mob のときは、もう一度ふやさない。 */
    private static boolean adding;

    public CustomSpawnFeature() {
        super("custom_spawn", FeatureCategory.WORLD,
                "Changes how many mobs spawn naturally: a multiplier for the mob cap (all mobs or hostile mobs only) and a multiplier for hostile mobs spawning near players.");
        INSTANCE = this;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーでは自分の設定を使わず、サーバーにこのMODがなければ動かさない。 */
    @Override
    public boolean serverDecides() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        hostileOnly = boolOption(builder, "hostile_only", "Apply the spawn multiplier to hostile mobs only (off = all mobs).", false);
        multiplier = doubleOption(builder, "multiplier", "Multiplier for how many mobs spawn (mob cap).", 1.0, 0.0, 50.9);
        nearMultiplier = doubleOption(builder, "near_player_multiplier", "Multiplier for hostile mobs spawning near players.", 1.0, 0.0, 50.9);
        nearRadius = intOption(builder, "near_player_radius", "How close to a player counts as near (blocks).", 32, 8, 128);
//#if not SPAWN_MIXIN
    }

    @Override
    public void register(IEventBus modBus) {
//#endif
//#if NEO21
        NeoForge.EVENT_BUS.addListener(CustomSpawnFeature::onFinalizeSpawn);
//#elif FORGELIKE and not SPAWN_MIXIN
        MinecraftForge.EVENT_BUS.addListener(CustomSpawnFeature::onFinalizeSpawn);
//#endif
    }

    private static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    /** モブキャップにかける倍率（mixin から呼ぶ）。 */
    public static double capMultiplier(MobCategory category) {
        if (!on()) {
            return 1.0;
        }
        try {
            if (INSTANCE.hostileOnly.get() && category != MobCategory.MONSTER) {
                return 1.0;
            }
            return INSTANCE.multiplier.get();
        } catch (Exception e) {
            return 1.0;
        }
    }

    public static int scaleCap(int cap, MobCategory category) {
        double m = capMultiplier(category);
        if (m == 1.0) {
            return cap;
        }
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE / 64, Math.round(cap * m)));
    }

//#if NEO21
    private static void onFinalizeSpawn(FinalizeSpawnEvent event) {
//#elif FORGELIKE and not SPAWN_MIXIN
    private static void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
//#endif
//#if not SPAWN_MIXIN
        if (adding || !on() || event.getSpawnType() != MobSpawnType.NATURAL) {
            return;
//#else
    /** 自然に湧く mob を置く前（NaturalSpawnerMixin）。false を返すとその mob は湧かない。 */
    public static boolean onNaturalSpawn(ServerLevel level, Mob mob) {
        if (adding || !on()) {
            return true;
//#endif
        }
//#if not SPAWN_MIXIN
        Mob mob = event.getEntity();
        if (mob.getType().getCategory() != MobCategory.MONSTER || !(event.getLevel() instanceof ServerLevel level)) {
            return;
//#else
        if (mob.getType().getCategory() != MobCategory.MONSTER) {
            return true;
//#endif
        }
        double m;
        int radius;
        try {
            m = INSTANCE.nearMultiplier.get();
            radius = INSTANCE.nearRadius.get();
        } catch (Exception e) {
//#if not SPAWN_MIXIN
            return;
//#else
            return true;
//#endif
        }
        if (m == 1.0) {
//#if not SPAWN_MIXIN
            return;
//#else
            return true;
//#endif
        }
//#if not SPAWN_MIXIN
        Player near = level.getNearestPlayer(event.getX(), event.getY(), event.getZ(), radius, false);
//#else
        double x = mob.getX(), y = mob.getY(), z = mob.getZ();
        Player near = level.getNearestPlayer(x, y, z, radius, false);
//#endif
        if (near == null) {
//#if not SPAWN_MIXIN
            return;
//#else
            return true;
//#endif
        }
        RandomSource random = level.getRandom();
        if (m < 1.0) {
            // 倍率の分だけ残す（0.25 なら 4 匹に 1 匹くらい）
//#if not SPAWN_MIXIN
            if (random.nextDouble() >= m) {
                event.setSpawnCancelled(true);
            }
            return;
//#else
            return random.nextDouble() < m;
//#endif
        }
        // 1 より大きいときは、同じ種類をその場に足す（2.5 なら 1 匹か 2 匹足して、平均 2.5 匹にする）
        double extra = m - 1.0;
        int count = (int) Math.floor(extra);
        if (random.nextDouble() < extra - count) {
            count++;
        }
        count = Math.min(count, 50);
        for (int i = 0; i < count; i++) {
//#if not SPAWN_MIXIN
            spawnCopy(level, mob, event.getX(), event.getY(), event.getZ(), random);
//#else
            spawnCopy(level, mob, x, y, z, random);
//#endif
        }
//#if SPAWN_MIXIN
        return true;
//#endif
    }

    @SuppressWarnings("deprecation")
    private static void spawnCopy(ServerLevel level, Mob original, double x, double y, double z, RandomSource random) {
        Entity created = original.getType().create(level);
        if (!(created instanceof Mob copy)) {
            return;
        }
        double dx = x + (random.nextDouble() - 0.5) * 2.0;
        double dz = z + (random.nextDouble() - 0.5) * 2.0;
        copy.moveTo(dx, y, dz, random.nextFloat() * 360f, 0f);
        if (!level.noCollision(copy)) {
            copy.moveTo(x, y, z, copy.getYRot(), 0f);
            if (!level.noCollision(copy)) {
                return;
            }
        }
        adding = true;
        try {
//#if MC>=12005
            copy.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(x, y, z)), MobSpawnType.NATURAL, null);
//#else
            copy.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(x, y, z)), MobSpawnType.NATURAL, null, null);
//#endif
            level.addFreshEntityWithPassengers(copy);
        } finally {
            adding = false;
        }
    }
}
