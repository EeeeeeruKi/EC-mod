package com.eeeeeeruki.minecrafttweak.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;

import java.util.function.Consumer;

/** 1.12.2 のボタンに、押したときの処理・ツールチップ・左のアイコンを足したもの（新しい版の Button と同じように使う）。 */
public class LButton extends GuiButton {
    private static int nextId = 1000;
    private final Consumer<LButton> onPress;
    public Component tooltip;
    public ItemStack icon = ItemStack.EMPTY;

    public LButton(int x, int y, int width, int height, Component message, Consumer<LButton> onPress) {
        super(nextId++, x, y, width, height, message.getFormatted());
        this.onPress = onPress;
    }

    public LButton tooltip(Component tooltip) {
        this.tooltip = tooltip;
        return this;
    }

    public LButton icon(ItemStack icon) {
        this.icon = icon == null ? ItemStack.EMPTY : icon;
        return this;
    }

    public void setActive(boolean active) {
        this.enabled = active;
    }

    public boolean isActive() {
        return enabled;
    }

    public void setMessage(Component message) {
        this.displayString = message.getFormatted();
    }

    public void press() {
        if (onPress != null) {
            onPress.accept(this);
        }
    }

    public boolean isHovered(int mouseX, int mouseY) {
        return visible && mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        super.drawButton(mc, mouseX, mouseY, partialTicks);
        if (visible && !icon.isEmpty()) {
            RenderHelper.enableGUIStandardItemLighting();
            mc.getRenderItem().renderItemAndEffectIntoGUI(icon, x + 2, y + (height - 16) / 2);
            RenderHelper.disableStandardItemLighting();
            GlStateManager.enableBlend();
        }
    }
}
