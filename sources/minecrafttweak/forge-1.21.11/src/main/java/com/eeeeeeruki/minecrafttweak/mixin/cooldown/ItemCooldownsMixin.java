package com.eeeeeeruki.minecrafttweak.mixin.cooldown;

import com.eeeeeeruki.minecrafttweak.feature.tweaks.CustomCooldownFeature;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemCooldowns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * カスタムクールダウン（アイテム）。サーバーで付けるクールダウンの長さに倍率をかける。
 * クライアントはサーバーから届いた長さをそのまま使うので、二重にかけないようにサーバーのものだけ変える。
 */
@Mixin(ItemCooldowns.class)
public abstract class ItemCooldownsMixin {
    @Unique
    private boolean minecrafttweak$scaling;

    // 1.21.2 から、クールダウンは「グループ」（アイテムの ID など）ごと
    @Shadow
    public abstract void addCooldown(ResourceLocation item, int ticks);

    @Inject(method = "addCooldown(Lnet/minecraft/resources/ResourceLocation;I)V", at = @At("HEAD"), cancellable = true)
    private void minecrafttweak$scale(ResourceLocation item, int ticks, CallbackInfo ci) {
        if (minecrafttweak$scaling || !((Object) this instanceof net.minecraft.world.item.ServerItemCooldowns)) {
            return;
        }
        int scaled = CustomCooldownFeature.scale(ticks, CustomCooldownFeature.itemMultiplier());
        if (scaled == ticks) {
            return;
        }
        ci.cancel();
        if (scaled > 0) {
            minecrafttweak$scaling = true;
            try {
                addCooldown(item, scaled);
            } finally {
                minecrafttweak$scaling = false;
            }
        }
    }
}
