package com.eeeeeeruki.minecrafttweak.mixin.peek;

import com.eeeeeeruki.minecrafttweak.client.feature.InventoryPeek;
import net.minecraft.client.Minecraft;
//#if MC>=12000
import net.minecraft.client.gui.GuiGraphics;
//#endif
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
//#if MC<260400
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
//#endif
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

//#if MC>=260100
    @Inject(method = "extractRenderState", at = @At("HEAD"))
//#else
    @Inject(method = "render", at = @At("HEAD"))
//#endif
//#if MC>=260400
    private void minecrafttweak$peekListHead(GuiGraphics graphics, CallbackInfo ci) {
//#elif MC>=12000
    private void minecrafttweak$peekListHead(GuiGraphics graphics, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
//#else
    private void minecrafttweak$peekListHead(com.mojang.blaze3d.vertex.PoseStack pose, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
//#endif
        float scale = InventoryPeek.listScale(header, footer);
        minecrafttweak$scaled = scale < 1.0F;
        if (!minecrafttweak$scaled) {
            return;
        }
        // 真ん中の上を基準に縮める
        float x = Minecraft.getInstance().getWindow().getGuiScaledWidth() / 2.0F * (1.0F - scale);
//#if MC>=12106
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, 0.0F);
        graphics.pose().scale(scale, scale);
//#else
//#if MC>=12000
        com.mojang.blaze3d.vertex.PoseStack pose = graphics.pose();
//#endif
        pose.pushPose();
        pose.translate(x, 0.0F, 0.0F);
        pose.scale(scale, scale, 1.0F);
//#endif
    }

//#if MC>=260100
    @Inject(method = "extractRenderState", at = @At("RETURN"))
//#else
    @Inject(method = "render", at = @At("RETURN"))
//#endif
//#if MC>=260400
    private void minecrafttweak$peekListReturn(GuiGraphics graphics, CallbackInfo ci) {
//#elif MC>=12000
    private void minecrafttweak$peekListReturn(GuiGraphics graphics, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
//#else
    private void minecrafttweak$peekListReturn(com.mojang.blaze3d.vertex.PoseStack pose, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
//#endif
        if (minecrafttweak$scaled) {
            minecrafttweak$scaled = false;
//#if MC>=12106
            graphics.pose().popMatrix();
//#elif MC>=12000
            graphics.pose().popPose();
//#else
            pose.popPose();
//#endif
        }
    }
}
