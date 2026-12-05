package com.eeeeeeruki.claudeupdater.client;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiConfirmOpenLink;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 1.12.2 version of the screen base: the update, install and dependency screens are shared with the newer
 * versions and only use these methods.
 */
public abstract class BaseScreen extends GuiScreen {
    /** The screen to go back to (a vanilla GuiScreen, or null over the world). */
    protected final Object parentScreen;
    private final String title;
    private String pendingUrl;
    private static int nextId = 2000;

    protected BaseScreen(String title, Object parent) {
        this.title = title;
        this.parentScreen = parent;
    }

    protected abstract void build();

    protected abstract void draw();

    protected void update() {
    }

    protected boolean canClose() {
        return true;
    }

    protected void back() {
        show(parentScreen);
    }

    protected UiButton button(String label, int x, int y, int w, String tooltip, Consumer<UiButton> onPress) {
        UiButton b = new UiButton(nextId++, x, y, w, label, onPress);
        if (tooltip != null) b.tooltip(tooltip);
        buttonList.add(b);
        return b;
    }

    protected void rebuild() {
        buttonList.clear();
        build();
    }

    protected int w() {
        return width;
    }

    protected int h() {
        return height;
    }

    protected void centered(String text, int y, int color) {
        drawCenteredString(fontRenderer, text, width / 2, y, color);
    }

    protected void show(Object screen) {
        mc.displayGuiScreen((GuiScreen) screen);
    }

    protected boolean inWorld() {
        return mc.world != null;
    }

    protected void stopGame() {
        mc.shutdown();
    }

    protected void copy(String text) {
        GuiScreen.setClipboardString(text);
    }

    protected void openUrl(String url) {
        pendingUrl = url;
        mc.displayGuiScreen(new GuiConfirmOpenLink(this, url, 0, true));
    }

    @Override
    public void confirmClicked(boolean result, int id) {
        if (result && pendingUrl != null) {
            try {
                org.lwjgl.Sys.openURL(pendingUrl);
            } catch (Throwable ignored) {
            }
        }
        pendingUrl = null;
        mc.displayGuiScreen(this);
    }

    @Override
    public void initGui() {
        buttonList.clear();
        build();
    }

    @Override
    public void updateScreen() {
        update();
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button instanceof UiButton && button.enabled) ((UiButton) button).press();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE && canClose()) back();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        super.drawScreen(mouseX, mouseY, partialTicks);
        draw();
        for (GuiButton b : buttonList) {
            if (b instanceof UiButton && b.visible && ((UiButton) b).tooltip != null
                    && mouseX >= b.x && mouseY >= b.y && mouseX < b.x + b.getButtonWidth() && mouseY < b.y + 20) {
                List<String> lines = new ArrayList<>();
                for (String part : ((UiButton) b).tooltip.split("\n")) {
                    lines.addAll(fontRenderer.listFormattedStringToWidth(part, Math.max(160, width / 2)));
                }
                drawHoveringText(lines, mouseX, mouseY);
                GlStateManager.disableLighting();
                break;
            }
        }
    }

    /** Same shape as the newer versions' UiButton. */
    public static final class UiButton extends GuiButton {
        private final Consumer<UiButton> onPress;
        String tooltip;

        UiButton(int id, int x, int y, int w, String label, Consumer<UiButton> onPress) {
            super(id, x, y, w, 20, label);
            this.onPress = onPress;
        }

        void press() {
            if (onPress != null) onPress.accept(this);
        }

        public void label(String text) {
            this.displayString = text;
        }

        public void tooltip(String text) {
            this.tooltip = text;
        }

        public void active(boolean active) {
            this.enabled = active;
        }
    }
}
