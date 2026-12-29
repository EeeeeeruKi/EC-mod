package com.mcadminpanel.client.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** EditBox with 1.19.3's grey hint text and a hover tooltip, for 1.18.2. */
public class HintEditBox extends EditBox {
    private final Font hintFont;
    @Nullable
    private Component hint;
    @Nullable
    private Tooltip tooltip;

    public HintEditBox(Font font, int x, int y, int width, int height, Component name) {
        super(font, x, y, width, height, name);
        this.hintFont = font;
    }

    public void setHint(Component hint) {
        this.hint = hint;
    }

    public void setTooltip(@Nullable Tooltip tooltip) {
        this.tooltip = tooltip;
    }

    @Override
    public void renderButton(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        super.renderButton(pose, mouseX, mouseY, partialTick);
        if (!isVisible()) return;
        if (hint != null && getValue().isEmpty() && !isFocused()) {
            hintFont.drawShadow(pose, hint, x + 4, y + (height - 8) / 2f, 0xFF808080);
        }
        if (tooltip != null && isHovered) Tooltip.show(tooltip, mouseX, mouseY);
    }
}
