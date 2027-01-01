package com.eeeeeeruki.minecrafttweak.mixin.peek;

import com.eeeeeeruki.minecrafttweak.client.feature.InventoryPeek;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 半透明のインベントリと一緒に出すプレイヤー一覧を、小さくする。 */
@Mixin(PlayerTabOverlay.class)
public abstract class PeekListMixin {
    @Shadow
    private Component header;
    @Shadow
    private Component footer;
    @Unique
    private boolean minecrafttweak$scaled;

    @Inject(method = "render", at = @At("HEAD"))
    private void minecrafttweak$peekListHead(GuiGraphics graphics, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
        float scale = InventoryPeek.listScale(header, footer);
        minecrafttweak$scaled = scale < 1.0F;
        if (!minecrafttweak$scaled) {
            return;
        }
        // 真ん中の上を基準に縮める
        float x = Minecraft.getInstance().getWindow().getGuiScaledWidth() / 2.0F * (1.0F - scale);
        com.mojang.blaze3d.vertex.PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, 0.0F, 0.0F);
        pose.scale(scale, scale, 1.0F);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void minecrafttweak$peekListReturn(GuiGraphics graphics, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
        if (minecrafttweak$scaled) {
            minecrafttweak$scaled = false;
            graphics.pose().popPose();
        }
    }
}
