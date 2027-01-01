package com.eeeeeeruki.minecrafttweak.mixin.peek;

import com.eeeeeeruki.minecrafttweak.client.feature.InventoryPeek;
//#if MC<12102
import com.mojang.blaze3d.systems.RenderSystem;
//#endif
//#if MC>=12000
import net.minecraft.client.gui.GuiGraphics;
//#else
import net.minecraft.client.gui.GuiComponent;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
//#if MC>=12102
import org.spongepowered.asm.mixin.injection.ModifyVariable;
//#else
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#endif

/**
 * 押している間だけ開いたインベントリの、枠の画像を1枚ずつ半透明で描く。
 * 途中でアイテムが描かれると半透明の設定が消える（クリエイティブのタブなど）ので、画像ごとに設定する。
 */
//#if MC>=12000
@Mixin(GuiGraphics.class)
//#else
@Mixin(GuiComponent.class)
//#endif
public abstract class PeekBlitMixin {
//#if MC>=12102
    /** 1.21.2 からは、画像ごとに色（いちばん後ろの int）を渡して描く。 */
    @ModifyVariable(method = "innerBlit", at = @At("HEAD"), argsOnly = true, ordinal = 4)
    private int minecrafttweak$peekBlitColor(int color) {
        return InventoryPeek.drawingPanel() ? InventoryPeek.fade(color) : color;
    }
//#else
//#if MC>=12000
    @Inject(method = {"innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFF)V",
            "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFFFFFF)V"}, at = @At("HEAD"))
    private void minecrafttweak$peekBlitStart(CallbackInfo ci) {
//#elif MC>=11903
    @Inject(method = "innerBlit(Lorg/joml/Matrix4f;IIIIIFFFF)V", at = @At("HEAD"))
    private static void minecrafttweak$peekBlitStart(CallbackInfo ci) {
//#else
    @Inject(method = "innerBlit(Lcom/mojang/math/Matrix4f;IIIIIFFFF)V", at = @At("HEAD"))
    private static void minecrafttweak$peekBlitStart(CallbackInfo ci) {
//#endif
        if (InventoryPeek.drawingPanel()) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, InventoryPeek.alpha());
        }
    }

//#if MC>=12000
    @Inject(method = {"innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFF)V",
            "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFFFFFF)V"}, at = @At("RETURN"))
    private void minecrafttweak$peekBlitEnd(CallbackInfo ci) {
//#elif MC>=11903
    @Inject(method = "innerBlit(Lorg/joml/Matrix4f;IIIIIFFFF)V", at = @At("RETURN"))
    private static void minecrafttweak$peekBlitEnd(CallbackInfo ci) {
//#else
    @Inject(method = "innerBlit(Lcom/mojang/math/Matrix4f;IIIIIFFFF)V", at = @At("RETURN"))
    private static void minecrafttweak$peekBlitEnd(CallbackInfo ci) {
//#endif
        if (InventoryPeek.drawingPanel()) {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }
//#endif
}
