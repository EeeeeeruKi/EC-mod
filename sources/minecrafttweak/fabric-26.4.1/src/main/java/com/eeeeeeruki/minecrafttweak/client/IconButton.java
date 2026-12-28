package com.eeeeeeruki.minecrafttweak.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 左にアイテムのアイコンが付くボタン（Quark の Q メニューの分類ボタンと同じ形）。 */
public class IconButton extends Button {
    private final ItemStack icon;

    public IconButton(int x, int y, int width, int height, Component message, ItemStack icon, OnPress onPress) {
        super(x, y, width, height, label(message, icon), onPress, DEFAULT_NARRATION);
        this.icon = icon;
    }

    /** アイコンが作れなかった（26.x のタイトル画面など）ときは、文字のないボタンが空にならないように「⚙」を出す。 */
    private static Component label(Component message, ItemStack icon) {
        return icon.isEmpty() && message.getString().isEmpty() ? Component.literal("⚙") : message;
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
    protected void extractContents(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
        float partialTick = graphics.partialTicks();
        this.extractDefaultSprite(graphics);
        this.extractDefaultLabel(graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE));
        if (!icon.isEmpty()) {
            graphics.item(icon, getX() + 2, getY() + (getHeight() - 16) / 2);
        }
    }
}
