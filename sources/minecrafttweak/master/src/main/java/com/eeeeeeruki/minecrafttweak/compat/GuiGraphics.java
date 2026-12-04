//#file-if MC<12000
package com.eeeeeeruki.minecrafttweak.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * 1.20 より前の版のための、1.20 の GuiGraphics と同じ使い方ができる入れ物（PoseStack を包む）。
 * 1.20 より前の版では、tools/targets.json の rules で import がこちらに置きかわる。
 */
public final class GuiGraphics {
    private final PoseStack pose;

    public GuiGraphics(PoseStack pose) {
        this.pose = pose;
    }

    public PoseStack pose() {
        return pose;
    }

    public void flush() {
    }

    public void fill(int x1, int y1, int x2, int y2, int color) {
        GuiComponent.fill(pose, x1, y1, x2, y2, color);
    }

    public int drawString(Font font, String text, int x, int y, int color) {
        return font.drawShadow(pose, text, x, y, color);
    }

    public int drawString(Font font, Component text, int x, int y, int color) {
        return font.drawShadow(pose, text, x, y, color);
    }

    public int drawString(Font font, FormattedCharSequence text, int x, int y, int color) {
        return font.drawShadow(pose, text, x, y, color);
    }

    public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
        return shadow ? font.drawShadow(pose, text, x, y, color) : font.draw(pose, text, x, y, color);
    }

    public int drawString(Font font, Component text, int x, int y, int color, boolean shadow) {
        return shadow ? font.drawShadow(pose, text, x, y, color) : font.draw(pose, text, x, y, color);
    }

    public void drawCenteredString(Font font, String text, int x, int y, int color) {
        GuiComponent.drawCenteredString(pose, font, text, x, y, color);
    }

    public void drawCenteredString(Font font, Component text, int x, int y, int color) {
        GuiComponent.drawCenteredString(pose, font, text, x, y, color);
    }

//#if MC>=11700
    public void drawCenteredString(Font font, FormattedCharSequence text, int x, int y, int color) {
        GuiComponent.drawCenteredString(pose, font, text, x, y, color);
    }
//#else
    public void drawCenteredString(Font font, FormattedCharSequence text, int x, int y, int color) {
        // 1.16 には FormattedCharSequence を真ん中に描くメソッドがない
        font.drawShadow(pose, text, (float) (x - font.width(text) / 2), (float) y, color);
    }
//#endif

    public void renderItem(ItemStack stack, int x, int y) {
//#if MC>=11904
        Minecraft.getInstance().getItemRenderer().renderGuiItem(pose, stack, x, y);
//#else
        Minecraft.getInstance().getItemRenderer().renderGuiItem(stack, x, y);
//#endif
    }

    public void blit(ResourceLocation texture, int x, int y, int width, int height, float u, float v,
                     int uWidth, int vHeight, int textureWidth, int textureHeight) {
        RenderSystem.setShaderTexture(0, texture);
        GuiComponent.blit(pose, x, y, width, height, u, v, uWidth, vHeight, textureWidth, textureHeight);
    }
}
