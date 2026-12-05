package com.eeeeeeruki.claudeupdater.client;

import com.eeeeeeruki.claudeupdater.core.UpdaterCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiButtonLanguage;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;

import java.util.List;

/** 1.12.2: the 20x20 update (arrows) and install (plus) buttons on the title screen and the pause menu. */
public class UpdateIconButton extends GuiButton {
    private static final ResourceLocation ICON = new ResourceLocation("claudeupdater", "textures/gui/update.png");
    private static final ResourceLocation ADD_ICON = new ResourceLocation("claudeupdater", "textures/gui/add.png");

    private final boolean install;
    private final GuiScreen parent;
    public final String tooltip;

    private UpdateIconButton(int id, int x, int y, GuiScreen parent, boolean install) {
        super(id, x, y, 20, 20, "");
        this.install = install;
        this.parent = parent;
        this.tooltip = install ? "まだ入っていないMODを、MODライブラリから追加します" : "MODの更新を確認します";
    }

    /** Pressed (through the screen's ActionPerformedEvent, since the vanilla screen does not know this button). */
    public void press() {
        Minecraft.getMinecraft().displayGuiScreen(install ? new InstallScreen(parent) : ClientHooks.openMenu(parent));
    }

    public boolean isOver(int mouseX, int mouseY) {
        return visible && mouseX >= x && mouseY >= y && mouseX < x + 20 && mouseY < y + 20;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        super.drawButton(mc, mouseX, mouseY, partialTicks);
        if (!visible) return;
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableBlend();
        mc.getTextureManager().bindTexture(install ? ADD_ICON : ICON);
        Gui.drawModalRectWithCustomSizedTexture(x + 2, y + 2, 0, 0, 16, 16, 16, 16);
        if (!install && !UpdaterCore.found().isEmpty()) {
            Gui.drawRect(x + 14, y + 2, x + 18, y + 6, 0xFF1E7A3A);
            Gui.drawRect(x + 15, y + 3, x + 17, y + 5, 0xFF55FF55);
        }
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** Title screen: left of the language button (or the top-left corner), install button above it. */
    public static void addTo(GuiScreen screen, List<GuiButton> buttons) {
        int x = 4;
        int y = 28;
        for (GuiButton b : buttons) {
            if (b instanceof GuiButtonLanguage && b.x - 24 >= 0 && b.y - 24 >= 0) {
                x = b.x - 24;
                y = b.y;
            }
        }
        buttons.add(new UpdateIconButton(7701, x, y - 24, screen, true));
        buttons.add(new UpdateIconButton(7702, x, y, screen, false));
    }

    /** Pause menu: left of the top button ("Back to Game"). Nothing when the menu has no buttons. */
    public static void addToPause(GuiScreen screen, List<GuiButton> buttons) {
        GuiButton top = null;
        for (GuiButton b : buttons) {
            if (b.visible && b.getButtonWidth() >= 98 && (top == null || b.y < top.y)) top = b;
        }
        if (top == null) return;
        int x = top.x - 24;
        if (x < 0) x = 4;
        buttons.add(new UpdateIconButton(7701, x, top.y, screen, true));
        buttons.add(new UpdateIconButton(7702, x, top.y + 24, screen, false));
    }
}
