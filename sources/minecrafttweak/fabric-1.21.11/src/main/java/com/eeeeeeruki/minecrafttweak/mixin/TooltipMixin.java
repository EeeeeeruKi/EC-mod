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
@Mixin(net.minecraft.client.gui.GuiGraphics.class)
public abstract class TooltipMixin {
    @ModifyVariable(method = "renderTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;IILnet/minecraft/resources/ResourceLocation;)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private List<Component> minecrafttweak$hideEnglish(List<Component> lines) {
        return EnglishSearch.hideMarked(lines);
    }

    @ModifyVariable(method = "renderComponentTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;II)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private List<Component> minecrafttweak$hideEnglish2(List<Component> lines) {
        return EnglishSearch.hideMarked(lines);
    }
}
