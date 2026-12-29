package com.mcadminpanel.client.screen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/**
 * One tab of the admin panel. Tab objects live for the whole session, so fields keep state (selection, search text)
 * across re-opening the panel; widgets are recreated in {@link #build()} every time the screen is (re)initialised.
 */
public abstract class PanelTab {
    protected AdminPanelScreen screen;
    protected Minecraft mc;
    protected Font font;
    protected int x;
    protected int y;
    protected int w;
    protected int h;

    final void init(AdminPanelScreen screen, int x, int y, int w, int h) {
        this.screen = screen;
        this.mc = Minecraft.getInstance();
        this.font = mc.font;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        build();
    }

    /** Adds this tab's widgets via {@link #add}. */
    protected abstract void build();

    /** Extra drawing on top of the widgets. */
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    public void tick() {
    }

    /** Called when the server sent new data. */
    public void onDataChanged() {
    }

    protected <T extends GuiEventListener & Renderable & NarratableEntry> T add(T widget) {
        return screen.addTabWidget(widget);
    }

    /** Rebuilds all widgets (e.g. after switching a sub-view). */
    protected void rebuild() {
        screen.rebuild();
    }

    protected static List<FormattedCharSequence> tooltip(Font font, List<Component> lines) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component line : lines) out.addAll(font.split(line, 260));
        return out;
    }

    protected int drawWrapped(GuiGraphics g, FormattedText text, int x, int y, int width, int color, int maxLines) {
        List<FormattedCharSequence> lines = font.split(text, width);
        int n = Math.min(lines.size(), maxLines);
        for (int i = 0; i < n; i++) {
            g.drawString(font, lines.get(i), x, y + i * 10, color);
        }
        return y + n * 10;
    }
}
