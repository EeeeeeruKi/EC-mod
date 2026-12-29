package com.mcadminpanel.client.compat;

import net.minecraft.network.chat.Component;

/** Stand-in for 1.19.3's widget tooltips: just the text, shown by {@link Btn} and {@link HintEditBox}. */
public record Tooltip(Component text) {
    public static Tooltip create(Component text) {
        return new Tooltip(text);
    }

    static void show(Tooltip t, int mouseX, int mouseY) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.screen instanceof com.mcadminpanel.client.screen.AdminPanelScreen s) {
            s.setTooltipForNextRenderPass(mc.font.split(t.text(), 220));
        }
    }
}
