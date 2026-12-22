package io.github.eeeeeeruki.moreae2block.create;

import io.github.eeeeeeruki.moreae2block.client.MachineScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class RotationConverterScreen extends MachineScreen<RotationConverterMenu> {
    private static final int TEXT_X = 46;

    public RotationConverterScreen(RotationConverterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, "rotation_converter");
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos + TEXT_X - 2;
        for (int i = 0; i < RotationConverterMenu.RPM_STEPS.length; i++) {
            int step = RotationConverterMenu.RPM_STEPS[i];
            int button = i + 1;
            addRenderableWidget(Button.builder(Component.literal((step > 0 ? "+" : "") + step), b -> press(button))
                    .bounds(x, topPos + 58, 24, 18).build());
            x += 26;
        }
        addRenderableWidget(new ToggleButton(149, 57, RotationConverterMenu.BUTTON_REVERSE,
                menu::reversed, 4, 5, "reverse"));
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        super.renderLabels(g, mouseX, mouseY);
        line(g, 21, "rate", String.format("%,.1f", menu.milliPerSecond() / 1000.0));
        line(g, 32, "stress", String.format("%,d", menu.stress()));
        line(g, 43, "rpm", menu.rpm());
    }

    private void line(GuiGraphics g, int y, String key, Object value) {
        g.drawString(font, Component.translatable("gui.moreae2block." + key, value), TEXT_X, y, TEXT_COLOR, false);
    }

    @Override
    protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        super.renderTooltip(g, mouseX, mouseY);
        if (menu.getCarried().isEmpty() && isHovering(17, 35, 16, 16, mouseX, mouseY)) {
            g.renderTooltip(font, Component.translatable("gui.moreae2block.input"), mouseX, mouseY);
        }
    }
}
