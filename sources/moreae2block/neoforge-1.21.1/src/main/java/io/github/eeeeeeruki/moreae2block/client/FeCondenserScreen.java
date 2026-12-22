package io.github.eeeeeeruki.moreae2block.client;

import io.github.eeeeeeruki.moreae2block.menu.FeCondenserMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class FeCondenserScreen extends MachineScreen<FeCondenserMenu> {
    private static final int BAR_X = 80;
    private static final int BAR_Y = 19;
    private static final int BAR_W = 16;
    private static final int BAR_H = 48;

    public FeCondenserScreen(FeCondenserMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, "fe_condenser");
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(new ToggleButton(147, 19, FeCondenserMenu.BUTTON_AUTO_OUTPUT,
                menu::autoOutput, 0, 1, "auto_output"));
        addRenderableWidget(new ToggleButton(147, 43, FeCondenserMenu.BUTTON_VOID_OVERFLOW,
                menu::voidOverflow, 2, 3, "void_overflow"));
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        super.renderBg(g, partialTick, mouseX, mouseY);
        int filled = filledHeight();
        if (filled > 0) {
            g.blit(background(), leftPos + BAR_X, topPos + BAR_Y + BAR_H - filled,
                    176, BAR_H - filled, BAR_W, filled, 256, 256);
        }
    }

    private int filledHeight() {
        int energy = menu.energy();
        int capacity = menu.capacity();
        if (energy <= 0) {
            return 0;
        }
        return capacity <= 0 ? BAR_H : (int) Math.max(1, Math.min(BAR_H, (long) BAR_H * energy / capacity));
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        super.renderLabels(g, mouseX, mouseY);
        Component text = energyText();
        g.drawString(font, text, (imageWidth - font.width(text)) / 2, 71, TEXT_COLOR, false);
    }

    @Override
    protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        super.renderTooltip(g, mouseX, mouseY);
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        if (isHovering(26, 35, 16, 16, mouseX, mouseY)) {
            g.renderTooltip(font, Component.translatable("gui.moreae2block.input"), mouseX, mouseY);
        } else if (isHovering(116, 35, 16, 16, mouseX, mouseY) && !menu.getSlot(1).hasItem()) {
            g.renderTooltip(font, Component.translatable("gui.moreae2block.component"), mouseX, mouseY);
        } else if (isHovering(BAR_X, BAR_Y, BAR_W, BAR_H, mouseX, mouseY)) {
            g.renderTooltip(font, energyText(), mouseX, mouseY);
        }
    }

    private Component energyText() {
        return Component.translatable("gui.moreae2block.energy",
                String.format("%,d", menu.energy()), String.format("%,d", menu.capacity()));
    }
}
