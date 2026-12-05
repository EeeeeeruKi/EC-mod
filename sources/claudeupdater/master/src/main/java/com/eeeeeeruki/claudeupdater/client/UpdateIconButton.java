package com.eeeeeeruki.claudeupdater.client;

import com.eeeeeeruki.claudeupdater.core.UpdaterCore;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

/**
 * 20x20 icon-only buttons: the update check (arrows) and, just above it, the install screen (plus).
 * Shown on the title screen and on the pause menu.
 */
public class UpdateIconButton extends Button {
    public static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath("claudeupdater", "textures/gui/update.png");
    public static final ResourceLocation ADD_ICON = ResourceLocation.fromNamespaceAndPath("claudeupdater", "textures/gui/add.png");

    private final boolean install;
    private final Component label;

    private UpdateIconButton(int x, int y, Component message, OnPress onPress, boolean install) {
        this(x, y, 20, 20, message, onPress, install);
    }

    private UpdateIconButton(int x, int y, int width, int height, Component message, OnPress onPress, boolean install) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.install = install;
        this.label = message;
        this.setTooltip(Tooltip.create(Component.literal(install
                ? "まだ入っていないMODを、MODライブラリから追加します"
                : "MODの更新を確認します")));
    }

    private static UpdateIconButton create(int x, int y, Screen parent, boolean install) {
        return new UpdateIconButton(x, y, Component.literal(install ? "MODを追加" : "MODの更新"),
                b -> Minecraft.getInstance().setScreen(install ? new InstallScreen(parent) : ClientHooks.openMenu(parent)),
                install);
    }

    private int left() {
//#if MC>=11903
        return getX();
//#else
        return x;
//#endif
    }

    private int top() {
//#if MC>=11903
        return getY();
//#else
        return y;
//#endif
    }

//#if MC>=12111
    @Override
    protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderDefaultSprite(graphics);
//#else
    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        setMessage(Component.empty()); // draw the plain button frame without text
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        setMessage(label);
//#endif
        drawIcon(graphics);
    }

    private void drawIcon(GuiGraphics graphics) {
        ResourceLocation tex = install ? ADD_ICON : ICON;
        int x = left() + 2;
        int y = top() + 2;
//#if MC>=12102
        graphics.blit(net.minecraft.client.renderer.RenderType::guiTextured, tex, x, y, 0f, 0f, 16, 16, 16, 16, 16, 16, 0xFFFFFFFF);
//#else
        RenderSystem.enableBlend();
        graphics.blit(tex, x, y, 16, 16, 0f, 0f, 16, 16, 16, 16);
        RenderSystem.disableBlend();
//#endif
        // green dot when the startup check found updates
        if (!install && !UpdaterCore.found().isEmpty()) {
            graphics.fill(left() + 14, top() + 2, left() + 18, top() + 6, 0xFF1E7A3A);
            graphics.fill(left() + 15, top() + 3, left() + 17, top() + 5, 0xFF55FF55);
        }
    }

    /**
     * Title screen: the update button just left of the language button when it can be found (otherwise in the
     * top-left corner), and the install button right above it.
     */
    public static void addTo(Screen screen, Consumer<AbstractWidget> add) {
        int x = 4;
        int y = 28;
        int langX = -1;
        int langY = -1;
        for (GuiEventListener l : screen.children()) {
            if (!(l instanceof AbstractWidget)) continue;
            AbstractWidget w = (AbstractWidget) l;
            // the small square button left of the main column (language); the lowest one if there are several
            if (w.getWidth() == 20 && w.getHeight() == 20 && w.getX() + 20 <= screen.width / 2 - 100 && w.getY() > langY) {
                langX = w.getX();
                langY = w.getY();
            }
        }
        if (langX - 24 >= 0 && langY - 24 >= 0) {
            x = langX - 24;
            y = langY;
        }
        add.accept(create(x, y - 24, screen, true));
        add.accept(create(x, y, screen, false));
    }

    /**
     * Pause menu: left of the top button ("Back to Game"), install on top and update below it.
     * Nothing is added when the menu has no buttons (F3+Esc).
     */
    public static void addToPause(Screen screen, Consumer<AbstractWidget> add) {
        int topX = 0;
        int topY = Integer.MAX_VALUE;
        for (GuiEventListener l : screen.children()) {
            if (!(l instanceof AbstractWidget)) continue;
            AbstractWidget w = (AbstractWidget) l;
            if (w.getWidth() >= 98 && w.visible && w.getY() < topY) {
                topX = w.getX();
                topY = w.getY();
            }
        }
        if (topY == Integer.MAX_VALUE) return;
        int x = topX - 24;
        if (x < 0) x = 4;
        add.accept(create(x, topY, screen, true));
        add.accept(create(x, topY + 24, screen, false));
    }

}
