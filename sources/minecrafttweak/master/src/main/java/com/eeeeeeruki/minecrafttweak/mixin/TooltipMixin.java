//#file-if FABRIC
package com.eeeeeeruki.minecrafttweak.mixin;

import com.eeeeeeruki.minecrafttweak.client.feature.EnglishSearch;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/**
 * 「英語でも検索」で説明に足した英語の行を、画面に説明を出すときだけ消す（検索では使われる）。
 * NeoForge の RenderTooltipEvent.GatherComponents の代わり。
 */
//#if MC>=12000
@Mixin(net.minecraft.client.gui.GuiGraphics.class)
//#else
@Mixin(net.minecraft.client.gui.screens.Screen.class)
//#endif
public abstract class TooltipMixin {
//#if MC>=12106
    // 1.21.6 から、説明は「次の描画で出す」形（setTooltipForNextFrame）になった
    @ModifyVariable(method = "setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;Lnet/minecraft/world/item/ItemStack;IILnet/minecraft/resources/ResourceLocation;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private List<Component> minecrafttweak$hideEnglishItem(List<Component> lines) {
        return EnglishSearch.hideMarked(lines);
    }

    @ModifyVariable(method = "setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;IILnet/minecraft/resources/ResourceLocation;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
//#elif MC>=12102
    @ModifyVariable(method = "renderTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;IILnet/minecraft/resources/ResourceLocation;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
//#elif MC>=12000
    @ModifyVariable(method = "renderTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;II)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
//#else
    @ModifyVariable(method = "renderTooltip(Lcom/mojang/blaze3d/vertex/PoseStack;Ljava/util/List;Ljava/util/Optional;II)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
//#endif
    private List<Component> minecrafttweak$hideEnglish(List<Component> lines) {
        return EnglishSearch.hideMarked(lines);
    }

//#if MC>=12106
    @ModifyVariable(method = "setComponentTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/resources/ResourceLocation;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
//#elif MC>=12000
    @ModifyVariable(method = "renderComponentTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;II)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
//#else
    @ModifyVariable(method = "renderComponentTooltip(Lcom/mojang/blaze3d/vertex/PoseStack;Ljava/util/List;II)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
//#endif
    private List<Component> minecrafttweak$hideEnglish2(List<Component> lines) {
        return EnglishSearch.hideMarked(lines);
    }
}
