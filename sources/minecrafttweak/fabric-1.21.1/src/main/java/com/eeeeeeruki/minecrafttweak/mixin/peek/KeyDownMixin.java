package com.eeeeeeruki.minecrafttweak.mixin.peek;

import com.eeeeeeruki.minecrafttweak.client.feature.HeldKeys;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 画面を開いたままの移動・プレイヤー一覧・フリーカメラのために、キーが押されているかの答えを差しかえる。 */
@Mixin(KeyMapping.class)
public abstract class KeyDownMixin {
    @Inject(method = "isDown", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$keyDown(CallbackInfoReturnable<Boolean> cir) {
        Boolean value = HeldKeys.override((KeyMapping) (Object) this);
        if (value != null) {
            cir.setReturnValue(value);
        }
    }
}
