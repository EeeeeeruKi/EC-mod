package com.eeeeeeruki.minecrafttweak.client;

import net.minecraft.client.gui.GuiGraphics;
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

//#if MC==12101
    /** 文字が長くてアイコンに重なるときは、アイコンの右側に寄せる。 */
    @Override
    protected void renderScrollingString(GuiGraphics graphics, net.minecraft.client.gui.Font font, int margin, int color) {
        if (icon.isEmpty() || (getWidth() - font.width(getMessage())) / 2 >= 20) {
            super.renderScrollingString(graphics, font, margin, color);
            return;
        }
        renderScrollingString(graphics, font, getMessage(), getX() + 20, getY(), getX() + getWidth() - margin,
                getY() + getHeight(), color);
    }

//#endif
//#if MC>=12111
    @Override
    protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderDefaultSprite(graphics);
        this.renderDefaultLabel(graphics.textRendererForWidget(this, GuiGraphics.HoveredTextEffects.NONE));
//#else
    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
//#endif
        if (!icon.isEmpty()) {
//#if MC>=11903
            graphics.renderItem(icon, getX() + 2, getY() + (getHeight() - 16) / 2);
//#else
            graphics.renderItem(icon, x + 2, y + (getHeight() - 16) / 2);
//#endif
        }
    }
}
