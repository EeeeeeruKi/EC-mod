package com.eeeeeeruki.minecrafttweak.mixin.peek;

import com.eeeeeeruki.minecrafttweak.client.feature.InventoryPeek;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 押している間だけ開いたインベントリの、枠の画像を1枚ずつ半透明で描く。
 * 途中でアイテムが描かれると半透明の設定が消える（クリエイティブのタブなど）ので、画像ごとに設定する。
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class PeekBlitMixin {
    /** 1.21.2 からは、画像ごとに色（いちばん後ろの int）を渡して描く。 */
    @ModifyVariable(method = "innerBlit", at = @At("HEAD"), argsOnly = true, ordinal = 4)
    private int minecrafttweak$peekBlitColor(int color) {
        return InventoryPeek.drawingPanel() ? InventoryPeek.fade(color) : color;
    }
}
