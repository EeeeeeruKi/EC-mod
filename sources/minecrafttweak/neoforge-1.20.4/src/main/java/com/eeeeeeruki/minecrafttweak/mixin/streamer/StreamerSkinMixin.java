package com.eeeeeeruki.minecrafttweak.mixin.streamer;

import com.eeeeeeruki.minecrafttweak.client.streamer.StreamerMode;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.PlayerSkin;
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

    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void minecrafttweak$streamerSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        StreamerMode.Choice choice = StreamerMode.skinFor(getProfile());
        if (choice == null) {
            return;
        }
        PlayerSkin original = cir.getReturnValue();
        boolean hide = StreamerMode.hideCapes() || original == null;
        cir.setReturnValue(new PlayerSkin(choice.texture(), null,
                hide ? null : original.capeTexture(), hide ? null : original.elytraTexture(),
                choice.slim() ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, true));
    }
}
