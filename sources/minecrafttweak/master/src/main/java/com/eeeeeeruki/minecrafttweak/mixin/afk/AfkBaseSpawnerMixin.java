//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import com.eeeeeeruki.minecrafttweak.server.afk.AfkRules;
import net.minecraft.world.level.BaseSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** AFK状態の人も「近くのプレイヤー」に数える（農場を動かす設定のとき）。 */
@Mixin(BaseSpawner.class)
public abstract class AfkBaseSpawnerMixin {
    @Inject(method = "isNearPlayer", at = @At("HEAD"))
    private void minecrafttweak$afkEnter(CallbackInfoReturnable<Boolean> ci) {
        AfkRules.enterFarm();
    }

    @Inject(method = "isNearPlayer", at = @At("RETURN"))
    private void minecrafttweak$afkExit(CallbackInfoReturnable<Boolean> ci) {
        AfkRules.exitFarm();
    }
}
