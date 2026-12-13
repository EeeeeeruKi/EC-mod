package com.eeeeeeruki.minecrafttweak.feature.world;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Random;

/**
 * 自然にわくモブの数を変える。
 * （1.12.2 版: わく数の上限はモブの種類の上限の値を書きかえ、近くでわく数は LivingSpawnEvent.CheckSpawn で決める。
 * 動かしているのは legacy/LegacyHandlers）
 */
public class CustomSpawnFeature extends Feature {
    public static CustomSpawnFeature INSTANCE;
    public ModConfigSpec.BooleanValue hostileOnly;
    public ModConfigSpec.DoubleValue multiplier;
    public ModConfigSpec.DoubleValue nearMultiplier;
    public ModConfigSpec.IntValue nearRadius;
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
    }

    private static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    public static double capMultiplier(EnumCreatureType category) {
        if (!on()) {
            return 1.0;
        }
        try {
            if (INSTANCE.hostileOnly.get() && category != EnumCreatureType.MONSTER) {
                return 1.0;
            }
            return INSTANCE.multiplier.get();
        } catch (Exception e) {
            return 1.0;
        }
    }

    public static int scaleCap(int cap, EnumCreatureType category) {
        double m = capMultiplier(category);
        if (m == 1.0) {
            return cap;
        }
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE / 64, Math.round(cap * m)));
    }

    /** 自然にわこうとしたとき。false ならわかせない。多いときは、まわりに同じモブを足す。 */
    public static boolean onNaturalSpawn(World world, EntityLiving mob) {
        if (adding || !on() || world.isRemote) {
            return true;
        }
        if (!mob.isCreatureType(EnumCreatureType.MONSTER, false)) {
            return true;
        }
        double m;
        int radius;
        try {
            m = INSTANCE.nearMultiplier.get();
            radius = INSTANCE.nearRadius.get();
        } catch (Exception e) {
            return true;
        }
        if (m == 1.0) {
            return true;
        }
        double x = mob.posX, y = mob.posY, z = mob.posZ;
        EntityPlayer near = world.getClosestPlayer(x, y, z, radius, false);
        if (near == null) {
            return true;
        }
        Random random = world.rand;
        if (m < 1.0) {
            return random.nextDouble() < m;
        }
        // このモブが本当にわける場所のときだけ、仲間を足す
        if (!mob.getCanSpawnHere() || !mob.isNotColliding()) {
            return true;
        }
        double extra = m - 1.0;
        int count = (int) Math.floor(extra);
        if (random.nextDouble() < extra - count) {
            count++;
        }
        count = Math.min(count, 50);
        for (int i = 0; i < count; i++) {
            spawnCopy(world, mob, x, y, z, random);
        }
        return true;
    }

    private static void spawnCopy(World world, EntityLiving original, double x, double y, double z, Random random) {
        net.minecraft.entity.Entity created = EntityList.newEntity(original.getClass(), world);
        if (!(created instanceof EntityLiving)) {
            return;
        }
        EntityLiving copy = (EntityLiving) created;
        double dx = x + (random.nextDouble() - 0.5) * 2.0;
        double dz = z + (random.nextDouble() - 0.5) * 2.0;
        copy.setLocationAndAngles(dx, y, dz, random.nextFloat() * 360f, 0f);
        if (!copy.isNotColliding()) {
            copy.setLocationAndAngles(x, y, z, copy.rotationYaw, 0f);
            if (!copy.isNotColliding()) {
                return;
            }
        }
        adding = true;
        try {
            copy.onInitialSpawn(world.getDifficultyForLocation(new BlockPos(copy)), null);
            world.spawnEntity(copy);
        } finally {
            adding = false;
        }
    }
}
