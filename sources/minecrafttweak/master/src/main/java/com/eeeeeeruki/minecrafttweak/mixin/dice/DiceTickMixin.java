//#file-if DICE_FX
package com.eeeeeeruki.minecrafttweak.mixin.dice;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ダイスを投げる見た目: 毎 tick 動かす（どのローダーでも同じように呼ばれる場所）。 */
@Mixin(Minecraft.class)
public abstract class DiceTickMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void minecrafttweak$diceTick(CallbackInfo ci) {
        com.eeeeeeruki.minecrafttweak.client.DiceEffects.clientTick();
    }
}
