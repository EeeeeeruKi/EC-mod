//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import com.eeeeeeruki.minecrafttweak.server.afk.AfkRules;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AFK状態の人も「近くのプレイヤー」に数える（農場を動かす設定のとき）。 */
@Mixin(Mob.class)
public abstract class AfkMobMixin {
    @Inject(method = "checkDespawn", at = @At("HEAD"))
    private void minecrafttweak$afkEnter(CallbackInfo ci) {
        AfkRules.enterFarm();
    }

    @Inject(method = "checkDespawn", at = @At("RETURN"))
    private void minecrafttweak$afkExit(CallbackInfo ci) {
        AfkRules.exitFarm();
    }
}
