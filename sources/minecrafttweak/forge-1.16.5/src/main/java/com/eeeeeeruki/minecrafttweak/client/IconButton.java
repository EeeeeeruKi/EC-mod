package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 左にアイテムのアイコンが付くボタン（Quark の Q メニューの分類ボタンと同じ形）。 */
public class IconButton extends Button {
    private final ItemStack icon;

    public IconButton(int x, int y, int width, int height, Component message, ItemStack icon, OnPress onPress) {
        super(x, y, width, height, label(message, icon), onPress, com.eeeeeeruki.minecrafttweak.compat.Buttons::renderTip);
        this.icon = icon;
    }

    /** アイコンが作れなかった（26.x のタイトル画面など）ときは、文字のないボタンが空にならないように「⚙」を出す。 */
    private static Component label(Component message, ItemStack icon) {
        return icon.isEmpty() && message.getString().isEmpty() ? new net.minecraft.network.chat.TextComponent("⚙") : message;
    }

    /**
     * アイコン用のアイテム。26.x では、ワールドに入る前（タイトル画面）はアイテムの中身（コンポーネント）がまだ決まっておらず、
     * ItemStack を作ると落ちるので、作れないときは空にする。
     */
    public static ItemStack stack(Item item) {
        try {
            return new ItemStack(item);
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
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
