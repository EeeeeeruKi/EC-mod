//#file-if FABRIC
package com.eeeeeeruki.minecrafttweak.mixin;

import com.eeeeeeruki.minecrafttweak.client.feature.MenuMusic;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 音を鳴らす前に、カスタムBGMやポーズ中の音楽と重ならないか確かめる（NeoForge の PlaySoundEvent の代わり）。 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {
//#if MC>=12105
    // 1.21.5 から、play は結果（PlayResult）を返す
    @Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;",
            at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$beforePlay(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (MenuMusic.onPlaySound(sound)) {
            cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
        }
    }
//#else
    @Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$beforePlay(SoundInstance sound, CallbackInfo ci) {
        if (MenuMusic.onPlaySound(sound)) {
            ci.cancel();
        }
    }
//#endif
}
