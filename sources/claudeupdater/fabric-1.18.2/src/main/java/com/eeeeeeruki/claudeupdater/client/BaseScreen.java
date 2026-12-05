package com.eeeeeeruki.claudeupdater.client;

import net.minecraft.Util;
import com.eeeeeeruki.claudeupdater.compat.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import com.eeeeeeruki.claudeupdater.compat.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * The only screen class that depends on the game version. The update, install and dependency screens are
 * written against these few methods (plain strings, buttons and centered text), so they are the same code on
 * every version, and 1.12.2 only needs its own copy of this class.
 */
public abstract class BaseScreen extends Screen {
    /** The screen to go back to (a vanilla screen, or null over the world). Object so the subclasses stay version-free. */
    protected final Object parentScreen;

    protected BaseScreen(String title, Object parent) {
        super(new net.minecraft.network.chat.TextComponent(title));
        this.parentScreen = parent;
    }

    // ---- what the subclasses implement -----------------------------------------------------------

    /** Adds the buttons (called again whenever the screen is rebuilt or resized). */
    protected abstract void build();

    /** Draws the text on top of the buttons, every frame. */
    protected abstract void draw();

    /** Called 20 times a second. */
    protected void update() {
    }

    /** Whether Esc may close the screen right now. */
    protected boolean canClose() {
        return true;
    }

    /** Esc or a back button. */
    protected void back() {
        show(parentScreen);
    }

    // ---- what the subclasses can use -------------------------------------------------------------

    /** A button that shows a tooltip when hovered (tooltip may be null). */
    protected UiButton button(String label, int x, int y, int w, String tooltip, Consumer<UiButton> onPress) {
        UiButton[] self = new UiButton[1];
        Button b = com.eeeeeeruki.claudeupdater.compat.Buttons.builder(new net.minecraft.network.chat.TextComponent(label), btn -> onPress.accept(self[0]))
                .bounds(x, y, w, 20).build();
        self[0] = new UiButton(b);
        if (tooltip != null) self[0].tooltip(tooltip);
        addRenderableWidget(b);
        return self[0];
    }

    protected void rebuild() {
        this.init(this.minecraft, this.width, this.height);
    }

    protected int w() {
        return width;
    }

    protected int h() {
        return height;
    }

    /** Set while draw() runs. */
    private GuiGraphics current;

    /** Centered text; the color is 0xRRGGBB. */
    protected void centered(String text, int y, int color) {
        GuiGraphics graphics = current;
        if (graphics != null) graphics.drawCenteredString(font, text, width / 2, y, color);
    }

    /** Opens another screen (a BaseScreen or a vanilla screen; null goes back to the world). */
    protected void show(Object screen) {
        minecraft.setScreen((Screen) screen);
    }

    protected boolean inWorld() {
        return minecraft.level != null;
    }

    protected void stopGame() {
        minecraft.stop();
    }

    protected void copy(String text) {
        minecraft.keyboardHandler.setClipboard(text);
    }

    /** Asks first, then opens the page in the browser. */
    protected void openUrl(String url) {
        minecraft.setScreen(new ConfirmLinkScreen(yes -> {
            if (yes) {
                Util.getPlatform().openUri(url);
            }
            minecraft.setScreen(this);
        }, url, true));
    }

    // ---- the vanilla screen ----------------------------------------------------------------------

    @Override
    protected void init() {
        build();
    }

    @Override
    public void tick() {
        super.tick();
        update();
    }

    @Override
    public void render(com.mojang.blaze3d.vertex.PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = new GuiGraphics(poseStack);
        renderBackground(graphics.pose());
        super.render(graphics.pose(), mouseX, mouseY, partialTick);
        current = graphics;
        try {
            draw();
        } finally {
            current = null;
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return canClose();
    }

    @Override
    public void onClose() {
        back();
    }

    /** A button the subclasses can relabel, disable or give a tooltip, without knowing the version's Button. */
    public static final class UiButton {
        private final Button button;

        UiButton(Button button) {
            this.button = button;
        }

        public void label(String text) {
            button.setMessage(new net.minecraft.network.chat.TextComponent(text));
        }

        public void tooltip(String text) {
            com.eeeeeeruki.claudeupdater.compat.Buttons.setTooltip(button, Tooltip.create(new net.minecraft.network.chat.TextComponent(text)));
        }

        public void active(boolean active) {
            button.active = active;
        }
    }
}
