package com.eeeeeeruki.minecrafttweak.mixin.cooldown;

import com.eeeeeeruki.minecrafttweak.feature.tweaks.CustomCooldownFeature;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** カスタムクールダウン（武器）。攻撃の溜めの時間（ティック）に倍率をかける。0 倍ならいつでも全力で殴れる。 */
@Mixin(Player.class)
public abstract class PlayerAttackDelayMixin {
    @Inject(method = "getCurrentItemAttackStrengthDelay", at = @At("RETURN"), cancellable = true)
    private void minecrafttweak$scale(CallbackInfoReturnable<Float> cir) {
        double m = CustomCooldownFeature.weaponMultiplier();
        // つないでいるサーバーにこのMODがないときは、サーバーはふつうの溜めで計算するので、クライアントも変えない
        if (m != 1.0 && ((Player) (Object) this).level().isClientSide() && !CustomCooldownFeature.clientServerHasMod.getAsBoolean()) {
            return;
        }
        if (m != 1.0) {
            cir.setReturnValue((float) (cir.getReturnValue() * m));
        }
    }
}
