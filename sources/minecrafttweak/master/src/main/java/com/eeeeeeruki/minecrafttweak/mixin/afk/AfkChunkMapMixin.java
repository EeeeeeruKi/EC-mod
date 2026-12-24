//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import com.eeeeeeruki.minecrafttweak.server.afk.AfkRules;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** AFK状態の人の周りで、作物の成長と湧きを続ける（設定）。チャンクの読み込みはいつもどおり。 */
@Mixin(ChunkMap.class)
public abstract class AfkChunkMapMixin {
    @Redirect(method = "playerIsCloseEnoughForSpawning", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"))
    private boolean minecrafttweak$afkFarm(ServerPlayer player) {
        return AfkRules.spectatorForFarms(player);
    }

    @Redirect(method = "skipPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"))
    private boolean minecrafttweak$afkLoad(ServerPlayer player) {
        return AfkRules.realSpectator(player);
    }
}
