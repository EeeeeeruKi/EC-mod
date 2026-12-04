package com.eeeeeeruki.minecrafttweak.compat;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * 1.21.6 から、文字の色は透明度（A）を入れないと見えなくなった。
 * 前の版と同じく「A がほぼ 0 なら不透明」として描く。
 */
public final class Draw {
    private Draw() {
    }

    private static int argb(int color) {
        return (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
    }

    public static void drawString(GuiGraphicsExtractor out, Font font, String text, int x, int y, int color) {
        out.text(font, text, x, y, argb(color));
    }

    public static void drawString(GuiGraphicsExtractor out, Font font, String text, int x, int y, int color, boolean shadow) {
        out.text(font, text, x, y, argb(color), shadow);
    }

    public static void drawString(GuiGraphicsExtractor out, Font font, Component text, int x, int y, int color) {
        out.text(font, text, x, y, argb(color));
    }

    public static void drawString(GuiGraphicsExtractor out, Font font, Component text, int x, int y, int color, boolean shadow) {
        out.text(font, text, x, y, argb(color), shadow);
    }

    public static void drawString(GuiGraphicsExtractor out, Font font, FormattedCharSequence text, int x, int y, int color) {
        out.text(font, text, x, y, argb(color));
    }

    public static void drawString(GuiGraphicsExtractor out, Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        out.text(font, text, x, y, argb(color), shadow);
    }

    public static void drawCenteredString(GuiGraphicsExtractor out, Font font, String text, int x, int y, int color) {
        out.centeredText(font, text, x, y, argb(color));
    }

    public static void drawCenteredString(GuiGraphicsExtractor out, Font font, Component text, int x, int y, int color) {
        out.centeredText(font, text, x, y, argb(color));
    }

    public static void drawCenteredString(GuiGraphicsExtractor out, Font font, FormattedCharSequence text, int x, int y, int color) {
        out.centeredText(font, text, x, y, argb(color));
    }
}
