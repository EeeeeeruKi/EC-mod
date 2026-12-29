//#file-if MEKANISM
package com.eeeeeeruki.minecrafttweak.feature.tweaks;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;

import java.util.Arrays;

/**
 * エネルギーキューブの充電・放電を数に合わせる差し込み（EnergyCubeContainerMixin）が、本当に効いているかを確かめる。
 * 効いていないまま重ねられるようにすると、1つ分の電気で山ぜんぶが充電されて電気が増えるので、そのときは重ねない。
 * 差し込みが入ったクラスには、この目印（インターフェース）が付く。
 */
public interface EnergyCubeGuard {
    static boolean ready() {
        try {
            ClassLoader loader = EnergyCubeGuard.class.getClassLoader();
//#if NEO21
            Class<?> cube = Class.forName("mekanism.common.attachments.containers.energy.ComponentBackedEnergyCubeContainer", false, loader);
            Class.forName("mekanism.common.attachments.containers.ComponentBackedContainer", false, loader).getDeclaredField("attachedTo");
            Class<?> amount = long.class;
//#else
            Class<?> cube = Class.forName("mekanism.common.capabilities.energy.item.RateLimitEnergyHandler$EnergyCubeRateLimitEnergyContainer", false, loader);
            Class.forName("mekanism.common.capabilities.energy.BasicEnergyContainer", false, loader).getDeclaredField("listener");
            Class<?> amount = Class.forName("mekanism.api.math.FloatingLong", false, loader);
//#endif
            // 差し込む先のメソッドがこのクラスにないと、差し込みは黙って飛ばされる
            Class<?>[] types = {amount, Class.forName("mekanism.api.Action", false, loader),
                    Class.forName("mekanism.api.AutomationType", false, loader)};
            return EnergyCubeGuard.class.isAssignableFrom(cube)
                    && cube.getDeclaredMethod("insert", types).getReturnType() == amount
                    && cube.getDeclaredMethod("extract", types).getReturnType() == amount
                    && has(cube, "mt$insert") && has(cube, "mt$extract");
        } catch (Throwable t) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not check the Mekanism energy cubes: {}", t.toString());
            return false;
        }
    }

    private static boolean has(Class<?> cube, String name) {
        return Arrays.stream(cube.getDeclaredMethods()).anyMatch(m -> m.getName().contains(name));
    }

    /** 確かめて、だめなら理由をログに残す。 */
    static boolean readyOrWarn() {
        if (ready()) {
            return true;
        }
        MinecraftTweak.LOGGER.warn("minEcraft twEEk: this version of Mekanism is not supported, so energy cubes do not stack (stacking them could create energy)");
        return false;
    }
}
