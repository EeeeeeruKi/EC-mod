//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import com.eeeeeeruki.minecrafttweak.server.afk.AfkRules;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AFK状態の人の周りでも自然に湧く（農場を動かす設定のとき）。 */
@Mixin(NaturalSpawner.class)
public abstract class AfkNaturalSpawnerMixin {
    private static final String TARGET = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V";

    @Inject(method = TARGET, at = @At("HEAD"))
    private static void minecrafttweak$afkEnter(CallbackInfo ci) {
        AfkRules.enterFarm();
    }

    @Inject(method = TARGET, at = @At("RETURN"))
    private static void minecrafttweak$afkExit(CallbackInfo ci) {
        AfkRules.exitFarm();
    }
}
