//#file-if SPAWN_MIXIN
package com.eeeeeeruki.minecrafttweak.mixin.spawn;

import com.eeeeeeruki.minecrafttweak.feature.world.CustomSpawnFeature;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 自然に湧く mob を置いていいか確かめたあとに、プレイヤーの近くの敵対 mob の倍率をかける（NeoForge の FinalizeSpawnEvent の代わり）。 */
@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {
    @Inject(method = "isValidPositionForMob", at = @At("RETURN"), cancellable = true)
    private static void minecrafttweak$nearPlayer(ServerLevel level, Mob mob, double distance, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && !CustomSpawnFeature.onNaturalSpawn(level, mob)) {
            cir.setReturnValue(false);
        }
    }
}
