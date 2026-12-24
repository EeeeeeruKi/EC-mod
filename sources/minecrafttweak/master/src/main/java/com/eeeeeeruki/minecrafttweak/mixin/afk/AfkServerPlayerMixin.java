//#file-if AFK
package com.eeeeeeruki.minecrafttweak.mixin.afk;

import com.eeeeeeruki.minecrafttweak.server.afk.AfkPlayer;
import com.eeeeeeruki.minecrafttweak.server.afk.AfkRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** AFK状態の人を、サーバーではスペクテイターとして扱う。見た目に関わる所だけは元のまま。 */
@Mixin(ServerPlayer.class)
public abstract class AfkServerPlayerMixin implements AfkPlayer {
    @Unique
    private boolean minecrafttweak$away;

    @Override
    public boolean minecrafttweak$isAway() {
        return minecrafttweak$away;
    }

    @Override
    public void minecrafttweak$setAway(boolean away) {
        minecrafttweak$away = away;
    }

    @Inject(method = "isSpectator", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$afkSpectator(CallbackInfoReturnable<Boolean> cir) {
        if (minecrafttweak$away && !AfkRules.inFarm()) {
            cir.setReturnValue(true);
        }
    }

    /** トゲの鎧のダメージと、奈落や /kill だけは入る。 */
    @Inject(method = "isInvulnerableTo", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$afkNoHit(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if (minecrafttweak$away && !source.is(DamageTypes.THORNS) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            cir.setReturnValue(true);
        }
    }

    /** ほかの人から見えるように（AFK の人からも、ほかの人が見えるように）。 */
    @Redirect(method = "broadcastToPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"))
    private boolean minecrafttweak$afkVisible(ServerPlayer player) {
        return AfkRules.realSpectator(player);
    }

    /** エフェクトが変わったときに、透明にされないように。 */
    @Redirect(method = "updateInvisibilityStatus", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"))
    private boolean minecrafttweak$afkNotInvisible(ServerPlayer player) {
        return AfkRules.realSpectator(player);
    }
}
