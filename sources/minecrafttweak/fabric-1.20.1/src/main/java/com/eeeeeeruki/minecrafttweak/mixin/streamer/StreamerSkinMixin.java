package com.eeeeeeruki.minecrafttweak.mixin.streamer;

import com.eeeeeeruki.minecrafttweak.client.streamer.StreamerMode;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 配信者モード: ほかのプレイヤーのスキン（とマント）を置きかえる。
 * プレイヤーの見た目もタブリストの顔も PlayerInfo からスキンを読むので、ここだけで両方変わる。
 */
@Mixin(PlayerInfo.class)
public abstract class StreamerSkinMixin {
    @Shadow
    public abstract GameProfile getProfile();

    @Inject(method = "getSkinLocation", at = @At("RETURN"), cancellable = true)
    private void minecrafttweak$streamerSkin(CallbackInfoReturnable<ResourceLocation> cir) {
        StreamerMode.Choice choice = StreamerMode.skinFor(getProfile());
        if (choice != null) {
            cir.setReturnValue(choice.texture());
        }
    }

    @Inject(method = "getModelName", at = @At("RETURN"), cancellable = true)
    private void minecrafttweak$streamerModel(CallbackInfoReturnable<String> cir) {
        StreamerMode.Choice choice = StreamerMode.skinFor(getProfile());
        if (choice != null) {
            cir.setReturnValue(choice.slim() ? "slim" : "default");
        }
    }

    @Inject(method = {"getCapeLocation", "getElytraLocation"}, at = @At("RETURN"), cancellable = true)
    private void minecrafttweak$streamerCape(CallbackInfoReturnable<ResourceLocation> cir) {
        if (StreamerMode.hideCapes() && StreamerMode.skinFor(getProfile()) != null) {
            cir.setReturnValue(null);
        }
    }
}
