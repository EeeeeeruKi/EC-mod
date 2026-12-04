package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** 左にアイテムのアイコンが付くボタン（Quark の Q メニューの分類ボタンと同じ形）。 */
public class IconButton extends Button {
    private final ItemStack icon;

    public IconButton(int x, int y, int width, int height, Component message, ItemStack icon, OnPress onPress) {
        super(x, y, width, height, message, onPress, com.eeeeeeruki.minecrafttweak.compat.Buttons::renderTip);
        this.icon = icon;
    }

    @Override
    public void renderButton(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        super.renderButton(graphics.pose(), mouseX, mouseY, partialTick);
        if (!icon.isEmpty()) {
            graphics.renderItem(icon, x + 2, y + (getHeight() - 16) / 2);
        }
    }
}
